package com.allthis.ios.ui

import com.allthis.core.designsystem.component.spokenName
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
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
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.ThemeState
import com.allthis.feature.dashboard.nodeStyle
import com.allthis.ios.data.NumInput
import com.allthis.ios.data.Badge
import com.allthis.ios.data.ExtraType
import com.allthis.ios.data.Field
import com.allthis.ios.data.FieldSpec
import com.allthis.ios.data.Format
import com.allthis.ios.data.KindSpec
import com.allthis.ios.data.NodeSpec
import com.allthis.ios.data.Rec
import com.allthis.ios.data.RecordBoard
import com.allthis.ios.data.RecordTable
import com.allthis.ios.data.TableOrder
import com.allthis.ios.data.Tone

private fun toneColors(t: Tone): Pair<Color, Color> = when (t) {
    Tone.GOOD -> AllThisColors.SageContainer to AllThisColors.SageDeep
    Tone.WARN -> AllThisColors.YellowContainer to AllThisColors.Ink
    Tone.BAD -> AllThisColors.PinkContainer to AllThisColors.Danger
    Tone.INFO -> AllThisColors.SurfaceSubtle to AllThisColors.InkSoft
}

@Composable
fun BadgePill(b: Badge, maxLines: Int = 1) {
    val (c, t) = toneColors(b.tone)
    Pill(b.text, container = c, content = t, maxLines = maxLines)
}

/** Tipos que se ven como calendario (la lista queda detrás de «Ver la lista»). */
internal val calendarKinds = setOf("cycleday")

/** Lo que la pantalla necesita para verse en tablero o en tabla: qué vista toca y cómo mover ([RecordBoard]). */
class BoardHooks(val view: (kind: String) -> String, val onView: (kind: String, view: String) -> Unit, val onMove: (id: String, to: String) -> Unit)

