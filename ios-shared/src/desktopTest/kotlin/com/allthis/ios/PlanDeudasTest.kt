package com.allthis.ios

import com.allthis.ios.data.LoanCalc
import com.allthis.ios.data.LoanEvents
import com.allthis.ios.data.LoanInput
import com.allthis.ios.data.PayoffPlan
import com.allthis.ios.data.PayoffPlan.Loan
import com.allthis.ios.data.PayoffPlan.Order
import com.allthis.ios.data.Rec
import com.allthis.ios.data.RecEntry
import kotlinx.datetime.LocalDate
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Pagar antes varios préstamos: la cuenta cuadra con el cuadro de siempre y nunca promete de más (28-dic). */
class PlanDeudasTest {
    private val hoy = LocalDate(2027, 1, 10)
    private fun prestamo(id: String, capital: Long, tin: Double, meses: Double, primera: String) = Rec(id = id, kind = "loan", title = id, amountCents = capital, number = tin, target = meses, date = primera)

    @Test fun sinExtraDaLoMismoQueElCuadro() {
        for (r in listOf(prestamo("coche", 1_200_000, 6.5, 48.0, "2026-03-15"), prestamo("casa", 15_000_000, 2.75, 300.0, "2020-01-05"), prestamo("cero", 100_000, 0.0, 7.0, "2026-12-20"))) {
            val quedan = LoanCalc.of(r)!!.rows.filter { it.date >= hoy }; val p = PayoffPlan.run(PayoffPlan.loans(listOf(r), hoy))!!
            assertEquals(quedan.size, p.months, r.id); assertEquals(quedan.sumOf { it.interest }, p.interest, r.id)
        }
    }

    /** A mano: 1.000 € al 12 % con cuota de 500: intereses 10 + 5,10 + 0,15; con 510,10 € más el primer mes no queda nada. */
    @Test fun aMano() {
        val l = listOf(Loan("a", "A", 100_000, 120_000, 50_000, 3))
        assertEquals(1_525, PayoffPlan.run(l)!!.interest); assertEquals(3, PayoffPlan.run(l)!!.months)
        val con = PayoffPlan.run(l, 51_000, Order.SMALL)!!; assertEquals(1, con.months); assertEquals(1_000, con.interest)
    }

    @Test fun cadaOrdenEmpiezaPorElSuyoYElDeMasInteresAhorraMas() {
        val l = listOf(Loan("p", "Pequeño", 100_000, 20_000, 5_000, 21), Loan("g", "Caro", 600_000, 200_000, 15_000, 68))
        val sin = PayoffPlan.run(l)!!; val a = PayoffPlan.run(l, 10_000, Order.SMALL)!!; val b = PayoffPlan.run(l, 10_000, Order.RATE)!!
        assertEquals("Pequeño", a.ends.first().first); assertTrue(a.ends.first().second < b.ends.first { it.first == "Pequeño" }.second)
        assertTrue(b.interest <= a.interest && a.interest < sin.interest); assertTrue(maxOf(a.months, b.months) < sin.months)
        // El orden en que están guardados no cambia nada.
        Order.entries.forEach { o -> assertEquals(PayoffPlan.run(l, 10_000, o), PayoffPlan.run(l.reversed(), 10_000, o)) }
    }

    @Test fun loQueNoSePuedeCalcularNoSeInventa() {
        assertEquals(emptyList(), PayoffPlan.loans(listOf(prestamo("x", 100_000, 5.0, 12.0, "2020-01-01"), Rec(id = "y", kind = "loan", title = "Sin datos"), prestamo("z", 100_000, 5.0, 12.0, "2026-12-01").copy(done = true)), hoy))
        // Una cuota que no llega ni a los intereses.
        assertNull(PayoffPlan.run(listOf(Loan("a", "A", 1_000_000, 240_000, 100, 5_000))))
    }

