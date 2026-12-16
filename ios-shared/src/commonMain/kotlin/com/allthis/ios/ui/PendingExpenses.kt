package com.allthis.ios.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.AppData
import com.allthis.ios.data.CaptureSource
import com.allthis.ios.data.Format
import com.allthis.ios.data.PendingExpense
import com.allthis.ios.data.Store
import com.allthis.ios.data.Time
import com.allthis.ios.data.completePendingExpense
import com.allthis.ios.data.dismissPendingExpense

/** Captura automática › «Gastos sin importe»: los que llegaron de la acción de Atajos sin decir cuánto. Sin ninguno, no sale nada. */
@Composable
fun PendingExpensesCard(data: AppData, store: Store, onMessage: (String) -> Unit) {
    val list = data.pendingExpenses.filter { !it.isDemo }.sortedByDescending { it.at }
    var dismiss by remember { mutableStateOf<PendingExpense?>(null) }
    if (list.isNotEmpty()) AllThisCard(Modifier.fillMaxWidth().testTag("captura-sin-importe")) {
        Text("Gastos sin importe (${list.size})", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
        Text("Llegaron de Atajos sin decir cuánto. No cuentan en Finanzas hasta que escribas el importe.",
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        list.take(20).forEach { p ->
            var amount by remember(p.id) { mutableStateOf("") }
            Column(Modifier.padding(top = 10.dp).testTag("sin-importe-${p.id}")) {
                Text(p.label.take(80), color = AllThisColors.Ink, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                Text("${Format.date(p.date ?: Format.dayOf(p.at))} ${Time.hhmm(p.at)} · ${CaptureSource.label(p.source)}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                AllThisTextField(amount, { amount = it.take(20) }, "Importe", Modifier.testTag("sin-importe-campo-${p.id}"))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SubtleButton("Añadir", { onMessage(store.completePendingExpense(p.id, amount).second) }, Modifier.testTag("sin-importe-anadir-${p.id}"), icon = AllThisIcons.Check)
                    SubtleButton("Quitar", { dismiss = p }, Modifier.testTag("sin-importe-quitar-${p.id}"), color = AllThisColors.Danger, icon = AllThisIcons.Delete)
                }
            }
        }
        if (list.size > 20) Text("Y ${list.size - 20} más.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
    }
    dismiss?.let { p ->
        ConfirmDelete("¿Quitar «${p.label.take(60)}» de los gastos sin importe? No se apuntará en Finanzas.",
            { store.dismissPendingExpense(p.id); dismiss = null; onMessage("Quitado. No se ha apuntado en Finanzas.") }, { dismiss = null })
    }
}
