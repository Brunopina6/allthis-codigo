package com.allthis.ios.data

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

// Bloque 4s: los subtítulos de un vídeo, siempre editables. Aquí, los datos y las cuentas.

/**
 * Un subtítulo: aparece cuando se llega al momento [at] del archivo del trozo [clip] y dura [length] del resultado, así que sigue a su imagen como una capa ([VideoSpan]).
 * Si su momento queda recortado no se pierde: deja de verse y vuelve si se alarga otra vez el trozo.
 */
@Serializable
data class VideoCaption(val id: Int, val clip: Int, val at: Long, val length: Long, val text: String)

/** Lo que llevan detrás las letras para leerse sobre cualquier imagen. */
@Serializable enum class CaptionBack(val label: String) { BOX("Fondo"), EDGE("Borde"), NONE("Nada") }
@Serializable enum class CaptionPlace(val label: String) { BOTTOM("Abajo"), MIDDLE("En medio"), TOP("Arriba") }

/** Cómo se ven todos. [size]: el alto de las letras, en partes del lado corto del vídeo. */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class CaptionStyle(
    @EncodeDefault(EncodeDefault.Mode.NEVER) val size: Float = SIZE, @EncodeDefault(EncodeDefault.Mode.NEVER) val ink: Long = 0xFFFFFFFF,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val back: CaptionBack = CaptionBack.BOX, @EncodeDefault(EncodeDefault.Mode.NEVER) val place: CaptionPlace = CaptionPlace.BOTTOM,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val bold: Boolean = true,
) {
    fun clamped() = copy(size = if (size.isNaN()) SIZE else size.coerceIn(SMALL, BIG), ink = (ink and 0xFFFFFF) or 0xFF000000)
    companion object { const val SIZE = 0.05f; const val SMALL = 0.025f; const val BIG = 0.12f }
}

@Serializable
data class VideoCaptions(val lines: List<VideoCaption>, val style: CaptionStyle = CaptionStyle()) {
    companion object {
        const val MOST = Subtitles.MOST
        private const val HIGHEST = 400_000_000
        /** Lo que dura uno recién escrito. */
        const val FIRST = 2 * VideoTime.SECOND
        /** Las letras que da tiempo a leer en un segundo, sin prisa. */
        const val LETTERS = 15
        /** Solo los que se entienden; null si no queda ninguno: entonces no se escribe. */
        internal fun clean(l: List<VideoCaption>, style: CaptionStyle): VideoCaptions? { val seen = mutableSetOf<Int>()
            return l.mapNotNull { c -> val t = Subtitles.tidy(c.text); if (t.isEmpty() || c.id !in 1..HIGHEST || !seen.add(c.id)) null else c.copy(text = Designs.cut(t, Subtitles.LONGEST), at = max(0, c.at), length = c.length.coerceIn(VideoClip.LEAST, VideoSpan.ENDLESS)) }
                .take(MOST).takeIf { it.isNotEmpty() }?.let { VideoCaptions(it, style.clamped()) } }
    }
}

/** Uno que se ve, de [from] a [to] del resultado. */
data class ShownCaption(val id: Int, val from: Long, val to: Long, val text: String)

/** Los que se ven, en orden y sin pisarse: cada uno acaba, como tarde, donde empieza el siguiente. Si coinciden por una transición, se reparten el rato: ninguno se pierde. */
internal fun VideoEdit.captionTimes(): List<ShownCaption> { val l = captions?.lines ?: return emptyList(); val spots = clips.indices.associateBy { clips[it].id }; val all = duration
    val seen = l.mapNotNull { x -> val i = spots[x.clip] ?: return@mapNotNull null; val c = clips[i]; if (x.at >= c.to) return@mapNotNull null
        // Con el principio recortado se ve lo que quede de él.
        val a = start(i) + ((x.at - c.from) / c.speed.toDouble()).roundToLong(); val from = max(a, start(i)); val to = min(a + x.length, all); if (to - from < SLACK) null else i to ShownCaption(x.id, from, to, x.text) }.sortedWith(compareBy({ it.second.from }, { it.first })).toMutableList()
    for (n in 0 until seen.lastIndex) { val (i, s) = seen[n]; val (j, z) = seen[n + 1]; if (i == j || z.from >= s.to) continue
        // Solo lo que dura la transición, y sin pasar del que venga después.
        val both = max(i, j).let { start(it) + laps[it] }; val end = min(min(min(s.to, z.to), both), seen.getOrNull(n + 2)?.second?.from ?: all); if (end <= z.from) continue; val half = (z.from + end) / 2; seen[n] = i to s.copy(to = half); seen[n + 1] = j to z.copy(from = half) }
    return seen.mapIndexedNotNull { n, (_, s) -> val next = seen.getOrNull(n + 1)?.second?.from; if (next == null || next >= s.to) s else s.copy(to = next).takeIf { it.to - it.from >= SLACK } } }

