package com.allthis.ios.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Approval
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.Details
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.FormatColorText
import androidx.compose.material.icons.outlined.InvertColors
import androidx.compose.material.icons.outlined.EmojiEmotions
import androidx.compose.material.icons.outlined.FilterFrames
import androidx.compose.material.icons.outlined.FilterVintage
import androidx.compose.material.icons.outlined.FontDownload
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Opacity
import androidx.compose.material.icons.outlined.OpenWith
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Title
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Transform
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material.icons.outlined.Wallpaper
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material.icons.outlined.WbTwilight
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.Radii
import com.allthis.ios.data.ArtKind
import com.allthis.ios.data.DesignItem
import com.allthis.ios.data.DesignKind
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.DesignShadow
import com.allthis.ios.data.Designs
import com.allthis.ios.data.ExportQuality
import com.allthis.ios.data.ExportRequest
import com.allthis.ios.data.ExportSize
import com.allthis.ios.data.PhotoEdit
import com.allthis.ios.data.PhotoGeometry
import com.allthis.ios.data.PhotoLayers
import com.allthis.ios.data.PhotoProject
import com.allthis.ios.data.canMove
import com.allthis.ios.data.bring
import com.allthis.ios.data.chosen
import com.allthis.ios.data.duplicated
import com.allthis.ios.data.locked
import com.allthis.ios.data.receive
import com.allthis.ios.data.withGroup
import com.allthis.ios.data.without
import kotlinx.coroutines.withContext

/** Lo que se está haciendo con las capas. Se conserva si la app se bloquea con el editor abierto. */
@Stable
internal class LayerView {
    var selected by mutableStateOf(emptySet<Int>())
    /** Se están eligiendo varias: tocar una la suma o la quita. */
    var several by mutableStateOf(false)
    var guides by mutableStateOf<Pair<Float?, Float?>>(null to null)
    var tool by mutableStateOf(ItemTool.CONTENT)
    var writing by mutableStateOf<Writing?>(null)
    var choosing by mutableStateOf<Choosing?>(null)
    var texting by mutableStateOf(false)
    /** La foto que se está recortando. */
    var cutting by mutableStateOf<Int?>(null)
    /** La que se está retocando. */
    var mending by mutableStateOf<Int?>(null)
    /** Se está escribiendo un código QR nuevo. */
    var coding by mutableStateOf(false)
    /** Por dónde va «Luz y color». */
    var light by mutableStateOf(ColorView())
    /** Se está con la curva de [i]: se maneja con el dedo y tiene que verse entera. */
    fun curving(i: DesignItem?) = tool == ItemTool.LIGHT && light.section == ColorSection.CURVES && i != null && ItemTool.LIGHT in i.tools(mixes = false)
    /** Con qué se dibuja a mano. */
    var pen by mutableStateOf(com.allthis.ios.data.Pen())
    /** Por qué no se ha podido añadir algo. */
    var note by mutableStateOf<String?>(null)
}

/** Las capas de una foto como página, con la forma que tendrá el archivo. */
internal class PhotoPaper(private val photo: PhotoProject) {
    private var shape: PhotoEdit? = null; private var size = 0 to 0
    fun page(e: PhotoEdit): DesignPage {
        val s = e.onlyShape(); if (s != shape) { size = PhotoGeometry.plan(photo.width, photo.height, s).let { it.width to it.height }; shape = s }
        return e.layers?.let { PhotoLayers.recast(it, size.first, size.second) } ?: PhotoLayers.page(size.first, size.second)
    }
}

/**
 * Las capas de una foto o de un vídeo mientras se editan: los mismos objetos que el estudio de diseño. Aquí se decide qué cambia; guardar, deshacer y
 * dibujar lo de debajo es del editor ([change] en vivo y [commit] al soltar).
 */
