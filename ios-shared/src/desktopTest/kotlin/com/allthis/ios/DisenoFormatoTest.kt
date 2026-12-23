package com.allthis.ios

import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.allthis.ios.data.DesignAdapt
import com.allthis.ios.data.DesignFit
import com.allthis.ios.data.DesignItem
import com.allthis.ios.data.DesignKind
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.DesignShape
import com.allthis.ios.data.DesignTemplates
import com.allthis.ios.data.Designs
import com.allthis.ios.ui.DesignDraw
import org.junit.Test
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Entrega D6: llevar un diseño a otra medida. */
class DisenoFormatoTest {
    private val m = TextMeasurer(createFontFamilyResolver(), Density(1f), LayoutDirection.Ltr, 0)
    private fun choca(a: DesignItem, b: DesignItem) = abs(a.x - b.x) < (a.w + b.w) / 2 - 2 && abs(a.y - b.y) < (a.h + b.h) / 2 - 2
    private fun textos(p: DesignPage) = p.items.filter { it.kind == DesignKind.TEXT }

    /** Las 32 plantillas en los 7 tamaños y de las dos formas: nada se sale, se pisa ni se deforma. */
    @Test fun lasPlantillasSeAdaptanATodosLosTamanos() {
        val malas = mutableListOf<String>(); var chicos = 0; var total = 0
        for (t in DesignTemplates.all) for (hoja in t.pages()) { val p = DesignDraw.fitted(hoja, m)
            for (s in Designs.sizes) for (f in DesignFit.entries) {
                val q = DesignDraw.adapted(p, s.width, s.height, f, m); val donde = "${t.id}/${hoja.pid + 1}/${s.label}/$f"; total++
                assertEquals(p.items.map { it.id to it.text }, q.items.map { it.id to it.text }); assertEquals(s.width to s.height, q.width to q.height)
                if (DesignAdapt.outside(p, q) > 0) malas += "$donde: ${DesignAdapt.outside(p, q)} fuera"
                DesignAdapt.clashes(p, q) { DesignDraw.letters(it, m) }.forEach { (a, b) -> malas += "$donde: ${p.item(a)!!.title()} pisa ${p.item(b)!!.title()}" }
                if (DesignAdapt.tiny(p, q) > 0) { chicos++; if (t.count == 1 && s.label != "Tarjeta 85 × 55 mm") malas += "$donde: ${DesignAdapt.tiny(p, q)} pequeños" }
                textos(q).forEach { i -> val antes = p.item(i.id)!!; if (i.h > i.room + 1.5f) malas += "$donde: «${i.text}» no cabe"; textos(q).filter { it.id > i.id && choca(i, it) && !choca(antes, p.item(it.id)!!) }.forEach { malas += "$donde: «${i.text}» pisa «${it.text}»" } }
                q.items.filter { it.kind == DesignKind.SHAPE && it.shape in setOf(DesignShape.ELLIPSE, DesignShape.STAR) }.forEach { i -> val a = p.item(i.id)!!; if (abs(i.w / i.h - a.w / a.h) > 0.01f) malas += "$donde: figura deformada" }
            } }
        println("ADAPTADAS $total, con letra pequeña $chicos"); assertTrue(malas.isEmpty(), "${malas.size}:\n" + malas.take(40).joinToString("\n"))
    }

    private fun forma(id: Int, x: Float, y: Float, w: Float, h: Float, s: DesignShape = DesignShape.RECT) = DesignItem(id, DesignKind.SHAPE, x, y, w, h, shape = s)

