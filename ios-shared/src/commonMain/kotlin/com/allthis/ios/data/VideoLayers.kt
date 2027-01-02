package com.allthis.ios.data

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong

// Bloque 4f: textos, pegatinas y formas encima del vídeo, cada cosa con su tiempo. El dibujo es el de Foto y Diseño.

/**
 * Cuándo se ve la capa [item]: desde que se llega al momento [at] del archivo del trozo [clip], durante [length] del resultado. Enganchada así, va con lo que se ve:
 * si se mueve, se recorta o se acelera el trozo, sigue apareciendo en la misma imagen. Con [clip] = [WHOLE] no va con ningún trozo: se ve en todo el vídeo, sea el que sea.
 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class VideoSpan(val item: Int, val clip: Int, val at: Long, /** [ENDLESS]: hasta donde acabe el vídeo, dure lo que dure. */ @EncodeDefault(EncodeDefault.Mode.NEVER) val length: Long = ENDLESS, /** Cómo entra, se mueve y se va. */ @EncodeDefault(EncodeDefault.Mode.NEVER) val motion: VideoMotion? = null) {
    companion object {
        const val ENDLESS = VideoSound.ENDLESS
        /** Ningún trozo lleva este número. */
        const val WHOLE = 0
        /** Lo que dura una recién puesta. */
        const val FIRST = 3 * VideoTime.SECOND
    }
}

/** Las capas, de atrás hacia delante, en una página sin fondo con la forma del vídeo, y el tiempo de cada una. */
@Serializable
data class VideoLayers(@Serializable(with = PhotoLayers::class) val page: DesignPage, val spans: List<VideoSpan>) {
    fun span(id: Int?) = spans.firstOrNull { it.item == id }

    companion object {
        /** Más no se ha medido en un iPhone. */
        const val LIMIT = 40
        /** Solo lo que se puede dibujar y tiene su tiempo; null si no queda nada: entonces no se escribe. */
        internal fun clean(page: DesignPage, spans: List<VideoSpan>): VideoLayers? {
            val by = spans.associateBy { it.item }; val p = PhotoLayers.clean(page.copy(items = page.items.filter { it.id in by }.distinctBy { it.id }.take(LIMIT))) ?: return null
            // Un conjunto va siempre a la vez: el tiempo de la de más atrás. La animación, también; si esa no lleva, la primera que haya: al agrupar no se pierde. Y lo mismo con los puntos.
            val lead = p.items.filter { it.group != 0 }.groupBy { it.group }.mapValues { (_, l) -> val all = l.map { by.getValue(it.id).motion }; val keys = all.firstOrNull { it?.keys?.isNotEmpty() == true }?.keys.orEmpty(); by.getValue(l[0].id).copy(motion = all.firstNotNullOfOrNull { it }?.let { if (it.keys.isEmpty()) it.copy(keys = keys) else it }) }
            return VideoLayers(p, p.items.map { i -> (lead[i.group] ?: by.getValue(i.id)).let { it.copy(item = i.id, length = it.length.coerceIn(VideoClip.LEAST, VideoSpan.ENDLESS), motion = it.motion?.clamped()) } })
        }
    }
}

/** La página de las capas con la forma de [plan], vacía si no hay ninguna. */
fun VideoEdit.sheet(plan: VideoPlan): DesignPage = layers?.let { PhotoLayers.recast(it.page, plan.width, plan.height) } ?: PhotoLayers.page(plan.width, plan.height)

/** Donde empieza la última que aún se vería. */
internal val VideoEdit.lastSpot get() = max(0, duration - VideoClip.LEAST)
/** El fotograma que se ve en [t]. Justo en un corte que cae entre dos, el primero del trozo que empieza, no el último del que acaba. */
fun VideoEdit.shownAt(t: Long, frame: Long): Long { val f = t / frame * frame; val i = at(t.coerceIn(0, lastSpot))?.first ?: return f; val a = start(i)
    return if (f >= a) f else ((a + frame - 1) / frame * frame).coerceAtMost(max(a, a + alone(i) - 1)) }
/** Qué trozo se ve en [t] y por qué momento de su archivo va. */
internal fun VideoEdit.hook(t: Long): Pair<Int, Long>? = at(t.coerceIn(0, lastSpot))?.let { (i, into) -> clips[i].id to clips[i].let { c -> c.source(into).coerceIn(c.from, max(c.from, c.to - 1)) } }

