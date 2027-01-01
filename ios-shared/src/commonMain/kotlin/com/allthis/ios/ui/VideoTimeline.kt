package com.allthis.ios.ui

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.VideoEngine
import com.allthis.ios.data.VideoProjects
import com.allthis.ios.data.VideoStrip
import com.allthis.ios.data.VideoBeat
import com.allthis.ios.data.beatsIn
import com.allthis.ios.data.trimToBeat
import com.allthis.ios.data.VideoThumbs
import com.allthis.ios.data.VideoTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.decodeToImageBitmap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

private val RULER = 24.dp
internal val VIDEO_ROW = 56.dp
/** Con poca pantalla y mucho que tocar: la imagen se queda con el resto. */
internal val VIDEO_ROW_LOW = 28.dp
/** Lo que se toca de cada borde, a cada lado de la línea del corte. */
private val GRIP = 22.dp
/** Arrastrar desde aquí es el gesto de volver: no puede, además, mover ni recortar. */
private val EDGE = 30.dp
/** El botón de cada corte. */
private val SEAM = 24.dp
/** Puntos por segundo. */
private val ZOOM = 2f..480f

/** Lo que se conserva aunque la línea de tiempo no esté a la vista: la ampliación y las miniaturas que ya han llegado. */
@Stable
internal class TimelineView { var zoom by mutableStateOf(48f); val thumbs = VideoThumbs<ImageBitmap>(); var arrived by mutableStateOf(0) }

/**
 * [chosen]: el trozo que se ve está elegido, así que se marca y se recorta por los bordes. [clear]: lo que ocupa el tiempo escrito a la izquierda de la regla.
 * [onCut]: se ha tocado el corte por el que entra un trozo; sin él, los cortes no llevan botón.
 * La línea de tiempo: los trozos, uno detrás de otro, corren bajo una marca fija en el centro. Arrastrar mueve; pellizcar amplía; tocar
 * lleva ahí; y los dos bordes del trozo que se ve lo recortan.
 */