/** El número del subtítulo [id] entre las capas del vídeo ([VideoPlan.over]). */
internal fun captionLayer(id: Int) = 1_000_000_000 + id
/** Para quien los dibuja: los que se ven y cómo. */
class CaptionSheet(val shown: List<ShownCaption>, val style: CaptionStyle)
val VideoEdit.captionSheet: CaptionSheet? get() = captions?.let { CaptionSheet(shownCaptions, it.style) }
/** Cuándo se dibuja cada uno, llevado a los fotogramas. Ninguno se junta con el siguiente. */
internal fun VideoEdit.captionOver(frame: Long): List<VideoPlan.Over> { val l = shownCaptions.map { framed(it.from, it.to, frame) }
    return shownCaptions.mapIndexedNotNull { n, s -> val a = l[n].first; val b = min(l[n].second, l.getOrNull(n + 1)?.first ?: Long.MAX_VALUE); if (b <= a) null else VideoPlan.Over(captionLayer(s.id), a, b - a) } }

/** El que se ve en [t]. */
fun VideoEdit.captionAt(t: Long): ShownCaption? = shownCaptions.let { l -> val i = l.binarySearch { if (it.to <= t) -1 else if (it.from > t) 1 else 0 }; l.getOrNull(i) }
/** Los que no se ven porque su imagen está recortada. */
val VideoEdit.hiddenCaptions: Int get() = (captions?.lines?.size ?: 0) - shownCaptions.size

private fun VideoEdit.lined(l: List<VideoCaption>) = copy(captions = VideoCaptions.clean(l, captions?.style ?: CaptionStyle()))
private fun VideoEdit.line(id: Int, f: (VideoCaption) -> VideoCaption) = captions?.let { c -> lined(c.lines.map { if (it.id == id) f(it) else it }) } ?: this
private fun VideoEdit.shown(id: Int) = shownCaptions.indexOfFirst { it.id == id }.takeIf { it >= 0 }
private fun VideoEdit.nextCaption() = (captions?.lines?.maxOfOrNull { it.id } ?: 0) + 1
/** El [id], de [a] a [b] del resultado. */
private fun VideoEdit.timed(id: Int, a: Long, b: Long) = hook(a)?.let { (c, at) -> line(id) { it.copy(clip = c, at = at, length = b - a) } } ?: this

/** Hasta cuándo duraría uno nuevo en [t] que diga [text]: lo que se tarda en leerlo, sin llegar al siguiente. Null si ahí no cabe otro. */
fun VideoEdit.captionEnd(t: Long, text: String): Long? { val a = t.coerceIn(0, lastSpot); if (clips.isEmpty() || (captions?.lines?.size ?: 0) >= VideoCaptions.MOST || captionAt(a) != null) return null
    val end = min(shownCaptions.firstOrNull { it.from > a }?.from ?: duration, a + max(VideoCaptions.FIRST, text.length * VideoTime.SECOND / VideoCaptions.LETTERS)); return end.takeIf { it - a >= VideoClip.LEAST } }
