package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.BonjourService
import com.allthis.ios.data.CyberInventory
import com.allthis.ios.data.CyberSaved
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.Http
import com.allthis.ios.data.HttpReply
import com.allthis.ios.data.IcmpKind
import com.allthis.ios.data.IcmpOutcome
import com.allthis.ios.data.LanDevice
import com.allthis.ios.data.LanInventory
import com.allthis.ios.data.Net
import com.allthis.ios.data.NetInterface
import com.allthis.ios.data.NetLab
import com.allthis.ios.data.NetProbe
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.QrDevice
import com.allthis.ios.data.Store
import com.allthis.ios.data.TcpOutcome
import com.allthis.ios.data.UndoCenter
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** CyberLab conserva lo escrito y lo terminado tras un bloqueo o al cambiar de pestaña, nunca lo secreto, y no deja análisis a medias como si estuvieran enteros (26-dic). */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class BloqueoRedTest {
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-red").toFile().path); UndoCenter.reset(); NodeLock.lockAll(); Biometrics.available = "Face ID"; Biometrics.succeed = true; limpia(); LanInventory.bonjourMs = 0; NetProbe.fakeInterfaces = listOf(NetInterface("en0", "192.168.1.23", 24, false)); Net.fake = { null }; Http.fullHandler = { _, _, _, _ -> HttpReply(0, null) } }
    @After fun luego() { limpia(); LanInventory.bonjourMs = 10_000 }
    private fun limpia() { NetLab.reset(); NetProbe.fakeInterfaces = null; NetProbe.fakeTcp = null; NetProbe.fakeTcpLater = null; NetProbe.fakeBrowse = null; NetProbe.fakeResolve = null; NetProbe.fakeResolveLater = null; NetProbe.fakeTls = null; NetProbe.slowTls = null; NetProbe.fakeHead = null; Http.fullHandler = null; Http.slowFull = null; Http.handler = null; Net.fake = null; QrDevice.slow = null; QrDevice.toScan = null; FileIo.picked = emptyList(); FileIo.slowPick = null; NetLab.holdEcho = false; com.allthis.ios.data.NvdCve.window.clear(); com.allthis.ios.data.Device.deleted.clear() }
    private fun con(espera: Int = 0, f: (com.allthis.ios.data.AppData) -> com.allthis.ios.data.AppData = { it }) = Store().also { s -> s.update { f(it.copy(animationsOn = false, hapticsOn = false, lockOn = true, lockAfterSeconds = espera)) } }
    private fun en(s: Store, prueba: SkikoComposeUiTest.() -> Unit) = enUnHilo { runSkikoComposeUiTest(Size(390f, 9000f), Density(1f, 1f)) { setContent { AllThisIosApp(s, Screen.CyberLab) }; waitForIdle(); prueba() } }
    private fun SkikoComposeUiTest.hay(tag: String) = onAllNodesWithTag(tag).fetchSemanticsNodes().size
    private fun SkikoComposeUiTest.dice(t: String) = onAllNodesWithText(t, substring = true).fetchSemanticsNodes().size
    private fun SkikoComposeUiTest.escrito(tag: String) = onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.EditableText].text
    private fun SkikoComposeUiTest.texto(tag: String) = onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString { it.text }
    private fun SkikoComposeUiTest.toca(tag: String) { onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick); waitForIdle() }
    private fun SkikoComposeUiTest.chip(t: String) { onNode(hasText(t) and androidx.compose.ui.test.hasClickAction()).performSemanticsAction(SemanticsActions.OnClick); waitForIdle() }
    private fun SkikoComposeUiTest.pestana(t: String) { onNode(hasText(t) and hasAnyAncestor(hasTestTag("pestanas"))).performSemanticsAction(SemanticsActions.OnClick); waitForIdle() }
    private fun SkikoComposeUiTest.elegido(t: String) = onAllNodes(isSelected() and hasText(t)).fetchSemanticsNodes().size
    private fun SkikoComposeUiTest.vuelve() { onNodeWithContentDescription("Volver").performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.escribe(vararg v: Pair<String, String>) = v.forEach { (tag, t) -> onNodeWithTag(tag).performTextReplacement(t); waitForIdle() }
    private fun SkikoComposeUiTest.siguen(vararg v: Pair<String, String>) = v.forEach { (tag, t) -> assertEquals(1, hay(tag), "no está $tag"); assertEquals(t, escrito(tag), tag) }
    private fun SkikoComposeUiTest.hasta(que: String, si: () -> Boolean) = runCatching { waitUntil(timeoutMillis = 10_000) { si() } }.getOrElse { throw AssertionError("no llega: $que. Se ve: " + onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).fetchSemanticsNodes().takeLast(25).joinToString(" | ") { n -> n.config[SemanticsProperties.Text].joinToString { it.text.take(60) } }) }.also { waitForIdle() }
    private fun SkikoComposeUiTest.sale(entre: () -> Unit = {}) {
        Biometrics.succeed = false; runOnIdle { Biometrics.background!!.invoke() }; waitForIdle(); assertEquals(1, hay("bloqueo")); entre(); waitForIdle()
        Biometrics.succeed = true; runOnIdle { Biometrics.foreground!!.invoke() }; waitForIdle(); assertEquals(0, hay("bloqueo"))
    }
    private val red = "Red"; private val wifi = "Mi Wi-Fi"; private val consultas = "Consultas"; private val util = "Utilidades"; private val enlaces = "URL y QR"; private val archivo = "Archivo"; private val informes = "Informes"
    private fun paso() = SELLO

    // ───────────── Lo escrito ─────────────

    @Test fun loEscritoSigue() {
        val porPestana = listOf(
            red to listOf("diagnostico-host" to "www.ejemplo.com", "dns-nombre" to "ejemplo.com", "latencia-host" to "ejemplo.com:80", "tls-host" to "ejemplo.com", "ip-equipo" to "192.168.1.20"),
            wifi to listOf("ping-host" to "192.168.1.1", "traza-host" to "1.1.1.1", "wol-mac" to "00:11:32:AA:BB:CC", "wol-ip" to "192.168.1.20"),
            consultas to listOf("doh-nombre" to "ejemplo.com", "rdap-consulta" to "ejemplo.com", "cabeceras-url" to "ejemplo.com", "cve-producto" to "openssh", "cve-version" to "9.6"),
            util to listOf("subred-entrada" to "192.168.1.10/24"))
        en(con()) {
            for ((p, campos) in porPestana) { pestana(p); escribe(*campos.toTypedArray()); sale(); assertEquals(1, elegido(p)); siguen(*campos.toTypedArray()) }
            for ((p, campos) in porPestana) { pestana(p); siguen(*campos.toTypedArray()) }
            pestana(util); com.allthis.ios.data.Decoders.Kind.entries.last().label.let { k -> chip(k); sale(); assertEquals(1, elegido(k)) }; toca("subred-calcular"); assertEquals(1, hay("subred-red")); sale(); assertEquals(1, hay("subred-red"))
            pestana(consultas); chip("MX"); chip(com.allthis.ios.data.Doh.Provider.entries.last().label); sale(); assertEquals(1, elegido("MX")); assertEquals(1, elegido(com.allthis.ios.data.Doh.Provider.entries.last().label))
            pestana(red); chip("HTTP"); sale(); assertEquals(1, elegido("HTTP"))
        }
    }

    private fun SkikoComposeUiTest.puesto(tag: String) = onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.ToggleableState] == androidx.compose.ui.state.ToggleableState.On

    @Test fun opcionesDelGeneradorSiguen() {
        en(con()) {
            val antes = puesto("evitar-ambiguos"); toca("evitar-ambiguos"); toca("clase-symbols"); sale(); assertEquals(!antes, puesto("evitar-ambiguos")); assertEquals(false, puesto("clase-symbols"))
            chip("Frase de palabras"); val may = puesto("mayuscula"); val num = puesto("numero"); toca("mayuscula"); toca("numero"); sale(); assertEquals(!may, puesto("mayuscula")); assertEquals(!num, puesto("numero"))
        }
    }

    /** Las opciones del generador siguen; la contraseña generada, la que se comprueba y lo que se pega para descifrar, no. */
    @Test fun loSecretoNoSeRecuerda() {
        en(con()) {
            toca("longitud-mas"); toca("clase-symbols".takeIf { hay(it) == 1 } ?: "evitar-ambiguos"); toca("generar"); escribe("comprobar" to "hola1234"); assertEquals(1, hay("contrasena"))
            sale(); assertEquals("21", texto("longitud")); assertEquals(0, hay("contrasena")); siguen("comprobar" to "")
            chip("Frase de palabras"); toca("palabras-mas"); toca("generar"); sale(); assertEquals("6", texto("palabras")); assertEquals(0, hay("contrasena"))
            pestana(util); escribe("decod-entrada" to "aG9sYQ==", "hashid-entrada" to "5f4dcc3b5aa765d61d8327deb882cf99"); toca("decod-decodificar"); assertEquals(1, hay("decod-salida")); sale(); siguen("decod-entrada" to "", "hashid-entrada" to ""); assertEquals(0, hay("decod-salida"))
        }
    }

    /** Una dirección con usuario y clave no se recuerda en ningún campo donde se puede pegar. */
    @Test fun direccionesConClave() {
        for (mala in listOf("https://ana:secreta@ejemplo.com/", "ana:secreta@ejemplo.com", "ejemplo.com/?token=abc")) en(con()) { for ((p, campos) in listOf(red to listOf("diagnostico-host", "dns-nombre", "latencia-host", "tls-host", "ip-equipo"), wifi to listOf("ping-host", "traza-host"), consultas to listOf("doh-nombre", "rdap-consulta", "cabeceras-url"))) { pestana(p); campos.forEach { escribe(it to mala) }; siguen(*campos.map { it to mala }.toTypedArray()); sale(); siguen(*campos.map { it to "" }.toTypedArray()) } }
    }

    @Test fun enlaces() {
        var llega: (() -> Unit)? = null; QrDevice.slow = { llega = it }
        en(con()) {
            pestana(enlaces); escribe("url" to "https://ejemplo.com/a"); toca("inspeccionar"); assertEquals(1, hay("informe-url")); sale(); siguen("url" to "https://ejemplo.com/a"); assertEquals(1, hay("informe-url"))
            // Con una clave dentro, no se recuerda.
            escribe("url" to "https://ana:secreta@ejemplo.com/"); toca("inspeccionar"); assertEquals(1, hay("informe-url")); sale(); siguen("url" to ""); assertEquals(0, hay("informe-url"))
            // El de una foto que llega con la app bloqueada se ve al volver, aunque lleve clave; al volver a bloquear, ya no.
            QrDevice.toScan = "https://ana:secreta@ejemplo.com/"; toca("qr-foto"); sale { llega!!() }; siguen("url" to "https://ana:secreta@ejemplo.com/"); assertEquals(1, hay("informe-url")); sale(); siguen("url" to "")
            // Lo escrito después de pedirla gana.
            QrDevice.toScan = "https://otro.com/"; toca("qr-foto"); escribe("url" to "https://mio.com/"); runOnIdle { llega!!() }; waitForIdle(); siguen("url" to "https://mio.com/")
            toca("qr-foto"); sale(); escribe("url" to "https://mio.com/b"); runOnIdle { llega!!() }; waitForIdle(); siguen("url" to "https://mio.com/b")
        }
    }

    @Test fun huellaDeUnArchivo() {
        val f = java.io.File.createTempFile("huella", ".txt").also { it.writeText("hola") }; FileIo.picked = listOf(f.path); var llega: (() -> Unit)? = null; FileIo.slowPick = { llega = it }
        en(con()) {
            pestana(archivo); toca("elegir-archivo"); sale { llega!!() }; hasta("la huella") { hay("huella") == 1 }; escribe("huella-esperada" to "abc", "nombre-archivo" to "a.txt"); sale(); assertEquals(1, hay("huella")); siguen("huella-esperada" to "abc", "nombre-archivo" to "a.txt"); assertEquals(0, hay("progreso-huella")); assertTrue(f.path in com.allthis.ios.data.Device.deleted, "la copia temporal se borra")
            // Con varias elegidas se lee la primera y se borran todas; si ya se salió, también.
            com.allthis.ios.data.Device.deleted.clear(); FileIo.picked = listOf(f.path, "tmp/b.txt"); toca("elegir-archivo"); runOnIdle { llega!!() }; hasta("borrarlas") { com.allthis.ios.data.Device.deleted.toSet() == setOf(f.path, "tmp/b.txt") }; com.allthis.ios.data.Device.deleted.clear()
            FileIo.picked = listOf("tmp/no-existe.txt"); toca("elegir-archivo"); runOnIdle { llega!!() }; waitForIdle(); assertEquals(1, dice("No se pudo leer el archivo.")); assertEquals(listOf("tmp/no-existe.txt"), com.allthis.ios.data.Device.deleted.toList()); com.allthis.ios.data.Device.deleted.clear()
            FileIo.picked = listOf(f.path, "tmp/b.txt"); toca("elegir-archivo"); vuelve(); runOnIdle { llega!!() }; waitForIdle(); assertEquals(setOf(f.path, "tmp/b.txt"), com.allthis.ios.data.Device.deleted.toSet())
        }; f.delete()
    }

    /** Un archivo grande se sigue leyendo con la app bloqueada, y al volver se ve por dónde va y se puede cancelar. */
    @Test fun huellaEnMarcha() {
        val f = java.io.File.createTempFile("grande", ".bin").also { it.writeBytes(ByteArray(3_000_000)) }; FileIo.picked = listOf(f.path); val sigue = java.util.concurrent.CountDownLatch(1)
        com.allthis.ios.data.AppDisk.beforeRead = { p -> if (p == f.path) sigue.await(20, java.util.concurrent.TimeUnit.SECONDS) }
        try { en(con()) {
            pestana(archivo); toca("elegir-archivo"); assertEquals(1, hay("cancelar-huella")); val antes = texto("progreso-texto"); assertTrue(" de " in antes, antes); sale(); assertEquals(1, hay("cancelar-huella")); assertEquals(antes, texto("progreso-texto")); FileIo.picked = listOf("tmp/otro.txt"); com.allthis.ios.data.Device.deleted.clear()
            toca("cancelar-huella"); sigue.countDown(); hasta("cancelar") { hay("cancelar-huella") == 0 }; assertEquals(0, hay("huella")); assertEquals("Cancelado.", texto("mensaje-cyberlab")); assertEquals(listOf(f.path), com.allthis.ios.data.Device.deleted.toList()); sale(); assertEquals("Cancelado.", texto("mensaje-cyberlab"))
        } } finally { sigue.countDown(); com.allthis.ios.data.AppDisk.beforeRead = null; f.delete() }
    }

    // ───────────── Consultas: terminan aunque se bloquee ─────────────

    /** Las respuestas de «Consultas» dicen de quién son, aunque se esté escribiendo otro nombre. */
    @Test fun consultasConSuNombre() {
        val esperan = mutableListOf<() -> Unit>(); Http.slowFull = { esperan += it }
        Http.fullHandler = { _, u, _, _ -> if ("nvd" in u) HttpReply(200, """{"totalResults":1,"vulnerabilities":[{"cve":{"id":"CVE-2026-1","published":"2026-01-01T00:00:00.000","descriptions":[{"lang":"en","value":"Ejemplo"}]}}]}""".encodeToByteArray()) else if ("dns" in u) HttpReply(200, txt.encodeToByteArray()) else HttpReply(200, ByteArray(0)) }; val s = con()
        en(s) {
            fun SkikoComposeUiTest.contesta() { while (esperan.isNotEmpty()) { runOnIdle { esperan.removeAt(0)() }; waitForIdle() } }
            pestana(consultas); escribe("doh-nombre" to "uno.com"); chip("TXT"); toca("doh-consultar"); escribe("doh-nombre" to "dos.com"); contesta(); assertEquals(1, hay("doh-registro")); assertEquals("Consultado: uno.com", texto("doh-de")); sale(); assertEquals("Consultado: uno.com", texto("doh-de"))
            // Revisar el correo de otro no deja debajo los registros del primero.
            toca("doh-correo"); assertEquals(0, hay("doh-registro")); assertEquals("Consultado: dos.com", texto("doh-de")); contesta(); assertEquals(1, hay("guardar-correo"))
            escribe("cabeceras-url" to "http://uno.com"); toca("cabeceras-comprobar"); assertEquals(1, hay("cabeceras-mensaje")); sale(); assertEquals(1, hay("cabeceras-mensaje"))
            escribe("cabeceras-url" to "uno.com/a?token=abc"); toca("cabeceras-comprobar"); sale(); assertEquals("Comprobando…", texto("cabeceras-comprobar")); escribe("cabeceras-url" to "dos.com"); contesta(); assertEquals(1, hay("cabeceras-nota")); assertEquals("Consultado: https://uno.com/a", texto("cabeceras-de")); toca("guardar-cabeceras"); assertEquals("https://uno.com/a", s.data.value.cyberReports.first().target); assertTrue(s.data.value.cyberReports.none { "abc" in it.text || "abc" in it.markdown })
            // El resultado sigue tras un bloqueo, sin la clave de la dirección.
            sale(); assertEquals(1, hay("cabeceras-nota")); assertEquals("Consultado: https://uno.com/a", texto("cabeceras-de")); assertEquals(0, dice("abc"))
            escribe("cve-producto" to "openssh"); toca("cve-buscar"); val buscando = texto("cve-buscar"); sale(); assertEquals(buscando, texto("cve-buscar"), "sigue buscando"); escribe("cve-producto" to "nginx"); hasta("la lista") { contesta(); hay("cve-item") >= 1 }; assertNotEquals(buscando, texto("cve-buscar")); assertEquals("Consultado: openssh", texto("cve-de")); val total = texto("cve-total"); assertTrue(total.isNotBlank()); sale(); assertEquals(total, texto("cve-total")); assertTrue(hay("cve-item") >= 1); assertEquals(1, hay("cve-total")); assertEquals("Consultado: openssh", texto("cve-de"))
            val libre = texto("ipv6-comprobar"); toca("ipv6-comprobar"); val mirando = texto("ipv6-comprobar"); assertNotEquals(libre, mirando); sale(); assertEquals(mirando, texto("ipv6-comprobar")); hasta("IPv4 e IPv6") { contesta(); texto("ipv6-comprobar") == libre }; assertEquals(1, hay("ipv6-resumen")); sale(); assertEquals(1, hay("ipv6-resumen"))
            Http.fullHandler = { _, _, _, _ -> HttpReply(404, null) }; escribe("rdap-consulta" to "uno.com"); toca("rdap-consultar"); escribe("rdap-consulta" to "dos.com"); contesta(); assertEquals(1, hay("rdap-mensaje")); assertEquals("Consultado: uno.com", texto("rdap-de")); sale(); assertEquals(1, hay("rdap-mensaje")); assertEquals("Consultado: uno.com", texto("rdap-de"))
        }
    }

    /** Al salir de CyberLab no se hace la segunda pregunta de ninguna consulta. */
    @Test fun alSalirNoPregunta() {
        val esperan = mutableListOf<() -> Unit>(); Http.slowFull = { esperan += it }; Http.fullHandler = { _, u, _, _ -> if ("dns" in u) HttpReply(200, txt.encodeToByteArray()) else HttpReply(405, null) }
        for ((campo, v, boton) in listOf(Triple("doh-nombre", "ejemplo.com", "doh-correo"), Triple("cabeceras-url", "ejemplo.com", "cabeceras-comprobar"), Triple("doh-nombre", "", "ipv6-comprobar"))) { esperan.clear(); Http.log.clear()
            en(con()) { pestana(consultas); escribe(campo to v); toca(boton); val n = Http.log.size; assertTrue(n >= 1, boton); vuelve(); esperan.toList().forEach { r -> runOnIdle { r() }; waitForIdle() }; assertEquals(n, Http.log.size, boton) } }
    }

    /** Salir a media búsqueda de CVE devuelve las peticiones que no se hicieron: al volver a entrar se puede buscar. */
    @Test fun salirDeCveNoGastaElLimite() {
        val esperan = mutableListOf<() -> Unit>(); Http.slowFull = { esperan += it }; val s = con()
        for (contestadas in 0..2) { com.allthis.ios.data.NvdCve.window.clear(); esperan.clear(); Http.log.clear(); Http.fullHandler = { _, _, _, _ -> HttpReply(200, """{"totalResults":5000,"vulnerabilities":[]}""".encodeToByteArray()) }
            en(s) { pestana(consultas); escribe("cve-producto" to "openssh"); toca("cve-buscar"); assertEquals(1, Http.log.size); repeat(contestadas) { runOnIdle { esperan.removeAt(0)() }; waitForIdle() }; val n = Http.log.size; assertEquals(1 + contestadas, n); vuelve(); esperan.toList().forEach { r -> runOnIdle { r() }; waitForIdle() }; assertEquals(n, Http.log.size) }
            // Quedan 5 menos las hechas.
            assertEquals(0L, com.allthis.ios.data.NvdCve.window.tryAcquire(com.allthis.ios.data.Store.now(), 4 - contestadas)); assertTrue(com.allthis.ios.data.NvdCve.window.tryAcquire(com.allthis.ios.data.Store.now(), 1) > 0) }
    }

    /** Certificado de ejemplo, autofirmado (el de ToolsParityUiTest). */
    private val cert = java.util.Base64.getDecoder().decode("MIIB6TCCAY6gAwIBAgIUa17WsYTD9RWdp6yRWD8dVFJRcvEwCgYIKoZIzj0EAwIwMTEVMBMGA1UEAwwMZWplbXBsby50ZXN0MRgwFgYDVQQKDA9QcnVlYmFzIEFsbFRoaXMwHhcNMjYxMjA4MDEwNjUyWhcNMzYxMjA1MDEwNjUyWjAxMRUwEwYDVQQDDAxlamVtcGxvLnRlc3QxGDAWBgNVBAoMD1BydWViYXMgQWxsVGhpczBZMBMGByqGSM49AgEGCCqGSM49AwEHA0IABAa0sqEkEzhDZ0JMHpR7+vseGXW7tFY+WrC2x/4fo+mqRNogRzFAToA5EoPtMox+wI92IsG6sd723e7MjDryrLejgYMwgYAwHQYDVR0OBBYEFLQJJdd1+pD0j2yKRwEdztUX88JoMB8GA1UdIwQYMBaAFLQJJdd1+pD0j2yKRwEdztUX88JoMA8GA1UdEwEB/wQFMAMBAf8wLQYDVR0RBCYwJIIMZWplbXBsby50ZXN0gg4qLmVqZW1wbG8udGVzdIcEwKgBCjAKBggqhkjOPQQDAgNJADBGAiEAt+lHWD/n411yq9hTdkwA70n0+Id46375eb5WUtPrH+ICIQDDB5+0aJX08WvvAC+BVUpCtZv+ArdBE6YffKXferyeTQ==")
    private val txt = """{"Status":0,"AD":false,"Answer":[{"name":"ejemplo.com","type":16,"TTL":300,"data":"v=spf1 -all"}]}"""

    @Test fun consultaDnsYCorreo() {
        val esperan = mutableListOf<() -> Unit>(); Http.fullHandler = { _, _, _, _ -> HttpReply(200, txt.encodeToByteArray()) }; val s = con()
        en(s) {
            pestana(consultas); escribe("doh-nombre" to "ejemplo.com"); chip("TXT"); Http.slowFull = { esperan += it }; toca("doh-consultar"); sale { esperan.removeAt(0)() }; hasta("los registros") { hay("doh-registro") == 1 }; assertTrue("1 registros" in texto("doh-estado")); sale(); assertEquals(1, hay("doh-registro"))
            Http.slowFull = null; toca("doh-correo"); hasta("el correo") { hay("guardar-correo") == 1 }; sale(); assertEquals(1, hay("guardar-correo"))
            chip("MX"); toca("doh-consultar"); hasta("ninguno") { dice("MX: sin registros.") == 1 }; sale(); assertEquals(1, dice("MX: sin registros.")); chip("TXT"); toca("doh-correo"); hasta("el correo otra vez") { hay("guardar-correo") == 1 }
            // El informe es del dominio que se miró, aunque se esté escribiendo otro.
            escribe("doh-nombre" to "otro.com"); toca("guardar-correo"); assertEquals("ejemplo.com", s.data.value.cyberReports.first().target)
            // Al salir de la pantalla, no sigue preguntando tipo a tipo, aunque entre medias se bloqueara.
            chip("Todos"); Http.log.clear(); Http.slowFull = { esperan += it }; toca("doh-consultar"); assertEquals(1, Http.log.size); sale(); assertEquals("Consultando…", texto("doh-consultar")); vuelve(); esperan.removeAt(0)(); waitForIdle(); assertEquals(1, Http.log.size)
        }
    }

    @Test fun otrasConsultas() {
        val esperan = mutableListOf<() -> Unit>(); Http.slowFull = { esperan += it }
        Http.fullHandler = { _, u, _, _ -> if ("rdap" in u) HttpReply(200, """{"objectClassName":"domain","ldhName":"EJEMPLO.COM","status":["active"]}""".encodeToByteArray()) else HttpReply(200, "{}".encodeToByteArray()) }
        en(con()) {
            fun SkikoComposeUiTest.contesta() { while (esperan.isNotEmpty()) esperan.removeAt(0)() }
            pestana(consultas); escribe("rdap-consulta" to "ejemplo.com"); toca("rdap-consultar"); assertEquals(1, esperan.size); sale(); assertEquals("Consultando…", texto("rdap-consultar")); pestana(util); contesta(); waitForIdle(); pestana(consultas); hasta("el dueño") { hay("rdap-nombre") == 1 }; sale(); assertEquals(1, hay("rdap-nombre"))
            escribe("cabeceras-url" to "ejemplo.com"); toca("cabeceras-comprobar"); sale { contesta() }; hasta("la nota") { hay("cabeceras-nota") + hay("cabeceras-mensaje") == 1 }; sale(); assertEquals(1, hay("cabeceras-nota") + hay("cabeceras-mensaje"))
            escribe("cve-producto" to "openssh"); toca("cve-buscar"); sale { contesta() }; hasta("contestar") { contesta(); hay("cve-mensaje") + hay("cve-total") >= 1 }; sale(); assertTrue(hay("cve-mensaje") + hay("cve-total") >= 1)
        }
    }

    /** Lo que contesta tarde es de lo que se preguntó: no se enseña debajo de otro nombre. */
    @Test fun respuestaDeOtroNombre() {
        val dns = mutableListOf<(List<String>?) -> Unit>(); NetProbe.fakeResolveLater = { _, r -> dns += r }; NetProbe.fakeTls = { _, _ -> null }; val tls = mutableListOf<() -> Unit>(); NetProbe.slowTls = { tls += it }
        en(con()) {
            pestana(red); escribe("dns-nombre" to "uno.com"); toca("resolver"); escribe("dns-nombre" to "dos.com"); runOnIdle { dns[0](listOf("10.0.0.1")) }; waitForIdle(); assertEquals(0, hay("dns-resultado"))
            toca("resolver"); sale { dns[1](listOf("10.0.0.2")) }; assertEquals("10.0.0.2", texto("dns-resultado")); sale(); assertEquals("Consultado: dos.com", texto("dns-de")); assertEquals("10.0.0.2", texto("dns-resultado"))
            // También si entre la pregunta y el cambio se bloqueó.
            escribe("dns-nombre" to "uno.com"); toca("resolver"); sale(); escribe("dns-nombre" to "dos.com"); runOnIdle { dns[2](listOf("10.0.0.3")) }; waitForIdle(); assertEquals(0, hay("dns-resultado"))
            escribe("tls-host" to "tres.com"); toca("comprobar-tls"); sale(); escribe("tls-host" to "dos.com"); runOnIdle { tls.removeAt(0)() }; waitForIdle(); assertEquals(0, hay("tls-mensaje"))
            escribe("tls-host" to "uno.com"); toca("comprobar-tls"); escribe("tls-host" to "dos.com"); runOnIdle { tls[0]() }; waitForIdle(); assertEquals(0, hay("tls-mensaje")); toca("comprobar-tls"); sale { tls[1]() }; assertEquals("No se pudo conectar.", texto("tls-mensaje")); sale(); assertEquals("Consultado: dos.com", texto("tls-de")); assertEquals("No se pudo conectar.", texto("tls-mensaje"))
            escribe("dns-nombre" to "a b"); toca("resolver"); assertEquals(0, hay("dns-de")); escribe("tls-host" to "a b"); toca("comprobar-tls"); assertEquals(0, hay("tls-de"))
            NetProbe.slowTls = null; NetProbe.fakeTls = { _, _ -> com.allthis.ios.data.TlsRaw(listOf(cert), false, "autofirmado") }; escribe("tls-host" to "uno.com"); toca("comprobar-tls"); hasta("el certificado") { hay("tls-emisor") == 1 }; sale(); assertEquals(1, hay("tls-emisor"))
        }
    }

    // ───────────── Análisis: se paran, se dice y no se queda nada a medias ─────────────

    @Test fun pingYRuta() {
        NetLab.fakeEcho = { h, ttl -> if (ttl == 64) IcmpOutcome(IcmpKind.REPLY, h, 5) else IcmpOutcome(IcmpKind.TTL_EXCEEDED, "10.0.0.$ttl", 5) }
        en(con()) {
            pestana(wifi); escribe("ping-host" to "192.168.1.1"); mainClock.autoAdvance = false; onNodeWithTag("ping-iniciar").performSemanticsAction(SemanticsActions.OnClick); mainClock.advanceTimeBy(1_500); assertEquals(1, hay("ping-parar")); val n = hay("ping-linea"); assertTrue(n in 1..3); mainClock.autoAdvance = true
            sale(); assertEquals(1, hay("ping-iniciar")); assertEquals(n, hay("ping-linea")); assertTrue(paso() in texto("ping-resumen"), texto("ping-resumen"))
            toca("ping-iniciar"); mainClock.advanceTimeBy(20_000); hasta("acabar") { hay("ping-iniciar") == 1 && "enviados" in texto("ping-resumen") }; val fin = texto("ping-resumen"); val m = hay("ping-linea"); sale(); assertEquals(fin, texto("ping-resumen")); assertEquals(m, hay("ping-linea")); pestana(red); pestana(wifi); assertEquals(m, hay("ping-linea"))
            // El consejo de «no contestan a propósito» es para un ping entero, no para uno parado, ni siquiera al escribir otro nombre.
            val eco0 = NetLab.fakeEcho; NetLab.fakeEcho = { _, _ -> IcmpOutcome(IcmpKind.TIMEOUT) }; mainClock.autoAdvance = false; onNodeWithTag("ping-iniciar").performSemanticsAction(SemanticsActions.OnClick); mainClock.advanceTimeBy(1_500); assertTrue(hay("ping-linea") >= 1); assertEquals(0, hay("ping-consejo")); mainClock.autoAdvance = true; sale(); assertEquals(0, hay("ping-consejo")); escribe("ping-host" to "192.168.1.2"); assertEquals(0, hay("ping-consejo"))
            toca("ping-iniciar"); mainClock.advanceTimeBy(20_000); hasta("el consejo") { hay("ping-consejo") == 1 }; sale(); assertEquals(1, hay("ping-consejo")); NetLab.fakeEcho = eco0
            // Un encendido a distancia: lo que se dijo sigue.
            escribe("wol-mac" to "00:11:32:AA:BB:CC"); toca("wol-mio"); sale(); toca("wol-enviar"); assertTrue("Marca primero" in texto("wol-resultado"), "el permiso no se recuerda"); assertEquals(1, hay("wol-resultado")); sale(); assertEquals(1, hay("wol-resultado"))
            // Una ruta a medias.
            val eco = NetLab.fakeEcho; NetLab.fakeEcho = { _, _ -> IcmpOutcome(IcmpKind.TIMEOUT) }; NetLab.fakeReverse = { null }; escribe("traza-host" to "1.1.1.1"); NetLab.holdEcho = true; toca("traza-iniciar"); assertEquals(1, hay("traza-parar")); sale(); assertEquals(1, hay("traza-iniciar")); assertTrue(paso() in texto("traza-resumen")); NetLab.holdEcho = false; NetLab.fakeEcho = eco
            toca("traza-iniciar"); mainClock.advanceTimeBy(60_000); hasta("la ruta") { hay("traza-iniciar") == 1 && hay("traza-resumen") == 1 }; val k = hay("traza-salto"); assertTrue(k > 0); sale(); assertEquals(k, hay("traza-salto")); assertEquals(1, hay("traza-resumen"))
        }
    }

    @Test fun puertosYLatencia() {
        val espera = mutableListOf<(TcpOutcome) -> Unit>(); NetProbe.fakeTcpLater = { _, _, r -> espera += r }
        en(con()) {
            pestana(red); escribe("ip-equipo" to "192.168.1.20"); toca("equipo-propio"); toca("comprobar-puertos"); runOnIdle { espera.removeAt(0)(TcpOutcome(true, 3, null)) }; waitForIdle(); assertEquals(1, hay("cancelar-puertos")); sale(); assertEquals(1, hay("comprobar-puertos")); assertTrue(paso() in texto("puertos-mensaje")); assertEquals(1, hay("puerto-abierto")); assertEquals("Equipo comprobado: 192.168.1.20", texto("puertos-equipo")); assertEquals(0, hay("guardar-puertos"), "a medias no se guarda")
            // Uno que no contesta, a medias: no se dice que el equipo esté apagado. Entero, sí.
            espera.clear(); toca("equipo-propio"); toca("comprobar-puertos"); runOnIdle { espera.removeAt(0)(TcpOutcome(false, null, "Sin respuesta")) }; waitForIdle(); sale(); assertTrue("Comprobados 1 de" in texto("puertos-mensaje")); assertEquals(0, hay("puerto-abierto")); assertEquals(0, hay("puertos-sin-respuesta"))
            NetProbe.fakeTcpLater = null; NetProbe.fakeTcp = { _, _ -> TcpOutcome(false, null, "Sin respuesta") }; toca("equipo-propio"); toca("comprobar-puertos"); mainClock.advanceTimeBy(60_000); hasta("los puertos") { hay("puertos-sin-respuesta") == 1 }; sale(); assertEquals(1, hay("puertos-sin-respuesta")); NetProbe.fakeTcp = null; NetProbe.fakeTcpLater = { _, _, r -> espera += r }
            // El permiso se vuelve a confirmar tras un bloqueo.
            toca("comprobar-puertos"); assertTrue("Marca primero" in texto("puertos-mensaje"))
            espera.clear(); escribe("latencia-host" to "192.168.1.1:80"); toca("medir"); runOnIdle { espera.removeAt(0)(TcpOutcome(true, 7, null)) }; waitForIdle(); sale(); assertEquals(1, hay("medir")); assertTrue(paso() in texto("latencia-mensaje")); assertEquals(1, hay("muestras"))
            NetProbe.fakeTcpLater = null; NetProbe.fakeTcp = { _, _ -> TcpOutcome(true, 7, null) }; toca("medir"); mainClock.advanceTimeBy(10_000); hasta("medir") { hay("latencia-resumen") == 1 }; sale(); assertEquals(1, hay("latencia-resumen")); assertEquals("Medido: 192.168.1.1:80 (TCP)", texto("latencia-de"))
            toca("equipo-propio"); toca("comprobar-puertos"); mainClock.advanceTimeBy(60_000); hasta("los puertos") { hay("guardar-puertos") == 1 }; sale(); assertEquals(1, hay("guardar-puertos")); assertTrue("Terminado" in texto("puertos-mensaje"))
            // Uno entero y después otro cortado: el segundo tampoco se puede guardar.
            NetProbe.fakeTcp = null; NetProbe.fakeTcpLater = { _, _, r -> espera += r }; espera.clear(); toca("equipo-propio"); toca("comprobar-puertos"); runOnIdle { espera.removeAt(0)(TcpOutcome(true, 3, null)) }; waitForIdle(); sale(); assertEquals(1, hay("puerto-abierto")); assertEquals(0, hay("guardar-puertos"), "el segundo quedó a medias"); NetProbe.fakeTcpLater = null; NetProbe.fakeTcp = { _, _ -> TcpOutcome(true, 7, null) }
            NetProbe.fakeResolve = { listOf("10.0.0.1") }; NetProbe.fakeHead = { 200 }; toca("diagnosticar"); hasta("el diagnóstico") { hay("diagnostico-resumen") == 1 }; sale(); assertEquals(1, hay("diagnostico-resumen")); assertEquals(1, hay("paso-0"))
        }
    }

    @Test fun diagnosticoParado() {
        val dns = mutableListOf<(List<String>?) -> Unit>(); NetProbe.fakeResolveLater = { _, r -> dns += r }
        en(con()) { pestana(red); toca("diagnosticar"); assertEquals(1, hay("cancelar-diagnostico")); sale(); assertEquals(1, hay("diagnosticar")); assertTrue(paso() in texto("diagnostico-mensaje")) }
    }

    private val aparatos = CyberInventory("192.168.1.0/24", 5, listOf(LanDevice(ip = "192.168.1.40", firstSeen = 1, lastSeen = 5)))

    @Test fun inventario() {
        val espera = mutableListOf<(TcpOutcome) -> Unit>(); NetLab.fakeEcho = { _, _ -> IcmpOutcome(IcmpKind.TIMEOUT) }; NetProbe.fakeTcpLater = { _, _, r -> espera += r }; val s = con { it.copy(cyberInventory = aparatos) }
        en(s) {
            pestana(wifi); toca("aparato"); escribe("alias-aparato" to "Tele"); sale(); siguen("alias-aparato" to "Tele"); toca("guardar-alias"); assertEquals("Tele", s.data.value.cyberInventory.devices.single().alias)
            toca("inventario-mi-red"); toca("analizar-wifi"); assertEquals(1, hay("cancelar-inventario")); sale(); assertEquals(1, hay("analizar-wifi")); assertTrue(paso() in texto("inventario-mensaje")); assertEquals(aparatos.at, s.data.value.cyberInventory.at, "lo que quedó a medias no se guarda"); assertEquals(1, hay("aparato"))
            toca("analizar-wifi"); assertTrue("Marca primero" in texto("inventario-mensaje"))
            NetProbe.fakeTcpLater = null; NetProbe.fakeTcp = { h, _ -> TcpOutcome(h.endsWith(".40") || h.endsWith(".41"), 3, null) }; toca("inventario-mi-red"); toca("analizar-wifi"); hasta("los aparatos") { "2 aparatos" in texto("inventario-mensaje") }; val nuevos = dice("NUEVO"); assertNotEquals(0, nuevos); sale(); assertEquals(2, hay("aparato")); assertEquals(nuevos, dice("NUEVO")); toca("guardar-inventario"); s.data.value.cyberReports.first().text.let { t -> assertTrue("en el último inventario" !in t, "lleva los avisos del análisis, no el resumen de siempre: $t") }; assertTrue("2 aparatos" in texto("inventario-mensaje"))
        }
    }

    /** Un análisis de otra red que se para no cambia de red la lista guardada. */
    @Test fun inventarioDeOtraRed() {
        val s = con { it.copy(cyberInventory = aparatos) }; NetProbe.fakeInterfaces = listOf(NetInterface("en0", "192.168.7.23", 24, false)); NetLab.fakeGateways = listOf("192.168.7.1"); NetLab.fakeEcho = { _, _ -> IcmpOutcome(IcmpKind.TIMEOUT) }; NetProbe.fakeTcpLater = { _, _, _ -> }
        en(s) { pestana(wifi); toca("inventario-mi-red"); toca("analizar-wifi"); assertEquals(1, hay("cancelar-inventario")); sale(); assertTrue(paso() in texto("inventario-mensaje")); toca("guardar-inventario"); assertEquals("Red 192.168.1.x", s.data.value.cyberReports.first().target)
            NetProbe.fakeTcpLater = null; NetProbe.fakeTcp = { h, _ -> TcpOutcome(h == "192.168.7.1", 3, null) }; toca("inventario-mi-red"); toca("analizar-wifi"); hasta("el router") { dice("· router") == 1 }; sale(); assertEquals(1, dice("· router")); toca("guardar-inventario"); assertEquals("Red 192.168.7.x", s.data.value.cyberReports.first().target)
            // Se repite y se corta: lo que se ve es la lista guardada, sin señalar el router del análisis anterior.
            NetProbe.fakeTcp = null; NetProbe.fakeTcpLater = { _, _, _ -> }; toca("inventario-mi-red"); toca("analizar-wifi"); assertEquals(1, hay("cancelar-inventario")); sale(); assertEquals(1, hay("aparato")); assertEquals(0, dice("· router")) }
    }

    @Test fun bonjourConBloqueo() {
        NetProbe.fakeBrowse = listOf(BonjourService("Impresora", "_ipp._tcp"))
        en(con()) { pestana(red); toca("buscar-bonjour"); if (hay("parar-bonjour") == 1) { val n = NetProbe.browseStops; sale(); assertEquals(n + 1, NetProbe.browseStops); assertEquals(1, hay("buscar-bonjour")); assertEquals(1, hay("bonjour")); assertTrue(paso() in texto("bonjour-mensaje")) } else throw AssertionError("acabó antes de tiempo")
            toca("buscar-bonjour"); assertEquals(0, hay("bonjour-mensaje")); toca("parar-bonjour"); sale(); pestana(wifi); pestana(red); assertEquals(1, hay("bonjour")); assertEquals(0, hay("bonjour-mensaje")) }
    }

    /** Con «Volver a bloquear tras…» la pantalla no se tapa, pero iOS corta la red igual: cada análisis se para, lo dice y se puede repetir. */
    @Test fun salirDeLaAppSinBloqueoTambienPara() {
        NetProbe.fakeTcpLater = { _, _, _ -> }; NetProbe.fakeResolveLater = { _, _ -> }; NetProbe.fakeBrowse = emptyList(); NetLab.fakeEcho = { _, _ -> IcmpOutcome(IcmpKind.TIMEOUT) }; NetLab.fakeReverse = { null }; NetLab.holdEcho = true
        en(con(300)) {
            fun para(inicia: String, cancela: String, mensaje: String) {
                toca(inicia); assertEquals(1, hay(cancela), inicia); runOnIdle { Biometrics.background!!.invoke() }; waitForIdle(); assertEquals(0, hay("bloqueo")); runOnIdle { Biometrics.foreground!!.invoke() }; waitForIdle()
                assertEquals(0, hay("bloqueo")); assertEquals(1, hay(inicia), inicia); assertEquals(0, hay(cancela), inicia); assertTrue(paso() in texto(mensaje), inicia)
            }
            pestana(red); para("diagnosticar", "cancelar-diagnostico", "diagnostico-mensaje"); para("buscar-bonjour", "parar-bonjour", "bonjour-mensaje")
            escribe("latencia-host" to "192.168.1.1:80"); para("medir", "cancelar-latencia", "latencia-mensaje"); escribe("ip-equipo" to "192.168.1.20"); toca("equipo-propio"); para("comprobar-puertos", "cancelar-puertos", "puertos-mensaje"); para("medir", "cancelar-latencia", "latencia-mensaje")
            pestana(wifi); escribe("ping-host" to "192.168.1.1"); para("ping-iniciar", "ping-parar", "ping-resumen")
            // También al mirar otra pestaña: se para y lo dice al volver.
            toca("ping-iniciar"); assertEquals(1, hay("ping-parar")); pestana(red); pestana(wifi); assertEquals(1, hay("ping-iniciar")); assertTrue(paso() in texto("ping-resumen"))
            escribe("traza-host" to "1.1.1.1"); para("traza-iniciar", "traza-parar", "traza-resumen"); toca("inventario-mi-red"); para("analizar-wifi", "cancelar-inventario", "inventario-mensaje")
        }
    }

    /** Parar y volver a buscar antes de los 15 segundos: el reloj de la primera no corta la segunda. */
    @Test fun bonjourDosVeces() {
        NetProbe.fakeBrowse = listOf(BonjourService("Impresora", "_ipp._tcp"))
        en(con()) { pestana(red); mainClock.autoAdvance = false
            fun pulsa(t: String) { onNodeWithTag(t).performSemanticsAction(SemanticsActions.OnClick); mainClock.advanceTimeBy(100) }
            pulsa("buscar-bonjour"); mainClock.advanceTimeBy(10_000); pulsa("parar-bonjour"); pulsa("buscar-bonjour"); mainClock.advanceTimeBy(7_000); assertEquals(1, hay("parar-bonjour")); mainClock.advanceTimeBy(10_000); assertEquals(1, hay("buscar-bonjour")); assertEquals(1, hay("bonjour")) }
    }

    @Test fun informeAbierto() {
        en(con { it.copy(cyberReports = listOf(CyberSaved(id = "a", at = 1, kind = "Prueba", target = "x", severity = "Info", text = "contenido del informe"))) }) { pestana(informes); toca("informe"); assertEquals(1, dice("contenido del informe")); sale(); assertEquals(1, dice("contenido del informe")) }
    }
    private companion object { const val SELLO = "Se paró al bloquearse la app o salir de aquí" }
}
