package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.Density
import com.allthis.ios.VideoFicticio.Companion.archivo
import com.allthis.ios.data.*
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Fotomontaje, bloque M5 en Vídeo: el historial de cada capa de encima, con su tiempo y su animación, y recuperar las quitadas. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class HistorialVideoTest {
    private val S = VideoTime.SECOND; private val f = VideoFicticio(); private lateinit var p: VideoProject; private val out = File("build/capturas-historial").apply { mkdirs() }
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-historial-video").toFile().path); VideoEngine.fake = f
        p = VideoProjects.create(listOf(archivo(10.0), archivo(6.0, tono = 0.1f)), "Ficticio", 1000).first.getOrThrow() }
    @After fun luego() { VideoShelf.heard(p.id); VideoEngine.fake = null }

    private val hoja get() = p.edit.sheet(VideoPlan.of(p.edit, p.sources)!!)
    private fun texto(id: Int, t: String) = DesignItem(id, DesignKind.TEXT, hoja.width / 2f, hoja.height / 2f, hoja.width * 0.6f, 90f, text = t, fontSize = 60f, color = 0xFFFFFFFF)
    private fun caja(id: Int) = DesignItem(id, DesignKind.SHAPE, hoja.width * 0.3f, hoja.height * 0.3f, 200f, 160f)
    /** Dos capas, desde el segundo [t]. */
    private fun base(t: Long = 2 * S) = p.edit.paged(hoja.copy(items = listOf(texto(1, "Hola"), caja(2))), t)
    private fun pasos(vararg e: VideoEdit) = VideoPast(e.toList(), e.last().sheet(VideoPlan.of(e.last(), p.sources)!!))
    private fun que(l: List<ItemStep>) = l.map { it.what }
    private fun VideoEdit.va(id: Int) = layers!!.span(id)!!.let { startOf(it) to endOf(it) }
    private fun VideoEdit.hoja() = sheet(VideoPlan.of(this, p.sources)!!)
    private val sube = MotionKind.entries.first()

    /** Cada capa, lo suyo: cómo es, cuándo se ve, cómo se mueve y por dónde pasa. */
    @Test fun cadaCosaConSuNombre() {
        val a = base(); val b = a.placeLayer(1, 5 * S); val c = b.animateLayer(1) { it.entering(sube) }; val d = c.animateLayer(1) { it.copy(keys = listOf(VideoKey(0), VideoKey(S, x = 0.2f))) }; val e = d.copy(layers = d.layers!!.copy(page = d.layers!!.page.edit(1) { it.copy(color = 0xFF00FF00) }))
        val h = pasos(p.edit, a, b, c, d, e); assertEquals(listOf("Color", VideoPast.KEYS, VideoPast.MOTION, VideoPast.TIME, ItemPast.ADDED), que(h.of(1))); assertEquals(listOf(ItemPast.ADDED), que(h.of(2)))
        val l = h.of(1); assertTrue(h.same(1, l[0]) && l.drop(1).none { h.same(1, it) }); assertEquals(2 * S to 5 * S, h.range(1, l[4])); assertEquals(5 * S to 8 * S, h.range(1, l[3]))
        // Volver deja el aspecto, el tiempo y la animación de entonces, y la otra no cambia.
        for ((n, era) in listOf(1 to d, 2 to c, 3 to b, 4 to a)) { val q = e.backLayer(e.hoja(), 1, l[n].item, h.time(l[n])); assertEquals(era.layers!!.span(1), q.layers!!.span(1), "$n"); assertEquals(era.layers!!.page.item(1)!!.color, q.layers!!.page.item(1)!!.color); assertEquals(e.layers!!.span(2), q.layers!!.span(2)); assertEquals(e.layers!!.page.item(2), q.layers!!.page.item(2)) }
        // Adelantar el principio corre los puntos para que sigan en su imagen: eso es el tiempo, no los puntos.
        assertEquals(listOf(VideoPast.TIME), que(pasos(d, d.trimLayer(1, true, 4 * S)).of(1)).dropLast(1))
    }

    /** Partir, mover o acelerar un trozo no es un cambio de la capa, y lo de antes vuelve a los trozos de ahora. */
    @Test fun losTrozosCambian() {
        val a = base(); val b = a.placeLayer(1, 8 * S); val c = b.split(5 * S) { f2(it) }!!; val d = c.move(0, 2); val h = pasos(a, b, c, d); val l = h.of(1); assertEquals(listOf(VideoPast.TIME, ItemPast.OLDEST), que(l))
        assertEquals(listOf(ItemPast.OLDEST), que(h.of(2))); val q = d.backLayer(d.hoja(), 1, l[1].item, h.time(l[1])); assertEquals(d.va(2), q.va(1), "va con la otra, que no se movió"); assertEquals(d.va(2), h.range(1, l[1]))
        val r = base(8 * S); val s = r.split(5 * S) { f2(it) }!!; val t = s.move(0, 2); assertEquals(listOf(ItemPast.OLDEST), que(pasos(r, s, t).of(1)))
    }
    private fun f2(file: String) = p.sources.first { it.file == file }.frame

    /** Si su trozo se quitó, vuelve todo menos cuándo se ve. */
    @Test fun elTrozoYaNoEsta() {
        val a = base(); val b = a.animateLayer(1) { it.entering(sube) }; val c = b.placeLayer(1, 12 * S).animateLayer(1) { VideoMotion() }; val d = c.remove(0); assertEquals(1, d.layers!!.page.items.size, "la otra se fue con el trozo"); val h = pasos(a, b, c, d)
        val l = h.of(1); assertEquals(VideoPast.TIME + ", " + VideoPast.MOTION, l[0].what); val t = h.time(l[1])!!; assertNull(t.now); assertNull(h.range(1, l[1])); assertTrue(!h.same(1, l[1])); val q = d.backLayer(d.hoja(), 1, l[1].item, t); assertEquals(d.va(1), q.va(1)); assertEquals(sube, q.layers!!.span(1)!!.motion!!.enter)
        // La que se fue con el trozo se puede recuperar: se ve desde la marca y dura lo mismo.
        val g = h.gone().single(); val (r, id) = d.bringLayer(d.hoja(), g, h.time(g), S)!!; assertEquals(S to 4 * S, r.va(id)); assertEquals(DesignKind.SHAPE, r.layers!!.page.item(id)!!.kind); assertEquals(d.layers!!.span(1), r.layers!!.span(1)); assertEquals(emptyList(), pasos(a, b, c, d, r).gone())
        assertEquals(listOf(ItemPast.BROUGHT, ItemPast.OLDEST), que(pasos(a, b, c, d, r).of(id)))
    }

    /** Quitada y recuperada: en su puesto, a su hora y con su animación, aunque fuera la única. */
    @Test fun quitadas() {
        val a = base().animateLayer(1) { it.entering(sube) }; val b = a.paged(a.layers!!.page.without(setOf(1)), 0); val h = pasos(a, b); val g = h.gone().single(); val (c, id) = b.bringLayer(b.hoja(), g, h.time(g), 9 * S)!!
        assertEquals(a.va(1), c.va(id)); assertEquals(sube, c.layers!!.span(id)!!.motion!!.enter); assertEquals(listOf(id, 2), c.layers!!.page.items.map { it.id })
        val z = a.paged(a.layers!!.page.without(setOf(1, 2)), 0); assertNull(z.layers); val k = pasos(a, z); assertEquals(2, k.gone().size); val (w, n) = z.bringLayer(z.hoja(), k.gone()[0], k.time(k.gone()[0]), 9 * S)!!; assertEquals(a.va(2), w.va(n)); assertEquals(1, w.layers!!.page.items.size)
        val lleno = a.paged(hoja.copy(items = List(VideoLayers.LIMIT) { caja(it + 1) }), 0); assertNull(lleno.bringLayer(lleno.hoja(), g, h.time(g), 0))
    }

    /** En un conjunto el tiempo es de todas: volver una no mueve a las demás. */
    @Test fun enUnConjunto() {
        val a = base(); val b = a.placeLayer(1, 5 * S).let { e -> e.paged(e.layers!!.page.edit(1) { it.copy(color = 5) }, 0) }; val c = b.paged(b.layers!!.page.copy(items = b.layers!!.page.items.map { it.copy(group = 1) }), 0); val h = pasos(a, b, c); assertTrue(h.together(1)); val l = h.of(1); assertEquals(listOf("Color", ItemPast.OLDEST), que(l)); assertNull(h.range(1, l[1]))
        val q = c.backLayer(c.hoja(), 1, l[1].item, h.time(l[1])); assertEquals(c.layers!!.spans, q.layers!!.spans); assertEquals(0xFFFFFFFF, q.layers!!.page.item(1)!!.color); assertEquals(1, q.layers!!.page.item(1)!!.group)
    }

    /** Con otro formato de vídeo, lo de antes vuelve como ha quedado todo lo demás. */
    @Test fun conOtroFormato() { val a = base(); val b = a.paged(a.layers!!.page.edit(1) { it.copy(color = 5) }, 0); val c = b.copy(shape = "9:16"); val h = pasos(a, b, c); val l = h.of(1); assertEquals(listOf("Color", ItemPast.OLDEST), que(l)); val ya = c.hoja().item(1)!!; assertEquals(ya.x, l[1].item.x, 0.01f); assertEquals(ya.w, l[1].item.w, 0.01f) }

    /** Cambiar un vídeo por otro no es un cambio de la capa: lo de antes vuelve como han quedado las demás, aunque el nuevo sea más largo o más corto. */
    @Test fun otroVideo() { for (d in listOf(20.0, 4.0)) { val otro = VideoSource("otro.mov", 1920, 1080, (d * S).toLong(), 30f); val a = base().animateLayer(1) { it.copy(keys = listOf(VideoKey(0), VideoKey(2 * S, x = 0.2f))) }; val b = a.paged(a.layers!!.page.edit(1) { it.copy(color = 5) }, 0); val sin = b.paged(b.layers!!.page.without(setOf(2)), 0); val c = sin.swapped(sin.clips[0].id, otro)!!
        val h = pasos(a, b, sin, c); val l = h.of(1); assertEquals(listOf("Color", ItemPast.OLDEST), que(l), "$d"); val q = c.backLayer(c.hoja(), 1, l[1].item, h.time(l[1])); assertEquals(c.layers!!.span(1), q.layers!!.span(1), "$d"); assertEquals(0xFFFFFFFF, q.layers!!.page.item(1)!!.color)
        val g = h.gone().single(); val (r, id) = c.bringLayer(c.hoja(), g, h.time(g), 9 * S)!!; assertEquals(a.swapped(a.clips[0].id, otro)!!.va(2), r.va(id), "$d") } }

    /** Recortar y acelerar: lo mismo. */
    @Test fun recortarYAcelerar() { val a = base(4 * S); val b = a.paged(a.layers!!.page.edit(1) { it.copy(color = 5) }, 0); val c = b.trim(0, 3 * S, 9 * S, p.sources[0]); val d = c.speed(0, 2f); val h = pasos(a, b, c, d); val l = h.of(1); assertEquals(listOf("Color", ItemPast.OLDEST), que(l)); assertEquals(d.layers!!.span(1), d.backLayer(d.hoja(), 1, l[1].item, h.time(l[1])).layers!!.span(1)) }

    /** Dos iguales en momentos distintos no se confunden, ni una nueva con la que se quitó. */
    @Test fun dosIgualesADistintaHora() {
        val a = base().let { it.paged(it.layers!!.page.copy(items = listOf(caja(1), caja(2))), 0) }.placeLayer(2, 9 * S); val b = a.paged(a.layers!!.page.without(setOf(1, 2)), 0); val h = pasos(a, b); assertEquals(setOf(2 * S to 5 * S, 9 * S to 12 * S), h.gone().map { h.range(it) }.toSet())
        val idas = h.gone(); for (g in idas) { val otra = idas.first { it !== g }; val (c, id) = b.bringLayer(b.hoja(), g, h.time(g), 0)!!; val k = pasos(a, b, c); assertEquals(h.range(g), c.va(id)); assertEquals(listOf(h.range(otra)), k.gone().map { k.range(it) }); assertEquals(h.range(g), k.range(id, k.of(id).last())) }
        val nueva = b.paged(b.hoja().copy(items = listOf(caja(1))), 6 * S); val n = pasos(a, b, nueva); assertEquals(2, n.gone().size); assertEquals(listOf(ItemPast.ADDED), que(n.of(1)))
    }

    /** Una que se ve en todo el vídeo no es de ningún trozo, aunque se quedara vacío. */
    @Test fun enTodoElVideo() { val a = base().wholeLayer(1); val b = a.remove(1).remove(0); assertTrue(b.clips.isEmpty()); val c = b.add(p.sources[1]); val h = pasos(a, b, c); val g = h.gone().first { it.item.kind == DesignKind.TEXT }; assertEquals(a.layers!!.span(1), h.time(g)!!.now); val (d, id) = c.bringLayer(c.hoja(), g, h.time(g), 4 * S)!!; assertEquals(0L to 6 * S, d.va(id)); assertEquals(VideoSpan.WHOLE, d.layers!!.span(id)!!.clip); assertNull(b.bringLayer(a.hoja(), g, h.time(g), 0)) }

    /** Cien pasos con las capas que caben: se mira al abrir el panel. */
    @Test fun cienPasos() { var e = p.edit.paged(hoja.copy(items = List(VideoLayers.LIMIT) { caja(it + 1) }), 0); val l = List(100) { n -> e = e.placeLayer(n % VideoLayers.LIMIT + 1, (n % 9) * S); if (n % 10 == 5) e = e.split((1 + n / 10) * S / 2) { f2(it) } ?: e; e }; val t = System.nanoTime(); val h = pasos(*l.toTypedArray()); repeat(VideoLayers.LIMIT) { n -> h.of(n + 1).forEach { s -> h.same(n + 1, s); h.range(n + 1, s) } }; h.gone(); val ms = (System.nanoTime() - t) / 1e6; println("HISTORIAL VIDEO $ms ms"); assertTrue(ms < 2_000, "$ms") }

    // ---- la pantalla

    private val g get() = VideoProjects.load(p.id).project!!
    private fun ver(w: Int = 390, alto: Int = 844, letra: Float = 1f, px: Float = 1f, block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) {
        val store = Store().apply { update { it.copy(themeKey = "sage", animationsOn = false) } }; setContent { EnHiloInterfaz { AllThisIosApp(store, Screen.VideoProject(p.id)) } }; waitForIdle(); waitUntil(timeoutMillis = 15_000) { hay("video-linea") }; block() }
    private fun SkikoComposeUiTest.hay(t: String) = onAllNodesWithTag(t).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.toca(t: String) { onNodeWithTag(t).let { n -> runCatching { n.performScrollTo() }; n.performClick() }; waitForIdle() }
    private fun SkikoComposeUiTest.hasta(que: () -> Boolean) { waitUntil(timeoutMillis = 15_000) { waitForIdle(); que() } }
    private fun SkikoComposeUiTest.dice(t: String) = onNodeWithTag(t).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()
    private fun SkikoComposeUiTest.oye(t: String) = onNodeWithTag(t).fetchSemanticsNode().config[SemanticsProperties.ContentDescription].joinToString()
    private fun pon(vararg e: VideoEdit) { VideoProjects.save(p.copy(history = e.fold(p.history) { h, x -> h.push(x) })).getOrThrow() }
    private fun SkikoComposeUiTest.saca(n: String) { if (System.getenv("SIN_CAPTURAS") == null) File(out, "$n.png").writeBytes(Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
    private fun SkikoComposeUiTest.marca(t: Long) { onNodeWithTag("video-linea").performSemanticsAction(SemanticsActions.SetProgress) { it(t.toFloat()) }; waitForIdle() }

    @Test fun volverYDeshacer() { val a = base(); val b = a.placeLayer(1, 5 * S); val c = b.paged(b.layers!!.page.edit(1) { it.copy(color = 0xFFD02020) }, 0); pon(a, b, c)
        ver { marca(6 * S); toca("editor-grupo-encima"); toca("video-capa-1"); toca("diseno-h-past"); assertTrue("Toca un paso" in dice("diseno-pasado-que")); assertTrue("Cuándo se ve" in oye("diseno-pasado-1") && "De 5 segundos a 8 segundos" in oye("diseno-pasado-1"), oye("diseno-pasado-1"))
            toca("diseno-pasado-2"); assertEquals(a.va(1), g.edit.va(1)); assertEquals(0xFFFFFFFF, g.edit.layers!!.page.item(1)!!.color); assertEquals(c.layers!!.page.item(2), g.edit.layers!!.page.item(2)); hasta { "Hecho." in dice("diseno-pasado-que") }; assertEquals(c.clips, g.edit.clips)
            toca("editor-deshacer"); assertEquals(c, g.edit); hasta { "Hecho" !in dice("diseno-pasado-que") } } }

    @Test fun recuperarEnLaPantalla() { val a = base(); val b = a.paged(a.layers!!.page.without(setOf(1, 2)), 0); pon(a, b)
        ver { toca("editor-grupo-encima"); toca("editor-grupo-capas"); hasta { hay("diseno-quitada-0") && hay("diseno-quitada-1") }; assertTrue("De 2 segundos a 5 segundos" in oye("diseno-quitada-1")); toca("diseno-quitada-1"); hasta { g.edit.layers?.page?.items?.size == 1 }; val i = g.edit.layers!!.page.items.single(); assertEquals("Hola", i.text); assertEquals(a.va(1), g.edit.va(i.id)); hasta { hay("diseno-quitadas-hecho") }; assertTrue("recuperado" in dice("diseno-quitadas-hecho"))
            toca("editor-deshacer"); assertNull(g.edit.layers) }
        // Con el trozo quitado, lo dice.
        pon(a, a.remove(0)); ver { toca("editor-grupo-encima"); toca("editor-grupo-capas"); toca("diseno-quitada-0"); hasta { hay("diseno-quitadas-hecho") }; assertTrue("desde la marca" in dice("diseno-quitadas-hecho")); assertEquals(1, g.edit.layers!!.page.items.size) } }

    /** Sin nada encima ni quitado no se ofrece. */
    @Test fun sinNada() = ver { toca("editor-grupo-encima"); assertTrue(!hay("editor-grupo-capas")) }

    @Test fun seVeEntero() { val a = base(); val b = a.placeLayer(1, 5 * S).animateLayer(1) { it.entering(sube) }; val c = b.paged(b.layers!!.page.edit(1) { it.copy(color = 0xFFD02020, text = "Un texto bastante largo para el vídeo") }, 0); val d = c.paged(c.layers!!.page.without(setOf(2)), 0); pon(a, b, c, d)
        for ((w, alto) in listOf(320 to 568, 430 to 932)) for (l in listOf(1f, 2f)) ver(w, alto, l, 2f) { val n = "${w}_${(l * 100).toInt()}"; marca(6 * S); toca("editor-grupo-encima"); toca("video-capa-1"); toca("diseno-h-past"); for (k in 0..2) { onNodeWithTag("diseno-pasado-$k").performScrollTo(); assertTrue(onNodeWithTag("diseno-pasado-$k").fetchSemanticsNode().size.height >= 96, "$n $k") }; onNodeWithTag("diseno-pasado-1").performScrollTo(); waitForIdle(); saca("video_pasado_$n")
            toca("editor-listo"); toca("editor-grupo-capas"); onNodeWithTag("diseno-quitada-0").performScrollTo(); waitForIdle(); saca("video_quitadas_$n") } }
}
