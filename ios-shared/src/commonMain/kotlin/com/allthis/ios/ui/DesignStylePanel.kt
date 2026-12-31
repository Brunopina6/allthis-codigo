package com.allthis.ios.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.Radii
import com.allthis.ios.data.DesignBox
import com.allthis.ios.data.bent
import com.allthis.ios.data.DesignItem
import com.allthis.ios.data.DesignKind
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.DesignShelf
import com.allthis.ios.data.DesignStyle
import com.allthis.ios.data.DesignStyles
import com.allthis.ios.data.Designs
import com.allthis.ios.data.aligned
import com.allthis.ios.data.box
import com.allthis.ios.data.canMove
import com.allthis.ios.data.chosen
import com.allthis.ios.data.distributed
import com.allthis.ios.data.grouped
import com.allthis.ios.data.isGroup
import com.allthis.ios.data.locked
import com.allthis.ios.data.transformed
import com.allthis.ios.data.ungrouped
import com.allthis.ios.data.units
import kotlin.math.roundToInt

// Paneles de la entrega D2: letras, estilos guardados y varios objetos a la vez.

@Composable
internal fun FontChip(label: String, family: FontFamily?, on: Boolean, tag: String, pick: () -> Unit) = Box(
    Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(Radii.pill)).background(if (on) AllThisColors.SageContainer else AllThisColors.Surface)
        .border(1.dp, if (on) AllThisColors.Sage else AllThisColors.Outline, RoundedCornerShape(Radii.pill)).pressable(onClick = pick)
        .semantics { selected = on; role = Role.Button }.padding(horizontal = 16.dp, vertical = 8.dp).testTag(tag),
    contentAlignment = Alignment.Center,
) { Text(label, style = MaterialTheme.typography.titleMedium.let { s -> if (family == null) s else s.copy(fontFamily = family) }, color = if (on) AllThisColors.SageDeep else AllThisColors.InkSoft, maxLines = 1) }

/** Cada letra se enseña escrita con ella misma. Solo salen las que tiene este aparato. */
@Composable
internal fun FontPanel(i: DesignItem, saved: DesignItem, change: ((DesignItem) -> DesignItem) -> Unit, commit: () -> Unit) {
    val fonts = remember { DesignFonts.available() }; val kit = rememberKit().getOrNull(); val mine = kit?.letters.orEmpty()
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // Primero, las de «Mi estilo».
        (mine + listOfNotNull(i.own?.takeIf { o -> mine.none { it.name == o.name } })).forEachIndexed { n, l -> FontChip(l.name, DesignFonts.family(l), l.name == i.own?.name, "diseno-letra-propia-$n") { change { it.copy(own = l) }; commit() } }
        fonts.sortedBy { it != kit?.title && it != kit?.body }.forEach { f -> FontChip(f.label, DesignFonts.family(f), i.own == null && f == i.font, "diseno-letra-${f.name.lowercase()}") { change { it.copy(font = f, own = null) }; commit() } }
    }
    BringLetter(kit != null, i.id)
    i.own?.let { o -> if (DesignFonts.family(o) == null) DesignHint("No se puede leer el archivo de «${o.name}»: el texto se ve y se exporta con la del sistema.", Modifier.testTag("diseno-letra-falta")) }
    if (i.own == null && i.font !in fonts) DesignHint("Este texto usa «${i.font.label}», que no está en este aparato: se ve y se exporta con la del sistema.", Modifier.testTag("diseno-letra-falta"))
    EditorSlider("Entre letras", i.spacing, -0.1f..maxOf(0.5f, saved.spacing), "${(i.spacing * 100).roundToInt()} %".replace('-', '−'), 0f, "diseno-separacion", { n -> change { it.copy(spacing = n) } }, commit, reset = "Normal", resetLabel = "Separación normal entre letras", step = 0.01f)
    // 0 es «el de la letra»; el control empieza en 1 para que no haya un salto.
    // En curva hay una sola línea.
    if (i.bent) return
    EditorSlider("Entre líneas", if (i.line == 0f) 1.2f else i.line, 0.7f..3f, if (i.line == 0f) "Normal" else "${(i.line * 100).roundToInt()} %", 1.2f, "diseno-lineas", { n -> change { it.copy(line = n) } }, commit, reset = null, step = 0.05f)
    SubtleButton("Líneas normales", { change { it.copy(line = 0f) }; commit() }, Modifier.padding(horizontal = 12.dp).testTag("diseno-lineas-normal"), enabled = i.line != 0f)
}

