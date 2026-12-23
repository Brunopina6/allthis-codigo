package com.allthis.ios

import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.DetailMap
import com.allthis.ios.data.PhotoDetail
import com.allthis.ios.data.PhotoEdit
import com.allthis.ios.data.PhotoEngine
import com.allthis.ios.data.PhotoProjects
import org.junit.Before
import org.junit.Test
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Bloque 2b del editor de fotos: nitidez, ruido y viñeta. */
class EditorDetalleTest {
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-detalle").toFile().path); PhotoEngine.failWith = null }

    private class Foto(val w: Int, val h: Int, val px: IntArray) { constructor(w: Int, h: Int, f: (Int, Int) -> Int) : this(w, h, IntArray(w * h) { f(it % w, it / w) }); fun g(x: Int, y: Int) = (px[y * w + x] shr 8) and 255 }
    private fun gris(v: Int) = v.coerceIn(0, 255).let { (it shl 16) or (it shl 8) or it }
    /** Lee y escribe sobre la misma memoria, como los dos motores. */
    private fun pasa(f: Foto, d: PhotoDetail, scale: Double = 1.0, map: DetailMap = DetailMap.of(PhotoEdit(detail = d), scale, f.w, f.h)!!): Foto {
        val o = f.px.copyOf(); val leidas = IntArray(f.h)
        map.run(f.w, f.h, { y, r -> leidas[y]++; o.copyInto(r, 0, y * f.w, (y + 1) * f.w) }) { y, r -> assertEquals(1, leidas[y], "fila $y"); r.copyInto(o, y * f.w) }
        assertTrue(leidas.all { it == 1 }); return Foto(f.w, f.h, IntArray(o.size) { o[it] and 0xFFFFFF })
    }
    private fun ruido(f: Foto, x: IntRange, y: IntRange): Double { val v = y.flatMap { j -> x.map { i -> f.g(i, j).toDouble() } }; val m = v.average(); return sqrt(v.sumOf { (it - m) * (it - m) } / v.size) }

    @Test fun sinTocarNadaNoSeHaceNada() {
        assertNull(DetailMap.of(PhotoEdit(), 1.0, 100, 100)); assertNull(DetailMap.of(PhotoEdit(detail = PhotoDetail(size = 0.9f, soft = 0f)), 1.0, 100, 100)); assertTrue(PhotoEdit(detail = PhotoDetail(size = 0.2f)).isOriginal)
        assertEquals(PhotoDetail(1f, 0f, -1f, 0.5f, 0f), PhotoDetail(4f, Float.NaN, -7f, Float.NaN, -2f).clamped())
        val e = PhotoEdit(turns = 1, zoom = 2f, exposure = 1f, detail = PhotoDetail(0.5f)); assertEquals(e.detail, e.withoutShape().detail); assertEquals(PhotoEdit(turns = 1, zoom = 2f), e.onlyShape())
    }

    /** Lo liso, también de color, sale idéntico; ni filas ni bordes raros. */
    @Test fun loLisoNoCambia() = listOf(0x000000, 0xFFFFFF, 0x808080, 0x1E7AC8, 0xFF0000).forEach { c -> for ((w, h) in listOf(40 to 30, 1 to 1, 3 to 50, 50 to 2)) assertTrue(pasa(Foto(w, h) { _, _ -> c }, PhotoDetail(1f, 1f)).px.all { it == c }, "${c.toString(16)} $w×$h") }

    @Test fun laNitidezAfilaLosBordesYNoElGrano() {
        val f = Foto(2400, 9) { x, _ -> gris(when { x < 1198 -> 80; x > 1201 -> 170; else -> 80 + (x - 1197) * 18 }) }; fun paso(p: Foto) = (1190..1208).maxOf { p.g(it + 1, 4) - p.g(it, 4) }
        val medio = pasa(f, PhotoDetail(0.5f)); val todo = pasa(f, PhotoDetail(1f)); assertTrue(paso(todo) > paso(medio) && paso(medio) > paso(f), "${paso(f)} ${paso(medio)} ${paso(todo)}")
        assertTrue((0 until 2400).all { todo.g(it, 4) in 80 - 41..170 + 41 }, "el halo tiene tope"); assertEquals(80, todo.g(100, 4))
        val fino = Foto(2400, 9) { x, y -> gris(128 + (x + y) % 2) }; assertTrue(pasa(fino, PhotoDetail(1f)).px.contentEquals(fino.px), "un nivel de diferencia no es un borde")
        // En un recorte pequeño también se nota.
        val poco = Foto(500, 9) { x, _ -> gris(if (x < 250) 80 else 170) }; val pn = pasa(poco, PhotoDetail(1f)); assertTrue(pn.g(249, 4) < 72 && pn.g(250, 4) > 178, "${pn.g(249, 4)} ${pn.g(250, 4)}")
        // Sin bordes de colores: lo que cambia es el brillo, igual en los tres canales.
        val c = Foto(2400, 9) { x, _ -> if (x < 1200) 0x604030 else 0x906050 }; val o = pasa(c, PhotoDetail(1f)); for (x in 1190..1210) { val a = c.px[4 * 2400 + x]; val b = o.px[4 * 2400 + x]; val d = listOf(16, 8, 0).map { ((b shr it) and 255) - ((a shr it) and 255) }; assertTrue(d.max() - d.min() <= 1, "$x $d") }
    }

