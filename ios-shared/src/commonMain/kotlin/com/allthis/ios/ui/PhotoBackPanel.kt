package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.PhotoBacks
import com.allthis.ios.data.PhotoPicker
import com.allthis.ios.data.ZonePhoto
import kotlin.math.roundToInt

// Editor de fotos, bloque 2e: otra foto dentro de una zona. Lo que se hace arrastrándola también está aquí, con deslizadores.

/** Cómo va la foto que se ha pedido para [id], o por qué no ha llegado. Verdadero si se está trayendo una, para el proyecto que sea. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun backStatus(id: String): Boolean {
    val s by PhotoBacks.state.collectOnUi()
    if (s.adding == id) FlowRow(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(20.dp), color = AllThisColors.Sage, strokeWidth = 2.dp)
        Text("Trayendo la foto…", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("editor-fondo-llegando"))
        if (s.receiving) SubtleButton("Cancelar", { PhotoPicker.cancel() }, Modifier.heightIn(min = 48.dp).testTag("editor-fondo-cancelar"))
    }
    // Para otro: aquí no se puede pedir ninguna hasta que llegue, y se dice.
    else if (s.adding != null) Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp)) {
        Text("Se está trayendo una foto para otro proyecto. Hasta que llegue no se puede pedir otra.", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.testTag("editor-fondo-otro-proyecto"))
        if (s.receiving) SubtleButton("Cancelar esa foto", { PhotoPicker.cancel() }, Modifier.heightIn(min = 48.dp).testTag("editor-fondo-cancelar"))
    }
    s.messages[id]?.let { Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp)) {
        Text(it, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("editor-fondo-error"))
        SubtleButton("Cerrar", { PhotoBacks.say(id, null) }, Modifier.heightIn(min = 48.dp).testTag("editor-fondo-error-cerrar"))
    } }
    return s.adding != null
}

/** Colocar la foto [f] en un marco de proporción [ratio]. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BackPlace(f: ZonePhoto, ratio: Float, busy: Boolean, set: (ZonePhoto) -> Unit, commit: () -> Unit, onOther: () -> Unit, onRemove: () -> Unit) {
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        SubtleButton("Cambiar la foto", onOther, Modifier.heightIn(min = 48.dp).testTag("editor-fondo-otra"), enabled = !busy)
        SubtleButton("Quitar la foto", onRemove, Modifier.heightIn(min = 48.dp).testTag("editor-fondo-quitar"))
    }
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        SubtleButton("Girar a la izquierda", { set(f.turned(false)); commit() }, Modifier.heightIn(min = 48.dp).testTag("editor-fondo-izquierda"), icon = AllThisIcons.Undo)
        SubtleButton("Girar a la derecha", { set(f.turned(true)); commit() }, Modifier.heightIn(min = 48.dp).testTag("editor-fondo-derecha"), icon = AllThisIcons.Refresh)
        SubtleButton("Espejo", { set(f.mirrored()); commit() }, Modifier.heightIn(min = 48.dp).testTag("editor-fondo-espejo"), icon = AllThisIcons.Swap)
    }
    EditorSlider("Enderezar", f.straighten, -45f..45f, "${signed(f.straighten.roundToInt())}°", 0f, "editor-fondo-enderezar", { set(f.copy(straighten = it).clamped()) }, commit, step = 1f)
    EditorSlider("Ampliar la foto", f.zoom, 1f..ZonePhoto.MAX, "${(f.zoom * 100).roundToInt()} %", 1f, "editor-fondo-zoom", { set(f.moved(0f, 0f, it / f.zoom, ratio)) }, commit)
    // Si por ese lado no sobra nada, no hay nada que mover: se dice.
    val (w, h) = f.span(ratio); val roomX = w - 1 > 0.001f; val roomY = h - 1 > 0.001f
    EditorSlider("Qué parte se ve, de lado", f.cx, 0f..1f, if (roomX) "${(f.cx * 100).roundToInt()} %" else "Sin margen", 0.5f, "editor-fondo-x", { set(f.copy(cx = it)) }, commit, reset = null, step = 0.01f, enabled = roomX)
    EditorSlider("Qué parte se ve, de alto", f.cy, 0f..1f, if (roomY) "${(f.cy * 100).roundToInt()} %" else "Sin margen", 0.5f, "editor-fondo-y", { set(f.copy(cy = it)) }, commit, reset = null, step = 0.01f, enabled = roomY)
}