/** Lista de una sección hecha con registros (una pestaña por tipo). */
@Composable
fun RecordsScreen(
    node: NodeSpec,
    records: List<Rec>,
    tabIndex: Int,
    onTab: (Int) -> Unit,
    onOpen: (kind: String, id: String?) -> Unit,
    onAction: (String) -> Unit,
    onBack: () -> Unit,
    onQuickSave: (Rec) -> Unit = {},
    /** Contenido propio bajo cada tarjeta (la semana de un hábito, 9-dic). */
    cardExtra: @Composable (Rec) -> Unit = {},
    /** Tarjetas propias de un tipo encima de la lista (qué puedo cocinar, previsión de suministros…). */
    header: @Composable (kind: String) -> Unit = {},
    /** Vistas en tablero y en tabla de los tipos que las tienen (null = solo lista). */
    board: BoardHooks? = null,
    /** Resumen de arriba; por defecto el del tipo. 11-dic: el del ciclo con la duración típica, como la pantalla nueva. */
    summaryOf: (spec: com.allthis.ios.data.KindSpec, list: List<Rec>, today: kotlinx.datetime.LocalDate) -> String? = { s, l, t -> s.summary(l, t) },
) {
    val spec = node.kinds[tabIndex.coerceIn(0, node.kinds.lastIndex)]
    var query by rememberField("", false, spec.kind)
    var asList by rememberField(false, false, spec.kind)
    val cards = rememberSaveableStateHolder()
    var finding by rememberField(false)
    var parkMsg by rememberField<String?>(null)
    val today = Format.today()
    val mine = records.filter { it.kind == spec.kind }
    val shown = mine
        .filter { r -> query.isBlank() || listOf(r.title, r.person, r.place, r.note, r.status, r.tags.joinToString(" "), com.allthis.ios.data.RecordText.searchable(r)).any { it.contains(query, ignoreCase = true) } }
        .sortedWith(compareBy<Rec>({ it.done }, { spec.sortKey(it, today) }))
    val st = nodeStyle(node.nodeId)
    val hasBoard = board != null && RecordBoard.supports(spec.kind) && mine.isNotEmpty()
    val view = board?.view(spec.kind) ?: RecordBoard.LIST
    val asBoard = hasBoard && view == RecordBoard.BOARD
    val hasTable = board != null && RecordTable.offered(spec.kind, mine.size, view == RecordTable.TABLE)
    val columns = if (hasTable && view == RecordTable.TABLE) remember(spec.kind, shown, today) { RecordTable.columns(spec, shown, today) } else null
    var order by rememberField<TableOrder?>(null, false, spec.kind)
    val rows = if (columns == null) emptyList() else remember(columns, order) { RecordTable.sorted(shown, columns, order) }
    val across = androidx.compose.runtime.key(spec.kind) { rememberScrollState() }
    // Estados abiertos o plegados a mano. Aquí y no en la pantalla de la pila: allí cada toque la cambiaría por otra y la lista volvería arriba.
    var flipped by rememberSaveable(spec.kind) { mutableStateOf(emptyList<String>()) }
    var moving by remember(spec.kind) { mutableStateOf<String?>(null) }
    val movingRec = if (asBoard) mine.firstOrNull { it.id == moving } else null
    if (board != null && movingRec != null) BoardMoveDialog(movingRec, { to -> moving = null; board.onMove(movingRec.id, to) }, { moving = null })
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(node.title, onBack, icon = st.icon) {
            IconButton({ onOpen(spec.kind, null) }) { Icon(AllThisIcons.Add, spec.addLabel, tint = AllThisColors.SageDark) }
        }
        LazyColumn(Modifier.testTag("lista-registros"), contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 16.dp + LocalBottomNotice.current.space), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (node.kinds.size > 1) item {
                ChoiceChips(node.kinds.indices.toList(), tabIndex, { node.kinds[it].tab }, onTab)
            }
            val forSummary = if (spec.summaryKinds.isEmpty()) mine else records.filter { it.kind == spec.kind || it.kind in spec.summaryKinds }
            val summary = if (forSummary.isEmpty()) null else summaryOf(spec, forSummary, today)
            if (summary != null) item {
                AllThisCard(Modifier.fillMaxWidth().testTag("resumen")) { Text(summary, style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink) }
            }
            card(cards, "cabecera-${spec.kind}") { header(spec.kind) }
            // Los días del ciclo se ven en el calendario de la cabecera; la lista, solo si se pide.
            if (spec.kind in calendarKinds && mine.isNotEmpty()) item(key = "ver-lista") {
                SubtleButton(if (asList) "Ocultar la lista" else "Ver la lista (${mine.size})", { asList = !asList }, Modifier.testTag("ver-lista"))
            }
            if (spec.kind in calendarKinds && !asList) return@LazyColumn
            if (hasBoard || hasTable) item(key = "vista-${spec.kind}") {
                ChoiceChips(listOfNotNull(RecordBoard.LIST, RecordBoard.BOARD.takeIf { hasBoard }, RecordTable.TABLE.takeIf { hasTable }), if (asBoard || columns != null) view else RecordBoard.LIST, { when (it) { RecordBoard.BOARD -> "Tablero"; RecordTable.TABLE -> "Tabla"; else -> "Lista" } }, { board!!.onView(spec.kind, it) }, Modifier.testTag("vista-registros"))
            }
            if (mine.size > 4) item { AllThisTextField(query, { query = it }, "Buscar", Modifier.fillMaxWidth(), leading = AllThisIcons.Search) }
            if (shown.isEmpty()) item {
                EmptyState(st.icon, if (mine.isEmpty()) "Todavía no hay nada" else "Nada coincide", if (mine.isEmpty()) node.intro else "Prueba con otras palabras.")
            }
            if (spec.kind == "parking") item {
                PrimaryButton("Aparcar aquí (guardar ubicación)", {
                    if (finding) return@PrimaryButton
                    finding = true; parkMsg = "Buscando dónde estás…"
                    com.allthis.ios.data.Location.current { p, err ->
                        finding = false
                        if (p == null) { parkMsg = err; return@current }
                        parkMsg = null
                        val t = com.allthis.ios.data.Time.hhmm(com.allthis.ios.data.Store.now())
                        onQuickSave(Rec("", "parking", "Aparcado a las $t", date = today.toString(), lat = p.lat, lon = p.lon))
                    }
                }, Modifier.fillMaxWidth().testTag("aparcar-aqui"), enabled = !finding)
                parkMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("aparcar-mensaje")) }
            }
            if (mine.isEmpty()) item { PrimaryButton(spec.addLabel, { onOpen(spec.kind, null) }, Modifier.fillMaxWidth().testTag("anadir-registro"), icon = AllThisIcons.Add) }
            if (asBoard) RecordBoard.groups(spec.kind, shown).forEach { g ->
                val searching = query.isNotBlank()
                val open = searching || (g.closed == (g.status in flipped))
                item(key = "estado-${spec.kind}/${g.status}") { BoardHeader(g, open, if (searching) null else { { flipped = if (g.status in flipped) flipped - g.status else flipped + g.status } }) }
                if (open) items(g.items, key = { it.id }) { r ->
                    RecordCard(spec, r, today, { onOpen(spec.kind, r.id) }, { onAction(r.id) }, status = g.status) {
                        SubtleButton("Cambiar estado", { moving = r.id }, Modifier.heightIn(min = 48.dp).testTag("cambiar-estado-${r.id}").spokenName("Cambiar estado de ${r.title.ifBlank { "Sin nombre" }}"))
                    }
                }
            } else if (columns != null) {
                if (shown.isNotEmpty()) item(key = "tabla-${spec.kind}") {
                    Text("Toca un título para ordenar y una fila para abrirla." + if (columns.size > 2) " Desliza a los lados para ver más columnas." else "", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    TableHeader(columns, order, across) { order = RecordTable.next(order, it) }
                }
                items(rows, key = { it.id }) { r -> TableRow(r, columns, across) { onOpen(spec.kind, r.id) } }
            } else items(shown, key = { it.id }) { r -> RecordCard(spec, r, today, { onOpen(spec.kind, r.id) }, { onAction(r.id) }, extra = cardExtra) }
        }
    }
}

