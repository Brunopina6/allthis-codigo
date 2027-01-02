package com.allthis.ios.ui

import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.Radii
import com.allthis.ios.OverrideBack
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.BrushMask
import com.allthis.ios.data.ZoneKind
import com.allthis.ios.data.PhotoZone
import com.allthis.ios.data.BackSpot
import com.allthis.ios.data.GroundPlace
import com.allthis.ios.data.PhotoBacks
import com.allthis.ios.data.PhotoTilt
import com.allthis.ios.data.ZonePhoto
import com.allthis.ios.data.Device
import com.allthis.ios.data.ExportQuality
import com.allthis.ios.data.ExportRequest
import com.allthis.ios.data.ExportSize
import com.allthis.ios.data.ExportState
import com.allthis.ios.data.ItemPast
import com.allthis.ios.data.back
import com.allthis.ios.data.PhotoClone
import com.allthis.ios.data.files
import com.allthis.ios.data.PhotoEdit
import com.allthis.ios.data.PhotoExport
import com.allthis.ios.data.PhotoExportRecord
import com.allthis.ios.data.PhotoExporter
import com.allthis.ios.data.FilterGroup
import com.allthis.ios.data.PhotoFilter
import com.allthis.ios.data.PhotoFilters
import com.allthis.ios.data.PhotoFormats
import com.allthis.ios.data.PhotoRaw
import com.allthis.ios.data.RawInfo
import com.allthis.ios.data.PhotoGeometry
import com.allthis.ios.data.PhotoProject
import com.allthis.ios.data.PhotoProjects
import com.allthis.ios.data.PhotoRenders
import com.allthis.ios.data.Store
import com.allthis.ios.data.DesignKind
import com.allthis.ios.data.Sketch
import com.allthis.ios.data.bent
import com.allthis.ios.data.Designs
import com.allthis.ios.data.usedColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.decodeToImageBitmap
import kotlin.math.roundToInt

/** Con estos sitios abiertos, el dedo sobre la foto elige y mueve capas. */
private const val SWAPPED = "No se ha añadido: lo encontrado era de tu foto, y ahora hay otra en su lugar."
private val LAYER_TABS = setOf("", "capa", "varios", "capas", "logos", "guardados")

private enum class ShapeTool(val label: String) { CROP("Recortar"), TURN("Girar"), STRAIGHTEN("Enderezar"), TILT("Perspectiva") }

/** Dibuja [e] a un JPEG pequeño en Caché y lo devuelve listo para enseñar; o el motivo de que no se pueda. */
private suspend fun preview(p: PhotoProject, e: PhotoEdit, side: Int, name: String) = shown(name, e.clears) { PhotoProjects.renderSmall(p, e, side, 0.9f, it) }

/** [clear]: con partes transparentes, que un JPEG no guarda. */
internal suspend fun shown(name: String, clear: Boolean, draw: (String) -> String?): Pair<ImageBitmap?, String?> = PhotoRenders.one {
    val out = AppDisk.caches() + "/editor-$name." + if (clear) "png" else "jpg"
    val err = draw(out)
    val img = if (err == null) PhotoProjects.bytesOf(out)?.let { b -> runCatching { b.decodeToImageBitmap() }.getOrNull() } else null
    AppDisk.delete(out)
    img to (err ?: if (img == null) "No se puede enseñar la vista previa." else null)
}

