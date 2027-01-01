package com.allthis.ios.data

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/** Un audio traído al proyecto: una copia exacta. [name], cómo se llamaba. [talk]: dónde se habla; null si no se ha mirado. */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class VideoAudio(val file: String, val duration: Long, val name: String = "", @EncodeDefault(EncodeDefault.Mode.NEVER) val talk: List<VideoTalk>? = null)

/** A dónde va el audio que se está eligiendo: a [at], o en el sitio del sonido [swap]; si ya no está, también a [at]. [lead]: lo que se quita del principio. [voice]: se ha grabado aquí, hablando. [lift]: se ha separado de un trozo, y va donde sonaba. */
data class VideoSpot(val at: Long = 0, val swap: Int? = null, val lead: Long = 0, val voice: Boolean = false, val lift: VideoLift? = null)

/** La subida y la bajada de algo que suena durante [long]: nunca se pisan. [slope]: entre qué partes del volumen van. */
internal class Swell(fadeIn: Long, fadeOut: Long, val long: Long, slope: VideoSlope?) {
    val up: Long; val down: Long; val s = slope ?: VideoSlope()
    // Si no caben las dos, se reparten el sitio en proporción.
    init { val sum = fadeIn + fadeOut; up = if (sum <= long) fadeIn else (long * (fadeIn.toDouble() / sum)).roundToLong(); down = if (sum <= long) fadeOut else long - up }
    private val turn get() = long - down
    /** Qué parte del volumen suena cuando lleva [t]. */
    fun level(t: Long): Float = if (t < up) s.a + (s.b - s.a) * (t / up.toFloat()) else if (t > turn) s.c + (s.d - s.c) * ((t - turn) / down.toFloat()) else 1f
    /** Cortado en [t], la subida, la bajada y sus partes de cada lado: suena igual que antes de cortar. */
    fun before(t: Long) = Triple(min(up, t), max(0, t - turn), s.copy(b = if (t < up) level(t) else s.b, c = if (t > turn) s.c else 1f, d = if (t > turn) level(t) else 0f).plain())
    fun after(t: Long) = Triple(max(0, up - t), min(down, long - t), s.copy(a = if (t < up) level(t) else 0f, b = if (t < up) s.b else 1f, c = if (t > turn) level(t) else s.c).plain())
    /** Al volumen [v], en tramos seguidos que lo cubren entero. */
    fun ramps(v: Float) = listOf(VideoPlan.Ramp(0, up, v * s.a, v * s.b), VideoPlan.Ramp(up, long - up - down, v, v), VideoPlan.Ramp(turn, down, v * s.c, v * s.d)).filter { it.length > 0 }
}

