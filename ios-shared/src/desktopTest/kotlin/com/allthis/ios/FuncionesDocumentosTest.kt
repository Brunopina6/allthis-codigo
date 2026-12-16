package com.allthis.ios

import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.allthis.ios.data.AppData
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.Clipboard
import com.allthis.ios.data.DataSearch
import com.allthis.ios.data.Device
import com.allthis.ios.data.DocFields
import com.allthis.ios.data.DocItem
import com.allthis.ios.data.Docs
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.Format
import com.allthis.ios.data.IPhoneBackup
import com.allthis.ios.data.IncomingLinks
import com.allthis.ios.data.Insurance
import com.allthis.ios.data.Links
import com.allthis.ios.data.LostPhoneInfo
import com.allthis.ios.data.LostPhonePlan
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.Ocr
import com.allthis.ios.data.OcrState
import com.allthis.ios.data.PlanPdf
import com.allthis.ios.data.Rec
import com.allthis.ios.data.RecEntry
import com.allthis.ios.data.ReminderPlan
import com.allthis.ios.data.ScreenShow
import com.allthis.ios.data.Screenshots
import com.allthis.ios.data.ShotTarget
import com.allthis.ios.data.Store
import com.allthis.ios.data.UserCategory
import com.allthis.ios.data.Vault
import com.allthis.ios.data.VaultBackup
import com.allthis.ios.data.VaultKeys
import com.allthis.ios.data.addDoc
import com.allthis.ios.data.addInsurancePremium
import com.allthis.ios.data.insurancePremiumToFinance
import com.allthis.ios.data.markLostPhonePlan
import com.allthis.ios.data.saveLostPhoneInfo
import com.allthis.ios.data.saveShot
import com.allthis.ios.data.setInsuranceDoc
import com.allthis.ios.ui.AssistantMemory
import com.allthis.ios.ui.SearchMemory
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Funciones nuevas de Documentos (9-dic; docs/IOS_DOCUMENTS_REVIEW.md, «🆕 Funciones nuevas (9-dic)») y los tres fallos pendientes
 * de la ronda anterior. Las de los pendientes fallaban antes del arreglo.
 */
class FuncionesDocumentosTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var dir: File
    private val today = LocalDate(2026, 12, 9)
    private val pw = "una clave larga 2026"

    @Before fun limpio() {
        dir = kotlin.io.path.createTempDirectory("allthis-ios-funciones-docs").toFile()
        System.setProperty("allthis.ios.dir", dir.path)
        Vault.lock(); VaultKeys.key = null; VaultKeys.refuse = false
        Biometrics.available = "Face ID"; Biometrics.succeed = true
        FileIo.picked = emptyList(); FileIo.fake.clear(); FileIo.previewed = null; FileIo.sharedBytes = null
        Device.written.clear(); Device.shared = null
        BackupFiles.bytesToPick = null
        Links.opened = null; Clipboard.text = null
        Ocr.answer = null; Ocr.hold = false; Ocr.mrzAnswer = null; Ocr.mrzCalls.clear(); Ocr.calls.clear()
        NodeLock.lockAll()
        SearchMemory.clear()
        AssistantMemory.resume = null
        ScreenShow.reset()
        PlanPdf.lastDoc = null; PlanPdf.lastPassword = null; PlanPdf.fail = false
    }

    @After fun fin() { Ocr.hold = false; Ocr.release(); AssistantMemory.resume = null; SearchMemory.clear(); Vault.lock(); ScreenShow.reset() }

    private fun abierta(store: Store): Store { var err: String? = "sin respuesta"; Vault.unlock(store) { err = it }; assertNull(err); return store }

    private fun scrollTo(tag: String) = rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag(tag))

    private fun ficha(tag: String) { rule.onNodeWithTag("doc-ficha-lista").performScrollToNode(hasTestTag(tag)) }

    private fun pdf(store: Store, title: String, extra: (DocItem) -> DocItem = { it }): String {
        val path = "Documentos/${title.hashCode()}-doc.pdf"
        Device.written[path] = "%PDF $title".encodeToByteArray()
        return store.addDoc(extra(DocItem("", title, "doc.pdf", path, mime = "application/pdf", size = 10, sha256 = title.hashCode().toString(), createdAt = 1, updatedAt = 1)))
    }

    /** Una imagen PNG de verdad (para que el modo «Enseñar» la pueda dibujar). */
    private fun png(): ByteArray {
        val img = java.awt.image.BufferedImage(40, 30, java.awt.image.BufferedImage.TYPE_INT_RGB)
        return ByteArrayOutputStream().also { javax.imageio.ImageIO.write(img, "png", it) }.toByteArray()
    }

    // ── Muestras de MRZ ──

    /** Pasaporte de ejemplo de ICAO 9303 (parte 4): dígitos de control publicados. */
    private val icaoPassport = "P<UTOERIKSSON<<ANNA<MARIA<<<<<<<<<<<<<<<<<<<\nL898902C36UTO7408122F1204159ZE184226B<<<<<10"
    /** Tarjeta de ejemplo de ICAO 9303 (parte 5, TD1). */
    private val icaoCard = "I<UTOD231458907<<<<<<<<<<<<<<<\n7408122F1204159UTO<<<<<<<<<<<6\nERIKSSON<<ANNA<MARIA<<<<<<<<<<"

    /** DNI español de prueba (99999999R es un DNI de ejemplo con la letra correcta), con sus dígitos de control. */
    private fun dniMrz(): String {
        val soporte = "BAA000589"
        val l1 = "IDESP$soporte${DocFields.checkDigit(soporte)}99999999R<<<<<<"
        val l2 = "800101${DocFields.checkDigit("800101")}F310101${DocFields.checkDigit("310101")}ESP<<<<<<<<<<<0"
        return "$l1\n$l2\nESPANOLA<ESPANOLA<<CARMEN<<<<"
    }

    // ═════════════ Pendientes ═════════════

    @Test fun pendienteLeerTextoConUnaLecturaColgadaSeVeLeyendo() {
        val store = Store()
        // Una lectura que se quedó a medias (se cerró la app) y nadie está leyendo ahora.
        val id = pdf(store, "Póliza") { it.copy(ocr = "texto viejo", ocrState = OcrState.RUNNING) }
        Ocr.hold = true
        Ocr.answer = { "Texto nuevo de la póliza" }
        rule.setContent { AllThisIosApp(store, Screen.Documents(id)) }
        ficha("estado-ocr"); rule.onNodeWithTag("estado-ocr").assertTextContains("no terminó", substring = true)
        ficha("leer-texto"); rule.onNodeWithTag("leer-texto").performClick()
        rule.waitForIdle()
        // Antes no cambiaba nada (el estado de la lectura no se observaba) y los toques siguientes no hacían nada sin decirlo.
        ficha("estado-ocr"); rule.onNodeWithTag("estado-ocr").assertTextContains("Leyendo el texto", substring = true)
        assertTrue(rule.onAllNodesWithTag("leer-texto").fetchSemanticsNodes().isEmpty())
        var again: String? = null
        Docs.runOcr(store, id) { again = it }
        assertTrue(again!!.contains("Ya se está leyendo"))
        rule.runOnIdle { Ocr.release() }
        rule.waitForIdle()
        store.data.value.docs.single().let { assertEquals("Texto nuevo de la póliza", it.ocr); assertEquals(OcrState.DONE, it.ocrState) }
        assertEquals(1, Ocr.calls.size)
    }

    @Test fun pendienteLasSugerenciasNoCambianLoYaEscrito() {
        val store = Store()
        store.saveNote(null, "Seguro del coche", "póliza")
        val d = store.data.value
        // Antes: «15 7 seguro» (lo escrito pasaba por la normalización y perdía la barra).
        assertEquals(listOf("15/7 seguro"), DataSearch.suggestions(d, "15/7 segu"))
        assertEquals(listOf("Pólizas: seguro"), DataSearch.suggestions(d, "Pólizas: segu"))
        assertTrue(DataSearch.suggestions(d, "seguro/").isEmpty())
    }

    @Test fun pendienteElAsistenteNoReabreUnaPreguntaVieja() {
        val store = Store()
        store.saveNote(null, "Seguro del coche", "Póliza 1234, vence en marzo")
        rule.setContent { AllThisIosApp(store, Screen.Assistant) }
        rule.onNodeWithText("Preguntar").performClick()
        rule.onNodeWithTag("pregunta").performTextInput("póliza")
        rule.waitForIdle()
        rule.onAllNodesWithTag("fuente-asistente").onFirst().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("nota-titulo").assertTextContains("Seguro del coche")
        // No vuelve atrás: abre el Asistente otra vez desde un atajo. Antes reaparecía «Preguntar» con «póliza» y sus resultados.
        rule.runOnIdle { IncomingLinks.handle("allthis://abrir?seccion=ai.assistant") }
        rule.waitForIdle()
        assertNull(AssistantMemory.resume)
        assertTrue(rule.onAllNodesWithTag("fuente-asistente").fetchSemanticsNodes().isEmpty())
        assertTrue(rule.onAllNodesWithText("póliza").fetchSemanticsNodes().isEmpty())
    }

    // ═════════════ 1. Copia de la bóveda: avisos y «Comprobar copia» ═════════════

    @Test fun laBovedaCuentaLosCambiosDesdeSuCopia() {
        val store = abierta(Store())
        assertFalse(VaultBackup.due(store.data.value, Store.now()), "bóveda vacía: no se avisa")
        val note = Vault.saveNote(store, null, "Wifi de casa", "clave1234")
        Vault.addFile(store, byteArrayOf(1, 2, 3), "foto.jpg")
        assertEquals(2, store.data.value.vaultChangesSinceBackup)
        assertTrue(VaultBackup.due(store.data.value, Store.now()), "sin copia nunca hecha: se avisa")
        assertTrue(VaultBackup.text(store.data.value, Store.now()).contains("aún no tiene copia"))
        val at = Store.now()
        Vault.markSaved(store, Vault.exportCopy(store, pw, iterations = 1000), at)
        store.data.value.let { assertEquals(at, it.vaultBackupAt); assertEquals(0, it.vaultChangesSinceBackup) }
        assertFalse(VaultBackup.due(store.data.value, at))
        assertNull(VaultBackup.planned(store.data.value.copy(remindersOn = true), Format.nowLocal()), "al día: sin notificación")
        Vault.saveNote(store, note, "Wifi de casa", "clave nueva 5678")
        assertEquals(1, store.data.value.vaultChangesSinceBackup)
        // Con cambios, avisa cuando pasan los días elegidos para las copias (7 por defecto).
        assertFalse(VaultBackup.due(store.data.value, at + 3 * 86_400_000L))
        assertTrue(VaultBackup.due(store.data.value, at + 8 * 86_400_000L))
        assertTrue(VaultBackup.text(store.data.value, at + 8 * 86_400_000L).startsWith("1 cambio en la bóveda"))
        // La notificación no dice qué hay dentro.
        val p = VaultBackup.planned(store.data.value.copy(remindersOn = true), Format.nowLocal())!!
        assertEquals("allthis.vault-backup", p.id)
        assertFalse(p.body.contains("Wifi"))
        assertTrue(ReminderPlan.plan(store.data.value.copy(remindersOn = true), Format.nowLocal()).any { it.id == "allthis.vault-backup" })
        // Con el recordatorio en «Nunca», ni aviso ni notificación.
        assertFalse(VaultBackup.due(store.data.value.copy(backupRemindDays = 0), at + 30 * 86_400_000L))
    }

    @Test fun comprobarUnaCopiaNoAnadeNada() {
        val store = abierta(Store())
        Vault.saveNote(store, null, "PIN", "4321")
        Vault.addFile(store, byteArrayOf(9, 8, 7, 6), "dni.jpg")
        val bytes = Vault.exportBytes(store, pw, iterations = 1000)
        val before = store.data.value.vault
        val ok = Vault.verifyBytes(bytes, pw)
        assertTrue(ok.ok)
        assertEquals(2, ok.items); assertEquals(1, ok.files); assertEquals(1, ok.notes)
        assertTrue(ok.message.contains("No se ha añadido nada"))
        assertEquals(before, store.data.value.vault)
        assertFalse(Vault.verifyBytes(bytes, "otra contraseña larga").ok)
        assertTrue(Vault.verifyBytes(bytes, "otra contraseña larga").message.contains("Contraseña incorrecta"))
        assertTrue(Vault.verifyBytes("hola".encodeToByteArray(), pw).message.contains("no es una copia"))
        // Recuperar en otro iPhone cuenta como cambios (aún no hay copia hecha desde allí).
        Vault.lock(); VaultKeys.key = null
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-otro").toFile().path)
        val other = abierta(Store())
        Vault.importBytes(other, bytes, pw)
        assertEquals(2, other.data.value.vaultChangesSinceBackup)
        assertTrue(VaultBackup.due(other.data.value, Store.now()))
    }

    @Test fun comprobarCopiaDesdeLaBoveda() {
        val store = abierta(Store())
        Vault.saveNote(store, null, "Wifi", "clave1234")
        BackupFiles.bytesToPick = Vault.exportCopy(store, pw, iterations = 1000).also { Vault.markSaved(store, it) }.bytes
        rule.setContent { AllThisIosApp(store, Screen.Vault) }
        scrollTo("boveda-copia-estado"); rule.onNodeWithTag("boveda-copia-estado").assertTextContains("Aún no has comprobado", substring = true)
        // Sin contraseña no se elige archivo.
        scrollTo("comprobar-boveda"); rule.onNodeWithTag("comprobar-boveda").performClick()
        // Se ve junto al botón, sin tener que subir (16-dic).
        rule.onNodeWithTag("boveda-copia-resultado").assertTextContains("Escribe primero la contraseña", substring = true)
        scrollTo("mensaje-boveda")
        scrollTo("clave-copia-boveda"); rule.onNodeWithTag("clave-copia-boveda").performTextInput(pw)
        scrollTo("comprobar-boveda"); rule.onNodeWithTag("comprobar-boveda").performClick()
        rule.waitUntil(30_000) { store.data.value.vaultVerifiedAt > 0 }
        rule.waitForIdle()
        scrollTo("boveda-copia-resultado"); rule.onNodeWithTag("boveda-copia-resultado").assertTextContains("Copia comprobada: 1 elemento", substring = true)
        scrollTo("boveda-copia-estado"); rule.onNodeWithTag("boveda-copia-estado").assertTextContains("Comprobada el", substring = true)
        assertEquals(1, store.data.value.vault.size)
    }

    @Test fun elInicioAvisaDeLaCopiaDeLaBoveda() {
        val store = abierta(Store())
        Vault.saveNote(store, null, "Wifi", "clave1234")
        rule.setContent { AllThisIosApp(store, Screen.Home) }
        scrollTo("inicio-copia-boveda")
        rule.onNodeWithTag("inicio-copia-boveda").assertTextContains("aún no tiene copia", substring = true)
        rule.onNodeWithTag("inicio-copia-boveda").performClick()
        rule.waitForIdle()
        scrollTo("exportar-boveda")
        rule.onNodeWithTag("exportar-boveda").assertExists()
    }

    @Test fun abrirUnaCopiaGeneralLaDaPorComprobada() {
        val d = Store().apply { saveNote(null, "Para la copia", "") }.data.value
        val bytes = IPhoneBackup.encrypt(d, pw, Store.now(), FileIo::readBytes, iterations = 1000).bytes
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-otro2").toFile().path)
        val other = Store()
        BackupFiles.bytesToPick = bytes
        rule.setContent { AllThisIosApp(other, Screen.Settings) }
        scrollTo("copia-comprobada"); rule.onNodeWithTag("copia-comprobada").assertTextContains("sin tocar nada", substring = true)
        scrollTo("importar"); rule.onNodeWithTag("importar").performClick()
        scrollTo("importar-clave"); rule.onNodeWithTag("importar-clave").performTextInput(pw)
        scrollTo("importar-abrir"); rule.onNodeWithTag("importar-abrir").performClick()
        rule.waitUntil(60_000) { rule.onAllNodesWithTag("importar-confirmar").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(other.data.value.backupVerifiedAt > 0)
        assertTrue(other.data.value.notes.isEmpty(), "comprobar no añade nada")
        scrollTo("copia-comprobada-ok"); rule.onNodeWithTag("copia-comprobada-ok").assertExists()
        scrollTo("copia-comprobada"); rule.onNodeWithTag("copia-comprobada").assertTextContains("Última copia comprobada", substring = true)
    }

    // ═════════════ 2. DNI, pasaporte y carné: leer número y caducidad ═════════════

    @Test fun digitosDeControlDeLaMrzYLetraDelDni() {
        assertEquals(6, DocFields.checkDigit("L898902C3"))
        assertEquals(2, DocFields.checkDigit("740812"))
        assertEquals(9, DocFields.checkDigit("120415"))
        assertEquals(7, DocFields.checkDigit("D23145890"))
        assertEquals('R', DocFields.dniLetter(99999999))
        assertTrue(DocFields.validDni("12345678Z"))
        assertFalse(DocFields.validDni("12345678A"))
        assertTrue(DocFields.validDni("X1234567L"))
    }

    @Test fun mrzDeEjemploDeIcao() {
        val p = DocFields.parseMrz(icaoPassport, today)!!
        assertEquals("TD3", p.format); assertEquals("L898902C3", p.number); assertEquals("2012-04-15", p.expires); assertEquals("1974-08-12", p.birth)
        val c = DocFields.parseMrz(icaoCard, today)!!
        assertEquals("TD1", c.format); assertEquals("D23145890", c.number); assertEquals("2012-04-15", c.expires)
        // Un dígito de control que no cuadra: no se acepta.
        assertNull(DocFields.parseMrz(icaoPassport.replace("7408122F", "7408123F"), today))
        val f = DocFields.extract(icaoPassport, today)
        assertEquals("Pasaporte", f.kind); assertEquals("Identidad", f.category); assertEquals(60, f.remindDays); assertTrue(f.mrzChecked)
    }

    @Test fun dniEspanolAunqueVisionConfundaLetras() {
        val f = DocFields.extract("ESPAÑA DOCUMENTO NACIONAL DE IDENTIDAD\n" + dniMrz(), today)
        assertEquals("DNI", f.kind); assertEquals("99999999R", f.number); assertEquals("2031-01-01", f.expires); assertTrue(f.mrzChecked)
        // Vision a veces lee O por 0 y K por «<»: dentro de la MRZ se corrige y los dígitos de control lo confirman.
        val ocr = dniMrz().replace("BAA000589", "BAAOOO589").replace("R<<<<<<", "R<<<KKK").replace("<<<<<<<<<<<0", "<<<<KKK<<<<0")
        val g = DocFields.extract(ocr, today)
        assertEquals("99999999R", g.number); assertEquals("2031-01-01", g.expires)
        // MRZ dañada: no se inventa nada y se marca para una segunda lectura.
        val broken = DocFields.extract(dniMrz().replace("F310101", "F310102"), today)
        assertNull(broken.expires); assertTrue(broken.mrzSuspect); assertFalse(broken.mrzChecked)
    }

    @Test fun carneTarjetaSanitariaYPolizaPorSusPalabras() {
        val carne = DocFields.extract("PERMISO DE CONDUCCIÓN\n4a. 01.02.2018\n4b. 01.02.2033\n5. 12345678Z", today)
        assertEquals("Carné de conducir", carne.kind); assertEquals("2033-02-01", carne.expires); assertEquals("12345678Z", carne.number); assertEquals(60, carne.remindDays)
        val pasaporte = DocFields.extract("PASAPORTE\nFecha de caducidad / Date of expiry\n15 MAR/MAR 2031", today)
        assertEquals("2031-03-15", pasaporte.expires)
        val poliza = DocFields.extract("Condiciones particulares\nPóliza nº 0123-4567\nFecha de vencimiento: 01/03/2027", today)
        assertEquals("Póliza", poliza.kind); assertEquals("Seguros", poliza.category); assertEquals("0123-4567", poliza.number)
        assertEquals("2027-03-01", poliza.expires); assertEquals(30, poliza.remindDays)
        val tarjeta = DocFields.extract("TARJETA SANITARIA\nCIP: ABCD123456789012", today)
        assertEquals("Tarjeta sanitaria", tarjeta.kind); assertEquals("Salud", tarjeta.category); assertEquals("ABCD123456789012", tarjeta.number); assertNull(tarjeta.expires)
    }

    @Test fun noSeInventanFechas() {
        // La fecha de nacimiento no es la caducidad.
        assertNull(DocFields.extract("DNI\nFecha de nacimiento 01 01 1980", today).expires)
        // Una «caducidad» de hace 40 años es una mala lectura.
        assertNull(DocFields.extract("Caducidad 01 01 1986", today).expires)
        assertTrue(DocFields.extract("Lista de la compra\npan y leche", today).isEmpty)
        // Si ya está todo igual en la ficha, no se ofrece rellenar.
        val f = DocFields.extract("PERMISO DE CONDUCCIÓN\n4b. 01.02.2033\n5. 12345678Z", today)
        assertTrue(DocFields.differences(f, "Identidad", "12345678z", "2033-02-01", 60).isEmpty())
        assertEquals(listOf("Caduca"), DocFields.differences(f, "Identidad", "12345678Z", null, 60).map { it.first }.filter { it != "Tipo" && it != "Aviso" })
    }

    @Test fun laFichaProponeRellenarYNoGuardaHastaPulsarGuardar() {
        val store = Store()
        val id = pdf(store, "Escaneo") { it.copy(ocr = "PERMISO DE CONDUCCIÓN\n4b. 01.02.2033\n5. 12345678Z", ocrState = OcrState.DONE) }
        rule.setContent { AllThisIosApp(store, Screen.Documents(id)) }
        ficha("doc-encontrado")
        rule.onNodeWithText("Encontrado en el documento (Carné de conducir)").assertExists()
        ficha("rellenar-campos"); rule.onNodeWithTag("rellenar-campos").performClick()
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithTag("doc-encontrado").fetchSemanticsNodes().isEmpty())
        store.data.value.docs.single().let { assertEquals("", it.reference); assertNull(it.expires) }
        ficha("doc-referencia"); rule.onNodeWithTag("doc-referencia").assertTextContains("12345678Z", substring = true)
        ficha("guardar-documento"); rule.onNodeWithTag("guardar-documento").performClick()
        rule.waitForIdle()
        store.data.value.docs.single().let {
            assertEquals("12345678Z", it.reference); assertEquals("2033-02-01", it.expires); assertEquals("Identidad", it.category); assertEquals(60, it.remindDays)
        }
    }

    @Test fun mrzQueNoCuadraPideUnaSegundaLecturaExacta() {
        val store = Store()
        val bad = dniMrz().replace("BAA000589", "BAA0O0S89")
        val id = pdf(store, "DNI escaneado") { it.copy(ocr = bad, ocrState = OcrState.DONE) }
        Ocr.mrzAnswer = { dniMrz() }
        rule.setContent { AllThisIosApp(store, Screen.Documents(id)) }
        rule.waitForIdle()
        assertEquals(1, Ocr.mrzCalls.size)
        ficha("doc-encontrado")
        rule.onNodeWithText("Número: 99999999R").assertExists()
    }

    @Test fun capturaDeUnDniRellenaNumeroYCaducidad() {
        val store = Store()
        val draft = Screenshots.propose("ESPAÑA\nDOCUMENTO NACIONAL DE IDENTIDAD\n" + dniMrz(), LocalDateTime(2026, 12, 9, 10, 0))
        assertEquals(ShotTarget.DOCUMENT, draft.target)
        assertEquals("99999999R", draft.docReference); assertEquals("2031-01-01", draft.docExpires); assertEquals(60, draft.docRemindDays)
        assertTrue(draft.reason.contains("caduca el"))
        val docId = pdf(store, "captura")
        store.saveShot(draft, docId)
        store.data.value.docs.single().let { assertEquals("99999999R", it.reference); assertEquals("2031-01-01", it.expires); assertEquals("Identidad", it.category) }
    }

    @Test fun enLaBovedaSeRellenaCifrado() {
        val store = abierta(Store())
        val f = File(dir, "dni.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        Vault.addFile(store, f.readBytes(), "dni.jpg")
        val item = store.data.value.vault.single()
        val found = DocFields.extract(icaoPassport, today)
        Vault.applyFound(store, item, "L898902C3", "2031-03-15", 60, "Identidad")
        val m = Vault.meta(store.data.value.vault.single())!!
        assertEquals("L898902C3", m.reference); assertEquals("2031-03-15", m.expires); assertEquals("Identidad", m.category); assertEquals(60, m.remindDays)
        assertFalse(store.data.value.vault.single().meta.contains("L898902C3"), "cifrado")
        assertEquals("Pasaporte", found.kind)
    }

    // ═════════════ 3. Seguros ═════════════

    private fun seguro(store: Store, end: String = "2027-02-15", extra: Map<String, String> = emptyMap()): String =
        store.saveRec(Rec("", Insurance.KIND, "Seguro del hogar", status = "Hogar", endDate = end,
            extra = mapOf(Insurance.COMPANY to "Mapfre", Insurance.POLICY to "H-123", Insurance.PHONE to "900 123 456") + extra))

    @Test fun segurosPlazoAvisosPrimasYFinanzas() {
        val store = Store()
        val id = seguro(store)
        val r = { store.data.value.records.single { it.id == id } }
        assertEquals(LocalDate(2027, 1, 16), Insurance.noticeDay("2027-02-15"))
        assertTrue(Insurance.noticeText("2027-02-15", today)!!.contains("16"))
        // Avisos a 45 y 30 días del vencimiento, con el plazo orientativo.
        val rem = Insurance.reminders(store.data.value, today, 9)
        assertEquals(listOf("allthis.insurance.$id.45", "allthis.insurance.$id.30"), rem.map { it.id })
        assertEquals(LocalDate(2027, 1, 1), rem[0].at.date)
        assertTrue(rem[1].body.contains("último día"))
        assertTrue(ReminderPlan.plan(store.data.value.copy(remindersOn = true), LocalDateTime(today, kotlinx.datetime.LocalTime(8, 0))).any { it.id == "allthis.insurance.$id.30" })
        // Con Documentos protegido, la notificación no dice de qué seguro se trata.
        val hidden = ReminderPlan.plan(store.data.value.copy(remindersOn = true, lockedNodes = listOf("files.documents")), LocalDateTime(today, kotlinx.datetime.LocalTime(8, 0)))
        assertFalse(hidden.single { it.id == "allthis.insurance.$id.30" }.body.contains("hogar"))
        // Primas: cuánto sube.
        store.addInsurancePremium(id, "2025-02-15", 30_000)
        store.addInsurancePremium(id, "2026-02-15", 33_000)
        assertEquals(3_000L to 10, Insurance.rise(r()))
        assertTrue(Insurance.premiumText(r())!!.contains("10 %"))
        // A Finanzas una sola vez, como gasto de «Casa» (o «Seguros» si la persona la creó).
        val e = Insurance.premiums(r()).last()
        store.insurancePremiumToFinance(id, e); store.insurancePremiumToFinance(id, e)
        store.data.value.movements.single().let { assertEquals(33_000L, it.cents); assertEquals("Casa", it.category); assertFalse(it.income) }
        assertEquals("Seguros", Insurance.financeCategory(r(), store.data.value.copy(userCategories = listOf(UserCategory("Seguros")))))
        // Dado de baja: sin avisos.
        store.saveRec(r().copy(done = true))
        assertTrue(Insurance.reminders(store.data.value, today, 9).isEmpty())
        // Un vencimiento ya pasado no avisa.
        assertTrue(Insurance.reminders(Store().apply { seguro(this, "2026-12-01") }.data.value, today, 9).isEmpty())
    }

    @Test fun elSeguroDelCocheSaleDeGarajeYLaPolizaDeDocumentos() {
        val store = Store()
        store.saveRec(Rec("", "vehicle", "Seat Ibiza", endDate = "2027-05-01", extra = mapOf("insurer" to "Línea Directa", "policy" to "C-9", "insuranceCents" to "25000")))
        val car = Insurance.cars(store.data.value).single()
        assertEquals("Línea Directa", car.company); assertEquals("2027-05-01", car.expires); assertEquals(25_000L, car.cents)
        val id = seguro(store)
        store.addInsurancePremium(id, "2026-02-15", 30_000)
        assertEquals(55_000L, Insurance.yearlyTotal(store.data.value))
        val other = pdf(store, "Factura luz") { it.copy(category = "Facturas") }
        val policy = pdf(store, "Póliza hogar") { it.copy(category = "Seguros") }
        assertEquals(policy, Insurance.policyCandidates(store.data.value.docs, "").first().id)
        assertTrue(Insurance.policyCandidates(store.data.value.docs, "").any { it.id == other })
        store.setInsuranceDoc(id, policy)
        assertEquals(policy, Insurance.docId(store.data.value.records.single { it.id == id }))
    }

    @Test fun pantallaDeSegurosLlamarVerPolizaYPrimas() {
        val store = Store()
        val policy = pdf(store, "Póliza hogar") { it.copy(category = "Seguros") }
        val id = seguro(store, extra = mapOf(Insurance.DOC to policy))
        rule.setContent { AllThisIosApp(store, Screen.Documents()) }
        rule.onNodeWithTag("ir-seguros").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("seguro").assertTextContains("Mapfre", substring = true)
        rule.onNodeWithTag("seguro-plazo", true).assertExists()
        rule.onNodeWithTag("seguro-llamar").performClick()
        assertEquals("tel:900123456", Links.opened)
        rule.onNodeWithTag("seguro-ver-poliza").performClick()
        rule.waitForIdle()
        ficha("doc-nombre"); rule.onNodeWithTag("doc-nombre").assertTextContains("Póliza hogar", substring = true)

        // La ficha del seguro: apuntar la prima y pasarla a Finanzas.
        rule.setContent { AllThisIosApp(store, Screen.RecordEdit(Insurance.KIND, id)) }
        scrollTo("prima-importe"); rule.onNodeWithTag("prima-importe").performTextInput("312,40")
        scrollTo("prima-apuntar"); rule.onNodeWithTag("prima-apuntar").performClick()
        rule.waitForIdle()
        assertEquals(31_240L, Insurance.current(store.data.value.records.single { it.id == id }))
        scrollTo("prima-finanzas"); rule.onNodeWithTag("prima-finanzas").performClick()
        rule.waitForIdle()
        assertEquals(1, store.data.value.movements.size)
        assertTrue(rule.onAllNodesWithTag("prima-finanzas").fetchSemanticsNodes().isEmpty(), "ya está en Finanzas")
        scrollTo("poliza-enlazada"); rule.onNodeWithTag("poliza-enlazada").assertTextContains("Póliza hogar", substring = true)
    }

    // ═════════════ 4. Modo «Enseñar» ═════════════

    @Test fun ensenarUnaImagenConBrilloYSalirConFaceId() {
        val store = Store()
        val path = "Documentos/dni.png"
        Device.written[path] = png()
        val id = store.addDoc(DocItem("", "DNI", "dni.png", path, mime = "image/png", size = 10, sha256 = "x", createdAt = 1, updatedAt = 1))
        rule.setContent { AllThisIosApp(store, Screen.Documents(id)) }
        ficha("ensenar-documento"); rule.onNodeWithTag("ensenar-documento").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("ensenar").assertExists()
        rule.onNodeWithTag("ensenar-pagina").assertExists()
        rule.onNodeWithTag("ensenar-acceso-guiado").assertTextContains("Acceso Guiado", substring = true)
        assertEquals(1.0, ScreenShow.brightness); assertTrue(ScreenShow.idleTimerDisabled)
        // Sin Face ID no se sale.
        Biometrics.succeed = false
        rule.onNodeWithTag("salir-ensenar").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("ensenar-mensaje").assertExists()
        assertTrue(ScreenShow.active)
        Biometrics.succeed = true
        rule.onNodeWithTag("salir-ensenar").performClick()
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithTag("ensenar").fetchSemanticsNodes().isEmpty())
        assertFalse(ScreenShow.active); assertEquals(0.4, ScreenShow.brightness); assertFalse(ScreenShow.idleTimerDisabled)
        ficha("doc-nombre")
    }

    @Test fun ensenarUnPdfPaginaAPagina() {
        val store = Store()
        val id = pdf(store, "Tarjeta de embarque")
        ScreenShow.pdfPages = listOf(png(), png())
        rule.setContent { AllThisIosApp(store, Screen.Documents(id)) }
        ficha("ensenar-documento"); rule.onNodeWithTag("ensenar-documento").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("ensenar-numero").assertTextContains("Página 1 de 2")
        rule.onNodeWithTag("ensenar-siguiente").performClick()
        rule.onNodeWithTag("ensenar-numero").assertTextContains("Página 2 de 2")
        // Un PDF que no se puede preparar lo dice, sin abrir nada.
        rule.onNodeWithTag("salir-ensenar").performClick()
        rule.waitForIdle()
        ScreenShow.pdfPages = null
        ficha("ensenar-documento"); rule.onNodeWithTag("ensenar-documento").performClick()
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithTag("ensenar").fetchSemanticsNodes().isEmpty())
        ficha("mensaje-documento"); rule.onNodeWithTag("mensaje-documento").assertTextContains("No se pudo preparar", substring = true)
    }

    @Test fun ensenarUnQrYUnArchivoDeLaBoveda() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.QrGen) }
        rule.onNodeWithTag("qr-campo-0").performTextInput("example.org")
        scrollTo("ensenar-qr"); rule.onNodeWithTag("ensenar-qr").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("ensenar").assertExists()
        assertTrue(ScreenShow.active)
        rule.onNodeWithTag("salir-ensenar").performClick()
        rule.waitForIdle()
        assertFalse(ScreenShow.active)
        // Lo escrito sigue ahí.
        rule.onNodeWithTag("qr-campo-0").assertTextContains("example.org", substring = true)

        val vault = abierta(Store())
        Vault.addFile(vault, png(), "carnet.png")
        rule.setContent { AllThisIosApp(vault, Screen.Vault) }
        scrollTo("elemento-boveda"); rule.onAllNodesWithTag("elemento-boveda").onFirst().performClick()
        rule.waitForIdle()
        scrollTo("ensenar-boveda"); rule.onNodeWithTag("ensenar-boveda").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("ensenar-pagina").assertExists()
    }

    // ═════════════ 5. Plan «He perdido el iPhone» ═════════════

    @Test fun planConContactosSinDatosDeSaludYAvisoSiCambia() {
        val store = Store()
        store.saveRec(Rec("", "emergency", "Ana (hermana)", place = "600 111 222", status = "Contacto de emergencia"))
        store.saveRec(Rec("", "emergency", "Penicilina", status = "Alergia"))
        store.saveLostPhoneInfo(LostPhoneInfo(carrier = " Movistar ", carrierPhone = "1004", imei = "490154203237518"))
        val now = Store.now()
        val text = LostPhonePlan.text(LostPhonePlan.content(store.data.value, now))
        assertTrue(text.contains("Movistar (1004)")); assertTrue(text.contains("490154203237518")); assertTrue(text.contains("Ana (hermana): 600 111 222"))
        assertFalse(text.contains("Penicilina"), "nunca datos de salud")
        assertTrue(text.contains("Número de serie: ____"), "lo que falta queda en blanco para escribirlo a mano")
        assertTrue(text.contains("icloud.com/find"))
        assertEquals(true, LostPhonePlan.imeiLooksRight("49015420323751 8"))
        assertEquals(false, LostPhonePlan.imeiLooksRight("490154203237519"))
        assertNull(LostPhonePlan.imeiLooksRight(""))
        assertEquals(LostPhonePlan.State.NEVER, LostPhonePlan.state(store.data.value, now))
        assertFalse(LostPhonePlan.shouldWarn(store.data.value, now), "a quien no lo ha hecho no se le insiste en el Inicio")
        store.markLostPhonePlan(now)
        assertEquals(LostPhonePlan.State.OK, LostPhonePlan.state(store.data.value, now))
        // Cambiar un teléfono o un contacto lo deja desactualizado; las fechas de las copias, no (solo si hay copia o no).
        store.update { it.copy(backupLastAt = now) }
        assertEquals(LostPhonePlan.State.OUTDATED, LostPhonePlan.state(store.data.value, now))
        store.markLostPhonePlan(now)
        store.update { it.copy(backupLastAt = now + 86_400_000L) }
        assertEquals(LostPhonePlan.State.OK, LostPhonePlan.state(store.data.value, now))
        store.saveLostPhoneInfo(store.data.value.lostPhone.copy(bankPhone = "915 000 000"))
        assertTrue(LostPhonePlan.shouldWarn(store.data.value, now))
        assertEquals(now, store.data.value.lostPhone.planAt, "guardar los datos no cambia cuándo se hizo el PDF")
        // Pasado un año, conviene rehacerlo.
        store.markLostPhonePlan(now)
        assertEquals(LostPhonePlan.State.OLD, LostPhonePlan.state(store.data.value, now + 400 * 86_400_000L))
        assertEquals("La contraseña del PDF debe tener al menos 8 caracteres.", LostPhonePlan.passwordProblem("corta", "corta"))
        assertEquals("Las contraseñas no coinciden.", LostPhonePlan.passwordProblem("bastante larga", "bastante largo"))
        assertNull(LostPhonePlan.passwordProblem("bastante larga", "bastante larga"))
    }

    @Test fun crearElPdfDelPlanConContrasena() {
        val store = Store()
        store.saveRec(Rec("", "emergency", "Ana", place = "600 111 222", status = "Contacto de emergencia"))
        rule.setContent { AllThisIosApp(store, Screen.Documents()) }
        rule.onNodeWithTag("ir-plan-iphone").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("plan-estado").assertTextContains("Aún no lo has hecho", substring = true)
        rule.onNodeWithTag("plan-compania").performTextInput("Movistar")
        rule.onNodeWithTag("plan-imei").performTextInput("123")
        rule.onNodeWithText("No parece un IMEI", substring = true).assertExists()
        rule.onNodeWithTag("plan-imei").performTextClearance(); rule.onNodeWithTag("plan-imei").performTextInput("490154203237518")
        scrollTo("plan-clave"); rule.onNodeWithTag("plan-clave").performTextInput("corta")
        scrollTo("plan-clave2"); rule.onNodeWithTag("plan-clave2").performTextInput("corta")
        scrollTo("plan-crear"); rule.onNodeWithTag("plan-crear").performClick()
        scrollTo("plan-mensaje"); rule.onNodeWithTag("plan-mensaje").assertTextContains("al menos 8", substring = true)
        assertNull(FileIo.sharedBytes)
        scrollTo("plan-clave"); rule.onNodeWithTag("plan-clave").performTextInput(" pero larga")
        scrollTo("plan-clave2"); rule.onNodeWithTag("plan-clave2").performTextInput(" pero larga")
        scrollTo("plan-crear"); rule.onNodeWithTag("plan-crear").performClick()
        rule.waitForIdle()
        val (name, bytes) = FileIo.sharedBytes!!
        assertTrue(name.endsWith(".pdf")); assertTrue(bytes.decodeToString().startsWith("%PDF"))
        assertEquals("corta pero larga", PlanPdf.lastPassword)
        val text = LostPhonePlan.text(PlanPdf.lastDoc!!)
        assertTrue(text.contains("Movistar")); assertTrue(text.contains("490154203237518")); assertTrue(text.contains("Ana: 600 111 222"))
        assertFalse(text.contains("corta pero larga"), "la contraseña no va dentro")
        assertEquals(LostPhonePlan.State.OK, LostPhonePlan.state(store.data.value, Store.now()))
        assertEquals("Movistar", store.data.value.lostPhone.carrier)
        scrollTo("plan-estado"); rule.onNodeWithTag("plan-estado").assertTextContains("Está al día", substring = true)

        // Cambia un contacto: el Inicio avisa de que conviene rehacerlo.
        store.saveRec(Rec("", "emergency", "Luis", place = "600 333 444", status = "Contacto de emergencia"))
        rule.setContent { AllThisIosApp(store, Screen.Home) }
        scrollTo("inicio-plan-iphone"); rule.onNodeWithTag("inicio-plan-iphone").assertTextContains("conviene rehacerlo", substring = true)
    }

    @Test fun nuevosCamposEnLaCopiaYConValoresDeFabrica() {
        val d = AppData()
        assertEquals(0L, d.vaultBackupAt); assertEquals(0, d.vaultChangesSinceBackup); assertEquals(0L, d.vaultVerifiedAt); assertEquals(0L, d.backupVerifiedAt)
        assertEquals(LostPhoneInfo(), d.lostPhone)
        // Un JSON antiguo (sin los campos nuevos) se sigue leyendo.
        val old = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }.decodeFromString(AppData.serializer(), "{}")
        assertEquals(LostPhoneInfo(), old.lostPhone)
        val withPlan = d.copy(lostPhone = LostPhoneInfo(carrier = "Orange", imei = "490154203237518"), vaultBackupAt = 5, backupVerifiedAt = 6)
        // Y van en la copia general (la ida y vuelta de cada campo la comprueba CopiasSeguridadTest).
        val json = IPhoneBackup.read(IPhoneBackup.build(withPlan, Store.now(), FileIo::readBytes).zip).json
        assertTrue(json.contains("Orange")); assertTrue(json.contains("490154203237518"))
    }
}
