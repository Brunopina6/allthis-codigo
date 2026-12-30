package com.allthis.ios.data

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// Bloque 4i: quitar un color (croma). De un vídeo de encima deja de verse lo que tenga ese color, y se ve lo de debajo.

/**
 * El color que se quita de un vídeo de encima. [color]: el de la pantalla (ARGB), como se ve al tocarlo. [reach]: cuánto puede separarse otro color y quitarse también.
 * [soft]: cómo de suave es el borde. [spill]: cuánto se limpia el reflejo de ese color en lo que queda.
 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class VideoHole(val color: Long, @EncodeDefault(EncodeDefault.Mode.NEVER) val reach: Float = REACH, @EncodeDefault(EncodeDefault.Mode.NEVER) val soft: Float = SOFT, @EncodeDefault(EncodeDefault.Mode.NEVER) val spill: Float = SPILL) {
    fun clamped() = VideoHole(0xFF000000 or (color and 0xFFFFFF), ok(reach, MOST, REACH), ok(soft, 1f, SOFT), ok(spill, 1f, SPILL))
    private fun ok(v: Float, most: Float, or: Float) = if (v.isNaN()) or else v.coerceIn(0f, most)

    /** El mismo ajuste con otro color. Lo que no se haya movido sigue como conviene al nuevo. */
    fun with(c: Long) = copy(color = c, reach = if (reach == start(color).reach) start(c).reach else reach)

    companion object {
        const val REACH = 0.45f; const val SOFT = 0.3f; const val SPILL = 0.7f
        /** Con un color vivo, lo blanco, lo gris y lo negro se quedan enteros también aquí. */ const val MOST = 0.9f
        /** Para empezar con una pared clara o gris: con más, se iría la piel, que tiene casi su misma luz. */ const val PALE = 0.15f
        /** Un blanco, un gris, un negro o un crema: su tono no basta para distinguirlo. */ internal const val DULL = 0.1f
        /** Los de las telas que se venden para esto. */
        const val GREEN = 0xFF00B140; const val BLUE = 0xFF0047BB

        /** Recién elegido. */
        fun start(c: Long) = VideoHole(c, if (HoleMap(VideoHole(c)).plain) PALE else REACH)

        /** Los colores que más ocupan los bordes de una imagen de [w] × [h], arriba y a los lados: abajo suele estar la persona. Primero, el que más parece un fondo para quitar. */
        fun found(px: IntArray, w: Int, h: Int): List<Long> { val side = max(1, w / 12); val top = max(1, h / 12); val sums = HashMap<Int, LongArray>(); var all = 0
            for (y in 0 until max(1, h * 3 / 4)) for (x in 0 until w) { if (y >= top && x >= side && x < w - side) continue
                val c = px[y * w + x]; val r = (c shr 16) and 255; val g = (c shr 8) and 255; val b = c and 255; all++
                val s = sums.getOrPut((r shr 5 shl 6) or (g shr 5 shl 3) or (b shr 5)) { LongArray(4) }; s[0]++; s[1] += r.toLong(); s[2] += g.toLong(); s[3] += b.toLong() }
            class Spot(var n: Long, var r: Double, var g: Double, var b: Double) { val vivid get() = (maxOf(r, g, b) - minOf(r, g, b)) / 255 }
            // Un fondo con sombras cae en varias casillas: las de colores parecidos se juntan.
            val l = mutableListOf<Spot>()
            for (s in sums.values.sortedByDescending { it[0] }) { val r = s[1] / s[0].toDouble(); val g = s[2] / s[0].toDouble(); val b = s[3] / s[0].toDouble(); val near = l.firstOrNull { abs(it.r - r) + abs(it.g - g) + abs(it.b - b) < 96 }
                if (near == null) l += Spot(s[0], r, g, b) else { val n = near.n + s[0]; near.r = (near.r * near.n + r * s[0]) / n; near.g = (near.g * near.n + g * s[0]) / n; near.b = (near.b * near.n + b * s[0]) / n; near.n = n } }
            return l.filter { it.n * 20 >= all }.sortedByDescending { it.n * (0.25 + it.vivid) }.take(4).map { 0xFF000000 or (it.r.roundToInt() * 65536L) or (it.g.roundToInt() * 256L) or it.b.roundToInt().toLong() } }
        /** Se puede quitar sin preguntar: es de un color vivo, no un gris ni un tono de piel. */
        fun sure(c: Long): Boolean { val r = ((c shr 16) and 255).toInt(); val g = ((c shr 8) and 255).toInt(); val b = (c and 255).toInt(); return max(g, b) - r > 40 && maxOf(r, g, b) - minOf(r, g, b) > 60 }
    }
}