internal class LayerDesk(
    val view: LayerView, private val measurer: TextMeasurer,
    /** Las capas guardadas y, si hay algo a medias, cómo van. */
    private val saved: () -> DesignPage, private val live: () -> DesignPage?, private val change: (DesignPage) -> Unit, private val commit: () -> Unit, val most: Int = PhotoLayers.LIMIT, private val what: String = "una foto",
    /** Quien copia las capas pedidas y dice cuáles son las nuevas, si no basta con copiar los objetos. */
    private val twin: ((Set<Int>) -> Set<Int>)? = null,
    /** Se puede dibujar encima con el dedo. */
    val draws: Boolean = false,
) {
    fun base() = saved()
    fun page() = live() ?: saved()
    val item: DesignItem? get() = view.selected.singleOrNull()?.let(page()::item)

    private fun fit(p: DesignPage, ids: Set<Int>, was: DesignPage) = p.copy(items = p.items.map { i ->
        // Mover o girar no cambia el alto de un texto: no hace falta medirlo.
        val w = was.item(i.id); if (i.id !in ids || i.locked || w != null && i.copy(x = w.x, y = w.y, rotation = w.rotation) == w) i else DesignDraw.fitted(i, measurer)
    })
    /** Mientras se arrastra. */
    fun put(p: DesignPage, ids: Set<Int> = view.selected) = change(fit(p, ids, base()))
    fun edit(ids: Set<Int> = view.selected, f: (DesignItem) -> DesignItem) = put(ids.fold(page()) { p, i -> p.edit(i, f) }, ids)
    fun done() { view.guides = null to null; commit() }
    /** Un cambio de una vez, con su paso en el historial. */
    fun now(f: (DesignPage) -> DesignPage) { done(); change(f(base())); commit() }

    fun drop() { view.selected = emptySet(); view.several = false; view.note = null }
    /** Empezar o dejar de elegir varias. Al dejarlo, lo elegido sigue elegido. */
    fun several() { view.several = !view.several; view.note = if (view.several && view.selected.isEmpty()) "Toca las capas que quieras, en la foto o en la fila." else null }
    /** Tras deshacer puede que lo elegido ya no exista. */
    fun tidy() { val p = base(); view.selected = view.selected.filter { p.item(it) != null }.toSet() }
    fun pick(id: Int, whole: Boolean) { view.note = null; val g = if (whole || view.several) base().withGroup(id) else setOf(id); view.selected = if (!view.several) g else if (view.selected.containsAll(g)) view.selected - g else view.selected + g }
    private fun room(n: Int): Boolean { val ok = base().items.size + n <= most; view.note = if (ok) null else "Caben hasta $most capas en $what. Quita alguna para añadir más."; return ok }
    val full: Boolean get() = page().items.size >= most

    fun add(i: DesignItem) { if (!room(1)) return; now { it.plus(DesignDraw.fitted(Designs.sane(i), measurer)) }; view.selected = setOfNotNull(base().items.lastOrNull()?.id); view.several = false; view.tool = ItemTool.CONTENT }
    fun addAll(l: List<DesignItem>) { if (!room(l.size)) return; var new = emptySet<Int>(); now { p -> p.receive(l.map { DesignDraw.fitted(Designs.sane(it), measurer) }).let { (q, n) -> new = n; q } }; view.selected = new; view.several = false; view.tool = ItemTool.CONTENT }
    /** Blanco y con sombra: se lee sobre casi cualquier foto. */
    fun write(w: Writing) = if (w.id == null) add(Designs.text(base(), w.text).copy(color = 0xFFFFFFFF, shadow = DesignShadow(alpha = 0.6f, blur = 0.12f, distance = 0.03f))) else now { p -> val q = p.edit(w.id) { com.allthis.ios.data.DesignWords.write(it, w.text) }; fit(q, setOf(w.id), p) }
    fun duplicate() { if (!room(view.selected.size)) return; var new = emptySet<Int>(); if (twin != null) { done(); new = twin.invoke(view.selected) } else now { p -> p.duplicated(view.selected).let { (q, n) -> new = n; q } }; if (new.isNotEmpty()) view.selected = new }
    /** Vuelve a poner una quitada. */
    fun bring(g: com.allthis.ios.data.GoneItem): Boolean { if (!room(1)) return false; now { it.bring(g) }; view.selected = emptySet(); return true }
    fun remove() { val ids = view.selected; now { it.without(ids) }; tidy() }
    fun lock(ids: Set<Int> = view.selected) { val on = base().canMove(ids); now { it.locked(ids, on) } }
}

