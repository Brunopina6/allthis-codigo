package com.allthis.ios

import com.allthis.ios.data.PageBox
import com.allthis.ios.data.PageLine
import com.allthis.ios.data.PageSpots
import com.allthis.ios.data.PageZoom
import org.junit.Test
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Ampliar y mover una página: la cuenta, sin dibujar. */
class PageZoomTest {
    private fun bien(z: PageZoom, que: String) { assertTrue(z.scale in 1f..PageZoom.MOST, que); for ((at, view, size) in listOf(Triple(z.x, z.vw, z.width), Triple(z.y, z.vh, z.height))) if (size <= view + 0.01f) assertEquals((view - size) / 2, at, 0.05f, que) else assertTrue(at <= 0.05f && at + size >= view - 0.05f, "$que: queda hueco $at $size $view") }

    @Test fun enteraYCentrada() { val z = PageZoom.whole(300f, 600f, 1000f, 1000f); assertEquals(listOf(1f, 0f, 150f, 300f, 300f), listOf(z.scale, z.x, z.y, z.width, z.height)); PageZoom.whole(600f, 300f, 1000f, 1000f).let { assertEquals(150f to 0f, it.x to it.y) } }

    @Test fun elPuntoTocadoNoSeMueve() { val z = PageZoom.whole(400f, 400f, 800f, 800f); val a = z.zoom(2f, 100f, 300f)
        fun en(z: PageZoom) = (100f - z.x) / z.width to (300f - z.y) / z.height
        assertEquals(en(z).first, en(a).first, 0.001f); assertEquals(en(z).second, en(a).second, 0.001f); a.zoom(1f, dx = -30f, dy = 20f).let { assertEquals(a.x - 30f, it.x, 0.01f); assertEquals(a.y + 20f, it.y, 0.01f) }; assertEquals(z, a.zoom(0.0001f)); assertEquals(a, a.zoom(Float.NaN)); assertEquals(a, a.zoom(0f)); assertEquals(PageZoom.MOST, a.zoom(1000f).scale) }

    @Test fun elCambioAlCentro() {
        val z = PageZoom.whole(320f, 400f, 1240f, 1754f); val b = PageBox(0.5f, 0.6f, 0.2f, 0.02f); val s = z.show(b); assertEquals(4f, s.scale, 0.01f); assertEquals(160f, s.x + 0.6f * s.width, 0.5f); assertEquals(200f, s.y + 0.61f * s.height, 0.5f)
        // Uno ancho cabe entero; uno en la esquina no deja hueco; uno enorme se ve con la página entera.
        z.show(PageBox(0.05f, 0.5f, 0.9f, 0.02f)).let { assertTrue(it.x + 0.05f * it.width >= -0.5f && it.x + 0.95f * it.width <= 320.5f, "$it"); bien(it, "ancho") }; bien(z.show(PageBox(0f, 0f, 0.1f, 0.01f)), "esquina"); assertEquals(1f, z.show(PageBox(0f, 0f, 1f, 1f)).scale); bien(z.show(PageBox(0.5f, 0.5f, 0f, 0f)), "sin medidas")
    }

    @Test fun alGirarSigueEnElMismoSitio() { val z = PageZoom.whole(320f, 500f, 1240f, 1754f).show(PageBox(0.4f, 0.5f, 0.2f, 0.02f)); val g = z.resized(500f, 320f); assertEquals((160f - z.x) / z.width, (250f - g.x) / g.width, 0.01f); assertEquals((250f - z.y) / z.height, (160f - g.y) / g.height, 0.01f); assertEquals(z, z.resized(320f, 500f)); bien(g, "girado") }

    @Test fun nuncaDejaHueco() { val r = Random(5); repeat(300) { n -> var z = PageZoom.whole(200f + r.nextInt(600), 200f + r.nextInt(600), 100f + r.nextInt(2000), 100f + r.nextInt(2000)); repeat(20) { z = when (r.nextInt(3)) { 0 -> z.show(PageBox(r.nextFloat() * 0.9f, r.nextFloat() * 0.9f, r.nextFloat() * 0.1f, r.nextFloat() * 0.1f)); 1 -> z.resized(200f + r.nextInt(600), 200f + r.nextInt(600)); else -> z.zoom(0.5f + r.nextFloat() * 2, r.nextFloat() * 300, r.nextFloat() * 300, r.nextFloat() * 400 - 200, r.nextFloat() * 400 - 200) }; bien(z, "$n") } } }