@Composable
internal fun VideoTimeline(desk: VideoDesk, view: TimelineView, modifier: Modifier = Modifier, tall: androidx.compose.ui.unit.Dp = VIDEO_ROW, chosen: Boolean = true, clear: Float = 0f, onCut: ((Int) -> Unit)? = null, onClip: () -> Unit = {}) {
    val joined by androidx.compose.runtime.rememberUpdatedState(onCut)
    val picked by androidx.compose.runtime.rememberUpdatedState(chosen); val tapped by androidx.compose.runtime.rememberUpdatedState(onClip)
    val density = LocalDensity.current; val scope = rememberCoroutineScope(); val ui = LocalUiContext.current
    var width by remember { mutableStateOf(0) }
    val row = with(density) { tall.toPx() }
    // Las miniaturas, siempre para la altura normal: al cambiarla sirven las que ya están.
    val fine = with(density) { (VIDEO_ROW.toPx() * 1.8f).roundToInt() }
    val thumbs = view.thumbs
    /** El impulso al soltar. */
    val fling = remember(desk) { arrayOfNulls<Job>(1) }
    /** Dónde empieza en la pantalla: tumbado, no es en el borde. */
    val left = remember { floatArrayOf(0f) }
    fun k() = view.zoom * density.density / VideoTime.SECOND
    fun strip() = VideoStrip(desk.edit, desk.seen, width.toFloat(), k())
    fun cell(f: String) = desk.project.source(f)?.let { row * (it.width / it.height.toFloat()).coerceIn(0.5f, 1.8f) } ?: row

    LaunchedEffect(desk, row) { withContext(ui) {
        snapshotFlow { val w = width.toFloat(); if (w == 0f) emptySet() else strip().cells(-w / 4, w * 1.25f, ::cell).mapTo(LinkedHashSet()) { it.file to it.t } }.distinctUntilChanged().collectLatest { need ->
            val miss = need.filter { !thumbs.has(it.first, it.second) }; if (miss.isEmpty()) return@collectLatest
            delay(80)
            for ((file, l) in miss.groupBy({ it.first }, { it.second })) {
                val fresh = kotlinx.coroutines.channels.Channel<Pair<Long, ImageBitmap>>(kotlinx.coroutines.channels.Channel.UNLIMITED)
                val job = launch(Dispatchers.Default) {
                    try { VideoEngine.frames(VideoProjects.dir(desk.id) + "/" + file, l, fine, { isActive }) { t, b -> runCatching { b.decodeToImageBitmap() }.getOrNull()?.let { fresh.trySend(t to it) } } } catch (_: Exception) { } finally { fresh.close() }
                }
                for ((t, img) in fresh) { thumbs.put(file, t, img, need); view.arrived++ }
                job.join()
            }
        }
    } }

    val c = AllThisColors; val text = rememberTextMeasurer()
    val label = MaterialTheme.typography.labelSmall.copy(color = c.InkSoft)
    // Los números de la regla no crecen con la letra: el tiempo, en grande, está arriba.
    val fixed = Density(density.density, density.fontScale.coerceAtMost(1.15f))
    Canvas(
        modifier.fillMaxWidth().height(RULER + tall + 8.dp).clipToBounds().onGloballyPositioned { left[0] = it.positionInRoot().x }.onSizeChanged { width = it.width }.testTag("video-linea")
            .semantics {
                contentDescription = "Línea de tiempo"; stateDescription = desk.spoken()
                val d = desk.edit.duration.toFloat(); progressBarRangeInfo = ProgressBarRangeInfo(desk.shown.toFloat().coerceIn(0f, max(1f, d)), 0f..max(1f, d))
                setProgress { t -> fling[0]?.cancel(); desk.seek(t.toLong()); desk.rest(); true }
            }
            .pointerInput(desk) {
                val grip = GRIP.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(); val flying = fling[0]?.isActive == true; fling[0]?.cancel(); fling[0] = null; desk.settle()
                    val was = desk.playing; if (was) desk.pause()
                    val s = strip(); val i = desk.current; val start = down.position
                    // ¿Uno de los bordes? El más cercano, y dentro del trozo no más de un tercio: queda sitio para arrastrar.
                    val side: Boolean? = if (!picked || i !in s.edit.clips.indices) null else s.span(i).let { (a, b) ->
                        val inside = minOf(grip, (b - a) / 3); val l = start.x in a - grip..a + inside; val r = start.x in b - inside..b + grip
                        if (l && r) abs(start.x - a) < abs(start.x - b) else if (l) true else if (r) false else null
                    }
                    val clip = s.edit.clips.getOrNull(i); var moved = false; var total = 0f; var pinch = false; var cutting = false; var at = desk.at.toDouble(); val speed = VelocityTracker()
                    speed.addPointerInputChange(down)
                    while (true) {
                        val ev = awaitPointerEvent(); val on = ev.changes.filter { it.pressed }
                        if (on.isEmpty()) break
                        // Otro (la lista de detrás) ya se ha quedado el gesto.
                        if (!moved && ev.changes.any { it.isConsumed }) { if (side != null) desk.settle(); return@awaitEachGesture }
                        // Otro mando, con otro dedo: manda el último que ha empezado, y este gesto se acaba.
                        if (desk.trim.let { if (it == null) desk.busy || cutting else !cutting || it.i != i || it.left != side }) return@awaitEachGesture
                        // Recortando manda el dedo que empezó: con otro, el borde daría un salto.
                        if (desk.trim != null && on.none { it.id == down.id }) break
                        if (on.size >= 2) { if (desk.trim == null) { pinch = true; moved = true; view.zoom = (view.zoom * ev.calculateZoom()).coerceIn(ZOOM); ev.changes.forEach { it.consume() } }; continue }
                        if (pinch) { ev.changes.forEach { it.consume() }; continue }
                        val ch = on.first(); speed.addPointerInputChange(ch); total += ch.positionChange().x
                        if (!moved) { if (abs(total) <= viewConfiguration.touchSlop) continue; if (left[0] + start.x < EDGE.toPx()) return@awaitEachGesture; moved = true; ch.consume(); continue }
                        val dx = ch.positionChange().x; ch.consume(); if (dx == 0f) continue
                        if (side != null && clip != null) {
                            val t = ((ch.position.x - start.x) / k().toDouble() * clip.speed).toLong()
                            // Lo que se mueve en el vídeo es siempre el corte de después: encaja en las marcas de ritmo.
                            val to = (if (side) clip.from else clip.to) + t; desk.trimTo(i, side, desk.source(clip)?.let { s.edit.trimToBeat(i, side, to, it, (8.dp.toPx() / k()).toLong()) } ?: to); cutting = true
                        } else { at = (at - dx / k().toDouble()).coerceIn(0.0, desk.edit.duration.toDouble()); desk.seek(at.toLong()) }
                    }
                    when {
                        desk.trim != null -> desk.settle()
                        // Pararla con el dedo es solo pararla.
                        !moved && flying -> desk.rest()
                        !moved && !was && joined != null && !picked && start.y >= RULER.toPx() && s.seams(SEAM.toPx() * 2).any { abs(it.second - start.x) <= SEAM.toPx() } -> joined?.invoke(s.seams(SEAM.toPx() * 2).minBy { abs(it.second - start.x) }.first)
                        !moved -> if (!was && s.edit.clips.isNotEmpty()) { val t = s.time(start.x); desk.seek(t.coerceIn(0, max(0, s.edit.duration - 1))); desk.rest(); if (start.y >= RULER.toPx() && t in 0..<s.edit.duration) tapped() }
                        pinch || side != null -> desk.rest()
                        else -> {
                            val v = speed.calculateVelocity().x
                            if (abs(v) < 100f) desk.rest() else fling[0] = scope.launch {
                                // Si mientras tanto se toca otro mando, manda ese.
                                val p = desk.project; var mine = desk.at; var alone = true
                                AnimationState(0f, v).animateDecay(exponentialDecay(1.4f)) {
                                    if (desk.playing || desk.busy || desk.project !== p || desk.at != mine) { alone = false; cancelAnimation() }
                                    else { val to = at - value / k().toDouble(); desk.seek(to.toLong()); mine = desk.at; if (to < 0 || to > desk.edit.duration) cancelAnimation() }
                                }
                                if (alone) desk.rest()
                            }
                        }
                    }
                }
            },
    ) {
        view.arrived
        val s = strip(); val top = RULER.toPx(); val w = size.width
        // La regla.
        val tick = VideoStrip.tick(64.dp.toPx() / s.k.toDouble()); var t = max(0L, s.time(0f)) / tick * tick; val end = s.edit.duration
        while (t <= end) {
            val x = s.x(t); if (x > w) break
            drawLine(c.InkMuted, Offset(x, top - 5.dp.toPx()), Offset(x, top - 1.dp.toPx()), 1.dp.toPx())
            val m = text.measure(VideoTime.text(t).let { if (tick >= VideoTime.SECOND) it.substringBefore(',') else it }, label, density = fixed); if (x - m.size.width / 2f >= clear) drawText(m, topLeft = Offset(x - m.size.width / 2f, 0f))
            t += tick
        }
        val cells = s.cells(0f, w, ::cell).groupBy { it.clip }; val now = desk.current; val gap = 1.dp.toPx(); val round = CornerRadius(6.dp.toPx())
        for ((i, l) in cells) {
            val (a, b) = s.span(i); val box = Rect(a + gap, top, max(a + gap + 1, b - gap), top + row)
            clipPath(Path().apply { addRoundRect(RoundRect(box, round)) }) {
                drawRect(c.SurfaceSubtle, box.topLeft, box.size)
                l.forEach { q -> thumbs.near(q.file, q.t)?.let { cover(it, q.x, top, q.w, row) } }
            }
            if (i != now || !chosen) drawRoundRect(c.Outline, box.topLeft, box.size, round, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
        }
        // Donde se ven dos trozos a la vez, los dos cruzados.
        s.edit.laps.forEachIndexed { i, lap -> if (lap > 0) { val a = s.x(s.edit.start(i)); val b = s.x(s.edit.start(i) + lap); if (b > 0 && a < w) { drawRect(Color.Black.copy(alpha = 0.45f), Offset(a, top), Size(b - a, row)); drawLine(c.Sage, Offset(a, top), Offset(b, top + row), 1.5.dp.toPx()); drawLine(c.Sage, Offset(a, top + row), Offset(b, top), 1.5.dp.toPx()) } } }
        // Las marcas de ritmo, en el borde de abajo de los trozos: se ve si un corte cae en una.
        var past = -9f; for (x in s.edit.beatsIn(s.time(0f), s.time(w), total = s.edit.duration + VideoBeat.GAP).map(s::x).sorted()) { if (x - past >= 3.dp.toPx()) { past = x; drawLine(Color.Black.copy(alpha = 0.6f), Offset(x, top + row * 0.72f), Offset(x, top + row), 4.dp.toPx()); drawLine(Color.White, Offset(x, top + row * 0.74f), Offset(x, top + row), 2.dp.toPx()) } }
        if (onCut != null && !chosen) for ((i, x) in s.seams(SEAM.toPx() * 2)) { val d = SEAM.toPx() / 2; if (x < -d || x > w + d) continue; val on = s.edit.laps[i] > 0; val y = top + row / 2; val ink = if (on) Color(0xFF101010) else Color.White
            drawRoundRect(if (on) c.Sage else Color(0xE6202426), Offset(x - d, y - d), Size(2 * d, 2 * d), CornerRadius(6.dp.toPx())); drawRoundRect(Color.White.copy(alpha = 0.85f), Offset(x - d, y - d), Size(2 * d, 2 * d), CornerRadius(6.dp.toPx()), style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
            for (k in listOf(-1, 1)) drawPath(Path().apply { moveTo(x + k * d * 0.6f, y - d * 0.5f); lineTo(x, y); lineTo(x + k * d * 0.6f, y + d * 0.5f); close() }, ink) }
        if (chosen && now in s.edit.clips.indices) {
            val (a, b) = s.span(now); val bar = 12.dp.toPx(); val line = 3.dp.toPx()
            for (e in 1..6) drawRoundRect(c.Sage.copy(alpha = 0.05f), Offset(a - bar * 0.7f - e * 3, top - line - e * 3), Size(b - a + bar * 1.4f + e * 6, row + 2 * line + e * 6), CornerRadius(12f + e * 3), style = androidx.compose.ui.graphics.drawscope.Stroke(6f))
            drawRect(c.Sage, Offset(a, top - line), Size(b - a, line)); drawRect(c.Sage, Offset(a, top + row), Size(b - a, line))
            for (left in listOf(true, false)) {
                // Por fuera del trozo si es estrecho, para no taparlo.
                val x = if (left) a - bar + minOf(bar, (b - a) / 4) else b - minOf(bar, (b - a) / 4)
                drawRoundRect(c.Sage, Offset(x, top - line), Size(bar, row + 2 * line), CornerRadius(4.dp.toPx()))
                drawLine(c.Surface, Offset(x + bar / 2, top + row * 0.32f), Offset(x + bar / 2, top + row * 0.68f), 2.dp.toPx(), androidx.compose.ui.graphics.StrokeCap.Round)
            }
        }
        // La marca, con un borde del otro tono: se ve sobre cualquier imagen.
        if (desk.trim == null) { val y = top - 4.dp.toPx(); playhead(c.Sage, w / 2, y, size.height) }
    }
}

/** La imagen llena la casilla; lo que sobra se recorta por igual. */
private fun DrawScope.cover(img: ImageBitmap, x: Float, y: Float, w: Float, h: Float) {
    val z = max(w / img.width, h / img.height); val sw = (w / z).roundToInt().coerceIn(1, img.width); val sh = (h / z).roundToInt().coerceIn(1, img.height)
    drawImage(img, IntOffset((img.width - sw) / 2, (img.height - sh) / 2), IntSize(sw, sh), IntOffset(x.roundToInt(), y.roundToInt()), IntSize((x + w).roundToInt() - x.roundToInt() + 1, h.roundToInt()))
}
