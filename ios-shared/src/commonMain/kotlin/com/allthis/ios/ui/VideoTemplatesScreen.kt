package com.allthis.ios.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.WordText
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.Radii
import com.allthis.ios.OverrideBack
import com.allthis.ios.data.DesignKitData
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.DesignTemplates
import com.allthis.ios.data.DesignTones
import com.allthis.ios.data.Designs
import com.allthis.ios.data.ReelSort
import com.allthis.ios.data.VideoPass
import com.allthis.ios.data.VideoPicker
import com.allthis.ios.data.VideoPlan
import com.allthis.ios.data.VideoShelf
import com.allthis.ios.data.VideoTemplate
import com.allthis.ios.data.VideoTime
import com.allthis.ios.data.boxOf
import com.allthis.ios.data.moves
import com.allthis.ios.data.over
import com.allthis.ios.data.sheet
import com.allthis.ios.data.shownAt
import com.allthis.ios.data.step
import kotlinx.coroutines.withContext

private const val ALL = "Todas"

/** Los colores con los que se ve: los de una combinación o los de «Mi estilo». */
private fun VideoTemplate.toned(palette: String, kit: DesignKitData?): DesignTones = if (palette == MINE) kit?.tones() ?: tones else Designs.palettes.firstOrNull { it.first == palette }?.second?.let(::DesignTones) ?: tones
private fun VideoTemplate.dressed(palette: String, kit: DesignKitData?): DesignPage = if (palette == MINE && kit != null) kit.on(this) else page(toned(palette, kit))

/** Plantillas de vídeo: buscar una, verla moverse, probar colores y hacer el montaje con los vídeos que se elijan. */
@Composable
fun VideoTemplatesScreen(open: (String) -> Unit, onBack: () -> Unit) {
    var query by rememberField(""); var filter by rememberField(ALL); var chosen by rememberField<VideoTemplate?>(null)
    val measurer = rememberTextMeasurer(cacheSize = 32); val grid = rememberLazyGridState(); val kit = rememberKit().getOrNull()?.takeIf { it.dresses }
    val ui = LocalUiContext.current; val main = mainContext(); val shelf by remember { VideoShelf.state }.collectOnUi()
    // Solo se abre sola la que se ha pedido aquí y sin nada que leer. Si AllThis se ha bloqueado mientras llegaba, se ofrece.
    var asked by remember { mutableStateOf(false) }; fun enter(id: String) { VideoShelf.seen(); VideoShelf.say(null); open(id) }
    LaunchedEffect(shelf.made) { withContext(ui) { shelf.made?.let { val now = asked && shelf.message == null; asked = false; if (now) enter(it) } } }
    DisposableEffect(Unit) { onDispose { if (VideoShelf.state.value.made == null) VideoShelf.say(null) } }

    chosen?.let { t ->
        OverrideBack { chosen = null }
        return ReelPreview(t, kit, measurer, shelf, ::enter, { chosen = null; VideoShelf.say(null) }) { page, files -> asked = true; VideoShelf.pick(null, files, main, t.shots.size, { t.edit(it, page) }) { t.name } }
    }

    val list = VideoTemplate.find(query, ReelSort.entries.firstOrNull { it.label == filter })
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Plantillas de vídeo", onBack, icon = AllThisIcons.Video)
        LazyVerticalGrid(GridCells.Fixed(if (LocalDensity.current.fontScale >= 1.4f) 1 else 2), Modifier.fillMaxSize().testTag("reels-lista"), grid, contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item(key = "buscar", span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    AllThisTextField(query, { query = it.take(60) }, "Buscar", Modifier.fillMaxWidth().testTag("reels-buscar"), placeholder = "viaje, receta, cumpleaños…", leading = AllThisIcons.Search)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { (listOf(ALL) + ReelSort.entries.map { it.label }).forEach { f -> Toggle(f, f == filter, "reels-${DesignTemplates.plain(f)}") { filter = f } } }
                    Text("Verticales, con sus tiempos, transiciones y textos. Pones tus vídeos y todo se puede cambiar después.", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                    Bringing(shelf, ::enter)
                }
            }
            if (list.isEmpty()) item(key = "nada", span = { GridItemSpan(maxLineSpan) }) { EmptyState(AllThisIcons.Search, "Ninguna coincide", "Prueba con otra palabra o elige «Todas».", Modifier.fillMaxWidth().testTag("reels-vacio")) }
            items(list, key = { it.id }) { t ->
                AllThisCard(Modifier.fillMaxWidth().testTag("reel-${t.id}"), contentPadding = PaddingValues(10.dp), onClick = { chosen = t }) {
                    Box(Modifier.fillMaxWidth().aspectRatio(0.8f).clip(RoundedCornerShape(Radii.md)).background(AllThisColors.SurfaceSubtle).padding(6.dp)) { DesignPreview(remember(t) { DesignDraw.fitted(t.cover(t.page(), t.tones), measurer) }, { null }, Modifier.fillMaxSize()) }
                    WordText(t.name, style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, maxLines = 2, modifier = Modifier.padding(top = 6.dp))
                    Text(t.sizes(), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                }
            }
        }
    }
}