/** Cuándo empieza a verse, en el resultado. Siempre se ve algo de ella: nunca se pierde al final. */
fun VideoEdit.startOf(s: VideoSpan): Long { val i = index(s.clip); val c = clips.getOrNull(i) ?: return 0
    return (start(i) + ((s.at - c.from) / c.speed.toDouble()).roundToLong().coerceIn(0, c.length)).coerceAtMost(lastSpot) }
/** Cuándo deja de verse. */
fun VideoEdit.endOf(s: VideoSpan): Long = min(startOf(s) + s.length, duration)

/** Las capas pasan a ser las de [p]. Las que ya estaban conservan su tiempo; las nuevas se ven desde [at]. */
fun VideoEdit.paged(p: DesignPage, at: Long): VideoEdit {
    val was = layers?.spans.orEmpty().associateBy { it.item }; val h = hook(at)
    val spans = p.items.mapNotNull { i -> was[i.id] ?: h?.let { (c, t) -> VideoSpan(i.id, c, t, VideoSpan.FIRST) } }
    // En un conjunto manda el tiempo de la de más atrás: los puntos de las que empezaban en otro momento siguen en su imagen.
    val by = spans.associateBy { it.item }; val lead = p.items.filter { it.group != 0 && it.id in by }.groupBy { it.group }.mapValues { (_, l) -> startOf(by.getValue(l[0].id)) }; val group = p.items.associate { it.id to it.group }
    return copy(layers = VideoLayers.clean(p, spans.map { s -> val a = lead[group[s.item]]; if (a == null || s.motion == null) s else s.copy(motion = s.motion.later(a - startOf(s))) }))
}
/** Una foto como capa de un vídeo: en el marco de [spot], si sigue ahí, o en uno nuevo que se ve desde [at], donde iba el vídeo al pedirla. */
data class OverPlace(val spot: DesignSpot, val at: Long) : PhotoPlace {
    /** El montaje de [plan] con [f] encima, y el número de esa capa. Null si no cabe otra. */
    fun put(e: VideoEdit, plan: VideoPlan, f: ZonePhoto): Pair<VideoEdit, Int>? {
        val p = e.sheet(plan); val same = spot.id != null && p.holds(spot); if (!same && p.items.size >= VideoLayers.LIMIT) return null
        val q = p.photo(DesignImage(f.file, f.w, f.h), spot); val id = if (same) spot.id!! else q.items.last().id; return e.paged(q, at).takeIf { it.layers?.page?.item(id) != null }?.to(id)
    }
}
/** Una copia de cada una de [ids], con el mismo tiempo. Devuelve también las nuevas. */
fun VideoEdit.duplicateLayers(p: DesignPage, ids: Set<Int>): Pair<VideoEdit, Set<Int>> {
    val l = layers ?: return this to emptySet(); if (p.items.size + p.chosen(ids).size > VideoLayers.LIMIT) return this to emptySet()
    val (q, new) = p.duplicated(ids); val times = p.chosen(ids).map { it.id }.zip(new.sorted()).mapNotNull { (a, b) -> l.span(a)?.copy(item = b) }
    return copy(layers = VideoLayers.clean(q, l.spans + times)) to new
}

/** Lo que se mueve en el tiempo de una vez: una capa suelta o las de un conjunto que van a la vez. [id], la de más atrás. */
class VideoUnit(val id: Int, val ids: Set<Int>, val span: VideoSpan)
/** Todas, de atrás hacia delante. */
val VideoEdit.units: List<VideoUnit> get() { val l = layers ?: return emptyList()
    return l.page.items.mapNotNull { i -> l.span(i.id)?.let { i to it } }.groupBy { (i, s) -> if (i.group == 0) "o${i.id}" else "g${i.group}-${s.clip}-${s.at}-${s.length}" }.values.map { g -> VideoUnit(g[0].first.id, g.map { it.first.id }.toSet(), g[0].second) } }
/** El conjunto en el que va la capa [id]. */
fun VideoEdit.unitOf(id: Int?): VideoUnit? = units.firstOrNull { id in it.ids }

/** El tiempo de [id] y de lo que va con ella. */
private fun VideoEdit.spanned(id: Int, f: (VideoSpan) -> VideoSpan): VideoEdit { val l = layers ?: return this; val u = unitOf(id) ?: return this; val n = settled(f(u.span))
    return if (n == u.span) this else copy(layers = l.copy(spans = l.spans.map { if (it.item in u.ids) n.copy(item = it.item) else it })) }
