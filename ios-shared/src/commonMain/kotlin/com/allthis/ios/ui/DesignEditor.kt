package com.allthis.ios.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.Radii
import com.allthis.ios.OverrideBack
import com.allthis.ios.data.DesignHistory
import com.allthis.ios.data.DesignImage
import com.allthis.ios.data.DesignItem
import com.allthis.ios.data.DesignKind
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.DesignProject
import com.allthis.ios.data.DesignProjects
import com.allthis.ios.data.DesignShelf
import com.allthis.ios.data.Designs
import com.allthis.ios.data.Device
import com.allthis.ios.data.ExportState
import com.allthis.ios.data.PhotoExporter
import com.allthis.ios.data.Store
import kotlinx.coroutines.withContext

private val designTabs = listOf(
    EditorTab("anadir", "Añadir", AllThisIcons.Add), EditorTab("objeto", "Editar", AllThisIcons.Edit), EditorTab("capas", "Capas", AllThisIcons.Modules),
    EditorTab("fondo", "Fondo", AllThisIcons.Image), EditorTab("exportar", "Exportar", AllThisIcons.Export),
)

private val canvasMargin = 14.dp

/** Texto que se está escribiendo: de un objeto que ya existe ([id]) o de uno nuevo. [before]: lo que decía al abrirlo. */
private data class Writing(val id: Int?, val before: String, val text: String = before)

/**
 * Editor de un diseño. El lienzo manda: se toca, se arrastra y se amplía directamente; abajo, lo mismo con controles exactos (también
 * para VoiceOver). Cada cambio se guarda solo al soltar, con su historial.
 */
