package com.allthis.ios

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import com.allthis.ios.data.Job
import com.allthis.ios.data.NumInput
import com.allthis.ios.data.Rec
import com.allthis.ios.data.Store
import com.allthis.ios.data.WorkRate
import com.allthis.ios.data.saveJob
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Un número que no se entiende no borra el dato guardado (19-dic): antes «50.000 km» salía en rojo, pero «Guardar» lo dejaba vacío. */
class NumerosEscritosTest {
    @get:Rule val rule = createComposeRule()

    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-num").toFile().path) }

    @Test fun puntoOComaDecimal() {
        for ((t, v) in listOf("6,5" to 6.5, "6.5" to 6.5, "72.25" to 72.25, "1.200" to 1200.0, "1.200,5" to 1200.5, "1,200.5" to 1200.5, "1.200.000" to 1_200_000.0, "0.125" to 0.125, "-5" to -5.0, "12" to 12.0))
            assertEquals(v, NumInput.decimal(t), t)
        for (t in listOf("", "-", "seis", "6,5 kg", "1,2,3", "1e5", "5-3")) assertNull(NumInput.decimal(t), t)
    }

    @Test fun reglasDeLosNumeros() {
        for (t in listOf("", " ", "48000", "6,5", "48.000")) assertNull(NumInput.number(t), t)
        for (t in listOf("48mil", "50.000 km aprox", "-")) assertNotNull(NumInput.number(t), t)
        for (t in listOf("48000", "48.000", "48.000 km")) assertEquals(48000.0, com.allthis.ios.data.GarageNum.parse(t), t)
        for (t in listOf("", "0", "0,00", "12,50", "1.200", "35 €")) assertNull(NumInput.money(t), t)
        for (t in listOf("unos 400", ",", "12,50 al mes")) assertNotNull(NumInput.money(t), t)
        for (t in listOf("", "0", "30")) assertNull(NumInput.whole(t), t)
        for (t in listOf("-3", "2,5", "30 min")) assertNotNull(NumInput.whole(t), t)
        for (t in listOf("", "37,5", "40")) assertNull(NumInput.hours(t), t)
        assertNotNull(NumInput.hours("40 h")); assertNull(NumInput.months("6, 12")); assertNotNull(NumInput.months("junio, 12")); assertNotNull(NumInput.months("13"))
    }

