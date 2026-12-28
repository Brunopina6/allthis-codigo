package com.allthis.ios.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.allthis.ios.data.ArtShelf
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.InkArea
import com.allthis.ios.data.PhotoInk
import com.allthis.ios.data.PhotoLayers
import com.allthis.ios.data.PhotoProject
import com.allthis.ios.data.PhotoProjects
import com.allthis.ios.data.PhotoRenders
import org.jetbrains.compose.resources.decodeToImageBitmap
import com.allthis.ios.data.PixelRows

/** Las capas de una foto para exportarla, con el mismo dibujo que el estudio de diseño. Sin uno de sus dibujos no se exporta. */
internal class LayerInk(private val fonts: FontFamily.Resolver) : PhotoInk {
    override suspend fun ready(p: DesignPage): Pair<((InkArea) -> PixelRows)?, String?> {
        val arts = p.items.mapNotNull { it.art }
        if (arts.isNotEmpty() && !ArtShelf.load()) return null to "No se ha podido abrir el catálogo de dibujos. El proyecto no ha cambiado; puedes reintentarlo."
        if (arts.any { ArtShelf.find(it) == null }) return null to "La foto lleva un dibujo que no está en esta versión de AllThis. Quítalo o cámbialo por otro para exportar."
        val texts = DesignExport.texts(p, fonts)
        return { a: InkArea -> InkRows(p, a, texts) } to null
    }
}

/** La miniatura de una foto con sus capas encima. El archivo guardado lleva solo la foto; un dibujo que aquí no exista se deja fuera de la miniatura. */
internal suspend fun photoThumb(p: PhotoProject, fonts: FontFamily.Resolver): ImageBitmap? {
    val bare = PhotoRenders.one { PhotoProjects.thumbBytes(p)?.let { b -> runCatching { b.decodeToImageBitmap() }.getOrNull() } } ?: return null
    val l = p.history.current.layers ?: return bare
    if (l.items.any { it.art != null }) ArtShelf.load()
    val seen = l.copy(items = l.items.filter { i -> i.art == null || ArtShelf.find(i.art) != null }); val texts = DesignExport.texts(seen, fonts); val f = PhotoLayers.place(seen, bare.width, bare.height)
    val out = ImageBitmap(bare.width, bare.height)
    CanvasDrawScope().draw(Density(1f, 1f), LayoutDirection.Ltr, Canvas(out), Size(bare.width.toFloat(), bare.height.toFloat())) {
        drawImage(bare); withTransform({ translate(f.left, f.top); scale(f.k, f.k, Offset.Zero) }) { with(DesignDraw) { loose(seen, f.k, { null }) { texts.getValue(it.id) } } }
    }
    return out
}

/** Fila a fila, dibujando tiras de hasta [most] píxeles: la capa entera ocuparía tanta memoria como la foto. */
internal class InkRows(private val p: DesignPage, private val a: InkArea, private val texts: Map<Int, TextLayoutResult>, most: Int = 4_000_000) : PixelRows {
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
            withTransform({ translate(f.left - a.x, f.top - a.y - at); scale(f.k, f.k, Offset.Zero) }) { with(DesignDraw) { loose(p, f.k, { null }) { texts.getValue(it.id) } } }
        }
        val l = if (px.size == a.w * h) px else IntArray(a.w * h)
        img.readPixels(l, 0, 0, a.w, h); img.release(); return l
    }
}
