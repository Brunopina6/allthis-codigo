package com.allthis.ios.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.ColorDot
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.IconBadge
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.icon.EventIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.EventPalettes
import com.allthis.ios.Screen
import com.allthis.ios.data.AppData
import com.allthis.ios.data.ContactPicker
import com.allthis.ios.data.CountdownEvent
import com.allthis.ios.data.Countdowns
import com.allthis.ios.data.Days
import com.allthis.ios.data.Device
import com.allthis.ios.data.dropPhoto
import com.allthis.ios.data.Family
import com.allthis.ios.data.FamilyDate
import com.allthis.ios.data.FamilyKind
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.Format
import com.allthis.ios.data.Links
import com.allthis.ios.data.Phone
import com.allthis.ios.data.Rec
import com.allthis.ios.data.Store
import com.allthis.ios.data.deleteMember
import com.allthis.ios.data.moveToFamily
import com.allthis.ios.data.saveFamilyEvent
import com.allthis.ios.data.saveMember
import com.allthis.ios.data.syncBirthday
import com.allthis.ios.data.x

// ---------- Familia (10-dic, plan 3.3): personas, cumpleaños automáticos, acontecimientos enlazados y próximas fechas ----------

/** Pestaña de Familia que se está viendo («Personas» o «Acontecimientos»), para volver a ella desde una ficha. Solo en memoria. */
private object FamilyTab {
    val state = mutableStateOf(0)
}