/** [status]: el estado del grupo del tablero en el que está; ahí no se repite en la tarjeta. */
@Composable
private fun RecordCard(spec: KindSpec, r: Rec, today: kotlinx.datetime.LocalDate, onOpen: () -> Unit, onAction: () -> Unit, status: String? = null, extra: @Composable (Rec) -> Unit = {}) {
    AllThisCard(Modifier.fillMaxWidth(), onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(r.title.ifBlank { r.person.ifBlank { r.date?.let(Format::date) ?: "Sin nombre" } }, style = MaterialTheme.typography.titleMedium,
                    color = if (r.done) AllThisColors.InkMuted else AllThisColors.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val sub = spec.subtitle(r).let { if (status != null && (it == status || it.startsWith("$status · "))) it.removePrefix(status).removePrefix(" · ") else it }
                if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, maxLines = 3, overflow = TextOverflow.Ellipsis)
                spec.badge(r, today)?.takeIf { it.text != status }?.let { Spacer(Modifier.height(6.dp)); BadgePill(it) }
            }
            if (r.lat != null && r.lon != null) SubtleButton("Cómo volver", { com.allthis.ios.data.Links.open("https://maps.apple.com/?daddr=${r.lat},${r.lon}&dirflg=w") })
            if (spec.action != null) {
                val doneToday = today.toString() in r.history
                SubtleButton(if (doneToday) "✓ ${spec.action}" else spec.action, onAction, color = if (doneToday) AllThisColors.SageDeep else ThemeState.current.accent)
            }
        }
        extra(r)
    }
}