private fun VideoTemplate.sizes() = (if (shots.size == 1) "1 vídeo" else "${shots.size} vídeos") + " · ${VideoTime.text(duration)}"
/** El primer plano, ya con todo puesto, sobre un paisaje inventado. */
private fun VideoTemplate.cover(page: DesignPage, tones: DesignTones): DesignPage { val on = cues.filter { it.shot == 0 }.flatMap { it.items }.mapNotNull { page.items.getOrNull(it) }; return on.fold(VideoTemplate.scene(0, tones)) { p, i -> p.plus(i.copy(group = 0)) } }

/** Cómo va lo que se está trayendo, y lo que haya que decir. */
@Composable
private fun Bringing(shelf: VideoShelf.State, open: (String) -> Unit) {
    val mine = shelf.busy && shelf.id == null
    if (shelf.busy) Say(if (mine) bringing(shelf) else "Se están trayendo archivos a un proyecto.", "reels-trayendo")
    if (mine && shelf.receiving > 0) SubtleButton("Cancelar", { VideoPicker.cancel() }, Modifier.heightIn(min = 48.dp).testTag("reels-cancelar"))
    shelf.message?.let { Say(it, "reels-mensaje") }
    shelf.made?.let { id -> Say("Tu vídeo ya está hecho.", "reels-hecho"); SubtleButton("Abrir el vídeo", { open(id) }, Modifier.heightIn(min = 48.dp).testTag("reels-abrir")) }
}
@Composable
private fun Say(text: String, tag: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag(tag))

/** La plantilla en grande: se reproduce, se prueba con otros colores y se eligen los vídeos. Hasta que llegan no se crea nada. */
@Composable
private fun ReelPreview(t: VideoTemplate, kit: DesignKitData?, measurer: TextMeasurer, shelf: VideoShelf.State, open: (String) -> Unit, close: () -> Unit, use: (DesignPage, files: Boolean) -> Unit) {
    var palette by rememberField(t.palette, false, t.id); val page = remember(t, palette, kit) { DesignDraw.fitted(t.dressed(palette, kit), measurer) }; val tones = t.toned(palette, kit)
    val end = t.duration; var at by remember(t) { mutableStateOf(t.rest) }; var playing by remember(t) { mutableStateOf(false) }; val ui = LocalUiContext.current
    LaunchedEffect(playing) { if (playing) withContext(ui) { var last = -1L
        while (playing) withFrameNanos { now -> if (last >= 0) { at = (at + (now - last) * VideoTime.SECOND / 1_000_000_000L).coerceAtMost(end); if (at >= end) playing = false }; last = now } } }
    val edit = remember(t, page) { t.edit(t.samples, page) }; val n = edit.at(at)?.first ?: 0; val scale = LocalDensity.current.fontScale; val said = shelf.busy || shelf.message != null || shelf.made != null
    // Si no caben los mandos y una muestra que se vea, se desplaza.
    BoxWithConstraints(Modifier.fillMaxSize()) { val big = scale >= 1.4f || maxHeight < 420.dp + (if (said) 300.dp else 200.dp) * scale
    Column(Modifier.fillMaxSize().then(if (big) Modifier.verticalScroll(rememberScrollState()) else Modifier)) {
        ScreenTopBar(t.name, close)
        if (said) Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { Bringing(shelf, open) }
        Box((if (big) Modifier.height(if (scale >= 1.4f) 340.dp else 280.dp) else Modifier.weight(1f)).fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
            ReelView(t, page, tones, at, Modifier.aspectRatio(9f / 16f, matchHeightConstraintsFirst = true).clip(RoundedCornerShape(Radii.md)).semantics(mergeDescendants = true) { contentDescription = "Muestra de ${t.name}, vídeo ${n + 1} de ${t.shots.size}, con los colores $palette" }.testTag("reel-vista")) }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            EditorAction(if (playing) AllThisIcons.Pause else AllThisIcons.Play, if (playing) "Parar" else "Reproducir", { if (playing) playing = false else { if (at >= end || at == t.rest) at = 0; playing = true } }, Modifier.testTag("reel-reproducir"))
            Slider(at.toFloat(), { playing = false; at = it.toLong().coerceIn(0, end) }, Modifier.weight(1f).heightIn(min = 48.dp).padding(horizontal = 8.dp).semantics { contentDescription = "Posición de la muestra"; stateDescription = VideoTime.spoken(at) }.testTag("reel-posicion"), valueRange = 0f..end.toFloat(),
                colors = SliderDefaults.colors(thumbColor = AllThisColors.SageDark, activeTrackColor = AllThisColors.Sage, inactiveTrackColor = AllThisColors.Outline))
        }
        val s = t.shots[n]; val how = listOfNotNull("Vídeo ${n + 1} de ${t.shots.size}", VideoTime.text(edit.clips[n].length), s.enters?.takeIf { n > 0 }?.let { "entra con «${it.kind.label}»" }, s.fx?.kind?.let { "efecto «${it.label}»" }).joinToString(" · ")
        Text(how, style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.padding(horizontal = 16.dp).testTag("reel-plano"))
        Text("Los paisajes son dibujos: ahí van tus vídeos." + if (t.shots.any { it.fx != null }) " Los efectos se ven al abrirla." else "", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp))
        PaletteRow(t.palette, kit, palette) { palette = it }
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PrimaryButton(if (t.shots.size == 1) "Elegir el vídeo" else "Elegir hasta ${t.shots.size} vídeos", { playing = false; use(page, false) }, Modifier.fillMaxWidth().testTag("reel-usar"), enabled = !shelf.busy, icon = AllThisIcons.Add)
            if (!shelf.busy) SubtleButton("Desde Archivos", { playing = false; use(page, true) }, Modifier.heightIn(min = 48.dp).testTag("reel-archivos"))
            if (t.shots.size > 1) Text("Con menos vídeos, se repiten: por otro momento, si son largos. Cada uno se puede cambiar después.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(bottom = 10.dp))
        }
    } }
}

