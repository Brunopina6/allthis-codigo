package com.allthis.ios.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.DrawTransform
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import com.allthis.ios.data.DesignItem
import com.allthis.ios.data.DesignKind
import com.allthis.ios.data.bent
import com.allthis.ios.data.LayerCut
import com.allthis.ios.data.LayerPose
import com.allthis.ios.data.LayerStep
import com.allthis.ios.data.MovePart
import com.allthis.ios.data.reach
import com.allthis.ios.data.span
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Por dónde se parte un texto para que cada trozo se mueva por su cuenta. */
internal object TextCuts {
    /** Con más, van por palabras y, si aún son muchas, por líneas: en cada fotograma se coloca cada uno. */
    const val MOST = 80

    /** Los trozos de [i], medido en [t], en el orden en que se leen. Los de los bordes llegan hasta donde llega el dibujo. [halves]: las letras se pueden cortar de sus medias hojas ([half]). */
    fun of(i: DesignItem, t: TextLayoutResult, by: MovePart?, halves: Boolean = false): List<LayerCut> {
        // Uno en curva se mueve entero: sus letras no están en fila.
        if (by == null || i.kind != DesignKind.TEXT || i.bent) return emptyList()
        val l = rows(t, by); val n = l.sumOf { it.bits.size }
        return if (n <= MOST) cuts(i, t, l, halves && by == MovePart.LETTER && splits(i)) else if (by == MovePart.LETTER) of(i, t, MovePart.WORD) else if (by == MovePart.WORD) of(i, t, MovePart.LINE) else emptyList()
    }
    /** Con sombra, desenfoque o contorno, lo de una letra pasa por encima de las de al lado: sumadas de una en una no darían lo mismo que juntas. */
    private fun splits(i: DesignItem) = i.edge <= 0 && i.soft <= 0 && (i.shadow?.alpha ?: 0f) <= 0f

    /** El texto [i], medido entero en [t], con solo las letras de la media hoja [n]: las demás ocupan su sitio, pero no se ven. Null si no se parte así. */
    fun half(i: DesignItem, t: TextLayoutResult, n: Int, m: TextMeasurer): TextLayoutResult? {
        if (i.kind != DesignKind.TEXT || i.bent || !splits(i)) return null; val l = rows(t, MovePart.LETTER); if (l.sumOf { it.bits.size } !in 2..MOST) return null
        return DesignDraw.layout(i, m, l.flatMap { r -> r.bits.sortedBy { it.left }.filterIndexed { k, _ -> 1 + k % 2 != n }.map { it.signs } })
    }

    /** Las letras de un texto de una línea, de izquierda a derecha: dónde empieza y acaba cada una y qué signos son. */
    fun line(t: TextLayoutResult): List<Triple<Float, Float, IntRange>> = rows(t, MovePart.LETTER).flatMap { it.bits }.sortedBy { it.left }.map { Triple(it.left, it.right, it.signs) }

    private class Bit(var left: Float, var right: Float) { /** Un emoji son varios signos: escondidos de uno en uno se rompería y cambiaría lo que ocupa. */ var signs = IntRange.EMPTY }
    private class Row(val line: Int, val bits: List<Bit>)
    private fun rows(t: TextLayoutResult, by: MovePart): List<Row> { val s = t.layoutInput.text.text
        return (0 until t.lineCount).filter { n -> (t.getLineStart(n) until t.getLineEnd(n)).any { !s[it].isWhitespace() } }.map { n ->
            val bits = mutableListOf<Bit>(); var gap = true
            for (k in t.getLineStart(n) until t.getLineEnd(n)) { val c = s[k]; if (c.isWhitespace()) { gap = true; continue }
                val b = t.getBoundingBox(k); val was = bits.lastOrNull()
                // Un emoji o una letra con su acento son varios signos en el mismo sitio.
                val same = was != null && (b.right - b.left < 0.01f || c.isLowSurrogate() || joins(c) || k > 0 && s[k - 1] == '\u200D' || abs(b.left - was.left) < 0.01f && abs(b.right - was.right) < 0.01f)
                if (was != null && (same || by == MovePart.LINE || by == MovePart.WORD && !gap)) { if (b.right > b.left) { was.left = min(was.left, b.left); was.right = max(was.right, b.right) } } else bits += Bit(b.left, b.right); bits.last().let { it.signs = if (it.signs.isEmpty()) k..k else it.signs.first..k }; gap = false }
            Row(n, bits) } }

