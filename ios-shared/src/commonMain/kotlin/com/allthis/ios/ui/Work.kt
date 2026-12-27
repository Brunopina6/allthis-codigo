package com.allthis.ios.ui

import com.allthis.core.designsystem.component.perRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.FlowRow
import com.allthis.core.designsystem.component.WordText
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.ThemeState
import com.allthis.ios.Screen
import com.allthis.ios.data.NumInput
import com.allthis.ios.data.AppData
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.Format
import com.allthis.ios.data.Job
import com.allthis.ios.data.Store
import com.allthis.ios.data.WorkCalc
import com.allthis.ios.data.WorkRate
import com.allthis.ios.data.WorkShift
import com.allthis.ios.data.WorkMore
import com.allthis.ios.data.applyShiftType
import com.allthis.ios.data.deleteShiftType
import com.allthis.ios.data.saveShiftType
import com.allthis.ios.data.deleteShift
import com.allthis.ios.data.importClock
import com.allthis.ios.data.saveJob
import com.allthis.ios.data.saveShift
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

@Composable
private fun kindColor(kind: String): Color = when (kind) {
    WorkCalc.WORK -> ThemeState.current.accent
    "Vacaciones" -> AllThisColors.Blue
    "Festivo" -> AllThisColors.Yellow
    "Baja", "Ausencia" -> AllThisColors.Pink
    "Permiso" -> AllThisColors.Lavender
    else -> AllThisColors.InkMuted
}

private fun parseNum(t: String): Double? = t.trim().replace(',', '.').toDoubleOrNull()

/** Trabajo: varios empleos, calendario laboral, turnos (también de noche), tarifas, ausencias, informe del mes y CSV. */
@Composable
fun WorkScreen(data: AppData, store: Store, onBack: () -> Unit, go: (Screen) -> Unit) {
    val today = Format.today()
    var jobId by rememberField(data.jobs.firstOrNull { it.active }?.id ?: data.jobs.firstOrNull()?.id)
    var editJob by rememberField(false)
    var creating by rememberField(false)
    // Cada formulario de empleo que se abre empieza de cero, y los demás conservan lo suyo aunque la lista se mueva.
    val cards = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    var times by rememberField(0)
    // Mientras no se elija otro día ni haya nada a medias, el calendario pasa solo al día siguiente.
    var draft by rememberField(false)
    var shown by rememberField(today.year to today.month.ordinal + 1, !draft)
    val (year, month) = shown
    fun move(by: Int) { val n = year * 12 + month - 1 + by; shown = n / 12 to n % 12 + 1 }
    var selected by rememberField(today.toString(), !draft)
    var msg by remember { mutableStateOf<String?>(null) }
    val job = data.jobs.firstOrNull { it.id == jobId } ?: data.jobs.firstOrNull()
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Turnos, horas y nóminas", onBack, icon = AllThisIcons.Work)
        val list = androidx.compose.foundation.lazy.rememberLazyListState()
        CardSaveArea(list = list) { LazyColumn(state = list, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.testTag("trabajo-lista")) {
            if (job == null || editJob || creating) card(cards, "empleo-$times") { JobForm(job.takeIf { editJob }, store) { id -> jobId = id; editJob = false; creating = false; times++ } }
            if (job != null) {
                item {
                    AllThisCard(Modifier.fillMaxWidth()) {
                        if (data.jobs.size > 1) ChoiceChips(data.jobs, job, { it.name }, { jobId = it.id })
                        BesideOrBelow({ m -> WordText(job.name, m, MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), AllThisColors.Ink) }) {
                            SubtleButton(if (editJob) "Cerrar" else "Editar", { editJob = !editJob; creating = false; times++ })
                            SubtleButton(if (creating) "Cerrar" else "+ Empleo", { creating = !creating; editJob = false; times++ })
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            MonthArrow(false) { move(-1) }
                            WordText(Format.month(year, month), style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink, modifier = Modifier.weight(1f).testTag("mes-trabajo"))
                            MonthArrow(true) { move(1) }
                        }
                        MonthGrid(year, month, selected, data.workShifts.filter { it.jobId == job.id }) { selected = it }
                    }
                }
                card(cards, "dia") { DayPanel(job, data.workShifts, selected, store, data.shiftTypes, data.docs, go) { draft = it } }
                card(cards, "informe") { ReportCard(data, job, year, month) }
                card(cards, "extra") { OvertimeCard(data, job, year, month) }
                card(cards, "cuadrante") { RotaCard(data, job, store) }
                card(cards, "turnos-tipo") { ShiftTypesCard(data, job, store) }
                card(cards, "pluses") { PlusesCard(job, store) }
                item {
                    AllThisCard(Modifier.fillMaxWidth()) {
                        val pendingClock = WorkCalc.fromClock(data.clock, data.workShifts, job.id, year, month) { "" }.size
                        SubtleButton("Exportar CSV del mes", {
                            BackupFiles.share("trabajo-$year-${month.toString().padStart(2, '0')}.csv", WorkCalc.csv(data.jobs, data.workShifts.filter { it.jobId == job.id }, year, month))
                        }, Modifier.testTag("exportar-csv"))
                        // Con Fichaje cerrado no se dice cuántos hay ni se copian: primero Face ID, y luego se ve el botón de siempre.
                        if (pendingClock > 0 && closedNode(data, "work.clock")) SubtleButton("Pasar fichajes (protegidos)", { withNode(data, "work.clock") {} }, Modifier.testTag("pasar-fichajes"), icon = AllThisIcons.Lock)
                        else if (pendingClock > 0) SubtleButton("Pasar $pendingClock fichaje${if (pendingClock == 1) "" else "s"} del mes al calendario", {
                            val n = store.importClock(job.id, year, month); msg = "Pasados $n fichajes a ${job.name}."
                        }, Modifier.testTag("pasar-fichajes"))
                        SubtleButton("Nóminas oficiales ›", { go(Screen.Records("work.main", 1)) })
                        SubtleButton("Certificado 10-T y cuadre ›", { go(Screen.Cert10T) }, Modifier.testTag("trabajo-10t"))
                        SubtleButton("Fichar entrada y salida ›", { go(Screen.Clock) })
                        val old = data.records.count { it.kind == "shift" }
                        if (old > 0) SubtleButton("Días apuntados antes ($old) ›", { go(Screen.Records("work.main", 0)) })
                        msg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft) }
                    }
                }
            }
        } }
    }
}

