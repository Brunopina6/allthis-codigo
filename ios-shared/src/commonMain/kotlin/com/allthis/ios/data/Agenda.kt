package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.monthsUntil
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.yearsUntil
import kotlin.time.Duration.Companion.minutes
import kotlin.time.ExperimentalTime

// Agenda del iPhone (tareas, cuentas atrás, calendario y avisos): lógica pura, probada en el ordenador.
// Mismas reglas que Android (core-common/time/Recurrence.kt y core-organize): la ocurrencia n se calcula
// siempre desde el ancla (31-ene mensual → 28/29-feb → 31-mar; 29-feb anual → 28-feb en años no bisiestos).

/** Repeticiones; las claves son las de Android (`recurrenceType`). */
internal object Repeat {
    const val NONE = "NONE"
    const val DAILY = "DAILY"
    const val WEEKLY = "WEEKLY"
    const val MONTHLY = "MONTHLY"
    const val YEARLY = "YEARLY"
    const val DAYS = "CUSTOM_DAYS"
    val all = listOf(NONE, DAILY, WEEKLY, MONTHLY, YEARLY, DAYS)

    fun isOn(type: String) = type != NONE && type in all

    fun name(type: String) = when (type) {
        DAILY -> "Diaria"
        WEEKLY -> "Semanal"
        MONTHLY -> "Mensual"
        YEARLY -> "Anual"
        DAYS -> "Cada N días"
        else -> "No se repite"
    }

    fun label(type: String, every: Int): String {
        val n = every.coerceAtLeast(1)
        return when (type) {
            DAILY -> if (n == 1) "Cada día" else "Cada $n días"
            WEEKLY -> if (n == 1) "Cada semana" else "Cada $n semanas"
            MONTHLY -> if (n == 1) "Cada mes" else "Cada $n meses"
            YEARLY -> if (n == 1) "Cada año" else "Cada $n años"
            DAYS -> "Cada $n días"
            else -> "Una sola vez"
        }
    }

    /** Ocurrencia [n] contada desde el ancla; los días que no existen pasan al último día del mes. */
    fun nth(anchor: LocalDate, type: String, every: Int, n: Int): LocalDate {
        val k = n * every.coerceAtLeast(1)
        return when (type) {
            DAILY, DAYS -> anchor.plus(k, DateTimeUnit.DAY)
            WEEKLY -> anchor.plus(k * 7, DateTimeUnit.DAY)
            MONTHLY -> anchor.plus(k, DateTimeUnit.MONTH)
            YEARLY -> anchor.plus(k, DateTimeUnit.YEAR)
            else -> anchor
        }
    }

    /** Primer índice n ≥ [from] cuya fecha es ≥ [day]. */
    fun firstOnOrAfter(anchor: LocalDate, type: String, every: Int, day: LocalDate, from: Int = 0): Int {
        if (!isOn(type)) return from
        val e = every.coerceAtLeast(1)
        val guess = when (type) {
            DAILY, DAYS -> anchor.daysUntil(day) / e
            WEEKLY -> anchor.daysUntil(day) / (7 * e)
            MONTHLY -> anchor.monthsUntil(day) / e
            YEARLY -> anchor.yearsUntil(day) / e
            else -> 0
        }
        var n = maxOf(from, guess - 1)
        var guard = 0
        while (nth(anchor, type, e, n) < day && guard++ < 100_000) n++
        return n
    }
}

/** Horas «HH:MM». */
internal object HourMin {
    fun parse(s: String?): LocalTime? {
        val p = s?.trim()?.split(':') ?: return null
        if (p.size != 2) return null
        val h = p[0].toIntOrNull() ?: return null
        val m = p[1].toIntOrNull() ?: return null
        return if (h in 0..23 && m in 0..59) LocalTime(h, m) else null
    }
    fun text(t: LocalTime) = "${t.hour.toString().padStart(2, '0')}:${t.minute.toString().padStart(2, '0')}"
    fun ofMinutes(m: Int) = text(LocalTime((m / 60).mod(24), m.mod(60)))
    /** «2026-12-08T09:30» (para guardar). */
    fun iso(t: LocalDateTime) = "${t.date}T${text(t.time)}"
    fun parseIso(s: String?): LocalDateTime? = s?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }
    /** Suma minutos de reloj (el iPhone interpreta el aviso en hora local). */
    @OptIn(ExperimentalTime::class)
    fun plusMinutes(t: LocalDateTime, minutes: Int): LocalDateTime =
        (t.toInstant(TimeZone.UTC) + minutes.minutes).toLocalDateTime(TimeZone.UTC)
}

internal fun isoDate(s: String?): LocalDate? = s?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

