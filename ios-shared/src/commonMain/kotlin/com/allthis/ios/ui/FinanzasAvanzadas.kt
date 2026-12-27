package com.allthis.ios.ui

import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.AppData
import com.allthis.ios.data.BizumMatch
import com.allthis.ios.data.FinMath
import com.allthis.ios.data.Format
import com.allthis.ios.data.Merchant
import com.allthis.ios.data.MoveKind
import com.allthis.ios.data.Movement
import com.allthis.ios.data.Provision
import com.allthis.ios.data.Provisions
import com.allthis.ios.data.SharedSpend
import com.allthis.ios.data.SinkingFund
import com.allthis.ios.data.Store
import com.allthis.ios.data.addFund
import com.allthis.ios.data.addFundEntry
import com.allthis.ios.data.addFundFrom
import com.allthis.ios.data.deleteFund
import com.allthis.ios.data.dismissProvision
import com.allthis.ios.data.markShared
import com.allthis.ios.data.nextFundPeriod
import com.allthis.ios.data.rejectBizum
import com.allthis.ios.data.removeFundEntry
import com.allthis.ios.data.removeShare
import com.allthis.ios.data.restoreProvisions
import com.allthis.ios.data.settleShare
import com.allthis.ios.data.settleShareManually
import com.allthis.ios.data.unsettleShare
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.plus

// Finanzas avanzadas (hoja de ruta 0.18): huchas para los recibos anuales y gastos a medias con Bizum. Todo son propuestas y apuntes:
// AllThis no mueve dinero, no se conecta al banco y no marca nada como devuelto sin que la persona lo confirme.

@Composable
private fun Title(t: String) = Text(t, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)

@Composable
private fun Soft(t: String, modifier: Modifier = Modifier) = Text(t, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = modifier)

private fun everyText(months: Int): String = when (months) {
    0 -> "una sola vez"; 3 -> "cada 3 meses"; 6 -> "cada 6 meses"; 12 -> "cada año"; 24 -> "cada 2 años"; else -> "cada $months meses"
}

private fun monthsText(n: Int) = if (n == 1) "1 mes" else "$n meses"

// ───────────────────────────── Huchas y recibos anuales ─────────────────────────────

@Composable
fun SinkingFundsScreen(data: AppData, store: Store, onBack: () -> Unit) {
    val today = Format.today()
    val proposals = remember(data, today) { Provisions.detect(data, today) }
    val funds = data.sinkingFunds.filter { it.doneAt == 0L }
    val cards = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    var confirm by remember { mutableStateOf<SinkingFund?>(null) }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Huchas y recibos anuales", onBack, icon = AllThisIcons.Wallet)
        CardSaveArea { LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                AllThisCard(Modifier.fillMaxWidth().testTag("huchas-intro")) {
                    Title("Que el IBI o el seguro no te pillen por sorpresa")
                    Soft("AllThis busca en tus movimientos y en tus seguros los pagos grandes que llegan una vez al año (o cada seis meses) y te dice cuánto apartar cada mes. " +
                        "Una hucha es solo un apunte: AllThis no mueve dinero ni se conecta a tu banco. Si quieres apartarlo de verdad, haz tú la transferencia a tu cuenta de ahorro.",
                        Modifier.padding(top = 4.dp))
                    val total = Provisions.monthlyTotal(data, today)
                    if (total > 0) Text("Para llegar a tiempo a todas, aparta unos ${Format.moneyShort(total)} al mes.", color = AllThisColors.Ink,
                        fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp).testTag("huchas-total"))
                }
            }
            if (proposals.isNotEmpty()) item { Title("Propuestas") }
            items(proposals, key = { "p-" + it.key }) { p -> ProvisionCard(p, store, today) }
            if (data.sinkingDismissed.isNotEmpty()) item {
                SubtleButton("Volver a ver las propuestas descartadas (${data.sinkingDismissed.size})", { store.restoreProvisions() }, Modifier.testTag("huchas-recuperar"))
            }
            item { Title("Tus huchas") }
            if (funds.isEmpty()) item {
                EmptyState(AllThisIcons.Wallet, "Sin huchas", "Crea una con una propuesta de arriba o a mano (Reyes, vuelta al cole, vacaciones…).")
            }
            funds.forEach { f -> card(cards, "f-" + f.id) { FundCard(f, data, store, today) { confirm = f } } }
            card(cards, "nueva") { NewFundCard(store, today) }
        } }
    }
    confirm?.let { f ->
        ConfirmDelete("¿Borrar la hucha «${f.label}» y sus ${f.entries.size} apuntes? Tus movimientos de Finanzas no cambian.", { store.deleteFund(f.id); confirm = null }, { confirm = null })
    }
}

