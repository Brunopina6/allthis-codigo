package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.test.click
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.EditHistory
import com.allthis.ios.data.PhotoGeometry
import com.allthis.ios.data.PhotoZone
import com.allthis.ios.data.ZoneStroke
import com.allthis.ios.data.ZoneKind
import com.allthis.ios.data.ZoneView
import com.allthis.ios.data.PhotoEdit
import com.allthis.ios.data.PhotoEngine
import com.allthis.ios.data.PhotoFinder
import com.allthis.ios.data.ZoneArea
import com.allthis.ios.data.PhotoProject
import com.allthis.ios.data.PhotoProjects
import com.allthis.ios.data.Store
import com.allthis.ios.ui.IosThemes
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import java.util.concurrent.CountDownLatch
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

import com.allthis.ios.data.PhotoThings
import com.allthis.ios.data.ThingsView
import kotlin.test.assertSame

/** Bloque 2h del editor de fotos: elegir un objeto tocándolo. Vision solo existe en el iPhone: aquí los objetos son de ejemplo. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class EditorObjetoTest {
    private val out = File("build/capturas-editor").apply { mkdirs() }
    private lateinit var p: PhotoProject
    private var veces = 0
    /** Una bola a la izquierda; una caja y otra pegadas en medio, con medio punto cada una donde se tocan; y un aro arriba a la derecha. */
    private val bola = ZoneArea.of(800, 600) { x, y -> (100.5f - kotlin.math.hypot(x + 0.5f - 160, y + 0.5f - 300)).coerceIn(0f, 1f) }!!
    private val cajaA = ZoneArea.of(800, 600) { x, y -> if (y !in 250..449) 0f else if (x in 320..399) 1f else if (x in 400..403) 0.5f else 0f }!!
    private val cajaB = ZoneArea.of(800, 600) { x, y -> if (y !in 250..449) 0f else if (x in 404..480) 1f else if (x in 400..403) 0.5f else 0f }!!
    private val aro = ZoneArea.of(800, 600) { x, y -> kotlin.math.hypot(x + 0.5f - 680, y + 0.5f - 110).let { if (it in 40f..90f) 1f else 0f } }!!
    private val cuatro = PhotoThings(listOf(aro, cajaB, bola, cajaA))

    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-objeto").toFile().path); PhotoEngine.failWith = null; veces = 0; PhotoFinder.objects = { _, _ -> veces++; cuatro to null }; p = PhotoProjects.create(escena(), "Ficticia", 1000).getOrThrow() }
    @After fun luego() { PhotoFinder.objects = null; PhotoFinder.answer = null }

    private fun archivo(im: BufferedImage) = File(AppDisk.temp(), "gris-${System.nanoTime()}.png").also { ImageIO.write(im, "png", it) }.path.replace('\\', '/')
    private fun escena(): String { val im = BufferedImage(800, 600, BufferedImage.TYPE_INT_RGB); im.createGraphics().apply { color = Color(100, 100, 100); fillRect(0, 0, 800, 600); dispose() }; return archivo(im) }
    private fun BufferedImage.en(x: Double, y: Double) = getRGB((x * width).toInt().coerceIn(0, width - 1), (y * height).toInt().coerceIn(0, height - 1)).let { (it shr 8) and 255 }
    private fun entera(e: PhotoEdit): BufferedImage { val o = AppDisk.temp() + "/e-${System.nanoTime()}.jpg"; assertNull(PhotoEngine.render(PhotoProjects.original(p), PhotoGeometry.plan(p.width, p.height, e), 1f, o)); return ImageIO.read(File(o)) }
    private val h get() = PhotoProjects.load(p.id).project!!.history
    private val zonas get() = h.current.zones
    private fun guarda(e: PhotoEdit) { p = p.copy(history = p.history.push(e)); PhotoProjects.save(p).getOrThrow() }
    private fun vista(e: PhotoEdit = PhotoEdit(), t: PhotoThings = cuatro) = ThingsView.of(t, ZoneView(800, 600, e))

    @Test fun seSabeCualSeToca() {
        val v = vista(); assertEquals(listOf(2, 3, 1, 0), v.seen.map { it.index }, "de izquierda a derecha"); assertEquals(listOf("a la izquierda", "en el centro", "en el centro", "arriba a la derecha"), v.seen.map { it.place })
        assertEquals(listOf(2, 3, 1, 0), listOf(v.at(0.2f, 0.5f), v.at(0.45f, 0.6f), v.at(0.55f, 0.6f), v.at(0.85f, 0.29f))); assertNull(v.at(0.2f, 0.05f)); assertNull(v.at(0.85f, 0.18f), "el agujero del aro"); assertNull(v.at(1.2f, 0.5f)); assertNull(v.at(-0.1f, 0.5f))
        // Cerca vale; con dos cerca, el más cercano; lejos, no.
        assertEquals(2, v.at(0.35f, 0.5f, 0.06f, 0.08f)); assertEquals(3, v.at(0.38f, 0.5f, 0.06f, 0.08f)); assertNull(v.at(0.3f, 0.95f, 0.06f, 0.08f)); assertEquals(3, v.at(0.364f, 0.5f, 0.2f, 0.2f)); assertEquals(2, v.at(0.355f, 0.5f, 0.2f, 0.2f))
        // El número cae bien dentro de lo suyo, también en un aro.
        for (s in v.seen) { assertEquals(s.index, v.at(s.x, s.y)); assertTrue(cuatro.areas[s.index].at(s.x + 0.02, s.y.toDouble()) > 0.9f && cuatro.areas[s.index].at(s.x - 0.02, s.y.toDouble()) > 0.9f, "${s.index}") }
        val esquina = PhotoThings(listOf(ZoneArea.of(80, 60) { x, y -> if (x > 60 && y > 45) 1f else 0f }!!, ZoneArea.of(80, 60) { x, y -> if (x in 30..45 && y < 10) 1f else 0f }!!)); assertEquals(listOf("arriba", "abajo a la derecha"), vista(t = esquina).seen.map { it.place })
        assertEquals(0, vista(t = esquina).at(0.99f, 0.99f, 0.05f, 0.05f)); for ((x, y) in listOf(1.01f to 0.9f, 0.9f to 1.01f)) assertNull(vista(t = esquina).at(x, y, 0.05f, 0.05f), "fuera de la foto")
        // Donde se pisan dos, es de quien más lo cubre, vaya antes o después.
        val fuerte = ZoneArea.of(80, 60) { x, _ -> if (x < 50) 1f else 0f }!!; val flojo = ZoneArea.of(80, 60) { x, _ -> if (x > 30) 0.6f else 0f }!!; assertEquals(listOf(0, 1), listOf(vista(t = PhotoThings(listOf(fuerte, flojo))).at(0.5f, 0.5f), vista(t = PhotoThings(listOf(flojo, fuerte))).at(0.5f, 0.5f)))
    }

    @Test fun siguenLaFotoTalComoSeVe() {
        for (e in listOf(PhotoEdit(turns = 1), PhotoEdit(flip = true), PhotoEdit(turns = 3, flip = true, straighten = 8f), PhotoEdit(aspect = "1:1", zoom = 1.3f, cx = 0.4f), PhotoEdit(tiltV = 0.6f, tiltH = -0.4f), PhotoEdit(corners = listOf(0.05f, 0.1f, 0.95f, 0f, 1f, 0.95f, 0f, 0.9f)))) {
            val v = vista(e); val z = ZoneView(800, 600, e); var n = 0
            for (i in 0..60) for (j in 0..60) { val x = (i + 0.5f) / 61; val y = (j + 0.5f) / 61; val (a, b) = z.toPhoto(x, y); val real = if (a !in 0f..1f || b !in 0f..1f) null else cuatro.areas.indices.maxBy { cuatro.areas[it].at(a.toDouble(), b.toDouble()) }.takeIf { cuatro.areas[it].at(a.toDouble(), b.toDouble()) >= 0.5f }; if (real != v.at(x, y)) n++ }
            assertTrue(n < 3721 / 40, "$n distintos: $e"); assertTrue(v.seen.size >= 2)
            // El contorno está en el borde de verdad.
            for (s in v.seen) for (l in s.lines) for (k in l.indices step 14) { val x = l[k]; val y = l[k + 1]; if (x < 0.01f || y < 0.01f || x > 0.99f || y > 0.99f) continue; val c = (-1..1).flatMap { dx -> (-1..1).map { dy -> v.at(x + dx * 0.006f, y + dy * 0.006f) } }; assertTrue(s.index in c && c.any { it != s.index }, "${s.index} $x $y $e") }
        }
        // Fuera del recorte no se ofrece, y con la foto girada lo de fuera de ella no es de nadie.
        assertEquals(listOf(2), vista(PhotoEdit(aspect = "1:1", zoom = 3f, cx = 0.05f, cy = 0.5f)).seen.map { it.index }); assertTrue(vista(PhotoEdit(aspect = "1:1", zoom = 6f, cx = 0.5f, cy = 1f)).seen.isEmpty())
    }

    @Test fun contornosYPuntosSueltos() {
        val l = vista().seen; assertEquals(listOf(1, 1, 1, 2), l.map { it.lines.size }, "el aro lleva dos"); for (s in l) for (c in s.lines) assertTrue(c.size >= 8 && c.all { it in 0f..1f })
        // Un cuadro: cuatro puntos en medio de sus lados. Dos en diagonal: todo queda recorrido y cerrado.
        assertEquals(listOf(listOf(1f / 6, 0f, 1f / 3, 1f / 4, 1f / 6, 1f / 2, 0f, 1f / 4)), ThingsView.outline(3, 2) { x, y -> x == 0 && y == 0 }.map { it.toList() }.map { c -> val i = c.chunked(2).indexOfFirst { it[1] == 0f }; (c + c).subList(i * 2, i * 2 + 8) })
        assertEquals(16, ThingsView.outline(4, 4) { x, y -> x == 1 && y == 1 || x == 2 && y == 2 }.sumOf { it.size }); assertTrue(ThingsView.outline(4, 4) { _, _ -> false }.isEmpty())
        // Uno dañado se salta y los demás conservan su número.
        assertEquals(listOf(2, 0), vista(t = PhotoThings(listOf(aro, ZoneArea(80, 60, "roto"), bola))).seen.map { it.index })
        // Si del recorte solo asoma una mota, no se podría tocar: no se ofrece.
        val asoma = PhotoThings(listOf(ZoneArea.of(800, 600) { x, y -> if (x in 88..102 && y < 8) 1f else 0f }!!)); assertEquals(1, vista(t = asoma).seen.size); assertTrue(vista(PhotoEdit(aspect = "1:1"), asoma).let { it.seen.isEmpty() && it.at(0.001f, 0.001f, 0.05f, 0.05f) == null })
    }

    @Test fun variosHacenUno() {
        val dos = PhotoThings.join(listOf(cajaA, cajaB))!!; assertEquals(800 to 600, dos.w to dos.h); for (x in 325..475 step 3) assertEquals(1f, dos.at((x + 0.5) / 800, 0.6), 0.02f, "sin raya en $x"); assertEquals(0f, dos.at(0.2, 0.5)); assertEquals(0f, dos.at(0.7, 0.6))
        assertSame(bola, PhotoThings.join(listOf(bola))); assertNull(PhotoThings.join(emptyList())); val roto = ZoneArea(80, 60, "roto"); assertNull(PhotoThings.join(listOf(roto))); assertNull(PhotoThings.join(listOf(roto, roto))); assertEquals(1f, PhotoThings.join(listOf(roto, bola))!!.at(0.2, 0.5)); assertSame(bola, PhotoThings.join(listOf(ZoneArea(999_999, 999_999, "roto"), bola)), "uno imposible no reserva memoria")
        // Con distinto detalle, cada uno en su sitio.
        val basta = ZoneArea.of(80, 60) { x, _ -> if (x >= 70) 1f else 0f }!!; val m = PhotoThings.join(listOf(basta, bola))!!; assertEquals(800, m.w); assertEquals(listOf(1f, 1f, 0f), listOf(m.at(0.95, 0.5), m.at(0.2, 0.5), m.at(0.6, 0.5)))
        assertEquals((3..14).toList(), PhotoThings.biggest(List(15) { it })); assertEquals(listOf(0, 1), PhotoThings.biggest(listOf(5, 9))); assertEquals(PhotoThings.LIMIT, PhotoThings.biggest(List(20) { 0 }).size)
    }

    private fun en(w: Int = 390, alto: Int = 844, letra: Float = 1f, tema: String = "sage", px: Float = 1f, block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) {
        val store = Store().apply { update { it.copy(themeKey = tema, animationsOn = false) } }
        setContent { EnHiloInterfaz { AllThisIosApp(store, Screen.PhotoProject(p.id)) } }
        espera("editor-vista"); onNodeWithTag("editor-grupo-zonas").performClick(); waitForIdle(); block()
    }
    private fun SkikoComposeUiTest.espera(tag: String) = waitUntil(timeoutMillis = 15_000) { hay(tag) }
    private fun SkikoComposeUiTest.lleva(tag: String): SemanticsNodeInteraction {
        val n = onNodeWithTag(tag).performScrollTo(); waitForIdle(); val panel = onNodeWithTag("editor-panel"); val caja = panel.fetchSemanticsNode().boundsInRoot; val s = n.fetchSemanticsNode(); val y = s.positionInRoot.y
        val by = if (y < caja.top) y - caja.top else maxOf(0f, minOf(y + s.size.height - caja.bottom, y - caja.top)); if (by != 0f) { panel.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, by) }; waitForIdle() }
        return n
    }
    private fun SkikoComposeUiTest.toca(tag: String) { lleva(tag).performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.hay(tag: String) = onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.texto(tag: String) = lleva(tag).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()
    private fun SkikoComposeUiTest.toque(x: Float, y: Float) { onNodeWithTag("editor-objetos-dibujo").performTouchInput { click(Offset(x * width, y * height)) }; waitForIdle() }
    private fun SkikoComposeUiTest.elegidos() = (0..3).filter { hay("editor-objeto-$it") && onNodeWithTag("editor-objeto-$it").fetchSemanticsNode().config[SemanticsProperties.Selected] }
    private fun SkikoComposeUiTest.busca() { toca("editor-zona-nueva-object"); espera("editor-objeto-0") }

    @Test fun sinVisionNoSeOfrece() { PhotoFinder.objects = null; en { assertTrue(hay("editor-zona-nueva-oval") && !hay("editor-zona-nueva-object")) } }

    @Test fun seEligeTocandoLaFoto() = en {
        val antes = h; busca(); assertTrue("4 objetos" in texto("editor-objetos-nota")); assertTrue(!hay("editor-zona-nueva-oval") && !hay("editor-zonas-dibujo") && !hay("editor-objetos-aviso")); lleva("editor-objetos-usar").assertIsNotEnabled()
        toque(0.2f, 0.5f); assertEquals(listOf(0), elegidos()); toque(0.45f, 0.6f); toque(0.55f, 0.6f); assertEquals(listOf(0, 1, 2), elegidos()); toque(0.2f, 0.5f); assertEquals(listOf(1, 2), elegidos()); toque(0.3f, 0.95f); assertEquals(listOf(1, 2), elegidos()); toque(0.35f, 0.5f); assertEquals(listOf(0, 1, 2), elegidos(), "por poco también vale"); toque(0.35f, 0.5f); assertTrue("Usar 2 objetos" in texto2("editor-objetos-usar")); assertEquals(antes, h, "aún no cambia nada")
        toca("editor-objetos-usar"); espera("editor-zona-elegida"); val z = zonas.single(); assertEquals(PhotoZone(ZoneKind.OBJECT, exposure = 0.5f, area = PhotoThings.join(listOf(cajaB, cajaA))), z); assertEquals(antes.states.size + 1, h.states.size, "es un paso"); assertTrue("Objeto 1" in texto("editor-zona-elegida")); assertTrue(!hay("editor-objetos-dibujo"))
        val f = entera(h.current); assertTrue(f.en(0.45, 0.6) > 110 && f.en(0.55, 0.6) > 110); assertEquals(listOf(100, 100), listOf(f.en(0.2, 0.5), f.en(0.7, 0.6)))
        // Otro: no se vuelve a buscar, y no sale elegido lo de antes.
        busca(); assertEquals(1, veces); assertEquals(emptyList(), elegidos()); toca("editor-objeto-0"); assertEquals(listOf(0), elegidos()); assertTrue("Usar este objeto" in texto2("editor-objetos-usar")); toca("editor-objetos-usar"); waitUntil(timeoutMillis = 15_000) { zonas.size == 2 }; assertEquals(bola, zonas[1].area); waitForIdle(); assertTrue("Objeto 2" in texto("editor-zona-elegida"))
        // Todo lo que se hace con el sujeto vale aquí.
        toca("editor-zona-fondo-quitar"); assertTrue(zonas.last().let { it.clears && it.invert && it.kind == ZoneKind.OBJECT && it.area == bola })
        onNodeWithTag("editor-deshacer").performClick(); waitForIdle(); onNodeWithTag("editor-deshacer").performClick(); waitForIdle(); assertEquals(1, zonas.size)
    }
    private fun SkikoComposeUiTest.texto2(tag: String): String { lleva(tag); return onNodeWithTag(tag).fetchSemanticsNode().let { n -> (n.config.getOrElseNullable(SemanticsProperties.Text) { null }?.joinToString() ?: "") + n.children.joinToString { c -> c.config.getOrElseNullable(SemanticsProperties.Text) { null }?.joinToString() ?: "" } } }

    /** El sujeto es todo lo que destaca: un objeto elegido no lo sustituye. */
    @Test fun elSujetoSeSigueBuscando() { PhotoFinder.answer = { _, _ -> aro to null }; en { busca(); toca("editor-objeto-0"); toca("editor-objetos-usar"); espera("editor-zona-elegida"); toca("editor-zona-nueva-subject"); waitUntil(timeoutMillis = 15_000) { zonas.size == 2 }; assertEquals(listOf(bola, aro), zonas.map { it.area }) } }

    @Test fun conLaFotoGiradaYRecortada() { guarda(PhotoEdit(turns = 1, aspect = "1:1")); en { busca(); val v = vista(h.current); val s = v.seen.first { it.index == 2 }; toque(s.x, s.y); toca("editor-objetos-usar"); espera("editor-zona-elegida"); assertEquals(bola, zonas.single().area) } }

    @Test fun conUnoSoloYaEstaElegido() {
        PhotoFinder.objects = { _, _ -> PhotoThings(listOf(bola), PhotoThings.MORE) to null }; en { busca(); assertTrue("un objeto" in texto("editor-objetos-nota")); assertTrue(PhotoThings.MORE in texto("editor-objetos-aviso")); assertEquals(listOf(0), elegidos()); toca("editor-objetos-cancelar"); assertTrue(hay("editor-zona-vacio") && zonas.isEmpty())
            busca(); assertEquals(listOf(0), elegidos(), "también la segunda vez"); toca("editor-objetos-usar"); espera("editor-zona-elegida"); assertEquals(bola, zonas.single().area) }
    }

    @Test fun siNadaDestacaSeDiceYSeReintenta() {
        PhotoFinder.objects = { _, _ -> null to PhotoThings.NOTHING }
        en { toca("editor-zona-nueva-object"); espera("editor-zona-buscar-error"); assertTrue(PhotoThings.NOTHING in texto("editor-zona-buscar-error")); PhotoFinder.objects = { _, _ -> cuatro to null }; toca("editor-zona-buscar-reintentar"); espera("editor-objeto-0"); assertTrue(!hay("editor-zona-buscar-error")) }
        PhotoFinder.objects = { _, _ -> error("roto") }; assertEquals("No se ha podido analizar la foto.", PhotoProjects.findThings("x") { true }.second); PhotoFinder.objects = { _, _ -> PhotoThings(emptyList()) to null }; assertNull(PhotoProjects.findThings("x") { true }.first)
        en { toca("editor-zona-nueva-object"); espera("editor-zona-buscar-error") }
    }

    /** Cancelar o irse a otro grupo: la búsqueda se entera, y lo que llega tarde no aparece. */
    @Test fun cancelarParaLaBusqueda() {
        for (sale in listOf(false, true)) { val paso = CountDownLatch(1); var sigue: Boolean? = null; PhotoFinder.objects = { _, go -> assertTrue(go()); paso.await(); sigue = go(); cuatro to null }
            en { val antes = h; toca("editor-zona-nueva-object"); espera("editor-zona-buscando"); assertTrue("objetos" in texto("editor-zona-buscando")); if (sale) onNodeWithTag("editor-grupo-color").performClick() else toca("editor-zona-buscar-cancelar"); waitForIdle(); paso.countDown(); waitUntil(timeoutMillis = 15_000) { sigue != null }; assertEquals(false, sigue); Thread.sleep(200); waitForIdle(); if (sale) { onNodeWithTag("editor-grupo-zonas").performClick(); waitForIdle() }; assertTrue(!hay("editor-objetos-nota") && hay("editor-zona-nueva-object")); assertEquals(antes, h) } }
    }

    /** Eligiendo, irse a otro grupo es cancelar; «Antes» solo tapa. */
    @Test fun irseEsCancelar() = en { val antes = h; busca(); toque(0.2f, 0.5f); onNodeWithTag("editor-grupo-color").performClick(); waitForIdle(); onNodeWithTag("editor-grupo-zonas").performClick(); waitForIdle(); assertTrue(!hay("editor-objetos-nota") && !hay("editor-objetos-dibujo") && hay("editor-zona-nueva-object")); assertEquals(antes, h) }

    /** Deshacer mientras se elige cambia lo que se ve: los objetos lo siguen, y uno que ya no se ve no queda elegido. */
    @Test fun deshacerMientrasSeElige() {
        guarda(PhotoEdit(aspect = "1:1", zoom = 3f, cx = 0.05f)); guarda(PhotoEdit())
        en { busca(); toque(0.2f, 0.5f); toque(0.45f, 0.6f); assertEquals(listOf(0, 1), elegidos()); onNodeWithTag("editor-deshacer").performClick(); waitUntil(timeoutMillis = 15_000) { !hay("editor-objeto-1") && hay("editor-objeto-0") }; assertEquals(listOf(0), elegidos()); assertTrue("Usar este objeto" in texto2("editor-objetos-usar")); toca("editor-objetos-usar"); espera("editor-zona-elegida"); assertEquals(bola, zonas.single().area) }
        guarda(PhotoEdit(aspect = "1:1", zoom = 6f, cx = 0.5f, cy = 1f)); en { toca("editor-zona-nueva-object"); waitUntil(timeoutMillis = 15_000) { hay("editor-objetos-nota") && "fuera de lo que se ve" in texto("editor-objetos-nota") }; lleva("editor-objetos-usar").assertIsNotEnabled(); toca("editor-objetos-cancelar"); assertTrue(hay("editor-zona-nueva-object")) }
    }

    /** Lo que sale elegido por ser lo único a la vista no sigue elegido cuando se ven más: ni al deshacer ni al volver a abrir. */
    @Test fun loQueNadieHaTocadoNoSeQuedaElegido() {
        guarda(PhotoEdit()); guarda(PhotoEdit(aspect = "1:1", zoom = 3f, cx = 0.05f))
        en { busca(); assertEquals(listOf(0), elegidos()); assertTrue("solo hay un objeto" in texto("editor-objetos-nota")); onNodeWithTag("editor-deshacer").performClick(); espera("editor-objeto-3"); assertEquals(emptyList(), elegidos())
            onNodeWithTag("editor-rehacer").performClick(); waitUntil(timeoutMillis = 15_000) { !hay("editor-objeto-1") && hay("editor-objeto-0") }; assertEquals(listOf(0), elegidos()); toca("editor-objetos-cancelar"); onNodeWithTag("editor-deshacer").performClick(); waitForIdle(); busca(); espera("editor-objeto-3"); assertEquals(emptyList(), elegidos())
            // Lo tocado sí se queda, aunque por medio haya sido lo único a la vista.
            onNodeWithTag("editor-rehacer").performClick(); waitUntil(timeoutMillis = 15_000) { !hay("editor-objeto-1") && hay("editor-objeto-0") }; toca("editor-objeto-0"); assertEquals(emptyList(), elegidos()); toca("editor-objeto-0"); onNodeWithTag("editor-deshacer").performClick(); espera("editor-objeto-3"); assertEquals(listOf(0), elegidos()); toque(0.2f, 0.5f); assertEquals(emptyList(), elegidos())
            toque(0.2f, 0.5f); onNodeWithTag("editor-rehacer").performClick(); waitUntil(timeoutMillis = 15_000) { !hay("editor-objeto-1") && hay("editor-objeto-0") }; onNodeWithTag("editor-deshacer").performClick(); espera("editor-objeto-3"); assertEquals(listOf(0), elegidos()) }
    }

    @Test fun conAntesPuestoSeVuelveALaFotoEditada() { guarda(PhotoEdit(exposure = 0.3f)); en { onNodeWithTag("editor-antes").performClick(); waitForIdle(); busca(); assertTrue(hay("editor-objetos-dibujo")); toque(0.2f, 0.5f); assertEquals(listOf(0), elegidos()); onNodeWithTag("editor-antes").performClick(); waitForIdle(); assertTrue(!hay("editor-objetos-dibujo")); onNodeWithTag("editor-antes").performClick(); waitForIdle(); assertEquals(listOf(0), elegidos()) } }

    /** «Reintentar» busca lo que ha fallado, aunque los objetos ya estuvieran encontrados y por medio se buscara otra cosa. */
    @Test fun reintentarBuscaObjetos() {
        PhotoFinder.answer = { _, _ -> aro to null }; PhotoFinder.objects = { _, _ -> veces++; PhotoThings(listOf(bola, cajaA)) to null }
        val base = List(6) { PhotoZone(exposure = 0.1f + it / 20f) }; guarda(PhotoEdit(zones = base))
        en { busca(); toca("editor-objetos-cancelar"); toca("editor-zona-nueva-subject"); waitUntil(timeoutMillis = 15_000) { zonas.size == 7 }; waitForIdle(); toca("editor-zona-duplicar"); assertEquals(8, zonas.size); onNodeWithTag("editor-deshacer").performClick(); waitForIdle(); busca(); toca("editor-objeto-0")
            // Con los dibujos parados, da tiempo a rehacer mientras se junta.
            val paso = CountDownLatch(1); val parado = CountDownLatch(1); val hilo = kotlin.concurrent.thread { kotlinx.coroutines.runBlocking { com.allthis.ios.data.PhotoRenders.look { parado.countDown(); paso.await() } } }; parado.await()
            try { toca("editor-objetos-usar"); lleva("editor-objetos-usar").assertIsNotEnabled(); toque(0.45f, 0.6f); assertEquals(listOf(0), elegidos(), "mientras se junta no cambia"); onNodeWithTag("editor-rehacer").performClick(); waitForIdle() } finally { paso.countDown(); hilo.join() }
            espera("editor-zona-buscar-error"); assertTrue("No se ha añadido" in texto("editor-zona-buscar-error")); assertEquals(8, zonas.size); toca("editor-zona-quitar"); assertEquals(1, veces); toca("editor-zona-buscar-reintentar"); espera("editor-objeto-0"); assertEquals(2, veces) }
    }

    @Test fun noCabenMasDeOcho() {
        val siete = List(7) { PhotoZone(exposure = 0.1f + it / 20f) }; guarda(PhotoEdit(zones = siete)); guarda(PhotoEdit(zones = siete + PhotoZone(ZoneKind.FADE, exposure = 0.2f))); p = p.copy(history = p.history.undo()); PhotoProjects.save(p).getOrThrow()
        en { busca(); toque(0.2f, 0.5f); onNodeWithTag("editor-rehacer").performClick(); waitForIdle(); lleva("editor-objetos-usar").assertIsNotEnabled(); onNodeWithTag("editor-deshacer").performClick(); waitForIdle(); lleva("editor-objetos-usar").assertIsEnabled(); toca("editor-objetos-usar"); waitUntil(timeoutMillis = 15_000) { zonas.size == 8 }; assertEquals(bola, zonas.last().area); waitForIdle(); onNodeWithTag("editor-zona-nueva-object").assertIsNotEnabled() }
    }

    /** Lo elegido se guarda, se reabre y se exporta igual. */
    @Test fun seGuardaYSeReabre() { val e = PhotoEdit(zones = listOf(PhotoZone(ZoneKind.OBJECT, exposure = 1f, area = PhotoThings.join(listOf(bola, cajaA))))); guarda(e); assertEquals(e, h.current.clamped()); val f = entera(h.current); val o = AppDisk.temp() + "/chica.jpg"; assertNull(PhotoProjects.renderSmall(p, h.current, 400, 1f, o)); val g = ImageIO.read(File(o)); for ((x, y) in listOf(0.2 to 0.5, 0.45 to 0.6, 0.55 to 0.6, 0.85 to 0.29, 0.05 to 0.05)) assertEquals(f.en(x, y).toFloat(), g.en(x, y).toFloat(), 3f, "$x $y"); assertEquals(listOf(200, 200, 100), listOf(f.en(0.2, 0.5), f.en(0.45, 0.6), f.en(0.55, 0.6))) }

    @Test fun cabeYSeCaptura() { org.junit.Assume.assumeTrue(System.getenv("SIN_CAPTURAS") == null); val mal = mutableListOf<String>()
        // Una mesa inventada, para verlo sobre algo con color.
        val im = BufferedImage(800, 600, BufferedImage.TYPE_INT_RGB); im.createGraphics().apply { setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON); color = Color(205, 190, 165); fillRect(0, 0, 800, 380); color = Color(130, 95, 70); fillRect(0, 380, 800, 220); color = Color(200, 90, 50); fillOval(60, 200, 200, 200); color = Color(60, 110, 140); fillRect(320, 250, 82, 200); color = Color(225, 200, 90); fillRect(402, 250, 79, 200); color = Color(40, 90, 60); stroke = java.awt.BasicStroke(50f); drawOval(615, 45, 130, 130); dispose() }
        p = PhotoProjects.create(archivo(im), "Ficticia", 1000).getOrThrow()
        fun SkikoComposeUiTest.foto(n: String) { waitForIdle(); Thread.sleep(300); waitForIdle(); File(out, "$n.png").writeBytes(Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        for ((w, a) in listOf(320 to 568, 430 to 932)) for (l in listOf(1f, 1.5f, 2f)) en(w, a, l, px = 2f) { val n = "${w}_letra${(l * 100).toInt()}"; busca(); toque(0.2f, 0.5f); toque(0.45f, 0.6f); foto("objeto_$n"); for (t in listOf("editor-objeto-0", "editor-objeto-3", "editor-objetos-usar", "editor-objetos-cancelar")) { val b = lleva(t).fetchSemanticsNode(); if (b.boundsInRoot.height < 88 || b.boundsInRoot.width < minOf(b.size.width, w * 2 - 64) - 1) mal += "$n $t: ${b.boundsInRoot} de ${b.size}" } }
        for (t in IosThemes.all) en(tema = t.key, px = 2f) { busca(); toque(0.2f, 0.5f); foto("objeto_tema_${t.key}") }
        assertTrue(mal.isEmpty(), mal.joinToString("\n"))
    }
}
