package com.allthis.ios.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.LocalBackOverrides
import com.allthis.ios.data.BackSpot
import com.allthis.ios.data.PhotoEdit
import com.allthis.ios.data.behind
import com.allthis.ios.data.PhotoFinder
import com.allthis.ios.data.PhotoProject
import com.allthis.ios.data.PhotoZone
import com.allthis.ios.data.StrokeMaker
import com.allthis.ios.data.ZoneKind
import com.allthis.ios.data.ZoneStroke
import com.allthis.ios.data.ZoneView
import com.allthis.ios.data.zoneNames
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Qué se ajusta de la zona elegida. */
internal enum class ZoneTool(val label: String, val get: (PhotoZone) -> Float, val set: PhotoZone.(Float) -> PhotoZone, val range: ClosedFloatingPointRange<Float> = -1f..1f) {
    LIGHT("Luz", { it.exposure }, { copy(exposure = it) }, -2f..2f), CONTRAST("Contraste", { it.contrast }, { copy(contrast = it) }), HIGHLIGHTS("Altas luces", { it.highlights }, { copy(highlights = it) }),
    SHADOWS("Sombras", { it.shadows }, { copy(shadows = it) }), COLOR("Saturación", { it.saturation }, { copy(saturation = it) }), WARMTH("Temperatura", { it.warmth }, { copy(warmth = it) }),
    BLUR("Desenfoque", { it.blur }, { copy(blur = it) }, 0f..1f)
}

/** Con qué se pinta. [size]: null, el que va bien con lo que se ve. [move]: el dedo no pinta, coloca la foto puesta en la zona. [hands]: se pinta con mandos en [at], un punto de la foto. */
internal data class BrushView(val size: Float? = null, val soft: Float = 0.5f, val erase: Boolean = false, val move: Boolean = false, val hands: Boolean = false, val at: Pair<Float, Float> = 0.5f to 0.5f) {
    fun moves(z: PhotoZone?) = move && z?.photo != null && z.acts
}
private enum class Pen(val label: String, val tag: String) { PAINT("Pintar", "editor-pincel-pintar"), ERASE("Borrar", "editor-pincel-borrar"), MOVE("Mover la foto", "editor-pincel-mover") }

/** Buscar el sujeto o las personas: [kind] mientras se busca; [error], por qué no se ha podido, y [last], para reintentar. */
internal class FindUi {
    var kind by mutableStateOf<ZoneKind?>(null); var error by mutableStateOf<String?>(null); var last by mutableStateOf(ZoneKind.SUBJECT)
    /** Elegir entre los objetos encontrados. */
    val things = ThingsUi()
    fun start(k: ZoneKind) { last = k; error = null; kind = k }
    fun stop() { kind = null; error = null; things.stop() }
}

private const val WHITE = 0xFFFFFFFFL

/** Cabe otro trazo y, para borrar, hay algo que quitar. */
private fun PhotoZone.takes(erase: Boolean) = strokes.size < ZoneStroke.LIMIT && !(erase && strokes.isEmpty() && !kind.found)

internal fun PhotoEdit.with(n: Int, z: PhotoZone) = copy(zones = zones.mapIndexed { i, o -> if (i == n) z else o })

