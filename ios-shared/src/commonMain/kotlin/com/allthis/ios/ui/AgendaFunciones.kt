package com.allthis.ios.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.Screen
import com.allthis.ios.data.AgendaCalendar
import com.allthis.ios.data.AppData
import com.allthis.ios.data.AppleCalendar
import com.allthis.ios.data.AppleReminder
import com.allthis.ios.data.AppleReminders
import com.allthis.ios.data.AppleRemindersFeed
import com.allthis.ios.data.CalAccess
import com.allthis.ios.data.Feedback
import com.allthis.ios.data.LAST_REMINDER_LIST
import com.allthis.ios.data.enableWeekReview
import com.allthis.ios.data.Format
import com.allthis.ios.data.HapticKind
import com.allthis.ios.data.HourMin
import com.allthis.ios.data.OwnCalendar
import com.allthis.ios.data.OwnCalendarSync
import com.allthis.ios.data.ReminderFeed
import com.allthis.ios.data.Repeat
import com.allthis.ios.data.Snooze
import com.allthis.ios.data.Store
import com.allthis.ios.data.TaskHint
import com.allthis.ios.data.TaskHintKind
import com.allthis.ios.data.TaskItem
import com.allthis.ios.data.TaskPatterns
import com.allthis.ios.data.Time
import com.allthis.ios.data.WeekReview
import com.allthis.ios.data.applyTaskHint
import com.allthis.ios.data.disableAppleReminders
import com.allthis.ios.data.dismissTaskHint
import com.allthis.ios.data.enableAppleReminders
import com.allthis.ios.data.moveTask
import com.allthis.ios.data.removeOwnCalendar
import com.allthis.ios.data.sendTaskToReminders
import com.allthis.ios.data.setAppleReminderList
import com.allthis.ios.data.setOwnCalendar
import com.allthis.ios.data.setOwnCalendarKind
import com.allthis.ios.data.setWeekReview
import com.allthis.ios.data.setWeekReviewTime
import com.allthis.ios.data.splitTask
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.plus
import kotlin.math.abs

// Funciones nuevas de la agenda (9-dic): calendario «AllThis» en el Calendario de Apple, repaso semanal, Recordatorios de Apple,
// gestos de deslizar con háptica y sugerencias de Tareas. La lógica está en data/ (OwnCalendar, WeekReview, AppleReminders,
// Haptics y TaskPatterns); las pruebas, en FuncionesAgendaTest.

// ---------- Ajustes › Agenda y apps de Apple ----------

internal fun LazyListScope.agendaAppleSettings(data: AppData, store: Store, go: (Screen) -> Unit) {
    item(key = "agenda-apple-titulo") { Section("Agenda y apps de Apple") }
    item(key = "calendario-allthis") { OwnCalendarCard(data, store) }
    item(key = "recordatorios-apple") { AppleRemindersCard(data, store) }
    item(key = "repaso-semanal") { WeekReviewCard(data, store, go) }
}