@Composable
private fun ProvisionCard(p: Provision, store: Store, today: kotlinx.datetime.LocalDate) {
    AllThisCard(Modifier.fillMaxWidth().testTag("hucha-propuesta-${p.key}")) {
        Text(p.label, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Soft("${Format.money(p.cents)} ${everyText(p.everyMonths)} · el próximo hacia el ${Format.date(p.nextDate.toString())}")
        Text("Aparta ${Format.moneyShort(p.monthly)} al mes", color = AllThisColors.SageDeep, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
        val months = Provisions.monthsUntil(today, p.nextDate)
        val catchUp = Provisions.perMonth(p.cents, months)
        if (catchUp > p.monthly) Soft("Si empiezas hoy desde cero, para llegar al ${Format.date(p.nextDate.toString())} hacen falta ${Format.moneyShort(catchUp)} al mes durante ${monthsText(months)}.")
        Soft(p.why, Modifier.padding(top = 2.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
            PrimaryButton("Crear hucha", { store.addFundFrom(p) }, Modifier.testTag("hucha-crear-${p.key}"), icon = AllThisIcons.Add)
            SubtleButton("No me interesa", { store.dismissProvision(p.key) }, Modifier.testTag("hucha-descartar-${p.key}"))
        }
    }
}

@Composable
private fun FundCard(f: SinkingFund, data: AppData, store: Store, today: kotlinx.datetime.LocalDate, onDelete: () -> Unit) {
    val plan = Provisions.plan(f, today)
    val paid = remember(data, f) { Provisions.charged(data, f, today) }
    var other by rememberField("", false, f.id)
    AllThisCard(Modifier.fillMaxWidth().testTag("hucha-${f.id}")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(f.label, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            IconButton(onDelete, Modifier.testTag("hucha-borrar-${f.id}")) { Icon(AllThisIcons.Delete, "Borrar la hucha ${f.label}", tint = AllThisColors.InkMuted, modifier = Modifier.size(18.dp)) }
        }
        Soft("${Format.money(f.targetCents)} ${everyText(f.everyMonths)} · para el ${Format.date(f.dueDate)}")
        Text("Llevas apartado ${Format.money(plan.saved)} de ${Format.money(f.targetCents)}", color = AllThisColors.Ink, modifier = Modifier.padding(top = 4.dp).testTag("hucha-llevas-${f.id}"))
        if (plan.ready) Text("Ya tienes lo necesario para este pago.", color = AllThisColors.SageDeep, modifier = Modifier.testTag("hucha-lista-${f.id}"))
        else Text("Aparta ${Format.moneyShort(plan.perMonth)} al mes durante ${monthsText(plan.monthsLeft)} para llegar a tiempo.",
            color = AllThisColors.SageDeep, fontWeight = FontWeight.SemiBold, modifier = Modifier.testTag("hucha-ritmo-${f.id}"))
        if (!plan.ready && plan.perMonth > plan.steady && f.everyMonths > 0) Soft("Vas por detrás: con tiempo serían ${Format.moneyShort(plan.steady)} al mes.")
        if (paid != null) {
            Text("Parece que ya se ha pagado: ${Format.money(paid.cents)} el ${Format.date(paid.date)} (${Merchant.display(FinMath.merchantOf(paid)).ifBlank { paid.category }}).",
                color = AllThisColors.Ink, modifier = Modifier.padding(top = 6.dp).testTag("hucha-pagada-${f.id}"))
            PrimaryButton(if (f.everyMonths > 0) "Empezar a apartar para el siguiente" else "Cerrar la hucha", { store.nextFundPeriod(f.id, paid.cents) },
                Modifier.testTag("hucha-siguiente-${f.id}"), icon = AllThisIcons.Repeat)
        } else if (plan.due != null && plan.due < today) {
            Soft("El día previsto ya pasó. Cuando lo hayas pagado, empieza el periodo siguiente.", Modifier.padding(top = 6.dp))
            SubtleButton(if (f.everyMonths > 0) "Ya está pagado: empezar el siguiente" else "Ya está pagado: cerrar la hucha", { store.nextFundPeriod(f.id) }, Modifier.testTag("hucha-siguiente-${f.id}"))
        }
        if (!plan.ready && plan.perMonth > 0) PrimaryButton("He apartado ${Format.moneyShort(plan.perMonth)}", { store.addFundEntry(f.id, plan.perMonth, today.toString()) },
            Modifier.padding(top = 6.dp).testTag("hucha-apartar-${f.id}"), icon = AllThisIcons.Add)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AllThisTextField(other, { other = it }, "Otra cantidad (€)", Modifier.weight(1f).testTag("hucha-otra-${f.id}"), number = true)
            SubtleButton("Apuntar", { Format.parseMoney(other)?.let { store.addFundEntry(f.id, it, today.toString()); other = "" } }, Modifier.testTag("hucha-apuntar-${f.id}"))
        }
        val recent = f.entries.filter { it.at >= f.sinceAt }.takeLast(3).reversed()
        recent.forEach { e ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Soft("${Format.date(e.date)} · ${Format.money(e.cents)}", Modifier.weight(1f))
                IconButton({ store.removeFundEntry(f.id, e.at) }) { Icon(AllThisIcons.Delete, "Quitar el apunte de ${Format.money(e.cents)}", tint = AllThisColors.InkMuted, modifier = Modifier.size(16.dp)) }
            }
        }
    }
}

@Composable
private fun NewFundCard(store: Store, today: kotlinx.datetime.LocalDate) {
    var name by rememberField("")
    var amount by rememberField("")
    var due by rememberField(today.plus(3, DateTimeUnit.MONTH).toString(), name.isBlank() && amount.isBlank())
    var every by rememberField(12)
    val cents = Format.parseMoney(amount)
    val form = rememberCardForm()
    AllThisCard(Modifier.fillMaxWidth().cardForm(form).testTag("hucha-nueva")) {
        Title("Nueva hucha a mano")
        AllThisTextField(name, { name = it }, "Para qué (Reyes, vuelta al cole…)", Modifier.fillMaxWidth().testTag("hucha-nueva-nombre"))
        AllThisTextField(amount, { amount = it }, "Cuánto necesitas (€)", Modifier.fillMaxWidth().testTag("hucha-nueva-importe"), number = true,
            isError = amount.isNotBlank() && cents == null)
        DateField("Para cuándo", due, { it?.let { d -> due = d } }, Modifier.padding(top = 6.dp))
        ChoiceChips(listOf(12, 6, 0), every, { everyText(it).replaceFirstChar { c -> c.uppercase() } }, { every = it }, Modifier.padding(top = 6.dp))
        CardSaveButton(form, "Crear hucha", { if (cents != null) { store.addFund(name, cents, due, every); name = ""; amount = "" } },
            Modifier.fillMaxWidth().padding(top = 6.dp).testTag("hucha-nueva-crear"), enabled = name.isNotBlank() && cents != null, icon = AllThisIcons.Add)
    }
}

// ───────────────────────────── Gastos a medias y Bizum ─────────────────────────────

/** Propuestas «este Bizum parece la devolución de…» (en Finanzas y en «A medias y Bizum»). No sale nada si no hay propuestas. */
@Composable
fun BizumProposalsCard(data: AppData, store: Store) {
    val list = remember(data) { SharedSpend.proposals(data) }
    if (list.isEmpty()) return
    AllThisCard(Modifier.fillMaxWidth().testTag("bizum-propuestas")) {
        Title(if (list.size == 1) "¿Te han devuelto un gasto a medias?" else "¿Te han devuelto ${list.size} gastos a medias?")
        list.forEach { m -> BizumRow(m, store) }
        Soft("AllThis solo lo propone: nada se marca como devuelto hasta que lo confirmas.", Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun BizumRow(m: BizumMatch, store: Store) {
    Column(Modifier.padding(top = 8.dp).testTag("bizum-${m.share.id}")) {
        val what = Merchant.display(FinMath.merchantOf(m.expense)).ifBlank { m.expense.category }
        Text(
            (if (m.noName) "Ha llegado un Bizum de ${Format.money(m.bizum.cents)} sin nombre" else "${m.share.person} te ha enviado ${Format.money(m.bizum.cents)} por Bizum") +
                " el ${Format.date(m.bizum.date)}. ¿Es lo que te debía de «$what» (${Format.money(m.share.owedCents)}, ${Format.date(m.expense.date)})?",
            color = AllThisColors.Ink,
        )
        Soft("Si dices que sí, el Bizum dejará de contar como ingreso y restará del gasto. Lo puedes deshacer.")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
            PrimaryButton("Sí, devuelto", { store.settleShare(m.share.id, m.bizum.id) }, Modifier.testTag("bizum-si-${m.share.id}"), icon = AllThisIcons.Check)
            SubtleButton("No es esto", { store.rejectBizum(m.share.id, m.bizum.id) }, Modifier.testTag("bizum-no-${m.share.id}"))
        }
    }
}

@Composable
fun SharedSpendScreen(data: AppData, store: Store, onBack: () -> Unit) {
    val today = Format.today()
    val pending = SharedSpend.pending(data)
    val byId = data.movements.associateBy { it.id }
    val settled = data.sharedExpenses.filter { it.settled }.sortedByDescending { it.settledAt }.take(10)
    val from = today.plus(-90, DateTimeUnit.DAY).toString()
    val recent = data.movements.filter { !it.income && MoveKind.counts(it) && it.kind != MoveKind.TRANSFER && it.date >= from }
        .sortedByDescending { it.date }.take(40)
    val cards = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    var open by rememberField<String?>(null)
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("A medias y Bizum", onBack, icon = AllThisIcons.Handshake)
        CardSaveArea { LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Title("Gastos a medias")
                    Soft("Marca un gasto «a medias con…» y apunta cuánto te tienen que devolver. Cuando importes el extracto (o apuntes un ingreso) y llegue un Bizum de esa persona " +
                        "por un importe parecido, AllThis te propondrá darlo por devuelto. Nunca lo marca solo.", Modifier.padding(top = 4.dp))
                    val owed = SharedSpend.owedTotal(data)
                    if (owed > 0) Text("Te deben ${Format.money(owed)} en total.", color = AllThisColors.Ink, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 6.dp).testTag("medias-total"))
                    Soft("Para grupos (piso, viaje) con varias personas que pagan, usa «Gastos compartidos».", Modifier.padding(top = 4.dp))
                }
            }
            item { BizumProposalsCard(data, store) }
            if (pending.isNotEmpty()) item { Title("Pendientes de devolver") }
            items(pending, key = { "s-" + it.first.id }) { (s, e) ->
                AllThisCard(Modifier.fillMaxWidth().testTag("medias-pendiente-${s.id}")) {
                    Text("${s.person} te debe ${Format.money(s.owedCents)}", color = AllThisColors.Ink, fontWeight = FontWeight.SemiBold)
                    Soft("De «${Merchant.display(FinMath.merchantOf(e)).ifBlank { e.category }}» (${Format.money(e.cents)}, ${Format.date(e.date)})" + if (s.isDemo) " · ejemplo" else "")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                        SubtleButton("Ya me lo ha devuelto", { store.settleShareManually(s.id) }, Modifier.testTag("medias-devuelto-${s.id}"))
                        SubtleButton("Quitar", { store.removeShare(s.id) }, Modifier.testTag("medias-quitar-${s.id}"), color = AllThisColors.Danger)
                    }
                }
            }
            if (settled.isNotEmpty()) item {
                AllThisCard(Modifier.fillMaxWidth().testTag("medias-devueltos")) {
                    Title("Devueltos hace poco")
                    settled.forEach { s ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val how = if (s.settledBy == SharedSpend.manual) "sin Bizum" else byId[s.settledBy]?.let { "Bizum del ${Format.date(it.date)}" } ?: "Bizum"
                            Soft("${s.person} · ${Format.money(s.owedCents)} · $how", Modifier.weight(1f))
                            SubtleButton("Deshacer", { store.unsettleShare(s.id) }, Modifier.testTag("medias-deshacer-${s.id}"))
                        }
                    }
                }
            }
            item { Title("Marcar un gasto a medias") }
            if (recent.isEmpty()) item { Soft("No hay gastos en los últimos 90 días.") }
            recent.forEach { m -> card(cards, "m-" + m.id) { ShareEditor(m, data, store, open == m.id) { open = if (open == m.id) null else m.id } } }
        } }
    }
}

