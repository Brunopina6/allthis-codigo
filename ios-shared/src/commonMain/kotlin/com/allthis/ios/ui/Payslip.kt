package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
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
import com.allthis.ios.data.Format
import com.allthis.ios.data.ParsedPayslip
import com.allthis.ios.data.PayslipDraft
import com.allthis.ios.data.PayslipParser
import com.allthis.ios.data.PdfPasswords
import com.allthis.ios.data.Store
import com.allthis.ios.data.savePayslip
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first

private fun moneyText(c: Long?) = c?.let { Format.money(it).removeSuffix(" €") }.orEmpty()

/** Importe con signo: la retención de IRPF de un mes con regularización puede ser negativa (una devolución). */
/** Un cero escrito o leído («0,00» de IRPF) es un dato, no un error ([certMoney]). */
private fun signedMoney(text: String): Long? = text.trim().let { t -> if (t.startsWith("-") || t.startsWith("\u2212")) certMoney(t.drop(1))?.let { -it } else certMoney(t) }

@Composable
private fun MoneyField(label: String, v: String, tag: String, read: Boolean, signed: Boolean = false, set: (String) -> Unit) =
    AllThisTextField(v, set, label, Modifier.fillMaxWidth().padding(top = 6.dp).testTag(tag), number = true,
        isError = v.isNotBlank() && (if (signed) signedMoney(v) else certMoney(v)) == null, supporting = if (read && v.isBlank()) "No encontrado" else null)

