package com.allthis.ios.data

import kotlinx.serialization.Serializable
import kotlin.math.max
import kotlin.math.min

/** De [from] a [to] de un archivo, se habla. */
@Serializable
data class VideoTalk(val from: Long, val to: Long)

/** Bajar lo demás mientras se habla: dónde hay voz y a qué volumen queda el resto en cada momento. */
internal object Ducking {
    /** Cada cuánto se mide lo fuerte que suena un archivo. */
    const val STEP = VideoTime.SECOND / 20
    /** Por debajo de esto, en dB, no es alguien hablando al micrófono. */
    private const val QUIET = -48f
    /** Callarse menos de esto es respirar: lo demás no sube y vuelve a bajar. */
    private const val BREATH = VideoTime.SECOND * 7 / 10
    /** Más corto es un golpe, no una palabra. */
    private const val WORD = VideoTime.SECOND / 10
    /** Lo que tarda en bajar, antes de la primera palabra, y en volver a subir después de la última. */
    const val DOWN = VideoTime.SECOND / 5
    const val UP = VideoTime.SECOND / 2

    // Lo más fuerte se busca en medio segundo, no en una parte del total: una frase en una grabación larga también cuenta.
    /** Dónde se habla, por lo fuerte que suena cada [STEP], en dB: lo que destaca del ruido de fondo de esa misma grabación. */
    fun talk(db: List<Float>): List<VideoTalk> {
        if (db.isEmpty()) return emptyList(); val sorted = db.sorted(); val top = sorted[sorted.size - 1 - min((sorted.size - 1) / 20, 10)]; val floor = max(sorted[(sorted.size - 1) / 10], -80f); if (top < QUIET) return emptyList()
        // Si casi no hay diferencia, se habla todo el rato.
        val least = if (top - floor < 9f) QUIET else max(QUIET, floor + (top - floor) * 0.4f); val out = mutableListOf<VideoTalk>(); var i = 0
        while (i < db.size) { if (db[i] < least) { i++; continue }; val a = i; while (i < db.size && db[i] >= least) i++; val one = VideoTalk(a * STEP, i * STEP); if (one.to - one.from >= WORD) out += one }
        return joined(out)
    }
    private fun joined(l: List<VideoTalk>): List<VideoTalk> { val out = mutableListOf<VideoTalk>(); for (t in l.sortedBy { it.from }) { val was = out.lastOrNull(); if (was != null && t.from - was.to < BREATH) out[out.size - 1] = was.copy(to = max(was.to, t.to)) else out += t }; return out }

    /** Cuándo se habla en un resultado que dura [total]. */
    fun spoken(sounds: List<VideoSound>, audios: List<VideoAudio>, total: Long): List<VideoTalk> = joined(sounds.filter { it.voice && it.volume > 0f }.flatMap { m ->
        val talk = audios.firstOrNull { it.file == m.file }?.talk.orEmpty(); val h = m.heard(total); /* Callada con sus puntos, no habla. */ val said = if (m.loops) talk else talk.flatMap { t -> m.levels.loud(t.from, t.to).map { (a, b) -> VideoTalk(a, b) } }
        if (h == null) emptyList() else h.laps.flatMap { l -> said.mapNotNull { t -> val a = max(t.from, l.from); val b = min(t.to, l.from + l.length); if (b > a) VideoTalk(l.at + a - l.from, l.at + b - l.from) else null } } })

    /** El volumen de lo demás, por puntos: entre uno y el siguiente, en línea recta; antes del primero y después del último, entero. */
    fun line(talk: List<VideoTalk>, low: Float): List<Pair<Long, Float>> { val out = mutableListOf<Pair<Long, Float>>()
        for (t in talk) { val a = max(0, t.from - DOWN); if (a == 0L && t.from < DOWN) out += 0L to 1f - (1f - low) * (1f - t.from / DOWN.toFloat()) else out += a to 1f; if (t.from > 0) out += t.from to low; out += t.to to low; out += t.to + UP to 1f }
        return out }
    private fun at(line: List<Pair<Long, Float>>, t: Long): Float { val i = line.indexOfLast { it.first <= t }; if (i < 0) return 1f; val a = line[i]; val b = line.getOrNull(i + 1) ?: return a.second; return a.second + (b.second - a.second) * ((t - a.first).toDouble() / (b.first - a.first)).toFloat() }
    /** Los tramos [ramps] de algo que empieza en [start], bajados según [line]. Cubren lo mismo. */
    fun under(start: Long, ramps: List<VideoPlan.Ramp>, line: List<Pair<Long, Float>>): List<VideoPlan.Ramp> { if (line.isEmpty()) return ramps
        return ramps.flatMap { r -> val a = start + r.at; val b = a + r.length; val cuts = (listOf(a) + line.map { it.first }.filter { it > a && it < b } + b).distinct()
            // Dos puntos a la vez (una pausa justa) darían un tramo de duración cero.
            fun own(t: Long) = r.a + (r.b - r.a) * ((t - a).toDouble() / r.length).toFloat()
            bent(cuts, ::own) { at(line, it) }.zipWithNext { x, y -> VideoPlan.Ramp(x - start, y - x, (own(x) * at(line, x)).coerceIn(0f, 1f), (own(y) * at(line, y)).coerceIn(0f, 1f)) } } }
}
