package com.allthis.ios

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Cycle
import com.allthis.ios.data.DailySummary
import com.allthis.ios.data.DataSearch
import com.allthis.ios.data.DaySummary
import com.allthis.ios.data.Doses
import com.allthis.ios.data.ErrandCalc
import com.allthis.ios.data.HabitCalc
import com.allthis.ios.data.LastTimes
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.Phone
import com.allthis.ios.data.Rec
import com.allthis.ios.data.RecordSpecs
import com.allthis.ios.data.ReminderPlan
import com.allthis.ios.data.RoutineDays
import com.allthis.ios.data.Store
import com.allthis.ios.data.SummaryKind
import com.allthis.ios.data.Tone
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Revisión campo a campo de las secciones de registros frente a Android (docs/IOS_RECORDS_REVIEW.md). */
class RegistrosRevisionTest {
    @get:Rule val rule = createComposeRule()

    @Before fun carpetaVacia() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-revision").toFile().path)
    }

    /** 7-dic-2026 es lunes. */
    private val lunes = LocalDate(2026, 12, 7)
    private fun at(h: Int, m: Int = 0, day: LocalDate = lunes) = LocalDateTime(day, LocalTime(h, m))
    private fun ids(d: AppData, now: LocalDateTime, prefix: String) = ReminderPlan.plan(d, now).map { it.id }.filter { it.startsWith(prefix) }

    // ---------------- Medicación ----------------

    @Test fun horasDeLasTomas() {
        assertEquals(listOf(LocalTime(8, 0), LocalTime(14, 30), LocalTime(22, 0)), Doses.parse("8, 14:30 y 22h"))
        assertEquals(emptyList(), Doses.parse("25:00"))
        assertEquals("08:00, 22:00", Doses.format(Doses.parse("22 y 8")))
    }

    @Test fun avisoEnCadaTomaSoloDuranteElTratamiento() {
        val med = Rec("m", "med", "Amoxicilina", place = "1 cápsula", date = "2026-12-07", endDate = "2026-12-08", extra = mapOf("times" to "8, 16"))
        val d = AppData(remindersOn = true, records = listOf(med))
        val plan = ReminderPlan.plan(d, at(10)).filter { it.id.startsWith("allthis.rec.m.dose.") }
        assertEquals(listOf(at(16), at(8, day = LocalDate(2026, 12, 8)), at(16, day = LocalDate(2026, 12, 8))), plan.map { it.at })
        assertEquals("Toma: Amoxicilina (1 cápsula)", plan.first().body)
        // Avisos apagados en la ficha, o tratamiento terminado: nada.
        assertTrue(ids(d.copy(records = listOf(med.copy(extra = med.extra + ("notify" to "No")))), at(10), "allthis.rec.m.dose.").isEmpty())
        assertTrue(ids(d, at(10, day = LocalDate(2026, 12, 9)), "allthis.rec.m.dose.").isEmpty())
        // Salud protegida: el aviso llega, pero sin decir el medicamento.
        val locked = ReminderPlan.plan(d.copy(lockedNodes = listOf("health.main")), at(10)).first { it.id.startsWith("allthis.rec.m.dose.") }
        assertEquals(NodeLock.hiddenBody("health.main"), locked.body)
    }

    @Test fun insigniaConLaProximaToma() {
        val med = Rec("m", "med", "Ibuprofeno", date = "2026-12-01", extra = mapOf("times" to "8, 16"))
        assertEquals("Pendiente hoy · próxima toma 16:00", RecordSpecs.medBadge(med, lunes, at(10)).text)
        assertEquals("Tomada hoy", RecordSpecs.medBadge(med.copy(history = listOf(lunes.toString())), lunes, at(10)).text)
        assertEquals("Empieza mañana", RecordSpecs.medBadge(med.copy(date = "2026-12-08"), lunes, at(10)).text)
        assertEquals("Terminado", RecordSpecs.medBadge(med.copy(endDate = "2026-12-06"), lunes, at(10)).text)
    }

    // ---------------- Rutinas ----------------

    @Test fun rutinaSoloLosDiasQueTocaYConRacha() {
        val finde = Rec("r", "routine", "Limpieza", note = "Aspirar\nBaño", extra = mapOf("days" to "Fines de semana", "time" to "10:00"))
        assertEquals("Hoy no toca", RecordSpecs.routines.badge(finde, lunes)!!.text)
        assertTrue(RoutineDays.isDue(finde, LocalDate(2026, 12, 12)))
        assertTrue(DailySummary.build(AppData(records = listOf(finde)), SummaryKind.MORNING, lunes).none { it.section.name == "ROUTINES" })

        val laborable = finde.copy(extra = mapOf("days" to "De lunes a viernes", "time" to "07:30"))
        val d = AppData(remindersOn = true, records = listOf(laborable))
        // 10-dic (plan 3.2 a): un aviso semanal que se repite solo por cada día que toca (antes, 3 días sueltos).
        assertEquals((1..5).map { "allthis.rec.r.routine.cada.0730.d$it" }, ids(d, at(6), "allthis.rec.r.routine.").sorted())
        // Hecha hoy y su hora no ha pasado: avisos sueltos sin el de hoy.
        assertEquals(listOf("allthis.rec.r.routine.2026-12-08", "allthis.rec.r.routine.2026-12-09"), ids(d.copy(records = listOf(laborable.copy(history = listOf("2026-12-07")))), at(6), "allthis.rec.r.routine."))
        // La racha salta el fin de semana (no tocaba).
        assertEquals(3, RoutineDays.streak(laborable.copy(history = listOf("2026-12-03", "2026-12-04", "2026-12-07")), lunes))
        assertEquals(2, RoutineDays.streak(laborable.copy(history = listOf("2026-12-03", "2026-12-04")), lunes))
    }

    // ---------------- Última vez ----------------

    @Test fun ultimaVezTocaProntoYYaToca() {
        assertEquals("Hace 3 semanas", LastTimes.since(LocalDate(2026, 11, 16), lunes))
        assertEquals("Hace 1 año y 2 meses", LastTimes.since(LocalDate(2025, 10, 7), lunes))
        assertEquals("Hoy", LastTimes.since(lunes, lunes))
        val r = Rec("l", "lasttime", "Cambiar el filtro", everyDays = 30)
        assertEquals("Toca pronto · en 3 días", RecordSpecs.lastTime.badge(r.copy(date = "2026-11-10"), lunes)!!.text)
        assertEquals(Tone.BAD, RecordSpecs.lastTime.badge(r.copy(date = "2026-11-01"), lunes)!!.tone)
        assertEquals(Tone.GOOD, RecordSpecs.lastTime.badge(r.copy(date = "2026-12-01"), lunes)!!.tone)
        assertEquals("Nunca registrado", RecordSpecs.lastTime.badge(r, lunes)!!.text)
        assertEquals(10, LastTimes.averageDays(r.copy(date = "2026-11-21", history = listOf("2026-11-01", "2026-11-11", "2026-11-21"))))
        // Lo atrasado se avisa hoy (antes el aviso caía en el pasado y se perdía).
        assertEquals("2026-12-07" to "Ya toca: Cambiar el filtro", RecordSpecs.lastTime.reminder(r.copy(date = "2026-11-01"), lunes))
    }

    @Test fun riegoAtrasadoONuncaRegadaAvisaHoy() {
        val p = Rec("p", "plant", "Potus", everyDays = 3)
        assertEquals("2026-12-07" to "Toca regar: Potus", RecordSpecs.plants.reminder(p, lunes))
        assertEquals("2026-12-07" to "Toca regar: Potus", RecordSpecs.plants.reminder(p.copy(date = "2026-11-20"), lunes))
        assertEquals("2026-12-09" to "Toca regar: Potus", RecordSpecs.plants.reminder(p.copy(date = "2026-12-06"), lunes))
    }

    // ---------------- Gestiones ----------------

    @Test fun gestionSinRespuestaYPrioridad() {
        val e = Rec("e", "errand", "Reclamación de la luz", status = "Presentada", extra = mapOf("sent" to "2026-11-20", "respDays" to "15"))
        assertEquals("2026-12-05", ErrandCalc.noResponseDay(e))
        val b = RecordSpecs.errands.badge(e, lunes)!!
        assertEquals(Tone.WARN, b.tone)
        assertTrue(b.text.startsWith("Sin respuesta"))
        assertNull(ErrandCalc.noResponseDay(e.copy(status = "Resuelta")))
        val d = AppData(remindersOn = true, records = listOf(e))
        assertEquals(listOf("allthis.rec.e.noresp"), ids(d, at(7), "allthis.rec.e."))
        assertTrue(DailySummary.build(d, SummaryKind.MORNING, lunes).flatMap { it.lines }.contains("Sin respuesta: Reclamación de la luz"))
        // Plazo cercano manda sobre «sin respuesta»; la prioridad alta va primero.
        assertEquals(Tone.WARN, RecordSpecs.errands.badge(e.copy(date = "2026-12-10"), lunes)!!.tone)
        assertTrue(RecordSpecs.errands.badge(e.copy(date = "2026-12-10"), lunes)!!.text.startsWith("Plazo"))
        val alta = Rec("a", "errand", "Renovar DNI", extra = mapOf("priority" to "Alta"))
        assertTrue(RecordSpecs.errands.sortKey(alta, lunes) < RecordSpecs.errands.sortKey(e, lunes))
        assertTrue(RecordSpecs.errands.sortKey(e, lunes) < RecordSpecs.errands.sortKey(e.copy(status = "Cancelada"), lunes))
    }

    // ---------------- Hábitos y objetivos ----------------

    @Test fun habitosMejorRachaYSemana() {
        val h = listOf("2026-12-01", "2026-12-02", "2026-12-03", "2026-12-05", "2026-12-06")
        assertEquals(3, HabitCalc.best(h))
        assertEquals(5, HabitCalc.doneInLast(h, lunes))
        assertEquals(100, HabitCalc.percent(12.0, 10.0))
        val goal = Rec("g", "goal", "Leer 20 libros", number = 5.0, target = 20.0, date = "2026-12-01")
        assertEquals(Tone.BAD, RecordSpecs.goals.badge(goal, lunes)!!.tone)
    }

    // ---------------- Familia ----------------

    @Test fun cumpleanosConEdadY29DeFebrero() {
        val p = Rec("c", "person", "Lucía", status = "Cumpleaños", date = "2000-02-29")
        assertEquals("2027-02-28" to "Cumpleaños: Lucía (cumple 27)", RecordSpecs.people.reminder(p, lunes))
        assertEquals("Cumple 27 · en 83 días", RecordSpecs.people.badge(p, lunes)!!.text)
        // Antes el aviso usaba la fecha de nacimiento (en el pasado) y no llegaba nunca.
        val d = AppData(remindersOn = true, records = listOf(p.copy(date = "1990-12-09")))
        val r = ReminderPlan.plan(d, at(7)).single { it.id == "allthis.rec.c" }
        assertEquals(at(9, day = LocalDate(2026, 12, 9)), r.at)
        assertEquals("Cumpleaños: Lucía (cumple 36)", r.body)
    }

    // ---------------- Despensa ----------------

    @Test fun despensaCaducaHoyAvisaHoy() {
        val y = Rec("y", "pantry", "Yogur", endDate = "2026-12-07")
        assertEquals("2026-12-07" to "Hoy caduca: Yogur", RecordSpecs.pantry.reminder(y, lunes))
        assertNull(RecordSpecs.pantry.reminder(y.copy(endDate = "2026-12-06"), lunes))
        assertEquals("2026-12-09" to "Mañana caduca: Yogur", RecordSpecs.pantry.reminder(y.copy(endDate = "2026-12-10"), lunes))
        assertEquals(Tone.WARN, RecordSpecs.pantry.badge(y.copy(endDate = "2026-12-10"), lunes)!!.tone) // 3 días, como en Android
    }

    // ---------------- Ciclo ----------------

    private val reglas = listOf("2026-09-01", "2026-09-29", "2026-10-27", "2026-11-24").map { Rec(it, "period", "", date = it, number = 4.0) }

    @Test fun cicloConDiaFertilYRetraso() {
        val f = Cycle.forecast(reglas, lunes)!!
        assertTrue(f.fromHistory)
        assertEquals(LocalDate(2026, 12, 22), f.nextStart)
        assertEquals(14, f.cycleDay)
        assertEquals(4, f.periodLength)
        assertEquals(LocalDate(2026, 12, 3), f.fertileStart)
        assertEquals(LocalDate(2026, 12, 9), f.fertileEnd)
        val tarde = Cycle.forecast(reglas.take(2).map { it.copy(date = it.date!!.replace("09-", "10-")) }, lunes)!!
        assertFalse(tarde.fromHistory) // un solo ciclo completo: 28 días por defecto
        assertEquals(11, tarde.lateDays)
        assertEquals(lunes, tarde.nextStart)
        assertTrue(Cycle.summary(reglas, lunes)!!.contains("No sirve como método anticonceptivo"))
    }

    @Test fun avisoDelCicloApagadoYDiscreto() {
        val d = AppData(remindersOn = true, records = reglas)
        assertTrue(ids(d, at(7), "allthis.cycle").isEmpty())
        val on = ReminderPlan.plan(d.copy(cycleReminder = true), at(7)).single { it.id.startsWith("allthis.cycle") }
        assertEquals(at(9, day = LocalDate(2026, 12, 21)), on.at)
        assertEquals("Recordatorio de AllThis", on.body)
        assertEquals("Tu periodo podría empezar mañana", ReminderPlan.plan(d.copy(cycleReminder = true, cycleReminderSay = true), at(7)).single { it.id.startsWith("allthis.cycle") }.body)
    }

    // ---------------- Privacidad ----------------

    @Test fun saludCicloFichaYAparcamientoFueraDelBuscadorYDelResumen() {
        val d = AppData(records = listOf(
            Rec("e1", "emergency", "Penicilina", status = "Alergia"),
            Rec("p1", "period", "Regla dolorosa", date = "2026-12-01"),
            Rec("m1", "med", "Ibuprofeno", date = "2026-12-01", extra = mapOf("times" to "9")),
            Rec("a1", "appointment", "Dermatólogo", date = "2026-12-08"),
            Rec("k1", "parking", "Calle Mayor", date = "2026-12-07"),
            Rec("pl", "plant", "Potus", everyDays = 3),
        ))
        listOf("penicilina", "regla", "ibuprofeno", "dermatologo", "mayor").forEach { q -> assertTrue(DataSearch.search(d, q).isEmpty(), q) }
        assertEquals(listOf("pl"), DataSearch.search(d, "potus").map { it.id })
        val all = (DailySummary.build(d, SummaryKind.MORNING, lunes) + DailySummary.build(d, SummaryKind.EVENING, lunes)).flatMap { it.lines }.joinToString(" ") +
            DaySummary.of(d, lunes).text()
        listOf("Penicilina", "Regla", "Ibuprofeno", "Dermatólogo").forEach { assertFalse(all.contains(it), it) }
    }

    // ---------------- Ficha de emergencia ----------------

    @Test fun fichaEnElOrdenDeAndroidYTelefono() {
        val l = listOf(Rec("1", "emergency", "Mamá", status = "Contacto de emergencia"), Rec("2", "emergency", "0+", status = "Grupo sanguíneo"), Rec("3", "emergency", "Polen", status = "Alergia"))
        assertEquals(listOf("0+", "Polen", "Mamá"), l.sortedBy { RecordSpecs.emergency.sortKey(it, lunes) }.map { it.title })
        assertEquals("612345678", Phone.dialable("612 34 56 78"))
        assertNull(Phone.dialable("—"))
    }

    // ---------------- Pantallas ----------------

    @Test fun horasDeLasTomasSeGuardanDesdeElFormulario() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.RecordEdit("med", null)) }
        rule.onNodeWithTag("campo-title").performTextInput("Ibuprofeno")
        rule.onNodeWithTag("campo-extra-times").performTextInput("8, 20")
        rule.onNodeWithTag("guardar-registro").assertIsDisplayed().performClick()
        rule.waitForIdle()
        val r = Store().data.value.records.single()
        assertEquals("8, 20", r.extra["times"])
    }

    @Test fun editarUnCampoExtraNoBorraLoDemas() {
        val store = Store()
        val id = store.saveRec(Rec("", "med", "Ibuprofeno", extra = mapOf("times" to "8", "otro" to "se queda")))
        rule.setContent { AllThisIosApp(store, Screen.RecordEdit("med", id)) }
        rule.onNodeWithTag("tomas").assertExists()
        rule.onNodeWithTag("campo-extra-times").performTextReplacement("8 y 20")
        rule.onNodeWithTag("guardar-registro").assertIsDisplayed().performClick()
        rule.waitForIdle()
        assertEquals(mapOf("times" to "8 y 20", "otro" to "se queda"), Store().data.value.records.single().extra)
    }

    @Test fun activarElAvisoDelCiclo() {
        val store = Store()
        store.saveRec(Rec("", "period", "", date = "2026-11-24"))
        rule.setContent { AllThisIosApp(store, Screen.Records("health.cycle")) }
        rule.onNodeWithTag("ciclo-aviso-on").performClick()
        rule.waitForIdle()
        assertTrue(Store().data.value.cycleReminder)
        assertFalse(Store().data.value.cycleReminderSay)
    }
}
