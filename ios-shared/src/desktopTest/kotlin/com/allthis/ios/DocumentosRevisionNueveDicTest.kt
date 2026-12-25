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
import androidx.compose.ui.test.performTextInput
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.DocFields
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.Insurance
import com.allthis.ios.data.LostPhoneInfo
import com.allthis.ios.data.LostPhonePlan
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.Rec
import com.allthis.ios.data.Screenshots
import com.allthis.ios.data.ShotTarget
import com.allthis.ios.data.ShowMode
import com.allthis.ios.data.Store
import com.allthis.ios.data.Time
import com.allthis.ios.data.Vault
import com.allthis.ios.data.VaultBackup
import com.allthis.ios.data.VaultItem
import com.allthis.ios.data.VaultKeys
import com.allthis.ios.data.addInsurancePremium
import com.allthis.ios.data.insurancePremiumToFinance
import com.allthis.ios.data.markLostPhonePlan
import com.allthis.ios.data.saveLostPhoneInfo
import com.allthis.ios.data.setNodeLocked
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Revisión de las funciones nuevas de Documentos (9-dic): lo que encontraron los dos revisores. Cada prueba fallaba antes del
 * arreglo (o no compilaba, cuando el arreglo añade una función nueva: se dice en cada una).
 */
class DocumentosRevisionNueveDicTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var dir: File
    private val today = LocalDate(2026, 12, 9)
    private val pw = "una clave larga 2026"
    private val emergencyNode get() = NodeLock.nodeOfKind("emergency")!!

    @Before fun limpio() {
        dir = kotlin.io.path.createTempDirectory("allthis-ios-revision-docs").toFile()
        System.setProperty("allthis.ios.dir", dir.path)
        Vault.lock(); VaultKeys.key = null; VaultKeys.refuse = false
        Biometrics.available = "Face ID"; Biometrics.succeed = true
        FileIo.sharedBytes = null; FileIo.shareCompletes = true
        NodeLock.lockAll()
    }

    @After fun fin() { Vault.lock(); NodeLock.lockAll(); FileIo.shareCompletes = true; Biometrics.succeed = true }

    private fun abierta(store: Store): Store { var err: String? = "sin respuesta"; Vault.unlock(store) { err = it }; assertNull(err); return store }

    private fun scrollTo(tag: String) = rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag(tag))

    // ── 1. Una nómina o una factura con el NIF del titular no es un DNI ──

    @Test fun unaNominaOUnaFacturaConNifNoSonUnDni() {
        val nomina = "NÓMINA\nEmpresa Ejemplo SL\nTrabajador: Ana Pérez\nNIF: 12345678Z\nLíquido a percibir 1.500,00 €"
        val f = DocFields.extract(nomina, today)
        // Antes: kind = «DNI», categoría «Identidad» y el NIF como número.
        assertNull(f.kind); assertNull(f.category); assertNull(f.number)
        assertTrue(DocFields.differences(f, "Trabajo", "", null, 30).isEmpty(), "la ficha no propone nada")
        // Con la etiqueta «DNI:» dentro de una factura, tampoco.
        val factura = DocFields.extract("FACTURA nº 2026-118\nCliente: Ana Pérez\nDNI: 12345678Z\nBase imponible 100,00\nIVA 21 %\nTotal 121,00 €", today)
        assertNull(factura.kind); assertNull(factura.number)
        // En Capturas el borrador se queda con su categoría y sin número.
        val draft = Screenshots.propose(nomina, LocalDateTime(2026, 12, 9, 10, 0))
        assertEquals(ShotTarget.DOCUMENT, draft.target)
        assertNotEquals("DNI", draft.title); assertEquals("Trabajo", draft.docCategory); assertEquals("", draft.docReference)
        // Un DNI de verdad sigue saliendo como DNI.
        val dni = DocFields.extract("DNI 12345678Z\nVálido hasta 01 02 2031", today)
        assertEquals("DNI", dni.kind); assertEquals("12345678Z", dni.number); assertEquals("2031-02-01", dni.expires)
        val carne = DocFields.extract("PERMISO DE CONDUCCIÓN\n4b. 01.02.2033\n5. 12345678Z", today)
        assertEquals("12345678Z", carne.number)
    }

    // ── 2. Una TIE con su MRZ sale como «NIE / TIE» ──

    @Test fun unaTieConMrzEsNieYNoDni() {
        val soporte = "E01234567"
        val l1 = "IRESP$soporte${DocFields.checkDigit(soporte)}X1234567L<<<<<<"
        val l2 = "800101${DocFields.checkDigit("800101")}M310101${DocFields.checkDigit("310101")}ESP<<<<<<<<<<<0"
        val f = DocFields.extract("$l1\n$l2\nPEREZ<<ANA<<<<<<<<<<<<<<<<<<<<", today)
        assertTrue(f.mrzChecked)
        // Antes: «DNI» (la rama del DNI iba primero y también da por buenos los X/Y/Z).
        assertEquals("NIE / TIE", f.kind); assertEquals("X1234567L", f.number); assertEquals("Identidad", f.category)
    }

    // ── 3. La copia de la bóveda solo cuenta si se guarda ──

    @Test fun prepararLaCopiaNoTocaLosDatos() {
        val store = abierta(Store())
        Vault.saveNote(store, null, "Wifi", "clave1234")
        Vault.saveNote(store, null, "PIN", "4321")
        val before = store.data.value
        // Antes: exportBytes anotaba la copia (vaultBackupAt) y ponía el contador a cero, y lo hacía desde el hilo de fondo.
        Vault.exportBytes(store, pw, iterations = 1000)
        assertEquals(before, store.data.value)
        assertEquals(0L, store.data.value.vaultBackupAt); assertEquals(2, store.data.value.vaultChangesSinceBackup)
        // Lo que cambia mientras se cifra no se pierde al anotar la copia.
        val copy = Vault.exportCopy(store, pw, iterations = 1000)
        Vault.saveNote(store, null, "Otra", "nota")
        Vault.markSaved(store, copy)
        assertTrue(store.data.value.vaultBackupAt > 0); assertEquals(1, store.data.value.vaultChangesSinceBackup)
    }

    /** (No compilaba antes: [FileIo.shareCompletes] y [FileIo.shareBytesThen] son nuevos.) */
    @Test fun cancelarLaHojaDeCompartirNoDaLaCopiaPorHecha() {
        val store = abierta(Store())
        Vault.saveNote(store, null, "Wifi", "clave1234")
        Vault.saveNote(store, null, "PIN", "4321")
        FileIo.shareCompletes = false
        rule.setContent { AllThisIosApp(store, Screen.Vault) }
        scrollTo("clave-copia-boveda"); rule.onNodeWithTag("clave-copia-boveda").performTextInput(pw)
        scrollTo("exportar-boveda"); rule.onNodeWithTag("exportar-boveda").performClick()
        rule.waitUntil(60_000) { FileIo.sharedBytes != null }
        rule.waitForIdle()
        assertEquals(0L, store.data.value.vaultBackupAt); assertEquals(2, store.data.value.vaultChangesSinceBackup)
        assertTrue(VaultBackup.due(store.data.value, Store.now()))
        // El aviso se escribe después de cerrar la hoja: se espera a que salga.
        scrollTo("mensaje-boveda")
        // Ha fallado alguna vez dentro de la batería larga, sin causa demostrada: si vuelve a pasar, que diga qué se veía.
        try { rule.waitUntil(15_000) { rule.onAllNodesWithText("No se ha guardado la copia", substring = true).fetchSemanticsNodes().isNotEmpty() } }
        catch (e: androidx.compose.ui.test.ComposeTimeoutException) {
            val visto = rule.onAllNodesWithTag("mensaje-boveda").fetchSemanticsNodes().map { n -> n.config.toString() + n.children.map { it.config.toString() } }
            throw AssertionError("No sale el aviso de copia sin guardar. Abierta: ${Vault.unlocked.value}; termina: ${FileIo.shareCompletes}; se ve: $visto", e)
        }
        // Ahora sí se guarda.
        FileIo.shareCompletes = true; FileIo.sharedBytes = null
        scrollTo("clave-copia-boveda"); rule.onNodeWithTag("clave-copia-boveda").performTextInput(pw)
        scrollTo("exportar-boveda"); rule.onNodeWithTag("exportar-boveda").performClick()
        rule.waitUntil(60_000) { store.data.value.vaultBackupAt > 0 }
        rule.waitForIdle()
        assertEquals(0, store.data.value.vaultChangesSinceBackup)
        scrollTo("boveda-copia-estado"); rule.onNodeWithTag("boveda-copia-estado").assertTextContains("al día", substring = true)
    }

    // ── 4. Aviso de copia de la bóveda: los días del recordatorio también sin copia previa ──

    @Test fun elAvisoDeLaBovedaEsperaLosDiasElegidos() {
        val first = Time.millis(LocalDateTime(2026, 12, 9, 10, 0))
        val d = AppData(vault = listOf(VaultItem("v1", "x", at = first)), remindersOn = true, backupRemindDays = 30, reminderHour = 9)
        // Antes: mañana a las 9 (y así cada día).
        assertEquals(LocalDateTime(2027, 1, 8, 9, 0), VaultBackup.planned(d, LocalDateTime(2026, 12, 9, 10, 5))!!.at)
        assertEquals(LocalDateTime(2027, 1, 8, 9, 0), VaultBackup.planned(d, LocalDateTime(2026, 12, 10, 10, 0))!!.at)
        // Pasado el día sin hacer la copia, el siguiente aviso llega a los mismos días, no al día siguiente.
        assertEquals(LocalDateTime(2027, 2, 7, 9, 0), VaultBackup.planned(d, LocalDateTime(2027, 1, 23, 10, 0))!!.at)
        // Con copia y cambios, igual: 30 días después de la copia.
        val withCopy = d.copy(vaultBackupAt = first, vaultChangesSinceBackup = 2)
        assertEquals(LocalDateTime(2027, 1, 8, 9, 0), VaultBackup.planned(withCopy, LocalDateTime(2026, 12, 20, 8, 0))!!.at)
    }

    // ── 5. Bóveda: «Rellenar» deja revisar antes de guardar y se puede deshacer ──

    @Test fun enLaBovedaRellenarPideConfirmarYSePuedeDeshacer() {
        val store = abierta(Store())
        val passport = "P<UTOERIKSSON<<ANNA<MARIA<<<<<<<<<<<<<<<<<<<\nL898902C36UTO7408122F1204159ZE184226B<<<<<10"
        Vault.addFile(store, byteArrayOf(1, 2, 3), "pasaporte.jpg", info = { it.copy(ocr = passport, ocrGap = "No se ha podido leer la página 2.") })
        val meta = { Vault.meta(store.data.value.vault.single())!! }
        rule.setContent { AllThisIosApp(store, Screen.Vault) }
        scrollTo("elemento-boveda"); rule.onAllNodesWithTag("elemento-boveda").onFirst().performClick()
        rule.waitForIdle()
        scrollTo("boveda-rellenar"); rule.onNodeWithTag("boveda-falta", useUnmergedTree = true).assertExists(); rule.onNodeWithTag("boveda-rellenar").performClick()
        rule.waitForIdle()
        // Antes ya estaba guardado y cifrado aquí.
        assertEquals("", meta().reference); assertNull(meta().expires)
        rule.onNodeWithTag("boveda-revisar", useUnmergedTree = true).assertExists()
        scrollTo("boveda-guardar-encontrado")
        rule.onNodeWithText("Número: L898902C3", substring = true, useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("boveda-guardar-encontrado").performClick()
        rule.waitForIdle()
        assertEquals("L898902C3", meta().reference); assertEquals("Identidad", meta().category)
        scrollTo("boveda-deshacer"); rule.onNodeWithTag("boveda-deshacer").performClick()
        rule.waitForIdle()
        assertEquals("", meta().reference); assertNull(meta().expires); assertEquals("", meta().category)
    }

    // ── 6. Seguros: corregir una prima ya pasada a Finanzas ──

    @Test fun corregirUnaPrimaYaEnFinanzasPoneAlDiaElGasto() {
        val store = Store()
        val id = store.saveRec(Rec("", Insurance.KIND, "Seguro del hogar", status = "Hogar", endDate = "2027-02-15", extra = mapOf(Insurance.COMPANY to "Mapfre")))
        store.addInsurancePremium(id, "2026-02-15", 30_000)
        store.insurancePremiumToFinance(id, Insurance.premiums(store.data.value.records.single { it.id == id }).single())
        store.addInsurancePremium(id, "2026-02-15", 33_000)
        // Antes: el movimiento se quedaba en 300 € y la ficha decía «En Finanzas».
        assertEquals(33_000L, store.data.value.movements.single().cents)
        rule.setContent { AllThisIosApp(store, Screen.RecordEdit(Insurance.KIND, id)) }
        scrollTo("prima-en-finanzas"); rule.onNodeWithTag("prima-en-finanzas").assertExists()
        // Si en Finanzas tiene otro importe (cambiado allí), la ficha lo dice y deja igualarlo.
        rule.runOnIdle { store.update { d -> d.copy(movements = d.movements.map { it.copy(cents = 100) }) } }
        rule.waitForIdle()
        scrollTo("prima-finanzas-actualizar"); rule.onNodeWithTag("prima-finanzas-actualizar").performClick()
        rule.waitForIdle()
        assertEquals(33_000L, store.data.value.movements.single().cents)
        assertEquals(1, store.data.value.movements.size)
    }

    // ── 7. Plan «He perdido el iPhone» y el bloqueo por nodo ──

    @Test fun elInicioNoAvisaDelPlanPorTenerLaFichaDeEmergenciaBloqueada() {
        val store = Store()
        store.saveRec(Rec("", "emergency", "Ana (hermana)", place = "600 111 222", status = "Contacto de emergencia"))
        store.saveLostPhoneInfo(LostPhoneInfo(carrier = "Movistar"))
        store.markLostPhonePlan()
        store.setNodeLocked(emergencyNode, true)
        assertEquals(LostPhonePlan.State.OK, LostPhonePlan.state(store.data.value, Store.now()))
        rule.setContent { AllThisIosApp(store, Screen.Home) }
        scrollTo("inicio-personalizar")
        // Antes: «Has cambiado datos desde que hiciste el PDF» (la huella se calculaba sin los contactos ocultos).
        assertTrue(rule.onAllNodesWithTag("inicio-plan-iphone").fetchSemanticsNodes().isEmpty())
        // Un cambio de verdad sí avisa, aunque la Ficha siga bloqueada.
        rule.runOnIdle { store.saveLostPhoneInfo(store.data.value.lostPhone.copy(bankPhone = "915 000 000")) }
        rule.waitForIdle()
        scrollTo("inicio-plan-iphone"); rule.onNodeWithTag("inicio-plan-iphone").assertTextContains("conviene rehacerlo", substring = true)
    }

    @Test fun elPlanDelIphonePideFaceIdSiDocumentosOLaFichaEstanProtegidos() {
        val store = Store()
        store.saveRec(Rec("", "emergency", "Ana", place = "600 111 222", status = "Contacto de emergencia"))
        store.saveLostPhoneInfo(LostPhoneInfo(imei = "490154203237518"))
        store.setNodeLocked("files.documents", true)
        store.setNodeLocked(emergencyNode, true)
        Biometrics.succeed = false
        rule.setContent { AllThisIosApp(store, Screen.LostPhone) }
        rule.waitForIdle()
        // Antes se abría sin pedir nada, con el IMEI, el banco y los contactos a la vista.
        rule.onNodeWithTag("nodo-bloqueado").assertExists()
        assertTrue(rule.onAllNodesWithTag("plan-imei").fetchSemanticsNodes().isEmpty())
        // Un solo Face ID abre los dos.
        Biometrics.succeed = true
        rule.onNodeWithTag("desbloquear-nodo").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("plan-imei").assertExists()
        assertTrue(NodeLock.unlocked.value.containsAll(listOf("files.documents", emergencyNode)))
        // Solo con la Ficha bloqueada también lo pide.
        Biometrics.succeed = false
        rule.runOnIdle { NodeLock.lockAll(); store.setNodeLocked("files.documents", false) }
        rule.waitForIdle()
        assertFalse(rule.onAllNodesWithTag("nodo-bloqueado").fetchSemanticsNodes().isEmpty())
    }

    // ── 8. «Enseñar» un PDF: páginas de unos 2000 px reales ──

    /** (No compilaba antes: [ShowMode.pageRequest] es nueva. La parte de iOS se comprueba solo al compilar para iPhone.) */
    @Test fun lasPaginasDeUnPdfNoSeMultiplicanPorLaEscalaDeLaPantalla() {
        val (w, h) = ShowMode.pageRequest(595.0, 842.0, 3.0)
        // En un iPhone ×3 la miniatura sale a w×3 por h×3 píxeles: unos 2000 de lado largo (antes, 6000: unos 100 MB por página).
        assertEquals(2000.0, h * 3.0, 0.5); assertEquals(595.0 * 2000.0 / 842.0, w * 3.0, 0.5)
        assertEquals(2000.0, ShowMode.pageRequest(595.0, 842.0, 1.0).second, 0.5)
        // Una página pequeña no se agranda más de 4 veces.
        assertEquals(400.0, ShowMode.pageRequest(100.0, 100.0, 2.0).first * 2.0, 0.5)
    }
}
