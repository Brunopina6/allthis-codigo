package com.allthis.ios.data

import kotlinx.serialization.Serializable
import kotlin.math.abs

// Editor de fotos, bloque 2: color avanzado. Todo lo que no cabe en una matriz va a una tabla de color ([ToneMap]) que se calcula aquí
// y que los dos motores leen igual.

/** Un punto de una curva: lo que entra (0, negro; 1, blanco) y lo que sale. */
@Serializable
data class CurvePoint(val x: Float, val y: Float)

/** Colores que se ajustan por separado, con el centro de cada uno en la rueda (grados). */
@Serializable
enum class HueBand(val label: String, val hue: Float) {
    RED("Rojos", 0f), ORANGE("Naranjas", 30f), YELLOW("Amarillos", 60f), GREEN("Verdes", 120f), AQUA("Turquesas", 180f), BLUE("Azules", 225f), PURPLE("Morados", 275f), PINK("Rosas", 320f)
}

/** Cambio de un color, de −1 a 1. */
@Serializable
data class BandShift(val hue: Float = 0f, val sat: Float = 0f, val light: Float = 0f)

/** Color que se pone en las sombras o en las luces: [hue] en grados, [amount] de 0 a 1. */
@Serializable
data class ToneTint(val hue: Float = 0f, val amount: Float = 0f)

enum class CurveChannel(val label: String) { ALL("Todo"), RED("Rojo"), GREEN("Verde"), BLUE("Azul") }

@Serializable
data class PhotoTone(
    /** De −1 a 1. */
    val highlights: Float = 0f, val shadows: Float = 0f, val whites: Float = 0f, val blacks: Float = 0f, val tint: Float = 0f, val vibrance: Float = 0f,
    /** Curvas; vacía = recta (no cambia nada). Si no, lleva también sus dos extremos. */
    val curve: List<CurvePoint> = emptyList(), val red: List<CurvePoint> = emptyList(), val green: List<CurvePoint> = emptyList(), val blue: List<CurvePoint> = emptyList(),
    /** Solo los colores que se han tocado. */
    val bands: Map<HueBand, BandShift> = emptyMap(),
    val inShadows: ToneTint = ToneTint(), val inLights: ToneTint = ToneTint(),
) {
    fun of(c: CurveChannel) = when (c) { CurveChannel.ALL -> curve; CurveChannel.RED -> red; CurveChannel.GREEN -> green; CurveChannel.BLUE -> blue }
    fun with(c: CurveChannel, l: List<CurvePoint>) = when (c) { CurveChannel.ALL -> copy(curve = l); CurveChannel.RED -> copy(red = l); CurveChannel.GREEN -> copy(green = l); CurveChannel.BLUE -> copy(blue = l) }
    fun band(b: HueBand) = bands[b] ?: BandShift()
    fun with(b: HueBand, s: BandShift) = copy(bands = if (s == BandShift()) bands - b else bands + (b to s))

    fun clamped(): PhotoTone {
        fun ok(v: Float, lo: Float = -1f) = if (v.isNaN()) 0f else v.coerceIn(lo, 1f)
        fun tint(t: ToneTint) = ToneTint(if (t.hue.isNaN() || t.hue.isInfinite()) 0f else ((t.hue % 360) + 360) % 360, ok(t.amount, 0f)).let { if (it.amount == 0f) ToneTint() else it }
        return PhotoTone(ok(highlights), ok(shadows), ok(whites), ok(blacks), ok(tint), ok(vibrance), ToneCurve.sane(curve), ToneCurve.sane(red), ToneCurve.sane(green), ToneCurve.sane(blue),
            // Siempre en el mismo orden: dos ediciones iguales tienen que ser iguales.
            HueBand.entries.mapNotNull { b -> bands[b]?.let { BandShift(ok(it.hue), ok(it.sat), ok(it.light)) }?.takeIf { it != BandShift() }?.let { b to it } }.toMap(),
            tint(inShadows), tint(inLights))
    }
}

/** Curva suave que pasa por sus puntos sin ondas entre ellos (cúbica monótona de Fritsch y Carlson). Fuera de sus extremos es plana. */
class ToneCurve(points: List<CurvePoint>) {
    private val x = points.map { it.x }.toFloatArray(); private val y = points.map { it.y }.toFloatArray(); private val m = FloatArray(points.size)

    init {
        val n = x.size; val d = FloatArray(n - 1) { (y[it + 1] - y[it]) / (x[it + 1] - x[it]) }
        for (i in 0 until n) m[i] = when { i == 0 -> d[0]; i == n - 1 -> d[n - 2]; d[i - 1] * d[i] <= 0 -> 0f; else -> { val a = x[i] - x[i - 1]; val b = x[i + 1] - x[i]; 3 * (a + b) / ((2 * b + a) / d[i - 1] + (b + 2 * a) / d[i]) } }
    }