    /** Lo que toca un borde lo sigue tocando; un logo no se recorta, una foto llena su marco y un grupo no se deshace. */
    @Test fun cadaCosaSeAdaptaComoDebe() {
        val logo = DesignItem(4, DesignKind.IMAGE, 900f, 940f, 160f, 80f, file = "img-1.png", fileW = 400, fileH = 200); val foto = DesignItem(5, DesignKind.IMAGE, 500f, 400f, 800f, 400f, file = "img-2.jpg", fileW = 400, fileH = 200)
        val p = DesignPage(1000, 1000, items = listOf(forma(1, 500f, 50f, 1000f, 100f), forma(2, 100f, 60f, 100f, 120f, DesignShape.TRIANGLE), forma(3, 980f, 500f, 200f, 200f, DesignShape.ELLIPSE), logo, foto, forma(6, 200f, 700f, 100f, 40f).copy(group = 1), forma(7, 400f, 760f, 100f, 40f).copy(group = 1), forma(8, 300f, 900f, 60f, 60f).copy(rotation = 30f, locked = true)))
        for (f in DesignFit.entries) for ((w, h) in listOf(1000 to 2000, 2000 to 1000, 500 to 500)) { val q = DesignAdapt.page(p, w, h, f); val s = minOf(w, h) / 1000f; fun i(n: Int) = q.item(n)!!
            assertEquals(w.toFloat(), i(1).w, 0.5f); assertEquals(0f, i(1).y - i(1).h / 2, 0.5f); assertEquals(0f, i(2).y - i(2).h / 2, 0.5f, "$f $w: el triángulo sigue pegado"); assertEquals(w + 80 * s, i(3).x + i(3).w / 2, 0.5f, "se sale lo mismo"); assertEquals(i(3).w, i(3).h, 0.1f)
            assertEquals(2f, i(4).w / i(4).h, 0.01f, "el logo no se deforma"); if (f == DesignFit.SPREAD) { assertEquals(0.8f * w, i(5).w, 0.5f); assertEquals(0.4f * h, i(5).h, 0.5f) } else assertEquals(2f, i(5).w / i(5).h, 0.01f)
            assertEquals(200 * s, i(7).x - i(6).x, 0.5f); assertEquals(60 * s, i(7).y - i(6).y, 0.5f); i(8).let { assertEquals(30f, it.rotation); assertTrue(it.locked); assertEquals(it.w, it.h, 0.1f) }; assertEquals(0, DesignAdapt.outside(p, q)) }
        assertEquals(p, DesignAdapt.page(p, 1000, 1000, DesignFit.SPREAD), "a su misma medida no cambia nada")
    }

    /** Lo de dentro de un círculo va con él, y un texto suelto sigue suelto. */
    @Test fun loDeDentroVaConSuFigura() {
        val t = DesignDraw.fitted(DesignItem(2, DesignKind.TEXT, 300f, 300f, 120f, 60f, text = "1", fontSize = 50f), m); val p = DesignPage(1000, 1000, items = listOf(forma(1, 300f, 300f, 200f, 200f, DesignShape.ELLIPSE), t, DesignDraw.fitted(t.copy(id = 3, y = 800f, w = 600f, text = "Suelto"), m)))
        for (f in DesignFit.entries) { val q = DesignDraw.adapted(p, 1000, 3000, f, m); assertEquals(q.item(1)!!.y, q.item(2)!!.y, 0.5f); assertEquals(200f, q.item(1)!!.h, 0.1f); assertEquals(0f, q.item(3)!!.room); assertTrue(q.item(3)!!.fontSize in 50f..80.1f) }
        val mini = DesignDraw.adapted(p, 4000, 100, DesignFit.WHOLE, m); assertTrue(mini.items.all { it.fontSize >= 6f }); assertTrue(DesignAdapt.tiny(p, DesignPage(1000, 1000, items = listOf(t.copy(fontSize = 10f)))) == 1); assertEquals(0, DesignAdapt.tiny(p, p)); assertEquals(1, DesignAdapt.outside(p, p.copy(items = listOf(t.copy(x = 990f)))))
    }

