package com.allthis.ios.ui

import androidx.compose.foundation.layout.FlowRow
import com.allthis.core.designsystem.component.WordText
import com.allthis.core.designsystem.component.spokenName
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.ThemeState
import com.allthis.ios.data.CycleCalendar
import com.allthis.ios.data.ErrandHistory
import com.allthis.ios.data.Format
import com.allthis.ios.data.InventoryMaint
import com.allthis.ios.data.InventoryMore
import com.allthis.ios.data.Maint
import com.allthis.ios.data.PantryEnd
import com.allthis.ios.data.Rec
import com.allthis.ios.data.Store
import com.allthis.ios.data.addErrandLog
import com.allthis.ios.data.finishPantry
import com.allthis.ios.data.removeErrandLog
import com.allthis.ios.data.removeInventoryMaint
import com.allthis.ios.data.reopenPantry
import com.allthis.ios.data.saveInventoryMaint
import com.allthis.ios.data.toggleInventoryMaintToday

// Tercera vuelta de la revisión de registros: calendario del ciclo, historial de las gestiones y despensa «gastado» o «tirado».

private val weekLetters = listOf("L", "M", "X", "J", "V", "S", "D")

@Composable
private fun CardTitle(t: String) = Text(t, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)

/**
 * Calendario del mes con las reglas anotadas, la próxima regla y los días fértiles ESTIMADOS, y una marca en los días con
 * relaciones o con anotaciones (como el calendario de Android). Al tocar un día se abre su anotación (o una nueva).
 */
@Composable
internal fun CycleCalendarCard(records: List<Rec>, typicalCycle: Int = 0, typicalPeriod: Int = 0, forecast: Boolean = true, onDay: (date: String, id: String?) -> Unit) {
    val today = Format.today()
    var ym by remember { mutableStateOf(today.year * 12 + today.month.ordinal) }
    val year = ym / 12
    val month = ym % 12 + 1
    // 11-dic: con la duración típica y sin previsión en el modo embarazo, igual que el calendario de la pantalla nueva.
    val cells = CycleCalendar.month(records, year, month, today, typicalCycle, typicalPeriod, forecast)
    AllThisCard(Modifier.fillMaxWidth().testTag("ciclo-calendario")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton({ ym-- }, Modifier.testTag("ciclo-mes-anterior")) { Icon(AllThisIcons.ChevronLeft, "Mes anterior", tint = AllThisColors.Ink) }
            WordText(Format.month(year, month), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink,
                textAlign = TextAlign.Center, modifier = Modifier.weight(1f).testTag("ciclo-mes"))
            IconButton({ ym++ }, Modifier.testTag("ciclo-mes-siguiente")) { Icon(AllThisIcons.ChevronRight, "Mes siguiente", tint = AllThisColors.Ink) }
        }
        Row(Modifier.fillMaxWidth()) { weekLetters.forEach { Text(it, Modifier.weight(1f), color = AllThisColors.InkMuted, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center) } }
        cells.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                for (i in 0 until 7) {
                    val c = week.getOrNull(i)
                    Box(Modifier.weight(1f).heightIn(min = 44.dp), contentAlignment = Alignment.Center) {
                        if (c != null) CycleDayCell(c, today, onDay)
                    }
                }
            }
        }
        Legend()
        Text("Toca un día para anotarlo. La regla prevista y los días fértiles son una ESTIMACIÓN con tus ciclos anteriores: pueden fallar y no sirven como método anticonceptivo.",
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun CycleDayCell(d: CycleCalendar.Day, today: kotlinx.datetime.LocalDate, onDay: (String, String?) -> Unit) {
    val bg = when { d.period -> AllThisColors.Pink; d.predicted -> AllThisColors.PinkContainer; d.fertile -> AllThisColors.TealContainer; else -> Color.Transparent }
    val fg = when { d.period -> AllThisColors.OnAccent; d.predicted -> AllThisColors.Pink; d.fertile -> AllThisColors.Teal; else -> AllThisColors.Ink }
    val desc = CycleCalendar.describe(d)
    // Se toca la casilla entera, no solo el círculo.
    Box(Modifier.fillMaxWidth().heightIn(min = 44.dp).semantics { contentDescription = desc }.testTag("ciclo-dia-${d.date}").pressable { onDay(d.date.toString(), d.dayId) }, contentAlignment = Alignment.Center) {
    Box(
        Modifier.fillMaxWidth().aspectRatio(1f).padding(2.dp).clip(CircleShape).background(bg)
            .then(if (d.date == today) Modifier.border(2.dp, AllThisColors.SageDark, CircleShape) else if (d.predicted) Modifier.border(1.dp, AllThisColors.Pink, CircleShape) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        WordText(d.date.day.toString(), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = if (d.date == today) FontWeight.Bold else FontWeight.Normal), color = fg)
        // Marcas pequeñas: lavanda = relaciones; gris = síntomas, ánimo o nota.
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 2.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            if (d.sex) Box(Modifier.size(5.dp).clip(CircleShape).background(if (d.period) AllThisColors.OnAccent else AllThisColors.Lavender))
            if (d.notes) Box(Modifier.size(5.dp).clip(CircleShape).background(if (d.period) AllThisColors.OnAccent else AllThisColors.InkSoft))
        }
    }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun Legend() {
    @Composable fun item(color: Color, border: Color?, text: String) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(12.dp).clip(CircleShape).background(color).then(if (border != null) Modifier.border(1.dp, border, CircleShape) else Modifier))
            Spacer(Modifier.width(4.dp))
            Text(text, style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkSoft)
        }
    }
    androidx.compose.foundation.layout.FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item(AllThisColors.Pink, null, "Regla")
        item(AllThisColors.PinkContainer, AllThisColors.Pink, "Regla prevista")
        item(AllThisColors.TealContainer, null, "Días fértiles (estimado)")
        item(AllThisColors.Lavender, null, "Relaciones")
        item(AllThisColors.InkSoft, null, "Síntomas o notas")
    }
}

