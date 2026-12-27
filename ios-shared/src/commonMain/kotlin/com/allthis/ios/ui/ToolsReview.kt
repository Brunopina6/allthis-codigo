package com.allthis.ios.ui

import com.allthis.core.designsystem.component.perRow
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.allthis.feature.dashboard.nodeStyle
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Calc
import com.allthis.ios.data.Clipboard
import com.allthis.ios.data.EcbRates
import com.allthis.ios.data.Format
import com.allthis.ios.data.Money
import com.allthis.ios.data.Net
import com.allthis.ios.data.askNotify
import com.allthis.ios.data.Pomodoro
import com.allthis.ios.data.SplitBill
import com.allthis.ios.data.Store
import com.allthis.ios.data.TimerItem
import com.allthis.ios.data.TimerMath
import com.allthis.ios.data.Units
import com.allthis.ios.data.Vat
import kotlinx.coroutines.delay

// =====================================================================================================
// Revisión de Herramientas (8-dic): temporizadores con pomodoro y calculadoras como en Android
// (feature-tools `TimersScreen` y `CalcScreen`).
// =====================================================================================================

@Composable
private fun RTitle(text: String) = Text(text, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)

@Composable
private fun RSoft(text: String, modifier: Modifier = Modifier) = Text(text, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = modifier)

@Composable
private fun RBig(text: String, modifier: Modifier = Modifier) = Text(text, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink, modifier = modifier)

@Composable
private fun rememberTick(stepMs: Long): Long {
    var now by remember { mutableLongStateOf(Store.now()) }
    LaunchedEffect(stepMs) { while (true) { delay(stepMs); now = Store.now() } }
    return now
}

// ───────────────────────────── Temporizadores ─────────────────────────────

/**
 * Varios temporizadores a la vez y pomodoro (concentración, descanso y descanso largo tras la última ronda), como Android.
 * Avisan con UserNotifications aunque la app esté cerrada.
 */