/** Uno nuevo en [t], que acaba antes del siguiente. Devuelve también su número. Null si ya hay otro ahí, no cabe o no dice nada. */
fun VideoEdit.addCaption(t: Long, text: String): Pair<VideoEdit, Int>? {
    val a = t.coerceIn(0, lastSpot); val (c, at) = hook(a) ?: return null; if (Subtitles.tidy(text).isEmpty()) return null; val end = captionEnd(a, text) ?: return null
    val id = nextCaption(); return lined(captions?.lines.orEmpty() + VideoCaption(id, c, at, end - a, text)) to id
}
/** Lo que dice [id]. Vacío no se cambia: para quitarlo está [removeCaption]. */
fun VideoEdit.sayCaption(id: Int, text: String) = if (Subtitles.tidy(text).isEmpty()) this else line(id) { it.copy(text = text) }
fun VideoEdit.removeCaption(id: Int) = captions?.let { c -> lined(c.lines.filter { it.id != id }) } ?: this
fun VideoEdit.styleCaptions(s: CaptionStyle) = copy(captions = captions?.copy(style = s.clamped()))

/** Lleva a [t] el principio ([left]) o el final. No pisa a los de al lado. */
fun VideoEdit.trimCaption(id: Int, left: Boolean, t: Long): VideoEdit { val l = shownCaptions; val i = shown(id) ?: return this; val s = l[i]
    return if (left) { val low = l.getOrNull(i - 1)?.to ?: 0; timed(id, t.coerceIn(min(low, s.from), max(min(low, s.from), s.to - VideoClip.LEAST)), s.to) }
    else { val high = l.getOrNull(i + 1)?.from ?: duration; timed(id, s.from, t.coerceIn(min(s.from + VideoClip.LEAST, high), high)) } }
/** Lo mueve entero, sin pasar por encima de los de al lado. */
fun VideoEdit.placeCaption(id: Int, t: Long): VideoEdit { val l = shownCaptions; val i = shown(id) ?: return this; val s = l[i]; val long = s.to - s.from
    val low = l.getOrNull(i - 1)?.to ?: 0; val high = (l.getOrNull(i + 1)?.from ?: duration) - long; val a = t.coerceIn(low, max(low, high)); return timed(id, a, a + long) }

/** Encaja en los cortes y en la marca; los de al lado ya hacen de tope. */
fun VideoEdit.stickCaption(t: Long, long: Long, mark: Long, near: Long): Long { val points = starts + duration + mark + beatsBy(t, long, near)
    val by = points.flatMap { p -> if (long == 0L) listOf(p - t) else listOf(p - t, p - t - long) }.minBy { abs(it) }; return if (abs(by) <= near) t + by else t }

/** Por dónde partir [text] sin romper una palabra, lo más cerca de [part] (de 0 a 1). Null si es una sola. */
internal fun wordGap(text: String, part: Double): Int? = text.indices.filter { text[it].isWhitespace() }.minByOrNull { abs(it - text.length * part) }
/** Parte [id] en dos por donde va el vídeo o, si no se está viendo, por la mitad. */
fun VideoEdit.halveCaption(id: Int, t: Long): VideoEdit? { val s = shownCaptions.firstOrNull { it.id == id } ?: return null; val here = t > s.from && t < s.to
    return splitCaption(id, wordGap(s.text, if (here) (t - s.from) / (s.to - s.from).toDouble() else 0.5) ?: return null, t.takeIf { here }) }
/** Parte [id] por la letra [at]; el tiempo se reparte según lo que dice cada mitad, o por [t] si se está viendo. Null si una mitad se queda sin nada o demasiado corta. */
fun VideoEdit.splitCaption(id: Int, at: Int, t: Long? = null): VideoEdit? { val s = shownCaptions.getOrNull(shown(id) ?: return null) ?: return null; if ((captions?.lines?.size ?: 0) >= VideoCaptions.MOST || at !in 0..s.text.length) return null
    val a = Subtitles.tidy(s.text.take(at)); val b = Subtitles.tidy(s.text.drop(at)); if (a.isEmpty() || b.isEmpty() || s.to - s.from < 2 * VideoClip.LEAST) return null
    val cut = (t?.takeIf { it > s.from && it < s.to } ?: (s.from + ((s.to - s.from) * (a.length / (a.length + b.length).toDouble())).roundToLong())).coerceIn(s.from + VideoClip.LEAST, s.to - VideoClip.LEAST)
    val (c, x) = hook(cut) ?: return null; val e = timed(id, s.from, cut).line(id) { it.copy(text = a) }
    return e.lined(e.captions!!.lines + VideoCaption(nextCaption(), c, x, s.to - cut, b)) }
