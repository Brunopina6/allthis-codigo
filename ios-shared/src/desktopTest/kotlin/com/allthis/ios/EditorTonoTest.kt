package com.allthis.ios

import com.allthis.ios.data.BandShift
import com.allthis.ios.data.CurveChannel
import com.allthis.ios.data.CurvePoint
import com.allthis.ios.data.CurveStart
import com.allthis.ios.data.HueBand
import com.allthis.ios.data.PhotoColor
import com.allthis.ios.data.PhotoEdit
import com.allthis.ios.data.PhotoEngine
import com.allthis.ios.data.PhotoGeometry
import com.allthis.ios.data.PhotoProjects
import com.allthis.ios.data.PhotoTone
import com.allthis.ios.data.ToneCurve
import com.allthis.ios.data.ToneMap
import com.allthis.ios.data.ToneTint
import org.junit.Before
import org.junit.Test
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Bloque 2 del editor de fotos: luces y sombras, curvas, colores por separado y tinte de sombras y luces. */
class EditorTonoTest {
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-tono").toFile().path); PhotoEngine.failWith = null }

    private fun con(t: PhotoTone, e: PhotoEdit = PhotoEdit()) = e.copy(tone = t)
    /** El color que sale de verdad: matriz y, después, tabla. */
    private fun sale(e: PhotoEdit, r: Float, g: Float, b: Float): FloatArray { val (x, y, z) = PhotoColor.apply(PhotoColor.first(e), r, g, b); val out = floatArrayOf(x, y, z); ToneMap.of(e)?.look(x, y, z, out); return out }
    private fun gris(t: PhotoTone, v: Float) = sale(con(t), v, v, v)[1]
    private fun croma(c: FloatArray) = c.max() - c.min()
    private fun azar(r: Random): PhotoTone {
        fun v() = r.nextFloat() * 2 - 1
        fun c() = if (r.nextBoolean()) emptyList() else listOf(CurvePoint(0f, r.nextFloat() * 0.2f), CurvePoint(0.2f + r.nextFloat() * 0.2f, r.nextFloat() * 0.6f), CurvePoint(0.6f + r.nextFloat() * 0.2f, 0.4f + r.nextFloat() * 0.6f), CurvePoint(1f, 0.8f + r.nextFloat() * 0.2f))
        return PhotoTone(v(), v(), v(), v(), v(), v(), c(), c(), c(), c(), HueBand.entries.filter { r.nextInt(3) == 0 }.associateWith { BandShift(v(), v(), v()) }, ToneTint(r.nextFloat() * 360, r.nextFloat()), ToneTint(r.nextFloat() * 360, r.nextFloat())).clamped()
    }

    @Test fun sinTocarNadaNoHayTabla() {
        assertNull(ToneMap.of(PhotoEdit(exposure = 1f))); assertNull(ToneMap.of(PhotoEdit(filter = "sepia"))); assertNull(ToneMap.of(PhotoEdit(exposure = 1f, filter = "sepia", amount = 0f))); assertNull(ToneMap.of(con(PhotoTone(tint = 0.5f))), "el tinte cabe en la matriz"); assertTrue(con(PhotoTone(curve = ToneCurve.line)).isOriginal); assertTrue(con(PhotoTone(bands = mapOf(HueBand.RED to BandShift()), inLights = ToneTint(90f, 0f))).isOriginal)
        assertTrue(PhotoColor.first(PhotoEdit()).contentEquals(PhotoColor.identity)); assertTrue(!con(PhotoTone(shadows = 0.1f)).isOriginal)
        val e = con(PhotoTone(shadows = 0.4f), PhotoEdit(turns = 1, exposure = 0.2f)); assertEquals(e.tone, e.withoutShape().tone); assertEquals(PhotoTone(), e.withoutColor().tone); assertEquals(1, e.withoutColor().turns)
        assertTrue(sale(con(PhotoTone(tint = 1f)), 0.5f, 0.5f, 0.5f).let { it[0] > it[1] && it[2] > it[1] }, "a la derecha, magenta")
    }

