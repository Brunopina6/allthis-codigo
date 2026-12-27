package com.allthis.ios.ui

import androidx.compose.foundation.layout.FlowRow
import com.allthis.core.designsystem.component.WordText
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import com.allthis.core.designsystem.component.pressable
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.AppThemes
import com.allthis.core.designsystem.theme.ThemeState
import com.allthis.ios.data.Categories
import com.allthis.ios.data.Format
import com.allthis.ios.data.Movement
import com.allthis.ios.data.Note
import com.allthis.ios.data.TaskItem
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.launch
import kotlinx.datetime.plus

// ---------- Notas ----------

// Las pantallas de notas están en Notes.kt (color, carpeta, etiquetas y favoritas).

// ---------- Tareas ----------

// La pantalla de tareas está en Tasks.kt (vistas, repetición, posponer e insistir).

// ---------- Finanzas ----------

private const val FINANCE_FORM = "finanzas-formulario"

@Composable
fun FinanceScreen(
    movements: List<Movement>,
    onAdd: (Long, Boolean, String, String, String) -> Unit,
    onDelete: (String) -> Unit,
    onBack: () -> Unit,
    links: List<Pair<String, () -> Unit>> = emptyList(),
    /** Guardar los cambios de un movimiento ya apuntado (al tocarlo en la lista). */
    onUpdate: ((Movement) -> Unit)? = null,
    /** Tarjetas del mes elegido (presupuestos…), encima del formulario. */
    monthCards: @Composable (year: Int, month: Int) -> Unit = { _, _ -> },
    /** Categorías de gasto e ingreso (las de serie y las creadas por la persona). */
    expenseCats: List<String> = Categories.expense,
    incomeCats: List<String> = Categories.income,
    /** Apuntar una devolución (resta del gasto de su categoría); null = sin la opción. */
    onAddRefund: ((Long, String, String, String) -> Unit)? = null,
    /** Crear una categoría propia (nombre, ¿de ingreso?); devuelve el nombre que se usa (el de la que ya existía, si era igual). */
    onNewCategory: ((String, Boolean) -> String)? = null,
    /** Al cambiar a mano la categoría de un movimiento con comercio, recordar la regla (comercio, categoría). */
    onLearn: ((String, String) -> Unit)? = null,
    /** Movimientos de Android que no cuentan (duplicados, anulados, transferencias propias). */
    held: List<Movement> = emptyList(),
    onKeepHeld: (String) -> Unit = {},
    onDeleteHeld: (String) -> Unit = {},
    /** Apuntar una transferencia entre cuentas propias (importe, nota, fecha); null = sin la opción. No cuenta en los totales. */
    onAddTransfer: ((Long, String, String) -> Unit)? = null,
    /** Marcas de los movimientos del mes (id → «Fuera de lo normal», «Subida de precio»), 9-dic. */
    rowFlags: (year: Int, month: Int) -> Map<String, String> = { _, _ -> emptyMap() },
) {
    val today = Format.today()
    // El borrador (y qué movimiento se edita) se conserva al abrir otro apartado y volver: sin el identificador, un movimiento
    // a medio editar volvería como uno nuevo y se guardaría dos veces.
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    val editing = editingId?.let { id -> movements.firstOrNull { it.id == id } }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var year by rememberSaveable { mutableStateOf(today.year) }
    var month by rememberSaveable { mutableStateOf(today.month.ordinal + 1) }
    var income by rememberSaveable { mutableStateOf(false) }
    var refund by rememberSaveable { mutableStateOf(false) }
    var transfer by rememberSaveable { mutableStateOf(false) }
    var amount by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf(expenseCats.first()) }
    var note by rememberSaveable { mutableStateOf("") }
    // Sin nada escrito, el día es hoy aunque la pantalla siga abierta desde ayer.
    var date by rememberField(today.toString(), editingId == null && amount.isBlank() && note.isBlank())
    var newCat by rememberSaveable { mutableStateOf<String?>(null) }
    var filter by rememberSaveable { mutableStateOf("Todos") }
    var showHeld by rememberSaveable { mutableStateOf(false) }
    var heldDelete by remember { mutableStateOf<Movement?>(null) }
    val focus = LocalFocusManager.current
    val amountFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    val formIndex = if (links.isNotEmpty()) 2 else 1
    fun clearForm() { editingId = null; amount = ""; note = ""; date = today.toString() }
    // Desde «Añadir › Gasto o ingreso» se llega a escribir, no al resumen. Lo que hubiera a medias se queda como estaba.
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (QuickAddContext.writeMovement) {
            QuickAddContext.writeMovement = false
            listState.scrollToItem(formIndex)
            androidx.compose.runtime.withFrameNanos { }
            runCatching { amountFocus.requestFocus() }
        }
    }
    // Si el que se editaba ya no está (borrado desde otro sitio), el formulario vuelve a «nuevo» en vez de crear una copia.
    androidx.compose.runtime.LaunchedEffect(editingId, editing == null) { if (editingId != null && editing == null) clearForm() }
    val kindNow = if (transfer) "Transferencia" else if (refund) "Devolución" else if (income) "Ingreso" else "Gasto"
    fun chooseKind(k: String) {
        transfer = k == "Transferencia"; refund = k == "Devolución"; income = k == "Ingreso" || refund
        category = (if (income && !refund) incomeCats else expenseCats).first()
    }
    // «Gasto / Ingreso» al pie solo cuando el formulario no se ve: nunca hay dos juegos de botones a la vez.
    // «A la vista»: los selectores de tipo (lo primero del formulario) asoman por encima de donde iría la barra, o se ve buena parte de él.
    val chipsPx = with(androidx.compose.ui.platform.LocalDensity.current) { 16.dp.toPx() + 36.sp.toPx() }
    val barPx = with(androidx.compose.ui.platform.LocalDensity.current) { 74.dp.toPx() }
    val formInView by remember(listState, chipsPx, barPx) {
        androidx.compose.runtime.derivedStateOf {
            val info = listState.layoutInfo
            val form = info.visibleItemsInfo.firstOrNull { it.key == FINANCE_FORM }
            val height = info.viewportEndOffset - info.viewportStartOffset
            if (info.totalItemsCount == 0) true
            else if (form == null) false
            else if (form.offset < info.viewportEndOffset - barPx && form.offset + chipsPx > info.viewportStartOffset) true
            else (minOf(form.offset + form.size, info.viewportEndOffset) - maxOf(form.offset, info.viewportStartOffset)) >= minOf(form.size, height * 2 / 5)
        }
    }
    val cents = Format.parseMoney(amount)
    val validDate = Format.parseDate(date)
    val prefix = "$year-${month.toString().padStart(2, '0')}"
    val allOfMonth = movements.filter { it.date.startsWith(prefix) }.sortedWith(compareByDescending<Movement> { it.date }.thenByDescending { it.createdAt })
    // Con remember: esta pantalla se recompone con cada tecla y las marcas recorren todos los movimientos. La lambda cambia
    // cuando cambian los datos (App la crea de nuevo), así que se recalcula entonces.
    val flags = remember(rowFlags, movements, year, month) { rowFlags(year, month) }
    val toReview = allOfMonth.count { it.status == com.allthis.ios.data.MoveKind.REVIEW || it.status == com.allthis.ios.data.MoveKind.PENDING }
    val ofMonth = when (filter) {
        "Por revisar" -> allOfMonth.filter { it.status == com.allthis.ios.data.MoveKind.REVIEW || it.status == com.allthis.ios.data.MoveKind.PENDING }
        "Ingresos" -> allOfMonth.filter { it.income }
        "Gastos" -> allOfMonth.filter { !it.income }
        else -> allOfMonth
    }
    // Como Android: las devoluciones restan del gasto y no son ingresos; transferencias, anulados y duplicados no cuentan.
    val firstDay = kotlinx.datetime.LocalDate(year, month, 1)
    val totals = com.allthis.ios.data.FinMath.totals(movements, firstDay, firstDay.plus(1, kotlinx.datetime.DateTimeUnit.MONTH).plus(-1, kotlinx.datetime.DateTimeUnit.DAY))
    val inSum = totals.income
    val outSum = totals.netExpenses

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Finanzas", onBack, icon = AllThisIcons.Finances)
        androidx.compose.foundation.layout.Box(Modifier.weight(1f).fillMaxWidth()) {
        // Hueco al final para que la barra flotante no tape lo último de la lista.
        LazyColumn(state = listState, contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 156.dp), modifier = Modifier.fillMaxSize().testTag("finanzas-lista"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MonthArrow(false) { if (month == 1) { month = 12; year-- } else month-- }
                        WordText(Format.month(year, month), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink,
                            modifier = Modifier.weight(1f).testTag("mes-finanzas"))
                        MonthArrow(true) { if (month == 12) { month = 1; year++ } else month++ }
                    }
                    // Con letra grande no caben en una línea: la segunda baja entera en vez de perder la cantidad.
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                        Pill("Ingresos ${Format.money(inSum)}", container = AllThisColors.SageContainer, content = AllThisColors.SageDeep)
                        Pill("Gastos ${Format.money(outSum)}", container = AllThisColors.PeachContainer, content = AllThisColors.Ink)
                    }
                    Text("Balance: ${Format.money(inSum - outSum)}", style = MaterialTheme.typography.titleMedium, color = if (inSum >= outSum) AllThisColors.SageDeep else AllThisColors.Danger, modifier = Modifier.padding(top = 8.dp))
                }
            }
            // Rediseño (orden 6): el mes y el saldo van arriba; los demás apartados de Finanzas, justo debajo y con su título.
            if (links.isNotEmpty()) item {
                // Plegado al entrar para que el formulario de apuntar quede a la vista; se recuerda al volver.
                var open by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
                Column(Modifier.testTag("finanzas-atajos")) {
                    SubtleButton(if (open) "Más de Finanzas (${links.size}) ▴" else "Más de Finanzas (${links.size}) ▾", { open = !open }, Modifier.testTag("finanzas-mas"))
                    if (open) androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) { links.forEach { (t, go) -> SubtleButton("$t ›", go) } }
                }
            }
            item(key = FINANCE_FORM) {
                AllThisCard(Modifier.fillMaxWidth()) {
                    val ed = editing
                    if (ed != null) Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Editando el movimiento del ${Format.date(ed.date)}", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
                        SubtleButton("Cancelar", { clearForm() })
                    }
                    if (ed != null) com.allthis.ios.data.MoveKind.statusLabel(ed)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft) }
                    val types = (if (onAddRefund != null || ed?.kind == com.allthis.ios.data.MoveKind.REFUND) listOf("Gasto", "Ingreso", "Devolución") else listOf("Gasto", "Ingreso")) +
                        (if (onAddTransfer != null && ed == null) listOf("Transferencia") else emptyList())
                    ChoiceChips(types, kindNow, { it }, { chooseKind(it) })
                    if (refund) Text("Una devolución resta del gasto de su categoría; no cuenta como ingreso.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    if (transfer) Text("Entre tus propias cuentas (por ejemplo, de la cuenta de la nómina a la de ahorro): no cuenta como gasto ni como ingreso y se guarda en «No cuentan». Pon en la nota de qué cuenta a cuál.",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    Spacer(Modifier.height(8.dp))
                    AllThisTextField(amount, { amount = it }, "Importe (€)", Modifier.fillMaxWidth().focusRequester(amountFocus).testTag("importe"), number = true, isError = amount.isNotBlank() && cents == null,
                        supporting = if (amount.isNotBlank() && cents == null) "Escribe un importe como 12,50" else null)
                    Spacer(Modifier.height(8.dp))
                    val cats = (if (income && !refund) incomeCats else expenseCats).let { base -> if (category in base) base else base + category }
                    if (!transfer) ChoiceChips(cats, category, { it }, { category = it })
                    if (onNewCategory != null && !transfer) {
                        val nc = newCat
                        if (nc == null) SubtleButton("+ Nueva categoría", { newCat = "" })
                        else Row(verticalAlignment = Alignment.CenterVertically) {
                            AllThisTextField(nc, { newCat = it }, "Nombre de la categoría", Modifier.weight(1f).testTag("nombre-categoria"))
                            // «comida» con «Comida» ya creada: se elige la que existe en vez de apuntar en una categoría nueva casi igual.
                            SubtleButton("Crear", { if (nc.isNotBlank()) category = onNewCategory(nc.trim(), income && !refund).ifBlank { category }; newCat = null },
                                Modifier.testTag("crear-categoria"))
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    AllThisTextField(note, { note = it }, "Nota (opcional)", Modifier.fillMaxWidth().testTag("nota-movimiento"))
                    Spacer(Modifier.height(8.dp))
                    DateField("Fecha", date, { if (it != null) date = it })
                    Spacer(Modifier.height(8.dp))
                    PrimaryButton(if (ed != null) "Guardar cambios" else "Guardar", save@{
                        // Dos toques muy seguidos: el primero ya vació el importe, así que el segundo no apunta otra vez lo mismo.
                        if (amount.isBlank()) return@save
                        if (ed != null && onUpdate != null) {
                            // Guardar a mano confirma lo que estaba «por revisar»; cambiar la categoría enseña la regla del comercio.
                            onUpdate(ed.copy(cents = cents!!, income = income, category = category, note = note.trim(), date = validDate!!,
                                kind = if (refund) com.allthis.ios.data.MoveKind.REFUND else if (ed.kind == com.allthis.ios.data.MoveKind.REFUND) "" else ed.kind,
                                status = if (ed.status == com.allthis.ios.data.MoveKind.REVIEW) "" else ed.status))
                            if (category != ed.category && ed.merchant.isNotBlank()) onLearn?.invoke(ed.merchant, category)
                        } else if (transfer && onAddTransfer != null) {
                            if (cents!! > 0) { onAddTransfer(cents, note, validDate!!); showHeld = true }
                        } else if (refund && onAddRefund != null) onAddRefund(cents!!, category, note, validDate!!)
                        else onAdd(cents!!, income, category, note, validDate!!)
                        // El día del que se ha corregido no se queda para el siguiente.
                        if (ed != null) date = today.toString()
                        editingId = null; amount = ""; note = ""; focus.clearFocus()
                    }, Modifier.fillMaxWidth().testTag("guardar-movimiento"), enabled = cents != null && validDate != null, icon = if (ed != null) AllThisIcons.Check else AllThisIcons.Add)
                }
            }
            if (allOfMonth.isNotEmpty()) item {
                ChoiceChips(listOf("Todos", "Gastos", "Ingresos") + if (toReview > 0) listOf("Por revisar") else emptyList(), filter,
                    { if (it == "Por revisar") "Por revisar ($toReview)" else it }, { filter = it })
            }
            if (ofMonth.isEmpty()) item { EmptyState(AllThisIcons.Finances, if (allOfMonth.isEmpty()) "Sin movimientos este mes" else "Nada con este filtro", if (allOfMonth.isEmpty()) "Apunta arriba un gasto o un ingreso." else "Elige «Todos» para verlos todos.") }
            // Rediseño (orden 6): movimientos agrupados por día, con el día como título.
            ofMonth.groupBy { it.date }.forEach { (day, ofDay) ->
            item(key = "dia-$day") {
                Text(Format.date(day), style = MaterialTheme.typography.titleSmall, color = AllThisColors.InkSoft,
                    modifier = Modifier.padding(start = 4.dp, top = 6.dp).testTag("dia-$day"))
            }
            items(ofDay, key = { it.id }) { m ->
                val open = if (onUpdate == null) null else ({
                    editingId = m.id; transfer = false; income = m.income; refund = m.kind == com.allthis.ios.data.MoveKind.REFUND; category = m.category; note = m.note; date = m.date
                    amount = Format.money(m.cents).removeSuffix(" €")
                    // Sube hasta el formulario (los enlaces y el mes van antes).
                    scope.launch { listState.animateScrollToItem(formIndex) }
                    Unit
                })
                AllThisCard(Modifier.fillMaxWidth().testTag("movimiento-${m.id}"), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp), onClick = open) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(m.category + if (m.note.isNotBlank()) " · ${m.note}" else "", style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val tags = listOfNotNull(
                                if (m.kind == com.allthis.ios.data.MoveKind.REFUND || m.kind == com.allthis.ios.data.MoveKind.TRANSFER) com.allthis.ios.data.MoveKind.typeLabel(m) else null,
                                when (m.status) { com.allthis.ios.data.MoveKind.REVIEW -> "Por revisar"; com.allthis.ios.data.MoveKind.PENDING -> "Pendiente"; else -> null },
                                m.card.takeIf { it.isNotBlank() }?.let { "Tarjeta ···$it" }, m.currency.takeIf { it.isNotBlank() },
                                // Los datos de ejemplo se distinguen de los de verdad (como «Dato de ejemplo» en Android).
                                if (m.isDemo) "Ejemplo" else null)
                            if (tags.isNotEmpty()) Text(tags.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                            flags[m.id]?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger, modifier = Modifier.testTag("marca-mov-${m.id}")) }
                        }
                        Text((if (m.income) "+" else "−") + Format.money(m.cents), style = MaterialTheme.typography.titleMedium, color = if (m.income) AllThisColors.SageDeep else AllThisColors.Ink)
                        // 9-dic: se borra al momento (con «Deshacer»). Si era el que se estaba editando, el formulario vuelve a «nuevo».
                        IconButton({
                            onDelete(m.id)
                            if (editingId == m.id) clearForm()
                        }) { Icon(AllThisIcons.Delete, "Borrar movimiento", tint = AllThisColors.InkMuted, modifier = Modifier.size(20.dp)) }
                    }
                }
            }
            }
            // Lo que llegó de Android y no cuenta en los totales: se revisa aquí (nunca se borra solo).
            if (held.isNotEmpty()) item {
                AllThisCard(Modifier.fillMaxWidth().testTag("no-cuentan")) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("No cuentan (${held.size})", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                            Text("Posibles duplicados, anulados y transferencias entre tus cuentas.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        }
                        SubtleButton(if (showHeld) "Ocultar" else "Ver", { showHeld = !showHeld })
                    }
                    if (showHeld) held.sortedByDescending { it.date }.forEach { h ->
                        Column(Modifier.padding(top = 8.dp)) {
                            Text("${Format.date(h.date)} · ${h.note.ifBlank { h.category }} · ${Format.money(h.cents)}", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(com.allthis.ios.data.MoveKind.statusLabel(h) ?: com.allthis.ios.data.MoveKind.typeLabel(h), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (h.status == com.allthis.ios.data.MoveKind.DUPLICATE) SubtleButton("Es distinto: que cuente", { onKeepHeld(h.id) })
                                SubtleButton("Borrar", { heldDelete = h }, color = AllThisColors.Danger)
                            }
                        }
                    }
                }
            }
            // Presupuestos y aviso del banco, al final para no esconder el formulario ni los movimientos.
            item { monthCards(year, month) }
        }
        if (!formInView && editing == null) androidx.compose.foundation.layout.BoxWithConstraints(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(AllThisColors.Surface).padding(horizontal = 16.dp, vertical = 10.dp).testTag("finanzas-apuntar"),
        ) {
            // Lleva al formulario de siempre con el tipo ya elegido; lo que hubiera a medio escribir se conserva.
            fun start(k: String) {
                if (kindNow != k) chooseKind(k)
                scope.launch { listState.animateScrollToItem(formIndex); runCatching { amountFocus.requestFocus() } }
            }
            // La palabra entera manda: con letra grande se quita el «+» (VoiceOver dice «Añadir…» igual) y, si aun así no cabe, uno encima del otro.
            val textWidth = androidx.compose.ui.text.rememberTextMeasurer().measure("Ingreso", MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), maxLines = 1).size.width
            val need = with(androidx.compose.ui.platform.LocalDensity.current) { textWidth.toDp() } + 46.dp
            val half = (maxWidth - 10.dp) / 2
            val icon = if (need + 28.dp <= half) AllThisIcons.Add else null
            @Composable fun action(k: String, m: Modifier) = PrimaryButton(k, { start(k) },
                m.testTag("finanzas-${k.lowercase()}").semantics { contentDescription = "Añadir ${k.lowercase()}" }, icon = icon)
            if (need <= half) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { action("Gasto", Modifier.weight(1f)); action("Ingreso", Modifier.weight(1f)) }
            else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { action("Gasto", Modifier.fillMaxWidth()); action("Ingreso", Modifier.fillMaxWidth()) }
        }
        }
    }
    heldDelete?.let { m -> ConfirmDelete("¿Borrar este movimiento de ${Format.money(m.cents)} que no cuenta?", { onDeleteHeld(m.id); heldDelete = null }, { heldDelete = null }) }
}

