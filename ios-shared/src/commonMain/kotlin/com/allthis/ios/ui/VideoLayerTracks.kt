package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AllInclusive
import androidx.compose.material.icons.outlined.FirstPage
import androidx.compose.material.icons.outlined.LastPage
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.ios.data.DesignKind
import com.allthis.ios.data.Designs
import com.allthis.ios.data.PhotoLayers
import com.allthis.ios.data.boxOf
import com.allthis.ios.data.posed
import com.allthis.ios.data.VideoClip
import com.allthis.ios.data.VideoKey
import com.allthis.ios.data.VideoSpan
import com.allthis.ios.data.VideoTime
import com.allthis.ios.data.VideoUnit
import com.allthis.ios.data.endOf
import com.allthis.ios.data.layerLanes
import com.allthis.ios.data.startOf
import com.allthis.ios.data.stickLayer
import com.allthis.ios.data.unitOf
import com.allthis.ios.data.units
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

// Bloque 4f: lo que va encima del vídeo, en su fila y sobre la imagen.

/** El conjunto de capas con el que se trabaja: el de la primera elegida. */
internal fun VideoDesk.unit(layers: LayerDesk): VideoUnit? = edit.unitOf(layers.view.selected.minOrNull())
/** Cómo se llama: lo que pone, si es un texto; o lo que es. */
private fun VideoDesk.titleOf(u: VideoUnit): String { val p = edit.layers?.page ?: return ""; val i = p.item(u.id) ?: return ""
    return if (u.ids.size > 1) p.items.firstOrNull { it.id in u.ids && it.kind == DesignKind.TEXT }?.let { Designs.cut(it.text.replace('\n', ' '), 40) } ?: "Conjunto de ${u.ids.size}" else if (i.kind == DesignKind.TEXT) Designs.cut(i.text.replace('\n', ' '), 40) else if (i.kind == DesignKind.IMAGE) "Foto" else p.titles()[u.id].orEmpty() }
private fun VideoDesk.whenOf(s: VideoSpan, say: (Long) -> String): String { val a = edit.startOf(s); return if (a == 0L && s.length == VideoSpan.ENDLESS) "se ve durante todo el vídeo" else "se ve de ${say(a)} a ${say(edit.endOf(s))}" }

internal class LayerTrack(private val desk: VideoDesk, private val layers: LayerDesk) : TrackKind {
    override val bars get() = desk.edit.units.map { u -> val a = desk.edit.startOf(u.span); val b = desk.edit.endOf(u.span); val name = desk.titleOf(u)
        TrackBar(u.id, a, b, if (u.span.length == VideoSpan.ENDLESS) VideoSpan.ENDLESS else b, name, "${if (desk.edit.layers?.page?.item(u.id)?.kind == DesignKind.TEXT) "Texto: " else ""}$name, ${desk.whenOf(u.span, VideoTime::spoken)}") }
    override val lanes get() = desk.project.edit.layerLanes()
    override val picked get() = desk.unit(layers)?.id
    override val moving get() = desk.timing
    override fun pick(id: Int?) { if (id == null) layers.drop() else if (id != picked) { layers.drop(); layers.pick(id, whole = true) } }
    override fun show(id: Int) = desk.reveal(id)
    override fun move(id: Int, t: Long) = desk.moveLayer(id, t)
    override fun trim(id: Int, left: Boolean, t: Long) = desk.trimLayer(id, left, t)
    override fun stick(id: Int, t: Long, long: Long, mark: Long, near: Long) = desk.edit.stickLayer(id, t, long, mark, near)
    override val icon get() = Icons.Outlined.Layers
    override val tag get() = "video-pista-capas"; override val each get() = "video-capa"
}

/** Su fila, solo si hay algo encima. */
@Composable
internal fun VideoLayerTracks(desk: VideoDesk, layers: LayerDesk, view: TimelineView, open: Boolean, most: Dp, onOpen: () -> Unit) {
    val track = remember(desk, layers) { LayerTrack(desk, layers) }
    if (desk.edit.layers != null) TrackRows(desk, view, track, open, most, onOpen)
}

