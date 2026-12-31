package com.allthis.ios.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.allthis.ios.data.ToneBand
import com.allthis.ios.data.VideoEq
import kotlin.math.abs
import kotlin.math.roundToInt

private fun db(v: Float) = v.roundToInt().let { if (it > 0) "+$it" else if (it < 0) "−${-it}" else "0" }
private fun spoken(v: Float) = v.roundToInt().let { n -> if (n == 0) "sin cambios" else "${if (n > 0) "más" else "menos"} ${abs(n)} ${if (abs(n) == 1) "decibelio" else "decibelios"}" }

/** El ecualizador de algo que suena: uno ya hecho, o banda a banda. Se oye al momento, también reproduciendo. */
@Composable
internal fun TonePanel(desk: VideoDesk, of: LevelOf) {
    if (of == LevelOf.CLIP) { DisposableEffect(desk) { onDispose { desk.keep(false) } }; SideEffect { desk.keep(true) } }
    val q = desk.levelled(of) ?: return Aside(if (of == LevelOf.SOUND) "Elige un audio en su fila." else "Este vídeo no tiene sonido.", "tono-no")
    if (q.volume <= 0f) return Aside("Está en silencio. Sube antes su volumen.", "tono-no")
    var band by rememberSaveable { mutableStateOf(ToneBand.LOW) }; val t = desk.toned(of)
    if (desk.untoned) Aside("Este iPhone no puede aplicar el ecualizador a algo de lo que suena: se oye sin él, y así no se podrá exportar.", "tono-falla")
    if (of == LevelOf.CLIP && desk.tuned != desk.current) Aside("Aquí se cruzan dos trozos. Este sonido es del trozo ${desk.tuned + 1}.", "tono-cruce")
    ToolChips(VideoEq.ready, VideoEq.ready.firstOrNull { it.second == t }, { it.first }, { "tono-hecho-${VideoEq.ready.indexOf(it)}" }, { desk.tone(of) { _ -> it.second }; desk.settle() })
    ToolChips(ToneBand.entries, band, { if (t[it] == 0f) it.label else "${it.label} ${db(t[it])}" }, { "tono-${it.name}" }, { desk.settle(); band = it }, says = { "${it.label}, ${spoken(t[it])}" })
    EditorSlider(band.label, t[band], -VideoEq.MOST..VideoEq.MOST, "${db(t[band])} dB", 0f, "tono", { v -> desk.tone(of) { it.with(band, v.roundToInt().toFloat()) } }, desk::settle, reset = "A 0", resetLabel = "${band.label}, sin cambios", step = 1f)
    Aside("Cambia el tono, no el volumen. Si al subir una banda no cabe, se suaviza para que no se rompa.", "tono-nota")
}
