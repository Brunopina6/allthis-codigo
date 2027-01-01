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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.allthis.ios.data.PhotoEdit
import com.allthis.ios.data.PhotoFx
import com.allthis.ios.data.PhotoFinder
import com.allthis.ios.data.PhotoProject
import com.allthis.ios.data.PhotoProjects
import com.allthis.ios.data.PhotoRenders
import com.allthis.ios.data.PhotoSheet
import com.allthis.ios.data.ZoneView
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.ios.LocalBackOverrides
import kotlinx.coroutines.withContext
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Mientras se marcan las cuatro esquinas: nada cambia en la foto hasta «Enderezar». */
internal class CornersUi {
    /** Null: no se está marcando. En partes de la foto original, como en [PhotoEdit.corners]. */
    var marks by mutableStateOf<List<Float>?>(null)
    /** La elegida, contando como se ven: arriba a la izquierda, arriba a la derecha, abajo a la derecha, abajo a la izquierda. */
    var chosen by mutableStateOf(0); var finding by mutableStateOf(false); var note by mutableStateOf<String?>(null)
    /** Con el dedo en un punto: la foto no puede cambiar debajo. */
    var held by mutableStateOf(false)
    fun start(e: PhotoEdit) { chosen = 0; note = null; finding = false; marks = PhotoSheet.clean(e.corners).ifEmpty { PhotoSheet.start } }
    fun stop() { marks = null; finding = false; note = null }
}

/** Sobre lo que se marca: la foto entera, con sus giros de cuarto y su color. */
internal fun PhotoEdit.unshaped() = copy(corners = emptyList(), tiltV = 0f, tiltH = 0f, straighten = 0f, aspect = null, zoom = 1f, cx = 0.5f, cy = 0.5f)

/** Lo que se enseña al marcar: sin marco, texturas ni capas, que taparían las esquinas. */
internal fun PhotoEdit.marking() = unshaped().copy(fx = PhotoFx(), layers = null)

private val NAMES = listOf("Arriba a la izquierda", "Arriba a la derecha", "Abajo a la derecha", "Abajo a la izquierda")

