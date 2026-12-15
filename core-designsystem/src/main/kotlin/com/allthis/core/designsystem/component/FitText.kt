package com.allthis.core.designsystem.component

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.isSpecified

/** Con esta ampliación de letra (Ajustes del teléfono) los textos cortos dejan de caber en una línea y se reparten en más. */
const val LARGE_FONT = 1.3f

/**
 * Texto que no se corta a media palabra con la letra grande: se encoge lo justo para que quepa la palabra más larga o, con
 * [oneLine], el texto entero. Con la letra normal y sitio suficiente se ve igual que siempre.
 */
@Composable
fun FitText(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier, oneLine: Boolean = false) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(modifier) {
        val room = constraints.maxWidth
        val fitted = remember(text, style, room, density, oneLine) {
            val widest = (if (oneLine) listOf(text) else text.split(' ')).maxOfOrNull { measurer.measure(it, style, softWrap = false, maxLines = 1).size.width } ?: 0
            if (!constraints.hasBoundedWidth || widest <= room || widest == 0) style
            else (room.toFloat() / widest * 0.97f).let { k -> style.copy(fontSize = style.fontSize * k, lineHeight = if (style.lineHeight.isSpecified) style.lineHeight * k else style.lineHeight) }
        }
        Text(text, style = fitted, color = color, maxLines = if (oneLine) 1 else 3, softWrap = !oneLine, overflow = if (oneLine) TextOverflow.Clip else TextOverflow.Ellipsis)
    }
}
