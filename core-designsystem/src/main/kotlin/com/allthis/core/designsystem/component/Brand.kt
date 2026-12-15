package com.allthis.core.designsystem.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Marca «A» de los temas nuevos: dos trazos redondeados que se cruzan en la cima, el delantero en el acento y el
 * trasero más claro (como en las propuestas del propietario).
 */
@Composable
fun AllThisAMark(size: Dp, front: Color, back: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val s = this.size.width
        val sw = s * 0.27f
        val apex = Offset(s * 0.5f, s * 0.2f)
        drawLine(
            Brush.linearGradient(listOf(back, back.copy(alpha = 0.75f)), start = apex, end = Offset(s * 0.86f, s * 0.84f)),
            apex, Offset(s * 0.84f, s * 0.82f), strokeWidth = sw, cap = StrokeCap.Round,
        )
        drawLine(
            Brush.linearGradient(listOf(front, front.copy(alpha = 0.92f)), start = Offset(s * 0.16f, s * 0.82f), end = apex),
            Offset(s * 0.18f, s * 0.82f), apex, strokeWidth = sw, cap = StrokeCap.Round,
        )
    }
}

/** Marca «A» y el nombre «AllThis» en letra de palo, para la cabecera de los temas nuevos. */
@Composable
fun AllThisBrand(front: Color, back: Color, nameColor: Color, modifier: Modifier = Modifier, markSize: Dp = 38.dp, fontSize: TextUnit = 30.sp) {
    Row(modifier.semantics(mergeDescendants = true) { contentDescription = "AllThis" }, verticalAlignment = Alignment.CenterVertically) {
        AllThisAMark(markSize, front, back)
        Spacer(Modifier.width(10.dp))
        com.allthis.core.designsystem.component.FitText("AllThis", TextStyle(fontSize = fontSize, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.6).sp), nameColor, oneLine = true)
    }
}

/** Logotipo del tema activo: Salvia lleva el círculo con la marca de verificación; el resto, la «A» de dos trazos. */
@Composable
fun AllThisThemeBrand(modifier: Modifier = Modifier, markSize: Dp = 38.dp, fontSize: TextUnit = 30.sp) {
    val c = com.allthis.core.designsystem.theme.AllThisColors
    if (com.allthis.core.designsystem.theme.ThemeState.current.layout == com.allthis.core.designsystem.theme.HomeLayout.SAGE) {
        Row(modifier.semantics(mergeDescendants = true) { contentDescription = "AllThis" }, verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.foundation.layout.Box(
                Modifier.size(markSize * 0.95f).clip(androidx.compose.foundation.shape.CircleShape).background(Brush.verticalGradient(listOf(c.AccentTop, c.Sage))),
                contentAlignment = Alignment.Center,
            ) { androidx.compose.material3.Icon(com.allthis.core.designsystem.icon.AllThisIcons.Check, null, tint = c.OnAccent, modifier = Modifier.size(markSize * 0.58f)) }
            Spacer(Modifier.width(10.dp))
            Text("AllThis", style = TextStyle(fontSize = fontSize * 0.93f, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp), color = c.Heading)
        }
    } else AllThisBrand(c.Sage, c.AccentTop.copy(alpha = 0.75f), c.Heading, modifier, markSize = markSize, fontSize = fontSize)
}

