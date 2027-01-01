package com.allthis.ios.data

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlin.concurrent.Volatile
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

// Editor de fotos, bloque 2d: el pincel de las zonas. Lo pintado son trazos anclados a la foto; aquí se convierten en una máscara de
// tamaño fijo, la misma para la vista previa y para la foto entera.

/** Un trazo. [points]: x, y, x, y… en diezmilésimas del ancho y del alto de la foto. */
@Serializable
data class ZoneStroke(val points: List<Int>, /** Radio, en partes del lado mayor. */ val size: Float, /** Borde suave, de 0 a 1. */ val soft: Float = 0.5f, val erase: Boolean = false) {
    /** Ya se ha mirado y vale; y su resumen, que recorre todos los puntos. Se calculan una vez: un trazo hecho no cambia. */
    @Transient private var fine = false
    @Transient private var hash = 0
    override fun hashCode(): Int { if (hash == 0) hash = ((points.hashCode() * 31 + size.hashCode()) * 31 + soft.hashCode()) * 31 + erase.hashCode(); return hash }

    /** El mismo si ya vale: los pasos del historial comparten sus trazos en vez de llevar cada uno su copia. */
    fun clamped(): ZoneStroke {
        if (fine || points.size % 2 == 0 && points.size <= MAX_POINTS * 2 && size in MIN..MAX && soft in 0f..1f && points.all { it in LOW..HIGH }) { fine = true; return this }
        return fixed()
    }
    private fun fixed() = ZoneStroke(points.take(points.size / 2 * 2).take(MAX_POINTS * 2).map { it.coerceIn(LOW, HIGH) }, if (size.isNaN()) 0.05f else size.coerceIn(MIN, MAX), if (soft.isNaN()) 0.5f else soft.coerceIn(0f, 1f), erase)
    val count get() = points.size / 2

    companion object {
        const val UNIT = 10_000; /** En las zonas de una foto, el más fino es [THIN]; al recortar hace falta uno para el pelo. */ const val MIN = 0.002f; const val THIN = 0.005f; const val MAX = 0.3f
        /** Puntos por trazo; al llegar, el dedo sigue en otro. */
        const val MAX_POINTS = 400
        /** Trazos por zona. */
        const val LIMIT = 200
        /** Hasta dónde se apunta fuera de la foto: de sobra para el pincel más grande, también en una panorámica. */
        const val LOW = -10 * UNIT; const val HIGH = 11 * UNIT
        fun at(x: Float, y: Float) = listOf((x * UNIT).roundToInt(), (y * UNIT).roundToInt())
    }
}

/** Pintar con el dedo: junta los puntos en trazos. Los sitios llegan en partes del ancho y del alto de la foto. */
class StrokeMaker(private val w: Int, private val h: Int, private val size: Float, private val soft: Float, private val erase: Boolean) {
    private val long = max(w, h).toFloat(); private val done = mutableListOf<ZoneStroke>(); private val points = mutableListOf<Int>(); private var lx = 0f; private var ly = 0f
    /** Lo pintado con este gesto. */
    val strokes: List<ZoneStroke> get() = done + listOfNotNull(points.takeIf { it.isNotEmpty() }?.let { ZoneStroke(it.toList(), size, soft, erase).clamped() })

    /** Falso si el dedo casi no se ha movido y no hace falta apuntarlo: entre punto y punto se une con una línea. */
    fun add(x: Float, y: Float): Boolean {
        if (points.isNotEmpty() && hypot((x - lx) * w, (y - ly) * h) / long < max(size / 5, 0.0015f)) return false
        if (points.size >= ZoneStroke.MAX_POINTS * 2) { val end = points.takeLast(2); done += strokes.last(); points.clear(); points += end }
        points += ZoneStroke.at(x, y); lx = x; ly = y; return true
    }
}

/** Cuánto hay pintado en cada sitio, de 0 a 1. */
class BrushMask private constructor(val w: Int, val h: Int, private val v: FloatArray) {
    /** En un punto dado en partes del lado mayor, desde la esquina. Fuera de la foto, lo del borde. */
    fun at(u: Double, t: Double): Float {
        val x = (u * SIDE - 0.5).coerceIn(0.0, w - 1.0); val y = (t * SIDE - 0.5).coerceIn(0.0, h - 1.0); val x0 = min(x.toInt(), max(0, w - 2)); val y0 = min(y.toInt(), max(0, h - 2)); val x1 = min(x0 + 1, w - 1); val y1 = min(y0 + 1, h - 1)
        val fx = (x - x0).toFloat(); val fy = (y - y0).toFloat(); val a = v[y0 * w + x0]; val b = v[y0 * w + x1]; val c = v[y1 * w + x0]; val d = v[y1 * w + x1]
        return (a + (b - a) * fx) * (1 - fy) + (c + (d - c) * fx) * fy
    }

