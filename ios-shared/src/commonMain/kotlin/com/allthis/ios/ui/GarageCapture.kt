package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.Screen
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Device
import com.allthis.ios.data.DocSource
import com.allthis.ios.data.Docs
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.FineParser
import com.allthis.ios.data.Fines
import com.allthis.ios.data.Format
import com.allthis.ios.data.FuelTicket
import com.allthis.ios.data.GarageCalc
import com.allthis.ios.data.Ocr
import com.allthis.ios.data.ParsedFuelTicket
import com.allthis.ios.data.Rec
import com.allthis.ios.data.Store
import com.allthis.ios.data.payFine
import com.allthis.ios.data.saveDoc
import com.allthis.ios.data.saveFineForm

/*
 * Pantallas de las funciones nuevas del garaje (9-dic): leer el tique de la gasolinera y el cuentakilómetros en el repostaje,
 * y las multas del vehículo. El texto lo lee Vision en el iPhone (`Ocr`); en el ordenador, un doble con texto fijado.
 */

/**
 * Lee el texto de una foto, un escaneo o un archivo SIN guardarlo en Documentos (el tique de la gasolinera y el cuentakilómetros
 * solo se leen). La copia temporal se borra al acabar: la de la cámara, la de Fotos y TAMBIÉN la de Archivos, porque
 * [FileIo.pickAny] abre el selector de iOS con `asCopy` y lo que llega es una copia en la carpeta temporal de la app, no el
 * original (que no se toca). Revisión 9-dic: antes la copia del tique se quedaba en el iPhone. Solo se respeta [DocSource.APP].
 * [onDone] llega en el hilo principal con el texto (vacío si no se pudo), el motivo si falló y qué páginas faltan, si falta alguna.
 */
internal fun readTextOnly(path: String, source: String, onDone: (String, String?, String?) -> Unit) {
    var gap: String? = null
    Ocr.recognize(path, Docs.ocrLanguages, { gap = it.text }) { text, err ->
        if (source != DocSource.APP) runCatching { Device.delete(path) }
        onDone(text.orEmpty().trim(), err, gap)
    }
}

/** Texto de lo leído en un tique para enseñarlo antes de guardar. */
internal fun fuelTicketSummary(p: ParsedFuelTicket): String {
    if (!p.foundAnything) return "No se reconoce el tique. Escribe los datos a mano."
    val read = listOfNotNull(
        p.litres?.let { "${com.allthis.ios.data.GarageNum.text(it)} L" },
        p.priceMilli?.let { "${com.allthis.ios.data.RefuelPrice.input(it)} €/L" },
        p.totalCents?.let { "total ${Format.money(it)}" }, p.product, p.station, p.date?.let(Format::date),
    ).joinToString(" · ")
    val check = when {
        p.checked == true -> " Litros × precio coincide con el total."
        p.checked == false -> " Ojo: litros × precio (${p.litres?.let { l -> p.priceMilli?.let { com.allthis.ios.data.RefuelPrice.amountCents(l, it) } }?.let(Format::money)}) no coincide con el total del tique: revísalo."
        p.derived.isNotEmpty() -> " Calculado con los otros datos: ${p.derived.joinToString(", ")}."
        else -> ""
    }
    return "Leído del tique: $read.$check Revisa los datos antes de guardar."
}

