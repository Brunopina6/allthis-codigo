package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.CropFree
import androidx.compose.material.icons.outlined.FilterVintage
import androidx.compose.material.icons.outlined.FirstPage
import androidx.compose.material.icons.outlined.FlipToBack
import androidx.compose.material.icons.outlined.FlipToFront
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.Interests
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.PictureInPicture
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Wallpaper
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.DesignItem
import com.allthis.ios.data.DesignKind
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.VideoClip
import com.allthis.ios.data.VideoShelf
import com.allthis.ios.data.VideoTime
import com.allthis.ios.data.TopMix
import com.allthis.ios.data.VideoTop
import com.allthis.ios.data.endOf
import com.allthis.ios.data.lastSpot
import com.allthis.ios.data.startOf
import com.allthis.ios.data.stickTop
import com.allthis.ios.data.topLanes
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

// Bloque 4g: vídeos encima del vídeo, en su fila, sobre la imagen y con sus herramientas.

/** «Vídeo encima», o «Vídeo encima 2» si hay varios. */
internal fun VideoDesk.nameOf(t: VideoTop) = if (edit.tops.size < 2) "Vídeo encima" else "Vídeo encima ${edit.tops.map { it.id }.sorted().indexOf(t.id) + 1}"

internal class TopTrack(private val desk: VideoDesk) : TrackKind {
    override val bars get() = desk.edit.tops.map { t -> val a = desk.edit.startOf(t); val b = desk.edit.endOf(t); val name = desk.nameOf(t); TrackBar(t.id, a, b, a + t.clip.length, name, "$name, se ve de ${VideoTime.spoken(a)} a ${VideoTime.spoken(b)}") }
    override val lanes get() = desk.project.edit.topLanes()
    override val picked get() = desk.top?.id
    override val moving get() = desk.lifting
    override fun pick(id: Int?) = desk.raise(id)
    override fun show(id: Int) = desk.revealTop(id)
    override fun move(id: Int, t: Long) = desk.moveTop(t)
    override fun trim(id: Int, left: Boolean, t: Long) = desk.trimTop(left, t)
    override fun stick(id: Int, t: Long, long: Long, mark: Long, near: Long) = desk.edit.stickTop(id, t, long, mark, near)
    override val icon get() = Icons.Outlined.PictureInPicture
    override val tag get() = "video-pista-encima"; override val each get() = "video-encima"
}

/** Su fila, solo si hay alguno. */
@Composable
internal fun VideoTopTracks(desk: VideoDesk, view: TimelineView, open: Boolean, most: Dp, onOpen: () -> Unit) { val track = remember(desk) { TopTrack(desk) }; if (desk.edit.tops.isNotEmpty()) TrackRows(desk, view, track, open, most, onOpen) }

/** En el lienzo son marcos transparentes, detrás de las capas: se tocan, se mueven y encajan como ellas. Sus números no se cruzan con los de las capas. */
internal object TopFrames {
    private const val FROM = 1_000_000
    fun idOf(item: Int?): Int? = item?.takeIf { it > FROM }?.minus(FROM)
    fun of(id: Int) = FROM + id
    fun items(desk: VideoDesk, page: DesignPage): List<DesignItem> { val p = desk.plan ?: return emptyList(); val k = page.width / p.width.toFloat()
        return desk.above.mapNotNull { t -> val (w, h) = desk.sizeOf(t) ?: return@mapNotNull null; DesignItem(of(t.id), DesignKind.SHAPE, t.x * page.width, t.y * page.height, w * k, h * k, t.angle, opacity = 0f) } }
    /** Como lo deja el marco [i]. El tamaño sale de lo que mide el marco, no de lo que [t] ya haya cambiado: el dedo puede avisar dos veces antes de que se dibuje. */
    fun moved(desk: VideoDesk, t: VideoTop, i: DesignItem, page: DesignPage): VideoTop { val p = desk.plan ?: return t; val whole = desk.sizeOf(t.copy(size = 1f))?.first ?: return t; val size = i.w / (whole * page.width / p.width)
        return t.copy(x = i.x / page.width, y = i.y / page.height, size = if (abs(size - t.size) < 0.0005f) t.size else size, angle = i.rotation) }
}