    companion object {
        /** Lado mayor de la máscara: unos 4 MB como mucho. En una foto de 8000 píxeles, un cuadro son 8. */
        const val SIDE = 1024
        private const val U = 10_000f

        private class Kept(val strokes: List<ZoneStroke>, val mask: BrushMask) { fun fits(w: Int, h: Int, l: List<ZoneStroke>) = mask.w == w && mask.h == h && strokes.size <= l.size && l.subList(0, strokes.size) == strokes }
        /** Lo lejos que queda cada cuadro (al cuadrado) de la línea de un trazo, en la caja [l], [t], [e], [f]. */
        internal class Near(val w: Int, val h: Int, val size: Float, val points: List<Int>, val l: Int, val t: Int, val e: Int, val f: Int, val v: FloatArray)
        /** Las últimas, la más reciente delante: los trazos ya terminados no se vuelven a calcular. Listas nuevas cada vez, así que se pueden leer desde otro hilo. */
        @Volatile private var recent: List<Kept> = emptyList()
        /** Lo que hay debajo del último trazo, en las dos últimas veces. Aparte: junto con las otras, varios pinceles se echarían unos a otros. */
        @Volatile private var under: List<Kept> = emptyList()
        /** Lo mismo con el trazo que se está pintando: de un punto a otro solo se añade el tramo nuevo. */
        @Volatile private var line: Near? = null

        /** Editores abiertos (dos mientras uno sale y otro entra). Sin ninguno, no se guarda nada: son varios megas. */
        @Volatile private var editors = 0
        fun opened() { editors++ }
        fun closed() { editors--; tidy() }
        /** Tras cada dibujo: las miniaturas y los lotes también pintan, sin editor. */
        fun tidy() { if (editors <= 0) forget() }
        internal val kept get() = recent.size + under.size + if (line == null) 0 else 1
        fun forget() { recent = emptyList(); under = emptyList(); line = null; CloneMask.forget() }

        /** Un gesto muy largo se apunta en varios trazos seguidos ([StrokeMaker]); aquí vuelve a ser uno, para que la unión no pinte doble. */
        internal fun joined(l: List<ZoneStroke>): List<ZoneStroke> {
            fun follows(a: ZoneStroke, b: ZoneStroke) = a.count == ZoneStroke.MAX_POINTS && b.count > 0 && a.size == b.size && a.soft == b.soft && a.erase == b.erase && a.points.takeLast(2) == b.points.take(2)
            if ((1 until l.size).none { follows(l[it - 1], l[it]) }) return l
            val out = mutableListOf<ZoneStroke>(); var from = 0
            for (i in 1..l.size) if (i == l.size || !follows(l[i - 1], l[i])) { out += if (i - from == 1) l[from] else l[from].copy(points = l[from].points + l.subList(from + 1, i).flatMap { it.points.drop(2) }); from = i }
            return out
        }

        internal fun near(s: ZoneStroke, w: Int, h: Int, had: Near?): Near {
            val n = s.count; val r = s.size * SIDE; val px = FloatArray(n) { s.points[it * 2] / U * w }; val py = FloatArray(n) { s.points[it * 2 + 1] / U * h }
            val l = floor(px.min() - r - 1).toInt().coerceIn(0, w); val e = (ceil(px.max() + r + 1).toInt() + 1).coerceIn(l, w); val t = floor(py.min() - r - 1).toInt().coerceIn(0, h); val f = (ceil(py.max() + r + 1).toInt() + 1).coerceIn(t, h)
            val bw = e - l; val v = FloatArray(bw * (f - t)) { Float.MAX_VALUE }
            val old = had?.takeIf { it.w == w && it.h == h && it.size == s.size && it.points.size <= s.points.size && s.points.subList(0, it.points.size) == it.points }
            if (old != null) for (y in old.t until old.f) old.v.copyInto(v, (y - t) * bw + old.l - l, (y - old.t) * (old.e - old.l), (y - old.t + 1) * (old.e - old.l))
            // Un trazo que pasa dos veces por el mismo sitio no pinta doble: vale la distancia más corta a su línea.
            for (i in (if (old == null) 0 else old.points.size / 2 - 1) until max(1, n - 1)) {
                val ax = px[i]; val ay = py[i]; val j = min(i + 1, n - 1); val dx = px[j] - ax; val dy = py[j] - ay; val len = dx * dx + dy * dy
                val x0 = floor(min(ax, px[j]) - r - 1).toInt().coerceIn(l, e); val x1 = (ceil(max(ax, px[j]) + r + 1).toInt() + 1).coerceIn(x0, e); val y0 = floor(min(ay, py[j]) - r - 1).toInt().coerceIn(t, f); val y1 = (ceil(max(ay, py[j]) + r + 1).toInt() + 1).coerceIn(y0, f)
                for (y in y0 until y1) for (x in x0 until x1) { val qx = x + 0.5f - ax; val qy = y + 0.5f - ay; val k = if (len == 0f) 0f else ((qx * dx + qy * dy) / len).coerceIn(0f, 1f); val gx = qx - k * dx; val gy = qy - k * dy; val d = gx * gx + gy * gy; val at = (y - t) * bw + x - l; if (d < v[at]) v[at] = d }
            }
            return Near(w, h, s.size, s.points, l, t, e, f, v)
        }

        /** [out]: los cuadros de la máscara, o solo los del trozo que empieza en [l], [t] y mide [w] × [h]. */
        internal fun paint(out: FloatArray, s: ZoneStroke, m: Near, l: Int = 0, t: Int = 0, w: Int = m.w, h: Int = m.h) {
            val r = s.size * SIDE; val edge = max(1f, s.soft * r)
            for (y in max(m.t, t) until min(m.f, t + h)) for (x in max(m.l, l) until min(m.e, l + w)) {
                val d = m.v[(y - m.t) * (m.e - m.l) + x - m.l]; if (d == Float.MAX_VALUE) continue
                val q = ((r + 0.5f - sqrt(d)) / edge).coerceIn(0f, 1f); if (q == 0f) continue
                val k = q * q * (3 - 2 * q); val at = (y - t) * w + x - l; out[at] = if (s.erase) out[at] * (1 - k) else out[at] + (1 - out[at]) * k
            }
        }

        /** [brushes]: los pinceles que se dibujan juntos; se guarda el de cada uno y uno más. */
        fun of(strokes: List<ZoneStroke>, srcW: Int, srcH: Int, brushes: Int = 1): BrushMask {
            val long = max(srcW, srcH).toFloat(); val w = max(1, (srcW / long * SIDE).roundToInt()); val h = max(1, (srcH / long * SIDE).roundToInt()); val all = joined(strokes.filter { it.count > 0 }); val n = all.size
            val best = (recent + under).filter { it.fits(w, h, all) }.maxByOrNull { it.strokes.size }; val from = best?.strokes?.size ?: 0; val full: Kept
            if (best != null && from == n) full = best
            else {
                val buf = best?.mask?.v?.copyOf() ?: FloatArray(w * h); var base = best
                for (i in from until n) {
                    val last = i == n - 1; if (last && i > from) base = Kept(all.subList(0, i).toList(), BrushMask(w, h, buf.copyOf()))
                    val m = near(all[i], w, h, if (last) line else null); if (last) line = m; paint(buf, all[i], m)
                }
                full = Kept(all.toList(), BrushMask(w, h, buf)); if (base != null) under = (listOf(base) + under.filter { it !== base }).take(2)
            }
            // El mismo trazo a medias, con menos puntos, ya no sirve.
            fun stale(k: Kept) = n > 0 && k.strokes.size == n && k.fits(w, h, k.strokes) && k.strokes.subList(0, n - 1) == all.subList(0, n - 1) && k.strokes[n - 1].points.let { it.size < all[n - 1].points.size && all[n - 1].points.subList(0, it.size) == it }
            recent = (listOf(full) + recent.filter { it !== full && !stale(it) }).take(brushes + 1)
            return full.mask
        }
    }
}

