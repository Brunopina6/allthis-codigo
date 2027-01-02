package com.allthis.ios.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.ios.LocalBackOverrides
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.PhotoClone
import com.allthis.ios.data.PhotoEdit
import com.allthis.ios.data.PhotoProject
import com.allthis.ios.data.StrokeMaker
import com.allthis.ios.data.ZoneStroke
import com.allthis.ios.data.ZoneView
import com.allthis.ios.data.cloning
import com.allthis.ios.data.copies
import com.allthis.ios.data.origin
import com.allthis.ios.data.restoring
import com.allthis.ios.data.settled
import kotlin.math.roundToInt

internal enum class CloneTool(val label: String) { SOURCE("Elegir origen"), PAINT("Clonar"), RESTORE("Recuperar") }

/**
 * Con qué se clona. [from]: el origen elegido, en partes de la foto. [shift] y [seen]: lo que
 * hay del dedo a lo que se copia ([origin]) y a la cruz, desde la primera pincelada. [to]: el destino, si se copia con los mandos ([hands]). [note]: por qué no se ha podido.
 */
internal data class CloneView(val tool: CloneTool = CloneTool.SOURCE, val size: Float? = null, val soft: Float = 0.5f, val from: Pair<Float, Float>? = null, val shift: Pair<Float, Float>? = null, val seen: Pair<Float, Float>? = null,
    val to: Pair<Float, Float> = 0.5f to 0.5f, val hands: Boolean = false, val note: String? = null) {
    fun brush(v: ZoneView) = size ?: (v.brush() * 0.6f).coerceAtLeast(ZoneStroke.THIN)
    /** Copiar desde ([x], [y]). */
    fun source(x: Float, y: Float) = copy(from = x.coerceIn(0f, 1f) to y.coerceIn(0f, 1f), shift = null, seen = null, note = null)
    /** Dónde se enseña la cruz con los mandos: acompaña al destino si la distancia ya no cambia. */
    val cross: Pair<Float, Float>? get() = seen?.let { to.first + it.first to to.second + it.second } ?: from
    /** Con la primera pincelada de [e] en ([x], [y]): desde ahí la distancia ya no cambia. Se mira ahora qué se ve en el origen: puede haberse deshecho algo desde que se eligió. */
    fun fixed(e: PhotoEdit, p: PhotoProject, x: Float, y: Float): CloneView = if (shift != null || from == null) this else e.origin(from.first, from.second, p.width, p.height).let { real -> copy(shift = real.first - x to real.second - y, seen = from.first - x to from.second - y) }
}

private const val FULL = "Has copiado de ${PhotoClone.LIMIT} distancias distintas y no caben más. Deshaz alguna para seguir."
private const val OUT = "Ahí el origen queda fuera de la foto y no hay nada que copiar. Elige otro origen."
private const val CROWDED = "Aquí no caben más trazos. Deshaz alguno para seguir."
private const val SAME = "El origen está en ese mismo sitio. Pinta más lejos o elige otro origen."

