package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus

// Ciclo menstrual (15-dic): relaciones, pruebas y cuándo hacerse una prueba de embarazo. Lógica pura sobre lo anotado en «Días».
// La orientación resume las páginas del NHS de [CycleTestAdvice.sources], leídas el 15-dic-2026. No es un diagnóstico.

/** Un día con relaciones. [protection]: «Con protección», «Sin protección» o null si no se anotó. */
data class IntimacyDay(val date: LocalDate, val protection: String?)

object CycleIntimacy {
    /** Del más reciente al más antiguo, hasta hoy. */
    fun history(l: List<Rec>, today: LocalDate): List<IntimacyDay> = l.filter { it.kind == "cycleday" && CycleDays.sex(it) }
        .mapNotNull { r -> Days.parse(r.date)?.takeIf { it <= today }?.let { IntimacyDay(it, CycleDays.protection(r)) } }
        .distinctBy { it.date }.sortedByDescending { it.date }

    /** La última en que pudo no haber protección: sin ella o sin anotar (no se da por protegida). */
    fun lastUnprotected(l: List<Rec>, today: LocalDate): IntimacyDay? = history(l, today).firstOrNull { it.protection != CycleDays.protections[1] }

    fun lastText(l: List<Rec>, today: LocalDate): String? = history(l, today).firstOrNull()?.let { h ->
        "Última vez: ${Format.date(h.date.toString())} (${ago(h.date.daysUntil(today))}) · ${h.protection?.lowercase() ?: "protección sin anotar"}"
    }

    /** Recuento de los últimos [days] días. */
    fun countText(l: List<Rec>, today: LocalDate, days: Int = 90): String? {
        val h = history(l, today).filter { it.date.daysUntil(today) < days }
        if (h.isEmpty()) return null
        fun n(p: String?) = h.count { it.protection == p }
        return "Últimos $days días: ${h.size} (con protección ${n(CycleDays.protections[1])}, sin protección ${n(CycleDays.protections[2])}, sin anotar ${n(null)})"
    }

    private fun ago(n: Int) = when (n) { 0 -> "hoy"; 1 -> "ayer"; else -> "hace $n días" }
}

/** Orientación sobre la prueba de embarazo. [from]: desde cuándo tiene sentido hacerla (null si no toca decir una fecha). */
data class TestAdvice(val title: String, val text: String, val from: LocalDate? = null)

object CycleTestAdvice {
    /** Sin saber cuándo toca la regla: al menos estos días desde la última relación sin protección (NHS). */
    internal const val AFTER_SEX_DAYS = 21
    val sources = listOf(
        "https://www.nhs.uk/pregnancy/trying-for-a-baby/doing-a-pregnancy-test/",
        "https://www.nhs.uk/conditions/missed-or-late-periods/",
    )
    const val SOURCE_TEXT = "Orientación general del servicio de salud británico (NHS), consultada el 15 dic 2026. No es un diagnóstico: ante la duda, consulta con tu médico o matrona."

    /** Pruebas de embarazo anotadas, de la más reciente a la más antigua. */
    fun tests(l: List<Rec>, today: LocalDate): List<Pair<LocalDate, String>> = l.filter { it.kind == "cycleday" && it.x(CycleDiary.pregTestKey).isNotBlank() }
        .mapNotNull { r -> Days.parse(r.date)?.takeIf { it <= today }?.let { it to r.x(CycleDiary.pregTestKey) } }.sortedByDescending { it.first }

    /** Null si no hay retraso ni relaciones sin protección en este ciclo, o en modo embarazo. */
    fun of(l: List<Rec>, today: LocalDate, i: CycleInsight?, pregnant: Boolean): TestAdvice? {
        if (pregnant) return null
        val since = i?.forecast?.lastStart
        val recent = tests(l, today).filter { since == null && it.first.daysUntil(today) <= 60 || since != null && it.first >= since }
        if (recent.firstOrNull()?.second == CycleDiary.POSITIVE) return TestAdvice("Prueba positiva anotada",
            "Un resultado positivo casi siempre es correcto. Pide cita con tu médico o matrona.")
        val late = i?.forecast?.lateDays ?: 0
        // Con ciclos irregulares, o sin historial propio, la fecha prevista no sirve para decidir: cuenta la última relación.
        val unsure = i == null || i.irregular || !i.forecast.fromHistory
        val sex = CycleIntimacy.lastUnprotected(l, today)?.date?.takeIf { since == null && it.daysUntil(today) <= 90 || since != null && it >= since }
        if (late > 0) {
            val neg = recent.filter { it.second == CycleDiary.NEGATIVE && it.first >= i!!.forecast.expected }
            return when {
                neg.size >= 2 -> TestAdvice("Dos pruebas negativas y la regla no llega", "Consulta con tu médico.")
                neg.size == 1 -> TestAdvice("Prueba negativa y la regla no llega",
                    "Un negativo es menos fiable que un positivo. Si crees que puede haber embarazo, espera unos días y repítela.", neg[0].first.plus(3, DateTimeUnit.DAY))
                unsure && sex != null -> bySex(sex, today, "No hay una fecha segura para tu regla.")
                unsure -> TestAdvice("Tu regla se retrasa según la estimación",
                    "Puede ser una variación normal: la fecha prevista es poco segura. Si crees que puede haber embarazo, puedes hacerte una prueba.", today)
                else -> TestAdvice("Tu regla se retrasa", "Si crees que puede haber embarazo, ya puedes hacerte una prueba: la mayoría sirven desde el primer día de retraso.", i!!.forecast.expected)
            }
        }
        if (sex == null) return null
        return if (unsure) bySex(sex, today, "No hay una fecha segura para tu próxima regla.")
        else TestAdvice("Cuándo hacerte una prueba", "La mayoría sirven desde el primer día de retraso: si la regla no llega el ${Format.date(i!!.forecast.nextStart.toString())} (estimado). " +
            "Antes de tiempo, un negativo puede no ser fiable.", i.forecast.nextStart)
    }

