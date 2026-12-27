package com.allthis.ios

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.allthis.core.common.modules.NodeTree
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Cycle
import com.allthis.ios.data.Days
import com.allthis.ios.data.Format
import com.allthis.ios.data.Rec
import com.allthis.ios.data.RecordSpecs
import com.allthis.ios.data.ReminderPlan
import com.allthis.ios.data.Store
import com.allthis.ios.data.Tone
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Secciones hechas con registros (plantas, despensa, hábitos, vehículos…). */
class RecordsTest {
    @get:Rule val rule = createComposeRule()

    @Before fun carpetaVacia() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-registros").toFile().path)
    }

    private val today = LocalDate(2026, 12, 7)

    @Test fun cadaSeccionExisteEnElArbolDeAndroid() {
        val sueltas = setOf("finance.subscriptions") // se abre desde Finanzas
        RecordSpecs.nodes.filter { it.nodeId !in sueltas }.forEach { assertNotNull(NodeTree.byId(it.nodeId), it.nodeId) }
        val kinds = RecordSpecs.allKinds.map { it.kind }
        assertEquals(kinds.size, kinds.toSet().size, "tipos repetidos")
    }

    @Test fun riegoAvisaCuandoToca() {
        val p = RecordSpecs.plants
        val base = Rec("p", "plant", "Potus", everyDays = 7)
        assertEquals(Tone.WARN, p.badge(base, today)!!.tone) // nunca regada
        assertEquals(Tone.GOOD, p.badge(base.copy(date = "2026-12-05"), today)!!.tone)
        assertEquals("Toca regar hoy", p.badge(base.copy(date = "2026-11-30"), today)!!.text)
        assertEquals(Tone.BAD, p.badge(base.copy(date = "2026-11-20"), today)!!.tone)
    }

    @Test fun rachaDeDiasSeguidos() {
        assertEquals(3, Days.streak(listOf("2026-12-05", "2026-12-06", "2026-12-07", "2026-12-01"), today))
        assertEquals(2, Days.streak(listOf("2026-12-05", "2026-12-06"), today)) // aún no hecho hoy
        assertEquals(0, Days.streak(listOf("2026-12-04"), today))
    }

    @Test fun cumple29DeFebrero() {
        assertEquals(LocalDate(2027, 2, 28), Days.nextYearly("2000-02-29", today))
        assertEquals(LocalDate(2026, 12, 25), Days.nextYearly("1990-12-25", today))
    }

    @Test fun cicloCalculaLaProxima() {
        val l = listOf("2026-09-01", "2026-09-29", "2026-10-27", "2026-11-24").map { Rec(it, "cycle", "", date = it) }
        // Primera línea como antes; debajo van el día del ciclo, los días fértiles estimados y el aviso de que es una estimación.
        assertEquals("Ciclo medio: 28 días · Próxima regla: ${Format.date("2026-12-22")} (en 15 días)", Cycle.summary(l, today)!!.lines().first())
    }

    @Test fun despensaAvisaDeCaducidad() {
        val r = Rec("d", "pantry", "Yogur", endDate = "2026-12-09")
        assertEquals(Tone.WARN, RecordSpecs.pantry.badge(r, today)!!.tone)
        val d = AppData(remindersOn = true, records = listOf(r))
        val plan = ReminderPlan.plan(d, LocalDateTime(2026, 12, 7, 7, 0))
        assertEquals(listOf("allthis.rec.d"), plan.map { it.id })
        assertTrue(ReminderPlan.plan(d.copy(records = listOf(r.copy(done = true))), LocalDateTime(2026, 12, 7, 7, 0)).isEmpty())
    }

    @Test fun accionDeHoySeDeshaceSiSeRepite() {
        val store = Store()
        val id = store.saveRec(Rec("", "habit", "Leer"))
        store.recAction(id)
        val hoy = Format.today().toString()
        assertEquals(listOf(hoy), store.data.value.records.single().history)
        store.recAction(id)
        assertTrue(store.data.value.records.single().history.isEmpty())
    }

    @Test fun plantaNuevaSeGuardaYSeRiega() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Records("home.plants")) }
        rule.onNodeWithTag("anadir-registro").performClick()
        rule.onNodeWithTag("campo-title").performTextInput("Potus")
        rule.onNodeWithTag("campo-place").performTextInput("Salón")
        rule.onNodeWithTag("campo-every_days").performTextInput("7")
        rule.onNodeWithTag("guardar-registro").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Potus").assertExists()
        rule.onNodeWithText("Toca regar").assertExists()
        rule.onNodeWithText("Regada hoy").performClick()
        rule.waitForIdle()
        val p = Store().data.value.records.single()
        assertEquals("Potus", p.title)
        assertEquals("Salón", p.place)
        assertEquals(7, p.everyDays)
        assertEquals(Format.today().toString(), p.date)
        rule.onNodeWithText("Regada · en 7 días").assertExists()
    }

    @Test fun editarYMarcarComoGastado() {
        val store = Store()
        val id = store.saveRec(Rec("", "pantry", "Leche", number = 2.0, unit = "L"))
        rule.setContent { AllThisIosApp(store, Screen.RecordEdit("pantry", id)) }
        rule.onNodeWithTag("hecho").performClick()
        rule.onNodeWithTag("campo-title").performTextReplacement("Leche entera")
        rule.onNodeWithTag("guardar-registro").performClick()
        rule.waitForIdle()
        val r = Store().data.value.records.single()
        assertEquals("Leche entera", r.title)
        assertTrue(r.done)
    }

    @Test fun aparcarAquiGuardaLaUbicacion() {
        com.allthis.ios.data.Location.fake = com.allthis.ios.data.LatLon(42.85, -2.67)
        com.allthis.ios.data.Links.opened = null
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Records("garage.parking")) }
        rule.onNodeWithTag("aparcar-aqui").performClick()
        rule.waitForIdle()
        val r = Store().data.value.records.single()
        assertEquals(42.85, r.lat)
        rule.onNodeWithTag("lista-registros").performScrollToNode(androidx.compose.ui.test.hasText("Cómo volver")); rule.onNodeWithText("Cómo volver").performClick()
        assertEquals("https://maps.apple.com/?daddr=42.85,-2.67&dirflg=w", com.allthis.ios.data.Links.opened)
        com.allthis.ios.data.Location.fake = null
    }

    @Test fun finanzasLlevaASuscripciones() {
        rule.setContent { AllThisIosApp(Store(), Screen.Finance) }
        rule.onNodeWithTag("finanzas-mas").performClick()
        rule.onNodeWithText("Suscripciones y presupuestos ›").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Presupuestos").assertExists()
    }
}
