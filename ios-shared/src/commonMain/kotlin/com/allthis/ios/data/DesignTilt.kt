package com.allthis.ios.data

import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Perspectiva de una foto puesta encima, como si fuera un cartel que se aleja por un lado. [up] y [side], en grados: por encima de cero se aleja
 * lo de arriba y lo de la derecha. [pins]: cuánto se ha llevado además cada esquina, en partes del ancho y del alto del marco: x e y de la de
 * arriba a la izquierda, la de arriba a la derecha, la de abajo a la derecha y la de abajo a la izquierda; vacío, nada. Solo cambia cómo se dibuja.
 */
@Serializable
data class ItemTilt(val up: Float = 0f, val side: Float = 0f, val pins: List<Float> = emptyList()) {
    /** Dentro de sus límites, o null si no inclina nada. */
    fun sane(): ItemTilt? {
        fun ok(v: Float, max: Float, least: Float) = if (v.isNaN() || v.isInfinite() || abs(v) < least) 0f else v.coerceIn(-max, max)
        return ItemTilt(ok(up, MAX, 0.05f), ok(side, MAX, 0.05f), (if (pins.size == 8) pins else emptyList()).map { ok(it, MOST, 0.0005f) }.takeIf { l -> l.any { it != 0f } }.orEmpty()).takeIf { it != ItemTilt() }
    }

    /** Dónde caen las cuatro esquinas de un marco de [w] × [h], desde su centro. Si las movidas a mano se cruzan (con otro marco, por ejemplo), se quedan donde aún valen. */
    internal fun corners(w: Double, h: Double): List<Double> { val base = turned(w, h); if (pins.isEmpty()) return base
        return furthest(w, h) { t -> List(8) { base[it] + t * pins[it] * if (it % 2 == 0) w else h } } ?: base }

    /** Solo los grados: se gira el marco alrededor de su centro, se mira de frente y se centra. Si crece por el lado cercano se encoge para no salirse, pero no mucho: una tira en diagonal acabaría en nada. */
    private fun turned(w: Double, h: Double): List<Double> {
        val x = w / 2; val y = h / 2; val flat = listOf(-x, -y, x, -y, x, y, -x, y); val deg = hypot(up, side).toDouble(); if (deg == 0.0) return flat
        val ex = side / deg; val ey = -up / deg; val c = cos(deg * PI / 180) - 1; val s = sin(deg * PI / 180); val far = FAR * max(w, h)
        val q = (0..3).flatMap { n -> val a = flat[n * 2] * ex + flat[n * 2 + 1] * ey; val k = 1 + s * a / far; listOf((flat[n * 2] + c * ex * a) / k, (flat[n * 2 + 1] + c * ey * a) / k) }
        val xs = q.filterIndexed { i, _ -> i % 2 == 0 }; val ys = q.filterIndexed { i, _ -> i % 2 == 1 }; val k = minOf(1.0, w / (xs.max() - xs.min()), h / (ys.max() - ys.min())).coerceAtLeast(LEAST); val mx = (xs.min() + xs.max()) / 2; val my = (ys.min() + ys.max()) / 2
        return q.mapIndexed { i, v -> (v - if (i % 2 == 0) mx else my) * k }
    }

    companion object {
        /** Grados en cada sentido. Los dos a la vez son un solo giro de 64, y aún se ve bien; más se consigue con las esquinas. */
        const val MAX = 45f
        private const val LEAST = 0.75
        /** Hasta dónde se lleva una esquina, en lados del marco. */
        const val MOST = 1f
        /** Desde dónde se mira, en lados mayores. */
        private const val FAR = 1.5

        /** Se pueden dibujar: en su orden, sin cruzarse, ni diminutas ni casi de canto. */
        internal fun sound(c: List<Double>, w: Double, h: Double): Boolean {
            val m = PhotoSheet.square(c)?.m ?: return false; val far = listOf(1.0, 1 + m[6], 1 + m[7], 1 + m[6] + m[7])
            return (0..3).all { i -> val j = (i + 1) % 4; hypot(c[j * 2] - c[i * 2], c[j * 2 + 1] - c[i * 2 + 1]) >= 0.03 * min(w, h) } && far.min() >= 0.12 * far.max()
        }
        /** Lo más lejos que se llega de [at] (0) a [at] (1) sin dejar de valer; null si ni al principio. */
        internal fun furthest(w: Double, h: Double, at: (Double) -> List<Double>): List<Double>? {
            if (sound(at(1.0), w, h)) return at(1.0); if (!sound(at(0.0), w, h)) return null
            var lo = 0.0; var hi = 1.0; repeat(20) { val t = (lo + hi) / 2; if (sound(at(t), w, h)) lo = t else hi = t }; return at(lo)
        }
    }
}

/** Dónde se ven sus esquinas, desde el centro del marco y sin su giro ni su espejo. Null si no lleva perspectiva. */
internal val DesignItem.corners: List<Double>? get() = tilt?.corners(w.toDouble(), h.toDouble())

/** Lleva un punto del marco sin inclinar a donde se ve, los dos desde el centro y sin su giro ni su espejo. */
internal val DesignItem.lens: Lens? get() = corners?.let { lens(it) }
private fun DesignItem.lens(c: List<Double>): Lens? = PhotoSheet.square(c)?.let { it * Lens(doubleArrayOf(1.0 / w, 0.0, 0.5, 0.0, 1.0 / h, 0.5, 0.0, 0.0, 1.0)) }

