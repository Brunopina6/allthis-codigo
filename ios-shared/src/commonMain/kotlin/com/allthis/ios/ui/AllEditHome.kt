package com.allthis.ios.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoAwesomeMosaic
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.DashboardCustomize
import androidx.compose.material.icons.outlined.Details
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.FilterFrames
import androidx.compose.material.icons.outlined.FilterVintage
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Transform
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.outlined.VideoSettings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.Screen
import com.allthis.ios.data.DesignEntry
import com.allthis.ios.data.Device
import com.allthis.ios.data.DesignProjects
import com.allthis.ios.data.DesignShelf
import com.allthis.ios.data.Designs
import com.allthis.ios.data.ExportState
import com.allthis.ios.data.PhotoExport
import com.allthis.ios.data.PhotoExporter
import com.allthis.ios.data.PhotoFinder
import com.allthis.ios.data.PhotoPicker
import com.allthis.ios.data.PhotoProjects
import com.allthis.ios.data.PhotoRenders
import com.allthis.ios.data.PhotoShelf
import com.allthis.ios.data.ProjectFiles
import com.allthis.ios.data.Store
import com.allthis.ios.data.Studio
import com.allthis.ios.data.StudioItem
import com.allthis.ios.data.StudioKind
import com.allthis.ios.data.TextNorm
import com.allthis.ios.data.VideoEngine
import com.allthis.ios.data.VideoPicker
import com.allthis.ios.data.VideoProjects
import com.allthis.ios.data.VideoShelf
import com.allthis.ios.data.formatMillis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.decodeToImageBitmap

private fun toolIcon(t: StudioTool): ImageVector = when (t) {
    StudioTool.CROP -> Icons.Outlined.Crop; StudioTool.FILTERS -> Icons.Outlined.FilterVintage; StudioTool.EFFECTS -> Icons.Outlined.AutoAwesome; StudioTool.CUTOUT -> Icons.Outlined.PersonOutline
    StudioTool.FRAMES -> Icons.Outlined.FilterFrames; StudioTool.SPEED -> Icons.Outlined.Speed; StudioTool.COLOR -> AllThisIcons.Tune; StudioTool.TILT -> Icons.Outlined.Transform; StudioTool.DETAIL -> Icons.Outlined.Details
    StudioTool.TEXT -> LayerAdd.TEXT.icon; StudioTool.STICKERS -> LayerAdd.STICKERS.icon
    StudioTool.ZONES -> AllThisIcons.MyLocation; StudioTool.JOIN -> Icons.Outlined.VideoLibrary; StudioTool.MUSIC -> Icons.Outlined.MusicNote; StudioTool.GRADE -> Icons.Outlined.VideoSettings; StudioTool.SHAPE -> Icons.Outlined.AspectRatio
}

/** La pantalla de un proyecto. */
internal fun projectScreen(kind: StudioKind, id: String): Screen = when (kind) { StudioKind.PHOTO -> Screen.PhotoProject(id); StudioKind.VIDEO -> Screen.VideoProject(id); StudioKind.DESIGN -> { DesignShelf.look(id, null); Screen.Design(id) } }

private class Shortcut(val label: String, val icon: ImageVector, val tag: String, val needsRoom: Boolean = false, val run: () -> Unit)

