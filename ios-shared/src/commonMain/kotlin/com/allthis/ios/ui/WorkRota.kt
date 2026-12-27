package com.allthis.ios.ui

import com.allthis.core.designsystem.component.perRow
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Days
import com.allthis.ios.data.Format
import com.allthis.ios.data.Job
import com.allthis.ios.data.PayPlus
import com.allthis.ios.data.Pluses
import com.allthis.ios.data.Rota
import com.allthis.ios.data.RotaBatch
import com.allthis.ios.data.ShiftAlarms
import com.allthis.ios.data.Store
import com.allthis.ios.data.WorkCalc
import com.allthis.ios.data.putRota
import com.allthis.ios.data.saveJob
import com.allthis.ios.data.undoRota

@Composable
private fun Title(t: String) = Text(t, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)

@Composable
private fun Info(t: String, tag: String = "", danger: Boolean = false) =
    Text(t, style = MaterialTheme.typography.bodySmall, color = if (danger) AllThisColors.Danger else AllThisColors.InkSoft, modifier = Modifier.padding(top = 4.dp).testTag(tag))

/** Cuadrante que se repite, próximos días libres y alarma antes del turno. */
@Composable
internal fun RotaCard(data: AppData, job: Job, store: Store) {
    var open by rememberField(false, false, job.id)
    var pattern by rememberField("", false, job.id)
    var from by rememberField<String?>(null, false, job.id)
    var until by rememberField<String?>(null, false, job.id)
    var msg by remember(job.id) { mutableStateOf<String?>(null) }
    var last by rememberField<RotaBatch?>(null, false, job.id)
    val types = data.shiftTypes.filter { it.jobId == job.id }
    val form = rememberCardForm()
    AllThisCard(Modifier.fillMaxWidth().cardForm(form).testTag("cuadrante")) {
        Title("Cuadrante y alarmas")
        val off = Rota.nextOff(data.workShifts, job.id, Format.today())
        Info(if (off.isEmpty()) "No hay días libres apuntados a partir de hoy." else "Próximos días libres: " + off.joinToString(", ") { Format.date(it.toString()) } + ".", "dias-libres")
        if (off.isNotEmpty()) SubtleButton("Compartir días libres", {
            com.allthis.ios.data.BackupFiles.shareText(com.allthis.ios.data.freeDaysText(Rota.nextOff(data.workShifts, job.id, Format.today(), 14)))
        }, Modifier.testTag("dias-libres-compartir"))
        Info("Alarma antes de cada turno")
        ChoiceChips((ShiftAlarms.choices + job.alarmMinutes).distinct(), job.alarmMinutes, ShiftAlarms::label, { store.saveJob(job.copy(alarmMinutes = it)) }, Modifier.testTag("alarma-turno"))
        if (job.alarmMinutes != null) {
            val next = ShiftAlarms.reminders(data.copy(jobs = listOf(job)), Format.nowLocal()).firstOrNull()
            Info(when {
                !data.remindersOn -> "Los avisos están apagados en Ajustes: no sonará nada."
                next == null -> "No hay turnos con hora de entrada en los próximos ${ShiftAlarms.DAYS} días."
                else -> "La próxima: ${Format.date(next.at.date.toString())} a las ${WorkCalc.clock(next.at.hour * 60 + next.at.minute)}. Suena aunque sea en tus horas de descanso, y no si ese día está libre, de vacaciones o de baja."
            }, "alarma-proxima", danger = !data.remindersOn)
            Info(if (data.realAlarmsOn) "Si el iPhone lo permite (iOS 26 o posterior), suena como una alarma; si no, es un aviso normal." else "Es un aviso normal: en silencio no suena. En Ajustes › Avisos puedes activar las alarmas del iPhone (iOS 26 o posterior).")
        }
        SubtleButton(if (open) "Cerrar" else "Rellenar un cuadrante que se repite", { open = !open; msg = null }, Modifier.testTag("cuadrante-abrir"))
        if (open) {
            AllThisTextField(pattern, { pattern = it; msg = null }, "Patrón (p. ej. 2M 2T 2N 2L)", Modifier.fillMaxWidth().testTag("cuadrante-patron"))
            Info("M, T y N son tus turnos tipo de mañana, tarde y noche; también vale el principio de cualquier otro. L es libre y V, vacaciones." + if (types.isEmpty()) " Aún no tienes turnos tipo: créalos más abajo." else "")
            FlowRow(maxItemsInEachRow = perRow(), horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                DateField("Desde", from, { from = it; msg = null }, Modifier.weight(1f).testTag("cuadrante-desde"), allowClear = true)
                DateField("Hasta", until, { until = it; msg = null }, Modifier.weight(1f).testTag("cuadrante-hasta"), allowClear = true)
            }
            val (days, problem) = Rota.repeat(pattern, Days.parse(from), Days.parse(until), types)
            if (problem != null) { if (pattern.isNotBlank()) Info(problem, "cuadrante-falta", danger = true) }
            else {
                val taken = Rota.taken(data.workShifts, job.id); val busy = days.count { it.date in taken }
                Info("${days.size} días: ${days.count { it.kind == WorkCalc.WORK }} de trabajo y ${days.count { it.kind != WorkCalc.WORK }} libres." +
                    if (busy > 0) " $busy ya tienen algo apuntado y no se tocan." else "", "cuadrante-resumen")
            }
            CardSaveButton(form, "Apuntar el cuadrante", {
                val b = store.putRota(job.id, days)
                last = b.takeIf { it.put.isNotEmpty() }
                msg = "Apuntados ${b.put.size} días." + if (b.skipped > 0) " ${b.skipped} se han dejado como estaban." else ""
            }, Modifier.fillMaxWidth().testTag("cuadrante-apuntar"), short = "Apuntar", enabled = problem == null)
        }
        msg?.let { Info(it, "cuadrante-hecho") }
        last?.let { b ->
            SubtleButton("Deshacer el cuadrante", {
                val (gone, kept) = store.undoRota(b)
                msg = "Quitados $gone días." + if (kept > 0) " $kept se quedan porque los cambiaste después." else ""
                last = null
            }, Modifier.testTag("cuadrante-deshacer"))
        }
    }
}

