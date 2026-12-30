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
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.FxKind
import com.allthis.ios.data.FxPaint
import com.allthis.ios.data.FxSort
import com.allthis.ios.data.VideoFx
import com.allthis.ios.data.VideoTime
import com.allthis.ios.data.fxAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** La muestra de cada efecto: el mismo paisaje inventado de las transiciones, con lo que el efecto hace de verdad en un momento en el que se note. */
internal object FxArt {
    const val W = 108; const val H = 72
    fun moment(k: FxKind): Long { val s = VideoTime.SECOND; return when (k) { FxKind.FLASH -> s * 7 / 10; FxKind.PULSE -> s / 20; FxKind.SCAN -> s * 5 / 2; FxKind.GLITCH -> (0L..60).map { it * s / 9 + s / 18 }.first { VideoFx(k).step(it, 1.5f).slips.isNotEmpty() }; else -> s * 2 / 5 } }
    fun pixels(f: VideoFx, t: Long, w: Int = W, h: Int = H): IntArray { val p = FxPaint(f.step(t, w / h.toFloat()), w, h, img = PassArt::old); return IntArray(w * h) { i -> p.at((i % w + 0.5f) / w, (i / w + 0.5f) / h) } }
    private val done = mutableStateMapOf<FxKind, ImageBitmap>()
    @Composable
    fun of(k: FxKind): ImageBitmap? { val ui = LocalUiContext.current; LaunchedEffect(k) { if (k !in done) { val x = withContext(Dispatchers.Default) { PassArt.bitmap(pixels(VideoFx(k, 1f), moment(k)), W, H) }; withContext(ui) { done[k] = x } } }; return done[k] }
}

