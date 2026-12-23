package com.allthis.ios.data

import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.sqrt

// Editor de fotos, bloque 2b: nitidez, ruido y viñeta. La cuenta se hace aquí, fila a fila, y es la misma en el iPhone y en el
// ordenador: los filtros de Core Image no dicen su fórmula y la vista previa no se podría comprobar.

@Serializable
data class PhotoDetail(
    /** De 0 a 1. */
    val sharpen: Float = 0f, val noise: Float = 0f,
    /** De −1 (bordes oscuros) a 1 (bordes claros). */
    val vignette: Float = 0f,
    /** Lo grande que es el centro sin tocar y lo suave que es el paso, de 0 a 1. */
    val size: Float = 0.5f, val soft: Float = 0.5f,
) {
    fun clamped(): PhotoDetail {
        fun ok(v: Float, lo: Float, or: Float = 0f) = if (v.isNaN()) or else v.coerceIn(lo, 1f)
        val v = ok(vignette, -1f)
        // Sin viñeta, su tamaño no cambia nada: dos ediciones que se ven igual tienen que ser iguales.
        return PhotoDetail(ok(sharpen, 0f), ok(noise, 0f), v, if (v == 0f) 0.5f else ok(size, 0f, 0.5f), if (v == 0f) 0.5f else ok(soft, 0f, 0.5f))
    }
}

/**
 * Nitidez, ruido y viñeta para una imagen concreta. [scale]: píxeles del resultado por cada píxel de la foto; el ruido vive en los de la
 * foto y en una reducción ya casi no está. [fullW] × [fullH] es la imagen entera, aunque se dibuje solo la ventana que empieza en [ox], [oy].
 */
class DetailMap private constructor(private val d: PhotoDetail, private val scale: Float, private val fullW: Int, private val fullH: Int, private val ox: Int, private val oy: Int) : PixelPass {
    fun window(x: Int, y: Int) = DetailMap(d, scale, fullW, fullH, ox + x, oy + y)

    /** Cuánto se oscurece (o aclara) el borde en un punto de la imagen entera, de 0 a 1. */
    fun edge(x: Float, y: Float): Float {
        val dx = x / fullW * 2 - 1; val dy = y / fullH * 2 - 1
        val from = d.size * 0.7f; val t = ((sqrt((dx * dx + dy * dy) / 2) - from) / (0.1f + d.soft * 0.9f)).coerceIn(0f, 1f)
        return t * t * (3 - 2 * t)
    }

    /**
     * Pasa la imagen de [w] × [h] por aquí. [read] da una fila (0xRRGGBB) y [write] la guarda ya hecha: cada fila se lee una sola vez y
     * antes de escribirla, así que las dos pueden ir sobre la misma memoria.
     */
    override fun run(w: Int, h: Int, read: (Int, IntArray) -> Unit, write: (Int, IntArray) -> Unit) {
        // Brillo y color por separado: el ruido de color se quita con más fuerza y la nitidez no saca bordes de colores.
        val levels = if (d.noise == 0f) emptyList() else NOISE.mapNotNull { (s, t) -> kernel(s * scale)?.let { it to t * d.noise * sqrt(d.noise) } }
        val sharp = if (d.sharpen == 0f) null else kernel(maxOf(maxOf(fullW, fullH) / 2400f, 0.6f * scale))
        // El radio va con el tamaño, pero en una foto (o un recorte) pequeña no baja de medio píxel: no se notaría.
        val ahead = levels.sumOf { it.first.size / 2 } + (sharp?.let { it.size / 2 } ?: 0)
        val px = IntArray(w)
        val first = Lines(w * 3, ahead + 2) { y, o ->
            read(y, px)
            for (x in 0 until w) { val p = px[x]; val r = ((p shr 16) and 255) / 255f; val b = (p and 255) / 255f; val l = LR * r + LG * (((p shr 8) and 255) / 255f) + LB * b; o[x * 3] = l; o[x * 3 + 1] = b - l; o[x * 3 + 2] = r - l }
        }
        // Cada nivel es la foto un poco más borrosa. Lo que un nivel pierde y es pequeño, es ruido; lo grande son bordes y se queda.
        val soft = levels.runningFold(first) { from, (k, _) -> blur(from, w, h, 3, k, ahead + 2) }
        val clean = if (levels.isEmpty()) first else Lines(w * 3, ahead + 2) { y, o ->
            first.at(y).copyInto(o)
            for (n in levels.indices) { val a = soft[n].at(y); val b = soft[n + 1].at(y); val t = levels[n].second
                for (i in o.indices) { val m = if (i % 3 == 0) t else t * 2; o[i] -= (a[i] - b[i]).coerceIn(-m, m) } }
        }
        val light = sharp?.let { k -> blur(Lines(w, ahead + 2) { y, o -> val s = clean.at(y); for (x in 0 until w) o[x] = s[x * 3] }, w, h, 1, k, ahead + 2) }
        val out = IntArray(w)
        for (y in 0 until h) {
            val c = clean.at(y); val s = light?.at(y)
            for (x in 0 until w) {
                var l = c[x * 3]
                if (s != null) { val e = l - s[x]; val big = abs(e) - CORE; if (big > 0) l += minOf(big * 2.2f * d.sharpen, HALO) * (if (e < 0) -1 else 1) }
                var r = l + c[x * 3 + 2]; var b = l + c[x * 3 + 1]; var g = (l - LR * r - LB * b) / LG
                if (d.vignette != 0f) {
                    r = r.coerceIn(0f, 1f); g = g.coerceIn(0f, 1f); b = b.coerceIn(0f, 1f)
                    val v = d.vignette * edge(ox + x + 0.5f, oy + y + 0.5f)
                    if (v < 0) { val k = 1 + v * 0.85f; r *= k; g *= k; b *= k } else { val k = v * 0.75f; r += (1 - r) * k; g += (1 - g) * k; b += (1 - b) * k }
                }
                out[x] = (0xFF shl 24) or (byte(r) shl 16) or (byte(g) shl 8) or byte(b)
            }
            write(y, out)
        }
    }

