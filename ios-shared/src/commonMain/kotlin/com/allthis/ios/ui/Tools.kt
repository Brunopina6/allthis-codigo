package com.allthis.ios.ui

import com.allthis.core.designsystem.component.spokenName
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.ThemeState
import com.allthis.feature.dashboard.nodeStyle
import com.allthis.ios.data.AppData
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.Calc
import com.allthis.ios.data.ClockEntry
import com.allthis.ios.data.ClockMath
import com.allthis.ios.data.EcbRates
import com.allthis.ios.data.Format
import com.allthis.ios.data.Money
import com.allthis.ios.data.Net
import com.allthis.ios.data.Notifier
import com.allthis.ios.data.Store
import com.allthis.ios.data.Time
import com.allthis.ios.data.TripCost
import com.allthis.ios.data.Units
import kotlinx.coroutines.delay
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.plus

@Composable
private fun Title(text: String) = Text(text, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)

@Composable
private fun Soft(text: String, modifier: Modifier = Modifier) = Text(text, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = modifier)

@Composable
private fun Big(text: String, modifier: Modifier = Modifier) = Text(text, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink, modifier = modifier)

/** Reloj que avanza solo mientras la pantalla está abierta. */
@Composable
private fun rememberNow(stepMs: Long = 1000): Long {
    var now by remember { mutableLongStateOf(Store.now()) }
    LaunchedEffect(stepMs) { while (true) { delay(stepMs); now = Store.now() } }
    return now
}

// ───────────────────────────── Fichaje ─────────────────────────────

