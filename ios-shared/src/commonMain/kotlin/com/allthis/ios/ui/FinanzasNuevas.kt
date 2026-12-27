package com.allthis.ios.ui

import com.allthis.core.designsystem.component.WordText
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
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
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.AppData
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.ChargeState
import com.allthis.ios.data.ClockAction
import com.allthis.ios.data.ClockLinkResult
import com.allthis.ios.data.ClockLinks
import com.allthis.ios.data.Clipboard
import com.allthis.ios.data.Docs
import com.allthis.ios.data.ExpectedCharges
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.FinMath
import com.allthis.ios.data.FlagKind
import com.allthis.ios.data.FlowKind
import com.allthis.ios.data.Forecast
import com.allthis.ios.data.Format
import com.allthis.ios.data.Incoming
import com.allthis.ios.data.IncomingLinks
import com.allthis.ios.data.MonthReports
import com.allthis.ios.data.PdfRender
import com.allthis.ios.data.SpendAnomaly
import com.allthis.ios.data.SpendFlag
import com.allthis.ios.data.Store
import com.allthis.ios.data.acceptCsvBalance
import com.allthis.ios.data.applySpendFlagPrice
import com.allthis.ios.data.dismissCsvBalance
import com.allthis.ios.data.clockByLink
import com.allthis.ios.data.dismissSpendFlag
import com.allthis.ios.data.saveMonthReportPdf
import com.allthis.ios.data.setExpectedMuted
import com.allthis.ios.data.setForecastBalance
import com.allthis.ios.data.askNotify
import com.allthis.ios.data.setMonthReportNotice
import com.allthis.ios.data.undoClockLink
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.datetime.plus

// Funciones nuevas de Finanzas y Trabajo (9-dic): previsión, recibos habituales, marcas de gasto raro y subidas, fichaje por enlace
// e informe y exportación del mes.

@Composable
private fun Title(t: String) = Text(t, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)

@Composable
private fun Soft(t: String, modifier: Modifier = Modifier) = Text(t, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = modifier)

// ───────────────────────────── Previsión ─────────────────────────────