/** Crear o editar un registro: los campos de su tipo. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun RecordEditScreen(
    spec: KindSpec,
    existing: Rec?,
    onSave: (Rec) -> Unit,
    onDelete: () -> Unit,
    onToggleDone: () -> Unit,
    onBack: () -> Unit,
    /** Acciones propias del tipo bajo los campos (pagos parciales, cuadro de amortización, gasto a Finanzas…). */
    extra: @Composable (Rec) -> Unit = {},
    /** Día con el que empieza un registro nuevo (p. ej. el que se toca en el calendario del ciclo). */
    initialDate: String? = null,
    /** Al final de la ficha, tras «hecho» y el historial («Relacionado»). Solo con el registro ya guardado. */
    footer: @Composable (Rec) -> Unit = {},
) {
    var r by rememberField(
        existing ?: Rec(
            id = "", kind = spec.kind,
            title = spec.fields.firstOrNull { it.field == Field.TITLE && it.options.isNotEmpty() }?.options?.first().orEmpty(),
            status = spec.fields.firstOrNull { it.field == Field.STATUS }?.options?.first().orEmpty(),
            date = if (spec.fields.any { it.field == Field.DATE } && spec.action == null && (spec.dateStartsToday || initialDate != null)) (initialDate ?: Format.today().toString()) else null,
            extra = spec.newExtra(Format.today()),
        ))
    val current = androidx.compose.runtime.rememberUpdatedState(existing)
    // Si una acción de la pantalla (cambio de precio, pago…) cambia el registro guardado, se recogen los campos que no se han tocado aquí.
    var base by rememberField(existing)
    // Textos de los campos numéricos, tal cual se escriben.
    val texts = rememberField(mapOf<Field, String>())
    // Se guardó sola al taparse la pantalla (un bloqueo u otra encima): al volver manda lo guardado, que pudo cambiar en otro sitio.
    var synced by rememberField(false)
    var confirm by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }
    fun text(f: Field, initial: String) = texts.value[f] ?: initial
    fun setText(f: Field, v: String) { texts.value = texts.value + (f to v) }
    val required = spec.fields.filter { it.required }
    val valid = required.all { fs -> fieldText(r, fs.field).isNotBlank() } && (required.isNotEmpty() || listOf(r.title, r.person, r.date.orEmpty(), r.note).any { it.isNotBlank() })
    // Números que no se entienden: «Guardar» espera a que se corrijan. Al salir se guarda lo demás y se conserva el valor anterior.
    fun badNumber(f: Field): Boolean {
        val t = texts.value[f].orEmpty()
        return when (f) {
            Field.AMOUNT -> NumInput.money(t) != null
            Field.NUMBER, Field.TARGET, Field.EVERY_DAYS -> t.isNotBlank() && NumInput.decimal(t) == null
            else -> false
        }
    }
    val badNumbers = spec.fields.any { badNumber(it.field) }
    androidx.compose.runtime.LaunchedEffect(existing) {
        val b = base; val before = r
        if (existing == null) return@LaunchedEffect
        if (synced || b == null) { r = existing; texts.value = texts.value.filterKeys(::badNumber) }
        else if (existing != b) { r = adoptUntouched(b, r, existing); texts.value = texts.value.filterKeys { fieldText(before, it) == fieldText(r, it) } }
        base = existing; synced = false
    }
    val save = {
        if (valid && !saved) {
            saved = true
            val live = current.value
            onSave(r.copy(title = r.title.trim(), person = r.person.trim(), place = r.place.trim(),
                done = live?.done ?: r.done, doneAt = live?.doneAt ?: r.doneAt, history = live?.history ?: r.history,
                entries = live?.entries ?: r.entries, extra = mergeExtra(spec, live?.extra ?: r.extra, r.extra)))
        }
    }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(if (existing == null) spec.addLabel else "Editar", onBack) {
            // 9-dic: se borra al momento (con «Deshacer»).
            if (existing != null) IconButton({ saved = true; onDelete() }) { Icon(AllThisIcons.Delete, "Borrar", tint = AllThisColors.Danger) }
        }
        // Las tarjetas de la ficha (itinerario, citas, pagos…) tienen su propio botón: mientras se escribe en una, ocupa el sitio de «Guardar».
        CardSaveArea(bar = {
            FormSaveBar {
                PrimaryButton("Guardar", { save(); onBack() }, Modifier.fillMaxWidth().testTag("guardar-registro"), enabled = valid && !badNumbers)
                if (valid && badNumbers) FieldError("Corrige el número marcado para poder guardar.", Modifier.testTag("registro-error-numeros"))
                if (!valid) Text("Rellena: " + required.joinToString(", ") { it.label }.ifBlank { "algún dato" }, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
            }
        }) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            spec.fields.forEach { fs ->
                val tag = Modifier.fillMaxWidth().testTag("campo-${fs.field.name.lowercase()}")
                when (fs.field) {
                    Field.DATE, Field.END_DATE -> DateField(fs.label, if (fs.field == Field.DATE) r.date else r.endDate,
                        { v -> r = if (fs.field == Field.DATE) r.copy(date = v) else r.copy(endDate = v) }, allowClear = true)
                    Field.AMOUNT -> {
                        val t = text(fs.field, r.amountCents?.let { Format.money(it).removeSuffix(" €") }.orEmpty())
                        AllThisTextField(t, { v -> setText(fs.field, v); r = r.copy(amountCents = if (NumInput.money(v) == null) Format.parseMoney(v) else existing?.amountCents) }, fs.label, tag, number = true,
                            isError = NumInput.money(t) != null, supporting = NumInput.money(t))
                    }
                    Field.NUMBER, Field.TARGET, Field.EVERY_DAYS -> {
                        val init = when (fs.field) { Field.NUMBER -> r.number; Field.TARGET -> r.target; else -> r.everyDays?.toDouble() }
                        val t = text(fs.field, init?.let { if (it == it.toLong().toDouble()) it.toLong().toString() else it.toString().replace('.', ',') }.orEmpty())
                        val parsed = NumInput.decimal(t)
                        AllThisTextField(t, { v ->
                            setText(fs.field, v)
                            val n = NumInput.decimal(v)
                            // Lo que no se entiende no borra lo que había: se queda el valor guardado hasta que se corrija.
                            if (n == null && v.isNotBlank()) r = when (fs.field) { Field.NUMBER -> r.copy(number = existing?.number); Field.TARGET -> r.copy(target = existing?.target); else -> r.copy(everyDays = existing?.everyDays) }
                            else r = when (fs.field) { Field.NUMBER -> r.copy(number = n); Field.TARGET -> r.copy(target = n); else -> r.copy(everyDays = n?.toInt()?.takeIf { it > 0 }) }
                        }, fs.label, tag, number = true, isError = t.isNotBlank() && parsed == null, supporting = if (t.isNotBlank() && parsed == null) "Escribe un número" else null)
                    }
                    Field.STATUS -> {
                        Text(fs.label, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                        ChoiceChips(fs.options, r.status.ifBlank { fs.options.first() }, { it }, { r = r.copy(status = it) })
                    }
                    Field.TITLE -> if (fs.options.isNotEmpty()) {
                        Text(fs.label, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                        ChoiceChips(fs.options, r.title.ifBlank { fs.options.first() }, { it }, { r = r.copy(title = it) })
                    } else AllThisTextField(r.title, { r = r.copy(title = it) }, fs.label, tag)
                    Field.TAGS -> {
                        val t = text(fs.field, r.tags.joinToString(", "))
                        AllThisTextField(t, { v -> setText(fs.field, v); r = r.copy(tags = v.split(',').map { it.trim() }.filter { it.isNotEmpty() }) }, fs.label, tag)
                    }
                    Field.PERSON -> AllThisTextField(r.person, { r = r.copy(person = it) }, fs.label, tag)
                    Field.PLACE -> AllThisTextField(r.place, { r = r.copy(place = it) }, fs.label, tag, singleLine = !fs.multiline, minLines = if (fs.multiline) 4 else 1)
                    Field.NOTE -> AllThisTextField(r.note, { r = r.copy(note = it) }, fs.label, tag, singleLine = !fs.multiline, minLines = if (fs.multiline) 4 else 1)
                    Field.UNIT -> AllThisTextField(r.unit, { r = r.copy(unit = it) }, fs.label, tag)
                    Field.EXTRA -> {
                        val v = r.extra[fs.key].orEmpty()
                        fun set(nv: String?) { r = r.copy(extra = if (nv.isNullOrBlank()) r.extra - fs.key else r.extra + (fs.key to nv)) }
                        val etag = Modifier.fillMaxWidth().testTag("campo-extra-${fs.key}")
                        when (fs.extraType) {
                            ExtraType.DATE -> DateField(fs.label, v.ifBlank { null }, { set(it) }, allowClear = true)
                            ExtraType.CHOICE -> {
                                Text(fs.label, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                                // Un valor guardado que no está entre las opciones (p. ej. importado) también se ve.
                                ChoiceChips(if (v.isNotBlank() && v !in fs.options) fs.options + v else fs.options, v.ifBlank { fs.options.first() }, { it }, { set(it) })
                            }
                            ExtraType.LEAD -> {
                                Text(fs.label, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                                ChoiceChips(if (v.isNotBlank() && v !in fs.options) fs.options + v else fs.options, v.ifBlank { fs.options.first() }, { it }, { set(it) })
                                var other by remember(fs.key) { mutableStateOf("") }
                                val bad = other.isNotBlank() && com.allthis.ios.data.Lead.parse(other) == null
                                AllThisTextField(other, { o -> other = o; com.allthis.ios.data.Lead.parse(o)?.let { set(com.allthis.ios.data.Lead.text(it)) } }, "Otra antelación", etag,
                                    placeholder = "45 min, 3 horas, 4 días…", isError = bad, supporting = if (bad) "Escribe un número y «min», «horas» o «días» (hasta 60 días)" else null)
                            }
                            ExtraType.NUMBER -> AllThisTextField(v, { set(it.filter { c -> c.isDigit() }) }, fs.label, etag, number = true)
                            ExtraType.TEXT -> AllThisTextField(v, { set(it) }, fs.label, etag)
                            ExtraType.MULTI -> {
                                Text(fs.label, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                                val chosen = v.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    fs.options.forEachIndexed { i, o ->
                                        val on = o in chosen
                                        SubtleButton((if (on) "✓ " else "") + o, { set((if (on) chosen - o else chosen + o).let { c -> fs.options.filter { it in c } }.joinToString(", ")) },
                                            Modifier.testTag("multi-${fs.key}-$i"), color = if (on) ThemeState.current.accent else AllThisColors.InkMuted)
                                    }
                                }
                            }
                        }
                    }
                }
                fs.hint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted) }
            }
            if (existing != null) extra(existing)
            if (spec.doneLabel != null && existing != null) AllThisCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(spec.doneLabel, style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
                    Switch(existing.done, { onToggleDone() }, colors = SwitchDefaults.colors(checkedTrackColor = ThemeState.current.accent), modifier = Modifier.testTag("hecho").spokenName(spec.doneLabel))
                }
            }
            if (spec.action != null && r.history.isNotEmpty()) AllThisCard(Modifier.fillMaxWidth()) {
                Text("Historial", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
                Text(r.history.sortedDescending().take(30).joinToString(" · ") { Format.date(it) }, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            }
            if (existing != null) footer(existing)
        }
        }
    }
    // Como en las notas: al volver con cambios válidos, se guarda solo.
    val latest = androidx.compose.runtime.rememberUpdatedState(save)
    // Un registro nuevo que se abre y se deja sin tocar no se guarda (p. ej. un día del calendario del ciclo).
    val untouched by rememberField(r)
    val changed = androidx.compose.runtime.rememberUpdatedState(r != (existing ?: untouched) && valid)
    val settled = androidx.compose.runtime.rememberUpdatedState(valid && (existing != null || changed.value))
    DisposableEffect(Unit) { onDispose { if (changed.value) latest.value(); if (settled.value) synced = true } }
}