/** El inicio de AllEdit: crear, ir directo a una herramienta y seguir con cualquier proyecto. Cada botón hace algo que ya funciona. */
@Composable
internal fun AllEditScreen(go: (Screen) -> Unit, onBack: () -> Unit) {
    val ui = LocalUiContext.current; val main = mainContext(); val big = LocalDensity.current.fontScale >= 1.4f
    val photos by remember { PhotoShelf.seen(); PhotoShelf.state }.collectOnUi(); val videos by remember { VideoShelf.seen(); VideoShelf.state }.collectOnUi(); val designs by remember { DesignShelf.seen(); DesignShelf.state }.collectOnUi()
    val lists = remember { mutableStateOf<Map<StudioKind, List<StudioItem>>>(emptyMap()) }
    @Composable fun read(kind: StudioKind, changes: Int) = LaunchedEffect(kind, changes) { withContext(ui) { val l = withContext(Dispatchers.Default) { Studio.list(kind) }; lists.value = lists.value + (kind to l) } }
    read(StudioKind.PHOTO, photos.changes); read(StudioKind.VIDEO, videos.changes); read(StudioKind.DESIGN, designs.changes)
    var only by rememberField<StudioKind?>(null); var query by rememberField<String?>(null); var more by rememberField(false)
    var creating by rememberField(false); var toRename by remember { mutableStateOf<StudioItem?>(null) }; var toDelete by remember { mutableStateOf<StudioItem?>(null) }

    fun open(i: StudioItem) = go(projectScreen(i.kind, i.id))
    // Los archivos con capas. Uno que llegó con esta pantalla cerrada se queda en la lista, sin abrirse solo.
    val files by remember { ProjectFiles.seen(); ProjectFiles.state }.collectOnUi(); var toPack by remember { mutableStateOf<StudioItem?>(null) }
    LaunchedEffect(files.opened) { withContext(ui) { files.opened?.let { ProjectFiles.seen(); go(projectScreen(it.kind, it.id)) } } }
    LaunchedEffect(files.ready) { withContext(ui) { files.ready?.let { ProjectFiles.shared(); Device.share(it) } } }
    LaunchedEffect(photos.created) { withContext(ui) { photos.created?.let { PhotoShelf.seen(); StudioStart.made(it); go(Screen.PhotoProject(it)) } } }
    LaunchedEffect(videos.created) { withContext(ui) { videos.created?.let { VideoShelf.seen(); StudioStart.made(it); go(Screen.VideoProject(it)) } } }

    LaunchedEffect(designs.created) { withContext(ui) { designs.created?.let { DesignShelf.seen(); go(projectScreen(StudioKind.DESIGN, it)) } } }

    val busy = designs.collaging || photos.receiving || photos.creating || videos.busy
    fun photo(t: StudioTool? = null, files: Boolean = false) { StudioStart.choose(t); val name = { "Foto · ${formatMillis(Store.now())}" }; if (files) PhotoShelf.pickFile(main, name) else PhotoShelf.pick(main, name) }
    fun video(t: StudioTool? = null, files: Boolean = false) { StudioStart.choose(t); VideoShelf.pick(null, files, main) { "Vídeo · ${formatMillis(Store.now())}" } }

    val exports by PhotoExporter.states.collectOnUi()
    DisposableEffect(Unit) { onDispose { PhotoExporter.states.value.keys.forEach(PhotoExporter::clearDone); PhotoShelf.say(null); VideoShelf.say(null); DesignShelf.sayList(null); ProjectFiles.say(null) } }
    val news = listOfNotNull(photos.message, videos.message, designs.listMessage, files.message) + exports.values.mapNotNull { s ->
        when (s) {
            is ExportState.Working -> "${s.text} Puedes seguir usando AllThis${if (s.id.startsWith("v")) ", sin salir de la app" else ""}."
            is ExportState.Ready -> "Hay algo listo para compartir: abre su proyecto."
            is ExportState.Done -> if (s.shared) null else s.text
            is ExportState.Failed -> if (s.text == PhotoExport.CANCELLED) null else "${s.text} Abre el proyecto para reintentarlo."
        }
    }
    fun tool(t: StudioTool) = Shortcut(t.label, toolIcon(t), "alledit-${t.name.lowercase()}", true) { if (t.video) video(t) else photo(t) }
    val fourth = if (PhotoFinder.available) StudioTool.CUTOUT else StudioTool.ZONES
    val first = listOf(StudioTool.CROP, StudioTool.FILTERS, StudioTool.EFFECTS, fourth, StudioTool.SPEED, StudioTool.FRAMES).map(::tool) + Shortcut("Varias fotos", Icons.Outlined.Collections, "alledit-varias") { go(Screen.PhotoEditor) }
    val rest = (listOf(StudioTool.TEXT, StudioTool.STICKERS, StudioTool.COLOR, StudioTool.TILT, StudioTool.DETAIL, StudioTool.ZONES).filter { it != fourth } + listOf(StudioTool.JOIN, StudioTool.MUSIC, StudioTool.SHAPE) + listOfNotNull(StudioTool.GRADE.takeIf { VideoEngine.paints })).map(::tool) +
        Shortcut("Collage", Icons.Outlined.AutoAwesomeMosaic, "alledit-collage", true) { DesignShelf.collage(main) { "Collage · ${formatMillis(Store.now())}" } } + listOfNotNull(if (VideoEngine.paints) Shortcut("Plantillas de vídeo", Icons.Outlined.VideoLibrary, "alledit-plantillas-video") { go(Screen.VideoTemplates) } else null) + Shortcut("Crear un logo", Icons.Outlined.Draw, "alledit-logo") { go(Screen.DesignLogo) } + Shortcut("Mi estilo", Icons.Outlined.Palette, "alledit-estilo") { go(Screen.DesignKit) } + Shortcut("Espacio de vídeos", Icons.Outlined.Storage, "alledit-espacio") { go(Screen.VideoEditor) }
    val all = Shortcut(if (more) "Menos" else "Más", if (more) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.GridView, "alledit-mas") { more = !more }
    val tools = if (more) first + rest + all else first + all

    val hidden = photos.deleting + videos.deleting + designs.deleting
    val whole = if (lists.value.size < StudioKind.entries.size) null else Studio.merge(lists.value.values).filter { it.id !in hidden }
    val words = TextNorm.normalize(query.orEmpty().trim()); val shown = whole.orEmpty().filter { (only == null || it.kind == only) && (words.isEmpty() || TextNorm.normalize(it.name ?: "").contains(words)) }

    LazyColumn(Modifier.fillMaxSize().studioBackground(AllThisColors.Sage).testTag("alledit-inicio"), contentPadding = PaddingValues(bottom = 24.dp)) {
        item(key = "arriba") { TopRow(query != null, !whole.isNullOrEmpty(), busy, onBack, { query = if (query == null) "" else null }, { photo(files = true) }, { video(files = true) }, files.work == null) { ProjectFiles.pick(main) } }
        item(key = "crear") { Starts(big, busy, { video() }, { photo() }, { creating = true }) { go(Screen.DesignTemplates) } }
        if (busy || files.work != null || news.isNotEmpty()) item(key = "avisos") { Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp).studioKey(radius = 18.dp).padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (busy) Say(if (designs.collaging && (designs.receiving || !videos.busy)) gathering(designs) else if (videos.busy) (if (videos.id == null) bringing(videos) else "Se están trayendo archivos a un proyecto.") else if (photos.receiving) "Trayendo la foto…" else "Abriendo la foto…", "alledit-trayendo")
            if (designs.collaging && designs.receiving || photos.receiving || videos.receiving > 0 && videos.id == null) SubtleButton("Cancelar", { StudioStart.choose(null); if (photos.receiving || designs.collaging && designs.receiving) PhotoPicker.cancel() else VideoPicker.cancel() }, Modifier.heightIn(min = 48.dp).testTag("alledit-cancelar"))
            files.work?.let { Say(if (files.stopping) "Cancelando…" else it.says, "alledit-archivo"); if (!files.stopping) SubtleButton("Cancelar", ProjectFiles::stop, Modifier.heightIn(min = 48.dp).testTag("alledit-archivo-cancelar")) }
            news.forEach { Say(it, "alledit-aviso") }
        } }
        item(key = "herramientas") { Tools(tools, if (big) 2 else 4, busy) }
        item(key = "proyectos") { ProjectsBar(only, whole.orEmpty().map { it.kind }.toSet()) { only = it } }
        query?.let { q -> item(key = "buscar") { AllThisTextField(q, { query = Designs.cut(it, 60) }, "Buscar por nombre", Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).testTag("alledit-buscar")) } }
        if (whole == null) item(key = "leyendo") { Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(32.dp), color = AllThisColors.Sage) } }
        else if (shown.isEmpty()) item(key = "vacio") { Empty(whole.isEmpty(), only, words.isNotEmpty()) }
        items(shown, key = { it.id }) { i -> val copying = i.id in photos.copying || i.id in videos.copying || i.id in designs.copying
            ProjectRow(i, copying, { open(i) }, { toRename = i }, { when (i.kind) { StudioKind.PHOTO -> PhotoShelf.duplicate(i.id, main); StudioKind.VIDEO -> VideoShelf.duplicate(i.id, main); StudioKind.DESIGN -> DesignShelf.duplicate(i.id, main) } },
                if (i.kind == StudioKind.DESIGN) ({ DesignShelf.look(i.id, DesignShelf.Look.LIST); go(Screen.Design(i.id)) }) else null, if (i.kind != StudioKind.VIDEO && files.work == null) ({ toPack = i }) else null) { toDelete = i } }
        if (!whole.isNullOrEmpty()) item(key = "nota") { Text("Los proyectos se quedan en este iPhone y no van en las copias de AllThis. Para conservar el resultado, expórtalo a Fotos o a Archivos. Para seguir en otro iPhone con una foto o un diseño, «Guardar con capas» en sus opciones.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) }
    }

    if (creating) NewDesignDialog({ creating = false }) { name, w, h -> val r = DesignProjects.create(name, w, h); r.getOrNull()?.let { creating = false; DesignShelf.changed(); go(Screen.Design(it.id)) }; r.exceptionOrNull()?.message }
    toRename?.let { i -> RenameDialog(i.id, i.name.orEmpty(), { toRename = null }) { name -> val no = when (i.kind) { StudioKind.PHOTO -> PhotoProjects.rename(i.id, name); StudioKind.VIDEO -> VideoProjects.rename(i.id, name); StudioKind.DESIGN -> DesignProjects.rename(i.id, name) }
        if (no == null) { toRename = null; when (i.kind) { StudioKind.PHOTO -> PhotoShelf.changed(); StudioKind.VIDEO -> VideoShelf.changed(); StudioKind.DESIGN -> DesignShelf.changed() } }; no } }
    toPack?.let { i ->
        AlertDialog(
            onDismissRequest = { toPack = null },
            title = { Text("Guardar con capas") },
            text = { Text("Se crea un archivo para seguir editando «${i.name}» en otro iPhone con AllThis.\n\nLleva las fotos enteras, también lo recortado o tapado, con su ubicación si la tienen, y las letras que hayas añadido. Va sin cifrar: dáselo solo a quien pueda verlo todo.\n\nNo lleva los pasos anteriores.", Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = { TextButton({ toPack = null; ProjectFiles.make(i.kind, i.id, main) }, Modifier.testTag("alledit-capas-si")) { Text("Crear") } },
            dismissButton = { TextButton({ toPack = null }) { Text("Cancelar") } },
        )
    }
    toDelete?.let { i ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text(i.name?.let { "¿Borrar «$it»?" } ?: "¿Borrar este proyecto?") },
            text = { Text("Se borran el proyecto y las copias de sus archivos, y no se puede deshacer. Lo de tu fototeca y lo que hayas exportado se queda.") },
            confirmButton = { TextButton({ toDelete = null; when (i.kind) { StudioKind.PHOTO -> PhotoShelf.delete(i.id, main); StudioKind.VIDEO -> VideoShelf.delete(i.id, main); StudioKind.DESIGN -> DesignShelf.delete(i.id, main) } }, Modifier.testTag("alledit-borrar-si")) { Text("Borrar") } },
            dismissButton = { TextButton({ toDelete = null }) { Text("Cancelar") } },
        )
    }
}

