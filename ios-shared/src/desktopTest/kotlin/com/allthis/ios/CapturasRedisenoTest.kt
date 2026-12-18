package com.allthis.ios

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import com.allthis.core.common.modules.NodeIds
import com.allthis.ios.data.Format
import com.allthis.ios.data.Store
import com.allthis.ios.ui.GlassThemes
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.plus
import org.jetbrains.skia.EncodedImageFormat
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Encargo de Codex (orden 6, punto 7): capturas comparables ANTES del rediseño, con datos ficticios, y rutas medidas.
 * Salen en `build/capturas-rediseno` (fuera de git). Sirven de referencia para comparar después.
 */
class CapturasRedisenoTest {
    @get:Rule val rule = createComposeRule()

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-rediseno").toFile().path)
    }

    private fun conDatos(theme: String): Store {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-cap").toFile().path)
        val today = Format.today()
        val s = Store()
        s.addTask("Ejemplo · revisar seguro", today.toString())
        s.addMovement(9100, false, "Comida", "Ejemplo · súper", today.toString())
        s.addMovement(4550, false, "Transporte", "Ejemplo · gasolina", today.plus(-1, DateTimeUnit.DAY).toString())
        s.addMovement(150000, true, "Nómina", "Ejemplo · nómina", today.plus(-2, DateTimeUnit.DAY).toString())
        s.addShopping("Ejemplo · leche", "2")
        s.addShopping("Ejemplo · pan", "1")
        s.update { it.copy(themeKey = theme, animationsOn = false, userName = "Prueba") }
        return s
    }

    private val pantallas = listOf(
        "inicio" to Screen.Home,
        "espacios" to Screen.AllAreas,
        "compras" to Screen.Area(NodeIds.AREA_SHOPPING),
        "comparador" to Screen.PriceCompare,
        "finanzas" to Screen.Finance,
        "formulario" to Screen.TaskEdit(null),
        "ajustes" to Screen.Settings,
    )

    /** Claro (Salvia, de siempre), oscuro (Neón, de siempre) y los 8 de cristal; a 320 pt con letra 100 % y a 430 pt con letra 150 %. */
    @Test fun capturasDeReferencia() {
        val out = File(System.getProperty("allthis.capturas.dir") ?: "build/capturas-rediseno").apply { mkdirs() }
        val temas = listOf("sage", "neon") + GlassThemes.all.map { it.key }
        val tamaños = listOf(Triple("320", 320, 1f), Triple("430-letra150", 430, 1.5f))
        var n = 0
        temas.forEach { tema ->
            pantallas.forEach { (nombre, pantalla) ->
                tamaños.forEach { (sufijo, ancho, letra) ->
                    val store = conDatos(tema)
                    // Alto de un iPhone de esa anchura (SE: 568; Pro Max: 932), a 2x para no gastar memoria.
                    val alto = if (ancho == 320) 568 else 932
                    val scene = ImageComposeScene(ancho * 2, alto * 2, Density(2f, letra)) { AllThisIosApp(store, pantalla) }
                    val file = File(out, "${nombre}_${tema}_$sufijo.png")
                    file.writeBytes(scene.render().encodeToData(EncodedImageFormat.PNG)!!.bytes)
                    scene.close()
                    assertTrue(file.length() > 10_000, "captura vacía: ${file.name}")
                    n++
                }
            }
        }
        assertEquals(10 * 7 * 2, n)
    }

    /** Objetivo: desde «Mis espacios», la lista o el comparador en dos toques y el escáner en tres. Ruta medida hoy. */
    @Test fun rutasDesdeMisEspacios() {
        val store = conDatos("sage")
        rule.setContent { AllThisIosApp(store, Screen.Home) }
        var toques = 0
        fun abrirCompras() {
            rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("acceso-${NodeIds.AREA_SHOPPING}"))
            rule.onNodeWithTag("acceso-${NodeIds.AREA_SHOPPING}").performClick(); toques++
            rule.waitForIdle()
        }
        abrirCompras()
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Comparar precios"))
        rule.onNodeWithText("Comparar precios").performClick(); toques++
        rule.waitForIdle()
        rule.onNodeWithTag("comparar-escanear").assertExistsAndCount { toques++ }
        assertEquals(3, toques, "comparador en 2 y escáner en 3")
        File(System.getProperty("allthis.capturas.dir") ?: "build/capturas-rediseno").apply { mkdirs() }
            .resolve("rutas.txt").writeText("Inicio › Mis espacios › Compras › Comparar precios: 2 toques; › Escanear código: 3 toques.\n")
    }

    private fun androidx.compose.ui.test.SemanticsNodeInteraction.assertExistsAndCount(count: () -> Unit) { assertExists(); count() }
}
