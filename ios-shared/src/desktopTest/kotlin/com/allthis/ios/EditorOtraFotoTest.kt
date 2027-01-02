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
import com.allthis.ios.data.PhotoBacks
import com.allthis.ios.data.PhotoLots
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

/** Bloque 2e (3 de 3) del editor de fotos: poner otra foto de fondo. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class EditorOtraFotoTest {
    private val out = File("build/capturas-editor").apply { mkdirs() }
    private lateinit var p: PhotoProject
    private val area = ZoneArea.of(800, 600) { x, y -> (((1 - kotlin.math.hypot((x - 400) / 200f, (y - 300) / 200f)) * 40) + 0.5f).coerceIn(0f, 1f) }!!
    private fun gris(w: Int, h: Int): String { val im = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB); im.createGraphics().apply { color = Color(100, 100, 100); fillRect(0, 0, w, h); dispose() }; return File(AppDisk.temp(), "gris-${System.nanoTime()}.png").also { ImageIO.write(im, "png", it) }.path.replace('\\', '/') }
    private val h get() = PhotoProjects.load(p.id).project!!.history
    private val zonas get() = h.current.zones
    private fun guarda(e: PhotoEdit) { p = p.copy(history = p.history.push(e)); PhotoProjects.save(p).getOrThrow() }
    private fun foto(w: Int, h: Int, c: (Int, Int) -> Int): PhotoProject { val im = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB); for (y in 0 until h) for (x in 0 until w) im.setRGB(x, y, c(x, y)); val f = File(AppDisk.temp(), "f-${System.nanoTime()}.png"); ImageIO.write(im, "png", f); return PhotoProjects.create(f.path.replace('\\', '/'), "Ficticia", 1000).getOrThrow() }
    private fun fondo(blur: Float = 0f, fill: Long? = null) = PhotoZone(ZoneKind.SUBJECT, invert = true, area = area, blur = blur, fill = fill)
    private fun BufferedImage.rgb(x: Int, y: Int) = getRGB(x, y).let { listOf((it shr 16) and 255, (it shr 8) and 255, it and 255) }
    private fun sucio(x: Int, y: Int) = ((x * 7919 + y * 104729) xor (x * y)).let { (it and 63) + (if ((x / 40 + y / 40) % 2 == 0) 150 else 40) }.let { v -> (v shl 16) or ((v * 3 / 4) shl 8) or (255 - v) }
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
    private fun SkikoComposeUiTest.hay(tag: String) = onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.texto() = lleva("editor-zona-elegida").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()

    private fun espero(que: () -> Boolean) { val t = System.currentTimeMillis(); while (!que()) { assertTrue(System.currentTimeMillis() - t < 15_000); Thread.sleep(20) } }
    private fun olvida() = PhotoExporter.states.value.keys.forEach(PhotoExporter::forget)
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-otra").toFile().path); PhotoEngine.failWith = null; olvida(); MediaSave.saved.clear(); MediaSave.refuse = null; PhotoFinder.answer = { _, _ -> area to null }; PhotoPicker.hold = false; p = foto(800, 600) { _, _ -> 0xFF0000 }; PhotoBacks.say(p.id, null) }
    @After fun luego() { PhotoPicker.cancel(); PhotoPicker.hold = false; Device.photo = null; PhotoFinder.answer = null; olvida(); MediaSave.saved.clear() }

    private fun archivo(w: Int, h: Int, c: (Int, Int) -> Int): String { val im = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB); for (y in 0 until h) for (x in 0 until w) im.setRGB(x, y, c(x, y)); val f = File(AppDisk.temp(), "g-${System.nanoTime()}.png"); ImageIO.write(im, "png", f); return f.path.replace('\\', '/') }
    /** Cada sitio de la foto tiene su color: rojo según lo ancho y azul según lo alto. */
    private fun mapa(w: Int, h: Int) = archivo(w, h) { x, y -> (x * 255 / (w - 1) shl 16) or (y * 255 / (h - 1)) }
    private fun trae(path: String) = PhotoProjects.bringBack(p.id, path).getOrThrow().also { assertTrue(!File(path).exists(), "queda dos veces") }
    private fun de(f: ZonePhoto, invert: Boolean = true) = PhotoZone(ZoneKind.SUBJECT, invert = invert, area = area, photo = f)
    private fun dibuja(e: PhotoEdit, q: PhotoProject = p): BufferedImage { val o = AppDisk.temp() + "/d-${System.nanoTime()}.png"; assertNull(PhotoEngine.render(PhotoProjects.original(q), PhotoProjects.sourced(q, PhotoGeometry.plan(q.width, q.height, e)), 1f, o)); return ImageIO.read(File(o)) }
    private fun cerca(a: List<Int>, b: List<Int>, n: Int = 3) = a.zip(b).all { (x, y) -> abs(x - y) <= n }

    /** Llena el marco sin deformarse y centrada; el sujeto queda delante y el borde es la mezcla justa. */
    @Test fun llenaElMarco() {
        val r = dibuja(PhotoEdit(zones = listOf(de(trae(mapa(1600, 600)))))) // 1600 × 600 en 800 × 600: se ven los 800 del centro.
        for (y in 0 until 600 step 7) for (x in 0 until 800 step 7) { val k = area.at((x + 0.5) / 800, (y + 0.5) / 600); val f = listOf((x + 400) * 255 / 1599f, 0f, y * 255 / 599f); val s = listOf(255f, 0f, 0f); assertTrue(cerca(r.rgb(x, y), f.zip(s).map { (a, b) -> (a * (1 - k) + b * k).toInt() }, 4), "$x $y $k ${r.rgb(x, y)} $f") }
        assertEquals(255, r.getRGB(5, 5) ushr 24)
        // A lo alto: sobra por arriba y por abajo.
        val v = dibuja(PhotoEdit(zones = listOf(de(trae(mapa(800, 1200)).copy(cy = 0f))))); assertTrue(cerca(v.rgb(5, 5), listOf(1, 0, 1))); assertTrue(cerca(v.rgb(795, 595), listOf(253, 0, 126)))
        val z = dibuja(PhotoEdit(zones = listOf(de(trae(mapa(800, 600)).copy(zoom = 2f, cx = 1f, cy = 0f))))); assertTrue(cerca(z.rgb(2, 2), listOf(128, 0, 1)), "${z.rgb(2, 2)}"); assertTrue(cerca(z.rgb(797, 597), listOf(254, 0, 127)), "${z.rgb(797, 597)}")
    }

    /** Se coloca sobre lo que se ve: girar o recortar la de delante no la gira, y el color de toda la foto también le llega. */
    @Test fun vaConElMarcoYConElColor() {
        val f = trae(mapa(1200, 1600)); val r = dibuja(PhotoEdit(turns = 1, zones = listOf(de(f)))); assertEquals(600 to 800, r.width to r.height); assertTrue(cerca(r.rgb(3, 3), listOf(1, 0, 1))); assertTrue(cerca(r.rgb(596, 3), listOf(254, 0, 1))); assertTrue(cerca(r.rgb(3, 796), listOf(1, 0, 254)))
        val g = dibuja(PhotoEdit(filter = "bn", zones = listOf(de(f)))); if (com.allthis.ios.data.PhotoFilters.byId("bn") != null) assertTrue(g.rgb(5, 590).let { it.max() - it.min() <= 2 })
        val s = dibuja(PhotoEdit(saturation = -1f, zones = listOf(de(f)))); assertTrue(s.rgb(5, 590).let { it.max() - it.min() <= 2 }, "${s.rgb(5, 590)}")
    }

    /** Los mandos de la zona actúan en la foto puesta, y su desenfoque no mezcla nada de la de delante. */
    @Test fun losMandosSonDeLaFotoPuesta() {
        val f = trae(archivo(800, 600) { x, _ -> if (x / 20 % 2 == 0) 0x000000 else 0x0000FF }); val r = dibuja(PhotoEdit(zones = listOf(de(f).copy(blur = 1f))))
        for (y in 0 until 600 step 3) for (x in 60 until 740 step 3) { val k = area.at((x + 0.5) / 800, (y + 0.5) / 600); if (k == 0f) assertTrue(r.rgb(x, y).let { it[0] == 0 && it[2] in 90..165 }, "$x $y ${r.rgb(x, y)}") else if (k == 1f) assertEquals(listOf(255, 0, 0), r.rgb(x, y)) }
        val gris = trae(archivo(800, 600) { _, _ -> 0x646464 }); val luz = dibuja(PhotoEdit(zones = listOf(de(gris).copy(exposure = 1f)))); assertTrue(luz.rgb(5, 5)[1] > 125); assertEquals(listOf(255, 0, 0), luz.rgb(400, 300))
    }

    /** La vista y el trozo al 100 % son lo que se exporta, también con una foto grande que se lee de su copia. */
    @Test fun laVistaEsLoQueSeExporta() {
        val q = foto(3200, 2400, ::sucio); p = q; val f = trae(archivo(4000, 3000) { x, y -> sucio(x / 8, y / 8) })
        for ((e, z) in listOf(PhotoEdit() to de(f), PhotoEdit(turns = 1, zoom = 2f) to de(f.copy(zoom = 1.6f, cx = 0.2f)).copy(blur = 0.3f, warmth = 0.4f), PhotoEdit(flip = true, straighten = 12f, aspect = "1:1") to de(f, false), PhotoEdit() to de(f.copy(turns = 1, flip = true, straighten = 14f, cx = 0.3f)))) {
            val con = e.copy(zones = listOf(z)); val big = dibuja(con, q); val o = AppDisk.temp() + "/v.png"; val plan = PhotoGeometry.plan(3200, 2400, con); val w = PhotoGeometry.around(plan.width / 3, plan.height / 4, 300, 200, plan.width, plan.height, plan.zones!!.reach)
            assertNull(PhotoProjects.renderClose(q, con, w, o)); val c = ImageIO.read(File(o)); val x0 = plan.width / 3 - w.x; val y0 = plan.height / 4 - w.y
            for (x in x0 until x0 + 300 step 3) for (y in y0 until y0 + 200 step 3) assertTrue(cerca(c.rgb(x, y), big.rgb(w.x + x, w.y + y), 2), "$e $x $y ${c.rgb(x, y)} ${big.rgb(w.x + x, w.y + y)}")
            assertNull(PhotoProjects.renderSmall(q, con, 640, 0.9f, o)); val s = ImageIO.read(File(o)); val k = big.width / s.width; var t = 0.0; var m = 0
            for (x in 2 until s.width - 2 step 5) for (y in 2 until s.height - 2 step 5) { var v = 0; for (dx in 0 until k) for (dy in 0 until k) v += big.rgb((x * big.width / s.width + dx).coerceAtMost(big.width - 1), (y * big.height / s.height + dy).coerceAtMost(big.height - 1))[1]; t += abs(v / (k * k) - s.rgb(x, y)[1]); m++ }; println("OTRA vista media ${t / m}"); assertTrue(t / m < 5, "$e ${t / m}")
        }
        assertTrue(File(AppDisk.caches()).list()!!.any { it.startsWith("editor-copia-${q.id}-fondo-") }); assertTrue(PhotoProjects.delete(q.id)); assertTrue(File(AppDisk.caches()).list()!!.none { it.startsWith("editor-copia-${q.id}-fondo-") })
    }

    @Test fun colocarla() {
        val f = ZonePhoto("fondo-1.jpg", 1600, 600); val r = 800f / 600
        assertEquals(2f to 1f, f.span(r)); val m = f.moved(0.25f, 0.3f, 1f, r); assertTrue(abs(m.cx - 0.25f) < 1e-4 && m.cy == 0.5f); assertEquals(0f, f.moved(3f, 0f, 1f, r).cx)
        // Al ampliar, lo del centro sigue en el centro.
        val g = f.copy(cx = 0.2f, zoom = 1.5f, cy = 0.9f); val n = g.moved(0f, 0f, 2f, r); 
        fun centro(z: ZonePhoto) = z.span(r).let { (a, b) -> ((a - 1) * z.cx + 0.5f) / a to ((b - 1) * z.cy + 0.5f) / b }
        assertEquals(3f, n.zoom); assertTrue(abs(centro(g).first - centro(n).first) < 1e-4 && abs(centro(g).second - centro(n).second) < 1e-4)
        assertEquals(5f, f.moved(0f, 0f, 90f, r).zoom); assertEquals(ZonePhoto("fondo-1.jpg", 9, 9), ZonePhoto("fondo-1.jpg", 9, 9, Float.NaN, Float.NaN, Float.NaN).clamped())
    }

    /** Girada y en espejo sale lo mismo que con el archivo ya girado y reflejado; y cada botón hace eso con lo que se ve. */
    @Test fun giradaYEnEspejo() {
        fun gira(a: BufferedImage) = BufferedImage(a.height, a.width, BufferedImage.TYPE_INT_RGB).also { b -> for (y in 0 until a.height) for (x in 0 until a.width) b.setRGB(a.height - 1 - y, x, a.getRGB(x, y)) }
        fun espejo(a: BufferedImage) = BufferedImage(a.width, a.height, BufferedImage.TYPE_INT_RGB).also { b -> for (y in 0 until a.height) for (x in 0 until a.width) b.setRGB(a.width - 1 - x, y, a.getRGB(x, y)) }
        fun pon(a: BufferedImage) = File(AppDisk.temp(), "g-${System.nanoTime()}.png").also { ImageIO.write(a, "png", it) }.path.replace('\\', '/')
        val ruta = mapa(900, 500); val base = ImageIO.read(File(ruta)); val f = trae(ruta)
        for (t in 0..3) for (m in listOf(false, true)) { var b = base; repeat(t) { b = gira(b) }; if (m) b = espejo(b); val g = trae(pon(b))
            val x = dibuja(PhotoEdit(zones = listOf(de(f.copy(turns = t, flip = m, zoom = 1.4f, cx = 0.2f, cy = 0.7f))))); val y = dibuja(PhotoEdit(zones = listOf(de(g.copy(zoom = 1.4f, cx = 0.2f, cy = 0.7f)))))
            for (v in 0 until 600 step 23) for (u in 0 until 800 step 23) assertTrue(cerca(x.rgb(u, v), y.rgb(u, v), 2), "$t $m $u $v ${x.rgb(u, v)} ${y.rgb(u, v)}") }
        // En un marco cuadrado, girar o reflejar la foto es girar o reflejar el resultado, también enderezada.
        fun cuadro(z: ZonePhoto) = dibuja(PhotoEdit(aspect = "1:1", zones = listOf(PhotoZone(ZoneKind.BRUSH, invert = true, photo = z))))
        for (z in listOf(f.copy(cx = 0.2f, zoom = 1.3f, cy = 0.9f), f.copy(turns = 1, flip = true, straighten = 20f, cx = 0.3f, cy = 0.8f, zoom = 1.5f), f.copy(turns = 3, straighten = -33f, cx = 0.9f))) { val a = cuadro(z); for ((n, q, w) in listOf(Triple("derecha", z.turned(true), gira(a)), Triple("izquierda", z.turned(false), gira(gira(gira(a)))), Triple("espejo", z.mirrored(), espejo(a)))) { val b = cuadro(q); for (v in 2 until a.height - 2 step 17) for (u in 2 until a.width - 2 step 17) assertTrue(cerca(b.rgb(u, v), w.rgb(u, v), 3), "$z $n $u $v ${b.rgb(u, v)} ${w.rgb(u, v)}") } }
        val casi = f.copy(straighten = 12f, cx = 0.25f, cy = 0.5f); assertEquals(casi, casi.turned(true).turned(false)); assertEquals(casi, casi.mirrored().mirrored()); var v = casi.mirrored(); repeat(4) { v = v.turned(true) }; assertEquals(casi.mirrored(), v)
    }

    /** Con cualquier ángulo llena el marco, hasta las esquinas, y el dedo la lleva derecha por la pantalla. */
    @Test fun enderezadaLlenaYSigueAlDedo() {
        val verde = trae(archivo(900, 500) { _, _ -> 0x00C800 })
        for (t in 0..1) for (g in listOf(-45f, -17f, -0.4f, 3f, 30f, 45f)) for ((x, y) in listOf(0f to 0f, 1f to 1f, 0.5f to 0.5f, 0f to 1f)) { val r = dibuja(PhotoEdit(zones = listOf(PhotoZone(ZoneKind.BRUSH, invert = true, photo = verde.copy(turns = t, straighten = g, cx = x, cy = y)))))
            for (u in 0 until 800) for (v in listOf(0, 599)) assertTrue(cerca(r.rgb(u, v), listOf(0, 200, 0), 2), "$t $g $x $y $u $v ${r.rgb(u, v)}"); for (v in 0 until 600) for (u in listOf(0, 799)) assertTrue(cerca(r.rgb(u, v), listOf(0, 200, 0), 2), "$t $g $x $y $u $v ${r.rgb(u, v)}") }
        val de = PhotoGeometry.plan(800, 600, PhotoEdit())
        fun va(z: ZonePhoto, x: Double, y: Double) = com.allthis.ios.data.PhotoUnder(z, 800, 600, 0, 0, 800, 600).plan(de).let { it.a * x + it.c * y + it.tx to it.b * x + it.d * y + it.ty }
        for (z in listOf(verde.copy(zoom = 3f), verde.copy(zoom = 3f, turns = 1, straighten = 30f), verde.copy(zoom = 3f, turns = 2, flip = true, straighten = -41f))) { val a = va(z, 300.0, 200.0); val b = va(z.moved(0.05f, -0.08f, 1f, 800f / 600), 300.0, 200.0); assertTrue(abs(b.first - a.first - 40) < 0.1 && abs(b.second - a.second + 48) < 0.1, "$z $a $b") }
        // El sitio justo de cada punto: el de la misma foto ya girada y reflejada.
        for (t in 0..3) for (m in listOf(false, true)) for ((x, y) in listOf(0.0 to 0.0, 900.0 to 500.0, 130.0 to 410.0)) { var q = x to y; var w = 900; var h = 500; repeat(t) { q = h - q.second to q.first; w = h.also { h = w } }; if (m) q = w - q.first to q.second
            val a = va(verde.copy(turns = t, flip = m, zoom = 1.4f, cx = 0.2f, cy = 0.7f), x, y); val b = va(ZonePhoto(verde.file, w, h, 1.4f, 0.2f, 0.7f), q.first, q.second); assertTrue(abs(a.first - b.first) < 0.01 && abs(a.second - b.second) < 0.01, "$t $m $x $y $a $b") }
        // Sin tocar nada de esto, la cuenta es la de siempre.
        val p0 = com.allthis.ios.data.PhotoUnder(verde.copy(cx = 0.2f), 800, 600, 0, 0, 800, 600).plan(de); assertEquals(0.0, p0.b); assertEquals(0.0, p0.c); assertEquals(1.2, p0.a, 1e-6); assertEquals(1.2, p0.d, 1e-6); assertEquals(-56.0, p0.tx, 1e-3); assertEquals(0.0, p0.ty, 1e-3)
        assertEquals(ZonePhoto("fondo-1.jpg", 9, 9, turns = 3, straighten = 45f), ZonePhoto("fondo-1.jpg", 9, 9, turns = -5, straighten = 400f).clamped()); assertEquals(0f, ZonePhoto("fondo-1.jpg", 9, 9, straighten = Float.NaN).clamped().straighten)
    }

    /** Los botones se guardan, se deshacen uno a uno, y una AllThis anterior no abre un proyecto que enseñaría mal. */
    @Test fun girarReflejarYEnderezarEnLaPantalla() { val f = trae(mapa(900, 500)); guarda(PhotoEdit(zones = listOf(de(f)))); assertTrue(p.needs < 5)
        for (q in listOf(f.copy(turns = 1), f.copy(flip = true), f.copy(straighten = 2f))) assertEquals(5, p.copy(history = p.history.push(PhotoEdit(zones = listOf(de(q))))).needs, "$q")
        en { toca("editor-fondo-derecha"); assertEquals(1, zonas[0].photo!!.turns); toca("editor-fondo-espejo"); assertTrue(zonas[0].photo!!.flip); toca("editor-fondo-izquierda"); assertEquals(2, zonas[0].photo!!.turns)
            lleva("editor-fondo-enderezar").performSemanticsAction(SemanticsActions.SetProgress) { it(12f) }; waitForIdle(); espero { waitForIdle(); zonas[0].photo!!.straighten == 12f }
            val q = PhotoProjects.load(p.id).project!!; assertEquals(5, q.needs); assertEquals(0, q.history.current.turns)
            repeat(4) { onNodeWithTag("editor-deshacer").performClick(); waitForIdle() }; espero { waitForIdle(); zonas[0].photo == f } } }

    /** Un archivo del proyecto no puede llevar fuera de su carpeta; si falta la foto, se dice y no se exporta nada. */
    @Test fun archivosRaros() {
        for (n in listOf("../otro/original.jpg", "fondo-../x.jpg", "fondo-1.exe", "original.jpg", "fondo-1/2.jpg")) assertTrue(!ZonePhoto(n, 10, 10).safe, n); assertTrue(ZonePhoto("fondo-12-3.heic", 10, 10).safe); assertTrue(!ZonePhoto("fondo-1.jpg", 0, 10).safe)
        val f = trae(mapa(800, 600)); guarda(PhotoEdit(zones = listOf(de(f)))); assertEquals(f, zonas[0].photo); val doc = File(PhotoProjects.dir(p.id), PhotoProjects.FILE); val bien = doc.readText(); doc.writeText(bien.replace(f.file, "../${f.file}")); assertTrue(PhotoProjects.load(p.id).problem != null); doc.writeText(bien); assertNull(PhotoProjects.load(p.id).problem)
        assertTrue(File(PhotoProjects.dir(p.id), f.file).delete()); val r = kotlinx.coroutines.runBlocking { PhotoExport.render(p, ExportSize.FULL, ExportQuality.HIGH) }; assertNull(r.path); assertTrue("puesta en una zona" in r.error!!, r.error)
        assertTrue(PhotoProjects.bringBack("no-existe", mapa(10, 10)).isFailure); assertTrue(!File(PhotoProjects.dir("no-existe")).exists())
    }

    @Test fun enElFondoDeLoEncontrado() {
        val f = ZonePhoto("fondo-1.jpg", 80, 60); val s = PhotoZone(ZoneKind.SUBJECT, exposure = 0.5f, area = area); val suyo = s.copy(warmth = 0.4f)
        assertEquals(listOf(de(f)) to 0, BackSpot(PhotoEdit(zones = listOf(s)), 0, true).put(PhotoEdit(zones = listOf(s)), f)!!.let { it.first.zones to it.second })
        assertEquals(listOf(suyo, de(f)) to 1, BackSpot(PhotoEdit(zones = listOf(suyo)), 0, true).put(PhotoEdit(zones = listOf(suyo)), f)!!.let { it.first.zones to it.second })
        // Donde había desenfoque o color, solo la foto; entre una foto y otra, los ajustes se quedan.
        assertEquals(listOf(suyo, de(f)), BackSpot(PhotoEdit(zones = listOf(suyo)), 0, true).put(PhotoEdit(zones = listOf(suyo, fondo(0.5f))), f)!!.first.zones); val g = f.copy(file = "fondo-2.jpg"); assertEquals(de(g).copy(blur = 0.3f), de(f).copy(blur = 0.3f).showing(g))
        // La zona ha cambiado de ajustes mientras llegaba, o ya no está, o no cabe otra.
        assertEquals(1, tras(PhotoEdit(zones = listOf(s)), 0, true, PhotoEdit(zones = listOf(suyo)), f)!!.second); assertNull(BackSpot(PhotoEdit(zones = listOf(s)), 0, true).put(PhotoEdit(), f)); assertNull(PhotoEdit(zones = List(7) { PhotoZone(exposure = 0.1f) } + suyo).behind(7) { showing(f) })
        assertEquals(listOf(PhotoZone(ZoneKind.OVAL, photo = f)), BackSpot(PhotoEdit(zones = listOf(PhotoZone(exposure = 0.5f))), 0, false).put(PhotoEdit(zones = listOf(PhotoZone(exposure = 0.5f))), f)!!.first.zones); assertNull(PhotoZone(fill = 0xFF000000, photo = f).clamped().fill)
    }

    /** La zona elegida sigue siendo la suya aunque se retoque mientras llega, aunque haya otra igual o con la misma forma. */
    @Test fun vaASuZona() {
        val f = ZonePhoto("fondo-1.jpg", 80, 60); val g = f.copy(file = "fondo-2.jpg"); val suyo = PhotoZone(ZoneKind.SUBJECT, warmth = 0.4f, area = area); fun e(vararg z: PhotoZone) = PhotoEdit(zones = z.toList())
        // Cambiar la del fondo mientras se mueve uno de sus mandos: la persona no se toca.
        assertEquals(listOf(suyo, de(g).copy(blur = 0.2f)), tras(e(suyo, de(f)), 1, false, e(suyo, de(f).copy(blur = 0.2f)), g)!!.first.zones)
        // Dos iguales: cambia la elegida.
        assertEquals(listOf(de(f), de(g)) to 1, tras(e(de(f), de(f)), 1, false, e(de(f), de(f)), g)!!.let { it.first.zones to it.second })
        // Se ha pintado o movido.
        val t = listOf(ZoneStroke(listOf(1000, 1000), 0.05f)); assertEquals(listOf(suyo.copy(strokes = t), de(f).copy(strokes = t)), tras(e(suyo), 0, true, e(suyo.copy(strokes = t)), f)!!.first.zones); val o = PhotoZone(); assertEquals(0.7f, BackSpot(e(o), 0, false).follow(listOf(o), listOf(o.copy(x = 0.7f))).follow(listOf(o.copy(x = 0.7f)), listOf(o.copy(x = 0.7f), PhotoZone(ZoneKind.FADE))).put(e(o.copy(x = 0.7f), PhotoZone(ZoneKind.FADE)), f)!!.first.zones[0].x)
        // Se ha quitado: la que ocupa su sitio es otra.
        val b = PhotoZone(x = 0.2f); assertNull(tras(e(o, b), 0, false, e(b), f)); assertEquals(0, tras(e(o, b), 1, false, e(b), f)!!.second)
        // Se quita y se añade otra del mismo tipo: no pasa por ella. Si se deshace, vuelve a ser la suya, esté donde esté.
        val c = PhotoZone(x = 0.9f); val sin = BackSpot(e(o, b), 0, false).follow(listOf(o, b), listOf(b)); assertNull(sin.follow(listOf(b), listOf(b, c)).put(e(b, c), f))
        assertEquals(0, sin.follow(listOf(b), listOf(o, b), back = true).put(e(o, b), f)!!.second); assertEquals(1, BackSpot(e(b), 0, false).follow(listOf(b), listOf(o, b)).put(e(o, b), f)!!.second)
        // Dos iguales y se quita una: queda la otra, que es igual.
        assertEquals(0, tras(e(b, b), 0, false, e(b), f)!!.second); assertEquals(0, tras(e(b, b), 1, false, e(b), f)!!.second); assertEquals(0, BackSpot(e(b), 0, false).follow(listOf(b), listOf(b, b)).put(e(b, b), f)!!.second)
        // Quitar una recién puesta y añadir otra idéntica: tampoco es la suya. Deshaciendo, sí.
        val ida = BackSpot(e(o), 0, false).follow(listOf(o), listOf()); assertNull(ida.follow(listOf(), listOf(o)).put(e(o), f)); assertEquals(0, ida.follow(listOf(), listOf(o), back = true).put(e(o), f)!!.second)
        // Actuar fuera mientras llega: sigue siendo ella. También si «Desenfocar el fondo» la convierte en el fondo pedido.
        assertEquals(de(f).copy(kind = ZoneKind.OVAL, area = null), tras(e(o), 0, false, e(o.copy(invert = true)), f)!!.first.zones.single()); val s = PhotoZone(ZoneKind.SUBJECT, exposure = 0.5f, area = area); assertEquals(listOf(de(f)), tras(e(s), 0, true, e(fondo(0.5f)), f)!!.first.zones)
        // El mismo paso quita una y cambia la que la espera, en los dos órdenes; al deshacerlo, vuelve a su sitio.
        for ((l, n) in listOf(listOf(s, de(g)) to 1, listOf(de(g), s) to 0)) { val x = BackSpot(PhotoEdit(zones = l), n, false).follow(l, listOf(fondo(0.5f))); assertEquals(listOf(de(f)), x.put(e(fondo(0.5f)), f)!!.first.zones); assertEquals(n, x.follow(listOf(fondo(0.5f)), l, back = true).put(PhotoEdit(zones = l), f)!!.second)
            assertNull(BackSpot(PhotoEdit(zones = l), 1 - n, false).follow(l, listOf(fondo(0.5f))).put(e(fondo(0.5f)), f)) }
        // Se salió sin guardar: en el disco sigue en su sitio de antes.
        assertEquals(1, tras(e(o, b), 1, false, e(b), f, e(o, b))!!.second)
    }

    private fun tras(a: PhotoEdit, n: Int, behind: Boolean, b: PhotoEdit, f: ZonePhoto, en: PhotoEdit = b) = BackSpot(a, n, behind).follow(a.zones, b.zones).put(en, f)

    /** En la pantalla: se quita el óvalo que la esperaba y se añade otro. La foto no cae en ninguno. */
    @Test fun noVaAOtraIgual() { val a = PhotoZone(x = 0.2f, warmth = 0.3f); val b = PhotoZone(x = 0.8f, warmth = 0.6f); guarda(PhotoEdit(zones = listOf(a, b))); PhotoPicker.hold = true; Device.photo = mapa(80, 60)
        en { toca("editor-zona-foto"); espera("editor-fondo-llegando"); toca("editor-zona-quitar"); toca("editor-zona-nueva-oval"); assertEquals(2, zonas.size); runOnIdle { PhotoPicker.deliver() }; espera("editor-fondo-error"); assertEquals(b, zonas[0]); assertTrue(zonas.all { it.photo == null }) } }

    /** Lo mismo con óvalos recién puestos, idénticos; y deshaciendo el quitarlo, la foto llega a su sitio. */
    @Test fun deshacerSiLaRecupera() { PhotoPicker.hold = true; Device.photo = mapa(80, 60)
        en { toca("editor-zona-nueva-oval"); toca("editor-zona-foto"); espera("editor-fondo-llegando"); toca("editor-zona-quitar"); toca("editor-zona-nueva-oval"); runOnIdle { PhotoPicker.deliver() }; espera("editor-fondo-error"); assertNull(zonas.single().photo)
            Device.photo = mapa(80, 60); toca("editor-zona-foto"); espera("editor-fondo-llegando"); toca("editor-zona-quitar"); assertTrue(zonas.isEmpty()); onNodeWithTag("editor-deshacer").performClick(); waitForIdle(); runOnIdle { PhotoPicker.deliver() }; espera("editor-fondo-zoom"); assertTrue(zonas.single().photo != null) } }

    /** Las copias que se quedaron (una exportación en marcha, un guardado fallido) se quitan al volver a abrir; la que aún se puede rehacer y la que está llegando, no. */
    @Test fun lasSueltasSeQuitanAlAbrir() { val f = trae(mapa(80, 60)); val g = trae(mapa(90, 60)); fun hay() = File(PhotoProjects.dir(p.id)).list()!!.filter { it.startsWith("fondo-") }.toSet()
        guarda(PhotoEdit(zones = listOf(de(f)))); p = p.copy(history = p.history.undo()); PhotoProjects.save(p).getOrThrow(); assertEquals(setOf(f.file, g.file), hay())
        en { waitForIdle(); assertEquals(setOf(f.file), hay()) }
        PhotoLots.dress(listOf(p.id), PhotoEdit(warmth = 0.3f), kotlinx.coroutines.Dispatchers.Unconfined); espero { !PhotoLots.state.value.working }; assertEquals(emptySet(), hay()); PhotoLots.clear()
        PhotoPicker.hold = true; Device.photo = mapa(80, 60); PhotoBacks.pick(p.id, BackSpot(PhotoEdit(zones = listOf(PhotoZone())), 0, false), kotlinx.coroutines.Dispatchers.Unconfined)
        val h = trae(mapa(70, 60)); PhotoProjects.dropUnused(p.id, p.history); assertEquals(setOf(h.file), hay()); PhotoPicker.cancel()
        // Con una exportación en marcha, de lo que sea, tampoco: puede estar leyéndola.
        val fin = kotlinx.coroutines.CompletableDeferred<Unit>(); PhotoExporter.start("otro", ExportRequest(), kotlinx.coroutines.Dispatchers.Unconfined, com.allthis.ios.data.ExportWords("", { it }, { it })) { _, _ -> fin.await(); com.allthis.ios.data.ExportResult(null, 0, 0, 0, "no") }
        assertTrue(PhotoExporter.busy); PhotoProjects.dropUnused(p.id, p.history); assertEquals(setOf(h.file), hay()); fin.complete(Unit); espero { !PhotoExporter.busy }; PhotoExporter.forget("otro")
        PhotoProjects.dropUnused(p.id, p.history); assertEquals(emptySet(), hay()) }

    /** El borde, que en la foto lleva mezclado el verde del fondo, no deja cerco con la foto nueva detrás. */
    @Test fun sinCercoDelFondoDeAntes() {
        val q = foto(800, 600) { x, y -> val k = area.at((x + 0.5) / 800, (y + 0.5) / 600); ((255 * k).toInt() shl 16) or ((255 * (1 - k)).toInt() shl 8) }; val azul = PhotoProjects.bringBack(q.id, archivo(80, 60) { _, _ -> 0x0000FF }).getOrThrow()
        val r = dibuja(PhotoEdit(zones = listOf(de(azul))), q); var borde = 0; var verde = 0
        for (y in 100 until 500 step 3) for (x in 200 until 600) { val k = area.at((x + 0.5) / 800, (y + 0.5) / 600); if (k > 0.05f && k < 0.95f) borde++; verde = maxOf(verde, r.rgb(x, y)[1]) }
        assertTrue(borde > 100 && verde <= 8, "$borde $verde")
    }

    /** Transparente y otra foto a la vez, en los dos órdenes: antes se cerraba la app. */
    @Test fun conTransparencia() {
        val azul = trae(archivo(80, 60) { _, _ -> 0x0000FF }); val clara = fondo(fill = PhotoZone.CLEAR); val o = PhotoZone(ZoneKind.OVAL, x = 0f, y = 0f, w = 0.2f, h = 0.2f, soft = 0.5f, photo = azul)
        val r = dibuja(PhotoEdit(zones = listOf(clara, o))); assertEquals(0xFF0000FF.toInt(), r.getRGB(0, 0)); assertEquals(0, r.getRGB(795, 5)); assertEquals(0xFFFF0000.toInt(), r.getRGB(400, 300)); for (x in 0 until 300) if (r.getRGB(x, 0) ushr 24 in 1..254) assertEquals(listOf(0, 0, 255), r.rgb(x, 0))
        assertEquals(0, dibuja(PhotoEdit(zones = listOf(o, clara))).getRGB(0, 0)); val s = dibuja(PhotoEdit(zones = listOf(clara, de(azul, false)))); for (x in 0 until 800) { val k = area.at((x + 0.5) / 800, 300.5 / 600); assertTrue(abs((s.getRGB(x, 300) ushr 24) - k * 255) <= 1 && (k * 255 < 1 || s.rgb(x, 300) == listOf(0, 0, 255)), "$x $k") }
        guarda(PhotoEdit(zones = listOf(clara, o))); assertNull(PhotoProjects.renderThumb(p))
    }

    /** Lo que ya no se puede rehacer deja libre su sitio; lo que aún está en el historial, no. */
    @Test fun lasCopiasSinUsoSeQuitan() { Device.photo = mapa(80, 60); guarda(PhotoEdit(zones = listOf(PhotoZone(ZoneKind.SUBJECT, warmth = 0.4f, area = area)))); fun hay() = File(PhotoProjects.dir(p.id)).list()!!.filter { it.startsWith("fondo-") }
        en { toca("editor-zona-fondo-foto"); espera("editor-fondo-zoom"); val una = hay().single(); onNodeWithTag("editor-deshacer").performClick(); waitForIdle(); assertEquals(listOf(una), hay()); toca("editor-zona-invertir"); assertEquals(emptyList(), hay())
            onNodeWithTag("editor-deshacer").performClick(); waitForIdle(); Device.photo = mapa(90, 60); toca("editor-zona-fondo-foto"); espera("editor-fondo-zoom"); val dos = hay().single(); Device.photo = mapa(70, 60); toca("editor-fondo-otra"); espero { waitForIdle(); hay().size == 2 }; espero { waitForIdle(); zonas[1].photo!!.file != dos }; assertEquals(zonas.size, 2) } }

    /** Con el dedo en un mando se espera a que lo suelte; un temblor no la mueve; para otro proyecto se dice; y borrar el que la pidió la cancela. */
    @Test fun elDedoManda() { val s = PhotoZone(ZoneKind.SUBJECT, warmth = 0.4f, area = area); guarda(PhotoEdit(zones = listOf(s))); PhotoPicker.hold = true; Device.photo = mapa(1600, 600)
        en { toca("editor-zona-fondo-foto"); espera("editor-fondo-llegando"); val m = onNodeWithTag("editor-zonas-dibujo"); m.performTouchInput { down(Offset(50f, 50f)); moveBy(Offset(30f, 0f)); moveBy(Offset(30f, 0f)) }; runOnIdle { PhotoPicker.deliver() }; Thread.sleep(400); waitForIdle(); assertEquals(listOf(s), zonas); m.performTouchInput { moveBy(Offset(30f, 0f)); up() }
            espero { waitForIdle(); zonas.size == 2 }; assertEquals(1, zonas[0].strokes.size); assertEquals(zonas[0].strokes, zonas[1].strokes); espera("editor-fondo-zoom")
            val pasos = h.states.size; m.performTouchInput { down(Offset(100f, 100f)); moveBy(Offset(2f, 0f)); up() }; waitForIdle(); assertEquals(pasos, h.states.size); assertEquals(0.5f, zonas[1].photo!!.cx)
            Device.photo = mapa(80, 60); toca("editor-fondo-otra"); espera("editor-fondo-llegando") }
        val a = p; p = foto(80, 60) { _, _ -> 0 }; guarda(PhotoEdit(zones = listOf(PhotoZone(exposure = 0.1f)))); en { lleva("editor-fondo-otro-proyecto"); lleva("editor-zona-foto").assertIsNotEnabled() }
        com.allthis.ios.data.PhotoShelf.delete(a.id, kotlinx.coroutines.Dispatchers.Default); espero { PhotoBacks.state.value.adding == null }; en { lleva("editor-zona-foto").assertIsEnabled(); assertTrue(!hay("editor-fondo-otro-proyecto")) }
    }

    @Test fun enUnPincelVacioPrimeroSePinta() { Device.photo = mapa(80, 60); en { toca("editor-zona-nueva-brush"); toca("editor-zona-foto"); espera("editor-fondo-zoom"); assertTrue("pinta en la foto con el dedo" in texto()); assertTrue(!hay("editor-pincel-mover")); onNodeWithTag("editor-zonas-dibujo").performTouchInput { down(Offset(100f, 100f)); moveBy(Offset(60f, 0f)); up() }; waitForIdle(); assertEquals(1, zonas[0].strokes.size); assertTrue(hay("editor-pincel-mover") && hay("editor-pincel-tamano"))
        // Al deshacer lo pintado ya no hay foto a la vista que mover: el dedo vuelve a pintar.
        toca("editor-pincel-mover"); onNodeWithTag("editor-deshacer").performClick(); waitForIdle(); assertEquals(0, zonas[0].strokes.size); assertTrue(!hay("editor-pincel-mover")); onNodeWithTag("editor-zonas-dibujo").performTouchInput { down(Offset(100f, 100f)); moveBy(Offset(60f, 0f)); up() }; waitForIdle(); assertEquals(1, zonas[0].strokes.size) } }

    @Test fun enTresToques() { Device.photo = mapa(1600, 600); en {
        toca("editor-zona-nueva-subject"); espera("editor-zona-elegida"); toca("editor-zona-fondo-foto"); espera("editor-fondo-zoom"); val f = zonas.single().photo!!; assertEquals(de(f), zonas.single()); assertTrue("Arrastra la foto puesta" in texto()); assertTrue(!hay("editor-pincel-tamano"))
        // Con el dedo y con dos.
        onNodeWithTag("editor-zonas-dibujo").performTouchInput { down(Offset(width * 0.5f, height * 0.5f)); repeat(10) { moveBy(Offset(width * 0.02f, 0f)) }; up() }; waitForIdle(); assertTrue(abs(zonas[0].photo!!.cx - 0.3f) < 0.03f, "${zonas[0].photo}"); assertTrue(zonas[0].strokes.isEmpty())
        onNodeWithTag("editor-zonas-dibujo").performTouchInput { pinch(Offset(width * 0.45f, height * 0.5f), Offset(width * 0.3f, height * 0.5f), Offset(width * 0.55f, height * 0.5f), Offset(width * 0.7f, height * 0.5f)) }; waitForIdle(); assertTrue(zonas[0].photo!!.zoom > 2f, "${zonas[0].photo}")
        val pasos = h.at; onNodeWithTag("editor-deshacer").performClick(); waitForIdle(); assertEquals(1f, zonas[0].photo!!.zoom); assertEquals(pasos - 1, h.at)
        // Pintar sigue corrigiendo lo encontrado.
        toca("editor-pincel-pintar"); assertTrue("se ve otra foto en el fondo" in texto()); onNodeWithTag("editor-zonas-dibujo").performTouchInput { down(Offset(20f, 20f)); moveBy(Offset(30f, 0f)); up() }; waitForIdle(); assertEquals(1, zonas[0].strokes.size)
        toca("editor-pincel-mover"); lleva("editor-fondo-x"); lleva("editor-fondo-y"); toca("editor-fondo-quitar"); assertNull(zonas[0].photo); assertTrue(!hay("editor-pincel-mover") && hay("editor-pincel-tamano"))
        onNodeWithTag("editor-deshacer").performClick(); waitForIdle(); toca("editor-zona-rellenar"); assertNull(zonas[0].photo); assertEquals(0xFFFFFFFF, zonas[0].fill)
    } }

    @Test fun seExportaConElla() { val f = trae(mapa(800, 600)); guarda(PhotoEdit(zones = listOf(de(f)))); en { irAFoto("exportar"); waitForIdle(); assertTrue(!hay("editor-aviso-png")); toca("editor-a-fotos"); espera("editor-exportada"); val im = ImageIO.read(MediaSave.saved.single().first.inputStream()); assertTrue(cerca(im.rgb(5, 595), listOf(2, 0, 253), 6), "${im.rgb(5, 595)}"); assertTrue(cerca(im.rgb(400, 300), listOf(254, 0, 0), 4)) } }

    /** Mientras llega se puede cancelar; el error se dice y se cierra; y con la pantalla cerrada la foto se pone igual. */
    @Test fun mientrasLlega() { val s = PhotoZone(ZoneKind.SUBJECT, exposure = 0.5f, area = area); guarda(PhotoEdit(zones = listOf(s))); PhotoPicker.hold = true; Device.photo = mapa(80, 60)
        en { toca("editor-zona-fondo-foto"); espera("editor-fondo-llegando"); lleva("editor-zona-fondo-foto").assertIsNotEnabled(); toca("editor-fondo-cancelar"); assertTrue(!hay("editor-fondo-llegando")); assertEquals(listOf(s), zonas)
            toca("editor-zona-fondo-foto"); runOnIdle { PhotoPicker.deliver("No se ha podido traer esa foto.") }; espera("editor-fondo-error"); toca("editor-fondo-error-cerrar"); assertTrue(!hay("editor-fondo-error")); toca("editor-zona-fondo-foto"); espera("editor-fondo-llegando") }
        val antes = com.allthis.ios.data.PhotoShelf.state.value.changes; PhotoPicker.deliver(); espero { zonas[0].photo != null }; espero { com.allthis.ios.data.PhotoShelf.state.value.changes > antes }; assertEquals(de(zonas[0].photo!!), zonas.single()); assertTrue(File(PhotoProjects.dir(p.id), zonas[0].photo!!.file).exists())
    }

    /** Si la zona ya no está, se dice y la copia no se queda ocupando sitio. */
    @Test fun siYaNoHayDonde() { guarda(PhotoEdit(zones = listOf(PhotoZone(ZoneKind.SUBJECT, warmth = 0.5f, area = area)))); PhotoPicker.hold = true; Device.photo = mapa(80, 60); en { toca("editor-zona-fondo-foto"); espera("editor-fondo-llegando"); toca("editor-zona-quitar"); runOnIdle { PhotoPicker.deliver() }; espera("editor-fondo-error"); assertTrue(zonas.isEmpty()); assertTrue(File(PhotoProjects.dir(p.id)).list()!!.none { it.startsWith("fondo-") }) } }

    @Test fun tambienEnUnOvalo() { Device.photo = mapa(800, 600); en { toca("editor-zona-nueva-oval"); toca("editor-zona-foto"); espera("editor-fondo-zoom"); assertEquals(0f, zonas[0].exposure); assertTrue("arrástralo" in texto()); Device.photo = mapa(400, 600); toca("editor-fondo-otra"); espero { waitForIdle(); File(PhotoProjects.dir(p.id)).list()!!.count { it.startsWith("fondo-") } == 2 } } }

    @Test fun tarda() { val q = foto(1600, 1200, ::sucio); p = q; val f = trae(archivo(4000, 3000) { x, y -> sucio(x / 8, y / 8) }); val o = AppDisk.temp() + "/t.jpg"; repeat(4) { val t = System.nanoTime(); assertNull(PhotoProjects.renderSmall(q, PhotoEdit(zones = listOf(de(f))), 1600, 0.9f, o)); println("OTRA ${(System.nanoTime() - t) / 1_000_000} ms") } }

    @Test fun cabeYSeCaptura() {
        p = foto(1200, 900) { x, y -> if (area.at(x / 1200.0, y / 900.0) > 0.5f) 0xC06040 else sucio(x, y) }; val mal = mutableListOf<String>(); val f = trae(archivo(1600, 900) { x, y -> if (y < 600) 0x70B0E0 + (y / 6 shl 8) / 256 * 256 else 0x4C8A3C + (x / 40 % 2) * 0x080808 })
        fun SkikoComposeUiTest.saca(n: String) { waitForIdle(); Thread.sleep(700); waitForIdle(); File(out, "$n.png").writeBytes(Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        for ((w, a) in listOf(320 to 568, 430 to 932)) for (l in listOf(1f, 1.5f, 2f)) { guarda(PhotoEdit(zones = listOf(de(f)))); en(w, a, l, px = 2f) { val n = "${w}_letra${(l * 100).toInt()}"; fun mira(t: String) { val b = lleva(t).fetchSemanticsNode(); if (b.boundsInRoot.height < 88 || b.boundsInRoot.width < b.size.width - 1) mal += "$n $t: ${b.boundsInRoot} de ${b.size}" }
            toca("editor-pincel-mover"); saca("otra_mover_$n"); mira("editor-fondo-quitar"); lleva("editor-fondo-espejo"); saca("otra_girar_$n"); for (b in listOf("izquierda", "derecha", "espejo")) mira("editor-fondo-$b"); lleva("editor-fondo-zoom"); saca("otra_colocar_$n"); lleva("editor-zona-blur"); saca("otra_mandos_$n"); mira("editor-zona-rellenar") } }
        PhotoPicker.hold = true; Device.photo = mapa(80, 60); guarda(PhotoEdit(zones = listOf(PhotoZone(ZoneKind.SUBJECT, warmth = 0.1f, area = area)))); for (l in listOf(1f, 2f)) en(320, 568, l, px = 2f) { val b = lleva("editor-zona-fondo-foto").fetchSemanticsNode(); if (b.boundsInRoot.height < 88) mal += "foto $l ${b.boundsInRoot}"; saca("otra_atajos_320_letra${(l * 100).toInt()}"); toca("editor-zona-fondo-foto"); lleva("editor-fondo-llegando"); saca("otra_llegando_320_letra${(l * 100).toInt()}"); toca("editor-fondo-cancelar") }
        guarda(PhotoEdit(zones = listOf(de(f)))); for (t in IosThemes.all) en(tema = t.key, px = 2f) { toca("editor-pincel-mover"); lleva("editor-fondo-zoom"); saca("otra_tema_${t.key}") }
        assertTrue(mal.isEmpty(), mal.joinToString("\n"))
    }
}
