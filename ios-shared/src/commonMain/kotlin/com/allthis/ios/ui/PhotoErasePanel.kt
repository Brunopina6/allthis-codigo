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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.LocalBackOverrides
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.CloneMask
import com.allthis.ios.data.HoleFill
import com.allthis.ios.data.PhotoClone
import com.allthis.ios.data.PhotoEdit
import com.allthis.ios.data.PhotoEngine
import com.allthis.ios.data.PhotoFormats
import com.allthis.ios.data.PhotoGeometry
import com.allthis.ios.data.PhotoPatch
import com.allthis.ios.data.PhotoProject
import com.allthis.ios.data.PhotoProjects
import com.allthis.ios.data.PhotoRenders
import com.allthis.ios.data.StrokeMaker
import com.allthis.ios.data.ZoneStroke
import com.allthis.ios.data.ZoneView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.decodeToImageBitmap
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

// Fotomontaje: borrar algo de la foto y rellenar el hueco con lo de alrededor. Lo que se guarda es un trozo ya relleno que se ve donde se pintó,
// como un clonado más: se recupera con el pincel, se deshace y el original no cambia.

internal enum class EraseTool(val label: String) { MARK("Marcar"), UNMARK("Desmarcar"), RESTORE("Recuperar") }

/** [marks]: lo marcado y aún sin borrar; no es un paso del historial. [asked]: cuántas veces se ha pedido borrar. [busy]: rellenando. */
internal data class EraseView(val tool: EraseTool = EraseTool.MARK, val size: Float? = null, val marks: List<ZoneStroke> = emptyList(), val at: Pair<Float, Float> = 0.5f to 0.5f, val hands: Boolean = false, val note: String? = null, val busy: Boolean = false, val asked: Int = 0) {
    fun brush(v: ZoneView) = size ?: (v.brush() * 0.6f).coerceAtLeast(ZoneStroke.THIN)
    val marked get() = marks.any { !it.erase }
}

internal const val CHANGED = "Has cambiado algo mientras se rellenaba, así que no se ha borrado nada. Púlsalo otra vez si quieres."
internal const val NO_ROOM = "No se ha podido guardar el relleno (¿falta espacio?). No ha cambiado nada."
private const val FULL = "No caben más arreglos en esta foto. Deshaz o quita alguno para seguir."
private const val CROWDED = "Aquí no caben más trazos. Bórralo primero y sigue después."
private const val UNREAD = "No se puede leer la foto ahora. No ha cambiado nada."
/** Lado mayor del trozo con el que se decide: con más, el iPhone tardaría mucho. */
private const val WORK = 1000
/** Puntos del trozo con todo su detalle que se tienen en memoria. */
private const val FINE = 9_000_000.0

/** Un trozo de la foto, dibujada a [wholeW] × [wholeH] ([kx] y [ky] veces su tamaño), desde ([l], [t]). */
private class Look(val px: IntArray, val w: Int, val h: Int, val l: Int, val t: Int, val kx: Double, val ky: Double, val wholeW: Int, val wholeH: Int)

/** Un relleno en memoria, listo para guardarse. */
internal class Filled(private val png: ByteArray, private val w: Int, private val h: Int, private val x: Float, private val y: Float, private val width: Float, private val height: Float) { fun put(id: String): PhotoPatch? = PhotoProjects.addPatch(id, png, w, h, x, y, width, height)
    /** En la carpeta de [p], que puede ser la de una foto puesta encima. */
    fun put(p: PhotoProject): PhotoPatch? = if (AppDisk.exists(PhotoProjects.original(p))) PhotoProjects.patchIn(PhotoProjects.folder(p), png, w, h, x, y, width, height) else null }