/** Copiar una parte de la foto encima de otra. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ClonePanel(p: PhotoProject, e: PhotoEdit, v: CloneView, onView: (CloneView) -> Unit, change: (PhotoEdit) -> Unit, commit: () -> Unit, /** La foto está sola: es una de las puestas encima. */ alone: Boolean = false) {
    val view = remember(p.id, e.onlyShape()) { ZoneView(p.width, p.height, e.onlyShape()) }; val covered = e.cover >= 0; val some = e.clones.any { it.patch == null }
    @Composable fun say(t: String, tag: String, live: Boolean = false) = Text(t, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(horizontal = 24.dp).then(if (live) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier).testTag(tag))
    if (covered) say("Has puesto otra foto en lugar de la tuya. Aquí se clona sobre la tuya, que queda debajo y no se ve.", "editor-clonar-otra-foto")
    else {
        // Solo se ofrece lo que ya se puede hacer.
        ToolChips(CloneTool.entries.filter { it == CloneTool.SOURCE || it == CloneTool.PAINT && v.from != null || it == CloneTool.RESTORE && some }, if (v.tool == CloneTool.RESTORE && !some) CloneTool.SOURCE else v.tool, { it.label }, { "editor-clonar-${it.name.lowercase()}" }, { onView(v.copy(tool = it, note = null)) })
        say(v.note ?: when {
            v.tool == CloneTool.RESTORE && some -> if (e.clones.any { it.patch != null }) "Pinta para quitar lo clonado. Lo que quitaste con «Borrar» sigue borrado." else "Pinta para que vuelva a verse tu foto."
            v.tool == CloneTool.PAINT && v.from != null -> if (v.shift == null) "Pinta encima de lo que quieres tapar. La cruz marca de dónde se copia." else "Sigue pintando: el origen se mueve con el dedo. Para copiar de otro sitio, elige otro origen."
            else -> "Toca la foto en la parte que quieres copiar."
        }, "editor-clonar-que", live = true)
        val size = v.brush(view)
        EditorSlider("Tamaño del pincel", size, ZoneStroke.THIN..ZoneStroke.MAX, "${(size * 200).roundToInt()} %", size, "editor-clonar-tamano", { onView(v.copy(size = it)) }, {}, reset = null)
        EditorSlider("Borde del pincel", v.soft, 0f..1f, "${(v.soft * 100).roundToInt()} %", 0.5f, "editor-clonar-suave", { onView(v.copy(soft = it)) }, {}, reset = null)
    }
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (!covered) SubtleButton(if (v.hands) "Ocultar los mandos" else "Clonar con mandos", { onView(if (v.hands) v.copy(hands = false) else (if (v.from == null) view.toPhoto(0.3f, 0.5f).let { (x, y) -> v.source(x, y) } else v).copy(hands = true, to = view.toPhoto(0.5f, 0.5f), note = null)) }, Modifier.heightIn(min = 48.dp).testTag("editor-clonar-mandos"), icon = AllThisIcons.Tune)
        SubtleButton("Quitar lo clonado", { change(e.copy(clones = e.clones.filter { it.patch != null })); commit(); onView(v.copy(tool = if (v.tool == CloneTool.RESTORE) CloneTool.SOURCE else v.tool, note = null)) }, Modifier.heightIn(min = 48.dp).testTag("editor-clonar-quitar"), icon = AllThisIcons.Delete, enabled = some)
    }
    // Lo mismo sin arrastrar, para VoiceOver o para ir fino. Los sitios, tal como se ven.
    if (v.hands && !covered) {
        val (fx, fy) = v.cross.let { view.seenAt(it ?: view.toPhoto(0.3f, 0.5f)) }; val (tx, ty) = view.seenAt(v.to); val restores = v.tool == CloneTool.RESTORE && some
        fun pct(a: Float) = "${(a * 100).roundToInt()} %"
        fun from(x: Float, y: Float) { val (a, b) = view.toPhoto(x, y); onView(v.source(a, b)) }
        fun to(x: Float, y: Float) { val (a, b) = view.toPhoto(x, y); onView(v.copy(to = a.coerceIn(0f, 1f) to b.coerceIn(0f, 1f), note = null)) }
        if (!restores) { EditorSlider("Origen: izquierda o derecha", fx, 0f..1f, pct(fx), 0.5f, "editor-clonar-origen-x", { from(it, fy) }, {}, reset = null, step = 0.01f)
        EditorSlider("Origen: arriba o abajo", fy, 0f..1f, pct(fy), 0.5f, "editor-clonar-origen-y", { from(fx, it) }, {}, reset = null, step = 0.01f) }
        EditorSlider(if (restores) "Izquierda o derecha" else "Destino: izquierda o derecha", tx, 0f..1f, pct(tx), 0.5f, "editor-clonar-destino-x", { to(it, ty) }, {}, reset = null, step = 0.01f)
        EditorSlider(if (restores) "Arriba o abajo" else "Destino: arriba o abajo", ty, 0f..1f, pct(ty), 0.5f, "editor-clonar-destino-y", { to(tx, it) }, {}, reset = null, step = 0.01f)
        SubtleButton(if (restores) "Recuperar aquí" else "Copiar aquí", {
            val (hx, hy) = view.toPhoto(tx, ty).let { (a, b) -> a.coerceIn(0f, 1f) to b.coerceIn(0f, 1f) }; val dot = listOf(ZoneStroke(ZoneStroke.at(hx, hy), v.brush(view), v.soft).clamped())
            if (restores) { val q = e.restoring(dot, p.width, p.height, false); if (q == null) onView(v.copy(note = CROWDED)) else { change(q.clamped().settled(e, p.width, p.height)); commit(); onView(v.copy(note = null)) } }
            else { val set = v.fixed(e, p, hx, hy); val s = set.shift; if (s != null) {
                // Una distancia que no vale no se queda puesta.
                val why = if (!PhotoClone.far(s.first, s.second)) SAME else if (!copies(s.first, s.second, dot, p.width, p.height)) OUT else null; val q = if (why == null) e.cloning(s.first, s.second, dot) else null
                if (q == null) onView(v.copy(note = why ?: FULL)) else { change(q.clamped()); commit(); onView(set.copy(note = null)) } } }
        }, Modifier.heightIn(min = 48.dp).padding(horizontal = 12.dp).testTag("editor-clonar-copiar"), icon = if (restores) AllThisIcons.Undo else AllThisIcons.Copy, enabled = restores || v.from != null)
    }
    if (!covered) say((if (alone) "Copia siempre de esta misma foto: si" else "Copia siempre de tu foto: no copia los textos ni las fotos puestas encima, y si") + " la cruz pasa por algo ya clonado, copia lo que había debajo. Lo que quitaste con «Borrar» sale borrado. El original no cambia.", "editor-clonar-limite")
}