    private fun cuts(i: DesignItem, t: TextLayoutResult, rows: List<Row>, halves: Boolean): List<LayerCut> { val out = i.reach
        // Entre dos líneas, un poco más abajo de su borde: las colas (la de la «j») lo rozan, y encima de las letras de la siguiente hay hueco.
        val low = i.fontSize * 0.05f; fun under(row: Int) = t.getLineBottom(rows[row].line).let { b -> if (rows[row + 1].line == rows[row].line + 1) b + low else t.getLineTop(rows[row + 1].line) }
        val all = rows.flatMapIndexed { row, r -> val n = r.line; val high = t.getLineBottom(n) - t.getLineTop(n)
            val top = if (row == 0) -out else under(row - 1); val bottom = if (row == rows.lastIndex) i.h + out else under(row)
            // El corte, a medio camino entre uno y el de al lado, que no siempre es el siguiente al leer. En su media hoja el de al lado no está: llega hasta la mitad de su sitio.
            val seen = r.bits.sortedBy { it.left }; val edge = FloatArray(seen.size + 1) { e -> if (e == 0) -out else if (e == seen.size) i.w + out else (seen[e - 1].right + seen[e].left) / 2 }
            fun mid(b: Bit) = (b.left + b.right) / 2
            r.bits.map { b -> val at = seen.indexOf(b); val left = if (halves && at > 0) min(edge[at], mid(seen[at - 1])) else edge[at]; val right = if (halves && at < seen.lastIndex) max(edge[at + 1], mid(seen[at + 1])) else edge[at + 1]
                LayerCut(left - i.w / 2, top - i.h / 2, max(left, right) - i.w / 2, bottom - i.h / 2, row, if (halves) 1 + at % 2 else 0, mid(b) - i.w / 2, (t.getLineTop(n) + t.getLineBottom(n)) / 2 - i.h / 2, high) } }
        return if (i.mirror) all.map { LayerCut(-it.right, it.top, -it.left, it.bottom, it.row, it.half, -it.x, it.y, it.high) } else all
    }
    /** Acentos y signos que se pegan al de antes. */
    private fun joins(c: Char) = c == '\u200D' || c in '\uFE00'..'\uFE0F' || c.category in setOf(CharCategory.NON_SPACING_MARK, CharCategory.COMBINING_SPACING_MARK, CharCategory.ENCLOSING_MARK)
}

private fun DrawTransform.pose(p: LayerPose, x: Float, y: Float) { translate(x + p.dx, y + p.dy); rotate(p.angle, Offset.Zero); scale(p.sx, p.sy, Offset.Zero); translate(-x, -y) }

/** El objeto [i] en el momento [step] de su animación, que gira y se amplía sobre ([cx], [cy]). [draw] lo dibuja quieto en su sitio, entero o solo una de sus medias hojas; [halves], si sabe hacerlo. En el archivo lo hace Core Image con las mismas cuentas ([com.allthis.ios.data.VideoPiece]). */
internal fun DrawScope.moved(i: DesignItem, step: LayerStep, cx: Float, cy: Float, text: () -> TextLayoutResult, halves: Boolean, draw: DrawScope.(half: Int) -> Unit) {
    val area = i.span; val cuts = if (step.by != null && i.kind == DesignKind.TEXT) TextCuts.of(i, text(), step.by, halves) else emptyList(); val big = maxOf(-area.left, area.right) + maxOf(-area.top, area.bottom)
    for (b in step.bits(cuts, area)) withTransform({
        pose(step.whole, cx, cy); translate(i.x, i.y); rotate(i.rotation, Offset.Zero); pose(b.pose, b.cut?.x ?: 0f, b.cut?.y ?: 0f); b.cut?.let { clipRect(it.left, it.top, it.right, it.bottom) }; rotate(-i.rotation, Offset.Zero); translate(-i.x, -i.y)
    }) { val a = (step.whole.alpha * b.pose.alpha).coerceIn(0f, 1f); val n = b.cut?.half ?: 0; if (a >= 0.999f) draw(n) else { drawContext.canvas.saveLayer(Rect(i.x - big, i.y - big, i.x + big, i.y + big), Paint().apply { alpha = a }); draw(n); drawContext.canvas.restore() } }
}

/** Cómo está cada objeto ahora; null, quieto en su sitio. Con el centro sobre el que se mueve. */
internal typealias LayerPoses = (DesignItem) -> Triple<LayerStep, Float, Float>?