/** El historial en el archivo: cada trazo y cada selección se escriben una sola vez y los pasos dicen cuáles llevan. Sin esto, 100 pasos lo repetirían 100 veces. */
@Serializable
private data class SavedHistory(val states: List<PhotoEdit> = listOf(PhotoEdit()), val at: Int = 0, val strokes: List<ZoneStroke> = emptyList(), val areas: List<ZoneArea> = emptyList())

internal object HistorySerializer : KSerializer<EditHistory> {
    override val descriptor: SerialDescriptor get() = SavedHistory.serializer().descriptor
    override fun serialize(encoder: Encoder, value: EditHistory) {
        val seen = linkedMapOf<ZoneStroke, Int>(); val areas = linkedMapOf<ZoneArea, Int>()
        fun marks(l: List<ZoneStroke>) = l.map { s -> seen.getOrPut(s) { seen.size } }
        val states = value.states.map { e -> if (e.clones.isEmpty()) e else e.copy(clones = e.clones.map { it.copy(strokes = emptyList(), marks = marks(it.strokes)) }) }.map { e -> if (e.zones.all { it.strokes.isEmpty() && it.area == null }) e else e.copy(zones = e.zones.map { z -> z.copy(strokes = emptyList(), marks = marks(z.strokes), area = null, areaAt = z.area?.let { a -> areas.getOrPut(a) { areas.size } } ?: -1) }) }
        encoder.encodeSerializableValue(SavedHistory.serializer(), SavedHistory(states, value.at, seen.keys.toList(), areas.keys.toList()))
    }
    override fun deserialize(decoder: Decoder): EditHistory {
        val s = decoder.decodeSerializableValue(SavedHistory.serializer()); val strokes = s.strokes.map { it.clamped() }
        return EditHistory(s.states.map { e -> if (e.clones.isEmpty()) e else e.copy(clones = e.clones.map { it.copy(strokes = it.strokes + it.marks.mapNotNull(strokes::getOrNull), marks = emptyList()) }) }.map { e -> if (e.zones.all { it.marks.isEmpty() && it.areaAt < 0 }) e else e.copy(zones = e.zones.map { z -> z.copy(strokes = z.strokes + z.marks.mapNotNull(strokes::getOrNull), marks = emptyList(), area = z.area ?: s.areas.getOrNull(z.areaAt), areaAt = -1) }) }, s.at)
    }
}