/** Aunque no se pinte, el gesto se gasta entero: si no, arrastrar desde el borde cerraría el panel. */
internal suspend fun AwaitPointerEventScope.rest() { do { val l = awaitPointerEvent().changes; l.forEach { it.consume() } } while (l.any { it.pressed }) }

/** El dedo sobre la foto: elige el origen, clona o recupera. [img]: lo que se ve, para la lupa. */
@Composable
internal fun CloneOverlay(p: PhotoProject, e: PhotoEdit, img: ImageBitmap, v: CloneView, onView: (CloneView) -> Unit, now: () -> PhotoEdit, change: (PhotoEdit) -> Unit, commit: () -> Unit, modifier: Modifier, /** Se está en «Borrar»: recupera lo borrado y no lo clonado, y al revés. */ fills: Boolean = false) {
    val view = remember(p.id, e.onlyShape()) { ZoneView(p.width, p.height, e.onlyShape()) }
    val see by rememberUpdatedState(view); val how by rememberUpdatedState(v); val say by rememberUpdatedState(onView); val get by rememberUpdatedState(now); val put by rememberUpdatedState(change); val done by rememberUpdatedState(commit)
    val back = LocalBackOverrides.current; var finger by remember(p.id) { mutableStateOf<Offset?>(null) }
    /** Del dedo a la cruz, mientras se pinta. */
    var trail by remember(p.id) { mutableStateOf<Pair<Float, Float>?>(null) }
    // Si se deja la herramienta con el dedo aún puesto, lo pintado se guarda igual.
    DisposableEffect(p.id) { onDispose { done() } }
    Canvas(modifier.testTag("editor-clonar-dibujo").pointerInput(p.id) {
        awaitEachGesture { try {
            val down = awaitFirstDown(requireUnconsumed = false); val base = get(); if (base.cover >= 0) return@awaitEachGesture
            fun spot(o: Offset) = see.toPhoto(o.x / size.width, o.y / size.height)
            val tool = how.tool.takeIf { (it != CloneTool.PAINT || how.from != null) && (it != CloneTool.RESTORE || base.clones.any { c -> (c.patch != null) == fills }) } ?: CloneTool.SOURCE
            if (fills && tool != CloneTool.RESTORE) return@awaitEachGesture
            down.consume(); back.busy = true; finger = down.position
            if (tool == CloneTool.SOURCE) {
                var at = down.position; var cut = false
                do { val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break; if (c.isConsumed) { cut = true; break }; at = Offset(c.position.x.coerceIn(0f, size.width.toFloat()), c.position.y.coerceIn(0f, size.height.toFloat())); finger = at; c.consume() } while (c.pressed)
                // Un toque cortado por el sistema no elige nada.
                if (!cut) { val (x, y) = spot(at); say(how.source(x, y).copy(tool = CloneTool.PAINT)) }
                return@awaitEachGesture
            }
            val (x0, y0) = spot(down.position); val erase = tool == CloneTool.RESTORE; val set = if (erase) null else how.fixed(base, p, x0, y0); val s = set?.shift
            if (s != null && !PhotoClone.far(s.first, s.second)) { finger = null; rest(); say(how.copy(note = SAME)); return@awaitEachGesture }
            // El panel no cambia hasta soltar: si creciera, la foto se movería debajo del dedo.
            trail = set?.seen; val maker = StrokeMaker(p.width, p.height, how.brush(see), how.soft, erase)
            // Si otro dedo deshace o mueve un mando, manda eso.
            var last = base; var full = false
            fun dab(o: Offset): Boolean { if (get() != last) return false; finger = o; val (x, y) = spot(o)
                if (maker.add(x, y)) { val q = if (s == null) base.restoring(maker.strokes, p.width, p.height, fills) else base.cloning(s.first, s.second, maker.strokes); if (q == null) { full = true; return false }; last = q.clamped(); put(last) }; return true }
            var on = dab(down.position)
            while (on) { val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break; if (c.pressed && c.positionChanged() && !dab(c.position)) on = false; c.consume(); if (!c.pressed) break }
            // Si no hay nada que copiar, tampoco se apunta.
            val none = s != null && !full && !copies(s.first, s.second, maker.strokes, p.width, p.height); if (none && get() == last) { last = base; put(base) }
            if (full && last == base) { finger = null; rest() }
            // Un trazo que no se queda tampoco deja puesta su distancia.
            val fix = set?.takeIf { last != base && get() == last }
            say(how.copy(shift = fix?.shift ?: how.shift, seen = fix?.seen ?: how.seen, note = if (none) OUT else if (!full) null else if (erase) CROWDED else FULL))
            if (get() == last) { if (erase) put(last.settled(base, p.width, p.height)); done() }
        } finally { finger = null; trail = null; back.busy = false } }
    }) {
        fun at(q: Pair<Float, Float>) = view.toView(q.first, q.second).let { (x, y) -> Offset(x * size.width, y * size.height) }
        val f = finger; val painting = f != null && v.tool != CloneTool.SOURCE && (v.tool != CloneTool.RESTORE || fills || e.clones.any { it.patch == null })
        clipRect {
            if (painting) { ring(f!!, view.radius(v.brush(view), f.x / size.width, f.y / size.height) * size.width)
                if (v.tool == CloneTool.PAINT) trail?.let { d -> val (x, y) = view.toPhoto(f.x / size.width, f.y / size.height); cross(at(x + d.first to y + d.second)) } }
            else if (f != null) cross(f)
            else if (v.from != null && (v.hands || v.tool == CloneTool.PAINT && v.shift == null)) cross(at(if (v.hands) v.cross!! else v.from))
            if (v.hands && f == null) at(view.seenAt(v.to).let { (x, y) -> view.toPhoto(x, y) }).let { o -> ring(o, view.radius(v.brush(view), o.x / size.width, o.y / size.height) * size.width) }
        }
        if (f != null) magnify(img, f)
    }
}

/** Dónde se ve un sitio de la foto, sin salirse de lo que se ve. */
internal fun ZoneView.seenAt(q: Pair<Float, Float>) = toView(q.first, q.second).let { (x, y) -> x.coerceIn(0f, 1f) to y.coerceIn(0f, 1f) }

/** Una línea clara sobre otra oscura: se ve en cualquier foto. */
internal fun DrawScope.ring(o: Offset, r: Float) { drawCircle(Color.Black.copy(alpha = 0.45f), r, o, style = Stroke(3.dp.toPx())); drawCircle(Color.White, r, o, style = Stroke(1.5.dp.toPx())) }
/** De dónde se copia. */
private fun DrawScope.cross(o: Offset) { val r = 12.dp.toPx()
    for ((c, w) in listOf(Color.Black.copy(alpha = 0.6f) to 4.dp.toPx(), Color.White to 2.dp.toPx())) { drawLine(c, Offset(o.x - r, o.y), Offset(o.x + r, o.y), w); drawLine(c, Offset(o.x, o.y - r), Offset(o.x, o.y + r), w); drawCircle(c, r * 0.6f, o, style = Stroke(w)) } }