/** Rellena lo marcado en [l] mirando la foto entera con lo ya clonado y borrado en [e]; sin recortes, color ni capas, que van después. */
internal suspend fun eraseFrom(p: PhotoProject, e: PhotoEdit, l: List<ZoneStroke>): Result<Filled> {
    fun no(t: String) = Result.failure<Filled>(IllegalStateException(t))
    if (PhotoFormats.isRaw(p.file)) return no("En una foto RAW aún no se puede: lo revelado no casaría con el relleno.")
    if (e.clones.size >= PhotoClone.LIMIT) return no(FULL)
    return withContext(Dispatchers.Default) {
        val out = AppDisk.caches() + "/borrar.png"; val here = currentCoroutineContext(); val go = { here.isActive }
        try {
            val mask = CloneMask.of(PhotoClone(0f, 0f, l), p.width, p.height, keep = false); val long = max(p.width, p.height); val b = mask.reach
            // Lo que ocupa lo marcado, en píxeles de la foto, y lo de alrededor, que es de donde se copia.
            val x0 = (b[0] * long).coerceIn(0.0, p.width.toDouble()); val y0 = (b[1] * long).coerceIn(0.0, p.height.toDouble()); val x1 = (b[2] * long).coerceIn(0.0, p.width.toDouble()); val y1 = (b[3] * long).coerceIn(0.0, p.height.toDouble())
            if (!mask.seen || x1 - x0 < 1 || y1 - y0 < 1) return@withContext no("No has marcado nada de la foto.")
            val room = max(max(x1 - x0, y1 - y0), max(long * 0.12, 200.0)); val left = max(x0 - room, 0.0); val top = max(y0 - room, 0.0); val wide = min(x1 + room, p.width.toDouble()) - left; val tall = min(y1 + room, p.height.toDouble()) - top
            /** Ese trozo de la foto, [k] veces su tamaño. */
            suspend fun look(k: Double): Look? { val whole = PhotoGeometry.plan(p.width, p.height, PhotoEdit(clones = e.clones), max(1, (long * k).roundToInt())); val kx = whole.width.toDouble() / p.width; val ky = whole.height.toDouble() / p.height
                val l0 = floor(left * kx).toInt(); val t0 = floor(top * ky).toInt(); val w = min(whole.width, ceil((left + wide) * kx).toInt()) - l0; val h = min(whole.height, ceil((top + tall) * ky).toInt()) - t0
                val img = PhotoRenders.one { /* Uno cada vez: el archivo es siempre el mismo y no se acumulan. */ try { if (PhotoEngine.render(PhotoProjects.original(p), PhotoProjects.sourced(p, whole.window(l0, t0, w, h)), 1f, out) != null) null else PhotoProjects.bytesOf(out)?.decodeToImageBitmap() } finally { AppDisk.delete(out) } } ?: return null
                return Look(IntArray(w * h).also { img.readPixels(it); img.release() }, w, h, l0, t0, kx, ky, whole.width, whole.height) }
            fun Look.marked(x: Double, y: Double) = mask.at((this.l + x) / kx / long, (this.t + y) / ky / long) > 0f
            val k = min(1.0, WORK / max(wide, tall)); val few = look(k) ?: return@withContext no(UNREAD); val w = few.w; val h = few.h
            // Un punto de más alrededor: al pasar a más detalle, el borde mira a sus vecinos y ahí aún asoma lo que se quita.
            val core = BooleanArray(w * h) { val x = it % w; val y = it / w; few.marked(x + 0.5, y + 0.5) || k < 1 && (few.marked(x + 0.0, y + 0.0) || few.marked(x + 1.0, y + 0.0) || few.marked(x + 0.0, y + 1.0) || few.marked(x + 1.0, y + 1.0)) }
            val hole = if (k >= 1) core else BooleanArray(w * h) { i -> val x = i % w; val y = i / w; (max(0, y - 1)..min(h - 1, y + 1)).any { b -> (max(0, x - 1)..min(w - 1, x + 1)).any { a -> core[b * w + a] } } }
            if (hole.count { it } > hole.size * 0.6) return@withContext no("Has marcado casi todo y no queda de dónde copiar. Marca solo lo que quieres quitar.")
            val s = HoleFill.solve(few.px, w, h, hole, go) ?: return@withContext no("No hay de dónde copiar alrededor. No ha cambiado nada.")
            // Qué va en cada sitio se decide en pequeño; los puntos salen de la foto con todo su detalle, hasta donde cabe en memoria.
            val fine = min(1.0, sqrt(FINE / (wide * tall))); val sharp = if (fine > k * 1.05) look(fine) ?: return@withContext no(UNREAD) else null; val r = sharp ?: few
            val gap = if (sharp == null) hole else BooleanArray(r.w * r.h) { r.marked(it % r.w + 0.5, it / r.w + 0.5) }
            val full = if (sharp == null) s.px else s.sharper(r.px, r.w, r.h, gap, few.kx / r.kx, r.l * few.kx / r.kx - few.l, few.ky / r.ky, r.t * few.ky / r.ky - few.t, go) ?: return@withContext no(UNREAD)
            // Solo el hueco y un borde, que es la misma foto.
            var a = r.w; var c = r.h; var z = 0; var f = 0; for (i in gap.indices) if (gap[i]) { a = min(a, i % r.w); z = max(z, i % r.w); c = min(c, i / r.w); f = max(f, i / r.w) }
            if (a > z) return@withContext no("No has marcado nada de la foto.")
            a = max(0, a - 8); c = max(0, c - 8); z = min(r.w, z + 9); f = min(r.h, f + 9); val pw = z - a; val ph = f - c
            val bytes = colorImage(pw, ph, IntArray(pw * ph) { full[(c + it / pw) * r.w + a + it % pw] }).let { i -> encodeImage(i, true, 100).also { i.release() } } ?: return@withContext no(NO_ROOM)
            Result.success(Filled(bytes, pw, ph, ((r.l + a) / r.wholeW.toDouble()).toFloat(), ((r.t + c) / r.wholeH.toDouble()).toFloat(), (pw / r.wholeW.toDouble()).toFloat(), (ph / r.wholeH.toDouble()).toFloat()))
        } catch (x: CancellationException) { throw x } catch (x: Exception) { no("No se ha podido rellenar. No ha cambiado nada.") }
    }
}

