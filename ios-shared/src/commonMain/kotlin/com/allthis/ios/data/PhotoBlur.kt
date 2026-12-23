package com.allthis.ios.data

import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Lo que rodea a cada píxel, ya desenfocado, para una zona. Cada píxel cuenta lo que la zona actúa en él: con el fondo elegido, el color
 * del sujeto no entra en la mezcla y no deja un cerco alrededor. Se calcula en cuadros de [f] píxeles, porque desenfocado no tiene
 * detalle. Los
 * píxeles del borde, que llevan algo de los dos, cuentan mucho menos (por eso el cubo). Los cuadros van contados desde la esquina de la imagen entera ([ox], [oy]): un trozo da lo mismo que la imagen.
 */
internal class BlurGrid(private val f: Int, private val sigma: Float, w: Int, h: Int, private val ox: Int, private val oy: Int) {
    private val cx = ox / f; private val cy = oy / f; private val gw = (ox + w - 1) / f - cx + 1; private val gh = (oy + h - 1) / f - cy + 1
    /** Rojo, verde y azul ya multiplicados por su peso, y el peso. */
    private var v = FloatArray(gw * gh * 4)

    fun add(y: Int, w: Int, px: FloatArray, k: FloatArray) {
        val row = ((y + oy) / f - cy) * gw; var i = 0
        for (x in 0 until w) { val q = k[x] * k[x] * k[x]; if (q > 0f) { val at = (row + (x + ox) / f - cx) * 4; v[at] += px[i] * q; v[at + 1] += px[i + 1] * q; v[at + 2] += px[i + 2] * q; v[at + 3] += q }; i += 3 }
    }

    /** Fuera de la imagen no hay nada, y nada pesa cero: el borde no se oscurece. */
    fun finish() {
        // Juntar en cuadros y volver a unirlos ya desenfoca un poco: se descuenta. Con cuadros de un píxel no hay nada que descontar.
        val s = sqrt(max(0.02f, (sigma / f) * (sigma / f) - if (f == 1) 0f else 0.25f)); val r = ceil(s * 3).toInt(); val g = FloatArray(2 * r + 1) { exp(-(it - r) * (it - r) / (2 * s * s)) }; val o = FloatArray(v.size)
        for (y in 0 until gh) for (x in 0 until gw) { val to = (y * gw + x) * 4; for (i in max(-r, -x)..min(r, gw - 1 - x)) { val m = g[i + r]; val from = to + i * 4; o[to] += v[from] * m; o[to + 1] += v[from + 1] * m; o[to + 2] += v[from + 2] * m; o[to + 3] += v[from + 3] * m } }
        v.fill(0f)
        for (y in 0 until gh) for (i in max(-r, -y)..min(r, gh - 1 - y)) { val m = g[i + r]; var from = (y + i) * gw * 4; var to = y * gw * 4; repeat(gw * 4) { v[to++] += o[from++] * m } }
    }

    /** El color desenfocado de un píxel, en [out]. Falso si alrededor la zona no actúa. */
    fun at(x: Int, y: Int, out: FloatArray): Boolean {
        val px = ((x + ox + 0.5f) / f - 0.5f - cx).coerceIn(0f, gw - 1f); val py = ((y + oy + 0.5f) / f - 0.5f - cy).coerceIn(0f, gh - 1f); val x0 = px.toInt(); val y0 = py.toInt(); val fx = px - x0; val fy = py - y0
        val a = (y0 * gw + x0) * 4; val b = if (x0 < gw - 1) a + 4 else a; val down = if (y0 < gh - 1) gw * 4 else 0
        val ka = (1 - fx) * (1 - fy); val kb = fx * (1 - fy); val kc = (1 - fx) * fy; val kd = fx * fy
        fun mix(c: Int) = v[a + c] * ka + v[b + c] * kb + v[a + down + c] * kc + v[b + down + c] * kd
        val k = mix(3); if (k < 1e-9f) return false
        out[0] = mix(0) / k; out[1] = mix(1) / k; out[2] = mix(2) / k; return true
    }

    /**
     * El borde de lo que encuentra el iPhone lleva color de los dos lados. Al cambiar uno de los lados, ese resto se nota como un cerco.
     * [stays] y [goes]: cómo es el color a cada lado, cerca. Se descuenta lo que pone el lado que se va, sin pasarse nunca del color del
     * que se queda: si la selección no es exacta, un píxel que ya estaba bien sigue igual.
     */
    class Edge(val stays: BlurGrid, val goes: BlurGrid) {
        private val s = FloatArray(3); private val g = FloatArray(3)
        /** Limpia el píxel que empieza en [i] de [px]; [k], cuánto se va, de 0 a 1. */
        fun clean(x: Int, y: Int, k: Float, px: FloatArray, i: Int) {
            if (k <= 0f || !stays.at(x, y, s)) return
            // Lo que se va del todo ya no se ve; con el color del que se queda, la nitidez de después no saca su contorno.
            if (k >= 1f) { px[i] = s[0]; px[i + 1] = s[1]; px[i + 2] = s[2]; return }
            if (!goes.at(x, y, g)) return
            for (n in 0..2) { val c = px[i + n]; val v = s[n] + (1 - k) * (c - (1 - k) * s[n] - k * g[n]); px[i + n] = v.coerceIn(min(c, s[n]), max(c, s[n])) }
        }
    }

    companion object {
        /** Hasta dónde se mira para limpiar un borde, como un desenfoque de esta fuerza. */
        const val EDGE = 0.2f
        /** Con el mando al máximo, en partes del lado mayor de la foto. */
        private const val MOST = 0.02f
        /** Cuadros en el lado mayor, como mucho: unos 10 MB por foto. */
        private const val SIDE = 800

        /** Cuánto se extiende, en píxeles del resultado; [long]: el lado mayor de la foto entera en esos píxeles. */
        fun sigma(blur: Float, long: Double) = (blur * MOST * long).toFloat()
        private fun cell(sigma: Float, long: Double) = max(1, max(ceil(long / SIDE - 1e-6).toInt(), (sigma / 1.5f).toInt()))
        /** Píxeles de alrededor que cambian el resultado de uno. */
        fun reach(blur: Float, long: Double): Int { if (blur <= 0f) return 0; val s = sigma(blur, long); return ceil(s * 3).toInt() + 3 * cell(s, long) }
        fun of(blur: Float, long: Double, w: Int, h: Int, ox: Int, oy: Int): BlurGrid { val s = sigma(blur, long); return BlurGrid(cell(s, long), s, w, h, ox, oy) }
    }
}