@Composable
fun TimersScreen(data: AppData, store: Store, onBack: () -> Unit) {
    val now = rememberTick(250)
    var mode by rememberField("Temporizador")
    var min by rememberField("5")
    var label by rememberField("")
    var work by rememberField("25")
    var brk by rememberField("5")
    var long by rememberField("15")
    var rounds by rememberField("4")
    var warn by rememberField<String?>(null)
    // Se pulsó «Crear sin empezar» con una duración no válida (también con el campo vacío).
    var triedInvalid by remember { mutableStateOf(false) }
    var editing by rememberField<TimerItem?>(null)
    var deleting by remember { mutableStateOf<TimerItem?>(null) }
    fun ask() = store.askNotify { ok -> if (!ok) warn = "Sin permiso de avisos: el temporizador funciona, pero no sonará con la app cerrada." }
    fun add(name: String, seconds: Int, start: Boolean = true) { ask(); store.addTimer(name, seconds, start) }
    editing?.let { t ->
        val close = { editing = null }
        IfStillExists(t.id, data.timers.firstOrNull { it.id == t.id }, close) { now -> if (now != null) TimerEditScreen(now, { l, s, w, b, lg, r -> store.editTimer(t.id, l, s, w, b, lg, r); close() }, close) }
        return
    }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Temporizadores", onBack, icon = nodeStyle("tools.timers").icon)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    RTitle("Nuevo")
                    Spacer(Modifier.height(8.dp))
                    ChoiceChips(listOf("Temporizador", "Pomodoro"), mode, { it }, { mode = it })
                    Spacer(Modifier.height(8.dp))
                    if (mode == "Temporizador") {
                        FlowRow(maxItemsInEachRow = perRow(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AllThisTextField(min, { min = it.filter { c -> c.isDigit() || c == ',' || c == '.' } }, "Minutos", Modifier.weight(1f).testTag("minutos"), number = true)
                            AllThisTextField(label, { label = it.take(40) }, "Nombre (opcional)", Modifier.weight(1.4f).testTag("nombre-temporizador"))
                        }
                        Spacer(Modifier.height(8.dp))
                        val secs = Calc.parse(min)?.let { (it * 60).toInt() }?.takeIf { it in 1..TimerMath.MAX_SECONDS }
                        PrimaryButton("Empezar", { add(label, secs!!); label = "" }, Modifier.fillMaxWidth().testTag("empezar"), enabled = secs != null, icon = AllThisIcons.Play)
                        // 9-dic: este botón no se puede desactivar y, con una duración no válida (vacía, 0 o más de 24 h), cerraba la app.
                        SubtleButton("Crear sin empezar", {
                            if (secs == null) triedInvalid = true else { add(label, secs, start = false); label = ""; triedInvalid = false }
                        }, Modifier.fillMaxWidth().testTag("crear-temporizador"))
                        // 9-dic (2.ª ronda): con el campo vacío el aviso no salía y el botón parecía no responder; ahora sale al pulsarlo.
                        TimerMath.durationWarning(min, secs != null, triedInvalid)?.let {
                            Text(it, color = AllThisColors.Danger, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("aviso-duracion"))
                        }
                        Spacer(Modifier.height(6.dp))
                        ChoiceChips(listOf(1, 3, 5, 10, 15, 20, 30, 45, 60), -1, { "$it min" }, { add("", it * 60) })
                    } else {
                        FlowRow(maxItemsInEachRow = perRow(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AllThisTextField(work, { work = it.filter(Char::isDigit) }, "Concentración (min)", Modifier.weight(1f).testTag("pomodoro-trabajo"), number = true)
                            AllThisTextField(brk, { brk = it.filter(Char::isDigit) }, "Descanso (min)", Modifier.weight(1f).testTag("pomodoro-descanso"), number = true)
                        }
                        FlowRow(maxItemsInEachRow = perRow(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AllThisTextField(long, { long = it.filter(Char::isDigit) }, "Descanso largo (min)", Modifier.weight(1f).testTag("pomodoro-largo"), number = true)
                            AllThisTextField(rounds, { rounds = it.filter(Char::isDigit) }, "Rondas", Modifier.weight(1f).testTag("pomodoro-rondas"), number = true)
                        }
                        AllThisTextField(label, { label = it.take(40) }, "Nombre (estudio, trabajo…)", Modifier.fillMaxWidth().testTag("nombre-pomodoro"))
                        Spacer(Modifier.height(8.dp))
                        val w = work.toIntOrNull() ?: 0; val b = brk.toIntOrNull() ?: 0; val l = long.toIntOrNull() ?: 0; val r = rounds.toIntOrNull() ?: 0
                        val ok = Pomodoro.valid(w, b, l, r)
                        if (!ok) Text("Revisa los minutos: concentración 1–180, descanso 1–60, descanso largo 1–120 y entre 1 y 12 rondas.", color = AllThisColors.Danger, style = MaterialTheme.typography.bodySmall)
                        PrimaryButton("Empezar pomodoro", { ask(); store.addPomodoro(label, w, b, l, r); label = "" }, Modifier.fillMaxWidth().testTag("empezar-pomodoro"), enabled = ok, icon = AllThisIcons.Play)
                    }
                }
            }
            warn?.let { item { AllThisCard(Modifier.fillMaxWidth()) { Text(it, color = AllThisColors.Ink) } } }
            if (data.timers.isEmpty()) item { EmptyState(AllThisIcons.Timer, "Sin temporizadores", "Crea los que uses a menudo (la pasta, la lavadora, un pomodoro para estudiar). Puedes tener varios a la vez y avisan aunque cierres la app.") }
            items(data.timers.sortedWith(compareBy({ !it.running }, { it.left(now) })), key = { it.id }) { t -> TimerCard(t, now, store, { ask(); store.startTimer(t.id) }, { editing = t }, { deleting = t }) }
            item { RSoft("Cuando termina, suena el aviso aunque la app esté cerrada.") }
        }
    }
    deleting?.let { t ->
        ConfirmDelete(if (t.running) "¿Eliminar «${t.label}»? Está en marcha: se cancela también su aviso." else "¿Eliminar «${t.label}»?",
            { store.deleteTimer(t.id); deleting = null }, { deleting = null })
    }
}