/** Horas de descanso: no se avisa entre [from] y [to] (minutos del día; pueden cruzar la medianoche). */
internal object Quiet {
    fun contains(t: LocalTime, from: Int, to: Int): Boolean {
        val m = t.hour * 60 + t.minute
        return when {
            from == to -> false
            from < to -> m in from until to
            else -> m >= from || m < to
        }
    }

    /** El aviso que cae dentro del descanso pasa al final del descanso. */
    fun shift(at: LocalDateTime, from: Int, to: Int): LocalDateTime {
        if (!contains(at.time, from, to)) return at
        val m = at.hour * 60 + at.minute
        val day = if (from > to && m >= from) at.date.plus(1, DateTimeUnit.DAY) else at.date
        return LocalDateTime(day, LocalTime((to / 60).mod(24), to.mod(60)))
    }

    fun label(from: Int, to: Int) = "De ${HourMin.ofMinutes(from)} a ${HourMin.ofMinutes(to)}"
}

/**
 * Serie de fechas (una sola o repetida) con hora opcional y fin opcional. La usan las cuentas atrás y las citas.
 */
internal class Series(val anchor: LocalDate, val repeat: String, val every: Int, val time: LocalTime?, val until: LocalDate? = null) {
    val repeating get() = Repeat.isOn(repeat)

    fun date(n: Int): LocalDate = Repeat.nth(anchor, repeat, every, n)
    fun at(n: Int): LocalDateTime = LocalDateTime(date(n), time ?: LocalTime(0, 0))

    /** ¿Ya pasó la ocurrencia [n]? Sin hora dura todo el día. */
    fun passed(n: Int, now: LocalDateTime): Boolean = if (time == null) date(n) < now.date else at(n) < now

    /** Índice de la ocurrencia actual (la primera que no ha pasado), o null si la serie terminó. */
    fun index(now: LocalDateTime): Int? {
        if (!repeating) return if (passed(0, now)) null else 0
        var n = Repeat.firstOnOrAfter(anchor, repeat, every, now.date)
        if (passed(n, now)) n = Repeat.firstOnOrAfter(anchor, repeat, every, now.date.plus(1, DateTimeUnit.DAY), n + 1)
        return n.takeIf { until == null || date(it) <= until }
    }

    /** Fechas de la serie entre [from] y [to] (incluidos), como mucho [limit]. */
    fun between(from: LocalDate, to: LocalDate, limit: Int = 400): List<Pair<Int, LocalDate>> {
        if (!repeating) return if (anchor in from..to) listOf(0 to anchor) else emptyList()
        val out = mutableListOf<Pair<Int, LocalDate>>()
        var n = Repeat.firstOnOrAfter(anchor, repeat, every, maxOf(from, anchor))
        while (out.size < limit) {
            val d = date(n)
            if (d > to || (until != null && d > until)) break
            out += n to d
            n++
        }
        return out
    }
}

/** Avisos de cuentas atrás y citas: «0» en el momento, «1d», «2d», «1w», «1m», «30min», «2h»… */
internal object Alerts {
    val presets = listOf("0", "1d", "2d", "1w", "1m")
    /** Los avisos de siempre (antes de poder elegirlos): el día antes y el mismo día. */
    val legacy = listOf("1d", "0")
    /** «1d», y con hora fija del día del aviso «1d@09:00» (como `timeOfDayMinutes` de Android: «1 día antes a las 09:00»). */
    private val re = Regex("^(\\d{1,4})(min|h|d|w|m)?(?:@(\\d{2}):(\\d{2}))?$")

    fun parse(code: String): Pair<Int, String>? {
        val m = re.matchEntire(code.trim()) ?: return null
        val n = m.groupValues[1].toInt()
        val u = m.groupValues[2].ifEmpty { "d" }
        return if (n == 0) 0 to "d" else n to u
    }

    /** Hora fija del aviso («1d@09:00» → 09:00); solo en avisos de días, semanas o meses antes. */
    fun timeOf(code: String): LocalTime? {
        val m = re.matchEntire(code.trim()) ?: return null
        val (n, u) = parse(code) ?: return null
        if (n == 0 || u == "min" || u == "h" || m.groupValues[3].isEmpty()) return null
        return HourMin.parse("${m.groupValues[3]}:${m.groupValues[4]}")
    }

    /** Antelación sin la hora fija (para comparar avisos). */
    fun base(code: String) = code.trim().substringBefore('@')

    /** El mismo aviso con hora fija; [t] null = a la hora del acontecimiento. En minutos, horas o «en el momento» no hay hora fija. */
    fun withTime(code: String, t: LocalTime?): String {
        val b = base(code)
        val (n, u) = parse(b) ?: return code
        return if (t == null || n == 0 || u == "min" || u == "h") b else "$b@${HourMin.text(t)}"
    }

    /** Minutos de antelación aproximados (para ordenar los avisos). */
    fun order(code: String): Int = parse(code)?.let { (n, u) -> n * when (u) { "min" -> 1; "h" -> 60; "w" -> 7 * 1440; "m" -> 30 * 1440; else -> 1440 } } ?: 0

