package com.allthis.ios

import com.allthis.ios.data.AppData
import com.allthis.ios.data.CycleDays
import com.allthis.ios.data.CycleDiary
import com.allthis.ios.data.CycleExportOptions
import com.allthis.ios.data.CycleInsights
import com.allthis.ios.data.CycleIntimacy
import com.allthis.ios.data.CycleIrregular
import com.allthis.ios.data.CycleReport
import com.allthis.ios.data.CycleTestAdvice
import com.allthis.ios.data.Rec
import com.allthis.ios.data.Store
import com.allthis.ios.data.eraseCycleData
import kotlinx.datetime.LocalDate
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Fase 7: relaciones, pruebas y orientación. Lo registrado y lo estimado no se mezclan, y nada se filtra al informe sin elegirlo. */
class CicloIntimoTest {
    private fun d(s: String) = LocalDate.parse(s)
    private fun regla(s: String) = Rec(id = "p$s", kind = "period", title = "", date = s, number = 5.0)
    private fun dia(s: String, e: CycleDiary.Entry) = CycleDiary.apply(null, s, e)!!.copy(id = "d$s")
    /** Ciclos de 28 días: próxima regla, el 1-dic. */
    private val regular = listOf(regla("2026-08-11"), regla("2026-09-08"), regla("2026-10-06"), regla("2026-11-03"))
    /** Ciclos de 24 a 35 días. */
    private val irregular = listOf(regla("2026-08-01"), regla("2026-09-05"), regla("2026-09-29"), regla("2026-11-01"))
    private val sin = CycleDiary.Entry(sex = true, protection = "Sin protección")

    @Before fun limpio() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-ciclo-intimo").toFile().path) }

    private fun consejo(l: List<Rec>, hoy: String, embarazo: Boolean = false) = CycleTestAdvice.of(l, d(hoy), CycleInsights.of(l, d(hoy)), embarazo)

    @Test fun lasPruebasSeGuardanYNoBorranNada() {
        val previo = Rec(id = "x", kind = "cycleday", title = "", date = "2026-11-10", extra = mapOf("deAndroid" to "1"))
        val r = CycleDiary.apply(previo, "2026-11-10", CycleDiary.entryOf(previo).copy(pregTest = "Negativa", ovTest = "Positiva"))!!
        assertEquals("1", r.extra["deAndroid"])
        assertEquals("Negativa" to "Positiva", CycleDiary.entryOf(r).let { it.pregTest to it.ovTest })
        assertFalse(CycleDiary.isEmpty(CycleDiary.Entry(pregTest = "Negativa")))
        assertFalse("rueba" in CycleDiary.summary(r))
        // Un día antiguo, sin pruebas, se lee y se guarda igual.
        assertEquals(previo.extra, CycleDiary.apply(previo, "2026-11-10", CycleDiary.entryOf(previo))!!.extra)
    }

    @Test fun ultimaRelacionEHistorial() {
        val l = listOf(dia("2026-11-10", sin), dia("2026-11-15", sin.copy(protection = "Con protección")), dia("2026-11-12", CycleDiary.Entry(sex = true)))
        assertTrue("con protección" in CycleIntimacy.lastText(l, d("2026-11-16"))!!)
        // Sin anotar no cuenta como protegida.
        assertEquals(d("2026-11-12"), CycleIntimacy.lastUnprotected(l, d("2026-11-16"))!!.date)
        assertTrue("3 (con protección 1, sin protección 1, sin anotar 1)" in CycleIntimacy.countText(l, d("2026-11-16"))!!)
        assertNull(CycleIntimacy.lastText(emptyList(), d("2026-11-16")))
    }

    @Test fun cuandoHacerseLaPrueba() {
        assertNull(consejo(regular, "2026-11-20"))
        // Ciclo regular: desde el primer día de retraso.
        assertEquals(d("2026-12-01"), consejo(regular + dia("2026-11-16", sin), "2026-11-20")!!.from)
        // Irregular: 21 días desde la última relación sin protección.
        assertEquals(d("2026-12-07"), consejo(irregular + dia("2026-11-16", sin), "2026-11-20")!!.from)
        // Con retraso, aunque no haya relaciones anotadas.
        assertEquals(d("2026-12-01"), consejo(regular, "2026-12-04")!!.from)
        val una = regular + dia("2026-12-03", CycleDiary.Entry(pregTest = "Negativa"))
        assertEquals(d("2026-12-06"), consejo(una, "2026-12-04")!!.from)
        assertTrue("médico" in consejo(una + dia("2026-12-08", CycleDiary.Entry(pregTest = "Negativa")), "2026-12-09")!!.text)
        assertTrue("positiva" in consejo(regular + dia("2026-12-03", CycleDiary.Entry(pregTest = "Positiva")), "2026-12-04")!!.title)
        assertNull(consejo(regular, "2026-12-04", embarazo = true))
        // Una prueba de un ciclo anterior no cuenta para este.
        assertNull(consejo(regular + dia("2026-10-20", CycleDiary.Entry(pregTest = "Positiva")), "2026-11-20"))
    }

    @Test fun margenConCiclosIrregulares() {
        assertNull(CycleIrregular.of(CycleInsights.of(regular, d("2026-11-20"))!!))
        val w = CycleIrregular.of(CycleInsights.of(irregular, d("2026-11-10"))!!)!!
        assertEquals(listOf(d("2026-11-25"), d("2026-12-06")), listOf(w.periodStart, w.periodEnd))
        assertEquals(listOf(d("2026-11-06"), d("2026-11-23")), listOf(w.fertileStart, w.fertileEnd))
    }

    @Test fun elInformeSoloLlevaLoIntimoSiSeElige() {
        val l = regular + dia("2026-11-16", sin.copy(pregTest = "Negativa"))
        fun texto(o: CycleExportOptions) = CycleReport.text(CycleReport.doc(l, d("2026-11-20"), o))
        assertFalse("prueba" in texto(CycleExportOptions())); assertFalse("relaciones" in texto(CycleExportOptions()))
        assertTrue("prueba de embarazo: negativa" in texto(CycleExportOptions(intimacy = true)))
    }

    @Test fun borrarTodoSoloBorraElCiclo() {
        val s = Store()
        s.addTask("Se queda", null)
        s.saveRec(Rec(id = "", kind = "plant", title = "Ficus"))
        regular.forEach { s.saveRec(it) }
        s.deleteRec(s.data.value.records.first { it.kind == "period" }.id)
        s.deleteTask(s.data.value.tasks.single().id)
        assertEquals(2, s.data.value.trash.size)
        s.update { it.copy(cycleMethod = "DIU", cyclePill = true) }
        s.eraseCycleData()
        val a = Store().data.value
        assertEquals(listOf("plant"), a.records.map { it.kind })
        assertEquals(1, a.trash.size)
        assertEquals(AppData().cycleMethod to false, a.cycleMethod to a.cyclePill)
        assertNotNull(CycleDays.flows)
    }
}
