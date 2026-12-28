package com.allthis.ios.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.PhotoDetail
import com.allthis.ios.data.PhotoEdit
import kotlin.math.roundToInt

internal enum class EffectSection(val label: String) { FILTERS("Filtros"), OVERLAY("Luces y texturas"), FRAME("Marcos"), DETAIL("Detalle"), VIGNETTE("Viñeta"), LOOKS("Mis ajustes");
    /** Las que se abren con la misma herramienta de la fila de abajo. */
    val together: List<EffectSection> get() = when (this) { FILTERS, LOOKS -> listOf(FILTERS, LOOKS); OVERLAY, VIGNETTE -> listOf(OVERLAY, VIGNETTE); else -> listOf(this) }
    val tool: String get() = when (this) { FILTERS, LOOKS -> "Filtros"; OVERLAY, VIGNETTE -> "Efectos"; else -> label }
}

/** Las fichas de Efectos; un punto en el nombre dice dónde hay algo cambiado. */
@Composable
internal fun EffectSections(e: PhotoEdit, section: EffectSection, onSection: (EffectSection) -> Unit) = if (section.together.size < 2) Unit else ToolChips(section.together, section, { s ->
    val on = when (s) { EffectSection.FILTERS -> e.filter != null; EffectSection.OVERLAY -> e.fx.overlay != null || e.fx.grain > 0; EffectSection.FRAME -> e.fx.frame != null; EffectSection.DETAIL -> e.detail.sharpen + e.detail.noise > 0; EffectSection.VIGNETTE -> e.detail.vignette != 0f; EffectSection.LOOKS -> false }
    if (on) "${s.label} •" else s.label
}, { "editor-efecto-${it.name.lowercase()}" }, onSection)

@Composable
internal fun DetailPanel(e: PhotoEdit, close: Boolean, onClose: (Boolean) -> Unit, change: (PhotoEdit) -> Unit, commit: () -> Unit) {
    val d = e.detail; fun set(n: PhotoDetail) = change(e.copy(detail = n))
    ToolChips(listOf(false, true), close, { if (it) "Ver al 100 %" else "Foto entera" }, { if (it) "editor-lupa" else "editor-entera" }, onClose)
    Text(if (close) "Arrastra la foto para ver otra parte." else "La nitidez y el ruido se juzgan mejor al 100 %.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(horizontal = 36.dp))
    EditorSlider("Nitidez", d.sharpen, 0f..1f, "${(d.sharpen * 100).roundToInt()}", 0f, "editor-nitidez", { set(d.copy(sharpen = it)) }, commit)
    EditorSlider("Quitar ruido", d.noise, 0f..1f, "${(d.noise * 100).roundToInt()}", 0f, "editor-ruido", { set(d.copy(noise = it)) }, commit, resetLabel = "Dejar el ruido como estaba")
}

@Composable
internal fun VignettePanel(e: PhotoEdit, change: (PhotoEdit) -> Unit, commit: () -> Unit) {
    val d = e.detail; val on = d.vignette != 0f; fun set(n: PhotoDetail) = change(e.copy(detail = n))
    EditorSlider("Bordes", d.vignette, -1f..1f, signed((d.vignette * 100).roundToInt()), 0f, "editor-vineta", { set(d.copy(vignette = it)) }, commit, resetLabel = "Quitar la viñeta")
    Text("A la izquierda se oscurecen; a la derecha se aclaran.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(horizontal = 36.dp))
    EditorSlider("Centro libre", d.size, 0f..1f, "${(d.size * 100).roundToInt()} %", 0.5f, "editor-vineta-centro", { set(d.copy(size = it)) }, commit, enabled = on, reset = null)
    EditorSlider("Suavidad", d.soft, 0f..1f, "${(d.soft * 100).roundToInt()} %", 0.5f, "editor-vineta-suavidad", { set(d.copy(soft = it)) }, commit, enabled = on, reset = null)
}
