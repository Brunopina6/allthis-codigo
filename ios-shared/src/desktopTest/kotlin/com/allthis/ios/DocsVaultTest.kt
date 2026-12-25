package com.allthis.ios

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.assertTextContains
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.DataSearch
import com.allthis.ios.data.Device
import com.allthis.ios.data.DocItem
import com.allthis.ios.data.Docs
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.Format
import com.allthis.ios.data.IptvOcr
import com.allthis.ios.data.M3u
import com.allthis.ios.data.Notifier
import com.allthis.ios.data.Ocr
import com.allthis.ios.data.OcrState
import com.allthis.ios.data.Rec
import com.allthis.ios.data.ReminderPlan
import com.allthis.ios.data.Store
import com.allthis.ios.data.Translator
import com.allthis.ios.data.Vault
import com.allthis.ios.data.VaultCrypto
import com.allthis.ios.data.VaultKeys
import com.allthis.ios.data.VaultMeta
import com.allthis.ios.data.addDoc
import com.allthis.ios.ui.SearchMemory
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.plus
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Documentos, OCR, bóveda cifrada y búsqueda universal (en el ordenador, Vision, el Llavero y Face ID se simulan). */
class DocsVaultTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var dir: File

    @Before fun limpio() {
        dir = kotlin.io.path.createTempDirectory("allthis-ios-docs").toFile()
        System.setProperty("allthis.ios.dir", dir.path)
        Vault.lock(); VaultKeys.key = null; VaultKeys.refuse = false
        Biometrics.available = "Face ID"; Biometrics.succeed = true
        FileIo.picked = emptyList(); FileIo.fake.clear(); FileIo.previewed = null; FileIo.previewedBytes = null; FileIo.sharedBytes = null
        Ocr.answer = null; Ocr.calls.clear()
        Device.written.clear(); Device.deleted.clear(); Device.created.clear(); Device.photo = null; Device.scanPages = 2; Device.shared = null
        SearchMemory.clear()
    }

    private fun tempFile(name: String, bytes: ByteArray): String = File(dir, "elegido-" + System.nanoTime()).apply { mkdirs() }.let { File(it, name) }.apply { writeBytes(bytes) }.path

    private fun abierta(store: Store): Store { var err: String? = "sin respuesta"; Vault.unlock(store) { err = it }; assertNull(err); return store }

    // ───────────── Cifrado de la bóveda ─────────────

    @Test fun cifradoIdaYVuelta() {
        val key = ByteArray(32) { it.toByte() }
        val plain = "Número de cuenta ES00 1234".encodeToByteArray()
        val blob = VaultCrypto.seal(key, plain, "meta:x")
        assertFalse(blob.decodeToString().contains("cuenta"))
        assertContentEquals(plain, VaultCrypto.open(key, blob, "meta:x"))
        // Dos cifrados del mismo texto no se parecen (nonce aleatorio).
        assertFalse(blob.contentEquals(VaultCrypto.seal(key, plain, "meta:x")))
    }

    @Test fun claveIncorrectaODatosAlteradosNoAbren() {
        val key = ByteArray(32) { 7 }
        val blob = VaultCrypto.seal(key, "secreto".encodeToByteArray(), "file:a")
        assertNull(VaultCrypto.open(ByteArray(32) { 8 }, blob, "file:a"), "otra clave")
        assertNull(VaultCrypto.open(key, blob, "file:b"), "otro elemento (aad)")
        for (i in listOf(0, 5, 20, blob.size - 1)) {
            val bad = blob.copyOf().also { it[i] = (it[i].toInt() xor 1).toByte() }
            assertNull(VaultCrypto.open(key, bad, "file:a"), "byte $i cambiado")
        }
        assertNull(VaultCrypto.open(key, blob.copyOf(10), "file:a"), "recortado")
    }

    @Test fun bovedaCreaLaClaveEnElLlaveroYCifraNotasYArchivos() {
        val store = abierta(Store())
        assertNotNull(VaultKeys.key)
        assertTrue(Vault.isSetUp(store.data.value))
        val id = Vault.saveNote(store, null, "PIN de la tarjeta", "4321")
        val fileId = Vault.addFile(store, "contenido del pasaporte".encodeToByteArray(), "Pasaporte.pdf")!!
        val d = store.data.value
        assertEquals("PIN de la tarjeta", Vault.meta(d.vault.first { it.id == id })?.title)
        val item = d.vault.first { it.id == fileId }
        assertEquals("contenido del pasaporte", Vault.fileBytes(item)?.decodeToString())
        // En disco y en los datos solo hay cifrado.
        assertFalse(Device.written.getValue(item.path!!).decodeToString().contains("pasaporte"))
        val saved = File(dir, Store.FILE).readText()
        // Textos completos: el cifrado va en base64 y puede contener «PIN» o «4321» por azar.
        assertFalse(saved.contains("PIN de la tarjeta") || saved.contains("\"4321\"") || saved.contains("Pasaporte.pdf") || saved.contains("contenido del pasaporte"))
        // La copia general (y Google Drive) no lleva la bóveda.
        val export = store.exportJson()
        assertFalse(export.contains(item.meta) || export.contains(d.vaultCheck))
        // Archivo cambiado en disco: no se descifra.
        Device.written[item.path!!] = Device.written.getValue(item.path!!).copyOf().also { it[20] = (it[20].toInt() xor 1).toByte() }
        assertNull(Vault.fileBytes(item))
        // Cerrada, no se puede leer nada.
        Vault.lock()
        assertNull(Vault.meta(d.vault.first { it.id == id }))
    }

    @Test fun sinFaceIdNoSeAbre() {
        val store = Store()
        Biometrics.succeed = false
        var err: String? = null
        Vault.unlock(store) { err = it }
        assertNotNull(err)
        assertFalse(Vault.unlocked.value)
        Biometrics.available = null; Biometrics.succeed = true
        Vault.unlock(store) { err = it }
        assertTrue(err!!.contains("código"))
        assertFalse(Vault.unlocked.value)
    }

    @Test fun clavePerdidaLoDiceYNoBorraNada() {
        val store = abierta(Store())
        Vault.saveNote(store, null, "Nota secreta", "x")
        Vault.lock()
        VaultKeys.key = null // app borrada y reinstalada / iPhone nuevo
        var err: String? = null
        Vault.unlock(store) { err = it }
        assertTrue(Vault.isKeyProblem(err), err)
        assertFalse(Vault.unlocked.value)
        assertEquals(1, store.data.value.vault.size)
        // Seguir con una clave nueva: lo antiguo se conserva, pero no se puede abrir.
        Vault.startOver(store)
        abierta(store)
        assertEquals(1, store.data.value.vault.size)
        assertNull(Vault.meta(store.data.value.vault.single()))
    }

    @Test fun copiaDeLaBovedaConContrasena() {
        val store = abierta(Store())
        Vault.saveNote(store, null, "Wifi de casa", "clave1234")
        Vault.addFile(store, byteArrayOf(1, 2, 3, 4), "foto.jpg")
        val bytes = Vault.exportBytes(store, "contraseña larga", iterations = 1000)
        assertFalse(bytes.decodeToString().contains("Wifi"))
        // Otro iPhone: otra carpeta y otro Llavero.
        Vault.lock(); VaultKeys.key = null
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-otro").toFile().path)
        val other = abierta(Store())
        assertTrue(Vault.importBytes(other, bytes, "otra contraseña").contains("Contraseña incorrecta"))
        assertTrue(other.data.value.vault.isEmpty())
        assertTrue(Vault.importBytes(other, bytes, "contraseña larga").startsWith("Recuperado: 2"))
        val metas = other.data.value.vault.associateWith { Vault.meta(it) }
        assertEquals(setOf("Wifi de casa", "foto"), metas.values.map { it?.title }.toSet())
        val file = metas.entries.first { it.value?.kind == VaultMeta.FILE }.key
        assertContentEquals(byteArrayOf(1, 2, 3, 4), Vault.fileBytes(file))
        // Recuperarla otra vez no duplica nada.
        assertTrue(Vault.importBytes(other, bytes, "contraseña larga").contains("nada nuevo"))
        assertEquals(2, other.data.value.vault.size)
    }

    // ───────────── Documentos ─────────────

    @Test fun nombresSaneados() {
        assertEquals("pass wd.pdf", Docs.safeName("../../etc/pass:wd.pdf"))
        assertEquals("env", Docs.safeName(".env"))
        assertEquals("documento", Docs.safeName("  /  "))
        val long = Docs.safeName("a".repeat(200) + ".PDF")
        assertEquals(80, long.length); assertTrue(long.endsWith(".pdf"))
        assertEquals("Contrato luz 2024", Docs.titleFrom("Contrato_luz-2024.pdf"))
    }

    @Test fun importarNoDuplicaPorHuella() = runBlocking {
        val store = Store()
        val bytes = "%PDF-1.4 factura".encodeToByteArray()
        val first = Docs.import(store, bytes, "Factura luz.pdf", "archivo")
        assertIs<Docs.Imported.Added>(first)
        assertEquals(Docs.sha256(bytes), first.doc.sha256)
        assertEquals(64, first.doc.sha256.length)
        assertTrue(first.doc.path.startsWith("Documentos/") && first.doc.path.endsWith("-Factura luz.pdf"))
        assertEquals("application/pdf", first.doc.mime)
        // El mismo contenido con otro nombre: no se guarda otra vez.
        val again = Docs.import(store, bytes.copyOf(), "copia.pdf", "archivo")
        assertIs<Docs.Imported.Duplicate>(again)
        assertEquals(first.doc.id, again.existing.id)
        assertEquals(1, store.data.value.docs.size)
        assertEquals(1, Device.written.size)
        assertIs<Docs.Imported.Failed>(Docs.import(store, ByteArray(0), "vacio.txt", "archivo"))
        assertIs<Docs.Imported.Failed>(Docs.import(store, null, "x.txt", "archivo"))
        // SHA-256 de referencia.
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", Docs.sha256("abc".encodeToByteArray()))
    }

    @Test fun caducidadAvisaParaRenovarYNoDuplicaLaFicha() {
        val store = Store()
        store.update { it.copy(remindersOn = true) }
        val today = Format.today()
        val expires = today.plus(40, DateTimeUnit.DAY).toString()
        val recId = store.saveRec(Rec("", "document", "DNI", endDate = expires))
        store.addDoc(DocItem("", "DNI", "dni.pdf", "Documentos/dni.pdf", expires = expires, remindDays = 30, recId = recId))
        store.addDoc(DocItem("", "Seguro", "seguro.pdf", "Documentos/seguro.pdf", expires = today.plus(100, DateTimeUnit.DAY).toString(), remindDays = 15))
        val plan = ReminderPlan.plan(store.data.value, LocalDateTime(today, LocalTime(0, 1)))
        val docs = plan.filter { it.id.startsWith("allthis.doc.") }
        assertEquals(2, docs.size)
        assertEquals(today.plus(10, DateTimeUnit.DAY), docs.first { it.body.contains("DNI") }.at.date)
        assertEquals(today.plus(85, DateTimeUnit.DAY), docs.first { it.body.contains("Seguro") }.at.date)
        // La ficha antigua que ya tiene archivo no avisa otra vez.
        assertTrue(plan.none { it.id == "allthis.rec.$recId" })
        // Nada de la bóveda en los avisos.
        abierta(store); Vault.saveNote(store, null, "Renovar pasaporte secreto", "")
        assertTrue(ReminderPlan.plan(store.data.value, LocalDateTime(today, LocalTime(0, 1))).none { it.body.contains("secreto") || it.title.contains("secreto") })
    }

    @Test fun importarDesdeArchivosLeeElTextoYAbreLaFicha() {
        val path = tempFile("Factura luz julio.pdf", "%PDF factura endesa".encodeToByteArray())
        FileIo.picked = listOf(path)
        Ocr.answer = { "FACTURA  ENDESA\n\n\nTotal: 54,20 €" }
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Documents()) }
        rule.onNodeWithTag("doc-archivos").performClick()
        rule.waitUntil(5000) { store.data.value.docs.isNotEmpty() }
        rule.waitForIdle()
        val d = store.data.value.docs.single()
        assertEquals("Factura luz julio", d.title)
        assertEquals(OcrState.DONE, d.ocrState)
        assertEquals("FACTURA ENDESA\n\nTotal: 54,20 €", d.ocr)
        assertEquals(listOf(path), Device.deleted) // solo la copia temporal; el original de Archivos no se toca
        assertTrue(File(path).exists())
        // Se abre la ficha para poner categoría y caducidad.
        rule.onNodeWithTag("doc-nombre").assertExists()
        rule.onNodeWithText("Seguros").performClick()
        rule.onNodeWithTag("doc-etiquetas").performTextInput("luz, casa")
        rule.onNodeWithTag("guardar-documento").performClick()
        rule.waitForIdle()
        assertEquals("Seguros", store.data.value.docs.single().category)
        assertEquals(listOf("luz", "casa"), store.data.value.docs.single().tags)
        rule.onNodeWithTag("ver-documento").performClick()
        assertEquals(d.path, FileIo.previewed)
        rule.onNodeWithTag("compartir-documento").performClick()
        assertEquals(d.path, Device.shared)
    }

    @Test fun elMismoArchivoDosVecesAvisa() {
        val bytes = "foto del dni".encodeToByteArray()
        FileIo.picked = listOf(tempFile("dni.jpg", bytes), tempFile("dni (1).jpg", bytes))
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Documents()) }
        rule.onNodeWithTag("doc-archivos").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTag("mensaje-documentos").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(1, store.data.value.docs.size)
        rule.onNodeWithText("ya estaba guardado", substring = true).assertExists()
    }

    @Test fun fichasAntiguasSeVenYSePuedenCompletarConArchivo() {
        val store = Store()
        val recId = store.saveRec(Rec("", "document", "Pasaporte", status = "Identidad", place = "PAA123", endDate = "2030-01-01"))
        FileIo.picked = listOf(tempFile("pasaporte.pdf", "%PDF pasaporte".encodeToByteArray()))
        rule.setContent { AllThisIosApp(store, Screen.Documents()) }
        rule.onNodeWithTag("ficha-documento").assertExists()
        rule.onNodeWithTag("adjuntar-$recId").performClick()
        rule.waitUntil(5000) { store.data.value.docs.isNotEmpty() }
        val d = store.data.value.docs.single()
        assertEquals("Pasaporte", d.title); assertEquals("Identidad", d.category); assertEquals("PAA123", d.reference); assertEquals("2030-01-01", d.expires)
        assertEquals(recId, d.recId)
        // La ficha antigua sigue guardada (no se borra nada).
        assertEquals(1, store.data.value.records.count { it.id == recId })
    }

    @Test fun escanearYFotoVanADocumentos() {
        Device.photo = "/tmp/foto-limpia.jpg"
        FileIo.fake["/tmp/foto-limpia.jpg"] = byteArrayOf(9, 9, 9)
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Documents()) }
        rule.onNodeWithTag("doc-foto").performClick()
        rule.waitUntil(5000) { store.data.value.docs.size == 1 }
        assertEquals("foto", store.data.value.docs.single().source)
        rule.onNodeWithContentDescription("Volver").performClick()
        rule.waitForIdle()
        // El escáner simulado no escribe el PDF: se fija aquí lo que «escanea».
        rule.onNodeWithTag("doc-escanear").performClick()
        rule.waitForIdle()
        val tmp = Device.created.single()
        assertTrue(tmp.startsWith("tmp/escaneo-"))
    }

    @Test fun moverABovedaQuitaLaCopiaSinCifrar() = runBlocking {
        val store = Store()
        val r = Docs.import(store, "nómina secreta".encodeToByteArray(), "nomina.pdf", "archivo") as Docs.Imported.Added
        abierta(store)
        assertNull(Vault.moveDoc(store, r.doc))
        assertTrue(store.data.value.docs.isEmpty())
        assertTrue(r.doc.path in Device.deleted)
        val item = store.data.value.vault.single()
        assertEquals("nomina", Vault.meta(item)?.title)
        assertEquals("nómina secreta", Vault.fileBytes(item)?.decodeToString())
    }

    // ───────────── Búsqueda universal ─────────────

    private fun datosParaBuscar(): Store {
        val store = Store()
        store.addMovement(180000, true, "Nómina", "", "2025-07-31")
        store.addMovement(180000, true, "Nómina", "", "2025-06-30")
        store.addMovement(4500, false, "Comida", "Cena cumpleaños", "2025-07-12")
        store.saveNote(null, "Árbol genealógico", "Abuela María")
        store.addTask("Llamar al fontanero", "2025-08-15")
        store.addShopping("Detergente", "2")
        store.addQr("https://wifi.casa", "leído")
        store.addDoc(DocItem("", "Factura luz", "factura.pdf", "Documentos/f.pdf", category = "Facturas", ocr = "ENDESA ENERGÍA S.A.U. Importe total 54,20 € periodo de facturación"))
        return store
    }

    @Test fun buscaSinTildesNiMayusculas() {
        val d = datosParaBuscar().data.value
        assertEquals("Árbol genealógico", DataSearch.search(d, "ARBOL", requireAll = true).single().title)
        assertEquals("Árbol genealógico", DataSearch.search(d, "maría", requireAll = true).single().title)
    }

    @Test fun buscaPorMesesYFechas() {
        val d = datosParaBuscar().data.value
        val julio = DataSearch.search(d, "nómina julio", requireAll = true)
        assertEquals(1, julio.size)
        assertTrue(julio.single().detail.contains("31 jul") || julio.single().detail.contains("2025"), julio.single().detail)
        assertEquals("Finanzas", julio.single().section)
        assertEquals(listOf("Llamar al fontanero"), DataSearch.search(d, "15/8", requireAll = true).map { it.title })
        assertEquals(listOf("Llamar al fontanero"), DataSearch.search(d, "2025-08-15", requireAll = true).map { it.title })
        assertEquals(2, DataSearch.search(d, "julio 2025", requireAll = true).size)
    }

    @Test fun buscaAproximadoYEnElTextoOcr() {
        val d = datosParaBuscar().data.value
        assertEquals(listOf("Llamar al fontanero"), DataSearch.search(d, "fontanro", requireAll = true).map { it.title })
        assertEquals(listOf("Detergente"), DataSearch.search(d, "detergent", requireAll = true).map { it.title })
        // Palabras cortas no se aproximan (evita ruido).
        assertTrue(DataSearch.search(d, "sol", requireAll = true).none { it.title == "Factura luz" })
        val ocr = DataSearch.search(d, "endesa", requireAll = true).single()
        assertEquals("Documentos", ocr.section)
        assertTrue(ocr.detail.contains("ENDESA"), ocr.detail)
        // Filtro por sección.
        assertTrue(DataSearch.search(d, "endesa", group = "Notas", requireAll = true).isEmpty())
        assertEquals(1, DataSearch.search(d, "wifi", group = "QR", requireAll = true).size)
        assertEquals(1, DataSearch.distance("fontanero", "fontanro", 2))
        assertEquals(3, DataSearch.distance("casa", "perro", 2))
    }

    @Test fun laBovedaNoSaleEnLaBusqueda() {
        val store = datosParaBuscar()
        abierta(store)
        Vault.saveNote(store, null, "Contraseña del banco", "secreto 1234")
        Vault.addFile(store, "x".encodeToByteArray(), "secreto.pdf")
        val d = store.data.value
        assertTrue(DataSearch.search(d, "secreto", requireAll = true).isEmpty())
        assertTrue(DataSearch.search(d, "banco").isEmpty())
        assertTrue(DataSearch.search(d, "contraseña").isEmpty())
    }

    @Test fun buscadorDelInicioAbreElResultado() {
        val store = datosParaBuscar()
        rule.setContent { AllThisIosApp(store) }
        rule.onNodeWithContentDescription("Buscar en todo").performClick()
        rule.onNodeWithTag("buscar-todo").performTextInput("endesa")
        rule.waitForIdle()
        rule.onNodeWithTag("num-resultados").assertTextContains("1 resultado")
        rule.onAllNodesWithTag("resultado").onFirst().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("doc-nombre").assertExists()
        // Al volver, la búsqueda sigue ahí.
        rule.onNodeWithContentDescription("Volver").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("num-resultados").assertExists()
        rule.onNodeWithText("Notas").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("sin-resultados").assertExists()
    }

    // ───────────── Pantallas: bóveda, traductor e IPTV ─────────────

    @Test fun pantallaDeLaBovedaSeCierraAlIrASegundoPlano() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Vault) }
        rule.onNodeWithTag("boveda-cerrada").assertExists()
        rule.onNodeWithText("Crear la bóveda").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("boveda-nota").performClick()
        rule.onNodeWithTag("boveda-titulo").performTextInput("Clave alarma")
        rule.onNodeWithTag("boveda-texto").performTextInput("9876")
        rule.onNodeWithTag("guardar-boveda").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Clave alarma").assertExists()
        assertFalse(File(dir, Store.FILE).readText().contains("alarma"))
        rule.runOnIdle { Biometrics.background!!.invoke() }
        rule.waitForIdle()
        rule.onNodeWithTag("boveda-cerrada").assertExists()
        rule.onNodeWithText("Clave alarma").assertDoesNotExist()
        assertFalse(Vault.unlocked.value)
    }

    @Test fun traducirElTextoDeUnaFoto() {
        Device.photo = "/tmp/cartel.jpg"
        Ocr.answer = { "Salida  de\nemergencia" }
        Translator.detected = "es"
        Ocr.gap = { com.allthis.ios.data.OcrGap(3, listOf(2)) }
        rule.setContent { AllThisIosApp(Store(), Screen.Translate) }
        rule.onNodeWithTag("traducir-foto").performClick()
        rule.waitForIdle()
        Ocr.gap = null; rule.onNodeWithText("No se ha podido leer la página 2.", substring = true).assertExists()
        rule.onNodeWithTag("texto-traducir").assertTextContains("Salida de\nemergencia", substring = true)
        assertTrue("/tmp/cartel.jpg" in Device.deleted)
        rule.onNodeWithTag("traducir").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("traduccion").assertTextContains("[en] Salida de\nemergencia")
    }

    @Test fun listaIptvDesdeUnaFotoSeRevisaAntesDeGuardar() {
        Device.photo = "/tmp/lista.png"
        Ocr.answer = { "#EXTM3U\n#EXTlNF:-1 group-title=\"Noticias\",Canal 24\nhtp: //tv.ejemplo.es/ live/\ncanal24.m3u8" }
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Iptv) }
        rule.onNodeWithTag("iptv-foto").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("iptv-ocr-aviso").assertExists()
        assertTrue(store.data.value.playlists.isEmpty()) // nada se guarda sin revisar
        rule.onNodeWithTag("revisar").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("vista-previa").assertExists()
        rule.onNodeWithTag("guardar-lista").performClick()
        rule.waitForIdle()
        val c = store.data.value.playlists.single().channels.single()
        assertEquals("Canal 24", c.name); assertEquals("Noticias", c.group); assertEquals("http://tv.ejemplo.es/live/canal24.m3u8", c.url)
    }

    @Test fun arreglosDeOcrParaListasIptv() {
        val fixed = IptvOcr.fix("www.ejemplo.com/a.m3u8\nhttps;//x.es/ b\n  Canal sin enlace  \nHTTP://y.es/1.ts")
        assertEquals(listOf("http://www.ejemplo.com/a.m3u8", "https://x.es/b", "Canal sin enlace", "http://y.es/1.ts"), fixed.lines())
        assertEquals(3, M3u.parse(fixed).channels.size)
    }
}
