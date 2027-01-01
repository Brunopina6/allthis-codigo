package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.EditHistory
import com.allthis.ios.data.GroundPlace
import com.allthis.ios.data.BrushMask
import com.allthis.ios.data.CloneMap
import com.allthis.ios.data.CloneMask
import com.allthis.ios.data.PhotoClone
import com.allthis.ios.data.PixelRows
import com.allthis.ios.data.PhotoRaw
import com.allthis.ios.data.RawInfo
import com.allthis.ios.data.RawLook
import com.allthis.ios.data.PhotoEdit
import com.allthis.ios.data.PhotoEngine
import com.allthis.ios.data.PhotoGeometry
import com.allthis.ios.data.PhotoProject
import com.allthis.ios.data.PhotoProjects
import com.allthis.ios.data.PhotoWindow
import com.allthis.ios.data.PhotoZone
import com.allthis.ios.data.Store
import com.allthis.ios.data.ZoneKind
import com.allthis.ios.data.ZonePhoto
import com.allthis.ios.data.ZoneStroke
import com.allthis.ios.data.ZoneView
import com.allthis.ios.data.cloning
import com.allthis.ios.data.copies
import com.allthis.ios.data.origin
import com.allthis.ios.data.restoring
import com.allthis.ios.data.settled
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.Assume
import org.junit.Before
import org.junit.Test
import java.awt.Color
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Fotomontaje, bloque M4: el pincel de clonar. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class ClonarTest {
    private val out = File((System.getenv("ALLTHIS_CAPTURAS_ALLEDIT") ?: "build/capturas-editor") + "/clonar").apply { mkdirs() }
    private lateinit var p: PhotoProject

    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-clonar").toFile().path); PhotoEngine.failWith = null; p = PhotoProjects.create(archivo(campo(800, 600)), "Ficticia", 1000).getOrThrow() }

    private fun archivo(im: BufferedImage) = File(AppDisk.temp(), "f-${System.nanoTime()}.png").also { it.parentFile.mkdirs(); ImageIO.write(im, "png", it) }.path.replace('\\', '/')
    /** Cada sitio tiene su color: el rojo dice la columna y el verde la fila. */
    private fun campo(w: Int, h: Int) = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB).also { for (y in 0 until h) for (x in 0 until w) it.setRGB(x, y, ((40 + 180 * x / w) shl 16) or ((40 + 180 * y / h) shl 8) or 90) }
    /** Cuadros de colores sin orden: un origen corrido unos pocos píxeles ya no casa. */
    private fun mosaico(w: Int, h: Int, lado: Int) = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB).also { val r = java.util.Random(5); val c = List((w / lado + 1) * (h / lado + 1)) { r.nextInt(0x1000000) }; for (y in 0 until h) for (x in 0 until w) it.setRGB(x, y, c[y / lado * (w / lado + 1) + x / lado]) }
    /** Qué parte de los puntos no es igual. */
    private fun distintos(a: BufferedImage, b: BufferedImage, cuanto: Int, x0: Int = 0, y0: Int = 0, paso: Int = 5): Double { var n = 0; var mal = 0; for (y in 2 until a.height - 2 step paso) for (x in 2 until a.width - 2 step paso) { n++; if (lejos(a.getRGB(x, y), b.getRGB(x0 + x, y0 + y)) > cuanto) mal++ }; return mal / n.toDouble() }
    private val formas = listOf(PhotoEdit(), PhotoEdit(turns = 1), PhotoEdit(flip = true, straighten = 12f, zoom = 1.4f, aspect = "1:1"), PhotoEdit(tiltV = 18f, tiltH = -10f), PhotoEdit(corners = listOf(0.1f, 0.05f, 0.95f, 0.12f, 0.9f, 0.95f, 0.05f, 0.85f)))

    /** Saltarse lo vacío no cambia ni un punto: contra la cuenta directa, mirando todos. */
    @Test fun saltarLoVacioNoCambiaNada() { val al = java.util.Random(11); fun f(a: Float, b: Float) = a + al.nextFloat() * (b - a)
        var casos = 0
        for ((n, forma) in (formas + formas + PhotoEdit(tiltV = 40f, tiltH = 40f) + PhotoEdit(tiltV = -45f, zoom = 2f)).withIndex()) for ((w, h) in listOf(700 to 500, 90 to 640, 3000 to 260)) {
            val e = forma.copy(clones = List(1 + n % 3) { PhotoClone(f(-0.5f, 0.5f), f(-0.5f, 0.5f), List(3) { punto(f(-0.02f, 1.02f), f(-0.02f, 1.02f), f(0.002f, 0.04f), al.nextInt(2).toFloat()) } + punto(f(0f, 1f), f(0f, 1f), 0.03f).copy(erase = true)) }).clamped(); val plan = PhotoGeometry.plan(w, h, e)
            val m = CloneMap.of(e, w, h) ?: continue; val tintas = e.clones.filter { it.acts }.mapIndexed { i, _ -> object : PixelRows { override fun row(y: Int, out: IntArray) { for (x in 0 until plan.width) out[x] = (x * 7 + y * 3 + i * 90 and 255) shl 8 or (i * 70) } } }
            val sale = IntArray(plan.width * plan.height) { 0xFFF0F0F0.toInt() }; m.pass(plan, tintas).run(plan.width, plan.height, { y, r -> sale.copyInto(r, 0, y * plan.width, (y + 1) * plan.width) }, { y, r -> r.copyInto(sale, y * plan.width, 0, plan.width) })
            val inv = plan.lens.inverse(); val largo = maxOf(w, h).toDouble(); val fila = IntArray(plan.width); var vistos = 0
            val mascaras = e.clones.filter { it.acts }.map { CloneMask.of(it, w, h) to ((it.dx * w).roundToInt() to (it.dy * h).roundToInt()) }
            for (y in 0 until plan.height) { val espera = IntArray(plan.width) { 0xFFF0F0F0.toInt() }
                mascaras.forEachIndexed { i, (k, d) -> tintas[i].row(y, fila); for (x in 0 until plan.width) { val (sx, sy) = inv.map(x + 0.5, y + 0.5); if (sx + d.first < 0 || sy + d.second < 0 || sx + d.first > w || sy + d.second > h) continue; val q = k.at(sx / largo, sy / largo); if (q <= 0f) continue; vistos++
                    fun mix(s: Int): Int { val v = (espera[x] shr s) and 255; return (v + (((fila[x] shr s) and 255) - v) * q + 0.5f).toInt() shl s }
                    espera[x] = (0xFF shl 24) or mix(16) or mix(8) or mix(0) } }
                for (x in 0 until plan.width) if (espera[x] != sale[y * plan.width + x]) kotlin.test.fail("forma $n, $w × $h, en $x, $y") }
            if (vistos > 100) casos++ }
        assertTrue(casos > 20, "se ve algo en $casos de 36") }

    private fun raya(x0: Float, y0: Float, x1: Float, y1: Float, size: Float = 0.05f, soft: Float = 0f, erase: Boolean = false) = ZoneStroke(ZoneStroke.at(x0, y0) + ZoneStroke.at(x1, y1), size, soft, erase)
    private fun punto(x: Float, y: Float, size: Float = 0.05f, soft: Float = 0f) = ZoneStroke(ZoneStroke.at(x, y), size, soft)
    private fun dibuja(e: PhotoEdit, q: PhotoProject = p): BufferedImage { val o = AppDisk.temp() + "/e-${System.nanoTime()}.png"; assertNull(PhotoEngine.render(PhotoProjects.original(q), PhotoGeometry.plan(q.width, q.height, e), 1f, o)); return ImageIO.read(File(o)) }
    private fun lejos(a: Int, b: Int) = maxOf(abs((a shr 16 and 255) - (b shr 16 and 255)), abs((a shr 8 and 255) - (b shr 8 and 255)), abs((a and 255) - (b and 255)))
    private val h get() = PhotoProjects.load(p.id).also { assertNull(it.problem) }.project!!.history
    private val e get() = h.current
    private fun guarda(x: PhotoEdit) { p = p.copy(history = p.history.push(x)); PhotoProjects.save(p).getOrThrow() }

    /** Dentro, exactamente lo que hay a esa distancia; fuera, nada cambia. */
    @Test fun copiaPuntoPorPunto() { val antes = dibuja(PhotoEdit()); val con = dibuja(PhotoEdit(clones = listOf(PhotoClone(0.25f, -0.1f, listOf(raya(0.3f, 0.5f, 0.5f, 0.5f))))))
        for (y in 0 until 600 step 7) for (x in 0 until 800 step 7) { val d = kotlin.math.hypot(x + 0.5 - (x + 0.5).coerceIn(240.0, 400.0), y + 0.5 - 300); if (d < 38) assertEquals(antes.getRGB(x + 200, y - 60), con.getRGB(x, y), "$x $y") else if (d > 42) assertEquals(antes.getRGB(x, y), con.getRGB(x, y), "$x $y") } }

    @Test fun elBordeSuaveMezcla() { val antes = dibuja(PhotoEdit()); val con = dibuja(PhotoEdit(clones = listOf(PhotoClone(0.5f, 0f, listOf(punto(0.25f, 0.5f, 0.1f, 1f)))))); fun r(im: BufferedImage, x: Int) = im.getRGB(x, 300) shr 16 and 255
        val l = (200..279).map { r(con, it) - r(antes, it) }; assertEquals(90, l[0], "en el centro, entero"); assertTrue(l[40] in 25..65, "$l"); assertTrue(l.last() < 6); assertTrue(l.zipWithNext().all { (a, b) -> b <= a + 1 }) }

    /** Donde el origen cae fuera de la foto no se pinta nada. */
    @Test fun fueraDeLaFotoNoHayQueCopiar() { val antes = dibuja(PhotoEdit()); val con = dibuja(PhotoEdit(clones = listOf(PhotoClone(0.3f, 0f, listOf(raya(0.5f, 0.5f, 0.9f, 0.5f)))))); assertEquals(antes.getRGB(740, 300), con.getRGB(500, 300)); for (x in 565..750 step 5) assertEquals(antes.getRGB(x, 300), con.getRGB(x, 300)) }

    /** Girada, en espejo, recortada o con perspectiva es lo mismo que clonar antes y colocarla después. */
    @Test fun vaConLaFoto() { val m = PhotoProjects.create(archivo(mosaico(800, 600, 16)), "Mosaico", 1000).getOrThrow(); val c = listOf(PhotoClone(0.3f, 0.2f, listOf(raya(0.3f, 0.35f, 0.5f, 0.4f, 0.06f, 0.4f))), PhotoClone(-0.2f, 0.15f, listOf(punto(0.6f, 0.5f, 0.08f, 0.3f)))); val hecha = PhotoProjects.create(archivo(dibuja(PhotoEdit(clones = c), m)), "Hecha", 1000).getOrThrow()
        for (f in formas + PhotoEdit(exposure = 0.4f, saturation = -0.5f, filter = "sepia")) { val a = dibuja(f.copy(clones = c), m); val b = dibuja(f, hecha); assertEquals(b.width to b.height, a.width to a.height)
            // Justo en el borde del pincel, mezclar antes o después de colocar puede variar.
            assertTrue(distintos(a, b, 6) < if (f.filter == null) 0.005 else 0.02, "${distintos(a, b, 6)}: $f"); assertTrue(distintos(a, dibuja(f, m), 6) > 0.02, "se nota: $f") } }

    /** Lo que se ve, lo que se exporta y la vista al 100 % salen igual, esté como esté colocada. */
    @Test fun laVistaEsLoQueSeExporta() { val q = PhotoProjects.create(archivo(mosaico(3200, 2400, 64)), "Grande", 1000).getOrThrow(); val c = listOf(PhotoClone(0.25f, 0.125f, listOf(raya(0.35f, 0.4f, 0.55f, 0.5f, 0.08f, 0.3f)))); val hecha = PhotoProjects.create(archivo(dibuja(PhotoEdit(clones = c), q)), "Hecha", 1000).getOrThrow(); val o = AppDisk.temp() + "/chica.png"
        fun chica(e: PhotoEdit, p: PhotoProject): BufferedImage { assertNull(PhotoProjects.renderSmall(p, e, 640, 1f, o)); return ImageIO.read(File(o)) }
        for (f in formas) { val x = f.copy(clones = c); val a = chica(x, q); val d = distintos(a, chica(f, hecha), 30, paso = 3); assertTrue(d < 0.01, "vista $d: $f"); assertTrue(distintos(a, chica(f, q), 30, paso = 3) > 0.02, "se nota: $f")
            val big = dibuja(x, q); val wx = big.width / 2 - 200; val wy = big.height / 2 - 150; assertNull(PhotoProjects.renderClose(q, x, PhotoWindow(wx, wy, 400, 300), o)); val t = ImageIO.read(File(o)); assertTrue(distintos(t, big, 4, wx, wy) < 0.005, "al 100 %: $f") } }

    /** Un RAW revelado a su gusto se clona ya revelado. */
    @Test fun enUnRaw() { PhotoRaw.fake = RawInfo(5200f, 8f, 0.6f, 0.3f, 0.5f); try { val png = archivo(mosaico(800, 600, 16)); val dng = png.removeSuffix("png") + "dng"; File(png).renameTo(File(dng)); val q = PhotoProjects.create(dng, "Raw", 1000).getOrThrow(); val f = PhotoEdit(raw = RawLook(exposure = 0.7f)); val x = f.copy(clones = listOf(PhotoClone(0.25f, 0.1f, listOf(raya(0.3f, 0.5f, 0.5f, 0.5f))))); val a = dibuja(f, q); val b = dibuja(x, q); assertTrue(lejos(a.getRGB(5, 5), dibuja(PhotoEdit(), q).getRGB(5, 5)) > 3)
        for (y in 270..330 step 3) for (k in 250..390 step 3) assertEquals(a.getRGB(k + 200, y + 60), b.getRGB(k, y)); val o = AppDisk.temp() + "/raw.png"; assertNull(PhotoProjects.renderSmall(q, x, 800, 1f, o)); val con = distintos(ImageIO.read(File(o)), b, 40); assertNull(PhotoProjects.renderSmall(q, f, 800, 1f, o)); val sin = distintos(ImageIO.read(File(o)), a, 40); assertTrue(con <= sin + 0.005, "lo mismo que pierde la copia reducida sin clonar: $con, $sin") } finally { PhotoRaw.fake = null } }

    private fun azar(n: Int, semilla: Int) = kotlin.random.Random(semilla).let { r -> List(n) { ZoneStroke(List(2 * (1 + r.nextInt(12))) { r.nextInt(-500, 10_500) }, 0.01f + r.nextFloat() * 0.1f, r.nextFloat(), it > 0 && r.nextInt(4) == 0) } }
    /** La máscara de clonar guarda solo su trozo, y dice lo mismo que la de las zonas, se pinte seguido o punto a punto. */
    @Test fun laMascaraEsLaMisma() { fun igual(l: List<ZoneStroke>, que: String) { val a = CloneMask.of(PhotoClone(0.3f, 0f, l), 800, 600); val b = BrushMask.of(l, 800, 600); for (i in 0 until 2500) assertEquals(b.at((i % 50) / 50.0, (i / 50) / 50.0), a.at((i % 50) / 50.0, (i / 50) / 50.0), 0.0001f, "$que $i") }
        for (k in 1..6) { CloneMask.forget(); val l = azar(9, k); igual(l, "de golpe"); for (n in 1..9) igual(l.take(n), "deshecho a $n"); val s = l.last(); for (n in 1..s.count) igual(l.dropLast(1) + s.copy(points = s.points.take(n * 2)), "punto $n") } }

    /** Pintar mucho rato no va llenando la memoria. */
    @Test fun noLlenaLaMemoria() { CloneMask.forget(); var l = listOf<ZoneStroke>(); val m = com.allthis.ios.data.StrokeMaker(800, 600, 0.05f, 0.5f, false); for (i in 0..300) { m.add((i % 40) / 40f, i / 300f); l = m.strokes; CloneMask.of(PhotoClone(0.3f, 0f, l), 800, 600) }; assertTrue(CloneMask.weight < 10_000_000, "uno: ${CloneMask.weight}")
        var x = PhotoEdit(); repeat(PhotoClone.LIMIT) { x = x.cloning(0.1f + it * 0.01f, 0f, listOf(raya(0f, 0f, 1f, 1f), punto(0.1f * (it % 10), 0.9f)))!! }; repeat(3) { n -> x.restoring(listOf(raya(0f, 0.5f, 0.3f + n * 0.2f, 0.5f)), 800, 600)!!.clones.forEach { CloneMask.of(it, 800, 600) } }; assertTrue(CloneMask.weight < 85_000_000, "veinte: ${CloneMask.weight}"); BrushMask.forget(); assertEquals(0L, CloneMask.weight) }

    /** Lo último va encima; las zonas actúan sobre lo clonado; otra foto puesta en lugar de la entera lo tapa. */
    @Test fun elOrden() { val antes = dibuja(PhotoEdit()); val uno = PhotoClone(0.4f, 0f, listOf(punto(0.3f, 0.5f))); val dos = PhotoClone(0f, 0.3f, listOf(punto(0.3f, 0.5f))); assertEquals(antes.getRGB(240, 480), dibuja(PhotoEdit(clones = listOf(uno, dos))).getRGB(240, 300)); assertEquals(antes.getRGB(560, 300), dibuja(PhotoEdit(clones = listOf(dos, uno))).getRGB(240, 300))
        val z = PhotoEdit(clones = listOf(uno), zones = listOf(PhotoZone(ZoneKind.BRUSH, exposure = 1f, strokes = listOf(punto(0.3f, 0.5f, 0.1f))))); assertTrue((dibuja(z).getRGB(240, 300) shr 16 and 255) > (antes.getRGB(560, 300) shr 16 and 255) + 40)
        val f = GroundPlace.put(PhotoEdit(clones = listOf(uno)), ZonePhoto("fondo-1.png", 100, 100))!!.first; assertTrue(f.cover >= 0); assertNull(PhotoGeometry.plan(800, 600, f).clones); assertNotNull(PhotoGeometry.plan(800, 600, f.copy(zones = emptyList())).clones) }

    @Test fun recuperar() { val antes = dibuja(PhotoEdit()); val x = PhotoEdit().cloning(0.4f, 0f, listOf(raya(0.2f, 0.3f, 0.4f, 0.3f)))!!.cloning(0f, 0.3f, listOf(punto(0.7f, 0.6f)))!!; val y = x.restoring(listOf(punto(0.2f, 0.3f, 0.06f)), 800, 600)!!
        assertEquals(x.clones[1], y.clones[1], "lo que no se toca sigue igual"); assertTrue(y.clones[0].strokes.last().erase); val im = dibuja(y); assertEquals(antes.getRGB(160, 180), im.getRGB(160, 180)); assertEquals(antes.getRGB(320 + 320, 180), im.getRGB(320, 180))
        assertEquals(y, y.settled(x, 800, 600)); val nada = x.restoring(listOf(raya(0.1f, 0.3f, 0.5f, 0.3f, 0.1f)), 800, 600)!!.settled(x, 800, 600); assertEquals(listOf(x.clones[1]), nada.clones); assertEquals(x, x.restoring(listOf(punto(0.23f, 0.3833f, 0.01f)), 800, 600)!!.settled(x, 800, 600), "rozar la caja sin tocar lo pintado no es un cambio")
        val lleno = PhotoEdit(clones = listOf(PhotoClone(0.4f, 0f, List(ZoneStroke.LIMIT) { punto(0.3f, 0.5f) }))); assertNull(lleno.restoring(listOf(punto(0.3f, 0.5f)), 800, 600)); assertEquals(lleno, lleno.restoring(listOf(punto(0.9f, 0.9f)), 800, 600)) }

    /** Elegir como origen algo ya clonado copia lo que se ve ahí, no lo que había debajo. */
    @Test fun clonarLoClonado() { val x = PhotoEdit().cloning(0.4f, 0f, listOf(punto(0.3f, 0.5f)))!!; val (a, b) = x.origin(0.3f, 0.5f, 800, 600); assertEquals(0.7f, a, 0.001f); assertEquals(0.5f, b); assertEquals(0.5f to 0.5f, x.origin(0.5f, 0.5f, 800, 600))
        val y = x.cloning(a - 0.3f, b - 0.8f, listOf(punto(0.3f, 0.8f)))!!; val im = dibuja(y); assertTrue(lejos(im.getRGB(240, 300), im.getRGB(240, 480)) <= 1) }

    @Test fun limitesYGuardado() { var x = PhotoEdit(); repeat(PhotoClone.LIMIT) { x = x.cloning(0.1f + it * 0.01f, 0f, listOf(punto(0.3f, 0.5f)))!! }; assertNull(x.cloning(0.9f, 0f, listOf(punto(0.3f, 0.5f)))); assertNotNull(x.cloning(x.clones.last().dx, 0f, listOf(punto(0.4f, 0.5f)))); dibuja(x)
        val lleno = PhotoEdit(clones = listOf(PhotoClone(0.4f, 0f, List(ZoneStroke.LIMIT) { punto(0.3f, 0.5f) }))); assertEquals(2, lleno.cloning(0.4f, 0f, listOf(punto(0.1f, 0.1f)))!!.clones.size)
        assertEquals(emptyList(), PhotoEdit(clones = listOf(PhotoClone(0f, 0f, listOf(punto(0.5f, 0.5f))), PhotoClone(Float.NaN, 0.001f, listOf(punto(0.5f, 0.5f))), PhotoClone(0.3f, 0f), PhotoClone(0.3f, 0f, listOf(raya(0f, 0f, 1f, 1f, erase = true))))).clamped().clones); assertEquals(1f, PhotoClone(7f, 0f, listOf(punto(0.5f, 0.5f))).clamped().dx)
        val s = raya(0.1f, 0.2f, 0.3f, 0.4f); val a = PhotoEdit(clones = listOf(PhotoClone(0.4f, 0f, listOf(s)))); guarda(a); guarda(a.copy(exposure = 0.3f)); guarda(a.copy(exposure = 0.3f, zones = listOf(PhotoZone(ZoneKind.BRUSH, exposure = 1f, strokes = listOf(s))))); assertEquals(p.history, h); val t = File(PhotoProjects.dir(p.id), PhotoProjects.FILE).readText(); assertEquals(1, Regex("\"points\"").findAll(t).count()); assertTrue("\"version\":5" in t)
        val sola = PhotoProjects.create(archivo(campo(80, 60)), "Sola", 1000).getOrThrow(); PhotoProjects.save(sola.copy(history = EditHistory().push(PhotoEdit(exposure = 0.2f)))).getOrThrow(); val u = File(PhotoProjects.dir(sola.id), PhotoProjects.FILE).readText(); assertTrue("clones" !in u && "\"version\":1" in u)
        // Es de esta foto: copiar los ajustes no lo lleva y pegar otros no lo quita.
        assertEquals(emptyList(), a.look().clones); assertEquals(a.clones, a.wearing(PhotoEdit(filter = "sepia")).clones); assertEquals(a.clones, a.withoutShape().clones); assertEquals(a.clones, a.withoutColor().clones); assertTrue(!a.isOriginal && a.onlyShape().clones.isEmpty()) }

    /** Aunque las veinte ocupen la foto entera, cambiar otra cosa o soltar al recuperar no las vuelve a pintar. */
    @Test fun lasMascarasNoSeRepiten() { BrushMask.opened(); try { CloneMask.forget(); var x = PhotoEdit(); repeat(PhotoClone.LIMIT) { x = x.cloning(0.1f + it * 0.01f, 0f, listOf(punto(0f, 0f), punto(1f, 1f)))!! }; fun todas(e: PhotoEdit) = e.clones.map { CloneMask.of(it, 800, 600) }
        val o = AppDisk.temp() + "/m.png"
        val a = todas(x); for (n in 1..3) assertNull(PhotoProjects.renderSmall(p, x.copy(exposure = 0.1f * n), 320, 1f, o)); todas(x).forEachIndexed { n, m -> assertSame(a[n], m, "$n") }
        val y = x.restoring(listOf(punto(1f, 1f, 0.02f)), 800, 600)!!; val b = todas(y); assertEquals(y, y.settled(x, 800, 600)); todas(y).forEachIndexed { n, m -> assertSame(b[n], m, "$n") } } finally { BrushMask.closed() } }

    /** Un proyecto dañado, con una distancia sin trazos en medio, no descoloca las demás ni falla. */
    @Test fun unaDistanciaVacia() { CloneMask.forget(); CloneMask.of(PhotoClone(0.3f, 0f), 800, 600); val a = PhotoClone(0.3f, 0f, listOf(punto(0.3f, 0.5f))); val b = PhotoClone(0.2f, 0f, listOf(punto(0.6f, 0.5f))); val x = PhotoEdit(clones = listOf(PhotoClone(0.5f, 0f), a, b)); val y = x.restoring(listOf(punto(0.6f, 0.5f, 0.1f)), 800, 600)!!.clamped().settled(x, 800, 600); assertEquals(listOf(a), y.clones) }

    /** El grosor va en partes del lado mayor: en el lado corto llega más lejos. */
    @Test fun loQueSeVeSeQueda() { fun mira(w: Int, h: Int, dx: Float, dy: Float, x: Float, y: Float): Boolean { val q = PhotoProjects.create(archivo(campo(w, h)), "F", 1000).getOrThrow(); val s = listOf(punto(x, y, 0.09f)); val hay = distintos(dibuja(PhotoEdit(clones = listOf(PhotoClone(dx, dy, s))), q), dibuja(PhotoEdit(), q), 3, paso = 1) > 0; assertEquals(hay, copies(dx, dy, s, w, h), "$w $h $dx $dy"); return hay }
        assertTrue(mira(600, 800, -0.4f, 0f, 0.3f, 0.5f)); assertTrue(mira(800, 600, 0f, -0.4f, 0.5f, 0.3f)); assertTrue(!mira(600, 800, -0.45f, 0f, 0.3f, 0.5f)); assertTrue(!mira(600, 800, 0f, -0.4f, 0.5f, 0.3f)) }

    @Test fun pintarSigueSiendoRapido() { var x = PhotoEdit(zones = List(4) { PhotoZone(ZoneKind.BRUSH, exposure = 0.2f, strokes = List(30) { n -> raya(0.02f * n, 0.1f * it, 0.5f, 0.9f, 0.03f, 0.5f) }) }); repeat(PhotoClone.LIMIT - 1) { x = x.cloning(0.1f + it * 0.01f, 0.05f, List(20) { n -> raya(0.1f + n * 0.03f, 0.2f, 0.2f + n * 0.03f, 0.3f, 0.03f, 0.5f) })!! }; val o = AppDisk.temp() + "/r.png"; assertNull(PhotoProjects.renderSmall(p, x, 640, 1f, o)); BrushMask.opened()
        try { fun mide(que: String, f: (ZoneStroke) -> PhotoEdit) { val t0 = System.nanoTime(); repeat(6) { assertNull(PhotoProjects.renderSmall(p, f(raya(0.1f, 0.1f, 0.2f + it * 0.05f, 0.4f)), 640, 1f, o)) }; val ms = (System.nanoTime() - t0) / 6_000_000.0; println("CLONAR $que $ms ms"); assertTrue(ms < 1500, "$que $ms ms") }
            mide("pintar") { x.cloning(0.5f, 0.5f, listOf(it))!! }; mide("recuperar") { x.restoring(listOf(it), 800, 600)!! } } finally { BrushMask.closed() } }

    // ---- la pantalla

    private fun en(w: Int = 390, alto: Int = 844, letra: Float = 1f, tema: String = "sage", px: Float = 1f, block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) {
        val store = Store().apply { update { it.copy(themeKey = tema, animationsOn = false) } }; setContent { EnHiloInterfaz { AllThisIosApp(store, Screen.PhotoProject(p.id)) } }
        waitUntil(timeoutMillis = 15_000) { hay("editor-vista") }; irAFoto("clonar"); waitForIdle(); block() }
    private fun SkikoComposeUiTest.hay(t: String) = onAllNodesWithTag(t).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.toca(t: String) { val n = onNodeWithTag(t); runCatching { n.performScrollTo() }; n.performSemanticsAction(SemanticsActions.OnClick) { it() }; waitForIdle() }
    private fun SkikoComposeUiTest.pon(t: String, v: Float) { val n = onNodeWithTag(t); runCatching { n.performScrollTo() }; n.performSemanticsAction(SemanticsActions.SetProgress) { it(v) }; waitForIdle() }
    private fun SkikoComposeUiTest.dedo(block: TouchInjectionScope.() -> Unit) { onNodeWithTag("editor-clonar-dibujo").performTouchInput(block); waitForIdle() }
    private fun SkikoComposeUiTest.aqui(x: Float, y: Float) = dedo { click(Offset(width * x, height * y)) }
    private fun SkikoComposeUiTest.pinta(x: Float, y: Float, dx: Float, dy: Float) = dedo { down(Offset(width * x, height * y)); repeat(10) { moveBy(Offset(width * dx / 10, height * dy / 10)) }; up() }
    private fun SkikoComposeUiTest.dice() = onNodeWithTag("editor-clonar-que").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()

    @Test fun conElDedo() = en { assertTrue("Toca la foto" in dice()); assertTrue(!hay("editor-clonar-paint") && !hay("editor-clonar-restore")); onNodeWithTag("editor-clonar-quitar").assertIsNotEnabled()
        aqui(0.7f, 0.3f); assertEquals(1, h.states.size, "elegir el origen no cambia la foto"); assertTrue("Pinta encima" in dice()); pinta(0.3f, 0.5f, 0.2f, 0f); val c = e.clones.single(); assertEquals(0.4f, c.dx, 0.01f); assertEquals(-0.2f, c.dy, 0.01f); assertEquals(2, h.states.size, "un trazo es un paso"); assertTrue("se mueve con el dedo" in dice())
        // El siguiente trazo sigue a la misma distancia.
        pinta(0.3f, 0.7f, 0.1f, 0f); assertEquals(2, e.clones.single().strokes.size); val antes = dibuja(PhotoEdit()); val con = dibuja(e); val x = 0.4f; assertTrue(lejos(con.getRGB((x * 800).toInt(), 300), antes.getRGB(((x + c.dx) * 800).toInt(), ((0.5f + c.dy) * 600).toInt())) <= 1)
        // Otro origen, otra distancia.
        toca("editor-clonar-source"); aqui(0.2f, 0.2f); pinta(0.6f, 0.6f, 0.05f, 0f); assertEquals(2, e.clones.size); toca("editor-deshacer"); assertEquals(1, e.clones.size); toca("editor-rehacer"); assertEquals(2, e.clones.size)
        // Recuperar del todo quita esa distancia.
        toca("editor-clonar-restore"); pon("editor-clonar-tamano", 0.2f); pinta(0.55f, 0.6f, 0.15f, 0f); assertEquals(1, e.clones.size); toca("editor-clonar-quitar"); assertTrue(e.clones.isEmpty()); assertTrue(!hay("editor-clonar-restore") && hay("editor-clonar-paint")); toca("editor-deshacer"); assertEquals(1, e.clones.size); assertTrue(PhotoProjects.intact(p)) }

    /** Mientras se pinta, la foto no cambia de sitio ni de tamaño. */
    @Test fun laFotoNoSeMueveBajoElDedo() { for ((w, letra) in listOf(320 to 1f, 430 to 1f, 320 to 2f, 430 to 2f)) en(w, if (w == 320) 568 else 932, letra) { aqui(0.7f, 0.3f); fun caja() = onNodeWithTag("editor-clonar-dibujo").fetchSemanticsNode().boundsInRoot
        val a = caja(); dedo { down(Offset(width * 0.3f, height * 0.5f)); moveBy(Offset(width * 0.1f, 0f)) }; assertTrue(e.clones.isEmpty(), "a medias no se guarda"); assertEquals(a, caja(), "$w $letra"); dedo { moveBy(Offset(width * 0.1f, 0f)); up() }; assertEquals(1, e.clones.size); toca("editor-deshacer") } }

    @Test fun enElMismoSitioLoDice() = en { aqui(0.5f, 0.5f); aqui(0.5f, 0.5f); assertTrue("mismo sitio" in dice()); assertEquals(1, h.states.size); pinta(0.2f, 0.5f, 0.1f, 0f); assertEquals(1, e.clones.size); assertTrue("mismo sitio" !in dice()) }

    /** Sin arrastrar se hace lo mismo: la distancia se mantiene al mover el destino, y también se recupera. */
    @Test fun conLosMandos() = en { toca("editor-clonar-mandos"); pon("editor-clonar-origen-x", 0.7f); pon("editor-clonar-origen-y", 0.2f); pon("editor-clonar-destino-x", 0.3f); pon("editor-clonar-destino-y", 0.6f); assertEquals(1, h.states.size); toca("editor-clonar-copiar"); val c = e.clones.single(); assertEquals(0.4f, c.dx, 0.005f); assertEquals(-0.4f, c.dy, 0.005f); assertEquals(1, c.strokes.single().count)
        pon("editor-clonar-destino-x", 0.4f); toca("editor-clonar-copiar"); assertEquals(2, e.clones.single().strokes.size)
        pon("editor-clonar-destino-x", 0.9f); toca("editor-clonar-copiar"); assertTrue("fuera de la foto" in dice()); assertEquals(2, e.clones.single().strokes.size)
        pon("editor-clonar-origen-x", 0.9f); pon("editor-clonar-origen-y", 0.6f); toca("editor-clonar-copiar"); assertTrue("mismo sitio" in dice()); pon("editor-clonar-origen-x", 0.2f); toca("editor-clonar-copiar"); assertEquals(2, e.clones.size)
        toca("editor-clonar-restore"); assertTrue(!hay("editor-clonar-origen-x")); pon("editor-clonar-tamano", 0.1f); toca("editor-clonar-copiar"); assertEquals(1, e.clones.size, "recuperado"); val n = h; pon("editor-clonar-destino-y", 0.05f); toca("editor-clonar-copiar"); assertEquals(n, h, "donde no hay nada no es un cambio"); toca("editor-clonar-mandos"); assertTrue(!hay("editor-clonar-copiar")) }

    /** La cruz copia lo que se ve en ella al empezar, aunque se haya deshecho algo desde que se eligió. */
    @Test fun elOrigenSeMiraAlPintar() = en { aqui(0.8f, 0.3f); aqui(0.3f, 0.5f); toca("editor-clonar-source"); aqui(0.3f, 0.5f); toca("editor-deshacer"); assertTrue(e.clones.isEmpty()); aqui(0.5f, 0.8f); val c = e.clones.single(); assertEquals(-0.2f, c.dx, 0.01f); assertEquals(-0.3f, c.dy, 0.01f) }

    /** Salir con el dedo puesto no pierde lo pintado, y es un solo paso. */
    @Test fun salirAMedioTrazo() = en { aqui(0.7f, 0.3f); dedo { down(Offset(width * 0.3f, height * 0.5f)); moveBy(Offset(width * 0.1f, 0f)) }; assertEquals(1, h.states.size); toca("editor-listo"); assertEquals(1, e.clones.single().strokes.size); assertEquals(2, h.states.size) }

    /** Arrastrar desde el borde sobre el mismo origen no pinta, pero tampoco cierra el panel. */
    @Test fun elGestoRechazadoNoCierra() = en(320) { val caja = onNodeWithTag("editor-clonar-dibujo").fetchSemanticsNode().boundsInRoot; val a = Offset(28f, caja.center.y); assertTrue(caja.left < 28f, "$caja"); dedo { click(Offset(28f - caja.left, height / 2f)) }
        onAllNodes(isRoot())[0].performTouchInput { down(a); repeat(10) { moveBy(Offset(20f, 0f)) }; up() }; waitForIdle(); Thread.sleep(450); waitForIdle(); assertTrue(hay("editor-clonar-dibujo")); assertTrue("mismo sitio" in dice()); assertEquals(1, h.states.size) }

    /** Con la foto girada y en espejo se copia de donde se toca. */
    @Test fun giradaCopiaDeDondeSeToca() { guarda(PhotoEdit(turns = 1, flip = true)); en { aqui(0.7f, 0.3f); aqui(0.3f, 0.6f); val v = ZoneView(800, 600, e); val (ax, ay) = v.toPhoto(0.7f, 0.3f); val (bx, by) = v.toPhoto(0.3f, 0.6f); val c = e.clones.single(); assertEquals(ax - bx, c.dx, 0.01f); assertEquals(ay - by, c.dy, 0.01f)
        val uno = dibuja(e.copy(clones = emptyList())); val dos = dibuja(e); assertTrue(lejos(uno.getRGB((0.7f * uno.width).toInt(), (0.3f * uno.height).toInt()), dos.getRGB((0.3f * dos.width).toInt(), (0.6f * dos.height).toInt())) <= 5) } }

    /** Deshacer con otro dedo a medio trazo manda, y la distancia de ese trazo no se queda puesta. */
    @Test fun otroDedoManda() { guarda(PhotoEdit(exposure = 0.2f)); en { aqui(0.7f, 0.3f); dedo { down(Offset(width * 0.3f, height * 0.5f)); moveBy(Offset(width * 0.1f, 0f)) }; toca("editor-deshacer"); dedo { moveBy(Offset(width * 0.2f, 0f)); up() }; assertTrue(e.clones.isEmpty()); assertTrue("Pinta encima" in dice()); aqui(0.5f, 0.5f); val c = e.clones.single(); assertEquals(0.2f, c.dx, 0.01f); assertEquals(-0.2f, c.dy, 0.01f) } }

    /** Si no caben más distancias, la rechazada no se queda puesta: al hacer sitio se copia desde la cruz. */
    @Test fun laRechazadaNoSeQueda() { var x = PhotoEdit(); repeat(PhotoClone.LIMIT - 1) { x = x.cloning(0.1f + it * 0.01f, 0f, listOf(punto(0.3f, 0.5f)))!! }; guarda(x); guarda(x.cloning(0.6f, 0f, listOf(punto(0.2f, 0.2f)))!!); en { aqui(0.7f, 0.3f); aqui(0.3f, 0.5f); assertTrue("no caben más" in dice()); toca("editor-deshacer"); assertEquals(PhotoClone.LIMIT - 1, e.clones.size); aqui(0.5f, 0.6f); val c = e.clones.last(); assertEquals(PhotoClone.LIMIT, e.clones.size); assertEquals(0.2f, c.dx, 0.01f); assertEquals(-0.3f, c.dy, 0.01f) } }

    @Test fun conOtraFotoPuestaLoDice() { val b = PhotoProjects.bringBack(p.id, archivo(campo(300, 300))).getOrThrow(); guarda(GroundPlace.put(PhotoEdit(), b)!!.first); en { assertTrue(hay("editor-clonar-otra-foto") && !hay("editor-clonar-source") && !hay("editor-clonar-mandos")); val n = h; aqui(0.5f, 0.5f); pinta(0.2f, 0.2f, 0.2f, 0f); assertEquals(n, h) } }

    /** Un prado inventado con una papelera que sobra. */
    private fun prado() = BufferedImage(1200, 900, BufferedImage.TYPE_INT_RGB).also { val g = it.createGraphics(); g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON); g.paint = java.awt.GradientPaint(0f, 0f, Color(0x8FC3EA), 0f, 450f, Color(0xDDEEF7)); g.fillRect(0, 0, 1200, 450); g.color = Color(0x6FA04A); g.fillRect(0, 430, 1200, 470)
        val r = java.util.Random(4); repeat(9000) { g.color = Color(70 + r.nextInt(70), 120 + r.nextInt(70), 45 + r.nextInt(40)); val x = r.nextInt(1200); val y = 435 + r.nextInt(465); g.drawLine(x, y, x + r.nextInt(7) - 3, y - 6 - r.nextInt(14)) }
        g.color = Color(0x3B3F45); g.fillRoundRect(520, 520, 130, 190, 18, 18); g.color = Color(0xD2553B); g.fillRoundRect(505, 500, 160, 36, 14, 14); g.dispose() }
    @Test fun capturas() { Assume.assumeTrue(System.getenv("SIN_CAPTURAS") == null)
        fun SkikoComposeUiTest.foto(n: String) { Thread.sleep(700); waitForIdle(); File(out, "$n.png").writeBytes(Image.makeFromBitmap(onAllNodes(isRoot())[0].captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        for ((w, alto, letra, tema) in listOf(listOf(320, 568, 1f, "emerald"), listOf(430, 932, 1f, "obsidian"), listOf(320, 568, 2f, "sage"), listOf(430, 932, 2f, "emerald"))) { val n = "${w}_${((letra as Float) * 100).toInt()}"; p = PhotoProjects.create(archivo(prado()), "Prado", 1000).getOrThrow()
            en(w as Int, alto as Int, letra, tema as String, 2f) { foto("${n}_1_origen"); aqui(0.2f, 0.68f); pon("editor-clonar-tamano", 0.075f); onNodeWithTag("editor-clonar-que").performScrollTo(); dedo { down(Offset(width * 0.44f, height * 0.6f)); repeat(8) { moveBy(Offset(width * 0.012f, 0f)) } }; foto("${n}_2_pintando"); dedo { up() }
                for (y in listOf(0.68f, 0.76f)) pinta(0.42f, y, 0.14f, 0f); foto("${n}_3_hecho"); toca("editor-clonar-mandos"); onNodeWithTag("editor-clonar-origen-x").performScrollTo(); foto("${n}_4_mandos") } } }
}