/** Lo que se puede añadir ahora: el logo, solo si hay alguno en «Mi estilo». Con falso: espera a que llegue la otra foto o ya no cabe nada. */
@Composable
internal fun layerAdds(desk: LayerDesk): List<Pair<LayerAdd, Boolean>> {
    val logos = rememberKit().getOrNull()?.logos.orEmpty().isNotEmpty(); val s by com.allthis.ios.data.PhotoBacks.state.collectOnUi(); val full = desk.full; val cut = rememberCut() != null; val kept = rememberKept().let { it.problem != null || !it.list.isNullOrEmpty() }
    return LayerAdd.entries.filter { (it != LayerAdd.LOGO || logos) && (it != LayerAdd.PASTE || cut) && (it != LayerAdd.KEPT || kept) && (it != LayerAdd.DRAW || desk.draws) }.map { it to (!full && (s.adding == null || it != LayerAdd.PHOTO && it != LayerAdd.PASTE && it != LayerAdd.KEPT && it != LayerAdd.LOGO)) }
}

/** Los logos de «Mi estilo», para poner una copia. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun LogosPanel(enabled: Boolean, onLogo: (com.allthis.ios.data.DesignImage) -> Unit) = androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    rememberKit().getOrNull()?.logos.orEmpty().forEachIndexed { n, l -> LogoView(l, Modifier.size(76.dp).pressable(enabled) { onLogo(l) }.semantics { role = Role.Button; contentDescription = "Poner el logo ${n + 1}" }.testTag("editor-logo-$n")) }
}

/** Qué se puede poner sobre la foto. */
internal enum class LayerAdd(val label: String, val icon: ImageVector, val kind: ArtKind?, val tag: String) {
    PHOTO("Foto", AllThisIcons.Photo, null, "foto"), PASTE("Pegar recorte", Icons.Outlined.ContentPaste, null, "pegar-recorte"), KEPT("Guardados", Icons.Outlined.BookmarkBorder, null, "guardados"), TEXT("Texto", Icons.Outlined.TextFields, null, "texto"), STICKERS("Pegatinas", Icons.Outlined.EmojiEmotions, ArtKind.STICKER, "pegatinas"), SHAPES("Formas", Icons.Outlined.Category, null, "formas"),
    TEXTS("Textos con diseño", Icons.Outlined.Title, null, "textos"), ICONS("Iconos", AllThisIcons.Star, ArtKind.ICON, "iconos"), DRAWINGS("Ilustraciones", Icons.Outlined.Palette, ArtKind.DRAWING, "ilustraciones"), DRAW("Dibujar", Icons.Outlined.Draw, null, "dibujar"), CODE("Código QR", AllThisIcons.Qr, null, "qr"), LOGO("Logo", Icons.Outlined.Verified, null, "logo");
    /** Lo que se oye con VoiceOver. */
    val says get() = if (this == PASTE) "Pegar el recorte copiado" else if (this == KEPT) "Poner un recorte o una foto que tienes guardado" else "Añadir ${label.lowercase()}"
    /** La foto y el logo los trae el editor, que también abre el lápiz. */
    fun start(v: LayerView) { v.note = null; when (this) { PHOTO, PASTE, KEPT, LOGO, DRAW -> Unit; CODE -> v.coding = true; TEXT -> v.writing = Writing(null, ""); TEXTS -> v.texting = true; else -> v.choosing = Choosing(null, kind) } }
}

