package com.allthis.ios.ui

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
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
import com.allthis.ios.data.Device
import com.allthis.ios.data.ExportQuality
import com.allthis.ios.data.ExportRequest
import com.allthis.ios.data.ExportSize
import com.allthis.ios.data.ExportState
import com.allthis.ios.data.PhotoEdit
import com.allthis.ios.data.PhotoEngine
import com.allthis.ios.data.PhotoExport
import com.allthis.ios.data.PhotoExportRecord
import com.allthis.ios.data.PhotoExporter
import com.allthis.ios.data.PhotoFilter
import com.allthis.ios.data.PhotoFilters
import com.allthis.ios.data.PhotoFormats
import com.allthis.ios.data.PhotoGeometry
import com.allthis.ios.data.PhotoProject
import com.allthis.ios.data.PhotoProjects
import com.allthis.ios.data.PhotoRenders
import com.allthis.ios.data.Store
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.decodeToImageBitmap
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random

private val photoTabs = listOf(
    EditorTab("editar", "Editar", AllThisIcons.Edit), EditorTab("color", "Color", AllThisIcons.Tune),
    EditorTab("efectos", "Efectos", AllThisIcons.Photo), EditorTab("exportar", "Exportar", AllThisIcons.Export),
)

private enum class ShapeTool(val label: String) { CROP("Recortar"), TURN("Girar"), STRAIGHTEN("Enderezar") }

/** Ajustes de color: nombre, límite a cada lado (de −limit a +limit) y cómo se lee y se cambia. */
private enum class ColorTool(val label: String, val limit: Float, val get: (PhotoEdit) -> Float, val set: PhotoEdit.(Float) -> PhotoEdit) {
    EXPOSURE("Luz", 2f, { it.exposure }, { copy(exposure = it) }),
    CONTRAST("Contraste", 1f, { it.contrast }, { copy(contrast = it) }),
    SATURATION("Saturación", 1f, { it.saturation }, { copy(saturation = it) }),
    WARMTH("Temperatura", 1f, { it.warmth }, { copy(warmth = it) });

    /** De −100 a 100, como lo dicen los demás editores. */
    fun percent(e: PhotoEdit): Int = (get(e) / limit * 100).roundToInt()
}

private fun signed(n: Int) = if (n > 0) "+$n" else if (n < 0) "−${abs(n)}" else "0"

/** Dibuja [e] a un JPEG pequeño en Caché y lo devuelve listo para enseñar; o el motivo de que no se pueda. */
private suspend fun preview(p: PhotoProject, e: PhotoEdit, side: Int, name: String): Pair<ImageBitmap?, String?> = PhotoRenders.one {
    val out = AppDisk.caches() + "/editor-$name.jpg"
    val err = PhotoProjects.renderSmall(p, e, side, 0.9f, out)
    val img = if (err == null) PhotoProjects.bytesOf(out)?.let { b -> runCatching { b.decodeToImageBitmap() }.getOrNull() } else null
    AppDisk.delete(out)
    img to (err ?: if (img == null) "No se puede enseñar la vista previa." else null)
}

/**
 * Editor de una foto. La vista previa manda; arriba, volver y deshacer; abajo, los grupos de herramientas que ya funcionan. Cada
 * cambio se guarda solo al soltar, con su historial: se puede salir y seguir otro día. La foto de Fotos no se toca nunca.
 */
