package com.allthis.ios.data

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

// Máscaras con forma: de un vídeo de encima se ve solo lo que queda dentro de una forma, o solo lo de fuera. Una cuenta para todo: la pantalla, la vista previa y el archivo.

@Serializable
enum class MaskShape(val label: String) { CIRCLE("Círculo"), BOX("Rectángulo"), BAND("Franja"), HALF("Mitad"), HEART("Corazón"), STAR("Estrella");
    /** Tiene un tamaño; la mitad no acaba nunca. */ val sized: Boolean get() = this != HALF
    /** Tiene un ancho propio. */ val wide: Boolean get() = sized && this != BAND
}

/**
 * [x], [y]: dónde está su centro, en partes de la imagen del vídeo de encima, tal como se ve (ya girada a cuartos y en espejo). [size]: su alto, en partes del lado corto de la
 * imagen. [wide]: cuántas veces más ancha que alta. [angle]: en grados, a la derecha. [soft]: cómo de suave es el borde. [out]: se ve lo de fuera.
 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class VideoMask(val shape: MaskShape, val x: Float = 0.5f, val y: Float = 0.5f, val size: Float = SIZE, val wide: Float = 1f, val angle: Float = 0f, @EncodeDefault(EncodeDefault.Mode.NEVER) val soft: Float = 0f, @EncodeDefault(EncodeDefault.Mode.NEVER) val out: Boolean = false) {
    fun clamped() = copy(x = x.ok(0f, 1f, 0.5f), y = y.ok(0f, 1f, 0.5f), size = size.ok(SMALL, BIG, SIZE), wide = wide.ok(1 / STRETCH, STRETCH, 1f), angle = if (angle.isNaN() || angle.isInfinite()) 0f else if (angle == 180f) angle else (angle + 180f).mod(360f) - 180f, soft = soft.ok(0f, 1f, 0f))
    private fun Float.ok(a: Float, b: Float, d: Float) = if (isNaN()) d else coerceIn(a, b)
    /** Arrastrada [dx] y [dy] partes de la imagen, ampliada [zoom] y girada [turn] grados. */
    fun moved(dx: Float, dy: Float, zoom: Float, turn: Float) = copy(x = x + dx, y = y + dy, size = size * zoom, angle = angle + turn).clamped()
    /** Con la imagen vista en un espejo, o girada un cuarto a la derecha: sigue en lo mismo que tapaba. */
    fun mirrored() = copy(x = 1 - x, angle = -angle).clamped()
    fun quarter() = copy(x = 1 - y, y = x, angle = angle + 90f).clamped()
    /** Como recién puesta, con la misma forma. */
    fun fresh() = VideoMask(shape)

    companion object { const val SIZE = 0.8f; const val SMALL = 0.05f; const val BIG = 3f; const val STRETCH = 4f
        /** Lo que ocupa el borde más suave, en partes del lado corto. */ const val FEATHER = 0.6f }
}

/** Cuánto tapa cada punto, de 0 a 255, por filas y desde arriba. */
class MaskSheet(val w: Int, val h: Int, val alpha: ByteArray)

/** Lo que hace falta saber para pintarla: sin la medida exacta, que al ampliar el vídeo cambia y la hoja no. Las partes, en milésimas del lado corto; [ratio], en 1/1024: un 9:16 no se queda entre dos. */
data class MaskKey(val mask: VideoMask, val ratio: Int, val border: Int, val corner: Int) { val map: MaskMap by lazy { MaskMap(mask, ratio / 1024f, border / 1000f, corner / 1000f) }
    companion object { fun of(mask: VideoMask, w: Float, h: Float, border: Float = 0f, corner: Float = 0f): MaskKey { val s = max(1f, min(w, h)); fun k(v: Float): Int { return (v / s * 1000).roundToInt() }; return MaskKey(mask, max(1, (w / max(1f, h) * 1024).roundToInt()), k(border), k(corner)) } } }