/** Historial de la gestión con fecha (como el de Android): lo más reciente arriba; se puede apuntar y quitar. */
@Composable
internal fun ErrandHistoryCard(r: Rec, store: Store) {
    val list = ErrandHistory.list(r)
    var text by rememberField("", false, r.id)
    // Sin nada escrito, el día es hoy aunque la pantalla siga abierta desde ayer.
    var day by rememberField<String?>(Format.today().toString(), text.isBlank(), r.id)
    val form = rememberCardForm()
    AllThisCard(Modifier.fillMaxWidth().cardForm(form).testTag("gestion-historial")) {
        CardTitle("Historial")
        if (list.isEmpty()) Text("Apunta lo que vas haciendo: llamadas, papeles entregados, respuestas… Los cambios de estado se apuntan solos.",
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        list.forEach { (i, e) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(Format.date(e.date), style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.SageDeep, modifier = Modifier.width(92.dp))
                Text(e.note, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
                IconButton({ store.removeErrandLog(r.id, i) }) { Icon(AllThisIcons.Close, "Quitar del historial: ${e.note}", tint = AllThisColors.InkMuted, modifier = Modifier.size(18.dp)) }
            }
        }
        DateField("Día", day, { day = it })
        AllThisTextField(text, { text = it }, "Qué ha pasado", Modifier.fillMaxWidth().testTag("gestion-historial-texto"), placeholder = "Llamé y me dicen que…")
        CardSaveButton(form, "Apuntar en el historial", {
            val d = day ?: Format.today().toString()
            store.addErrandLog(r.id, d, text); text = ""
        }, Modifier.fillMaxWidth().testTag("gestion-historial-anadir"), short = "Apuntar", enabled = text.isNotBlank(), icon = AllThisIcons.Add)
    }
}

/**
 * Mantenimientos del objeto (como en Android: varios por objeto, con plantilla, «cada» días o meses, última vez y aviso).
 * Cada uno con «Hecho hoy» (otra vez el mismo día lo deshace), editar y quitar.
 */
@Composable
internal fun InventoryMaintCard(r: Rec, store: Store) {
    val today = Format.today()
    val list = InventoryMaint.list(r)
    var editing by rememberField<Maint?>(null, false, r.id)
    var tplTitle by rememberField(InventoryMore.templateOptions.first(), false, r.id)
    var title by rememberField("", false, r.id)
    var every by rememberField("", false, r.id)
    var unit by rememberField("Meses", false, r.id)
    var last by rememberField<String?>(null, false, r.id)
    var notify by rememberField(true, false, r.id)
    var note by rememberField("", false, r.id)
    fun clear() { editing = null; tplTitle = InventoryMore.templateOptions.first(); title = ""; every = ""; unit = "Meses"; last = null; notify = true; note = "" }
    fun tplOf(m: Maint) = InventoryMaint.template(m)?.title ?: InventoryMore.templateOptions.first()
    fun unitOf(m: Maint) = if (m.unit == "Días") "Días" else "Meses"
    fun edit(m: Maint) {
        editing = m; tplTitle = tplOf(m); title = m.title
        every = m.every?.toString().orEmpty(); unit = unitOf(m); last = m.last; notify = m.notify; note = m.note
    }
    // El que se está cambiando, como está ahora: «Hecho hoy» con el formulario abierto también cuenta, y si se borra no se vuelve a crear.
    val now = editing?.let { e -> list.firstOrNull { it.id == e.id } }
    androidx.compose.runtime.LaunchedEffect(now, editing) {
        val was = editing ?: return@LaunchedEffect
        if (now == null) clear() else if (now != was) {
            tplTitle = adopted(tplTitle, tplOf(was), tplOf(now)); title = adopted(title, was.title, now.title); every = adopted(every, was.every?.toString().orEmpty(), now.every?.toString().orEmpty())
            unit = adopted(unit, unitOf(was), unitOf(now)); last = adopted(last, was.last, now.last); notify = adopted(notify, was.notify, now.notify); note = adopted(note, was.note, now.note); editing = now
        }
    }
    val form = rememberCardForm()
    AllThisCard(Modifier.fillMaxWidth().cardForm(form).testTag("inventario-mantenimientos")) {
        CardTitle("Mantenimientos")
        if (list.isEmpty()) Text("Apunta lo que hay que revisar o limpiar (caldera, filtros, detectores…) y cada cuánto: te aviso cuando toque.",
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        list.sortedBy { InventoryMaint.next(it, today) ?: kotlinx.datetime.LocalDate(9999, 1, 1) }.forEach { m ->
            val i = list.indexOf(m)
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag("mantenimiento-$i")) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(InventoryMaint.title(m), style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink)
                        Text(listOfNotNull(InventoryMaint.everyText(m), m.last?.let { "última: ${Format.date(it)}" } ?: "sin hacer todavía",
                            InventoryMaint.next(m, today)?.takeIf { m.last != null }?.let { "próxima: ${Format.date(it.toString())}" },
                            if (!m.notify && InventoryMaint.every(m) != null) "sin aviso" else null).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        if (m.note.isNotBlank()) Text(m.note, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                        InventoryMaint.badge(m, today)?.let { Spacer(Modifier.size(4.dp)); BadgePill(it) }
                    }
                    IconButton({ edit(m) }, Modifier.testTag("mantenimiento-editar-$i")) { Icon(AllThisIcons.Edit, "Editar ${InventoryMaint.title(m)}", tint = AllThisColors.InkMuted, modifier = Modifier.size(18.dp)) }
                    IconButton({ store.removeInventoryMaint(r.id, m.id); if (editing?.id == m.id) clear() }, Modifier.testTag("mantenimiento-quitar-$i")) {
                        Icon(AllThisIcons.Close, "Quitar ${InventoryMaint.title(m)}", tint = AllThisColors.InkMuted, modifier = Modifier.size(18.dp))
                    }
                }
                val doneToday = today.toString() in m.history
                SubtleButton(if (doneToday) "✓ Hecho hoy" else "Hecho hoy", { store.toggleInventoryMaintToday(r.id, m.id, today) }, Modifier.testTag("mantenimiento-hecho-$i"),
                    color = if (doneToday) AllThisColors.SageDeep else ThemeState.current.accent)
            }
        }
        Text(if (editing == null) "Nuevo mantenimiento" else "Editar «${editing?.let { InventoryMaint.title(it) }}»",
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 8.dp))
        ChoiceChips(InventoryMore.templateOptions, tplTitle, { it }, { tplTitle = it })
        val tpl = InventoryMore.templates.firstOrNull { it.title == tplTitle }
        tpl?.note?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted) }
        AllThisTextField(title, { title = it }, if (tpl == null) "Qué hay que hacer" else "Qué (opcional: «${tpl.title}»)", Modifier.fillMaxWidth().testTag("mantenimiento-titulo"),
            placeholder = "Limpiar el filtro, revisar…")
        val badEvery = every.isNotBlank() && every.trim().toIntOrNull()?.takeIf { it in 1..1200 } == null
        AllThisTextField(every, { every = it.filter { c -> c.isDigit() } }, if (tpl == null) "Cada (número)" else "Cada (vacío: cada ${tpl.months} meses)", Modifier.fillMaxWidth().testTag("mantenimiento-cada"),
            number = true, isError = badEvery, supporting = if (badEvery) "Escribe un número del 1 al 1200" else null)
        ChoiceChips(InventoryMore.units, unit, { it }, { unit = it })
        DateField("Última vez (opcional)", last, { last = it }, allowClear = true)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Avisarme cuando toque", color = AllThisColors.Ink, modifier = Modifier.weight(1f))
            androidx.compose.material3.Switch(notify, { notify = it }, modifier = Modifier.testTag("mantenimiento-aviso").spokenName("Avisarme cuando toque"))
        }
        AllThisTextField(note, { note = it }, "Nota (empresa, teléfono…)", Modifier.fillMaxWidth().testTag("mantenimiento-nota"))
        val valid = (title.isNotBlank() || tpl != null) && !badEvery
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CardSaveButton(form, if (editing == null) "Añadir mantenimiento" else "Guardar cambios", {
                store.saveInventoryMaint(r.id, (now ?: editing ?: Maint("")).copy(title = title, tpl = tpl?.key.orEmpty(), every = every.trim().toIntOrNull(), unit = unit,
                    last = last, notify = notify, note = note))
                clear()
            }, Modifier.weight(1f).testTag("mantenimiento-guardar"), short = if (editing == null) "Añadir" else "Guardar", enabled = valid, icon = if (editing == null) AllThisIcons.Add else AllThisIcons.Check)
            if (editing != null) SubtleButton("Cancelar", { clear() })
        }
        Text("Las plantillas son orientativas: manda el fabricante o el instalador.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
    }
}

