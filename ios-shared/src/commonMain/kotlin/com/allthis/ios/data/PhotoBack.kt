package com.allthis.ios.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlin.coroutines.CoroutineContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

// Editor de fotos, bloque 2e: otra foto dentro de una zona, sobre todo de fondo. Se coloca sobre lo que se ve, ya recortado y girado:
// llena siempre el marco y no se mueve al recortar la foto de delante. El color y el filtro de toda la foto también le llegan.

/**
 * La copia [file] de la carpeta del proyecto, de [w] × [h]. [zoom], de 1 (llena el marco) a 5; [cx] y [cy], qué parte se ve si sobra, a lo ancho y a lo
 * alto de la foto ya puesta de pie. Se coloca en este orden: [turns] cuartos de vuelta a la derecha, espejo de lado ([flip]) y [straighten] grados a la derecha.
 */
@Serializable
data class ZonePhoto(val file: String, val w: Int, val h: Int, val zoom: Float = 1f, val cx: Float = 0.5f, val cy: Float = 0.5f, val turns: Int = 0, val flip: Boolean = false, val straighten: Float = 0f) {
    fun clamped(): ZonePhoto {
        fun ok(v: Float, lo: Float, hi: Float, or: Float) = if (v.isNaN()) or else v.coerceIn(lo, hi)
        return copy(zoom = ok(zoom, 1f, MAX, 1f), cx = ok(cx, 0f, 1f, 0.5f), cy = ok(cy, 0f, 1f, 0.5f), turns = ((turns % 4) + 4) % 4, straighten = ok(straighten, -45f, 45f, 0f).let { if (it in -0.01f..0.01f) 0f else it })
    }
    /** Un archivo del proyecto no puede apuntar fuera de su carpeta. */
    val safe: Boolean get() = w > 0 && h > 0 && file.startsWith(PREFIX) && file.substringAfterLast('.') in PhotoFormats.extensions && file.substringBeforeLast('.').all { it.isLetterOrDigit() || it == '-' }

    /** Girada, en espejo o enderezada: una AllThis anterior la enseñaría mal. */
    val posed: Boolean get() = turns != 0 || flip || straighten != 0f
    /** Un cuarto de vuelta en la pantalla. Lo que se ve sigue siendo la misma parte, hasta donde deja el marco. */
    fun turned(right: Boolean) = copy(turns = turns + (if (right != flip) 1 else -1), cx = if (right) 1 - cy else cy, cy = if (right) cx else 1 - cx).clamped()
    /** El espejo de lo que se ve. */
    fun mirrored() = copy(flip = !flip, straighten = -straighten, cx = 1 - cx).clamped()

    /** El hueco que tiene que llenar la foto, a lo ancho y a lo alto de ella, para un marco de [fw] × [fh]: enderezada, es mayor que el marco. */
    internal fun room(fw: Double, fh: Double): Pair<Double, Double> { val t = straighten * PI / 180; val c = cos(t); val s = abs(sin(t)); return fw * c + fh * s to fw * s + fh * c }
    /** Lo que mide la foto, contando en anchos y en altos de ese hueco ([ratio]: el ancho del marco entre su alto). De 1 no baja. */
    fun span(ratio: Float): Pair<Float, Float> { val (a, b) = room(ratio.toDouble(), 1.0); val r = (if (turns % 2 == 0) w.toFloat() / h else h.toFloat() / w) / (a / b).toFloat(); return max(1f, r) * zoom to max(1f, 1 / r) * zoom }
    /** Sigue al dedo, [dx] y [dy] en partes del marco, y cambia de tamaño sin mover lo que hay en el centro. */
    fun moved(dx: Float, dy: Float, by: Float, ratio: Float): ZonePhoto {
        val n = copy(zoom = zoom * by).clamped(); val (w0, h0) = span(ratio); val (w1, h1) = n.span(ratio)
        fun go(c: Float, d: Float, a: Float, b: Float) = if (b - 1 < 0.001f) c else ((((a - 1) * c + 0.5f) / a) * b - 0.5f - d) / (b - 1)
        // El dedo va por la pantalla; lo que sobra se cuenta a lo largo de la foto.
        val t = straighten * PI / 180; val (a, b) = room(ratio.toDouble(), 1.0); val x = dx * ratio; val u = ((x * cos(t) + dy * sin(t)) / a).toFloat(); val v = ((dy * cos(t) - x * sin(t)) / b).toFloat()
        return n.copy(cx = go(cx, u, w0, w1), cy = go(cy, v, h0, h1)).clamped()
    }