    fun at(v: Float): Float {
        if (v <= x[0]) return y[0]
        if (v >= x.last()) return y.last()
        var i = 0; while (v > x[i + 1]) i++
        val h = x[i + 1] - x[i]; val t = (v - x[i]) / h; val t2 = t * t; val t3 = t2 * t
        return ((2 * t3 - 3 * t2 + 1) * y[i] + (t3 - 2 * t2 + t) * h * m[i] + (3 * t2 - 2 * t3) * y[i + 1] + (t3 - t2) * h * m[i + 1]).coerceIn(0f, 1f)
    }

    companion object {
        const val MAX = 10
        /** Dos puntos no pueden estar más cerca que esto a lo ancho. */
        const val GAP = 0.03f
        val line = listOf(CurvePoint(0f, 0f), CurvePoint(1f, 1f))
        /** Puntos de una curva para enseñarla: la recta también los tiene. */
        fun shown(l: List<CurvePoint>) = l.ifEmpty { line }

        /** Ordenada, dentro de sus límites y con sus dos extremos. La recta sin puntos, vacía; un punto puesto encima de la recta se queda: se acaba de poner para moverlo. */
        fun sane(l: List<CurvePoint>): List<CurvePoint> {
            val ok = l.filter { !it.x.isNaN() && !it.y.isNaN() }.map { CurvePoint(it.x.coerceIn(0f, 1f), it.y.coerceIn(0f, 1f)) }.sortedBy { it.x }
            if (ok.size < 2) return emptyList()
            val out = mutableListOf(ok.first().copy(x = 0f)); val end = ok.last().copy(x = 1f)
            ok.drop(1).dropLast(1).forEach { if (it.x - out.last().x >= GAP - 0.0001f && end.x - it.x >= GAP - 0.0001f && out.size < MAX - 1) out += it }
            out += end
            return if (out == line) emptyList() else out
        }

        /** Un punto nuevo; si no cabe, igual que estaba. Devuelve también cuál es. */
        fun add(l: List<CurvePoint>, p: CurvePoint): Pair<List<CurvePoint>, Int>? {
            val s = shown(l); if (s.size >= MAX || p.x <= 0f || p.x >= 1f || s.any { abs(it.x - p.x) < GAP }) return null
            val next = (s + p.copy(y = p.y.coerceIn(0f, 1f))).sortedBy { it.x }; return next to next.indexOfFirst { it.x == p.x }
        }
        /** Mueve el punto [n] sin pasar por encima de sus vecinos. Los extremos solo suben y bajan. */
        fun move(l: List<CurvePoint>, n: Int, x: Float, y: Float): List<CurvePoint> = shown(l).let { s ->
            if (n !in s.indices) return l
            val to = if (n == 0 || n == s.lastIndex) s[n].x else x.coerceIn(s[n - 1].x + GAP, maxOf(s[n - 1].x + GAP, s[n + 1].x - GAP))
            s.mapIndexed { i, p -> if (i == n) CurvePoint(to, y.coerceIn(0f, 1f)) else p }
        }
        /** Quita el punto [n]; los extremos se quedan. */
        fun remove(l: List<CurvePoint>, n: Int) = shown(l).let { s -> if (n <= 0 || n >= s.lastIndex) l else s.filterIndexed { i, _ -> i != n } }
    }
}

/** Curvas ya hechas, para empezar. */
enum class CurveStart(val label: String, val points: List<CurvePoint>) {
    LINE("Recta", emptyList()),
    SOFT("Contraste suave", listOf(CurvePoint(0f, 0f), CurvePoint(0.25f, 0.2f), CurvePoint(0.75f, 0.8f), CurvePoint(1f, 1f))),
    STRONG("Contraste fuerte", listOf(CurvePoint(0f, 0f), CurvePoint(0.25f, 0.13f), CurvePoint(0.75f, 0.87f), CurvePoint(1f, 1f))),
    OPEN("Abrir sombras", listOf(CurvePoint(0f, 0f), CurvePoint(0.25f, 0.35f), CurvePoint(0.7f, 0.74f), CurvePoint(1f, 1f))),
    FADED("Negro lavado", listOf(CurvePoint(0f, 0.12f), CurvePoint(0.3f, 0.32f), CurvePoint(0.75f, 0.76f), CurvePoint(1f, 0.95f))),
}

/**
 * Lo que se hace a cada color después de la matriz de [PhotoColor]: luces y sombras, curvas, colores por separado, tinte de sombras y
 * luces y, al final, el filtro. [table] lo deja en una tabla de [SIDE]³ que los motores leen con interpolación lineal en los tres ejes.
 */