@Composable
private fun TimerCard(t: TimerItem, now: Long, store: Store, start: () -> Unit, edit: () -> Unit, delete: () -> Unit) {
    val left = t.left(now)
    val over = t.over(now)
    val total = (t.totalSec * 1000L).coerceAtLeast(1)
    AllThisCard(Modifier.fillMaxWidth().testTag("temporizador")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                RSoft(t.label)
                if (t.pomodoro) Text("${Pomodoro.label(t.phase)} · ronda ${t.round} de ${t.rounds}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("fase"))
                Text(if (over) "¡Tiempo!" else com.allthis.ios.data.Time.clock(left), fontSize = 34.sp, fontWeight = FontWeight.Bold,
                    color = if (over) AllThisColors.Danger else AllThisColors.Ink, modifier = Modifier.testTag("restante"))
                RSoft(when { over -> "¡Terminado!"; t.running -> "En marcha"; left < total -> "En pausa"; else -> TimerMath.label(t.totalSec) })
            }
            IconButton(delete) { Icon(AllThisIcons.Delete, "Quitar temporizador", tint = AllThisColors.InkSoft) }
        }
        LinearProgressIndicator(progress = { if (over) 1f else (1f - left.toFloat() / total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth(), color = ThemeState.current.accent)
        Row {
            when {
                over && t.pomodoro -> {
                    val next = Pomodoro.next(t.phase, t.round, t.rounds).first
                    SubtleButton(if (next == Pomodoro.WORK) "Volver a concentrarme" else "Empezar ${Pomodoro.label(next).lowercase()}", { store.nextPhase(t.id) }, Modifier.testTag("siguiente-fase"), icon = AllThisIcons.Play)
                    SubtleButton("Terminar", { store.resetPomodoro(t.id) }, color = AllThisColors.InkSoft)
                }
                over -> {
                    SubtleButton("Otra vez", { store.resetTimer(t.id); start() }, Modifier.testTag("otra-vez"))
                    SubtleButton("Hecho", { store.resetTimer(t.id) }, color = AllThisColors.InkSoft)
                }
                t.running -> {
                    SubtleButton("Pausar", { store.pauseTimer(t.id) }, icon = AllThisIcons.Pause)
                    SubtleButton("+1 min", { store.plusMinute(t.id) })
                    SubtleButton("Reiniciar", { store.resetTimer(t.id) })
                }
                else -> {
                    SubtleButton(if (left < total) "Seguir" else "Empezar", start, icon = AllThisIcons.Play)
                    SubtleButton("+1 min", { store.plusMinute(t.id) })
                    if (left < total || (t.pomodoro && (t.round > 1 || t.phase != Pomodoro.WORK))) SubtleButton("Reiniciar", { if (t.pomodoro) store.resetPomodoro(t.id) else store.resetTimer(t.id) })
                    SubtleButton("Editar", edit, Modifier.testTag("editar-temporizador"), color = AllThisColors.InkSoft)
                }
            }
        }
    }
}

@Composable
private fun TimerEditScreen(t: TimerItem, onSave: (String, Int, Int, Int, Int, Int) -> Unit, onBack: () -> Unit) {
    var label by rememberField(t.label, true, t.id)
    // Horas, minutos y segundos son un solo campo: si cambia fuera, cambia entero.
    var time by rememberField(listOf(t.totalSec / 3600, (t.totalSec % 3600) / 60, t.totalSec % 60).map(Int::toString), true, t.id)
    val (h, m, s) = time
    var work by rememberField(t.workMin.toString(), true, t.id)
    var brk by rememberField(t.breakMin.toString(), true, t.id)
    var long by rememberField(t.longBreakMin.toString(), true, t.id)
    var rounds by rememberField(t.rounds.toString(), true, t.id)
    fun n(x: String) = x.trim().toIntOrNull() ?: 0
    val secs = n(h) * 3600 + n(m) * 60 + n(s)
    val error = when {
        !t.pomodoro && (secs <= 0 || secs > TimerMath.MAX_SECONDS) -> "Elige una duración entre 1 segundo y 24 horas."
        t.pomodoro && !Pomodoro.valid(n(work), n(brk), n(long), n(rounds)) -> "Revisa los minutos: concentración 1–180, descanso 1–60, descanso largo 1–120 y entre 1 y 12 rondas."
        else -> null
    }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Editar temporizador", onBack, icon = AllThisIcons.Timer)
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            AllThisTextField(label, { label = it.take(40) }, "Nombre", Modifier.fillMaxWidth().testTag("editar-nombre"))
            if (t.pomodoro) {
                FlowRow(maxItemsInEachRow = perRow(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AllThisTextField(work, { work = it.filter(Char::isDigit) }, "Concentración (min)", Modifier.weight(1f), number = true)
                    AllThisTextField(brk, { brk = it.filter(Char::isDigit) }, "Descanso (min)", Modifier.weight(1f), number = true)
                }
                FlowRow(maxItemsInEachRow = perRow(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AllThisTextField(long, { long = it.filter(Char::isDigit) }, "Descanso largo (min)", Modifier.weight(1f), number = true)
                    AllThisTextField(rounds, { rounds = it.filter(Char::isDigit) }, "Rondas", Modifier.weight(1f), number = true)
                }
            } else FlowRow(maxItemsInEachRow = perRow(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AllThisTextField(h, { time = listOf(it.filter(Char::isDigit).take(2), m, s) }, "Horas", Modifier.weight(1f).testTag("editar-horas"), number = true)
                AllThisTextField(m, { time = listOf(h, it.filter(Char::isDigit).take(3), s) }, "Minutos", Modifier.weight(1f).testTag("editar-minutos"), number = true)
                AllThisTextField(s, { time = listOf(h, m, it.filter(Char::isDigit).take(3)) }, "Segundos", Modifier.weight(1f).testTag("editar-segundos"), number = true)
            }
            error?.let { FieldError(it) }
        }
        FormSaveBar {
            PrimaryButton("Guardar", { onSave(label, secs, n(work), n(brk), n(long), n(rounds)) }, Modifier.fillMaxWidth().testTag("guardar-temporizador"), enabled = error == null)
        }
    }
}

// ───────────────────────────── Calculadoras y conversores ─────────────────────────────

@Composable
fun CalcScreen(data: AppData, store: Store, onBack: () -> Unit) {
    val tabs = listOf("Calculadora", "Porcentajes", "IVA", "Cuenta", "Unidades", "Monedas")
    var tab by rememberField(tabs.first())
    // Cada calculadora conserva lo suyo, también al mirar otra.
    val cards = rememberSaveableStateHolder()
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Calculadoras", onBack, icon = nodeStyle("tools.calc").icon)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { ChoiceChips(tabs, tab, { it }, { tab = it }) }
            card(cards, tab) {
                when (tab) {
                    "Calculadora" -> BasicCalc()
                    "Porcentajes" -> PercentCalc()
                    "IVA" -> VatCalc()
                    "Cuenta" -> SplitCalc()
                    "Unidades" -> UnitsCalc()
                    else -> CurrencyCalc(data, store)
                }
            }
        }
    }
}

