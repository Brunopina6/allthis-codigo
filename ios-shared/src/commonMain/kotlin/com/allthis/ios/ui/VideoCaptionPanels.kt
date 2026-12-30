package com.allthis.ios.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.FirstPage
import androidx.compose.material.icons.outlined.LastPage
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.outlined.UnfoldLess
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.Radii
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.CaptionBack
import com.allthis.ios.data.CaptionPlace
import com.allthis.ios.data.CaptionStyle
import com.allthis.ios.data.Designs
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.SafeName
import com.allthis.ios.data.ShownCaption
import com.allthis.ios.data.SubtitleFile
import com.allthis.ios.data.Subtitles
import com.allthis.ios.data.VideoClip
import com.allthis.ios.data.VideoTime
import com.allthis.ios.data.captionEnd
import com.allthis.ios.data.cues
import com.allthis.ios.data.hiddenCaptions
import com.allthis.ios.data.stickCaption
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.roundToLong

// Bloque 4s: escribir, corregir y colocar los subtítulos, y abrirlos o sacarlos en un archivo.

/** Lo que se está escribiendo: uno nuevo en [at], o el [id]. */
internal data class Saying(val id: Int?, val at: Long, val before: String = "", val text: String = before)
internal fun ShownCaption.saying() = Saying(id, from, text)

/** Todos en una fila: nunca hay dos a la vez. */
internal class CaptionTrack(private val desk: VideoDesk) : TrackKind {
    /** Solo los de alrededor de la marca: con mil, la fila iría a tirones. Se cambian de cincuenta en cincuenta. */
    private val near by derivedStateOf { val l = desk.edit.shownCaptions; val t = desk.seen; val i = l.binarySearch { if (it.to <= t) -1 else if (it.from > t) 1 else 0 }.let { if (it < 0) -it - 1 else it } / 50 * 50; max(0, i - 150)..i + 200 }
    private val seen by derivedStateOf { val l = desk.edit.shownCaptions; val r = near; l.filterIndexed { n, s -> n in r || s.id == desk.phrase }.map { s -> val t = s.text.replace('\n', ' '); TrackBar(s.id, s.from, s.to, s.to, Designs.cut(t, 60), "Subtítulo: $t, se ve de ${VideoTime.spoken(s.from)} a ${VideoTime.spoken(s.to)}") } }
    override val bars get() = seen
    override val lanes get() = desk.project.edit.shownCaptions.associate { it.id to 0 }
    override val picked get() = desk.phrase
    override val moving get() = desk.captioning
    override fun pick(id: Int?) = desk.speak(id)
    override fun show(id: Int) = desk.revealCaption(id)
    override fun move(id: Int, t: Long) = desk.moveCaption(id, t)
    override fun trim(id: Int, left: Boolean, t: Long) = desk.trimCaption(id, left, t)
    override fun stick(id: Int, t: Long, long: Long, mark: Long, near: Long) = desk.edit.stickCaption(t, long, mark, near)
    override val icon get() = Icons.Outlined.Subtitles
    override val tag get() = "video-pista-subtitulos"; override val each get() = "video-subtitulo"
}

@Composable
internal fun VideoCaptionTracks(desk: VideoDesk, view: TimelineView, open: Boolean, onOpen: () -> Unit) {
    val track = remember(desk) { CaptionTrack(desk) }
    if (desk.edit.shownCaptions.isNotEmpty()) TrackRows(desk, view, track, open, SOUND_ROW, onOpen)
}