@Composable
internal fun PhotoTopBar(p: PhotoProject, ask: ExportRequest, onAsk: (ExportRequest) -> Unit, exporting: Boolean, close: () -> Unit, onName: () -> Unit, export: () -> Unit) = UpTo(1.35f) {
    BoxWithConstraints(Modifier.fillMaxWidth()) { val narrow = maxWidth < 380.dp
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(44.dp).studioKey().pressable(onClick = close).semantics { contentDescription = "Cerrar el editor"; role = Role.Button }.testTag("editor-volver"), contentAlignment = Alignment.Center) { Icon(AllThisIcons.Close, null, tint = AllThisColors.Ink, modifier = Modifier.size(24.dp)) }
            // Donde no cabe con holgura, el nombre se cambia desde la lista de proyectos.
            if (narrow || LocalDensity.current.fontScale > 1.2f) Spacer(Modifier.weight(1f)) else Box(Modifier.weight(1f)) { val shape = RoundedCornerShape(12.dp)
                Row(Modifier.heightIn(min = 44.dp).clip(shape).background(AllThisColors.Surface).border(1.dp, AllThisColors.Outline, shape).pressable(onClick = onName).semantics(mergeDescendants = true) { contentDescription = "Proyecto ${p.name}. Cambiar el nombre"; role = Role.Button }.padding(horizontal = 12.dp).testTag("editor-nombre"), verticalAlignment = Alignment.CenterVertically) {
                    Text(p.name, style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            val e = p.history.current; val plan = remember(p.history, ask.size) { PhotoGeometry.plan(p.width, p.height, e, ask.size.side) }; var open by remember { mutableStateOf(false) }
            Box {
                SizeButton(if (narrow) "${maxOf(plan.width, plan.height)} px" else "${plan.width} × ${plan.height}", "Tamaño ${plan.width} por ${plan.height}" + (if (e.clears) ", en PNG" else ", calidad ${ask.quality.label}") + ". Cambiar", "editor-medida") { open = true }
                DropdownMenu(open, { open = false }) {
                    @Composable fun head(t: String) = Text(t, style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkSoft, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp).semantics { heading() })
                    @Composable fun choice(label: String, on: Boolean, tag: String, to: ExportRequest) = DropdownMenuItem({ Text(label) }, { open = false; onAsk(to) }, Modifier.semantics { selected = on }.testTag(tag), trailingIcon = if (on) ({ Icon(AllThisIcons.Check, null, tint = AllThisColors.Sage) }) else null)
                    head("Tamaño"); ExportSize.entries.forEach { choice(it.label, it == ask.size, "editor-medida-${it.name.lowercase()}", ask.copy(size = it)) }
                    // Con partes transparentes sale en PNG, que no pierde calidad.
                    if (!e.clears) { HorizontalDivider(color = AllThisColors.Outline); head("Calidad"); ExportQuality.entries.forEach { choice(it.label, it == ask.quality, "editor-calidad-${it.name.lowercase()}", ask.copy(quality = it)) } }
                }
            }
            ExportButton(exporting, export)
        }
    }
}

/** Justo debajo de la imagen. */
@Composable
internal fun PhotoControls(before: Boolean, canCompare: Boolean, compare: () -> Unit, undo: (() -> Unit)?, redo: (() -> Unit)?) = Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
    EditorAction(AllThisIcons.Compare, "Antes", compare, Modifier.testTag("editor-antes"), enabled = canCompare, on = before)
    Spacer(Modifier.weight(1f))
    EditorAction(AllThisIcons.Undo, "Deshacer", { undo?.invoke() }, Modifier.testTag("editor-deshacer"), enabled = undo != null)
    EditorAction(AllThisIcons.Undo, "Rehacer", { redo?.invoke() }, Modifier.testTag("editor-rehacer"), enabled = redo != null, mirrored = true)
}