    /**
     * ¿Es urgente? Los avisos que en Android eran «Alarma sonora» ([CountdownEvent.alarmAlerts]). iOS no deja a una app normal
     * sonar con el teléfono en silencio ni a pantalla completa: se envían con el nivel «urgente» de iOS (time-sensitive), que no
     * espera al resumen programado y se enseña durante una concentración que permita los avisos urgentes. Desde el 10-dic, con
     * «Alarmas de verdad» (AlarmKit, iOS 26+) además suenan como alarma ([AlarmPlan]).
     */
    fun urgent(e: CountdownEvent, code: String): Boolean = e.alarmAlerts.any { base(it) == base(code) }

    fun days(n: Int) = if (n == 0) "0" else "${n}d"

    fun label(code: String): String {
        val (n, u) = parse(code) ?: return code
        if (n == 0) return "En el momento"
        val word = when (u) {
            "min" -> if (n == 1) "minuto" else "minutos"
            "h" -> if (n == 1) "hora" else "horas"
            "w" -> if (n == 1) "semana" else "semanas"
            "m" -> if (n == 1) "mes" else "meses"
            else -> if (n == 1) "día" else "días"
        }
        return "$n $word antes" + timeOf(code)?.let { " a las ${HourMin.text(it)}" }.orEmpty()
    }

    /** Momento del aviso. Sin hora del acontecimiento, los avisos por días van a [hour]; con hora fija («1d@09:00»), a esa hora. */
    fun at(day: LocalDate, time: LocalTime?, code: String, hour: Int): LocalDateTime? {
        val (n, u) = parse(code) ?: return null
        val base = LocalDateTime(day, time ?: LocalTime(hour.coerceIn(0, 23), 0))
        val t = timeOf(code) ?: base.time
        return when (u) {
            "min" -> HourMin.plusMinutes(base, -n)
            "h" -> HourMin.plusMinutes(base, -n * 60)
            "w" -> LocalDateTime(day.minus(n * 7, DateTimeUnit.DAY), t)
            "m" -> LocalDateTime(day.minus(n, DateTimeUnit.MONTH), t)
            else -> LocalDateTime(day.minus(n, DateTimeUnit.DAY), t)
        }
    }

    fun body(code: String, time: LocalTime?): String {
        val (n, u) = parse(code) ?: return ""
        val at = time?.let { " a las ${HourMin.text(it)}" }.orEmpty()
        return when {
            n == 0 -> if (time == null) "Es hoy" else "Es ahora (${HourMin.text(time)})"
            u == "min" -> "Empieza en $n min"
            u == "h" -> "Empieza en $n h"
            u == "d" && n == 1 -> "Es mañana$at"
            u == "d" -> "Faltan $n días"
            u == "w" -> if (n == 1) "Falta 1 semana" else "Faltan $n semanas"
            else -> if (n == 1) "Falta 1 mes" else "Faltan $n meses"
        }
    }
}

/** Cuentas atrás: ciclo actual, progreso de la cápsula y textos. */
internal object Countdowns {
    fun series(e: CountdownEvent): Series? = isoDate(e.date)?.let { Series(it, e.repeat, e.every, HourMin.parse(e.time)) }

    /** Ciclo actual (la ocurrencia que aún no ha pasado). En las de una sola vez es siempre 0. */
    fun index(e: CountdownEvent, now: LocalDateTime): Int = series(e)?.let { s -> if (s.repeating) s.index(now) ?: 0 else 0 } ?: 0

    /** Fecha de la ocurrencia actual (o la única, aunque haya pasado). */
    fun next(e: CountdownEvent, now: LocalDateTime): LocalDate? = series(e)?.date(index(e, now))

    fun isPast(e: CountdownEvent, now: LocalDateTime): Boolean = series(e)?.let { !it.repeating && it.passed(0, now) } ?: false

    /** Inicio del ciclo: en el primero, el día en que se creó; después, la ocurrencia anterior. */
    fun cycleStart(e: CountdownEvent, now: LocalDateTime): LocalDate? {
        val s = series(e) ?: return null
        val n = index(e, now)
        return if (n > 0) s.date(n - 1) else isoDate(e.start) ?: s.anchor
    }

    /**
     * Cápsula: la misma regla que la principal del Inicio ([NextDay.progress]), vacía a 365 días o más y llena al llegar. Los
     * cumpleaños conservan la suya (encargo del 15-dic): se llenan desde la ocurrencia anterior o, en el primero, desde su inicio.
     */
    @OptIn(ExperimentalTime::class)
    fun progress(e: CountdownEvent, now: LocalDateTime, tz: TimeZone = TimeZone.currentSystemDefault()): Float {
        val s = series(e) ?: return 0f
        if (!Birthdays.isBirthday(e)) return NextDay.fill(s.at(index(e, now)).toInstant(tz).toEpochMilliseconds(), now.toInstant(tz).toEpochMilliseconds())
        val target = next(e, now) ?: return 0f
        val start = cycleStart(e, now) ?: return 0f
        val total = start.daysUntil(target)
        val left = now.date.daysUntil(target)
        return if (left <= 0) 1f else if (total <= 0) 0f else (1f - left.toFloat() / total).coerceIn(0f, 0.999f)
    }

