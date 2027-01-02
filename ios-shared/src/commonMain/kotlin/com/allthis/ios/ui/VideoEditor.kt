package com.allthis.ios.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.LastPage
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.Radii
import com.allthis.ios.OverrideBack
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.Device
import com.allthis.ios.data.ExportState
import com.allthis.ios.data.PhotoExporter
import com.allthis.ios.data.VideoExport
import com.allthis.ios.data.VideoFrames
import com.allthis.ios.data.VideoPicker
import com.allthis.ios.data.VideoProjects
import com.allthis.ios.data.VideoRequest
import com.allthis.ios.data.VideoClip
import com.allthis.ios.data.VideoShelf
import com.allthis.ios.data.VideoSource
import com.allthis.ios.data.VideoSpot
import com.allthis.ios.data.VideoTime
import com.allthis.ios.data.ArtKind
import com.allthis.ios.data.DesignItem
import com.allthis.ios.data.bent
import com.allthis.ios.data.DesignSpot
import com.allthis.ios.data.OverPlace
import com.allthis.ios.data.PhotoBacks
import com.allthis.ios.data.PhotoPlace
import com.allthis.ios.data.PhotoProjects
import com.allthis.ios.data.ZonePhoto
import com.allthis.ios.data.Designs
import com.allthis.ios.data.VideoLayers
import com.allthis.ios.data.usedColors
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.rememberTextMeasurer
import com.allthis.ios.data.soundOf
import com.allthis.ios.data.motionOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

