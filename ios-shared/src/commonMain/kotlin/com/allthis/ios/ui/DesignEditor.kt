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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesomeMosaic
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
import com.allthis.ios.data.spreadable
import com.allthis.ios.data.CutClip
import com.allthis.ios.data.DesignHistory
import com.allthis.ios.data.DesignArc
import com.allthis.ios.data.bent
import com.allthis.ios.data.DesignImage
import com.allthis.ios.data.DesignItem
import com.allthis.ios.data.DesignKind
import com.allthis.ios.data.DesignMovie
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.LightBelow
import com.allthis.ios.data.lightBelow
import com.allthis.ios.data.maybeClear
import com.allthis.ios.data.lasting
import com.allthis.ios.data.withPass
import com.allthis.ios.data.withTime
import com.allthis.ios.data.DesignProject
import com.allthis.ios.data.DesignProjects
import com.allthis.ios.data.DesignShelf
import com.allthis.ios.data.DesignSpot
import com.allthis.ios.data.Designs
import com.allthis.ios.data.Device
import com.allthis.ios.data.ArtKind
import com.allthis.ios.data.ExportState
import com.allthis.ios.data.PhotoExporter
import com.allthis.ios.data.Store
import com.allthis.ios.data.blank
import com.allthis.ios.data.canMove
import com.allthis.ios.data.chosen
import com.allthis.ios.data.duplicated
import com.allthis.ios.data.receive
import com.allthis.ios.data.usedColors
import com.allthis.ios.data.withBackground
import com.allthis.ios.data.DesignCode
import com.allthis.ios.data.DesignWords
import com.allthis.ios.data.Pen
import com.allthis.ios.data.Sketch
import com.allthis.ios.data.withGroup
import com.allthis.ios.data.back
import com.allthis.ios.data.bring
import com.allthis.ios.data.without
import kotlinx.coroutines.withContext

private val designTabs = listOf(
    EditorTab("anadir", "Añadir", AllThisIcons.Add), EditorTab("objeto", "Editar", AllThisIcons.Edit), EditorTab("capas", "Capas", AllThisIcons.Modules),
    EditorTab("fondo", "Fondo", AllThisIcons.Image), EditorTab("exportar", "Exportar", AllThisIcons.Export),
)

private val canvasMargin = 14.dp

/** Texto que se está escribiendo: de un objeto que ya existe ([id]) o de uno nuevo. [before]: lo que decía al abrirlo. */
internal data class Writing(val id: Int?, val before: String, val text: String = before)

/** Qué se elige en «Elementos»: algo nuevo o lo que sustituye al objeto [id]. */
internal data class Choosing(val id: Int?, val kind: ArtKind?)

/**
 * Editor de un diseño. El lienzo manda: se toca, se arrastra y se amplía directamente; abajo, lo mismo con controles exactos (también
 * para VoiceOver). Cada cambio se guarda solo al soltar, con su historial.
 */
