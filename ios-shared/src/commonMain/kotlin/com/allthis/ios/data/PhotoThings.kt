package com.allthis.ios.data

import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// Editor de fotos, bloque 2h: elegir un objeto tocándolo. El iPhone separa lo que destaca; aquí se sabe cuál se toca, por dónde va su
// borde y cómo juntar varios en una sola selección.

/** Lo encontrado en la foto entera, cada cosa por separado. [note]: lo que hay que decir aunque haya salido bien. */
class PhotoThings(val areas: List<ZoneArea>, val note: String? = null) {
    companion object {
        /** Cada uno es otra máscara de toda la foto. */
        const val LIMIT = 12
        const val NOTHING = "No se ha encontrado nada que destaque del fondo."
        const val MORE = "Hay más: se muestran los $LIMIT más grandes."
        const val PART = "Alguno no se ha podido separar."

        /** Los más grandes, si no caben todos, en su orden. [sizes]: cuánto ocupa cada uno. */
        fun biggest(sizes: List<Int>): List<Int> = sizes.indices.sortedByDescending { sizes[it] }.take(LIMIT).sorted()

        /** Varios en una sola selección. Donde se tocan, los bordes suaves se suman: no queda una raya entre los dos. */
        fun join(l: List<ZoneArea>): ZoneArea? {
            val ok = l.filter { it.w in 1..ZoneArea.SIDE && it.h in 1..ZoneArea.SIDE }; if (ok.size < 2) return ok.firstOrNull()?.takeIf { it.sampler() != null }
            val big = ok.maxBy { it.w.toLong() * it.h }; val w = big.w; val h = big.h; val sum = FloatArray(w * h)
            for (a in ok) { val at = a.sampler() ?: continue; for (y in 0 until h) for (x in 0 until w) sum[y * w + x] += at((x + 0.5) / w, (y + 0.5) / h) }
            return ZoneArea.of(w, h) { x, y -> sum[y * w + x] }
        }
    }
}

/**
 * Lo encontrado tal como se ve ahora, con el recorte, los giros y la perspectiva: una rejilla sobre lo que se ve dice de quién es cada
 * cuadro. Lo que se toca, el contorno y el número salen de la misma rejilla. Los sitios, en partes de lo que se ve.
 */
class ThingsView private constructor(private val w: Int, private val h: Int, private val owner: ByteArray, val seen: List<Seen>) {
    /** [index]: cuál es en [PhotoThings.areas]. [x], [y]: un punto bien dentro. [lines]: contornos cerrados, x e y seguidas. */
    class Seen(val index: Int, val x: Float, val y: Float, val lines: List<FloatArray>) {
        /** Dónde está, con palabras. */
        val place: String get() {
            val a = if (x < 1 / 3f) "a la izquierda" else if (x > 2 / 3f) "a la derecha" else ""; val b = if (y < 1 / 3f) "arriba" else if (y > 2 / 3f) "abajo" else ""
            return listOf(b, a).filter { it.isNotEmpty() }.joinToString(" ").ifEmpty { "en el centro" }
        }
    }

    /** Cuál se toca, como en [Seen.index]. Si justo ahí no hay nada, el más cercano a menos de [rx] del ancho y [ry] del alto. */
    fun at(x: Float, y: Float, rx: Float = 0f, ry: Float = 0f): Int? {
        if (x !in 0f..1f || y !in 0f..1f) return null
        val cx = min((x * w).toInt(), w - 1); val cy = min((y * h).toInt(), h - 1); (owner[cy * w + cx] - 1).let { if (it >= 0) return it }
        val nx = (rx * w).roundToInt(); val ny = (ry * h).roundToInt(); var best = 1f; var who: Int? = null
        for (j in max(0, cy - ny)..min(h - 1, cy + ny)) for (i in max(0, cx - nx)..min(w - 1, cx + nx)) {
            val o = owner[j * w + i].toInt(); if (o == 0) continue
            val d = hypot((i - cx) / max(1, nx).toFloat(), (j - cy) / max(1, ny).toFloat()); if (d < best) { best = d; who = o - 1 }
        }
        return who
    }