class ToneMap private constructor(private val t: PhotoTone, private val filter: FloatArray?, look: PhotoFilter? = null, private val amount: Float = 1f) {
    private val light = lights(t)
    private val all = t.curve.takeIf { it.isNotEmpty() }?.let(::ToneCurve)
    private val each = listOf(t.red, t.green, t.blue).map { c -> c.takeIf { it.isNotEmpty() }?.let(::ToneCurve) }
    /** Un filtro con curvas: se calcula entero y se mezcla con lo que había. */
    private val inner = look?.let { ToneMap(it.tone, null) }; private val first = look?.matrix
    private val low = pure(t.inShadows); private val high = pure(t.inLights)

    private fun curve(v: Float, n: Int): Float { var c = light?.at(v) ?: v; c = all?.at(c) ?: c; return each[n]?.at(c) ?: c }

    /** La cuenta de un solo canal, de 0 a 255: basta cuando no hay nada que mezcle colores. */
    internal fun line(channel: Int) = ByteArray(256) { (curve(it / 255f, channel).coerceIn(0f, 1f) * 255 + 0.5f).toInt().toByte() }

    /** El color exacto, sin pasar por la tabla. */
    fun apply(r0: Float, g0: Float, b0: Float, out: FloatArray) = mix(curve(r0, 0), curve(g0, 1), curve(b0, 2), out)

    private fun mix(r0: Float, g0: Float, b0: Float, out: FloatArray) {
        var r = r0; var g = g0; var b = b0
        if (t.bands.isNotEmpty() || t.vibrance != 0f) {
            val hi = maxOf(r, g, b); val lo = minOf(r, g, b); val c = hi - lo
            if (c > 0.0001f) {
                var k = 1 + t.vibrance * 0.9f * (1 - c); var up = 0f
                if (t.bands.isNotEmpty()) {
                    val h = hue(r, g, b, hi, c); var dh = 0f; var ds = 0f
                    // Cada tono está entre dos colores y le toca una parte de cada uno: no hay saltos.
                    val n = HueBand.entries.indexOfLast { it.hue <= h }; val a = HueBand.entries[n]; val z = HueBand.entries[(n + 1) % HueBand.entries.size]
                    val far = (if (n + 1 == HueBand.entries.size) 360f else z.hue) - a.hue; val w = ((h - a.hue) / far).let { it * it * (3 - 2 * it) }
                    t.bands[a]?.let { dh += it.hue * (1 - w); ds += it.sat * (1 - w); up += it.light * (1 - w) }
                    t.bands[z]?.let { dh += it.hue * w; ds += it.sat * w; up += it.light * w }
                    if (dh != 0f) { r = of(h + dh * 40, 0) * c + lo; g = of(h + dh * 40, 1) * c + lo; b = of(h + dh * 40, 2) * c + lo }
                    k *= 1 + ds
                }
                val y = luma(r, g, b); val add = up * c * 0.45f
                r = y + (r - y) * k + add; g = y + (g - y) * k + add; b = y + (b - y) * k + add
            }
        }
        if (low != null || high != null) {
            val y = luma(r, g, b).coerceIn(0f, 1f); val s = (1 - y) * (1 - y); val l = y * y
            r += (low?.get(0) ?: 0f) * s + (high?.get(0) ?: 0f) * l; g += (low?.get(1) ?: 0f) * s + (high?.get(1) ?: 0f) * l; b += (low?.get(2) ?: 0f) * s + (high?.get(2) ?: 0f) * l
        }
        r = r.coerceIn(0f, 1f); g = g.coerceIn(0f, 1f); b = b.coerceIn(0f, 1f)
        if (inner != null && first != null) {
            fun row(i: Int) = (first[i * 5] * r + first[i * 5 + 1] * g + first[i * 5 + 2] * b + first[i * 5 + 4]).coerceIn(0f, 1f)
            inner.apply(row(0), row(1), row(2), out); out[0] = r + (out[0] - r) * amount; out[1] = g + (out[1] - g) * amount; out[2] = b + (out[2] - b) * amount
        } else if (filter == null) { out[0] = r; out[1] = g; out[2] = b } else for (i in 0..2) out[i] = (filter[i * 5] * r + filter[i * 5 + 1] * g + filter[i * 5 + 2] * b + filter[i * 5 + 3] + filter[i * 5 + 4]).coerceIn(0f, 1f)
    }

