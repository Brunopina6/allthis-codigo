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

/** Las animaciones de lo que va encima del vídeo: sus cuentas, lo que dibuja la pantalla y el panel. Lo que mueve Core Image lo prueba el iPhone simulado («animaciones» de VideoCases). */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class AnimacionesTest {
    private val f = VideoFicticio(); private lateinit var p: VideoProject; private val out = File("build/capturas-editor").apply { mkdirs() }
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-animaciones").toFile().path); VideoEngine.fake = f; p = VideoProjects.create(listOf(archivo(10.0), archivo(6.0, tono = 0.1f)), "Ficticio", 1000).first.getOrThrow() }
    @After fun luego() { VideoEngine.fake = null }
    private val g get() = VideoProjects.load(p.id).project!!.edit
    private val marco = S / 30; private val caja = DesignBox(800f, 400f, 1200f, 600f)
    private fun paso(m: VideoMotion, t: Long, dura: Long = 3 * S) = m.step(t, dura, marco, caja, 2048, 1152)
    private fun forma(id: Int, grupo: Int = 0, x: Float = 500f) = DesignItem(id, DesignKind.SHAPE, x, 500f, 200f, 200f, group = grupo)
    private fun VideoEdit.pon(vararg l: DesignItem, t: Long = S) = paged(DesignPage(2048, 1152, background = null, items = layers?.page?.items.orEmpty() + l), t)
    private val seis = List(6) { LayerCut(-60f + it % 3 * 40f, if (it < 3) -20f else 0f, -20f + it % 3 * 40f, if (it < 3) 0f else 20f, it / 3) }

    /** Entrando empieza sin verse o fuera, acaba justo en su sitio y no da saltos; al irse, al revés. */
    @Test fun cadaUnaEmpiezaYAcabaBien() { for (k in MotionKind.entries) { val m = VideoMotion(k, S, k, S); val dura = 3 * S
        fun trozos(t: Long) = paso(m, t).let { s -> s.bits(seis, 100f, 40f).map { b -> s.whole.with(b.pose) to b.cut } }
        val rest = listOf(LayerPose.REST to null); assertEquals(rest, trozos(S).map { it.first to it.second }, "$k, ya puesta"); assertEquals(rest, trozos(2 * S - marco).map { it.first to it.second }, "$k, quieta"); assertTrue(!m.moves(S, dura, marco) && m.moves(0, dura, marco) && m.moves(dura - marco, dura, marco) && m.moves(S - marco, dura, marco))
        for (t in listOf(0L, dura - marco)) { val l = trozos(t); val lejos = l.all { (q, c) -> q.alpha < 0.25f || q.sx < 0.2f || kotlin.math.abs(q.dx) > 700 || c != null && (c.right - c.left < 45) }; assertTrue(l.isEmpty() || lejos, "$k en $t: ${l.map { it.first }}") }
        // Lo visible crece sin parar y ningún número es raro.
        for (t in 0 until dura step marco) for ((q, _) in trozos(t)) assertTrue(listOf(q.dx, q.dy, q.sx, q.sy, q.angle, q.alpha).all { it.isFinite() } && q.alpha in 0f..1f && q.sx in 0f..2f, "$k $t $q") }
        // Las de letras las ponen en el orden en que se leen, y al irse, la máquina borra desde el final.
        val tipo = VideoMotion(MotionKind.TYPE, S, MotionKind.TYPE, S); fun cuantas(t: Long) = paso(tipo, t).bits(seis, 100f, 40f).sumOf { it.cut?.let { c -> ((c.right - c.left) / 40).toInt() } ?: 6 }
        val l = (0 until S step marco).map(::cuantas); assertEquals(l.sorted(), l); assertEquals(1, l.first()); assertEquals(6, l.last()); val v = (2 * S until 3 * S step marco).map(::cuantas); assertEquals(v.sortedDescending(), v); assertEquals(-60f, paso(tipo, 3 * S - marco).bits(seis, 100f, 40f).single().cut!!.left)
        // Las que están quietas y seguidas en su línea van en un solo trozo.
        assertEquals(2, paso(tipo, S - S / 4).bits(seis, 100f, 40f).size)
    }

    /** Si se ve poco tiempo, entrada y salida se reparten el sitio sin pisarse. */
    @Test fun cuandoNoCaben() { val m = VideoMotion(MotionKind.FADE, 2 * S, MotionKind.FADE, S); assertEquals(2 * S to S, m.times(3 * S)); assertEquals(S to S / 2, m.times(3 * S / 2)); assertEquals(0L to S, VideoMotion(leave = MotionKind.FADE, leaveLong = S).times(2 * S)); val l = (0 until 3 * S / 2 step marco).map { paso(m, it, 3 * S / 2).whole.alpha }; assertTrue(l.max() > 0.95f && l.first() < 0.1f && l.last() < 0.1f)
        assertNull(VideoMotion().clamped()); assertEquals(VideoMotion(MotionKind.POP, VideoMotion.MOST), VideoMotion(MotionKind.POP, 99 * S, pace = 2f).clamped()); assertEquals(VideoMotion.LONG, VideoMotion().entering(MotionKind.WORDS).enterLong); assertEquals(1f, VideoMotion(loop = LoopKind.PULSE, pace = Float.NaN).clamped()!!.pace) }

    /** Ni a lo más rápido parpadea más de tres veces por segundo. */
    @Test fun elParpadeoNoEsPeligroso() { val l = (0L until 600).map { paso(VideoMotion(loop = LoopKind.BLINK, pace = VideoMotion.FAST), it * S / 60, 99 * S).whole.alpha }; val baja = (1 until l.lastIndex).filter { l[it] < l[it - 1] && l[it] <= l[it + 1] }; assertTrue(baja.size > 10 && l.indices.all { n -> baja.count { it in n until n + 60 } <= 3 }) }

    /** La ola no da un salto al acabar de entrar letra a letra, y las que no paran pasan por su sitio. */
    @Test fun loContinuo() { val m = VideoMotion(MotionKind.LETTERS, S, loop = LoopKind.WAVE); fun alto(t: Long) = paso(m, t).bits(seis, 100f, 40f).maxOf { kotlin.math.abs(it.pose.dy) }
        assertTrue(alto(S) < 0.4f && (S until 3 * S step marco).maxOf(::alto) > 2f); assertEquals(LayerPose.REST, paso(VideoMotion(loop = LoopKind.SPIN), 0).whole)
        // Entrando y latiendo a la vez.
        assertTrue((0 until S / 2 step marco).any { t -> paso(VideoMotion(MotionKind.FADE, loop = LoopKind.PULSE), t).whole.let { it.alpha < 1f && it.sx > 1.01f } }) }

    @Test fun losTramosSeparanLoQueSeMueve() { val e = p.edit.pon(forma(1)).pon(forma(2)).pon(forma(3)).animateLayer(2) { VideoMotion(MotionKind.LEFT, S / 2, MotionKind.FADE, S / 2) }; val l = VideoPlan.of(e, p.sources)!!.shots
        assertEquals(listOf(emptySet(), setOf(2), emptySet(), setOf(2), emptySet()), l.map { it.moving }.take(5)); assertEquals(listOf(listOf(1), listOf(2), listOf(3)), l[1].runs.map { it.ids }); assertEquals(listOf(false, true, false), l[1].runs.map { it.moving }); assertEquals(listOf(listOf(1, 2, 3)), l[2].runs.map { it.ids }); assertEquals(S / 2 * 1.0, l[1].length.toDouble(), marco * 1.0)
        assertEquals(l.sumOf { it.length }, 16 * S); assertTrue(l.zipWithNext().all { (a, b) -> a.start + a.length == b.start }); assertTrue(VideoPlan.of(e, p.sources)!!.sameCuts(VideoPlan.of(p.edit, p.sources)!!)) }

    /** Va con la capa: al moverla, recortarla, duplicarla, dividir el vídeo o acelerarlo. Un conjunto lleva una sola. */
    @Test fun vaConSuCapa() { val m = VideoMotion(MotionKind.POP, loop = LoopKind.FLOAT); val e = p.edit.pon(forma(1)).animateLayer(1) { m }
        for (x in listOf(e.placeLayer(1, 4 * S), e.trimLayer(1, false, 2 * S), e.wholeLayer(1), e.split(2 * S) { marco }!!, e.speed(0, 2f), e.move(0, 1), e.trim(0, 2 * S, 10 * S, p.sources[0]))) assertEquals(m, x.motionOf(1)); assertEquals(listOf(m, m), e.duplicateLayers(e.layers!!.page, setOf(1)).first.layers!!.spans.map { it.motion })
        val c = p.edit.pon(forma(1, 5), forma(2, 5, 900f), forma(3)).animateLayer(2) { m }; assertEquals(listOf(m, m, null), c.layers!!.spans.map { it.motion }); assertEquals(DesignBox(400f, 400f, 1000f, 600f), c.layers!!.page.boxOf(1)); assertEquals(c.layers!!.page.boxOf(1), c.layers!!.page.boxOf(2)); assertEquals(List(3) { m }, c.motionAll(1).layers!!.spans.map { it.motion }); assertNull(c.animateLayer(1) { VideoMotion() }.motionOf(2)) }

    @Test fun seGuardaYSeAbre() { val e = p.edit.pon(forma(1)).animateLayer(1) { VideoMotion(MotionKind.WIPE, loop = LoopKind.SWING, pace = 1.5f) }; val json = File(VideoProjects.dir(p.id), "proyecto.json"); VideoProjects.save(p.copy(history = p.history.push(e))).getOrThrow(); assertTrue("\"version\":11" in json.readText()); assertEquals(e, g)
        VideoProjects.save(p.copy(history = p.history.push(p.edit.pon(forma(1))))).getOrThrow(); assertTrue("\"version\":6" in json.readText() && "motion" !in json.readText()) }

    /** Los trozos de un texto de verdad: ni se pierde ni se repite nada, con emojis, acentos sueltos, líneas en blanco y espejo. */
    @Test fun losTrozosDeUnTexto() { val m = androidx.compose.ui.text.TextMeasurer(androidx.compose.ui.text.font.createFontFamilyResolver(), Density(1f), androidx.compose.ui.unit.LayoutDirection.Ltr, 0)
        fun trozos(t: String, by: MovePart, espejo: Boolean = false, ancho: Float = 900f): List<LayerCut> { val i = com.allthis.ios.ui.DesignDraw.fitted(DesignItem(1, DesignKind.TEXT, 500f, 500f, ancho, 10f, text = t, fontSize = 60f, mirror = espejo), m); return com.allthis.ios.ui.TextCuts.of(i, com.allthis.ios.ui.DesignDraw.layout(i, m), by) }
        assertEquals(10, trozos("Hola verano", MovePart.LETTER).size); assertEquals(2, trozos("Hola verano", MovePart.WORD).size); assertEquals(2, trozos("Hola\n\nverano azul", MovePart.LINE).size); assertEquals(3, trozos("Hola\n\nverano azul", MovePart.WORD).size); assertEquals(listOf(0, 1, 1), trozos("Hola\n\nverano azul", MovePart.WORD).map { it.row })
        assertEquals(3, trozos("a\uD83D\uDE00b", MovePart.LETTER).size); assertEquals(3, trozos("ae\u0301b", MovePart.LETTER).size); assertTrue(trozos("   ", MovePart.LETTER).isEmpty())
        // Uno acaba donde empieza el siguiente, y en espejo el primero queda a la derecha.
        trozos("Hola", MovePart.LETTER).zipWithNext { a, b -> assertEquals(a.right, b.left) }; trozos("Hola", MovePart.LETTER, true).let { l -> assertTrue(l[0].x > l[3].x); l.zipWithNext { a, b -> assertEquals(a.left, b.right) } }
        // Un texto largo no va letra a letra: por palabras o por líneas.
        assertEquals(20, trozos(List(20) { "palabra" }.joinToString(" "), MovePart.LETTER).size); assertTrue(trozos(List(200) { "ab" }.joinToString(" "), MovePart.LETTER).size in 2..80) }

    /** Letra a letra, cada una sale entera y sin restos de la vecina (la cola de la «j»): las dos medias hojas son, juntas, el mismo texto. */
    @Test fun lasLetrasNoArrastranALaVecina() { val f = androidx.compose.ui.text.font.createFontFamilyResolver(); val m = androidx.compose.ui.text.TextMeasurer(f, Density(1f), androidx.compose.ui.unit.LayoutDirection.Ltr, 0); val d = com.allthis.ios.ui.DesignDraw; val cortes = com.allthis.ios.ui.TextCuts
        for (base in listOf(DesignItem(1, DesignKind.TEXT, 500f, 200f, 900f, 10f, text = "Viaje fjord\nTAVo e\u0301 \uD83D\uDE00j \uD83D\uDC4D\uD83C\uDFFDa", fontSize = 90f), DesignItem(1, DesignKind.TEXT, 500f, 200f, 900f, 10f, text = "Viaje fjord", fontSize = 90f, italic = true, mirror = true), DesignItem(1, DesignKind.TEXT, 500f, 200f, 900f, 10f, text = "Viaje fjord", fontSize = 90f, color2 = 0xFFFF0000))) { val i = d.fitted(base, m); val t = d.layout(i, m); val hoja = p.edit.pon(i).layers!!.page.copy(width = 1000, height = 400, items = listOf(i))
            fun pinta(x: androidx.compose.ui.text.TextLayoutResult) = IntArray(1000 * 400).also { d.bitmap(hoja, 1000, 400, false, { null }) { _ -> x }.readPixels(it) }
            val todo = pinta(t); val medias = (1..2).map { pinta(cortes.half(i, t, it, m)!!) }; val c = cortes.of(i, t, MovePart.LETTER, true); assertEquals(setOf(1, 2), c.map { it.half }.toSet())
            var mal = 0; var tinta = 0; val suma = IntArray(1000 * 400)
            for (q in c) { val x0 = (500 + q.left).toInt().coerceIn(0, 1000); val x1 = (500 + q.right).toInt().coerceIn(0, 1000); val y0 = (200 + q.top).toInt().coerceIn(0, 400); val y1 = (200 + q.bottom).toInt().coerceIn(0, 400); for (y in y0 until y1) for (x in x0 until x1) suma[y * 1000 + x] += medias[q.half - 1][y * 1000 + x] ushr 24 }
            for (n in todo.indices) { val a = todo[n] ushr 24; if (a > 0) tinta++; if (kotlin.math.abs(minOf(255, suma[n]) - a) > 60) mal++ }
            assertTrue(tinta > 5000 && mal < tinta / 200, "${i.text}: $mal de $tinta"); assertTrue(medias.all { h -> h.count { it ushr 24 > 0 } in tinta / 5..tinta * 4 / 5 }) }
        // Con sombra o contorno se corta del dibujo entero, como las palabras.
        val s = d.fitted(DesignItem(1, DesignKind.TEXT, 500f, 200f, 900f, 10f, text = "Viaje", fontSize = 90f, edge = 0.1f), m); val t = d.layout(s, m); assertNull(cortes.half(s, t, 1, m)); assertTrue(cortes.of(s, t, MovePart.LETTER, true).all { it.half == 0 }) }

    /** Lo que se corta letra a letra sale siempre de su media hoja: un trozo del dibujo entero perdería la mitad de las letras en el archivo. */
    @Test fun lasLetrasSalenDeSuHoja() { val c = List(6) { LayerCut(-60f + it * 20, -20f, -40f + it * 20, 20f, 0, 1 + it % 2) }; val caja = com.allthis.ios.data.DesignBox(100f, 100f, 400f, 300f)
        for (a in listOf(null) + MotionKind.entries) for (b in listOf(null) + MotionKind.entries) for (l in listOf(null) + LoopKind.entries) { val m = VideoMotion(a, S / 2, b, S / 2, l).clamped() ?: continue
            for (n in 0..60) { val s = m.step(n * marco, 2 * S, marco, caja, 1000, 500); if (s.by == MovePart.LETTER) assertTrue(s.bits(c, 60f, 20f).all { it.cut != null && it.cut!!.half > 0 }, "$a $b $l en $n") } } }

    /** Con otro formato, lo que entra de lado sigue saliendo de fuera de la imagen. */
    @Test fun trasCambiarElFormatoEntraDesdeFuera() { val e = p.edit.pon(forma(1)).animateLayer(1) { VideoMotion(MotionKind.LEFT, leave = MotionKind.RIGHT) }
        for (f in listOf(null, "9:16", "1:1", "4:5")) { val o = VideoPlan.of(e.copy(shape = f), p.sources)!!; val x = o.over.single(); val m = x.move!!; assertEquals(o.width / o.height.toFloat(), m.w / m.h.toFloat(), 0.02f, "$f"); assertTrue(m.box.right + x.step(x.start, o.frame)!!.whole.dx < m.box.right * 0.2f, "$f"); assertTrue(m.box.left + x.step(x.start + x.length - o.frame, o.frame)!!.whole.dx > m.w * 0.8f, "$f") } }

    /** Al agrupar con algo quieto detrás, la animación se queda; quitarla del conjunto la quita de todas. */
    @Test fun agruparNoLaPierde() { val e = p.edit.pon(forma(1), forma(2)).animateLayer(2) { VideoMotion(MotionKind.POP) }; val g = e.paged(e.layers!!.page.copy(items = e.layers!!.page.items.map { it.copy(group = 7) }), 0)
        assertEquals(listOf(MotionKind.POP, MotionKind.POP), g.layers!!.spans.map { it.motion?.enter }); val q = g.animateLayer(1) { it.entering(null) }; assertTrue(q.layers!!.spans.all { it.motion == null }); assertTrue(q.paged(q.layers!!.page, 0).layers!!.spans.all { it.motion == null }) }

    /** Un dibujo grande que se mueve se reduce para que quepa, y se dice; el tamaño con el que se coloca no cambia. */
    @Test fun lasPiezasCaben() { val grande = forma(1).copy(x = 1024f, y = 576f, w = 4000f, h = 2200f); val e = p.edit.pon(grande, grande.copy(id = 2), forma(3)).animateLayer(1) { VideoMotion(loop = LoopKind.PULSE) }.animateLayer(2) { VideoMotion(loop = LoopKind.PULSE) }.animateLayer(3) { VideoMotion(loop = LoopKind.PULSE) }
        fun tinta(q: VideoEdit) = kotlinx.coroutines.runBlocking { val plan = VideoPlan.of(q, p.sources)!!; com.allthis.ios.ui.VideoLayerInk(androidx.compose.ui.text.font.createFontFamilyResolver()).ready(p.id, q.layers!!.page, 3840, 2160, plan.shots.map { it.ids }.distinct(), null, plan.shots.map { it.moving }) }
        val (d, nota) = tinta(e); assertTrue("menos detalle" in nota!!, nota); val x = d!!.loose(1, 3840, 2160, null)!!; assertTrue(x.scale > 1f && x.stamps[0].w * x.stamps[0].h.toLong() < 14_000_000, "${x.scale} ${x.stamps[0].w}×${x.stamps[0].h}"); assertEquals(1920f, x.x, 2f); assertEquals(1080f, x.y, 2f); assertTrue(x.stamps[0].x < 0, "se dibuja también lo que se sale"); assertEquals(4000 * 1.875, x.stamps[0].w * x.scale * 1.0, 12.0)
        val (h, sin) = tinta(p.edit.pon(forma(3)).animateLayer(3) { VideoMotion(loop = LoopKind.PULSE) }); assertNull(sin); assertEquals(1f, h!!.loose(3, 3840, 2160, null)!!.scale) }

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

    @Test fun elegirCambiarDeshacerYExportar() = en {
        va(4 * S); escribe("Hola verano"); toca("capa-animacion"); assertTrue(hay("animacion-type") && !hay("animacion-tarda") && !hay("animacion-ver")); toca("animacion-type"); assertEquals(VideoMotion(MotionKind.TYPE, VideoMotion.LONG), g.motionOf(1)); assertTrue(f.t.suena && f.t.sitios.last() in 3 * S..4 * S, "se ve cómo entra: ${f.t.sitios}")
        // En marcha se escribe; al acabar vuelve a la marca, y parado, elegido, se ve entero.
        suena(4 * S + S / 10); val poco = tinta(); suena(4 * S + S); val casi = tinta(); assertTrue(poco in 1 until casi / 2, "$poco $casi"); suena(6 * S); assertTrue(!f.t.suena); assertEquals(4 * S, f.t.sitios.last()); val todo = tinta(); assertTrue(todo > casi * 0.95, "$todo $casi")
        pon("animacion-tarda", 2f * S); assertEquals(2 * S, g.motionOf(1)!!.enterLong); toca("animacion-loop"); assertTrue(!hay("animacion-ritmo")); toca("animacion-wave"); toca("animacion-ver"); assertTrue(!f.t.suena); pon("animacion-ritmo", 1.5f); assertEquals(1.5f, g.motionOf(1)!!.pace)
        toca("animacion-leave"); toca("animacion-shrink"); assertTrue(f.t.suena && f.t.sitios.last() in 5 * S..7 * S); toca("animacion-ver"); pon("animacion-tarda", 2f * S); assertTrue("Se ve poco" in dice("animacion-justa")); val todas = g.motionOf(1)!!; assertEquals(listOf(MotionKind.TYPE, MotionKind.SHRINK), listOf(todas.enter, todas.leave)); assertEquals(LoopKind.WAVE, todas.loop)
        toca("editor-deshacer"); toca("editor-deshacer"); assertNull(g.motionOf(1)!!.leave); toca("editor-rehacer"); toca("editor-rehacer"); assertEquals(todas, g.motionOf(1)); toca("animacion-ninguna"); assertNull(g.motionOf(1)!!.leave)
        toca("editor-listo"); while (hay("editor-atras")) toca("editor-atras"); toca("editor-grupo-exportar"); toca("editor-a-fotos"); waitUntil(timeoutMillis = 20_000) { f.exportados.isNotEmpty() }; val o = f.exportados.last().over.single(); assertEquals(LoopKind.WAVE, o.move!!.motion.loop); assertEquals(4 * S, o.start)
    }

    /** Parado y sin elegir se ve como en el archivo en ese momento; elegido, entero. Lo que no es un texto no ofrece las de letras, y se puede copiar a todo. */
    @Test fun paradoComoEnElArchivo() { p = p.copy(history = VideoHistory(listOf(p.edit.pon(forma(1).copy(x = 1024f, w = 600f, h = 500f, color = 0xFFFFFFFF), forma(2, x = 200f)).animateLayer(1) { VideoMotion(MotionKind.WIPE, 2 * S) }))); VideoProjects.save(p).getOrThrow()
        en { va(S + S / 6); toca("editor-grupo-encima"); val medio = tinta(); toca("video-capa-1"); val todo = tinta(); assertTrue(medio in 1 until todo * 3 / 4, "$medio $todo"); toca("capa-animacion"); assertTrue(!hay("animacion-type") && hay("animacion-pop") && puede("animacion-todas")); toca("animacion-todas"); assertEquals(g.motionOf(1), g.motionOf(2)); assertTrue(!puede("animacion-todas")); toca("editor-deshacer"); assertNull(g.motionOf(2)) } }

    @Test fun capturas() { if (System.getenv("SIN_CAPTURAS") != null) return
        for ((w, letra) in listOf(320 to 1f, 320 to 2f, 430 to 1f, 430 to 2f)) { p = p.copy(history = VideoHistory(listOf(p.edit))); VideoProjects.save(p).getOrThrow(); en(w, if (w == 320) 568 else 932, letra, 2f) { fun foto(n: String) { waitForIdle(); Thread.sleep(700); waitForIdle(); File(out, "animacion-$n-$w-${(letra * 100).toInt()}.png").writeBytes(Image.makeFromBitmap(captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
            va(4 * S); escribe("Viaje al mar"); toca("capa-animacion"); toca("animacion-letters"); suena(4 * S + S / 2); foto("entrada"); toca("animacion-ver"); lleva("animacion-nota"); foto("mandos"); toca("animacion-loop"); foto("continua") } }
        // Todas, en seis momentos, con el dibujo de verdad.
        val a = 200; val b = 112; val todas = MotionKind.entries.map { VideoMotion(it, S) } + LoopKind.entries.map { VideoMotion(loop = it) }; val img = java.awt.image.BufferedImage(6 * a, todas.size * b, java.awt.image.BufferedImage.TYPE_INT_RGB)
        val fonts = androidx.compose.ui.text.font.createFontFamilyResolver(); val m = androidx.compose.ui.text.TextMeasurer(fonts, Density(1f), androidx.compose.ui.unit.LayoutDirection.Ltr, 0)
        todas.forEachIndexed { n, x -> val i = com.allthis.ios.ui.DesignDraw.fitted(DesignItem(1, DesignKind.TEXT, 1024f, 576f, 1800f, 10f, text = "Viaje\nal mar", fontSize = 300f, bold = true, color = 0xFFFFFFFF), m); val e = p.edit.pon(i, t = 0).animateLayer(1) { x }; val o = VideoPlan.of(e, p.sources)!!.over.single(); val c = o.move!!.box; val q = e.layers!!.page.copy(background = 0xFF24505A)
            for (k in 0..5) { val t = if (x.loop != null) k * S / 5 else k * S / 6 + S / 60; val bit = androidx.compose.ui.graphics.ImageBitmap(a, b); androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(Density(1f), androidx.compose.ui.unit.LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(bit), Size(a.toFloat(), b.toFloat())) { with(com.allthis.ios.ui.DesignDraw) { page(q, { null }, null, false, { o.step(t, marco)?.let { s -> Triple(s, (c.left + c.right) / 2, (c.top + c.bottom) / 2) } }, { i, n -> com.allthis.ios.ui.TextCuts.half(i, com.allthis.ios.ui.DesignDraw.layout(i, m), n, m) }) { com.allthis.ios.ui.DesignDraw.layout(it, m) } } }
                val px = IntArray(a * b); bit.readPixels(px, 0, 0, a, b); img.setRGB(k * a, n * b, a, b, px, 0, a) } }
        javax.imageio.ImageIO.write(img, "png", File(out, "animacion-lamina.png")) }
}