/** Vista «Familia»: próximos cumpleaños y acontecimientos, personas y acontecimientos enlazados, y lo de la lista anterior. */
@Composable
internal fun FamilyScreen(data: AppData, store: Store, go: (Screen) -> Unit, onBack: () -> Unit) {
    // La pestaña se recuerda al volver de una ficha (al añadir un acontecimiento se vuelve a «Acontecimientos»).
    var tab by FamilyTab.state
    val now = Format.nowLocal()
    val today = now.date
    val members = Family.members(data).sortedWith(compareBy<Rec>({ Family.nextBirthday(it, today)?.toString() ?: "9999" }, { it.title.lowercase() }))
    val upcoming = Family.upcoming(data, now)
    val events = Family.events(data).filter { e -> !(e.familyKind == FamilyKind.BIRTHDAY && Family.memberOf(data, e) != null) }
        .sortedWith(compareBy<CountdownEvent>({ Countdowns.isPast(it, now) }, { Countdowns.next(it, now)?.toString() ?: "9999" }))
    val legacy = Family.legacy(data)
    var msg by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Familia", onBack, icon = AllThisIcons.Family) {
            IconButton({ go(if (tab == 0) Screen.MemberEdit(null) else Screen.FamilyEventEdit(null)) }) {
                Icon(AllThisIcons.Add, if (tab == 0) "Añadir persona" else "Añadir acontecimiento", tint = AllThisColors.SageDark)
            }
        }
        LazyColumn(Modifier.testTag("familia-lista"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item(key = "proximos") {
                AllThisCard(Modifier.fillMaxWidth().testTag("familia-proximos")) {
                    Text("Próximas fechas", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
                    if (upcoming.isEmpty()) Text(
                        "Añade a las personas de tu familia con su fecha de nacimiento: AllThis crea su cumpleaños como cuenta atrás anual con aviso, y aquí verás cuántos cumple.",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft,
                    )
                    upcoming.take(5).forEachIndexed { i, f -> UpcomingRow(f, i, go) }
                    if (upcoming.size > 5) Text("Y ${upcoming.size - 5} más en el próximo año.", style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkMuted)
                }
            }
            item(key = "pestanas") {
                ChoiceChips(listOf(0, 1), tab, { if (it == 0) "Personas (${members.size})" else "Acontecimientos (${events.size})" }, { tab = it }, Modifier.testTag("familia-pestanas"))
            }
            if (tab == 0) {
                item(key = "anadir-persona") { PrimaryButton("Añadir persona", { go(Screen.MemberEdit(null)) }, Modifier.fillMaxWidth().testTag("anadir-persona"), icon = AllThisIcons.Add) }
                if (members.isEmpty()) item(key = "vacio-personas") {
                    EmptyState(AllThisIcons.Family, "Aún no hay nadie", "Apunta a tu pareja, tus hijos o quien quieras. Con su fecha de nacimiento crearé su cumpleaños como cuenta atrás con aviso.",
                        Modifier.testTag("familia-vacio"))
                }
                items(members, key = { it.id }) { m -> MemberCard(m, data, today, go) { msg = if (store.syncBirthday(m.id) != null) "Cuenta atrás de ${m.title} creada." else null } }
            } else {
                item(key = "anadir-acontecimiento") { PrimaryButton("Añadir acontecimiento", { go(Screen.FamilyEventEdit(null)) }, Modifier.fillMaxWidth().testTag("anadir-acontecimiento"), icon = AllThisIcons.Add) }
                if (events.isEmpty()) item(key = "vacio-acontecimientos") {
                    EmptyState(AllThisIcons.Events, "Sin acontecimientos", "Aniversarios, santos, cole, citas o vacaciones, de alguien en concreto o de todos. Salen también en Cuentas atrás y en el Calendario. Los cumpleaños se crean desde Personas.")
                }
                items(events, key = { it.id }) { e ->
                    AllThisCard(Modifier.fillMaxWidth().testTag("familia-acontecimiento-${e.id}"), onClick = { go(Screen.FamilyEventEdit(e.id)) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val pal = EventPalettes.byKey(e.color)
                            IconBadge(EventIcons.byKey(e.icon), pal.container, pal.accent, size = 40.dp)
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(e.title, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
                                Text(Family.cardLine(data, e, now) ?: FamilyKind.label(e.familyKind),
                                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                                Text("${Countdowns.remainingText(e, now)} · ${Countdowns.whenText(e, now)}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.SageDark)
                            }
                        }
                    }
                }
            }
            if (legacy.isNotEmpty()) item(key = "antiguas") {
                AllThisCard(Modifier.fillMaxWidth().testTag("familia-antiguas")) {
                    Text("Fechas de la lista anterior", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
                    Text("Estas fechas siguen avisando desde «Personas y acontecimientos». Pásalas a Familia para tener la cuenta atrás con la edad que cumple; la fecha anterior se conserva marcada y deja de avisar, así no llegan dos avisos.",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    val covered = Family.coveredLegacy(data)
                    legacy.forEach { r ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("${r.title} · ${r.status} · ${Format.date(r.date!!)}", color = AllThisColors.Ink)
                                // Revisión del 10-dic: la que llegó después de crear a la persona ya no avisa (avisa su cuenta atrás).
                                if (r.id in covered) Text("Ya avisa su cuenta atrás de Familia: esta no avisa. «Pasar a Familia» la enlaza a la persona.",
                                    style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkMuted, modifier = Modifier.testTag("familia-antigua-cubierta-${r.id}"))
                            }
                            SubtleButton("Pasar a Familia", {
                                msg = if (store.moveToFamily(r.id) != null) "«${r.title}» ya está en Familia; la fecha anterior deja de avisar." else "No se pudo pasar «${r.title}»."
                            }, Modifier.testTag("pasar-a-familia-${r.id}"))
                        }
                    }
                }
            }
            msg?.let { m -> item(key = "mensaje") { Text(m, style = MaterialTheme.typography.bodySmall, color = AllThisColors.SageDark, modifier = Modifier.testTag("familia-mensaje")) } }
            item(key = "enlaces") {
                Column {
                    if (data.records.any { it.kind == "person" }) SubtleButton("Lista anterior: personas y fechas ›", { go(Screen.Records("family.people", 1)) }, Modifier.testTag("familia-lista-anterior"))
                    SubtleButton("Regalos y relaciones ›", { go(Screen.Records("family.gifts")) }, Modifier.testTag("familia-regalos"))
                    Hint("Los avisos los dan las cuentas atrás de cada cumpleaños y acontecimiento (el día antes a las 09:00 y el mismo día; se cambian en Cuentas atrás). " +
                        "Dentro de LiveContainer, tocar un aviso abre LiveContainer y hay que elegir AllThis; instalada directamente, abre AllThis.")
                }
            }
        }
    }
}

@Composable
private fun UpcomingRow(f: FamilyDate, i: Int, go: (Screen) -> Unit) {
    val open = { go(if (f.memberId != null && f.kind == FamilyKind.BIRTHDAY) Screen.MemberEdit(f.memberId) else Screen.FamilyEventEdit(f.eventId)) }
    Row(Modifier.fillMaxWidth().padding(top = 6.dp).testTag("familia-proximo-$i"), verticalAlignment = Alignment.CenterVertically) {
        Icon(EventIcons.byKey(FamilyKind.icon(f.kind)), null, tint = if (f.days == 0) AllThisColors.Danger else AllThisColors.SageDark, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(f.title, color = AllThisColors.Ink, style = MaterialTheme.typography.bodyLarge)
            Text(Family.dateLine(f), color = if (f.days <= 7) AllThisColors.SageDark else AllThisColors.InkSoft, style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.testTag("familia-proximo-texto-$i"))
        }
        SubtleButton("Ver", open)
    }
}

@Composable
private fun MemberCard(m: Rec, data: AppData, today: kotlinx.datetime.LocalDate, go: (Screen) -> Unit, onCreateBirthday: () -> Unit) {
    AllThisCard(Modifier.fillMaxWidth().testTag("familia-persona-${m.id}").semantics { contentDescription = "Persona ${m.title}" }, onClick = { go(Screen.MemberEdit(m.id)) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MemberAvatar(m, 44)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(m.title, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
                Family.subtitle(m, today).ifBlank { null }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft) }
                Family.birthdayLine(m, today)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.SageDark, modifier = Modifier.testTag("familia-cumple-${m.id}")) }
                    ?: Text("Sin fecha de nacimiento", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
            }
        }
        if (Family.birth(m) != null && Family.birthdayEvent(data.events, m.id) == null) Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Su cuenta atrás de cumpleaños no está (¿se borró?).", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.weight(1f))
            SubtleButton("Crearla", onCreateBirthday, Modifier.testTag("familia-crear-cumple-${m.id}"))
        }
    }
}

