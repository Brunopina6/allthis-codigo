package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.*
import com.allthis.ios.ui.DesignDraw
import com.allthis.ios.ui.DesignImages
import com.allthis.ios.ui.InkRows
import com.allthis.ios.ui.ItemTool
import com.allthis.ios.ui.LayerInk
import com.allthis.ios.ui.tools
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Assume
import org.junit.Before
import org.junit.Test
import java.awt.Color
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Fotomontaje, bloque M3: perspectiva de cada foto puesta encima. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class PerspectivaDeCapaTest {
    private val out = File(System.getenv("ALLTHIS_CAPTURAS_ALLEDIT")?.let { "$it/perspectiva" } ?: "build/capturas-perspectiva").apply { mkdirs() }
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-perspectiva").toFile().path); PhotoEngine.failWith = null; AppDisk.fakeSpace = null; VideoEngine.fake = VideoFicticio() }
    @After fun luego() { VideoEngine.fake = null; Device.photo = null; PhotoExporter.states.value.keys.forEach(PhotoExporter::forget) }

    /** Una foto con cada cuarto de un color: así se sabe qué punto es cada uno. */
    private val cuartos = BufferedImage(100, 200, BufferedImage.TYPE_INT_RGB).also { val g = it.createGraphics(); g.color = Color(0xE00000); g.fillRect(0, 0, 50, 100); g.color = Color(0x00B000); g.fillRect(50, 0, 50, 100); g.color = Color(0x0000E0); g.fillRect(50, 100, 50, 100); g.color = Color(0xE0C000); g.fillRect(0, 100, 50, 100); g.dispose() }
    private val base = DesignItem(1, DesignKind.IMAGE, 400f, 400f, 200f, 400f, file = "a.png", fileW = 100, fileH = 200)
    private fun pinta(i: DesignItem): BufferedImage { var r: BufferedImage? = null; runSkikoComposeUiTest(Size(100f, 100f), Density(1f)) { setContent { }; waitForIdle(); val img = cuartos.toComposeImageBitmap()
        val b = DesignDraw.bitmap(DesignPage(800, 800).copy(background = null, items = listOf(i)), 800, 800, false, { img }) { error("sin textos") }; val m = b.toPixelMap(); r = BufferedImage(800, 800, BufferedImage.TYPE_INT_ARGB).also { o -> for (y in 0 until 800) for (x in 0 until 800) o.setRGB(x, y, m[x, y].toArgb()) } }; return r!! }
    private fun BufferedImage.a(x: Int, y: Int) = getRGB(x, y) ushr 24
    private fun lejos(a: Int, b: Int) = listOf(0, 8, 16, 24).maxOf { abs((a shr it and 255) - (b shr it and 255)) }
    /** Un punto de la foto, desde su centro, en la página. */
    private fun DesignItem.en(x: Double, y: Double): Pair<Double, Double> { val (a, b) = lens?.map(x, y) ?: (x to y); val m = if (mirror) -a else a; val r = rotation * PI / 180; return this.x + m * cos(r) - b * sin(r) to this.y + m * sin(r) + b * cos(r) }

    // ---- las cuentas

    /** Cada cuarto de la foto se pinta donde dicen las cuentas, girada o vuelta. */
    @Test fun sePintaDondeSeCalcula() { for (i in listOf(base.copy(tilt = ItemTilt(up = 40f)), base.copy(tilt = ItemTilt(up = -25f, side = 45f), rotation = 30f), base.copy(tilt = ItemTilt(side = 44f), mirror = true, rotation = -70f), base.copy(tilt = ItemTilt(pins = listOf(0.3f, 0.1f, 0.2f, -0.1f, 0f, 0.1f, -0.2f, -0.1f)), mirror = true))) { val m = pinta(i)
        for ((x, y, c) in listOf(Triple(-1, -1, 0xE00000), Triple(1, -1, 0x00B000), Triple(1, 1, 0x0000E0), Triple(-1, 1, 0xE0C000))) for (k in listOf(0.15, 0.5, 0.93)) { val (px, py) = i.en(x * 100 * k, y * 200 * k); assertTrue(lejos(m.getRGB(px.toInt(), py.toInt()), c or (255 shl 24)) <= 6, "$x $y $k ${i.tilt}") }
        // Justo por fuera de cada lado no hay nada.
        for ((x, y) in listOf(0 to -1, 1 to 0, 0 to 1, -1 to 0)) { val (px, py) = i.en(x * 108.0, y * 208.0); assertEquals(0, m.a(px.toInt(), py.toInt()), "$x $y ${i.tilt}") } } }

    /** Con grados, lo que se aleja se ve más pequeño, y la foto no se sale de su marco ni se descentra. */
    @Test fun losGrados() { for ((v, h) in listOf(45f to 0f, -45f to 0f, 0f to 45f, 0f to -45f, 30f to 30f, 45f to 45f)) { val c = ItemTilt(v, h).corners(200.0, 400.0); val xs = List(4) { c[it * 2] }; val ys = List(4) { c[it * 2 + 1] }; assertTrue((v != 0f && h != 0f || xs.max() <= 100.001 && ys.max() <= 200.001) && ItemTilt.sound(c, 200.0, 400.0)); assertEquals(0.0, xs.max() + xs.min(), 0.001); assertEquals(0.0, ys.max() + ys.min(), 0.001)
        if (h == 0f) assertTrue((xs[1] - xs[0] < xs[2] - xs[3]) == (v > 0)); if (v == 0f) assertTrue((ys[2] - ys[1] < ys[3] - ys[0]) == (h > 0)) }
        // Empezar a inclinar no da un salto.
        ItemTilt(0.1f, 0f).corners(200.0, 400.0).zip(listOf(-100.0, -200.0, 100.0, -200.0, 100.0, 200.0, -100.0, 200.0)).forEach { (a, b) -> assertEquals(b, a, 0.5) } }

    @Test fun lasEsquinas() { val i = base.pulled(1, 40f, 60f); assertEquals(listOf(-100.0, -200.0, 140.0, -140.0, 100.0, 200.0, -100.0, 200.0).map { Math.round(it) }, i.corners!!.map { Math.round(it) }); val (a, b) = i.pin(1); assertEquals(0.2f, a, 0.001f); assertEquals(0.15f, b, 0.001f); assertEquals(40f, i.bulge, 0.01f)
        assertNull(i.pinTo(1, 0f, 0f).tilt, "de vuelta a su sitio no queda nada")
        // Cruzada sobre la contraria no se puede: se queda cerca y se puede volver.
        val x = base.pulled(0, 900f, 900f); assertTrue(ItemTilt.sound(x.corners!!, 200.0, 400.0)); assertEquals(0f to 0f, x.pin(2)); assertEquals(0f, x.pinTo(0, 0f, 0f).tilt?.pins?.maxOf { abs(it) } ?: 0f, 0.001f)
        // Encima de unos grados, la que se mueve es solo ella.
        val g = base.copy(tilt = ItemTilt(up = 30f)); val h = g.pulled(2, -20f, 10f); g.corners!!.zip(h.corners!!).forEachIndexed { n, (p, q) -> assertEquals(p + if (n == 4) -20.0 else if (n == 5) 10.0 else 0.0, q, 0.05) } }

    /** Recortar una foto ya inclinada no mueve lo que se queda, y quitar el recorte la deja como estaba. */
    @Test fun recortarNoLaMueve() { for (i in listOf(base.copy(tilt = ItemTilt(up = 35f, side = 20f), rotation = 25f), base.copy(tilt = ItemTilt(pins = listOf(0.2f, 0.1f, 0f, 0.2f, 0.1f, 0f, -0.1f, 0.1f)), mirror = true, rotation = -40f))) { val r = i.cutTo("m.json", CutBox(0.1f, 0.5f, 0.6f, 0.95f)); assertTrue(r.w < i.w && r.h < i.h)
        val m = pinta(i.copy(cut = null)); val n = pinta(r.copy(cut = null)); var iguales = 0; for (y in 0 until 800 step 3) for (x in 0 until 800 step 3) if (n.a(x, y) == 255) { iguales++; if (listOf(-3 to 0, 3 to 0, 0 to -3, 0 to 3).all { (a, b) -> m.getRGB(x + a, y + b) == m.getRGB(x, y) }) assertTrue(lejos(m.getRGB(x, y), n.getRGB(x, y)) <= 6, "$x $y") }; assertTrue(iguales > 800)
        val v = r.cutTo(null, CutBox.ALL); for ((x, y) in listOf(-1 to -1, 1 to -1, 1 to 1, -1 to 1, 0 to 0)) { val (a, b) = i.en(x * 100.0, y * 200.0); val (c, d) = v.en(x * 100.0, y * 200.0); assertEquals(a, c, 1.0); assertEquals(b, d, 1.0) } } }

    /** Al revés: recortada, inclinada y sin recorte otra vez. La foto entera puede no poder llevar la misma vista, pero lo que se veía sigue ahí. */
    @Test fun quitarElRecorteDespuesDeInclinar() { val al = Random(9); var exactas = 0; repeat(400) { n -> val i = base.copy(w = 600f, h = 600f, fileW = 600, fileH = 600, rotation = al.nextFloat() * 360 - 180, mirror = n % 2 == 0); val l = al.nextFloat() * 0.6f; val t = al.nextFloat() * 0.6f; val r = i.cutTo("m.json", CutBox(l, t, l + 0.35f, t + 0.35f)).copy(tilt = ItemTilt(al.nextFloat() * 90 - 45, al.nextFloat() * 90 - 45, if (n % 3 == 0) List(8) { al.nextFloat() * 0.3f - 0.15f } else emptyList()).sane())
        val v = r.cutTo(null, CutBox.ALL); assertTrue(ItemTilt.sound(v.corners!!, v.w.toDouble(), v.h.toDouble())); assertEquals(600f, v.w, 0.5f)
        // El punto de la foto que estaba en el centro del recorte no se mueve.
        val (s, ox, oy) = r.crop(); val px = (r.w / 2 - ox) / s; val py = (r.h / 2 - oy) / s; val (a, b) = r.en(0.0, 0.0); val (c, d) = v.en(px - 300.0, py - 300.0); assertEquals(a, c, 3.0, "$n $r"); assertEquals(b, d, 3.0, "$n $r")
        val (e, f) = r.en(r.w * 0.4, r.h * 0.4); val (g, h) = v.en(px - 300.0 + r.w * 0.4 / s, py - 300.0 + r.h * 0.4 / s); if (abs(e - g) < 4 && abs(f - h) < 4) exactas++ }; assertTrue(exactas > 60, "$exactas") }

    /** Con unos grados que no dejan caber las esquinas, el mando dice lo que se ve y un paso es un paso. */
    @Test fun losMandosNoSaltan() { val i = base.copy(w = 600f, h = 800f, tilt = ItemTilt(up = 45f, pins = listOf(0.75f, 0.6f, 0f, 0f, 0f, 0f, 0f, 0f))); val (a, b) = i.pin(0); assertTrue(a < 0.74f, "no cabe: $a"); val j = i.pinTo(0, a - 0.02f, b); assertEquals(a - 0.02f, j.pin(0).first, 0.002f); assertEquals(b, j.pin(0).second, 0.002f)
        val k = i.pinTo(0, 0f, b); assertEquals(0f, k.pin(0).first, 0.002f); assertEquals(b, k.pin(0).second, 0.002f); assertEquals(0f to 0f, k.pin(2)); assertEquals(0.75f, i.copy(tilt = i.tilt!!.copy(up = 0f)).pin(0).first, 0.3f) }

    /** Una tira muy larga en diagonal ni se queda en nada ni pierde sus esquinas. */
    @Test fun muyAlargadas() { for ((w, h) in listOf(1000.0 to 333.0, 1000.0 to 100.0, 1000.0 to 8.0, 8.0 to 1000.0)) { val c = ItemTilt(45f, 45f).corners(w, h); assertTrue(ItemTilt.sound(c, w, h), "$w $h"); val area = abs((0..3).sumOf { val j = (it + 1) % 4; c[it * 2] * c[j * 2 + 1] - c[j * 2] * c[it * 2 + 1] }) / 2; assertTrue(area > w * h * 0.2, "$w $h ${area / w / h}") } }

    /** Agrandada por las esquinas, se abre con más puntos: si no, saldría borrosa. */
    @Test fun seAbreConDetalle() { val p = DesignPage(2000, 2000); var i = DesignItem(1, DesignKind.IMAGE, 1000f, 1000f, 300f, 225f, file = "a.png", fileW = 4000, fileH = 3000); fun lado(x: DesignItem) = DesignImages.sides(p.copy(items = listOf(x)), 1f).values.single()
        assertEquals(300, lado(i)); for ((n, d) in listOf(-250f to -180f, 250f to -180f, 250f to 180f, -250f to 180f).withIndex()) i = i.pulled(n, d.first, d.second); assertTrue(lado(i) >= 790, "${lado(i)}"); assertEquals(4000, DesignImages.sides(p.copy(items = listOf(i)), 9f).values.single()) }

    /** Posición, guías y alineación cuentan con lo que se ve, también vuelta y girada. */
    @Test fun seColocaPorLoQueSeVe() { val p = DesignPage(800, 800); for (i in listOf(base.pulled(0, -80f, 0f), base.copy(mirror = true, rotation = 30f).pulled(2, 50f, 70f), base)) { val b = i.sight; val m = pinta(i); val xs = (0 until 800).filter { x -> (0 until 800).any { m.a(x, it) > 128 } }; assertEquals(i.x + b.left, xs.first().toFloat(), 1.5f); assertEquals(i.x + b.right, xs.last() + 1f, 1.5f)
        val z = Designs.placed(p, i, across = -1, down = 1); assertEquals(0f, z.x + z.sight.left, 0.01f); assertEquals(800f, z.y + z.sight.bottom, 0.01f); val s = Designs.snap(p.copy(items = listOf(i)), 1, -b.left + 3, i.y, 5f); assertEquals(-b.left, s.x, 0.01f); assertEquals(i.x + b.left, p.copy(items = listOf(i)).box(setOf(1))!!.left, 0.01f) }
        assertEquals(400f, Designs.placed(p, base, 0, 0).x) }

    /** En vídeo, al entrar desde un lado no asoma ninguna esquina en el primer fotograma. */
    @Test fun entraDesdeFuera() { val i = base.pulled(1, 150f, 0f); val p = DesignPage(800, 800).copy(items = listOf(i)); assertEquals(i.x + 250f, p.seenOf(1).right, 0.01f); assertEquals(500f, p.boxOf(1).right, 0.01f) }

    /** Con los pies muy por debajo del marco, la sombra de apoyo sigue. */
    @Test fun laSombraDeApoyoBaja() { val i = base.copy(w = 200f, h = 200f, y = 250f).pulled(2, 0f, 160f).pulled(3, 0f, 160f).copy(floor = ItemFloor(contact = 1f)); val m = pinta(i); assertTrue((512..524).any { m.a(400, it) > 60 }) }

    /** Se toca donde se ve. */
    @Test fun seTocaDondeSeVe() { val i = base.copy(tilt = ItemTilt(side = 45f), rotation = 15f, mirror = true); val m = pinta(i); for (y in 0 until 800 step 7) for (x in 0 until 800 step 7) if (m.a(x, y) == 255) assertTrue(i.hits(x + 0.5f, y + 0.5f), "$x $y") else if (m.a(x, y) == 0) assertTrue(!i.hits(x + 0.5f, y + 0.5f), "$x $y"); assertTrue(!i.hits(9000f, -9000f)) }

    /** Nada se dibuja fuera de lo que se reserva para ella en un vídeo, con contorno, sombra y suelo. */
    @Test fun cabeEnSuAlcance() { val al = Random(5); repeat(16) { n -> var i = base.copy(w = 80f, h = 120f, rotation = al.nextFloat() * 360 - 180, mirror = n % 2 == 0, tilt = ItemTilt(al.nextFloat() * 120 - 60, al.nextFloat() * 120 - 60).sane(), edge = if (n % 3 == 0) 0.1f else 0f, shadow = if (n % 4 == 0) DesignShadow(blur = 0.05f) else null, floor = if (n % 4 == 1) ItemFloor(1f, 1f, 0.5f, 0.02f, 1f, 1f) else null)
        repeat(3) { i = i.pulled(al.nextInt(4), al.nextFloat() * 80 - 40, al.nextFloat() * 80 - 40) }; i = Designs.sane(i); val m = pinta(i); val s = i.spread; val c = i.span; val r = -i.rotation * PI / 180
        for (y in 0 until 800) for (x in 0 until 800) if (m.a(x, y) > 2) { val dx = x + 0.5f - i.x; val dy = y + 0.5f - i.y; assertTrue(dx in s.left - 1..s.right + 1 && dy in s.top - 1..s.bottom + 1, "$n: $dx $dy $s"); val lx = dx * cos(r) - dy * sin(r); val ly = dx * sin(r) + dy * cos(r); assertTrue(lx in c.left - 1.0..c.right + 1.0 && ly in c.top - 1.0..c.bottom + 1.0, "$n: $lx $ly ${m.a(x, y)} ${c.left} ${c.top} ${c.right} ${c.bottom} $i ${i.corners}") } } }

    /** Un contorno redondo lo es desde el primero que se dibuja: Compose dejaba ese en punta. */
    @Test fun contornoRedondo() { for (t in listOf(null, ItemTilt(side = 1f))) { val i = base.copy(shape = if (t == null) DesignShape.ROUND else DesignShape.RECT, edge = 0.1f, tilt = t); val m = pinta(i); val e = i.edge * i.unit; if (t != null) { val (x, y) = i.en(-100.0, -200.0); assertEquals(0, m.a((x - e * 0.85).toInt(), (y - e * 0.85).toInt())); assertTrue(m.a((x - e * 0.6).toInt(), (y - e * 0.6).toInt()) > 200) } }
        val m = pinta(DesignItem(1, DesignKind.SHAPE, 400f, 400f, 300f, 300f, shape = DesignShape.TRIANGLE, edge = 0.1f, edgeColor = 0xFF20C020)); assertEquals(0, m.a(400, 250 - 40)); assertTrue(m.a(400, 250 - 26) > 200) }

    /** El suelo pasa por donde se ve acabar la foto, no por el borde de su marco. */
    @Test fun pisaDondeSeVe() { val i = base.pulled(2, 0f, -80f).pulled(3, 0f, -80f).copy(floor = ItemFloor(mirror = 1f, depth = 1f)); assertEquals(520f, i.y + i.standing(i.floor!!).base, 0.5f); val m = pinta(i); assertTrue(m.a(400, 525) > 220); assertTrue(lejos(m.getRGB(350, 524) or (255 shl 24), 0xFFE0C000.toInt()) < 20) }

    /** La exportación dibuja a tiras: por dentro, igual; en el mismo borde, el suavizado puede variar una pizca. */
    @Test fun aTirasSaleIgual() { for ((que, f) in listOf<Pair<String, DesignItem.() -> DesignItem>>("sola" to { this }, "contorno" to { copy(edge = 0.03f) }, "sombra" to { copy(shadow = DesignShadow()) }, "de frente" to { copy(tilt = null, shadow = DesignShadow()) })) tiras(que, f) }
    private fun tiras(que: String, f: DesignItem.() -> DesignItem) { val p = DesignPage(800, 800).copy(background = null, items = listOf(base.copy(tilt = ItemTilt(30f, 40f), rotation = 12f).f())); val img = cuartos.toComposeImageBitmap()
        fun filas(most: Int): List<IntArray> { val r = InkRows(p, InkArea(800, 800), emptyMap(), { img }, most); return List(800) { y -> IntArray(800).also { r.row(y, it) } } }
        val a = filas(4_000_000); val b = filas(800 * 90); val mal = (0 until 640_000).filter { val c = a[it / 800][it % 800]; val d = b[it / 800][it % 800]; val x = it % 800; val y = it / 800; val canto = x in 1..798 && y in 1..798 && listOf(a[y][x - 1], a[y][x + 1], a[y - 1][x], a[y + 1][x]).any { n -> lejos(n, c) > 12 }; (c ushr 24) + (d ushr 24) > 8 && lejos(c, d) > if (canto) 64 else 6 }; assertTrue(mal.isEmpty(), "$que: ${mal.size}, ${mal.take(6).map { "${it % 800},${it / 800} ${Integer.toHexString(a[it / 800][it % 800])} ${Integer.toHexString(b[it / 800][it % 800])}" }}") }

    @Test fun limitesYGuardado() { assertNull(ItemTilt().sane()); assertNull(ItemTilt(Float.NaN, Float.POSITIVE_INFINITY, List(8) { Float.NaN }).sane()); assertNull(ItemTilt(pins = listOf(1f)).sane()); assertEquals(ItemTilt(45f, -45f, List(8) { 1f }), ItemTilt(99f, -99f, List(8) { 5f }).sane())
        // Unas esquinas dañadas o cruzadas se dibujan igual, donde se pueda.
        val al = Random(3); repeat(500) { val w = 8f + al.nextFloat() * 900; val h = 8f + al.nextFloat() * 900; val t = ItemTilt(al.nextFloat() * 200 - 100, al.nextFloat() * 200 - 100, List(8) { al.nextFloat() * 4 - 2 }).sane()!!; assertTrue(ItemTilt.sound(t.corners(w.toDouble(), h.toDouble()), w.toDouble(), h.toDouble()), "$t $w $h") }
        val t = ItemTilt(20f, -10f); val i = base.copy(tilt = t); assertEquals(t, Designs.sane(i).tilt); assertNull(Designs.sane(i.copy(file = null)).tilt); assertNull(Designs.sane(i.copy(kind = DesignKind.SHAPE)).tilt); assertTrue(i.fresh && !i.copy(tilt = null).fresh); assertTrue(ItemTool.TILT in i.tools() && ItemTool.TILT in i.tools(mixes = false) && ItemTool.TILT !in i.copy(file = null).tools()); assertEquals(t, i.with(DesignImage("b.png", 5, 5)).tilt)
        val p = montaje(); poner(p) { it.copy(tilt = t) }; assertEquals(t, capa(p).tilt); assertEquals(5, PhotoProjects.load(p.id).project!!.needs) }

    // ---- la pantalla

    private fun archivo(im: BufferedImage) = File(AppDisk.temp(), "f-${System.nanoTime()}.png").also { it.parentFile.mkdirs(); ImageIO.write(im, "png", it) }.path.replace('\\', '/')
    /** Una habitación inventada, con una pared que se aleja hacia la derecha. */
    private fun cuarto() = BufferedImage(1200, 900, BufferedImage.TYPE_INT_RGB).also { val g = it.createGraphics(); g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON); g.color = Color(0xE9E2D6); g.fillRect(0, 0, 1200, 900); g.color = Color(0xC9BFAE); g.fillPolygon(intArrayOf(0, 850, 850, 0), intArrayOf(0, 200, 640, 900), 4)
        g.color = Color(0x9C7B58); g.fillPolygon(intArrayOf(0, 850, 1200, 1200, 0), intArrayOf(900, 640, 640, 900, 900), 5); g.color = Color(0xF7F4EE); g.fillPolygon(intArrayOf(0, 850, 1200, 1200, 0), intArrayOf(0, 200, 200, 0, 0), 5); g.dispose() }
    /** Un cartel inventado. */
    private fun cartel() = BufferedImage(600, 800, BufferedImage.TYPE_INT_RGB).also { val g = it.createGraphics(); g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON); g.color = Color(0x17375E); g.fillRect(0, 0, 600, 800); g.color = Color(0xF2B134); g.fillOval(150, 120, 300, 300); g.color = Color(0xED553B); g.fillPolygon(intArrayOf(0, 200, 380, 600, 600, 0), intArrayOf(620, 420, 560, 380, 800, 800), 6)
        g.color = Color.WHITE; g.stroke = java.awt.BasicStroke(14f); g.drawRect(25, 25, 550, 750); g.font = java.awt.Font("SansSerif", java.awt.Font.BOLD, 88); g.drawString("VERANO", 105, 725); g.dispose() }
    private fun montaje(): PhotoProject { val p = PhotoProjects.create(archivo(cuarto()), "Cuarto", 1000).getOrThrow(); val b = PhotoProjects.bringBack(p.id, archivo(cartel())).getOrThrow(); val hoja = PhotoLayers.page(1200, 900); val i = Designs.image(hoja, b.file, b.w, b.h).copy(id = 1)
        return p.copy(history = p.history.push(PhotoEdit(layers = hoja.copy(items = listOf(i))))).also { PhotoProjects.save(it).getOrThrow() } }
    private fun poner(p: PhotoProject, f: (DesignItem) -> DesignItem) { val q = PhotoProjects.load(p.id).project!!; PhotoProjects.save(q.copy(history = q.history.push(q.history.current.let { e -> e.copy(layers = e.layers!!.edit(1, f)) }))).getOrThrow() }
    private fun hoja(p: PhotoProject) = PhotoProjects.load(p.id).project!!.history.current.layers!!
    private fun capa(p: PhotoProject) = PhotoProjects.load(p.id).also { assertNull(it.problem) }.project!!.history.current.layers!!.items.single()

    private fun en(s: Screen, w: Int = 390, alto: Int = 844, letra: Float = 1f, tema: String = "emerald", px: Float = 1f, block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) {
        val store = Store().apply { update { it.copy(themeKey = tema, animationsOn = false) } }; setContent { EnHiloInterfaz { AllThisIosApp(store, s) } }; waitForIdle(); block() }
    private fun SkikoComposeUiTest.hay(t: String) = onAllNodesWithTag(t).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.espera(t: String) = waitUntil(timeoutMillis = 15_000) { hay(t) }
    private fun SkikoComposeUiTest.toca(t: String) { val n = onNodeWithTag(t); runCatching { n.performScrollTo() }; n.performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.pon(t: String, v: Float) { val n = onNodeWithTag(t); runCatching { n.performScrollTo() }; n.performSemanticsAction(SemanticsActions.SetProgress) { it(v) }; waitForIdle() }

    /** Grados, una esquina con los mandos, quitarla y deshacer paso a paso. */
    @Test fun losMandos() { val p = montaje(); en(Screen.PhotoProject(p.id)) { espera("editor-vista"); irACapas(); toca("editor-capa-1"); toca("diseno-h-tilt"); onNodeWithTag("diseno-inclinar-quitar").assertIsNotEnabled(); pon("diseno-inclinar-h", 35f); assertEquals(ItemTilt(side = 35f), capa(p).tilt); onNodeWithTag("diseno-inclinar-h-valor").assertTextEquals("35° derecha más lejos")
        toca("diseno-inclinar-v-menos"); assertEquals(-1f, capa(p).tilt!!.up); toca("diseno-esquina-2"); pon("diseno-esquina-y", 0.2f); assertEquals(0.2f, capa(p).pin(2).second, 0.002f); assertEquals(0f to 0f, capa(p).pin(0)); toca("diseno-inclinar-quitar"); assertNull(capa(p).tilt)
        toca("editor-deshacer"); assertEquals(0.2f, capa(p).pin(2).second, 0.002f); repeat(2) { toca("editor-deshacer") }; assertEquals(ItemTilt(side = 35f), capa(p).tilt); toca("editor-deshacer"); assertNull(capa(p).tilt); toca("editor-rehacer"); assertNotNull(capa(p).tilt); toca("editor-listo"); toca("diseno-h-content"); assertTrue(hay("diseno-cambiar-luz")) }; assertTrue(PhotoProjects.intact(p)) }

    /** Vuelta como en un espejo, «a la derecha» sigue siendo la derecha de lo que se ve. */
    @Test fun enEspejo() { val p = montaje(); poner(p) { it.copy(mirror = true) }; en(Screen.PhotoProject(p.id)) { espera("editor-vista"); irACapas(); toca("editor-capa-1"); toca("diseno-h-tilt"); pon("diseno-inclinar-h", 40f); val i = capa(p); val c = i.corners!!; assertEquals(-40f, i.tilt!!.side); assertTrue(c[7] - c[1] < c[5] - c[3], "se aleja la izquierda de la foto, que se ve a la derecha")
        pon("diseno-inclinar-h", 0f); toca("diseno-esquina-0"); pon("diseno-esquina-x", 0.25f); assertEquals(-0.25f, capa(p).pin(1).first, 0.002f) } }

    /** Con el dedo: se coge la esquina, solo ella se mueve y es un paso. Fuera de «Perspectiva», ese mismo punto no la cambia. */
    @Test fun conElDedo() { val p = montaje(); en(Screen.PhotoProject(p.id)) { espera("editor-vista"); irACapas(); toca("editor-capa-1"); toca("diseno-h-tilt"); val s = onNodeWithTag("editor-capas-lienzo").fetchSemanticsNode().size; val i = capa(p); val h = hoja(p); val k = minOf((s.width - 16f) / h.width, (s.height - 16f) / h.height)
        fun punto(x: Float, y: Float) = Offset(s.width / 2f + (x - h.width / 2f) * k, s.height / 2f + (y - h.height / 2f) * k)
        val a = punto(i.x + i.w / 2, i.y - i.h / 2); onNodeWithTag("editor-capas-lienzo").performTouchInput { down(a); repeat(5) { moveBy(Offset(-6f, 4f)) }; up() }; waitForIdle(); val j = capa(p); assertEquals(-30 / k / i.w, j.pin(1).first, 0.03f); assertEquals(20 / k / i.h, j.pin(1).second, 0.03f); for (n in listOf(0, 2, 3)) assertEquals(0f to 0f, j.pin(n)); assertEquals(listOf(i.x, i.y, i.w, i.h, i.rotation), listOf(j.x, j.y, j.w, j.h, j.rotation))
        // Por dentro, se mueve entera.
        val c = punto(i.x, i.y); onNodeWithTag("editor-capas-lienzo").performTouchInput { down(c); repeat(5) { moveBy(Offset(8f, 0f)) }; up() }; waitForIdle(); assertEquals(j.tilt, capa(p).tilt); assertTrue(capa(p).x > i.x + 20); toca("editor-deshacer"); toca("editor-deshacer"); assertNull(capa(p).tilt) } }

    /** Lo exportado sale inclinado, y la foto de debajo no cambia. */
    @Test fun saleAlExportar() { val p = montaje(); fun sale(): BufferedImage { val q = PhotoProjects.load(p.id).project!!; var r: BufferedImage? = null; runSkikoComposeUiTest(Size(100f, 100f), Density(1f)) { var ink: LayerInk? = null; setContent { ink = LayerInk(LocalFontFamilyResolver.current) }; waitForIdle()
        val o = runBlocking { PhotoExport.render(q, ExportSize.FULL, ExportQuality.HIGH, ink = ink) }; assertNull(o.error); r = ImageIO.read(File(o.path!!)) }; return r!! }
        val uno = sale(); poner(p) { it.copy(tilt = ItemTilt(side = 45f)) }; val dos = sale(); val i = capa(p); val c = i.corners!!; val k = uno.width / hoja(p).width.toFloat(); val x = ((i.x + i.w / 2 - 4) * k).toInt(); val y = ((i.y - i.h / 2 + 8) * k).toInt(); assertTrue(c[2] < i.w / 2 - 10 || c[3] > -i.h / 2 + 12); assertTrue(lejos(uno.getRGB(x, y), dos.getRGB(x, y)) > 40, "la esquina deja ver la pared"); assertTrue(lejos(uno.getRGB(20, uno.height / 2), dos.getRGB(20, uno.height / 2)) < 8) }

    @Test fun enUnDiseno() { val d = DesignProjects.create("Montaje", 1080, 1080, 1000).getOrThrow(); val img = DesignProjects.addImage(d.id, archivo(cartel())).getOrThrow(); DesignProjects.save(d.copy(history = d.history.push(d.page.copy(items = listOf(Designs.image(d.page, img.file, img.width, img.height).copy(id = 1)))))).getOrThrow(); fun t() = DesignProjects.load(d.id).project!!.page.items.single().tilt
        en(Screen.Design(d.id)) { espera("diseno-lienzo"); val s = onNodeWithTag("diseno-lienzo").fetchSemanticsNode().size; onNodeWithTag("diseno-lienzo").performTouchInput { click(Offset(s.width / 2f, s.height / 2f)) }; waitForIdle(); espera("diseno-elegido"); toca("diseno-h-tilt"); pon("diseno-inclinar-v", 30f); assertEquals(ItemTilt(up = 30f), t()); toca("diseno-deshacer"); assertNull(t()) } }

    @Test fun capturas() { Assume.assumeTrue(System.getenv("SIN_CAPTURAS") == null)
        fun SkikoComposeUiTest.foto(n: String) { Thread.sleep(700); waitForIdle(); File(out, "$n.png").writeBytes(Image.makeFromBitmap(onAllNodes(isRoot())[0].captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        for ((w, alto, letra, tema) in listOf(listOf(320, 568, 1f, "emerald"), listOf(430, 932, 1f, "obsidian"), listOf(320, 568, 2f, "sage"), listOf(430, 932, 2f, "emerald"))) { val n = "${w}_${((letra as Float) * 100).toInt()}"; val p = montaje()
            en(Screen.PhotoProject(p.id), w as Int, alto as Int, letra, tema as String, 2f) { espera("editor-vista"); irACapas(); toca("editor-capa-1"); toca("diseno-h-tilt"); foto("${n}_1_antes"); pon("diseno-inclinar-h", 40f); onNodeWithTag("diseno-inclinar-que").performScrollTo(); foto("${n}_2_inclinada"); toca("diseno-esquina-1"); pon("diseno-esquina-y", 0.05f); foto("${n}_3_esquina") } }
        // En la pared, con su sombra.
        val i = base.copy(shadow = DesignShadow(), edge = 0.02f, tilt = ItemTilt(side = 40f)); ImageIO.write(pinta(i), "png", File(out, "suelta.png")) }
}
