package com.allthis.ios.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import com.allthis.ios.data.ArtShelf
import com.allthis.ios.data.DesignMovie
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.PassSide
import com.allthis.ios.data.PassStep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Las transiciones entre páginas en la pantalla: lo mismo que describe [PassStep] y que el iPhone pinta en el archivo. Los desenfoques se parecen, no son idénticos. */
internal object PagePasses {
    /** La página como sale en un vídeo de [w] × [h]: centrada, con lo transparente en blanco y negro alrededor. Se llama en el hilo de la interfaz, donde se miden las letras. */
    suspend fun sheet(p: DesignPage, w: Int, h: Int, images: Map<String, ImageBitmap>, fonts: FontFamily.Resolver): ImageBitmap {
        if (p.items.any { it.art != null }) ArtShelf.load()
        val texts = DesignExport.texts(p, fonts); val b = DesignMovie.box(p, w, h)
        return withContext(Dispatchers.Default) {
            val page = DesignDraw.bitmap(p, b.w, b.h, opaque = true, images = images::get) { texts.getValue(it.id) }
            // Fija: así Skia no la copia entera cada vez que la dibuja, y en una transición son muchas por fotograma.
            (if (b.w == w && b.h == h) page else paint(w, h) { drawRect(Color.Black); drawImage(page, Offset(b.x.toFloat(), b.y.toFloat())) }.also { page.release() }).also { it.freeze() }
        }
    }

    fun paint(w: Int, h: Int, what: DrawScope.() -> Unit): ImageBitmap = ImageBitmap(w, h).also { CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(it), Size(w.toFloat(), h.toFloat()), what) }

    /** Las dos páginas colocadas, sin cuadros, desenfoque ni velo. */
    fun DrawScope.both(old: ImageBitmap, new: ImageBitmap, s: PassStep) = clipRect(0f, 0f, size.width, size.height) {
        drawRect(Color.Black); s.under?.let { side(if (s.fresh) old else new, it) }; s.over?.let { side(if (s.fresh) new else old, it) }
    }

    /** Todo menos el desenfoque: los cuadros se sacan dibujándolo a un punto por cuadro. */
    fun DrawScope.crossed(old: ImageBitmap, new: ImageBitmap, s: PassStep) {
        val d = s.dots * size.width; if (d < 2f) return both(old, new, s)
        // Con uno centrado en la imagen, como en el archivo.
        val nx = 2 * ceil((size.width / d - 1) / 2).toInt().coerceAtLeast(0) + 1; val ny = 2 * ceil((size.height / d - 1) / 2).toInt().coerceAtLeast(0) + 1; val x0 = size.width / 2 - nx * d / 2; val y0 = size.height / 2 - ny * d / 2; val all = size
        // Por filas y columnas: las de la orilla llevan un punto del borde, aunque su centro caiga fuera, y no negro ni a medias. Cada una: dónde empieza y acaba, qué punto va al principio y cuánto se encoge.
        fun bands(n: Int, from: Float, long: Float): List<FloatArray> { fun edge(i: Int) = floatArrayOf(i.toFloat(), i + 1f, (from + i * d + d / 2 - 0.5f).coerceIn(0f, long - 1), 1f)
            return if (n == 1) listOf(edge(0)) else listOf(edge(0), floatArrayOf(1f, n - 1f, from + d, 1 / d), edge(n - 1)) }
        val small = paint(nx, ny) { for (x in bands(nx, x0, all.width)) for (y in bands(ny, y0, all.height)) withTransform({ clipRect(x[0], y[0], x[1], y[1]); translate(x[0], y[0]); scale(x[3], y[3], Offset.Zero); translate(-x[2], -y[2]) }) { CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, drawContext.canvas, all) { both(old, new, s) } } }.also { it.freeze() }
        clipRect(0f, 0f, size.width, size.height) { withTransform({ translate(x0, y0); scale(d, d, Offset.Zero) }) { drawImage(small, filterQuality = FilterQuality.None) } }
        small.release()
    }

    private fun DrawScope.whole(img: ImageBitmap, alpha: Float) = drawImage(img, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), alpha = alpha, filterQuality = FilterQuality.Low)

    private fun DrawScope.side(img: ImageBitmap, q: PassSide) {
        val w = size.width; val h = size.height; val ring = q.ring; val boxes = q.boxes
        if (ring != null) { val r = ring * sqrt(w * w + h * h) / 2; if (r > 0) clipPath(Path().apply { addOval(Rect(Offset(w / 2, h / 2), r)) }) { whole(img, q.alpha) } }
        else if (boxes != null) for (b in boxes) { if (b.r <= b.l || b.b <= b.t) continue
            val slip = b.slip * w
            clipRect((b.l + b.dx) * w, (b.t + b.dy) * h, (b.r + b.dx) * w, (b.b + b.dy) * h) {
                // Corrida por dentro, el hueco lo llena su propio borde.
                if (slip != 0f) { val x = if (slip > 0) 0 else img.width - 1; val gap = ceil(kotlin.math.abs(slip)).toInt() + 1
                    drawImage(img, IntOffset(x, 0), IntSize(1, img.height), IntOffset(if (slip > 0) 0 else w.roundToInt() - gap, 0), IntSize(gap, h.roundToInt()), q.alpha) }
                withTransform({ translate(b.dx * w + slip, b.dy * h) }) { whole(img, q.alpha) } } }
        else withTransform({ translate(q.dx * w, q.dy * h); rotate(q.angle, Offset(w / 2, h / 2)); scale(q.scale, q.scale, Offset(w / 2, h / 2)) }) { whole(img, q.alpha) }
    }

    /** Compose mide el desenfoque de otra manera: de la desviación, en píxeles, a su radio. */
    internal fun radius(sigma: Float) = ((sigma - 0.5f) / 0.57735f).coerceAtLeast(0f)
}

/** Un momento de la transición de [old] a [new]. */
@Composable
internal fun PageCrossing(old: ImageBitmap, new: ImageBitmap, s: PassStep, modifier: Modifier) = Box(modifier.clipToBounds()) {
    Canvas(Modifier.fillMaxSize().graphicsLayer { clip = true
        // La estela, con la anchura que da la misma dispersión.
        val a = PagePasses.radius(s.blur * size.width); val b = PagePasses.radius(s.smear * size.width * 0.577f)
        renderEffect = if (a > 0f) BlurEffect(a, a, TileMode.Clamp) else if (b > 0f) (if (s.way.x != 0) BlurEffect(b, 0f, TileMode.Clamp) else BlurEffect(0f, b, TileMode.Clamp)) else null
    }) { with(PagePasses) { crossed(old, new, s) } }
    if (s.veil > 0f) Canvas(Modifier.fillMaxSize()) { drawRect(if (s.white) Color.White else Color.Black, alpha = s.veil) }
}