@Composable
private fun BasicCalc() {
    var expr by rememberField("")
    var degrees by rememberField(true)
    var scientific by rememberField(false)
    var copied by remember { mutableStateOf(false) }
    val result = if (expr.isBlank()) null else runCatching { Calc.eval(expr, degrees) }
    AllThisCard(Modifier.fillMaxWidth()) {
        AllThisTextField(expr, { expr = it; copied = false }, "Operación", Modifier.fillMaxWidth().testTag("operacion"),
            supporting = "Ejemplos: 12,5*3 · (20+5)/2 · 2^10 · 15% · raiz(81) · sen(30) · 2π")
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            ChoiceChips(listOf(false, true), scientific, { if (it) "Científica" else "Básica" }, { scientific = it }, Modifier.weight(1f))
            if (scientific) SubtleButton(if (degrees) "Grados" else "Radianes", { degrees = !degrees }, Modifier.testTag("grados"))
        }
        val keys = buildList {
            if (scientific) { addAll(listOf("sin(", "cos(", "tan(", "√", "ln(", "log(", "π", "e")) }
            addAll(listOf("7", "8", "9", "÷", "4", "5", "6", "×", "1", "2", "3", "−", "0", ",", "%", "+", "(", ")", "^", "√"))
        }
        keys.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth()) { row.forEach { k -> SubtleButton(k.removeSuffix("("), { expr += k; copied = false }, Modifier.weight(1f), color = AllThisColors.Ink) } }
        }
        Row(Modifier.fillMaxWidth()) {
            SubtleButton("Borrar", { expr = expr.dropLast(1) }, Modifier.weight(1f))
            SubtleButton("C", { expr = "" }, Modifier.weight(1f))
            // El resultado se escribe como Android (sin puntos de miles), así se puede seguir operando con él.
            SubtleButton("=", { result?.getOrNull()?.let { expr = Calc.format(it) } }, Modifier.weight(2f).testTag("igual"))
        }
        Spacer(Modifier.height(8.dp))
        when {
            result == null -> {}
            result.isSuccess -> {
                RBig("= ${Calc.format(result.getOrThrow())}", Modifier.testTag("resultado"))
                SubtleButton(if (copied) "Copiado" else "Copiar", { Clipboard.copy(Calc.format(result.getOrThrow())); copied = true }, Modifier.testTag("copiar-resultado"), icon = AllThisIcons.Copy)
            }
            else -> Text(result.exceptionOrNull()?.message ?: "No se puede calcular", color = AllThisColors.Danger)
        }
    }
}

