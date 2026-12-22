package com.allthis.ios

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.allthis.ios.data.DesignHistory
import com.allthis.ios.data.DesignItem
import com.allthis.ios.data.DesignKind
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.DesignShape
import com.allthis.ios.data.Designs
import com.allthis.ios.data.PdfPages
import com.allthis.ios.ui.DesignDraw
import com.allthis.ios.ui.DesignDraw.page
import com.allthis.ios.ui.encodeImage
import org.junit.Rule
import org.junit.Test
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Base del estudio de diseño (D1): operaciones, ajuste, dibujo único y archivos exportados. */
class DisenoTest {
    @get:Rule val rule = createComposeRule()

    private val vacia = DesignPage(1000, 800)
    private fun caja(x: Float, y: Float, w: Float = 100f, h: Float = 60f) = DesignItem(0, DesignKind.SHAPE, x, y, w, h, color = 0xFFCC2020)

    @Test fun anadirDuplicarOrdenarYBorrar() {
        val p = vacia.plus(caja(100f, 100f)).plus(caja(300f, 100f)).plus(caja(500f, 100f))
        assertEquals(listOf(1, 2, 3), p.items.map { it.id })
        assertEquals(listOf(2, 1, 3), p.order(1, up = true).items.map { it.id }); assertEquals(listOf(3, 1, 2), p.order(3, up = false, all = true).items.map { it.id })
        assertEquals(p, p.order(3, up = true), "el de delante no puede ir más allá")
        val d = p.duplicate(1); assertEquals(listOf(1, 4, 2, 3), d.items.map { it.id }, "la copia queda justo encima"); assertTrue(d.item(4)!!.x > 100f)
        assertEquals(listOf(1, 3), p.minus(2).items.map { it.id })
        assertEquals(5, d.minus(2).plus(caja(0f, 0f)).items.last().id, "un número no se repite mientras exista otro mayor")
    }

    @Test fun loBloqueadoNoSeMueveNiSeBorra() {
        val p = vacia.plus(caja(100f, 100f)).edit(1) { it.copy(locked = true) }
        assertEquals(100f, p.edit(1) { it.copy(x = 500f) }.item(1)!!.x); assertEquals(p, p.minus(1)); assertEquals(p, p.order(1, true))
        assertFalse(p.edit(1) { it.copy(locked = false, x = 500f) }.item(1)!!.let { it.locked || it.x != 100f })
        assertFalse(p.duplicate(1).items.last().locked)
        val dos = p.plus(caja(100f, 100f, 40f, 40f)); assertEquals(2, dos.at(100f, 100f)!!.id); assertEquals(1, dos.at(140f, 100f)!!.id, "se puede elegir para desbloquearlo")
    }

    @Test fun elegirCuentaElGiroYElMargenDelDedo() {
        val p = vacia.plus(caja(500f, 400f, 400f, 20f)).edit(1) { it.copy(rotation = 90f) }
        assertNotNull(p.at(500f, 550f)); assertNull(p.at(650f, 400f)); assertNull(p.at(530f, 400f)); assertNotNull(p.at(530f, 400f, slop = 25f))
    }

    @Test fun seAjustaAlCentroALosBordesYAOtrosObjetos() {
        val p = vacia.plus(caja(200f, 200f)).plus(caja(700f, 600f))
        Designs.snap(p, 1, 496f, 300f, 8f).let { assertEquals(500f, it.x); assertEquals(500f, it.guideX); assertNull(it.guideY); assertEquals(300f, it.y) }
        assertEquals(50f, Designs.snap(p, 1, 45f, 300f, 8f).x, "el borde izquierdo, al del lienzo")
        assertEquals(700f, Designs.snap(p, 1, 703f, 300f, 8f).x, "alineado con el otro")
        assertEquals(480f, Designs.snap(p, 1, 480f, 300f, 8f).x, "lejos no salta")
        // Girado 90°, el borde es el que se ve.
        val g = p.edit(1) { it.copy(rotation = 90f) }; assertEquals(30f, Designs.snap(g, 1, 27f, 300f, 8f).x, 0.01f)
        assertEquals(90f, Designs.snapAngle(88f)); assertEquals(80f, Designs.snapAngle(80f)); assertEquals(180f, Designs.snapAngle(-181f)); assertEquals(-90f, Designs.angle(270f))
    }

