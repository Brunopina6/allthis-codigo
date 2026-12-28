package com.allthis.ios.ui
import com.allthis.core.designsystem.component.WordText
import kotlinx.datetime.plus

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.ThemeState
import com.allthis.ios.data.AppData
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.BankCsv
import com.allthis.ios.data.BudgetState
import com.allthis.ios.data.Budgets
import com.allthis.ios.data.Categories
import com.allthis.ios.data.CsvPreview
import com.allthis.ios.data.Debts
import com.allthis.ios.data.FinStats
import com.allthis.ios.data.Format
import com.allthis.ios.data.LoanCalc
import com.allthis.ios.data.Merchant
import com.allthis.ios.data.Rec
import com.allthis.ios.data.RecEntry
import com.allthis.ios.data.Split
import com.allthis.ios.data.SplitExpense
import com.allthis.ios.data.SplitGroup
import com.allthis.ios.data.Store
import com.allthis.ios.data.Subs
import com.allthis.ios.data.addDebtPayment
import com.allthis.ios.data.expenseCategories
import com.allthis.ios.data.incomeCategories
import com.allthis.ios.data.addMerchantRule
import com.allthis.ios.data.addRecEntry
import com.allthis.ios.data.addSplitExpense
import com.allthis.ios.data.changeSubPrice
import com.allthis.ios.data.deleteMerchantRule
import com.allthis.ios.data.deleteSplitExpense
import com.allthis.ios.data.deleteSplitGroup
import com.allthis.ios.data.importCsv
import com.allthis.ios.data.saveCsvBalance
import com.allthis.ios.data.movementFor
import com.allthis.ios.data.recToFinance
import com.allthis.ios.data.orderToFinance
import com.allthis.ios.data.registerSubCharge
import com.allthis.ios.data.setSubPaused
import com.allthis.ios.data.removeRecEntry
import com.allthis.ios.data.saveSplitGroup

/** Colores de las porciones del gráfico: los pasteles del tema, en orden. */
@Composable
internal fun chartColors(): List<Color> = listOf(AllThisColors.Sage, AllThisColors.Blue, AllThisColors.Peach, AllThisColors.Lavender, AllThisColors.Pink,
    AllThisColors.Teal, AllThisColors.Yellow, AllThisColors.SageDeep, AllThisColors.InkSoft)

/** Barra en forma de cápsula: [fraction] de 0 a 1 (se recorta), en [color]. */
@Composable
fun Capsule(fraction: Float, color: Color, modifier: Modifier = Modifier, label: String = "") {
    Box(modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(50)).background(AllThisColors.SurfaceSubtle).semantics { contentDescription = label }) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().clip(RoundedCornerShape(50)).background(color))
    }
}

@Composable
private fun budgetColor(s: BudgetState): Color = when {
    s.percent >= 100 -> AllThisColors.Danger
    s.percent >= 80 -> AllThisColors.Peach
    s.percent >= 50 -> AllThisColors.Yellow
    else -> ThemeState.current.accent
}

/** Presupuestos del mes en Finanzas, con su cápsula. */
@Composable
fun BudgetCards(data: AppData, year: Int, month: Int, onManage: () -> Unit) {
    val states = Budgets.states(data.records, data.movements, year, month, Format.today())
    AllThisCard(Modifier.fillMaxWidth().testTag("presupuestos")) {
        BesideOrBelow({ m -> WordText("Presupuestos", m, MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), AllThisColors.Ink) }) {
            SubtleButton(if (states.isEmpty()) "Poner límites ›" else "Cambiar ›", onManage)
        }
        if (states.isEmpty()) Text("Pon un límite al mes por categoría y AllThis te avisa al 50, 80 y 100 %.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        states.forEach { s ->
            Spacer(Modifier.height(8.dp))
            BesideOrBelow({ m -> WordText(s.category, m, MaterialTheme.typography.bodyMedium, AllThisColors.Ink) }) {
                Text("${Format.money(s.spentCents)} de ${Format.money(s.limitCents.coerceAtLeast(0))}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            }
            Capsule(s.fraction, budgetColor(s), Modifier.padding(top = 4.dp), "${s.category}: ${s.percent} %")
            s.carryCents?.takeIf { it != 0L }?.let { c ->
                Text(if (c > 0) "Incluye ${Format.money(c)} que sobraron antes" else "Con ${Format.money(-c)} menos: se gastaron de más antes", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 4.dp).testTag("sobre-${s.category}"))
            }
            Text(if (s.limitCents <= 0) "El sobre está vacío: faltan ${Format.money(-s.leftCents)}" else if (s.leftCents >= 0) "${s.percent} % · quedan ${Format.money(s.leftCents)}" else "${s.percent} % · te has pasado ${Format.money(-s.leftCents)}",
                style = MaterialTheme.typography.bodySmall, color = if (s.leftCents < 0) AllThisColors.Danger else AllThisColors.InkSoft)
        }
    }
}

/**
 * Gastos que entran solos en el iPhone (0.14): la captura automática con Apple Pay y Atajos, y el extracto CSV para lo demás.
 * Antes decía que en iPhone no era posible, y no era verdad: la captura automática ya existía.
 */
@Composable
fun BankInfoCard(onCsv: () -> Unit, onCapture: () -> Unit) {
    AllThisCard(Modifier.fillMaxWidth()) {
        Text("Gastos que entran solos", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
        Text("Si configuras la captura automática, los pagos con Apple Pay en tienda (acercando el iPhone) llegan a AllThis por un atajo y se apuntan sin duplicados. " +
            "Los pagos online y los avisos del banco también pueden llegar, pero con menos fiabilidad. " +
            "Para recibos, transferencias o tarjetas que no están en Wallet, importa el extracto en CSV de tu banco (sin duplicar lo ya importado) o apunta el gasto arriba.",
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 4.dp))
        SubtleButton("Captura automática de gastos ›", onCapture, Modifier.testTag("ir-captura"))
        SubtleButton("Importar extracto CSV ›", onCsv, Modifier.testTag("ir-csv"))
    }
}

