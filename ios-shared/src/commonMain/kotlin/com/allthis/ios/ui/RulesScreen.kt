package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.component.spokenName
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.Screen
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.Categories
import com.allthis.ios.data.DeletedItems
import com.allthis.ios.data.Docs
import com.allthis.ios.data.Format
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.OwnNodes
import com.allthis.ios.data.OwnRule
import com.allthis.ios.data.RuleRun
import com.allthis.ios.data.RuleThen
import com.allthis.ios.data.RuleWhen
import com.allthis.ios.data.Rules
import com.allthis.ios.data.Store
import com.allthis.ios.data.TaskLots
import com.allthis.ios.data.clearRuleRuns
import com.allthis.ios.data.deleteRule
import com.allthis.ios.data.expenseCategories
import com.allthis.ios.data.pauseRules
import com.allthis.ios.data.runRules
import com.allthis.ios.data.saveRule
import com.allthis.ios.data.setRuleOn
import com.allthis.ios.data.undoRun

// Reglas propias (27-dic): lista con historial y editor con vista previa. El motor, en data/Rules.kt. Colores del tema activo.

private const val SAVE_FAILED = "No se ha podido guardar, así que no ha cambiado nada. Inténtalo otra vez."

private fun names(nodes: List<String>) = nodes.joinToString(" y ") { "«${OwnNodes.byId(it)?.name ?: it}»" }
/** «Usa «Finanzas» y «Recordatorios», protegidas con Face ID.» */
private fun uses(shut: List<String>) = "Usa ${names(shut)}, ${if (shut.size == 1) "protegida" else "protegidas"} con Face ID."

@Composable
private fun Head(text: String) = Text(text, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink,
    modifier = Modifier.padding(top = 8.dp).semantics { heading() })

