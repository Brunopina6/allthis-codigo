package com.allthis.ios.ui

import com.allthis.core.designsystem.component.spokenName
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.text.style.TextDecoration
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
import com.allthis.core.designsystem.theme.ThemeState
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Cook
import com.allthis.ios.data.Format
import com.allthis.ios.data.Norm
import com.allthis.ios.data.Shop
import com.allthis.ios.data.ShoppingItem
import com.allthis.ios.data.Store
import com.allthis.ios.data.Supplies
import com.allthis.ios.data.addShop
import com.allthis.ios.data.addShopMany
import com.allthis.ios.data.clearBought
import com.allthis.ios.data.setCycleReminder
import com.allthis.ios.data.setShopAisle
import com.allthis.ios.data.toggleShop
import com.allthis.ios.data.toggleShopFav
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.ShopShare
import com.allthis.ios.data.ShopText
import com.allthis.ios.data.addShopText
import com.allthis.ios.data.setShopQuantity

/** Lista de la compra por pasillos, con cantidades, favoritos y sugerencias del historial. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShoppingListScreen(data: AppData, store: Store, onBack: () -> Unit, onDelete: (String) -> Unit) {
    var title by rememberField("")
    var quantity by rememberField("")
    var aisle by rememberField<String?>(null)
    var moving by rememberField<String?>(null)
    var newQuantity by rememberField(data.shopping.firstOrNull { it.id == moving }?.quantity.orEmpty(), true, moving)
    var confirmClear by remember { mutableStateOf(false) }
    val pending = data.shopping.filter { !it.done }
    val bought = data.shopping.filter { it.done }.sortedByDescending { it.doneAt ?: 0 }
    var message by rememberField<String?>(null)
    val parsed = ShopText.parseMany(title)
    val guess = Shop.aisle(parsed.singleOrNull()?.name ?: title, data.shopHistory)
    val suggestions = Shop.suggest(title, data)
    // Como en Android: varios separados por comas o «y», la cantidad dentro del texto y sin duplicar lo que ya está pendiente.
    fun add(t: String) {
        if (t.isBlank()) return
        val before = data.shopping.count { !it.done }
        val n = store.addShopText(t, quantity, aisle)
        val many = ShopText.parseMany(t).size
        message = if (n == 0 && before > 0) "Ya estaba en la lista" + (if (quantity.isNotBlank() || ShopText.parseMany(t).any { it.quantity.isNotBlank() }) ": cantidad actualizada." else ".")
            else if (many > 1) "Añadidos $n de $many (los que ya estaban no se repiten)." else null
        title = ""; quantity = ""; aisle = null
    }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Lista de la compra", onBack, icon = AllThisIcons.Cart) {
            // Compartir la lista (Mensajes, WhatsApp, Notas…) con la hoja de iOS: solo lo pendiente, por pasillos.
            if (pending.isNotEmpty()) IconButton({ BackupFiles.shareText(ShopShare.text(data)) }, Modifier.testTag("compra-compartir")) {
                Icon(AllThisIcons.Share, "Compartir la lista", tint = AllThisColors.SageDark)
            }
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    AllThisTextField(title, { title = it }, "Producto", Modifier.fillMaxWidth().testTag("compra-producto"),
                        supporting = "Varios a la vez: «leche x2, pan y 2 kg de tomates». Lo que ya está pendiente no se repite.")
                    AllThisTextField(quantity, { quantity = it }, "Cantidad (opcional)", Modifier.fillMaxWidth().testTag("compra-cantidad"))
                    if (parsed.size == 1) {
                        Text("Pasillo", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        ChoiceChips(Shop.aisles, aisle ?: guess, { it }, { aisle = it })
                    }
                    PrimaryButton("Añadir", { add(title) }, Modifier.fillMaxWidth().testTag("compra-anadir"), enabled = title.isNotBlank(), icon = AllThisIcons.Add)
                    if (suggestions.isNotEmpty()) {
                        Text(if (title.isBlank()) "Sueles comprar" else "Sugerencias", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) { suggestions.forEach { s -> SubtleButton("+ $s", { add(s) }) } }
                    }
                    Text("Pendientes: ${pending.size} · Comprados: ${bought.size}", color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 4.dp))
                    message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.SageDeep, modifier = Modifier.testTag("compra-mensaje")) }
                }
            }
            item(key = "estimacion") { ShopEstimateCard(data) }
            item(key = "quiza") { ShopSuggestCard(data, store) }
            if (data.shopping.isEmpty()) item { EmptyState(AllThisIcons.Cart, "La lista está vacía", "Escribe arriba o toca una sugerencia. Al salir de casa puedo recordártela (en Lugares).") }
            Shop.aisles.forEach { a ->
                val inAisle = pending.filter { Shop.aisleOf(it, data.shopHistory) == a }
                if (inAisle.isNotEmpty()) {
                    item(key = "pasillo-$a") { Text("$a · ${inAisle.size}", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 4.dp)) }
                    items(inAisle, key = { it.id }) { item -> ShopRow(item, data, store, moving == item.id, newQuantity, { newQuantity = it }, { moving = if (moving == item.id) null else item.id }, onDelete) }
                }
            }
            if (bought.isNotEmpty()) {
                item(key = "comprados") {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                        Text("Comprados (${bought.size})", style = MaterialTheme.typography.titleSmall, color = AllThisColors.InkSoft, modifier = Modifier.weight(1f))
                        SubtleButton("Quitar comprados", { confirmClear = true }, Modifier.testTag("quitar-comprados"))
                    }
                }
                items(bought, key = { it.id }) { item -> ShopRow(item, data, store, false, "", {}, {}, onDelete) }
            }
            if (pending.isNotEmpty()) item(key = "desde-tique") { ShopReceiptButton(data, store) { message = it } }
        }
    }
    if (confirmClear) androidx.compose.material3.AlertDialog(
        onDismissRequest = { confirmClear = false }, containerColor = AllThisColors.Surface,
        text = { Text(if (bought.size == 1) "¿Quitar de la lista el producto comprado? Seguirá en el historial para sugerirlo y podrás recuperarlo en «Eliminados recientemente» (Ajustes)."
            else "¿Quitar de la lista los ${bought.size} productos comprados? Seguirán en el historial para sugerirlos y podrás recuperarlos en «Eliminados recientemente» (Ajustes).", color = AllThisColors.Ink) },
        confirmButton = { androidx.compose.material3.TextButton({ store.clearBought(); confirmClear = false }) { Text("Quitar", color = AllThisColors.Danger) } },
        dismissButton = { androidx.compose.material3.TextButton({ confirmClear = false }) { Text("Cancelar", color = AllThisColors.Ink) } },
    )
}

@Composable
private fun ShopRow(item: ShoppingItem, data: AppData, store: Store, moving: Boolean, qty: String, onQty: (String) -> Unit, onMove: () -> Unit, onDelete: (String) -> Unit) {
    val fav = data.shopFavs.any { Norm.text(it) == Norm.text(item.title) }
    AllThisCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp), onClick = onMove) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RoundCheck(item.done, item.title) { store.toggleShop(item.id) }
            Column(Modifier.weight(1f)) {
                Text(item.title, color = if (item.done) AllThisColors.InkMuted else AllThisColors.Ink, textDecoration = if (item.done) TextDecoration.LineThrough else null)
                val sub = listOf(item.quantity, item.note, if (item.isDemo) "Ejemplo" else "").filter { it.isNotBlank() }.joinToString(" · ")
                if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            }
            IconButton({ store.toggleShopFav(item.title) }) {
                Icon(if (fav) AllThisIcons.StarFilled else AllThisIcons.Star, if (fav) "Quitar de favoritos: ${item.title}" else "Favorito: ${item.title}",
                    tint = if (fav) ThemeState.current.accent else AllThisColors.InkMuted, modifier = Modifier.size(20.dp))
            }
            IconButton({ onDelete(item.id) }) { Icon(AllThisIcons.Delete, "Borrar ${item.title}", tint = AllThisColors.InkMuted, modifier = Modifier.size(20.dp)) }
        }
        if (moving) {
            // Tocar el producto: cambiar la cantidad o el pasillo.
            Row(verticalAlignment = Alignment.CenterVertically) {
                AllThisTextField(qty, onQty, "Cantidad", Modifier.weight(1f).testTag("compra-editar-cantidad"))
                SubtleButton("Guardar", { store.setShopQuantity(item.id, qty); onMove() }, Modifier.testTag("compra-guardar-cantidad"))
            }
            ChoiceChips(Shop.aisles, Shop.aisleOf(item, data.shopHistory), { it }, { store.setShopAisle(item.id, it); onMove() })
        }
    }
}

/** Tarjetas encima de algunas listas de registros (despensa, recetas, menú, suministros). */
@Composable
fun RecHeader(kind: String, data: AppData, store: Store) {
    when (kind) {
        "pantry", "recipe" -> CookCard(data, store)
        "meal" -> MenuCard(data, store)
        "supply" -> SupplyCard(data)
        "parking" -> ParkingPanel(data, store)
        "period" -> CycleReminderCard(data, store)
        "order" -> OrdersHeader(data)
        else -> {}
    }
}

