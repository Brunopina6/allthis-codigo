package com.allthis.ios.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FirstPage
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.VideoClip
import com.allthis.ios.data.VideoSound
import com.allthis.ios.data.VideoStrip
import com.allthis.ios.data.beatTimes
import com.allthis.ios.data.VideoTime
import com.allthis.ios.data.lanes
import com.allthis.ios.data.line
import com.allthis.ios.data.soundOf
import com.allthis.ios.data.stick
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

// Bloque 4c: los sonidos añadidos, bajo los trozos. Cada uno va por su cuenta y puede sonar a la vez que otros.

internal val SOUND_ROW = 44.dp
/** Lo que se toca de cada borde. */
private val GRIP = 22.dp
/** Desde el borde de la pantalla es el gesto de volver. */
private val EDGE = 30.dp

/** «Audio», o «Audio 2» si hay varios: siempre el mismo número aunque se mueva. */
internal fun VideoDesk.nameOf(m: VideoSound) = if (edit.sounds.size < 2) "Audio" else "Audio ${edit.sounds.indexOfFirst { it.id == m.id } + 1}"
internal fun VideoDesk.fileOf(m: VideoSound) = project.audio(m.file)?.name.orEmpty().ifEmpty { "Audio" }
/** Cuándo suena, para leerlo ([say] en voz alta). */
private fun VideoDesk.whenOf(m: VideoSound, say: (Long) -> String): String { val total = edit.duration; return if (m.start >= total) "empieza en ${say(m.start)}, cuando el vídeo ya ha acabado: no se oye" else "suena de ${say(m.start)} a ${say(m.shown(total))}" + if (m.loops) ", repitiéndose" else "" }
/** Qué se repite y hasta cuándo. */
internal fun VideoDesk.lapsOf(m: VideoSound) = "se repite cada ${VideoTime.text(m.to - m.from)}" + (if (m.start > 0) " desde ${VideoTime.text(m.start)}" else "") + if (m.end >= edit.duration) " hasta el final del vídeo." else " hasta ${VideoTime.text(m.end)}."

/** Algo que va en una fila bajo los trozos: se ve de [start] a [shown], y acabaría en [end] si el vídeo fuera más largo. [lap]: cada cuánto se repite, y por dónde va al empezar. [quiet]: ahí ya no hay vídeo. */
internal class TrackBar(val id: Int, val start: Long, val shown: Long, val end: Long, val name: String, val says: String, val quiet: Boolean = false, val lap: Pair<Long, Long>? = null, /** A cuánto suena en cada momento, si cambia, y sus puntos. */ val line: List<Pair<Long, Float>> = emptyList(), val dots: List<Pair<Long, Float>> = emptyList(), /** Sus marcas de ritmo entre dos momentos. */ val beats: ((Long, Long) -> List<Long>)? = null)
/** Unas filas y lo que se puede hacer en ellas. */
internal interface TrackKind {
    /** Como están ahora, también con el dedo puesto. */
    val bars: List<TrackBar>
    val lanes: Map<Int, Int>
    val picked: Int?
    /** Se está moviendo o recortando una, y no otra cosa. */
    val moving: Boolean
    fun pick(id: Int?)
    /** Tocada, no levantada para moverla: lleva el vídeo a donde se ve, también si ya era la elegida. */
    fun show(id: Int) {}
    fun move(id: Int, t: Long)
    fun trim(id: Int, left: Boolean, t: Long)
    fun stick(id: Int, t: Long, long: Long, mark: Long, near: Long): Long
    /** Lo que se lee sin que quepa el nombre. */ val icon: ImageVector
    val tag: String; val each: String
}

