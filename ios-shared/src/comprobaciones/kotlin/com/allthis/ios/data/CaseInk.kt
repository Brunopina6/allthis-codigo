package com.allthis.ios.data

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.allthis.ios.ui.DesignDraw
import com.allthis.ios.ui.DesignExport
import com.allthis.ios.ui.TextCuts

/** Lo que enseña la vista previa encima del vídeo, dibujado con su mismo código: con esto se compara lo exportado. */
internal class CaseInk(private val page: DesignPage, private val plan: VideoPlan) {
    private val fonts = createFontFamilyResolver(); private val texts: Map<Int, TextLayoutResult> = DesignExport.texts(page, fonts)
    private val ruler = TextMeasurer(fonts, Density(1f), LayoutDirection.Ltr, cacheSize = 0); private val halves = mutableMapOf<Pair<Int, Int>, TextLayoutResult?>()

    /** Los puntos de [CaseFrame.dots] en el fotograma [t] sobre los de [under]: con los colores de un vídeo. [still]: sin animar. */
    fun dots(t: Long, under: List<Int>, still: Boolean = false): List<Int> {
        val on = plan.over.filter { t >= it.start && t < it.start + it.length }.associateBy { it.id }; val img = ImageBitmap(plan.width, plan.height)
        CanvasDrawScope().draw(Density(1f, 1f), LayoutDirection.Ltr, Canvas(img), Size(plan.width.toFloat(), plan.height.toFloat())) {
            with(DesignDraw) { page(page.copy(items = page.items.filter { it.id in on }), { null }, null, false, { i -> val o = on.getValue(i.id); if (still || !o.moves(t, plan.frame)) null else o.step(t, plan.frame)?.let { s -> val b = o.move!!.box; Triple(s, (b.left + b.right) / 2, (b.top + b.bottom) / 2) } }, { i, n -> halves.getOrPut(i.id to n) { TextCuts.half(i, texts.getValue(i.id), n, ruler) } }) { texts.getValue(it.id) } } }
        val px = IntArray(plan.width * plan.height); img.readPixels(px, 0, 0, plan.width, plan.height)
        return under.mapIndexed { n, u -> val (x, y) = CaseFrame.spot(n); val c = px[(y * plan.height).toInt() * plan.width + (x * plan.width).toInt()]; val a = c ushr 24
            listOf(16, 8, 0).fold(0) { v, s -> v or (((VideoTone.table[(c shr s) and 255] * a + ((u shr s) and 255) * (255 - a) + 127) / 255) shl s) } }
    }
    companion object { /** Con el alto que ocupa. */ fun fitted(i: DesignItem) = DesignDraw.fitted(i, TextMeasurer(createFontFamilyResolver(), Density(1f), LayoutDirection.Ltr, cacheSize = 0)) }
}