/** Dónde se para al abrirla: con lo del primer plano ya puesto. */
private val VideoTemplate.rest: Long get() = (edit(samples).let { e -> e.start(1).coerceAtMost(e.duration) } * 3 / 4)

/** La plantilla en el momento [at]: los paisajes con sus transiciones y, encima, los textos como se moverán en el vídeo. */
@Composable
internal fun ReelView(t: VideoTemplate, page: DesignPage, tones: DesignTones, at: Long, modifier: Modifier) {
    val edit = remember(t, page) { t.edit(t.samples, page) }; val plan = remember(edit) { VideoPlan.of(edit, t.samples)!! }; val sheet = remember(edit) { edit.sheet(plan) }; val overs = remember(edit) { edit.over(plan.frame, sheet) }
    val fonts = LocalFontFamilyResolver.current; val ui = LocalUiContext.current; val m = rememberTextMeasurer(cacheSize = 32)
    val key = listOf(tones.ink, tones.strong, tones.mid, tones.soft, tones.paper); val scenes = remember(t, key) { List(t.shots.size) { VideoTemplate.scene(it, tones) } }
    // Son manchas de color: en pequeño se ven igual y seis no pesan nada.
    val drawn by produceState<List<ImageBitmap>>(emptyList(), t, key) { withContext(ui) { value = scenes.map { PagePasses.sheet(it, 270, 480, emptyMap(), fonts) } } }
    val shown = edit.shownAt(at.coerceIn(0, t.duration - 1), plan.frame); val i = edit.at(shown)?.first ?: 0; val lap = edit.laps[i]; val into = shown - edit.start(i)
    Box(modifier) {
        val now = drawn.getOrNull(i); val old = drawn.getOrNull(i - 1); val pass = edit.clips[i].pass
        if (now == null) DesignPreview(scenes[i], { null }, Modifier.fillMaxSize())
        else if (pass != null && old != null && into < lap) PageCrossing(old, now, pass.step(((into + plan.frame / 2) / lap.toDouble()).toFloat(), plan.width / plan.height.toFloat()), Modifier.fillMaxSize())
        else Image(now, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
        val live = overs.filter { shown >= it.start && shown < it.start + it.length }.associateBy { it.id }; val poses: LayerPoses = { x -> live[x.id]?.takeIf { it.moves(shown, plan.frame) }?.let { o -> val b = sheet.boxOf(x.id); Triple(o.step(shown, plan.frame)!!, (b.left + b.right) / 2, (b.top + b.bottom) / 2) } }
        DesignOver(sheet.copy(items = sheet.items.filter { it.id in live }), { null }, 0.dp, m, Modifier.fillMaxSize(), poses)
    }
}
