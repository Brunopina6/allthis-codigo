package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.ios.data.VideoLevel
import com.allthis.ios.data.VideoTime
import com.allthis.ios.data.levelAt
import kotlin.math.roundToInt

/** Qué sonido lleva los puntos: el del trozo, el del vídeo de encima elegido o el del audio elegido. */
internal enum class LevelOf { CLIP, TOP, SOUND }

/** A cuánto suena en cada momento: se lleva el vídeo a un sitio, se mueve el volumen y queda un punto. Entre dos, va solo. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LevelPanel(desk: VideoDesk, of: LevelOf) {
    if (of == LevelOf.SOUND && desk.sound?.loops == true) return Aside("Un audio que se repite no lleva puntos de volumen. Quita la repetición para ponerlos.", "nivel-no")
    if (of == LevelOf.CLIP) { DisposableEffect(desk) { onDispose { desk.keep(false) } }; SideEffect { desk.keep(true) } }
    val q = desk.levelled(of) ?: return Aside(if (of == LevelOf.SOUND) "Elige un audio en su fila." else "Este vídeo no tiene sonido.", "nivel-no")
    if (q.volume <= 0f) return Aside("Está en silencio. Sube antes su volumen.", "nivel-no")
    val at = desk.at; val own = q.on(at, desk.frame); val file = own?.at ?: q.file(at); val inside = q.inside; val full = own == null && q.useful.size >= VideoLevel.MOST; val v = file?.let { q.levels.levelAt(it) }
    if (inside.isNotEmpty()) ToolChips(inside, own, { "${VideoTime.text(q.time(it))} · ${(it.v * 100).roundToInt()} %" }, { "nivel-${inside.indexOf(it) + 1}" }, { desk.seek(q.time(it)) }, says = { "Punto en ${VideoTime.spoken(q.time(it))}, al ${(it.v * 100).roundToInt()} %" })
    if (of == LevelOf.CLIP && desk.tuned != desk.current) Aside("Aquí se cruzan dos trozos. Estos puntos son del trozo ${desk.tuned + 1}.", "nivel-cruce")
    if (v == null) Aside("Aquí no suena. Lleva el vídeo a un momento en que se oiga.", "nivel-fuera")
    else if (full) Aside("Ya hay ${VideoLevel.MOST} puntos, que son los que caben. Toca uno para cambiarlo.", "nivel-lleno")
    else EditorSlider("Volumen aquí", v * 100, 0f..100f, if (v == 0f) "Sin sonido" else "${(v * 100).roundToInt()} %", 100f, "nivel", { desk.level(of, it.roundToInt() / 100f) }, desk::settle, reset = "Al 100 %", resetLabel = "Aquí, al 100 %", step = 5f)
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (own != null) SubtleButton("Quitar punto", { desk.unlevel(of) }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Quitar el punto donde va el vídeo" }.testTag("nivel-borrar"), icon = Icons.Outlined.Remove)
        else SubtleButton("Poner punto", { desk.level(of, v ?: 1f); desk.settle() }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Poner un punto donde va el vídeo" }.testTag("nivel-poner"), icon = Icons.Outlined.Add, enabled = v != null && !full)
        if (q.levels.size > 1 || inside.size < q.levels.size) SubtleButton(if (q.levels.size == 1) "Quitar el recortado" else "Quitar todos", { desk.unlevel(of, true) }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = if (q.levels.size == 1) "Quitar el punto de la parte recortada" else "Quitar todos los puntos de volumen" }.testTag("nivel-todos"))
    }
    if (inside.size < q.levels.size) Aside(if (q.levels.size - inside.size == 1) "Hay un punto en la parte recortada; sigue contando." else "Hay ${q.levels.size - inside.size} puntos en la parte recortada; siguen contando.", "nivel-recortados")
    Aside(if (q.levels.isEmpty()) "Pon un punto antes de donde quieras que cambie. Lleva el vídeo a otro momento y mueve el volumen: irá solo del uno al otro." else "Es la parte que suena de su volumen, que está al ${(q.volume * 100).roundToInt()} %.", "nivel-nota")
}
