package com.allthis.ios

import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.allthis.ios.data.AppTriggers
import com.allthis.ios.data.AppleReminders
import com.allthis.ios.data.CalAccess
import com.allthis.ios.data.ExpenseCapture
import com.allthis.ios.data.ExpenseDrop
import com.allthis.ios.data.ExpenseRecovery
import com.allthis.ios.data.HostEnv
import com.allthis.ios.data.Inboxes
import com.allthis.ios.data.LostPayment
import com.allthis.ios.data.Store
import com.allthis.ios.data.setCapturePaused
import com.allthis.ios.ui.BankCaptureScreen
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Pagos completados en Recordatorios que no llegaron a Finanzas. Datos ficticios. */
class PagosPerdidosTest {
    @get:Rule val rule = createComposeRule()
    private val hora = 3_600_000L

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-pagos-perdidos").toFile().path)
        AppleReminders.reset(); Inboxes.reset(); AppTriggers.reset(); HostEnv.reset(); ExpenseDrop.reset()
    }
    @After fun despues() { limpio() }

    private fun preparado(store: Store): String {
        AppleReminders.access = CalAccess.GRANTED
        Inboxes.prepare(store, ExpenseCapture.INBOX_KEY) { }
        return store.data.value.reminderListIds.getValue(ExpenseCapture.INBOX_KEY)
    }
    private fun completado(list: String, title: String, hace: Long): String =
        AppleReminders.putInbox(list, title, "", Store.now() - hace).also { AppleReminders.completed += it }
    private fun buscar(store: Store): List<LostPayment> {
        var out: List<LostPayment>? = null
        ExpenseRecovery.find(store) { l, err -> assertNull(err); out = l }
        return out!!
    }

    @Test fun saleElPerdidoYAlAnadirloNoVuelveASalir() {
        val store = Store(); val list = preparado(store)
        val id = completado(list, "AT|gasto|1,30\u00a0€|Selecta Vending", 48 * hora)
        val lost = buscar(store).single()
        assertEquals(130L, lost.cents); assertTrue(store.data.value.movements.isEmpty(), "buscar no añade nada")
        store.setCapturePaused(true)
        ExpenseRecovery.add(store, listOf(lost)); ExpenseRecovery.add(store, listOf(lost))
        val m = Store().data.value.movements.single()
        assertEquals(lost.at, m.createdAt); assertEquals("Selecta Vending", m.merchant)
        assertTrue(buscar(store).isEmpty())
        assertEquals("AT|gasto|1,30\u00a0€|Selecta Vending", AppleReminders.titleOf(id))
    }

    @Test fun noSaleLoGuardadoNiLoBorradoNiLoQueNoEsUnPago() {
        val store = Store(); val list = preparado(store)
        AppleReminders.putInbox(list, "AT|gasto|2,00 €|Bar", "", Store.now() - 5 * hora)
        AppleReminders.putInbox(list, "AT|gasto|3,00 €|Kiosco", "", Store.now() - 4 * hora)
        Inboxes.sync(store, com.allthis.ios.data.AppTrigger.MANUAL)
        assertEquals(2, AppleReminders.completed.size)
        store.update { d -> d.copy(movements = d.movements.filterNot { it.cents == 300L }) }
        completado(list, "Prueba de AllThis", 3 * hora); completado(list, "AT|gasto||Sin importe", 2 * hora)
        assertTrue(buscar(store).isEmpty())
    }

    @Test fun deDosIgualesSaleSoloElQueFalta() {
        val store = Store(); val list = preparado(store)
        AppleReminders.putInbox(list, "AT|gasto|1,30 €|Selecta Vending", "", Store.now() - 5 * hora)
        Inboxes.sync(store, com.allthis.ios.data.AppTrigger.MANUAL)
        val falta = completado(list, "AT|gasto|1,30 €|Selecta Vending", 5 * hora - 120_000)
        assertEquals(listOf(falta), buscar(store).map { it.id })
    }

    @Test fun loApuntadoAManoEseDiaNoSeDuplica() {
        val store = Store(); val list = preparado(store)
        completado(list, "AT|gasto|1,30 €|Selecta Vending", 48 * hora)
        val l = buscar(store).single()
        store.update { d -> d.copy(movements = d.movements + com.allthis.ios.data.Movement("m1", 130, false, "Otros", "Selecta", com.allthis.ios.data.Format.dayOf(l.at), Store.now())) }
        assertTrue(buscar(store).isEmpty())
    }

    @Test fun laPantallaBuscaYAnade() {
        val store = Store(); val list = preparado(store)
        completado(list, "AT|gasto|1,30\u00a0€|Selecta Vending", 48 * hora); completado(list, "AT|gasto|2,10\u00a0€|Bar Pepe", 24 * hora)
        rule.setContent { BankCaptureScreen(store, {}, {}) }
        rule.onNodeWithTag("captura-recuperar-buscar").performScrollTo().performClick()
        rule.onNodeWithTag("captura-recuperar-todos").performScrollTo().performClick()
        rule.onNodeWithTag("captura-recuperar-nota").assertTextContains("2 pagos añadidos a Finanzas.")
        assertEquals(2, store.data.value.movements.size)
    }
}
