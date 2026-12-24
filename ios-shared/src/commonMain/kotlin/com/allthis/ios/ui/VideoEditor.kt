package com.allthis.ios.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.FirstPage
import androidx.compose.material.icons.outlined.LastPage
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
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
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.Device
import com.allthis.ios.data.ExportState
import com.allthis.ios.data.PhotoExporter
import com.allthis.ios.data.VideoExport
import com.allthis.ios.data.VideoFrames
import com.allthis.ios.data.VideoPicker
import com.allthis.ios.data.VideoPlan
import com.allthis.ios.data.VideoProjects
import com.allthis.ios.data.VideoRequest
import com.allthis.ios.data.VideoShelf
import com.allthis.ios.data.VideoSource
import com.allthis.ios.data.VideoTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

private val videoTabs = listOf(EditorTab("montaje", "Montaje", Icons.Outlined.ContentCut), EditorTab("velocidad", "Velocidad", Icons.Outlined.Speed), EditorTab("sonido", "Sonido", Icons.AutoMirrored.Outlined.VolumeUp), EditorTab("encuadre", "Encuadre", Icons.Outlined.Crop), EditorTab("color", "Color", AllThisIcons.Tune), EditorTab("exportar", "Exportar", AllThisIcons.Export))

/** Tamaños de lo exportado: el lado mayor. Nunca más que el primer vídeo. */
internal enum class VideoSize(val label: String, val side: Int) { FULL("Original, hasta 4K", VideoPlan.SIDE), HD("1080p", 1920), SMALL("720p", 1280) }

