package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

/** Resumen de la mañana o de la noche (como en Android, `DailySummary.kt`). */
enum class SummaryKind(val label: String) { MORNING("Resumen de la mañana"), EVENING("Resumen de la noche") }

/** Apartados del resumen; cada uno se puede apagar en la pantalla del resumen ([AppData.summaryOff] guarda su nombre). */
enum class SummarySection(val label: String, val kinds: Set<SummaryKind>) {
    TASKS("Tareas de hoy", setOf(SummaryKind.MORNING)),
    EVENTS("Próximos acontecimientos", setOf(SummaryKind.MORNING)),
    ROUTINES("Rutinas de hoy", setOf(SummaryKind.MORNING, SummaryKind.EVENING)),
    ERRANDS("Gestiones", setOf(SummaryKind.MORNING)),
    LASTTIME("Ya toca", setOf(SummaryKind.MORNING)),
    SHOPPING("Compra", setOf(SummaryKind.MORNING)),
    DOCS("Documentos que caducan", setOf(SummaryKind.MORNING)),
    DONE("Hecho hoy", setOf(SummaryKind.EVENING)),
    SPENT("Gastos de hoy", setOf(SummaryKind.EVENING)),
    TOMORROW("Mañana", setOf(SummaryKind.EVENING)),
    /** Las horas más baratas del día (solo con «Precio de la luz» activado y los precios ya descargados). */
    LIGHT("Precio de la luz", setOf(SummaryKind.MORNING)),
    // 0.16, puntos 5 y 6 (11-dic). Nombres nuevos sin mayúsculas; [AppData.summaryOff] guarda el nombre tal cual.
    /** Recibos, cuotas y suscripciones previstos: hoy, mañana, el próximo de la semana y los que faltan ([SummaryCharges]). */
    Charges("Recibos", setOf(SummaryKind.MORNING, SummaryKind.EVENING)),
    /** Eventos del Calendario del iPhone: los de hoy por la mañana y los de mañana por la noche ([SummaryApple]). */
    IPhoneCalendar("Calendario del iPhone", setOf(SummaryKind.MORNING, SummaryKind.EVENING)),
    /** ITV y seguro de los vehículos y fichas de Seguros que vencen pronto ([SummaryCar]). */
    CarInsurance("ITV y seguros", setOf(SummaryKind.MORNING)),
    /** Recibos sin saldo según la previsión, copias antiguas o fallidas y avisos que fallaron ([SummaryProblems]). */
    Problems("Posibles problemas", setOf(SummaryKind.MORNING)),
}

/** Un apartado del resumen con sus líneas. [level]: su importancia (los más importantes van antes). */
data class SummaryBlock(val section: SummarySection, val lines: List<String>, val level: SummaryLevel = SummaryLevel.Normal)

/**
 * Resumen diario hecho con reglas en el propio iPhone (sin IA ni red). Solo usa lo que ya está en AllThis.
 * Nunca incluye datos de salud: medicación, citas médicas, ciclo ni la ficha de emergencia ([sensitive]).
 */
object DailySummary {
    /** Tipos de registro con datos de salud: no salen nunca en el resumen ni en su aviso. */
    internal val sensitive = setOf("med", "appointment", "period", "cycleday", "emergency")

