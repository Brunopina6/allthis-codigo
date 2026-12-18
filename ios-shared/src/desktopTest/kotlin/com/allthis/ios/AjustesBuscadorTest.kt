package com.allthis.ios

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.allthis.ios.data.Store
import com.allthis.ios.ui.SettingsSearch
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Rediseño (orden 6 de Codex): buscar en Ajustes lleva al ajuste exacto. */
class AjustesBuscadorTest {
    @get:Rule val rule = createComposeRule()

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-ajustes").toFile().path)
    }

    @Test fun buscaSinTildesNiMayusculas() {
        assertEquals(listOf("alarmas"), SettingsSearch.find("alarma").map { it.id })
        assertEquals(setOf("copia", "copia-auto"), SettingsSearch.find("COPIA").map { it.id }.toSet())
        assertEquals(listOf("tema"), SettingsSearch.find("oscuro").map { it.id })
        assertEquals(listOf("copia-auto"), SettingsSearch.find("copia automatica").map { it.id })
        assertTrue(SettingsSearch.find("   ").isEmpty())
        assertTrue(SettingsSearch.find("zzz").isEmpty())
        // Cada entrada lleva a un sitio, y solo a uno; sin claves repetidas.
        SettingsSearch.all.forEach { assertTrue((it.anchor == null) != (it.screen == null), it.id) }
        assertEquals(SettingsSearch.all.size, SettingsSearch.all.map { it.id }.toSet().size)
    }

    @Test fun alarmaBajaHastaLasAlarmasDeVerdad() {
        rule.setContent { AllThisIosApp(Store(), Screen.Settings) }
        rule.onNodeWithTag("ajustes-buscar").performTextInput("alarma")
        rule.onNodeWithTag("ajustes-resultado-alarmas").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("ajustes-resultados").assertDoesNotExist()
        rule.onNodeWithTag("alarmas-reales-tarjeta").assertIsDisplayed()
    }

    @Test fun copiaBajaHastaElApartadoYCopiaAutomaticaAbreSuPantalla() {
        rule.setContent { AllThisIosApp(Store(), Screen.Settings) }
        rule.onNodeWithTag("ajustes-buscar").performTextInput("copia")
        rule.onNodeWithTag("ajustes-resultado-copia").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Copia de seguridad").assertIsDisplayed()
        rule.onNodeWithTag("ajustes-buscar").performTextInput("copia automática")
        rule.onNodeWithTag("ajustes-resultado-copia-auto").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("ajustes-buscar").assertDoesNotExist()
    }

    @Test fun sinResultadosLoDiceYBorrarVuelveALaLista() {
        rule.setContent { AllThisIosApp(Store(), Screen.Settings) }
        rule.onNodeWithTag("ajustes-buscar").performTextInput("zzz")
        rule.onNodeWithTag("ajustes-sin-resultados").assertExists()
        rule.onNodeWithTag("ajustes-buscar").performTextClearance()
        rule.waitForIdle()
        rule.onNodeWithTag("ir-personalizar").assertExists()
    }
}
