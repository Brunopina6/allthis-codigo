package com.allthis.ios

import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Format
import com.allthis.ios.data.Orders
import com.allthis.ios.data.PricePoint
import com.allthis.ios.data.Rec
import com.allthis.ios.data.Store
import com.allthis.ios.data.x
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.plus
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Compras y Pedidos revisados frente a Android, pulsando como una persona (datos ficticios). */
class ComprasPedidosFlowTest {
    @get:Rule val rule = createComposeRule()

    @Before fun carpetaVacia() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-compras-flow").toFile().path)
    }

    @Test fun listaVariosALaVezPreciosYTique() {
        val store = Store()
        // Un tique guardado con precios en dos tiendas.
        store.mergeIn(AppData(prices = listOf(
            PricePoint("leche entera", "LECHE ENTERA", "Súper Uno", "2026-11-01", 95, movementId = "t1"),
            PricePoint("leche entera", "LECHE ENTERA", "Súper Dos", "2026-12-01", 89, movementId = "t2"),
            PricePoint("pan barra", "PAN BARRA", "Súper Dos", "2026-12-01", 60, movementId = "t2"),
        )))
        rule.setContent { AllThisIosApp(store, Screen.Shopping) }
        rule.waitForIdle()
        rule.onNodeWithTag("compra-producto").performTextInput("leche x2, pan y 2 kg de tomates")
        rule.onNodeWithTag("compra-anadir").performClick()
        rule.waitForIdle()
        assertEquals(listOf("Leche" to "2", "Pan" to "", "Tomates" to "2 kg"), store.data.value.shopping.map { it.title to it.quantity })
        rule.onNodeWithTag("compra-mensaje").assertExists()
        // Coste estimado con el último precio de cada producto (89 + 60).
        rule.onNodeWithTag("compra-estimacion").assertExists()
        rule.onNodeWithText("≈ 1,49 €").assertExists()
        rule.onNodeWithTag("compra-compartir").assertExists()
        // Cambiar la cantidad tocando el producto.
        rule.onNodeWithText("Tomates").performClick()
        rule.onNodeWithTag("compra-editar-cantidad").performTextReplacement("3 kg")
        rule.onNodeWithTag("compra-guardar-cantidad").performClick()
        rule.waitForIdle()
        assertEquals("3 kg", store.data.value.shopping.single { it.title == "Tomates" }.quantity)
        // Marcar desde el último tique: propone leche y pan; se marca lo confirmado.
        rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("marcar-desde-tique"))
        rule.onNodeWithTag("marcar-desde-tique").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("tique-Pan").performClick() // se desmarca el pan
        rule.onNodeWithTag("tique-marcar").performClick()
        rule.waitForIdle()
        assertEquals(listOf("Leche"), store.data.value.shopping.filter { it.done }.map { it.title })
    }

    @Test fun pedidoConEstadosRecibidoYGarantias() {
        val store = Store()
        val today = Format.today()
        rule.setContent { AllThisIosApp(store, Screen.RecordEdit("order", null)) }
        rule.waitForIdle()
        rule.onNodeWithTag("campo-title").performTextInput("Auriculares")
        rule.onNodeWithTag("campo-extra-${Orders.CARRIER}").performScrollTo().performTextInput("Correos")
        rule.onNodeWithTag("campo-extra-${Orders.TRACKING_URL}").performScrollTo().performTextInput("https://seguimiento.example/1")
        rule.onNodeWithText(Orders.SHIPPED).performScrollTo().performClick()
        rule.onNodeWithTag("guardar-registro").assertIsDisplayed().performClick()
        rule.waitForIdle()
        val r = store.data.value.records.single { it.kind == "order" }
        assertEquals(Orders.SHIPPED, r.status)
        assertEquals("Correos", r.x(Orders.CARRIER))
        // Plazos orientativos de un pedido nuevo y sin plazo de devolución hasta recibirlo.
        assertEquals("14", r.x(Orders.RETURN_DAYS)); assertEquals("36", r.x(Orders.WARRANTY_MONTHS)); assertEquals(today.toString(), r.x(Orders.BOUGHT))
        assertEquals(null, r.date)
    }

    @Test fun fichaRecibidoHoyYCabeceraDeGarantias() {
        val store = Store()
        val today = Format.today()
        val id = store.saveRec(Rec("", "order", "Silla", place = "Muebles Ejemplo", status = Orders.OUT_FOR_DELIVERY,
            extra = Orders.newExtra(today) + (Orders.TRACKING_URL to "https://seguimiento.example/2")))
        rule.setContent { AllThisIosApp(store, Screen.RecordEdit("order", id)) }
        rule.waitForIdle()
        rule.onNodeWithTag("pedido-seguimiento").performScrollTo().assertExists()
        rule.onNodeWithTag("pedido-recibido").performScrollTo().performClick()
        rule.waitForIdle()
        val r = store.data.value.records.single { it.id == id }
        assertEquals(Orders.DELIVERED, r.status)
        assertEquals(today.plus(14, DateTimeUnit.DAY).toString(), r.date)
        assertTrue(store.data.value.records.single { it.id == id }.endDate != null)
    }

    @Test fun listaDePedidosConResumenYGarantias() {
        val store = Store()
        val today = Format.today()
        store.saveRec(Rec("", "order", "Silla", status = Orders.SHIPPED, extra = Orders.newExtra(today)))
        store.saveRec(Rec("", "order", "Tele", status = Orders.DELIVERED, extra = Orders.newExtra(today)))
        rule.setContent { AllThisIosApp(store, Screen.Records("shopping.orders")) }
        rule.waitForIdle()
        rule.onNodeWithText("En camino: 1 · Recibidos y cerrados: 1").assertExists()
        rule.onNodeWithTag("garantias").assertExists()
        rule.onNodeWithText("Devolución: Quedan 14 días").assertExists()
        rule.onNodeWithTag("pedidos-nota").assertExists()
    }
}
