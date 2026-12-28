package com.allthis.ios.ui

import com.allthis.core.designsystem.component.WordText
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.ThemeState
import com.allthis.ios.Screen
import com.allthis.ios.data.AgendaCalendar
import com.allthis.ios.data.CalendarText
import com.allthis.ios.data.AppleCalendar
import com.allthis.ios.data.AppleEvent
import com.allthis.ios.data.AppleMerge
import com.allthis.ios.data.CalAccess
import com.allthis.ios.data.linkApple
import com.allthis.ios.data.setAppleCalendar
import com.allthis.core.designsystem.component.SwitchRow
import androidx.compose.runtime.LaunchedEffect
import com.allthis.ios.data.Alerts
import com.allthis.ios.data.AppData
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.CalItem
import com.allthis.ios.data.CalKind
import com.allthis.ios.data.CalendarEntry
import com.allthis.ios.data.Format
import com.allthis.ios.data.Repeat
import com.allthis.ios.data.Store
import com.allthis.ios.data.isoDate
import com.allthis.ios.data.EndMode
import com.allthis.ios.data.MonthMode
import com.allthis.ios.data.RRules
import com.allthis.ios.data.RuleForm
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus

internal enum class CalMode(val label: String) { MONTH("Mes"), WEEK("Semana"), DAY("Día"), AGENDA("Agenda") }

private val weekLetters = listOf("L", "M", "X", "J", "V", "S", "D")

// ---------- Calendario: mes, semana, día y agenda; importar y exportar .ics ----------

