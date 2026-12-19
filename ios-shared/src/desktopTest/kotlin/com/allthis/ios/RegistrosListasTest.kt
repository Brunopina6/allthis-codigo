package com.allthis.ios

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Appointments
import com.allthis.ios.data.CycleDays
import com.allthis.ios.data.DailySummary
import com.allthis.ios.data.DataSearch
import com.allthis.ios.data.Format
import com.allthis.ios.data.InventoryFields
import com.allthis.ios.data.LastTimeEvery
import com.allthis.ios.data.LastTimes
import com.allthis.ios.data.LocalFiles
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.PackItem
import com.allthis.ios.data.PetEvent
import com.allthis.ios.data.PetEvents
import com.allthis.ios.data.Rec
import com.allthis.ios.data.RecordSpecs
import com.allthis.ios.data.ReminderPlan
import com.allthis.ios.data.RoutineSteps
import com.allthis.ios.data.Store
import com.allthis.ios.data.SummaryKind
import com.allthis.ios.data.Supplies
import com.allthis.ios.data.Tone
import com.allthis.ios.data.TripPlan
import com.allthis.ios.data.TripStop
import com.allthis.ios.data.addPackItem
import com.allthis.ios.data.saveTripStop
import com.allthis.ios.data.togglePackItem
import com.allthis.ios.data.toggleRoutineStep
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

/** Lo que la revisión de registros dejó pendiente (docs/IOS_RECORDS_REVIEW.md): listas, horas, insistencia y periodos. */
class RegistrosListasTest {
    @get:Rule val rule = createComposeRule()

