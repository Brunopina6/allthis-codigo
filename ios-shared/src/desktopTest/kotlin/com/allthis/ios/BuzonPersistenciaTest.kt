package com.allthis.ios

import com.allthis.ios.data.AppTrigger
import com.allthis.ios.data.AppTriggers
import com.allthis.ios.data.AppleReminders
import com.allthis.ios.data.CalAccess
import com.allthis.ios.data.CaptureSource
import com.allthis.ios.data.ExpenseCapture
import com.allthis.ios.data.ExpenseDrop
import com.allthis.ios.data.HostEnv
import com.allthis.ios.data.Inboxes
import com.allthis.ios.data.Store
import com.allthis.ios.data.TechLog
import com.allthis.ios.data.TechLogDisk
import com.allthis.ios.data.setCapturePaused
import com.allthis.ios.data.setCaptureSource
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Un recordatorio (o un archivo de la acción) no se da por tratado hasta que su gasto está escrito en el archivo de datos.
 * Aquí la escritura falla poniendo una carpeta donde va el archivo temporal. Datos ficticios.
 */
class BuzonPersistenciaTest {
    private lateinit var dir: File
    private val name = "datos-buzon.json"
    private val tmp get() = File(dir, "$name.tmp")

    @Before fun limpio() {
        dir = kotlin.io.path.createTempDirectory("allthis-buzon-persistencia").toFile()
        System.setProperty("allthis.ios.dir", dir.path)
        AppleReminders.reset(); Inboxes.reset(); AppTriggers.reset(); TechLogDisk.reset(); TechLog.resetSession(); HostEnv.reset(); ExpenseDrop.reset()
    }

    @After fun despues() { Inboxes.reset(); AppTriggers.reset(); HostEnv.reset(); AppleReminders.reset(); ExpenseDrop.reset() }

    private fun noSePuedeEscribir() { assertTrue(tmp.mkdirs()) }
    private fun yaSePuedeEscribir() { assertTrue(tmp.delete()) }

    private fun preparado(store: Store): String {
        AppleReminders.access = CalAccess.GRANTED
        Inboxes.prepare(store, ExpenseCapture.INBOX_KEY) { }
        return store.data.value.reminderListIds.getValue(ExpenseCapture.INBOX_KEY)
    }
    private fun pago(list: String, title: String = "AT|gasto|1,30 €|Selecta Vending", hace: Long = 60_000) =
        AppleReminders.putInbox(list, title, "", Store.now() - hace)
    private fun enDisco() = Store(name).data.value.movements

    @Test fun elPagoRealSeEscribeAntesDeCompletarse() {
        val store = Store(name)
        val id = pago(preparado(store))
        AppTriggers.fire(store, AppTrigger.FOREGROUND)
        assertEquals(listOf(130L to "Selecta Vending"), enDisco().map { it.cents.toLong() to it.merchant })
        assertEquals(listOf(id), AppleReminders.completed)
    }

    @Test fun siLaEscrituraFallaQuedaPendienteYSeReintentaSinDuplicar() {
        val store = Store(name)
        val id = pago(preparado(store))
        noSePuedeEscribir()
        repeat(2) { AppTriggers.fire(store, AppTrigger.FOREGROUND) }
        assertTrue(AppleReminders.completed.isEmpty())
        assertEquals(1, Inboxes.status.value.lists.getValue(ExpenseCapture.INBOX_KEY).kept)
        assertFalse(store.flush())
        yaSePuedeEscribir()
        AppTriggers.fire(store, AppTrigger.FOREGROUND)
        assertEquals(1, enDisco().size)
        assertEquals(listOf(id), AppleReminders.completed)
    }

    @Test fun siIosCierraLaAppAntesDeEscribirElGastoEntraAlVolverAAbrir() {
        val store = Store(name)
        val id = pago(preparado(store))
        noSePuedeEscribir()
        AppTriggers.fire(store, AppTrigger.REMINDERS_CHANGED)
        yaSePuedeEscribir()
        val otra = Store(name)
        assertTrue(otra.data.value.movements.isEmpty())
        AppTriggers.fire(otra, AppTrigger.OPEN)
        assertEquals(1, enDisco().size)
        assertEquals(listOf(id), AppleReminders.completed)
    }

    @Test fun conLosDatosSinAbrirNoSeTocaNadaYAlDesbloquearEntraTodo() {
        pago(preparado(Store(name)))
        ExpenseDrop.put("gasto-1.json", """{"v":1,"tipo":"gasto","importe":"4,80 €","comercio":"Bar"}""", Store.now() - 30_000)
        val file = File(dir, name); val texto = file.readText()
        assertTrue(file.delete() && file.mkdirs())
        val store = Store(name)
        AppTriggers.fire(store, AppTrigger.OPEN)
        assertTrue(AppleReminders.completed.isEmpty() && ExpenseDrop.done.isEmpty() && ExpenseDrop.scrubbed.isEmpty())
        assertTrue(file.isDirectory)
        assertTrue(file.delete()); file.writeText(texto)
        AppTriggers.fire(store, AppTrigger.FOREGROUND)
        assertEquals(setOf(130L, 480L), enDisco().map { it.cents.toLong() }.toSet())
        assertEquals(1, AppleReminders.completed.size); assertEquals(1, ExpenseDrop.done.size)
    }

