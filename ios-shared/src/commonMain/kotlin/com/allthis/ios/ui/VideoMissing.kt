package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.PhotoExporter
import com.allthis.ios.data.VideoEntry
import com.allthis.ios.data.VideoProject
import com.allthis.ios.data.VideoProjects
import com.allthis.ios.data.VideoShelf
import com.allthis.ios.data.VideoTime

/** Un proyecto al que le falta alguna copia: se elige otra, o se quita. Hasta que se pulsa algo no se toca nada: puede ser que el iPhone no deje leerla ahora. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VideoMissing(e: VideoEntry, p: VideoProject, again: () -> Unit, onBack: () -> Unit) {
    val shelf by VideoShelf.state.collectOnUi(); val main = mainContext(); val first = remember(e) { shelf.changes }; var out by remember(e) { mutableStateOf<String?>(null) }; var problem by remember(e.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(shelf.changes) { if (shelf.changes != first) again() }
    fun name(f: String) = p.audio(f)?.let { a -> "«${a.name.ifEmpty { "Audio" }}», audio de ${VideoTime.text(a.duration)}" } ?: p.source(f)?.let { "Vídeo de ${VideoTime.text(it.duration)}, ${it.width} × ${it.height}" }.orEmpty()
    /** Dónde se usa ahora; puede estar solo en un paso al que se vuelve deshaciendo. */
    fun used(f: String): String { val n = (p.edit.clips + p.edit.tops.map { it.clip }).count { it.file == f } + p.edit.sounds.count { it.file == f }; return if (n == 0) "Ahora no se usa; hace falta si deshaces." else if (n == 1) "Se usa una vez en el montaje." else "Se usa $n veces en el montaje." }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Editor de vídeo", { VideoShelf.heard(e.id); onBack() })
        BringingRow(shelf, e.id)
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (e.lost.size == 1) "Falta un archivo de este proyecto" else "Faltan ${e.lost.size} archivos de este proyecto", style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink, modifier = Modifier.testTag("video-falta"))
            Text("AllThis no encuentra su copia. El montaje sigue entero: elige el archivo otra vez, u otro en su lugar, y va a los mismos sitios. Si es más corto, lo que no llegue se acorta.", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
            problem?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("video-falta-problema")) }
            e.lost.forEachIndexed { i, f -> val sound = p.audio(f) != null; val n = i + 1
                AllThisCard(Modifier.fillMaxWidth().testTag("video-falta-$n")) {
                    Text(name(f), style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink); Text(used(f), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!sound) SubtleButton("Elegir de Fotos", { problem = null; VideoShelf.mend(e.id, f, false, main) }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Elegir de Fotos otro para: ${name(f)}" }.testTag("video-falta-$n-fotos"), icon = AllThisIcons.Video, enabled = !shelf.busy)
                        SubtleButton("Elegir de Archivos", { problem = null; VideoShelf.mend(e.id, f, true, main) }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Elegir de Archivos otro para: ${name(f)}" }.testTag("video-falta-$n-archivos"), icon = AllThisIcons.Files, enabled = !shelf.busy)
                        if (VideoProjects.canDrop(e, f)) SubtleButton("Quitar del montaje", { out = f }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Quitar del montaje: ${name(f)}" }.testTag("video-falta-$n-quitar"), icon = AllThisIcons.Delete, enabled = !shelf.busy)
                    }
                }
            }
            SubtleButton("Volver a mirar", { problem = null; again() }, Modifier.heightIn(min = 48.dp).testTag("video-falta-mirar"), enabled = !shelf.busy)
            Text("Si acabas de encender o restaurar el iPhone, puede que solo haya que esperar.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        }
    }
    out?.let { f -> AlertDialog(
        onDismissRequest = { out = null }, title = { Text("¿Quitarlo del montaje?") },
        text = { Text(name(f) + ". " + (if (p.audio(f) != null) "Deja de sonar, y lo demás se queda donde está." else "Sus trozos desaparecen y los de detrás se adelantan; los audios se quedan donde están.") + " No se puede deshacer desde el editor. Se guarda una copia de cómo estaba el montaje.") },
        confirmButton = { TextButton({ out = null; problem = VideoProjects.drop(e.id, f); PhotoExporter.edited(e.id); VideoShelf.changed() }, Modifier.testTag("video-falta-quitar-si")) { Text("Quitar") } },
        dismissButton = { TextButton({ out = null }) { Text("Cancelar") } },
    ) }
}
