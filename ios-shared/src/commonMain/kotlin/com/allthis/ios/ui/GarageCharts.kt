package com.allthis.ios.ui

import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.ThemeState
import com.allthis.ios.Screen
import com.allthis.ios.data.AppData
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.Format
import com.allthis.ios.data.GarageCalc
import com.allthis.ios.data.Rec
import com.allthis.ios.data.Store
import com.allthis.ios.data.Trips
import com.allthis.ios.data.setDrivePrice

private val shortMonths = listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")

/** «2026-03» → «mar»; «2026-03-14» → «14/3». */
internal fun chartLabel(key: String): String = when (key.length) {
    7 -> key.drop(5).toIntOrNull()?.takeIf { it in 1..12 }?.let { shortMonths[it - 1] } ?: key
    10 -> "${key.drop(8).toIntOrNull() ?: ""}/${key.substring(5, 7).toIntOrNull() ?: ""}"
    else -> key
}

private fun x10(v: Long): String = "${v / 10},${v % 10}"

/**
 * Gráfica de barras o de línea dibujada con Canvas (sin librerías). [values] en la unidad que se quiera; [valueText] la escribe.
 * Para VoiceOver y las pruebas, la descripción lleva todos los valores.
 */
@Composable
internal fun SimpleChart(
    title: String,
    labels: List<String>,
    values: List<Long>,
    valueText: (Long) -> String,
    line: Boolean,
    modifier: Modifier = Modifier,
) {
    val accent = ThemeState.current.accent
    val grid = AllThisColors.InkMuted.copy(alpha = 0.35f)
    val ink = AllThisColors.InkSoft
    val measurer = rememberTextMeasurer()
    val style = TextStyle(fontSize = 10.sp, color = ink)
    val max = (values.maxOrNull() ?: 0).coerceAtLeast(1)
    val description = "$title: " + labels.zip(values).joinToString("; ") { (l, v) -> "$l ${valueText(v)}" }
    Column(modifier) {
        Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
        Text("Máximo: ${valueText(values.maxOrNull() ?: 0)}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        Canvas(Modifier.fillMaxWidth().height(150.dp).padding(top = 6.dp).semantics { contentDescription = description }) {
            val labelH = 16.dp.toPx()
            val top = 14.dp.toPx()
            val h = size.height - labelH - top
            val n = values.size.coerceAtLeast(1)
            val slot = size.width / n
            // Líneas de referencia: 0, mitad y máximo.
            listOf(0f, 0.5f, 1f).forEach { f ->
                val y = top + h * (1 - f)
                drawLine(grid, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
            }
            val step = if (n > 8) 2 else 1
            val points = values.mapIndexed { i, v -> Offset(slot * i + slot / 2, top + h * (1 - v.toFloat() / max)) }
            if (line) {
                if (points.size > 1) {
                    val path = Path().apply { moveTo(points[0].x, points[0].y); points.drop(1).forEach { lineTo(it.x, it.y) } }
                    drawPath(path, accent, style = Stroke(width = 2.5.dp.toPx()))
                }
                points.forEach { drawCircle(accent, 3.5.dp.toPx(), it) }
            } else {
                val w = (slot * 0.62f).coerceAtMost(28.dp.toPx())
                values.forEachIndexed { i, v ->
                    val bh = h * v.toFloat() / max
                    if (v > 0) drawRoundRect(accent, Offset(slot * i + (slot - w) / 2, top + h - bh), Size(w, bh), CornerRadius(3.dp.toPx()))
                }
            }
            // Valor del último punto y etiquetas de abajo (una de cada dos si hay muchas).
            values.lastOrNull()?.let { v ->
                val t = measurer.measure(valueText(v), style.copy(color = AllThisColors.Ink, fontWeight = FontWeight.SemiBold))
                val p = points.last()
                drawText(t, topLeft = Offset((p.x - t.size.width / 2).coerceIn(0f, size.width - t.size.width), (p.y - t.size.height - 2).coerceAtLeast(0f)))
            }
            labels.forEachIndexed { i, l ->
                if ((n - 1 - i) % step != 0) return@forEachIndexed
                val t = measurer.measure(l, style.copy(textAlign = TextAlign.Center))
                drawText(t, topLeft = Offset((slot * i + slot / 2 - t.size.width / 2).coerceIn(0f, (size.width - t.size.width).coerceAtLeast(0f)), size.height - labelH + 2))
            }
        }
    }
}

/** Gráficas de un vehículo: consumo (L/100 km) por tramo entre llenos y gasto de combustible de los últimos 12 meses. */
@Composable
internal fun FuelCharts(v: Rec, data: AppData) {
    val refuels = GarageCalc.refuels(data.records, v)
    val unit = if (v.extra["fuel"] == "Eléctrico") "kWh/100 km" else "L/100 km"
    val points = GarageCalc.consumptionPoints(refuels).takeLast(12)
    val spend = GarageCalc.monthlySpend(refuels, Format.today())
    AllThisCard(Modifier.fillMaxWidth().testTag("graficas")) {
        if (points.size >= 2) SimpleChart("Consumo ($unit)", points.map { chartLabel(it.first) }, points.map { it.second }, { "${x10(it)}" }, line = true,
            Modifier.fillMaxWidth().testTag("grafica-consumo"))
        else Text(if (points.size == 1) "Consumo: ${x10(points.single().second)} $unit. Con otro lleno verás cómo cambia." else "Con dos llenados completos (con los km) verás la gráfica de consumo.",
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("grafica-consumo-vacia"))
        if (spend.any { it.second > 0 }) SimpleChart("Gasto en combustible por mes", spend.map { chartLabel(it.first) }, spend.map { it.second }, { Format.money(it) }, line = false,
            Modifier.fillMaxWidth().padding(top = 12.dp).testTag("grafica-gasto"))
        else Text("Sin repostajes con importe en los últimos 12 meses.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 8.dp))
    }
}

/** Resumen de los trayectos del mes: km laborales y personales, coste con el precio por km, por vehículo y CSV. */
@Composable
fun GarageTripsScreen(data: AppData, store: Store, onBack: () -> Unit, go: (Screen) -> Unit) {
    var month by remember { mutableStateOf(Format.today().toString().take(7)) }
    var editingPrice by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    val price = data.drivePriceMilli
    val s = Trips.month(data.records, month, price)
    val list = Trips.ofMonth(data.records, month).reversed()
    val vehicles = data.records.filter { it.kind == "vehicle" }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Resumen de trayectos", onBack, icon = AllThisIcons.Route)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    SubtleButton("‹", { month = Trips.shift(month, -1); msg = null }, Modifier.testTag("mes-anterior"))
                    Text(Trips.monthTitle(month), Modifier.weight(1f).testTag("mes-trayectos"), style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink, textAlign = TextAlign.Center)
                    SubtleButton("›", { month = Trips.shift(month, 1); msg = null }, Modifier.testTag("mes-siguiente"))
                }
            }
            item {
                AllThisCard(Modifier.fillMaxWidth().testTag("resumen-trayectos")) {
                    Row(Modifier.fillMaxWidth()) {
                        TripCell("Laborales", Trips.fmtKm(s.workKm), "${s.workCount} ${if (s.workCount == 1) "trayecto" else "trayectos"}", s.workCostCents, Modifier.weight(1f))
                        TripCell("Personales", Trips.fmtKm(s.personalKm), "${s.personalCount} ${if (s.personalCount == 1) "trayecto" else "trayectos"}", s.personalCostCents, Modifier.weight(1f))
                    }
                    Text("Total ${Trips.fmtKm(s.km)} · ${s.count} ${if (s.count == 1) "trayecto" else "trayectos"}" + (s.costCents?.let { " · ${Format.money(it)}" } ?: ""),
                        style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.padding(top = 10.dp).testTag("total-trayectos"))
                    val minutes = Trips.monthMinutes(data.records, month)
                    if (minutes > 0) Text("Al volante: ${com.allthis.ios.data.CarMath.minutesText(minutes)} (trayectos con hora de salida y llegada)",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("minutos-trayectos"))
                    if (s.withoutKm > 0) Text("${s.withoutKm} ${if (s.withoutKm == 1) "trayecto sin km" else "trayectos sin km"}: complétalos para la declaración.",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger)
                    FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        SubtleButton(price?.let { "Coste: ${Trips.formatPrice(it)}" } ?: "Coste por km", { editingPrice = true }, Modifier.testTag("precio-km"), icon = AllThisIcons.Wallet)
                        SubtleButton("Exportar CSV", {
                            if (s.count == 0) msg = "No hay trayectos en este mes."
                            else { BackupFiles.share("trayectos-$month.csv", Trips.csv(data.records, month, price)); msg = "CSV de ${Trips.monthTitle(month).lowercase()} listo para compartir." }
                        }, Modifier.testTag("exportar-trayectos"), icon = AllThisIcons.Export)
                    }
                    // Revisión del garaje (8-dic): el CSV de Android (salida, llegada, duración, cálculo, cuentakilómetros, detección).
                    SubtleButton("CSV detallado", {
                        if (s.count == 0) msg = "No hay trayectos en este mes."
                        else { BackupFiles.share("trayectos-detalle-$month.csv", Trips.csvDetail(data.records, month, price)); msg = "CSV detallado de ${Trips.monthTitle(month).lowercase()} listo para compartir." }
                    }, Modifier.testTag("exportar-trayectos-detalle"), icon = AllThisIcons.Export)
                    msg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.SageDeep, modifier = Modifier.testTag("mensaje-trayectos")) }
                }
            }
            if (s.byVehicle.isNotEmpty()) item {
                AllThisCard(Modifier.fillMaxWidth().testTag("por-vehiculo")) {
                    Text("Por vehículo", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
                    s.byVehicle.forEach { v ->
                        Column(Modifier.padding(top = 6.dp).testTag("vehiculo-trayectos-${v.vehicle}")) {
                            Row {
                                Text(v.vehicle, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
                                Text(Trips.fmtKm(v.km), color = AllThisColors.Ink, fontWeight = FontWeight.SemiBold)
                            }
                            Text(listOfNotNull("${v.count} ${if (v.count == 1) "trayecto" else "trayectos"}", if (v.workKm > 0) "${Trips.fmtKm(v.workKm)} laborales" else null,
                                v.costCents?.let { "coste ${Format.money(it)}" }, v.fuelCents?.let { "combustible ≈ ${Format.money(it)}" }).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        }
                    }
                    Text("«Combustible ≈» sale del consumo real de los repostajes de ese vehículo; «coste», del precio por km que pongas.",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 6.dp))
                }
            }
            // En el iPhone no hay inicio y fin por Bluetooth: tramos en coche de Movimiento (últimos 7 días).
            item(key = "movimiento") { Column { MotionTripsCard(data, store, go) } }
            // Inicio y fin con CarPlay, Bluetooth o «Conducción» a través de Atajos (10-dic, plan 3.5).
            item(key = "coche-automatico") { SubtleButton("Trayectos automáticos con Atajos ›", { go(Screen.CarAuto) }, Modifier.testTag("trayectos-ir-coche"), icon = AllThisIcons.Car) }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    SubtleButton("Añadir trayecto", { go(Screen.RecordEdit("drive", null)) }, Modifier.testTag("anadir-trayecto"), icon = AllThisIcons.Add)
                    SubtleButton("Todos los trayectos ›", { go(Screen.Records("garage.trips")) })
                }
            }
            if (list.isEmpty()) item { EmptyState(AllThisIcons.Route, "Sin trayectos este mes", "Apúntalos con los km, laborales o personales, y el vehículo.") }
            items(list, key = { it.id }) { r ->
                AllThisCard(Modifier.fillMaxWidth(), onClick = { go(Screen.RecordEdit("drive", r.id)) }) {
                    Text(r.title.ifBlank { "Trayecto" }, color = AllThisColors.Ink)
                    Text(listOfNotNull(r.date?.let(Format::date), r.number?.let(Trips::fmtKm) ?: "sin km", if (Trips.isWork(r)) "Laboral" else "Personal",
                        Trips.vehicleOf(r, vehicles).takeIf { it != Trips.NO_VEHICLE }).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                }
            }
        }
    }
    if (editingPrice) {
        var text by remember { mutableStateOf(price?.let { Trips.formatPrice(it).removeSuffix(" €/km") }.orEmpty()) }
        val parsed = Trips.parsePrice(text)
        AlertDialog(
            onDismissRequest = { editingPrice = false },
            containerColor = AllThisColors.Surface,
            title = { Text("Coste por km", color = AllThisColors.Ink) },
            text = {
                Column {
                    Text("El precio que quieras usar (p. ej. el que te paga la empresa por km). Déjalo vacío para no calcular costes.",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    AllThisTextField(text, { text = it }, "€ por km", Modifier.fillMaxWidth().testTag("precio-km-texto"), number = true, placeholder = "0,26",
                        isError = text.isNotBlank() && parsed == null)
                    if (text.isNotBlank() && parsed == null) Text("Escribe un precio entre 0,001 y 10 €/km (p. ej. 0,26).", style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger)
                }
            },
            confirmButton = {
                TextButton({ store.setDrivePrice(if (text.isBlank()) null else parsed); editingPrice = false }, Modifier.testTag("precio-km-guardar"),
                    enabled = text.isBlank() || parsed != null) { Text("Guardar", color = AllThisColors.Ink) }
            },
            dismissButton = { TextButton({ editingPrice = false }) { Text("Cancelar", color = AllThisColors.Ink) } },
        )
    }
}

@Composable
private fun TripCell(title: String, km: String, count: String, costCents: Long?, modifier: Modifier) {
    Column(modifier) {
        com.allthis.core.designsystem.component.WordText(title, style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkSoft)
        com.allthis.core.designsystem.component.WordText(km, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
        Text(listOfNotNull(count, costCents?.let(Format::money)).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
    }
}