@Composable
fun VideoEditorScreen(id: String, onBack: () -> Unit) {
    val (entry, stillUnsaved) = remember(id) { VideoProjects.open(id) }
    val loaded = entry.project
    if (loaded == null || entry.problem != null) {
        Column(Modifier.fillMaxSize()) {
            ScreenTopBar("Editor de vídeo", onBack)
            EmptyState(AllThisIcons.Warning, "No se puede abrir este proyecto", "${entry.problem ?: "No se encuentra"}. No se ha borrado ni cambiado nada.", Modifier.fillMaxWidth().testTag("video-problema"))
        }
        return
    }
    // Lo que ya no usa ningún paso se quita al abrir, cuando no hay nada a medias.
    val desk = remember(id) { VideoDesk(if (stillUnsaved == null && !PhotoExporter.busy && VideoShelf.state.value.let { !it.busy || it.id != id }) VideoProjects.tidy(loaded) else loaded, stillUnsaved) }
    var tab by remember(id) { mutableStateOf("montaje") }; val band = remember(id) { TimelineView() }
    var size by remember(id) { mutableStateOf(VideoSize.FULL) }
    var askLeave by remember(id) { mutableStateOf(false) }
    var color by remember(id) { mutableStateOf(ColorView()) }; var part by remember(id) { mutableStateOf(VideoColorPart.FILTERS) }; val looks = remember(id) { LooksUi() }
    /** En Sonido: se le cambia a la música, no al trozo. */
    var onMusic by remember(id) { mutableStateOf(false) }
    val ui = LocalUiContext.current; val main = mainContext()
    val shelf by VideoShelf.state.collectOnUi()
    val exports by PhotoExporter.states.collectOnUi(); val export = exports[id]

    fun leave() {
        desk.pause(); desk.settle()
        // Si no se pudo guardar, se intenta otra vez y, si sigue sin poderse, se pregunta antes de salir.
        if (desk.saveError != null) desk.retrySave()
        if (desk.saveError != null) askLeave = true else onBack()
    }
    OverrideBack { leave() }
    DisposableEffect(id) {
        val place: (List<VideoSource>) -> Int = { desk.bring(it) }
        VideoShelf.attach(id, place) { a -> desk.bringMusic(a).also { if (it) { onMusic = true; if (tab == "montaje") tab = "sonido" } } }
        val stop = Biometrics.onBackground { desk.pause(); desk.settle() }
        onDispose {
            VideoShelf.detach(id, place); stop(); VideoShelf.heard(id)
            desk.settle()
            // La pantalla también se cierra sola (bloqueo de la app, un enlace): lo que no quepa en el disco se guarda para volver.
            if (desk.saveError != null) desk.retrySave()
            if (desk.saveError != null) VideoProjects.keepUnsaved(desk.project)
            desk.release()
        }
    }
    LaunchedEffect(export) { withContext(ui) { val s = export; if (s is ExportState.Ready) { PhotoExporter.shared(s); Device.share(s.paths.first()) } } }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            EditorAction(AllThisIcons.Back, "Volver", ::leave, Modifier.testTag("editor-volver"))
            Box(Modifier.weight(1f))
            EditorAction(AllThisIcons.Undo, "Deshacer", desk::undo, Modifier.testTag("editor-deshacer"), enabled = desk.canUndo)
            EditorAction(AllThisIcons.Undo, "Rehacer", desk::redo, Modifier.testTag("editor-rehacer"), enabled = desk.canRedo, mirrored = true)
        }
        SaveErrorRow(desk.saveError, desk::retrySave)
        if (tab != "exportar") ExportOutcomeRow(export) { desk.pause(); desk.settle(); desk.compare(false); tab = "exportar" }
        BringingRow(shelf, id)
        val view: @Composable (Modifier) -> Unit = { m -> VideoView(desk, tab == "encuadre", m) }
        val panel: @Composable (Modifier, androidx.compose.ui.unit.Dp) -> Unit = { m, room ->
            Column(m.verticalScroll(key(tab) { rememberScrollState() }).padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (entry.cut) Aside("Algún trozo de este proyecto no se podía leer y se ha quitado. Se guarda una copia de cómo estaba.", "video-quitados")
                when (tab) {
                    "montaje" -> CutPanel(desk, !shelf.busy, { desk.pause(); desk.settle(); VideoShelf.pickMusic(id, main) }) { VideoShelf.pick(desk.project, it, main) }
                    "velocidad" -> SpeedPanel(desk)
                    "sonido" -> SoundPanel(desk, onMusic, { desk.settle(); onMusic = it }, !shelf.busy) { desk.pause(); desk.settle(); VideoShelf.pickMusic(id, main) }
                    "encuadre" -> FramePanel(desk)
                    "color" -> VideoColorPanel(desk, part, { part = it }, color, { color = it }, looks, room)
                    else -> VideoExportPanel(desk, export, exports.values.any { it is ExportState.Working }, size, { size = it }) { r ->
                    desk.pause(); desk.settle(); val p = desk.project
                    PhotoExporter.start(id, r, main, VideoExport.words) { cancelled, say -> withContext(Dispatchers.Default) { VideoExport.render(p, r.side, cancelled, say) } }
                    }
                }
            }
        }
        val tabs: @Composable () -> Unit = { EditorTabs(if (com.allthis.ios.data.VideoEngine.paints) videoTabs else videoTabs.filter { it.key != "color" }, tab, { desk.settle(); desk.compare(false); tab = it }) }
        LooksDialogs(looks)
        // La curva se maneja con el dedo y tiene que verse entera: mientras tanto, sin línea de tiempo.
        val curve = tab == "color" && part == VideoColorPart.COLOR && color.section == ColorSection.CURVES; val line = tab != "exportar" && !curve
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            // Tumbado (o poca altura): el vídeo a un lado y lo demás al otro.
            if (maxWidth > maxHeight * 1.25f) Row(Modifier.fillMaxSize()) {
                Column(Modifier.weight(1f).fillMaxHeight()) { view(Modifier.weight(1f).fillMaxWidth()); Transport(desk) }
                Column(Modifier.weight(1f).fillMaxHeight()) { if (line) VideoTimeline(desk, band); panel(Modifier.weight(1f), this@BoxWithConstraints.maxHeight - if (line) 160.dp else 70.dp); tabs() }
            } else {
                val limit = maxHeight * if (!line) 0.46f else if (tab == "color") 0.4f else 0.32f
                Column(Modifier.fillMaxSize()) {
                    view(Modifier.weight(1f).fillMaxWidth()); Transport(desk)
                    // El color hay que verlo: en un iPhone pequeño, la línea de tiempo le cede sitio a la imagen.
                    if (line) VideoTimeline(desk, view = band, tall = if (tab == "color" && this@BoxWithConstraints.maxHeight < 560.dp) VIDEO_ROW_LOW else VIDEO_ROW)
                    panel(Modifier.fillMaxWidth().heightIn(max = limit).testTag("editor-panel"), limit); tabs()
                }
            }
        }
    }

    if (askLeave) AlertDialog(
        onDismissRequest = { askLeave = false },
        title = { Text("No se han podido guardar los últimos cambios") },
        text = { Text("${desk.saveError.orEmpty()} Si sales ahora, se pierde lo que has cambiado desde el último guardado. Los vídeos están intactos.") },
        confirmButton = { TextButton({ askLeave = false; desk.retrySave(); if (desk.saveError == null) onBack() }, Modifier.testTag("editor-salir-reintentar")) { Text("Volver a intentarlo") } },
        dismissButton = { TextButton({ askLeave = false; desk.back(VideoProjects.load(id).project ?: loaded); onBack() }, Modifier.testTag("editor-salir-sin-guardar")) { Text("Salir sin guardar") } },
    )
}