    companion object {
        /** Cuadros en el lado mayor. */
        private const val SIDE = 240
        /** Con menos cuadros a la vista no se podría ni ver ni tocar. */
        private const val LEAST = 4

        fun of(t: PhotoThings, view: ZoneView): ThingsView {
            val r = view.ratio; val w = (if (r >= 1) SIDE else (SIDE * r).roundToInt()).coerceAtLeast(1); val h = (if (r >= 1) (SIDE / r).roundToInt() else SIDE).coerceAtLeast(1)
            val u = FloatArray(w * h); val v = FloatArray(w * h); val best = FloatArray(w * h); val owner = ByteArray(w * h)
            for (y in 0 until h) for (x in 0 until w) view.toPhoto((x + 0.5f) / w, (y + 0.5f) / h).let { (a, b) -> u[y * w + x] = a; v[y * w + x] = b }
            t.areas.take(PhotoThings.LIMIT).forEachIndexed { k, area ->
                val at = area.sampler() ?: return@forEachIndexed
                for (i in owner.indices) { val s = at(u[i].toDouble(), v[i].toDouble()); if (s >= 0.5f && s > best[i]) { best[i] = s; owner[i] = (k + 1).toByte() } }
            }
            val count = IntArray(PhotoThings.LIMIT + 1); owner.forEach { count[it.toInt()]++ }
            for (i in owner.indices) if (count[owner[i].toInt()] < LEAST) owner[i] = 0
            val deep = depth(w, h, owner)
            val seen = (1..PhotoThings.LIMIT).filter { count[it] >= LEAST }.map { k ->
                // Lo más dentro que se pueda; a igualdad, lo más centrado.
                val own = owner.indices.filter { owner[it].toInt() == k }; val top = own.maxOf { deep[it] }; val mx = own.sumOf { it % w } / own.size.toDouble(); val my = own.sumOf { it / w } / own.size.toDouble()
                val c = own.filter { deep[it] == top }.minBy { hypot(it % w - mx, it / w - my) }
                Seen(k - 1, (c % w + 0.5f) / w, (c / w + 0.5f) / h, outline(w, h) { x, y -> x in 0 until w && y in 0 until h && owner[y * w + x].toInt() == k })
            }
            // De izquierda a derecha: el número se encuentra sin buscarlo.
            return ThingsView(w, h, owner, seen.sortedWith(compareBy({ it.x }, { it.y })))
        }

        /** A cuántos cuadros está el borde de lo suyo más cercano. Fuera de lo que se ve también es borde. */
        private fun depth(w: Int, h: Int, o: ByteArray): IntArray {
            val d = IntArray(w * h)
            fun near(i: Int, x: Int, y: Int) = if (x !in 0 until w || y !in 0 until h || o[y * w + x] != o[i]) 0 else d[y * w + x]
            for (y in 0 until h) for (x in 0 until w) { val i = y * w + x; d[i] = min(near(i, x - 1, y), near(i, x, y - 1)) + 1 }
            for (y in h - 1 downTo 0) for (x in w - 1 downTo 0) { val i = y * w + x; d[i] = min(d[i], min(near(i, x + 1, y), near(i, x, y + 1)) + 1) }
            return d
        }

        /** Los contornos de los cuadros que son [mine], uno por trozo y por agujero. Pasan por la mitad de cada lado: así no hacen escalera. */
        internal fun outline(w: Int, h: Int, mine: (Int, Int) -> Boolean): List<FloatArray> {
            val row = w + 1; val next = HashMap<Int, MutableList<Int>>(); fun side(x0: Int, y0: Int, x1: Int, y1: Int) { next.getOrPut(y0 * row + x0) { ArrayList(1) } += y1 * row + x1 }
            for (y in 0 until h) for (x in 0 until w) if (mine(x, y)) {
                if (!mine(x, y - 1)) side(x, y, x + 1, y); if (!mine(x + 1, y)) side(x + 1, y, x + 1, y + 1); if (!mine(x, y + 1)) side(x + 1, y + 1, x, y + 1); if (!mine(x - 1, y)) side(x, y + 1, x, y)
            }
            val out = ArrayList<FloatArray>()
            // Cada contorno pasa por varias esquinas: si dos se cruzan en una, el otro empieza en las suyas.
            for (start in next.keys.toList()) if (next.getValue(start).isNotEmpty()) {
                val l = ArrayList<Float>(); var at = start
                do { val to = next.getValue(at).removeAt(next.getValue(at).lastIndex); l += (at % row + to % row) / 2f / w; l += (at / row + to / row) / 2f / h; at = to } while (at != start)
                out += l.toFloatArray()
            }
            return out
        }
    }
}