    @Test fun valoresImposiblesYTamanos() {
        val i = Designs.sane(caja(Float.NaN, 1e9f, -5f, Float.POSITIVE_INFINITY).copy(opacity = 7f, fontSize = 0f))
        assertEquals(0f, i.x); assertEquals(20_000f, i.y); assertEquals(Designs.MIN_ITEM, i.w); assertEquals(100f, i.h); assertEquals(1f, i.opacity); assertEquals(6f, i.fontSize)
        Designs.sizes.forEach { assertNull(Designs.sizeProblem(it.width, it.height), it.label) }
        listOf(null to 100, 10 to 100, 9000 to 9000).forEach { (w, h) -> assertNotNull(Designs.sizeProblem(w, h)) }
    }

    @Test fun historial() {
        var h = DesignHistory(listOf(vacia)); assertFalse(h.canUndo)
        repeat(150) { n -> h = h.push(h.current.plus(caja(n.toFloat(), 0f))) }
        assertEquals(DesignHistory.MAX, h.states.size); assertEquals(h, h.push(h.current), "sin cambios no hay paso")
        val u = h.undo(); assertEquals(149, u.current.items.size); assertEquals(h.current, u.redo().current); assertFalse(u.push(vacia).canRedo)
        assertEquals(u.current, u.push(vacia).undo().current, "lo deshecho no vuelve al cambiar de rama")
    }

    private fun medidor(): TextMeasurer { lateinit var m: TextMeasurer; rule.setContent { m = rememberTextMeasurer() }; rule.waitForIdle(); return m }
    private fun muestra(m: TextMeasurer) = DesignPage(800, 600, 0xFFFFF4E0).plus(caja(200f, 150f, 300f, 160f)).plus(caja(600f, 400f, 240f, 240f).copy(shape = DesignShape.STAR, rotation = 20f, color = 0xFF2050CC, opacity = 0.6f))
        .let { p -> p.plus(DesignDraw.fitted(Designs.text(p, "Cumpleaños de Ejemplo, sábado a las seis en el jardín"), m)) }
    private val sinFotos: (String) -> ImageBitmap? = { null }