    /** Minutos que faltan a la ocurrencia actual teniendo en cuenta el cambio de horario de [tz]. */
    @OptIn(ExperimentalTime::class)
    fun minutesLeft(e: CountdownEvent, now: LocalDateTime, tz: TimeZone): Long? {
        val s = series(e) ?: return null
        val at = s.at(index(e, now))
        return (at.toInstant(tz) - now.toInstant(tz)).inWholeMinutes
    }

    /**
     * Lo que falta con segundos («3 d 04:05:06» o «04:05:06»), para «Mostrar segundos en las cuentas atrás».
     * Null si ya pasó. Sin hora, cuenta hasta las 00:00 del día.
     */
    @OptIn(ExperimentalTime::class)
    fun clockText(e: CountdownEvent, now: LocalDateTime, tz: TimeZone = TimeZone.currentSystemDefault()): String? {
        if (isPast(e, now)) return null
        val s = series(e) ?: return null
        val secs = (s.at(index(e, now)).toInstant(tz) - now.toInstant(tz)).inWholeSeconds
        if (secs < 0) return null
        fun two(n: Long) = n.toString().padStart(2, '0')
        val d = secs / 86_400
        return (if (d > 0) "$d d " else "") + "${two(secs % 86_400 / 3600)}:${two(secs % 3600 / 60)}:${two(secs % 60)}"
    }

    fun remainingText(e: CountdownEvent, now: LocalDateTime, tz: TimeZone = TimeZone.currentSystemDefault()): String {
        val target = next(e, now) ?: return ""
        val days = now.date.daysUntil(target)
        if (isPast(e, now)) return when (days) { 0 -> "Hoy (ya pasó)"; -1 -> "Fue ayer"; else -> "Hace ${-days} días" }
        val time = HourMin.parse(e.time)
        if (time != null && days <= 1) {
            val m = minutesLeft(e, now, tz) ?: 0
            if (m < 1) return "Ahora"
            if (m < 24 * 60) return if (m < 60) "En $m min" else "En ${m / 60} h ${(m % 60).toString().padStart(2, '0')} min"
        }
        return when (days) { 0 -> "Hoy"; 1 -> "Mañana"; else -> "$days días" }
    }

    fun whenText(e: CountdownEvent, now: LocalDateTime): String {
        val d = next(e, now) ?: return e.date
        return listOfNotNull(Format.date(d.toString()), e.time, if (Repeat.isOn(e.repeat)) Repeat.label(e.repeat, e.every) else null).joinToString(" · ")
    }

    /** «Próximos» de Android: lo que no ha pasado y llega en los próximos [days] días. */
    fun within(e: CountdownEvent, now: LocalDateTime, days: Int = 30): Boolean {
        if (isPast(e, now)) return false
        val d = next(e, now) ?: return false
        return now.date.daysUntil(d) in 0..days
    }

    /** Días, horas y minutos que faltan (como las casillas del detalle de Android); null si ya pasó. Sin hora, hasta las 00:00. */
    @OptIn(ExperimentalTime::class)
    fun parts(e: CountdownEvent, now: LocalDateTime, tz: TimeZone = TimeZone.currentSystemDefault()): Triple<Long, Long, Long>? {
        if (isPast(e, now)) return null
        val m = minutesLeft(e, now, tz)?.takeIf { it >= 0 } ?: return null
        return Triple(m / 1440, m % 1440 / 60, m % 60)
    }

    /** Fase de la cápsula, con los mismos nombres y tramos que la leyenda de Android (`CapsuleStage`). */
    fun stage(progress: Float): String = when {
        progress >= 1f -> "¡Hoy!"
        progress > 0.75f -> "Muy cerca"
        progress > 0.50f -> "Cerca"
        progress > 0.25f -> "En camino"
        else -> "Lejos"
    }

    /** Porcentaje sin llegar a 100 antes de tiempo (como `CountdownMath.percent`). */
    fun percent(progress: Float): Int = if (progress >= 1f) 100 else (progress * 100).toInt().coerceIn(0, 99)

    /**
     * Ciclos ya cerrados de una cuenta atrás que se repite (el «Historial de ciclos» de Android), del más reciente al más antiguo,
     * como mucho [limit]: los guardados ([CountdownEvent.cycles]) y, después del último guardado y de la marca de agua
     * ([CountdownEvent.cyclesFrom]), las ocurrencias de la regla actual anteriores a la de ahora desde el día en que se creó.
     */
    fun pastCycles(e: CountdownEvent, now: LocalDateTime, limit: Int = 10): List<LocalDate> = cycleHistory(e, now, limit).map { it.first }