/** Por qué no se puede enseñar la foto, con «Reintentar». */
@Composable
internal fun ViewError(why: String, modifier: Modifier, onRetry: () -> Unit) = Column(modifier.padding(12.dp).clip(RoundedCornerShape(Radii.md)).background(AllThisColors.Surface).padding(horizontal = 12.dp, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    Text(why, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("editor-vista-error"))
    SubtleButton("Reintentar", onRetry)
}

/**
 * Editor de una foto. La vista previa manda; arriba, cerrar, la medida y Exportar; debajo de la imagen, comparar y deshacer, las capas y las
 * herramientas que ya funcionan, con su nombre. Un panel abierto ocupa el sitio de esa fila. Cada
 * cambio se guarda solo al soltar, con su historial: se puede salir y seguir otro día. La foto de Fotos no se toca nunca.
 */
@Composable
fun PhotoEditorScreen(id: String, onTemplates: () -> Unit = {}, onBack: () -> Unit) {
    val (entry, stillUnsaved) = remember(id) { PhotoProjects.open(id) }
    val loaded = entry.project
    if (loaded == null || entry.problem != null) {
        Column(Modifier.fillMaxSize()) {
            ScreenTopBar("Editor de fotos", onBack)
            EmptyState(AllThisIcons.Warning, "No se puede abrir este proyecto", "${entry.problem ?: "No se encuentra"}. No se ha borrado ni cambiado nada.", Modifier.fillMaxWidth().testTag("editor-problema"))
        }
        return
    }

    var project by remember(id) { mutableStateOf(loaded) }
    /** Lo que se ve mientras se arrastra; al soltar pasa al historial. */
    var live by remember(id) { mutableStateOf<PhotoEdit?>(null) }
    var before by remember(id) { mutableStateOf(false) }
    var saveError by remember(id) { mutableStateOf(stillUnsaved) }
    var request by rememberField(ExportRequest(), false, id)
    var askLeave by remember(id) { mutableStateOf(false) }
    /** Con qué herramienta se ha entrado desde el inicio de AllEdit. */
    val start = remember(id) { StudioStart.take(id) }
    var tab by rememberField(start?.tab.orEmpty(), false, id)
    var color by rememberField(ColorView(), false, id)
    var effect by rememberField(when (start) { StudioTool.EFFECTS -> EffectSection.OVERLAY; StudioTool.FRAMES -> EffectSection.FRAME; StudioTool.DETAIL -> EffectSection.DETAIL; else -> EffectSection.FILTERS }, false, id)
    /** Vista al 100 % y el punto que se mira. */
    var close by remember(id) { mutableStateOf(false) }
    val looksUi = remember(id) { LooksUi() }
    var zone by rememberField(0, false, id)
    /** Las zonas que había al taparse la pantalla: si mientras tanto se quitó o llegó otra, el número ya no dice cuál era. */
    var zonesLeft by rememberField<List<PhotoZone>?>(null, false, id)
    var brush by rememberField(BrushView(), false, id)
    var clone by rememberField(CloneView(), false, id); var wipe by rememberField(EraseView(), false, id)
    val find = remember(id) { FindUi().also { if (start == StudioTool.CUTOUT) it.start(ZoneKind.SUBJECT) } }
    val spot = remember(id) { mutableStateOf(Offset(0.5f, 0.5f)) }
    fun closer() = close && tab == "efectos" && effect == EffectSection.DETAIL
    var shape by rememberField(if (start == StudioTool.TILT) ShapeTool.TILT else ShapeTool.CROP, false, id)
    val corners = remember(id) { CornersUi() }
    var section by rememberField(when (start) { StudioTool.FILTERS, StudioTool.EFFECTS, StudioTool.FRAMES -> PhotoSection.LOOK; StudioTool.CUTOUT, StudioTool.ZONES, StudioTool.DETAIL -> PhotoSection.RETOUCH; StudioTool.TEXT, StudioTool.STICKERS -> PhotoSection.ELEMENTS; else -> PhotoSection.ADJUST }, false, id)
    /** Las herramientas, escondidas para ver más foto; el panel abierto, más alto. */
    var shut by rememberField(false, false, id); var tall by remember(id) { mutableStateOf(false) }; var naming by remember(id) { mutableStateOf(false) }
    /** Se está dibujando una línea con el dedo. */
    var pen by remember(id) { mutableStateOf(false) }
    val layerView by rememberField(LayerView().also { v -> if (start == StudioTool.TEXT) LayerAdd.TEXT.start(v) else if (start == StudioTool.STICKERS) LayerAdd.STICKERS.start(v) }, false, id)
    val measurer = rememberTextMeasurer(cacheSize = 32)
    /** Null, aún no se sabe; dentro, null si no se puede revelar. */
    var raw by remember(id) { mutableStateOf<Result<RawInfo?>?>(null) }
    var image by remember(id) { mutableStateOf<ImageBitmap?>(null) }
    /** La edición que enseña [image]. */
    var drawn by remember(id) { mutableStateOf<PhotoEdit?>(null) }
    var imageError by remember(id) { mutableStateOf<String?>(null) }
    var retry by remember(id) { mutableStateOf(0) }
    val edit = live ?: project.history.current

    fun store(next: PhotoProject, back: Boolean = false) {
        PhotoBacks.follow(id, project.history.current.zones, next.history.current.zones, back)
        project = next; saveError = PhotoProjects.save(next).exceptionOrNull()?.message
        if (saveError == null) PhotoProjects.dropUnsaved(id)
    }
    fun commit(e: PhotoEdit? = live) {
        val h = project.history.push(e ?: return run { live = null })
        if (h != project.history) { PhotoExporter.edited(id); store(project.copy(history = h, updatedAt = Store.now())); if (saveError == null) PhotoProjects.dropUnused(id, h) }
        // Al final: quien espera a que no haya nada a medias tiene que encontrar ya guardado lo hecho.
        live = null
    }
    fun change(e: PhotoEdit) { before = false; live = e }
    fun step(h: com.allthis.ios.data.EditHistory) {
        // La zona elegida sigue siendo la misma aunque vuelvan o se vayan otras. Dos pueden ser iguales: solo se busca si ha cambiado de sitio.
        val zones = project.history.current.zones; val n = zone.coerceAtMost(zones.lastIndex); val was = zones.getOrNull(n); val to = h.current.zones
        val i = if (to.size == zones.size || to.getOrNull(n) == was) n else to.indexOf(was); if (i >= 0) zone = i
        live = null; before = false; corners.stop(); PhotoExporter.edited(id); store(project.copy(history = h, updatedAt = Store.now()), back = true)
        val ids = h.current.layers?.items.orEmpty().map { it.id }; layerView.selected = layerView.selected.filter { it in ids }.toSet()
        if (layerView.selected.isEmpty() && tab in setOf("capa", "varios")) tab = ""
    }
    val layers = remember(id, measurer, layerView) { val paper = PhotoPaper(loaded); LayerDesk(layerView, measurer, { paper.page(project.history.current) }, { live?.let(paper::page) }, { p -> change((live ?: project.history.current).copy(layers = p)) }, { commit() }, draws = true) }
    /** Las capas en cada paso, hasta el de ahora. La de ahora, con la forma que tiene la foto. */
    fun trail() = project.history.let { h -> h.states.take(h.at).map { it.layers } + layers.base() }
    /** Su foto sigue en el proyecto: guardar lo que estaba a medias puede haber echado el paso más viejo, y con él sus archivos. */
    fun keeps(i: com.allthis.ios.data.DesignItem) = project.history.photos.containsAll(i.files)
    /** Los trazos que se llevan con el mismo lápiz. */
    var sketch by remember(id) { mutableStateOf<Sketch<com.allthis.ios.data.EditHistory>?>(null) }
    fun inked(h: com.allthis.ios.data.EditHistory, i: com.allthis.ios.data.DesignItem) = com.allthis.ios.data.PhotoLayers.of(h.current, loaded.width, loaded.height).let { p -> if (p.items.size >= layers.most) null else h.push(h.current.copy(layers = p.plus(i))) }
    fun draw(s: List<Pair<Float, Float>>) { commit(); val p = layers.base(); val n = Sketch.add(sketch, project.history, 0, layerView.pen, layerView.pen.width(p), s, ::inked)
        if (n == null) { layerView.note = "Caben hasta ${layers.most} capas en una foto. Quita alguna para añadir más."; return }; sketch = n; layerView.note = null; PhotoExporter.edited(id); store(project.copy(history = n.made, updatedAt = Store.now())) }
    /** A otro sitio del editor: lo que estaba a medias se guarda. */
    fun go(to: String) { commit(); find.stop(); corners.stop(); before = false; layerView.guides = null to null; tall = false; if (to !in LAYER_TABS) { layerView.several = false; layerView.note = null }; tab = to }
    /** Al fondo directamente: el de lo ya encontrado o, si aún no se ha buscado, a encontrar el sujeto. */
    fun background() {
        go("zonas"); val l = project.history.current.zones; fun mine(z: PhotoZone) = z.kind == ZoneKind.SUBJECT && z.area?.readable == true
        val n = l.indexOfLast { mine(it) && it.invert }.takeIf { it >= 0 } ?: l.indexOfFirst(::mine)
        // Lo que busca el iPhone es de la foto del proyecto: con otra puesta en su lugar, se va a esa.
        val g = project.history.current.cover; if (g >= 0) { zone = g; brush = brush.copy(erase = false, move = true) } else if (n >= 0) zone = n else if (l.size < PhotoZone.LIMIT) find.start(ZoneKind.SUBJECT)
    }
    fun traced(s: Sketch<com.allthis.ios.data.EditHistory>) { sketch = s; PhotoExporter.edited(id); store(project.copy(history = s.made, updatedAt = Store.now())) }
    /** Dibujando, quita el último trazo y no el dibujo entero. */
    fun undo() { commit(); val s = sketch?.takeIf { tab == "dibujar" && it.goes(project.history, 0) && it.strokes.isNotEmpty() }
        if (s == null) step(project.history.undo()) else traced(Sketch.less(s, s.pen.width(layers.base()), ::inked)) }
    /** Los trazos deshechos mientras se dibuja: el historial no los tiene. */
    fun again() = sketch?.takeIf { tab == "dibujar" && it.goes(project.history, 0) && it.gone.isNotEmpty() }
    fun redo() { val s = again(); if (s == null) step(project.history.redo()) else traced(Sketch.more(s, s.pen.width(layers.base()), ::inked)) }
    fun leave() {
        commit(); find.stop()
        // Si no se pudo guardar, se intenta otra vez y, si sigue sin poderse, se pregunta antes de salir.
        if (saveError != null) store(project)
        if (saveError != null) askLeave = true else onBack()
    }
    // El gesto de volver va paso a paso: panel, capa elegida y, por último, salir.
    OverrideBack { if (tab.isNotEmpty()) go("") else if (layerView.selected.isNotEmpty() || layerView.several) layers.drop() else leave() }

    // Siempre se dibuja lo último: mientras se dibuja una, las intermedias se saltan.
    val ui = LocalUiContext.current; val fonts = LocalFontFamilyResolver.current
    LaunchedEffect(id, retry) { withContext(ui) {
        // Con la vista al 100 % puesta, esta no se ve: dibujarla solo haría esperar a la otra.
        snapshotFlow { if (closer()) null else if (before) PhotoEdit() else if (corners.marks != null) project.history.current.marking() else (live ?: project.history.current).copy(layers = null) }.conflate().collect { e ->
            if (e == null) return@collect
            val (img, err) = preview(loaded, e, PhotoProjects.PREVIEW_SIDE, "vista-$id")
            if (img != null) { image = img; drawn = e }
            imageError = err
        }
    } }
    DisposableEffect(id) {
        val record: (PhotoExportRecord) -> Unit = { store(project.copy(exports = project.exported(it).exports)) }
        PhotoExporter.attach(id, record); BrushMask.opened()
        if (zonesLeft.let { it != null && it != project.history.current.zones }) zone = 0
        // La foto elegida para una zona, llegue cuando llegue. Se queda en la mano para colocarla.
        var here = true
        val photo: suspend (ZonePhoto, () -> com.allthis.ios.data.PhotoPlace) -> Boolean? = { f, where ->
            // Con el dedo puesto se espera: el mando no puede pasar a mover otra zona.
            while (here && (live != null || corners.held || pen)) delay(50)
            if (!here) null else when (val at = where()) {
                is BackSpot -> { val r = at.put(project.history.current, f); if (r != null) { change(r.first); commit(); zone = r.second; brush = brush.copy(erase = false, move = r.first.zones[r.second].acts) }; r != null }
                is GroundPlace -> { val r = at.put(project.history.current, f); if (r != null) { change(r.first); commit(); find.stop(); zone = r.second; brush = brush.copy(erase = false, move = true)
                    // Se abre para colocarla, salvo que mientras llegaba se esté haciendo otra cosa.
                    if (tab.isEmpty() && layerView.selected.isEmpty() && !layerView.several) go("zonas") }; r != null }
                is com.allthis.ios.data.LayerPlace -> { val r = at.put(project.history.current, f, loaded.width, loaded.height); if (r != null) { change(r.first); commit(); layerView.selected = setOf(r.second); layerView.several = false; layerView.tool = ItemTool.CONTENT }; r != null }
                is com.allthis.ios.data.OverPlace -> false
            }
        }
        PhotoBacks.attach(id, photo)
        // Lo que quedara de otras veces.
        if (saveError == null) PhotoProjects.dropUnused(id, project.history)
        onDispose {
            PhotoExporter.detach(id, record); PhotoBacks.detach(id, photo); here = false
            commit(); zonesLeft = project.history.current.zones
            // La pantalla también se cierra sola (bloqueo de la app, un enlace): lo que no quepa en el disco se guarda para volver.
            if (saveError != null) store(project)
            if (saveError != null) PhotoProjects.keepUnsaved(project)
            BrushMask.closed()
        }
    }
    // Buscar el sujeto o las personas. Al cancelar o salir de «Zonas», lo que llegue tarde no se pone.
    LaunchedEffect(id, find.kind) { val k = find.kind?.takeIf { it != ZoneKind.OBJECT } ?: return@LaunchedEffect; withContext(ui) {
        val path = PhotoRenders.one { runCatching { PhotoProjects.findSource(loaded) }.getOrElse { PhotoProjects.original(loaded) } }
        val (area, why) = PhotoRenders.look { PhotoProjects.findArea(path, k == ZoneKind.PERSON) }
        // Con el dedo puesto se espera: ni se corta el trazo ni el mando pasa a mover la zona nueva.
        snapshotFlow { live }.first { it == null }
        if (find.kind != k) return@withContext
        val e = project.history.current
        if (area == null) find.error = why ?: "No se ha encontrado nada."
        else if (e.cover >= 0) find.error = SWAPPED
        else if (e.zones.size >= PhotoZone.LIMIT) find.error = "No se ha añadido: ya había ${PhotoZone.LIMIT} zonas."
        else { change(e.copy(zones = e.zones + PhotoZone(k, exposure = 0.5f, area = area))); commit(); zone = e.zones.size; brush = brush.copy(erase = false, move = false) }
        find.kind = null
    } }
    FindThings(loaded, edit, find, { snapshotFlow { live }.first { it == null } }, { before = false }) { area ->
        val e = project.history.current
        if (e.cover >= 0) find.error = SWAPPED
        else if (e.zones.size >= PhotoZone.LIMIT) find.error = "No se ha añadido: ya había ${PhotoZone.LIMIT} zonas."
        else { change(e.copy(zones = e.zones + PhotoZone(ZoneKind.OBJECT, exposure = 0.5f, area = area))); commit(); zone = e.zones.size; brush = brush.copy(erase = false, move = false) }
    }
    FindSheet(loaded, corners)
    // De dónde parte el revelado: se lee una vez, sin parar los dibujos.
    val isRaw = PhotoFormats.isRaw(loaded.file)
    LaunchedEffect(id, retry) { if (isRaw) withContext(ui) { raw = PhotoRenders.look { Result.success(runCatching { PhotoRaw.info(PhotoProjects.original(loaded)) }.getOrNull()) } } }
    val main = mainContext()
    val exports by PhotoExporter.states.collectOnUi()
    val export = exports[id]
    LaunchedEffect(export) { withContext(ui) {
        val s = export
        if (s is ExportState.Ready) { PhotoExporter.shared(s); Device.share(s.paths.first()) }
    } }

    layerView.choosing?.let { c ->
        val old = c.id?.let(layers.base()::item)
        return DesignArtScreen(if (old == null) "Añadir a la foto" else "Cambiar por otro", c.kind, { s ->
            layerView.choosing = null; if (old == null) layers.add(Designs.shape(layers.base(), s)) else layers.now { p -> p.edit(old.id) { Designs.swap(p, it, s) } }
        }, { a -> layerView.choosing = null; if (old == null) layers.add(Designs.art(layers.base(), a)) else layers.now { p -> p.edit(old.id) { Designs.swap(it, a) } } }) { layerView.choosing = null }
    }
    val sheet = layers.page(); val used = listOf(sheet).usedColors(); val arts = rememberDesignArts(sheet)
    // Al 100 % se ven más puntos de cada foto puesta.
    val pictures = rememberDesignPictures(id, sheet, if (closer()) remember(edit) { com.allthis.ios.data.PhotoGeometry.plan(loaded.width, loaded.height, edit).width } else sheet.width * PhotoProjects.PREVIEW_SIDE / maxOf(sheet.width, sheet.height)); val seen: (String) -> ImageBitmap? = pictures.bitmaps::get
    layerView.mending?.let(layers.base()::item)?.takeIf { it.kind == com.allthis.ios.data.DesignKind.IMAGE && !it.empty && !it.locked }?.let { i -> return MendScreen(id, i, { layerView.mending = null }) { f -> layerView.mending = null; layers.now { p -> p.edit(i.id, f) } } }
    layerView.cutting?.let(layers.base()::item)?.takeIf { it.kind == com.allthis.ios.data.DesignKind.IMAGE && !it.empty && !it.locked }?.let { i -> return CutScreen(id, i, { layerView.cutting = null }) { f -> layerView.cutting = null; layers.now { p -> p.edit(i.id, f) } } }
    if (layerView.texting) return DesignTextsScreen(sheet, used, { _, l -> layerView.texting = false; layers.addAll(l) }) { layerView.texting = false }
    if (layerView.coding) CodeDialog(null, { layerView.coding = false }) { c -> layers.add(com.allthis.ios.data.DesignCode.item(layers.base(), c)) }
    val item = layers.item
    /** Las capas quitadas; solo se buscan donde se enseñan. */
    val gone = if (tab == "capas" || tab.isEmpty() && section == PhotoSection.LAYERS) remember(project.history) { ItemPast(trail()).gone() } else emptyList()
    /** Con las opciones de una capa abiertas, lo que se ve depende de lo que quede elegido. */
    val where = if (tab != "capa" && tab != "varios") tab else when { layerView.selected.size > 1 -> "varios"; item == null || item.locked -> ""; else -> "capa" }

    Column(Modifier.fillMaxSize()) {
        PhotoTopBar(project, request, { request = it }, tab == "exportar", ::leave, { commit(); naming = true }) { go("exportar") }
        LooksDialogs(looksUi)
        SaveErrorRow(saveError) { store(project) }
        if (tab != "exportar") ExportOutcomeRow(export) { go("exportar") }
        val bringing = com.allthis.ios.data.PhotoBacks.state.collectOnUi().value.adding != null; if (tab != "zonas") backStatus(id)
        val lost = if (pictures.missing.isEmpty()) null else "No se puede leer una de las fotos puestas encima. Sin ella no se exporta."
        (layerView.note ?: arts.problem ?: lost)?.let { why -> Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(why, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }.testTag("editor-capas-aviso"))
            if (layerView.note == null) (if (arts.problem != null) arts.retry else pictures::retry)?.let { SubtleButton("Reintentar", it) }
        } }
        val canvas: @Composable (Modifier) -> Unit = { m ->
            val cropping = tab == "editar" && !before && corners.marks == null
            val img = image
            // Una capa que se mezcla, donde la foto es transparente, se queda como es (así sale en el PNG): los cuadros van aparte, para que no cuenten.
            val apart = img != null && !before && !closer() && edit.clears && edit.layers?.items.orEmpty().any { it.mix != com.allthis.ios.data.TopMix.NORMAL }
            Box(m.padding(horizontal = 16.dp, vertical = 4.dp).then(if (!apart) Modifier else Modifier.drawBehind {
                val gap = 8.dp.toPx(); val k = minOf((size.width - 2 * gap) / img!!.width, (size.height - 2 * gap) / img.height); val w = img.width * k; val h = img.height * k
                inset((size.width - w) / 2, (size.height - h) / 2) { checks() }
            }.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }), contentAlignment = Alignment.Center) {
                if (closer()) PhotoCloseUp(loaded, edit, before, spot, Modifier.matchParentSize(), sheet.takeIf { edit.layers != null }, seen)
                when {
                    closer() -> Unit
                    img != null -> Box(Modifier.padding(8.dp).aspectRatio(img.width.toFloat() / img.height, matchHeightConstraintsFirst = false).studioAura()
                        .cropGestures(cropping && shape == ShapeTool.CROP, { dx, dy, zoom ->
                            val now = live ?: project.history.current
                            change(PhotoGeometry.moved(loaded.width, loaded.height, now, dx, dy).let { it.copy(zoom = it.zoom * zoom).clamped() })
                        }) { commit() }) {
                        if (!before && edit.clears && !apart) Canvas(Modifier.fillMaxSize().testTag("editor-cuadros")) { checks() }
                        Image(img, if (before) "Vista previa de la foto original" else "Vista previa de la foto editada", Modifier.fillMaxSize().testTag("editor-vista"), contentScale = ContentScale.Fit)
                        if (cropping && shape != ShapeTool.TURN) ThirdsGrid(Modifier.fillMaxSize())
                        if (corners.marks != null && drawn == edit.marking()) CornersOverlay(loaded, edit, img, corners, Modifier.fillMaxSize())
                        if (tab == "zonas" && !before && find.things.picking) ThingsOverlay(edit, find.things, Modifier.fillMaxSize())
                        else if (tab == "zonas" && !before) ZonesOverlay(loaded, edit, zone, { zone = it }, brush, { live ?: project.history.current }, ::change, ::commit, Modifier.fillMaxSize())
                        else if (tab == "borrar" && !before) EraseOverlay(loaded, edit, img, wipe, { wipe = it }, { live ?: project.history.current }, ::change, ::commit, Modifier.fillMaxSize())
                        else if (tab == "clonar" && !before) CloneOverlay(loaded, edit, img, clone, { clone = it }, { live ?: project.history.current }, ::change, ::commit, Modifier.fillMaxSize())
                    }
                    imageError == null -> CircularProgressIndicator(Modifier.size(36.dp).testTag("editor-cargando"), color = AllThisColors.Sage)
                }
                // Encima de la foto, con el mismo margen: así los tiradores se ven también en el borde.
                if (img != null && edit.layers != null && !before && !closer() && corners.marks == null) {
                    if (tab in LAYER_TABS) DesignCanvas(
                        sheet, layerView.selected, layerView.guides, seen, measurer, 8.dp,
                        onTap = { hit ->
                            val again = hit != null && hit.id in layerView.selected
                            when {
                                // Eligiendo varias, tocar fuera no las suelta.
                                layerView.several -> if (hit != null) { layers.pick(hit.id, whole = true); if (layerView.selected.isEmpty() && (tab == "capa" || tab == "varios")) tab = "" }
                                hit == null -> { layers.drop(); if (tab == "capa" || tab == "varios") tab = "" }
                                // Tocar otra vez un conjunto elige solo esa parte; otra vez un texto, lo abre para escribir.
                                again && layerView.selected.size > 1 -> layers.pick(hit.id, whole = false)
                                again -> if (hit.kind == DesignKind.TEXT && !hit.locked) layerView.writing = Writing(hit.id, hit.text)
                                else -> layers.pick(hit.id, whole = true)
                            }
                        },
                        onLive = { p, ids, g -> layerView.selected = if (layerView.several) layerView.selected + ids else ids; layers.put(p, ids); layerView.guides = g }, onDone = layers::done,
                        Modifier.matchParentSize().semantics { contentDescription = "Capas sobre la foto: ${sheet.items.size}. " + (sheet.titles()[item?.id]?.let { "Elegida: $it. " } ?: "") + "Debajo se elige cada una." }.testTag("editor-capas-lienzo"), lean = tab == "capa" && layerView.tool == ItemTool.TILT,
                        slots = false, over = true,
                    ) else DesignOver(sheet, seen, 8.dp, measurer, Modifier.matchParentSize().testTag("editor-capas-dibujo"))
                }
                if (img != null && tab == "dibujar" && !before) PenLayer(sheet, layerView.pen, 8.dp, Modifier.matchParentSize(), { pen = it }) { draw(it) }
                if (before) Pill("Original", Modifier.align(Alignment.TopStart).padding(12.dp), container = AllThisColors.Surface, content = AllThisColors.Ink)
                if (!closer()) imageError?.let { ViewError(it, Modifier.align(Alignment.BottomCenter)) { imageError = null; retry++ } }
            }
        }
        // Cada grupo empieza por arriba, no donde se dejó el anterior.
        val scroll = key(where, layerView.tool) { rememberScrollState() }
        val panel: @Composable (Modifier, Dp) -> Unit = { m, room ->
            Column(m.verticalScroll(scroll).padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (where) {
                    "editar" -> ShapePanel(loaded, edit, shape, { corners.stop(); shape = it }, corners, ::change, ::commit)
                    "color" -> ColorPanel(edit, color, { color = it }, room, ::change, ::commit, isRaw, raw, { raw = null; retry++ })
                    "zonas" -> ZonesPanel(loaded, edit, zone, { zone = it; brush = brush.copy(move = false) }, brush, { brush = it }, find, { commit(); PhotoBacks.pick(id, BackSpot(project.history.current, it.n, it.behind), main) }, ::change, ::commit)
                    "borrar" -> ErasePanel(loaded, edit, wipe, { wipe }, { wipe = it }, ::change, ::commit) { marks ->
                        // Como al igualar la luz: si se cambia algo mientras rellena, manda eso.
                        commit(); val h = project.history; val r = eraseFrom(project, h.current, marks)
                        if (r.isSuccess && (live != null || project.history != h)) CHANGED else r.fold({ b -> val f = b.put(id); if (f == null) NO_ROOM else { change(h.current.copy(clones = h.current.clones + PhotoClone(0f, 0f, marks, patch = f)).clamped()); commit(); null } }, { it.message })
                    }
                    "clonar" -> ClonePanel(loaded, edit, clone, { clone = it }, ::change, ::commit)
                    "efectos" -> {
                        EffectSections(edit, effect) { effect = it }
                        when (effect) {
                            EffectSection.FILTERS -> EffectsPanel(loaded, edit, retry, ::change, ::commit)
                            EffectSection.OVERLAY -> OverlayPanel(loaded, edit, retry, ::change, ::commit)
                            EffectSection.FRAME -> FramePanel(loaded, edit, retry, ::change, ::commit)
                            EffectSection.DETAIL -> DetailPanel(edit, close, { close = it }, ::change, ::commit)
                            EffectSection.VIGNETTE -> VignettePanel(edit, ::change, ::commit)
                            EffectSection.LOOKS -> LooksPanel(loaded, edit, retry, looksUi, ::change, ::commit)
                        }
                    }
                    "capa" -> if (item != null) {
                        val saved = layers.base().item(item.id) ?: item; val t = layerView.tool.takeIf { it in item.tools() } ?: ItemTool.SIZE
                        ItemToolPanel(sheet, item, saved, used, t, { f -> layers.edit(f = f) }, layers::done, { layerView.writing = Writing(item.id, item.text) }, adding = bringing,
                            onSwap = { commit(); layerView.choosing = Choosing(item.id, com.allthis.ios.data.ArtKind.entries.firstOrNull { k -> item.art?.startsWith(k.prefix) == true }) }, onPhoto = { commit(); com.allthis.ios.data.PhotoBacks.pick(id, com.allthis.ios.data.LayerPlace(com.allthis.ios.data.DesignSpot(item.id, item.file)), main) }, onCut = { commit(); layerView.cutting = item.id }, onMend = { commit(); layerView.mending = item.id }, onCopy = { keep -> commit(); layers.base().item(item.id)?.let { i -> i.image?.let { val dir = DesignImages.folder(id, it); if (keep) com.allthis.ios.data.KeptCuts.add(dir, i) else com.allthis.ios.data.CutClip.copy(dir, i) } } }, view = layerView.light, onView = { layerView.light = it },
                            light = LightMatcher(LightWith.PHOTO) { x ->
                                // Mientras compara se puede seguir tocando. Si algo ha cambiado, lo hecho después manda y la propuesta se descarta; de aquí a ponerla no hay más esperas.
                                layers.done(); val h = project.history; val r = lightFor(project, h.current, x).map { LightFound(it, LightWith.PHOTO) }
                                if (live != null || project.history != h || layerView.selected != setOf(x.id)) lightNo(LIGHT_MOVED) else r
                            },
                            past = { PastPanel(id, item.id, remember(project.history, item.id) { ItemPast(trail()).of(item.id) }, { project.history }) { s -> layers.done(); if (!keeps(s.item)) LATE else { layers.edit { i -> i.back(s.item) }; layers.done(); null } } })
                    }
                    "varios" -> ManyPanel(sheet, layers.base(), layerView.selected, used, { f -> layers.now(f) }, { f -> layers.edit(f = f) }, { f -> layers.put(f(layers.base())) }, layers::done, layers::duplicate) { layers.remove(); if (layerView.selected.isEmpty()) tab = "" }
                    "capas" -> LayersPanel(sheet, layerView.selected, { layers.pick(it, whole = false) }, { i, up -> layers.now { it.order(i, up) } }, gone = { GonePanel(id, gone, !layers.full, { project.history }) { g -> layers.done(); if (keeps(g.item) && layers.bring(g)) null else LATE } }) { i -> layers.lock(setOf(i)) }
                    "dibujar" -> { val on = sketch?.let { it.goes(project.history, 0) && it.strokes.isNotEmpty() } == true; PenPanel(sheet, layerView.pen, used, on, { layerView.pen = it }) { go(""); if (on) { layers.drop(); layerView.selected = setOfNotNull(layers.base().items.lastOrNull()?.id); layerView.tool = ItemTool.CONTENT }; sketch = null } }
                    "guardados" -> KeptPanel(!bringing && !layers.full) { c -> go(""); com.allthis.ios.data.PhotoBacks.paste(id, c, main) }
                    "logos" -> LogosPanel(!bringing && !layers.full) { l -> go(""); com.allthis.ios.data.PhotoBacks.logo(id, l, main) }
                    else -> ExportPanel(project, export, exports.values.any { it is ExportState.Working }, request, { request = it }) { PhotoExporter.start(project, it, main, LayerInk(fonts)) }
                }
                if (where == "exportar") {
                    // Va con lo guardado: si no se ha podido guardar, ya se está diciendo arriba.
                    SubtleButton("Usar en una plantilla", { commit(); if (saveError != null) store(project); if (saveError == null) { com.allthis.ios.data.DesignShelf.restart(); onTemplates() } }, Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("editor-plantilla"), icon = AllThisIcons.Star)
                }
            }
        }
        val controls: @Composable () -> Unit = { PhotoControls(before, before || !edit.isOriginal, { commit(); corners.stop(); before = !before }, if (project.history.canUndo) ({ undo() }) else null, if (project.history.canRedo || again() != null) ({ redo() }) else null) }
        val add: (LayerAdd) -> Unit = { commit(); before = false; it.start(layerView); if (it == LayerAdd.PHOTO) com.allthis.ios.data.PhotoBacks.pick(id, com.allthis.ios.data.LayerPlace(com.allthis.ios.data.DesignSpot(null, null)), main) else if (it == LayerAdd.PASTE) com.allthis.ios.data.CutClip.state.value.clip?.let { c -> com.allthis.ios.data.PhotoBacks.paste(id, c, main) } else if (it == LayerAdd.LOGO) { layers.drop(); go("logos") } else if (it == LayerAdd.KEPT) { layers.drop(); go("guardados") } else if (it == LayerAdd.DRAW) { layers.drop(); go("dibujar") } }
        val title = when (where) { "editar" -> "Recortar"; "color" -> "Luz y color"; "zonas" -> "Zonas y fondo"; "clonar" -> "Clonar"; "borrar" -> "Borrar"; "efectos" -> effect.tool; "capa" -> item?.let { layerView.tool.named(it) }.orEmpty(); "varios" -> "Cambiar juntos"; "capas" -> "Capas"; "logos" -> "Tus logos"; "guardados" -> "Guardados"; "dibujar" -> "Dibujar"; else -> "Exportar" }
        /** Otra foto debajo de las capas: elegirla o, si ya la hay, colocarla. */
        fun ground() { val at = project.history.current.zones.indexOfLast { it.ground }; if (at < 0 && project.history.current.zones.size >= PhotoZone.LIMIT) PhotoBacks.say(id, GroundPlace.FULL) else if (at < 0) { commit(); before = false; PhotoBacks.pick(id, GroundPlace, main) } else { go("zonas"); zone = at; brush = brush.copy(erase = false, move = true) } }
        val act = PhotoToolActions(::go, { tilt -> go("editar"); shape = if (tilt) ShapeTool.TILT else ShapeTool.CROP }, { effect = it; go("efectos") }, if (com.allthis.ios.data.PhotoFinder.available) ::background else null, ::ground, add)
        /** La bandeja de herramientas o, en su sitio, el panel abierto. */
        val below: @Composable androidx.compose.foundation.layout.ColumnScope.(Modifier, Dp, Boolean) -> Unit = { m, room, wide ->
            if (where.isEmpty()) {
                if (wide) Box(Modifier.weight(1f)); val chosen = layerView.selected.isNotEmpty() || layerView.several
                PhotoTray(slide = if (chosen) null else ({ shut = it })) {
                    if (chosen) Box(Modifier.padding(top = 8.dp)) { PhotoTools(layers, section, act) } else if (!shut) {
                        if (section == PhotoSection.LAYERS) LayerStrip(layers, seen, add)
                        if (section != PhotoSection.LAYERS || sheet.items.isNotEmpty() || gone.isNotEmpty()) PhotoTools(layers, section, act, gone.size)
                        else Text("Aún no hay capas. Con «Añadir» pones textos, pegatinas o formas sobre la foto.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp).testTag("editor-sin-capas"))
                    }
                    if (chosen) LayerStrip(layers, seen, add) else PhotoNav(section, shut) { if (it == section) shut = !shut else { section = it; shut = false } }
                }
            } else {
                // Solo se ofrece más alto si queda algo por ver (antes de medirse, el tope es el mayor número).
                val more = tall || scroll.maxValue in 1 until Int.MAX_VALUE; val slide: ((Boolean) -> Unit)? = if (wide) null else ({ down -> if (!down) tall = more else if (tall) tall = false else go("") })
                PhotoTray(if (wide) Modifier.weight(1f) else Modifier, slide) { PhotoPanelHead(title, where, if (wide || !more) null else tall, { tall = it }, slide) { go("") }; panel(m.testTag("editor-panel"), room) }
            }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            // Tumbado (o poca altura): la foto a un lado y las herramientas al otro, para que ninguna tape a la otra.
            if (maxWidth > maxHeight * 1.25f) Row(Modifier.fillMaxSize()) {
                Column(Modifier.weight(1f).fillMaxHeight()) { canvas(Modifier.weight(1f).fillMaxWidth()); controls() }
                Column(Modifier.weight(1f).fillMaxHeight()) { below(Modifier.weight(1f).fillMaxWidth(), this@BoxWithConstraints.maxHeight - 48.dp, true) }
            } else {
                // La curva se maneja con el dedo: tiene que verse entera, aunque la foto ceda un poco.
                val limit = maxHeight * if (tall) 0.64f else if (tab == "color" && color.section == ColorSection.CURVES || tab == "capa" && layerView.curving(item)) 0.56f else 0.46f
                Column(Modifier.fillMaxSize()) {
                    canvas(Modifier.weight(1f).fillMaxWidth())
                    controls()
                    below(Modifier.fillMaxWidth().heightIn(max = limit), limit, false)
                }
            }
        }
    }

    if (naming) RenameDialog(id, project.name, { naming = false }) { n -> store(project.copy(name = com.allthis.ios.data.Designs.cut(n.trim(), 60).ifBlank { "Foto" })); saveError.also { if (it == null) naming = false } }
    layerView.writing?.let { w -> WritingDialog(w, { layerView.writing = it }, layers.base().item(w.id)?.bent == true) { layers.write(w) } }

    if (askLeave) AlertDialog(
        onDismissRequest = { askLeave = false },
        title = { Text("No se han podido guardar los últimos cambios") },
        text = { Text("${saveError.orEmpty()} Si sales ahora, se pierde lo que has cambiado desde el último guardado. La foto original está intacta.") },
        confirmButton = { TextButton({ askLeave = false; store(project); if (saveError == null) onBack() }, Modifier.testTag("editor-salir-reintentar")) { Text("Volver a intentarlo") } },
        dismissButton = { TextButton({
            // Se vuelve a lo guardado: al reabrir enseguida se reutiliza esta misma pantalla.
            askLeave = false; live = null; project = PhotoProjects.load(id).project ?: loaded; saveError = null
            PhotoProjects.dropUnsaved(id); onBack()
        }, Modifier.testTag("editor-salir-sin-guardar")) { Text("Salir sin guardar") } },
    )
}