@Composable
internal fun CalendarScreen(data: AppData, store: Store, go: (Screen) -> Unit, back: () -> Unit) {
    val today = Format.today()
    // Rediseño (orden 6): al volver a la Agenda se conservan la vista y el día elegidos.
    var mode by androidx.compose.runtime.saveable.rememberSaveable(stateSaver = androidx.compose.runtime.saveable.Saver<CalMode, String>({ it.name }, { CalMode.valueOf(it) })) { mutableStateOf(CalMode.MONTH) }
    var selected by androidx.compose.runtime.saveable.rememberSaveable(stateSaver = androidx.compose.runtime.saveable.Saver<kotlinx.datetime.LocalDate, String>({ it.toString() }, { kotlinx.datetime.LocalDate.parse(it) })) { mutableStateOf(today) }
    var message by remember { mutableStateOf<String?>(null) }
    // Calendario de Apple: se lee cada vez (solo lectura; nada se copia a AllThis).
    var apple by remember { mutableStateOf<List<AppleEvent>>(emptyList()) }
    var appleMsg by remember { mutableStateOf<String?>(null) }
    var appleStatus by remember { mutableStateOf(AppleCalendar.status()) }
    val window = AppleMerge.window(selected, today)
    LaunchedEffect(data.appleCalendarOn, appleStatus, window) {
        apple = emptyList()
        if (data.appleCalendarOn && appleStatus == CalAccess.GRANTED) AppleCalendar.events(window.first.toString(), window.second.toString()) { l, err -> apple = l; appleMsg = err }
    }
    val open: (CalItem) -> Unit = { it ->
        when (it.kind) {
            CalKind.TASK -> go(Screen.TaskEdit(it.refId))
            CalKind.EVENT -> go(Screen.CountdownEdit(it.refId))
            CalKind.ENTRY -> go(Screen.EntryEdit(it.refId, it.date.toString())) // el día abierto: para borrar solo esa ocurrencia
            CalKind.RECORD -> go(Screen.RecordEdit(it.kindKey, it.refId))
            CalKind.DOC -> go(Screen.Documents(it.refId))
            CalKind.APPLE -> appleMsg = "«${it.title}» es del Calendario de Apple: se cambia en la app Calendario."
        }
    }
    // Deslizar de lado: mes, semana o día anterior o siguiente (con una vibración ligera si «Respuesta háptica» está encendida).
    val step: (Int) -> Unit = { n ->
        val next = when (mode) {
            CalMode.MONTH -> LocalDate(selected.year, selected.month, 1).plus(n, DateTimeUnit.MONTH)
            CalMode.WEEK -> selected.plus(7 * n, DateTimeUnit.DAY)
            CalMode.DAY -> selected.plus(n, DateTimeUnit.DAY)
            CalMode.AGENDA -> null
        }
        if (next != null) { selected = next; com.allthis.ios.data.Feedback.play(data, com.allthis.ios.data.HapticKind.LIGHT) }
    }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Calendario", back, icon = AllThisIcons.Calendar) {
            // «Hoy», como en Android: vuelve al día de hoy si se ha navegado a otro.
            if (selected != today) TextButton({ selected = today }, Modifier.testTag("ir-a-hoy")) { Text("Hoy", color = AllThisColors.SageDeep) }
            IconButton({ go(Screen.EntryEdit(null, selected.toString())) }) { Icon(AllThisIcons.Add, "Nueva cita", tint = AllThisColors.SageDark) }
        }
        LazyColumn(Modifier.testTag("calendario-gestos").horizontalSwipe(listOf(mode, data.hapticsOn), { step(-1) }, { step(1) }),
            contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item(key = "modo") { ChoiceChips(CalMode.entries, mode, { it.label }, { mode = it }) }
            when (mode) {
                CalMode.MONTH -> {
                    item(key = "mes") { MonthGrid(data, selected, apple) { selected = it } }
                    dayItems(data, selected, open, apple)
                }
                CalMode.WEEK -> {
                    val start = AgendaCalendar.weekStart(selected)
                    val end = start.plus(6, DateTimeUnit.DAY)
                    item(key = "semana") {
                        Nav(CalendarText.weekTitle(start, end),
                            { selected = selected.minus(7, DateTimeUnit.DAY) }, { selected = selected.plus(7, DateTimeUnit.DAY) })
                    }
                    val all = AgendaCalendar.items(data, start, end, apple).groupBy { it.date }
                    for (i in 0..6) {
                        val day = start.plus(i, DateTimeUnit.DAY)
                        item(key = "s-$day") { DayHeader(day, today) }
                        val list = all[day].orEmpty()
                        if (list.isEmpty()) item(key = "s-$day-0") { Text("—", color = AllThisColors.InkMuted) }
                        items(list, key = { "s-$day-${it.kind}-${it.refId}" }) { ItemRow(it, open) }
                    }
                }
                CalMode.DAY -> {
                    item(key = "dia") {
                        Column {
                            Nav(CalendarText.dayTitle(selected, today), { selected = selected.minus(1, DateTimeUnit.DAY) }, { selected = selected.plus(1, DateTimeUnit.DAY) })
                            Text(AgendaCalendar.relative(selected, today), style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.fillMaxWidth().testTag("dia-relativo"),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        }
                    }
                    // Como Android: «Sin hora» arriba y el resto por horas (de 8 a 20 como mínimo), con la hora actual marcada.
                    val list = AgendaCalendar.items(data, selected, selected, apple)
                    val nowTime = Format.nowLocal()
                    val (untimed, hours) = AgendaCalendar.byHour(list, if (selected == today) nowTime.hour else null)
                    if (list.isEmpty()) item(key = "dia-vacio") { Text("Nada programado este día.", color = AllThisColors.InkSoft) }
                    if (untimed.isNotEmpty()) {
                        item(key = "sin-hora") { Text("Sin hora", style = MaterialTheme.typography.titleSmall, color = AllThisColors.InkSoft) }
                        items(untimed, key = { "u-${it.kind}-${it.refId}" }) { ItemRow(it, open) }
                    }
                    if (list.size > untimed.size) hours.forEach { (h, l) ->
                        item(key = "h-$h") {
                            val current = selected == today && h == nowTime.hour
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("${h.toString().padStart(2, '0')}:00", style = MaterialTheme.typography.labelMedium,
                                    color = if (current) AllThisColors.SageDeep else AllThisColors.InkMuted, modifier = Modifier.width(52.dp))
                                Box(Modifier.weight(1f).height(if (current) 2.dp else 1.dp).background(if (current) ThemeState.current.accent else AllThisColors.Outline))
                            }
                        }
                        items(l, key = { "h-$h-${it.kind}-${it.refId}" }) { ItemRow(it, open) }
                    }
                }
                CalMode.AGENDA -> {
                    val end = today.plus(AgendaCalendar.agendaDays, DateTimeUnit.DAY)
                    val all = AgendaCalendar.items(data, today, end, apple).groupBy { it.date }
                    item(key = "agenda") { Text("De hoy a ${Format.date(end.toString())}", style = MaterialTheme.typography.titleSmall, color = AllThisColors.InkSoft) }
                    if (all.isEmpty()) item(key = "agenda-vacia") { EmptyState(AllThisIcons.Agenda, "Nada en los próximos ${AgendaCalendar.agendaDays} días", "Las tareas con fecha, las cuentas atrás, las citas, los registros con fecha y los documentos que caducan salen aquí.") }
                    all.forEach { (day, list) ->
                        item(key = "a-$day") { DayHeader(day, today, relative = true) }
                        items(list, key = { "a-$day-${it.kind}-${it.refId}" }) { ItemRow(it, open) }
                    }
                }
            }
            item(key = "apple") {
                AllThisCard(Modifier.fillMaxWidth().testTag("calendario-apple")) {
                    Text("Calendario de Apple", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                    SwitchRow("Ver aquí los eventos del iPhone", data.appleCalendarOn, { on ->
                        if (!on) store.setAppleCalendar(false)
                        else if (AppleCalendar.status() == CalAccess.GRANTED) store.setAppleCalendar(true)
                        else AppleCalendar.requestAccess { ok, why ->
                            appleStatus = AppleCalendar.status()
                            if (ok) { store.setAppleCalendar(true); appleMsg = null } else appleMsg = why
                        }
                    }, Modifier.testTag("apple-ver"), subtitle = "Solo se leen: no se copian a AllThis ni se cambian. Lo que añadiste desde AllThis no sale dos veces.")
                    if (data.appleCalendarOn && appleStatus != CalAccess.GRANTED) Text(CalAccess.explain(appleStatus), style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger, modifier = Modifier.testTag("apple-permiso"))
                    if (data.appleCalendarOn && appleStatus == CalAccess.GRANTED) Hint("${apple.size} evento${if (apple.size == 1) "" else "s"} del iPhone entre ${Format.date(window.first.toString())} y ${Format.date(window.second.toString())}.")
                    appleMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("apple-mensaje")) }
                }
            }
            item(key = "ics") {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Text("Archivos de calendario (.ics)", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                    Hint("Importar añade citas (y tareas, si el archivo las trae) sin borrar nada ni repetir lo que ya está. Exportar crea un .ics con tus tareas con fecha, cuentas atrás y citas para Calendario de Apple, Google u otros.")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        SubtleButton("Importar .ics", {
                            BackupFiles.pickText { text -> message = if (text == null) "No se eligió ningún archivo." else store.importIcs(text) }
                        }, Modifier.testTag("importar-ics"), icon = AllThisIcons.Download)
                        SubtleButton("Exportar .ics", {
                            val d = store.data.value; val closed = com.allthis.ios.data.NodeLock.locked(d, com.allthis.ios.data.NodeLock.unlocked.value, com.allthis.ios.data.Biometrics.kind() != null)
                            val shown = com.allthis.ios.data.NodeLock.mask(d, closed); val less = shown.tasks.size < d.tasks.size || shown.events.size < d.events.size || shown.calendar.size < d.calendar.size
                            BackupFiles.share("allthis-calendario.ics", store.exportIcs(closed = closed))
                            message = "Calendario listo para compartir." + if (less) " No lleva lo de las secciones protegidas que siguen cerradas." else ""
                        },
                            Modifier.testTag("exportar-ics"), icon = AllThisIcons.Share)
                    }
                    message?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.testTag("mensaje-ics")) }
                }
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.dayItems(data: AppData, day: LocalDate, open: (CalItem) -> Unit, apple: List<AppleEvent>) {
    val list = AgendaCalendar.items(data, day, day, apple)
    item(key = "titulo-dia") { Text(CalendarText.dayTitle(day, Format.today()), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink, modifier = Modifier.padding(top = 4.dp)) }
    if (list.isEmpty()) item(key = "dia-vacio") { Text("Nada este día.", color = AllThisColors.InkSoft) }
    items(list, key = { "d-${it.kind}-${it.refId}" }) { ItemRow(it, open) }
}

