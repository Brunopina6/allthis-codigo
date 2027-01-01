package com.allthis.ios.data

import kotlinx.serialization.Serializable
import kotlin.concurrent.Volatile
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

// Editor de fotos: grano, luces, texturas y marcos (27-dic). Todo se calcula aquí, sin imágenes de nadie, y es igual en el iPhone y en el
// ordenador. Las medidas van en partes de la foto entera: la vista previa, la ventana al 100 % y el archivo enseñan lo mismo.

enum class FxGroup(val label: String) { LIGHT("Luces"), AIR("Ambiente"), PARTY("Fiesta"), TEXTURE("Texturas"), SCREEN("Pantallas") }

/** [random]: tiene varias disposiciones. */
@Serializable
enum class PhotoOverlay(val label: String, val group: FxGroup, val random: Boolean = true) {
    LEAK("Luz cálida", FxGroup.LIGHT), PINK("Luz rosada", FxGroup.LIGHT), SUN("Sol", FxGroup.LIGHT), PRISM("Prisma", FxGroup.LIGHT), BOKEH("Luces desenfocadas", FxGroup.LIGHT), SPARKLE("Destellos", FxGroup.LIGHT),
    FOG("Niebla", FxGroup.AIR), SNOW("Nieve", FxGroup.AIR), RAIN("Lluvia", FxGroup.AIR),
    CONFETTI("Confeti", FxGroup.PARTY), HEARTS("Corazones", FxGroup.PARTY),
    DUST("Polvo y rayas", FxGroup.TEXTURE), PAPER("Papel", FxGroup.TEXTURE), CANVAS("Lienzo", FxGroup.TEXTURE, false),
    SCAN("Televisor", FxGroup.SCREEN, false), GLITCH("Señal rota", FxGroup.SCREEN), DOTS("Cómic", FxGroup.SCREEN, false),
    // Los nuevos, siempre al final: su puesto decide la disposición.
    WRINKLE("Papel arrugado", FxGroup.TEXTURE), WALL("Pared vieja", FxGroup.TEXTURE),
}

@Serializable
enum class PhotoFrame(val label: String, val color: Long = 0xFFFFFFFF) {
    PLAIN("Liso"), INSTANT("Instantánea"), LINE("Línea interior"), DOUBLE("Doble"), CORNERS("Esquinas"), ROUND("Redondeado"), OVAL("Óvalo"), WAVES("Ondas"), TORN("Papel rasgado"), FILM("Carrete", 0xFF141414),
    STAMP("Sello"), MAT("Paspartú", 0xFFFBF8F0), STITCH("Costura", 0xFFE9DCC6), NOTCH("Esquinas talladas", 0xFFD8B46A), BRUSH("Pincelada"), WOOD("Madera", 0xFF8A5A34)
}

@Serializable
data class PhotoFx(
    /** Grano, de 0 a 1, y lo gordo que es. */
    val grain: Float = 0f, val grainSize: Float = 0.3f,
    val overlay: PhotoOverlay? = null, val amount: Float = 0.8f, val seed: Int = 0,
    /** El marco va por dentro: tapa el borde de la foto. */
    val frame: PhotoFrame? = null, val frameSize: Float = 0.4f, val frameColor: Long = 0xFFFFFFFF,
) {
    /** Lo que no se ve no cuenta: dos ediciones iguales tienen que ser iguales. */
    fun clamped(): PhotoFx {
        fun ok(v: Float, or: Float) = if (v.isNaN()) or else v.coerceIn(0f, 1f)
        val g = ok(grain, 0f)
        return PhotoFx(g, if (g == 0f) 0.3f else ok(grainSize, 0.3f), overlay, if (overlay == null) 0.8f else ok(amount, 0.8f), if (overlay?.random == true) seed and 0xFFFF else 0, frame, if (frame == null) 0.4f else ok(frameSize, 0.4f), if (frame == null) 0xFFFFFFFF else frameColor or 0xFF000000)
    }
    /** Hasta dónde a los lados mira un efecto, en una imagen de [w] × [h]: para dibujar solo un trozo hace falta ese margen. */
    fun reach(w: Int, h: Int): Int = if (overlay == PhotoOverlay.GLITCH) (max(w, h) * 0.056f * amount).toInt() + 2 else 0
    /** Lleva un marco o una textura que una versión anterior no conoce. */
    val fresh get() = frame != null && frame >= PhotoFrame.STAMP || overlay != null && overlay >= PhotoOverlay.WRINKLE
    fun with(o: PhotoOverlay?) = if (o == overlay) this else copy(overlay = o, amount = 0.8f, seed = 0)
    fun with(f: PhotoFrame?) = if (f == frame) this else copy(frame = f, frameColor = f?.color ?: 0xFFFFFFFF)
}

/** Azar que da siempre lo mismo con la misma semilla, en cualquier aparato y versión. */
internal class Dice(seed: Int) {
    private var s = hash(seed, 77)
    fun next(): Float { s = hash(s, 1); return (s ushr 8) / 16777216f }
    fun of(a: Float, b: Float) = a + (b - a) * next()

    companion object { fun hash(a: Int, b: Int): Int { var h = a * 374761393 + b * 668265263; h = (h xor (h ushr 13)) * 1274126177; h = h xor (h ushr 16); h *= -2048144789; return h xor (h ushr 13) } }
}

/** Los efectos de [d] para una imagen entera de [fullW] × [fullH], aunque se dibuje solo la ventana que empieza en [ox], [oy]. */
class FxMap private constructor(private val d: PhotoFx, private val fullW: Int, private val fullH: Int, private val ox: Int, private val oy: Int) : PixelPass {
    fun window(x: Int, y: Int) = FxMap(d, fullW, fullH, ox + x, oy + y)
    private val long = max(fullW, fullH).toFloat(); private val short = min(fullW, fullH).toFloat()