    private fun bySex(sex: LocalDate, today: LocalDate, why: String): TestAdvice {
        val from = sex.plus(AFTER_SEX_DAYS, DateTimeUnit.DAY)
        return TestAdvice(if (from <= today) "Ya puedes hacerte una prueba" else "Cuándo hacerte una prueba",
            "$why En ese caso, la prueba se hace al menos $AFTER_SEX_DAYS días después de la última relación sin protección: desde el ${Format.date(from.toString())}.", from)
    }

    /** Cuándo consultar por reglas que faltan o cambian; null si no hay motivo. */
    fun doctor(i: CycleInsight?): String? = when {
        i == null -> null
        i.forecast.lateDays >= 2 * i.forecast.cycleLength -> "Según lo anotado, te han faltado unas tres reglas seguidas: consulta con tu médico, aunque la mayoría de las veces no sea nada."
        i.irregular -> "Si tus reglas se han vuelto irregulares, coméntalo con tu médico."
        else -> null
    }
}

/** Fechas con ciclos irregulares: en vez de un día, todo el margen de los ciclos propios. [fertileStart]–[fertileEnd]: del más corto al más largo. */
data class IrregularWindow(val periodStart: LocalDate, val periodEnd: LocalDate, val fertileStart: LocalDate, val fertileEnd: LocalDate)

object CycleIrregular {
    /** Null si los ciclos no son irregulares. */
    fun of(i: CycleInsight): IrregularWindow? {
        if (!i.irregular) return null
        fun day(n: Int) = i.forecast.lastStart.plus(n, DateTimeUnit.DAY)
        val short = i.gaps.min(); val long = i.gaps.max()
        return IrregularWindow(day(short), day(long), day(short - Cycle.LUTEAL_DAYS - 5), day(long - Cycle.LUTEAL_DAYS + 1))
    }

    fun text(w: IrregularWindow): String = "Con tus ciclos, la regla podría llegar entre el ${Format.date(w.periodStart.toString())} y el ${Format.date(w.periodEnd.toString())}, " +
        "y los días fértiles podrían caer entre el ${Format.date(w.fertileStart.toString())} y el ${Format.date(w.fertileEnd.toString())}. Son estimaciones."
}

object CycleMethod {
    val options = listOf("Sin indicar", "Ninguno", "Preservativo", "Pastilla", "DIU", "Implante", "Parche o anillo", "Inyección", "Otro")
}

/** Anticonceptivo que usa; solo se guarda y se enseña: no cambia las estimaciones. */
fun Store.setCycleMethod(m: String) = update { it.copy(cycleMethod = m.takeIf { v -> v in CycleMethod.options && v != CycleMethod.options.first() }.orEmpty()) }

private val cycleTrashJson = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }

/** Sin registros del ciclo, tampoco en la papelera, y con sus ajustes vacíos. No toca nada más. */
internal fun withoutCycle(d: AppData): AppData {
    val kinds = setOf("period", "cycleday")
    val clean = AppData()
    return d.copy(
        records = d.records.filterNot { it.kind in kinds },
        trash = d.trash.filterNot { t -> t.kind == TrashKind.REC && runCatching { cycleTrashJson.decodeFromString(Rec.serializer(), t.json).kind in kinds }.getOrDefault(false) },
        cycleTypical = clean.cycleTypical, cyclePeriodTypical = clean.cyclePeriodTypical, cycleSetupSkipped = clean.cycleSetupSkipped, cyclePregnancyLmp = clean.cyclePregnancyLmp,
        cycleReminder = false, cycleRemind2 = false, cycleRemindDay = false, cycleRemindFertile = false, cyclePill = false, cycleMethod = "",
    )
}

/**
 * Borra para siempre todo lo del ciclo, también de las copias internas que hace AllThis. Solo tras confirmarlo la persona. No toca las
 * copias de seguridad (van cifradas): el mensaje lo dice, y también si queda alguna copia interna que no se ha podido abrir.
 */
fun Store.eraseCycleData(): String {
    if (!canSave) return Vault.NOT_SAVED
    update(::withoutCycle)
    if (!flush()) return "No se ha podido guardar el borrado. Vuelve a intentarlo."
    val left = scrubCopies(::withoutCycle)
    return "Borrado de AllThis y de sus copias internas." +
        (if (left > 0) " Queda${if (left == 1) "" else "n"} $left copia${if (left == 1) "" else "s"} interna${if (left == 1) "" else "s"} que no se ha${if (left == 1) "" else "n"} podido limpiar." else "") +
        " Las copias de seguridad, también las automáticas, pueden seguir teniéndolo."
}