@Composable
private fun ShapePanel(p: PhotoProject, e: PhotoEdit, tool: ShapeTool, onTool: (ShapeTool) -> Unit, corners: CornersUi, change: (PhotoEdit) -> Unit, commit: () -> Unit) {
    ToolChips(ShapeTool.entries, tool, { it.label }, { "editor-${it.name.lowercase()}" }, onTool)
    if (e.cover >= 0) Text("Has puesto otra foto en lugar de la tuya: aquí cambia el marco, pero ella no se gira ni se inclina. Se coloca en «Cambiar foto».", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(horizontal = 24.dp).testTag("editor-forma-otra-foto"))
    when (tool) {
        ShapeTool.CROP -> {
            ToolChips(listOf<String?>(null) + PhotoGeometry.aspects, e.aspect, { it ?: "Original" }, { "editor-proporcion-${it ?: "original"}" }, { change(e.copy(aspect = it)); commit() })
            EditorSlider("Ampliar", e.zoom, 1f..5f, "${(e.zoom * 100).roundToInt()} %", 1f, "editor-zoom", { change(e.copy(zoom = it)) }, commit)
            Text("Arrastra la foto para elegir qué parte se queda.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(horizontal = 36.dp))
            // Lo mismo sin arrastrar, para quien usa VoiceOver o no puede hacer el gesto.
            // Si el recorte ya ocupa todo ese lado no hay nada que mover: se dice en vez de apuntar cambios que no se ven.
            val f = PhotoGeometry.frame(p.width, p.height, e)
            val roomX = f.fw - f.cw >= 0.5; val roomY = f.fh - f.ch >= 0.5
            EditorSlider("Izquierda o derecha", e.cx, 0f..1f, if (roomX) "${(e.cx * 100).roundToInt()} %" else "Sin margen", 0.5f, "editor-cx", { change(e.copy(cx = it)) }, commit, enabled = roomX)
            EditorSlider("Arriba o abajo", e.cy, 0f..1f, if (roomY) "${(e.cy * 100).roundToInt()} %" else "Sin margen", 0.5f, "editor-cy", { change(e.copy(cy = it)) }, commit, enabled = roomY)
        }
        ShapeTool.TURN -> Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SubtleButton("A la izquierda", { change(e.turned(false)); commit() }, Modifier.testTag("editor-girar-izquierda"), icon = AllThisIcons.Undo)
            SubtleButton("A la derecha", { change(e.turned(true)); commit() }, Modifier.testTag("editor-girar-derecha"), icon = AllThisIcons.Refresh)
            SubtleButton("Espejo", { change(e.mirrored()); commit() }, Modifier.testTag("editor-espejo"), icon = AllThisIcons.Swap)
        }
        ShapeTool.STRAIGHTEN -> EditorSlider("Enderezar", e.straighten, -45f..45f, "${signed(e.straighten.roundToInt())}°", 0f, "editor-enderezar-valor", { change(e.copy(straighten = it)) }, commit)
        ShapeTool.TILT -> if (corners.marks != null) CornersPanel(p, e, corners, change, commit) else {
            Text("Pon rectas las líneas de un edificio, un cuadro o una hoja. Se recorta lo justo para que no queden esquinas vacías.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(horizontal = 24.dp))
            val max = PhotoTilt.MAX
            EditorSlider("De arriba abajo", e.tiltV, -max..max, "${signed(e.tiltV.roundToInt())}°", 0f, "editor-perspectiva-v", { change(e.copy(tiltV = it)) }, commit, step = 1f)
            EditorSlider("De lado a lado", e.tiltH, -max..max, "${signed(e.tiltH.roundToInt())}°", 0f, "editor-perspectiva-h", { change(e.copy(tiltH = it)) }, commit, step = 1f)
            CornersPanel(p, e, corners, change, commit)
        }
    }
    if (corners.marks == null) SubtleButton("Restablecer forma", { change(e.withoutShape()); commit() }, Modifier.padding(horizontal = 24.dp).heightIn(min = 48.dp).semantics { contentDescription = "Restablecer recorte, giro y perspectiva" }.testTag("editor-restablecer-forma"), enabled = e != e.withoutShape())
}

internal val FILTER_SAMPLES = (listOf<String?>(null) + PhotoFilters.all.map { it.id }).map { (it ?: "") to PhotoEdit(filter = it) }

@Composable
private fun EffectsPanel(p: PhotoProject, e: PhotoEdit, retry: Int, change: (PhotoEdit) -> Unit, commit: () -> Unit) {
    val samples by rememberSamples(p, retry, FILTER_SAMPLES, e.raw); FilterChoices(samples, e, change, commit)
}

/** Los filtros, con sus muestras, y la intensidad. También para los vídeos. */
@Composable
internal fun FilterChoices(samples: Map<String, ImageBitmap>, e: PhotoEdit, change: (PhotoEdit) -> Unit, commit: () -> Unit) {
    var group by remember { mutableStateOf<FilterGroup?>(null) }
    Row(Modifier.fillMaxWidth().horizontalScroll(key(group) { rememberScrollState() }).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        (listOf<PhotoFilter?>(null) + PhotoFilters.all.filter { group == null || it.group == group }).forEach { f ->
            SampleTile(samples[f?.id ?: ""], f?.name ?: "Sin filtro", e.filter == f?.id, "editor-filtro-${f?.id ?: "ninguno"}") { change(e.copy(filter = f?.id, amount = 1f)); commit() }
        }
    }
    // Debajo de las muestras: en una pantalla baja, lo primero que se ve son los filtros.
    ToolChips(listOf<FilterGroup?>(null) + FilterGroup.entries, group, { it?.label ?: "Todos" }, { "editor-filtros-${it?.name?.lowercase() ?: "todos"}" }, { group = it })
    // Siempre ocupa su sitio: elegir un filtro no mueve la vista previa.
    EditorSlider("Intensidad", if (e.filter == null) 0f else e.amount, 0f..1f, if (e.filter == null) "Elige un filtro" else "${(e.amount * 100).roundToInt()} %",
        if (e.filter == null) 0f else 1f, "editor-intensidad", { if (e.filter != null) change(e.copy(amount = it)) }, commit, reset = "Al 100 %", resetLabel = "Intensidad al 100 %")
}

@Composable
private fun ExportPanel(p: PhotoProject, state: ExportState?, busy: Boolean, request: ExportRequest, onRequest: (ExportRequest) -> Unit, start: (ExportRequest) -> Unit) {
    val size = request.size; val quality = request.quality
    val plan = remember(p.history, size) { PhotoGeometry.plan(p.width, p.height, p.history.current, size.side) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ExportStatus(state, busy) { start(it as? ExportRequest ?: request) }
        PrimaryButton("Guardar en Fotos", { start(request.copy(toPhotos = true)) }, Modifier.fillMaxWidth().testTag("editor-a-fotos"), enabled = !busy, icon = AllThisIcons.Photo)
        SubtleButton("Compartir o guardar en Archivos", { start(request.copy(toPhotos = false)) }, Modifier.fillMaxWidth().testTag("editor-compartir"), icon = AllThisIcons.Share, enabled = !busy)
        Text("Tamaño: ${plan.width} × ${plan.height} píxeles", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.testTag("editor-medidas"))
        ChoiceChips(ExportSize.entries, size, { it.label }, { onRequest(request.copy(size = it)) })
        val clears = p.history.current.clears
        if (clears) Text("Se guarda en PNG, sin perder calidad y con lo quitado transparente. Algunas apps le ponen un fondo al enviarla: compártela como archivo.", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.testTag("editor-aviso-png"))
        else { Text("Calidad del JPEG", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink); ChoiceChips(ExportQuality.entries, quality, { it.label }, { onRequest(request.copy(quality = it)) }) }
        if (PhotoFormats.mayBeTransparent(p.file)) Text(if (clears) "Lo que ya era transparente en la foto original sale en blanco." else "El JPEG no admite transparencia: las partes transparentes salen en blanco.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("editor-aviso-transparencia"))
        Text("Se crea una foto nueva, sin la ubicación ni los datos de la cámara.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
    }
}
