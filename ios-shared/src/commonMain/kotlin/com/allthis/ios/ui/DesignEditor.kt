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
import com.allthis.ios.data.DesignSpot
import com.allthis.ios.data.Designs
import com.allthis.ios.data.Device
import com.allthis.ios.data.ExportState
import com.allthis.ios.data.PhotoExporter
import com.allthis.ios.data.Store
import com.allthis.ios.data.duplicated
import com.allthis.ios.data.withGroup
import com.allthis.ios.data.without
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
    var selected by remember(id) { mutableStateOf(emptySet<Int>()) }
    /** Con «Varios», cada toque suma o quita un objeto de la elección. */
    var several by remember(id) { mutableStateOf(false) }
    var saveError by remember(id) { mutableStateOf(stillUnsaved) }
    var touching by remember(id) { mutableStateOf(false) }
    var waiting by remember(id) { mutableStateOf(emptyList<Pair<DesignImage, DesignSpot?>>()) }
    var askLeave by remember(id) { mutableStateOf(false) }
    /** Un diseño por rellenar (viene de una plantilla) empieza por la lista de lo que hay que cambiar. */
    var tab by remember(id) { mutableStateOf(if (loaded.page.items.any { it.empty || it.room > 0 }) "objeto" else "anadir") }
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
        selected = selected.filter { h.current.item(it) != null }.toSet()
    }
    fun fit(p: DesignPage, ids: Set<Int>) = p.copy(items = p.items.map { i ->
        // Mover o girar no cambia el alto de un texto: no hace falta medirlo.
        val was = project.page.item(i.id)
        if (i.id !in ids || i.locked || was != null && i.copy(x = was.x, y = was.y, rotation = was.rotation) == was) i else DesignDraw.fitted(i, measurer)
    })
    fun change(ids: Set<Int>, f: (DesignItem) -> DesignItem) { live = fit(ids.fold(live ?: project.page) { p, i -> p.edit(i, f) }, ids) }
    /** Un cambio de una vez, con su paso en el historial. */
    fun now(f: (DesignPage) -> DesignPage) { commit(); commit(f(project.page)) }
    fun pick(i: Int, whole: Boolean) { val g = if (whole) project.page.withGroup(i) else setOf(i); selected = if (!several) g else if (i in selected) selected - g else selected + g }
    fun add(i: DesignItem) {
        commit()
        val p = project.page.plus(DesignDraw.fitted(Designs.sane(i), measurer))
        commit(p); selected = setOf(p.items.last().id); several = false; tab = "objeto"; tool = ItemTool.CONTENT
    }
    fun put(img: DesignImage, into: DesignSpot?) {
        commit()
        val framed = into != null && project.page.holds(into); val next = project.page.photo(img, into); commit(next)
        // Pedida desde la lista de lo que hay que cambiar: se queda la lista, para seguir con la siguiente.
        if (framed && selected.isEmpty() && tab == "objeto") return
        selected = setOf(if (framed) into!!.id else next.items.last().id); several = false; tab = "objeto"; tool = ItemTool.CONTENT
    }
    fun arrived() { val l = waiting; waiting = emptyList(); l.forEach { (img, into) -> put(img, into) } }
    fun leave() {
        commit()
        if (saveError != null) store(project)
        if (saveError != null) askLeave = true else onBack()
    }
    OverrideBack { leave() }

    DisposableEffect(id) {
        // Con un dedo en el lienzo, la foto espera: al soltar se guarda la página del gesto, que aún no la tenía.
        val place: (DesignImage, DesignSpot?) -> Unit = { img, into -> if (touching) waiting = waiting + (img to into) else put(img, into) }
        DesignShelf.attach(id, place)
        onDispose {
            DesignShelf.detach(id, place); DesignShelf.say(id, null)
            commit(); arrived()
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
            EditorAction(AllThisIcons.Tasks, "Varios", { several = !several }, Modifier.testTag("diseno-varios"), enabled = several || page.items.size > 1, on = several)
            EditorAction(AllThisIcons.Undo, "Deshacer", { step(project.history.undo()) }, Modifier.testTag("diseno-deshacer"), enabled = project.history.canUndo)
            EditorAction(AllThisIcons.Undo, "Rehacer", { step(project.history.redo()) }, Modifier.testTag("diseno-rehacer"), enabled = project.history.canRedo, mirrored = true)
        }
        SaveErrorRow(saveError) { store(project) }
        if (tab != "exportar") ExportOutcomeRow(export) { tab = "exportar" }
        shelf.messages[id]?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.padding(horizontal = 16.dp).semantics { liveRegion = LiveRegionMode.Polite }.testTag("diseno-mensaje")) }

        val canvas: @Composable (Modifier) -> Unit = { m ->
            Box(m.padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(Radii.lg)).background(AllThisColors.SurfaceSubtle).onSizeChanged { area = it }) {
                val what = if (selected.size > 1) "${selected.size} elegidos" else page.titles()[selected.firstOrNull()]?.let { "Elegido: $it" } ?: "Nada elegido"
                DesignCanvas(
                    // Al exportar se ve el resultado, sin marcas encima.
                    page, if (tab == "exportar") emptySet() else selected, guides, pictures.bitmaps::get, measurer, canvasMargin,
                    onTap = { hit ->
                        val again = hit != null && hit.id in selected && tab != "exportar" && !several
                        when {
                            hit == null -> if (!several) selected = emptySet()
                            // Tocar otra vez un grupo elige solo ese objeto; otra vez un texto, lo abre para escribir; un hueco, pide la foto.
                            again && selected.size > 1 -> selected = setOf(hit.id)
                            again -> if (hit.kind == DesignKind.TEXT && !hit.locked) writing = Writing(hit.id, hit.text) else if (hit.empty && !hit.locked && shelf.adding != id) DesignShelf.pick(id, main, DesignSpot(hit.id, hit.file))
                            else -> pick(hit.id, whole = true)
                        }
                        if (hit != null && tab != "capas") tab = "objeto"
                    },
                    onLive = { p, ids, g -> if (selected != ids) { selected = ids; if (tab != "capas") tab = "objeto" }; live = fit(p, ids); guides = g },
                    onDone = { commit() },
                    Modifier.fillMaxSize().semantics { contentDescription = "Lienzo de ${page.width} por ${page.height}, con ${page.items.size} ${if (page.items.size == 1) "objeto" else "objetos"}. $what. En Capas se elige cada objeto." }.testTag("diseno-lienzo"),
                    slots = tab != "exportar", onTouch = { on -> touching = on; if (!on) arrived() },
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
                val item = selected.singleOrNull()?.let(page::item)
                when (tab) {
                    "anadir" -> AddPanel(shelf.adding == id, shelf.receiving, { writing = Writing(null, "") }, { DesignShelf.pick(id, main) }) { add(Designs.shape(project.page, it)) }
                    "objeto" -> { if (shelf.adding == id) Arriving(shelf.receiving)
                    if (selected.size > 1) ManyPanel(
                        page, project.page, selected, { f -> now(f) }, { f -> change(selected, f) }, { f -> live = fit(f(project.page), selected) }, { commit() },
                        duplicate = { commit(); val (p, copies) = project.page.duplicated(selected); commit(p); selected = copies },
                        delete = { now { it.without(selected) }; selected = emptySet() },
                    ) else if (item == null) NothingChosen(page, shelf.adding == id, { writing = Writing(it.id, it.text) }) { DesignShelf.pick(id, main, DesignSpot(it.id, it.file)) } else ItemPanel(
                        page, item, project.page.item(item.id) ?: item, tool, { tool = it }, { f -> change(setOf(item.id), f) }, { commit() }, { writing = Writing(item.id, item.text) },
                        duplicate = { commit(); val (p, copies) = project.page.duplicated(selected); commit(p); selected = copies },
                        delete = { now { it.minus(item.id) }; selected = emptySet() },
                        wholeGroup = { selected = project.page.withGroup(item.id) }, adding = shelf.adding == id, onPhoto = { commit(); DesignShelf.pick(id, main, DesignSpot(item.id, item.file)) },
                    )
                    if (selected.isNotEmpty() && page.items.any { it.kind != DesignKind.SHAPE && !it.locked }) SubtleButton("Ver todos los textos y fotos", { selected = emptySet(); several = false }, Modifier.padding(horizontal = 12.dp).testTag("diseno-ver-lista"))
                    }
                    "capas" -> LayersPanel(page, selected, { pick(it, whole = false) }, { i, up -> now { it.order(i, up) } }) { i -> now { p -> p.edit(i) { it.copy(locked = !it.locked) } } }
                    "fondo" -> BackgroundPanel(page, { f -> live = f(live ?: project.page) }) { commit() }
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
                    if (w.id == null) add(Designs.text(project.page, w.text)) else { change(setOf(w.id)) { it.copy(text = w.text) }; commit() }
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