@Composable
private fun NumBox(v: String, set: (String) -> Unit, label: String, tag: String, modifier: Modifier = Modifier.fillMaxWidth()) =
    AllThisTextField(v, set, label, modifier.testTag(tag), number = true, isError = v.isNotBlank() && Calc.parse(v) == null)

@Composable
private fun PercentCalc() {
    var p by rememberField("")
    var of by rememberField("")
    var before by rememberField("")
    var after by rememberField("")
    val pv = Calc.parse(p); val ov = Calc.parse(of)
    AllThisCard(Modifier.fillMaxWidth()) {
        NumBox(p, { p = it }, "Porcentaje (%)", "porcentaje")
        Spacer(Modifier.height(8.dp))
        NumBox(of, { of = it }, "Cantidad", "cantidad")
        Spacer(Modifier.height(8.dp))
        if (pv != null && ov != null) {
            Text("El ${Calc.show(pv)} % de ${Calc.show(ov)} es ${Calc.show(Money.percentOf(pv, ov), 2)}", color = AllThisColors.Ink, modifier = Modifier.testTag("resultado"))
            Text("Con descuento del ${Calc.show(pv)} %: ${Calc.show(Money.discount(ov, pv), 2)} (te ahorras ${Calc.show(Money.percentOf(pv, ov), 2)})", color = AllThisColors.Ink)
            Text("Con subida del ${Calc.show(pv)} %: ${Calc.show(ov * (1 + pv / 100), 2)}", color = AllThisColors.Ink)
            Money.whatPercent(pv, ov)?.let { Text("${Calc.show(pv)} es el ${Calc.show(it, 2)} % de ${Calc.show(ov)}", color = AllThisColors.InkSoft) }
        } else RSoft("Escribe un porcentaje y una cantidad.")
    }
    Spacer(Modifier.height(10.dp))
    // «Subida o bajada» de Android: variación en % entre dos cantidades.
    AllThisCard(Modifier.fillMaxWidth()) {
        RTitle("Subida o bajada")
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumBox(before, { before = it }, "Antes", "antes", Modifier.weight(1f))
            NumBox(after, { after = it }, "Ahora", "ahora", Modifier.weight(1f))
        }
        val a = Calc.parse(before); val b = Calc.parse(after)
        val ch = if (a != null && b != null) Money.change(a, b) else null
        Spacer(Modifier.height(8.dp))
        if (ch != null) Text("Variación: ${if (ch > 0) "+" else ""}${Calc.format(ch)} %", color = AllThisColors.Ink, fontWeight = FontWeight.SemiBold, modifier = Modifier.testTag("variacion"))
        else RSoft("Escribe las dos cantidades (la de antes no puede ser 0).")
    }
}