@Composable
private fun Nav(title: String, prev: () -> Unit, next: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(prev) { Icon(AllThisIcons.ChevronLeft, "Anterior", tint = AllThisColors.Ink) }
        WordText(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink, modifier = Modifier.weight(1f))
        IconButton(next) { Icon(AllThisIcons.ChevronRight, "Siguiente", tint = AllThisColors.Ink) }
    }
}

@Composable
private fun DayHeader(day: LocalDate, today: LocalDate, relative: Boolean = false) {
    Text(CalendarText.dayTitle(day, today) + if (relative) " · ${AgendaCalendar.relative(day, today)}" else if (day == today) " · hoy" else "", style = MaterialTheme.typography.titleSmall,
        color = if (day == today) AllThisColors.SageDeep else AllThisColors.InkSoft, modifier = Modifier.padding(top = 6.dp))
}

@Composable
private fun MonthGrid(data: AppData, selected: LocalDate, apple: List<AppleEvent>, onSelect: (LocalDate) -> Unit) {
    val first = LocalDate(selected.year, selected.month, 1)
    val last = first.plus(1, DateTimeUnit.MONTH).minus(1, DateTimeUnit.DAY)
    val monthItems = AgendaCalendar.items(data, first, last, apple)
    val counts = monthItems.groupingBy { it.date }.eachCount()
    val colors = monthItems.groupBy { it.date }.mapValues { (_, l) -> l.map { it.color }.distinct() }
    val today = Format.today()
    val accent = ThemeState.current.accent
    AllThisCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(10.dp)) {
        Nav(Format.month(selected.year, selected.month.ordinal + 1), { onSelect(first.minus(1, DateTimeUnit.MONTH)) }, { onSelect(first.plus(1, DateTimeUnit.MONTH)) })
        Row(Modifier.fillMaxWidth()) { weekLetters.forEach { Text(it, Modifier.weight(1f), color = AllThisColors.InkMuted, style = MaterialTheme.typography.labelMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center) } }
        var day = AgendaCalendar.weekStart(first)
        while (day <= last) {
            Row(Modifier.fillMaxWidth()) {
                for (i in 0..6) {
                    val d = day
                    val inMonth = d.month == selected.month
                    val n = counts[d] ?: 0
                    // Se toca la casilla entera, no solo el círculo: en un iPhone estrecho medía 34.
                    Box(Modifier.weight(1f).heightIn(min = 44.dp).testTag("agenda-dia-$d").pressable { onSelect(d) }
                        .semantics { contentDescription = CalendarText.dayDescription(d, today, n, d == selected) }, contentAlignment = Alignment.Center) {
                    Column(
                        Modifier.fillMaxWidth().aspectRatio(1f).padding(2.dp).clip(CircleShape)
                            .then(if (d == selected) Modifier.background(AllThisColors.SageContainer) else Modifier)
                            .then(if (d == today) Modifier.border(1.5.dp, accent, CircleShape) else Modifier),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                    ) {
                        WordText(d.day.toString(), color = if (inMonth) AllThisColors.Ink else AllThisColors.InkMuted, style = MaterialTheme.typography.bodyMedium)
                        // Puntos por color, como en Android: uno por color distinto (hasta 3); las cuentas atrás con el suyo.
                        val dots = if (inMonth) (colors[d] ?: emptyList()).take(3) else emptyList()
                        Row(Modifier.height(5.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            dots.forEach { c -> Box(Modifier.size(5.dp).clip(CircleShape).background(if (c.isEmpty()) accent else com.allthis.core.designsystem.theme.EventPalettes.byKey(c).accent)) }
                        }
                    }
                    }
                    day = day.plus(1, DateTimeUnit.DAY)
                }
            }
        }
    }
}

