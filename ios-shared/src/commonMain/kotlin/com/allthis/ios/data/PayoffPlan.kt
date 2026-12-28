package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

/**
 * Pagar antes varios préstamos con un extra al mes. Lo que se libera al terminar uno se suma al siguiente. Es solo una cuenta: no guarda ni paga nada.
 * Los intereses se calculan mes a mes como en el cuadro ([LoanCalc]), sin las comisiones que cobre el banco por adelantar pagos.
 */
object PayoffPlan {
    enum class Order(val label: String) { SMALL("Primero el más pequeño"), RATE("Primero el de más interés") }

    /** [left]: cuotas que quedan después de hoy. [wait]: meses naturales entre la primera cuota de todas y la suya. [next]: su próxima cuota. */
    data class Loan(val id: String, val title: String, val balance: Long, val ratePpm: Long, val payment: Long, val left: Int, val wait: Int = 0, val next: LocalDate? = null)

    /** [ends]: título y en qué mes termina cada uno, por orden. [end]: el día de la última cuota de todas; null si no se sabe. */
    data class Result(val months: Int, val interest: Long, val ends: List<Pair<String, Int>>, val end: LocalDate? = null)

    /** Los que aún se pagan, como están hoy. Sin datos para el cuadro no se inventan. */
    fun loans(records: List<Rec>, today: LocalDate): List<Loan> {
        val l = records.filter { it.kind == "loan" && !it.done }.mapNotNull { loan(it, today) }
        // Los meses se cuentan por el calendario: el de la primera cuota que venga o, si aún falta más, desde el mes que viene.
        val first = minOf(l.minOfOrNull { month(it.next!!) } ?: return l, month(today) + 1)
        return l.map { it.copy(wait = month(it.next!!) - first) }
    }
    private fun month(d: LocalDate) = d.year * 12 + d.month.ordinal

    /** La cuota de hoy ya cuenta como pagada, igual que en el pendiente. Lo apuntado para más adelante no entra ([later]). */
    private fun loan(rec: Rec, today: LocalDate): Loan? {
        val r = rec.copy(entries = rec.entries.filter { e -> Days.parse(e.date)?.let { it <= today } != false })
        val t = LoanCalc.of(r) ?: return null
        val rows = t.rows.filter { it.date > today }; val next = rows.firstOrNull() ?: return null
        val balance = LoanInput.pending(r, t, today); if (balance <= 0) return null
        val rate = LoanEvents.of(r).filter { it.kind == LoanMath.Kind.RATE && it.date <= today && it.ratePpm != null }.maxByOrNull { it.date }?.ratePpm ?: LoanCalc.ppm(r.number ?: 0.0)
        return Loan(r.id, r.title, balance, rate, next.payment, rows.size, next = next.date)
    }

    /** Tiene cambios apuntados para más adelante: la cuenta no los lleva. */
    fun later(records: List<Rec>, today: LocalDate): Boolean = records.any { r -> r.kind == "loan" && !r.done && LoanEvents.of(r).any { it.date > today } }

    /** [order] null: cada uno con su cuota, sin extra. Null si con esas cuotas no se acaba nunca. */
    fun run(loans: List<Loan>, extra: Long = 0, order: Order? = null): Result? {
        val left = loans.associate { it.id to it.balance }.toMutableMap(); val ends = mutableListOf<Pair<String, Int>>(); var interest = 0L; var month = 0
        // A igualdad, el de más interés o el más pequeño; así el orden no depende de cómo estén guardados.
        val queue = when (order) {
            Order.RATE -> compareByDescending<Loan> { it.ratePpm }.thenBy { left.getValue(it.id) }
            else -> compareBy<Loan> { left.getValue(it.id) }.thenByDescending { it.ratePpm }
        }
        while (left.values.any { it > 0 }) {
            if (month >= 1200) return null
            val on = loans.filter { month >= it.wait }; var spare = if (order == null) 0 else extra
            for (l in on) {
                val b = left.getValue(l.id); if (b == 0L) { if (order != null) spare += l.payment; continue }
                val i = LoanCalc.interest(b, l.ratePpm); interest += i
                val pay = if (month - l.wait == l.left - 1) b + i else minOf(l.payment, b + i)
                left[l.id] = b + i - pay; if (order != null) spare += (l.payment - pay).coerceAtLeast(0)
            }
            if (order != null) for (l in on.filter { left.getValue(it.id) > 0 }.sortedWith(queue)) { val a = minOf(spare, left.getValue(l.id)); left[l.id] = left.getValue(l.id) - a; spare -= a }
            month++
            on.filter { l -> left[l.id] == 0L && ends.none { it.first == l.id } }.forEach { ends += it.id to month }
        }
        val last = ends.mapNotNull { (id, m) -> loans.first { it.id == id }.let { l -> l.next?.plus(m - 1 - l.wait, DateTimeUnit.MONTH) } }.maxOrNull()
        return Result(month, interest, ends.map { (id, m) -> loans.first { it.id == id }.title to m }, last)
    }
}
