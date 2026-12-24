package com.allthis.ios.data

import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

// Editor de vídeo, bloque 3: una pista con trozos de vídeo, uno detrás de otro. Aquí solo hay cuentas; ni archivos ni AVFoundation.

/** El tiempo se cuenta en 1/240000 de segundo: un fotograma a 23,976, 24, 25, 29,97, 30, 59,94, 60, 120 o 240 por segundo es un número entero. */
object VideoTime {
    const val SECOND = 240_000L
    /** Lo que dura un fotograma; las cámaras dicen 29,97 donde es 30000/1001. Null si no se sabe. */
    fun frame(fps: Float): Long? {
        if (fps.isNaN() || fps < 1f || fps > 1000f) return null
        return listOf(10_010L, 10_000, 9_600, 8_008, 8_000, 4_800, 4_004, 4_000, 2_002, 2_000, 1_001, 1_000).minBy { abs(SECOND / it.toFloat() - fps) }.takeIf { abs(SECOND / it.toFloat() - fps) < fps * 0.0004f } ?: (SECOND / fps.toDouble()).roundToLong()
    }
    /** «1:05,3»; con horas, «1:02:05,3». Se corta, no se redondea: nunca dice más de lo que hay. */
    fun text(t: Long): String {
        val d = max(0L, t) / (SECOND / 10); val s = d / 10; val h = s / 3600; val two = { n: Long -> n.toString().padStart(2, '0') }
        return (if (h > 0) "$h:${two(s / 60 % 60)}" else "${s / 60}") + ":${two(s % 60)},${d % 10}"
    }
    /** Para VoiceOver: «1 minuto y 5,3 segundos». */
    fun spoken(t: Long): String { val d = max(0L, t) / (SECOND / 10); val m = d / 600; val r = d % 600; val s = "${r / 10}" + (if (r % 10 > 0) ",${r % 10}" else "") + if (r == 10L) " segundo" else " segundos"; return if (m == 0L) s else (if (m == 1L) "1 minuto" else "$m minutos") + if (r == 0L) "" else " y $s" }
}

/** Un vídeo traído al proyecto. [width] × [height], ya derecho. */
@Serializable
data class VideoSource(val file: String, val width: Int, val height: Int, val duration: Long, val fps: Float = 30f, val sound: Boolean = true) {
    val frame: Long get() = VideoTime.frame(fps) ?: 8_000L
}

/** Un trozo de [file], de [from] a [to] en el tiempo de ese archivo. [id] no cambia al moverlo ni al recortarlo. */
@Serializable
data class VideoClip(val id: Int, val file: String, val from: Long, val to: Long, val speed: Float = 1f, val volume: Float = 1f) {
    /** Lo que dura en el resultado. */
    val length: Long get() = if (speed == 1f) to - from else ((to - from) / speed.toDouble()).roundToLong()
    /** Del tiempo dentro del trozo, en el resultado, al del archivo. */
    fun source(t: Long): Long = from + if (speed == 1f) t else (t * speed.toDouble()).roundToLong()

    companion object {
        /** Más corto no se podría ni ver ni tocar. */
        const val LEAST = VideoTime.SECOND / 10
        const val SLOWEST = 0.25f; const val FASTEST = 4f
    }
}

@Serializable
data class VideoEdit(val clips: List<VideoClip> = emptyList()) {
    val duration: Long get() = clips.sumOf { it.length }
    fun index(id: Int?) = clips.indexOfFirst { it.id == id }
    fun start(i: Int): Long = clips.take(i).sumOf { it.length }
    /** Qué trozo se ve en [t] y cuánto lleva; justo en un corte, el que empieza. Al final del todo, el último. */
    fun at(t: Long): Pair<Int, Long>? {
        if (clips.isEmpty()) return null
        var left = max(0, t); clips.forEachIndexed { i, c -> if (left < c.length) return i to left; left -= c.length }
        return clips.lastIndex to clips.last().length
    }
    private fun fresh() = (clips.maxOfOrNull { it.id } ?: 0) + 1
    private fun set(i: Int, vararg c: VideoClip) = copy(clips = clips.take(i) + c + clips.drop(i + 1))

    /** Detrás de [after], o al final. */
    fun add(s: VideoSource, after: Int = clips.lastIndex): VideoEdit = if (clips.size >= LIMIT || s.duration < VideoClip.LEAST) this else { val c = VideoClip(fresh(), s.file, 0, s.duration); val i = after.coerceIn(-1, clips.lastIndex) + 1; copy(clips = clips.take(i) + c + clips.drop(i)) }