    /** Como [pastCycles], con el motivo de cierre de los guardados ([CycleReason]; los calculados, «AUTO»). */
    fun cycleHistory(e: CountdownEvent, now: LocalDateTime, limit: Int = 10): List<Pair<LocalDate, String>> {
        val saved = e.cycles.mapNotNull { c -> isoDate(c.date)?.let { it to c.reason } }
        val have = saved.map { it.first }.toSet()
        val computed = computedCycles(e, now, limit).filter { it !in have }.map { it to CycleReason.AUTO }
        return (saved + computed).sortedByDescending { it.first }.take(limit)
    }

    /** Ocurrencias ya pasadas de la regla actual que cuentan como ciclos (después del último guardado y de la marca de agua). */
    private fun computedCycles(e: CountdownEvent, now: LocalDateTime, limit: Int): List<LocalDate> {
        val s = series(e)?.takeIf { it.repeating } ?: return emptyList()
        val created = isoDate(e.start) ?: s.anchor
        val floor = listOfNotNull(e.cycles.mapNotNull { isoDate(it.date) }.maxOrNull(), isoDate(e.cyclesFrom)).maxOrNull()
        val out = mutableListOf<LocalDate>()
        var n = index(e, now) - 1
        while (n >= 0 && out.size < limit) {
            val d = s.date(n)
            if (d < created || (floor != null && d <= floor)) break
            out += d
            n--
        }
        return out
    }

    /** Máximo de ciclos que se guardan al congelar (Android los guarda todos; aquí, los de los últimos años de sobra). */
    internal const val FREEZE_MAX = 400

    /**
     * Congela el historial antes de cambiar la regla (fecha, hora, repetición o intervalo) o de quitar la repetición: guarda como ciclos
     * los calculados hasta ahora y pone la marca de agua en hoy, para que la regla nueva no invente ciclos pasados (hueco 22, 10-dic).
     */
    fun freeze(e: CountdownEvent, now: LocalDateTime): CountdownEvent {
        val add = computedCycles(e, now, FREEZE_MAX).map { CycleLog(it.toString(), reason = CycleReason.AUTO) }
        val cycles = (e.cycles + add).distinctBy { it.date }.sortedBy { it.date }
        return e.copy(cycles = cycles, cyclesFrom = now.date.toString())
    }

    /** Coletilla del motivo en el historial: « · detenido» o « · completado» (los que pasaron solos, sin nada, como en Android). */
    fun reasonText(reason: String): String = when (reason) {
        CycleReason.STOPPED -> " · detenido"
        CycleReason.COMPLETED -> " · completado"
        else -> ""
    }

    /** ¿Cambia la regla de la serie (lo que decide qué días son ciclos)? */
    fun ruleChanged(old: CountdownEvent, new: CountdownEvent): Boolean =
        old.date != new.date || old.time != new.time || old.repeat != new.repeat || old.every != new.every

    /** «Desactivar repetición (mantener solo esta fecha)»: la ocurrencia actual queda como única; la cápsula no se vacía. Los ciclos ya cerrados se conservan. */
    fun keepOnlyCurrent(e: CountdownEvent, now: LocalDateTime): CountdownEvent {
        if (!Repeat.isOn(e.repeat)) return e
        val d = next(e, now) ?: return e
        return freeze(e, now).copy(date = d.toString(), repeat = Repeat.NONE, every = 1, start = cycleStart(e, now)?.toString() ?: e.start)
    }
}

/**
 * Al volver a importar la copia de Android, las cuentas atrás ya traídas no se añaden otra vez ([Store.mergeIn] va por id), pero sí sus
 * ciclos de `event_cycles` que falten (hueco 22): se unen por fecha y, si el mismo día viene de los dos lados, gana el cierre explícito
 * de Android («STOPPED» o «COMPLETED») sobre «AUTO». No borra ningún ciclo.
 */
internal object CycleImportFix {
    private fun rank(reason: String) = if (reason == CycleReason.STOPPED || reason == CycleReason.COMPLETED) 1 else 0

    fun merge(mine: List<CycleLog>, theirs: List<CycleLog>): List<CycleLog> {
        val byDate = LinkedHashMap<String, CycleLog>()
        (mine + theirs).forEach { c ->
            val old = byDate[c.date]
            if (old == null || rank(c.reason) > rank(old.reason) || (rank(c.reason) == rank(old.reason) && old.closedAt == 0L && c.closedAt != 0L)) byDate[c.date] = c
        }
        return byDate.values.sortedBy { it.date }
    }