/** Las herramientas: con uno elegido, primero las suyas. */
@Composable
internal fun CaptionTools(desk: VideoDesk, go: (String) -> Unit, write: (Saying) -> Unit) {
    val c = desk.caption; val any = desk.edit.captions != null
    if (c != null) {
        RowTool(Icons.Outlined.Subtitles, "Corregir", "subtitulo-corregir", says = "Corregir lo que dice") { desk.pause(); write(c.saying()) }
        RowTool(Icons.Outlined.ContentCut, "Dividir", "subtitulo-dividir", desk.canSplitCaption, "Dividir en dos") { desk.splitCaption() }
        RowTool(Icons.Outlined.UnfoldLess, "Juntar", "subtitulo-juntar", desk.canJoinCaption, "Juntar con el siguiente") { desk.joinCaption() }
        RowTool(Icons.Outlined.Schedule, "Cuándo se ve", "subtitulo-cuando") { go("cuando") }
        RowTool(AllThisIcons.Delete, "Quitar", "subtitulo-quitar") { desk.removeCaption() }
    }
    val here = desk.said?.takeIf { !desk.playing }
    if (here == null || c == null) RowTool(AllThisIcons.Add, if (here != null) "Corregir este" else "Escribir aquí", "subtitulo-escribir", here != null || desk.playing || desk.canWrite, if (here != null) "Corregir el subtítulo que se ve" else "Escribir un subtítulo donde va el vídeo") {
        desk.pause(); val s = desk.said; if (s != null) { desk.speak(s.id); write(s.saying()) } else if (desk.canWrite) write(Saying(null, desk.spotted)) }
    RowTool(Icons.AutoMirrored.Outlined.FormatListBulleted, "Lista", "subtitulos-lista", says = "Ver todos en una lista") { go("lista") }
    RowTool(AllThisIcons.Tune, "Cómo se ven", "subtitulos-estilo", any) { go("letra") }
    RowTool(AllThisIcons.Files, "Abrir o sacar", "subtitulos-archivo", says = "Abrir o sacar un archivo de subtítulos") { go("archivo") }
}