/** Lo que va encima, dibujado sobre el vídeo tal como saldrá. [touch]: además se toca, se mueve y se amplía. */
@Composable
internal fun VideoOver(desk: VideoDesk, layers: LayerDesk, images: (String) -> ImageBitmap?, measurer: TextMeasurer, margin: Dp, touch: Boolean, modifier: Modifier, /** Se está poniendo en perspectiva lo elegido. */ lean: Boolean = false, /** Lo tocado es un vídeo ([Boolean]) o una capa. */ onPick: (Boolean) -> Unit) {
    val all = layers.page(); val on = desk.visible; val frames = if (touch) TopFrames.items(desk, all) else emptyList(); if (on.isEmpty() && frames.isEmpty()) return
    val v = layers.view
    // Lo que va por puntos se coge donde está en ese momento; elegido, además se ve ahí quieto y entero. Al elegir varias cosas sueltas, no: se mueven todas a la vez, de principio a fin.
    val keyed = if (touch && !desk.playing && !v.several) desk.edit.units.filter { it.id == desk.posing || it.span.motion?.keys?.isNotEmpty() == true }.mapNotNull { u -> desk.keyNow(u.id)?.let { u to it } } else emptyList()
    val held = keyed.filter { (u) -> u.id == desk.posing || v.selected.any { it in u.ids } }; fun sheet(l: List<Pair<VideoUnit, VideoKey>>) = l.fold(all) { p, (u, k) -> p.posed(u.ids, k) }.let { p -> p.copy(items = frames + p.items.filter { it.id in on }) }
    val page = remember(all, held, on, frames) { sheet(held) }; val grab = remember(all, keyed, on, frames) { sheet(keyed) }; val up = desk.top?.id?.let(TopFrames::of)?.takeIf { n -> frames.any { it.id == n } }
    fun raise(id: Int) { layers.drop(); desk.raise(id); onPick(true) }
    // Parado, lo elegido se ve quieto y entero: a medio entrar no se podría tocar.
    val poses: LayerPoses = { i -> if (!desk.playing && touch && (i.id in v.selected || held.any { (u) -> i.id in u.ids })) null else desk.stepOf(i.id)?.let { s -> if (all.item(i.id) == null) null else all.boxOf(i.id).let { b -> Triple(s, (b.left + b.right) / 2, (b.top + b.bottom) / 2) } } }
    if (!touch) return DesignOver(page, images, margin, measurer, modifier.testTag("video-capas-dibujo"), poses)
    DesignCanvas(page, if (up != null) setOf(up) else v.selected.filter { it in on }.toSet(), v.guides, images, measurer, margin,
        onTap = { hit ->
            val again = hit != null && hit.id in v.selected; val top = TopFrames.idOf(hit?.id)
            when {
                top != null -> if (!v.several && hit?.id != up) raise(top)
                hit == null && up != null -> desk.raise(null)
                v.several -> if (hit != null) layers.pick(hit.id, whole = true)
                hit == null -> layers.drop()
                // Tocar otra vez un conjunto elige solo esa parte; otra vez un texto, lo abre para escribir.
                again && v.selected.size > 1 -> layers.pick(hit.id, whole = false)
                again -> if (hit.kind == DesignKind.TEXT && !hit.locked) { desk.pause(); v.writing = Writing(hit.id, hit.text) }
                else -> { desk.raise(null); layers.pick(hit.id, whole = true); onPick(false) }
            }
        },
        // Lo que ahora no se ve sigue en su sitio.
        onLive = { p, ids, g -> val top = TopFrames.idOf(ids.singleOrNull()); if (top != null) { if (!v.several) { desk.pause(); if (desk.raised != top) raise(top); val i = p.item(ids.first()); if (i != null) desk.tuneTop { TopFrames.moved(desk, it, i, all) }; v.guides = g } } else if (!desk.playing && !v.several && (desk.posing != null || keyed.any { (u) -> ids.any { it in u.ids } })) { if (up != null) desk.raise(null); if (ids != v.selected) { v.selected = ids; onPick(false) }
            keyed.firstOrNull { (u) -> ids.any { it in u.ids } }?.let { (u) -> p.items.firstOrNull { it.id in ids && it.id in u.ids }?.let { desk.drag(u.id, u.ids, it, layers.base()) }; v.guides = g } } else if (!desk.playing) { if (up != null) desk.raise(null); val new = p.items.filter { it.id in ids }.associateBy { it.id }; if (ids != v.selected) { v.selected = if (v.several) v.selected + ids else ids; onPick(false) }; layers.put(all.copy(items = layers.page().items.map { new[it.id] ?: it }), ids); v.guides = g } },
        onDone = { if (desk.top != null) { v.guides = null to null; desk.settle() } else layers.done() },
        modifier.semantics { contentDescription = "Encima del vídeo ahora: ${page.items.size}. Debajo se elige cada cosa." }.testTag("video-capas-lienzo"), slots = false, over = true, poses = poses, grab = grab,
        // Lo que va por puntos se coge en el sitio de ese momento, y ahí el dedo pone un punto: sus esquinas, con los mandos.
        lean = lean && up == null && !desk.playing && keyed.none { (u) -> v.selected.any { it in u.ids } })
}

