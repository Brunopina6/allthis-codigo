package com.allthis.ios.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroidSize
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.FitText
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.Radii
import com.allthis.ios.data.ExportAsk
import com.allthis.ios.data.ExportState
import com.allthis.ios.data.PhotoExport
import com.allthis.ios.data.PhotoExporter

// Piezas del editor de fotos (y, más adelante, del de vídeo): todas toman los colores del tema y miden al menos 44 pt al tacto.

/** Botón de la barra de arriba: icono con su nombre debajo ([says]: el que se lee en voz alta, si ha de decir más). Con letra grande el nombre crece hasta [most] y no se quita nunca. */
@Composable
internal fun EditorAction(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, on: Boolean = false, mirrored: Boolean = false, says: String = label, named: Boolean = true, most: Float = 1.3f) {
    val tint = when { !enabled -> AllThisColors.InkMuted.copy(alpha = 0.55f); on -> AllThisColors.SageDeep; else -> AllThisColors.Ink }
    Column(
        modifier.widthIn(min = 48.dp).heightIn(min = 48.dp).clip(RoundedCornerShape(Radii.md))
            .then(if (on) Modifier.background(AllThisColors.SageContainer) else Modifier)
            .pressable(enabled, onClick = onClick)
            .semantics { contentDescription = says; role = Role.Button; if (on) stateDescription = "Activado"; if (!enabled) stateDescription = "No disponible" }
            .padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp).then(if (mirrored) Modifier.scale(-1f, 1f) else Modifier))
        if (named) UpTo(most) { Text(label, style = MaterialTheme.typography.labelSmall, color = tint, maxLines = 1, softWrap = false, modifier = Modifier.clearAndSetSemantics {}) }
    }
}

private const val TAB_MAX_SCALE = 1.25f
/** Con cinco grupos cada uno tiene menos sitio. */
private const val TAB_MAX_SCALE_5 = 1.05f
/** Con seis y poco ancho, lo justo para que el nombre más largo quepa y todos salgan del mismo tamaño. */
private const val TAB_MAX_SCALE_6 = 0.78f

/** Un grupo de herramientas de la barra de abajo. */
internal data class EditorTab(val key: String, val label: String, val icon: ImageVector)

@Composable
internal fun EditorTabs(tabs: List<EditorTab>, selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.fillMaxWidth()) { val most = if (tabs.size > 5 && maxWidth < 380.dp) TAB_MAX_SCALE_6 else if (tabs.size > 4) TAB_MAX_SCALE_5 else TAB_MAX_SCALE
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        tabs.forEach { t ->
            val sel = t.key == selected
            val tint = if (sel) AllThisColors.SageDeep else AllThisColors.InkSoft
            Column(
                Modifier.weight(1f).heightIn(min = 52.dp).clip(RoundedCornerShape(Radii.md))
                    .background(if (sel) AllThisColors.SageContainer else Color.Transparent)
                    .pressable(role = Role.Tab) { onSelect(t.key) }
                    .semantics(mergeDescendants = true) { this.selected = sel }
                    .padding(horizontal = 1.dp, vertical = 6.dp).testTag("editor-grupo-${t.key}"),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
            ) {
                Icon(t.icon, null, tint = tint, modifier = Modifier.size(22.dp))
                // El nombre crece hasta donde caben todos en 320 pt, todos con el mismo tamaño (como la barra de pestañas del iPhone).
                val d = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale.coerceAtMost(most))) {
                    FitText(t.label, MaterialTheme.typography.labelMedium.copy(fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium), tint, oneLine = true)
                }
            }
        }
    } }
}

/** Fila de opciones que se desplaza de lado (no salta a otra línea: la vista previa no cambia de tamaño al elegir). */
@Composable
internal fun <T> ToolChips(options: List<T>, selected: T?, label: (T) -> String, tag: (T) -> String, onSelect: (T) -> Unit, modifier: Modifier = Modifier, /** Cómo se dice, si leído tal cual no se entiende. */ says: ((T) -> String)? = null) {
    Row(modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o ->
            val sel = o == selected
            Box(
                Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(Radii.pill))
                    .background(if (sel) AllThisColors.SageContainer else AllThisColors.Surface)
                    .border(1.dp, if (sel) AllThisColors.Sage else AllThisColors.Outline, RoundedCornerShape(Radii.pill))
                    .pressable { onSelect(o) }
                    .semantics { this.selected = sel; role = Role.Button; says?.let { contentDescription = it(o) } }
                    .padding(horizontal = 16.dp, vertical = 8.dp).testTag(tag(o)),
                contentAlignment = Alignment.Center,
            ) { Text(label(o), if (says == null) Modifier else Modifier.clearAndSetSemantics { }, style = MaterialTheme.typography.labelLarge, color = if (sel) AllThisColors.SageDeep else AllThisColors.InkSoft, maxLines = 1) }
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
    reset: String? = "Quitar", resetLabel: String = "Quitar $label",
    /** Con [step], un botón a cada lado para ir de poco en poco: el dedo no acierta un píxel ni un grado. */
    step: Float? = null,
    /** Nombre y valor caben siempre en una línea. */
    short: Boolean = false,
) {
    // Con letra grande el nombre va en su propia línea: al lado del valor y del botón se partiría por la mitad.
    val stacked = !short && LocalDensity.current.fontScale >= 1.4f
    Column(modifier.fillMaxWidth().padding(horizontal = if (step == null) 36.dp else 20.dp)) {
        if (stacked) Text(label, style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (stacked) Spacer(Modifier.weight(1f))
            else Text(label, style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
            Text(text, style = MaterialTheme.typography.titleSmall, color = AllThisColors.InkSoft, textAlign = TextAlign.End, modifier = Modifier.testTag("$tag-valor"))
            if (reset != null) SubtleButton(reset, { onChange(default); onDone() }, Modifier.heightIn(min = 44.dp).semantics { contentDescription = resetLabel }.testTag("$tag-quitar"), enabled = enabled && value != default)
        }
        val slider: @Composable (Modifier) -> Unit = { m ->
            Slider(
                value = value, onValueChange = onChange, onValueChangeFinished = onDone, valueRange = range, enabled = enabled,
                modifier = m.heightIn(min = 44.dp).semantics { contentDescription = label; stateDescription = text }.testTag(tag),
                colors = SliderDefaults.colors(thumbColor = AllThisColors.SageDark, activeTrackColor = AllThisColors.Sage, inactiveTrackColor = AllThisColors.Outline),
            )
        }
        if (step == null) slider(Modifier.fillMaxWidth())
        else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StepButton("−", "$label, un poco menos", "$tag-menos", enabled && value > range.start) { onChange((value - step).coerceIn(range)); onDone() }
            slider(Modifier.weight(1f))
            StepButton("+", "$label, un poco más", "$tag-mas", enabled && value < range.endInclusive) { onChange((value + step).coerceIn(range)); onDone() }
        }
    }
}