/** Nómina en PDF o foto → registro de nómina con el archivo enlazado. Lo que no se lee queda vacío (nunca se inventa). */
@Composable
fun PayslipScreen(data: AppData, store: Store, onBack: () -> Unit) {
    val scope = rememberOpenScope()
    var busy by rememberField(false)
    var msg by rememberField<String?>(null)
    var review by rememberField(false)
    var docId by rememberField<String?>(null)
    var parsed by rememberField<ParsedPayslip?>(null)
    var title by rememberField("")
    var date by rememberField<String?>(null)
    var company by rememberField("")
    var nif by rememberField("")
    var gross by rememberField("")
    var net by rememberField("")
    var irpf by rememberField("")
    var ss by rememberField("")
    var deductions by rememberField("")
    // Devengos (como el revisor de Android): salario base, complementos y horas extra, que también se corrigen a mano.
    var base by rememberField("")
    var complements by rememberField("")
    var overtime by rememberField("")
    var extraPay by rememberField(false)

    val late by rememberField(LateRead())

    fun start(p: ParsedPayslip?, doc: String?) {
        late.opened(); parsed = p; docId = doc
        title = p?.let(PayslipParser::title).orEmpty()
        date = if (p?.year != null && p.month != null) "${p.year}-${p.month.toString().padStart(2, '0')}-01" else null
        company = p?.company.orEmpty(); nif = p?.companyNif.orEmpty()
        gross = moneyText(p?.grossCents); net = moneyText(p?.netCents); irpf = moneyText(p?.irpfCents)
        ss = moneyText(p?.socialSecurityCents); deductions = moneyText(p?.deductionsCents); extraPay = p?.isExtra == true
        base = moneyText(p?.baseCents); complements = moneyText(p?.complementsCents); overtime = moneyText(p?.overtimeCents)
        review = true
    }

    // PDF con contraseña (11-dic): el documento ya guardado espera a que se escriba la contraseña.
    var locked by rememberField<String?>(null)
    var lockedTriedSaved by rememberField(false)

    fun handle(id: String?, text: String, problem: String?, notice: String? = null) {
        busy = false
        val already = id?.let { d -> store.data.value.records.firstOrNull { it.kind == "payslip" && it.extra["doc"] == d } }
        when {
            id == null -> msg = problem ?: "No se pudo guardar el archivo."
            already != null -> msg = "Esta nómina ya está guardada como «${already.title}»."
            PdfPasswords.isLockedProblem(problem) -> { locked = id; lockedTriedSaved = PdfPasswords.triedSaved(problem); msg = if (review) LateRead.LOCKED else "El PDF tiene contraseña: escríbela para leer la nómina. El archivo ya está guardado en Documentos." }
            problem == com.allthis.ios.data.Docs.stillReading -> msg = "Ese documento todavía se está leyendo. Espera a que termine y vuelve a pulsar «Leer como… Nómina» en su ficha."
            // Se empezó a escribir a mano mientras se leía: no se pisa ([LateRead]).
            review -> { val link = late.whileTyping(id, docId == null); if (link) docId = id; msg = LateRead.typing(link) }
            late.afterSaving(id) -> msg = LateRead.SAVED
            else -> {
                val p = PayslipParser.parse(text)
                start(p, id)
                msg = listOfNotNull(notice, missingPages(store, id), when {
                    text.isBlank() -> "No se ha podido leer texto${problem?.let { " ($it)" }.orEmpty()}. El archivo está guardado: escribe los datos a mano."
                    !p.foundAnything -> "No se reconoce la nómina: los campos están vacíos para que los escribas."
                    else -> "Revisa los datos: los que no se encontraron están vacíos. No se guarda nada hasta que pulses «Guardar nómina»."
                }).joinToString(" ")
            }
        }
    }

    fun picked(path: String, name: String, source: String) {
        busy = true; msg = null; locked = null; late.reading()
        importAndRead(store, scope, path, name, source) { id, text, problem -> handle(id, text, problem) }
    }

    // «Leer como nómina» desde Recibido o desde la ficha de un documento: el archivo ya está en Documentos.
    androidx.compose.runtime.LaunchedEffect(Unit) {
        com.allthis.ios.data.SharedHandoff.takePayslipDoc()?.let { docId ->
            busy = true; msg = null; late.reading()
            // Recién importado en Documentos, puede estar leyéndose todavía: se espera a que termine (antes se abría la revisión vacía),
            // aunque mientras tanto se bloquee.
            scope.launch {
                com.allthis.ios.data.Docs.reading.first { docId !in it }
                readDocText(store, docId) { id, text, problem -> handle(id, text, problem) }
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(if (review) "Revisar nómina" else "Leer nómina", { if (review) { late.left(docId); review = false; msg = null } else onBack() }, icon = AllThisIcons.Payslip)
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!review) {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Text("Elige el PDF de la nómina o hazle una foto", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
                    Hint("Se lee en el propio iPhone: periodo, empresa, bruto, neto, IRPF y Seguridad Social. Lo que no aparezca se queda vacío. El archivo se guarda en Documentos (Trabajo) enlazado a la nómina.")
                    CaptureButtons("nomina", busy, ::picked, late = late) { msg = it }
                    SubtleButton("Escribirla a mano", { start(null, null); msg = null }, Modifier.testTag("nomina-mano"), icon = AllThisIcons.Edit)
                    if (busy) Text("Leyendo la nómina…", color = AllThisColors.InkSoft)
                    LateReadOffer(late, "nomina") { readDocText(store, it) { id, text, problem -> handle(id, text, problem) } }
                }
                msg?.let { AllThisCard(Modifier.fillMaxWidth().testTag("nomina-mensaje")) { Text(it, color = AllThisColors.Ink) } }
                locked?.let { docId ->
                    PdfPasswordCard(docId, store, "nomina", onOpened = { notice ->
                        locked = null
                        handle(docId, store.data.value.docs.firstOrNull { it.id == docId }?.ocr.orEmpty(), null, notice)
                    }, onCancel = { locked = null; msg = "El PDF sigue guardado en Documentos. Puedes leerlo más tarde desde su ficha («Leer como nómina»)." },
                        triedSaved = lockedTriedSaved)
                }
                val n = data.records.count { it.kind == "payslip" }
                if (n > 0) Hint("Tienes $n nómina${if (n == 1) "" else "s"} guardada${if (n == 1) "" else "s"} en Trabajo › Nóminas.")
            } else {
                msg?.let { AllThisCard(Modifier.fillMaxWidth().testTag("nomina-mensaje")) { Text(it, color = AllThisColors.Ink) } }
                AllThisCard(Modifier.fillMaxWidth()) {
                    AllThisTextField(title, { title = it.take(80) }, "Mes (p. ej. «Julio 2027»)", Modifier.fillMaxWidth().testTag("nomina-titulo"),
                        isError = title.isBlank(), supporting = if (parsed != null && parsed?.month == null) "No se encontró el periodo: escríbelo." else null)
                    DateField("Mes de la nómina", date, { date = it }, Modifier.padding(top = 8.dp), allowClear = true)
                    AllThisTextField(company, { company = it.take(80) }, "Empresa", Modifier.fillMaxWidth().padding(top = 8.dp).testTag("nomina-empresa"))
                    LateReadUnlink(late, docId, "nomina") { docId = null; msg = LateRead.UNLINKED }
                    if (nif.isNotBlank()) Hint("CIF de la empresa: $nif")
                    SwitchRow("Paga extra", extraPay, { extraPay = it })
                }
                AllThisCard(Modifier.fillMaxWidth()) {
                    Text("Importes (€)", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                    val read = parsed != null
                    MoneyField("Salario base", base, "nomina-base", read) { base = it }
                    MoneyField("Complementos", complements, "nomina-complementos", read) { complements = it }
                    MoneyField("Horas extra", overtime, "nomina-horas-extra", read) { overtime = it }
                    MoneyField("Bruto (total devengado)", gross, "nomina-bruto", read) { gross = it }
                    MoneyField("Neto (líquido a percibir)", net, "nomina-neto", read) { net = it }
                    MoneyField("Retención de IRPF", irpf, "nomina-irpf", read, signed = true) { irpf = it }
                    MoneyField("Seguridad Social", ss, "nomina-ss", read) { ss = it }
                    MoneyField("Total deducciones", deductions, "nomina-deducciones", read) { deductions = it }
                    // Aviso mientras se revisa (como Android), no solo después de guardar.
                    val g = certMoney(gross); val n = certMoney(net); val de = certMoney(deductions)
                    if (g != null && n != null && de != null && g - de != n) Text("Bruto − deducciones (${Format.money(g - de)}) no coincide con el neto. Revisa los importes.",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger, modifier = Modifier.padding(top = 6.dp).testTag("nomina-no-cuadra"))
                }
            }
        }
        if (review) FormSaveBar {
                val bad = listOf(gross, net, ss, deductions, base, complements, overtime).any { it.isNotBlank() && certMoney(it) == null } || irpf.isNotBlank() && signedMoney(irpf) == null
                PrimaryButton("Guardar nómina", {
                    store.savePayslip(PayslipDraft(title, date, company, nif, certMoney(gross), certMoney(net), signedMoney(irpf),
                        certMoney(ss), certMoney(deductions), extraPay, docId, baseCents = certMoney(base), overtimeCents = certMoney(overtime),
                        complementsCents = certMoney(complements)))
                    review = false; late.saved()
                    msg = "Nómina «${title.trim()}» guardada" + if (docId != null) " con el archivo en Documentos." else "."
                }, Modifier.fillMaxWidth().testTag("nomina-guardar"), enabled = title.isNotBlank() && !bad)
        }
    }
}
