package com.allthis.ios

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Badge
import com.allthis.ios.data.Cycle
import com.allthis.ios.data.CycleCalendar
import com.allthis.ios.data.ErrandCalc
import com.allthis.ios.data.Format
import com.allthis.ios.data.InventoryMaint
import com.allthis.ios.data.InventoryMore
import com.allthis.ios.data.Maint
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.Rec
import com.allthis.ios.data.RecordMigrations
import com.allthis.ios.data.RecordSpecs
import com.allthis.ios.data.RecordText
import com.allthis.ios.data.ReminderPlan
import com.allthis.ios.data.RoutineSteps
import com.allthis.ios.data.StepDay
import com.allthis.ios.data.Store
import com.allthis.ios.data.Tone
import com.allthis.ios.data.toggleInventoryMaintToday
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.plus
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Cuarta vuelta de la revisión de registros (docs/IOS_RECORDS_REVIEW.md, 🆕⁴): varios mantenimientos por objeto del
 * inventario, previsión del ciclo con los días con sangrado, pasos de días anteriores de las rutinas y «presentada o
 * esperando desde» que se rellena sola en las gestiones.
 */
class RegistrosCuartaTest {
    @get:Rule val rule = createComposeRule()

    @Before fun carpetaVacia() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-cuarta").toFile().path)
    }

    /** 7-dic-2026 es lunes. */
    private val lunes = LocalDate(2026, 12, 7)
    private fun at(h: Int, m: Int = 0, day: LocalDate = lunes) = LocalDateTime(day, LocalTime(h, m))
    private fun LocalDate.mas(n: Int) = plus(n, DateTimeUnit.DAY)

    // ---------------- Inventario ----------------

    @Test fun inventarioMigraElMantenimientoUnicoSinPerderNada() {
        val viejo = Rec("i", "inventory", "Caldera", date = "2025-01-10", everyDays = 3, history = listOf("2024-10-10", "2025-01-10"),
            extra = mapOf(InventoryMore.TEMPLATE to "Revisión de la caldera de gas", InventoryMore.EVERY_UNIT to "Meses"))
        val esperado = listOf(Maint("m0", "Revisión de la caldera de gas", "boiler", 3, "Meses", "2025-01-10", history = listOf("2024-10-10", "2025-01-10")))
        // Sin migrar ya se lee como lista; al abrir los datos, la lista se guarda. Los campos de antes no se tocan.
        assertEquals(esperado, InventoryMaint.list(viejo))
        val migrado = RecordMigrations.apply(viejo)
        assertEquals(esperado, InventoryMaint.list(migrado))
        assertEquals(viejo, migrado.copy(extra = migrado.extra - InventoryMaint.KEY))
        assertEquals(migrado, RecordMigrations.apply(migrado))
        // Mismo aviso y misma insignia que antes (cada 3 meses desde el 10-ene-2025: muy atrasado, se avisa hoy).
        assertEquals("2026-12-07" to "Mantenimiento: Caldera (revisión de la caldera de gas)", RecordSpecs.inventory.reminder(migrado, lunes))
        assertEquals(Tone.BAD, RecordSpecs.inventory.badge(migrado, lunes)!!.tone)
        // Sin mantenimiento no se añade nada; con solo la fecha del último, se conserva (sin periodo y en días, como antes).
        val silla = Rec("j", "inventory", "Silla")
        assertEquals(silla, RecordMigrations.apply(silla))
        assertEquals(listOf(Maint("m0", "Mantenimiento", "", null, "Días", "2026-01-01")), InventoryMaint.list(Rec("k", "inventory", "Sofá", date = "2026-01-01")))
        // Si se quitan todos, no vuelve el de antes; si la lista no se puede leer, se ve vacía y el texto no se borra.
        assertTrue(InventoryMaint.list(InventoryMaint.withList(viejo, emptyList())).isEmpty())
        val roto = viejo.copy(extra = viejo.extra + (InventoryMaint.KEY to "{roto"))
        assertTrue(InventoryMaint.list(roto).isEmpty())
        assertEquals("{roto", RecordMigrations.apply(roto).extra[InventoryMaint.KEY])
    }

    @Test fun inventarioMigraAlAbrirLosDatos() {
        val store = Store()
        store.saveRec(Rec("", "inventory", "Lavadora", date = "2026-11-01", everyDays = 90))
        assertFalse(InventoryMaint.KEY in store.data.value.records.single().extra)
        val r = Store().data.value.records.single()
        assertTrue(InventoryMaint.KEY in r.extra)
        assertEquals(listOf(Maint("m0", "Mantenimiento", "", 90, "Días", "2026-11-01")), InventoryMaint.list(r))
        assertEquals(90 to "2026-11-01", r.everyDays to r.date)
    }

    @Test fun inventarioVariosMantenimientosConSusAvisos() {
        val r = InventoryMaint.withList(Rec("i", "inventory", "Casa"), listOf(
            Maint("a", "", "boiler", null, "Meses", "2025-01-10"), // 10-ene-2027
            Maint("b", "Limpiar el filtro", "", 30, "Días", "2026-11-01"), // 1-dic-2026: 6 días tarde
            Maint("c", "", "smoke_test", null, "Meses", null), // nunca: hoy
            Maint("d", "Pintar la valla", "", 12, "Meses", "2026-01-01", notify = false), // 1-ene-2027, sin aviso
            Maint("e", "Nota suelta", "", null, "Meses", null), // sin periodo: no avisa
        ))
        assertEquals(listOf("b", "c", "d", "a"), InventoryMaint.byUrgency(r, lunes).map { it.first.id })
        assertEquals(Badge("2 mantenimientos pendientes", Tone.BAD), RecordSpecs.inventory.badge(r, lunes))
        assertEquals("5 mantenimientos", InventoryMaint.subtitle(r))
        assertTrue(RecordSpecs.inventory.subtitle(r).contains("5 mantenimientos"))
        assertEquals("cada 2 años", InventoryMaint.everyText(InventoryMaint.list(r)[0]))
        assertEquals("cada 30 días", InventoryMaint.everyText(InventoryMaint.list(r)[1]))
        // El más urgente con aviso va en el aviso de siempre; los demás con aviso, aparte; «sin aviso» y sin periodo, nada.
        assertEquals("2026-12-07" to "Mantenimiento: Casa (limpiar el filtro)", RecordSpecs.inventory.reminder(r, lunes))
        val plan = ReminderPlan.plan(AppData(remindersOn = true, records = listOf(r)), at(7)).filter { it.id.startsWith("allthis.rec.i") }
        assertEquals(setOf("allthis.rec.i", "allthis.rec.i.maint.c", "allthis.rec.i.maint.a"), plan.map { it.id }.toSet())
        assertEquals("Mantenimiento: Casa (probar los detectores de humo)", plan.single { it.id == "allthis.rec.i.maint.c" }.body)
        assertEquals(LocalDate(2027, 1, 10), plan.single { it.id == "allthis.rec.i.maint.a" }.at.date)
        // Con Hogar protegido, el texto genérico.
        val hidden = ReminderPlan.plan(AppData(remindersOn = true, records = listOf(r), lockedNodes = listOf("home.inventory")), at(7)).filter { it.id.startsWith("allthis.rec.i") }
        assertTrue(hidden.all { it.body == NodeLock.hiddenBody("home.inventory") })
        // Los mantenimientos se buscan.
        assertTrue(RecordText.searchable(r).contains("Pintar la valla"))
    }

    @Test fun inventarioHechoHoyDesdeLaTarjetaYDesdeLaFicha() {
        val store = Store()
        val today = Format.today()
        val t = today.toString()
        val hace40 = today.mas(-40).toString()
        val id = store.saveRec(InventoryMaint.withList(Rec("", "inventory", "Casa"), listOf(
            Maint("a", "Filtro", "", 30, "Días", hace40), Maint("b", "Pintar", "", 12, "Meses", today.mas(-10).toString()))))
        fun rec() = store.data.value.records.single { it.id == id }
        // «Mantenimiento hecho» de la tarjeta: el más urgente (el filtro); otra vez, se deshace y vuelve la fecha de antes.
        store.recAction(id)
        assertEquals(t, InventoryMaint.list(rec())[0].last)
        assertTrue(t in rec().history)
        assertEquals(today.mas(-10).toString(), InventoryMaint.list(rec())[1].last)
        store.recAction(id)
        assertEquals(hace40, InventoryMaint.list(rec())[0].last)
        assertFalse(t in rec().history)
        // Desde la ficha, uno concreto.
        store.toggleInventoryMaintToday(id, "b", today)
        assertEquals(t, InventoryMaint.list(rec())[1].last)
        assertTrue(t in rec().history)
        store.toggleInventoryMaintToday(id, "b", today)
        assertEquals(today.mas(-10).toString(), InventoryMaint.list(rec())[1].last)
        assertFalse(t in rec().history)
        // Un objeto sin mantenimientos: lo de siempre.
        val sin = store.saveRec(Rec("", "inventory", "Silla"))
        store.recAction(sin)
        assertEquals(t, store.data.value.records.single { it.id == sin }.date)
    }

    // ---------------- Ciclo ----------------

    private fun dia(d: String, flujo: String) = Rec("d$d", "cycleday", "", date = d, status = flujo)

    /** Tres ciclos de 28 días anotados solo en «Días» (5, 3 y 4 días de regla; un día sin anotar no corta la regla). */
    private val dias = listOf(
        dia("2026-09-01", "Abundante"), dia("2026-09-02", "Medio"), dia("2026-09-04", "Ligero"), dia("2026-09-05", "Ligero"),
        dia("2026-09-29", "Medio"), dia("2026-09-30", "Medio"), dia("2026-10-01", "Ligero"),
        dia("2026-10-27", "Abundante"), dia("2026-10-28", "Medio"), dia("2026-10-29", "Ligero"), dia("2026-10-30", "Ligero"),
        dia("2026-11-10", "Manchado"), dia("2026-11-12", "Sin sangrado"),
        dia("2026-11-24", "Medio"), dia("2026-11-25", "Medio"), dia("2026-11-26", "Ligero"), dia("2026-11-27", "Ligero"),
    )

    @Test fun cicloPrevisionConLosDiasConSangrado() {
        val spans = Cycle.spans(dias)
        assertEquals(listOf("2026-09-01", "2026-09-29", "2026-10-27", "2026-11-24"), spans.map { it.start.toString() }) // el manchado no inicia regla
        assertEquals(listOf(5, 3, 4, 4), spans.map { it.days })
        val f = Cycle.forecast(dias, lunes)!!
        assertTrue(f.fromHistory)
        assertEquals(28, f.cycleLength)
        assertEquals(4, f.periodLength)
        assertEquals(LocalDate(2026, 12, 22), f.nextStart)
        assertEquals(14, f.cycleDay)
        // Regla en curso: su duración aún no cuenta (como Android): (5 + 3 + 4) / 3 = 4.
        val enCurso = Cycle.forecast(dias.filter { it.date!! <= "2026-11-25" }, LocalDate(2026, 11, 25))!!
        assertEquals(4, enCurso.periodLength)
        assertEquals(LocalDate(2026, 11, 24), enCurso.lastStart)
        // Inicios apuntados y días juntos: un inicio sin duración y sus días son la misma regla.
        val mixto = listOf(Rec("p1", "period", "Regla", date = "2026-09-01", number = 5.0), Rec("p2", "period", "Regla", date = "2026-09-29")) +
            dias.filter { it.date!! >= "2026-09-29" }
        assertEquals(Cycle.forecast(dias, lunes), Cycle.forecast(mixto, lunes))
        // Solo con un inicio sin duración: 5 días por defecto.
        assertEquals(5, Cycle.forecast(listOf(Rec("p", "period", "", date = "2026-11-24")), lunes)!!.periodLength)
        // El resumen de la pestaña «Ciclo» recibe los días; el aviso y el calendario también los usan.
        assertEquals(setOf("cycleday"), RecordSpecs.cycle.summaryKinds)
        assertTrue(RecordSpecs.cycle.summary(dias, lunes)!!.startsWith("Ciclo medio: 28 días · Próxima regla: ${Format.date("2026-12-22")}"))
        val aviso = ReminderPlan.plan(AppData(remindersOn = true, cycleReminder = true, records = dias), at(7)).single { it.id.startsWith("allthis.cycle") }
        assertEquals(LocalDate(2026, 12, 21), aviso.at.date)
        val dic = CycleCalendar.month(dias, 2026, 12, lunes).filterNotNull()
        assertTrue((22..25).all { d -> dic.single { it.date.day == d }.predicted })
        assertFalse(dic.single { it.date.day == 26 }.predicted)
    }

    @Test fun cicloConRetrasoSoloConDias() {
        // Con solo días anotados hasta octubre, mirando el 7 de diciembre: se retrasa (28 días hasta tener 2 ciclos completos).
        val f = Cycle.forecast(dias.filter { it.date!! < "2026-10-15" }, lunes)!!
        assertFalse(f.fromHistory)
        assertEquals(LocalDate(2026, 10, 27), f.expected)
        assertEquals(41, f.lateDays)
        assertEquals(lunes, f.nextStart)
    }

    // ---------------- Rutinas ----------------

    @Test fun rutinaGuardaLosDiasAMedias() {
        val r0 = Rec("r", "routine", "Noche", note = "Recoger\nDientes\nLeer")
        val martes = lunes.mas(1)
        val a = RoutineSteps.toggle(r0, 0, lunes)
        // Al marcar otro día, lo del lunes (a medias) pasa a los días anteriores.
        val b = RoutineSteps.toggle(a, 2, martes)
        assertEquals(listOf(StepDay("2026-12-07", listOf("Recoger"))), RoutineSteps.log(b))
        assertEquals(setOf(2), RoutineSteps.done(b, martes))
        assertEquals(listOf(RoutineSteps.PastDay("2026-12-07", listOf("Recoger"), 3, false)), RoutineSteps.past(b, martes))
        // El martes se completa: queda en el historial y, al día siguiente, sale como hecha.
        val c = RoutineSteps.toggle(RoutineSteps.toggle(b, 0, martes), 1, martes)
        assertTrue("2026-12-08" in c.history)
        assertEquals(listOf("2026-12-08" to true, "2026-12-07" to false), RoutineSteps.past(c, martes.mas(1)).map { it.date to it.complete })
        // Hoy importado a medias de Android: se ve marcado y, al seguir marcando, deja de estar en los días anteriores.
        val imp = r0.copy(extra = mapOf(RoutineSteps.LOG to """[{"date":"2026-12-07","steps":["Dientes"]}]"""))
        assertEquals(setOf(1), RoutineSteps.done(imp, lunes))
        assertTrue(RoutineSteps.past(imp, lunes).isEmpty())
        val sigue = RoutineSteps.toggle(imp, 0, lunes)
        assertEquals(setOf(0, 1), RoutineSteps.done(sigue, lunes))
        assertNull(sigue.extra[RoutineSteps.LOG])
        // Un día que luego se completó no se duplica como «a medias».
        val completo = RoutineSteps.toggle(RoutineSteps.toggle(RoutineSteps.toggle(r0, 0, lunes), 1, lunes), 2, lunes)
        assertTrue(RoutineSteps.log(RoutineSteps.toggle(completo, 0, martes)).isEmpty())
    }

    // ---------------- Gestiones ----------------

    @Test fun gestionEsperandoDesdeSeRellenaSola() {
        val sent = ErrandCalc.SENT
        val nueva = Rec("e", "errand", "Beca", status = "Presentada")
        assertEquals("2026-12-07", ErrandCalc.fillSent(null, nueva, lunes).extra[sent])
        assertEquals("2026-12-01", ErrandCalc.fillSent(null, nueva.copy(extra = mapOf(sent to "2026-12-01")), lunes).extra[sent])
        assertNull(ErrandCalc.fillSent(null, nueva.copy(status = "Pendiente"), lunes).extra[sent])
        // De un estado que no es de espera a otro que sí: vuelve a contar desde hoy, salvo que se cambie a mano a la vez.
        val antes = Rec("e", "errand", "Beca", status = "Pendiente", extra = mapOf(sent to "2026-10-01"))
        assertEquals("2026-12-07", ErrandCalc.fillSent(antes, antes.copy(status = "Esperando respuesta"), lunes).extra[sent])
        assertEquals("2026-11-30", ErrandCalc.fillSent(antes, antes.copy(status = "Esperando respuesta", extra = mapOf(sent to "2026-11-30")), lunes).extra[sent])
        // Dentro de la espera (Presentada → En trámite) no se toca; al resolverla, tampoco.
        val pres = Rec("e", "errand", "Beca", status = "Presentada", extra = mapOf(sent to "2026-11-20"))
        assertEquals("2026-11-20", ErrandCalc.fillSent(pres, pres.copy(status = "En trámite"), lunes).extra[sent])
        assertEquals("2026-11-20", ErrandCalc.fillSent(pres, pres.copy(status = "Resuelta"), lunes).extra[sent])
        // Con los días de respuesta, el aviso de «sin respuesta» cuenta desde ahí.
        val conDias = ErrandCalc.fillSent(null, nueva.copy(extra = mapOf(ErrandCalc.RESPONSE_DAYS to "10")), lunes)
        assertEquals("2026-12-17", ErrandCalc.noResponseDay(conDias))
        // Al guardar en el almacén, igual (y el cambio de estado queda en el historial).
        val store = Store()
        val id = store.saveRec(Rec("", "errand", "Licencia"))
        store.saveRec(store.data.value.records.single().copy(status = "Presentada"))
        val r = store.data.value.records.single { it.id == id }
        assertEquals(Format.today().toString(), r.extra[sent])
        assertEquals(listOf("Creada · Pendiente", "Estado: Pendiente → Presentada"), r.entries.map { it.note })
    }

    // ---------------- Pantallas ----------------

    @Test fun mantenimientosDesdeLaFichaDelObjeto() {
        val store = Store()
        val id = store.saveRec(Rec("", "inventory", "Caldera"))
        rule.setContent { AllThisIosApp(store, Screen.RecordEdit("inventory", id)) }
        rule.onNodeWithTag("inventario-mantenimientos").performScrollTo().assertExists()
        // Con plantilla: sin «cada», el intervalo de la plantilla.
        rule.onNodeWithText("Revisión de la caldera de gas").performScrollTo().performClick()
        rule.onNodeWithTag("mantenimiento-guardar").performScrollTo().performClick()
        rule.waitForIdle()
        // A medida: cada 12 meses, con nota.
        rule.onNodeWithTag("mantenimiento-titulo").performScrollTo().performTextInput("Purgar radiadores")
        rule.onNodeWithTag("mantenimiento-cada").performScrollTo().performTextInput("12")
        rule.onNodeWithTag("mantenimiento-nota").performScrollTo().performTextInput("Llave en el cajón")
        rule.onNodeWithTag("mantenimiento-guardar").performScrollTo().performClick()
        rule.waitForIdle()
        var l = InventoryMaint.list(Store().data.value.records.single())
        assertEquals(listOf(Triple("Revisión de la caldera de gas", "boiler", null), Triple("Purgar radiadores", "", 12)), l.map { Triple(InventoryMaint.title(it), it.tpl, it.every) })
        assertEquals("Llave en el cajón", l[1].note)
        // «Hecho hoy» del primero (está sin hacer: toca hoy).
        rule.onNodeWithTag("mantenimiento-hecho-0").performScrollTo().performClick()
        rule.waitForIdle()
        l = InventoryMaint.list(Store().data.value.records.single())
        assertEquals(Format.today().toString(), l[0].last)
        rule.onNodeWithText("✓ Hecho hoy").performScrollTo().assertExists()
        // Quitar el segundo.
        rule.onNodeWithTag("mantenimiento-quitar-1").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(listOf("boiler"), InventoryMaint.list(Store().data.value.records.single()).map { it.tpl })
    }

    @Test fun gestionPresentadaDesdeElFormulario() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.RecordEdit("errand", null)) }
        rule.onNodeWithTag("campo-title").performTextInput("Licencia de obra")
        rule.onNodeWithText("Presentada").performScrollTo().performClick()
        rule.onNodeWithText("Se pone sola al pasar", substring = true).performScrollTo().assertExists()
        rule.onNodeWithTag("guardar-registro").assertIsDisplayed().performClick()
        rule.waitForIdle()
        val r = Store().data.value.records.single()
        assertEquals(Format.today().toString(), r.extra[ErrandCalc.SENT])
        assertEquals(listOf("Creada · Presentada"), r.entries.map { it.note })
    }

    @Test fun rutinaEnseñaLosDiasAnteriores() {
        val store = Store()
        val today = Format.today()
        val ayer = today.mas(-1).toString()
        val anteayer = today.mas(-2).toString()
        val id = store.saveRec(Rec("", "routine", "Noche", note = "Recoger\nDientes\nLeer", history = listOf(anteayer),
            extra = mapOf(RoutineSteps.LOG to """[{"date":"$ayer","steps":["Dientes"]}]""")))
        rule.setContent { AllThisIosApp(store, Screen.RecordEdit("routine", id)) }
        rule.onNodeWithTag("pasos-anteriores").performScrollTo().assertExists()
        rule.onNodeWithText("${Format.date(ayer)}: 1 de 3 pasos (Dientes)").performScrollTo().assertExists()
        rule.onNodeWithText("${Format.date(anteayer)}: hecha").performScrollTo().assertExists()
    }

    @Test fun resumenDelCicloConSoloDias() {
        val store = Store()
        val today = Format.today()
        listOf(-60, -59, -32, -31, -4, -3).forEach { store.saveRec(Rec("", "cycleday", "", date = today.mas(it).toString(), status = "Medio")) }
        rule.setContent { AllThisIosApp(store, Screen.Records("health.cycle", 0)) }
        rule.onNodeWithTag("resumen").assertExists()
        rule.onNodeWithText("Ciclo medio: 28 días", substring = true).assertExists()
    }
}