    /**
     * Apartados de [kind] para [today], ordenados por importancia ([SummaryLevel]; a igual importancia, el orden de
     * [SummarySection]). [extras]: Calendario del iPhone, recibos ya calculados, Finanzas protegida y estado de copias y avisos.
     */
    fun build(d: AppData, kind: SummaryKind, today: LocalDate, extras: SummaryExtras = SummaryExtras()): List<SummaryBlock> {
        val off = d.summaryOff.toSet()
        val records = d.records.filterNot { it.kind in sensitive }
        val iso = today.toString()
        val tomorrow = today.plus(1, DateTimeUnit.DAY)
        val out = mutableListOf<SummaryBlock>()
        // Recibos y previsión: una sola vez, y solo si algún apartado los usa.
        val money by lazy { extras.money ?: SummaryMoney.of(d, today) }
        for (s in SummarySection.entries) {
            if (kind !in s.kinds || s.name in off) continue
            var level = SummaryLevel.Normal
            val lines: List<String> = when (s) {
                SummarySection.TASKS -> d.tasks.filter { !it.done && it.due != null && it.due <= iso }
                    .sortedWith(compareBy({ it.due }, { it.time ?: "99" }))
                    .also { l -> level = if (l.take(8).any { it.due!! < iso || it.priority >= 2 }) SummaryLevel.Urgent else SummaryLevel.Soon }.map { t ->
                        when {
                            t.due!! < iso -> "Pendiente desde el ${Format.date(t.due)}: ${t.title}"
                            t.time != null -> "${t.time} · ${t.title}"
                            else -> t.title
                        }
                    }.take(8)
                SummarySection.EVENTS -> AgendaCalendar.items(d.copy(tasks = emptyList(), records = emptyList()), today, today.plus(7, DateTimeUnit.DAY))
                    .filter { it.kind == CalKind.EVENT || it.kind == CalKind.ENTRY }.distinctBy { it.kind to it.refId }
                    .also { l -> if (l.take(6).any { it.date == today }) level = SummaryLevel.Soon }
                    .map { i -> dayWord(today, i.date) + (i.time?.let { " a las $it" } ?: "") + ": «${i.title}»" }.take(6)
                SummarySection.ROUTINES -> records.filter { it.kind == "routine" && !it.done && RoutineDays.isDue(it, today) }.map { r ->
                    if (kind == SummaryKind.MORNING) r.title + r.note.lines().count { it.isNotBlank() }.let { n -> if (n > 0) " ($n paso${if (n == 1) "" else "s"})" else "" }
                    else (if (iso in r.history) "✓ " else "Sin completar: ") + r.title
                }.take(8)
                SummarySection.ERRANDS -> records.filter { it.kind == "errand" && !ErrandCalc.closed(it) }.sortedBy { ErrandCalc.rank(it) }.mapNotNull { r ->
                    val n = Days.until(r.date, today)
                    val nr = ErrandCalc.noResponseDay(r)
                    when {
                        n != null && n < 0 -> "Plazo vencido: ${r.title}"
                        n != null && n <= 7 -> "Plazo ${Days.inDays(n)}: ${r.title}"
                        nr != null && nr <= iso -> "Sin respuesta: ${r.title}"
                        else -> null
                    }
                }.take(6).also { l -> if (l.any { it.startsWith("Plazo vencido") }) level = SummaryLevel.Urgent }
                SummarySection.LASTTIME -> records.filter { it.kind == "lasttime" && !it.done }.mapNotNull { r ->
                    val due = LastTimeEvery.next(r)?.toString() ?: return@mapNotNull null
                    if (due <= iso) "${r.title} (última: ${Format.date(r.date!!)}" + (Turns.next(r)?.let { n -> "; le toca a $n" } ?: "") + ")" else null
                }.take(6).also { level = SummaryLevel.Info }
                SummarySection.SHOPPING -> d.shopping.count { !it.done }.let { n ->
                    if (n == 0) emptyList() else listOf(if (n == 1) "1 cosa en la lista de la compra" else "$n cosas en la lista de la compra")
                }.also { level = SummaryLevel.Info }
                SummarySection.DOCS -> DocExpiry.lines(d, today).also { if (DocExpiry.soon(d, today).any { it.second <= 0 }) level = SummaryLevel.Soon }
                SummarySection.DONE -> d.tasks.filter { it.done && it.doneAt != null && Format.dayOf(it.doneAt) == iso }.let { done ->
                    if (done.isEmpty()) emptyList() else listOf("${done.size} completada${if (done.size == 1) "" else "s"}") + done.take(5).map { "✓ ${it.title}" }
                }
                SummarySection.SPENT -> d.movements.filter { !it.income && it.date == iso }.let { m ->
                    if (m.isEmpty()) emptyList() else listOf("${Format.money(m.sumOf { it.cents })} en ${m.size} movimiento${if (m.size == 1) "" else "s"}")
                }
                SummarySection.TOMORROW -> {
                    val t = tomorrow.toString()
                    val agenda = AgendaCalendar.items(d.copy(tasks = emptyList(), records = emptyList()), tomorrow, tomorrow)
                        .filter { it.kind == CalKind.EVENT || it.kind == CalKind.ENTRY }
                        .map { i -> if (i.kind == CalKind.EVENT) "Es «${i.title}»" else "Cita: ${i.title}" + (i.time?.let { " a las $it" } ?: "") }
                    val tasks = d.tasks.filter { !it.done && it.due == t }.sortedBy { it.time ?: "99" }
                        .map { if (it.time != null) "${it.time} · ${it.title}" else it.title }
                    level = SummaryLevel.Soon
                    (agenda + tasks).take(8)
                }
                SummarySection.LIGHT -> (if (!Electricity.active(d)) emptyList() else runCatching { Electricity.summaryLines(today) }.getOrDefault(emptyList()))
                    .also { level = SummaryLevel.Info }
                SummarySection.Charges -> SummaryCharges.lines(money, kind, today, extras.financeHidden).let { (l, lv) -> level = lv; l }
                // Por la noche, los eventos de mañana (como el apartado «Mañana»).
                SummarySection.IPhoneCalendar -> SummaryApple.lines(extras.apple, if (kind == SummaryKind.MORNING) today else tomorrow)
                    .let { (l, lv) -> level = lv; l }
                SummarySection.CarInsurance -> SummaryCar.lines(d, today).let { (l, lv) -> level = lv; l }
                SummarySection.Problems -> SummaryProblems.list(d, today, money, extras.financeHidden, extras.health).let { p ->
                    level = p.maxOfOrNull { it.level } ?: SummaryLevel.Normal
                    p.map { it.text }
                }
            }
            if (lines.isNotEmpty()) out += SummaryBlock(s, lines, level)
        }
        // Orden estable: a igual importancia se mantiene el de siempre.
        return out.sortedByDescending { it.level }
    }