    companion object { const val PREFIX = "fondo-"; const val MAX = 5f }
}

/** Filas de una imagen ya dibujada a la medida del resultado (0xRRGGBB). */
interface PixelRows { fun row(y: Int, out: IntArray) }

/** Dónde va una foto de zona: sobre un resultado de [fullW] × [fullH], el trozo de [w] × [h] que empieza en [x], [y]. [path]: de dónde se lee, con sus medidas. */
data class PhotoUnder(val photo: ZonePhoto, val fullW: Int, val fullH: Int, val x: Int, val y: Int, val w: Int, val h: Int, val path: String = "", val srcW: Int = photo.w, val srcH: Int = photo.h) {
    fun window(x: Int, y: Int, w: Int, h: Int) = copy(x = this.x + x, y = this.y + y, w = w, h = h)
    /** Píxeles del resultado por cada uno de la foto. */
    val scale: Double get() = photo.clamped().let { p -> p.span(fullW.toFloat() / fullH).first * p.room(fullW.toDouble(), fullH.toDouble()).first / (if (p.turns % 2 == 0) srcW else srcH) }
    fun plan(of: RenderPlan): RenderPlan {
        val p = photo.clamped(); val k = scale; val (rw, rh) = p.room(fullW.toDouble(), fullH.toDouble()); val t = p.straighten * PI / 180; val cos = cos(t); val sin = sin(t); val even = p.turns % 2 == 0
        // Dónde queda el centro de la foto, desde el centro del marco y a lo largo de ella.
        val dx = ((if (even) srcW else srcH) * k - rw) * (0.5 - p.cx); val dy = ((if (even) srcH else srcW) * k - rh) * (0.5 - p.cy)
        // Los cuartos de vuelta, en números justos; después el espejo y al final los grados.
        val m = when (p.turns) { 0 -> listOf(1, 0, 0, 1); 1 -> listOf(0, 1, -1, 0); 2 -> listOf(-1, 0, 0, -1); else -> listOf(0, -1, 1, 0) }; val f = if (p.flip) -1 else 1
        val a = k * (cos * f * m[0] - sin * m[1]); val b = k * (sin * f * m[0] + cos * m[1]); val c = k * (cos * f * m[2] - sin * m[3]); val d = k * (sin * f * m[2] + cos * m[3])
        return RenderPlan(a, b, c, d, cos * dx - sin * dy + fullW / 2.0 - (a * srcW + c * srcH) / 2 - x, sin * dx + cos * dy + fullH / 2.0 - (b * srcW + d * srcH) / 2 - y, w, h, of.color, of.tone)
    }
}

/** Esta zona, con [f] en lugar de lo que hay en ella. Los ajustes que tuviera eran para lo de antes; entre una foto y otra, se quedan. */
fun PhotoZone.showing(f: ZonePhoto) = if (photo != null) copy(photo = f) else PhotoZone(kind, x, y, w, h, angle, soft, invert, strokes = strokes, area = area, photo = f)

/**
 * Hace [f] en el fondo de lo encontrado en la zona [n]: en esa misma si aún no tiene ajustes propios, en la del fondo si ya la hay, o en
 * una nueva. El resultado y la zona que queda elegida; null si no cabe otra.
 */
