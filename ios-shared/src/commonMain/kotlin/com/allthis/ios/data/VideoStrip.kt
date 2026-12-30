package com.allthis.ios.data

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToLong

/** Las cuentas de la línea de tiempo: qué trozo cae en cada sitio y qué miniatura lleva. El punto que se ve está siempre en el centro. [k]: píxeles por cada unidad de tiempo. */
data class VideoStrip(val edit: VideoEdit, val at: Long, val width: Float, val k: Float) {
    data class Cell(val clip: Int, val x: Float, val w: Float, val file: String, val t: Long)

    fun x(t: Long): Float = width / 2 + (t - at) * k
    fun time(x: Float): Long = at + ((x - width / 2) / k.toDouble()).roundToLong()
    /** De dónde a dónde va el trozo [i]. */
    fun span(i: Int): Pair<Float, Float> { val s = edit.start(i); return x(s) to x(s + edit.clips[i].length) }

    /** Dónde va el botón de cada corte: el trozo que entra y el centro de lo que comparten. Sin sitio para [room] píxeles a cada lado, no lleva. */
    fun seams(room: Float): List<Pair<Int, Float>> = (1..edit.clips.lastIndex).filter { i -> listOf(i - 1, i).all { edit.alone(it) * k >= if (it == 0 || it == edit.clips.lastIndex) room else room * 1.5f } }.map { it to x(edit.start(it) + edit.laps[it] / 2) }

    /** Las casillas entre [from] y [to] píxeles, cada una con el tiempo de su miniatura. [cell]: lo ancho que es cada una en ese archivo. */
    fun cells(from: Float, to: Float, cell: (String) -> Float): List<Cell> {
        val out = mutableListOf<Cell>()
        edit.clips.forEachIndexed { i, c ->
            val (a, b) = span(i)
            if (b <= from || a >= to) return@forEachIndexed
            val w = cell(c.file); val step = step(w / k.toDouble() * c.speed)
            // Las casillas se cuentan desde donde empezaría el archivo: al recortar por delante, las imágenes no bailan.
            val zero = a - (c.from / c.speed.toDouble() * k).toFloat(); var n = floor((maxOf(a, from) - zero) / w).toInt()
            while (true) { val x = zero + n * w; if (x >= minOf(b, to)) break; out += Cell(i, x, w, c.file, ((n * w / k.toDouble() * c.speed).toLong().coerceAtLeast(0) / step) * step); n++ }
        }
        return out
    }

    companion object {
        /** Cada cuánto hay miniatura: a saltos del doble, para que al ampliar poco a poco sirvan las que ya están. */
        fun step(cell: Double): Long { var s = VideoTime.SECOND / 4; while (s * 2 <= cell) s *= 2; return s }
        /** Cada cuánto lleva número la regla, para que entre dos quepan [room] unidades de tiempo. */
        fun tick(room: Double): Long { val s = VideoTime.SECOND; return listOf(s / 2, s, 2 * s, 5 * s, 10 * s, 15 * s, 30 * s, 60 * s, 120 * s, 300 * s, 600 * s, 1800 * s, 3600 * s).firstOrNull { it >= room } ?: (3600 * s * 4) }
    }
}

/** Miniaturas en memoria, con un tope. La que falta se cambia por la más cercana del mismo vídeo mientras llega. */
class VideoThumbs<T>(private val limit: Int = 120) {
    private val got = LinkedHashMap<Pair<String, Long>, T>()
    fun has(file: String, t: Long) = (file to t) in got
    fun near(file: String, t: Long): T? = got[file to t] ?: got.entries.filter { it.key.first == file }.minByOrNull { abs(it.key.second - t) }?.value
    /** [keep]: las que se están viendo, que no se quitan. */
    fun put(file: String, t: Long, v: T, keep: Set<Pair<String, Long>>) {
        got[file to t] = v
        if (got.size > limit) got.keys.filter { it !in keep }.take(got.size - limit).forEach { got.remove(it) }
    }
    val size: Int get() = got.size
}
