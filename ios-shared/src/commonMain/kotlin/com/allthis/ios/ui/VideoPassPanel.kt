package com.allthis.ios.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.PassKind
import com.allthis.ios.data.PassPaint
import com.allthis.ios.data.VideoPass
import com.allthis.ios.data.VideoTime
import com.allthis.ios.data.passedAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import kotlin.math.sin

/** El dibujo de cada transición: dos paisajes inventados, a mitad de camino. Lo calcula el mismo código que la describe, así que no puede enseñar otra cosa. */
internal object PassArt {
    const val W = 72; const val H = 48
    /** Un atardecer con el sol, y un mar por la mañana. */
    fun old(u: Float, v: Float): Int { val x = (u - 0.68f) * 1.5f; val y = v - 0.4f; return if (v > 0.72f + 0.1f * sin(u * 7)) 0x4A2545 else if (x * x + y * y < 0.03f) 0xFFE9A8 else blend(0xF2643D, 0xFFC26B, v / 0.75f) }
    fun new(u: Float, v: Float): Int = if (v > 0.62f + 0.025f * sin(u * 24)) blend(0x1B7FA6, 0x0D4A73, (v - 0.6f) * 2.5f) else if (v > 0.36f + kotlin.math.abs(u - 0.32f) * 0.9f) 0x2F6B57 else blend(0x8FD3F0, 0xDDF3F7, v / 0.6f)
    private fun blend(a: Int, b: Int, k: Float): Int { val t = k.coerceIn(0f, 1f); fun c(s: Int) = (((a shr s) and 255) + (((b shr s) and 255) - ((a shr s) and 255)) * t).roundToInt()
        return (c(16) shl 16) or (c(8) shl 8) or c(0) }
    fun pixels(p: VideoPass, at: Float, w: Int = W, h: Int = H): IntArray { val k = PassPaint(p.step(at, w / h.toFloat()), w / h.toFloat(), ::old, ::new); return IntArray(w * h) { i -> k.at((i % w + 0.5f) / w, (i / w + 0.5f) / h) } }
    fun image(p: VideoPass, at: Float = MIDDLE): ImageBitmap = bitmap(pixels(p, at), W, H)
    fun bitmap(px: IntArray, w: Int, h: Int): ImageBitmap { val out = ImageBitmap(w, h); val c = androidx.compose.ui.graphics.Canvas(out); val ink = Paint().apply { isAntiAlias = false }
        for (y in 0 until h) { var x = 0; while (x < w) { val v = px[y * w + x]; var e = x + 1; while (e < w && px[y * w + e] == v) e++; ink.color = Color(0xFF000000.toInt() or v); c.drawRect(Rect(x.toFloat(), y.toFloat(), e.toFloat(), y + 1f), ink); x = e } }
        return out }
    /** Las ya hechas: se guardan mientras AllThis esté abierta, y se hacen fuera del hilo de la pantalla. */
    private val done = mutableStateMapOf<Pair<PassKind, com.allthis.ios.data.PassWay>, ImageBitmap>()
    @Composable
    fun of(p: VideoPass): ImageBitmap? { val key = p.kind to p.way; val ui = LocalUiContext.current; LaunchedEffect(key) { if (key !in done) { val x = withContext(Dispatchers.Default) { image(p) }; withContext(ui) { done[key] = x } } }; return done[key] }
    /** Un poco antes de la mitad se distinguen mejor unas de otras. */
    private const val MIDDLE = 0.42f
}

/** Cómo se pasa de un trozo al siguiente. Al elegir una se ve en el vídeo, un poco antes y un poco después. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PassPanel(desk: VideoDesk) {
    val i = desk.joint; val ui = LocalUiContext.current; if (i == null) return Aside("Hacen falta al menos dos trozos. Añade otro vídeo, o divide este.", "transicion-sin-corte")
    val e = desk.edit; val p = e.clips[i].pass; val n = e.clips.size; val lap = e.laps[i]; var watching by remember(desk) { mutableStateOf(false) }
    LaunchedEffect(watching) { if (watching) withContext(ui) { snapshotFlow { !desk.playing || desk.joint?.let { desk.at >= desk.edit.start(it) + desk.edit.laps[it] + VideoDesk.AROUND } != false }.first { it }; if (watching) { watching = false; if (desk.playing) desk.showJoint() } } }
    DisposableEffect(desk) { onDispose { if (watching) desk.pause() } }
    fun watch() { watching = false; desk.watchJoint(); watching = desk.playing }
    fun choose(v: VideoPass?) { watching = false; desk.passTo(v); if (v != null) watch() }
    PassChoices(p, ::choose, desk::stretch) { desk.settle(); desk.showJoint() }
    if (p != null) { fun say(t: Long) = passSays(t)
        Aside((if (lap == 0L) "Aquí no cabe: uno de los dos trozos es demasiado corto. El corte queda seco." else if (lap < p.length - VideoTime.SECOND / 20) "Se queda en ${say(lap)}: los trozos son cortos." else "Los dos trozos se ven y se oyen a la vez durante ${say(lap)}.") + " El vídeo entero dura ${VideoTime.text(e.duration)}" + (if (lap > 0) ", ${say(lap)} menos que con el corte seco." else "."), "transicion-total")
    }
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        Text("Del trozo $i al ${i + 1}", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.testTag("transicion-donde"))
        if (n > 2) { SubtleButton("Anterior", { watching = false; desk.join(i - 1) }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Ir al corte anterior" }.testTag("transicion-antes"), icon = AllThisIcons.ChevronLeft, enabled = i > 1)
            SubtleButton("Siguiente", { watching = false; desk.join(i + 1) }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Ir al corte siguiente" }.testTag("transicion-despues"), icon = AllThisIcons.ChevronRight, enabled = i < n - 1) }
        if (p != null) SubtleButton(if (watching) "Parar" else "Ver", { if (watching) { watching = false; desk.pause(); desk.showJoint() } else watch() }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = if (watching) "Parar" else "Ver la transición" }.testTag("transicion-ver"), icon = if (watching) AllThisIcons.Pause else AllThisIcons.Play)
        if (n > 2) SubtleButton("Igual en todos", { watching = false; desk.passEverywhere(p) }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = if (p == null) "Quitar las transiciones de todos los cortes" else "Poner la misma en todos los cortes" }.testTag("transicion-todos"), enabled = e.passedAll(p).clips.drop(1) != e.clips.drop(1))
    }
}

/** «0,6 s». */
internal fun passSays(t: Long) = VideoTime.text(t).substringAfter(':').removePrefix("0") + " s"

