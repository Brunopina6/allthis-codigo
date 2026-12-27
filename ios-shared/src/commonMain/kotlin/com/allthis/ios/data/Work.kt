package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlinx.serialization.Serializable

/** Tarifa por hora que pone la persona (null = sin tarifa: no se estima nada con ella). */
@Serializable
data class WorkRate(val name: String, val cents: Long? = null)

/** Un empleo: horas semanales, tarifas, sueldo base fijo y días de vacaciones al año (todo opcional menos el nombre). */
@Serializable
data class Job(
    val id: String,
    val name: String,
    val weeklyHours: Double = 40.0,
    val rates: List<WorkRate> = WorkCalc.defaultRates,
    /** Sueldo bruto fijo al mes si lo hay (se suma a la estimación). */
    val baseMonthlyCents: Long? = null,
    val vacationDays: Int? = null,
    val active: Boolean = true,
    val createdAt: Long = 0,
    /** Meses de las pagas extra (1–12), como en Android; vacío = no se calculan. */
    val extraPayMonths: List<Int> = emptyList(),
    /** Pluses que pone la persona ([Pluses]). */
    val pluses: List<PayPlus> = emptyList(),
    /** Minutos antes de cada turno para la alarma ([ShiftAlarms]); null = sin alarma. */
    val alarmMinutes: Int? = null,
)

/** Turno tipo (Android `WorkShiftType`): nombre, entrada, salida, pausa y color. */
@Serializable
data class ShiftType(val id: String, val jobId: String, val name: String, val start: Int, val end: Int, val breakMin: Int = 0, val color: String = "sage")

/**
 * Un día del calendario laboral. [start]/[end] en minutos desde las 00:00 (si [end] < [start], el turno acaba al día siguiente).
 * [minutes] sirve para horas sueltas sin hora de entrada (horas extra apuntadas como «2 h»).
 * [endDate]: último día si es un periodo (vacaciones, baja…). [source]: «clock:<id>» si viene de un fichaje.
 */
@Serializable
data class WorkShift(
    val id: String,
    val jobId: String,
    val date: String,
    val kind: String = WorkCalc.WORK,
    val start: Int? = null,
    val end: Int? = null,
    val breakMin: Int = 0,
    val minutes: Int? = null,
    val rate: String = "Normal",
    val endDate: String? = null,
    val note: String = "",
    val source: String = "",
    /** Turno tipo usado ([ShiftType.id]). */
    val typeId: String = "",
    /** Horas extra (Android `WorkOvertime`). Las de tarifa «Extra» también cuentan como horas extra. */
    val overtime: Boolean = false,
    /** Horas extra: vacío = se cobran; «time» = se compensan con descanso. */
    val comp: String = "",
    /** Horas extra ya cobradas o descanso ya disfrutado. */
    val settled: Boolean = false,
    /** Precio por hora solo para este apunte (céntimos). */
    val rateCents: Long? = null,
    /** Ausencia: motivo ([WorkCalc.reasons]) o el texto que escriba la persona. */
    val reason: String = "",
    /** Ausencia: justificante ([WorkCalc.proofs]). */
    val proof: String = "",
    /** Ausencia: documento del justificante (id de Documentos). */
    val docId: String = "",
    /** Ausencia protegida: el motivo y la nota no se ven sin Face ID. */
    val sensitive: Boolean = false,
)

data class WorkReport(
    val jobId: String,
    val workedDays: Int,
    val minutesByRate: Map<String, Int>,
    /** Importe estimado (null si alguna hora no tiene tarifa). */
    val estimateCents: Long?,
    val missingRates: List<String>,
    val daysByKind: Map<String, Int>,
    /** Pluses del mes; ya van sumados en [estimateCents]. */
    val pluses: List<PlusLine> = emptyList(),
) {
    val totalMinutes: Int get() = minutesByRate.values.sum()
}

object WorkCalc {
    const val WORK = "Trabajo"
    val kinds = listOf(WORK, "Libre", "Vacaciones", "Festivo", "Baja", "Ausencia", "Permiso")
    val defaultRates = listOf(WorkRate("Normal"), WorkRate("Extra"), WorkRate("Nocturna"), WorkRate("Festiva"))