    override fun run(w: Int, h: Int, read: (Int, IntArray) -> Unit, write: (Int, IntArray) -> Unit) {
        val src = IntArray(w); val out = IntArray(w); val c = FloatArray(3)
        val o = d.overlay?.takeIf { d.amount > 0 }; val sheet = o?.let { sheet(it, d.seed, fullW, fullH) }; val veil = sheet?.let { FloatArray(w * 4) }
        val cell = max(1f, long / 1400f * (0.6f + d.grainSize * 2.4f)); val grain = if (d.grain > 0) tile else null
        for (y in 0 until h) {
            read(y, src); val gy = oy + y; if (veil != null) sheet.row(gy, ox, fullW, fullH, veil)
            val tear = if (o == PhotoOverlay.GLITCH) tear(gy) else 0
            for (x in 0 until w) {
                val p = src[x]; c[0] = ((p shr 16) and 255) / 255f; c[1] = ((p shr 8) and 255) / 255f; c[2] = (p and 255) / 255f
                if (veil != null) veil(o, veil, x * 4, c) else when (o) {
                    PhotoOverlay.SCAN -> scan(src, w, x, gy, c)
                    PhotoOverlay.GLITCH -> { val s = (long * 0.006f * d.amount).toInt() + 1; c[0] = ch(src, w, x + tear + s, 16); c[1] = ch(src, w, x + tear, 8); c[2] = ch(src, w, x + tear - s, 0) }
                    PhotoOverlay.DOTS -> dots(ox + x, gy, c)
                    else -> {}
                }
                if (grain != null) { val l = ToneMap.luma(c[0], c[1], c[2]); val n = noise(grain, (ox + x) / cell, gy / cell) * d.grain * 0.3f * (0.35f + 2.6f * l * (1 - l)); for (i in 0..2) c[i] += n }
                d.frame?.let { frame(it, ox + x + 0.5f, gy + 0.5f, c) }
                out[x] = (0xFF shl 24) or (byte(c[0]) shl 16) or (byte(c[1]) shl 8) or byte(c[2])
            }
            write(y, out)
        }
    }

    private fun byte(v: Float) = (v.coerceIn(0f, 1f) * 255 + 0.5f).toInt()
    private fun ch(row: IntArray, w: Int, x: Int, shift: Int) = ((row[x.coerceIn(0, w - 1)] shr shift) and 255) / 255f

    /** La luz se suma sin quemar, la textura oscurece y lo demás tapa. */
    private fun veil(o: PhotoOverlay, v: FloatArray, at: Int, c: FloatArray) {
        val a = d.amount
        when (o) {
            PhotoOverlay.PAPER, PhotoOverlay.CANVAS, PhotoOverlay.WRINKLE, PhotoOverlay.WALL -> for (i in 0..2) c[i] *= 1 - a * (1 - v[at + i])
            PhotoOverlay.CONFETTI, PhotoOverlay.HEARTS, PhotoOverlay.FOG -> { val k = a * v[at + 3]; for (i in 0..2) c[i] += (v[at + i] - c[i]) * k }
            else -> for (i in 0..2) c[i] = 1 - (1 - c[i]) * (1 - a * min(1f, v[at + i]))
        }
    }

    private fun scan(src: IntArray, w: Int, x: Int, gy: Int, c: FloatArray) {
        val s = (long * 0.0022f * d.amount).toInt().coerceAtLeast(if (long > 400) 1 else 0); c[0] = ch(src, w, x + s, 16); c[2] = ch(src, w, x - s, 0)
        val step = max(3f, long / 260f); val k = 1 - d.amount * 0.45f * (0.5f + 0.5f * cos((gy + 0.5f) / step * 2 * PI.toFloat())); val lift = 0.05f * d.amount
        for (i in 0..2) c[i] = (c[i] + lift) * k; c[1] += 0.02f * d.amount
    }

    /** Franjas que se corren a un lado; la mayoría se queda en su sitio. */
    private fun tear(gy: Int): Int { val band = (gy / (long * 0.021f)).toInt(); val h = Dice.hash(band, d.seed + 5); return if (h and 3 != 0) 0 else (((h ushr 8) and 255) / 127.5f - 1).let { (it * long * 0.05f * d.amount).toInt() } }

    /** Puntos de imprenta girados 45°: más gordos donde la foto es más oscura. */
    private fun dots(gx: Int, gy: Int, c: FloatArray) {
        val cell = max(4f, long / 90f); val u = (gx + gy + 1) * 0.7071f / cell; val v = (gx - gy) * 0.7071f / cell; val fu = u - kotlin.math.floor(u) - 0.5f; val fv = v - kotlin.math.floor(v) - 0.5f
        val l = ToneMap.luma(c[0], c[1], c[2]).coerceIn(0f, 1f); val r = sqrt((1 - l) / PI.toFloat()) * 1.12f; val ink = ((r - sqrt(fu * fu + fv * fv)) * cell + 0.5f).coerceIn(0f, 1f)
        // Color plano y vivo debajo, en pocos escalones, y tinta encima.
        for (i in 0..2) { val flat = ((l + (c[i] - l) * 1.6f).coerceIn(0f, 1f) * 4 + 0.5f).toInt() / 4f * 0.55f + 0.45f; val done = flat * (1 - ink * 0.82f); c[i] += (done - c[i]) * d.amount }
    }