    /** Con filtro y mucha luz, empezar a tocar cualquier mando no da un salto. */
    @Test fun unMandoApenasTocadoNoCambiaDeGolpeLaFoto() {
        val casi = listOf(PhotoTone(curve = listOf(CurvePoint(0f, 0f), CurvePoint(0.5f, 0.5f), CurvePoint(1f, 1f))), PhotoTone(shadows = 0.004f), PhotoTone(vibrance = 0.004f), PhotoTone(inLights = ToneTint(30f, 0.004f)))
        for (f in com.allthis.ios.data.PhotoFilters.all) for (base in listOf(PhotoEdit(filter = f.id), PhotoEdit(exposure = 1f, filter = f.id), PhotoEdit(exposure = -1f, contrast = 1f, saturation = 1f, filter = f.id, amount = 0.6f))) for (c in listOf(floatArrayOf(1f, 0f, 0f), floatArrayOf(0.7f, 0.7f, 0.7f), floatArrayOf(0.1f, 0.5f, 0.9f))) {
            val a = sale(base, c[0], c[1], c[2])
            for (t in casi) sale(con(t, base), c[0], c[1], c[2]).forEachIndexed { i, v -> assertEquals(a[i], v, 0.012f, "${f.id} $t") }
            // Y tampoco al empezar a dar luz a una foto con filtro.
            if (base.exposure == 0f) sale(base.copy(exposure = 0.005f), c[0], c[1], c[2]).forEachIndexed { i, v -> assertEquals(a[i], v, 0.012f, "${f.id} luz") }
        }
    }

    /** Cada mando mueve lo suyo, en su sentido, y deja quieto el medio. */
    @Test fun lucesYSombras() {
        for ((t, x) in listOf(PhotoTone(shadows = 1f) to 0.25f, PhotoTone(highlights = 1f) to 0.75f, PhotoTone(blacks = 1f) to 0f, PhotoTone(whites = 1f) to 0.9f)) assertTrue(gris(t, x) > x + 0.07f, "$t en $x: ${gris(t, x)}")
        for ((t, x) in listOf(PhotoTone(shadows = -1f) to 0.25f, PhotoTone(highlights = -1f) to 0.75f, PhotoTone(blacks = -1f) to 0.1f, PhotoTone(whites = -1f) to 1f)) assertTrue(gris(t, x) < x - 0.07f, "$t en $x: ${gris(t, x)}")
        assertEquals(0.75f, gris(PhotoTone(shadows = 1f), 0.75f), 0.01f); assertEquals(0.25f, gris(PhotoTone(highlights = -1f), 0.25f), 0.01f); assertEquals(0.5f, gris(PhotoTone(1f, -1f, 1f, -1f), 0.5f), 0.01f)
        // Con cualquier mezcla, lo más claro sigue siendo lo más claro.
        for (a in listOf(-1f, 0f, 1f)) for (b in listOf(-1f, 0f, 1f)) for (c in listOf(-1f, 0f, 1f)) for (d in listOf(-1f, 0f, 1f)) { var last = -1f; for (i in 0..100) { val v = gris(PhotoTone(a, b, c, d), i / 100f); assertTrue(v >= last - 0.0005f, "$a $b $c $d en $i"); last = v } }
    }

