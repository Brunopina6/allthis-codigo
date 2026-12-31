package com.allthis.ios.ui

import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.allthis.ios.data.ArtShelf
import com.allthis.ios.data.CaptionSheet
import com.allthis.ios.data.DesignImage
import com.allthis.ios.data.DesignItem
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.InkArea
import com.allthis.ios.data.InkPart
import com.allthis.ios.data.Inked
import com.allthis.ios.data.TopMix
import com.allthis.ios.data.PhotoInk
import com.allthis.ios.data.PhotoLayers
import com.allthis.ios.data.PhotoProject
import com.allthis.ios.data.PhotoProjects
import com.allthis.ios.data.PhotoRenders
import org.jetbrains.compose.resources.decodeToImageBitmap
import com.allthis.ios.data.PixelRows
import com.allthis.ios.data.VideoDraw
import com.allthis.ios.data.VideoInk
import com.allthis.ios.data.VideoTone
import com.allthis.ios.data.captionLayer
import com.allthis.ios.data.MovePart
import com.allthis.ios.data.VideoPiece
import com.allthis.ios.data.VideoStamp
import com.allthis.ios.data.reach
import kotlinx.coroutines.yield
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Las capas de una foto para exportarla, con el mismo dibujo que el estudio de diseño. Sin uno de sus dibujos o de sus fotos no se exporta. */
internal class LayerInk(private val fonts: FontFamily.Resolver, private val budget: Long = IMAGE_BUDGET) : PhotoInk {
    override suspend fun ready(id: String, p: DesignPage): Pair<((InkArea) -> Inked?)?, String?> {
        artless(p, "La foto")?.let { return null to it }
        val texts = DesignExport.texts(p, fonts); val odd = fontless(p)
        return { a: InkArea ->
            val sides = DesignImages.sides(p, PhotoLayers.place(p, a.fullW, a.fullH).k); val pixels = sides.entries.sumOf { (f, s) -> val k = s.toDouble() / maxOf(f.width, f.height); f.width * k * (f.height * k) }
            val fit = if (pixels > budget) sqrt(budget / pixels) else 1.0; val images = mutableMapOf<String, ImageBitmap>()
            if (sides.all { (f, s) -> DesignImages.load(id, f, (s * fit).toInt().coerceAtLeast(1))?.let { images[f.file] = it } != null }) Inked(p.mixes().map { (l, m) -> InkPart(InkRows(p.copy(items = l), a, texts, images::get), m) }, listOfNotNull(odd, if (fit < 1) "Las fotos puestas encima se han reducido un poco para que quepan en la memoria." else null).joinToString(" ").ifEmpty { null }) else null
        } to null
    }
    /** Píxeles de fotos abiertas a la vez, menos que en un diseño: aquí la foto de debajo también ocupa. */
    companion object { const val IMAGE_BUDGET = 16_000_000L
        /** Qué letras propias de [p] no se pueden leer; null si están todas. */
        internal fun fontless(p: DesignPage): String? { val lost = p.items.mapNotNull { it.own }.filter { DesignFonts.family(it) == null }.map { "«${it.name}»" }.distinct()
            return if (lost.isEmpty()) null else "No se puede leer el archivo de ${lost.joinToString()}: ese texto ha salido con la letra del sistema." }
        /** Por qué no se pueden dibujar los dibujos de [p]; null si están todos. */
        internal suspend fun artless(p: DesignPage, what: String): String? { val arts = p.items.mapNotNull { it.art }
            return if (arts.isNotEmpty() && !ArtShelf.load()) "No se ha podido abrir el catálogo de dibujos. El proyecto no ha cambiado; puedes reintentarlo." else if (arts.any { ArtShelf.find(it) == null }) "$what lleva un dibujo que no está en esta versión de AllThis. Quítalo o cámbialo por otro para exportar." else null }
    }
}

