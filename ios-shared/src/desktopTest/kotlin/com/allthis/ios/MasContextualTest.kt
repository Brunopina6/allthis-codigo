package com.allthis.ios

import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import com.allthis.core.common.modules.NodeIds
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Rec
import com.allthis.ios.data.Store
import com.allthis.ios.data.addDemo
import com.allthis.ios.ui.QuickAddContext
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertNull

/** Rediseño (orden 6 de Codex): el «+» central sugiere lo propio de la pantalla, sin abrir nada solo. */
class MasContextualTest {
    @get:Rule val rule = createComposeRule()

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-mas").toFile().path)
        QuickAddContext.from = null; QuickAddContext.writeMovement = false
    }

    /** 27-dic: «Añadir › Gasto» llega al importe ya listo; antes dejaba en el resumen y había que buscar el formulario. */
    @Test fun anadirGastoLlegaAlImporte() {
        val store = Store(); store.addDemo()
        rule.setContent { AllThisIosApp(store, Screen.Home) }
        rule.onNodeWithTag("barra-anadir").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("rapido-money").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("importe").assertIsDisplayed().assertIsFocused()
        assertFalse(QuickAddContext.writeMovement, "solo la primera vez")
    }

    @Test fun finanzasDesdeSuSitioSeAbrePorElResumen() {
        val store = Store(); store.addDemo()
        rule.setContent { AllThisIosApp(store, Screen.Finance) }
        rule.waitForIdle(); assertTrue(rule.onAllNodesWithTag("importe").fetchSemanticsNodes().none { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Focused) == true })
    }

    @Test fun repostajeVaAlCocheQueToca() {
        fun car(id: String, archived: Boolean = false) = Rec(id = id, kind = "vehicle", title = id, extra = if (archived) mapOf(com.allthis.ios.data.GarageMore.KEY_ARCHIVED to "1") else emptyMap())
        fun con(vararg r: Rec) = AppData(records = r.toList())
        assertEquals(Screen.Garage, QuickAddContext.refuelScreen(con(), null))
        assertEquals(Screen.Vehicle("a", 2), QuickAddContext.refuelScreen(con(car("a")), null))
        assertEquals(Screen.Garage, QuickAddContext.refuelScreen(con(car("a"), car("b")), null))
        assertEquals(Screen.Vehicle("b", 2), QuickAddContext.refuelScreen(con(car("a"), car("b")), Screen.Vehicle("b")))
        assertEquals(Screen.Garage, QuickAddContext.refuelScreen(con(car("a"), car("b")), Screen.Vehicle("borrado")))
        assertEquals(Screen.Vehicle("a", 2), QuickAddContext.refuelScreen(con(car("a"), car("viejo", archived = true)), null))
    }

    @Test fun sugerenciaSegunPantalla() {
        assertEquals("task", QuickAddContext.keyFor(Screen.Calendar))
        assertEquals("money", QuickAddContext.keyFor(Screen.Finance))
        assertEquals("shopping", QuickAddContext.keyFor(Screen.Area(NodeIds.AREA_SHOPPING)))
        assertEquals("refuel", QuickAddContext.keyFor(Screen.Garage))
        assertNull(QuickAddContext.keyFor(Screen.Home))
        assertNull(QuickAddContext.keyFor(null))
        assertEquals(listOf("b", "a", "c"), QuickAddContext.ordered(listOf("a", "b", "c"), { it }, "b"))
        assertEquals(listOf("a", "b", "c"), QuickAddContext.ordered(listOf("a", "b", "c"), { it }, null))
        assertEquals(listOf("a", "b", "c"), QuickAddContext.ordered(listOf("a", "b", "c"), { it }, "z"))
    }

    @Test fun desdeAgendaSugiereRecordatorioYDesdeInicioNada() {
        rule.setContent { AllThisIosApp(Store(), Screen.Calendar) }
        rule.onNodeWithTag("barra-anadir").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("rapido-sugerido", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("rapido-task").assertExists()
    }

    /** Rediseño (orden 6): la Agenda conserva vista y día al volver de crear una cita. */
    @Test fun agendaConservaVistaYDiaAlVolver() {
        rule.setContent { AllThisIosApp(Store(), Screen.Calendar) }
        rule.onNodeWithText("Día").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("dia-relativo").assertExists()
        rule.onNodeWithContentDescription("Nueva cita").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Volver").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("dia-relativo").assertExists()
    }

    @Test fun desdeInicioSinSugerencia() {
        rule.setContent { AllThisIosApp(Store(), Screen.Home) }
        rule.onNodeWithTag("barra-anadir").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("rapido-task").assertExists()
        rule.onNodeWithTag("rapido-sugerido", useUnmergedTree = true).assertDoesNotExist()
    }
}
