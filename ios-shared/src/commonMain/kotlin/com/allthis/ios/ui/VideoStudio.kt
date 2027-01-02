package com.allthis.ios.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.EmojiEmotions
import androidx.compose.material.icons.outlined.Animation
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.FilterVintage
import androidx.compose.material.icons.outlined.Flare
import androidx.compose.material.icons.outlined.FirstPage
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Equalizer
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.JoinInner
import androidx.compose.material.icons.outlined.LastPage
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.allthis.ios.data.chosen
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.AppTheme
import com.allthis.core.designsystem.theme.AppThemes
import com.allthis.core.designsystem.theme.Radii
import com.allthis.ios.data.VideoEdit
import com.allthis.ios.data.VideoEngine
import com.allthis.ios.data.VideoPlan
import com.allthis.ios.data.VideoRequest
import com.allthis.ios.data.VideoSizes
import com.allthis.ios.data.VideoStrip
import com.allthis.ios.data.VideoTime
import com.allthis.ios.data.VideoWeight

/** AllEdit entero, sobre carbón y con acentos verdes, sea cual sea el tema (elegido por Bruno el 29-dic). El fondo es casi neutro, para no engañar con los colores de lo que se edita. */
internal object StudioTheme {
    private val surface = Color(0xFF24282A); private val ground = Color(0xFF131517); private val green = Color(0xFF2FCB86)
    fun of(t: AppTheme): AppTheme {
        val a = bright(green); fun over(f: Float) = AllEditLook.mix(ground, a, f)
        return t.copy(
            isDark = true, background = ground, backgroundAlt = ground, surface = surface, surfaceSubtle = Color(0xFF181B1D),
            outline = Color(0xFF363B3E), outlineStrong = Color(0xFF565D61), accent = a, accentDark = AllEditLook.mix(a, Color.White, 0.2f), accentDeep = AllEditLook.mix(a, Color.White, 0.55f),
            accentLight = over(0.34f), accentContainer = over(0.24f), accentTop = AllEditLook.mix(a, Color.White, 0.2f), onAccent = Color(0xFF101010),
            ink = Color(0xFFF3F3F3), inkSoft = Color(0xFFC6C6C6), inkMuted = Color(0xFF9C9C9C), heading = Color(0xFFF3F3F3), pastels = AppThemes.Amethyst.pastels, danger = Color(0xFFF28B8B),
            highlight = a, shadow = Color.Black, liquidGlow = a,
        )
    }
    /** El mismo tono, con la luz justa para leerse sobre el carbón: primero más vivo, y solo si no basta, más blanco. */
    fun bright(c: Color): Color {
        val top = maxOf(c.red, c.green, c.blue).coerceAtLeast(0.01f); val most = maxOf(1f, 1f / top)
        for (i in 0..20) { val k = 1 + (most - 1) * i / 20f; val x = Color((c.red * k).coerceAtMost(1f), (c.green * k).coerceAtMost(1f), (c.blue * k).coerceAtMost(1f)); if (AllEditLook.contrast(x, surface) >= 5.5) return x }
        val full = Color((c.red * most).coerceAtMost(1f), (c.green * most).coerceAtMost(1f), (c.blue * most).coerceAtMost(1f))
        return (1..20).map { AllEditLook.mix(full, Color.White, it / 20f) }.first { AllEditLook.contrast(it, surface) >= 5.5 }
    }
    /** El botón de Exportar: el acento, oscurecido hasta que la letra blanca se lea. */
    fun button(a: Color): Color = (0..20).map { AllEditLook.mix(a, Color.Black, it / 20f) }.first { AllEditLook.contrast(it, Color.White) >= AllEditLook.LEAST }
}

