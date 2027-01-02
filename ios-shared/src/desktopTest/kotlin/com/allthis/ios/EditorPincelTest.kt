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
import com.allthis.ios.data.PhotoProject
import com.allthis.ios.data.PhotoProjects
import com.allthis.ios.data.Store
import com.allthis.ios.ui.IosThemes
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import kotlinx.serialization.json.Json
import org.junit.Before
import org.junit.Test
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Bloque 2d del editor de fotos: el pincel de las zonas. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class EditorPincelTest {
    private val out = File("build/capturas-editor").apply { mkdirs() }
    private lateinit var p: PhotoProject
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-pincel").toFile().path); PhotoEngine.failWith = null; p = PhotoProjects.create(gris(800, 600), "Ficticia", 1000).getOrThrow() }

    private fun gris(w: Int, h: Int): String { val im = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB); im.createGraphics().apply { color = Color(100, 100, 100); fillRect(0, 0, w, h); dispose() }; return File(AppDisk.temp(), "gris-${System.nanoTime()}.png").also { ImageIO.write(im, "png", it) }.path.replace('\\', '/') }
    private fun raya(x0: Float, y0: Float, x1: Float, y1: Float, size: Float = 0.05f, soft: Float = 0f, erase: Boolean = false) = ZoneStroke(ZoneStroke.at(x0, y0) + ZoneStroke.at(x1, y1), size, soft, erase)
    private fun pincel(vararg s: ZoneStroke) = PhotoZone(ZoneKind.BRUSH, exposure = 1f, strokes = s.toList())
    private fun BufferedImage.en(x: Double, y: Double) = getRGB((x * width).toInt().coerceIn(0, width - 1), (y * height).toInt().coerceIn(0, height - 1)).let { (it shr 8) and 255 }
    private fun entera(e: PhotoEdit, q: PhotoProject = p): BufferedImage { val o = AppDisk.temp() + "/e-${System.nanoTime()}.jpg"; assertNull(PhotoEngine.render(PhotoProjects.original(q), PhotoGeometry.plan(q.width, q.height, e), 1f, o)); return ImageIO.read(File(o)) }
    private val h get() = PhotoProjects.load(p.id).project!!.history
    private val zonas get() = h.current.zones
    private fun guarda(e: PhotoEdit) { p = p.copy(history = p.history.push(e)); PhotoProjects.save(p).getOrThrow() }
    private fun azar(n: Int, semilla: Int = 3) = Random(semilla).let { r -> List(n) { ZoneStroke(List(2 * (1 + r.nextInt(30))) { r.nextInt(10_000) }, 0.01f + r.nextFloat() * 0.1f, r.nextFloat(), r.nextInt(4) == 0) } }

    @Test fun pintaBorraYNoCuentaDoble() {
        val im = entera(PhotoEdit(zones = listOf(pincel(raya(0.25f, 0.5f, 0.75f, 0.5f))))); assertEquals(listOf(200, 200, 200, 100, 100), listOf(im.en(0.25, 0.5), im.en(0.5, 0.5), im.en(0.5, 0.5 + 34 / 600.0), im.en(0.5, 0.5 + 46 / 600.0), im.en(0.15, 0.5)))
        val m = BrushMask.of(listOf(raya(0.25f, 0.5f, 0.75f, 0.5f)), 800, 600); assertEquals(1f, m.at(0.5, 0.375)); assertEquals(0f, m.at(0.5, 0.1))
        // El mismo trazo yendo y volviendo es el mismo; dos trazos suaves sí se suman, sin pasar de uno.
        val suave = raya(0.25f, 0.5f, 0.75f, 0.5f, soft = 1f); val borde = 0.375 + 0.025; val una = BrushMask.of(listOf(suave), 800, 600).at(0.5, borde); assertEquals(una, BrushMask.of(listOf(suave.copy(points = suave.points + suave.points.take(2) + suave.points)), 800, 600).at(0.5, borde), 0.0001f); val dos = BrushMask.of(listOf(suave, suave), 800, 600).at(0.5, borde); assertTrue(una in 0.3f..0.7f && dos > una + 0.1f && dos < 1f, "$una $dos")
        val b = entera(PhotoEdit(zones = listOf(pincel(raya(0.25f, 0.5f, 0.75f, 0.5f), raya(0.5f, 0.4f, 0.5f, 0.6f, erase = true))))); assertEquals(100, b.en(0.5, 0.5)); assertEquals(200, b.en(0.3, 0.5)); val r = entera(PhotoEdit(zones = listOf(pincel(raya(0.25f, 0.5f, 0.75f, 0.5f)).copy(invert = true)))); assertEquals(100, r.en(0.5, 0.5)); assertEquals(200, r.en(0.5, 0.1))
    }

    @Test fun vaConLaFotoYLaVistaEsLoQueSeExporta() {
        val q = PhotoProjects.create(gris(3200, 2400), "Grande", 1000).getOrThrow(); val z = pincel(raya(0.2f, 0.3f, 0.7f, 0.6f, 0.08f, 0.6f), raya(0.6f, 0.2f, 0.6f, 0.9f, 0.05f, 0.8f), raya(0.3f, 0.5f, 0.8f, 0.4f, 0.03f, 0.7f, true)); val base = entera(PhotoEdit(zones = listOf(z)), q)
        for (e in listOf(PhotoEdit(), PhotoEdit(turns = 1), PhotoEdit(flip = true, straighten = 12f, zoom = 1.4f, aspect = "1:1"))) { val con = e.copy(zones = listOf(z)); val big = entera(con, q); val o = AppDisk.temp() + "/chica.jpg"; assertNull(PhotoProjects.renderSmall(q, con, 640, 1f, o)); val small = ImageIO.read(File(o)); val v = ZoneView(3200, 2400, e); var a = 0; var b = 0
            for (i in 1..49) for (j in 1..49) { a = maxOf(a, abs(small.en(i / 50.0, j / 50.0) - big.en(i / 50.0, j / 50.0))); val (x, y) = v.toPhoto(i / 50f, j / 50f); if (x in 0.01f..0.99f && y in 0.01f..0.99f) b = maxOf(b, abs(big.en(i / 50.0, j / 50.0) - base.en(x.toDouble(), y.toDouble()))) }
            assertTrue(a <= 5, "vista previa $a: $e"); assertTrue(b <= 5, "en la foto $b: $e") }
        val o = AppDisk.temp() + "/t.jpg"; assertNull(PhotoProjects.renderClose(q, PhotoEdit(zones = listOf(z)), PhotoWindow(1000, 900, 300, 200), o)); val t = ImageIO.read(File(o)); for (x in 0 until 300 step 11) for (y in 0 until 200 step 9) assertTrue(abs(((t.getRGB(x, y) shr 8) and 255) - ((base.getRGB(1000 + x, 900 + y) shr 8) and 255)) <= 3)
    }

    /** Aprovechar lo ya calculado no puede cambiar el resultado, se pinte, se deshaga o se cambie de foto. */
    @Test fun lasMascarasGuardadasNoCambianNada() {
        val l = azar(14); fun muestra(m: BrushMask) = List(400) { m.at((it % 20) / 20.0, (it / 20) / 20.0) }
        val poco = (1..14).map { muestra(BrushMask.of(l.take(it), 800, 600)) }
        fun olvida() = repeat(3) { BrushMask.of(azar(3, 90 + it), 640, 480) }
        for (n in listOf(14, 3, 9, 1)) { olvida(); assertEquals(poco[n - 1], muestra(BrushMask.of(l.take(n), 800, 600)), "$n") }; assertTrue(muestra(BrushMask.of(l, 600, 800)) != poco[13]); assertEquals(0f, BrushMask.of(emptyList(), 800, 600).at(0.3, 0.3))
    }

    @Test fun elDedoSeApuntaSinPuntosDeMas() {
        val m = StrokeMaker(800, 600, 0.05f, 0.5f, false); assertTrue(m.add(0.1f, 0.5f)); assertTrue(!m.add(0.1005f, 0.5f)); for (i in 1..800) m.add(0.1f + i * 0.001f, 0.5f); assertEquals(1, m.strokes.size); assertTrue(m.strokes[0].count in 50..90, "${m.strokes[0].count}")
        // Un gesto larguísimo sigue en otro trazo, unido al anterior.
        val fino = StrokeMaker(800, 600, 0.005f, 0f, true); for (i in 0..1500) fino.add((i % 100) / 100f, i / 1500f); val s = fino.strokes; assertTrue(s.size >= 3 && s.all { it.count <= ZoneStroke.MAX_POINTS && it.erase }, "${s.map { it.count }}"); s.zipWithNext().forEach { (a, b) -> assertEquals(a.points.takeLast(2), b.points.take(2)) }
    }

    @Test fun enElArchivoCadaTrazoVaUnaVez() {
        val l = azar(60); var hi = EditHistory(); for (i in 1..60) hi = hi.push(PhotoEdit(zones = listOf(PhotoZone(exposure = 0.2f), pincel(*l.take(i).toTypedArray())))); hi = hi.undo()
        guarda(PhotoEdit()); PhotoProjects.save(p.copy(history = hi)).getOrThrow(); assertEquals(hi, h); val f = File(PhotoProjects.dir(p.id), PhotoProjects.FILE).readText(); assertEquals(60, Regex("\"points\"").findAll(f).count()); assertTrue(f.length < 120_000, "${f.length}")
        // Un número de trazo que no existe se salta; lo demás se abre. Y un historial de antes, también.
        val malo = json.decodeFromString<EditHistory>("""{"states":[{"zones":[{"kind":"BRUSH","exposure":1.0,"marks":[0,7,-1]}]}],"at":0,"strokes":[{"points":[10,10,999999,5,3],"size":9.0}]}"""); val z = malo.sane().current.clamped().zones.single(); assertEquals(1, z.strokes.size); assertEquals(listOf(10, 10, ZoneStroke.HIGH, 5), z.strokes[0].points); assertEquals(ZoneStroke.MAX, z.strokes[0].size); assertTrue(z.marks.isEmpty())
        assertEquals(EditHistory(listOf(PhotoEdit(), PhotoEdit(exposure = 1f)), 1), json.decodeFromString<EditHistory>("""{"states":[{},{"exposure":1.0}],"at":1}"""))
        assertNull(PhotoGeometry.plan(80, 60, PhotoEdit(zones = listOf(pincel()))).zones, "sin pintar no hay nada que hacer"); assertEquals(ZoneStroke.LIMIT, PhotoEdit(zones = listOf(pincel(*Array(300) { l[it % 60] }))).clamped().zones[0].strokes.size)
    }

    @Test fun pintarSigueSiendoRapidoConMuchosTrazos() {
        val l = azar(ZoneStroke.LIMIT - 1); BrushMask.of(l, 4000, 3000); val nuevo = raya(0.1f, 0.1f, 0.9f, 0.9f, 0.1f, 0.5f); val t0 = System.nanoTime()
        repeat(20) { i -> BrushMask.of(l + nuevo.copy(points = nuevo.points + ZoneStroke.at(0.1f + i * 0.04f, 0.5f)), 4000, 3000) }; val ms = (System.nanoTime() - t0) / 20_000_000.0; println("PINCEL $ms ms por movimiento"); assertTrue(ms < 60, "$ms ms")
    }

    private fun olvida() { val otros = azar(3, 77); BrushMask.forget(); repeat(2) { BrushMask.of(otros.take(it + 2), 640, 480) } }
    private fun muestra(m: BrushMask) = List(2500) { m.at((it % 50) / 50.0, (it / 50) / 50.0) }

    /** Con varios pinceles, mover un mando no vuelve a calcular ninguno; y un trazo a medias no echa a los demás. */
    @Test fun cadaPincelGuardaElSuyo() {
        val z = List(4) { azar(20, 10 + it) }; val m = z.map { BrushMask.of(it, 800, 600, 4) }; z.forEachIndexed { i, l -> assertSame(m[i], BrushMask.of(l, 800, 600, 4)) }
        val s = raya(0.1f, 0.1f, 0.2f, 0.2f); val maker = StrokeMaker(800, 600, 0.05f, 0.5f, false); for (i in 0..30) { maker.add(i / 30f, 0.5f); BrushMask.of(z[0] + maker.strokes, 800, 600, 4); for (j in 1..3) assertSame(m[j], BrushMask.of(z[j], 800, 600, 4), "$i $j") }; assertSame(m[0], BrushMask.of(z[0], 800, 600, 4), "deshacer")
        // Pintar luego en otro tampoco: lo de debajo de su trazo sigue a mano.
        val largo = azar(ZoneStroke.LIMIT - 1, 5); BrushMask.of(largo, 800, 600, 4); for (j in 1..3) BrushMask.of(z[j], 800, 600, 4); val t0 = System.nanoTime(); repeat(20) { BrushMask.of(largo + s.copy(points = s.points + ZoneStroke.at(it / 20f, 0.7f)), 800, 600, 4); for (j in 1..3) assertSame(m[j], BrushMask.of(z[j], 800, 600, 4)) }; val ms = (System.nanoTime() - t0) / 20_000_000.0; println("PINCEL VARIOS $ms ms"); assertTrue(ms < 60, "$ms ms")
    }

    /** Pintar punto a punto da lo mismo que calcular el trazo entero, también si crece hacia todos los lados o se hace muy largo. */
    @Test fun puntoAPuntoEsLoMismo() {
        val base = azar(5); val r = Random(8); val puntos = List(60) { r.nextInt(-2000, 12_000) to r.nextInt(-2000, 12_000) }.sortedBy { (x, y) -> abs(x - 5000) + abs(y - 5000) }.flatMap { listOf(it.first, it.second) }
        for (borra in listOf(false, true)) { val s = ZoneStroke(puntos, 0.07f, 0.8f, borra); val poco = (1..60).map { muestra(BrushMask.of(base + s.copy(points = puntos.take(it * 2)), 800, 600)) }; for (n in listOf(60, 31, 1)) { olvida(); assertEquals(poco[n - 1], muestra(BrushMask.of(base + s.copy(points = puntos.take(n * 2)), 800, 600)), "$n") } }
        // Otro tamaño con los mismos puntos es otro trazo.
        val a = raya(0.2f, 0.5f, 0.8f, 0.5f, 0.05f); BrushMask.of(listOf(a), 800, 600); val b = muestra(BrushMask.of(listOf(a.copy(size = 0.1f)), 800, 600)); olvida(); assertEquals(muestra(BrushMask.of(listOf(a.copy(size = 0.1f)), 800, 600)), b)
    }

    @Test fun unGestoMuyLargoNoDejaManchaEnLaUnion() {
        val m = StrokeMaker(1000, 1000, 0.02f, 1f, false); for (i in 0..450) m.add(0.05f + i * 0.0045f % 0.9f, 0.1f + (i * 0.0045f / 0.9f).toInt() * 0.2f); val l = m.strokes; assertEquals(2, l.size); val corte = l[1].points.take(2)
        val k = BrushMask.of(l, 1000, 1000); val y = corte[1] / 10_000.0 + 0.01; val x = corte[0] / 10_000.0; assertEquals(k.at(x - 0.1, y), k.at(x, y), 0.03f); assertTrue(k.at(x, y) in 0.3f..0.7f, "${k.at(x, y)}")
        // Dos trazos cortos que se tocan son dos.
        val c = ZoneStroke(listOf(2000, 5000, 5000, 5000), 0.02f, 1f); val d = c.copy(points = listOf(5000, 5000, 8000, 5000)); val dos = BrushMask.of(listOf(c, d), 1000, 1000); assertTrue(dos.at(0.5, 0.51) > dos.at(0.3, 0.51) + 0.1f)
    }

    @Test fun losPasosCompartenSusTrazos() {
        val z = pincel(*azar(30).toTypedArray()); val a = EditHistory().push(PhotoEdit(zones = listOf(z))); val b = a.push(a.current.copy(zones = listOf(a.current.zones[0].copy(warmth = 0.4f)))); z.strokes.forEachIndexed { i, s -> assertSame(s, b.states[1].zones[0].strokes[i]); assertSame(s, b.states[2].zones[0].strokes[i]) }
        assertEquals(z.strokes[0], z.strokes[0].copy()); assertEquals(z.strokes[0].hashCode(), z.strokes[0].copy().hashCode()); assertTrue(ZoneStroke(listOf(1, 2, 3), Float.NaN, 7f).clamped() == ZoneStroke(listOf(1, 2), 0.05f, 1f))
    }

    /** En una panorámica, irse lejos por fuera de la foto no pinta dentro. */
    @Test fun fueraDeUnaPanoramicaNoPinta() { val m = StrokeMaker(10_000, 2000, 0.2f, 0f, false); m.add(0.2f, 2.5f); m.add(0.8f, 2.5f); val k = BrushMask.of(m.strokes, 10_000, 2000); assertEquals(0f, k.at(0.5, 0.199)); assertEquals(0f, k.at(0.5, 0.1)) }

    @Test fun elTrazoLargoYGordoNoSeAtasca() {
        val r = Random(2); val todo = List(400) { listOf(r.nextInt(10_000), r.nextInt(10_000)) }.flatten(); BrushMask.of(listOf(ZoneStroke(todo.take(760), 0.3f)), 4000, 3000); val t0 = System.nanoTime()
        for (n in 381..400) BrushMask.of(listOf(ZoneStroke(todo.take(n * 2), 0.3f)), 4000, 3000); val ms = (System.nanoTime() - t0) / 20_000_000.0; println("PINCEL GORDO $ms ms por movimiento"); assertTrue(ms < 120, "$ms ms")
    }

    private fun en(w: Int = 390, alto: Int = 844, letra: Float = 1f, tema: String = "sage", px: Float = 1f, block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) {
        val store = Store().apply { update { it.copy(themeKey = tema, animationsOn = false) } }
        setContent { EnHiloInterfaz { AllThisIosApp(store, Screen.PhotoProject(p.id)) } }
        espera("editor-vista"); irAFoto("zonas"); waitForIdle(); block()
    }
    private fun SkikoComposeUiTest.espera(tag: String) = waitUntil(timeoutMillis = 15_000) { onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    private fun SkikoComposeUiTest.lleva(tag: String): SemanticsNodeInteraction {
        val n = onNodeWithTag(tag).performScrollTo(); waitForIdle(); val panel = onNodeWithTag("editor-panel"); val caja = panel.fetchSemanticsNode().boundsInRoot; val s = n.fetchSemanticsNode(); val y = s.positionInRoot.y
        val by = if (y < caja.top) y - caja.top else maxOf(0f, minOf(y + s.size.height - caja.bottom, y - caja.top)); if (by != 0f) { panel.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, by) }; waitForIdle() }
        return n
    }
    private fun SkikoComposeUiTest.toca(tag: String) { if (tag.startsWith("editor-efecto-")) return irASeccion(tag); if (tag.startsWith("editor-grupo-")) return irAFoto(tag.removePrefix("editor-grupo-")); lleva(tag).performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.pon(tag: String, v: Float) { lleva(tag).performSemanticsAction(SemanticsActions.SetProgress) { it(v) }; waitForIdle() }
    private fun SkikoComposeUiTest.hay(tag: String) = onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    /** Arrastra desde un punto de la foto (en partes) lo que se diga (en partes). */
    private fun SkikoComposeUiTest.arrastra(x: Float, y: Float, dx: Float, dy: Float) { onNodeWithTag("editor-zonas-dibujo").performTouchInput { val a = Offset(x * width, y * height); down(a); repeat(10) { moveBy(Offset(dx * width / 10, dy * height / 10)) }; up() }; waitForIdle() }
    @Test fun conElDedo() = en {
        toca("editor-zona-nueva-brush"); assertTrue(zonas[0].strokes.isEmpty()); arrastra(0.3f, 0.5f, 0.4f, 0f); assertEquals(1, zonas[0].strokes.size); assertEquals(3, h.states.size, "un trazo es un paso"); val s = zonas[0].strokes[0]
        assertEquals(3000f, s.points[0].toFloat(), 100f); assertEquals(7000f, s.points[s.points.size - 2].toFloat(), 250f); assertEquals(5000f, s.points[1].toFloat(), 100f); assertTrue(!s.erase); val im = entera(h.current); assertTrue(im.en(0.5, 0.5) > 130); assertEquals(100, im.en(0.5, 0.1))
        // Un toque deja un punto; borrar quita; el tamaño y el borde son del trazo siguiente, no de los hechos.
        onNodeWithTag("editor-zonas-dibujo").performTouchInput { click(Offset(width * 0.8f, height * 0.2f)) }; waitForIdle(); assertEquals(1, zonas[0].strokes[1].count); toca("editor-pincel-borrar"); pon("editor-pincel-tamano", 0.2f); pon("editor-pincel-suave", 0f); assertEquals(4, h.states.size, "elegir pincel no cambia la foto")
        arrastra(0.5f, 0.3f, 0f, 0.4f); val b = zonas[0].strokes; assertEquals(3, b.size); assertEquals(s, b[0]); assertEquals(ZoneStroke(b[2].points, 0.2f, 0f, true), b[2]); assertEquals(100, entera(h.current).en(0.5, 0.5))
        pon("editor-zona-warmth", 0.5f); assertEquals(0.5f, zonas[0].warmth); toca("editor-zona-duplicar"); assertEquals(zonas[0], zonas[1]); onNodeWithTag("editor-deshacer").performClick(); waitForIdle(); onNodeWithTag("editor-deshacer").performClick(); waitForIdle(); onNodeWithTag("editor-deshacer").performClick(); waitForIdle(); assertEquals(2, zonas[0].strokes.size)
        // Con un óvalo elegido, arrastrar encima de lo pintado mueve el óvalo.
        toca("editor-zona-nueva-oval"); val x = zonas[1].x; arrastra(0.3f, 0.5f, 0.1f, 0f); assertEquals(2, zonas[0].strokes.size); assertTrue(zonas[1].x > x + 0.05f); assertTrue(PhotoProjects.intact(p))
    }

    private fun SkikoComposeUiTest.pulsa(tag: String) { onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick) { it() }; waitForIdle() }
    private fun SkikoComposeUiTest.dedo(block: androidx.compose.ui.test.TouchInjectionScope.() -> Unit) { onNodeWithTag("editor-zonas-dibujo").performTouchInput(block); waitForIdle() }
    private fun SkikoComposeUiTest.texto() = lleva("editor-zona-elegida").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()

    /** Lo que hace otro dedo mientras se pinta manda sobre el trazo. */
    @Test fun otroDedoMandaSobreElTrazo() {
        guarda(PhotoEdit(zones = listOf(PhotoZone(exposure = 0.3f), pincel(raya(0.1f, 0.1f, 0.2f, 0.1f))))); guarda(h.current.copy(zones = h.current.zones.drop(1)))
        en {
            val uno = zonas[0].strokes
            fun empieza() = dedo { down(Offset(width * 0.3f, height * 0.5f)); moveBy(Offset(width * 0.1f, 0f)) }
            fun sigue() = dedo { moveBy(Offset(width * 0.2f, 0f)); up() }
            // Deshacer quita solo el trazo a medias, y no vuelve.
            empieza(); pulsa("editor-deshacer"); sigue(); assertEquals(uno, zonas[0].strokes); assertEquals(1, zonas.size); assertTrue(h.canRedo)
            empieza(); pulsa("editor-deshacer"); dedo { up() }; assertEquals(uno, zonas[0].strokes)
            // Dos veces: vuelve el óvalo, y el trazo no lo pisa.
            empieza(); pulsa("editor-deshacer"); pulsa("editor-deshacer"); sigue(); assertEquals(listOf(ZoneKind.OVAL, ZoneKind.BRUSH), zonas.map { it.kind }); assertEquals(uno, zonas[1].strokes)
            pulsa("editor-rehacer"); empieza(); pulsa("editor-zona-invertir"); sigue(); assertTrue(zonas[0].invert); assertEquals(2, zonas[0].strokes.size); assertTrue("fuera de lo pintado" in texto())
            empieza(); pulsa("editor-zona-quitar"); sigue(); assertTrue(zonas.isEmpty()); assertTrue(PhotoProjects.intact(p))
        }
    }

    @Test fun unPincelNuevoPinta() = en {
        toca("editor-zona-nueva-brush"); arrastra(0.3f, 0.5f, 0.2f, 0f); toca("editor-pincel-borrar"); toca("editor-zona-nueva-brush"); arrastra(0.3f, 0.3f, 0.2f, 0f); assertTrue(!zonas[1].strokes.single().erase)
        toca("editor-zona-nueva-brush"); toca("editor-pincel-borrar"); assertTrue("nada que borrar" in texto()); val antes = h; arrastra(0.3f, 0.3f, 0.2f, 0f); assertEquals(antes, h)
    }

    /** Pintar desde el borde de la foto no es el gesto de volver; fuera de la foto, sí. */
    @Test fun pintarDesdeElBordeNoCierra() = en(320, 844) {
        toca("editor-zona-nueva-brush"); val caja = onNodeWithTag("editor-zonas-dibujo").fetchSemanticsNode().boundsInRoot; assertTrue(caja.left < 28f, "$caja")
        fun raya() { onRoot().performTouchInput { down(Offset(28f, caja.center.y)); repeat(10) { moveBy(Offset(20f, 0f)) }; up() }; waitForIdle() }
        raya(); assertTrue(hay("editor-vista")); assertEquals(1, zonas[0].strokes.size); toca("editor-zona-quitar"); toca("editor-zona-nueva-fade"); val y = zonas[0]; raya(); assertTrue(hay("editor-vista")); assertTrue(zonas[0] != y)
        // Tampoco si otro dedo corta el trazo a la mitad.
        toca("editor-zona-nueva-brush"); onRoot().performTouchInput { down(Offset(28f, caja.center.y)); moveBy(Offset(30f, 0f)) }; waitForIdle(); pulsa("editor-deshacer"); onRoot().performTouchInput { repeat(9) { moveBy(Offset(20f, 0f)) }; up() }; waitForIdle(); assertTrue(hay("editor-vista"))
        onRoot().performTouchInput { down(Offset(5f, caja.center.y)); repeat(10) { moveBy(Offset(20f, 0f)) }; up() }; waitForIdle(); Thread.sleep(450); waitForIdle(); assertTrue(!hay("editor-listo") && hay("editor-vista"), "primero cierra el panel"); onRoot().performTouchInput { down(Offset(5f, caja.center.y)); repeat(10) { moveBy(Offset(20f, 0f)) }; up() }; waitForIdle(); assertTrue(!hay("editor-vista"), "el gesto de volver sigue yendo")
    }

    /** Fuera del editor no queda guardada ninguna máscara, tampoco tras dibujar la miniatura. */
    @Test fun alSalirSeSueltaLaMemoria() {
        BrushMask.forget(); guarda(PhotoEdit(zones = listOf(pincel(*azar(4).toTypedArray())))); en { waitUntil(timeoutMillis = 15_000) { BrushMask.kept > 0 }; onNodeWithTag("editor-volver").performClick(); waitForIdle(); waitUntil(timeoutMillis = 15_000) { !hay("editor-vista") }; waitUntil(timeoutMillis = 15_000) { BrushMask.kept == 0 } }
        kotlinx.coroutines.runBlocking { com.allthis.ios.data.PhotoRenders.one { entera(h.current); assertTrue(BrushMask.kept > 0) } }; assertEquals(0, BrushMask.kept)
    }

    @Test fun enLaFotoGiradaPintaBajoElDedo() { guarda(PhotoEdit(turns = 1, flip = true, zoom = 1.5f, exposure = 0f)); en { toca("editor-zona-nueva-brush"); arrastra(0.2f, 0.3f, 0.2f, 0f); val s = zonas[0].strokes[0]; val v = ZoneView(800, 600, h.current); val (x, y) = v.toView(s.points[0] / 10_000f, s.points[1] / 10_000f); assertEquals(0.2f, x, 0.02f); assertEquals(0.3f, y, 0.02f); val im = entera(h.current); assertTrue(im.en(0.3, 0.3) > 130 && im.en(0.8, 0.8) == 100) } }

    @Test fun conMandosSinArrastrar() { guarda(PhotoEdit(turns = 1, flip = true, exposure = 0f)); en { toca("editor-zona-nueva-brush"); assertTrue(!hay("editor-pincel-x")); val pasos = h.states.size; toca("editor-pincel-borrar"); toca("editor-pincel-mandos"); onNodeWithTag("editor-pincel-aqui").assertIsNotEnabled(); toca("editor-pincel-pintar")
        pon("editor-pincel-x", 0.25f); pon("editor-pincel-y", 0.7f); pon("editor-pincel-suave", 0f); assertTrue("Pintar aquí" in texto()); assertEquals(pasos, h.states.size, "colocar el círculo no cambia la foto"); toca("editor-pincel-aqui"); assertEquals(pasos + 1, h.states.size, "un punto es un paso")
        // Con la foto girada y en espejo, cae donde se ve.
        val s = zonas[0].strokes.single(); assertEquals(1, s.count); assertEquals(0f, s.soft); val (x, y) = ZoneView(800, 600, h.current).toView(s.points[0] / 10_000f, s.points[1] / 10_000f); assertEquals(0.25f, x, 0.01f); assertEquals(0.7f, y, 0.01f); val im = entera(h.current); assertTrue(im.en(0.25, 0.7) > 130); assertEquals(100, im.en(0.8, 0.2))
        toca("editor-pincel-borrar"); toca("editor-pincel-aqui"); assertEquals(listOf(false, true), zonas[0].strokes.map { it.erase }); assertEquals(100, entera(h.current).en(0.25, 0.7)); onNodeWithTag("editor-deshacer").performClick(); waitForIdle(); assertEquals(listOf(s), zonas[0].strokes)
        toca("editor-pincel-mandos"); assertTrue(!hay("editor-pincel-aqui")) } }

    @Test fun conMandosTrasRecortarPintaDondeSeVe() = en { toca("editor-zona-nueva-brush"); toca("editor-pincel-mandos"); pon("editor-pincel-x", 0.05f); irAFoto("editar"); pon("editor-zoom", 3f); assertEquals(3f, h.current.zoom, 0.01f); irAFoto("zonas"); toca("editor-pincel-aqui"); val s = zonas[0].strokes.single()
        val (x, y) = ZoneView(800, 600, h.current).toView(s.points[0] / 10_000f, s.points[1] / 10_000f); assertEquals(0f, x, 0.01f); assertEquals(0.5f, y, 0.01f); assertTrue(entera(h.current).en(0.01, 0.5) > 130) }

    @Test fun conMandosTampocoCabenMas() { val l = azar(ZoneStroke.LIMIT); guarda(PhotoEdit(zones = listOf(pincel(*l.take(ZoneStroke.LIMIT - 1).toTypedArray())))); en { toca("editor-pincel-mandos"); toca("editor-pincel-aqui"); assertEquals(ZoneStroke.LIMIT, zonas[0].strokes.size); onNodeWithTag("editor-pincel-aqui").assertIsNotEnabled(); toca("editor-pincel-borrar"); onNodeWithTag("editor-pincel-aqui").assertIsNotEnabled(); assertTrue("lleno" in texto()) } }

    @Test fun llenoSeDice() { guarda(PhotoEdit(zones = listOf(pincel(*azar(ZoneStroke.LIMIT).toTypedArray())))); en { espera("editor-zona-elegida"); assertTrue("lleno" in lleva("editor-zona-elegida").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()); val antes = h; arrastra(0.3f, 0.5f, 0.3f, 0f); assertEquals(antes, h); assertTrue("Añade otro" in texto()); toca("editor-pincel-borrar"); assertTrue("tampoco para borrar" in texto()) } }

    @Test fun cabeYSeCaptura() {
        guarda(PhotoEdit(zones = listOf(pincel(raya(0.2f, 0.3f, 0.7f, 0.6f, 0.06f, 0.5f), raya(0.6f, 0.2f, 0.6f, 0.9f, 0.05f, 0.8f))))); val mal = mutableListOf<String>()
        fun SkikoComposeUiTest.foto(n: String) { waitForIdle(); Thread.sleep(400); waitForIdle(); File(out, "$n.png").writeBytes(Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        for ((w, a) in listOf(320 to 568, 430 to 932)) for (l in listOf(1f, 1.5f, 2f)) en(w, a, l, px = 2f) { val n = "${w}_letra${(l * 100).toInt()}"; onNodeWithTag("editor-zonas-dibujo").performTouchInput { down(Offset(width * 0.3f, height * 0.7f)) }; foto("pincel_dedo_$n"); onNodeWithTag("editor-zonas-dibujo").performTouchInput { up() }
            for (t in listOf("editor-zona-nueva-brush", "editor-pincel-pintar", "editor-pincel-borrar", "editor-pincel-tamano")) { val b = lleva(t).fetchSemanticsNode(); if (b.boundsInRoot.height < 88 || b.boundsInRoot.width < b.size.width - 1) mal += "$n $t: ${b.boundsInRoot} de ${b.size}" }; foto("pincel_$n")
            toca("editor-pincel-mandos"); pon("editor-pincel-x", 0.3f); for (t in listOf("editor-pincel-mandos", "editor-pincel-x", "editor-pincel-y", "editor-pincel-aqui")) { val b = lleva(t).fetchSemanticsNode(); if (b.boundsInRoot.height < 88 || b.boundsInRoot.width < b.size.width - 1) mal += "$n $t: ${b.boundsInRoot} de ${b.size}" }; foto("pincel_mandos_$n") }
        for (t in IosThemes.all) en(tema = t.key, px = 2f) { foto("pincel_tema_${t.key}") }
        assertTrue(mal.isEmpty(), mal.joinToString("\n"))
    }
}
