package com.allthis.ios.ui

import com.allthis.core.designsystem.component.WordText
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.FormSection
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.OverrideBack
import com.allthis.ios.Screen
import com.allthis.ios.data.AppData
import com.allthis.ios.data.CycleDays
import com.allthis.ios.data.CycleDiary
import com.allthis.ios.data.CycleInsights
import com.allthis.ios.data.CyclePregnancy
import com.allthis.ios.data.Days
import com.allthis.ios.data.Format
import com.allthis.ios.data.Store
import com.allthis.ios.data.saveCycleDay
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.plus

// Ciclo menstrual (11-dic): anotar un día. Flujo con gotas, síntomas, ánimo y nota; lo demás (temperatura, flujo cervical, lo
// íntimo y la pastilla) va plegado. Las flechas pasan al día anterior o al siguiente (nunca más allá de hoy) guardando lo cambiado.

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun CycleDayScreen(date: String, data: AppData, store: Store, go: (Screen) -> Unit, onBack: () -> Unit) {
    val today = Format.today()
    val pal = CycleColors.current
    var day by remember { mutableStateOf(Days.parse(date) ?: today) }
    val existing = data.records.firstOrNull { it.kind == "cycleday" && it.date == day.toString() }
    val original = remember(day, existing) { CycleDiary.entryOf(existing) }
    var e by remember(day) { mutableStateOf(CycleDiary.entryOf(existing)) }
    var showMore by remember(day) { mutableStateOf(e.temp.isNotBlank() || e.mucus != CycleDiary.mucusOptions.first()) }
    var showIntimate by remember(day) { mutableStateOf(e.sex || e.pregTest != CycleDiary.testOptions.first() || e.ovTest != CycleDiary.testOptions.first()) }
    var ask by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val tempBad = e.temp.isNotBlank() && CycleDiary.parseTemp(e.temp) == null
    val future = day > today
    val dirty = e != original
    fun save(): Boolean {
        if (tempBad || future) return false
        if (dirty) store.saveCycleDay(day.toString(), e)
        return true
    }
    val leave: () -> Unit = {
        if (dirty) ask = true
        else onBack()
    }
    OverrideBack(enabled = dirty) { ask = true }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Anotar el día", leave, icon = AllThisIcons.Cycle)
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp).testTag("ciclo-registro"),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            AllThisCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // En un día futuro no hay nada que guardar: la flecha vuelve atrás igual (revisión del 11-dic).
                    IconButton({ if (future || save()) day = day.plus(-1, DateTimeUnit.DAY) }, Modifier.testTag("ciclo-dia-anterior")) {
                        Icon(AllThisIcons.ChevronLeft, "Día anterior", tint = AllThisColors.Ink)
                    }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        WordText(Format.longDate(day), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink,
                            textAlign = TextAlign.Center, modifier = Modifier.testTag("ciclo-registro-dia"))
                        // En el modo embarazo no hay fase ni «Retraso»: la predicción está en pausa.
                        val ins = if (future || CyclePregnancy.active(data.cyclePregnancyLmp, today)) null
                            else CycleInsights.of(data.records, day, data.cycleTypical, data.cyclePeriodTypical)
                        if (ins != null) Text("Día ${ins.forecast.cycleDay} del ciclo · ${ins.phase.label}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    }
                    IconButton({ if (day < today && save()) day = day.plus(1, DateTimeUnit.DAY) }, Modifier.testTag("ciclo-dia-siguiente"), enabled = day < today) {
                        Icon(AllThisIcons.ChevronRight, "Día siguiente", tint = if (day < today) AllThisColors.Ink else AllThisColors.InkMuted)
                    }
                }
            }
            if (future) Hint("Es un día que aún no ha llegado: solo se puede anotar hasta hoy.", Modifier.testTag("ciclo-registro-futuro"))
            else {
                FormSection("Flujo") { FlowPicker(e.flow, pal, "ciclo-flujo") { e = e.copy(flow = it) } }
                FormSection("Síntomas") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        // Los guardados que no están en la lista (importados) también se ven y se pueden quitar.
                        (CycleDays.symptoms + e.symptoms.filter { it !in CycleDays.symptoms }).forEach { s ->
                            val on = s in e.symptoms
                            SoftChip(s, on, Modifier.testTag("ciclo-sintoma-$s")) { e = e.copy(symptoms = if (on) e.symptoms - s else e.symptoms + s) }
                        }
                    }
                }
                FormSection("Ánimo") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        (CycleDays.moods + listOf(e.mood).filter { it !in CycleDays.moods }).forEach { m ->
                            SoftChip(m, e.mood == m, Modifier.testTag("ciclo-animo-$m")) { e = e.copy(mood = m) }
                        }
                    }
                }
                FormSection("Notas") {
                    AllThisTextField(e.note, { e = e.copy(note = it) }, "Nota", Modifier.testTag("ciclo-nota"), singleLine = false, minLines = 2)
                }
                Fold("Más: temperatura y flujo cervical", showMore, "ciclo-mas") { showMore = !showMore }
                if (showMore) AllThisCard(Modifier.fillMaxWidth()) {
                    AllThisTextField(e.temp, { t -> e = e.copy(temp = t.filter { it.isDigit() || it == ',' || it == '.' }.take(6)) }, "Temperatura basal (°C)",
                        Modifier.testTag("ciclo-temp"), number = true, isError = tempBad, placeholder = "36,45",
                        supporting = if (tempBad) "Escribe una temperatura entre 34 y 42 °C, por ejemplo 36,45." else "Solo se guarda y se muestra: no se usa para predecir.")
                    Spacer(Modifier.height(10.dp))
                    Text("Flujo cervical", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        (CycleDiary.mucusOptions + listOf(e.mucus).filter { it !in CycleDiary.mucusOptions }).forEachIndexed { i, m ->
                            SoftChip(m, e.mucus == m, Modifier.testTag("ciclo-moco-$i")) { e = e.copy(mucus = m) }
                        }
                    }
                }
                Fold("Íntimo", showIntimate, "ciclo-intimo") { showIntimate = !showIntimate }
                if (showIntimate) AllThisCard(Modifier.fillMaxWidth()) {
                    CycleSwitch("Relaciones sexuales", e.sex, { e = e.copy(sex = it) }, "ciclo-relaciones")
                    if (e.sex) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        CycleDays.protections.forEachIndexed { i, p -> SoftChip(p, e.protection == p, Modifier.testTag("ciclo-proteccion-$i")) { e = e.copy(protection = p) } }
                    }
                    Spacer(Modifier.height(10.dp))
                    TestPicker("Prueba de embarazo", e.pregTest, "ciclo-prueba-embarazo") { e = e.copy(pregTest = it) }
                    Spacer(Modifier.height(10.dp))
                    TestPicker("Prueba de ovulación", e.ovTest, "ciclo-prueba-ovulacion") { e = e.copy(ovTest = it) }
                    Spacer(Modifier.height(6.dp))
                    Hint("Solo se guarda en este iPhone y en tus copias cifradas; no sale en el buscador, el Asistente, los resúmenes ni, si no lo eliges, en el resumen para el médico.")
                }
                if (data.cyclePill || e.pill || original.pill) AllThisCard(Modifier.fillMaxWidth()) {
                    CycleSwitch("Pastilla tomada", e.pill, { e = e.copy(pill = it) }, "ciclo-pastilla")
                }
                if (existing != null) {
                    SubtleButton("Borrar este día", { confirmDelete = true }, Modifier.testTag("ciclo-borrar"), color = AllThisColors.Danger, icon = AllThisIcons.Delete)
                    Hint("Lo borrado va a la papelera de Ajustes (se puede recuperar).")
                }
                Hint("Todo es una estimación con tus datos: no es consejo médico.")
                Spacer(Modifier.height(12.dp))
            }
        }
        if (!future) FormSaveBar { PrimaryButton("Guardar", { if (save()) onBack() }, Modifier.fillMaxWidth().testTag("ciclo-guardar"), enabled = !tempBad) }
    }
    if (ask) AlertDialog(
        onDismissRequest = { ask = false },
        containerColor = AllThisColors.Surface,
        title = { Text("¿Guardar los cambios?", color = AllThisColors.Ink) },
        text = { Text("Has cambiado lo anotado este día.", color = AllThisColors.Ink) },
        confirmButton = { TextButton({ ask = false; if (save()) onBack() }, Modifier.testTag("ciclo-cambios-guardar")) { Text("Guardar", color = AllThisColors.SageDeep) } },
        dismissButton = {
            Row {
                TextButton({ ask = false; onBack() }, Modifier.testTag("ciclo-cambios-descartar")) { Text("Descartar", color = AllThisColors.Danger) }
                TextButton({ ask = false }) { Text("Seguir", color = AllThisColors.Ink) }
            }
        },
    )
    if (confirmDelete && existing != null) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        containerColor = AllThisColors.Surface,
        text = { Text("Lo anotado el ${Format.date(day.toString())} va a la papelera (Ajustes › Eliminados recientemente), de donde se puede recuperar.", color = AllThisColors.Ink) },
        confirmButton = {
            TextButton({ confirmDelete = false; store.deleteRec(existing.id); onBack() }, Modifier.testTag("ciclo-borrar-confirmar")) { Text("Borrar", color = AllThisColors.Danger) }
        },
        dismissButton = { TextButton({ confirmDelete = false }) { Text("Cancelar", color = AllThisColors.Ink) } },
    )
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun TestPicker(title: String, value: String, tag: String, onPick: (String) -> Unit) {
    Text(title, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
    Spacer(Modifier.height(6.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        (CycleDiary.testOptions + listOf(value).filter { it !in CycleDiary.testOptions }).forEachIndexed { i, o -> SoftChip(o, value == o, Modifier.testTag("$tag-$i")) { onPick(o) } }
    }
}

/** Cabecera plegable discreta. */
@Composable
private fun Fold(title: String, open: Boolean, tag: String, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(AllThisColors.SurfaceSubtle).pressable(onClick = onToggle).testTag(tag)
            .semantics { contentDescription = title + if (open) ", abierto" else ", cerrado" }.padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.InkSoft, modifier = Modifier.weight(1f))
        // Flecha hacia abajo al abrir (la de la izquierda parecía «volver»).
        Icon(AllThisIcons.ChevronRight, null, tint = AllThisColors.InkMuted, modifier = Modifier.size(18.dp).rotate(if (open) 90f else 0f))
    }
}