/** «¿Llego a fin de mes?»: el mes, cuánto se puede gastar al día, el saldo previsto 60 días y los recibos habituales. */
@Composable
fun ForecastScreen(data: AppData, store: Store, onBack: () -> Unit) {
    val today = Format.today()
    val r = remember(data, today) { Forecast.build(data, today) }
    val charges = remember(data, today) { ExpectedCharges.detect(data, today) }
    // El teclado numérico del iPhone no tiene signo menos: «En números rojos» lo pone (también vale escribir «-120»). 0 € también vale.
    // Importe y signo van juntos: si el saldo se guarda en otra pantalla y aquí no se ha tocado, se ve el nuevo.
    var saves by rememberField(0)
    var fromBank by rememberField(false)
    val stored = data.forecastBalanceCents?.takeIf { !fromBank }?.let { Format.money(kotlin.math.abs(it)).removeSuffix(" €") to (it < 0) } ?: ("" to false)
    var typed by rememberField(stored, true, saves)
    val (balance, negative) = typed
    val parsed = Forecast.parseBalance(balance)?.let { if (negative && it > 0) -it else it }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Previsión", onBack, icon = AllThisIcons.Trend)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                AllThisCard(Modifier.fillMaxWidth().testTag("prevision-mes")) {
                    Title("¿Llego a fin de mes?")
                    val lines = Forecast.sentences(r)
                    if (lines.isEmpty()) Soft("Aún no hay bastante: hace falta al menos un mes de gastos apuntados (o importados del banco) para ver a qué ritmo gastas.")
                    // La cifra de fin de mes, con su horquilla, va la primera y destacada (0.16).
                    val end = Forecast.monthEndSentence(r)
                    lines.forEach { line ->
                        if (line == end) Text(line, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink,
                            modifier = Modifier.padding(top = 4.dp).testTag("prevision-fin-de-mes"))
                        else Text(line, color = AllThisColors.Ink, modifier = Modifier.padding(top = 4.dp))
                    }
                    r.pace?.let { p ->
                        Soft("Llevas ${Format.money(p.spentSoFar)} este mes. Del día a día gastas unos ${Format.moneyShort(p.variableDaily)} al día" +
                            (if (p.fixedPending > 0) " y faltan ${Format.moneyShort(p.fixedPending)} de pagos fijos previstos." else "."), Modifier.padding(top = 4.dp))
                        if (p.over) Text("Vas camino de pasarte de tu media.", color = AllThisColors.Danger, modifier = Modifier.padding(top = 4.dp).testTag("prevision-pasarte"))
                    }
                    if (r.perDayBasis.isNotBlank()) Soft("Calculado ${r.perDayBasis}.", Modifier.padding(top = 4.dp))
                    Soft("Es una estimación: el ritmo de los últimos 90 días más los pagos y cobros que se repiten. Los movimientos de ejemplo no cuentan.",
                        Modifier.padding(top = 6.dp))
                }
            }
            item {
                AllThisCard(Modifier.fillMaxWidth().testTag("prevision-saldo-tarjeta")) {
                    Title("Saldo de tu cuenta")
                    Soft("Opcional. Escribe lo que tienes hoy en la cuenta y verás qué día vas más justa. Solo se guarda en este iPhone; AllThis no se conecta a tu banco.")
                    // Saldo final del último extracto importado: se propone, nunca se usa sin que la persona lo confirme.
                    Forecast.csvProposal(data, today)?.let { c ->
                        Column(Modifier.padding(top = 6.dp).testTag("prevision-propuesta-extracto")) {
                            Text("Tu último extracto importado termina el ${Format.date(c.date)} con un saldo de ${Format.money(c.cents)}. ¿Quieres usarlo como saldo de partida?",
                                color = AllThisColors.Ink)
                            Soft("Lo apuntado después de ese día se sumará o se restará. Si no coincide con lo que ves en tu banco, escribe tú el saldo." +
                                (Forecast.csvAgeDays(c, today)?.takeIf { it > Forecast.STALE_DAYS }?.let { " Es de hace $it días: cuanto más antiguo, menos fiable." } ?: ""))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                PrimaryButton("Usar este saldo", {
                                    store.acceptCsvBalance()
                                    // El campo es para el saldo «de hoy»: no se rellena con el del extracto (es de otro día) para que
                                    // «Guardar saldo» no lo vuelva a fechar hoy por error. El saldo estimado de hoy sale debajo.
                                    fromBank = true; saves++
                                }, Modifier.testTag("prevision-usar-extracto"))
                                SubtleButton("No, gracias", { store.dismissCsvBalance() }, Modifier.testTag("prevision-rechazar-extracto"))
                            }
                        }
                    }
                    AllThisTextField(balance, { typed = it to negative }, "Saldo de hoy (€)", Modifier.fillMaxWidth().padding(top = 6.dp).testTag("prevision-saldo"), number = true,
                        isError = balance.isNotBlank() && parsed == null)
                    SubtleButton(if (negative) "En números rojos (−): sí" else "En números rojos (−): no", { typed = balance to !negative },
                        Modifier.testTag("prevision-saldo-negativo"))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PrimaryButton("Guardar saldo", { store.setForecastBalance(parsed, today); fromBank = false; saves++ }, Modifier.testTag("prevision-guardar-saldo"), enabled = parsed != null)
                        if (data.forecastBalanceCents != null) SubtleButton("Quitar saldo", { store.setForecastBalance(null, today); fromBank = false; saves++ }, Modifier.testTag("prevision-quitar-saldo"))
                    }
                    r.balanceToday?.let { b ->
                        Text("Saldo estimado hoy: ${Format.money(b)}", color = AllThisColors.Ink, modifier = Modifier.padding(top = 6.dp).testTag("prevision-saldo-hoy"))
                        Forecast.balanceAge(data, today)?.let { Soft(it, Modifier.testTag("prevision-antiguedad")) }
                    }
                    r.lowest?.let { (day, cents) ->
                        Text("El día que vas más justa: ${Format.longDate(day)}, con unos ${Format.moneyShort(cents)}.",
                            color = if (cents < 0) AllThisColors.Danger else AllThisColors.Ink, modifier = Modifier.padding(top = 4.dp).testTag("prevision-justa"))
                    }
                    if (r.curve.isNotEmpty()) BalanceChart(r.curve.map { it.second }, Modifier.fillMaxWidth().height(120.dp).padding(top = 8.dp))
                }
            }
            item {
                AllThisCard(Modifier.fillMaxWidth().testTag("prevision-linea")) {
                    Title("Próximos ${Forecast.DAYS} días")
                    if (r.items.isEmpty()) Soft("No hay cobros ni pagos que se repitan: añade suscripciones, préstamos o importa el extracto para que AllThis aprenda tus recibos.")
                    r.items.groupBy { it.date }.forEach { (day, l) ->
                        Text(Format.longDate(day), style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 6.dp))
                        l.forEach { f ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(f.label + (if (f.estimated) " (estimada)" else ""), color = AllThisColors.Ink, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text((if (f.cents >= 0) "+" else "−") + Format.money(kotlin.math.abs(f.cents)), color = if (f.cents >= 0) AllThisColors.SageDeep else AllThisColors.Ink)
                            }
                            Soft(when (f.kind) { FlowKind.LOAN -> "Préstamo"; FlowKind.SUBSCRIPTION -> "Suscripción"; FlowKind.BILL -> "Recibo habitual"; FlowKind.INCOME -> "Ingreso habitual"; FlowKind.EXTRA_PAY -> "Paga extra" })
                        }
                    }
                }
            }
            item { ExpectedChargesCard(data, store, charges) }
        }
    }
}