@Composable
private fun ItemRow(it: CalItem, open: (CalItem) -> Unit) {
    AllThisCard(Modifier.fillMaxWidth(), onClick = { open(it) }, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                when (it.kind) { CalKind.TASK -> AllThisIcons.Reminders; CalKind.EVENT -> AllThisIcons.Countdown; CalKind.ENTRY -> AllThisIcons.Calendar; CalKind.RECORD -> AllThisIcons.Notes; CalKind.APPLE -> AllThisIcons.CalendarToday; CalKind.DOC -> AllThisIcons.Files },
                null, tint = AllThisColors.SageDark, modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(it.title, style = MaterialTheme.typography.bodyLarge, color = if (it.done) AllThisColors.InkMuted else AllThisColors.Ink,
                    textDecoration = if (it.done) TextDecoration.LineThrough else null)
                Text(listOf(it.time ?: "Todo el día", it.kind.label, it.detail).filter { s -> s.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            }
        }
    }
}

// ---------- Cita del calendario ----------

@Composable
internal fun EntryEditScreen(entry: CalendarEntry?, initialDate: String?, data: AppData, store: Store, onBack: () -> Unit) {
    var title by rememberField(entry?.title.orEmpty(), entry != null)
    var date by rememberField(entry?.date ?: initialDate ?: Format.today().toString(), entry != null)
    var time by rememberField(entry?.time, entry != null)
    var endDate by rememberField(entry?.endDate, entry != null)
    var endTime by rememberField(entry?.endTime, entry != null)
    var place by rememberField(entry?.place.orEmpty(), entry != null)
    var note by rememberField(entry?.note.orEmpty(), entry != null)
    val initialForm = remember(entry) { RuleForm.of(entry) }
    var form by rememberField(initialForm, entry != null)
    var alerts by rememberField(entry?.alerts.orEmpty().toSet(), entry != null)
    var titleTouched by rememberField(false, entry != null)
    var confirmDelete by remember { mutableStateOf(false) }
    // Abierta desde un día del calendario: esa es la ocurrencia que se puede borrar sola.
    val occurrence = initialDate?.takeIf { entry != null && isoDate(it) != null }
    // No se puede terminar antes de empezar (antes se guardaba «de 10:00 hasta las 08:00» sin avisar).
    val endProblem = CalendarText.endProblem(date, time, endDate, endTime)
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(if (entry == null) "Nueva cita" else "Cita", onBack) {
            // 9-dic: una cita suelta se borra al momento (con «Deshacer»); si se repite, se pregunta si solo ese día o toda la serie.
            if (entry != null) IconButton({ if (AgendaCalendar.repeats(entry)) confirmDelete = true else { store.deleteEntry(entry.id); onBack() } }) { Icon(AllThisIcons.Delete, "Borrar cita", tint = AllThisColors.Danger) }
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (entry != null && !entry.uid.startsWith("allthis-ios-")) Hint("Importada de un archivo de calendario. Los cambios se quedan en el iPhone.")
            AllThisTextField(title, { title = it; titleTouched = true }, "Título", Modifier.fillMaxWidth().testTag("cita-titulo"))
            if (titleTouched && title.isBlank()) FieldError("Escribe el título para poder guardar la cita.", Modifier.testTag("cita-error-titulo"))
            AllThisCard(Modifier.fillMaxWidth()) {
                DateField("Día", date, { if (it != null) date = it })
                Spacer(Modifier.height(8.dp))
                TimeField("Empieza", time, { time = it })
                Spacer(Modifier.height(8.dp))
                DateField("Termina (día)", endDate, { endDate = it }, allowClear = true)
                Spacer(Modifier.height(8.dp))
                TimeField("Termina (hora)", endTime, { endTime = it })
                endProblem?.let { FieldError(it, Modifier.padding(top = 6.dp).testTag("cita-fin-problema")) }
                Spacer(Modifier.height(8.dp))
                Text("Repetir", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                Spacer(Modifier.height(6.dp))
                EntryRepeatEditor(form, isoDate(date)) { form = it }
                if (entry != null && entry.exdates.isNotEmpty()) Hint("Ocurrencias borradas: " + entry.exdates.joinToString(", ") { Format.date(it) } + ".")
            }
            AllThisTextField(place, { place = it }, "Lugar (opcional)", Modifier.fillMaxWidth())
            AllThisTextField(note, { note = it }, "Nota (opcional)", Modifier.fillMaxWidth(), singleLine = false, minLines = 2)
            AllThisCard(Modifier.fillMaxWidth()) {
                Text("Avisos", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                Spacer(Modifier.height(6.dp))
                ToggleChips(listOf("0", "30min", "1h", "1d", "2d", "1w"), alerts, { Alerts.label(it) }, { c -> alerts = if (c in alerts) alerts - c else alerts + c })
                RemindersOffNote(data, store)
                Hint(iosNotice)
            }
            if (entry != null) {
                var appleMsg by rememberField<String?>(null)
                if (data.appleLinks[entry.id] != null) Hint("Ya está en el Calendario de Apple (los cambios de aquí no se copian allí).")
                else SubtleButton("Añadir al Calendario de Apple", {
                    AppleCalendar.add(AppleMerge.draft(entry)) { id, why ->
                        if (id != null) { store.linkApple(entry.id, id); appleMsg = "Añadida al Calendario de Apple." } else appleMsg = why
                    }
                }, Modifier.testTag("cita-a-apple"), icon = AllThisIcons.CalendarToday)
                appleMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("cita-apple-mensaje")) }
            }
        }
        FormSaveBar {
            PrimaryButton("Guardar", {
                val base = (entry ?: CalendarEntry("", "", "", date))
                // Si no se ha tocado la repetición ni el día, la regla se queda tal cual (también la importada).
                val f = if (entry != null && form == initialForm && date == entry.date) RuleForm.Fields(entry.repeat, entry.every, entry.until, entry.rule)
                else form.fields(isoDate(date) ?: Format.today())
                store.saveEntry(
                    base.copy(
                        title = title, date = date, time = time, endDate = endDate?.takeIf { isoDate(it) != null && it >= date }, endTime = endTime,
                        place = place, note = note, repeat = f.repeat, every = f.every, until = f.until, rule = f.rule, alerts = alerts.toList(),
                        exdates = if (Repeat.isOn(f.repeat) || f.rule.isNotBlank()) base.exdates else emptyList(),
                    ),
                )
                onBack()
            }, Modifier.fillMaxWidth().testTag("guardar-cita"), enabled = title.isNotBlank() && endProblem == null)
        }
    }
    if (confirmDelete && entry != null) {
        if (AgendaCalendar.repeats(entry)) DeleteSeriesDialog(entry.title, occurrence,
            onOne = { day -> store.deleteOccurrence(entry.id, day); confirmDelete = false; onBack() },
            onAll = { store.deleteEntry(entry.id); confirmDelete = false; onBack() },
            onCancel = { confirmDelete = false })
    }
}