@Composable
fun ClockScreen(data: AppData, store: Store, onBack: () -> Unit) {
    val now = rememberNow(15_000)
    val today = Time.local(now).date
    val open = data.clock.firstOrNull { it.end == null }
    var editing by rememberField<ClockEntry?>(null)
    var hoursText by rememberField(Calc.show(data.weeklyHours), follow = true)
    editing?.let { e ->
        val close = { editing = null }
        // El de ahora, no el de cuando se abrió: la salida se puede fichar con Atajos mientras tanto.
        IfStillExists(e.id.ifBlank { null }, if (e.id.isBlank()) e else data.clock.firstOrNull { it.id == e.id }, close) { now -> if (now != null) ClockEditScreen(now, { store.saveClock(it); close() }, { close(); store.deleteClock(e.id) }, close) }
        return
    }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Fichaje y horas", onBack, icon = nodeStyle("work.clock").icon) {
            IconButton({ BackupFiles.share("fichajes-${Format.today()}.csv", ClockMath.csv(data.clock, now)) }) { Icon(AllThisIcons.Share, "Exportar CSV", tint = AllThisColors.SageDark) }
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    if (open != null) {
                        Soft("Dentro desde las ${Time.hhmm(open.start)}")
                        Big(Time.hours(ClockMath.worked(open, now)), Modifier.testTag("trabajando"))
                        Spacer(Modifier.height(10.dp))
                        PrimaryButton("Fichar salida", store::clockOut, Modifier.fillMaxWidth().testTag("fichar"))
                        SubtleButton("Añadir 15 min de pausa", { store.saveClock(open.copy(pauseMinutes = open.pauseMinutes + 15)) }, Modifier.fillMaxWidth())
                        if (open.pauseMinutes > 0) Soft("Pausa: ${open.pauseMinutes} min")
                    } else {
                        Soft("Fuera")
                        Spacer(Modifier.height(10.dp))
                        PrimaryButton("Fichar entrada", store::clockIn, Modifier.fillMaxWidth().testTag("fichar"))
                    }
                }
            }
            // Pausa en curso y fichar con Atajos al llegar y al salir (9-dic, ui/FinanzasNuevas.kt).
            item { ClockShortcutsCard(data, store) }
            item {
                val week = ClockMath.weekMinutes(data.clock, today, now)
                val bal = ClockMath.weekBalance(data.clock, today, data.weeklyHours, now)
                AllThisCard(Modifier.fillMaxWidth().testTag("semana")) {
                    Title("Esta semana")
                    Text("Hoy: ${Time.hours(ClockMath.minutesOn(data.clock, today, now))} · Semana: ${Time.hours(week)}", color = AllThisColors.Ink)
                    Text(if (bal >= 0) "De más: ${Time.hours(bal)}" else "Faltan: ${Time.hours(-bal)}", color = if (bal >= 0) AllThisColors.SageDeep else AllThisColors.Danger)
                    Spacer(Modifier.height(8.dp))
                    AllThisTextField(hoursText, { v -> hoursText = v; Calc.parse(v)?.takeIf { it in 0.0..168.0 }?.let(store::setWeeklyHours) }, "Jornada semanal (horas)", Modifier.fillMaxWidth().testTag("jornada"), number = true)
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Title("Fichajes")
                    Spacer(Modifier.weight(1f))
                    SubtleButton("Añadir a mano", {
                        val start = Time.millis(LocalDateTime(today, LocalTime(9, 0)))
                        editing = ClockEntry("", start, start + 8 * 3_600_000L)
                    })
                }
            }
            val days = data.clock.sortedByDescending { it.start }.groupBy { ClockMath.day(it) }
            if (days.isEmpty()) item { EmptyState(AllThisIcons.Work, "Sin fichajes", "Pulsa «Fichar entrada» al empezar y «Fichar salida» al acabar.") }
            days.entries.take(60).forEach { (day, list) ->
                item(key = day.toString()) {
                    AllThisCard(Modifier.fillMaxWidth()) {
                        Row { Text(Format.longDate(day), color = AllThisColors.Ink, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f)); Text(Time.hours(list.sumOf { ClockMath.worked(it, now) }), color = AllThisColors.Ink) }
                        list.forEach { e ->
                            SubtleButton("${Time.hhmm(e.start)} – ${e.end?.let(Time::hhmm) ?: "ahora"}" + (if (e.pauseMinutes > 0) " · pausa ${e.pauseMinutes} min" else "") + (if (e.note.isNotBlank()) " · ${e.note}" else ""),
                                { editing = e }, color = AllThisColors.InkSoft)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ClockEditScreen(e: ClockEntry, onSave: (ClockEntry) -> Unit, onDelete: () -> Unit, onBack: () -> Unit) {
    val s = Time.local(e.start)
    var day by rememberField<String?>(s.date.toString(), true, e.id)
    var start by rememberField(Time.hhmm(e.start), true, e.id)
    var end by rememberField(e.end?.let(Time::hhmm).orEmpty(), true, e.id)
    var pause by rememberField(if (e.pauseMinutes > 0) e.pauseMinutes.toString() else "", true, e.id)
    var note by rememberField(e.note, true, e.id)
    var confirm by remember { mutableStateOf(false) }
    fun time(t: String) = Regex("""^(\d{1,2})[:.,h ]?(\d{2})$""").find(t.trim())?.let { m -> m.groupValues[1].toInt().takeIf { it < 24 }?.let { h -> m.groupValues[2].toInt().takeIf { it < 60 }?.let { LocalTime(h, it) } } }
    val d = day?.let { kotlinx.datetime.LocalDate.parse(it) }
    val st = time(start)
    val en = if (end.isBlank()) null else time(end)
    // Si no se tocan las horas, se dejan como están; al rehacerlas con HH:MM, un turno de más de 24 horas perdía un día.
    val sameDay = day == s.date.toString()
    val sameEnd = end == e.end?.let(Time::hhmm).orEmpty()
    val untouched = sameDay && sameEnd && start == Time.hhmm(e.start)
    val startMs = if (untouched) e.start else if (d != null && st != null) Time.millis(LocalDateTime(d, st)) else null
    val endMs = if (e.end != null && (untouched || sameDay && sameEnd && e.end - e.start >= 86_400_000L)) e.end else if (d != null && st != null && en != null) Time.millis(LocalDateTime(if (en < st) d.plus(1, DateTimeUnit.DAY) else d, en)) else null
    // La pausa en curso que se cierra con esta salida, si cae dentro del turno.
    val openPause = if (startMs != null && endMs != null && e.end == null && e.pauseFrom != null && e.pauseFrom in startMs..endMs) ((endMs - e.pauseFrom) / 60_000).toInt() else 0
    val valid = startMs != null && (end.isBlank() || endMs != null)
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(if (e.id.isBlank()) "Nuevo fichaje" else "Corregir fichaje", onBack) {
            if (e.id.isNotBlank()) IconButton({ confirm = true }) { Icon(AllThisIcons.Delete, "Borrar", tint = AllThisColors.Danger) }
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            DateField("Día", day, { day = it })
            AllThisTextField(start, { start = it }, "Entrada (HH:MM)", Modifier.fillMaxWidth().testTag("entrada"), isError = st == null)
            AllThisTextField(end, { end = it }, "Salida (HH:MM, vacío si sigues dentro)", Modifier.fillMaxWidth().testTag("salida"), isError = end.isNotBlank() && en == null)
            if (startMs != null && endMs != null && Time.local(endMs).date != d) Soft("La salida es del ${Format.longDate(Time.local(endMs).date)}: ${Time.hours((endMs - startMs) / 60_000)} desde la entrada.", Modifier.testTag("fichaje-otro-dia"))
            if (openPause > 0) Soft("La pausa empezada a las ${Time.hhmm(e.pauseFrom!!)} se cierra con esta salida: suma $openPause min.", Modifier.testTag("fichaje-cierra-pausa"))
            AllThisTextField(pause, { pause = it.filter(Char::isDigit) }, "Pausa (minutos)", Modifier.fillMaxWidth().testTag("fichaje-parada"), number = true)
            AllThisTextField(note, { note = it }, "Nota", Modifier.fillMaxWidth().testTag("fichaje-nota"))
        }
        FormSaveBar {
            PrimaryButton("Guardar", {
                onSave(e.copy(start = startMs!!, end = endMs, pauseMinutes = (pause.toIntOrNull() ?: 0) + openPause, pauseFrom = e.pauseFrom.takeIf { endMs == null }, note = note.trim()))
            },
                Modifier.fillMaxWidth().testTag("guardar-fichaje"), enabled = valid)
        }
    }
    if (confirm) ConfirmDelete("¿Borrar este fichaje? No se puede deshacer.", { confirm = false; onDelete() }, { confirm = false })
}


// Temporizadores: en ToolsReview.kt (revisión de Herramientas, 8-dic).

// ───────────────────────────── Calculadora de trayecto ─────────────────────────────

@Composable
fun TripCalcScreen(data: AppData, onBack: () -> Unit) {
    // Consumo propuesto: el de los repostajes guardados, si hay.
    val fuel = data.records.filter { it.kind == "fuel" }
    var km by remember { mutableStateOf("") }
    var per100 by remember { mutableStateOf("6,5") }
    var price by remember { mutableStateOf("1,55") }
    var people by remember { mutableStateOf("1") }
    var tolls by remember { mutableStateOf("") }
    var round by remember { mutableStateOf(false) }
    val r = TripCost.calc(Calc.parse(km) ?: 0.0, Calc.parse(per100) ?: 0.0, Calc.parse(price) ?: 0.0, people.toIntOrNull() ?: 0, round, Calc.parse(tolls) ?: 0.0)
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Calculadora de trayecto", onBack, icon = nodeStyle("garage.calculator").icon)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { AllThisTextField(km, { km = it }, "Distancia (km, solo ida)", Modifier.fillMaxWidth().testTag("km"), number = true) }
            item { AllThisTextField(per100, { per100 = it }, "Consumo (l/100 km o kWh/100 km)", Modifier.fillMaxWidth().testTag("consumo"), number = true) }
            item { AllThisTextField(price, { price = it }, "Precio (€/l o €/kWh)", Modifier.fillMaxWidth().testTag("precio"), number = true) }
            item {
                val last = fuel.mapNotNull { f -> f.amountCents?.let { c -> f.number?.takeIf { it > 0 }?.let { c / 100.0 / it } } }.lastOrNull()
                if (last != null) SubtleButton("Usar el precio del último repostaje (${Calc.show(last, 3)} €/l)", { price = Calc.show(last, 3) })
            }
            item { AllThisTextField(people, { people = it.filter(Char::isDigit) }, "Personas que pagan", Modifier.fillMaxWidth(), number = true) }
            item { AllThisTextField(tolls, { tolls = it }, "Peajes y aparcamiento (€)", Modifier.fillMaxWidth(), number = true) }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Ida y vuelta", color = AllThisColors.Ink, modifier = Modifier.weight(1f))
                    Switch(round, { round = it }, colors = SwitchDefaults.colors(checkedTrackColor = ThemeState.current.accent), modifier = Modifier.testTag("ida-vuelta").spokenName("Ida y vuelta"))
                }
            }
            item {
                AllThisCard(Modifier.fillMaxWidth().testTag("coste")) {
                    if (r == null) Soft("Escribe la distancia, el consumo y el precio.")
                    else {
                        Big("${Calc.show(r.total, 2)} €")
                        Soft("${Calc.show(r.liters, 2)} l o kWh · ${Calc.show(r.perKm * 100, 1)} céntimos por km")
                        if ((people.toIntOrNull() ?: 1) > 1) Text("Por persona: ${Calc.show(r.perPerson, 2)} €", color = AllThisColors.Ink, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

// Calculadoras y conversores: en ToolsReview.kt (revisión de Herramientas, 8-dic).
