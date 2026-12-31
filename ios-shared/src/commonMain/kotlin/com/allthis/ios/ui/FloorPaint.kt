package com.allthis.ios.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import com.allthis.ios.data.DesignItem
import com.allthis.ios.data.ItemFloor
import com.allthis.ios.data.Standing
import com.allthis.ios.data.spread
import com.allthis.ios.data.standing
import com.allthis.ios.data.unit
import kotlin.math.abs

/** Lo que un objeto deja en el suelo ([ItemFloor]): el reflejo, la sombra tumbada y la de apoyo, de abajo arriba. Todo sale de su propio dibujo, así que sigue la silueta de un recorte. */
internal object FloorPaint {
    /** [i]: en la página, no en su caja. [whole] lo dibuja en su sitio tal como es; [solid], sin su transparencia ni su desenfoque: de él solo cuenta la forma. */
    fun DrawScope.floor(i: DesignItem, f: ItemFloor, whole: DrawScope.() -> Unit, solid: DrawScope.() -> Unit) {
        val s = i.standing(f); val y = i.y + s.base; val tall = s.tall.coerceAtLeast(1f); val area = i.spread.let { a -> Rect(i.x + a.left, i.y + a.top, i.x + a.right, i.y + a.bottom) }
        /** Aplasta y tumba lo que haya por encima de [from], que va a parar al suelo: cada punto se va [lean] a un lado y [down] hacia abajo por cada punto de altura. */
        fun DrawScope.laid(lean: Float, down: Float, from: Float = y, draw: DrawScope.() -> Unit) = withTransform({ transform(Matrix().apply { values[Matrix.SkewX] = -lean; values[Matrix.TranslateX] = lean * from; values[Matrix.ScaleY] = -down; values[Matrix.TranslateY] = y + from * down }) }, draw)
        /** Una silueta de un solo color, difuminada. */
        fun DrawScope.shade(alpha: Float, sigma: Float, tint: Brush, draw: DrawScope.() -> Unit) { val p = if (sigma > 0) blurPaint(sigma.coerceAtMost(250f)) else Paint(); p.alpha = alpha
            drawIntoCanvas { it.saveLayer(area, p) }; draw(); drawRect(tint, area.topLeft, area.size, blendMode = BlendMode.SrcIn); drawIntoCanvas { it.restore() } }
        if (f.mirror > 0) { drawIntoCanvas { it.saveLayer(area, Paint().apply { alpha = f.mirror }) }
            clipRect(area.left, y, area.right, area.bottom) { laid(0f, 1f, draw = whole); drawRect(Brush.verticalGradient(listOf(Color.Black, Color.Transparent), y, y + tall * f.depth), area.topLeft, area.size, blendMode = BlendMode.DstIn) }
            drawIntoCanvas { it.restore() } }
        if (f.shade > 0) { val far = Offset(f.lean * tall, f.fall * tall); val foot = Offset(i.x, y)
            // Cuanto más lejos de los pies, más clara.
            val tint = if (abs(far.x) + abs(far.y) < 1f) Brush.verticalGradient(listOf(Color.Black, Color.Black)) else Brush.linearGradient(listOf(Color.Black, Color.Black.copy(alpha = 0.3f)), foot, foot + far)
            shade(f.shade * i.opacity, f.blur * i.unit, tint) { laid(f.lean, f.fall) { clipRect(area.left, area.top, area.right, y) { solid() } } } }
        if (f.contact > 0) { val from = i.y + s.pivot; shade(f.contact * i.opacity, s.soft, Brush.verticalGradient(listOf(Color.Black, Color.Black))) { laid(0f, -Standing.FLAT, from) { clipRect(area.left, from - tall * Standing.BAND, area.right, i.y + maxOf(i.w, i.h)) { solid() } } } }
    }
}