internal fun gathering(s: DesignShelf.State) = if (!s.receiving) "Preparando el collage…" else (if (s.gathering == 1) "Trayendo la foto…" else "Trayendo ${s.gathering} fotos…") + " Las que estén en iCloud tardan más."

@Composable
private fun Say(text: String, tag: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag(tag))

@Composable
private fun Round(icon: ImageVector, says: String, tag: String, enabled: Boolean = true, onClick: () -> Unit) = Box(Modifier.size(48.dp).clip(CircleShape).pressable(enabled, onClick = onClick).semantics { contentDescription = says }.testTag(tag), contentAlignment = Alignment.Center) {
    Icon(icon, null, tint = if (enabled) AllThisColors.Ink else AllThisColors.InkMuted, modifier = Modifier.size(25.dp))
}

@Composable
private fun TopRow(searching: Boolean, some: Boolean, busy: Boolean, back: () -> Unit, search: () -> Unit, photo: () -> Unit, video: () -> Unit, free: Boolean, project: () -> Unit) = Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    var files by remember { mutableStateOf(false) }
    Round(AllThisIcons.Back, "Volver", "alledit-volver", onClick = back)
    Text("AllEdit", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = AllThisColors.Heading, maxLines = 1, modifier = Modifier.weight(1f).semantics { heading() })
    if (some) Round(if (searching) AllThisIcons.Close else AllThisIcons.Search, if (searching) "Cerrar el buscador" else "Buscar un proyecto", "alledit-lupa", onClick = search)
    Box { Round(AllThisIcons.Files, "Abrir desde Archivos", "alledit-archivos", !busy) { files = true }
        DropdownMenu(files, { files = false }) {
            DropdownMenuItem({ Text("Una foto de Archivos") }, { files = false; photo() }, Modifier.testTag("alledit-archivos-foto"), leadingIcon = { Icon(AllThisIcons.Photo, null) })
            DropdownMenuItem({ Text("Vídeos de Archivos") }, { files = false; video() }, Modifier.testTag("alledit-archivos-video"), leadingIcon = { Icon(AllThisIcons.Video, null) })
            DropdownMenuItem({ Text("Un proyecto de AllEdit") }, { files = false; project() }, Modifier.testTag("alledit-archivos-proyecto"), leadingIcon = { Icon(LayerAdd.STICKERS.icon, null) }, enabled = free)
        } }
}