    private fun bajar(tag: String) { rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag(tag)) }

    @Test fun vehiculoNoPierdeLosKilometros() {
        val s = Store()
        val id = s.saveRec(Rec("", "vehicle", "Coche de prueba", number = 48000.0, extra = mapOf("insuranceCents" to "35000")))
        rule.setContent { AllThisIosApp(s, Screen.Vehicle(id)) }
        bajar("vehiculo-km"); rule.onNodeWithTag("vehiculo-km").performTextReplacement("50.000 km aprox")
        bajar("vehiculo-guardar"); rule.onNodeWithTag("vehiculo-guardar").performClick()
        rule.waitForIdle()
        assertEquals(48000.0, s.data.value.records.single { it.id == id }.number)
        rule.onNodeWithTag("vehiculo-guardar").assertIsNotEnabled()
        bajar("vehiculo-km"); rule.onNodeWithTag("vehiculo-km").performTextReplacement("50000")
        bajar("vehiculo-seguro"); rule.onNodeWithTag("vehiculo-seguro").performTextReplacement("unos 400")
        bajar("vehiculo-guardar"); rule.onNodeWithTag("vehiculo-guardar").assertIsNotEnabled()
        bajar("vehiculo-seguro"); rule.onNodeWithTag("vehiculo-seguro").performTextReplacement("400")
        bajar("vehiculo-guardar"); rule.onNodeWithTag("vehiculo-guardar").assertIsEnabled().performClick()
        rule.waitForIdle()
        val v = s.data.value.records.single { it.id == id }
        assertEquals(50000.0, v.number); assertEquals("40000", v.extra["insuranceCents"])
    }

    /** Suscripciones, medicinas, despensa…: ni con «Guardar» ni al salir con la flecha se pierde el precio; lo demás sí se guarda. */
    @Test fun registroNoPierdeElPrecio() {
        val s = Store()
        val id = s.saveRec(Rec("", "subscription", "Música de prueba", amountCents = 999))
        fun guardado() = s.data.value.records.single { it.id == id }
        rule.setContent { AllThisIosApp(s, Screen.RecordEdit("subscription", id)) }
        bajar("campo-amount"); rule.onNodeWithTag("campo-amount").performTextReplacement("11,99 al mes")
        rule.onNodeWithTag("guardar-registro").performClick(); rule.waitForIdle()
        assertEquals(999L, guardado().amountCents)
        rule.onNodeWithTag("guardar-registro").assertIsNotEnabled()
        bajar("campo-title"); rule.onNodeWithTag("campo-title").performTextReplacement("Música cambiada")
        rule.onNodeWithContentDescription("Volver").performClick(); rule.waitForIdle()
        assertEquals("Música cambiada" to 999L, guardado().let { it.title to it.amountCents })
    }

    @Test fun repostajeNoSeGuardaSinElImporteMalEscrito() {
        val s = Store()
        val id = s.saveRec(Rec("", "vehicle", "Coche de prueba", number = 48000.0))
        rule.setContent { AllThisIosApp(s, Screen.Vehicle(id, 2)) }
        bajar("repostaje-litros"); rule.onNodeWithTag("repostaje-litros").performTextReplacement("40")
        bajar("repostaje-importe"); rule.onNodeWithTag("repostaje-importe").performTextReplacement("sesenta")
        bajar("repostaje-guardar"); rule.onNodeWithTag("repostaje-guardar").performClick()
        rule.waitForIdle()
        assertEquals(0, s.data.value.records.count { it.kind == "refuel" })
        bajar("repostaje-importe"); rule.onNodeWithTag("repostaje-importe").performTextReplacement("60")
        bajar("repostaje-km"); rule.onNodeWithTag("repostaje-km").performTextReplacement("48mil")
        bajar("repostaje-guardar"); rule.onNodeWithTag("repostaje-guardar").assertIsNotEnabled()
        bajar("repostaje-km"); rule.onNodeWithTag("repostaje-km").performTextReplacement("48500")
        bajar("repostaje-guardar"); rule.onNodeWithTag("repostaje-guardar").performClick()
        rule.waitForIdle()
        val r = s.data.value.records.single { it.kind == "refuel" }
        assertEquals(6000L, r.amountCents); assertEquals(48500.0, r.target)
    }

    @Test fun empleoNoPierdeElSueldoNiLasTarifas() {
        val s = Store()
        val id = s.saveJob(Job("", "Empresa de prueba", weeklyHours = 35.0, baseMonthlyCents = 180000, rates = listOf(WorkRate("Normal", 1500))))
        rule.setContent { AllThisIosApp(s, Screen.Work) }
        rule.waitForIdle(); rule.onNodeWithText("Editar").performClick(); rule.waitForIdle()
        bajar("tarifa-Normal"); rule.onNodeWithTag("tarifa-Normal").performTextReplacement("quince")
        bajar("empleo-guardar"); rule.onNodeWithTag("empleo-guardar").performClick()
        rule.waitForIdle()
        s.data.value.jobs.single { it.id == id }.let { assertEquals(1500L, it.rates.single().cents); assertEquals(35.0, it.weeklyHours); assertEquals(180000L, it.baseMonthlyCents) }
        rule.onNodeWithTag("empleo-guardar").assertIsNotEnabled()
        bajar("tarifa-Normal"); rule.onNodeWithTag("tarifa-Normal").performTextReplacement("16")
        bajar("empleo-guardar"); rule.onNodeWithTag("empleo-guardar").performClick()
        rule.waitForIdle()
        assertEquals(1600L, s.data.value.jobs.single { it.id == id }.rates.single().cents)
    }
}
