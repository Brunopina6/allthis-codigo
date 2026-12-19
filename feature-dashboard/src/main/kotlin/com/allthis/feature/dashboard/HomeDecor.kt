package com.allthis.feature.dashboard

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.theme.HomeLayout

// Sin dependencias de Android: la app de iPhone (:ios-shared) compila este mismo archivo.

/**
 * Adorno de la cabecera de cada tema (cinta terracota, onda azul, resplandor en los oscuros). Se dibuja detrás de la
 * cabecera y se desplaza con ella; se desvanece antes del contenido para no quedar nunca detrás de texto.
 */
internal fun Modifier.themeDecor(layout: HomeLayout, accent: Color, top: Color, sidePad: androidx.compose.ui.unit.Dp): Modifier = drawBehind {
    val pad = sidePad.toPx()
    drawThemeDecor(layout, accent, top, -pad, -4.dp.toPx(), size.width + pad * 2)
}

/**
 * El mismo adorno en un sitio y con un ancho dados (el iPhone lo pinta en la raíz para que siga por detrás de la hora).
 * [strength] atenúa los resplandores al entrar y salir de Inicio; la cinta no la usa.
 */
internal fun DrawScope.drawThemeDecor(layout: HomeLayout, accent: Color, top: Color, left: Float, y: Float, w: Float, strength: Float = 1f) {
    translate(left = left, top = y) {
        when (layout) {
            HomeLayout.TERRACOTTA -> {
                val h = 250.dp.toPx()
                val band = Path().apply {
                    moveTo(w * 0.66f, h * 0.34f)
                    cubicTo(w * 0.76f, h * 0.18f, w * 0.89f, h * 0.22f, w, 0.02f * h)
                    lineTo(w, h)
                    cubicTo(w * 0.96f, h * 0.80f, w * 0.91f, h * 0.56f, w * 0.82f, h * 0.43f)
                    cubicTo(w * 0.76f, h * 0.36f, w * 0.71f, h * 0.34f, w * 0.66f, h * 0.34f)
                    close()
                }
                drawPath(band, Brush.verticalGradient(listOf(top.copy(alpha = 0.75f), accent.copy(alpha = 0.85f), accent.copy(alpha = 0.35f), accent.copy(alpha = 0f)), startY = 0f, endY = h))
                val fold = Path().apply {
                    moveTo(w * 0.70f, h * 0.35f)
                    cubicTo(w * 0.78f, h * 0.29f, w * 0.88f, h * 0.45f, w * 0.96f, h * 0.82f)
                }
                drawPath(fold, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.35f), Color.White.copy(alpha = 0f)), startY = h * 0.3f, endY = h * 0.85f), style = Stroke(3.dp.toPx()))
            }
            HomeLayout.BLUE -> {
                val h = 230.dp.toPx()
                // Onda difuminada: un degradado radial sin bordes.
                val c = Offset(w * 0.98f, h * 0.30f)
                drawCircle(Brush.radialGradient(listOf(top.copy(alpha = 0.42f * strength), accent.copy(alpha = 0.18f * strength), accent.copy(alpha = 0f)), center = c, radius = w * 0.42f), radius = w * 0.42f, center = c)
            }
            HomeLayout.AMETHYST, HomeLayout.NEON -> drawCircle(
                Brush.radialGradient(listOf(accent.copy(alpha = 0.16f * strength), Color.Transparent), center = Offset(w * 0.85f, 0f), radius = w * 0.7f),
                radius = w * 0.7f, center = Offset(w * 0.85f, 0f),
            )
            else -> Unit
        }
    }
}
