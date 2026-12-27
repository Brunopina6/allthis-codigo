package com.allthis.ios.ui

import com.allthis.core.designsystem.component.WordText
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ColorDot
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.icon.EventIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.EventPalettes
import com.allthis.ios.data.Alerts
import com.allthis.ios.data.AppData
import com.allthis.ios.data.CountdownEvent
import com.allthis.ios.data.Countdowns
import com.allthis.ios.data.Device
import com.allthis.ios.data.dropPhoto
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.Format
import com.allthis.ios.data.HourMin
import com.allthis.ios.data.Repeat
import com.allthis.ios.data.Store

// ---------- Cuenta atrás: detalle (lo que falta, fase y ciclos) y editor completo, como en Android ----------

@Composable
internal fun CountdownEditScreen(event: CountdownEvent?, data: AppData, store: Store, onBack: () -> Unit) {
    var title by rememberField(event?.title.orEmpty(), event != null)
    var date by rememberField(event?.date, event != null)
    var time by rememberField(event?.time, event != null)
    var start by rememberField(event?.start, event != null)
    var icon by rememberField(event?.icon ?: "event", event != null)
    var color by rememberField(event?.color ?: "sage", event != null)
    var pinned by rememberField(event?.pinned ?: false, event != null)
    // Juntos: «cada 10» de una regla no vale para otra.
    var rule by rememberField((event?.repeat ?: Repeat.NONE) to (event?.every ?: 1), event != null)
    val (repeat, every) = rule
    var note by rememberField(event?.note.orEmpty(), event != null)
    var category by rememberField(event?.category.orEmpty(), event != null)
    var photo by rememberField(event?.photo.orEmpty(), event != null)
    var alertsOn by rememberField(event?.alertsOn ?: true, event != null)
    val initialCodes = if (event == null) listOf("0", "1d") else event.alerts ?: Alerts.legacy
    // Los avisos se eligen por antelación («1d»); la hora fija de cada uno y si es urgente van aparte.
    var alerts by rememberField(initialCodes.map(Alerts::base).toSet(), event != null)
    var fixed by rememberField(initialCodes.mapNotNull { c -> Alerts.timeOf(c)?.let { Alerts.base(c) to HourMin.text(it) } }.toMap(), event != null)
    var urgent by rememberField(event?.alarmAlerts.orEmpty().map(Alerts::base).toSet(), event != null)
    var custom by rememberField("", event != null)
    var photoMsg by remember { mutableStateOf<String?>(null) }
    // Fotos copiadas a la app en esta edición. Las que no se quedan (se salió sin guardar o se cambió otra vez) se borran al
    // salir: antes se acumulaban copias sueltas en la carpeta de la app. La foto guardada y la que ya tenía nunca se tocan.
    val here = LocalScreenHere.current
    var picked by rememberField(emptyList<String>())
    var kept by rememberField<String?>(null, event != null)
    AtScreenEnd { picked.filter { it != kept && it != event?.photo }.forEach { p -> runCatching { Device.delete(p) } } }
    val now = Format.nowLocal()
    /** Lo que se guardaría ahora mismo; null sin fecha. */
    fun draft(): CountdownEvent? {
        val d = date ?: return null
        val codes = alerts.sortedBy(Alerts::order).map { c -> Alerts.withTime(c, HourMin.parse(fixed[c])) }
        return (event ?: CountdownEvent("", "", "", d)).copy(
            title = title, date = d, time = time, icon = icon, color = color, pinned = pinned, repeat = repeat, every = every, note = note,
            alerts = codes, category = category.trim(), photo = photo, alertsOn = alertsOn,
            alarmAlerts = urgent.filter { it in alerts }.sortedBy(Alerts::order),
            start = start?.takeIf { s -> s < d || Repeat.isOn(repeat) } ?: event?.start.orEmpty(),
        )
    }
    // Se avisó de que su hora ya ha pasado: si se pulsa otra vez, se guarda igual.
    var late by remember(date, time) { mutableStateOf(false) }
    var titleTouched by rememberField(false, event != null)
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(if (event == null) "Nueva cuenta atrás" else "Editar cuenta atrás", onBack) {
            // 9-dic: se borra al momento (con «Deshacer»); la foto se conserva hasta borrarla definitivamente.
            if (event != null) IconButton({ store.deleteEvent(event.id); onBack() }) { Icon(AllThisIcons.Delete, "Borrar cuenta atrás", tint = AllThisColors.Danger) }
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // «Desactivar repetición» cambia también lo que hay en el editor: antes, al pulsar luego «Guardar», volvía la repetición.
            if (event != null) CountdownDetail(event, now, data, store) { e ->
                val k = Countdowns.keepOnlyCurrent(e, now)
                store.saveCountdown(k)
                date = k.date; rule = k.repeat to k.every; start = k.start
            }
            // Familia (10-dic): el cumpleaños de una persona se cambia desde su ficha (al guardarla se vuelven a poner su nombre y su fecha).
            if (event?.familyKind == com.allthis.ios.data.FamilyKind.BIRTHDAY) Hint("Es un cumpleaños de Familia: el nombre y la fecha se cambian en Familia › la persona. Aquí, los avisos, el color, la foto y el inicio.",
                Modifier.testTag("evento-familia"))
            AllThisTextField(title, { title = it; titleTouched = true }, "Nombre del acontecimiento", Modifier.fillMaxWidth().testTag("evento-titulo"))
            if (titleTouched && title.isBlank()) FieldError("Escribe el nombre para poder guardarlo.", Modifier.testTag("evento-error-titulo"))
            AllThisCard(Modifier.fillMaxWidth()) {
                DateField("Fecha", date, { date = it })
                Spacer(Modifier.height(8.dp))
                TimeField("Hora (opcional)", time, { time = it })
                Hint(if (time == null) "Sin hora cuenta por días; los avisos llegan a las ${data.reminderHour}:00." else "Hora local del iPhone; si cambia la hora (verano/invierno) se mantiene a las $time.")
                Spacer(Modifier.height(8.dp))
                DateField("Inicio de la cuenta atrás", start, { start = it }, allowClear = true)
                Hint("El día desde el que cuentas; sale en su ficha. Vacío: desde hoy. La cápsula mide siempre un año: vacía a 365 días o más y llena al llegar.")
                Spacer(Modifier.height(8.dp))
                Text("Repetir", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                Spacer(Modifier.height(6.dp))
                RepeatPicker(repeat, every) { r, n -> rule = r to n }
                if (repeat == Repeat.MONTHLY || repeat == Repeat.YEARLY) Hint("Si el día no existe (31, 29 de febrero) se usa el último día del mes, sin perder el día original.")
            }
            AllThisTextField(category, { category = it }, "Categoría (opcional)", Modifier.fillMaxWidth().testTag("evento-categoria"), placeholder = "Viajes, Familia, Trámites…")
            AllThisCard(Modifier.fillMaxWidth()) {
                Text("Icono", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                Spacer(Modifier.height(6.dp))
                val pal = EventPalettes.byKey(color)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    EventIcons.all.forEach { entry ->
                        val sel = entry.key == icon
                        Box(
                            Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(if (sel) pal.container else AllThisColors.Surface)
                                .border(if (sel) 2.dp else 1.dp, if (sel) pal.accent else AllThisColors.Outline, RoundedCornerShape(14.dp))
                                .pressable { icon = entry.key }.semantics { contentDescription = "Icono ${entry.label}" },
                            contentAlignment = Alignment.Center,
                        ) { Icon(entry.icon, null, tint = if (sel) pal.accent else AllThisColors.InkSoft, modifier = Modifier.size(22.dp)) }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("Color", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    EventPalettes.all.forEach { p -> ColorDot(p.accent, p.key == color, { color = p.key }, Modifier.semantics { contentDescription = "Color ${p.label}" }) }
                }
                Spacer(Modifier.height(12.dp))
                // Fotografía (como en Android): copia sin ubicación en la carpeta de la app; la original no se toca.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    WordText("Fotografía", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
                    if (photo.isNotBlank()) SubtleButton("Quitar", { photo = "" }, Modifier.testTag("quitar-foto-evento"), color = AllThisColors.Danger)
                    SubtleButton(if (photo.isBlank()) "Elegir foto" else "Cambiar", {
                        Device.photoWithoutLocation { p, err ->
                            if (p == null) { photoMsg = err; return@photoWithoutLocation }
                            val bytes = FileIo.readBytes(p); runCatching { Device.delete(p) } // la copia temporal
                            val rel = "photos/event-${Store.now()}-${picked.size}.jpg"
                            if (bytes != null && Device.writeBytes(rel, bytes)) here.arrived(rel) { picked += rel; photo = rel; photoMsg = null } else photoMsg = "No se pudo usar esa foto."
                        }
                    }, Modifier.testTag("elegir-foto-evento"))
                }
                val img = rememberAvatar(photo)
                if (img != null) Image(img, "Foto de la cuenta atrás", Modifier.fillMaxWidth().height(140.dp).clip(RoundedCornerShape(14.dp)), contentScale = ContentScale.Crop)
                photoMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger) }
            }
            AllThisCard(Modifier.fillMaxWidth()) {
                Text("Avisos", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                SwitchRow("Avisos activos", alertsOn, { alertsOn = it }, Modifier.testTag("avisos-activos"), subtitle = "Apagarlos no borra la cuenta atrás ni su repetición, y la lista se conserva")
                Spacer(Modifier.height(6.dp))
                val options = (Alerts.presets + alerts.filter { it !in Alerts.presets }.sortedBy(Alerts::order))
                ToggleChips(options, alerts, { Alerts.label(it) }, { c -> alerts = if (c in alerts) alerts - c else alerts + c })
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AllThisTextField(custom, { custom = it.filter { ch -> ch.isDigit() }.take(3) }, "Otro: días antes", Modifier.weight(1f).testTag("aviso-dias"), number = true)
                    Spacer(Modifier.width(8.dp))
                    SubtleButton("Añadir", { custom.toIntOrNull()?.let { n -> alerts = alerts + Alerts.days(n) }; custom = "" })
                }
                // Por cada aviso: hora fija del día del aviso (Android: «A las 09:00») y «urgente» (la «Alarma sonora» de Android).
                alerts.sortedBy(Alerts::order).forEach { c ->
                    Spacer(Modifier.height(8.dp))
                    Text(Alerts.label(c), style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkSoft)
                    val withTime = Alerts.parse(c)?.let { (n, u) -> n > 0 && u != "min" && u != "h" } == true
                    if (withTime) TimeField("Hora del aviso (vacío: la del acontecimiento)", fixed[c], { v -> fixed = if (v == null) fixed - c else fixed + (c to v) },
                        Modifier.testTag("hora-aviso-$c"))
                    SwitchRow("Urgente", c in urgent, { on -> urgent = if (on) urgent + c else urgent - c }, Modifier.testTag("urgente-$c"),
                        subtitle = "Suena como una alarma, hasta donde iOS deja: ver abajo")
                }
                RemindersOffNote(data, store)
                draft()?.let { d ->
                    val (ok, text) = com.allthis.ios.data.CountdownNotice.preview(data, d, Format.nowLocal())
                    Text(text, style = MaterialTheme.typography.bodySmall, color = if (ok) AllThisColors.SageDeep else AllThisColors.Danger, modifier = Modifier.padding(top = 4.dp).testTag("evento-proximo-aviso"))
                }
                Hint(iosNotice)
                Hint("«Urgente» usa los avisos urgentes de iOS: no esperan al resumen programado y pasan las concentraciones que los permitan. Suenan una vez. " +
                    if (data.realAlarmsOn) "Con «Alarmas de verdad» activado en Ajustes, además suena como el despertador (también en silencio y a pantalla completa, con «Parar»), si iOS lo deja en este iPhone."
                    else "Para que suene como el despertador (también en silencio y a pantalla completa), activa «Alarmas de verdad» en Ajustes › Avisos (iOS 26 o posterior; dentro de LiveContainer, solo si LiveContainer lo permite).")
            }
            AllThisCard(Modifier.fillMaxWidth()) {
                SwitchRow("Destacar en Inicio", pinned, { pinned = it }, Modifier.testTag("evento-importante"),
                    subtitle = "Sale primero en «Próximos eventos». La cápsula principal enseña sola lo del día más próximo de tu Agenda.")
                AllThisTextField(note, { note = it }, "Descripción (opcional)", Modifier.fillMaxWidth(), singleLine = false, minLines = 2)
            }
        }
        FormSaveBar {
            if (late) Text("Esa hora ya ha pasado y no avisará. Cámbiala, o pulsa «Guardar» otra vez para dejarla así.", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Danger,
                modifier = Modifier.testTag("evento-hora-pasada"))
            PrimaryButton("Guardar", {
                val d = date ?: return@PrimaryButton
                val old = event?.photo.orEmpty()
                val e = draft() ?: return@PrimaryButton
                // Al poner una hora muy próxima, el minuto puede pasar mientras se escribe lo demás: no avisaría y no se sabría por qué.
                if (event == null && !late && e.alertsOn && e.time != null && d == Format.today().toString() && !com.allthis.ios.data.CountdownNotice.preview(data, e, Format.nowLocal()).first) {
                    late = true; return@PrimaryButton
                }
                store.saveCountdown(e)
                // La foto anterior se borra solo si se cambió (como en Android).
                if (old != photo) store.dropPhoto(old)
                kept = photo
                onBack()
            }, Modifier.fillMaxWidth().testTag("guardar-evento"), enabled = title.isNotBlank() && date != null)
        }
    }
    // Como Android: dice qué más se borra y que no se puede deshacer.
}

