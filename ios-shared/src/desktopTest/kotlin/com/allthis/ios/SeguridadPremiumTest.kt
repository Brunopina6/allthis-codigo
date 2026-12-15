package com.allthis.ios

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import com.allthis.ios.data.*
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDateTime
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Auditoría de seguridad (fase 10, 15-dic). Cada prueba reproduce un hallazgo. */
class SeguridadPremiumTest {
    @get:Rule val rule = createComposeRule()

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-seg").toFile().path)
        LocalFiles.failWrites = false; LocalFiles.failReads = false; FileIo.fake.clear()
        Biometrics.available = "Face ID"; Biometrics.succeed = true; NodeLock.lockAll(); Vault.lock(); VaultKeys.key = null; VaultKeys.refuse = false
        Device.deleted.clear(); Device.written.clear()
    }
    @After fun fin() { LocalFiles.failWrites = false; LocalFiles.failIf = null; Device.failDelete = false; FileIo.fake.clear(); NodeLock.lockAll(); Vault.lock() }

    private fun calendario(vararg locked: String) {
        val s = Store(); s.addTask("Cita secreta", Format.today().toString()); s.update { it.copy(lockedNodes = locked.toList()) }
        rule.setContent { AllThisIosApp(s, Screen.Calendar) }
        rule.waitForIdle()
    }
    /** La recorre entera: la lista del día queda por debajo de lo que se ve al abrir. */
    private fun seVe() = runCatching { rule.onNodeWithTag("calendario-gestos").performScrollToNode(hasText("Cita secreta", substring = true)) }.isSuccess

    @Test fun elCalendarioNoEnseniaLoProtegido() { calendario("agenda.reminders"); assertFalse(seVe()) }
    @Test fun sinProtegerElCalendarioLoEnsenia() { calendario(); assertTrue(seVe()) }

    @Test fun laBovedaNoBorraElOriginalSiNoSePudoGuardar() = runBlocking<Unit> {
        val s = Store(); Vault.unlock(s) { assertNull(it) }
        val doc = (Docs.import(s, "hola".encodeToByteArray(), "nota.txt", "archivo") as Docs.Imported.Added).doc
        assertNotNull(FileIo.readBytes(doc.path))
        LocalFiles.failWrites = true
        assertNotNull(Vault.moveDoc(s, doc))
        assertNotNull(FileIo.readBytes(doc.path), "el original sigue")
        LocalFiles.failWrites = false
        assertEquals(1, Store().data.value.docs.size)
        // Y con espacio, entra y vuelve a salir sin perder nada.
        assertNull(Vault.moveDoc(s, doc))
        val item = s.data.value.vault.first()
        LocalFiles.failWrites = true
        assertNull(Vault.toDocuments(s, item.id).docId)
        assertNotNull(Vault.fileBytes(item), "el cifrado sigue")
    }

    private val texto = "hola".encodeToByteArray()
    private fun abierta(): Pair<Store, DocItem> {
        val s = Store(); Vault.unlock(s) { assertNull(it) }
        return s to (runBlocking { Docs.import(s, texto, "nota.txt", "archivo") } as Docs.Imported.Added).doc
    }
    /** Una sola copia en la bóveda, entera, y nada en Documentos: en memoria y en el archivo. */
    private fun movidoUnaVez(s: Store) = listOf(s, Store()).forEach { x ->
        assertEquals(0, x.data.value.docs.size); assertTrue(Vault.fileBytes(x.data.value.vault.single())!!.contentEquals(texto))
    }

    @Test fun reintentarTrasNoPoderGuardarNoDuplica() {
        val (s, doc) = abierta()
        LocalFiles.failWrites = true
        repeat(2) { assertNotNull(Vault.moveDoc(s, doc)) }
        assertEquals(1, s.data.value.docs.size); assertEquals(0, s.data.value.vault.size, "no queda a medias")
        LocalFiles.failWrites = false
        assertNull(Vault.moveDoc(s, doc)); movidoUnaVez(s)
    }

    @Test fun siNoSeBorraElOriginalLoDiceYReintentarNoDuplica() {
        val (s, doc) = abierta()
        Device.failDelete = true
        assertNotNull(Vault.moveDoc(s, doc), "no puede anunciar que ha ido bien")
        assertEquals(1, s.data.value.docs.size, "el original se sigue viendo")
        // La app se cierra y se vuelve a abrir antes de repetirlo.
        val t = Store(); assertEquals(1, t.data.value.docs.size); assertEquals(1, t.data.value.vault.size)
        Device.failDelete = false
        assertNull(Vault.moveDoc(t, t.data.value.docs.single())); movidoUnaVez(t)
    }

    @Test fun siFallaLaRetiradaDeLosDatosNoAnunciaExito() {
        val (s, doc) = abierta()
        LocalFiles.failIf = { doc.id + "\"" !in it.replace("d-" + doc.id, "") }
        assertNotNull(Vault.moveDoc(s, doc), "no puede anunciar que ha ido bien")
        assertEquals(1, s.data.value.docs.size); assertNotNull(FileIo.readBytes(doc.path)); assertFalse(doc.path in Device.deleted)
        LocalFiles.failIf = null
        assertNull(Vault.moveDoc(s, doc)); movidoUnaVez(s)
    }

    @Test fun unaCopiaCifradaQueNoSeLeeNoRetiraElOriginal() {
        val (s, doc) = abierta()
        val cifrado = Vault.DIR + "/d-" + doc.id + ".bin"
        FileIo.fake[cifrado] = byteArrayOf(1, 2, 3)
        assertNotNull(Vault.moveDoc(s, doc)); assertEquals(1, s.data.value.docs.size); assertEquals(0, s.data.value.vault.size)
        FileIo.fake.clear()
        assertNull(Vault.moveDoc(s, doc)); movidoUnaVez(s)
    }

    @Test fun sacarSinPoderQuitarloDeLaBovedaLoDiceYNoDuplica() = runBlocking<Unit> {
        val (s, doc) = abierta(); assertNull(Vault.moveDoc(s, doc))
        val item = s.data.value.vault.single()
        LocalFiles.failIf = { item.id !in it }
        assertNull(Vault.toDocuments(s, item.id).docId, "sigue en la bóveda")
        assertEquals(1, s.data.value.vault.size); assertNotNull(Vault.fileBytes(item))
        LocalFiles.failIf = null
        assertNotNull(Vault.toDocuments(s, item.id).docId)
        assertEquals(1, Store().data.value.docs.size); assertEquals(0, Store().data.value.vault.size)
    }

    @Test fun deshacerLaRestauracionNoQuitaProteccionesNiPierdeLaCopia() {
        val antes = Store("otro.json").apply { addTask("Traída", null) }.exportJson()
        val s = Store(); s.importJson(antes); assertTrue(s.canUndoRestore())
        s.update { it.copy(lockOn = true, lockedNodes = listOf("finance.main")) }
        LocalFiles.failWrites = true
        assertTrue("no ha podido guardar" in s.undoRestore())
        LocalFiles.failWrites = false
        assertTrue(s.canUndoRestore())
        s.undoRestore()
        val d = Store().data.value
        assertTrue(d.lockOn); assertEquals(listOf("finance.main"), d.lockedNodes); assertTrue(d.tasks.isEmpty())
    }

    @Test fun borrarElCicloLimpiaLasCopiasInternas() {
        val s = Store(); s.saveRec(Rec(id = "", kind = "period", title = "", date = "2026-11-03", number = 5.0)); s.addTask("Se queda", null)
        // Al volver a abrir se hace la copia diaria; una restauración deja la de deshacer.
        val t = Store(); t.importJson(Store("otro.json").apply { addTask("Traída", null) }.exportJson())
        fun copias() = LocalFiles.names("allthis.json").filter { "\"period\"" in LocalFiles.read(it).orEmpty() }
        assertTrue(copias().size > 1, "sin copias la prueba no comprueba nada: ${copias()}")
        assertTrue("copias internas" in t.eraseCycleData())
        assertEquals(emptyList(), copias())
        assertTrue(LocalFiles.names("allthis.json.").any { "Se queda" in LocalFiles.read(it).orEmpty() }, "lo demás sigue en las copias")
    }

    @Test fun losAvisosDeLugarYTareaNoDicenLoProtegido() {
        val now = LocalDateTime(2026, 12, 15, 9, 0)
        val d = AppData(remindersOn = true, places = listOf(Place("p", "Clínica X", 40.0, -3.0, onArrive = true)),
            tasks = listOf(TaskItem("t", "Recoger análisis", "2026-12-16", createdAt = 0, time = "10:00")))
        fun textos(x: AppData) = ReminderPlan.plan(x, now).joinToString { it.title + it.body }
        assertTrue("Clínica X" in textos(d))
        val p = d.copy(lockedNodes = listOf("auto.places", "agenda.reminders"))
        assertFalse("Clínica X" in textos(p)); assertFalse("análisis" in textos(p))
        assertTrue(ReminderPlan.plan(p, now).none { it.category != null })
    }

    @Test fun elBotonDeUnAvisoNoDaPorHechoLoQueNoSeGuardo() {
        val s = Store(); s.update { it.copy(remindersOn = true, tasks = listOf(TaskItem("t", "X", "2026-12-16", createdAt = 0, time = "10:00"))) }
        val done = NotificationActions.taskButtons(10).last().first
        LocalFiles.failWrites = true
        assertFalse(NotificationActions.handle(s, "allthis.task.t", done, LocalDateTime(2026, 12, 15, 9, 0)))
        LocalFiles.failWrites = false
        assertFalse(Store().data.value.tasks.single().done)
    }
}
