package com.allthis.ios

import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.allthis.ios.data.Format
import com.allthis.ios.data.Store
import org.jetbrains.skia.EncodedImageFormat
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** «Gasto / Ingreso» dentro de Finanzas (encargo de Codex, 19-dic): sale al perder de vista el formulario y lleva al mismo. */
class FinanzasApuntarTest {
    @get:Rule val rule = createComposeRule()

    @Before fun limpio() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-apuntar").toFile().path) }

    private fun conMovimientos(n: Int = 40, theme: String = "sage") = Store().also { s ->
        repeat(n) { s.addMovement(100L + it, false, "Comida", "Ejemplo $it", Format.today().toString()) }
        s.update { it.copy(themeKey = theme, animationsOn = false) }
    }

    private fun abajo(s: Store) {
        val last = s.data.value.movements.minBy { it.createdAt }.id
        rule.onNodeWithTag("finanzas-lista").performScrollToNode(hasTestTag("movimiento-$last"))
        rule.waitForIdle()
    }

    @Test fun llevaAlFormularioConElTipoElegidoYSinDuplicarBotones() {
        val s = conMovimientos()
        rule.setContent { AllThisIosApp(s, Screen.Finance) }
        rule.waitForIdle()
        rule.onAllNodesWithTag("finanzas-apuntar").assertCountEquals(0)
        rule.onAllNodesWithText("Ingreso").assertCountEquals(1)
        abajo(s)
        rule.onNodeWithTag("finanzas-ingreso").assertIsDisplayed().assertContentDescriptionEquals("Añadir ingreso")
        rule.onNodeWithTag("finanzas-gasto").assertContentDescriptionEquals("Añadir gasto")
        rule.onNodeWithTag("finanzas-ingreso").performClick()
        rule.waitForIdle()
        rule.onAllNodesWithTag("finanzas-apuntar").assertCountEquals(0)
        rule.onNodeWithText("Ingreso").assertIsSelected()
        rule.onNodeWithTag("importe").assertIsDisplayed().assertIsFocused().performTextInput("25")
        rule.onNodeWithTag("guardar-movimiento").performClick()
        rule.waitForIdle()
        assertEquals(41, s.data.value.movements.size)
        assertEquals(2_500L, s.data.value.movements.single { it.income }.cents)
    }

    /** Ida y vuelta: el borrador y el movimiento que se edita siguen al abrir otro apartado y volver, sin crear copias. */
    @Test fun idaYVueltaConservaElBorradorYLoQueSeEdita() {
        val s = conMovimientos(1)
        val id = s.data.value.movements.single().id
        rule.setContent { AllThisIosApp(s, Screen.Finance) }
        rule.onNodeWithTag("importe").performTextInput("12,50")
        fun irYVolver() {
            rule.onNodeWithTag("finanzas-lista").performScrollToNode(hasTestTag("finanzas-atajos"))
            if (rule.onAllNodesWithText("Estadísticas ›").fetchSemanticsNodes().isEmpty()) rule.onNodeWithTag("finanzas-mas").performClick()
            rule.waitForIdle()
            rule.onNodeWithText("Estadísticas ›").performClick(); rule.waitForIdle()
            rule.onNodeWithContentDescription("Volver").performClick(); rule.waitForIdle()
        }
        irYVolver()
        rule.onNodeWithTag("importe").assertTextContains("12,50")
        rule.onNodeWithTag("finanzas-lista").performScrollToNode(hasTestTag("movimiento-$id"))
        rule.onNodeWithTag("movimiento-$id").performClick(); rule.waitForIdle()
        irYVolver()
        rule.onNodeWithTag("finanzas-lista").performScrollToNode(hasTestTag("guardar-movimiento"))
        rule.onNodeWithTag("guardar-movimiento").assertTextContains("Guardar cambios").performClick()
        rule.waitForIdle()
        assertEquals(listOf(id), s.data.value.movements.map { it.id })
    }

    /** Texto entero de un nodo: en una línea y sin recortar ni a lo ancho ni a lo alto. */
    private fun entero(n: androidx.compose.ui.test.SemanticsNodeInteraction, que: String) {
        val r = ArrayList<androidx.compose.ui.text.TextLayoutResult>()
        n.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action!!(r)
        val t = r.single()
        assertEquals(1, t.lineCount, "$que en una línea")
        assertEquals(t.layoutInput.text.length, t.getLineEnd(0, visibleEnd = true), "$que sin cortar")
        assertTrue(t.getLineRight(0) <= t.size.width + 1f, "$que cabe a lo ancho")
    }