    private fun frame(f: PhotoFrame, x: Float, y: Float, c: FloatArray) {
        val t = short * (0.015f + 0.11f * d.frameSize); val dx = min(x, fullW - x); val dy = min(y, fullH - y); val e = min(dx, dy)
        // Más adentro no llega: sin esto, la veta o los brochazos se calcularían en toda la foto para nada.
        val reach = when (f) { PhotoFrame.STAMP, PhotoFrame.STITCH, PhotoFrame.WOOD -> t; PhotoFrame.MAT -> t * 1.35f; PhotoFrame.TORN -> t * 1.27f; PhotoFrame.BRUSH -> t * 2.175f; else -> Float.MAX_VALUE }
        if (e > reach + 1) return
        // Cuánto tapa el marco en este punto: 0, nada; 1, del todo. El paso ocupa un píxel.
        fun under(v: Float) = (v + 0.5f).coerceIn(0f, 1f)
        fun band(from: Float, wide: Float) = min(under(e - from), under(from + max(1f, wide) - e))
        fun rounded(m: Float, r: Float): Float { val qx = max(0f, m + r - dx); val qy = max(0f, m + r - dy); return if (qx > 0 && qy > 0) sqrt(qx * qx + qy * qy) - r else max(m - dx, m - dy) }
        val along = if (dx < dy) y else x
        var ink = d.frameColor; var tone = 1f
        val a = when (f) {
            PhotoFrame.PLAIN -> under(t - e)
            PhotoFrame.INSTANT -> max(under(t - e), under(t * 3.4f - (fullH - y)))
            PhotoFrame.LINE -> band(t, t * 0.18f)
            PhotoFrame.DOUBLE -> max(under(t * 0.55f - e), band(t * 0.85f, t * 0.16f))
            PhotoFrame.CORNERS -> if (max(dx, dy) < t + short * 0.2f) band(t, t * 0.2f) else 0f
            PhotoFrame.ROUND -> under(rounded(t, t * 1.6f))
            PhotoFrame.OVAL -> { val rx = fullW / 2f - t; val ry = fullH / 2f - t; val u = (x - fullW / 2f) / rx; val v = (y - fullH / 2f) / ry; under((sqrt(u * u + v * v) - 1) * min(rx, ry)) }
            PhotoFrame.WAVES -> { val side = if (dx < dy) fullH else fullW; val n = max(2, (side / (t * 1.6f)).toInt()); under(t * (0.75f + 0.25f * cos(along / side * n * 2 * PI.toFloat())) - e) }
            PhotoFrame.TORN -> { val s = short / 60f; val k = if (dx < dy) (if (x < fullW / 2f) 11 else 23) else if (y < fullH / 2f) 37 else 51
                under(t * (0.55f + 0.35f * smooth(along / s, k) + 0.25f * smooth(along / s * 3.1f, k + 1) + 0.12f * smooth(along / s * 9f, k + 2)) - e) }
            PhotoFrame.FILM -> {
                // Las perforaciones van por los lados largos.
                val wide = fullW >= fullH; val across = if (wide) dy else dx; val run = if (wide) x else y; val side = if (wide) fullW else fullH; val bar = t * 1.7f; val n = max(4, (side / (bar * 0.9f)).toInt()); val step = side.toFloat() / n
                val hx = abs(run % step - step / 2) - step * 0.24f; val hy = abs(across - bar * 0.5f) - bar * 0.22f; val r = bar * 0.08f
                val hole = under(-(sqrt(max(0f, hx + r).let { it * it } + max(0f, hy + r).let { it * it }) - r)); if (hole > 0.5f) ink = 0xFFF1EDE4
                max(under(bar - across), under(t * 0.25f - e))
            }
            // Mordiscos redondos por el borde, a la misma distancia en cada lado.
            PhotoFrame.STAMP -> { val side = if (dx < dy) fullH else fullW; val n = max(4, (side / (t * 0.85f)).toInt()); val step = side.toFloat() / n; val q = abs(along % step - step / 2); val bite = step * 0.33f
                tone = 1 - 0.86f * under(bite - sqrt(q * q + e * e)); under(t - e) }
            // Cartulina ancha con el bisel del corte: claro por dos lados y en sombra por los otros dos.
            PhotoFrame.MAT -> { val m = t * 1.35f; val cut = max(1f, t * 0.12f); if (e > m - cut) { val lit = if (dx < dy) x > fullW / 2f else y > fullH / 2f; tone = if (lit) 1f else 0.72f } else if (e > m - cut * 1.6f) tone = 0.9f; under(m - e) }
            PhotoFrame.STITCH -> { val side = if (dx < dy) fullH else fullW; val n = max(4, (side / (t * 0.7f)).toInt()); val step = side.toFloat() / n
                tone = 1 - 0.58f * min(under(max(0.5f, t * 0.05f) - abs(e - t * 0.5f)), under(step * 0.3f - abs(along % step - step / 2))); under(t - e) }
            // Línea doble que rodea las esquinas por dentro, en cuarto de círculo.
            PhotoFrame.NOTCH -> { val r = t * 1.5f; fun inside(m: Float): Float { val k = sqrt((dx - m) * (dx - m) + (dy - m) * (dy - m)) - r; return min(e - m, k) }
                fun line(m: Float, wide: Float) = inside(m).let { min(under(it), under(max(1f, wide) - it)) }
                max(line(t * 0.55f, t * 0.16f), line(t * 0.95f, t * 0.07f)) }
            // Brochazos que no llegan todos igual de lejos, con cerdas sueltas. En la esquina se juntan los de los dos lados.
            PhotoFrame.BRUSH -> { val s = short / 90f
                fun side(near: Float, run: Float, k: Int): Float { if (near > reach + 1) return 0f; val far = t * (0.5f + 0.5f * smooth(run / s / 7, k) + 0.45f * smooth(run / s, k + 1)); val dry = smooth(run / s * 2.3f, k + 2); return max(under(far - near), under(far * (1 + 0.5f * dry) - near) * ((dry - 0.55f) * 8).coerceIn(0f, 1f)) }
                max(side(dx, y, if (x < fullW / 2f) 61 else 73), side(dy, x, if (y < fullH / 2f) 87 else 99)) }
            // Cuatro listones a inglete, con la veta a lo largo.
            PhotoFrame.WOOD -> { val k = if (dx < dy) (if (x < fullW / 2f) 21 else 33) else if (y < fullH / 2f) 45 else 57; val u = along / short; val v = e / t
                val g = cloud(u * 3f + k, v * 7f, 3, 3); tone = 0.72f + 0.5f * g - 0.22f * smooth(v * 16 + 5 * cloud(u * 2 + k, v * 2, 8, 2), k); val edge = min(v, 1 - v); if (edge < 0.1f) tone *= 0.72f; if (abs(dx - dy) < max(0.6f, t * 0.03f)) tone *= 0.6f; under(t - e) }
        }
        if (a <= 0f) return
        // Un color casi negro no se puede oscurecer más: ahí el dibujo del marco se hace aclarando.
        val dark = tone != 1f && ToneMap.luma(((ink shr 16) and 255) / 255f, ((ink shr 8) and 255) / 255f, (ink and 255) / 255f) < 0.2f
        for (i in 0..2) { val v = ((ink shr (16 - 8 * i)) and 255) / 255f; c[i] += ((if (dark) max(0f, v + (1 - tone) * 0.5f) else v * tone) - c[i]) * a }
    }