@Composable
internal fun OwnCalendarCard(data: AppData, store: Store) {
    var msg by remember { mutableStateOf<String?>(null) }
    var confirmRemove by remember { mutableStateOf(false) }
    var confirmOn by remember { mutableStateOf(false) }
    fun turnOn() { store.setOwnCalendar(true); OwnCalendarSync.run(store) { msg = it } }
    AllThisCard(Modifier.fillMaxWidth().testTag("calendario-allthis")) {
        Text("Calendario «AllThis» en el iPhone", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
        SwitchRow("Mantener mi calendario «AllThis»", data.ownCalOn, { on ->
            // Si iOS va a pedir el permiso, antes se explica qué hará AllThis con él (el texto del permiso de iOS es más general).
            if (on) { if (AppleCalendar.status() == CalAccess.UNKNOWN && AppleCalendar.blocked() == null) confirmOn = true else turnOn() }
            else { store.setOwnCalendar(false); msg = "Ya no se actualiza. Lo que ya está en Calendario se queda; puedes quitarlo abajo." }
        }, Modifier.testTag("calendario-allthis-on"),
            subtitle = "Un calendario aparte en la app Calendario: sale en su widget, en la pantalla bloqueada, en el Apple Watch y en Siri (LiveContainer no carga widgets propios).")
        if (data.ownCalOn) {
            Text("Qué se pone", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 4.dp))
            OwnCalendar.kinds.forEach { (k, label) ->
                SwitchRow(label, k in data.ownCalKinds, { on -> store.setOwnCalendarKind(k, on); OwnCalendarSync.run(store) { msg = it } }, Modifier.testTag("calendario-allthis-$k"))
            }
            SubtleButton("Sincronizar ahora", { OwnCalendarSync.run(store) { msg = it } }, Modifier.testTag("calendario-allthis-sincronizar"), icon = AllThisIcons.Refresh)
            if (data.ownCalSyncedAt > 0) Hint("Última vez: ${Format.date(Time.local(data.ownCalSyncedAt).date.toString())} a las ${Time.hhmm(data.ownCalSyncedAt)} · ${data.ownCalLinks.size} evento${if (data.ownCalLinks.size == 1) "" else "s"}.")
        }
        Hint("Se actualiza al abrir AllThis (y con «Sincronizar ahora»): si algo cambia o se borra aquí, cambia allí. AllThis solo toca ese calendario y los eventos que puso él; " +
            "tus otros calendarios no. Nunca entra nada de las secciones protegidas con Face ID ni de salud. Si usas iCloud Calendario, Apple lo copia a tus otros dispositivos.")
        if (data.ownCalId.isNotBlank()) SubtleButton("Quitar el calendario «AllThis» del iPhone", { confirmRemove = true }, Modifier.testTag("calendario-allthis-quitar"),
            color = AllThisColors.Danger, icon = AllThisIcons.Delete)
        msg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.testTag("calendario-allthis-mensaje")) }
    }
    if (confirmOn) AlertDialog(
        onDismissRequest = { confirmOn = false },
        containerColor = AllThisColors.Surface,
        title = { Text("Antes de pedir el permiso", color = AllThisColors.Ink) },
        text = {
            Text("Ahora iOS te pedirá «Acceso total» a Calendarios. Con ese permiso, AllThis creará un calendario llamado «AllThis» " +
                "(en iCloud si lo usas, y entonces Apple lo copia a tus otros dispositivos) y pondrá, cambiará y quitará en él, cada vez que " +
                "abras la app, los eventos de lo que elijas abajo: cuentas atrás, turnos y vacaciones, ITV y mantenimientos, documentos que " +
                "caducan, fin de garantías y cobros de suscripciones. Tus otros calendarios y sus eventos no se tocan.",
                color = AllThisColors.Ink, modifier = Modifier.testTag("calendario-allthis-explicacion"))
        },
        confirmButton = { TextButton({ confirmOn = false; turnOn() }, Modifier.testTag("confirmar-calendario-allthis")) { Text("Seguir", color = AllThisColors.SageDeep) } },
        dismissButton = { TextButton({ confirmOn = false }) { Text("Cancelar", color = AllThisColors.Ink) } },
    )
    if (confirmRemove) AlertDialog(
        onDismissRequest = { confirmRemove = false },
        containerColor = AllThisColors.Surface,
        text = { Text("Se borra el calendario «AllThis» de la app Calendario, con los eventos que puso AllThis. Tus datos de AllThis y tus otros calendarios no se tocan.", color = AllThisColors.Ink) },
        confirmButton = { TextButton({ msg = store.removeOwnCalendar(); confirmRemove = false }, Modifier.testTag("confirmar-quitar-calendario")) { Text("Quitar", color = AllThisColors.Danger) } },
        dismissButton = { TextButton({ confirmRemove = false }) { Text("Cancelar", color = AllThisColors.Ink) } },
    )
}

