package com.allthis.ios

import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.CycleDays
import com.allthis.ios.data.CycleDiary
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.Format
import com.allthis.ios.data.GoTo
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.PdfRender
import com.allthis.ios.data.Rec
import com.allthis.ios.data.Store
import com.allthis.ios.data.startPeriod
import com.allthis.ios.data.undoCycleChange
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.plus
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Ciclo menstrual, pantalla nueva (11-dic): recorridos de la interfaz con el día de hoy de verdad. */
class CicloPantallaTest {
    @get:Rule val rule = createComposeRule()

    @Before fun carpetaVacia() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-ciclo").toFile().path)
        Biometrics.available = "Face ID"
        NodeLock.lockAll()
    }

    @After fun limpiar() {
        Biometrics.available = "Face ID"
        PdfRender.fail = false
        NodeLock.lockAll()
        com.allthis.core.designsystem.theme.ThemeState.current = com.allthis.core.designsystem.theme.AppThemes.Sage
    }

    private val today = Format.today()
    private fun ago(n: Int) = today.plus(-n, DateTimeUnit.DAY).toString()

    /** Dos ciclos de 28 días ya terminados. */
    private fun conDatos(store: Store) {
        store.saveRec(Rec("", "period", "", date = ago(56), number = 5.0))
        store.saveRec(Rec("", "period", "", date = ago(28), number = 5.0))
    }

    /** Toca [tag]; si está dentro de algo que se desplaza, primero lo trae a la vista. */
    private fun click(tag: String) {
        val node = rule.onNodeWithTag(tag)
        runCatching { node.performScrollTo() }
        node.performClick()
        rule.waitForIdle()
    }

    @Test fun asistenteDePrimerUso() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Cycle) }
        rule.onNodeWithTag("ciclo-asistente").assertExists()
        fun paso() = rule.onNodeWithTag("ciclo-asistente-progreso").fetchSemanticsNode().config.let {
            it[androidx.compose.ui.semantics.SemanticsProperties.ContentDescription].single() to it[androidx.compose.ui.semantics.SemanticsProperties.ProgressBarRangeInfo].current
        }
        assertEquals("Paso 1 de 3" to 1f, paso())
        click("ciclo-asistente-ayer")
        click("ciclo-asistente-siguiente")
        assertEquals("Paso 2 de 3" to 2f, paso())
        click("ciclo-asistente-ciclo-mas")
        rule.onNodeWithTag("ciclo-asistente-ciclo-valor").assertExists()
        click("ciclo-asistente-siguiente-2")
        assertEquals("Paso 3 de 3" to 3f, paso())
        click("ciclo-asistente-empezar")
        val d = Store().data.value
        assertEquals(listOf("period" to ago(1)), d.records.map { it.kind to it.date })
        assertNull(d.records.single().number)
        assertEquals(29 to 5, d.cycleTypical to d.cyclePeriodTypical)
        assertTrue(d.records.none { it.kind == "cycleday" })
        rule.onNodeWithTag("ciclo-asistente").assertDoesNotExist()
        rule.onNodeWithTag("ciclo-anillo").assertExists()
        // La regla de ayer está en curso: el botón dice «Ha terminado».
        rule.onNodeWithTag("ciclo-termino").assertExists()
    }

    @Test fun asistenteAhoraNo() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Cycle) }
        click("ciclo-asistente-saltar")
        assertTrue(Store().data.value.cycleSetupSkipped)
        rule.onNodeWithTag("ciclo-asistente").assertDoesNotExist()
        rule.onNodeWithTag("ciclo-sin-reglas").assertExists()
        rule.onNodeWithTag("ciclo-empezo").assertExists()
        rule.onNodeWithTag("ciclo-aviso-legal").assertExists()
    }

    @Test fun anilloYBotonGrande() {
        val store = Store()
        conDatos(store)
        rule.setContent { AllThisIosApp(store, Screen.Cycle) }
        click("ciclo-pestana-hoy")
        rule.onNodeWithTag("ciclo-anillo").assert(hasContentDescription("Día", substring = true))
        rule.onNodeWithTag("ciclo-prediccion").assertExists()
        rule.onNodeWithTag("ciclo-confianza").assertExists()
        click("ciclo-empezo")
        val started = Store().data.value.records.single { it.date == today.toString() }
        assertNull(started.number)
        rule.onNodeWithTag("ciclo-apuntado").assertExists()
        click("ciclo-termino")
        assertEquals(1.0, Store().data.value.records.single { it.date == today.toString() }.number)
        assertEquals(3, Store().data.value.records.size)
        rule.onNodeWithTag("ciclo-empezo").assertExists()
    }

    @Test fun deshacerMandaALaPapelera() {
        val store = Store()
        val id = store.startPeriod(today)!!
        assertNull(store.startPeriod(today))
        store.undoCycleChange(id, null)
        assertTrue(store.data.value.records.none { it.id == id })
        assertTrue(store.data.value.trash.isNotEmpty())
    }

    @Test fun calendarioAbreElDiaYGuarda() {
        val store = Store()
        conDatos(store)
        rule.setContent { AllThisIosApp(store, Screen.Cycle) }
        click("ciclo-pestana-calendario")
        rule.onNodeWithTag("ciclo-cal").assertExists()
        rule.onNodeWithTag("ciclo-cal-mes").assertExists()
        click("ciclo-cal-dia-$today")
        rule.onNodeWithTag("ciclo-registro").assertExists()
        click("ciclo-flujo-3")
        click("ciclo-sintoma-Cólicos")
        click("ciclo-guardar")
        val day = Store().data.value.records.single { it.kind == "cycleday" }
        assertEquals(today.toString(), day.date)
        assertEquals("Medio", day.status)
        assertEquals(listOf("Cólicos"), CycleDays.symptomsOf(day))
        // De vuelta en el calendario, el día sale en la lista del mes.
        rule.onNodeWithTag("ciclo-cal-lista").assertExists()
    }

    @Test fun loIntimoVaPlegado() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.CycleDay(today.toString())) }
        rule.onNodeWithTag("ciclo-relaciones").assertDoesNotExist()
        click("ciclo-intimo")
        rule.onNodeWithTag("ciclo-relaciones").assertExists()
        click("ciclo-relaciones")
        click("ciclo-proteccion-1")
        // La temperatura mal escrita no deja guardar; bien escrita, sí.
        click("ciclo-mas")
        rule.onNodeWithTag("ciclo-temp").performScrollTo()
        rule.onNodeWithTag("ciclo-temp").performTextInput("99")
        rule.waitForIdle()
        click("ciclo-guardar")
        assertTrue(Store().data.value.records.isEmpty())
        rule.onNodeWithTag("ciclo-temp").performTextReplacement("36,7")
        rule.waitForIdle()
        click("ciclo-guardar")
        val day = Store().data.value.records.single()
        assertEquals("Sí" to "Con protección", day.extra[CycleDays.SEX] to day.extra[CycleDays.PROTECTION])
        assertEquals("36.7", day.extra[CycleDiary.tempKey])
    }

    @Test fun cambiosSinGuardarPreguntan() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.CycleDay(today.toString())) }
        click("ciclo-flujo-2")
        rule.onNodeWithContentDescription("Volver").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("ciclo-cambios-guardar").performClick()
        rule.waitForIdle()
        assertEquals("Ligero", Store().data.value.records.single().status)
    }

    @Test fun diaAnteriorGuardaYPasa() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.CycleDay(today.toString())) }
        // No se puede pasar de hoy.
        click("ciclo-dia-siguiente")
        rule.onNodeWithTag("ciclo-registro-dia").assertExists()
        click("ciclo-flujo-4")
        click("ciclo-dia-anterior")
        click("ciclo-flujo-3")
        click("ciclo-guardar")
        val days = Store().data.value.records.sortedBy { it.date }
        assertEquals(listOf(ago(1) to "Medio", today.toString() to "Abundante"), days.map { it.date to it.status })
    }

    @Test fun historialConGraficoYRegistrosAntiguos() {
        val store = Store()
        conDatos(store)
        rule.setContent { AllThisIosApp(store, Screen.Cycle) }
        click("ciclo-pestana-historial")
        rule.onNodeWithTag("ciclo-media").assertExists()
        rule.onNodeWithTag("ciclo-grafico").assertExists()
        rule.onNodeWithTag("ciclo-lista-ciclos").assertExists()
        click("ciclo-registros-antiguos")
        // La lista de siempre, con su tarjeta del aviso.
        rule.onNodeWithTag("ciclo-aviso").assertExists()
    }

    @Test fun ajustesDeAvisosYPastilla() {
        val store = Store()
        conDatos(store)
        rule.setContent { AllThisIosApp(store, Screen.Cycle) }
        click("ciclo-ajustes")
        click("ciclo-aviso-on")
        click("ciclo-aviso-2dias")
        click("ciclo-pastilla-on")
        val d = Store().data.value
        assertTrue(d.cycleReminder && d.cycleRemind2 && d.cyclePill)
        assertFalse(d.cycleRemindDay || d.cycleRemindFertile || d.cycleReminderSay)
        click("ciclo-pastilla-hora-08:00")
        assertEquals("08:00", Store().data.value.cyclePillTime)
        rule.onNodeWithContentDescription("Volver").performClick()
        rule.waitForIdle()
        click("ciclo-pestana-hoy")
        click("ciclo-pastilla-hoy")
        assertTrue(CycleDiary.pill(Store().data.value.records.single { it.kind == "cycleday" }))
    }

    @Test fun modoEmbarazoDesdeAjustes() {
        val store = Store()
        conDatos(store)
        rule.setContent { AllThisIosApp(store, Screen.Cycle) }
        click("ciclo-ajustes")
        click("ciclo-embarazo")
        assertEquals(ago(28), Store().data.value.cyclePregnancyLmp)
        rule.onNodeWithTag("ciclo-embarazo-semana").assertExists()
        click("ciclo-embarazo")
        click("ciclo-embarazo-salir")
        assertEquals("", Store().data.value.cyclePregnancyLmp)
        click("ciclo-embarazo")
        rule.onNodeWithContentDescription("Volver").performClick()
        rule.waitForIdle()
        click("ciclo-pestana-hoy")
        rule.onNodeWithTag("ciclo-embarazo-anillo").assertExists()
        rule.onNodeWithTag("ciclo-empezo").assertDoesNotExist()
    }

    @Test fun protegerLaSeccion() {
        val store = Store()
        conDatos(store)
        rule.setContent { AllThisIosApp(store, Screen.Cycle) }
        click("ciclo-pestana-hoy")
        rule.onNodeWithTag("ciclo-proteger").assertExists()
        click("ciclo-proteger-on")
        assertTrue("health.cycle" in Store().data.value.lockedNodes)
        // Ya estás dentro: sigue abierta y la tarjeta desaparece.
        rule.onNodeWithTag("ciclo-proteger").assertDoesNotExist()
        rule.onNodeWithTag("ciclo-anillo").assertExists()
    }

    @Test fun sinCodigoEnElIphone() {
        Biometrics.available = null
        val store = Store()
        conDatos(store)
        rule.setContent { AllThisIosApp(store, Screen.Cycle) }
        click("ciclo-pestana-hoy")
        rule.onNodeWithTag("ciclo-proteger-codigo").assertExists()
        click("ciclo-proteger-no")
        assertTrue(Store().data.value.cycleLockTipHidden)
        rule.onNodeWithTag("ciclo-proteger").assertDoesNotExist()
    }

    @Test fun exportarPdfYTexto() {
        val store = Store()
        conDatos(store)
        rule.setContent { AllThisIosApp(store, Screen.CycleExport) }
        click("ciclo-exportar-pdf")
        assertEquals("ciclo-$today.pdf", FileIo.sharedBytes?.first)
        assertEquals("Resumen del ciclo menstrual", PdfRender.last?.title)
        click("ciclo-exportar-texto")
        assertEquals("ciclo-$today.txt", FileIo.sharedBytes?.first)
        assertTrue(FileIo.sharedBytes!!.second.decodeToString().contains("no es un diagnóstico"))
        PdfRender.fail = true
        click("ciclo-exportar-pdf")
        rule.onNodeWithTag("ciclo-exportar-error").assertExists()
    }

    @Test fun temaNeonSinFallos() = temaOscuro("neon")

    @Test fun temaAmatistaSinFallos() = temaOscuro("amethyst")

    private fun temaOscuro(key: String) {
        val store = Store()
        conDatos(store)
        store.update { it.copy(themeKey = key) }
        rule.setContent { AllThisIosApp(store, Screen.Cycle) }
        rule.waitForIdle()
        assertTrue(com.allthis.core.designsystem.theme.ThemeState.current.isDark, key)
        click("ciclo-pestana-hoy")
        rule.onNodeWithTag("ciclo-anillo").assertExists()
        click("ciclo-pestana-calendario")
        rule.onNodeWithTag("ciclo-cal").assertExists()
        click("ciclo-pestana-historial")
        rule.onNodeWithTag("ciclo-grafico").assertExists()
    }

    @Test fun enrutadoYPrivacidad() {
        assertEquals(Screen.Cycle, IosAvailability.ready["health.cycle"])
        listOf(Screen.Cycle, Screen.CycleDay("2026-12-01"), Screen.CycleSettings, Screen.CycleExport).forEach { s ->
            assertEquals("health.cycle", screenNode(s), s.toString())
            assertNull(recentRefOf(s, 1L), s.toString())
        }
        assertTrue(GoTo.search("ciclo", IosAvailability.ready.keys, emptyList()).any { it.node == "health.cycle" || it.key == "health.cycle" })
        // Los registros antiguos siguen abriéndose como antes.
        assertEquals("health.cycle", screenNode(Screen.Records("health.cycle", 1)))
    }

    // ---------------- Revisión del 11-dic ----------------

    @Test fun asistenteSinDiaElegidoYFlechaDeArriba() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Cycle) }
        // Sin elegir día, «Siguiente» no deja seguir (no se apunta una regla que no se ha dado).
        rule.onNodeWithTag("ciclo-asistente-siguiente").assertIsNotEnabled()
        click("ciclo-asistente-7")
        click("ciclo-asistente-siguiente")
        rule.onNodeWithTag("ciclo-asistente-siguiente-2").assertExists()
        // La flecha de arriba retrocede un paso, igual que el gesto (sin salir ni perder lo elegido).
        rule.onNodeWithContentDescription("Volver").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("ciclo-asistente-siguiente").assertIsEnabled()
        click("ciclo-asistente-siguiente")
        click("ciclo-asistente-siguiente-2")
        click("ciclo-asistente-empezar")
        // Hace una semana con regla de 5 días: ya terminó, así que se guarda con su duración y no sale «en curso».
        val r = Store().data.value.records.single()
        assertEquals(ago(7) to 5.0, r.date to r.number)
        rule.onNodeWithTag("ciclo-empezo").assertExists()
    }

    @Test fun diaFuturoPuedeVolverAtras() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.CycleDay(today.plus(1, DateTimeUnit.DAY).toString())) }
        rule.onNodeWithTag("ciclo-registro-futuro").assertExists()
        click("ciclo-dia-anterior")
        rule.onNodeWithTag("ciclo-registro-futuro").assertDoesNotExist()
        rule.onNodeWithTag("ciclo-guardar").assertExists()
        assertTrue(Store().data.value.records.isEmpty())
    }

    @Test fun calendarioEnEmbarazoYVolverAHoy() {
        val store = Store()
        conDatos(store)
        store.update { it.copy(cyclePregnancyLmp = ago(28)) }
        rule.setContent { AllThisIosApp(store, Screen.Cycle) }
        click("ciclo-pestana-calendario")
        rule.onNodeWithText("Predicción en pausa", substring = true).assertExists()
        rule.onAllNodes(hasContentDescription("regla prevista", substring = true)).assertCountEquals(0)
        rule.onNodeWithTag("ciclo-cal-hoy").assertDoesNotExist()
        click("ciclo-cal-siguiente")
        rule.onNodeWithTag("ciclo-cal-hoy").assertExists()
        click("ciclo-cal-hoy")
        rule.onNodeWithTag("ciclo-cal-hoy").assertDoesNotExist()
        rule.onNodeWithTag("ciclo-cal-dia-$today").assertExists()
    }

    @Test fun haEmpezadoDiceSiYaHabiaUnInicioHoy() {
        val store = Store()
        conDatos(store)
        store.saveRec(Rec("", "period", "", date = today.toString(), number = 1.0))
        rule.setContent { AllThisIosApp(store, Screen.Cycle) }
        click("ciclo-pestana-hoy")
        click("ciclo-empezo")
        rule.onNodeWithText("Ya había un inicio de regla hoy.").assertExists()
        assertEquals(3, Store().data.value.records.size)
    }

    @Test fun exportarSinDatosNoComparte() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.CycleExport) }
        rule.onNodeWithTag("ciclo-exportar-pdf").assertIsNotEnabled()
        rule.onNodeWithTag("ciclo-exportar-texto").assertDoesNotExist()
    }
}