/** Aviso del próximo periodo (apagado por defecto). Si no se pide, el aviso no dice de qué es. */
@Composable
private fun CycleReminderCard(data: AppData, store: Store) {
    AllThisCard(Modifier.fillMaxWidth().testTag("ciclo-aviso")) {
        Text("Aviso", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Avisarme el día antes de la próxima regla estimada", color = AllThisColors.Ink, modifier = Modifier.weight(1f))
            androidx.compose.material3.Switch(data.cycleReminder, { store.setCycleReminder(it, data.cycleReminderSay) }, modifier = Modifier.testTag("ciclo-aviso-on").spokenName("Avisarme el día antes de la próxima regla estimada"))
        }
        if (data.cycleReminder) Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Decir de qué es el aviso", color = AllThisColors.Ink, modifier = Modifier.weight(1f))
            androidx.compose.material3.Switch(data.cycleReminderSay, { store.setCycleReminder(true, it) }, modifier = Modifier.testTag("ciclo-aviso-decir").spokenName("Decir de qué es el aviso"))
        }
        Text(if (data.cycleReminder && data.cycleReminderSay) "El aviso dirá «Tu periodo podría empezar mañana»." else "El aviso solo dirá «Recordatorio de AllThis».",
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
        if (data.cycleReminder) RemindersOffNote(data, store)
    }
}