@Composable
internal fun AppleRemindersCard(data: AppData, store: Store) {
    var msg by remember { mutableStateOf<String?>(null) }
    AllThisCard(Modifier.fillMaxWidth().testTag("recordatorios-apple")) {
        Text("Recordatorios de Apple y Siri", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
        SwitchRow("Ver mis Recordatorios en Tareas y en «Hoy»", data.appleRemindersOn, { on ->
            if (on) store.enableAppleReminders { msg = it } else { store.disableAppleReminders(); msg = null }
        }, Modifier.testTag("recordatorios-apple-on"),
            subtitle = "Lo que dictas a Siri («recuérdame comprar pilas mañana») o apuntas en Recordatorios. Se leen cada vez: no se copian a AllThis, y solo se cambian cuando marcas uno como hecho.")
        if (data.appleRemindersOn) {
            // Las listas-buzón «AllThis · …» no se enseñan aquí (nunca salen en Tareas ni en «Hoy»).
            val lists = remember(data.appleRemindersOn) { AppleReminders.lists().filterNot { com.allthis.ios.data.Inboxes.isInboxList(data, it.id, it.title) } }
            if (lists.isNotEmpty()) Text("Listas que se ven", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 4.dp))
            lists.forEach { l ->
                SwitchRow(l.title, data.appleReminderLists.isEmpty() || l.id in data.appleReminderLists, { on ->
                    if (store.setAppleReminderList(l.id, on, lists.map { it.id })) { msg = null; AppleRemindersFeed.refresh(store.data.value) }
                    else msg = LAST_REMINDER_LIST
                }, Modifier.testTag("recordatorios-lista-${l.id}"))
            }
        }
        msg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger, modifier = Modifier.testTag("recordatorios-apple-mensaje")) }
    }
}

@Composable
internal fun WeekReviewCard(data: AppData, store: Store, go: (Screen) -> Unit) {
    var warn by remember { mutableStateOf<String?>(null) }
    AllThisCard(Modifier.fillMaxWidth().testTag("repaso-semanal")) {
        val time = HourMin.ofMinutes(data.weekReviewHour * 60 + data.weekReviewMinute)
        // Encender pide antes el permiso de avisos; sin él se queda apagado y se explica (iOS rechazaría el aviso sin decir nada).
        SwitchRow("Repaso semanal del domingo", data.weekReviewOn, { on ->
            if (on) store.enableWeekReview { warn = it } else { store.setWeekReview(false); warn = null }
        }, Modifier.testTag("repaso-on"),
            subtitle = "Cada domingo a las $time llega «Tu semana»: lo hecho, lo que queda colgando y lo que viene. El aviso no enseña tus datos.")
        warn?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger, modifier = Modifier.testTag("repaso-permiso")) }
        if (data.weekReviewOn) TimeField("Hora del aviso", time, { hhmm -> HourMin.parse(hhmm)?.let { store.setWeekReviewTime(it.hour, it.minute) } }, allowClear = false)
        SubtleButton("Abrir el repaso ahora ›", { go(Screen.WeekReview) }, Modifier.testTag("abrir-repaso"))
    }
}

// ---------- Repaso semanal ----------

