package com.allthis.ios.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.softShadow
import com.allthis.core.designsystem.theme.AllThisColors
import kotlin.math.pow

/** El acabado de AllEdit (28-dic, aprobado por Bruno para el inicio): los colores salen siempre del tema. No se usa en el resto de AllThis. */
internal object AllEditLook {
    fun mix(a: Color, b: Color, f: Float) = Color(a.red + (b.red - a.red) * f, a.green + (b.green - a.green) * f, a.blue + (b.blue - a.blue) * f)

    fun contrast(a: Color, b: Color): Double {
        fun k(v: Float) = if (v <= 0.03928f) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        fun light(c: Color) = 0.2126 * k(c.red) + 0.7152 * k(c.green) + 0.0722 * k(c.blue)
        val x = light(a); val y = light(b); return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05)
    }

    /** [c], acercado a [to] solo hasta donde lo escrito encima ([on]) se siga leyendo: 4,5 a 1. */
    private fun readable(c: Color, to: Color, on: Color, most: Float): Color =
        (10 downTo 0).map { mix(c, to, most * it / 10f) }.firstOrNull { contrast(it, on) >= LEAST } ?: c
    const val LEAST = 4.5

    /** Los dos tonos de un acceso principal. [second]: el otro, más profundo o más claro según el tema, para que no parezcan el mismo. */
    fun accent(second: Boolean): Pair<Color, Color> {
        val c = AllThisColors; val on = c.OnAccent; val base = listOf(c.Sage, c.SageDark, c.SageDeep).firstOrNull { contrast(it, on) >= LEAST } ?: listOf(c.Sage, c.SageDark, c.SageDeep).maxByOrNull { contrast(it, on) }!!
        // Con letra blanca, el segundo se oscurece; con letra oscura (temas oscuros), se aclara: así nunca pierde contraste.
        val away = if (contrast(on, Color.Black) > contrast(on, Color.White)) Color.Black else Color.White
        val from = if (second) mix(base, away, 0.16f) else base
        return readable(from, c.AccentTop, on, 0.75f) to mix(from, away, if (second) 0.26f else 0.08f)
    }

    val card = RoundedCornerShape(16.dp)
    val tile = RoundedCornerShape(14.dp)
}

/** Luz suave del color del tema en lo alto de la pantalla. En los temas de cristal el fondo ya la lleva. */
@Composable
internal fun Modifier.allEditLight(): Modifier {
    if (LocalGlass.current != null) return this
    val tint = AllThisColors.Sage.copy(alpha = if (AllThisColors.isDark) 0.16f else 0.20f); val clear = tint.copy(alpha = 0f)
    // Empieza por encima de la pantalla, tras la hora y la batería, para que no se note un corte.
    return drawBehind {
        val up = 70.dp.toPx(); val h = up + size.width * 1.05f // hasta donde la luz ya es nula: si se cortara antes, se vería una raya
        drawRect(Brush.radialGradient(listOf(tint, clear), Offset(size.width * 0.15f, 20.dp.toPx() - up), size.width * 1.05f), Offset(0f, -up), Size(size.width, h))
        drawRect(Brush.radialGradient(listOf(tint.copy(alpha = tint.alpha * 0.7f), clear), Offset(size.width, 0f), size.width * 0.8f), Offset(0f, -up), Size(size.width, h))
    }
}

/** Acceso principal: degradado, brillo en el canto y sombra del mismo color. */
@Composable
internal fun Modifier.allEditAccent(second: Boolean): Modifier {
    val (a, b) = AllEditLook.accent(second); val shine = Color.White
    return shadow(12.dp, AllEditLook.card, ambientColor = b.copy(alpha = 0.35f), spotColor = b.copy(alpha = 0.55f)).clip(AllEditLook.card)
        .background(Brush.linearGradient(listOf(a, b)))
        .border(1.dp, Brush.verticalGradient(listOf(shine.copy(alpha = 0.45f), shine.copy(alpha = 0.06f))), AllEditLook.card)
}

/** Superficie clara con borde fino y sombra blanda. */
@Composable
internal fun Modifier.allEditSoft(shape: RoundedCornerShape = AllEditLook.card, lift: Dp = 6.dp): Modifier {
    val c = AllThisColors; val glass = LocalGlass.current != null
    return (if (glass) this else softShadow(lift, shape)).clip(shape)
        .background(if (glass) Brush.verticalGradient(listOf(c.Surface.copy(alpha = 0.82f), c.Surface.copy(alpha = 0.72f))) else Brush.verticalGradient(listOf(c.Surface, AllEditLook.mix(c.Surface, c.SageContainer, 0.22f))))
        .border(1.dp, AllEditLook.mix(c.Outline, c.Sage, 0.18f), shape)
}

/** Un icono con los dos tonos del acento, de arriba abajo. */
@Composable
internal fun AllEditIcon(icon: ImageVector, size: Dp, modifier: Modifier = Modifier) {
    val c = AllThisColors; val tones = if (c.isDark) listOf(c.Sage, c.AccentTop) else listOf(c.SageDeep, c.Sage)
    Icon(icon, null, tint = tones[0], modifier = modifier.size(size).graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithContent { drawContent(); drawRect(Brush.linearGradient(tones), blendMode = BlendMode.SrcIn) })
}

/** Dibujo propio para cuando aún no hay proyectos: una tira de película y unas tijeras. */
@Composable
internal fun AllEditFilm() = Box(Modifier.size(150.dp, 112.dp)) {
    val c = AllThisColors; val top = AllEditLook.mix(c.Surface, c.Sage, 0.55f); val low = AllEditLook.mix(c.Surface, c.Sage, 0.28f); val face = AllEditLook.mix(c.Surface, c.SageContainer, 0.45f); val hole = c.Surface
    Canvas(Modifier.size(126.dp, 92.dp).softShadow(8.dp, RoundedCornerShape(12.dp))) {
        val r = CornerRadius(12.dp.toPx()); val band = size.height * 0.2f
        drawRoundRect(Brush.verticalGradient(listOf(top, low)), cornerRadius = r)
        drawRect(Brush.verticalGradient(listOf(c.Surface, face)), Offset(4.dp.toPx(), band), Size(size.width - 8.dp.toPx(), size.height - 2 * band))
        val n = 7; val step = size.width / n; val hs = Size(step * 0.46f, band * 0.42f)
        for (i in 0 until n) for (y in listOf(band / 2, size.height - band / 2)) drawRoundRect(hole, Offset(step * i + (step - hs.width) / 2, y - hs.height / 2), hs, CornerRadius(hs.height * 0.3f))
        val m = Offset(size.width * 0.5f, size.height / 2); val t = size.height * 0.15f
        drawPath(Path().apply { moveTo(m.x - t * 0.8f, m.y - t); lineTo(m.x + t * 1.1f, m.y); lineTo(m.x - t * 0.8f, m.y + t); close() }, Brush.verticalGradient(listOf(c.Sage, c.SageDark)))
    }
    AllEditIcon(Icons.Outlined.ContentCut, 50.dp, Modifier.align(Alignment.BottomEnd).rotate(-90f))
}
