package com.allthis.ios.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.LocalBackOverrides
import com.allthis.ios.OverrideBack
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.BrushMask
import com.allthis.ios.data.CutBox
import com.allthis.ios.data.CutEdge
import com.allthis.ios.data.CutMask
import com.allthis.ios.data.CutStep
import com.allthis.ios.data.DesignItem
import com.allthis.ios.data.PageZoom
import com.allthis.ios.data.PhotoCuts
import com.allthis.ios.data.PhotoEdit
import com.allthis.ios.data.PhotoEngine
import com.allthis.ios.data.PhotoFinder
import com.allthis.ios.data.PhotoGeometry
import com.allthis.ios.data.PhotoProjects
import com.allthis.ios.data.PhotoRenders
import com.allthis.ios.data.PhotoThings
import com.allthis.ios.data.Store
import com.allthis.ios.data.StrokeMaker
import com.allthis.ios.data.ThingsView
import com.allthis.ios.data.ZoneStroke
import com.allthis.ios.data.ZoneView
import com.allthis.ios.data.cutTo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

// Fotomontaje, bloques M1 y M2: la pantalla donde se recorta una foto puesta en un diseño, encima de otra foto o de un vídeo.

/** Lo que está haciendo la pantalla. Mientras tanto no se pinta. */
internal enum class CutJob(val says: String) {
    OPEN("Abriendo la foto…"), PERSON("Buscando personas…"), OBJECT("Buscando objetos…"), SUBJECT("Buscando el sujeto…"), JOIN("Juntando los objetos…"), INVERT("Dando la vuelta a la selección…"), LASSO("Marcando lo rodeado…"), SETTLE("Un momento…"), USE("Guardando el recorte…");
    val finds get() = this == PERSON || this == OBJECT || this == SUBJECT
}

/** Con qué se marca. */
internal enum class CutTool(val label: String) { BRUSH("Pincel"), LASSO("Lazo"), EDGE("Borde") }