@Composable
internal fun WeekReviewScreen(data: AppData, store: Store, go: (Screen) -> Unit, back: () -> Unit) {
    val today = Format.today()
    val r = remember(data, today) { WeekReview.build(data, today) }
    val monday = AgendaCalendar.weekStart(today).plus(7, DateTimeUnit.DAY)
    var msg by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Tu semana", back, icon = AllThisIcons.Week)
        LazyColumn(Modifier.weight(1f).testTag("repaso-lista"), contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 16.dp + LocalBottomNotice.current.space), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item(key = "cabecera") { Text("Del ${Format.date(r.from.toString())} al ${Format.date(r.to.toString())}", style = MaterialTheme.typography.titleSmall, color = AllThisColors.InkSoft) }
            item(key = "hecho") {
                AllThisCard(Modifier.fillMaxWidth().testTag("repaso-hecho")) {
                    Text("Lo hecho", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
                    val n = r.doneTasks.size
                    Text(when (n) { 0 -> "Ninguna tarea completada esta semana."; 1 -> "1 tarea completada."; else -> "$n tareas completadas." }, color = AllThisColors.Ink,
                        modifier = Modifier.testTag("repaso-tareas-hechas"))
                    r.doneTasks.take(5).forEach { Text("✓ ${it.title}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft) }
                    if (r.routinesDue > 0) Text("Rutinas: ${r.routinesDone} de ${r.routinesDue} veces que tocaban.", color = AllThisColors.Ink, modifier = Modifier.testTag("repaso-rutinas"))
                    WeekReview.spendingLine(r)?.let { Text(it, color = AllThisColors.Ink, modifier = Modifier.testTag("repaso-gasto")) }
                }
            }
            item(key = "colgando-titulo") {
                Text("Lo que queda colgando (${r.overdue.size + r.undated.size})", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
            }
            if (r.overdue.isEmpty() && r.undated.isEmpty()) item(key = "colgando-vacio") { Text("Nada vencido ni sin fecha. ¡Bien!", color = AllThisColors.InkSoft) }
            items((r.overdue + r.undated).take(30), key = { "c-${it.id}" }) { t ->
                AllThisCard(Modifier.fillMaxWidth().testTag("repaso-pendiente-${t.id}"), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
                    Text(t.title, color = AllThisColors.Ink, style = MaterialTheme.typography.bodyLarge)
                    Text(if (t.due == null) "Sin fecha" else "Vencida · ${Format.date(t.due)}", style = MaterialTheme.typography.bodySmall,
                        color = if (t.due == null) AllThisColors.InkSoft else AllThisColors.Danger)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        SubtleButton("Al lunes", {
                            store.moveTask(t.id, monday.toString())
                            msg = "«${t.title}» pasa al lunes ${Format.date(monday.toString())}." +
                                if (Repeat.isOn(t.repeat)) " Solo esta vez: después sigue ${Repeat.label(t.repeat, t.every).lowercase()} como siempre." else ""
                        },
                            Modifier.testTag("repaso-lunes-${t.id}"))
                        if (t.due != null && !Repeat.isOn(t.repeat)) SubtleButton("Algún día", { store.moveTask(t.id, null); msg = "«${t.title}» queda sin fecha (en «Sin fecha»)." },
                            Modifier.testTag("repaso-algun-dia-${t.id}"))
                        SubtleButton("Quitar", { store.deleteTask(t.id, sticky = true); msg = null }, Modifier.testTag("repaso-quitar-${t.id}"), color = AllThisColors.Danger)
                    }
                }
            }
            item(key = "siguiente") {
                AllThisCard(Modifier.fillMaxWidth().testTag("repaso-siguiente")) {
                    Text("La semana que viene", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
                    if (r.next.isEmpty()) Text("Nada apuntado todavía.", color = AllThisColors.InkSoft)
                    r.next.groupBy { it.date }.forEach { (day, lines) ->
                        Text(Format.longDate(day), style = MaterialTheme.typography.labelLarge, color = AllThisColors.SageDeep, modifier = Modifier.padding(top = 6.dp))
                        lines.forEach { Text(it.text, color = AllThisColors.Ink, style = MaterialTheme.typography.bodyMedium) }
                    }
                }
            }
            item(key = "ir-tareas") { SubtleButton("Ver todas las tareas ›", { go(Screen.Tasks) }) }
            msg?.let { m -> item(key = "mensaje") { Text(m, color = AllThisColors.Ink, modifier = Modifier.testTag("repaso-mensaje")) } }
        }
    }
}

// ---------- Gestos de deslizar ----------

/**
 * Fila que se desliza: a la derecha, [onRight] («Hecho»); a la izquierda, [onLeft] (posponer o borrar). Vibra al soltar si
 * «Respuesta háptica» está encendida. Los botones de la fila siguen ahí (VoiceOver y quien no quiera deslizar).
 */
@Composable
internal fun SwipeRow(data: AppData, modifier: Modifier, rightLabel: String, onRight: () -> Unit, onLeft: () -> Unit, content: @Composable () -> Unit) {
    val state = rememberSwipeToDismissBoxState()
    val scope = rememberCoroutineScope()
    SwipeToDismissBox(
        state = state,
        modifier = modifier,
        backgroundContent = {
            val right = state.dismissDirection == SwipeToDismissBoxValue.StartToEnd
            val left = state.dismissDirection == SwipeToDismissBoxValue.EndToStart
            Row(
                Modifier.fillMaxSize().clip(RoundedCornerShape(20.dp)).background(if (left) AllThisColors.PeachContainer else AllThisColors.SageContainer).padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (left) Arrangement.End else Arrangement.Start,
            ) {
                if (right) { Icon(AllThisIcons.Check, null, tint = AllThisColors.SageDeep); Spacer(Modifier.width(8.dp)); Text(rightLabel, color = AllThisColors.SageDeep) }
                if (left) { Text("Posponer o borrar", color = AllThisColors.Ink); Spacer(Modifier.width(8.dp)); Icon(AllThisIcons.Snooze, null, tint = AllThisColors.Ink) }
            }
        },
        onDismiss = { v ->
            // Primero la fila vuelve a su sitio y después se aplica la acción: si la tarea cambia de grupo (p. ej. a «Hechas»)
            // mientras la fila sigue desplazada, la lista no llega a quedarse quieta.
            scope.launch {
                state.reset()
                when (v) {
                    SwipeToDismissBoxValue.StartToEnd -> { Feedback.play(data, HapticKind.SUCCESS); onRight() }
                    SwipeToDismissBoxValue.EndToStart -> { Feedback.play(data, HapticKind.LIGHT); onLeft() }
                    else -> {}
                }
            }
        },
    ) { content() }
}

/** Lo que sale al deslizar una tarea a la izquierda: posponer el aviso o borrarla (con «Deshacer»). */
@Composable
internal fun SwipeActionsDialog(t: TaskItem, shortMinutes: Int, onSnooze: (Snooze) -> Unit, onDelete: () -> Unit, onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = AllThisColors.Surface,
        title = { Text("«${t.title}»", color = AllThisColors.Ink) },
        text = {
            Column {
                if (!t.done) {
                    Text("Posponer el aviso (la fecha no cambia):", color = AllThisColors.InkSoft, style = MaterialTheme.typography.bodyMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) { Snooze.entries.forEach { s -> SubtleButton(s.label(shortMinutes), { onSnooze(s) }, Modifier.testTag("deslizar-posponer-${s.name}")) } }
                }
                SubtleButton("Borrar la tarea", onDelete, Modifier.testTag("deslizar-borrar"), color = AllThisColors.Danger, icon = AllThisIcons.Delete)
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onCancel) { Text("Cancelar", color = AllThisColors.Ink) } },
    )
}

/**
 * Deslizar de lado para cambiar de mes, semana o día. Solo observa (no roba el toque a la lista) y no empieza en el borde izquierdo,
 * que es el gesto de volver de App.kt.
 */
internal fun Modifier.horizontalSwipe(key: Any, onPrev: () -> Unit, onNext: () -> Unit): Modifier = pointerInput(key) {
    val edge = 40.dp.toPx()
    val min = 70.dp.toPx()
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        if (down.position.x <= edge) return@awaitEachGesture
        var dx = 0f
        var dy = 0f
        while (true) {
            val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
            dx = change.position.x - down.position.x
            dy = change.position.y - down.position.y
            if (!change.pressed) {
                if (abs(dx) > min && abs(dx) > 2 * abs(dy)) { if (dx < 0) onNext() else onPrev() }
                break
            }
        }
    }
}