@Composable
fun VideoEditorScreen(id: String, onBack: () -> Unit) {
    var look by remember(id) { mutableStateOf(0) }; val (entry, stillUnsaved) = remember(id, look) { VideoProjects.open(id) }
    val loaded = entry.project
    if (loaded != null && entry.lost.isNotEmpty()) return VideoMissing(entry, loaded, { look++ }, onBack)
    if (loaded == null || entry.problem != null) {
        Column(Modifier.fillMaxSize()) {
            ScreenTopBar("Editor de vídeo", onBack)
            EmptyState(AllThisIcons.Warning, "No se puede abrir este proyecto", "${entry.problem ?: "No se encuentra"}. No se ha borrado ni cambiado nada.", Modifier.fillMaxWidth().testTag("video-problema"))
        }
        return
    }
    // Lo que ya no usa ningún paso se quita al abrir, cuando no hay nada a medias.
    val desk = remember(id) { VideoDesk(if (stillUnsaved == null && !PhotoExporter.busy && PhotoBacks.state.value.adding != id && VideoShelf.state.value.let { !it.busy || it.id != id }) VideoProjects.tidy(loaded) else loaded, stillUnsaved) }
    val start = remember(id) { StudioStart.take(id) }; var place by rememberField(VideoPlace.of(start?.tab), false, id); val tab = place.tab
    /** Lo que llegue va al final, no detrás del trozo que se ve. */
    var last by rememberField(false, false, id); var full by rememberField(false, false, id); val band = remember(id) { TimelineView() }
    var ask by rememberField(VideoRequest(), false, id)
    var askLeave by remember(id) { mutableStateOf(false) }
    /** El cambio de formato que se está colocando. */
    var reframing by rememberField<com.allthis.ios.data.VideoReframe?>(null, false, id)
    var color by rememberField(ColorView(), false, id); var part by rememberField(VideoColorPart.FILTERS, false, id); val looks = remember(id) { LooksUi() }
    val ui = LocalUiContext.current; val main = mainContext()
    val layerView = rememberField(LayerView(), false, id).value; val measurer = rememberTextMeasurer(cacheSize = 32); val fonts = LocalFontFamilyResolver.current
    val layers = remember(id, layerView, measurer) { LayerDesk(layerView, measurer, { desk.sheet }, { desk.sketch }, desk::ink, desk::settle, VideoLayers.LIMIT, "un vídeo", desk::twin) }
    // Tras deshacer puede que lo elegido ya no exista.
    LaunchedEffect(desk.project.history) { withContext(ui) { layers.tidy() } }
    val shelf by VideoShelf.state.collectOnUi(); val voice = remember(id) { VideoVoice(desk, main) }; VoiceKeeper(desk, voice)
    fun over(i: DesignItem? = null, logo: Boolean = false, paste: DesignItem? = null) = OverPlace(DesignSpot(i?.id, i?.file, logo = logo, paste = paste), desk.spotted)
    /** Se puede traer algo: ni está llegando otra cosa ni se está grabando. */
    val free = !shelf.busy && !voice.on
    /** El subtítulo que se está escribiendo. */
    var saying by rememberField<Saying?>(null, false, id); val files = rememberField(CaptionFiles(), false, id).value; AtScreenEnd(files::close)
    val exports by PhotoExporter.states.collectOnUi(); val export = exports[id]

    fun leave() {
        voice.finish()
        desk.pause(); desk.settle()
        // Si no se pudo guardar, se intenta otra vez y, si sigue sin poderse, se pregunta antes de salir.
        if (desk.saveError != null) desk.retrySave()
        if (desk.saveError != null) askLeave = true else onBack()
    }
    /** A otro sitio del editor: lo que estaba a medias se guarda y se vuelve a ver como queda. */
    fun to(p: VideoPlace) { voice.finish(); desk.settle(); desk.compare(false); if (p.row != VideoRow.LAYER) layers.drop(); if (p.row != VideoRow.TOP) desk.raise(null); if (p.row != VideoRow.TALK) desk.speak(null); desk.calm(); place = p }
    /** A las herramientas de lo que va encima, sin soltar lo elegido. Un vídeo elegido antes dejaría su marco en la imagen y el dedo lo movería a él. */
    fun toLayer() { desk.raise(null); desk.speak(null); place = VideoPlace(VideoRow.LAYER) }
    fun add(files: Boolean, end: Boolean) { voice.finish(); desk.pause(); desk.settle(); last = end; VideoShelf.pick(desk.project, files, main) }
    fun swap(files: Boolean) { voice.finish(); desk.pause(); desk.settle(); VideoShelf.pickSwap(desk.project, desk.clip ?: return, files, main) }
    fun music(swap: Boolean) { voice.finish(); desk.pause(); desk.settle(); VideoShelf.pickMusic(desk.project, if (swap) VideoSpot(desk.sound?.start ?: 0, desk.picked) else desk.spot, main) }
    /** El sonido de otro vídeo. */
    fun borrow(files: Boolean) { voice.finish(); desk.pause(); desk.settle(); VideoShelf.pickVideoSound(desk.project, files, desk.spot, main) }
    /** El sonido del trozo, o del vídeo de encima elegido, a su propia pista. */
    fun apart(top: Boolean) { voice.finish(); desk.pause(); desk.settle(); VideoShelf.separate(desk.project, desk.liftOf(top) ?: return, main) }
    fun export() { desk.pause(); to(VideoPlace(place.row, "exportar")) }
    // El gesto de volver va paso a paso: pantalla completa, panel, fila de herramientas y, por último, salir.
    OverrideBack { if (full) full = false else if (tab.isNotEmpty()) to(place.copy(tab = "")) else if (place.row == VideoRow.LAYER && (layerView.selected.isNotEmpty() || layerView.several)) layers.drop() else if (place.row == VideoRow.TALK && desk.caption != null) desk.speak(null) else if (place.row != VideoRow.ALL) to(VideoPlace()) else leave() }
    DisposableEffect(id) {
        val arrive: (List<VideoSource>) -> Int = { desk.bring(it, last) }
        var here = true
        // Con el dedo puesto se espera, y con un panel abierto o escribiendo no se cambia lo elegido.
        val above: suspend (VideoSource, Long, VideoClip?) -> String? = { s, t, clip -> while (here && desk.busy) delay(50)
            if (!here) VideoShelf.CLOSED else if (clip != null) desk.bringSwap(s, clip) else desk.bringTop(s, t).also { if (it == null && !voice.on && place.tab.isEmpty() && saying == null && layerView.writing == null && layerView.choosing == null && !layerView.texting) { layers.drop(); desk.raiseNew(); place = VideoPlace(VideoRow.TOP); if (!desk.playing) desk.raised?.let(desk::revealTop) } } }
        VideoShelf.attach(id, arrive, above) { a, spot -> while (here && desk.busy) delay(50)
            if (!here) VideoShelf.CLOSED else desk.bringSound(a, spot).also { if (it == null && !spot.voice && !voice.on && place.tab.isEmpty() && saying == null && layerView.writing == null && layerView.choosing == null && !layerView.texting) { layers.drop(); desk.raise(null); place = VideoPlace(VideoRow.AUDIO, if (spot.lift != null) "" else "sonido") } } }
        // La foto elegida para poner encima, llegue cuando llegue; con el dedo puesto, se espera.
        val photo: suspend (ZonePhoto, () -> PhotoPlace) -> Boolean? = { f, where ->
            while (here && desk.busy) delay(50)
            if (!here) null else (where() as? OverPlace)?.let { desk.bringPhoto(f, it) }?.also { n -> 
                // Grabando, viendo el vídeo o en otro panel no se quita a nadie de lo que está haciendo.
                if (!voice.on && !desk.playing && saying == null && (place.tab.isEmpty() || place.row == VideoRow.LAYER)) { layerView.selected = setOf(n); layerView.several = false; if (place.row != VideoRow.LAYER) toLayer(); desk.reveal(n) } } != null
        }
        PhotoBacks.attach(id, photo); files.join(desk, main)
        val stop = Biometrics.onBackground { voice.finish(); desk.pause(); desk.settle() }
        onDispose {
            voice.finish(); files.leave(desk); VideoShelf.detach(id, arrive); PhotoBacks.detach(id, photo); here = false; stop(); VideoShelf.heard(id)
            desk.settle()
            // La pantalla también se cierra sola (bloqueo de la app, un enlace): lo que no quepa en el disco se guarda para volver.
            if (desk.saveError != null) desk.retrySave()
            if (desk.saveError != null) VideoProjects.keepUnsaved(desk.project)
            desk.release()
        }
    }
    LaunchedEffect(export) { withContext(ui) { val s = export; if (s is ExportState.Ready) { PhotoExporter.shared(s); Device.share(s.paths.first()) } } }

    val sheet = layers.page(); val used = listOf(sheet).usedColors(); val arts = rememberDesignArts(sheet)
    val pictures = rememberDesignPictures(id, desk.soon.let { l -> sheet.copy(items = sheet.items.filter { it.id in l }) }, sheet.width * PhotoProjects.PREVIEW_SIDE / max(sheet.width, sheet.height)); val adding = PhotoBacks.state.collectOnUi().value.adding != null
    layerView.writing?.let { w -> WritingDialog(w, { layerView.writing = it }, layers.base().item(w.id)?.bent == true) { layers.write(w); if (w.id == null) toLayer() } }
    if (layerView.coding) CodeDialog(null, { layerView.coding = false }) { c -> toLayer(); layers.add(com.allthis.ios.data.DesignCode.item(layers.base(), c)) }
    saying?.let { CaptionDialog(desk, it) { s -> saying = s } }; CaptionAsk(files)
    // Sin salir del editor: el vídeo sigue preparado donde estaba.
    layerView.choosing?.let { c ->
        val old = c.id?.let(layers.base()::item); fun done() { layerView.choosing = null; toLayer() }
        return DesignArtScreen(if (old == null) "Añadir encima" else "Cambiar el dibujo", c.kind, { s -> done(); if (old == null) layers.add(Designs.shape(layers.base(), s)) else layers.now { p -> p.edit(old.id) { Designs.swap(p, it, s) } } },
            { a -> done(); if (old == null) layers.add(Designs.art(layers.base(), a)) else layers.now { p -> p.edit(old.id) { Designs.swap(it, a) } } }) { layerView.choosing = null }
    }
    layerView.mending?.let(layers.base()::item)?.takeIf { it.kind == com.allthis.ios.data.DesignKind.IMAGE && !it.empty && !it.locked }?.let { i -> return MendScreen(id, i, { layerView.mending = null }) { f -> layerView.mending = null; layers.now { p -> p.edit(i.id, f) } } }
    layerView.cutting?.let(layers.base()::item)?.takeIf { it.kind == com.allthis.ios.data.DesignKind.IMAGE && !it.empty && !it.locked }?.let { i -> return CutScreen(id, i, { layerView.cutting = null }) { f -> layerView.cutting = null; layers.now { p -> p.edit(i.id, f) } } }
    if (layerView.texting) return DesignTextsScreen(sheet, used, { _, l -> layerView.texting = false; toLayer(); layers.addAll(l) }) { layerView.texting = false }
    // Solo si está abierta: lo que se mueve con el dedo lo lee ella, sin rehacer el editor a cada paso.
    val open by remember(id) { androidx.compose.runtime.derivedStateOf { reframing != null } }; if (open) return VideoReframeScreen(desk, { reframing }, { f -> reframing = reframing?.let(f) }) { reframing = null }
    val item = layers.item
    Column(Modifier.fillMaxSize()) {
        if (!full) VideoTopBar(desk, ask, { ask = it; if (export is ExportState.Failed) PhotoExporter.dismiss(id) }, tab == "exportar", ::leave, ::export)
        SaveErrorRow(desk.saveError, desk::retrySave)
        if (tab != "exportar") ExportOutcomeRow(export) { full = false; export() }
        BringingRow(shelf, id); if (!full) backStatus(id)
        if (entry.cut && !full && tab.isEmpty()) Aside("Algún trozo de este proyecto no se podía leer y se ha quitado. Se guarda una copia de cómo estaba.", "video-quitados")
        if (!full) desk.gone?.let { n -> Text(if (n == 1) "También se ha quitado lo que llevaba encima." else "También se han quitado las $n cosas que llevaba encima.",
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).semantics { liveRegion = LiveRegionMode.Polite }.testTag("video-capas-idas")) }
        if (!full && (tab.isEmpty() || tab == "exportar")) TopNotes(desk)
        val lost = if (pictures.missing.isEmpty()) null else "No se puede leer una de las fotos puestas encima. Sin ella no se exporta."
        (layerView.note ?: arts.problem?.takeIf { desk.edit.layers != null } ?: lost)?.let { why -> Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(why, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }.testTag("video-capas-aviso"))
            if (layerView.note == null) (if (arts.problem != null) arts.retry else pictures::retry)?.let { SubtleButton("Reintentar", it) }
        } }
        val view: @Composable (Modifier) -> Unit = { m -> VideoView(desk, tab == "encuadre" && !full, m) { margin, over ->
            VideoOver(desk, layers, pictures.bitmaps::get, measurer, margin, !full && tab in OVER_TABS, over, lean = tab == "capa" && layerView.tool == ItemTool.TILT) { video -> if (video) { if (place.row != VideoRow.TOP) to(VideoPlace(VideoRow.TOP)) } else if (place.row != VideoRow.LAYER || tab.isNotEmpty() && layerView.selected.isEmpty()) to(VideoPlace(VideoRow.LAYER)) }
            VideoCaptionLine(desk, measurer, margin, over)
        } }
        val panel: @Composable (Modifier, androidx.compose.ui.unit.Dp) -> Unit = { m, room ->
            if (tab == "lista") CaptionList(desk, m, { saying = it }) { to(VideoPlace(VideoRow.TALK, "archivo")) } else Column(m.verticalScroll(key(tab) { rememberScrollState() }).padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (place.row == VideoRow.TOP && tab != "color" && tab != "exportar") TopPanel(desk, tab) else when (tab) {
                    "recortar" -> CutPanel(desk)
                    "velocidad" -> SpeedPanel(desk)
                    "sonido" -> SoundPanel(desk, free, ::music)
                    "sitio" -> SoundPlacePanel(desk)
                    "puntos" -> LevelPanel(desk, if (place.row == VideoRow.AUDIO) LevelOf.SOUND else LevelOf.CLIP)
                    "ritmo" -> BeatPanel(desk)
                    "tono" -> TonePanel(desk, if (place.row == VideoRow.AUDIO) LevelOf.SOUND else LevelOf.CLIP)
                    "voz" -> VoicePanel(desk, voice, shelf)
                    "encuadre" -> FramePanel(desk)
                    "transicion" -> PassPanel(desk)
                    "efecto" -> FxPanel(desk)
                    "formato" -> ShapePanel(desk) { desk.pause(); desk.settle(); reframing = com.allthis.ios.data.VideoReframe(desk.project.edit.shape) }
                    "tiempo" -> LayerTimePanel(desk, layers)
                    "animacion" -> LayerMotionPanel(desk, layers)
                    "capa" -> if (item == null) Aside("Elige algo de lo que va encima.") else if (item.locked) Aside("Está fijado: no se mueve ni se cambia sin querer. Suéltalo para editarlo.", "video-capa-fijada") else { val t = layerView.tool.takeIf { it in item.tools(mixes = false) } ?: ItemTool.SIZE
                        ItemToolPanel(sheet, item, layers.base().item(item.id) ?: item, used, t, { f -> layers.edit(f = f) }, layers::done, { layerView.writing = Writing(item.id, item.text) }, adding = adding,
                            onSwap = { desk.settle(); layerView.choosing = Choosing(item.id, ArtKind.entries.firstOrNull { k -> item.art?.startsWith(k.prefix) == true }) }, onPhoto = { desk.pause(); desk.settle(); PhotoBacks.pick(id, over(item), main) }, onCut = { desk.pause(); desk.settle(); layerView.cutting = item.id }, onMend = { desk.pause(); desk.settle(); layerView.mending = item.id }, onCopy = { keep -> desk.settle(); layers.base().item(item.id)?.let { i -> i.image?.let { val dir = DesignImages.folder(id, it); if (keep) com.allthis.ios.data.KeptCuts.add(dir, i) else com.allthis.ios.data.CutClip.copy(dir, i) } } }, view = layerView.light, onView = { layerView.light = it }, light = if (t != ItemTool.LIGHT) null else rememberVideoLight(desk, item) { layerView.selected }, drag = desk.posing != item.id && desk.edit.motionOf(item.id)?.keys.isNullOrEmpty(),
                            past = { val past = desk.past; PastPanel(id, item.id, remember(past, item.id) { past.of(item.id) }, { desk.project.history }, { if (!past.same(item.id, it)) null else if (past.adrift(item.id, it)) "Su trozo ya no está. Lo demás, igual que ahora" else "Igual que ahora" }, { s -> past.range(item.id, s)?.let(::seenFrom) }, if (past.together(item.id)) " Está en un grupo: cuándo se ve y la animación siguen siendo los del grupo." else "") { s -> desk.backLayer(item.id, s) } }) }
                    "cuando" -> CaptionTimePanel(desk)
                    "letra" -> CaptionStylePanel(desk)
                    "archivo" -> CaptionFilePanel(desk, files)
                    "guardados" -> KeptPanel(!adding && !layers.full) { c -> to(VideoPlace(VideoRow.LAYER)); PhotoBacks.paste(id, c, main, over(paste = c.item.copy(mix = com.allthis.ios.data.TopMix.NORMAL))) }
                    "logos" -> LogosPanel(!adding && !layers.full) { l -> to(VideoPlace(VideoRow.LAYER)); PhotoBacks.logo(id, l, main, over(logo = true)) }
                    "varios" -> ManyPanel(sheet, layers.base(), layerView.selected, used, { f -> layers.now(f) }, { f -> layers.edit(f = f) }, { f -> layers.put(f(layers.base())) }, layers::done, layers::duplicate) { layers.remove(); if (layerView.selected.isEmpty()) toLayer() }
                    "capas" -> LayersPanel(sheet, layerView.selected, { layers.pick(it, whole = false); desk.reveal(it) }, { i, up -> layers.now { it.order(i, up) } }, gone = { val past = desk.past; GonePanel(id, remember(past) { past.gone() }, !layers.full, { desk.project.history }, { g -> past.range(g)?.let(::seenFrom) }) { g -> desk.bringLayer(g).also { layers.drop() } } }) { i -> layers.lock(setOf(i)) }
                    "color" -> VideoColorPanel(desk, part, { part = it }, color, { color = it }, looks, room, above = place.row == VideoRow.TOP)
                    else -> VideoExportPanel(desk, export, exports.values.any { it is ExportState.Working }, ask, { ask = it; if (export is ExportState.Failed) PhotoExporter.dismiss(id) }) { r ->
                    desk.pause(); desk.settle(); val p = desk.project
                    PhotoExporter.start(id, r, main, VideoExport.words) { cancelled, say -> VideoExport.one(p, r, cancelled, say, VideoLayerInk(fonts)) }
                    }
                }
            }
        }
        val tools: @Composable () -> Unit = { VideoTools(desk, layers, place.row, free, VideoToolActions(::to, { part = it; to(VideoPlace(if (place.row == VideoRow.TOP) VideoRow.TOP else VideoRow.ALL, "color")) }, { m -> if (!m) desk.pick(null); to(VideoPlace(place.row, "sonido")) }, { add(it, false) }, ::music, { a -> voice.finish(); desk.pause(); desk.settle(); a.start(layerView); if (a == LayerAdd.PHOTO) PhotoBacks.pick(id, over(), main) else if (a == LayerAdd.PASTE) com.allthis.ios.data.CutClip.state.value.clip?.let { c -> PhotoBacks.paste(id, c, main, over(paste = c.item.copy(mix = com.allthis.ios.data.TopMix.NORMAL))) } else if (a == LayerAdd.LOGO) { layers.drop(); to(VideoPlace(VideoRow.LAYER, "logos")) } else if (a == LayerAdd.KEPT) { layers.drop(); to(VideoPlace(VideoRow.LAYER, "guardados")) } }, { files -> voice.finish(); desk.pause(); desk.settle(); VideoShelf.pickAbove(desk.project, files, desk.spotted, main) }, { saying = it }, ::borrow, ::swap, ::apart)) }
        LooksDialogs(looks)
        // La curva se maneja con el dedo y tiene que verse entera: mientras tanto, sin línea de tiempo.
        val curve = tab == "color" && part == VideoColorPart.COLOR && color.section == ColorSection.CURVES || tab == "capa" && layerView.curving(item); val list = tab == "lista"; val line = tab != "exportar" && !curve && !list
        val large = LocalDensity.current.fontScale >= 1.2f
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val wide = maxWidth > maxHeight * 1.25f; val high = maxHeight
            // El color hay que verlo: en un iPhone pequeño, la línea de tiempo le cede sitio a la imagen.
            val low = tab == "color" && high < 560.dp
            val tracks: @Composable () -> Unit = {
                var clear by remember { mutableStateOf(0f) }; val apart = large || low
                Column(Modifier.fillMaxWidth()) {
                    if (line && apart || curve || list) VideoClock(desk, Modifier.padding(start = 16.dp, top = 2.dp))
                    if (line) Box {
                        VideoTimeline(desk, band, tall = if (low) VIDEO_ROW_LOW else VIDEO_ROW, chosen = place.clip, clear = if (apart) 0f else clear, onCut = if (com.allthis.ios.data.VideoEngine.paints && (tab.isEmpty() || tab == "transicion")) ({ i -> voice.finish(); desk.join(i); to(VideoPlace(if (place.row == VideoRow.CLIP) VideoRow.CLIP else VideoRow.ALL, "transicion")) }) else null) { if (tab.isEmpty() || tab == "formato") to(VideoPlace(VideoRow.CLIP)) }
                        if (!apart) VideoClock(desk, Modifier.padding(start = 16.dp).onSizeChanged { clear = it.width.toFloat() + 40f })
                        if (!low && tab.isEmpty()) VideoAddLast(free, Modifier.align(Alignment.BottomEnd).padding(end = 6.dp, bottom = 12.dp)) { add(it, true) }
                    }
                    val small = tab.isNotEmpty() || wide || high < 560.dp
                    val above = place.row == VideoRow.TOP; val talk = place.row == VideoRow.TALK; if (line && !low && !talk && (tab.isEmpty() || above && tab != "tamano" && (!wide || high > 420.dp))) VideoTopTracks(desk, band, above, SOUND_ROW * (if (small) 1 else 2)) { to(VideoPlace(VideoRow.TOP)) }
                    if (line && !low && !above && !talk && (tab.isEmpty() || tab == "tiempo" && (!wide || high > 420.dp))) VideoLayerTracks(desk, layers, band, place.row == VideoRow.LAYER, SOUND_ROW * (if (small) 1 else 2)) { to(VideoPlace(VideoRow.LAYER)) }
                    if (line && !low && (talk && tab != "archivo" && (tab.isEmpty() || !wide || high > 420.dp) || place.row == VideoRow.ALL && tab.isEmpty() && !small)) VideoCaptionTracks(desk, band, talk) { to(VideoPlace(VideoRow.TALK)) }
                    if (line && !above && !talk && !(place.row == VideoRow.LAYER && desk.edit.layers != null) && (tab.isEmpty() || tab == "voz" && (!wide || high > 420.dp) || (tab == "sonido" || tab == "sitio" || tab == "ritmo" || (tab == "puntos" || tab == "tono") && place.row == VideoRow.AUDIO) && desk.sound != null && (!wide || high > 420.dp)))
                        VideoSoundTracks(desk, band, place.row == VideoRow.AUDIO || tab.isNotEmpty(), SOUND_ROW * (if (tab.isNotEmpty() || wide) 1 else if (high < 560.dp) 2 else 3), free, { to(VideoPlace(VideoRow.AUDIO)) }) { music(false) }
                }
            }
            val below: @Composable (Modifier, androidx.compose.ui.unit.Dp) -> Unit = { m, room ->
                if (tab.isEmpty()) tools() else { VideoPanelHead(if (tab == "capa") item?.let { layerView.tool.named(it) } ?: "Encima" else VideoPlace.title(tab, part, desk.sound != null && place.row != VideoRow.TOP), tab) { to(place.copy(tab = "")) }; panel(m.testTag("editor-panel"), room) }
            }
            // A pantalla completa es la misma vista, sin lo demás: el vídeo no se vuelve a preparar.
            if (wide) Row(Modifier.fillMaxSize()) {
                Column(Modifier.weight(1f).fillMaxHeight()) { view(Modifier.weight(1f).fillMaxWidth()); Transport(desk, full) { voice.finish(); desk.settle(); full = !full } }
                if (!full) Column(Modifier.weight(1f).fillMaxHeight()) { tracks(); if (tab.isEmpty()) Box(Modifier.weight(1f)); below(Modifier.weight(1f).fillMaxWidth(), high - if (line) 180.dp else 90.dp) }
            } else {
                val limit = high * if (!line) 0.48f else if (tab == "color") 0.4f else if (high < 560.dp) 0.38f else 0.32f
                Column(Modifier.fillMaxSize()) {
                    view(Modifier.weight(1f).fillMaxWidth()); Transport(desk, full) { voice.finish(); desk.settle(); full = !full }
                    if (!full) { tracks(); below(Modifier.fillMaxWidth().heightIn(max = limit), limit) }
                }
            }
        }
    }

    if (askLeave) AlertDialog(
        onDismissRequest = { askLeave = false },
        title = { Text("No se han podido guardar los últimos cambios") },
        text = { Text("${desk.saveError.orEmpty()} Si sales ahora, se pierde lo que has cambiado desde el último guardado. Los vídeos están intactos.") },
        confirmButton = { TextButton({ askLeave = false; desk.retrySave(); if (desk.saveError == null) onBack() }, Modifier.testTag("editor-salir-reintentar")) { Text("Volver a intentarlo") } },
        dismissButton = { TextButton({ askLeave = false; desk.back(VideoProjects.load(id).project ?: loaded); onBack() }, Modifier.testTag("editor-salir-sin-guardar")) { Text("Salir sin guardar") } },
    )
}

