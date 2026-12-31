package com.allthis.ios.data

import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

// Bloque 4j: ecualizador. Cinco bandas para lo que suena en un trozo, en un vídeo de encima o en un audio, con el mismo filtro para escucharlo y para exportarlo.

/** Una banda: por debajo de [hz], alrededor o por encima, según [kind]. */
enum class ToneBand(val label: String, val hz: Double, internal val kind: Kind) {
    LOW("Graves", 110.0, Kind.UNDER), WARM("Medios graves", 300.0, Kind.ROUND), MID("Medios", 1000.0, Kind.ROUND), CLEAR("Medios agudos", 3300.0, Kind.ROUND), HIGH("Agudos", 8000.0, Kind.OVER);
    internal enum class Kind { UNDER, ROUND, OVER }
}

/** Cuánto sube o baja cada banda, en dB. */
@Serializable
data class VideoEq(val low: Float = 0f, val warm: Float = 0f, val mid: Float = 0f, val clear: Float = 0f, val high: Float = 0f) {
    operator fun get(b: ToneBand): Float = when (b) { ToneBand.LOW -> low; ToneBand.WARM -> warm; ToneBand.MID -> mid; ToneBand.CLEAR -> clear; ToneBand.HIGH -> high }
    fun with(b: ToneBand, db: Float): VideoEq = when (b) { ToneBand.LOW -> copy(low = db); ToneBand.WARM -> copy(warm = db); ToneBand.MID -> copy(mid = db); ToneBand.CLEAR -> copy(clear = db); ToneBand.HIGH -> copy(high = db) }
    val flat: Boolean get() = ToneBand.entries.all { this[it] == 0f }
    /** Dentro de lo permitido; null si no cambia nada. */
    fun tidy(): VideoEq? = ToneBand.entries.fold(this) { t, b -> t.with(b, t[b].let { if (it.isNaN()) 0f else it.coerceIn(-MOST, MOST) }) }.takeIf { !it.flat }

    companion object {
        const val MOST = 12f
        /** Los que ya vienen hechos. */
        val ready: List<Pair<String, VideoEq>> = listOf(
            "Sin cambios" to VideoEq(), "Voz clara" to VideoEq(-6f, -2f, 1f, 4f, 2f), "Más graves" to VideoEq(6f, 2f, 0f, 0f, 0f), "Más agudos" to VideoEq(0f, 0f, 0f, 2f, 6f),
            "Menos retumbe" to VideoEq(-12f, -3f, 0f, 0f, 0f), "Suave" to VideoEq(2f, 1f, 0f, -3f, -6f), "Teléfono" to VideoEq(-12f, -8f, 5f, 2f, -12f),
        )
    }
}

/**
 * El filtro de [tone] para un sonido de [rate] muestras por segundo y [channels] canales. Cinco filtros de segundo orden, uno detrás de otro, con las fórmulas de
 * «Audio EQ Cookbook» de Robert Bristow-Johnson. No reserva memoria al filtrar: iOS lo llama desde el hilo del sonido.
 */
class ToneFilter(rate: Double, private val channels: Int, tone: VideoEq) {
    private val n = ToneBand.entries.count { tone[it] != 0f }
    /** b0, b1, b2, a1 y a2 de cada uno. */
    private val k = DoubleArray(n * 5)
    private val z = DoubleArray(n * 2 * channels)
    init { var i = 0; for (b in ToneBand.entries) if (tone[b] != 0f) { shape(b, tone[b].toDouble(), rate).copyInto(k, i); i += 5 } }