/** Línea del saldo previsto día a día (Canvas), con la raya del cero si se baja de cero. */
@Composable
private fun BalanceChart(values: List<Long>, modifier: Modifier) {
    val line = AllThisColors.SageDark
    val zero = AllThisColors.Danger
    Canvas(modifier.semantics { contentDescription = "Gráfico del saldo previsto los próximos ${values.size} días" }) {
        if (values.size < 2) return@Canvas
        val max = values.max().coerceAtLeast(0); val min = values.min().coerceAtMost(0)
        val span = (max - min).coerceAtLeast(1).toFloat()
        fun y(v: Long) = size.height - (v - min) / span * size.height
        val step = size.width / (values.size - 1)
        if (min < 0) drawLine(zero, Offset(0f, y(0)), Offset(size.width, y(0)), strokeWidth = 2f)
        val p = Path()
        values.forEachIndexed { i, v -> if (i == 0) p.moveTo(0f, y(v)) else p.lineTo(i * step, y(v)) }
        drawPath(p, line, style = Stroke(width = 4f))
    }
}

/** Recibos y nómina habituales: cómo van este mes y «Silenciar». */
@Composable
private fun ExpectedChargesCard(data: AppData, store: Store, charges: List<com.allthis.ios.data.ExpectedCharge>) {
    val today = Format.today()
    AllThisCard(Modifier.fillMaxWidth().testTag("habituales")) {
        Title("Recibos e ingresos habituales")
        Soft("AllThis aprende de tus movimientos cuándo suelen llegar (al menos 3 meses seguidos, importe parecido). Nunca crea movimientos por su cuenta.")
        if (charges.isEmpty()) Soft("Todavía no hay ninguno: hacen falta 3 meses de movimientos con comercio (mejor si importas el extracto del banco).", Modifier.padding(top = 6.dp))
        charges.forEachIndexed { i, c ->
            val muted = c.key in data.expectedDismissed
            val s = ExpectedCharges.status(data, c, today)
            Column(Modifier.padding(top = 8.dp).testTag("habitual-$i")) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${c.label} · hacia el ${c.day} · unos ${Format.moneyShort(c.typicalCents)}", color = AllThisColors.Ink, modifier = Modifier.weight(1f))
                    SubtleButton(if (muted) "Activar" else "Silenciar", { store.setExpectedMuted(c.key, !muted) }, Modifier.testTag("habitual-silenciar-$i"))
                }
                if (muted) Soft("Silenciado: no avisa ni cuenta en la previsión.")
                else Text(s.text, style = MaterialTheme.typography.bodySmall,
                    color = if (s.state == ChargeState.MISSING) AllThisColors.Danger else AllThisColors.InkSoft, modifier = Modifier.testTag("habitual-estado-$i"))
            }
        }
    }
}

// ───────────────────────────── Avisos del mes en Finanzas ─────────────────────────────

/**
 * Tarjeta de Finanzas con lo que merece un vistazo este mes: gastos fuera de lo normal, subidas de precio (con «Actualizar el
 * precio» de la suscripción) y recibos que faltan. Nada se cambia solo.
 */