/** De principio a fin no depende de ningún trozo; con menos, sí. */
private fun VideoEdit.settled(s: VideoSpan): VideoSpan = if (s.length == VideoSpan.ENDLESS && startOf(s) == 0L) s.copy(clip = VideoSpan.WHOLE, at = 0) else if (s.clip == VideoSpan.WHOLE) s.from(hook(0)) else s
private fun VideoSpan.from(h: Pair<Int, Long>?) = if (h == null) this else copy(clip = h.first, at = h.second)
/** Que empiece en [t]; dura lo mismo. */
fun VideoEdit.placeLayer(id: Int, t: Long) = spanned(id) { s -> if (startOf(s) == t) s else s.from(hook(t)) }
/** Lleva a [t] el principio ([left]) o el final; el otro lado no se mueve. */
fun VideoEdit.trimLayer(id: Int, left: Boolean, t: Long) = spanned(id) { s ->
    if (left) { val end = endOf(s); val a = t.coerceIn(0, max(0, end - VideoClip.LEAST)); if (a == startOf(s)) s else s.copy(length = if (s.length == VideoSpan.ENDLESS) s.length else end - a, motion = s.motion?.later(a - startOf(s))).from(hook(a)) }
    // Llevado hasta el final del vídeo, se queda pegado a él aunque luego cambie.
    else s.copy(length = if (t >= duration) VideoSpan.ENDLESS else (t - startOf(s)).coerceAtLeast(VideoClip.LEAST))
}
/** Cambia la animación de [id] y de lo que va con ella. */
fun VideoEdit.animateLayer(id: Int, f: (VideoMotion) -> VideoMotion) = spanned(id) { it.copy(motion = f(it.motion ?: VideoMotion()).clamped()) }
/** Que se vea durante todo el vídeo. */
fun VideoEdit.wholeLayer(id: Int) = spanned(id) { it.copy(length = VideoSpan.ENDLESS, motion = it.motion?.later(-startOf(it))).from(hook(0)) }

/** Qué se ve encima, y cuándo. [page]: con la forma del vídeo ([sheet]), para que lo que entra desde fuera lo haga desde su borde. [frame]: empiezan y acaban justo en un fotograma, el mismo en la vista y en el archivo. */
internal fun VideoEdit.over(frame: Long, page: DesignPage? = layers?.page): List<VideoPlan.Over> {
    val l = layers ?: return emptyList()
    return l.page.items.mapNotNull { i -> val s = l.span(i.id) ?: return@mapNotNull null; val (a, b) = framed(startOf(s), endOf(s), frame); if (i.empty || b <= a) null else VideoPlan.Over(i.id, a, b - a, s.motion?.let { page?.takeIf { p -> p.item(i.id) != null }?.let { p -> LayerMove(it, p.boxOf(i.id), p.width, p.height, p.seenOf(i.id)) } }) }
}
/** De [from] a [to], llevado a los fotogramas en los que se ve. */
internal fun VideoEdit.framed(from: Long, to: Long, frame: Long): Pair<Long, Long> {
    // El primer fotograma que cae dentro. Al contar la velocidad se redondea: unas partes de más no lo retrasan un fotograma.
    fun snap(t: Long) = (t - SLACK + frame - 1).coerceAtLeast(0) / frame * frame
    val a = min(snap(from), max(0, duration - 1) / frame * frame)
    // Con pocos fotogramas por segundo, una muy corta podría caer entre dos: se ve al menos en uno.
    return a to max(if (to >= duration) to else snap(to), min(a + frame, duration))
}
internal const val SLACK = 8L

/** Un tramo del trozo [part] en el que se ven siempre las mismas capas, de atrás hacia delante, y los mismos vídeos encima: [tops], sus puestos en [VideoPlan.tops]. [cross]: a la vez está saliendo el trozo anterior. */
data class VideoShot(val part: Int, val start: Long, val length: Long, val ids: List<Int>, val tops: List<Int> = emptyList(), val cross: Boolean = false, /** De [ids], las que se están moviendo. */ val moving: Set<Int> = emptySet(), /** De [ids], las que van pegadas a un trozo, y a cuál. */ val owners: Map<Int, Int> = emptyMap())

/** Los trozos, partidos donde aparece o desaparece una capa o un vídeo de encima. Seguidos y sin huecos; ninguno se queda sin un fotograma por culpa de ellos. */
val VideoPlan.shots: List<VideoShot> get() = shots(true)
/** [drawn]: con las capas; en la vista previa las dibuja la pantalla y no cuentan. */
fun VideoPlan.shots(drawn: Boolean): List<VideoShot> { val over = if (drawn) over else emptyList(); return parts.flatMapIndexed { n, p ->
    // Con transición, primero el rato en que se ven los dos y después el que se ve solo este.
    val open = p.start + (p.pass?.length ?: 0); val close = parts.getOrNull(n + 1)?.start ?: (p.start + p.length); (if (open > p.start) slices(n, p.start, open, true, over) else emptyList()) + slices(n, open, close, false, over) } }