/** Escribir sin salir: se puede volver a oír ese trozo y pasar al siguiente. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CaptionDialog(desk: VideoDesk, w: Saying, onChange: (Saying?) -> Unit) {
    val ui = LocalUiContext.current; var hearing by remember(w.id, w.at) { mutableStateOf(false) }
    val l = desk.edit.shownCaptions; val mine = l.firstOrNull { it.id == w.id }; val from = mine?.from ?: w.at; val to = mine?.to ?: desk.edit.captionEnd(w.at, w.text) ?: from
    LaunchedEffect(hearing) { if (hearing) withContext(ui) { snapshotFlow { !desk.playing || desk.at >= to }.first { it }; if (hearing) { desk.pause(); desk.seek(from); hearing = false } } }
    // Primero se deja de esperar: si no, al pasar al siguiente el vídeo volvería a este.
    fun quiet() { hearing = false; if (desk.playing) desk.pause() }; var full by remember(w) { mutableStateOf(false) }
    fun done(next: Boolean) { quiet(); val id = desk.write(w.id, w.at, w.text) ; if (id == null) { full = true; return }; if (!next) return onChange(null)
        // Corrigiendo, el siguiente que haya; escribiendo, lo que venga justo detrás.
        val all = desk.edit.shownCaptions; val i = all.indexOfFirst { it.id == id }; val end = all[i].to; val after = all.getOrNull(i + 1)?.takeIf { w.id != null || it.from - end < VideoClip.LEAST }
        if (after != null) { desk.speak(after.id); desk.revealCaption(after.id); onChange(after.saying()) } else if (desk.edit.captionEnd(end, "") != null) { desk.seek(end); onChange(Saying(null, end)) } else onChange(null) }
    AlertDialog(
        onDismissRequest = { if (w.text == w.before) { quiet(); onChange(null) } },
        title = { Text(if (w.id == null) "Subtítulo nuevo" else "Corregir el subtítulo") },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("De ${VideoTime.text(from)} a ${VideoTime.text(to)}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.semantics { contentDescription = "De ${VideoTime.spoken(from)} a ${VideoTime.spoken(to)}" }.testTag("subtitulo-tiempo"))
            AllThisTextField(w.text, { onChange(w.copy(text = Designs.cut(it, Subtitles.LONGEST))) }, "Lo que se dice", Modifier.testTag("subtitulo-texto"), singleLine = false, minLines = 2)
            if (full) Text("Ahí ya no cabe otro. Copia el texto si lo quieres y cancela.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("subtitulo-no-cabe"))
            if (w.text.length >= Subtitles.LONGEST) Text("No caben más de ${Subtitles.LONGEST} letras en uno.", style = MaterialTheme.typography.bodySmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SubtleButton(if (hearing) "Parar" else "Oír este trozo", { if (hearing) quiet() else { desk.seek(from); desk.toggle(); hearing = desk.playing } }, Modifier.heightIn(min = 48.dp).testTag("subtitulo-oir"), icon = if (hearing) AllThisIcons.Pause else AllThisIcons.Play, enabled = to > from && from < desk.end)
                SubtleButton("Siguiente", { done(true) }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Guardar y pasar al siguiente" }.testTag("subtitulo-siguiente"), icon = AllThisIcons.ChevronRight, enabled = w.text.isNotBlank())
            }
        } },
        confirmButton = { TextButton({ done(false) }, Modifier.testTag("subtitulo-listo"), enabled = w.text.isNotBlank()) { Text("Listo") } },
        dismissButton = { TextButton({ quiet(); onChange(null) }, Modifier.testTag("subtitulo-cancelar")) { Text("Cancelar") } },
    )
}

/** Todos, en orden. Tocar uno lleva el vídeo allí y enseña lo que se le puede hacer. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CaptionList(desk: VideoDesk, modifier: Modifier, write: (Saying) -> Unit, files: () -> Unit) {
    val l = desk.edit.shownCaptions; val now = desk.said?.id; val ui = LocalUiContext.current; val hidden = desk.edit.hiddenCaptions
    val state = rememberLazyListState(remember { l.indexOfFirst { it.id == (desk.phrase ?: now) }.let { if (it < 0) 0 else it + 1 } })
    // Viendo el vídeo, la lista va con él.
    LaunchedEffect(now, desk.playing) { if (desk.playing && now != null) withContext(ui) { desk.edit.shownCaptions.indexOfFirst { it.id == now }.takeIf { it >= 0 }?.let { state.scrollToItem(it + 1) } } }
    LazyColumn(modifier, state, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item("arriba") { FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Text(if (l.isEmpty()) "Todavía no hay subtítulos." else if (l.size == 1) "1 subtítulo" else "${l.size} subtítulos", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.padding(8.dp).testTag("subtitulos-cuantos"))
            SubtleButton("Escribir aquí", { desk.pause(); if (desk.canWrite) write(Saying(null, desk.spotted)) }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Escribir un subtítulo donde va el vídeo" }.testTag("subtitulos-lista-escribir"), icon = AllThisIcons.Add, enabled = desk.playing || desk.canWrite)
            if (l.isEmpty()) SubtleButton("Abrir un archivo", files, Modifier.heightIn(min = 48.dp).testTag("subtitulos-lista-abrir"), icon = AllThisIcons.Files)
        } }
        itemsIndexed(l, { _, s -> s.id }) { n, s -> val on = s.id == desk.phrase
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radii.md)).background(if (on) AllThisColors.SageContainer else if (s.id == now) AllThisColors.Surface else Color.Transparent)) {
                Column(Modifier.fillMaxWidth().heightIn(min = 48.dp).pressable { if (on) desk.speak(null) else { desk.speak(s.id); desk.revealCaption(s.id) } }
                    .semantics(mergeDescendants = true) { selected = on; contentDescription = "Subtítulo ${n + 1} de ${l.size}, de ${VideoTime.spoken(s.from)} a ${VideoTime.spoken(s.to)}: ${s.text}" }.padding(horizontal = 10.dp, vertical = 6.dp).testTag("subtitulo-fila-${s.id}")) {
                    Text("${VideoTime.text(s.from)} – ${VideoTime.text(s.to)}", style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkSoft)
                    Text(s.text, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink)
                }
                if (on) FlowRow(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    SubtleButton("Corregir", { desk.pause(); write(s.saying()) }, Modifier.heightIn(min = 48.dp).testTag("subtitulo-fila-corregir"))
                    SubtleButton("Dividir", desk::splitCaption, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Dividir en dos" }.testTag("subtitulo-fila-dividir"), enabled = desk.canSplitCaption)
                    SubtleButton("Juntar", desk::joinCaption, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Juntar con el siguiente" }.testTag("subtitulo-fila-juntar"), enabled = desk.canJoinCaption)
                    SubtleButton("Quitar", desk::removeCaption, Modifier.heightIn(min = 48.dp).testTag("subtitulo-fila-quitar"))
                }
            }
        }
        if (hidden > 0) item("ocultos") { Aside(if (hidden == 1) "Hay 1 más que no se ve porque su imagen está recortada. Vuelve si alargas ese trozo." else "Hay $hidden más que no se ven porque su imagen está recortada. Vuelven si alargas ese trozo.", "subtitulos-ocultos") }
    }
}

/** Cuándo se ve el elegido: lo mismo que su barra, sin necesitar puntería. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CaptionTimePanel(desk: VideoDesk) {
    val c = desk.caption ?: return Aside("Elige un subtítulo para decidir cuándo se ve.", "subtitulo-sin-elegir"); val l = desk.edit.shownCaptions; val i = l.indexOf(c); val f = desk.frame; val least = VideoClip.LEAST
    fun snap(v: Float) = (v / f.toDouble()).roundToLong() * f
    val low = l.getOrNull(i - 1)?.to ?: 0; val high = l.getOrNull(i + 1)?.from ?: desk.edit.duration; val last = max(low + 1, c.to - least).toFloat(); val first = minOf(c.from + least, high - 1).toFloat()
    EditorSlider("Aparece en", c.from.toFloat().coerceIn(low.toFloat(), last), low.toFloat()..last, VideoTime.text(c.from), 0f, "subtitulo-aparece", { desk.trimCaption(c.id, true, snap(it)) }, desk::settle, reset = null, step = f.toFloat())
    EditorSlider("Desaparece en", c.to.toFloat().coerceIn(first, high.toFloat()), first..high.toFloat(), VideoTime.text(c.to), 0f, "subtitulo-desaparece", { desk.trimCaption(c.id, false, if (it >= high.toFloat()) high else snap(it)) }, desk::settle, reset = null, step = f.toFloat())
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SubtleButton("Empezar en la marca", { desk.trimCaption(c.id, true, desk.spotted); desk.settle() }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Que aparezca donde va el vídeo" }.testTag("subtitulo-empezar"), icon = Icons.Outlined.FirstPage, enabled = desk.spotted != c.from && desk.spotted in low..c.to - least)
        SubtleButton("Acabar en la marca", { desk.trimCaption(c.id, false, desk.spotted); desk.settle() }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Que desaparezca donde va el vídeo" }.testTag("subtitulo-acabar"), icon = Icons.Outlined.LastPage, enabled = desk.spotted != c.to && desk.spotted in c.from + least..high)
    }
    Aside("Dura ${VideoTime.text(c.to - c.from)}. Va con la imagen, y no pasa por encima del anterior ni del siguiente.", "subtitulo-dura")
}

/** Cómo se ven, todos igual. */
@Composable
internal fun CaptionStylePanel(desk: VideoDesk) {
    val s = desk.edit.captions?.style ?: return Aside("Escribe un subtítulo para decidir cómo se ven."); fun set(f: (CaptionStyle) -> CaptionStyle) { desk.styleCaptions(f); desk.settle() }
    @Composable fun head(t: String) = Text(t, style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.padding(horizontal = 20.dp).semantics { heading() })
    EditorSlider("Tamaño", s.size, CaptionStyle.SMALL..CaptionStyle.BIG, "${(s.size / CaptionStyle.SIZE * 100).roundToInt()} %", CaptionStyle.SIZE, "subtitulos-tamano", { v -> desk.styleCaptions { it.copy(size = (v * 400).roundToInt() / 400f) } }, desk::settle, reset = "Normal", resetLabel = "Tamaño normal", step = 0.005f)
    head("Dónde"); ToolChips(CaptionPlace.entries, s.place, { it.label }, { "subtitulos-sitio-${it.name.lowercase()}" }, { p -> set { it.copy(place = p) } })
    head("Detrás de las letras"); ToolChips(CaptionBack.entries, s.back, { it.label }, { "subtitulos-fondo-${it.name.lowercase()}" }, { b -> set { it.copy(back = b) } })
    ToolChips(listOf(true), true.takeIf { s.bold }, { "Negrita" }, { "subtitulos-negrita" }, { set { it.copy(bold = !it.bold) } })
    head("Color"); Swatches(s.ink, false, emptyList(), "subtitulos-color", inDesign = false, of = " para los subtítulos") { c -> if (c != null) set { it.copy(ink = c) } }
    Aside("Es igual para todos. Si uno es muy largo, sus letras se encogen hasta caber.")
}