/** El recorte a medias de [item], de [id]. Hasta «Usar el recorte» no cambia nada en el proyecto. */
@Stable
internal class CutDesk(val id: String, val item: DesignItem) {
    val photo = item.image!!.copy(cut = null)
    var shot by mutableStateOf<ImageBitmap?>(null)
    private var steps by mutableStateOf(listOf(CutStep())); private var at by mutableStateOf(0)
    val now: CutStep get() = steps[at]
    /** Con el trazo que se está pintando. */
    var live by mutableStateOf<CutStep?>(null)
    /** Lo que se ve de la foto ahora, en pequeño. */
    var mask by mutableStateOf<ImageBitmap?>(null)
    /** La foto con el color del borde limpio, si se ha pedido. */
    var tidy by mutableStateOf<ImageBitmap?>(null)
    var job by mutableStateOf<CutJob?>(CutJob.OPEN); private set
    /** Qué ha fallado y por qué. */
    var failed by mutableStateOf<Pair<CutJob, String>?>(null)
    var note by mutableStateOf<String?>(null)
    var tool by mutableStateOf(CutTool.BRUSH)
    /** Lo que se está rodeando, en partes de la foto: x, y, x, y… Al soltar, se marca. */
    var loop by mutableStateOf(emptyList<Float>())
    /** Ya rodeado y sin marcar todavía: si AllThis se bloquea a la mitad, se marca al volver. */
    var ringed by mutableStateOf<List<Float>?>(null)
    var erase by mutableStateOf(false); var size by mutableStateOf(0.045f); var soft by mutableStateOf(0.3f)
    /** Pintar con mandos, en [spot]: un punto de la foto, de 0 a 1. */
    var hands by mutableStateOf(false); var spot by mutableStateOf(0.5f to 0.5f)
    fun hands(on: Boolean) { val z = view; if (on && z != null) spot = ((z.vw / 2 - z.x) / z.width).coerceIn(0f, 1f) to ((z.vh / 2 - z.y) / z.height).coerceIn(0f, 1f); hands = on }
    /** Con la foto ampliada, si el círculo se sale de la vista, la foto lo sigue. */
    fun aim(x: Float, y: Float) { spot = x to y; val z = view ?: return; val px = z.x + x * z.width; val py = z.y + y * z.height
        if (px < 0 || py < 0 || px > z.vw || py > z.vh) view = z.zoom(1f, dx = z.vw / 2 - px, dy = z.vh / 2 - py) }
    /** Nada a medias: se puede marcar. */
    val ready get() = job == null && shot != null && !things.picking && !loose && ringed == null
    fun dab() { if (!ready || live != null || erase && now.blank) return; /* Nunca fuera de la vista. */ aim(spot.first, spot.second); push(now.copy(strokes = now.strokes + ZoneStroke(ZoneStroke.at(spot.first, spot.second), size, soft, erase).clamped())) }
    /** Acercar o alejar con los botones: con los mandos, hacia el círculo. */
    fun near(by: Float) { val z = view ?: return; if (!hands || tool != CutTool.BRUSH) { view = z.zoom(by); return }; view = z.zoom(by, z.x + spot.first * z.width, z.y + spot.second * z.height); aim(spot.first, spot.second) }
    /** Ver solo lo que quedará, sin lo demás en tenue. */
    var result by mutableStateOf(false)
    var view by mutableStateOf<PageZoom?>(null)
    var things by mutableStateOf(ThingsUi()); private set
    val canUndo get() = at > 0; val canRedo get() = at < steps.lastIndex
    /** Hay algo que se perdería al salir. */
    val changed get() = at > 0 || lost
    /** Se han olvidado los pasos más antiguos: aunque se deshaga todo, sigue habiendo algo marcado. */
    private var lost by mutableStateOf(false)
    /** Ya se ha leído el recorte que tenía: al volver tras un bloqueo solo falta la foto. */
    var opened = false; private set
    fun open(s: CutStep) { steps = listOf(s); at = 0; lost = false; opened = true }
    /** Al volver a verse. */
    fun wake() { if (shot == null && job == null) job = CutJob.OPEN }
    /** Deja de verse, quizá solo mientras AllThis está bloqueada: lo marcado se conserva y lo que ocupa mucho se vuelve a abrir. */
    fun rest() { live = null; loop = emptyList(); job = null; shot = null; mask = null; tidy = null; things.stop() }
    /** Se ha acabado con él. */
    fun end() { steps = listOf(CutStep()); at = 0; lost = false; ringed = null; things = ThingsUi() }
    /** Limpiar el color del borde va aparte de lo marcado: sigue puesto con lo que se marque después. */
    fun push(q: CutStep, clean: Boolean = now.clean) { live = null; note = null; val s = q.copy(clean = clean); if (s == now) return; val all = steps.take(at + 1) + s; var l = all.takeLast(MOST)
        // Cada selección entera ocupa unos megas: se olvidan las más antiguas.
        while (l.mapNotNull { it.base }.distinctBy { it.data }.size > AREAS) l = l.drop(1)
        if (l.size < all.size) lost = true; steps = l; at = l.lastIndex }
    /** Con el borde de ahora no queda nada: ese paso sobra. */
    fun unedge() { val s = now.copy(edge = CutEdge()); if (at > 0 && steps[at - 1] == s) { steps = steps.filterIndexed { i, _ -> i != at }; at-- } else settle(s) }
    /** Lo mismo con otra forma de guardarlo: no es un paso. */
    fun settle(s: CutStep) { steps = steps.mapIndexed { i, o -> if (i == at) s.copy(clean = o.clean) else o } }
    /** El borde del paso de ahora. Mientras se ajusta es un solo paso; sin cambio, ninguno. */
    fun edge(e: CutEdge) { live = null; val s = now.copy(edge = e); if (s == now) return
        if (now.edge.none || at == 0 || steps[at - 1].clean != now.clean) push(s) else if (steps[at - 1] == s) { steps = steps.take(at); at-- } else { steps = steps.take(at) + s; at = steps.lastIndex } }
    /** Hay que juntarlo todo en una máscara: al dejar de ajustar el borde, para que lo que se pinte después no se mueva con él, y con muchos trazos. */
    val loose get() = tool != CutTool.EDGE && !now.edge.none || now.strokes.size > CROWD
    fun undo() { if (canUndo) { at--; failed = null } }
    fun redo() { if (canRedo) { at++; failed = null } }
    fun start(j: CutJob) { failed = null; note = null; things.stop(); job = j }
    fun fail(j: CutJob, why: String) { failed = j to why }
    fun stop() { job = null }
    /** Se conserva lo elegido hasta juntarlo. */
    fun joining() { failed = null; note = null; job = CutJob.JOIN }
    private companion object { const val MOST = 60; const val AREAS = 12; /** Con tantos trazos seguidos, pintar iría a tirones: se juntan. */ const val CROWD = ZoneStroke.LIMIT / 2 }
}

