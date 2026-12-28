package com.allthis.ios.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.Details
import androidx.compose.material.icons.outlined.EmojiEmotions
import androidx.compose.material.icons.outlined.FilterFrames
import androidx.compose.material.icons.outlined.FilterVintage
import androidx.compose.material.icons.outlined.FontDownload
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Opacity
import androidx.compose.material.icons.outlined.OpenWith
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Title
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
    var guides by mutableStateOf<Pair<Float?, Float?>>(null to null)
    var tool by mutableStateOf(ItemTool.CONTENT)
    var writing by mutableStateOf<Writing?>(null)
    var choosing by mutableStateOf<Choosing?>(null)
    var texting by mutableStateOf(false)
    /** Por qué no se ha podido añadir algo. */
    var note by mutableStateOf<String?>(null)
}

/**
 * Las capas de una foto mientras se editan: los mismos objetos que el estudio de diseño. Aquí se decide qué cambia; guardar, deshacer y
 * dibujar la foto es del editor ([change] en vivo y [commit] al soltar).
 */
internal class LayerDesk(
    val view: LayerView, private val measurer: TextMeasurer, private val photo: PhotoProject,
    private val current: () -> PhotoEdit, private val live: () -> PhotoEdit?, private val change: (PhotoEdit) -> Unit, private val commit: () -> Unit,
) {
    private var shape: PhotoEdit? = null; private var size = 0 to 0

    /** La página de [e], con la forma que tendrá el archivo. */
    fun page(e: PhotoEdit): DesignPage {
        val s = e.onlyShape(); if (s != shape) { size = PhotoGeometry.plan(photo.width, photo.height, s).let { it.width to it.height }; shape = s }
        return e.layers?.let { PhotoLayers.recast(it, size.first, size.second) } ?: PhotoLayers.page(size.first, size.second)
    }
    fun base() = page(current())
    fun page() = page(live() ?: current())
    val item: DesignItem? get() = view.selected.singleOrNull()?.let(page()::item)

    private fun fit(p: DesignPage, ids: Set<Int>, was: DesignPage) = p.copy(items = p.items.map { i ->
        // Mover o girar no cambia el alto de un texto: no hace falta medirlo.
        val w = was.item(i.id); if (i.id !in ids || i.locked || w != null && i.copy(x = w.x, y = w.y, rotation = w.rotation) == w) i else DesignDraw.fitted(i, measurer)
    })
    /** Mientras se arrastra. */
    fun put(p: DesignPage, ids: Set<Int> = view.selected) = change((live() ?: current()).copy(layers = fit(p, ids, base())))
    fun edit(ids: Set<Int> = view.selected, f: (DesignItem) -> DesignItem) = put(ids.fold(page()) { p, i -> p.edit(i, f) }, ids)
    fun done() { view.guides = null to null; commit() }
    /** Un cambio de una vez, con su paso en el historial. */
    fun now(f: (DesignPage) -> DesignPage) { done(); change(current().copy(layers = f(base()))); commit() }

    fun drop() { view.selected = emptySet(); view.note = null }
    /** Tras deshacer puede que lo elegido ya no exista. */
    fun tidy() { val p = base(); view.selected = view.selected.filter { p.item(it) != null }.toSet() }
    fun pick(id: Int, whole: Boolean) { view.note = null; view.selected = if (whole) base().withGroup(id) else setOf(id) }
    private fun room(n: Int): Boolean { val ok = base().items.size + n <= PhotoLayers.LIMIT; view.note = if (ok) null else "Caben hasta ${PhotoLayers.LIMIT} capas en una foto. Quita alguna para añadir más."; return ok }
    val full: Boolean get() = page().items.size >= PhotoLayers.LIMIT

    fun add(i: DesignItem) { if (!room(1)) return; now { it.plus(DesignDraw.fitted(Designs.sane(i), measurer)) }; view.selected = setOfNotNull(base().items.lastOrNull()?.id); view.tool = ItemTool.CONTENT }
    fun addAll(l: List<DesignItem>) { if (!room(l.size)) return; var new = emptySet<Int>(); now { p -> p.receive(l.map { DesignDraw.fitted(Designs.sane(it), measurer) }).let { (q, n) -> new = n; q } }; view.selected = new; view.tool = ItemTool.CONTENT }
    /** Blanco y con sombra: se lee sobre casi cualquier foto. */
    fun write(w: Writing) = if (w.id == null) add(Designs.text(base(), w.text).copy(color = 0xFFFFFFFF, shadow = DesignShadow(alpha = 0.6f, blur = 0.12f, distance = 0.03f))) else now { p -> val q = p.edit(w.id) { it.copy(text = w.text) }; fit(q, setOf(w.id), p) }
    fun duplicate() { if (!room(view.selected.size)) return; var new = emptySet<Int>(); now { p -> p.duplicated(view.selected).let { (q, n) -> new = n; q } }; if (new.isNotEmpty()) view.selected = new }
    fun remove() { val ids = view.selected; now { it.without(ids) }; tidy() }
    fun lock(ids: Set<Int> = view.selected) { val on = base().canMove(ids); now { it.locked(ids, on) } }
}

