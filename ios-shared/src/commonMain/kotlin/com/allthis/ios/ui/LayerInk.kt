package com.allthis.ios.ui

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
import com.allthis.ios.data.Inked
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
import kotlinx.coroutines.yield
import kotlin.math.sqrt

/** Las capas de una foto para exportarla, con el mismo dibujo que el estudio de diseño. Sin uno de sus dibujos o de sus fotos no se exporta. */
internal class LayerInk(private val fonts: FontFamily.Resolver, private val budget: Long = IMAGE_BUDGET) : PhotoInk {
    override suspend fun ready(id: String, p: DesignPage): Pair<((InkArea) -> Inked?)?, String?> {
        artless(p, "La foto")?.let { return null to it }
        val texts = DesignExport.texts(p, fonts); val odd = fontless(p)
        return { a: InkArea ->
            val sides = DesignImages.sides(p, PhotoLayers.place(p, a.fullW, a.fullH).k); val pixels = sides.entries.sumOf { (f, s) -> val k = s.toDouble() / maxOf(f.width, f.height); f.width * k * (f.height * k) }
            val fit = if (pixels > budget) sqrt(budget / pixels) else 1.0; val images = mutableMapOf<String, ImageBitmap>()
            if (sides.all { (f, s) -> DesignImages.load(id, f, (s * fit).toInt().coerceAtLeast(1))?.let { images[f.file] = it } != null }) Inked(InkRows(p, a, texts, images::get), listOfNotNull(odd, if (fit < 1) "Las fotos puestas encima se han reducido un poco para que quepan en la memoria." else null).joinToString(" ").ifEmpty { null }) else null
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
    override suspend fun ready(id: String, p: DesignPage, w: Int, h: Int, together: List<List<Int>>, said: CaptionSheet?): Pair<VideoDraw?, String?> {
        LayerInk.artless(p, "El vídeo")?.let { return null to it }
        val texts = DesignExport.texts(p, fonts).toMutableMap(); val lines = mutableMapOf<Int, List<DesignItem>>()
        if (said != null) { val m = TextMeasurer(fonts, Density(1f), LayoutDirection.Ltr, cacheSize = 0)
            // Se miden en el hilo de la interfaz: de pocos en pocos, para que con muchos no se quede parada.
            said.shown.forEachIndexed { n, s -> if (n % 10 == 9) yield(); val id = captionLayer(s.id); val l = CaptionInk.items(id, s.text, said.style, p, m); lines[id] = l; texts += DesignExport.texts(p.copy(items = l), fonts) } }
        if (DesignImages.sides(p, 1f).keys.any { f -> !PhotoRenders.one { DesignImages.there(id, f) } }) return null to "No se puede leer una de las fotos puestas encima del vídeo."
        /** Las fotos de las capas [ids], con lo que mide cada una, y cuánto se reducen para caber juntas. */
        fun needs(ids: List<Int>, w: Int, h: Int): Pair<Map<DesignImage, Int>, Double> { val q = p.copy(items = p.items.filter { it.id in ids }); val sides = DesignImages.sides(q, PhotoLayers.place(p, w, h).k)
            val pixels = sides.entries.sumOf { (f, s) -> val k = s.toDouble() / maxOf(f.width, f.height); f.width * k * (f.height * k) }; return sides to if (pixels > IMAGE_BUDGET) sqrt(IMAGE_BUDGET / pixels) else 1.0 }
        val least = together.map { l -> l.filter { it !in lines } }.distinct().minOfOrNull { needs(it, w, h).second } ?: 1.0
        val odd = listOfNotNull(LayerInk.fontless(p), if (least < 0.95) "Donde coinciden varias fotos encima, salen al ${(least * 100).toInt()} % de su detalle para que quepan en la memoria." else null).joinToString(" ").ifEmpty { null }
        return { ids: List<Int>, w: Int, h: Int ->
            // Solo las de este tramo, y se sueltan al acabar el dibujo: el vídeo también ocupa.
            val (sides, fit) = needs(ids, w, h); val images = mutableMapOf<String, ImageBitmap>()
            try { if (sides.all { (f, s) -> DesignImages.load(id, f, (s * fit).toInt().coerceAtLeast(1), "-video")?.let { images[f.file] = it } != null }) VideoTone.stamp(InkRows(p.copy(items = p.items.filter { it.id in ids } + ids.flatMap { lines[it].orEmpty() }), InkArea(w, h), texts, images::get), w, h) else null }
            finally { images.values.forEach { it.release() } }
        } to odd
    }
    /** Píxeles de fotos abiertas a la vez, menos que en una foto. */
    private companion object { const val IMAGE_BUDGET = 12_000_000L }
}

/** La miniatura de una foto con sus capas encima. El archivo guardado lleva solo la foto; un dibujo o una foto que aquí no estén se dejan fuera de la miniatura. [clear]: con sus partes transparentes, que la miniatura guardada lleva en blanco. */
internal suspend fun photoThumb(p: PhotoProject, fonts: FontFamily.Resolver, clear: Boolean = false): ImageBitmap? {
    val e = p.history.current
    val bare = if (clear && e.clears) shown("miniatura-${p.id}", true) { PhotoProjects.renderSmall(p, e, PhotoProjects.THUMB_SIDE, 0.9f, it) }.first ?: return null
        else PhotoRenders.one { PhotoProjects.thumbBytes(p)?.let { b -> runCatching { b.decodeToImageBitmap() }.getOrNull() } } ?: return null
    val l = p.history.current.layers ?: return bare
    if (l.items.any { it.art != null }) ArtShelf.load()
    val seen = l.copy(items = l.items.filter { i -> i.art == null || ArtShelf.find(i.art) != null }); val texts = DesignExport.texts(seen, fonts); val f = PhotoLayers.place(seen, bare.width, bare.height)
    val images = mutableMapOf<String, ImageBitmap>(); for ((q, s) in DesignImages.sides(seen, f.k)) PhotoRenders.one { DesignImages.load(p.id, q, s) }?.let { images[q.file] = it }
    val out = ImageBitmap(bare.width, bare.height)
    CanvasDrawScope().draw(Density(1f, 1f), LayoutDirection.Ltr, Canvas(out), Size(bare.width.toFloat(), bare.height.toFloat())) {
        drawImage(bare); withTransform({ translate(f.left, f.top); scale(f.k, f.k, Offset.Zero) }) { with(DesignDraw) { loose(seen, f.k, images::get) { texts.getValue(it.id) } } }
    }
    return out
}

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