/** Qué fila de herramientas hay abajo: las de todo el vídeo, las del trozo, las del audio, las de lo que va encima, las de un vídeo de encima o las de los subtítulos. */
internal enum class VideoRow { ALL, CLIP, AUDIO, LAYER, TOP, TALK }
/** Dónde se está en el editor. [tab]: el panel abierto, o vacío. */
internal data class VideoPlace(val row: VideoRow = VideoRow.ALL, val tab: String = "") {
    /** Lo que se toca es el trozo que se ve: se marca y se recorta por los bordes. */
    val clip: Boolean get() = row == VideoRow.CLIP || tab == "color" && row != VideoRow.TOP
    companion object {
        fun of(key: String?) = when (key) { null -> VideoPlace(); "montaje" -> VideoPlace(VideoRow.CLIP); "sonido", "sitio", "voz" -> VideoPlace(VideoRow.AUDIO); "capa", "varios", "capas", "tiempo", "animacion", "logos", "guardados" -> VideoPlace(VideoRow.LAYER); "velocidad" -> VideoPlace(VideoRow.CLIP, key); "subtitulos", "lista", "cuando", "letra", "archivo" -> VideoPlace(VideoRow.TALK); else -> VideoPlace(VideoRow.ALL, key) }
        fun title(tab: String, part: VideoColorPart, music: Boolean) = when (tab) { "recortar" -> "Recortar"; "velocidad" -> "Velocidad"; "sonido" -> if (music) "Audio" else "Volumen"; "sitio" -> "Mover y recortar"; "puntos" -> "Puntos de volumen"; "ritmo" -> "Ritmo"; "tono" -> "Ecualizador"; "voz" -> "Grabar voz"; "encuadre" -> "Encuadre"; "transicion" -> "Transición"; "efecto" -> "Efectos"; "formato" -> "Formato"; "tiempo", "cuando" -> "Cuándo se ve"; "animacion" -> "Animación"; "lista" -> "Subtítulos"; "letra" -> "Cómo se ven"; "archivo" -> "Abrir o sacar"; "capas" -> "Capas"; "logos" -> "Tus logos"; "guardados" -> "Guardados"; "varios" -> "Cambiar juntos"; "tamano" -> "Tamaño y sitio"; "marco" -> "Marco"; "mezcla" -> "Mezcla"; "croma" -> "Quitar color"; "mascara" -> "Máscara"; "color" -> part.label; else -> "Exportar" }
    }
}

/** Con letra grande crece hasta donde cabe; el nombre no se quita nunca. */
@Composable
internal fun UpTo(most: Float, content: @Composable () -> Unit) { val d = LocalDensity.current; CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale.coerceAtMost(most)), content = content) }

@Composable
internal fun VideoTopBar(desk: VideoDesk, ask: VideoRequest, onAsk: (VideoRequest) -> Unit, exporting: Boolean, close: () -> Unit, export: () -> Unit) = UpTo(1.35f) {
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 12.dp, top = 2.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        EditorAction(AllThisIcons.Close, "Cerrar", close, Modifier.testTag("editor-volver"), says = "Cerrar el editor", named = false)
        Box(Modifier.weight(1f))
        Quality(desk, ask, onAsk)
        ExportButton(exporting, export)
    }
}

/** Exportar, siempre a la vista arriba a la derecha. */
@Composable
internal fun ExportButton(on: Boolean, export: () -> Unit) =
    Box(Modifier.heightIn(min = 44.dp).studioMain().pressable(onClick = export).semantics { role = Role.Button; selected = on }.padding(horizontal = 16.dp).testTag("editor-grupo-exportar"), contentAlignment = Alignment.Center) {
        Text("Exportar", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1)
    }

/** La medida y la calidad con las que saldrá el archivo, de verdad. */
@Composable
private fun Quality(desk: VideoDesk, ask: VideoRequest, onAsk: (VideoRequest) -> Unit) {
    val p = desk.project; val fit = remember(p.history) { if (p.edit.clips.isEmpty()) emptyList() else VideoSizes.fitting(p.edit, p.sources) }; if (fit.isEmpty()) return
    val r = if (ask.size in fit) ask else ask.copy(size = fit.last()); var open by remember { mutableStateOf(false) }
    // La medida de verdad, también con «Original».
    val short = remember(p.history, r.size) { VideoPlan.of(p.edit, p.sources, exact = r.size.short)?.let { minOf(it.width, it.height) }?.let { if (it >= 2160) "4K" else "${it}p" } ?: r.size.label }
    Box {
        SizeButton(short, "Tamaño $short, calidad ${r.weight.label}. Cambiar", "video-medida") { open = true }
        DropdownMenu(open, { open = false }) {
            @Composable fun head(t: String) = Text(t, style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkSoft, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp).semantics { heading() })
            @Composable fun choice(label: String, on: Boolean, tag: String, to: VideoRequest) = DropdownMenuItem({ Text(label) }, { open = false; onAsk(to) }, Modifier.semantics { selected = on }.testTag(tag), trailingIcon = if (on) ({ Icon(AllThisIcons.Check, null, tint = AllThisColors.Sage) }) else null)
            head("Tamaño"); fit.forEach { choice(it.label, it == r.size, "video-medida-${it.key}", r.copy(size = it)) }
            HorizontalDivider(color = AllThisColors.Outline); head("Calidad y peso"); VideoWeight.entries.forEach { choice(it.label, it == r.weight, "video-medida-${it.key}", r.copy(weight = it)) }
        }
    }
}

