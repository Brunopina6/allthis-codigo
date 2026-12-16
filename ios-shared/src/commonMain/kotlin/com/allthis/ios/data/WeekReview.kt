package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.plus

// Repaso semanal del domingo (9-dic): lo hecho, lo que queda colgando y lo que llega la semana que viene. Reglas en el propio
// iPhone, sin IA ni red. Nunca entra nada de salud ni de las secciones protegidas (la pantalla recibe los datos ya filtrados).

/** Algo que llega la semana que viene. */
data class WeekLine(val date: LocalDate, val text: String)

data class WeekReviewData(
    /** Lunes y domingo de esta semana. */
    val from: LocalDate,
    val to: LocalDate,
    val doneTasks: List<TaskItem>,
    val routinesDone: Int,
    val routinesDue: Int,
    /**
     * Gasto neto de esta semana (de lunes a hoy) y lo que se solía llevar los mismos días (de lunes al mismo día de la semana) en
     * las 8 semanas anteriores; null si no hay semanas enteras de antes. Con el repaso del domingo, [days] es 7: semanas enteras.
     */
    val spentCents: Long,
    val avgWeekCents: Long?,
    val overdue: List<TaskItem>,
    val undated: List<TaskItem>,
    val next: List<WeekLine>,
    /** Días de esta semana que entran en [spentCents] (1 = solo el lunes; 7 = la semana entera). */
    val days: Int = 7,
) {
    val isEmpty: Boolean get() = doneTasks.isEmpty() && routinesDue == 0 && spentCents == 0L && overdue.isEmpty() && undated.isEmpty() && next.isEmpty()
}

internal object WeekReview {
    const val AVG_WEEKS = 8
    /** El aviso: «allthis.week.<domingo>». */
    const val ID = "week."

    fun build(d: AppData, today: LocalDate, dayOf: (Long) -> String = Format::dayOf): WeekReviewData {
        val from = AgendaCalendar.weekStart(today)
        val to = from.plus(6, DateTimeUnit.DAY)
        val fromIso = from.toString()
        val todayIso = today.toString()
        val records = d.records.filterNot { it.kind in DailySummary.sensitive }
        val done = d.tasks.filter { it.done && it.doneAt != null && dayOf(it.doneAt) in fromIso..todayIso }.sortedByDescending { it.doneAt }
        // Rutinas: los días de esta semana (hasta hoy) en que tocaban y cuántos se hicieron.
        var due = 0
        var ok = 0
        records.filter { it.kind == "routine" && !it.done }.forEach { r ->
            var day = from
            while (day <= today) {
                if (RoutineDays.isDue(r, day)) { due++; if (day.toString() in r.history) ok++ }
                day = day.plus(1, DateTimeUnit.DAY)
            }
        }
        val spent = FinMath.totals(d.movements, from, today).netExpenses
        // Si se abre entre semana, se compara con los mismos días de las semanas anteriores (no con semanas enteras).
        val days = (today.toEpochDays() - from.toEpochDays()).toInt().coerceIn(0, 6) + 1
        val avg = average(d.movements, from, days)
        val overdue = d.tasks.filter { !it.done && it.due != null && it.due < todayIso }.sortedWith(Tasks.order)
        val undated = d.tasks.filter { !it.done && it.due == null }.sortedBy { it.createdAt }
        return WeekReviewData(from, to, done, ok, due, spent, avg, overdue, undated, next(d.copy(records = records), today), days)
    }

    /**
     * Media de gasto de las [AVG_WEEKS] semanas anteriores a [weekStart], de su lunes a su día número [days] (7 = semana entera).
     * Solo cuentan las semanas que empiezan el día del primer movimiento o después: la semana en la que se empezó a apuntar está
     * a medias (quizá solo con un día) y bajaría la media.
     */
    fun average(ms: List<Movement>, weekStart: LocalDate, days: Int = 7): Long? {
        val first = ms.filter { MoveKind.counts(it) }.mapNotNull { Days.parse(it.date) }.minOrNull() ?: return null
        var total = 0L
        var weeks = 0
        for (k in 1..AVG_WEEKS) {
            val a = weekStart.plus(-7 * k, DateTimeUnit.DAY)
            if (a < first) break
            val b = a.plus(days.coerceIn(1, 7) - 1, DateTimeUnit.DAY)
            total += FinMath.totals(ms, a, b).netExpenses
            weeks++
        }
        return if (weeks == 0) null else FinMath.roundHalfUp(total, weeks.toLong())
    }