    /** Lo que va en un conjunto no acaba encima de lo que estaba suelto a su lado, ni lo girado encima de lo girado. */
    @Test fun loQueNoSePisabaSigueSinPisarse() {
        val texto = DesignItem(2, DesignKind.TEXT, 540f, 300f, 400f, 100f, text = "Hola", fontSize = 60f)
        val casos = listOf(
            listOf(forma(1, 540f, 540f, 800f, 800f, DesignShape.ELLIPSE), texto, forma(3, 540f, 400f, 1080f, 60f)),
            listOf(forma(3, 540f, 320f, 800f, 60f), forma(1, 540f, 150f, 400f, 100f).copy(group = 1), forma(2, 540f, 930f, 400f, 100f).copy(group = 1)),
            listOf(forma(1, 400f, 400f, 400f, 40f).copy(rotation = 45f), forma(2, 600f, 540f, 400f, 40f).copy(rotation = 45f)))
        for ((n, l) in casos.withIndex()) { val p = DesignPage(1080, 1080, items = l); assertEquals(0, DesignAdapt.clashes(p, p).size)
            for ((w, h) in listOf(1080 to 1920, 1080 to 1350, 1920 to 1080)) assertEquals(emptyList(), DesignAdapt.clashes(p, DesignAdapt.page(p, w, h, DesignFit.SPREAD)), "caso $n en $w × $h") }
        // Lo que sí se pisa se cuenta; lo que ya se pisaba, no. Y girado se mide girado: sus cajas rectas se cruzan sin que se toquen.
        val a = DesignPage(1000, 1000, items = listOf(forma(1, 200f, 200f, 100f, 100f), forma(2, 400f, 200f, 100f, 100f))); val b = a.copy(items = listOf(a.items[0], a.items[1].copy(x = 250f)))
        assertEquals(listOf(1 to 2), DesignAdapt.clashes(a, b)); assertEquals(emptyList(), DesignAdapt.clashes(b, b)); assertEquals(emptyList(), DesignAdapt.clashes(b, a))
        val x = DesignPage(1000, 1000, items = listOf(forma(1, 400f, 400f, 400f, 40f).copy(rotation = 45f), forma(2, 600f, 540f, 400f, 40f).copy(rotation = 45f))); assertEquals(listOf(1 to 2), DesignAdapt.clashes(x, x.copy(items = listOf(x.items[0], x.items[1].copy(y = 575f)))))
    }

    /** Una franja de lado a lado llega a los dos lados aunque vaya en un grupo o sobre un círculo enorme. */
    @Test fun unaFranjaSigueCruzandoElLienzo() {
        val grupo = DesignPage(1080, 1080, items = listOf(forma(1, 540f, 100f, 1080f, 200f).copy(group = 1), forma(2, 540f, 100f, 300f, 80f).copy(group = 1)))
        val circulo = DesignPage(1080, 1080, items = listOf(forma(3, 540f, 540f, 1500f, 1500f, DesignShape.ELLIPSE), forma(1, 540f, 400f, 1080f, 200f)))
        for (p in listOf(grupo, circulo)) { val i = DesignAdapt.page(p, 1920, 1080, DesignFit.SPREAD).item(1)!!; assertEquals(1920f, i.w, 0.5f); assertEquals(960f, i.x, 0.5f); assertEquals(200f, i.h, 0.5f) }
        val alta = DesignPage(1080, 1080, items = listOf(forma(1, 100f, 540f, 200f, 1080f).copy(group = 1), forma(2, 100f, 500f, 80f, 80f).copy(group = 1))); DesignAdapt.page(alta, 1080, 1920, DesignFit.SPREAD).item(1)!!.let { assertEquals(1920f, it.h, 0.5f); assertEquals(200f, it.w, 0.5f); assertEquals(100f, it.x, 0.5f) }
    }

    /** Un texto recién añadido lleva una caja mucho más ancha que sus letras: si las letras están en el círculo, va con él. */
    @Test fun lasLetrasDentroDeUnCirculoSeQuedanDentro() {
        val vacia = DesignPage(1080, 1080); val c = Designs.shape(vacia, DesignShape.ELLIPSE).copy(id = 1); val t = DesignDraw.fitted(Designs.text(vacia, "OFERTA").copy(id = 2), m)
        for (y in listOf(540f, 189f)) { val p = DesignPage(1080, 1080, items = listOf(c.copy(y = y), t.copy(y = y))); val l0 = DesignDraw.letters(p.item(2)!!, m)!!; assertTrue(t.w > c.w && l0.w < c.w, "${l0.w}")
            for (f in DesignFit.entries) for (s in Designs.sizes) { val q = DesignDraw.adapted(p, s.width, s.height, f, m); val i = q.item(1)!!; val l = DesignDraw.letters(q.item(2)!!, m)!!; assertEquals(i.y, l.y, 2f, "$f ${s.label} $y"); assertTrue(l.left >= i.x - i.w / 2 && l.right <= i.x + i.w / 2, "$f ${s.label}: ${l.w} en ${i.w}") } }
        assertEquals(null, DesignDraw.letters(c, m)); assertEquals(null, DesignDraw.letters(t.copy(rotation = 20f), m)); DesignDraw.letters(t.copy(align = com.allthis.ios.data.DesignAlign.LEFT), m)!!.let { assertEquals(t.x - t.w / 2, it.left, 2f); assertTrue(it.right < t.x) }
    }