/** Las capas, en el sitio de las pistas: la foto y, encima, cada cosa en su orden. «Añadir» queda fuera de lo que se desliza. */
@Composable
internal fun LayerStrip(desk: LayerDesk, images: (String) -> androidx.compose.ui.graphics.ImageBitmap?, onAdd: (LayerAdd) -> Unit) {
    val p = desk.page(); val chosen = desk.view.selected; val names = p.titles(); val ui = LocalUiContext.current; var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp).testTag("editor-capas-fila"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LayerChip("Foto", "La foto, debajo de todo", "editor-capa-foto", chosen.isEmpty(), false, { desk.drop() }) { Icon(AllThisIcons.Image, null, tint = AllThisColors.SageDeep, modifier = Modifier.size(22.dp)) }
            p.items.forEach { i -> key(i.id) {
                val on = i.id in chosen; val near = remember { BringIntoViewRequester() }
                LaunchedEffect(on) { if (on) withContext(ui) { near.bringIntoView() } }
                // Tocar una parte de un conjunto lo elige entero; otra vez, solo esa parte.
                LayerChip(if (i.kind == DesignKind.TEXT) Designs.cut(i.text.replace('\n', ' '), 40) else names[i.id].orEmpty(), names[i.id].orEmpty(), "editor-capa-${i.id}", on, i.locked, { desk.pick(i.id, whole = !(on && chosen.size > 1)) }, Modifier.bringIntoViewRequester(near)) {
                    if (i.kind == DesignKind.TEXT) Icon(Icons.Outlined.TextFields, null, tint = AllThisColors.SageDeep, modifier = Modifier.size(22.dp)) else if (i.file != null && images(i.image!!.key) == null) Icon(AllThisIcons.Image, null, tint = AllThisColors.SageDeep, modifier = Modifier.size(22.dp)) else Canvas(Modifier.fillMaxSize().padding(3.dp)) { with(DesignDraw) { sample(i.copy(rotation = 0f), images) } }
                }
            } }
        }
        Box(Modifier.padding(start = 6.dp, end = 12.dp)) {
            val full = desk.full
            Row(Modifier.heightIn(min = 48.dp).studioKey(radius = 12.dp).pressable(!full) { open = true }.semantics(mergeDescendants = true) { contentDescription = "Añadir una capa"; role = Role.Button; if (full) stateDescription = "No caben más" }.padding(horizontal = 10.dp).testTag("editor-anadir"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(AllThisIcons.Add, null, tint = AllThisColors.SageDeep, modifier = Modifier.size(22.dp)); UpTo(1.35f) { Text("Añadir", style = MaterialTheme.typography.labelLarge, color = AllThisColors.Ink, maxLines = 1) }
            }
            DropdownMenu(open, { open = false }) { layerAdds(desk).forEach { (a, can) -> DropdownMenuItem({ Text(a.label) }, { open = false; onAdd(a) }, Modifier.testTag("editor-anadir-${a.name.lowercase()}"), enabled = can, leadingIcon = { Icon(a.icon, null) }) } }
        }
    }
}

@Composable
private fun LayerChip(label: String, says: String, tag: String, on: Boolean, fixed: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, picture: @Composable () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier.heightIn(min = 48.dp).then(if (on) Modifier.clip(shape).background(AllThisColors.SageContainer).border(2.dp, AllThisColors.Sage, shape) else Modifier.clip(shape).background(AllThisColors.Surface).border(1.dp, AllThisColors.Outline, shape))
            .pressable(onClick = onClick).semantics(mergeDescendants = true) { selected = on; role = Role.Button; contentDescription = says; if (fixed) stateDescription = "Fijada" }.padding(start = 6.dp, end = 12.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(34.dp), contentAlignment = Alignment.Center) { picture() }
        UpTo(1.5f) { Text(label, style = MaterialTheme.typography.labelLarge, color = if (on) AllThisColors.SageDeep else AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 130.dp).clearAndSetSemantics {}) }
        if (fixed) Icon(AllThisIcons.Lock, null, tint = AllThisColors.InkSoft, modifier = Modifier.size(16.dp))
    }
}

