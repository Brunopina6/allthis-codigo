package com.allthis.ios

import com.allthis.ios.data.CaseFilm
import com.allthis.ios.data.CaseFrame
import com.allthis.ios.data.CaseSound
import com.allthis.ios.data.CaseTake
import com.allthis.ios.data.VideoAudio
import com.allthis.ios.data.VideoCases
import com.allthis.ios.data.VideoLab
import com.allthis.ios.data.VideoPlan
import com.allthis.ios.data.VideoSlope
import com.allthis.ios.data.VideoSource
import com.allthis.ios.data.VideoTime
import org.junit.Test
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Las cuentas de VideoCases.kt contra un motor ideal que hace justo lo que dice el plan: bien, no puede haber fallos; con un defecto a propósito, tiene que
 * notarse. No dice nada de AVFoundation: eso lo prueba el iPhone simulado.
 */
class CasosDeVideoTest {
    private enum class Flaw { NONE, SWAPPED, LATE, SLIDES, NO_RAMP, BLACK, OLD_MIX, PITCH, LEAK, LONG_MUSIC, SHIFTED, REPEATS, NO_RIGHT, /** Como iOS en 52423345514: el volumen se desliza de un trozo al siguiente. */ GLIDES, /** Y se pierde el sonido de lo acelerado. */ MUTE_FAST, HOLES, /** El sonido añadido, siempre desde el principio de su archivo o del vídeo. */ FROM_ZERO, START_ZERO, /** Un hueco de 15 ms donde empieza cada uno. */ GAP }
    private class Ideal(val flaw: Flaw) : VideoLab {
        private val s = VideoTime.SECOND.toDouble(); private val films = mutableMapOf<String, CaseFilm>(); private val songs = mutableMapOf<String, Pair<Int, Double>>()
        override fun film(f: CaseFilm): VideoSource { films[f.file] = f; return VideoSource(f.file, CaseFrame.W, CaseFrame.H, f.seconds * VideoTime.SECOND, 30f, f.hz != null) }
        override fun wav(file: String, hz: Int, seconds: Int, from: Double): VideoAudio { songs[file] = hz to from; return VideoAudio(file, seconds * VideoTime.SECOND) }
        private fun picture(at: Long, corners: String, n: Int, plus: Int = 0): CaseFrame { val px = CaseFrame.paint(corners, n); return CaseFrame.of(at) { x, y -> val i = ((y * CaseFrame.H).toInt() * CaseFrame.W + (x * CaseFrame.W).toInt()) * 4; (2 downTo 0).map { minOf(255, (px[i + it].toInt() and 255) + plus) } } }
        override fun source(f: CaseFilm) = CaseTake(f.seconds * VideoTime.SECOND, (0 until f.seconds * 30).map { picture(it * VideoTime.SECOND / 30, f.corners, it) }, sound(f.seconds.toDouble()) { t, side -> if (t in f.from..f.to && (side == 0 || !f.left)) wave(f.hz!!, t) else 0.0 })
        private fun wave(hz: Int, t: Double) = CaseSound.LOUD * sin(2 * PI * hz * t)
        private fun sound(long: Double, f: (Double, Int) -> Double): CaseSound { val n = (long * 48_000).roundToInt(); return CaseSound(48_000, 2, ShortArray(n * 2) { f(it / 2 / 48_000.0, it % 2).roundToInt().coerceIn(-32768, 32767).toShort() }) }
        private fun gain(q: VideoPlan.Part, t: Double, plan: VideoPlan?): Double { val z = q.slope ?: VideoSlope(); val up = q.fadeIn / s; val down = q.fadeOut / s; val long = q.length / s
            if (flaw == Flaw.GLIDES && up == 0.0 && down == 0.0) { val to = plan?.parts?.getOrNull(plan.parts.indexOf(q) + 1)?.volume ?: q.volume; return q.volume + (to - q.volume) * t / long }
            return q.volume * if (flaw == Flaw.NO_RAMP) 1.0 else if (t < up) z.a + (z.b - z.a) * t / up else if (t > long - down) z.c + (z.d - z.c) * (t - long + down) / down else 1.0 }
        private fun render(p: VideoPlan, mix: VideoPlan = p): CaseTake {
            val parts = if (flaw == Flaw.SWAPPED && p.parts.size > 2) p.parts.reversed().let { l -> var at = 0L; l.map { q -> q.copy(start = at).also { at += q.length } } } else p.parts
            val frames = (0 until (p.duration.toDouble() / p.frame).roundToInt()).map { k -> val at = k * p.frame; val q = parts.last { it.start <= at + 1 }; val v = (q.to - q.from).toDouble() / q.length
                if (flaw == Flaw.BLACK && q.start > 0 && at - q.start < p.frame) picture(at, "kkkk", 0, 0).let { CaseFrame(at, "kkkk", 0, 0) } else picture(at, films.getValue(q.file).corners, ((q.from + (at - q.start) * v) / p.frame + 1e-6).toInt().let { n -> if (flaw == Flaw.SHIFTED) n + 1 else if (flaw == Flaw.REPEATS) n / 2 * 2 else n }, if (q.color != null) 30 else 0) }
                // Como iOS: a cámara lenta, cada fotograma una sola vez.
                .let { l -> l.filterIndexed { i, f -> val q = p.parts.last { it.start <= f.at + 1 }; (!q.sped || q.to - q.from > q.length || i == 0 || f.at - q.start < p.frame / 2 || l[i - 1].number != f.number) && !(flaw == Flaw.HOLES && i % 30 == 20) } }
            val any = parts.any { films.getValue(it.file).hz != null } || p.heard.isNotEmpty(); if (!any) return CaseTake(p.duration, frames, null)
            // Con el sonido corrido, un trozo mudo no guarda su sitio.
            val starts = if (flaw != Flaw.SLIDES) parts.map { it.start / s } else { var at = 0.0; parts.map { q -> at.also { if (films.getValue(q.file).hz != null) at += q.length / s } } }
            return CaseTake(p.duration, frames, sound(p.duration / s) { t0, side -> val t = if (flaw == Flaw.LATE) t0 - 0.06 else t0; var v = 0.0
                parts.forEachIndexed { i, q -> val f = films.getValue(q.file); val hz = f.hz ?: return@forEachIndexed; val into = t - starts[i]; if (into < 0 || into >= q.length / s) return@forEachIndexed; val k = (q.to - q.from).toDouble() / q.length; val src = q.from / s + into * k
                    if (flaw == Flaw.MUTE_FAST && k > 1) return@forEachIndexed; if (src in f.from..f.to && (side == 0 || !f.left || flaw == Flaw.LEAK)) v += gain(mix.parts.firstOrNull { it.start == q.start } ?: q, into, mix) * wave(if (flaw == Flaw.PITCH) (hz * k).roundToInt() else hz, t) }
                mix.heard.forEach { h -> val into = t - if (flaw == Flaw.START_ZERO) 0.0 else h.start / s; val (hz, from) = songs.getValue(h.file); if (into + (if (flaw == Flaw.FROM_ZERO) 0.0 else h.from / s) < from) return@forEach; if (flaw == Flaw.GAP && into < 0.015) return@forEach; val end = if (flaw == Flaw.LONG_MUSIC) 99.0 else h.length / s; if (into in 0.0..end) { val r = h.ramps.lastOrNull { it.at / s <= into } ?: h.ramps.first(); v += wave(hz, t) * (r.a + (r.b - r.a) * ((into - r.at / s) / (r.length / s)).coerceIn(0.0, 1.0)) } }
                if (flaw == Flaw.NO_RIGHT && side == 1) 0.0 else v })
        }
        override fun preview(plans: List<VideoPlan>) = plans.map { render(it, if (flaw == Flaw.OLD_MIX) plans[0] else it) }
        override fun export(plan: VideoPlan) = render(plan)
    }