@Composable
fun DesignEditorScreen(id: String, onBack: () -> Unit) {
    val (entry, stillUnsaved) = remember(id) { DesignProjects.open(id) }
    val loaded = entry.project
    if (loaded == null) {
        Column(Modifier.fillMaxSize()) {
            ScreenTopBar("Estudio de diseño", onBack)
            EmptyState(AllThisIcons.Warning, "No se puede abrir este diseño", "${entry.problem ?: "No se encuentra"}. No se ha borrado ni cambiado nada.", Modifier.fillMaxWidth().testTag("diseno-problema"))
        }
        return
    }

    var project by remember(id) { mutableStateOf(loaded) }
    /** Lo que se ve mientras se arrastra; al soltar pasa al historial. */
    var live by remember(id) { mutableStateOf<DesignPage?>(null) }
    var guides by remember(id) { mutableStateOf<Pair<Float?, Float?>>(null to null) }
    var selected by remember(id) { mutableStateOf<Int?>(null) }
    var saveError by remember(id) { mutableStateOf(stillUnsaved) }
    var askLeave by remember(id) { mutableStateOf(false) }
    var tab by remember(id) { mutableStateOf("anadir") }
    var tool by remember(id) { mutableStateOf(ItemTool.CONTENT) }
    var writing by remember(id) { mutableStateOf(DesignShelf.takeDraft(id)?.let { d -> loaded.page.item(d.item).let { i -> Writing(i?.id, i?.text.orEmpty(), d.text) } }) }
    var request by remember(id) { mutableStateOf(DesignExportRequest()) }
    val page = live ?: project.page
    val measurer = rememberTextMeasurer(cacheSize = 32)
    val fonts = LocalFontFamilyResolver.current

    fun store(next: DesignProject) {
        project = next; saveError = DesignProjects.save(next).exceptionOrNull()?.message
        if (saveError == null) DesignProjects.dropUnsaved(id)
    }
    fun commit(p: DesignPage? = live) {
        live = null; guides = null to null
        val h = project.history.push(p ?: return)
        if (h != project.history) { PhotoExporter.edited(id); store(project.copy(history = h, updatedAt = Store.now())) }
    }
    fun step(h: DesignHistory) {
        live = null; guides = null to null; PhotoExporter.edited(id); store(project.copy(history = h, updatedAt = Store.now()))
        if (h.current.item(selected) == null) selected = null
    }
    fun change(item: Int, f: (DesignItem) -> DesignItem) { live = (live ?: project.page).edit(item) { DesignDraw.fitted(f(it), measurer) } }
    fun add(i: DesignItem) {
        commit()
        val p = project.page.plus(DesignDraw.fitted(Designs.sane(i), measurer))
        commit(p); selected = p.items.last().id; tab = "objeto"; tool = ItemTool.CONTENT
    }
    fun leave() {
        commit()
        if (saveError != null) store(project)
        if (saveError != null) askLeave = true else onBack()
    }
    OverrideBack { leave() }

    DisposableEffect(id) {
        val place: (DesignImage) -> Unit = { add(Designs.image(project.page, it.file, it.width, it.height)) }
        DesignShelf.attach(id, place)
        onDispose {
            DesignShelf.detach(id, place); DesignShelf.say(id, null)
            commit()
            writing?.let { if (it.text != it.before) DesignShelf.keepDraft(id, DesignShelf.Draft(it.id, it.text)) }
            // La pantalla también se cierra sola (bloqueo de la app, un enlace): lo que no quepa en el disco se guarda para volver.
            if (saveError != null) store(project)
            if (saveError != null) DesignProjects.keepUnsaved(project)
        }
    }
    val ui = LocalUiContext.current
    val main = mainContext()
    val exports by PhotoExporter.states.collectOnUi()
    val export = exports[id]
    LaunchedEffect(export) { withContext(ui) {
        val s = export
        if (s is ExportState.Ready) { PhotoExporter.shared(s); Device.share(s.path) }
    } }
    val shelf by DesignShelf.state.collectOnUi()
    var area by remember(id) { mutableStateOf(IntSize.Zero) }
    val margin = with(LocalDensity.current) { canvasMargin.toPx() }
    val width = minOf(area.width - 2 * margin, (area.height - 2 * margin) * page.width / page.height).toInt()
    val pictures = rememberDesignPictures(id, page, width)

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            EditorAction(AllThisIcons.Back, "Volver", ::leave, Modifier.testTag("diseno-volver"))
            Box(Modifier.weight(1f))
            EditorAction(AllThisIcons.Undo, "Deshacer", { step(project.history.undo()) }, Modifier.testTag("diseno-deshacer"), enabled = project.history.canUndo)
            EditorAction(AllThisIcons.Undo, "Rehacer", { step(project.history.redo()) }, Modifier.testTag("diseno-rehacer"), enabled = project.history.canRedo, mirrored = true)
        }
        SaveErrorRow(saveError) { store(project) }
        if (tab != "exportar") ExportOutcomeRow(export) { tab = "exportar" }
        shelf.messages[id]?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.padding(horizontal = 16.dp).semantics { liveRegion = LiveRegionMode.Polite }.testTag("diseno-mensaje")) }

        val canvas: @Composable (Modifier) -> Unit = { m ->
            Box(m.padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(Radii.lg)).background(AllThisColors.SurfaceSubtle).onSizeChanged { area = it }) {
                val what = page.titles()[selected]?.let { "Elegido: $it" } ?: "Nada elegido"
                DesignCanvas(
                    // Al exportar se ve el resultado, sin marcas encima.
                    page, selected.takeIf { tab != "exportar" }, guides, pictures.bitmaps::get, measurer, canvasMargin,
                    onTap = { hit ->
                        // Tocar otra vez un texto ya elegido lo abre para escribir.
                        if (hit != null && hit.id == selected && tab != "exportar" && hit.kind == DesignKind.TEXT && !hit.locked) writing = Writing(hit.id, hit.text)
                        selected = hit?.id
                        if (hit != null && tab != "capas") tab = "objeto"
                    },
                    onLive = { i, g -> if (selected != i.id) { selected = i.id; if (tab != "capas") tab = "objeto" }; change(i.id) { i }; guides = g },
                    onDone = { commit() },
                    Modifier.fillMaxSize().semantics { contentDescription = "Lienzo de ${page.width} por ${page.height}, con ${page.items.size} ${if (page.items.size == 1) "objeto" else "objetos"}. $what. En Capas se elige cada objeto." }.testTag("diseno-lienzo"),
                )
                if (pictures.missing.isNotEmpty()) Column(Modifier.align(Alignment.BottomCenter).padding(12.dp).clip(RoundedCornerShape(Radii.md)).background(AllThisColors.Surface).padding(horizontal = 12.dp, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("No se puede leer una imagen de este diseño. No se ha borrado nada.", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("diseno-falta-imagen"))
                    SubtleButton("Reintentar", { pictures.retry() })
                }
            }
        }
        val panel: @Composable (Modifier) -> Unit = { m ->
            // Cada grupo y cada herramienta empiezan arriba, no donde se quedó el anterior.
            Column(m.verticalScroll(key(tab, tool) { rememberScrollState() }).padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val item = page.item(selected)
                when (tab) {
                    "anadir" -> AddPanel(shelf.adding == id, shelf.receiving, { writing = Writing(null, "") }, { DesignShelf.pick(id, main) }) { add(Designs.shape(project.page, it)) }
                    "objeto" -> if (item == null) NothingChosen(page.items.isEmpty()) else ItemPanel(
                        page, item, project.page.item(item.id) ?: item, tool, { tool = it }, { f -> change(item.id, f) }, { commit() }, { writing = Writing(item.id, item.text) },
                        duplicate = { commit(); val before = project.page.items.map { it.id }.toSet(); commit(project.page.duplicate(item.id)); selected = project.page.items.first { it.id !in before }.id },
                        delete = { commit(); commit(project.page.minus(item.id)); selected = null },
                    )
                    "capas" -> LayersPanel(page, selected, { selected = it }, { i, up -> commit(); commit(project.page.order(i, up)) }) { i -> commit(); commit(project.page.edit(i) { it.copy(locked = !it.locked) }) }
                    "fondo" -> BackgroundPanel(page.background) { c -> commit(); commit(project.page.copy(background = c)) }
                    else -> DesignExportPanel(page, export, exports.values.any { it is ExportState.Working }, request, { request = it }) { commit(); DesignExport.start(project, it, fonts, main) }
                }
            }
        }
        val tabs: @Composable () -> Unit = { EditorTabs(designTabs, tab, { tab = it }) }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            if (maxWidth > maxHeight * 1.25f) Row(Modifier.fillMaxSize()) {
                canvas(Modifier.weight(1f).fillMaxHeight())
                Column(Modifier.weight(1f).fillMaxHeight()) { panel(Modifier.weight(1f)); tabs() }
            } else {
                val tall = minOf(maxHeight * 0.46f, maxOf(236.dp, maxHeight * 0.36f))
                Column(Modifier.fillMaxSize()) {
                    canvas(Modifier.weight(1f).fillMaxWidth())
                    // Altura fija: cambiar de grupo no mueve ni encoge el lienzo que se está tocando.
                    panel(Modifier.fillMaxWidth().height(tall).testTag("diseno-panel"))
                    tabs()
                }
            }
        }
    }

    writing?.let { w ->
        AlertDialog(
            // Tocar fuera sin querer no tira lo escrito.
            onDismissRequest = { if (w.text == w.before) writing = null },
            title = { Text(if (w.id == null) "Texto nuevo" else "Cambiar el texto") },
            text = { AllThisTextField(w.text, { writing = w.copy(text = Designs.cut(it, Designs.MAX_TEXT)) }, "Texto", Modifier.testTag("diseno-escribir"), singleLine = false, minLines = 3) },
            confirmButton = {
                TextButton({
                    writing = null
                    if (w.id == null) add(Designs.text(project.page, w.text)) else { change(w.id) { it.copy(text = w.text) }; commit() }
                }, Modifier.testTag("diseno-escribir-ok"), enabled = w.text.isNotBlank()) { Text("Listo") }
            },
            dismissButton = { TextButton({ writing = null }) { Text("Cancelar") } },
        )
    }

    if (askLeave) AlertDialog(
        onDismissRequest = { askLeave = false },
        title = { Text("No se han podido guardar los últimos cambios") },
        text = { Text("${saveError.orEmpty()} Si sales ahora, se pierde lo que has cambiado desde el último guardado.") },
        confirmButton = { TextButton({ askLeave = false; store(project); if (saveError == null) onBack() }, Modifier.testTag("diseno-salir-reintentar")) { Text("Volver a intentarlo") } },
        dismissButton = { TextButton({
            askLeave = false; live = null; project = DesignProjects.load(id).project ?: loaded; saveError = null
            DesignProjects.dropUnsaved(id); onBack()
        }, Modifier.testTag("diseno-salir-sin-guardar")) { Text("Salir sin guardar") } },
    )
}
