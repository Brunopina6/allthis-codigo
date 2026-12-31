package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.Density
import com.allthis.ios.VideoFicticio.Companion.S
import com.allthis.ios.VideoFicticio.Companion.archivo
import com.allthis.ios.data.*
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Before
import org.junit.Test

/** Puntos clave: el camino de una capa por el vídeo, con el dedo o con los mandos. Lo que mueve Core Image lo prueba el iPhone simulado («animaciones» de VideoCases). */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class PuntosClaveTest {
    private val f = VideoFicticio(); private lateinit var p: VideoProject; private val out = File("build/capturas-editor").apply { mkdirs() }
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-puntos").toFile().path); VideoEngine.fake = f; p = VideoProjects.create(listOf(archivo(10.0), archivo(6.0, tono = 0.1f)), "Ficticio", 1000).first.getOrThrow() }
    @After fun luego() { VideoEngine.fake = null }
    private val g get() = VideoProjects.load(p.id).project!!.edit
    private val marco = S / 30; private val caja = DesignBox(800f, 400f, 1200f, 600f)
    private fun forma(id: Int, grupo: Int = 0, x: Float = 500f, y: Float = 500f) = DesignItem(id, DesignKind.SHAPE, x, y, 200f, 200f, group = grupo)
    private fun VideoEdit.pon(vararg l: DesignItem, t: Long = S) = paged(DesignPage(2048, 1152, background = null, items = layers?.page?.items.orEmpty() + l), t)
    private val camino = listOf(VideoKey(S / 2, x = -0.2f), VideoKey(S, x = 0.2f, size = 2f, angle = 90f, alpha = 0.5f))
    private fun casi(a: VideoKey, b: VideoKey, d: Float = 0.002f) { assertEquals(a.x, b.x, d, "$a $b"); assertEquals(a.y, b.y, d, "$a $b"); assertEquals(a.size, b.size, d * 2, "$a $b"); assertEquals(a.angle, b.angle, d * 100, "$a $b") }

    /** Pasa justo por cada punto; antes y después se queda, y entre medias va sin saltos ni pasarse. */
    @Test fun elCamino() { for (k in KeyPace.entries) { val l = camino.map { it.copy(pace = k) }; assertEquals(-0.2f, l.keyAt(0)!!.x); assertEquals(l[0], l.keyAt(S / 2)); assertEquals(l[1], l.keyAt(S)); assertEquals(l[1].copy(at = 9 * S), l.keyAt(9 * S))
            val x = (S / 2..S step marco).map { l.keyAt(it)!!.x }; assertEquals(x.sorted(), x, "$k"); assertTrue(x.all { it in -0.2f..0.2f }); if (k == KeyPace.JUMP) assertEquals(setOf(-0.2f, 0.2f), x.toSet()) else assertTrue(x.zipWithNext { a, b -> b - a }.max() < 0.09f, "$k $x") }
        assertEquals(1f, listOf(VideoKey(0, size = 0.5f, pace = KeyPace.EVEN), VideoKey(S, size = 2f)).keyAt(S / 2)!!.size, 0.001f); assertNull(emptyList<VideoKey>().keyAt(0)) }

    @Test fun ponerCambiarYQuitar() { var m = VideoMotion().keyed(VideoKey(S), marco).keyed(VideoKey(0), marco); assertEquals(listOf(0L, S), m.keys.map { it.at }); m = m.keyed(VideoKey(S + marco / 3, x = 1f), marco); assertEquals(listOf(VideoKey(0), VideoKey(S, x = 1f)), m.keys, "en el mismo fotograma se cambia"); assertEquals(listOf(0L), m.unkeyed(S, marco).keys.map { it.at }); assertEquals(m, m.unkeyed(S / 2, marco)); assertNull(VideoMotion().keyed(VideoKey(0), marco).unkeyed(0, marco).clamped())
        val lleno = VideoMotion(keys = List(VideoKey.MOST) { VideoKey(it * S) }); assertEquals(lleno, lleno.keyed(VideoKey(S / 2), marco)); assertEquals(1f, lleno.keyed(VideoKey(S, x = 1f), marco).keys[1].x)
        assertEquals(VideoKey(0, 2f, 0f, 0.1f, 720f, 0f), VideoKey(0, 9f, Float.NaN, 0f, 9999f, -1f).clamped()) }

    /** Se suma a la entrada y a lo que hace; quieta y en su sitio, no cuenta como que se mueve. */
    @Test fun conLasDemas() { val m = VideoMotion(MotionKind.FADE, S / 2, keys = camino); val w = m.step(S / 4, 3 * S, marco, caja, 2000, 1000).whole; assertTrue(w.alpha in 0.4f..0.6f); assertEquals(-400f, w.dx, 0.1f)
        // Al entrar desde un lado sale de fuera de la imagen, aunque sus puntos la lleven a otro sitio y la agranden.
        for (k in listOf(MotionKind.LEFT, MotionKind.RIGHT)) { val q = VideoMotion(k, S, keys = listOf(VideoKey(0, x = 0.3f, size = 3f, angle = 45f))); val s = q.step(0, 3 * S, 2, caja, 2000, 1000).whole; val ancho = (400 + 200) * 0.7072f * 3 / 2; val x = 1000 + s.dx; assertTrue(if (k == MotionKind.LEFT) x + ancho < 60 else x - ancho > 1940, "$k $x $ancho") }
        val quieta = VideoMotion(keys = listOf(VideoKey(0), VideoKey(S))); assertTrue((0 until 3 * S step marco).none { quieta.moves(it, 3 * S, marco) })
        val ida = VideoMotion(keys = listOf(VideoKey(S / 2), VideoKey(S, x = 0.5f), VideoKey(3 * S / 2)));
        fun va(t: Long) = ida.moves(t, 3 * S, marco)
        assertTrue(!va(S / 2) && va(S / 2 + marco) && va(S) && va(3 * S / 2 - marco) && !va(3 * S / 2))
        val e = p.edit.pon(forma(1)).animateLayer(1) { ida }; val l = VideoPlan.of(e, p.sources)!!.shots; val lleva = l.filter { 1 in it.moving }.single(); assertTrue(lleva.start in 3 * S / 2..3 * S / 2 + marco, "${l.map { it.start }}"); assertEquals(l.sumOf { it.length }, 16 * S) 
        // En cada fotograma, o va en su tramo o está como se puso.
        val o = VideoPlan.of(e, p.sources)!!.over.single(); for (t in o.start until o.start + o.length step marco) { val en = l.last { it.start <= t }; assertTrue(1 in en.moving || o.step(t, marco)!!.whole == LayerPose.REST, "$t") } }

    /** Al moverla, sus puntos van con ella; al recortarla por delante, siguen en la misma imagen. */
    @Test fun vaConSuCapa() { val e = p.edit.pon(forma(1)).animateLayer(1) { VideoMotion(keys = camino) }
        fun VideoEdit.en(t: Long) = motionOf(1)!!.keys.keyAt(t - startOf(layers!!.span(1)!!))!!.copy(at = 0)
        val antes = (2 * S until 3 * S step marco * 5).map { e.en(it) }; val r = e.trimLayer(1, true, S + S / 2 + marco * 3); (2 * S until 3 * S step marco * 5).zip(antes).forEach { (t, k) -> casi(k, r.en(t)) }; assertTrue(r.motionOf(1)!!.keys[0].at < 0); casi(e.en(S + S / 2), r.trimLayer(1, true, S).en(S + S / 2))
        assertEquals(camino, e.placeLayer(1, 4 * S).motionOf(1)!!.keys); assertEquals(camino, e.trimLayer(1, false, 2 * S).motionOf(1)!!.keys); assertEquals(listOf(camino, camino), e.duplicateLayers(e.layers!!.page, setOf(1)).first.layers!!.spans.map { it.motion!!.keys })
        // «Igual en todo» copia la animación, no el camino.
        val dos = e.pon(forma(2)).animateLayer(1) { it.entering(MotionKind.POP) }; val q = dos.motionAll(1); assertEquals(MotionKind.POP, q.motionOf(2)!!.enter); assertTrue(q.motionOf(2)!!.keys.isEmpty()); assertEquals(camino, q.motionOf(1)!!.keys); assertEquals(camino, dos.motionAll(2).motionOf(1)!!.keys) }

    /** Ver la capa en su punto y cogerla ahí es lo mismo que dibujarla movida, y soltarla sin mover no cambia el punto. */
    /** Una foto con una esquina muy sacada: lo que se ve no está centrado en su marco. */
    private fun inclinada(id: Int, grupo: Int = 0) = DesignItem(id, DesignKind.IMAGE, 500f, 500f, 200f, 200f, rotation = 20f, group = grupo, file = "a.png", fileW = 400, fileH = 400).pulled(1, 120f, -60f).also { assertTrue(it.tilt != null && kotlin.math.abs(it.sight.x) > 20f) }
    @Test fun verlaYCogerla() { for (l in listOf(listOf(forma(1).copy(rotation = 30f)), listOf(forma(1, 5), forma(2, 5, 900f, 700f)), listOf(inclinada(1)), listOf(inclinada(1, 5), forma(2, 5, 900f, 700f)))) { val base = DesignPage(2048, 1152, background = null, items = l); val ids = l.map { it.id }.toSet()
        for (k in listOf(VideoKey(0), VideoKey(0, 0.1f, -0.2f, 1.5f, 40f, 0.5f), VideoKey(0, -0.3f, 0.1f, 0.5f, -200f), VideoKey(0, size = 2f, angle = 400f))) { val q = base.posed(ids, k); val b = base.boxOf(1); val s = k.pose(2048, 1152)
            for (i in q.items) { val o = base.item(i.id)!!; val r = s.angle * Math.PI / 180; val dx = (o.x - b.x) * s.sx; val dy = (o.y - b.y) * s.sy; assertEquals(b.x + s.dx + dx * kotlin.math.cos(r) - dy * kotlin.math.sin(r), i.x.toDouble(), 0.5); assertEquals(b.y + s.dy + dx * kotlin.math.sin(r) + dy * kotlin.math.cos(r), i.y.toDouble(), 0.5); assertEquals(o.w * s.sx, i.w, 0.5f); casi(k, base.keyFrom(ids, i, k)!!) } } }
        val fija = DesignPage(2048, 1152, background = null, items = listOf(forma(1).copy(locked = true))); assertTrue(fija.posed(setOf(1), camino[0]).item(1)!!.let { it.locked && it.x < 200f }); assertNull(fija.keyFrom(setOf(1), forma(3), camino[0])) }

    @Test fun seGuardaYSeAbre() { val e = p.edit.pon(forma(1)).animateLayer(1) { VideoMotion(keys = camino.map { it.copy(pace = KeyPace.BRAKE) }) }; val json = File(VideoProjects.dir(p.id), "proyecto.json"); VideoProjects.save(p.copy(history = p.history.push(e))).getOrThrow(); assertTrue("\"version\":12" in json.readText()); assertEquals(e, g)
        VideoProjects.save(p.copy(history = p.history.push(p.edit.pon(forma(1)).animateLayer(1) { VideoMotion(MotionKind.POP) }))).getOrThrow(); assertTrue("\"version\":11" in json.readText() && "keys" !in json.readText()) }

    /** Lo que se amplía se dibuja a esa medida, sin pasar de la memoria que hay. */
    @Test fun ampliadaNoSaleBorrosa() { fun pieza(k: Float, w: Float): VideoPiece { val e = p.edit.pon(forma(1).copy(x = 1024f, y = 576f, w = w, h = w / 2)).animateLayer(1) { VideoMotion(keys = listOf(VideoKey(0), VideoKey(S, size = k))) }; val plan = VideoPlan.of(e, p.sources)!!
            return kotlinx.coroutines.runBlocking { com.allthis.ios.ui.VideoLayerInk(androidx.compose.ui.text.font.createFontFamilyResolver()).ready(p.id, e.layers!!.page, 3840, 2160, plan.shots.map { it.ids }.distinct(), null, plan.shots.map { it.moving }, e.swollen) }.first!!.loose(1, 3840, 2160, null)!! }
        assertEquals(1f, pieza(0.5f, 200f).scale); assertEquals(0.5f, pieza(2f, 200f).scale, 0.001f); assertEquals(1 / 3f, pieza(5f, 200f).scale, 0.001f); val x = pieza(5f, 2000f); assertTrue(x.stamps[0].w * x.stamps[0].h.toLong() < 26_000_000, "${x.stamps[0].w}×${x.stamps[0].h}"); assertEquals(1920f, x.x, 2f); assertEquals(200 * 1.875, pieza(2f, 200f).let { it.stamps[0].w * it.scale * 1.0 }, 3.0) }

    // --- La pantalla ---
    private fun en(w: Int = 390, alto: Int = 844, letra: Float = 1f, px: Float = 1f, block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) {
        val store = Store(); setContent { EnHiloInterfaz { AllThisIosApp(store, Screen.VideoProject(p.id)) } }; waitForIdle(); block() }
    private fun SkikoComposeUiTest.hay(t: String) = onAllNodesWithTag(t).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.lleva(tag: String): SemanticsNodeInteraction { acercaA(tag); val n = onNodeWithTag(tag)
        if (hay("editor-panel")) { val panel = onNodeWithTag("editor-panel"); val c = panel.fetchSemanticsNode().boundsInRoot; val s = n.fetchSemanticsNode(); val y = s.positionInRoot.y; val d = if (y < c.top) y - c.top else (y + s.size.height - c.bottom).coerceAtLeast(0f); if (d != 0f) runCatching { panel.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, d) } }; waitForIdle() }
        runCatching { n.performScrollTo() }; waitForIdle(); return n }
    private fun SkikoComposeUiTest.toca(t: String) { if (t.startsWith("editor-des") || t.startsWith("editor-re")) onNodeWithTag(t).performClick() else lleva(t).performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.va(t: Long) { onNodeWithTag("video-linea").performSemanticsAction(SemanticsActions.SetProgress) { it(t.toFloat()) }; waitForIdle() }
    private fun SkikoComposeUiTest.pon(t: String, v: Float) { lleva(t).performSemanticsAction(SemanticsActions.SetProgress) { it(v) }; waitForIdle() }
    private fun SkikoComposeUiTest.dice(t: String) = onNodeWithTag(t).fetchSemanticsNode().config.let { c -> (c.getOrNull(SemanticsProperties.ContentDescription).orEmpty() + c.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }).joinToString() }
    private fun SkikoComposeUiTest.puede(t: String) = SemanticsProperties.Disabled !in onNodeWithTag(t).fetchSemanticsNode().config
    private fun SkikoComposeUiTest.suena(t: Long) { runOnIdle { f.t.time(t) }; waitForIdle() }
    private fun SkikoComposeUiTest.escribe(t: String) { toca("editor-grupo-texto"); onNodeWithTag("diseno-escribir").performTextInput(t); toca("diseno-escribir-ok") }
    /** Cuántos puntos claros hay sobre el vídeo: el texto. */
    private fun SkikoComposeUiTest.tinta(): Int { val n = onNodeWithTag(if (hay("video-capas-lienzo")) "video-capas-lienzo" else "video-capas-dibujo").fetchSemanticsNode().boundsInRoot; val b = captureToImage().asSkiaBitmap(); var c = 0; for (y in n.top.toInt() until n.bottom.toInt()) for (x in n.left.toInt() until n.right.toInt()) if (b.getColor(x, y).let { ((it shr 16) and 255) > 235 && ((it shr 8) and 255) > 235 && (it and 255) > 235 }) c++; return c }


    /** Con el dedo: un punto aquí, el vídeo a otro momento, y al arrastrar queda otro. Un arrastre, un paso. */
    @Test fun conElDedo() = en { va(4 * S); escribe("Hola"); toca("capa-animacion"); toca("animacion-keys"); assertTrue(!hay("animacion-ver") && !hay("punto-1")); toca("punto-poner"); assertEquals(listOf(VideoKey(0)), g.motionOf(1)!!.keys); val sitio = g.layers!!.page.item(1)!!
        va(5 * S); assertTrue("Entre puntos" in dice("punto-nota")); fun arrastra(dx: Float, dy: Float) { onNodeWithTag("video-capas-lienzo").performTouchInput { down(center); moveBy(Offset(dx / 2, dy / 2)); moveBy(Offset(dx / 2, dy / 2)); up() }; waitForIdle() }
        arrastra(60f, 30f); val k = g.motionOf(1)!!.keys; assertEquals(2, k.size, "$k"); assertEquals(S, k[1].at); assertTrue(k[1].x > 0.08f && k[1].y > 0.05f, "$k"); assertEquals(sitio, g.layers!!.page.item(1), "la capa sigue donde se puso"); assertTrue(hay("animacion-ver"))
        // Otra vez, desde donde está ahora.
        val n = onNodeWithTag("video-capas-lienzo").fetchSemanticsNode().size; onNodeWithTag("video-capas-lienzo").performTouchInput { down(center + Offset(50f, 25f)); moveBy(Offset(-40f, 0f)); moveBy(Offset(-40f, 0f)); up() }; waitForIdle(); val q = g.motionOf(1)!!.keys; assertEquals(2, q.size); assertTrue(q[1].x < k[1].x - 0.1f, "$k $q $n")
        toca("editor-deshacer"); assertEquals(k, g.motionOf(1)!!.keys); toca("editor-deshacer"); assertEquals(1, g.motionOf(1)!!.keys.size); toca("editor-rehacer"); assertEquals(k, g.motionOf(1)!!.keys) }

    /** Lo mismo con los mandos, sin arrastrar; se ve, y al exportar va el camino. */
    @Test fun conLosMandos() = en { va(4 * S); escribe("Hola"); toca("capa-animacion"); toca("animacion-keys"); toca("punto-poner"); va(5 * S); pon("punto-tamano", 200f); pon("punto-giro", 90f); pon("punto-opacidad", 50f); pon("punto-x", 25f); pon("punto-y", -10f)
        assertEquals(listOf(VideoKey(0), VideoKey(S, 0.25f, -0.1f, 2f, 90f, 0.5f)), g.motionOf(1)!!.keys); toca("punto-1"); assertEquals(4 * S, f.t.sitios.last()); toca("punto-rush"); assertEquals(KeyPace.RUSH, g.motionOf(1)!!.keys[0].pace); toca("animacion-ver"); assertTrue(f.t.suena); toca("animacion-ver"); assertTrue(!f.t.suena)
        toca("editor-listo"); while (hay("editor-atras")) toca("editor-atras"); toca("editor-grupo-exportar"); toca("editor-a-fotos"); waitUntil(timeoutMillis = 20_000) { f.exportados.isNotEmpty() }; assertEquals(2, f.exportados.last().over.single().move!!.motion.keys.size) }

    /** Vale todo el recorrido del dedo, no solo su primer movimiento; en el vídeo y en los mandos. Y un gesto, un paso. */
    @Test fun todoElRecorridoDelDedo() = en { va(4 * S); escribe("Hola"); toca("capa-animacion"); toca("animacion-keys"); toca("punto-poner"); va(5 * S)
        val ancho = g.layers!!.page.width
        fun lleva(pasos: Int): VideoKey { onNodeWithTag("video-capas-lienzo").performTouchInput { down(center); repeat(pasos) { moveBy(Offset(96f / pasos, 48f / pasos)) }; up() }; waitForIdle(); val k = g.motionOf(1)!!.keys; assertEquals(2, k.size); toca("editor-deshacer"); assertEquals(1, g.motionOf(1)!!.keys.size, "un arrastre, un paso"); return k[1] }
        val uno = lleva(1); val doce = lleva(12); println("recorrido: $uno $doce de $ancho"); assertEquals(uno.x, doce.x, 0.02f); assertEquals(uno.y, doce.y, 0.02f); assertTrue(doce.x > 0.2f, "$doce")
        val antes = g; lleva("punto-opacidad").performTouchInput { down(centerRight - Offset(12f, 0f)); repeat(10) { moveBy(Offset(-(width - 24f) * 0.075f, 0f)) }; up() }; waitForIdle()
        assertEquals(0.25f, g.motionOf(1)!!.keys[1].alpha, 0.08f); toca("editor-deshacer"); assertEquals(antes, g) }

    /** Con media imagen de diferencia, un punto sigue teniendo su fotograma, y solo uno: su botón lleva a él y se puede quitar. */
    @Test fun cadaPuntoTieneSuFotograma() { for (f in listOf(4000L, 8000L, 8008L, 10010L)) for (d in -3 * f..3 * f step f / 8 - 1) { val l = listOf(VideoKey(d)); val n = keySpot(d, f); assertTrue(kotlin.math.abs(n - d) * 2 <= f); assertEquals(1, (-5 * f..5 * f step f).count { l.keyOn(it, f) != null }, "$d de $f"); assertEquals(l[0], l.keyOn(n, f)); assertTrue(VideoMotion(keys = l).unkeyed(n, f).keys.isEmpty()) }
        // Dos en el mismo: el más cercano.
        assertEquals(10L, listOf(VideoKey(-900), VideoKey(10)).keyOn(0, 8000)!!.at) }

    @Test fun elBotonLlevaASuPunto() { for (at in listOf(S + marco / 2, S - marco / 2, S + marco / 2 - 1, S + 3)) { p = p.copy(history = VideoHistory(listOf(p.edit.copy(layers = null).pon(forma(1), t = 4 * S).animateLayer(1) { VideoMotion(keys = listOf(VideoKey(0), VideoKey(at, x = 0.2f))) }))); VideoProjects.save(p).getOrThrow()
        run { val desk = com.allthis.ios.ui.VideoDesk(p, null); desk.toKey(1, desk.keysSeen(1)[1]); val k = desk.keyNow(1)!!; assertNotNull(desk.edit.motionOf(1)!!.keys.keyOn(k.at, desk.frame), "$at"); assertEquals(0.2f, k.x); desk.unplace(1); assertEquals(1, desk.edit.motionOf(1)!!.keys.size, "$at") } } }

    /** Fuera de «Puntos», lo que sus puntos llevan a otro sitio se coge donde se ve y no salta: al arrastrarlo queda un punto ahí. Lo que hay donde se puso, no lo coge. */
    @Test fun seCogeDondeSeVe() { val e = p.edit.copy(layers = null).pon(forma(1, 0, 500f, 400f).copy(color = 0xFFFF00FF), forma(2, 0, 500f, 900f), t = 4 * S).animateLayer(1) { VideoMotion(keys = listOf(VideoKey(0, x = 0.4f), VideoKey(S, x = 0.4f))) }; p = p.copy(history = VideoHistory(listOf(e))); VideoProjects.save(p).getOrThrow()
        en { va(4 * S + S / 2); val hoja = g.layers!!.page; val ancho = onNodeWithTag("video-capas-lienzo").fetchSemanticsNode().boundsInRoot
            fun centro(): Offset { waitForIdle(); val b = captureToImage().asSkiaBitmap(); var x = 0L; var y = 0L; var n = 0; for (j in 0 until b.height / 2) for (i in 0 until b.width) if (b.getColor(i, j) and 0xFFFFFF == 0xFF00FF) { x += i; y += j; n++ }; assertTrue(n > 20, "$n"); return Offset(x / n.toFloat(), y / n.toFloat()) }
            fun da(o: Offset, d: Offset = Offset.Zero) { val c = onNodeWithTag("video-capas-lienzo").fetchSemanticsNode().boundsInRoot; onNodeWithTag("video-capas-lienzo").performTouchInput { down(o - c.topLeft); if (d != Offset.Zero) repeat(6) { moveBy(d / 6f) }; up() }; mainClock.advanceTimeBy(1000); waitForIdle() }
            val a = centro(); da(a, Offset(-60f, 24f)); val b = centro(); assertTrue((b - a - Offset(-60f, 24f)).getDistance() < 8f, "$a $b $ancho"); assertEquals(hoja, g.layers!!.page, "lo demás, igual"); assertEquals(listOf(0L, S / 2, S), g.motionOf(1)!!.keys.map { it.at }); assertTrue(hay("capa-animacion"))
            // Ya elegida, sigue donde estaba al ir a otro momento.
            va(4 * S); assertTrue((centro() - a).getDistance() < 2f, "$a ${centro()}"); toca("editor-deshacer"); assertEquals(2, g.motionOf(1)!!.keys.size) } }

    /** De un conjunto con puntos se elige solo una parte: la otra se queda donde estaba, no se mueve dos veces. */
    @Test fun unaParteDelConjunto() { val e = p.edit.copy(layers = null).pon(forma(1, 5, 700f, 400f).copy(color = 0xFFFF00FF), forma(2, 5, 1100f, 400f).copy(color = 0xFF00FFFF), t = 4 * S).animateLayer(1) { VideoMotion(keys = listOf(VideoKey(0, y = 0.2f))) }; p = p.copy(history = VideoHistory(listOf(e))); VideoProjects.save(p).getOrThrow()
        en { va(4 * S + marco); fun centro(c: Int): Offset { waitForIdle(); val b = captureToImage().asSkiaBitmap(); var x = 0L; var y = 0L; var n = 0; for (j in 0 until b.height / 2) for (i in 0 until b.width) if (b.getColor(i, j) and 0xFFFFFF == c) { x += i; y += j; n++ }; assertTrue(n > 20, "$n"); return Offset(x / n.toFloat(), y / n.toFloat()) }
            fun da(o: Offset) { val c = onNodeWithTag("video-capas-lienzo").fetchSemanticsNode().boundsInRoot; onNodeWithTag("video-capas-lienzo").performTouchInput { down(o - c.topLeft); up() }; mainClock.advanceTimeBy(1000); waitForIdle() }
            val a = centro(0xFF00FF); val b = centro(0x00FFFF); da(a); toca("capa-animacion"); toca("animacion-keys"); val a2 = centro(0xFF00FF); val b2 = centro(0x00FFFF); da(a2); val b3 = centro(0x00FFFF); println("conjunto: $a $b · $a2 $b2 · $b3"); assertTrue((b3 - b2).getDistance() < 2f, "$b2 $b3") } }

    /** «Todo el vídeo» no mueve el camino de sitio, y juntar capas conserva los puntos en su imagen. */
    @Test fun elCaminoNoSeMueveSolo() { val e = p.edit.pon(forma(1), t = 4 * S).animateLayer(1) { VideoMotion(keys = camino) }
        fun VideoEdit.en(id: Int, t: Long) = motionOf(id)!!.keys.keyAt(t - startOf(layers!!.span(id)!!))!!.copy(at = 0)
        val q = e.wholeLayer(1); assertEquals(0L, q.startOf(q.layers!!.span(1)!!)); for (t in 4 * S..5 * S step marco * 4) casi(e.en(1, t), q.en(1, t))
        // La de atrás empieza antes y no lleva puntos, o solo una entrada.
        for (entra in listOf(null, MotionKind.FADE)) { val dos = p.edit.pon(forma(2, x = 300f), t = S).let { x -> if (entra == null) x else x.animateLayer(2) { it.entering(entra) } }.pon(forma(1), t = 3 * S).animateLayer(1) { VideoMotion(keys = camino) }
            val junto = dos.paged(dos.layers!!.page.grouped(setOf(1, 2)), 0); assertEquals(1, junto.units.size); assertEquals(entra, junto.motionOf(1)!!.enter); for (id in 1..2) for (t in 3 * S..4 * S step marco * 4) casi(dos.en(1, t), junto.en(id, t)); assertEquals(junto, junto.paged(junto.layers!!.page, 0), "otra vez, igual") } }

    /** Lo que se ve al poner el punto es lo que saldrá, también muy pequeño o muy grande; y un archivo estropeado no lo rompe. */
    @Test fun losExtremos() { val letra = DesignItem(1, DesignKind.TEXT, 500f, 500f, 300f, 60f, text = "Hola", fontSize = 40f); val base = DesignPage(2048, 1152, background = null, items = listOf(letra))
        for (z in listOf(0.1f, 5f)) { val k = VideoKey(0, 0.2f, size = z); val i = base.posed(setOf(1), k).item(1)!!; assertEquals(40 * z, i.fontSize, 0.01f); casi(k, base.keyFrom(setOf(1), i, k)!!) }
        val roto = VideoMotion(keys = listOf(VideoKey(Long.MIN_VALUE), VideoKey(Long.MAX_VALUE, x = 1f))).clamped()!!.keys; for (t in listOf(0L, S, -S, 100 * S)) roto.keyAt(t)!!.let { assertTrue(it.x in 0f..1f && it.size == 1f && it.angle == 0f, "$it") } }

    @Test fun quitarYFueraDeSitio() = en { va(4 * S); escribe("Hola"); toca("capa-animacion"); toca("animacion-keys"); toca("punto-poner"); va(5 * S); toca("punto-poner"); toca("punto-quitar"); assertEquals(1, g.motionOf(1)!!.keys.size); toca("punto-poner"); toca("puntos-quitar"); assertNull(g.motionOf(1)); toca("editor-deshacer"); assertEquals(2, g.motionOf(1)!!.keys.size); va(S); assertTrue(hay("punto-no") && !hay("punto-x") && !puede("punto-poner")) }

    @Test fun capturas() { if (System.getenv("SIN_CAPTURAS") != null) return
        for ((w, letra) in listOf(320 to 1f, 320 to 2f, 430 to 1f, 430 to 2f)) { p = p.copy(history = VideoHistory(listOf(p.edit))); VideoProjects.save(p).getOrThrow(); en(w, if (w == 320) 568 else 932, letra, 2f) { fun foto(n: String) { waitForIdle(); Thread.sleep(700); waitForIdle(); File(out, "puntos-$n-$w-${(letra * 100).toInt()}.png").writeBytes(Image.makeFromBitmap(captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
            va(4 * S); escribe("Viaje"); toca("capa-animacion"); toca("animacion-keys"); foto("vacio"); toca("punto-poner"); va(5 * S); pon("punto-tamano", 60f); pon("punto-giro", -15f); pon("punto-x", 20f); pon("punto-y", 25f); lleva("animacion-keys"); foto("punto"); lleva("punto-opacidad"); foto("mandos"); toca("punto-1"); lleva("punto-soft"); foto("ritmo") } } }
}
