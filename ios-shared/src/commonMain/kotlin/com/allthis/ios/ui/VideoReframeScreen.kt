package com.allthis.ios.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.decodeToImageBitmap
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.Radii
import com.allthis.ios.OverrideBack
import com.allthis.ios.data.VideoClip
import com.allthis.ios.data.VideoEdit
import com.allthis.ios.data.VideoEngine
import com.allthis.ios.data.VideoPlan
import com.allthis.ios.data.VideoProjects
import com.allthis.ios.data.VideoReframe
import com.allthis.ios.data.VideoSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

private val MOMENTS = listOf("Principio", "Medio", "Final")
/** Un fotograma que ya ha llegado, o que no se ha podido leer. */
private class Frame(val image: ImageBitmap?)
private const val BIG = 1080; private const val SMALL = 240
/** Los fotogramas ya leídos, con un tope; se quita el que lleva más sin verse. Cada uno grande son unos 2,5 MB. Se leen de uno en uno: varios vídeos a la vez gastan memoria. */
private class Shots { val turn = Mutex(); private val big = LinkedHashMap<Pair<String, Long>, Frame>(); private val small = LinkedHashMap<Pair<String, Long>, Frame>()
    private fun of(side: Int) = if (side == BIG) big else small
    fun get(k: Pair<String, Long>, side: Int): Frame? { val l = of(side); return l.remove(k)?.also { l[k] = it } }
    fun put(k: Pair<String, Long>, side: Int, f: Frame) { val l = of(side); l[k] = f; val most = if (side == BIG) 8 else 60; while (l.size > most) l.remove(l.keys.first()) } }