@Composable
fun PhotoEditorScreen(id: String, onBack: () -> Unit) {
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
    var request by remember(id) { mutableStateOf(ExportRequest()) }
    var askLeave by remember(id) { mutableStateOf(false) }
    var tab by remember(id) { mutableStateOf("editar") }
    var colorTool by remember(id) { mutableStateOf(ColorTool.EXPOSURE) }
    var shape by remember(id) { mutableStateOf(ShapeTool.CROP) }
    var image by remember(id) { mutableStateOf<ImageBitmap?>(null) }
    var imageError by remember(id) { mutableStateOf<String?>(null) }
    var retry by remember(id) { mutableStateOf(0) }
    val edit = live ?: project.history.current

    fun store(next: PhotoProject) {
        project = next; saveError = PhotoProjects.save(next).exceptionOrNull()?.message
        if (saveError == null) PhotoProjects.dropUnsaved(id)
    }
    fun commit(e: PhotoEdit? = live) {
        live = null
        val h = project.history.push(e ?: return)
        if (h != project.history) { PhotoExporter.clearDone(id); store(project.copy(history = h, updatedAt = Store.now())) }
    }
    fun change(e: PhotoEdit) { before = false; live = e }
    fun step(h: com.allthis.ios.data.EditHistory) { live = null; before = false; PhotoExporter.clearDone(id); store(project.copy(history = h, updatedAt = Store.now())) }
    fun leave() {
        commit()
        // Si no se pudo guardar, se intenta otra vez y, si sigue sin poderse, se pregunta antes de salir.
        if (saveError != null) store(project)
        if (saveError != null) askLeave = true else onBack()
    }
    OverrideBack { leave() }

    // Siempre se dibuja lo último: mientras se dibuja una, las intermedias se saltan.
    val ui = LocalUiContext.current
    LaunchedEffect(id, retry) { withContext(ui) {
        snapshotFlow { if (before) PhotoEdit() else live ?: project.history.current }.conflate().collect { e ->
            val (img, err) = preview(loaded, e, PhotoProjects.PREVIEW_SIDE, "vista-$id")
            if (img != null) image = img
            imageError = err
        }
    } }
    DisposableEffect(id) {
        val record: (PhotoExportRecord) -> Unit = { store(project.copy(exports = project.exported(it).exports)) }
        PhotoExporter.attach(id, record)
        onDispose {
            PhotoExporter.detach(id, record)
            commit()
            // La pantalla también se cierra sola (bloqueo de la app, un enlace): lo que no quepa en el disco se guarda para volver.
            if (saveError != null) store(project)
            if (saveError != null) PhotoProjects.keepUnsaved(project)
        }
    }
    val main = mainContext()
    val exports by PhotoExporter.states.collectOnUi()
    val export = exports[id]
    LaunchedEffect(export) { withContext(ui) {
        val s = export
        if (s is ExportState.Ready) { PhotoExporter.shared(s); Device.share(s.path) }
    } }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            EditorAction(AllThisIcons.Back, "Volver", ::leave, Modifier.testTag("editor-volver"))
            Box(Modifier.weight(1f))
            EditorAction(AllThisIcons.Undo, "Deshacer", { step(project.history.undo()) }, Modifier.testTag("editor-deshacer"), enabled = project.history.canUndo)
            EditorAction(AllThisIcons.Undo, "Rehacer", { step(project.history.redo()) }, Modifier.testTag("editor-rehacer"), enabled = project.history.canRedo, mirrored = true)
            EditorAction(AllThisIcons.Compare, "Antes", { before = !before }, Modifier.testTag("editor-antes"), enabled = before || !edit.isOriginal, on = before)
        }
        saveError?.let {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }.testTag("editor-sin-guardar"))
                SubtleButton("Reintentar", { store(project) }, Modifier.testTag("editor-guardar-otra-vez"))
            }
        }
        // El resultado de exportar se dice también con otro grupo abierto (o al volver tras el bloqueo de la app).
        val outcome = when (export) { is ExportState.Done -> export.text; is ExportState.Failed -> export.text.takeIf { it != PhotoExport.CANCELLED }; else -> null }
        if (outcome != null && tab != "exportar") Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(outcome, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }.testTag("editor-resultado"))
            SubtleButton("Ver", { tab = "exportar"; before = false }, Modifier.semantics { contentDescription = "Ver la exportación" }.testTag("editor-resultado-ver"))
        }
        val canvas: @Composable (Modifier) -> Unit = { m ->
            val cropping = tab == "editar" && !before
            Box(m.padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(Radii.lg)).background(AllThisColors.SurfaceSubtle), contentAlignment = Alignment.Center) {
                val img = image
                when {
                    img != null -> Box(Modifier.padding(8.dp).aspectRatio(img.width.toFloat() / img.height, matchHeightConstraintsFirst = false)
                        .cropGestures(cropping && shape == ShapeTool.CROP, { dx, dy, zoom ->
                            val now = live ?: project.history.current
                            change(PhotoGeometry.moved(loaded.width, loaded.height, now, dx, dy).let { it.copy(zoom = it.zoom * zoom).clamped() })
                        }) { commit() }) {
                        Image(img, if (before) "Vista previa de la foto original" else "Vista previa de la foto editada", Modifier.fillMaxSize().testTag("editor-vista"), contentScale = ContentScale.Fit)
                        if (cropping && shape != ShapeTool.TURN) ThirdsGrid(Modifier.fillMaxSize())
                    }
                    imageError == null -> CircularProgressIndicator(Modifier.size(36.dp).testTag("editor-cargando"), color = AllThisColors.Sage)
                }
                if (before) Pill("Original", Modifier.align(Alignment.TopStart).padding(12.dp), container = AllThisColors.Surface, content = AllThisColors.Ink)
                imageError?.let { e ->
                    Column(Modifier.align(Alignment.BottomCenter).padding(12.dp).clip(RoundedCornerShape(Radii.md)).background(AllThisColors.Surface).padding(horizontal = 12.dp, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(e, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("editor-vista-error"))
                        SubtleButton("Reintentar", { imageError = null; retry++ })
                    }
                }
            }
        }
        val panel: @Composable (Modifier) -> Unit = { m ->
            Column(m.verticalScroll(rememberScrollState()).padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (tab) {
                    "editar" -> ShapePanel(loaded, edit, shape, { shape = it }, ::change, ::commit)
                    "color" -> ColorPanel(edit, colorTool, { colorTool = it }, ::change, ::commit)
                    "efectos" -> EffectsPanel(loaded, edit, retry, ::change, ::commit)
                    else -> ExportPanel(project, export, exports.values.any { it is ExportState.Working }, request, { request = it }) { PhotoExporter.start(project, it, main) }
                }
            }
        }
        val tabs: @Composable () -> Unit = { EditorTabs(photoTabs, tab, { tab = it; before = false }) }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            // Tumbado (o poca altura): la foto a un lado y las herramientas al otro, para que ninguna tape a la otra.
            if (maxWidth > maxHeight * 1.25f) Row(Modifier.fillMaxSize()) {
                canvas(Modifier.weight(1f).fillMaxHeight())
                Column(Modifier.weight(1f).fillMaxHeight()) { panel(Modifier.weight(1f)); tabs() }
            } else {
                val limit = maxHeight * 0.46f
                Column(Modifier.fillMaxSize()) {
                    canvas(Modifier.weight(1f).fillMaxWidth())
                    panel(Modifier.fillMaxWidth().heightIn(max = limit).testTag("editor-panel"))
                    tabs()
                }
            }
        }
    }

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
private fun ShapePanel(p: PhotoProject, e: PhotoEdit, tool: ShapeTool, onTool: (ShapeTool) -> Unit, change: (PhotoEdit) -> Unit, commit: () -> Unit) {
    ToolChips(ShapeTool.entries, tool, { it.label }, { "editor-${it.name.lowercase()}" }, onTool)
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
    }
    SubtleButton("Restablecer recorte y giro", { change(e.withoutShape()); commit() }, Modifier.padding(horizontal = 24.dp).testTag("editor-restablecer-forma"), enabled = e != e.withoutShape())
}

