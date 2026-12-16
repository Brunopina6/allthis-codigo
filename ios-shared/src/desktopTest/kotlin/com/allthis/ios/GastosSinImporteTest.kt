package com.allthis.ios

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.allthis.ios.data.*
import com.allthis.ios.ui.BankCaptureScreen
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Gastos de la acción de Atajos sin importe (16-dic): ni se pierden ni se cuentan. Datos ficticios. */
class GastosSinImporteTest {
    @get:Rule val rule = createComposeRule()

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-sin-importe").toFile().path)
        AppleReminders.reset(); Inboxes.reset(); AppTriggers.reset(); TechLogDisk.reset(); TechLog.resetSession(); HostEnv.reset(); ExpenseDrop.reset()
        LocalFiles.failWrites = false
    }
    @After fun despues() { Inboxes.reset(); AppTriggers.reset(); HostEnv.reset(); AppleReminders.reset(); ExpenseDrop.reset(); LocalFiles.failWrites = false }

    private val sin = """{"v":1,"tipo":"gasto","fuente":"transaccion","comercio":"Selecta Vending","tarjeta":"Visa"}"""
    private fun llega(store: Store, name: String = "gasto-1.json", json: String = sin, hace: Long = 60_000) {
        ExpenseDrop.put(name, json, Store.now() - hace); ExpenseCapture.syncDrop(store)
    }
    private fun gasto(store: Store) = store.data.value.movements.filter { !it.income }.sumOf { it.cents }

    @Test fun laAccionGuardaLosDatosDelPagoSinImportePeroNoLosCodigosNiLosSaldos() {
        val f = mapOf("fuente" to "transaccion", "comercio" to "Selecta Vending")
        assertNull(ExpenseCapture.actionCheck(f), "se guarda entero"); assertTrue(ExpenseCapture.actionNeedsAmount(f))
        assertFalse(ExpenseCapture.actionNeedsAmount(f + ("importe" to "1,30 €")))
        assertNull(ExpenseCapture.actionCheck(mapOf("fuente" to "wallet-aviso", "titulo" to "Visa", "subtitulo" to "Oferta Bar")), "«Oferta» es del comercio")
        assertEquals("sensible", ExpenseCapture.actionCheck(mapOf("fuente" to "kutxabank", "cuerpo" to "Tu código es 482913")))
        assertEquals("no-es-un-pago", ExpenseCapture.actionCheck(mapOf("fuente" to "kutxabank", "cuerpo" to "Consulta tu saldo disponible en la app")))
        assertEquals("no-es-un-gasto", ExpenseCapture.actionCheck(mapOf("fuente" to "kutxabank", "cuerpo" to "Has recibido una transferencia")))
        assertEquals("vacio", ExpenseCapture.actionCheck(mapOf("fuente" to "transaccion")))
    }

    @Test fun esperaEnLaColaSinContarYSobreviveAlReabrir() {
        val store = Store(); llega(store)
        assertEquals("Selecta Vending", store.data.value.pendingExpenses.single().merchant)
        assertTrue(store.data.value.movements.isEmpty() && store.data.value.heldMovements.isEmpty())
        assertEquals(CaptureOutcome.HELD, store.data.value.captureLog.single().outcome)
        assertFalse(CaptureOutcome.isSaved(CaptureOutcome.HELD))
        // El archivo se vacía solo cuando ya está escrito en los datos, y leerlo otra vez no lo repite.
        assertEquals(listOf("gasto-1.json"), ExpenseDrop.scrubbed)
        ExpenseCapture.syncDrop(store); assertEquals(1, Store().data.value.pendingExpenses.size)
    }

    @Test fun siNoSePuedeEscribirElArchivoNoSeVacia() {
        val store = Store(); LocalFiles.failWrites = true; llega(store)
        assertEquals(sin, ExpenseDrop.textOf("gasto-1.json")); assertTrue(ExpenseDrop.done.isEmpty())
        LocalFiles.failWrites = false; ExpenseCapture.syncDrop(store)
        assertEquals(1, Store().data.value.pendingExpenses.size, "una sola vez"); assertEquals(listOf("gasto-1.json"), ExpenseDrop.done)
    }

    @Test fun alPonerElImporteEntraUnaSolaVezConSuFecha() {
        val store = Store(); llega(store, hace = 3 * 86_400_000L)
        val p = store.data.value.pendingExpenses.single()
        assertFalse(store.completePendingExpense(p.id, "").first); assertFalse(store.completePendingExpense(p.id, "hola").first)
        assertEquals(1, store.data.value.pendingExpenses.size)
        assertTrue(store.completePendingExpense(p.id, "1,30").first)
        val m = Store().data.value.movements.single()
        assertEquals(130L, m.cents); assertEquals("Selecta Vending", m.merchant); assertEquals(Format.dayOf(p.at), m.date); assertEquals("", m.status)
        assertTrue(store.data.value.pendingExpenses.isEmpty()); assertFalse(store.completePendingExpense(p.id, "1,30").first); assertEquals(130L, gasto(store))
    }

    @Test fun siYaHabiaLlegadoPorOtraViaNoSeDuplica() {
        val store = Store(); llega(store)
        val p = store.data.value.pendingExpenses.single()
        ExpenseCapture.ingest(store, CaptureInput(CaptureSource.WALLET, CaptureVia.REMINDER, title = "Visa", subtitle = "Selecta Vending", body = "1,30 €", at = p.at + 30_000, msgId = "w"))
        val (ok, texto) = store.completePendingExpense(p.id, "1,30")
        assertTrue(ok); assertTrue("no se ha duplicado" in texto); assertEquals(130L, gasto(store)); assertEquals(1, store.data.value.movements.size)
    }

    @Test fun unRechazadoNoSeApuntaYSigueEnLaCola() {
        val store = Store()
        llega(store, json = """{"v":1,"tipo":"gasto","fuente":"kutxabank","cuerpo":"Operación denegada con tarjeta en ZARA"}""")
        val p = store.data.value.pendingExpenses.single()
        assertFalse(store.completePendingExpense(p.id, "20").first)
        assertEquals(0L, gasto(store)); assertEquals(1, store.data.value.pendingExpenses.size)
        store.dismissPendingExpense(p.id); assertTrue(store.data.value.pendingExpenses.isEmpty())
    }

    @Test fun lasCopiasLosLlevanSinRepetirlos() {
        val store = Store(); llega(store)
        assertEquals(1, BackupMerge.fill(AppData(), store.data.value).data.pendingExpenses.size)
        assertEquals(1, BackupMerge.fill(store.data.value, store.data.value).data.pendingExpenses.size)
    }

    @Test fun elDeRecordatoriosSigueEnSuLista() {
        val store = Store()
        val r = ExpenseCapture.ingest(store, CaptureInput(CaptureSource.TRANSACTION, CaptureVia.REMINDER, merchant = "Bar", at = Store.now(), msgId = "r"))
        assertEquals(CaptureOutcome.NO_AMOUNT, r.code); assertTrue(store.data.value.pendingExpenses.isEmpty())
    }

    @Test fun desdeLaPantalla() {
        val store = Store(); llega(store)
        val id = store.data.value.pendingExpenses.single().id
        rule.setContent { BankCaptureScreen(store, {}, {}) }
        rule.onNodeWithTag("captura-sin-importe-aviso", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("sin-importe-campo-$id").performScrollTo().performTextInput("2,40")
        rule.onNodeWithTag("sin-importe-anadir-$id").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(240L, gasto(store)); rule.onNodeWithTag("captura-sin-importe").assertDoesNotExist()
    }
}