/**
 * Un sonido añadido: de [from] a [to] de [file], desde [start] del resultado. Va por su cuenta: no se mueve con los trozos y nunca alarga el vídeo; lo que se salga no se oye.
 * Con [rep] se repite hasta sumar ese tiempo ([ENDLESS], hasta donde acabe el vídeo, dure lo que dure), y la primera vuelta empieza [skip] más adentro.
 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class VideoSound(
    val id: Int, val file: String, val from: Long, val to: Long, val volume: Float = 1f, val fadeIn: Long = 0, val fadeOut: Long = 0,
    // No se escriben si no hacen falta: un proyecto con una sola música desde el principio se guarda como siempre.
    @EncodeDefault(EncodeDefault.Mode.NEVER) val start: Long = 0, @EncodeDefault(EncodeDefault.Mode.NEVER) val slope: VideoSlope? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val rep: Long = 0, @EncodeDefault(EncodeDefault.Mode.NEVER) val skip: Long = 0,
    /** Es una voz grabada. */ @EncodeDefault(EncodeDefault.Mode.NEVER) val voice: Boolean = false,
    /** Puntos de volumen, en el tiempo del archivo. Repitiéndose no cuentan. */ @EncodeDefault(EncodeDefault.Mode.NEVER) val levels: List<VideoLevel> = emptyList(),
    /** Su ecualizador. */ @EncodeDefault(EncodeDefault.Mode.NEVER) val tone: VideoEq? = null,
    /** Marcas de ritmo, en el tiempo del archivo. No se oyen. */ @EncodeDefault(EncodeDefault.Mode.NEVER) val beats: List<Long> = emptyList(),
) {
    fun clamped() = copy(volume = if (volume.isNaN()) 1f else volume.coerceIn(0f, 1f), fadeIn = fadeIn.coerceIn(0, VideoClip.FADE), fadeOut = fadeOut.coerceIn(0, VideoClip.FADE), start = start.coerceIn(0, FAR), slope = slope?.clamped(), levels = levels.tidyLevels(), tone = tone?.tidy(), beats = beats.tidyBeats()).let { if (rep <= 0 || to - from < LAP) it.copy(rep = 0, skip = 0) else it.copy(rep = rep.coerceIn(VideoClip.LEAST, ENDLESS), skip = skip.coerceIn(0, to - from - 1)) }
    /** Lo mismo, con otro archivo. */
    internal fun onto(a: VideoAudio): VideoSound { val n = min(to - from, a.duration); val f = min(from, a.duration - n); return copy(file = a.file, from = f, to = f + n, slope = slope.takeIf { n == to - from }, levels = if (n == to - from) levels.later(f - from) else emptyList(), beats = if (n == to - from) beats.map { it + f - from } else emptyList()).clamped() }
    val loops: Boolean get() = rep > 0
    /** Lo que sonaría si el vídeo no acabara. */
    val span: Long get() = if (loops) rep else to - from
    /** Dónde acabaría si el vídeo fuera más largo. */
    val end: Long get() = start + span
    /** Dónde acaba lo que se enseña en un vídeo que dura [total]; el que empieza después se enseña entero, para poder traerlo. */
    fun shown(total: Long): Long = if (start >= total) start + min(span, to - from) else min(end, total)
    /** Cuánto suena en un vídeo que dura [total]. */
    fun length(total: Long): Long = min(span, total - start).coerceAtLeast(0)
    private fun swell(total: Long) = Swell(fadeIn, fadeOut, length(total), slope)
    /** Lo que se oye. La bajada acaba donde deja de sonar, aunque el archivo siga. */
    fun heard(total: Long): VideoPlan.Heard? { val long = length(total); return if (long <= 0) null else VideoPlan.Heard(file, start, long, from, if (loops) to else from + long, shaped(swell(total).ramps(volume), if (loops) emptyList() else levels.line(from, 1f, long)), skip, tone) }
    /** Los dos lados de cortar en [t] del resultado. Null si uno quedaría demasiado corto. */
    fun halves(t: Long, total: Long, id: Int): Pair<VideoSound, VideoSound>? {
        val into = t - start; if (into < VideoClip.LEAST || length(total) - into < VideoClip.LEAST) return null
        val w = swell(total); val (up, down, s) = w.before(into); val (up2, down2, s2) = w.after(into)
        if (loops) return copy(rep = into, fadeIn = up, fadeOut = down, slope = s) to copy(id = id, start = t, rep = less(into), skip = (skip + into).mod(to - from), fadeIn = up2, fadeOut = down2, slope = s2)
        return copy(to = from + into, fadeIn = up, fadeOut = down, slope = s) to copy(id = id, from = from + into, start = t, fadeIn = up2, fadeOut = down2, slope = s2)
    }
    /** Lo que le queda por sonar tras quitarle [t] por delante: hasta el final sigue siendo hasta el final. */
    internal fun less(t: Long) = if (rep == ENDLESS) ENDLESS else rep - t
    /** Cambiado por [n]: si cambia la subida o la bajada, o por dónde se corta, ese lado vuelve a ser entero. */
    fun turned(n: VideoSound): VideoSound { var s = n.slope; if (n.fadeIn != fadeIn || n.from != from || n.skip != skip) s = s?.redone(true); if (n.fadeOut != fadeOut || n.to != to || n.rep != rep && n.less(0) != less(n.start - start)) s = s?.redone(false); return n.copy(slope = s).clamped() }

    companion object {
        /** Detrás de algo que ya suena empieza más bajo: para que no lo tape. */
        const val BEHIND = 0.5f
        /** Sonidos añadidos en un vídeo. Más no se ha medido en un iPhone. */
        const val MOST = 12
        /** Más corto no se repite: miles de vueltas en un vídeo largo. */
        const val LAP = VideoTime.SECOND
        /** Repetir hasta que acabe el vídeo. */
        const val ENDLESS = 86_400 * VideoTime.SECOND
        /** Un día: más lejos no llega ningún vídeo, y así las sumas no se pasan. */
        private const val FAR = 86_400 * VideoTime.SECOND
    }
}