    /** Minutos trabajados (admite turnos que cruzan la medianoche). */
    fun minutes(s: WorkShift): Int {
        if (s.kind != WORK) return 0
        s.minutes?.let { return it.coerceAtLeast(0) }
        val a = s.start ?: return 0
        val b = s.end ?: return 0
        val raw = if (b >= a) b - a else 24 * 60 - a + b
        return (raw - s.breakMin).coerceAtLeast(0)
    }

    /** «22:00» → 1320; null si no es una hora válida. Admite «9», «9:5», «09.30». */
    fun parseTime(t: String): Int? {
        val p = t.trim().replace('.', ':').replace('h', ':').split(':').filter { it.isNotEmpty() }
        if (p.isEmpty() || p.size > 2 || p.any { s -> !s.all(Char::isDigit) }) return null
        val h = p[0].toInt(); val m = p.getOrNull(1)?.toInt() ?: 0
        return if (h in 0..24 && m in 0..59 && h * 60 + m <= 24 * 60) (h * 60 + m) % (24 * 60) else null
    }

    fun clock(min: Int): String = "${(min / 60 % 24).toString().padStart(2, '0')}:${(min % 60).toString().padStart(2, '0')}"

    fun hours(min: Int): String = "${min / 60} h" + if (min % 60 != 0) " ${min % 60} min" else ""

    /**
     * Importe de [min] minutos a [rateCents] la hora en céntimos, con redondeo bancario (a la mitad, al par) como `WorkMath.amount`
     * de Android. Antes se redondeaba a la mitad hacia arriba: 90 min a 1,03 €/h daban 1,55 € y en Android 1,54 €.
     */
    fun amount(min: Int, rateCents: Long): Long = if (min <= 0 || rateCents <= 0) 0 else LoanCalc.divRound(rateCents * min, 60)

    /** Días (dentro del mes) que cubre un apunte, contando los periodos con [WorkShift.endDate]. */
    fun daysIn(s: WorkShift, year: Int, month: Int): List<LocalDate> {
        val a = Days.parse(s.date) ?: return emptyList()
        val b = Days.parse(s.endDate)?.takeIf { it >= a } ?: a
        val out = mutableListOf<LocalDate>()
        var d = a
        while (d <= b && out.size < 400) { if (d.year == year && d.month.ordinal + 1 == month) out += d; d = d.plus(1, DateTimeUnit.DAY) }
        return out
    }

    fun ofMonth(l: List<WorkShift>, jobId: String?, year: Int, month: Int): List<WorkShift> =
        l.filter { (jobId == null || it.jobId == jobId) && daysIn(it, year, month).isNotEmpty() }

    fun report(job: Job, shifts: List<WorkShift>, year: Int, month: Int): WorkReport {
        val mine = ofMonth(shifts, job.id, year, month)
        val work = mine.filter { it.kind == WORK }
        val byRate = work.groupBy { it.rate.ifBlank { "Normal" } }.mapValues { (_, l) -> l.sumOf { minutes(it) } }.filterValues { it > 0 }
        val rates = job.rates.associate { it.name to it.cents }
        // Las horas extra que se compensan con descanso no se cobran (Android `Compensation.TIME`); las de precio propio usan el suyo.
        val paid = work.filter { it.comp != "time" }
        val own = paid.filter { it.rateCents != null }.sumOf { amount(minutes(it), it.rateCents!!) }
        val paidByRate = paid.filter { it.rateCents == null }.groupBy { it.rate.ifBlank { "Normal" } }.mapValues { (_, l) -> l.sumOf { minutes(it) } }.filterValues { it > 0 }
        val missing = paidByRate.keys.filter { rates[it] == null }
        val pluses = Pluses.lines(job, work, Pluses.holidays(shifts, job.id))
        val estimate = if (missing.isNotEmpty()) null else paidByRate.entries.sumOf { (r, m) -> amount(m, rates[r] ?: 0) } + own + (job.baseMonthlyCents ?: 0) + pluses.sumOf { it.cents }
        val byKind = mine.filter { it.kind != WORK }.groupBy { it.kind }.mapValues { (_, l) -> l.sumOf { daysIn(it, year, month).size } }
        return WorkReport(job.id, work.mapNotNull { it.date }.distinct().size, byRate, estimate, missing, byKind, pluses)
    }