    fun repair(mine: List<CountdownEvent>, theirs: List<CountdownEvent>): List<CountdownEvent> {
        val incoming = theirs.filter { it.cycles.isNotEmpty() }.associateBy { it.id }
        if (incoming.isEmpty()) return mine
        return mine.map { e -> incoming[e.id]?.let { o -> merge(e.cycles, o.cycles).let { m -> if (m == e.cycles) e else e.copy(cycles = m) } } ?: e }
    }
}

internal enum class TaskView(val label: String) {
    ALL("Todas"), TODAY("Hoy"), OVERDUE("Vencidas"), UPCOMING("Próximas"), UNDATED("Sin fecha"), DONE("Hechas")
}

/** [MIN10] es el «Posponer» corto: dura [AppData.snoozeMinutes] (10 min si no se cambia). */
internal enum class Snooze(val label: String) {
    MIN10("10 min"), HOUR("1 h"), TOMORROW("Mañana");

    fun label(shortMinutes: Int): String = if (this == MIN10) Prefs.minutesText(shortMinutes) else label
}

/** Tareas: vistas, completar (con repetición), posponer y momento del aviso. */
internal object Tasks {
    val priorities = listOf(0 to "Normal", 1 to "Alta", 2 to "Urgente")
    val order = compareBy<TaskItem>({ it.due ?: "9999" }, { it.time ?: "99" }, { -it.priority }, { it.createdAt })

    fun view(t: TaskItem, today: String): TaskView = when {
        t.done -> TaskView.DONE
        t.due == null -> TaskView.UNDATED
        t.due < today -> TaskView.OVERDUE
        t.due == today -> TaskView.TODAY
        else -> TaskView.UPCOMING
    }

    fun list(tasks: List<TaskItem>, v: TaskView, today: String): List<TaskItem> = when (v) {
        TaskView.ALL -> tasks.filter { !it.done }.sortedWith(order)
        TaskView.DONE -> tasks.filter { it.done }.sortedByDescending { it.doneAt ?: 0 }
        else -> tasks.filter { view(it, today) == v }.sortedWith(order)
    }

    /**
     * Marca o desmarca. Una tarea que se repite no se queda hecha: avanza al siguiente ciclo (desde el ancla, sin deriva)
     * y deja una copia hecha en el historial. Devuelve las tareas que sustituyen a [t].
     */
    fun toggle(t: TaskItem, today: LocalDate, now: Long): List<TaskItem> {
        if (t.done) return listOf(t.copy(done = false, doneAt = null))
        val due = isoDate(t.due)
        if (!Repeat.isOn(t.repeat) || due == null) return listOf(t.copy(done = true, doneAt = now, snoozeUntil = null))
        val anchor = isoDate(t.anchor) ?: due
        val after = maxOf(due.plus(1, DateTimeUnit.DAY), today)
        val next = Repeat.nth(anchor, t.repeat, t.every, Repeat.firstOnOrAfter(anchor, t.repeat, t.every, after))
        val doneCopy = t.copy(id = "${t.id}-${t.due}", done = true, doneAt = now, repeat = Repeat.NONE, anchor = null, snoozeUntil = null, nagMinutes = null)
        return listOf(t.copy(due = next.toString(), anchor = anchor.toString(), snoozeUntil = null, snoozeCount = 0), doneCopy)
    }

    /** [tasks] tras marcar o desmarcar la tarea [id]. Lo usan la casilla, los lotes y el botón «Hecho» de los avisos. */
    fun toggleIn(tasks: List<TaskItem>, id: String, today: LocalDate, now: Long): List<TaskItem> {
        val t = tasks.firstOrNull { it.id == id } ?: return tasks
        // Desmarcar la última copia hecha de una tarea que se repite devuelve la serie a esa fecha (sin duplicarla).
        TaskUndo.reopen(t, tasks)?.let { return it }
        val repl = toggle(t, today, now)
        val extra = repl.drop(1)
        val ids = extra.map { it.id }.toSet()
        return tasks.filterNot { it.id in ids }.flatMap { if (it.id == id) listOf(repl.first()) else listOf(it) } + extra
    }

    /**
     * [t] en otro día, con la misma hora. Si se repite solo se mueve esta vez: la serie sigue contando desde su ancla. Lo pospuesto era
     * para el día de antes, así que se quita.
     */
    fun moved(t: TaskItem, due: String): TaskItem =
        t.copy(due = due, anchor = if (Repeat.isOn(t.repeat)) t.anchor ?: t.due else null, snoozeUntil = null, snoozeCount = 0)

