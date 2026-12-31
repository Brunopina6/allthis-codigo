package com.allthis.ios.ui

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.ArtShelf
import com.allthis.ios.data.DesignMovie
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

internal enum class DesignFormat(val label: String, val ext: String) { PNG("PNG", "png"), JPEG("JPEG", "jpg"), PDF("PDF", "pdf"), VIDEO("Vídeo", "mp4");
    companion object { /** El vídeo, solo donde se puede escribir. */ val offered: List<DesignFormat> get() = entries.filter { it != VIDEO || DesignMovie.available } }
}

/** [scale] en tanto por ciento del tamaño del diseño. [all]: todas las páginas; sin elegirlo, un PDF y un vídeo las llevan todas y una imagen es solo una. [page]: cuál ([DesignPage.pid]), si es una; null, la primera. */
internal data class DesignExportRequest(override val toPhotos: Boolean = true, val format: DesignFormat = DesignFormat.PNG, val scale: Int = 100, val quality: ExportQuality = ExportQuality.HIGH, val all: Boolean? = null, val page: Int? = null, /** El lado corto del vídeo. */ val short: Int = 1080) : ExportAsk {
    val whole get() = all ?: (format == DesignFormat.PDF || format == DesignFormat.VIDEO)
    override val video get() = format == DesignFormat.VIDEO
    override val only get() = if (whole) null else page
}

internal object DesignExport {
    /** Puntos por píxel en el PDF: 300 píxeles por pulgada, lo habitual para imprimir. */
    const val PDF_DPI = 300
    /** Píxeles de imágenes abiertas a la vez al exportar (32 MP son 128 MB). */
    const val IMAGE_BUDGET = 32_000_000L

    fun size(p: DesignPage, scale: Int) = (p.width * scale / 100f).roundToInt().coerceAtLeast(1) to (p.height * scale / 100f).roundToInt().coerceAtLeast(1)
    /** Escalas que caben en el tope de memoria. */
    fun scales(p: DesignPage) = listOf(50, 100, 200).filter { s -> size(p, s).let { (w, h) -> w.toLong() * h <= Designs.MAX_PIXELS && maxOf(w, h) <= Designs.MAX_SIDE } }

    /** Escalas que valen para todas las páginas que pide [r]. */
    fun scales(p: DesignProject, r: DesignExportRequest) = pages(p, r).ifEmpty { listOf(p.page) }.map(::scales).reduce { a, b -> a.filter { it in b } }
    /** [r] con una escala que quepa: el diseño puede haber cambiado de medida desde que se eligió. */
    fun fits(p: DesignProject, r: DesignExportRequest): DesignExportRequest { val l = scales(p, r); return if (r.scale in l || l.isEmpty()) r else r.copy(scale = l.lastOrNull { it < r.scale } ?: l.first()) }

    /** Sitio libre para exportar: el margen de dibujar una página más lo que pueden ocupar todas escritas (un JPEG no llega a un byte por píxel; un PNG, a cuatro). */
    fun neededBytes(pages: List<DesignPage>, r: DesignExportRequest): Long {
        val px = pages.map { p -> size(p, r.scale).let { (w, h) -> w.toLong() * h } }
        return px.max() * 8 + if (pages.size == 1) 0 else px.sum() * (if (r.format == DesignFormat.PNG) 4 else 1)
    }

    /** Las páginas que pide [r]; vacío si la que pedía ya no está. */
    fun pages(p: DesignProject, r: DesignExportRequest): List<DesignPage> = if (r.whole) p.pages else listOfNotNull(if (r.page == null) p.page else p.pages.firstOrNull { it.pid == r.page })

    private val words = ExportWords("Preparando el diseño…", { "Diseño preparado para compartir ($it)." }, { "Guardado en Fotos como una imagen nueva ($it). El diseño sigue aquí para cambiarlo." })

    private val manyWords = ExportWords("Preparando las páginas…", { "Páginas preparadas para compartir ($it)." }, { "Guardadas en Fotos, una imagen por página ($it). El diseño sigue aquí para cambiarlo." })

    /** Los textos ya medidos. En el hilo de la interfaz: las fuentes son las mismas que usa la pantalla y no admiten dos hilos a la vez. */
    fun texts(p: DesignPage, fonts: FontFamily.Resolver): Map<Int, TextLayoutResult> {
        val m = TextMeasurer(fonts, Density(1f), LayoutDirection.Ltr, cacheSize = 0)
        return p.items.flatMap(DesignDraw::sheets).associate { it.id to DesignDraw.layout(it, m) }
    }

    /** La página [page] como PNG en temporales, para guardarla como logo. */
    suspend fun logo(p: DesignProject, page: Int, texts: Map<Int, TextLayoutResult>): Result<String> {
        val r = render(p, fits(p, DesignExportRequest(toPhotos = false, all = false, page = page)), mapOf(page to texts)); return r.path?.let { Result.success(it) } ?: Result.failure(IllegalStateException(r.error))
    }

    fun start(p: DesignProject, r: DesignExportRequest, fonts: FontFamily.Resolver, ui: CoroutineContext) {
        if (PhotoExporter.busy) return
        if (r.video) return DesignMovieExport.start(p, r, fonts, ui)
        val pages = pages(p, r); val texts = pages.associate { it.pid to texts(it, fonts) }
        PhotoExporter.start(p.id, r, ui, if (pages.size > 1) manyWords else words) { cancelled, say -> render(p, r, texts, cancelled, say = say) }
    }

