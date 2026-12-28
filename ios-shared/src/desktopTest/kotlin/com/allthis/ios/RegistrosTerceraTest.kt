package com.allthis.ios

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performTextInput
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Appointments
import com.allthis.ios.data.Badge
import com.allthis.ios.data.Cook
import com.allthis.ios.data.CycleCalendar
import com.allthis.ios.data.CycleDays
import com.allthis.ios.data.DailySummary
import com.allthis.ios.data.DataSearch
import com.allthis.ios.data.ErrandHistory
import com.allthis.ios.data.Format
import com.allthis.ios.data.InventoryMore
import com.allthis.ios.data.Lead
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.PantryEnd
import com.allthis.ios.data.Rec
import com.allthis.ios.data.RecEntry
import com.allthis.ios.data.RecordMigrations
import com.allthis.ios.data.RecordSpecs
import com.allthis.ios.data.ReminderPlan
import com.allthis.ios.data.Store
import com.allthis.ios.data.Supplies
import com.allthis.ios.data.SupplyKinds
import com.allthis.ios.data.Tone
import com.allthis.ios.data.TripPlan
import com.allthis.ios.data.addErrandLog
import com.allthis.ios.data.finishPantry
import com.allthis.ios.data.reopenPantry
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

/**
 * Tercera vuelta de la revisión de registros (docs/IOS_RECORDS_REVIEW.md, 🆕³): inventario con compra, garantía en meses
 * y plantillas; calendario del ciclo con relaciones; gas en kWh y mes de 365/12 días; despensa «gastado» o «tirado»;
 * historial de las gestiones y antelaciones de aviso libres.
 */
class RegistrosTerceraTest {
    @get:Rule val rule = createComposeRule()