/** De cuándo a cuándo se ve, escrito y hablado. */
private fun seenFrom(t: Pair<Long, Long>) = "De ${VideoTime.text(t.first)} a ${VideoTime.text(t.second)}" to "De ${VideoTime.spoken(t.first)} a ${VideoTime.spoken(t.second)}"

/** Donde se toca lo que va encima. En los demás paneles se ve, pero el dedo es de otra cosa. */
private val OVER_TABS = setOf("", "capa", "varios", "capas", "tamano", "animacion")

/** Los vídeos que se están trayendo a este proyecto, o qué ha pasado con ellos. */
@Composable
internal fun BringingRow(s: VideoShelf.State, id: String) {
    val mine = s.busy && s.id == id; val note = s.note?.takeIf { it.first == id }?.second
    val text = if (mine) bringing(s) else note ?: if (s.busy) "Se están trayendo archivos a otro proyecto. Espera a que termine para añadir más." else return
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }.testTag("video-trayendo"))
        if (mine && (s.receiving > 0 || s.lifting)) SubtleButton("Cancelar", { if (s.lifting) VideoShelf.stopLift() else VideoPicker.cancel() }, Modifier.testTag("video-cancelar"))
        else if (!mine && note != null) SubtleButton("Cerrar", { VideoShelf.heard(id) }, Modifier.semantics { contentDescription = "Cerrar el aviso" }.testTag("video-aviso-cerrar"))
    }
}

