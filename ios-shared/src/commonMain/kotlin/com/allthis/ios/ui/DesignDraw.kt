package com.allthis.ios.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import com.allthis.ios.data.DesignAlign
import com.allthis.ios.data.DesignItem
import com.allthis.ios.data.DesignKind
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.DesignShape
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Dibujo de un diseño. El lienzo de la pantalla y la exportación pasan por aquí, así que salen iguales. El texto se mide siempre en
 * píxeles del diseño, sin la letra grande del iPhone ni la densidad de la pantalla, y se escala el resultado: las líneas se parten por
 * el mismo sitio a cualquier tamaño.
 */
internal object DesignDraw {
    private val unit = Density(1f, 1f)

    fun layout(i: DesignItem, m: TextMeasurer): TextLayoutResult = m.measure(
        i.text.ifEmpty { " " },
        TextStyle(color = Color(i.color), fontSize = i.fontSize.sp, fontWeight = if (i.bold) FontWeight.Bold else FontWeight.Normal, fontStyle = if (i.italic) FontStyle.Italic else FontStyle.Normal, fontFamily = FontFamily.Default,
            textAlign = when (i.align) { DesignAlign.LEFT -> TextAlign.Left; DesignAlign.CENTER -> TextAlign.Center; DesignAlign.RIGHT -> TextAlign.Right }),
        constraints = Constraints.fixedWidth(i.w.roundToInt().coerceAtLeast(1)), layoutDirection = LayoutDirection.Ltr, density = unit,
    )

    /** El alto de un texto es el que ocupa: al cambiar la letra, el ancho o las palabras, la caja se ajusta. */
    fun fitted(i: DesignItem, m: TextMeasurer): DesignItem = if (i.kind != DesignKind.TEXT) i else i.copy(h = layout(i, m).size.height.toFloat())

    /** Pinta [p] ocupando [size]. */
    fun DrawScope.page(p: DesignPage, images: (String) -> ImageBitmap?, m: TextMeasurer) {
        val k = size.width / p.width
        withTransform({ clipRect(0f, 0f, size.width, size.height); scale(k, k, Offset.Zero) }) {
            p.background?.let { drawRect(Color(it), Offset.Zero, Size(p.width.toFloat(), p.height.toFloat())) }
            p.items.forEach { item(it, images, m) }
        }
    }

    private fun DrawScope.item(i: DesignItem, images: (String) -> ImageBitmap?, m: TextMeasurer) = withTransform({ translate(i.x, i.y); rotate(i.rotation, Offset.Zero); translate(-i.w / 2, -i.h / 2) }) {
        val box = Size(i.w, i.h); val color = Color(i.color)
        when (i.kind) {
            DesignKind.TEXT -> drawText(layout(i, m), alpha = i.opacity)
            DesignKind.IMAGE -> i.file?.let(images)?.let { drawImage(it, IntOffset.Zero, IntSize(it.width, it.height), IntOffset.Zero, IntSize(i.w.roundToInt().coerceAtLeast(1), i.h.roundToInt().coerceAtLeast(1)), alpha = i.opacity, filterQuality = FilterQuality.High) }
            DesignKind.SHAPE -> when (i.shape) {
                DesignShape.RECT, DesignShape.LINE -> drawRect(color, size = box, alpha = i.opacity)
                DesignShape.ROUND -> drawRoundRect(color, size = box, cornerRadius = CornerRadius(minOf(i.w, i.h) * 0.18f), alpha = i.opacity)
                DesignShape.ELLIPSE -> drawOval(color, size = box, alpha = i.opacity)
                DesignShape.TRIANGLE -> drawPath(Path().apply { moveTo(i.w / 2, 0f); lineTo(i.w, i.h); lineTo(0f, i.h); close() }, color, alpha = i.opacity)
                DesignShape.STAR -> drawPath(star(box), color, alpha = i.opacity)
            }
        }
    }

    private fun star(s: Size) = Path().apply {
        for (n in 0 until 10) {
            val r = if (n % 2 == 0) 0.5 else 0.2; val a = -PI / 2 + n * PI / 5
            val x = (s.width * (0.5 + r * cos(a))).toFloat(); val y = (s.height * (0.5 + r * sin(a))).toFloat()
            if (n == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }

    /** El diseño a [w]×[h] píxeles. Con [opaque] (JPEG y PDF), lo transparente queda en blanco. */
    fun bitmap(p: DesignPage, w: Int, h: Int, opaque: Boolean, images: (String) -> ImageBitmap?, m: TextMeasurer): ImageBitmap {
        val out = ImageBitmap(w, h); val canvas = Canvas(out); val size = Size(w.toFloat(), h.toFloat())
        if (opaque) canvas.drawRect(Rect(Offset.Zero, size), Paint().apply { color = Color.White })
        CanvasDrawScope().draw(unit, LayoutDirection.Ltr, canvas, size) { page(p, images, m) }
        return out
    }
}