    @Before fun carpetaVacia() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-tercera").toFile().path)
    }

    /** 7-dic-2026 es lunes. */
    private val lunes = LocalDate(2026, 12, 7)
    private fun at(h: Int, m: Int = 0, day: LocalDate = lunes) = LocalDateTime(day, LocalTime(h, m))

    // ---------------- Inventario ----------------

    @Test fun inventarioCompraGarantiaEnMesesYAviso() {
        val r = Rec("i", "inventory", "Lavadora", extra = mapOf(InventoryMore.BOUGHT to "2025-01-01", InventoryMore.WARRANTY_MONTHS to "24", InventoryMore.CATEGORY to "Electrodoméstico"))
        assertEquals(LocalDate(2027, 1, 1), InventoryMore.warrantyEnd(r))
        // Sin mantenimiento: la insignia es la garantía (ámbar a 30 días, como el aviso de Android).
        val b = RecordSpecs.inventory.badge(r, lunes)!!
        assertEquals(Tone.WARN, b.tone)
        assertEquals("Garantía en 25 días", b.text)
        assertTrue(RecordSpecs.inventory.subtitle(r).contains("Electrodoméstico"))
        // Aviso 30 días antes; como ya queda menos, hoy.
        assertEquals(lunes, InventoryMore.warrantyNoticeDay(r, lunes))
        val plan = ReminderPlan.plan(AppData(records = listOf(r), remindersOn = true), at(8)).filter { it.id == "allthis.rec.i.warranty" }
        assertEquals(1, plan.size)
        assertEquals(at(9), plan.single().at)
        assertEquals("La garantía de Lavadora acaba el 1 ene 2027", plan.single().body)
        // Con la sección protegida, el aviso no dice qué es.
        val hidden = ReminderPlan.plan(AppData(records = listOf(r), remindersOn = true, lockedNodes = listOf("home.inventory")), at(8)).single { it.id == "allthis.rec.i.warranty" }
        assertEquals(NodeLock.hiddenBody("home.inventory"), hidden.body)
        // Con más de 30 días por delante, el aviso es 30 días antes del fin.
        val lejos = r.copy(extra = r.extra + (InventoryMore.BOUGHT to "2026-06-15"))
        assertEquals(LocalDate(2028, 5, 16), InventoryMore.warrantyNoticeDay(lejos, lunes))
        // Sin compra o sin meses, vale el «Fin de garantía» escrito a mano; ya acabada, sin aviso.
        val aMano = Rec("j", "inventory", "Tele", endDate = "2026-12-20")
        assertEquals(LocalDate(2026, 12, 20), InventoryMore.warrantyEnd(aMano))
        assertNull(InventoryMore.warrantyNoticeDay(aMano.copy(endDate = "2026-12-01"), lunes))
    }

    @Test fun inventarioMantenimientoConPlantillasYMeses() {
        val caldera = Rec("c", "inventory", "Caldera", date = "2025-01-10", extra = mapOf(InventoryMore.TEMPLATE to "Revisión de la caldera de gas"))
        // Sin «cada», el intervalo de la plantilla: 24 meses.
        assertEquals(24 to "Meses", InventoryMore.every(caldera))
        assertEquals(LocalDate(2027, 1, 10), InventoryMore.next(caldera, lunes))
        assertEquals("cada 2 años", InventoryMore.everyText(caldera))
        assertEquals(Badge("Al día · en 34 días", Tone.GOOD), RecordSpecs.inventory.badge(caldera, lunes))
        assertEquals("2027-01-10" to "Mantenimiento: Caldera (revisión de la caldera de gas)", RecordSpecs.inventory.reminder(caldera, lunes))
        assertTrue(RecordSpecs.inventory.subtitle(caldera).contains("Revisión de la caldera de gas cada 2 años"))
        // Lo que se escribe en «cada» manda sobre la plantilla; en meses de calendario.
        val tres = caldera.copy(everyDays = 3, extra = caldera.extra + (InventoryMore.EVERY_UNIT to "Meses"), date = "2026-09-30")
        assertEquals(LocalDate(2026, 12, 30), InventoryMore.next(tres, lunes))
        assertEquals("cada 3 meses", InventoryMore.everyText(tres))
        // Los de siempre (sin unidad) siguen en días.
        val dias = Rec("d", "inventory", "Filtro", date = "2026-12-01", everyDays = 90)
        assertEquals(LocalDate(2027, 3, 1), InventoryMore.next(dias, lunes))
        assertEquals("cada 90 días", InventoryMore.everyText(dias))
        // Nunca hecho: toca hoy, como `HomeMaintenance.next` de Android.
        val nunca = caldera.copy(date = null)
        assertEquals(lunes, InventoryMore.next(nunca, lunes))
        assertEquals(Badge("Mantenimiento", Tone.WARN), RecordSpecs.inventory.badge(nunca, lunes))
        assertEquals("2026-12-07" to "Mantenimiento: Caldera (revisión de la caldera de gas)", RecordSpecs.inventory.reminder(nunca, lunes))
        // «A medida» sin número: no hay mantenimiento.
        assertNull(InventoryMore.every(Rec("x", "inventory", "Silla", extra = mapOf(InventoryMore.TEMPLATE to "A medida"))))
        // Mantenimiento al día y garantía a punto de acabar: se enseña la garantía.
        val ambas = caldera.copy(extra = caldera.extra + (InventoryMore.BOUGHT to "2025-01-01") + (InventoryMore.WARRANTY_MONTHS to "24"))
        assertEquals("Garantía en 25 días", RecordSpecs.inventory.badge(ambas, lunes)!!.text)
        assertEquals(8, InventoryMore.templates.size)
    }

    // ---------------- Ciclo ----------------

    private val ciclo = listOf(
        Rec("p1", "period", "Regla", date = "2026-10-06", number = 5.0),
        Rec("p2", "period", "Regla", date = "2026-11-03", number = 3.0),
        Rec("c1", "cycleday", "", date = "2026-12-03", status = "Sin sangrado", extra = mapOf(CycleDays.SEX to "Sí", CycleDays.PROTECTION to "Con protección")),
        Rec("c2", "cycleday", "", date = "2026-12-05", status = "Manchado"),
        Rec("c3", "cycleday", "", date = "2026-12-06", status = "Sin sangrado", note = "Dolor leve"),
    )

    @Test fun cicloCalendarioDelMesConRelaciones() {
        val cells = CycleCalendar.month(ciclo, 2026, 12, lunes)
        // El 1 de diciembre de 2026 es martes: un hueco el lunes.
        assertNull(cells[0])
        assertEquals(1 + 31, cells.size)
        fun day(n: Int) = cells.filterNotNull().single { it.date.day == n }
        assertTrue(day(3).sex)
        assertEquals("c1", day(3).dayId)
        assertFalse(day(3).period)
        // Hueco 27 (10-dic): un manchado suelto entre reglas no se pinta como regla (como `CycleScreen` de Android). Antes: assertTrue.
        assertFalse(day(5).period)
        assertTrue(day(6).notes)
        // Se esperaba el 1 de diciembre: con retraso, la regla prevista va desde hoy y no se pintan días fértiles.
        assertFalse(day(1).predicted)
        assertTrue((7..10).all { day(it).predicted }) // media de 5 y 3 días = 4
        assertFalse(day(11).predicted)
        assertTrue(cells.filterNotNull().none { it.fertile })
        // Sin retraso (mirando desde el 10 de noviembre): regla de noviembre anotada, prevista el 1-dic y días fértiles.
        val nov = CycleCalendar.month(ciclo.take(2), 2026, 11, LocalDate(2026, 11, 10)).filterNotNull()
        assertTrue((3..5).all { d -> nov.single { it.date.day == d }.period })
        assertTrue((12..18).all { d -> nov.single { it.date.day == d }.fertile })
        assertFalse(nov.single { it.date.day == 19 }.fertile)
        assertTrue(CycleCalendar.describe(day(3)).contains("relaciones"))
        // Relaciones y protección en la ficha del día; sin relaciones, la protección no cuenta.
        assertTrue(RecordSpecs.cycleDays.subtitle(ciclo[2]).contains("relaciones (con protección)"))
        assertEquals("", CycleDays.sexText(ciclo[2].copy(extra = mapOf(CycleDays.PROTECTION to "Sin protección"))))
        // Privacidad: nada del ciclo en el buscador ni en los resúmenes.
        val d = AppData(records = ciclo)
        assertTrue(DataSearch.search(d, "relaciones").isEmpty())
        assertTrue(DataSearch.search(d, "protección").isEmpty())
        assertTrue(DailySummary.build(d, com.allthis.ios.data.SummaryKind.MORNING, lunes).flatMap { it.lines }.none { it.contains("relaciones", ignoreCase = true) })
    }

    // ---------------- Suministros ----------------

    @Test fun suministrosGasEnKwhYMesDe365Entre12() {
        assertEquals("kWh", SupplyKinds.unit("Gas (kWh)"))
        assertEquals("m³", SupplyKinds.unit("Gas"))
        assertEquals("kWh", SupplyKinds.unit("Luz"))
        assertTrue("Gas (kWh)" in RecordSpecs.supplies.fields.first().options)
        val l = listOf(
            Rec("1", "supply", "Gas", status = "Gas (kWh)", date = "2026-10-01", number = 5_000.0, target = 0.07),
            Rec("2", "supply", "Gas", status = "Gas (kWh)", date = "2026-10-31", number = 5_600.0, target = 0.07),
        )
        val f = Supplies.forecast(l).single()
        assertEquals(20.0, f.perDay, 0.0001)
        assertEquals(20.0 * 365 / 12, f.monthlyUnits, 0.0001) // 608,33 kWh, no 600
        assertEquals(4258L, f.monthlyCents) // 608,333 × 0,07 = 42,583 € → 42,58 €
        val s = RecordSpecs.supplies.summary(l, lunes)!!
        assertTrue(s.startsWith("Gas (kWh): 600 kWh en 30 días"), s)
        assertTrue(s.contains("608,3 kWh al mes"), s)
        assertTrue(RecordSpecs.supplies.subtitle(l[0]).contains("lectura 5000 kWh"))
        // Redondeo a céntimos con la mitad hacia arriba, como Android.
        assertEquals(4563L, SupplyKinds.cents(10.0 * 365 / 12 * 0.15))
    }

    // ---------------- Despensa ----------------

    @Test fun despensaGastadoOTirado() {
        val store = Store()
        val id = store.saveRec(Rec("", "pantry", "Yogur", endDate = "2026-12-01"))
        store.finishPantry(id, PantryEnd.WASTED, lunes)
        var r = store.data.value.records.single()
        assertTrue(r.done)
        assertEquals("2026-12-07", r.doneAt)
        assertEquals(Badge("Tirado", Tone.INFO), RecordSpecs.pantry.badge(r, lunes))
        assertTrue(RecordSpecs.pantry.subtitle(r).contains("tirado el 7 dic 2026"))
        // Cambiar de idea: gastado, conservando el día.
        store.finishPantry(id, PantryEnd.USED, lunes.plus1())
        r = store.data.value.records.single()
        assertEquals(PantryEnd.USED to "2026-12-07", PantryEnd.of(r) to r.doneAt)
        // Volver a la despensa: ni gastado ni tirado; lo que no está anotado cuenta como gastado (como Android).
        store.reopenPantry(id)
        r = store.data.value.records.single()
        assertFalse(r.done)
        assertNull(r.extra[PantryEnd.KEY])
        store.finishPantry(id, PantryEnd.WASTED, lunes)
        store.toggleRecDone(id)
        assertNull(store.data.value.records.single().extra[PantryEnd.KEY])
        assertEquals(PantryEnd.USED, PantryEnd.of(Rec("v", "pantry", "Leche", done = true)))
        // Lo tirado tampoco cuenta para «¿Qué puedo cocinar?».
        val recetas = listOf(Rec("r", "recipe", "Batido", place = "Yogur"), Rec("t", "pantry", "Yogur", done = true, extra = mapOf(PantryEnd.KEY to PantryEnd.WASTED)))
        assertEquals(listOf("Yogur"), Cook.matches(recetas).single().missing)
    }

    private fun LocalDate.plus1() = LocalDate.fromEpochDays(toEpochDays() + 1)

    // ---------------- Gestiones ----------------

    @Test fun gestionesHistorialConFechaYArregloAlLeer() {
        val vieja = Rec("e", "errand", "Empadronamiento", note = "Llevar DNI\n7 dic 2026: Creada · Pendiente\n8 dic 2026: Llamé a la notaría\n32 dic 2026: no es una fecha\nTraer: 2 copias")
        val m = RecordMigrations.apply(vieja)
        assertEquals(listOf(RecEntry("2026-12-07", note = "Creada · Pendiente"), RecEntry("2026-12-08", note = "Llamé a la notaría")), m.entries)
        assertEquals("Llevar DNI\n32 dic 2026: no es una fecha\nTraer: 2 copias", m.note)
        // Con historial propio, o sin líneas con ese formato, no se toca.
        assertEquals(m, RecordMigrations.apply(m))
        val sinFecha = Rec("f", "errand", "Beca", note = "Llamar el lunes 7: preguntar")
        assertEquals(sinFecha, RecordMigrations.apply(sinFecha))
        // Lo más reciente arriba.
        assertEquals("Llamé a la notaría", ErrandHistory.list(m).first().value.note)
        // Se busca en el historial (las gestiones sí salen en el buscador).
        assertTrue(DataSearch.search(AppData(records = listOf(m)), "notaría").isNotEmpty())
        // Como Android: «Creada» al crearla y los cambios de estado, solos.
        val store = Store()
        val id = store.saveRec(Rec("", "errand", "Renovar DNI", status = "Pendiente"))
        store.saveRec(store.data.value.records.single().copy(status = "Presentada"))
        store.saveRec(store.data.value.records.single().copy(title = "Renovar el DNI"))
        val today = Format.today().toString()
        assertEquals(listOf(RecEntry(today, note = "Creada · Pendiente"), RecEntry(today, note = "Estado: Pendiente → Presentada")), store.data.value.records.single().entries)
        store.addErrandLog(id, "2026-12-01", "  Pedí cita  ")
        store.addErrandLog(id, "no-es-fecha", "Nada")
        store.addErrandLog(id, "2026-12-01", "   ")
        assertEquals(RecEntry("2026-12-01", note = "Pedí cita"), store.data.value.records.single().entries.last())
        assertEquals(3, store.data.value.records.single().entries.size)
        // Los demás registros no se tocan al guardar.
        assertEquals(emptyList(), ErrandHistory.onSave(null, Rec("p", "plant", "Potus"), lunes).entries)
    }

    // ---------------- Antelaciones ----------------

    @Test fun antelacionesDeAvisoLibres() {
        assertEquals(45, Lead.parse("45 min"))
        assertEquals(45, Lead.parse("45 min antes"))
        assertEquals(180, Lead.parse("3 horas antes"))
        assertEquals(120, Lead.parse("2 h"))
        assertEquals(5760, Lead.parse("4 días"))
        assertEquals(1440, Lead.parse("1 día antes"))
        assertNull(Lead.parse("0 min"))
        assertNull(Lead.parse("61 días"))
        assertNull(Lead.parse("pronto"))
        assertEquals("90 min antes", Lead.text(90))
        assertEquals("3 horas antes", Lead.text(180))
        assertEquals("1 día antes", Lead.text(1440))
        assertEquals("3 días antes", Lead.text(4320))
        assertEquals("Sin aviso", Appointments.remindText(0))
        assertEquals("45 min antes", Appointments.remindText(45))
        // Las opciones de siempre se leen igual que antes.
        Appointments.remindOptions.forEach { o -> assertEquals(mapOf("1 día antes" to 1440, "Sin aviso" to null, "30 min antes" to 30, "1 hora antes" to 60, "2 horas antes" to 120, "2 días antes" to 2880)[o],
            Appointments.minutesBefore(Rec("a", "appointment", "x", extra = mapOf(Appointments.REMIND to o)))) }
        assertEquals(1440, Appointments.minutesBefore(Rec("a", "appointment", "x")))
        val cita = Rec("a", "appointment", "Dentista", date = "2026-12-09", extra = mapOf(Appointments.TIME to "10:00", Appointments.REMIND to "45 min antes"))
        assertEquals(at(9, 15, LocalDate(2026, 12, 9)), Appointments.reminderAt(cita, 9))
        val tres = cita.copy(extra = mapOf(Appointments.REMIND to "3 días antes"))
        assertEquals(at(9, 0, LocalDate(2026, 12, 6)), Appointments.reminderAt(tres, 9))
        // Itinerario: también cualquier antelación; «Sin aviso» (lo normal) no avisa.
        val viaje = Rec("t", "trip", "Roma", extra = mapOf(TripPlan.REMIND to "45 min antes"))
        assertEquals(45, TripPlan.remindMinutes(viaje))
        assertNull(TripPlan.remindMinutes(viaje.copy(extra = mapOf(TripPlan.REMIND to "Sin aviso"))))
        assertNull(TripPlan.remindMinutes(viaje.copy(extra = emptyMap())))
    }

    // ---------------- Pantallas ----------------

    @Test fun calendarioDelCicloAbreElDiaYGuardaRelaciones() {
        val store = Store()
        val today = Format.today()
        store.saveRec(Rec("", "period", "Regla", date = today.toString(), number = 2.0))
        rule.setContent { AllThisIosApp(store, Screen.Records("health.cycle", 1)) }
        rule.onNodeWithTag("ciclo-calendario").assertExists()
        rule.onNodeWithTag("ciclo-mes").assertExists()
        // La lista queda detrás de «Ver la lista» (no hay días anotados todavía).
        rule.onNodeWithTag("ver-lista").assertDoesNotExist()
        rule.onNodeWithTag("ciclo-dia-$today").performScrollTo().assertIsDisplayed().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Sí").performScrollTo().performClick()
        rule.onNodeWithText("Con protección").performScrollTo().performClick()
        rule.onNodeWithTag("guardar-registro").assertIsDisplayed().performClick()
        rule.waitForIdle()
        val day = Store().data.value.records.single { it.kind == "cycleday" }
        assertEquals(today.toString(), day.date)
        assertEquals("Sí" to "Con protección", day.extra[CycleDays.SEX] to day.extra[CycleDays.PROTECTION])
        // De vuelta en el calendario, ya hay un día anotado: aparece «Ver la lista» (debajo del calendario).
        rule.onAllNodes(androidx.compose.ui.test.hasScrollAction()).onFirst().performScrollToNode(androidx.compose.ui.test.hasTestTag("ver-lista"))
        rule.onNodeWithTag("ver-lista").assertExists()
    }

    @Test fun diaDelCalendarioSinTocarNoSeGuarda() {
        val store = Store()
        val today = Format.today()
        store.saveRec(Rec("", "cycleday", "", date = today.toString(), status = "Ligero"))
        rule.setContent { AllThisIosApp(store, Screen.Records("health.cycle", 1)) }
        // Un día que ya tiene anotación se abre para editarla.
        rule.onNodeWithTag("ciclo-dia-$today").performScrollTo().assertIsDisplayed().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Editar").assertExists()
        rule.onNodeWithContentDescription("Volver").performClick()
        rule.waitForIdle()
        // Otro día del mes sin nada: se abre uno nuevo con ese día y, al salir sin tocar nada, no se guarda.
        val other = LocalDate(today.year, today.month, if (today.day == 1) 2 else 1)
        rule.onNodeWithTag("ciclo-dia-$other").performScrollTo().assertIsDisplayed().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Anotar un día").assertExists()
        rule.onNodeWithText(Format.date(other.toString()), substring = true).assertExists()
        rule.onNodeWithContentDescription("Volver").performClick()
        rule.waitForIdle()
        assertEquals(listOf(today.toString()), Store().data.value.records.map { it.date })
    }

    @Test fun despensaTiradoDesdeLaFicha() {
        val store = Store()
        val id = store.saveRec(Rec("", "pantry", "Lechuga", endDate = "2026-12-01"))
        rule.setContent { AllThisIosApp(store, Screen.RecordEdit("pantry", id)) }
        rule.onNodeWithTag("despensa-tirado").performScrollTo().performClick()
        rule.waitForIdle()
        val r = Store().data.value.records.single()
        assertEquals(true to PantryEnd.WASTED, r.done to r.extra[PantryEnd.KEY])
        rule.onNodeWithTag("despensa-estado").performScrollTo().assertExists()
        rule.onNodeWithTag("despensa-volver").performScrollTo().performClick()
        rule.waitForIdle()
        assertFalse(Store().data.value.records.single().done)
    }

    @Test fun historialDeLaGestionDesdeLaFicha() {
        val store = Store()
        val id = store.saveRec(Rec("", "errand", "Beca del comedor"))
        rule.setContent { AllThisIosApp(store, Screen.RecordEdit("errand", id)) }
        rule.onNodeWithText("Creada · Pendiente").performScrollTo().assertExists()
        rule.onNodeWithTag("gestion-historial-texto").performScrollTo().performTextInput("Entregué los papeles")
        rule.onNodeWithTag("gestion-historial-anadir").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(listOf("Creada · Pendiente", "Entregué los papeles"), Store().data.value.records.single().entries.map { it.note })
        rule.onNodeWithText("Entregué los papeles").performScrollTo().assertExists()
    }

    @Test fun antelacionLibreDeLaCitaDesdeElFormulario() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.RecordEdit("appointment", null)) }
        rule.onNodeWithTag("campo-title").performTextInput("Dentista")
        rule.onNodeWithTag("campo-extra-time").performScrollTo().performTextInput("10:00")
        rule.onNodeWithTag("campo-extra-remind").performScrollTo().performTextInput("45 min")
        rule.onNodeWithTag("guardar-registro").assertIsDisplayed().performClick()
        rule.waitForIdle()
        val r = Store().data.value.records.single()
        assertEquals("45 min antes", r.extra[Appointments.REMIND])
        assertEquals(45, Appointments.minutesBefore(r))
    }

    @Test fun inventarioConGarantiaYPlantillaDesdeElFormulario() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.RecordEdit("inventory", null)) }
        rule.onNodeWithTag("campo-title").performTextInput("Caldera")
        rule.onNodeWithText("Electrodoméstico").performScrollTo().performClick()
        rule.onNodeWithTag("campo-extra-warrantyMonths").performScrollTo().performTextInput("36")
        // Cuarta vuelta: la plantilla de mantenimiento ya no está en el formulario, sino en la lista de la ficha (RegistrosCuartaTest).
        rule.onNodeWithTag("guardar-registro").assertIsDisplayed().performClick()
        rule.waitForIdle()
        val r = Store().data.value.records.single()
        assertEquals(mapOf(InventoryMore.CATEGORY to "Electrodoméstico", InventoryMore.WARRANTY_MONTHS to "36"), r.extra)
    }

    @Test fun suministroDeGasEnKwhDesdeElFormulario() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.RecordEdit("supply", null)) }
        rule.onNodeWithText("Gas (kWh)").performClick()
        rule.onNodeWithText("«Gas» se mide en m³", substring = true).assertExists()
        rule.onNodeWithTag("campo-number").performScrollTo().performTextInput("1200")
        rule.onNodeWithTag("guardar-registro").assertIsDisplayed().performClick()
        rule.waitForIdle()
        assertEquals("Gas (kWh)", Store().data.value.records.single().status)
    }
}