/** Reproduce un rato para ver lo que se está eligiendo y vuelve a donde estaba la marca. */
internal class Taste(private val desk: VideoDesk) {
    /** Hasta dónde se reproduce y a dónde se vuelve; null si no, o si la puso en marcha otro mando. */
    var watching by mutableStateOf<Pair<Long, Long>?>(null)
    fun play(from: () -> Pair<Long, Long>?) { val back = watching?.second; watching = null; if (!desk.playing) watching = from()?.let { it.first to (back ?: it.second) } }
    fun stop() { val back = watching?.second; watching = null; if (back != null) desk.seek(back) else desk.pause() }
    /** Si estaba en marcha por esto, se para. */
    fun rest() { if (watching != null) stop() }
}
@Composable
internal fun rememberTaste(desk: VideoDesk): Taste { val t = remember(desk) { Taste(desk) }; val ui = LocalUiContext.current; val w = t.watching
    LaunchedEffect(w) { if (w != null) withContext(ui) { snapshotFlow { !desk.playing || desk.at >= w.first }.first { it }; if (t.watching == w) { t.watching = null; if (desk.playing) desk.seek(w.second) } } }
    DisposableEffect(desk) { onDispose { if (t.watching != null) desk.pause() } }; return t }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FxPanel(desk: VideoDesk) {
    val c = desk.clip ?: return Aside("Añade un vídeo para ponerle un efecto."); val x = c.fx ?: VideoFx(); val k = x.kind
    var sort by remember(desk) { mutableStateOf(k?.sort ?: FxSort.LIGHT) }; val taste = rememberTaste(desk)
    fun set(f: (VideoFx) -> VideoFx) = desk.tune { it.copy(fx = f(it.fx ?: VideoFx())) }
    fun watch(on: Boolean) = if (on) taste.play { desk.watchClip() } else taste.stop()
    // Los que se mueven, parados no se entienden: al elegir uno, el vídeo sigue.
    fun choose(n: FxKind?) { taste.rest(); set { it.with(n) }; desk.settle(); if (n?.moves == true) watch(true) }
    ToolChips(FxSort.entries, sort, { it.label }, { "efectos-${it.name.lowercase()}" }, { sort = it })
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp).testTag("efectos"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FxTile(null, k == null) { choose(null) }
        FxKind.entries.filter { it.sort == sort }.forEach { n -> FxTile(n, k == n) { choose(n) } }
    }
    if (k != null && k.sort != sort) Aside("Puesto: ${k.label}.", "efecto-puesto")
    if (k?.amounts == true) EditorSlider("Intensidad", x.amount, VideoFx.LEAST..1f, "${(x.amount * 100).roundToInt()} %", VideoFx.AMOUNT, "efecto-intensidad", { v -> set { it.copy(amount = v) } }, desk::settle, reset = "Al 80 %", resetLabel = "Intensidad al 80 %")
    if (k?.moves == true) EditorSlider("Ritmo", x.pace, VideoFx.SLOW..VideoFx.FAST, times(x.pace), 1f, "efecto-ritmo", { v -> set { it.copy(pace = (v * 20).roundToInt() / 20f) } }, desk::settle, reset = "Normal", resetLabel = "Ritmo normal")
    EditorSlider("Grano", x.grain, 0f..1f, "${(x.grain * 100).roundToInt()}", 0f, "efecto-grano", { v -> set { it.copy(grain = v) } }, desk::settle)
    EditorSlider("Bordes oscuros", x.vignette, 0f..1f, "${(x.vignette * 100).roundToInt()}", 0f, "efecto-bordes", { v -> set { it.copy(vignette = v) } }, desk::settle)
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SubtleButton(if (desk.playing) "Parar" else "Ver", { watch(!desk.playing) }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = if (desk.playing) "Parar" else "Ver el efecto" }.testTag("efecto-ver"), icon = if (desk.playing) AllThisIcons.Pause else AllThisIcons.Play)
        if (k?.random == true) SubtleButton("Otra disposición", { set { it.copy(seed = it.seed + 7) }; desk.settle() }, Modifier.heightIn(min = 48.dp).testTag("efecto-otra"), icon = AllThisIcons.Refresh)
    }
    Aside("Dura lo que el trozo. Para ponerlo solo en un momento, divide el vídeo antes." + if (k == FxKind.FLASH) " Los destellos seguidos pueden molestar a personas con epilepsia: aquí nunca pasan de dos por segundo." else "", "efecto-nota")
    Whom(desk, "efecto", desk.edit.fxAll(desk.current) == desk.edit) { e, i -> e.fxAll(i) }
}

@Composable
private fun FxTile(k: FxKind?, on: Boolean, onClick: () -> Unit) {
    val name = k?.label ?: "Ninguno"; val ui = LocalUiContext.current; val near = remember { BringIntoViewRequester() }
    LaunchedEffect(on) { if (on) withContext(ui) { near.bringIntoView() } }
    Column(Modifier.bringIntoViewRequester(near).widthIn(min = 88.dp, max = 130.dp).studioKey(on).pressable(onClick = onClick).semantics(mergeDescendants = true) { contentDescription = name; role = Role.Button; selected = on }.padding(8.dp).testTag("efecto-${k?.name?.lowercase() ?: "ninguno"}"),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        val m = Modifier.size(72.dp, 48.dp).clip(RoundedCornerShape(8.dp)); val soft = AllThisColors.InkSoft; val img = k?.let { FxArt.of(it) }
        if (img != null) Image(img, null, m, contentScale = ContentScale.FillBounds, filterQuality = FilterQuality.Medium)
        else Canvas(m) { drawRect(Color.Black.copy(alpha = 0.35f)); if (k == null) { drawLine(soft, Offset(size.width * 0.35f, size.height * 0.75f), Offset(size.width * 0.65f, size.height * 0.25f), 2.dp.toPx()); drawCircle(soft, size.height * 0.36f, style = Stroke(2.dp.toPx())) } }
        UpTo(1.5f) { Text(name, style = MaterialTheme.typography.labelSmall, color = AllThisColors.Ink, textAlign = TextAlign.Center, maxLines = 2) }
    }
}
