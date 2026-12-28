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
import com.allthis.ios.data.PhotoSheet
import com.allthis.ios.data.Lens
import com.allthis.ios.data.patch
import com.allthis.ios.ui.unshaped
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

/** Bloque 2f (2 de 2) del editor de fotos: las cuatro esquinas de una hoja o un cuadro. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class EditorEsquinasTest {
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
    private fun SkikoComposeUiTest.hay(tag: String) = onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun olvida() = PhotoExporter.states.value.keys.forEach(PhotoExporter::forget)
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-esquinas").toFile().path); PhotoEngine.failWith = null; PhotoFinder.corners = null; PhotoFinder.answer = null; olvida(); MediaSave.saved.clear(); MediaSave.refuse = null; p = foto(800, 600) { x, y -> lisa(x, y, 800, 600) } }
    @After fun luego() { PhotoFinder.corners = null; olvida(); MediaSave.saved.clear() }

    /** La hoja ficticia, en partes de ella: renglones, un margen y una marca arriba a la izquierda. */
    private fun hoja(u: Double, v: Double): Int = if (u < 0.2 && v < 0.12) 0xC03020 else if (u in 0.1..0.9 && (v * 14) % 1.0 in 0.35..0.6) 0x303840 else 0xF4F0E6
    /** La foto de una hoja de [ancho] × 1 hecha con la cámara a [f] lados mayores, girada [v], [h] y [z] grados. Devuelve también dónde caen sus esquinas. */
    private fun toma(ancho: Double, v: Double, h: Double, z: Double, f: Double = 0.75, w: Int = 1200, alto: Int = 900): Pair<PhotoProject, List<Float>> {
        val long = maxOf(w, alto).toDouble(); val a = Math.toRadians(v); val b = Math.toRadians(h); val c = Math.toRadians(z); val lejos = 2.0 * f
        fun pt(x: Double, y: Double): Pair<Double, Double> { val x1 = x * Math.cos(c) - y * Math.sin(c); val y1 = x * Math.sin(c) + y * Math.cos(c); val y2 = y1 * Math.cos(a); val z2 = y1 * Math.sin(a); val x3 = x1 * Math.cos(b) + z2 * Math.sin(b); val z3 = -x1 * Math.sin(b) + z2 * Math.cos(b) + lejos; return (f * x3 / z3) * long + w / 2.0 to (f * y2 / z3) * long + alto / 2.0 }
        val e = listOf(-ancho / 2 to -0.5, ancho / 2 to -0.5, ancho / 2 to 0.5, -ancho / 2 to 0.5).map { (x, y) -> pt(x, y) }
        // Del plano de la hoja a la foto, y al revés: la cámara es una matriz de 3 × 3.
        val m = Lens(doubleArrayOf(Math.cos(c) * Math.cos(b) + Math.sin(c) * Math.sin(a) * Math.sin(b), -Math.sin(c) * Math.cos(b) + Math.cos(c) * Math.sin(a) * Math.sin(b), 0.0, Math.sin(c) * Math.cos(a), Math.cos(c) * Math.cos(a), 0.0, (-Math.cos(c) * Math.sin(b) + Math.sin(c) * Math.sin(a) * Math.cos(b)) / f, (Math.sin(c) * Math.sin(b) + Math.cos(c) * Math.sin(a) * Math.cos(b)) / f, lejos / f))
        val x = Lens.move(w / 2.0, alto / 2.0) * Lens.scale(long) * m; val (mx, my) = x.map(-ancho / 2, -0.5); assertEquals(e[0].first, mx, 1e-6); assertEquals(e[0].second, my, 1e-6); val r = x.inverse()
        val q = foto(w, alto) { i, j -> val (s, t) = r.map(i + 0.5, j + 0.5); if (abs(s) <= ancho / 2 && abs(t) <= 0.5 && r.w(i + 0.5, j + 0.5) * r.w(w / 2.0, alto / 2.0) > 0) hoja(s / ancho + 0.5, t + 0.5) else 0x3A5A40 }
        return q to e.flatMap { (a1, b1) -> listOf((a1 / w).toFloat(), (b1 / alto).toFloat()) }
    }

    /** La hoja vuelve a salir de frente, con sus proporciones y su dibujo, venga de donde venga. */
    @Test fun laHojaSaleDeFrente() {
        for ((ancho, v, h, z, f) in listOf(listOf(0.707, 35.0, 0.0, 0.0, 0.75), listOf(0.707, -30.0, 0.0, 12.0, 0.75), listOf(1.3, 0.0, 40.0, 0.0, 0.75), listOf(0.707, 25.0, 30.0, -8.0, 0.75), listOf(0.707, 28.0, -28.0, 5.0, 1.5), listOf(1.0, 0.0, 0.0, 20.0, 0.75))) {
            val (q, c) = toma(ancho, v, h, z, f); assertTrue(PhotoSheet.fits(c)); val im = dibuja(PhotoEdit(corners = c), q); val r = im.width.toDouble() / im.height
            println("ESQUINAS $v $h $z f=$f proporcion $r de $ancho"); assertEquals(ancho, r, ancho * 0.03, "$v $h $z $f"); assertTrue(im.width.toLong() * im.height <= 1200L * 900 + 3000)
            var mal = 0; var n = 0; for (y in 4 until im.height - 4 step 3) for (x in 4 until im.width - 4 step 3) { n++; if (im.rgb(x, y).zip(hoja((x + 0.5) / im.width, (y + 0.5) / im.height).let { listOf((it shr 16) and 255, (it shr 8) and 255, it and 255) }).any { (a, b) -> abs(a - b) > 60 }) mal++ }
            println("ESQUINAS mal $mal de $n"); assertTrue(mal < n * 0.03, "$v $h $z $f: $mal de $n")
        }
    }

    /** Lo que no se puede enderezar no se guarda, y un proyecto dañado se abre con la foto entera. */
    @Test fun lasQueNoValen() {
        val bien = listOf(0.2f, 0.1f, 0.8f, 0.15f, 0.9f, 0.9f, 0.1f, 0.85f); assertTrue(PhotoSheet.fits(bien)); assertEquals(bien, PhotoEdit(corners = bien).clamped().corners)
        for ((q, c) in listOf("cruzadas" to listOf(0.8f, 0.1f, 0.2f, 0.1f, 0.8f, 0.9f, 0.2f, 0.9f), "al revés" to listOf(0.2f, 0.1f, 0.1f, 0.85f, 0.9f, 0.9f, 0.8f, 0.15f), "entrante" to listOf(0.1f, 0.1f, 0.9f, 0.1f, 0.3f, 0.3f, 0.1f, 0.9f), "diminuta" to listOf(0.5f, 0.5f, 0.52f, 0.5f, 0.52f, 0.52f, 0.5f, 0.52f), "de canto" to listOf(0.46f, 0.3f, 0.54f, 0.3f, 1f, 0.9f, 0f, 0.9f), "fuera" to listOf(-0.1f, 0f, 1f, 0f, 1f, 1f, 0f, 1f), "raras" to List(8) { Float.NaN }, "faltan" to listOf(0f, 0f, 1f, 0f), "en línea" to listOf(0.1f, 0.1f, 0.5f, 0.5f, 0.9f, 0.9f, 0.1f, 0.9f))) { assertTrue(!PhotoSheet.fits(c), q); assertEquals(emptyList(), PhotoEdit(corners = c).clamped().corners, q); assertTrue(PhotoGeometry.plan(800, 600, PhotoEdit(corners = c)).flat, q) }
        assertTrue(PhotoEdit(corners = PhotoSheet.whole).isOriginal); assertTrue(PhotoSheet.fits(PhotoSheet.start))
        val e = PhotoEdit(corners = bien, exposure = 0.5f); assertEquals(PhotoEdit(exposure = 0.5f), e.look()); assertEquals(bien, PhotoEdit(corners = bien).wearing(PhotoEdit(warmth = 1f)).corners); assertEquals(bien, e.onlyShape().corners); assertEquals(PhotoEdit(exposure = 0.5f), e.withoutShape()); assertTrue(!e.withoutColor().isOriginal)
        // Una hoja pequeña no se estira hasta el tamaño de la foto.
        PhotoGeometry.plan(800, 600, PhotoEdit(corners = listOf(0.25f, 0.25f, 0.5f, 0.25f, 0.5f, 0.5f, 0.25f, 0.5f))).let { assertEquals(200 to 150, it.width to it.height) }
        guarda(e); assertEquals(e, h.current); assertEquals(e, e.turned(true).turned(false)); assertEquals(e, e.mirrored().mirrored())
    }

    private val torcida = listOf(0.3f, 0.2f, 0.75f, 0.28f, 0.95f, 0.9f, 0.05f, 0.7f)
    /** Muy inclinada: el horizonte pasa por dentro de la foto. */
    private val lejana = listOf(0.42f, 0.35f, 0.58f, 0.35f, 0.98f, 0.95f, 0.02f, 0.95f)

    /** Lo que se ve es lo que sale: entera, al 100 %, con giros, perspectiva, recorte, zonas y otra foto. */
    @Test fun laVistaEsLoQueSeExporta() {
        val g = foto(2400, 1800) { x, y -> lisa(x, y, 2400, 1800) }; val otra = PhotoProjects.bringBack(g.id, foto(900, 700) { x, y -> lisa(y, x, 900, 700) }.let { PhotoProjects.original(it) }).getOrThrow()
        val zs = listOf(PhotoZone(x = 0.5f, y = 0.5f, w = 0.1f, h = 0.06f, angle = 30f, exposure = 1f, blur = 0.3f), PhotoZone(ZoneKind.SUBJECT, invert = true, area = area, photo = otra))
        for (e in listOf(PhotoEdit(corners = torcida), PhotoEdit(corners = lejana), PhotoEdit(corners = torcida, turns = 1, flip = true, straighten = 6f, tiltV = 8f, zoom = 1.3f, detail = PhotoDetail(sharpen = 0.4f)), PhotoEdit(corners = lejana, aspect = "1:1", zones = zs))) {
            val todo = dibuja(e, g); val m = PhotoGeometry.plan(2400, 1800, e); assertEquals(m.width to m.height, todo.width to todo.height); val o = AppDisk.temp() + "/v.png"; assertNull(PhotoProjects.renderSmall(g, e, 700, 1f, o)); val v = ImageIO.read(File(o)); val k = todo.width.toDouble() / v.width; var s = 0.0; var n = 0
            for (y in 4 until v.height - 4 step 3) for (x in 4 until v.width - 4 step 3) { s += todo.rgb(((x + 0.5) * k).toInt(), ((y + 0.5) * k).toInt()).zip(v.rgb(x, y)).sumOf { (a, b) -> abs(a - b) } / 3.0; n++ }
            println("ESQUINAS vista ${s / n} n=$n"); assertTrue(n > 1000 && s / n < 2.5, "${s / n}")
            for ((fx, fy) in listOf(0.33 to 0.33, 0.1 to 0.6, 0.5 to 0.5, 0.7 to 0.1)) { val tx = (todo.width * fx).toInt().coerceAtMost(todo.width - 200); val ty = (todo.height * fy).toInt().coerceAtMost(todo.height - 150); val w = PhotoGeometry.around(tx, ty, 200, 150, todo.width, todo.height, m.zones?.reach ?: 0); assertNull(PhotoProjects.renderClose(g, e, w, o)); val c = ImageIO.read(File(o)); val peor = (0 until 150).maxOf { y -> (0 until 200).maxOf { x -> todo.rgb(tx + x, ty + y).zip(c.rgb(tx - w.x + x, ty - w.y + y)).maxOf { (a, b) -> abs(a - b) } } }
            println("ESQUINAS trozo $peor"); assertTrue(peor <= 2, "$fx $fy $peor") }
        }
    }

    /** El trozo que usa el iPhone da la misma colocación, con todas sus esquinas delante de la cámara. */
    @Test fun elTrozoDelIphone() {
        val girada = listOf(0.5f, 0.05f, 0.93f, 0.45f, 0.55f, 0.75f, 0.33f, 0.6f)
        for (c in listOf(emptyList(), torcida, lejana, girada, listOf(0.02f, 0.02f, 0.95f, 0.4f, 0.95f, 0.6f, 0.02f, 0.98f))) for (e in listOf(PhotoEdit(corners = c, tiltV = 1f), PhotoEdit(corners = c, tiltV = -25f, tiltH = 25f), PhotoEdit(corners = c, turns = 1, flip = true, tiltH = -9f, zoom = 3f, cx = 0f), PhotoEdit(corners = c, tiltH = 0.001f, straighten = 20f))) for (w in listOf<PhotoWindow?>(null, PhotoWindow(30, 20, 90, 70))) {
            val m = PhotoGeometry.plan(800, 600, e).let { if (w == null) it else it.window(w.x, w.y, w.w, w.h) }; val t = m.patch(2.0); assertEquals(1.0, t.c * t.c + t.s * t.s, 1e-9)
            val puntos = listOf(t.u to t.v, t.u + t.w to t.v, t.u + t.w to t.v + t.h, t.u to t.v + t.h)
            for ((i, q) in puntos.withIndex()) { val x = t.c * q.first - t.s * q.second; val y = t.s * q.first + t.c * q.second; assertTrue(m.depth(x, y) > 0, "$e $i ${m.depth(x, y)}"); val (a, b) = m.map(x, y); assertEquals(a, t.to[i].first, 1e-6 * (1 + abs(a))); assertEquals(b, t.to[i].second, 1e-6 * (1 + abs(b))) }
            // Dentro cabe todo lo que se dibuja, con margen.
            for ((x, y) in listOf(0 to 0, m.width to 0, 0 to m.height, m.width to m.height)) { val (a, b) = m.lens.inverse().map(x.toDouble(), y.toDouble()); val u = t.c * a + t.s * b; val v = -t.s * a + t.c * b; assertTrue(u > t.u && u < t.u + t.w && v > t.v && v < t.v + t.h, "$e") }
        }
    }

    /** Lo mismo con cualquier hoja, también con el horizonte en diagonal, y con mucho margen. */
    @Test fun elTrozoConCualquierHoja() { val r = Random(7); var n = 0; var dentro = 0; var cerca = 0
        repeat(6000) { val c = List(8) { r.nextFloat() }; if (!PhotoSheet.fits(c)) return@repeat; n++; val m = PhotoGeometry.plan(800, 600, PhotoEdit(corners = c)); if (m.flat) return@repeat
            val us = (0..3).map { i -> c[i * 2] * 800.0 to c[i * 2 + 1] * 600.0 }; if (listOf(us.minOf { it.first }, us.maxOf { it.first }).any { x -> listOf(us.minOf { it.second }, us.maxOf { it.second }).any { y -> m.depth(x, y) <= 0 } }) dentro++
            for (margen in listOf(2.0, 80.0)) { val t = m.patch(margen); if (margen > 2 && t.h < m.patch(2.0).h + 155.9) cerca++; for ((u, v) in listOf(t.u to t.v, t.u + t.w to t.v, t.u + t.w to t.v + t.h, t.u to t.v + t.h)) assertTrue(m.depth(t.c * u - t.s * v, t.s * u + t.c * v) > 0, "$c $margen") } }
        println("ESQUINAS hojas $n, horizonte dentro del marco recto $dentro, margen recortado $cerca"); assertTrue(n > 100 && dentro > 3 && cerca > 3) }

    /** Las zonas siguen sobre lo mismo; las que quedan fuera de la hoja no estorban, y un dedo fuera del marco no se va al infinito. */
    @Test fun lasZonas() {
        for (c in listOf(torcida, lejana)) { val e = PhotoEdit(corners = c, turns = 1); val v = ZoneView(800, 600, e); val (x, y) = v.toView(0.5f, 0.6f); val (a, b) = v.toPhoto(x, y); assertEquals(0.5f, a, 1e-4f); assertEquals(0.6f, b, 1e-4f)
            for ((i, q) in listOf(1f to 0f, 1f to 1f, 0f to 1f, 0f to 0f).withIndex()) { val (s, t) = v.toView(c[i * 2], c[i * 2 + 1]); assertEquals(q.first, s, 0.002f); assertEquals(q.second, t, 0.002f) }
            for (z in listOf(PhotoZone(x = 0f, y = 0f), PhotoZone(ZoneKind.FADE, x = 1f, y = 0f, angle = 40f), PhotoZone(ZoneKind.FADE, y = 0.1f, w = 1.5f))) for (l in v.lines(z)) assertTrue(l.all { it.first.isFinite() && it.second.isFinite() })
            for (q in listOf(-30f, -1f, 2f, 40f)) { val (s, t) = v.toPhoto(q, 1 - q); assertTrue(abs(s) < 60 && abs(t) < 60, "$q $s $t") }; assertTrue(v.radius(0.05f).isFinite() && v.brush() > 0) }
        val v = ZoneView(800, 600, PhotoEdit(corners = lejana)); assertTrue(v.lines(PhotoZone(x = 0.5f, y = 0f)).isEmpty())
        // Cuanto más abajo va el dedo, más abajo se queda, aunque pase del horizonte.
        for (c in listOf(lejana, lejana.chunked(2).map { (a, b) -> listOf(a, 1 - b) }.let { it[3] + it[2] + it[1] + it[0] })) { val s = ZoneView(800, 600, PhotoEdit(corners = c)); val ys = listOf(-40f, -5f, -1f, 0f, 0.5f, 1f, 1.5f, 2f, 5f, 40f).map { s.toPhoto(0.5f, it).second }; assertEquals(ys.sorted(), ys, "$ys") }
        // La que queda detrás del horizonte no salta al otro lado; la que se ve sigue al dedo.
        for (z in listOf(PhotoZone(x = 0.5f, y = 0.1f), PhotoZone(ZoneKind.FADE, x = 0.5f, y = 0.1f))) { assertEquals(z, v.move(z, 0f, 0.02f)); assertEquals(z, v.pinch(v.move(z, 0.1f, -0.02f), 1.2f, 10f)) }; val z = v.move(PhotoZone(x = 0.5f, y = 0.5f), 0f, 0.05f); assertTrue(z.y > 0.5f && z.y < 0.7f)
    }

    /** Marcar, arrastrar, enderezar, cambiar y quitar. */
    @Test fun seMarcaConElDedo() { val (q, c) = toma(0.707, 30.0, 10.0, 0.0); p = q; guarda(PhotoEdit(zoom = 2f, exposure = 0.2f)); en { toca("editor-tilt"); assertTrue(!hay("editor-esquinas-dibujo")); toca("editor-esquinas"); espera("editor-esquinas-dibujo"); assertEquals(2f, h.current.zoom)
        val d = onNodeWithTag("editor-esquinas-dibujo"); val s = d.fetchSemanticsNode().size; val ini = PhotoSheet.start
        for (i in 0..3) { d.performTouchInput { val a = Offset(ini[i * 2] * s.width + 5, ini[i * 2 + 1] * s.height + 5); down(a); val by = Offset((c[i * 2] - ini[i * 2]) * s.width, (c[i * 2 + 1] - ini[i * 2 + 1]) * s.height); moveBy(by / 2f); moveBy(by / 2f); up() }; waitForIdle() }
        // Cruzarla con otra no se puede: se queda donde estaba.
        d.performTouchInput { down(Offset(c[0] * s.width, c[1] * s.height)); moveBy(Offset(s.width * 0.9f, s.height * 0.8f)); up() }; waitForIdle()
        toca("editor-esquinas-aplicar"); val e = h.current; for (i in 0..7) assertEquals(c[i], e.corners[i], 0.01f); assertEquals(PhotoEdit(corners = e.corners, exposure = 0.2f), e); assertTrue(!hay("editor-esquinas-dibujo")); val im = dibuja(e); assertEquals(0.707, im.width.toDouble() / im.height, 0.04)
        toca("editor-esquinas"); espera("editor-esquinas-dibujo"); toca("editor-esquina-2"); toca("editor-esquina-x-menos"); toca("editor-esquina-y-mas"); toca("editor-esquinas-aplicar"); assertEquals(e.corners[4] - 0.005f, h.current.corners[4], 1e-4f); assertEquals(e.corners[5] + 0.005f, h.current.corners[5], 1e-4f); assertEquals(e.corners.take(4), h.current.corners.take(4))
        toca("editor-esquinas-quitar"); assertEquals(PhotoEdit(exposure = 0.2f), h.current); onNodeWithTag("editor-deshacer").performClick(); waitForIdle(); assertEquals(8, h.current.corners.size)
        toca("editor-restablecer-forma"); assertEquals(PhotoEdit(exposure = 0.2f), h.current) } }

    /** Cancelar, cambiar de grupo o deshacer dejan la foto como estaba. */
    @Test fun sinAplicarNoCambiaNada() { guarda(PhotoEdit(tiltV = 5f)); en { toca("editor-tilt")
        fun marca() { toca("editor-esquinas"); espera("editor-esquinas-dibujo"); toca("editor-esquina-x-mas") }
        marca(); toca("editor-esquinas-cancelar"); assertTrue(!hay("editor-esquinas-dibujo")); assertEquals(PhotoEdit(tiltV = 5f), h.current)
        marca(); irAFoto("color"); waitForIdle(); irAFoto("perspectiva"); waitForIdle(); assertTrue(!hay("editor-esquinas-dibujo") && hay("editor-esquinas")); assertEquals(PhotoEdit(tiltV = 5f), h.current)
        marca(); toca("editor-crop"); assertTrue(!hay("editor-esquinas-dibujo")); toca("editor-tilt"); marca(); onNodeWithTag("editor-antes").performClick(); waitForIdle(); assertTrue(!hay("editor-esquinas-dibujo")); onNodeWithTag("editor-antes").performClick(); waitForIdle()
        marca(); onNodeWithTag("editor-deshacer").performClick(); waitForIdle(); assertTrue(!hay("editor-esquinas-aplicar") && hay("editor-esquinas")); assertEquals(PhotoEdit(), h.current) } }

    /** Con «Antes» puesto se puede empezar a marcar: vuelve la foto editada, con sus puntos. */
    @Test fun marcarConAntesPuesto() { guarda(PhotoEdit(exposure = 0.3f, turns = 1)); en { toca("editor-tilt"); onNodeWithTag("editor-antes").performClick(); waitForIdle(); Thread.sleep(700); waitForIdle(); toca("editor-esquinas"); espera("editor-esquinas-dibujo"); assertEquals(PhotoEdit(exposure = 0.3f, turns = 1), h.current); assertEquals(1, h.at) } }

    /** Los puntos no salen hasta que se ve la foto entera: encima de la recortada caerían en otro sitio. */
    @Test fun losPuntosEsperanALaFoto() { guarda(PhotoEdit(zoom = 2f)); val puerta = CountDownLatch(1); en { toca("editor-tilt"); PhotoEngine.wait = { puerta.await(20, java.util.concurrent.TimeUnit.SECONDS) }; try { toca("editor-esquinas"); assertTrue(hay("editor-esquinas-aplicar") && !hay("editor-esquinas-dibujo")); puerta.countDown(); espera("editor-esquinas-dibujo") } finally { puerta.countDown(); PhotoEngine.wait = {} } } }

    /** Un proyecto dañado, con esquinas de menos o imposibles, se abre y se vuelve a marcar desde el principio. */
    @Test fun unProyectoDanadoSeMarca() { for (mal in listOf("[0,0,1,0]", "[0.5]", "[0.8,0.1,0.2,0.1,0.8,0.9,0.2,0.9]")) {
        p = p.copy(history = EditHistory(listOf(PhotoEdit(corners = torcida)))); PhotoProjects.save(p).getOrThrow(); val f = File(PhotoProjects.dir(p.id)).listFiles()!!.single { it.name.endsWith(".json") }; val t = f.readText().replace(Regex("\"corners\":\\[[^\\]]+\\]"), "\"corners\":$mal"); assertTrue(mal in t); f.writeText(t); assertTrue(h.current.corners != torcida)
        en { toca("editor-tilt"); assertTrue(!hay("editor-esquinas-quitar")); toca("editor-esquinas"); espera("editor-esquinas-dibujo"); toca("editor-esquina-x-mas"); toca("editor-esquinas-aplicar"); assertEquals(PhotoSheet.start.drop(1), h.current.corners.drop(1)); assertEquals(0.125f, h.current.corners[0], 1e-4f) } } }

    /** Una foto pedida para una zona, que llega con el dedo en un punto, espera a que se suelte. */
    @Test fun elArrastreNoSeCorta() { guarda(PhotoEdit(zones = listOf(PhotoZone(warmth = 0.4f)))); com.allthis.ios.data.PhotoPicker.hold = true; com.allthis.ios.data.Device.photo = PhotoProjects.original(foto(80, 60) { _, _ -> 0x0000FF }); try { en(grupo = "zonas") { toca("editor-zona-foto"); espera("editor-fondo-llegando"); irAFoto("editar"); waitForIdle(); toca("editor-tilt"); toca("editor-esquinas"); espera("editor-esquinas-dibujo")
        val d = onNodeWithTag("editor-esquinas-dibujo"); val s = d.fetchSemanticsNode().size; d.performTouchInput { down(Offset(0.12f * s.width, 0.12f * s.height)); moveBy(Offset(0.05f * s.width, 0f)) }; runOnIdle { com.allthis.ios.data.PhotoPicker.deliver() }; Thread.sleep(500); waitForIdle(); assertNull(zonas.single().photo); d.performTouchInput { moveBy(Offset(0.05f * s.width, 0f)); up() }
        waitUntil(timeoutMillis = 15_000) { zonas.single().photo != null }; espera("editor-esquinas-dibujo"); toca("editor-esquinas-aplicar"); assertEquals(0.22f, h.current.corners[0], 0.005f); assertTrue(zonas.single().photo != null) } } finally { com.allthis.ios.data.PhotoPicker.cancel(); com.allthis.ios.data.PhotoPicker.hold = false; com.allthis.ios.data.Device.photo = null } }

    /** Con la foto girada y en espejo, cada esquina se llama como se ve. */
    @Test fun lasEsquinasSeLlamanComoSeVen() { guarda(PhotoEdit(turns = 1, flip = true)); en { toca("editor-tilt"); toca("editor-esquinas"); espera("editor-esquinas-dibujo")
        for (i in 0..3) { toca("editor-esquina-$i"); val t = listOf("x", "y").map { k -> lleva("editor-esquina-$k-valor").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString() }; assertEquals(listOf(if (i == 1 || i == 2) "88,0 %" else "12,0 %", if (i > 1) "88,0 %" else "12,0 %"), t) }
        toca("editor-esquina-0"); toca("editor-esquina-y-mas"); lleva("editor-esquina-y-valor").let { assertEquals("12,5 %", it.fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()) }; toca("editor-esquina-y-menos")
        toca("editor-esquina-1"); toca("editor-esquina-x-mas"); lleva("editor-esquina-x-valor").let { assertEquals("88,5 %", it.fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()) }; toca("editor-esquinas-aplicar"); val v = ZoneView(800, 600, PhotoEdit(turns = 1, flip = true)); assertEquals(1, (0..3).count { v.toView(h.current.corners[it * 2], h.current.corners[it * 2 + 1]).let { (x, y) -> abs(x - 0.885f) < 1e-3 && abs(y - 0.12f) < 1e-3 } }) } }

    /** Buscar la hoja: lo encontrado se puede retocar; si no hay, se dice; y mover un punto o cancelar mandan más. */
    @Test fun buscarLaHoja() { val c = listOf(0.2f, 0.1f, 0.8f, 0.15f, 0.9f, 0.9f, 0.1f, 0.85f); en { toca("editor-tilt"); toca("editor-esquinas"); assertTrue(!hay("editor-esquinas-buscar")); toca("editor-esquinas-cancelar") }
        PhotoFinder.corners = { c to null }; en { toca("editor-tilt"); toca("editor-esquinas"); toca("editor-esquinas-buscar"); fun nota() = if (hay("editor-esquinas-nota")) lleva("editor-esquinas-nota").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString() else ""
            waitUntil(timeoutMillis = 15_000) { "encontrada" in nota() }; assertEquals(PhotoEdit(), h.current)
            PhotoFinder.corners = { null to null }; toca("editor-esquinas-buscar"); waitUntil(timeoutMillis = 15_000) { "ninguna hoja" in nota() }; PhotoFinder.corners = { error("x") }; toca("editor-esquinas-buscar"); waitUntil(timeoutMillis = 15_000) { "analizar" in nota() }
            PhotoFinder.corners = { listOf(0.5f, 0.5f, 0.5f, 0.5f, 0.5f, 0.5f, 0.5f, 0.5f) to null }; toca("editor-esquinas-buscar"); waitUntil(timeoutMillis = 15_000) { "ninguna hoja" in nota() }
            val espera = CountDownLatch(1); PhotoFinder.corners = { espera.await(); PhotoSheet.start to null }; toca("editor-esquinas-buscar"); assertTrue("Buscando" in nota()); toca("editor-esquina-x-mas"); espera.countDown(); Thread.sleep(400); waitForIdle(); assertEquals("", nota())
            // Con el dedo puesto, lo que llegue tarde no mueve los puntos.
            val otra = CountDownLatch(1); PhotoFinder.corners = { otra.await(); PhotoSheet.start to null }; toca("editor-esquinas-buscar"); val d = onNodeWithTag("editor-esquinas-dibujo"); val s = d.fetchSemanticsNode().size; d.performTouchInput { down(Offset(c[0] * s.width, c[1] * s.height)) }; waitForIdle(); assertEquals(s, d.fetchSemanticsNode().size); otra.countDown(); Thread.sleep(400); waitForIdle(); d.performTouchInput { up() }; waitForIdle(); assertEquals("", nota())
            toca("editor-esquinas-aplicar"); assertEquals(c[0] + 0.005f, h.current.corners[0], 1e-4f); assertEquals(c.drop(1), h.current.corners.drop(1)) } }

    @Test fun cabeYSeCaptura() { val (q, c) = toma(0.707, 32.0, 14.0, 6.0); p = q; PhotoFinder.corners = { c to null }; val mal = mutableListOf<String>()
        fun SkikoComposeUiTest.saca(n: String) { waitForIdle(); Thread.sleep(300); waitForIdle(); File(out, "$n.png").writeBytes(Image.makeFromBitmap(captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        fun SkikoComposeUiTest.busca() { toca("editor-tilt"); toca("editor-esquinas"); espera("editor-esquinas-dibujo"); toca("editor-esquinas-buscar"); waitUntil(timeoutMillis = 15_000) { hay("editor-esquinas-nota") && "encontrada" in lleva("editor-esquinas-nota").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString() }; lleva("editor-esquinas-aplicar") }
        for ((w, a) in listOf(320 to 568, 430 to 932)) for (l in listOf(1f, 1.5f, 2f)) { p = p.copy(history = EditHistory()); PhotoProjects.save(p).getOrThrow(); en(w, a, l, px = 2f) { val n = "${w}_letra${(l * 100).toInt()}"; busca(); saca("esq_marcar_$n")
            for (t in listOf("editor-esquinas-aplicar", "editor-esquinas-cancelar", "editor-esquinas-buscar", "editor-esquina-0", "editor-esquina-x-mas", "editor-esquina-y-menos")) { val b = lleva(t).fetchSemanticsNode().boundsInRoot; if (b.height < 87.5f || b.right > w * 2 + 1) mal += "$n $t $b" }; saca("esq_mandos_$n")
            val d = onNodeWithTag("editor-esquinas-dibujo"); val s = d.fetchSemanticsNode().size; d.performTouchInput { down(Offset(c[6] * s.width, c[7] * s.height)); moveBy(Offset(3f, 0f)); moveBy(Offset(-3f, 0f)) }; saca("esq_lupa_$n"); assertEquals(s, d.fetchSemanticsNode().size, "la foto cambia bajo el dedo"); d.performTouchInput { moveBy(Offset(1f, 0f)); moveBy(Offset(-1f, 0f)); up() }; waitForIdle(); assertTrue(!hay("editor-esquinas-nota")); toca("editor-esquinas-aplicar"); for (k in 0..7) assertEquals(c[k], h.current.corners[k], 0.004f, "$n $k"); lleva("editor-esquinas-quitar"); saca("esq_hecho_$n"); val b = lleva("editor-esquinas-quitar").fetchSemanticsNode().boundsInRoot; if (b.right > w * 2 + 1 || b.height < 95) mal += "$n quitar $b" } }
        for (t in IosThemes.all) { p = p.copy(history = EditHistory()); PhotoProjects.save(p).getOrThrow(); en(tema = t.key) { busca(); saca("esq_tema_${t.key}") } }
        assertEquals(emptyList(), mal)
    }
}
