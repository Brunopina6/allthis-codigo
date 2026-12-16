package com.allthis.ios.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

// Recordatorios de Apple y Siri en Tareas y en «Hoy» (9-dic). Se leen cada vez desde la app Recordatorios (EventKit): no se copian
// a AllThis. Desde aquí se pueden marcar como hechos, y una tarea de AllThis se puede mandar a una lista de Recordatorios.

/** Un recordatorio pendiente de la app Recordatorios (lo que se dicta a Siri acaba ahí). */
data class AppleReminder(
    val id: String,
    val title: String,
    /** AAAA-MM-DD, o null si no tiene fecha. */
    val due: String? = null,
    val time: String? = null,
    val list: String = "",
    val listId: String = "",
)

/** Una lista de Recordatorios. */
data class ReminderListInfo(val id: String, val title: String)

/** Recordatorios de Apple (EventKit, el mismo almacén que el calendario). Los callbacks llegan en el hilo principal. */
expect object AppleReminders {
    /** Estado del permiso ([CalAccess]). */
    fun status(): String
    /**
     * Null si se puede pedir el permiso; si no, por qué. Dentro de LiveContainer, iOS mira el Info de la app que lo aloja: si no
     * trae la explicación del permiso de Recordatorios, pedirlo cerraría la app, así que no se pide y se explica.
     */
    fun blocked(): String?
    fun requestAccess(onResult: (Boolean, String?) -> Unit)
    fun lists(): List<ReminderListInfo>
    /** Recordatorios sin completar de [listIds] (vacía = todas las listas). */
    fun incomplete(listIds: List<String>, onResult: (List<AppleReminder>, String?) -> Unit)
    /** Marca como hecho. Null si fue bien; si no, el motivo. */
    fun complete(id: String): String?
    /** Crea un recordatorio en [listId] (null = la lista por defecto). (identificador, motivo si falla). */
    fun add(listId: String?, title: String, due: String?, time: String?, notes: String): Pair<String?, String?>

    // ── Buzones (10-dic): listas en las que Atajos deja mensajes para AllThis ([Inboxes]) ──

    /**
     * La lista [name]: primero por [knownId] (`calendarIdentifier` guardado), luego por título. Si no existe y [create], la crea
     * en la cuenta de la lista por defecto de Recordatorios. (lista, motivo si no se pudo).
     */
    fun ensureList(name: String, knownId: String?, create: Boolean): Pair<ReminderListInfo?, String?>
    /** Recordatorios sin completar de la lista [listId], con sus notas y su fecha de creación (los callbacks, en el hilo principal). */
    fun pending(listId: String, onResult: (List<InboxItem>, String?) -> Unit)
    /** Los ya completados desde [since] (ms) en [listId]. Solo lee; lo usa la búsqueda de pagos perdidos ([ExpenseRecovery]). */
    fun completedSince(listId: String, since: Long, onResult: (List<InboxItem>, String?) -> Unit)
    /**
     * Marca como completado (nunca borra). Con [clearNotes] vacía antes sus notas (p. ej. si traían algo sensible) y, si se da
     * [title], cambia el título por ese (revisión del 10-dic: un título `AT|coche|fin|lat|lon` o un enlace también llevan datos).
     */
    fun complete(id: String, clearNotes: Boolean, title: String? = null): String?
    /** Avisa cuando cambia algo en Recordatorios o Calendario mientras AllThis está abierta; devuelve cómo dejar de escuchar. */
    fun onChanged(f: () -> Unit): () -> Unit
}

internal object RemindersText {
    fun explain(status: String): String = when (status) {
        CalAccess.GRANTED -> "AllThis puede leer tus Recordatorios para enseñarlos aquí."
        CalAccess.DENIED -> "Has denegado el acceso a Recordatorios. Para verlos aquí, abre Ajustes del iPhone › Privacidad y seguridad › Recordatorios › AllThis y elige «Acceso total»."
        CalAccess.RESTRICTED -> "Este iPhone no deja a las apps usar Recordatorios (restricción o control parental)."
        CalAccess.WRITE_ONLY -> "AllThis solo puede añadir recordatorios. Para verlos aquí, elige «Acceso total» en Ajustes del iPhone › Privacidad y seguridad › Recordatorios."
        else -> "AllThis te pedirá permiso para leer tus Recordatorios. Tus listas solo se leen: no se copian a AllThis, y solo se cambian cuando marcas uno como hecho. Lo que llega a una lista-buzón «AllThis · …» sí se copia a AllThis y se marca como completado (solo si la preparas)."
    }
}

/** Lógica pura de los recordatorios de Apple que se enseñan. */
internal object ReminderFeed {
    /**
     * Los que se enseñan: sin los que salieron de una tarea de AllThis que sigue en la lista (si se borró la tarea, su recordatorio
     * vuelve a salir: sigue pendiente en Recordatorios), ni los de las listas-buzón «AllThis · …» (son mensajes de los atajos para
     * AllThis, no tareas: marcarlos aquí los perdería; ver [Inboxes.isInboxList]), ordenados por fecha y hora.
     */
    fun visible(all: List<AppleReminder>, d: AppData): List<AppleReminder> {
        val tasks = d.tasks.mapTo(HashSet()) { it.id }
        val mine = d.appleReminderLinks.filterKeys { it in tasks }.values.toSet()
        return all.filter { it.id !in mine && !Inboxes.isInboxList(d, it.listId, it.list) }.distinctBy { it.id }.sortedWith(compareBy({ it.due ?: "9999" }, { it.time ?: "99" }, { it.title }))
    }