/** Los sonidos añadidos. */
internal class SoundTrack(private val desk: VideoDesk) : TrackKind {
    override val bars get() = desk.edit.sounds.mapIndexed { n, m -> val total = desk.edit.duration; val name = desk.fileOf(m).let { if (m.loops) "$it · se repite" else it }
        TrackBar(m.id, m.start, m.shown(total), m.end, if (desk.edit.sounds.size > 1) "${n + 1} · $name" else name, "${desk.nameOf(m)}: ${desk.fileOf(m)}, ${desk.whenOf(m, VideoTime::spoken)}" + (if (m.levels.isEmpty()) "" else if (m.levels.size == 1) ", con un punto de volumen" else ", con ${m.levels.size} puntos de volumen") + (if (m.loops) m.beats.count { it in m.from until m.to } else m.beatTimes(total).size).let { if (it == 0) "" else (if (it == 1) ", con una marca de ritmo" else ", con $it marcas de ritmo") + if (m.loops) " en cada vuelta" else "" }, m.start >= total, if (m.loops) m.to - m.from to m.skip else null,
            if (m.loops) emptyList() else m.levels.line(m.from, 1f, m.length(total)).map { (t, v) -> m.start + t to v }, if (m.loops) emptyList() else m.levels.map { m.start + it.at - m.from to it.v }.filter { it.first in m.start until m.start + m.length(total) }, if (m.beats.isEmpty()) null else { x, y -> m.beatTimes(total, x, y) }) }
    override val lanes get() = desk.project.edit.lanes()
    override val picked get() = desk.picked
    override val moving get() = desk.moving
    override fun pick(id: Int?) = desk.pick(id)
    override fun move(id: Int, t: Long) = desk.moveSound(t)
    override fun trim(id: Int, left: Boolean, t: Long) = desk.trimSound(left, t)
    override fun stick(id: Int, t: Long, long: Long, mark: Long, near: Long) = desk.edit.stick(id, t, long, mark, near)
    override val icon get() = Icons.Outlined.MusicNote
    override val tag get() = "video-pista-audio"; override val each get() = "video-audio"
}

@Composable
internal fun VideoSoundTracks(desk: VideoDesk, view: TimelineView, open: Boolean, most: Dp, canAdd: Boolean, onSound: () -> Unit, add: () -> Unit) {
    val track = remember(desk) { SoundTrack(desk) }
    if (desk.edit.sounds.isEmpty()) NoSound(desk, view, canAdd, add) else TrackRows(desk, view, track, open, most, onSound)
}

/**
 * Unas filas bajo los trozos. Cerradas ([open] falso) son una sola, y tocarla lleva a sus herramientas ([onOpen]). Abiertas, lo que va a la vez va en filas distintas, sin pasar de
 * [most]: tocar uno lo elige, sus bordes lo recortan y, manteniéndolo pulsado, se mueve. Arrastrar sin más mueve el vídeo, igual que en los trozos.
 */
