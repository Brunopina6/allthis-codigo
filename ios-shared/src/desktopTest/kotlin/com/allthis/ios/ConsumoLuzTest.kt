package com.allthis.ios

import com.allthis.ios.data.Electricity
import com.allthis.ios.data.LightUse
import com.allthis.ios.data.LightUse.Period
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** El archivo de consumo de la luz contra el PVPC, con consumos, precios y CUPS inventados. */
class ConsumoLuzTest {
    private val cups = "ES0000INVENTADO"
    /** Un día numerado como Datadis: de 01:00 a 24:00, cada hora por su final. */
    private fun dia(fecha: String, horas: IntRange = 1..24, kwh: (Int) -> String = { "0,100" }) = horas.joinToString("\n") { "$cups;$fecha;${it.toString().padStart(2, '0')}:00;${kwh(it)};Real" }
    private val cab = "cups;fecha;hora;consumo_kWh;metodoObtencion\n"
    /** Precios inventados: la hora n cuesta n céntimos. [reloj]: las horas del día, con la repetida o sin la que falta. */
    private fun precios(reloj: List<Int> = (0..23).toList()) = reloj.mapIndexed { i, h -> Electricity.Hour(h, i * 3_600_000L, (i + 1) / 100.0) }
    private fun casi(a: Double, b: Double) = assertTrue(kotlin.math.abs(a - b) < 1e-9, "$a != $b")

    @Test fun leeElDiaYNoSeQuedaElCups() {
        val r = LightUse.parse(cab + dia("2026/12/16") { if (it == 1) "1,5" else "0,100" })
        assertNull(r.error); assertEquals(24, r.slots.size); assertEquals(0, r.slots[0].start); casi(1.5, r.slots[0].kwh); assertEquals("2026-12-16", r.from)
        assertTrue(cups !in r.toString())
        // La hora 1 es de 0 a 1: 1,5 × 0,01 €; las demás, 0,1 × (0,02 + … + 0,24).
        val c = LightUse.cost(r, mapOf("2026-12-16" to precios()))
        casi(1.5 * 0.01 + 0.1 * 2.99, c.pvpc); assertEquals(24, c.hours); assertEquals(0, c.unpriced)
        casi(0.8, c.kwh.getValue(Period.PEAK)); casi(0.8, c.kwh.getValue(Period.FLAT)); casi(2.2, c.kwh.getValue(Period.VALLEY)); casi(c.total * 0.2, c.at(Period.entries.associateWith { 0.2 }))
    }

    @Test fun otrasColumnasYOtrosNumeros() {
        val e = LightUse.parse("CUPS;Fecha;Hora;AS_KWh;AE_kWh;REAL/ESTIMADO\n" + (1..24).joinToString("\n") { "$cups;16/12/2026;$it;9;0,250;${if (it < 4) "E" else "R"}" })
        casi(6.0, e.kwh); assertEquals(3, e.estimated); assertEquals(0, e.slots.first().start)
        val i = LightUse.parse("date,time,consumptionKWh\n" + (0..23).joinToString("\n") { "2026-12-16,$it:00,0.25" })
        casi(6.0, i.kwh); assertEquals(0, i.slots.first().start)
        val w = LightUse.parse("Titular inventado\n\"Fecha\"\t\"Hora\"\t\"Consumo (Wh)\"\n" + (1..24).joinToString("\n") { "16/12/2026\t$it\t250" })
        casi(6.0, w.kwh); assertTrue(!w.unitGuessed)
        assertTrue(LightUse.parse("Fecha;Hora;Consumo\n16/12/2026;24;0,5").unitGuessed)
        val latin = (cab.replace("metodo", "Método") + dia("2026/12/16")).toByteArray(Charsets.ISO_8859_1)
        assertEquals(24, LightUse.read(latin).slots.size)
    }

    @Test fun loDudosoSeDice() {
        fun mal(t: String, dice: String) = assertTrue(dice in assertNotNull(LightUse.parse(t).error), LightUse.parse(t).toString())
        mal("", "vacío"); mal("hola\nadiós", "No se reconocen"); mal("Fecha;Consumo_kWh\n16/12/2026;3", "por horas")
        mal(cab + dia("2026/12/16", 5..9), "empiezan en 0 o en 1"); mal(cab + dia("2026/12/16", 0..24), "empiezan en 0 o en 1")
        mal(cab + "$cups;2026/12/16;00:15;0,1;Real", "cuartos"); mal(cab + dia("2026/12/16") + "\nES1111OTRO;2026/12/16;01:00;0,1;Real", "varios suministros")
        mal("Fecha;Hora;Energía reactiva (kVArh);Energía generada kWh\n16/12/2026;24;1;1", "No se reconocen")
        assertTrue("Excel" in LightUse.read(byteArrayOf(80, 75, 3, 4, 0)).error!!)
        val r = LightUse.parse(cab + dia("2026/12/16") { if (it == 7) "-1" else if (it == 8) "" else "0,1" }); assertNull(r.error); assertEquals(2, r.skipped); assertEquals(22, r.slots.size)
    }

    @Test fun numeros() {
        for ((t, v) in listOf("0,123" to 0.123, "0.123" to 0.123, "1.234,5" to 1234.5, "1,234.5" to 1234.5, ",5" to 0.5, "2" to 2.0)) casi(v, LightUse.number(t)!!)
        for (t in listOf("", "-1", "1e3", "NaN", "1.2.3", "a")) assertNull(LightUse.number(t), t)
        assertEquals("1.234,5 kWh", LightUse.kwhText(1234.46)); assertEquals("0,0 kWh", LightUse.kwhText(0.0))
    }