// ---------- Tareas atascadas y repeticiones ----------

@Composable
internal fun TaskHintsCard(data: AppData, store: Store, onEdit: (String) -> Unit) {
    val hints = remember(data.tasks, data.taskHintsDismissed) { TaskPatterns.hints(data.tasks, data.taskHintsDismissed, Format.today()) }
    var msg by remember { mutableStateOf<String?>(null) }
    var splitting by rememberField<TaskHint?>(null)
    // La tarea que se estaba partiendo se hizo o se borró en otro sitio.
    val gone = splitting?.takeIf { h -> data.tasks.none { it.id == h.taskId && !it.done } }
    LaunchedEffect(gone) { if (gone != null) { splitting = null; msg = "«${gone.title}» ya no está pendiente: no se ha apuntado nada." } }
    if (hints.isEmpty() && msg == null) return
    AllThisCard(Modifier.fillMaxWidth().testTag("sugerencias-tareas")) {
        Text("Sugerencias", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
        hints.forEach { h ->
            Text(h.text, color = AllThisColors.Ink, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp).testTag("sugerencia-${h.key}"))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                when (h.kind) {
                    TaskHintKind.STUCK -> {
                        SubtleButton("Partirla", { splitting = h }, Modifier.testTag("sugerencia-partir"))
                        SubtleButton("Otro día", { h.taskId?.let(onEdit) }, Modifier.testTag("sugerencia-otro-dia"))
                        SubtleButton("Quitarla", {
                            h.taskId?.let { store.deleteTask(it, sticky = true) }
                        }, Modifier.testTag("sugerencia-quitar"), color = AllThisColors.Danger)
                    }
                    else -> SubtleButton("Aplicar", { msg = store.applyTaskHint(h) }, Modifier.testTag("sugerencia-aplicar"))
                }
                SubtleButton("No volver a sugerir", { store.dismissTaskHint(h.key) }, Modifier.testTag("sugerencia-descartar"), color = AllThisColors.InkMuted)
            }
        }
        Hint("Se calcula en el iPhone con tus tareas (sin IA ni internet). Nada cambia hasta que tocas un botón.")
        msg?.let { Text(it, color = AllThisColors.SageDeep, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("sugerencia-mensaje")) }
    }
    splitting?.takeIf { gone == null }?.let { h ->
        var step by rememberField("", false, h.key)
        AlertDialog(
            onDismissRequest = { splitting = null },
            containerColor = AllThisColors.Surface,
            title = { Text("Partir «${h.title}»", color = AllThisColors.Ink) },
            text = {
                Column {
                    Text("¿Cuál es el primer paso pequeño? Se apunta para hoy y la tarea grande sigue en la lista.", color = AllThisColors.InkSoft, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(8.dp))
                    AllThisTextField(step, { step = it }, "Primer paso", Modifier.fillMaxWidth().testTag("primer-paso"))
                }
            },
            confirmButton = {
                TextButton({ if (h.taskId?.let { store.splitTask(it, step) } == true) msg = "Apuntado para hoy: «${step.trim()}»."; splitting = null }, Modifier.testTag("confirmar-partir"), enabled = step.isNotBlank()) {
                    Text("Apuntar", color = AllThisColors.SageDeep)
                }
            },
            dismissButton = { TextButton({ splitting = null }) { Text("Cancelar", color = AllThisColors.Ink) } },
        )
    }
}