/** Con letra grande, uno debajo de otro: los nombres enteros antes que la forma. */
@Composable
private fun Starts(big: Boolean, busy: Boolean, video: () -> Unit, photo: () -> Unit, design: () -> Unit, templates: () -> Unit) = BoxWithConstraints(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp)) {
    if (big) Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Main("Nuevo vídeo", Icons.Outlined.Add, false, busy, "alledit-video", Modifier.fillMaxWidth().heightIn(min = 104.dp), video); Main("Editar foto", Icons.Outlined.Image, true, busy, "alledit-foto", Modifier.fillMaxWidth().heightIn(min = 104.dp), photo)
        Second("Nuevo diseño", Icons.Outlined.Draw, false, "alledit-diseno", Modifier.fillMaxWidth().heightIn(min = 56.dp), design); Second("Plantillas", Icons.Outlined.DashboardCustomize, false, "alledit-plantillas", Modifier.fillMaxWidth().heightIn(min = 56.dp), templates)
    } else { val narrow = maxWidth < 340.dp; val share = if (narrow) 1.2f / 3.35f else 1.1f / 3.6f
        // Al lado del icono (24 + 8, y 10 a cada lado) tiene que caber la palabra más larga; si no, va debajo.
        val word = rememberTextMeasurer().measure("Plantillas", MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, softWrap = false).size.width
        val above = with(LocalDensity.current) { ((maxWidth - 20.dp) * share - 52.dp).toPx() } < word + 1
        Row(Modifier.height(122.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Main("Nuevo vídeo", Icons.Outlined.Add, false, busy, "alledit-video", Modifier.weight(if (narrow) 1.15f else 1.5f).fillMaxHeight(), video); Main("Editar foto", Icons.Outlined.Image, true, busy, "alledit-foto", Modifier.weight(1f).fillMaxHeight(), photo)
            Column(Modifier.weight(if (narrow) 1.2f else 1.1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Second("Nuevo diseño", Icons.Outlined.Draw, above, "alledit-diseno", Modifier.fillMaxWidth().weight(1f), design); Second("Plantillas", Icons.Outlined.DashboardCustomize, above, "alledit-plantillas", Modifier.fillMaxWidth().weight(1f), templates)
            }
        } }
}

@Composable
private fun Main(label: String, icon: ImageVector, second: Boolean, busy: Boolean, tag: String, modifier: Modifier, onClick: () -> Unit) = Column(
    modifier.pressable(!busy, onClick = onClick).then(if (second) Modifier.studioKey(radius = 18.dp) else Modifier.studioMain(18.dp)).padding(8.dp).semantics { if (busy) stateDescription = "Espera a que termine de llegar lo anterior" }.testTag(tag), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
) { val on = AllThisColors.Ink
    Box(Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(on.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) { Icon(icon, null, tint = if (second) AllThisColors.Sage else on, modifier = Modifier.size(25.dp)) }
    Spacer(Modifier.height(8.dp)); Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = on, textAlign = TextAlign.Center)
}

/** [stacked]: si no cabe al lado, el icono encima, para que el nombre quepa entero. */
@Composable
private fun Second(label: String, icon: ImageVector, stacked: Boolean, tag: String, modifier: Modifier, onClick: () -> Unit) {
    val m = modifier.pressable(onClick = onClick).studioKey(radius = 18.dp).testTag(tag); val text: @Composable () -> Unit = { com.allthis.core.designsystem.component.FitText(label, MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), AllThisColors.Ink, oneLine = stacked) }
    if (stacked) Column(m.padding(horizontal = 3.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically)) { AllEditIcon(icon, 21.dp); text() }
    else Row(m.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { AllEditIcon(icon, 24.dp); text() }
}

@Composable
private fun Tools(l: List<Shortcut>, columns: Int, busy: Boolean) = Column(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 16.dp)) {
    l.chunked(columns).forEach { r -> Row(Modifier.fillMaxWidth()) {
        r.forEach { s -> val on = !(busy && s.needsRoom)
            Column(Modifier.weight(1f).pressable(on, onClick = s.run).padding(vertical = 6.dp, horizontal = 2.dp).testTag(s.tag), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(54.dp).studioKey(), contentAlignment = Alignment.Center) { AllEditIcon(s.icon, 27.dp) }
                Text(s.label, style = MaterialTheme.typography.labelMedium, color = if (on) AllThisColors.Ink else AllThisColors.InkMuted, textAlign = TextAlign.Center, maxLines = 2)
            } }
        repeat(columns - r.size) { Spacer(Modifier.weight(1f)) }
    } }
}