/** Las cuentas de [mask] en una imagen [ratio] veces más ancha que alta, con un marco de [border] que sigue la forma y las esquinas de la imagen redondeadas [corner]. Todo, en partes de su lado corto. */
class MaskMap(mask: VideoMask, ratio: Float, private val border: Float = 0f, private val corner: Float = 0f) {
    private val m = mask.clamped(); private val w = max(1f, ratio); private val h = max(1f, 1 / ratio)
    private val c = cos(m.angle * PI / 180).toFloat(); private val s = sin(m.angle * PI / 180).toFloat()
    private val hw = m.size * m.wide / 2; private val hh = m.size / 2; private val soft = m.soft * VideoMask.FEATHER
    /** Los vértices de las que no tienen una fórmula. */
    private val points: FloatArray? = when (m.shape) { MaskShape.HEART -> HEART; MaskShape.STAR -> STAR; else -> null }?.let { l -> FloatArray(l.size) { l[it] * if (it % 2 == 0) hw else hh } }

    /** Lo lejos que está un punto de la imagen del borde de la forma; más de 0, del lado que se ve. */
    fun far(u: Float, v: Float): Float { val x0 = (u - m.x) * w; val y0 = (v - m.y) * h; val x = x0 * c + y0 * s; val y = y0 * c - x0 * s
        val d = when (m.shape) {
            MaskShape.CIRCLE -> if (hw == hh) hh - len(x, y) else oval(abs(x), abs(y), hw, hh)
            MaskShape.BOX -> box(x, y, hw, hh, 0f); MaskShape.BAND -> hh - abs(y); MaskShape.HALF -> -y
            else -> around(points!!, x, y) }
        return if (m.out) -d else d }
    /** Cuánto se ve: de la imagen y su marco o, con [inner], solo de la imagen. [px]: lo que mide un punto de donde se va a ver, que es lo que ocupa un borde duro. */
    fun at(u: Float, v: Float, px: Float, inner: Boolean = false) = through(far(u, v), px, inner) * edge(u, v, px, inner)
    private fun through(d: Float, px: Float, inner: Boolean): Float { val p = ((d - if (inner) border else 0f) / max(soft, px) + 0.5f).coerceIn(0f, 1f); return if (soft > px) p * p * (3 - 2 * p) else p }
    /** El canto de la imagen, que siempre es duro. */
    private fun edge(u: Float, v: Float, px: Float, inner: Boolean) = ((box((u - 0.5f) * w, (v - 0.5f) * h, w / 2, h / 2, corner) - if (inner) border else 0f) / px + 0.5f).coerceIn(0f, 1f)

    /** Cuánto se ve del marco: lo que hay entre la forma entera y la de dentro. Con un borde suave, las dos se desvanecen y entre ellas queda poco. */
    fun rim(u: Float, v: Float, px: Float) = at(u, v, px) - at(u, v, px, true)

    /** La hoja entera de la imagen o, con [rim], la de su marco, para estirarla hasta la imagen. Con un borde suave basta con una pequeña. */
    fun sheet(rim: Boolean = false, most: Int = SIDE): MaskSheet {
        val long = max(w, h); val need = if (soft == 0f || border > 0 || corner > 0) most else (STEPS / soft * long).roundToInt().coerceIn(min(LEAST, most), most)
        val sw = max(1, (need * w / long).roundToInt()); val sh = max(1, (need * h / long).roundToInt()); val px = long / need; val out = ByteArray(sw * sh); val reach = px * TILE * 0.75f + border + max(soft, px)
        for (ty in 0 until sh step TILE) for (tx in 0 until sw step TILE) { val x1 = min(sw, tx + TILE); val y1 = min(sh, ty + TILE)
            // Medir la distancia cuesta: lejos del borde, un cuadro entero está dentro o fuera.
            val mid = far((tx + TILE / 2f) / sw, (ty + TILE / 2f) / sh); val flat = if (abs(mid) <= reach) -1f else if (mid > 0) 1f else 0f; if (flat == 0f) continue
            for (y in ty until y1) for (x in tx until x1) { val u = (x + 0.5f) / sw; val v = (y + 0.5f) / sh; val d = if (flat < 0) far(u, v) else 0f
                fun part(inner: Boolean) = (if (flat < 0) through(d, px, inner) else flat) * edge(u, v, px, inner)
                out[y * sw + x] = ((if (rim) part(false) - part(true) else part(true)) * 255 + 0.5f).toInt().toByte() } }
        return MaskSheet(sw, sh, out) }

