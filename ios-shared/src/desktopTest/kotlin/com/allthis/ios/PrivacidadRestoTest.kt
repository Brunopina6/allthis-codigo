package com.allthis.ios

import com.allthis.ios.data.AiServer
import com.allthis.ios.data.AndroidImportException
import com.allthis.ios.data.LocalAi
import com.allthis.ios.data.Http
import com.allthis.ios.data.Inflate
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

    /** El permiso de ubicación cuenta todos sus usos, también los avisos al llegar a un sitio. */
    @Test fun elPermisoDeUbicacionLoCuentaTodo() {
        val t = File("../iosApp/project.yml").readLines().single { "NSLocationWhenInUseUsageDescription" in it }
        for (x in listOf("gasolineras", "transporte", "guardar un lugar", "aparcas", "llegar o salir")) assertTrue(x in t, x); assertTrue("solo cuando pulsas" !in t)
    }
}