@Composable
private fun ColorPanel(e: PhotoEdit, tool: ColorTool, onTool: (ColorTool) -> Unit, change: (PhotoEdit) -> Unit, commit: () -> Unit) {
    ToolChips(ColorTool.entries, tool, { t -> t.percent(e).let { if (it == 0) t.label else "${t.label} ${signed(it)}" } }, { "editor-${it.name.lowercase()}" }, onTool)
    EditorSlider(tool.label, tool.get(e), -tool.limit..tool.limit, signed(tool.percent(e)), 0f, "editor-color", { v -> change(tool.set(e, v)) }, commit)
    SubtleButton("Restablecer color", { change(e.withoutColor()); commit() }, Modifier.padding(horizontal = 24.dp).testTag("editor-restablecer-color"), enabled = e != e.withoutColor())
}

@Composable
private fun EffectsPanel(p: PhotoProject, e: PhotoEdit, retry: Int, change: (PhotoEdit) -> Unit, commit: () -> Unit) {
    // Muestras de cada filtro sobre la propia foto, dibujadas a partir de una reducción (no de la foto entera cada vez).
    val ui = LocalUiContext.current
    val samples by produceState(emptyMap<String, ImageBitmap>(), p.id, retry) { withContext(ui) {
        val base = AppDisk.caches() + "/editor-base-${p.id}-${Random.nextInt(1_000_000)}.jpg"
        val size = PhotoRenders.one {
            if (PhotoProjects.renderSmall(p, PhotoEdit(aspect = "1:1"), 160, 0.85f, base) == null) PhotoEngine.size(base) else null
        } ?: return@withContext
        try {
            (listOf<String?>(null) + PhotoFilters.all.map { it.id }).forEach { f ->
                val img = PhotoRenders.one {
                    val out = AppDisk.caches() + "/editor-muestra-${p.id}.jpg"
                    val err = PhotoEngine.render(base, PhotoGeometry.plan(size.first, size.second, PhotoEdit(filter = f)), 0.85f, out)
                    (if (err == null) PhotoProjects.bytesOf(out)?.let { runCatching { it.decodeToImageBitmap() }.getOrNull() } else null).also { AppDisk.delete(out) }
                }
                if (img != null) value = value + ((f ?: "") to img)
            }
        } finally { AppDisk.delete(base) }
    } }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        (listOf<PhotoFilter?>(null) + PhotoFilters.all).forEach { f ->
            val sel = e.filter == f?.id
            Column(
                Modifier.clip(RoundedCornerShape(Radii.md)).pressable { if (!sel) { change(e.copy(filter = f?.id, amount = 1f)); commit() } }
                    .semantics(mergeDescendants = true) { selected = sel; role = Role.Button }.padding(4.dp).testTag("editor-filtro-${f?.id ?: "ninguno"}"),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(Modifier.size(64.dp).clip(RoundedCornerShape(Radii.sm)).background(AllThisColors.SurfaceSubtle)
                    .border(if (sel) 3.dp else 1.dp, if (sel) AllThisColors.Sage else AllThisColors.Outline, RoundedCornerShape(Radii.sm))) {
                    samples[f?.id ?: ""]?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                }
                Text(f?.name ?: "Sin filtro", style = MaterialTheme.typography.labelMedium, color = if (sel) AllThisColors.SageDeep else AllThisColors.InkSoft, maxLines = 1)
            }
        }
    }
    // Siempre ocupa su sitio: elegir un filtro no mueve la vista previa.
    EditorSlider("Intensidad", if (e.filter == null) 0f else e.amount, 0f..1f, if (e.filter == null) "Elige un filtro" else "${(e.amount * 100).roundToInt()} %",
        if (e.filter == null) 0f else 1f, "editor-intensidad", { if (e.filter != null) change(e.copy(amount = it)) }, commit, reset = "Al 100 %", resetLabel = "Intensidad al 100 %")
}

