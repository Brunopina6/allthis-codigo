package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.AppData
import com.allthis.ios.data.BalanceState
import com.allthis.ios.data.Cert10T
import com.allthis.ios.data.Cert10TBalancer
import com.allthis.ios.data.Cert10TLogic
import com.allthis.ios.data.Cert10TParser
import com.allthis.ios.data.Docs
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.Format
import com.allthis.ios.data.PdfPasswords
import com.allthis.ios.data.Rec
import com.allthis.ios.data.SharedHandoff
import com.allthis.ios.data.Store
import com.allthis.ios.data.saveCert10T
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update

// Certificado 10-T (11-dic): captura (cámara, foto o archivo, como el tique y la nómina), revisión editable antes de guardar y cuadre
// con las nóminas de ese año y esa empresa.

private enum class CertStep { Start, Review, Balance }

/** Lo que se está revisando, como texto de los campos (lo que se lee nunca se guarda sin pasar por aquí). */
private data class CertForm(
    val year: String = "",
    val company: String = "",
    val nif: String = "",
    val amounts: Map<String, String> = emptyMap(),
    val territory: String = "",
    val docId: String? = null,
    /** Registro que se está cambiando (null = certificado nuevo). */
    val editId: String? = null,
    /** Viene de un papel leído (los campos vacíos dicen «No encontrado»). */
    val read: Boolean = false,
    /** El texto leído no parece un certificado de retenciones. */
    val notCert: Boolean = false,
    /** Nota de la persona (los importes van en sus campos y nunca la pisan). */
    val note: String = "",
) {
    fun toCert(): Cert10T = Cert10TParser.amountFields.fold(Cert10T(year = year.trim().toIntOrNull(), company = company.trim(), payerNif = nif.trim(), territory = territory)) { c, (k, _) ->
        c.withAmount(k, amounts[k]?.takeIf { it.isNotBlank() }?.let(::certMoney))
    }
    val badAmount: Boolean get() = amounts.values.any { it.isNotBlank() && certMoney(it) == null }
    val canSave get() = yearOk && (company.isNotBlank() || nif.isNotBlank()) && !badAmount
    val yearOk: Boolean get() = year.trim().toIntOrNull()?.let { it in 1990..2100 } == true
}

private data class CertUi(
    val step: CertStep = CertStep.Start,
    val busy: Boolean = false,
    val msg: String? = null,
    /** Documento con contraseña que espera a que se escriba. */
    val locked: String? = null,
    val balanceId: String? = null,
    val includeUnassigned: Boolean = false,
    val form: CertForm = CertForm(),
    /** Antes de pedir la contraseña ya se probó la guardada en el Llavero. */
    val lockedTriedSaved: Boolean = false,
    /** Pide confirmación para llevar el certificado a la papelera. */
    val confirmDelete: Boolean = false,
    /** El certificado que se está cambiando, tal como estaba guardado: para recoger lo que cambie en otro sitio. */
    val base: CertForm? = null,
)

private fun moneyText(c: Long?) = c?.let { Format.money(it).removeSuffix(" €") }.orEmpty()

/** Importe escrito: como [Format.parseMoney], pero «0» y «0,00» valen (en el 10-T un cero es un dato, p. ej. sin reducciones). */
internal fun certMoney(s: String): Long? = Format.parseMoney(s)
    ?: s.trim().removeSuffix("€").trim().takeIf { t -> t.isNotEmpty() && t.any(Char::isDigit) && t.all { it == '0' || it == ',' || it == '.' } }?.let { 0L }

private fun formOf(c: Cert10T, docId: String?, editId: String?, read: Boolean, notCert: Boolean = false, note: String = "") = CertForm(
    year = c.year?.toString().orEmpty(), company = c.company, nif = c.payerNif,
    amounts = Cert10TParser.amountFields.associate { (k, _) -> k to moneyText(c.amount(k)) }, territory = c.territory,
    docId = docId, editId = editId, read = read, notCert = notCert, note = note,
)