@Composable
fun DesignEditorScreen(id: String, open: (String) -> Unit, swap: (String) -> Unit, onBack: () -> Unit) {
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
    val draft = remember(id) { DesignShelf.takeDraft(id) }
    /** La página que se ve, por su número propio: ordenarlas no la cambia. */
    var shown by remember(id) { mutableStateOf(listOfNotNull(draft?.page, DesignShelf.lastSeen(id)).firstOrNull { loaded.history.where(it) >= 0 } ?: loaded.history.current.pid) }
    fun here() = maxOf(0, project.history.where(shown))
    fun base() = project.history.pages[here()]
    /** Lo último que ha pasado con las páginas. */
    var pageNews by remember(id) { mutableStateOf<String?>(null) }
    /** Lo que se ve mientras se arrastra; al soltar pasa al historial. */
    var live by remember(id) { mutableStateOf<DesignPage?>(null) }
    var guides by remember(id) { mutableStateOf<Pair<Float?, Float?>>(null to null) }
    var selected by rememberField<Set<Int>>(emptySet<Int>(), false, id)
    /** Con «Varios», cada toque suma o quita un objeto de la elección. */
    var several by rememberField(false, false, id)
    var saveError by remember(id) { mutableStateOf(stillUnsaved) }
    var touching by remember(id) { mutableStateOf(false) }
    var waiting by remember(id) { mutableStateOf(emptyList<Pair<DesignImage, DesignSpot?>>()) }
    var askLeave by remember(id) { mutableStateOf(false) }
    /** Se está eligiendo a qué página va lo elegido. */
    var carrying by remember(id) { mutableStateOf(false) }
    /** Se está viendo cómo quedaría en otra medida. */
    var looking by remember(id) { mutableStateOf(DesignShelf.looking(id)) }
    fun look(from: DesignShelf.Look?) { looking = from; DesignShelf.look(id, from) }
    /** Un diseño por rellenar (viene de una plantilla) empieza por la lista de lo que hay que cambiar. */
    val arranging = remember(id) { DesignShelf.takeSpread(id) }
    var tab by rememberField(if (arranging) "repartir" else if (base().items.any { it.empty || it.room > 0 }) "objeto" else "anadir", false, id)
    var tool by rememberField(ItemTool.CONTENT, false, id); var light by rememberField(ColorView(), false, id)
    var writing by remember(id) { mutableStateOf(draft?.let { d -> base().item(d.item).let { i -> Writing(i?.id, i?.text.orEmpty(), d.text) } }) }
    /** Se está eligiendo un elemento del catálogo. */
    var choosing by rememberField<Choosing?>(null, false, id)
    /** La foto que se está recortando. */
    var cutting by rememberField<Int?>(null, false, id); var mending by rememberField<Int?>(null, false, id)
    /** Se está eligiendo un texto con diseño. */
    var texting by rememberField(false, false, id)
    /** Se está viendo cómo queda de vídeo. */
    var watching by rememberField<DesignExportRequest?>(null, false, id)
    /** Solo la transición con la que entra la página que se ve. */
    var entrance by rememberField(false, false, id)
    var request by rememberField(DesignExportRequest(), false, id)
    val pages = project.history.pages; val at = here()
    val page = live ?: pages[at]
    /** Los colores de la página que se ve y, detrás, los de las demás. */
    val used = (listOf(page) + pages.filter { it.pid != page.pid }).usedColors()
    val measurer = rememberTextMeasurer(cacheSize = 32)
    val fonts = LocalFontFamilyResolver.current

    fun store(next: DesignProject) {
        project = next; saveError = DesignProjects.save(next).exceptionOrNull()?.message
        if (saveError == null) DesignProjects.dropUnsaved(id)
    }
    /** Guarda [h] y quita los avisos de lo anterior, que ya no serían ciertos. */
    fun keep(h: DesignHistory) {
        val was = project.history.pages
        // Lo que dura cada página y cómo entra solo cuenta para el vídeo; cómo se repartieron las fotos, para nada de lo que sale.
        fun seen(l: List<DesignPage>) = l.map { if (PhotoExporter.video) it.copy(collage = null) else it.copy(time = null, pass = null, collage = null) }
        val new = seen(h.pages); val old = seen(was); if (new != old) PhotoExporter.edited(id, ((new - old.toSet()) + (old - new.toSet())).map { it.pid }.toSet())
        pageNews = null; DesignShelf.say(id, null); store(project.copy(history = h, updatedAt = Store.now()))
    }
    fun commit(p: DesignPage? = live) {
        live = null; guides = null to null
        val h = project.history.push(p ?: return, here())
        if (h != project.history) keep(h)
    }
    fun step(h: DesignHistory) {
        live = null; guides = null to null
        // Deshacer algo de otra página la enseña: si no, parecería que no ha pasado nada. Si cambia la que se ve, no hay que moverse.
        val stays = project.history.where(shown) >= 0 && h.where(shown).let { it >= 0 && h.pages[it] != base() }
        val to = if (stays) shown else project.history.shows(h); val moved = to != shown; if (moved) selected = emptySet()
        keep(h); shown = to; DesignShelf.see(id, to)
        // Quien no ve el lienzo tiene que enterarse; en el panel de páginas ya se dice.
        if (moved && tab != "paginas") DesignShelf.say(id, "Ahora se ve la página ${here() + 1}.")
        selected = selected.filter { base().item(it) != null }.toSet()
    }
    fun see(n: Int) { commit(); DesignShelf.say(id, null); shown = project.history.pages[n].pid; selected = emptySet(); several = false; pageNews = null; DesignShelf.see(id, shown) }
    /** Un cambio en la lista de páginas; se queda a la vista la que ha cambiado. */
    fun turn(news: String?, f: (DesignHistory) -> DesignHistory) {
        commit(); val h = f(project.history); if (h == project.history) return
        keep(h); see(h.at); pageNews = news
    }
    /** Con qué se dibuja a mano y los trazos que se llevan con ese lápiz. */
    var pen by rememberField(Pen(), false, id); var sketch by remember(id) { mutableStateOf<Sketch<DesignHistory>?>(null) }
    fun drawn(h: DesignHistory, i: DesignItem) = h.push(h.pages[here()].plus(i), here())
    fun draw(s: List<Pair<Float, Float>>) { commit(); Sketch.add(sketch, project.history, shown, pen, pen.width(base()), s, ::drawn)?.let { sketch = it; keep(it.made) } }
    /** Dibujando, quita el último trazo y no el dibujo entero. */
    fun undo() { commit(); val s = sketch?.takeIf { tab == "dibujar" && it.goes(project.history, shown) && it.strokes.isNotEmpty() }
        if (s == null) step(project.history.undo()) else Sketch.less(s, s.pen.width(base()), ::drawn).let { sketch = it; keep(it.made) } }
    /** Los trazos deshechos mientras se dibuja: el historial no los tiene. */
    fun again() = sketch?.takeIf { tab == "dibujar" && it.goes(project.history, shown) && it.gone.isNotEmpty() }
    fun redo() { val s = again(); if (s == null) step(project.history.redo()) else Sketch.more(s, s.pen.width(base()), ::drawn).let { sketch = it; keep(it.made) } }
    fun fit(p: DesignPage, ids: Set<Int>) = p.copy(items = p.items.map { i ->
        // Mover o girar no cambia el alto de un texto: no hace falta medirlo.
        val was = base().item(i.id)
        if (i.id !in ids || i.locked || was != null && i.copy(x = was.x, y = was.y, rotation = was.rotation) == was) i else DesignDraw.fitted(i, measurer)
    })
    fun change(ids: Set<Int>, f: (DesignItem) -> DesignItem) { live = fit(ids.fold(live ?: base()) { p, i -> p.edit(i, f) }, ids) }
    /** Un cambio de una vez, con su paso en el historial. */
    fun now(f: (DesignPage) -> DesignPage) { commit(); commit(f(base())) }
    fun pick(i: Int, whole: Boolean) { val g = if (whole) base().withGroup(i) else setOf(i); selected = if (!several) g else if (i in selected) selected - g else selected + g }
    fun add(i: DesignItem) {
        commit()
        val p = base().plus(DesignDraw.fitted(Designs.sane(i), measurer))
        commit(p); selected = setOf(p.items.last().id); several = false; tab = "objeto"; tool = ItemTool.CONTENT
    }
    fun put(img: DesignImage, into: DesignSpot?) {
        commit()
        val old = project.history; val (h, n) = old.photo(img, into, or = here())
        val framed = into != null && old.pages[n].holds(into); val next = h.pages[n]
        keep(h)
        // Se pidió en otra página: va allí, sin quitar de la vista la que se está usando.
        if (next.pid != shown) { DesignShelf.say(id, "La foto se ha puesto en la página ${n + 1}."); return }
        // Pedida desde la lista de lo que hay que cambiar: se queda la lista, para seguir con la siguiente.
        if (framed && selected.isEmpty() && tab == "objeto") return
        selected = setOf(into?.id?.takeIf { framed } ?: next.items.last().id); several = false; tab = "objeto"; tool = ItemTool.CONTENT
    }
    fun arrived() { val l = waiting; waiting = emptyList(); l.forEach { (img, into) -> put(img, into) } }
    fun gone() { DesignShelf.left(id); onBack() }
    fun leave() {
        commit()
        if (saveError != null) store(project)
        if (saveError != null) askLeave = true else gone()
    }
    OverrideBack { leave() }

    DisposableEffect(id) {
        if (saveError == null) DesignProjects.dropMends(project)
        // Con un dedo en el lienzo, la foto espera: al soltar se guarda la página del gesto, que aún no la tenía.
        val place: (DesignImage, DesignSpot?) -> Unit = { img, into -> if (touching) waiting = waiting + (img to into) else put(img, into) }
        DesignShelf.attach(id, place)
        onDispose {
            DesignShelf.detach(id, place); DesignShelf.say(id, null)
            commit(); arrived()
            writing?.let { if (it.text != it.before) DesignShelf.keepDraft(id, DesignShelf.Draft(it.id, it.text, shown)) }; DesignShelf.see(id, shown)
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
        if (s is ExportState.Ready) { PhotoExporter.shared(s); if (s.paths.size == 1) Device.share(s.paths.first()) else Device.shareMany(s.paths) }
    } }
    val shelf by DesignShelf.state.collectOnUi()
    val kit = rememberKit().getOrNull()
    LaunchedEffect(shelf.adapted) { withContext(ui) { shelf.adapted?.let { (from, to) -> if (from == id) { DesignShelf.opened()
        // Si ya no se está mirando, no se quita de delante lo que se esté haciendo.
        when (looking) { null -> DesignShelf.say(id, "Copia creada: ${to.name}."); DesignShelf.Look.LIST -> { DesignShelf.look(id, null); swap(to.id) }; DesignShelf.Look.EDITOR -> { look(null); open(to.id) } }
    } } } }
    val askToLeave: @Composable () -> Unit = {
        if (askLeave) AlertDialog(
            onDismissRequest = { askLeave = false },
            title = { Text("No se han podido guardar los últimos cambios") },
            text = { Text("${saveError.orEmpty()} Si sales ahora, se pierde lo que has cambiado desde el último guardado.") },
            confirmButton = { TextButton({ askLeave = false; store(project); if (saveError == null) gone() }, Modifier.testTag("diseno-salir-reintentar")) { Text("Volver a intentarlo") } },
            dismissButton = { TextButton({
                askLeave = false; live = null; project = DesignProjects.load(id).project ?: loaded; saveError = null
                DesignProjects.dropUnsaved(id); gone()
            }, Modifier.testTag("diseno-salir-sin-guardar")) { Text("Salir sin guardar") } },
        )
    }
    if (looking != null) {
        // Se vuelve a donde se pidió: a la lista o al editor.
        val close = { if (looking == DesignShelf.Look.LIST) leave() else look(null) }
        OverrideBack { close() }
        return DesignAdaptScreen(id, pages, at, id in shelf.copying, shelf.messages[id], { SaveErrorRow(saveError) { store(project) }; askToLeave() }, close, { l, what -> DesignShelf.adapt(project, l, what, main) }) { l ->
            turn(null) { it.push(l, here()) }; look(null)
            DesignShelf.say(id, "Ahora mide ${l[0].width} × ${l[0].height}. Con Deshacer vuelve como estaba.")
        }
    }
    choosing?.let { c ->
        val old = c.id?.let(base()::item)
        return DesignArtScreen(if (old == null) "Elementos" else "Cambiar por otro", c.kind, { s ->
            choosing = null; if (old == null) add(Designs.shape(base(), s)) else now { p -> p.edit(old.id) { Designs.swap(p, it, s) } }
        }, { a -> choosing = null; if (old == null) add(Designs.art(base(), a)) else now { p -> p.edit(old.id) { Designs.swap(it, a) } } }) { choosing = null }
    }
    mending?.let(base()::item)?.takeIf { it.kind == DesignKind.IMAGE && !it.empty && !it.locked }?.let { i -> return MendScreen(id, i, { mending = null }) { f -> mending = null; now { p -> p.edit(i.id, f) } } }
    cutting?.let(base()::item)?.takeIf { it.kind == DesignKind.IMAGE && !it.empty && !it.locked }?.let { i -> return CutScreen(id, i, { cutting = null }) { f -> cutting = null; now { p -> p.edit(i.id, f) } } }
    if (texting) return DesignTextsScreen(page, used, { name, l ->
        texting = false; commit()
        val (p, new) = base().receive(l.map { DesignDraw.fitted(Designs.sane(it), measurer) })
        commit(p); selected = new; several = false; tab = "objeto"; tool = ItemTool.CONTENT; DesignShelf.say(id, "«$name» ya está en el diseño. Toca una de sus palabras para cambiarla.")
    }) { texting = false }
    // Las mismas páginas que saldrían en el archivo.
    watching?.let { w -> val l = DesignExport.pages(project, w).ifEmpty { pages }; return DesignMovieScreen(id, l, l.indexOfFirst { it.pid == page.pid }, entrance) { watching = null; entrance = false } }
    val arts = rememberDesignArts(page)
    var area by remember(id) { mutableStateOf(IntSize.Zero) }
    val margin = with(LocalDensity.current) { canvasMargin.toPx() }
    val width = minOf(area.width - 2 * margin, (area.height - 2 * margin) * page.width / page.height).toInt()
    val pictures = rememberDesignPictures(id, page, width)

    Column(Modifier.fillMaxSize()) {
        // Los cinco nombres caben siempre: con letra grande crecen hasta donde hay sitio.
        BoxWithConstraints { val most = (maxWidth / 296.dp).coerceIn(1f, 1.4f)
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            EditorAction(AllThisIcons.Back, "Volver", ::leave, Modifier.testTag("diseno-volver"), most = most)
            Box(Modifier.weight(1f))
            EditorAction(AllThisIcons.Files, if (pages.size == 1) "Páginas" else "${at + 1}/${pages.size}", { tab = "paginas" }, Modifier.testTag("diseno-paginas"), on = tab == "paginas", says = "Páginas: ${at + 1} de ${pages.size}", most = most)
            EditorAction(AllThisIcons.Tasks, "Varios", { several = !several }, Modifier.testTag("diseno-varios"), enabled = several || page.items.size > 1, on = several, most = most)
            EditorAction(AllThisIcons.Undo, "Deshacer", { undo() }, Modifier.testTag("diseno-deshacer"), enabled = project.history.canUndo, most = most)
            EditorAction(AllThisIcons.Undo, "Rehacer", { redo() }, Modifier.testTag("diseno-rehacer"), enabled = project.history.canRedo || again() != null, mirrored = true, most = most)
        }
        }
        SaveErrorRow(saveError) { store(project) }
        if (tab != "exportar") ExportOutcomeRow(export) { tab = "exportar" }
        shelf.messages[id]?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.padding(horizontal = 16.dp).semantics { liveRegion = LiveRegionMode.Polite }.testTag("diseno-mensaje")) }

        val canvas: @Composable (Modifier) -> Unit = { m ->
            Box(m.padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(Radii.lg)).background(AllThisColors.SurfaceSubtle).onSizeChanged { area = it }) {
                val what = if (selected.size > 1) "${selected.size} elegidos" else page.titles()[selected.firstOrNull()]?.let { "Elegido: $it" } ?: "Nada elegido"
                DesignCanvas(
                    // Al exportar se ve el resultado, sin marcas encima.
                    page, if (tab == "exportar" || tab == "dibujar") emptySet() else selected, guides, pictures.bitmaps::get, measurer, canvasMargin,
                    onTap = { hit ->
                        val again = hit != null && hit.id in selected && tab != "exportar" && !several
                        when {
                            hit == null -> if (!several) selected = emptySet()
                            // Tocar otra vez un grupo elige solo ese objeto; otra vez un texto, lo abre para escribir; un hueco, pide la foto.
                            again && selected.size > 1 -> selected = setOf(hit.id)
                            again -> if (hit.kind == DesignKind.TEXT && !hit.locked) writing = Writing(hit.id, hit.text) else if (hit.empty && !hit.locked && shelf.adding != id) DesignShelf.pick(id, main, DesignSpot(hit.id, hit.file, shown))
                            else -> pick(hit.id, whole = true)
                        }
                        if (hit != null && tab != "capas") tab = "objeto"
                        if (hit == null && tab == "paginas") tab = "anadir"
                    },
                    // Un dedo que empezó en otra página ya no cambia nada.
                    onLive = { p, ids, g -> if (p.pid != shown) return@DesignCanvas; if (selected != ids) { selected = ids; if (tab != "capas") tab = "objeto" }; live = fit(p, ids); guides = g },
                    onDone = { commit() },
                    Modifier.fillMaxSize().semantics { contentDescription = (if (pages.size > 1) "Página ${at + 1} de ${pages.size}. " else "") + "Lienzo de ${page.width} por ${page.height}, con ${page.items.size} ${if (page.items.size == 1) "objeto" else "objetos"}. $what. En Capas se elige cada objeto." }.testTag("diseno-lienzo"), lean = tab == "objeto" && tool == ItemTool.TILT,
                    slots = tab != "exportar", onTouch = { on -> touching = on; if (!on) arrived() },
                )
                if (tab == "dibujar") PenLayer(page, pen, canvasMargin, Modifier.matchParentSize(), { on -> touching = on; if (!on) arrived() }) { draw(it) }
                if (pictures.missing.isNotEmpty()) Column(Modifier.align(Alignment.BottomCenter).padding(12.dp).clip(RoundedCornerShape(Radii.md)).background(AllThisColors.Surface).padding(horizontal = 12.dp, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("No se puede leer una imagen de este diseño. No se ha borrado nada.", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("diseno-falta-imagen"))
                    SubtleButton("Reintentar", { pictures.retry() })
                }
            }
        }
        arts.problem?.let { why -> Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(why, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }.testTag("diseno-falta-dibujo")); arts.retry?.let { SubtleButton("Reintentar", it) }
        } }
        val panel: @Composable (Modifier) -> Unit = { m ->
            // Cada grupo y cada herramienta empiezan arriba, no donde se quedó el anterior.
            Column(m.verticalScroll(key(tab, tool, if (tab == "objeto") shown else null) { rememberScrollState() }).padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val item = selected.singleOrNull()?.let(page::item)
                when (tab) {
                    "anadir" -> AddPanel(shelf.adding == id, shelf.receiving, { writing = Writing(null, "") }, { DesignShelf.pick(id, main, DesignSpot(null, null, shown)) }, { l -> DesignShelf.logo(id, l, DesignSpot(null, null, shown, logo = true), main) }, { texting = true }, { choosing = Choosing(null, it) }, { add(DesignCode.item(base(), it)) }, { commit(); selected = emptySet(); several = false; sketch = null; tab = "dibujar" }, { c -> commit(); DesignShelf.paste(id, c, shown, main) }) { add(Designs.shape(base(), it)) }
                    "objeto" -> { if (shelf.adding == id) Arriving(shelf.receiving)
                    if (selected.size > 1) ManyPanel(
                        page, base(), selected, used, { f -> now(f) }, { f -> change(selected, f) }, { f -> live = fit(f(base()), selected) }, { commit() },
                        duplicate = { commit(); val (p, copies) = base().duplicated(selected); commit(p); selected = copies },
                        delete = { now { it.without(selected) }; selected = emptySet() },
                    ) else if (item == null) NothingChosen(page, shelf.adding == id, { writing = Writing(it.id, it.text) }) { DesignShelf.pick(id, main, DesignSpot(it.id, it.file, shown)) } else ItemPanel(
                        page, item, base().item(item.id) ?: item, used, tool, { tool = it }, { f -> change(setOf(item.id), f) }, { commit() }, { writing = Writing(item.id, item.text) },
                        duplicate = { commit(); val (p, copies) = base().duplicated(selected); commit(p); selected = copies },
                        delete = { now { it.minus(item.id) }; selected = emptySet() },
                        wholeGroup = { selected = base().withGroup(item.id) }, adding = shelf.adding == id, onSwap = { commit(); choosing = Choosing(item.id, ArtKind.entries.firstOrNull { k -> item.art?.startsWith(k.prefix) == true }) }, onPhoto = { commit(); DesignShelf.pick(id, main, DesignSpot(item.id, item.file, shown)) }, onCut = { commit(); cutting = item.id }, onMend = { commit(); mending = item.id }, onCopy = { keep -> commit(); base().item(item.id)?.let { i -> i.image?.let { val dir = DesignImages.folder(id, it); if (keep) com.allthis.ios.data.KeptCuts.add(dir, i) else CutClip.copy(dir, i) } } }, view = light, onView = { light = it },
                        light = remember(page, item.id, tool) { if (tool != ItemTool.LIGHT) null else page.lightBelow(item.id) }?.let { LightMatcher(it.with) { x ->
                            // Como en las fotos: lo que se haga mientras compara manda.
                            commit(); val h = project.history; val on = shown; fun moved() = live != null || project.history != h || shown != on || selected != setOf(x.id)
                            val b = base(); val clear = clearOnes(id, b.maybeClear(x.id)); val p = b.lightBelow(x.id, clear)
                            if (moved()) lightNo(LIGHT_MOVED) else if (p == null) lightNo(LIGHT_NONE) else { val r = lightFrom(id, p, x); val name = (p.from as LightBelow.Photo).item.id.takeIf { !p.alone }?.let { b.titles()[it] }
                                if (moved()) lightNo(LIGHT_MOVED) else r.map { LightFound(it, p.with, name?.let { "Comparada con «$it»." }.orEmpty()) } }
                        } },
                        past = { val h = project.history; PastPanel(id, item.id, remember(h, shown, item.id) { h.past(shown).of(item.id) }, { project.history }) { s -> commit(); change(setOf(item.id)) { it.back(s.item) }; commit(); null } },
                    )
                    if (selected.isEmpty() && kit?.dresses == true) SubtleButton("Poner mi estilo en todo el diseño", {
                        val was = project.history
                        turn(null) { h -> h.push(kit.on(h.pages).map { DesignDraw.fitted(it, measurer) }, here()) }
                        val fixed = if (project.pages.any { p -> p.items.any { it.locked && it.kind != DesignKind.IMAGE } }) " Lo fijado se queda como está." else ""
                        DesignShelf.say(id, (if (project.history == was) "No hay nada que cambiar con tu estilo." else "Tu estilo ya está puesto. Con Deshacer vuelve como estaba.") + fixed)
                    }, Modifier.padding(horizontal = 12.dp).testTag("diseno-poner-estilo"), icon = AllThisIcons.Star)
                    if (page.spreadable().count { selected.isEmpty() || it.id in selected } > 1) SubtleButton(if (selected.isEmpty()) "Repartir las fotos" else "Repartir las fotos elegidas", { commit(); tab = "repartir" }, Modifier.padding(horizontal = 12.dp).heightIn(min = 48.dp).testTag("diseno-repartir"), icon = Icons.Outlined.AutoAwesomeMosaic)
                    // Para rellenar una plantilla de varias páginas sin salir de la lista.
                    if (selected.isEmpty() && at < pages.lastIndex) SubtleButton("Seguir con la página ${at + 2}", { see(at + 1) }, Modifier.padding(horizontal = 12.dp).testTag("diseno-pagina-siguiente"), icon = AllThisIcons.ChevronRight)
                    if (page.items.any { it.id in selected }) SubtleButton("Llevar a otra página", { commit(); carrying = true }, Modifier.padding(horizontal = 12.dp).heightIn(min = 48.dp).testTag("diseno-llevar"), icon = AllThisIcons.Files)
                    if (selected.isNotEmpty() && page.items.any { it.kind != DesignKind.SHAPE && !it.locked }) SubtleButton("Ver todos los textos y fotos", { selected = emptySet(); several = false }, Modifier.padding(horizontal = 12.dp).testTag("diseno-ver-lista"))
                    }
                    "repartir" -> SpreadPanel(page, selected.takeIf { base().spreadable().count { i -> i.id in it } > 1 } ?: emptySet(), pages.size == 1, { f -> now(f) }, { f -> live = f(live ?: base()) }) { commit() }
                    "capas" -> LayersPanel(page, selected, { pick(it, whole = false) }, { i, up -> now { it.order(i, up) } }, gone = { val h = project.history; GonePanel(id, remember(h, shown) { h.past(shown).gone() }, room = true, { project.history }) { g -> now { it.bring(g) }; null } }) { i -> now { p -> p.edit(i) { it.copy(locked = !it.locked) } } }
                    "fondo" -> { BackgroundPanel(page, base(), used, { f -> live = f(live ?: base()) }) { commit() }
                        if (pages.size > 1) SubtleButton("Poner este fondo en todas las páginas", { turn(null) { it.push(it.pages.withBackground(base()), here()) } }, Modifier.padding(horizontal = 12.dp).testTag("diseno-fondo-todas"), enabled = pages.withBackground(page) != pages)
                    }
                    "dibujar" -> { val on = sketch?.let { it.goes(project.history, shown) && it.strokes.isNotEmpty() } == true; PenPanel(page, pen, used, on, { pen = it }) { commit(); if (on) { selected = setOf(base().items.last().id); tab = "objeto"; tool = ItemTool.CONTENT } else tab = "anadir"; sketch = null } }
                    "paginas" -> PagesPanel(
                        id, pages, at, pageNews, ::see, add = { turn("Página nueva.") { it.insert(at, base().blank()) } }, duplicate = { turn("Página duplicada.") { it.insert(at, base()) } },
                        move = { by -> turn("Ahora es la página ${at + by + 1}.") { it.move(at, by) } }, remove = { turn("Página ${at + 1} quitada. Con Deshacer vuelve.") { it.remove(at) } },
                        adapt = { commit(); selected = emptySet(); DesignShelf.say(id, null); look(DesignShelf.Look.EDITOR) },
                        movie = if (!DesignMovie.available) null else ({ MovieTime(page, pages, { t -> live = (live ?: base()).lasting(t) }, { commit() }, { turn("Todas las páginas duran lo mismo.") { it.push(it.pages.withTime(base()), here()) } }) { commit(); watching = DesignExportRequest(format = DesignFormat.VIDEO) }
                            MoviePass(page, pages, at, { now { q -> q.copy(pass = it) } }, { t -> (live ?: base()).let { q -> live = q.copy(pass = q.pass?.copy(length = t)?.clamped()) } }, { commit() }, { turn("Todas las páginas entran igual.") { it.push(it.pages.withPass(base()), here()) } }) { commit(); entrance = true; watching = DesignExportRequest(format = DesignFormat.VIDEO) } }),
                    )
                    else -> DesignExportPanel(project, page.pid, export, exports.values.any { it is ExportState.Working }, request, { request = it }, keeping = shelf.keeping == id, kept = shelf.kept[id]?.let { (p, f) -> p == page && kit?.logos.orEmpty().any { it.file == f } } == true, keep = { commit(); val now = project; val sheet = now.pages.first { it.pid == page.pid }; val texts = DesignExport.texts(sheet, fonts); DesignShelf.keepLogo(id, sheet, main) { DesignExport.logo(now, page.pid, texts) } }, watch = { commit(); watching = request.copy(page = page.pid) }) { commit(); DesignExport.start(project, it, fonts, main) }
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

    if (carrying) CarryDialog(id, pages, at, base().chosen(selected).size, !base().canMove(selected), { carrying = false }) { to, copy ->
        carrying = false; val (h, new) = project.history.carry(selected, here(), to, copy)
        if (new.isEmpty()) return@CarryDialog
        keep(h); see(h.at); selected = new
        DesignShelf.say(id, "${if (copy) "Copiado" else "Movido"} a la página ${h.at + 1}, que es la que se ve. Con Deshacer vuelve como estaba.")
    }

    writing?.let { w ->
        WritingDialog(w, { writing = it }, base().item(w.id)?.bent == true) { if (w.id == null) add(Designs.text(base(), w.text)) else { change(setOf(w.id)) { DesignWords.write(it, w.text) }; commit() } }
    }

    askToLeave()
}

@Composable
internal fun WritingDialog(w: Writing, onChange: (Writing?) -> Unit, /** En curva caben menos letras. */ bent: Boolean = false, onDone: () -> Unit) = AlertDialog(
    // Tocar fuera sin querer no tira lo escrito.
    onDismissRequest = { if (w.text == w.before) onChange(null) },
    title = { Text(if (w.id == null) "Texto nuevo" else "Cambiar el texto") },
    text = { AllThisTextField(w.text, { onChange(w.copy(text = Designs.cut(it, if (bent) DesignArc.LONGEST else Designs.MAX_TEXT))) }, "Texto", Modifier.testTag("diseno-escribir"), supporting = if (bent && w.text.length > DesignArc.LONGEST * 0.7f) "En curva caben ${DesignArc.LONGEST} letras; llevas ${w.text.length}." else null, singleLine = false, minLines = 3) },
    confirmButton = { TextButton({ onChange(null); onDone() }, Modifier.testTag("diseno-escribir-ok"), enabled = w.text.isNotBlank()) { Text("Listo") } },
    dismissButton = { TextButton({ onChange(null) }) { Text("Cancelar") } },
)