@Composable
private fun ExportPanel(p: PhotoProject, state: ExportState?, busy: Boolean, request: ExportRequest, onRequest: (ExportRequest) -> Unit, start: (ExportRequest) -> Unit) {
    val size = request.size; val quality = request.quality
    val plan = remember(p.history, size) { PhotoGeometry.plan(p.width, p.height, p.history.current, size.side) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (busy && state !is ExportState.Working) Text("Se está exportando otro proyecto. Espera a que termine.", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("editor-exportando-otro"))
        when (state) {
            null, is ExportState.Ready -> Unit
            is ExportState.Working -> Column(Modifier.fillMaxWidth().testTag("editor-exportando")) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(state.text, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite })
                    if (state.canCancel) SubtleButton("Cancelar", { PhotoExporter.cancel() }, Modifier.testTag("editor-cancelar"))
                }
                LinearProgressIndicator(Modifier.fillMaxWidth(), color = AllThisColors.Sage, trackColor = AllThisColors.Outline)
            }
            is ExportState.Done -> Text(state.text, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.SageDeep, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("editor-exportada"))
            is ExportState.Failed -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text(state.text, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }.testTag("editor-exportar-fallo"))
                SubtleButton("Reintentar", { start(state.request) }, Modifier.testTag("editor-exportar-reintentar"), enabled = !busy)
            }
        }
        PrimaryButton("Guardar en Fotos", { start(request.copy(toPhotos = true)) }, Modifier.fillMaxWidth().testTag("editor-a-fotos"), enabled = !busy, icon = AllThisIcons.Photo)
        SubtleButton("Compartir o guardar en Archivos", { start(request.copy(toPhotos = false)) }, Modifier.fillMaxWidth().testTag("editor-compartir"), icon = AllThisIcons.Share, enabled = !busy)
        Text("Tamaño: ${plan.width} × ${plan.height} píxeles", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.testTag("editor-medidas"))
        ChoiceChips(ExportSize.entries, size, { it.label }, { onRequest(request.copy(size = it)) })
        Text("Calidad del JPEG", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
        ChoiceChips(ExportQuality.entries, quality, { it.label }, { onRequest(request.copy(quality = it)) })
        if (PhotoFormats.mayBeTransparent(p.file)) Text("El JPEG no admite transparencia: las partes transparentes salen en blanco.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("editor-aviso-transparencia"))
        Text("Se crea una foto nueva, sin la ubicación ni los datos de la cámara.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
    }
}
