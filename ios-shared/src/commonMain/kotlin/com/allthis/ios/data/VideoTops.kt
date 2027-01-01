package com.allthis.ios.data

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

// Bloque 4g: un vídeo encima del vídeo. Aquí, los datos y las cuentas; se dibuja en el compositor propio, igual en la vista previa que en el archivo.

/**
 * Un vídeo encima de los demás. [clip] es un trozo como los de abajo (archivo, recorte, velocidad, sonido, color, vueltas y espejo). Empieza cuando se llega al momento [at] del
 * trozo [on], como una capa ([VideoSpan]). No alarga el vídeo: lo que se salga por el final ni se ve ni se oye.
 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class VideoTop(
    val clip: VideoClip, val on: Int, val at: Long,
    /** Dónde está su centro, en partes de la imagen. */ val x: Float = 0.5f, val y: Float = 0.5f,
    /** 1: tan grande como cabe entero. */ val size: Float = FIRST,
    /** En grados, a la derecha. */ val angle: Float = 0f, val alpha: Float = 1f,
    val mix: TopMix = TopMix.NORMAL,
    /** Grosor del marco, en partes de su lado corto; va por dentro, así que no cambia lo que mide. */ val border: Float = 0f, val ink: Long = 0xFFFFFFFF,
    /** 0, esquinas rectas; 1, tan redondas como se puede. */ val corner: Float = 0f,
    /** El color que se le quita (croma). */ @EncodeDefault(EncodeDefault.Mode.NEVER) val hole: VideoHole? = null,
    /** La forma por la que se ve. Su marco la sigue. */ @EncodeDefault(EncodeDefault.Mode.NEVER) val mask: VideoMask? = null,
) {
    val id: Int get() = clip.id
    internal val span get() = VideoSpan(clip.id, on, at, clip.length)
    fun clamped() = copy(clip = clip.clamped().copy(pass = null, fx = null, fill = false, zoom = 1f, cx = 0.5f, cy = 0.5f), x = x.ok(0f, 1f, 0.5f), y = y.ok(0f, 1f, 0.5f), size = size.ok(SMALL, BIG, FIRST), angle = if (angle.isNaN() || angle.isInfinite()) 0f else (angle + 180f).mod(360f) - 180f, alpha = alpha.ok(0f, 1f, 1f), border = border.ok(0f, THICK, 0f), corner = corner.ok(0f, 1f, 0f), hole = hole?.clamped(), mask = mask?.clamped())
    /** Como recién puesto, sin tocar su marco ni cómo se mezcla. */
    fun fresh() = copy(x = 0.5f, y = 0.5f, size = FIRST, angle = 0f, alpha = 1f)
    private fun Float.ok(a: Float, b: Float, d: Float) = if (isNaN()) d else coerceIn(a, b)

    companion object {
        /** Recién puesto: se ve lo de debajo alrededor. */
        const val FIRST = 0.6f
        const val SMALL = 0.1f; const val BIG = 4f
        /** El marco más grueso. */ const val THICK = 0.15f
        /** En un proyecto. */
        const val MOST = 12
        /** A la vez, además del de abajo. Más no se ha medido en un iPhone. */
        const val TOGETHER = 2
    }
}

/** Cómo se junta la imagen de encima con la de debajo. */
@Serializable
enum class TopMix(val label: String, val what: String) {
    NORMAL("Normal", "Tapa lo de debajo."),
    MULTIPLY("Multiplicar", "Oscurece: lo blanco desaparece y lo negro se queda. Sirve para dibujos sobre fondo blanco."),
    SCREEN("Trama", "Aclara: lo negro desaparece. Sirve para luces, fuego o lluvia sobre fondo negro."),
    OVERLAY("Superponer", "Más contraste: aclara lo claro y oscurece lo oscuro de debajo."),
    SOFT("Luz suave", "Como superponer, pero más suave."),
    DARKEN("Oscurecer", "En cada punto queda lo más oscuro de los dos."),
    LIGHTEN("Aclarar", "En cada punto queda lo más claro de los dos."),
    DIFFERENCE("Diferencia", "Resta un color del otro: donde son iguales sale negro."),
}

