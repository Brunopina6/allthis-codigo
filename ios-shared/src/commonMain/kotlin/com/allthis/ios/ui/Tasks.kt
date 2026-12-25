package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextDecoration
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
import com.allthis.ios.data.AppData
import com.allthis.ios.data.AppleRemindersFeed
import com.allthis.ios.data.Feedback
import com.allthis.ios.data.HapticKind
import com.allthis.ios.data.ReminderFeed
import com.allthis.ios.data.Format
import com.allthis.ios.data.HourMin
import com.allthis.ios.data.Repeat
import com.allthis.ios.data.Snooze
import com.allthis.ios.data.LotEnd
import com.allthis.ios.data.LotReport
import com.allthis.ios.data.Store
import com.allthis.ios.data.TaskItem
import com.allthis.ios.data.TaskLists
import com.allthis.ios.data.TaskView
import com.allthis.ios.data.TaskLots
import com.allthis.ios.data.Tasks
import com.allthis.ios.data.completeTasks
import com.allthis.ios.data.moveTasks
import com.allthis.ios.data.trashTasks
import com.allthis.ios.OverrideBack

// ---------- Tareas: vistas (hoy, vencidas, próximas, sin fecha, hechas), posponer y edición ----------

@Composable
internal fun TasksScreen(data: AppData, store: Store, onEdit: (String?) -> Unit, onBack: () -> Unit, onWeek: () -> Unit = {}) {
    var title by remember { mutableStateOf("") }
    var due by remember { mutableStateOf<String?>(null) }
    var view by remember { mutableStateOf(TaskView.ALL) }
    var snoozing by remember { mutableStateOf<TaskItem?>(null) }
    // Deslizar a la izquierda: posponer o borrar.
    var swiped by remember { mutableStateOf<TaskItem?>(null) }
    // Elegir varias: hecha, cambiar fecha o borrar de una vez, con un solo «Deshacer».
    val pick = remember { PickState() }
    var dating by remember { mutableStateOf(false) }
    var trashing by remember { mutableStateOf(false) }
    val notice = LocalBottomNotice.current
    val scroll = androidx.compose.foundation.lazy.rememberLazyListState()
    // Recordatorios de Apple (si se activaron en Ajustes): se leen al abrir Tareas.
    LaunchedEffect(data.appleRemindersOn, data.appleReminderLists) { AppleRemindersFeed.refresh(data) }
    val appleAll by AppleRemindersFeed.items.collectAsState()
    val appleMsg by AppleRemindersFeed.message.collectAsState()
    val toggle: (TaskItem) -> Unit = { t -> Feedback.play(data, if (t.done) HapticKind.LIGHT else HapticKind.SUCCESS); store.toggleTask(t.id) }
    val focus = LocalFocusManager.current
    val today = Format.today().toString()
    val tasks = data.tasks
    // Lo que se ve en esta vista, por grupos: la lista y «Todas» usan lo mismo.
    val groups = remember(tasks, view, today) {
        val views = if (view == TaskView.ALL) listOf(TaskView.OVERDUE, TaskView.TODAY, TaskView.UPCOMING, TaskView.UNDATED, TaskView.DONE) else listOf(view)
        views.map { v ->
            val all = Tasks.list(tasks, v, today)
            // Las hechas crecen sin fin (cada ciclo de una tarea que se repite deja una): en «Todas», las últimas; todas en «Hechas».
            TaskGroup(v, if (view == TaskView.ALL && v == TaskView.DONE) TaskLists.doneShown(all) else all, all.size)
        }.filter { it.shown.isNotEmpty() }
    }
    val shown = remember(groups) { groups.flatMap { g -> g.shown.map { it.id } } }
    val chosen = pick.now(shown).toSet()
    val show: (TaskView) -> Unit = { view = it; pick.clear() }
    val act: ((Set<String>) -> LotReport) -> Unit = { change ->
        pick.run(shown) { ids ->
            val r = change(ids)
            if (r.end == LotEnd.DONE) { Feedback.play(data, HapticKind.SUCCESS); null } else r.text
        }
    }
    OverrideBack(pick.on) { pick.stop() }
    val row: @Composable (TaskItem) -> Unit = { t ->
        if (pick.on) PickRow(t.id in pick, { pick.toggle(t.id) }, Modifier.testTag("elegir-tarea-${t.id}")) { TaskText(t, today, data.places) }
        else SwipeRow(data, Modifier.testTag("fila-tarea-${t.id}"), if (t.done) "Pendiente" else "Hecho", { store.toggleTask(t.id) }, { swiped = t }) {
            TaskRow(t, today, data.places, { toggle(t) }, { onEdit(t.id) }, { snoozing = t }) { store.deleteTask(t.id, sticky = true) }
        }
    }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Tareas", { if (pick.on) pick.stop() else onBack() }, icon = AllThisIcons.Reminders) {
            if (!pick.on) IconButton({ onEdit(null) }) { Icon(AllThisIcons.Add, "Nueva tarea con detalles", tint = AllThisColors.SageDark) }
        }
        LazyColumn(Modifier.weight(1f).testTag("lista-tareas"), scroll, contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 16.dp + if (pick.on) 0.dp else notice.space), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!pick.on) item(key = "nueva") {
                AllThisCard(Modifier.fillMaxWidth()) {
                    AllThisTextField(title, { title = it }, "Nueva tarea", Modifier.fillMaxWidth().testTag("tarea-titulo"))
                    Spacer(Modifier.height(8.dp))
                    DateField("Fecha límite", due, { due = it }, allowClear = true)
                    Spacer(Modifier.height(8.dp))
                    PrimaryButton("Añadir", { store.addTask(title, due); title = ""; due = null; focus.clearFocus() }, Modifier.fillMaxWidth().testTag("anadir"), enabled = title.isNotBlank(), icon = AllThisIcons.Add)
                    SubtleButton("Con hora, prioridad, repetición o avisos ›", { onEdit(null) })
                }
            }
            item(key = "vistas") { ChoiceChips(TaskView.entries, view, { it.label }, show, Modifier.testTag("vistas-tareas")) }
            // Tareas atascadas, repeticiones a mano y hora habitual (sin IA ni red; nada cambia hasta tocar un botón).
            // Tareas que siguen insistiendo (plan 3.2 c, 10-dic): «Dejar de insistir» también desde aquí, según los datos.
            if (!pick.on) {
                item(key = "insistiendo") { NaggingCard(data, store) }
                item(key = "sugerencias") { TaskHintsCard(data, store, { onEdit(it) }) }
                item(key = "repaso") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        SubtleButton("Repaso de la semana ›", onWeek, Modifier.testTag("ir-repaso"), icon = AllThisIcons.Week)
                        if (shown.isNotEmpty()) SubtleButton("Seleccionar", { focus.clearFocus(); pick.start(); scroll.requestScrollToItem(0) }, Modifier.heightIn(min = 48.dp).testTag("elegir-empezar"), icon = AllThisIcons.Check)
                    }
                }
            }
            // Los Recordatorios de Apple no son tareas de AllThis: no se eligen.
            if (!pick.on) when (view) {
                TaskView.ALL -> appleReminderItems(data, appleAll, appleMsg, today)
                TaskView.TODAY -> appleReminderItems(data, ReminderFeed.today(appleAll, today), appleMsg, today)
                else -> {}
            }
            if (tasks.isEmpty()) item(key = "vacio") { EmptyState(AllThisIcons.Reminders, "Sin tareas", "Escribe arriba la primera.") }
            else if (view == TaskView.ALL) {
                groups.forEach { (v, list, size) ->
                    item(key = "h-$v") {
                        Text("${v.label} ($size)", style = MaterialTheme.typography.titleSmall,
                            color = if (v == TaskView.OVERDUE) AllThisColors.Danger else AllThisColors.InkSoft, modifier = Modifier.padding(top = 8.dp))
                    }
                    items(list, key = { it.id }) { t -> row(t) }
                    if (size > list.size) item(key = "ver-hechas") {
                        SubtleButton("Ver las $size hechas ›", { show(TaskView.DONE) }, Modifier.testTag("ver-todas-hechas"))
                    }
                }
            } else {
                if (groups.isEmpty()) item(key = "vacio-vista") { EmptyState(AllThisIcons.Check, "Nada en «${view.label}»", "Cambia de vista para ver las demás.") }
                items(groups.flatMap { it.shown }, key = { it.id }) { t -> row(t) }
            }
        }
        if (pick.on) {
            // Con solo hechas elegidas no hay nada que completar ni que cambiar de día.
            val open = tasks.count { it.id in chosen && !it.done }
            PickBar(chosen.size, shown.size, "Toca las tareas que quieras", pick.message, { pick.all(shown) }, { pick.stop() }, listOfNotNull(
                if (open > 0 || chosen.isEmpty()) PickAction(if (open == 1) "Hecha" else "Hechas", AllThisIcons.Check, "elegir-hechas") { act(store::completeTasks) } else null,
                if (open > 0 || chosen.isEmpty()) PickAction("Cambiar fecha", AllThisIcons.Calendar, "elegir-mover") { dating = true } else null,
                PickAction("Borrar", AllThisIcons.Delete, "elegir-borrar", danger = true) { if (chosen.size >= TaskLots.ASK_FROM) trashing = true else act(store::trashTasks) },
            ))
        }
    }
    // Si lo elegido desaparece o queda hecho con la pregunta abierta (un aviso, por ejemplo), la pregunta se cierra.
    if (dating && pick.on && tasks.any { it.id in chosen && !it.done }) TaskDateDialog(tasks.filter { it.id in chosen }, Format.today(), { day -> dating = false; act { store.moveTasks(it, day) } }) { dating = false }
    else dating = false
    if (trashing && pick.on && chosen.isNotEmpty()) TaskTrashDialog(chosen.size, "tareas", { trashing = false; act(store::trashTasks) }) { trashing = false }
    else trashing = false
    swiped?.let { t ->
        SwipeActionsDialog(t, data.snoozeMinutes, { sn -> store.snoozeTask(t.id, sn); swiped = null }, { store.deleteTask(t.id, sticky = true); swiped = null }) { swiped = null }
    }
    snoozing?.let { t -> SnoozeDialog(t, data.snoozeMinutes, { s -> store.snoozeTask(t.id, s); snoozing = null }) { snoozing = null } }
}