/** Todos los trozos en otro formato, para colocar cada uno y cambiarlos de una vez. Hasta «Aplicar» no cambia nada en el proyecto. */
@Composable
internal fun VideoReframeScreen(desk: VideoDesk, state: () -> VideoReframe?, set: ((VideoReframe) -> VideoReframe) -> Unit, close: () -> Unit) {
    val draft = state() ?: return
    val e = desk.project.edit; val sources = desk.project.sources; val by = remember(sources) { sources.associateBy { it.file } }; val clips = remember(e, by) { e.clips.filter { it.file in by } }
    val was = remember(e.clips, e.shape, sources) { draft.plan(e, sources, e.shape) }; val now = remember(e.clips, draft.shape, sources) { draft.plan(e, sources) }
    var chosen by rememberField(desk.clip?.id ?: 0, false, desk.id); var moment by rememberField(1, false, desk.id); var ask by remember { mutableStateOf(false) }
    val seen = remember(e.clips, e.shape, sources) { draft.before(e, sources) }; val changed = draft.changes(e, seen); val shots = remember { Shots() }; fun leave() { if (changed) ask = true else close() }
    OverrideBack { leave() }
    val c = clips.firstOrNull { it.id == chosen } ?: clips.firstOrNull(); val s = c?.let { by[it.file] }
    if (c == null || s == null || was == null || now == null) return Column(Modifier.fillMaxSize()) { ScreenTopBar("Reencuadrar", close); Aside("No hay ningún vídeo que colocar.") }
    val q = draft.shot(c, s, was); val times = remember(c, s) { VideoReframe.moments(c, s) }; val n = clips.indexOf(c) + 1
    val shape = draft.shape ?: "como el primero"
    Column(Modifier.fillMaxSize()) {
        // Con la función tal cual, la flecha se quedaría con lo que había al entrar.
        ScreenTopBar("Reencuadrar", { leave() })
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) { val high = (maxHeight * 0.44f).coerceAtLeast(150.dp)
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxWidth().height(high).padding(horizontal = 16.dp, vertical = 4.dp), contentAlignment = Alignment.Center) {
                    val f = frame(desk.id, c.file, times[moment], BIG, shots); val (bw, bh) = com.allthis.ios.data.VideoFrames.box(draft.clip(c, s, was, now), s, now); val free = abs(bw - now.width) >= 2f || abs(bh - now.height) >= 2f
                    Framed(f?.image, draft.clip(c, s, was, now), s, now, Modifier.aspectRatio(now.width / now.height.toFloat(), matchHeightConstraintsFirst = now.width / now.height.toFloat() < 1.4f).testTag("reencuadre-vista")
                        .semantics { contentDescription = "Trozo $n de ${clips.size} en formato $shape, ${if (q.fill) "llenando la imagen" else "entero"}${if (q.zoom > 1f) ", ampliado al ${(q.zoom * 100).roundToInt()} %" else ""}." + if (free) " Se coloca arrastrando o con los mandos de abajo" else "" }
                        .cropGestures(true, { dx, dy, z -> set { r -> r.with(c, VideoReframe.drag(r.shot(c, s, was), c, s, now, dx, dy, z)) } }, { }))
                    if (f == null) Text("Abriendo…", style = MaterialTheme.typography.bodySmall, color = Color.White, modifier = Modifier.testTag("reencuadre-abriendo"))
                    if (f != null && f.image == null) Text("Este momento no se puede ver ahora.", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.clip(RoundedCornerShape(Radii.md)).background(AllThisColors.Surface).padding(10.dp).testTag("reencuadre-sin-imagen"))
                }
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ToolChips(listOf<String?>(null) + VideoEdit.SHAPES, draft.shape, { it ?: "Como el primero" }, { "reencuadre-forma-${it ?: "primero"}" }, { f -> set { it.copy(shape = f) } })
                    if (clips.size > 1) FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SubtleButton("Llenar todos", { set { it.all(e, sources, true) } }, Modifier.heightIn(min = 48.dp).testTag("reencuadre-llenar-todos"))
                        SubtleButton("Enteros todos", { set { it.all(e, sources, false) } }, Modifier.heightIn(min = 48.dp).testTag("reencuadre-enteros-todos"))
                        SubtleButton("Como estaba", { set { VideoReframe(e.shape) } }, Modifier.heightIn(min = 48.dp).testTag("reencuadre-restablecer"), enabled = changed)
                    } else SubtleButton("Como estaba", { set { VideoReframe(e.shape) } }, Modifier.padding(horizontal = 16.dp).heightIn(min = 48.dp).testTag("reencuadre-restablecer"), enabled = changed)
                    if (clips.size > 1) Strip(desk.id, clips, by, draft, was, now, c.id, shots) { chosen = it }
                    Text("Trozo $n de ${clips.size}", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.padding(horizontal = 20.dp).testTag("reencuadre-trozo"))
                    ToolChips(listOf(false, true), q.fill, { if (it) "Llenar" else "Entero" }, { if (it) "reencuadre-llenar" else "reencuadre-entero" }, { on -> set { r -> r.with(c, r.shot(c, s, was).copy(fill = on)) } })
                    ToolChips(MOMENTS.indices.toList(), moment, { MOMENTS[it] }, { "reencuadre-momento-$it" }, { moment = it })
                    Aside("Mira los tres momentos: lo que se mueve puede salirse. La colocación es la misma en todo el trozo.")
                    Places(draft, c, s, was, now, set)
                    c.fx?.kind?.let { Aside("Este trozo lleva el efecto «${it.label}», que aquí no se ve y puede cambiar lo que queda a la vista.", "reencuadre-efecto") }
                    Aside("Aquí no se ven los efectos, los filtros, los textos ni lo que va encima. Al aplicar, los textos se recolocan en el formato nuevo.")
                }
            }
        }
        PrimaryButton("Aplicar", { desk.reframe(draft); close() }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).testTag("reencuadre-aplicar"), enabled = changed)
    }
    if (ask) AlertDialog(onDismissRequest = { ask = false }, title = { Text("¿Salir sin aplicar?") }, text = { Text("Lo que has colocado aquí se pierde. El vídeo se queda como estaba.") },
        confirmButton = { TextButton({ ask = false }, Modifier.testTag("reencuadre-seguir")) { Text("Seguir") } }, dismissButton = { TextButton({ ask = false; close() }, Modifier.testTag("reencuadre-salir")) { Text("Salir sin aplicar") } })
}

/** Lo mismo que con el dedo, con mandos. */
@Composable
private fun Places(draft: VideoReframe, c: VideoClip, s: VideoSource, was: VideoPlan, now: VideoPlan, set: ((VideoReframe) -> VideoReframe) -> Unit) {
    fun put(f: (com.allthis.ios.data.ReframeShot) -> com.allthis.ios.data.ReframeShot) = set { r -> r.with(c, f(r.shot(c, s, was))) }
    val q = draft.shot(c, s, was); val d = draft.clip(c, s, was, now); val (w, h) = com.allthis.ios.data.VideoFrames.box(d, s, now); val roomX = abs(w - now.width) >= 2f; val roomY = abs(h - now.height) >= 2f
    EditorSlider("Izquierda o derecha", d.cx, 0f..1f, if (roomX) "${(d.cx * 100).roundToInt()} %" else "Sin margen", 0.5f, "reencuadre-x", { v -> put { it.copy(u = VideoReframe.centre(now.width, w, v)) } }, { }, enabled = roomX, reset = "Centrar", resetLabel = "Centrar de lado a lado", step = 0.01f)
    EditorSlider("Arriba o abajo", d.cy, 0f..1f, if (roomY) "${(d.cy * 100).roundToInt()} %" else "Sin margen", 0.5f, "reencuadre-y", { v -> put { it.copy(v = VideoReframe.centre(now.height, h, v)) } }, { }, enabled = roomY, reset = "Centrar", resetLabel = "Centrar de arriba abajo", step = 0.01f)
    EditorSlider("Ampliar", q.zoom, 1f..VideoClip.ZOOM, "${(q.zoom * 100).roundToInt()} %", 1f, "reencuadre-zoom", { v -> put { it.copy(zoom = v) } }, { }, step = 0.05f)
}