@Composable
internal fun TrackRows(desk: VideoDesk, view: TimelineView, track: TrackKind, open: Boolean, most: Dp, onOpen: () -> Unit) {
    val d = LocalDensity.current; var width by remember { mutableStateOf(0) }; val left = remember { floatArrayOf(0f) }; val scroll = rememberScrollState(); val haptic = LocalHapticFeedback.current
    val opened by rememberUpdatedState(open); val go by rememberUpdatedState(onOpen)
    // Con el dedo puesto cada uno sigue en su fila; al soltar se colocan otra vez.
    val e = desk.project.edit; val lanes = remember(e, track) { track.lanes }; val rows = (lanes.values.maxOrNull() ?: 0) + 1; val now by rememberUpdatedState(lanes); val many by rememberUpdatedState(rows)
    fun k() = view.zoom * d.density / VideoTime.SECOND
    fun strip() = VideoStrip(desk.edit, desk.seen, width.toFloat(), k())
    val row = with(d) { SOUND_ROW.toPx() }; val inset = with(d) { 4.dp.toPx() }
    /** Arriba y abajo de la fila [n]. */
    fun band(n: Int): Pair<Float, Float> = if (opened || many == 1) n * row + inset to (n + 1) * row - inset else { val h = (row - 2 * inset) / many; inset + n * h to inset + (n + 1) * h - 1 }
    fun span(m: TrackBar) = strip().let { it.x(m.start) to it.x(m.shown) }
    LaunchedEffect(open, track.picked, lanes, most, scroll.maxValue) { val n = lanes[track.picked]; if (open && n != null) { val top = (n * row).roundToInt(); val page = with(d) { minOf(SOUND_ROW * rows, most).toPx() }.roundToInt(); if (top < scroll.value) scroll.scrollTo(top) else if (top + row > scroll.value + page) scroll.scrollTo((top + row).roundToInt() - page) } }

    val measure = rememberTextMeasurer(); val c = AllThisColors; val fixed = Density(d.density, d.fontScale.coerceAtMost(1.4f)); val text = MaterialTheme.typography.labelMedium.copy(color = c.Ink)
    Box(Modifier.fillMaxWidth().padding(top = 2.dp).height(if (open) minOf(SOUND_ROW * rows, most) else SOUND_ROW).clipToBounds().testTag(track.tag)) {
        Box(Modifier.fillMaxWidth().verticalScroll(scroll, enabled = open)) {
            Box(
                Modifier.fillMaxWidth().height(if (open) SOUND_ROW * rows else SOUND_ROW).onGloballyPositioned { left[0] = it.positionInRoot().x }.onSizeChanged { width = it.width }
                    .pointerInput(track) { awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false); val x = down.position.x; val y = down.position.y; val grip = GRIP.toPx(); val all = track.bars; val own = all.firstOrNull { it.id == track.picked }
                        val hit = all.firstOrNull { m -> val (a, b) = span(m); val (top, end) = band(now[m.id] ?: 0); x in a..b && y in top - inset..end + inset }
                        // Un borde del elegido, salvo encima de otro; por dentro, no más de un tercio: queda sitio para lo demás.
                        val side: Boolean? = if (!opened || own == null || now[own.id]?.let { y in it * row..(it + 1) * row } != true) null else span(own).let { (a, b) -> val inside = minOf(grip, (b - a) / 3)
                            val l = x in a - grip..a + inside; val r = x in b - inside..b + grip; if (hit != null && hit.id != own.id) null else if (l && r) abs(x - a) < abs(x - b) else if (l) true else if (r) false else null }
                        var lifted = false
                        val ch = if (opened && side == null && hit != null) withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) { decide(down) } ?: down.also { lifted = true } else decide(down)
                        if (!lifted && !ch.pressed) {
                            if (!ch.isConsumed) { ch.consume(); if (opened) { track.pick(hit?.id); hit?.let { track.show(it.id) } } else { (hit ?: all.singleOrNull())?.let { track.pick(it.id); track.show(it.id) }; go() } }
                            return@awaitEachGesture
                        }
                        // En vertical mandan las filas.
                        if (!lifted && (ch.isConsumed || abs(ch.position.y - y) > abs(ch.position.x - x))) return@awaitEachGesture
                        if (left[0] + x < EDGE.toPx()) return@awaitEachGesture
                        // Parado desde que se levanta: si no, la fila seguiría corriendo bajo el dedo.
                        if (lifted) { desk.pause(); track.pick(hit!!.id); haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
                        val m = if (lifted) hit else if (side != null) own else null; var at = desk.at.toDouble(); val near = (8.dp.toPx() / k()).toLong(); val mark = desk.at; var mine = false
                        ch.consume(); var past = ch.position.x
                        drag(down.id) { p ->
                            val dx = p.position.x - past; past = p.position.x; if (dx == 0f) return@drag true
                            if (m == null) { at = (at - dx / k().toDouble()).coerceIn(0.0, desk.edit.duration.toDouble()); desk.seek(at.toLong()); return@drag true }
                            // Otro mando, con otro dedo, ha acabado este gesto.
                            if (mine && !track.moving || track.picked != m.id) return@drag false
                            val moved = ((p.position.x - x) / k().toDouble()).toLong(); val total = desk.edit.duration
                            fun fit(t: Long, long: Long) = track.stick(m.id, t, long, mark, near).let { s -> if (s != t) s else (t.toDouble() / desk.frame).roundToLong() * desk.frame }
                            if (side == null) track.move(m.id, fit(m.start + moved, if (m.end > total) 0 else m.end - m.start)) else { val t = fit((if (side) m.start else m.shown) + moved, 0)
                                // Lo que se sale del vídeo no se ve: hacia fuera no hay nada que cortar.
                                track.trim(m.id, side, if (!side && m.end > total && t >= total) m.end else t) }
                            mine = true; true
                        }
                        if (m == null) desk.rest() else if (mine && track.moving) desk.settle()
                    } }
                    .drawBehind {
                        val half = size.width / 2; val note = 48.dp.toPx()
                        for (m in track.bars) {
                            val (a, b) = span(m); if (b < 0 || a > size.width) continue; val (top, end) = band(lanes[m.id] ?: 0); val on = open && m.id == track.picked; val quiet = m.quiet; val r = CornerRadius(minOf(6.dp.toPx(), (end - top) / 3))
                            val at = Offset(a, top); val box = Size(max(1f, b - a), end - top)
                            drawRoundRect(if (quiet) c.Surface else AllEditLook.mix(c.SurfaceSubtle, c.Sage, if (on) 0.5f else 0.34f), at, box, r)
                            if (quiet || rows > 1) drawRoundRect(if (quiet) c.InkMuted else c.SurfaceSubtle, at, box, r, style = Stroke(1.dp.toPx()))
                            // Dónde vuelve a empezar, sin tachar el nombre. Muy juntas no se distinguen.
                            if (m.lap != null && !quiet && m.lap.first * k() > 6.dp.toPx()) { val lap = m.lap.first * k(); var x = a + lap - m.lap.second * k(); while (x < min(b, size.width)) { if (x > 0) { val tall = (end - top) * 0.24f; drawLine(c.Sage, Offset(x, top), Offset(x, top + tall), 2.dp.toPx()); drawLine(c.Sage, Offset(x, end - tall), Offset(x, end), 2.dp.toPx()) }; x += lap } }
                            if (open || rows == 1) {
                                // El nombre, detrás de la marca si cabe: que no lo parta.
                                val pad = if (on) 14.dp.toPx() else 8.dp.toPx(); val right = minOf(b - (if (on) pad else 0f), size.width); val from = max(a + pad, max(a, half).takeIf { right - it > 90.dp.toPx() }?.plus(8.dp.toPx()) ?: (max(a, if (rows == 1) note else 0f) + pad)); val room = (right - from).toInt()
                                val name = m.name
                                if (room > 24.dp.toPx()) { val t = measure.measure(name, text, TextOverflow.Ellipsis, softWrap = false, maxLines = 1, constraints = Constraints(maxWidth = room), density = fixed); clipRect(from, top, from + room, end) { drawText(t, topLeft = Offset(from, (top + end - t.size.height) / 2)) } }
                            }
                            // Las marcas de ritmo, abajo, sin tapar el nombre.
                            if (!quiet && m.beats != null) { val s = strip(); var past = -9f; for (t in m.beats.invoke(s.time(0f), s.time(size.width))) { val x = s.x(t); if (x - past < 3.dp.toPx()) continue; past = x; val tall = (end - top) * 0.28f; drawLine(c.Ink, Offset(x, end - tall), Offset(x, end), 2.dp.toPx()) } }
                            // La línea del volumen, por encima del nombre.
                            if (m.line.isNotEmpty() && !quiet) { val low = end - 5.dp.toPx(); val tall = end - top - 10.dp.toPx(); fun spot(q: Pair<Long, Float>) = Offset(strip().x(q.first), low - tall * q.second)
                                m.line.zipWithNext { p, q -> drawLine(c.Ink.copy(alpha = 0.6f), spot(p), spot(q), 1.5.dp.toPx()) }; if (open || rows == 1) m.dots.forEach { drawCircle(c.Surface, 4.5.dp.toPx(), spot(it)); drawCircle(c.Ink, 3.dp.toPx(), spot(it)) } }
                            if (on) {
                                drawRoundRect(c.Sage, at, box, r, style = Stroke(2.dp.toPx())); val bar = 10.dp.toPx()
                                for (first in listOf(true, false)) { val x = if (first) a - bar + minOf(bar, (b - a) / 4) else b - minOf(bar, (b - a) / 4)
                                    drawRoundRect(c.Sage, Offset(x, top), Size(bar, end - top), CornerRadius(4.dp.toPx())); drawLine(c.Surface, Offset(x + bar / 2, top + (end - top) * 0.32f), Offset(x + bar / 2, top + (end - top) * 0.68f), 2.dp.toPx(), StrokeCap.Round) }
                            }
                        }
                        // La misma marca que arriba, sin cortarse.
                        if (desk.trim == null) playhead(c.Sage, half, 0f, size.height)
                    },
            ) {
                // Lo que lee VoiceOver, en el sitio de cada uno; los dedos van a la fila entera.
                for (m in track.bars) Box(
                    Modifier.layout { box, _ -> val (a, b) = span(m); val x = a.coerceIn(0f, (width - row).coerceAtLeast(0f)); val w = (b.coerceIn(0f, width.toFloat()) - x).coerceAtLeast(row); val (top, end) = if (opened) (lanes[m.id] ?: 0) * row to ((lanes[m.id] ?: 0) + 1) * row else band(lanes[m.id] ?: 0)
                        val p = box.measure(Constraints.fixed(w.roundToInt(), (end - top).roundToInt().coerceAtLeast(1))); layout(0, 0) { p.place(x.roundToInt(), top.roundToInt()) } }
                        .semantics { contentDescription = m.says; role = Role.Button; selected = open && track.picked == m.id; onClick(if (open) "Elegir" else "Ver sus opciones") { track.pick(m.id); track.show(m.id); if (!open) onOpen(); true } }.testTag("${track.each}-${m.id}"),
                )
            }
        }
        if (rows == 1) Note(true, track.icon)
    }
}