    /** Vacaciones usadas en el año (días naturales). */
    fun vacationUsed(shifts: List<WorkShift>, jobId: String, year: Int): Int =
        shifts.filter { it.jobId == jobId && it.kind == "Vacaciones" }.sumOf { s -> (1..12).sumOf { m -> daysIn(s, year, m).size } }

    fun csv(jobs: List<Job>, shifts: List<WorkShift>, year: Int, month: Int): String = buildString {
        // La columna de pluses solo aparece si hay alguno: sin ellos, el archivo es el de siempre.
        val withPluses = jobs.any { it.pluses.isNotEmpty() }
        appendLine("fecha;empleo;tipo;entrada;salida;pausa_min;minutos;tarifa;importe_estimado;nota" + if (withPluses) ";pluses" else "")
        val names = jobs.associate { it.id to it }
        for (s in shifts.filter { daysIn(it, year, month).isNotEmpty() }.sortedWith(compareBy({ it.date }, { it.start ?: 0 }))) {
            val job = names[s.jobId]
            val m = minutes(s)
            // El mismo importe que el informe: manda el precio propio del apunte y las horas que se compensan con descanso no se cobran.
            val rate = s.rateCents ?: job?.rates?.firstOrNull { it.name == s.rate.ifBlank { "Normal" } }?.cents
            val amount = if (s.kind == WORK && s.comp != "time" && rate != null) Format.money(amount(m, rate)).removeSuffix(" €") else ""
            val date = if (s.endDate != null && s.endDate != s.date) "${s.date} a ${s.endDate}" else s.date
            appendLine(listOf(date, Format.csvCell(job?.name.orEmpty()), Format.csvCell(s.kind), s.start?.let(::clock).orEmpty(), s.end?.let(::clock).orEmpty(), s.breakMin.toString(),
                m.toString(), if (s.kind == WORK) Format.csvCell(s.rate) else "", amount, if (s.sensitive) "Protegida" else Format.csvCell(s.note)).joinToString(";") +
                if (withPluses) ";" + (job?.let { Pluses.lines(it, listOf(s), Pluses.holidays(shifts, it.id)).sumOf { p -> p.cents } }?.takeIf { it > 0 }?.let { Format.money(it).removeSuffix(" €") } ?: "") else "")
        }
    }

    /** Fichajes del mes que aún no están en el calendario, convertidos a días de [jobId]. */
    fun fromClock(clock: List<ClockEntry>, shifts: List<WorkShift>, jobId: String, year: Int, month: Int, newId: () -> String): List<WorkShift> {
        val have = shifts.map { it.source }.toSet()
        return clock.filter { it.end != null && "clock:${it.id}" !in have }.mapNotNull { e ->
            val a = Time.local(e.start); val b = Time.local(e.end!!)
            if (a.year != year || a.month.ordinal + 1 != month) return@mapNotNull null
            val spanDays = a.date.daysUntilSafe(b.date)
            val start = a.hour * 60 + a.minute
            val end = b.hour * 60 + b.minute
            // Fichajes de más de un día: se guardan como minutos sueltos para no perder horas.
            if (spanDays > 1) WorkShift(newId(), jobId, a.date.toString(), minutes = (((e.end - e.start) / 60_000) - e.pauseMinutes).toInt().coerceAtLeast(0), note = e.note, source = "clock:${e.id}")
            else WorkShift(newId(), jobId, a.date.toString(), start = start, end = end, breakMin = e.pauseMinutes, note = e.note, source = "clock:${e.id}")
        }
    }

    private fun LocalDate.daysUntilSafe(o: LocalDate): Int = Days.since(this.toString(), o) ?: 0

    /** Nómina oficial del mes (registro «payslip» con fecha de ese mes), si la hay. */
    fun payslip(records: List<Rec>, year: Int, month: Int): Rec? {
        val p = "$year-${month.toString().padStart(2, '0')}"
        return records.filter { it.kind == "payslip" && it.date?.startsWith(p) == true }.maxByOrNull { it.createdAt }
    }
}