    @Test fun elRuidoBajaYElBordeSeQueda() {
        val r = Random(5); val f = Foto(300, 200) { x, _ -> val b = if (x < 150) 70 else 180; fun n() = (b + (r.nextDouble() + r.nextDouble() + r.nextDouble() - 1.5) * 16).toInt().coerceIn(0, 255)
            (n() shl 16) or (n() shl 8) or n() }
        val o = pasa(f, PhotoDetail(noise = 1f)); val m = pasa(f, PhotoDetail(noise = 0.4f)); val a = ruido(f, 20..120, 20..180); assertTrue(ruido(o, 20..120, 20..180) < a * 0.4 && ruido(m, 20..120, 20..180) in a * 0.4..a * 0.9, "$a ${ruido(m, 20..120, 20..180)} ${ruido(o, 20..120, 20..180)}")
        fun media(p: Foto, x: Int) = (0 until 200).map { p.g(x, it) }.average()
        assertTrue(media(o, 151) - media(o, 148) > 0.8 * 110, "${media(o, 148)} ${media(o, 151)}"); assertEquals(media(f, 60), media(o, 60), 1.5)
        // El ruido está en los píxeles de la foto: en una reducción a la décima parte ya no hay nada que quitar.
        assertTrue(pasa(f, PhotoDetail(noise = 1f), 0.05).px.contentEquals(f.px))
    }

    @Test fun laVineta() {
        val f = Foto(200, 100) { _, _ -> gris(120) }; val o = pasa(f, PhotoDetail(vignette = -1f)); val c = pasa(f, PhotoDetail(vignette = 1f))
        assertEquals(120, o.g(100, 50)); assertTrue(o.g(0, 0) < 40 && c.g(0, 0) > 200, "${o.g(0, 0)} ${c.g(0, 0)}"); for (p in listOf(o, c)) { assertEquals(p.g(0, 0), p.g(199, 99), "igual en las cuatro esquinas"); assertEquals(p.g(0, 0), p.g(199, 0)) }
        var antes = 256; for (x in 100..199) { assertTrue(o.g(x, 50) <= antes); antes = o.g(x, 50) }
        assertTrue(pasa(f, PhotoDetail(vignette = -1f, size = 1f)).g(190, 50) > pasa(f, PhotoDetail(vignette = -1f, size = 0f)).g(190, 50), "con más centro libre, menos borde"); assertTrue(pasa(f, PhotoDetail(vignette = -1f, soft = 0f)).g(199, 50) < o.g(199, 50))
    }