fun VideoEdit.top(id: Int?): VideoTop? = tops.firstOrNull { it.id == id }
fun VideoEdit.startOf(t: VideoTop): Long = startOf(t.span)
fun VideoEdit.endOf(t: VideoTop): Long = endOf(t.span)
/** Cuántos llegan a verse a la vez. */
val VideoEdit.crowd: Int get() { val l = tops.map { startOf(it) to endOf(it) }; return l.maxOfOrNull { (a, _) -> l.count { a in it } } ?: 0 }
/** Seguidos no es a la vez: al contar la velocidad se redondea y podrían pisarse unas partes. */
private operator fun Pair<Long, Long>.contains(t: Long) = t >= first && t + SLACK < second
/** Este cambio, si no junta más de los que caben; los que ya se juntaran por otra cosa no lo impiden. */
private fun VideoEdit.unless(n: VideoEdit): VideoEdit? = n.takeIf { it.tops.size <= VideoTop.MOST && (it.crowd <= VideoTop.TOGETHER || it.crowd <= crowd) }
private fun VideoEdit.nextTop() = (tops.maxOfOrNull { it.id } ?: 0) + 1
private fun VideoEdit.tuned(id: Int, f: (VideoTop) -> VideoTop) = copy(tops = tops.map { if (it.id == id) f(it).clamped() else it })
/** Lo que se le hace a un trozo de abajo, hecho a este. */
private fun VideoTop.via(f: (VideoEdit) -> VideoEdit) = copy(clip = f(VideoEdit(listOf(clip))).clips.first())
private fun VideoEdit.from(t: VideoTop, at: Long): VideoTop = hook(at)?.let { (c, s) -> t.copy(on = c, at = s) } ?: t

/** Pone [s] encima, desde [t], delante de los que haya; si más adelante se juntarían demasiados, acaba antes. Null si no cabe otro ahí. */
fun VideoEdit.addTop(s: VideoSource, t: Long): VideoEdit? { val (c, at) = hook(t) ?: return null; if (s.duration < VideoClip.LEAST || tops.size >= VideoTop.MOST) return null
    val one = VideoTop(VideoClip(nextTop(), s.file, 0, s.duration), c, at); val a = startOf(one); val l = tops.map { startOf(it) to endOf(it) }; fun on(x: Long) = l.count { x in it }
    val room = if (on(a) >= VideoTop.TOGETHER) 0 else l.map { it.first }.filter { it > a && on(it) >= VideoTop.TOGETHER }.minOrNull()?.minus(a); if (room == null || room >= s.duration) return copy(tops = tops + one)
    val long = room / s.frame * s.frame; return if (long < VideoClip.LEAST) null else copy(tops = tops + one.copy(clip = one.clip.copy(to = long))) }
/** En [t] cabe otro. */
fun VideoEdit.roomForTop(t: Long): Boolean = clips.isNotEmpty() && tops.size < VideoTop.MOST && tops.count { t.coerceAtMost(lastSpot) in (startOf(it) to endOf(it)) } < VideoTop.TOGETHER
/** En qué fila va cada uno: los que se ven a la vez, en filas distintas. */
fun VideoEdit.topLanes(): Map<Int, Int> { val rows = mutableListOf<MutableList<VideoTop>>(); val out = LinkedHashMap<Int, Int>()
    for (t in tops) { val a = startOf(t); val b = endOf(t); var r = rows.indexOfFirst { l -> l.none { a + SLACK < endOf(it) && startOf(it) + SLACK < b } }; if (r < 0) { rows += mutableListOf<VideoTop>(); r = rows.lastIndex }; rows[r] += t; out[t.id] = r }
    return out }
/** Como [stick], para uno de estos: encaja en los cortes, en la marca y en los demás de encima. */
fun VideoEdit.stickTop(id: Int, t: Long, long: Long, mark: Long, near: Long): Long {
    val points = starts + duration + mark + beatsBy(t, long, near) + tops.filter { it.id != id }.flatMap { listOf(startOf(it), endOf(it)) } + units.flatMap { listOf(startOf(it.span), endOf(it.span)) }
    val by = points.flatMap { p -> if (long == 0L) listOf(p - t) else listOf(p - t, p - t - long) }.minBy { abs(it) }; return if (abs(by) <= near) t + by else t }