internal fun iconOf(t: ItemTool, i: DesignItem): ImageVector = when (t) {
    ItemTool.CONTENT -> if (i.kind == DesignKind.TEXT) AllThisIcons.Edit else if (i.kind == DesignKind.IMAGE) AllThisIcons.Image else if (i.code != null) AllThisIcons.Qr else if (i.trace != null) Icons.Outlined.Draw else Icons.Outlined.Category
    ItemTool.CUT -> Icons.Outlined.ContentCut; ItemTool.LIGHT -> Icons.Outlined.WbSunny; ItemTool.FLOOR -> Icons.Outlined.WbTwilight; ItemTool.TILT -> Icons.Outlined.Transform; ItemTool.FONT -> Icons.Outlined.FontDownload; ItemTool.COLOR -> Icons.Outlined.Palette; ItemTool.SIZE -> Icons.Outlined.AspectRatio; ItemTool.PLACE -> Icons.Outlined.OpenWith
    ItemTool.EFFECTS -> Icons.Outlined.AutoAwesome; ItemTool.OPACITY -> Icons.Outlined.Opacity; ItemTool.STYLE -> AllThisIcons.Star; ItemTool.MIX -> Icons.Outlined.InvertColors; ItemTool.WORDS -> Icons.Outlined.FormatColorText; ItemTool.PAST -> Icons.Outlined.History
}

/** Las secciones de abajo. Cada una reúne herramientas que ya funcionan. */
internal enum class PhotoSection(val label: String, val icon: ImageVector) {
    LOOK("Filtros", Icons.Outlined.FilterVintage), RETOUCH("Retoque", Icons.Outlined.AutoFixHigh), ADJUST("Ajustar", AllThisIcons.Tune), ELEMENTS("Elementos", Icons.Outlined.Category), LAYERS("Capas", Icons.Outlined.Layers)
}

/** Qué abre cada herramienta. [background]: null donde el sistema no sabe separar el fondo. */
internal class PhotoToolActions(val go: (String) -> Unit, val shape: (tilt: Boolean) -> Unit, val effects: (EffectSection) -> Unit, val background: (() -> Unit)?, val ground: () -> Unit, val add: (LayerAdd) -> Unit)

/** Lo de abajo, sobre el mismo carbón. No tapa la foto. [slide]: se ha arrastrado, hacia abajo si es verdadero. */
@Composable
internal fun PhotoTray(modifier: Modifier = Modifier, slide: ((Boolean) -> Unit)?, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth()) {
        if (slide != null) Box(Modifier.fillMaxWidth().slides(slide).padding(top = 8.dp, bottom = 6.dp), contentAlignment = Alignment.Center) { Box(Modifier.size(38.dp, 4.dp).clip(CircleShape).background(AllThisColors.OutlineStrong)) }
        content()
    }
}

/** Arrastrar arriba o abajo. Siempre hay un botón que hace lo mismo. */
@Composable
internal fun Modifier.slides(on: (Boolean) -> Unit): Modifier {
    val far = with(LocalDensity.current) { 24.dp.toPx() }; val sum = remember { floatArrayOf(0f) }
    return draggable(rememberDraggableState { sum[0] += it }, Orientation.Vertical, onDragStarted = { sum[0] = 0f }, onDragStopped = { if (sum[0] > far) on(true) else if (sum[0] < -far) on(false) })
}

/** Las cinco secciones. Tocar la que ya está elegida esconde o enseña sus herramientas ([shut]). */
@Composable
internal fun PhotoNav(section: PhotoSection, shut: Boolean, onSection: (PhotoSection) -> Unit) = BoxWithConstraints(Modifier.fillMaxWidth()) { val most = if (maxWidth < 380.dp) 1.05f else 1.3f
    Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp).fillMaxWidth().studioTray().padding(4.dp)) {
        PhotoSection.entries.forEach { s -> val on = s == section
            Column(Modifier.weight(1f).heightIn(min = 56.dp).then(if (on) Modifier.studioKey(true, 16.dp) else Modifier.clip(RoundedCornerShape(16.dp))).pressable(role = Role.Tab) { onSection(s) }.semantics(mergeDescendants = true) { selected = on; if (on && shut) stateDescription = "Herramientas escondidas" }.padding(top = 8.dp, bottom = 8.dp).testTag("editor-seccion-${s.name.lowercase()}"),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Icon(s.icon, null, tint = if (on) AllThisColors.Ink else AllThisColors.InkSoft, modifier = Modifier.size(23.dp))
                UpTo(most) { Text(s.label, style = MaterialTheme.typography.labelSmall, color = if (on) AllThisColors.Ink else AllThisColors.InkSoft, maxLines = 1, softWrap = false) }
            }
        }
    }
}