// ---------------------------------------------------------------- Estadísticas

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FinanceStatsScreen(data: AppData, onBack: () -> Unit) {
    val today = Format.today()
    var byYear by rememberField(false)
    var year by rememberField(today.year)
    var month by rememberField(today.month.ordinal + 1)
    var income by rememberField(false)
    val period = FinStats.inPeriod(data.movements, year, if (byYear) null else month)
    val slices = FinStats.byCategory(period, income)
    val total = slices.sumOf { it.second }
    // Como Android: devoluciones restan del gasto; transferencias, anulados y duplicados no cuentan.
    val from = kotlinx.datetime.LocalDate(year, if (byYear) 1 else month, 1)
    val to = if (byYear) kotlinx.datetime.LocalDate(year, 12, 31) else from.plus(1, kotlinx.datetime.DateTimeUnit.MONTH).plus(-1, kotlinx.datetime.DateTimeUnit.DAY)
    val totals = com.allthis.ios.data.FinMath.totals(data.movements, from, to)
    val inSum = totals.income
    val outSum = totals.netExpenses
    val merchants = if (income) emptyList() else com.allthis.ios.data.FinMath.byMerchant(data.movements, from, to)
    val summary = com.allthis.ios.data.FinMath.summary(data.movements, today)
    val forecast = com.allthis.ios.data.FinMath.annualForecast(data.movements, today)
    val colors = chartColors()
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Estadísticas", onBack, icon = AllThisIcons.Stats)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    ChoiceChips(listOf(false, true), byYear, { if (it) "Año" else "Mes" }, { byYear = it })
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                        MonthArrow(false, if (byYear) "Año anterior" else "Mes anterior") { if (byYear) year-- else if (month == 1) { month = 12; year-- } else month-- }
                        WordText(if (byYear) "$year" else Format.month(year, month), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = AllThisColors.Ink, modifier = Modifier.weight(1f).testTag("periodo"))
                        MonthArrow(true, if (byYear) "Año siguiente" else "Mes siguiente") { if (byYear) year++ else if (month == 12) { month = 1; year++ } else month++ }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                        Pill("Ingresos ${Format.money(inSum)}", container = AllThisColors.SageContainer, content = AllThisColors.SageDeep)
                        Pill("Gastos ${Format.money(outSum)}", container = AllThisColors.PeachContainer, content = AllThisColors.Ink)
                        Pill("Ahorro ${Format.money(inSum - outSum)}", container = AllThisColors.SurfaceSubtle, content = if (inSum >= outSum) AllThisColors.SageDeep else AllThisColors.Danger)
                    }
                    if (totals.refunds > 0) Text("Incluye ${Format.money(totals.refunds)} de devoluciones, restadas del gasto.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 6.dp))
                }
            }
            // Resumen del mes frente a los mismos días del mes anterior y previsión anual (estimada), como Android.
            if (summary.isNotEmpty() || forecast != null) item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Text("Cómo vas", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
                    summary.forEach { Text(it, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.padding(top = 6.dp)) }
                    forecast?.let {
                        Text("Previsión de gasto en un año: ${Format.money(it)} (ESTIMACIÓN con el gasto medio de los últimos 90 días).",
                            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    ChoiceChips(listOf(false, true), income, { if (it) "Ingresos" else "Gastos" }, { income = it })
                    if (slices.isEmpty()) Text("No hay ${if (income) "ingresos" else "gastos"} en este periodo.", color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 8.dp))
                    else {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 12.dp)) {
                            Donut(slices.map { it.second }, colors, Modifier.size(140.dp))
                            Spacer(Modifier.width(16.dp))
                            Column {
                                Text("Total", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                                WordText(Format.money(total), style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink, modifier = Modifier.testTag("total-categorias"))
                                // Los movimientos del gráfico (gastos o ingresos que cuentan), no todos los del mes.
                                if (!byYear) {
                                    val n = com.allthis.ios.data.FinStats.countIn(period, income)
                                    WordText("$n movimiento${if (n == 1) "" else "s"}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("num-movimientos"))
                                }
                            }
                        }
                        slices.forEachIndexed { i, (cat, c) ->
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                                Box(Modifier.size(12.dp).clip(CircleShape).background(colors[i % colors.size]))
                                WordText(cat, color = AllThisColors.Ink, modifier = Modifier.weight(1f).padding(start = 8.dp))
                                Text("${Format.money(c)} · ${FinStats.percent(c, total)} %", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                            }
                        }
                    }
                }
            }
            if (merchants.isNotEmpty()) item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Text("Dónde más gastas", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
                    merchants.forEach { s ->
                        Row(Modifier.padding(top = 6.dp)) {
                            Text(s.key, color = AllThisColors.Ink, modifier = Modifier.weight(1f), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            Text("${Format.money(s.cents)} · ${s.count} ${if (s.count == 1) "vez" else "veces"}", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                        }
                    }
                }
            }
            // Gasto de cada día del mes (Android `FinanceStats.daily`), solo en la vista por mes.
            if (!byYear) item {
                val days = com.allthis.ios.data.FinMath.daily(data.movements, year, month)
                val withSpend = days.count { it.second > 0 }
                AllThisCard(Modifier.fillMaxWidth().testTag("gasto-diario")) {
                    Text("Gasto por día", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
                    if (withSpend == 0) Text("No hay gastos este mes.", color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 6.dp))
                    else {
                        DailyBars(days.map { it.second }, AllThisColors.Peach, Modifier.fillMaxWidth().height(110.dp).padding(top = 10.dp))
                        Row(Modifier.fillMaxWidth()) {
                            Text("1", style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkMuted, modifier = Modifier.weight(1f))
                            Text("${days.size}", style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkMuted)
                        }
                        val top = days.maxBy { it.second }
                        Text("Día con más gasto: ${Format.date(top.first.toString())} (${Format.money(top.second)}). Días con gasto: $withSpend.",
                            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 6.dp).testTag("gasto-diario-resumen"))
                    }
                }
            }
            item {
                val months = FinStats.monthly(data.movements, year)
                AllThisCard(Modifier.fillMaxWidth()) {
                    Text("Mes a mes en $year", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
                    Bars(months, AllThisColors.Peach, AllThisColors.Sage, Modifier.fillMaxWidth().height(150.dp).padding(top = 10.dp))
                    Row(Modifier.fillMaxWidth()) { "EFMAMJJASOND".forEach { Text(it.toString(), style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkMuted, modifier = Modifier.weight(1f)) } }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 6.dp)) {
                        Legend(AllThisColors.Peach, "Gastos"); Legend(AllThisColors.Sage, "Ingresos")
                    }
                    val withData = months.count { it.first > 0 || it.second > 0 }
                    if (withData > 0) Text("Media de gasto en los meses con datos: ${Format.money(months.sumOf { it.first } / withData)}",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
    }
}

