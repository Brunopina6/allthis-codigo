package com.allthis.ios.ui

import com.allthis.core.designsystem.component.spokenName
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.Format
import com.allthis.ios.data.PetEvent
import com.allthis.ios.data.PetEvents
import com.allthis.ios.data.Rec
import com.allthis.ios.data.RoutineDays
import com.allthis.ios.data.RoutineSteps
import com.allthis.ios.data.Store
import com.allthis.ios.data.passTurn
import com.allthis.ios.data.TripPlan
import com.allthis.ios.data.TripStop
import com.allthis.ios.data.addPackItem
import com.allthis.ios.data.addPetEvent
import com.allthis.ios.data.removePackItem
import com.allthis.ios.data.removePetEvent
import com.allthis.ios.data.removeTripStop
import com.allthis.ios.data.saveTripStop
import com.allthis.ios.data.togglePackItem
import com.allthis.ios.data.togglePetEvent
import com.allthis.ios.data.toggleRoutineStep
import com.allthis.ios.data.x

// Listas dentro de la ficha de un registro: equipaje e itinerario del viaje, citas de la mascota y pasos de la rutina.

@Composable
private fun ListTitle(t: String) = Text(t, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)

@Composable
private fun Check(checked: Boolean, onChange: () -> Unit, tag: String) =
    Checkbox(checked, { onChange() }, Modifier.testTag(tag), colors = CheckboxDefaults.colors(checkedColor = AllThisColors.Sage, uncheckedColor = AllThisColors.OutlineStrong))

@Composable
private fun RemoveButton(what: String, onClick: () -> Unit) =
    IconButton(onClick) { Icon(AllThisIcons.Close, "Quitar $what", tint = AllThisColors.InkMuted, modifier = Modifier.size(18.dp)) }

