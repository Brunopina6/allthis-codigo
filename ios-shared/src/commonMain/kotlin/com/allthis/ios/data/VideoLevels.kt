package com.allthis.ios.data

import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToLong

// Bloque 4j: puntos de volumen. Se dice a cuánto suena algo en unos momentos, y el volumen va solo de uno a otro.

/** En el momento [at] del archivo suena a la parte [v] de su volumen, de 0 a 1. Va con el archivo: al recortar, dividir o cambiar la velocidad, cada punto sigue en lo que sonaba ahí. */
@Serializable
data class VideoLevel(val at: Long, val v: Float) {
    companion object { /** Más en un sonido no se ha probado. */ const val MOST = 40; /** Por debajo de esto no se oye. */ internal const val HUSH = 0.02f; internal const val FAR = 86_400 * VideoTime.SECOND }
}

/** En orden, sin dos en el mismo momento y dentro de lo permitido. */
internal fun List<VideoLevel>.tidyLevels(): List<VideoLevel> = if (isEmpty()) this else map { VideoLevel(it.at.coerceIn(-VideoLevel.FAR, VideoLevel.FAR), if (it.v.isNaN()) 1f else it.v.coerceIn(0f, 1f)) }.sortedBy { it.at }.distinctBy { it.at }.take(VideoLevel.MOST)
/** Los mismos, cuando lo que sonaba en un momento está ahora [by] más tarde. */
internal fun List<VideoLevel>.later(by: Long) = if (by == 0L) this else map { it.copy(at = it.at + by) }
/** A qué parte suena en [t] del archivo: antes del primero, como en él; después del último, igual. */
fun List<VideoLevel>.levelAt(t: Long): Float { val n = indexOfLast { it.at <= t }; if (n < 0) return firstOrNull()?.v ?: 1f; val a = this[n]; val b = getOrNull(n + 1) ?: return a.v; return a.v + (b.v - a.v) * ((t - a.at).toDouble() / (b.at - a.at)).toFloat() }

/** De [a] a [b] del archivo, lo que se oye. */
internal fun List<VideoLevel>.loud(a: Long, b: Long): List<Pair<Long, Long>> = if (isEmpty()) listOf(a to b) else (listOf(a) + map { it.at }.filter { it > a && it < b } + b).zipWithNext().filter { (x, y) -> max(levelAt(x), levelAt(y)) > VideoLevel.HUSH }

/** Dónde está cada punto de algo que suena durante [long] desde [from] de su archivo y a [speed], contando desde que empieza, y a cuánto suena al empezar y al acabar. Vacío si no hay puntos. */
internal fun List<VideoLevel>.line(from: Long, speed: Float, long: Long): List<Pair<Long, Float>> {
    if (isEmpty()) return emptyList(); fun file(t: Long) = from + if (speed == 1f) t else (t * speed.toDouble()).roundToLong()
    return listOf(0L to levelAt(from)) + mapNotNull { p -> spot(p.at, from, speed).takeIf { it in 1 until long }?.let { it to p.v } }.distinctBy { it.first } + (long to levelAt(file(long)))
}
/** El momento [t] del archivo, contando desde que empieza a sonar. */
internal fun spot(t: Long, from: Long, speed: Float): Long = if (speed == 1f) t - from else ((t - from) / speed.toDouble()).roundToLong()

/** Donde cambian [f] y [g] a la vez, su producto no es una recta: ahí, cada tramo de [cuts] se parte en cuatro. */
internal fun bent(cuts: List<Long>, f: (Long) -> Float, g: (Long) -> Float): List<Long> = cuts.zipWithNext { x, y -> if (y - x >= 4 && f(x) != f(y) && g(x) != g(y)) (0..3).map { x + (y - x) * it / 4 } else listOf(x) }.flatten() + cuts.last()
/** Los tramos [ramps], cambiados según [line]. Cubren lo mismo. */
internal fun shaped(ramps: List<VideoPlan.Ramp>, line: List<Pair<Long, Float>>): List<VideoPlan.Ramp> { if (line.isEmpty()) return ramps
    fun at(t: Long): Float { val n = line.indexOfLast { it.first <= t }; if (n < 0) return line.first().second; val a = line[n]; val b = line.getOrNull(n + 1) ?: return a.second; return a.second + (b.second - a.second) * ((t - a.first).toDouble() / (b.first - a.first)).toFloat() }
    return ramps.flatMap { r -> val end = r.at + r.length; fun own(t: Long) = if (t >= end) r.b else r.a + (r.b - r.a) * ((t - r.at).toDouble() / r.length).toFloat()
        bent(listOf(r.at) + line.map { it.first }.filter { it > r.at && it < end } + end, ::own, ::at).zipWithNext { x, y -> VideoPlan.Ramp(x, y - x, (own(x) * at(x)).coerceIn(0f, 1f), (own(y) * at(y)).coerceIn(0f, 1f)) } }
}

/** Algo que suena, en la línea de tiempo: desde [start] y durante [long]. */
class Levelled(val start: Long, val long: Long, val from: Long, val speed: Float, val volume: Float, val levels: List<VideoLevel>) {
    /** Cuándo suena el punto [p], en el resultado. */
    fun time(p: VideoLevel) = start + spot(p.at, from, speed)
    /** Los que se oyen. */
    val inside: List<VideoLevel> get() = levels.filter { time(it) in start until start + long }
    /** Los que cuentan: los que se oyen y, a cada lado, el primero que no, que dice a cuánto suena en el borde. */
    val useful: List<VideoLevel> get() { val a = levels.indexOfLast { time(it) < start }.coerceAtLeast(0); val b = levels.indexOfFirst { time(it) >= start + long }; return levels.subList(a, if (b < 0) levels.size else b + 1) }
    /** El momento del archivo que suena en [t]; null si ahí no suena. */
    fun file(t: Long): Long? = if (t !in start until start + long) null else from + ((t - start) * speed.toDouble()).roundToLong()
    /** El punto que está en el fotograma de [t]. */
    fun on(t: Long, frame: Long): VideoLevel? = inside.filter { abs(time(it) - t) * 2 <= frame }.minByOrNull { abs(time(it) - t) }
}