/** Todos los trozos, ya recortados como quedarán. */
@Composable
private fun Strip(id: String, clips: List<VideoClip>, by: Map<String, VideoSource>, draft: VideoReframe, was: VideoPlan, now: VideoPlan, chosen: Int, shots: Shots, pick: (Int) -> Unit) {
    val state = rememberLazyListState(clips.indexOfFirst { it.id == chosen }.coerceAtLeast(0)); val ratio = now.width / now.height.toFloat()
    LazyRow(Modifier.fillMaxWidth().testTag("reencuadre-tira"), state, contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(clips, key = { it.id }) { c -> val s = by.getValue(c.file); val on = c.id == chosen; val n = clips.indexOf(c) + 1
            Box(Modifier.height(76.dp).widthIn(min = 48.dp).clip(RoundedCornerShape(Radii.sm)).clickable(role = Role.Button) { pick(c.id) }.semantics { contentDescription = "Trozo $n"; selected = on }.testTag("reencuadre-trozo-$n")
                .border(if (on) 3.dp else 1.dp, if (on) AllThisColors.Sage else AllThisColors.Outline, RoundedCornerShape(Radii.sm)).padding(4.dp), contentAlignment = Alignment.Center) {
                Framed(frame(id, c.file, remember(c, s) { VideoReframe.moments(c, s)[1] }, SMALL, shots)?.image, draft.clip(c, s, was, now), s, now, Modifier.height(68.dp).aspectRatio(ratio))
            } }
    }
}

/** El fotograma de [file] en [t]; null mientras llega. Lo que no se ha podido leer se intenta otra vez al volver. */
@Composable
private fun frame(id: String, file: String, t: Long, side: Int, shots: Shots): Frame? { val ui = LocalUiContext.current; val key = file to t; shots.get(key, side)?.let { return it }
    return produceState<Pair<Pair<String, Long>, Frame>?>(null, id, file, t, side) { withContext(ui) { value = key to withContext(Dispatchers.Default) { shots.turn.withLock { val path = VideoProjects.dir(id) + "/" + file; var img: ImageBitmap? = null
        try { if (side == BIG) img = VideoEngine.frameAt(path, t, side) { isActive }?.decodeToImageBitmap() else VideoEngine.frames(path, listOf(t), side, { isActive }) { _, b -> img = b.decodeToImageBitmap() } } catch (x: kotlinx.coroutines.CancellationException) { throw x } catch (_: Exception) { }; Frame(img) } }.also { f -> if (f.image != null) shots.put(key, side, f) } } }.value?.takeIf { it.first == file to t }?.second }

/** [image] colocada como [c] en [p]: girada, después reflejada y, lo que no llena, en negro. */
@Composable
private fun Framed(image: ImageBitmap?, c: VideoClip, s: VideoSource, p: VideoPlan, modifier: Modifier) { val part = remember(c, s, p) { VideoPlan.of(VideoEdit(listOf(c)), listOf(s), like = p)!!.parts[0] }
    Canvas(modifier.clipToBounds().background(Color.Black)) { val img = image ?: return@Canvas; val k = size.width / p.width; val odd = c.turns % 2 == 1; val w = (if (odd) part.h else part.w) * k; val h = (if (odd) part.w else part.h) * k
        withTransform({ translate((part.x + part.w / 2) * k, (part.y + part.h / 2) * k); scale(if (c.flip) -1f else 1f, 1f, androidx.compose.ui.geometry.Offset.Zero); rotate(c.turns * 90f, androidx.compose.ui.geometry.Offset.Zero) }) {
            drawImage(img, dstOffset = IntOffset((-w / 2).roundToInt(), (-h / 2).roundToInt()), dstSize = IntSize(w.roundToInt(), h.roundToInt())) } }
}