@Composable
private fun ProjectsBar(only: StudioKind?, has: Set<StudioKind>, choose: (StudioKind?) -> Unit) = FlowRow(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 2.dp), horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
    var asking by remember { mutableStateOf(false) }
    Text("Proyectos", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = AllThisColors.Ink, modifier = Modifier.semantics { heading() })
    if (has.size > 1 || only != null) Box {
        Row(Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp)).pressable { asking = true }.semantics(mergeDescendants = true) { contentDescription = "Enseñar: ${only?.plural ?: "todos"}" }.padding(horizontal = 8.dp).testTag("alledit-filtro"), verticalAlignment = Alignment.CenterVertically) {
            Text(only?.plural ?: "Todos", style = MaterialTheme.typography.labelLarge, color = AllThisColors.SageDark); Icon(Icons.Outlined.KeyboardArrowDown, null, tint = AllThisColors.SageDark, modifier = Modifier.size(20.dp)) }
        DropdownMenu(asking, { asking = false }) { (listOf<StudioKind?>(null) + StudioKind.entries).forEach { k -> DropdownMenuItem({ Text(k?.plural ?: "Todos") }, { asking = false; choose(k) }, Modifier.testTag("alledit-filtro-${k?.name?.lowercase() ?: "todos"}"), trailingIcon = if (k == only) ({ Icon(AllThisIcons.Check, "Elegido") }) else null) } }
    }
}