internal fun bringing(s: VideoShelf.State) = if (s.receiving > 0) (if (s.receiving == 1) "Trayendo el vídeo…" else "Trayendo ${s.receiving} vídeos…") + " Los que estén en iCloud tardan más." else if (s.lifting) "Sacando el sonido del vídeo…" else "Preparando lo que ha llegado…"

@Composable
private fun VideoView(desk: VideoDesk, framing: Boolean, modifier: Modifier, over: @Composable (margin: androidx.compose.ui.unit.Dp, Modifier) -> Unit) = Box(modifier, contentAlignment = Alignment.Center) {
    val p = desk.plan
    if (p == null) Text("Aquí no queda ningún vídeo. Añade otro, o deshaz.", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, textAlign = TextAlign.Center, modifier = Modifier.padding(24.dp).testTag("video-sin-nada"))
    else { Box(Modifier.padding(8.dp).aspectRatio(p.width.toFloat() / p.height).studioAura().semantics(mergeDescendants = true) { contentDescription = "Vista previa del vídeo" }) { VideoSurface(desk.player, Modifier.fillMaxSize())
        // Los dedos van encima: el vídeo de iOS no los recibe.
        Box(Modifier.fillMaxSize().testTag("video-marco").cropGestures(framing && desk.clip != null, { dx, dy, zoom -> desk.tune { c -> VideoFrames.drag(c, desk.project.source(c.file), p, dx, dy, zoom) } }, desk::settle))
    }
        // Con el mismo margen que el vídeo: así los tiradores se ven también en el borde.
        if (!framing) over(8.dp, Modifier.matchParentSize())
    }
    // Al recortar: cuánto queda, que es lo que se busca.
    if (desk.trim != null) desk.clip?.let { Pill("Queda en ${VideoTime.text(it.length)}", Modifier.align(Alignment.TopStart).padding(12.dp).testTag("video-queda"), container = AllThisColors.Surface, content = AllThisColors.Ink) }
    desk.viewError?.let { ViewError(it, Modifier.align(Alignment.BottomCenter), desk::retryView) }
}