// --- Lo que se hace con los sonidos de un montaje ---

private val VideoEdit.latest get() = max(0, duration - VideoClip.LEAST)
internal fun VideoEdit.nextSound() = (sounds.maxOfOrNull { it.id } ?: 0) + 1
fun VideoEdit.soundOf(id: Int?): VideoSound? = sounds.firstOrNull { it.id == id }
/** Añade [a], al volumen [level], desde [at] y sin sus primeros [lead]. Igual que estaba si no caben más. */
fun VideoEdit.sound(a: VideoAudio, level: Float, at: Long = 0, lead: Long = 0, voice: Boolean = false): VideoEdit = if (sounds.size >= VideoSound.MOST) this else copy(sounds = sounds + VideoSound(nextSound(), a.file, lead.coerceIn(0, max(0, a.duration - VideoClip.LEAST)), a.duration, level, start = at.coerceIn(0, latest), voice = voice))
/** Otro audio en el sitio de [id], entero, con su volumen, su subida y su bajada. */
fun VideoEdit.swapSound(id: Int, a: VideoAudio) = hear(id) { it.copy(file = a.file, from = 0, to = a.duration, slope = null, skip = 0, voice = false, levels = emptyList(), beats = emptyList()) }
/** Otra toma en el sitio de la voz [id], sin sus primeros [lead]; con su volumen, su subida y su bajada. */
fun VideoEdit.retake(id: Int, a: VideoAudio, lead: Long) = hear(id) { it.copy(file = a.file, from = lead.coerceIn(0, max(0, a.duration - VideoClip.LEAST)), to = a.duration, slope = null, rep = 0, skip = 0, voice = true, levels = emptyList(), beats = emptyList()) }
/** Repetirlo hasta el final del vídeo (con puntos de volumen no se puede), o que suene una sola vez: la vuelta con la que empieza, sin alargarse más de lo que sonaba. */
fun VideoEdit.loopSound(id: Int, on: Boolean) = hear(id) { m -> if (m.loops == on || on && m.levels.isNotEmpty()) m else if (on) m.copy(rep = VideoSound.ENDLESS, skip = 0) else { val f = if (m.to - m.from - m.skip >= VideoClip.LEAST) m.from + m.skip else m.from; m.copy(from = f, to = min(m.to, f + m.rep), rep = 0, skip = 0) } }
/** El principio ([left]) o el final de lo que se repite, en [t] del archivo, que dura [long]. No cambia ni dónde empieza ni hasta cuándo suena. */
fun VideoEdit.lapSound(id: Int, left: Boolean, t: Long, long: Long) = hear(id) { m -> if (left) m.copy(from = t.coerceIn(0, max(0, m.to - VideoSound.LAP)), skip = 0) else m.copy(to = t.coerceIn(min(m.from + VideoSound.LAP, long), long), skip = 0) }
fun VideoEdit.hear(id: Int, f: (VideoSound) -> VideoSound) = copy(sounds = sounds.map { if (it.id == id) it.turned(f(it)) else it })
fun VideoEdit.hush(id: Int) = copy(sounds = sounds.filter { it.id != id })
/** Que empiece en [t], siempre donde aún se oiga algo. */
fun VideoEdit.placeSound(id: Int, t: Long) = hear(id) { it.copy(start = t.coerceIn(0, latest)) }
/** Lleva el principio ([left]) o el final a [t] del resultado; lo demás del audio no se mueve de su sitio. [long]: lo que dura el archivo. */
fun VideoEdit.trimSound(id: Int, left: Boolean, t: Long, long: Long) = hear(id) { m ->
    if (m.loops) { if (left) { val s = t.coerceIn(0, max(0, min(m.end - VideoClip.LEAST, max(m.start, latest)))); val by = s - m.start; m.copy(start = s, rep = m.less(by), skip = (m.skip + by).mod(m.to - m.from)) }
        // Llevado hasta el final del vídeo, se queda pegado a él aunque luego cambie.
        else m.copy(rep = if (t >= duration && m.start < duration) VideoSound.ENDLESS else (t - m.start).coerceAtLeast(VideoClip.LEAST)) }
    else if (left) { val low = max(0, m.from - m.start); val top = min(m.to - VideoClip.LEAST, m.from + max(0, latest - m.start)); val f = (m.from + t - m.start).coerceIn(low, max(low, top)); m.copy(from = f, start = m.start + f - m.from) }
    else m.copy(to = (m.from + t - m.start).coerceIn(min(m.from + VideoClip.LEAST, long), long))
}
/** Corta [id] en [t]; el lado de la derecha es nuevo. Null si no se puede. */
fun VideoEdit.splitSound(id: Int, t: Long): VideoEdit? { val i = sounds.indexOfFirst { it.id == id }; if (i < 0 || sounds.size >= VideoSound.MOST) return null; val (a, b) = sounds[i].halves(t, duration, nextSound()) ?: return null; return copy(sounds = sounds.take(i) + a + b + sounds.drop(i + 1)) }
/** Otro igual justo detrás. Null si ahí ya no se oiría: encima del primero solo sonaría más fuerte. */
fun VideoEdit.duplicateSound(id: Int): VideoEdit? { val i = sounds.indexOfFirst { it.id == id }; if (i < 0 || sounds.size >= VideoSound.MOST) return null; val m = sounds[i]; return if (m.end > latest) null else copy(sounds = sounds.take(i + 1) + m.copy(id = nextSound(), start = m.end) + sounds.drop(i + 1)) }
/** En qué fila va cada uno: los que suenan a la vez, en filas distintas. */
fun VideoEdit.lanes(): Map<Int, Int> {
    val total = duration; val rows = mutableListOf<MutableList<VideoSound>>(); val out = LinkedHashMap<Int, Int>()
    for (m in sounds) { var r = rows.indexOfFirst { l -> l.none { m.start < it.shown(total) && it.start < m.shown(total) } }; if (r < 0) { rows += mutableListOf<VideoSound>(); r = rows.lastIndex }; rows[r] += m; out[m.id] = r }
    return out
}
/** [t] llevado a lo que tenga a menos de [near]: un corte, el principio o el final del vídeo, la marca, otro sonido o una marca de ritmo de otro. [long]: moviéndolo entero, encaja también por el final. */
fun VideoEdit.stick(id: Int, t: Long, long: Long, mark: Long, near: Long): Long {
    val total = duration; val points = starts + total + mark + sounds.filter { it.id != id }.flatMap { listOf(it.start, it.shown(total)) } + beatsBy(t, long, near, id)
    val by = points.flatMap { p -> if (long == 0L) listOf(p - t) else listOf(p - t, p - t - long) }.minBy { abs(it) }
    return if (abs(by) <= near) t + by else t
}
