package com.allthis.ios.data

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

// Montar al ritmo: las marcas que se ponen a mano sobre un audio, siguiendo su compás. Van con el audio, en el tiempo de su archivo: al moverlo, cortarlo o repetirlo, cada una
// sigue en lo que sonaba ahí. No se oyen ni salen en el vídeo: sirven para que los cortes y lo de encima encajen.

object VideoBeat {
    /** Marcas en un audio. Más no se ha probado. */
    const val MOST = 400
    /** Más juntas son el mismo golpe, tocado dos veces. */
    const val GAP = VideoClip.LEAST
}

/** En orden, sin dos en el mismo golpe y dentro de lo permitido. */
internal fun List<Long>.tidyBeats(): List<Long> = if (isEmpty()) this else buildList { for (t in this@tidyBeats.filter { it in 0..VideoLevel.FAR }.sorted()) if (size < VideoBeat.MOST && (isEmpty() || t - last() >= VideoBeat.GAP)) add(t) }

/** El momento del archivo que suena en [t] de un vídeo que dura [total]; null si ahí no suena. */
fun VideoSound.fileAt(t: Long, total: Long): Long? = if (t < start || t >= start + length(total)) null else if (loops) from + (skip + t - start).mod(to - from) else from + t - start

/** Cuándo suenan sus marcas en un vídeo que dura [total], en orden; repitiéndose, en cada vuelta. Solo las de [a] a [b], los dos incluidos: un vídeo largo puede tener miles. */
fun VideoSound.beatTimes(total: Long, a: Long = 0, b: Long = total): List<Long> {
    val low = max(a, start); val high = min(b, start + length(total) - 1); if (beats.isEmpty() || high < low) return emptyList()
    if (!loops) return beats.mapNotNull { t -> (start + t - from).takeIf { t in from until to && it in low..high } }
    val lap = to - from; val l = beats.filter { it in from until to }; val first = start - skip
    return buildList { var s = first + (low - first) / lap * lap; while (s <= high) { for (t in l) (s + t - from).let { if (it in low..high) add(it) }; s += lap } }
}
/** Lo que hay entre dos momentos del archivo, tal como se oyen: repitiéndose, el final de una vuelta está al lado del principio de la siguiente. */
private fun VideoSound.apart(x: Long, y: Long): Long { val d = abs(x - y); return if (loops && x in from until to && y in from until to) min(d, to - from - d) else d }
/** Con otra marca en [f] del archivo. Igual que estaba si no cabe o si ya se oye una en ese golpe; si la de ese golpe está en lo recortado, donde no se ve, deja su sitio a esta. */
fun VideoSound.withBeat(f: Long): VideoSound { if (closeBeats(f) > 0) return this; val l = beats.filter { apart(it, f) >= VideoBeat.GAP }; return if (l.size >= VideoBeat.MOST) this else copy(beats = (l + f).sorted()) }
/** Cuántas se oyen en ese golpe: ninguna, una o, entre dos muy juntas, las dos. */
fun VideoSound.closeBeats(f: Long): Int = beats.count { it in from until to && apart(it, f) < VideoBeat.GAP }
/** La de ese golpe, llevada a [f]. Entre dos no se toca ninguna: habría que quitar una. */
fun VideoSound.pullBeat(f: Long): VideoSound = if (closeBeats(f) != 1) this else copy(beats = (beats.filter { apart(it, f) >= VideoBeat.GAP } + f).sorted())
/** Todas, [by] más tarde: con el dedo siempre se llega un poco tarde, y siempre parecido. Las que se salgan del principio se quedan donde están todas: no se mueve ninguna. */
fun VideoSound.slideBeats(by: Long): VideoSound = if (beats.isEmpty() || beats.first() + by < 0) this else copy(beats = beats.map { it + by })

/** Las marcas de ritmo de [a] a [b], de todos los audios menos [except]. [total]: como si el vídeo durara eso. */
fun VideoEdit.beatsIn(a: Long, b: Long, except: Int? = null, total: Long = duration): List<Long> = if (sounds.all { it.beats.isEmpty() }) emptyList() else sounds.filter { it.id != except }.flatMap { it.beatTimes(total, a, b) }
/** Las que puede alcanzar algo que empieza en [t] y dura [long], a menos de [near]. */
internal fun VideoEdit.beatsBy(t: Long, long: Long, near: Long, except: Int? = null): List<Long> = beatsIn(t - near, t + near, except) + if (long == 0L) emptyList() else beatsIn(t + long - near, t + long + near, except)
/**
 * Hasta dónde recortar el trozo [i] por la izquierda ([left]) o por la derecha, en vez de hasta [t] de su archivo, para que el corte de después caiga en la marca que tenga a menos
 * de [near]. Por cualquiera de los dos lados, lo que se mueve en el vídeo es ese corte. Igual que [t] si no hay marca, o si al final no caería en ella.
 */