@Composable
fun FinanceFlagsCard(data: AppData, store: Store, year: Int, month: Int, onForecast: () -> Unit) {
    val today = Format.today()
    val flags = remember(data, year, month) { SpendAnomaly.ofMonth(data, year, month, today) }
    val current = today.year == year && today.month.ordinal + 1 == month
    // Con remember: la pantalla de Finanzas se recompone con cada tecla y la detección de recibos recorre todos los movimientos.
    val missing = remember(data, year, month, today) {
        if (!current) emptyList() else ExpectedCharges.active(data, today).map { ExpectedCharges.status(data, it, today) }
            .filter { it.state == ChargeState.MISSING || it.state == ChargeState.UNCHECKED }
    }
    if (flags.isEmpty() && missing.isEmpty()) return
    AllThisCard(Modifier.fillMaxWidth().testTag("finanzas-marcas")) {
        Title("Para echar un vistazo")
        flags.forEachIndexed { i, f ->
            Column(Modifier.padding(top = 6.dp).testTag("marca-$i")) {
                Text(f.text, color = AllThisColors.Ink)
                Soft(when (f.kind) { FlagKind.MERCHANT -> "Gasto fuera de lo normal"; FlagKind.CATEGORY_WEEK -> "Semana fuera de lo normal"; FlagKind.PRICE_RISE -> "Subida de precio" })
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (f.subId != null && f.newPriceCents != null)
                        SubtleButton("Actualizar el precio a ${Format.money(f.newPriceCents)}", { store.applySpendFlagPrice(f) }, Modifier.testTag("marca-precio-$i"))
                    SubtleButton("Descartar", { store.dismissSpendFlag(f.key) }, Modifier.testTag("marca-descartar-$i"))
                }
            }
        }
        missing.forEach { s ->
            Text(s.text, color = if (s.state == ChargeState.MISSING) AllThisColors.Danger else AllThisColors.InkSoft,
                style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp).testTag("finanzas-falta"))
        }
        if (missing.isNotEmpty()) SubtleButton("Ver la previsión ›", onForecast)
    }
}

/** Marca corta de cada movimiento raro del mes (para la fila de la lista): id del movimiento → texto. */
fun flagsByMovement(data: AppData, year: Int, month: Int): Map<String, String> =
    SpendAnomaly.ofMonth(data, year, month, Format.today()).filter { it.movementId != null && it.kind != FlagKind.CATEGORY_WEEK }
        .associate { it.movementId!! to if (it.kind == FlagKind.PRICE_RISE) "Subida de precio" else "Fuera de lo normal" }

// ───────────────────────────── Informe del mes y exportar ─────────────────────────────