/** Las tareas de una vista que se enseñan y cuántas hay en total. */
private data class TaskGroup(val view: TaskView, val shown: List<TaskItem>, val size: Int)

/** Título, cuándo, avisos y prioridad: lo mismo en la lista y al elegir varias. */
@Composable
private fun TaskText(t: TaskItem, today: String, places: List<com.allthis.ios.data.Place>) {
    Text(t.title, style = MaterialTheme.typography.bodyLarge, color = if (t.done) AllThisColors.InkMuted else AllThisColors.Ink,
        textDecoration = if (t.done) TextDecoration.LineThrough else null)
    Tasks.whenText(t, today)?.let { w ->
        val late = !t.done && t.due != null && t.due < today
        Text(w, style = MaterialTheme.typography.bodySmall, color = if (late) AllThisColors.Danger else AllThisColors.InkSoft)
    }
    Tasks.meta(t, places)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft) }
    if (t.priority > 0 && !t.done) Pill(Tasks.priorities[t.priority.coerceIn(0, 2)].second,
        container = if (t.priority >= 2) AllThisColors.PeachContainer else AllThisColors.YellowContainer, content = AllThisColors.Ink)
}

@Composable
private fun TaskRow(t: TaskItem, today: String, places: List<com.allthis.ios.data.Place>, onToggle: () -> Unit, onOpen: () -> Unit, onSnooze: () -> Unit, onDelete: () -> Unit) {
    AllThisCard(Modifier.fillMaxWidth(), onClick = onOpen, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Recordatorio (como en Android): campana en vez de casilla; tocarla lo marca como hecho.
            if (t.reminder) IconButton(onToggle, Modifier.semantics { contentDescription = if (t.done) "Hecho: ${t.title}" else "Marcar como hecho: ${t.title}" }) {
                Icon(if (t.done) AllThisIcons.Check else AllThisIcons.Bell, null, tint = if (t.done) AllThisColors.Sage else AllThisColors.Bell)
            } else RoundCheck(t.done, t.title, onToggle)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) { TaskText(t, today, places) }
            if (!t.done) IconButton(onSnooze) { Icon(AllThisIcons.Snooze, "Posponer tarea", tint = AllThisColors.InkMuted, modifier = Modifier.size(20.dp)) }
            IconButton(onDelete) { Icon(AllThisIcons.Delete, "Borrar tarea", tint = AllThisColors.InkMuted, modifier = Modifier.size(20.dp)) }
        }
    }
}

