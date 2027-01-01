package com.allthis.ios

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.test.swipe
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.allthis.ios.data.Store
import com.allthis.ios.ui.LocalTestSafeArea
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

/**
 * El mismo recorrido que iosApp/AllThisUITests (el iPhone simulado de la CI), con sus mismas marcas y a su tamaño (440 × 956).
 * Nace del fallo del 20-dic: un botón cambió de nombre, las pruebas de escritorio se actualizaron y la del simulador no.
 * No sustituye a la del simulador: aquí no hay teclado, permisos ni hoja de compartir de iOS.
 */
@OptIn(ExperimentalTestApi::class)
class RecorridoSimuladorTest {
    private val ancho = 440
    private val alto = 956

    // El recorrido entero ronda el minuto y, con el equipo cargado, se pasa. Compose 1.9.3 no hace caso a `testTimeout` en su envoltorio
    // de fuera, que corta al minuto: manda esta propiedad, que se lee una sola vez, antes de la primera prueba. Un cuelgue sigue fallando.
    companion object { init { System.setProperty("kotlinx.coroutines.test.default_timeout", "4m") } }

    @Test fun recorridoCompleto() = runDesktopComposeUiTest(width = ancho, height = alto, testTimeout = 4.minutes) {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-recorrido").toFile().path)
        var store by mutableStateOf(Store())
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1f), LocalTestSafeArea provides WindowInsets(0, 62, 0, 34)) {
                Box(Modifier.testTag("raiz").requiredSize(ancho.dp, alto.dp)) { key(store) { AllThisIosApp(store, Screen.Home) } }
            }
        }

        // Como `el(id)` de XCUITest: marca de prueba o etiqueta exacta. Como `withText`: la etiqueta contiene el texto.
        fun etiqueta(n: SemanticsNode) = (n.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() } +
            n.config.getOrElse(SemanticsProperties.Text) { emptyList() }.map { it.text })
        fun el(id: String) = SemanticsMatcher(id) { n -> n.config.getOrElse(SemanticsProperties.TestTag) { "" } == id || id in etiqueta(n) }
        fun conTexto(t: String) = SemanticsMatcher("contiene $t") { n -> etiqueta(n).any { t in it } }
        fun nodo(m: SemanticsMatcher) = onAllNodes(m).fetchSemanticsNodes(false).firstOrNull()
        fun aLaVista(m: SemanticsMatcher): Boolean {
            val b = nodo(m)?.boundsInRoot ?: return false
            return b.width > 0 && b.height > 0 && b.center.y > 60 && b.center.y < alto - 110 && b.center.x > 0 && b.center.x < ancho
        }
        fun deslizar(subir: Boolean) {
            val (a, b) = if (subir) 700f to 300f else 300f to 700f
            onNodeWithTag("raiz").performTouchInput { swipe(Offset(center.x, a), Offset(center.x, b), 600) }
            waitForIdle()
        }
        fun hasta(m: SemanticsMatcher, que: String) {
            var n = 0
            while (!aLaVista(m) && n++ < 40) deslizar(true)
            n = 0
            while (!aLaVista(m) && n++ < 60) deslizar(false)
            assertTrue(aLaVista(m), "No se llega a: $que")
        }
        fun tocar(id: String) {
            val c = (nodo(el(id)) ?: error("No aparece: $id")).boundsInRoot.center
            assertTrue(c.x in 0f..ancho.toFloat() && c.y in 0f..alto.toFloat(), "Fuera de la pantalla: $id en $c")
            onNodeWithTag("raiz").performTouchInput { down(c); up() }
            waitForIdle()
        }
        fun escribir(id: String, texto: String) { onAllNodes(el(id) and hasSetTextAction()).onFirst().performTextInput(texto); waitForIdle() }
        fun esta(id: String) = assertTrue(nodo(el(id)) != null, "No aparece: $id")

        // Inicio y notas
        esta("ir-notas")
        tocar("Nota rápida")
        escribir("nota-titulo", "Prueba iPhone"); escribir("nota-texto", "Escrita en el simulador")
        tocar("guardar")
        hasta(conTexto("Prueba iPhone"), "la nota en el Inicio")
        hasta(el("Nota rápida"), "Nota rápida")
        tocar("Nota rápida")
        escribir("nota-titulo", "Guardada al deslizar")
        onNodeWithTag("raiz").performTouchInput { swipe(Offset(8f, centerY), Offset(width * 0.85f, centerY), 300) }
        waitForIdle()
        tocar("ir-notas")
        assertTrue(nodo(conTexto("Guardada al deslizar")) != null, "la nota guardada al volver deslizando")
        tocar("Volver")

        // Tareas
        tocar("ir-tareas")
        escribir("tarea-titulo", "Llamar al banco"); tocar("anadir")
        tocar("Marcar como hecha: Llamar al banco")
        esta("Hecha: Llamar al banco")
        tocar("Volver")

        // Finanzas
        tocar("ir-finanzas")
        escribir("importe", "12,50")
        hasta(el("guardar-movimiento"), "guardar-movimiento")
        tocar("guardar-movimiento")
        hasta(conTexto("12,50"), "el gasto guardado")
        tocar("Volver")

        // Ajustes: avisos, copia y tema
        tocar("Ajustes")
        hasta(el("avisos"), "avisos")
        store.setReminders(true); waitForIdle() // en el simulador lo enciende el permiso de iOS
        hasta(el("18:00"), "la hora de los avisos")
        tocar("18:00")
        assertEquals(18, store.data.value.reminderHour)
        for (id in listOf("copia-clave", "copia-clave2", "exportar")) hasta(el(id), id)
        // `closeKeyboard` del simulador toca a un 12 % del alto: tiene que quitar el foco (y con él el teclado) sin dárselo al buscador.
        fun conFoco() = onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Focused, true) and hasSetTextAction()).fetchSemanticsNodes(false).size
        hasta(el("copia-clave"), "copia-clave"); tocar("copia-clave")
        assertEquals(1, conFoco())
        onNodeWithTag("raiz").performTouchInput { val p = Offset(width * 0.5f, height * 0.12f); down(p); up() }
        waitForIdle()
        assertEquals(0, conFoco(), "Tocar fuera no quita el foco en Ajustes")
        val buscador = nodo(el("ajustes-buscar"))!!.boundsInRoot
        assertTrue(alto * 0.12f < buscador.top, "El punto para cerrar el teclado cae en el buscador: $buscador")
        hasta(el("tema-visto"), "tema-visto")
        var n = 0
        fun visto() = etiqueta(nodo(el("tema-visto"))!!).single()
        while (visto() != "Neón" && n++ < 25) tocar("tema-siguiente")
        assertEquals("Neón", visto())
        esta("tema-neon")
        // Como en la ejecución 50650805622: el nombre a la vista y la vista previa tapada. Un tramo de 200 puntos, como en Swift, la enseña.
        fun arrastrar(desde: Float, cuanto: Float) {
            onNodeWithTag("raiz").performTouchInput { swipe(Offset(centerX, desde), Offset(centerX, desde + cuanto), 600) }
            waitForIdle()
        }
        fun previa() = nodo(el("tema-neon"))?.boundsInRoot?.takeIf { it.height > 0 }
        n = 0
        while (previa() != null && n++ < 40) arrastrar(alto * 0.6f, -40f)
        assertTrue(previa() == null && aLaVista(el("tema-visto")), "No se reproduce: el nombre a la vista y la vista previa tapada")
        n = 0
        while ((previa()?.center?.y ?: 0f) <= buscador.bottom && n++ < 4) arrastrar(alto * 0.4f, 200f)
        assertTrue(aLaVista(el("tema-neon")) && previa()!!.center.y > buscador.bottom, "No se ve la vista previa: ${previa()}")
        assertEquals("Neón", visto())
        assertEquals("sage", store.data.value.themeKey) // arrastrar no elige ni aplica nada
        hasta(el("tema-aplicar"), "tema-aplicar")
        assertEquals("sage", store.data.value.themeKey) // nada cambia hasta «Aplicar»
        tocar("tema-aplicar")
        assertEquals("neon", store.data.value.themeKey)
        assertTrue(nodo(conTexto("· en uso")) != null, "el tema en uso")
        assertEquals("Neón", visto())
        assertFalse(nodo(el("tema-aplicar")) != null)
        tocar("Volver")

        // Cerrar y volver a abrir
        store = Store(); waitForIdle()
        esta("ir-notas")
        hasta(conTexto("Prueba iPhone"), "la nota tras reabrir la app")
        hasta(el("ir-tareas"), "ir-tareas")
        tocar("ir-tareas")
        esta("Hecha: Llamar al banco")
    }

    /** Como `testZAlrededorConRedReal`, con Mapas de Apple fingido (en el PC no hay MapKit). */
    @Test fun alrededor() = runDesktopComposeUiTest(width = ancho, height = alto) {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-alrededor").toFile().path)
        val vitoria = com.allthis.ios.data.LatLon(42.8467, -2.6716)
        com.allthis.ios.data.PlaceSearch.answer = { listOf(com.allthis.ios.data.PlaceHit("Vitoria-Gasteiz", vitoria), com.allthis.ios.data.PlaceHit("Vitoria (otra)", vitoria)) }
        com.allthis.ios.data.NativePlaces.on = true
        com.allthis.ios.data.NativePlaces.answer = { _, _, _ -> com.allthis.ios.data.NativeReply(listOf(com.allthis.ios.data.NearbyPlace("apple/1", "restaurantes", "Restaurante de prueba", 42.8470, -2.6720))) }
        try {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f, 1f), LocalTestSafeArea provides WindowInsets(0, 62, 0, 34)) {
                    Box(Modifier.testTag("raiz").requiredSize(ancho.dp, alto.dp)) { AllThisIosApp(Store(), Screen.Home) }
                }
            }
            fun ver(id: String) { onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag(id)); waitForIdle() }
            ver("acceso-ios.nearby"); onNodeWithTag("acceso-ios.nearby").performClick(); waitForIdle()
            onNodeWithTag("cerca-buscar-zona").performTextInput("Vitoria-Gasteiz")
            ver("cerca-buscar-zona-boton"); onNodeWithTag("cerca-buscar-zona-boton").performClick(); waitForIdle()
            ver("cerca-zona-opcion"); onAllNodesWithTag("cerca-zona-opcion").onFirst().performClick()
            waitUntil(timeoutMillis = 5_000) { onAllNodesWithTag("cerca-cancelar").fetchSemanticsNodes().isEmpty() }
            assertTrue(onAllNodesWithTag("cerca-estado").fetchSemanticsNodes().isEmpty())
            onNodeWithTag("cerca-centro").assertTextContains("Buscando alrededor de", substring = true)
            ver("cerca-buscar"); onNodeWithTag("cerca-buscar").assertTextEquals("Buscar aquí")
            ver("cerca-fuente"); onNodeWithTag("cerca-fuente").assertTextContains("Mapas de Apple", substring = true)
            ver("cerca-fuente"); onNodeWithTag("cerca-fuente").assertTextContains("Lugares de Mapas de Apple", substring = true)
            ver("cerca-cuantos"); onNodeWithTag("cerca-cuantos").assertTextContains("1 lugar", substring = true)
            ver("cerca-lugar"); onAllNodesWithTag("cerca-lugar").onFirst().assertExists()
        } finally { com.allthis.ios.data.NativePlaces.reset(); com.allthis.ios.data.PlaceSearch.answer = { emptyList() } }
    }

    /** Cada nombre que busca la prueba del simulador se usa también arriba: si uno cambia en la app, falla aquí y no en la CI. */
    @Test fun losNombresDelSimuladorEstanEnElRecorrido() {
        val raiz = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "iosApp/AllThisUITests/AllThisUITests.swift").exists() }
        val swift = File(raiz, "iosApp/AllThisUITests/AllThisUITests.swift").readText()
        val aqui = File(raiz, "ios-shared/src/desktopTest/kotlin/com/allthis/ios/RecorridoSimuladorTest.kt").readText()
        val nombres = Regex("""(?:\bel|scrollToVisible|scrollTo|scrollUpTo|scrollToText|withText|readText|type\(into:)\s*\(?"([^"\\]+)"""").findAll(swift).map { it.groupValues[1] }.toSet()
        assertTrue(nombres.size > 20, "Se han encontrado pocos nombres: $nombres")
        // El asistente de permisos tiene su propia prueba (AsistentePermisosTest).
        assertEquals(emptySet(), nombres.filter { it != "asistente-lista" && "\"$it\"" !in aqui }.toSet())
    }
}