/** La medida real del archivo que saldrá; al tocarla se cambia. */
@Composable
internal fun SizeButton(text: String, says: String, tag: String, onClick: () -> Unit) {
    Row(Modifier.heightIn(min = 44.dp).studioKey().pressable(onClick = onClick)
        .semantics(mergeDescendants = true) { contentDescription = says; role = Role.Button }.padding(start = 14.dp, end = 8.dp).testTag(tag), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, maxLines = 1); Icon(Icons.Outlined.KeyboardArrowDown, null, tint = AllThisColors.InkSoft, modifier = Modifier.size(20.dp)) }
}

/** Una herramienta en su tecla de cristal, con el nombre siempre debajo. [on]: si se puede elegir, si lo está. */
@Composable
internal fun StudioTool(icon: ImageVector, label: String, tag: String, enabled: Boolean = true, says: String = label, on: Boolean? = null, onClick: () -> Unit) {
    val tint = if (enabled) AllThisColors.Ink else AllThisColors.InkMuted.copy(alpha = 0.7f)
    Column(Modifier.widthIn(min = 78.dp, max = 120.dp).heightIn(min = 62.dp).studioKey(on == true).pressable(enabled, onClick = onClick)
        .semantics(mergeDescendants = true) { contentDescription = says; role = Role.Button; if (on != null) selected = on; if (!enabled) stateDescription = "No disponible" }.padding(8.dp).testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(24.dp)); UpTo(1.5f) { Text(label, style = MaterialTheme.typography.labelSmall, color = tint, textAlign = TextAlign.Center, maxLines = 2) }
    }
}

/** Las herramientas de esta fila van cada una en su tecla ([StudioTool]). */
private val LocalToolKeys = androidx.compose.runtime.compositionLocalOf { false }

/** La fila de abajo: todas, en una bandeja; las de algo elegido, en teclas. Con [back], el botón para volver a todas, siempre en el mismo sitio aunque la fila se deslice. */
@Composable
internal fun ToolRow(at: Any, back: (() -> Unit)?, tools: @Composable () -> Unit) {
    val keys = back != null
    Row(if (keys) Modifier.fillMaxWidth().padding(vertical = 5.dp) else Modifier.padding(horizontal = 12.dp, vertical = 6.dp).fillMaxWidth().studioTray(), verticalAlignment = Alignment.CenterVertically) {
        if (back != null) Box(Modifier.padding(start = 6.dp).size(44.dp, 60.dp).studioKey(true).pressable(onClick = back).semantics { contentDescription = "Volver a todas las herramientas"; role = Role.Button }.testTag("editor-atras"), contentAlignment = Alignment.Center) { Icon(AllThisIcons.ChevronLeft, null, tint = AllThisColors.Ink) }
        key(at) { Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp, vertical = 4.dp).testTag("editor-herramientas"), horizontalArrangement = Arrangement.spacedBy(if (keys) 7.dp else 0.dp)) { CompositionLocalProvider(LocalToolKeys provides keys) { tools() } } }
    }
}

/** Herramienta de la fila de abajo, con su nombre siempre a la vista. */
@Composable
internal fun RowTool(icon: ImageVector, label: String, tag: String, enabled: Boolean = true, says: String = label, onClick: () -> Unit) {
    if (LocalToolKeys.current) return StudioTool(icon, label, tag, enabled, says, onClick = onClick)
    val tint = if (enabled) AllThisColors.Ink else AllThisColors.InkMuted.copy(alpha = 0.6f)
    Column(
        Modifier.widthIn(min = 68.dp, max = 116.dp).heightIn(min = 58.dp).clip(RoundedCornerShape(Radii.md)).pressable(enabled, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = says; role = Role.Button; if (!enabled) stateDescription = "No disponible" }.padding(horizontal = 5.dp, vertical = 6.dp).testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(23.dp))
        UpTo(1.5f) { Text(label, style = MaterialTheme.typography.labelSmall, color = tint, textAlign = TextAlign.Center, maxLines = 2) }
    }
}