/** Los vídeos que se están trayendo a este proyecto, o qué ha pasado con ellos. */
@Composable
private fun BringingRow(s: VideoShelf.State, id: String) {
    val mine = s.busy && s.id == id; val note = s.note?.takeIf { it.first == id }?.second
    val text = if (mine) bringing(s) else note ?: if (s.busy) "Se están trayendo archivos a otro proyecto. Espera a que termine para añadir más." else return
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }.testTag("video-trayendo"))
        if (mine && s.receiving > 0) SubtleButton("Cancelar", { VideoPicker.cancel() }, Modifier.testTag("video-cancelar"))
        else if (!mine && note != null) SubtleButton("Cerrar", { VideoShelf.heard(id) }, Modifier.semantics { contentDescription = "Cerrar el aviso" }.testTag("video-aviso-cerrar"))
    }
}

internal fun bringing(s: VideoShelf.State) = if (s.receiving > 0) (if (s.receiving == 1) "Trayendo el vídeo…" else "Trayendo ${s.receiving} vídeos…") + " Los que estén en iCloud tardan más." else "Preparando lo que ha llegado…"

@Composable
private fun VideoView(desk: VideoDesk, framing: Boolean, modifier: Modifier) = Box(modifier.padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(Radii.lg)).background(AllThisColors.SurfaceSubtle), contentAlignment = Alignment.Center) {
    val p = desk.plan
    if (p == null) Text("Aquí no queda ningún vídeo. Añade otro, o deshaz.", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, textAlign = TextAlign.Center, modifier = Modifier.padding(24.dp).testTag("video-sin-nada"))
    else Box(Modifier.padding(8.dp).aspectRatio(p.width.toFloat() / p.height).semantics(mergeDescendants = true) { contentDescription = "Vista previa del vídeo" }) { VideoSurface(desk.player, Modifier.fillMaxSize())
        // Los dedos van encima: el vídeo de iOS no los recibe.
        Box(Modifier.fillMaxSize().testTag("video-marco").cropGestures(framing && desk.clip != null, { dx, dy, zoom -> desk.tune { c -> VideoFrames.drag(c, desk.project.source(c.file), p, dx, dy, zoom) } }, desk::settle))
    }
    // Al recortar: cuánto queda, que es lo que se busca.
    if (desk.trim != null) desk.clip?.let { Pill("Queda en ${VideoTime.text(it.length)}", Modifier.align(Alignment.TopStart).padding(12.dp).testTag("video-queda"), container = AllThisColors.Surface, content = AllThisColors.Ink) }
    desk.viewError?.let { ViewError(it, Modifier.align(Alignment.BottomCenter), desk::retryView) }
}

