package com.allthis.ios.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlin.concurrent.Volatile
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Un dibujo hecho a mano. [lines]: cada trazo, con las órdenes de [ArtPath], en cuartos de píxel del diseño y dentro de una caja de [w] × [h];
 * [width], el grosor en la misma medida. Al cambiar de tamaño el objeto, todo se estira con él.
 */
@Serializable
data class DesignTrace(val lines: List<String>, val width: Int, val w: Int, val h: Int) {
    private val outlines by lazy { lines.map(ArtPath::outlines) }
    /** Lo que la pantalla prepara para pintarlo, que se guarda aquí para no repetirlo en cada fotograma. */
    @Transient internal val drawn = Drawn()
    internal class Drawn { @Volatile var value: Any? = null }

    /** ¿Pasa algún trazo a menos de [slop] de ese punto, contado desde la esquina de la caja? */
    fun near(x: Float, y: Float, slop: Float): Boolean = sound && outlines.any { l -> l.any { p -> if (p.size == 1) hypot(p[0].first - x, p[0].second - y) <= width / 2f + slop else p.zipWithNext().any { (a, b) -> far(x, y, a, b) <= width / 2f + slop } } }
    private fun far(x: Float, y: Float, a: Pair<Float, Float>, b: Pair<Float, Float>): Float {
        val dx = b.first - a.first; val dy = b.second - a.second; val l = dx * dx + dy * dy
        val t = if (l == 0f) 0f else (((x - a.first) * dx + (y - a.second) * dy) / l).coerceIn(0f, 1f)
        return hypot(a.first + t * dx - x, a.second + t * dy - y)
    }
    val weight: Int get() = lines.sumOf { it.length }
    /** Cuánto se sale de su caja, por ser más grueso que al dibujarlo o porque la curva pasa por fuera de sus puntos. */
    val spill: Float by lazy { if (!sound) 0f else { val r = width / 2f; var out = 0f; for (l in outlines) for (p in l) for ((x, y) in p) out = maxOf(out, maxOf(r - x, x + r - w), maxOf(r - y, y + r - h)); out } }
    /** Se puede dibujar: medidas posibles y trazos que se entienden. Uno estropeado se guarda como está, sin dibujarlo. */
    val sound: Boolean by lazy { w in 1..LARGEST && h in 1..LARGEST && width in 1..LARGEST && lines.isNotEmpty() && lines.size <= MOST && lines.all(::clear) }

    companion object {
        /** Cuántas partes tiene un píxel. */
        const val UNIT = 4
        const val LARGEST = 200_000
        /** Trazos en un mismo objeto. */
        const val MOST = 300
        /** Letras que ocupan todos juntos: cada paso del historial los lleva enteros. */
        const val HEAVY = 60_000

        /** Los trazos [strokes], cada uno con sus puntos en píxeles del diseño, como un objeto en su sitio. Null si no hay ninguno. */
        fun item(strokes: List<List<Pair<Float, Float>>>, width: Float, color: Long, opacity: Float): DesignItem? {
            val all = strokes.map(::thin).filter { it.isNotEmpty() }; if (all.isEmpty()) return null
            // La caja se mide con la curva ya hecha, que puede pasar por fuera de sus puntos.
            val line = all.flatMap { s -> ArtPath.outlines(path(s)).flatten() }; val pad = width / 2 + 2; val l = line.minOf { it.first } / UNIT - pad; val t = line.minOf { it.second } / UNIT - pad
            val w = maxOf(Designs.MIN_ITEM, line.maxOf { it.first } / UNIT + pad - l); val h = maxOf(Designs.MIN_ITEM, line.maxOf { it.second } / UNIT + pad - t)
            return DesignItem(0, DesignKind.SHAPE, l + w / 2, t + h / 2, w, h, color = color, opacity = opacity, trace = DesignTrace(all.map { s -> path(s.map { (x, y) -> x - l to y - t }) }, unit(width), unit(w), unit(h)))
        }
        /** Un trazo bien escrito: empieza en un sitio, luego rectas y curvas, y cada orden con todos sus números. Lo que venga de un archivo estropeado no pasa. */
        private fun clear(d: String): Boolean {
            var at = 0; var first = true
            while (at < d.length) {
                val n = when (d[at++]) { 'm' -> if (first) 2 else return false; 'l' -> 2; 'c' -> 6; else -> return false }; if (first && n != 2 || first && d[0] != 'm') return false; first = false
                for (k in 0 until n) { if (at < d.length && d[at] == ' ') at++; if (at < d.length && d[at] == '-') at++; val from = at; while (at < d.length && d[at] in '0'..'9') at++; if (at - from !in 1..6) return false }
            }
            return !first
        }

        private fun unit(v: Float) = (v * UNIT).roundToInt().coerceAtLeast(1)

        /** Los puntos que hacen falta para que se vea igual (Douglas-Peucker, a menos de un píxel). */
        internal fun thin(s: List<Pair<Float, Float>>, most: Float = 0.6f): List<Pair<Float, Float>> {
            val p = s.filterIndexed { n, v -> n == 0 || v != s[n - 1] }; if (p.size < 3) return p
            val keep = BooleanArray(p.size); keep[0] = true; keep[p.lastIndex] = true; val todo = mutableListOf(0 to p.lastIndex)
            while (todo.isNotEmpty()) { val (a, b) = todo.removeAt(todo.lastIndex); if (b - a < 2) continue
                val (ax, ay) = p[a]; val dx = p[b].first - ax; val dy = p[b].second - ay; val long = sqrt(dx * dx + dy * dy); var far = 0f; var at = -1
                for (n in a + 1 until b) { val d = if (long < 0.01f) hypot(p[n].first - ax, p[n].second - ay) else abs((p[n].first - ax) * dy - (p[n].second - ay) * dx) / long; if (d > far) { far = d; at = n } }
                if (far > most) { keep[at] = true; todo += a to at; todo += at to b } }
            return p.filterIndexed { n, _ -> keep[n] }
        }

        /** Una curva que pasa por todos los puntos; donde el dedo dobla de golpe, deja la esquina. */
        private fun path(p: List<Pair<Float, Float>>): String = buildString {
            var x = 0; var y = 0
            fun put(v: Pair<Float, Float>): String { val a = (v.first * UNIT).roundToInt() - x; val b = (v.second * UNIT).roundToInt() - y; return "$a${if (b < 0) "" else " "}$b" }
            fun go(v: Pair<Float, Float>) { x = (v.first * UNIT).roundToInt(); y = (v.second * UNIT).roundToInt() }
            append('m').append(put(p[0])); go(p[0]); if (p.size == 1) { append("l0 0"); return@buildString }
            fun way(a: Int, b: Int): Pair<Float, Float> { val dx = p[b].first - p[a].first; val dy = p[b].second - p[a].second; val l = maxOf(0.001f, hypot(dx, dy)); return dx / l to dy / l }
            /** Hacia dónde va la curva en el punto [n]; null en los extremos y en una esquina. */
            fun turn(n: Int): Pair<Float, Float>? { if (n == 0 || n == p.lastIndex) return null; val a = way(n - 1, n); val b = way(n, n + 1); if (a.first * b.first + a.second * b.second < 0.7f) return null
                val sx = a.first + b.first; val sy = a.second + b.second; val l = hypot(sx, sy); return sx / l to sy / l }
            for (n in 0 until p.lastIndex) { val a = p[n]; val b = p[n + 1]; val third = hypot(b.first - a.first, b.second - a.second) / 3; val own = way(n, n + 1); val u = turn(n) ?: own; val v = turn(n + 1) ?: own
                if (u == own && v == own) append('l').append(put(b)) else {
                    append('c').append(put(a.first + u.first * third to a.second + u.second * third)); for (q in listOf(b.first - v.first * third to b.second - v.second * third, b)) put(q).let { append(if (it.startsWith("-")) "" else " ").append(it) } }
                go(b) }
        }
    }
}