private fun formOf(r: Rec) = formOf(Cert10TLogic.fromRec(r), null, r.id, read = false, note = r.note)

/** Lo guardado cambió de [was] a [now] en otro sitio: lo que aquí no se ha tocado pasa a lo nuevo. */
private fun CertForm.adopt(was: CertForm, now: CertForm) = copy(year = adopted(year, was.year, now.year), company = adopted(company, was.company, now.company), nif = adopted(nif, was.nif, now.nif),
    territory = adopted(territory, was.territory, now.territory), note = adopted(note, was.note, now.note), amounts = now.amounts.mapValues { (k, v) -> adopted(amounts[k], was.amounts[k], v).orEmpty() })

/**
 * [openId]: certificado que se abre directamente en su cuadre (desde la lista de Trabajo, el buscador o «Recientes»). Los 10-T no se
 * editan en el editor genérico de fichas: sin el lector quedarían sin año ni importes y no se podrían cuadrar.
 */
@Composable
fun Cert10TScreen(data: AppData, store: Store, onBack: () -> Unit, openId: String? = null) {
    val scope = rememberOpenScope()
    val state by rememberField(MutableStateFlow(if (openId != null) CertUi(step = CertStep.Balance, balanceId = openId) else CertUi()))
    val ui by state.collectAsState()
    fun set(f: (CertUi) -> CertUi) = state.update(f)

    val late by rememberField(LateRead())
    // Si el que se está cambiando se borra o cambia en otra pantalla: no se vuelve a crear ni se pisa lo nuevo con lo de antes.
    LaunchedEffect(data.records) {
        val id = state.value.takeIf { it.step == CertStep.Review }?.form?.editId ?: return@LaunchedEffect
        val now = data.records.firstOrNull { it.id == id }?.let(::formOf)
        set { u -> if (now == null) u.copy(step = CertStep.Start, base = null, msg = "Ese certificado ya no está. Si lo borraste, sigue en la papelera.")
            else u.copy(form = u.form.adopt(u.base ?: now, now), base = now) }
    }

    fun handle(id: String?, text: String, problem: String?, notice: String? = null) {
        val already = id?.let { d -> store.data.value.records.firstOrNull { it.kind == Cert10TLogic.KIND && it.extra["doc"] == d } }
        when {
            id == null -> set { it.copy(busy = false, msg = problem ?: "No se pudo guardar el archivo.") }
            already != null -> set { it.copy(busy = false, msg = "Este certificado ya está guardado como «${already.title}».") }
            PdfPasswords.isLockedProblem(problem) -> set { it.copy(busy = false, locked = id, lockedTriedSaved = PdfPasswords.triedSaved(problem),
                msg = if (it.step == CertStep.Review) LateRead.LOCKED else "El PDF tiene contraseña: escríbela para leer el certificado. El archivo ya está guardado en Documentos.") }
            problem == Docs.stillReading -> set { it.copy(busy = false, msg = "Ese documento todavía se está leyendo. Espera a que termine y vuelve a pulsar «Leer como… Certificado 10-T» en su ficha.") }
            // Se empezó a escribir a mano mientras se leía: no se pisa ([LateRead]).
            state.value.step == CertStep.Review -> {
                val link = late.whileTyping(id, state.value.form.let { it.docId == null && it.editId == null })
                set { it.copy(busy = false, form = if (link) it.form.copy(docId = id) else it.form, msg = LateRead.typing(link)) }
            }
            late.afterSaving(id) -> set { it.copy(busy = false, step = CertStep.Start, msg = LateRead.SAVED) }
            else -> {
                val c = Cert10TParser.parse(text)
                val notCert = text.isNotBlank() && !Cert10TParser.looksLikeCertificate(text)
                val m = when {
                    text.isBlank() -> "No se ha podido leer texto${problem?.let { " ($it)" }.orEmpty()}. El archivo está guardado: escribe los datos a mano."
                    !c.foundAnything -> "No se reconoce el certificado: los campos están vacíos para que los escribas."
                    else -> "Revisa los datos: los que no se encontraron están vacíos. No se guarda nada hasta que pulses «Guardar certificado»."
                }
                late.opened()
                set { it.copy(busy = false, step = CertStep.Review, base = null, form = formOf(c, id, null, read = true, notCert = notCert), msg = listOfNotNull(notice, missingPages(store, id), m).joinToString(" ")) }
            }
        }
    }

    fun picked(path: String, name: String, source: String) {
        late.reading(); set { it.copy(busy = true, msg = null, locked = null) }
        importAndRead(store, scope, path, name, source) { id, text, problem -> handle(id, text, problem) }
    }

    // «Leer como certificado 10-T» desde Recibido o desde la ficha de un documento.
    LaunchedEffect(Unit) {
        SharedHandoff.takeCertDoc()?.let { docId ->
            late.reading(); set { it.copy(busy = true, msg = null) }
            // Recién importado en Documentos, puede estar leyéndose todavía: se espera a que termine (antes se abría la revisión vacía),
            // aunque mientras tanto se bloquee.
            scope.launch {
                Docs.reading.first { docId !in it }
                readDocText(store, docId) { id, text, problem -> handle(id, text, problem) }
            }
        }
    }

    val title = when (ui.step) { CertStep.Start -> "Certificado 10-T"; CertStep.Review -> "Revisar 10-T"; CertStep.Balance -> "Cuadre del 10-T" }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(title, {
            when {
                ui.step == CertStep.Start -> onBack()
                // Volver desde la revisión de un papel leído descarta lo leído: se dice, y dónde sigue el archivo.
                ui.step == CertStep.Review && ui.form.read && ui.form.docId != null -> set { it.copy(step = CertStep.Start,
                    msg = "Lo leído no se ha guardado. El archivo sigue en Documentos: puedes volver a leerlo desde su ficha («Leer como… Certificado 10-T»).") }
                else -> { late.left(ui.form.docId); set { it.copy(step = CertStep.Start, msg = null) } }
            }
        }, icon = AllThisIcons.Payslip)
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when (ui.step) {
                CertStep.Start -> CertStart(data, store, ui, late, ::set, ::picked, ::handle)
                CertStep.Review -> CertReview(data, store, ui, late, ::set)
                CertStep.Balance -> ui.balanceId?.let { id -> data.records.firstOrNull { it.id == id } }?.let { r -> CertBalance(data, store, r, ui, late, ::set) }
                    ?: Text("Ese certificado ya no está.", color = AllThisColors.InkSoft)
            }
        }
        if (ui.step == CertStep.Review) FormSaveBar { CertSave(store, ui, late, ::set) }
    }
}

