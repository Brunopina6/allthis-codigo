package com.allthis.ios.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.unit.IntSize
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.DesignImage
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.DesignProjects
import com.allthis.ios.data.PhotoCuts
import com.allthis.ios.data.PhotoEdit
import com.allthis.ios.data.PhotoEngine
import com.allthis.ios.data.PhotoGeometry
import com.allthis.ios.data.CutColor
import com.allthis.ios.data.CutFile
import com.allthis.ios.data.PhotoProjects
import com.allthis.ios.data.PhotoRenders
import com.allthis.ios.data.VideoProjects
import com.allthis.ios.data.ZoneArea
import com.allthis.ios.data.stretch
import com.allthis.ios.data.ZonePhoto
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.decodeToImageBitmap
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Las imágenes de un diseño o las capas de una foto, abiertas al tamaño que hace falta y no más. */
internal object DesignImages {
    /** Las de [p] y el lado mayor (contando lo que recorta el marco y lo que la agranda la perspectiva, hasta el triple: una esquina muy estirada no quita detalle a las demás), en píxeles, con el que se ven si el diseño se dibuja a escala [k]. Nunca más que el original. */
    fun sides(p: DesignPage, k: Float): Map<DesignImage, Int> = p.items.filter { it.file != null }.groupBy { it.image!! }
        .mapValues { (f, l) -> ceil(l.maxOf { maxOf(it.fileW, it.fileH) * it.crop().first * it.stretch.second.coerceIn(1f, 3f) } * k).toInt().coerceIn(1, maxOf(f.width, f.height)) }

    // El nombre dice de quién es: las de un proyecto de foto o de vídeo empiezan de otra manera.
    private fun path(id: String, f: DesignImage) = if (f.file.startsWith(ZonePhoto.PREFIX)) (if (VideoProjects.mine(id)) VideoProjects.dir(id) + "/" + f.file else PhotoProjects.path(id, f.file)) else DesignProjects.path(id, f.file)
    /** La carpeta donde está [f]: la de su recorte. */
    fun folder(id: String, f: DesignImage) = path(id, f).substringBeforeLast('/')
    /** El recorte de [f]. Null si no se puede leer. */
    fun cut(id: String, f: DesignImage): ZoneArea? = cutFile(id, f)?.area
    fun cutFile(id: String, f: DesignImage): CutFile? = f.cut?.let { PhotoCuts.load(folder(id, f) + "/" + it) }
    /** Está y se entiende, sin abrirla entera. */
    fun there(id: String, f: DesignImage): Boolean = path(id, f).let { AppDisk.exists(it) && PhotoEngine.size(it) != null } && (f.cut == null || cut(id, f)?.levels() != null)

    /** Abre una con el lado mayor cerca de [side]. Hay que llamarla dentro de [PhotoRenders.one], o con un [turn] propio para no pisar el archivo temporal de otra. Null si no se puede leer; tampoco si lo que falta es su recorte: saldría entera sin avisar. */
    fun load(id: String, f: DesignImage, side: Int, turn: String = ""): ImageBitmap? {
        if (f.cut == null) return whole(id, f, side, turn)
        val c = cutFile(id, f) ?: return null; val a = c.area; val v = a.levels() ?: return null; val b = whole(id, f, side, turn)?.let { b -> if (!c.clean) b else cleaned(b) { w, h -> val at = a.sampler(); ByteArray(w * h) { i -> ((at?.invoke((i % w + 0.5) / w, (i / w + 0.5) / h) ?: 0f) * 255).roundToInt().toByte() } }.also { b.release() } } ?: return null; val all = IntSize(b.width, b.height); val mask = alphaImage(a.w, a.h, v)
        return ImageBitmap(b.width, b.height).also { o ->
            Canvas(o).run { drawImageRect(b, dstSize = all, paint = Paint()); drawImageRect(mask, dstSize = all, paint = Paint().apply { isAntiAlias = false; filterQuality = FilterQuality.Medium; blendMode = BlendMode.DstIn }) }
            o.freeze(); b.release(); mask.release()
        }
    }

