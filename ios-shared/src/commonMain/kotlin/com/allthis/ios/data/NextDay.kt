@file:OptIn(ExperimentalTime::class)

package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.math.roundToInt
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** Algo de la Agenda que todavía no ha llegado. [at] y [until] en ms: cuándo llega y cuándo deja de estar pendiente. */
internal data class NextEvent(
    val kind: CalKind,
    val id: String,
    val title: String,
    val date: LocalDate,
    val time: LocalTime?,
    val at: Long,
    val until: Long,
    val icon: String = "event",
    val pinned: Boolean = false,
    val birthday: Boolean = false,
)

/**
 * La cápsula principal de Inicio: lo pendiente del día más próximo que tenga algo en la Agenda (tareas y recordatorios con fecha, citas
 * y cuentas atrás), nunca de dos días a la vez. Solo mira los datos: lo que llega deja de salir aquí, pero sigue en la Agenda y con sus
 * avisos. Lo que no lleva hora dura todo su día. Todo se compara como instantes, así que los cambios de hora cuentan.
 */
internal object NextDay {
    private const val MINUTE = 60_000L
    internal const val YEAR = 365 * 86_400_000L

    fun of(d: AppData, now: Long, tz: TimeZone = TimeZone.currentSystemDefault()): List<NextEvent> {
        val local = Instant.fromEpochMilliseconds(now).toLocalDateTime(tz)
        fun dayStart(day: LocalDate) = day.atStartOfDayIn(tz).toEpochMilliseconds()
        fun pending(kind: CalKind, id: String, title: String, day: LocalDate, time: LocalTime?, icon: String = "event", pinned: Boolean = false, birthday: Boolean = false): NextEvent? {
            val at = if (time == null) dayStart(day) else LocalDateTime(day, time).toInstant(tz).toEpochMilliseconds()
            val until = if (time == null) dayStart(day.plus(1, DateTimeUnit.DAY)) else at
            return NextEvent(kind, id, title, day, time, at, until, icon, pinned, birthday).takeIf { until > now }
        }
        val tasks = d.tasks.filter { !it.done }.mapNotNull { t ->
            isoDate(t.due)?.let { pending(CalKind.TASK, t.id, t.title, it, HourMin.parse(t.time), pinned = t.pinned) }
        }
        val countdowns = d.events.mapNotNull { e ->
            val s = Countdowns.series(e) ?: return@mapNotNull null
            val n = Countdowns.index(e, local)
            // La de ahora o, si acaba de llegar, la siguiente de la serie.
            (if (s.repeating) listOf(n, n + 1) else listOf(0)).firstNotNullOfOrNull { k ->
                pending(CalKind.EVENT, e.id, e.title, s.date(k), s.time, e.icon, e.pinned, Birthdays.isBirthday(e))
            }
        }
        val entries = d.calendar.mapNotNull { c ->
            val time = HourMin.parse(c.time)
            AgendaCalendar.upcoming(c, local, 2).firstNotNullOfOrNull { pending(CalKind.ENTRY, c.id, c.title, it, time) }
        }
        val all = tasks + countdowns + entries
        val first = all.minOfOrNull { it.date } ?: return emptyList()
        // Por hora; lo que no lleva hora, al final. A igual hora, primero lo destacado.
        return all.filter { it.date == first }
            .sortedWith(compareBy<NextEvent>({ it.time == null }, { it.at }, { !it.pinned }, { it.title.lowercase() }, { it.id }))
    }

    /** Vacía a un año o más y llena al llegar. */
    fun progress(e: NextEvent, now: Long): Double = progress(e.at, now)

    /** La única regla del progreso temporal, para el Inicio, las cuentas atrás y las tareas: lo que falta hasta [at] sobre 365 días. */
    fun progress(at: Long, now: Long): Double = (1.0 - (at - now).toDouble() / YEAR).coerceIn(0.0, 1.0)

    /** Como [progress], para dibujar: nunca llena antes de llegar. */
    fun fill(at: Long, now: Long): Float = if (at <= now) 1f else progress(at, now).toFloat().coerceAtMost(0.999f)

    /** «98,1 %». Sin llegar a 100 antes de tiempo. */
    fun percent(progress: Double): String {
        val tenths = if (progress >= 1.0) 1000 else (progress * 1000).roundToInt().coerceIn(0, 999)
        return "${tenths / 10}${if (tenths % 10 == 0) "" else ",${tenths % 10}"} %"
    }

    private fun days(e: NextEvent, now: Long, tz: TimeZone) = Instant.fromEpochMilliseconds(now).toLocalDateTime(tz).date.daysUntil(e.date)

    /** Minutos que faltan, hacia arriba: con 30 segundos por delante aún falta 1 min. */
    private fun minutes(e: NextEvent, now: Long): Long = ((e.at - now) + MINUTE - 1) / MINUTE

    /** Lo que falta: «120 días», «3 d 4 h», «5 h 20 min», «12 min»; sin hora, «Hoy», «Mañana» o los días. */
    fun remaining(e: NextEvent, now: Long, tz: TimeZone = TimeZone.currentSystemDefault()): String {
        val days = days(e, now, tz)
        if (e.time == null) return when (days) { 0 -> "Hoy"; 1 -> "Mañana"; else -> "$days días" }
        val m = minutes(e, now)
        return when {
            m < 60 -> "$m min"
            m < 1440 -> "${m / 60} h" + (if (m % 60 > 0) " ${m % 60} min" else "")
            m < 7 * 1440 -> "${m / 1440} d" + (if (m % 1440 / 60 > 0) " ${m % 1440 / 60} h" else "")
            else -> "$days días"
        }
    }

    /** El número grande y lo que va debajo, cuando hay una sola cosa. */
    fun big(e: NextEvent, now: Long, tz: TimeZone = TimeZone.currentSystemDefault()): Pair<String, String> {
        val days = days(e, now, tz)
        val m = minutes(e, now)
        return when {
            e.time != null && m < 60 -> "$m" to "min"
            e.time != null && m < 1440 -> "${m / 60} h" to (if (m % 60 > 0) "${m % 60} min" else "")
            days == 0 -> "Hoy" to ""
            else -> "$days" to if (days == 1) "día" else "días"
        }
    }

    /** «Hoy · 18:00», «22 dic 2026». */
    fun whenText(e: NextEvent, now: Long, tz: TimeZone = TimeZone.currentSystemDefault()): String {
        val day = when (days(e, now, tz)) { 0 -> "Hoy"; 1 -> "Mañana"; else -> Format.date(e.date.toString()) }
        return listOfNotNull(day, e.time?.let(HourMin::text)).joinToString(" · ")
    }

    /** «6 días · 16 dic 2026»; «Hoy» una sola vez si no lleva hora. */
    fun detail(e: NextEvent, now: Long, tz: TimeZone = TimeZone.currentSystemDefault()): String =
        listOf(remaining(e, now, tz), whenText(e, now, tz)).distinct().joinToString(" · ")

    /** Cuánto esperar para volver a mirar: al cambiar de minuto o justo cuando algo llega. Solo con la app a la vista. */
    fun nextLook(shown: List<NextEvent>, now: Long): Long =
        (listOf(now - now % MINUTE + MINUTE) + shown.map { it.until }.filter { it > now }).min() - now
}