@Composable
private fun MemberAvatar(m: Rec, sizeDp: Int) {
    val img = rememberAvatar(m.x(Family.PHOTO))
    if (img != null) Image(img, "Foto de ${m.title}", Modifier.size(sizeDp.dp).clip(CircleShape), contentScale = ContentScale.Crop)
    else IconBadge(AllThisIcons.Profile, AllThisColors.SageContainer, AllThisColors.SageDeep, size = sizeDp.dp)
}

/**
 * Ficha de una persona: nombre, parentesco, fecha de nacimiento (con o sin año), foto, teléfono y nota; «Desde Contactos» rellena lo que
 * traiga el contacto. Al guardar se pone al día su cumpleaños como cuenta atrás anual ([saveMember]).
 */
@Composable
internal fun MemberEditScreen(member: Rec?, data: AppData, store: Store, go: (Screen) -> Unit, onBack: () -> Unit) {
    val today = Format.today()
    val start = member ?: Rec("", Family.KIND, "")
    var name by rememberField(start.title, member != null)
    var relation by rememberField(start.status.ifBlank { Family.relations.last() }, member != null)
    val b0 = Family.birth(start)
    var birth by rememberField(Triple(b0?.let { "${(it.year ?: 2000).toString().padStart(4, '0')}-${it.month.toString().padStart(2, '0')}-${it.day.toString().padStart(2, '0')}" }, b0?.year != null || b0 == null, b0 != null && b0.year == null), member != null)
    // El año de [birthIso] es de relleno (2000) si el cumpleaños no tenía año: con «Sé el año» no se guarda hasta elegir la fecha otra
    // vez (revisión del 10-dic: antes se guardaba 2000 como año real y los avisos decían una edad inventada).
    // Los tres van juntos, para no mezclar el día de una fecha con el año de otra.
    val (birthIso, knowYear, fillerYear) = birth
    var phone by rememberField(start.x(Family.PHONE), member != null)
    var note by rememberField(start.note, member != null)
    var photo by rememberField(start.x(Family.PHOTO), member != null)
    var msg by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    // Fotos copiadas en esta edición: las que no se guardan se borran al salir (como en las cuentas atrás).
    val here = LocalScreenHere.current
    var picked by rememberField(emptyList<String>())
    var kept by rememberField<String?>(null, member != null)
    AtScreenEnd { picked.filter { it != kept && it != member?.x(Family.PHOTO) }.forEach { p -> runCatching { Device.delete(p) } } }
    fun usePhoto(abs: String?): Boolean {
        val bytes = abs?.let { FileIo.readBytes(it) } ?: return false
        val rel = "photos/member-${Store.now()}-${picked.size}.jpg"
        if (!Device.writeBytes(rel, bytes)) return false
        here.arrived(rel) { picked += rel; photo = rel }
        return true
    }
    fun current(): Rec {
        var r = start.copy(title = name.trim(), status = relation, note = note.trim(),
            extra = (start.extra - Family.PHONE - Family.PHOTO) + listOfNotNull(phone.trim().ifBlank { null }?.let { Family.PHONE to it }, photo.ifBlank { null }?.let { Family.PHOTO to it }))
        r = Family.withBirth(r, birthIso, knowYear && !fillerYear)
        return r
    }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(if (member == null) "Nueva persona" else "Editar persona", onBack, icon = AllThisIcons.Family)
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AllThisCard(Modifier.fillMaxWidth().testTag("persona-contactos")) {
                SubtleButton("Desde Contactos", {
                    ContactPicker.pick { c, err ->
                        if (c == null) { msg = err; return@pick }
                        val r = Family.fromContact(current(), c)
                        name = r.title; phone = r.x(Family.PHONE)
                        Family.birth(r)?.let { b -> birth = Triple("${(b.year ?: 2000).toString().padStart(4, '0')}-${b.month.toString().padStart(2, '0')}-${b.day.toString().padStart(2, '0')}", b.year != null, b.year == null) }
                        val photoOk = c.photoPath?.let { p -> usePhoto(p).also { runCatching { Device.delete(p) } } } == true
                        msg = listOfNotNull("Datos de «${c.name.ifBlank { "contacto" }}» puestos.", if (c.month == null) "El contacto no tiene cumpleaños." else if (c.year == null) "Su cumpleaños no tiene año: no se sabrá cuántos cumple." else null,
                            if (photoOk) "Con su foto." else null).joinToString(" ")
                    }
                }, Modifier.testTag("persona-desde-contactos"), icon = AllThisIcons.Contact)
                Hint("Abre la agenda del iPhone sin pedir permiso: AllThis solo recibe el contacto que elijas (nombre, cumpleaños, teléfono y foto). Dentro de LiveContainer no se ha probado todavía; si no se abre, escribe los datos a mano.")
            }
            AllThisTextField(name, { name = it }, "Nombre", Modifier.fillMaxWidth().testTag("persona-nombre"), isError = name.isBlank(), supporting = if (name.isBlank()) "Obligatorio" else null)
            AllThisCard(Modifier.fillMaxWidth()) {
                Text("Parentesco", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                Spacer(Modifier.height(6.dp))
                ChoiceChips(Family.relations, relation, { it }, { relation = it }, Modifier.testTag("persona-parentesco"))
            }
            AllThisCard(Modifier.fillMaxWidth().testTag("persona-nacimiento")) {
                DateField("Fecha de nacimiento (opcional)", birthIso, { birth = Triple(it, knowYear, false) }, Modifier.testTag("persona-fecha"), allowClear = true)
                if (birthIso != null) {
                    SwitchRow("Sé el año", knowYear, { birth = birth.copy(second = it) }, Modifier.testTag("persona-con-anio"), subtitle = if (knowYear) "Se calcula la edad que cumple" else "Solo el día y el mes: no se dice cuántos cumple")
                    if (knowYear && fillerYear) Text("Aún no sé su año: elige otra vez la fecha con su año de nacimiento. Si no, se guarda solo el día y el mes.",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger, modifier = Modifier.testTag("persona-falta-anio"))
                    val preview = Family.withBirth(Rec("", Family.KIND, ""), birthIso, knowYear && !fillerYear)
                    Text("Cumpleaños: ${Family.birthText(preview).orEmpty()}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.testTag("persona-cumple"))
                    Family.birthdayLine(preview, today)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.SageDark) }
                }
                Hint("Con la fecha de nacimiento se crea su cumpleaños como cuenta atrás anual con aviso (el día antes a las 09:00 y el mismo día). Solo avisa la cuenta atrás: nunca dos veces.")
                member?.let { m -> Family.birthdayEvent(data.events, m.id) }?.let { e ->
                    SubtleButton("Ver su cuenta atrás (avisos, color y foto) ›", { go(Screen.CountdownEdit(e.id)) }, Modifier.testTag("persona-ver-cuenta"))
                }
            }
            AllThisCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MemberAvatar(current(), 56)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Foto (opcional)", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                        Text("Del carrete, guardada sin ubicación en AllThis", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    }
                }
                FlowRow {
                    SubtleButton(if (photo.isBlank()) "Elegir foto" else "Cambiar", {
                        Device.photoWithoutLocation { p, err ->
                            if (p == null) { if (err != null) msg = err; return@photoWithoutLocation }
                            msg = if (usePhoto(p)) null else "No se pudo usar esa foto."
                            runCatching { Device.delete(p) } // la copia temporal
                        }
                    }, Modifier.testTag("persona-foto"), icon = AllThisIcons.Photo)
                    if (photo.isNotBlank()) SubtleButton("Quitar", { photo = "" }, Modifier.testTag("persona-quitar-foto"), color = AllThisColors.Danger)
                }
            }
            AllThisTextField(phone, { phone = it }, "Teléfono (opcional)", Modifier.fillMaxWidth().testTag("persona-telefono"))
            Phone.dialable(phone)?.let { tel -> SubtleButton("Llamar", { Links.open("tel:$tel") }, Modifier.testTag("persona-llamar"), icon = AllThisIcons.Phone) }
            AllThisTextField(note, { note = it }, "Nota (opcional)", Modifier.fillMaxWidth().testTag("persona-nota"), singleLine = false, minLines = 2)
            msg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("persona-mensaje")) }
            if (member != null) {
                if (!confirmDelete) SubtleButton("Borrar persona", { confirmDelete = true }, Modifier.testTag("persona-borrar"), color = AllThisColors.Danger, icon = AllThisIcons.Delete)
                else AllThisCard(Modifier.fillMaxWidth().testTag("persona-borrar-aviso")) {
                    Text("¿Borrar a ${member.title}?", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
                    Text("Va a «Eliminados recientemente» con su cuenta atrás de cumpleaños (se pueden recuperar desde Ajustes). Los demás acontecimientos se conservan, sin persona.",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    FlowRow {
                        SubtleButton("Sí, borrar", { store.deleteMember(member.id); onBack() }, Modifier.testTag("persona-borrar-confirmar"), color = AllThisColors.Danger)
                        SubtleButton("Cancelar", { confirmDelete = false })
                    }
                }
            }
        }
        FormSaveBar {
            PrimaryButton("Guardar", {
                val old = member?.x(Family.PHOTO).orEmpty()
                store.saveMember(current())
                if (old != photo) store.dropPhoto(old)
                kept = photo
                onBack()
            }, Modifier.fillMaxWidth().testTag("persona-guardar"), enabled = name.isNotBlank())
        }
    }
}