/** Traer archivos de letra a «Mi estilo», y cómo ha ido. Al pasar a otro objeto ([about]) o salir, el aviso ya no viene al caso. */
@Composable
internal fun BringLetter(readable: Boolean, about: Int = 0) {
    DisposableEffect(about) { onDispose { DesignShelf.sayLetter(null) } }
    val shelf by DesignShelf.state.collectOnUi(); val main = mainContext()
    if (readable) SubtleButton(if (shelf.lettering) "Trayendo la letra…" else "Traer una letra", { DesignShelf.pickLetters(main) }, Modifier.padding(horizontal = 12.dp).heightIn(min = 48.dp).testTag("letra-traer"), icon = AllThisIcons.Add, enabled = !shelf.lettering)
    shelf.letterNews?.let { DesignHint(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("letra-aviso")) }
}

@Composable
internal fun StylePanel(i: DesignItem?, apply: (DesignStyle) -> Unit) {
    // Un estilo puede llevar una letra propia: al leer «Mi estilo» se sabe dónde está.
    rememberKit()
    var styles by remember { mutableStateOf(DesignStyles.load()) }
    var problem by remember { mutableStateOf<String?>(null) }
    var naming by remember { mutableStateOf<String?>(null) }
    var toDelete by remember { mutableStateOf<DesignStyle?>(null) }
    fun done(r: Result<List<DesignStyle>>) { problem = r.exceptionOrNull()?.message; if (r.isSuccess) styles = r }
    if (i != null) SubtleButton("Guardar este estilo", { naming = "" }, Modifier.padding(horizontal = 12.dp).testTag("diseno-estilo-guardar"), icon = AllThisIcons.Add)
    (problem ?: styles.exceptionOrNull()?.message)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.padding(horizontal = 20.dp).semantics { liveRegion = LiveRegionMode.Polite }.testTag("diseno-estilo-problema")) }
    val list = styles.getOrNull().orEmpty()
    if (list.isEmpty() && styles.isSuccess) DesignHint(if (i != null) "Guarda el color, la letra, los efectos y la opacidad de un objeto para usarlos en cualquier diseño. El texto y el tamaño no cambian." else "Aún no hay estilos guardados. Para guardar uno, elige un solo objeto y entra en Estilo.", Modifier.testTag("diseno-estilo-vacio"))
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        list.forEach { s ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radii.md)).background(AllThisColors.Surface), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).heightIn(min = 48.dp).pressable { apply(s) }.semantics(mergeDescendants = true) { role = Role.Button; contentDescription = "Aplicar el estilo ${s.name}" }.padding(horizontal = 8.dp).testTag("diseno-estilo-${s.id}"),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(Modifier.size(24.dp).clip(CircleShape).background(DesignDraw.brush(s.color, s.color2, s.gradient, Size(48f, 48f))).border(1.dp, AllThisColors.InkMuted, CircleShape))
                    Text(s.name, style = if (s.kind == DesignKind.TEXT) MaterialTheme.typography.bodyLarge.copy(fontFamily = s.own?.let(DesignFonts::family) ?: DesignFonts.family(s.font)) else MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Box(Modifier.size(48.dp).clip(CircleShape).pressable { toDelete = s }.semantics { contentDescription = "Borrar el estilo ${s.name}"; role = Role.Button }.testTag("diseno-estilo-borrar-${s.id}"), contentAlignment = Alignment.Center) {
                    Icon(AllThisIcons.Delete, null, tint = AllThisColors.InkSoft, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
    naming?.let { n ->
        AlertDialog(
            onDismissRequest = { if (n.isEmpty()) naming = null },
            title = { Text("Nombre del estilo") },
            text = { AllThisTextField(n, { naming = Designs.cut(it, 40) }, "Nombre", Modifier.testTag("diseno-estilo-nombre")) },
            confirmButton = { TextButton({ naming = null; if (i != null) done(DesignStyles.add(n, i)) }, Modifier.testTag("diseno-estilo-nombre-ok"), enabled = n.isNotBlank()) { Text("Guardar") } },
            dismissButton = { TextButton({ naming = null }) { Text("Cancelar") } },
        )
    }
    toDelete?.let { s ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("¿Borrar el estilo «${s.name}»?") },
            text = { Text("No se puede deshacer. Lo que ya lo usa no cambia.") },
            confirmButton = { TextButton({ toDelete = null; done(DesignStyles.remove(s.id)) }, Modifier.testTag("diseno-estilo-borrar-si")) { Text("Borrar") } },
            dismissButton = { TextButton({ toDelete = null }) { Text("Cancelar") } },
        )
    }
}