    /** Lo siguiente del canal [ch]. */
    fun next(ch: Int, x: Float): Float {
        var v = if (x.isFinite()) x.toDouble() else 0.0 /* un archivo dañado no estropea lo que sigue */; var i = 0; var s = ch * n * 2; val end = n * 5
        while (i < end) { val o = k[i] * v + z[s]; z[s] = k[i + 1] * v - k[i + 3] * o + z[s + 1]; z[s + 1] = k[i + 2] * v - k[i + 4] * o; v = o; i += 5; s += 2 }
        return soft(v).toFloat()
    }
    /** Como recién hecho: lo que viene no sigue a lo de antes. */
    fun clear() = z.fill(0.0)
    /** Al acabar un tramo: un resto que ya no se oye y que haría más lentas las cuentas. */
    fun rest() { for (i in z.indices) if (abs(z[i]) < 1e-15) z[i] = 0.0 }

    companion object {
        /** Hasta aquí no se toca nada. */
        private const val KNEE = 0.9
        /** Subir una banda puede pasarse de lo que cabe: en vez de cortarlo en seco, se aprieta. Empieza un poco antes del tope, así que los picos muy altos (más del 90 %) también cambian algo. */
        internal fun soft(v: Double): Double { val a = abs(v); if (a <= KNEE) return v; val r = KNEE + (1 - KNEE) * tanh((a - KNEE) / (1 - KNEE)); return if (v < 0) -r else r }

        private fun shape(b: ToneBand, db: Double, rate: Double): DoubleArray {
            // Un sonido con pocas muestras por segundo no llega a los agudos: la banda se queda en lo más alto que tiene.
            val w = 2 * PI * min(b.hz, rate * 0.45) / rate; val c = cos(w); val a = 10.0.pow(db / 40)
            val r = when (b.kind) {
                ToneBand.Kind.ROUND -> { val q = sin(w) / 2 /* de una octava y media de ancho */ * 1.1; doubleArrayOf(1 + q * a, -2 * c, 1 - q * a, 1 + q / a, -2 * c, 1 - q / a) }
                ToneBand.Kind.UNDER -> { val q = sin(w) / 2 * sqrt(2.0); val s = 2 * sqrt(a) * q; doubleArrayOf(a * (a + 1 - (a - 1) * c + s), 2 * a * (a - 1 - (a + 1) * c), a * (a + 1 - (a - 1) * c - s), a + 1 + (a - 1) * c + s, -2 * (a - 1 + (a + 1) * c), a + 1 + (a - 1) * c - s) }
                ToneBand.Kind.OVER -> { val q = sin(w) / 2 * sqrt(2.0); val s = 2 * sqrt(a) * q; doubleArrayOf(a * (a + 1 + (a - 1) * c + s), -2 * a * (a - 1 + (a + 1) * c), a * (a + 1 + (a - 1) * c - s), a + 1 - (a - 1) * c + s, 2 * (a - 1 - (a + 1) * c), a + 1 - (a - 1) * c - s) }
            }
            return doubleArrayOf(r[0] / r[3], r[1] / r[3], r[2] / r[3], r[4] / r[3], r[5] / r[3])
        }
        /** Lo que cambia [tone] un tono de [hz], en dB. */
        fun gain(tone: VideoEq, hz: Double, rate: Double = 48_000.0): Double = ToneBand.entries.filter { tone[it] != 0f }.sumOf { b ->
            val h = shape(b, tone[b].toDouble(), rate); val w = 2 * PI * hz / rate
            fun size(x: Double, y: Double, z: Double) = (x + y * cos(w) + z * cos(2 * w)).pow(2) + (y * sin(w) + z * sin(2 * w)).pow(2)
            10 * log10(max(size(h[0], h[1], h[2]), 1e-12) / size(1.0, h[3], h[4])) }
    }
}

/**
 * El tono de una pista, donde suenan varias cosas seguidas y cada una lleva el suyo. Los tramos no se pisan. Lo que sigue con el mismo tono, como un trozo dividido, es un solo tramo: el filtro
 * no vuelve a empezar. Donde cambia, el de antes sigue unos instantes mientras entra el nuevo: pasar de golpe de uno a otro deja un chasquido.
 */