/** Por dónde va y cuánto dura. */
@Composable
internal fun VideoClock(desk: VideoDesk, modifier: Modifier = Modifier) = UpTo(1.4f) { Text("${VideoTime.text(desk.shown)} / ${VideoTime.text(desk.edit.duration)}", style = MaterialTheme.typography.labelMedium, color = AllThisColors.Ink, maxLines = 1, modifier = modifier.semantics { contentDescription = "Va por ${VideoTime.spoken(desk.shown)} de ${VideoTime.spoken(desk.edit.duration)}" }.testTag("video-tiempo")) }

/** Justo debajo de la imagen. A pantalla completa, con una barra para moverse. */
@Composable
internal fun Transport(desk: VideoDesk, full: Boolean, onFull: () -> Unit) = Column(Modifier.fillMaxWidth()) {
    val on = desk.plan != null
    if (full) Row(Modifier.fillMaxWidth().padding(horizontal = 36.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        VideoClock(desk); val end = desk.edit.duration.toFloat().coerceAtLeast(1f)
        androidx.compose.material3.Slider(desk.shown.toFloat().coerceIn(0f, end), { desk.seek(it.toLong()) }, Modifier.weight(1f).semantics { contentDescription = "Posición del vídeo"; stateDescription = VideoTime.spoken(desk.shown) }.testTag("video-posicion"), enabled = on, onValueChangeFinished = desk::rest, valueRange = 0f..end,
            colors = androidx.compose.material3.SliderDefaults.colors(thumbColor = AllThisColors.SageDark, activeTrackColor = AllThisColors.Sage, inactiveTrackColor = AllThisColors.Outline))
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) { val tight = maxWidth < 348.dp // seis botones de 48: el del centro deja de estar justo en medio
    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f)) { EditorAction(if (full) Icons.Outlined.FullscreenExit else Icons.Outlined.Fullscreen, if (full) "Salir de pantalla completa" else "Pantalla completa", onFull, Modifier.testTag("video-completa"), enabled = on || full, named = false) }
        EditorAction(AllThisIcons.ChevronLeft, "Un fotograma atrás", { desk.step(-1) }, Modifier.testTag("video-fotograma-antes"), enabled = on && desk.at > 0, named = false)
        EditorAction(if (desk.playing) AllThisIcons.Pause else AllThisIcons.Play, if (desk.playing) "Pausa" else "Reproducir", desk::toggle, Modifier.testTag("video-reproducir"), enabled = on, named = false)
        EditorAction(AllThisIcons.ChevronRight, "Un fotograma adelante", { desk.step(1) }, Modifier.testTag("video-fotograma-despues"), enabled = on && desk.at < desk.end, named = false)
        Row(if (tight && !full) Modifier else Modifier.weight(1f), horizontalArrangement = Arrangement.End) { if (!full) {
            EditorAction(AllThisIcons.Undo, "Deshacer", desk::undo, Modifier.testTag("editor-deshacer"), enabled = desk.canUndo, named = false)
            EditorAction(AllThisIcons.Undo, "Rehacer", desk::redo, Modifier.testTag("editor-rehacer"), enabled = desk.canRedo, mirrored = true, named = false)
        } }
    } }
}