@Composable
private fun Transport(desk: VideoDesk) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val on = desk.plan != null; val time = "${VideoTime.text(desk.shown)} / ${VideoTime.text(desk.edit.duration)}"
    // Al lado de los botones solo si cabe entero.
    val stacked = LocalDensity.current.fontScale >= 1.2f || maxWidth < 380.dp || time.length > 17
    val d = LocalDensity.current
    val words: @Composable (Modifier) -> Unit = { m -> CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale.coerceAtMost(1.4f))) { Text(time, style = MaterialTheme.typography.labelLarge, color = AllThisColors.Ink, maxLines = 1, modifier = m.semantics { contentDescription = "Va por ${VideoTime.spoken(desk.shown)} de ${VideoTime.spoken(desk.edit.duration)}" }.testTag("video-tiempo")) } }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (stacked) words(Modifier)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = if (stacked) Arrangement.Center else Arrangement.Start) {
            if (!stacked) words(Modifier.weight(1f))
            EditorAction(Icons.Outlined.SkipPrevious, "Corte anterior", { desk.jump(false) }, Modifier.testTag("video-corte-antes"), enabled = on && desk.at > 0, named = false)
            EditorAction(AllThisIcons.ChevronLeft, "Un fotograma atrás", { desk.step(-1) }, Modifier.testTag("video-fotograma-antes"), enabled = on && desk.at > 0, named = false)
            EditorAction(if (desk.playing) AllThisIcons.Pause else AllThisIcons.Play, if (desk.playing) "Pausa" else "Reproducir", desk::toggle, Modifier.testTag("video-reproducir"), enabled = on, on = desk.playing, named = false)
            EditorAction(AllThisIcons.ChevronRight, "Un fotograma adelante", { desk.step(1) }, Modifier.testTag("video-fotograma-despues"), enabled = on && desk.at < desk.end, named = false)
            EditorAction(Icons.Outlined.SkipNext, "Corte siguiente", { desk.jump(true) }, Modifier.testTag("video-corte-despues"), enabled = on && desk.at < desk.end, named = false)
        }
    }
}

/** Herramienta con su nombre siempre a la vista. */
@Composable
private fun Tool(icon: ImageVector, label: String, tag: String, enabled: Boolean, modifier: Modifier, says: String = label, onClick: () -> Unit) {
    val tint = if (enabled) AllThisColors.Ink else AllThisColors.InkMuted.copy(alpha = 0.55f); val d = LocalDensity.current
    Column(
        modifier.heightIn(min = 56.dp).clip(RoundedCornerShape(Radii.md)).pressable(enabled, onClick)
            .semantics(mergeDescendants = true) { contentDescription = says; role = Role.Button; if (!enabled) stateDescription = "No disponible" }.padding(horizontal = 2.dp, vertical = 6.dp).testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
        CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale.coerceAtMost(1.25f))) { Text(label, style = MaterialTheme.typography.labelSmall, color = tint, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis) }
    }
}