    /** Efecto ya pintado sobre una hoja más pequeña, que se estira con suavidad: rojo, verde, azul y cuánto tapa. */
    class Sheet internal constructor(val w: Int, val h: Int, /** Lo que se sale por un lado entra por el otro. */ internal val wrap: Boolean = false) {
        val px = FloatArray(w * h * 4)
        /** Largo del lado mayor, para medir en partes de la foto. */
        val side = max(w, h).toFloat()

        fun row(y: Int, from: Int, fullW: Int, fullH: Int, out: FloatArray) {
            val v = ((y + 0.5f) * h / fullH - 0.5f).coerceIn(0f, h - 1f); val y0 = v.toInt(); val y1 = min(y0 + 1, h - 1); val ty = v - y0; val k = w.toFloat() / fullW
            for (x in 0 until out.size / 4) {
                val u = ((from + x + 0.5f) * k - 0.5f).coerceIn(0f, w - 1f); val x0 = u.toInt(); val x1 = min(x0 + 1, w - 1); val tx = u - x0
                val a = (y0 * w + x0) * 4; val b = (y0 * w + x1) * 4; val c = (y1 * w + x0) * 4; val e = (y1 * w + x1) * 4
                for (i in 0..3) out[x * 4 + i] = (px[a + i] * (1 - tx) + px[b + i] * tx) * (1 - ty) + (px[c + i] * (1 - tx) + px[e + i] * tx) * ty
            }
        }
        /** Lo que hay en [u], [v] (en partes de la hoja): fuera, lo del otro lado o, sin [round], lo del borde. [cover]: donde no tapa no hay color, y no cuenta. */
        internal fun at(u: Float, v: Float, round: Boolean, cover: Boolean, out: FloatArray) {
            val x = u * w - 0.5f; val y = v * h - 0.5f; val i = kotlin.math.floor(x).toInt(); val j = kotlin.math.floor(y).toInt(); val tx = x - i; val ty = y - j
            fun spot(p: Int, q: Int) = ((if (round) q.mod(h) else q.coerceIn(0, h - 1)) * w + if (round) p.mod(w) else p.coerceIn(0, w - 1)) * 4
            val a = spot(i, j); val b = spot(i + 1, j); val c = spot(i, j + 1); val e = spot(i + 1, j + 1)
            if (cover) { val l = intArrayOf(a, b, c, e); val k = floatArrayOf((1 - tx) * (1 - ty), tx * (1 - ty), (1 - tx) * ty, tx * ty); out.fill(0f); for (m in 0..3) { val q = k[m] * px[l[m] + 3]; out[3] += q; for (n in 0..2) out[n] += px[l[m] + n] * q }; if (out[3] > 0f) for (n in 0..2) out[n] /= out[3]; return }
            for (n in 0..3) out[n] = (px[a + n] * (1 - tx) + px[b + n] * tx) * (1 - ty) + (px[c + n] * (1 - tx) + px[e + n] * tx) * ty
        }
        /** Suma [color] por lo que diga [f] (con la distancia al centro, en partes del lado mayor) dentro de un cuadro de lado 2·[reach]. */
        internal inline fun light(x: Float, y: Float, reach: Float, r: Float, g: Float, b: Float, f: (Float, Float) -> Float) = near(x, y, reach) { at, dx, dy -> val v = f(dx, dy); if (v > 0) { px[at] += r * v; px[at + 1] += g * v; px[at + 2] += b * v } }
        /** Tapa con un color, con el borde suave. */
        internal inline fun cover(x: Float, y: Float, reach: Float, r: Float, g: Float, b: Float, f: (Float, Float) -> Float) = near(x, y, reach) { at, dx, dy ->
            val v = f(dx, dy).coerceIn(0f, 1f); if (v > 0) { val was = px[at + 3]; val a = v + was * (1 - v); px[at] = (r * v + px[at] * was * (1 - v)) / a; px[at + 1] = (g * v + px[at + 1] * was * (1 - v)) / a; px[at + 2] = (b * v + px[at + 2] * was * (1 - v)) / a; px[at + 3] = a } }
        internal inline fun near(x: Float, y: Float, reach: Float, f: (Int, Float, Float) -> Unit) { val r = span(y, reach, h); val c = span(x, reach, w)
            for (j in r) { val row = j.mod(h) * w; for (i in c) f((row + i.mod(w)) * 4, (i + 0.5f) / side - x, (j + 0.5f) / side - y) }
        }
        /** Las filas o columnas a menos de [reach]; dando la vuelta, ninguna dos veces. */
        internal fun span(at: Float, reach: Float, n: Int): IntRange { val a = ((at - reach) * side).toInt(); val b = ((at + reach) * side).toInt() + 1
            return if (!wrap) max(0, a)..min(n - 1, b) else if (b - a + 1 < n) a..b else (at * side - n / 2f + 0.5f).toInt().let { it..<it + n } }
    }

