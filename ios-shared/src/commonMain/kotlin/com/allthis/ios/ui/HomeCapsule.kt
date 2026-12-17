package com.allthis.ios.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.theme.AppTheme
import com.allthis.core.designsystem.theme.EventPalette
import com.allthis.core.designsystem.theme.LocalVisualPrefs
import com.allthis.core.designsystem.theme.ThemeState

/**
 * Cápsula horizontal gruesa de «Próximos eventos» del Inicio (10-dic, el doble de gorda). La del sistema de diseño compartido con
 * Android (`HorizontalCapsule`) pinta un relleno de al menos su altura y una pista clara fija: con el doble de grosor, un 5 % se
 * veía lleno a un tercio y, en Amatista y Neón, la pista era un bloque claro sobre la tarjeta oscura. Aquí el relleno es
 * proporcional al progreso (recortado con la forma redondeada de la pista) y la pista sigue al tema.
 */
internal object HomeCapsuleStyle {
    /** Colores de la pista: degradado de arriba abajo y borde. */
    class Track(val colors: List<Color>, val rim: Color)

    /** Pista clara de siempre en los temas claros; en los oscuros, hundida en la superficie de la tarjeta con su borde. */
    fun track(theme: AppTheme): Track =
        if (theme.isDark) Track(listOf(theme.background, theme.surfaceSubtle), theme.outlineStrong)
        else Track(listOf(Color(0xFFDCD7CC), Color(0xFFECE9E2), Color.White), Color.White.copy(alpha = 0.9f))

    /** Ancho del relleno: proporcional al progreso (sin mínimo), dentro de la pista de ancho [inner]. */
    fun fillWidth(inner: Float, level: Float): Float = (inner * level.coerceIn(0f, 1f)).coerceAtLeast(0f)
}

@Composable
internal fun HomeCapsule(progress: Float, palette: EventPalette, modifier: Modifier = Modifier) {
    val animate = LocalVisualPrefs.current.animationsEnabled
    val target = progress.coerceIn(0f, 1f)
    val level = remember { Animatable(if (animate) 0f else target) }
    LaunchedEffect(target, animate) {
        if (animate) level.animateTo(target, tween(1400, easing = FastOutSlowInEasing)) else level.snapTo(target)
    }
    val track = HomeCapsuleStyle.track(ThemeState.current)
    // Temas de cristal: la paleta de siempre (Salvia, verde) se cambia por el arcoíris del tema; un color elegido para el evento se respeta.
    val glassBar = LocalGlass.current?.bar?.takeIf { it.size >= 2 && palette.key == "sage" }
    Canvas(modifier.semantics { contentDescription = "Progreso ${(target * 100).toInt()} %" }) {
        val h = size.height
        drawRoundRect(Brush.verticalGradient(track.colors), cornerRadius = CornerRadius(h / 2))
        drawRoundRect(track.rim, cornerRadius = CornerRadius(h / 2), style = Stroke(1.dp.toPx()))
        val inset = 1.5.dp.toPx()
        val fillH = h - inset * 2
        val fillW = HomeCapsuleStyle.fillWidth(size.width - inset * 2, level.value)
        if (fillW <= 0.5f || fillH <= 0f) return@Canvas
        val tl = Offset(inset, inset)
        // El líquido se recorta con la forma de la pista: con poco progreso se ve una media luna fina, no una píldora entera.
        clipPath(Path().apply { addRoundRect(RoundRect(inset, inset, size.width - inset, h - inset, CornerRadius(fillH / 2))) }) {
            drawRect(Brush.horizontalGradient(glassBar ?: listOf(palette.liquidTop, palette.liquidBottom), startX = tl.x, endX = tl.x + fillW), topLeft = tl, size = Size(fillW, fillH))
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.10f)), startY = tl.y + fillH * 0.5f, endY = tl.y + fillH),
                topLeft = tl, size = Size(fillW, fillH))
            drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.45f), Color.White.copy(alpha = 0f)), startY = tl.y, endY = tl.y + fillH * 0.5f),
                topLeft = tl, size = Size(fillW, fillH * 0.5f))
        }
    }
}