    /** Lo que no puede encoger más se cuenta, para avisar. */
    @Test fun lasPiezasMinimasSeCuentan() {
        val p = DesignPage(2480, 3508, items = listOf(forma(1, 1000f, 1000f, 20f, 20f, DesignShape.ELLIPSE), forma(2, 1500f, 1000f, 300f, 300f), forma(3, 1200f, 2000f, 900f, 10f), forma(4, 1800f, 2500f, 16f, 16f)))
        assertEquals(2, DesignAdapt.stuck(p, DesignAdapt.page(p, 1004, 650, DesignFit.WHOLE))); assertEquals(0, DesignAdapt.stuck(p, DesignAdapt.page(p, 1240, 1754, DesignFit.WHOLE)))
    }

    /** «Tal cual»: una tira fina en un borde sigue fina y en su borde, con lo que lleva; una pieza gruesa sí llega hasta él. */
    @Test fun loFinoDeUnBordeNoEngorda() {
        val t = DesignItem(5, DesignKind.TEXT, 540f, 60f, 300f, 40f, text = "Hola", fontSize = 30f)
        val p = DesignPage(1080, 1080, items = listOf(forma(1, 540f, 1070f, 1080f, 20f), forma(2, 540f, 60f, 1080f, 120f), forma(3, 10f, 540f, 20f, 1080f), t))
        val q = DesignAdapt.page(p, 1080, 1920, DesignFit.WHOLE); fun i(n: Int) = q.item(n)!!
        assertEquals(20f, i(1).h, 0.5f); assertEquals(1910f, i(1).y, 0.5f); assertEquals(1080f, i(1).w, 0.5f); assertEquals(120f, i(2).h, 0.5f); assertEquals(60f, i(2).y, 0.5f); assertEquals(60f, i(5).y, 0.5f, "el texto va con su tira"); assertEquals(1920f, i(3).h, 0.5f); assertEquals(20f, i(3).w, 0.5f)
        val media = DesignPage(1080, 1080, items = listOf(forma(1, 540f, 270f, 1080f, 540f), forma(2, 540f, 810f, 1080f, 540f))); DesignAdapt.page(media, 1080, 1920, DesignFit.WHOLE).let { assertEquals(960f, it.item(1)!!.h, 0.5f); assertEquals(960f, it.item(2)!!.h, 0.5f) }
    }

    /** Una hilera de banderines sigue siendo una hilera, pegada arriba. */
    @Test fun unaFilaDeFigurasIgualesVaJunta() {
        val p = DesignPage(1000, 1000, items = (0..4).map { forma(it + 1, 100f + it * 200f, 60f, 200f, 120f, DesignShape.TRIANGLE) })
        for ((w, h) in listOf(1000 to 2000, 2000 to 1000)) { val l = DesignAdapt.page(p, w, h, DesignFit.WHOLE).items; l.zipWithNext { a, b -> assertEquals(200f, b.x - a.x, 0.5f, "$w × $h") }; assertEquals(w / 2f, l[2].x, 0.5f); l.forEach { assertEquals(60f, it.y, 0.5f) } }
    }