/** Hasta que se sabe qué quiere el dedo: se levanta, se mueve o se lo queda otro. */
private suspend fun AwaitPointerEventScope.decide(down: PointerInputChange): PointerInputChange { while (true) {
    val ch = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: continue
    if (!ch.pressed || ch.isConsumed || (ch.position - down.position).getDistance() > viewConfiguration.touchSlop) return ch
} }
/** Sigue al dedo [id] hasta que se levanta o [each] dice que no. */
private suspend fun AwaitPointerEventScope.drag(id: PointerId, each: (PointerInputChange) -> Boolean) { while (true) {
    val ev = awaitPointerEvent(); val ch = ev.changes.firstOrNull { it.id == id } ?: return; if (!ch.pressed) { ch.consume(); return }
    if (!each(ch)) return; ev.changes.forEach { it.consume() }
} }

@Composable
private fun Note(on: Boolean, icon: ImageVector = Icons.Outlined.MusicNote) = Box(Modifier.height(SOUND_ROW), contentAlignment = Alignment.CenterStart) { Box(Modifier.padding(start = 10.dp).size(36.dp).clip(RoundedCornerShape(8.dp)).background(AllThisColors.Surface), contentAlignment = Alignment.Center) { Icon(icon, null, tint = if (on) AllThisColors.Ink else AllThisColors.InkMuted, modifier = Modifier.size(20.dp)) } }