private val plain = PhotoEdit()

/** Hace lo que pide [CutDesk.job], siempre fuera del hilo de la pantalla. */
@Composable
private fun CutWork(d: CutDesk, use: (String, CutBox) -> Unit) {
    val main = LocalUiContext.current; val put by rememberUpdatedState(use); val w = d.photo.width; val h = d.photo.height
    LaunchedEffect(d, d.job) { val j = d.job ?: return@LaunchedEffect; withContext(main) {
        when (j) {
            CutJob.OPEN -> {
                val b = PhotoRenders.one { DesignImages.load(d.id, d.photo, 2048.coerceAtMost(max(w, h))) }
                if (b == null) d.fail(j, "No se puede leer esta foto ahora. No ha cambiado nada.") else {
                    val had = d.item.cut?.takeIf { !d.opened }?.let { PhotoRenders.look { DesignImages.cutFile(d.id, d.item.image!!)?.let { c -> c.area.takeIf { it.readable }?.let { CutStep(it, clean = c.clean) } } } }
                    if (!d.opened) { d.open(had ?: CutStep()); if (d.item.cut != null && had == null) d.note = "No se puede leer el recorte que tenía. Puedes hacer otro o quitarlo." }
                    d.shot = b
                }
            }
            CutJob.PERSON, CutJob.SUBJECT, CutJob.OBJECT -> {
                val had = d.things.found.takeIf { j == CutJob.OBJECT }; /* Uno por búsqueda: la que se cancela tarda en acabar y borra el suyo. */ val out = AppDisk.caches() + "/recorte-${d.id}-${Store.now()}-${(1000..9999).random()}.jpg"
                if (had != null) d.things.begin(had) else try {
                    val bad = PhotoRenders.one { runCatching { PhotoEngine.render(DesignImages.folder(d.id, d.photo) + "/" + d.photo.file, PhotoGeometry.plan(w, h, plain, PhotoProjects.PROXY_SIDE), 0.95f, out) }.getOrElse { "No se ha podido preparar la foto." } }
                    if (bad != null) d.fail(j, bad)
                    else if (j == CutJob.OBJECT) { val (t, why) = PhotoRenders.look { PhotoProjects.findThings(out) { isActive } }; if (t == null) d.fail(j, why ?: PhotoThings.NOTHING) else d.things.begin(t) }
                    else { val (a, why) = PhotoRenders.look { PhotoProjects.findArea(out, j == CutJob.PERSON) }; if (a == null) d.fail(j, why ?: "No se ha encontrado nada.") else d.push(CutStep(a)) }
                } finally { AppDisk.delete(out) }
            }
            CutJob.JOIN -> { val l = d.things.found?.areas.orEmpty(); val on = d.things.chosen.sorted(); val a = apart { PhotoThings.join(on.mapNotNull(l::getOrNull)) }; val still = d.things.adding; d.things.stop(); if (!still) Unit else if (a == null) d.fail(CutJob.OBJECT, "No se ha podido usar lo elegido.") else d.push(CutStep(a)) }
            CutJob.INVERT -> { val s = d.now; val a = apart { CutMask(s, w, h).bake(invert = true) }; if (a == null) d.note = "Está toda la foto a la vista: al revés no quedaría nada." else d.push(CutStep(a)) }
            CutJob.LASSO -> { val s = d.now; val l = d.ringed.orEmpty(); val out = d.erase; val a = apart { CutMask(s, w, h).lasso(l, out) }; d.ringed = null; if (a == null) d.note = if (out) "Así no quedaría nada a la vista." else SMALL_LOOP else d.push(CutStep(a)) }
            CutJob.SETTLE -> { val s = d.now; val a = apart { CutMask(s, w, h).bake() }; if (a != null) d.settle(CutStep(a)) else if (s.edge.none) d.settle(CutStep()) else { d.unedge(); d.note = "Con ese borde no quedaba casi nada a la vista. Se ha dejado como estaba." } }
            CutJob.USE -> {
                val s = d.now; val done = apart { (if (s.strokes.isEmpty() && s.edge.none) s.base else CutMask(s, w, h).bake())?.let { a -> CutBox.of(a)?.let { a to it } } }
                if (done == null) d.note = if (s.edge.none) SMALL else "Con ese borde no queda casi nada a la vista. Muévelo menos hacia dentro o suavízalo menos." else {
                    val file = apart { PhotoCuts.write(DesignImages.folder(d.id, d.photo), done.first, s.clean) }
                    if (file == null) d.fail(j, "No se ha podido guardar el recorte (¿falta espacio?). Sigue aquí: puedes reintentarlo.") else { d.stop(); put(file, done.second); return@withContext }
                }
            }
        }
        if (d.job == j) d.stop()
    } }
    // Los objetos encontrados, tal como se ven, y lo elegido entre ellos.
    val t = d.things.found
    LaunchedEffect(d, d.things.picking, t) { if (d.things.picking && t != null) withContext(main) { d.view = d.view?.zoom(0.01f); d.things.show(plain, d.things.view?.second ?: PhotoRenders.look { ThingsView.of(t, ZoneView(w, h, plain)) }) } }
    LaunchedEffect(d, d.things.adding) { if (d.things.adding) d.joining() }
    LaunchedEffect(d, d.loose, d.ringed, d.now, d.job, d.shot != null) { if (d.job == null && d.shot != null) { if (d.ringed != null) d.start(CutJob.LASSO) else if (d.loose) d.start(CutJob.SETTLE) } }
    // Lo que se ve se rehace al pintar; si llegan varios puntos mientras tanto, solo cuenta el último.
    LaunchedEffect(d) { withContext(main) {
        snapshotFlow { (d.live ?: d.now) to (d.live == null) }.conflate().collect { (s, still) ->
            // Mientras se arrastra el borde, con la mitad de detalle: así sigue al dedo.
            val k = (if (!still && !s.edge.none) MASK / 2 else MASK) / max(w, h).toFloat(); val tw = (w * k).roundToInt().coerceAtLeast(1); val th = (h * k).roundToInt().coerceAtLeast(1)
            val new = withContext(Dispatchers.Default) { alphaImage(tw, th, CutMask(s, w, h).alpha(tw, th)) }; val was = d.mask; d.mask = new
            // La anterior se suelta cuando ya no se está dibujando.
            if (was != null) { repeat(2) { withFrameNanos { } }; was.release() }
        }
    } }
    // Los colores del borde van aparte, porque tardan más: al soltar. Mientras se pinta siguen los de antes, y lo que se pinta fuera de ellos se ve tal cual.
    LaunchedEffect(d) { withContext(main) {
        snapshotFlow { if (d.live != null) null else d.now to d.shot }.collectLatest { q ->
            val (s, shot) = q ?: return@collectLatest; val was = d.tidy
            if (!s.clean || shot == null) d.tidy = null else {
                var made: ImageBitmap? = null
                try { withContext(Dispatchers.Default) { made = DesignImages.cleaned(shot) { a, b -> CutMask(s, w, h).alpha(a, b) } }; d.tidy = made; made = null } finally { made?.release() }
            }
            if (was != null) { repeat(2) { withFrameNanos { } }; was.release() }
        }
    } }
}
private const val MASK = 1024
/** Cuánto acerca la lupa, sobre lo que ya se ve. */
private const val LENS = 2.5f
private const val SMALL_LOOP = "Rodea con el dedo lo que quieras, sin levantarlo."
private const val SMALL = "Lo que se ve es demasiado pequeño. Pinta un poco más."
/** Fuera del hilo de la pantalla y sin esperar a una búsqueda cancelada, que no se puede interrumpir. */
private suspend fun <T> apart(f: () -> T): T = withContext(Dispatchers.Default) { f() }

