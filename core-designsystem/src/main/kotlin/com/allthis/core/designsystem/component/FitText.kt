package com.allthis.core.designsystem.component

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.isSpecified

/** Con esta ampliación de letra (Ajustes del teléfono) los textos cortos dejan de caber en una línea y se reparten en más. */
const val LARGE_FONT = 1.3f

/**
 * Texto que no se corta a media palabra con la letra grande: se encoge lo justo para que quepa la palabra más larga o, con
 * [oneLine], el texto entero. Con la letra normal y sitio suficiente se ve igual que siempre. [heading]: título de la pantalla
 * (va en el propio texto: puesto en la caja de fuera, VoiceOver no lo encuentra).
 */
@Composable
fun FitText(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier, oneLine: Boolean = false, heading: Boolean = false) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(modifier) {
        val room = constraints.maxWidth
        val fitted = remember(text, style, room, density, oneLine) {
            val widest = (if (oneLine) listOf(text) else text.split(' ')).maxOfOrNull { measurer.measure(it, style, softWrap = false, maxLines = 1).size.width } ?: 0
            if (!constraints.hasBoundedWidth || widest <= room || widest == 0) style
            else (room.toFloat() / widest * 0.97f).let { k -> style.copy(fontSize = style.fontSize * k, lineHeight = if (style.lineHeight.isSp) style.lineHeight * k else style.lineHeight) }
        }
        Text(text, if (heading && text.isNotBlank()) Modifier.semantics { heading() } else Modifier, style = fitted, color = color, maxLines = if (oneLine) 1 else 3, softWrap = !oneLine, overflow = if (oneLine) TextOverflow.Clip else TextOverflow.Ellipsis)
    }
}

/** Lo mínimo a lo que se encoge un texto para no partir una palabra: con la letra del iPhone ampliada nunca baja de 0,8 veces la normal. Una dirección web larguísima sí se parte. */
private fun smallest(fontScale: Float) = minOf(0.6f, 0.8f / fontScale)

/** Letra del teléfono tan grande que una fila con icono, nombre y botones ya no cabe a lo ancho: se apila. */
@Composable
fun stacked(): Boolean = LocalDensity.current.fontScale >= 1.4f

/** Campos de un formulario en la misma fila (`FlowRow`): los que quepan o, con la letra muy grande, uno por fila para que se lea su nombre. */
@Composable
fun perRow(): Int = if (stacked()) 1 else Int.MAX_VALUE

/** Lo que ya se encogió (solo se toca al dibujar, en el hilo de la pantalla). */
private val shrunk = HashMap<Triple<String, TextStyle, Density>, Float>()

/** Trozos entre los que sí se puede saltar de línea: espacios y detrás de un guion («Barcelona-/Madrid»). */
internal fun pieces(text: String): List<String> = text.split(' ', '\n').flatMap { w -> w.split('-').let { p -> p.mapIndexed { i, x -> if (i < p.lastIndex) "$x-" else x } } }

/**
 * Texto normal que no parte una palabra entre dos líneas («Herramienta/s»): si la más larga no cabe, encoge la letra lo justo.
 * A diferencia de [FitText] mide después de colocarse, así que sirve dentro de botones, filas y diálogos que preguntan su tamaño.
 */
@Composable
fun WordText(
    text: String, modifier: Modifier = Modifier, style: TextStyle = LocalTextStyle.current, color: Color = Color.Unspecified,
    maxLines: Int = Int.MAX_VALUE, overflow: TextOverflow = TextOverflow.Clip, textAlign: TextAlign? = null,
) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    // Se empieza por lo que ya se midió para ese texto: al volver a verse en una lista no se pinta un instante partido.
    val seen = Triple(text, style, density)
    var k by remember(seen) { mutableFloatStateOf(shrunk[seen] ?: 1f) }
    val fitted = if (k == 1f || !style.fontSize.isSpecified) style else style.copy(fontSize = style.fontSize * k, lineHeight = if (style.lineHeight.isSp) style.lineHeight * k else style.lineHeight)
    Text(text, modifier, color = color, style = fitted, maxLines = maxLines, overflow = overflow, textAlign = textAlign, onTextLayout = { r ->
        // Con una sola línea no hay nada partido: así casi nunca se mide dos veces.
        if (r.lineCount > 1 || k < 1f) {
            val room = r.layoutInput.constraints.maxWidth
            val widest = pieces(text).maxOf { measurer.measure(it, style, softWrap = false, maxLines = 1).size.width }
            val next = if (widest <= room || room <= 0) 1f else (room.toFloat() / widest * 0.97f).coerceAtLeast(smallest(density.fontScale))
            if (kotlin.math.abs(next - k) > 0.004f) { k = next; if (shrunk.size > 400) shrunk.clear(); shrunk[seen] = next }
        }
    })
}