/** Todas las transiciones y, con una elegida, hacia dónde va y cuánto dura. [stretch]: mientras se mueve la duración; [done], al soltarla. */
@Composable
internal fun PassChoices(p: VideoPass?, choose: (VideoPass?) -> Unit, stretch: (Long) -> Unit, done: () -> Unit) {
    val row = rememberScrollState(); var spot by remember { mutableStateOf<IntRange?>(null) }; val ui = LocalUiContext.current; val edge = with(LocalDensity.current) { 16.dp.roundToPx() }
    // La elegida, a la vista: se mueve solo la fila, no el panel.
    LaunchedEffect(p?.kind, spot, row.viewportSize) { spot?.let { s -> if (row.viewportSize > 0 && (s.first < row.value || s.last > row.value + row.viewportSize)) withContext(ui) { row.animateScrollTo(if (s.first < row.value) s.first - edge else s.last + edge - row.viewportSize) } } }
    val chosen = Modifier.onPlaced { c -> val x = c.positionInParent().x.roundToInt() + edge; spot = x..x + c.size.width }
    Row(Modifier.fillMaxWidth().horizontalScroll(row).padding(horizontal = 16.dp).testTag("transiciones"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PassTile(null, p == null, if (p == null) chosen else Modifier) { choose(null) }
        PassKind.entries.forEach { k -> val v = (if (p?.kind == k) p else VideoPass(k, p?.length ?: VideoPass.FIRST, p?.way ?: com.allthis.ios.data.PassWay.LEFT)).clamped(); PassTile(v, p?.kind == k, if (p?.kind == k) chosen else Modifier) { choose(v) } }
    }
    if (p == null) return
    if (p.kind.ways.isNotEmpty()) ToolChips(p.kind.ways, p.way, { if (p.kind == PassKind.DOORS) (if (it.x != 0) "A los lados" else "Arriba y abajo") else it.label }, { "transicion-hacia-${it.name.lowercase()}" }, { choose(p.copy(way = it)) })
    val s = VideoTime.SECOND.toFloat()
    EditorSlider("Duración", p.length / s, VideoPass.SHORTEST / s..VideoPass.LONGEST / s, passSays(p.length), VideoPass.FIRST / s, "transicion-dura", { v -> stretch((v * 10).roundToInt() * (VideoTime.SECOND / 10)) }, done, reset = "Normal", resetLabel = "Duración normal", step = 0.1f)
}

@Composable
private fun PassTile(p: VideoPass?, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val name = p?.kind?.label ?: "Ninguna"
    // Al abrir y al pasar a otro corte, la elegida se ve.
    Column(modifier.widthIn(min = 88.dp, max = 130.dp).studioKey(on).pressable(onClick = onClick).semantics(mergeDescendants = true) { contentDescription = name; role = Role.Button; selected = on }.padding(8.dp).testTag("transicion-${p?.kind?.name?.lowercase() ?: "ninguna"}"),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        val m = Modifier.size(72.dp, 48.dp).clip(RoundedCornerShape(8.dp)); val soft = AllThisColors.InkSoft
        if (p == null) Canvas(m) { drawRect(Color.Black.copy(alpha = 0.35f)); drawLine(soft, Offset(size.width * 0.35f, size.height * 0.75f), Offset(size.width * 0.65f, size.height * 0.25f), 2.dp.toPx()); drawCircle(soft, size.height * 0.36f, style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx())) }
        else PassArt.of(p).let { if (it == null) Canvas(m) { drawRect(Color.Black.copy(alpha = 0.35f)) } else Image(it, null, m, contentScale = androidx.compose.ui.layout.ContentScale.FillBounds, filterQuality = FilterQuality.Low) }
        UpTo(1.5f) { Text(name, style = MaterialTheme.typography.labelSmall, color = AllThisColors.Ink, textAlign = TextAlign.Center, maxLines = 2) }
    }
}
