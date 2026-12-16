package com.allthis.ios

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.onAllNodesWithContentDescription
import com.allthis.ios.data.Format
import com.allthis.ios.data.Store
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Uso real de la app de iPhone pulsando y escribiendo como lo haría una persona
 * (el mismo código Compose que corre en el iPhone, ejecutado en el ordenador).
 */
class IosFlowTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var dir: File

    @Before fun carpetaVacia() {
        dir = kotlin.io.path.createTempDirectory("allthis-ios-flujo").toFile()
        System.setProperty("allthis.ios.dir", dir.path)
    }

    private fun abrir(start: Screen = Screen.Home): Store {
        val store = Store()
        rule.setContent { AllThisIosApp(store, start) }
        rule.waitForIdle()
        return store
    }

    @Test fun notaNuevaSeGuardaYApareceEnInicio() {
        val store = abrir()
        rule.onNodeWithContentDescription("Nueva nota").performClick()
        rule.onNodeWithTag("nota-titulo").performTextInput("Lista de la compra")
        rule.onNodeWithTag("nota-texto").performTextInput("Pan y leche")
        rule.onNodeWithTag("guardar").performClick()
        rule.waitForIdle()
        assertEquals(1, store.data.value.notes.size)
        assertEquals("Pan y leche", store.data.value.notes.single().body)
        // El Inicio es más largo (barra, resumen del día…): se desplaza hasta la nota sin cambiar lo que se comprueba.
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Lista de la compra"))
        rule.onNodeWithText("Lista de la compra").assertExists()
        // Sigue ahí al volver a abrir la app.
        assertEquals("Lista de la compra", Store().data.value.notes.single().title)
    }

    @Test fun notaSeGuardaSolaAlVolverSinPulsarGuardar() {
        val store = abrir()
        rule.onNodeWithContentDescription("Nueva nota").performClick()
        rule.onNodeWithTag("nota-titulo").performTextInput("Idea")
        rule.onNodeWithContentDescription("Volver").performClick()
        rule.waitForIdle()
        assertEquals("Idea", store.data.value.notes.single().title)
        // Editar y volver: se guarda el cambio sin duplicar la nota.
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Idea"))
        rule.onNodeWithText("Idea").performClick()
        rule.onNodeWithTag("nota-texto").performTextInput("con detalles")
        rule.onNodeWithContentDescription("Volver").performClick()
        rule.waitForIdle()
        assertEquals(1, store.data.value.notes.size)
        assertEquals("con detalles", store.data.value.notes.single().body)
    }

    @Test fun notaVaciaNoSeGuarda() {
        val store = abrir()
        rule.onNodeWithContentDescription("Nueva nota").performClick()
        rule.onNodeWithTag("guardar").assertIsNotEnabled()
        rule.onNodeWithContentDescription("Volver").performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.notes.isEmpty())
    }

    // 9-dic: borrar ya no pregunta; se borra al momento con «Deshacer» (y queda en Eliminados recientemente).
    @Test fun borrarNotaSeDeshace() {
        val pre = Store().apply { saveNote(null, "Borrable", "x") }
        val store = abrir(Screen.Notes)
        rule.onNodeWithText("Borrable").performClick()
        rule.onNodeWithContentDescription("Borrar nota").performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.notes.isEmpty())
        rule.onNodeWithTag("deshacer").performClick()
        rule.waitForIdle()
        assertEquals("Borrable", store.data.value.notes.single().title)
        rule.onNodeWithText("Borrable").performClick()
        rule.onNodeWithContentDescription("Borrar nota").performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.notes.isEmpty())
        assertTrue(Store().data.value.notes.isEmpty())
        assertTrue(pre.data.value.notes.size == 1) // la otra instancia no se toca
    }

    @Test fun tareasAnadirMarcarYBorrar() {
        val store = abrir()
        rule.onNodeWithTag("ir-tareas").performClick()
        rule.onNodeWithTag("tarea-titulo").performTextInput("Llamar al médico")
        rule.onNodeWithTag("anadir").performClick()
        rule.waitForIdle()
        assertEquals("Llamar al médico", store.data.value.tasks.single().title)
        rule.onNodeWithContentDescription("Marcar como hecha: Llamar al médico").performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.tasks.single().done)
        rule.onNodeWithText("Hechas (1)").assertExists()
        // 9-dic: se borra al momento y se puede deshacer.
        rule.onNodeWithContentDescription("Borrar tarea").performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.tasks.isEmpty())
        rule.onNodeWithText("Tarea borrada").assertExists()
    }

    @Test fun tareaDesdeElInicio() {
        val store = Store().apply { addTask("Regar", null) }
        rule.setContent { AllThisIosApp(store) }
        rule.onNodeWithContentDescription("Marcar como hecha: Regar").performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.tasks.single().done)
        rule.onNodeWithText("1 hecha hoy").assertExists()
    }

    @Test fun importeNoValidoNoSeGuarda() {
        val store = abrir()
        rule.onNodeWithTag("ir-finanzas").performClick()
        rule.onNodeWithTag("importe").performTextInput("abc")
        rule.onNodeWithTag("guardar-movimiento").assertIsNotEnabled()
        rule.onNodeWithText("Escribe un importe como 12,50").assertExists()
        assertTrue(store.data.value.movements.isEmpty())
    }

    @Test fun finanzasGuardaYCalcula() {
        val store = abrir(Screen.Finance)
        rule.onNodeWithTag("importe").performTextInput("12,50")
        rule.onNodeWithTag("guardar-movimiento").performClick()
        rule.waitForIdle()
        val m = store.data.value.movements.single()
        assertEquals(1250L, m.cents)
        assertEquals(false, m.income)
        assertEquals(Format.today().toString(), m.date)
        rule.onNodeWithText("Balance: −12,50 €").assertExists()
        // Ingreso.
        rule.onNodeWithText("Ingreso").performClick()
        rule.onNodeWithTag("importe").performTextInput("1.000")
        rule.onNodeWithTag("guardar-movimiento").performClick()
        rule.waitForIdle()
        assertEquals(2, store.data.value.movements.size)
        assertEquals("Nómina", store.data.value.movements.last().category)
        rule.onNodeWithText("Balance: 987,50 €").assertExists()
        // Borrar (9-dic: al momento, con «Deshacer»).
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(androidx.compose.ui.test.hasContentDescription("Borrar movimiento"))
        rule.onAllNodesWithContentDescription("Borrar movimiento")[0].performClick()
        rule.waitForIdle()
        assertEquals(1, store.data.value.movements.size)
    }

    @Test fun cambiarDeTemaSeGuarda() {
        val store = abrir()
        rule.onNodeWithContentDescription("Ajustes").performClick()
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(androidx.compose.ui.test.hasTestTag("tema-neon"))
        rule.onNodeWithTag("tema-neon").performClick()
        rule.waitForIdle()
        assertEquals("neon", store.data.value.themeKey)
        assertEquals("neon", Store().data.value.themeKey)
        rule.onNodeWithContentDescription("Volver").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Nueva nota").assertExists()
    }

    @Test fun espaciosAbrenYVuelven() {
        abrir()
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Mis espacios"))
        rule.onNodeWithText("Agenda").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Rutinas").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("anadir-registro").assertExists()
        rule.onNodeWithContentDescription("Volver").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Volver").performClick()
        rule.waitForIdle()
        // El Inicio sigue donde estaba, sin saltar arriba (16-dic).
        rule.onNodeWithText("Mis espacios").assertExists()
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasContentDescription("Nueva nota"))
    }

    @Test fun deslizarDesdeElBordeVuelveYGuardaLaNota() {
        val store = abrir()
        rule.onNodeWithContentDescription("Nueva nota").performClick()
        rule.onNodeWithTag("nota-titulo").performTextInput("Por gesto")
        rule.onRoot().performTouchInput { swipe(Offset(4f, centerY), Offset(width * 0.85f, centerY), 300) }
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Nueva nota").assertExists()
        assertEquals("Por gesto", store.data.value.notes.single().title)
        // Deslizar lejos del borde no vuelve atrás.
        rule.onNodeWithTag("ir-notas").performClick()
        rule.onRoot().performTouchInput { swipe(Offset(width * 0.4f, centerY), Offset(width * 0.95f, centerY), 300) }
        rule.waitForIdle()
        rule.onNodeWithText("Por gesto").assertExists()
        rule.onNodeWithContentDescription("Nueva nota").assertExists() // el + de la lista de notas
        rule.onNodeWithContentDescription("Volver").assertExists()
    }

    @Test fun avisoSiLosDatosNoSeLeen() {
        File(dir, Store.FILE).writeText("{roto")
        abrir()
        rule.onNodeWithTag("aviso").assertExists()
        rule.onNodeWithTag("aviso").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("aviso").assertDoesNotExist()
        assertTrue(dir.listFiles()!!.any { it.name.startsWith("${Store.FILE}.ilegible-") })
    }
}