// ---------- Recordatorios de Apple en Tareas, en «Hoy» y en el editor ----------

internal fun LazyListScope.appleReminderItems(data: AppData, list: List<AppleReminder>, message: String?, todayIso: String) {
    if (!data.appleRemindersOn) return
    item(key = "rec-apple-titulo") {
        Text("De Recordatorios (${list.size})", style = MaterialTheme.typography.titleSmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 8.dp).testTag("recordatorios-apple-titulo"))
    }
    message?.let { m -> item(key = "rec-apple-msg") { Text(m, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger, modifier = Modifier.testTag("recordatorios-apple-aviso")) } }
    if (list.isEmpty() && message == null) item(key = "rec-apple-vacio") { Text("Nada pendiente en Recordatorios.", color = AllThisColors.InkMuted, style = MaterialTheme.typography.bodySmall) }
    items(list, key = { "rec-apple-${it.id}" }) { r -> AppleReminderRow(data, r, todayIso) }
}

@Composable
internal fun AppleReminderRow(data: AppData, r: AppleReminder, todayIso: String) {
    AllThisCard(Modifier.fillMaxWidth().testTag("recordatorio-apple-${r.id}"), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RoundCheck(false, r.title) { Feedback.play(data, HapticKind.SUCCESS); AppleRemindersFeed.complete(data, r.id) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(r.title, style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink)
                val late = r.due != null && r.due < todayIso
                Text(ReminderFeed.line(r, todayIso), style = MaterialTheme.typography.bodySmall, color = if (late) AllThisColors.Danger else AllThisColors.InkSoft)
            }
        }
    }
}