@Composable
private fun CutPanel(desk: VideoDesk, canAdd: Boolean, music: () -> Unit, add: (files: Boolean) -> Unit) {
    val c = desk.clip; val n = desk.edit.clips.size; val i = desk.current; val has = c != null
    // Todas a la vista, sin buscar de lado: valen para el trozo que está bajo la marca.
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        Row(Modifier.fillMaxWidth()) { val m = Modifier.weight(1f)
            Tool(Icons.Outlined.ContentCut, "Dividir", "video-dividir", desk.canSplit, m, "Dividir aquí") { desk.split() }
            Tool(Icons.Outlined.FirstPage, "Empezar aquí", "video-empezar", desk.canSplit, m, "Quitar del trozo lo de antes") { desk.cutAway(true) }
            Tool(Icons.Outlined.LastPage, "Acabar aquí", "video-acabar", desk.canSplit, m, "Quitar del trozo lo de después") { desk.cutAway(false) }
            Tool(AllThisIcons.Add, "Añadir", "video-anadir", canAdd, m, "Añadir vídeos detrás de este trozo") { desk.pause(); desk.settle(); add(false) }
        }
        Row(Modifier.fillMaxWidth()) { val m = Modifier.weight(1f)
            Tool(AllThisIcons.Back, "Mover antes", "video-mover-antes", has && i > 0, m, "Mover el trozo antes del anterior") { desk.move(-1) }
            Tool(AllThisIcons.Arrow, "Mover después", "video-mover-despues", has && i < n - 1, m, "Mover el trozo después del siguiente") { desk.move(1) }
            Tool(AllThisIcons.Duplicate, "Duplicar", "video-duplicar", has && n < com.allthis.ios.data.VideoEdit.LIMIT, m, "Duplicar el trozo") { desk.duplicate() }
            Tool(AllThisIcons.Delete, "Quitar", "video-quitar", has, m, "Quitar el trozo") { desk.remove() }
        }
    }
    val s = c?.let(desk::source)
    if (c != null && s != null) {
        Text("Trozo ${i + 1} de $n · dura ${VideoTime.text(c.length)}", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.padding(horizontal = 20.dp).testTag("video-trozo"))
        val step = s.frame.toFloat(); val least = (com.allthis.ios.data.VideoClip.LEAST * c.speed).toLong()
        val a = max(1L, c.to - least).toFloat(); val b = minOf(c.from + least, s.duration - 1).toFloat()
        EditorSlider("Principio", c.from.toFloat().coerceAtMost(a), 0f..a, VideoTime.text(c.from), 0f, "video-principio", { desk.trimTo(i, true, it.toLong()) }, desk::settle, reset = "Todo", resetLabel = "Empezar donde empieza el vídeo", step = step)
        EditorSlider("Final", c.to.toFloat().coerceAtLeast(b), b..s.duration.toFloat(), VideoTime.text(c.to), s.duration.toFloat(), "video-final", { desk.trimTo(i, false, if (it >= s.duration.toFloat()) s.duration else it.toLong()) }, desk::settle, reset = "Todo", resetLabel = "Acabar donde acaba el vídeo", step = step)
    }
    androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SubtleButton("Añadir desde Archivos", { desk.pause(); desk.settle(); add(true) }, Modifier.heightIn(min = 48.dp).testTag("video-anadir-archivos"), icon = AllThisIcons.Files, enabled = canAdd)
        // La que ya está se cambia en Sonido.
        if (has && desk.edit.music == null) SubtleButton("Añadir música", music, Modifier.heightIn(min = 48.dp).testTag("video-anadir-musica"), icon = Icons.Outlined.MusicNote, enabled = canAdd)
    }
}

/** A quién se le está cambiando, y ponérselo igual a los demás. Va detrás de los mandos: con poca pantalla y letra grande, lo primero que se ve es lo que se usa. */
@Composable
internal fun Whom(desk: VideoDesk, tag: String, same: Boolean, all: (com.allthis.ios.data.VideoEdit, Int) -> com.allthis.ios.data.VideoEdit) {
    val n = desk.edit.clips.size; if (n < 2) return
    // Con letra grande, el botón baja a otra línea en vez de partir el texto.
    androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
        Text("Trozo ${desk.current + 1} de $n", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
        SubtleButton("Igual en todos", { desk.everywhere(all) }, Modifier.heightIn(min = 44.dp).testTag("$tag-todos"), enabled = !same)
    }
}

@Composable
internal fun Aside(text: String, tag: String? = null) = Text(text, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(horizontal = 20.dp).then(if (tag == null) Modifier else Modifier.testTag(tag)))

/** «×1,5». */
private fun times(v: Float) = "×" + ((v * 100).roundToInt() / 100.0).toString().removeSuffix(".0").replace('.', ',')
private val SPEEDS = listOf(0.25f, 0.5f, 0.75f, 1f, 1.5f, 2f, 3f, 4f)