    @Test fun lasCurvasPasanPorSusPuntosSinOndas() {
        val l = listOf(CurvePoint(0f, 0.1f), CurvePoint(0.3f, 0.2f), CurvePoint(0.35f, 0.8f), CurvePoint(1f, 0.9f)); val c = ToneCurve(l); l.forEach { assertEquals(it.y, c.at(it.x), 0.0001f) }
        var last = 0f; for (i in 0..1000) { val v = c.at(i / 1000f); assertTrue(v >= last - 0.00001f && v <= 0.9001f, "$i"); last = v }
        ToneCurve(listOf(CurvePoint(0f, 0f), CurvePoint(0.5f, 1f), CurvePoint(1f, 0f))).let { v -> assertTrue((0..100).all { v.at(it / 100f) in 0f..1f }); assertEquals(1f, v.at(0.5f)) }
        for (s in CurveStart.entries) { assertEquals(s.points, ToneCurve.sane(s.points), s.label); s.points.forEach { p -> assertEquals(p.y, gris(PhotoTone(curve = s.points), p.x), 0.012f, s.label) } }
        // Un canal no toca los otros dos.
        val e = con(PhotoTone().with(CurveChannel.RED, CurveStart.OPEN.points)); sale(e, 0.25f, 0.25f, 0.25f).let { assertEquals(0.35f, it[0], 0.01f); assertEquals(0.25f, it[1], 0.005f); assertEquals(0.25f, it[2], 0.005f) }
    }

    @Test fun ponerMoverYQuitarPuntos() {
        val (l, n) = ToneCurve.add(emptyList(), CurvePoint(0.5f, 0.7f))!!; assertEquals(1, n); assertEquals(3, l.size)
        assertNull(ToneCurve.add(l, CurvePoint(0.51f, 0.2f)), "demasiado cerca"); assertNull(ToneCurve.add(l, CurvePoint(0f, 0.2f)))
        assertEquals(CurvePoint(1 - ToneCurve.GAP, 1f), ToneCurve.move(l, 1, 4f, 3f)[1], "no pasa de su vecino"); assertEquals(CurvePoint(0f, 0.3f), ToneCurve.move(l, 0, 0.4f, 0.3f)[0], "un extremo solo sube o baja"); assertEquals(l, ToneCurve.move(l, 9, 0f, 0f))
        assertEquals(l, ToneCurve.remove(l, 0)); assertEquals(l, ToneCurve.remove(l, 2)); assertEquals(emptyList(), ToneCurve.sane(ToneCurve.remove(l, 1)))
        var m = l; for (i in 1..30) ToneCurve.add(m, CurvePoint(i / 31f, 0.5f))?.let { m = it.first }; assertEquals(ToneCurve.MAX, m.size); assertEquals(m, ToneCurve.sane(m)); assertEquals(m, ToneCurve.sane(ToneCurve.move(m, 4, 0f, 0f)).let { ToneCurve.sane(ToneCurve.move(it, 4, m[4].x, m[4].y)) }, "mover y volver no pierde puntos")
        assertEquals(listOf(CurvePoint(0f, 0f), CurvePoint(0.5f, 0.5f), CurvePoint(1f, 1f)), ToneCurve.sane(ToneCurve.add(emptyList(), CurvePoint(0.5f, 0.5f))!!.first), "un punto sobre la recta no se pierde")
        // Lo leído de un archivo dañado.
        assertEquals(emptyList(), ToneCurve.sane(listOf(CurvePoint(Float.NaN, 0f), CurvePoint(0.2f, 0.2f)))); assertEquals(listOf(CurvePoint(0f, 0f), CurvePoint(1f, 0.5f)), ToneCurve.sane(listOf(CurvePoint(2f, 0.5f), CurvePoint(-1f, -4f))))
        val mal = PhotoTone(highlights = Float.NaN, shadows = 9f, bands = mapOf(HueBand.PINK to BandShift(Float.NaN, -5f)), inShadows = ToneTint(-90f, 3f), inLights = ToneTint(Float.POSITIVE_INFINITY, 1f)).clamped(); assertEquals(PhotoTone(shadows = 1f, bands = mapOf(HueBand.PINK to BandShift(0f, -1f)), inShadows = ToneTint(270f, 1f), inLights = ToneTint(0f, 1f)), mal)
    }