    @Test fun loQueSePuedeMarcar() {
        val b = PageBox(0.1f, 0.2f, 0.3f, 0.02f); fun l(vararg p: PageBox, t: String = "x", rough: Boolean = false) = PageLine(t, p.firstOrNull(), parts = if (p.size > 1) p.toList() else emptyList(), rough = rough)
        PageSpots.of(listOf(l(b), l(b, b.copy(left = 0.6f)))).let { assertEquals(listOf(b, b.copy(left = 0.6f)), it.boxes); assertTrue(it.all && !it.rough) }; assertEquals(PageSpots(), PageSpots.of(emptyList()))
        // Una parte sin sitio; un renglón vacío no cuenta.
        PageSpots.of(listOf(l(b), l())).let { assertTrue(it.unplaced && !it.all && !it.hidden && it.boxes.size == 1) }; assertTrue(PageSpots.of(listOf(l(b), l(t = " "))).all); assertTrue(PageSpots.of(listOf(l())).let { it.unplaced && it.boxes.isEmpty() }); assertTrue(PageSpots.of(listOf(l(b, rough = true))).rough)
        // En el margen recortado, por los cuatro lados: no se marca y se dice.
        for (f in listOf(PageBox(-0.08f, 0.5f, 0.06f, 0.04f), PageBox(1.02f, 0.5f, 0.06f, 0.04f), PageBox(0.5f, -0.05f, 0.1f, 0.04f), PageBox(0.5f, 1.01f, 0.1f, 0.04f))) { PageSpots.of(listOf(l(f))).let { assertTrue(it.hidden && it.boxes.isEmpty() && !it.unplaced && !it.all, "$f") }; PageSpots.of(listOf(l(b), l(f))).let { assertTrue(it.hidden && it.boxes == listOf(b) && !it.all, "$f") } }
        // Al final de un renglón largo puede asomar justo el importe.
        for (f in listOf(PageBox(0.1f, 0.5f, 1.076f, 0.02f), PageBox(-0.03f, 0.5f, 0.9f, 0.02f), PageBox(0.1f, 0.99f, 0.5f, 0.02f), PageBox(0.1f, 0.89f, 0.5f, 0.14f), PageBox(0.02f, 0.35f, 0.015f, 0.8f))) PageSpots.of(listOf(l(f))).let { assertTrue(it.hidden && !it.all && it.boxes.size == 1, "$f") }
        PageSpots.of(listOf(l(b)), 1..2).let { assertTrue(!it.all && it.pages == 1..2) }; assertTrue(PageSpots.of(listOf(l(b)), 2..2).all); assertTrue(!PageSpots.of(listOf(l(b)), repeated = true).all); assertEquals(PageSpots(), PageSpots.of(emptyList(), 1..2))
        // A medias, se recorta y se dice; por un pelo, solo se recorta.
        PageSpots.of(listOf(l(PageBox(-0.1f, 0.5f, 0.2f, 0.04f)))).let { assertEquals(0f, it.boxes.single().left); assertEquals(0.1f, it.boxes.single().width, 0.001f); assertTrue(it.hidden) }; PageSpots.of(listOf(l(PageBox(0.8f, 0.98f, 0.203f, 0.021f)))).let { assertTrue(it.all && it.boxes.single().let { x -> x.left + x.width <= 1.0001f && x.top + x.height <= 1.0001f }) }
    }

    @Test fun loQueEnvuelve() { assertEquals(null, PageZoom.around(emptyList())); assertEquals(PageBox(0.1f, 0.2f, 0.5f, 0.3f), PageZoom.around(listOf(PageBox(0.1f, 0.4f, 0.1f, 0.1f), PageBox(0.5f, 0.2f, 0.1f, 0.1f)))!!.let { PageBox(it.left, it.top, (it.width * 100).toInt() / 100f + if (it.width * 100 % 1 > 0.5f) 0.01f else 0f, (it.height * 100).toInt() / 100f + if (it.height * 100 % 1 > 0.5f) 0.01f else 0f) }) }
}
