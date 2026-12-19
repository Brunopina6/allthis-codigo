package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.plus

/** Alarma antes de cada turno: la persona elige cuánto antes. Un día libre, de vacaciones o de baja no suena aunque tenga un turno; un
 * festivo sí, porque con un turno apuntado es que se trabaja. */
object ShiftAlarms {
    const val DAYS = 14
    val choices = listOf(null, 15, 30, 45, 60, 90, 120, 180)
    fun label(m: Int?): String = when { m == null -> "Sin alarma"; m < 60 -> "$m min antes"; m % 60 == 0 -> "${m / 60} h antes"; else -> "${m / 60} h ${m % 60} min antes" }

    /** Los próximos 14 días. [dry]: el último, si después quedan más turnos (para pedir que se abra AllThis). */
    fun reminders(d: AppData, now: LocalDateTime, dry: (LocalDateTime) -> Unit = {}): List<PlannedReminder> {
        val out = ArrayList<PlannedReminder>()
        val until = now.date.plus(DAYS, DateTimeUnit.DAY)
        for (job in d.jobs) {
            val before = job.alarmMinutes?.takeIf { it > 0 && job.active } ?: continue
            val mine = d.workShifts.filter { it.jobId == job.id }
            val free = mine.filter { it.kind != WorkCalc.WORK && it.kind != "Festivo" }.flatMap(Rota::days).toSet()
            val next = mine.filter { it.kind == WorkCalc.WORK && it.start != null && it.minutes == null }.mapNotNull { s ->
                val day = Days.parse(s.date)?.takeIf { it !in free } ?: return@mapNotNull null
                val at = HourMin.plusMinutes(LocalDateTime(day, LocalTime(s.start!! / 60 % 24, s.start % 60)), -before)
                if (at > now) Triple(at, day, s) else null
            }.sortedBy { it.first }.distinctBy { it.first }
            val soon = next.filter { it.second <= until }
            soon.forEach { (at, _, s) ->
                out += PlannedReminder("${ReminderPlan.PREFIX}shift.${s.id}", "Turno a las ${WorkCalc.clock(s.start!!)}",
                    listOfNotNull(job.name, s.end?.let { "hasta las ${WorkCalc.clock(it)}" }).joinToString(" · "), at, urgent = true)
            }
            if (next.size > soon.size) soon.lastOrNull()?.let { dry(it.first) }
        }
        return out
    }
}