@Composable
private fun CertMessage(msg: String?) {
    msg?.let { AllThisCard(Modifier.fillMaxWidth().testTag("diez-t-mensaje")) { Text(it, color = AllThisColors.Ink) } }
}

@Composable
private fun CertStart(data: AppData, store: Store, ui: CertUi, late: LateRead, set: ((CertUi) -> CertUi) -> Unit, picked: (String, String, String) -> Unit,
                      handle: (String?, String, String?, String?) -> Unit) {
    AllThisCard(Modifier.fillMaxWidth()) {
        Text("Certificado de retenciones (10-T)", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
        Hint("La empresa te lo da antes de la renta. Se lee en el propio iPhone por sus etiquetas (íntegro, retenciones, especie, baja, gastos deducibles, " +
            "reducciones, atrasos, EPSV o planes, dietas y exentas), sirve el modelo de la Agencia Tributaria y el 10-T de Álava, Gipuzkoa y Bizkaia, " +
            "y antes de guardar ves y corriges todo. El archivo (PDF o foto) se guarda en Documentos (Nóminas).")
        CaptureButtons("diez-t", ui.busy, picked, late = late) { e -> set { it.copy(msg = e) } }
        SubtleButton("Escribirlo a mano", { late.opened(); set { it.copy(step = CertStep.Review, msg = null, base = null, form = formOf(Cert10T(), null, null, read = false)) } },
            Modifier.testTag("diez-t-mano"), icon = AllThisIcons.Edit)
        if (ui.busy) Text("Leyendo el certificado…", color = AllThisColors.InkSoft)
        LateReadOffer(late, "diez-t") { readDocText(store, it) { id, text, problem -> handle(id, text, problem, null) } }
    }
    CertMessage(ui.msg)
    ui.locked?.let { docId ->
        PdfPasswordCard(docId, store, "diez-t", onOpened = { notice ->
            set { it.copy(locked = null) }
            handle(docId, store.data.value.docs.firstOrNull { it.id == docId }?.ocr.orEmpty(), null, notice)
        }, onCancel = { set { it.copy(locked = null, msg = "El PDF sigue guardado en Documentos. Puedes leerlo más tarde desde su ficha («Leer como… Certificado 10-T»).") } },
            triedSaved = ui.lockedTriedSaved)
    }
    val certs = data.records.filter { it.kind == Cert10TLogic.KIND }.sortedByDescending { it.extra["year"].orEmpty() }
    if (certs.isNotEmpty()) AllThisCard(Modifier.fillMaxWidth().testTag("diez-t-lista")) {
        Text("Tus certificados", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
        certs.forEach { r ->
            Text(r.title, style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink, modifier = Modifier.padding(top = 8.dp))
            Cert10TLogic.subtitle(r).takeIf { it.isNotBlank() }?.let { Hint(it) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                SubtleButton("Cuadre con las nóminas", { set { it.copy(step = CertStep.Balance, balanceId = r.id, msg = null, includeUnassigned = false) } },
                    Modifier.testTag("diez-t-cuadre-${r.id}"), icon = AllThisIcons.Payslip)
                SubtleButton("Editar", { late.opened(); set { it.copy(step = CertStep.Review, msg = null, form = formOf(r), base = formOf(r)) } },
                    Modifier.testTag("diez-t-editar-${r.id}"), icon = AllThisIcons.Edit)
            }
        }
    }
}

@Composable
private fun CertReview(data: AppData, store: Store, ui: CertUi, late: LateRead, set: ((CertUi) -> CertUi) -> Unit) {
    val f = ui.form
    fun form(g: (CertForm) -> CertForm) = set { it.copy(form = g(it.form)) }
    CertMessage(ui.msg)
    if (f.notCert) AllThisCard(Modifier.fillMaxWidth().testTag("diez-t-no-parece")) {
        Text("Este papel no parece un certificado de retenciones (10-T). Revisa que sea el correcto antes de guardarlo.", color = AllThisColors.Danger)
    }
    val c = f.toCert()
    Cert10TLogic.sameYearCompany(data.records, c, f.editId)?.let { other ->
        Text("Ya tienes «${other.title}». Si guardas, quedará otro aparte (no se borra ninguno).", style = MaterialTheme.typography.bodySmall,
            color = AllThisColors.Danger, modifier = Modifier.testTag("diez-t-repetido"))
    }
    AllThisCard(Modifier.fillMaxWidth()) {
        AllThisTextField(f.year, { v -> form { it.copy(year = v.filter(Char::isDigit).take(4)) } }, "Año (ejercicio)", Modifier.fillMaxWidth().testTag("diez-t-anio"), number = true,
            isError = f.year.isNotEmpty() && !f.yearOk, supporting = if (f.read && f.year.isBlank()) "No encontrado: escríbelo." else null)
        AllThisTextField(f.company, { v -> form { it.copy(company = v.take(80)) } }, "Empresa (pagador)", Modifier.fillMaxWidth().padding(top = 8.dp).testTag("diez-t-empresa"),
            supporting = if (f.read && f.company.isBlank()) "No encontrada" else null)
        AllThisTextField(f.nif, { v -> form { it.copy(nif = v.take(12)) } }, "NIF de la empresa", Modifier.fillMaxWidth().padding(top = 8.dp).testTag("diez-t-nif"),
            supporting = if (f.read && f.nif.isBlank()) "No encontrado" else null)
        LateReadUnlink(late, f.docId, "diez-t") { set { it.copy(form = it.form.copy(docId = null), msg = LateRead.UNLINKED) } }
        if (f.territory.isNotBlank()) Hint(if (f.territory == "Común") "Modelo de la Agencia Tributaria (territorio común)." else "10-T foral de ${f.territory}.")
    }
    AllThisCard(Modifier.fillMaxWidth()) {
        Text("Importes (€)", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
        Cert10TParser.amountFields.forEach { (k, label) ->
            val v = f.amounts[k].orEmpty()
            AllThisTextField(v, { nv -> form { it.copy(amounts = it.amounts + (k to nv)) } }, label, Modifier.fillMaxWidth().padding(top = 6.dp).testTag("diez-t-$k"), number = true,
                isError = v.isNotBlank() && certMoney(v) == null, supporting = if (f.read && v.isBlank()) "No encontrado" else null)
        }
        Hint("El neto no aparece en el 10-T: por eso no se compara.", Modifier.padding(top = 6.dp))
    }
    AllThisCard(Modifier.fillMaxWidth()) {
        AllThisTextField(f.note, { v -> form { it.copy(note = v.take(2_000)) } }, "Nota", Modifier.fillMaxWidth().testTag("diez-t-nota"), singleLine = false, minLines = 2)
    }
    if (!f.canSave) Hint("Para guardar hacen falta el año y la empresa (o su NIF).")
}

/** «Guardar certificado», fijo al pie de la revisión. */
@Composable
private fun CertSave(store: Store, ui: CertUi, late: LateRead, set: ((CertUi) -> CertUi) -> Unit) {
    val f = ui.form
    val c = f.toCert()
    val canSave = f.canSave
    PrimaryButton("Guardar certificado", {
        val id = store.saveCert10T(c, f.docId, f.editId, note = f.note); late.saved()
        set { it.copy(step = CertStep.Balance, balanceId = id, includeUnassigned = false,
            msg = "Certificado «${Cert10TLogic.title(c)}» guardado" + if (f.docId != null) " con el PDF en Documentos (Nóminas)." else ".") }
    }, Modifier.fillMaxWidth().testTag("diez-t-guardar"), enabled = canSave)
}

@Composable
private fun CertBalance(data: AppData, store: Store, r: Rec, ui: CertUi, late: LateRead, set: ((CertUi) -> CertUi) -> Unit) {
    val c = Cert10TLogic.fromRec(r)
    val b = remember(r, data.records, ui.includeUnassigned) { Cert10TBalancer.balance(c, data.records, ui.includeUnassigned) }
    CertMessage(ui.msg)
    AllThisCard(Modifier.fillMaxWidth().testTag("diez-t-veredicto")) {
        Text(r.title, fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
        val (text, color) = when {
            b.ok -> "Cuadra: bruto, IRPF y Seguridad Social coinciden con tus nóminas (diferencia de 1 € como mucho)." to AllThisColors.SageDeep
            b.lines.any { it.state == BalanceState.Different } -> "No cuadra: hay diferencias de más de 1 €. Mira las posibles causas." to AllThisColors.Danger
            else -> "No se puede dar por bueno: faltan datos del certificado o de las nóminas." to AllThisColors.InkSoft
        }
        Text(text, color = color, modifier = Modifier.padding(top = 4.dp).testTag("diez-t-resultado"))
        Hint("Nóminas sumadas: ${b.payslips.size}" + if (b.extras > 0) " (${b.extras} paga${if (b.extras == 1) "" else "s"} extra)" else "")
    }
    b.lines.forEachIndexed { i, l ->
        AllThisCard(Modifier.fillMaxWidth().testTag("diez-t-linea-$i")) {
            Text(l.label, style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
            Text("Certificado (${l.certDetail}): ${l.certCents?.let(Format::money) ?: "no aparece"}", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink)
            Text("Nóminas: ${Format.money(l.payslipCents)}" + if (l.missing > 0) " (${l.missing} sin este dato)" else "", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink)
            val d = l.diffCents
            val stateText = when (l.state) {
                BalanceState.Ok -> "Cuadra"
                BalanceState.Different -> "No cuadra"
                BalanceState.Incomplete -> "Sin comprobar del todo"
            }
            Text((d?.let { "Diferencia: ${if (it > 0) "+" else ""}${Format.money(it)} · " } ?: "") + stateText, style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold, color = when (l.state) { BalanceState.Ok -> AllThisColors.SageDeep; BalanceState.Different -> AllThisColors.Danger; else -> AllThisColors.InkSoft },
                modifier = Modifier.testTag("diez-t-diferencia-$i"))
        }
    }
    if (b.unassigned > 0) SwitchRow("Incluir ${b.unassigned} nómina${if (b.unassigned == 1) "" else "s"} sin empresa", ui.includeUnassigned,
        { v -> set { it.copy(includeUnassigned = v) } }, Modifier.testTag("diez-t-incluir"), subtitle = "Solo si son de esta empresa.")
    if (b.causes.isNotEmpty()) AllThisCard(Modifier.fillMaxWidth().testTag("diez-t-causas")) {
        Text("Posibles causas", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
        b.causes.forEach { cause ->
            Text("• " + cause.text + if (cause.likely) " (lo más probable)" else "", style = MaterialTheme.typography.bodySmall,
                color = if (cause.likely) AllThisColors.Ink else AllThisColors.InkSoft, fontWeight = if (cause.likely) FontWeight.SemiBold else null,
                modifier = Modifier.padding(top = 4.dp))
        }
    }
    Hint("Comprobación orientativa con lo que tienes guardado en AllThis: no sustituye a tu empresa ni a tu gestoría.")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        SubtleButton("Editar el certificado", { late.opened(); set { it.copy(step = CertStep.Review, msg = null, form = formOf(r), base = formOf(r)) } }, Modifier.testTag("diez-t-editar"), icon = AllThisIcons.Edit)
        val doc = r.extra["doc"]?.let { d -> data.docs.firstOrNull { it.id == d } }
        // Puede ser un PDF o una foto; y si el archivo ya no está en el iPhone, se dice (como en la ficha de Documentos).
        if (doc != null) SubtleButton(if (doc.mime == "application/pdf") "Ver el PDF" else "Ver el archivo", {
            withNode(data, "files.documents") { if (FileIo.exists(doc.path)) FileIo.preview(doc.path) else set { it.copy(msg = "No se encuentra el archivo en este iPhone.") } }
        }, Modifier.testTag("diez-t-ver-pdf"), icon = AllThisIcons.Files)
        SubtleButton("Llevar a la papelera", { set { it.copy(confirmDelete = true) } }, Modifier.testTag("diez-t-borrar"), color = AllThisColors.Danger, icon = AllThisIcons.Delete)
    }
    if (ui.confirmDelete) ConfirmDelete("¿Llevar «${r.title}» a la papelera? Se puede recuperar desde la papelera; el PDF sigue en Documentos.",
        { store.deleteRec(r.id); set { it.copy(confirmDelete = false, step = CertStep.Start, balanceId = null, msg = "Certificado llevado a la papelera.") } },
        { set { it.copy(confirmDelete = false) } })
}