@Composable
private fun Empty(none: Boolean, only: StudioKind?, searching: Boolean) = Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 28.dp).testTag("alledit-vacio"), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
    if (none) AllEditFilm()
    Text(if (none) "Tus proyectos aparecerán aquí.\nEmpieza a crear ahora." else if (searching) "Ningún proyecto se llama así." else "Aún no hay ${only?.plural?.lowercase() ?: "proyectos"}.", style = MaterialTheme.typography.bodyLarge, color = AllThisColors.InkSoft, textAlign = TextAlign.Center)
}

@Composable
private fun ProjectRow(i: StudioItem, copying: Boolean, open: () -> Unit, rename: () -> Unit, duplicate: () -> Unit, adapt: (() -> Unit)?, pack: (() -> Unit)?, delete: () -> Unit) {
    var menu by remember(i.id) { mutableStateOf(false) }; val name = i.name ?: "Proyecto sin abrir"; val good = i.name != null && i.problem == null
    val under = i.problem ?: listOfNotNull(i.kind.label, i.detail, Studio.date(i.changed, Store.now())).joinToString(" · ")
    Row(Modifier.fillMaxWidth().pressable(onClick = open).padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp).testTag("alledit-proyecto-${i.id}"), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(64.dp).studioKey(), contentAlignment = Alignment.Center) { Thumb(i, good) }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(if (copying) "Duplicando…" else under, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 2.dp))
        }
        Box { Round(AllThisIcons.MoreHoriz, "Opciones de $name", "alledit-opciones-${i.id}") { menu = true }
            DropdownMenu(menu, { menu = false }, Modifier.widthIn(min = 190.dp)) {
                if (good) DropdownMenuItem({ Text("Cambiar el nombre") }, { menu = false; rename() }, Modifier.testTag("alledit-nombre"), leadingIcon = { Icon(AllThisIcons.Edit, null) })
                if (good) DropdownMenuItem({ Text("Duplicar") }, { menu = false; duplicate() }, Modifier.testTag("alledit-duplicar"), leadingIcon = { Icon(AllThisIcons.Duplicate, null) }, enabled = !copying)
                if (good && adapt != null) DropdownMenuItem({ Text("Otro tamaño") }, { menu = false; adapt() }, Modifier.testTag("alledit-otro-tamano"), leadingIcon = { Icon(Icons.Outlined.AspectRatio, null) })
                if (good && pack != null) DropdownMenuItem({ Text("Guardar con capas") }, { menu = false; pack() }, Modifier.testTag("alledit-capas"), leadingIcon = { Icon(AllThisIcons.Export, null) })
                DropdownMenuItem({ Text("Borrar") }, { menu = false; delete() }, Modifier.testTag("alledit-borrar"), leadingIcon = { Icon(AllThisIcons.Delete, null) }, enabled = !copying)
            } }
    }
}