/** Borrar una cita que se repite: solo la ocurrencia del día abierto (queda como excepción) o toda la serie. */
@Composable
private fun DeleteSeriesDialog(title: String, occurrence: String?, onOne: (String) -> Unit, onAll: () -> Unit, onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = AllThisColors.Surface,
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("«$title» se repite. ¿Qué quieres borrar?", color = AllThisColors.Ink, style = MaterialTheme.typography.bodyLarge)
                if (occurrence == null) Hint("Para borrar un solo día, abre la cita desde ese día en el calendario.")
            }
        },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                if (occurrence != null) TextButton({ onOne(occurrence) }, Modifier.testTag("borrar-ocurrencia")) { Text("Solo el ${Format.date(occurrence)}", color = AllThisColors.Danger) }
                TextButton(onAll, Modifier.testTag("borrar-serie")) { Text("Toda la serie", color = AllThisColors.Danger) }
                TextButton(onCancel) { Text("Cancelar", color = AllThisColors.Ink) }
            }
        },
    )
}

private val weekShort = listOf("Lun", "Mar", "Mié", "Jue", "Vie", "Sáb", "Dom")

/** Repetición de una cita: tipo y cada cuántos, días de la semana, «el 2.º lunes», y cuándo termina. */
@Composable
private fun EntryRepeatEditor(form: RuleForm, date: LocalDate?, onChange: (RuleForm) -> Unit) {
    // Cambiar el tipo o el intervalo deja de lado la regla importada que no se sabe mostrar.
    RepeatPicker(form.repeat, form.every) { r, n -> onChange(form.copy(repeat = r, every = n, custom = "")) }
    if (date == null || (!Repeat.isOn(form.repeat) && form.custom.isBlank())) return
    Spacer(Modifier.height(8.dp))
    if (form.custom.isNotBlank()) {
        Hint("Regla del archivo importado: se conserva tal cual mientras no cambies la repetición.", Modifier.testTag("regla-importada"))
        Spacer(Modifier.height(6.dp))
        Text(form.describe(date), style = MaterialTheme.typography.bodySmall, color = AllThisColors.SageDeep, modifier = Modifier.testTag("resumen-repeticion"))
        return
    } else {
        when (form.repeat) {
            Repeat.WEEKLY -> {
                Text("Qué días", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkSoft)
                Spacer(Modifier.height(4.dp))
                val days = form.weekdays.ifEmpty { setOf(date.dayOfWeek) }
                ToggleChips(DayOfWeek.entries.toList(), days, { weekShort[it.ordinal] }, { d ->
                    val next = if (d in days) days - d else days + d
                    if (next.isNotEmpty()) onChange(form.copy(weekdays = next))
                }, Modifier.testTag("dias-semana"))
            }
            Repeat.MONTHLY, Repeat.YEARLY -> {
                val month = if (form.repeat == Repeat.YEARLY) " de ${RRules.monthName(date.month.ordinal + 1)}" else ""
                val day = RRules.dayName(date.dayOfWeek)
                val modes = listOfNotNull(MonthMode.DAY, MonthMode.NTH, MonthMode.LAST.takeIf { RRules.lastInMonth(date) })
                ChoiceChips(modes, form.month.takeIf { it in modes } ?: MonthMode.DAY, { m ->
                    when (m) {
                        MonthMode.DAY -> "El día ${date.day}$month"
                        MonthMode.NTH -> "El ${RRules.nthInMonth(date)}.º $day$month"
                        MonthMode.LAST -> "El último $day$month"
                    }
                }, { onChange(form.copy(month = it)) }, Modifier.testTag("modo-mes"))
            }
            else -> {}
        }
    }
    Spacer(Modifier.height(8.dp))
    Text("Termina", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkSoft)
    Spacer(Modifier.height(4.dp))
    ChoiceChips(EndMode.entries.toList(), form.end, { it.label }, { onChange(form.copy(end = it, until = form.until ?: date.plus(3, DateTimeUnit.MONTH).toString())) }, Modifier.testTag("fin-serie"))
    when (form.end) {
        EndMode.ON -> { Spacer(Modifier.height(6.dp)); DateField("Último día", form.until, { if (it != null) onChange(form.copy(until = it)) }) }
        EndMode.AFTER -> {
            Spacer(Modifier.height(6.dp))
            var text by remember { mutableStateOf(form.count.toString()) }
            AllThisTextField(text, { v -> text = v.filter { it.isDigit() }.take(3); text.toIntOrNull()?.takeIf { it > 0 }?.let { onChange(form.copy(count = it)) } },
                "Cuántas veces en total", Modifier.fillMaxWidth().testTag("veces"), number = true)
        }
        EndMode.NEVER -> {}
    }
    Spacer(Modifier.height(6.dp))
    Text(form.describe(date), style = MaterialTheme.typography.bodySmall, color = AllThisColors.SageDeep, modifier = Modifier.testTag("resumen-repeticion"))
}
