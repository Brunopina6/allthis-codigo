package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlinx.serialization.Serializable

// Cuadrantes, pluses, alarmas de turno y días libres (19-dic). Todo sale de lo que configura la persona: AllThis no conoce convenios.

/**
 * Un plus que pone la persona. [per]: por hora o por turno. [from]..[to]: franja en minutos desde las 00:00 (puede cruzar la
 * medianoche; null = todo el día). [days]: 1 lunes … 7 domingo. [holidays]: también los días marcados «Festivo» en el calendario del
 * empleo. Sin días ni festivos, cuenta siempre. Manda el día real de cada hora: un turno del sábado que acaba el domingo reparte.
 */
@Serializable
data class PayPlus(val id: String, val name: String, val cents: Long, val per: String = HOUR, val from: Int? = null, val to: Int? = null, val days: List<Int> = emptyList(), val holidays: Boolean = false) {
    companion object { const val HOUR = "hour"; const val SHIFT = "shift" }
}

data class PlusLine(val name: String, val per: String, val minutes: Int, val shifts: Int, val cents: Long)

object Pluses {
    private const val DAY = 24 * 60

    fun holidays(shifts: List<WorkShift>, jobId: String): Set<LocalDate> = shifts.filter { it.jobId == jobId && it.kind == "Festivo" }.flatMap(Rota::days).toSet()

    private fun counts(p: PayPlus, d: LocalDate, holidays: Set<LocalDate>) =
        (p.days.isEmpty() && !p.holidays) || d.dayOfWeek.ordinal + 1 in p.days || (p.holidays && d in holidays)

    /**
     * Minutos del turno dentro del plus. La pausa no tiene hora, así que solo se descuenta lo que no quepa: nunca hay más minutos de plus
     * que trabajados. Unas horas sueltas (sin entrada ni salida) no cuentan en un plus con franja: no se sabe cuándo fueron.
     */
    fun minutes(p: PayPlus, s: WorkShift, holidays: Set<LocalDate>): Int {
        val worked = WorkCalc.minutes(s)
        val date = Days.parse(s.date) ?: return 0
        if (worked == 0) return 0
        val window = if (p.from != null && p.to != null) p.from to p.to else null
        val a = s.start; val e = s.end
        if (s.minutes != null || a == null || e == null) return if (window == null && counts(p, date, holidays)) worked else 0
        val b = if (e >= a) e else e + DAY
        val parts = when { window == null -> listOf(0 to DAY); window.first < window.second -> listOf(window); else -> listOf(0 to window.second, window.first to DAY) }
        var sum = 0
        for (k in 0..1) {
            if (!counts(p, date.plus(k, DateTimeUnit.DAY), holidays)) continue
            for ((x, y) in parts) sum += (minOf(b, k * DAY + y) - maxOf(a, k * DAY + x)).coerceAtLeast(0)
        }
        return sum.coerceAtMost(worked)
    }

    /** Los pluses de unos turnos. Las horas que se compensan con descanso no se cobran. */
    fun lines(job: Job, work: List<WorkShift>, holidays: Set<LocalDate>): List<PlusLine> = job.pluses.mapNotNull { p ->
        val m = work.filter { it.kind == WorkCalc.WORK && it.comp != "time" }.map { minutes(p, it, holidays) }.filter { it > 0 }
        if (m.isEmpty()) null else PlusLine(p.name, p.per, m.sum(), m.size, if (p.per == PayPlus.SHIFT) p.cents * m.size else WorkCalc.amount(m.sum(), p.cents))
    }

    fun problem(name: String, cents: Long?, from: String, to: String): String? {
        val a = WorkCalc.parseTime(from); val b = WorkCalc.parseTime(to)
        return when {
            name.isBlank() -> "Ponle nombre al plus."
            cents == null || cents <= 0 -> "Pon cuánto te pagan."
            from.isBlank() != to.isBlank() -> "Pon las dos horas de la franja, o ninguna."
            from.isNotBlank() && (a == null || b == null) -> "La hora no es válida (hh:mm)."
            a != null && a == b -> "La franja empieza y acaba a la misma hora."
            else -> null
        }
    }

    val dayChoices: List<Pair<String, Pair<List<Int>, Boolean>>> = listOf(
        "Todos los días" to (emptyList<Int>() to false), "Lunes a viernes" to (listOf(1, 2, 3, 4, 5) to false), "Sábados" to (listOf(6) to false), "Domingos" to (listOf(7) to false),
        "Fines de semana" to (listOf(6, 7) to false), "Festivos" to (emptyList<Int>() to true), "Domingos y festivos" to (listOf(7) to true), "Fines de semana y festivos" to (listOf(6, 7) to true))

    fun text(p: PayPlus): String = listOfNotNull("${Format.money(p.cents)} por ${if (p.per == PayPlus.SHIFT) "turno" else "hora"}",
        if (p.from != null && p.to != null) "de ${WorkCalc.clock(p.from)} a ${WorkCalc.clock(p.to)}" else null,
        dayChoices.firstOrNull { it.second == p.days to p.holidays }?.first?.lowercase()).joinToString(" · ")
}

/** Un día de un cuadrante, listo para apuntar. */
data class RotaDay(val date: LocalDate, val kind: String, val type: ShiftType?)

/** Lo que ha puesto [putRota], para deshacerlo solo si sigue igual. */
data class RotaBatch(val put: List<WorkShift>, val skipped: Int)

object Rota {
    const val MAX_DAYS = 366
    private val words = mapOf("m" to "manana", "t" to "tarde", "n" to "noche")
    private val off = setOf("l", "d", "x", "-", "lib", "libre", "desc")
    private val holiday = setOf("v", "vac")