    @Before fun carpetaVacia() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-listas").toFile().path)
    }

    /** 7-dic-2026 es lunes. */
    private val lunes = LocalDate(2026, 12, 7)
    private fun at(h: Int, m: Int = 0, day: LocalDate = lunes) = LocalDateTime(day, LocalTime(h, m))
    private fun plan(d: AppData, now: LocalDateTime, prefix: String) = ReminderPlan.plan(d.copy(remindersOn = true), now).filter { it.id.startsWith(prefix) }

    // ---------------- Viajes ----------------

    @Test fun equipajeConCasillasEItinerarioPorDiaYHora() {
        assertEquals(LocalTime(9, 30), TripPlan.parseTime("9.30"))
        assertEquals(LocalTime(21, 5), TripPlan.parseTime("21h05"))
        assertNull(TripPlan.parseTime("mañana"))
        val store = Store()
        val id = store.saveRec(Rec("", "trip", "Lisboa", date = "2026-12-20", endDate = "2026-12-23"))
        store.addPackItem(id, "Cargador"); store.addPackItem(id, "cargador"); store.addPackItem(id, "Pasaporte")
        store.togglePackItem(id, 1)
        val r1 = store.data.value.records.single()
        assertEquals(listOf(PackItem("Cargador"), PackItem("Pasaporte", true)), TripPlan.pack(r1))
        assertTrue(RecordSpecs.trips.subtitle(r1).contains("equipaje 1 de 2"))
        store.saveTripStop(id, TripStop("", "2026-12-21", "17:00", "Alfama"))
        store.saveTripStop(id, TripStop("", "2026-12-21", "9.30", "Tranvía 28", "Martim Moniz"))
        store.saveTripStop(id, TripStop("", "2026-12-21", "", "Cena"))
        store.saveTripStop(id, TripStop("", "2026-12-20", "8:15", "Vuelo"))
        val r = store.data.value.records.single()
        val days = TripPlan.byDay(TripPlan.stops(r))
        assertEquals(listOf("2026-12-20", "2026-12-21"), days.map { it.first })
        assertEquals(listOf("Tranvía 28", "Alfama", "Cena"), days[1].second.map { it.title })
        assertEquals("09:30", days[1].second.first().time)
        assertEquals(2, TripPlan.dayNumber(r.date, "2026-12-21"))
        // Lo que se guarda en el viaje también se encuentra en el buscador.
        assertEquals(listOf(id), DataSearch.search(store.data.value, "pasaporte").map { it.id })
    }

    @Test fun avisoDeLasParadasSoloSiSePide() {
        val stops = (1..8).map { TripStop("s$it", "2026-12-08", "${9 + it}:00", "Parada $it", "Sitio $it") } + TripStop("lejos", "2027-02-01", "10:00", "Muy lejos")
        val trip = TripPlan.withStops(Rec("t", "trip", "Oporto"), stops)
        val d = AppData(records = listOf(trip))
        assertTrue(plan(d, at(8), "allthis.rec.t.stop").isEmpty(), "sin aviso por defecto, como Android")
        val on = AppData(records = listOf(trip.copy(extra = trip.extra + (TripPlan.REMIND to "30 min antes"))))
        val l = plan(on, at(8), "allthis.rec.t.stop")
        assertEquals(TripPlan.MAX_REMINDERS, l.size)
        assertEquals(at(9, 30, LocalDate(2026, 12, 8)), l.first().at)
        assertEquals("Oporto: Parada 1 a las 10:00 (Sitio 1)", l.first().body)
        val locked = plan(on.copy(lockedNodes = listOf("travel.trips")), at(8), "allthis.rec.t.stop")
        assertEquals(NodeLock.hiddenBody("travel.trips"), locked.first().body)
    }

    @Test fun viajeAntiguoConEquipajeEnLaNotaSePasaALaLista() {
        val file = "datos-viaje.json"
        LocalFiles.write(file, """{"records":[{"id":"t","kind":"trip","title":"Roma","note":"Reserva 123\n☑ Cargador\n☐ Pasaporte"}]}""")
        val r = Store(file).data.value.records.single()
        assertEquals(listOf(PackItem("Cargador", true), PackItem("Pasaporte")), TripPlan.pack(r))
        assertEquals("Reserva 123", r.note)
    }

    // ---------------- Citas médicas ----------------

    @Test fun citaMedicaConHoraYAvisoMinutosAntes() {
        val base = Rec("a", "appointment", "Dermatólogo", date = "2026-12-09", place = "Centro de salud", extra = mapOf(Appointments.TIME to "10:30"))
        // Por defecto, como antes y como Android: un día antes (a la misma hora si la cita tiene hora).
        assertEquals(at(10, 30, LocalDate(2026, 12, 8)), Appointments.reminderAt(base, 9))
        val hour = base.copy(extra = base.extra + (Appointments.REMIND to "1 hora antes"))
        assertEquals(at(9, 30, LocalDate(2026, 12, 9)), Appointments.reminderAt(hour, 9))
        assertNull(Appointments.reminderAt(base.copy(extra = base.extra + (Appointments.REMIND to "Sin aviso")), 9))
        // Sin hora: el día antes a la hora de los avisos.
        assertEquals(at(9, 0, LocalDate(2026, 12, 8)), Appointments.reminderAt(base.copy(extra = emptyMap()), 9))
        val p = plan(AppData(records = listOf(hour)), at(8), "allthis.rec.a").single()
        assertEquals("Cita de Dermatólogo hoy a las 10:30 (Centro de salud)", p.body)
        val hidden = plan(AppData(records = listOf(hour), lockedNodes = listOf("health.main")), at(8), "allthis.rec.a").single()
        assertEquals(NodeLock.hiddenBody("health.main"), hidden.body)
        assertFalse(hidden.body.contains("Dermatólogo"))
        // Sigue fuera del buscador.
        assertTrue(DataSearch.search(AppData(records = listOf(hour)), "dermatologo").isEmpty())
        assertEquals(Tone.WARN, RecordSpecs.appointments.badge(hour, lunes)?.tone)
        assertEquals("Mañana a las 10:30", RecordSpecs.appointments.badge(hour, LocalDate(2026, 12, 8))?.text)
    }

    @Test fun citaImportadaConHoraEnElCentroSePasaASuCampo() {
        val file = "datos-cita.json"
        LocalFiles.write(file, """{"records":[{"id":"a","kind":"appointment","title":"Dentista","place":"Clínica Sol · 09:15"},{"id":"b","kind":"appointment","title":"Otra","place":"Centro, por la tarde"}]}""")
        val l = Store(file).data.value.records
        assertEquals("Clínica Sol" to "09:15", l[0].place to l[0].extra[Appointments.TIME])
        assertEquals("Centro, por la tarde", l[1].place)
        assertNull(l[1].extra[Appointments.TIME])
    }

    // ---------------- Rutinas ----------------

    @Test fun pasosSueltosDeUnaRutina() {
        val store = Store()
        val today = Format.today()
        val id = store.saveRec(Rec("", "routine", "Mañana", note = "Beber agua\n\nHacer la cama\nRevisar la agenda"))
        store.toggleRoutineStep(id, 0, today); store.toggleRoutineStep(id, 2, today)
        var r = store.data.value.records.single()
        assertEquals(setOf(0, 2), RoutineSteps.done(r, today))
        assertFalse(today.toString() in r.history)
        assertTrue(RecordSpecs.routines.badge(r, today)!!.text.contains("2 de 3 pasos"))
        store.toggleRoutineStep(id, 1, today)
        r = store.data.value.records.single()
        assertTrue(today.toString() in r.history, "todos los pasos: hecha hoy")
        store.toggleRoutineStep(id, 1, today)
        r = store.data.value.records.single()
        assertFalse(today.toString() in r.history, "al desmarcar uno deja de estar hecha")
        // «Hecha hoy» y deshacerlo: los pasos de hoy se desmarcan.
        store.recAction(id); store.recAction(id)
        assertEquals(emptySet(), RoutineSteps.done(store.data.value.records.single(), today))
        // Los pasos de otro día no cuentan hoy.
        assertEquals(emptySet(), RoutineSteps.done(r.copy(extra = mapOf(RoutineSteps.DONE to "2020-01-01:0,1")), today))
    }

    @Test fun insistenciaDelAvisoDeLaRutina() {
        val r = Rec("r", "routine", "Estirar", extra = mapOf("time" to "08:00", RoutineSteps.NAG to "Cada 15 min"))
        val l = plan(AppData(records = listOf(r)), at(7), "allthis.rec.r.routine")
        val nags = l.filter { it.id.contains(".n") }
        assertEquals(RoutineSteps.NAG_MAX, nags.size, "solo la próxima vez que toca y como mucho 6")
        assertEquals(at(8, 15), nags.first().at)
        assertEquals(at(9, 30), nags.last().at)
        // 10-dic (plan 3.2 a): el aviso de cada día es ahora uno solo que se repite (antes, 3 días sueltos).
        assertEquals(listOf("allthis.rec.r.routine.cada.0800"), l.filterNot { it.id.contains(".n") }.map { it.id }, "el aviso de cada día se repite solo")
        // Hecha hoy: deja de insistir hoy y la insistencia pasa al día siguiente.
        val done = plan(AppData(records = listOf(r.copy(history = listOf(lunes.toString())))), at(7), "allthis.rec.r.routine")
        assertTrue(done.filter { it.id.contains(".n") }.all { it.at.date == LocalDate(2026, 12, 8) })
        // Nunca en las horas de descanso.
        val late = r.copy(extra = mapOf("time" to "20:30", RoutineSteps.NAG to "Cada 15 min"))
        val quiet = plan(AppData(records = listOf(late), quietOn = true, quietFrom = 21 * 60, quietTo = 8 * 60), at(7), "allthis.rec.r.routine").filter { it.id.contains(".n") }
        assertEquals(listOf(at(20, 45)), quiet.map { it.at }, "de 21:00 en adelante es descanso: solo queda la de las 20:45")
        // Sin insistencia, nada extra.
        assertTrue(plan(AppData(records = listOf(r.copy(extra = mapOf("time" to "08:00")))), at(7), "allthis.rec.r.routine").none { it.id.contains(".n") })
    }

    // ---------------- Mascotas ----------------

    @Test fun mascotaConVariasCitasYAvisos() {
        val pet = PetEvents.withList(Rec("p", "pet", "Luna", status = "Perro"), listOf(
            PetEvent("1", "Vacuna", "Rabia", "2026-12-20"),
            PetEvent("2", "Desparasitación", "Pastilla", "2026-12-10"),
            PetEvent("3", "Veterinario", "Revisión", "2026-12-01", done = true),
            PetEvent("4", "Veterinario", "Sin aviso", "2026-12-12", notify = false),
            PetEvent("5", "Otro", "Peluquería", "2026-12-30"),
            PetEvent("6", "Otro", "Lejos", "2027-03-01"),
        ))
        assertEquals("Desparasitación en 3 días", PetEvents.badge(pet, lunes)?.text)
        assertTrue(RecordSpecs.pets.subtitle(pet).contains("5 citas pendientes"))
        val l = plan(AppData(records = listOf(pet)), at(8), "allthis.rec.p.pet")
        assertEquals(listOf("2", "1", "5"), l.map { it.id.substringAfterLast('.') }, "pendientes con aviso, como mucho 3")
        assertEquals("Desparasitación: Pastilla (Luna)", l.first().body)
        assertEquals(LocalTime(9, 0), l.first().at.time)
        // La «próxima vacuna o cita» de siempre sigue funcionando.
        assertEquals("Vacuna en 2 días", PetEvents.badge(Rec("q", "pet", "Gato", endDate = "2026-12-09"), lunes)?.text)
        assertTrue(DataSearch.search(AppData(records = listOf(pet)), "rabia").isNotEmpty())
    }

    // ---------------- Inventario ----------------

    @Test fun inventarioMarcaModeloYSerieSinAdivinar() {
        val r = Rec("i", "inventory", "Lavadora", note = "Bosch Serie 4\nN.º de serie: WAN123\nTienda: Media\nRuido al centrifugar")
        val m = InventoryFields.migrate(r)
        assertEquals("WAN123", m.extra[InventoryFields.SERIAL])
        assertEquals("Media", m.extra[InventoryFields.SHOP])
        assertNull(m.extra[InventoryFields.BRAND], "«Bosch Serie 4» no dice qué es marca y qué modelo: se queda en la nota")
        assertEquals("Bosch Serie 4\nRuido al centrifugar", m.note)
        // Dos líneas iguales o un campo ya escrito: no se toca.
        val dup = Rec("i", "inventory", "Tele", note = "Marca: LG\nMarca: Sony")
        assertEquals(dup, InventoryFields.migrate(dup))
        val kept = Rec("i", "inventory", "Tele", note = "Modelo: X1", extra = mapOf(InventoryFields.MODEL to "OLED55"))
        assertEquals(kept, InventoryFields.migrate(kept))
        assertEquals(m, InventoryFields.migrate(m), "se puede aplicar dos veces")
        assertTrue(RecordSpecs.inventory.subtitle(m.copy(extra = m.extra + (InventoryFields.BRAND to "Bosch"))).contains("Bosch"))
        assertEquals(listOf("i"), DataSearch.search(AppData(records = listOf(m)), "WAN123").map { it.id })
    }

    // ---------------- Suministros ----------------

    @Test fun contadorCambiadoExplicitoEnLaPrevision() {
        val l = listOf(
            Rec("1", "supply", "Luz", status = "Luz", date = "2026-10-01", number = 1_000.0),
            Rec("2", "supply", "Luz", status = "Luz", date = "2026-11-01", number = 1_310.0),
            // Contador nuevo que empieza en 1 500: sin la marca parecería un consumo de 190 kWh en 10 días.
            Rec("3", "supply", "Luz", status = "Luz", date = "2026-11-11", number = 1_500.0, extra = mapOf("meterChanged" to "Sí")),
            Rec("4", "supply", "Luz", status = "Luz", date = "2026-11-21", number = 1_600.0),
        )
        // 310 en 31 días y 100 en 10 días: 410 / 41 = 10 al día.
        assertEquals(10.0, Supplies.forecast(l).single().perDay, 0.0001)
        val sinMarca = l.map { it.copy(extra = emptyMap()) }
        assertEquals(600.0 / 51, Supplies.forecast(sinMarca).single().perDay, 0.0001)
        assertTrue(RecordSpecs.supplies.summary(l.take(3), lunes)!!.contains("contador cambiado el"))
        val menor = listOf(l[0], Rec("5", "supply", "Luz", status = "Luz", date = "2026-11-01", number = 10.0))
        assertTrue(RecordSpecs.supplies.summary(menor, lunes)!!.contains("marca «Contador cambiado»"))
        assertTrue(RecordSpecs.supplies.subtitle(l[2]).contains("contador cambiado"))
    }

    // ---------------- Última vez ----------------

    @Test fun ultimaVezEnSemanasMesesYAnios() {
        val r = Rec("l", "lasttime", "Revisar la caldera", date = "2026-09-07", everyDays = 3, extra = mapOf(LastTimeEvery.UNIT to "Meses"))
        assertEquals(LocalDate(2026, 12, 7), LastTimeEvery.next(r))
        assertEquals("cada 3 meses", LastTimeEvery.label(r))
        assertEquals("Ya toca hoy", LastTimes.badge(r, lunes).text)
        assertEquals("2026-12-07" to "Ya toca: Revisar la caldera", RecordSpecs.lastTime.reminder(r, lunes))
        val year = r.copy(everyDays = 1, extra = mapOf(LastTimeEvery.UNIT to "Años"), date = "2026-02-28")
        assertEquals(LocalDate(2027, 2, 28), LastTimeEvery.next(year))
        assertEquals("cada año", LastTimeEvery.label(year))
        assertEquals(Tone.GOOD, LastTimes.badge(year, lunes).tone)
        val weeks = r.copy(everyDays = 2, extra = mapOf(LastTimeEvery.UNIT to "Semanas"), date = "2026-11-30")
        assertEquals(LocalDate(2026, 12, 14), LastTimeEvery.next(weeks))
        // Sin unidad, días (los registros de siempre no cambian).
        assertEquals(LocalDate(2026, 9, 10), LastTimeEvery.next(r.copy(extra = emptyMap())))
        val m = DailySummary.build(AppData(records = listOf(r)), SummaryKind.MORNING, lunes).flatMap { it.lines }
        assertTrue(m.any { it.startsWith("Revisar la caldera") })
    }

    // ---------------- Ciclo por días ----------------

    @Test fun cicloPorDiasConSintomasYAnimo() {
        val l = listOf(
            Rec("d1", "cycleday", "", date = "2026-12-01", status = "Medio", extra = mapOf(CycleDays.SYMPTOMS to "Dolor abdominal, Cansancio", CycleDays.MOOD to "Sensible")),
            Rec("d2", "cycleday", "", date = "2026-12-02", status = "Ligero", extra = mapOf(CycleDays.SYMPTOMS to "Dolor abdominal")),
            Rec("d3", "cycleday", "", date = "2025-01-01", extra = mapOf(CycleDays.SYMPTOMS to "Acné")),
        )
        val s = CycleDays.summary(l, lunes)!!
        assertTrue(s.startsWith("2 días anotados"))
        assertTrue(s.contains("dolor abdominal (2), cansancio (1)"))
        assertFalse(s.contains("acné"))
        assertTrue(RecordSpecs.cycleDays.subtitle(l[0]).contains("sensible"))
        assertEquals("health.cycle", NodeLock.nodeOfKind("cycleday"))
        // Datos de salud: ni en el buscador ni en los resúmenes.
        val d = AppData(records = l)
        assertTrue(DataSearch.search(d, "cansancio").isEmpty())
        assertTrue("cycleday" in DailySummary.sensitive)
    }

    // ---------------- Pantallas ----------------

    @Test fun equipajeEItinerarioDesdeLaFicha() {
        val store = Store()
        val id = store.saveRec(Rec("", "trip", "Lisboa", date = "2026-12-20"))
        rule.setContent { AllThisIosApp(store, Screen.RecordEdit("trip", id)) }
        rule.onNodeWithTag("equipaje-nuevo").performScrollTo().performTextInput("Cargador")
        rule.onNodeWithTag("equipaje-anadir").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("equipaje-0").performScrollTo().performClick()
        rule.onNodeWithTag("itinerario-que").performScrollTo().performTextInput("Tranvía 28")
        rule.onNodeWithTag("itinerario-hora").performScrollTo().performTextInput("9.30")
        rule.onNodeWithTag("itinerario-anadir").performScrollTo().performClick()
        rule.waitForIdle()
        val r = Store().data.value.records.single()
        assertEquals(listOf(PackItem("Cargador", true)), TripPlan.pack(r))
        assertEquals(listOf("2026-12-20" to "09:30"), TripPlan.stops(r).map { it.date to it.time })
        assertEquals("Lisboa", r.title)
    }

    @Test fun marcarPasosDeLaRutinaDesdeLaFicha() {
        val store = Store()
        val id = store.saveRec(Rec("", "routine", "Noche", note = "Cargar el móvil\nRevisar la alarma"))
        rule.setContent { AllThisIosApp(store, Screen.RecordEdit("routine", id)) }
        rule.onNodeWithTag("paso-0").performScrollTo().performClick()
        rule.waitForIdle()
        assertFalse(Format.today().toString() in Store().data.value.records.single().history)
        rule.onNodeWithTag("paso-1").performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue(Format.today().toString() in Store().data.value.records.single().history)
    }

    @Test fun citasDeLaMascotaDesdeLaFicha() {
        val store = Store()
        val id = store.saveRec(Rec("", "pet", "Luna", status = "Perro"))
        rule.setContent { AllThisIosApp(store, Screen.RecordEdit("pet", id)) }
        rule.onNodeWithTag("mascota-cita-titulo").performScrollTo().performTextInput("Rabia")
        rule.onNodeWithTag("mascota-cita-anadir").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("mascota-cita-0").performScrollTo().performClick()
        rule.waitForIdle()
        val e = PetEvents.list(Store().data.value.records.single()).single()
        assertEquals("Veterinario" to "Rabia", e.kind to e.title)
        assertTrue(e.done)
    }

    @Test fun citaMedicaEInventarioDesdeElFormulario() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.RecordEdit("appointment", null)) }
        rule.onNodeWithTag("campo-title").performTextInput("Oculista")
        rule.onNodeWithTag("campo-extra-time").performTextInput("10:30")
        rule.onNodeWithText("1 hora antes").performScrollTo().performClick()
        rule.onNodeWithTag("guardar-registro").assertIsDisplayed().performClick()
        rule.waitForIdle()
        val r = Store().data.value.records.single()
        assertEquals(mapOf(Appointments.TIME to "10:30", Appointments.REMIND to "1 hora antes"), r.extra)
    }

    @Test fun serieDelInventarioYSintomasDelCicloDesdeElFormulario() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.RecordEdit("cycleday", null)) }
        rule.onNodeWithTag("multi-symptoms-0").performScrollTo().performClick()
        rule.onNodeWithTag("multi-symptoms-7").performScrollTo().performClick()
        rule.onNodeWithTag("multi-symptoms-0").performScrollTo().performClick()
        rule.onNodeWithTag("multi-symptoms-2").performScrollTo().performClick()
        rule.onNodeWithTag("guardar-registro").assertIsDisplayed().performClick()
        rule.waitForIdle()
        val r = Store().data.value.records.single()
        assertEquals("Hinchazón, Cansancio", r.extra[CycleDays.SYMPTOMS])
        assertEquals(Format.today().toString(), r.date)
    }

    @Test fun ultimaVezEnMesesDesdeElFormulario() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.RecordEdit("lasttime", null)) }
        rule.onNodeWithTag("campo-title").performTextInput("Purgar radiadores")
        rule.onNodeWithTag("campo-every_days").performTextInput("6")
        rule.onNodeWithText("Meses").performScrollTo().performClick()
        rule.onNodeWithTag("guardar-registro").assertIsDisplayed().performClick()
        rule.waitForIdle()
        val r = Store().data.value.records.single()
        assertEquals(6 to "Meses", r.everyDays to r.extra[LastTimeEvery.UNIT])
        assertEquals("cada 6 meses", LastTimeEvery.label(r))
    }

    @Test fun numeroDeSerieDesdeElFormulario() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.RecordEdit("inventory", null)) }
        rule.onNodeWithTag("campo-title").performTextInput("Portátil")
        rule.onNodeWithTag("campo-extra-serial").performScrollTo().performTextInput("SN-42")
        rule.onNodeWithTag("guardar-registro").assertIsDisplayed().performClick()
        rule.waitForIdle()
        assertEquals("SN-42", Store().data.value.records.single().extra[InventoryFields.SERIAL])
    }
}
