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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.Radii
import com.allthis.ios.data.ExportState
import com.allthis.ios.data.PhotoExport
import com.allthis.ios.data.PhotoExporter
import com.allthis.ios.data.PhotoFormats
import com.allthis.ios.data.PhotoPicker
import com.allthis.ios.data.PhotoProjects
import com.allthis.ios.data.PhotoRenders
import com.allthis.ios.data.PhotoShelf
import com.allthis.ios.data.ProjectEntry
import com.allthis.ios.data.Store
import com.allthis.ios.data.formatMillis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.decodeToImageBitmap

/** Entrada del editor: elegir una foto (el selector del iPhone, sin pedir permiso de Fotos) y seguir con lo que quedó a medias. */
@Composable
fun PhotoEditorHomeScreen(open: (String) -> Unit, onBack: () -> Unit) {
    val ui = LocalUiContext.current
    val main = mainContext()
    var list by remember { mutableStateOf<List<ProjectEntry>?>(null) }
    var toDelete by remember { mutableStateOf<ProjectEntry?>(null) }
    val shelf by remember { PhotoShelf.seen(); PhotoShelf.state }.collectOnUi()
    LaunchedEffect(shelf.changes) { withContext(ui) { list = withContext(Dispatchers.Default) { PhotoProjects.list() } } }
    LaunchedEffect(shelf.created) { withContext(ui) { shelf.created?.let { PhotoShelf.seen(); open(it) } } }

    // Cómo ha acabado una exportación que siguió al salir del editor. Lo terminado se dice una vez.
    val exports by PhotoExporter.states.collectOnUi()
    DisposableEffect(Unit) { onDispose { PhotoExporter.states.value.keys.filter { it.startsWith("p") }.forEach(PhotoExporter::clearDone); PhotoShelf.say(null) } }
    val exportText = exports.values.filter { it.id.startsWith("p") }.mapNotNull { s ->
        when (s) {
            is ExportState.Working -> "${s.text} Puedes seguir usando AllThis."
            is ExportState.Ready -> "Hay una foto lista para compartir: abre su proyecto."
            is ExportState.Done -> if (s.shared) null else s.text
            is ExportState.Failed -> if (s.text == PhotoExport.CANCELLED) null else "${s.text} Abre el proyecto para reintentarlo."
        }
    }.joinToString("\n").ifEmpty { null }

    val busy = shelf.receiving || shelf.creating

    val columns = if (LocalDensity.current.fontScale >= 1.4f) 1 else 2
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Editor de fotos", onBack, icon = AllThisIcons.Photo)
        LazyVerticalGrid(GridCells.Fixed(columns), Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton(if (shelf.receiving) "Trayendo la foto…" else if (shelf.creating) "Abriendo la foto…" else "Elegir una foto", { PhotoShelf.pick(main) { "Foto · ${formatMillis(Store.now())}" } }, Modifier.fillMaxWidth().testTag("editor-elegir"), enabled = !busy, icon = AllThisIcons.Add)
                    if (shelf.receiving) SubtleButton("Cancelar", { PhotoPicker.cancel() }, Modifier.testTag("editor-cancelar-foto"))
                    Text("Se trabaja con una copia exacta: la foto de tu fototeca no cambia. Todo se queda en este iPhone. La copia conserva la ubicación; lo que exportes, no.", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                    exportText?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("editor-exportacion")) }
                    shelf.message?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("editor-mensaje")) }
                }
            }
            val entries = list?.filter { it.id !in shelf.deleting }
            if (entries == null) item(span = { GridItemSpan(maxLineSpan) }) { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(32.dp), color = AllThisColors.Sage) } }
            else if (entries.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyState(AllThisIcons.Photo, "Aún no hay proyectos", "Recorta, endereza, ajusta la luz y el color, o ponle un filtro. Lo que dejes a medias te espera aquí.", Modifier.fillMaxWidth().testTag("editor-vacio"))
            } else {
                item(span = { GridItemSpan(maxLineSpan) }) { Text("Tus proyectos", style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink) }
                items(entries, key = { it.id }) { e -> ProjectCard(e, { open(e.id) }) { toDelete = e } }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text("Los proyectos no van en las copias de AllThis. Para conservar el resultado, expórtalo a Fotos o a Archivos.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                }
            }
        }
    }

    toDelete?.let { e ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("¿Borrar este proyecto?") },
            text = { Text("Se borran la copia de trabajo y sus ajustes, y no se puede deshacer. La foto de tu fototeca y las que hayas exportado se quedan.") },
            confirmButton = {
                TextButton({
                    toDelete = null
                    PhotoShelf.delete(e.id, main)
                }, Modifier.testTag("editor-borrar-si")) { Text("Borrar") }
            },
            dismissButton = { TextButton({ toDelete = null }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun ProjectCard(e: ProjectEntry, onOpen: () -> Unit, onDelete: () -> Unit) {
    val p = e.project?.takeIf { e.problem == null }
    val ui = LocalUiContext.current
    val thumb by produceState<ImageBitmap?>(null, e.id, p?.updatedAt) {
        withContext(ui) { value = if (p == null) null else PhotoRenders.one { PhotoProjects.thumbBytes(p)?.let { b -> runCatching { b.decodeToImageBitmap() }.getOrNull() } } }
    }
    AllThisCard(Modifier.fillMaxWidth().testTag("editor-proyecto-${e.id}"), contentPadding = PaddingValues(10.dp), onClick = onOpen) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(Radii.md)).background(AllThisColors.SurfaceSubtle), contentAlignment = Alignment.Center) {
            val t = thumb
            if (t != null) Image(t, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Icon(if (p == null) AllThisIcons.Warning else AllThisIcons.Photo, null, tint = AllThisColors.InkMuted, modifier = Modifier.size(32.dp))
        }
        Text(e.project?.name ?: "Proyecto sin abrir", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
        Text(e.problem ?: "${p!!.width} × ${p.height} · ${PhotoFormats.label(p.file)}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        SubtleButton("Borrar", onDelete, Modifier.semantics { contentDescription = "Borrar ${e.project?.name ?: "el proyecto que no se abre"}" }.testTag("editor-borrar-${e.id}"), icon = AllThisIcons.Delete)
    }
}
