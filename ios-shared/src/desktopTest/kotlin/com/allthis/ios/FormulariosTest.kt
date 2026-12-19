package com.allthis.ios

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.allthis.ios.data.Store
import com.allthis.ios.ui.LocalTestSafeArea
import org.jetbrains.skia.EncodedImageFormat
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Rediseño de formularios (orden 6): «Guardar» siempre a la vista y el error junto al campo. */
class FormulariosTest {
    @get:Rule val rule = createComposeRule()

    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-form").toFile().path) }

    /** Pantalla, «Guardar», campo del nombre y su error. */
    private class Caso(val nombre: String, val screen: Screen, val guardar: String, val campo: String, val error: String?)

    private val casos = listOf(
        Caso("tarea", Screen.TaskEdit(null), "guardar-tarea", "tarea-editar-titulo", "tarea-error-titulo"),
        Caso("cita", Screen.EntryEdit(null, null), "guardar-cita", "cita-titulo", "cita-error-titulo"),
        Caso("cuenta", Screen.CountdownEdit(null), "guardar-evento", "evento-titulo", "evento-error-titulo"),
        Caso("acontecimiento", Screen.FamilyEventEdit(null), "acontecimiento-guardar", "acontecimiento-titulo", "acontecimiento-error-titulo"),
        Caso("persona", Screen.MemberEdit(null), "persona-guardar", "persona-nombre", null),
        Caso("registro", Screen.RecordEdit("subscription", null), "guardar-registro", "campo-title", null),
        Caso("nota", Screen.NoteEdit(null), "guardar", "nota-titulo", null),
    )

    /** SE (320 pt) con letra al 150 % y el teclado puesto (260 pt): sin desplazar, «Guardar» se ve entero por encima del teclado. */
    @Test fun guardarSeVeConTecladoYLetraGrande() {
        val s = Store()
        var caso by mutableStateOf(casos.first())
        var abajo by mutableStateOf(0)
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1.5f), LocalTestSafeArea provides WindowInsets(0, 20, 0, abajo)) {
                Box(Modifier.testTag("raiz").requiredSize(320.dp, 568.dp)) { key(caso.nombre) { AllThisIosApp(s, caso.screen) } }
            }
        }
        for (c in casos) for (teclado in listOf(0, 260)) {
            caso = c; abajo = teclado; rule.waitForIdle()
            val raiz = rule.onNodeWithTag("raiz").fetchSemanticsNode().boundsInRoot
            val b = rule.onNodeWithTag(c.guardar).assertIsDisplayed().fetchSemanticsNode()
            assertTrue(b.boundsInRoot.bottom <= raiz.top + 568 - teclado + 1f, "${c.nombre}: «Guardar» detrás del teclado, ${b.boundsInRoot}")
            assertTrue(b.boundsInRoot.height >= 43.5f && b.boundsInRoot.height >= b.size.height - 1f, "${c.nombre}: «Guardar» recortado")
        }
    }

    @Test fun errorJuntoAlCampoSoloDespuesDeTocarlo() {
        val s = Store()
        var caso by mutableStateOf(casos.first())
        rule.setContent { key(caso.nombre) { AllThisIosApp(s, caso.screen) } }
        for (c in casos.filter { it.error != null }) {
            caso = c; rule.waitForIdle()
            rule.onNodeWithTag(c.guardar).assertIsDisplayed().assertIsNotEnabled()
            rule.onNodeWithTag(c.error!!).assertDoesNotExist()
            rule.onNodeWithTag(c.campo).performTextInput("Prueba")
            rule.onNodeWithTag(c.campo).performTextClearance()
            rule.onNodeWithTag(c.error).assertIsDisplayed()
            val campo = rule.onNodeWithTag(c.campo).fetchSemanticsNode().boundsInRoot
            val error = rule.onNodeWithTag(c.error).fetchSemanticsNode().boundsInRoot
            assertTrue(error.top >= campo.bottom && error.top - campo.bottom < 40f, "${c.nombre}: el error va debajo de su campo")
        }
    }

    /** Guarda una vez y vuelve: la cita con el botón fijo. */
    @Test fun guardarFijoGuardaUnaSolaVez() {
        val s = Store()
        rule.setContent { AllThisIosApp(s, Screen.EntryEdit(null, null)) }
        rule.onNodeWithTag("cita-titulo").performTextInput("Dentista de prueba")
        rule.onNodeWithTag("guardar-cita").performClick()
        rule.waitForIdle()
        assertEquals(listOf("Dentista de prueba"), s.data.value.calendar.map { it.title })
    }

    @Test fun capturas() {
        val out = File(System.getProperty("allthis.capturas.dir") ?: "build/capturas-rediseno").apply { mkdirs() }
        for (c in casos) for ((ancho, letra) in listOf(320 to 1.5f, 430 to 1f)) {
            val s = Store().also { st -> st.update { it.copy(themeKey = "sage", animationsOn = false) } }
            val scene = ImageComposeScene(ancho * 2, 1200, Density(2f, letra)) { CompositionLocalProvider(LocalTestSafeArea provides WindowInsets(0, 40, 0, 0)) { AllThisIosApp(s, c.screen) } }
            var t = 0L; repeat(8) { scene.render(t); t += 16_000_000 }
            val f = File(out, "formulario-${c.nombre}_$ancho-${(letra * 100).toInt()}.png")
            f.writeBytes(scene.render(t).encodeToData(EncodedImageFormat.PNG)!!.bytes); scene.close()
            assertTrue(f.length() > 10_000, f.name)
        }
    }
}
