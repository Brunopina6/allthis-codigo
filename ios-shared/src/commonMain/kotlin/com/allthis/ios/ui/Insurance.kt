package com.allthis.ios.ui

import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.IconBadge
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.Screen
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Format
import com.allthis.ios.data.Insurance
import com.allthis.ios.data.Links
import com.allthis.ios.data.Rec
import com.allthis.ios.data.RecEntry
import com.allthis.ios.data.Store
import com.allthis.ios.data.addInsurancePremium
import com.allthis.ios.data.insurancePremiumToFinance
import com.allthis.ios.data.removeInsurancePremium
import com.allthis.ios.data.setInsuranceDoc
import com.allthis.ios.data.x
import kotlinx.datetime.plus

/**
 * Seguros (9-dic): todas las pólizas con su vencimiento, el último día (orientativo) para decir que no renuevas, cuánto ha subido la
 * prima, «Llamar» a asistencia y la póliza en PDF enlazada desde Documentos. El seguro del coche sale de Garaje (no se escribe dos veces).
 */
@Composable
fun InsuranceScreen(data: AppData, go: (Screen) -> Unit, onBack: () -> Unit) {
    val today = Format.today()
    val active = Insurance.active(data.records)
    val gone = data.records.filter { it.kind == Insurance.KIND && it.done }
    val cars = Insurance.cars(data)
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Seguros", onBack, icon = AllThisIcons.Warranty)
        LazyColumn(Modifier.testTag("seguros-lista"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                AllThisCard(Modifier.fillMaxWidth().testTag("seguros-resumen")) {
                    val n = active.size + cars.size
                    Text(if (n == 0) "Aún no tienes seguros apuntados." else "$n seguro${if (n == 1) "" else "s"} · ${Format.money(Insurance.yearlyTotal(data))} al año",
                        fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
                    Text("Para no renovar un seguro hay que decirlo por escrito, normalmente al menos un mes antes del vencimiento. Las fechas de aquí son orientativas: mira tu póliza.",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    PrimaryButton("Añadir seguro", { go(Screen.RecordEdit(Insurance.KIND, null)) }, Modifier.fillMaxWidth().testTag("anadir-seguro"), icon = AllThisIcons.Add)
                }
            }
            if (active.isEmpty() && cars.isEmpty()) item {
                EmptyState(AllThisIcons.Warranty, "Sin seguros", "Hogar, salud, vida, decesos, móvil, mascota… Con su vencimiento te aviso a tiempo para decidir si lo renuevas.")
            }
            items(active, key = { it.id }) { r -> PolicyCard(r, data, today, go) }
            if (cars.isNotEmpty()) {
                item { Text("Del garaje", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.padding(top = 6.dp)) }
                items(cars, key = { "car-" + it.vehicleId }) { c ->
                    AllThisCard(Modifier.fillMaxWidth().testTag("seguro-coche"), onClick = { go(Screen.Vehicle(c.vehicleId)) }) {
                        Text("Seguro de ${c.vehicle}", style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
                        Text(listOfNotNull(c.company.ifBlank { null }, c.policy.ifBlank { null }?.let { "nº $it" }, c.cents?.let { "${Format.money(it)} al año" }).joinToString(" · ").ifBlank { "Sin compañía ni póliza" },
                            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        Insurance.noticeText(c.expires, today)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.SageDark) }
                        Text("Se cambia en Garaje (ficha del vehículo). Los avisos del vencimiento los da Garaje.", style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkMuted)
                    }
                }
            }
            if (gone.isNotEmpty()) {
                item { Text("Dados de baja", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.padding(top = 6.dp)) }
                items(gone, key = { it.id }) { r ->
                    AllThisCard(Modifier.fillMaxWidth().testTag("seguro-baja"), onClick = { go(Screen.RecordEdit(Insurance.KIND, r.id)) }) {
                        Text(r.title, color = AllThisColors.InkSoft)
                    }
                }
            }
        }
    }
}

@Composable
private fun PolicyCard(r: Rec, data: AppData, today: kotlinx.datetime.LocalDate, go: (Screen) -> Unit) {
    AllThisCard(Modifier.fillMaxWidth().testTag("seguro"), onClick = { go(Screen.RecordEdit(Insurance.KIND, r.id)) }) {
        Text(r.title, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
        Text(listOfNotNull(r.status.ifBlank { null }, Insurance.company(r).ifBlank { null }, Insurance.policy(r).ifBlank { null }?.let { "nº $it" },
            r.x(Insurance.PAY).ifBlank { null }?.let { "pago ${it.lowercase()}" }).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        Insurance.badge(r, today)?.let { BadgePill(it) }
        Insurance.noticeText(r.endDate, today)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.SageDark, modifier = Modifier.testTag("seguro-plazo")) }
        Insurance.premiumText(r)?.let { Text("Prima: $it", style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.testTag("seguro-prima")) }
        Row {
            Insurance.phone(r)?.let { tel -> SubtleButton("Llamar a asistencia", { Links.open("tel:$tel") }, Modifier.testTag("seguro-llamar"), icon = AllThisIcons.Phone) }
            Insurance.docId(r)?.takeIf { id -> data.docs.any { it.id == id } }?.let { id ->
                SubtleButton("Ver póliza", { go(Screen.Documents(id)) }, Modifier.testTag("seguro-ver-poliza"), icon = AllThisIcons.Pdf)
            }
        }
    }
}

/** En la ficha de un seguro: primas de cada año (y pasarlas a Finanzas), «Llamar» y la póliza enlazada de Documentos. */
@Composable
internal fun InsuranceExtras(r: Rec, store: Store, go: (Screen) -> Unit) {
    // Se observa: así «En Finanzas» y la póliza enlazada se ven al momento.
    val data by store.data.collectAsState()
    if (r.id.isBlank() || data.records.none { it.id == r.id }) {
        AllThisCard(Modifier.fillMaxWidth()) { Text("Guarda el seguro para apuntar sus primas y enlazar la póliza.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft) }
        return
    }
    val today = Format.today()
    var amount by rememberField("", false, r.id)
    // Por defecto, el inicio del periodo que acaba en el vencimiento (un año antes); sin vencimiento, hoy.
    var date by rememberField(com.allthis.ios.data.Days.parse(r.endDate)?.plus(-1, kotlinx.datetime.DateTimeUnit.YEAR)?.toString() ?: today.toString(), amount.isBlank(), r.id)
    var msg by rememberField<String?>(null, false, r.id)
    var linking by rememberField(false, false, r.id)
    var query by rememberField("", false, r.id)
    AllThisCard(Modifier.fillMaxWidth().testTag("seguro-primas")) {
        Text("Primas", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
        Insurance.noticeText(r.endDate, today)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.SageDark) }
        val premiums = Insurance.premiums(r)
        if (premiums.isEmpty()) Text("Apunta lo que pagas cada año para ver cuánto sube.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        premiums.reversed().forEach { e ->
            val moved = data.movements.firstOrNull { it.source == Insurance.source(r, e) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${Format.date(e.date)}: ${Format.money(e.cents ?: 0)}", color = AllThisColors.Ink, modifier = Modifier.weight(1f).testTag("prima"))
                when {
                    moved == null -> SubtleButton("A Finanzas", { store.insurancePremiumToFinance(r.id, e); msg = "Apuntado en Finanzas como gasto (no se duplica)." }, Modifier.testTag("prima-finanzas"))
                    // En Finanzas con otro importe (se cambió allí, o es de antes de poner al día las primas corregidas): se puede igualar.
                    moved.cents != e.cents -> SubtleButton("En Finanzas: ${Format.money(moved.cents)}. Poner ${Format.money(e.cents ?: 0)}", {
                        store.insurancePremiumToFinance(r.id, e); msg = "Importe de Finanzas puesto al día."
                    }, Modifier.testTag("prima-finanzas-actualizar"))
                    else -> Text("En Finanzas", style = MaterialTheme.typography.labelSmall, color = AllThisColors.SageDark, modifier = Modifier.testTag("prima-en-finanzas"))
                }
                SubtleButton("Quitar", { store.removeInsurancePremium(r.id, e) }, color = AllThisColors.InkSoft)
            }
        }
        Insurance.rise(r)?.let { (c, p) ->
            Text(if (c > 0) "Ha subido un $p % (${Format.money(c)}) respecto a la anterior." else if (c < 0) "Ha bajado un ${-p} % (${Format.money(-c)})." else "Igual que la anterior.",
                color = if (c > 0) AllThisColors.Danger else AllThisColors.SageDark, modifier = Modifier.testTag("prima-subida"))
        }
        DateField("Desde (inicio del periodo)", date, { date = it ?: today.toString() }, Modifier.testTag("prima-fecha"))
        AllThisTextField(amount, { amount = it }, "Prima del año (€)", Modifier.fillMaxWidth().testTag("prima-importe"), isError = amount.isNotBlank() && Format.parseMoney(amount) == null)
        SubtleButton("Apuntar prima", {
            val c = Format.parseMoney(amount)
            if (c == null || c <= 0) msg = "Escribe el importe de la prima." else { store.addInsurancePremium(r.id, date, c); amount = ""; msg = "Prima apuntada." }
        }, Modifier.testTag("prima-apuntar"), icon = AllThisIcons.Add)
        msg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("seguro-mensaje")) }
    }
    AllThisCard(Modifier.fillMaxWidth().testTag("seguro-poliza")) {
        Text("Póliza en PDF", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
        Insurance.phone(r)?.let { tel -> SubtleButton("Llamar a asistencia ($tel)", { Links.open("tel:$tel") }, Modifier.testTag("seguro-llamar-ficha"), icon = AllThisIcons.Phone) }
        val linked = Insurance.docId(r)?.let { id -> data.docs.firstOrNull { it.id == id } }
        if (linked != null) {
            Text("Enlazada: ${linked.title}", color = AllThisColors.Ink, modifier = Modifier.testTag("poliza-enlazada"))
            FlowRow {
                SubtleButton("Ver", { go(Screen.Documents(linked.id)) }, Modifier.testTag("poliza-ver"), icon = AllThisIcons.Visibility)
                SubtleButton("Quitar", { store.setInsuranceDoc(r.id, null) }, Modifier.testTag("poliza-quitar"))
            }
        } else if (Insurance.docId(r) != null) Text("El documento enlazado ya no está en Documentos (¿se borró o está en la bóveda?).", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        if (!linking) SubtleButton(if (linked == null) "Enlazar desde Documentos" else "Cambiar", { linking = true }, Modifier.testTag("poliza-enlazar"), icon = AllThisIcons.Link)
        else {
            AllThisTextField(query, { query = it }, "Buscar en Documentos", Modifier.fillMaxWidth().testTag("poliza-buscar"), leading = AllThisIcons.Search)
            val list = Insurance.policyCandidates(data.docs, query)
            if (list.isEmpty()) Text("No hay documentos. Guarda la póliza en Documentos (Archivos, Fotos o Escanear) y vuelve.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            list.forEach { doc ->
                SubtleButton("${doc.title} · ${doc.category}", { store.setInsuranceDoc(r.id, doc.id); linking = false; query = "" }, Modifier.testTag("poliza-candidata"))
            }
            SubtleButton("Cancelar", { linking = false })
        }
    }
}

/** Aviso del Inicio de la zona de Documentos (copia de la bóveda, plan del iPhone), como la tarjeta «Toca hacer una copia». */
@Composable
internal fun HomeNotice(tag: String, icon: ImageVector, title: String, text: String, onClick: () -> Unit) {
    AllThisCard(Modifier.fillMaxWidth().testTag(tag), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon, AllThisColors.SageContainer, AllThisColors.SageDeep, size = 40.dp)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
                Text(text, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            }
            Icon(AllThisIcons.Arrow, null, tint = AllThisColors.SageDark)
        }
    }
}
