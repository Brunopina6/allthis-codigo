package com.allthis.ios.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.Radii
import com.allthis.ios.data.DesignEntry
import com.allthis.ios.data.DesignProjects
import com.allthis.ios.data.DesignShelf
import com.allthis.ios.data.DesignSize
import com.allthis.ios.data.Designs
import com.allthis.ios.data.ExportState
import com.allthis.ios.data.PhotoExport
import com.allthis.ios.data.PhotoExporter
import com.allthis.ios.data.PhotoPicker
import com.allthis.ios.data.Store
import com.allthis.ios.data.formatMillis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Entrada del estudio de diseño: empezar uno por su tamaño y seguir con los guardados. */
@Composable
fun DesignHomeScreen(open: (String) -> Unit, templates: () -> Unit, kit: () -> Unit, logo: () -> Unit, onBack: () -> Unit) {
    val ui = LocalUiContext.current
    val main = mainContext()
    var list by remember { mutableStateOf<List<DesignEntry>?>(null) }
    var creating by rememberField(false)
    var toDelete by remember { mutableStateOf<DesignEntry?>(null) }
    var toRename by rememberField<DesignEntry?>(null)
    val shelf by remember { DesignShelf.seen(); DesignShelf.state }.collectOnUi()
    LaunchedEffect(shelf.created) { withContext(ui) { shelf.created?.let { DesignShelf.seen(); DesignShelf.look(it, null); open(it) } } }
    LaunchedEffect(shelf.changes) { withContext(ui) { list = withContext(Dispatchers.Default) { DesignProjects.list() } } }

    // Cómo ha acabado una exportación que siguió al salir del editor. Lo terminado se dice una vez.
    val exports by PhotoExporter.states.collectOnUi()
    DisposableEffect(Unit) { onDispose { PhotoExporter.states.value.keys.filter { it.startsWith("d") }.forEach(PhotoExporter::clearDone); DesignShelf.sayList(null) } }
    val news = exports.values.filter { it.id.startsWith("d") }.mapNotNull { s ->
        when (s) {
            is ExportState.Working -> "${s.text} Puedes seguir usando AllThis."
            is ExportState.Ready -> "Hay un diseño listo para compartir: ábrelo."
            is ExportState.Done -> if (s.shared) null else s.text
            is ExportState.Failed -> if (s.text == PhotoExport.CANCELLED) null else "${s.text} Abre el diseño para reintentarlo."
        }
    } + shelf.messages.filterKeys { it != com.allthis.ios.data.DesignKit.ID }.values

    val columns = if (LocalDensity.current.fontScale >= 1.4f) 1 else 2
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Estudio de diseño", onBack, icon = AllThisIcons.Image)
        // Fuera de la lista: si se ha bajado, dentro no se vería.
        shelf.listMessage?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.padding(horizontal = 16.dp).semantics { liveRegion = LiveRegionMode.Polite }.testTag("diseno-lista-aviso")) }
        LazyVerticalGrid(GridCells.Fixed(columns), Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton("Crear un diseño", { creating = true }, Modifier.fillMaxWidth().testTag("diseno-crear"), icon = AllThisIcons.Add)
                    SubtleButton("Empezar con una plantilla", templates, Modifier.fillMaxWidth().testTag("diseno-plantillas"), icon = AllThisIcons.Image)
                    SubtleButton("Collage con varias fotos", { DesignShelf.collage(main) { "Collage · ${formatMillis(Store.now())}" } }, Modifier.fillMaxWidth().testTag("diseno-collage"), enabled = shelf.adding == null, icon = AllThisIcons.Photo)
                    if (shelf.collaging) Text(gathering(shelf), style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("diseno-collage-trayendo"))
                    if (shelf.collaging && shelf.receiving) SubtleButton("Cancelar", { PhotoPicker.cancel() }, Modifier.testTag("diseno-collage-cancelar"))
                    SubtleButton("Crear un logo", logo, Modifier.fillMaxWidth().testTag("diseno-logo"), icon = AllThisIcons.Edit)
                    SubtleButton("Mi estilo", kit, Modifier.fillMaxWidth().testTag("diseno-mi-estilo"), icon = AllThisIcons.Star)
                    Text("Carteles, invitaciones, publicaciones, presentaciones y documentos con textos, fotos y formas. Todo se queda en este iPhone.", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                    news.forEach { Text(it, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("diseno-aviso")) }
                }
            }
            val entries = list?.filter { it.id !in shelf.deleting }
            if (entries == null) item(span = { GridItemSpan(maxLineSpan) }) { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(32.dp), color = AllThisColors.Sage) } }
            else if (entries.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyState(AllThisIcons.Image, "Aún no hay diseños", "Elige una plantilla o un tamaño, cambia lo que quieras y expórtalo en PNG, JPEG o PDF. Se guarda solo mientras trabajas.", Modifier.fillMaxWidth().testTag("diseno-vacio"))
            } else {
                item(span = { GridItemSpan(maxLineSpan) }) { Text("Tus diseños", style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink) }
                items(entries, key = { it.id }) { e -> DesignCard(e, e.id in shelf.copying, { DesignShelf.look(e.id, null); open(e.id) }, { toRename = e }, { DesignShelf.duplicate(e.id, main) }, { DesignShelf.look(e.id, DesignShelf.Look.LIST); open(e.id) }) { toDelete = e } }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text("Los diseños no van en las copias de AllThis. Para conservar el resultado, expórtalo a Fotos o a Archivos.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                }
            }
        }
    }

    if (creating) NewDesignDialog({ creating = false }) { name, w, h ->
        val r = DesignProjects.create(name, w, h)
        r.getOrNull()?.let { creating = false; DesignShelf.changed(); open(it.id) }
        r.exceptionOrNull()?.message
    }
    toRename?.let { e ->
        var name by rememberField(e.project?.name.orEmpty(), false, e.id)
        var problem by rememberField<String?>(null, false, e.id)
        AlertDialog(
            onDismissRequest = { toRename = null },
            title = { Text("Nombre del diseño") },
            text = { AllThisTextField(name, { name = Designs.cut(it, 60) }, "Nombre", Modifier.testTag("diseno-nombre"), supporting = problem, isError = problem != null) },
            confirmButton = { TextButton({ problem = DesignProjects.rename(e.id, name); if (problem == null) { toRename = null; DesignShelf.changed() } }, Modifier.testTag("diseno-nombre-ok"), enabled = name.isNotBlank()) { Text("Guardar") } },
            dismissButton = { TextButton({ toRename = null }) { Text("Cancelar") } },
        )
    }
    toDelete?.let { e ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("¿Borrar este diseño?") },
            text = { Text("Se borra con las copias de sus fotos y no se puede deshacer. Las fotos de tu fototeca y lo que hayas exportado se quedan.") },
            confirmButton = { TextButton({ toDelete = null; DesignShelf.delete(e.id, main) }, Modifier.testTag("diseno-borrar-si")) { Text("Borrar") } },
            dismissButton = { TextButton({ toDelete = null }) { Text("Cancelar") } },
        )
    }
}