    /** Un color se cambia sin tocar los lejanos ni los grises. */
    @Test fun cadaColorPorSeparado() {
        for (b in HueBand.entries) { val c = FloatArray(3) { 0.2f + 0.6f * ToneMap.of(b.hue, it) }
            fun va(s: BandShift) = sale(con(PhotoTone(bands = mapOf(b to s))), c[0], c[1], c[2])
            assertTrue(croma(va(BandShift(sat = -1f))) < 0.03f, "${b.label} a gris: ${va(BandShift(sat = -1f)).toList()}"); assertTrue(croma(va(BandShift(sat = 0.5f))) > croma(c) + 0.1f, b.label)
            val y = ToneMap.luma(c[0], c[1], c[2]);
            fun l(f: FloatArray) = ToneMap.luma(f[0], f[1], f[2])
            assertTrue(l(va(BandShift(light = 0.5f))) > y + 0.05f && l(va(BandShift(light = -0.5f))) < y - 0.05f, b.label); assertTrue(va(BandShift(hue = 1f)).indices.any { abs(va(BandShift(hue = 1f))[it] - c[it]) > 0.1f }, b.label)
            val lejos = FloatArray(3) { 0.2f + 0.6f * ToneMap.of(b.hue + 180, it) }; sale(con(PhotoTone(bands = mapOf(b to BandShift(1f, 1f, 1f)))), lejos[0], lejos[1], lejos[2]).forEachIndexed { i, v -> assertEquals(lejos[i], v, 0.02f, "${b.label}, el contrario") }
            for (g in listOf(0f, 0.3f, 0.6f, 1f)) sale(con(PhotoTone(bands = mapOf(b to BandShift(1f, 1f, 1f)))), g, g, g).forEach { assertEquals(g, it, 0.012f, "${b.label}, un gris") } }
        // El que está entre dos colores toma parte de ambos, sin saltos al dar la vuelta a la rueda.
        val t = con(PhotoTone(bands = HueBand.entries.associateWith { BandShift(sat = if (it.ordinal % 2 == 0) 1f else -1f) })); var last: FloatArray? = null
        for (h in 0..720) { val c = FloatArray(3) { 0.3f + 0.4f * ToneMap.of(h / 2f, it) }; val v = sale(t, c[0], c[1], c[2]); last?.let { l -> assertTrue(v.indices.all { abs(v[it] - l[it]) < 0.03f }, "salto en ${h / 2f}") }; last = v }
        // La viveza sube más lo apagado.
        fun sube(s: Float) = sale(con(PhotoTone(vibrance = 1f)), 0.5f + s, 0.5f, 0.5f).let { croma(it) / s }
        assertTrue(sube(0.1f) > 1.7f && sube(0.45f) < 1.6f, "${sube(0.1f)} ${sube(0.45f)}")
    }

    @Test fun tinteDeSombrasYLuces() {
        val e = con(PhotoTone(inShadows = ToneTint(225f, 1f), inLights = ToneTint(40f, 1f))); val s = sale(e, 0.2f, 0.2f, 0.2f); val l = sale(e, 0.8f, 0.8f, 0.8f)
        assertTrue(s[2] > s[0] + 0.1f, "${s.toList()}"); assertTrue(l[0] > l[2] + 0.1f, "${l.toList()}"); assertEquals(0.2f, ToneMap.luma(s[0], s[1], s[2]), 0.02f, "ni aclara ni oscurece")
    }

