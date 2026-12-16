package com.allthis.ios

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.allthis.ios.data.AppUpdates
import com.allthis.ios.data.CountdownEvent
import com.allthis.ios.data.Format
import com.allthis.ios.data.Store
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.plus
import org.junit.Before
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Visto en el iPhone (16-dic): volver a Ajustes empezaba desde arriba, pie con la versión vieja y «Próximos eventos» sin nada debajo. */
class VolverDondeEstabasTest {
    @get:Rule val rule = createComposeRule()

    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-volver").toFile().path)
    }

    private fun hay(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    @Test fun alVolverSigueDondeEstabaYAlAbrirDeNuevoEmpiezaArriba() {
        val store = Store().apply { update { it.copy(permGuide = 9) } }
        rule.setContent { AllThisIosApp(store, Screen.Home) }; rule.waitForIdle()
        rule.onNodeWithContentDescription("Ajustes").performClick(); rule.waitForIdle()
        assertFalse(hay("ir-versiones"))
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("ir-versiones")); rule.waitForIdle()
        rule.onNodeWithTag("ir-versiones").performClick(); rule.waitForIdle()
        assertTrue(hay("version-instalada"))
        rule.onNodeWithContentDescription("Volver").performClick(); rule.waitForIdle()
        assertTrue(hay("ir-versiones"), "Ajustes ha vuelto al principio")
        // Salir del todo y entrar otra vez: desde arriba.
        rule.onNodeWithContentDescription("Volver").performClick(); rule.waitForIdle()
        rule.onNodeWithContentDescription("Ajustes").performClick(); rule.waitForIdle()
        assertTrue(hay("ir-personalizar"))
        assertFalse(hay("ir-versiones"))
    }

    @Test fun elPieDiceLaVersionInstalada() {
        assertEquals("AllThis para iPhone · versión 0.15.0", AppUpdates.footer("0.15.0"))
        assertEquals("AllThis para iPhone", AppUpdates.footer(""))
    }

    @Test fun proximosEventosNoSeQuedaSinNada() {
        val day = Format.today().plus(DatePeriod(days = 40)).toString()
        val store = Store().apply { update { it.copy(permGuide = 9, events = listOf("a", "b").map { id -> CountdownEvent(id, "Cita $id", Format.today().toString(), day) }) } }
        rule.setContent { AllThisIosApp(store, Screen.Home) }; rule.waitForIdle()
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("inicio-eventos-arriba"))
        assertTrue(rule.onNodeWithTag("inicio-eventos-arriba").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString { it.text }.contains("arriba"))
    }
}