/** Elegir varias capas a mano. */
@Composable
private fun Several(desk: LayerDesk, n: Int) = StudioTool(AllThisIcons.Tasks, "Varias", "editor-elegir-varias", desk.view.several || n > 1, "Elegir varias capas", desk.view.several, desk::several)

/** Las herramientas de la sección o, con una capa elegida, las suyas. */
@Composable
internal fun PhotoTools(desk: LayerDesk, section: PhotoSection, act: PhotoToolActions, /** Las capas quitadas que se pueden recuperar. */ gone: Int = 0) {
    val p = desk.page(); val ids = desk.view.selected; val l = p.chosen(ids); val i = l.singleOrNull(); val go = act.go
    Row(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (l.isNotEmpty() || desk.view.several) Box(Modifier.padding(start = 8.dp).size(44.dp, 54.dp).clip(RoundedCornerShape(Radii.md)).background(AllThisColors.Surface).border(1.dp, AllThisColors.Outline, RoundedCornerShape(Radii.md)).pressable(onClick = desk::drop).semantics { contentDescription = "Volver a todas las herramientas"; role = Role.Button }.testTag("editor-atras"), contentAlignment = Alignment.Center) { Icon(AllThisIcons.ChevronLeft, null, tint = AllThisColors.Ink) }
        key(if (desk.view.several) "elegir" else if (l.isEmpty()) section else if (i != null) "${i.kind}${i.art != null}${i.code != null}${i.trace != null}" else "varios") { Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp).testTag("editor-herramientas"), horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally)) {
            if (l.isEmpty() && desk.view.several) Several(desk, p.items.size) else if (l.isEmpty()) when (section) {
                PhotoSection.LOOK -> {
                    StudioTool(Icons.Outlined.FilterVintage, "Filtros", "editor-grupo-filtros") { act.effects(EffectSection.FILTERS) }
                    StudioTool(Icons.Outlined.AutoAwesome, "Efectos", "editor-grupo-efectos", says = "Luces, texturas y viñeta") { act.effects(EffectSection.OVERLAY) }
                    StudioTool(Icons.Outlined.FilterFrames, "Marcos", "editor-grupo-marcos") { act.effects(EffectSection.FRAME) }
                }
                PhotoSection.RETOUCH -> {
                    act.background?.let { StudioTool(Icons.Outlined.Wallpaper, "Fondo", "editor-grupo-fondo", says = "Quitar, desenfocar o cambiar el fondo", onClick = it) }
                    StudioTool(AllThisIcons.Swap, "Cambiar foto", "editor-grupo-otra-foto", com.allthis.ios.data.PhotoBacks.state.collectOnUi().value.adding == null, "Cambiar la foto de abajo y dejar las capas", onClick = act.ground)
                    StudioTool(AllThisIcons.MyLocation, "Zonas", "editor-grupo-zonas", says = "Ajustar solo una parte") { go("zonas") }
                    StudioTool(Icons.Outlined.AutoFixHigh, "Borrar", "editor-grupo-borrar", says = "Borrar algo de la foto y rellenar el hueco") { go("borrar") }
                    StudioTool(Icons.Outlined.Approval, "Clonar", "editor-grupo-clonar", says = "Clonar: copiar una parte de la foto encima de otra") { go("clonar") }
                    StudioTool(Icons.Outlined.Details, "Detalle", "editor-grupo-detalle", says = "Nitidez y ruido") { act.effects(EffectSection.DETAIL) }
                }
                PhotoSection.ADJUST -> {
                    StudioTool(Icons.Outlined.Crop, "Recortar", "editor-grupo-editar", says = "Recortar, girar y enderezar") { act.shape(false) }
                    StudioTool(AllThisIcons.Tune, "Luz y color", "editor-grupo-color") { go("color") }
                    StudioTool(Icons.Outlined.Transform, "Perspectiva", "editor-grupo-perspectiva") { act.shape(true) }
                }
                PhotoSection.ELEMENTS -> layerAdds(desk).forEach { (a, can) -> StudioTool(a.icon, a.label, "editor-grupo-${a.tag}", can, a.says) { act.add(a) } }
                PhotoSection.LAYERS -> {
                    if (p.items.isEmpty() && gone > 0) StudioTool(Icons.Outlined.History, "Recuperar", "editor-grupo-capas", says = "Recuperar las capas quitadas") { go("capas") }
                    else StudioTool(Icons.Outlined.Layers, "Ordenar", "editor-grupo-capas", p.items.isNotEmpty(), if (gone > 0) "Ordenar y fijar las capas, y recuperar las quitadas" else "Ordenar y fijar las capas") { go("capas") }
                    StudioTool(AllThisIcons.Swap, "Cambiar foto", "editor-grupo-otra-foto", com.allthis.ios.data.PhotoBacks.state.collectOnUi().value.adding == null, "Cambiar la foto de abajo y dejar las capas", onClick = act.ground)
                    Several(desk, p.items.size)
                }
            } else {
                val free = l.none { it.locked }
                // La primera: mientras se eligen, no cambia de sitio al sumar otra.
                if (desk.view.several) Several(desk, p.items.size)
                if (i != null && free) i.tools().forEach { t -> StudioTool(iconOf(t, i), t.named(i), "diseno-h-${t.name.lowercase()}") { desk.view.tool = t; go("capa") } }
                if (i == null) StudioTool(AllThisIcons.Tune, "Cambiar juntos", "editor-varios", free) { go("varios") }
                StudioTool(AllThisIcons.Duplicate, "Duplicar", "diseno-duplicar", p.items.size + l.size <= PhotoLayers.LIMIT, onClick = desk::duplicate)
                StudioTool(Icons.Outlined.Layers, "Orden", "editor-grupo-capas", says = "Ordenar y fijar las capas") { go("capas") }
                StudioTool(if (free) AllThisIcons.Lock else AllThisIcons.LockOpen, if (free) "Fijar" else "Soltar", "diseno-bloquear") { desk.lock() }
                if (!desk.view.several) Several(desk, p.items.size)
                StudioTool(AllThisIcons.Delete, "Quitar", "diseno-quitar", free, onClick = desk::remove)
                if (i != null && i.group != 0) p.withGroup(i.id).size.let { n -> if (n > 1) StudioTool(Icons.Outlined.Layers, "Elegir las $n", "diseno-grupo-entero", says = "Elegir el grupo de $n") { desk.pick(i.id, whole = true) } }
            }
        } }
    }
}

/** Encima del panel abierto: su nombre, hacerlo más alto y cerrarlo. [tall]: null si ya se ve entero. [slide]: lo mismo, arrastrando. */
@Composable
internal fun PhotoPanelHead(title: String, tab: String, tall: Boolean?, onTall: (Boolean) -> Unit, slide: ((Boolean) -> Unit)?, close: () -> Unit) = Box(if (slide == null) Modifier else Modifier.slides(slide)) {
    VideoPanelHead(title, tab, lined = false, extra = {
        if (tall != null) Box(Modifier.size(48.dp, 44.dp).clip(RoundedCornerShape(Radii.md)).pressable { onTall(!tall) }.semantics { contentDescription = if (tall) "Panel más bajo" else "Panel más alto"; role = Role.Button }.testTag("editor-panel-alto"), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.KeyboardArrowDown, null, tint = AllThisColors.InkSoft, modifier = Modifier.size(26.dp).then(if (tall) Modifier else Modifier.rotate(180f))) }
    }, close = close)
}