/** Líneas de Recordatorios en la tarjeta «Hoy» del Inicio. */
@Composable
internal fun HomeAppleReminders(data: AppData, todayIso: String) {
    LaunchedEffect(data.appleRemindersOn, data.appleReminderLists) { AppleRemindersFeed.refresh(data) }
    if (!data.appleRemindersOn) return
    val all by AppleRemindersFeed.items.collectAsState()
    val list = ReminderFeed.today(all, todayIso).take(3)
    if (list.isEmpty()) return
    androidx.compose.material3.HorizontalDivider(Modifier.padding(vertical = 4.dp), color = AllThisColors.Outline)
    list.forEach { r ->
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().testTag("hoy-recordatorio-${r.id}")) {
            RoundCheck(false, r.title) { Feedback.play(data, HapticKind.SUCCESS); AppleRemindersFeed.complete(data, r.id) }
            Column(Modifier.weight(1f).padding(start = 6.dp)) {
                Text(r.title, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink)
                Text(ReminderFeed.line(r, todayIso), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            }
        }
    }
}

/** En el editor de una tarea: mandarla a una lista de Recordatorios (para verla en el Watch o compartirla). */
@Composable
internal fun SendToRemindersCard(task: TaskItem, data: AppData, store: Store) {
    var msg by remember { mutableStateOf<String?>(null) }
    val linked = task.id in data.appleReminderLinks
    val lists = remember(data.appleRemindersOn) { AppleReminders.lists() }
    var listId by remember { mutableStateOf<String?>(null) }
    AllThisCard(Modifier.fillMaxWidth().testTag("tarea-recordatorios")) {
        Text("Recordatorios de Apple", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
        if (linked) Hint("Esta tarea ya está en Recordatorios. Si la completas allí, márcala también aquí.")
        else {
            if (lists.size > 1) ChoiceChips(listOf<String?>(null) + lists.map { it.id }, listId, { id -> lists.firstOrNull { it.id == id }?.title ?: "La de siempre" }, { listId = it },
                Modifier.testTag("tarea-recordatorios-lista"))
            SubtleButton("Enviar a Recordatorios", { store.sendTaskToReminders(task.id, listId) { msg = it } }, Modifier.testTag("enviar-recordatorios"), icon = AllThisIcons.Share)
            Hint("Crea una copia en Recordatorios para verla en el Apple Watch o en una lista compartida. Se envían el título, la fecha, la hora y las notas.")
        }
        msg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.testTag("enviar-recordatorios-mensaje")) }
    }
}
