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
import platform.EventKit.EKRecurrenceFrequency
import platform.EventKit.EKRecurrenceRule
import platform.EventKit.EKSource
import platform.EventKit.EKSourceType
import platform.EventKit.EKEvent
import platform.EventKit.EKEventStore
import platform.EventKit.EKSpan
import platform.Foundation.NSCalendar
import platform.Foundation.NSCalendarUnitDay
import platform.Foundation.NSCalendarUnitHour
import platform.Foundation.NSCalendarUnitMinute
import platform.Foundation.NSCalendarUnitMonth
import platform.Foundation.NSCalendarUnitYear
import platform.Foundation.NSDate
import platform.Foundation.NSDateComponents
import platform.Foundation.NSError
import platform.Foundation.NSSelectorFromString
import platform.Foundation.NSURL
import platform.Foundation.dateByAddingTimeInterval
import platform.Foundation.timeIntervalSinceDate
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/**
 * Calendario de Apple con EventKit. Leer necesita «Acceso total» (iOS 17: `requestFullAccessToEvents`; antes, `requestAccess`).
 * Nada se copia a AllThis: los eventos se leen cada vez que se abre el calendario.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
actual object AppleCalendar {
    private var store = EKEventStore()
    private val entity get() = EKEntityType.EKEntityTypeEvent

    actual fun status(): String = when (EKEventStore.authorizationStatusForEntityType(entity).toLong()) {
        // En iOS 17, «Authorized» y «FullAccess» son el mismo valor.
        3L -> CalAccess.GRANTED
        2L -> CalAccess.DENIED
        1L -> CalAccess.RESTRICTED
        4L -> CalAccess.WRITE_ONLY
        else -> CalAccess.UNKNOWN
    }

    actual fun requestAccess(onResult: (Boolean, String?) -> Unit) {
        val done: (Boolean, NSError?) -> Unit = { granted, error ->
            dispatch_async(dispatch_get_main_queue()) {
                if (error != null) runCatching { TechLog.event("calendario", "permiso-error", "${error.domain} ${error.code}") }
                if (granted) store = EKEventStore()
                onResult(granted, if (granted) null else CalAccess.explain(status()))
            }
        }
        if (store.respondsToSelector(NSSelectorFromString("requestFullAccessToEventsWithCompletion:"))) {
            store.requestFullAccessToEventsWithCompletion { granted, error -> done(granted, error) }
        } else {
            @Suppress("DEPRECATION")
            store.requestAccessToEntityType(entity) { granted, error -> done(granted, error) }
        }
    }

    actual fun events(from: String, to: String, onResult: (List<AppleEvent>, String?) -> Unit) {
        if (status() != CalAccess.GRANTED) return onResult(emptyList(), CalAccess.explain(status()))
        val start = nsDate(from, null) ?: return onResult(emptyList(), "Fecha no válida.")
        val end = nsDate(to, null)?.dateByAddingTimeInterval(24.0 * 3600) ?: return onResult(emptyList(), "Fecha no válida.")
        val out = runCatching {
            val pred = store.predicateForEventsWithStartDate(start, endDate = end, calendars = null)
            store.eventsMatchingPredicate(pred).orEmpty().mapNotNull { it as? EKEvent }.mapNotNull { ev ->
                val s = ev.startDate ?: return@mapNotNull null
                val (sd, st) = parts(s)
                val e = ev.endDate?.let { parts(it) }
                AppleEvent(
                    id = ev.eventIdentifier ?: ev.calendarItemIdentifier, title = ev.title?.takeIf { it.isNotBlank() } ?: "(Sin título)", date = sd,
                    time = if (ev.allDay) null else st, endDate = e?.first?.takeIf { it != sd }, endTime = if (ev.allDay) null else e?.second,
                    allDay = ev.allDay, calendar = ev.calendar?.title.orEmpty(), place = ev.location.orEmpty().take(120),
                    calendarId = ev.calendar?.calendarIdentifier.orEmpty(),
                )
            }
        }
        out.onSuccess { onResult(it, null) }.onFailure { onResult(emptyList(), "No se pudieron leer los calendarios del iPhone.") }
    }

    actual fun add(draft: AppleDraft, onResult: (String?, String?) -> Unit) {
        val st = status()
        if (st != CalAccess.GRANTED && st != CalAccess.WRITE_ONLY) {
            if (st == CalAccess.UNKNOWN) return requestAccess { ok, why -> if (ok) add(draft, onResult) else onResult(null, why) }
            return onResult(null, CalAccess.explain(st))
        }
        val cal = store.defaultCalendarForNewEvents ?: return onResult(null, "No hay ningún calendario donde añadir eventos en este iPhone.")
        val allDay = draft.time == null
        val start = nsDate(draft.date, draft.time) ?: return onResult(null, "Fecha no válida.")
        val end = when {
            allDay -> nsDate(draft.endDate ?: draft.date, null)?.dateByAddingTimeInterval(24.0 * 3600 - 1)
            draft.endTime != null -> nsDate(draft.endDate ?: draft.date, draft.endTime)
            else -> null
        }?.takeIf { it.timeIntervalSinceDate(start) > 0 } ?: start.dateByAddingTimeInterval(3600.0)
        val ev = EKEvent.eventWithEventStore(store)
        ev.title = draft.title
        ev.startDate = start
        ev.endDate = end
        ev.allDay = allDay
        ev.calendar = cal
        if (draft.place.isNotBlank()) ev.location = draft.place
        if (draft.note.isNotBlank()) ev.notes = draft.note
        memScoped {
            val err = alloc<ObjCObjectVar<NSError?>>()
            val ok = store.saveEvent(ev, span = EKSpan.EKSpanThisEvent, error = err.ptr)
            if (ok) onResult(ev.eventIdentifier ?: ev.calendarItemIdentifier, null)
            else onResult(null, "No se pudo añadir al Calendario de Apple" + (err.value?.localizedDescription?.let { ": $it" } ?: "."))
        }
    }

    // ── Calendario «AllThis» ──

    actual fun blocked(): String? {
        if (status() != CalAccess.UNKNOWN) return null
        // Desde iOS 17 se pide el acceso total, y iOS mira solo su clave.
        val full = store.respondsToSelector(NSSelectorFromString("requestFullAccessToEventsWithCompletion:"))
        return HostApp.missing(listOf(if (full) "NSCalendarsFullAccessUsageDescription" else "NSCalendarsUsageDescription"), "Calendarios")
    }

    private fun isICloud(s: EKSource?) = s != null && s.sourceType == EKSourceType.EKSourceTypeCalDAV && s.title.equals("iCloud", ignoreCase = true)

    /**
     * El calendario «AllThis» cuando el identificador guardado ya no vale: Apple avisa de que `calendarIdentifier` es propio de
     * cada dispositivo y se pierde con una sincronización completa. Se busca por el nombre, el de iCloud primero.
     */
    private fun ownByTitle(): EKCalendar? = store.calendarsForEntityType(entity).mapNotNull { it as? EKCalendar }
        .filter { it.title == OwnCalendar.TITLE && it.allowsContentModifications }
        .sortedBy { if (isICloud(it.source)) 0 else 1 }
        .firstOrNull()

    actual fun ensureOwnCalendar(savedId: String): OwnCalReady {
        if (savedId.isNotBlank()) store.calendarWithIdentifier(savedId)?.let { return OwnCalReady(it.calendarIdentifier, created = false) }
        // Antes de crear otro, el que ya se llama «AllThis» (otro iPhone, reinstalación, iCloud): nada de calendarios repetidos.
        ownByTitle()?.let { return OwnCalReady(it.calendarIdentifier, created = false) }
        // En iCloud si la persona lo usa (así sale también en el Apple Watch y en sus otros dispositivos); si no, en el iPhone.
        val sources = store.sources.mapNotNull { it as? EKSource }
        val source = sources.firstOrNull { isICloud(it) }
            ?: sources.firstOrNull { it.sourceType == EKSourceType.EKSourceTypeLocal }
            ?: store.defaultCalendarForNewEvents?.source
            ?: return OwnCalReady(null, false, "No hay ninguna cuenta de calendarios en este iPhone donde crear «AllThis».")
        val cal = EKCalendar.calendarForEntityType(entity, eventStore = store)
        cal.title = OwnCalendar.TITLE
        cal.source = source
        cal.CGColor = platform.UIKit.UIColor(red = 0.36, green = 0.55, blue = 0.45, alpha = 1.0).CGColor
        return memScoped {
            val err = alloc<ObjCObjectVar<NSError?>>()
            if (store.saveCalendar(cal, commit = true, error = err.ptr)) OwnCalReady(cal.calendarIdentifier, created = true)
            else OwnCalReady(null, false, "No se pudo crear el calendario «AllThis»" + (err.value?.localizedDescription?.let { ": $it" } ?: "."))
        }
    }

    actual fun ownState(calendarId: String, linked: Set<String>, from: String, to: String): OwnCalState? {
        val cal = store.calendarWithIdentifier(calendarId) ?: return null
        val start = nsDate(from, null) ?: return null
        val end = nsDate(to, null)?.dateByAddingTimeInterval(24.0 * 3600) ?: return null
        return runCatching {
            // Lo apuntado que sigue en este calendario (un evento borrado en Calendario, o de otro iPhone, ya no está).
            val alive = linked.filter { id -> store.eventWithIdentifier(id)?.calendar?.calendarIdentifier == calendarId }.toSet()
            // Eventos con la marca de AllThis en la URL (las apariciones de uno que se repite comparten identificador).
            val pred = store.predicateForEventsWithStartDate(start, endDate = end, calendars = listOf(cal))
            val tagged = store.eventsMatchingPredicate(pred).orEmpty().mapNotNull { it as? EKEvent }.mapNotNull { ev ->
                val key = OwnCalendar.keyFromUrl(ev.URL?.absoluteString) ?: return@mapNotNull null
                (ev.eventIdentifier ?: ev.calendarItemIdentifier) to key
            }.distinctBy { it.first }
            OwnCalState(alive, tagged)
        }.getOrNull()
    }

    actual fun writeOwn(calendarId: String, ops: OwnCalOps): OwnCalWrite {
        val cal = store.calendarWithIdentifier(calendarId) ?: return OwnCalWrite(emptyMap(), emptyList(), ops.upserts.map { it.item.key }, "No está el calendario «AllThis».")
        val pending = linkedMapOf<String, EKEvent>()
        val failed = mutableListOf<String>()
        val removed = mutableListOf<String>()
        memScoped {
            val err = alloc<ObjCObjectVar<NSError?>>()
            ops.upserts.forEach { u ->
                // Solo se reutiliza un evento si sigue en el calendario «AllThis»; nunca se cambia uno de otro calendario.
                val old = u.eventId?.let { store.eventWithIdentifier(it) }?.takeIf { it.calendar?.calendarIdentifier == calendarId }
                val ev = old ?: EKEvent.eventWithEventStore(store)
                if (!fill(ev, u.item, cal)) { failed += u.item.key; return@forEach }
                if (store.saveEvent(ev, span = EKSpan.EKSpanFutureEvents, commit = false, error = err.ptr)) pending[u.item.key] = ev
                else failed += u.item.key
            }
            ops.removes.forEach { r ->
                val ev = store.eventWithIdentifier(r.eventId)
                // Ya no está (la persona lo borró en Calendario): se olvida. Si está en otro calendario, no se toca.
                if (ev == null) { removed += r.eventId; return@forEach }
                if (ev.calendar?.calendarIdentifier != calendarId) { removed += r.eventId; return@forEach }
                if (store.removeEvent(ev, span = EKSpan.EKSpanFutureEvents, commit = false, error = err.ptr)) removed += r.eventId else failed += r.key
            }
            if (!store.commit(err.ptr)) {
                // Nada a medias: se descarta lo que no se guardó, y la próxima vez se vuelve a intentar todo.
                store.reset()
                return OwnCalWrite(emptyMap(), emptyList(), ops.upserts.map { it.item.key },
                    "No se pudo guardar en el Calendario de Apple" + (err.value?.localizedDescription?.let { ": $it" } ?: "."))
            }
        }
        // Los identificadores se leen después de guardar (los eventos nuevos no tienen uno fijo hasta entonces).
        val saved = linkedMapOf<String, String>()
        pending.forEach { (key, ev) -> (ev.eventIdentifier ?: ev.calendarItemIdentifier).let { saved[key] = it } }
        return OwnCalWrite(saved, removed, failed)
    }

    actual fun removeOwnCalendar(calendarId: String): OwnCalRemoved {
        // Sin acceso total no se ve ningún calendario: no se puede decir que «no estaba».
        if (status() != CalAccess.GRANTED) return OwnCalRemoved(false, CalAccess.explain(status()))
        // El apuntado o, si su identificador ya no vale, el que se llama «AllThis».
        val cal = calendarId.takeIf { it.isNotBlank() }?.let { store.calendarWithIdentifier(it) } ?: ownByTitle() ?: return OwnCalRemoved(removed = false)
        if (cal.title != OwnCalendar.TITLE) return OwnCalRemoved(false, "Ese calendario ya no se llama «AllThis»: no se borra. Bórralo tú en la app Calendario si quieres.")
        return memScoped {
            val err = alloc<ObjCObjectVar<NSError?>>()
            if (store.removeCalendar(cal, commit = true, error = err.ptr)) OwnCalRemoved(removed = true)
            else OwnCalRemoved(false, "No se pudo quitar el calendario «AllThis»" + (err.value?.localizedDescription?.let { ": $it" } ?: "."))
        }
    }

    /** Escribe [item] en [ev]: título, fechas, nota y repetición (EKRecurrenceRule). */
    private fun fill(ev: EKEvent, item: OwnCalItem, cal: EKCalendar): Boolean {
        val start = nsDate(item.date, item.time) ?: return false
        val end = when {
            item.allDay -> nsDate(item.endDate ?: item.date, null)?.dateByAddingTimeInterval(24.0 * 3600 - 1)
            item.endTime != null -> nsDate(item.endDate ?: item.date, item.endTime)
            else -> null
        }?.takeIf { it.timeIntervalSinceDate(start) > 0 } ?: start.dateByAddingTimeInterval(3600.0)
        ev.calendar = cal
        ev.title = item.title
        ev.allDay = item.allDay
        ev.startDate = start
        ev.endDate = end
        ev.notes = item.note
        // La marca de AllThis: así se reconoce el evento aunque se pierdan los enlaces guardados (ver OwnCalendar.plan).
        ev.URL = NSURL.URLWithString(OwnCalendar.tagUrl(item.key))
        ev.setRecurrenceRules(recurrence(item)?.let { listOf(it) })
        return true
    }

    /**
     * Regla sencilla de EventKit. Las mensuales desde un día 29-31 y las anuales desde el 29-feb no llegan aquí: EventKit se
     * saltaría los meses cortos y AllThis los recorta al último día, así que [OwnCalendar.items] las pone una por una.
     */
    private fun recurrence(item: OwnCalItem): EKRecurrenceRule? {
        val freq = when (item.repeat) {
            Repeat.DAILY, Repeat.DAYS -> EKRecurrenceFrequency.EKRecurrenceFrequencyDaily
            Repeat.WEEKLY -> EKRecurrenceFrequency.EKRecurrenceFrequencyWeekly
            Repeat.MONTHLY -> EKRecurrenceFrequency.EKRecurrenceFrequencyMonthly
            Repeat.YEARLY -> EKRecurrenceFrequency.EKRecurrenceFrequencyYearly
            else -> return null
        }
        return EKRecurrenceRule(recurrenceWithFrequency = freq, interval = item.every.coerceAtLeast(1).toLong(), end = null)
    }

    private fun nsDate(iso: String, time: String?): NSDate? {
        val d = Days.parse(iso) ?: return null
        val t = HourMin.parse(time)
        val c = NSDateComponents().apply {
            year = d.year.toLong(); month = d.month.ordinal.toLong() + 1; day = d.day.toLong()
            hour = (t?.hour ?: 0).toLong(); minute = (t?.minute ?: 0).toLong(); second = 0
        }
        return NSCalendar.currentCalendar.dateFromComponents(c)
    }

    private fun parts(date: NSDate): Pair<String, String> {
        val c = NSCalendar.currentCalendar.components(NSCalendarUnitYear or NSCalendarUnitMonth or NSCalendarUnitDay or NSCalendarUnitHour or NSCalendarUnitMinute, fromDate = date)
        val day = "${c.year.toString().padStart(4, '0')}-${c.month.toString().padStart(2, '0')}-${c.day.toString().padStart(2, '0')}"
        return day to "${c.hour.toString().padStart(2, '0')}:${c.minute.toString().padStart(2, '0')}"
    }
}