    /** Un círculo de fondo más grande que el lienzo no arranca de su borde ni la cabecera ni el pie, y su texto va con ellos. */
    @Test fun unFondoGrandeNoDespegaLosBordes() {
        val t = DesignItem(4, DesignKind.TEXT, 540f, 60f, 300f, 40f, text = "Hola", fontSize = 30f)
        val p = DesignPage(1080, 1080, items = listOf(forma(1, 540f, 540f, 1200f, 1200f, DesignShape.ELLIPSE), forma(2, 540f, 60f, 1080f, 120f), forma(3, 540f, 1050f, 1080f, 60f), t, forma(5, 270f, 600f, 540f, 300f)))
        val q = DesignAdapt.page(p, 1080, 1920, DesignFit.SPREAD); fun i(n: Int) = q.item(n)!!
        assertEquals(60f, i(2).y, 0.5f); assertEquals(1080f, i(2).w, 0.5f); assertEquals(1890f, i(3).y, 0.5f); assertEquals(60f, i(4).y, 0.5f); assertEquals(0f, DesignAdapt.page(p, 1920, 1080, DesignFit.SPREAD).item(5)!!.let { it.x - it.w / 2 }, 0.5f)
    }

    /** Una palabra que ya se partía no obliga a encoger la letra. */
    @Test fun unaPalabraYaPartidaNoEncogeLaLetra() {
        val t = DesignDraw.fitted(DesignItem(1, DesignKind.TEXT, 540f, 540f, 300f, 60f, text = "SUPERCALIFRAGILISTICO", fontSize = 86f), m); val lineas = DesignDraw.layout(t, m).lineCount; assertTrue(lineas > 1)
        val i = DesignDraw.adapted(DesignPage(1080, 1080, items = listOf(t)), 2160, 2160, DesignFit.WHOLE, m).item(1)!!; assertEquals(172f, i.fontSize, 2f); assertEquals(lineas, DesignDraw.layout(i, m).lineCount)
        // Una que cabía entera sigue entera.
        val u = DesignDraw.fitted(t.copy(w = 1000f, fontSize = 40f), m); DesignDraw.adapted(DesignPage(1080, 1080, items = listOf(u)), 500, 2000, DesignFit.SPREAD, m).item(1)!!.let { assertEquals(1, DesignDraw.layout(it, m).lineCount) }
    }

    /** Cientos de piezas intercaladas con un grupo: se coloca sin parar la pantalla. */
    @Test fun muchasPiezasNoTardan() {
        val l = (0 until 144).map { forma(it + 1, 40f + it % 12 * 85f, 30f + it / 12 * 85f, 60f, 30f) } + (0 until 144).map { forma(it + 200, 40f + it % 12 * 85f, 70f + it / 12 * 85f, 30f, 30f).copy(group = 1) }
        val p = DesignPage(1080, 1080, items = l); assertEquals(0, DesignAdapt.clashes(p, p).size); DesignAdapt.page(p, 1080, 1920, DesignFit.SPREAD)
        val t = System.nanoTime(); val q = DesignAdapt.page(p, 1080, 1920, DesignFit.SPREAD); val ms = (System.nanoTime() - t) / 1_000_000; println("288 PIEZAS: $ms ms"); assertEquals(0, DesignAdapt.clashes(p, q).size); assertTrue(ms < 1500, "$ms ms")
    }

    /** Hojas para mirarlas: cada plantilla, antes y en los otros tamaños. */
    @Test fun hojasParaMirar() {
        val dir = File("build/capturas-diseno").apply { mkdirs() }
        for (f in DesignFit.entries) DesignTemplates.all.chunked(8).forEachIndexed { n, l ->
            val w = 1700; val alto = 210; val im = java.awt.image.BufferedImage(w, alto * l.size, java.awt.image.BufferedImage.TYPE_INT_RGB); val g = im.createGraphics()
            l.forEachIndexed { y, t -> val p = DesignDraw.fitted(t.page(), m); var x = 5
                (listOf(p) + Designs.sizes.filter { it.width to it.height != p.width to p.height }.map { DesignDraw.adapted(p, it.width, it.height, f, m) }).forEach { q -> val k = minOf(200f / q.height, 250f / q.width); val b = DesignDraw.bitmap(q, (q.width * k).toInt(), (q.height * k).toInt(), true, { null }, m).toAwtImage(); g.drawImage(b, x, y * alto + 5, null); x += b.width + 8 } }
            ImageIO.write(im, "png", File(dir, "formato_${f}_$n.png"))
        }
    }
}