class ToneLine(spans: List<Span>) {
    class Span(val from: Long, val to: Long, val tone: VideoEq)
    /** Entre [from] y [to] suena el filtro [new], o se pasa a él desde [old]; -1 es sin filtro. */
    private class Piece(val from: Long, val to: Long, val old: Int, val new: Int)
    private val runs = mutableListOf<Span>().also { l -> for (s in spans.sortedBy { it.from }) { if (s.to <= s.from) continue; val p = l.lastOrNull()
        // Un hueco que no da para salir y volver a entrar no cuenta.
        if (p != null && s.from - p.to < BLEND) { l.removeAt(l.lastIndex); if (p.tone == s.tone) l += Span(p.from, s.to, p.tone) else { l += Span(p.from, s.from, p.tone); l += s } } else l += s } }
    private val pieces = runs.flatMapIndexed { i, s -> val mid = s.from + min(BLEND, (s.to - s.from) / 2); val next = runs.getOrNull(i + 1)
        listOfNotNull(Piece(s.from, mid, if (i > 0 && runs[i - 1].to == s.from) i - 1 else -1, i), Piece(mid, s.to, i, i), if (next?.from == s.to) null else Piece(s.to, s.to + BLEND, i, -1)) }
    /** Dónde deja de sonar lo último que lleva tono. */
    val end: Long get() = runs.lastOrNull()?.to ?: 0
    private var made: List<ToneFilter> = emptyList()
    // Lo que se está pasando ahora.
    private var old: ToneFilter? = null; private var new: ToneFilter? = null; private var part = 0.0; private var grow = 0.0

    /** Antes de empezar, cuando se sabe cómo es el sonido. */
    fun ready(rate: Double, channels: Int) { made = runs.map { ToneFilter(rate, channels, it.tone) } }
    fun clear() { for (i in made.indices) made[i].clear() }
    /** [n] muestras desde el segundo [at], a [step] segundos una de otra. [each]: hay que pasar por [next] las que van de una a otra, sin contar la última; las demás se dejan como están. */
    inline fun over(at: Double, step: Double, n: Int, each: (Int, Int) -> Unit) {
        for (i in 0 until size) { val a = first(i, at, step).coerceIn(0, n); val b = last(i, at, step).coerceIn(0, n); if (b > a) { open(i, at, step); each(a, b); shut() } }
    }
    /** La muestra [k] del canal [ch], que vale [x]. Las de un canal, por orden. */
    fun next(ch: Int, k: Int, x: Float): Float {
        val o = old; val n = new; if (o === n) return if (n == null) x else n.next(ch, x)
        val a = if (o == null) x else o.next(ch, x); val b = if (n == null) x else n.next(ch, x); return a + (b - a) * (part + grow * k).coerceIn(0.0, 1.0).toFloat()
    }
    @PublishedApi internal val size: Int get() = if (made.isEmpty()) 0 else pieces.size
    @PublishedApi internal fun open(i: Int, at: Double, step: Double) { val p = pieces[i]; old = if (p.old < 0) null else made[p.old]; new = if (p.new < 0) null else made[p.new]; val long = (p.to - p.from).toDouble() / VideoTime.SECOND; part = (at - p.from.toDouble() / VideoTime.SECOND) / long; grow = step / long }
    @PublishedApi internal fun shut() { old?.rest(); new?.rest() }
    @PublishedApi internal fun first(i: Int, at: Double, step: Double) = index(pieces[i].from, at, step)
    @PublishedApi internal fun last(i: Int, at: Double, step: Double) = index(pieces[i].to, at, step)
    // Una centésima de muestra de más es redondeo.
    private fun index(t: Long, at: Double, step: Double): Int = ceil((t / VideoTime.SECOND.toDouble() - at) / step - 0.01).coerceIn(-1.0, 1e9).toInt()
    private companion object { /** Una centésima: no se nota que tarda, y no suena a corte. */ const val BLEND = VideoTime.SECOND / 100 }
}