/** Campo a campo: si en pantalla sigue como estaba ([old]), se toma el valor nuevo guardado ([saved]). */
internal fun adoptUntouched(old: Rec, edited: Rec, saved: Rec): Rec {
    fun <T> pick(o: T, e: T, s: T) = if (e == o) s else e
    return edited.copy(
        title = pick(old.title, edited.title, saved.title), person = pick(old.person, edited.person, saved.person), place = pick(old.place, edited.place, saved.place),
        status = pick(old.status, edited.status, saved.status), note = pick(old.note, edited.note, saved.note), tags = pick(old.tags, edited.tags, saved.tags),
        amountCents = pick(old.amountCents, edited.amountCents, saved.amountCents), date = pick(old.date, edited.date, saved.date),
        endDate = pick(old.endDate, edited.endDate, saved.endDate), everyDays = pick(old.everyDays, edited.everyDays, saved.everyDays),
        number = pick(old.number, edited.number, saved.number), target = pick(old.target, edited.target, saved.target), unit = pick(old.unit, edited.unit, saved.unit),
        done = saved.done, doneAt = saved.doneAt, history = saved.history, entries = saved.entries,
        // Lo extra que se ha cambiado en pantalla se conserva; el resto, como quedó guardado.
        extra = (old.extra.keys + edited.extra.keys).fold(saved.extra) { acc, k ->
            if (edited.extra[k] == old.extra[k]) acc else edited.extra[k]?.let { acc + (k to it) } ?: (acc - k)
        },
    )
}

