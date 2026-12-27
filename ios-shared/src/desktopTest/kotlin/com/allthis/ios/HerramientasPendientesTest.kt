package com.allthis.ios

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.Channel
import com.allthis.ios.data.ChannelCheck
import com.allthis.ios.data.ConnectionDiagnosis
import com.allthis.ios.data.CyberHistory
import com.allthis.ios.data.CyberReport
import com.allthis.ios.data.CyberSaved
import com.allthis.ios.data.Device
import com.allthis.ios.data.DiagChecks
import com.allthis.ios.data.FileHasher
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.Finding
import com.allthis.ios.data.HashMatch
import com.allthis.ios.data.IptvHistory
import com.allthis.ios.data.IptvOcr
import com.allthis.ios.data.IptvState
import com.allthis.ios.data.Md5Stream
import com.allthis.ios.data.MultiHash
import com.allthis.ios.data.NetInterface
import com.allthis.ios.data.NetProbe
import com.allthis.ios.data.PdfCompress
import com.allthis.ios.data.PdfMergeList
import com.allthis.ios.data.PdfPick
import com.allthis.ios.data.PdfQuality
import com.allthis.ios.data.PhoneDiagChecks
import com.allthis.ios.data.PhotoClean
import com.allthis.ios.data.Severity
import com.allthis.ios.data.Sha1Stream
import com.allthis.ios.data.StepState
import com.allthis.ios.data.Store
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.security.MessageDigest
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Herramientas pendientes (8-dic): PDF, CyberLab (diagnóstico, SHA-1/MD5, informes), IPTV (historial y OCR). */
class HerramientasPendientesTest {
    @get:Rule val rule = createComposeRule()

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-pendientes").toFile().path)
        Device.pickedPdfs = emptyList(); Device.pageCounts = emptyMap(); Device.created.clear(); Device.deleted.clear()
        Device.compressedSize = 1000L; Device.compressQuality = null; Device.photos = emptyList(); Device.sharedMany = emptyList(); Device.lastMerged = emptyList()
        NetProbe.fakeInterfaces = null; NetProbe.fakeResolve = null; NetProbe.fakeHead = null
        BackupFiles.lastShared = null
        FileIo.picked = emptyList()
    }

    @After fun fin() {
        NetProbe.fakeInterfaces = null; NetProbe.fakeResolve = null; NetProbe.fakeHead = null
        FileIo.picked = emptyList()
    }

    private fun textOf(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } ?: ""
    private fun javaHex(algo: String, b: ByteArray) = MessageDigest.getInstance(algo).digest(b).joinToString("") { "%02x".format(it) }

    // ---- PDF ----

    @Test fun listaDeUnionOrdenarYQuitar() {
        val pages = mapOf("/t/a.pdf" to 3, "/t/b.pdf" to 2, "/t/c.pdf" to 1)
        var l = PdfMergeList.add(emptyList(), listOf("/t/a.pdf", "/t/b.pdf", "/t/a.pdf"), { pages[it] ?: 0 })
        assertEquals(listOf("a.pdf", "b.pdf"), l.map { it.name }, "sin repetir")
        l = PdfMergeList.add(l, listOf("/t/c.pdf"), { pages[it] ?: 0 })
        assertEquals(6, PdfMergeList.totalPages(l))
        l = PdfMergeList.moveUp(l, 2)
        assertEquals(listOf("a.pdf", "c.pdf", "b.pdf"), l.map { it.name })
        assertEquals(l, PdfMergeList.moveUp(l, 0), "el primero no sube")
        assertEquals(l, PdfMergeList.moveDown(l, 2), "el último no baja")
        l = PdfMergeList.moveDown(l, 0)
        assertEquals(listOf("c.pdf", "a.pdf", "b.pdf"), l.map { it.name })
        l = PdfMergeList.remove(l, 1)
        assertEquals(listOf("c.pdf", "b.pdf"), l.map { it.name })
        assertEquals(l, PdfMergeList.remove(l, 9))
        val many = PdfMergeList.add(emptyList(), (1..40).map { "/t/$it.pdf" }, { 1 })
        assertEquals(PdfMergeList.max, many.size)
        assertEquals(PdfPick("/t/1.pdf", "1.pdf", 1), many.first())
    }

    @Test fun calidadesDeCompresion() {
        assertEquals(listOf(150, 100, 72), PdfQuality.entries.map { it.dpi })
        assertEquals(listOf(0.75, 0.6, 0.45), PdfQuality.entries.map { it.jpeg })
        // A4 (595×842 puntos) a 150 ppp: 150/72.
        assertEquals(150 / 72.0, PdfQuality.scale(PdfQuality.Good, 595.0, 842.0), 1e-9)
        // Un póster enorme se limita a 2600 px de lado.
        assertEquals(2600.0 / 5000.0, PdfQuality.scale(PdfQuality.Good, 3000.0, 5000.0), 1e-9)
        assertTrue(PdfCompress.worthKeeping(2048, 1000))
        assertFalse(PdfCompress.worthKeeping(1000, 1000))
        assertTrue(PdfCompress.worthKeeping(null, 1000))
        assertEquals("1 foto lista sin ubicación ni datos de la cámara.", PhotoClean.summary(1, null))
        assertEquals("No se eligió ninguna foto.", PhotoClean.summary(0, null))
        assertEquals("3 fotos listas sin ubicación. 1 no se pudo leer.", PhotoClean.summary(3, "1 no se pudo leer."))
    }

    @Test fun pantallaPdfReordenarComprimirYFotos() {
        Device.pickedPdfs = listOf("/tmp/a.pdf", "/tmp/b.pdf", "/tmp/c.pdf"); Device.pageCounts = mapOf("/tmp/a.pdf" to 3, "/tmp/b.pdf" to 2, "/tmp/c.pdf" to 4)
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.PdfTools) }
        rule.onNodeWithTag("unir-pdf").performClick()
        assertTrue(textOf("unir-nombre-0").contains("a.pdf"), textOf("unir-nombre-0"))
        rule.onNodeWithTag("unir-bajar-0").performClick()
        rule.onNodeWithTag("unir-quitar-2").performClick()
        rule.onNodeWithTag("unir-ahora").performClick()
        rule.waitForIdle()
        assertEquals(listOf("/tmp/b.pdf", "/tmp/a.pdf"), Device.lastMerged, "se une en el orden elegido y sin el quitado")
        assertEquals(5, store.data.value.files.single().pages)

        // Comprimir: el original pesa 2048 B (simulado); si el resultado no pesa menos, no se guarda.
        rule.onNodeWithTag("pdf-lista").performScrollToNode(hasTestTag("elegir-pdf"))
        rule.onNodeWithTag("elegir-pdf").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("pdf-lista").performScrollToNode(hasTestTag("calidad-Minimum"))
        rule.onNodeWithTag("calidad-Minimum").performClick()
        Device.compressedSize = 4000
        rule.onNodeWithTag("pdf-lista").performScrollToNode(hasTestTag("comprimir"))
        rule.onNodeWithTag("comprimir").performClick()
        rule.waitForIdle()
        assertEquals(PdfQuality.Minimum, Device.compressQuality)
        assertEquals(1, store.data.value.files.size, "no se guarda un PDF más pesado")
        assertTrue(Device.deleted.isNotEmpty())
        rule.onNodeWithTag("mensaje-pdf").assertIsDisplayed()
        assertTrue(textOf("mensaje-pdf").startsWith("Ese PDF ya es ligero"), textOf("mensaje-pdf"))
        Device.compressedSize = 900
        rule.onNodeWithTag("pdf-lista").performScrollToNode(hasTestTag("comprimir"))
        rule.onNodeWithTag("comprimir").performClick()
        rule.waitForIdle()
        assertEquals(2, store.data.value.files.size)

        // Varias fotos a la vez.
        Device.photos = listOf("/tmp/f1.jpg", "/tmp/f2.jpg", "/tmp/f3.jpg")
        rule.onNodeWithTag("pdf-lista").performScrollToNode(hasTestTag("foto-sin-ubicacion"))
        rule.onNodeWithTag("foto-sin-ubicacion").performClick()
        rule.waitForIdle()
        assertEquals(Device.photos, Device.sharedMany)
        rule.onNodeWithTag("mensaje-pdf").assertIsDisplayed()
        assertEquals("3 fotos listas sin ubicación ni datos de la cámara.", textOf("mensaje-pdf"))
    }

    // ---- CyberLab: huellas ----

    @Test fun sha1YMd5ComoJava() {
        for (n in listOf(0, 1, 55, 56, 63, 64, 65, 119, 1000, 1_100_000)) {
            val b = ByteArray(n) { (it * 7 + 3).toByte() }
            assertEquals(javaHex("SHA-1", b), Sha1Stream().also { it.update(b, 0, b.size) }.hex(), "SHA-1 de $n bytes")
            assertEquals(javaHex("MD5", b), Md5Stream().also { it.update(b, 0, b.size) }.hex(), "MD5 de $n bytes")
        }
        assertEquals("a9993e364706816aba3e25717850c26c9cd0d89d", Sha1Stream().also { it.update("abc".encodeToByteArray(), 0, 3) }.hex())
        assertEquals("900150983cd24fb0d6963f7d28e17f72", Md5Stream().also { it.update("abc".encodeToByteArray(), 0, 3) }.hex())
    }

    @Test fun variasHuellasATrozosConProgreso() {
        val b = ByteArray(2_500_000) { (it % 251).toByte() }
        val seen = mutableListOf<Long>()
        val h = MultiHash.bytes(b, chunk = 1_000_000) { seen += it }!!
        assertEquals(listOf(1_000_000L, 2_000_000L, 2_500_000L), seen)
        assertEquals(javaHex("SHA-256", b), h.sha256)
        assertEquals(javaHex("SHA-512", b), h.sha512)
        assertEquals(javaHex("SHA-1", b), h.sha1)
        assertEquals(javaHex("MD5", b), h.md5)
        assertNull(MultiHash.bytes(b, chunk = 1_000_000, cancelled = { true }), "cancelado no da resultado")
        // Desde un archivo, a trozos de 1 MB.
        val f = File.createTempFile("huellas", ".bin").apply { deleteOnExit(); writeBytes(b) }
        val fileSeen = mutableListOf<Long>()
        val fh = MultiHash.file(f.path) { fileSeen += it }!!
        assertEquals(h, fh)
        assertEquals(2_500_000L, fileSeen.last())
        assertTrue(fileSeen.size >= 3, "se lee por partes")
        // Comparar con una huella publicada de cualquiera de los cuatro tipos.
        assertEquals(HashMatch.MATCH, FileHasher.compare(h.sha1, h.sha1.uppercase()))
        assertEquals(HashMatch.MATCH, FileHasher.compare(h.md5, "  " + h.md5))
        assertEquals(HashMatch.MISMATCH, FileHasher.compare(h.md5, "0".repeat(32)))
        assertEquals(HashMatch.INVALID, FileHasher.compare(h.md5, h.sha1), "longitudes distintas")
        assertEquals("SHA-1", FileHasher.guessAlgo(h.sha1)); assertEquals("MD5", FileHasher.guessAlgo(h.md5))
    }

    @Test fun pantallaArchivoConSha1YMd5() {
        val bytes = "contenido de prueba".encodeToByteArray()
        FileIo.picked = listOf(File.createTempFile("cyberlab", ".bin").apply { deleteOnExit(); writeBytes(bytes) }.path)
        rule.setContent { AllThisIosApp(Store(), Screen.CyberLab) }
        rule.onNodeWithText("Archivo").performClick()
        rule.onNodeWithTag("elegir-archivo").performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("huella-md5").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("cyberlab-lista").performScrollToNode(hasTestTag("huella-sha1"))
        assertEquals(javaHex("SHA-1", bytes), textOf("huella-sha1"))
        rule.onNodeWithTag("cyberlab-lista").performScrollToNode(hasTestTag("huella-md5"))
        assertEquals(javaHex("MD5", bytes), textOf("huella-md5"))
        rule.onNodeWithTag("cyberlab-lista").performScrollToNode(hasTestTag("aviso-debiles"))
        assertTrue(textOf("aviso-debiles").contains("SHA-1") && textOf("aviso-debiles").contains("MD5"))
        rule.onNodeWithTag("cyberlab-lista").performScrollToNode(hasTestTag("huella-esperada"))
        rule.onNodeWithTag("huella-esperada").performTextInput(javaHex("MD5", bytes))
        assertTrue(textOf("comparacion").startsWith("Coincide (MD5)"), textOf("comparacion"))
    }

    // ---- CyberLab: diagnóstico ----

    private class FakeChecks(val net: Boolean = true, val dns: Boolean = true, val https: Boolean = true) : DiagChecks {
        val calls = mutableListOf<String>()
        override suspend fun network() = net.also { calls += "red" } to (if (net) "Wi-Fi" else "Sin red")
        override suspend fun dns(host: String) = dns.also { calls += "dns:$host" } to (if (dns) "1 dirección" else "No resuelve")
        override suspend fun https(host: String) = https.also { calls += "https:$host" } to (if (https) "HTTP 200" else "Sin respuesta")
    }

    @Test fun diagnosticoPorPasos() = runBlocking {
        var t = 0L
        val clock = { t += 5; t }
        val ok = FakeChecks()
        val all = ConnectionDiagnosis.run(ok, "www.wikipedia.org", clock)
        assertEquals(listOf(StepState.OK, StepState.OK, StepState.OK), all.map { it.state })
        assertEquals(listOf("red", "dns:www.wikipedia.org", "https:www.wikipedia.org"), ok.calls)
        assertTrue(all.all { it.ms == 5L })
        assertEquals(15L, ConnectionDiagnosis.totalMs(all))
        // Falla el DNS: HTTPS no se comprueba y se da un consejo.
        val noDns = FakeChecks(dns = false)
        val r = ConnectionDiagnosis.run(noDns, "ejemplo.org", clock)
        assertEquals(listOf(StepState.OK, StepState.FAIL, StepState.SKIPPED), r.map { it.state })
        assertFalse(noDns.calls.any { it.startsWith("https") })
        assertTrue(r[1].advice.isNotBlank()); assertNull(r[2].ms)
        val f = ConnectionDiagnosis.findings(r)
        assertEquals(2, f.size)
        assertEquals(Severity.MEDIUM, f[1].severity)
        // Sin red no se pregunta nada más.
        val none = FakeChecks(net = false)
        assertEquals(listOf(StepState.FAIL, StepState.SKIPPED, StepState.SKIPPED), ConnectionDiagnosis.run(none, "ejemplo.org", clock).map { it.state })
        assertEquals(listOf("red"), none.calls)
    }

    @Test fun dominioDelDiagnostico() {
        assertEquals("www.wikipedia.org", ConnectionDiagnosis.host(""))
        assertEquals("ejemplo.org", ConnectionDiagnosis.host("https://ejemplo.org/ruta?x=1"))
        assertNull(ConnectionDiagnosis.host("192.168.1.1"), "no es para comprobar equipos")
        assertNull(ConnectionDiagnosis.host("ejemplo.org:8443"), "sin puertos")
        assertNull(ConnectionDiagnosis.host("localhost"))
    }

    @Test fun diagnosticoConLasFuncionesDelTelefono() = runBlocking {
        NetProbe.fakeInterfaces = listOf(NetInterface("en0", "192.168.1.33", 24, false), NetInterface("en0", "fe80::1", 64, true), NetInterface("utun3", "10.8.0.2", 32, false))
        NetProbe.fakeResolve = { h -> if (h == "www.wikipedia.org") listOf("185.15.58.224", "2a02:ec80::1") else null }
        val heads = mutableListOf<String>()
        NetProbe.fakeHead = { heads += it; 301 }
        val steps = ConnectionDiagnosis.run(PhoneDiagChecks, "www.wikipedia.org")
        assertEquals(listOf(StepState.OK, StepState.OK, StepState.OK), steps.map { it.state })
        assertEquals("Conectado por Wi-Fi y VPN (VPN activa)", steps[0].detail)
        assertEquals("2 direcciones", steps[1].detail)
        assertEquals("Responde (HTTP 301)", steps[2].detail)
        assertEquals(listOf("https://www.wikipedia.org/"), heads, "una sola petición normal")
        NetProbe.fakeInterfaces = listOf(NetInterface("en0", "fe80::1", 64, true))
        assertEquals(StepState.FAIL, ConnectionDiagnosis.run(PhoneDiagChecks, "www.wikipedia.org").first().state)
        NetProbe.fakeInterfaces = listOf(NetInterface("pdp_ip0", "10.20.30.40", 32, false))
        val noName = ConnectionDiagnosis.run(PhoneDiagChecks, "no-existe.example")
        assertEquals(listOf(StepState.OK, StepState.FAIL, StepState.SKIPPED), noName.map { it.state })
        assertEquals("Conectado por datos móviles", noName[0].detail)
    }

    @Test fun pantallaDiagnosticoGuardarYExportarMarkdown() {
        NetProbe.fakeInterfaces = listOf(NetInterface("en0", "192.168.1.33", 24, false))
        NetProbe.fakeResolve = { listOf("185.15.58.224") }
        NetProbe.fakeHead = { 200 }
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.CyberLab) }
        rule.onNodeWithText("Red").performClick()
        rule.onNodeWithTag("diagnostico-host").performTextInput("192.168.1.1")
        rule.onNodeWithTag("diagnosticar").performClick()
        assertTrue(textOf("diagnostico-mensaje").contains("sin IP ni puerto"))
        // Vacío = dominio conocido por defecto.
        rule.onNodeWithTag("diagnostico-host").performTextReplacement("")
        rule.onNodeWithTag("diagnosticar").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("diagnostico-resumen").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(textOf("paso-0-estado").startsWith("Correcto"))
        assertTrue(textOf("paso-2-estado").contains("www.wikipedia.org"))
        assertTrue(textOf("diagnostico-resumen").startsWith("Todo correcto"))
        rule.onNodeWithTag("guardar-diagnostico").performClick()
        val saved = store.data.value.cyberReports.single()
        assertEquals("Diagnóstico de conexión", saved.kind)
        assertTrue(saved.markdown.startsWith("# CyberLab · Diagnóstico de conexión"))
        // Informes: contador y exportar a Markdown.
        rule.onNodeWithTag("cyberlab-lista").performScrollToNode(hasText("Informes"))
        rule.onNodeWithText("Informes").performClick()
        assertTrue(textOf("informes-cuenta").startsWith("1 de 200 informes"))
        rule.onNodeWithTag("informe").performClick()
        rule.onNodeWithTag("exportar-md").performClick()
        val (name, md) = BackupFiles.lastShared!!
        assertTrue(Regex("^cyberlab-diagnostico-de-conexion-\\d{8}-\\d{4}\\.md$").matches(name), name)
        assertEquals(saved.markdown, md)
    }

    @Test fun informesEnMarkdownYLimite() {
        val findings = listOf(
            Finding("Puerto 23 abierto · Telnet", "Texto sin cifrar", Severity.HIGH, true, "Desactívalo"),
            Finding("Certificado *raro*", "Línea 1\nLínea 2", Severity.LOW, false),
        )
        val md = CyberReport.markdown("Puertos", "192.168.1.x", findings, listOf("Nota"), at = 0)
        assertTrue(md.startsWith("# CyberLab · Puertos\n"))
        assertTrue(md.contains("- **Severidad máxima:** Alto"))
        assertTrue(md.contains("## Hallazgos (2)"))
        assertTrue(md.contains("1. **Puerto 23 abierto · Telnet** — Alto · confirmado"))
        assertTrue(md.contains("2. **Certificado \\*raro\\*** — Bajo · indicio"))
        assertTrue(md.contains("   - Línea 1 Línea 2"), "sin saltos que rompan la lista")
        assertTrue(md.contains("   - Recomendación: Desactívalo"))
        assertTrue(md.contains("## Notas\n\n- Nota"))
        assertTrue(md.contains("- **Alcance autorizado:** ${CyberReport.defaultScope}"))
        // Informes de antes (sin Markdown guardado) se leen y se exportan igualmente.
        val old = Json { ignoreUnknownKeys = true }.decodeFromString(CyberSaved.serializer(),
            """{"id":"a","at":1,"kind":"Red","target":"x","severity":"Bajo","text":"Hola ``` mundo"}""")
        assertEquals("", old.markdown)
        assertTrue(old.exportMarkdown().startsWith("# CyberLab · Red\n\n```\nHola ''' mundo\n```"))
        // Hasta 200 y nunca se borra uno antiguo por su cuenta.
        val store = Store()
        val base = (1..CyberHistory.MAX).map { CyberSaved("$it", it.toLong(), "Red", "x", "Bajo", "t") }
        store.update { it.copy(cyberReports = base) }
        assertFalse(CyberHistory.add(store, "Red", "y", findings))
        assertEquals(base, store.data.value.cyberReports)
        assertTrue(CyberHistory.savedMessage(false).contains("200"))
        store.update { it.copy(cyberReports = base.drop(1)) }
        assertTrue(CyberHistory.add(store, "Red", "y", findings))
        assertEquals(CyberHistory.MAX, store.data.value.cyberReports.size)
        assertEquals("y", store.data.value.cyberReports.first().target)
    }

    // ---- IPTV ----

    @Test fun historialDeComprobacionesDeUnCanal() {
        // Un canal guardado antes de haber historial: se lee y su última comprobación pasa a ser la primera.
        val old = Json { ignoreUnknownKeys = true }.decodeFromString(Channel.serializer(),
            """{"name":"Uno","url":"http://tv.example/1.m3u8","lastState":"OK","lastAt":5,"latencyMs":80}""")
        assertTrue(old.history.isEmpty())
        var c = IptvHistory.record(old, ChannelCheck(10, IptvState.NO_ANSWER))
        assertEquals(listOf(ChannelCheck(5, IptvState.OK, 80), ChannelCheck(10, IptvState.NO_ANSWER)), c.history)
        assertEquals(IptvState.NO_ANSWER, c.lastState); assertEquals(10, c.lastAt)
        for (i in 11..30) c = IptvHistory.record(c, ChannelCheck(i.toLong(), IptvState.OK, i.toLong()))
        assertEquals(IptvHistory.max, c.history.size)
        assertEquals((21L..30L).toList(), c.history.map { it.at }, "se quedan las 10 últimas")
        val lines = IptvHistory.lines(c)
        assertEquals(10, lines.size)
        assertTrue(lines.first().endsWith(" · 30 ms"), lines.first())
        assertFalse(lines.any { "tv.example" in it }, "sin la URL")
        // Con el Store, y se conserva al volver a abrir.
        val store = Store()
        val id = store.addPlaylist("Lista", listOf(Channel("Uno", "http://tv.example/1.m3u8")))
        store.setChannelCheck(id, "http://tv.example/1.m3u8", IptvState.OK, 120)
        store.setChannelCheck(id, "http://tv.example/1.m3u8", IptvState.ERROR, -1)
        val h = Store().data.value.playlists.single().channels.single().history
        assertEquals(listOf(IptvState.OK, IptvState.ERROR), h.map { it.state })
        assertEquals(120L, h.first().latencyMs)
    }

    @Test fun enlacesMalLeidosPorElOcr() {
        val ocr = """
            Captura del correo del proveedor
            Lista: hxxp://tv.example/lista.m3u .
            Copia: h t t p s : / / cdn.example/b/index.m3u8,
            Otra: http//tv2.example/c.m3u8 y https:/tv3.example/d.m3u8
            Partida: http://tv4.example/carpeta/
            larga/e.m3u8
            Defang: http://tv5[.]example/f.ts
            (http://tv6.example/g.m3u8)
            Asteriscos: h**ps://tv7.example/h.m3u8
        """.trimIndent()
        assertTrue(IptvOcr.repair(ocr).second)
        val expected = listOf(
            "http://tv.example/lista.m3u", "https://cdn.example/b/index.m3u8", "http://tv2.example/c.m3u8",
            "https://tv3.example/d.m3u8", "http://tv4.example/carpeta/larga/e.m3u8", "http://tv5.example/f.ts", "http://tv6.example/g.m3u8",
            "https://tv7.example/h.m3u8",
        )
        assertEquals(expected, IptvOcr.urls(ocr))
        // «Arreglar» en la revisión deja un enlace por línea.
        val fixed = IptvOcr.fix(ocr).lines()
        assertTrue(fixed.containsAll(expected), fixed.joinToString("\n"))
        // Lo dudoso no se inventa y lo correcto no se toca.
        val r = IptvOcr.urls("Mira http://tv .example/a.m3u8 y httpx://raro.example")
        assertFalse(r.any { it.contains("tv.example/a.m3u8") })
        assertFalse(r.any { it.contains("raro") })
        assertFalse(IptvOcr.repair("Lista https://tv.example/a.m3u8").second)
        // Una lista M3U normal sigue igual.
        val m3u = "#EXTM3U\n#EXTINF:-1,Uno\nhttp://tv.example/1.m3u8"
        assertEquals(m3u, IptvOcr.fix(m3u))
    }
}
