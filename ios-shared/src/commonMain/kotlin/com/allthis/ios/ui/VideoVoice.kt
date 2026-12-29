package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.Device
import com.allthis.ios.data.PhotoExport
import com.allthis.ios.data.SharedTemp
import com.allthis.ios.data.Store
import com.allthis.ios.data.VideoProjects
import com.allthis.ios.data.VideoShelf
import com.allthis.ios.data.VideoSound
import com.allthis.ios.data.VideoSpot
import com.allthis.ios.data.VideoTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Grabar la voz mientras se ve el vídeo. La grabadora empieza un poco antes que la imagen: por dónde va cada una se mira a la vez, y lo que sobra
 * del principio se quita, así lo dicho queda donde se dijo. Todo en el hilo de la interfaz.
 */
@Stable
internal class VideoVoice(private val desk: VideoDesk, private val main: CoroutineContext) {
    var on by mutableStateOf(false); private set
    var level by mutableStateOf(0f); private set
    var problem by mutableStateOf<String?>(null); private set
    /** Con auriculares se oye el vídeo mientras se graba. */
    var hears by mutableStateOf(false); private set
    var from = 0L; private set
    private var path = ""; private var lead: Long? = null; private var now: Long? = null; private var asked = 0

    /** Desde la marca; al final del vídeo, desde el principio. Con [instead], en el sitio de ese sonido, que se quita al empezar. */
    fun start(instead: VideoSound? = null) {
        if (on || VideoShelf.state.value.busy) return
        problem = null; desk.pause(); desk.settle(); VideoShelf.heard(desk.id)
        if (desk.plan == null) return
        if (instead == null && desk.edit.sounds.size >= VideoSound.MOST) { problem = VideoShelf.FULL; return }
        val turn = ++asked
        Device.requestMic { ok ->
            if (turn != asked || on) return@requestMic
            if (!ok) { problem = "Sin permiso de micrófono. Actívalo en Ajustes del iPhone."; return@requestMic }
            begin(instead)
        }
    }

    private fun begin(instead: VideoSound?) {
        val n = 1 + (desk.project.audios.mapNotNull { it.name.removePrefix("Voz ").toIntOrNull() }.maxOrNull() ?: 0)
        path = "${AppDisk.temp()}/${SharedTemp.folderPrefix}voz-${Store.now()}/Voz $n.m4a"
        if (!Device.startRecording(path, listening = true)) { PhotoExport.discard(path); problem = "No se pudo empezar a grabar. Puede que otra app esté usando el micrófono."; return }
        if (instead != null) { desk.pick(instead.id); desk.removeSound(); desk.seek(instead.start) }
        if (desk.at >= desk.end) desk.seek(0)
        from = desk.at; lead = null; now = null; hears = Device.headphones(); on = true
        desk.player.record(true, quiet = !hears)
        desk.tick = { t -> Device.recordingTime()?.let { r -> val l = (r * VideoTime.SECOND).toLong() - (t - from); now = l; if (lead == null && t - from >= VideoTime.SECOND / 4) lead = l } }
        desk.toggle()
    }

    /** Lo que hay que mirar mientras se graba: si iOS la ha cortado, o si el vídeo se ha parado o ha acabado. */
    fun watch() { if (!on) return; level = Device.recordingLevel(); if (!Device.isRecording()) finish(cut = true) else if (!desk.playing) finish() }

