package com.allthis.ios.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.Radii
import com.allthis.ios.data.ExportState
import com.allthis.ios.data.PhotoExport
import com.allthis.ios.data.PhotoExporter
import com.allthis.ios.data.SizeFormat
import com.allthis.ios.data.Store
import com.allthis.ios.data.VideoEngine
import com.allthis.ios.data.VideoEntry
import com.allthis.ios.data.VideoPicker
import com.allthis.ios.data.VideoProjects
import com.allthis.ios.data.VideoShelf
import com.allthis.ios.data.VideoTime
import com.allthis.ios.data.formatMillis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.decodeToImageBitmap

/** Entrada del editor de vídeo: elegir uno o varios vídeos y seguir con lo que quedó a medias. */
@Composable
fun VideoEditorHomeScreen(open: (String) -> Unit, onBack: () -> Unit, templates: () -> Unit = {}) {
    val ui = LocalUiContext.current; val main = mainContext()
    var list by remember { mutableStateOf<List<Pair<VideoEntry, Long>>?>(null) }
    var toDelete by remember { mutableStateOf<VideoEntry?>(null) }
    var out by remember { mutableStateOf<Boolean?>(null) }; var askOut by remember { mutableStateOf(false) }; var refused by remember { mutableStateOf(false) }
    val shelf by remember { VideoShelf.seen(); VideoShelf.state }.collectOnUi()
    LaunchedEffect(shelf.changes) { withContext(ui) { list = withContext(Dispatchers.Default) { VideoProjects.list().map { it to VideoProjects.bytes(it.id) } }; out = withContext(Dispatchers.Default) { VideoProjects.leftOut() } } }
    fun leave(on: Boolean) { refused = !VideoProjects.leaveOut(on); out = VideoProjects.leftOut() }
    LaunchedEffect(shelf.created) { withContext(ui) { shelf.created?.let { VideoShelf.seen(); open(it) } } }

    // Cómo ha acabado una exportación que siguió al salir del editor. Lo terminado se dice una vez.
    val exports by PhotoExporter.states.collectOnUi()
    DisposableEffect(Unit) { onDispose { PhotoExporter.states.value.keys.filter { it.startsWith("v") }.forEach(PhotoExporter::clearDone); VideoShelf.say(null) } }
    val news = exports.values.filter { it.id.startsWith("v") }.mapNotNull { s ->
        when (s) {
            is ExportState.Working -> "${s.text} Puedes seguir usando AllThis, sin salir de la app."
            is ExportState.Ready -> "Hay un vídeo listo para compartir: abre su proyecto."
            is ExportState.Done -> if (s.shared) null else s.text
            is ExportState.Failed -> if (s.text == PhotoExport.CANCELLED) null else "${s.text} Abre el proyecto para reintentarlo."
        }
    }.joinToString("\n").ifEmpty { null }
    val mine = shelf.busy && shelf.id == null; val name = { "Vídeo · ${formatMillis(Store.now())}" }

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Editor de vídeo", onBack, icon = AllThisIcons.Video)
        LazyVerticalGrid(GridCells.Fixed(if (LocalDensity.current.fontScale >= 1.4f) 1 else 2), Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton("Elegir vídeos", { VideoShelf.pick(null, false, main, name = name) }, Modifier.fillMaxWidth().testTag("video-elegir"), enabled = !shelf.busy, icon = AllThisIcons.Add)
                    if (VideoEngine.paints) SubtleButton("Empezar con una plantilla", templates, Modifier.heightIn(min = 48.dp).testTag("video-plantillas"))
                    if (!shelf.busy) SubtleButton("Abrir desde Archivos", { VideoShelf.pick(null, true, main, name = name) }, Modifier.heightIn(min = 48.dp).testTag("video-archivos"))
                    else Say(if (mine) bringing(shelf) else "Se están trayendo archivos a un proyecto.", "video-trayendo")
                    if (mine && shelf.receiving > 0) SubtleButton("Cancelar", { VideoPicker.cancel() }, Modifier.testTag("video-cancelar"))
                    shelf.message?.let { Say(it, "video-mensaje") }
                    news?.let { Say(it, "video-exportacion") }
                    Text("Une vídeos, recórtalos, divídelos y ordénalos. Se trabaja con copias: los de tu fototeca no cambian, y todo se queda en este iPhone.", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                }
            }
            val entries = list?.filter { it.first.id !in shelf.deleting }
            if (entries == null) item(span = { GridItemSpan(maxLineSpan) }) { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(32.dp), color = AllThisColors.Sage) } }
            else if (entries.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyState(AllThisIcons.Video, "Aún no hay proyectos", "Elige uno o varios vídeos: se ponen en el orden en que los toques. Lo que dejes a medias te espera aquí.", Modifier.fillMaxWidth().testTag("video-vacio"))
            } else {
                item(span = { GridItemSpan(maxLineSpan) }) { Text("Tus proyectos", style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink) }
                items(entries, key = { it.first.id }) { (e, bytes) -> VideoCard(e, bytes, { open(e.id) }) { toDelete = e } }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("En total ocupan ${SizeFormat.bytes(entries.sumOf { it.second })}", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.testTag("video-ocupan"))
                        Text("Cada proyecto guarda copias de sus vídeos. No van en las copias de AllThis: para conservar el resultado, expórtalo a Fotos o a Archivos.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        out?.let { o -> SwitchRow("Incluir en la copia del iPhone", !o, { on -> if (on) leave(false) else askOut = true }, Modifier.testTag("video-copia"), subtitle = if (o) "Fuera de la copia: si cambias o pierdes el iPhone, estos proyectos no vuelven." else "Si usas la copia de iCloud o del ordenador, se recuperan al restaurarla. Ocupan sitio en ella.") }
                        if (refused) Say("iOS no ha aceptado el cambio. Todo sigue como estaba.", "video-copia-no")
                    }
                }
            }
        }
    }

    if (askOut) AlertDialog(
        onDismissRequest = { askOut = false },
        title = { Text("¿Dejar los proyectos fuera de la copia?") },
        text = { Text("Si pierdes o cambias el iPhone, no volverán ni los montajes ni las copias de sus vídeos. A cambio, la copia ocupa menos: se le pide a iOS que no los guarde en iCloud ni en el ordenador. Vale para todos los proyectos de vídeo, también los nuevos. En este iPhone no se borra nada.", Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = { TextButton({ askOut = false; leave(true) }, Modifier.testTag("video-copia-fuera")) { Text("Dejar fuera") } },
        dismissButton = { TextButton({ askOut = false }, Modifier.testTag("video-copia-cancelar")) { Text("Cancelar") } },
    )
    toDelete?.let { e ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("¿Borrar este proyecto?") },
            text = { Text("Se borran el montaje y las copias de sus vídeos, y no se puede deshacer. Los vídeos de tu fototeca y los que hayas exportado se quedan.") },
            confirmButton = { TextButton({ toDelete = null; VideoShelf.delete(e.id, main) }, Modifier.testTag("video-borrar-si")) { Text("Borrar") } },
            dismissButton = { TextButton({ toDelete = null }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun Say(text: String, tag: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag(tag))

@Composable
private fun VideoCard(e: VideoEntry, bytes: Long, onOpen: () -> Unit, onDelete: () -> Unit) {
    val p = e.project?.takeIf { e.problem == null }; val ui = LocalUiContext.current
    val thumb by produceState<ImageBitmap?>(null, e.id, p?.updatedAt) {
        withContext(ui) {
            val c = p?.edit?.clips?.firstOrNull(); value = if (c == null) null else withContext(Dispatchers.Default) {
                var img: ImageBitmap? = null
                runCatching { VideoEngine.frames(VideoProjects.dir(e.id) + "/" + c.file, listOf(c.from), 480, { true }) { _, b -> img = runCatching { b.decodeToImageBitmap() }.getOrNull() } }; img
            }
        }
    }
    AllThisCard(Modifier.fillMaxWidth().testTag("video-proyecto-${e.id}"), contentPadding = PaddingValues(10.dp), onClick = onOpen) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(Radii.md)).background(AllThisColors.SurfaceSubtle), contentAlignment = Alignment.Center) {
            val t = thumb
            if (t != null) Image(t, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Icon(if (p == null) AllThisIcons.Warning else AllThisIcons.Video, null, tint = AllThisColors.InkMuted, modifier = Modifier.size(32.dp))
        }
        Text(e.project?.name ?: "Proyecto sin abrir", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
        Text((e.problem ?: "Dura ${VideoTime.text(p!!.edit.duration)}") + " · ${SizeFormat.bytes(bytes)}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        SubtleButton("Borrar", onDelete, Modifier.semantics { contentDescription = "Borrar ${e.project?.name ?: "el proyecto que no se abre"}" }.testTag("video-borrar-${e.id}"), icon = AllThisIcons.Delete)
    }
}
