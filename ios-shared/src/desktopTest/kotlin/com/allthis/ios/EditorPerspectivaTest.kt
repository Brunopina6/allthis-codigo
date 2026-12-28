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
import com.allthis.ios.data.Device
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.BrushMask
import com.allthis.ios.data.EditHistory
import com.allthis.ios.data.PhotoGeometry
import com.allthis.ios.data.PhotoRenders
import com.allthis.ios.data.MediaSave
import com.allthis.ios.data.PhotoExport
import com.allthis.ios.data.PhotoExporter
import com.allthis.ios.data.ExportQuality
import com.allthis.ios.data.ExportRequest
import com.allthis.ios.data.ExportSize
import com.allthis.ios.data.ExportState
import com.allthis.ios.data.PhotoDetail
import com.allthis.ios.data.BackSpot
import com.allthis.ios.data.PhotoTilt
import com.allthis.ios.data.RenderPlan
import com.allthis.ios.data.PhotoPicker
import com.allthis.ios.data.ZonePhoto
import com.allthis.ios.data.behind
import com.allthis.ios.data.showing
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

/** Bloque 2f (1 de 2) del editor de fotos: perspectiva con mandos. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class EditorPerspectivaTest {
    private val out = File("build/capturas-editor").apply { mkdirs() }
    private lateinit var p: PhotoProject
    private val area = ZoneArea.of(800, 600) { x, y -> (((1 - kotlin.math.hypot((x - 400) / 200f, (y - 300) / 200f)) * 40) + 0.5f).coerceIn(0f, 1f) }!!
    private val h get() = PhotoProjects.load(p.id).project!!.history
    private val zonas get() = h.current.zones
    private fun guarda(e: PhotoEdit) { p = p.copy(history = p.history.push(e)); PhotoProjects.save(p).getOrThrow() }
    private fun foto(w: Int, h: Int, c: (Int, Int) -> Int): PhotoProject { val im = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB); for (y in 0 until h) for (x in 0 until w) im.setRGB(x, y, c(x, y)); val f = File(AppDisk.temp(), "f-${System.nanoTime()}.png"); ImageIO.write(im, "png", f); return PhotoProjects.create(f.path.replace('\\', '/'), "Ficticia", 1000).getOrThrow() }
    private fun BufferedImage.rgb(x: Int, y: Int) = getRGB(x, y).let { listOf((it shr 16) and 255, (it shr 8) and 255, it and 255) }
    /** Una fachada ficticia: ventanas, y cielo arriba. */
    private fun casa(x: Int, y: Int, w: Int, h: Int): Int { val u = (x + 0.5) / w; val v = (y + 0.5) / h; return if (v < 0.12) 0x8FC4EA else if ((u * 8) % 1.0 in 0.25..0.75 && (v * 6) % 1.0 in 0.25..0.8) 0x2F4A66 else 0xD8B48C }
    /** Suave: se puede comparar tras girar o reducir. */
    private fun lisa(x: Int, y: Int, w: Int, h: Int): Int { fun s(k: Double): Int { return (127 + 120 * kotlin.math.sin(k)).toInt() }; return (s(x * 9.0 / w) shl 16) or (s(y * 7.0 / h + 1) shl 8) or s((x + y) * 5.0 / w) }
    private fun dibuja(e: PhotoEdit, q: PhotoProject = p): BufferedImage { val o = AppDisk.temp() + "/d-${System.nanoTime()}.png"; assertNull(PhotoEngine.render(PhotoProjects.original(q), PhotoProjects.sourced(q, PhotoGeometry.plan(q.width, q.height, e)), 1f, o)); return ImageIO.read(File(o)) }
    private fun media(a: BufferedImage, b: BufferedImage): Double { assertEquals(a.width to a.height, b.width to b.height); var s = 0.0; for (y in 0 until a.height) for (x in 0 until a.width) s += a.rgb(x, y).zip(b.rgb(x, y)).sumOf { (m, n) -> abs(m - n) } / 3.0; return s / a.width / a.height }
    private fun en(w: Int = 390, alto: Int = 844, letra: Float = 1f, tema: String = "sage", px: Float = 1f, grupo: String = "editar", block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) {
        val store = Store().apply { update { it.copy(themeKey = tema, animationsOn = false) } }
        setContent { EnHiloInterfaz { AllThisIosApp(store, Screen.PhotoProject(p.id)) } }
        espera("editor-vista"); irAFoto(grupo); waitForIdle(); block()
    }
    private fun SkikoComposeUiTest.espera(tag: String) = waitUntil(timeoutMillis = 15_000) { onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    private fun SkikoComposeUiTest.lleva(tag: String): SemanticsNodeInteraction {
        val n = onNodeWithTag(tag).performScrollTo(); waitForIdle(); val panel = onNodeWithTag("editor-panel"); val caja = panel.fetchSemanticsNode().boundsInRoot; val s = n.fetchSemanticsNode(); val y = s.positionInRoot.y
        val by = if (y < caja.top) y - caja.top else maxOf(0f, minOf(y + s.size.height - caja.bottom, y - caja.top)); if (by != 0f) { panel.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, by) }; waitForIdle() }
        return n
    }
    private fun SkikoComposeUiTest.toca(tag: String) { if (tag.startsWith("editor-efecto-")) return irASeccion(tag); if (tag.startsWith("editor-grupo-")) return irAFoto(tag.removePrefix("editor-grupo-")); lleva(tag).performClick(); waitForIdle() }
    private fun olvida() = PhotoExporter.states.value.keys.forEach(PhotoExporter::forget)
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-persp").toFile().path); PhotoEngine.failWith = null; olvida(); MediaSave.saved.clear(); MediaSave.refuse = null; p = foto(800, 600) { x, y -> lisa(x, y, 800, 600) } }
    @After fun luego() { olvida(); MediaSave.saved.clear() }

    private val formas = listOf(PhotoEdit(), PhotoEdit(turns = 1), PhotoEdit(turns = 2, flip = true, straighten = -17f), PhotoEdit(turns = 3, straighten = 45f, aspect = "9:16"), PhotoEdit(flip = true, zoom = 2.3f, cx = 0.1f, cy = 0.9f, aspect = "1:1"))
    private val giros = listOf(25f to 0f, -25f to 0f, 0f to 25f, 25f to -25f, 7f to 3f, -0.2f to 0.1f)
    private fun PhotoEdit.con(g: Pair<Float, Float>) = copy(tiltV = g.first, tiltH = g.second)
    /** De un punto del resultado a la foto. */
    private fun atras(m: RenderPlan, x: Double, y: Double) = m.lens.inverse().map(x, y)

    /** Ninguna esquina vacía, con cualquier giro y tamaño; y no se amplía más de lo necesario. */
    @Test fun sinEsquinasVacias() {
        for ((w, h) in listOf(800 to 600, 600 to 800, 3000 to 700, 500 to 500)) for (f in formas) for (g in giros) {
            val e = f.con(g); val m = PhotoGeometry.plan(w, h, e); val f0 = PhotoGeometry.frame(w, h, e)
            for ((x, y) in listOf(0 to 0, m.width to 0, 0 to m.height, m.width to m.height)) { val (u, v) = atras(m, x.toDouble(), y.toDouble()); assertTrue(u > -1 && u < w + 1 && v > -1 && v < h + 1, "$w $h $e $u $v"); assertTrue(m.depth(u, v) > 0.05) }
            assertEquals(f0.cw, m.width.toDouble(), 0.51)
            // Con el marco entero, alguna esquina llega justo al borde de la foto: si no, sobraría ampliación.
            if (f.zoom == 1f && f.aspect == null) assertTrue(listOf(0 to 0, m.width to 0, 0 to m.height, m.width to m.height).minOf { (x, y) -> val (u, v) = atras(m, x.toDouble(), y.toDouble()); minOf(minOf(abs(u), abs(u - w)), minOf(abs(v), abs(v - h))) } < 1.0, "$w $h $e")
        }
    }

    /** Lo que se junta al mirar hacia arriba vuelve a ser paralelo: la misma cámara al revés lo deshace. */
    @Test fun lasLineasVuelvenASerRectas() {
        val mal = PhotoTilt.camera(-15.0, 0.0); fun enFoto(x: Double, y: Double) = mal.map(x, y).let { (a, b) -> a * 800 + 400 to b * 800 + 300 }
        val m = PhotoGeometry.plan(800, 600, PhotoEdit(tiltV = 15f)); val sin = PhotoGeometry.plan(800, 600, PhotoEdit())
        for (x in listOf(-0.3, -0.1, 0.25)) { val (a, b) = enFoto(x, -0.25) to enFoto(x, 0.2); assertTrue(abs(a.first - b.first) > 10); assertEquals(m.map(a.first, a.second).first, m.map(b.first, b.second).first, 0.001); assertTrue(abs(sin.map(a.first, a.second).first - sin.map(b.first, b.second).first) > 10) }
        // También las horizontales, y las proporciones: un cuadrado sigue siéndolo.
        val q = listOf(-0.1 to -0.1, 0.1 to -0.1, 0.1 to 0.1).map { (x, y) -> enFoto(x, y).let { m.map(it.first, it.second) } }; assertEquals(q[0].second, q[1].second, 0.001); assertEquals(q[1].first - q[0].first, q[2].second - q[1].second, 0.001)
        // Positivo ensancha arriba, o a la derecha.
        val c = PhotoTilt.camera(10.0, 0.0); assertTrue(c.grows(0.0, -0.3).first > c.grows(0.0, 0.3).first); val d = PhotoTilt.camera(0.0, 10.0); assertTrue(d.grows(0.4, 0.0).first > d.grows(-0.4, 0.0).first)
        // Girar a la vez en los dos sentidos es un solo giro, y al revés se deshace.
        val v = PhotoTilt.camera(9.0, -14.0); val r = PhotoTilt.camera(-9.0, 14.0).let { it * v }; for ((x, y) in listOf(0.3 to 0.2, -0.5 to 0.4)) { val (a, b) = r.map(x, y); assertEquals(x, a, 1e-9); assertEquals(y, b, 1e-9) }
    }

    /** Poco giro cambia poco, también cerca de cero y pasando por él: no da saltos al mover el mando. */
    @Test fun noDaSaltos() { val peor = mutableListOf<String>()
        for (f in formas) for (h in listOf(0f, 6f)) { var antes: RenderPlan? = null; for (i in -100..100) { val m = PhotoGeometry.plan(800, 600, f.copy(tiltV = i / 4f, tiltH = h)); antes?.let { a -> for ((x, y) in listOf(100.0 to 100.0, 700.0 to 500.0, 400.0 to 300.0)) { val (u, v) = m.map(x, y); val (s, t) = a.map(x, y); kotlin.math.hypot(u - s, v - t).let { if (it > (if (f.straighten == 45f) 30 else 14) * f.zoom) peor += "${f.turns} $h ${i / 4f} ($x $y) $it" } } }; antes = m } }
        println("PERSPECTIVA saltos ${peor.size} ${peor.take(12)}"); assertEquals(0, peor.size)
        val (a, b) = PhotoGeometry.plan(800, 600, PhotoEdit(straighten = 9f)) to PhotoGeometry.plan(800, 600, PhotoEdit(straighten = 9f, tiltV = 0.001f)); for ((x, y) in listOf(100.0 to 100.0, 700.0 to 500.0)) { assertEquals(a.map(x, y).first, b.map(x, y).first, 0.1); assertEquals(a.map(x, y).second, b.map(x, y).second, 0.1) }
    }

    /** Girar o reflejar después lleva la perspectiva con la foto. */
    @Test fun giraConLaFoto() {
        for (e in listOf(PhotoEdit(tiltV = 14f, tiltH = -6f), PhotoEdit(turns = 1, tiltV = -9f, tiltH = 11f, straighten = 4f))) {
            val a = dibuja(e); val b = dibuja(e.turned(true)); val c = dibuja(e.turned(false)); val d = dibuja(e.mirrored())
            val r = BufferedImage(a.height, a.width, 1); val l = BufferedImage(a.height, a.width, 1); val s = BufferedImage(a.width, a.height, 1)
            for (y in 0 until a.height) for (x in 0 until a.width) { val v = a.getRGB(x, y); r.setRGB(a.height - 1 - y, x, v); l.setRGB(y, a.width - 1 - x, v); s.setRGB(a.width - 1 - x, y, v) }
            assertTrue(media(b, r) < 0.5, "${media(b, r)}"); assertTrue(media(c, l) < 0.5); assertTrue(media(d, s) < 0.5)
            assertEquals(e.clamped(), e.turned(true).turned(false)); assertEquals(e.clamped(), e.mirrored().mirrored()); assertEquals(e.clamped(), (1..4).fold(e) { x, _ -> x.turned(true) })
        }
    }

    /** La perspectiva es de la foto, no de su color; y un proyecto de antes o dañado se abre bien. */
    @Test fun losDatos() {
        val e = PhotoEdit(tiltV = 5f, tiltH = -3f, exposure = 0.4f); assertEquals(PhotoEdit(exposure = 0.4f), e.look()); assertEquals(e, PhotoEdit(tiltV = 5f, tiltH = -3f).wearing(PhotoEdit(exposure = 0.4f, tiltV = 20f))); assertEquals(PhotoEdit(tiltV = 5f, tiltH = -3f), e.onlyShape()); assertTrue(!e.withoutColor().isOriginal && e.withoutShape() == PhotoEdit(exposure = 0.4f))
        assertEquals(PhotoEdit(tiltV = 25f), PhotoEdit(tiltV = 900f, tiltH = Float.NaN).clamped()); assertEquals(PhotoEdit(), PhotoEdit(tiltV = -0f, tiltH = -0f).clamped()); assertTrue(PhotoEdit(tiltV = -0f).clamped().isOriginal)
        val viejo = Json.decodeFromString(PhotoEdit.serializer(), """{"turns":1,"straighten":3.0}"""); assertEquals(PhotoEdit(turns = 1, straighten = 3f), viejo); assertTrue(PhotoGeometry.plan(800, 600, viejo).flat)
        guarda(e); assertEquals(e, h.current)
    }

    /** Lo que se ve es lo que sale, entero, reducido o al 100 %, también con zonas, otra foto, transparencia y nitidez. */
    @Test fun laVistaEsLoQueSeExporta() {
        val g = foto(2400, 1800) { x, y -> lisa(x, y, 2400, 1800) }; val otra = PhotoProjects.bringBack(g.id, foto(900, 700) { x, y -> lisa(y, x, 900, 700) }.let { PhotoProjects.original(it) }).getOrThrow()
        val zs = listOf(PhotoZone(x = 0.4f, y = 0.4f, w = 0.2f, h = 0.12f, angle = 30f, exposure = 1f, blur = 0.3f), PhotoZone(ZoneKind.SUBJECT, invert = true, area = area, photo = otra), PhotoZone(ZoneKind.BRUSH, strokes = listOf(ZoneStroke(listOf(2000, 2000, 5000, 6000), 0.05f)), warmth = 1f))
        for (e in listOf(PhotoEdit(tiltV = 20f), PhotoEdit(turns = 1, tiltV = -12f, tiltH = 18f, zoom = 1.6f, cx = 0.2f, detail = PhotoDetail(sharpen = 0.5f)), PhotoEdit(tiltH = -22f, straighten = 8f, zones = zs), PhotoEdit(tiltV = 9f, tiltH = 9f, zones = listOf(PhotoZone(ZoneKind.SUBJECT, invert = true, area = area, fill = PhotoZone.CLEAR), zs[0])))) {
            val todo = dibuja(e, g); val o = AppDisk.temp() + "/v.png"; assertNull(PhotoProjects.renderSmall(g, e, 900, 1f, o)); val v = ImageIO.read(File(o)); var s = 0.0; var n = 0; val k = todo.width.toDouble() / v.width
            for (y in 4 until v.height - 4 step 3) for (x in 4 until v.width - 4 step 3) { if (todo.getRGB(((x + 0.5) * k).toInt(), ((y + 0.5) * k).toInt()) ushr 24 < 255) continue; s += todo.rgb(((x + 0.5) * k).toInt(), ((y + 0.5) * k).toInt()).zip(v.rgb(x, y)).sumOf { (a, b) -> abs(a - b) } / 3.0; n++ }
            println("PERSPECTIVA vista ${s / n} n=$n"); assertTrue(n > 1000 && s / n < 2.5, "${s / n}")
            val t = PhotoWindow(500, 400, 300, 260); val margen = 64 + (PhotoGeometry.plan(g.width, g.height, e).zones?.reach ?: 0); val w = PhotoGeometry.around(t.x, t.y, t.w, t.h, todo.width, todo.height, margen - 64)
            assertNull(PhotoProjects.renderClose(g, e, w, o)); val c = ImageIO.read(File(o)); var peor = 0; for (y in 0 until t.h) for (x in 0 until t.w) if (todo.getRGB(t.x + x, t.y + y) ushr 24 == c.getRGB(t.x - w.x + x, t.y - w.y + y) ushr 24) peor = maxOf(peor, todo.rgb(t.x + x, t.y + y).zip(c.rgb(t.x - w.x + x, t.y - w.y + y)).maxOf { (a, b) -> abs(a - b) }) else peor = 255
            println("PERSPECTIVA trozo $peor"); assertTrue(peor <= 2, "$peor")
        }
    }

    /** La copia reducida solo sirve si tiene bastante detalle donde más se amplía. */
    @Test fun elDetalleNoSePierde() {
        val g = foto(4000, 3000) { x, y -> if ((x / 2 + y / 2) % 2 == 0) 0x101010 else 0xF0F0F0 }; fun nitida(e: PhotoEdit): Double { val o = AppDisk.temp() + "/n.png"; assertNull(PhotoProjects.renderSmall(g, e, 1600, 1f, o)); val v = ImageIO.read(File(o)); var s = 0.0; for (x in 0 until v.width) s += abs(v.rgb(x, 3)[0] - 128); return s / v.width }
        val m = PhotoGeometry.plan(4000, 3000, PhotoEdit(tiltV = 25f)); assertTrue(m.sharpest > 1.8, "${m.sharpest}"); assertTrue(nitida(PhotoEdit(tiltV = 25f, zoom = 1.2f)) > 40, "${nitida(PhotoEdit(tiltV = 25f, zoom = 1.2f))}")
    }

    /** Una zona sigue encima de lo mismo, y los dedos y las líneas caen donde se ve. */
    @Test fun lasZonasVanConLaFoto() {
        val punto = foto(800, 600) { x, y -> if (kotlin.math.hypot(x - 560.0, y - 170.0) < 16) 0xFFFFFF else 0x303030 }
        for (e in formas.filter { it.zoom == 1f && it.aspect == null }.flatMap { f -> listOf(f.con(18f to 0f), f.con(-10f to 20f)) }) {
            val z = PhotoZone(x = 560.5f / 800, y = 170.5f / 600, w = 0.08f, h = 0.04f, angle = 20f, fill = 0xFF00FF00); val v = ZoneView(800, 600, e); val (x, y) = v.toView(z.x, z.y); val (a, b) = v.toPhoto(x, y); assertEquals(z.x, a, 1e-4f); assertEquals(z.y, b, 1e-4f)
            val im = dibuja(e, punto); if (x in 0.05f..0.95f && y in 0.05f..0.95f) assertEquals(255, im.rgb((x * im.width).toInt(), (y * im.height).toInt())[0])
            // Lo que se dibuja como borde del óvalo es donde acaba de verdad.
            val con = dibuja(e.copy(zones = listOf(z.copy(soft = 0f))), punto); val l = v.lines(z.copy(soft = 0f)).first(); for ((i, q) in l.withIndex()) if (i % 6 == 0) for ((k, dentro) in listOf(0.9f to true, 1.1f to false)) { val px = ((x + (q.first - x) * k) * im.width).toInt(); val py = ((y + (q.second - y) * k) * im.height).toInt(); if (px in 0 until im.width && py in 0 until im.height) assertEquals(dentro, con.rgb(px, py).let { it[1] > 200 && it[0] < 100 }, "$e $i $k") }
            // Mover sigue al dedo; el giro se lee y se pone tal como se ve.
            val c = z.copy(x = 0.5f, y = 0.5f); val (x0, y0) = v.toView(0.5f, 0.5f); val m = v.move(c, 0.1f, -0.07f); val (x1, y1) = v.toView(m.x, m.y); assertEquals(x0 + 0.1f, x1, 0.001f); assertEquals(y0 - 0.07f, y1, 0.001f)
            // Con dos dedos gira lo que giran ellos, también lejos del centro.
            for (g in listOf(20f, -35f)) { val lejos = v.turn(z, 30f); val s = v.pinch(lejos, 1.5f, g); assertEquals(30f + g, v.seenAngle(s), 0.1f); assertEquals(lejos.w * 1.5f, s.w, 1e-4f); assertEquals(lejos.angle, v.pinch(lejos, 1.5f, 0f).angle) }
            for (g in listOf(0f, 40f, -75f)) assertEquals(g, v.seenAngle(v.turn(c, g)), 0.05f); val f = v.turn(c.copy(kind = ZoneKind.FADE), 0f); val medio = v.lines(f)[1]; assertTrue(abs(medio[0].second - medio[1].second) < 0.01f * abs(medio[0].first - medio[1].first), "$medio")
            for (k in listOf(ZoneKind.OVAL, ZoneKind.FADE)) { val n = v.start(k); val (nx, ny) = v.toView(n.x, n.y); assertEquals(0.5f, nx, 0.001f); assertEquals(if (k == ZoneKind.OVAL) 0.5f else 0.4f, ny, 0.001f); assertEquals(0f, v.seenAngle(n), 0.05f) }
            // El círculo del pincel mide lo que pinta, en cada sitio.
            val rr = 0.03f; val (qx, qy) = v.toPhoto(0.5f, 0.15f); val lado = listOf(0.0, 1.57).map { t -> val (ex, ey) = v.toView((qx + kotlin.math.cos(t) * rr).toFloat(), (qy + kotlin.math.sin(t) * rr * 800 / 600).toFloat()); kotlin.math.hypot((ex - 0.5) * v.ratio, ey - 0.15) / v.ratio }; assertTrue(v.radius(rr, 0.5f, 0.15f) in (lado.min() * 0.9).toFloat()..(lado.max() * 1.1).toFloat(), "$lado ${v.radius(rr, 0.5f, 0.15f)}")
        }
        // Con mucha perspectiva y la zona en el borde, las líneas siguen siendo finitas y rectas.
        val v = ZoneView(800, 600, PhotoEdit(tiltV = 25f, tiltH = 25f)); for (k in listOf(0f, 1f)) for (a in listOf(0f, 45f, 90f, 160f)) for (l in v.lines(PhotoZone(ZoneKind.FADE, x = k, y = 1 - k, w = 0.3f, angle = a)) + v.lines(PhotoZone(x = 1f, y = 0f, w = 1.5f, h = 1.5f, angle = a))) assertTrue(l.all { it.first.isFinite() && it.second.isFinite() })
    }

    /** Los tamaños se miden donde toca: desenfoque y nitidez, en el centro de lo que se ve; un degradado o el pincel, en su sitio. */
    @Test fun losTamanos() {
        val z = PhotoZone(blur = 0.6f); val e = PhotoEdit(tiltV = 25f, tiltH = 25f, zones = listOf(z), detail = PhotoDetail(sharpen = 1f, noise = 0.6f)); val m = PhotoGeometry.plan(4000, 3000, e)
        val (cx, cy) = atras(m, m.width / 2.0, m.height / 2.0); val k = m.lens.grows(cx, cy).first; assertTrue(abs(k - 1) > 0.15, "$k"); assertEquals(com.allthis.ios.data.BlurGrid.reach(0.6f, 4000 * k), m.zones!!.reach)
        val az = Random(4); val ruido = Array(80) { IntArray(80) { val v = 90 + az.nextInt(60); (v shl 16) or (v shl 8) or az.nextInt(255) } }
        fun pasa(d: com.allthis.ios.data.DetailMap): List<Int> { val o = mutableListOf<Int>(); d.run(80, 80, { y, r -> ruido[y].copyInto(r) }) { _, r -> o += r.toList() }; return o }
        assertEquals(pasa(com.allthis.ios.data.DetailMap.of(e, k, m.width, m.height)!!), pasa(m.detail!!)); assertTrue(pasa(com.allthis.ios.data.DetailMap.of(e, 1.0, m.width, m.height)!!) != pasa(m.detail!!))
        val v = ZoneView(4000, 3000, e.onlyShape()); val f = v.start(ZoneKind.FADE); val aqui = m.lens.grows(f.x * 4000.0, f.y * 3000.0).first; assertEquals(0.15, f.w * 4000 * aqui / m.height, 0.002); assertTrue(abs(aqui / k - 1) > 0.03)
        for ((x, y) in listOf(0.1f to 0.1f, 0.9f to 0.9f)) { val (a, b) = v.toPhoto(x, y); assertEquals(0.05 * 4000 * m.lens.grows(a * 4000.0, b * 3000.0).first / m.width, v.radius(0.05f, x, y).toDouble(), 1e-4) }; assertTrue(v.radius(0.05f, 0.9f, 0.1f) > v.radius(0.05f, 0.1f, 0.9f) * 1.5f)
    }

    /** Con la foto en espejo un degradado nuevo no sale del revés, y con mucha perspectiva sus líneas no se van por detrás de la cámara. */
    @Test fun elDegradadoVaDerecho() {
        for (flip in listOf(false, true)) for (t in 0..3) { val e = PhotoEdit(turns = t, flip = flip, tiltV = 12f, tiltH = -8f); val v = ZoneView(800, 600, e); val s = v.start(ZoneKind.FADE); val l = v.lines(s); assertTrue(l[0].first().second < l[1].first().second && l[1].first().second < l[2].first().second, "$flip $t")
            val c = PhotoZone(ZoneKind.FADE, angle = 33f); assertEquals(ZoneView(800, 600, e.copy(tiltV = 0.01f, tiltH = 0f)).seenAngle(c), ZoneView(800, 600, e.copy(tiltV = 0f, tiltH = 0f)).seenAngle(c), 0.1f) }
        val v = ZoneView(800, 600, PhotoEdit(tiltV = 25f, tiltH = 25f)); for (a in listOf(0f, 30f, 60f, 90f, 135f)) { val z = PhotoZone(ZoneKind.FADE, angle = a, w = 0.1f); val (cx, cy) = v.toView(0.5f, 0.5f); val (p, q) = v.lines(z)[1]
            val ux = p.first - cx; val uy = p.second - cy; val wx = q.first - cx; val wy = q.second - cy; assertTrue(ux * wx + uy * wy < 0, "$a"); assertTrue(abs(ux * wy - uy * wx) < 0.01f * kotlin.math.hypot(ux, uy) * kotlin.math.hypot(wx, wy)) }
    }

    /** Los mandos: se ven, se deshacen, se restablecen y se exporta lo mismo. */
    @Test fun losMandos() { en {
        toca("editor-tilt"); lleva("editor-perspectiva-v").performSemanticsAction(SemanticsActions.SetProgress) { it(12f) }; waitForIdle(); assertEquals(12f, h.current.tiltV); toca("editor-perspectiva-v-mas"); assertEquals(13f, h.current.tiltV); toca("editor-perspectiva-h-menos"); assertEquals(-1f, h.current.tiltH)
        onNodeWithTag("editor-deshacer").performClick(); waitForIdle(); assertEquals(0f, h.current.tiltH); toca("editor-restablecer-forma"); assertEquals(PhotoEdit(), h.current); onNodeWithTag("editor-deshacer").performClick(); waitForIdle(); assertEquals(13f, h.current.tiltV)
        irAFoto("exportar"); waitForIdle(); toca("editor-a-fotos"); espera("editor-exportada"); val im = ImageIO.read(MediaSave.saved.single().first.inputStream()); assertTrue(media(im, dibuja(PhotoEdit(tiltV = 13f))) < 1.5) } }

    /** Pintar con perspectiva deja la pintura bajo el dedo. */
    @Test fun pintaBajoElDedo() { guarda(PhotoEdit(tiltV = 22f, tiltH = -10f)); en(grupo = "zonas") { toca("editor-zona-nueva-brush"); val n = onNodeWithTag("editor-zonas-dibujo"); val s = n.fetchSemanticsNode().size; n.performTouchInput { down(Offset(s.width * 0.3f, s.height * 0.25f)); moveBy(Offset(1f, 0f)); up() }; waitForIdle()
        val z = zonas.single(); val con = dibuja(h.current.copy(zones = listOf(z.copy(exposure = 0f, fill = 0xFF00FF00)))); assertEquals(listOf(0, 255, 0), con.rgb((con.width * 0.3f).toInt(), (con.height * 0.25f).toInt())); assertTrue(con.rgb((con.width * 0.7f).toInt(), (con.height * 0.7f).toInt()) != listOf(0, 255, 0)) } }

    @Test fun tarda() { val g = foto(4000, 3000) { x, y -> casa(x, y, 4000, 3000) }; val o = AppDisk.temp() + "/t.jpg"; for (e in listOf(PhotoEdit(straighten = 5f), PhotoEdit(tiltV = 15f))) repeat(4) { val t = System.nanoTime(); assertNull(PhotoProjects.renderSmall(g, e, PhotoProjects.PREVIEW_SIDE, 0.8f, o)); println("PERSPECTIVA vista ${e.tiltV} ${(System.nanoTime() - t) / 1_000_000} ms") }
        val t = System.nanoTime(); repeat(1000) { PhotoGeometry.plan(4000, 3000, PhotoEdit(tiltV = 15f, tiltH = it / 100f)) }; val ms = (System.nanoTime() - t) / 1e9; println("PERSPECTIVA cuentas $ms ms"); assertTrue(ms < 5) }

    @Test fun cabeYSeCaptura() {
        val mal = mutableListOf<String>(); val torcida = PhotoTilt.camera(-14.0, 0.0).inverse(); p = foto(800, 600) { x, y -> val (u, v) = torcida.map((x + 0.5 - 400) / 800, (y + 0.5 - 300) / 800); casa(((u + 0.5) * 800).toInt().coerceIn(0, 799), ((v + 0.375) * 800).toInt().coerceIn(0, 599), 800, 600) }
        fun SkikoComposeUiTest.saca(n: String) { waitForIdle(); Thread.sleep(300); waitForIdle(); File(out, "$n.png").writeBytes(Image.makeFromBitmap(captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        for ((w, a) in listOf(320 to 568, 430 to 932)) for (l in listOf(1f, 1.5f, 2f)) { p = p.copy(history = EditHistory()); PhotoProjects.save(p).getOrThrow(); en(w, a, l, px = 2f) { toca("editor-tilt"); saca("persp_antes_${w}_letra${(l * 100).toInt()}"); lleva("editor-perspectiva-v").performSemanticsAction(SemanticsActions.SetProgress) { it(14f) }; saca("persp_v_${w}_letra${(l * 100).toInt()}"); lleva("editor-restablecer-forma"); saca("persp_fin_${w}_letra${(l * 100).toInt()}")
            for (t in listOf("editor-tilt", "editor-perspectiva-v-mas", "editor-perspectiva-h-menos", "editor-restablecer-forma")) { val b = lleva(t).fetchSemanticsNode().boundsInRoot; if (b.height < 87.5f || b.right > w * 2 + 1 && t != "editor-tilt") mal += "$w $l $t $b" } } }
        for (t in IosThemes.all) en(tema = t.key) { toca("editor-tilt"); saca("persp_tema_${t.key}") }
        assertEquals(emptyList(), mal)
    }
}
