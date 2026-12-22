package com.allthis.ios.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.FitText
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.Radii

// Piezas del editor de fotos (y, más adelante, del de vídeo): todas toman los colores del tema y miden al menos 44 pt al tacto.

/** Botón de la barra de arriba: icono con su nombre debajo. Con letra muy grande solo cabe el icono; el nombre lo sigue diciendo VoiceOver. */
@Composable
internal fun EditorAction(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, on: Boolean = false, mirrored: Boolean = false) {
    val showLabel = LocalDensity.current.fontScale < 1.4f
    val tint = when { !enabled -> AllThisColors.InkMuted.copy(alpha = 0.55f); on -> AllThisColors.SageDeep; else -> AllThisColors.Ink }
    Column(
        modifier.widthIn(min = 48.dp).heightIn(min = 48.dp).clip(RoundedCornerShape(Radii.md))
            .then(if (on) Modifier.background(AllThisColors.SageContainer) else Modifier)
            .pressable(enabled, onClick)
            .semantics { contentDescription = label; role = Role.Button; if (on) stateDescription = "Activado"; if (!enabled) stateDescription = "No disponible" }
            .padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp).then(if (mirrored) Modifier.scale(-1f, 1f) else Modifier))
        if (showLabel) Text(label, style = MaterialTheme.typography.labelSmall, color = tint, maxLines = 1, modifier = Modifier.clearAndSetSemantics {})
    }
}

private const val TAB_MAX_SCALE = 1.25f

/** Un grupo de herramientas de la barra de abajo. */
internal data class EditorTab(val key: String, val label: String, val icon: ImageVector)

@Composable
internal fun EditorTabs(tabs: List<EditorTab>, selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        tabs.forEach { t ->
            val sel = t.key == selected
            val tint = if (sel) AllThisColors.SageDeep else AllThisColors.InkSoft
            Column(
                Modifier.weight(1f).heightIn(min = 52.dp).clip(RoundedCornerShape(Radii.md))
                    .background(if (sel) AllThisColors.SageContainer else Color.Transparent)
                    .pressable { onSelect(t.key) }
                    .semantics(mergeDescendants = true) { role = Role.Tab; this.selected = sel }
                    .padding(horizontal = 1.dp, vertical = 6.dp).testTag("editor-grupo-${t.key}"),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
            ) {
                Icon(t.icon, null, tint = tint, modifier = Modifier.size(22.dp))
                // El nombre crece hasta donde caben los cuatro en 320 pt, todos con el mismo tamaño (como la barra de pestañas del iPhone).
                val d = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale.coerceAtMost(TAB_MAX_SCALE))) {
                    FitText(t.label, MaterialTheme.typography.labelMedium.copy(fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium), tint, oneLine = true)
                }
            }
        }
    }
}

/** Fila de opciones que se desplaza de lado (no salta a otra línea: la vista previa no cambia de tamaño al elegir). */
@Composable
internal fun <T> ToolChips(options: List<T>, selected: T?, label: (T) -> String, tag: (T) -> String, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o ->
            val sel = o == selected
            Box(
                Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(Radii.pill))
                    .background(if (sel) AllThisColors.SageContainer else AllThisColors.Surface)
                    .border(1.dp, if (sel) AllThisColors.Sage else AllThisColors.Outline, RoundedCornerShape(Radii.pill))
                    .pressable { onSelect(o) }
                    .semantics { this.selected = sel; role = Role.Button }
                    .padding(horizontal = 16.dp, vertical = 8.dp).testTag(tag(o)),
                contentAlignment = Alignment.Center,
            ) { Text(label(o), style = MaterialTheme.typography.labelLarge, color = if (sel) AllThisColors.SageDeep else AllThisColors.InkSoft, maxLines = 1) }
        }
    }
}

/**
 * Deslizador con nombre, valor y «Restablecer». El margen de los lados deja libre el borde de la pantalla: arrastrar desde el mínimo
 * no se confunde con el gesto de volver.
 */
@Composable
internal fun EditorSlider(
    label: String, value: Float, range: ClosedFloatingPointRange<Float>, text: String, default: Float, tag: String,
    onChange: (Float) -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    reset: String = "Quitar", resetLabel: String = "Quitar $label",
) {
    // Con letra grande el nombre va en su propia línea: al lado del valor y del botón se partiría por la mitad.
    val stacked = LocalDensity.current.fontScale >= 1.4f
    Column(modifier.fillMaxWidth().padding(horizontal = 36.dp)) {
        if (stacked) Text(label, style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (stacked) Spacer(Modifier.weight(1f))
            else Text(label, style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
            Text(text, style = MaterialTheme.typography.titleSmall, color = AllThisColors.InkSoft, textAlign = TextAlign.End, modifier = Modifier.testTag("$tag-valor"))
            SubtleButton(reset, { onChange(default); onDone() }, Modifier.semantics { contentDescription = resetLabel }.testTag("$tag-quitar"), enabled = enabled && value != default)
        }
        Slider(
            value = value, onValueChange = onChange, onValueChangeFinished = onDone, valueRange = range, enabled = enabled,
            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).semantics { contentDescription = label; stateDescription = text }.testTag(tag),
            colors = SliderDefaults.colors(thumbColor = AllThisColors.SageDark, activeTrackColor = AllThisColors.Sage, inactiveTrackColor = AllThisColors.Outline),
        )
    }
}

/** Guía de tercios encima de la foto mientras se recorta o se endereza. */
@Composable
internal fun ThirdsGrid(modifier: Modifier = Modifier) = Canvas(modifier) {
    for (i in 1..2) {
        // Línea clara con otra oscura al lado: se ve sobre cualquier foto.
        val x = size.width * i / 3; val y = size.height * i / 3; val w = 1.dp.toPx()
        drawLine(Color.Black.copy(alpha = 0.35f), Offset(x + w, 0f), Offset(x + w, size.height), w)
        drawLine(Color.White.copy(alpha = 0.8f), Offset(x, 0f), Offset(x, size.height), w)
        drawLine(Color.Black.copy(alpha = 0.35f), Offset(0f, y + w), Offset(size.width, y + w), w)
        drawLine(Color.White.copy(alpha = 0.8f), Offset(0f, y), Offset(size.width, y), w)
    }
}

/**
 * Mover y ampliar el recorte con los dedos. [onMove] recibe lo arrastrado en partes del tamaño que se ve y cuánto se ha ampliado;
 * [onDone], al levantar los dedos si ha cambiado algo.
 */
@Composable
internal fun Modifier.cropGestures(enabled: Boolean, onMove: (dx: Float, dy: Float, zoom: Float) -> Unit, onDone: () -> Unit): Modifier {
    val move by rememberUpdatedState(onMove); val done by rememberUpdatedState(onDone)
    if (!enabled) return this
    return pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            var changed = false
            do {
                val ev = awaitPointerEvent()
                val pan = ev.calculatePan(); val zoom = ev.calculateZoom()
                if (pan != Offset.Zero || zoom != 1f) {
                    changed = true
                    move(pan.x / size.width, pan.y / size.height, zoom)
                    ev.changes.forEach { if (it.positionChanged()) it.consume() }
                }
            } while (ev.changes.any { it.pressed })
            if (changed) done()
        }
    }
}