    @Test fun conUnMotorIdealNoHayFallos() { val l = mutableListOf<String>(); val n = VideoCases(Ideal(Flaw.NONE)) { l += it }.run(); assertEquals(0, n, l.filter { it.startsWith("FALLO") }.joinToString("\n")); assertTrue(l.count { it.startsWith("OK ") } > 120, "${l.size}") }
    /** Cada defecto se nota, y donde toca. */
    @Test fun cadaDefectoSeNota() { for ((f, where) in mapOf(Flaw.SWAPPED to "orden", Flaw.LATE to "orden", Flaw.SLIDES to "mudo en medio", Flaw.NO_RAMP to "subida y bajada", Flaw.BLACK to "orden", Flaw.OLD_MIX to "volumen por trozos", Flaw.PITCH to "velocidad", Flaw.LEAK to "sonidos distintos", Flaw.LONG_MUSIC to "música corta", Flaw.SHIFTED to "orden", Flaw.REPEATS to "orden", Flaw.NO_RIGHT to "sonidos distintos", Flaw.GLIDES to "volumen por trozos", Flaw.MUTE_FAST to "velocidad", Flaw.HOLES to "orden", Flaw.FROM_ZERO to "varios sonidos", Flaw.START_ZERO to "varios sonidos", Flaw.GAP to "sonido dividido")) {
        val l = mutableListOf<String>(); assertTrue(VideoCases(Ideal(f)) { l += it }.run() > 0, "$f no se nota"); assertTrue(l.any { it.startsWith("FALLO $where") }, "$f: " + l.filter { it.startsWith("FALLO") }.take(4)) } }
}