    /** Días que cubre un apunte, también si cruza de mes. */
    fun days(s: WorkShift): List<LocalDate> {
        val a = Days.parse(s.date) ?: return emptyList()
        val b = Days.parse(s.endDate)?.takeIf { it >= a } ?: a
        return generateSequence(a) { it.plus(1, DateTimeUnit.DAY) }.takeWhile { it <= b }.take(400).toList()
    }

    /** «L» → Libre, «V» → Vacaciones; null si es un turno de trabajo. */
    fun offKind(token: String): String? = token.trim().lowercase().let { if (it in off) "Libre" else if (it in holiday) "Vacaciones" else null }

    /** El turno tipo que corresponde a «M», «Tarde»… Con dos posibles no se elige ninguno. */
    fun type(token: String, types: List<ShiftType>): ShiftType? {
        val t = TextNorm.normalize(token.trim())
        if (t.isEmpty()) return null
        val named = types.map { it to TextNorm.normalize(it.name) }
        named.filter { it.second == t }.let { if (it.isNotEmpty()) return it.singleOrNull()?.first }
        words[t]?.let { w -> named.filter { w in it.second }.let { if (it.isNotEmpty()) return it.singleOrNull()?.first } }
        return named.filter { it.second.startsWith(t) }.singleOrNull()?.first
    }

    /** Repite «2M 2T 2N 2L» (o «MMTTNNLL») desde [from] hasta [until]. Devuelve los días o qué falta. */
    fun repeat(pattern: String, from: LocalDate?, until: LocalDate?, types: List<ShiftType>): Pair<List<RotaDay>, String?> {
        fun no(e: String) = emptyList<RotaDay>() to e
        var tokens = pattern.trim().split(Regex("[\\s,;]+")).filter { it.isNotEmpty() }
        if (tokens.size == 1 && tokens[0].length > 1 && tokens[0].all { it.lowercaseChar() in "mtnlv" }) tokens = tokens[0].map { it.toString() }
        val seq = tokens.flatMap { t ->
            val m = Regex("^(\\d{1,2})(\\D+)$").matchEntire(t)
            if (m != null) List(m.groupValues[1].toInt()) { m.groupValues[2] } else listOf(t)
        }
        if (seq.isEmpty()) return no("Escribe el patrón, por ejemplo «2M 2T 2N 2L».")
        val parts = seq.map { t -> offKind(t)?.let { it to null } ?: (WorkCalc.WORK to (type(t, types) ?: return no("No sé qué turno es «$t»: crea antes un turno tipo que empiece así, y solo uno."))) }
        if (from == null || until == null) return no("Elige desde y hasta qué día.")
        if (until < from) return no("El último día va antes que el primero.")
        if (from.plus(MAX_DAYS, DateTimeUnit.DAY) <= until) return no("Como mucho, un año de una vez.")
        val out = generateSequence(from) { it.plus(1, DateTimeUnit.DAY) }.takeWhile { it <= until }.mapIndexed { i, d -> parts[i % parts.size].let { RotaDay(d, it.first, it.second) } }.toList()
        return out to null
    }

    /** Días ya apuntados en el empleo (sin contar las horas extra, que van aparte). */
    fun taken(shifts: List<WorkShift>, jobId: String): Set<LocalDate> = shifts.filter { it.jobId == jobId && !WorkMore.isOvertime(it) }.flatMap(::days).toSet()

    /** Los próximos días sin trabajar que están apuntados (libres, vacaciones y festivos), si ese día no hay también un turno. */
    fun nextOff(shifts: List<WorkShift>, jobId: String, today: LocalDate, count: Int = 4): List<LocalDate> {
        val mine = shifts.filter { it.jobId == jobId }
        val work = mine.filter { it.kind == WorkCalc.WORK }.map { it.date }.toSet()
        return mine.filter { it.kind in setOf("Libre", "Vacaciones", "Festivo") }.flatMap(::days).filter { it >= today && it.toString() !in work }.distinct().sorted().take(count)
    }
}

// ---------------- Cambios ----------------

/** Apunta un cuadrante. Un día que ya tiene algo no se toca nunca: se cuenta en [RotaBatch.skipped]. */
fun Store.putRota(jobId: String, days: List<RotaDay>): RotaBatch {
    var batch = RotaBatch(emptyList(), 0)
    update { d ->
        val taken = Rota.taken(d.workShifts, jobId)
        val put = days.filter { it.date !in taken }.map { r ->
            WorkShift(newKey(), jobId, r.date.toString(), r.kind, start = r.type?.start, end = r.type?.end, breakMin = r.type?.breakMin ?: 0, rate = if (r.kind == WorkCalc.WORK) "Normal" else "", typeId = r.type?.id.orEmpty())
        }
        batch = RotaBatch(put, days.size - put.size)
        d.copy(workShifts = d.workShifts + put)
    }
    return batch
}

/** Quita lo que puso [b] y sigue igual. Devuelve (quitados, conservados por haberse cambiado después). */
fun Store.undoRota(b: RotaBatch): Pair<Int, Int> {
    var gone = 0; var kept = 0
    update { d ->
        val now = d.workShifts.associateBy { it.id }
        val same = b.put.filter { now[it.id] == it }.map { it.id }.toSet()
        gone = same.size; kept = b.put.count { now[it.id] != null && now[it.id] != it }
        d.copy(workShifts = d.workShifts.filter { it.id !in same })
    }
    return gone to kept
}
