package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.monthsUntil
import kotlinx.datetime.plus

/**
 * Pagar antes varios préstamos con un extra al mes. Lo que se libera al terminar uno se suma al siguiente. Es solo una cuenta: no guarda ni paga nada.
 * Los intereses se calculan mes a mes como en el cuadro ([LoanCalc]), sin las comisiones que cobre el banco por adelantar pagos.
 */
object PayoffPlan {
    enum class Order(val label: String) { SMALL("Primero el más pequeño"), RATE("Primero el de más interés") }

    /** [wait]: meses que faltan para su primera cuota. */
    data class Loan(val id: String, val title: String, val balance: Long, val ratePpm: Long, val payment: Long, val left: Int, val wait: Int = 0, val next: LocalDate? = null)

    /** [ends]: título y en qué mes termina cada uno, por orden. */
    data class Result(val months: Int, val interest: Long, val ends: List<Pair<String, Int>>)

    /** Los que aún se pagan, como están hoy. Sin datos para el cuadro no se inventan. */
    fun loans(records: List<Rec>, today: LocalDate): List<Loan> = records.filter { it.kind == "loan" && !it.done }.mapNotNull { r ->
        val t = LoanCalc.of(r) ?: return@mapNotNull null
        val next = t.next(today) ?: return@mapNotNull null
        val balance = LoanInput.pending(r, t, today); if (balance <= 0) return@mapNotNull null
        val rate = LoanEvents.of(r).filter { it.kind == LoanMath.Kind.RATE && it.date <= today && it.ratePpm != null }.maxByOrNull { it.date }?.ratePpm ?: LoanCalc.ppm(r.number ?: 0.0)
        Loan(r.id, r.title, balance, rate, next.payment, t.rows.count { it.date >= today }, today.monthsUntil(next.date), next.date)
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
        return Result(month, interest, ends.map { (id, m) -> loans.first { it.id == id }.title to m })
    }

    /** El día de la última cuota, o null si no se sabe cuándo es la primera. */
    fun endOf(loans: List<Loan>, r: Result): LocalDate? = loans.mapNotNull { l -> l.next?.plus(-l.wait, DateTimeUnit.MONTH) }.minOrNull()?.plus(r.months - 1, DateTimeUnit.MONTH)
}
