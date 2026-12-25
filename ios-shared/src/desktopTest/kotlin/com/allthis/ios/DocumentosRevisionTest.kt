package com.allthis.ios

import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performScrollToNode
import com.allthis.ios.data.AndroidImport
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.Clipboard
import com.allthis.ios.data.DataSearch
import com.allthis.ios.data.Device
import com.allthis.ios.data.DocItem
import com.allthis.ios.data.DocSource
import com.allthis.ios.data.Docs
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.FileKind
import com.allthis.ios.data.Format
import com.allthis.ios.data.InboxExtra
import com.allthis.ios.data.Links
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.OcrState
import com.allthis.ios.data.ReminderPlan
import com.allthis.ios.data.SearchHistory
import com.allthis.ios.data.Store
import com.allthis.ios.data.StoredFile
import com.allthis.ios.data.Vault
import com.allthis.ios.data.VaultKeys
import com.allthis.ios.data.VaultMeta
import com.allthis.ios.data.addDoc
import com.allthis.ios.data.captureInbox
import com.allthis.ios.data.captureInboxParts
import com.allthis.ios.data.deleteDoc
import com.allthis.ios.data.inboxToDocLink
import com.allthis.ios.data.saveLinkDoc
import com.allthis.ios.data.saveVaultDocs
import com.allthis.ios.data.setInboxArchived
import com.allthis.ios.data.setNodeLocked
import com.allthis.ios.ui.SearchMemory
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.plus
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Revisión de Documentos y archivos frente a Android (8-dic): documentos (categorías, enlaces, «Sin aviso», bandeja), bóveda que
 * conserva los datos del documento, copia de Android (documentos con archivo, enlaces, bóveda y bandeja), «Vaciar mi mente»,
 * grabadora y buscador. Los casos de caducidad y enlaces siguen a `DocumentsViewModels.kt` / `DocumentRepository` de Android.
 */
class DocumentosRevisionTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var dir: File

    @Before fun limpio() {
        dir = kotlin.io.path.createTempDirectory("allthis-ios-docrev").toFile()
        System.setProperty("allthis.ios.dir", dir.path)
        Vault.lock(); VaultKeys.key = null; VaultKeys.refuse = false
        Biometrics.available = "Face ID"; Biometrics.succeed = true
        FileIo.picked = emptyList(); FileIo.fake.clear()
        Device.written.clear(); Device.deleted.clear(); Device.created.clear(); Device.shared = null
        Device.micAllowed = true; Device.recordSeconds = 4.0; Device.transcript = "hola mundo"
        Links.opened = null; Clipboard.text = null; BackupFiles.sharedText = null
        NodeLock.lockAll()
        SearchMemory.clear()
    }

    private fun abierta(store: Store): Store { var err: String? = "sin respuesta"; Vault.unlock(store) { err = it }; assertNull(err); return store }

    // ───────────── Documentos ─────────────

    @Test fun categoriasDeAndroidSinPerderNinguna() {
        val android = listOf("CONTRACTS", "IDENTITY", "PAYROLL", "INVOICES", "TICKETS", "WARRANTIES", "INSURANCE", "HEALTH", "VEHICLE", "HOME", "WORK", "PHOTOS", "LINKS")
        val mapped = android.map(Docs::fromAndroid)
        assertTrue(mapped.none { it == "Otros" }, "ninguna categoría de Android acaba en «Otros»: $mapped")
        assertTrue(mapped.all { it in Docs.categories })
        assertEquals(android.size, mapped.toSet().size, "cada categoría de Android tiene la suya")
        assertEquals("Otros", Docs.fromAndroid("OTHER")); assertEquals("Otros", Docs.fromAndroid(null)); assertEquals("Otros", Docs.fromAndroid("RARA"))
        assertEquals("Otros", Docs.categories.last())
    }

    @Test fun enlacesComoAndroid() {
        // `saveLink` de Android: sin esquema se le pone https://; el botón solo se activa con un punto.
        assertEquals("https://ejemplo.es/a", Docs.normalizeUrl(" ejemplo.es/a "))
        assertEquals("http://ejemplo.es", Docs.normalizeUrl("http://ejemplo.es"))
        assertNull(Docs.normalizeUrl("sin punto"))
        assertNull(Docs.normalizeUrl("ftp://ejemplo.es"))
        assertNull(Docs.normalizeUrl("javascript://x.y"))
        assertEquals("ejemplo.es/receta", Docs.linkTitle("https://ejemplo.es/receta"))
        val store = Store()
        val id = store.saveLinkDoc("ejemplo.es/receta", "")!!
        val d = store.data.value.docs.single()
        assertEquals(listOf("ejemplo.es/receta", "https://ejemplo.es/receta", "Enlaces", DocSource.LINK, ""), listOf(d.title, d.url, d.category, d.source, d.path))
        assertTrue(Docs.isLink(d))
        // La misma dirección no se guarda dos veces.
        assertEquals(id, store.saveLinkDoc("https://EJEMPLO.es/receta", "otro"))
        assertEquals(1, store.data.value.docs.size)
        // Sale en el buscador y, al borrarlo, no se intenta borrar ningún archivo.
        assertEquals(id, DataSearch.search(store.data.value, "receta", requireAll = true).single().id)
        store.deleteDoc(id)
        assertTrue(Device.deleted.isEmpty())
        assertTrue(store.data.value.docs.isEmpty())
    }

    @Test fun caducidadSinAvisoYTextoComoAndroid() {
        val today = Format.today()
        fun day(n: Int) = today.plus(n, DateTimeUnit.DAY).toString()
        // `ExpiryPill` de Android.
        assertEquals("Caducado", Docs.expiryText(day(-1), today))
        assertEquals("Caduca hoy", Docs.expiryText(day(0), today))
        assertEquals("Caduca en 1 día", Docs.expiryText(day(1), today))
        assertEquals("Caduca en 60 días", Docs.expiryText(day(60), today))
        assertTrue(Docs.expiryText(day(61), today)!!.startsWith("Caduca el "))
        assertNull(Docs.expiryText(null, today))
        // «Caducan pronto»: 60 días o menos, o ya caducado.
        assertTrue(Docs.expiringSoon(DocItem("a", "x", "", "", expires = day(-3)), today))
        assertTrue(Docs.expiringSoon(DocItem("a", "x", "", "", expires = day(60)), today))
        assertFalse(Docs.expiringSoon(DocItem("a", "x", "", "", expires = day(61)), today))
        assertFalse(Docs.expiringSoon(DocItem("a", "x", "", ""), today))
        // «Sin aviso»: tiene caducidad pero no avisa.
        val store = Store()
        store.update { it.copy(remindersOn = true) }
        store.addDoc(DocItem("", "Garantía", "g.pdf", "Documentos/g.pdf", expires = day(40), remindDays = 30, noReminder = true))
        store.addDoc(DocItem("", "Seguro", "s.pdf", "Documentos/s.pdf", expires = day(40), remindDays = 30))
        val plan = ReminderPlan.plan(store.data.value, LocalDateTime(today, LocalTime(0, 1))).filter { it.id.startsWith("allthis.doc.") }
        assertEquals(listOf("Seguro"), plan.map { p -> store.data.value.docs.first { p.id.endsWith(it.id) }.title })
    }

    @Test fun losDatosAntiguosSeLeenIgual() {
        // Documento, elemento de la bóveda y datos de antes de la revisión (sin los campos nuevos).
        val json = Json { ignoreUnknownKeys = true }
        val doc = json.decodeFromString(DocItem.serializer(), """{"id":"d1","title":"DNI","fileName":"dni.pdf","path":"Documentos/dni.pdf","expires":"2030-01-01"}""")
        assertEquals(listOf("", false, false, 30), listOf(doc.url, doc.noReminder, doc.inInbox, doc.remindDays))
        assertNotNull(Docs.renewDay(doc))
        assertFalse(Docs.isLink(doc))
        val meta = json.decodeFromString(VaultMeta.serializer(), """{"kind":"archivo","title":"Pasaporte","fileName":"p.pdf","mime":"application/pdf","size":3}""")
        assertEquals(listOf("", emptyList<String>(), null, "", ""), listOf(meta.category, meta.tags, meta.expires, meta.ocr, meta.url))
        File(dir, Store.FILE).writeText("""{"docs":[{"id":"d1","title":"DNI","fileName":"dni.pdf","path":"Documentos/dni.pdf"}],"vault":[{"id":"v1","meta":"xx","path":"Boveda/v1.bin","at":5}],
            "records":[{"id":"r1","kind":"inbox","title":"Idea"}]}""")
        val d = Store().data.value
        assertEquals("DNI", d.docs.single().title)
        assertNull(d.vault.single().remindOn)
        assertTrue(d.searchHistory.isEmpty())
        assertTrue(InboxExtra.pending(d.records.single()))
    }

    // ───────────── Bóveda ─────────────

    @Test fun moverALaBovedaConservaTodoYAvisaSinDecirQue() = runBlocking {
        val store = Store()
        store.update { it.copy(remindersOn = true) }
        val today = Format.today()
        val expires = today.plus(40, DateTimeUnit.DAY).toString()
        val bytes = "%PDF pasaporte".encodeToByteArray()
        val r = Docs.import(store, bytes, "pasaporte.pdf", DocSource.FILE) as Docs.Imported.Added
        store.update { a -> a.copy(docs = a.docs.map { it.copy(title = "Pasaporte de Ana", category = "Identidad", tags = listOf("viaje"), reference = "PAA123",
            note = "En el cajón", expires = expires, remindDays = 15, ocr = "REINO DE ESPAÑA", ocrGap = "No se ha podido leer la página 2.", ocrState = OcrState.DONE) }) }
        abierta(store)
        assertNull(Vault.moveDoc(store, store.data.value.docs.single()))
        assertTrue(store.data.value.docs.isEmpty())
        val item = store.data.value.vault.single()
        val m = Vault.meta(item)!!
        assertEquals(listOf("Pasaporte de Ana", "Identidad", listOf("viaje"), "PAA123", "En el cajón", expires, 15, "REINO DE ESPAÑA"),
            listOf(m.title, m.category, m.tags, m.reference, m.note, m.expires, m.remindDays, m.ocr))
        // Aviso neutro el día de renovar; ni el título ni la fecha de caducidad quedan a la vista.
        assertEquals(today.plus(25, DateTimeUnit.DAY).toString(), item.remindOn)
        val saved = File(dir, Store.FILE).readText()
        assertFalse(saved.contains("Pasaporte de Ana") || saved.contains("PAA123") || saved.contains(expires))
        Vault.lock()
        val plan = ReminderPlan.plan(store.data.value, LocalDateTime(today, LocalTime(0, 1)))
        val v = plan.single { it.id.startsWith("allthis.vault.") }
        assertEquals("Renovar un documento de la bóveda", v.body)
        assertTrue(plan.none { it.title.contains("Pasaporte") || it.body.contains("Pasaporte") })
        // Y no sale en el buscador ni en la copia general.
        assertTrue(DataSearch.search(store.data.value, "pasaporte").isEmpty())
        assertFalse(store.exportJson().contains(item.meta))
        // Sacarlo a Documentos le devuelve todo (sin volver a leer el texto).
        abierta(store)
        val out = Vault.toDocuments(store, item.id)
        assertNotNull(out.docId, out.message)
        val back = store.data.value.docs.single()
        assertEquals(listOf("Pasaporte de Ana", "Identidad", listOf("viaje"), "PAA123", "En el cajón", expires, 15, "REINO DE ESPAÑA|No se ha podido leer la página 2.", OcrState.DONE),
            listOf(back.title, back.category, back.tags, back.reference, back.note, back.expires, back.remindDays, back.ocr + "|" + back.ocrGap, back.ocrState))
        assertTrue(store.data.value.vault.isEmpty())
    }

    /** Un escaneo que no se pudo leer vuelve de la bóveda diciéndolo, no como «sin leer». */
    @Test fun loQueNoSeLeyoVuelveDeLaBovedaDicho() = runBlocking {
        val store = Store(); val r = Docs.import(store, "%PDF escaneo".encodeToByteArray(), "escaneo.pdf", DocSource.FILE) as Docs.Imported.Added; val falta = "No se ha podido leer la página 1."
        store.update { a -> a.copy(docs = a.docs.map { it.copy(ocrState = OcrState.EMPTY, ocrGap = falta) }) }; abierta(store)
        assertNull(Vault.moveDoc(store, store.data.value.docs.single { it.id == r.doc.id })); assertNotNull(Vault.toDocuments(store, store.data.value.vault.single().id).docId)
        store.data.value.docs.single().let { assertEquals(OcrState.EMPTY to falta, it.ocrState to it.ocrGap) }
    }

    @Test fun enlaceALaBovedaYDeVuelta() = runBlocking {
        val store = abierta(Store())
        store.saveLinkDoc("https://banco.ejemplo/clave", "Acceso banco")
        assertNull(Vault.moveDoc(store, store.data.value.docs.single()))
        val m = Vault.meta(store.data.value.vault.single())!!
        assertEquals(listOf(VaultMeta.NOTE, "https://banco.ejemplo/clave"), listOf(m.kind, m.url))
        assertTrue(DataSearch.search(store.data.value, "banco").isEmpty())
        // Editar la nota no pierde el enlace.
        Vault.saveNote(store, store.data.value.vault.single().id, "Acceso banco", "otra nota")
        val out = Vault.toDocuments(store, store.data.value.vault.single().id)
        assertNotNull(out.docId)
        val d = store.data.value.docs.single()
        assertTrue(Docs.isLink(d)); assertEquals("https://banco.ejemplo/clave", d.url); assertEquals("Acceso banco", d.title)
    }

    @Test fun copiaDeLaBovedaLlevaLosDatosDelDocumento() {
        val store = abierta(Store())
        Vault.addFile(store, byteArrayOf(1, 2, 3), "dni.jpg", info = { it.copy(title = "DNI", category = "Identidad", expires = "2031-05-01") })
        val bytes = Vault.exportBytes(store, "contraseña larga", iterations = 1000)
        Vault.lock(); VaultKeys.key = null
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-docrev2").toFile().path)
        val other = abierta(Store())
        Vault.importBytes(other, bytes, "contraseña larga")
        val item = other.data.value.vault.single()
        val m = Vault.meta(item)!!
        assertEquals(listOf("DNI", "Identidad", "2031-05-01"), listOf(m.title, m.category, m.expires))
        assertEquals("2031-04-01", item.remindOn)
    }

    // ───────────── Copia de Android ─────────────

    private fun js(v: Any?): JsonElement = when (v) { null -> JsonNull; is JsonElement -> v; is Number -> JsonPrimitive(v); is String -> JsonPrimitive(v); is Boolean -> JsonPrimitive(v); else -> error("$v") }
    private fun obj(vararg p: Pair<String, Any?>) = JsonObject(p.associate { it.first to js(it.second) })
    private fun table(name: String, cols: List<String>, vararg rows: List<Any?>) =
        obj("name" to name, "columns" to JsonArray(cols.map(::js)), "rows" to JsonArray(rows.map { JsonArray(it.map(::js)) }))
    private fun zipOf(entries: List<Pair<String, ByteArray>>): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z -> for ((n, b) in entries) { z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } }
        return bos.toByteArray()
    }

    private val contrato = "%PDF contrato alquiler".encodeToByteArray()
    private val secreto = "%PDF informe medico".encodeToByteArray()

    private fun copiaAndroid(): ByteArray {
        val dec20 = 1_797_724_800_000L + 36_000_000L // 2026-12-20 a las 10:00 UTC, para no depender de la zona.
        val tables = JsonArray(listOf(
            table("documents", listOf("id", "title", "description", "category", "tags", "kind", "fileId", "linkUrl", "ocrText", "ocrState", "expiresAt", "remindDaysBefore",
                "inInbox", "favorite", "vault", "isDemo", "createdAt", "updatedAt"),
                listOf(1, "Contrato piso", "firmado en notaría", "CONTRACTS", "casa,alquiler", "SCAN", 7, null, "CONTRATO DE ARRENDAMIENTO", "DONE", dec20, null, 1, 1, 0, 0, 10, 20),
                listOf(2, "Receta", "", "LINKS", "", "LINK", null, "https://ejemplo.es/receta", "", "NONE", null, null, 0, 0, 0, 0, 11, 11),
                listOf(3, obj("sec" to "Informe médico"), obj("sec" to "Alergias"), "HEALTH", "", "FILE", 8, null, obj("sec" to "PENICILINA"), "DONE", dec20, 30, 0, 0, 1, 0, 12, 12),
                listOf(4, "Ejemplo", "", "OTHER", "", "FILE", null, null, "", "NONE", null, null, 0, 0, 0, 1, 13, 13)),
            table("stored_files", listOf("id", "sha256", "relativePath", "mimeType", "sizeBytes", "originalName", "createdAt"),
                listOf(7, "x", "store/ab/contrato.pdf", "application/pdf", contrato.size, "contrato.pdf", 10),
                listOf(8, "y", "vault/abcd.bin", "application/pdf", secreto.size, obj("sec" to "informe.pdf"), 12)),
            table("inbox_items", listOf("id", "text", "kind", "status", "organizedType", "organizedId", "isDemo", "createdAt", "updatedAt"),
                listOf(1, "comprar pan", "TEXT", "PENDING", null, null, 0, 1, 1),
                listOf(2, "idea archivada", "VOICE", "ARCHIVED", null, null, 0, 2, 2),
                listOf(3, "llamar al banco", "TEXT", "ORGANIZED", "TASK", 9, 0, 3, dec20)),
        ))
        return zipOf(listOf("files/store/ab/contrato.pdf" to contrato, "files/vault/abcd.bin" to secreto,
            "data.json" to obj("tables" to tables).toString().encodeToByteArray(), "manifest.json" to obj("format" to 2, "appVersion" to "0.9.22").toString().encodeToByteArray()))
    }

    @Test fun copiaDeAndroidTraeDocumentosEnlacesYBandejaSinSacarLaBoveda() {
        val r = AndroidImport.readZip(copiaAndroid()) { "android/$it" }
        val d = r.data
        // Documento con archivo: con todo lo de Android y enlazado a su ficha.
        val c = d.docs.single { it.id == "a-documents-1" }
        assertEquals(listOf("Contrato piso", "Contratos", listOf("casa", "alquiler"), true, "firmado en notaría", "CONTRATO DE ARRENDAMIENTO", OcrState.DONE, true, DocSource.SCAN),
            listOf(c.title, c.category, c.tags, c.favorite, c.note, c.ocr, c.ocrState, c.inInbox, c.source))
        assertEquals("2026-12-20", c.expires)
        assertTrue(c.noReminder, "remindDaysBefore vacío con caducidad = «Sin aviso»")
        assertEquals(Docs.sha256(contrato), c.sha256)
        assertEquals("a-documents-1", c.recId)
        assertEquals(if (c.mime == "application/pdf") com.allthis.ios.data.OcrGap.ANDROID else "", c.ocrGap)
        assertContentEquals(contrato, r.files.single { it.first == c.path }.second)
        // Enlace.
        val l = d.docs.single { it.id == "a-documents-2" }
        assertTrue(Docs.isLink(l)); assertEquals("https://ejemplo.es/receta", l.url); assertEquals("Enlaces", l.category)
        // La bóveda de Android no va ni a fichas, ni a Documentos, ni a archivos (ni su archivo en claro).
        assertTrue(d.records.none { it.title.contains("Informe") || it.note.contains("Alergias") })
        assertTrue(d.docs.none { it.title.contains("Informe") })
        assertTrue(d.files.none { it.name.contains("informe") || it.name.contains("Informe") })
        assertTrue(r.files.none { it.second.contentEquals(secreto) })
        assertTrue(DataSearch.search(d, "informe").isEmpty() && DataSearch.search(d, "penicilina").isEmpty())
        val v = r.vaultDocs.single(); assertEquals(com.allthis.ios.data.OcrGap.ANDROID, v.meta.ocrGap); assertEquals("", l.ocrGap)
        assertEquals(listOf("Informe médico", "Salud", "Alergias", "PENICILINA", "informe.pdf"), listOf(v.meta.title, v.meta.category, v.meta.note, v.meta.ocr, v.meta.fileName))
        // Los datos de ejemplo no se traen.
        assertTrue(d.docs.none { it.title == "Ejemplo" } && d.records.none { it.title == "Ejemplo" })
        // Bandeja: también lo archivado y lo organizado, con su marca de voz.
        val inbox = d.records.filter { it.kind == "inbox" }.associateBy { it.title }
        assertEquals(setOf("comprar pan", "idea archivada", "llamar al banco"), inbox.keys)
        assertTrue(InboxExtra.pending(inbox.getValue("comprar pan")))
        assertTrue(InboxExtra.archived(inbox.getValue("idea archivada")))
        assertEquals(InboxExtra.VOICE, inbox.getValue("idea archivada").extra[InboxExtra.VIA])
        assertTrue(inbox.getValue("llamar al banco").done)
        assertTrue(inbox.getValue("llamar al banco").note.contains("Tarea"))
    }

    @Test fun importarLaCopiaDeAndroidDosVecesYGuardarLaBovedaCifrada() {
        val store = Store()
        val r = AndroidImport.readZip(copiaAndroid()) { "android/$it" }
        val msg = store.importAndroid(r)
        assertTrue(msg.contains("bóveda"), msg)
        val docs = store.data.value.docs
        assertEquals(setOf("a-documents-1", "a-documents-2"), docs.map { it.id }.toSet())
        // La ficha antigua sigue (no se borra nada) pero no se repite en Documentos.
        assertTrue(store.data.value.records.any { it.id == "a-documents-1" })
        // Borrar el documento no borra el archivo que también está en «Escanear a PDF».
        val path = docs.first { it.id == "a-documents-1" }.path
        store.deleteDoc("a-documents-1")
        assertFalse(path in Device.deleted)
        // Otra vez la misma copia: nada nuevo (el documento borrado vuelve, porque lo trae la copia).
        val again = store.importAndroid(AndroidImport.readZip(copiaAndroid()) { "android/$it" })
        assertEquals(2, store.data.value.docs.size, again)
        // Sin la bóveda abierta no se guarda; abierta, se cifra con la clave del iPhone y no se repite.
        assertEquals("Abre primero la bóveda.", AndroidImport.saveVaultDocs(store, r.vaultDocs))
        abierta(store)
        assertTrue(AndroidImport.saveVaultDocs(store, r.vaultDocs).contains("1 documento"))
        val item = store.data.value.vault.single()
        assertEquals("Informe médico", Vault.meta(item)?.title)
        assertContentEquals(secreto, Vault.fileBytes(item))
        assertNotNull(item.remindOn)
        assertTrue(AndroidImport.saveVaultDocs(store, r.vaultDocs).contains("ya estaban"))
        assertEquals(1, store.data.value.vault.size)
        assertFalse(File(dir, Store.FILE).readText().contains("Informe médico"))
    }

    // ───────────── Bandeja «Vaciar mi mente» ─────────────

    @Test fun separarEnAsuntosArchivarYEnlaceADocumentos() {
        val store = Store()
        // `CaptureSplitter` de Android: líneas, viñetas y punto y coma.
        assertEquals(listOf("comprar pan", "llamar al dentista", "idea"), InboxExtra.parts("- comprar pan\n• llamar al dentista; idea\n\n", true))
        assertEquals(listOf("a\nb"), InboxExtra.parts("a\nb", false))
        val ids = store.captureInboxParts("comprar pan\nllamar al dentista", split = true, voice = true)
        assertEquals(2, ids.size)
        assertTrue(store.data.value.records.all { it.extra[InboxExtra.VIA] == InboxExtra.VOICE })
        store.setInboxArchived(ids[0], true)
        assertTrue(InboxExtra.archived(store.data.value.records.first { it.id == ids[0] }))
        assertFalse(InboxExtra.pending(store.data.value.records.first { it.id == ids[0] }))
        store.setInboxArchived(ids[0], false)
        assertTrue(InboxExtra.pending(store.data.value.records.first { it.id == ids[0] }))
        val link = store.captureInbox("Receta ficticia https://ejemplo.es/receta")
        assertEquals("Enlace guardado en Documentos.", store.inboxToDocLink(link, "Receta ficticia https://ejemplo.es/receta"))
        val d = store.data.value.docs.single()
        assertEquals(listOf("Receta ficticia", "https://ejemplo.es/receta", "Enlaces"), listOf(d.title, d.url, d.category))
        assertTrue(store.data.value.records.first { it.id == link }.done)
        val sin = store.captureInbox("sin enlace")
        assertEquals("No hay ningún enlace (http:// o www.) en este apunte.", store.inboxToDocLink(sin, "x"))
    }

    @Test fun bandejaEnPantallaSeparaYArchiva() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Records("mind.inbox")) }
        rule.onNodeWithTag("bandeja-texto").performTextInput("comprar pan\nllamar al banco\nidea viaje")
        rule.waitForIdle()
        rule.onNodeWithTag("bandeja-cuantos").assertTextContains("Se guardarán 3 asuntos")
        rule.onNodeWithTag("bandeja-apuntar").performClick()
        rule.waitForIdle()
        assertEquals(3, store.data.value.records.count { it.kind == "inbox" })
        rule.onNodeWithTag("bandeja-mensaje").assertTextContains("3 asuntos", substring = true)
        // Sin separar: uno solo.
        rule.onNode(androidx.compose.ui.test.isToggleable() and androidx.compose.ui.test.hasAnyAncestor(hasTestTag("bandeja-separar"))).performClick()
        rule.onNodeWithTag("bandeja-texto").performTextInput("uno\ndos")
        rule.waitForIdle()
        rule.onNodeWithTag("bandeja-cuantos").assertTextContains("Se guardará 1 asunto")
        rule.onNodeWithTag("bandeja-apuntar").performClick()
        rule.waitForIdle()
        assertEquals(4, store.data.value.records.count { it.kind == "inbox" })
        assertEquals("uno", store.data.value.records.first { it.title == "uno" }.title)
        assertEquals("dos", store.data.value.records.first { it.title == "uno" }.note)
    }

    @Test fun archivarDesdeLaFichaYArchivosRecibidos() {
        val store = Store()
        val id = store.captureInbox("Revisar la factura ficticia")
        store.addDoc(DocItem("", "Factura recibida", "f.pdf", "Documentos/f.pdf", category = "Facturas", inInbox = true))
        rule.setContent { AllThisIosApp(store, Screen.RecordEdit("inbox", id)) }
        rule.onNodeWithTag("bandeja-archivar").performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue(InboxExtra.archived(store.data.value.records.single { it.id == id }))
        rule.onNodeWithTag("bandeja-restaurar").performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue(InboxExtra.pending(store.data.value.records.single { it.id == id }))
    }

    @Test fun archivosRecibidosEnLaBandeja() {
        val store = Store()
        store.addDoc(DocItem("", "Factura recibida", "f.pdf", "Documentos/f.pdf", category = "Facturas", inInbox = true))
        rule.setContent { AllThisIosApp(store, Screen.Records("mind.inbox")) }
        rule.onNodeWithTag("bandeja-archivos").assertExists()
        rule.onNodeWithTag("bandeja-archivo-listo").performClick()
        rule.waitForIdle()
        assertFalse(store.data.value.docs.single().inInbox)
        rule.onNodeWithTag("bandeja-archivos").assertDoesNotExist()
    }

    // ───────────── Pantalla de Documentos ─────────────

    @Test fun guardarYAbrirUnEnlaceDesdeDocumentos() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Documents()) }
        rule.onNodeWithTag("doc-enlace").performClick()
        rule.onNodeWithTag("enlace-direccion").performTextInput("ejemplo.es/manual")
        rule.onNodeWithTag("enlace-nombre").performTextInput("Manual lavadora")
        rule.onNodeWithTag("enlace-guardar").performClick()
        rule.waitForIdle()
        val d = store.data.value.docs.single()
        assertEquals(listOf("Manual lavadora", "https://ejemplo.es/manual"), listOf(d.title, d.url))
        // Se abre su ficha; el enlace solo se abre tras confirmarlo.
        rule.onNodeWithTag("doc-url").assertTextContains("https://ejemplo.es/manual")
        rule.onNodeWithTag("abrir-enlace").performClick()
        assertNull(Links.opened)
        rule.onNodeWithTag("confirmar-abrir-enlace").performClick()
        assertEquals("https://ejemplo.es/manual", Links.opened)
        rule.onNodeWithTag("compartir-documento").performClick()
        assertEquals("Manual lavadora\nhttps://ejemplo.es/manual", BackupFiles.sharedText)
        rule.onNodeWithTag("estado-ocr").assertDoesNotExist()
    }

    @Test fun sinAvisoYCopiarElTextoEnLaFicha() {
        val store = Store()
        val today = Format.today()
        val id = store.addDoc(DocItem("", "Seguro hogar", "s.pdf", "Documentos/s.pdf", expires = today.plus(90, DateTimeUnit.DAY).toString(),
            ocr = "PÓLIZA 123", ocrState = OcrState.DONE, inInbox = true))
        rule.setContent { AllThisIosApp(store, Screen.Documents(id)) }
        rule.onNodeWithTag("doc-caducidad").assertTextContains("Caduca el ", substring = true)
        rule.onNodeWithText("Sin aviso").performScrollTo().performClick()
        rule.onNodeWithTag("guardar-documento").performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.docs.single().noReminder)
        assertNull(Docs.renewDay(store.data.value.docs.single()))
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("copiar-texto"))
        rule.onNodeWithTag("copiar-texto").performClick()
        assertEquals("PÓLIZA 123", Clipboard.text)
        // En la bandeja: «Listo» lo saca.
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("doc-listo"))
        rule.onNodeWithTag("doc-listo").performClick()
        rule.waitForIdle()
        assertFalse(store.data.value.docs.single().inInbox)
    }

    // ───────────── Grabadora ─────────────

    @Test fun grabadoraCopiaCompartirYVolverATranscribir() {
        val store = Store()
        store.addFile(StoredFile("", FileKind.VOICE, "Nota", "Grabaciones/n.m4a", 1, seconds = 3.0, text = "primera"))
        rule.setContent { AllThisIosApp(store, Screen.Recorder) }
        rule.onNodeWithTag("num-notas-voz").assertTextContains("Tus notas de voz (1)")
        rule.onNodeWithTag("copiar-transcripcion").performClick()
        assertEquals("primera", Clipboard.text)
        rule.onNodeWithTag("compartir-transcripcion").performClick()
        assertEquals("primera", BackupFiles.sharedText)
        rule.onNodeWithTag("retranscribir").performClick()
        rule.waitForIdle()
        assertEquals("hola mundo", store.data.value.files.single().text)
    }

    // ───────────── Buscador ─────────────

    @Test fun historialDeBusquedas() {
        assertEquals(listOf("bb", "aa"), SearchHistory.add(listOf("aa"), "bb"))
        assertEquals(listOf("aa"), SearchHistory.add(listOf("aa"), "x"), "una letra no se guarda")
        assertEquals(listOf("AA"), SearchHistory.add(listOf("aa"), "AA"), "sin repetir")
        assertEquals(10, (1..15).fold(emptyList<String>()) { l, i -> SearchHistory.add(l, "busqueda $i") }.size)
        val store = Store()
        store.saveNote(null, "Árbol genealógico", "Abuela María")
        rule.setContent { AllThisIosApp(store, Screen.Search) }
        rule.onNodeWithTag("buscar-todo").performTextInput("arbol")
        rule.waitForIdle()
        rule.onAllNodesWithTag("resultado").onFirst().performClick()
        rule.waitForIdle()
        assertEquals(listOf("arbol"), store.data.value.searchHistory)
        rule.onNodeWithContentDescription("Volver").performClick()
        rule.waitForIdle()
        rule.runOnIdle { SearchMemory.query = "" }
        rule.waitForIdle()
        rule.onNodeWithTag("busquedas-recientes").assertExists()
        rule.onNodeWithTag("reciente").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("num-resultados").assertExists()
        rule.runOnIdle { SearchMemory.query = "" }
        rule.waitForIdle()
        rule.onNodeWithTag("borrar-historial").performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.searchHistory.isEmpty())
    }

    @Test fun seccionesProtegidasSeAvisanYSeAbrenDesdeElBuscador() {
        val store = Store()
        store.saveNote(null, "Nota privada", "texto")
        store.setNodeLocked("mind.notes", true)
        rule.setContent { AllThisIosApp(store, Screen.Search) }
        rule.onNodeWithTag("buscar-todo").performTextInput("privada")
        rule.waitForIdle()
        rule.onNodeWithTag("sin-resultados").assertExists()
        rule.onNodeWithTag("buscar-protegidas").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("num-resultados").assertExists()
        rule.onNodeWithTag("buscar-protegidas").assertDoesNotExist()
    }
}