    companion object {
        /** El lado mayor de una hoja. En 4K, su borde duro ocupa unos tres puntos. */
        const val SIDE = 1536
        /** Lo que basta para verla en [long] puntos: una mucho mayor tarda más y, al reducirla, pierde el borde. */
        fun side(long: Float): Int = if (long <= SIDE / 4) SIDE / 4 else if (long <= SIDE / 2) SIDE / 2 else SIDE
        private const val LEAST = 256; private const val TILE = 16
        /** Los puntos de una hoja que ocupa un borde suave. */ private const val STEPS = 32f
        /** Como hypot, sin su cuidado con los números enormes, que aquí no hay: se llama millones de veces. */
        private fun len(a: Float, b: Float) = sqrt(a * a + b * b)
        /** Dentro de un rectángulo de [a] × [b] de medio lado, con las esquinas redondeadas [r]. */
        private fun box(x: Float, y: Float, a: Float, b: Float, r: Float): Float { val p = abs(x) - a + r; val q = abs(y) - b + r; return r - min(max(p, q), 0f) - len(max(p, 0f), max(q, 0f)) }
        /** Hasta un óvalo de [a] × [b] de medio lado, desde un punto de su cuarto de abajo a la derecha: se busca el más cercano de la curva, que se acerca por el centro de su curvatura. */
        private fun oval(x: Float, y: Float, a: Float, b: Float): Float { var tx = 0.70710677f; var ty = tx
            repeat(5) { val ex = (a * a - b * b) * tx * tx * tx / a; val ey = (b * b - a * a) * ty * ty * ty / b; val r = len(a * tx - ex, b * ty - ey); val q = max(1e-9f, len(x - ex, y - ey))
                tx = (((x - ex) * r / q + ex) / a).coerceIn(0f, 1f); ty = (((y - ey) * r / q + ey) / b).coerceIn(0f, 1f); val n = max(1e-9f, len(tx, ty)); tx /= n; ty /= n }
            val d = len(x - a * tx, y - b * ty); return if (len(x / a, y / b) < 1) d else -d }
        /** Hasta el lado más cercano de un polígono; más de 0, dentro. */
        private fun around(l: FloatArray, x: Float, y: Float): Float { var best = Float.MAX_VALUE; var inside = false; var ax = l[l.size - 2]; var ay = l[l.size - 1]
            for (i in l.indices step 2) { val bx = l[i]; val by = l[i + 1]; val ex = bx - ax; val ey = by - ay; val k = (((x - ax) * ex + (y - ay) * ey) / max(1e-12f, ex * ex + ey * ey)).coerceIn(0f, 1f); val dx = x - ax - ex * k; val dy = y - ay - ey * k
                best = min(best, dx * dx + dy * dy); if ((ay > y) != (by > y) && x < ex * (y - ay) / ey + ax) inside = !inside; ax = bx; ay = by }
            return if (inside) sqrt(best) else -sqrt(best) }
        /** De [n] puntos seguidos, a lo que ocupa justo de -1 a 1 por los dos lados. */
        private fun fit(n: Int, at: (Int) -> Pair<Double, Double>): FloatArray { val l = List(n, at); val x0 = l.minOf { it.first }; val x1 = l.maxOf { it.first }; val y0 = l.minOf { it.second }; val y1 = l.maxOf { it.second }
            return FloatArray(n * 2) { val (x, y) = l[it / 2]; (if (it % 2 == 0) (x - x0) / (x1 - x0) * 2 - 1 else (y - y0) / (y1 - y0) * 2 - 1).toFloat() } }
        private val HEART = fit(48) { val t = 2 * PI * it / 48; val k = sin(t); 16 * k * k * k to -(13 * cos(t) - 5 * cos(2 * t) - 2 * cos(3 * t) - cos(4 * t)) }
        private val STAR = fit(10) { val t = PI * it / 5; val r = if (it % 2 == 0) 1.0 else 0.45; r * sin(t) to -r * cos(t) }
    }
}