    /** 25-oct-2026, de 25 horas: contado seguido (1–25) o con la hora del reloj repetida. Y 29-mar-2026, de 23. */
    @Test fun elCambioDeHora() {
        val largo = mapOf("2026-10-25" to precios(listOf(0, 1, 2) + (2..23)))
        val seguido = LightUse.cost(LightUse.parse(cab + dia("2026/10/25", 1..25)), largo)
        val filas = dia("2026/10/25").lines(); val repetido = LightUse.cost(LightUse.parse(cab + (filas.take(3) + filas[2] + filas.drop(3)).joinToString("\n")), largo)
        for (c in listOf(seguido, repetido)) { assertEquals(25, c.hours); assertEquals(0, c.unpriced); casi(0.1 * 3.25, c.pvpc) }
        val corto = mapOf("2026-03-29" to precios(listOf(0, 1) + (3..23))); val otro = "\n" + dia("2026/03/30")
        val a = LightUse.cost(LightUse.parse(cab + dia("2026/03/29", 1..23) + otro), corto)
        val b = LightUse.cost(LightUse.parse(cab + (dia("2026/03/29").lines() - dia("2026/03/29").lines()[2]).joinToString("\n") + otro), corto)
        for (c in listOf(a, b)) { assertEquals(23, c.hours); assertEquals(24, c.unpriced); casi(0.1 * 2.76, c.pvpc) }
    }

    @Test fun loRepetidoNoSeCobraDosVeces() {
        val r = LightUse.parse(cab + dia("2026/12/16") + "\n" + dia("2026/12/16")); val c = LightUse.cost(r, mapOf("2026-12-16" to precios()))
        assertEquals(24, c.hours); assertEquals(24, r.repeated); casi(0.3, c.pvpc)
    }

    @Test fun loRepetidoTampocoSumaEnElTotal() {
        val r = LightUse.parse(cab + dia("2026/12/16") + "\n" + dia("2026/12/16")); assertEquals(24, r.slots.size); casi(2.4, r.kwh)
        val largo = LightUse.parse(cab + dia("2026/10/25", 1..25) + "\n" + dia("2026/10/25", 1..25)); assertEquals(25, largo.slots.size)
    }

    @Test fun enWhElPuntoPuedeSerDeMiles() {
        fun wh(vararg v: String) = LightUse.parse("Fecha;Hora;Consumo (Wh)\n" + v.withIndex().joinToString("\n") { (i, x) -> "16/12/2026;${24 - i};$x" }).kwh
        casi(1.484, wh("250", "1.234")); casi(1.484, wh("250", "1,234")); casi(0.2505, wh("250,5")); casi(0.25, wh("250,000")); casi(0.000123, wh("0,123"))
    }

    /** Desde 0, el día de 25 horas llega hasta la 24. */
    @Test fun contadoDesdeCeroConElCambioDeHora() {
        val r = LightUse.parse(cab + dia("2026/10/24", 0..23) + "\n" + dia("2026/10/25", 0..24)); assertNull(r.error); assertEquals(49, r.slots.size); assertEquals(24, r.slots.last().start)
    }

    @Test fun periodosDelBoe() {
        fun p(m: Int, d: Int, h: Int, y: Int = 2026) = LightUse.period(LocalDate(y, m, d), h)
        assertEquals("VVVVVVVVLLPPPPLLLLPPPPLL", (0..23).joinToString("") { when (p(12, 16, it)) { Period.PEAK -> "P"; Period.FLAT -> "L"; Period.VALLEY -> "V" } })
        for ((m, d) in listOf(12 to 19, 12 to 20, 1 to 6, 1 to 1, 5 to 1, 10 to 12, 12 to 8, 12 to 25)) assertEquals(Period.VALLEY, p(m, d, 11), "$d/$m")
        assertEquals(Period.PEAK, p(4, 3, 11), "El Viernes Santo no tiene fecha fija")
    }

    @Test fun tramosQueReeAcepta() {
        fun leido(vararg f: LocalDate) = LightUse.Read(f.map { LightUse.Slot(it.toString(), 0, 1.0) })
        val ini = LocalDate(2025, 12, 1); val b = LightUse.blocks(leido(*Array(365) { ini.plus(it, DateTimeUnit.DAY) }))
        assertEquals(13, b.size); assertTrue(b.all { it.first.daysUntil(it.second) < 30 }); assertEquals(ini, b.first().first); assertEquals(ini.plus(364, DateTimeUnit.DAY), b.last().second)
        assertEquals(365, b.sumOf { it.first.daysUntil(it.second) + 1 })
        assertEquals(2, LightUse.blocks(leido(LocalDate(2026, 1, 1), LocalDate(2026, 11, 1))).size)
        assertEquals(1, LightUse.blocks(leido(LocalDate(2021, 5, 31), LocalDate(2021, 6, 1))).size); assertEquals(1, LightUse.blocks(leido(LocalDate(2022, 1, 1), LocalDate(2026, 1, 1))).size)
        assertTrue("start_date=2025-12-01T00:00&end_date=2025-12-30T23:59" in LightUse.url(b.first()))
    }
}