/** Cuándo se ve: lo mismo que mover y recortar su barra con el dedo, por fotogramas y sin necesitar puntería. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LayerTimePanel(desk: VideoDesk, layers: LayerDesk) {
    val u = desk.unit(layers) ?: return Aside("Elige algo de lo que va encima para decidir cuándo se ve.", "capa-sin-elegir")
    val total = desk.edit.duration; val f = desk.frame; val a = desk.edit.startOf(u.span); val b = desk.edit.endOf(u.span); fun snap(v: Float) = (v / f.toDouble()).roundToLong() * f
    val least = VideoClip.LEAST
    val last = max(1, b - least).toFloat(); val first = min(a + least, total - 1).toFloat()
    EditorSlider("Aparece en", a.toFloat().coerceIn(0f, last), 0f..last, VideoTime.text(a), 0f, "capa-aparece", { desk.trimLayer(u.id, true, snap(it)) }, desk::settle, reset = "Al principio", resetLabel = "Que se vea desde el principio", step = f.toFloat())
    EditorSlider("Desaparece en", b.toFloat().coerceIn(first, total.toFloat()), first..total.toFloat(), VideoTime.text(b), total.toFloat(), "capa-desaparece", { desk.trimLayer(u.id, false, if (it >= total.toFloat()) total else snap(it)) }, desk::settle, reset = "Al final", resetLabel = "Que se vea hasta el final", step = f.toFloat())
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SubtleButton("Traer a la marca", { desk.pause(); desk.moveLayer(u.id, desk.spotted); desk.settle() }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Que aparezca donde va el vídeo, durante lo mismo" }.testTag("capa-marca"), icon = Icons.Outlined.FirstPage, enabled = a != desk.spotted)
        SubtleButton("Acabar en la marca", { desk.trimLayer(u.id, false, desk.at); desk.settle() }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Que desaparezca donde va el vídeo" }.testTag("capa-acabar"), icon = Icons.Outlined.LastPage, enabled = desk.at - a >= least && desk.at != b)
        SubtleButton("Todo el vídeo", { desk.wholeLayer(u.id) }, Modifier.heightIn(min = 48.dp).testTag("capa-todo"), icon = Icons.Outlined.AllInclusive, enabled = a != 0L || u.span.length != VideoSpan.ENDLESS)
    }
    Aside(if (u.span.clip == VideoSpan.WHOLE) "Se ve en todo el vídeo, aunque cambies los trozos." else "Dura ${VideoTime.text(b - a)}. Va con la imagen: si mueves o recortas ese trozo, se mueve con él.", "capa-cuando")
}
