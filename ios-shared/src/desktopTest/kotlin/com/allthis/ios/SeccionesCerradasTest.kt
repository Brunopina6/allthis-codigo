package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.*
import com.allthis.ios.ui.OrderExtras
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Lo de una sección protegida no se ve ni sale desde otra (27-dic, revisión de seguridad). Datos ficticios. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class SeccionesCerradasTest {
    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-cerradas").toFile().path)
        NodeLock.lockAll(); Biometrics.available = "Face ID"; Biometrics.succeed = false; FileIo.previewed = null; FileIo.fake.clear(); Device.written.clear(); Device.deleted.clear()
    }
    @After fun luego() { NodeLock.lockAll(); Biometrics.succeed = true; FileIo.previewed = null; FileIo.fake.clear(); SystemSheets.preview = null; Vault.lock(); VaultKeys.key = null; Device.written.clear(); Device.deleted.clear() }

    private fun con(vararg cerradas: String, f: (AppData) -> AppData) = Store().also { s -> s.update { f(it.copy(animationsOn = false, hapticsOn = false, lockedNodes = cerradas.toList())) } }
    private fun en(s: Store, inicio: Screen, prueba: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(390f, 5000f), Density(1f, 1f)) { setContent { AllThisIosApp(s, inicio) }; waitForIdle(); prueba() }
    private fun SkikoComposeUiTest.hay(tag: String) = onAllNodesWithTag(tag).fetchSemanticsNodes().size
    private fun SkikoComposeUiTest.dice(t: String) = onAllNodesWithText(t, substring = true).fetchSemanticsNodes().size
    private fun SkikoComposeUiTest.toca(tag: String) { onNodeWithTag(tag).performClick(); waitForIdle() }
    private fun doc(id: String) = DocItem(id = id, title = "Papel $id", fileName = "$id.pdf", path = "Documentos/$id.pdf", mime = "application/pdf", size = 1, sha256 = id, createdAt = 0)
    private val hoy get() = Format.today()

    @Test fun elCalendarioExportadoNoLlevaLoProtegido() {
        val s = con("agenda.reminders") { it.copy(tasks = listOf(TaskItem("t", "Tarea secreta", due = hoy.toString(), createdAt = 0))) }; s.addEntryFicticia()
        assertTrue("Tarea secreta" in s.exportIcs() && "Cita normal" in s.exportIcs())
        en(s, Screen.Calendar) {
            toca("exportar-ics"); val ics = BackupFiles.lastShared!!.second
            assertFalse("Tarea secreta" in ics); assertTrue("Cita normal" in ics); assertEquals(1, dice("secciones protegidas"))
        }
    }
    private fun Store.addEntryFicticia() = update { it.copy(calendar = listOf(CalendarEntry("c", "u1", "Cita normal", hoy.toString()))) }

    @Test fun suscripcionesNoEnsenaMovimientosDeFinanzasCerrada() {
        val f = { d: AppData -> d.copy(movements = (1..3).map { i -> Movement("m$i", 1099, false, "Ocio", "", "2027-0$i-07", 0, merchant = "STREAMING FICTICIO") }) }
        en(con("finance.main", f = f), Screen.Records("finance.subscriptions")) { assertEquals(0, hay("suscripciones-detectadas")) }
        en(con(f = f), Screen.Records("finance.subscriptions")) { assertEquals(1, hay("suscripciones-detectadas"), "sin proteger, como siempre") }
    }

    @Test fun laNotificacionDeUnaMultaPideFaceId() {
        val s = con("files.documents") { it.copy(docs = listOf(doc("d1")), records = listOf(Rec(id = "v", kind = "vehicle", title = "Coche ficticio"), Rec(id = "f", kind = Fines.KIND, title = "Multa", date = hoy.toString(), status = Fines.PENDING, extra = mapOf(Fines.KEY_DOC to "d1", Fines.KEY_VEHICLE to "v")))) }
        en(s, Screen.Vehicle("v", com.allthis.ios.ui.VEHICLE_TAB_FINES)) {
            assertEquals(1, hay("multa-ver-f"), "la prueba tiene que ver el botón"); toca("multa-ver-f"); assertNull(FileIo.previewed); Biometrics.succeed = true; toca("multa-ver-f"); assertEquals("Documentos/d1.pdf", FileIo.previewed)
        }
    }

    @Test fun laFichaDeUnPedidoNoDiceElTituloDeLaFactura() {
        val s = con("files.documents") { it.copy(docs = listOf(doc("d1"))) }; val r = Rec(id = "p", kind = "order", title = "Pedido", extra = mapOf("doc" to "d1"))
        runSkikoComposeUiTest(Size(390f, 900f), Density(1f, 1f)) { setContent { OrderExtras(r, s) }; waitForIdle(); assertEquals(0, dice("Papel d1")); assertEquals(1, dice("protegid")); runOnIdle { NodeLock.unlock("files.documents") }; waitForIdle(); assertEquals(1, dice("Papel d1")) }
    }

    @Test fun elegirDeAllThisNoListaLoDelEscanerCerrado() {
        val s = con("files.scanner") { it.copy(files = listOf(StoredFile("e", FileKind.PDF, "Escaneo secreto", "PDF/e.pdf", 0, pages = 1))) }
        en(s, Screen.Documents()) { toca("doc-de-allthis"); assertEquals(0, dice("Escaneo secreto")); Biometrics.succeed = true; toca("desbloquear-nodo"); assertEquals(1, dice("Escaneo secreto")) }
    }

    @Test fun losFichajesCerradosNoPasanATrabajoSinFaceId() {
        val s = con("work.clock") { it.copy(jobs = listOf(Job("j", "Empleo ficticio")), clock = listOf(ClockEntry("k", Store.now() - 7_200_000, Store.now() - 3_600_000, note = "nota secreta"))) }
        en(s, Screen.Work) {
            onNodeWithTag("trabajo-lista").performScrollToNode(hasTestTag("pasar-fichajes")); assertEquals(0, dice("Pasar 1 fichaje")); toca("pasar-fichajes"); assertTrue(s.data.value.workShifts.isEmpty())
            Biometrics.succeed = true; toca("pasar-fichajes"); assertTrue(s.data.value.workShifts.isEmpty(), "primero se ve cuántos son"); assertEquals(1, dice("Pasar 1 fichaje")); toca("pasar-fichajes"); assertEquals(1, s.data.value.workShifts.size)
        }
    }

    // ───────────── Copias preparadas por otro ─────────────

    @Test fun unaCopiaPreparadaNoPuedeSenalarLaBovedaNiLosDatos() {
        for (p in listOf("Boveda", "Boveda/v1.bin", "boveda/v1.bin", "Copias/a.allthis", "allthis.json", "allthis.json.diaria-1", "../fuera.pdf")) {
            FileIo.fake[p] = byteArrayOf(1); val s = Store(); s.restoreIPhone("""{"docs":[{"id":"x","title":"Trampa","fileName":"a.pdf","path":"$p","mime":"application/pdf","size":1,"sha256":"h","createdAt":0}],"files":[{"id":"y","kind":"PDF","name":"Trampa","path":"$p","at":0}]}""")
            assertTrue(s.data.value.docs.isEmpty() && s.data.value.files.isEmpty(), p)
        }
        FileIo.fake["Documentos/bueno.pdf"] = byteArrayOf(1); val s = Store()
        s.restoreIPhone("""{"docs":[{"id":"x","title":"Bueno","fileName":"a.pdf","path":"Documentos/bueno.pdf","mime":"application/pdf","size":1,"sha256":"h","createdAt":0}]}"""); assertEquals(1, s.data.value.docs.size, "lo normal se restaura")
        FileIo.fake["Documentos/LEEME"] = byteArrayOf(1); val t = Store()
        t.restoreIPhone("""{"docs":[{"id":"x","title":"Sin extensión","fileName":"LEEME","path":"Documentos/LEEME","size":1,"sha256":"h","createdAt":0}]}"""); assertEquals(1, t.data.value.docs.size, "también sin extensión")
    }

    @Test fun elNumeroDeUnElementoDeLaBovedaNoPuedeSerUnaRuta() {
        Biometrics.succeed = true; val s = Store(); Vault.unlock(s) { assertNull(it) }
        Vault.addFile(s, byteArrayOf(1, 2, 3), "uno.jpg"); Vault.addFile(s, byteArrayOf(4, 5, 6), "dos.jpg")
        // La copia, con el número de un elemento cambiado a mano.
        val id = s.data.value.vault.first().id; val claro = SecureStreamReader.decrypt(Vault.exportBytes(s, "contraseña larga", 1000), "contraseña larga").decodeToString(); assertTrue(id in claro)
        val bytes = SecureStreamWriter.encrypt(claro.replace(id, "../../fuera").encodeToByteArray(), "contraseña larga", SecureBytes::next, 1000)
        s.update { it.copy(vault = emptyList()) }; Device.written.clear(); val r = Vault.prepareImport(s, bytes, "contraseña larga", Vault.session()); Vault.commitImport(s, r)
        assertEquals(2, s.data.value.vault.size, "no se pierde nada"); assertTrue(Device.written.keys.none { ".." in it }, "${Device.written.keys}")
        assertTrue(s.data.value.vault.all { Vault.fileBytes(it)?.size == 3 }, "y se abren los dos")
    }

    // ───────────── Hojas de cálculo ─────────────

    @Test fun unaNotaNoSaleComoFormula() {
        val c = ClockMath.csv(listOf(ClockEntry("k", 0, 3_600_000, note = "=1+1")), 3_600_000); assertTrue(";'=1+1" in c, c)
        val w = WorkCalc.csv(listOf(Job("j", "+Empleo")), listOf(WorkShift("s", "j", "2027-01-05", start = 480, end = 540, note = "@nota", rate = "=tarifa")), 2027, 1); assertTrue(";'+Empleo;" in w && ";'@nota" in w && ";'=tarifa;" in w, w)
    }
}