@Composable
private fun Legend(c: Color, t: String) = Row(verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(10.dp).clip(CircleShape).background(c)); Text(" $t", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
}

@Composable
private fun Donut(values: List<Long>, colors: List<Color>, modifier: Modifier) {
    val total = values.sum().toFloat().coerceAtLeast(1f)
    Canvas(modifier.semantics { contentDescription = "Gráfico por categorías" }) {
        val w = size.minDimension * 0.18f
        var start = -90f
        values.forEachIndexed { i, v ->
            val sweep = 360f * v / total
            drawArc(colors[i % colors.size], start, sweep - if (values.size > 1) 1.5f else 0f, false,
                topLeft = Offset(w / 2, w / 2), size = Size(size.width - w, size.height - w), style = Stroke(w))
            start += sweep
        }
    }
}

@Composable
private fun Bars(months: List<Pair<Long, Long>>, outColor: Color, inColor: Color, modifier: Modifier) {
    val max = months.maxOf { maxOf(it.first, it.second) }.coerceAtLeast(1).toFloat()
    Canvas(modifier.semantics { contentDescription = "Gráfico de gastos e ingresos por mes" }) {
        val slot = size.width / 12
        val bar = slot * 0.32f
        months.forEachIndexed { i, (out, inc) ->
            val x = i * slot + slot * 0.1f
            val ho = size.height * out / max; val hi = size.height * inc / max
            drawRoundRect(outColor, Offset(x, size.height - ho), Size(bar, ho), androidx.compose.ui.geometry.CornerRadius(bar / 2))
            drawRoundRect(inColor, Offset(x + bar + 2f, size.height - hi), Size(bar, hi), androidx.compose.ui.geometry.CornerRadius(bar / 2))
        }
    }
}

@Composable
private fun DailyBars(values: List<Long>, color: Color, modifier: Modifier) {
    val max = values.maxOrNull()?.coerceAtLeast(1)?.toFloat() ?: 1f
    Canvas(modifier.semantics { contentDescription = "Gráfico de gasto por día del mes" }) {
        val slot = size.width / values.size.coerceAtLeast(1)
        val bar = slot * 0.6f
        values.forEachIndexed { i, v ->
            if (v <= 0) return@forEachIndexed
            val h = (size.height * v / max).coerceAtLeast(2f)
            drawRoundRect(color, Offset(i * slot + (slot - bar) / 2, size.height - h), Size(bar, h), androidx.compose.ui.geometry.CornerRadius(bar / 2))
        }
    }
}

// ---------------------------------------------------------------- Importar extracto CSV