    /** La tabla no se aleja de la cuenta exacta. Se miden 200 ediciones al azar, muchas de ellas exageradas. */
    @Test fun laTablaEsFielALaCuentaExacta() {
        val r = Random(7); val a = FloatArray(3); val b = FloatArray(3); var peor = 0f; var suma = 0.0; var n = 0; var malos = 0; val t0 = System.nanoTime()
        repeat(200) { val m = ToneMap.of(con(azar(r), PhotoEdit(filter = if (it % 3 == 0) "sepia" else null, amount = 0.7f)))!!; repeat(2000) { _ -> val x = r.nextFloat(); val y = r.nextFloat(); val z = r.nextFloat(); m.apply(x, y, z, a); m.look(x, y, z, b); for (k in 0..2) { val d = abs(a[k] - b[k]); peor = maxOf(peor, d); suma += d; n++; if (d * 255 > 8) malos++ } } }
        println("TABLA lejos $malos de $n, media ${suma / n * 255} peor ${peor * 255} de 255; ${(System.nanoTime() - t0) / 200_000_000.0} ms por edición")
        assertTrue(suma / n * 255 < 0.15, "${suma / n * 255}"); assertTrue(malos < n / 2000, "$malos de $n"); assertTrue(peor * 255 < 40, "${peor * 255}")
        // Un solo mando al máximo, que es lo normal: no se aparta más de 3 niveles de 255.
        val solos = listOf(PhotoTone(1f), PhotoTone(-1f), PhotoTone(shadows = 1f), PhotoTone(shadows = -1f), PhotoTone(whites = 1f), PhotoTone(blacks = -1f), PhotoTone(vibrance = 1f), PhotoTone(inShadows = ToneTint(200f, 1f)), PhotoTone(inLights = ToneTint(30f, 1f))) + CurveStart.entries.drop(1).map { PhotoTone(curve = it.points) } + HueBand.entries.flatMap { h -> listOf(BandShift(1f), BandShift(sat = 1f), BandShift(sat = -1f), BandShift(light = 1f)).map { PhotoTone(bands = mapOf(h to it)) } }
        for (t in solos) { val m = ToneMap.of(con(t))!!; var d = 0f; repeat(3000) { val x = r.nextFloat(); val y = r.nextFloat(); val z = r.nextFloat(); m.apply(x, y, z, a); m.look(x, y, z, b); for (k in 0..2) d = maxOf(d, abs(a[k] - b[k])) }; assertTrue(d * 255 < 3, "$t: ${d * 255}") }
    }

    /** Vista previa y exportación pasan por el mismo motor: el archivo lleva el color de la cuenta. Y el proyecto se abre igual. */
    @Test fun elArchivoLlevaElColorYElProyectoSeGuarda() {
        val im = BufferedImage(600, 300, BufferedImage.TYPE_INT_RGB); val g = im.createGraphics(); val c = listOf(Color(60, 90, 160), Color(200, 170, 140), Color(128, 128, 128)); c.forEachIndexed { i, x -> g.color = x; g.fillRect(i * 200, 0, 200, 300) }; g.dispose()
        val f = File(com.allthis.ios.data.AppDisk.temp(), "tres.png"); ImageIO.write(im, "png", f); val p = PhotoProjects.create(f.path.replace('\\', '/'), "Tres", 1000).getOrThrow()
        val e = con(azar(Random(3)).copy(curve = CurveStart.STRONG.points), PhotoEdit(exposure = 0.2f, filter = "calido", amount = 0.5f)); val out = com.allthis.ios.data.AppDisk.caches() + "/t.jpg"
        assertNull(PhotoEngine.render(PhotoProjects.original(p), PhotoGeometry.plan(600, 300, e), 1f, out)); val r = ImageIO.read(File(out))
        c.forEachIndexed { i, x -> val v = sale(e, x.red / 255f, x.green / 255f, x.blue / 255f); val q = Color(r.getRGB(i * 200 + 100, 150)); listOf(q.red, q.green, q.blue).forEachIndexed { k, n -> assertEquals(v[k] * 255, n.toFloat(), 4f, "color $i, canal $k") } }
        val q = p.copy(history = p.history.push(e)); PhotoProjects.save(q).getOrThrow(); assertEquals(q, PhotoProjects.load(p.id).project)
        // Un proyecto de antes no lleva color avanzado y se abre igual.
        val doc = File(PhotoProjects.dir(p.id), PhotoProjects.FILE); val viejo = doc.readText().replace(Regex(",\"tone\":\\{.*?\"inLights\":\\{[^}]*\\}\\}"), ""); assertTrue("\"tone\":{" !in viejo && "highlights" !in viejo); doc.writeText(viejo); assertEquals(PhotoTone(), assertNotNull(PhotoProjects.load(p.id).project).history.current.tone)
    }
}