    /** Los de «Hoy» del Inicio: vencidos, de hoy y sin fecha (como las tareas). */
    fun today(all: List<AppleReminder>, todayIso: String): List<AppleReminder> = all.filter { it.due == null || it.due <= todayIso }

    /** «Hoy · 18:00 · Compras» para la fila. */
    fun line(r: AppleReminder, todayIso: String): String = listOfNotNull(
        when { r.due == null -> null; r.due < todayIso -> "Vencido · ${Format.date(r.due)}"; r.due == todayIso -> "Hoy"; else -> Format.date(r.due) },
        r.time, r.list.takeIf { it.isNotBlank() }, "de Recordatorios",
    ).joinToString(" · ")
}

/**
 * Lo último leído de Recordatorios, para Tareas y el Inicio. Los callbacks de EventKit llegan en el hilo principal y aquí solo
 * se escribe un [MutableStateFlow] (la pantalla lo lee con collectAsState).
 */
internal object AppleRemindersFeed {
    private val _items = MutableStateFlow<List<AppleReminder>>(emptyList())
    val items: StateFlow<List<AppleReminder>> = _items
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message

    fun refresh(d: AppData) {
        if (!d.appleRemindersOn) { _items.value = emptyList(); _message.value = null; return }
        AppleReminders.blocked()?.let { _items.value = emptyList(); _message.value = it; return }
        val st = AppleReminders.status()
        if (st != CalAccess.GRANTED) { _items.value = emptyList(); _message.value = RemindersText.explain(st); return }
        AppleReminders.incomplete(d.appleReminderLists) { l, err -> _items.value = ReminderFeed.visible(l, d); _message.value = err }
    }

    /** Marca como hecho y vuelve a leer. */
    fun complete(d: AppData, id: String) {
        val err = AppleReminders.complete(id)
        if (err != null) _message.value = err else _items.value = _items.value.filterNot { it.id == id }
        refresh(d)
        if (err != null) _message.value = err
    }

    fun clear() { _items.value = emptyList(); _message.value = null }
}

/** Activa los Recordatorios de Apple: pide permiso si hace falta (o explica por qué no se puede pedir). */
internal fun Store.enableAppleReminders(onResult: (String?) -> Unit) {
    AppleReminders.blocked()?.let { return onResult(it) }
    val st = AppleReminders.status()
    if (st == CalAccess.GRANTED) { update { it.copy(appleRemindersOn = true).chose("recordatorios", true) }; AppleRemindersFeed.refresh(data.value); return onResult(null) }
    if (st != CalAccess.UNKNOWN) return onResult(RemindersText.explain(st))
    AppleReminders.requestAccess { ok, why ->
        if (ok) { update { it.copy(appleRemindersOn = true).chose("recordatorios", true) }; AppleRemindersFeed.refresh(data.value); onResult(null) } else onResult(why ?: RemindersText.explain(AppleReminders.status()))
    }
}

fun Store.disableAppleReminders() { update { it.copy(appleRemindersOn = false).chose("recordatorios", false) }; AppleRemindersFeed.clear() }

/**
 * Enciende o apaga una lista. Vacía = todas; al quitar una con «todas» activas, se guardan las demás. La última no se puede quitar
 * (la lista quedaría vacía, que es «todas»): devuelve false y no cambia nada. Para no ver ninguna, se apaga «Ver mis Recordatorios».
 */
fun Store.setAppleReminderList(id: String, on: Boolean, all: List<String>): Boolean {
    val current = data.value.appleReminderLists.ifEmpty { all }
    val next = if (on) (current + id).distinct() else current - id
    if (next.isEmpty()) return false
    update { d -> d.copy(appleReminderLists = if (next.toSet() == all.toSet()) emptyList() else next) }
    return true
}

internal const val LAST_REMINDER_LIST = "Tiene que quedar al menos una lista. Para no ver ninguna, apaga «Ver mis Recordatorios en Tareas y en «Hoy»»."

/** Manda una tarea de AllThis a Recordatorios (una sola vez). Devuelve el mensaje para la persona. */
internal fun Store.sendTaskToReminders(taskId: String, listId: String?, onResult: (String) -> Unit) {
    val t = data.value.tasks.firstOrNull { it.id == taskId } ?: return onResult("La tarea ya no existe.")
    if (taskId in data.value.appleReminderLinks) return onResult("«${t.title}» ya está en Recordatorios.")
    AppleReminders.blocked()?.let { return onResult(it) }
    val st = AppleReminders.status()
    if (st == CalAccess.UNKNOWN) return AppleReminders.requestAccess { ok, why ->
        if (ok) sendTaskToReminders(taskId, listId, onResult) else onResult(why ?: RemindersText.explain(AppleReminders.status()))
    }
    if (st != CalAccess.GRANTED && st != CalAccess.WRITE_ONLY) return onResult(RemindersText.explain(st))
    val (id, err) = AppleReminders.add(listId, t.title, t.due, t.time, t.notes)
    if (id == null) return onResult(err ?: "No se pudo añadir a Recordatorios.")
    update { it.copy(appleReminderLinks = it.appleReminderLinks + (taskId to id)) }
    onResult("«${t.title}» añadida a Recordatorios. Allí no se marca sola: si la completas en un sitio, márcala también en el otro.")
}