/** Las capas de un vídeo para exportarlo, con el mismo dibujo que se ve en el editor. */
internal class VideoLayerInk(private val fonts: FontFamily.Resolver) : VideoInk {
    override suspend fun ready(id: String, p: DesignPage, w: Int, h: Int, together: List<List<Int>>, said: CaptionSheet?, loose: List<Set<Int>>, zoom: Map<Int, Float>): Pair<VideoDraw?, String?> {
        LayerInk.artless(p, "El vídeo")?.let { return null to it }; val folder = id
        val texts = DesignExport.texts(p, fonts).toMutableMap(); val ruler = TextMeasurer(fonts, Density(1f), LayoutDirection.Ltr, cacheSize = 0)
        // Las letras alternas de los textos que se mueven, por si van letra a letra. Aquí, porque se miden en el hilo de la interfaz.
        val halves = p.items.filter { i -> i.id in texts && loose.any { i.id in it } }.mapNotNull { i -> (1..2).mapNotNull { TextCuts.half(i, texts.getValue(i.id), it, ruler) }.takeIf { it.size == 2 }?.let { i.id to it } }.toMap(); val lines = mutableMapOf<Int, List<DesignItem>>()
        if (said != null) { val m = TextMeasurer(fonts, Density(1f), LayoutDirection.Ltr, cacheSize = 0)
            // Se miden en el hilo de la interfaz: de pocos en pocos, para que con muchos no se quede parada.
            said.shown.forEachIndexed { n, s -> if (n % 10 == 9) yield(); val id = captionLayer(s.id); val l = CaptionInk.items(id, s.text, said.style, p, m); lines[id] = l; texts += DesignExport.texts(p.copy(items = l), fonts) } }
        if (DesignImages.sides(p, 1f).keys.any { f -> !PhotoRenders.one { DesignImages.there(id, f) } }) return null to "No se puede leer una de las fotos puestas encima del vídeo."
        /** Las fotos de las capas [ids], con lo que mide cada una, y cuánto se reducen para caber juntas. */
        fun needs(ids: List<Int>, w: Int, h: Int): Pair<Map<DesignImage, Int>, Double> { val q = p.copy(items = p.items.filter { it.id in ids }); val sides = DesignImages.sides(q, PhotoLayers.place(p, w, h).k)
            val pixels = sides.entries.sumOf { (f, s) -> val k = s.toDouble() / maxOf(f.width, f.height); f.width * k * (f.height * k) }; return sides to if (pixels > IMAGE_BUDGET) sqrt(IMAGE_BUDGET / pixels) else 1.0 }
        val least = together.map { l -> l.filter { it !in lines } }.distinct().minOfOrNull { needs(it, w, h).second } ?: 1.0
        // Cada una que se mueve va en su dibujo, entero aunque se salga y a la medida más grande que alcance: si las de un tramo y el siguiente, que se guardan a la vez, no caben juntas, se dibujan más pequeñas y se agrandan al ponerlas.
        val f = PhotoLayers.place(p, w, h); fun extent(i: DesignItem): Pair<Float, Float> { val far = 2 * i.reach; return i.copy(w = i.w + far, h = i.h + far).halfBounds() }
        val small = mutableMapOf<Int, Float>(); for (l in if (loose.size < 2) loose else loose.zipWithNext { a, b -> a + b }) { val on = p.items.filter { it.id in l }; val all = on.sumOf { i -> extent(i).let { (a, b) -> val z = zoom[i.id] ?: 1f; 4.0 * a * b * f.k * f.k * z * z * (if (i.id in halves) 2 else 1) } }; val s = if (all > MOVING_BUDGET) sqrt(MOVING_BUDGET / all).toFloat() else 1f; for (i in on) small[i.id] = min(small[i.id] ?: Float.MAX_VALUE, s * (zoom[i.id] ?: 1f)) }
        val odd = listOfNotNull(LayerInk.fontless(p), if (small.any { (n, s) -> s < 0.95f * (zoom[n] ?: 1f) }) "Donde se mueven a la vez varias cosas grandes, lo hacen con menos detalle para que quepan en la memoria." else null, if (least < 0.95) "Donde coinciden varias fotos encima, salen al ${(least * 100).toInt()} % de su detalle para que quepan en la memoria." else null).joinToString(" ").ifEmpty { null }
        /** La capa [id] sola. Null si no se puede leer su foto. */
        fun piece(id: Int, w: Int, h: Int, by: MovePart?): VideoPiece? { val i = p.item(id) ?: return null; val s = small[id] ?: 1f; val fw = (w * s).roundToInt().coerceAtLeast(1); val fh = (h * s).roundToInt().coerceAtLeast(1); val at = PhotoLayers.place(p, fw, fh)
            val (a, b) = extent(i); val x0 = floor(at.left + (i.x - a) * at.k).toInt() - 1; val y0 = floor(at.top + (i.y - b) * at.k).toInt() - 1; val x1 = ceil(at.left + (i.x + a) * at.k).toInt() + 1; val y1 = ceil(at.top + (i.y + b) * at.k).toInt() + 1
            val area = InkArea(fw, fh, x0, y0, x1 - x0, y1 - y0); val images = mutableMapOf<String, ImageBitmap>(); val q = p.copy(items = listOf(i))
            try { val (sides, fit) = needs(listOf(id), fw, fh); if (sides.any { (f, n) -> DesignImages.load(folder, f, (n * fit).toInt().coerceAtLeast(1), "-video")?.also { images[f.file] = it } == null }) return null
                val k = at.k / s; val two = halves[id]; val cuts = texts[id]?.let { TextCuts.of(i, it, by, two != null) }.orEmpty(); val each = if (two != null && cuts.any { it.half > 0 }) two.map { texts + (id to it) } else listOf(texts)
                return VideoPiece(each.map { t -> VideoTone.stamp(InkRows(q, area, t, images::get), area.w, area.h).let { VideoStamp(it.x + x0, it.y + y0, it.w, it.h, it.px) } }, 1 / s, (at.left + i.x * at.k) / s, (at.top + i.y * at.k) / s, i.rotation, cuts.map { it.times(k) }, (i.w / 2 + i.reach) * k, (i.h / 2 + i.reach) * k)
            } finally { images.values.forEach { it.release() } } }
        return VideoDraw(::piece) { ids: List<Int>, w: Int, h: Int ->
            // Solo las de este tramo, y se sueltan al acabar el dibujo: el vídeo también ocupa.
            val (sides, fit) = needs(ids, w, h); val images = mutableMapOf<String, ImageBitmap>()
            try { if (sides.all { (f, s) -> DesignImages.load(id, f, (s * fit).toInt().coerceAtLeast(1), "-video")?.let { images[f.file] = it } != null }) VideoTone.stamp(InkRows(p.copy(items = p.items.filter { it.id in ids } + ids.flatMap { lines[it].orEmpty() }), InkArea(w, h), texts, images::get), w, h) else null }
            finally { images.values.forEach { it.release() } }
        } to odd
    }
    /** Píxeles de fotos abiertas a la vez, menos que en una foto. */
    private companion object { const val IMAGE_BUDGET = 12_000_000L; /** Píxeles de las capas que se mueven a la vez: tres imágenes 4K enteras. */ const val MOVING_BUDGET = 25_000_000.0 }
}