/** Las esquinas tal como se ven, con la foto girada o en espejo. */
private class Seen(p: PhotoProject, e: PhotoEdit) {
    val view = ZoneView(p.width, p.height, e.unshaped().onlyShape())
    /** Para cada una que se ve, cuál es de las guardadas. */
    private val order = listOf(0f to 0f, 1f to 0f, 1f to 1f, 0f to 1f).map { (x, y) -> val (u, v) = view.toPhoto(x, y); if (v < 0.5f) (if (u < 0.5f) 0 else 1) else (if (u < 0.5f) 3 else 2) }
    fun at(c: List<Float>, i: Int): Offset = order[i].let { view.toView(c[it * 2], c[it * 2 + 1]) }.let { (x, y) -> Offset(x, y) }
    /** Con esa esquina en [to], sin salirse de la foto; igual que estaba si así no se podría enderezar. */
    fun put(c: List<Float>, i: Int, to: Offset): List<Float> { val (u, v) = view.toPhoto(to.x.coerceIn(0f, 1f), to.y.coerceIn(0f, 1f)); val n = order[i] * 2; return c.toMutableList().also { it[n] = u.coerceIn(0f, 1f); it[n + 1] = v.coerceIn(0f, 1f) }.takeIf(PhotoSheet::fits) ?: c }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CornersPanel(p: PhotoProject, e: PhotoEdit, ui: CornersUi, change: (PhotoEdit) -> Unit, commit: () -> Unit) {
    val c = ui.marks; val soft = Modifier.padding(horizontal = 24.dp)
    if (c == null) {
        // Las de un proyecto dañado no cuentan.
        val had = PhotoSheet.clean(e.corners).isNotEmpty()
        FlowRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            SubtleButton(if (!had) "Marcar cuatro esquinas" else "Cambiar esquinas", { change(e); commit(); ui.start(e) }, Modifier.heightIn(min = 48.dp).testTag("editor-esquinas"), enabled = e.cover < 0)
            if (had) SubtleButton("Quitar esquinas", { change(e.unshaped()); commit() }, Modifier.heightIn(min = 48.dp).testTag("editor-esquinas-quitar"))
        }
        return
    }
    val seen = remember(p.id, e.turns, e.flip) { Seen(p, e) }
    Text("Pon cada punto en una esquina de la hoja o del cuadro. Al enderezar, el recorte vuelve a empezar.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = soft)
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        SubtleButton("Enderezar", { change(e.unshaped().copy(corners = PhotoSheet.clean(c))); commit(); ui.stop() }, Modifier.heightIn(min = 48.dp).testTag("editor-esquinas-aplicar"))
        SubtleButton("Cancelar", { ui.stop() }, Modifier.heightIn(min = 48.dp).testTag("editor-esquinas-cancelar"))
        if (PhotoFinder.available) SubtleButton("Buscar la hoja", { ui.note = null; ui.finding = true }, Modifier.heightIn(min = 48.dp).testTag("editor-esquinas-buscar"), enabled = !ui.finding && e.cover < 0)
    }
    (if (ui.finding) SEARCHING else ui.note)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = soft.semantics { liveRegion = LiveRegionMode.Polite }.testTag("editor-esquinas-nota")) }
    // Lo mismo sin arrastrar, y para afinar.
    val i = ui.chosen; val at = seen.at(c, i)
    ToolChips(NAMES.indices.toList(), i, { NAMES[it] }, { "editor-esquina-$it" }, { ui.chosen = it })
    fun put(o: Offset) { ui.finding = false; ui.note = null; ui.marks = seen.put(c, i, o) }
    EditorSlider("Izquierda o derecha", at.x.coerceIn(0f, 1f), 0f..1f, percent(at.x), 0f, "editor-esquina-x", { put(Offset(it, at.y)) }, {}, reset = null, step = 0.005f)
    EditorSlider("Arriba o abajo", at.y.coerceIn(0f, 1f), 0f..1f, percent(at.y), 0f, "editor-esquina-y", { put(Offset(at.x, it)) }, {}, reset = null, step = 0.005f)
}

private fun percent(v: Float) = (v * 1000).roundToInt().let { "${it / 10},${it % 10} %" }

/** Busca la hoja con lo que trae el iPhone. Si mientras tanto se mueve un punto o se cancela, manda eso. */
@Composable
internal fun FindSheet(p: PhotoProject, ui: CornersUi) {
    val main = LocalUiContext.current
    LaunchedEffect(p.id, ui.finding) { if (ui.finding) withContext(main) {
        val path = PhotoRenders.one { runCatching { PhotoProjects.findSource(p) }.getOrElse { PhotoProjects.original(p) } }
        val (c, why) = PhotoRenders.look { runCatching { PhotoFinder.sheet(path) }.getOrElse { null to "No se ha podido analizar la foto." } }
        if (!ui.finding || ui.marks == null) return@withContext
        val ok = c?.map { it.coerceIn(0f, 1f) }?.takeIf(PhotoSheet::fits)
        if (ok != null) ui.marks = ok
        ui.note = if (ok != null) "Hoja encontrada. Revisa los puntos antes de enderezar." else why ?: "No se ha encontrado ninguna hoja. Marca las esquinas a mano."
        ui.finding = false
    } }
}