/** Ajustes solo en una parte de la foto. Lo que se hace con los dedos encima de ella también está aquí, con deslizadores. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ZonesPanel(p: PhotoProject, e: PhotoEdit, chosen: Int, onChoose: (Int) -> Unit, brush: BrushView, onBrush: (BrushView) -> Unit, find: FindUi, onPhoto: (BackSpot) -> Unit, change: (PhotoEdit) -> Unit, commit: () -> Unit) {
    val view = remember(p.id, e.onlyShape()) { ZoneView(p.width, p.height, e.onlyShape()) }; val names = zoneNames(e.zones); val n = chosen.coerceAtMost(e.zones.lastIndex); val z = e.zones.getOrNull(n); val room = e.zones.size < PhotoZone.LIMIT; val swapped = e.cover >= 0
    fun put(l: List<PhotoZone>, at: Int) { change(e.copy(zones = l)); commit(); onChoose(at) }
    fun set(q: PhotoZone) = change(e.with(n, q.clamped()))
    // Mientras se eligen objetos, solo eso.
    if (find.things.picking) { ThingsPanel(e, find.things, room); return }
    // En una línea que se desliza: con letra grande, en varias, los mandos quedaban fuera de la vista.
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        // Lo que se encuentra solo va delante, y solo donde el sistema sabe hacerlo.
        ZoneKind.entries.filter { !it.found || PhotoFinder.available }.sortedByDescending { it.found }.forEach { k -> SubtleButton(k.label, {
            // Ya encontrado en esta foto: es lo mismo, no se vuelve a buscar.
            val had = e.zones.firstOrNull { it.kind == k && it.area?.readable == true }?.area
            if (k == ZoneKind.OBJECT) { find.stop(); find.last = k; find.things.found?.let(find.things::begin) ?: find.start(k) }
            else if (k.found && had == null) find.start(k) else { find.stop(); put(e.zones + view.start(k).copy(area = had), e.zones.size); if (k.painted) onBrush(brush.copy(erase = false, move = false)) }
        }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Añadir ${k.label.lowercase()}" }.testTag("editor-zona-nueva-${k.name.lowercase()}"), icon = AllThisIcons.Add, enabled = room && find.kind == null && !(k.found && swapped)) }
    }
    if (swapped) Text("Has puesto otra foto en lugar de la tuya." + (if (e.cover > 0) " Las zonas de antes quedan debajo y no se notan." else "") + (if (PhotoFinder.available) " Buscar personas u objetos solo funciona con la tuya." else ""), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(horizontal = 24.dp).testTag("editor-zona-otra-foto"))
    // Con letra grande, «Cancelar» baja a otra línea en vez de partir las palabras.
    find.kind?.let { k -> FlowRow(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(20.dp), color = AllThisColors.Sage, strokeWidth = 2.dp)
        Text(if (k == ZoneKind.PERSON) "Buscando personas…" else if (k == ZoneKind.OBJECT) "Buscando objetos…" else "Buscando el sujeto…", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("editor-zona-buscando"))
        SubtleButton("Cancelar", find::stop, Modifier.heightIn(min = 48.dp).testTag("editor-zona-buscar-cancelar"))
    } }
    find.error?.let { Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp)) {
        Text(it, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("editor-zona-buscar-error"))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) { SubtleButton("Reintentar", { find.start(find.last) }, Modifier.heightIn(min = 48.dp).testTag("editor-zona-buscar-reintentar"), enabled = room && !swapped); SubtleButton("Cerrar", find::stop, Modifier.heightIn(min = 48.dp).testTag("editor-zona-buscar-cerrar")) }
    } }
    val bringing = backStatus(p.id)
    if (!room) Text("Caben ${PhotoZone.LIMIT} zonas. Quita una para poner otra.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(horizontal = 24.dp).testTag("editor-zona-tope"))
    if (z == null) { Text("Aclara una cara, oscurece un cielo o cambia el color solo donde quieras.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(horizontal = 24.dp).testTag("editor-zona-vacio")); return }
    if (e.zones.size > 1) ToolChips(e.zones.indices.toList(), n, { names[it] }, { "editor-zona-$it" }, onChoose)
    // Tapada por la foto nueva: cambiarla no se notaría, o pondría encima la forma de lo que había en la de antes.
    if (n < e.cover) {
        Text("${names[n]} está debajo de la foto nueva y no se nota. Volverá a verse si quitas esa foto.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(horizontal = 24.dp).testTag("editor-zona-tapada"))
        SubtleButton("Quitar", { put(e.zones.filterIndexed { i, _ -> i != n }, maxOf(0, n - 1)) }, Modifier.heightIn(min = 48.dp).padding(horizontal = 12.dp).semantics { contentDescription = "Quitar ${names[n]}" }.testTag("editor-zona-quitar"), icon = AllThisIcons.Delete); return
    }
    val paints = z.kind.painted
    if (paints) {
        ToolChips(Pen.entries.filter { it != Pen.MOVE || z.photo != null && z.acts }, if (brush.moves(z)) Pen.MOVE else if (brush.erase) Pen.ERASE else Pen.PAINT, { it.label }, { it.tag }, { onBrush(brush.copy(erase = it == Pen.ERASE, move = it == Pen.MOVE)) })
        val size = brush.size ?: view.brush(); if (!brush.moves(z)) {
        EditorSlider("Tamaño del pincel", size, ZoneStroke.THIN..ZoneStroke.MAX, "${(size * 200).roundToInt()} %", size, "editor-pincel-tamano", { onBrush(brush.copy(size = it)) }, {}, reset = null)
        EditorSlider("Borde del pincel", brush.soft, 0f..1f, "${(brush.soft * 100).roundToInt()} %", 0.5f, "editor-pincel-suave", { onBrush(brush.copy(soft = it)) }, {}, reset = null)
        }
    }
    Text(if (brush.moves(z) && paints) "Arrastra la foto puesta para colocarla. Con dos dedos cambias su tamaño."
        else if (!paints) "${names[n]}: arrástralo en la foto. Con dos dedos cambias su tamaño y lo giras."
        else if (z.kind.found && z.area?.readable != true) "No se puede leer esta selección. Quítala y vuelve a buscarla."
        else if (z.kind.found && z.strokes.size >= ZoneStroke.LIMIT) "${names[n]}: no caben más trazos, tampoco para borrar. Deshaz alguno, o quítala y vuelve a buscarla."
        else if (z.strokes.size >= ZoneStroke.LIMIT) { if (brush.erase || !room) "Este pincel está lleno: no caben más trazos, tampoco para borrar. Deshaz alguno o quita el pincel." else "Este pincel está lleno. Añade otro para seguir." }
        else if (z.clears && (z.kind.found || z.strokes.isNotEmpty())) "${names[n]}: " + if (!z.invert) "se quita de la foto. Pinta para quitar más, o elige Borrar para recuperarla." else if (z.kind.found) "se quita el fondo. Pinta para recuperar foto, o elige Borrar para quitar más." else "solo queda lo pintado. Pinta para recuperar más, o elige Borrar para quitarlo."
        else if (z.clears && z.invert && !brush.erase) "${names[n]}: no queda nada a la vista. Pinta lo que quieras conservar."
        else if (z.ground) (if (brush.erase) "Borra lo pintado para que vuelva a verse la foto nueva." else "Pinta para recuperar tu foto donde quieras.")
        else if (z.photo != null && z.kind.found) "${names[n]}: " + if (z.invert) "se ve otra foto en el fondo. Pinta para recuperar la tuya, o elige Borrar para que se vea más de la otra." else "se ve otra foto en su sitio. Pinta para que se vea más, o elige Borrar para recuperar la tuya."
        else if (z.kind.found && z.changes) "${names[n]}: " + if (z.invert) "actúa en el fondo. Pinta para quitar el efecto, o elige Borrar para ponerlo." else "pinta en la foto lo que falte, o elige Borrar para quitar lo que sobre."
        else if (z.strokes.isEmpty() && !z.kind.found) { if (brush.erase) "${names[n]}: aún no hay nada que borrar. Elige Pintar." else if (brush.hands) "${names[n]}: lleva el círculo a su sitio con los mandos y toca «Pintar aquí»." else "${names[n]}: pinta en la foto con el dedo." }
        else if (!z.acts) (if (z.kind.found) "Mueve un mando para que se note la selección." else "Mueve un mando para que se note lo pintado.") else if (z.invert) "${names[n]}: actúa fuera de lo pintado. Pinta para quitar el efecto, o elige Borrar para devolverlo." else "${names[n]}: sigue pintando, o elige Borrar para quitar.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(horizontal = 24.dp).semantics { liveRegion = LiveRegionMode.Polite }.testTag("editor-zona-elegida"))
    val oval = z.kind == ZoneKind.OVAL
    // Lo más pedido, en un toque. Si la zona ya tiene ajustes propios se respetan: el fondo va en otra.
    if (z.kind.found && z.area?.readable == true && !z.invert) FlowRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        fun behind(f: PhotoZone.() -> PhotoZone) { e.behind(n) { f().clamped() }?.let { (q, at) -> put(q.zones, at) } }
        val can = e.behind(n) { this }.let { it != null && (it.first.zones.size <= e.zones.size || find.kind == null) }
        SubtleButton("Desenfocar el fondo", { behind { copy(fill = null, photo = null, blur = if (blur > 0f) blur else 0.5f) } }, Modifier.heightIn(min = 48.dp).testTag("editor-zona-fondo-desenfocar"), enabled = can)
        SubtleButton("Quitar el fondo", {
            // Si esta quitaba el sujeto, pasa a quitar el fondo: con las dos no quedaría nada.
            val back = e.zones.indexOfLast { it.invert && it.kind == z.kind && it.area == z.area }
            if (z.clears) put(e.with(n, z.copy(invert = true)).zones.filterIndexed { i, _ -> i != back }, if (back in 0 until n) n - 1 else n) else behind { copy(photo = null, fill = PhotoZone.CLEAR) }
        }, Modifier.heightIn(min = 48.dp).testTag("editor-zona-fondo-quitar"), enabled = can || z.clears)
        SubtleButton("Fondo de un color", { behind { copy(photo = null, fill = fill.takeUnless { clears } ?: WHITE) } }, Modifier.heightIn(min = 48.dp).testTag("editor-zona-fondo-color"), enabled = can)
        SubtleButton("Otra foto de fondo", { onPhoto(BackSpot(e, n, behind = true)) }, Modifier.heightIn(min = 48.dp).testTag("editor-zona-fondo-foto"), enabled = can && !bringing)
    }
    z.photo?.let { BackPlace(it, view.ratio, bringing, { f -> set(z.copy(photo = f)) }, commit, { onPhoto(BackSpot(e, n, behind = false)) }) { if (z.covers) put(e.zones.filterIndexed { i, _ -> i != n }, maxOf(0, n - 1)) else { set(z.copy(photo = null)); commit() } } }
    if (z.fill != null) Swatches(z.fill.takeUnless { z.clears }, true, emptyList(), "editor-zona-relleno", inDesign = false) { c -> set(z.copy(fill = c ?: PhotoZone.CLEAR)); commit() }
    // Con un color liso, los demás mandos no harían nada.
    // En un fondo, lo primero es desenfocarlo. El orden no depende del valor: el mando no se mueve de sitio al arrastrarlo.
    else ZoneTool.entries.sortedByDescending { it == ZoneTool.BLUR && z.kind.found && z.invert }.forEach { t -> val v = t.get(z)
        EditorSlider(t.label, v, t.range, if (t.range.start == 0f) "${(v * 100).roundToInt()} %" else signed((v * 100).roundToInt()), 0f, "editor-zona-${t.name.lowercase()}", { set(t.set(z, it)) }, commit, resetLabel = "Quitar ${t.label.lowercase()} de la zona")
    }
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (!z.covers) SubtleButton(if (z.kind == ZoneKind.FADE) "Cambiar de lado" else if (z.invert) "Actuar dentro" else if (z.kind.found) "Actuar en el fondo" else "Actuar fuera", { set(z.copy(invert = !z.invert)); commit() }, Modifier.heightIn(min = 48.dp).testTag("editor-zona-invertir"), icon = AllThisIcons.Swap)
        SubtleButton(if (z.fill == null) "Rellenar con un color" else if (z.clears) "Volver a mostrar" else "Quitar el color", { set(z.copy(photo = null, fill = if (z.fill == null) WHITE else null)); commit() }, Modifier.heightIn(min = 48.dp).testTag("editor-zona-rellenar"))
        if (z.photo == null) SubtleButton("Poner otra foto", { onPhoto(BackSpot(e, n, behind = false)) }, Modifier.heightIn(min = 48.dp).testTag("editor-zona-foto"), enabled = !bringing)
        SubtleButton("Duplicar", { put(e.zones + view.move(z, 0.08f, 0.08f), e.zones.size) }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Duplicar ${names[n]}" }.testTag("editor-zona-duplicar"), icon = AllThisIcons.Copy, enabled = room && find.kind == null)
        SubtleButton("Quitar", { put(e.zones.filterIndexed { i, _ -> i != n }, maxOf(0, n - 1)) }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Quitar ${names[n]}" }.testTag("editor-zona-quitar"), icon = AllThisIcons.Delete)
    }
    // Lo mismo que con los dedos, para ir fino o con VoiceOver.
    if (paints) { if (brush.moves(z)) return
        val (bx, by) = view.seenAt(brush.at)
        fun spot(a: Float, b: Float) = view.toPhoto(a, b).let { (u, v) -> u.coerceIn(0f, 1f) to v.coerceIn(0f, 1f) }
        BrushHands(brush.hands, bx, by, brush.erase, "editor-pincel", z.takes(brush.erase), { onBrush(brush.copy(hands = it, at = if (it) spot(0.5f, 0.5f) else brush.at)) }, { a, b -> onBrush(brush.copy(at = spot(a, b))) }) {
            // Donde se ve el círculo, aunque después se haya recortado la foto.
            val (u, v) = spot(bx, by); set(z.copy(strokes = z.strokes + ZoneStroke(ZoneStroke.at(u, v), brush.size ?: view.brush(), brush.soft, brush.erase).clamped())); commit() }
        return
    }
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
internal fun ZonesOverlay(p: PhotoProject, e: PhotoEdit, chosen: Int, onChoose: (Int) -> Unit, brush: BrushView, now: () -> PhotoEdit, change: (PhotoEdit) -> Unit, commit: () -> Unit, modifier: Modifier) {
    val view = remember(p.id, e.onlyShape()) { ZoneView(p.width, p.height, e.onlyShape()) }; val n = chosen.coerceAtMost(e.zones.lastIndex)
    val see by rememberUpdatedState(view); val at by rememberUpdatedState(n); val choose by rememberUpdatedState(onChoose); val get by rememberUpdatedState(now); val put by rememberUpdatedState(change); val done by rememberUpdatedState(commit); val pen by rememberUpdatedState(brush)
    val back = LocalBackOverrides.current
    /** Dónde está el dedo mientras se pinta. */
    var finger by remember(p.id) { mutableStateOf<Offset?>(null) }
    // Si se deja la zona con el dedo aún puesto (otro grupo, «Antes», la pantalla girada), lo movido se guarda igual.
    DisposableEffect(p.id) { onDispose { done() } }
    Canvas(modifier.testTag("editor-zonas-dibujo").pointerInput(p.id) {
        awaitEachGesture { try {
            val down = awaitFirstDown(requireUnconsumed = false); val zones = get().zones; if (zones.isEmpty() || at < get().cover) return@awaitEachGesture
            if (zones.getOrNull(at)?.kind?.painted == true) {
                // Colocar la foto puesta: un dedo la mueve y dos cambian su tamaño.
                if (pen.moves(zones[at])) {
                    val n0 = at; var far = false; var gone = Offset.Zero; down.consume()
                    do {
                        val ev = awaitPointerEvent(); var pan = ev.calculatePan(); val zoom = ev.calculateZoom(); gone += pan; if (n0 != at || !pen.moves(get().zones.getOrNull(n0))) break
                        if (!far && (gone.getDistance() > viewConfiguration.touchSlop || ev.changes.count { it.pressed } > 1)) { far = true; back.busy = true; pan = gone }
                        if (far && (pan != Offset.Zero || zoom != 1f)) { val e0 = get(); val z = e0.zones[n0]; put(e0.with(n0, z.copy(photo = z.photo!!.moved(pan.x / size.width, pan.y / size.height, zoom, see.ratio)))); ev.changes.forEach { if (it.positionChanged()) it.consume() } }
                    } while (ev.changes.any { it.pressed })
                    if (far) done()
                    return@awaitEachGesture
                }
                // Pinta el primer dedo; los demás no cuentan. Un toque deja un punto.
                val n0 = at; val z0 = zones[n0]; val maker = StrokeMaker(p.width, p.height, pen.size ?: see.brush(), pen.soft, pen.erase); if (!z0.takes(pen.erase)) return@awaitEachGesture
                // Si otro dedo deshace, quita la zona o mueve un mando, manda eso: el trazo se queda donde iba.
                var last = get(); back.busy = true
                fun dab(o: Offset): Boolean { if (get() != last) return false; finger = o; val (x, y) = see.toPhoto(o.x / size.width, o.y / size.height); if (maker.add(x, y)) { last = last.with(n0, z0.copy(strokes = z0.strokes + maker.strokes).clamped()); put(last) }; return true }
                try {
                    dab(down.position); down.consume()
                    do { val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break; if (c.pressed && c.positionChanged() && !dab(c.position)) return@awaitEachGesture; c.consume() } while (c.pressed)
                    if (get() == last) done()
                } finally { finger = null }
                return@awaitEachGesture
            }
            // El punto más cercano al dedo, si está a su alcance; la elegida gana si empatan.
            fun far(i: Int): Float { val (x, y) = see.toView(zones[i].x, zones[i].y); return hypot(x * size.width - down.position.x, y * size.height - down.position.y) }
            val near = zones.indices.filter { !zones[it].kind.painted && far(it) <= 28.dp.toPx() }.minByOrNull { far(it) - if (it == at) 1f else 0f }
            val i = near ?: at; if (i !in zones.indices) return@awaitEachGesture
            var moved = false; var gone = Offset.Zero
            do {
                val ev = awaitPointerEvent(); var pan = ev.calculatePan(); val zoom = ev.calculateZoom(); val turn = ev.calculateRotation(); gone += pan
                // Un dedo que tiembla no mueve nada: hasta que no avanza un poco es un toque. Lo avanzado hasta ahí no se pierde.
                if (!moved && (gone.getDistance() > viewConfiguration.touchSlop || ev.changes.count { it.pressed } > 1)) { moved = true; back.busy = true; pan = gone; if (i != at) choose(i) }
                if (moved && (pan != Offset.Zero || zoom != 1f || turn != 0f)) {
                    val e0 = get(); val z = e0.zones.getOrNull(i) ?: break
                    put(e0.with(i, see.pinch(see.move(z, pan.x / size.width, pan.y / size.height), zoom, turn))); ev.changes.forEach { if (it.positionChanged()) it.consume() }
                }
            } while (ev.changes.any { it.pressed })
            if (moved) done() else if (i != at) choose(i)
        } finally { back.busy = false } }
    }) {
        fun at(q: Pair<Float, Float>) = Offset(q.first * size.width, q.second * size.height)
        // Una línea clara sobre otra oscura: se ve en cualquier foto.
        clipRect { e.zones.forEachIndexed { i, z -> val on = i == n; if (z.kind.painted) return@forEachIndexed
            if (on) view.lines(z).forEachIndexed { k, l ->
                val path = Path().apply { l.forEachIndexed { j, q -> at(q).let { if (j == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } } }; val main = if (z.kind == ZoneKind.OVAL) k == 0 else k == 1
                drawPath(path, Color.Black.copy(alpha = 0.45f), style = Stroke((if (main) 4 else 3).dp.toPx())); drawPath(path, Color.White.copy(alpha = if (main) 0.95f else 0.6f), style = Stroke((if (main) 2 else 1).dp.toPx()))
            }
            val c = at(view.toView(z.x, z.y)); drawCircle(Color.Black.copy(alpha = 0.5f), (if (on) 10 else 8).dp.toPx(), c); drawCircle(Color.White, (if (on) 8 else 6).dp.toPx(), c); if (!on) drawCircle(Color.Black.copy(alpha = 0.6f), 4.dp.toPx(), c)
        }
            val hand = e.zones.getOrNull(n)?.takeIf { brush.hands && n >= e.cover && it.kind.painted && !brush.moves(it) }?.let { at(view.seenAt(brush.at)) }
            (finger ?: hand)?.let { f -> ring(f, view.radius(brush.size ?: view.brush(), f.x / size.width, f.y / size.height) * size.width) }
        }
    }
}