/** El principio y el final del trozo, por fotogramas: lo mismo que arrastrar sus bordes, sin necesitar puntería. */
@Composable
internal fun CutPanel(desk: VideoDesk) {
    val c = desk.clip; val n = desk.edit.clips.size; val i = desk.current; val s = c?.let(desk::source)
    if (c == null || s == null) return Aside("Añade un vídeo para recortarlo.")
    val step = s.frame.toFloat(); val least = (com.allthis.ios.data.VideoClip.LEAST * c.speed).toLong()
    val a = max(1L, c.to - least).toFloat(); val b = minOf(c.from + least, s.duration - 1).toFloat()
    EditorSlider("Principio", c.from.toFloat().coerceAtMost(a), 0f..a, VideoTime.text(c.from), 0f, "video-principio", { desk.trimTo(i, true, it.toLong()) }, desk::settle, reset = "Todo", resetLabel = "Empezar donde empieza el vídeo", step = step)
    EditorSlider("Final", c.to.toFloat().coerceAtLeast(b), b..s.duration.toFloat(), VideoTime.text(c.to), s.duration.toFloat(), "video-final", { desk.trimTo(i, false, if (it >= s.duration.toFloat()) s.duration else it.toLong()) }, desk::settle, reset = "Todo", resetLabel = "Acabar donde acaba el vídeo", step = step)
    // Detrás: con letra grande, lo primero que se ve es lo que se usa.
    Text("Trozo ${i + 1} de $n · dura ${VideoTime.text(c.length)}", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.padding(horizontal = 20.dp).testTag("video-trozo"))
}

