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
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.BrushMask
import com.allthis.ios.data.EditHistory
import com.allthis.ios.data.PhotoGeometry
import com.allthis.ios.data.PhotoWindow
import com.allthis.ios.data.PhotoZone
import com.allthis.ios.data.StrokeMaker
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
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Bloque 2d del editor de fotos: el sujeto y las personas. Vision solo existe en el iPhone: aquí la selección es de ejemplo. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class EditorSujetoTest {
    private val out = File("build/capturas-editor").apply { mkdirs() }
    private lateinit var p: PhotoProject
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    /** Un óvalo en el centro, con el borde suave. */
    private val area = ZoneArea.of(800, 600) { x, y -> (((1 - kotlin.math.hypot((x - 400) / 200f, (y - 300) / 200f)) * 10) + 0.5f).coerceIn(0f, 1f) }!!
    private val pedido = mutableListOf<Boolean>()

    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-sujeto").toFile().path); PhotoEngine.failWith = null; PhotoFinder.answer = { _, person -> synchronized(pedido) { pedido += person }; area to null }; p = PhotoProjects.create(gris(800, 600), "Ficticia", 1000).getOrThrow() }
    @After fun luego() { PhotoFinder.answer = null }

    private fun gris(w: Int, h: Int): String { val im = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB); im.createGraphics().apply { color = Color(100, 100, 100); fillRect(0, 0, w, h); dispose() }; return File(AppDisk.temp(), "gris-${System.nanoTime()}.png").also { ImageIO.write(im, "png", it) }.path.replace('\\', '/') }
    private fun raya(x0: Float, y0: Float, x1: Float, y1: Float, size: Float = 0.05f, soft: Float = 0f, erase: Boolean = false) = ZoneStroke(ZoneStroke.at(x0, y0) + ZoneStroke.at(x1, y1), size, soft, erase)
    private fun BufferedImage.en(x: Double, y: Double) = getRGB((x * width).toInt().coerceIn(0, width - 1), (y * height).toInt().coerceIn(0, height - 1)).let { (it shr 8) and 255 }
    private fun entera(e: PhotoEdit, q: PhotoProject = p): BufferedImage { val o = AppDisk.temp() + "/e-${System.nanoTime()}.jpg"; assertNull(PhotoEngine.render(PhotoProjects.original(q), PhotoGeometry.plan(q.width, q.height, e), 1f, o)); return ImageIO.read(File(o)) }
    private val h get() = PhotoProjects.load(p.id).project!!.history
    private val zonas get() = h.current.zones
    private fun guarda(e: PhotoEdit) { p = p.copy(history = p.history.push(e)); PhotoProjects.save(p).getOrThrow() }
    private fun sujeto(vararg s: ZoneStroke) = PhotoZone(ZoneKind.SUBJECT, exposure = 1f, strokes = s.toList(), area = area)

    @Test fun laSeleccionSeGuardaIgual() {
        val r = Random(4); for (n in listOf(1, 2, 200, 5000)) { val b = ByteArray(n) { when (r.nextInt(4)) { 0 -> 0; 1 -> -1; else -> r.nextInt(256).toByte() } }; assertTrue(b.contentEquals(ZoneArea.unpack(ZoneArea.pack(b), n))) }
        val todo = ByteArray(300_000) { if (it < 200_000) 0 else -1 }; val s = ZoneArea.pack(todo); assertTrue(s.length < 20, s); assertTrue(todo.contentEquals(ZoneArea.unpack(s, todo.size)))
        // Dañada: nunca más ni menos de lo que cabe.
        for (malo in listOf("", "%%%", s.dropLast(4), ZoneArea.pack(ByteArray(10)), "AP////8P", "Af//fw==", "/w==")) assertNull(ZoneArea.unpack(malo, 300_000), malo)
        assertTrue(!ZoneArea(999_999, 999_999, s).readable && !ZoneArea(0, 5, s).readable && area.readable); assertTrue(area.data.length < 40_000, "${area.data.length}")
        assertEquals(listOf(1f, 0f), listOf(area.at(0.5, 0.5), area.at(0.1, 0.1))); assertEquals(0.5f, area.at(0.75, 0.5), 0.06f); assertEquals(0f, area.at(-3.0, 9.0))
    }

    @Test fun loQueDaElSistemaSeAjusta() {
        assertNull(ZoneArea.of(0, 5) { _, _ -> 1f }); assertNull(ZoneArea.of(300, 300) { _, _ -> 0f }); assertNull(ZoneArea.of(300, 300) { _, _ -> Float.NaN }); assertNull(ZoneArea.of(300, 300) { x, y -> if (x == 0 && y < 3) 1f else 0.2f }, "tres puntos no son nadie")
        val g = ZoneArea.of(4000, 1000) { x, _ -> if (x < 1000) 1f else 0.004f }!!; assertEquals(2048 to 512, g.w to g.h); assertEquals(1f, g.at(0.2, 0.5)); assertEquals(0f, g.at(0.3, 0.5)); assertTrue(g.data.length < 20_000)
        // Puro ruido: no cabe con todo el detalle y baja, pero sigue valiendo.
        val r = Random(1); val ruido = ZoneArea.of(2048, 2048) { _, _ -> 0.1f + r.nextFloat() * 0.8f }!!; assertTrue(ruido.data.length <= ZoneArea.ROOM && ruido.w == 1024 && ruido.readable, "${ruido.w} ${ruido.data.length}")
    }

    @Test fun actuaSoloEnLoEncontradoYSeCorrige() {
        val a = entera(PhotoEdit(zones = listOf(sujeto()))); assertEquals(listOf(200, 100, 100), listOf(a.en(0.5, 0.5), a.en(0.1, 0.5), a.en(0.5, 0.05))); val f = entera(PhotoEdit(zones = listOf(sujeto().copy(invert = true)))); assertEquals(listOf(100, 200), listOf(f.en(0.5, 0.5), f.en(0.1, 0.5)))
        val c = entera(PhotoEdit(zones = listOf(sujeto(raya(0.05f, 0.1f, 0.2f, 0.1f), raya(0.5f, 0.3f, 0.5f, 0.7f, erase = true))))); assertEquals(listOf(200, 100, 200, 100), listOf(c.en(0.1, 0.1), c.en(0.5, 0.5), c.en(0.4, 0.5), c.en(0.1, 0.5)))
        // Borrar y volver a pintar; y medias tintas: la cuenta es la de pintar encima, en orden.
        val s = listOf(raya(0.3f, 0.5f, 0.7f, 0.5f, 0.05f, 1f, true), raya(0.4f, 0.55f, 0.8f, 0.55f, 0.05f, 1f)); val m = entera(PhotoEdit(zones = listOf(sujeto(*s.toTypedArray()))))
        for (i in 1..39) for (j in 15..45) { val x = i / 40.0; val y = j / 60.0; var k = area.at(x, y); for (q in s) { val b = BrushMask.of(listOf(q.copy(erase = false)), 800, 600).at(x, y * 0.75); k = if (q.erase) k * (1 - b) else k + (1 - k) * b }; val px = (x * 800).toInt() + 0.5; val py = (y * 600).toInt() + 0.5; if (abs(area.at(px / 800, py / 600) - area.at(x, y)) < 0.01f) assertEquals(100 + 100 * k, m.en(x, y).toFloat(), 6f, "$i $j") }
    }

    @Test fun vaConLaFotoYLaVistaEsLoQueSeExporta() {
        val q = PhotoProjects.create(gris(3200, 2400), "Grande", 1000).getOrThrow(); val z = sujeto(raya(0.1f, 0.2f, 0.4f, 0.4f, 0.05f, 0.6f)); val base = entera(PhotoEdit(zones = listOf(z)), q)
        for (e in listOf(PhotoEdit(), PhotoEdit(turns = 1), PhotoEdit(flip = true, straighten = 12f, zoom = 1.4f, aspect = "1:1"))) { val con = e.copy(zones = listOf(z)); val big = entera(con, q); val o = AppDisk.temp() + "/chica.jpg"; assertNull(PhotoProjects.renderSmall(q, con, 640, 1f, o)); val small = ImageIO.read(File(o)); val v = ZoneView(3200, 2400, e); var a = 0; var b = 0
            for (i in 1..49) for (j in 1..49) { a = maxOf(a, abs(small.en(i / 50.0, j / 50.0) - big.en(i / 50.0, j / 50.0))); val (x, y) = v.toPhoto(i / 50f, j / 50f); if (x in 0.01f..0.99f && y in 0.01f..0.99f) b = maxOf(b, abs(big.en(i / 50.0, j / 50.0) - base.en(x.toDouble(), y.toDouble()))) }
            println("SUJETO vista $a, giro $b"); assertTrue(a <= 6, "vista previa $a: $e"); assertTrue(b <= 6, "en la foto $b: $e") }
    }

    @Test fun enElArchivoVaUnaVez() {
        var hi = EditHistory(); for (i in 1..50) hi = hi.push(PhotoEdit(zones = listOf(sujeto(raya(0.1f, 0.1f, 0.2f, 0.2f)).copy(exposure = i / 50f), PhotoZone(ZoneKind.PERSON, warmth = 0.2f, area = area.copy())))); PhotoProjects.save(p.copy(history = hi)).getOrThrow(); assertEquals(hi, h)
        val f = File(PhotoProjects.dir(p.id), PhotoProjects.FILE).readText(); assertEquals(1, f.split(area.data).size - 1); assertEquals(1, Regex("\"points\"").findAll(f).count())
        // Dañada, no se aplica ni se pierde; un número que no existe tampoco cierra el proyecto.
        val malo = json.decodeFromString<EditHistory>("""{"states":[{"zones":[{"kind":"SUBJECT","exposure":1.0,"areaAt":0},{"kind":"PERSON","exposure":1.0,"areaAt":7}]}],"at":0,"areas":[{"w":80,"h":60,"data":"roto"}]}""").sane().current.clamped(); assertEquals("roto", malo.zones[0].area!!.data); assertNull(malo.zones[1].area); assertNull(PhotoGeometry.plan(80, 60, malo).zones)
        assertNull(PhotoZone(ZoneKind.BRUSH, area = area).clamped().area); assertTrue(PhotoEdit(zones = listOf(sujeto())).look().zones.isEmpty(), "no se copia a otra foto")
    }

    @Test fun seBuscaEnLaFotoEntera() {
        val q = PhotoProjects.create(gris(3000, 1500), "Grande", 1000).getOrThrow(); var visto: Pair<Int, Int>? = null; PhotoFinder.answer = { f, _ -> visto = PhotoEngine.size(f); area to null }; assertEquals(area to null, PhotoProjects.findArea(PhotoProjects.findSource(q), false)); assertEquals(2400 to 1200, visto)
        PhotoFinder.answer = { _, _ -> error("roto") }; assertEquals(null to "No se ha podido analizar la foto.", PhotoProjects.findArea(PhotoProjects.original(q), true))
    }

    private fun en(w: Int = 390, alto: Int = 844, letra: Float = 1f, tema: String = "sage", px: Float = 1f, block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) {
        val store = Store().apply { update { it.copy(themeKey = tema, animationsOn = false) } }
        setContent { EnHiloInterfaz { AllThisIosApp(store, Screen.PhotoProject(p.id)) } }
        espera("editor-vista"); onNodeWithTag("editor-grupo-zonas").performClick(); waitForIdle(); block()
    }
    private fun SkikoComposeUiTest.espera(tag: String) = waitUntil(timeoutMillis = 15_000) { onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    private fun SkikoComposeUiTest.lleva(tag: String): SemanticsNodeInteraction {
        val n = onNodeWithTag(tag).performScrollTo(); waitForIdle(); val panel = onNodeWithTag("editor-panel"); val caja = panel.fetchSemanticsNode().boundsInRoot; val s = n.fetchSemanticsNode(); val y = s.positionInRoot.y
        val by = if (y < caja.top) y - caja.top else maxOf(0f, minOf(y + s.size.height - caja.bottom, y - caja.top)); if (by != 0f) { panel.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, by) }; waitForIdle() }
        return n
    }
    private fun SkikoComposeUiTest.toca(tag: String) { lleva(tag).performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.pon(tag: String, v: Float) { lleva(tag).performSemanticsAction(SemanticsActions.SetProgress) { it(v) }; waitForIdle() }
    private fun SkikoComposeUiTest.hay(tag: String) = onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    /** Arrastra desde un punto de la foto (en partes) lo que se diga (en partes). */
    private fun SkikoComposeUiTest.arrastra(x: Float, y: Float, dx: Float, dy: Float) { onNodeWithTag("editor-zonas-dibujo").performTouchInput { val a = Offset(x * width, y * height); down(a); repeat(10) { moveBy(Offset(dx * width / 10, dy * height / 10)) }; up() }; waitForIdle() }
    private fun SkikoComposeUiTest.pulsa(tag: String) { onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick) { it() }; waitForIdle() }
    private fun SkikoComposeUiTest.dedo(block: androidx.compose.ui.test.TouchInjectionScope.() -> Unit) { onNodeWithTag("editor-zonas-dibujo").performTouchInput(block); waitForIdle() }
    private fun SkikoComposeUiTest.texto() = lleva("editor-zona-elegida").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()

    @Test fun sinVisionNoSeOfrece() { PhotoFinder.answer = null; en { assertTrue(hay("editor-zona-nueva-oval") && !hay("editor-zona-nueva-subject") && !hay("editor-zona-nueva-person")) } }

    @Test fun seEncuentraYSeCorrigeConElDedo() = en {
        toca("editor-zona-nueva-subject"); espera("editor-zona-elegida"); assertEquals(PhotoZone(ZoneKind.SUBJECT, exposure = 0.5f, area = area), zonas.single()); assertEquals(2, h.states.size, "es un paso"); assertTrue("Sujeto 1" in texto()); assertTrue(!hay("editor-zona-x"))
        // Pintar añade, borrar quita (también sin haber pintado antes) y deshacer lo devuelve.
        toca("editor-pincel-borrar"); arrastra(0.4f, 0.5f, 0.2f, 0f); assertTrue(zonas[0].strokes.single().erase); assertEquals(100, entera(h.current).en(0.5, 0.5)); toca("editor-pincel-pintar"); arrastra(0.1f, 0.1f, 0.1f, 0f); assertTrue(entera(h.current).en(0.15, 0.1) > 130)
        onNodeWithTag("editor-deshacer").performClick(); waitForIdle(); onNodeWithTag("editor-deshacer").performClick(); waitForIdle(); assertTrue(zonas[0].strokes.isEmpty() && zonas[0].area == area)
        toca("editor-zona-invertir"); assertTrue(zonas[0].invert && "actúa en el fondo. Pinta para quitar el efecto" in texto())
        // Otra vez el sujeto: ya está encontrado. La persona, no.
        toca("editor-zona-nueva-subject"); assertEquals(2, zonas.size); assertEquals(listOf(false), pedido.toList()); toca("editor-zona-nueva-person"); waitUntil(timeoutMillis = 15_000) { zonas.size == 3 }; assertEquals(listOf(false, true), pedido.toList()); assertEquals(ZoneKind.PERSON, zonas[2].kind); waitForIdle(); assertTrue("Persona 1" in texto())
        pon("editor-zona-light", 0f); assertTrue("Mueve un mando" in texto())
    }

    @Test fun siNoHayNadieSeDiceYSeReintenta() {
        PhotoFinder.answer = { _, _ -> null to "No se ha encontrado a ninguna persona." }
        en { val antes = h; toca("editor-zona-nueva-person"); espera("editor-zona-buscar-error"); assertEquals(antes, h); assertTrue("ninguna persona" in lleva("editor-zona-buscar-error").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString())
            PhotoFinder.answer = { _, q -> pedido += q; area to null }; toca("editor-zona-buscar-reintentar"); espera("editor-zona-elegida"); assertEquals(ZoneKind.PERSON, zonas.single().kind); assertEquals(listOf(true), pedido.toList()); assertTrue(!hay("editor-zona-buscar-error")) }
    }

    /** Cancelar o irse a otro grupo: lo que llega tarde no se pone. */
    @Test fun loQueLlegaTardeNoSePone() {
        for (sale in listOf(false, true)) { val paso = CountDownLatch(1); PhotoFinder.answer = { _, _ -> paso.await(); area to null }
            en { val antes = h; toca("editor-zona-nueva-subject"); espera("editor-zona-buscando"); onNodeWithTag("editor-zona-nueva-oval").assertIsNotEnabled(); if (sale) onNodeWithTag("editor-grupo-color").performClick() else toca("editor-zona-buscar-cancelar"); waitForIdle(); paso.countDown(); Thread.sleep(500); waitForIdle(); assertEquals(antes, h)
                if (sale) { onNodeWithTag("editor-grupo-zonas").performClick(); waitForIdle() }; assertTrue(!hay("editor-zona-buscando")); onNodeWithTag("editor-zona-nueva-oval").assertIsEnabled() } }
    }

    /** Lo que se cambia mientras se busca no se pierde. */
    @Test fun seguirEditandoMientrasBusca() {
        guarda(PhotoEdit(zones = listOf(PhotoZone(exposure = 0.3f)))); val paso = CountDownLatch(1); PhotoFinder.answer = { _, _ -> paso.await(); area to null }
        en { toca("editor-zona-nueva-subject"); espera("editor-zona-buscando"); pon("editor-zona-warmth", 0.5f); paso.countDown(); waitUntil(timeoutMillis = 15_000) { zonas.size == 2 }; assertEquals(0.5f, zonas[0].warmth); assertEquals(area, zonas[1].area); assertTrue(PhotoProjects.intact(p)) }
    }

    /** Con el dedo puesto se espera a que lo levante: el trazo queda entero y son dos pasos. */
    @Test fun noCortaElTrazoQueSeEstaPintando() {
        guarda(PhotoEdit(zones = listOf(PhotoZone(ZoneKind.BRUSH, exposure = 1f)))); val paso = CountDownLatch(1); PhotoFinder.answer = { _, _ -> paso.await(); area to null }
        en { toca("editor-zona-nueva-subject"); espera("editor-zona-buscando"); dedo { down(Offset(width * 0.1f, height * 0.5f)); moveBy(Offset(width * 0.2f, 0f)) }; paso.countDown(); Thread.sleep(500); waitForIdle(); assertEquals(1, zonas.size)
            dedo { moveBy(Offset(width * 0.5f, 0f)); up() }; waitUntil(timeoutMillis = 15_000) { zonas.size == 2 }; val s = zonas[0].strokes.single(); assertEquals(8000f, s.points[s.points.size - 2].toFloat(), 100f); assertEquals(4, h.states.size); onNodeWithTag("editor-deshacer").performClick(); waitForIdle(); assertEquals(listOf(s), zonas.single().strokes) }
    }

    /** Buscar tarda: mientras tanto la foto se sigue viendo al día, y tras cancelar también. */
    @Test fun laVistaNoSeParaMientrasBusca() {
        guarda(PhotoEdit(zones = listOf(pincelTodo()))); val paso = CountDownLatch(1); PhotoFinder.answer = { _, _ -> paso.await(); area to null }
        en { fun luz() = onNodeWithTag("editor-vista").captureToImage().asSkiaBitmap().let { it.getColor(it.width / 2, it.height / 2) and 255 }
            try { toca("editor-zona-nueva-subject"); espera("editor-zona-buscando"); pon("editor-zona-light", 1f); waitUntil(timeoutMillis = 15_000) { luz() > 180 }; toca("editor-zona-buscar-cancelar"); pon("editor-zona-light", 0f); waitUntil(timeoutMillis = 15_000) { luz() < 110 } } finally { paso.countDown() } }
    }
    private fun pincelTodo() = PhotoZone(ZoneKind.BRUSH, strokes = listOf(raya(0f, 0.5f, 1f, 0.5f, 0.3f)))

    /** «Ver» la exportación también es salir de «Zonas». */
    @Test fun verLaExportacionParaLaBusqueda() {
        val paso = CountDownLatch(1); PhotoFinder.answer = { _, _ -> paso.await(); area to null }
        en { onNodeWithTag("editor-grupo-exportar").performClick(); waitForIdle(); toca("editor-a-fotos"); espera("editor-exportada"); onNodeWithTag("editor-grupo-zonas").performClick(); waitForIdle(); val antes = h; toca("editor-zona-nueva-subject"); espera("editor-zona-buscando"); onNodeWithTag("editor-resultado-ver").performClick(); waitForIdle(); paso.countDown(); Thread.sleep(500); waitForIdle(); assertEquals(antes, h); assertTrue(hay("editor-exportada")) }
    }

    @Test fun losLimitesSeDicen() {
        val siete = List(7) { PhotoZone(exposure = 0.1f + it / 20f) }; guarda(PhotoEdit(zones = siete)); guarda(PhotoEdit(zones = siete + PhotoZone(ZoneKind.FADE, exposure = 0.2f))); p = p.copy(history = p.history.undo()); PhotoProjects.save(p).getOrThrow(); val paso = CountDownLatch(1); PhotoFinder.answer = { _, _ -> paso.await(); area to null }
        en { toca("editor-zona-nueva-subject"); espera("editor-zona-buscando"); lleva("editor-zona-duplicar").assertIsNotEnabled(); onNodeWithTag("editor-rehacer").performClick(); waitForIdle(); paso.countDown(); espera("editor-zona-buscar-error"); assertEquals(8, zonas.size); assertTrue("No se ha añadido" in lleva("editor-zona-buscar-error").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()); lleva("editor-zona-buscar-reintentar").assertIsNotEnabled(); toca("editor-zona-quitar"); lleva("editor-zona-buscar-reintentar").assertIsEnabled() }
        val muchos = Array(ZoneStroke.LIMIT) { raya(0.1f, it / 200f, 0.2f, it / 200f) }; guarda(PhotoEdit(zones = listOf(sujeto(*muchos)))); en { assertTrue("Sujeto 1: no caben más trazos" in texto()) }; guarda(PhotoEdit(zones = listOf(sujeto(*muchos).copy(area = ZoneArea(8, 6, "roto"))))); en { assertTrue("No se puede leer" in texto()) }
    }

    @Test fun cabeYSeCaptura() {
        guarda(PhotoEdit(zones = listOf(sujeto()))); val mal = mutableListOf<String>()
        fun SkikoComposeUiTest.foto(n: String) { waitForIdle(); Thread.sleep(400); waitForIdle(); File(out, "$n.png").writeBytes(Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        for ((w, a) in listOf(320 to 568, 430 to 932)) for (l in listOf(1f, 1.5f, 2f)) { val paso = CountDownLatch(1); PhotoFinder.answer = { _, _ -> paso.await(); null to "No se ha encontrado a ninguna persona." }
            en(w, a, l, px = 2f) { val n = "${w}_letra${(l * 100).toInt()}"; foto("sujeto_$n"); fun mira(t: String) { val b = lleva(t).fetchSemanticsNode(); if (b.boundsInRoot.height < 88 || b.boundsInRoot.width < b.size.width - 1) mal += "$n $t: ${b.boundsInRoot} de ${b.size}" }
                mira("editor-zona-nueva-subject"); toca("editor-zona-nueva-person"); espera("editor-zona-buscando"); mira("editor-zona-buscar-cancelar"); foto("sujeto_busca_$n"); paso.countDown(); espera("editor-zona-buscar-error"); mira("editor-zona-buscar-reintentar"); foto("sujeto_error_$n") } }
        for (t in IosThemes.all) en(tema = t.key, px = 2f) { foto("sujeto_tema_${t.key}") }
        assertTrue(mal.isEmpty(), mal.joinToString("\n"))
    }
}
