package com.allthis.ios

import com.allthis.ios.data.AiServer
import com.allthis.ios.data.AndroidImportException
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.BackupDisk
import com.allthis.ios.data.LocalAi
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.FileProtection
import com.allthis.ios.data.Http
import com.allthis.ios.data.Inflate
import com.allthis.ios.data.OldFiles
import com.allthis.ios.data.Store
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Hallazgos de privacidad que quedaban. Lo que solo hace iOS (protección de archivos, no seguir redirecciones) se comprueba en un iPhone. */
class PrivacidadRestoTest {
    @get:org.junit.Rule val rule = androidx.compose.ui.test.junit4.createComposeRule()
    @After fun despues() { Http.handler = null; Http.direct.clear() }

    @Test fun siElServidorMandaAOtraDireccionSeDice() {
        for (c in listOf(301, 302, 307, 308)) { Http.handler = { _, _, _, _ -> c to null }; var r: String? = "x"; var e: String? = null
            LocalAi.send(AiServer(url = "http://192.168.1.20:11434", model = "prueba"), "{}") { a, b -> r = a; e = b }; assertNull(r); assertTrue("otra dirección" in e.orEmpty(), "$c: $e") }
        // En iOS solo esta forma de enviar no sigue la redirección.
        assertEquals(4, Http.direct.size); assertTrue(Http.direct.all { it.startsWith("http://192.168.1.20:11434") })
    }

    @Test fun unZipQueMienteEnElTamanoNoReservaMemoria() {
        val ceros = ByteArray(3_000_000); val b = ByteArrayOutputStream().also { o -> DeflaterOutputStream(o, Deflater(9, true)).use { it.write(ceros) } }.toByteArray()
        assertContentEquals(ceros, Inflate(b, 0, b.size, ceros.size).run(), "lo más comprimido que hay sigue entrando")
        for (n in listOf(-1, Int.MAX_VALUE, 1_500_000_000)) assertFailsWith<AndroidImportException>("$n") { Inflate(b, 0, b.size, n) }
        // Con bastante comprimido, la proporción sola dejaría pedir más de lo que cabe en un iPhone.
        assertFailsWith<AndroidImportException> { Inflate(ByteArray(1_500_000), 0, 1_500_000, 1_500_000_000) }
    }

    @Test fun losDocumentosAntiguosTambienSeProtegen() {
        val dir = File(System.getProperty("java.io.tmpdir"), "antiguos-" + System.nanoTime()); val antes = System.getProperty("allthis.ios.dir"); System.setProperty("allthis.ios.dir", dir.path)
        try {
            val si = listOf("Documentos/a1-Contrato.PDF", "Boveda/7.bin", "foto.jpg", "disenos/x/1.png", "Documentos/b2-notas.txt", "Documentos/c3-sin extension", "Documentos/audio.mp3", "${com.allthis.ios.data.PhotoProjects.DIR}/p/original.DNG")
            val no = listOf("Grabaciones/nota.m4a", "video/p/clip.mov", "video/p/portada.jpg", "Descargas/manual.pdf", "finder/9.part", "BuzonGastos/gasto-1.json", "ultimo-cierre.txt")
            for (n in si + no) File(dir, n).apply { parentFile.mkdirs(); writeText("contenido de $n") }
            AppDisk.secured.clear(); assertEquals(0, OldFiles.protect())
            assertEquals(si.toSet(), AppDisk.secured.map { it.removePrefix(AppDisk.documents() + "/") }.toSet())
            for (n in si + no) assertEquals("contenido de $n", File(dir, n).readText(), "no se toca el contenido")
            // Si iOS no deja con uno, sigue con los demás y lo cuenta. Con el iPhone bloqueado, espera.
            AppDisk.secured.clear(); AppDisk.refuse = { it.endsWith(".bin") }; assertEquals(1, OldFiles.protect()); assertEquals(si.size - 1, AppDisk.secured.size)
            // Y Diagnóstico deja de decir que está todo bien.
            assertEquals(false, FileProtection.summary(FileProtection.state.value).first); assertTrue("documento o foto" in FileProtection.summary(FileProtection.state.value).second)
            AppDisk.secured.clear(); BackupDisk.protected = false; assertNull(OldFiles.protect()); assertTrue(AppDisk.secured.isEmpty())
            // iOS abre la app con el iPhone bloqueado: se hace al volver a ella, y una vez hecho no se repite.
            OldFiles.reset(); runBlocking { OldFiles.keepTrying() }; assertTrue(AppDisk.secured.isEmpty()); BackupDisk.protected = true
            runBlocking { OldFiles.keepTrying() }; assertEquals(si.size - 1, AppDisk.secured.size, "uno falla")
            AppDisk.secured.clear(); AppDisk.refuse = { false }; runBlocking { OldFiles.keepTrying() }; assertEquals(si.size, AppDisk.secured.size, "se vuelve a intentar")
            assertEquals(true, FileProtection.summary(FileProtection.state.value).first)
            AppDisk.secured.clear(); runBlocking { OldFiles.keepTrying() }; assertTrue(AppDisk.secured.isEmpty())
        } finally { OldFiles.reset(); FileProtection.reset(); BackupDisk.protected = true; AppDisk.refuse = { false }; AppDisk.secured.clear(); if (antes == null) System.clearProperty("allthis.ios.dir") else System.setProperty("allthis.ios.dir", antes); dir.deleteRecursively() }
    }

    /** En la app de verdad: abierta con el iPhone bloqueado, los protege al volver a ella. */
    @Test fun alVolverALaAppSeProtegenLosQueFaltaban() {
        val dir = File(System.getProperty("java.io.tmpdir"), "vuelve-" + System.nanoTime()); val antes = System.getProperty("allthis.ios.dir"); System.setProperty("allthis.ios.dir", dir.path)
        try {
            File(dir, "Documentos/a.txt").apply { parentFile.mkdirs(); writeText("ficticio") }; OldFiles.reset(); AppDisk.secured.clear(); val store = Store(); BackupDisk.protected = false
            rule.setContent { AllThisIosApp(store) }; rule.waitForIdle(); assertTrue(AppDisk.secured.isEmpty())
            BackupDisk.protected = true; rule.runOnIdle { Biometrics.foreground?.invoke() }; rule.waitUntil(10_000) { AppDisk.secured.any { it.endsWith("Documentos/a.txt") } }
        } finally { OldFiles.reset(); FileProtection.reset(); BackupDisk.protected = true; AppDisk.secured.clear(); if (antes == null) System.clearProperty("allthis.ios.dir") else System.setProperty("allthis.ios.dir", antes); dir.deleteRecursively() }
    }

    /** El permiso de ubicación cuenta todos sus usos, también los avisos al llegar a un sitio. */
    @Test fun elPermisoDeUbicacionLoCuentaTodo() {
        val t = File("../iosApp/project.yml").readLines().single { "NSLocationWhenInUseUsageDescription" in it }
        for (x in listOf("gasolineras", "transporte", "guardar un lugar", "aparcas", "llegar o salir")) assertTrue(x in t, x); assertTrue("solo cuando pulsas" !in t)
    }
}
