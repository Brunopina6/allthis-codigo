package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.AppData
import com.allthis.ios.data.DeadlineState
import com.allthis.ios.data.Format
import com.allthis.ios.data.Links
import com.allthis.ios.data.OrderDeadline
import com.allthis.ios.data.Orders
import com.allthis.ios.data.Rec
import com.allthis.ios.data.ShopEstimate
import com.allthis.ios.data.ShopReceipt
import com.allthis.ios.data.ShopSuggest
import com.allthis.ios.data.Store
import com.allthis.ios.data.Warranties
import com.allthis.ios.data.addShopText
import com.allthis.ios.data.markOrderDelivered
import com.allthis.ios.data.markShopBought
import com.allthis.ios.data.x

// Revisión de Compras y Pedidos frente a Android (8-dic-2026, docs/IOS_SHOPPING_REVIEW.md).



@Composable
private fun CardTitle(t: String) = Text(t, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)

/** «Coste estimado» con tus últimos precios y la tienda donde saldría más barata (`ShoppingScreen` de Android). */
@Composable
fun ShopEstimateCard(data: AppData) {
    val e = ShopEstimate.of(data)
    if (e.pricedItems == 0) return
    AllThisCard(Modifier.fillMaxWidth().testTag("compra-estimacion")) {
        CardTitle("Coste estimado")
        Text("≈ ${Format.money(e.totalCents)}", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
        Text("Con tus últimos precios de ${e.pricedItems} ${if (e.pricedItems == 1) "producto" else "productos"}" + if (e.unpricedItems > 0) " · ${e.unpricedItems} sin precio conocido" else "",
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        if (e.bestStore != null && e.byStore.size > 1) Text("Más barato en ${e.bestStore}: ${Format.money(e.bestStoreCents ?: 0)}", color = AllThisColors.SageDeep)
        Text("Precios de los tiques que has guardado; pueden haber cambiado.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
    }
}

/** «Quizá necesites»: lo que compras cada cierto tiempo y ya toca. Solo sugiere; añadirlo es tocarlo. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShopSuggestCard(data: AppData, store: Store) {
    val s = ShopSuggest.forList(data, Format.today())
    if (s.isEmpty()) return
    AllThisCard(Modifier.fillMaxWidth().testTag("quiza-necesites")) {
        CardTitle("Quizá necesites")
        Text("Según cada cuánto lo compras. Solo es una sugerencia.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            s.forEach { x -> SubtleButton("+ ${x.name} · cada ${x.everyDays} d", { store.addShopText(x.name) }) }
        }
    }
}

/** «Marcar desde mi último tique»: propone los pendientes que aparecen en el tique; se marca solo lo que se confirma. */
@Composable
fun ShopReceiptButton(data: AppData, store: Store, onMessage: (String) -> Unit) {
    var match by remember { mutableStateOf<ShopReceipt.Match?>(null) }
    SubtleButton("Marcar desde mi último tique", {
        val m = ShopReceipt.lastReceipt(data)
        when {
            m == null -> onMessage("Aún no has guardado ningún tique con productos en Finanzas.")
            m.items.isEmpty() -> onMessage("Ningún producto pendiente aparece en el tique de ${m.store}.")
            else -> match = m
        }
    }, Modifier.testTag("marcar-desde-tique"))
    match?.let { m ->
        var chosen by remember(m) { mutableStateOf(m.items.map { it.id }.toSet()) }
        AlertDialog(
            onDismissRequest = { match = null }, containerColor = AllThisColors.Surface,
            title = { Text("Tique de ${m.store} (${Format.date(m.date)})", color = AllThisColors.Ink) },
            text = {
                Column {
                    Text("Estos productos pendientes aparecen en el tique. ¿Los marco como comprados?", color = AllThisColors.Ink)
                    m.items.forEach { i ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(i.id in chosen, { c -> chosen = if (c) chosen + i.id else chosen - i.id }, modifier = Modifier.testTag("tique-${i.title}"))
                            Text(i.title, color = AllThisColors.Ink)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton({ val n = store.markShopBought(chosen); match = null; onMessage("$n marcado${if (n == 1) "" else "s"} como comprado${if (n == 1) "" else "s"}.") },
                    enabled = chosen.isNotEmpty(), modifier = Modifier.testTag("tique-marcar")) { Text("Marcar", color = AllThisColors.SageDeep) }
            },
            dismissButton = { TextButton({ match = null }) { Text("Cancelar", color = AllThisColors.Ink) } },
        )
    }
}

/** Encima de la lista de pedidos: garantías de pedidos e inventario (la pestaña «Garantías» de Android) y la nota del seguimiento manual. */
@Composable
fun OrdersHeader(data: AppData) {
    val today = Format.today()
    val ws = Warranties.list(data, today)
    if (ws.isNotEmpty()) AllThisCard(Modifier.fillMaxWidth().testTag("garantias")) {
        CardTitle("Garantías")
        ws.take(12).forEach { w ->
            Column(Modifier.padding(top = 6.dp)) {
                Text(w.title, color = AllThisColors.Ink)
                Text(listOf(w.store, w.source, "hasta el ${Format.date(w.deadline.date.toString())}", OrderDeadline.describe(w.deadline)).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = when (w.deadline.state) { DeadlineState.OK -> AllThisColors.SageDeep; DeadlineState.EXPIRED -> AllThisColors.InkMuted; else -> AllThisColors.Danger })
            }
        }
        if (ws.size > 12) Text("Y ${ws.size - 12} más.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
        Text("De tus pedidos y de los objetos del inventario con fecha de compra y meses de garantía (vigentes o vencidas hace menos de 90 días).",
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
    }
    Text(Orders.NOTE, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.testTag("pedidos-nota"))
}

/** En la ficha de un pedido: «Recibido» (empieza el plazo de devolución), abrir el seguimiento y la factura enlazada. */
@Composable
fun OrderExtras(r: Rec, store: Store) {
    val today = Format.today()
    val url = Orders.trackingUrl(r)
    val canDeliver = Orders.open(r.status) && r.status != Orders.RETURN_REQUESTED
    val ret = Orders.returnDeadline(r, today)
    val doc = r.x("doc").ifBlank { null }?.let { id -> store.data.value.docs.firstOrNull { it.id == id } }
    if (!canDeliver && url == null && ret == null && doc == null) return
    AllThisCard(Modifier.fillMaxWidth().testTag("pedido-acciones")) {
        CardTitle("Pedido")
        ret?.let { Text("Devolución: ${OrderDeadline.describe(it)} (hasta el ${Format.date(it.date.toString())}).", color = if (it.state == DeadlineState.OK) AllThisColors.SageDeep else AllThisColors.Danger) }
        val hidden = closedNode(store.data.value, "files.documents")
        doc?.let { Text(if (hidden) "Factura o documento: en Documentos, protegido" else "Factura o documento: ${it.title}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft) }
        if (canDeliver) PrimaryButton("Recibido hoy", { store.markOrderDelivered(r.id) }, Modifier.fillMaxWidth().testTag("pedido-recibido"))
        if (url != null) SubtleButton("Abrir el seguimiento", { Links.open(url) }, Modifier.testTag("pedido-seguimiento"))
    }
}
