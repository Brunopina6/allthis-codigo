package com.allthis.ios.ui

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.DesignKind
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.DesignProject
import com.allthis.ios.data.Designs
import com.allthis.ios.data.ExportAsk
import com.allthis.ios.data.ExportQuality
import com.allthis.ios.data.ExportResult
import com.allthis.ios.data.ExportWords
import com.allthis.ios.data.PdfPages
import com.allthis.ios.data.PhotoEngine
import com.allthis.ios.data.PhotoExport
import com.allthis.ios.data.PhotoExporter
import com.allthis.ios.data.PhotoRenders
import com.allthis.ios.data.SharedTemp
import com.allthis.ios.data.Store
import kotlinx.coroutines.isActive
import kotlin.coroutines.CoroutineContext
import kotlin.math.roundToInt
import kotlin.math.sqrt

internal enum class DesignFormat(val label: String, val ext: String) { PNG("PNG", "png"), JPEG("JPEG", "jpg"), PDF("PDF", "pdf") }

/** [scale] en tanto por ciento del tamaño del diseño. */
internal data class DesignExportRequest(override val toPhotos: Boolean = true, val format: DesignFormat = DesignFormat.PNG, val scale: Int = 100, val quality: ExportQuality = ExportQuality.HIGH) : ExportAsk

internal object DesignExport {
    /** Puntos por píxel en el PDF: 300 píxeles por pulgada, lo habitual para imprimir. */
    const val PDF_DPI = 300
    /** Píxeles de imágenes abiertas a la vez al exportar (32 MP son 128 MB). */
    const val IMAGE_BUDGET = 32_000_000L

    fun size(p: DesignPage, scale: Int) = (p.width * scale / 100f).roundToInt().coerceAtLeast(1) to (p.height * scale / 100f).roundToInt().coerceAtLeast(1)
    /** Escalas que caben en el tope de memoria. */
    fun scales(p: DesignPage) = listOf(50, 100, 200).filter { s -> size(p, s).let { (w, h) -> w.toLong() * h <= Designs.MAX_PIXELS && maxOf(w, h) <= Designs.MAX_SIDE } }

    private val words = ExportWords("Preparando el diseño…", { "Diseño preparado para compartir ($it)." }, { "Guardado en Fotos como una imagen nueva ($it). El diseño sigue aquí para cambiarlo." })

    /** Los textos ya medidos. En el hilo de la interfaz: las fuentes son las mismas que usa la pantalla y no admiten dos hilos a la vez. */
    fun texts(p: DesignPage, fonts: FontFamily.Resolver): Map<Int, TextLayoutResult> {
        val m = TextMeasurer(fonts, Density(1f), LayoutDirection.Ltr, cacheSize = 0)
        return p.items.filter { it.kind == DesignKind.TEXT }.associate { it.id to DesignDraw.layout(it, m) }
    }

    fun start(p: DesignProject, r: DesignExportRequest, fonts: FontFamily.Resolver, ui: CoroutineContext) {
        if (PhotoExporter.busy) return
        val texts = texts(p.page, fonts)
        PhotoExporter.start(p.id, r, ui, words) { cancelled -> render(p, r, texts, cancelled) }
    }

    /** Dibuja el diseño con el mismo código que la pantalla y lo escribe en un archivo temporal propio. El proyecto no se toca. */
    suspend fun render(p: DesignProject, r: DesignExportRequest, texts: Map<Int, TextLayoutResult>, cancelled: () -> Boolean = { false }, now: Long = Store.now(), budget: Long = IMAGE_BUDGET): ExportResult = PhotoRenders.one {
        val page = p.page; val (w, h) = size(page, r.scale)
        fun no(why: String) = ExportResult(null, w, h, 0, why)
        val stop = { cancelled() || !isActive }
        if (r.scale !in scales(page)) return@one no("Ese tamaño es demasiado grande. Elige uno menor.")
        val free = AppDisk.space()?.free
        if (free != null && free < PhotoExport.neededBytes(w, h)) return@one no("No hay espacio libre suficiente. El diseño no ha cambiado: libera espacio y vuelve a intentarlo.")

        val sides = DesignImages.sides(page, r.scale / 100f)
        val pixels = sides.entries.sumOf { (f, s) -> val k = s.toDouble() / maxOf(f.width, f.height); f.width * k * (f.height * k) }
        val fit = if (pixels > budget) sqrt(budget / pixels) else 1.0
        val images = mutableMapOf<String, ImageBitmap>()
        for ((f, s) in sides) {
            if (stop()) return@one no(PhotoExport.CANCELLED)
            // Sin una de sus imágenes no se exporta: saldría un hueco sin avisar.
            images[f.file] = DesignImages.load(p.id, f, (s * fit).toInt().coerceAtLeast(1)) ?: return@one no("No se puede leer una de las imágenes del diseño, y sin ella no se exporta. El diseño no ha cambiado.")
        }
        if (stop()) return@one no(PhotoExport.CANCELLED)
        val drawn = DesignDraw.bitmap(page, w, h, opaque = r.format != DesignFormat.PNG, images = images::get) { texts.getValue(it.id) }
        images.values.forEach { it.release() }; images.clear()
        if (stop()) return@one no(PhotoExport.CANCELLED)
        drawn.freeze()
        val encoded = encodeImage(drawn, png = r.format == DesignFormat.PNG, quality = (r.quality.q * 100).roundToInt()) ?: return@one no("No se ha podido crear el archivo. El diseño no ha cambiado; puedes reintentarlo.")
        drawn.release()
        val bytes = if (r.format == DesignFormat.PDF) PdfPages.build(listOf(PdfPages.Page(encoded, w, h, page.width * 72.0 / PDF_DPI, page.height * 72.0 / PDF_DPI))) else encoded
        if (stop()) return@one no(PhotoExport.CANCELLED)
        val out = AppDisk.temp() + "/" + SharedTemp.folderPrefix + "diseno-$now/AllThis-${p.name.filter { it.isLetterOrDigit() }.take(30).ifBlank { "diseno" }}-$now.${r.format.ext}"
        // Comprobar lo escrito: está entero y, si es una imagen, tiene las medidas pedidas.
        val good = AppDisk.writeBytes(out, bytes) && AppDisk.size(out) == bytes.size.toLong() && (r.format == DesignFormat.PDF || PhotoEngine.size(out) == w to h)
        if (stop()) { PhotoExport.discard(out); return@one no(PhotoExport.CANCELLED) }
        if (!good) { PhotoExport.discard(out); return@one no("El archivo exportado no ha salido bien (¿falta espacio?). El diseño no ha cambiado; puedes reintentarlo.") }
        ExportResult(out, w, h, bytes.size.toLong(), null, if (fit < 1) "Las imágenes se han reducido un poco para que quepan en la memoria." else null)
    }
}
