package com.allthis.ios

import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.EditHistory
import com.allthis.ios.data.FilterGroup
import com.allthis.ios.data.FxMap
import com.allthis.ios.data.PhotoEdit
import com.allthis.ios.data.PhotoEngine
import com.allthis.ios.data.PhotoFilters
import com.allthis.ios.data.PhotoFrame
import com.allthis.ios.data.PhotoFx
import com.allthis.ios.data.PhotoGeometry
import com.allthis.ios.data.PhotoOverlay
import com.allthis.ios.data.PhotoProjects
import com.allthis.ios.ui.marking
import kotlinx.serialization.json.Json
import org.junit.Before
import org.junit.Test
import java.awt.Color
import java.awt.Font
import java.awt.GradientPaint
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Catálogo creativo, entrega 3: filtros con curvas, luces, texturas, grano y marcos de las fotos. */
class EditorEfectosTest {
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-fx").toFile().path); PhotoEngine.failWith = null }

    /** Un paisaje inventado, con cielo, piel, verdes y sombras. */
    private fun paisaje(w: Int, h: Int) = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB).also { im -> val g = im.createGraphics(); g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.paint = GradientPaint(0f, 0f, Color(70, 130, 205), 0f, h * 0.6f, Color(235, 205, 170)); g.fillRect(0, 0, w, h); g.color = Color(255, 240, 200); g.fillOval((w * .68).toInt(), (h * .3).toInt(), h / 8, h / 8)
        g.color = Color(110, 125, 150); g.fillPolygon(intArrayOf(0, w / 4, w / 2, w * 3 / 4, w, w, 0), intArrayOf(h * 6 / 10, h * 4 / 10, h * 58 / 100, h * 42 / 100, h * 6 / 10, h, h), 7)
        g.paint = GradientPaint(0f, h * .6f, Color(95, 140, 60), 0f, h.toFloat(), Color(30, 60, 25)); g.fillRect(0, h * 6 / 10, w, h); g.color = Color(180, 45, 45); g.fillRect(w * 12 / 100, h * 55 / 100, w * 2 / 10, h * 2 / 10); g.color = Color(70, 40, 30); g.fillPolygon(intArrayOf(w / 10, w * 22 / 100, w * 34 / 100), intArrayOf(h * 55 / 100, h * 43 / 100, h * 55 / 100), 3)
        g.color = Color(224, 172, 138); g.fillOval(w * 58 / 100, h * 48 / 100, h * 16 / 100, h * 19 / 100); g.color = Color(40, 60, 110); g.fillRoundRect(w * 56 / 100, h * 66 / 100, h * 21 / 100, h * 34 / 100, h / 12, h / 12); g.dispose() }
    private fun archivo(im: BufferedImage, n: String = "foto") = File(AppDisk.temp(), "$n.png").also { it.parentFile.mkdirs(); ImageIO.write(im, "png", it) }.path.replace('\\', '/')
    private fun haz(src: String, w: Int, h: Int, e: PhotoEdit, lado: Int = 0): BufferedImage { val out = AppDisk.temp() + "/sale.png"; assertNull(PhotoEngine.render(src, PhotoGeometry.plan(w, h, e, lado), 1f, out)); return ImageIO.read(File(out)) }
    private fun fx(o: PhotoOverlay, a: Float = 0.8f, s: Int = 0) = PhotoEdit(fx = PhotoFx(overlay = o, amount = a, seed = s))
    private fun luz(im: BufferedImage, x: Int, y: Int) = Color(im.getRGB(x, y)).let { (it.red + it.green + it.blue) / 765.0 }
    private fun distintos(a: BufferedImage, b: BufferedImage, tope: Int = 6): Double { var n = 0; for (y in 0 until a.height) for (x in 0 until a.width) { val p = Color(a.getRGB(x, y)); val q = Color(b.getRGB(x, y)); if (maxOf(abs(p.red - q.red), abs(p.green - q.green), abs(p.blue - q.blue)) > tope) n++ }; return n.toDouble() / (a.width * a.height) }
    private fun media(a: BufferedImage, b: BufferedImage): Double { var s = 0L; for (y in 0 until a.height) for (x in 0 until a.width) { val p = Color(a.getRGB(x, y)); val q = Color(b.getRGB(x, y)); s += abs(p.red - q.red) + abs(p.green - q.green) + abs(p.blue - q.blue) }; return s / 3.0 / (a.width * a.height) }

    @Test fun sinEfectosNoSeHaceNada() {
        assertNull(FxMap.of(PhotoEdit(), 100, 100)); assertNull(FxMap.of(fx(PhotoOverlay.SNOW, 0f), 100, 100)); assertNotNull(FxMap.of(PhotoEdit(fx = PhotoFx(grain = 0.1f)), 100, 100)); assertNotNull(FxMap.of(PhotoEdit(fx = PhotoFx(overlay = PhotoOverlay.SNOW, amount = 0f, frame = PhotoFrame.PLAIN)), 100, 100))
        assertEquals(PhotoFx(), PhotoFx(grainSize = 0.9f, amount = 0.1f, seed = 4, frameSize = 1f, frameColor = 5).clamped(), "lo que no se ve no cuenta"); assertEquals(PhotoFx(1f, 0.3f, PhotoOverlay.CANVAS, 0.8f, 0), PhotoFx(9f, Float.NaN, PhotoOverlay.CANVAS, Float.NaN, 7).clamped())
        val e = PhotoEdit(turns = 1, fx = PhotoFx(grain = 0.5f)); assertEquals(e.fx, e.look().fx); assertEquals(e.fx, PhotoEdit(zoom = 2f).wearing(e).fx); assertEquals(PhotoFx(), e.onlyShape().fx); assertNull(e.paint(), "un vídeo no los lleva")
    }

    @Test fun seGuardaYSeDeshace() {
        val h = EditHistory().push(fx(PhotoOverlay.BOKEH, 0.5f, 3)).push(PhotoEdit(fx = PhotoFx(frame = PhotoFrame.FILM, frameColor = 0xFF123456))); assertEquals(h, Json.decodeFromString<EditHistory>(Json.encodeToString(h))); assertEquals(PhotoOverlay.BOKEH, h.undo().current.fx.overlay)
        assertEquals(PhotoFx(), Json.decodeFromString<PhotoEdit>("""{"exposure":0.5}""").fx, "un proyecto de antes")
    }

    /** Cada efecto se nota, sube con su intensidad, da siempre lo mismo y no se parece a otro. */
    @Test fun cadaEfectoHaceLoSuyo() {
        val w = 480; val h = 360; val im = paisaje(w, h); val src = archivo(im); val vistos = mutableMapOf<String, BufferedImage>()
        PhotoOverlay.entries.forEach { o -> val poco = haz(src, w, h, fx(o, 0.3f)); val todo = haz(src, w, h, fx(o, 1f)); val a = media(im, poco); val b = media(im, todo); println("$o: $a $b"); assertTrue(b > 1.2, "$o casi no se ve: $b"); assertTrue(b > a, "$o: $a $b")
            assertEquals(0.0, distintos(todo, haz(src, w, h, fx(o, 1f)), 0)); val otra = haz(src, w, h, fx(o, 1f, 1)); if (o.random) assertTrue(distintos(todo, otra) > 0.01, "$o: otra disposición") else assertEquals(0.0, distintos(todo, otra, 0))
            vistos.forEach { (n, v) -> assertTrue(media(v, todo) > 1.0, "$o se parece a $n") }; vistos[o.name] = todo }
        PhotoFrame.entries.forEach { f -> val x = haz(src, w, h, PhotoEdit(fx = PhotoFx().with(f))); assertTrue(distintos(im, x) > 0.01, "$f"); assertEquals(0.0, distintos(im.getSubimage(w / 3, h / 3, w / 3, h / 3), x.getSubimage(w / 3, h / 3, w / 3, h / 3), 0), "$f no toca el centro"); vistos.forEach { (n, v) -> assertTrue(distintos(v, x) > 0.004, "$f se parece a $n") }; vistos[f.name] = x }
    }

    /** La vista previa, reducida, enseña lo mismo que la foto entera, y la ventana al 100 % es un trozo exacto de ella. */
    @Test fun vistaPreviaVentanaYFotoEntera() {
        val w = 2400; val h = 1600; val im = paisaje(w, h); val src = archivo(im)
        fun reduce(b: BufferedImage) = BufferedImage(w / 2, h / 2, BufferedImage.TYPE_INT_RGB).also { r -> for (y in 0 until h / 2) for (x in 0 until w / 2) { var c = 0; for (s in listOf(16, 8, 0)) c = c or (((0..3).sumOf { (b.getRGB(2 * x + it % 2, 2 * y + it / 2) shr s) and 255 } + 2) / 4 shl s); r.setRGB(x, y, c) } }
        val casos = PhotoOverlay.entries.map { fx(it, 1f) } + PhotoFrame.entries.map { PhotoEdit(fx = PhotoFx().with(it)) } + PhotoEdit(fx = PhotoFx(grain = 0.6f, grainSize = 0.8f)); val mal = mutableListOf<String>()
        for (e in casos) { val n = e.fx.overlay?.name ?: e.fx.frame?.name ?: "grano"; val all = haz(src, w, h, e); val m = media(reduce(all), haz(src, w, h, e, w / 2)); if (m > 3.0) mal += "$n: $m"
            val v = PhotoGeometry.plan(w, h, e).window(700, 0, 500, 400); val out = AppDisk.temp() + "/v.png"; assertNull(PhotoEngine.render(src, v, 1f, out)); val d = distintos(all.getSubimage(700, 0, 500, 400), ImageIO.read(File(out)), 1)
            // Lo que corre la fila de lado no puede leer fuera de la ventana: el editor la pide con margen.
            if (d > (if (e.fx.overlay in setOf(PhotoOverlay.GLITCH, PhotoOverlay.SCAN)) 0.2 else 0.0)) mal += "$n, ventana: $d" }
        assertTrue(mal.isEmpty(), mal.joinToString("\n"))
    }

    /** Con el margen que pide el editor, la señal rota sale en la vista al 100 % igual que en la foto entera. */
    @Test fun laSenalRotaEnteraTambienDeCerca() {
        val w = 2400; val h = 1600; val src = archivo(paisaje(w, h)); val e = fx(PhotoOverlay.GLITCH, 1f); val all = haz(src, w, h, e); val m = e.fx.reach(w, h); assertTrue(m in 1..699)
        val out = AppDisk.temp() + "/v.png"; assertNull(PhotoEngine.render(src, PhotoGeometry.plan(w, h, e).window(700 - m, 300, 500 + 2 * m, 400), 1f, out))
        assertEquals(0.0, distintos(all.getSubimage(700, 300, 500, 400), ImageIO.read(File(out)).getSubimage(m, 0, 500, 400), 1)); PhotoOverlay.entries.filter { it != PhotoOverlay.GLITCH }.forEach { assertEquals(0, fx(it, 1f).fx.reach(w, h)) }
    }

    /** Una foto con lo nuevo se guarda como versión 2 y una de una versión que no existe aún no se toca. Sin nada nuevo, sigue siendo la 1. */
    @Test fun laVersionProtegeLoNuevo() {
        val p = PhotoProjects.create(archivo(paisaje(300, 200)), "Ficticia", 1000).getOrThrow(); val f = File(System.getProperty("allthis.ios.dir")).walk().single { it.name == PhotoProjects.FILE }; fun guarda(e: PhotoEdit) { PhotoProjects.save(p.copy(history = p.history.push(e))).getOrThrow() }
        fun version() = Regex("\"version\"\\s*:\\s*(\\d+)").find(f.readText())?.groupValues?.get(1)?.toInt() ?: 1
        guarda(PhotoEdit(filter = "sepia")); assertEquals(1, version()); guarda(PhotoEdit(filter = "cine")); assertEquals(2, version()); guarda(PhotoEdit(fx = PhotoFx(grain = 0.2f))); assertEquals(2, version()); assertEquals(0.2f, PhotoProjects.load(p.id).project!!.history.current.fx.grain)
        val futuro = f.readText().replaceFirst(Regex("\"version\"\\s*:\\s*2"), "\"version\":${PhotoProjects.VERSION + 1}"); f.writeText(futuro); val r = PhotoProjects.load(p.id); assertNull(r.project); assertTrue("más nueva" in r.problem.orEmpty(), "${r.problem}"); assertEquals(futuro, f.readText())
    }

    /** Al marcar las esquinas no se ve el marco ni la textura, que las taparían; al acabar vuelven. */
    @Test fun alMarcarEsquinasNoEstorbaElMarco() {
        val e = PhotoEdit(exposure = 0.3f, fx = PhotoFx(grain = 0.4f).with(PhotoFrame.TORN)); assertEquals(PhotoFx(), e.marking().fx); assertEquals(0.3f, e.marking().exposure); assertNotEquals(PhotoFx(), e.fx)
    }

    @Test fun elGranoNoCambiaElBrillo() {
        val w = 600; val h = 400; val gris = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB).also { val g = it.createGraphics(); g.color = Color(120, 120, 120); g.fillRect(0, 0, w, h); g.dispose() }; val s = archivo(gris)
        fun datos(e: PhotoEdit): Pair<Double, Double> { val o = haz(s, w, h, e); val l = (0 until h).flatMap { y -> (0 until w).map { x -> luz(o, x, y) } }; val m = l.average(); return m to kotlin.math.sqrt(l.sumOf { (it - m) * (it - m) } / l.size) }
        val (m1, d1) = datos(PhotoEdit(fx = PhotoFx(grain = 0.3f))); val (m2, d2) = datos(PhotoEdit(fx = PhotoFx(grain = 1f))); assertEquals(120 / 255.0, m1, 0.004); assertEquals(120 / 255.0, m2, 0.006); assertTrue(d2 > 2.5 * d1 && d1 > 0.01, "$d1 $d2")
    }

    @Test fun elMarcoLlevaSuColorYSuGrosor() {
        val w = 600; val h = 400; val s = archivo(paisaje(w, h)); fun m(f: PhotoFrame, g: Float = 0.5f) = haz(s, w, h, PhotoEdit(fx = PhotoFx(frame = f, frameSize = g, frameColor = 0xFF00FF00)))
        val verde = Color(0, 255, 0).rgb; for (f in PhotoFrame.entries) { val a = m(f, 0.3f); val b = m(f, 1f);
            fun n(i: BufferedImage) = (0 until h).sumOf { y -> (0 until w).count { x -> i.getRGB(x, y) == verde } }
            assertTrue(n(a) > 50 && n(b) > n(a), "$f: ${n(a)} ${n(b)}") }
        m(PhotoFrame.PLAIN).let { assertEquals(verde, it.getRGB(0, 200)); assertEquals(verde, it.getRGB(599, 399)) }; m(PhotoFrame.INSTANT).let { assertEquals(verde, it.getRGB(300, 330)); assertNotEquals(verde, it.getRGB(300, 60)) }
    }

    /** El dibujo de un marco no depende de que su color sea claro, y los nuevos son iguales en la ventana y en la foto entera también por las esquinas. */
    @Test fun losMarcosNuevosEnNegroYPorLasEsquinas() {
        val w = 1200; val h = 800; val s = archivo(paisaje(w, h)); val nuevos = PhotoFrame.entries.filter { it >= PhotoFrame.STAMP }; assertEquals(6, nuevos.size)
        fun m(f: PhotoFrame, c: Long) = PhotoEdit(fx = PhotoFx(frame = f, frameSize = 0.6f, frameColor = c))
        val liso = haz(s, w, h, m(PhotoFrame.PLAIN, 0xFF000000))
        for (f in listOf(PhotoFrame.STAMP, PhotoFrame.STITCH, PhotoFrame.WOOD, PhotoFrame.MAT)) { val x = haz(s, w, h, m(f, 0xFF000000)); var claros = 0; for (y in 0 until h) for (z in 0 until w) if (minOf(z, y, w - 1 - z, h - 1 - y) < (if (f == PhotoFrame.MAT) 87 else 40)) { val p = Color(x.getRGB(z, y)); if (p.red == p.green && p.green == p.blue && p.blue > 12 && (f == PhotoFrame.MAT || liso.getRGB(z, y) and 0xFFFFFF == 0)) claros++ }; assertTrue(claros > 400, "$f en negro: $claros") }
        for (f in nuevos) { val e = m(f, 0xFFB08040); val all = haz(s, w, h, e); for ((x, y) in listOf(0 to 0, w - 300 to 0, 0 to h - 200, w - 300 to h - 200)) { val out = AppDisk.temp() + "/v.png"; assertNull(PhotoEngine.render(s, PhotoGeometry.plan(w, h, e).window(x, y, 300, 200), 1f, out)); assertEquals(0.0, distintos(all.getSubimage(x, y, 300, 200), ImageIO.read(File(out)), 1), "$f en $x,$y") } }
        // El centro queda intacto también con el marco más gordo.
        val im = ImageIO.read(File(s)); for (f in nuevos) { val x = haz(s, w, h, PhotoEdit(fx = PhotoFx(frame = f, frameSize = 1f))); assertEquals(0.0, distintos(im.getSubimage(400, 300, 400, 200), x.getSubimage(400, 300, 400, 200), 0), "$f") }
    }

    @Test fun fotosMinimasYMarcosEnGrande() {
        for ((w, h) in listOf(1 to 1, 1 to 50, 50 to 1, 7 to 3, 16000 to 64)) for (f in PhotoFrame.entries) for (o in listOf(null, PhotoOverlay.WRINKLE, PhotoOverlay.WALL)) for (g in listOf(0f, 1f)) FxMap.of(PhotoEdit(fx = PhotoFx(frame = f, frameSize = g, overlay = o)), w, h)!!.run(w, minOf(h, 64), { _, r -> r.fill(0x6080A0) }) { _, r -> assertTrue(r.all { it ushr 24 == 255 }) }
        val ms48 = mutableMapOf<PhotoFrame, Long>(); for (f in PhotoFrame.entries) { val m = FxMap.of(PhotoEdit(fx = PhotoFx(frame = f)), 8000, 6000)!!; val t = System.nanoTime(); m.run(8000, 6000, { _, r -> r.fill(0x6080A0) }) { _, _ -> }; val ms = (System.nanoTime() - t) / 1_000_000; println("48 MP marco $f: $ms ms"); ms48[f] = ms }
        // Con las cuentas de la veta o de las cerdas en toda la foto, y no solo en el borde, costarían unas diez veces más que el liso.
        for (f in listOf(PhotoFrame.WOOD, PhotoFrame.BRUSH, PhotoFrame.TORN)) assertTrue(ms48.getValue(f) < ms48.getValue(PhotoFrame.PLAIN) * 5, "$f: $ms48")
        assertTrue(PhotoFx(frame = PhotoFrame.STAMP).fresh && PhotoFx(overlay = PhotoOverlay.WALL).fresh && !PhotoFx(frame = PhotoFrame.FILM, overlay = PhotoOverlay.DOTS).fresh)
    }

    @Test fun losFiltrosConCurvas() {
        assertTrue(PhotoFilters.all.size >= 27); FilterGroup.entries.forEach { g -> assertTrue(PhotoFilters.all.count { it.group == g } >= 3, g.label) }
        val w = 300; val h = 220; val im = paisaje(w, h); val s = archivo(im); val vistos = mutableMapOf<String, BufferedImage>()
        PhotoFilters.all.forEach { f -> val x = haz(s, w, h, PhotoEdit(filter = f.id)); vistos.forEach { (n, v) -> assertTrue(media(v, x) > 1.8, "${f.name} casi igual que $n: ${media(v, x)}") }; vistos[f.name] = x; assertTrue(media(im, x) > 2.0, f.name)
            assertEquals(0.0, distintos(im, haz(s, w, h, PhotoEdit(filter = f.id, amount = 0f)), 1), "${f.name} al 0 %"); val medio = haz(s, w, h, PhotoEdit(filter = f.id, amount = 0.5f)); val a = media(im, medio); val b = media(im, x); assertTrue(a in b * 0.35..b * 0.65, "${f.name}: $a de $b") }
        // Encima de otros ajustes sigue actuando.
        assertTrue(media(haz(s, w, h, PhotoEdit(exposure = 0.4f)), haz(s, w, h, PhotoEdit(exposure = 0.4f, filter = "cine"))) > 2)
    }

    /** Una foto de 12 megapíxeles: cada efecto acaba en un tiempo razonable y sin guardar otra copia entera. */
    @Test fun unaFotoGrandeNoSeEterniza() {
        val w = 4000; val h = 3000; for (o in PhotoOverlay.entries) { val m = assertNotNull(FxMap.of(PhotoEdit(fx = PhotoFx(overlay = o, grain = 0.4f, frame = PhotoFrame.TORN)), w, h)); val t = System.nanoTime(); m.run(w, h, { _, r -> r.fill(0x6080A0) }) { _, _ -> }; val ms = (System.nanoTime() - t) / 1_000_000; println("12 MP $o: $ms ms"); assertTrue(ms < 15_000, "$o: $ms ms") }
    }

    /** Hojas para mirar a ojo, solo cuando se piden capturas. */
    @Test fun hojas() {
        if (System.getenv("SIN_CAPTURAS") != null) return
        val w = 1200; val h = 900; val s = archivo(paisaje(w, h)); val dir = File(System.getProperty("allthis.capturas.dir") ?: "build/capturas-efectos").apply { mkdirs() }
        fun hoja(n: String, l: List<Pair<String, PhotoEdit>>) { val c = 5; val hh = BufferedImage(c * 330, (l.size + c - 1) / c * 275, BufferedImage.TYPE_INT_RGB); val g = hh.createGraphics(); g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON); g.font = Font("SansSerif", 0, 18)
            l.forEachIndexed { i, (t, e) -> val x = i % c * 330; val y = i / c * 275; g.drawImage(haz(s, w, h, e, 640).getScaledInstance(320, 240, java.awt.Image.SCALE_SMOOTH), x + 5, y + 5, null); g.color = Color.WHITE; g.drawString(t, x + 8, y + 264) }; g.dispose(); ImageIO.write(hh, "png", File(dir, "$n.png")) }
        hoja("filtros", listOf("Original" to PhotoEdit()) + PhotoFilters.all.map { it.name to PhotoEdit(filter = it.id) }); hoja("luces", PhotoOverlay.entries.map { it.label to fx(it) } + ("Grano" to PhotoEdit(fx = PhotoFx(grain = 0.6f))) + ("Todo junto" to PhotoEdit(filter = "pelicula", fx = PhotoFx(grain = 0.3f, overlay = PhotoOverlay.LEAK, frame = PhotoFrame.INSTANT)))); hoja("marcos", PhotoFrame.entries.map { it.label to PhotoEdit(fx = PhotoFx().with(it)) })
    }
}
