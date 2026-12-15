package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.FormSection
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.Screen
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.Cycle
import com.allthis.ios.data.CycleExportOptions
import com.allthis.ios.data.CycleInsights
import com.allthis.ios.data.CyclePregnancy
import com.allthis.ios.data.CycleReport
import com.allthis.ios.data.CycleStats
import com.allthis.ios.data.Days
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.Format
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.PdfRender
import com.allthis.ios.data.Store
import com.allthis.ios.data.setCyclePill
import com.allthis.ios.data.setCycleReminders
import com.allthis.ios.data.eraseCycleData
import com.allthis.ios.data.setCycleMethod
import com.allthis.ios.data.setCycleTypical
import com.allthis.ios.data.setNodeLocked
import com.allthis.ios.data.setPregnancy
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.minus

// Ciclo menstrual (11-dic): avisos, pastilla, duración típica, privacidad, modo embarazo y el resumen para la consulta.

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun CycleSettingsScreen(data: AppData, store: Store, go: (Screen) -> Unit, onBack: () -> Unit) {
    val today = Format.today()
    var confirmExit by remember { mutableStateOf(false) }
    var confirmErase by remember { mutableStateOf(false) }
    var eraseMsg by remember { mutableStateOf<String?>(null) }
    var customTime by remember { mutableStateOf(data.cyclePillTime) }
    fun reminders(before2: Boolean = data.cycleRemind2, dayBefore: Boolean = data.cycleReminder, onDay: Boolean = data.cycleRemindDay,
                  fertile: Boolean = data.cycleRemindFertile, say: Boolean = data.cycleReminderSay) = store.setCycleReminders(before2, dayBefore, onDay, fertile, say)
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Avisos y ajustes", onBack, icon = AllThisIcons.Bell)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp).testTag("ciclo-ajustes-lista"),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            FormSection("Avisos de la regla") {
                CycleSwitch("2 días antes", data.cycleRemind2, { reminders(before2 = it) }, "ciclo-aviso-2dias")
                CycleSwitch("El día antes", data.cycleReminder, { reminders(dayBefore = it) }, "ciclo-aviso-on")
                CycleSwitch("El día previsto", data.cycleRemindDay, { reminders(onDay = it) }, "ciclo-aviso-dia")
                CycleSwitch("Inicio de la ventana fértil", data.cycleRemindFertile, { reminders(fertile = it) }, "ciclo-aviso-fertil", subtitle = "Estimada; no sirve como método anticonceptivo.")
                CycleSwitch("Decir de qué es el aviso", data.cycleReminderSay, { reminders(say = it) }, "ciclo-aviso-decir",
                    subtitle = if (data.cycleReminderSay) "Dirá, por ejemplo, «Tu periodo podría empezar mañana». Con la sección protegida, solo dirán «Recordatorio de AllThis»." else "Solo dirá «Recordatorio de AllThis».")
                Hint("A las ${data.reminderHour.toString().padStart(2, '0')}:00 (la hora de los avisos de Ajustes). Con retraso o en modo embarazo no hay avisos de la regla.")
                if (!data.remindersOn) Text("Los avisos están apagados en Ajustes: actívalos para recibirlos.", style = MaterialTheme.typography.bodySmall,
                    color = AllThisColors.Danger, modifier = Modifier.testTag("ciclo-avisos-apagados"))
            }
            FormSection("Pastilla diaria") {
                CycleSwitch("Recordar la pastilla cada día", data.cyclePill, { store.setCyclePill(it, data.cyclePillTime) }, "ciclo-pastilla-on",
                    subtitle = "Con la de hoy marcada en «Hoy», el aviso de hoy ya no suena. Dirá «Hora de la pastilla» solo con «Decir de qué es el aviso» y la sección sin proteger.")
                if (data.cyclePill) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("08:00", "09:00", "21:00", "22:00").forEach { t ->
                            SoftChip(t, data.cyclePillTime == t, Modifier.testTag("ciclo-pastilla-hora-$t")) { customTime = t; store.setCyclePill(true, t) }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    val bad = customTime.isNotBlank() && com.allthis.ios.data.HourMin.parse(customTime) == null
                    AllThisTextField(customTime, { t ->
                        customTime = t.filter { it.isDigit() || it == ':' }.take(5)
                        if (com.allthis.ios.data.HourMin.parse(customTime) != null) store.setCyclePill(true, customTime)
                    }, "Otra hora (HH:MM)", Modifier.testTag("ciclo-pastilla-hora"), isError = bad, supporting = if (bad) "Por ejemplo 07:30" else null)
                }
            }
            FormSection("Anticonceptivo") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    com.allthis.ios.data.CycleMethod.options.forEachIndexed { n, m ->
                        SoftChip(m, data.cycleMethod == m || n == 0 && data.cycleMethod.isBlank(), Modifier.testTag("ciclo-metodo-$n")) { store.setCycleMethod(m) }
                    }
                }
                Hint("Solo para tu registro. Con un método hormonal, las fechas de ovulación y días fértiles no son fiables.", Modifier.padding(top = 6.dp))
            }
            FormSection("Duración típica") {
                Hint("Solo se usa hasta tener 2 ciclos tuyos completos (y una regla terminada); después manda tu historial.")
                Text("Ciclo" + if (data.cycleTypical == 0) " (sin indicar: 28 días)" else "", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 8.dp))
                Stepper(data.cycleTypical.takeIf { it > 0 } ?: Cycle.DEFAULT_CYCLE, 15..60, "ciclo-ajuste-ciclo") { store.setCycleTypical(it, data.cyclePeriodTypical) }
                Text("Regla" + if (data.cyclePeriodTypical == 0) " (sin indicar: 5 días)" else "", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                Stepper(data.cyclePeriodTypical.takeIf { it > 0 } ?: Cycle.DEFAULT_PERIOD, 1..10, "ciclo-ajuste-regla") { store.setCycleTypical(data.cycleTypical, it) }
            }
            FormSection("Privacidad") {
                val kind = Biometrics.kind()
                val locked = cycleNode in data.lockedNodes
                if (kind == null) Hint("Pon un código en el iPhone (Ajustes › Face ID y código) para poder proteger esta sección.", Modifier.testTag("ciclo-privacidad-codigo"))
                else CycleSwitch("Pedir $kind al abrir el ciclo", locked, { on ->
                    if (on) { NodeLock.unlock(cycleNode); store.setNodeLocked(cycleNode, true) }
                    // Quitar la protección pide Face ID: que nadie con el iPhone desbloqueado la quite sin ti.
                    else Biometrics.authenticate("Quitar la protección del ciclo") { ok -> if (ok) store.setNodeLocked(cycleNode, false) }
                }, "ciclo-privacidad")
                Hint("Todo se guarda solo en este iPhone y en tus copias cifradas: no sale en el buscador, el Asistente, el Inicio ni los resúmenes. AllThis no se conecta a ningún servidor para esto.")
            }
            FormSection("Modo embarazo") {
                val on = data.cyclePregnancyLmp.isNotBlank()
                CycleSwitch("Modo embarazo", on, { v ->
                    if (v) {
                        // La última regla, si sirve como fecha (de hace 43 semanas como mucho); si no, hoy y se corrige debajo.
                        val last = Cycle.forecast(CycleInsights.records(data.records), today)?.lastStart?.takeIf { CyclePregnancy.active(it.toString(), today) } ?: today
                        store.setPregnancy(last.toString())
                    } else confirmExit = true
                }, "ciclo-embarazo", subtitle = "Cuenta las semanas desde la última regla y pausa la predicción y los avisos de la regla.")
                if (on) {
                    DateField("Primer día de la última regla", data.cyclePregnancyLmp, { iso -> Days.parse(iso)?.takeIf { it <= today }?.let { store.setPregnancy(it.toString()) } })
                    val p = CyclePregnancy.of(data.cyclePregnancyLmp, today)
                    if (p != null) Text("Semana ${p.week} + ${p.day} · fecha probable ${Format.date(p.due.toString())} (estimada)", style = MaterialTheme.typography.bodyMedium,
                        color = AllThisColors.Ink, modifier = Modifier.padding(top = 8.dp).testTag("ciclo-embarazo-semana"))
                    else Text("Esa fecha no sirve: es futura o de hace más de 43 semanas.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger, modifier = Modifier.padding(top = 8.dp))
                }
            }
            FormSection("Exportar") {
                Hint("Un resumen de tus ciclos para llevar a la consulta, en PDF o texto, hecho en el propio iPhone.")
                PrimaryButton("Exportar para el ginecólogo", { go(Screen.CycleExport) }, Modifier.fillMaxWidth().padding(top = 8.dp).testTag("ciclo-ajustes-exportar"), icon = AllThisIcons.Share)
                SubtleButton("Registros antiguos ›", { go(Screen.Records(cycleNode, 0)) }, Modifier.testTag("ciclo-ajustes-registros"))
            }
            FormSection("Borrar los datos del ciclo") {
                Hint("Borra para siempre las reglas, los días anotados y estos ajustes, también de la papelera y de las copias diarias internas. Las copias de seguridad, también las automáticas, pueden seguir teniéndolos.")
                eraseMsg?.let { Text(it, color = AllThisColors.Ink, modifier = Modifier.padding(top = 6.dp).testTag("ciclo-borrado")) }
                SubtleButton("Borrar todo lo del ciclo", { confirmErase = true }, Modifier.testTag("ciclo-borrar-todo"), color = AllThisColors.Danger)
            }
            Hint(CycleInsights.disclaimer)
            Spacer(Modifier.height(12.dp))
        }
    }
    if (confirmErase) AlertDialog(
        onDismissRequest = { confirmErase = false },
        containerColor = AllThisColors.Surface,
        title = { Text("¿Borrar todo lo del ciclo?", color = AllThisColors.Ink) },
        text = { Text("No se puede deshacer. Si quieres conservarlo, cancela y usa antes «Exportar».", color = AllThisColors.Ink) },
        confirmButton = { TextButton({
            confirmErase = false
            // Con código en el iPhone, pide Face ID: que no lo borre quien lo tenga en la mano.
            if (Biometrics.kind() == null) eraseMsg = store.eraseCycleData() else Biometrics.authenticate("Borrar los datos del ciclo") { ok -> if (ok) eraseMsg = store.eraseCycleData() }
        }, Modifier.testTag("ciclo-borrar-todo-si")) { Text("Borrar", color = AllThisColors.Danger) } },
        dismissButton = { TextButton({ confirmErase = false }) { Text("Cancelar", color = AllThisColors.Ink) } },
    )
    if (confirmExit) AlertDialog(
        onDismissRequest = { confirmExit = false },
        containerColor = AllThisColors.Surface,
        title = { Text("¿Salir del modo embarazo?", color = AllThisColors.Ink) },
        text = { Text("Vuelven la predicción y los avisos de la regla que tengas activados. No se borra nada.", color = AllThisColors.Ink) },
        confirmButton = { TextButton({ confirmExit = false; store.setPregnancy("") }, Modifier.testTag("ciclo-embarazo-salir")) { Text("Salir", color = AllThisColors.SageDeep) } },
        dismissButton = { TextButton({ confirmExit = false }) { Text("Cancelar", color = AllThisColors.Ink) } },
    )
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun CycleExportScreen(data: AppData, onBack: () -> Unit) {
    val today = Format.today()
    var o by remember { mutableStateOf(CycleExportOptions()) }
    var msg by remember { mutableStateOf<String?>(null) }
    val recs = CycleInsights.records(data.records)
    val from = if (o.months <= 0) null else today.minus(o.months, DateTimeUnit.MONTH)
    val cycles = CycleStats.rows(recs, today).count { from == null || it.start >= from }
    val days = recs.count { it.kind == "cycleday" && Days.parse(it.date)?.let { d -> d <= today && (from == null || d >= from) } == true }
    fun doc() = CycleReport.doc(recs, today, o, data.cycleTypical, data.cyclePeriodTypical, data.cyclePregnancyLmp)
    // Sin ciclos ni días en el periodo elegido, no hay informe que compartir (revisión del 11-dic).
    val any = cycles > 0 || days > 0
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Resumen para la consulta", onBack, icon = AllThisIcons.Share)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp).testTag("ciclo-exportar-lista"),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            FormSection("Periodo") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(6 to "6 meses", 12 to "12 meses", 0 to "Todo").forEach { (m, label) ->
                        SoftChip(label, o.months == m, Modifier.testTag("ciclo-exportar-meses-$m")) { o = o.copy(months = m) }
                    }
                }
                Hint("Se incluirán $cycles ciclo${CycleInsights.plural(cycles)} y $days día${CycleInsights.plural(days)} anotado${CycleInsights.plural(days)}.", Modifier.padding(top = 8.dp))
            }
            FormSection("Qué incluye") {
                CycleSwitch("Síntomas", o.symptoms, { o = o.copy(symptoms = it) }, "ciclo-exp-sintomas")
                CycleSwitch("Temperatura basal", o.temp, { o = o.copy(temp = it) }, "ciclo-exp-temp")
                CycleSwitch("Pastilla", o.pill, { o = o.copy(pill = it) }, "ciclo-exp-pastilla")
                CycleSwitch("Ánimo", o.mood, { o = o.copy(mood = it) }, "ciclo-exp-animo")
                CycleSwitch("Flujo cervical", o.mucus, { o = o.copy(mucus = it) }, "ciclo-exp-moco")
                CycleSwitch("Notas", o.notes, { o = o.copy(notes = it) }, "ciclo-exp-notas")
                CycleSwitch("Relaciones", o.intimacy, { o = o.copy(intimacy = it) }, "ciclo-exp-relaciones", subtitle = "Con las pruebas de embarazo y ovulación. Apagado por defecto.")
            }
            PrimaryButton("Compartir PDF", {
                val bytes = PdfRender.render(doc())
                if (bytes == null) msg = "No se pudo crear el PDF. Prueba con «Compartir texto»."
                else { msg = null; FileIo.shareBytes(bytes, CycleReport.fileName(today, "pdf")) }
            }, Modifier.fillMaxWidth().testTag("ciclo-exportar-pdf"), enabled = any, icon = AllThisIcons.Share)
            if (any) SubtleButton("Compartir texto", { msg = null; FileIo.shareBytes(CycleReport.text(doc()).encodeToByteArray(), CycleReport.fileName(today, "txt")) },
                Modifier.testTag("ciclo-exportar-texto"))
            msg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger, modifier = Modifier.testTag("ciclo-exportar-error")) }
            Hint("El archivo se crea en el propio iPhone y solo va a donde tú elijas en la hoja de compartir. No se guarda en Documentos. " + CycleReport.footer)
        }
    }
}
