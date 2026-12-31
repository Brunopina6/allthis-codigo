package com.allthis.ios.data

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

// Bloque 4j: el sonido de un vídeo, en su propio audio. El vídeo no se toca: se saca una copia de lo que suena.

/**
 * Lo que se saca de [file]: lo que suena de [from] a [to], a [speed]. [clip]: el trozo del que se separa, o el vídeo de encima si [top]; null, el sonido de otro vídeo, que va
 * donde se pida. [lead]: cuánto después de [from], ya a esa velocidad, empieza el audio sacado; se sabe al sacarlo, porque en un vídeo el sonido puede empezar más tarde que la imagen.
 */
data class VideoLift(val file: String, val from: Long, val to: Long, val speed: Float = 1f, val clip: Int? = null, val top: Boolean = false, val lead: Long = 0) {
    /** Lo que dura a su velocidad. */
    val long: Long get() = pace(to - from)
    private fun pace(t: Long) = if (speed == 1f) t else (t / speed.toDouble()).roundToLong()
    /** Lo que ocupa mientras se saca: a otra velocidad, antes hay que escribirlo dos veces sin comprimir. */
    val bytes: Long get() = (if (speed == 1f) 0 else (to - from + long) * 192_000 / VideoTime.SECOND) + long * 24_000 / VideoTime.SECOND
    /** Del momento [t] del vídeo al del audio sacado. */
    internal fun into(t: Long) = pace(t - from) - lead

    companion object {
        /** Lo que se saca de más por cada lado, para poder alargarlo después. A otra velocidad, solo lo que suena. */
        const val MORE = 60 * VideoTime.SECOND
    }
}

/** Cómo suben y bajan el principio y el final de un trozo que se junta [into] con el anterior y [out] con el siguiente: en una transición el sonido de uno baja mientras sube el del otro, enteros los dos. */
internal fun VideoClip.swell(into: Long, out: Long): Pair<Swell, VideoSlope?> {
    val s = slope?.let { s -> (if (into > 0) s.copy(a = 0f, b = 1f) else s).let { if (out > 0) it.copy(c = 1f, d = 0f) else it }.plain() }
    return Swell(max(fadeIn, into), max(fadeOut, out), length, s) to s
}

private fun VideoEdit.owner(clip: Int?, top: Boolean): VideoClip? = if (top) top(clip)?.clip else clips.firstOrNull { it.id == clip }

/** Qué hay que sacar para separar el sonido del trozo [clip], o del vídeo de encima si [top]. Null si no suena. */
fun VideoEdit.liftOf(clip: Int, top: Boolean, sources: List<VideoSource>): VideoLift? {
    val c = owner(clip, top) ?: return null; val s = sources.firstOrNull { it.file == c.file }?.takeIf { it.sound } ?: return null; if (c.volume <= 0f) return null
    val more = if (c.speed == 1f) VideoLift.MORE else 0; return VideoLift(c.file, max(0, c.from - more), min(s.duration, c.to + more), c.speed, clip, top)
}

/** Por qué no se pone un sonido ya sacado. */
enum class LiftNo { /** No caben más. */ FULL, /** El trozo ya no es el que era, o ahora se ve más de lo que se sacó. */ MOVED, /** En lo que se ve de él, el vídeo no suena. */ SILENT }
fun VideoEdit.refuses(l: VideoLift, a: VideoAudio): LiftNo? {
    if (sounds.size >= VideoSound.MOST) return LiftNo.FULL
    val c = owner(l.clip, l.top) ?: return LiftNo.MOVED; if (c.file != l.file || c.speed != l.speed || c.volume <= 0f || c.from < l.from || c.to > l.to) return LiftNo.MOVED
    return if (min(a.duration, l.into(c.to)) - max(0, l.into(c.from)) < VideoClip.LEAST) LiftNo.SILENT else null
}

/** Menos de esto no se nota en una subida ni en una bajada. */
private const val JOT = VideoTime.SECOND / 100

/** El sonido [a], sacado según [l], suena por su cuenta donde sonaba, con su volumen, su subida y su bajada, y el trozo se queda callado. Null si no se puede: [refuses]. */
fun VideoEdit.apart(l: VideoLift, a: VideoAudio, sources: List<VideoSource>): VideoEdit? {
    if (refuses(l, a) != null) return null; val c = owner(l.clip, l.top) ?: return null; val i = if (l.top) -1 else clips.indexOf(c)
    // Un vídeo de encima empieza en un fotograma, y su sonido con él.
    val at = if (!l.top) start(i) else { val t = top(c.id)!!; val frame = clips.mapNotNull { q -> sources.firstOrNull { it.file == q.file }?.frame }.minOrNull() ?: return null; framed(startOf(t), endOf(t), frame.coerceAtLeast(VideoTime.SECOND / 60)).first }
    val (w, slope) = c.swell(if (l.top) 0 else laps[i], if (l.top) 0 else laps.getOrNull(i + 1) ?: 0)
    val first = l.into(c.from); val last = l.into(c.to); val from = max(0, first); val to = min(a.duration, last); var r = Triple(w.up, w.down, slope)
    // Si entra tarde o acaba antes que la imagen, la subida y la bajada siguen a su hora: ya empezada una, sin acabar la otra.
    if (from - first > JOT) r = w.after(from - first)
    if (last - to > JOT) r = Swell(r.first, r.second, last - from, r.third).before(to - from)
    val one = VideoSound(nextSound(), a.file, from, to, c.volume, r.first, r.second, at + from - first, r.third, levels = c.levels.map { it.copy(at = l.into(it.at)) }, tone = c.tone).clamped()
    return copy(clips = if (l.top) clips else clips.map { if (it.id == c.id) it.copy(volume = 0f) else it }, tops = if (l.top) tops.map { if (it.id == c.id) it.copy(clip = it.clip.copy(volume = 0f)) else it } else tops, sounds = sounds + one)
}
