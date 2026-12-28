package com.allthis.ios.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Format
import com.allthis.ios.data.PayoffPlan

/** Con dos préstamos o más: qué pasa si se paga un extra al mes, empezando por uno o por otro. No guarda nada. */
@Composable
internal fun PayoffCard(data: AppData) {
    val today = Format.today()
    val loans = remember(data.records, today) { PayoffPlan.loans(data.records, today) }
    if (loans.size < 2) return
    var text by rememberField("")
    val extra = Format.parseMoney(text)?.takeIf { it > 0 }
    AllThisCard(Modifier.fillMaxWidth().testTag("plan-deudas")) {
        Text("Pagar antes tus préstamos", style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
        Text("Debes ${Format.money(loans.sumOf { it.balance })} entre ${loans.size}, con ${Format.money(loans.sumOf { it.payment })} de cuotas al mes.", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
        AllThisTextField(text, { text = it }, "Extra al mes (€)", Modifier.fillMaxWidth().padding(top = 8.dp).testTag("plan-extra"), number = true, isError = text.isNotBlank() && extra == null)
        val base = remember(loans) { PayoffPlan.run(loans) }
        if (base == null) { Text("Con las cuotas apuntadas no se termina de pagar. Revisa el interés y el plazo.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger); return@AllThisCard }
        if (extra == null) { Text("Escribe cuánto más podrías pagar cada mes y verás cuánto te ahorras y cuándo terminas. No se guarda ni se paga nada.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted); return@AllThisCard }
        val plans = remember(loans, extra) { PayoffPlan.Order.entries.mapNotNull { o -> PayoffPlan.run(loans, extra, o)?.let { o to it } } }
        // Los dos órdenes pueden dar lo mismo: entonces se dice una vez.
        val same = plans.map { it.second }.distinct().size == 1
        plans.take(if (same) 1 else 2).forEach { (o, r) ->
            Column(Modifier.fillMaxWidth().padding(top = 8.dp).testTag("plan-${o.name}")) {
                Text(if (same) "Las dos formas de ordenarlos coinciden" else o.label, style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, fontWeight = FontWeight.SemiBold)
                val sooner = base.months - r.months; val end = PayoffPlan.endOf(loans, r)?.let { Format.month(it.year, it.month.ordinal + 1).lowercase() }
                Text("Ahorras ${Format.money(base.interest - r.interest)} de intereses" + (if (sooner > 0) " y terminas ${months(sooner)} antes" else "") + (end?.let { ", en $it." } ?: "."), style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink)
                Text("Orden: " + r.ends.joinToString(" → ") { (t, m) -> "$t (${months(m)})" }, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            }
        }
        Text("ESTIMACIÓN. Al terminar un préstamo, su cuota se suma al siguiente. No incluye la comisión que tu banco pueda cobrar por adelantar pagos: pregúntala antes." +
            (if (remember(data.records, today) { PayoffPlan.later(data.records, today) }) " Tampoco los cambios que tienes apuntados para más adelante." else ""),
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 8.dp))
    }
}

private fun months(n: Int) = if (n == 1) "1 mes" else "$n meses"