@Composable
internal fun RulesScreen(data: AppData, store: Store, go: (Screen) -> Unit, back: () -> Unit) {
    val hidden = hiddenNow(data)
    var said by rememberField<Pair<String, String>?>(null)
    var clearing by remember { mutableStateOf(false) }
    if (clearing) ConfirmDelete("¿Vaciar el historial? Lo que hicieron las reglas se queda, pero ya no podrás deshacerlo desde aquí.", { clearing = false; store.clearRuleRuns() }, { clearing = false })
    val full = data.ownRules.size >= Rules.MAX_RULES
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Reglas", back, icon = AllThisIcons.Bolt) {
            if (!full) IconButton({ go(Screen.RuleEdit(null)) }, Modifier.testTag("regla-nueva")) { Icon(AllThisIcons.Add, "Nueva regla", tint = AllThisColors.SageDark) }
        }
        LazyColumn(Modifier.testTag("reglas"), contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 16.dp + LocalBottomNotice.current.space), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (data.ownRules.isEmpty()) {
                item { EmptyState(AllThisIcons.Bolt, "Todavía no hay reglas", "Una regla hace sola algo que siempre repites: cuando se acaba la leche, apuntarla en la compra; cuando el DNI va a caducar, crear la tarea.") }
                item { PrimaryButton("Nueva regla", { go(Screen.RuleEdit(null)) }, Modifier.fillMaxWidth().testTag("regla-primera"), icon = AllThisIcons.Add) }
            } else {
                item {
                    AllThisCard(Modifier.fillMaxWidth()) {
                        SwitchRow("Pausar todas", data.rulesPaused, { store.pauseRules(it) }, Modifier.testTag("reglas-pausa"),
                            subtitle = if (data.rulesPaused) "Ninguna regla hace nada. Al quitar la pausa, los gastos, las notas y lo que se acabe mientras tanto no contarán; las tareas atrasadas y lo que caduca, sí." else "Se miran al abrir AllThis y al volver a ella. Con la app cerrada no hacen nada.")
                    }
                }
                items(data.ownRules, key = { "r-" + it.id }) { r -> RuleCard(r, data, hidden, store) { go(Screen.RuleEdit(r.id)) } }
                if (full) item { Hint("Has llegado a ${Rules.MAX_RULES} reglas. Borra alguna para crear otra.") }
            }
            item { Hint("Las reglas nunca borran, pagan, envían ni consultan nada por internet. Si una sección está protegida con Face ID, las reglas que la usan se paran.", Modifier.testTag("reglas-limites")) }
            if (data.ruleRuns.isNotEmpty()) {
                item {
                    Head("Lo que han hecho")
                    SubtleButton("Vaciar historial", { clearing = true }, Modifier.testTag("reglas-vaciar"), icon = AllThisIcons.Delete)
                }
                items(data.ruleRuns.asReversed(), key = { "h-" + it.id }) { run ->
                    RunCard(run, run.nodes.filter { it in hidden }, said?.takeIf { it.first == run.id }?.second) {
                        val n = store.undoRun(run.id)
                        said = run.id to when (n) {
                            null -> SAVE_FAILED
                            0 -> "Todo esto ha cambiado después: se queda como está."
                            else -> ""
                        }
                    }
                }
            }
            if (!full) {
                item { Head("Ideas para empezar") }
                items(Rules.samples, key = { "e-" + it.id }) { s ->
                    AllThisCard(Modifier.fillMaxWidth().testTag("regla-ejemplo-${s.id}"), onClick = { go(Screen.RuleEdit(null, s.id)) }) {
                        Text(Rules.sentence(s), style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink)
                        Hint("Tócala para verla y cambiarla antes de encenderla.", Modifier.padding(top = 4.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun RuleCard(r: OwnRule, data: AppData, hidden: Set<String>, store: Store, open: () -> Unit) {
    // Lo que busca una regla también cuenta cosas (un comercio, una categoría): con su sección cerrada, solo se dice cuál es.
    val shut = Rules.nodes(r).filter { it in hidden }
    if (shut.isNotEmpty()) return AllThisCard(Modifier.fillMaxWidth().testTag("regla-${r.id}")) {
        Text("Regla parada", style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink)
        Hint("${uses(shut)} ${if (shut.size == 1) "Abre esa sección" else "Abre las dos secciones"} para ver la regla.", Modifier.testTag("regla-parada-${r.id}"))
    }
    val closed = Rules.protected(data, r)
    val problem = Rules.problem(r)
    AllThisCard(Modifier.fillMaxWidth().testTag("regla-${r.id}")) {
        SwitchRow(Rules.title(r), r.on, { store.setRuleOn(r.id, it) }, Modifier.testTag("regla-encendida-${r.id}"),
            subtitle = if (r.name.isBlank()) null else Rules.sentence(r), enabled = problem == null)
        when {
            problem != null -> Hint(problem)
            r.fromBackup && !r.on -> Hint("Llegó con una copia de seguridad y está apagada. Mírala antes de encenderla.", Modifier.testTag("regla-copia-${r.id}"))
            closed.isNotEmpty() -> Hint("Parada: ${names(closed)} ${if (closed.size == 1) "está protegida" else "están protegidas"} con Face ID.", Modifier.testTag("regla-parada-${r.id}"))
        }
        SubtleButton("Ver o cambiar", open, Modifier.testTag("regla-abrir-${r.id}").spokenName("Ver o cambiar ${Rules.title(r)}"), icon = AllThisIcons.Edit)
    }
}

@Composable
private fun RunCard(run: RuleRun, closed: List<String>, said: String?, undo: () -> Unit) {
    AllThisCard(Modifier.fillMaxWidth().testTag("hecho-${run.id}")) {
        val at = DeletedItems.whenText(run.at, Store.now()).replaceFirstChar { it.uppercase() }
        // El nombre y lo hecho llevan títulos de la sección: con ella cerrada no se enseñan.
        if (closed.isNotEmpty()) {
            Text(at, style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
            Hint("Abre ${names(closed)} para ver lo que hizo esta regla.", Modifier.testTag("hecho-cerrado-${run.id}"))
            return@AllThisCard
        }
        Text(run.name, style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
        Hint(at)
        Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            run.lines.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink) }
        }
        if (run.undoneAt > 0) {
            val kept = run.steps.size - run.undone
            Hint("Deshecho" + if (kept > 0) ". ${TaskLots.n(kept, "cambio se queda porque lo tocaste después.", "cambios se quedan porque los tocaste después.")}" else ".", Modifier.padding(top = 6.dp).semantics { liveRegion = LiveRegionMode.Polite }.testTag("hecho-deshecho-${run.id}"))
        } else SubtleButton("Deshacer", undo, Modifier.testTag("hecho-deshacer-${run.id}").spokenName("Deshacer ${run.name}, $at"), icon = AllThisIcons.Undo)
        if (!said.isNullOrBlank()) Hint(said, Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("hecho-dicho-${run.id}"))
    }
}

/** Una regla, de arriba abajo: cuándo, si, entonces y lo que haría con los datos de ahora. */
@Composable
internal fun RuleEditScreen(id: String?, sample: String?, data: AppData, store: Store, back: () -> Unit) {
    val stored = remember(id, sample) {
        if (id != null) data.ownRules.firstOrNull { it.id == id } else Rules.samples.firstOrNull { it.id == sample }
            ?: OwnRule("", whenCode = RuleWhen.PANTRY_DONE.code, thenCode = RuleThen.SHOP.code, what = Rules.suggested(RuleWhen.PANTRY_DONE, RuleThen.SHOP))
    }
    if (stored == null || id != null && data.ownRules.none { it.id == id }) {
        Column(Modifier.fillMaxSize()) { ScreenTopBar("Regla", back, icon = AllThisIcons.Bolt); EmptyState(AllThisIcons.Bolt, "Esta regla ya no existe", "Vuelve atrás para ver las que tienes.") }
        return
    }
    var r by rememberField(if (id == null) stored.copy(id = "") else stored)
    var amount by rememberField(if (stored.minCents > 0) Format.money(stored.minCents).removeSuffix("€").trim() else "")
    var days by rememberField(if (stored.days > 0) stored.days.toString() else "")
    var due by rememberField(if (stored.dueDays > 0) stored.dueDays.toString() else "")
    var failed by rememberField(false)
    var asking by remember { mutableStateOf(false) }
    var choosing by remember { mutableStateOf(false) }
    var sent by remember { mutableStateOf(false) }
    val w = RuleWhen.of(r.whenCode); val t = RuleThen.of(r.thenCode)

    val hidden = hiddenNow(data)
    val locks by NodeLock.locks.collectAsState()
    // Lo escrito antes de cerrarse la sección (un comercio, una categoría) también se tapa, sin perderlo. Lo que se escribe con ella ya
    // cerrada se ve mientras se escribe, hasta que se sale de la app.
    var seen by rememberField(locks)
    val typed = listOf(r.text, r.category, r.name, amount).any { it.isNotBlank() } || w != null && t != null && r.what != Rules.suggested(w, t)
    val shut = ((if (id == null) emptyList() else Rules.nodes(stored)) + (if (typed && seen != locks) Rules.nodes(r) else emptyList())).distinct().filter { it in hidden }
    if (shut.isNotEmpty()) return ShutRule(shut, back)
    LaunchedEffect(locks, hidden, typed) { if (!typed || Rules.nodes(r).none { closedNow(data, it) }) seen = locks }

    fun pickWhen(n: RuleWhen) {
        if (n == w) return
        val then = t?.takeIf { it in n.thens } ?: n.thens.first()
        r = r.copy(whenCode = n.code, thenCode = then.code, text = "", category = "", minCents = 0, days = 0, what = Rules.suggested(n, then)); amount = ""; days = ""
    }
    fun pickThen(n: RuleThen) { if (n != t && w != null) r = r.copy(thenCode = n.code, what = Rules.suggested(w, n)) }

    val cents = if (amount.isBlank()) 0L else Format.parseMoney(amount)
    val nDays = if (days.isBlank()) 0 else days.trim().toIntOrNull()?.takeIf { it in 0..365 }
    // Solo cuenta si se ve: con otro «entonces», ese campo no está para corregirlo.
    val nDue = if (due.isBlank() || t != RuleThen.TASK) 0 else due.trim().toIntOrNull()?.takeIf { it in 0..365 }
    val rule = r.copy(minCents = cents ?: 0, days = nDays ?: 0, dueDays = nDue ?: 0)
    val wrong = Rules.problem(rule) ?: if (cents == null || nDays == null || nDue == null) "Revisa los números marcados." else null

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(if (id == null) "Nueva regla" else "Regla", back, icon = AllThisIcons.Bolt) {
            if (id != null) IconButton({ asking = true }, Modifier.testTag("regla-borrar")) { Icon(AllThisIcons.Delete, "Borrar regla", tint = AllThisColors.InkMuted) }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp).testTag("regla-formulario"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AllThisCard(Modifier.fillMaxWidth()) {
                Head("Cuando")
                ChoiceChips(RuleWhen.entries, w, { it?.label.orEmpty() }, { it?.let(::pickWhen) }, Modifier.testTag("regla-cuando"))
                if (w != null) Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (w == RuleWhen.DOC || w == RuleWhen.PANTRY_DATE || w == RuleWhen.LATE)
                        AllThisTextField(days, { days = it.take(3) }, if (w == RuleWhen.LATE) "Días de atraso" else "Cuántos días antes", Modifier.fillMaxWidth().testTag("regla-dias"), number = true,
                            isError = nDays == null, supporting = if (nDays == null) "Entre 0 y 365." else if (w == RuleWhen.LATE) "Vacío: desde el día siguiente." else "Vacío: el mismo día.")
                }
            }
            if (w != null) AllThisCard(Modifier.fillMaxWidth()) {
                Head("Si")
                Hint("Todo esto es opcional: lo que dejes vacío da igual.")
                Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AllThisTextField(r.text, { r = r.copy(text = it.take(60)) }, if (w == RuleWhen.EXPENSE) "El comercio o la nota contiene" else "El texto contiene", Modifier.fillMaxWidth().testTag("regla-texto"))
                    if (w == RuleWhen.EXPENSE) AllThisTextField(amount, { amount = it.take(12) }, "Importe mínimo (€)", Modifier.fillMaxWidth().testTag("regla-importe"), number = true,
                        isError = cents == null, supporting = if (cents == null) "Escribe un importe, por ejemplo 12,50." else null)
                    val cats = when (w) { RuleWhen.EXPENSE -> if (w.node in hidden) Categories.expense else data.expenseCategories(); RuleWhen.DOC -> Docs.categories; else -> emptyList() }
                    // Son muchas: se ven al pedirlas.
                    if (cats.isNotEmpty()) {
                        if (choosing) ChoiceChips((listOf("") + cats + r.category).distinct(), r.category, { it.ifBlank { "Cualquier categoría" } }, { r = r.copy(category = it); choosing = false }, Modifier.testTag("regla-categoria"))
                        else SubtleButton(if (r.category.isBlank()) "Cualquier categoría · Cambiar" else "Categoría: ${r.category} · Cambiar", { choosing = true }, Modifier.testTag("regla-elegir-categoria"))
                    }
                }
            }
            if (w != null && t != null) AllThisCard(Modifier.fillMaxWidth()) {
                Head("Entonces")
                ChoiceChips(w.thens, t, { it.label }, ::pickThen, Modifier.testTag("regla-entonces"))
                Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (t in Rules.withText) {
                        AllThisTextField(r.what, { r = r.copy(what = it.take(Rules.MAX_WHAT)) },
                            when (t) { RuleThen.TASK -> "Tarea"; RuleThen.SHOP -> "Producto"; RuleThen.TAG -> "Etiqueta"; else -> "Carpeta" }, Modifier.fillMaxWidth().testTag("regla-que"))
                        if (t == RuleThen.TASK || t == RuleThen.SHOP) Hint(when (w) {
                            RuleWhen.EXPENSE -> "{nombre}, {importe} y {fecha} se cambian por los del gasto."
                            RuleWhen.NOTE -> "{nombre} se cambia por el título de la nota."
                            else -> "{nombre} y {fecha} se cambian por los que toquen."
                        })
                    }
                    if (t == RuleThen.TASK) AllThisTextField(due, { due = it.take(3) }, "Para dentro de cuántos días", Modifier.fillMaxWidth().testTag("regla-plazo"), number = true,
                        isError = nDue == null, supporting = if (nDue == null) "Entre 0 y 365." else "Vacío: para hoy.")
                    if (t == RuleThen.TASK) ChoiceChips(listOf(0, 1, 2), r.priority, { listOf("Prioridad normal", "Alta", "Urgente")[it] }, { r = r.copy(priority = it) })
                    if (t == RuleThen.PRIORITY) ChoiceChips(listOf(1, 2), r.priority.coerceIn(1, 2), { if (it == 1) "Alta" else "Urgente" }, { r = r.copy(priority = it) })
                    Text("Como mucho, cada vez", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkSoft)
                    ChoiceChips(listOf(1, 5, 10, 20), r.max, { TaskLots.n(it, "cambio", "cambios") }, { r = r.copy(max = it) }, Modifier.testTag("regla-tope"))
                }
            }
            AllThisTextField(r.name, { r = r.copy(name = it.take(60)) }, "Nombre (opcional)", Modifier.fillMaxWidth().testTag("regla-nombre"))
            if (wrong == null) Preview(rule, data)
        }
        FormSaveBar {
            if (wrong != null) Hint(wrong, Modifier.padding(bottom = 6.dp).testTag("regla-falta"))
            if (failed) FieldError(SAVE_FAILED, Modifier.padding(bottom = 6.dp))
            PrimaryButton(if (id == null) "Guardar y encender" else "Guardar cambios", {
                // Lo que se ha visto en la vista previa se hace al guardar; lo demás, al abrir AllThis o al volver.
                if (!sent) {
                    val saved = store.saveRule(rule)
                    failed = saved == null
                    // Dos toques seguidos no la guardan dos veces.
                    if (saved != null) { sent = true; store.runRules(only = saved); back() }
                }
            }, Modifier.fillMaxWidth().testTag("regla-guardar"), enabled = wrong == null)
        }
    }
    if (asking) ConfirmDelete("¿Borrar esta regla? Lo que ya hizo se queda, y podrás deshacerlo desde el historial.", { asking = false; store.deleteRule(id!!); back() }, { asking = false })
}