/** Los cuatro puntos encima de la foto. Se arrastran sin taparlos con el dedo, y una lupa enseña dónde caen. */
@Composable
internal fun CornersOverlay(p: PhotoProject, e: PhotoEdit, img: ImageBitmap, ui: CornersUi, modifier: Modifier) {
    val seen = remember(p.id, e.turns, e.flip) { Seen(p, e) }; val now by rememberUpdatedState(seen); val back = LocalBackOverrides.current
    Canvas(modifier.testTag("editor-esquinas-dibujo").pointerInput(p.id) {
        awaitEachGesture { try {
            val down = awaitFirstDown(requireUnconsumed = false); val c = ui.marks ?: return@awaitEachGesture
            fun far(i: Int) = now.at(c, i).let { hypot(it.x * size.width - down.position.x, it.y * size.height - down.position.y) }
            val i = (0..3).minBy { far(it) - if (it == ui.chosen) 1f else 0f }; if (far(i) > 56.dp.toPx()) return@awaitEachGesture
            down.consume(); back.busy = true; ui.chosen = i; ui.held = true
            // El aviso se queda hasta soltar: si se quitara ahora, la foto cambiaría de tamaño debajo del dedo.
            if (ui.finding) { ui.note = SEARCHING; ui.finding = false }
            val from = now.at(c, i)
            do {
                val ch = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                if (ch.positionChanged()) { val by = ch.position - down.position; ui.marks = ui.marks?.let { m -> now.put(m, i, Offset(from.x + by.x / size.width, from.y + by.y / size.height)) }; ch.consume() }
            } while (ch.pressed)
        } finally { back.busy = false; if (ui.held) ui.note = null; ui.held = false } }
    }) {
        val c = ui.marks ?: return@Canvas; val o = (0..3).map { i -> seen.at(c, i).let { Offset(it.x * size.width, it.y * size.height) } }
        val sheet = Path().apply { o.forEachIndexed { i, q -> if (i == 0) moveTo(q.x, q.y) else lineTo(q.x, q.y) }; close() }
        clipPath(sheet, androidx.compose.ui.graphics.ClipOp.Difference) { drawRect(Color.Black.copy(alpha = 0.45f)) }
        drawPath(sheet, Color.Black.copy(alpha = 0.5f), style = Stroke(4.dp.toPx())); drawPath(sheet, Color.White, style = Stroke(2.dp.toPx()))
        o.forEachIndexed { i, q -> val on = i == ui.chosen; drawCircle(Color.Black.copy(alpha = 0.5f), (if (on) 14 else 11).dp.toPx(), q); drawCircle(Color.White, (if (on) 12 else 9).dp.toPx(), q, style = Stroke((if (on) 4 else 2).dp.toPx())) }
        if (ui.held) {
            magnify(img, o[ui.chosen])
        }
    }
}

/** La lupa: lo que hay en [q], más grande, en el lado contrario al dedo. */
internal fun DrawScope.magnify(img: ImageBitmap, q: Offset) {
    val r = minOf(52.dp.toPx(), size.minDimension / 4); val m = r + 6.dp.toPx(); val mid = Offset(if (q.x < size.width / 2) size.width - m else m, m); val part = r / LENS
    val round = Path().apply { addOval(Rect(mid, r)) }
    clipPath(round) {
        drawRect(Color.Black); val k = img.width / size.width; val side = (part * 2 * k).roundToInt().coerceAtLeast(2)
        val x = (q.x * k - side / 2f).roundToInt(); val y = (q.y * k - side / 2f).roundToInt(); val l = x.coerceAtLeast(0); val t = y.coerceAtLeast(0); val w = minOf(x + side, img.width) - l; val h = minOf(y + side, img.height) - t; val z = r * 2 / side
        if (w > 0 && h > 0) drawImage(img, IntOffset(l, t), IntSize(w, h), IntOffset((mid.x - r + (l - x) * z).roundToInt(), (mid.y - r + (t - y) * z).roundToInt()), IntSize((w * z).roundToInt(), (h * z).roundToInt()))
        for ((dx, dy) in listOf(1f to 0f, 0f to 1f)) { val a = Offset(mid.x - dx * r, mid.y - dy * r); val b = Offset(mid.x + dx * r, mid.y + dy * r); drawLine(Color.Black.copy(alpha = 0.6f), a, b, 3.dp.toPx()); drawLine(Color.White, a, b, 1.dp.toPx()) }
    }
    drawPath(round, Color.White, style = Stroke(2.dp.toPx()))
}

private const val SEARCHING = "Buscando la hoja…"
/** Lo que amplía la lupa. */
private const val LENS = 3f