    /** Texto corto para el aviso: lo primero de cada apartado. */
    fun short(blocks: List<SummaryBlock>): String =
        if (blocks.isEmpty()) "Nada destacado. ¡Buen día!" else blocks.joinToString(" · ") { b -> b.lines.first() + if (b.lines.size > 1) " (+${b.lines.size - 1})" else "" }

    /** Texto completo (para leerlo o compartirlo). */
    fun long(blocks: List<SummaryBlock>): String = blocks.joinToString("\n") { b -> b.section.label + ": " + b.lines.joinToString("; ") }

    private fun dayWord(today: LocalDate, day: LocalDate): String = when (val n = today.daysUntilSafe(day)) {
        0 -> "Hoy"
        1 -> "Mañana"
        else -> "En $n días"
    }

    private fun LocalDate.daysUntilSafe(other: LocalDate): Int = Days.until(other.toString(), this) ?: 0
}

/** Documentos ([AppData.docs]) que caducan en [WINDOW] días o menos, o que ya caducaron. */
object DocExpiry {
    internal const val WINDOW = 30
    /** Como mucho estas líneas; el resto se resume en «y N más». */
    internal const val MAX_LINES = 5

    fun soon(d: AppData, today: LocalDate): List<Pair<DocItem, Int>> =
        d.docs.mapNotNull { doc -> Days.until(doc.expires, today)?.takeIf { it <= WINDOW }?.let { doc to it } }.sortedBy { it.second }

    fun line(doc: DocItem, n: Int): String = when {
        n < 0 -> "Documento caducado: «${doc.title}» (el ${Format.date(doc.expires!!)})"
        else -> "Documento caduca ${Days.inDays(n)}: «${doc.title}»"
    }

    fun lines(d: AppData, today: LocalDate): List<String> {
        val all = soon(d, today)
        val shown = all.take(MAX_LINES).map { (doc, n) -> line(doc, n) }
        return if (all.size > MAX_LINES) shown + "Documentos: y ${all.size - MAX_LINES} más" else shown
    }
}