/** Informe del mes (vista previa, PDF para guardar en Documentos o compartir) y CSV de los movimientos del mes o del año. */
@Composable
fun FinanceReportScreen(data: AppData, store: Store, onBack: () -> Unit) {
    val today = Format.today()
    // Por defecto, el mes pasado (el que ya está completo).
    val prev = kotlinx.datetime.LocalDate(today.year, today.month, 1).plus(-1, kotlinx.datetime.DateTimeUnit.MONTH)
    var year by rememberField(prev.year)
    var month by rememberField(prev.month.ordinal + 1)
    var wholeYear by rememberField(false)
    var msg by rememberField<String?>(null)
    var pdf by rememberField<Pair<com.allthis.ios.data.MonthReport, ByteArray>?>(null)
    val scope = rememberOpenScope()
    val report = remember(data, year, month) { MonthReports.build(data, year, month) }
    // Si los datos cambian con el PDF ya hecho, ese PDF ya no es el informe que se ve.
    androidx.compose.runtime.LaunchedEffect(report) { if (pdf != null && pdf?.first != report) { pdf = null; msg = "Los datos han cambiado: crea el PDF otra vez." } }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Informe y exportar", onBack, icon = AllThisIcons.Export)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            AllThisCard(Modifier.fillMaxWidth()) {
                ChoiceChips(listOf(false, true), wholeYear, { if (it) "Año entero" else "Un mes" }, { wholeYear = it; pdf = null })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (wholeYear) {
                        MonthArrow(false, "Año anterior") { year--; pdf = null }
                        Text("$year", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink, modifier = Modifier.weight(1f).testTag("informe-periodo"))
                        MonthArrow(true, "Año siguiente") { year++; pdf = null }
                    } else {
                        MonthArrow(false) { if (month == 1) { month = 12; year-- } else month--; pdf = null }
                        WordText(Format.month(year, month), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink,
                            modifier = Modifier.weight(1f).testTag("informe-periodo"))
                        MonthArrow(true) { if (month == 12) { month = 1; year++ } else month++; pdf = null }
                    }
                }
                val (from, to) = MonthReports.range(year, if (wholeYear) null else month)
                val n = (data.movements + data.heldMovements).count { !it.isDemo && it.date >= from.toString() && it.date <= to.toString() }
                Soft("$n movimiento${if (n == 1) "" else "s"} en este periodo (los de ejemplo no se exportan).")
                PrimaryButton("Exportar movimientos (CSV)", {
                    val name = "AllThis-movimientos-" + if (wholeYear) "$year" else "$year-${month.toString().padStart(2, '0')}"
                    BackupFiles.share("$name.csv", FinMath.csv(data.movements, data.heldMovements, from, to))
                    msg = "CSV preparado: fecha, importe, tipo, categoría, concepto, nota, estado y si cuenta. Se abre con Excel o Numbers (separador «;»)."
                }, Modifier.fillMaxWidth().padding(top = 6.dp).testTag("exportar-csv"), enabled = n > 0, icon = AllThisIcons.Share)
            }
            if (!wholeYear) AllThisCard(Modifier.fillMaxWidth().testTag("informe-vista")) {
                MonthReports.lines(report).drop(1).forEach { l ->
                    when (l.style) {
                        com.allthis.ios.data.PdfStyle.HEADING -> Text(l.text, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink, modifier = Modifier.padding(top = 6.dp))
                        com.allthis.ios.data.PdfStyle.NOTE -> Soft(l.text)
                        else -> Row {
                            Text(l.text, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
                            if (l.value.isNotBlank()) Text(l.value, color = AllThisColors.Ink)
                        }
                    }
                }
                PrimaryButton("Crear el PDF del informe", {
                    pdf = PdfRender.render(MonthReports.doc(report))?.let { report to it }
                    msg = if (pdf == null) "No se pudo crear el PDF. Prueba otra vez." else "PDF listo. Guárdalo en Documentos o compártelo."
                }, Modifier.fillMaxWidth().padding(top = 8.dp).testTag("informe-pdf"), icon = AllThisIcons.Pdf)
                pdf?.takeIf { it.first == report }?.second?.let { bytes ->
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        SubtleButton("Guardar en Documentos", {
                            scope.launch {
                                msg = when (val res = store.saveMonthReportPdf(bytes, report)) {
                                    is Docs.Imported.Added -> "Guardado en Documentos › Banco."
                                    is Docs.Imported.Duplicate -> "Ya estaba en Documentos («${res.existing.title}»)."
                                    is Docs.Imported.Failed -> res.reason
                                }
                            }
                        }, Modifier.testTag("informe-guardar"), icon = AllThisIcons.Files)
                        SubtleButton("Compartir", { FileIo.shareBytes(bytes, MonthReports.fileName(report)) }, Modifier.testTag("informe-compartir"), icon = AllThisIcons.Share)
                    }
                }
                Soft("Sin salud, sin la bóveda, sin las secciones protegidas con Face ID y sin datos de ejemplo.", Modifier.padding(top = 6.dp))
            }
            AllThisCard(Modifier.fillMaxWidth()) {
                SwitchRow("Avisarme el día 1 para ver el informe", data.monthReportNotice, { store.setMonthReportNotice(it); if (it) store.askNotify() }, Modifier.testTag("informe-aviso"),
                    subtitle = "«Tu noviembre en AllThis».")
                if (data.monthReportNotice) RemindersOffNote(data, store)
            }
            msg?.let { Text(it, color = AllThisColors.SageDeep, modifier = Modifier.testTag("informe-mensaje")) }
        }
    }
}

// ───────────────────────────── Fichar con Atajos ─────────────────────────────

