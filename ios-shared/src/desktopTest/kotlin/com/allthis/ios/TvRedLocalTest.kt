package com.allthis.ios

import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.allthis.ios.adb.AdbLanScan
import com.allthis.ios.adb.DeviceToolsController
import com.allthis.ios.adb.LanScan
import com.allthis.ios.adb.ScanEnd
import com.allthis.ios.adb.TvDevice
import com.allthis.ios.data.BonjourService
import com.allthis.ios.data.NetInterface
import com.allthis.ios.data.NetProbe
import com.allthis.ios.data.Store
import com.allthis.ios.data.TcpOutcome
import com.allthis.ios.ui.searchText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.unit.dp
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Búsqueda de TV por el puerto 5555 en la Wi-Fi (20-dic): atvTools encuentra el Fire Stick de Bruno en 1–2 s y AllThis no, porque
 * solo escuchaba Bonjour y el Fire Stick no se anuncia. Todo con red fingida: en el PC no se toca ninguna red real.
 */
class TvRedLocalTest {
    @get:Rule val rule = createComposeRule()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private fun wifi(ip: String = "192.168.1.10", prefix: Int = 24) = listOf(NetInterface("lo0", "127.0.0.1", 8, false), NetInterface("en0", ip, prefix, false))
    private val tele = "192.168.1.42"
    private val pedidos = Collections.synchronizedList(mutableListOf<Pair<String, Int>>())

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-tv-red").toFile().path)
        NetProbe.fakeInterfaces = wifi(); NetProbe.fakeBrowse = emptyList(); NetProbe.tcpLog.clear()
        NetProbe.fakeTcp = { h, p -> pedidos += h to p; TcpOutcome(h == tele && p == 5555, 3, if (h == tele) null else "Sin respuesta") }
        DeviceToolsController.searchMs = 20_000; DeviceToolsController.listenMs = 0
    }

    @After fun fin() {
        scope.cancel()
        // Las conexiones retenidas se cierran siempre: el límite de sockets es compartido entre pruebas.
        retenidas?.soltar(); retenidas = null
        NetProbe.fakeInterfaces = null; NetProbe.fakeBrowse = null; NetProbe.fakeTcp = null; NetProbe.fakeTcpLater = null; NetProbe.fakeResolve = null
        NetProbe.fakeResolveLater = null; NetProbe.browseFound = null
        DeviceToolsController.searchMs = 20_000; DeviceToolsController.listenMs = 5_000; AdbLanScan.totalMs = 15_000
    }

    private fun espera(que: String, ok: () -> Boolean) {
        val fin = System.nanoTime() + 10_000_000_000
        while (!ok()) { check(System.nanoTime() < fin) { "No ocurre: $que" }; Thread.sleep(5) }
    }
    private fun control(devices: List<TvDevice> = emptyList()) =
        DeviceToolsController(Store().also { st -> st.update { it.copy(tvDevices = devices, tvAutoSearch = true, animationsOn = false) } }, scope)
    private fun hasta(c: DeviceToolsController) = espera("fin de la búsqueda") { c.state.value.searched && !c.state.value.discovering }

    // ── Regresión principal: Fire Stick sin anuncio ──

    @Test fun fireStickSinAnuncioSaleComoCandidato() {
        val c = control()
        c.search(); hasta(c)
        val s = c.state.value
        val f = s.discovered.single()
        assertEquals("Equipo en $tele", f.name); assertTrue(f.portOnly); assertEquals("$tele:5555", f.endpoint.toString())
        assertEquals(LanScan("192.168.1.0/24", 253, 253, 1, ScanEnd.DONE), s.scan)
        // Solo el 5555, a cada IP privada de la subred, una vez, sin la del iPhone ni red/difusión.
        assertEquals(253, pedidos.size); assertTrue(pedidos.all { it.second == 5555 }); assertEquals(253, pedidos.toSet().size)
        assertFalse(("192.168.1.10" to 5555) in pedidos || ("192.168.1.0" to 5555) in pedidos || ("192.168.1.255" to 5555) in pedidos)
        assertEquals("Encontrados: 1", searchText(false, 1, true, s.scan))
    }

    @Test fun conAnuncioEsUnoSoloYConfirmado() {
        NetProbe.fakeBrowse = listOf(BonjourService("adb-firetv", "_adb._tcp.", null, 5555, tele))
        val c = control()
        c.search(); hasta(c)
        val f = c.state.value.discovered.single()
        assertEquals("adb-firetv", f.name); assertFalse(f.portOnly)
    }

    @Test fun elAnuncioQueLlegaDespuesSustituyeAlCandidato() {
        // Misma búsqueda: primero el barrido encuentra el puerto abierto y después llega el anuncio Bonjour con esa dirección.
        DeviceToolsController.listenMs = 5_000
        val c = control()
        c.search(); espera("candidato") { c.state.value.discovered.any { it.portOnly } }
        assertEquals(listOf("Equipo en $tele"), c.state.value.discovered.map { it.name })
        assertTrue(c.state.value.discovering)
        NetProbe.browseFound!!(BonjourService("adb-firetv", "_adb._tcp.", null, 5555, tele))
        val f = c.state.value.discovered.single()
        assertEquals("adb-firetv", f.name); assertFalse(f.portOnly); assertEquals("$tele:5555", f.endpoint.toString())
        c.stopDiscovery()
        // Y con el anuncio ya puesto, el barrido no vuelve a añadir el candidato.
        assertEquals(1, c.state.value.discovered.size)
    }

    @Test fun guardadoComoFavoritoNoSeDuplica() {
        val fav = TvDevice("t1", "Fire Stick salón", tele, favorite = true)
        val c = control(listOf(fav))
        c.search(); hasta(c)
        assertEquals(1, c.state.value.discovered.size)
        assertEquals(com.allthis.ios.adb.Reach.Seen, c.state.value.reach(fav))
        assertEquals(listOf(fav), c.devices) // no se guarda ni se cambia nada solo por encontrarlo
    }

    @Test fun ceroEncontradosLoDiceConLaRed() {
        NetProbe.fakeTcp = { _, _ -> TcpOutcome(false, null, "Sin respuesta") }
        val c = control()
        c.search(); hasta(c)
        assertTrue(c.state.value.discovered.isEmpty())
        val t = searchText(false, 0, true, c.state.value.scan)
        assertTrue("ninguno se anuncia ni tiene abierto el puerto 5555 en 192.168.1.0/24" in t, t)
    }

    @Test fun permisoDeRedLocalNegado() {
        NetProbe.fakeTcp = { _, _ -> TcpOutcome(false, null, "Sin respuesta", localDenied = true) }
        val c = control()
        c.search(); hasta(c)
        assertEquals(ScanEnd.DENIED, c.state.value.scan?.end)
        assertTrue("puede que el acceso a la red local esté bloqueado" in searchText(false, 0, true, c.state.value.scan))
        // Unas pocas rechazadas no son el permiso.
        NetProbe.fakeTcp = { h, _ -> TcpOutcome(false, null, "Sin respuesta", localDenied = h.endsWith(".2")) }
        val d = control(); d.search(); hasta(d)
        assertEquals(ScanEnd.DONE, d.state.value.scan?.end)
    }

    @Test fun sinWifiORedNoPrivadaNoSeBusca() {
        for ((ifs, que) in listOf(emptyList<NetInterface>() to "Wi-Fi", wifi("100.70.1.2", 24) to "privada", wifi("85.1.2.3", 24) to "privada")) {
            NetProbe.fakeInterfaces = ifs; pedidos.clear()
            val c = control(); c.search(); hasta(c)
            assertEquals(ScanEnd.NO_LAN, c.state.value.scan?.end); assertTrue(pedidos.isEmpty())
            assertTrue(que in searchText(false, 0, true, c.state.value.scan), que)
        }
    }

    @Test fun mascarasReales() = runBlocking {
        suspend fun hosts(ip: String, prefix: Int): Pair<LanScan, List<String>> {
            val ips = Collections.synchronizedList(mutableListOf<String>())
            val r = AdbLanScan.run(wifi(ip, prefix), { h, _, _, cb -> ips += h; cb(TcpOutcome(false, null, "Sin respuesta")) }, {}, {})
            return r to ips.sorted()
        }
        hosts("10.0.0.130", 25).let { (r, ips) -> assertEquals("10.0.0.128/25", r.subnet); assertEquals(125, ips.size); assertTrue(ips.all { it.substringAfterLast('.').toInt() in 129..254 }) }
        hosts("192.168.1.5", 30).let { (r, ips) -> assertEquals(listOf("192.168.1.6"), ips); assertEquals(1, r.total) }
        hosts("172.16.5.9", 16).let { (r, ips) -> assertEquals("172.16.5.0/24", r.subnet); assertEquals(253, ips.size); assertTrue("solo se ha buscado en 172.16.5.0/24" in r.note!!) }
    }

    @Test fun enPantallaElCandidatoNoSeDaPorConfirmado() {
        val st = Store().also { s -> s.update { it.copy(tvAutoSearch = true, animationsOn = false) } }
        rule.setContent { AllThisIosApp(st, Screen.DeviceTools) }
        // También en la entrada: un puerto abierto no es un TV confirmado.
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("tv-encontrado-Equipo en $tele").fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithText("sin confirmar hasta conectar", substring = true).onFirst().assertExists()
        rule.onNodeWithTag("tv-ip").performClick()
        rule.waitUntil(10_000) { runCatching { rule.onNodeWithTag("devtools-lista").performScrollToNode(hasTestTag("encontrado-Equipo en $tele")) }; rule.onAllNodesWithTag("encontrado-Equipo en $tele").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("devtools-lista").performScrollToNode(hasTestTag("encontrado-Equipo en $tele"))
        rule.onNodeWithTag("encontrado-Equipo en $tele", useUnmergedTree = true).assertExists()
        rule.onAllNodesWithText("puerto 5555 abierto", substring = true).onFirst().assertTextContains("sin confirmar", substring = true)
        rule.waitUntil(10_000) { rule.onAllNodesWithText("Encontrados: 1").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("devtools-lista").performScrollToNode(hasTestTag("anadir-conectar-Equipo en $tele"))
    }

    /** A 320 y 430 pt con letra al 100 y 200 %: el aviso del candidato y el estado se leen enteros, sin cortarse. */
    @Test fun textosEnPantallasEstrechasYLetraGrande() {
        var ancho by androidx.compose.runtime.mutableStateOf(320); var letra by androidx.compose.runtime.mutableStateOf(1f)
        val st = Store().also { s -> s.update { it.copy(tvAutoSearch = true, animationsOn = false) } }
        rule.setContent {
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(1f, letra)) {
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.requiredSize(ancho.dp, 740.dp).testTag("todo")) { AllThisIosApp(st, Screen.DeviceTools) }
            }
        }
        rule.onNodeWithTag("tv-ip").performClick()
        rule.waitUntil(10_000) { runCatching { rule.onNodeWithTag("devtools-lista").performScrollToNode(hasTestTag("busqueda-estado")) }; rule.onAllNodesWithText("Encontrados: 1").fetchSemanticsNodes().isNotEmpty() }
        for (a in listOf(320, 430)) for (l in listOf(1f, 2f)) {
            ancho = a; letra = l; rule.waitForIdle()
            for (tag in listOf("busqueda-estado", "encontrado-Equipo en $tele")) {
                rule.onNodeWithTag("devtools-lista").performScrollToNode(hasTestTag(tag))
                val caja = rule.onNodeWithTag("todo").fetchSemanticsNode().boundsInRoot
                val n = rule.onNodeWithTag(tag).fetchSemanticsNode()
                assertTrue(n.boundsInRoot.left >= caja.left && n.boundsInRoot.right <= caja.right + 1, "$tag a $a pt, letra $l")
                val textos = rule.onAllNodesWithText(if (tag == "busqueda-estado") "Encontrados" else "puerto 5555 abierto", substring = true).fetchSemanticsNodes()
                for (t in textos) t.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult)?.let { g ->
                    val r = ArrayList<androidx.compose.ui.text.TextLayoutResult>().also { g.action!!(it) }.single()
                    for (i in 0 until r.lineCount) assertFalse(r.isLineEllipsized(i), "$tag a $a pt, letra $l")
                    assertEquals(r.layoutInput.text.length, r.getLineEnd(r.lineCount - 1, visibleEnd = true), "$tag a $a pt, letra $l")
                }
                System.getProperty("allthis.capturas.dir")?.let { dir ->
                    val img = rule.onNodeWithTag("todo").captureToImage()
                    java.io.File(dir).mkdirs()
                    java.io.File(dir, "tv5555_${a}_${(l * 100).toInt()}_${tag.substringBefore(' ')}.png").writeBytes(org.jetbrains.skia.Image.makeFromBitmap(img.asSkiaBitmap()).encodeToData()!!.bytes)
                }
            }
        }
    }

    // ── Cancelación, respuestas tardías y sockets acotados ──

    private class Retenidas {
        val esperando = Collections.synchronizedList(mutableListOf<Pair<String, (TcpOutcome) -> Unit>>())
        val maximo = AtomicInteger()
        fun soltar(ok: (String) -> Boolean = { false }) {
            val l = synchronized(esperando) { esperando.toList().also { esperando.clear() } }
            l.forEach { (h, cb) -> cb(TcpOutcome(ok(h), 1, null)) }
        }
    }
    private var retenidas: Retenidas? = null
    private fun retener(): Retenidas = Retenidas().also { r ->
        retenidas = r
        NetProbe.fakeTcp = null
        NetProbe.fakeTcpLater = { h, _, cb -> r.esperando += h to cb; r.maximo.accumulateAndGet(AdbLanScan.inFlight, ::maxOf) }
    }

    @Test fun pararYRespuestasTardiasNoTocanNada() {
        val r = retener()
        val c = control()
        c.search(); espera("primeras conexiones") { r.esperando.size == AdbLanScan.CONCURRENCY }
        assertTrue(c.state.value.scan!!.running)
        c.stopDiscovery()
        assertEquals(ScanEnd.CANCELLED, c.state.value.scan?.end); assertFalse(c.state.value.discovering)
        // Con la búsqueda parada no se empiezan más, y lo que contesta tarde (aunque sea la tele) se descarta.
        Thread.sleep(100); assertEquals(AdbLanScan.CONCURRENCY, r.esperando.size)
        r.soltar { it.endsWith(".1") || it.endsWith(".2") }
        Thread.sleep(100)
        assertTrue(c.state.value.discovered.isEmpty()); assertEquals(0, c.state.value.scan?.done)
        assertEquals(0, AdbLanScan.inFlight)
        assertTrue("parada" in searchText(false, 0, true, c.state.value.scan))
    }

    @Test fun reiniciarNoSuperaElLimiteDeSockets() {
        val r = retener()
        val c = control()
        c.search(); espera("primera tanda") { r.esperando.size == AdbLanScan.CONCURRENCY }
        // Buscar otra vez con las conexiones de antes aún abiertas: no se abre ninguna más hasta que terminen.
        c.search(); Thread.sleep(150)
        assertEquals(AdbLanScan.CONCURRENCY, r.esperando.size)
        r.soltar()
        // Ahora, la búsqueda nueva y solo ella.
        while (c.state.value.discovering && c.state.value.scan?.running == true) { r.soltar { it == tele }; Thread.sleep(5) }
        hasta(c)
        assertTrue(r.maximo.get() <= AdbLanScan.CONCURRENCY, "${r.maximo.get()}")
        assertEquals(listOf("Equipo en $tele"), c.state.value.discovered.map { it.name })
    }

    @Test fun plazoGlobal() {
        AdbLanScan.totalMs = 200
        val r = retener()
        val c = control()
        val t0 = System.nanoTime()
        c.search(); hasta(c)
        assertTrue((System.nanoTime() - t0) / 1_000_000 < 3_000)
        assertEquals(ScanEnd.TIMEOUT, c.state.value.scan?.end)
        assertTrue("No dio tiempo" in searchText(false, 0, true, c.state.value.scan))
        r.soltar()
        // Las que se cancelaron sin llegar a abrirse devuelven su permiso: no queda ninguno perdido y otra búsqueda funciona.
        espera("permisos devueltos") { AdbLanScan.inFlight == 0 }
        AdbLanScan.totalMs = 15_000; NetProbe.fakeTcpLater = null; NetProbe.fakeTcp = { h, _ -> TcpOutcome(h == tele, 1, null) }
        c.search(); hasta(c)
        assertEquals(ScanEnd.DONE, c.state.value.scan?.end)
    }

    @Test fun anuncioYResolucionTardiosDeOtraBusquedaNoCuentan() {
        // El anuncio solo trae el nombre: la IP llega al resolverlo, cuando esa búsqueda ya se ha parado o hay otra.
        val pendientes = Collections.synchronizedList(mutableListOf<(List<String>?) -> Unit>())
        NetProbe.fakeBrowse = listOf(BonjourService("adb-viejo", "_adb._tcp.", "viejo.local.", 5555))
        NetProbe.fakeResolveLater = { _, cb -> pendientes += cb }
        NetProbe.fakeTcp = { _, _ -> TcpOutcome(false, null, "Sin respuesta") }
        val c = control()
        c.search(); c.stopDiscovery()
        pendientes.removeAt(0)(listOf("192.168.1.77"))
        assertTrue(c.state.value.discovered.isEmpty())
        c.search(); NetProbe.fakeBrowse = emptyList(); c.search()
        pendientes.removeAt(0)(listOf("192.168.1.77"))
        hasta(c)
        assertTrue(c.state.value.discovered.isEmpty(), "${c.state.value.discovered}")
        // La de la búsqueda en curso sí cuenta.
        NetProbe.fakeBrowse = listOf(BonjourService("adb-nuevo", "_adb._tcp.", "nuevo.local.", 5555))
        DeviceToolsController.listenMs = 2_000
        c.search(); pendientes.removeAt(0)(listOf("192.168.1.78"))
        assertEquals(listOf("adb-nuevo"), c.state.value.discovered.map { it.name })
        c.stopDiscovery()
    }

    @Test fun progresoEnPantalla() {
        val r = retener()
        val c = control()
        c.search(); espera("primera tanda") { r.esperando.size == AdbLanScan.CONCURRENCY }
        r.soltar(); espera("progreso") { (c.state.value.scan?.done ?: 0) >= AdbLanScan.CONCURRENCY }
        val t = searchText(true, 0, false, c.state.value.scan)
        assertTrue(t.startsWith("Buscando: anuncios y puerto 5555 en 192.168.1.0/24 (") && t.endsWith(" de 253 direcciones)…"), t)
        c.stopDiscovery(); r.soltar()
        assertEquals("Aún no se ha buscado.", searchText(false, 0, false, null))
    }
}