/** Despensa: «Gastado» o «Tirado» (como Android); si ya se acabó, cómo y cuándo, y volver a la despensa. */
@Composable
internal fun PantryEndCard(r: Rec, store: Store) {
    AllThisCard(Modifier.fillMaxWidth().testTag("despensa-fin")) {
        if (!r.done) {
            CardTitle("¿Se ha acabado?")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SubtleButton(PantryEnd.USED, { store.finishPantry(r.id, PantryEnd.USED) }, Modifier.testTag("despensa-gastado"), icon = AllThisIcons.Check)
                SubtleButton(PantryEnd.WASTED, { store.finishPantry(r.id, PantryEnd.WASTED) }, Modifier.testTag("despensa-tirado"), icon = AllThisIcons.Close)
            }
        } else {
            Text(listOfNotNull(PantryEnd.of(r), r.doneAt?.let { "el ${Format.date(it)}" }).joinToString(" "), color = AllThisColors.Ink, modifier = Modifier.testTag("despensa-estado"))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val other = if (PantryEnd.of(r) == PantryEnd.WASTED) PantryEnd.USED else PantryEnd.WASTED
                SubtleButton("Fue ${other.lowercase()}", { store.finishPantry(r.id, other) }, Modifier.testTag("despensa-cambiar"))
                SubtleButton("Volver a la despensa", { store.reopenPantry(r.id) }, Modifier.testTag("despensa-volver"))
            }
        }
    }
}
