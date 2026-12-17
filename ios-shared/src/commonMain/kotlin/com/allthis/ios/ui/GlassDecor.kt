package com.allthis.ios.ui

import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.CardDecor

/** Cristal del tema activo (null en los temas de siempre). Lo pone App.kt; lo leen el fondo, las tarjetas, la cápsula y la barra. */
internal val LocalGlass = staticCompositionLocalOf<GlassSpec?> { null }

/** Forma de las tarjetas de cristal: redondeada o tallada (esquinas cortadas, como las facetas de la referencia 4). */
internal fun glassShape(spec: GlassSpec, radius: Dp = 24.dp): Shape =
    if (spec.cut == GlassCut.FACETED) CutCornerShape(radius * 0.55f) else RoundedCornerShape(radius)

/**
 * Tarjeta de cristal: relleno translúcido (más claro arriba) y borde iridiscente. [tint]: color de la ficha (Tareas, Notas…),
 * que tiñe un poco el cristal y el borde como en las referencias.
 */
internal fun cardDecorOf(spec: GlassSpec, tint: Color? = null, radius: Dp = 24.dp): CardDecor {
    val top = if (tint == null) spec.cardTop else blend(spec.cardTop, tint, 0.22f)
    val bottom = if (tint == null) spec.cardBottom else blend(spec.cardBottom, tint, 0.16f)
    val rim = if (tint == null) spec.rim else listOf(tint.copy(alpha = 0.85f)) + spec.rim.take(3) + tint.copy(alpha = 0.6f)
    return CardDecor(Brush.verticalGradient(listOf(top, bottom)), Brush.linearGradient(rim), glassShape(spec, radius), borderWidth = spec.rimWidth.dp)
}

/** Mezcla con alfa: el resultado conserva al menos la opacidad de [a] para que el tinte no deje la tarjeta transparente. */
private fun blend(a: Color, tint: Color, f: Float): Color = Color(
    red = a.red + (tint.red - a.red) * f,
    green = a.green + (tint.green - a.green) * f,
    blue = a.blue + (tint.blue - a.blue) * f,
    alpha = maxOf(a.alpha, a.alpha + (0.18f - a.alpha) * f),
)

/** Fondo de los temas de cristal: degradado, manchas de luz, franja de arcoíris y remolinos. Se pinta una vez (sin animación). */
internal fun Modifier.glassBackground(spec: GlassSpec): Modifier = drawBehind {
    drawRect(Brush.verticalGradient(spec.background))
    spec.glows.forEach { g ->
        val c = Offset(size.width * g.x, size.height * g.y)
        val r = size.width * g.radius
        drawCircle(Brush.radialGradient(listOf(g.color, g.color.copy(alpha = 0f)), center = c, radius = r), radius = r, center = c)
    }
    spec.rainbow?.let { colors -> rainbowStreak(colors, spec.rainbowAlpha) }
    if (spec.swirls) swirls()
}

/** Franja de arcoíris que cruza la pantalla en diagonal (de arriba a la derecha hacia abajo a la izquierda). */
private fun DrawScope.rainbowStreak(colors: List<Color>, alpha: Float) {
    val w = size.width
    val h = size.height
    rotate(-28f, pivot = Offset(w * 0.6f, h * 0.32f)) {
        val bandH = w * 0.22f
        val top = h * 0.32f - bandH / 2
        drawRect(
            Brush.verticalGradient(listOf(Color.Transparent) + colors.map { it.copy(alpha = alpha) } + Color.Transparent, startY = top, endY = top + bandH),
            topLeft = Offset(-w, top), size = Size(w * 3, bandH),
        )
    }
}

/** Remolinos irisados finos (Ónix), como reflejos de aceite sobre negro. */
private fun DrawScope.swirls() {
    val w = size.width
    val h = size.height
    val iris = listOf(Color(0xFFFF7AC8), Color(0xFFFFD27A), Color(0xFF7AF2B4), Color(0xFF7AC8FF), Color(0xFFB08CFF))
    listOf(Triple(0.15f, 0.25f, 0.9f), Triple(0.9f, 0.55f, 0.8f), Triple(0.3f, 0.85f, 1.1f)).forEachIndexed { i, (x, y, r) ->
        val c = Offset(w * x, h * y)
        val rad = w * r
        drawArc(
            Brush.sweepGradient(iris.map { it.copy(alpha = 0.14f) } + iris.first().copy(alpha = 0.14f), center = c),
            startAngle = 200f + i * 40f, sweepAngle = 110f, useCenter = false,
            topLeft = Offset(c.x - rad, c.y - rad), size = Size(rad * 2, rad * 2),
            style = Stroke(width = w * 0.05f, cap = StrokeCap.Round),
        )
    }
}

/**
 * Encima de la cápsula grande: borde iridiscente, brillo arriba, el líquido irisado (si el tema lo lleva) y las facetas de
 * Diamante. [level]: lo lleno que está (0 a 1), para teñir solo el líquido.
 */
internal fun Modifier.glassPillOverlay(spec: GlassSpec, level: Float): Modifier = drawWithContent {
    drawContent()
    val w = size.width
    val h = size.height
    val r = h / 2
    val pill = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, w, h, CornerRadius(r))) }
    if (spec.iridescentLiquid) clipPath(pill) {
        // El líquido de LiquidPill ocupa desde (1 - nivel) del alto; se tiñe un poco con el arcoíris.
        val surface = h * (1f - level.coerceIn(0.12f, 1f)) + h * 0.06f
        drawRect(
            Brush.horizontalGradient(listOf(Color(0xFFFF8AC2), Color(0xFFFFE08A), Color(0xFF8AF2C0), Color(0xFF8AC8FF), Color(0xFFC29CFF)).map { it.copy(alpha = 0.28f) }),
            topLeft = Offset(0f, surface), size = Size(w, h - surface),
        )
    }
    // Brillo del cristal arriba.
    clipPath(pill) {
        drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.2f), Color.Transparent), endY = h * 0.12f), size = Size(w, h * 0.12f))
    }
    drawPath(pill, Brush.linearGradient(spec.rim), style = Stroke(width = 1.6.dp.toPx()))
    if (spec.cut == GlassCut.FACETED) facets(w, h, r)
}

/** Facetas: líneas finas en los extremos de la cápsula, como un cristal tallado. */
private fun DrawScope.facets(w: Float, h: Float, r: Float) {
    // Solo en la mitad de abajo de los extremos (donde está el líquido), nunca sobre el texto, que va arriba y al centro.
    val line = Color.White.copy(alpha = 0.34f)
    val stroke = 1.dp.toPx()
    val from = h * 0.62f
    for (side in listOf(0f, 1f)) {
        val cx = if (side == 0f) r * 0.75f else w - r * 0.75f
        val dir = if (side == 0f) -1f else 1f
        listOf(0.15f, 0.5f, 0.85f).forEach { k ->
            val a = (0.5f + 0.45f * k) * kotlin.math.PI.toFloat() / 2
            drawLine(line, Offset(cx, from), Offset(cx + dir * kotlin.math.cos(a) * r * 0.7f, from + kotlin.math.sin(a) * (h - from) * 0.9f), strokeWidth = stroke)
        }
    }
}
