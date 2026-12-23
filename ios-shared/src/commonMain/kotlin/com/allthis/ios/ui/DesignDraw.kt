package com.allthis.ios.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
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
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.allthis.ios.data.DesignAlign
import com.allthis.ios.data.DesignItem
import com.allthis.ios.data.DesignKind
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.DesignShape
import kotlin.math.PI
import kotlin.math.abs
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
        // La opacidad va ya en el color: cambiarla al dibujar obligaría a medir otra vez, y al exportar eso sería en otro hilo.
        TextStyle(color = Color(i.color).let { it.copy(alpha = it.alpha * i.opacity) }, fontSize = i.fontSize.sp, fontWeight = if (i.bold) FontWeight.Bold else FontWeight.Normal, fontStyle = if (i.italic) FontStyle.Italic else FontStyle.Normal, fontFamily = DesignFonts.family(i.font) ?: FontFamily.Default,
            letterSpacing = if (i.spacing == 0f) TextUnit.Unspecified else i.spacing.em, lineHeight = if (i.line == 0f) TextUnit.Unspecified else i.line.em,
            textAlign = when (i.align) { DesignAlign.LEFT -> TextAlign.Left; DesignAlign.CENTER -> TextAlign.Center; DesignAlign.RIGHT -> TextAlign.Right }),
        constraints = Constraints.fixedWidth(i.w.roundToInt().coerceAtLeast(1)), layoutDirection = LayoutDirection.Ltr, density = unit,
    )

    /** El alto de un texto es el que ocupa: al cambiar la letra, el ancho o las palabras, la caja se ajusta. */
    fun fitted(i: DesignItem, m: TextMeasurer): DesignItem = if (i.kind != DesignKind.TEXT) i else i.copy(h = layout(i, m).size.height.toFloat())

    /** Pinta [p] ocupando [size]. [hole]: en la pantalla, color del hueco de una imagen que aún no está (al exportar no puede faltar ninguna). */
    fun DrawScope.page(p: DesignPage, images: (String) -> ImageBitmap?, m: TextMeasurer, hole: Color? = null) = page(p, images, hole) { layout(it, m) }

    fun DrawScope.page(p: DesignPage, images: (String) -> ImageBitmap?, hole: Color?, texts: (DesignItem) -> TextLayoutResult) {
        // Cada sentido con su escala: al 50 %, una medida impar se redondea y con una sola escala sobraría o faltaría una franja.
        val k = size.width / p.width
        withTransform({ clipRect(0f, 0f, size.width, size.height); scale(k, size.height / p.height, Offset.Zero) }) {
            val all = Size(p.width.toFloat(), p.height.toFloat())
            p.background?.let { drawRect(brush(it, p.background2, p.gradient, all), Offset.Zero, all) }
            p.items.forEach { item(it, images, texts, k, hole) }
        }
    }

    private fun DrawScope.item(i: DesignItem, images: (String) -> ImageBitmap?, texts: (DesignItem) -> TextLayoutResult, k: Float, hole: Color?) = withTransform({ translate(i.x, i.y); rotate(i.rotation, Offset.Zero); translate(-i.w / 2, -i.h / 2) }) {
        val box = Size(i.w, i.h); val color = brush(i.color, i.color2, i.gradient, box)
        when (i.kind) {
            DesignKind.TEXT -> if (i.color2 == null) drawText(texts(i)) else {
                // El degradado se pinta sobre las letras ya dibujadas: pedirlo al texto obligaría a medirlo otra vez al exportar.
                val m = i.fontSize; val area = Rect(-m, -m, i.w + m, i.h + m)
                drawIntoCanvas { it.saveLayer(area, Paint()) }
                val t = texts(i); drawText(t)
                // Los emojis ya llevan sus colores: el degradado los convertiría en una mancha.
                val keep = Path().apply { emojis(i.text).forEach { n -> addRect(t.getBoundingBox(n)) } }
                clipPath(keep, ClipOp.Difference) { drawRect(color, area.topLeft, area.size, blendMode = BlendMode.SrcIn) }
                drawIntoCanvas { it.restore() }
            }
            DesignKind.IMAGE -> i.file?.let(images)?.let {
                // Reducir mucho con el filtro fino deja dientes de sierra; el medio promedia.
                val q = if (i.w * k < it.width * 0.7f) FilterQuality.Medium else FilterQuality.High
                drawImage(it, IntOffset.Zero, IntSize(it.width, it.height), IntOffset.Zero, IntSize(i.w.roundToInt().coerceAtLeast(1), i.h.roundToInt().coerceAtLeast(1)), alpha = i.opacity, filterQuality = q)
            } ?: hole?.let { drawRect(it, size = box, alpha = i.opacity) }
            DesignKind.SHAPE -> when (i.shape) {
                DesignShape.RECT, DesignShape.LINE -> drawRect(color, size = box, alpha = i.opacity)
                DesignShape.ROUND -> drawRoundRect(color, size = box, cornerRadius = CornerRadius(minOf(i.w, i.h) * 0.18f), alpha = i.opacity)
                DesignShape.ELLIPSE -> drawOval(color, size = box, alpha = i.opacity)
                DesignShape.TRIANGLE -> drawPath(Path().apply { moveTo(i.w / 2, 0f); lineTo(i.w, i.h); lineTo(0f, i.h); close() }, color, alpha = i.opacity)
                DesignShape.STAR -> drawPath(star(box), color, alpha = i.opacity)
            }
        }
    }

    /** Dónde empieza cada emoji de [t]: los de los planos altos, los que se ven en color por sí solos y los que lo piden (U+FE0F). */
    fun emojis(t: String): List<Int> = t.indices.filter { n ->
        val c = t[n]; val after = t.getOrNull(n + 1)
        if (c.isHighSurrogate()) after != null && 0x10000 + (c.code - 0xD800) * 0x400 + (after.code - 0xDC00) in 0x1F000..0x1FBFF
        else after != '\uFE0E' && (after == '\uFE0F' || c in COLOURED)
    }

    /** Signos de siempre que el sistema dibuja como emoji (Emoji_Presentation de Unicode). */
    private const val COLOURED = "\u231A\u231B\u23E9\u23EA\u23EB\u23EC\u23F0\u23F3\u25FD\u25FE\u2614\u2615\u2648\u2649\u264A\u264B\u264C\u264D\u264E\u264F\u2650\u2651\u2652\u2653\u267F\u2693\u26A1\u26AA\u26AB\u26BD\u26BE\u26C4\u26C5\u26CE\u26D4\u26EA\u26F2\u26F3\u26F5\u26FA\u26FD\u2705\u270A\u270B\u2728\u274C\u274E\u2753\u2754\u2755\u2757\u2795\u2796\u2797\u27B0\u27BF\u2B1B\u2B1C\u2B50\u2B55"

    /** Un color, o el paso de uno a otro de borde a borde de [s] en la dirección [angle]. */
    fun brush(a: Long, b: Long?, angle: Float, s: Size): Brush {
        if (b == null) return SolidColor(Color(a))
        val r = angle * PI / 180; val dx = cos(r); val dy = sin(r); val half = (abs(s.width * dx) + abs(s.height * dy)) / 2
        val d = Offset((dx * half).toFloat(), (dy * half).toFloat()); val c = Offset(s.width / 2, s.height / 2)
        return Brush.linearGradient(listOf(Color(a), Color(b)), c - d, c + d)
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
    fun bitmap(p: DesignPage, w: Int, h: Int, opaque: Boolean, images: (String) -> ImageBitmap?, m: TextMeasurer): ImageBitmap = bitmap(p, w, h, opaque, images) { layout(it, m) }

    fun bitmap(p: DesignPage, w: Int, h: Int, opaque: Boolean, images: (String) -> ImageBitmap?, texts: (DesignItem) -> TextLayoutResult): ImageBitmap {
        val out = ImageBitmap(w, h); val canvas = Canvas(out); val size = Size(w.toFloat(), h.toFloat())
        if (opaque) canvas.drawRect(Rect(Offset.Zero, size), Paint().apply { color = Color.White })
        CanvasDrawScope().draw(unit, LayoutDirection.Ltr, canvas, size) { page(p, images, null, texts) }
        return out
    }
}