/** La forma de todo el vídeo. */
@Composable
private fun ShapePanel(desk: VideoDesk, each: () -> Unit) {
    ToolChips(listOf<String?>(null) + com.allthis.ios.data.VideoEdit.SHAPES, desk.edit.shape, { it ?: "Como el primero" }, { "video-forma-${it ?: "primero"}" }, { desk.shape(it) })
    if (desk.edit.clips.isNotEmpty()) SubtleButton("Reencuadrar trozo a trozo", each, Modifier.padding(horizontal = 16.dp).heightIn(min = 48.dp).testTag("video-reencuadrar"))
    Aside("Es la forma de todo el vídeo. Cómo se coloca cada trozo dentro está en Editar, Encuadre.")
}

/** A quién se le está cambiando, y ponérselo igual a los demás. Va detrás de los mandos: con poca pantalla y letra grande, lo primero que se ve es lo que se usa. */
@Composable
internal fun Whom(desk: VideoDesk, tag: String, same: Boolean, all: (com.allthis.ios.data.VideoEdit, Int) -> com.allthis.ios.data.VideoEdit) {
    val n = desk.edit.clips.size; if (n < 2) return
    // Con letra grande, el botón baja a otra línea en vez de partir el texto.
    androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
        Text("Trozo ${desk.current + 1} de $n", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
        SubtleButton("Igual en todos", { desk.everywhere(all) }, Modifier.heightIn(min = 44.dp).testTag("$tag-todos"), enabled = !same)
    }
}

@Composable
internal fun Aside(text: String, tag: String? = null) = Text(text, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(horizontal = 20.dp).then(if (tag == null) Modifier else Modifier.testTag(tag)))

/** «×1,5». */
internal fun times(v: Float) = "×" + ((v * 100).roundToInt() / 100.0).toString().removeSuffix(".0").replace('.', ',')
internal val SPEEDS = listOf(0.25f, 0.5f, 0.75f, 1f, 1.5f, 2f, 3f, 4f)

@Composable
private fun SpeedPanel(desk: VideoDesk) {
    val c = desk.clip ?: return Aside("Añade un vídeo para cambiar su velocidad."); val s = desk.source(c) ?: return
    val top = minOf(com.allthis.ios.data.VideoClip.FASTEST, (c.to - c.from) / com.allthis.ios.data.VideoClip.LEAST.toFloat()).coerceAtLeast(1f)
    ToolChips(SPEEDS.filter { it <= top }, SPEEDS.firstOrNull { it == c.speed }, ::times, { "video-velocidad-${(it * 100).roundToInt()}" }, { desk.speedTo(it); desk.settle() })
    EditorSlider("Velocidad", c.speed.coerceIn(com.allthis.ios.data.VideoClip.SLOWEST, top), com.allthis.ios.data.VideoClip.SLOWEST..top, times(c.speed), 1f, "video-velocidad", { desk.speedTo((it * 20).roundToInt() / 20f) }, desk::settle, reset = "Normal", resetLabel = "Velocidad normal", step = 0.05f)
    Aside("Dura ${VideoTime.text(c.length)}" + if (c.speed == 1f) "" else ", y a velocidad normal ${VideoTime.text(c.to - c.from)}", "video-velocidad-dura")
    // Con menos imágenes distintas por segundo que 24 se nota a saltos: solo se avisa si va a pasar.
    if (s.fps * c.speed < 23f) Aside("Este vídeo tiene ${s.fps.roundToInt()} fotogramas por segundo: tan lento, se verá a saltos. Los grabados a cámara lenta aguantan más.", "video-velocidad-aviso")
    Whom(desk, "video-velocidad", desk.edit.clips.all { it.speed == c.speed }, { e, i -> e.speedAll(i) })
}

@Composable
private fun SoundPanel(desk: VideoDesk, canAdd: Boolean, add: (swap: Boolean) -> Unit) {
    val c = desk.clip ?: return Aside("Añade un vídeo para cambiar su sonido."); val s = desk.source(c) ?: return; val m = desk.sound; val l = desk.edit.sounds
    if (l.isNotEmpty()) ToolChips(listOf<Int?>(null) + l.map { it.id }, m?.id, { n -> desk.edit.soundOf(n)?.let(desk::nameOf) ?: if (desk.edit.clips.size > 1) "Trozo ${desk.current + 1}" else "Vídeo" }, { if (it == null) "video-de-trozo" else "video-de-audio-$it" }, desk::pick)
    if (m != null) return MusicPanel(desk, m, canAdd) { add(true) }
    if (s.sound) ClipSound(desk, c) else Aside("Este vídeo no tiene sonido.", "video-sin-sonido")
    Whom(desk, "video-sonido", desk.edit.soundAll(desk.current) == desk.edit, { e, i -> e.soundAll(i) })
    if (l.isEmpty()) {
        SubtleButton("Añadir audio", { add(false) }, Modifier.padding(horizontal = 16.dp).heightIn(min = 48.dp).testTag("video-musica"), icon = Icons.Outlined.MusicNote, enabled = canAdd)
        Aside("Un audio que tengas en Archivos: MP3, M4A, WAV… Las canciones de Apple Music están protegidas y no se pueden usar.")
    }
}

@Composable
internal fun Volume(v: Float, tag: String, set: (Float) -> Unit, done: () -> Unit, short: Boolean = false) = EditorSlider("Volumen", v, 0f..1f, if (v == 0f) "Sin sonido" else "${(v * 100).roundToInt()} %", 1f, tag, { set((it * 100).roundToInt() / 100f) }, done, reset = "Al 100 %".takeIf { !short }, resetLabel = "Volumen al 100 %", step = 0.05f, short = short)