/** Recortar la foto [item] del proyecto [id]. [use] recibe cómo cambia: el recorte nuevo, u otra vez entera. */
@Composable
internal fun CutScreen(id: String, item: DesignItem, onBack: () -> Unit, use: ((DesignItem) -> DesignItem) -> Unit) {
    // Sigue tras un bloqueo de AllThis, con lo que se llevara marcado.
    val d = rememberField(CutDesk(id, item), false, id, item.id, item.file).value; var ask by remember(d) { mutableStateOf(false) }
    // Si mientras tanto se ha puesto otra foto en ese sitio, este recorte no es suyo.
    fun set(file: String?, b: CutBox) { d.end(); use { if (it.file == d.photo.file) it.cutTo(file, b) else it } }
    CutWork(d) { f, b -> set(f, b) }
    DisposableEffect(d) { BrushMask.opened(); d.wake(); onDispose { d.rest(); BrushMask.closed() } }
    fun leave() { if (d.things.picking) d.things.stop() else if (d.job?.finds == true) d.stop() else if (d.changed) ask = true else { d.end(); onBack() } }
    OverrideBack { leave() }
    if (ask) AlertDialog({ ask = false }, title = { Text("¿Salir sin usar el recorte?") }, text = { Text("Lo que has marcado se pierde. La foto se queda como estaba.") },
        confirmButton = { TextButton({ ask = false }, Modifier.testTag("recorte-seguir")) { Text("Seguir recortando") } }, dismissButton = { TextButton({ ask = false; d.end(); onBack() }, Modifier.testTag("recorte-salir")) { Text("Salir") } })
    Column(Modifier.fillMaxSize().testTag("recorte")) {
        ScreenTopBar("Recortar", ::leave)
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val wide = maxWidth > maxHeight * 1.25f; val most = maxHeight * 0.46f
            val foot: @Composable () -> Unit = { if (!d.things.picking) PrimaryButton("Usar el recorte", { d.start(CutJob.USE) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).testTag("recorte-usar"), enabled = d.job == null && d.shot != null && !d.now.blank) }
            if (wide) Row(Modifier.fillMaxSize()) { CutCanvas(d, Modifier.weight(1f).fillMaxHeight()); Column(Modifier.weight(1f).fillMaxHeight()) { if (!d.things.picking) CutTools(d); CutPanel(d, Modifier.weight(1f)) { set(null, CutBox.ALL) }; foot() } }
            else Column(Modifier.fillMaxSize()) { CutCanvas(d, Modifier.weight(1f).fillMaxWidth()); if (!d.things.picking) CutTools(d); CutPanel(d, Modifier.heightIn(max = most)) { set(null, CutBox.ALL) }; foot() }
        }
    }
}