@Composable
private fun SpeedPanel(desk: VideoDesk) {
    val c = desk.clip ?: return Aside("Añade un vídeo para cambiar su velocidad."); val s = desk.source(c) ?: return
    val top = minOf(com.allthis.ios.data.VideoClip.FASTEST, (c.to - c.from) / com.allthis.ios.data.VideoClip.LEAST.toFloat()).coerceAtLeast(1f)
    ToolChips(SPEEDS.filter { it <= top }, SPEEDS.firstOrNull { it == c.speed }, ::times, { "video-velocidad-${(it * 100).roundToInt()}" }, { desk.speedTo(it); desk.settle() })
    EditorSlider("Velocidad", c.speed.coerceIn(com.allthis.ios.data.VideoClip.SLOWEST, top), com.allthis.ios.data.VideoClip.SLOWEST..top, times(c.speed), 1f, "video-velocidad", { desk.speedTo((it * 20).roundToInt() / 20f) }, desk::settle, reset = "Normal", resetLabel = "Velocidad normal", step = 0.05f)
    Aside("Dura ${VideoTime.text(c.length)}" + if (c.speed == 1f) "" else ", y a velocidad normal ${VideoTime.text(c.to - c.from)}", "video-velocidad-dura")
    // Con menos imágenes distintas por segundo que 24 se nota a saltos: solo se avisa si va a pasar.
    if (s.fps * c.speed < 23f) Aside("Este vídeo tiene ${s.fps.roundToInt()} fotogramas por segundo: tan lento, se verá a saltos. Los grabados a cámara lenta aguantan más.", "video-velocidad-aviso")
    Whom(desk, "video-velocidad", desk.edit.clips.all { it.speed == c.speed }, { e, i -> e.speedAll(i) })
}

@Composable
private fun SoundPanel(desk: VideoDesk, onMusic: Boolean, choose: (Boolean) -> Unit, canAdd: Boolean, add: () -> Unit) {
    val c = desk.clip ?: return Aside("Añade un vídeo para cambiar su sonido."); val s = desk.source(c) ?: return; val m = desk.edit.music
    if (m != null) ToolChips(listOf(false, true), onMusic, { if (it) "Música" else if (desk.edit.clips.size > 1) "Trozo ${desk.current + 1}" else "Vídeo" }, { if (it) "video-de-musica" else "video-de-trozo" }, choose)
    if (m != null && onMusic) return MusicPanel(desk, m, canAdd, add)
    if (s.sound) ClipSound(desk, c) else Aside("Este vídeo no tiene sonido.", "video-sin-sonido")
    Whom(desk, "video-sonido", desk.edit.soundAll(desk.current) == desk.edit, { e, i -> e.soundAll(i) })
    if (m == null) {
        SubtleButton("Añadir música", add, Modifier.padding(horizontal = 16.dp).heightIn(min = 48.dp).testTag("video-musica"), icon = Icons.Outlined.MusicNote, enabled = canAdd)
        Aside("Un audio que tengas en Archivos: MP3, M4A, WAV… Las canciones de Apple Music están protegidas y no se pueden usar.")
    }
}

@Composable
private fun Volume(v: Float, tag: String, set: (Float) -> Unit, done: () -> Unit, short: Boolean = false) = EditorSlider("Volumen", v, 0f..1f, if (v == 0f) "Sin sonido" else "${(v * 100).roundToInt()} %", 1f, tag, { set((it * 100).roundToInt() / 100f) }, done, reset = "Al 100 %".takeIf { !short }, resetLabel = "Volumen al 100 %", step = 0.05f, short = short)