/** Equipaje con casillas e itinerario por día y hora (como el viaje de Android). */
@Composable
internal fun TripExtras(r: Rec, store: Store) {
    val pack = TripPlan.pack(r)
    var item by rememberField("", false, r.id)
    AllThisCard(Modifier.fillMaxWidth().testTag("equipaje")) {
        ListTitle(if (pack.isEmpty()) "Equipaje" else "Equipaje: ${pack.count { it.done }} de ${pack.size}")
        if (pack.isNotEmpty()) Capsule(pack.count { it.done }.toFloat() / pack.size, AllThisColors.Sage, Modifier.padding(vertical = 6.dp))
        // Lo que falta, arriba; el índice es el de la lista guardada.
        pack.withIndex().sortedBy { it.value.done }.forEach { (i, p) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Check(p.done, { store.togglePackItem(r.id, i) }, "equipaje-$i")
                Text(p.text, style = MaterialTheme.typography.bodyLarge, color = if (p.done) AllThisColors.InkMuted else AllThisColors.Ink,
                    textDecoration = if (p.done) TextDecoration.LineThrough else null, modifier = Modifier.weight(1f))
                RemoveButton("${p.text} del equipaje") { store.removePackItem(r.id, i) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            AllThisTextField(item, { item = it }, "Añadir al equipaje", Modifier.weight(1f).testTag("equipaje-nuevo"), placeholder = "Cargador, crema solar…")
            IconButton({ if (item.isNotBlank()) { store.addPackItem(r.id, item); item = "" } }, Modifier.testTag("equipaje-anadir")) {
                Icon(AllThisIcons.Add, "Añadir al equipaje", tint = AllThisColors.SageDark)
            }
        }
    }
    TripItinerary(r, store)
}

@Composable
private fun TripItinerary(r: Rec, store: Store) {
    val stops = TripPlan.stops(r)
    var editing by rememberField<TripStop?>(null, false, r.id)
    var time by rememberField("", false, r.id)
    var what by rememberField("", false, r.id)
    var place by rememberField("", false, r.id)
    var note by rememberField("", false, r.id)
    var day by rememberField(r.date ?: Format.today().toString(), editing == null && listOf(time, what, place, note).all { it.isBlank() }, r.id)
    fun clear() { editing = null; time = ""; what = ""; place = ""; note = "" }
    // Si la que se está cambiando se borra en otra pantalla, no se vuelve a crear; si cambia, lo que aquí no se ha tocado pasa a lo nuevo.
    androidx.compose.runtime.LaunchedEffect(stops, editing) {
        val was = editing ?: return@LaunchedEffect
        val now = stops.firstOrNull { it.id == was.id }
        if (now == null) clear() else if (now != was) {
            day = adopted(day, was.date ?: day, now.date ?: day); time = adopted(time, was.time, now.time); what = adopted(what, was.title, now.title)
            place = adopted(place, was.place, now.place); note = adopted(note, was.note, now.note); editing = now
        }
    }
    val badTime = time.isNotBlank() && TripPlan.parseTime(time) == null
    val form = rememberCardForm()
    AllThisCard(Modifier.fillMaxWidth().cardForm(form).testTag("itinerario")) {
        ListTitle(if (stops.isEmpty()) "Itinerario" else "Itinerario: ${stops.size}")
        TripPlan.byDay(stops).forEach { (d, list) ->
            val n = TripPlan.dayNumber(r.date, d)
            Text(listOfNotNull(n?.let { "Día $it" }, d?.let { Format.date(it) } ?: "Sin día").joinToString(" · "),
                style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 6.dp))
            list.forEach { s ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(s.time.ifBlank { "—" }, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.SageDeep, modifier = Modifier.width(52.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.title, style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink)
                        val sub = listOf(s.place, s.note).filter { it.isNotBlank() }.joinToString(" · ")
                        if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    }
                    IconButton({ editing = s; day = s.date ?: day; time = s.time; what = s.title; place = s.place; note = s.note }) {
                        Icon(AllThisIcons.Edit, "Editar ${s.title}", tint = AllThisColors.InkMuted, modifier = Modifier.size(18.dp))
                    }
                    RemoveButton("${s.title} del itinerario") { store.removeTripStop(r.id, s.id); if (editing?.id == s.id) clear() }
                }
            }
        }
        Text(if (editing == null) "Añadir parada" else "Editar parada", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 8.dp))
        DateField("Día", day, { if (it != null) day = it })
        AllThisTextField(time, { time = it }, "Hora (opcional, 9:30)", Modifier.fillMaxWidth().testTag("itinerario-hora"), isError = badTime, supporting = if (badTime) "Escribe la hora como 9:30" else null)
        AllThisTextField(what, { what = it }, "Qué", Modifier.fillMaxWidth().testTag("itinerario-que"), placeholder = "Vuelo, museo, cena…")
        AllThisTextField(place, { place = it }, "Lugar", Modifier.fillMaxWidth().testTag("itinerario-lugar"))
        AllThisTextField(note, { note = it }, "Nota (reserva, entradas…)", Modifier.fillMaxWidth())
        CardSaveButton(form, if (editing == null) "Añadir al itinerario" else "Guardar parada", {
            store.saveTripStop(r.id, TripStop(editing?.id.orEmpty(), day, time, what, place, note)); clear()
        }, Modifier.fillMaxWidth().testTag("itinerario-anadir"), short = if (editing == null) "Añadir" else "Guardar", enabled = what.isNotBlank() && !badTime, icon = AllThisIcons.Add)
        if (editing != null) SubtleButton("Cancelar", { clear() })
        if (TripPlan.remindMinutes(r) != null) Text("Te aviso ${r.x(TripPlan.REMIND).lowercase()} de cada parada con hora.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
    }
}

