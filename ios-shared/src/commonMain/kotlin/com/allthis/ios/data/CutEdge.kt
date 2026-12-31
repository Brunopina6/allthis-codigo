package com.allthis.ios.data

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

// Fotomontaje, bloque M2: el borde de un recorte y el lazo. Aquí solo hay cuentas sobre la máscara; la foto no se toca.

/** Cómo se cambia el borde de lo que se ve. [grow]: hacia fuera (más de 0) o hacia dentro; [blur]: lo que se difumina. Los dos, en partes del lado mayor de la foto. */
data class CutEdge(val grow: Float = 0f, val blur: Float = 0f) {
    val none get() = grow == 0f && blur == 0f

    /** [v] (0 a 255, [w] × [h]) con el borde cambiado. El borde de la propia foto no cuenta: ahí no se come nada. */
    fun on(v: ByteArray, w: Int, h: Int): ByteArray {
        val long = max(w, h); var o = v
        if (grow != 0f) {
            // Cada cuadro toma lo más visible (o, hacia dentro, lo menos) de lo que tiene alrededor: un borde suave, como el del pelo, se mueve sin endurecerse.
            val r = kotlin.math.abs(grow) * long; val whole = r.toInt(); val part = r - whole; val src = if (grow > 0) o else o.flipped()
            val x = if (r >= FINE) wide(src, w, h, r.roundToInt()) else { val p = wide(src, w, h, whole); if (part < 0.01f) p else { val q = wide(src, w, h, whole + 1); ByteArray(p.size) { i -> val m = p[i].toInt() and 255; (m + ((q[i].toInt() and 255) - m) * part).roundToInt().toByte() } } }
            o = if (grow > 0) x else x.flipped()
        }
        return if (blur > 0f) soft(o, w, h, blur * long) else o
    }

    companion object {
        const val GROW = 0.03f; const val BLUR = 0.02f

        /** Con un radio así, medio cuadro no se nota: basta con el entero. */
        private const val FINE = 8f
        private fun ByteArray.flipped() = ByteArray(size) { (255 - (this[it].toInt() and 255)).toByte() }

        /** El mayor valor a [r] cuadros o menos de cada uno, en redondo. Lo de fuera de la foto no cuenta. */
        internal fun wide(v: ByteArray, w: Int, h: Int, r: Int): ByteArray {
            if (r <= 0) return v; val out = v.copyOf(); val reach = IntArray(r + 1) { d -> sqrt((r * r - d * d).toFloat()).roundToInt() }; val line = IntArray(w); val pre = IntArray(w + 4 * r + 2); val suf = IntArray(w + 4 * r + 2)
            for (y in 0 until h) {
                val row = y * w; var l = 0; while (l < w && v[row + l] == 0.toByte()) l++; if (l == w) continue; var e = w; while (v[row + e - 1] == 0.toByte()) e--
                var had = -1; var x0 = 0; var x1 = 0
                for (d in 0..r) {
                    val c = reach[d]; if (y - d < 0 && y + d >= h) break
                    if (c != had) { had = c; x0 = max(0, l - c); x1 = min(w, e + c)
                        // El mayor de cada ventana de 2c + 1 con dos pasadas, sea cual sea su ancho (van Herk).
                        val n = x1 - x0 + 2 * c; val win = 2 * c + 1; for (i in 0 until n) { val x = x0 - c + i; val q = if (x in 0 until w) v[row + x].toInt() and 255 else 0; pre[i] = if (i % win == 0) q else max(pre[i - 1], q) }
                        for (i in n - 1 downTo 0) { val x = x0 - c + i; val q = if (x in 0 until w) v[row + x].toInt() and 255 else 0; suf[i] = if (i == n - 1 || i % win == win - 1) q else max(suf[i + 1], q) }
                        for (x in x0 until x1) line[x] = max(suf[x - x0], pre[x - x0 + 2 * c]) }
                    for (k in 0..(if (d == 0) 0 else 1)) { val to = if (k == 0) y - d else y + d; if (to !in 0 until h) continue; val at = to * w; for (x in x0 until x1) if (line[x] > (out[at + x].toInt() and 255)) out[at + x] = line[x].toByte() }
                }
            }
            return out
        }

        /** Difuminado, con tres medias seguidas: se parece mucho al de campana y cuesta lo mismo con cualquier [r]. */
        private fun soft(v: ByteArray, w: Int, h: Int, r: Float): ByteArray {
            var a = FloatArray(v.size) { (v[it].toInt() and 255).toFloat() }; var b = FloatArray(v.size); val k = r / 1.8f
            repeat(3) { run(a, b, w, h, 1, w, k); run(b, a, h, w, w, 1, k) }
            return ByteArray(v.size) { a[it].roundToInt().coerceIn(0, 255).toByte() }
        }
        /** La media de cada cuadro con los que tiene a [r] o menos en su línea; [r] puede no ser entero. Más allá del borde de la foto, lo del borde. */
        private fun run(a: FloatArray, b: FloatArray, n: Int, lines: Int, step: Int, next: Int, r: Float) {
            val whole = r.toInt(); val part = r - whole; val all = 2 * r + 1
            for (l in 0 until lines) {
                val o = l * next; fun at(i: Int) = a[o + i.coerceIn(0, n - 1) * step]
                var sum = 0.0; for (i in -whole..whole) sum += at(i)
                for (i in 0 until n) { b[o + i * step] = ((sum + part * (at(i - whole - 1) + at(i + whole + 1))) / all).toFloat(); sum += at(i + whole + 1) - at(i - whole) }
            }
        }
    }
}

/** Lo rodeado con el dedo. */
object CutLasso {
    /** Cuánto queda cada cuadro de [w] × [h] dentro de [points] (x, y, x, y… en partes de la foto), que se cierra solo. Si la línea se cruza, cuenta todo lo rodeado. */
    fun cover(points: List<Float>, w: Int, h: Int): FloatArray {
        val out = FloatArray(w * h); val n = points.size / 2; if (n < 3) return out
        val px = FloatArray(n) { points[it * 2] * w }; val py = FloatArray(n) { points[it * 2 + 1] * h }; val xs = FloatArray(n); val turns = IntArray(n)
        // Cuatro rayas por fila; a lo ancho, la parte exacta de cada cuadro.
        for (s in max(0, (py.min() * ROWS).toInt() - 1) until min(h * ROWS, (py.max() * ROWS).toInt() + 2)) {
            val y = (s + 0.5f) / ROWS; var c = 0
            for (i in 0 until n) { val j = if (i == n - 1) 0 else i + 1; val a = py[i]; val b = py[j]; if ((a <= y) == (b <= y)) continue
                val x = px[i] + (y - a) / (b - a) * (px[j] - px[i]); var p = c++; while (p > 0 && xs[p - 1] > x) { xs[p] = xs[p - 1]; turns[p] = turns[p - 1]; p-- }; xs[p] = x; turns[p] = if (b > a) 1 else -1 }
            val row = s / ROWS * w; var turn = 0
            for (i in 0 until c - 1) { turn += turns[i]; if (turn == 0) continue
                val l = xs[i].coerceIn(0f, w.toFloat()); val r = xs[i + 1].coerceIn(0f, w.toFloat()); if (r <= l) continue
                for (x in l.toInt() until min(w, r.toInt() + 1)) out[row + x] += (min(r, x + 1f) - max(l, x.toFloat())).coerceAtLeast(0f) / ROWS }
        }
        for (i in out.indices) if (out[i] > 1f) out[i] = 1f
        return out
    }
    private const val ROWS = 4
}