    /** Posponer solo mueve el aviso: no cambia la fecha ni avanza la repetición. */
    fun snooze(t: TaskItem, s: Snooze, now: LocalDateTime, hour: Int, shortMinutes: Int = 10): TaskItem {
        val at = when (s) {
            Snooze.MIN10 -> HourMin.plusMinutes(now, shortMinutes.coerceIn(1, 240))
            Snooze.HOUR -> HourMin.plusMinutes(now, 60)
            Snooze.TOMORROW -> LocalDateTime(now.date.plus(1, DateTimeUnit.DAY), HourMin.parse(t.time) ?: LocalTime(hour.coerceIn(0, 23), 0))
        }
        // Se cuenta cada vez (TaskPatterns propone arreglar las que se posponen mucho).
        return t.copy(snoozeUntil = HourMin.iso(at), snoozeCount = t.snoozeCount + 1)
    }

    /** Momento del aviso: el pospuesto o la fecha con su hora (o la hora general). */
    fun reminderAt(t: TaskItem, hour: Int): LocalDateTime? =
        HourMin.parseIso(t.snoozeUntil) ?: isoDate(t.due)?.let { LocalDateTime(it, HourMin.parse(t.time) ?: LocalTime(hour.coerceIn(0, 23), 0)) }

    /** Insistencias que ofrece el editor (minutos; null = un solo aviso). «Cada día» como en Android. */
    val nagOptions: List<Int?> = listOf(null, 5, 10, 15, 30, 60, 1440)

    fun nagLabel(m: Int?): String = when (m) { null -> "No insistir"; 60 -> "Cada hora"; 1440 -> "Cada día"; else -> "Cada $m min" }

    /** ¿Insiste ahora? (tiene insistencia y no se ha pausado con «Dejar de insistir»). */
    fun nags(t: TaskItem): Boolean = t.nagMinutes != null && t.nagMinutes > 0 && !t.nagPaused

    /** Línea de la lista como en Android: «insiste» o «con aviso», y «al llegar a Casa» si avisa por ubicación. */
    fun meta(t: TaskItem, places: List<Place>): String? {
        if (t.done) return null
        val notify = t.remind && (t.due != null || t.snoozeUntil != null)
        val place = t.placeId?.let { id -> places.firstOrNull { it.id == id } }?.let { (if (t.placeLeave) "al salir de " else "al llegar a ") + it.name }
        return listOfNotNull(if (notify) (if (nags(t)) "insiste" else "con aviso") else null, place).joinToString(" · ").ifBlank { null }
    }

    fun whenText(t: TaskItem, today: String): String? {
        val due = t.due ?: return HourMin.parseIso(t.snoozeUntil)?.let { "Pospuesta a ${Format.date(it.date.toString())} ${HourMin.text(it.time)}" }
        val day = when { due == today -> "Hoy"; !t.done && due < today -> "Vencida · ${Format.date(due)}"; else -> Format.date(due) }
        return listOfNotNull(day, t.time, if (Repeat.isOn(t.repeat)) Repeat.label(t.repeat, t.every) else null,
            HourMin.parseIso(t.snoozeUntil)?.let { "pospuesta a las ${HourMin.text(it.time)}" }).joinToString(" · ")
    }
}

internal enum class CalKind(val label: String) { TASK("Tarea"), EVENT("Cuenta atrás"), ENTRY("Cita"), RECORD("Registro"), APPLE("Calendario de Apple"), DOC("Documento") }

/** Lo que se ve en el calendario. [kindKey]: tipo de registro (para abrirlo). */
internal data class CalItem(
    val date: LocalDate,
    val time: String?,
    val title: String,
    val kind: CalKind,
    val refId: String,
    val done: Boolean = false,
    val detail: String = "",
    val kindKey: String = "",
    /** Color de la cuenta atrás (clave de EventPalettes), para los puntos del mes como en Android; vacío = el del tema. */
    val color: String = "",
)

internal object AgendaCalendar {
    fun entrySeries(e: CalendarEntry): Series? = isoDate(e.date)?.let { Series(it, e.repeat, e.every, HourMin.parse(e.time), isoDate(e.until)) }

    /** ¿Tiene la cita más de una fecha (repetición o fechas sueltas)? */
    fun repeats(e: CalendarEntry): Boolean = Repeat.isOn(e.repeat) || e.rule.isNotBlank() || e.rdates.isNotEmpty()

    /**
     * Fechas de la cita entre [from] y [to] (incluidos), como mucho [limit]: la regla completa (RRULE) si la tiene o la
     * repetición sencilla, más las fechas sueltas (RDATE) y sin las ocurrencias borradas (EXDATE).
     */
    fun entryDays(e: CalendarEntry, from: LocalDate, to: LocalDate, limit: Int = 400): List<LocalDate> {
        val start = isoDate(e.date) ?: return emptyList()
        val ex = e.exdates.toSet()
        val want = limit + ex.size
        val rule = RRules.parse(e.rule)
        val base = if (rule != null) RRules.expand(rule, start, from, to, want)
        else Series(start, e.repeat, e.every, null, isoDate(e.until)).between(from, to, want).map { it.second }
        val extra = e.rdates.mapNotNull(::isoDate).filter { it in from..to }
        return (base + extra).filter { it.toString() !in ex }.distinct().sorted().take(limit)
    }

