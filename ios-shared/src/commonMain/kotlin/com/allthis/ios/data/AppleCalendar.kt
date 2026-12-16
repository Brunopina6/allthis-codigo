package com.allthis.ios.data

import kotlinx.datetime.LocalDate

/** Evento del Calendario de Apple (solo lectura en AllThis: no se copia ni se guarda). Una aparición por día de inicio. */
data class AppleEvent(
    /** Identificador del evento en el iPhone (los repetidos comparten identificador; cada aparición tiene su [date]). */
    val id: String,
    val title: String,
    /** AAAA-MM-DD. */
    val date: String,
    val time: String? = null,
    val endDate: String? = null,
    val endTime: String? = null,
    val allDay: Boolean = false,
    /** Nombre del calendario («Casa», «Trabajo», «Festivos»…). */
    val calendar: String = "",
    val place: String = "",
    /** Identificador del calendario (para no enseñar el calendario «AllThis», que ya sale como lo propio). */
    val calendarId: String = "",
)

/** Cita de AllThis que se añade al Calendario de Apple. */
data class AppleDraft(val title: String, val date: String, val time: String?, val endDate: String?, val endTime: String?, val place: String, val note: String)

/** Estado del permiso de calendarios de iOS. */
internal object CalAccess {
    const val UNKNOWN = "sin decidir"
    const val GRANTED = "concedido"
    const val DENIED = "denegado"
    const val RESTRICTED = "restringido"
    /** iOS 17: solo puede añadir eventos, no leerlos. */
    const val WRITE_ONLY = "solo añadir"

    fun explain(status: String): String = when (status) {
        GRANTED -> "AllThis puede leer tus calendarios del iPhone para enseñarlos aquí."
        DENIED -> "Has denegado el acceso a los calendarios. Para verlos aquí, abre Ajustes del iPhone › Privacidad y seguridad › Calendarios › AllThis y elige «Acceso total»."
        RESTRICTED -> "Este iPhone no deja a las apps usar los calendarios (restricción o control parental)."
        WRITE_ONLY -> "AllThis solo puede añadir eventos. Para verlos aquí, en Ajustes del iPhone › Privacidad y seguridad › Calendarios › AllThis elige «Acceso total»."
        else -> "AllThis te pedirá permiso para leer los calendarios del iPhone. Solo se leen: no se copian ni se cambian."
    }
}

/** Calendario de Apple (EventKit). Todo pasa en el propio iPhone; los callbacks llegan en el hilo principal. */
expect object AppleCalendar {
    fun status(): String
    /** Pide acceso total (iOS 17: `requestFullAccessToEvents`). (concedido, motivo si no). */
    fun requestAccess(onResult: (Boolean, String?) -> Unit)
    /** Eventos entre [from] y [to] (AAAA-MM-DD, ambos incluidos). Lista vacía y motivo si no se puede. */
    fun events(from: String, to: String, onResult: (List<AppleEvent>, String?) -> Unit)
    /** Añade una cita al calendario predeterminado. (identificador, motivo si falla). */
    fun add(draft: AppleDraft, onResult: (String?, String?) -> Unit)

    /**
     * Null si se puede pedir el permiso de calendarios; si no, por qué. Dentro de LiveContainer iOS mira el Info de la app que lo
     * aloja: si no declara el permiso, pedirlo cerraría la app (lo usa el calendario «AllThis» antes de pedirlo).
     */
    fun blocked(): String?

    // ── Calendario «AllThis» ([OwnCalendar]): solo toca ese calendario y los eventos que AllThis apuntó como suyos ──
    /**
     * Busca el calendario con [savedId]; si no está (identificador perdido por una sincronización completa de iCloud, otro iPhone
     * o una reinstalación), busca uno que se llame «AllThis» y se pueda cambiar; si tampoco, lo crea (en iCloud si lo hay; si no,
     * en el iPhone). Así no se crea un segundo calendario «AllThis».
     */
    fun ensureOwnCalendar(savedId: String): OwnCalReady
    /**
     * Lo que hay de verdad en el calendario [calendarId]: cuáles de [linked] siguen ahí y qué eventos con la marca de AllThis
     * ([OwnCalendar.tagUrl]) hay entre [from] y [to] (AAAA-MM-DD). Null si no se pudo leer.
     */
    fun ownState(calendarId: String, linked: Set<String>, from: String, to: String): OwnCalState?
    /** Crea o cambia los eventos de [ops] (con la marca de AllThis) y quita los de [OwnCalOps.removes], todo dentro del calendario [calendarId]. */
    fun writeOwn(calendarId: String, ops: OwnCalOps): OwnCalWrite
    /** Borra el calendario «AllThis» (con sus eventos): el de [calendarId] o, si ya no está, el que se llama «AllThis». */
    fun removeOwnCalendar(calendarId: String): OwnCalRemoved
}

object AppleMerge {
    /** Rango que se pide a EventKit para enseñar el mes elegido y los próximos 60 días de la agenda. */
    fun window(selected: LocalDate, today: LocalDate): Pair<LocalDate, LocalDate> {
        val first = LocalDate(selected.year, selected.month, 1)
        val a = minOf(Days.parse(Days.plus(first.toString(), -7))!!, today)
        val b = maxOf(Days.parse(Days.plus(first.toString(), 45))!!, Days.parse(Days.plus(today.toString(), 61))!!)
        return a to b
    }

    /**
     * Eventos de Apple que se enseñan: sin los que AllThis añadió (ya salen como cita propia) ni los que coinciden en título,
     * día y hora con una cita de AllThis. Así nada sale dos veces.
     */
    fun visible(apple: List<AppleEvent>, d: AppData): List<AppleEvent> {
        val mine = d.appleLinks.values.toSet() + d.ownCalLinks.values
        val own = d.calendar.map { Triple(TextNorm.normalize(it.title), it.date, it.time) }.toSet()
        val seen = mutableSetOf<String>()
        return apple.filter { e ->
            // Fuera lo del calendario «AllThis»: el apuntado y cualquier otro con ese nombre (uno viejo que se quedó en iCloud).
            e.id !in mine && (d.ownCalId.isBlank() || e.calendarId != d.ownCalId) && e.calendar != OwnCalendar.TITLE && Triple(TextNorm.normalize(e.title), e.date, e.time) !in own && seen.add(e.id + "|" + e.date + "|" + e.time)
        }
    }

    fun draft(c: CalendarEntry): AppleDraft = AppleDraft(c.title, c.date, c.time, c.endDate, c.endTime, c.place, c.note)
}

fun Store.setAppleCalendar(on: Boolean) = update { it.copy(appleCalendarOn = on).chose("calendario", on) }
fun Store.linkApple(entryId: String, appleId: String) = update { it.copy(appleLinks = it.appleLinks + (entryId to appleId)) }
