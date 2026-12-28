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
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.disabled
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import kotlin.coroutines.CoroutineContext
import com.allthis.ios.data.BatchRequest
import com.allthis.ios.OverrideBack
import com.allthis.ios.data.Device
import com.allthis.ios.data.PhotoLots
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
import androidx.compose.ui.platform.LocalFontFamilyResolver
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
    val ui = LocalUiContext.current; val fonts = LocalFontFamilyResolver.current
    val main = mainContext()
    var list by remember { mutableStateOf<List<ProjectEntry>?>(null) }
    var toDelete by remember { mutableStateOf<ProjectEntry?>(null) }
    /** Elegir varias fotos para hacerles lo mismo; null = no se está eligiendo. */
    var picked by remember { mutableStateOf<Set<String>?>(null) }
    var dressing by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    val batch by PhotoLots.state.collectOnUi()
    val shelf by remember { PhotoShelf.seen(); PhotoShelf.state }.collectOnUi()
    LaunchedEffect(shelf.changes, batch.changes) { withContext(ui) { list = withContext(Dispatchers.Default) { PhotoProjects.list() } } }
    LaunchedEffect(shelf.created) { withContext(ui) { shelf.created?.let { PhotoShelf.seen(); open(it) } } }

    // Cómo ha acabado una exportación que siguió al salir del editor. Lo terminado se dice una vez.
    val exports by PhotoExporter.states.collectOnUi()
    DisposableEffect(Unit) { onDispose { PhotoExporter.states.value.keys.filter { it.startsWith("p") || it == PhotoLots.EXPORT }.forEach(PhotoExporter::clearDone); PhotoShelf.say(null); PhotoLots.left()
        if ((PhotoExporter.states.value[PhotoLots.EXPORT] as? ExportState.Failed)?.text == PhotoExport.CANCELLED) PhotoExporter.dismiss(PhotoLots.EXPORT) } }
    val lot = exports[PhotoLots.EXPORT]
    LaunchedEffect(lot) { withContext(ui) { if (lot is ExportState.Ready) { PhotoExporter.shared(lot); if (lot.paths.size == 1) Device.share(lot.paths.first()) else Device.shareMany(lot.paths) } } }
    if (picked != null) OverrideBack { picked = null }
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
        LazyVerticalGrid(GridCells.Fixed(columns), Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Eligiendo varias, aquí arriba solo quedan los avisos: las fotos tienen que verse.
                    if (picked == null) PrimaryButton(if (shelf.receiving) "Trayendo la foto…" else if (shelf.creating) "Abriendo la foto…" else "Elegir una foto", { PhotoShelf.pick(main) { "Foto · ${formatMillis(Store.now())}" } }, Modifier.fillMaxWidth().testTag("editor-elegir"), enabled = !busy, icon = AllThisIcons.Add)
                    if (picked == null && !busy) SubtleButton("Abrir desde Archivos", { PhotoShelf.pickFile(main) { "Foto · ${formatMillis(Store.now())}" } }, Modifier.heightIn(min = 48.dp).testTag("editor-archivos"))
                    if (shelf.receiving) SubtleButton("Cancelar", { PhotoPicker.cancel() }, Modifier.testTag("editor-cancelar-foto"))
                    if (picked == null) Text("Se trabaja con una copia exacta: la foto de tu fototeca no cambia. Todo se queda en este iPhone. La copia conserva la ubicación; lo que exportes, no.", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                    exportText?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("editor-exportacion")) }
                    shelf.message?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("editor-mensaje")) }
                }
            }
            val entries = list?.filter { it.id !in shelf.deleting }
            if (entries == null) item(span = { GridItemSpan(maxLineSpan) }) { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(32.dp), color = AllThisColors.Sage) } }
            else if (entries.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyState(AllThisIcons.Photo, "Aún no hay proyectos", "Recorta, endereza, ajusta la luz y el color, o ponle un filtro. Lo que dejes a medias te espera aquí.", Modifier.fillMaxWidth().testTag("editor-vacio"))
            } else {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Tus proyectos", style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
                        SubtleButton(if (picked == null) "Seleccionar" else "Terminar", { picked = if (picked == null) emptySet() else null }, Modifier.heightIn(min = 44.dp).testTag("lote-elegir"), enabled = !batch.working)
                    }
                }
                items(entries, key = { it.id }) { e -> val on = picked; val good = e.project != null && e.problem == null
                    ProjectCard(e, on?.let { good && e.id in it }, if (on != null && !good) null else ({ if (on == null) { if (!batch.working) open(e.id) } else picked = if (e.id in on) on - e.id else on + e.id })) { toDelete = e }
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text("Los proyectos no van en las copias de AllThis. Para conservar el resultado, expórtalo a Fotos o a Archivos.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                }
            }
        }
        val other = exports.values.any { it is ExportState.Working && it.id != PhotoLots.EXPORT } && (picked != null || lot is ExportState.Failed)
        // Eligiendo, solo lo que está en marcha: con letra grande el aviso y la barra juntos tapaban las fotos. Lo demás vuelve al terminar.
        val news = if (picked == null || batch.working) batch else PhotoLots.State(); val sent = lot.takeIf { it is ExportState.Working || (picked == null && it !is ExportState.Ready) }
        if (other || news != PhotoLots.State(changes = news.changes) || sent != null) BatchNews(sent, news, other, main)
        picked?.let { on ->
            // Una foto borrada o que ha dejado de abrirse ya no cuenta.
            val good = list.orEmpty().filter { it.project != null && it.problem == null && it.id !in shelf.deleting }.map { it.id }; val now = good.filter { it in on }
            BatchBar(now.size, good.size, batch.working, exports.values.any { it is ExportState.Working }, { picked = if (now.size == good.size) emptySet() else good.toSet() }, { dressing = true }) { sending = true }
            if (dressing) BatchLooksDialog(now.size, { dressing = false; picked = null; PhotoLots.dress(now, it, main) }) { dressing = false }
            if (sending) BatchExportDialog(now.size, { size, quality, toPhotos -> sending = false; picked = null; PhotoLots.export(BatchRequest(now, toPhotos, size, quality), main, LayerInk(fonts)) }) { sending = false }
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

/** Cómo va lo último que se ha hecho con varias. Fijo bajo la lista: arriba, dentro de ella, no se veía con la lista bajada. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BatchNews(lot: ExportState?, batch: PhotoLots.State, other: Boolean, main: CoroutineContext) = Column(Modifier.fillMaxWidth().background(AllThisColors.Surface).heightIn(max = 200.dp).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp).testTag("lote-aviso"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
    val fonts = LocalFontFamilyResolver.current
    ExportStatus(lot, other) { (it as? BatchRequest)?.let { r -> PhotoLots.export(r, main, LayerInk(fonts)) } }
    (if (batch.working) "Cambiando las fotos…" else batch.message)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("lote-mensaje")) }
    val ended = lot is ExportState.Done || lot is ExportState.Failed
    if (batch.undo.isNotEmpty() || (!batch.working && (batch.message != null || ended))) FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (batch.undo.isNotEmpty()) SubtleButton("Deshacer en todas", { PhotoLots.undo(main) }, Modifier.heightIn(min = 48.dp).testTag("lote-deshacer"), icon = AllThisIcons.Undo, enabled = !batch.working)
        SubtleButton("Cerrar", { PhotoExporter.dismiss(PhotoLots.EXPORT); PhotoLots.clear() }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Cerrar el aviso" }.testTag("lote-cerrar"), enabled = !batch.working)
    }
}

/** Lo que se puede hacer con las elegidas. Con letra grande los botones bajan de línea. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BatchBar(n: Int, all: Int, working: Boolean, exporting: Boolean, onAll: () -> Unit, onLooks: () -> Unit, onExport: () -> Unit) = Column(Modifier.fillMaxWidth().background(AllThisColors.Surface).padding(horizontal = 12.dp, vertical = 6.dp).testTag("lote-barra")) {
    Text(if (n == 0) "Toca las fotos que quieras" else if (n == 1) "1 elegida" else "$n elegidas", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.padding(horizontal = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }.testTag("lote-cuantas"))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        SubtleButton(if (n == all && n > 0) "Ninguna" else "Todas", onAll, Modifier.heightIn(min = 48.dp).testTag("lote-todas"), enabled = all > 0)
        SubtleButton("Ajustes", onLooks, Modifier.heightIn(min = 48.dp).testTag("lote-ajustes"), icon = AllThisIcons.Tune, enabled = n > 0 && !working)
        SubtleButton("Exportar", onExport, Modifier.heightIn(min = 48.dp).testTag("lote-exportar"), icon = AllThisIcons.Export, enabled = n > 0 && !working && !exporting)
    }
}

/** [picked]: null si no se están eligiendo fotos. [onOpen]: null si esta no se puede elegir. */
@Composable
private fun ProjectCard(e: ProjectEntry, picked: Boolean?, onOpen: (() -> Unit)?, onDelete: () -> Unit) {
    val p = e.project?.takeIf { e.problem == null }
    val ui = LocalUiContext.current
    val thumb by produceState<ImageBitmap?>(null, e.id, p?.updatedAt) {
        withContext(ui) { value = if (p == null) null else PhotoRenders.one { PhotoProjects.thumbBytes(p)?.let { b -> runCatching { b.decodeToImageBitmap() }.getOrNull() } } }
    }
    AllThisCard(Modifier.fillMaxWidth().then(if (picked == true) Modifier.border(3.dp, AllThisColors.Sage, RoundedCornerShape(Radii.lg)) else Modifier).semantics { if (onOpen == null) disabled() else if (picked != null) selected = picked }.testTag("editor-proyecto-${e.id}"), contentPadding = PaddingValues(10.dp), onClick = onOpen) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(Radii.md)).background(AllThisColors.SurfaceSubtle), contentAlignment = Alignment.Center) {
            val t = thumb
            if (t != null) Image(t, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Icon(if (p == null) AllThisIcons.Warning else AllThisIcons.Photo, null, tint = AllThisColors.InkMuted, modifier = Modifier.size(32.dp))
            if (picked == true) Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(28.dp).clip(CircleShape).background(AllThisColors.SageContainer), contentAlignment = Alignment.Center) { Icon(AllThisIcons.Check, null, tint = AllThisColors.SageDeep, modifier = Modifier.size(18.dp)) }
        }
        Text(e.project?.name ?: "Proyecto sin abrir", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
        Text(e.problem ?: "${p!!.width} × ${p.height} · ${PhotoFormats.label(p.file)}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        if (picked == null) SubtleButton("Borrar", onDelete, Modifier.semantics { contentDescription = "Borrar ${e.project?.name ?: "el proyecto que no se abre"}" }.testTag("editor-borrar-${e.id}"), icon = AllThisIcons.Delete)
    }
}