/** Subir al empezar o bajar al acabar. */
@Composable
private fun Fade(first: Boolean, v: Long, tag: String, enabled: Boolean, set: (Long) -> Unit, done: () -> Unit) { val second = VideoTime.SECOND
    EditorSlider(if (first) "Subir al empezar" else "Bajar al acabar", v / second.toFloat(), 0f..com.allthis.ios.data.VideoClip.FADE / second.toFloat(), if (v == 0L) "No" else "${VideoTime.text(v).substringAfter(':').removePrefix("0")} s", 0f, tag, { set((it * 10).roundToInt() * (second / 10)) }, done, enabled = enabled, step = 0.1f)
}

@Composable
private fun MusicPanel(desk: VideoDesk, m: com.allthis.ios.data.VideoSound, canAdd: Boolean, change: () -> Unit) {
    val total = desk.edit.duration; val long = m.length(total); val a = desk.project.audio(m.file)
    Volume(m.volume, "musica-volumen", { v -> desk.tuneMusic { it.copy(volume = v) } }, desk::settle, short = true)
    Fade(true, m.fadeIn, "musica-entrada", m.volume > 0f, { t -> desk.tuneMusic { it.copy(fadeIn = t) } }, desk::settle)
    Fade(false, m.fadeOut, "musica-salida", m.volume > 0f, { t -> desk.tuneMusic { it.copy(fadeOut = t) } }, desk::settle)
    if (m.volume > 0f && m.fadeIn + m.fadeOut > long) Aside("Suena ${VideoTime.text(long)}: la subida y la bajada se acortan para caber.", "musica-justo")
    Aside((a?.name.orEmpty().ifEmpty { "La música" }) + " · " + if (m.to - m.from > total) "dura ${VideoTime.text(m.to - m.from)} y se corta donde acaba el vídeo." else if (long < total) "acaba en ${VideoTime.text(long)}, antes que el vídeo." else "suena todo el vídeo.", "musica-dura")
    androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SubtleButton("Cambiar música", change, Modifier.heightIn(min = 48.dp).testTag("musica-cambiar"), icon = Icons.Outlined.MusicNote, enabled = canAdd)
        SubtleButton("Quitar música", desk::removeMusic, Modifier.heightIn(min = 48.dp).testTag("musica-quitar"), icon = AllThisIcons.Delete)
    }
}

@Composable
private fun ClipSound(desk: VideoDesk, c: com.allthis.ios.data.VideoClip) {
    Volume(c.volume, "video-volumen", { v -> desk.tune { it.copy(volume = v) } }, desk::settle, short = desk.edit.music != null)
    SubtleButton(if (c.volume == 0f) "Volver a oírlo" else "Silenciar", { desk.tune { it.copy(volume = if (c.volume == 0f) 1f else 0f) }; desk.settle() }, Modifier.padding(horizontal = 16.dp).heightIn(min = 48.dp).testTag("video-silenciar"))
    Fade(true, c.fadeIn, "video-entrada", c.volume > 0f, { t -> desk.tune { it.copy(fadeIn = t) } }, desk::settle)
    Fade(false, c.fadeOut, "video-salida", c.volume > 0f, { t -> desk.tune { it.copy(fadeOut = t) } }, desk::settle)
    if (c.volume > 0f && c.fadeIn + c.fadeOut > c.length) Aside("El trozo dura ${VideoTime.text(c.length)}: la subida y la bajada se acortan para caber.", "video-sonido-justo")
}

