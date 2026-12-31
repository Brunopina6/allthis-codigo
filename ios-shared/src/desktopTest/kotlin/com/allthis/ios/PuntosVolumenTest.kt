package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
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
import com.allthis.ios.data.VideoAudio
import com.allthis.ios.data.VideoClip
import com.allthis.ios.data.VideoEdit
import com.allthis.ios.data.VideoEngine
import com.allthis.ios.data.VideoLevel
import com.allthis.ios.data.VideoPicker
import com.allthis.ios.data.VideoPlan
import com.allthis.ios.data.VideoProject
import com.allthis.ios.data.VideoProjects
import com.allthis.ios.data.VideoShelf
import com.allthis.ios.data.VideoSource
import com.allthis.ios.data.VideoSpot
import com.allthis.ios.data.Ducking
import com.allthis.ios.data.PassKind
import com.allthis.ios.data.VideoPass
import com.allthis.ios.data.VideoSound
import com.allthis.ios.data.VideoTalk
import com.allthis.ios.data.VideoTop
import com.allthis.ios.data.apart
import com.allthis.ios.data.passed
import com.allthis.ios.data.splitTop
import com.allthis.ios.data.hear
import com.allthis.ios.data.levelAt
import com.allthis.ios.data.liftOf
import com.allthis.ios.data.loopSound
import com.allthis.ios.data.sound
import com.allthis.ios.data.splitSound
import com.allthis.ios.data.swapSound
import com.allthis.ios.data.trimSound
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Bloque 4j: puntos de volumen. Las cuentas, el guardado y la pantalla; que iOS lo haga sonar así lo prueba el iPhone simulado (VideoCases.kt). */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class PuntosVolumenTest {
    private val f = VideoFicticio(); private lateinit var p: VideoProject; private val out = File("build/capturas-editor").apply { mkdirs() }
    private val a = VideoSource("video-1-1.mov", 1920, 1080, 20 * S, 30f, true); private val au = VideoAudio("audio-1-1.m4a", 20 * S)
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-niveles").toFile().path); VideoEngine.fake = f; p = VideoProjects.create(listOf(archivo(6.0), archivo(4.0)), "Ficticio", 1000).first.getOrThrow() }
    @After fun luego() { VideoPicker.choice = emptyList(); VideoShelf.heard(p.id); VideoEngine.fake = null }
    private fun puntos(vararg l: Pair<Long, Float>) = l.map { VideoLevel(it.first, it.second) }
    private fun vol(l: List<VideoPlan.Ramp>, t: Long): Float { val r = l.first { t >= it.at && t < it.at + it.length }; return r.a + (r.b - r.a) * ((t - r.at).toDouble() / r.length).toFloat() }
    private fun VideoEdit.plan() = VideoPlan.of(this, listOf(a))!!
    private fun cubre(l: List<VideoPlan.Ramp>, long: Long) { var t = 0L; for (r in l) { assertEquals(t, r.at); assertTrue(r.length > 0 && r.a in 0f..1f && r.b in 0f..1f); t += r.length }; assertEquals(long, t) }

    @Test fun vaSoloDeUnoAOtro() {
        val c = VideoClip(1, a.file, 2 * S, 12 * S, volume = 0.5f, levels = puntos(4 * S to 1f, 6 * S to 0f, 8 * S to 0.5f)); val r = VideoEdit(listOf(c)).plan().parts[0].ramps; cubre(r, 10 * S)
        for ((t, v) in listOf(0L to 0.5f, 2 * S to 0.5f, 3 * S to 0.25f, 4 * S to 0f, 5 * S to 0.125f, 6 * S to 0.25f, 9 * S to 0.25f)) assertEquals(v, vol(r, t), 0.001f, "${t / S} s")
        // Con un fundido a la vez no es una recta: se parte y casi no se nota.
        val x = VideoEdit(listOf(c.copy(volume = 1f, fadeIn = 4 * S))).plan().parts[0].ramps; cubre(x, 10 * S); for (n in 0..39) { val t = n * S / 10; val want = t / (4f * S) * c.levels.levelAt(2 * S + t); assertEquals(want, vol(x, t), 0.01f) }
    }
    /** Al recortar, dividir o cambiar la velocidad, cada punto sigue en lo que sonaba ahí. */
    @Test fun siguenEnSuSitio() {
        val c = VideoClip(1, a.file, 0, 10 * S, levels = puntos(2 * S to 1f, 8 * S to 0f)); val e = VideoEdit(listOf(c)); val era = e.plan().parts[0].ramps
        val d = e.split(5 * S) { 8000 }!!.plan(); for (n in 0..99) { val t = n * S / 10; val q = d.parts.last { it.start <= t }; assertEquals(vol(era, t), vol(q.ramps, t - q.start), 0.001f) }
        val r = e.trim(0, 4 * S, 10 * S, a).plan().parts[0].ramps; assertEquals(vol(era, 5 * S), vol(r, S), 0.001f); val v = e.speed(0, 2f).plan().parts[0].ramps; cubre(v, 5 * S); assertEquals(vol(era, 6 * S), vol(v, 3 * S), 0.001f)
        val m = VideoEdit(listOf(VideoClip(1, a.file, 0, 20 * S))).sound(au, 0.8f).hear(1) { it.copy(levels = puntos(2 * S to 1f, 8 * S to 0f)) }; val s = m.plan().heard[0].ramps
        val q = m.splitSound(1, 5 * S)!!.plan().heard; assertEquals(vol(s, 6 * S), vol(q[1].ramps, S), 0.001f); val z = m.trimSound(1, true, 3 * S, au.duration).plan().heard[0]; assertEquals(vol(s, 4 * S), vol(z.ramps, S), 0.001f)
        assertEquals(m, m.loopSound(1, true), "repetido no se sabría en qué vuelta va cada punto"); assertTrue(m.swapSound(1, au).sounds[0].levels.isEmpty())
        // Separado del vídeo, suena igual.
        val l = e.liftOf(1, false, listOf(a))!!; val w = e.apart(l.copy(lead = S / 2), VideoAudio("audio-1-2.m4a", l.long - S / 2), listOf(a))!!.plan().heard[0]; assertEquals(S / 2, w.start); for (n in 1..90) { val t = n * S / 10; assertEquals(vol(era, t + S / 2), vol(w.ramps, t), 0.002f) }
    }
    @Test fun loRaroSeArregla() { val c = VideoClip(1, a.file, 0, 10 * S, levels = List(60) { VideoLevel((60 - it) * S / 10, 9f) } + VideoLevel(S, Float.NaN) + VideoLevel(Long.MIN_VALUE, -1f)).clamped(); assertEquals(VideoLevel.MOST, c.levels.size); assertEquals(c.levels.sortedBy { it.at }.distinctBy { it.at }, c.levels); assertTrue(c.levels.all { it.v in 0f..1f }); cubre(VideoEdit(listOf(c)).plan().parts[0].ramps, 10 * S) }
    @Test fun versionSoloSiHacenFalta() { fun v() = Regex("\"version\":(\\d+)").findAll(File(VideoProjects.dir(p.id), VideoProjects.FILE).readText()).last().groupValues[1]
        assertTrue("levels" !in File(VideoProjects.dir(p.id), VideoProjects.FILE).readText()); val q = p.copy(history = p.history.push(p.edit.dress(0) { it.copy(levels = puntos(S to 0.5f)) })); VideoProjects.save(q).getOrThrow(); assertEquals("14", v()); assertEquals(q.edit, VideoProjects.load(p.id).project!!.edit) }

    @Test fun versionConCualquiera() { val t = p.edit.dress(0) { it.copy(levels = puntos(S to 0.5f)) }; assertEquals(14, p.copy(history = p.history.push(t).push(p.edit)).needs, "también si se ha deshecho"); assertTrue(p.needs < 14)
        val top = p.edit.copy(tops = listOf(VideoTop(p.edit.clips[1].copy(id = 1, levels = puntos(S to 0.5f)), 1, 0))); assertEquals(14, p.copy(history = p.history.push(top)).needs); assertEquals(14, p.copy(history = p.history.push(p.edit.sound(au, 1f).hear(1) { it.copy(levels = puntos(S to 0.5f)) })).needs) }
    @Test fun enUnVideoDeEncimaYConVelocidad() {
        val c = VideoClip(1, a.file, 0, 10 * S); val e = VideoEdit(listOf(c), tops = listOf(VideoTop(c.copy(from = 2 * S, to = 6 * S, speed = 2f, levels = puntos(2 * S to 1f, 6 * S to 0f)), 1, S))); val r = e.plan().tops[0].part.ramps; cubre(r, 2 * S); assertEquals(0.5f, vol(r, S), 0.001f)
        // Dividido y separado a esa velocidad, lo mismo.
        val d = e.splitTop(1, 2 * S, 8000)!!.plan().tops; assertEquals(0.75f, vol(d[0].part.ramps, S / 2), 0.001f); assertEquals(0.25f, vol(d[1].part.ramps, S / 2), 0.001f)
        val l = e.liftOf(1, true, listOf(a))!!; val w = e.apart(l, VideoAudio("audio-1-2.m4a", l.long), listOf(a))!!.plan().heard.single(); assertEquals(S, w.start); for (n in 1..19) assertEquals(vol(r, n * S / 10), vol(w.ramps, n * S / 10), 0.002f)
    }
    /** Una voz callada con sus puntos no baja lo demás. Y bajando y cambiando a la vez, es el producto. */
    @Test fun alHablar() {
        val v = VideoAudio("audio-2.m4a", 20 * S, talk = listOf(VideoTalk(3 * S, 5 * S), VideoTalk(10 * S, 12 * S))); val m = VideoSound(1, v.file, 0, 20 * S, voice = true)
        assertEquals(2, Ducking.spoken(listOf(m), listOf(v), 20 * S).size); assertEquals(listOf(VideoTalk(10 * S, 12 * S)), Ducking.spoken(listOf(m.copy(levels = puntos(2 * S to 0f, 6 * S to 0f, 7 * S to 1f))), listOf(v), 20 * S))
        val r = Ducking.under(0, listOf(VideoPlan.Ramp(0, S, 0f, 1f)), listOf(0L to 0.2f, S to 1f)); cubre(r, S); for (n in 0..19) { val t = n * S / 20; val u = n / 20f; assertEquals(u * (0.2f + 0.8f * u), vol(r, t), 0.015f) }
    }

    // --- En la pantalla ---
    private val g get() = VideoProjects.load(p.id).project!!.edit
    private fun en(w: Int = 390, alto: Int = 844, letra: Float = 1f, px: Float = 1f, block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) {
        val store = Store().apply { update { it.copy(themeKey = "sage", animationsOn = false) } }; setContent { EnHiloInterfaz { AllThisIosApp(store, Screen.VideoProject(p.id)) } }; waitForIdle(); block() }
    private fun SkikoComposeUiTest.hay(t: String) = onAllNodesWithTag(t).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.toca(t: String) { onNodeWithTag(t).let { n -> runCatching { n.performScrollTo() }; n.performClick() }; waitForIdle() }
    private fun SkikoComposeUiTest.va(t: Long) { onNodeWithTag("video-linea").performSemanticsAction(SemanticsActions.SetProgress) { it(t.toFloat()) }; waitForIdle() }
    private fun SkikoComposeUiTest.pon(t: String, v: Float) { onNodeWithTag(t).performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(v) }; waitForIdle() }
    private fun trae(seg: Double) { val t = System.currentTimeMillis(); VideoPicker.choice = listOf(audio(seg)); VideoShelf.pickMusic(p, VideoSpot(), kotlinx.coroutines.Dispatchers.Default); while (VideoShelf.state.value.busy) { check(System.currentTimeMillis() - t < 15_000); Thread.sleep(10) } }

    @Test fun enUnTrozo() = en {
        va(S); toca("editor-grupo-montaje"); toca("video-puntos"); toca("nivel-poner"); assertEquals(puntos(S to 1f), g.clips[0].levels); val planes = f.t.planes.size
        va(3 * S); pon("nivel", 20f); assertEquals(puntos(S to 1f, 3 * S to 0.2f), g.clips[0].levels); assertEquals(planes, f.t.planes.size, "se oye sin preparar otra vez el vídeo"); assertEquals(0.6f, vol(f.t.aspectos.last().parts[0].ramps, 2 * S), 0.01f)
        // El mismo punto se cambia, no se añade otro; y se va a uno tocándolo.
        pon("nivel", 50f); assertEquals(2, g.clips[0].levels.size); toca("nivel-1"); assertTrue(hay("nivel-borrar")); toca("nivel-borrar"); assertEquals(puntos(3 * S to 0.5f), g.clips[0].levels); toca("editor-deshacer"); assertEquals(2, g.clips[0].levels.size); toca("nivel-todos"); assertTrue(g.clips[0].levels.isEmpty())
    }
    /** Arrastrar es un solo paso, aunque sean muchos valores. */
    @Test fun unPasoPorGesto() = en { va(S); toca("editor-grupo-montaje"); toca("video-puntos"); val n = VideoProjects.load(p.id).project!!.history.states.size
        onNodeWithTag("nivel").performScrollTo().performTouchInput { down(center); repeat(8) { moveBy(androidx.compose.ui.geometry.Offset(-8f, 0f)) }; up() }; waitForIdle(); assertEquals(1, g.clips[0].levels.size); assertTrue(g.clips[0].levels[0].v < 0.6f); assertEquals(n + 1, VideoProjects.load(p.id).project!!.history.states.size) }
    /** Donde se cruzan dos trozos se sigue con el que era. */
    @Test fun enUnaTransicion() { VideoProjects.save(p.copy(history = p.history.push(p.edit.dress(0) { it.copy(levels = puntos(11 * S / 2 to 0.5f)) }.passed(1, VideoPass(PassKind.DISSOLVE, S))))).getOrThrow(); en {
        va(S); toca("editor-grupo-montaje"); toca("video-puntos"); toca("nivel-1"); assertTrue(hay("nivel-cruce")); assertTrue(hay("nivel-borrar")); pon("nivel", 20f); assertEquals(puntos(11 * S / 2 to 0.2f), g.clips[0].levels); assertTrue(g.clips[1].levels.isEmpty()); toca("nivel-borrar"); assertTrue(g.clips[0].levels.isEmpty()); va(7 * S); toca("nivel-poner"); assertEquals(1, g.clips[1].levels.size); assertTrue(g.clips[0].levels.isEmpty()) } }
    /** Un punto en lo recortado se puede quitar, y no ocupa el sitio de otro. */
    @Test fun enLoRecortado() { VideoProjects.save(p.copy(history = p.history.push(p.edit.dress(0) { it.copy(levels = puntos(5 * S to 0.5f)) }.trim(0, 0, 3 * S, p.sources[0])))).getOrThrow(); en {
        va(S); toca("editor-grupo-montaje"); toca("video-puntos"); assertTrue(hay("nivel-recortados")); toca("nivel-todos"); assertTrue(g.clips[0].levels.isEmpty()) }
        val l = List(VideoLevel.MOST) { VideoLevel(4 * S + it * S / 40, 0.5f) }; VideoProjects.save(p.copy(history = p.history.push(p.edit.dress(0) { it.copy(levels = l) }.trim(0, 0, 3 * S, p.sources[0])))).getOrThrow(); en {
            va(S); toca("editor-grupo-montaje"); toca("video-puntos"); pon("nivel", 90f); assertEquals(listOf(VideoLevel(S, 0.9f), l[0]), g.clips[0].levels) } }
    @Test fun enUnAudio() { trae(5.0); en {
        toca("editor-grupo-audio"); toca("audio-puntos"); toca("nivel-poner"); va(2 * S); pon("nivel", 30f); assertEquals(puntos(0L to 1f, 2 * S to 0.3f), g.sounds[0].levels); assertTrue("con 2 puntos de volumen" in onNodeWithTag("video-audio-1").fetchSemanticsNode().config[SemanticsProperties.ContentDescription].joinToString())
        va(8 * S); assertTrue(hay("nivel-fuera")); toca("editor-listo"); assertEquals("No disponible", onNodeWithTag("audio-repetir").fetchSemanticsNode().config[SemanticsProperties.StateDescription]) } }
    @Test fun enUnVideoDeEncima() = en { toca("editor-grupo-encima"); VideoPicker.choice = listOf(archivo(3.0)); toca("encima-anadir"); waitUntil(timeoutMillis = 15_000) { g.tops.size == 1 && !VideoShelf.state.value.busy }; waitForIdle(); va(S); toca("encima-puntos"); pon("nivel", 40f); assertEquals(puntos(S to 0.4f), g.tops[0].clip.levels) }

    @Test fun capturas() { if (System.getenv("SIN_CAPTURAS") != null) return
        for ((n, w, h, letra) in listOf(listOf("430", 430, 932, 1f), listOf("320", 320, 568, 1f), listOf("320-200", 320, 568, 2f))) { antes(); trae(8.0); en(w as Int, h as Int, letra as Float, 2f) {
            fun foto(t: String) { waitForIdle(); File(out, "niveles_${n}_$t.png").writeBytes(Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
            toca("editor-grupo-audio"); onNodeWithTag("audio-puntos").performScrollTo(); foto("herramienta"); toca("audio-puntos"); foto("vacio"); for ((t, v) in listOf(S / 2 to 100f, S to 25f, 2 * S to 25f, 5 * S / 2 to 100f)) { va(t); pon("nivel", v); if (v == 100f) onNodeWithTag("nivel-poner").let { if (hay("nivel-poner")) it.performClick() } }; va(3 * S / 2); foto("puntos")
        } } }
}
