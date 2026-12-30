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
import com.allthis.ios.ui.PassArt
import java.io.File
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Before
import org.junit.Test

/** Bloque 4h: las transiciones. Sus cuentas, su dibujo calculado y la pantalla; lo que pinta Core Image lo prueba el iPhone simulado. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class TransicionesTest {
    private val f = VideoFicticio(); private lateinit var p: VideoProject; private val out = File("build/capturas-editor").apply { mkdirs() }
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-transiciones").toFile().path); VideoEngine.fake = f; p = VideoProjects.create(listOf(archivo(5.0), archivo(4.0, tono = 0.1f), archivo(6.0, tono = 0.8f)), "Mi viaje/2026", 1000).first.getOrThrow() }
    @After fun luego() { VideoEngine.fake = null }
    private val g get() = VideoProjects.load(p.id).project!!.edit
    private fun plan(e: VideoEdit) = VideoPlan.of(e, p.sources)!!
    private fun VideoEdit.con(i: Int, seg: Double, k: PassKind = PassKind.DISSOLVE) = passed(i, VideoPass(k, (seg * S).toLong()))

    @Test fun losDosALaVezYElVideoDuraMenos() {
        val e = p.edit.con(1, 1.0).con(2, 0.5); assertEquals(listOf(0L, S, S / 2), e.laps); assertEquals(listOf(0L, 4 * S, 7 * S + S / 2), e.starts); assertEquals(13 * S + S / 2, e.duration)
        assertEquals(0 to 4 * S - 1, e.at(4 * S - 1)); assertEquals(1 to 0L, e.at(4 * S)); assertEquals(1 to S / 2, e.at(4 * S + S / 2)); assertEquals(2 to 6 * S, e.at(20 * S)); assertEquals(4 * S, e.alone(0)); assertEquals(6 * S, e.alone(2))
        val q = plan(e); assertTrue(q.crossed); assertEquals(e.duration, q.duration); assertEquals(listOf(null, S, S / 2), q.parts.map { it.pass?.length })
        // Cada momento, en un solo tramo, y en las transiciones se piden los dos.
        assertEquals(listOf(Triple(0, 4 * S, false), Triple(1, S, true), Triple(1, 2 * S + S / 2, false), Triple(2, S / 2, true), Triple(2, 5 * S + S / 2, false)), q.shots.map { Triple(it.part, it.length, it.cross) }); var t = 0L; for (s in q.shots) { assertEquals(t, s.start); t += s.length }; assertEquals(q.duration, t)
        // Sin transiciones, todo como siempre.
        assertEquals(p.edit, e.passedAll(null)); assertTrue(!plan(p.edit).crossed); assertEquals(3, plan(p.edit).shots.size)
    }

    @Test fun elSonidoSeCruza() {
        val q = plan(p.edit.con(1, 1.0)); val (a, b) = q.parts; assertEquals(S, a.fadeOut); assertEquals(S, b.fadeIn)
        fun suma(t: Long) = listOf(a, b).sumOf { x -> val r = x.ramps.first { t - x.start in it.at..it.at + it.length }; (r.a + (r.b - r.a) * (t - x.start - r.at) / r.length).toDouble() }
        for (n in 0..10) assertEquals(1.0, suma(4 * S + S * n / 10), 0.001)
        // Una bajada propia más larga se respeta; más corta, dura lo de la transición. Y un trozo cortado en su bajada también acaba en nada.
        assertEquals(3 * S, plan(p.edit.dress(0) { it.copy(fadeOut = 3 * S) }.con(1, 1.0)).parts[0].fadeOut); assertEquals(S, plan(p.edit.dress(0) { it.copy(fadeOut = S / 5) }.con(1, 1.0)).parts[0].fadeOut)
        val partido = p.edit.dress(0) { it.copy(fadeOut = 2 * S) }.split(4 * S) { S / 30 }!!; val z = plan(partido.con(1, 0.5)).parts; assertEquals(0f, z[0].ramps.last().b); assertEquals(0f, z[1].ramps.first().a)
        assertEquals(0f, plan(p.edit.dress(0) { it.copy(volume = 0f) }.con(1, 1.0)).parts[0].ramps.maxOf { maxOf(it.a, it.b) })
    }

    @Test fun nuncaTresALaVez() {
        // Trozos de todas las medidas, también más cortos que lo que se pide.
        for (seed in 1..60) { val r = kotlin.random.Random(seed); val l = List(7) { i -> VideoClip(i + 1, "v", 0, r.nextLong(VideoClip.LEAST, 4 * S), speed = listOf(1f, 0.5f, 3f)[r.nextInt(3)], pass = if (i > 0 && r.nextInt(4) > 0) VideoPass(PassKind.PUSH, r.nextLong(VideoPass.SHORTEST, VideoPass.LONGEST)) else null) }; val e = VideoEdit(l)
            for (i in l.indices) { assertTrue(e.alone(i) > 0, "$seed: $i"); if (i + 2 in l.indices) assertTrue(e.start(i + 2) >= e.start(i) + l[i].length, "$seed: $i, ${i + 2}"); assertTrue(e.laps[i] == 0L || e.laps[i] in VideoPass.LEAST..l[i].pass!!.length) }; assertEquals(e.starts.last() + l.last().length, e.duration) }
        val corto = VideoEdit(listOf(VideoClip(1, "v", 0, 3 * S), VideoClip(2, "v", 0, VideoClip.LEAST, pass = VideoPass(PassKind.PUSH)))); assertEquals(listOf(0L, 0L), corto.laps)
    }

    @Test fun cortarMoverYQuitar() {
        val e = p.edit.con(1, 1.0, PassKind.PUSH).con(2, 0.5, PassKind.CIRCLE); fun VideoEdit.van() = clips.map { it.pass?.kind }
        // Al dividir, la entrada se queda en el lado de la entrada, y la salida, en el otro.
        assertEquals(listOf(null, PassKind.PUSH, null, PassKind.CIRCLE), e.split(6 * S) { S / 30 }!!.van()); assertEquals(listOf(null, PassKind.PUSH, null, PassKind.CIRCLE), e.duplicate(1).van())
        assertEquals(0L, e.remove(0).laps[0]); assertEquals(listOf(null, PassKind.PUSH), e.remove(2).van())
        // El primero la guarda, pero no se aplica: ni en el tiempo, ni en el plan. Al volver, todo queda como estaba.
        val m = e.move(1, 0); assertEquals(listOf(PassKind.PUSH, null, PassKind.CIRCLE), m.van()); assertEquals(0L, m.laps[0]); assertEquals(0L, m.start(0)); assertNull(plan(m).parts[0].pass); assertEquals(e, m.move(0, 1)); assertEquals(15 * S - S / 2, m.duration)
        assertEquals(e, e.move(2, 0).move(0, 2)); assertEquals(e, e.move(0, 2).move(2, 0)); val solo = VideoEdit(m.clips.take(1)); assertTrue(!plan(solo).crossed); assertNull(solo.nearCut(0))
        // Quitarlas todas quita también la guardada: no reaparece al moverlo.
        assertEquals(listOf(null, null, null), m.passedAll(null).move(0, 1).van())
        assertEquals(0L, e.copy(clips = e.clips.map { it.copy(pass = VideoPass(PassKind.WIPE, 99 * S)) }).sane(p.sources).laps[0]); assertEquals(VideoPass.LONGEST, e.copy(clips = e.clips.map { it.copy(pass = VideoPass(PassKind.WIPE, 99 * S)) }).sane(p.sources).clips[1].pass!!.length)
        assertEquals(e, e.passed(0, VideoPass(PassKind.WIPE))); assertEquals(PassWay.LEFT, VideoPass(PassKind.DOORS, way = PassWay.DOWN).clamped().way); assertEquals(1, e.nearCut(0)); assertEquals(2, e.nearCut(9 * S)); assertNull(VideoEdit(e.clips.take(1)).nearCut(0))
    }

    /** Lo que va encima y los subtítulos siguen en su imagen, y dos subtítulos no se pisan. */
    @Test fun loDeEncimaSigueConSuImagen() {
        val (e, _) = p.edit.withCues(listOf(SubtitleCue(4 * S, 5 * S, "Sale"), SubtitleCue(5 * S, 6 * S, "Entra"), SubtitleCue(10 * S, 11 * S, "Luego"))); val q = e.con(1, 1.0)
        // Coinciden durante un segundo: medio para cada uno, y ninguno se pierde.
        assertEquals(listOf("Sale" to 4 * S, "Entra" to 4 * S + S / 2, "Luego" to 9 * S), q.shownCaptions.map { it.text to it.from }); q.shownCaptions.zipWithNext { a, b -> assertTrue(a.to <= b.from) }; assertEquals(3, q.captions!!.lines.size); assertEquals(e.shownCaptions, q.passed(1, null).shownCaptions)
    }

    @Test fun seGuardaYLosDeAntesNoCambian() {
        val antes = File(VideoProjects.dir(p.id), "proyecto.json").readText(); assertTrue("\"pass\"" !in antes && "\"version\":1" in antes)
        val q = p.copy(history = p.history.push(p.edit.con(1, 1.0, PassKind.WHIP).passed(2, VideoPass(PassKind.DOORS, S, PassWay.UP)))); VideoProjects.save(q).getOrThrow(); assertEquals(q.edit, g); assertTrue("\"version\":9" in File(VideoProjects.dir(p.id), "proyecto.json").readText())
    }

    /** Empieza en el que sale, acaba en el que entra, y por el medio hay de los dos o se nota. */
    @Test fun cadaUnaEmpiezaYAcabaBien() {
        val rojo = 0xC82828; val azul = 0x2828C8; val vistas = mutableMapOf<String, List<Int>>()
        for (k in PassKind.entries) for (w in k.ways.ifEmpty { listOf(PassWay.LEFT) }) for (a in listOf(16 / 9f, 9 / 16f, 1f)) { val v = VideoPass(k, way = w)
            fun foto(p: Float) = PassPaint(v.step(p, a), a, { _, _ -> rojo }, { _, _ -> azul }).let { x -> (0 until 144).map { i -> x.at((i % 12 + 0.5f) / 12, (i / 12 + 0.5f) / 12) } }
            assertTrue(foto(0f).all { it == rojo }, "$k $w $a al empezar"); assertTrue(foto(1f).all { it == azul }, "$k $w $a al acabar"); if (k != PassKind.SPIN) assertTrue(foto(0.5f).any { it != rojo } && foto(0.5f).any { it != azul }, "$k $w $a")
            // Solo «Por negro» y los velos pueden enseñar algo que no sea de los dos.
            if (k != PassKind.BLACK) for (n in 1..9) assertTrue(foto(n / 10f).none { it == 0 }, "$k $w $a: queda un hueco negro en $n") }
        // Todas distintas entre sí, también hacia cada lado.
        for (k in PassKind.entries) for (w in k.ways.ifEmpty { listOf(PassWay.LEFT) }) vistas["$k $w"] = listOf(0.3f, 0.5f, 0.7f).flatMap { PassArt.pixels(VideoPass(k, way = w), it, 24, 16).toList() }
        val l = vistas.entries.toList(); fun lejos(a: List<Int>, b: List<Int>) = a.zip(b).count { (x, y) -> listOf(16, 8, 0).sumOf { abs(((x shr it) and 255) - ((y shr it) and 255)) } > 40 } / a.size.toDouble()
        for (i in l.indices) for (j in 0 until i) assertTrue(lejos(l[i].value, l[j].value) > 0.05, "${l[i].key} y ${l[j].key} se parecen demasiado")
    }

    /** Una lámina con todas, para mirarla: seis momentos de cada una. */
    @Test fun lamina() { if (System.getenv("SIN_CAPTURAS") != null) return; val w = 144; val h = 96; val im = java.awt.image.BufferedImage(6 * (w + 4), PassKind.entries.size * (h + 4), java.awt.image.BufferedImage.TYPE_INT_RGB)
        PassKind.entries.forEachIndexed { y, k -> listOf(0.1f, 0.3f, 0.45f, 0.55f, 0.7f, 0.9f).forEachIndexed { x, q -> im.setRGB(x * (w + 4), y * (h + 4), w, h, PassArt.pixels(VideoPass(k), q, w, h), 0, w) } }; javax.imageio.ImageIO.write(im, "png", File(out, "transiciones-lamina.png")) }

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

    @Test fun elegirVerDeshacerYExportar() = en {
        va(5 * S); toca("editor-grupo-montaje"); toca("editor-grupo-transicion"); assertEquals("Del trozo 1 al 2", dice("transicion-donde")); assertTrue(!hay("transicion-dura"))
        toca("transicion-push"); assertEquals(VideoPass(PassKind.PUSH), g.clips[1].pass); assertTrue(f.t.suena, "al elegirla se ve"); assertEquals(5 * S - VideoPass.FIRST - S * 4 / 5, f.t.sitios.last(), "desde un poco antes"); assertTrue("0:14,4" in dice("video-tiempo") || "14,4" in dice("video-tiempo"))
        // Se para sola un poco después.
        suena(5 * S); assertTrue(f.t.suena); suena(5 * S + S * 4 / 5); assertTrue(!f.t.suena); assertTrue("0,6 s menos" in dice("transicion-total"), dice("transicion-total"))
        toca("transicion-hacia-up"); assertEquals(PassWay.UP, g.clips[1].pass!!.way); toca("transicion-ver"); assertTrue(!f.t.suena)
        pon("transicion-dura", 1.5f); assertEquals(S * 3 / 2, g.clips[1].pass!!.length); assertTrue("0:13,5" in dice("transicion-total")); assertEquals(3, VideoProjects.load(p.id).project!!.history.at, "un paso cada cosa")
        toca("editor-deshacer"); assertEquals(VideoPass.FIRST, g.clips[1].pass!!.length); toca("editor-deshacer"); toca("editor-deshacer"); assertNull(g.clips[1].pass); assertEquals(15 * S, g.duration); toca("editor-rehacer"); assertEquals(PassKind.PUSH, g.clips[1].pass!!.kind)
        // Al siguiente corte, y la misma en todos.
        toca("transicion-despues"); assertEquals("Del trozo 2 al 3", dice("transicion-donde")); assertTrue(!puede("transicion-despues")); toca("transicion-circle"); f.t.pause(); toca("transicion-todos"); assertEquals(listOf(null, PassKind.CIRCLE, PassKind.CIRCLE), g.clips.map { it.pass?.kind }); assertTrue(!puede("transicion-todos"))
        toca("transicion-ninguna"); assertEquals(listOf(null, PassKind.CIRCLE, null), g.clips.map { it.pass?.kind })
        toca("editor-listo"); toca("editor-grupo-exportar"); toca("editor-a-fotos"); waitUntil(timeoutMillis = 20_000) { f.exportados.isNotEmpty() }; val q = f.exportados.last(); assertEquals(VideoPass.FIRST, q.parts[1].pass!!.length); assertEquals(15 * S - VideoPass.FIRST, q.duration)
    }

    @Test fun elBotonDeCadaCorte() = en { va(5 * S); val l = onNodeWithTag("video-linea"); l.performTouchInput { click(Offset(centerX, height * 0.6f)) }; waitForIdle(); assertEquals("Del trozo 1 al 2", dice("transicion-donde"))
        toca("transicion-dissolve"); toca("transicion-ver"); toca("editor-listo"); assertTrue(hay("editor-grupo-montaje")); l.performTouchInput { click(Offset(centerX + 120, height * 0.6f)) }; waitForIdle(); assertTrue(!hay("transicion-donde") && hay("video-dividir")) }

    /** Con una transición, recortar, dividir y cambiar la velocidad siguen dejando la marca en su trozo. */
    @Test fun recortarConTransiciones() { p = p.copy(history = VideoHistory(listOf(p.edit.con(1, 1.0).con(2, 1.0)))); VideoProjects.save(p).getOrThrow(); en {
        toca("editor-grupo-montaje"); toca("editor-grupo-recortar"); assertTrue("Trozo 1 de 3" in dice("video-trozo")); pon("video-final", 4f * S); assertTrue("Trozo 1 de 3" in dice("video-trozo"), "sigue en el mismo"); assertEquals(4 * S, g.clips[0].length); assertEquals(12 * S, g.duration)
        toca("editor-listo"); va(4 * S); toca("editor-grupo-velocidad"); toca("video-velocidad-200"); assertEquals(2f, g.clips[1].speed); assertTrue(g.laps[1] > 0) } }

    /** Con muchos a la vez en la transición, todos se siguen viendo algo y en orden; sin transición no cambia nada. */
    @Test fun muchosSubtitulosEnLaTransicion() { val e = p.edit.withCues(List(30) { SubtitleCue(it * S / 2, it * S / 2 + S / 2, "N$it") }).first; assertEquals(30, e.shownCaptions.size)
        for (t in listOf(0.2, 0.6, 1.0, 2.0)) { val q = e.con(1, t).con(2, t); assertEquals(0, q.hiddenCaptions, "$t"); q.shownCaptions.zipWithNext { a, b -> assertTrue(a.to <= b.from && a.to > a.from) } } }

    /** Al mover un trozo delante de una transición, la marca se queda en él. */
    @Test fun moverConTransiciones() { p = p.copy(history = VideoHistory(listOf(p.edit.con(2, 1.0)))); VideoProjects.save(p).getOrThrow(); en {
        va(5 * S - S / 10); toca("editor-grupo-montaje"); lleva("video-mover-despues"); toca("video-mover-despues"); toca("editor-grupo-recortar"); assertEquals(listOf(2, 1, 3), g.clips.map { it.id }); assertTrue("Trozo 2 de 3" in dice("video-trozo"), dice("video-trozo")) } }

    /** Con los botones: al primer puesto, guardar, abrir, de vuelta, y deshaciendo. */
    @Test fun vaAlPrimerPuestoYVuelve() { val e = p.edit.con(1, 1.0, PassKind.PUSH); p = p.copy(history = VideoHistory(listOf(e))); VideoProjects.save(p).getOrThrow()
        en { va(6 * S); toca("editor-grupo-montaje"); lleva("video-mover-antes"); toca("video-mover-antes"); assertEquals(listOf(2, 1, 3), g.clips.map { it.id }); assertEquals(15 * S, g.duration, "de primero no se aplica"); assertEquals(PassKind.PUSH, g.clips[0].pass!!.kind)
            toca("video-mover-despues"); assertEquals(e, g); toca("editor-deshacer"); toca("editor-deshacer"); assertEquals(e, g); toca("editor-rehacer"); assertEquals(PassKind.PUSH, g.clips[0].pass!!.kind) }
        // Cerrado y vuelto a abrir, sigue ahí y vuelve a aplicarse.
        val otra = VideoProjects.load(p.id).project!!; assertEquals(PassKind.PUSH, otra.edit.clips[0].pass!!.kind); assertEquals(14 * S, otra.edit.move(0, 1).duration); assertEquals(1, otra.edit.move(0, 1).laps.count { it > 0 }) }

    /** Dividir no acorta una transición sin decirlo; quitar lo de antes sí se puede ahí. */
    @Test fun dividirJuntoAUnaTransicion() {
        val e = p.edit.con(1, 1.0); val f = { _: String -> S / 30 }; assertNull(e.split(4 * S + S / 2, f)); assertNotNull(e.halved(4 * S + S / 2, f)); assertNull(e.split(3 * S + S * 95 / 100, f), "tampoco donde sale el de antes")
        val x = e.split(5 * S + S / 2, f)!!; assertEquals(e.duration, x.duration); assertEquals(listOf(0L, S, 0L, 0L), x.laps)
    }

    /** Un trozo corto entre dos cortes se sigue pudiendo tocar. */
    @Test fun losBotonesDejanSitio() { val e = VideoEdit(listOf(5.0, 1.2, 5.0).mapIndexed { i, d -> com.allthis.ios.data.VideoClip(i + 1, "a.mov", 0, (d * S).toLong()) }); fun n(dp: Float): Int { return com.allthis.ios.data.VideoStrip(e, 0, 400f, dp / S).seams(48f).size }
        assertEquals(0, n(48f)); assertEquals(2, n(61f)) }

    @Test fun conUnSoloTrozo() { p = p.copy(history = VideoHistory(listOf(p.edit.remove(2).remove(1)))); VideoProjects.save(p).getOrThrow(); en { toca("editor-grupo-montaje"); acercaA("editor-grupo-transicion"); assertEquals("No disponible", onNodeWithTag("editor-grupo-transicion").fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)) } }

    @Test fun capturas() { if (System.getenv("SIN_CAPTURAS") != null) return; p = p.copy(history = VideoHistory(listOf(p.edit.con(1, 0.6, PassKind.PUSH).con(2, 0.6, PassKind.CIRCLE)))); VideoProjects.save(p).getOrThrow()
        for ((w, letra) in listOf(320 to 1f, 320 to 2f, 430 to 1f, 430 to 2f)) en(w, if (w == 320) 568 else 932, letra, 2f) {
            fun foto(n: String) { waitForIdle(); Thread.sleep(400); waitForIdle(); File(out, "transiciones-$n-$w-${(letra * 100).toInt()}.png").writeBytes(Image.makeFromBitmap(captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
            va(5 * S); foto("linea"); toca("editor-grupo-montaje"); toca("editor-grupo-transicion"); foto("panel"); lleva("transicion-dura"); foto("duracion") } }
}
