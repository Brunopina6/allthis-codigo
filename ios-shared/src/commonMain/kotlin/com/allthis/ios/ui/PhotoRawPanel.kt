package com.allthis.ios.ui

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.PhotoEdit
import com.allthis.ios.data.RawInfo
import com.allthis.ios.data.RawLook
import kotlin.math.abs
import kotlin.math.roundToInt

/** Un ajuste del revelado: [own], el que propone la foto (null si no lo admite); [get], el puesto (null si es el propuesto). */
internal enum class RawTool(val label: String, val step: Float, val own: (RawInfo) -> Float?, val get: (RawLook) -> Float?, val set: RawLook.(Float?) -> RawLook, val text: (Float) -> String) {
    EXPOSURE("Luz", 0.1f, { 0f }, { it.exposure }, { copy(exposure = it ?: 0f) }, { v -> signed((v / RawLook.LIGHT * 100).roundToInt()) }),
    TEMPERATURE("Temperatura", 50f, { it.temperature }, { it.temperature }, { copy(temperature = it) }, { v -> "${v.roundToInt()} K" }),
    TINT("Tinte", 1f, { it.tint }, { it.tint }, { copy(tint = it) }, { v -> signed(v.roundToInt()) }),
    SHADOWS("Sombras", 0.02f, { 1f }, { it.shadows }, { copy(shadows = it ?: 1f) }, { v -> signed(((v - 1) * 100).roundToInt()) }),
    TONE("Contraste por zonas", 0.01f, { it.tone }, { it.tone }, { copy(tone = it) }, ::hundred),
    NOISE("Quitar ruido", 0.01f, { it.noise }, { it.noise }, { copy(noise = it) }, ::hundred),
    COLOR_NOISE("Quitar motas de color", 0.01f, { it.colorNoise }, { it.colorNoise }, { copy(colorNoise = it) }, ::hundred);

    /** La temperatura llega a 50 000 K, pero casi todo pasa por debajo de 12 000: el mando se queda ahí salvo que la foto pida más. */
    fun range(own: Float, now: Float) = when (this) { EXPOSURE -> -RawLook.LIGHT..RawLook.LIGHT; TEMPERATURE -> minOf(2000f, own)..maxOf(12_000f, minOf(RawLook.WARM, own * 1.5f), now); TINT -> -RawLook.TINT..RawLook.TINT; SHADOWS -> 0f..2f; else -> 0f..1f }
}

private fun hundred(v: Float) = "${(v * 100).roundToInt()} %"

/** El revelado de un RAW: antes que los demás ajustes y desde el archivo original. */
@Composable
internal fun RawPanel(e: PhotoEdit, tool: RawTool, onTool: (RawTool) -> Unit, info: Result<RawInfo?>?, retry: () -> Unit, change: (PhotoEdit) -> Unit, commit: () -> Unit) {
    val soft = Modifier.padding(horizontal = 24.dp)
    if (info == null) return Text("Leyendo el RAW…", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = soft.testTag("editor-raw-leyendo"))
    val i = info.getOrNull() ?: run {
        Text("No se puede revelar este RAW ahora. La foto no ha cambiado.", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = soft.semantics { liveRegion = LiveRegionMode.Polite }.testTag("editor-raw-no"))
        return SubtleButton("Reintentar", retry, Modifier.padding(horizontal = 12.dp).heightIn(min = 48.dp).testTag("editor-raw-reintentar"))
    }
    // Solo lo que admite esta foto.
    val tools = RawTool.entries.filter { it.own(i) != null }; val t = tool.takeIf { it in tools } ?: RawTool.EXPOSURE
    ToolChips(tools, t, { if (touched(e.raw, it)) "${it.label} •" else it.label }, { "editor-raw-${it.name.lowercase()}" }, onTool)
    val own = t.own(i)!!; val v = t.get(e.raw) ?: own
    EditorSlider(t.label, v, t.range(own, v), t.text(v), own, "editor-raw", { n -> change(e.copy(raw = t.set(e.raw, n.takeIf { abs(it - own) > t.step / 100 }))) }, commit, step = t.step)
    Text("Se revela desde el RAW original: aquí la luz y el color conservan más detalle que en Ajustes.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = soft)
    SubtleButton("Revelado inicial", { change(e.copy(raw = RawLook())); commit() }, Modifier.padding(horizontal = 24.dp).heightIn(min = 48.dp).testTag("editor-raw-restablecer"), enabled = e.raw != RawLook())
}

private fun touched(l: RawLook, t: RawTool) = t.get(l) != t.get(RawLook())