    /** RGBA de 0 a 1; el rojo es el que cambia más deprisa, luego el verde y luego el azul (el orden de CIColorCube). */
    val table: FloatArray by lazy {
        val n = SIDE; val out = FloatArray(n * n * n * 4); val c = FloatArray(3); var at = 0
        val line = List(3) { k -> FloatArray(n) { curve(it / (n - 1f), k) } }
        for (b in 0 until n) for (g in 0 until n) for (r in 0 until n) { mix(line[0][r], line[1][g], line[2][b], c); out[at++] = c[0]; out[at++] = c[1]; out[at++] = c[2]; out[at++] = 1f }
        out
    }

    /** Lo mismo que hace Core Image con la tabla. */
    fun look(r: Float, g: Float, b: Float, out: FloatArray) {
        val m = SIDE - 1; val fr = r * m; val fg = g * m; val fb = b * m
        val r0 = fr.toInt().coerceIn(0, m - 1); val g0 = fg.toInt().coerceIn(0, m - 1); val b0 = fb.toInt().coerceIn(0, m - 1); val x = fr - r0; val y = fg - g0; val z = fb - b0
        val t = table; val i = ((b0 * SIDE + g0) * SIDE + r0) * 4; val dg = SIDE * 4; val db = SIDE * dg
        for (k in 0..2) { val p = i + k
            val a = (t[p] * (1 - x) + t[p + 4] * x) * (1 - y) + (t[p + dg] * (1 - x) + t[p + dg + 4] * x) * y
            val c = (t[p + db] * (1 - x) + t[p + db + 4] * x) * (1 - y) + (t[p + db + dg] * (1 - x) + t[p + db + dg + 4] * x) * y
            out[k] = a * (1 - z) + c * z }
    }

    companion object {
        const val SIDE = 64

        /**
         * Null si no hace falta: con la matriz basta. Un filtro encima de otros ajustes sí la lleva: así siempre actúa sobre colores ya
         * recortados, y tocar luego una curva o las sombras no cambia de golpe cómo se ve el filtro.
         */
        fun of(e0: PhotoEdit): ToneMap? {
            val e = e0.clamped()
            // Las curvas de un filtro no caben en la matriz.
            val f = e.filter?.let(PhotoFilters::byId)?.takeIf { e.amount > 0f }
            if (f != null && f.tone != PhotoTone()) return ToneMap(e.tone, null, f, e.amount)
            val over = e.filter != null && e.amount > 0f && !PhotoColor.matrix(e.copy(filter = null)).contentEquals(PhotoColor.identity)
            if (!over && e.tone.copy(tint = 0f) == PhotoTone()) return null
            return ToneMap(e.tone, e.filter?.let(PhotoFilters::byId)?.let { PhotoColor.mix(PhotoColor.identity, it.matrix, e.amount) })
        }

        /** Negros y blancos mueven los extremos; sombras y altas luces, los cuartos. El medio no se mueve y nunca se da la vuelta. */
        private fun lights(t: PhotoTone): ToneCurve? {
            if (t.highlights == 0f && t.shadows == 0f && t.whites == 0f && t.blacks == 0f) return null
            val y0 = maxOf(0f, t.blacks) * 0.12f; val y1 = 1 + minOf(0f, t.whites) * 0.12f
            val x0 = maxOf(0f, -t.blacks) * 0.12f; val x1 = 1 - maxOf(0f, t.whites) * 0.12f
            return ToneCurve(listOf(CurvePoint(x0, y0), CurvePoint(0.25f, maxOf(y0 + 0.02f, 0.25f + 0.14f * t.shadows)), CurvePoint(0.5f, 0.5f), CurvePoint(0.75f, minOf(y1 - 0.02f, 0.75f + 0.14f * t.highlights)), CurvePoint(x1, y1)))
        }

        fun luma(r: Float, g: Float, b: Float) = 0.2126f * r + 0.7152f * g + 0.0722f * b
        private fun hue(r: Float, g: Float, b: Float, hi: Float, c: Float): Float = (when (hi) { r -> (g - b) / c; g -> 2 + (b - r) / c; else -> 4 + (r - g) / c } * 60).let { if (it < 0) it + 360 else if (it >= 360) it - 360 else it }
        /** Color puro de la rueda, canal a canal, de 0 a 1. */
        fun of(hue: Float, channel: Int): Float { val h = (((hue - channel * 120) % 360) + 360) % 360; return (if (h <= 180) 2 - h / 60 else h / 60 - 4).coerceIn(0f, 1f) }
        /** Lo que suma un tinte en cada canal, sin aclarar ni oscurecer. */
        private fun pure(t: ToneTint): FloatArray? { if (t.amount == 0f) return null; val c = FloatArray(3) { of(t.hue, it) }; val y = luma(c[0], c[1], c[2]); return FloatArray(3) { (c[it] - y) * t.amount * 0.35f } }
    }
}