    @Test fun elTipoDeHoyYLosCambiosFuturos() {
        val r = prestamo("v", 1_000_000, 3.0, 60.0, "2026-01-15").copy(entries = listOf(RecEntry("2026-06-01", number = 5.0, note = LoanEvents.RATE)))
        assertEquals(50_000, PayoffPlan.loans(listOf(r), hoy).single().ratePpm); assertEquals(false, PayoffPlan.later(listOf(r), hoy))
        assertEquals(true, PayoffPlan.later(listOf(r.copy(entries = r.entries + RecEntry("2027-06-01", number = 6.0, note = LoanEvents.RATE))), hoy))
    }

    /** El que termina el último manda en la fecha, no el que paga antes este mes. */
    @Test fun laFechaDeFinEsLaDelUltimoEnTerminar() {
        val a = prestamo("a", 100_000, 0.0, 10.0, "2026-06-15"); val b = prestamo("b", 120_000, 0.0, 12.0, "2027-02-05"); val l = PayoffPlan.loans(listOf(a, b), hoy)
        assertEquals(LocalDate(2028, 1, 5), PayoffPlan.run(l)!!.end); assertEquals(LoanCalc.of(b)!!.endDate, PayoffPlan.run(l)!!.end)
    }

    /** El día de la cuota, esa cuota ya está descontada: no se cuenta otra vez. */
    @Test fun elDiaDeLaCuota() {
        val r = prestamo("a", 100_000, 0.0, 10.0, "2026-07-28"); val dia = LocalDate(2026, 12, 28); val l = PayoffPlan.loans(listOf(r), dia); val p = PayoffPlan.run(l)!!
        assertEquals(40_000, l.single().balance); assertEquals(4, l.single().left); assertEquals(4, p.months); assertEquals(LocalDate(2027, 4, 28), p.end)
        assertEquals(emptyList(), PayoffPlan.loans(listOf(r), LocalDate(2027, 4, 28)), "Con la última pagada ya no está")
    }

    /** Lo que se amortizó después de la última cuota ya no se debe; lo apuntado para más adelante, todavía sí. */
    @Test fun unaAmortizacionReciente() {
        val r = prestamo("a", 600_000, 0.0, 12.0, "2026-10-01").copy(entries = listOf(RecEntry("2027-01-05", 300_000, note = LoanEvents.EXTRA)))
        val l = PayoffPlan.loans(listOf(r), hoy).single(); assertEquals(100_000, l.balance); assertEquals(2, l.left)
        assertEquals(100_000, LoanInput.pending(r, LoanCalc.of(r)!!, hoy), "También en su ficha")
        val futura = r.copy(entries = listOf(RecEntry("2027-01-20", 300_000, note = LoanEvents.EXTRA))); val f = PayoffPlan.loans(listOf(futura), hoy).single()
        assertEquals(400_000, f.balance); assertEquals(8, f.left); assertEquals(8, PayoffPlan.run(listOf(f))!!.months)
        // El banco manda sobre lo de antes; una amortización posterior se resta de lo que dijo.
        val banco = r.copy(entries = listOf(RecEntry("2027-01-03", 350_000, note = LoanEvents.CHECK), RecEntry("2027-01-05", 100_000, note = LoanEvents.EXTRA)))
        assertEquals(250_000, LoanInput.pending(banco, LoanCalc.of(banco)!!, hoy)); assertEquals(250_000, PayoffPlan.loans(listOf(banco), hoy).single().balance)
    }

    /** Uno que empieza dentro de unos meses no recibe el extra ni genera intereses hasta entonces. */
    @Test fun unoQueAunNoHaEmpezado() {
        val r = prestamo("luego", 100_000, 6.0, 12.0, "2027-04-15"); val l = PayoffPlan.loans(listOf(r), hoy)
        assertEquals(LocalDate(2028, 3, 15), PayoffPlan.run(l)!!.end); assertEquals(LoanCalc.of(r)!!.endDate, PayoffPlan.run(l)!!.end)
        assertEquals(2, l.single().wait); assertEquals(14, PayoffPlan.run(l)!!.months, "Del 10-ene-2027 al 15-mar-2028"); assertEquals(LoanCalc.of(r)!!.totalInterest, PayoffPlan.run(l)!!.interest)
    }
}