/** En la pantalla de Fichaje: pausa en curso y los enlaces listos para pegar en una automatización de Atajos. */
@Composable
fun ClockShortcutsCard(data: AppData, store: Store) {
    var copied by remember { mutableStateOf<String?>(null) }
    val open = data.clock.firstOrNull { it.end == null }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    if (open != null) AllThisCard(Modifier.fillMaxWidth().testTag("fichaje-pausa")) {
        val from = open.pauseFrom
        if (from != null) Text("En pausa desde las ${com.allthis.ios.data.Time.hhmm(from)}", color = AllThisColors.Ink)
        SubtleButton(if (from != null) "Terminar la pausa" else "Empezar una pausa", { copied = store.clockByLink(ClockAction.PAUSE).text },
            Modifier.testTag("fichaje-pausa-boton"), icon = AllThisIcons.Pause)
    }
    AllThisCard(Modifier.fillMaxWidth().testTag("fichaje-atajos")) {
        Title("Fichar al llegar y al salir (Atajos)")
        Soft("En Atajos › Automatización crea «Al llegar a» y «Al salir de» tu trabajo (o «NFC» con una pegatina en la taquilla), elige «Abrir URL» con el " +
            "enlace copiado aquí y desactiva «Preguntar antes de ejecutar». AllThis ficha con la hora real y enseña «Deshacer».")
        Soft("Como AllThis va dentro de LiveContainer, el enlace abre LiveContainer y este abre AllThis: el iPhone tiene que estar desbloqueado " +
            "(con el iPhone bloqueado iOS puede pedir que lo desbloquees antes). Pruébalo una vez antes de fiarte.", Modifier.padding(top = 4.dp))
        if ("work.clock" in data.lockedNodes) Soft("Fichaje está protegido con Face ID: el enlace también lo pide antes de fichar.",
            Modifier.padding(top = 4.dp).testTag("fichaje-atajos-faceid"))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(ClockAction.IN to "Entrada", ClockAction.OUT to "Salida", ClockAction.PAUSE to "Pausa", ClockAction.TOGGLE to "Alternar").forEach { (a, label) ->
                SubtleButton("Copiar «$label»", {
                    Clipboard.copy(IncomingLinks.viaLiveContainer(ClockLinks.url(a)))
                    copied = "Enlace de «$label» copiado (para LiveContainer). Por dentro abre ${ClockLinks.url(a)}."
                }, Modifier.testTag("fichaje-copiar-${a.label}"), icon = AllThisIcons.Copy)
            }
        }
        copied?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.SageDeep, modifier = Modifier.testTag("fichaje-atajos-mensaje")) }
    }
    }
}

/** Lo que ya se hizo con cada enlace de fichaje (volver a la pantalla no ficha dos veces). */
internal object ClockLinkStates {
    val states = MutableStateFlow<Map<Incoming.Clock, ClockLinkResult>>(emptyMap())
    val undone = MutableStateFlow<Set<Incoming.Clock>>(emptySet())
    fun run(item: Incoming.Clock, store: Store) {
        if (states.value[item] != null) return
        val r = store.clockByLink(item.action)
        states.value = (if (states.value.size > 20) emptyMap() else states.value) + (item to r)
    }
}

/** `allthis://fichar`: se aplica al momento y se enseña lo que ha pasado, con «Deshacer». */
@Composable
fun IncomingClockScreen(item: Incoming.Clock, store: Store, onOpenClock: () -> Unit, onBack: () -> Unit) {
    val all by ClockLinkStates.states.collectAsState()
    val undone by ClockLinkStates.undone.collectAsState()
    LaunchedEffect(item) { ClockLinkStates.run(item, store) }
    val r = all[item]
    var problem by remember(item) { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Fichaje", onBack, icon = AllThisIcons.PunchClock)
        Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when {
                r == null -> Soft("Fichando…")
                item in undone -> AllThisCard(Modifier.fillMaxWidth().testTag("fichar-deshecho")) { Text("Deshecho: el fichaje ha vuelto a como estaba.", color = AllThisColors.Ink) }
                else -> {
                    AllThisCard(Modifier.fillMaxWidth().testTag(if (r.done) "fichar-hecho" else "fichar-nada")) {
                        Text(r.text, color = if (r.done) AllThisColors.Ink else AllThisColors.Danger, fontWeight = FontWeight.SemiBold)
                        if (!r.done) Soft("No se ha cambiado nada.")
                    }
                    if (r.done) SubtleButton("Deshacer", {
                        if (store.undoClockLink(r)) ClockLinkStates.undone.value = ClockLinkStates.undone.value + item
                        else problem = "Ese fichaje ya se ha cambiado después; corrígelo en Fichaje."
                    }, Modifier.testTag("fichar-deshacer"), icon = AllThisIcons.Undo)
                }
            }
            problem?.let { Text(it, color = AllThisColors.Danger) }
            PrimaryButton("Ver fichajes", onOpenClock, Modifier.fillMaxWidth().testTag("fichar-ver"))
        }
    }
}