fun VideoEdit.trimToBeat(i: Int, left: Boolean, t: Long, s: VideoSource, near: Long): Long {
    val c = clips.getOrNull(i) ?: return t; fun cut(t: Long) = if (left) trim(i, t, c.to, s) else trim(i, c.from, t, s)
    fun VideoEdit.edge() = clips[i].let { if (left) it.from else it.to }
    var e = cut(t); val now = e.cutAfter(i); val b = beatsIn(now - near, now + near, total = max(duration, now + near + 1)).minByOrNull { abs(it - now) } ?: return t
    // Con una transición que se acorta, el corte se mueve menos que el borde: se va acercando. Sale siempre del borde ya ajustado: un dedo que tiembla no lo hace saltar.
    var best = t; var miss = grain(s, c) + 1
    repeat(12) { val off = b - e.cutAfter(i); if (abs(off) < miss) { miss = abs(off); best = e.edge() }; if (off == 0L) return best
        val by = (off * c.speed.toDouble()).roundToLong(); val n = cut(if (left) e.edge() - by else e.edge() + by); if (n.edge() == e.edge()) return best; e = n }
    return best
}
/** Un fotograma del archivo, en el resultado: lo más fino que se puede cortar. */
private fun grain(s: VideoSource, c: VideoClip) = max(1, (s.frame / c.speed.toDouble()).toLong())
/** Dónde se ve el corte con el que acaba el trozo [i]: con transición, a la mitad. */
internal fun VideoEdit.cutAfter(i: Int): Long = start(i) + clips[i].length - (laps.getOrNull(i + 1) ?: 0L) / 2

/** El montaje con los cortes llevados a las marcas. [moved]: cuántos caen ahora en una, de [cuts]. */
class OnBeat(val edit: VideoEdit, val moved: Int, val cuts: Int)
/**
 * Lleva cada corte a la marca más cercana del audio [id], o de todos, alargando o acortando por el final el trozo de antes. Los de detrás se corren, y el orden no cambia.
 * Un corte se queda donde estaba si no hay marca a la que su trozo pueda llegar con lo que dura su archivo, o si una transición de al lado cambiaría.
 */
fun VideoEdit.toBeats(id: Int? = null, source: (VideoClip) -> VideoSource?): OnBeat {
    // Al alargar un trozo suenan marcas que antes quedaban después del final.
    val far = duration + clips.sumOf { c -> source(c)?.let { ((it.duration - c.to) / c.speed.toDouble()).toLong() } ?: 0L }
    val own = sounds.filter { (id == null || it.id == id) && it.beats.isNotEmpty() }; var e = this; var n = 0; if (own.isEmpty()) return OnBeat(this, 0, clips.lastIndex.coerceAtLeast(0))
    for (i in 0 until clips.lastIndex) { val c = e.clips[i]; val s = source(c) ?: continue; val a = e.start(i); val half = e.laps[i + 1] / 2; val now = e.cutAfter(i)
        val least = a + VideoClip.LEAST - half; val most = a + ((s.duration - c.from) / c.speed.toDouble()).toLong() - half
        var long = true; var short = true
        for (b in own.flatMap { it.beatTimes(far, least, most) }.distinct().sortedBy { abs(it - now) }) { if (if (b > now) !long else !short) continue
            val to = min(s.duration, c.from + ((b + half - a) * c.speed.toDouble()).roundToLong()); val t = if (to == c.to) e else e.trim(i, c.from, to, s)
            // Más lejos por ese lado, las transiciones cambiarían igual o más: no hace falta probarlo.
            if (t.laps != e.laps) { if (b > now) long = false else short = false; continue }
            if (abs(t.cutAfter(i) - b) > grain(s, c)) continue
            e = t; n++; break
        } }
    return OnBeat(e, n, clips.lastIndex.coerceAtLeast(0))
}