/** Con qué colores se ve un vídeo: sus ajustes y lo que se le quita. */
data class VideoDye(val color: PhotoEdit?, val hole: VideoHole? = null)

/** Las cuentas de [hole], y después el color de [color], en una sola tabla: quitarlo no cuesta más memoria que un filtro. Los valores son los de un vídeo ([VideoTone]). */
class HoleMap(hole: VideoHole, color: PhotoEdit? = null) {
    private val h = hole.clamped(); private val m = color?.let(PhotoColor::first); private val tone = color?.let(ToneMap::of)
    private fun part(shift: Int) = VideoTone.table[((h.color shr shift) and 255).toInt()] / 255f
    private val kr = part(16); private val kg = part(8); private val kb = part(0); private val ky = luma(kr, kg, kb)
    private val cb = (kb - ky) / 1.8556f; private val cr = (kr - ky) / 1.5748f; private val vivid = hypot(cb, cr)
    /** De un color apagado se mira también la luz. */
    internal val plain = vivid < VideoHole.DULL
    /** Con un color vivo acaba antes de llegar a lo que no tiene tono, que está a 1: la ropa blanca o negra no se vuelve transparente. */
    private val ramp = (0.06f + h.soft * 0.6f).let { if (plain) it else min(it, 1f - h.reach) }

    /** Lo que queda de un color en [out]: rojo, verde y azul, sin multiplicar, y cuánto se ve. */
    fun at(r0: Float, g0: Float, b0: Float, out: FloatArray) {
        val y = luma(r0, g0, b0); var u = (b0 - y) / 1.8556f; var v = (r0 - y) / 1.5748f; val far: Float
        if (plain) far = hypot(y - ky, 1.5f * hypot(u - cb, v - cr)) * 2.5f
        else { val along = (u * cb + v * cr) / vivid; val across = abs(u * cr - v * cb) / vivid
            // Más vivo que el elegido, también es fondo. Hacia los lados cambia el tono, y se nota antes.
            far = hypot(max(0f, vivid - along), 1.5f * across) / vivid
            val extra = max(0f, along - across) * h.spill; u -= cb / vivid * extra; v -= cr / vivid * extra }
        val p = ((far - h.reach) / ramp).coerceIn(0f, 1f); out[3] = p * p * (3 - 2 * p)
        var r = (y + 1.5748f * v).coerceIn(0f, 1f); var b = (y + 1.8556f * u).coerceIn(0f, 1f); var g = ((y - 0.2126f * (y + 1.5748f * v) - 0.0722f * (y + 1.8556f * u)) / 0.7152f).coerceIn(0f, 1f)
        if (m != null) { val r1 = r; val g1 = g; val b1 = b; r = row(0, r1, g1, b1); g = row(1, r1, g1, b1); b = row(2, r1, g1, b1) }
        if (tone != null) tone.apply(r, g, b, out) else { out[0] = r; out[1] = g; out[2] = b }
    }
    private fun row(i: Int, r: Float, g: Float, b: Float) = (m!![i * 5] * r + m[i * 5 + 1] * g + m[i * 5 + 2] * b + m[i * 5 + 3] + m[i * 5 + 4]).coerceIn(0f, 1f)
    private fun luma(r: Float, g: Float, b: Float) = 0.2126f * r + 0.7152f * g + 0.0722f * b

    /** Como [ToneMap.table], con lo que se ve de cada color y ya multiplicado por ello: así lo pide CIColorCube. */
    val table: FloatArray by lazy { val n = ToneMap.SIDE; val out = FloatArray(n * n * n * 4); val c = FloatArray(4); var i = 0; val k = 1f / (n - 1)
        for (b in 0 until n) for (g in 0 until n) for (r in 0 until n) { at(r * k, g * k, b * k, c); val a = c[3]; out[i++] = min(1f, c[0]) * a; out[i++] = min(1f, c[1]) * a; out[i++] = min(1f, c[2]) * a; out[i++] = a }
        out }
}