@Composable
fun CsvImportScreen(data: AppData, store: Store, onBack: () -> Unit) {
    var text by rememberField("")
    var rows by rememberField<List<CsvPreview>>(emptyList())
    var chosen by rememberField<Map<String, Boolean>>(emptyMap())
    var cats by rememberField<Map<String, String>>(emptyMap())
    var keep by rememberField<Set<String>>(emptySet())
    var open by rememberField<String?>(null)
    var msg by rememberField<String?>(null)
    // Saldo con el que acaba el extracto (columna «Saldo»), para proponerlo en la Previsión al importar.
    var endBalance by rememberField<Pair<String, Long>?>(null)
    var notes by rememberField<List<String>>(emptyList())
    fun show(res: com.allthis.ios.data.CsvResult) {
        endBalance = BankCsv.finalBalance(res.rows)
        rows = BankCsv.preview(res.rows, store.data.value)
        chosen = rows.associate { it.source to (it.status == CsvPreview.Status.NEW) }
        cats = rows.associate { it.source to it.category }
        keep = emptySet(); open = null
        notes = res.notes
        msg = res.error ?: ("${res.rows.size} movimientos leídos" + (if (res.format.isNotBlank()) " (${res.format})" else "") +
            (if (res.skipped > 0) " · ${res.skipped} líneas sin fecha o importe" else "") +
            rows.count { it.status == CsvPreview.Status.ALREADY }.let { if (it > 0) " · $it ya estaban" else "" } +
            (endBalance?.let { (day, cents) -> " · saldo final: ${Format.money(cents)} el ${Format.date(day)}" } ?: ""))
    }
    // CSV, Norma 43 o una tabla pegada (0.18): se reconoce por el contenido.
    fun load(t: String) = show(com.allthis.ios.data.BankFiles.readText(t))
    // Un CSV compartido desde otra app (10-dic, plan 3.4): se lee al abrir; se ve todo antes de añadir nada.
    androidx.compose.runtime.LaunchedEffect(Unit) { com.allthis.ios.data.SharedHandoff.takeCsv()?.let { text = it; load(it) } }
    val toAdd = rows.filter { chosen[it.source] == true && it.status != CsvPreview.Status.ALREADY }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Importar extracto", onBack, icon = AllThisIcons.Bank)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Text("Descarga los movimientos desde la web o la app de tu banco y elige el archivo aquí. Vale en CSV, en Excel (.xlsx o .xls) y en Norma 43 " +
                        "(también llamado «cuaderno 43» o «formato AEB»). El archivo se lee en el iPhone: AllThis no se conecta a tu banco. " +
                        "Verás todo antes de añadir nada y lo que ya importaste no se repite.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    PrimaryButton("Elegir archivo del banco", {
                        BackupFiles.pickBytes { b -> if (b != null) { text = ""; show(com.allthis.ios.data.BankFiles.read(b)) } }
                    }, Modifier.fillMaxWidth().padding(top = 8.dp).testTag("csv-elegir"), icon = AllThisIcons.Upload)
                    AllThisTextField(text, { text = it }, "…o pega aquí el contenido", Modifier.fillMaxWidth().padding(top = 8.dp).testTag("csv-texto"), singleLine = false, minLines = 3)
                    SubtleButton("Leer", { load(text) }, Modifier.testTag("csv-leer"))
                    msg?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.testTag("csv-mensaje")) }
                    notes.forEachIndexed { i, n ->
                        Text(n, style = MaterialTheme.typography.bodySmall, color = if (n.startsWith("Ojo")) AllThisColors.Danger else AllThisColors.InkSoft,
                            modifier = Modifier.testTag("csv-nota-$i"))
                    }
                }
            }
            if (rows.isNotEmpty()) item { Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PrimaryButton("Añadir ${toAdd.size} movimiento${if (toAdd.size == 1) "" else "s"}", {
                    val n = store.importCsv(toAdd.map { it to (cats[it.source] ?: it.category) })
                    toAdd.filter { it.source in keep }.forEach { store.addMerchantRule(it.tx.concept, cats[it.source] ?: it.category) }
                    // El saldo final del extracto no se usa solo: la Previsión lo propone y pide confirmación.
                    val note = endBalance?.let { (day, cents) ->
                        store.saveCsvBalance(day, cents)
                        com.allthis.ios.data.Forecast.csvNote(store.data.value, Format.today(), day, cents)
                    }
                    msg = store.savedOr("Añadidos $n movimientos a Finanzas." + (note?.let { " $it" } ?: ""))
                    rows = BankCsv.preview(rows.map { it.tx }, store.data.value)
                    // Lo que se dejó sin marcar sigue sin marcar.
                    chosen = rows.associate { it.source to (it.status == CsvPreview.Status.NEW && chosen[it.source] == true) }
                }, Modifier.fillMaxWidth().testTag("csv-importar"), enabled = toAdd.isNotEmpty(), icon = AllThisIcons.Add)
                // Un extracto que ya estaba importado entero (por ejemplo, de antes de leer la columna «Saldo»): su saldo también se
                // puede llevar a la Previsión, que lo propone con confirmación.
                val eb = endBalance
                if (toAdd.isEmpty() && eb != null) SubtleButton("Proponer su saldo final en la Previsión", {
                    store.saveCsvBalance(eb.first, eb.second, again = true)
                    msg = com.allthis.ios.data.Forecast.csvNote(store.data.value, Format.today(), eb.first, eb.second)
                }, Modifier.testTag("csv-proponer-saldo"))
            } }
            items(rows, key = { it.source }) { p ->
                val cat = cats[p.source] ?: p.category
                AllThisCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp), onClick = { open = if (open == p.source) null else p.source }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (p.status != CsvPreview.Status.ALREADY) RoundCheck(chosen[p.source] == true, p.tx.concept) { chosen = chosen + (p.source to (chosen[p.source] != true)) }
                        Column(Modifier.weight(1f).padding(start = 4.dp)) {
                            Text(Merchant.display(p.tx.concept).ifBlank { "Sin concepto" }, color = AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${Format.date(p.tx.date)} · $cat", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                            when (p.status) {
                                CsvPreview.Status.ALREADY -> BadgePill(com.allthis.ios.data.Badge("Ya importado", com.allthis.ios.data.Tone.INFO))
                                CsvPreview.Status.MAYBE_DUPLICATE -> BadgePill(com.allthis.ios.data.Badge(p.why.ifBlank { "¿Ya apuntado a mano?" }, com.allthis.ios.data.Tone.WARN))
                                else -> {}
                            }
                            // Gasto fuera de lo normal frente a lo que ya tienes apuntado de ese comercio (9-dic).
                            if (p.status != CsvPreview.Status.ALREADY) com.allthis.ios.data.SpendAnomaly.forCandidate(data, p.tx.concept, p.tx.cents, p.tx.date)?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger, modifier = Modifier.testTag("csv-marca-${p.tx.line}"))
                            }
                        }
                        Text((if (p.tx.income) "+" else "−") + Format.money(kotlin.math.abs(p.tx.cents)), color = if (p.tx.income) AllThisColors.SageDeep else AllThisColors.Ink)
                    }
                    if (open == p.source) {
                        // También las categorías propias, como en el formulario de Finanzas.
                        val options = (if (p.tx.income) data.incomeCategories() else data.expenseCategories()).let { if (cat in it) it else it + cat }
                        ChoiceChips(options, cat, { it }, { cats = cats + (p.source to it) })
                        SwitchRow("Usar siempre esta categoría para «${Merchant.key(p.tx.concept).ifBlank { p.tx.concept }}»", p.source in keep,
                            { keep = if (it) keep + p.source else keep - p.source })
                    }
                }
            }
            if (data.merchantRules.isNotEmpty()) item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Text("Tus reglas de comercio", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
                    data.merchantRules.forEach { r ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("«${r.key}» → ${r.category}", color = AllThisColors.InkSoft, modifier = Modifier.weight(1f))
                            IconButton({ store.deleteMerchantRule(r.key) }) { Icon(AllThisIcons.Delete, "Quitar regla ${r.key}", tint = AllThisColors.InkMuted, modifier = Modifier.size(18.dp)) }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Gastos compartidos

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SplitScreen(data: AppData, store: Store, onBack: () -> Unit) {
    var openId by rememberField<String?>(null)
    var name by rememberField("")
    var people by rememberField("")
    var confirm by remember { mutableStateOf<SplitGroup?>(null) }
    val group = data.splitGroups.firstOrNull { it.id == openId }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(group?.name ?: "Gastos compartidos", if (group != null) ({ openId = null }) else onBack, icon = AllThisIcons.Handshake) {
            if (group != null) IconButton({ confirm = group }) { Icon(AllThisIcons.Delete, "Borrar grupo", tint = AllThisColors.Danger) }
        }
        if (group == null) CardSaveArea { LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                val form = rememberCardForm()
                AllThisCard(Modifier.fillMaxWidth().cardForm(form)) {
                    Text("Nuevo grupo (piso, viaje, cena…)", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                    AllThisTextField(name, { name = it }, "Nombre del grupo", Modifier.fillMaxWidth().testTag("grupo-nombre"))
                    AllThisTextField(people, { people = it }, "Personas (separadas por comas, tú incluida)", Modifier.fillMaxWidth().testTag("grupo-personas"))
                    val list = people.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                    CardSaveButton(form, "Crear grupo", { openId = store.saveSplitGroup(SplitGroup("", name.trim(), list)); name = ""; people = "" },
                        Modifier.fillMaxWidth().testTag("grupo-crear"), enabled = name.isNotBlank() && list.size >= 2)
                }
            }
            if (data.splitGroups.isEmpty()) item { EmptyState(AllThisIcons.Handshake, "Sin grupos", "Crea uno y apunta quién paga qué; AllThis calcula quién paga a quién con el mínimo de pagos.") }
            items(data.splitGroups, key = { it.id }) { g ->
                val pending = Split.settle(Split.balances(g))
                AllThisCard(Modifier.fillMaxWidth(), onClick = { openId = g.id }) {
                    Text(g.name, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
                    Text("${g.people.joinToString(", ")} · ${g.expenses.size} gastos · ${Format.money(g.expenses.sumOf { it.cents })}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    Text(if (pending.isEmpty()) "Todo saldado" else "${pending.size} pago${if (pending.size == 1) "" else "s"} pendiente${if (pending.size == 1) "" else "s"}",
                        style = MaterialTheme.typography.bodySmall, color = if (pending.isEmpty()) AllThisColors.SageDeep else AllThisColors.Ink)
                }
            }
        } } else SplitGroupDetail(group, store)
    }
    confirm?.let { g -> ConfirmDelete("¿Borrar el grupo «${g.name}» con sus ${g.expenses.size} gastos?", { store.deleteSplitGroup(g.id); openId = null; confirm = null }, { confirm = null }) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SplitGroupDetail(g: SplitGroup, store: Store) {
    var title by rememberField("", false, g.id)
    var amount by rememberField("", false, g.id)
    // Sin nada escrito, el día es hoy aunque la pantalla siga abierta desde ayer.
    var day by rememberField(Format.today().toString(), title.isBlank() && amount.isBlank(), g.id)
    var payer by rememberField(g.people.first(), false, g.id)
    var among by rememberField(g.people.toSet(), false, g.id)
    val cents = Format.parseMoney(amount)
    val balances = Split.balances(g)
    val transfers = Split.settle(balances)
    // Borrar un gasto cambia quién paga a quién: se confirma antes (un toque sin querer no debe perderlo).
    var askDelete by remember(g.id) { mutableStateOf<SplitExpense?>(null) }
    askDelete?.let { e -> ConfirmDelete("¿Borrar el gasto «${e.title}» de ${Format.money(e.cents)}?", { store.deleteSplitExpense(g.id, e.id); askDelete = null }, { askDelete = null }) }
    CardSaveArea { LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            AllThisCard(Modifier.fillMaxWidth().testTag("quien-paga")) {
                Text("Quién paga a quién", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
                if (transfers.isEmpty()) Text("Todo saldado.", color = AllThisColors.SageDeep)
                transfers.forEach { t -> Text("${t.from} paga ${Format.money(t.cents)} a ${t.to}", style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink, modifier = Modifier.padding(top = 4.dp)) }
                Text(balances.entries.joinToString(" · ") { (p, c) -> "$p ${if (c >= 0) "+" else ""}${Format.money(c)}" }, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 6.dp))
            }
        }
        item {
            val form = rememberCardForm()
            AllThisCard(Modifier.fillMaxWidth().cardForm(form)) {
                Text("Añadir gasto", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                AllThisTextField(title, { title = it }, "Qué", Modifier.fillMaxWidth().testTag("gasto-que"))
                AllThisTextField(amount, { amount = it }, "Importe (€)", Modifier.fillMaxWidth().testTag("gasto-importe"), number = true, isError = amount.isNotBlank() && cents == null)
                DateField("Día", day, { if (it != null) day = it })
                Text("Pagó", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 6.dp))
                ChoiceChips(g.people, payer, { it }, { payer = it })
                Text("Entre", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    g.people.forEach { p -> SubtleButton((if (p in among) "✓ " else "") + p, { among = if (p in among) among - p else among + p }, color = if (p in among) ThemeState.current.accent else AllThisColors.InkMuted) }
                }
                CardSaveButton(form, "Añadir", {
                    store.addSplitExpense(g.id, SplitExpense("", day, title.trim().ifBlank { "Gasto" }, cents!!, payer, if (among.size == g.people.size) emptyList() else g.people.filter { it in among }))
                    title = ""; amount = ""
                }, Modifier.fillMaxWidth().testTag("gasto-anadir"), enabled = cents != null && among.isNotEmpty(), icon = AllThisIcons.Add)
            }
        }
        items(g.expenses.sortedByDescending { it.date }, key = { it.id }) { e ->
            AllThisCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(e.title, color = AllThisColors.Ink)
                        Text("${Format.date(e.date)} · pagó ${e.payer}" + if (e.among.isNotEmpty()) " · entre ${e.among.joinToString(", ")}" else "", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    }
                    Text(Format.money(e.cents), color = AllThisColors.Ink)
                    IconButton({ askDelete = e }) { Icon(AllThisIcons.Delete, "Borrar gasto ${e.title}", tint = AllThisColors.InkMuted, modifier = Modifier.size(18.dp)) }
                }
            }
        }
    } }
}

