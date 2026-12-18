package com.allthis.ios

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.allthis.ios.data.Store
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Rediseño de formularios (orden 6): «Guardar» siempre a la vista y el error junto al campo. */
class FormulariosTest {
    @get:Rule val rule = createComposeRule()

    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-form").toFile().path) }

    @Test fun guardarFijoYErrorJuntoAlCampo() {
        rule.setContent { AllThisIosApp(Store(), Screen.TaskEdit(null)) }
        // Sin desplazar: la barra de guardar está fuera de la parte que se mueve.
        rule.onNodeWithTag("guardar-tarea").assertIsDisplayed().assertIsNotEnabled()
        rule.onNodeWithTag("tarea-error-titulo").assertDoesNotExist()
        rule.onNodeWithTag("tarea-editar-titulo").performTextInput("Prueba")
        rule.onNodeWithTag("tarea-editar-titulo").performTextClearance()
        rule.onNodeWithTag("tarea-error-titulo").assertIsDisplayed()
        rule.onNodeWithTag("guardar-tarea").assertIsDisplayed()
    }
}
