package com.allthis.ios.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

// Fotomontaje, bloque M1: recortar una foto puesta en un diseño, encima de otra foto o de un vídeo. La foto no se toca: lo que se ve de
// ella es una máscara aparte, así que siempre se puede volver a abrir, corregir o quitar.

/** Las máscaras guardadas en la carpeta de cada proyecto. Una no se cambia nunca: corregir un recorte escribe otra, y deshacer encuentra la anterior. */
object PhotoCuts {
    const val PREFIX = "corte-"
    private const val EXT = ".txt"
    private const val MOST = 4_000_000L
    private val json = Json { ignoreUnknownKeys = true }
    /** Un archivo del proyecto no puede apuntar fuera de su carpeta. */
    fun safe(f: String) = f.startsWith(PREFIX) && f.endsWith(EXT) && f.removeSuffix(EXT).all { it.isLetterOrDigit() || it == '-' }

    /** Las escritas desde que se abrió AllThis: puede que aún no estén en ningún paso guardado, así que no se dan por sobrantes. */
    private val recent = MutableStateFlow(emptySet<String>())
    /** Se puede quitar de la carpeta si ningún paso la usa. */
    fun spare(f: String) = safe(f) && f !in recent.value

    /** [f] va a usarse en un proyecto, aunque aún no esté en ningún paso. */
    fun using(f: String) = recent.update { it + f }

    /** El nombre de la máscara ya escrita en [dir], o null si no cabe. */
    fun write(dir: String, a: ZoneArea, clean: Boolean = false): String? {
        val f = PREFIX + Store.now() + "-" + (1000..9999).random() + EXT; using(f)
        return f.takeIf { AppDisk.writeText("$dir/$f", json.encodeToString(CutFile.serializer(), CutFile(a.w, a.h, a.data, clean))) }
    }
    /** Null si no está o no se entiende. */
    fun read(path: String): ZoneArea? = load(path)?.area
    fun load(path: String): CutFile? = if ((AppDisk.size(path) ?: Long.MAX_VALUE) > MOST) null else AppDisk.readText(path)?.let { t -> runCatching { json.decodeFromString(CutFile.serializer(), t) }.getOrNull() }
}

/** Lo que hay en el archivo de un recorte. [clean]: el borde lleva los colores de dentro ([CutColor]). */
@Serializable
data class CutFile(val w: Int, val h: Int, val data: String, val clean: Boolean = false) { val area get() = ZoneArea(w, h, data) }

/** Una parte de la foto, en partes de su ancho y de su alto. */
@Serializable
data class CutBox(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    internal val sound get() = left >= 0 && top >= 0 && right <= 1 && bottom <= 1 && right > left && bottom > top
    companion object {
        val ALL = CutBox(0f, 0f, 1f, 1f)
        /** Donde hay algo de [a] a la vista. Null si no hay nada o está dañada. */
        fun of(a: ZoneArea): CutBox? {
            val v = a.levels() ?: return null; var l = a.w; var t = a.h; var r = -1; var b = -1
            for (y in 0 until a.h) for (x in 0 until a.w) if ((v[y * a.w + x].toInt() and 255) > 12) { if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; b = y }
            return if (r < 0) null else CutBox(l / a.w.toFloat(), t / a.h.toFloat(), (r + 1) / a.w.toFloat(), (b + 1) / a.h.toFloat())
        }
    }
}

/**
 * La foto con el recorte [file] (null: entera) y el marco ajustado a [b], lo que se ve de ella. Lo que queda no se mueve ni cambia de tamaño en
 * la página, aunque la foto esté girada, vuelta o acercada en su marco.
 */