/** Abrir un archivo de subtítulos y sacar los que hay. El archivo elegido no se toca: iOS da una copia, y se borra al leerla. */
@Stable
internal class CaptionFiles {
    /** El editor abierto; null con la app bloqueada: lo que llegue entonces espera en [late]. */
    private var desk: VideoDesk? = null; private var main: CoroutineContext? = null; private var late: SubtitleFile? = null
    var busy by mutableStateOf(false); private set
    var note by mutableStateOf<String?>(null); private set
    /** Leídos, esperando a que se diga si van en vez de los que hay. */
    var waiting by mutableStateOf<SubtitleFile?>(null); private set
    private var here = true; private val work = CoroutineScope(SupervisorJob())
    fun join(d: VideoDesk, main: CoroutineContext) { desk = d; this.main = main; late?.let { late = null; take(it) } }
    fun leave(d: VideoDesk) { if (desk === d) desk = null }
    /** Se ha salido del editor de verdad. */
    fun close() { here = false; late = null }
    fun hush() { note = null }

    fun open() { val desk = desk ?: return; val main = main ?: return; if (busy) return; desk.pause(); desk.settle(); note = null
        FileIo.pickAny { paths -> fun drop(p: String) { AppDisk.delete(p) }
            paths.drop(1).forEach(::drop); val path = paths.firstOrNull() ?: return@pickAny
            if (!here || busy) return@pickAny drop(path)
            busy = true
            work.launch(main) {
                val (file, why) = withContext(Dispatchers.Default) { try { read(path) } catch (e: Exception) { null to UNREADABLE } finally { drop(path) } }
                busy = false; if (!here) return@launch
                if (file == null) note = why else take(file)
            } }
    }
    private fun read(path: String): Pair<SubtitleFile?, String?> { val size = AppDisk.size(path) ?: return null to UNREADABLE; if (size > HEAVY) return null to "Ese archivo es demasiado grande para ser de subtítulos."
        val b = FileIo.readBytes(path) ?: return null to UNREADABLE; return Subtitles.read(b).let { it to if (it == null) "Ahí no hay subtítulos que se entiendan. Tiene que ser un archivo SRT o WebVTT, con sus tiempos." else null } }
    fun answer(yes: Boolean) { val f = waiting ?: return; waiting = null; if (yes) put(f) }
    private fun take(f: SubtitleFile) { val d = desk; if (d == null) late = f else if (d.project.edit.captions == null) put(f) else waiting = f }
    private fun put(f: SubtitleFile) { val desk = desk ?: return; val out = desk.bringCaptions(f.cues); note = told(f, out) }