@Composable
private fun SnoozeDialog(t: TaskItem, shortMinutes: Int, onPick: (Snooze) -> Unit, onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = AllThisColors.Surface,
        title = { Text("Posponer «${t.title}»", color = AllThisColors.Ink) },
        text = {
            Column {
                Text("Solo se mueve el aviso: la fecha y la repetición no cambian.", color = AllThisColors.InkSoft, style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) { Snooze.entries.forEach { s -> SubtleButton(s.label(shortMinutes), { onPick(s) }) } }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onCancel) { Text("Cancelar", color = AllThisColors.Ink) } },
    )
}

/** Para conservar en memoria la tarea con la que se empezó a editar. */
private val taskSaver = androidx.compose.runtime.saveable.Saver<TaskItem?, String>({ t -> t?.let { kotlinx.serialization.json.Json.encodeToString(TaskItem.serializer(), it) }.orEmpty() },
    { s -> if (s.isEmpty()) null else kotlinx.serialization.json.Json.decodeFromString(TaskItem.serializer(), s) })

/**
 * Editar una tarea. Lo escrito se conserva al abrir algo de «Relacionado» y volver (al salir de la pantalla se descarta, como siempre).
 * [visible]: los datos sin las secciones protegidas, para «Relacionado».
 */
@Composable
internal fun TaskEditScreen(task: TaskItem?, data: AppData, store: Store, onBack: () -> Unit, visible: AppData = data, go: (com.allthis.ios.Screen) -> Unit = {}) {
    var title by rememberSaveable { mutableStateOf(task?.title.orEmpty()) }
    var notes by rememberSaveable { mutableStateOf(task?.notes.orEmpty()) }
    var due by rememberSaveable { mutableStateOf(task?.due) }
    var time by rememberSaveable { mutableStateOf(task?.time) }
    var priority by rememberSaveable { mutableStateOf(task?.priority ?: 0) }
    var repeat by rememberSaveable { mutableStateOf(task?.repeat ?: Repeat.NONE) }
    var every by rememberSaveable { mutableStateOf(task?.every ?: 1) }
    var remind by rememberSaveable { mutableStateOf(task?.remind ?: true) }
    var nag by rememberSaveable { mutableStateOf(task?.nagMinutes) }
    var nagMax by rememberSaveable { mutableStateOf(task?.nagMax ?: 3) }
    var nagPaused by rememberSaveable { mutableStateOf(task?.nagPaused ?: false) }
    var reminder by rememberSaveable { mutableStateOf(task?.reminder ?: false) }
    var placeId by rememberSaveable { mutableStateOf(task?.placeId) }
    var placeLeave by rememberSaveable { mutableStateOf(task?.placeLeave ?: false) }
    var pinned by rememberSaveable { mutableStateOf(task?.pinned ?: false) }
    var titleTouched by rememberSaveable { mutableStateOf(false) }
    // Si la tarea cambia mientras tanto (agitar deshace, o se edita desde otra pantalla), lo que aquí no se ha tocado sigue a lo guardado.
    var base by rememberSaveable(stateSaver = taskSaver) { mutableStateOf(task) }
    var leaving by remember { mutableStateOf(false) }
    val old = base
    if (task != null && old != null && task != old) {
        fun <T> follow(mine: T, was: T, now: T) = if (mine == was) now else mine
        title = follow(title, old.title, task.title); notes = follow(notes, old.notes, task.notes); due = follow(due, old.due, task.due); time = follow(time, old.time, task.time)
        priority = follow(priority, old.priority, task.priority); repeat = follow(repeat, old.repeat, task.repeat); every = follow(every, old.every, task.every)
        remind = follow(remind, old.remind, task.remind); nag = follow(nag, old.nagMinutes, task.nagMinutes); nagMax = follow(nagMax, old.nagMax, task.nagMax); nagPaused = follow(nagPaused, old.nagPaused, task.nagPaused)
        reminder = follow(reminder, old.reminder, task.reminder); placeId = follow(placeId, old.placeId, task.placeId); placeLeave = follow(placeLeave, old.placeLeave, task.placeLeave); pinned = follow(pinned, old.pinned, task.pinned)
        base = task
    }
    if (task == null && old != null && !leaving) {
        // Borrada desde otra pantalla: guardar aquí crearía otra nueva.
        Column(Modifier.fillMaxSize()) { ScreenTopBar("Tarea", onBack); EmptyState(AllThisIcons.Check, "Esta tarea ya no existe", "Vuelve atrás. Si se borró, está en «Eliminados recientemente» (Ajustes).") }
        return
    }
    val today = Format.today().toString()
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(if (task == null) "Nueva tarea" else "Editar tarea", onBack) {
            // 9-dic: se borra al momento (con «Deshacer»).
            if (task != null) IconButton({ leaving = true; store.deleteTask(task.id); onBack() }) { Icon(AllThisIcons.Delete, "Borrar tarea", tint = AllThisColors.Danger) }
        }
        // Rediseño (orden 6): «Guardar» va fijo abajo, fuera de lo que se desplaza, así se ve con el teclado abierto (el contenido ya
        // se recorta por encima del teclado); borrar sigue arriba, lejos de guardar. El error se dice junto al campo.
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ChoiceChips(listOf(false, true), reminder, { if (it) "Recordatorio" else "Tarea" }, { reminder = it }, Modifier.testTag("tipo-tarea"))
            AllThisTextField(title, { title = it; titleTouched = true }, "Tarea", Modifier.fillMaxWidth().testTag("tarea-editar-titulo"))
            if (titleTouched && title.isBlank()) FieldError("Escribe la tarea para poder guardarla.", Modifier.testTag("tarea-error-titulo"))
            AllThisTextField(notes, { notes = it }, "Notas (opcional)", Modifier.fillMaxWidth(), singleLine = false, minLines = 2)
            AllThisCard(Modifier.fillMaxWidth()) {
                DateField("Fecha", due, { due = it; if (it == null) { time = null; repeat = Repeat.NONE } }, allowClear = true)
                if (due != null) {
                    Spacer(Modifier.height(8.dp))
                    TimeField("Hora", time, { time = it })
                    Spacer(Modifier.height(8.dp))
                    Text("Repetir", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                    Spacer(Modifier.height(6.dp))
                    RepeatPicker(repeat, every) { r, n -> repeat = r; every = n }
                    if (Repeat.isOn(repeat)) Hint("Al completarla pasa a la siguiente fecha y queda una copia en «Hechas». Posponer no la adelanta.")
                } else Hint("Sin fecha: aparece en «Sin fecha» y no avisa (salvo que la pospongas).")
            }
            AllThisCard(Modifier.fillMaxWidth()) {
                Text("Prioridad", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                Spacer(Modifier.height(6.dp))
                ChoiceChips(Tasks.priorities.map { it.first }, priority, { p -> Tasks.priorities.first { it.first == p }.second }, { priority = it })
            }
            AllThisCard(Modifier.fillMaxWidth()) {
                SwitchRow("Destacar en Inicio", pinned, { pinned = it }, Modifier.testTag("tarea-importante"),
                    subtitle = if (due != null) "Va delante de lo que tenga la misma hora en la cápsula principal y, si se pasa de fecha y no hay nada por delante, sigue ahí."
                        else "Necesita fecha para salir en la cápsula principal: ponle una arriba.")
            }
            AllThisCard(Modifier.fillMaxWidth()) {
                SwitchRow("Avisar", remind, { remind = it }, subtitle = if (time != null) "A las $time del día" else "A la hora general de los avisos (${data.reminderHour}:00)")
                if (remind) {
                    Text("Insistir hasta completarla", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                    Spacer(Modifier.height(6.dp))
                    ChoiceChips(Tasks.nagOptions, nag, Tasks::nagLabel, { nag = it })
                    if (nag != null) {
                        Spacer(Modifier.height(6.dp))
                        ChoiceChips(listOf(1, 2, 3, 5, 10), nagMax, { "Hasta $it ${if (it == 1) "vez" else "veces"}" }, { nagMax = it })
                        Hint("Repite el aviso como mucho $nagMax ${if (nagMax == 1) "vez" else "veces"}, cada uno con un solo sonido; al marcarla como hecha se cancela el resto.")
                        if (task != null) SwitchRow("Dejar de insistir por ahora", nagPaused, { nagPaused = it }, Modifier.testTag("pausar-insistir"), subtitle = "Sigue avisando a su hora, pero sin repetir")
                    }
                    RemindersOffNote(data, store)
                    if (data.quietOn) Hint("Horas de descanso: ${com.allthis.ios.data.Quiet.label(data.quietFrom, data.quietTo)}. Lo que caiga dentro avisa al terminar.")
                    Hint(iosNotice)
                }
            }
            // Aviso por ubicación (como en Android): al llegar o al salir de un lugar guardado en «Lugares».
            if (data.places.isNotEmpty() || placeId != null) AllThisCard(Modifier.fillMaxWidth().testTag("tarea-lugar")) {
                Text("Avisarme por ubicación", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                Spacer(Modifier.height(6.dp))
                ChoiceChips(listOf<String?>(null) + data.places.map { it.id }, placeId, { id -> data.places.firstOrNull { it.id == id }?.name ?: if (id == null) "No" else "Lugar borrado" }, { placeId = it })
                if (placeId != null) {
                    Spacer(Modifier.height(6.dp))
                    ChoiceChips(listOf(false, true), placeLeave, { if (it) "Al salir" else "Al llegar" }, { placeLeave = it })
                    Hint("iOS vigila el lugar aunque AllThis esté cerrada (necesita la ubicación «Siempre»). Avisa cada vez que llegues o salgas mientras la tarea siga pendiente.")
                }
            }
            if (task != null && !task.done) AllThisCard(Modifier.fillMaxWidth()) {
                Text("Posponer el aviso", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                HourMin.parseIso(task.snoozeUntil)?.let { s ->
                    Text("Pospuesta a ${Format.date(s.date.toString())} a las ${HourMin.text(s.time)}", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Snooze.entries.forEach { s -> SubtleButton(s.label(data.snoozeMinutes), { store.snoozeTask(task.id, s) }) }
                    if (task.snoozeUntil != null) SubtleButton("Quitar", { store.clearSnooze(task.id) }, color = AllThisColors.Danger)
                }
            }
            if (task != null) SubtleButton(if (task.done) "Marcar como pendiente" else "Marcar como hecha", { store.toggleTask(task.id); onBack() })
            if (task?.due != null && task.due < today && !task.done) Hint("Esta tarea está vencida.")
            // Mandarla a Recordatorios de Apple (para verla en el Watch o en una lista compartida).
            if (task != null && !task.done) SendToRemindersCard(task, data, store)
            if (task != null) RelatedCard(com.allthis.ios.data.Relations.Ref(com.allthis.ios.data.DataSearch.Target.TASK, task.id), visible, store, go)
        }
        FormSaveBar {
            PrimaryButton("Guardar", {
                store.saveTask(
                    TaskItem(
                        id = task?.id.orEmpty(), title = title, due = due, done = task?.done ?: false, createdAt = task?.createdAt ?: 0, doneAt = task?.doneAt,
                        time = if (due == null) null else time, priority = priority, notes = notes, repeat = if (due == null) Repeat.NONE else repeat, every = every,
                        anchor = task?.anchor, remind = remind, snoozeUntil = task?.snoozeUntil, nagMinutes = nag, nagMax = nagMax,
                        isDemo = task?.isDemo ?: false, reminder = reminder, placeId = placeId, placeLeave = placeId != null && placeLeave,
                        nagPaused = nag != null && nagPaused, pinned = pinned,
                    ),
                )
                onBack()
            }, Modifier.fillMaxWidth().testTag("guardar-tarea"), enabled = title.isNotBlank())
        }
    }
}
