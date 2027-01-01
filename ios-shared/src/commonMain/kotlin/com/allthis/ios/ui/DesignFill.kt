package com.allthis.ios.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import com.allthis.ios.data.KitBack
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.ios.data.DesignBack
import com.allthis.ios.data.DesignMotif
import com.allthis.ios.data.ReadyBack
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.Radii
import com.allthis.ios.data.DesignKit
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.Designs
import kotlin.math.roundToInt

private const val ALL = "Todos"
private const val USED = "Usados aquí"
internal const val MINE = "Mi estilo"

/** Relleno: un color o un degradado de dos. [none]: se puede dejar transparente. [onAngle] cambia en vivo y [commit] lo apunta.
 * [onPick] da el cambio sobre los dos colores de cada objeto: con varios elegidos, tocar uno no toca el otro. */
@Composable
internal fun Fill(a: Long?, b: Long?, angle: Float, none: Boolean, used: List<Long>, tag: String, onPick: ((Long?, Long?) -> Pair<Long?, Long?>) -> Unit, onAngle: (Float) -> Unit, commit: () -> Unit) {
    var second by remember { mutableStateOf(false) }
    val two = second && b != null
    if (a != null) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Toggle("Degradado", b != null, "$tag-degradado") { val on = b == null; second = on; onPick { x, y -> x to if (on) y ?: Designs.partner(x ?: a) else null } }
        if (b != null) { Toggle("Primer color", !two, "$tag-uno") { second = false }; Toggle("Segundo color", two, "$tag-dos") { second = true } }
    }
    Swatches(if (two) b else a, none && !two, used, tag) { c -> if (c == null) onPick { _, _ -> null to null } else if (two) onPick { x, _ -> x to c } else onPick { _, y -> c to y } }
    if (a != null && b != null) EditorSlider("Dirección", angle, -179f..180f, "${angle.roundToInt()}°".replace('-', '−'), angle, "$tag-direccion", onAngle, commit, reset = null, step = 1f)
}