    private fun byte(v: Float) = (v.coerceIn(0f, 1f) * 255 + 0.5f).toInt()

    /** Filas que se hacen cuando se piden y se guardan mientras alguien puede volver a pedirlas. */
    private class Lines(size: Int, private val n: Int, private val make: (Int, FloatArray) -> Unit) {
        private val tag = IntArray(n) { -1 }; private val rows = Array(n) { FloatArray(size) }
        fun at(y: Int): FloatArray { val i = y % n; if (tag[i] != y) { make(y, rows[i]); tag[i] = y }; return rows[i] }
    }

    /** Desenfoque gaussiano, primero a lo ancho y luego a lo alto. Fuera de la imagen se repite el borde. */
    private fun blur(from: Lines, w: Int, h: Int, ch: Int, k: FloatArray, keep: Int): Lines {
        val r = k.size / 2
        val wide = Lines(w * ch, k.size) { y, o ->
            val s = from.at(y)
            for (x in 0 until w) for (c in 0 until ch) { var v = 0f
                if (x >= r && x < w - r) { var p = (x - r) * ch + c; for (f in k) { v += f * s[p]; p += ch } } else for (i in k.indices) v += k[i] * s[(x + i - r).coerceIn(0, w - 1) * ch + c]
                o[x * ch + c] = v }
        }
        return Lines(w * ch, keep) { y, o -> o.fill(0f); for (i in k.indices) { val s = wide.at((y + i - r).coerceIn(0, h - 1)); val f = k[i]; for (x in o.indices) o[x] += f * s[x] } }
    }

    companion object {
        /** Radio de cada nivel, en píxeles de la foto, y hasta qué diferencia se toma por ruido con el mando al máximo. */
        private val NOISE = listOf(0.8f to 0.034f, 1.6f to 0.02f, 3.2f to 0.011f)
        /** Diferencias más pequeñas no se afilan (serían grano) y ningún borde gana más que [HALO]. */
        private const val CORE = 0.006f
        private const val HALO = 0.16f
        private const val LR = 0.2126f; private const val LG = 0.7152f; private const val LB = 0.0722f

        /** Null si no hay nada que hacer. */
        fun of(e: PhotoEdit, scale: Double, w: Int, h: Int): DetailMap? { val d = e.detail.clamped(); return if (d == PhotoDetail()) null else DetailMap(d, scale.toFloat(), w, h, 0, 0) }

        /** Pesos de un desenfoque; null si es tan pequeño que no llega al píxel de al lado. */
        private fun kernel(sigma: Float): FloatArray? {
            if (sigma < 0.25f) return null
            val r = ceil(sigma * 2.5f).toInt(); val k = FloatArray(2 * r + 1) { exp(-(it - r) * (it - r) / (2 * sigma * sigma)) }; val sum = k.sum()
            return FloatArray(k.size) { k[it] / sum }
        }
    }
}