/** Deshacer, acercar y ver cómo queda: siempre a mano, debajo de la foto. */
@Composable
private fun CutTools(d: CutDesk) = Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
    val free = d.job == null && d.shot != null && !d.things.picking; val z = d.view
    EditorAction(AllThisIcons.Undo, "Deshacer", d::undo, Modifier.testTag("recorte-deshacer"), enabled = free && d.canUndo)
    EditorAction(AllThisIcons.Undo, "Rehacer", d::redo, Modifier.testTag("recorte-rehacer"), enabled = free && d.canRedo, mirrored = true)
    EditorAction(Icons.Outlined.ZoomOut, "Alejar", { d.near(1 / 1.6f) }, Modifier.testTag("recorte-alejar"), enabled = free && z != null && z.scale > 1f)
    EditorAction(Icons.Outlined.ZoomIn, "Acercar", { d.near(1.6f) }, Modifier.testTag("recorte-acercar"), enabled = free && z != null && z.scale < PageZoom.MOST)
    Toggle("Ver cómo queda", d.result, "recorte-ver") { d.result = !d.result }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CutPanel(d: CutDesk, modifier: Modifier, whole: () -> Unit) = Column(modifier.verticalScroll(/* Al pasar de elegir objetos a lo demás se empieza arriba. */ key(d.things.picking) { rememberScrollState() }).padding(vertical = 6.dp).testTag("recorte-panel"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
    if (d.things.picking) { ThingsPanel(plain, d.things, room = true); return@Column }
    val free = d.job == null && d.shot != null; val soft = Modifier.padding(horizontal = 24.dp)
    d.job?.takeIf { it != CutJob.SETTLE }?.let { j -> FlowRow(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(20.dp), color = AllThisColors.Sage, strokeWidth = 2.dp)
        Text(j.says, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("recorte-haciendo"))
        if (j.finds) SubtleButton("Cancelar", d::stop, Modifier.heightIn(min = 48.dp).testTag("recorte-cancelar"))
    } }
    d.failed?.let { (j, why) -> Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp)) {
        Text(why, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("recorte-error"))
        SubtleButton("Reintentar", { d.start(j) }, Modifier.heightIn(min = 48.dp).testTag("recorte-reintentar"), enabled = d.job == null)
    } }
    d.note?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = soft.semantics { liveRegion = LiveRegionMode.Polite }.testTag("recorte-nota")) }
    // Lo que busca el iPhone, solo donde existe.
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (PhotoFinder.available) listOf(Triple("Persona", "Buscar personas", CutJob.PERSON), Triple("Objeto", "Buscar objetos", CutJob.OBJECT), Triple("Lo principal", "Buscar lo que más destaca", CutJob.SUBJECT)).forEach { (label, says, j) ->
            SubtleButton(label, { d.start(j) }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = says }.testTag("recorte-buscar-${j.name.lowercase()}"), icon = AllThisIcons.Search, enabled = free) }
        SubtleButton("Al revés", { d.start(CutJob.INVERT) }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Al revés: ver lo que ahora no se ve" }.testTag("recorte-invertir"), icon = AllThisIcons.Swap, enabled = free)
    }
    ToolChips(CutTool.entries, d.tool, { it.label }, { "recorte-h-${it.name.lowercase()}" }, { d.tool = it; d.live = null })
    if (d.tool == CutTool.EDGE) return@Column CutEdgePanel(d, free, soft)
    val lasso = d.tool == CutTool.LASSO
    ToolChips(listOf(false, true), d.erase, { if (it) (if (lasso) "Quitar" else "Borrar") else if (lasso) "Añadir" else "Pintar" }, { if (it) "recorte-borrar" else "recorte-pintar" }, { d.erase = it })
    val empty = d.now.blank && d.live == null
    Text(if (lasso) (if (d.erase) "Rodea con el dedo lo que sobre. Al soltar, se cierra solo." else "Rodea con el dedo lo que quieras conservar. Al soltar, se cierra solo.")
        else if (d.hands && d.erase && d.now.blank) "Aún no hay nada que borrar. Elige Pintar."
        else if (d.hands) "Lleva el círculo a su sitio con los mandos y toca «" + (if (d.erase) "Borrar" else "Pintar") + " aquí». El dedo sigue pintando."
        else if (empty) "Pinta con el dedo lo que quieras conservar" + (if (PhotoFinder.available) ", o deja que el iPhone lo busque." else ".") else if (d.erase) "Pasa el dedo por lo que sobre. Con dos dedos acercas la foto." else "Pasa el dedo por lo que falte. Con dos dedos acercas la foto.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = soft.testTag("recorte-ayuda"))
    if (!lasso) {
        EditorSlider("Tamaño del pincel", d.size, ZoneStroke.MIN..0.15f, thick(d.size), d.size, "recorte-tamano", { d.size = it }, {}, reset = null, step = if (d.size < 0.0099f) 0.001f else 0.005f)
        EditorSlider("Borde del pincel", d.soft, 0f..1f, "${(d.soft * 100).roundToInt()} %", 0.3f, "recorte-suave", { d.soft = it }, {}, reset = null, step = 0.05f)
        BrushHands(d.hands, d.spot.first, d.spot.second, d.erase, "recorte", d.ready && !(d.erase && d.now.blank), d::hands, d::aim, if (d.size < 0.0099f) 0.002f else 0.01f, d::dab)
    }
    if (d.item.cut != null) SubtleButton("Quitar el recorte y ver la foto entera", whole, Modifier.heightIn(min = 48.dp).padding(horizontal = 12.dp).testTag("recorte-quitar"), enabled = d.job == null)
}

