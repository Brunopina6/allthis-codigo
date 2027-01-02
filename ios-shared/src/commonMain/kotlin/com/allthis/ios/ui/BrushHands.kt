package com.allthis.ios.ui

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import kotlin.math.roundToInt

/** Pintar sin arrastrar, para VoiceOver o para ir fino: se lleva el círculo a su sitio y un botón deja un punto. [x] e [y], tal como se ven, de 0 a 1. */
@Composable
internal fun BrushHands(shown: Boolean, x: Float, y: Float, erase: Boolean, tag: String, enabled: Boolean, onShown: (Boolean) -> Unit, onMove: (Float, Float) -> Unit, step: Float = 0.01f, onDab: () -> Unit) {
    SubtleButton(if (shown) "Ocultar los mandos" else "Pintar con mandos", { onShown(!shown) }, Modifier.padding(horizontal = 12.dp).heightIn(min = 48.dp).testTag("$tag-mandos"), icon = AllThisIcons.Tune)
    if (!shown) return
    EditorSlider("Izquierda o derecha", x, 0f..1f, place(x, step), 0.5f, "$tag-x", { onMove(it, y) }, {}, reset = null, step = step)
    EditorSlider("Arriba o abajo", y, 0f..1f, place(y, step), 0.5f, "$tag-y", { onMove(x, it) }, {}, reset = null, step = step)
    SubtleButton(if (erase) "Borrar aquí" else "Pintar aquí", onDab, Modifier.padding(horizontal = 12.dp).heightIn(min = 48.dp).testTag("$tag-aqui"), icon = AllThisIcons.Add, enabled = enabled)
}

/** Con pasos de menos de un 1 %, también las décimas: si no, parecería que no se mueve. */
private fun place(v: Float, step: Float) = (v * 1000).roundToInt().let { if (step >= 0.01f || it % 10 == 0) "${(it + 5) / 10} %" else "${it / 10},${it % 10} %" }