/** Lo que se ve de ella en los ejes de la página y desde su centro: su caja ya girada o, inclinada, la de sus esquinas. */
internal val DesignItem.sight: DesignBox get() { val c = corners ?: return halfBounds().let { (a, b) -> DesignBox(-a, -b, a, b) }; val r = rotation * PI / 180; val co = cos(r); val si = sin(r)
    val at = (0..3).map { n -> val a = if (mirror) -c[n * 2] else c[n * 2]; val b = c[n * 2 + 1]; a * co - b * si to a * si + b * co }
    return DesignBox(at.minOf { it.first }.toFloat(), at.minOf { it.second }.toFloat(), at.maxOf { it.first }.toFloat(), at.maxOf { it.second }.toFloat()) }

/** Cuánto encoge donde más y cuánto crece donde más, mirando en las esquinas: 1 y 1 si está de frente. */
internal val DesignItem.stretch: Pair<Float, Float> get() { val l = lens ?: return 1f to 1f; val g = listOf(-1, 1).flatMap { a -> listOf(-1, 1).map { b -> l.grows(a * w / 2.0, b * h / 2.0) } }; return g.minOf { it.first }.toFloat() to g.maxOf { it.second }.toFloat() }

/** Cuánto se sale del marco por las esquinas llevadas fuera. */
internal val DesignItem.bulge: Float get() { val c = corners ?: return 0f; return (0..3).maxOf { max(abs(c[it * 2]) - w / 2, abs(c[it * 2 + 1]) - h / 2) }.toFloat().coerceAtLeast(0f) }

/** Con las esquinas en [c]: si no se pueden dibujar, lo más cerca que se pueda. */
private fun DesignItem.pinned(c: List<Double>): DesignItem { val t = tilt ?: ItemTilt(); val old = corners ?: t.corners(w.toDouble(), h.toDouble()); val base = plain(t)
    val new = ItemTilt.furthest(w.toDouble(), h.toDouble()) { k -> List(8) { val side = if (it % 2 == 0) w else h; base[it] + ((old[it] + k * (c[it] - old[it]) - base[it]) / side).coerceIn(-ItemTilt.MOST.toDouble(), ItemTilt.MOST.toDouble()) * side } } ?: return this
    return copy(tilt = t.copy(pins = List(8) { ((new[it] - base[it]) / if (it % 2 == 0) w else h).toFloat() }).sane()) }

/** La esquina [n] llevada [dx], [dy] más allá, en píxeles y en los ejes de la foto. Las otras no se mueven. */
internal fun DesignItem.pulled(n: Int, dx: Float, dy: Float): DesignItem { val old = corners ?: ItemTilt().corners(w.toDouble(), h.toDouble()); return pinned(old.mapIndexed { i, v -> if (i == n * 2) v + dx else if (i == n * 2 + 1) v + dy else v }) }
/** Lo que se ha movido a mano la esquina [n], en partes del ancho y del alto. Tal como se ve: si con estos grados no cabe lo guardado, lo que cabe. */
internal fun DesignItem.pin(n: Int): Pair<Float, Float> { val t = tilt?.takeIf { it.pins.size == 8 } ?: return 0f to 0f; val base = plain(t); val c = corners!!; return ((c[n * 2] - base[n * 2]) / w).toFloat() to ((c[n * 2 + 1] - base[n * 2 + 1]) / h).toFloat() }
/** Las esquinas solo con sus grados. */
private fun DesignItem.plain(t: ItemTilt?) = (t ?: ItemTilt()).copy(pins = emptyList()).corners(w.toDouble(), h.toDouble())
/** La esquina [n] justo ahí, en partes del ancho y del alto: lo mismo que con el dedo. */
internal fun DesignItem.pinTo(n: Int, x: Float, y: Float): DesignItem { val base = plain(tilt); val old = corners ?: base; return pinned(old.mapIndexed { i, v -> if (i == n * 2) base[i] + x * w else if (i == n * 2 + 1) base[i] + y * h else v }) }

/**
 * El marco pasa de ser el de [from] a este, con el centro en ([dx], [dy]) de aquel, sin su giro ni su espejo. Devuelve también dónde queda ese centro.
 * Con la misma perspectiva, lo que se ve no se mueve. Al volver a una foto entera eso puede pedir esquinas en el infinito o demasiado lejos:
 * entonces lleva la misma inclinación que tenía y no se mueve el centro de lo que se veía.
 */
internal fun DesignItem.reframed(from: DesignItem, dx: Float, dy: Float): Triple<DesignItem, Float, Float> {
    val l = from.lens ?: return Triple(this, dx, dy); val x = w / 2.0; val y = h / 2.0; val at = listOf(-x, -y, x, -y, x, y, -x, y)
    if (l.w(dx.toDouble(), dy.toDouble()) > 0 && (0..3).all { l.w(at[it * 2] + dx, at[it * 2 + 1] + dy) > 0 }) {
        val (mx, my) = l.map(dx.toDouble(), dy.toDouble()); val c = (0..3).flatMap { n -> val (a, b) = l.map(at[n * 2] + dx, at[n * 2 + 1] + dy); listOf(a - mx, b - my) }
        val new = copy(tilt = tilt?.copy(pins = emptyList())?.sane()).pinned(c); val got = new.corners ?: at
        if (c.indices.all { abs(got[it] - c[it]) <= 0.005 * max(w, h) }) return Triple(new, mx.toFloat(), my.toFloat())
    }
    val m = lens ?: return Triple(this, dx, dy); if (m.w(-dx.toDouble(), -dy.toDouble()) <= 0) return Triple(this, dx, dy)
    val (ox, oy) = l.map(0.0, 0.0); val (px, py) = m.map(-dx.toDouble(), -dy.toDouble()); return Triple(this, (ox - px).toFloat(), (oy - py).toFloat())
}