fun PhotoEdit.behind(n: Int, f: PhotoZone.() -> PhotoZone): Pair<PhotoEdit, Int>? {
    val z = zones[n]; val fresh = !z.changes || z.copy(strokes = emptyList(), area = null) == PhotoZone(z.kind, exposure = 0.5f)
    // Otra encima de la que ya hay no se notaría, o se sumaría.
    val back = zones.indexOfLast { it.invert && it.kind == z.kind && it.area == z.area }
    fun put(at: Int, q: PhotoZone) = zones.mapIndexed { i, o -> if (i == at) q else o }
    if (back >= 0) { val l = put(back, zones[back].f()); return if (fresh && z.strokes.isEmpty()) copy(zones = l.filterIndexed { i, _ -> i != n }) to (if (n < back) back - 1 else back) else copy(zones = l) to back }
    val q = PhotoZone(z.kind, area = z.area, strokes = z.strokes, invert = true).f()
    return if (fresh) copy(zones = put(n, q)) to n else if (zones.size < PhotoZone.LIMIT) copy(zones = zones + q) to zones.size else null
}

/** Dónde va la foto que se está trayendo: en una zona ([BackSpot]), en lugar de la foto entera ([GroundPlace]), encima de una foto ([LayerPlace]) o encima de un vídeo ([OverPlace]). */
sealed interface PhotoPlace

/** En lugar de la foto entera, debajo de las capas. La del proyecto no se toca: es una zona que la tapa, y se quita como las demás. */
data object GroundPlace : PhotoPlace {
    val FULL get() = "Caben ${PhotoZone.LIMIT} zonas, y la foto nueva es una. Quita alguna en «Zonas»."
    /** El resultado y el número de esa zona. Null si no cabe otra. Si ya había otra foto puesta, cambia esa y conserva sus ajustes. */
    fun put(e: PhotoEdit, f: ZonePhoto): Pair<PhotoEdit, Int>? {
        val at = e.zones.indexOfLast { it.ground }
        return if (at >= 0) e.copy(zones = e.zones.mapIndexed { i, z -> if (i == at) z.showing(f) else z }) to at else if (e.zones.size >= PhotoZone.LIMIT) null else e.copy(zones = e.zones + PhotoZone(ZoneKind.BRUSH, invert = true, photo = f)) to e.zones.size
    }
}

/** Como capa: en el marco de [spot], si sigue ahí, o en uno nuevo. */
data class LayerPlace(val spot: DesignSpot) : PhotoPlace {
    /** La foto, que mide [w] × [h], con [f] encima, y el número de esa capa. Null si no cabe otra. */
    fun put(e: PhotoEdit, f: ZonePhoto, w: Int, h: Int): Pair<PhotoEdit, Int>? {
        val p = PhotoLayers.of(e, w, h); val same = spot.id != null && p.holds(spot); if (!same && p.items.size >= PhotoLayers.LIMIT) return null
        val q = p.photo(DesignImage(f.file, f.w, f.h), spot); return e.copy(layers = q) to if (same) spot.id!! else q.items.last().id
    }
}

/**
 * En qué zona va la foto que se está trayendo: la [n], que ahora es [zone]; con [n] en -1, se ha quitado. [behind]: en el fondo de lo que
 * encontró esa zona. [seen]: en qué sitio estaba en cada paso por el que se ha pasado.
 */
data class BackSpot(val n: Int, val zone: PhotoZone, val behind: Boolean, private val seen: Map<List<PhotoZone>, Int> = emptyMap()) : PhotoPlace {
    constructor(e: PhotoEdit, n: Int, behind: Boolean) : this(n, e.zones[n], behind)

