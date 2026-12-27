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
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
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

    /** Los que abren tras un paso previo. Sin desplazar, «Guardar» se ve entero con el teclado. */
    private fun guardarALaVista(nombre: String, screen: Screen, guardar: String, s: Store = Store(), pasos: () -> Unit = {}) {
        var abajo by mutableStateOf(0); var letra by mutableStateOf(1f); var ancho by mutableStateOf(320)
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, letra), LocalTestSafeArea provides WindowInsets(0, 20, 0, abajo)) {
                Box(Modifier.testTag("raiz").requiredSize(ancho.dp, 568.dp)) { AllThisIosApp(s, screen) }
            }
        }
        pasos(); rule.waitForIdle()
        letra = 1.5f; abajo = 260; rule.waitForIdle()
        val raiz = rule.onNodeWithTag("raiz").fetchSemanticsNode().boundsInRoot
        val b = rule.onNodeWithTag(guardar).assertIsDisplayed().fetchSemanticsNode()
        assertTrue(b.boundsInRoot.bottom <= raiz.top + 568 - 260 + 1f, "$nombre: «Guardar» detrás del teclado, ${b.boundsInRoot}")
        assertTrue(b.boundsInRoot.height >= 43.5f && b.boundsInRoot.height >= b.size.height - 1f, "$nombre: «Guardar» recortado")
        // Y queda sitio para ver lo que se escribe: entre la cabecera y «Guardar» cabe al menos un campo (56).
        val cabecera = rule.onNodeWithContentDescription("Volver").fetchSemanticsNode().boundsInRoot
        assertTrue(b.boundsInRoot.top - 11 - (cabecera.center.y * 2 - raiz.top - 20) >= 56f, "$nombre: no queda sitio para los campos, $cabecera ${b.boundsInRoot}")
        val dir = System.getProperty("allthis.capturas.dir") ?: return
        fun foto(n: String) { rule.waitForIdle(); File(dir).mkdirs(); File(dir, "paso-$nombre-$n.png").writeBytes(org.jetbrains.skia.Image.makeFromBitmap(rule.onNodeWithTag("raiz").captureToImage().asSkiaBitmap()).encodeToData()!!.bytes) }
        foto("320-150-teclado"); ancho = 430; letra = 1f; abajo = 0; foto("430"); ancho = 320; letra = 1.5f; abajo = 260; rule.waitForIdle()
    }

    @Test fun fichajeConTeclado() = guardarALaVista("fichaje", Screen.Clock, "guardar-fichaje") { rule.onNode(androidx.compose.ui.test.hasScrollToNodeAction()).performScrollToNode(androidx.compose.ui.test.hasText("Añadir a mano")); rule.onNodeWithText("Añadir a mano").performClick() }
    @Test fun temporizadorConTeclado() {
        val s = Store(); s.update { it.copy(timers = listOf(com.allthis.ios.data.TimerItem("t", "Pasta", 600))) }
        guardarALaVista("temporizador", Screen.Timers, "guardar-temporizador", s) { rule.onNode(androidx.compose.ui.test.hasScrollToNodeAction()).performScrollToNode(androidx.compose.ui.test.hasTestTag("editar-temporizador")); rule.onNodeWithTag("editar-temporizador").performScrollTo().performClick() }
    }
    @Test fun cicloConTeclado() = guardarALaVista("ciclo", Screen.CycleDay(com.allthis.ios.data.Format.today().toString()), "ciclo-guardar")
    @Test fun documentoConTecladoSoloSiHayCambios() {
        val s = Store(); s.update { it.copy(docs = listOf(com.allthis.ios.data.DocItem("d", "Contrato", "c.pdf", "c.pdf", "application/pdf", 10L, createdAt = 1L))) }
        guardarALaVista("documento", Screen.Documents("d"), "guardar-documento", s) {
            rule.onNodeWithTag("guardar-documento").assertDoesNotExist()
            rule.onNodeWithTag("doc-ficha-lista").performScrollToNode(androidx.compose.ui.test.hasTestTag("doc-nombre")); rule.onNodeWithTag("doc-nombre").performTextInput("X")
        }
        rule.onNodeWithTag("guardar-documento").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("documento-guardado").assertIsDisplayed(); rule.onNodeWithTag("guardar-documento").assertDoesNotExist()
        assertTrue("X" in s.data.value.docs.single().title)
    }
    @Test fun lugarConTeclado() = guardarALaVista("lugar", Screen.Places, "guardar-lugar") { rule.onNodeWithTag("anadir-en-mapa").performClick() }
    @Test fun tiqueConTeclado() = guardarALaVista("tique", Screen.Receipt, "tique-guardar") { rule.onNodeWithTag("tique-mano").performScrollTo().performClick() }
    @Test fun nominaConTeclado() = guardarALaVista("nómina", Screen.Payslip, "nomina-guardar") { rule.onNodeWithTag("nomina-mano").performScrollTo().performClick() }
    @Test fun certificadoConTeclado() = guardarALaVista("certificado", Screen.Cert10T, "diez-t-guardar") { rule.onNodeWithTag("diez-t-mano").performScrollTo().performClick() }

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