    /** Con letra grande (hasta el 200 %) a 320 pt se leen enteras las cantidades del mes y las dos etiquetas, y no hay controles repetidos. */
    @Test fun letraGrandeNoCortaEtiquetasNiCantidades() {
        val s = conMovimientos(30)
        var letra by mutableStateOf(1f)
        rule.setContent {
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides Density(1f, letra)) {
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.requiredSize(320.dp, 568.dp)) { AllThisIosApp(s, Screen.Finance) }
            }
        }
        for (l in listOf(1f, 1.5f, 2f)) {
            letra = l; rule.waitForIdle()
            rule.onNodeWithTag("finanzas-lista").performScrollToNode(hasTestTag("mes-finanzas")); rule.waitForIdle()
            for (t in listOf("Ingresos ", "Gastos "))
                entero(rule.onNode(androidx.compose.ui.test.hasText(t, substring = true) and androidx.compose.ui.test.hasText("€", substring = true), useUnmergedTree = true), "«$t» al $l")
            // Nunca dos juegos a la vista: si está la barra, los selectores del formulario quedan por debajo de su borde (tapados).
            val bar = rule.onAllNodesWithTag("finanzas-apuntar").fetchSemanticsNodes().singleOrNull()
            val chip = listOf("Gasto", "Ingreso", "Devolución", "Transferencia").flatMap { rule.onAllNodesWithText(it).fetchSemanticsNodes() }.filter { it.config.contains(androidx.compose.ui.semantics.SemanticsProperties.Selected) }.minByOrNull { it.positionInRoot.y }
            // Con su sitio de verdad: lo que queda entero fuera de la pantalla dice 0 en boundsInRoot, y según lo largo que sea el nombre del mes pasa o no.
            if (bar != null && chip != null) assertTrue(chip.positionInRoot.y >= bar.positionInRoot.y, "selectores y barra a la vez al $l")
            abajo(s)
            rule.onNodeWithTag("finanzas-apuntar").assertIsDisplayed()
            for (k in listOf("Gasto", "Ingreso")) entero(
                rule.onNode(androidx.compose.ui.test.hasText(k) and androidx.compose.ui.test.hasAnyAncestor(hasTestTag("finanzas-apuntar")) and !androidx.compose.ui.test.hasClickAction(), useUnmergedTree = true), "«$k» al $l")
        }
    }

    /** Capturas con datos de ejemplo a 320 pt (100 % y 150 %) y 430 pt (150 %): arriba, con el formulario, y abajo, con la barra. */
    @Test fun capturas() {
        val out = File(System.getProperty("allthis.capturas.dir") ?: "build/capturas-rediseno").apply { mkdirs() }
        for (tema in listOf("sage", "neon", "glass-aurora")) for ((ancho, letra) in listOf(320 to 1f, 320 to 1.5f, 430 to 1.5f)) {
            System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-cap").toFile().path)
            val s = conMovimientos(30, tema)
            val alto = if (ancho == 320) 568 else 932
            val scene = Escena(ancho * 2, alto * 2, Density(2f, letra)) { AllThisIosApp(s, Screen.Finance) }
            fun foto(n: String) {
                var t = 0L; repeat(20) { scene.render(t); t += 16_000_000 }
                val f = File(out, "finanzas-apuntar-${n}_${tema}_$ancho-${(letra * 100).toInt()}.png")
                f.writeBytes(scene.render(t).encodeToData(EncodedImageFormat.PNG)!!.bytes)
                assertTrue(f.length() > 10_000, f.name)
            }
            foto("arriba")
            @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
            // Hasta pasar de sobra el formulario (con letra al 150 % mide más de dos pantallas).
            repeat(30) {
                scene.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Scroll, androidx.compose.ui.geometry.Offset(ancho.toFloat(), alto.toFloat()), scrollDelta = androidx.compose.ui.geometry.Offset(0f, 5f))
                scene.render(400_000_000L + it * 16_000_000L)
            }
            foto("abajo")
            scene.close()
        }
    }
}