@Composable
private fun FramePanel(desk: VideoDesk) {
    val c = desk.clip ?: return Aside("Añade un vídeo para encuadrarlo."); val p = desk.plan ?: return; val s = desk.source(c) ?: return
    ToolChips(listOf<String?>(null) + com.allthis.ios.data.VideoEdit.SHAPES, desk.edit.shape, { it ?: "Como el primero" }, { "video-forma-${it ?: "primero"}" }, { desk.shape(it) })
    ToolChips(listOf(false, true), c.fill, { if (it) "Llenar" else "Entero" }, { if (it) "video-llenar" else "video-entero" }, { f -> desk.tune { it.copy(fill = f, cx = 0.5f, cy = 0.5f) }; desk.settle() })
    Aside("Arrastra el vídeo para colocarlo y pellízcalo para ampliarlo.")
    EditorSlider("Ampliar", c.zoom, 1f..com.allthis.ios.data.VideoClip.ZOOM, "${(c.zoom * 100).roundToInt()} %", 1f, "video-zoom", { v -> desk.tune { it.copy(zoom = v) } }, desk::settle, step = 0.05f)
    val (w, h) = VideoFrames.box(c, s, p); val roomX = kotlin.math.abs(w - p.width) >= 2f; val roomY = kotlin.math.abs(h - p.height) >= 2f
    EditorSlider("Izquierda o derecha", c.cx, 0f..1f, if (roomX) "${(c.cx * 100).roundToInt()} %" else "Sin margen", 0.5f, "video-cx", { v -> desk.tune { it.copy(cx = v) } }, desk::settle, enabled = roomX, step = 0.01f)
    EditorSlider("Arriba o abajo", c.cy, 0f..1f, if (roomY) "${(c.cy * 100).roundToInt()} %" else "Sin margen", 0.5f, "video-cy", { v -> desk.tune { it.copy(cy = v) } }, desk::settle, enabled = roomY, step = 0.01f)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SubtleButton("Girar", { desk.tune(VideoFrames::turn); desk.settle() }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Girar a la derecha" }.testTag("video-girar"), icon = AllThisIcons.Refresh)
        SubtleButton("Espejo", { desk.tune { VideoFrames.mirror(it, s, p) }; desk.settle() }, Modifier.heightIn(min = 48.dp).testTag("video-espejo"), icon = AllThisIcons.Compare)
        SubtleButton("Restablecer", { desk.tune { it.unframed() }; desk.settle() }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Restablecer el encuadre" }.testTag("video-encuadre-quitar"), enabled = c.framed)
    }
    Whom(desk, "video-encuadre", desk.edit.frameAll(desk.current) == desk.edit, { e, i -> e.frameAll(i) })
}

@Composable
private fun VideoExportPanel(desk: VideoDesk, state: ExportState?, busy: Boolean, size: VideoSize, onSize: (VideoSize) -> Unit, start: (VideoRequest) -> Unit) {
    val p = desk.project; val plan = remember(p.history, size) { VideoPlan.of(p.edit, p.sources, size.side) }
    val whole = remember(p.history) { VideoPlan.of(p.edit, p.sources) }?.let { max(it.width, it.height) } ?: 0
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ExportStatus(state, busy) { start(it as? VideoRequest ?: VideoRequest(true, size.side)) }
        PrimaryButton("Guardar en Fotos", { start(VideoRequest(true, size.side)) }, Modifier.fillMaxWidth().testTag("editor-a-fotos"), enabled = !busy && plan != null, icon = AllThisIcons.Video)
        SubtleButton("Compartir o guardar en Archivos", { start(VideoRequest(false, size.side)) }, Modifier.fillMaxWidth().testTag("editor-compartir"), icon = AllThisIcons.Share, enabled = !busy && plan != null)
        if (plan == null) Text("No hay nada que exportar. Añade un vídeo.", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink)
        else Text("${plan.width} × ${plan.height} · ${VideoTime.text(plan.duration)} · ${(VideoTime.SECOND / plan.frame.toDouble()).roundToInt()} fotogramas por segundo", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.testTag("editor-medidas"))
        // Solo los que cambian algo: más grande que el original no se vería mejor.
        val sizes = VideoSize.entries.filter { it == VideoSize.FULL || it.side < whole }
        if (sizes.size > 1) ChoiceChips(sizes, size, { it.label }, onSize)
        Text("Deja AllThis abierta mientras exporta: si sales a otra app o bloqueas el iPhone, iOS puede cortarlo y habría que repetir. Dentro de AllThis puedes seguir haciendo otras cosas.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        Text("Se crea un vídeo nuevo; los originales no cambian. Los vídeos HDR salen con color normal.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
    }
}