private fun VideoPlan.slices(n: Int, from: Long, end: Long, cross: Boolean, over: List<VideoPlan.Over>): List<VideoShot> { fun first(t: Long) = (t + frame - 1) / frame
    val cuts = (over.flatMap { o -> listOf(o.start, o.start + o.length) + o.move?.motion?.edges(o.length, frame).orEmpty().map { o.start + it } } + tops.flatMap { listOf(it.part.start, it.part.start + it.part.length) }).filter { it > from && it < end && first(it) > first(from) && first(it) < first(end) }.distinct().sorted()
    val edges = listOf(from) + cuts + end
    return edges.zipWithNext { a, b -> val seen = first(a) * frame; VideoShot(n, a, b - a, over.filter { seen >= it.start && seen < it.start + it.length }.map { it.id }, tops.indices.filter { val q = tops[it].part; seen >= q.start && seen < q.start + q.length }, cross, over.filter { seen >= it.start && seen < it.start + it.length && it.moves(seen, frame) }.map { it.id }.toSet(), over.mapNotNull { o -> o.part?.takeIf { seen >= o.start && seen < o.start + o.length }?.let { o.id to it } }.toMap()) }
        .fold(mutableListOf<VideoShot>()) { out, s -> val was = out.lastOrNull(); if (was != null && was.ids == s.ids && was.tops == s.tops && was.moving == s.moving) out[out.lastIndex] = was.copy(length = was.length + s.length) else out += s; out }
}

/**
 * Las capas y los vídeos de encima, en su sitio después de cambiar los trozos que había en [was]. La que iba con un trozo quitado se va con él; al dividir, va con el lado donde está su imagen;
 * si su imagen se ha recortado por delante, empieza en el borde que queda; si por detrás, se ve al final del trozo, sin pasar al siguiente si cabe. Todo cambio de los trozos pasa por aquí, también para los subtítulos ([recaptioned]).
 */
internal fun VideoEdit.hooked(was: List<VideoClip>): VideoEdit = recaptioned(was).layered(was)
/** Cómo queda el tiempo de una capa cuando los trozos eran [was] y ahora son los de aquí. Null: el suyo se ha ido. */
internal fun VideoEdit.rehook(was: List<VideoClip>): (VideoSpan) -> VideoSpan? {
    val by = clips.associateBy { it.id }; val old = was.associateBy { it.id }
    fun moved(s: VideoSpan): VideoSpan? { if (s.clip == VideoSpan.WHOLE) return s.takeIf { clips.isNotEmpty() }
        val c = by[s.clip]; if (c != null && s.at in c.from until c.to) return s
        val twin = old[s.clip]?.let { o -> clips.firstOrNull { it.id !in old && it.file == o.file && s.at in it.from until it.to } }
        return if (twin != null) s.copy(clip = twin.id) else if (c != null) s.copy(at = if (s.at < c.from) c.from else max(c.from, c.to - ((if (s.length == VideoSpan.ENDLESS) VideoSpan.FIRST else s.length) * c.speed.toDouble()).roundToLong())) else null
    }
    return ::moved
}
private fun VideoEdit.layered(was: List<VideoClip>): VideoEdit {
    if (layers == null && tops.isEmpty()) return this; val moved = rehook(was)
    val above = tops.mapNotNull { t -> moved(t.span)?.let { if (it.clip == t.on && it.at == t.at) t else t.copy(on = it.clip, at = it.at) } }; val e = if (above == tops) this else copy(tops = above)
    val l = layers ?: return e; val spans = l.spans.mapNotNull(moved)
    return if (spans == l.spans) e else e.copy(layers = VideoLayers.clean(l.page, spans))
}