/**
 * «Leer tique» y «Leer cuentakilómetros» del formulario del repostaje. Lo leído rellena el formulario ([onTicket], [onKm]); no
 * se guarda nada hasta pulsar «Añadir». [exceptId]: repostaje que se está editando (no cuenta como última lectura).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RefuelCapture(v: Rec, data: AppData, exceptId: String?, onTicket: (ParsedFuelTicket) -> Unit, onKm: (Double) -> Unit) {
    var open by rememberField<String?>(null)
    var busy by rememberField(false)
    var msg by rememberField<String?>(null)
    Column(Modifier.fillMaxWidth().testTag("repostaje-captura")) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            SubtleButton("Leer tique", { open = if (open == "tique") null else "tique"; msg = null }, Modifier.testTag("repostaje-leer-tique"), icon = AllThisIcons.Receipt)
            SubtleButton("Leer cuentakilómetros", { open = if (open == "odo") null else "odo"; msg = null }, Modifier.testTag("repostaje-leer-km"), icon = AllThisIcons.Car)
        }
        when (open) {
            "tique" -> {
                Hint("Foto del tique, escaneo o PDF. Se lee en el propio iPhone y no se guarda: rellena litros, precio, importe, producto, gasolinera y día para que los revises.")
                CaptureButtons("repostaje-tique", busy, { path, _, source ->
                    busy = true; msg = null
                    readTextOnly(path, source) { text, err, gap ->
                        busy = false
                        if (text.isBlank()) msg = "No se ha podido leer texto${err?.let { " ($it)" }.orEmpty()}. Escribe los datos a mano."
                        else { val p = FuelTicket.parse(text); if (p.foundAnything) onTicket(p); msg = fuelTicketSummary(p) }
                        msg = sentences(gap, msg)
                    }
                }) { msg = it }
            }
            "odo" -> {
                val last = FuelTicket.lastReading(v, data.records, data.maintenance, exceptId)
                Hint("Foto del tablero con los km totales. Solo se acepta una lectura mayor que la última (" +
                    (last?.let { "${GarageCalc.fmtKm(it)} km" } ?: "aún no hay ninguna") + ") y menos de 2.000 km por encima. La foto no se guarda.")
                CaptureButtons("repostaje-odo", busy, { path, _, source ->
                    busy = true; msg = null
                    readTextOnly(path, source) { text, err, gap ->
                        busy = false
                        if (text.isBlank()) msg = "No se ha podido leer texto${err?.let { " ($it)" }.orEmpty()}. Escribe los km a mano."
                        else { val r = FuelTicket.odometer(text, last); r.km?.let(onKm); msg = r.message }
                        msg = sentences(gap, msg)
                    }
                }) { msg = it }
            }
        }
        if (busy) Text("Leyendo…", color = AllThisColors.InkSoft, modifier = Modifier.testTag("repostaje-leyendo"))
        msg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.padding(top = 4.dp).testTag("repostaje-captura-mensaje")) }
    }
}

// ───────────── Multas ─────────────

/** Multas pendientes de todos los vehículos, en Mi garaje (solo si hay alguna). */
@Composable
internal fun PendingFinesCard(data: AppData, go: (Screen) -> Unit) {
    val today = Format.today()
    val open = data.records.filter(Fines::isOpen).sortedBy { Fines.deadline(it)?.toString() ?: "9999" }
    if (open.isEmpty()) return
    AllThisCard(Modifier.fillMaxWidth().testTag("multas-pendientes")) {
        Text("Multas pendientes", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
        open.forEach { r ->
            val v = Fines.vehicleId(r)?.let { id -> data.records.firstOrNull { it.id == id } }
            Text(listOfNotNull(v?.title, r.title.ifBlank { "Multa" }).joinToString(" · "), color = AllThisColors.Ink, modifier = Modifier.padding(top = 6.dp))
            Fines.badge(r, today)?.let { BadgePill(it) }
            if (v != null) SubtleButton("Ver multas de ${v.title} ›", { go(Screen.Vehicle(v.id, VEHICLE_TAB_FINES)) }, Modifier.testTag("multas-ir-${v.title}"))
        }
    }
}

/** Pestaña de las multas en la ficha del vehículo. */
internal const val VEHICLE_TAB_FINES = 4

/** Pestaña «Repostajes» de la ficha del vehículo. */
internal const val VEHICLE_TAB_REFUEL = 2

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FinesPanel(v: Rec, data: AppData, store: Store) {
    val scope = rememberOpenScope()
    val today = Format.today()
    var busy by rememberField(false)
    var msg by rememberField<String?>(null)
    var form by rememberField(false)
    var editing by rememberField<Rec?>(null)
    var concept by rememberField("")
    var notified by rememberField<String?>(today.toString())
    var amount by rememberField("")
    var file by rememberField("")
    var authority by rememberField("")
    var plate by rememberField("")
    var infraction by rememberField<String?>(null)
    var docId by rememberField<String?>(null)

    // Si la que se está cambiando se borra, el formulario se cierra: al guardar se perdería sin decirlo.
    androidx.compose.runtime.LaunchedEffect(data.records) { if (editing != null && data.records.none { it.id == editing?.id }) { form = false; editing = null } }

    val late by rememberField(LateRead())

    fun open(r: Rec?, parsed: com.allthis.ios.data.ParsedFine? = null, doc: String? = null) {
        late.left(docId); late.opened(); editing = r; docId = doc ?: r?.extra?.get(Fines.KEY_DOC)
        concept = r?.title ?: parsed?.concept.orEmpty()
        notified = r?.date ?: parsed?.notified ?: today.toString()
        amount = (r?.amountCents ?: parsed?.amountCents)?.let { Format.money(it).removeSuffix(" €") }.orEmpty()
        file = r?.place ?: parsed?.file.orEmpty()
        authority = r?.extra?.get(Fines.KEY_AUTHORITY) ?: parsed?.authority.orEmpty()
        plate = r?.extra?.get(Fines.KEY_PLATE) ?: parsed?.plate ?: v.place
        infraction = r?.extra?.get(Fines.KEY_INFRACTION) ?: parsed?.infraction
        form = true
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AllThisCard(Modifier.fillMaxWidth().testTag("multas")) {
            Text("Multas", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
            Hint("Apunta la multa o léela de la notificación (foto o PDF). Calculo el último día para pagar con el 50 % o presentar alegaciones y te aviso 3 días antes y ese día.")
            Hint("Plazo ORIENTATIVO: 20 días naturales desde el día siguiente a la notificación; si acaba en sábado, domingo o festivo nacional, pasa al siguiente hábil. " +
                "No cuento los festivos de tu comunidad ni de tu municipio, y AllThis no se conecta con la DGT: compruébalo en la notificación o en miDGT.")
            if (!form) {
                val read = read@{ id: String?, text: String, problem: String? ->
                        busy = false
                        if (id == null) { msg = problem ?: "No se pudo guardar el archivo."; return@read }
                        val p = FineParser.parse(text)
                        // Se empezó a escribir otra mientras se leía: no se pisa; si es nueva, la notificación queda enlazada.
                        if (form) {
                            val link = late.whileTyping(id, editing == null && docId == null)
                            if (link) docId = id
                            msg = if (link) "La notificación está guardada en Documentos y enlazada a esta multa. No he cambiado lo que has escrito." else "La notificación está guardada en Documentos. No he cambiado lo que estás escribiendo; cuando acabes, puedes revisar lo leído."
                            return@read
                        }
                        if (late.afterSaving(id)) { msg = LateRead.SAVED; return@read }
                        open(null, p, id)
                        msg = sentences(missingPages(store, id), when {
                            text.isBlank() -> "No se ha podido leer texto${problem?.let { " ($it)" }.orEmpty()}. La notificación está guardada en Documentos: rellena los datos a mano."
                            !p.foundAnything -> "No se reconoce la notificación. Está guardada en Documentos: escribe los datos."
                            p.notified == null -> "Leída la notificación (guardada en Documentos). No dice la fecha de notificación: pon el día en que la recibiste."
                            else -> "Leída la notificación (guardada en Documentos). Revisa los datos antes de guardar."
                        })
                }
                CaptureButtons("multa", busy, { path, name, source -> busy = true; msg = null; late.reading(); importAndRead(store, scope, path, name, source, read) }, late = late) { msg = it }
                LateReadOffer(late, "multa") { readDocText(store, it, read) }
                SubtleButton("Apuntarla a mano", { open(null); msg = null }, Modifier.testTag("multa-mano"), icon = AllThisIcons.Edit)
            }
            if (busy) Text("Leyendo la notificación…", color = AllThisColors.InkSoft, modifier = Modifier.testTag("multa-leyendo"))
            msg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.padding(top = 4.dp).testTag("multa-mensaje")) }
        }
        val fineForm = rememberCardForm()
        if (form) AllThisCard(Modifier.fillMaxWidth().cardForm(fineForm).testTag("multa-form")) {
            Text(if (editing != null) "Editar multa" else "Nueva multa", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
            AllThisTextField(concept, { concept = it.take(80) }, "Concepto (p. ej. exceso de velocidad)", Modifier.fillMaxWidth().testTag("multa-concepto"))
            DateField("Fecha de notificación (el día en que la recibiste)", notified, { notified = it })
            val cents = Format.parseMoney(amount)
            AllThisTextField(amount, { amount = it }, "Importe (€)", Modifier.fillMaxWidth().testTag("multa-importe"), number = true, isError = amount.isNotBlank() && cents == null)
            AllThisTextField(file, { file = it.take(40) }, "Expediente", Modifier.fillMaxWidth().testTag("multa-expediente"))
            AllThisTextField(authority, { authority = it.take(80) }, "Organismo (p. ej. Jefatura Provincial de Tráfico)", Modifier.fillMaxWidth().testTag("multa-organismo"))
            AllThisTextField(plate, { plate = it.uppercase().take(12) }, "Matrícula", Modifier.fillMaxWidth().testTag("multa-matricula"))
            val clean = { s: String -> s.replace(" ", "").replace("-", "").uppercase() }
            if (plate.isNotBlank() && v.place.isNotBlank() && clean(plate) != clean(v.place))
                Text("La matrícula de la notificación (${plate}) no es la de ${v.title} (${v.place}). Comprueba que la multa es de este vehículo.",
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger, modifier = Modifier.testTag("multa-matricula-aviso"))
            LateReadUnlink(late, docId, "multa") { docId = null; msg = LateRead.UNLINKED }
            infraction?.let { Hint("Día de la infracción según la notificación: ${Format.date(it)}") }
            notified?.let(com.allthis.ios.data.Days::parse)?.let { n ->
                val end = Fines.deadline(n)
                Text("Último día para pagar con el 50 % o presentar alegaciones: ${Format.date(end.toString())}" +
                    (cents?.let { " · ${Format.money(Fines.reducedCents(it))} en vez de ${Format.money(it)}" } ?: ""),
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("multa-plazo-previo"))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CardSaveButton(fineForm, if (editing != null) "Guardar cambios" else "Guardar multa", {
                    // Revisión 9-dic: al editar se parte de la multa tal como está ahora (si se pagó o recurrió con el formulario abierto, se conserva).
                    val id = store.saveFineForm(editing?.id, v.id, concept, notified, cents, file, authority, plate, infraction, docId)
                    // La notificación queda en Documentos, en «Coche» y enlazada a la multa.
                    if (id != null) docId?.let { d -> store.data.value.docs.firstOrNull { it.id == d } }?.let { doc ->
                        if (doc.recId == null) store.saveDoc(doc.copy(recId = id, category = "Coche", title = "Multa " + (file.trim().ifBlank { notified?.let(Format::date).orEmpty() })))
                    }
                    form = false; editing = null; msg = null; late.saved()
                }, Modifier.weight(1f).testTag("multa-guardar"), closes = true, enabled = notified != null && (amount.isBlank() || cents != null))
                SubtleButton("Cancelar", { late.left(docId); form = false; editing = null }, Modifier.testTag("multa-cancelar"))
            }
        }
        Fines.forVehicle(data.records, v).sortedWith(compareBy({ if (Fines.isOpen(it)) 0 else 1 }, { Fines.deadline(it)?.toString() ?: "9999" })).forEach { r ->
            androidx.compose.runtime.key(r.id) { FineCard(r, v, data, store, today) { open(r) } }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FineCard(r: Rec, v: Rec, data: AppData, store: Store, today: kotlinx.datetime.LocalDate, onEdit: () -> Unit) {
    var paying by rememberField(false, false, r.id)
    var confirm by remember(r.id) { mutableStateOf(false) }
    val end = Fines.deadline(r)
    val inTime = end != null && today <= end
    var pay by rememberField(r.amountCents?.let { if (inTime) Fines.reducedCents(it) else it }?.let { Format.money(it).removeSuffix(" €") }.orEmpty(), true, r.id, paying)
    var toFin by rememberField(true, false, r.id)
    val payForm = rememberCardForm()
    AllThisCard(Modifier.fillMaxWidth().cardForm(payForm).testTag("multa-${r.id}")) {
        Text(r.title.ifBlank { "Multa" }, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
        Text(listOfNotNull(r.date?.let { "Notificada el ${Format.date(it)}" }, r.amountCents?.let(Format::money), r.place.takeIf { it.isNotBlank() }?.let { "Exp. $it" },
            r.extra[Fines.KEY_AUTHORITY]).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        Fines.badge(r, today)?.let { b -> Column(Modifier.testTag("multa-plazo-${r.id}")) { BadgePill(b) } }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            r.extra[Fines.KEY_DOC]?.let { d -> data.docs.firstOrNull { it.id == d } }?.let { doc ->
                SubtleButton("Ver notificación", { withNode(store.data.value, "files.documents") { FileIo.preview(doc.path) } }, Modifier.testTag("multa-ver-${r.id}"), icon = AllThisIcons.Attach)
            }
            if (Fines.isOpen(r)) {
                SubtleButton("Pagada", { paying = !paying }, Modifier.testTag("multa-pagada-${r.id}"))
                SubtleButton("Recurrida", { store.saveRec(r.copy(status = Fines.APPEALED)) }, Modifier.testTag("multa-recurrida-${r.id}"))
            } else if (r.status == Fines.APPEALED) SubtleButton("Volver a pendiente", { store.saveRec(r.copy(status = Fines.PENDING)) }, Modifier.testTag("multa-pendiente-${r.id}"))
            SubtleButton("Editar", onEdit, Modifier.testTag("multa-editar-${r.id}"), icon = AllThisIcons.Edit)
            SubtleButton("Borrar", { confirm = true }, Modifier.testTag("multa-borrar-${r.id}"), color = AllThisColors.Danger)
        }
        if (paying && Fines.isOpen(r)) {
            val cents = Format.parseMoney(pay)
            AllThisTextField(pay, { pay = it }, "Importe pagado (€)", Modifier.fillMaxWidth().testTag("multa-pago-importe-${r.id}"), number = true, isError = pay.isNotBlank() && cents == null,
                supporting = if (inTime) "Con el 50 % de descuento." else "Fuera de plazo, sin el 50 %")
            SwitchRow("Apuntar el pago en Finanzas", toFin, { toFin = it }, subtitle = "Como gasto de ${v.title}; pulsar dos veces no lo duplica")
            CardSaveButton(payForm, "Guardar pago", { if (cents != null && store.payFine(r.id, cents, toFin)) paying = false },
                Modifier.fillMaxWidth().testTag("multa-pagar-${r.id}"), closes = true, enabled = cents != null)
        }
    }
    if (confirm) ConfirmDelete("¿Borrar la multa «${r.title.ifBlank { "Multa" }}»? Si estaba pagada, el gasto se queda en Finanzas y en los gastos del vehículo; la notificación se queda en Documentos.",
        { confirm = false; store.deleteRec(r.id) }, { confirm = false })
}
