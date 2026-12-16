package com.allthis.ios

import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.allthis.ios.data.AndroidImport
import com.allthis.ios.data.AndroidImportException
import com.allthis.ios.data.AppData
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.BackupPassword
import com.allthis.ios.data.BackupReminder
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.Device
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.IPhoneBackup
import com.allthis.ios.data.Note
import com.allthis.ios.data.OpenedBackup
import com.allthis.ios.data.ReminderPlan
import com.allthis.ios.data.SecureBytes
import com.allthis.ios.data.SecureStreamWriter
import com.allthis.ios.data.Store
import com.allthis.ios.data.StoredFile
import com.allthis.ios.data.purgeTrashed
import com.allthis.ios.data.restoreTrashed
import kotlinx.datetime.LocalDateTime
import kotlinx.serialization.descriptors.PolymorphicKind
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.SerialKind
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.util.zip.ZipInputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Revisión de copias y seguridad (8-dic): ida y vuelta de TODO [AppData], copias antiguas, nada se borra al restaurar, contraseña,
 * formato cifrado (comprobado con las clases de Java, como hace Android), recordatorio y pantalla.
 */
class CopiasSeguridadTest {
    @get:Rule val rule = createComposeRule()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val pw = "una clave larga 2026"
    private val now = 1_797_724_800_000L

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-copias").toFile().path)
        FileIo.fake.clear(); Device.written.clear(); FileIo.sharedBytes = null
        BackupFiles.bytesToPick = null; BackupFiles.lastShared = null
    }

    // ── Relleno de cada campo de AppData con un valor que no es el de fábrica (por su descriptor de serialización) ──

    private fun gen(desc: SerialDescriptor, seed: Int, name: String): JsonElement = when (desc.kind) {
        PrimitiveKind.STRING -> JsonPrimitive("v$seed-$name")
        PrimitiveKind.INT, PrimitiveKind.SHORT, PrimitiveKind.BYTE -> JsonPrimitive(3 + seed)
        PrimitiveKind.LONG -> JsonPrimitive(1_790_000_000_000L + seed)
        PrimitiveKind.DOUBLE, PrimitiveKind.FLOAT -> JsonPrimitive(12.5 + seed)
        PrimitiveKind.BOOLEAN -> JsonPrimitive(seed % 2 == 0)
        PrimitiveKind.CHAR -> JsonPrimitive("x")
        SerialKind.ENUM -> JsonPrimitive(desc.getElementName((1 + seed) % desc.elementsCount))
        StructureKind.LIST -> JsonArray(listOf(gen(desc.getElementDescriptor(0), seed, name)))
        StructureKind.MAP -> JsonObject(mapOf("k$seed-$name" to gen(desc.getElementDescriptor(1), seed, name)))
        StructureKind.CLASS, StructureKind.OBJECT -> JsonObject((0 until desc.elementsCount).associate { i ->
            desc.getElementName(i) to gen(desc.getElementDescriptor(i), seed, desc.getElementName(i))
        })
        is PolymorphicKind, SerialKind.CONTEXTUAL -> error("Tipo no previsto en AppData (${desc.serialName}): añádelo a esta prueba")
    }

    /** AppData con TODOS sus campos distintos de los de fábrica (y las listas, con un elemento con todos sus campos rellenos). */
    private fun everything(): AppData {
        val desc = AppData.serializer().descriptor
        val def = json.encodeToJsonElement(AppData.serializer(), AppData()).jsonObject
        val obj = JsonObject((0 until desc.elementsCount).associate { i ->
            val n = desc.getElementName(i)
            var v = gen(desc.getElementDescriptor(i), 0, n)
            if (v == def[n]) v = gen(desc.getElementDescriptor(i), 1, n)
            n to v
        })
        val d = json.decodeFromJsonElement(AppData.serializer(), obj)
        // Si un campo no se pudo rellenar distinto del de fábrica, la prueba no comprobaría nada de él.
        val back = json.encodeToJsonElement(AppData.serializer(), d).jsonObject
        val same = (0 until desc.elementsCount).map { desc.getElementName(it) }.filter { back[it] == def[it] }
        assertTrue(same.isEmpty(), "Campos que siguen como de fábrica: $same")
        return d
    }

    /**
     * Lo que se espera tras restaurar en un iPhone vacío: todo, menos la bóveda (tiene su propia copia), la versión del formato y lo
     * que es de este iPhone (desbloqueos no completados y última apertura de la bóveda, 9-dic; «Copy Launch URL» de LiveContainer, 10-dic).
     */
    private fun expected(d: AppData) = d.copy(vault = emptyList(), vaultCheck = "", version = AppData().version, failedUnlocks = 0, lastVaultOpenAt = 0, lcLaunchUrl = "",
        // Inicio y ajustes (10-dic): el widget (marcador de una carpeta de este iPhone) y el estado del segundo plano.
        widget = com.allthis.ios.data.WidgetSettings(), bgRefresh = com.allthis.ios.data.BgRefreshState(), permGuide = 0, featuresOff = emptyList(),
        // Versiones de AllThis (15-dic): cuándo se buscó y qué se encontró es de este iPhone.
        updateCheckedAt = 0, updateFound = null, updateSkipped = "",
        // Herramientas (revisión 10-dic): el modelo de IA depende de la memoria de cada iPhone; va en la copia pero no se aplica.
        aiModelId = "")

    private fun fakeFiles(d: AppData): Map<String, ByteArray> =
        IPhoneBackup.filePaths(d).associateWith { p -> "contenido de $p".encodeToByteArray() }.also { FileIo.fake.putAll(it) }

    @Test fun cadaCampoDeAppDataVuelveIgualConLaCopiaCifrada() {
        val full = everything()
        val bytes = fakeFiles(full)
        assertTrue(bytes.isNotEmpty())
        val enc = IPhoneBackup.encrypt(full, pw, now, FileIo::readBytes, iterations = 1000)
        assertEquals(bytes.size, enc.built.files)
        // iPhone nuevo: ni los datos ni los archivos están.
        FileIo.fake.clear()
        val opened = AndroidImport.open(enc.bytes, pw) as OpenedBackup.IPhone
        assertEquals(now, opened.createdAt)
        val fresh = Store("nuevo.json")
        val msg = fresh.restoreIPhone(opened.json, opened.files)
        assertTrue(msg.startsWith("Importado"), msg)
        assertEquals(expected(full), fresh.data.value)
        // Los archivos se han guardado con su contenido.
        bytes.forEach { (p, b) -> assertContentEquals(b, Device.written[p], p) }
        // Y siguen ahí al volver a abrir la app.
        assertEquals(expected(full), Store("nuevo.json").data.value)
    }

    @Test fun cadaCampoDeAppDataVuelveIgualConElJsonSinCifrar() {
        val full = everything()
        fakeFiles(full) // mismo iPhone: los archivos siguen en su sitio
        val store = Store("a.json").apply { update { full } }
        val fresh = Store("b.json")
        fresh.importJson(store.exportJson())
        assertEquals(expected(full), fresh.data.value)
        // La bóveda nunca va en la copia general.
        assertFalse(store.exportJson().contains(full.vault.single().meta))
        // Restaurar dos veces no duplica ni cambia nada.
        assertEquals("La copia no tenía nada nuevo: ya estaba todo.", fresh.importJson(store.exportJson()))
        assertEquals(expected(full), fresh.data.value)
    }

    @Test fun sinSusArchivosNoSeAnotanReferenciasRotas() {
        val full = everything()
        val fresh = Store("c.json")
        fresh.importJson(Store("a.json").apply { update { full } }.exportJson())
        val d = fresh.data.value
        assertTrue(d.files.isEmpty() && d.finderDownloads.isEmpty() && d.avatarPath.isEmpty())
        assertTrue(d.docs.all { it.path.isEmpty() || FileIo.exists(it.path) })
        assertEquals("", d.events.single().photo)
        assertEquals(full.notes, d.notes)
    }

    @Test fun copiasAntiguasSeSiguenRestaurando() {
        // JSON de la primera versión (sin casi nada de lo de hoy).
        val old = """{"version":1,"themeKey":"terracotta","notes":[{"id":"n1","title":"Vieja","body":"","createdAt":1,"updatedAt":1}],
            "movements":[{"id":"m","cents":100,"income":false,"category":"Comida","date":"2026-12-01","createdAt":0}],"campoQueYaNoExiste":3}"""
        val s = Store()
        assertTrue(s.importJson(old).startsWith("Importado: 2 elementos nuevos"))
        assertEquals("terracotta", s.data.value.themeKey)
        assertEquals(7, s.data.value.backupRemindDays)
        assertEquals(0, s.data.value.backupLastAt)
        // Copia de Drive de antes (JSON cifrado, sin archivos) también.
        val drive = SecureStreamWriter.encrypt(old.encodeToByteArray(), pw, SecureBytes::next, iterations = 1000)
        val o = AndroidImport.open(drive, pw) as OpenedBackup.IPhone
        assertTrue(o.files.isEmpty())
        val t = Store("t.json")
        t.restoreIPhone(o.json, o.files)
        assertEquals(listOf("Vieja"), t.data.value.notes.map { it.title })
    }

    @Test fun restaurarNoBorraNiPisaYSePuedeDeshacer() {
        val mine = Store().apply { saveNote(null, "Mía", ""); setTheme("blue"); setReminderHour(7) }
        assertFalse(mine.canUndoRestore())
        val other = AppData(themeKey = "neon", reminderHour = 20, dailyMinute = 30, notes = listOf(Note("x", "De la copia", "", createdAt = 1, updatedAt = 1)),
            finderSeen = mapOf("a/b" to "v2"), summaryOff = listOf("tiempo"),
            finderSaved = listOf(com.allthis.ios.data.FinderSavedSearch("player", "player", filter = com.allthis.ios.data.FinderFilter(kinds = listOf("Android")))))
        val before = mine.data.value
        val msg = mine.restoreIPhone(json.encodeToString(AppData.serializer(), other))
        assertTrue(msg.contains("No se ha borrado nada"), msg)
        val d = mine.data.value
        assertEquals(setOf("Mía", "De la copia"), d.notes.map { it.title }.toSet())
        // Lo cambiado aquí gana; lo que seguía de fábrica se toma de la copia.
        assertEquals("blue", d.themeKey); assertEquals(7, d.reminderHour)
        assertEquals(30, d.dailyMinute); assertEquals(mapOf("a/b" to "v2"), d.finderSeen); assertEquals(listOf("tiempo"), d.summaryOff)
        assertEquals(listOf("Android"), d.finderSaved.single().filter.kinds) // 9-dic: búsquedas guardadas de File Finder
        // Deshacer vuelve exactamente a lo de antes.
        assertTrue(mine.canUndoRestore())
        assertEquals("Restauración deshecha: has vuelto a los datos de antes.", mine.undoRestore())
        assertEquals(before, mine.data.value)
        assertFalse(mine.canUndoRestore())
    }

    @Test fun nuncaSobrescribeUnArchivoQueYaEsta() {
        FileIo.fake["voz/a.m4a"] = "el mío".encodeToByteArray()
        val s = Store()
        val copia = AppData(files = listOf(StoredFile("f", "voz", "Nota", "voz/a.m4a", 1)))
        s.restoreIPhone(json.encodeToString(AppData.serializer(), copia), mapOf("voz/a.m4a" to "otro".encodeToByteArray(), "../fuera" to byteArrayOf(1)))
        assertNull(Device.written["voz/a.m4a"])
        assertNull(Device.written["../fuera"])
        assertEquals(1, s.data.value.files.size)
    }

    @Test fun formatoCifradoCompatibleYComprobado() {
        val d = AppData(notes = listOf(Note("n", "Secreta", "texto", createdAt = 1, updatedAt = 1)), files = listOf(StoredFile("f", "voz", "Nota", "voz/a.m4a", 1)))
        FileIo.fake["voz/a.m4a"] = ByteArray(200_000) { (it * 31).toByte() }
        // Con las 600 000 iteraciones de verdad (como Android).
        val enc = IPhoneBackup.encrypt(d, pw, now, FileIo::readBytes)
        assertEquals("AllThis-iPhone-", enc.name.take(15)); assertTrue(enc.name.endsWith(".allthis"))
        assertEquals("ALLTHIS1", enc.bytes.copyOfRange(0, 8).decodeToString())
        assertEquals(600_000, ByteBuffer.wrap(enc.bytes, 10, 4).int)
        assertFalse(String(enc.bytes, Charsets.ISO_8859_1).contains("Secreta"))
        // Java (javax.crypto, como Android) lo descifra y dentro hay un ZIP normal.
        val zip = javaDecrypt(enc.bytes, pw)
        val names = mutableListOf<String>()
        ZipInputStream(ByteArrayInputStream(zip)).use { z -> while (true) { val e = z.nextEntry ?: break; names += e.name; if (e.name == "files/voz/a.m4a") assertContentEquals(FileIo.fake["voz/a.m4a"], z.readBytes()) } }
        assertEquals(listOf(IPhoneBackup.DATA, "files/voz/a.m4a", IPhoneBackup.MANIFEST), names)
        // Contraseña equivocada: no abre.
        assertFailsWith<AndroidImportException> { AndroidImport.open(enc.bytes, "otra clave larga 99") }
    }

    @Test fun copiaManipuladaNoSeRestaura() {
        val d = AppData(notes = listOf(Note("n", "Nota", "", createdAt = 1, updatedAt = 1)))
        val built = IPhoneBackup.build(d, now, FileIo::readBytes)
        // Cambiar un byte de los datos (el ZIP no va comprimido): el SHA-256 del índice no cuadra.
        val i = String(built.zip, Charsets.ISO_8859_1).indexOf("Nota")
        val bad = built.zip.copyOf().also { it[i] = 'X'.code.toByte() }
        assertFailsWith<AndroidImportException> { IPhoneBackup.read(bad) }
        assertEquals("Nota", (IPhoneBackup.read(built.zip).json.let { json.decodeFromString(AppData.serializer(), it) }).notes.single().title)
        // Y cifrada: un byte cambiado rompe la etiqueta GCM.
        val enc = SecureStreamWriter.encrypt(built.zip, pw, SecureBytes::next, iterations = 1000)
        enc[enc.size - 3] = (enc[enc.size - 3].toInt() xor 1).toByte()
        assertFailsWith<AndroidImportException> { AndroidImport.open(enc, pw) }
    }

    @Test fun archivosQueNoCabenSeDicen() {
        val d = AppData(files = listOf(StoredFile("1", "voz", "A", "a", 1), StoredFile("2", "voz", "B", "b", 1), StoredFile("3", "voz", "C", "falta", 1)))
        FileIo.fake["a"] = ByteArray(600); FileIo.fake["b"] = ByteArray(600)
        val e = IPhoneBackup.encrypt(d, pw, now, FileIo::readBytes, iterations = 1000, maxFilesBytes = 1000)
        assertEquals(1, e.built.files); assertEquals(1, e.built.tooBig); assertEquals(1, e.built.missing)
        assertTrue(e.message.contains("1 archivo no cabe") && e.message.contains("1 archivo ya no estaba"), e.message)
        assertEquals(2, (AndroidImport.open(e.bytes, pw) as OpenedBackup.IPhone).skipped)
    }

    @Test fun contrasenaComoLaDeAndroid() {
        assertEquals("Usa al menos 10 caracteres.", BackupPassword.problem("corta"))
        assertEquals("Es demasiado repetitiva.", BackupPassword.problem("aaaaaaaaaaaa"))
        assertEquals("Es demasiado común.", BackupPassword.problem("Password12"))
        assertEquals("Las contraseñas no coinciden.", BackupPassword.problem(pw, pw + "x"))
        assertNull(BackupPassword.problem(pw, pw))
        assertFailsWith<IllegalArgumentException> { IPhoneBackup.encrypt(AppData(), "corta", now, FileIo::readBytes) }
    }

    @Test fun recordatorioDeCopia() {
        val day = 24L * 3600 * 1000
        val empty = AppData()
        assertFalse(BackupReminder.due(empty, now)) // sin datos no molesta
        val d = AppData(notes = listOf(Note("n", "x", "", createdAt = 1, updatedAt = 1)))
        assertTrue(BackupReminder.due(d, now)) // nunca se ha hecho
        assertFalse(BackupReminder.due(d.copy(backupLastAt = now - 6 * day), now))
        assertTrue(BackupReminder.due(d.copy(backupLastAt = now - 7 * day), now))
        assertFalse(BackupReminder.due(d.copy(backupLastAt = now - 70 * day, backupRemindDays = 0), now))
        assertEquals("Todavía no has hecho ninguna copia en este iPhone.", BackupReminder.status(d, now))
        assertTrue(BackupReminder.status(d.copy(backupLastAt = now - 3 * day), now).endsWith("(hace 3 días)."))
        // Notificación: solo con los avisos activados y tras la primera copia; el día que toca, a la hora de los avisos.
        val at = LocalDateTime(2026, 12, 20, 12, 0)
        val last = com.allthis.ios.data.Time.millis(LocalDateTime(2026, 12, 15, 10, 0))
        assertNull(BackupReminder.planned(d.copy(backupLastAt = last), at))
        val p = assertNotNull(BackupReminder.planned(d.copy(backupLastAt = last, remindersOn = true, reminderHour = 9), at))
        assertEquals(LocalDateTime(2026, 12, 22, 9, 0), p.at)
        assertTrue(ReminderPlan.plan(d.copy(backupLastAt = last, remindersOn = true, reminderHour = 9), at).any { it.id == "allthis.backup" })
        // Si ya pasó, mañana.
        assertEquals(LocalDateTime(2026, 12, 21, 9, 0), BackupReminder.planned(d.copy(backupLastAt = last - 30 * day, remindersOn = true, reminderHour = 9), at)!!.at)
    }

    @Test fun exportarCifradaEImportarDesdeAjustes() {
        val store = Store().apply { saveNote(null, "Para la copia", "") }
        rule.setContent { AllThisIosApp(store, Screen.Settings) }
        fun scrollTo(tag: String) = rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag(tag))
        // Contraseña corta: no se exporta.
        scrollTo("copia-clave"); rule.onNodeWithTag("copia-clave").performTextInput("corta")
        scrollTo("exportar"); rule.onNodeWithTag("exportar").performClick()
        rule.waitForIdle()
        assertNull(FileIo.sharedBytes)
        scrollTo("copia-clave"); rule.onNodeWithTag("copia-clave").performTextInput(" pero ahora larga")
        scrollTo("copia-clave2"); rule.onNodeWithTag("copia-clave2").performTextInput("corta pero ahora larga")
        scrollTo("exportar"); rule.onNodeWithTag("exportar").performClick()
        rule.waitUntil(60_000) { FileIo.sharedBytes != null }
        val (name, bytes) = FileIo.sharedBytes!!
        assertTrue(name.endsWith(".allthis"))
        assertEquals("ALLTHIS1", bytes.copyOfRange(0, 8).decodeToString())
        rule.waitUntil(5_000) { store.data.value.backupLastAt > 0 }

        // Otro iPhone: importar con la contraseña y confirmar.
        val other = Store("otro.json")
        BackupFiles.bytesToPick = bytes
        rule.setContent { AllThisIosApp(other, Screen.Settings) }
        scrollTo("importar"); rule.onNodeWithTag("importar").performClick()
        scrollTo("importar-clave"); rule.onNodeWithTag("importar-clave").performTextInput("corta pero ahora larga")
        scrollTo("importar-abrir"); rule.onNodeWithTag("importar-abrir").performClick()
        rule.waitUntil(60_000) { rule.onAllNodesWithTag("importar-confirmar").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(other.data.value.notes.isEmpty()) // nada cambia hasta confirmar
        scrollTo("importar-confirmar"); rule.onNodeWithTag("importar-confirmar").performClick()
        rule.waitForIdle()
        assertEquals(listOf("Para la copia"), other.data.value.notes.map { it.title })
        // Y se puede deshacer (con confirmación).
        scrollTo("deshacer-restauracion"); rule.onNodeWithTag("deshacer-restauracion").performClick()
        scrollTo("deshacer-si"); rule.onNodeWithTag("deshacer-si").performClick()
        rule.waitForIdle()
        assertTrue(other.data.value.notes.isEmpty())
    }

    @Test fun conSeccionesProtegidasExportarPideFaceId() {
        val store = Store().apply { saveNote(null, "Privada", ""); update { it.copy(lockedNodes = listOf("finance.main")) } }
        val asked = Biometrics.asked
        Biometrics.succeed = false
        try {
            rule.setContent { AllThisIosApp(store, Screen.Settings) }
            fun exportPlain() {
                rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("exportar-json"))
                rule.onNodeWithTag("exportar-json").performClick()
                rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("exportar-json-si"))
                rule.onNodeWithTag("exportar-json-si").performClick()
                rule.waitForIdle()
            }
            exportPlain()
            assertNull(BackupFiles.lastShared)
            assertEquals(asked + 1, Biometrics.asked)
            Biometrics.succeed = true
            exportPlain()
            assertTrue(BackupFiles.lastShared!!.second.contains("Privada"))
        } finally { Biometrics.succeed = true }
    }

    // ── Revisión del 9-dic: papelera, recientes y datos de este iPhone en la copia ──

    /** Cuenta atrás «Boda» con foto y aparcamiento con foto, los dos borrados (en «Eliminados recientemente»). */
    private fun conFotosEnLaPapelera(): Store {
        val s = Store("papelera.json")
        s.saveEvent(null, "Boda", "2027-05-01")
        s.update { d -> d.copy(events = d.events.map { it.copy(photo = "Fotos/boda.jpg") }) }
        val parking = s.saveRec(com.allthis.ios.data.Rec("", "parking", "Coche", extra = mapOf("photo" to "photos/parking-1.jpg")))
        FileIo.fake["Fotos/boda.jpg"] = "foto boda".encodeToByteArray()
        FileIo.fake["photos/parking-1.jpg"] = "foto aparcamiento".encodeToByteArray()
        s.deleteEvent(s.data.value.events.single().id)
        s.deleteRec(parking)
        assertEquals(2, s.data.value.trash.size)
        return s
    }

    @Test fun lasFotosDeLoBorradoVanEnLaCopiaYVuelvenAlRecuperar() {
        val s = conFotosEnLaPapelera()
        assertEquals(setOf("Fotos/boda.jpg", "photos/parking-1.jpg"), IPhoneBackup.filePaths(s.data.value).toSet())
        val enc = IPhoneBackup.encrypt(s.data.value, pw, now, FileIo::readBytes, iterations = 1000)
        assertEquals(2, enc.built.files); assertEquals(0, enc.built.missing)
        // iPhone nuevo: restaurar trae la papelera y sus fotos.
        FileIo.fake.clear()
        val opened = AndroidImport.open(enc.bytes, pw) as OpenedBackup.IPhone
        val fresh = Store("nuevo-papelera.json")
        val msg = fresh.restoreIPhone(opened.json, opened.files)
        assertContentEquals("foto boda".encodeToByteArray(), Device.written["Fotos/boda.jpg"])
        assertContentEquals("foto aparcamiento".encodeToByteArray(), Device.written["photos/parking-1.jpg"])
        assertTrue(msg.contains("2 elementos borrados en «Eliminados recientemente»"), msg)
        fresh.data.value.trash.forEach { assertTrue(fresh.restoreTrashed(it.id)) }
        assertEquals("Fotos/boda.jpg", fresh.data.value.events.single().photo)
        assertEquals("photos/parking-1.jpg", fresh.data.value.records.single().extra["photo"])
    }

    @Test fun sinLaFotoLaPapeleraNoTraeReferenciasRotas() {
        val s = conFotosEnLaPapelera()
        // Solo el JSON (sin archivos) en un iPhone donde las fotos no están.
        val text = s.exportJson()
        FileIo.fake.clear()
        val fresh = Store("sin-fotos.json")
        fresh.importJson(text)
        assertEquals(2, fresh.data.value.trash.size)
        fresh.data.value.trash.forEach { assertTrue(fresh.restoreTrashed(it.id)) }
        assertEquals("", fresh.data.value.events.single().photo)
        assertNull(fresh.data.value.records.single().extra["photo"])
    }

    @Test fun borrarDefinitivamenteUnAparcamientoQuitaSuFoto() {
        val s = conFotosEnLaPapelera()
        Device.deleted.clear()
        val parking = s.data.value.trash.first { it.kind == com.allthis.ios.data.TrashKind.REC }
        s.purgeTrashed(parking.id)
        assertEquals(listOf("photos/parking-1.jpg"), Device.deleted.toList())
    }

    @Test fun loDeEsteIPhoneNoSeRestauraYLaPapeleraNoCuentaComoNuevo() {
        val other = AppData(
            failedUnlocks = 4, lastVaultOpenAt = 1_790_000_000_000L,
            recent = (1..8).map { com.allthis.ios.data.RecentRef("nota", "n$it", it.toLong()) },
            trash = (1..5).map { com.allthis.ios.data.TrashedItem("t$it", "nota", "{}", "Notas", "Borrada $it", it.toLong()) },
            notes = listOf(Note("x", "De la copia", "", createdAt = 1, updatedAt = 1)),
        )
        val s = Store("este.json")
        val msg = s.restoreIPhone(json.encodeToString(AppData.serializer(), other))
        val d = s.data.value
        assertEquals(0, d.failedUnlocks); assertEquals(0, d.lastVaultOpenAt)
        assertEquals(5, d.trash.size); assertEquals(8, d.recent.size)
        assertTrue(msg.startsWith("Importado: 1 elemento nuevo."), msg)
        assertTrue(msg.contains("5 elementos borrados en «Eliminados recientemente»"), msg)
        // Restaurar otra vez: nada nuevo. Y los recientes de los dos iPhone se quedan en 8 como mucho.
        assertEquals("La copia no tenía nada nuevo: ya estaba todo.", s.restoreIPhone(json.encodeToString(AppData.serializer(), other)))
        s.restoreIPhone(json.encodeToString(AppData.serializer(), AppData(recent = listOf(com.allthis.ios.data.RecentRef("nota", "nueva", 99)))))
        assertEquals(com.allthis.ios.data.Recent.MAX, s.data.value.recent.size)
        assertEquals("nueva", s.data.value.recent.maxBy { it.ms }.id)
        // Deshacer la restauración no toca lo de este iPhone.
        s.update { it.copy(failedUnlocks = 2) }
        s.undoRestore()
        assertEquals(2, s.data.value.failedUnlocks)
    }

    /** Descifrado con las clases de Java, exactamente como `SecureStream.decrypt` de Android. */
    private fun javaDecrypt(bytes: ByteArray, password: String): ByteArray {
        val input = ByteArrayInputStream(bytes)
        val header = input.readNBytes(38)
        val b = ByteBuffer.wrap(header, 10, 28)
        val iterations = b.int
        val salt = ByteArray(16).also { b.get(it) }; val prefix = ByteArray(8).also { b.get(it) }
        val key = SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(password.toCharArray(), salt, iterations, 256)).encoded, "AES")
        val out = java.io.ByteArrayOutputStream()
        var counter = 0
        while (true) {
            val flag = input.read()
            val len = ByteBuffer.wrap(input.readNBytes(4)).int
            val ct = input.readNBytes(len)
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, ByteBuffer.allocate(12).put(prefix).putInt(counter).array()))
            c.updateAAD(ByteBuffer.allocate(43).put(header).putInt(counter).put(flag.toByte()).array())
            out.write(c.doFinal(ct)); counter++
            if (flag == 1) break
        }
        return out.toByteArray()
    }
}