internal class VideoToolActions(val go: (VideoPlace) -> Unit, val color: (VideoColorPart) -> Unit, val sound: (music: Boolean) -> Unit, val add: (files: Boolean) -> Unit, val music: (swap: Boolean) -> Unit, val layer: (LayerAdd) -> Unit, val above: (files: Boolean) -> Unit, val write: (Saying) -> Unit, val borrow: (files: Boolean) -> Unit, val swap: (files: Boolean) -> Unit, val apart: (top: Boolean) -> Unit)

/** La fila de herramientas. [canAdd]: no se está trayendo nada. Solo sale lo que ya funciona. */
@Composable
internal fun VideoTools(desk: VideoDesk, layers: LayerDesk, row: VideoRow, canAdd: Boolean, act: VideoToolActions) {
    val c = desk.clip; val n = desk.edit.clips.size; val i = desk.current; val has = c != null; val m = desk.sound; val chosen = layers.page().chosen(layers.view.selected)
    ToolRow(row to if (row == VideoRow.LAYER) chosen.isNotEmpty() else if (row == VideoRow.TOP) desk.top != null else if (row == VideoRow.TALK) desk.caption != null else (m != null), if (row == VideoRow.ALL) null else ({ act.go(VideoPlace()) })) {
        when (row) {
            VideoRow.ALL -> {
                RowTool(Icons.Outlined.ContentCut, "Editar", "editor-grupo-montaje", has, "Editar el trozo") { act.go(VideoPlace(VideoRow.CLIP)) }
                RowTool(Icons.Outlined.MusicNote, "Audio", "editor-grupo-audio", has) { if (m == null) desk.pick(desk.edit.sounds.singleOrNull()?.id); act.go(VideoPlace(VideoRow.AUDIO)) }
                if (VideoEngine.paints) {
                    RowTool(Icons.Outlined.TextFields, "Texto", "editor-grupo-texto", has && !layers.full, "Añadir un texto") { act.layer(LayerAdd.TEXT) }
                    RowTool(Icons.Outlined.EmojiEmotions, "Pegatinas", "editor-grupo-pegatinas", has && !layers.full, "Añadir una pegatina") { act.layer(LayerAdd.STICKERS) }
                    RowTool(Icons.Outlined.Layers, "Encima", "editor-grupo-encima", has, "Lo que va encima del vídeo") { act.go(VideoPlace(VideoRow.LAYER)) }
                    RowTool(Icons.Outlined.Subtitles, "Subtítulos", "editor-grupo-subtitulos", has) { act.go(VideoPlace(VideoRow.TALK)) }
                    RowTool(Icons.Outlined.Flare, "Efectos", "editor-grupo-efecto", has, "Efectos del trozo") { act.go(VideoPlace(VideoRow.CLIP, "efecto")) }
                    RowTool(Icons.Outlined.FilterVintage, "Filtros", "editor-grupo-color", has) { act.color(VideoColorPart.FILTERS) }
                    RowTool(AllThisIcons.Tune, "Ajustar", "editor-grupo-ajustar", has) { act.color(VideoColorPart.COLOR) }
                }
                RowTool(Icons.Outlined.AspectRatio, "Formato", "editor-grupo-formato", has) { act.go(VideoPlace(VideoRow.ALL, "formato")) }
            }
            VideoRow.CLIP -> {
                RowTool(Icons.Outlined.ContentCut, "Dividir", "video-dividir", desk.canSplit, if (desk.canCut && !desk.canSplit) "Dividir aquí. La transición de al lado no cabría" else "Dividir aquí") { desk.split() }
                RowTool(Icons.Outlined.FirstPage, "Empezar aquí", "video-empezar", desk.canCut, "Quitar del trozo lo de antes") { desk.cutAway(true) }
                RowTool(Icons.Outlined.LastPage, "Acabar aquí", "video-acabar", desk.canCut, "Quitar del trozo lo de después") { desk.cutAway(false) }
                RowTool(Icons.Outlined.Straighten, "Recortar", "editor-grupo-recortar", has, "Recortar por fotogramas") { act.go(VideoPlace(row, "recortar")) }
                RowTool(Icons.Outlined.Speed, "Velocidad", "editor-grupo-velocidad", has) { act.go(VideoPlace(row, "velocidad")) }
                RowTool(Icons.AutoMirrored.Outlined.VolumeUp, "Volumen", "editor-grupo-sonido", has) { act.sound(false) }
                LevelTool("video-puntos", desk.levelled(LevelOf.CLIP) != null, "Puntos de volumen del trozo") { act.go(VideoPlace(row, "puntos")) }
                ToneTool("video-tono", desk.levelled(LevelOf.CLIP) != null, "Ecualizador del trozo") { act.go(VideoPlace(row, "tono")) }
                ApartTool(desk, false, canAdd, "Separar sonido del trozo", act.apart)
                if (VideoEngine.paints) RowTool(Icons.Outlined.JoinInner, "Transición", "editor-grupo-transicion", n > 1, "Transición entre dos trozos") { desk.join(); act.go(VideoPlace(row, "transicion")) }
                if (VideoEngine.paints) RowTool(Icons.Outlined.Flare, "Efectos", "editor-grupo-efecto-trozo", has, "Efectos del trozo") { act.go(VideoPlace(row, "efecto")) }
                RowTool(Icons.Outlined.Crop, "Encuadre", "editor-grupo-encuadre", has) { act.go(VideoPlace(row, "encuadre")) }
                RowTool(Icons.Outlined.SwapHoriz, "Cambiar vídeo", "video-cambiar", has && canAdd, "Poner otro vídeo en el lugar de este trozo") { act.swap(false) }
                RowTool(AllThisIcons.Files, "Cambiar desde Archivos", "video-cambiar-archivos", has && canAdd, "Poner un vídeo de Archivos en el lugar de este trozo") { act.swap(true) }
                RowTool(AllThisIcons.Duplicate, "Duplicar", "video-duplicar", has && n < VideoEdit.LIMIT, "Duplicar el trozo") { desk.duplicate() }
                RowTool(AllThisIcons.Delete, "Quitar", "video-quitar", has, "Quitar el trozo") { desk.remove() }
                RowTool(AllThisIcons.Add, "Añadir detrás", "video-anadir", canAdd, "Añadir vídeos detrás de este trozo") { act.add(false) }
                RowTool(AllThisIcons.Files, "Desde Archivos", "video-anadir-archivos", canAdd, "Añadir desde Archivos, detrás de este trozo") { act.add(true) }
                RowTool(AllThisIcons.Back, "Mover antes", "video-mover-antes", has && i > 0, "Mover el trozo antes del anterior") { desk.move(-1) }
                RowTool(AllThisIcons.Arrow, "Mover después", "video-mover-despues", has && i < n - 1, "Mover el trozo después del siguiente") { desk.move(1) }
                RowTool(Icons.Outlined.SkipPrevious, "Corte anterior", "video-corte-antes", has && desk.at > 0) { desk.jump(false) }
                RowTool(Icons.Outlined.SkipNext, "Corte siguiente", "video-corte-despues", has && desk.at < desk.end) { desk.jump(true) }
            }
            VideoRow.AUDIO -> {
                if (m != null) { val name = desk.nameOf(m)
                    RowTool(AllThisIcons.Tune, "Volumen y fundidos", "editor-grupo-musica", true, "Volumen y fundidos: $name") { act.sound(true) }
                    RowTool(Icons.Outlined.Straighten, "Mover y recortar", "editor-grupo-sitio", true, "Mover y recortar: $name") { act.go(VideoPlace(row, "sitio")) }
                    LevelTool("audio-puntos", !m.loops, "Puntos de volumen: $name") { act.go(VideoPlace(row, "puntos")) }
                    RowTool(Icons.Outlined.TouchApp, "Ritmo", "audio-ritmo", true, "Marcas de ritmo: $name") { act.go(VideoPlace(row, "ritmo")) }
                    ToneTool("audio-tono", true, "Ecualizador: $name") { act.go(VideoPlace(row, "tono")) }
                    RowTool(Icons.Outlined.ContentCut, "Dividir", "audio-dividir", desk.canSplitSound, "Dividir aquí: $name") { desk.splitSound() }
                    RowTool(Icons.Outlined.Repeat, if (m.loops) "No repetir" else "Repetir", "audio-repetir", desk.canLoopSound, if (m.loops) "Que suene una sola vez: $name" else if (m.levels.isNotEmpty()) "Repetir hasta el final del vídeo. Quita antes los puntos de volumen: $name" else "Repetir hasta el final del vídeo: $name") { desk.loopSound(!m.loops) }
                    RowTool(AllThisIcons.Duplicate, "Duplicar", "audio-duplicar", desk.canDuplicateSound, "Duplicar detrás: $name") { desk.duplicateSound() }
                    RowTool(Icons.Outlined.MusicNote, "Cambiar", "musica-cambiar", canAdd, "Cambiar por otro archivo: $name") { act.music(true) }
                    RowTool(AllThisIcons.Delete, "Quitar", "musica-quitar", true, "Quitar: $name") { desk.removeSound() }
                }
                RowTool(AllThisIcons.Add, if (desk.edit.sounds.isEmpty()) "Añadir audio" else "Añadir otro", "video-anadir-musica", has && canAdd, if (desk.edit.sounds.isEmpty()) "Añadir audio" else "Añadir otro audio desde la marca") { act.music(false) }
                RowTool(AllThisIcons.Video, "Sonido de un vídeo", "audio-de-video", has && canAdd, "Añadir el sonido de un vídeo de Fotos, sin el vídeo") { act.borrow(false) }
                RowTool(AllThisIcons.Files, "De un vídeo de Archivos", "audio-de-video-archivos", has && canAdd, "Añadir el sonido de un vídeo de Archivos, sin el vídeo") { act.borrow(true) }
                RowTool(Icons.Outlined.Mic, "Grabar voz", "editor-grupo-voz", has && canAdd, "Grabar tu voz desde la marca") { act.go(VideoPlace(row, "voz")) }
                RowTool(Icons.AutoMirrored.Outlined.VolumeUp, "Sonido del trozo", "editor-grupo-sonido", has) { act.sound(false) }
            }
            VideoRow.TOP -> TopTools(desk, canAdd, { act.go(VideoPlace(row, it)) }, act.color, act.above) { act.apart(true) }
            VideoRow.TALK -> CaptionTools(desk, { act.go(VideoPlace(row, it)) }, act.write)
            VideoRow.LAYER -> {
                val free = chosen.none { it.locked }; val one = chosen.singleOrNull(); val v = layers.view
                if (chosen.isNotEmpty()) {
                    if (one != null && free) RowTool(iconOf(ItemTool.CONTENT, one), ItemTool.CONTENT.named(one), "diseno-h-content") { v.tool = ItemTool.CONTENT; act.go(VideoPlace(row, "capa")) }
                    // De una en una, o de un conjunto: con varias sueltas no se sabría a cuál cambia.
                    if (desk.unit(layers)?.ids?.containsAll(layers.view.selected) == true) RowTool(Icons.Outlined.Schedule, "Cuándo se ve", "capa-tiempo") { act.go(VideoPlace(row, "tiempo")) }
                    if (desk.unit(layers)?.ids?.containsAll(layers.view.selected) == true) RowTool(Icons.Outlined.Animation, "Animación", "capa-animacion") { act.go(VideoPlace(row, "animacion")) }
                    if (one != null && free) one.tools(mixes = false).filter { it != ItemTool.CONTENT }.forEach { t -> RowTool(iconOf(t, one), t.named(one), "diseno-h-${t.name.lowercase()}") { v.tool = t; act.go(VideoPlace(row, "capa")) } }
                    if (one == null) RowTool(AllThisIcons.Tune, "Cambiar juntos", "editor-varios", free) { act.go(VideoPlace(row, "varios")) }
                    RowTool(AllThisIcons.Duplicate, "Duplicar", "diseno-duplicar", layers.page().items.size + chosen.size <= layers.most) { layers.duplicate() }
                    RowTool(Icons.Outlined.Layers, "Capas", "editor-grupo-capas", says = "Ordenar, fijar y recuperar las quitadas") { act.go(VideoPlace(row, "capas")) }
                    RowTool(if (free) AllThisIcons.Lock else AllThisIcons.LockOpen, if (free) "Fijar" else "Soltar", "diseno-bloquear") { layers.lock() }
                    RowTool(AllThisIcons.Delete, "Quitar", "diseno-quitar", free) { layers.remove() }
                }
                if (chosen.isEmpty()) AddAbove(has && canAdd, false, act.above)
                if (chosen.isEmpty() && (layers.page().items.isNotEmpty() || desk.past.gone().isNotEmpty())) RowTool(Icons.Outlined.Layers, "Capas", "editor-grupo-capas", says = "Ordenar, fijar y recuperar las quitadas") { act.go(VideoPlace(row, "capas")) }
                layerAdds(layers).forEach { (a, on) -> RowTool(if (chosen.isEmpty()) a.icon else AllThisIcons.Add, a.label, "editor-grupo-${a.tag}", has && on, if (a == LayerAdd.PHOTO) "Añadir una foto encima" else a.says) { act.layer(a) } }
            }
        }
    }
}

