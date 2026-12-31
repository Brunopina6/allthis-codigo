package com.allthis.ios.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlin.io.encoding.Base64
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// Editor de fotos, bloque 2d: lo que el iPhone encuentra solo en la foto (el sujeto o las personas). Se guarda en el proyecto: la foto
// se ve igual al reabrirla, sin volver a buscar, y la vista previa y la exportación usan lo mismo.

/** Cuánto pertenece cada cuadro a lo encontrado. [w] × [h] cuadros sobre la foto entera; [data], los valores (0 a 255) comprimidos. */
@Serializable
data class ZoneArea(val w: Int, val h: Int, val data: String) {
    /** Resumirlo recorre todo el texto: se hace una vez. */
    @Transient private var hash = 0
    override fun hashCode(): Int { if (hash == 0) hash = (data.hashCode() * 31 + w) * 31 + h; return hash }
    /** Null si el archivo está dañado: entonces no se aplica, pero tampoco se borra. */
    private val values: ByteArray? by lazy { if (w !in 1..SIDE || h !in 1..SIDE) null else unpack(data, w * h) }
    val readable: Boolean get() = values != null
    /** Los valores, de 0 a 255, sin dejarlos en la memoria. Null si está dañado. */
    internal fun levels(): ByteArray? = if (w !in 1..SIDE || h !in 1..SIDE) null else unpack(data, w * h)

    /** En un punto dado en partes del ancho y del alto de la foto. Fuera de ella, lo del borde. */
    fun at(x: Double, y: Double): Float { val d = values ?: return 0f; return smooth(x, y, w, h) { i, j -> (d[j * w + i].toInt() and 255) / 255f } }

    /** Lo mismo que [at] para una sola pasada: no deja los valores en la memoria. Null si está dañado. */
    internal fun sampler(): ((Double, Double) -> Float)? {
        val d = (if (w !in 1..SIDE || h !in 1..SIDE) null else unpack(data, w * h)) ?: return null
        return { x, y -> smooth(x, y, w, h) { i, j -> (d[j * w + i].toInt() and 255) / 255f } }
    }

    companion object {
        /** Lado mayor: en una foto de 8000 píxeles, un cuadro son 4. */
        const val SIDE = 2048
        /** Lo más que ocupa en el archivo; si el borde es tan irregular que no cabe, se guarda con la mitad de detalle. */
        const val ROOM = 1_500_000

        private inline fun smooth(x: Double, y: Double, w: Int, h: Int, v: (Int, Int) -> Float): Float {
            val px = (x * w - 0.5).coerceIn(0.0, w - 1.0); val py = (y * h - 0.5).coerceIn(0.0, h - 1.0); val x0 = px.toInt(); val y0 = py.toInt(); val x1 = min(x0 + 1, w - 1); val y1 = min(y0 + 1, h - 1)
            val fx = (px - x0).toFloat(); val fy = (py - y0).toFloat(); val a = v(x0, y0); val c = v(x0, y1)
            return (a + (v(x1, y0) - a) * fx) * (1 - fy) + (c + (v(x1, y1) - c) * fx) * fy
        }

        /** De los valores que da el sistema (0 a 1, [w] × [h], la primera fila arriba). Null si no hay nada seleccionado. */
        fun of(w: Int, h: Int, v: (Int, Int) -> Float): ZoneArea? {
            if (w < 1 || h < 1) return null
            var side = SIDE
            while (true) {
                val k = min(1.0, side / max(w, h).toDouble()); val tw = max(1, (w * k).roundToInt()); val th = max(1, (h * k).roundToInt()); val out = ByteArray(tw * th); var inside = 0
                for (y in 0 until th) for (x in 0 until tw) {
                    val s = if (k == 1.0) v(x, y) else smooth((x + 0.5) / tw, (y + 0.5) / th, w, h, v)
                    // Casi nada es nada, y casi todo es todo: ese temblor no se ve y ocupa mucho.
                    val b = if (s.isNaN()) 0 else (s.coerceIn(0f, 1f) * 255).roundToInt().let { if (it < 4) 0 else if (it > 251) 255 else it }
                    if (b >= 128) inside++; out[y * tw + x] = b.toByte()
                }
                if (inside < max(1, out.size / 5000)) return null
                val data = pack(out); if (data.length <= ROOM || side <= 256) return ZoneArea(tw, th, data); side = min(side, max(tw, th)) / 2
            }
        }

        /** Tramos: 0 y cuántos ceros; 1 y cuántos 255; de 2 en adelante, tantos menos uno valores sueltos. */
        internal fun pack(v: ByteArray): String {
            var out = ByteArray(v.size / 8 + 64); var n = 0
            fun add(b: Int) { if (n == out.size) out = out.copyOf(n * 2); out[n++] = b.toByte() }
            fun same(b: Byte) = b == 0.toByte() || b == (-1).toByte()
            var i = 0
            while (i < v.size) {
                var j = i + 1
                if (same(v[i])) { while (j < v.size && v[j] == v[i]) j++; add(if (v[i] == 0.toByte()) 0 else 1); var c = j - i; while (c > 127) { add(c and 127 or 128); c = c shr 7 }; add(c) }
                else { while (j < v.size && j - i < 254 && !same(v[j])) j++; add(j - i + 1); for (k in i until j) add(v[k].toInt()) }
                i = j
            }
            return Base64.encode(out, 0, n)
        }

        internal fun unpack(s: String, size: Int): ByteArray? {
            val b = runCatching { Base64.decode(s) }.getOrNull() ?: return null; val out = ByteArray(size); var i = 0; var n = 0
            while (i < b.size) {
                val t = b[i++].toInt() and 255
                if (t < 2) {
                    var c = 0L; var shift = 0
                    while (true) { if (i >= b.size || shift > 28) return null; val q = b[i++].toInt() and 255; c = c or ((q and 127).toLong() shl shift); shift += 7; if (q < 128) break }
                    if (c > size - n) return null; if (t == 1) out.fill(-1, n, n + c.toInt()); n += c.toInt()
                } else { val c = t - 1; if (c > size - n || c > b.size - i) return null; b.copyInto(out, n, i, i + c); n += c; i += c }
            }
            return out.takeIf { n == size }
        }
    }
}

/** Busca en la foto con lo que trae el propio iPhone (Vision). La foto no sale del teléfono. */
expect object PhotoFinder {
    /** Falso donde no existe: entonces no se ofrece. */
    val available: Boolean
    /** El sujeto que más destaca o, con [person], las personas. Tarda: fuera del hilo principal. Lo encontrado, o por qué no. */
    fun find(path: String, person: Boolean): Pair<ZoneArea?, String?>
    /** Lo que destaca, cada cosa por separado, o por qué no. Tarda más. [go]: falso cuando ya no hace falta. */
    fun things(path: String, go: () -> Boolean): Pair<PhotoThings?, String?>
    /** Las cuatro esquinas de una hoja, como en [PhotoSheet], o por qué no. Tarda igual. */
    fun sheet(path: String): Pair<List<Float>?, String?>
}