@Composable
private fun VatCalc() {
    var amount by rememberField("")
    var rate by rememberField(21)
    var withVat by rememberField(false)
    val cents = SplitBill.cents(amount)
    AllThisCard(Modifier.fillMaxWidth()) {
        NumBox(amount, { amount = it }, if (withVat) "Total con IVA (€)" else "Importe (€)", "importe-iva")
        Spacer(Modifier.height(8.dp))
        ChoiceChips(Vat.RATES, rate, { "$it %" }, { rate = it })
        ChoiceChips(listOf(false, true), withVat, { if (it) "Ya lleva IVA" else "Sin IVA" }, { withVat = it })
        Spacer(Modifier.height(8.dp))
        if (cents != null) {
            // Al céntimo, como Android: base y cuota suman siempre el total.
            val add = Vat.fromBase(cents, rate); val take = Vat.fromTotal(cents, rate)
            if (!withVat) {
                Text("Sumando IVA: ${Calc.show(add.totalCents / 100.0, 2)} € (IVA ${Calc.show(add.vatCents / 100.0, 2)} €)", color = AllThisColors.Ink, modifier = Modifier.testTag("resultado"))
                Text("Quitando IVA: ${Calc.show(take.baseCents / 100.0, 2)} € (IVA ${Calc.show(take.vatCents / 100.0, 2)} €)", color = AllThisColors.InkSoft)
            } else {
                Text("Base imponible: ${SplitBill.money(take.baseCents)}", color = AllThisColors.Ink, modifier = Modifier.testTag("resultado"))
                Text("IVA ($rate %): ${SplitBill.money(take.vatCents)}", color = AllThisColors.Ink)
                Text("Total: ${SplitBill.money(take.totalCents)}", color = AllThisColors.Ink, fontWeight = FontWeight.SemiBold)
            }
        } else RSoft("Escribe un importe.")
    }
}

@Composable
private fun SplitCalc() {
    var total by rememberField("")
    var people by rememberField("2")
    var tip by rememberField(0)
    val cents = SplitBill.cents(total)
    val n = people.toIntOrNull()
    val r = if (cents != null && n != null && n in 1..100) SplitBill.split(cents, n, tip) else null
    AllThisCard(Modifier.fillMaxWidth()) {
        NumBox(total, { total = it }, "Total de la cuenta (€)", "total-cuenta")
        Spacer(Modifier.height(8.dp))
        AllThisTextField(people, { people = it.filter(Char::isDigit).take(3) }, "Personas (1–100)", Modifier.fillMaxWidth().testTag("personas"), number = true)
        Spacer(Modifier.height(8.dp))
        RSoft("Propina")
        ChoiceChips(listOf(0, 5, 10, 15), tip, { if (it == 0) "Sin propina" else "$it %" }, { tip = it })
        Spacer(Modifier.height(8.dp))
        if (r != null) {
            if (tip > 0) Text("Propina: ${SplitBill.money(r.tipCents)} · Total: ${SplitBill.money(r.totalCents)}", color = AllThisColors.InkSoft)
            // Los céntimos que sobran se reparten de uno en uno: la suma cuadra exacta (como Android).
            val groups = r.shares.groupingBy { it }.eachCount().entries.sortedByDescending { it.key }
            if (groups.size == 1) RBig("${Calc.show(groups.first().key / 100.0, 2)} € cada uno", Modifier.testTag("resultado"))
            else {
                groups.forEachIndexed { i, (c, k) ->
                    Text((if (k == 1) "1 persona paga " else "$k personas pagan ") + SplitBill.money(c), color = AllThisColors.Ink, fontWeight = FontWeight.SemiBold,
                        modifier = if (i == 0) Modifier.testTag("resultado") else Modifier)
                }
                RSoft("Los céntimos que sobran se reparten para que la suma cuadre exacta.")
            }
        } else RSoft("Escribe el total y cuántas personas sois (de 1 a 100).")
    }
}