    /** Lunes a domingo de la semana que viene: citas, cuentas atrás, tareas, ITV y demás, garantías, documentos y cobros. */
    fun next(d: AppData, today: LocalDate): List<WeekLine> {
        val a = AgendaCalendar.weekStart(today).plus(7, DateTimeUnit.DAY)
        val b = a.plus(6, DateTimeUnit.DAY)
        fun inRange(iso: String?) = Days.parse(iso)?.takeIf { it in a..b }
        val out = mutableListOf<WeekLine>()
        AgendaCalendar.items(d.copy(tasks = emptyList(), records = emptyList()), a, b)
            .filter { it.kind == CalKind.EVENT || it.kind == CalKind.ENTRY }.distinctBy { Triple(it.kind, it.refId, it.date) }
            .forEach { i -> out += WeekLine(i.date, (i.time?.let { "$it · " } ?: "") + (if (i.kind == CalKind.EVENT) "«${i.title}»" else i.title)) }
        d.tasks.filter { !it.done }.forEach { t -> inRange(t.due)?.let { out += WeekLine(it, (t.time?.let { h -> "$h · " } ?: "") + "Tarea: ${t.title}") } }
        d.records.filter { it.kind == "vehicle" && !it.done && !GarageMore.archived(it) }.forEach { v ->
            GarageCalc.dueDates(v, d.maintenance).forEach { item -> inRange(item.date)?.let { out += WeekLine(it, "${item.what} de ${v.title}") } }
        }
        d.records.filter { it.kind == "order" && it.status != Orders.RETURNED && it.status != Orders.CANCELLED }.forEach { r ->
            inRange(r.endDate)?.let { out += WeekLine(it, "Acaba la garantía de ${r.title}") }
        }
        d.docs.forEach { doc -> inRange(doc.expires)?.let { out += WeekLine(it, "Caduca «${doc.title}»") } }
        d.records.filter { it.kind == "subscription" && SubMath.counts(it) }.forEach { r ->
            Subs.next(r, a)?.takeIf { it <= b }?.let { out += WeekLine(it, "Cobro de ${r.title}" + (r.amountCents?.let { c -> " (${Format.money(c)})" } ?: "")) }
        }
        return out.sortedWith(compareBy({ it.date }, { it.text }))
    }

    /** «Has gastado 85,00 € esta semana; tu media es de 120,00 €.» */
    fun spendingLine(r: WeekReviewData): String? {
        if (r.spentCents == 0L && r.avgWeekCents == null) return null
        val spent = "Has gastado ${Format.money(r.spentCents)} esta semana"
        val avg = r.avgWeekCents ?: return "$spent."
        val diff = FinMath.change(avg, r.spentCents)
        val usual = if (r.days >= 7) "tu media es de ${Format.money(avg)}" else "a estas alturas sueles llevar ${Format.money(avg)}"
        return "$spent; $usual" + when {
            diff == null -> "."
            diff >= 10 -> " (un $diff % más)."
            diff <= -10 -> " (un ${-diff} % menos)."
            else -> " (más o menos lo mismo)."
        }
    }

    /** Próximo domingo a la hora elegida (hoy si es domingo y aún no ha pasado). */
    fun nextAt(d: AppData, now: LocalDateTime): LocalDateTime {
        val time = LocalTime(d.weekReviewHour.coerceIn(0, 23), d.weekReviewMinute.coerceIn(0, 59))
        val add = (DayOfWeek.SUNDAY.ordinal - now.date.dayOfWeek.ordinal + 7) % 7
        val sunday = now.date.plus(add, DateTimeUnit.DAY)
        val at = LocalDateTime(sunday, time)
        return if (at > now) at else LocalDateTime(sunday.plus(7, DateTimeUnit.DAY), time)
    }

    /** El aviso del domingo (uno solo: iOS guarda como mucho 64). El texto no dice nada de los datos (se ve con el iPhone bloqueado). */
    fun reminder(d: AppData, now: LocalDateTime): PlannedReminder? {
        if (!d.weekReviewOn) return null
        val at = nextAt(d, now)
        return PlannedReminder("${ReminderPlan.PREFIX}$ID${at.date}", "Tu semana", "Mira lo que has hecho y lo que llega la semana que viene.", at)
    }

    /** Enlace que abre el repaso al tocar el aviso. */
    const val LINK = "allthis://abrir?seccion=agenda.week"
    const val TARGET = "agenda.week"
}

fun Store.setWeekReview(on: Boolean) = update { it.copy(weekReviewOn = on) }

/**
 * Enciende el repaso pidiendo antes el permiso de avisos (como el resumen diario): sin él, iOS rechazaría el aviso del domingo sin
 * decir nada. Si no lo da, se queda apagado y [onResult] recibe por qué; null si se ha encendido.
 */
internal fun Store.enableWeekReview(onResult: (String?) -> Unit) = askNotify { ok ->
    if (ok) { setWeekReview(true); onResult(null) }
    else onResult("El iPhone no deja avisar a AllThis, así que el repaso del domingo no se enciende. Actívalo en Ajustes del iPhone › Notificaciones › AllThis. Puedes abrir el repaso aquí cuando quieras.")
}
fun Store.setWeekReviewTime(hour: Int, minute: Int) = update { it.copy(weekReviewHour = hour.coerceIn(0, 23), weekReviewMinute = minute.coerceIn(0, 59)) }

/**
 * Lleva una tarea a otro día (o a «algún día» con null). En una tarea que se repite solo se mueve esta vez: la serie sigue contando
 * desde su ancla y, al completarla, vuelve a su día («Sacar el contenedor» de los jueves pasa al lunes y la siguiente es jueves).
 */
fun Store.moveTask(id: String, due: String?) {
    val t = data.value.tasks.firstOrNull { it.id == id } ?: return
    if (due != null && Repeat.isOn(t.repeat)) {
        val anchor = t.anchor ?: t.due
        update { d -> d.copy(tasks = d.tasks.map { if (it.id == id) it.copy(due = due, anchor = anchor, snoozeUntil = null, snoozeCount = 0) else it }) }
        return
    }
    saveTask(if (due == null) t.copy(due = null, time = null, repeat = Repeat.NONE) else t.copy(due = due))
}

/** Vuelve a poner una tarea borrada con «Deshacer» (tal cual estaba). */
fun Store.restoreTask(t: TaskItem) = update { d -> if (d.tasks.any { it.id == t.id }) d else d.copy(tasks = d.tasks + t) }