@Composable
private fun Thumb(i: StudioItem, good: Boolean) {
    val ui = LocalUiContext.current
    if (good && i.kind == StudioKind.DESIGN) {
        val e by produceState<DesignEntry?>(null, i.id, i.changed) { withContext(ui) { value = withContext(Dispatchers.Default) { DesignProjects.load(i.id) } } }
        e?.project?.let { p -> val pics = rememberDesignPictures(i.id, p.page, 320); DesignPreview(p.page, pics.bitmaps::get, Modifier.fillMaxSize().padding(5.dp)) }
        return
    }
    val fonts = androidx.compose.ui.platform.LocalFontFamilyResolver.current
    val img by produceState<ImageBitmap?>(null, i.id, i.changed, good) { withContext(ui) { value = if (!good) null else if (i.kind == StudioKind.PHOTO) PhotoProjects.load(i.id).project?.let { photoThumb(it, fonts) } else withContext(Dispatchers.Default) { firstFrame(i.id) } } }
    img?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } ?: Icon(if (!good) AllThisIcons.Warning else if (i.kind == StudioKind.PHOTO) AllThisIcons.Photo else AllThisIcons.Video, null, tint = AllThisColors.InkMuted, modifier = Modifier.size(26.dp))
}

private fun firstFrame(id: String): ImageBitmap? { var img: ImageBitmap? = null; val c = VideoProjects.load(id).project?.edit?.clips?.firstOrNull() ?: return null
    runCatching { VideoEngine.frames(VideoProjects.dir(id) + "/" + c.file, listOf(c.from), 240, { true }) { _, b -> img = runCatching { b.decodeToImageBitmap() }.getOrNull() } }; return img }

/** [save] devuelve por qué no se ha podido. */
@Composable
internal fun RenameDialog(id: String, was: String, close: () -> Unit, save: (String) -> String?) {
    var name by remember(id) { mutableStateOf(was) }; var problem by remember(id) { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Nombre del proyecto") },
        text = { AllThisTextField(name, { name = Designs.cut(it, 60) }, "Nombre", Modifier.testTag("alledit-nombre-campo"), supporting = problem, isError = problem != null) },
        confirmButton = { TextButton({ problem = save(name) }, Modifier.testTag("alledit-nombre-ok"), enabled = name.isNotBlank()) { Text("Guardar") } },
        dismissButton = { TextButton(close) { Text("Cancelar") } },
    )
}