/** Citas de la mascota: veterinario, vacunas, desparasitación… con aviso el día de cada una. */
@Composable
internal fun PetExtras(r: Rec, store: Store) {
    val all = PetEvents.list(r).sortedWith(compareBy({ it.done }, { it.date ?: "9999" }))
    var kind by rememberField(PetEvents.kinds.first(), false, r.id)
    var title by rememberField("", false, r.id)
    // Sin nada escrito, el día es hoy aunque la pantalla siga abierta desde ayer.
    var day by rememberField<String?>(Format.today().toString(), title.isBlank(), r.id)
    var notify by rememberField(true, false, r.id)
    val form = rememberCardForm()
    AllThisCard(Modifier.fillMaxWidth().cardForm(form).testTag("mascota-citas")) {
        ListTitle("Citas")
        if (all.isEmpty()) Text("Apunta el veterinario, las vacunas y la desparasitación: te aviso el día de cada una.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        all.forEachIndexed { i, e ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Check(e.done, { store.togglePetEvent(r.id, e.id) }, "mascota-cita-$i")
                Column(Modifier.weight(1f)) {
                    Text("${e.kind}: ${e.title}", style = MaterialTheme.typography.bodyLarge, color = if (e.done) AllThisColors.InkMuted else AllThisColors.Ink,
                        textDecoration = if (e.done) TextDecoration.LineThrough else null)
                    Text(listOfNotNull(e.date?.let(Format::date), if (e.notify && !e.done) "con aviso" else null).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                }
                RemoveButton("la cita ${e.title}") { store.removePetEvent(r.id, e.id) }
            }
        }
        Text("Nueva cita", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 8.dp))
        ChoiceChips(PetEvents.kinds, kind, { it }, { kind = it })
        AllThisTextField(title, { title = it }, "Qué (opcional)", Modifier.fillMaxWidth().testTag("mascota-cita-titulo"), placeholder = "Rabia, revisión anual…")
        DateField("Día", day, { day = it }, allowClear = true)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Avisarme ese día", color = AllThisColors.Ink, modifier = Modifier.weight(1f))
            Switch(notify, { notify = it }, modifier = Modifier.spokenName("Avisarme ese día"))
        }
        CardSaveButton(form, "Añadir cita", { store.addPetEvent(r.id, PetEvent("", kind, title, day, notify = notify)); title = "" },
            Modifier.fillMaxWidth().testTag("mascota-cita-anadir"), icon = AllThisIcons.Add)
    }
}

/** A quién le toca una tarea por turnos y «Pasar el turno». */
@Composable
internal fun TurnsCard(r: Rec, store: Store) {
    // Lo guardado, no lo que se está escribiendo en la ficha.
    val saved = store.data.value.records.firstOrNull { it.id == r.id } ?: return
    val order = com.allthis.ios.data.Turns.order(saved)
    if (order.isEmpty()) return
    AllThisCard(Modifier.fillMaxWidth().testTag("turnos")) {
        ListTitle("Le toca a ${order.first()}")
        Text("Después: " + order.drop(1).joinToString(", "), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        SubtleButton("Pasar el turno a ${order[1]}", { store.passTurn(r.id) }, Modifier.testTag("pasar-turno"))
    }
}

/** Pasos de la rutina de hoy con casillas: al marcarlos todos, queda hecha. */
@Composable
internal fun RoutineStepsCard(r: Rec, store: Store) {
    val steps = RoutineSteps.steps(r)
    if (steps.isEmpty()) return
    val today = Format.today()
    val done = RoutineSteps.done(r, today)
    AllThisCard(Modifier.fillMaxWidth().testTag("pasos-hoy")) {
        ListTitle("Hoy: ${done.size} de ${steps.size} pasos")
        if (!RoutineDays.isDue(r, today)) Text("Hoy no toca, pero puedes hacerla igual.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
        steps.forEachIndexed { i, s ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Check(i in done, { store.toggleRoutineStep(r.id, i, today) }, "paso-$i")
                Text(s, style = MaterialTheme.typography.bodyLarge, color = if (i in done) AllThisColors.InkMuted else AllThisColors.Ink,
                    textDecoration = if (i in done) TextDecoration.LineThrough else null)
            }
        }
        Text("Al marcar todos los pasos, la rutina de hoy queda hecha.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
    }
    // Días anteriores: completos y a medias (también los traídos de Android), como el registro diario de Android.
    val past = RoutineSteps.past(r, today)
    if (past.isNotEmpty()) AllThisCard(Modifier.fillMaxWidth().testTag("pasos-anteriores")) {
        ListTitle("Días anteriores")
        past.forEach { p ->
            Text(Format.date(p.date) + ": " + if (p.complete) "hecha" else "${p.done.size} de ${p.total} pasos (${p.done.joinToString(", ")})",
                style = MaterialTheme.typography.bodySmall, color = if (p.complete) AllThisColors.SageDeep else AllThisColors.InkSoft)
        }
    }
}