/** La miniatura de una foto con sus capas encima. El archivo guardado lleva solo la foto; un dibujo o una foto que aquí no estén se dejan fuera de la miniatura. [clear]: con sus partes transparentes, que la miniatura guardada lleva en blanco. */
internal suspend fun photoThumb(p: PhotoProject, fonts: FontFamily.Resolver, clear: Boolean = false): ImageBitmap? {
    val e = p.history.current
    val apart = e.clears && e.layers?.items.orEmpty().any { it.mix != TopMix.NORMAL }
    val bare = if (e.clears && (clear || apart)) shown("miniatura-${p.id}", true) { PhotoProjects.renderSmall(p, e, PhotoProjects.THUMB_SIDE, 0.9f, it) }.first ?: return null
        else PhotoRenders.one { PhotoProjects.thumbBytes(p)?.let { b -> runCatching { b.decodeToImageBitmap() }.getOrNull() } } ?: return null
    val l = p.history.current.layers ?: return bare
    if (l.items.any { it.art != null }) ArtShelf.load()
    val seen = l.copy(items = l.items.filter { i -> i.art == null || ArtShelf.find(i.art) != null }); val texts = DesignExport.texts(seen, fonts); val f = PhotoLayers.place(seen, bare.width, bare.height)
    val images = mutableMapOf<String, ImageBitmap>(); for ((q, s) in DesignImages.sides(seen, f.k)) PhotoRenders.one { DesignImages.load(p.id, q, s) }?.let { images[q.file] = it }
    val out = ImageBitmap(bare.width, bare.height)
    CanvasDrawScope().draw(Density(1f, 1f), LayoutDirection.Ltr, Canvas(out), Size(bare.width.toFloat(), bare.height.toFloat())) {
        drawImage(bare); withTransform({ translate(f.left, f.top); scale(f.k, f.k, Offset.Zero) }) { with(DesignDraw) { loose(seen, f.k, images::get) { texts.getValue(it.id) } } }
        // El blanco, por debajo y al final: lo que se mezcla no cuenta con él.
        if (apart && !clear) drawRect(Color.White, blendMode = BlendMode.DstOver)
    }
    return out
}