/** Pluses del empleo. */
@Composable
internal fun PlusesCard(job: Job, store: Store) {
    var editing by rememberField<PayPlus?>(null, false, job.id)
    var open by rememberField(false, false, job.id)
    var name by rememberField("", false, job.id)
    var amount by rememberField("", false, job.id)
    var per by rememberField(PayPlus.HOUR, false, job.id)
    var from by rememberField("", false, job.id)
    var to by rememberField("", false, job.id)
    var whenDays by rememberField(Pluses.dayChoices.first().second, false, job.id)
    var askDelete by remember(job.id) { mutableStateOf<PayPlus?>(null) }
    fun load(p: PayPlus?) {
        editing = p; open = true; name = p?.name.orEmpty(); amount = p?.let { Format.money(it.cents).removeSuffix(" €") }.orEmpty(); per = p?.per ?: PayPlus.HOUR
        from = p?.from?.let(WorkCalc::clock).orEmpty(); to = p?.to?.let(WorkCalc::clock).orEmpty(); whenDays = p?.let { it.days to it.holidays } ?: Pluses.dayChoices.first().second
    }
    androidx.compose.runtime.LaunchedEffect(job.pluses) { if (open && editing != null && job.pluses.none { it.id == editing?.id }) open = false }
    askDelete?.let { p -> ConfirmDelete("¿Borrar el plus «${p.name}»? La estimación de todos los meses dejará de contarlo.", {
        store.saveJob(job.copy(pluses = job.pluses.filter { it.id != p.id })); if (editing?.id == p.id) open = false; askDelete = null }, { askDelete = null }) }
    val form = rememberCardForm()
    AllThisCard(Modifier.fillMaxWidth().cardForm(form).testTag("pluses")) {
        Title("Pluses")
        if (job.pluses.isEmpty()) Info("Nocturnidad, fines de semana, festivos… Pon los tuyos y se suman a la estimación.")
        job.pluses.forEach { p ->
            // Los botones van debajo: al lado, con letra grande, partían el nombre.
            Text("${p.name}: ${Pluses.text(p)}", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                SubtleButton("Cambiar", { load(p) }, Modifier.testTag("plus-cambiar-${p.id}"))
                SubtleButton("Borrar", { askDelete = p }, Modifier.testTag("plus-borrar-${p.id}"))
            }
        }
        SubtleButton(if (open) "Cerrar" else "+ Plus", { if (open) open = false else load(null) }, Modifier.testTag("plus-nuevo"))
        if (open) {
            val cents = Format.parseMoney(amount)
            AllThisTextField(name, { name = it }, "Nombre (p. ej. Nocturnidad)", Modifier.fillMaxWidth().testTag("plus-nombre"))
            AllThisTextField(amount, { amount = it }, "Importe (€)", Modifier.fillMaxWidth().testTag("plus-importe"), number = true, isError = amount.isNotBlank() && cents == null)
            ChoiceChips(listOf(PayPlus.HOUR, PayPlus.SHIFT), per, { if (it == PayPlus.HOUR) "Por hora" else "Por turno" }, { per = it }, Modifier.testTag("plus-por"))
            Info("Qué días")
            ChoiceChips(Pluses.dayChoices.map { it.second }, whenDays, { c -> Pluses.dayChoices.first { it.second == c }.first }, { whenDays = it }, Modifier.testTag("plus-dias"))
            FlowRow(maxItemsInEachRow = perRow(), horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                AllThisTextField(from, { from = it }, "De", Modifier.weight(1f).testTag("plus-de"), isError = from.isNotBlank() && WorkCalc.parseTime(from) == null)
                AllThisTextField(to, { to = it }, "A", Modifier.weight(1f).testTag("plus-a"), isError = to.isNotBlank() && WorkCalc.parseTime(to) == null)
            }
            Info("Horas como 22:00. Sin franja, cuenta todo el turno. Los festivos son los días que marques «Festivo» en este calendario.")
            val problem = Pluses.problem(name, cents, from, to)
            if (problem != null && (name.isNotBlank() || amount.isNotBlank())) Info(problem, "plus-falta", danger = true)
            CardSaveButton(form, if (editing == null) "Añadir plus" else "Guardar plus", {
                val p = PayPlus(editing?.id ?: com.allthis.ios.data.newKey(), name.trim(), cents!!, per, WorkCalc.parseTime(from), WorkCalc.parseTime(to), whenDays.first, whenDays.second)
                store.saveJob(job.copy(pluses = if (editing == null) job.pluses + p else job.pluses.map { if (it.id == p.id) p else it }))
                open = false
            }, Modifier.fillMaxWidth().testTag("plus-guardar"), closes = true, enabled = problem == null)
        }
        if (job.pluses.isNotEmpty()) Info("Se suman a la tarifa de cada hora: si ya apuntas horas con la tarifa Nocturna o Festiva, no pongas el mismo dinero aquí. La pausa solo se descuenta si no cabe fuera de la franja.")
    }
}