    fun send(kind: String) { val desk = desk ?: return; val l = desk.project.edit.cues; if (l.isEmpty()) return
        val text = when (kind) { "srt" -> Subtitles.srt(l); "vtt" -> Subtitles.vtt(l); else -> Subtitles.txt(l) }
        FileIo.shareBytes(text.encodeToByteArray(), SafeName.sanitize(desk.project.name.replace('/', '-').replace('\\', '-') + ".$kind", "Subtítulos.$kind")) }

    companion object { const val HEAVY = 5_000_000L; const val UNREADABLE = "No se ha podido leer ese archivo."
        /** Qué ha entrado y qué no. [out]: los que no caben en el vídeo. */
        fun told(f: SubtitleFile, out: Int): String { val n = f.cues.size - out; fun many(k: Int, one: String, more: String) = if (k == 0) null else if (k == 1) one else more.replace("#", "$k")
            if (n <= 0) return "No se ha puesto ninguno: todos empiezan cuando el vídeo ya ha acabado."
            return listOfNotNull(many(n, "Puesto 1 subtítulo.", "Puestos # subtítulos."), many(out, "1 no se ha puesto: empieza cuando el vídeo ya ha acabado.", "# no se han puesto: empiezan cuando el vídeo ya ha acabado."), many(f.bad, "1 no se entendía.", "# no se entendían."),
                many(f.moved, "1 pisaba a otro y se ha ajustado.", "# pisaban a otros y se han ajustado."), many(f.cut, "1 era demasiado largo y se ha cortado.", "# eran demasiado largos y se han cortado."), many(f.left, "1 no cabía: el tope es ${Subtitles.MOST}.", "# no cabían: el tope es ${Subtitles.MOST}.")).joinToString(" ") }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CaptionFilePanel(desk: VideoDesk, files: CaptionFiles) {
    val any = desk.edit.shownCaptions.isNotEmpty(); val row = Modifier.fillMaxWidth().padding(horizontal = 16.dp); var ask by remember { mutableStateOf(false) }
    @Composable fun rows(content: @Composable () -> Unit) = FlowRow(row, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { content() }
    files.note?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.padding(horizontal = 20.dp).semantics { liveRegion = LiveRegionMode.Polite }.testTag("subtitulos-aviso")) }
    rows { SubtleButton(if (files.busy) "Leyendo…" else "Abrir un archivo", files::open, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Abrir un archivo de subtítulos" }.testTag("subtitulos-abrir"), icon = AllThisIcons.Files, enabled = !files.busy) }
    Aside("SRT o WebVTT. Entran el texto y los tiempos; los colores y la posición del archivo, no.")
    rows { for ((k, name) in listOf("srt" to "Sacar SRT", "vtt" to "Sacar VTT", "txt" to "Sacar TXT")) SubtleButton(name, { files.send(k) }, Modifier.heightIn(min = 48.dp).testTag("subtitulos-sacar-$k"), icon = AllThisIcons.Share, enabled = any) }
    Aside("SRT y VTT llevan los tiempos. TXT es solo lo que se dice.")
    if (desk.edit.captions != null) rows { SubtleButton("Quitar todos", { ask = true }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Quitar todos los subtítulos" }.testTag("subtitulos-quitar-todos"), icon = AllThisIcons.Delete) }
    if (ask) Sure("¿Quitar todos?", "Se quitan todos los subtítulos de este vídeo. Con Deshacer vuelven.", "Quitar") { ask = false; if (it) { desk.clearCaptions(); files.hush() } }
}
/** Lo leído de un archivo cuando ya había otros, se esté donde se esté. */
@Composable
internal fun CaptionAsk(files: CaptionFiles) { if (files.waiting != null) Sure("¿Cambiar los subtítulos?", "Los del archivo se ponen en vez de los que hay ahora. Con Deshacer vuelven.", "Cambiar", files::answer) }
@Composable
private fun Sure(title: String, text: String, yes: String, answer: (Boolean) -> Unit) = AlertDialog({ answer(false) }, title = { Text(title) }, text = { Text(text) },
    confirmButton = { TextButton({ answer(true) }, Modifier.testTag("subtitulos-si")) { Text(yes) } }, dismissButton = { TextButton({ answer(false) }, Modifier.testTag("subtitulos-no")) { Text("Cancelar") } })