@Composable
private fun JobForm(job: Job?, store: Store, onSaved: (String) -> Unit) {
    var name by rememberField(job?.name.orEmpty(), job != null, job?.id)
    var weekly by rememberField(job?.weeklyHours?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString().replace('.', ',') } ?: "40", job != null, job?.id)
    var base by rememberField(job?.baseMonthlyCents?.let { Format.money(it).removeSuffix(" €") }.orEmpty(), job != null, job?.id)
    var vac by rememberField(job?.vacationDays?.toString().orEmpty(), job != null, job?.id)
    var rates by rememberField((job?.rates ?: WorkCalc.defaultRates).map { it.name to (it.cents?.let { c -> Format.money(c).removeSuffix(" €") } ?: "") }, job != null, job?.id)
    var newRate by rememberField("", false, job?.id)
    var extraPays by rememberField(job?.extraPayMonths?.joinToString(", ").orEmpty(), job != null, job?.id)
    val numbersOk = NumInput.hours(weekly) == null && NumInput.money(base) == null && NumInput.whole(vac) == null && NumInput.months(extraPays) == null && rates.all { NumInput.money(it.second) == null }
    val form = rememberCardForm()
    AllThisCard(Modifier.fillMaxWidth().cardForm(form).testTag("empleo")) {
        Text(if (job == null) "Tu empleo" else "Editar empleo", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
        AllThisTextField(name, { name = it }, "Empresa o puesto", Modifier.fillMaxWidth().testTag("empleo-nombre"))
        AllThisTextField(weekly, { weekly = it }, "Horas a la semana", Modifier.fillMaxWidth().testTag("empleo-horas"), number = true, isError = NumInput.hours(weekly) != null, supporting = NumInput.hours(weekly))
        AllThisTextField(base, { base = it }, "Sueldo bruto fijo al mes (€, opcional)", Modifier.fillMaxWidth().testTag("empleo-sueldo"), number = true, isError = NumInput.money(base) != null, supporting = NumInput.money(base))
        AllThisTextField(vac, { vac = it }, "Días de vacaciones al año (opcional)", Modifier.fillMaxWidth().testTag("empleo-vacaciones"), number = true, isError = NumInput.whole(vac) != null, supporting = NumInput.whole(vac))
        AllThisTextField(extraPays, { extraPays = it }, "Meses de las pagas extra (p. ej. 6, 12)", Modifier.fillMaxWidth().testTag("pagas-extra-meses"), isError = NumInput.months(extraPays) != null, supporting = NumInput.months(extraPays))
        Text("Tarifas por hora (€). Pon solo las que conozcas: sin tarifa no se estima nada.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 6.dp))
        rates.forEachIndexed { i, (n, v) ->
            AllThisTextField(v, { t -> rates = rates.toMutableList().also { it[i] = n to t } }, "Tarifa $n (€/h)", Modifier.fillMaxWidth().testTag("tarifa-$n"), number = true,
                isError = NumInput.money(v) != null, supporting = NumInput.money(v))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            AllThisTextField(newRate, { newRate = it }, "Otro tipo de hora", Modifier.weight(1f))
            SubtleButton("Añadir", { if (newRate.isNotBlank() && rates.none { it.first == newRate.trim() }) { rates = rates + (newRate.trim() to ""); newRate = "" } })
        }
        CardSaveButton(form, "Guardar empleo", {
            val id = store.saveJob((job ?: Job("", "")).copy(
                name = name.trim(), weeklyHours = parseNum(weekly) ?: 40.0, baseMonthlyCents = Format.parseMoney(base), vacationDays = vac.trim().toIntOrNull(),
                rates = rates.map { (n, v) -> WorkRate(n, Format.parseMoney(v)) }, extraPayMonths = WorkMore.parseMonths(extraPays),
            ))
            onSaved(id)
        }, Modifier.fillMaxWidth().testTag("empleo-guardar"), enabled = name.isNotBlank() && numbersOk, hint = if (numbersOk) null else "Corrige los números marcados para poder guardar.")
        if (!numbersOk) FieldError("Corrige los números marcados para poder guardar.", Modifier.testTag("empleo-error-numeros"))
    }
}

@Composable
private fun MonthGrid(year: Int, month: Int, selected: String, shifts: List<WorkShift>, onPick: (String) -> Unit) {
    val first = LocalDate(year, month, 1)
    val days = (0 until 31).map { first.plus(it, DateTimeUnit.DAY) }.filter { it.month == first.month }
    val lead = first.dayOfWeek.ordinal // lunes = 0
    val kindsByDay = mutableMapOf<String, MutableList<String>>()
    shifts.forEach { s -> WorkCalc.daysIn(s, year, month).forEach { d -> kindsByDay.getOrPut(d.toString()) { mutableListOf() } += s.kind } }
    val today = Format.today().toString()
    Column(Modifier.padding(top = 6.dp)) {
        Row { listOf("L", "M", "X", "J", "V", "S", "D").forEach { Text(it, style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkMuted, modifier = Modifier.weight(1f).padding(start = 12.dp)) } }
        val cells = List(lead) { null } + days
        cells.chunked(7).forEach { week ->
            Row {
                (0 until 7).forEach { i ->
                    val d = week.getOrNull(i)
                    Box(Modifier.weight(1f).heightIn(min = 44.dp), contentAlignment = Alignment.Center) {
                        if (d != null) {
                            val iso = d.toString()
                            val kinds = kindsByDay[iso].orEmpty()
                            val sel = iso == selected
                            // Se toca la casilla entera, no solo el recuadro.
                            Box(Modifier.fillMaxWidth().heightIn(min = 44.dp).testTag("trabajo-dia-$iso").pressable { onPick(iso) }
                                    // VoiceOver: qué día es hoy y cuál está elegido (antes solo se veía por el color y el borde).
                                    .semantics {
                                        contentDescription = "Día ${d.day}" + (if (iso == today) ", hoy" else "") + if (kinds.isNotEmpty()) ": ${kinds.distinct().joinToString(", ")}" else ""
                                        this.selected = sel
                                    }, contentAlignment = Alignment.Center) {
                            Box(
                                Modifier.fillMaxWidth().aspectRatio(1f).padding(2.dp).clip(RoundedCornerShape(10.dp))
                                    .background(if (sel) AllThisColors.SageContainer else Color.Transparent)
                                    .then(if (iso == today) Modifier.border(1.dp, ThemeState.current.accent, RoundedCornerShape(10.dp)) else Modifier),
                                contentAlignment = Alignment.Center,
                            ) {
                                WordText("${d.day}", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink)
                                if (kinds.isNotEmpty()) Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    kinds.distinct().take(3).forEach { k -> Box(Modifier.size(6.dp).clip(CircleShape).background(kindColor(k))) }
                                }
                            }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun shiftText(s: WorkShift): String = when {
    s.kind != WorkCalc.WORK -> s.kind + (s.endDate?.takeIf { it != s.date }?.let { " hasta el ${Format.date(it)}" } ?: "") +
        (if (s.kind in WorkMore.absenceKinds && (s.reason.isNotBlank() || s.sensitive)) " · ${WorkMore.reasonLabel(s)}" else "") +
        (s.proof.takeIf { it.isNotBlank() }?.let { " · $it" } ?: "")
    WorkMore.isOvertime(s) -> "Horas extra ${WorkMore.overtimeKind(s).lowercase()} · ${WorkCalc.hours(WorkCalc.minutes(s))}" +
        (if (s.comp == "time") " · descanso" else "") + (if (s.settled) (if (s.comp == "time") " disfrutado" else " · cobradas") else "") +
        (s.rateCents?.let { " · ${Format.money(it)}/h" } ?: "")
    s.start != null && s.end != null -> "${WorkCalc.clock(s.start)}–${WorkCalc.clock(s.end)}" + (if (s.end < s.start) " (+1 día)" else "") +
        (if (s.breakMin > 0) " · pausa ${s.breakMin} min" else "") + " · ${WorkCalc.hours(WorkCalc.minutes(s))} · ${s.rate}"
    else -> "${WorkCalc.hours(WorkCalc.minutes(s))} · ${s.rate}"
}

@Composable
private fun DayPanel(job: Job, all: List<WorkShift>, day: String, store: Store, shiftTypes: List<com.allthis.ios.data.ShiftType> = emptyList(),
                     docs: List<com.allthis.ios.data.DocItem> = emptyList(), go: (Screen) -> Unit = {}, onDraft: (Boolean) -> Unit = {}) {
    val d = LocalDate.parse(day)
    val here = all.filter { it.jobId == job.id && WorkCalc.daysIn(it, d.year, d.month.ordinal + 1).contains(d) }
    var editing by rememberField<WorkShift?>(null, false, day, job.id)
    var kind by rememberField(WorkCalc.WORK, false, day, job.id)
    var start by rememberField("", false, day, job.id)
    var end by rememberField("", false, day, job.id)
    var brk by rememberField("", false, day, job.id)
    var hours by rememberField("", false, day, job.id)
    var rate by rememberField(job.rates.firstOrNull()?.name ?: "Normal", false, day, job.id)
    var until by rememberField<String?>(null, false, day, job.id)
    var note by rememberField("", false, day, job.id)
    // Horas extra (Android `WorkOvertime`) y ausencias (motivo, justificante, protegida).
    var overtime by rememberField(false, false, day, job.id)
    var timeOff by rememberField(false, false, day, job.id)
    var settled by rememberField(false, false, day, job.id)
    var ownRate by rememberField("", false, day, job.id)
    var reason by rememberField("", false, day, job.id)
    var proof by rememberField("", false, day, job.id)
    // Documento del justificante (id de Documentos) y si se está eligiendo uno.
    var docId by rememberField("", false, day, job.id)
    var pickDoc by rememberField(false, false, day, job.id)
    var docQuery by rememberField("", false, day, job.id)
    var sensitive by rememberField(false, false, day, job.id)
    var typeId by rememberField("", false, day, job.id)
    var revealed by remember(day, job.id) { mutableStateOf(false) }
    val types = shiftTypes.filter { it.jobId == job.id }
    val a = WorkCalc.parseTime(start); val b = WorkCalc.parseTime(end)
    val loose = parseNum(hours)
    val ownCents = Format.parseMoney(ownRate)
    val valid = (kind != WorkCalc.WORK || (a != null && b != null && a != b) || (start.isBlank() && end.isBlank() && loose != null && loose > 0)) && (ownRate.isBlank() || ownCents != null) &&
        (kind != WorkCalc.WORK || NumInput.whole(brk) == null)
    fun clear() {
        editing = null; start = ""; end = ""; brk = ""; hours = ""; note = ""; until = null; kind = WorkCalc.WORK
        overtime = false; timeOff = false; settled = false; ownRate = ""; reason = ""; proof = ""; sensitive = false; typeId = ""; docId = ""; pickDoc = false; docQuery = ""
    }
    fun load(s: WorkShift) {
        editing = s; kind = s.kind; start = s.start?.let(WorkCalc::clock).orEmpty(); end = s.end?.let(WorkCalc::clock).orEmpty()
        brk = if (s.breakMin > 0) s.breakMin.toString() else ""; hours = s.minutes?.let { (it / 60.0).toString().replace('.', ',') }.orEmpty()
        rate = s.rate; until = s.endDate; note = s.note
        overtime = s.overtime; timeOff = s.comp == "time"; settled = s.settled; ownRate = s.rateCents?.let { Format.money(it).removeSuffix(" €") }.orEmpty()
        reason = s.reason; proof = s.proof; sensitive = s.sensitive; typeId = s.typeId; docId = s.docId; pickDoc = false
    }
    // Si el que se está cambiando desaparece por otro lado, tampoco se vuelve a crear.
    androidx.compose.runtime.LaunchedEffect(all) { if (editing != null && all.none { it.id == editing?.id }) clear() }
    val writing = editing != null || kind != WorkCalc.WORK || until != null || listOf(start, end, brk, hours, note, ownRate).any { it.isNotBlank() }
    androidx.compose.runtime.LaunchedEffect(writing) { onDraft(writing) }
    // Borrar un apunte se confirma; si era el que se estaba editando, el formulario se vacía (antes, «Guardar cambios» lo volvía a crear).
    var askDelete by remember(day, job.id) { mutableStateOf<WorkShift?>(null) }
    askDelete?.let { s ->
        val what = if (s.sensitive) "esta ausencia protegida" else if (s.kind == WorkCalc.WORK) "este apunte de trabajo" else "este día de ${s.kind.lowercase()}"
        ConfirmDelete("¿Borrar $what" + (if (s.endDate != null && s.endDate != s.date) " (hasta el ${Format.date(s.endDate)})" else "") + "?",
            { store.deleteShift(s.id); if (editing?.id == s.id) clear(); askDelete = null }, { askDelete = null })
    }
    val form = rememberCardForm()
    AllThisCard(Modifier.fillMaxWidth().cardForm(form).testTag("dia-trabajo")) {
        Text(Format.longDate(d), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
        here.forEach { s ->
            val hidden = s.sensitive && !revealed
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(kindColor(s.kind)))
                // Ausencia protegida: ni el motivo ni la nota se ven (ni se editan) sin Face ID o el código.
                Text(shiftText(if (hidden) s.copy(reason = "") else s.copy(sensitive = false)) + if (s.note.isNotBlank() && !hidden) " · ${s.note}" else "", color = AllThisColors.Ink,
                    modifier = Modifier.weight(1f).padding(start = 8.dp).pressable {
                        if (hidden) com.allthis.ios.data.Biometrics.authenticate("Ver la ausencia protegida") { ok -> if (ok) { revealed = true; if (editing?.id != s.id) load(s) } } else load(s)
                    })
                IconButton({ askDelete = s }) { Icon(AllThisIcons.Delete, "Borrar ${s.kind}", tint = AllThisColors.InkMuted, modifier = Modifier.size(18.dp)) }
            }
        }
        if (here.isEmpty()) Text("Nada apuntado este día.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        Text(if (editing != null) "Editar" else "Apuntar", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 8.dp))
        // Una ausencia protegida a medio cambiar tampoco se ve hasta otro Face ID; lo escrito espera.
        if (editing?.sensitive == true && !revealed) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SubtleButton("Ver la ausencia protegida", { com.allthis.ios.data.Biometrics.authenticate("Ver la ausencia protegida") { ok -> if (ok) revealed = true } }, Modifier.testTag("ausencia-ver"))
                SubtleButton("Cancelar", { clear() })
            }
            return@AllThisCard
        }
        ChoiceChips(WorkCalc.kinds, kind, { it }, { kind = it })
        if (kind == WorkCalc.WORK && types.isNotEmpty() && !overtime) {
            Text("Turno tipo", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            ChoiceChips(listOf("") + types.map { it.id }, typeId, { id -> types.firstOrNull { it.id == id }?.let { "${it.name} ${WorkCalc.clock(it.start)}–${WorkCalc.clock(it.end)}" } ?: "Ninguno" }, { id ->
                typeId = id
                types.firstOrNull { it.id == id }?.let { t -> start = WorkCalc.clock(t.start); end = WorkCalc.clock(t.end); brk = if (t.breakMin > 0) t.breakMin.toString() else ""; hours = "" }
            })
            types.firstOrNull { it.id == typeId }?.let { t ->
                SubtleButton("Poner «${t.name}» de lunes a viernes de esta semana", { store.applyShiftType(job.id, WorkMore.weekdays(d), t, WorkCalc.WORK); clear() }, Modifier.testTag("turno-semana"))
            }
        }
        if (kind == WorkCalc.WORK) {
            FlowRow(maxItemsInEachRow = perRow(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AllThisTextField(start, { start = it }, "Entrada (hh:mm)", Modifier.weight(1f).testTag("turno-entrada"), isError = start.isNotBlank() && a == null)
                AllThisTextField(end, { end = it }, "Salida (hh:mm)", Modifier.weight(1f).testTag("turno-salida"), isError = end.isNotBlank() && b == null)
            }
            if (a != null && b != null && b < a) Text("Acaba al día siguiente: cuenta en este día.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            FlowRow(maxItemsInEachRow = perRow(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AllThisTextField(brk, { brk = it }, "Pausa (min)", Modifier.weight(1f).testTag("turno-pausa"), number = true, isError = NumInput.whole(brk) != null, supporting = NumInput.whole(brk))
                AllThisTextField(hours, { hours = it }, "…o solo horas", Modifier.weight(1f).testTag("turno-horas"), number = true)
            }
            Text("Tipo de hora", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            ChoiceChips(job.rates.map { it.name }.ifEmpty { listOf("Normal") }, rate, { it }, { rate = it })
            ChoiceChips(listOf(false, true), overtime || rate == "Extra", { if (it) "Son horas extra" else "Jornada" }, { overtime = it; if (!it && rate == "Extra") rate = "Normal" }, Modifier.testTag("horas-extra"))
            if (overtime || rate == "Extra") {
                ChoiceChips(listOf(false, true), timeOff, { if (it) "Se compensan con descanso" else "Se cobran" }, { timeOff = it })
                ChoiceChips(listOf(false, true), settled, { if (it) (if (timeOff) "Descanso ya disfrutado" else "Ya cobradas") else "Pendientes" }, { settled = it })
                AllThisTextField(ownRate, { ownRate = it }, "Precio por hora solo de este apunte (€, opcional)", Modifier.fillMaxWidth(), number = true, isError = ownRate.isNotBlank() && ownCents == null)
            }
        } else {
            DateField("Hasta (si son varios días)", until, { until = it }, allowClear = true)
            if (kind in WorkMore.absenceKinds) {
                Text("Motivo", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                ChoiceChips(listOf("") + WorkMore.reasons + listOfNotNull(reason.takeIf { it.isNotBlank() && it !in WorkMore.reasons }), reason, { it.ifBlank { "Sin motivo" } },
                    { reason = it; if (it in WorkMore.sensitiveReasons) sensitive = true })
                AllThisTextField(if (reason in WorkMore.reasons) "" else reason, { reason = it }, "Otro motivo", Modifier.fillMaxWidth())
                Text("Justificante", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                ChoiceChips(listOf("") + WorkMore.proofs, proof, { it.ifBlank { "—" } }, { proof = it })
                val docsClosed = closedNode(store.data.collectAsState().value, "files.documents")
                // Documento del justificante: uno que ya esté en Documentos (Android adjunta un archivo; aquí se elige de Documentos).
                val linked = WorkMore.proofTitle(docs, docId)?.let { if (docsClosed) "Documento protegido" else it }
                if (docId.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.testTag("justificante-enlazado")) {
                    Icon(AllThisIcons.Attach, null, tint = AllThisColors.SageDark, modifier = Modifier.size(18.dp))
                    Text(linked ?: "El documento ya no está en Documentos", style = MaterialTheme.typography.bodyMedium,
                        color = if (linked != null) AllThisColors.Ink else AllThisColors.InkMuted, modifier = Modifier.weight(1f).padding(start = 6.dp))
                    if (linked != null) SubtleButton("Ver", { go(Screen.Documents(docId)) }, Modifier.testTag("ver-justificante"))
                    SubtleButton("Quitar", { docId = "" }, Modifier.testTag("quitar-justificante"))
                }
                SubtleButton(if (docId.isBlank()) "Enlazar un documento" else "Cambiar documento", { withNode(store.data.value, "files.documents") { pickDoc = !pickDoc } }, Modifier.testTag("enlazar-justificante"), icon = AllThisIcons.Attach)
                if (pickDoc && !docsClosed) {
                    val options = WorkMore.proofCandidates(docs, docQuery)
                    if (docs.isEmpty()) Text("No hay documentos. Guarda el justificante en Documentos y enlázalo aquí.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    else {
                        AllThisTextField(docQuery, { docQuery = it }, "Buscar en Documentos", Modifier.fillMaxWidth().testTag("buscar-justificante"), leading = AllThisIcons.Search)
                        if (options.isEmpty()) Text("Nada coincide.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        options.forEach { doc ->
                            Text(doc.title + " · " + doc.category, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, maxLines = 1,
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).pressable { docId = doc.id; pickDoc = false; docQuery = "" }
                                    .padding(vertical = 8.dp, horizontal = 4.dp).testTag("doc-justificante-${doc.id}"))
                        }
                    }
                }
                ChoiceChips(listOf(false, true), sensitive, { if (it) "Protegida (Face ID)" else "Visible" }, { sensitive = it })
            }
        }
        AllThisTextField(note, { note = it }, "Nota", Modifier.fillMaxWidth().testTag("turno-nota"))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CardSaveButton(form, if (editing != null) "Guardar cambios" else "Apuntar", {
                val work = kind == WorkCalc.WORK
                val useTimes = work && a != null && b != null
                val ot = work && (overtime || rate == "Extra")
                val absence = kind in WorkMore.absenceKinds
                store.saveShift(WorkShift(editing?.id ?: "", job.id, editing?.date ?: day, kind,
                    start = if (useTimes) a else null, end = if (useTimes) b else null, breakMin = if (useTimes) brk.trim().toIntOrNull()?.coerceAtLeast(0) ?: 0 else 0,
                    minutes = if (work && !useTimes) loose?.let { (it * 60).toInt() } else null, rate = if (work) rate else "",
                    endDate = if (!work) until?.takeIf { it > (editing?.date ?: day) } else null, note = note.trim(), source = editing?.source.orEmpty(),
                    typeId = if (work && !ot) typeId else "", overtime = ot && overtime, comp = if (ot && timeOff) "time" else "", settled = ot && settled,
                    rateCents = if (ot) ownCents else null, reason = if (absence) reason.trim() else "", proof = if (absence) proof else "",
                    docId = if (absence) docId else editing?.docId.orEmpty(), sensitive = absence && sensitive))
                clear()
            }, Modifier.weight(1f).testTag("turno-guardar"), enabled = valid)
            if (editing != null) SubtleButton("Cancelar", { clear() })
        }
    }
}

@Composable
private fun ReportCard(data: AppData, job: Job, year: Int, month: Int) {
    val r = WorkCalc.report(job, data.workShifts, year, month)
    val pay = WorkCalc.payslip(data.records, year, month)
    AllThisCard(Modifier.fillMaxWidth().testTag("informe")) {
        Text("Informe de ${Format.month(year, month).lowercase()}", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
        Text("${r.workedDays} días trabajados · ${WorkCalc.hours(r.totalMinutes)}", color = AllThisColors.Ink, modifier = Modifier.testTag("informe-horas"))
        val weeks = (WorkCalc.daysIn(WorkShift("", "", "$year-${month.toString().padStart(2, '0')}-01", endDate = LocalDate(year, month, 1).plus(1, DateTimeUnit.MONTH).plus(-1, DateTimeUnit.DAY).toString()), year, month).size) / 7.0
        val expected = (job.weeklyHours * weeks * 60).toInt()
        Text("Jornada prevista: unas ${WorkCalc.hours(expected)} (${job.weeklyHours.toString().removeSuffix(".0").replace('.', ',')} h/semana)", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        val rates = job.rates.associate { it.name to it.cents }
        r.minutesByRate.forEach { (n, m) ->
            Text("$n: ${WorkCalc.hours(m)}" + (rates[n]?.let { " × ${Format.money(it)}/h = ${Format.money(WorkCalc.amount(m, it))}" } ?: " · sin tarifa"), style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink)
        }
        r.pluses.forEach { p ->
            Text("${p.name}: ${if (p.per == com.allthis.ios.data.PayPlus.SHIFT) "${p.shifts} turno${if (p.shifts == 1) "" else "s"}" else WorkCalc.hours(p.minutes)} = ${Format.money(p.cents)}",
                style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.testTag("informe-plus"))
        }
        if (r.daysByKind.isNotEmpty()) Text(r.daysByKind.entries.joinToString(" · ") { "${it.key}: ${it.value} d" }, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
        job.vacationDays?.let { total ->
            val used = WorkCalc.vacationUsed(data.workShifts, job.id, year)
            Text(com.allthis.ios.data.Vacations.text(year, used, total), style = MaterialTheme.typography.bodySmall,
                color = if (used > total) AllThisColors.Danger else AllThisColors.InkSoft, modifier = Modifier.testTag("vacaciones"))
        }
        when {
            r.estimateCents != null -> Text("Estimación: ${Format.money(r.estimateCents)} brutos" + (if (job.baseMonthlyCents != null && r.pluses.isNotEmpty()) " (con el fijo y los pluses)" else if (job.baseMonthlyCents != null) " (con el fijo)" else if (r.pluses.isNotEmpty()) " (con los pluses)" else ""),
                style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink, modifier = Modifier.padding(top = 6.dp).testTag("estimacion"))
            r.missingRates.isNotEmpty() -> Text("Sin estimación: falta la tarifa de ${r.missingRates.joinToString(", ")}.", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 6.dp))
        }
        Text("Es una estimación con tus tarifas, no tu nómina oficial (no descuenta IRPF ni Seguridad Social).", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
        if (pay != null) {
            // Céntimos exactos (antes `target * 100` truncado: 1.024,35 € salía 1.024,34 €).
            val gross = WorkMore.payslipGross(pay)
            Text("Nómina oficial (${pay.title}): neto ${pay.amountCents?.let(Format::money) ?: "—"}" + (gross?.let { " · bruto ${Format.money(it)}" } ?: ""),
                style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.padding(top = 6.dp))
            if (gross != null && r.estimateCents != null) Text("Diferencia con la estimación (bruto): ${Format.money(gross - r.estimateCents)}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            // Desglose de la nómina (devengos y deducciones) y aviso si bruto − deducciones no da el neto, como Android.
            val parts = WorkMore.payslipParts.mapNotNull { (k, label) -> pay.extra[k]?.toLongOrNull()?.let { "$label ${Format.money(it)}" } }
            if (parts.isNotEmpty()) Text(parts.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("nomina-desglose"))
            WorkMore.payslipMismatch(pay)?.let { Text("Ojo: bruto − deducciones = ${Format.money(it)}, pero el neto es ${Format.money(pay.amountCents ?: 0)}. Revisa los datos.",
                style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger) }
        }
        // Nóminas del año: suma de neto y bruto de las apuntadas.
        val ofYear = data.records.filter { it.kind == "payslip" && it.date?.startsWith("$year-") == true }
        if (ofYear.isNotEmpty()) Text("Nóminas de $year (${ofYear.size}): neto ${Format.money(ofYear.sumOf { it.amountCents ?: 0 })}" +
            ofYear.mapNotNull { WorkMore.payslipGross(it) }.takeIf { it.isNotEmpty() }?.let { " · bruto ${Format.money(it.sum())}" }.orEmpty(),
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 4.dp))
    }
}

/** Horas extra (mes y año, pendientes de cobro o de descanso), ausencias del año y próximas pagas extra, como `WorkMath` de Android. */
@Composable
private fun OvertimeCard(data: AppData, job: Job, year: Int, month: Int) {
    val mine = data.workShifts.filter { it.jobId == job.id }
    val prefix = "$year-${month.toString().padStart(2, '0')}"
    val m = WorkMore.overtime(job, mine.filter { it.date.startsWith(prefix) })
    val y = WorkMore.overtime(job, WorkMore.ofYear(mine, job.id, year))
    val absences = WorkMore.absenceDays(mine, job.id, LocalDate(year, 1, 1), LocalDate(year, 12, 31))
    val pendingProofs = WorkMore.pendingProofs(mine, job.id)
    val pays = WorkMore.nextExtraPays(Format.today(), job.extraPayMonths)
    AllThisCard(Modifier.fillMaxWidth().testTag("horas-extra-resumen")) {
        Text("Horas extra y ausencias", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
        if (y.totalMinutes == 0) Text("Sin horas extra en $year. Márcalas al apuntar el día («Son horas extra»).", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        else {
            Text("Este mes: ${WorkCalc.hours(m.totalMinutes)}" + (m.estimatedCents?.let { " · ${Format.money(it)}" } ?: "") + " · En $year: ${WorkCalc.hours(y.totalMinutes)}" +
                (y.estimatedCents?.let { " · ${Format.money(it)}" } ?: ""), color = AllThisColors.Ink, modifier = Modifier.testTag("extra-total"))
            Text(y.byKind.entries.joinToString(" · ") { "${it.key}: ${WorkCalc.hours(it.value)}" }, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            if (y.pendingPayMinutes > 0) Text("Pendientes de cobrar: ${WorkCalc.hours(y.pendingPayMinutes)}" + (y.pendingPayCents?.let { " (${Format.money(it)})" } ?: " (falta alguna tarifa)"),
                style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink)
            if (y.timeOffMinutes > 0) Text("A compensar con descanso: ${WorkCalc.hours(y.timeOffMinutes)} · por disfrutar ${WorkCalc.hours(y.pendingTimeOffMinutes)}",
                style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink)
            if (y.estimatedCents == null) Text("Falta la tarifa de alguna hora extra: no se estima el importe.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
        }
        if (absences.isNotEmpty()) Text("Ausencias en $year: " + absences.entries.joinToString(" · ") { "${it.key}: ${it.value} d" }, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 6.dp))
        if (pendingProofs > 0) Text("$pendingProofs ausencia${if (pendingProofs == 1) "" else "s"} con el justificante pendiente.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger)
        if (pays.isNotEmpty()) Text("Próximas pagas extra: " + pays.joinToString(" y ") { (yy, mm) -> Format.month(yy, mm).lowercase() }, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft,
            modifier = Modifier.padding(top = 6.dp).testTag("pagas-extra"))
    }
}

/** Turnos tipo del empleo (nombre, horario y pausa) para apuntarlos de un toque. */
@Composable
private fun ShiftTypesCard(data: AppData, job: Job, store: Store) {
    val types = data.shiftTypes.filter { it.jobId == job.id }
    var name by rememberField("", false, job.id)
    var start by rememberField("", false, job.id)
    var end by rememberField("", false, job.id)
    var brk by rememberField("", false, job.id)
    val a = WorkCalc.parseTime(start); val b = WorkCalc.parseTime(end)
    var askDelete by remember(job.id) { mutableStateOf<com.allthis.ios.data.ShiftType?>(null) }
    askDelete?.let { t -> ConfirmDelete("¿Borrar el turno tipo «${t.name}»? Los días ya apuntados con él no cambian.", { store.deleteShiftType(t.id); askDelete = null }, { askDelete = null }) }
    val form = rememberCardForm()
    AllThisCard(Modifier.fillMaxWidth().cardForm(form).testTag("turnos-tipo")) {
        Text("Turnos tipo", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
        types.forEach { t ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${t.name} · ${WorkCalc.clock(t.start)}–${WorkCalc.clock(t.end)}" + (if (t.breakMin > 0) " · pausa ${t.breakMin} min" else ""), color = AllThisColors.Ink, modifier = Modifier.weight(1f))
                IconButton({ askDelete = t }) { Icon(AllThisIcons.Delete, "Borrar turno ${t.name}", tint = AllThisColors.InkMuted, modifier = Modifier.size(18.dp)) }
            }
        }
        if (types.isEmpty()) Text("Crea «Mañana», «Noche»… y elígelos al apuntar el día.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        AllThisTextField(name, { name = it }, "Nombre del turno", Modifier.fillMaxWidth().testTag("turno-tipo-nombre"))
        FlowRow(maxItemsInEachRow = perRow(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AllThisTextField(start, { start = it }, "Entrada", Modifier.weight(1f).testTag("turno-tipo-entrada"), isError = start.isNotBlank() && a == null)
            AllThisTextField(end, { end = it }, "Salida", Modifier.weight(1f).testTag("turno-tipo-salida"), isError = end.isNotBlank() && b == null)
            AllThisTextField(brk, { brk = it }, "Pausa", Modifier.weight(1f), number = true, isError = NumInput.whole(brk) != null, supporting = NumInput.whole(brk))
        }
        CardSaveButton(form, "Guardar turno tipo", {
            if (name.isNotBlank() && a != null && b != null && a != b && NumInput.whole(brk) == null) {
                store.saveShiftType(com.allthis.ios.data.ShiftType("", job.id, name.trim().take(30), a, b, brk.trim().toIntOrNull()?.coerceAtLeast(0) ?: 0))
                name = ""; start = ""; end = ""; brk = ""
            }
        }, Modifier.testTag("turno-tipo-guardar"), subtle = true,
            enabled = name.isNotBlank() && a != null && b != null && a != b && NumInput.whole(brk) == null)
    }
}