    /** [b] con el borde de lo que se ve pintado con los colores de dentro. [alpha]: lo que se ve, con las medidas que se piden. [b] no cambia. */
    fun cleaned(b: ImageBitmap, alpha: (Int, Int) -> ByteArray): ImageBitmap {
        val (w, h) = CutColor.size(b.width, b.height); val px = IntArray(w * h); val one = IntSize(b.width, b.height)
        ImageBitmap(w, h).let { s -> Canvas(s).drawImageRect(b, dstSize = IntSize(w, h), paint = Paint().apply { filterQuality = FilterQuality.Medium }); s.readPixels(px); s.release() }
        val ink = colorImage(w, h, CutColor.of(px, alpha(w, h), w, h).paint())
        return ImageBitmap(b.width, b.height).also { o -> Canvas(o).run {
            drawImageRect(b, dstSize = one, paint = Paint())
            // Encima solo de lo que ya tenía color: lo transparente de un PNG sigue transparente.
            drawImageRect(ink, dstSize = one, paint = Paint().apply { isAntiAlias = false; filterQuality = FilterQuality.Medium; blendMode = BlendMode.SrcAtop }) }; o.freeze(); ink.release() }
    }

    private fun whole(id: String, f: DesignImage, side: Int, turn: String): ImageBitmap? {
        val path = path(id, f)
        if (!AppDisk.exists(path)) return null
        if (DesignProjects.opensWhole(f.file)) {
            val whole = PhotoProjects.bytesOf(path)?.let { b -> runCatching { b.decodeToImageBitmap() }.getOrNull() }
            // Con otras medidas llevaría un giro apuntado que aquí no se aplica: esa va por el motor de fotos.
            if (whole != null && whole.width == f.width && whole.height == f.height) return shrink(whole, side)
        }
        val out = AppDisk.caches() + "/diseno-$id$turn.jpg"
        return try {
            if (PhotoEngine.render(path, PhotoGeometry.plan(f.width, f.height, PhotoEdit(), side), 0.95f, out) != null) null
            else PhotoProjects.bytesOf(out)?.let { b -> runCatching { b.decodeToImageBitmap() }.getOrNull() }
        } finally { AppDisk.delete(out) }
    }

    private fun shrink(b: ImageBitmap, side: Int): ImageBitmap {
        val k = side.toFloat() / maxOf(b.width, b.height)
        if (k > 0.98f) return b.also { it.freeze() }
        val size = IntSize((b.width * k).roundToInt().coerceAtLeast(1), (b.height * k).roundToInt().coerceAtLeast(1))
        return ImageBitmap(size.width, size.height).also { Canvas(it).drawImageRect(b, dstSize = size, paint = Paint().apply { filterQuality = FilterQuality.Medium }); it.freeze(); b.release() }
    }
}

/** Las imágenes que se ven en la pantalla. [missing]: las que no se han podido leer. */
@Stable
internal class DesignPictures {
    val bitmaps = mutableStateMapOf<String, ImageBitmap>()
    var missing by mutableStateOf(emptySet<String>())
    var attempt by mutableStateOf(0)
    private val sides = mutableMapOf<String, Int>()

    suspend fun bring(id: String, wanted: Map<DesignImage, Int>) {
        val names = wanted.keys.map { it.key }.toSet()
        (bitmaps.keys.toSet() - names).forEach { bitmaps.remove(it); sides.remove(it) }
        missing = missing intersect names
        for ((f, side) in wanted) {
            if ((sides[f.key] ?: 0) >= side) continue
            val b = PhotoRenders.one { DesignImages.load(id, f, side) }
            if (b != null) { bitmaps[f.key] = b; sides[f.key] = side; missing = missing - f.key } else if (f.key !in bitmaps) missing = missing + f.key
        }
    }
    fun retry() { missing = emptySet(); attempt++ }
}

/** Trae las imágenes de [p] para verlo a [width] píxeles de ancho. Van por escalones: agrandar un poco no vuelve a abrir el archivo. */
@Composable
internal fun rememberDesignPictures(id: String, p: DesignPage, width: Int): DesignPictures {
    val pics = remember(id) { DesignPictures() }
    val ui = LocalUiContext.current
    val wanted = if (width <= 0) null else DesignImages.sides(p, width.toFloat() / p.width).let { sides ->
        fun steps(top: Int) = sides.mapValues { (f, s) -> listOf(512, 1024, 2048, 4096).first { it >= minOf(s, top) }.coerceAtMost(maxOf(f.width, f.height)) }
        // Una foto acercada necesita más puntos para no verse borrosa, si caben en la memoria.
        steps(4096).takeIf { l -> l.entries.sumOf { (f, s) -> val k = s.toDouble() / maxOf(f.width, f.height); f.width * k * (f.height * k) } <= DesignExport.IMAGE_BUDGET } ?: steps(2048)
    }
    LaunchedEffect(id, wanted, pics.attempt) { if (wanted != null) withContext(ui) { pics.bring(id, wanted) } }
    return pics
}