@Composable
private fun CookCard(data: AppData, store: Store) {
    val matches = Cook.matches(data.records)
    if (matches.isEmpty()) return
    var msg by remember { mutableStateOf<String?>(null) }
    AllThisCard(Modifier.fillMaxWidth().testTag("que-cocinar")) {
        Text("¿Qué puedo cocinar?", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
        Text("Con lo que tienes en la despensa (lo gastado no cuenta).", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        matches.take(6).forEach { m ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp).testTag("cocinar-${m.recipe.title}")) {
                Column(Modifier.weight(1f)) {
                    // Como Android: porcentaje y «Tienes N de M» (revisión 9-dic).
                    Text("${m.recipe.title} · ${m.percent} %", color = AllThisColors.Ink)
                    Text(if (m.missing.isEmpty()) "Tienes todo" else "Tienes ${m.have.size} de ${m.total} · Falta: ${m.missing.joinToString(", ")}",
                        style = MaterialTheme.typography.bodySmall, color = if (m.missing.isEmpty()) AllThisColors.SageDeep else AllThisColors.InkSoft)
                }
                if (m.missing.isNotEmpty()) SubtleButton("A la compra", { msg = addedText(store.addShopMany(m.missing)) }, Modifier.testTag("cocinar-compra-${m.recipe.title}"))
            }
        }
        msg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.SageDeep, modifier = Modifier.testTag("cocinar-mensaje")) }
    }
}

@Composable
private fun MenuCard(data: AppData, store: Store) {
    val today = Format.today()
    val missing = Cook.missingForMenu(data, today)
    var msg by remember { mutableStateOf<String?>(null) }
    AllThisCard(Modifier.fillMaxWidth().testTag("menu-compra")) {
        Text("Compra para el menú de esta semana", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
        Text(if (missing.isEmpty()) "No falta nada (o los platos no tienen receta con el mismo nombre)." else "Falta: ${missing.joinToString(", ")}",
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        if (missing.isNotEmpty()) PrimaryButton("Copiar ${missing.size} a la lista de la compra", { msg = addedText(store.addShopMany(missing)) },
            Modifier.fillMaxWidth().testTag("menu-copiar"))
        msg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.SageDeep, modifier = Modifier.testTag("menu-mensaje")) }
    }
}

/** Mensaje tras pasar ingredientes a la lista: dice también cuando no hacía falta añadir nada (revisión 9-dic). */
internal fun addedText(n: Int): String = when (n) {
    0 -> "Ya estaba todo en la lista de la compra."
    1 -> "Añadido 1 a la lista de la compra."
    else -> "Añadidos $n a la lista de la compra."
}

@Composable
private fun SupplyCard(data: AppData) {
    val f = Supplies.forecast(data.records)
    if (f.isEmpty()) return
    AllThisCard(Modifier.fillMaxWidth().testTag("prevision")) {
        Text("Previsión", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
        f.forEach { x ->
            val unit = com.allthis.ios.data.SupplyKinds.unit(x.type)
            Text("${x.type}: ${fmt1(x.perDay)} $unit al día · ${fmt1(x.monthlyUnits)} $unit al mes" + (x.monthlyCents?.let { " · unos ${Format.money(it)} al mes" } ?: ""),
                style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink)
        }
        Text("Media de los tramos entre lecturas; el tramo en que se cambió el contador no cuenta. Con precio por unidad y cuota fija se estima el coste.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
    }
}

private fun fmt1(d: Double): String { val x = kotlin.math.round(d * 10).toLong(); return "${x / 10},${x % 10}" }