/** Sin ninguno todavía: la fila entera lo añade, y arrastrar mueve el vídeo como en las demás. */
@Composable
private fun NoSound(desk: VideoDesk, view: TimelineView, canAdd: Boolean, add: () -> Unit) {
    val d = LocalDensity.current; val on = desk.edit.clips.isNotEmpty() && canAdd; val c = AllThisColors; val measure = rememberTextMeasurer(); val fixed = Density(d.density, d.fontScale.coerceAtMost(1.4f)); val text = MaterialTheme.typography.labelMedium.copy(color = c.InkSoft); val left = remember { floatArrayOf(0f) }
    Box(Modifier.fillMaxWidth().padding(top = 2.dp).height(SOUND_ROW).onGloballyPositioned { left[0] = it.positionInRoot().x }.pressable(on, onClick = add).pointerInput(desk) { awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false); if (left[0] + down.position.x < EDGE.toPx()) return@awaitEachGesture; var at = 0.0
        fun move(dx: Float) { at = (at - dx / (view.zoom * density / VideoTime.SECOND).toDouble()).coerceIn(0.0, desk.edit.duration.toDouble()); desk.seek(at.toLong()) }
        val first = awaitHorizontalTouchSlopOrCancellation(down.id) { ch, over -> ch.consume(); at = desk.at.toDouble(); move(over) } ?: return@awaitEachGesture
        horizontalDrag(first.id) { ch -> val dx = ch.positionChange().x; ch.consume(); move(dx) }; desk.rest()
    } }.semantics { contentDescription = "Añadir audio"; role = Role.Button; if (!on) stateDescription = "No disponible" }.testTag("video-pista-audio").drawBehind {
        val s = VideoStrip(desk.edit, desk.seen, size.width, view.zoom * density / VideoTime.SECOND); val y = 4.dp.toPx(); val a = s.x(0L); val b = s.x(desk.edit.duration); val h = size.height - 2 * y
        if (b > a) { drawRoundRect(c.Surface, Offset(a, y), Size(b - a, h), CornerRadius(6.dp.toPx()))
            val right = minOf(b, size.width); val from = max(a, size.width / 2).takeIf { right - it > 90.dp.toPx() }?.plus(8.dp.toPx()) ?: (max(a, 48.dp.toPx()) + 8.dp.toPx()); val room = (right - from).toInt()
            if (room > 24.dp.toPx()) { val t = measure.measure("+ Añadir audio", text, TextOverflow.Ellipsis, softWrap = false, maxLines = 1, constraints = Constraints(maxWidth = room), density = fixed); clipRect(from, 0f, from + room, size.height) { drawText(t, topLeft = Offset(from, (size.height - t.size.height) / 2)) } } }
        if (desk.trim == null) playhead(c.Sage, size.width / 2, 0f, size.height)
    }) { Note(on) }
}