@Composable
internal fun TopTools(desk: VideoDesk, canAdd: Boolean, go: (tab: String) -> Unit, color: (VideoColorPart) -> Unit, add: (files: Boolean) -> Unit, apart: () -> Unit) {
    val t = desk.top; val n = desk.edit.tops.size
    if (t != null) { val name = desk.nameOf(t); val i = desk.edit.tops.indexOfFirst { it.id == t.id }
        RowTool(Icons.Outlined.Schedule, "Cuándo se ve", "encima-tiempo", says = "Cuándo se ve y qué parte: $name") { go("tiempo") }
        RowTool(iconOf(ItemTool.SIZE, DesignItem(0, DesignKind.SHAPE, 0f, 0f, 1f, 1f)), "Tamaño y sitio", "encima-tamano", says = "Tamaño, sitio y giro: $name") { go("tamano") }
        RowTool(Icons.Outlined.Wallpaper, "Quitar color", "encima-croma", says = "Quitar el color del fondo: $name") { go("croma") }
        RowTool(Icons.Outlined.Interests, "Máscara", "encima-mascara", says = "Máscara con forma: $name") { go("mascara") }
        RowTool(Icons.Outlined.CropFree, "Marco", "encima-marco", says = "Marco y esquinas: $name") { go("marco") }
        RowTool(Icons.Outlined.Layers, "Mezcla", "encima-mezcla", says = "Cómo se mezcla con lo de debajo: $name") { go("mezcla") }
        RowTool(Icons.Outlined.ContentCut, "Dividir", "encima-dividir", desk.canSplitTop, "Dividir aquí: $name") { desk.splitTop() }
        RowTool(Icons.Outlined.Speed, "Velocidad", "encima-velocidad", says = "Velocidad: $name") { go("velocidad") }
        RowTool(Icons.AutoMirrored.Outlined.VolumeUp, "Volumen", "encima-sonido", says = "Volumen: $name") { go("sonido") }
        LevelTool("encima-puntos", desk.levelled(LevelOf.TOP) != null, "Puntos de volumen: $name") { go("puntos") }
        ToneTool("encima-tono", desk.levelled(LevelOf.TOP) != null, "Ecualizador: $name") { go("tono") }
        ApartTool(desk, true, canAdd, "Separar sonido: $name") { apart() }
        RowTool(Icons.Outlined.FilterVintage, "Filtros", "encima-filtros", says = "Filtros: $name") { color(VideoColorPart.FILTERS) }
        RowTool(AllThisIcons.Tune, "Ajustar", "encima-ajustar", says = "Ajustar el color: $name") { color(VideoColorPart.COLOR) }
        if (n > 1) { RowTool(Icons.Outlined.FlipToFront, "Traer delante", "encima-delante", i < n - 1, "Traer delante de otro: $name") { desk.liftTop(true) }
            RowTool(Icons.Outlined.FlipToBack, "Llevar detrás", "encima-detras", i > 0, "Llevar detrás de otro: $name") { desk.liftTop(false) } }
        RowTool(AllThisIcons.Duplicate, "Duplicar", "encima-duplicar", desk.canDuplicateTop, "Duplicar detrás: $name") { desk.duplicateTop() }
        RowTool(AllThisIcons.Delete, "Quitar", "encima-quitar", says = "Quitar: $name") { desk.removeTop() }
    }
    AddAbove(canAdd && desk.clip != null, t != null, add)
}
@Composable
internal fun AddAbove(on: Boolean, more: Boolean, add: (files: Boolean) -> Unit) {
    RowTool(if (more) AllThisIcons.Add else AllThisIcons.Video, if (more) "Otro vídeo" else "Vídeo", "encima-anadir", on, "Poner un vídeo encima, desde la marca") { add(false) }
    RowTool(AllThisIcons.Files, "Vídeo de Archivos", "encima-anadir-archivos", on, "Poner encima un vídeo de Archivos, desde la marca") { add(true) }
}

@Composable
internal fun TopPanel(desk: VideoDesk, tab: String) {
    val t = desk.top ?: return Aside("Elige un vídeo de los que van encima.", "encima-sin-elegir")
    when (tab) { "tiempo" -> TopTime(desk, t); "velocidad" -> TopSpeed(desk, t); "sonido" -> TopSound(desk, t); "puntos" -> LevelPanel(desk, LevelOf.TOP); "tono" -> TonePanel(desk, LevelOf.TOP); "marco" -> TopBorder(desk, t); "mezcla" -> TopMixing(desk, t); "croma" -> key(t.id) { HolePanel(desk, t) }; "mascara" -> key(t.id) { MaskPanel(desk, t) }; else -> TopPlace(desk, t) }
    if (desk.jam) TopNote(TOO_MANY, "encima-no-cabe")
}
private const val TOO_MANY = "Más allá no cabe: se juntarían más de ${VideoTop.TOGETHER} vídeos encima a la vez."
@Composable
private fun TopNote(what: String, tag: String) = Text(what, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).semantics { liveRegion = LiveRegionMode.Polite }.testTag(tag))