fun VideoEdit.removeTop(id: Int) = copy(tops = tops.filter { it.id != id })
/** Sitio, tamaño, giro, transparencia, marco o mezcla: no cambia cuándo se ve. */
fun VideoEdit.setTop(id: Int, f: (VideoTop) -> VideoTop) = tuned(id) { t -> f(t).copy(clip = t.clip, on = t.on, at = t.at) }
/** Sonido, color, vueltas o espejo. */
fun VideoEdit.dressTop(id: Int, f: (VideoClip) -> VideoClip) = tuned(id) { t -> t.via { it.dress(0, f) } }
/** Que empiece en [t]. Null si ahí se juntarían demasiados. */
fun VideoEdit.placeTop(id: Int, t: Long): VideoEdit? = top(id)?.let { o -> if (startOf(o) == t) this else unless(tuned(id) { from(it, t) }) }
/** Lleva a [t] del resultado el principio ([left]) o el final; lo que se ve no se mueve de su hora. Null si se juntarían demasiados. */
fun VideoEdit.trimTop(id: Int, left: Boolean, t: Long, s: VideoSource): VideoEdit? { val o = top(id) ?: return this; val c = o.clip; val a = startOf(o)
    fun there(v: Long) = c.from + ((v - a) * c.speed.toDouble()).roundToLong()
    if (!left) return unless(tuned(id) { it.via { e -> e.trim(0, c.from, max(c.from, there(t)), s) } })
    // Más allá de donde puede empezar el último, se movería lo que se ve.
    val n = o.via { it.trim(0, max(0, there(t.coerceIn(0, lastSpot))), c.to, s) }; return unless(tuned(id) { from(n, a + ((n.clip.from - c.from) / c.speed.toDouble()).roundToLong()) }) }
/** Null si más despacio se juntarían demasiados. */
fun VideoEdit.speedTop(id: Int, v: Float): VideoEdit? = unless(tuned(id) { t -> t.via { it.speed(0, v) } })
/** Corta [id] en [t]; el lado de la derecha es nuevo. Null si no se puede. */
fun VideoEdit.splitTop(id: Int, t: Long, frame: Long): VideoEdit? { val i = tops.indexOfFirst { it.id == id }; val o = tops.getOrNull(i) ?: return null; val a = startOf(o); if (tops.size >= VideoTop.MOST || t <= a || t >= endOf(o)) return null
    val (x, y) = VideoEdit(listOf(o.clip)).split(t - a) { frame }?.clips ?: return null
    return copy(tops = tops.take(i) + o.copy(clip = x) + from(o.copy(clip = y.copy(id = nextTop())), a + x.length) + tops.drop(i + 1)) }
/** Otro igual, justo detrás. Null si ahí ya no se vería o no cabe. */
fun VideoEdit.duplicateTop(id: Int): VideoEdit? { val i = tops.indexOfFirst { it.id == id }; val o = tops.getOrNull(i) ?: return null; val b = startOf(o) + o.clip.length; if (b > lastSpot) return null
    return unless(copy(tops = tops.take(i + 1) + from(o.copy(clip = o.clip.copy(id = nextTop())), b) + tops.drop(i + 1))) }
/** Uno hacia delante ([up]) o hacia atrás. */
fun VideoEdit.liftTop(id: Int, up: Boolean): VideoEdit { val i = tops.indexOfFirst { it.id == id }; val j = if (up) i + 1 else i - 1; return if (i < 0 || j !in tops.indices) this else copy(tops = tops.toMutableList().also { it.add(j, it.removeAt(i)) }) }

/** Lo que mide, sin girar, en un resultado de [w] × [h]. */
internal fun VideoTop.box(s: VideoSource, w: Int, h: Int): Pair<Float, Float> { val odd = clip.turns % 2 == 1; val sw = if (odd) s.height else s.width; val sh = if (odd) s.width else s.height; val z = min(w / sw.toFloat(), h / sh.toFloat()) * size; return sw * z to sh * z }

/** Dónde y cuándo va cada uno en un resultado de [w] × [h]. */
internal fun VideoEdit.above(sources: Map<String, VideoSource>, w: Int, h: Int, frame: Long, low: List<Pair<Long, Float>>): List<VideoPlan.Top> = tops.mapNotNull { t ->
    val c = t.clip; val s = sources[c.file] ?: return@mapNotNull null; val (a, b) = framed(startOf(t), endOf(t), frame)
    // Empieza y acaba en un fotograma, como las capas, pero nunca más allá de lo que hay en el archivo: ahí no se vería nada.
    val left = ((s.duration - c.from) / c.speed.toDouble()).toLong(); val long = if (b - a <= left) b - a else left / frame * frame; if (long <= 0) return@mapNotNull null
    val (pw, ph) = t.box(s, w, h); val sound = Swell(c.fadeIn, c.fadeOut, long, c.slope)
    VideoPlan.Top(t.id, VideoPlan.Part(c.file, a, long, c.from, min(c.source(long), s.duration), t.x * w - pw / 2, t.y * h - ph / 2, pw, ph, c.volume, c.turns, c.flip, sound.up, sound.down, c.slope, c.color, low, level = c.levels.line(c.from, c.speed, long), tone = c.tone), t.angle, t.alpha, t.mix, min(pw, ph) * t.border, t.ink, min(pw, ph) / 2 * t.corner, t.hole, t.mask)
}