@Composable
private fun StepButton(sign: String, label: String, tag: String, enabled: Boolean, onClick: () -> Unit) = Box(
    Modifier.size(44.dp).clip(CircleShape).background(AllThisColors.SurfaceSubtle).pressable(enabled, onClick = onClick)
        .semantics { contentDescription = label; role = Role.Button; if (!enabled) stateDescription = "No disponible" }.testTag(tag),
    contentAlignment = Alignment.Center,
) {
    // El signo no crece con la letra grande: el botón ya mide 44 pt y no cabría.
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale.coerceAtMost(1.25f))) {
        Text(sign, style = MaterialTheme.typography.titleLarge, color = if (enabled) AllThisColors.SageDeep else AllThisColors.InkMuted.copy(alpha = 0.55f), modifier = Modifier.clearAndSetSemantics {})
    }
}

/** Aviso de que lo último no se ha podido guardar, siempre a la vista hasta que se guarde. */
@Composable
internal fun SaveErrorRow(error: String?, retry: () -> Unit) {
    if (error != null) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(error, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }.testTag("editor-sin-guardar"))
        SubtleButton("Reintentar", retry, Modifier.testTag("editor-guardar-otra-vez"))
    }
}

/** El resultado de exportar, dicho también con otro grupo abierto (o al volver tras el bloqueo de la app). */
@Composable
internal fun ExportOutcomeRow(state: ExportState?, onSee: () -> Unit) {
    val outcome = when (state) { is ExportState.Done -> state.text; is ExportState.Failed -> state.text.takeIf { it != PhotoExport.CANCELLED }; else -> null }
    if (outcome != null) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(outcome, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }.testTag("editor-resultado"))
        SubtleButton("Ver", onSee, Modifier.semantics { contentDescription = "Ver la exportación" }.testTag("editor-resultado-ver"))
    }
}

/** Cómo va la exportación de lo que está abierto, dentro del grupo Exportar. */
@Composable
internal fun ExportStatus(state: ExportState?, busy: Boolean, retry: (ExportAsk) -> Unit) {
    if (busy && state !is ExportState.Working) Text("Se está exportando otro proyecto. Espera a que termine.", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("editor-exportando-otro"))
    when (state) {
        null, is ExportState.Ready -> Unit
        is ExportState.Working -> Column(Modifier.fillMaxWidth().testTag("editor-exportando")) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(state.text, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite })
                if (state.canCancel) SubtleButton("Cancelar", { PhotoExporter.cancel() }, Modifier.testTag("editor-cancelar"))
            }
            LinearProgressIndicator(Modifier.fillMaxWidth(), color = AllThisColors.Sage, trackColor = AllThisColors.Outline)
        }
        is ExportState.Done -> Text(state.text, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.SageDeep, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("editor-exportada"))
        is ExportState.Failed -> Row(verticalAlignment = Alignment.CenterVertically) {
            Text(state.text, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }.testTag("editor-exportar-fallo"))
            SubtleButton("Reintentar", { retry(state.request) }, Modifier.testTag("editor-exportar-reintentar"), enabled = !busy)
        }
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
    val move by rememberUpdatedState(onMove); val done by rememberUpdatedState(onDone); val back = com.allthis.ios.LocalBackOverrides.current
    if (!enabled) return this
    return pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            var changed = false; var pan = Offset.Zero; var zoom = 1f
            try { do {
                val ev = awaitPointerEvent()
                pan += ev.calculatePan(); zoom *= ev.calculateZoom()
                // Un toque que tiembla no es arrastrar. Al pasar de ahí se recupera lo andado: el dedo no pierde la imagen.
                if (!changed && pan.getDistance() <= viewConfiguration.touchSlop && kotlin.math.abs(1f - zoom) * ev.calculateCentroidSize(useCurrent = false) <= viewConfiguration.touchSlop) continue
                if (pan != Offset.Zero || zoom != 1f) {
                    // Desde el borde de la pantalla, el mismo dedo no puede además volver atrás.
                    changed = true; back.busy = true
                    move(pan.x / size.width, pan.y / size.height, zoom); pan = Offset.Zero; zoom = 1f
                    ev.changes.forEach { if (it.positionChanged()) it.consume() }
                }
            } while (ev.changes.any { it.pressed }) } finally {
                // También si se corta a medias, por ejemplo al girar el iPhone.
                if (changed) { back.busy = false; done() }
            }
        }
    }
}