/** Marcar lo que sobra y borrarlo. [get]: cómo está ahora, aunque este panel ya no se vea. [erase]: rellena y lo pone; devuelve por qué no, o null si ha ido bien. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ErasePanel(p: PhotoProject, e: PhotoEdit, v: EraseView, get: () -> EraseView, onView: (EraseView) -> Unit, change: (PhotoEdit) -> Unit, commit: () -> Unit, erase: suspend (List<ZoneStroke>) -> String?) {
    val view = remember(p.id, e.onlyShape()) { ZoneView(p.width, p.height, e.onlyShape()) }; val some = e.clones.any { it.patch != null }; val run by rememberUpdatedState(erase); val ui = LocalUiContext.current
    // Al salir, o con «Cancelar», se deja de rellenar; lo marcado sigue ahí. Cada vez que se pide lleva su número: la que se dejó no habla por la siguiente.
    fun stop(note: String?) = get().let { onView(it.copy(busy = false, asked = it.asked + 1, note = note)) }
    DisposableEffect(p.id) { onDispose { if (get().busy) stop(null) } }
    LaunchedEffect(p.id, v.asked) { val mine = v.asked; if (v.busy) withContext(ui) { var why: String? = null; var done = false; try { why = run(v.marks); done = true } finally { val now = get(); if (now.busy && now.asked == mine) onView(now.copy(busy = false, note = why ?: if (done) "Hecho. Si no te convence, deshazlo, o marca también un poco más de alrededor." else null, marks = if (done && why == null) emptyList() else now.marks)) } } }
    @Composable fun tell(t: String, tag: String, live: Boolean = false) = Text(t, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(horizontal = 24.dp).then(if (live) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier).testTag(tag))
    if (e.cover >= 0) return tell("Has puesto otra foto en lugar de la tuya. Aquí se borra de la tuya, que queda debajo y no se ve.", "editor-borrar-otra-foto")
    if (PhotoFormats.isRaw(p.file)) return tell("En una foto RAW aún no se puede borrar con relleno. Puedes usar «Clonar».", "editor-borrar-raw")
    val tool = v.tool.takeIf { it == EraseTool.MARK || it == EraseTool.UNMARK && v.marked || it == EraseTool.RESTORE && some } ?: EraseTool.MARK
    if (!v.busy) ToolChips(EraseTool.entries.filter { it == EraseTool.MARK || it == EraseTool.UNMARK && v.marked || it == EraseTool.RESTORE && some }, tool, { it.label }, { "editor-borrar-${it.name.lowercase()}" }, { onView(v.copy(tool = it, note = null)) })
    tell(if (v.busy) "Rellenando el hueco. Si es grande, puede tardar bastante." else v.note ?: when (tool) { EraseTool.RESTORE -> "Pinta para que vuelva lo que borraste. Lo que hayas clonado encima se quita en «Clonar»."; EraseTool.UNMARK -> "Pinta sobre lo marcado que no quieras borrar."; else -> if (v.marked) "Cubre todo lo que quieres quitar, también su sombra, y pulsa «Borrar lo marcado»." else "Pinta encima de lo que quieres quitar." }, "editor-borrar-que", live = true)
    PrimaryButton(if (v.busy) "Rellenando…" else "Borrar lo marcado", { onView(v.copy(busy = true, asked = v.asked + 1, note = null)) }, Modifier.fillMaxWidth().padding(horizontal = 24.dp).testTag("editor-borrar-ya"), enabled = v.marked && !v.busy)
    if (v.busy) { SubtleButton("Cancelar", { stop("Cancelado. Lo marcado sigue ahí.") }, Modifier.heightIn(min = 48.dp).padding(horizontal = 12.dp).testTag("editor-borrar-cancelar"), icon = AllThisIcons.Close); return }
    val size = v.brush(view)
    EditorSlider("Tamaño del pincel", size, ZoneStroke.THIN..ZoneStroke.MAX, "${(size * 200).roundToInt()} %", size, "editor-borrar-tamano", { onView(v.copy(size = it)) }, {}, reset = null)
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        SubtleButton(if (v.hands) "Ocultar los mandos" else "Marcar con mandos", { onView(v.copy(hands = !v.hands, at = if (v.hands) v.at else view.toPhoto(0.5f, 0.5f), note = null)) }, Modifier.heightIn(min = 48.dp).testTag("editor-borrar-mandos"), icon = AllThisIcons.Tune)
        SubtleButton("Quitar las marcas", { onView(v.copy(marks = emptyList(), tool = EraseTool.MARK, note = null)) }, Modifier.heightIn(min = 48.dp).testTag("editor-borrar-limpiar"), icon = AllThisIcons.Close, enabled = v.marks.isNotEmpty())
        SubtleButton("Recuperar todo lo borrado", { change(e.copy(clones = e.clones.filter { it.patch == null })); commit(); onView(v.copy(tool = EraseTool.MARK, note = null)) }, Modifier.heightIn(min = 48.dp).testTag("editor-borrar-quitar"), icon = AllThisIcons.Undo, enabled = some)
    }
    // Lo mismo sin arrastrar, para VoiceOver o para ir fino.
    if (v.hands && tool != EraseTool.RESTORE) { val (x, y) = view.seenAt(v.at); fun pct(a: Float) = "${(a * 100).roundToInt()} %"
        fun to(a: Float, b: Float) { val (m, n) = view.toPhoto(a, b); onView(v.copy(at = m.coerceIn(0f, 1f) to n.coerceIn(0f, 1f), note = null)) }
        EditorSlider("Izquierda o derecha", x, 0f..1f, pct(x), 0.5f, "editor-borrar-x", { to(it, y) }, {}, reset = null, step = 0.01f)
        EditorSlider("Arriba o abajo", y, 0f..1f, pct(y), 0.5f, "editor-borrar-y", { to(x, it) }, {}, reset = null, step = 0.01f)
        SubtleButton(if (tool == EraseTool.UNMARK) "Desmarcar aquí" else "Marcar aquí", { val (m, n) = view.toPhoto(x, y); val dot = ZoneStroke(ZoneStroke.at(m.coerceIn(0f, 1f), n.coerceIn(0f, 1f)), size, 0f, tool == EraseTool.UNMARK).clamped(); onView(if (v.marks.size >= ZoneStroke.LIMIT) v.copy(note = CROWDED) else v.copy(marks = v.marks + dot, note = null)) }, Modifier.heightIn(min = 48.dp).padding(horizontal = 12.dp).testTag("editor-borrar-aqui"), icon = AllThisIcons.Add) }
    tell("Copia de lo que hay alrededor: va bien en cielo, agua, paredes, hierba o arena. Si el hueco corta una cara, unas letras, una curva grande o un dibujo regular, se nota. No reconoce lo que había detrás. En fotos muy grandes, un hueco enorme puede quedar algo menos nítido. El original no cambia.", "editor-borrar-limite")
}

/** El dedo sobre la foto: marca, desmarca o recupera. */
@Composable
internal fun EraseOverlay(p: PhotoProject, e: PhotoEdit, img: ImageBitmap, v: EraseView, onView: (EraseView) -> Unit, now: () -> PhotoEdit, change: (PhotoEdit) -> Unit, commit: () -> Unit, modifier: Modifier) {
    val view = remember(p.id, e.onlyShape()) { ZoneView(p.width, p.height, e.onlyShape()) }
    if (v.tool == EraseTool.RESTORE && !v.busy && e.clones.any { it.patch != null }) return CloneOverlay(p, e, img, CloneView(CloneTool.RESTORE, v.brush(view)), { onView(v.copy(note = it.note)) }, now, change, commit, modifier, fills = true)
    val see by rememberUpdatedState(view); val how by rememberUpdatedState(v); val say by rememberUpdatedState(onView); val covered by rememberUpdatedState(e.cover >= 0 || PhotoFormats.isRaw(p.file)); val back = LocalBackOverrides.current; var finger by remember(p.id) { mutableStateOf<Offset?>(null) }
    Canvas(modifier.graphicsLayer(alpha = 0.55f, compositingStrategy = CompositingStrategy.Offscreen).testTag("editor-borrar-marcas")) { clipRect { for (s in v.marks) { val c = if (s.erase) Color.Transparent else Color(0xFFFF3B30); val mode = if (s.erase) BlendMode.Clear else BlendMode.SrcOver; var last: Offset? = null
        for (i in 0 until s.count) { val (x, y) = view.toView(s.points[i * 2] / ZoneStroke.UNIT.toFloat(), s.points[i * 2 + 1] / ZoneStroke.UNIT.toFloat()); val o = Offset(x * this.size.width, y * this.size.height); val r = view.radius(s.size, x, y) * this.size.width; drawCircle(c, r, o, blendMode = mode); last?.let { drawLine(c, it, o, r * 2, StrokeCap.Round, blendMode = mode) }; last = o } } } }
    Canvas(modifier.testTag("editor-borrar-dibujo").pointerInput(p.id) { awaitEachGesture { try {
        val down = awaitFirstDown(requireUnconsumed = false); if (covered) return@awaitEachGesture
        down.consume(); back.busy = true; if (how.busy) { rest(); return@awaitEachGesture }
        fun spot(o: Offset) = see.toPhoto(o.x / size.width, o.y / size.height)
        val was = how.marks; val off = how.tool == EraseTool.UNMARK && how.marked; val maker = StrokeMaker(p.width, p.height, how.brush(see), 0f, off); var full = false
        fun dab(o: Offset): Boolean { if (how.busy) return false; finger = o; val (x, y) = spot(o); if (maker.add(x, y)) { if (was.size + maker.strokes.size > ZoneStroke.LIMIT) { full = true; return false }; say(how.copy(marks = was + maker.strokes)) }; return true }
        var on = dab(down.position); while (on) { val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break; if (c.pressed && c.positionChanged() && !dab(c.position)) on = false; c.consume(); if (!c.pressed) break }
        if (!how.busy) say(how.copy(note = if (full) CROWDED else null)); if (full) { finger = null; rest() }
    } finally { finger = null; back.busy = false } } }) {
        val f = finger; val o = f ?: if (v.hands && !v.busy) view.seenAt(v.at).let { (x, y) -> Offset(x * size.width, y * size.height) } else null
        clipRect { if (o != null) ring(o, view.radius(v.brush(view), o.x / size.width, o.y / size.height) * size.width) }; if (f != null) magnify(img, f)
    }
}