// ---------------------------------------------------------------- Acciones en la ficha de un registro

/** Lo propio de cada tipo de registro en su ficha: pagos, cobros, cuadro de amortización, gasto a Finanzas… */
@Composable
fun RecExtras(r: Rec, store: Store, go: (com.allthis.ios.Screen) -> Unit) {
    when (r.kind) {
        "subscription" -> SubscriptionExtras(r, store)
        "inbox" -> if (r.id.isNotBlank() && store.data.value.records.any { it.id == r.id }) InboxConvertCard(r, store)
        "debt" -> DebtExtras(r, store)
        // Seguros (9-dic): primas de cada año, «Llamar» y la póliza enlazada.
        com.allthis.ios.data.Insurance.KIND -> InsuranceExtras(r, store, go)
        "loan" -> LoanExtras(r, store)
        "order" -> { OrderExtras(r, store); if (r.status != com.allthis.ios.data.Orders.CANCELLED) ToFinanceExtras(r, store) }
        "inventory" -> { InventoryMaintCard(r, store); ToFinanceExtras(r, store) }
        "trip" -> TripExtras(r, store)
        "pet" -> PetExtras(r, store)
        "routine" -> RoutineStepsCard(r, store)
        "errand" -> ErrandHistoryCard(r, store)
        "lasttime" -> TurnsCard(r, store)
        "pantry" -> PantryEndCard(r, store)
        // Ficha de emergencia y contactos: llamar al teléfono guardado (como el «Llamar» de Android).
        "emergency", "contact" -> com.allthis.ios.data.Phone.dialable(r.place)?.let { tel ->
            SubtleButton("Llamar al $tel", { com.allthis.ios.data.Links.open("tel:$tel") }, Modifier.testTag("llamar"))
        }
        "med" -> {
            val times = com.allthis.ios.data.Doses.times(r)
            if (times.isNotEmpty()) AllThisCard(Modifier.fillMaxWidth().testTag("tomas")) {
                SectionTitle("Tomas")
                val now = Format.nowLocal()
                val next = com.allthis.ios.data.Doses.next(r, now)
                Text("Cada día: ${com.allthis.ios.data.Doses.format(times)}", color = AllThisColors.Ink)
                Text(next?.let { "Próxima toma: " + (if (it.date == now.date) "hoy" else Format.date(it.date.toString())) + " a las ${com.allthis.ios.data.HourMin.text(it.time)}" }
                    ?: "No quedan tomas en los próximos días (revisa «Desde» y «Hasta»).", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                if (!com.allthis.ios.data.Doses.notify(r)) Text("Avisos de cada toma apagados.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
            }
        }
        "refuel", "vehicle" -> AllThisCard(Modifier.fillMaxWidth()) {
            Text("En Garaje tienes la ficha completa, el consumo entre llenos y los costes.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            SubtleButton("Abrir Garaje ›", { go(com.allthis.ios.Screen.Garage) })
        }
        else -> {}
    }
}

@Composable
private fun SectionTitle(t: String) = Text(t, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)

@Composable
private fun SubscriptionExtras(r: Rec, store: Store) {
    val today = Format.today()
    val next = Subs.next(r, today)
    var price by rememberField("", false, r.id)
    // Sin nada escrito, el día es hoy aunque la pantalla siga abierta desde ayer.
    var since by rememberField(Format.today().toString(), price.isBlank(), r.id)
    val cents = Format.parseMoney(price)
    AllThisCard(Modifier.fillMaxWidth()) {
        SectionTitle("Cobros")
        // Dada de baja o en pausa no hay «próximo cobro» (antes se anunciaba uno que no iba a llegar).
        Text(when {
            r.done -> "Dada de baja: no hay más cobros."
            com.allthis.ios.data.SubMath.paused(r) -> "En pausa: no hay próximos cobros hasta que la reanudes."
            else -> next?.let { "Próximo cobro: ${Format.date(it.toString())} · ${Format.money(Subs.priceAt(r, it.toString()))}" } ?: "Pon la fecha del próximo cobro."
        }, color = AllThisColors.Ink, modifier = Modifier.testTag("sub-proximo"))
        Text("${Format.money(Subs.monthly(r))} al mes · ${Format.money(com.allthis.ios.data.SubMath.yearly(r))} al año", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        com.allthis.ios.data.Days.parse(r.extra[com.allthis.ios.data.SubMath.TRIAL])?.takeIf { it >= today }?.let {
            Text("Prueba gratis hasta el ${Format.date(it.toString())}: el primer cobro llega después.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink)
        }
        com.allthis.ios.data.SubMath.accumulated(r, today)?.let {
            Text("Pagado desde el alta (${Format.date(com.allthis.ios.data.SubMath.since(r).toString())}): ${Format.money(it)} · ESTIMACIÓN con el precio de cada cobro",
                style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("sub-acumulado"))
        }
        // Estado «En pausa» de Android: no suma al gasto, no avisa y no se apunta el cobro hasta reanudarla.
        val paused = com.allthis.ios.data.SubMath.paused(r)
        if (paused) Text("En pausa: no suma al gasto mensual ni avisa del cobro.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink,
            modifier = Modifier.padding(top = 6.dp).testTag("sub-en-pausa"))
        if (!r.done) SubtleButton(if (paused) "Reanudar" else "Poner en pausa", { store.setSubPaused(r.id, !paused) }, Modifier.testTag("sub-pausa"))
        val due = r.date?.takeIf { it <= today.toString() }
        if (due != null && !r.done && !paused) PrimaryButton("Apuntar el cobro del ${Format.date(due)} en Finanzas", { store.registerSubCharge(r.id, due) }, Modifier.fillMaxWidth().padding(top = 6.dp).testTag("apuntar-cobro"))
        val charges = Subs.charges(r)
        if (charges.isNotEmpty()) {
            Text("Historial", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 8.dp))
            charges.take(24).forEach { Text("${Format.date(it.date)} · ${Format.money(it.cents ?: 0)}", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink) }
        }
    }
    AllThisCard(Modifier.fillMaxWidth()) {
        SectionTitle("Cambio de precio")
        val prices = r.entries.filter { it.note == Subs.PRICE }.sortedBy { it.date }
        prices.forEach { Text((if (it.date.isEmpty()) "Al principio" else "Desde el ${Format.date(it.date)}") + ": ${Format.money(it.cents ?: 0)}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft) }
        AllThisTextField(price, { price = it }, "Nuevo precio (€)", Modifier.fillMaxWidth().testTag("nuevo-precio"), number = true, isError = price.isNotBlank() && cents == null)
        DateField("Desde", since, { if (it != null) since = it })
        if (cents != null) SubtleButton("Guardar el nuevo precio", { store.changeSubPrice(r.id, cents, since); price = "" }, Modifier.testTag("guardar-precio"))
    }
}

@Composable
private fun DebtExtras(r: Rec, store: Store) {
    var amount by rememberField("", false, r.id)
    // Sin nada escrito, el día es hoy aunque la pantalla siga abierta desde ayer.
    var day by rememberField(Format.today().toString(), amount.isBlank(), r.id)
    val cents = Format.parseMoney(amount)
    var askDelete by remember(r.id) { mutableStateOf<RecEntry?>(null) }
    askDelete?.let { e -> ConfirmDelete("¿Quitar el pago de ${Format.money(e.cents ?: 0)} del ${Format.date(e.date)}?", { store.removeRecEntry(r.id, e); askDelete = null }, { askDelete = null }) }
    val form = rememberCardForm()
    AllThisCard(Modifier.fillMaxWidth().cardForm(form)) {
        SectionTitle("Pagos")
        Text("Pagado ${Format.money(Debts.paid(r))} · queda ${Format.money(Debts.left(r))}", color = AllThisColors.Ink, modifier = Modifier.testTag("deuda-queda"))
        val total = r.amountCents ?: 0
        if (total > 0) Capsule(Debts.paid(r).toFloat() / total, ThemeState.current.accent, Modifier.padding(vertical = 6.dp))
        r.entries.sortedBy { it.date }.forEach { e ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${Format.date(e.date)} · ${Format.money(e.cents ?: 0)}", color = AllThisColors.InkSoft, modifier = Modifier.weight(1f))
                IconButton({ askDelete = e }) { Icon(AllThisIcons.Delete, "Quitar pago del ${Format.date(e.date)}", tint = AllThisColors.InkMuted, modifier = Modifier.size(18.dp)) }
            }
        }
        if (!r.done) {
            AllThisTextField(amount, { amount = it }, "Pago parcial (€)", Modifier.fillMaxWidth().testTag("pago-importe"), number = true, isError = amount.isNotBlank() && cents == null)
            DateField("Día del pago", day, { if (it != null) day = it })
            CardSaveButton(form, "Apuntar pago", { store.addDebtPayment(r.id, cents!!, day); amount = "" }, Modifier.fillMaxWidth().testTag("pago-apuntar"), enabled = cents != null)
        }
    }
}

@Composable
private fun LoanExtras(r: Rec, store: Store) {
    val table = LoanCalc.of(r)
    val today = Format.today()
    var all by rememberField(false, false, r.id)
    var amount by rememberField("", false, r.id)
    val cents = Format.parseMoney(amount)
    AllThisCard(Modifier.fillMaxWidth().testTag("cuadro")) {
        SectionTitle("Cuadro de amortización")
        if (table == null) { Text("Rellena capital, interés, plazo y primera cuota para ver el cuadro.", color = AllThisColors.InkSoft); return@AllThisCard }
        Text("Cuota: ${Format.money(table.payment)} al mes", style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink, modifier = Modifier.testTag("cuota"))
        Text("Intereses totales: ${Format.money(table.totalInterest)} · Total a pagar: ${Format.money(table.totalPaid)}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        val pending = com.allthis.ios.data.LoanInput.pending(r, table, today)
        Text("Pendiente hoy: ${Format.money(pending)} · Última cuota: ${table.endDate?.toString()?.let(Format::date).orEmpty()}",
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        Text("Cuotas pagadas: ${table.paidRows(today)} de ${table.rows.size}" + (if (table.fees > 0) " · Comisiones: ${Format.money(table.fees)}" else "") +
            (if (table.extraPaid > 0) " · Amortizado de más: ${Format.money(table.extraPaid)}" else ""), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        Capsule(com.allthis.ios.data.LoanMath.progress(r.amountCents ?: 0, pending), ThemeState.current.accent, Modifier.padding(vertical = 6.dp))
        r.extra[com.allthis.ios.data.LoanEvents.RATE_TYPE]?.takeIf { it == "Variable" || it == "Mixto" }?.let {
            Text("Interés $it: apunta abajo cada «Cambio de tipo» con el nuevo % para recalcular desde esa fecha.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
        }
        Text("Estimación con cuota constante (sistema francés); tu banco puede redondear distinto.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
        Row(Modifier.padding(top = 8.dp)) {
            listOf("N.º" to 0.6f, "Fecha" to 1.6f, "Cuota" to 1.3f, "Interés" to 1.2f, "Pendiente" to 1.5f).forEach { (t, w) ->
                Text(t, style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkSoft, modifier = Modifier.weight(w))
            }
        }
        val rows = if (all) table.rows else table.rows.filter { it.date >= today }.take(12).ifEmpty { table.rows.takeLast(12) }
        rows.forEach { row ->
            Row {
                Text("${row.n}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.weight(0.6f))
                Text(Format.date(row.date.toString()), style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.weight(1.6f))
                Text(Format.money(row.payment + row.extra).removeSuffix(" €"), style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.weight(1.3f))
                Text(Format.money(row.interest).removeSuffix(" €"), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.weight(1.2f))
                Text(Format.money(row.balance).removeSuffix(" €"), style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.weight(1.5f))
            }
        }
        SubtleButton(if (all) "Ver solo las próximas" else "Ver las ${table.rows.size} cuotas", { all = !all })
    }
    var kind by rememberField(com.allthis.ios.data.LoanEvents.EXTRA, false, r.id)
    var rate by rememberField("", false, r.id)
    // Sin nada escrito, el día es hoy aunque la pantalla siga abierta desde ayer.
    var day by rememberField(Format.today().toString(), amount.isBlank() && rate.isBlank(), r.id)
    val newRate = rate.replace(',', '.').toDoubleOrNull()?.takeIf { it in 0.0..100.0 }
    // Quitar una amortización o un cambio de tipo rehace el cuadro entero: se confirma antes.
    var askDelete by remember(r.id) { mutableStateOf<RecEntry?>(null) }
    askDelete?.let { e -> ConfirmDelete("¿Quitar «${e.note.ifBlank { com.allthis.ios.data.LoanEvents.EXTRA }}» del ${Format.date(e.date)}? El cuadro se recalcula sin él.",
        { store.removeRecEntry(r.id, e); askDelete = null }, { askDelete = null }) }
    val form = rememberCardForm()
    AllThisCard(Modifier.fillMaxWidth().cardForm(form)) {
        // Eventos del préstamo, como en Android: amortizaciones (plazo o cuota), cambios de tipo, comisiones y capital del banco.
        SectionTitle("Amortizaciones y cambios")
        r.entries.sortedBy { it.date }.forEach { e ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                val what = if (e.note == com.allthis.ios.data.LoanEvents.RATE) "${e.note}: ${e.number?.toString()?.removeSuffix(".0")?.replace(".", ",") ?: "?"} %"
                    else "${e.note.ifBlank { com.allthis.ios.data.LoanEvents.EXTRA }}: ${Format.money(e.cents ?: 0)}"
                Text("${Format.date(e.date)} · $what", color = AllThisColors.InkSoft, modifier = Modifier.weight(1f))
                IconButton({ askDelete = e }) { Icon(AllThisIcons.Delete, "Quitar apunte del ${Format.date(e.date)}", tint = AllThisColors.InkMuted, modifier = Modifier.size(18.dp)) }
            }
        }
        ChoiceChips(com.allthis.ios.data.LoanEvents.kinds, kind, { when (it) {
            com.allthis.ios.data.LoanEvents.EXTRA -> "Amortizar (plazo)"; com.allthis.ios.data.LoanEvents.EXTRA_PAYMENT -> "Amortizar (cuota)"
            com.allthis.ios.data.LoanEvents.CHECK -> "Capital del banco"; else -> it } }, { kind = it })
        if (kind == com.allthis.ios.data.LoanEvents.RATE) AllThisTextField(rate, { rate = it }, "Nuevo interés (%)", Modifier.fillMaxWidth(), number = true, isError = rate.isNotBlank() && newRate == null)
        else {
            // «Capital del banco» admite 0 € (el banco dice que ya está pagado), como Android.
            val entered = com.allthis.ios.data.LoanInput.cents(kind, amount)
            AllThisTextField(amount, { amount = it }, "Importe (€)", Modifier.fillMaxWidth().testTag("prestamo-importe"), number = true, isError = amount.isNotBlank() && entered == null)
        }
        DateField("Día", day, { if (it != null) day = it })
        val ready = if (kind == com.allthis.ios.data.LoanEvents.RATE) newRate != null else com.allthis.ios.data.LoanInput.cents(kind, amount) != null
        CardSaveButton(form, "Añadir", {
            val e = if (kind == com.allthis.ios.data.LoanEvents.RATE) newRate?.let { RecEntry(day, number = it, note = kind) }
                else com.allthis.ios.data.LoanInput.cents(kind, amount)?.let { RecEntry(day, it, note = kind) }
            if (e != null) { store.addRecEntry(r.id, e); amount = ""; rate = "" }
        }, Modifier.testTag("prestamo-anadir"), enabled = ready, subtle = true)
        // Simulación sin guardar nada: cuánto se ahorra amortizando ese importe ese día.
        val p = r.amountCents; val months = r.target?.toInt(); val first = com.allthis.ios.data.Days.parse(r.date); val d = com.allthis.ios.data.Days.parse(day)
        if (table != null && p != null && months != null && first != null && d != null && cents != null && cents > 0 &&
            (kind == com.allthis.ios.data.LoanEvents.EXTRA || kind == com.allthis.ios.data.LoanEvents.EXTRA_PAYMENT)) {
            val sim = com.allthis.ios.data.LoanMath.simulate(p, LoanCalc.ppm(r.number ?: 0.0), months, first, com.allthis.ios.data.LoanEvents.of(r), d, cents,
                kind == com.allthis.ios.data.LoanEvents.EXTRA_PAYMENT, today)
            Text("Simulación: ahorrarías ${Format.money(sim.interestSaved)} de intereses" + (if (sim.monthsSaved > 0) " y ${sim.monthsSaved} cuotas" else "") +
                (sim.newPayment?.let { " · cuota nueva ${Format.money(it)}" } ?: "") + ". ESTIMACIÓN.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.testTag("simulacion"))
        }
    }
}

@Composable
private fun ToFinanceExtras(r: Rec, store: Store) {
    val linked = store.movementFor("rec:${r.id}", r.extra["movement"])
    var category by rememberField(if (r.kind == "order") "Otros" else "Casa", false, r.id)
    AllThisCard(Modifier.fillMaxWidth()) {
        SectionTitle("Gasto en Finanzas")
        if (linked != null && closedNode(store.data.collectAsState().value, "finance.main")) Text("Apuntado. Finanzas está protegida.", color = AllThisColors.InkSoft, modifier = Modifier.testTag("finanzas-cerrada"))
        else if (linked != null) Text("Apuntado: ${Format.money(linked.cents)} el ${Format.date(linked.date)} (${linked.category}).", color = AllThisColors.SageDeep, modifier = Modifier.testTag("en-finanzas"))
        else if ((r.amountCents ?: 0) <= 0) Text("Pon el precio para poder pasarlo a Finanzas.", color = AllThisColors.InkSoft)
        else {
            ChoiceChips(Categories.expense, category, { it }, { category = it })
            // Pedidos: si el gasto ya estaba (extracto del banco…), se enlaza sin duplicarlo, como en Android.
            PrimaryButton("Pasar ${Format.money(r.amountCents!!)} a Finanzas", { if (r.kind == "order") store.orderToFinance(r.id, category) else store.recToFinance(r.id, category) },
                Modifier.fillMaxWidth().testTag("a-finanzas"))
            if (r.kind == "order") Text("Si ya estaba en Finanzas (por ejemplo, del extracto del banco), se enlaza sin duplicarlo.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
        }
        // Un movimiento que ya estaba (del banco) no se cambia desde aquí.
        if (linked != null && (linked.source.isBlank() || linked.source == "rec:${r.id}")) SubtleButton("Actualizar con el precio actual", { store.recToFinance(r.id, linked.category) })
    }
}