/** Junta [id] con el siguiente. Null si no hay otro o lo que dicen los dos no cabe en uno. */
fun VideoEdit.joinCaption(id: Int): VideoEdit? { val l = shownCaptions; val i = shown(id) ?: return null; val s = l[i]; val n = l.getOrNull(i + 1) ?: return null; val both = s.text + "\n" + n.text
    return if (both.length > Subtitles.LONGEST) null else removeCaption(n.id).timed(id, s.from, n.to).line(id) { it.copy(text = both) } }

/** Los de un archivo, en vez de los que hubiera. Devuelve también cuántos no caben porque empiezan cuando el vídeo ya ha acabado. */
fun VideoEdit.withCues(l: List<SubtitleCue>): Pair<VideoEdit, Int> { val fit = l.filter { it.from < lastSpot }
    // Con números nuevos: al deshacer, el elegido no puede pasar a ser otro.
    val first = nextCaption(); val lines = fit.take(VideoCaptions.MOST).mapIndexedNotNull { n, q -> hook(q.from)?.let { (c, at) -> VideoCaption(first + n, c, at, min(q.to, duration) - q.from, q.text) } }
    return (if (lines.isEmpty()) this else lined(lines)) to l.size - lines.size }
/** Para sacarlos en un archivo: los que se ven, con su tiempo en el resultado. */
val VideoEdit.cues: List<SubtitleCue> get() = shownCaptions.map { SubtitleCue(it.from, it.to, it.text) }

/** Lo que dura [x] al ir su trozo [k] veces más lento: solo cambia lo que cae en él; lo que pasa al siguiente dura lo mismo. */
private fun own(x: VideoCaption, o: VideoClip?, k: Double): Long { if (k == 1.0 || o == null) return x.length; val room = (o.to - x.at) / o.speed.toDouble(); val mine = if (room <= 0) x.length.toDouble() else min(x.length.toDouble(), room); return (mine * k + (x.length - mine)).roundToLong() }
/** Tras cambiar los trozos que había en [was]: al dividir, cada uno va con su lado; al acelerar, dura lo que dura lo que se dice; con el trozo quitado, se va. */
internal fun VideoEdit.recaptioned(was: List<VideoClip>): VideoEdit { val c = captions ?: return this; val by = clips.associateBy { it.id }; val old = was.associateBy { it.id }
    val l = c.lines.mapNotNull { x -> val now = by[x.clip]; val o = old[x.clip]
        // El que ya no se veía por estar recortado el final va con el lado que lleva ese final.
        val tail = if (o != null && now != null && x.at >= o.to && now.to < o.to) clips.firstOrNull { n -> n.id !in old && n.file == o.file && n.from == now.to && n.to == o.to } else null
        val home = tail ?: if (now != null && x.at in now.from until now.to) now else o?.takeIf { x.at in it.from until it.to }?.let { clips.firstOrNull { n -> n.id !in old && n.file == o.file && x.at in n.from until n.to } } ?: now ?: return@mapNotNull null
        val k = if (o == null || o.speed == home.speed) 1.0 else o.speed / home.speed.toDouble()
        if (home.id == x.clip && k == 1.0) x else x.copy(clip = home.id, length = own(x, o, k)) }
    return if (l == c.lines) this else lined(l) }

/** Cuántos subtítulos se escriben como mucho en el archivo de un proyecto, contando los de cada paso del historial. */
internal const val CAPTIONS_KEPT = 10_000
/** Para guardar: con muchos subtítulos, solo los pasos más cercanos al de ahora, que está siempre. Cada paso los lleva todos, y cien harían un archivo enorme. En pantalla no se pierde ninguno. */
internal fun VideoHistory.light(): VideoHistory { fun n(i: Int) = states[i].captions?.lines?.size ?: 0
    if (states.isEmpty() || states.indices.sumOf(::n) <= CAPTIONS_KEPT) return this
    val here = at.coerceIn(0, states.lastIndex); var a = here; var b = here; var sum = n(here)
    // Primero los de antes, que son los de deshacer.
    while (a > 0 && sum + n(a - 1) <= CAPTIONS_KEPT) sum += n(--a)
    while (b < states.lastIndex && sum + n(b + 1) <= CAPTIONS_KEPT) sum += n(++b)
    return VideoHistory(states.subList(a, b + 1).toList(), here - a) }