fun DesignItem.cutTo(file: String?, b: CutBox): DesignItem {
    if (kind != DesignKind.IMAGE || empty) return this
    val (s, ox, oy) = crop(); val fw = fileW * s; val fh = fileH * s; val air = AIR * max(fw, fh)
    var l = (b.left - air / fw).coerceIn(0f, 1f); var r = (b.right + air / fw).coerceIn(l, 1f); var t = (b.top - air / fh).coerceIn(0f, 1f); var d = (b.bottom + air / fh).coerceIn(t, 1f)
    // El marco no puede ser mucho menor que la foto: más no se acerca.
    if (max(r - l, d - t) < LEAST) { if (r - l >= d - t) { l = ((l + r - LEAST) / 2).coerceIn(0f, 1 - LEAST); r = l + LEAST } else { t = ((t + d - LEAST) / 2).coerceIn(0f, 1 - LEAST); d = t + LEAST } }
    val bw = r - l; val bh = d - t; val nw = bw * fw; val nh = bh * fh
    if (minOf(nw, nh) < Designs.MIN_ITEM || max(nw, nh) > 20_000f) return copy(cut = file, shown = b.takeIf { file != null })
    val new = copy(cut = file, shown = b.takeIf { file != null }, shape = DesignShape.RECT, w = nw, h = nh)
    val (n0, px, dy) = new.reframed(this, ox + (l + r) / 2 * fw - w / 2, oy + (t + d) / 2 * fh - h / 2); val dx = if (mirror) -px else px; val a = rotation * PI / 180; val c = cos(a).toFloat(); val n = sin(a).toFloat()
    fun pan(from: Float, part: Float) = if (1 - part < 0.0001f) 0f else (2 * from / (1 - part) - 1).coerceIn(-1f, 1f)
    return n0.copy(x = x + c * dx - n * dy, y = y + n * dx + c * dy, zoom = (1 / max(bw, bh)).coerceIn(1f, 5f), panX = pan(l, bw), panY = pan(t, bh))
}
/** Aire alrededor de lo recortado, para que un borde suave no se corte. */
private const val AIR = 0.01f
private const val LEAST = 0.201f

/** Un paso del recorte: lo encontrado en la foto; encima, lo pintado y lo borrado; y al final, su borde. [clean]: el borde se pinta con los colores de dentro. */
data class CutStep(val base: ZoneArea? = null, val strokes: List<ZoneStroke> = emptyList(), val edge: CutEdge = CutEdge(), val clean: Boolean = false) { val blank get() = base == null && strokes.none { !it.erase } }

/** Cuánto se ve de cada punto de una foto de [w] × [h] con el paso [s]: la misma cuenta que en las zonas del editor de fotos. */
class CutMask(s: CutStep, private val w: Int, private val h: Int) {
    private val base = s.base; private val edge = s.edge; private val long = max(w, h).toDouble(); private val ax = w / long; private val ay = h / long
    private val ink = if (s.strokes.isEmpty()) null else BrushMask.of(s.strokes, w, h)
    /** Por donde ha pasado el dedo, lo encontrado deja sitio a lo pintado. */
    private val over = if (base == null || ink == null) null else if (s.strokes.none { it.erase }) ink else BrushMask.of(s.strokes.map { if (it.erase) it.copy(erase = false) else it }, w, h)
    /** Sin contar el cambio de borde, que necesita la máscara entera. */
    internal fun at(x: Double, y: Double): Float { val k = base?.at(x, y) ?: 0f; val p = (ink ?: return k).at(x * ax, y * ay); return if (over == null) p else k * (1 - over.at(x * ax, y * ay)) + p }

    /** En pequeño, para la pantalla: 0 no se ve y 255 se ve del todo. */
    fun alpha(tw: Int, th: Int): ByteArray = ByteArray(tw * th).also { o -> for (y in 0 until th) for (x in 0 until tw) o[y * tw + x] = (at((x + 0.5) / tw, (y + 0.5) / th).coerceIn(0f, 1f) * 255).roundToInt().toByte() }.let { if (edge.none) it else edge.on(it, tw, th) }

    /** Todo junto en una máscara; con [invert], lo contrario. Null si no queda nada a la vista. */
    fun bake(invert: Boolean = false): ZoneArea? = sized(max(BrushMask.SIDE, base?.let { max(it.w, it.h) } ?: 0)) { tw, th ->
        val v = if (edge.none) null else alpha(tw, th)
        ZoneArea.of(tw, th) { x, y -> (if (v == null) at((x + 0.5) / tw, (y + 0.5) / th) else (v[y * tw + x].toInt() and 255) / 255f).let { if (invert) 1 - it else it } }
    }

    /** Todo junto, más lo rodeado con el dedo ([CutLasso]) o, con [erase], sin ello. Null si no queda nada a la vista. */
    fun lasso(points: List<Float>, erase: Boolean): ZoneArea? = sized(ZoneArea.SIDE) { tw, th ->
        val c = CutLasso.cover(points, tw, th); val v = alpha(tw, th)
        ZoneArea.of(tw, th) { x, y -> val i = y * tw + x; val a = (v[i].toInt() and 255) / 255f; if (erase) a * (1 - c[i]) else a + (1 - a) * c[i] }
    }
    /** Con el lado mayor de [side], pero no más que la foto ni que lo que se guarda. */
    private fun sized(side: Int, make: (Int, Int) -> ZoneArea?): ZoneArea? { val s = side.coerceAtMost(ZoneArea.SIDE).coerceAtMost(max(BrushMask.SIDE, long.toInt())); return make((w / long * s).roundToInt().coerceAtLeast(1), (h / long * s).roundToInt().coerceAtLeast(1)) }
}
