package com.allthis.ios.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.PhotoEdit
import com.allthis.ios.data.PhotoProject
import com.allthis.ios.data.PhotoZone
import com.allthis.ios.data.ZoneKind
import com.allthis.ios.data.ZoneView
import com.allthis.ios.data.zoneNames
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Qué se ajusta de la zona elegida. */
internal enum class ZoneTool(val label: String, val get: (PhotoZone) -> Float, val set: PhotoZone.(Float) -> PhotoZone, val range: ClosedFloatingPointRange<Float> = -1f..1f) {
    LIGHT("Luz", { it.exposure }, { copy(exposure = it) }, -2f..2f), CONTRAST("Contraste", { it.contrast }, { copy(contrast = it) }), HIGHLIGHTS("Altas luces", { it.highlights }, { copy(highlights = it) }),
    SHADOWS("Sombras", { it.shadows }, { copy(shadows = it) }), COLOR("Saturación", { it.saturation }, { copy(saturation = it) }), WARMTH("Temperatura", { it.warmth }, { copy(warmth = it) })
}

internal fun PhotoEdit.with(n: Int, z: PhotoZone) = copy(zones = zones.mapIndexed { i, o -> if (i == n) z else o })

/** Ajustes solo en una parte de la foto. Lo que se hace con los dedos encima de ella también está aquí, con deslizadores. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ZonesPanel(p: PhotoProject, e: PhotoEdit, chosen: Int, onChoose: (Int) -> Unit, change: (PhotoEdit) -> Unit, commit: () -> Unit) {
    val view = remember(p.id, e.onlyShape()) { ZoneView(p.width, p.height, e.onlyShape()) }; val names = zoneNames(e.zones); val n = chosen.coerceAtMost(e.zones.lastIndex); val z = e.zones.getOrNull(n); val room = e.zones.size < PhotoZone.LIMIT
    fun put(l: List<PhotoZone>, at: Int) { change(e.copy(zones = l)); commit(); onChoose(at) }
    fun set(q: PhotoZone) = change(e.with(n, q.clamped()))
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        ZoneKind.entries.forEach { k -> SubtleButton(k.label, { put(e.zones + view.start(k), e.zones.size) }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Añadir ${k.label.lowercase()}" }.testTag("editor-zona-nueva-${k.name.lowercase()}"), icon = AllThisIcons.Add, enabled = room) }
    }
    if (!room) Text("Caben ${PhotoZone.LIMIT} zonas. Quita una para poner otra.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(horizontal = 24.dp).testTag("editor-zona-tope"))
    if (z == null) { Text("Aclara una cara, oscurece un cielo o cambia el color solo donde quieras.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(horizontal = 24.dp).testTag("editor-zona-vacio")); return }
    if (e.zones.size > 1) ToolChips(e.zones.indices.toList(), n, { names[it] }, { "editor-zona-$it" }, onChoose)
    Text("${names[n]}: arrástralo en la foto. Con dos dedos cambias su tamaño y lo giras.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(horizontal = 24.dp).testTag("editor-zona-elegida"))
    val oval = z.kind == ZoneKind.OVAL
    ZoneTool.entries.forEach { t -> val v = t.get(z)
        EditorSlider(t.label, v, t.range, signed((v * 100).roundToInt()), 0f, "editor-zona-${t.name.lowercase()}", { set(t.set(z, it)) }, commit, resetLabel = "Quitar ${t.label.lowercase()} de la zona")
    }
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        SubtleButton(if (!oval) "Cambiar de lado" else if (z.invert) "Actuar dentro" else "Actuar fuera", { set(z.copy(invert = !z.invert)); commit() }, Modifier.heightIn(min = 48.dp).testTag("editor-zona-invertir"), icon = AllThisIcons.Swap)
        SubtleButton("Duplicar", { put(e.zones + view.move(z, 0.08f, 0.08f), e.zones.size) }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Duplicar ${names[n]}" }.testTag("editor-zona-duplicar"), icon = AllThisIcons.Copy, enabled = room)
        SubtleButton("Quitar", { put(e.zones.filterIndexed { i, _ -> i != n }, maxOf(0, n - 1)) }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Quitar ${names[n]}" }.testTag("editor-zona-quitar"), icon = AllThisIcons.Delete)
    }
    // Lo mismo que con los dedos, para ir fino o con VoiceOver.
    // Los sitios y el giro, tal como se ven: con la foto girada o en espejo, la izquierda sigue siendo la izquierda.
    val (sx, sy) = view.seen(z); val turn = view.seenAngle(z)
    fun pct(v: Float) = "${(v * 100).roundToInt()} %"
    EditorSlider("Izquierda o derecha", sx, 0f..1f, pct(sx), 0.5f, "editor-zona-x", { set(view.place(z, it, sy)) }, commit, reset = null, step = 0.01f)
    EditorSlider("Arriba o abajo", sy, 0f..1f, pct(sy), 0.5f, "editor-zona-y", { set(view.place(z, sx, it)) }, commit, reset = null, step = 0.01f)
    EditorSlider(if (oval) "Ancho" else "Suavidad del paso", z.w, PhotoZone.MIN..PhotoZone.MAX, pct(z.w * 2), 0.25f, "editor-zona-ancho", { set(z.copy(w = it)) }, commit, reset = null, step = 0.01f)
    if (oval) EditorSlider("Alto", z.h, PhotoZone.MIN..PhotoZone.MAX, pct(z.h * 2), 0.25f, "editor-zona-alto", { set(z.copy(h = it)) }, commit, reset = null, step = 0.01f)
    if (oval) EditorSlider("Borde suave", z.soft, 0f..1f, pct(z.soft), 0.5f, "editor-zona-suave", { set(z.copy(soft = it)) }, commit, reset = null)
    EditorSlider("Giro", turn, -179f..180f, "${turn.roundToInt()}°".replace("-", "−"), 0f, "editor-zona-giro", { set(view.turn(z, it)) }, commit, resetLabel = "Quitar el giro de la zona", step = 1f)
}

/** Las zonas dibujadas encima de la foto. Un toque cerca del centro de otra la elige; arrastrar mueve la elegida. */
@Composable
internal fun ZonesOverlay(p: PhotoProject, e: PhotoEdit, chosen: Int, onChoose: (Int) -> Unit, now: () -> PhotoEdit, change: (PhotoEdit) -> Unit, commit: () -> Unit, modifier: Modifier) {
    val view = remember(p.id, e.onlyShape()) { ZoneView(p.width, p.height, e.onlyShape()) }; val n = chosen.coerceAtMost(e.zones.lastIndex)
    val see by rememberUpdatedState(view); val at by rememberUpdatedState(n); val choose by rememberUpdatedState(onChoose); val get by rememberUpdatedState(now); val put by rememberUpdatedState(change); val done by rememberUpdatedState(commit)
    // Si se deja la zona con el dedo aún puesto (otro grupo, «Antes», la pantalla girada), lo movido se guarda igual.
    DisposableEffect(p.id) { onDispose { done() } }
    Canvas(modifier.testTag("editor-zonas-dibujo").pointerInput(p.id) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false); val zones = get().zones; if (zones.isEmpty()) return@awaitEachGesture
            // El punto más cercano al dedo, si está a su alcance; la elegida gana si empatan.
            fun far(i: Int): Float { val (x, y) = see.toView(zones[i].x, zones[i].y); return hypot(x * size.width - down.position.x, y * size.height - down.position.y) }
            val near = zones.indices.filter { far(it) <= 28.dp.toPx() }.minByOrNull { far(it) - if (it == at) 1f else 0f }
            val i = near ?: at; if (i !in zones.indices) return@awaitEachGesture
            var moved = false; var gone = Offset.Zero
            do {
                val ev = awaitPointerEvent(); var pan = ev.calculatePan(); val zoom = ev.calculateZoom(); val turn = ev.calculateRotation(); gone += pan
                // Un dedo que tiembla no mueve nada: hasta que no avanza un poco es un toque. Lo avanzado hasta ahí no se pierde.
                if (!moved && (gone.getDistance() > viewConfiguration.touchSlop || ev.changes.count { it.pressed } > 1)) { moved = true; pan = gone; if (i != at) choose(i) }
                if (moved && (pan != Offset.Zero || zoom != 1f || turn != 0f)) {
                    val e0 = get(); val z = e0.zones.getOrNull(i) ?: break
                    put(e0.with(i, see.pinch(see.move(z, pan.x / size.width, pan.y / size.height), zoom, turn))); ev.changes.forEach { if (it.positionChanged()) it.consume() }
                }
            } while (ev.changes.any { it.pressed })
            if (moved) done() else if (i != at) choose(i)
        }
    }) {
        fun at(q: Pair<Float, Float>) = Offset(q.first * size.width, q.second * size.height)
        // Una línea clara sobre otra oscura: se ve en cualquier foto.
        clipRect { e.zones.forEachIndexed { i, z -> val on = i == n
            if (on) view.lines(z).forEachIndexed { k, l ->
                val path = Path().apply { l.forEachIndexed { j, q -> at(q).let { if (j == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } } }; val main = if (z.kind == ZoneKind.OVAL) k == 0 else k == 1
                drawPath(path, Color.Black.copy(alpha = 0.45f), style = Stroke((if (main) 4 else 3).dp.toPx())); drawPath(path, Color.White.copy(alpha = if (main) 0.95f else 0.6f), style = Stroke((if (main) 2 else 1).dp.toPx()))
            }
            val c = at(view.toView(z.x, z.y)); drawCircle(Color.Black.copy(alpha = 0.5f), (if (on) 10 else 8).dp.toPx(), c); drawCircle(Color.White, (if (on) 8 else 6).dp.toPx(), c); if (!on) drawCircle(Color.Black.copy(alpha = 0.6f), 4.dp.toPx(), c)
        } }
    }
}