    /**
     * La misma zona después de un cambio de [from] a [to]. Se sigue paso a paso: mirando solo el resultado, una nueva igual pasaría por la
     * que se quitó. [back]: se ha deshecho o rehecho; un paso ya visto dice dónde estaba.
     */
    fun follow(from: List<PhotoZone>, to: List<PhotoZone>, back: Boolean = false): BackSpot {
        // Cuál sobra en [long]. El mismo paso puede cambiar otra: cuenta la que deja las demás más parecidas. Entre iguales, mejor la que no es esta.
        fun extra(long: List<PhotoZone>, short: List<PhotoZone>) = long.indices.minWithOrNull(compareBy<Int> { i ->
            long.filterIndexed { j, _ -> j != i }.zip(short).sumOf { (p, q) -> if (p == q) 0 else if (!p.twin(q)) 100 else if (p.invert != q.invert) 2 else 1 }
        }.thenBy { it == n }.thenByDescending { it }) ?: -1
        val was = seen + (from to n)
        val at = was[to]?.takeIf { back } ?: if (n < 0) -1 else when (to.size - from.size) {
            0 -> n
            1 -> if (extra(to, from) <= n) n + 1 else n
            -1 -> { val i = extra(from, to); if (i == n) -1 else if (i < n) n - 1 else n }
            else -> -1
        }
        val z = to.getOrNull(at)
        return if (z != null && z.twin(zone)) copy(n = at, zone = z, seen = was + (to to at)) else copy(n = -1, seen = was + (to to -1))
    }
    private fun PhotoZone.twin(o: PhotoZone) = kind == o.kind && area == o.area

    /** Si se salió sin guardar, puede haber cambiado de sitio. */
    private fun find(l: List<PhotoZone>) = if (n < 0 || l.getOrNull(n) == zone) n else l.indexOf(zone)

    /** Null si esa zona ya no está o no cabe otra. */
    fun put(e: PhotoEdit, f: ZonePhoto): Pair<PhotoEdit, Int>? {
        val at = find(e.zones); if (at < 0) return null
        return if (behind && !e.zones[at].invert) e.behind(at) { showing(f) } else e.copy(zones = e.zones.mapIndexed { i, z -> if (i == at) z.showing(f) else z }) to at
    }
}

/** Traer la foto de una zona o de una capa. Vive fuera de la pantalla: si la app se bloquea con el selector abierto, la foto elegida llega igual. */
internal object PhotoBacks {
    /** [adding]: el proyecto que espera una foto; [receiving]: ya elegida, se está trayendo. */
    data class State(val adding: String? = null, val receiving: Boolean = false, val messages: Map<String, String> = emptyMap())
    private fun gone(at: PhotoPlace) = if (at is LayerPlace) "Caben hasta ${PhotoLayers.LIMIT} capas en una foto. Quita alguna para añadir más." else if (at is GroundPlace) GroundPlace.FULL else if (at is OverPlace) "No se ha podido poner. Caben hasta ${VideoLayers.LIMIT} capas en un vídeo, y tiene que quedarle algún trozo." else "La zona donde iba la foto ha cambiado. Vuelve a elegirla."
    private val work = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    /** El editor abierto pone la foto él mismo, cuando no hay ningún dedo puesto; el sitio se pregunta entonces. Falso si ya no hay dónde; null si se ha cerrado antes. */
    private val editors = mutableMapOf<String, suspend (ZonePhoto, () -> PhotoPlace) -> Boolean?>()
    /** Dónde va la que se espera. Solo en el hilo de la interfaz. */
    private var target: PhotoPlace? = null

    fun attach(id: String, on: suspend (ZonePhoto, () -> PhotoPlace) -> Boolean?) { editors[id] = on }
    fun detach(id: String, on: suspend (ZonePhoto, () -> PhotoPlace) -> Boolean?) { if (editors[id] === on) editors.remove(id) }
    /** Las zonas de [id] pasan de [from] a [to]: la foto que se espera va con la suya. */
    fun follow(id: String, from: List<PhotoZone>, to: List<PhotoZone>, back: Boolean) { if (_state.value.adding == id && from != to) target = target.let { (it as? BackSpot)?.follow(from, to, back) ?: it } }
    fun say(id: String, text: String?) = _state.update { it.copy(messages = if (text == null) it.messages - id else it.messages + (id to text)) }

    /** El proyecto se va a borrar: lo que se estaba trayendo para él ya no hace falta. */
    fun forget(id: String) { say(id, null); if (_state.value.let { it.adding == id && it.receiving }) PhotoPicker.cancel() }