/** [create] devuelve el motivo si no se ha podido crear. */
@Composable
internal fun NewDesignDialog(close: () -> Unit, create: (String, Int, Int) -> String?) {
    var size by rememberField<DesignSize?>(Designs.sizes.first())
    var w by rememberField("")
    var h by rememberField("")
    var problem by rememberField<String?>(null)
    AlertDialog(
        onDismissRequest = close,
        title = { Text("¿De qué tamaño?") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                (Designs.sizes + null).forEach { s ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(Radii.md)).pressable(role = Role.RadioButton) { size = s; problem = null }.semantics(mergeDescendants = true) { selected = s == size }
                            .testTag("diseno-tamano-${s?.let { Designs.sizes.indexOf(it) } ?: "propio"}"),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        RadioButton(s == size, null, Modifier.padding(start = 4.dp))
                        Column(Modifier.weight(1f)) {
                            Text(s?.label ?: "Medida propia", style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink)
                            Text(s?.let { "${it.width} × ${it.height}" } ?: "En píxeles", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        }
                    }
                }
                if (size == null) Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AllThisTextField(w, { w = it.filter(Char::isDigit).take(5); problem = null }, "Ancho", Modifier.testTag("diseno-propio-ancho"), number = true)
                    AllThisTextField(h, { h = it.filter(Char::isDigit).take(5); problem = null }, "Alto", Modifier.testTag("diseno-propio-alto"), number = true)
                }
                problem?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }.testTag("diseno-tamano-problema")) }
            }
        },
        confirmButton = {
            TextButton({
                val s = size; val pw = s?.width ?: w.toIntOrNull(); val ph = s?.height ?: h.toIntOrNull()
                problem = Designs.sizeProblem(pw, ph) ?: create(s?.label ?: "Diseño $pw × $ph", pw!!, ph!!)
            }, Modifier.testTag("diseno-crear-ok")) { Text("Crear") }
        },
        dismissButton = { TextButton(close) { Text("Cancelar") } },
    )
}

@Composable
private fun DesignCard(e: DesignEntry, copying: Boolean, onOpen: () -> Unit, onRename: () -> Unit, onDuplicate: () -> Unit, onAdapt: () -> Unit, onDelete: () -> Unit) {
    val p = e.project
    AllThisCard(Modifier.fillMaxWidth().testTag("diseno-proyecto-${e.id}"), contentPadding = PaddingValues(10.dp), onClick = onOpen) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(Radii.md)).background(AllThisColors.SurfaceSubtle).padding(8.dp), contentAlignment = Alignment.Center) {
            if (p == null) Icon(AllThisIcons.Warning, null, tint = AllThisColors.InkMuted, modifier = Modifier.size(32.dp))
            else { val pics = rememberDesignPictures(e.id, p.page, 480); DesignPreview(p.page, pics.bitmaps::get, Modifier.fillMaxSize()) }
        }
        Text(p?.name ?: "Diseño sin abrir", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
        Text(e.problem ?: (if (p!!.pages.size > 1) "${p.pages.size} páginas · " else "") + "${p.page.width} × ${p.page.height}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        val who = p?.name ?: "el diseño que no se abre"
        if (p != null) SubtleButton("Nombre", onRename, Modifier.semantics { contentDescription = "Cambiar el nombre de $who" }.testTag("diseno-renombrar-${e.id}"), icon = AllThisIcons.Edit)
        if (p != null) SubtleButton(if (copying) "Duplicando…" else "Duplicar", { if (!copying) onDuplicate() }, Modifier.semantics { contentDescription = "Duplicar $who" }.testTag("diseno-copiar-${e.id}"), icon = AllThisIcons.Duplicate)
        if (p != null) SubtleButton("Otro tamaño", onAdapt, Modifier.semantics { contentDescription = "Adaptar $who a otro tamaño" }.testTag("diseno-otro-tamano-${e.id}"), icon = AllThisIcons.Image)
        SubtleButton("Borrar", onDelete, Modifier.semantics { contentDescription = "Borrar $who" }.testTag("diseno-borrar-${e.id}"), icon = AllThisIcons.Delete)
    }
}