/** Subir al empezar o bajar al acabar. */
@Composable
internal fun Fade(first: Boolean, v: Long, tag: String, enabled: Boolean, set: (Long) -> Unit, done: () -> Unit) { val second = VideoTime.SECOND
    EditorSlider(if (first) "Subir al empezar" else "Bajar al acabar", v / second.toFloat(), 0f..com.allthis.ios.data.VideoClip.FADE / second.toFloat(), if (v == 0L) "No" else "${VideoTime.text(v).substringAfter(':').removePrefix("0")} s", 0f, tag, { set((it * 10).roundToInt() * (second / 10)) }, done, enabled = enabled, step = 0.1f)
}

@Composable
private fun MusicPanel(desk: VideoDesk, m: com.allthis.ios.data.VideoSound, canAdd: Boolean, change: () -> Unit) {
    val total = desk.edit.duration; val long = m.length(total)
    Volume(m.volume, "musica-volumen", { v -> desk.tuneSound { it.copy(volume = v) } }, desk::settle, short = true)
    Fade(true, m.fadeIn, "musica-entrada", m.volume > 0f, { t -> desk.tuneSound { it.copy(fadeIn = t) } }, desk::settle)
    Fade(false, m.fadeOut, "musica-salida", m.volume > 0f, { t -> desk.tuneSound { it.copy(fadeOut = t) } }, desk::settle)
    VoiceMark(desk, m)
    if (long > 0 && m.volume > 0f && m.fadeIn + m.fadeOut > long) Aside("Suena ${VideoTime.text(long)}: la subida y la bajada se acortan para caber.", "musica-justo")
    if (m.loops && long > 0) Aside("${desk.fileOf(m)} · ${desk.lapsOf(m)}", "musica-dura")
    else Aside(desk.fileOf(m) + " · " + if (long == 0L) "empieza en ${VideoTime.text(m.start)}, cuando el vídeo ya ha acabado: no se oye." else (if (m.start > 0) "empieza en ${VideoTime.text(m.start)}, " else "") + if (m.end > total) "dura ${VideoTime.text(m.to - m.from)} y se corta donde acaba el vídeo." else if (m.end < total) "acaba en ${VideoTime.text(m.end)}, antes que el vídeo." else if (m.start > 0) "y acaba con el vídeo." else "suena todo el vídeo.", "musica-dura")
    androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SubtleButton("Cambiar audio", change, Modifier.heightIn(min = 48.dp).testTag("musica-cambiar"), icon = Icons.Outlined.MusicNote, enabled = canAdd)
        SubtleButton("Quitar audio", desk::removeSound, Modifier.heightIn(min = 48.dp).testTag("musica-quitar"), icon = AllThisIcons.Delete)
    }
}

@Composable
private fun ClipSound(desk: VideoDesk, c: com.allthis.ios.data.VideoClip) {
    Volume(c.volume, "video-volumen", { v -> desk.tune { it.copy(volume = v) } }, desk::settle, short = desk.edit.sounds.isNotEmpty())
    SubtleButton(if (c.volume == 0f) "Volver a oírlo" else "Silenciar", { desk.tune { it.copy(volume = if (c.volume == 0f) 1f else 0f) }; desk.settle() }, Modifier.padding(horizontal = 16.dp).heightIn(min = 48.dp).testTag("video-silenciar"))
    Fade(true, c.fadeIn, "video-entrada", c.volume > 0f, { t -> desk.tune { it.copy(fadeIn = t) } }, desk::settle)
    Fade(false, c.fadeOut, "video-salida", c.volume > 0f, { t -> desk.tune { it.copy(fadeOut = t) } }, desk::settle)
    if (c.volume > 0f && c.fadeIn + c.fadeOut > c.length) Aside("El trozo dura ${VideoTime.text(c.length)}: la subida y la bajada se acortan para caber.", "video-sonido-justo")
}

@Composable
private fun FramePanel(desk: VideoDesk) {
    val c = desk.clip ?: return Aside("Añade un vídeo para encuadrarlo."); val p = desk.plan ?: return; val s = desk.source(c) ?: return
    ToolChips(listOf(false, true), c.fill, { if (it) "Llenar" else "Entero" }, { if (it) "video-llenar" else "video-entero" }, { f -> desk.tune { it.copy(fill = f, cx = 0.5f, cy = 0.5f) }; desk.settle() })
    Aside("Arrastra el vídeo para colocarlo y pellízcalo para ampliarlo.")
    EditorSlider("Ampliar", c.zoom, 1f..com.allthis.ios.data.VideoClip.ZOOM, "${(c.zoom * 100).roundToInt()} %", 1f, "video-zoom", { v -> desk.tune { it.copy(zoom = v) } }, desk::settle, step = 0.05f)
    val (w, h) = VideoFrames.box(c, s, p); val roomX = kotlin.math.abs(w - p.width) >= 2f; val roomY = kotlin.math.abs(h - p.height) >= 2f
    EditorSlider("Izquierda o derecha", c.cx, 0f..1f, if (roomX) "${(c.cx * 100).roundToInt()} %" else "Sin margen", 0.5f, "video-cx", { v -> desk.tune { it.copy(cx = v) } }, desk::settle, enabled = roomX, step = 0.01f)
    EditorSlider("Arriba o abajo", c.cy, 0f..1f, if (roomY) "${(c.cy * 100).roundToInt()} %" else "Sin margen", 0.5f, "video-cy", { v -> desk.tune { it.copy(cy = v) } }, desk::settle, enabled = roomY, step = 0.01f)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SubtleButton("Girar", { desk.tune(VideoFrames::turn); desk.settle() }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Girar a la derecha" }.testTag("video-girar"), icon = AllThisIcons.Refresh)
        SubtleButton("Espejo", { desk.tune { VideoFrames.mirror(it, s, p) }; desk.settle() }, Modifier.heightIn(min = 48.dp).testTag("video-espejo"), icon = AllThisIcons.Compare)
        SubtleButton("Restablecer", { desk.tune { it.unframed() }; desk.settle() }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Restablecer el encuadre" }.testTag("video-encuadre-quitar"), enabled = c.framed)
    }
    Whom(desk, "video-encuadre", desk.edit.frameAll(desk.current) == desk.edit, { e, i -> e.frameAll(i) })
}