/** El ancho del pincel. En los finos se ven las décimas. */
private fun thick(size: Float) = (size * 2000).roundToInt().let { if (it >= 20 || it % 10 == 0) "${(it + 5) / 10} %" else "${it / 10},${it % 10} %" }

/** Mover y suavizar el borde de todo lo marcado. Aquí el dedo solo mueve la foto. */
@Composable
private fun CutEdgePanel(d: CutDesk, free: Boolean, soft: Modifier) {
    val on = free && !d.now.blank; val e = (d.live ?: d.now).edge
    Text(if (d.now.blank) "Marca antes lo que quieras conservar." else "Hacia dentro quita el resto de fondo que se ve alrededor. Suavizar lo funde con lo que haya detrás.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = soft.testTag("recorte-ayuda"))
    fun put(n: CutEdge) { if (on) d.live = d.now.copy(edge = n) }
    val done = { d.live?.let { d.edge(it.edge) }; Unit }
    val g = (e.grow / CutEdge.GROW * 100).roundToInt()
    EditorSlider("Mover el borde", e.grow, -CutEdge.GROW..CutEdge.GROW, if (g == 0) "Sin cambio" else if (g < 0) "${-g} hacia dentro" else "$g hacia fuera", 0f, "recorte-borde", { put(e.copy(grow = if (kotlin.math.abs(it) < CutEdge.GROW / 200) 0f else it)) }, done, enabled = on, step = CutEdge.GROW / 50)
    EditorSlider("Suavizar el borde", e.blur, 0f..CutEdge.BLUR, "${(e.blur / CutEdge.BLUR * 100).roundToInt()} %", 0f, "recorte-difuminar", { put(e.copy(blur = if (it < CutEdge.BLUR / 200) 0f else it)) }, done, enabled = on, step = CutEdge.BLUR / 50)
    if (d.now.blank) return
    Box(soft) { Toggle("Limpiar el color", d.now.clean, "recorte-limpiar", enabled = on) { d.push(d.now, !d.now.clean) } }
    Text("Si en el borde se nota el color del fondo de antes, lo tapa con los colores de dentro.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = soft)
}

/** La foto entera: lo que se queda, a la vista; lo demás, en tenue. */
@Composable
private fun CutCanvas(d: CutDesk, modifier: Modifier) = Box(modifier.padding(horizontal = 12.dp, vertical = 4.dp).onSizeChanged { s ->
    if (s.width > 0 && s.height > 0) { val w = s.width.toFloat(); val h = s.height.toFloat(); d.view = d.view?.resized(w, h) ?: PageZoom.whole(w, h, d.photo.width.toFloat(), d.photo.height.toFloat()) }
}) {
    val back = LocalBackOverrides.current; var finger by remember(d) { mutableStateOf<Offset?>(null) }
    Canvas(Modifier.fillMaxSize().testTag("recorte-dibujo").semantics { contentDescription = "La foto que se recorta. Con un dedo se marca; con dos se acerca." }.pointerInput(d) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false); if (!d.ready) return@awaitEachGesture
            val s0 = d.now; val tool = d.tool; val loop = mutableListOf<Float>(); var last = Offset.Unspecified; val maker = StrokeMaker(d.photo.width, d.photo.height, d.size, d.soft, d.erase); var began = false; /* Con el borde, un dedo mueve la foto. */ var pinch = tool == CutTool.EDGE; var far = 0f; val near = 24.dp.toPx()
            fun dab(o: Offset) { val z = d.view ?: return
                finger = o; if (tool == CutTool.LASSO) { if (last != Offset.Unspecified && (o - last).getDistance() < 3) return; last = o; loop += (o.x - z.x) / z.width; loop += (o.y - z.y) / z.height; d.loop = loop.toList(); return }
                if (maker.add((o.x - z.x) / z.width, (o.y - z.y) / z.height)) d.live = s0.copy(strokes = s0.strokes + maker.strokes) }
            try {
                back.busy = true
                do {
                    val ev = awaitPointerEvent()
                    // El segundo dedo suele llegar un poco después: lo poco pintado hasta entonces no cuenta.
                    if (!pinch && far < near && ev.changes.count { it.pressed } > 1) { pinch = true; d.live = null; d.loop = emptyList(); finger = null }
                    if (pinch) { val c = ev.calculateCentroid(); val by = ev.calculateZoom(); val pan = ev.calculatePan(); if (c != Offset.Unspecified) d.view = d.view?.zoom(by, c.x - pan.x, c.y - pan.y, pan.x, pan.y); ev.changes.forEach { it.consume() }; continue }
                    val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                    if (c.pressed && c.positionChanged()) { far = max(far, (c.position - down.position).getDistance()); if (began || far > viewConfiguration.touchSlop / 2) { if (!began) dab(down.position); began = true; dab(c.position) } }
                    c.consume(); if (!c.pressed) break
                } while (ev.changes.any { it.pressed })
                if (!pinch && tool == CutTool.LASSO) { if (!began || loop.size < 6 || far < near / 2) d.note = SMALL_LOOP else if (d.erase && s0.blank) d.note = "Aún no hay nada marcado que quitar." else if (d.now === s0 && d.job == null) { d.note = null; d.ringed = loop.toList() } }
                else if (!pinch) { if (!began) dab(down.position); val s = d.live; if (s != null && d.now === s0) d.push(s) }
            } finally { if (tool != CutTool.EDGE) d.live = null; d.loop = emptyList(); finger = null; back.busy = false }
        }
    }) {
        val whole = d.view ?: return@Canvas; val shot = d.shot ?: return@Canvas; val q = FilterQuality.Medium
        /** La foto con lo marcado, colocada en [z]. */
        fun photo(z: PageZoom) { val at = IntOffset(z.x.roundToInt(), z.y.roundToInt()); val dst = IntSize(z.width.roundToInt().coerceAtLeast(1), z.height.roundToInt().coerceAtLeast(1))
            clipRect(maxOf(0f, at.x.toFloat()), maxOf(0f, at.y.toFloat()), minOf(size.width, (at.x + dst.width).toFloat()), minOf(size.height, (at.y + dst.height).toFloat())) {
                checks()
                if (d.things.picking) { drawImage(shot, dstOffset = at, dstSize = dst, filterQuality = q); return@clipRect }
                if (!d.result) { drawImage(shot, dstOffset = at, dstSize = dst, filterQuality = q, alpha = 0.3f); drawRect(Color.Black, alpha = 0.25f) }
                val m = d.mask ?: return@clipRect
                drawIntoCanvas { it.saveLayer(Rect(Offset.Zero, size), Paint()) }
                drawImage(d.tidy ?: shot, dstOffset = at, dstSize = dst, filterQuality = q); drawImage(m, dstOffset = at, dstSize = dst, filterQuality = FilterQuality.Low, blendMode = BlendMode.DstIn)
                drawIntoCanvas { it.restore() }
            }
        }
        /** Y encima, por dónde va el dedo. */
        fun marks(z: PageZoom, tip: Offset?) {
            val l = d.ringed ?: d.loop
            if (l.size >= 4) { val p = Path().apply { for (i in 0 until l.size / 2) { val x = z.x + l[i * 2] * z.width; val y = z.y + l[i * 2 + 1] * z.height; if (i == 0) moveTo(x, y) else lineTo(x, y) } }
            val o = Offset(z.x + l[0] * z.width, z.y + l[1] * z.height); val e = Offset(z.x + l[l.size - 2] * z.width, z.y + l.last() * z.height); val dots = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()))
            roundJoins(); for ((c, t) in listOf(Color.Black.copy(alpha = 0.55f) to 4.dp.toPx(), Color.White to 2.dp.toPx())) { drawPath(p, c, style = Stroke(t, join = StrokeJoin.Round, cap = StrokeCap.Round)); drawLine(c, e, o, t, pathEffect = dots) } }
            tip?.takeIf { d.tool == CutTool.BRUSH }?.let { f -> ring(f, d.size * max(z.width, z.height)) }
        }
        photo(whole); marks(whole, finger ?: if (d.hands && !d.things.picking) Offset(whole.x + d.spot.first * whole.width, whole.y + d.spot.second * whole.height) else null)
        // La lupa: lo que tapa el dedo, más grande, en la esquina donde no está.
        finger?.let { f -> val r = minOf(56.dp.toPx(), size.width * 0.22f, size.height * 0.3f); val gap = 8.dp.toPx(); val c = Offset(if (f.x < r * 2 + gap * 5 && f.y < r * 2 + gap * 5) size.width - r - gap else r + gap, r + gap)
            val near = PageZoom(whole.vw, whole.vh, whole.iw, whole.ih, whole.scale * LENS, c.x - (f.x - whole.x) * LENS, c.y - (f.y - whole.y) * LENS)
            clipPath(Path().apply { addOval(Rect(c, r)) }) { drawRect(Color(0xFF101010)); photo(near); marks(near, c); if (d.tool == CutTool.LASSO) for ((k, w) in listOf(Color.Black.copy(alpha = 0.55f) to 3.dp.toPx(), Color.White to 1.5.dp.toPx())) { val a = 6.dp.toPx(); drawLine(k, c - Offset(a, 0f), c + Offset(a, 0f), w); drawLine(k, c - Offset(0f, a), c + Offset(0f, a), w) } }
            drawCircle(Color.Black.copy(alpha = 0.5f), r, c, style = Stroke(4.dp.toPx())); drawCircle(Color.White, r, c, style = Stroke(2.dp.toPx())) }
    }
    val z = d.view
    if (d.things.picking && z != null) with(LocalDensity.current) { ThingsOverlay(plain, d.things, Modifier.offset { IntOffset(z.x.roundToInt(), z.y.roundToInt()) }.size(z.width.toDp(), z.height.toDp())) }
}