@Composable
internal fun LevelTool(tag: String, on: Boolean, says: String, go: () -> Unit) = RowTool(Icons.Outlined.Timeline, "Puntos de volumen", tag, on, says, go)
@Composable
internal fun ToneTool(tag: String, on: Boolean, says: String, go: () -> Unit) = RowTool(Icons.Outlined.Equalizer, "Ecualizador", tag, on, says, go)
/** Su sonido pasa a la fila de los audios, y el vídeo se queda callado. */
@Composable
internal fun ApartTool(desk: VideoDesk, top: Boolean, canAdd: Boolean, says: String, apart: (top: Boolean) -> Unit) =
    RowTool(Icons.Outlined.GraphicEq, "Separar sonido", if (top) "encima-separar" else "video-separar", canAdd && desk.liftOf(top) != null, says) { apart(top) }

/** Encima del panel abierto: qué es y cómo se cierra. Lo hecho ya está guardado. */
@Composable
internal fun VideoPanelHead(title: String, tab: String, lined: Boolean = true, extra: @Composable () -> Unit = {}, close: () -> Unit) { val line = if (lined) AllThisColors.Outline else Color.Transparent; Row(Modifier.fillMaxWidth().drawBehind { drawLine(line, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) }.padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    UpTo(1.5f) { Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).semantics { heading() }.testTag("editor-abierto-$tab")) }
    extra()
    Box(Modifier.size(48.dp, 44.dp).clip(RoundedCornerShape(Radii.md)).pressable(onClick = close).semantics { contentDescription = if (tab == "exportar") "Cerrar $title" else "Listo. Cerrar $title"; role = Role.Button }.testTag("editor-listo"), contentAlignment = Alignment.Center) { if (tab == "exportar") Icon(AllThisIcons.Close, null, tint = AllThisColors.Ink, modifier = Modifier.size(24.dp)) else Icon(AllThisIcons.Check, null, tint = AllThisColors.Sage, modifier = Modifier.size(26.dp)) }
} }