/**
 * Acontecimiento familiar (aniversario, santo, cita, cole, vacaciones u otro), de alguien en concreto o de todos. Es una cuenta atrás
 * normal (sale en Cuentas atrás y en el Calendario); avisos, foto e inicio se cambian en «Más opciones».
 */
@Composable
internal fun FamilyEventEditScreen(event: CountdownEvent?, memberId: String?, data: AppData, store: Store, go: (Screen) -> Unit, onBack: () -> Unit) {
    val today = Format.today()
    val members = Family.members(data).sortedBy { it.title.lowercase() }
    if (event?.familyKind == FamilyKind.BIRTHDAY) {
        // El cumpleaños sale de la persona: aquí solo se explica y se lleva a su ficha o a la cuenta atrás.
        val m = Family.memberOf(data, event)
        Column(Modifier.fillMaxSize()) {
            ScreenTopBar(event.title, onBack, icon = AllThisIcons.Family)
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AllThisCard(Modifier.fillMaxWidth().testTag("acontecimiento-cumple")) {
                    Text(if (m != null) "Es el cumpleaños de ${m.title}: el nombre y la fecha se cambian en su ficha." else "Era el cumpleaños de una persona que ya no está en Familia.",
                        color = AllThisColors.Ink)
                    if (m != null) SubtleButton("Abrir su ficha ›", { go(Screen.MemberEdit(m.id)) }, Modifier.testTag("acontecimiento-ficha"))
                    SubtleButton("Más opciones (avisos, color y foto) ›", { go(Screen.CountdownEdit(event.id)) }, Modifier.testTag("acontecimiento-mas"))
                }
            }
        }
        return
    }
    var title by rememberField(event?.title.orEmpty(), event != null)
    var kind by rememberField(event?.familyKind?.ifBlank { null } ?: FamilyKind.ANNIVERSARY, event != null)
    var who by rememberField(event?.memberId ?: memberId, event != null)
    var date by rememberField(event?.date ?: today.toString(), event != null)
    var time by rememberField(event?.time, event != null)
    var color by rememberField(event?.color ?: "pink", event != null)
    var titleTouched by rememberField(false, event != null)
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(if (event == null) "Nuevo acontecimiento" else "Editar acontecimiento", onBack, icon = AllThisIcons.Events) {
            if (event != null) IconButton({ store.deleteEvent(event.id); onBack() }, Modifier.testTag("acontecimiento-borrar")) {
                Icon(AllThisIcons.Delete, "Borrar acontecimiento", tint = AllThisColors.Danger)
            }
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AllThisTextField(title, { title = it; titleTouched = true }, "Título", Modifier.fillMaxWidth().testTag("acontecimiento-titulo"), placeholder = "Aniversario de boda, santo de Ana, reunión del cole…")
            if (titleTouched && title.isBlank()) FieldError("Escribe el título para poder guardarlo.", Modifier.testTag("acontecimiento-error-titulo"))
            AllThisCard(Modifier.fillMaxWidth()) {
                Text("Tipo", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                Spacer(Modifier.height(6.dp))
                ChoiceChips(FamilyKind.choosable, kind, { FamilyKind.label(it) }, { kind = it }, Modifier.testTag("acontecimiento-tipo"))
                Hint(if (FamilyKind.yearly(kind)) "Se repite cada año." + (if (kind == FamilyKind.ANNIVERSARY) " Con la fecha del primero (p. ej. el día de la boda) dice cuántos años hace." else "")
                    else "Una sola vez (la repetición se cambia en «Más opciones»).")
                Spacer(Modifier.height(8.dp))
                Text("Persona (opcional)", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                Spacer(Modifier.height(6.dp))
                ChoiceChips(listOf<String?>(null) + members.map { it.id }, who, { id -> members.firstOrNull { it.id == id }?.title ?: "Nadie en concreto" }, { who = it },
                    Modifier.testTag("acontecimiento-persona"))
            }
            AllThisCard(Modifier.fillMaxWidth()) {
                DateField(if (kind == FamilyKind.ANNIVERSARY) "Fecha (la del primero)" else "Fecha", date, { it?.let { d -> date = d } }, Modifier.testTag("acontecimiento-fecha"))
                Spacer(Modifier.height(8.dp))
                TimeField("Hora (opcional)", time, { time = it })
                Spacer(Modifier.height(8.dp))
                Text("Color", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    EventPalettes.all.forEach { p -> ColorDot(p.accent, p.key == color, { color = p.key }, Modifier.semantics { contentDescription = "Color ${p.label}" }) }
                }
                Hint("Te avisaré el día antes a las 09:00 y el mismo día (se cambian en «Más opciones»).")
            }
            if (event != null) SubtleButton("Más opciones (avisos, foto, inicio…) ›", { go(Screen.CountdownEdit(event.id)) }, Modifier.testTag("acontecimiento-mas"))
        }
        FormSaveBar {
            PrimaryButton("Guardar", {
                val base = event?.copy(title = title.trim(), date = date, time = time, color = color) ?: Family.newEvent(title, kind, who, date, time, color, today)
                store.saveFamilyEvent(base, kind, who)
                onBack()
            }, Modifier.fillMaxWidth().testTag("acontecimiento-guardar"), enabled = title.isNotBlank() && Days.parse(date) != null)
        }
    }
}