    @Test fun elArchivoDeLaAccionNoSeVaciaSiNoSePudoEscribir() {
        val store = Store(name); store.setCapturePaused(false)
        val json = """{"v":1,"tipo":"gasto","importe":"4,80 €","comercio":"Bar"}"""
        ExpenseDrop.put("gasto-1.json", json, Store.now() - 30_000)
        noSePuedeEscribir()
        ExpenseCapture.syncDrop(store)
        assertEquals(json, ExpenseDrop.textOf("gasto-1.json")); assertTrue(ExpenseDrop.done.isEmpty())
        yaSePuedeEscribir()
        ExpenseCapture.syncDrop(store)
        assertEquals(1, enDisco().size); assertEquals(listOf("gasto-1.json"), ExpenseDrop.done)
    }

    @Test fun dosPagosIgualesSeguidosSonDosGastos() {
        val store = Store(name); val list = preparado(store)
        pago(list, hace = 60_000); pago(list, hace = 30_000)
        repeat(3) { AppTriggers.fire(store, AppTrigger.FOREGROUND) }
        assertEquals(2, enDisco().size); assertEquals(2, AppleReminders.completed.size)
    }

    @Test fun enPausaOConLaFuenteApagadaEsperaYEntraAlReactivar() {
        val store = Store(name); val id = pago(preparado(store))
        store.setCapturePaused(true)
        repeat(3) { AppTriggers.fire(store, AppTrigger.FOREGROUND) }
        store.setCapturePaused(false); store.setCaptureSource(CaptureSource.TRANSACTION, false)
        repeat(3) { AppTriggers.fire(store, AppTrigger.FOREGROUND) }
        assertTrue(AppleReminders.completed.isEmpty() && enDisco().isEmpty())
        assertEquals(2, store.data.value.captureLog.size, "una línea por motivo, no por revisión")
        store.setCaptureSource(CaptureSource.TRANSACTION, true)
        AppTriggers.fire(store, AppTrigger.FOREGROUND)
        assertEquals(1, enDisco().size); assertEquals(listOf(id), AppleReminders.completed)
    }

    @Test fun unPagoSinImporteNoSeDaPorHecho() {
        val store = Store(name); pago(preparado(store), "AT|gasto||Selecta Vending")
        AppTriggers.fire(store, AppTrigger.FOREGROUND)
        assertTrue(AppleReminders.completed.isEmpty() && enDisco().isEmpty())
    }

    @Test fun importesComoLosEscribeAtajos() {
        val store = Store(name); val list = preparado(store)
        val casos = listOf("1,30 €" to 130L, "1.30" to 130L, "€1.30" to 130L, "1,30\u00a0€" to 130L, "1.234,56 €" to 123456L, "1,3" to 130L,
            "1,30\u202f€" to 130L, "€\u00a01,30" to 130L, "1.234,56\u00a0€" to 123456L, "1\u202f234,56\u00a0€" to 123456L)
        casos.forEachIndexed { n, (t, _) -> pago(list, "AT|gasto|$t|Tienda $n", 60_000L * (n + 1)) }
        AppTriggers.fire(store, AppTrigger.FOREGROUND)
        assertEquals(casos.mapIndexed { n, (_, c) -> "Tienda $n" to c }.toSet(), enDisco().map { it.merchant to it.cents.toLong() }.toSet())
    }

    @Test fun elEspacioDuroSeLeeIgualPorTodasLasVias() {
        val store = Store(name); val list = preparado(store)
        val json = "{\"v\":1,\"tipo\":\"gasto\",\"importe\":\"2,40\u00a0€\",\"comercio\":\"Kiosco\"}"
        AppleReminders.putInbox(list, "AT|gasto", json, Store.now() - 90_000)
        AppleReminders.putInbox(list, "allthis://gasto?importe=3,50%C2%A0%E2%82%AC&comercio=Bar", "", Store.now() - 60_000)
        AppTriggers.fire(store, AppTrigger.FOREGROUND)
        assertEquals(setOf("Kiosco" to 240L, "Bar" to 350L), enDisco().map { it.merchant to it.cents.toLong() }.toSet())
        // La acción de Atajos pregunta antes de escribir: si dijera «sin-importe», el pago se perdería ahí.
        assertEquals(null, ExpenseCapture.actionCheck(mapOf("importe" to "1,30\u00a0€", "comercio" to "Selecta Vending")))
        assertEquals(-123456L, com.allthis.ios.data.BankCsv.amount("-1.234,56\u00a0€"))
    }
}
