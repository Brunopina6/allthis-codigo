package com.allthis.ios.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.*
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.*
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime

internal fun remaining(date: String, today: LocalDate): Int =
    (LocalDate.parse(date).toEpochDays() - today.toEpochDays()).toInt()

/** Cápsula de la cuenta atrás: se llena desde el inicio del ciclo hasta el día del acontecimiento (ver [Countdowns.progress]). */
internal fun eventProgress(event: CountdownEvent, today: LocalDate): Float =
    Countdowns.progress(event, LocalDateTime(today, LocalTime(0, 0)))

@Composable
fun ShoppingScreen(products: List<ShoppingItem>, add: (String, String) -> Unit, toggle: (String) -> Unit, delete: (String) -> Unit, back: () -> Unit) {
    var title by remember { mutableStateOf("") }
    var quantity by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Lista de la compra", back)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    AllThisTextField(title, { title = it }, "Producto", Modifier.fillMaxWidth())
                    AllThisTextField(quantity, { quantity = it }, "Cantidad (opcional)", Modifier.fillMaxWidth())
                    PrimaryButton("Añadir", { add(title, quantity); title = ""; quantity = "" }, Modifier.fillMaxWidth(), enabled = title.isNotBlank())
                    Text("Pendientes: ${products.count { !it.done }} · Comprados: ${products.count { it.done }}", color = AllThisColors.InkSoft)
                }
            }
            items(products.sortedBy { it.done }, key = { it.id }) { item ->
                AllThisCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RoundCheck(item.done, item.title) { toggle(item.id) }
                        Column(Modifier.weight(1f)) {
                            Text(item.title, color = AllThisColors.Ink)
                            if (item.quantity.isNotBlank()) Text(item.quantity, color = AllThisColors.InkSoft)
                        }
                        SubtleButton("Borrar", { confirm = item.id })
                    }
                    if (confirm == item.id) FlowRow {
                        SubtleButton("Cancelar", { confirm = null })
                        SubtleButton("Confirmar", { delete(item.id); confirm = null }, color = AllThisColors.Danger)
                    }
                }
            }
        }
    }
}