@Composable
private fun ShareEditor(m: Movement, data: AppData, store: Store, expanded: Boolean, onToggle: () -> Unit) {
    val shares = data.sharedExpenses.filter { it.movementId == m.id }
    // Fuera de lo desplegado: abrir otro gasto y volver no borra lo que se estaba poniendo en este.
    var person by rememberField("")
    var parts by rememberField(1)
    var custom by rememberField("")
    val form = rememberCardForm()
    AllThisCard(Modifier.fillMaxWidth().cardForm(form).testTag("medias-gasto-${m.id}"), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp), onClick = onToggle) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(Merchant.display(FinMath.merchantOf(m)).ifBlank { m.category }, color = AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Soft(Format.date(m.date) + if (shares.isNotEmpty()) " · a medias con " + shares.joinToString(", ") { it.person } else "")
            }
            Text("−" + Format.money(m.cents), color = AllThisColors.Ink)
        }
        if (expanded) {
            val owed = if (parts > 0) SharedSpend.equalShare(m.cents, parts) else Format.parseMoney(custom)
            AllThisTextField(person, { person = it }, "A medias con… (nombre)", Modifier.fillMaxWidth().padding(top = 6.dp).testTag("medias-persona-${m.id}"))
            ChoiceChips(listOf(1, 2, 3, 0), parts, { when (it) { 1 -> "La mitad"; 2 -> "Entre 3"; 3 -> "Entre 4"; else -> "Otra cantidad" } }, { parts = it }, Modifier.padding(top = 6.dp))
            if (parts == 0) AllThisTextField(custom, { custom = it }, "Te debe (€)", Modifier.fillMaxWidth().testTag("medias-cantidad-${m.id}"), number = true)
            // Entre todos no te pueden deber más que el gasto entero (lo comprueba también [markShared]).
            val left = m.cents - shares.sumOf { it.owedCents }
            val tooMuch = owed != null && owed > left
            owed?.let { Soft(if (tooMuch) "Es más de lo que queda por repartir de este gasto (${Format.money(left.coerceAtLeast(0))})." else "Te debe ${Format.money(it)}.",
                Modifier.testTag("medias-debe-${m.id}")) }
            CardSaveButton(form, "Guardar", { if (owed != null && !tooMuch) { store.markShared(m.id, person, owed); person = "" } },
                Modifier.fillMaxWidth().padding(top = 6.dp).testTag("medias-guardar-${m.id}"), enabled = person.isNotBlank() && owed != null && owed > 0 && !tooMuch, icon = AllThisIcons.Handshake)
        }
    }
}