/**
 * Lo extra al guardar: lo guardado ([live]: pagos, documento enlazado…) y, encima, los campos extra del formulario de
 * [spec] tal y como están en pantalla ([edited]); un campo vaciado se quita.
 */
internal fun mergeExtra(spec: KindSpec, live: Map<String, String>, edited: Map<String, String>): Map<String, String> =
    spec.fields.filter { it.field == Field.EXTRA }.fold(live) { acc, fs ->
        val v = edited[fs.key]?.trim()
        if (v.isNullOrEmpty()) acc - fs.key else acc + (fs.key to v)
    }

private fun fieldText(r: Rec, f: Field): String = when (f) {
    Field.TITLE -> r.title; Field.PERSON -> r.person; Field.PLACE -> r.place; Field.STATUS -> r.status; Field.NOTE -> r.note
    Field.TAGS -> r.tags.joinToString(); Field.AMOUNT -> r.amountCents?.toString().orEmpty(); Field.DATE -> r.date.orEmpty()
    Field.END_DATE -> r.endDate.orEmpty(); Field.EVERY_DAYS -> r.everyDays?.toString().orEmpty(); Field.NUMBER -> r.number?.toString().orEmpty()
    Field.TARGET -> r.target?.toString().orEmpty(); Field.UNIT -> r.unit
    Field.EXTRA -> ""
}
