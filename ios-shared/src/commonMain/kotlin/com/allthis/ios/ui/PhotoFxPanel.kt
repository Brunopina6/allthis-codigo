package com.allthis.ios.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.Radii
import com.allthis.ios.data.PhotoEdit
import com.allthis.ios.data.PhotoFrame
import com.allthis.ios.data.PhotoFx
import com.allthis.ios.data.PhotoOverlay
import com.allthis.ios.data.PhotoProject
import kotlin.math.roundToInt

/** Una muestra con su nombre: la propia foto con el filtro, el efecto o el marco. */
@Composable
internal fun SampleTile(img: ImageBitmap?, name: String, sel: Boolean, tag: String, onClick: () -> Unit) = Column(
    Modifier.clip(RoundedCornerShape(Radii.md)).pressable { if (!sel) onClick() }.semantics(mergeDescendants = true) { selected = sel; role = Role.Button }.padding(4.dp).testTag(tag),
    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
) {
    Box(Modifier.size(64.dp).clip(RoundedCornerShape(Radii.sm)).background(AllThisColors.SurfaceSubtle).border(if (sel) 3.dp else 1.dp, if (sel) AllThisColors.Sage else AllThisColors.Outline, RoundedCornerShape(Radii.sm))) {
        img?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
    Text(name, style = MaterialTheme.typography.labelMedium, color = if (sel) AllThisColors.SageDeep else AllThisColors.InkSoft, maxLines = 1)
}

/** Por grupos, cada uno en su orden. */
private val KINDS = listOf<PhotoOverlay?>(null) + PhotoOverlay.entries.sortedBy { it.group }
private val OVERLAYS = KINDS.map { (it?.name ?: "") to PhotoEdit(fx = PhotoFx(overlay = it)) }
private val FRAMES = (listOf<PhotoFrame?>(null) + PhotoFrame.entries).map { (it?.name ?: "") to PhotoEdit(fx = PhotoFx().with(it)) }

/** Luces, ambiente, texturas y pantallas, con su intensidad, y el grano. */
@Composable
internal fun OverlayPanel(p: PhotoProject, e: PhotoEdit, retry: Int, change: (PhotoEdit) -> Unit, commit: () -> Unit) {
    val x = e.fx; val samples by rememberSamples(p, retry, OVERLAYS, e.raw); fun set(n: PhotoFx) = change(e.copy(fx = n))
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        KINDS.forEach { o -> SampleTile(samples[o?.name ?: ""], o?.label ?: "Ninguno", x.overlay == o, "editor-luz-${o?.name?.lowercase() ?: "ninguna"}") { set(x.with(o)); commit() } }
    }
    val on = x.overlay != null
    EditorSlider("Intensidad", if (on) x.amount else 0f, 0f..1f, if (on) "${(x.amount * 100).roundToInt()} %" else "Elige un efecto", if (on) 0.8f else 0f, "editor-luz-intensidad", { if (on) set(x.copy(amount = it)) }, commit, reset = "Al 80 %", resetLabel = "Intensidad al 80 %")
    if (x.overlay?.random == true) SubtleButton("Otra disposición", { set(x.copy(seed = x.seed + 1)); commit() }, Modifier.padding(horizontal = 24.dp).heightIn(min = 48.dp).testTag("editor-luz-otra"), icon = AllThisIcons.Refresh)
    EditorSlider("Grano", x.grain, 0f..1f, "${(x.grain * 100).roundToInt()}", 0f, "editor-grano", { set(x.copy(grain = it)) }, commit)
    EditorSlider("Tamaño del grano", x.grainSize, 0f..1f, "${(x.grainSize * 100).roundToInt()} %", 0.3f, "editor-grano-tamano", { set(x.copy(grainSize = it)) }, commit, enabled = x.grain > 0, reset = null)
}

@Composable
internal fun FramePanel(p: PhotoProject, e: PhotoEdit, retry: Int, change: (PhotoEdit) -> Unit, commit: () -> Unit) {
    val x = e.fx; val samples by rememberSamples(p, retry, FRAMES, e.raw); fun set(n: PhotoFx) = change(e.copy(fx = n))
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        (listOf<PhotoFrame?>(null) + PhotoFrame.entries).forEach { f -> SampleTile(samples[f?.name ?: ""], f?.label ?: "Sin marco", x.frame == f, "editor-marco-${f?.name?.lowercase() ?: "ninguno"}") { set(x.with(f)); commit() } }
    }
    Text("El marco tapa el borde de la foto; no cambia su tamaño.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(horizontal = 36.dp))
    if (x.frame != null) {
        EditorSlider("Grosor", x.frameSize, 0f..1f, "${(x.frameSize * 100).roundToInt()} %", 0.4f, "editor-marco-grosor", { set(x.copy(frameSize = it)) }, commit, reset = "Al 40 %", resetLabel = "Grosor al 40 %")
        Swatches(x.frameColor, false, emptyList(), "editor-marco-color", inDesign = false) { c -> if (c != null) { set(x.copy(frameColor = c)); commit() } }
    }
}
