package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.allthis.ios.VideoFicticio.Companion.S
import com.allthis.ios.VideoFicticio.Companion.archivo
import com.allthis.ios.VideoFicticio.Companion.audio
import com.allthis.ios.data.Store
import com.allthis.ios.data.ToneBand
import com.allthis.ios.data.ToneFilter
import com.allthis.ios.data.ToneLine
import com.allthis.ios.data.VideoAudio
import com.allthis.ios.data.VideoClip
import com.allthis.ios.data.VideoEdit
import com.allthis.ios.data.VideoEngine
import com.allthis.ios.data.VideoPicker
import com.allthis.ios.data.VideoPlan
import com.allthis.ios.data.VideoProject
import com.allthis.ios.data.VideoProjects
import com.allthis.ios.data.VideoShelf
import com.allthis.ios.data.VideoSource
import com.allthis.ios.data.VideoSpot
import com.allthis.ios.data.VideoEq
import com.allthis.ios.data.VideoTop
import com.allthis.ios.data.apart
import com.allthis.ios.data.hear
import com.allthis.ios.data.liftOf
import com.allthis.ios.data.loopSound
import com.allthis.ios.data.sound
import com.allthis.ios.data.splitSound
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Bloque 4j: ecualizador. El filtro muestra a muestra, el guardado y la pantalla; que iOS lo use así lo prueba el iPhone simulado (VideoCases.kt). */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class EcualizadorTest {
    private val f = VideoFicticio(); private lateinit var p: VideoProject; private val out = File("build/capturas-editor").apply { mkdirs() }
    private val a = VideoSource("video-1-1.mov", 1920, 1080, 20 * S, 30f, true); private val au = VideoAudio("audio-1-1.m4a", 20 * S); private val voz = VideoEq(-6f, -2f, 1f, 4f, 2f)
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-tono").toFile().path); VideoEngine.fake = f; p = VideoProjects.create(listOf(archivo(6.0), archivo(4.0)), "Ficticio", 1000).first.getOrThrow() }
    @After fun luego() { VideoPicker.choice = emptyList(); VideoShelf.heard(p.id); VideoEngine.fake = null }

    // --- El filtro ---
    private fun onda(hz: Double, n: Int, rate: Double = 48_000.0, v: Double = 0.2) = FloatArray(n) { (v * sin(2 * PI * hz * it / rate)).toFloat() }
    /** Lo que suena [hz] en la segunda mitad, en dB sobre [v]. */
    private fun mide(x: FloatArray, hz: Double, rate: Double = 48_000.0, v: Double = 0.2): Double { val m = x.size / 2; var re = 0.0; var im = 0.0; var sum = 0.0
        for (i in 0 until m) { val w = 0.5 - 0.5 * cos(2 * PI * (i + 0.5) / m); sum += w; val q = 2 * PI * hz * (i + m) / rate; re += x[i + m] * w * cos(q); im += x[i + m] * w * sin(q) }; return 20 * log10(2 * sqrt(re * re + im * im) / sum / v) }
    private fun pasa(t: VideoEq, x: FloatArray, rate: Double = 48_000.0): FloatArray { val q = ToneFilter(rate, 1, t); return FloatArray(x.size) { q.next(0, x[it]) } }

    @Test fun cadaBandaHaceLoSuyo() {
        for (b in ToneBand.entries) for (db in listOf(-12f, 6f)) { val t = VideoEq().with(b, db); val hz = when (b) { ToneBand.LOW -> 25.0; ToneBand.HIGH -> 18_000.0; else -> b.hz }
            assertEquals(db.toDouble(), mide(pasa(t, onda(hz, 96_000)), hz), 0.35, "$b a $db: en lo suyo, entera"); val lejos = if (b.ordinal < 2) 9_000.0 else 40.0; assertEquals(0.0, mide(pasa(t, onda(lejos, 96_000)), lejos), 0.4, "$b a $db: lejos, nada") }
        // El de verdad hace lo que dice la fórmula, que es con lo que compara el simulador.
        for ((_, t) in VideoEq.ready) for (hz in listOf(60.0, 220.0, 500.0, 800.0, 1300.0, 5_000.0, 12_000.0)) for (rate in listOf(44_100.0, 48_000.0)) assertEquals(ToneFilter.gain(t, hz, rate), mide(pasa(t, onda(hz, 96_000, rate), rate), hz, rate), 0.05, "$t a $hz Hz")
    }
    @Test fun nuncaSeDesboca() {
        val azar = java.util.Random(7); for (rate in listOf(8_000.0, 16_000.0, 22_050.0, 44_100.0, 48_000.0, 96_000.0)) for (t in listOf(VideoEq(12f, 12f, 12f, 12f, 12f), VideoEq(-12f, -12f, -12f, -12f, -12f), VideoEq(12f, -12f, 12f, -12f, 12f))) {
            val y = pasa(t, FloatArray(200_000) { if (it < 100_000) azar.nextFloat() * 2 - 1 else 0f }, rate); assertTrue(y.all { it.isFinite() && abs(it) <= 1f }, "$rate $t"); assertTrue(y.takeLast(1000).all { abs(it) < 1e-6f }, "al callar, calla") }
    }
    /** Lo que cabe no se toca; lo que se pasa se aprieta sin salirse, y siempre va a más. */
    @Test fun elTopeSuave() { for (n in -90..90) assertEquals(n / 100.0, ToneFilter.soft(n / 100.0)); var era = 0.0; for (n in 0..400) { val v = ToneFilter.soft(n / 100.0); assertTrue(v >= era && v <= 1.0); assertEquals(-v, ToneFilter.soft(-n / 100.0), 1e-12); era = v } }
    /** En una pista con varios trozos, cada uno con lo suyo; da igual en qué bloques lo pida iOS. */
    @Test fun cadaTramoConLoSuyo() {
        val x = onda(500.0, 48_000 * 4); val cut = VideoEq(mid = -12f, warm = -6f); val up = VideoEq(low = 6f, warm = 4f); fun linea() = ToneLine(listOf(ToneLine.Span(S, 2 * S, cut), ToneLine.Span(2 * S, 3 * S, up))).also { it.ready(48_000.0, 1) }
        fun pide(bloques: List<Int>, step: Double = 1 / 48_000.0): FloatArray { val l = linea(); val y = x.copyOf(); var at = 0; var i = 0; while (at < y.size) { val n = minOf(bloques[i++ % bloques.size], y.size - at); l.over(at * step, step, n) { u, w -> for (k in u until w) y[at + k] = l.next(0, k, y[at + k]) }; at += n }; return y }
        val y = pide(listOf(4096)); for (o in listOf(listOf(1), listOf(1024, 37, 5000), listOf(192_000))) assertTrue(y.contentEquals(pide(o)), "$o")
        for (k in 0 until 48_000) { assertEquals(x[k], y[k]); if (k >= 480) assertEquals(x[k + 144_000], y[k + 144_000]) }
        fun nivel(s: Int) = mide(y.copyOfRange(s * 48_000, (s + 1) * 48_000), 500.0)
        assertEquals(ToneFilter.gain(cut, 500.0), nivel(1), 0.1); assertEquals(ToneFilter.gain(up, 500.0), nivel(2), 0.1); assertTrue((48_100 until 48_200).any { y[it] != x[it] }); assertEquals(x[47_999], y[47_999])
        // Con la pista estirada, el tramo sigue a la hora de la pista y no a la cuenta de muestras.
        val z = pide(listOf(4096), 0.5 / 48_000); assertEquals(x[95_999], z[95_999]); assertTrue((96_100 until 96_200).any { z[it] != x[it] })
    }
    /** Dividir sin tocar nada más no se oye; y donde cambia el tono, entra o sale, la onda no da un salto. */
    @Test fun sinChasquidos() {
        val hz = 60.0; val x = FloatArray(48_000 * 4) { (0.3 * cos(2 * PI * hz * it / 48_000)).toFloat() }; val low = VideoEq(low = -12f); val high = VideoEq(low = 12f)
        fun pasa(vararg l: ToneLine.Span): FloatArray { val q = ToneLine(l.toList()).also { it.ready(48_000.0, 1) }; val y = x.copyOf(); q.over(0.0, 1 / 48_000.0, y.size) { a, b -> for (k in a until b) y[k] = q.next(0, k, y[k]) }; return y }
        fun salto(y: FloatArray) = (1 until y.size).maxOf { abs(y[it] - y[it - 1]) }
        for (t in listOf(low, high)) assertTrue(pasa(ToneLine.Span(0, 4 * S, t)).contentEquals(pasa(ToneLine.Span(0, S, t), ToneLine.Span(S, 2 * S, t), ToneLine.Span(2 * S, 4 * S, t))), "$t dividido")
        // Un filtro recién puesto saltaba 0,23 o 0,52 de una muestra a la siguiente.
        for ((n, l) in listOf("de uno a otro" to listOf(ToneLine.Span(0, S, low), ToneLine.Span(S, 2 * S, high), ToneLine.Span(2 * S, 4 * S, low)), "entra y sale" to listOf(ToneLine.Span(S, 2 * S, high), ToneLine.Span(3 * S, 4 * S, low)), "muy corto" to listOf(ToneLine.Span(S, S + S / 200, high), ToneLine.Span(S + S / 200, 2 * S, low)))) assertTrue(salto(pasa(*l.toTypedArray())) < 0.012f, "$n: ${salto(pasa(*l.toTypedArray()))}")
    }
    /** Un dato que no es un número no deja mudo lo que sigue. */
    @Test fun unDatoMaloNoLoEstropea() { val q = ToneFilter(48_000.0, 1, voz); q.next(0, Float.NaN); q.next(0, Float.POSITIVE_INFINITY); for (v in onda(500.0, 100)) assertTrue(q.next(0, v).isFinite()) }
    @Test fun dosCanalesNoSeMezclan() { val q = ToneFilter(48_000.0, 2, voz); val x = onda(700.0, 9_000); val solo = pasa(voz, x); for (k in x.indices) { assertEquals(solo[k], q.next(0, x[k])); assertEquals(0f, q.next(1, 0f)) } }

    // --- El montaje ---
    private fun VideoEdit.plan() = VideoPlan.of(this, listOf(a))!!
    @Test fun vaConSuSonido() {
        val e = VideoEdit(listOf(VideoClip(1, a.file, 0, 10 * S, tone = voz))).sound(au, 1f).hear(1) { it.copy(tone = voz) }; val v = e.plan(); assertEquals(voz, v.parts[0].tone); assertEquals(voz, v.heard[0].tone)
        assertTrue(e.split(5 * S) { 8000 }!!.plan().parts.all { it.tone == voz }); assertTrue(e.splitSound(1, 5 * S)!!.plan().heard.all { it.tone == voz }); assertEquals(voz, e.speed(0, 2f).plan().parts[0].tone); assertEquals(voz, e.loopSound(1, true).plan().heard[0].tone)
        val l = e.liftOf(1, false, listOf(a))!!; assertEquals(voz, e.apart(l, VideoAudio("audio-1-2.m4a", l.long), listOf(a))!!.sounds.last().tone, "separado, suena igual")
        val t = VideoEdit(listOf(VideoClip(1, a.file, 0, 10 * S)), tops = listOf(VideoTop(VideoClip(1, a.file, 0, 2 * S, tone = voz), 1, S))); assertEquals(voz, t.plan().tops[0].part.tone)
        assertTrue(v.sameCuts(e.dress(0) { it.copy(tone = null) }.hear(1) { it.copy(tone = null) }.plan()), "cambiarlo no prepara otra vez el vídeo")
    }
    @Test fun loRaroSeArregla() { assertNull(VideoEq().tidy()); assertEquals(VideoEq(12f, -12f, 0f), VideoEq(99f, -99f, Float.NaN).tidy()); assertNull(VideoClip(1, a.file, 0, S, tone = VideoEq()).clamped().tone); assertTrue(VideoEq.ready.all { (_, t) -> t.flat || t.tidy() == t }) }
    @Test fun versionSoloSiHaceFalta() { fun texto() = File(VideoProjects.dir(p.id), VideoProjects.FILE).readText()
        fun v() = Regex("\"version\":(\\d+)").findAll(texto()).last().groupValues[1]
        assertTrue("tone" !in texto()); assertTrue(p.needs < 15); val q = p.copy(history = p.history.push(p.edit.dress(0) { it.copy(tone = voz) })); VideoProjects.save(q).getOrThrow(); assertEquals("15", v()); assertEquals(q.edit, VideoProjects.load(p.id).project!!.edit)
        assertEquals(15, p.copy(history = p.history.push(p.edit.sound(au, 1f).hear(1) { it.copy(tone = voz) })).needs); assertEquals(15, p.copy(history = p.history.push(p.edit.copy(tops = listOf(VideoTop(p.edit.clips[1].copy(id = 1, tone = voz), 1, 0))))).needs) }

    // --- En la pantalla ---
    private val g get() = VideoProjects.load(p.id).project!!.edit
    private fun en(w: Int = 390, alto: Int = 844, letra: Float = 1f, px: Float = 1f, block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) {
        val store = Store().apply { update { it.copy(themeKey = "sage", animationsOn = false) } }; setContent { EnHiloInterfaz { AllThisIosApp(store, Screen.VideoProject(p.id)) } }; waitForIdle(); block() }
    private fun SkikoComposeUiTest.hay(t: String) = onAllNodesWithTag(t).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.toca(t: String) { onNodeWithTag(t).let { n -> runCatching { n.performScrollTo() }; n.performClick() }; waitForIdle() }
    private fun SkikoComposeUiTest.pon(t: String, v: Float) { onNodeWithTag(t).performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(v) }; waitForIdle() }
    private fun trae(seg: Double) { val t = System.currentTimeMillis(); VideoPicker.choice = listOf(audio(seg)); VideoShelf.pickMusic(p, VideoSpot(), kotlinx.coroutines.Dispatchers.Default); while (VideoShelf.state.value.busy) { check(System.currentTimeMillis() - t < 15_000); Thread.sleep(10) } }

    @Test fun enUnTrozo() = en {
        toca("editor-grupo-montaje"); toca("video-tono"); val planes = f.t.planes.size; toca("tono-hecho-1"); assertEquals(VideoEq.ready[1].second, g.clips[0].tone); assertNull(g.clips[1].tone); assertEquals(planes, f.t.planes.size, "se oye sin preparar otra vez el vídeo"); assertEquals(g.clips[0].tone, f.t.aspectos.last().parts[0].tone)
        toca("tono-MID"); pon("tono", -5f); assertEquals(VideoEq.ready[1].second.copy(mid = -5f), g.clips[0].tone); toca("editor-deshacer"); assertEquals(VideoEq.ready[1].second, g.clips[0].tone); toca("tono-hecho-0"); assertNull(g.clips[0].tone)
    }
    /** Arrastrar es un solo paso, y pasar por cero no lo suelta. */
    @Test fun unPasoPorGesto() = en { toca("editor-grupo-montaje"); toca("video-tono"); val n = VideoProjects.load(p.id).project!!.history.states.size
        onNodeWithTag("tono").performScrollTo().performTouchInput { down(center); moveBy(Offset(40f, 0f)); moveBy(Offset(-40f, 0f)); repeat(8) { moveBy(Offset(-8f, 0f)) }; up() }; waitForIdle(); assertTrue(assertNotNull(g.clips[0].tone).low < -2f); assertEquals(n + 1, VideoProjects.load(p.id).project!!.history.states.size) }
    @Test fun enUnAudioYEncima() { trae(5.0); en { toca("editor-grupo-audio"); toca("audio-tono"); toca("tono-hecho-2"); assertEquals(VideoEq.ready[2].second, g.sounds[0].tone) }
        en { toca("editor-grupo-encima"); VideoPicker.choice = listOf(archivo(3.0)); toca("encima-anadir"); waitUntil(timeoutMillis = 15_000) { g.tops.size == 1 && !VideoShelf.state.value.busy }; waitForIdle(); toca("encima-tono"); toca("tono-HIGH"); pon("tono", 4f); assertEquals(VideoEq(high = 4f), g.tops[0].clip.tone) } }
    /** Si el iPhone no puede ponerlo, se dice al oírlo; al quitarlo, ya no. */
    @Test fun siNoSePuedeSeDice() = en { toca("editor-grupo-montaje"); toca("video-tono"); toca("tono-hecho-1"); assertTrue(!hay("tono-falla")); runOnIdle { f.t.untoned = true }; toca("video-reproducir"); runOnIdle { f.t.time(S / 2) }; waitForIdle(); assertTrue(hay("tono-falla")); f.t.untoned = false; toca("tono-hecho-0"); assertTrue(!hay("tono-falla")) }
    @Test fun calladoLoDice() { VideoProjects.save(p.copy(history = p.history.push(p.edit.dress(0) { it.copy(volume = 0f) }))).getOrThrow(); en { toca("editor-grupo-montaje"); toca("video-tono"); assertTrue(hay("tono-no")) } }

    @Test fun capturas() { if (System.getenv("SIN_CAPTURAS") != null) return
        for ((n, w, h, letra) in listOf(listOf("430", 430, 932, 1f), listOf("320", 320, 568, 1f), listOf("320-200", 320, 568, 2f))) { antes(); en(w as Int, h as Int, letra as Float, 2f) {
            fun foto(t: String) { waitForIdle(); File(out, "tono_${n}_$t.png").writeBytes(Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
            toca("editor-grupo-montaje"); onNodeWithTag("video-tono").performScrollTo(); foto("herramienta"); toca("video-tono"); foto("vacio"); toca("tono-hecho-1"); toca("tono-CLEAR"); foto("voz") } } }
}