/** Flecha para cambiar de mes (o de año) con su nombre para VoiceOver («‹» solo se leía como un símbolo). */
@Composable
internal fun MonthArrow(next: Boolean, label: String = if (next) "Mes siguiente" else "Mes anterior", onClick: () -> Unit) {
    IconButton(onClick) { Icon(if (next) AllThisIcons.ChevronRight else AllThisIcons.ChevronLeft, label, tint = AllThisColors.Ink) }
}

// ---------- Ajustes ----------


/** Casilla redonda, como en el Inicio y en iOS. */
@Composable
internal fun RoundCheck(done: Boolean, title: String, onToggle: () -> Unit) {
    val accent = ThemeState.current.accent
    androidx.compose.foundation.layout.Box(
        Modifier.padding(8.dp).size(26.dp).clip(CircleShape)
            .then(if (done) Modifier.background(accent) else Modifier.border(2.dp, accent, CircleShape))
            .pressable(onClick = onToggle)
            .semantics { contentDescription = if (done) "Hecha: $title" else "Marcar como hecha: $title" },
        contentAlignment = Alignment.Center,
    ) { if (done) Icon(AllThisIcons.Check, null, tint = ThemeState.current.onAccent, modifier = Modifier.size(18.dp)) }
}

/** Confirmación antes de borrar (un toque sin querer no debe perder datos). */
@Composable
internal fun ConfirmDelete(text: String, onConfirm: () -> Unit, onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = AllThisColors.Surface,
        text = { Text(text, color = AllThisColors.Ink, style = MaterialTheme.typography.bodyLarge) },
        confirmButton = { TextButton(onConfirm) { Text("Borrar", color = AllThisColors.Danger) } },
        dismissButton = { TextButton(onCancel) { Text("Cancelar", color = AllThisColors.Ink) } },
    )
}
