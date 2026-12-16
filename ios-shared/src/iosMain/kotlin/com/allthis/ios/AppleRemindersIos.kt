package com.allthis.ios.data

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.EventKit.EKCalendar
import platform.EventKit.EKEntityType
import platform.EventKit.EKEventStore
import platform.EventKit.EKReminder
import platform.EventKit.EKEventStoreChangedNotification
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.timeIntervalSince1970
import platform.Foundation.NSDate
import platform.Foundation.NSDateComponentUndefined
import platform.Foundation.NSDateComponents
import platform.Foundation.NSError
import platform.Foundation.NSSelectorFromString
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/**
 * Recordatorios de Apple con EventKit (iOS 17+: `requestFullAccessToReminders`). Nada se copia a AllThis: se leen cada vez.
 * Lo que se dicta a Siri («recuérdame…») acaba en Recordatorios, así que también sale aquí.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
actual object AppleReminders {
    private var store = EKEventStore()
    private val entity get() = EKEntityType.EKEntityTypeReminder
    /** Desde iOS 17 el permiso que se pide es el de acceso total, y iOS mira solo su clave. */
    private val fullAccess get() = store.respondsToSelector(NSSelectorFromString("requestFullAccessToRemindersWithCompletion:"))
    private val keys get() = if (fullAccess) listOf("NSRemindersFullAccessUsageDescription") else listOf("NSRemindersUsageDescription")

    actual fun status(): String = when (EKEventStore.authorizationStatusForEntityType(entity).toLong()) {
        3L -> CalAccess.GRANTED
        2L -> CalAccess.DENIED
        1L -> CalAccess.RESTRICTED
        4L -> CalAccess.WRITE_ONLY
        else -> CalAccess.UNKNOWN
    }

    /** Dentro de LiveContainer cuenta el Info.plist de LiveContainer: si no declara el permiso, no se pide (ver [HostApp]). */
    actual fun blocked(): String? = if (status() != CalAccess.UNKNOWN) null else HostApp.missing(keys, "Recordatorios")

    actual fun requestAccess(onResult: (Boolean, String?) -> Unit) {
        blocked()?.let { return onResult(false, it) }
        val done: (Boolean, NSError?) -> Unit = { granted, error ->
            dispatch_async(dispatch_get_main_queue()) {
                if (error != null) runCatching { TechLog.event("recordatorios", "permiso-error", "${error.domain} ${error.code}") }
                if (granted) store = EKEventStore()
                onResult(granted, if (granted) null else RemindersText.explain(status()))
            }
        }
        if (fullAccess) {
            store.requestFullAccessToRemindersWithCompletion { granted, error -> done(granted, error) }
        } else {
            @Suppress("DEPRECATION")
            store.requestAccessToEntityType(entity) { granted, error -> done(granted, error) }
        }
    }

    private fun calendars(): List<EKCalendar> = store.calendarsForEntityType(entity).mapNotNull { it as? EKCalendar }

    actual fun lists(): List<ReminderListInfo> {
        if (status() != CalAccess.GRANTED) return emptyList()
        return calendars().map { ReminderListInfo(it.calendarIdentifier, it.title) }
    }

    actual fun incomplete(listIds: List<String>, onResult: (List<AppleReminder>, String?) -> Unit) {
        if (status() != CalAccess.GRANTED) return onResult(emptyList(), RemindersText.explain(status()))
        val all = calendars()
        val chosen = if (listIds.isEmpty()) all else all.filter { it.calendarIdentifier in listIds }
        if (chosen.isEmpty()) return onResult(emptyList(), null)
        // Sin fecha de inicio ni de fin: todos los pendientes, también los que no tienen fecha.
        val pred = store.predicateForIncompleteRemindersWithDueDateStarting(null, ending = null, calendars = chosen)
        store.fetchRemindersMatchingPredicate(pred) { list ->
            val out = list.orEmpty().mapNotNull { it as? EKReminder }.take(300).map { r ->
                val c = r.dueDateComponents
                val hasDay = c != null && c.year != NSDateComponentUndefined && c.month != NSDateComponentUndefined && c.day != NSDateComponentUndefined
                val due = if (hasDay) "${c!!.year.toString().padStart(4, '0')}-${c.month.toString().padStart(2, '0')}-${c.day.toString().padStart(2, '0')}" else null
                val time = if (hasDay && c!!.hour != NSDateComponentUndefined) "${c.hour.toString().padStart(2, '0')}:${(if (c.minute == NSDateComponentUndefined) 0L else c.minute).toString().padStart(2, '0')}" else null
                AppleReminder(r.calendarItemIdentifier, r.title?.takeIf { it.isNotBlank() } ?: "(Sin título)", due, time, r.calendar?.title.orEmpty(), r.calendar?.calendarIdentifier.orEmpty())
            }
            dispatch_async(dispatch_get_main_queue()) { onResult(out, null) }
        }
    }

    actual fun complete(id: String): String? {
        if (status() != CalAccess.GRANTED) return RemindersText.explain(status())
        val r = store.calendarItemWithIdentifier(id) as? EKReminder ?: return "Ese recordatorio ya no está en Recordatorios."
        r.completed = true
        return memScoped {
            val err = alloc<ObjCObjectVar<NSError?>>()
            if (store.saveReminder(r, commit = true, error = err.ptr)) null
            else "No se pudo marcar en Recordatorios" + (err.value?.localizedDescription?.let { ": $it" } ?: ".")
        }
    }

    actual fun add(listId: String?, title: String, due: String?, time: String?, notes: String): Pair<String?, String?> {
        val st = status()
        if (st != CalAccess.GRANTED && st != CalAccess.WRITE_ONLY) return null to RemindersText.explain(st)
        val cal = listId?.let { id -> calendars().firstOrNull { it.calendarIdentifier == id } } ?: store.defaultCalendarForNewReminders()
            ?: return null to "No hay ninguna lista de Recordatorios en este iPhone."
        val r = EKReminder.reminderWithEventStore(store)
        r.title = title
        r.calendar = cal
        if (notes.isNotBlank()) r.notes = notes
        Days.parse(due)?.let { d ->
            val t = HourMin.parse(time)
            r.dueDateComponents = NSDateComponents().apply {
                year = d.year.toLong(); month = d.month.ordinal.toLong() + 1; day = d.day.toLong()
                if (t != null) { hour = t.hour.toLong(); minute = t.minute.toLong() }
            }
        }
        return memScoped {
            val err = alloc<ObjCObjectVar<NSError?>>()
            if (store.saveReminder(r, commit = true, error = err.ptr)) r.calendarItemIdentifier to null
            else null to ("No se pudo añadir a Recordatorios" + (err.value?.localizedDescription?.let { ": $it" } ?: "."))
        }
    }

    // ── Buzones (10-dic, plan 3.0 B2) ──

    actual fun ensureList(name: String, knownId: String?, create: Boolean): Pair<ReminderListInfo?, String?> {
        if (status() != CalAccess.GRANTED) return null to RemindersText.explain(status())
        val all = calendars()
        val found = all.firstOrNull { knownId != null && it.calendarIdentifier == knownId } ?: all.firstOrNull { it.title == name }
        if (found != null) return ReminderListInfo(found.calendarIdentifier, found.title) to null
        if (!create) return null to "No está la lista «$name» en Recordatorios."
        // La cuenta de la lista por defecto (iCloud o «En mi iPhone»). Sin ninguna lista, no hay dónde crearla: se explica.
        val source = store.defaultCalendarForNewReminders()?.source
            ?: return null to "No hay ninguna cuenta de Recordatorios en este iPhone donde crear «$name». Abre la app Recordatorios una vez, crea cualquier lista y vuelve a pulsar «Preparar»."
        val cal = EKCalendar.calendarForEntityType(entity, eventStore = store)
        cal.title = name
        cal.source = source
        return memScoped {
            val err = alloc<ObjCObjectVar<NSError?>>()
            if (store.saveCalendar(cal, commit = true, error = err.ptr)) ReminderListInfo(cal.calendarIdentifier, cal.title) to null
            else null to ("No se pudo crear la lista «$name» en Recordatorios" + (err.value?.localizedDescription?.let { ": $it" } ?: "."))
        }
    }

    /**
     * Solo los sin completar: `predicateForIncompleteRemindersWithDueDateStarting(nil, nil, …)`, que según Apple da «todos los
     * pendientes» de esas listas, también los que no tienen fecha (como [incomplete]). Con `predicateForRemindersInCalendars` se
     * traerían también los miles de completados que el buzón va dejando (nunca borra). El filtro `!completed` se queda por si acaso.
     * No se usa `reminder.URL`: Atajos no la deja ahí.
     */
    actual fun pending(listId: String, onResult: (List<InboxItem>, String?) -> Unit) {
        if (status() != CalAccess.GRANTED) return onResult(emptyList(), RemindersText.explain(status()))
        val cal = calendars().firstOrNull { it.calendarIdentifier == listId }
            ?: return onResult(emptyList(), "La lista ya no está en Recordatorios.")
        val pred = store.predicateForIncompleteRemindersWithDueDateStarting(null, ending = null, calendars = listOf(cal))
        store.fetchRemindersMatchingPredicate(pred) { list ->
            val out = list.orEmpty().mapNotNull { it as? EKReminder }.filter { !it.completed }
                // Si hay muchos sin poder tratar, que no tapen a los que acaban de llegar.
                .sortedByDescending { it.creationDate?.timeIntervalSince1970 ?: 0.0 }.take(200).map { r ->
                val created = r.creationDate?.let { (it.timeIntervalSince1970 * 1000.0).toLong() } ?: 0L
                InboxItem(r.calendarItemIdentifier, r.title.orEmpty(), r.notes.orEmpty(), created, listId)
            }
            dispatch_async(dispatch_get_main_queue()) { onResult(out, null) }
        }
    }

    actual fun completedSince(listId: String, since: Long, onResult: (List<InboxItem>, String?) -> Unit) {
        if (status() != CalAccess.GRANTED) return onResult(emptyList(), RemindersText.explain(status()))
        val cal = calendars().firstOrNull { it.calendarIdentifier == listId }
            ?: return onResult(emptyList(), "La lista ya no está en Recordatorios.")
        val pred = store.predicateForCompletedRemindersWithCompletionDateStarting(NSDate.dateWithTimeIntervalSince1970(since / 1000.0), ending = null, calendars = listOf(cal))
        store.fetchRemindersMatchingPredicate(pred) { list ->
            val out = list?.mapNotNull { it as? EKReminder }?.map { r ->
                InboxItem(r.calendarItemIdentifier, r.title.orEmpty(), r.notes.orEmpty(), r.creationDate?.let { (it.timeIntervalSince1970 * 1000.0).toLong() } ?: 0L, listId)
            }
            dispatch_async(dispatch_get_main_queue()) { if (out == null) onResult(emptyList(), "Recordatorios no ha contestado. Vuelve a intentarlo.") else onResult(out, null) }
        }
    }

    actual fun complete(id: String, clearNotes: Boolean, title: String?): String? {
        if (status() != CalAccess.GRANTED) return RemindersText.explain(status())
        val r = store.calendarItemWithIdentifier(id) as? EKReminder ?: return "Ese recordatorio ya no está en Recordatorios."
        if (clearNotes) r.notes = null
        if (title != null) r.title = title
        r.completed = true
        return memScoped {
            val err = alloc<ObjCObjectVar<NSError?>>()
            if (store.saveReminder(r, commit = true, error = err.ptr)) null
            else "No se pudo marcar en Recordatorios" + (err.value?.localizedDescription?.let { ": $it" } ?: ".")
        }
    }

    /** `EKEventStoreChangedNotification`: llega en el hilo principal mientras AllThis está abierta. */
    actual fun onChanged(f: () -> Unit): () -> Unit {
        val nc = NSNotificationCenter.defaultCenter
        val token = nc.addObserverForName(EKEventStoreChangedNotification, `object` = null, queue = NSOperationQueue.mainQueue) { _ -> f() }
        return { nc.removeObserver(token) }
    }
}