/** En qué fila va cada conjunto ([VideoUnit.id]): los que se ven a la vez, en filas distintas. */
fun VideoEdit.layerLanes(): Map<Int, Int> {
    val rows = mutableListOf<MutableList<VideoSpan>>(); val out = LinkedHashMap<Int, Int>()
    for (u in units) { val s = u.span; val a = startOf(s); val b = endOf(s); var r = rows.indexOfFirst { l -> l.none { a < endOf(it) && startOf(it) < b } }; if (r < 0) { rows += mutableListOf<VideoSpan>(); r = rows.lastIndex }; rows[r] += s; out[u.id] = r }
    return out
}
/** Como [stick], para una capa: encaja en los cortes, en la marca y en las demás capas. */
fun VideoEdit.stickLayer(id: Int, t: Long, long: Long, mark: Long, near: Long): Long {
    val points = starts + duration + mark + beatsBy(t, long, near) + units.filter { id !in it.ids }.flatMap { listOf(startOf(it.span), endOf(it.span)) }
    val by = points.flatMap { p -> if (long == 0L) listOf(p - t) else listOf(p - t, p - t - long) }.minBy { abs(it) }
    return if (abs(by) <= near) t + by else t
}

/** Un dibujo ya hecho para poner encima de un fotograma: [w] × [h] desde ([x], [y]), contando desde arriba. [px]: azul, verde, rojo y opacidad, con el color multiplicado por ella y en los valores de un vídeo. Sin medida, no hay nada que poner. */
class VideoStamp(val x: Int, val y: Int, val w: Int, val h: Int, val px: ByteArray)

/** Dibuja juntas, de atrás hacia delante, las capas que se le piden, en un vídeo de esas medidas. Null si no puede: entonces no se exporta. [piece]: una sola, que se va a mover; con los trozos que pida el movimiento. */
class VideoDraw(private val piece: (id: Int, w: Int, h: Int, by: MovePart?) -> VideoPiece? = { _, _, _, _ -> null }, private val still: (ids: List<Int>, w: Int, h: Int) -> VideoStamp?) {
    operator fun invoke(ids: List<Int>, w: Int, h: Int) = still(ids, w, h)
    fun loose(id: Int, w: Int, h: Int, by: MovePart?) = piece(id, w, h, by)
}
/** Quien dibuja las capas: la pantalla, con el mismo código con el que se ven. [ready] mide las letras, en el hilo de la interfaz, o dice por qué no puede. */
interface VideoInk { /** Con quien dibuja puede venir lo que no ha salido igual. */ suspend fun ready(id: String, p: DesignPage, /** Lo que medirá el vídeo. */ w: Int = p.width, h: Int = p.height, /** Qué capas se ven juntas en cada tramo. */ together: List<List<Int>> = listOf(p.items.map { it.id }), /** Los subtítulos, encima de todo. */ said: CaptionSheet? = null, /** Cuáles se mueven a la vez en cada tramo. */ loose: List<Set<Int>> = emptyList(), /** Cuánto llega a ampliarse cada una al moverse ([swollen]). */ zoom: Map<Int, Float> = emptyMap()): Pair<VideoDraw?, String?>
    companion object { internal const val NONE = "Este vídeo lleva textos o dibujos encima y no se han podido preparar." }
}

/** De los colores de la pantalla (sRGB) a los de un vídeo (Rec. 709, como los enseña Apple): sin esto, las capas saldrían más claras en el archivo que en el editor. */
internal object VideoTone {
    val table: IntArray by lazy { IntArray(256) { n -> val v = n / 255.0; val line = if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4); (line.pow(1 / 1.961) * 255).roundToInt().coerceIn(0, 255) } }

    /** Las filas de [rows], de [w] × [h], recortadas a lo que tiene algo dibujado. */
    fun stamp(rows: PixelRows, w: Int, h: Int): VideoStamp {
        val row = IntArray(w); val kept = ArrayList<IntArray?>(); var top = -1; var left = w; var right = -1; val from = ArrayList<Int>()
        for (y in 0 until h) { rows.row(y, row); val a = row.indexOfFirst { it ushr 24 != 0 }
            if (a < 0) { if (top >= 0) { kept += null; from += 0 }; continue }
            val b = row.indexOfLast { it ushr 24 != 0 }; if (top < 0) top = y; left = min(left, a); right = max(right, b); kept += row.copyOfRange(a, b + 1); from += a }
        if (top < 0) return VideoStamp(0, 0, 0, 0, ByteArray(0))
        while (kept.last() == null) kept.removeAt(kept.lastIndex)
        val wide = right - left + 1; val out = ByteArray(wide * kept.size * 4)
        kept.forEachIndexed { y, l -> if (l != null) { var o = (y * wide + from[y] - left) * 4; for (c in l) { val a = c ushr 24; fun put(s: Int) { out[o++] = ((table[(c shr s) and 255] * a + 127) / 255).toByte() }; put(0); put(8); put(16); out[o++] = a.toByte() } } }
        return VideoStamp(left, top, wide, kept.size, out)
    }
}
