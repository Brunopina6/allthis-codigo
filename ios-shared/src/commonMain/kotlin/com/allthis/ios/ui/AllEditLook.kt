package com.allthis.ios.ui

import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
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

/** Cuentas de color del acabado, y los dibujos de AllEdit. */
internal object AllEditLook {
    fun mix(a: Color, b: Color, f: Float) = Color(a.red + (b.red - a.red) * f, a.green + (b.green - a.green) * f, a.blue + (b.blue - a.blue) * f)

    fun contrast(a: Color, b: Color): Double {
        fun k(v: Float) = if (v <= 0.03928f) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        fun light(c: Color) = 0.2126 * k(c.red) + 0.7152 * k(c.green) + 0.0722 * k(c.blue)
        val x = light(a); val y = light(b); return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05)
    }

    /** Contraste mínimo de lo escrito. */
    const val LEAST = 4.5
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