    /**
     * Dibuja las páginas pedidas con el mismo código que la pantalla y las escribe en archivos temporales propios: un PDF con todas o una
     * imagen por página. En memoria solo hay una página a la vez. Si algo falla no queda ningún archivo. El proyecto no se toca.
     * [texts]: los textos ya medidos de cada página, por su [DesignPage.pid].
     */
    suspend fun render(p: DesignProject, r: DesignExportRequest, texts: Map<Int, Map<Int, TextLayoutResult>>, cancelled: () -> Boolean = { false }, now: Long = Store.now(), budget: Long = IMAGE_BUDGET, say: (String) -> Unit = {}): ExportResult = PhotoRenders.one {
        require(!r.video) { "El vídeo lo hace DesignMovieExport" }
        val pages = pages(p, r); val pdf = r.format == DesignFormat.PDF
        val (w, h) = pages.firstOrNull()?.let { size(it, r.scale) } ?: return@one ExportResult(null, 0, 0, 0, "Esa página ya no está en el diseño. Elige otra y vuelve a exportar.")
        val written = mutableListOf<String>()
        fun no(why: String): ExportResult { written.forEach(PhotoExport::discard); return ExportResult(null, w, h, 0, why) }
        try {
            val stop = { cancelled() || !isActive }
            // Sin uno de sus dibujos tampoco se exporta.
            val arts = pages.flatMap { p -> p.items.mapNotNull { it.art } }
            if (arts.isNotEmpty() && !ArtShelf.load()) return@one no("No se ha podido abrir el catálogo de dibujos. El diseño no ha cambiado; puedes reintentarlo.")
            if (arts.any { ArtShelf.find(it) == null }) return@one no("El diseño lleva un dibujo que no está en esta versión de AllThis. Quítalo o cámbialo por otro para exportar.")
            if (pages.any { r.scale !in scales(it) }) return@one no("Ese tamaño es demasiado grande. Elige uno menor.")
            val free = AppDisk.space()?.free
            if (free != null && free < neededBytes(pages, r)) return@one no("No hay espacio libre suficiente. El diseño no ha cambiado: libera espacio y vuelve a intentarlo.")

            val name = "AllThis-${p.name.filter { it.isLetterOrDigit() }.take(30).ifBlank { "diseno" }}-$now"
            // Con ceros delante, Archivos las ordena bien.
            fun out(n: Int) = AppDisk.temp() + "/" + SharedTemp.folderPrefix + "diseno-$now/$name" + (if (pdf || pages.size == 1) "" else "-" + (n + 1).toString().padStart(2, '0')) + ".${r.format.ext}"
            val bad = "El archivo exportado no ha salido bien (¿falta espacio?). El diseño no ha cambiado; puedes reintentarlo."
            val book = if (pdf) PdfPages.Writer(pages.size) { b -> if (written.isEmpty()) { written += out(0); AppDisk.writeBytes(out(0), b) } else AppDisk.append(out(0), b) } else null
            var bytes = 0L; var reduced = false
            for ((n, page) in pages.withIndex()) {
                if (stop()) return@one no(PhotoExport.CANCELLED)
                val at = if (pages.size > 1) " de la página ${n + 1}" else ""
                if (pages.size > 1) say("Preparando la página ${n + 1} de ${pages.size}…")
                val (pw, ph) = size(page, r.scale)
                val sides = DesignImages.sides(page, r.scale / 100f)
                val pixels = sides.entries.sumOf { (f, s) -> val k = s.toDouble() / maxOf(f.width, f.height); f.width * k * (f.height * k) }
                val fit = if (pixels > budget) sqrt(budget / pixels) else 1.0
                reduced = reduced || fit < 1
                val images = mutableMapOf<String, ImageBitmap>()
                for ((f, s) in sides) {
                    if (stop()) return@one no(PhotoExport.CANCELLED)
                    // Sin una de sus imágenes no se exporta: saldría un hueco sin avisar.
                    images[f.file] = DesignImages.load(p.id, f, (s * fit).toInt().coerceAtLeast(1)) ?: return@one no("No se puede leer una de las imágenes ${if (at.isEmpty()) "del diseño" else at.trim()}, y sin ella no se exporta. El diseño no ha cambiado.")
                }
                if (stop()) return@one no(PhotoExport.CANCELLED)
                val measured = texts.getValue(page.pid)
                val drawn = DesignDraw.bitmap(page, pw, ph, opaque = r.format != DesignFormat.PNG, images = images::get) { measured.getValue(it.id) }
                images.values.forEach { it.release() }; images.clear()
                if (stop()) return@one no(PhotoExport.CANCELLED)
                drawn.freeze()
                val encoded = encodeImage(drawn, png = r.format == DesignFormat.PNG, quality = (r.quality.q * 100).roundToInt()) ?: return@one no("No se ha podido crear el archivo$at. El diseño no ha cambiado; puedes reintentarlo.")
                drawn.release()
                if (stop()) return@one no(PhotoExport.CANCELLED)
                // Comprobar lo escrito: está entero y, si es una imagen, tiene las medidas pedidas.
                val good = if (book != null) book.page(PdfPages.Page(encoded, pw, ph, page.width * 72.0 / PDF_DPI, page.height * 72.0 / PDF_DPI))
                else { written += out(n); bytes += encoded.size; AppDisk.writeBytes(out(n), encoded) && AppDisk.size(out(n)) == encoded.size.toLong() && PhotoEngine.size(out(n)) == pw to ph }
                if (!good) return@one no(bad)
            }
            if (book != null) { if (!book.end() || AppDisk.size(out(0)) != book.size) return@one no(bad); bytes = book.size }
            if (stop()) return@one no(PhotoExport.CANCELLED)
            ExportResult(written.first(), w, h, bytes, null, if (reduced) "Las imágenes se han reducido un poco para que quepan en la memoria." else null, written.drop(1), pages.size)
        } catch (e: Exception) { written.forEach(PhotoExport::discard); throw e }
    }
}