    /** Las próximas [n] ocurrencias que no han pasado (sin hora duran todo el día). */
    fun upcoming(e: CalendarEntry, now: LocalDateTime, n: Int): List<LocalDate> {
        val time = HourMin.parse(e.time)
        return entryDays(e, now.date, now.date.plus(200, DateTimeUnit.YEAR), n + 1)
            .filter { d -> if (time == null) d >= now.date else LocalDateTime(d, time) >= now }.take(n)
    }

    /** Tareas, cuentas atrás (con sus repeticiones), citas, registros con fecha y caducidades de documentos entre [from] y [to]. */
    // [apple]: eventos del Calendario de Apple (solo lectura y sin repetir lo que ya está en AllThis).
    fun items(d: AppData, from: LocalDate, to: LocalDate, apple: List<AppleEvent> = emptyList()): List<CalItem> {
        val out = mutableListOf<CalItem>()
        AppleMerge.visible(apple, d).forEach { e ->
            val day = isoDate(e.date) ?: return@forEach
            if (day in from..to) out += CalItem(day, if (e.allDay) null else e.time, e.title, CalKind.APPLE, e.id + "@" + e.date + "@" + e.time.orEmpty(),
                detail = listOf(e.calendar, e.place, e.endTime?.takeIf { !e.allDay }?.let { "hasta las $it" }.orEmpty()).filter { it.isNotBlank() }.joinToString(" · "))
        }
        d.tasks.forEach { t ->
            val day = isoDate(t.due) ?: return@forEach
            if (day in from..to) out += CalItem(day, t.time, t.title, CalKind.TASK, t.id, t.done, if (t.done) "Hecha" else Tasks.priorities.first { it.first == t.priority.coerceIn(0, 2) }.second.takeIf { t.priority > 0 }.orEmpty())
        }
        d.events.forEach { e ->
            Countdowns.series(e)?.between(from, to)?.forEach { (_, day) -> out += CalItem(day, e.time, e.title, CalKind.EVENT, e.id, detail = if (Repeat.isOn(e.repeat)) Repeat.label(e.repeat, e.every) else "", color = e.color) }
        }
        d.calendar.forEach { c ->
            entryDays(c, from, to).forEach { day ->
                out += CalItem(day, c.time, c.title, CalKind.ENTRY, c.id, detail = listOf(c.place, c.endTime?.let { "hasta las $it" }.orEmpty()).filter { it.isNotBlank() }.joinToString(" · "))
            }
        }
        d.records.forEach { r ->
            val day = isoDate(r.date) ?: return@forEach
            if (day in from..to) out += CalItem(day, null, r.title, CalKind.RECORD, r.id, r.done, RecordSpecs.kind(r.kind)?.tab.orEmpty(), kindKey = r.kind)
        }
        // El día que caduca cada documento, avise o no.
        d.docs.forEach { doc ->
            val day = isoDate(doc.expires) ?: return@forEach
            if (day in from..to) out += CalItem(day, null, "Caduca: ${doc.title}", CalKind.DOC, doc.id)
        }
        return out.sortedWith(compareBy<CalItem>({ it.date }, { it.time ?: "" }, { it.kind.ordinal }, { it.title.lowercase() }))
    }

    /** «Hoy», «Mañana», «Ayer», «En 3 días», «Hace 2 días» (como `DateText.relativeDays` de Android). */
    fun relative(target: LocalDate, today: LocalDate): String {
        val d = today.daysUntil(target)
        return when {
            d == 0 -> "Hoy"
            d == 1 -> "Mañana"
            d == -1 -> "Ayer"
            d > 1 -> "En $d días"
            else -> "Hace ${-d} días"
        }
    }

    /** Vista «Día» de Android: lo que no tiene hora aparte y lo demás por horas (de 8 a 20 como mínimo, más las horas con algo y la actual). */
    fun byHour(items: List<CalItem>, currentHour: Int?): Pair<List<CalItem>, List<Pair<Int, List<CalItem>>>> {
        val untimed = items.filter { HourMin.parse(it.time) == null }
        val timed = (items - untimed.toSet()).groupBy { HourMin.parse(it.time)!!.hour }
        val marks = listOf(8, 20) + timed.keys + listOfNotNull(currentHour)
        return untimed to (marks.min()..marks.max()).map { h -> h to timed[h].orEmpty() }
    }

    /** Días que enseña la vista «Agenda» (los mismos 90 de Android). */
    const val agendaDays = 90

    /** Lunes de la semana de [d]. */
    fun weekStart(d: LocalDate): LocalDate = d.minus(d.dayOfWeek.ordinal, DateTimeUnit.DAY)
}