    private fun foto(w: Int, h: Int): String {
        val im = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB); val g = im.createGraphics(); g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON); val r = Random(9)
        repeat(160) { g.color = java.awt.Color(r.nextInt(256), r.nextInt(256), r.nextInt(256)); g.fillOval(r.nextInt(w), r.nextInt(h), w / 8, h / 8) }; g.dispose()
        return File(AppDisk.temp(), "foto$w.png").also { ImageIO.write(im, "png", it) }.path.replace('\\', '/')
    }
    private fun reduce(im: BufferedImage, w: Int, h: Int) = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB).also { val g = it.createGraphics(); g.drawImage(im.getScaledInstance(w, h, java.awt.Image.SCALE_AREA_AVERAGING), 0, 0, null); g.dispose() }
    private fun lejos(a: BufferedImage, b: BufferedImage): Double { assertEquals(a.width to a.height, b.width to b.height); var s = 0L; for (y in 0 until a.height) for (x in 0 until a.width) { val p = a.getRGB(x, y); val q = b.getRGB(x, y); for (k in listOf(16, 8, 0)) s += abs(((p shr k) and 255) - ((q shr k) and 255)) }; return s / (3.0 * a.width * a.height) }

    /** La vista previa enseña lo que se va a exportar, y la vista al 100 % es un trozo exacto de la exportación. */
    @Test fun laVistaPreviaYElCienPorCienSonLaExportacion() {
        val p = PhotoProjects.create(foto(3000, 2000), "Ficticia", 1000).getOrThrow(); val dir = AppDisk.caches()
        val e = PhotoEdit(turns = 1, zoom = 1.3f, cx = 0.3f, exposure = 0.2f, detail = PhotoDetail(0.8f, 0.4f, -0.7f)); fun lee(n: String) = ImageIO.read(File("$dir/$n.jpg"))
        val t0 = System.nanoTime(); assertNull(PhotoEngine.render(PhotoProjects.original(p), com.allthis.ios.data.PhotoGeometry.plan(p.width, p.height, e), 1f, "$dir/todo.jpg")); val todo = lee("todo"); val ms = (System.nanoTime() - t0) / 1_000_000
        assertNull(PhotoProjects.renderSmall(p, e, 900, 1f, "$dir/poco.jpg")); val poco = lee("poco"); val d = lejos(reduce(todo, poco.width, poco.height), poco)
        assertNull(PhotoProjects.renderSmall(p, e.copy(detail = PhotoDetail()), 900, 1f, "$dir/sin.jpg")); val sin = lejos(reduce(todo, poco.width, poco.height), lee("sin")); println("DETALLE exportar ${todo.width}×${todo.height} en $ms ms; previa a $d, sin detalle a $sin")
        assertTrue(d < 2.5 && d < sin / 3, "$d $sin")
        val g = com.allthis.ios.data.PhotoGeometry; val x = g.corner(0.7f, todo.width, 300); val y = g.corner(0.2f, todo.height, 200); val v = g.around(x, y, 300, 200, todo.width, todo.height)
        assertNull(PhotoProjects.renderClose(p, e, v, "$dir/cerca.jpg")); val cerca = lee("cerca"); assertEquals(v.w to v.h, cerca.width to cerca.height)
        assertTrue(lejos(todo.getSubimage(x, y, 300, 200), cerca.getSubimage(x - v.x, y - v.y, 300, 200)) < 1.5)
        // También justo en el borde de lo que se ve, con un canto pegado por fuera.
        val canto = BufferedImage(1600, 1200, BufferedImage.TYPE_INT_RGB).also { for (j in 0 until 1200) for (i in 0 until 1600) it.setRGB(i, j, gris(if (i <= 800) 80 else 170)) }
        val cf = File(AppDisk.temp(), "canto.png"); ImageIO.write(canto, "png", cf); val c = PhotoProjects.create(cf.path.replace('\\', '/'), "Canto", 1000).getOrThrow(); val n = PhotoEdit(detail = PhotoDetail(1f))
        assertNull(PhotoEngine.render(PhotoProjects.original(c), g.plan(1600, 1200, n), 1f, "$dir/c1.jpg")); val w = g.around(501, 400, 300, 200, 1600, 1200); assertNull(PhotoProjects.renderClose(c, n, w, "$dir/c2.jpg"))
        val a1 = lee("c1").getRGB(800, 500) and 255; val a2 = lee("c2").getRGB(800 - w.x, 500 - w.y) and 255; assertTrue(a1 < 75 && abs(a1 - a2) <= 3, "$a1 $a2")
        // Ni una ventana mayor que la foto ni una esquina se salen.
        assertEquals(com.allthis.ios.data.PhotoWindow(0, 0, 50, 40), g.around(g.corner(0.5f, 50, 300), g.corner(0.1f, 40, 200), 300, 200, 50, 40)); assertEquals(700, g.corner(1f, 1000, 300)); assertEquals(0, g.corner(0f, 1000, 300)); assertEquals(0.85f, g.look(0.8f, 900f, 1000, 300), 0.001f); assertEquals(0.5f, g.look(0.2f, 50f, 100, 300))
        val q = p.copy(history = p.history.push(e)); PhotoProjects.save(q).getOrThrow(); assertEquals(q, PhotoProjects.load(p.id).project)
        val doc = File(PhotoProjects.dir(p.id), PhotoProjects.FILE); val viejo = doc.readText().replace(Regex(",\"detail\":\\{[^}]*\\}"), ""); assertTrue("detail" !in viejo); doc.writeText(viejo); assertEquals(PhotoDetail(), assertNotNull(PhotoProjects.load(p.id).project).history.current.detail)
    }

    /** Una foto grande se enseña desde su copia reducida: el ruido se mide igual que en la foto de verdad. */
    @Test fun elRuidoDeUnaFotoGrandeSeEnsenaComoSeExporta() {
        val r = Random(4); val w = 6000; val h = 1200; val im = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
        // Grano gordo, de 6 píxeles: sigue ahí en la copia reducida.
        val v = IntArray((w / 6) * (h / 6)) { gris(120 + r.nextInt(-9, 10)) }; for (y in 0 until h) for (x in 0 until w) im.setRGB(x, y, v[y / 6 * (w / 6) + x / 6])
        val f = File(AppDisk.temp(), "grano.png"); ImageIO.write(im, "png", f); val p = PhotoProjects.create(f.path.replace('\\', '/'), "Grano", 1000).getOrThrow(); val dir = AppDisk.caches(); val e = PhotoEdit(detail = PhotoDetail(noise = 1f))
        assertNull(PhotoEngine.render(PhotoProjects.original(p), com.allthis.ios.data.PhotoGeometry.plan(w, h, e), 1f, "$dir/g1.jpg")); assertNull(PhotoProjects.renderSmall(p, e, 1500, 1f, "$dir/g2.jpg"))
        fun queda(b: BufferedImage) = ruido(Foto(b.width, b.height) { x, y -> b.getRGB(x, y) and 0xFFFFFF }, 100..1400, 50..250)
        val a = queda(reduce(ImageIO.read(File("$dir/g1.jpg")), 1500, 300)); val b = queda(ImageIO.read(File("$dir/g2.jpg")))
        println("GRANO exportado $a previa $b"); assertTrue(abs(a - b) < 0.25 * a, "$a $b")
    }
}