    companion object {
        /** Null si no hay nada que hacer. */
        fun of(e: PhotoEdit, w: Int, h: Int): FxMap? { val d = e.fx.clamped(); return if (d == PhotoFx() || d.copy(amount = 0.8f) == PhotoFx(overlay = d.overlay, seed = d.seed) && d.amount == 0f) null else FxMap(d, w, h, 0, 0) }

        private const val SIDE = 1024
        private const val TILE = 256
        /** Ruido de −1 a 1, con más valores en el centro. */
        private val tile by lazy { val r = Dice(9); FloatArray(TILE * TILE) { (r.next() + r.next() + r.next()) / 1.5f - 1 } }
        private fun noise(t: FloatArray, x: Float, y: Float): Float {
            val x0 = x.toInt(); val y0 = y.toInt(); val fx = x - x0; val fy = y - y0; fun at(i: Int, j: Int) = t[(j and (TILE - 1)) * TILE + (i and (TILE - 1))]
            return (at(x0, y0) * (1 - fx) + at(x0 + 1, y0) * fx) * (1 - fy) + (at(x0, y0 + 1) * (1 - fx) + at(x0 + 1, y0 + 1) * fx) * fy
        }
        /** Ondas al azar a lo largo de una línea, de 0 a 1. */
        private fun smooth(x: Float, seed: Int): Float { val n = kotlin.math.floor(x).toInt(); val f = x - n; val t = f * f * (3 - 2 * f); val a = (Dice.hash(n, seed) ushr 8) / 16777216f; val b = (Dice.hash(n + 1, seed) ushr 8) / 16777216f; return a * (1 - t) + b * t }
        /** Nubes: varios ruidos, cada uno el doble de fino, de 0 a 1. */
        private fun cloud(x: Float, y: Float, seed: Int, levels: Int): Float {
            var s = 0f; var k = 0.5f; var f = 1f; var all = 0f
            for (n in 0 until levels) {
                val u = x * f; val v = y * f; val i = kotlin.math.floor(u).toInt(); val j = kotlin.math.floor(v).toInt(); val a = (u - i).let { it * it * (3 - 2 * it) }; val b = (v - j).let { it * it * (3 - 2 * it) }
                fun at(p: Int, q: Int) = (Dice.hash(p * 7919 + n, q * 104729 + seed) ushr 8) / 16777216f
                s += k * ((at(i, j) * (1 - a) + at(i + 1, j) * a) * (1 - b) + (at(i, j + 1) * (1 - a) + at(i + 1, j + 1) * a) * b); all += k; k /= 2; f *= 2
            }
            return s / all
        }

        private class Made(val key: List<Any>, val sheet: Sheet)
        /** La última hoja: mover la intensidad no la vuelve a pintar. */
        @Volatile private var last: Made? = null

        /** Null en los que se hacen píxel a píxel con la propia foto. */
        internal fun sheet(o: PhotoOverlay, seed: Int, fullW: Int, fullH: Int): Sheet? {
            if (o.group == FxGroup.SCREEN) return null
            val k = min(1f, SIDE / max(fullW, fullH).toFloat()); val w = max(1, (fullW * k + 0.5f).toInt()); val h = max(1, (fullH * k + 0.5f).toInt()); val key = listOf<Any>(o, seed, w, h)
            last?.let { if (it.key == key) return it.sheet }
            return Sheet(w, h).also { paint(it, o, seed); last = Made(key, it) }
        }

        /** La hoja para un vídeo de [fullW] × [fullH]: las que se repiten, sin que se note la unión; las que son solo manchas, más pequeñas. */
        fun film(o: PhotoOverlay, seed: Int, fullW: Int, fullH: Int): Sheet { val most = if (o == PhotoOverlay.FOG || o == PhotoOverlay.LEAK || o == PhotoOverlay.PINK || o == PhotoOverlay.PRISM) SIDE / 2 else SIDE; val k = min(1f, most / max(fullW, fullH).toFloat())
            return Sheet(max(1, (fullW * k + 0.5f).toInt()), max(1, (fullH * k + 0.5f).toInt()), o in FxFilm.WRAPS).also { paint(it, o, seed) } }
        /** Lo que se inclina la lluvia de [seed]: lo primero que se echa a suertes al pintarla. */
        internal fun lean(seed: Int) = Dice(seed * 31 + PhotoOverlay.RAIN.ordinal).of(0.12f, 0.3f)
        /** Un grano del cuadro que se repite, de −1 a 1. */
        fun grit(x: Int, y: Int): Float = tile[(y and (TILE - 1)) * TILE + (x and (TILE - 1))]

        private fun gauss(d2: Float, s: Float) = exp(-d2 / (2 * s * s))

        private fun paint(s: Sheet, o: PhotoOverlay, seed: Int) {
            val r = Dice(seed * 31 + o.ordinal); val w = s.w / s.side; val h = s.h / s.side; val px = 1 / s.side; val area = w * h
            // Un número de cosas acorde con lo que mide la foto: una alargada lleva menos.
            fun many(n: Int, f: (Int) -> Unit) = repeat(max(1, (n * area).toInt()), f)
            when (o) {
                PhotoOverlay.LEAK, PhotoOverlay.PINK -> {
                    val tones = if (o == PhotoOverlay.LEAK) listOf(Triple(1f, 0.42f, 0.08f), Triple(1f, 0.72f, 0.2f), Triple(0.95f, 0.18f, 0.1f)) else listOf(Triple(1f, 0.25f, 0.6f), Triple(0.55f, 0.3f, 1f), Triple(0.2f, 0.65f, 1f))
                    val first = (r.next() * 4).toInt()
                    repeat(4) { n -> val side = (first + (if (n < 2) 0 else n - 1)) % 4; val at = r.of(0.1f, 0.9f); val x = when (side) { 0 -> 0f; 1 -> w; else -> at * w }; val y = when (side) { 2 -> 0f; 3 -> h; else -> at * h }
                        val (a, b, c) = tones[n % 3]; val far = r.of(0.13f, 0.24f); val wide = r.of(0.25f, 0.5f); val k = r.of(0.55f, 0.95f) * (if (n < 2) 1f else 0.6f)
                        s.light(x, y, 1.5f, a, b, c) { dx, dy -> val (p, q) = if (side < 2) dx to dy else dy to dx; k * exp(-(p * p) / (2 * far * far) - (q * q) / (2 * wide * wide)) } }
                }
                PhotoOverlay.SUN -> {
                    val left = r.next() < 0.5f; val x = if (left) r.of(0f, 0.2f) * w else w - r.of(0f, 0.2f) * w; val y = r.of(0f, 0.18f) * h; val rays = 9 + (r.next() * 6).toInt(); val turn = r.of(0f, 6f)
                    s.light(x, y, 2f, 1f, 0.86f, 0.62f) { dx, dy -> val d = sqrt(dx * dx + dy * dy); val a = kotlin.math.atan2(dy, dx); val ray = 0.5f + 0.5f * cos(a * rays + turn + 0.7f * sin(a * 3)); 0.95f * exp(-d / 0.09f) + 0.5f * exp(-d / 0.38f) * (0.6f + 0.4f * ray) }
                    // Los reflejos de la lente, en línea con el centro.
                    listOf(0.45f to 0.022f, 0.75f to 0.05f, 1.15f to 0.03f, 1.5f to 0.075f).forEachIndexed { n, (t, size) -> val cx = x + (w / 2 - x) * t; val cy = y + (h / 2 - y) * t; val (a, b, c) = listOf(Triple(1f, 0.7f, 0.4f), Triple(0.5f, 0.9f, 0.6f), Triple(0.5f, 0.7f, 1f), Triple(0.9f, 0.5f, 0.8f))[n]
                        s.light(cx, cy, size * 1.2f, a, b, c) { dx, dy -> val d = sqrt(dx * dx + dy * dy) / size; 0.16f * ((1 - d) * size / px / 3).coerceIn(0f, 1f) * (0.5f + 0.5f * d) } }
                }
                PhotoOverlay.PRISM -> { val a = r.of(0.5f, 1.1f) * (if (r.next() < 0.5f) 1 else -1); val cx = r.of(0.3f, 0.7f) * w; val cy = r.of(0.3f, 0.7f) * h; val wide = r.of(0.13f, 0.2f); val co = cos(a); val si = sin(a)
                    for (n in 0..1) { val off = if (n == 0) 0f else r.of(0.35f, 0.5f); val k = if (n == 0) 0.75f else 0.35f
                        s.near(cx, cy, 2f) { at, dx, dy -> val q = (dx * co + dy * si - off) / wide + 0.5f; if (q > -0.3f && q < 1.3f) { val fade = ((q + 0.3f) / 0.3f).coerceIn(0f, 1f) * ((1.3f - q) / 0.3f).coerceIn(0f, 1f) * k * (0.45f + 0.55f * (0.5f + 0.5f * sin((-dx * si + dy * co) * 5 + n)))
                            val hue = (q.coerceIn(0f, 1f)) * 290; for (i in 0..2) s.px[at + i] += ToneMap.of(hue, i) * fade * 0.8f } } } }
                PhotoOverlay.BOKEH -> many(46) { val size = r.of(0.022f, 0.075f); val k = r.of(0.14f, 0.45f); val (a, b, c) = listOf(Triple(1f, 0.75f, 0.35f), Triple(1f, 0.55f, 0.35f), Triple(1f, 0.92f, 0.75f), Triple(0.95f, 0.45f, 0.6f), Triple(0.5f, 0.75f, 1f))[(r.next() * 4.99f).toInt()]; val soft = r.of(0.06f, 0.25f)
                    s.light(r.of(0f, w), r.of(0f, h), size * 1.1f, a, b, c) { dx, dy -> val d = sqrt(dx * dx + dy * dy) / size; k * ((1 - d) / soft).coerceIn(0f, 1f) * (0.7f + 0.3f * d * d) } }
                PhotoOverlay.SPARKLE -> many(48) { val size = r.of(0.012f, 0.055f) * (if (it % 5 == 0) 1.5f else 1f); val k = r.of(0.6f, 1f); val thin = max(px * 0.8f, size * 0.035f)
                    s.light(r.of(0f, w), r.of(0f, h), size * 1.6f, 1f, 0.95f, 0.82f) { dx, dy -> val a = abs(dx); val b = abs(dy); k * (gauss(dx * dx + dy * dy, size * 0.09f) + exp(-a / size * 3.4f) * gauss(b * b, thin) + exp(-b / size * 3.4f) * gauss(a * a, thin) + 0.18f * gauss(dx * dx + dy * dy, size * 0.35f)) } }
                PhotoOverlay.FOG -> { val x0 = r.of(0f, 50f); s.near(0f, 0f, 2f) { at, x, y -> val n = cloud(x * 2.6f + x0, y * 5f + x0, seed, 5); val low = 0.35f + 0.65f * (y / h); s.px[at] = 0.93f; s.px[at + 1] = 0.95f; s.px[at + 2] = 0.97f; s.px[at + 3] = ((n - 0.28f) * 2.1f * low).coerceIn(0f, 0.92f) } }
                PhotoOverlay.SNOW -> many(420) { val near = it % 9 == 0; val size = if (near) r.of(0.007f, 0.016f) else r.of(0.0018f, 0.0055f); val k = if (near) r.of(0.35f, 0.6f) else r.of(0.6f, 1f); val e = max(size, px)
                    s.light(r.of(0f, w), r.of(0f, h), e * 2.2f, 1f, 1f, 1f) { dx, dy -> k * gauss(dx * dx + dy * dy, e * 0.6f) } }
                PhotoOverlay.RAIN -> { val lean = r.of(0.12f, 0.3f); many(520) { val len = r.of(0.02f, 0.075f); val k = r.of(0.14f, 0.42f); val thin = max(px * 0.55f, r.of(0.0004f, 0.0011f)); val n = sqrt(1 + lean * lean)
                    s.light(r.of(0f, w), r.of(0f, h), len, 0.85f, 0.92f, 1f) { dx, dy -> val q = (dx + dy * lean) / n; val t = abs(dy) / len; if (t >= 1) 0f else k * gauss(q * q, thin) * (1 - t) } } }
                PhotoOverlay.CONFETTI -> many(190) { val size = r.of(0.007f, 0.019f); val a = r.of(0f, 6.28f); val co = cos(a); val si = sin(a); val thin = r.of(0.3f, 0.75f); val round = r.next() < 0.25f
                    val (p, q, c) = listOf(Triple(0.96f, 0.26f, 0.35f), Triple(1f, 0.8f, 0.15f), Triple(0.15f, 0.65f, 0.95f), Triple(0.3f, 0.78f, 0.4f), Triple(0.65f, 0.35f, 0.9f), Triple(1f, 0.5f, 0.75f))[(r.next() * 5.99f).toInt()]; val shade = r.of(0.8f, 1f)
                    // Hay más arriba, como si cayera; en un vídeo, que ya cae de verdad, igual en todas partes.
                    s.cover(r.of(0f, w), r.next().let { it * (0.35f + 0.65f * r.next()).let { k -> if (s.wrap) 1f else k } } * h, size * 1.5f, p * shade, q * shade, c * shade) { dx, dy -> val u = dx * co + dy * si; val v = -dx * si + dy * co; val out = if (round) sqrt(u * u + v * v) - size * 0.6f else max(abs(u) - size, abs(v) - size * thin); 0.5f - out / px } }
                PhotoOverlay.HEARTS -> many(60) { val size = r.of(0.012f, 0.045f); val a = r.of(-0.5f, 0.5f); val co = cos(a); val si = sin(a); val (p, q, c) = listOf(Triple(0.94f, 0.2f, 0.36f), Triple(1f, 0.5f, 0.65f), Triple(1f, 0.75f, 0.82f))[(r.next() * 2.99f).toInt()]; val k = r.of(0.65f, 0.95f)
                    s.cover(r.of(0f, w), r.of(0f, h), size * 1.5f, p, q, c) { dx, dy -> val u = (dx * co + dy * si) / size * 1.15f; val v = -(-dx * si + dy * co) / size * 1.15f + 0.15f; val m = u * u + v * v - 1; val f = m * m * m - u * u * v * v * v
                        // El borde, de un píxel: la función dividida por lo deprisa que cambia ahí.
                        val gx = 6 * u * m * m - 2 * u * v * v * v; val gy = 6 * v * m * m - 3 * u * u * v * v; k * (0.5f - f / max(0.15f, sqrt(gx * gx + gy * gy)) * size / 1.15f / px).coerceIn(0f, 1f) } }
                PhotoOverlay.DUST -> {
                    // Cada grupo con su propio azar: una mota de más o de menos no cambia de sitio los pelos ni las rayas.
                    val hair = Dice(seed * 31 + 501); val line = Dice(seed * 31 + 502)
                    many(520) { val size = max(px * 0.6f, r.of(0.0006f, 0.0028f)); val k = r.of(0.35f, 1f); val long = r.of(1f, 2.6f); s.light(r.of(0f, w), r.of(0f, h), size * 5, 1f, 0.97f, 0.9f) { dx, dy -> k * gauss(dx * dx + dy * dy * long, size) } }
                    // Pelos: arcos finos.
                    many(30) { val far = hair.of(0.02f, 0.07f); val from = hair.of(-3f, 3f); val open = hair.of(0.5f, 1.6f); val k = hair.of(0.3f, 0.7f); s.light(hair.of(0f, w), hair.of(0f, h), far * 1.1f, 1f, 0.97f, 0.9f) { dx, dy -> val a = kotlin.math.atan2(dy, dx) - from; val d = sqrt(dx * dx + dy * dy) - far; if (abs(a) > open) 0f else k * gauss(d * d, px * 0.7f) } }
                    repeat(5) { val x = line.of(0f, w); val k = line.of(0.25f, 0.6f); val wave = line.of(0.5f, 3f); s.near(x, h / 2, 1f) { at, dx, y -> val q = dx - 0.002f * sin(y * 6 * wave); if (abs(q) < 3 * px) { val v = k * gauss(q * q, px * 0.6f) * smooth(y * 9 + 40, seed + it); for (i in 0..2) s.px[at + i] += v } } }
                }
                PhotoOverlay.PAPER -> { val x0 = r.of(0f, 90f); val folds = List(3) { Triple(r.of(-0.6f, 0.6f) + (if (it == 1) 1.57f else 0f), r.of(0.25f, 0.75f), r.of(0.5f, 1f)) }
                    s.near(0f, 0f, 2f) { at, x, y -> var v = 0.98f - 0.3f * (1 - cloud(x * 3 + x0, y * 3, seed, 4)) - 0.16f * cloud(x * 160 + x0, y * 160, seed + 3, 2)
                        for ((a, m, k) in folds) { val q = (x - w * m) * cos(a) + (y - h * m) * sin(a) + 0.004f * cloud(x * 14, y * 14, seed + 8, 2); v += k * (0.10f * gauss(q * q, 0.0022f) - 0.13f * gauss((q - 0.004f).let { it * it }, 0.003f)) }
                        val edge = min(min(x, w - x), min(y, h - y)); v -= 0.18f * exp(-edge / 0.04f); s.px[at] = (v + 0.04f).coerceIn(0f, 1f); s.px[at + 1] = v.coerceIn(0f, 1f); s.px[at + 2] = (v - 0.09f).coerceIn(0f, 1f) } }
                PhotoOverlay.CANVAS -> { val step = max(1 / 190f, 4 * px); s.near(0f, 0f, 2f) { at, x, y -> val u = x / step; val v = y / step; val over = (kotlin.math.floor(u).toInt() + kotlin.math.floor(v).toInt()) and 1 == 0; val a = sin((u - kotlin.math.floor(u)) * PI.toFloat()); val b = sin((v - kotlin.math.floor(v)) * PI.toFloat())
                    val k = (if (over) 0.62f + 0.38f * b else 0.55f + 0.4f * a) - 0.12f * cloud(x * 60, y * 60, 4, 2); for (i in 0..2) s.px[at + i] = min(1f, k + 0.06f) } }
                // Caras planas, cada una con su luz, y el pliegue entre ellas.
                PhotoOverlay.WRINKLE -> { val grow = r.of(0f, 50f); val out = FloatArray(3)
                    s.near(0f, 0f, 2f) { at, x, y -> var v = 0.84f
                        // Tres tamaños de cara, cada uno girado: sin eso se vería una red de celdas.
                        for (n in 0..2) { val turn = 0.5f + n * 1.1f; val z = CREASE[n]; val u = (x * cos(turn) - y * sin(turn)) * z * 0.62f + grow; val q = (x * sin(turn) + y * cos(turn)) * z; facets(u + 0.35f * sin(q * 1.3f + n), q, seed + n * 7, out)
                            v += FACE[n] * out[1] + FACE[n] * 0.45f * gauss(out[0] * out[0], 0.02f) }
                        v = v.coerceIn(0f, 1f); s.px[at] = v; s.px[at + 1] = v; s.px[at + 2] = (v - 0.015f).coerceIn(0f, 1f) } }
                // Manchas grandes, desconchones y alguna grieta.
                PhotoOverlay.WALL -> { val x0 = r.of(0f, 70f); val y0 = r.of(0f, 70f); s.near(0f, 0f, 2f) { at, x, y -> val a = cloud(x * 2.5f + x0, y * 2.5f + y0, seed, 5); val b = cloud(x * 9 + x0, y * 9 + y0, seed + 4, 4); val c = cloud(x * 5 + y0, y * 5 + x0, seed + 9, 5)
                    var v = 1.02f - 0.62f * ((0.62f - a) / 0.35f).coerceIn(0f, 1f) * 0.75f - 0.2f * (1 - b); if (b > 0.63f) v -= 0.16f; v -= 0.34f * gauss((c - 0.5f) * (c - 0.5f), 0.005f) * ((a - 0.4f) / 0.15f).coerceIn(0f, 1f); v -= 0.07f * cloud(x * 200, y * 200, seed + 6, 1)
                    s.px[at] = v.coerceIn(0f, 1f); s.px[at + 1] = (v - 0.025f).coerceIn(0f, 1f); s.px[at + 2] = (v - 0.07f).coerceIn(0f, 1f) } }
                else -> {}
            }
        }
        private val CREASE = floatArrayOf(4f, 8.5f, 19f); private val FACE = floatArrayOf(0.13f, 0.1f, 0.05f)
        /** La cara en la que cae el punto: en [out], lo lejos que está del borde y su luz, de −1 a 1. */
        private fun facets(x: Float, y: Float, seed: Int, out: FloatArray) { val i = kotlin.math.floor(x).toInt(); val j = kotlin.math.floor(y).toInt(); var a = 9f; var b = 9f; var id = 0; var ax = 0f; var ay = 0f
            for (q in j - 1..j + 1) for (p in i - 1..i + 1) { val n = Dice.hash(p * 7919 + 13, q * 104729 + seed); val dx = p + ((n ushr 8) and 1023) / 1023f - x; val dy = q + ((n ushr 18) and 1023) / 1023f - y; val d = sqrt(dx * dx + dy * dy); if (d < a) { b = a; a = d; id = n; ax = dx; ay = dy } else if (d < b) b = d }
            val t = (Dice.hash(id, 3) ushr 8) / 16777216f * 6.2832f; out[0] = (b - a) / 2; out[1] = (0.6f * ((Dice.hash(id, 4) ushr 8) / 8388608f - 1) + 0.8f * (ax * cos(t) + ay * sin(t))).coerceIn(-1f, 1f) }
    }
}
