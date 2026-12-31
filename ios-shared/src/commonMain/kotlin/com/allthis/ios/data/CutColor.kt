package com.allthis.ios.data

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// Fotomontaje, bloque M2: el color del fondo antiguo que se queda pegado al borde de un recorte. Se tapa con los colores de dentro.

/** Con qué se repinta el borde de una foto de [w] × [h]. [ink]: los colores de dentro, llevados hacia fuera (ARGB, sin partes transparentes). [band]: cuánto se pone de ellos en cada sitio, de 0 a 255. */
class CutColor(val w: Int, val h: Int, val ink: IntArray, val band: ByteArray) {
    /** Las dos cosas en una imagen: [ink] con la transparencia de [band], ya multiplicado por ella. */
    fun paint() = IntArray(w * h) { i -> val a = band[i].toInt() and 255; val c = ink[i]; fun m(s: Int) = (((c shr s and 255) * a + 127) / 255) shl s
        (a shl 24) or m(16) or m(8) or m(0) }
    companion object {
        /** Lado mayor con el que se calcula: un color sin detalle no necesita más. */
        const val SIDE = 1024
        /** Hasta dónde se mete en lo recortado, en partes del lado mayor. */
        const val DEEP = 0.007f
        /** Y en una foto pequeña, por lo menos estos puntos. */
        private const val LEAST = 2.5f

        /** [px]: la foto (ARGB). [alpha]: lo que se ve de ella, de 0 a 255, con las mismas medidas. */
        fun of(px: IntArray, alpha: ByteArray, w: Int, h: Int): CutColor {
            val deep = max(DEEP, LEAST / max(w, h)).coerceAtMost(CutEdge.GROW); val inner = CutEdge(-deep, deep / 4).on(alpha, w, h); val reach = CutEdge(min(CutEdge.GROW, deep * 1.5f)).on(inner, w, h); val near = CutEdge(deep / 2).on(alpha, w, h)
            // Lo de bien dentro manda. Donde no hay nada bien dentro cerca, como en un mechón suelto, cuenta lo más tupido que haya: si no, cogería el color de lejos.
            val t = Layer(w, h); for (i in px.indices) { val a = (alpha[i].toInt() and 255) / 255f; val n = min(inner[i].toInt() and 255, alpha[i].toInt() and 255) / 255f; val k = min(1f, n * n + 0.25f * (1 - (reach[i].toInt() and 255) / 255f) * a * a * a * a) * (px[i] ushr 24) / 255f
                t.k[i] = k; t.r[i] = k * (px[i] shr 16 and 255); t.g[i] = k * (px[i] shr 8 and 255); t.b[i] = k * (px[i] and 255) }
            t.fill(); val out = IntArray(w * h) { i -> (255 shl 24) or (t.r[i].roundToInt().coerceIn(0, 255) shl 16) or (t.g[i].roundToInt().coerceIn(0, 255) shl 8) or t.b[i].roundToInt().coerceIn(0, 255) }
            return CutColor(w, h, out, ByteArray(w * h) { /* Lejos de lo que se ve, la foto tal cual: al pintar ahí hay que ver lo que hay. */ min(255 - (inner[it].toInt() and 255), near[it].toInt() and 255).toByte() })
        }

        /** Colores con su peso ([k]). Los huecos se rellenan con lo de alrededor, mirándolo cada vez más en pequeño. */
        private class Layer(val w: Int, val h: Int) {
            val r = FloatArray(w * h); val g = FloatArray(w * h); val b = FloatArray(w * h); val k = FloatArray(w * h)
            /** Deja en cada sitio el color ya sin peso. */
            fun fill() {
                val less = if (w <= 1 && h <= 1) null else Layer((w + 1) / 2, (h + 1) / 2).also { o ->
                    for (y in 0 until h) for (x in 0 until w) { val i = y * w + x; val j = y / 2 * o.w + x / 2; o.r[j] += r[i]; o.g[j] += g[i]; o.b[j] += b[i]; o.k[j] += k[i] }
                    // Más de uno no pesa más: si no, lo grande de lejos taparía lo pequeño de cerca.
                    for (j in o.k.indices) if (o.k[j] > 1f) { val q = 1 / o.k[j]; o.r[j] *= q; o.g[j] *= q; o.b[j] *= q; o.k[j] = 1f }
                    o.fill() }
                for (y in 0 until h) for (x in 0 until w) { val i = y * w + x; val m = k[i]; if (less == null) { val q = if (m > 0f) 1 / m else 0f; r[i] *= q; g[i] *= q; b[i] *= q; continue }
                    val rest = 1 - min(1f, m); if (rest <= 0f) continue
                    // Entre los cuatro más cercanos de la de menos detalle, para que no se noten cuadros.
                    val sx = ((x + 0.5f) / 2 - 0.5f).coerceIn(0f, less.w - 1f); val sy = ((y + 0.5f) / 2 - 0.5f).coerceIn(0f, less.h - 1f); val x0 = sx.toInt(); val y0 = sy.toInt(); val x1 = min(x0 + 1, less.w - 1); val y1 = min(y0 + 1, less.h - 1); val fx = sx - x0; val fy = sy - y0
                    fun mix(v: FloatArray) = (v[y0 * less.w + x0] * (1 - fx) + v[y0 * less.w + x1] * fx) * (1 - fy) + (v[y1 * less.w + x0] * (1 - fx) + v[y1 * less.w + x1] * fx) * fy
                    r[i] += rest * mix(less.r); g[i] += rest * mix(less.g); b[i] += rest * mix(less.b) }
            }
        }

        /** Las medidas con las que se calcula una foto de [w] × [h]. */
        fun size(w: Int, h: Int): Pair<Int, Int> { val k = min(1f, SIDE / max(w, h).toFloat()); return max(1, (w * k).roundToInt()) to max(1, (h * k).roundToInt()) }
    }
}