/** Las capas por tandas, de atrás hacia delante: las seguidas que solo tapan, juntas; cada una que se mezcla, sola, para juntarla después con la foto. */
internal fun DesignPage.mixes(): List<Pair<List<DesignItem>, TopMix>> { val out = mutableListOf<Pair<List<DesignItem>, TopMix>>()
    for (i in items) if (i.mix != TopMix.NORMAL) out += listOf(i.copy(mix = TopMix.NORMAL)) to i.mix else if (out.lastOrNull()?.second == TopMix.NORMAL) out[out.lastIndex] = out.last().first + i to TopMix.NORMAL else out += listOf(i) to TopMix.NORMAL
    return out }

/** Fila a fila, dibujando tiras de hasta [most] píxeles: la capa entera ocuparía tanta memoria como la foto. */
internal class InkRows(private val p: DesignPage, private val a: InkArea, private val texts: Map<Int, TextLayoutResult>, private val images: (String) -> ImageBitmap? = { null }, most: Int = 4_000_000) : PixelRows {
    private val tall = (most / a.w).coerceIn(1, a.h); private var from = -1; private var px = IntArray(0)

    override fun row(y: Int, out: IntArray) {
        val at = y / tall * tall
        if (at != from) { px = strip(at, minOf(tall, a.h - at)); from = at }
        px.copyInto(out, 0, (y - at) * a.w, (y - at + 1) * a.w)
        // La última fila: la memoria ya no hace falta.
        if (y == a.h - 1) { px = IntArray(0); from = -1 }
    }

    private fun strip(at: Int, h: Int): IntArray {
        val img = ImageBitmap(a.w, h); val f = PhotoLayers.place(p, a.fullW, a.fullH)
        CanvasDrawScope().draw(Density(1f, 1f), LayoutDirection.Ltr, Canvas(img), Size(a.w.toFloat(), h.toFloat())) {
            withTransform({ translate(f.left - a.x, f.top - a.y - at); scale(f.k, f.k, Offset.Zero) }) { with(DesignDraw) { loose(p, f.k, images) { texts.getValue(it.id) } } }
        }
        val l = if (px.size == a.w * h) px else IntArray(a.w * h)
        img.readPixels(l, 0, 0, a.w, h); img.release(); return l
    }
}