/** En lugar de la regla mientras alguna sección que usa está cerrada. Un solo Face ID las abre todas, y el formulario sigue como estaba. */
@Composable
private fun ShutRule(shut: List<String>, back: () -> Unit) {
    var failed by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().testTag("regla-cerrada")) {
        ScreenTopBar("Regla", back, icon = AllThisIcons.Bolt)
        EmptyState(AllThisIcons.Lock, if (shut.size == 1) "Sección cerrada" else "Secciones cerradas", uses(shut) + " Lo que estabas cambiando sigue aquí.")
        PrimaryButton("Abrir con ${Biometrics.kind() ?: "el código"}", { Biometrics.authenticate("Abrir ${names(shut)}") { ok -> failed = !ok; if (ok) shut.forEach(NodeLock::unlock) } },
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("regla-desbloquear"), icon = AllThisIcons.LockOpen)
        if (failed) Hint("No se ha podido comprobar. Inténtalo otra vez.", Modifier.padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite })
    }
}

/** Lo que haría la regla con los datos de ahora: el mismo cálculo que se hace después. */
@Composable
private fun Preview(rule: OwnRule, data: AppData) {
    val today = Format.today()
    val fresh = RuleWhen.of(rule.whenCode)?.fresh == true
    val closed = Rules.protected(data, rule)
    val off = data.ownRules.any { it.id == rule.id && !it.on }
    val now = remember(rule, data) { Store.now() }
    val ready = remember(rule, data, today) { Rules.prepared(data, rule, today, now) }
    // Al cambiarle solo el nombre o el tope sigue contando desde cuando estaba: lo pendiente se hace al guardar.
    val goesOn = data.ownRules.any { it.id == rule.id && it.since == ready.since }
    val trying = fresh && !goesOn
    val trial = remember(rule, data, today) {
        // Lo «nuevo» todavía no ha pasado: se prueba con lo del último mes, y se dice.
        if (trying) Rules.plan(data, rule.copy(done = emptyList(), max = Rules.MAX_STEPS), today, now, since = now - Rules.WINDOW * 86_400_000L)
        else Rules.plan(data, ready, today, now)
    }
    AllThisCard(Modifier.fillMaxWidth().testTag("regla-previa")) {
        Head("Vista previa")
        Text(Rules.sentence(rule), style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.padding(top = 4.dp).testTag("regla-frase"))
        if (closed.isNotEmpty()) {
            Hint("No hará nada mientras ${names(closed)} ${if (closed.size == 1) "esté protegida" else "estén protegidas"} con Face ID.", Modifier.padding(top = 6.dp).testTag("regla-previa-cerrada"))
            return@AllThisCard
        }
        val head = when {
            data.rulesPaused -> "Las reglas están en pausa: no hará nada hasta que la quites."
            off -> "Está apagada: no hará nada hasta que la enciendas."
            trying && trial.lines.isEmpty() -> "Contará desde que la guardes. Con lo del último mes no habría hecho nada."
            trying -> "Contará desde que la guardes. Es solo un ejemplo: con lo del último mes habría hecho esto."
            trial.lines.isEmpty() -> "Ahora mismo no hay nada que cumpla la regla."
            else -> "Al guardarla hará esto:"
        }
        Hint(head, Modifier.padding(top = 6.dp).testTag("regla-previa-dice"))
        if (!data.rulesPaused && !off) Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            trial.lines.take(SHOWN).forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink) }
            val more = trial.lines.size - SHOWN
            if (more > 0) Hint("y ${TaskLots.n(more, "cambio más", "cambios más")}.")
            if (trial.left > 0 && !trying) Hint("Quedan ${trial.left} para las próximas veces, por el tope.", Modifier.testTag("regla-previa-resto"))
        }
    }
}

private const val SHOWN = 5
