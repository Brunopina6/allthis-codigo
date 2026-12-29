package com.allthis.ios

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import com.allthis.ios.data.AppData
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.AppTriggers
import com.allthis.ios.data.AudioProbe
import com.allthis.ios.data.AutoBackupKeys
import com.allthis.ios.data.AutoBackupPolicy
import com.allthis.ios.data.AutoBackupRunner
import com.allthis.ios.data.AutoBackupSettings
import com.allthis.ios.data.AutoBackupState
import com.allthis.ios.data.BackupDisk
import com.allthis.ios.data.BackupFolder
import com.allthis.ios.data.BackupFolderRules
import com.allthis.ios.data.BackupTarget
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.BlockRestore
import com.allthis.ios.data.DriveSync
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.FileKind
import com.allthis.ios.data.FolderEntry
import com.allthis.ios.data.GoogleDrive
import com.allthis.ios.data.HostEnv
import com.allthis.ios.data.Http
import com.allthis.ios.data.HttpReply
import com.allthis.ios.data.IPhoneBackup
import com.allthis.ios.data.IPhoneBackupStream
import com.allthis.ios.data.Incoming
import com.allthis.ios.data.IncomingLinks
import com.allthis.ios.data.LocalFiles
import com.allthis.ios.data.SecretKeys
import com.allthis.ios.data.SecretStore
import com.allthis.ios.data.SecureStreamDecryptor
import com.allthis.ios.data.SecureStreamReader
import com.allthis.ios.data.SharedHandoff
import com.allthis.ios.data.SharedIntake
import com.allthis.ios.data.SharedKind
import com.allthis.ios.data.Store
import com.allthis.ios.data.StoredFile
import com.allthis.ios.data.TechLogDisk
import com.allthis.ios.data.VoiceImport
import com.allthis.ios.data.WebAuth
import com.allthis.ios.data.ZipWriter
import com.allthis.ios.data.setAutoBackup
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.TimeZone
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Documentos, bandeja y copias (10-dic, plan 3.4): copia por bloques (mismo formato que la de siempre), copia automática al abrir
 * con carpeta y versiones a la papelera, Drive por trozos reanudable con tokens en el Llavero, lo compartido desde otras apps,
 * «Importar audio» en la Grabadora y los recorridos de pantalla.
 */
class PlanCopiasTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var dir: File
    private val pw = "clave de prueba segura"
    private val client = "123-abc.apps.googleusercontent.com"
    private var now = 1_797_724_800_000L // 20-dic-2026 00:00 UTC

    @Before fun limpio() {
        dir = kotlin.io.path.createTempDirectory("allthis-copias").toFile()
        System.setProperty("allthis.ios.dir", dir.path)
        SecretStore.reset(); BackupDisk.reset(); BackupFolder.reset(); HostEnv.reset(); TechLogDisk.reset(); AppTriggers.reset()
        AutoBackupRunner.resetForTests(); AutoBackupRunner.iterations = 1000
        DriveSync.resetShared(); Http.handler = null; Http.fullHandler = null; Http.log.clear(); WebAuth.answer = null
        AudioProbe.durations.clear(); FileIo.picked = emptyList(); IncomingLinks.consume()
        Biometrics.available = "Face ID"; Biometrics.succeed = true
    }

    @After fun despues() { AutoBackupRunner.resetForTests(); DriveSync.resetShared(); Http.fullHandler = null; Http.handler = null; AppTriggers.reset() }

    /** Aleatorio fijo: las dos copias usan la misma sal y el mismo prefijo. */
    private fun fixedRandom(): (Int) -> ByteArray { var n = 0; return { k -> ByteArray(k) { (n++ * 31 + 7).toByte() } } }

    private fun docs() = AppDisk.documents()
    private fun put(rel: String, bytes: ByteArray) = File(docs(), rel).apply { parentFile.mkdirs(); writeBytes(bytes) }

    /** Una tienda con una nota y una nota de voz de verdad en el disco. */
    private fun storeWithFile(size: Int = 200_000): Store {
        val s = Store()
        s.saveNote(null, "Nota de la copia", "texto")
        put("Grabaciones/v1.m4a", ByteArray(size) { (it % 251).toByte() })
        s.addFile(StoredFile("", FileKind.VOICE, "Nota", "Grabaciones/v1.m4a", now, seconds = 3.0))
        return s
    }

    private fun writeStream(d: AppData, random: (Int) -> ByteArray = fixedRandom(), alive: () -> Boolean = { true }): Pair<IPhoneBackupStream.Written, ByteArray> {
        val out = ByteArrayOutputStream()
        val w = IPhoneBackupStream.write(d, pw, now, size = { p -> File(docs(), p).takeIf { it.isFile }?.length() },
            read = { p, off, max -> File(docs(), p).takeIf { it.isFile }?.readBytes()?.let { b -> b.copyOfRange(off.toInt(), minOf(b.size, off.toInt() + max)) } },
            out = { b -> out.write(b); true }, random = random, iterations = 1000, alive = alive)
        return w to out.toByteArray()
    }

    // ───────────── Copia por bloques ─────────────

    @Test fun porBloquesEsElMismoArchivoQueLaCopiaDeSiempre() {
        val d = storeWithFile().data.value
        val classic = IPhoneBackup.encrypt(d, pw, now, { p -> File(docs(), p).takeIf { it.isFile }?.readBytes() }, iterations = 1000, random = fixedRandom())
        val (w, streamed) = writeStream(d)
        assertEquals(1, w.files)
        assertEquals(streamed.size.toLong(), w.bytes)
        // Mismo formato byte a byte: la abre igual Android, «Importar copia» y la copia de siempre.
        assertContentEquals(classic.bytes, streamed)
        val zip = SecureStreamReader.decrypt(streamed, pw)
        val opened = IPhoneBackup.read(zip)
        assertEquals(1, opened.files.size)
        // Y se abre por bloques (descifrar a un ZIP y leerlo con acceso aleatorio).
        val plain = ByteArrayOutputStream()
        val n = SecureStreamDecryptor.decrypt(streamed.size.toLong(), { off, len -> streamed.copyOfRange(off.toInt(), minOf(streamed.size, off.toInt() + len)) }, pw, { b -> plain.write(b); true })
        val z = plain.toByteArray()
        assertEquals(n, z.size.toLong())
        val o = IPhoneBackupStream.open(z.size.toLong(), { off, len -> z.copyOfRange(off.toInt(), minOf(z.size, off.toInt() + len)) })
        assertEquals(1, o.fileCount)
        assertTrue(o.json.contains("Nota de la copia"))
    }

    @Test fun contrasenaMalaYCopiaCortadaNoSeAbren() {
        val (_, enc) = writeStream(storeWithFile(1000).data.value)
        val sink = ByteArrayOutputStream()
        val read: (Long, Int) -> ByteArray? = { off, len -> enc.copyOfRange(off.toInt(), minOf(enc.size, off.toInt() + len)) }
        assertTrue(runCatching { SecureStreamDecryptor.decrypt(enc.size.toLong(), read, "otra clave distinta", { b -> sink.write(b); true }) }.isFailure)
        val cut = enc.copyOf(enc.size - 10)
        assertTrue(runCatching { SecureStreamDecryptor.decrypt(cut.size.toLong(), { off, len -> cut.copyOfRange(off.toInt(), minOf(cut.size, off.toInt() + len)) }, pw, { true }) }.isFailure)
    }

    @Test fun siElIphoneSeBloqueaSeParaSinCopia() {
        var calls = 0
        val r = runCatching { writeStream(storeWithFile(300_000).data.value, alive = { calls++ < 1 }) }
        val e = r.exceptionOrNull()
        assertIs<IPhoneBackupStream.Aborted>(e)
        assertEquals("bloqueado", e.code)
    }

    // ───────────── Reglas de la copia automática ─────────────

    @Test fun cuandoTocaYPorQueNo() {
        val day = 24L * 3600 * 1000
        assertTrue(AutoBackupPolicy.due(1, 0, now))
        assertFalse(AutoBackupPolicy.due(0, 0, now))
        assertFalse(AutoBackupPolicy.due(1, now - 3600_000L / 2, now) && AutoBackupPolicy.daysBetween(now - 1800_000L, now) == 0)
        assertTrue(AutoBackupPolicy.due(1, now - day, now))
        assertFalse(AutoBackupPolicy.due(7, now - 6 * day, now))
        assertTrue(AutoBackupPolicy.due(7, now - 7 * day, now))
        val on = AutoBackupSettings(days = 1)
        val st = AutoBackupState()
        assertEquals("apagada", AutoBackupPolicy.skipReason(AutoBackupSettings(), st, now, true, true, true, force = false))
        assertEquals("sin-contrasena", AutoBackupPolicy.skipReason(on, st, now, false, true, true, force = false))
        assertEquals("bloqueado", AutoBackupPolicy.skipReason(on, st, now, true, false, true, force = false))
        assertEquals("sin-datos", AutoBackupPolicy.skipReason(on, st, now, true, true, false, force = false))
        assertNull(AutoBackupPolicy.skipReason(on, st, now, true, true, true, force = false))
        assertEquals("no-toca", AutoBackupPolicy.skipReason(on, AutoBackupState(lastAt = now), now + 1000, true, true, true, force = false))
        // Forzada (botón o atajo): no mira la fecha, pero sí la contraseña y el bloqueo.
        assertNull(AutoBackupPolicy.skipReason(AutoBackupSettings(), AutoBackupState(lastAt = now), now, true, true, true, force = true))
        assertEquals("bloqueado", AutoBackupPolicy.skipReason(AutoBackupSettings(), st, now, true, false, true, force = true))
        // Tras un fallo no se reintenta en cada vuelta a la app.
        assertEquals("reintento", AutoBackupPolicy.skipReason(on, AutoBackupState(lastAt = now - 2 * day, lastTryAt = now - 60_000), now, true, true, true, force = false))
    }

    @Test fun soloSeRotanLasCopiasDelIphone() {
        val day = 86_400_000L
        fun e(n: String, at: Long) = FolderEntry(n, 1, at)
        val entries = listOf(
            e("AllThis-iPhone-20261201-100000.allthis", now - 9 * day), e("AllThis-iPhone-20261210-100000.allthis", now), e("AllThis-iPhone-20261205-100000.allthis", now - 5 * day),
            e(".AllThis-iPhone-20261101-100000.allthis.icloud", now - 30 * day), e("AllThis-copia-20261101-100000.allthis", now - 30 * day), e("mis-fotos.zip", now - 40 * day),
            e("AllThis-iPhone-20261211-100000.allthis.partial", now),
        )
        assertEquals(listOf("AllThis-iPhone-20261201-100000.allthis"), AutoBackupPolicy.toRotate(entries, 2, TimeZone.UTC))
        assertEquals(emptyList(), AutoBackupPolicy.toRotate(entries, 30, TimeZone.UTC))
    }

    @Test fun carpetasQueNoValen() {
        assertEquals(BackupFolderRules.FIX_PICKER, BackupFolderRules.problem("/private/var/mobile/Containers/Data/Application/X/tmp/Copias", true))
        assertEquals(BackupFolderRules.FIX_PICKER, BackupFolderRules.problem("/private/var/mobile/Containers/Data/Application/X/tmp/com.allthis.ios-Inbox/Copias", true))
        assertNotNull(BackupFolderRules.problem("/private/var/mobile/Library/Mobile Documents/com~apple~CloudDocs/copia.pdf", false))
        assertNull(BackupFolderRules.problem("/private/var/mobile/Library/Mobile Documents/com~apple~CloudDocs/Copias de AllThis", true))
    }

    // ───────────── Copia automática de principio a fin ─────────────

    @Test fun copiaAutomaticaConCarpetaVersionesYPapelera() {
        val store = storeWithFile()
        assertNull(AutoBackupKeys.save(pw))
        store.setAutoBackup { it.copy(days = 1, keep = 2) }
        val folder = File(dir.parentFile, dir.name + "-carpeta").apply { mkdirs() }
        BackupFolder.toPick = folder
        var picked: String? = null
        BackupFolder.pick { n, e -> picked = n; assertNull(e) }
        assertEquals(folder.name, picked)

        val first = runBlocking { AutoBackupRunner.runNow(store.data.value, BackupTarget.ALL, force = false, now = now) }
        assertEquals("ok", first.code, AutoBackupRunner.describe(first))
        assertEquals("", first.folder)
        assertTrue(File(AutoBackupRunner.internalPath()).isFile)
        assertEquals(1, folder.listFiles()!!.count { AutoBackupPolicy.NAME.matches(it.name) })
        assertEquals(0, com.allthis.ios.data.ExtraTime.open)
        AutoBackupRunner.apply(store, first)
        assertEquals(now, store.data.value.backupLastAt)

        // El mismo día ya no toca.
        assertEquals("no-toca", runBlocking { AutoBackupRunner.runNow(store.data.value, BackupTarget.ALL, false, now + 60_000) }.code)
        // Tres días más: se quedan 2 en la carpeta y las demás van a la papelera (nunca se borran).
        repeat(3) { i ->
            val o = runBlocking { AutoBackupRunner.runNow(store.data.value, BackupTarget.ALL, false, now + (i + 1) * 86_400_000L) }
            assertEquals("ok", o.code)
        }
        assertEquals(2, folder.listFiles()!!.count { AutoBackupPolicy.NAME.matches(it.name) })
        assertEquals(2, BackupFolder.trashed.size)
        assertTrue(File(folder.parentFile, folder.name + "-papelera").listFiles()!!.size == 2)
        // La interna se queda con la última y la anterior.
        assertTrue(File(AutoBackupRunner.previousPath()).isFile)

        // Si la papelera falla, la copia antigua se queda y se dice.
        BackupFolder.trashFails = true
        val o = runBlocking { AutoBackupRunner.runNow(store.data.value, BackupTarget.ALL, false, now + 5 * 86_400_000L) }
        assertEquals(1, o.trashFailed)
        assertEquals(3, folder.listFiles()!!.count { AutoBackupPolicy.NAME.matches(it.name) })
        assertTrue(AutoBackupRunner.describe(o).contains("no se pudo mandar a la papelera"))
        assertEquals(1, AutoBackupRunner.state().trashFailed)
    }

    @Test fun bloqueadoAMitadNoDejaCopiaAMedias() {
        val store = storeWithFile(3_000_000)
        AutoBackupKeys.save(pw)
        store.setAutoBackup { it.copy(days = 1) }
        assertEquals("ok", runBlocking { AutoBackupRunner.runNow(store.data.value, BackupTarget.ALL, false, now) }.code)
        val before = File(AutoBackupRunner.internalPath()).readBytes()
        BackupDisk.lockAfterAppends = BackupDisk.appends + 1
        val o = runBlocking { AutoBackupRunner.runNow(store.data.value, BackupTarget.ALL, true, now + 86_400_000L) }
        assertEquals("bloqueado", o.code)
        assertFalse(File(AutoBackupRunner.internalPath() + ".partial").exists())
        assertContentEquals(before, File(AutoBackupRunner.internalPath()).readBytes())
        assertEquals("bloqueado", AutoBackupRunner.state().lastCode)
        assertEquals(0, com.allthis.ios.data.ExtraTime.open)
        // Sin contraseña no se hace nada (y se dice).
        AutoBackupKeys.forget(); BackupDisk.reset()
        assertEquals("sin-contrasena", runBlocking { AutoBackupRunner.runNow(store.data.value, BackupTarget.ALL, true, now + 2 * 86_400_000L) }.code)
    }

    @Test fun restaurarPorBloquesSoloAnadeLoQueFalta() {
        val store = storeWithFile(500_000)
        AutoBackupKeys.save(pw)
        assertEquals("ok", runBlocking { AutoBackupRunner.runNow(store.data.value, BackupTarget.ALL, true, now) }.code)
        // Se pierde el archivo de la nota de voz en este iPhone: al restaurar vuelve.
        File(docs(), "Grabaciones/v1.m4a").delete()
        val other = Store("otro.json")
        val opened = runBlocking { BlockRestore.open(AutoBackupRunner.internalPath(), pw) }
        assertIs<BlockRestore.Opened.IPhone>(opened)
        assertTrue(BlockRestore.summary(opened).startsWith("Copia del iPhone"))
        val saved = runBlocking { BlockRestore.saveFiles(opened) }
        assertEquals(setOf("Grabaciones/v1.m4a"), saved.first)
        val msg = BlockRestore.restore(other, opened, saved)
        BlockRestore.close(opened)
        assertFalse(File(opened.temp).exists())
        assertTrue(msg.isNotBlank())
        assertEquals(listOf("Nota de la copia"), other.data.value.notes.map { it.title })
        assertEquals(500_000L, File(docs(), "Grabaciones/v1.m4a").length())
        // Con otra contraseña no se abre ni se toca nada.
        assertTrue(runCatching { runBlocking { BlockRestore.open(AutoBackupRunner.internalPath(), "otra clave mala") } }.isFailure)
        assertTrue(File(AppDisk.temp()).listFiles().orEmpty().none { it.name.startsWith("restaurar-") })
    }

    // ───────────── Google Drive por trozos ─────────────

    private fun conectar(drive: DriveSync, about: Int = 200) {
        WebAuth.answer = { url -> "com.googleusercontent.apps.123-abc:/oauth2redirect?state=${url.substringAfter("state=").substringBefore('&')}&code=C1" }
        Http.handler = { method, url, _, _ ->
            when {
                url == GoogleDrive.TOKEN -> 200 to """{"access_token":"A1","refresh_token":"R1","expires_in":3600}""".toByteArray()
                url == GoogleDrive.ABOUT -> about to """{"user":{"emailAddress":"ana@example.com"}}""".toByteArray()
                method == "GET" && url.contains("/files?") -> 200 to """{"files":[{"id":"a","name":"AllThis-iPhone-20261201-100000.allthis"},{"id":"b","name":"AllThis-iPhone-20261202-100000.allthis"},{"id":"c","name":"AllThis-iPhone-20261203-100000.allthis"},{"id":"and","name":"AllThis-copia-20261101-100000.allthis"}]}""".toByteArray()
                method == "DELETE" -> 204 to null
                else -> 500 to null
            }
        }
        var err: String? = "sin respuesta"
        drive.connect { err = it }
        assertNull(err)
    }

    @Test fun driveSubeATrozosYSigueTrasUnCorte() {
        val drive = DriveSync(client) { now }
        conectar(drive)
        assertEquals("ana@example.com", drive.state.email)
        // Los tokens van al Llavero, no a un archivo.
        assertNotNull(SecretKeys.loadText(SecretKeys.DRIVE, "tokens"))
        assertTrue(LocalFiles.read(DriveSync.FILE).isNullOrBlank())

        val total = GoogleDrive.CHUNK * 2L + 1000
        val src = File(dir, "copia.allthis").apply { writeBytes(ByteArray(total.toInt()) { (it % 13).toByte() }) }
        val received = ByteArrayOutputStream()
        var cut = true
        Http.fullHandler = { method, url, headers, body ->
            when {
                method == "POST" && url == GoogleDrive.RESUMABLE -> {
                    assertEquals(total.toString(), headers["X-Upload-Content-Length"])
                    assertTrue(body!!.decodeToString().contains("appDataFolder"))
                    HttpReply(200, null, mapOf("location" to "https://upload.example/s1"))
                }
                method == "PUT" && headers["Content-Range"] == "bytes */$total" -> HttpReply(308, null, mapOf("range" to "bytes=0-${received.size() - 1}"))
                method == "PUT" -> {
                    val range = headers["Content-Range"]!!
                    val from = range.substringAfter("bytes ").substringBefore('-').toLong()
                    assertEquals(received.size().toLong(), from)
                    assertTrue(body!!.size % (256 * 1024) == 0 || from + body.size == total)
                    if (from > 0 && cut) { cut = false; HttpReply(0, null) }
                    else {
                        received.write(body)
                        if (received.size().toLong() == total) HttpReply(200, """{"id":"nuevo"}""".toByteArray()) else HttpReply(308, null, mapOf("range" to "bytes=0-${received.size() - 1}"))
                    }
                }
                else -> HttpReply(500, null)
            }
        }
        var err: String? = null
        drive.uploadFile(src.path.replace('\\', '/'), keep = 2) { err = it }
        assertTrue(err!!.contains("Se cortó"))
        assertTrue(drive.hasPending)
        // Otra sesión de la app (se lee del archivo de estado) sigue donde se quedó.
        val again = DriveSync(client) { now + 60_000 }
        assertTrue(again.hasPending)
        err = "sin respuesta"
        again.resume { err = it }
        assertNull(err)
        assertFalse(again.hasPending)
        assertContentEquals(src.readBytes(), received.toByteArray())
        // Se conservan 2 copias del iPhone: se borra la más antigua; la de Android, nunca.
        assertEquals(listOf("DELETE" to "${GoogleDrive.API}/files/a"), Http.log.filter { it.first == "DELETE" })
    }

    @Test fun driveSesionCaducadaYVolverAConectar() {
        val drive = DriveSync(client) { now }
        conectar(drive, about = 500)
        assertEquals("", drive.state.email)
        val src = File(dir, "c.allthis").apply { writeBytes(ByteArray(1000)) }
        Http.fullHandler = { method, url, headers, _ ->
            when {
                method == "POST" -> HttpReply(200, null, mapOf("location" to "https://upload.example/s2"))
                headers["Content-Range"] == "bytes */1000" -> HttpReply(404, null)
                else -> HttpReply(503, null)
            }
        }
        var err: String? = null
        drive.uploadFile(src.path, keep = 5) { err = it }
        assertNotNull(err); assertTrue(drive.hasPending)
        drive.resume { err = it }
        assertTrue(err!!.contains("caducado"))
        assertFalse(drive.hasPending)
        // Google retira el permiso: se olvida aquí y se ofrece «Volver a conectar».
        now += 2 * 3600_000L
        Http.handler = { _, url, _, _ -> if (url == GoogleDrive.TOKEN) 400 to """{"error":"invalid_grant"}""".toByteArray() else 500 to null }
        drive.list { _, e -> err = e }
        assertTrue(err!!.contains("Vuelve a conectar"))
        assertFalse(drive.connected)
        assertTrue(drive.state.reconnect)
        assertNull(SecretKeys.loadText(SecretKeys.DRIVE, "tokens"))
    }

    @Test fun tokensAntiguosPasanAlLlavero() {
        val old = """{"access":"A9","refresh":"R9","expiresAt":${now + 3_600_000}}"""
        LocalFiles.write(DriveSync.FILE, old)
        // Si el Llavero no deja, se siguen usando desde el archivo (no se pierde la conexión).
        SecretStore.refuse = true
        assertTrue(DriveSync(client) { now }.connected)
        assertEquals(old, LocalFiles.read(DriveSync.FILE))
        SecretStore.refuse = false
        assertTrue(DriveSync(client) { now }.connected)
        assertTrue(LocalFiles.read(DriveSync.FILE).isNullOrBlank())
        assertNotNull(SecretKeys.loadText(SecretKeys.DRIVE, "tokens"))
        assertEquals(1..30, GoogleDrive.keepRange)
        assertEquals("bytes 0-9/100", GoogleDrive.contentRange(0, 10, 100))
        assertEquals(43L, GoogleDrive.receivedFrom("bytes=0-42"))
        assertEquals(0L, GoogleDrive.receivedFrom(null))
        assertNull(GoogleDrive.receivedFrom("bytes=5-42"))
    }

    // ───────────── Lo compartido desde otras apps ─────────────

    @Test fun enlacesYArchivosCompartidos() {
        assertTrue(IncomingLinks.handle("https://github.com/owner/repo"))
        val link = assertIs<Incoming.Shared>(IncomingLinks.pending.value)
        assertEquals("https://github.com/owner/repo", link.link)
        assertTrue(SharedIntake.isGithub(link.link!!))
        assertFalse(SharedIntake.isGithub("https://evil.com/github.com"))
        assertFalse(SharedIntake.isGithub("https://github.com.evil.com/x"))

        val src = File(dir.parentFile, dir.name + "-fuera/factura de luz.pdf").apply { parentFile.mkdirs(); writeBytes("%PDF-1.4 hola".toByteArray()) }
        IncomingLinks.consume()
        assertTrue(IncomingLinks.handle(src.toURI().toString()))
        val got = assertIs<Incoming.Shared>(IncomingLinks.pending.value)
        val f = assertNotNull(got.file)
        assertEquals("factura de luz.pdf", f.name)
        assertTrue(f.path.startsWith(SharedIntake.dir() + "/"))
        assertTrue(src.exists(), "El original no se toca")
        assertEquals(listOf("factura de luz.pdf"), SharedIntake.pending().map { it.name })
        SharedIntake.done(f)
        assertEquals(emptyList(), SharedIntake.pending())
        assertTrue(src.exists())

        // Archivo vacío o inexistente: se explica y no se guarda nada.
        IncomingLinks.handle(File(dir, "no-existe.pdf").toURI().toString())
        assertIs<Incoming.Invalid>(IncomingLinks.pending.value)

        assertEquals(SharedKind.PLAYLIST, SharedIntake.kindOf("lista.M3U8"))
        assertEquals(SharedKind.BACKUP, SharedIntake.kindOf("AllThis-iPhone-20261201-100000.allthis"))
        assertEquals(SharedKind.AUDIO, SharedIntake.kindOf("nota.m4a"))
        assertEquals(SharedKind.CSV, SharedIntake.kindOf("extracto.csv"))
        assertEquals("archivo", SharedIntake.safeName("../.."))
        assertEquals("a b.pdf", SharedIntake.safeName("/x/y/a%20b.pdf"))

        // allthis://copia desde un atajo.
        assertEquals(Incoming.Backup(BackupTarget.FOLDER, true), (IncomingLinks.parse("allthis://copia?destino=carpeta&forzar=1") as Incoming.Backup).copy(receivedAt = 0))
        assertEquals(Incoming.Backup(BackupTarget.ALL, false), IncomingLinks.parse("allthis://copia"))
        assertIs<Incoming.Invalid>(IncomingLinks.parse("allthis://copia?destino=luna"))
    }

    // ───────────── Importar audio ─────────────

    @Test fun fechaDelNombreDeAndroid() {
        val utc = TimeZone.UTC
        assertEquals(1_796_495_400_000L, VoiceImport.dateFromName("Nota de voz 5-12-2026 18.30.m4a", utc))
        assertEquals(VoiceImport.dateFromName("Nota de voz 5-12-2026 18.30.m4a", utc), VoiceImport.dateFromName("Grabaciones/Nota de voz 5-12-2026 18.30 (2).m4a", utc))
        assertNull(VoiceImport.dateFromName("Nota de voz 31-2-2026 18.30.m4a", utc))
        assertNull(VoiceImport.dateFromName("reunión.m4a", utc))
        assertEquals(VoiceImport.Kind.REFUSED, VoiceImport.kind("audio de whatsapp.opus"))
    }

    @Test fun importarZipDeAndroidConTranscripciones() {
        val audio = "AUDIO de prueba".toByteArray()
        val zip = ZipWriter.write(listOf(
            "Nota de voz 5-12-2026 18.30.m4a" to audio, "Nota de voz 5-12-2026 18.30.txt" to "comprar pan".toByteArray(),
            "Nota de voz 6-12-2026 9.05.m4a" to audio, "suelta.txt" to "sin audio".toByteArray(),
            "whatsapp.opus" to audio, "rota.mp3" to "no es audio".toByteArray(), "__MACOSX/._x.m4a" to audio,
        ))
        val z = File(dir.parentFile, dir.name + "-fuera/notas.zip").apply { parentFile.mkdirs(); writeBytes(zip) }
        val store = Store()
        val plan = VoiceImport.prepare(listOf(z.path), store.data.value.files, now, TimeZone.UTC)
        assertEquals(2, plan.files.size)
        assertEquals(1, plan.transcripts)
        assertEquals(1, plan.lonelyTexts)
        assertEquals(2, plan.refused.size)
        VoiceImport.apply(store, plan)
        val voices = store.data.value.files.filter { it.kind == FileKind.VOICE }
        assertEquals(setOf("Nota de voz 5-12-2026 18.30", "Nota de voz 6-12-2026 9.05"), voices.map { it.name }.toSet())
        assertEquals("comprar pan", voices.first { it.name.endsWith("18.30") }.text)
        assertEquals(1_796_495_400_000L, voices.first { it.name.endsWith("18.30") }.at)
        voices.forEach { assertTrue(File(docs(), it.path).isFile); assertEquals(12.0, it.seconds) }
        // Lo que no se puede reproducir no deja archivo.
        assertEquals(2, File(docs(), VoiceImport.DIR).listFiles()!!.size)
        assertTrue(VoiceImport.message(plan).contains("2 notas de voz"))
        // Importarlo otra vez no duplica nada.
        val again = VoiceImport.prepare(listOf(z.path), store.data.value.files, now + 1000, TimeZone.UTC)
        assertEquals(0, again.files.size); assertEquals(2, again.duplicates)
        assertEquals(listOf("Nota de voz 6-12-2026 9.05"), VoiceImport.untranscribed(store.data.value.files).map { it.name })
    }

    // ───────────── Pantallas ─────────────

    private fun bajarHasta(tag: String) = rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag(tag))
    private fun textOf(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()

    @OptIn(ExperimentalTestApi::class)
    @Test fun recorridoCopiaAutomatica() {
        val store = storeWithFile(1000)
        val folder = File(dir.parentFile, dir.name + "-icloud").apply { mkdirs() }
        BackupFolder.toPick = folder
        rule.setContent { AllThisIosApp(store, Screen.Settings) }
        bajarHasta("ir-copia-automatica")
        rule.onNodeWithTag("ir-copia-automatica").performClick()
        rule.onNodeWithTag("auto-intro").assertExists()
        assertTrue(textOf("auto-modo").contains("Atajos"))
        rule.onNodeWithTag("auto-drive-inactivo").assertDoesNotExist() // aún más abajo
        rule.onNodeWithTag("auto-clave").performTextReplacement(pw)
        rule.onNodeWithTag("auto-clave2").performTextReplacement(pw)
        rule.onNodeWithTag("auto-guardar-clave").performClick()
        rule.waitForIdle()
        assertTrue(AutoBackupKeys.has())
        rule.onNodeWithTag("auto-clave-guardada").assertExists()
        bajarHasta("auto-carpeta-elegir")
        rule.onNodeWithTag("auto-carpeta-elegir").performClick()
        rule.waitForIdle()
        assertTrue(textOf("auto-carpeta-nombre").contains(folder.name))
        bajarHasta("auto-ahora")
        rule.onNodeWithTag("auto-ahora").performClick()
        rule.waitUntil(20_000) { runCatching { textOf("auto-resultado").contains("Copia hecha") }.getOrDefault(false) }
        assertTrue(textOf("auto-resultado").contains("en la carpeta elegida"))
        assertEquals(1, folder.listFiles()!!.count { AutoBackupPolicy.NAME.matches(it.name) })
        rule.waitUntil(5_000) { store.data.value.backupLastAt > 0 }
        bajarHasta("auto-drive")
        rule.onNodeWithTag("auto-drive-inactivo").assertExists()
        bajarHasta("restaurar-bloques")
        rule.onNodeWithTag("restaurar-interna").assertExists()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun recorridoRecibidoYGrabadora() {
        val store = Store()
        val src = File(dir.parentFile, dir.name + "-fuera/contrato.pdf").apply { parentFile.mkdirs(); writeBytes("%PDF-1.4 contrato".toByteArray()) }
        var item: Incoming? = null
        assertTrue(SharedIntake.receive(src.toURI().toString()) { item = it })
        rule.setContent { AllThisIosApp(store, Screen.Incoming(item!!)) }
        rule.onNodeWithTag("recibido-archivo").assertExists()
        assertTrue(textOf("recibido-tipo").startsWith("PDF"))
        rule.onNodeWithTag("recibido-documentos").performClick()
        rule.waitUntil(10_000) { store.data.value.docs.isNotEmpty() }
        rule.waitForIdle()
        assertTrue(store.data.value.docs.single().inInbox)
        assertTrue(textOf("recibido-mensaje").contains("Guardado en Documentos"))
        assertEquals(emptyList(), SharedIntake.pending())
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun recorridoImportarAudioEnLaGrabadora() {
        val store = Store()
        val a = File(dir.parentFile, dir.name + "-fuera/Nota de voz 5-12-2026 18.30.m4a").apply { parentFile.mkdirs(); writeBytes("AUDIO".toByteArray()) }
        val t = File(a.parentFile, "Nota de voz 5-12-2026 18.30.txt").apply { writeText("llamar al taller") }
        FileIo.picked = listOf(a.path, t.path)
        rule.setContent { AllThisIosApp(store, Screen.Recorder) }
        rule.onNodeWithTag("voz-importar").performClick()
        rule.waitUntil(10_000) { store.data.value.files.isNotEmpty() }
        rule.waitForIdle()
        assertTrue(textOf("grabacion-guardada").contains("1 nota de voz"))
        assertEquals("llamar al taller", store.data.value.files.single().text)
        // Una sin transcribir: «Transcribir las que faltan».
        store.addFile(StoredFile("", FileKind.VOICE, "Otra", "Grabaciones/otra.m4a", now, seconds = 2.0))
        rule.waitForIdle()
        rule.onNodeWithTag("voz-transcribir-faltan").performClick()
        rule.waitForIdle()
        assertEquals("hola mundo", store.data.value.files.first { it.name == "Otra" }.text)
        assertTrue(textOf("grabacion-guardada").contains("Transcritas 1"))
    }

    @Test fun elAjusteNuevoEntraEnLaCopia() {
        val store = Store()
        store.setAutoBackup { it.copy(days = 7, keep = 10, driveKeep = 12, driveAuto = true, folderOn = false, driveWifiOnly = false) }
        val s = store.data.value.autoBackup
        assertEquals(AutoBackupSettings(7, 10, false, 12, true, false), s)
        // Valores fuera de rango se ajustan.
        store.setAutoBackup { it.copy(keep = 99, driveKeep = 0) }
        assertEquals(30, store.data.value.autoBackup.keep)
        assertEquals(1, store.data.value.autoBackup.driveKeep)
        val json = IPhoneBackup.dataJson(store.data.value)
        assertTrue(json.contains("\"autoBackup\""))
        SharedHandoff.putCsv("a;b"); assertEquals("a;b", SharedHandoff.takeCsv()); assertNull(SharedHandoff.takeCsv())
    }
}
