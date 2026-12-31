package com.allthis.ios.ui

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.font.FontFamily
import com.allthis.ios.data.DesignMovie
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.DesignProject
import com.allthis.ios.data.ExportResult
import com.allthis.ios.data.ExportWords
import com.allthis.ios.data.PhotoExporter
import com.allthis.ios.data.PhotoRenders
import com.allthis.ios.data.PixelRows
import com.allthis.ios.data.VideoDraw
import com.allthis.ios.data.VideoExport
import com.allthis.ios.data.VideoStamp
import com.allthis.ios.data.VideoTone
import com.allthis.ios.data.VideoWeight
import kotlinx.coroutines.yield
import kotlin.concurrent.Volatile
import kotlin.coroutines.CoroutineContext
import kotlin.math.sqrt

/** Las páginas de un diseño como fotogramas de un vídeo, con el mismo dibujo que en la pantalla. En memoria solo hay una a la vez. */
internal class DesignMovieInk(private val fonts: FontFamily.Resolver) {
    /** Por qué no se ha podido dibujar una página, y si sus fotos se han reducido: se sabe al ir dibujándolas. */
    @Volatile var bad: String? = null; private set
    @Volatile var reduced = false; private set
    /** Propio de cada exportación: el dibujo de una cancelada puede tardar en acabar, y no debe pisar la foto de la siguiente. */
    private val turn = "-video-${++count}"
    private fun lost(n: Int, of: Int) = "No se puede leer una de las imágenes ${if (of > 1) "de la página ${n + 1}" else "del diseño"}, y sin ella no se exporta. El diseño no ha cambiado."
    private companion object { var count = 0 }

    /** En el hilo de la interfaz, donde se miden las letras. Quien dibuja y lo que hay que saber, o null y por qué no se puede. */
    suspend fun ready(id: String, pages: List<DesignPage>): Pair<VideoDraw?, String?> {
        for ((n, p) in pages.withIndex()) {
            LayerInk.artless(p, "El diseño")?.let { return null to it }
            if (DesignImages.sides(p, 1f).keys.any { f -> !PhotoRenders.one { DesignImages.there(id, f) } }) return null to lost(n, pages.size)
        }
        // Se miden en el hilo de la interfaz: entre página y página se le deja respirar.
        val texts = pages.map { yield(); DesignExport.texts(it, fonts) }
        return VideoDraw { ids, w, h -> ids.singleOrNull()?.let(pages::getOrNull)?.let { p -> page(id, p, texts[ids[0]], w, h) ?: null.also { bad = lost(ids[0], pages.size) } } } to pages.firstNotNullOfOrNull(LayerInk::fontless)
    }

    private fun page(id: String, p: DesignPage, texts: Map<Int, androidx.compose.ui.text.TextLayoutResult>, w: Int, h: Int): VideoStamp? {
        val b = DesignMovie.box(p, w, h); val sides = DesignImages.sides(p, b.w / p.width.toFloat()); val images = mutableMapOf<String, ImageBitmap>()
        val pixels = sides.entries.sumOf { (f, s) -> val k = s.toDouble() / maxOf(f.width, f.height); f.width * k * (f.height * k) }; val fit = if (pixels > LayerInk.IMAGE_BUDGET) sqrt(LayerInk.IMAGE_BUDGET / pixels) else 1.0; if (fit < 1) reduced = true
        try {
            // Sin una de sus fotos no se exporta: saldría un hueco sin avisar.
            for ((f, s) in sides) images[f.file] = DesignImages.load(id, f, (s * fit).toInt().coerceAtLeast(1), turn) ?: return null
            val drawn = DesignDraw.bitmap(p, b.w, b.h, opaque = true, images = images::get) { texts.getValue(it.id) }
            return try { VideoTone.stamp(Rows(drawn), b.w, b.h).let { VideoStamp(b.x + it.x, b.y + it.y, it.w, it.h, it.px) } } finally { drawn.release() }
        } finally { images.values.forEach { it.release() } }
    }

    private class Rows(private val b: ImageBitmap) : PixelRows {
        private val tall = 128; private var from = -1; private val px = IntArray(b.width * tall)
        override fun row(y: Int, out: IntArray) {
            val at = y / tall * tall; if (at != from) { b.readPixels(px, 0, at, b.width, minOf(tall, b.height - at)); from = at }
            px.copyInto(out, 0, (y - at) * b.width, (y - at + 1) * b.width)
        }
    }
}

internal object DesignMovieExport {
    private val words = ExportWords("Preparando el vídeo…", { "Vídeo preparado para compartir ($it)." }, { "Guardado en Fotos como un vídeo nuevo ($it). El diseño sigue aquí para cambiarlo." })
    const val THIN = "El diseño es demasiado alargado para un vídeo. Adáptalo antes a otro tamaño."

    fun start(p: DesignProject, r: DesignExportRequest, fonts: FontFamily.Resolver, ui: CoroutineContext) = PhotoExporter.start(p.id, r, ui, words) { cancelled, say -> make(p, r, fonts, cancelled, say) }

    /** Se llama en el hilo de la interfaz; lo pesado va fuera. */
    suspend fun make(p: DesignProject, r: DesignExportRequest, fonts: FontFamily.Resolver, cancelled: () -> Boolean, say: (String) -> Unit): ExportResult {
        fun no(why: String) = ExportResult(null, 0, 0, 0, why)
        val pages = DesignExport.pages(p, r); if (pages.isEmpty()) return no("Esa página ya no está en el diseño. Elige otra y vuelve a exportar.")
        val plan = DesignMovie.plan(pages, r.short) ?: return no(THIN)
        val ink = DesignMovieInk(fonts); val (draw, note) = ink.ready(p.id, pages); if (draw == null) return no(note ?: "No se ha podido preparar el diseño.")
        val r = VideoExport.design(plan, p.name, VideoWeight.HIGH, draw, note, cancelled, say)
        if (r.path == null) return if (cancelled()) r else ink.bad?.let(::no) ?: r
        return if (ink.reduced) r.copy(note = listOfNotNull(r.note, "Las imágenes se han reducido un poco para que quepan en la memoria.").joinToString(" ")) else r
    }
}