/** Qué se puede poner sobre la foto. */
internal enum class LayerAdd(val label: String, val icon: ImageVector, val kind: ArtKind?) {
    TEXT("Texto", Icons.Outlined.TextFields, null), TEXTS("Textos con diseño", Icons.Outlined.Title, null), STICKERS("Pegatinas", Icons.Outlined.EmojiEmotions, ArtKind.STICKER),
    ICONS("Iconos", AllThisIcons.Star, ArtKind.ICON), DRAWINGS("Ilustraciones", Icons.Outlined.Palette, ArtKind.DRAWING), SHAPES("Formas", Icons.Outlined.Category, null);
    fun start(v: LayerView) { v.note = null; when (this) { TEXT -> v.writing = Writing(null, ""); TEXTS -> v.texting = true; else -> v.choosing = Choosing(null, kind) } }
}

@Composable
internal fun PhotoTopBar(p: PhotoProject, ask: ExportRequest, onAsk: (ExportRequest) -> Unit, exporting: Boolean, close: () -> Unit, export: () -> Unit) = UpTo(1.35f) {
    BoxWithConstraints(Modifier.fillMaxWidth()) { val narrow = maxWidth < 380.dp
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 12.dp, top = 2.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EditorAction(AllThisIcons.Close, "Cerrar", close, Modifier.testTag("editor-volver"), says = "Cerrar el editor", named = false)
            Spacer(Modifier.weight(1f))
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
internal fun LayerStrip(desk: LayerDesk, onAdd: (LayerAdd) -> Unit) {
    val p = desk.page(); val chosen = desk.view.selected; val names = p.titles(); val ui = LocalUiContext.current; var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().background(AllThisColors.SurfaceSubtle).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp).testTag("editor-capas-fila"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LayerChip("Foto", "La foto, debajo de todo", "editor-capa-foto", chosen.isEmpty(), false, { desk.drop() }) { Icon(AllThisIcons.Image, null, tint = AllThisColors.SageDeep, modifier = Modifier.size(22.dp)) }
            p.items.forEach { i -> key(i.id) {
                val on = i.id in chosen; val near = remember { BringIntoViewRequester() }
                LaunchedEffect(on) { if (on) withContext(ui) { near.bringIntoView() } }
                // Tocar una parte de un conjunto lo elige entero; otra vez, solo esa parte.
                LayerChip(if (i.kind == DesignKind.TEXT) Designs.cut(i.text.replace('\n', ' '), 40) else names[i.id].orEmpty(), names[i.id].orEmpty(), "editor-capa-${i.id}", on, i.locked, { desk.pick(i.id, whole = !(on && chosen.size > 1)) }, Modifier.bringIntoViewRequester(near)) {
                    if (i.kind == DesignKind.TEXT) Icon(Icons.Outlined.TextFields, null, tint = AllThisColors.SageDeep, modifier = Modifier.size(22.dp)) else Canvas(Modifier.fillMaxSize().padding(3.dp)) { with(DesignDraw) { sample(i.copy(rotation = 0f)) } }
                }
            } }
        }
        Box(Modifier.padding(start = 6.dp, end = 12.dp)) {
            val full = desk.full
            Row(Modifier.heightIn(min = 48.dp).allEditSoft(RoundedCornerShape(12.dp), 4.dp).pressable(!full) { open = true }.semantics(mergeDescendants = true) { contentDescription = "Añadir una capa"; role = Role.Button; if (full) stateDescription = "No caben más" }.padding(horizontal = 10.dp).testTag("editor-anadir"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(AllThisIcons.Add, null, tint = AllThisColors.SageDeep, modifier = Modifier.size(22.dp)); UpTo(1.35f) { Text("Añadir", style = MaterialTheme.typography.labelLarge, color = AllThisColors.Ink, maxLines = 1) }
            }
            DropdownMenu(open, { open = false }) { LayerAdd.entries.forEach { a -> DropdownMenuItem({ Text(a.label) }, { open = false; onAdd(a) }, Modifier.testTag("editor-anadir-${a.name.lowercase()}"), leadingIcon = { Icon(a.icon, null) }) } }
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

private fun iconOf(t: ItemTool, i: DesignItem): ImageVector = when (t) {
    ItemTool.CONTENT -> if (i.kind == DesignKind.TEXT) AllThisIcons.Edit else Icons.Outlined.Category
    ItemTool.FONT -> Icons.Outlined.FontDownload; ItemTool.COLOR -> Icons.Outlined.Palette; ItemTool.SIZE -> Icons.Outlined.AspectRatio; ItemTool.PLACE -> Icons.Outlined.OpenWith
    ItemTool.EFFECTS -> Icons.Outlined.AutoAwesome; ItemTool.OPACITY -> Icons.Outlined.Opacity; ItemTool.STYLE -> AllThisIcons.Star
}

/** La fila de herramientas: las de toda la foto o, con una capa elegida, las suyas. [go] abre un panel; [effects], uno de los de efectos. */
@Composable
internal fun PhotoTools(desk: LayerDesk, go: (String) -> Unit, effects: (EffectSection) -> Unit, onAdd: (LayerAdd) -> Unit) {
    val p = desk.page(); val ids = desk.view.selected; val l = p.chosen(ids); val i = l.singleOrNull()
    ToolRow(if (l.isEmpty()) "" else if (i != null) "${i.kind}${i.art != null}" else "varios", if (l.isEmpty()) null else desk::drop) {
        if (l.isEmpty()) {
            fun add(a: LayerAdd): () -> Unit = { onAdd(a) }
            RowTool(Icons.Outlined.Crop, "Recortar", "editor-grupo-editar", says = "Recortar, girar y perspectiva") { go("editar") }
            RowTool(LayerAdd.TEXT.icon, "Texto", "editor-grupo-texto", !desk.full, "Añadir texto", add(LayerAdd.TEXT))
            RowTool(LayerAdd.STICKERS.icon, "Pegatinas", "editor-grupo-pegatinas", !desk.full, "Añadir pegatinas, iconos o ilustraciones", add(LayerAdd.STICKERS))
            RowTool(LayerAdd.SHAPES.icon, "Formas", "editor-grupo-formas", !desk.full, "Añadir formas", add(LayerAdd.SHAPES))
            RowTool(Icons.Outlined.FilterVintage, "Filtros", "editor-grupo-filtros") { effects(EffectSection.FILTERS) }
            RowTool(AllThisIcons.Tune, "Ajustar", "editor-grupo-color") { go("color") }
            RowTool(Icons.Outlined.AutoAwesome, "Efectos", "editor-grupo-efectos") { effects(EffectSection.OVERLAY) }
            RowTool(Icons.Outlined.FilterFrames, "Marcos", "editor-grupo-marcos") { effects(EffectSection.FRAME) }
            RowTool(AllThisIcons.MyLocation, "Zonas y fondo", "editor-grupo-zonas") { go("zonas") }
            RowTool(Icons.Outlined.Details, "Detalle", "editor-grupo-detalle") { effects(EffectSection.DETAIL) }
            if (p.items.isNotEmpty()) RowTool(Icons.Outlined.Layers, "Capas", "editor-grupo-capas", says = "Ordenar y fijar las capas") { go("capas") }
        } else {
            val free = l.none { it.locked }
            if (i != null && free) i.tools().forEach { t -> RowTool(iconOf(t, i), t.named(i), "diseno-h-${t.name.lowercase()}") { desk.view.tool = t; go("capa") } }
            if (i == null) RowTool(AllThisIcons.Tune, "Cambiar juntos", "editor-varios", free) { go("varios") }
            RowTool(AllThisIcons.Duplicate, "Duplicar", "diseno-duplicar", p.items.size + l.size <= PhotoLayers.LIMIT, onClick = desk::duplicate)
            RowTool(Icons.Outlined.Layers, "Orden", "editor-grupo-capas", says = "Ordenar y fijar las capas") { go("capas") }
            RowTool(if (free) AllThisIcons.Lock else AllThisIcons.LockOpen, if (free) "Fijar" else "Soltar", "diseno-bloquear") { desk.lock() }
            RowTool(AllThisIcons.Delete, "Quitar", "diseno-quitar", free, onClick = desk::remove)
            if (i != null && i.group != 0) p.withGroup(i.id).size.let { n -> if (n > 1) RowTool(Icons.Outlined.Layers, "Elegir las $n", "diseno-grupo-entero", says = "Elegir el grupo de $n") { desk.pick(i.id, whole = true) } }
        }
    }
}