/** Colores con nombre, combinaciones propias, los del diseño y uno escrito en hexadecimal. [of]: para qué son, si en la pantalla hay más colores. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Swatches(current: Long?, none: Boolean, used: List<Long>, tag: String, inDesign: Boolean = true, of: String = "", onPick: (Long?) -> Unit) {
    var own by remember { mutableStateOf<String?>(null) }
    var set by remember { mutableStateOf(ALL) }
    val kit = rememberKit().getOrNull(); val mine = kit?.colors.orEmpty(); var kept by remember { mutableStateOf<String?>(null) }
    if (set == MINE && mine.isEmpty()) set = ALL
    ToolChips(listOf(ALL) + listOfNotNull(USED.takeIf { inDesign }) + listOfNotNull(MINE.takeIf { mine.isNotEmpty() }) + Designs.palettes.map { it.first }, set, { it }, { "$tag-paleta-${it.lowercase().replace(' ', '-')}" }, { set = it })
    val colors: List<Pair<String, Long?>> = when (set) { ALL -> Designs.colors; USED -> used.map { Designs.colorName(it) to it }; MINE -> mine.map { Designs.colorName(it) to it }; else -> Designs.palettes.first { it.first == set }.second.map { Designs.colorName(it) to it } }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        val list = (if (none) listOf<Pair<String, Long?>>("Transparente" to null) else emptyList()) + colors +
            if (current != null && colors.none { it.second == current }) listOf(Designs.colorName(current) to current) else emptyList()
        list.forEach { (name, c) ->
            val sel = c == current
            Box(
                Modifier.size(48.dp).clip(CircleShape).pressable { onPick(c) }.semantics { contentDescription = name + of; selected = sel; role = Role.Button }.testTag("$tag-${name.lowercase().replace(' ', '-')}").padding(4.dp)
                    .border(if (sel) 3.dp else 1.dp, if (sel) AllThisColors.SageDeep else AllThisColors.InkMuted, CircleShape).padding(if (sel) 5.dp else 1.dp).clip(CircleShape).background(c?.let { Color(it) } ?: Color.White),
                contentAlignment = Alignment.Center,
            ) {
                if (c == null) Icon(AllThisIcons.Close, null, tint = Color(0xFFC62828), modifier = Modifier.size(20.dp))
                else if (sel) Icon(AllThisIcons.Check, null, tint = if (Designs.dark(c)) Color.White else Color.Black, modifier = Modifier.size(18.dp))
            }
        }
    }
    // Con letra grande, «Otro color» baja a otra línea en vez de partir el nombre.
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
        Text(if (current == null) "Transparente" else Designs.colorName(current), style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.padding(horizontal = 8.dp).testTag("$tag-nombre"))
        SubtleButton("Otro color", { own = current?.let(Designs::hex) ?: "#" }, Modifier.heightIn(min = 48.dp).semantics { if (of.isNotEmpty()) contentDescription = "Otro color$of" }.testTag("$tag-otro"))
    }
    if (current != null && kit != null && current !in mine && mine.size < DesignKit.MAX_COLORS) SubtleButton("Guardar en Mi estilo", { kept = DesignKit.color(current) }, Modifier.padding(horizontal = 12.dp).heightIn(min = 48.dp).semantics { contentDescription = "Guardar ${Designs.colorName(current)} en Mi estilo" }.testTag("$tag-guardar"), icon = AllThisIcons.Star)
    kept?.let { DesignHint(it) }
    own?.let { start ->
        var text by remember(start) { mutableStateOf(start) }
        val c = Designs.parseHex(text)
        AlertDialog(
            onDismissRequest = { own = null },
            title = { Text("Otro color") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    AllThisTextField(text, { text = it.take(7) }, "Código del color", Modifier.testTag("$tag-codigo"), supporting = "Seis cifras o letras de la A a la F, como #3F6E46.")
                    Box(Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(Radii.md)).background(c?.let { Color(it) } ?: AllThisColors.SurfaceSubtle).border(1.dp, AllThisColors.Outline, RoundedCornerShape(Radii.md)))
                }
            },
            confirmButton = { TextButton({ own = null; onPick(c) }, Modifier.testTag("$tag-codigo-ok"), enabled = c != null) { Text("Usar") } },
            dismissButton = { TextButton({ own = null }) { Text("Cancelar") } },
        )
    }
}

/** [saved]: la página sin lo que se está arrastrando; con ella se pintan las muestras, para no recalcularlas a cada paso. */
@Composable
internal fun BackgroundPanel(p: DesignPage, saved: DesignPage, used: List<Long>, change: ((DesignPage) -> DesignPage) -> Unit, commit: () -> Unit) {
    fun set(b: DesignBack?) { change { it.copy(back = b) }; commit() }
    BackStrip("Fondos hechos", ReadyBack.all, { it.name }, { "diseno-fondo-hecho-${it.id}" }, { it.on(p) == p }, { it.on(p) }) { r -> change { r.on(it) }; commit() }
    val read = rememberKit(); val mine = read.getOrNull(); val now = KitBack.of(p); var why by remember(now) { mutableStateOf<String?>(null) }; val kept = mine != null && now in mine.backs
    if (!mine?.backs.isNullOrEmpty()) BackStrip("Tus fondos", mine!!.backs.withIndex().toList(), { "Fondo ${it.index + 1}" }, { "diseno-fondo-mio-${it.index}" }, { it.value == now }, { it.value.on(p) }, { "Fondo ${it.index + 1}: ${it.value.says}" }) { b -> change { b.value.on(it) }; commit() }
    Fill(p.background, p.background2, p.gradient, true, used, "diseno-fondo", { f -> change { val (a, b) = f(it.background, it.background2); it.copy(background = a, background2 = b) }; commit() }, { g -> change { it.copy(gradient = g) } }, commit)
    if (p.background == null) DesignHint("Los cuadros grises no salen: solo indican lo transparente. Se conserva al exportar en PNG.")
    if (mine != null) SubtleButton(if (kept) "Ya está en tus fondos" else "Guardar este fondo", { why = DesignKit.addBack(now) }, Modifier.padding(horizontal = 12.dp).heightIn(min = 48.dp).testTag("diseno-fondo-mio-guardar"), icon = Icons.Outlined.BookmarkBorder, enabled = !kept)
    (read.exceptionOrNull()?.message ?: why)?.let { DesignHint(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("diseno-fondo-aviso")) }
    val back = p.back
    BackStrip("Motivo o textura", listOf<DesignMotif?>(null) + DesignMotif.entries, { it?.label ?: "Ninguno" }, { "diseno-motivo-${it?.name?.lowercase() ?: "ninguno"}" }, { it == back?.motif }, { m -> saved.copy(back = m?.let { b(saved.back, it, saved) }) }) { m -> set(m?.let { b(back, it, p) }) }
    if (back != null) {
        Text("Color del motivo", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.padding(horizontal = 20.dp))
        Swatches(back.color, false, used, "diseno-motivo-color", of = " para el motivo") { c -> if (c != null) set(back.copy(color = c)) }
        EditorSlider("Intensidad", back.amount, 0f..1f, "${(back.amount * 100).roundToInt()} %", 1f, "diseno-motivo-intensidad", { v -> change { it.copy(back = it.back?.copy(amount = v)) } }, commit, reset = "Al 100 %", resetLabel = "Intensidad al 100 %")
        EditorSlider("Tamaño", back.size, 0f..1f, "${(back.size * 100).roundToInt()} %", 0.4f, "diseno-motivo-tamano", { v -> change { it.copy(back = it.back?.copy(size = v)) } }, commit, reset = "Al 40 %", resetLabel = "Tamaño al 40 %")
        if (back.motif.random) SubtleButton("Otra disposición", { set(back.copy(seed = back.seed + 1)) }, Modifier.padding(horizontal = 12.dp).heightIn(min = 48.dp).testTag("diseno-motivo-otro"), icon = AllThisIcons.Refresh)
    }
}