/** Con qué se dibuja a mano. */
enum class PenKind(val label: String, val opacity: Float) { PEN("Rotulador", 1f), MARKER("Subrayador", 0.45f) }
/** [part]: el grosor, en partes del lado corto. */
data class Pen(val kind: PenKind = PenKind.PEN, val color: Long = 0xFF1A1A1A, val part: Float = 0.012f) {
    fun width(p: DesignPage) = minOf(p.width, p.height) * part
    companion object { const val THIN = 0.002f; const val THICK = 0.12f }
}

/**
 * Los trazos que se llevan hechos con el mismo lápiz: son un solo objeto y un solo paso del historial, aunque se guarde al levantar el dedo. [from], el
 * historial de antes de empezar; [made], el que lo lleva; [gone], los trazos deshechos, que se pueden rehacer. Si entretanto ha cambiado otra cosa, se empieza otro.
 */
class Sketch<H : Any>(val from: H, val page: Int, val pen: Pen, val strokes: List<List<Pair<Float, Float>>>, val made: H, val gone: List<List<Pair<Float, Float>>> = emptyList()) {
    /** Sigue siendo lo último que se ha hecho en esta página. */
    fun goes(now: H, page: Int) = now === made && page == this.page

    companion object {
        /** [s] con un trazo más, o uno nuevo. [put]: el historial con el objeto puesto; null si no cabe. */
        fun <H : Any> add(s: Sketch<H>?, now: H, page: Int, pen: Pen, width: Float, stroke: List<Pair<Float, Float>>, put: (H, DesignItem) -> H?): Sketch<H>? {
            val on = s?.takeIf { it.goes(now, page) && it.pen == pen }; val l = on?.strokes.orEmpty() + listOf(stroke); val i = DesignTrace.item(l, width, pen.color, pen.kind.opacity) ?: return s
            if (on != null && i.trace!!.let { it.lines.size > DesignTrace.MOST || it.weight > DesignTrace.HEAVY }) return add(null, now, page, pen, width, stroke, put)
            val from = on?.from ?: now; return put(from, i)?.let { Sketch(from, page, pen, l, it) }
        }
        /** Sin el último trazo, que se puede devolver con [more]. */
        fun <H : Any> less(s: Sketch<H>, width: Float, put: (H, DesignItem) -> H?): Sketch<H> = with(s, s.strokes.dropLast(1), s.gone + s.strokes.takeLast(1), width, put)
        /** Con el último trazo deshecho otra vez en su sitio. */
        fun <H : Any> more(s: Sketch<H>, width: Float, put: (H, DesignItem) -> H?): Sketch<H> = with(s, s.strokes + s.gone.takeLast(1), s.gone.dropLast(1), width, put)
        private fun <H : Any> with(s: Sketch<H>, l: List<List<Pair<Float, Float>>>, gone: List<List<Pair<Float, Float>>>, width: Float, put: (H, DesignItem) -> H?): Sketch<H> {
            val i = DesignTrace.item(l, width, s.pen.color, s.pen.kind.opacity); return Sketch(s.from, s.page, s.pen, l, if (i == null) s.from else put(s.from, i) ?: return s, gone)
        }
    }
}