/** Detalle de Android: días, horas y minutos que faltan, porcentaje, fase, ciclo e historial de ciclos; y quitar la repetición. */
@Composable
private fun CountdownDetail(e: CountdownEvent, now: kotlinx.datetime.LocalDateTime, data: AppData, store: Store, onKeepOnly: (CountdownEvent) -> Unit) {
    val p = Countdowns.progress(e, now)
    AllThisCard(Modifier.fillMaxWidth().testTag("detalle-cuenta")) {
        val parts = Countdowns.parts(e, now)
        if (parts == null) Text(Countdowns.remainingText(e, now), style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
        else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            listOf(parts.first to "días", parts.second to "horas", parts.third to "min").forEach { (v, l) ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("$v", style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
                    Text(l, style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkSoft)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text("${Countdowns.percent(p)} % · Fase: ${Countdowns.stage(p)}", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.testTag("fase-cuenta"))
        Countdowns.cycleStart(e, now)?.let { Text("Ciclo desde ${Format.date(it.toString())} · ${Countdowns.whenText(e, now)}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted) }
        CountdownNoticeLine(e, data, store)
        val img = rememberAvatar(e.photo)
        if (img != null) Image(img, "Foto de ${e.title}", Modifier.padding(top = 8.dp).fillMaxWidth().height(160.dp).clip(RoundedCornerShape(14.dp)), contentScale = ContentScale.Crop)
        // Guardados (de Android o congelados al cambiar la regla) y calculados con la regla actual (hueco 22, 10-dic).
        val cycles = Countdowns.cycleHistory(e, now)
        if (cycles.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text("Historial de ciclos", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.testTag("historial-ciclos"))
            cycles.forEachIndexed { i, (day, reason) ->
                Text(Format.longDate(day) + Countdowns.reasonText(reason), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft,
                    modifier = Modifier.testTag("ciclo-$i"))
            }
        }
        if (Repeat.isOn(e.repeat)) SubtleButton("Desactivar repetición (mantener solo esta fecha)", { onKeepOnly(e) }, Modifier.testTag("quitar-repeticion"), icon = AllThisIcons.Repeat)
    }
}