/** El motivo [m] con lo que ya estaba elegido (si no se veía nada, entero) o, si es el primero, con un color suave. */
private fun b(now: DesignBack?, m: DesignMotif, p: DesignPage) = now?.copy(motif = m, amount = if (now.amount > 0) now.amount else 1f) ?: DesignBack(m, DesignBack.tint(p.background))

/** Una tira de fondos dibujados de verdad, con su nombre. */
@Composable
private fun <T> BackStrip(title: String, all: List<T>, name: (T) -> String, tag: (T) -> String, on: (T) -> Boolean, look: (T) -> DesignPage, /** Lo que dice VoiceOver, si no basta el nombre. */ says: (T) -> String = name, pick: (T) -> Unit) {
    Text(title, style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.padding(horizontal = 20.dp).testTag("diseno-tira-${title.substringBefore(' ').lowercase()}"))
    LazyRow(Modifier.fillMaxWidth().testTag("diseno-tira-${title.substringBefore(' ').lowercase()}-lista"), rememberLazyListState(maxOf(0, all.indexOfFirst(on) - 1)), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(all) { x -> val sel = on(x); val p = look(x).copy(width = 400, height = 300, items = emptyList())
            Column(Modifier.clip(RoundedCornerShape(Radii.md)).pressable { if (!sel) pick(x) }.semantics(mergeDescendants = true) { selected = sel; role = Role.Button }.testTag(tag(x)).padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                DesignPreview(p, { null }, Modifier.size(84.dp, 63.dp).clip(RoundedCornerShape(Radii.sm)).border(if (sel) 3.dp else 1.dp, if (sel) AllThisColors.SageDeep else AllThisColors.Outline, RoundedCornerShape(Radii.sm)))
                Text(name(x), style = MaterialTheme.typography.labelMedium, color = if (sel) AllThisColors.SageDeep else AllThisColors.InkSoft, maxLines = 1, modifier = Modifier.semantics { contentDescription = says(x) })
            }
        }
    }
}