    /** Lo que se ve en pantalla (a otro tamaño y con otra densidad) es lo que sale en el archivo. */
    @Test fun elLienzoYLoExportadoSonIguales() {
        lateinit var m: TextMeasurer; lateinit var p: DesignPage
        rule.setContent {
            m = rememberTextMeasurer(); p = muestra(m)
            Canvas(Modifier.requiredSize(400.dp, 300.dp).testTag("lienzo")) { page(p, sinFotos, m) }
        }
        val a = rule.onNodeWithTag("lienzo").captureToImage().toPixelMap()
        val archivo = ImageIO.read(encodeImage(DesignDraw.bitmap(p, 800, 600, true, sinFotos, m), png = true, quality = 100)!!.inputStream())
        assertEquals(800 to 600, archivo.width to archivo.height)
        val chico = java.awt.image.BufferedImage(a.width, a.height, java.awt.image.BufferedImage.TYPE_INT_RGB).apply { createGraphics().apply { setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR); drawImage(archivo, 0, 0, a.width, a.height, null); dispose() } }
        var suma = 0.0; var peor = 0; val n = a.width * a.height
        for (y in 0 until a.height) for (x in 0 until a.width) {
            val c = a[x, y]; val d = java.awt.Color(chico.getRGB(x, y))
            val e = maxOf(abs(c.red * 255 - d.red), abs(c.green * 255 - d.green), abs(c.blue * 255 - d.blue)); suma += e; if (e > 90) peor++
        }
        assertTrue(suma / n < 2.0, "media ${suma / n}"); assertTrue(peor < n / 100, "$peor de $n")
    }

    @Test fun pngConTransparenciaYJpegEnBlanco() {
        val m = medidor(); val p = vacia.copy(background = null).plus(caja(500f, 400f))
        val png = ImageIO.read(encodeImage(DesignDraw.bitmap(p, 500, 400, false, sinFotos, m), true, 100)!!.inputStream())
        assertEquals(0, png.getRGB(5, 5) ushr 24); assertEquals(0xFFCC2020.toInt(), png.getRGB(250, 200))
        val jpg = ImageIO.read(encodeImage(DesignDraw.bitmap(p, 500, 400, true, sinFotos, m), false, 92)!!.inputStream())
        assertTrue((jpg.getRGB(5, 5) and 255) > 250)
    }

    @Test fun ordenGiroImagenYLetra() {
        val m = medidor()
        val foto = ImageBitmap(2, 1).also { b -> androidx.compose.ui.graphics.Canvas(b).apply { drawRect(0f, 0f, 1f, 1f, androidx.compose.ui.graphics.Paint().apply { color = androidx.compose.ui.graphics.Color.Red }); drawRect(1f, 0f, 2f, 1f, androidx.compose.ui.graphics.Paint().apply { color = androidx.compose.ui.graphics.Color.Blue }) } }
        val p = DesignPage(400, 400).plus(Designs.image(DesignPage(400, 400), "f", 2, 1).copy(w = 200f, h = 100f, rotation = 90f))
        val px = DesignDraw.bitmap(p, 400, 400, true, { if (it == "f") foto else null }, m).toPixelMap()
        assertTrue(px[200, 120].red > 0.9f && px[200, 120].blue < 0.1f, "girada a la derecha, lo de la izquierda queda arriba"); assertTrue(px[200, 280].blue > 0.9f && px[200, 280].red < 0.1f)
        val t = Designs.text(DesignPage(400, 400), "Una frase bastante larga para una sola línea"); val f = DesignDraw.fitted(t, m)
        assertTrue(f.h > t.h * 1.5f, "la caja crece con las líneas"); assertTrue(DesignDraw.fitted(f.copy(fontSize = 10f), m).h < f.h)
    }

    /** El PDF se comprueba por dentro: cada posición de la tabla apunta a su objeto y la imagen es la misma. */
    @Test fun elPdfEstaBienFormado() {
        val m = medidor(); val jpg = encodeImage(DesignDraw.bitmap(muestra(m), 800, 600, true, sinFotos, m), false, 92)!!
        val pdf = PdfPages.build(listOf(PdfPages.Page(jpg, 800, 600, 595.276, 841.89), PdfPages.Page(jpg, 800, 600, 200.0, 100.0)))
        val s = String(pdf, Charsets.ISO_8859_1)
        assertTrue(s.startsWith("%PDF-1.4")); assertTrue(s.endsWith("%%EOF\n")); assertTrue("/MediaBox [0 0 595.28 841.89]" in s); assertTrue("/Count 2" in s)
        val xref = s.substringAfterLast("startxref\n").substringBefore("\n").toInt(); assertTrue(s.startsWith("xref\n0 9\n", xref))
        val filas = s.substring(xref).lines().drop(3).take(8); filas.forEachIndexed { i, l -> assertEquals(19, l.length); assertTrue(s.startsWith("${i + 1} 0 obj\n", l.take(10).toInt()), "objeto ${i + 1}") }
        val at = s.indexOf("stream\n", s.indexOf("/DCTDecode")) + 7; assertTrue(jpg.contentEquals(pdf.copyOfRange(at, at + jpg.size)))
        assertEquals("0.05", PdfPages.num(0.049)); assertEquals("12.00", PdfPages.num(12.0))
        java.io.File("build/capturas-editor").mkdirs(); java.io.File("build/capturas-editor/diseno.pdf").writeBytes(pdf); java.io.File("build/capturas-editor/diseno.jpg").writeBytes(jpg)
    }
}