/** Cuándo empieza y qué parte suena: lo mismo que moverlo y recortarlo con el dedo, por fotogramas y sin necesitar puntería. */
@Composable
internal fun SoundPlacePanel(desk: VideoDesk) {
    val m = desk.sound ?: return Aside("Elige un audio en su fila para moverlo o recortarlo.", "sitio-sin-audio"); val long = desk.project.audio(m.file)?.duration ?: return
    val total = desk.edit.duration; val latest = max(1, total - VideoClip.LEAST).toFloat(); val f = desk.frame; fun snap(v: Float) = (v / f.toDouble()).roundToLong() * f
    EditorSlider("Empieza en", m.start.toFloat().coerceAtMost(latest), 0f..latest, VideoTime.text(m.start), 0f, "sitio-empieza", { desk.moveSound(snap(it)) }, desk::settle, reset = "Al principio", resetLabel = "Que empiece con el vídeo", step = f.toFloat())
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SubtleButton("Traer a la marca", { desk.moveSound(desk.at); desk.settle() }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Que empiece donde va el vídeo" }.testTag("sitio-marca"), icon = Icons.Outlined.FirstPage, enabled = m.start != desk.at)
    }
    if (m.loops) {
        val stop = m.shown(total); val lap = VideoSound.LAP; val first = (m.start + VideoClip.LEAST).coerceAtMost(total - 1)
        if (m.start < total) EditorSlider("Deja de sonar en", stop.toFloat().coerceIn(first.toFloat(), total.toFloat()), first.toFloat()..total.toFloat(), VideoTime.text(stop), total.toFloat(), "sitio-hasta", { desk.trimSound(false, if (it >= total.toFloat()) total else snap(it)) }, desk::settle, reset = "Al final", resetLabel = "Que se repita hasta el final del vídeo", step = f.toFloat())
        val far = (m.to - lap).coerceAtLeast(1).toFloat(); val near = (m.from + lap).coerceAtMost(long - 1).toFloat()
        EditorSlider("Principio de lo que se repite", m.from.toFloat().coerceIn(0f, far), 0f..far, VideoTime.text(m.from), 0f, "sitio-vuelta-principio", { desk.lapSound(true, snap(it)) }, desk::settle, reset = null, step = f.toFloat())
        EditorSlider("Final de lo que se repite", m.to.toFloat().coerceIn(near, long.toFloat()), near..long.toFloat(), VideoTime.text(m.to), long.toFloat(), "sitio-vuelta-final", { desk.lapSound(false, if (it >= long.toFloat()) long else snap(it)) }, desk::settle, reset = "Todo", resetLabel = "Hasta el final del audio", step = f.toFloat())
        return Aside("${desk.nameOf(m)}: ${desk.lapsOf(m)}", "sitio-cuando")
    }
    // Lo que se quita del principio lo deja callado: lo demás sigue sonando cuando sonaba.
    val low = max(0, m.from - m.start).toFloat(); val top = max(low + 1, (m.to - VideoClip.LEAST).toFloat())
    EditorSlider("Principio del audio", m.from.toFloat().coerceIn(low, top), low..top, VideoTime.text(m.from), low, "sitio-principio", { desk.trimSound(true, m.start + snap(it) - m.from) }, desk::settle, reset = null, step = f.toFloat())
    val least = minOf(m.from + VideoClip.LEAST, long - 1).toFloat()
    EditorSlider("Final del audio", m.to.toFloat().coerceIn(least, long.toFloat()), least..long.toFloat(), VideoTime.text(m.to), long.toFloat(), "sitio-final", { desk.trimSound(false, m.start + (if (it >= long.toFloat()) long else snap(it)) - m.from) }, desk::settle, reset = "Todo", resetLabel = "Hasta el final del audio", step = f.toFloat())
    Aside("${desk.nameOf(m)}: ${desk.whenOf(m, VideoTime::text)}.", "sitio-cuando")
}