/** Lo que hay que saber de ellos sin ningún panel abierto, o al ir a exportar. */
@Composable
internal fun TopNotes(desk: VideoDesk) {
    val pile = desk.pile
    if (desk.jam) TopNote(TOO_MANY, "encima-no-cabe")
    else if (pile != null) TopNote("Se juntan $pile vídeos encima a la vez. Con más de ${VideoTop.TOGETHER} puede no verse o no exportarse bien: separa o quita alguno.", "encima-juntos")
}

/** Lo mismo que mover y recortar su barra con el dedo, por fotogramas y sin necesitar puntería. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TopTime(desk: VideoDesk, t: VideoTop) {
    val s = desk.source(t.clip) ?: return; val c = t.clip; val total = desk.edit.duration; val a = desk.edit.startOf(t); val b = desk.edit.endOf(t); val latest = max(1, total - VideoClip.LEAST).toFloat(); val f = desk.frame; fun snap(v: Float) = (v / f.toDouble()).roundToLong() * f
    EditorSlider("Aparece en", a.toFloat().coerceAtMost(latest), 0f..latest, VideoTime.text(a), 0f, "encima-aparece", { desk.moveTop(snap(it)) }, desk::settle, reset = "Al principio", resetLabel = "Que se vea desde el principio", step = f.toFloat())
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SubtleButton("Traer a la marca", { desk.pause(); desk.moveTop(desk.spotted); desk.settle() }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Que aparezca donde va el vídeo" }.testTag("encima-marca"), icon = Icons.Outlined.FirstPage, enabled = a != desk.spotted)
    }
    // Lo que se quita del principio deja de verse: lo demás sigue a su hora.
    fun out(v: Long) = a + ((v - c.from) / c.speed.toDouble()).roundToLong()
    val least = (VideoClip.LEAST * c.speed.toDouble()).roundToLong(); val low = max(0, c.from - (a * c.speed.toDouble()).roundToLong()).toFloat(); val high = max(low + 1, min(c.to - least, c.from + ((desk.edit.lastSpot - a) * c.speed.toDouble()).roundToLong()).toFloat()); val near = min(c.from + least, s.duration - 1).toFloat()
    EditorSlider("Principio de su vídeo", c.from.toFloat().coerceIn(low, high), low..high, VideoTime.text(c.from), low, "encima-principio", { desk.trimTop(true, out(it.toLong())) }, desk::settle, reset = null, step = s.frame.toFloat())
    EditorSlider("Final de su vídeo", c.to.toFloat().coerceIn(near, s.duration.toFloat()), near..s.duration.toFloat(), VideoTime.text(c.to), s.duration.toFloat(), "encima-final", { desk.trimTop(false, if (it >= s.duration.toFloat()) out(s.duration) + 1 else out(it.toLong())) }, desk::settle, reset = "Todo", resetLabel = "Hasta el final de su vídeo", step = s.frame.toFloat())
    Aside("Se ve de ${VideoTime.text(a)} a ${VideoTime.text(b)}" + (if (a + c.length > total) ": acaba con el vídeo de abajo" else "") + ". Va con la imagen de debajo: si mueves o recortas ese trozo, se mueve con él.", "encima-cuando")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TopPlace(desk: VideoDesk, t: VideoTop) {
    EditorSlider("Tamaño", t.size.coerceIn(VideoTop.SMALL, 2f), VideoTop.SMALL..2f, "${(t.size * 100).roundToInt()} %", 1f, "encima-tamano-valor", { v -> desk.tuneTop { it.copy(size = v) } }, desk::settle, reset = "Entero", resetLabel = "Tan grande como cabe entero", step = 0.05f)
    EditorSlider("Opacidad", t.alpha, 0f..1f, "${(t.alpha * 100).roundToInt()} %", 1f, "encima-opacidad", { v -> desk.tuneTop { it.copy(alpha = v) } }, desk::settle, step = 0.05f)
    EditorSlider("Giro", t.angle, -180f..180f, "${t.angle.roundToInt()}°", 0f, "encima-giro", { v -> desk.tuneTop { it.copy(angle = v.roundToInt().toFloat()) } }, desk::settle, step = 1f)
    EditorSlider("Izquierda o derecha", t.x, 0f..1f, "${(t.x * 100).roundToInt()} %", 0.5f, "encima-x", { v -> desk.tuneTop { it.copy(x = v) } }, desk::settle, step = 0.01f)
    EditorSlider("Arriba o abajo", t.y, 0f..1f, "${(t.y * 100).roundToInt()} %", 0.5f, "encima-y", { v -> desk.tuneTop { it.copy(y = v) } }, desk::settle, step = 0.01f)
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SubtleButton("Llenar", { val p = desk.plan; val b = desk.sizeOf(t.copy(size = 1f)); if (p != null && b != null) { desk.tuneTop { it.copy(x = 0.5f, y = 0.5f, angle = 0f, size = max(p.width / b.first, p.height / b.second)) }; desk.settle() } }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Que tape todo el vídeo de abajo" }.testTag("encima-llenar"), icon = Icons.Outlined.Fullscreen)
        SubtleButton("Girar un cuarto", { desk.turnTop() }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Girar un cuarto de vuelta a la derecha" }.testTag("encima-girar"), icon = AllThisIcons.Refresh)
        SubtleButton("Espejo", { desk.mirrorTop() }, Modifier.heightIn(min = 48.dp).testTag("encima-espejo"), icon = AllThisIcons.Compare)
        SubtleButton("Restablecer", { desk.tuneTop { it.fresh() }; desk.settle() }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Restablecer tamaño, sitio, giro y opacidad" }.testTag("encima-restablecer"), enabled = t != t.fresh())
    }
    Aside("También puedes moverlo con el dedo sobre la imagen, y cambiarlo de tamaño o girarlo con dos.")
}

@Composable
private fun TopBorder(desk: VideoDesk, t: VideoTop) {
    EditorSlider("Grosor", t.border, 0f..VideoTop.THICK, if (t.border == 0f) "Sin marco" else "${(t.border * 100).roundToInt()} %", 0f, "encima-grosor", { v -> desk.tuneTop { it.copy(border = v) } }, desk::settle, reset = "Quitar", resetLabel = "Quitar el marco", step = 0.01f)
    EditorSlider("Esquinas", t.corner, 0f..1f, if (t.corner == 0f) "Rectas" else "${(t.corner * 100).roundToInt()} %", 0f, "encima-esquinas", { v -> desk.tuneTop { it.copy(corner = v) } }, desk::settle, reset = "Rectas", resetLabel = "Esquinas rectas", step = 0.05f)
    if (t.border > 0f) Swatches(t.ink, false, emptyList(), "encima-color", inDesign = false, of = " para el marco") { c -> if (c != null) { desk.tuneTop { it.copy(ink = c) }; desk.settle() } }
    Aside(if (t.mask != null) "El marco sigue la forma de la máscara, por dentro." else "El marco va por dentro: tapa un poco el borde de su imagen y no cambia lo que ocupa.")
}

@Composable
private fun TopMixing(desk: VideoDesk, t: VideoTop) {
    ToolChips(TopMix.entries, t.mix, { it.label }, { "encima-mezcla-${it.name.lowercase()}" }, { m -> desk.tuneTop { it.copy(mix = m) }; desk.settle() })
    Aside(t.mix.what, "encima-mezcla-que")
    EditorSlider("Opacidad", t.alpha, 0f..1f, "${(t.alpha * 100).roundToInt()} %", 1f, "encima-mezcla-opacidad", { v -> desk.tuneTop { it.copy(alpha = v) } }, desk::settle, step = 0.05f)
}

@Composable
private fun TopSpeed(desk: VideoDesk, t: VideoTop) { val c = t.clip; val top = min(VideoClip.FASTEST, (c.to - c.from) / VideoClip.LEAST.toFloat()).coerceAtLeast(1f)
    ToolChips(SPEEDS.filter { it <= top }, SPEEDS.firstOrNull { it == c.speed }, ::times, { "encima-velocidad-${(it * 100).roundToInt()}" }, { desk.speedTop(it); desk.settle() })
    EditorSlider("Velocidad", c.speed.coerceIn(VideoClip.SLOWEST, top), VideoClip.SLOWEST..top, times(c.speed), 1f, "encima-velocidad-valor", { desk.speedTop((it * 20).roundToInt() / 20f) }, desk::settle, reset = "Normal", resetLabel = "Velocidad normal", step = 0.05f)
    Aside("Dura ${VideoTime.text(c.length)}" + if (c.speed == 1f) "" else ", y a velocidad normal ${VideoTime.text(c.to - c.from)}")
}

@Composable
private fun TopSound(desk: VideoDesk, t: VideoTop) { val c = t.clip; if (desk.source(c)?.sound != true) return Aside("Este vídeo no tiene sonido.", "encima-sin-sonido")
    Volume(c.volume, "encima-volumen", { v -> desk.dressTop { it.copy(volume = v) } }, desk::settle)
    SubtleButton(if (c.volume == 0f) "Volver a oírlo" else "Silenciar", { desk.dressTop { it.copy(volume = if (c.volume == 0f) 1f else 0f) }; desk.settle() }, Modifier.padding(horizontal = 16.dp).heightIn(min = 48.dp).testTag("encima-silenciar"))
    Fade(true, c.fadeIn, "encima-entrada", c.volume > 0f, { v -> desk.dressTop { it.copy(fadeIn = v) } }, desk::settle)
    Fade(false, c.fadeOut, "encima-salida", c.volume > 0f, { v -> desk.dressTop { it.copy(fadeOut = v) } }, desk::settle)
}