@Composable
private fun UnitsCalc() {
    var group by rememberField(Units.groups.keys.first())
    val units = Units.groups.getValue(group)
    var from by rememberField(units[0].name, false, group)
    var to by rememberField(units[1].name, false, group)
    var v by rememberField("1")
    AllThisCard(Modifier.fillMaxWidth()) {
        ChoiceChips(Units.groups.keys.toList(), group, { it }, { group = it })
        Spacer(Modifier.height(10.dp))
        NumBox(v, { v = it }, "Valor", "valor-unidad")
        Spacer(Modifier.height(6.dp)); RSoft("De")
        ChoiceChips(units.map { it.name }, from, { it }, { from = it })
        Spacer(Modifier.height(6.dp)); RSoft("A")
        ChoiceChips(units.map { it.name }, to, { it }, { to = it })
        Spacer(Modifier.height(10.dp))
        val value = Calc.parse(v)
        val r = value?.let { Units.convert(group, it, from, to) }
        if (r != null) RBig("${Calc.format(r, significant = 6)} $to", Modifier.testTag("resultado")) else RSoft("Escribe un valor válido.")
        // Como Android: también todas las demás unidades del grupo a la vez.
        if (value != null) units.filter { it.name != from && it.name != to }.forEach { u ->
            Units.convert(group, value, from, u.name)?.let { Text("${Calc.format(it, significant = 6)} ${u.name}", color = AllThisColors.InkSoft, style = MaterialTheme.typography.bodySmall) }
        }
        if (group == "Volumen") Text("Cucharada = 15 ml y cucharadita = 5 ml (medidas de cocina habituales).", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
    }
}

/** Tipos del BCE. Sin conexión usa los últimos descargados y lo dice (como Android). */
@Composable
private fun CurrencyCalc(data: AppData, store: Store) {
    var table by remember { mutableStateOf(data.ecbCache.takeIf { it.isNotBlank() }?.let(EcbRates::parse)) }
    var state by remember { mutableStateOf(if (table == null) "Descargando los tipos del BCE…" else "") }
    var offline by remember { mutableStateOf(false) }
    var amount by rememberField("100")
    var from by rememberField("EUR")
    var to by rememberField("USD")
    var all by rememberField(false)
    var reload by remember { mutableStateOf(0) }
    LaunchedEffect(reload) {
        Net.get(EcbRates.URL) { xml ->
            val t = xml?.let(EcbRates::parse)
            if (t != null) { table = t; offline = false; state = ""; store.update { it.copy(ecbCache = xml, ecbCacheAt = Store.now()) } }
            else if (table != null) offline = true
            else state = "No se pudieron descargar los tipos. Comprueba la conexión."
        }
    }
    AllThisCard(Modifier.fillMaxWidth()) {
        val t = table
        if (t == null) { RSoft(state, Modifier.testTag("estado-monedas")); SubtleButton("Reintentar", { reload++ }); return@AllThisCard }
        NumBox(amount, { amount = it }, "Cantidad en $from", "cantidad-moneda")
        val common = listOf("EUR", "USD", "GBP", "CHF", "JPY", "MXN", "CNY").filter { t.rate(it) != null }
        val list = if (all) t.currencies else (common + listOf(from, to)).distinct()
        Spacer(Modifier.height(6.dp)); RSoft("De")
        ChoiceChips(list, from, { it }, { from = it })
        Spacer(Modifier.height(6.dp)); RSoft("A")
        ChoiceChips(list, to, { it }, { to = it })
        FlowRow {
            SubtleButton("Intercambiar", { val f = from; from = to; to = f }, Modifier.testTag("intercambiar"), icon = AllThisIcons.Swap)
            SubtleButton(if (all) "Menos monedas" else "Todas las monedas (${t.currencies.size})", { all = !all })
        }
        Spacer(Modifier.height(10.dp))
        val r = Calc.parse(amount)?.let { t.convert(it, from, to) }
        if (r != null) RBig("${Calc.show(r, if (r < 1) 4 else 2)} $to", Modifier.testTag("resultado"))
        t.convert(1.0, from, to)?.let { RSoft("1 $from = ${Calc.show(it, 4)} $to") }
        t.convert(1.0, to, from)?.let { RSoft("1 $to = ${Calc.show(it, 4)} $from") }
        RSoft("${EcbRates.names[from] ?: from} → ${EcbRates.names[to] ?: to}. Tipos oficiales del BCE del ${Format.date(t.date)}; tu banco aplicará su propio cambio.")
        if (offline) Text("Sin conexión: se usan los últimos tipos descargados (${Format.date(t.date)}).", color = AllThisColors.Danger, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("monedas-sin-conexion"))
    }
}