    /** Parte en dos lo que se ve en [t], en el principio de ese fotograma. Null si uno de los dos quedaría demasiado corto o no caben más. */
    fun split(t: Long, frame: (String) -> Long): VideoEdit? {
        val (i, into) = at(t) ?: return null; val c = clips[i]; if (clips.size >= LIMIT) return null
        val f = frame(c.file); val cut = c.source(into) / f * f; val a = c.copy(to = cut); val b = c.copy(id = fresh(), from = cut)
        return if (cut <= c.from || cut >= c.to || min(a.length, b.length) < VideoClip.LEAST) null else set(i, a, b)
    }

    /** Recorta el trozo [i]; los de detrás se corren. Nunca pide más de lo que dura el archivo ni deja menos de lo mínimo. */
    fun trim(i: Int, from: Long, to: Long, s: VideoSource): VideoEdit {
        val c = clips.getOrNull(i) ?: return this; val least = (VideoClip.LEAST * c.speed.toDouble()).roundToLong().coerceAtMost(s.duration)
        // El lado que se mueve es el que cede.
        return if (from != c.from) set(i, c.copy(from = snap(from, s).coerceIn(0, max(0, c.to - least)))) else set(i, c.copy(to = (if (to >= s.duration) s.duration else snap(to, s)).coerceIn(min(c.from + least, s.duration), s.duration)))
    }
    private fun snap(t: Long, s: VideoSource) = (t.toDouble() / s.frame).roundToLong() * s.frame

    fun move(i: Int, to: Int): VideoEdit = if (i !in clips.indices || to !in clips.indices || i == to) this else copy(clips = clips.toMutableList().also { it.add(to, it.removeAt(i)) })
    fun remove(i: Int): VideoEdit = if (i !in clips.indices) this else copy(clips = clips.filterIndexed { n, _ -> n != i })
    fun duplicate(i: Int): VideoEdit = if (i !in clips.indices || clips.size >= LIMIT) this else set(i, clips[i], clips[i].copy(id = fresh()))
    fun speed(i: Int, v: Float): VideoEdit { val c = clips.getOrNull(i) ?: return this; if (v.isNaN()) return this; val top = min(VideoClip.FASTEST, ((c.to - c.from) / VideoClip.LEAST.toDouble()).toFloat()); return set(i, c.copy(speed = v.coerceIn(min(VideoClip.SLOWEST, top), max(VideoClip.SLOWEST, top)))) }
    fun volume(i: Int, v: Float): VideoEdit { val c = clips.getOrNull(i) ?: return this; return if (v.isNaN()) this else set(i, c.copy(volume = v.coerceIn(0f, 2f))) }

    /** Lo leído de un archivo, sin nada imposible: un trozo de un vídeo que no está o que no cuadra se cambia lo justo o se quita. */
    fun sane(sources: List<VideoSource>): VideoEdit {
        val seen = mutableSetOf<Int>(); var next = fresh()
        return VideoEdit(clips.take(LIMIT).mapNotNull { c ->
            val s = sources.firstOrNull { it.file == c.file } ?: return@mapNotNull null
            val v = if (c.speed.isNaN()) 1f else c.speed.coerceIn(VideoClip.SLOWEST, VideoClip.FASTEST); val to = c.to.coerceIn(0, s.duration); val from = c.from.coerceIn(0, to)
            val id = if (c.id > 0 && seen.add(c.id)) c.id else { while (!seen.add(next)) next++; next }
            VideoClip(id, c.file, from, to, v, if (c.volume.isNaN()) 1f else c.volume.coerceIn(0f, 2f)).takeIf { it.length > 0 }
        })
    }

    companion object { const val LIMIT = 200 }
}

@Serializable
data class VideoHistory(val states: List<VideoEdit> = listOf(VideoEdit()), val at: Int = 0) {
    val current: VideoEdit get() = states.getOrNull(at) ?: VideoEdit()
    val canUndo: Boolean get() = at > 0
    val canRedo: Boolean get() = at < states.size - 1
    fun push(e: VideoEdit): VideoHistory { if (e == current) return this; val l = (states.take(at + 1) + e).takeLast(MAX); return VideoHistory(l, l.size - 1) }
    fun undo() = if (canUndo) copy(at = at - 1) else this
    fun redo() = if (canRedo) copy(at = at + 1) else this
    /** Los archivos que usa algún paso: los demás se pueden quitar. */
    val files: Set<String> get() = states.flatMapTo(mutableSetOf()) { e -> e.clips.map { it.file } }
    fun sane(sources: List<VideoSource>) = if (states.isEmpty()) VideoHistory() else VideoHistory(states.map { it.sane(sources) }, at.coerceIn(0, states.size - 1))
    companion object { const val MAX = 100 }
}