    fun pick(id: String, spot: PhotoPlace, ui: CoroutineContext) {
        if (_state.value.adding != null || PhotoShelf.state.value.receiving || DesignShelf.state.value.receiving) return say(id, "Ya se está trayendo otra foto. Espera a que termine.")
        say(id, null); target = spot
        PhotoPicker.pick(false, { _state.update { it.copy(adding = id, receiving = true) } }) { path, err ->
            _state.update { it.copy(adding = if (path == null) null else id, receiving = false) }
            if (path == null) say(id, err) else work.launch(ui) { settle(id, spot) { if (VideoProjects.mine(id)) VideoProjects.bringPhoto(id, path) else PhotoProjects.bringBack(id, path) }; PhotoExport.discard(path) }
        }
    }

    /** Pone encima una copia del logo [l] de «Mi estilo». */
    fun logo(id: String, l: DesignImage, ui: CoroutineContext, spot: PhotoPlace = LayerPlace(DesignSpot(null, null, logo = true))) {
        if (_state.value.adding != null) return say(id, "Ya se está trayendo otra foto. Espera a que termine.")
        say(id, null); target = spot; _state.update { it.copy(adding = id, receiving = false) }
        work.launch(ui) { settle(id, spot) { if (VideoProjects.mine(id)) VideoProjects.addLogo(id, l) else PhotoProjects.addLogo(id, l) } }
    }

    /** Pone encima una copia del recorte [c]. [spot]: con ese recorte dentro ([DesignSpot.paste]). */
    fun paste(id: String, c: CutClip.Clip, ui: CoroutineContext, spot: PhotoPlace = LayerPlace(DesignSpot(null, null, paste = c.item))) {
        if (_state.value.adding != null) return say(id, "Ya se está trayendo otra foto. Espera a que termine.")
        say(id, null); target = spot; _state.update { it.copy(adding = id, receiving = false) }
        work.launch(ui) { settle(id, spot) { if (VideoProjects.mine(id)) VideoProjects.addCut(id, c) else PhotoProjects.addCut(id, c) } }
    }

    private suspend fun settle(id: String, spot: PhotoPlace, bring: () -> Result<ZonePhoto>) {
        val r = try { PhotoRenders.one { bring() } } catch (e: Exception) { Result.failure(IllegalStateException("No se ha podido abrir esa foto.")) }
        val f = r.getOrNull(); var problem = r.exceptionOrNull()?.let { it.message ?: "No se ha podido abrir esa foto." }
        if (f != null) {
            var put: Boolean? = null; while (put == null) { val editor = editors[id] ?: break; put = editor(f) { target ?: spot } }
            problem = if (put == null) place(id, f, target ?: spot) else gone(spot).takeIf { put == false }
            if (problem != null) { if (VideoProjects.mine(id)) VideoProjects.dropPhoto(id, f) else PhotoProjects.dropBack(id, f) }
            else if (spot !is BackSpot && spot !is GroundPlace && f.file.endsWith(".tif")) problem = "Si ese TIFF tiene partes transparentes, salen en blanco. Para conservarlas, usa un PNG."
        }
        _state.update { it.copy(adding = null) }; if (problem != null) say(id, problem)
    }

    /** Con el editor ya cerrado, se pone en el proyecto guardado. */
    private fun place(id: String, f: ZonePhoto, spot: PhotoPlace): String? {
        if (spot is OverPlace) return VideoProjects.placePhoto(id, f, spot, gone(spot))
        val (entry, unsaved) = PhotoProjects.open(id); val p = entry.project ?: return entry.problem; if (entry.problem != null) return entry.problem
        if (unsaved != null) return unsaved
        val e = when (spot) { is BackSpot -> spot.put(p.history.current, f)?.first; is GroundPlace -> spot.put(p.history.current, f)?.first; is LayerPlace -> spot.put(p.history.current, f, p.width, p.height)?.first; is OverPlace -> null } ?: return gone(spot)
        val h = p.history.push(e)
        return PhotoProjects.save(p.copy(history = h, updatedAt = Store.now())).exceptionOrNull()?.message.also { if (it == null) { PhotoExporter.edited(id); PhotoShelf.changed() } }
    }
}
