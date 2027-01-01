package com.allthis.ios.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.VideoBeat

/** Las marcas de ritmo del audio elegido: se pone en marcha y se toca con su compás. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BeatPanel(desk: VideoDesk) {
    val m = desk.sound ?: return Aside("Elige un audio en su fila.", "ritmo-no")
    // Lo tocado de una vez es un solo paso: se guarda al parar, al acabarse el vídeo o al salir.
    LaunchedEffect(desk.playing) { if (!desk.playing) desk.settle() }; DisposableEffect(desk) { onDispose { desk.settle() } }
    val times = desk.beats; val own = desk.beatHere; val close = if (desk.playing || own != null) 0 else desk.beatsClose; val full = m.beats.size >= VideoBeat.MOST; val can = desk.canBeat; val hidden = m.beats.count { it !in m.from until m.to }; var said by remember(m.id) { mutableStateOf<Pair<Any, String>?>(null) }
    TapPad(if (desk.playing) "Toca con cada golpe" else if (own != null) "Aquí ya hay una marca" else if (close > 1) "Aquí no cabe otra: hay dos muy cerca" else if (close == 1) "Traer aquí la marca de al lado" else "Marcar aquí", can && (desk.playing || own == null && close < 2)) { desk.beat() }
    Aside(if (full) "Ya hay ${VideoBeat.MOST} marcas, que son las que caben." else if (!can && !desk.playing) "Aquí no suena este audio. Lleva el vídeo a un momento en que se oiga." else if (times.isEmpty()) "Pon el vídeo en marcha y toca el botón con cada golpe. También puedes pararlo y marcar donde esté." else if (times.size == 1) "Hay una marca en lo que se oye." else "Hay ${times.size} marcas en lo que se oye.", "ritmo-cuenta")
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (times.isNotEmpty()) {
            SubtleButton("Anterior", { desk.toBeat(false) }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Ir a la marca anterior" }.testTag("ritmo-antes"), icon = Icons.Outlined.SkipPrevious, enabled = desk.beatBefore != null)
            SubtleButton("Siguiente", { desk.toBeat(true) }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Ir a la marca siguiente" }.testTag("ritmo-despues"), icon = Icons.Outlined.SkipNext, enabled = desk.beatAfter != null)
        }
        if (own != null && !desk.playing) SubtleButton("Quitar esta", { desk.unbeat() }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Quitar la marca donde va el vídeo" }.testTag("ritmo-quitar"), icon = AllThisIcons.Delete)
        if (m.beats.isNotEmpty()) SubtleButton("Quitar todas", { desk.unbeat(true) }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Quitar todas las marcas de este audio" }.testTag("ritmo-todas"))
    }
    if (m.beats.isNotEmpty()) {
        FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SubtleButton("Todas antes", { desk.slideBeats(-1) }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Adelantar todas las marcas un fotograma" }.testTag("ritmo-adelantar"), icon = Icons.Outlined.Remove, enabled = m.beats.first() >= desk.frame)
            SubtleButton("Todas después", { desk.slideBeats(1) }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Atrasar todas las marcas un fotograma" }.testTag("ritmo-atrasar"), icon = Icons.Outlined.Add)
        }
        Aside("Al tocar se suele llegar un poco tarde, y más con auriculares sin cable. Si van todas igual de tarde, adelántalas." + if (m.beats.first() < desk.frame) " La primera ya está al principio del audio: no se pueden adelantar más." else "", "ritmo-tarde")
    }
    if (times.isNotEmpty() && desk.edit.clips.size > 1) {
        SubtleButton("Llevar los cortes a las marcas", { said = desk.cutsToBeats().let { desk.edit to it } }, Modifier.heightIn(min = 48.dp).padding(horizontal = 16.dp).testTag("ritmo-cortes"), icon = Icons.Outlined.ContentCut)
        Aside(said?.takeIf { it.first == desk.edit }?.second ?: "Alarga o acorta el final de cada trozo para que el corte caiga en la marca más cercana de este audio. Se puede deshacer.", "ritmo-dicho")
    }
    if (hidden > 0) Aside(if (hidden == 1) "Hay una marca en la parte recortada." else "Hay $hidden marcas en la parte recortada.", "ritmo-recortadas")
    Aside("Las marcas no se oyen ni salen en el vídeo. Al mover un corte, un texto, otro audio o un vídeo de encima, encajan en ellas.", "ritmo-nota")
}

/** Marca al poner el dedo, no al levantarlo: si no, todas llegarían tarde. */
@Composable
private fun TapPad(text: String, on: Boolean, tap: () -> Boolean) {
    var down by remember { mutableStateOf(false) }; val haptic = LocalHapticFeedback.current; val c = AllThisColors; val go by androidx.compose.runtime.rememberUpdatedState(tap)
    Box(Modifier.fillMaxWidth().padding(horizontal = 24.dp).clip(RoundedCornerShape(20.dp)).background(if (!on) c.SurfaceSubtle else if (down) c.SageDeep else c.SageDark).heightIn(min = 72.dp)
        .then(if (!on) Modifier else Modifier.pointerInput(Unit) { awaitPointerEventScope { try { while (true) { val ev = awaitPointerEvent()
            // Cada dedo es un golpe, aunque el anterior siga puesto: con los dos pulgares se pisan.
            for (ch in ev.changes) { if (ch.changedToDown() && go()) haptic.performHapticFeedback(HapticFeedbackType.LongPress); ch.consume() }; down = ev.changes.any { it.pressed } } } finally { down = false } } })
        .semantics(mergeDescendants = true) { role = Role.Button; if (on) onClick { go() } else disabled() }.testTag("ritmo-marcar"), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.titleMedium, color = if (on) c.OnAccent else c.InkMuted, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) }
}