    /** Para y pone lo grabado en su sitio. Sin nada en marcha, solo se deja de esperar el permiso. */
    fun finish(cut: Boolean = false) {
        asked++; if (!on) return
        on = false; level = 0f; desk.tick = null; val secs = Device.stopRecording(); desk.pause(); desk.player.record(false, quiet = false)
        if (secs == null) { PhotoExport.discard(path); problem = "La grabación salió vacía."; return }
        val a = lead ?: now; val slip = a != null && abs((now ?: a) - a) > VideoTime.SECOND / 5
        val say = listOfNotNull(if (cut) "El iPhone ha cortado la grabación. Se ha guardado lo grabado hasta entonces." else null, if (slip) "El vídeo se ha parado un momento mientras grababas: comprueba que la voz encaja." else null).joinToString(" ").ifEmpty { null }
        VideoShelf.keepVoice(desk.id, path, VideoSpot(from, lead = (a ?: 0).coerceAtLeast(0), voice = true), main, say)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VoicePanel(desk: VideoDesk, voice: VideoVoice, shelf: VideoShelf.State) {
    LaunchedEffect(voice.on) { while (voice.on) { voice.watch(); delay(60) } }
    if (voice.on) return Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(VideoTime.text((desk.at - voice.from).coerceAtLeast(0)), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = AllThisColors.Danger, modifier = Modifier.testTag("voz-tiempo"))
            LinearProgressIndicator({ voice.level }, Modifier.weight(1f).semantics { contentDescription = "Nivel del micrófono" }, color = AllThisColors.Danger)
        }
        PrimaryButton("Parar", { voice.finish() }, Modifier.fillMaxWidth().testTag("voz-parar"))
        Text(if (voice.hears) "Grabando. El vídeo se oye por los auriculares." else "Grabando. El vídeo va sin sonido para que no se cuele en el micrófono.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("voz-como"))
    }
    val took = desk.sound?.takeIf { it.voice }; val kept = shelf.kept?.takeIf { it.id == desk.id }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        voice.problem?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.testTag("voz-problema")) }
        if (kept != null) {
            Text("La última voz no se ha podido guardar en el proyecto. Sigue aquí mientras no cierres AllThis.", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.testTag("voz-guardada-aparte"))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val main = mainContext()
                SubtleButton("Volver a guardarla", { VideoShelf.keepAgain(main) }, Modifier.heightIn(min = 48.dp).testTag("voz-reintentar"), icon = AllThisIcons.Refresh, enabled = !shelf.busy)
                SubtleButton("Descartarla", { VideoShelf.dropKept() }, Modifier.heightIn(min = 48.dp).testTag("voz-descartar"), icon = AllThisIcons.Delete, enabled = !shelf.busy)
            }
        } else {
            PrimaryButton(if (took == null) "Grabar desde ${VideoTime.text(if (desk.at >= desk.end) 0 else desk.at)}" else "Grabar otra más", { voice.start() }, Modifier.fillMaxWidth().testTag("voz-grabar"), enabled = !shelf.busy)
            if (took != null) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SubtleButton("Escuchar", { desk.seek(took.start); desk.toggle() }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Escuchar cómo queda: ${desk.nameOf(took)}" }.testTag("voz-escuchar"), icon = Icons.Outlined.PlayArrow)
                SubtleButton("Repetir la toma", { voice.start(took) }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Quitar ${desk.nameOf(took)} y grabarla otra vez" }.testTag("voz-otra"), icon = Icons.Outlined.Mic, enabled = !shelf.busy)
                SubtleButton("Quitar", desk::removeSound, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Quitar ${desk.nameOf(took)}" }.testTag("voz-quitar"), icon = AllThisIcons.Delete)
            }
            Text("Habla mientras ves el vídeo: tu voz queda donde la digas. Sin auriculares, el vídeo va sin sonido.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        }
    }
    if (took != null && kept == null) DuckSlider(desk)
}

/** A cuánto se queda lo demás (la música y el sonido de los vídeos) mientras se habla. */
@Composable
internal fun DuckSlider(desk: VideoDesk) { val v = desk.edit.duck ?: 1f
    EditorSlider("Lo demás, al hablar", v, 0f..1f, if (v >= 1f) "Igual" else if (v == 0f) "Sin sonido" else "${(v * 100).roundToInt()} %", 1f, "voz-bajar", { desk.duckTo((it * 100).roundToInt() / 100f) }, desk::settle, reset = "Igual", resetLabel = "Que lo demás no baje al hablar", step = 0.05f)
}

/** Decir que un audio traído es una voz: entonces se mira dónde se habla y lo demás puede bajar. */
@Composable
internal fun VoiceMark(desk: VideoDesk, m: VideoSound) {
    val talk = desk.project.audio(m.file)?.talk; val scope = rememberCoroutineScope(); var busy by remember(m.id) { mutableStateOf(false) }; var no by remember(m.id) { mutableStateOf(false) }
    SubtleButton(if (busy) "Escuchándolo…" else if (m.voice) "No es una voz" else "Es una voz", {
        if (m.voice) desk.voiced(m.id, false, talk.orEmpty()) else if (talk != null) desk.voiced(m.id, true, talk)
        else { busy = true; no = false; scope.launch { val l = withContext(Dispatchers.Default) { VideoProjects.talk(desk.id, m.file) }; busy = false; if (l == null) no = true else desk.voiced(m.id, true, l) } }
    }, Modifier.padding(horizontal = 16.dp).heightIn(min = 48.dp).testTag("voz-marcar"), icon = Icons.Outlined.Mic, enabled = !busy)
    if (no) Aside("No se puede leer este audio para saber dónde se habla.", "voz-no-leida")
    if (m.voice) { DuckSlider(desk); if (talk.orEmpty().isEmpty()) Aside("En este audio no se oye a nadie hablar, así que lo demás no baja.", "voz-callada") }
    else if (desk.edit.duck != null && desk.edit.sounds.any { it.voice }) Aside("Baja al ${((desk.edit.duck ?: 1f) * 100).roundToInt()} % mientras se habla.", "voz-baja")
}