/** La marca del centro, con un borde oscuro: se ve sobre cualquier imagen. */
internal fun androidx.compose.ui.graphics.drawscope.DrawScope.playhead(c: Color, x: Float, top: Float, bottom: Float) {
    drawLine(Color.Black.copy(alpha = 0.6f), Offset(x, top), Offset(x, bottom), 5.dp.toPx()); drawLine(c, Offset(x, top), Offset(x, bottom), 2.5.dp.toPx())
}

/** Añadir al final, siempre a la vista al lado de los trozos. */
@Composable
internal fun VideoAddLast(enabled: Boolean, modifier: Modifier, add: (files: Boolean) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Box(Modifier.size(48.dp).pressable(enabled) { open = true }.semantics { contentDescription = "Añadir vídeos al final"; role = Role.Button; if (!enabled) stateDescription = "No disponible" }.testTag("video-anadir-final"), contentAlignment = Alignment.Center) {
            Box(Modifier.size(40.dp).shadow(6.dp, RoundedCornerShape(9.dp)).background(if (enabled) Color.White else Color(0xFF8A8A8A)), contentAlignment = Alignment.Center) { Icon(AllThisIcons.Add, null, tint = Color(0xFF161616), modifier = Modifier.size(26.dp)) }
        }
        DropdownMenu(open, { open = false }) {
            DropdownMenuItem({ Text("Vídeos de Fotos") }, { open = false; add(false) }, Modifier.testTag("video-final-fotos"), leadingIcon = { Icon(AllThisIcons.Video, null) })
            DropdownMenuItem({ Text("Vídeos de Archivos") }, { open = false; add(true) }, Modifier.testTag("video-final-archivos"), leadingIcon = { Icon(AllThisIcons.Files, null) })
        }
    }
}