private enum class ManyTool(val label: String) { PLACE("Colocar"), SIZE("Tamaño y giro"), COLOR("Color"), STYLE("Estilo") }

/** Varios elegidos. [now] hace un cambio de una vez; [change] y [commit], uno en vivo sobre cada objeto; [move], uno en vivo sobre la página [saved]. */
@Composable
internal fun ManyPanel(p: DesignPage, saved: DesignPage, ids: Set<Int>, used: List<Long>, now: ((DesignPage) -> DesignPage) -> Unit, change: ((DesignItem) -> DesignItem) -> Unit, move: ((DesignPage) -> DesignPage) -> Unit, commit: () -> Unit, duplicate: () -> Unit, delete: () -> Unit) {
    val free = p.canMove(ids); val l = p.chosen(ids); val units = p.units(ids).size
    val grouped = p.isGroup(ids)
    var tool by remember { mutableStateOf(ManyTool.PLACE) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(if (grouped) "Grupo de ${l.size}" else "${l.size} elegidos", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.weight(1f).padding(start = 8.dp).testTag("diseno-elegidos"))
        EditorAction(AllThisIcons.Duplicate, "Duplicar", duplicate, Modifier.testTag("diseno-varios-duplicar"))
        EditorAction(if (free) AllThisIcons.Lock else AllThisIcons.LockOpen, if (free) "Fijar" else "Soltar", { now { it.locked(ids, free) } }, Modifier.testTag("diseno-varios-fijar"))
        EditorAction(AllThisIcons.Delete, "Quitar", delete, Modifier.testTag("diseno-varios-quitar"), enabled = free)
    }
    if (!free) return DesignHint("Hay algo fijado entre lo elegido, así que no se mueve ni se cambia nada. Pulsa «Soltar» para editarlo todo.", Modifier.testTag("diseno-varios-fijado"))
    val painted = l.filter { it.painted }
    val tools = if (painted.isEmpty()) listOf(ManyTool.PLACE, ManyTool.SIZE) else ManyTool.entries
    val t = if (tool in tools) tool else ManyTool.PLACE
    // Medidas del conjunto: [b], ahora; [was], antes del cambio, que es de donde se cuenta.
    val b = p.box(ids) ?: return; val was = saved.box(ids) ?: b
    ToolChips(tools, t, { it.label }, { "diseno-varios-${it.name.lowercase()}" }, { tool = it })
    when (t) {
        ManyTool.PLACE -> {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!grouped) Toggle("Agrupar", null, "diseno-agrupar") { now { it.grouped(ids) } }
                if (l.any { it.group != 0 }) Toggle("Desagrupar", null, "diseno-desagrupar") { now { it.ungrouped(ids) } }
            }
            if (!grouped) {
                Text("Alinear entre sí", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.padding(horizontal = 20.dp))
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(Triple("Izquierda", -1, null), Triple("Centro", 0, null), Triple("Derecha", 1, null), Triple("Arriba", null, -1), Triple("En medio", null, 0), Triple("Abajo", null, 1)).forEachIndexed { n, (label, x, y) ->
                        Toggle(label, null, "diseno-alinear-$n") { now { it.aligned(ids, x, y) } }
                    }
                }
                if (units >= 3) {
                    Text("Repartir con el mismo hueco", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.padding(horizontal = 20.dp))
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Toggle("A lo ancho", null, "diseno-repartir-ancho") { now { it.distributed(ids, true) } }
                        Toggle("A lo alto", null, "diseno-repartir-alto") { now { it.distributed(ids, false) } }
                    }
                }
            }
            Text("En el lienzo", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.padding(horizontal = 20.dp))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                fun to(dx: DesignBox.() -> Float, dy: DesignBox.() -> Float) = now { q -> q.box(ids)?.let { q.transformed(ids, 1f, 0f, it.dx(), it.dy()) } ?: q }
                Toggle("Izquierda", null, "diseno-varios-pegar-0") { to({ -left }, { 0f }) }
                Toggle("Centro", null, "diseno-varios-pegar-1") { to({ p.width / 2f - x }, { 0f }) }
                Toggle("Derecha", null, "diseno-varios-pegar-2") { to({ p.width - right }, { 0f }) }
                Toggle("Arriba", null, "diseno-varios-pegar-3") { to({ 0f }, { -top }) }
                Toggle("En medio", null, "diseno-varios-pegar-4") { to({ 0f }, { p.height / 2f - y }) }
                Toggle("Abajo", null, "diseno-varios-pegar-5") { to({ 0f }, { p.height - bottom }) }
            }
            EditorSlider("Izquierda o derecha", b.x, minOf(0f, was.x)..maxOf(p.width.toFloat(), was.x), "${b.x.roundToInt()} px", b.x, "diseno-varios-x", { n -> move { it.transformed(ids, 1f, 0f, n - was.x, 0f) } }, commit, reset = null, step = 1f)
            EditorSlider("Arriba o abajo", b.y, minOf(0f, was.y)..maxOf(p.height.toFloat(), was.y), "${b.y.roundToInt()} px", b.y, "diseno-varios-y", { n -> move { it.transformed(ids, 1f, 0f, 0f, n - was.y) } }, commit, reset = null, step = 1f)
        }
        ManyTool.SIZE -> {
            EditorSlider("Ancho del conjunto", b.w, minOf(Designs.MIN_ITEM, was.w)..maxOf(maxOf(p.width, p.height) * 2f, was.w), "${b.w.roundToInt()} px", b.w, "diseno-varios-ancho", { n -> move { it.transformed(ids, n / was.w, 0f, 0f, 0f) } }, commit, reset = null, step = 1f)
            // Cada objeto tiene su giro, así que no hay un ángulo del conjunto que enseñar: se gira desde donde está.
            Text("Girar el conjunto", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.padding(horizontal = 20.dp))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(-90, -15, -1, 1, 15, 90).forEach { a -> Toggle(if (a < 0) "−${-a}°" else "+$a°", null, "diseno-varios-giro${if (a < 0) "-menos" else "-mas"}-${kotlin.math.abs(a)}") { now { it.transformed(ids, 1f, a.toFloat(), 0f, 0f) } } }
            }
        }
        ManyTool.COLOR -> painted.first().let { i ->
            Fill(i.color, i.color2, i.gradient, false, used, "diseno-color", { f -> change { if (it.kind == DesignKind.IMAGE) it else { val (a, b) = f(it.color, it.color2); it.copy(color = a ?: it.color, color2 = b) } }; commit() }, { g -> change { it.copy(gradient = g) } }, commit)
        }
        ManyTool.STYLE -> StylePanel(null) { s -> change(s::on); commit() }
    }
}
