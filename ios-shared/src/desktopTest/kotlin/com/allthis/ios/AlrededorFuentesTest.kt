package com.allthis.ios

import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import com.allthis.ios.data.Chargers
import com.allthis.ios.data.LatLon
import com.allthis.ios.data.NativePlaces
import com.allthis.ios.data.NativeReply
import com.allthis.ios.data.NearbyKind
import com.allthis.ios.data.NearbyPlace
import com.allthis.ios.data.NearbyRepo
import com.allthis.ios.data.NearbySource
import com.allthis.ios.data.Net
import com.allthis.ios.data.NetFail
import com.allthis.ios.data.NetReply
import com.allthis.ios.data.PlaceHit
import com.allthis.ios.data.PlaceSearch
import com.allthis.ios.data.Store
import com.allthis.ios.data.TechLog
import com.allthis.ios.data.await
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** «A mi alrededor» sin resultados en la 0.17.0 (20-dic): de dónde salen los lugares, plazos, motivos de error y estado de la pantalla. */
class AlrededorFuentesTest {
    @get:Rule val rule = createComposeRule()

    private val centro = LatLon(42.8467, -2.6716) // centro público de Vitoria-Gasteiz
    private val rest = setOf(NearbyKind.RESTAURANT)
    private fun lugar(nombre: String, lat: Double = 42.8470, lon: Double = -2.6720) = NearbyPlace("apple/$nombre", "restaurantes", nombre, lat, lon)
    private fun osm(vararg nombres: String) = """{"elements":[${nombres.mapIndexed { i, n -> """{"type":"node","id":$i,"lat":42.8471,"lon":-2.6721,"tags":{"amenity":"restaurant","name":"$n","opening_hours":"24/7"}}""" }.joinToString(",")}]}"""
    /** Lo que contestaban de verdad dos de los tres servidores el 20-dic, con código 200. */
    private val caido = "<?xml version=\"1.0\"?><html><body><p><strong>Error</strong>: runtime error: open64: 2 No such file or directory /opt/osm/db//osm3s_osm_base Unix_Socket::7 </p></body></html>"

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-fuentes").toFile().path)
        TechLog.clear()
        NearbyRepo.retryMs = listOf(0L, 1L, 1L)
        NearbyRepo.fetch = { error("OpenStreetMap no tocaba") }
    }

    @After fun fin() {
        NearbyRepo.fetch = NearbyRepo.realFetch; NearbyRepo.osmMs = NearbyRepo.OSM_MS; NearbyRepo.appleMs = NearbyRepo.APPLE_MS
        NearbyRepo.retryMs = listOf(0L, 4_000L, 10_000L); NativePlaces.reset(); PlaceSearch.answer = { emptyList() }; Net.fake = null
        PlaceSearch.later = null; com.allthis.ios.data.Location.later = null; com.allthis.ios.data.Location.fake = null
        PlaceSearch.cancelled = 0; PlaceSearch.onCancelAnswer = null; NearbyRepo.zoneMs = NearbyRepo.ZONE_MS
    }

    private fun buscar() = runBlocking { NearbyRepo.search(centro, 1000, rest, 1_000L) }

    // ── De dónde salen ──

    @Test fun primeroAppleYSinMolestarAOpenStreetMap() {
        NativePlaces.on = true
        NativePlaces.answer = { _, _, _ -> NativeReply(listOf(lugar("Cerca"), lugar("Fuera del radio", lat = 42.90))) }
        val r = buscar()
        assertEquals(listOf("Cerca"), r.places.map { it.name }) // Apple puede pasarse del radio: se mide aquí
        assertEquals(NearbySource.APPLE, r.source); assertNull(r.error); assertFalse(r.partial)
        assertNull(NearbyRepo.saved()) // lo de Apple no se guarda
        // Cero lugares es una respuesta, no un fallo.
        NativePlaces.answer = { _, _, _ -> NativeReply(emptyList()) }
        buscar().let { assertNull(it.error); assertTrue(it.places.isEmpty()); assertEquals(NearbySource.APPLE, it.source) }
        NativePlaces.answer = { _, _, _ -> NativeReply(listOf(lugar("Uno")), incomplete = true) }
        assertTrue(buscar().partial)
    }

    @Test fun siAppleFallaOTardaSePruebaOpenStreetMap() {
        NativePlaces.on = true; NearbyRepo.appleMs = 50
        NearbyRepo.fetch = { NetReply(osm("De OSM"), 200) }
        val fallos = listOf<suspend () -> NativeReply>({ NativeReply(null, NetFail.OTHER) }, { throw IllegalStateException("x") }, { awaitCancellation() })
        for (f in fallos) {
            NativePlaces.answer = { _, _, _ -> f() }
            var aviso = 0
            val r = runBlocking { NearbyRepo.search(centro, 1000, rest, 1L) { aviso++ } }
            assertEquals("De OSM", r.places.single().name); assertEquals(NearbySource.OSM, r.source); assertEquals(1, aviso)
        }
    }

    // ── OpenStreetMap: motivos y plazos ──

    @Test fun paginaDeErrorConCodigo200NoEsCeroLugares() {
        val pedidos = mutableListOf<String>()
        NearbyRepo.fetch = { u -> pedidos += u; if (u.startsWith(Chargers.SERVERS[2])) NetReply(osm(), 200) else NetReply(caido, 200) }
        buscar().let { assertNull(it.error); assertTrue(it.places.isEmpty()) }
        assertEquals(3, pedidos.size)
        NearbyRepo.fetch = { pedidos += it; NetReply(caido, 200) }
        pedidos.clear()
        assertTrue("no funcionan bien" in otraZona().error!!)
    }

    /** Otra zona: lo guardado antes no la cubre. */
    private fun otraZona() = runBlocking { NearbyRepo.search(LatLon(43.26, -2.93), 1000, rest, 2_000L) }

    @Test fun cadaMotivoDiceLoSuyo() {
        NearbyRepo.fetch = { NetReply(null, null, NetFail.OFFLINE) }
        assertTrue("No hay conexión" in buscar().error!!)
        for (codigo in listOf(406, 429, 502, 504)) { NearbyRepo.fetch = { NetReply(null, codigo) }; assertTrue("saturados" in buscar().error!!, "$codigo") }
        NearbyRepo.fetch = { NetReply(null, null, NetFail.TIMEOUT) }
        assertTrue("saturados" in buscar().error!!)
        NearbyRepo.fetch = { NetReply(null, 404) }
        assertTrue("no funcionan bien" in buscar().error!!)
    }

    @Test fun soloSeRepiteConElQueEstaLleno() {
        val n = mutableMapOf<String, Int>()
        NearbyRepo.fetch = { u ->
            val s = Chargers.SERVERS.first { u.startsWith(it) }; n[s] = (n[s] ?: 0) + 1
            when (s) { Chargers.SERVERS[0] -> if (n[s] == 3) NetReply(osm("A la tercera"), 200) else NetReply(null, 502); Chargers.SERVERS[1] -> NetReply(null, 429); else -> NetReply(caido, 200) }
        }
        assertEquals("A la tercera", buscar().places.single().name)
        assertEquals(listOf(3, 1, 1), Chargers.SERVERS.map { n[it] })
    }

    @Test fun elPlazoEsDeTodaLaConsulta() {
        NearbyRepo.osmMs = 200
        var cortadas = 0
        NearbyRepo.fetch = { try { awaitCancellation() } finally { cortadas++ } }
        val t0 = System.nanoTime()
        assertTrue("saturados" in buscar().error!!)
        assertTrue((System.nanoTime() - t0) / 1_000_000 < 3_000)
        assertEquals(1, cortadas)
    }

    @Test fun cancelarCortaYNoSigueConOtroServidor() = runBlocking {
        val empezada = CompletableDeferred<Unit>(); var pedidos = 0; var cortadas = 0
        NearbyRepo.fetch = { pedidos++; empezada.complete(Unit); try { awaitCancellation() } finally { cortadas++ } }
        val j = launch { NearbyRepo.search(centro, 1000, rest, 1L) }
        empezada.await(); j.cancel(); j.join(); delay(50)
        assertEquals(1, pedidos); assertEquals(1, cortadas)
    }

    /** Servidor de verdad en este PC: códigos, página de error, plazo, corte y sin nadie escuchando. */
    @Test fun laCapaDeRedDistingueLosCasos() = runBlocking {
        val s = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0)
        s.executor = java.util.concurrent.Executors.newCachedThreadPool()
        fun ruta(p: String, codigo: Int, texto: String, espera: Long = 0) = s.createContext(p) { x ->
            Thread.sleep(espera)
            runCatching { val b = texto.encodeToByteArray(); x.sendResponseHeaders(codigo, b.size.toLong()); x.responseBody.use { it.write(b) } }
        }
        ruta("/bien", 200, osm("X")); ruta("/lleno", 502, "lleno"); ruta("/lento", 200, "tarde", 3_000)
        s.start()
        val base = "http://127.0.0.1:${s.address.port}"
        try {
            assertEquals(NetReply(osm("X"), 200), Net.await("$base/bien", 5))
            assertEquals(NetReply(null, 502), Net.await("$base/lleno", 5))
            assertEquals(NetReply(null, null, NetFail.TIMEOUT), Net.await("$base/lento", 1))
            val t0 = System.nanoTime()
            val j = launch { Net.await("$base/lento", 30) }
            delay(200); j.cancel(); j.join()
            assertTrue((System.nanoTime() - t0) / 1_000_000 < 2_000)
        } finally { s.stop(0) }
        assertEquals(NetReply(null, null, NetFail.OFFLINE), Net.await("$base/bien", 2))
    }

    @Test fun elRegistroNoLlevaLaZonaNiLoBuscado() {
        NearbyRepo.fetch = { u -> if (u.startsWith(Chargers.SERVERS[0])) NetReply(null, 502) else NetReply(caido, 200) }
        buscar()
        val t = TechLog.lines().filter { "alrededor" in it }
        assertTrue(t.any { "http-502" in it } && t.any { "http-200 error-servidor" in it }, "$t")
        for (l in t) assertFalse("42" in l.substringAfter("alrededor") || "restaur" in l || "http:" in l || "overpass" in l, l)
    }

    // ── Completar ──

    @Test fun completarJuntaSinRepetirYSiFallaNoQuitaNada() = runBlocking {
        val base = listOf(lugar("Casa Prueba"), lugar("Solo en Apple"))
        NearbyRepo.fetch = { NetReply(osm("CASA PRUEBA", "Solo en OSM"), 200) }
        val r = NearbyRepo.complete(centro, 1000, rest, 1L, base)
        assertEquals(setOf("CASA PRUEBA", "Solo en OSM", "Solo en Apple"), r.places.map { it.name }.toSet())
        assertEquals("24/7", r.places.first { it.name == "CASA PRUEBA" }.hours); assertEquals(NearbySource.BOTH, r.source)
        // Mismo nombre lejos: son dos sitios (una cadena).
        assertEquals(2, NearbyRepo.merge(listOf(lugar("Cadena")), listOf(lugar("Cadena", lat = 42.8500))).size)
        NearbyRepo.fetch = { NetReply(null, 502) }
        val mal = NearbyRepo.complete(LatLon(43.26, -2.93), 1000, rest, 1L, base)
        assertEquals(base, mal.places); assertNotNull(mal.error); assertEquals(NearbySource.APPLE, mal.source)
    }

    // ── Pantalla ──

    private fun hay(t: String) = rule.onAllNodesWithTag(t).fetchSemanticsNodes().isNotEmpty()
    private fun ver(t: String) = rule.onNodeWithTag("cerca-lista").performScrollToNode(hasTestTag(t))
    private fun llega(t: String) = rule.waitUntil(5_000) { runCatching { ver(t); true }.getOrDefault(false) }
    private fun abrirYBuscar() {
        PlaceSearch.answer = { listOf(PlaceHit("Zona", centro)) }
        rule.setContent { AllThisIosApp(Store(), Screen.Nearby) }
        rule.onNodeWithTag("cerca-buscar-zona").performTextInput("Zona")
        rule.onNodeWithTag("cerca-buscar-zona-boton").performScrollTo().performClick()
    }

    /** El fallo de la captura: el error de antes seguía a la vista mientras ponía «Buscando…». */
    @Test fun alVolverABuscarSeQuitaElErrorYAlAcabarSeParaBuscando() {
        var respuesta = CompletableDeferred<NetReply>()
        NearbyRepo.retryMs = listOf(0L)
        NearbyRepo.fetch = { respuesta.await() }
        abrirYBuscar()
        llega("cerca-cancelar"); assertFalse(hay("cerca-estado"))
        respuesta.complete(NetReply(null, 404))
        llega("cerca-estado"); ver("cerca-buscar"); assertFalse(hay("cerca-cancelar"))
        respuesta = CompletableDeferred()
        rule.onNodeWithTag("cerca-buscar").performClick(); llega("cerca-cancelar")
        rule.onNodeWithTag("cerca-buscar").assertTextContains("Buscando…")
        // El aviso va justo encima del transporte (sin lugares mientras busca): se lleva allí la lista para que, si siguiera, esté compuesto (21-dic: antes se
        // bajaba a la atribución, que ahora no sale mientras se busca de nuevo).
        ver("transporte-operador"); assertFalse(hay("cerca-estado")); assertFalse(hay("cerca-fuente"))
        respuesta.complete(NetReply(osm("Al fin"), 200))
        llega("cerca-cuantos"); assertFalse(hay("cerca-estado"))
    }

    @Test fun unFalloInesperadoNoDejaBuscandoParaSiempre() {
        NativePlaces.on = true
        NativePlaces.answer = { _, _, _ -> throw AssertionErrorEnPrueba() }
        NearbyRepo.retryMs = emptyList()
        abrirYBuscar()
        llega("cerca-estado"); ver("cerca-buscar")
        rule.onNodeWithTag("cerca-buscar").assertTextContains("Buscar aquí"); assertFalse(hay("cerca-cancelar"))
    }
    private class AssertionErrorEnPrueba : RuntimeException()

    // ── La zona escrita (21-dic, ejecución 50764906457: no contestó en 16 s y la pantalla no decía nada) ──

    private fun abrirConZona(texto: String = "Zona") {
        rule.setContent { AllThisIosApp(Store(), Screen.Nearby) }
        rule.onNodeWithTag("cerca-buscar-zona").performTextInput(texto)
    }
    private fun pulsarZona() { rule.onNodeWithTag("cerca-buscar-zona-boton").performScrollTo().performClick(); rule.waitForIdle() }
    private fun centroDice(t: String) = rule.onNodeWithTag("cerca-centro").assertTextContains(t, substring = true)

    @Test fun mientrasBuscaLaZonaSeVeYSePuedeCancelar() {
        var respuesta: ((List<PlaceHit>?) -> Unit)? = null
        PlaceSearch.later = { _, cb -> respuesta = cb }
        abrirConZona(); pulsarZona()
        rule.onNodeWithTag("cerca-zona-buscando").assertTextContains("Buscando la zona «Zona»…")
        rule.onNodeWithTag("cerca-zona-cancelar").performClick(); rule.waitForIdle()
        assertEquals(1, PlaceSearch.cancelled)
        assertFalse(hay("cerca-zona-buscando")); llega("cerca-estado")
        rule.onNodeWithTag("cerca-estado").assertTextContains("Búsqueda de la zona cancelada.")
        // iOS puede contestar igual tras cancelar: no cambia nada.
        rule.runOnIdle { respuesta!!(listOf(PlaceHit("Tarde", centro))) }; rule.waitForIdle()
        centroDice("Usa tu ubicación"); assertFalse(hay("cerca-cancelar"))
    }

    @Test fun laZonaQueNoContestaTienePlazoYSePuedeReintentar() {
        var respuesta: ((List<PlaceHit>?) -> Unit)? = null
        NearbyRepo.zoneMs = 300
        PlaceSearch.later = { _, cb -> respuesta = cb }
        abrirConZona(); pulsarZona()
        rule.waitUntil(5_000) { hay("cerca-estado") }
        rule.onNodeWithTag("cerca-estado").assertTextContains("No se ha encontrado la zona en 0 s", substring = true)
        assertEquals(1, PlaceSearch.cancelled); assertFalse(hay("cerca-zona-buscando"))
        rule.runOnIdle { respuesta!!(listOf(PlaceHit("Tarde", LatLon(41.0, 2.0)))) }; rule.waitForIdle()
        centroDice("Usa tu ubicación")
        // Reintento: ahora contesta y se busca ahí.
        PlaceSearch.later = null; PlaceSearch.answer = { listOf(PlaceHit("Zona", centro)) }
        NativePlaces.on = true; NativePlaces.answer = { _, _, _ -> NativeReply(listOf(lugar("Casa Prueba"))) }
        pulsarZona()
        centroDice("Buscando alrededor de: Zona"); assertFalse(hay("cerca-estado"))
        llega("cerca-cuantos"); Thread.sleep(500); rule.waitForIdle(); assertFalse(hay("cerca-estado"))
    }

    @Test fun volverAPulsarCortaLaZonaAnteriorYSuRespuestaTardiaNoCuenta() {
        val respuestas = mutableListOf<(List<PlaceHit>?) -> Unit>()
        PlaceSearch.later = { _, cb -> respuestas += cb }
        NativePlaces.on = true; NativePlaces.answer = { _, _, _ -> NativeReply(listOf(lugar("Casa Prueba"))) }
        abrirConZona(); pulsarZona(); pulsarZona()
        assertEquals(2, respuestas.size); assertEquals(1, PlaceSearch.cancelled)
        rule.runOnIdle { respuestas[0](listOf(PlaceHit("Vieja", LatLon(41.0, 2.0)))) }; rule.waitForIdle()
        centroDice("Usa tu ubicación"); rule.onNodeWithTag("cerca-zona-buscando").assertExists()
        rule.runOnIdle { respuestas[1](listOf(PlaceHit("Nueva", centro))) }; rule.waitForIdle()
        centroDice("Nueva"); assertFalse(hay("cerca-zona-buscando")); llega("cerca-cuantos")
        // Una ya contestada no se cancela.
        assertEquals(1, PlaceSearch.cancelled)
    }

    /**
     * Revisión de Codex: `cancelGeocode` llama al bloque de la petición cancelada, y no se sabe cuándo. Con un doble que lo llama en
     * el acto (con error y con éxito), cancelar, agotar el plazo, volver a pulsar o usar la ubicación no pisan nada ni buscan.
     */
    @Test fun laRespuestaDeUnaZonaCanceladaNoPisaNiBusca() {
        val buscados = java.util.Collections.synchronizedList(mutableListOf<LatLon>())
        NativePlaces.on = true; NativePlaces.answer = { c, _, _ -> buscados += c; NativeReply(listOf(lugar("Casa Prueba"))) }
        val pendientes = mutableListOf<(List<PlaceHit>?) -> Unit>()
        PlaceSearch.later = { _, cb -> pendientes += cb }
        var abierta by androidx.compose.runtime.mutableStateOf(true)
        rule.setContent { if (abierta) AllThisIosApp(Store(), Screen.Nearby) }
        rule.onNodeWithTag("cerca-buscar-zona").performTextInput("Zona")
        for (respuesta in listOf<List<PlaceHit>?>(null, listOf(PlaceHit("Cancelada", LatLon(41.0, 2.0))))) {
            PlaceSearch.onCancelAnswer = { respuesta }
            // «Cancelar»
            pulsarZona(); rule.onNodeWithTag("cerca-zona-cancelar").performClick(); rule.waitForIdle()
            rule.onNodeWithTag("cerca-estado").assertTextContains("Búsqueda de la zona cancelada.")
            centroDice("Usa tu ubicación"); assertFalse(hay("cerca-zona-buscando"))
            // Plazo agotado
            NearbyRepo.zoneMs = 300
            pulsarZona(); rule.waitUntil(5_000) { !hay("cerca-zona-buscando") }
            rule.onNodeWithTag("cerca-estado").assertTextContains("No se ha encontrado la zona en", substring = true)
            centroDice("Usa tu ubicación")
            NearbyRepo.zoneMs = NearbyRepo.ZONE_MS
            // Volver a pulsar: la primera se cancela; queda buscando la segunda.
            pulsarZona(); pulsarZona()
            rule.onNodeWithTag("cerca-zona-buscando").assertExists(); assertFalse(hay("cerca-estado")); centroDice("Usa tu ubicación")
            // La segunda se cancela para la vuelta siguiente (o, en la última, la cortará la ubicación).
            if (respuesta == null) { rule.onNodeWithTag("cerca-zona-cancelar").performClick(); rule.waitForIdle() }
        }
        assertEquals(7, PlaceSearch.cancelled); assertTrue(buscados.isEmpty())
        // Usar la ubicación corta la zona pendiente (que «contesta» con éxito al cancelarse); se busca solo donde estás.
        com.allthis.ios.data.Location.fake = LatLon(42.85, -2.67)
        rule.onNodeWithTag("cerca-ubicacion").performScrollTo().performClick()
        rule.waitUntil(5_000) { buscados.isNotEmpty() }; rule.waitForIdle(); Thread.sleep(200); rule.waitForIdle()
        centroDice("tu ubicación"); assertFalse(hay("cerca-zona-buscando")); assertFalse(hay("cerca-estado"))
        assertEquals(listOf(LatLon(42.85, -2.67)), buscados.toList()); assertEquals(8, PlaceSearch.cancelled)
        // Al salir de la pantalla con una zona pendiente, también se cancela sin tocar nada.
        pulsarZona(); rule.onNodeWithTag("cerca-zona-buscando").assertExists()
        abierta = false; rule.waitForIdle(); Thread.sleep(200); rule.waitForIdle()
        assertEquals(9, PlaceSearch.cancelled); assertEquals(1, buscados.size)
    }

    @Test fun zonaSinResultadosOSinConexionLoDiceYNoSeQuedaBuscando() {
        PlaceSearch.answer = { emptyList() }
        abrirConZona("Inventada"); pulsarZona()
        llega("cerca-estado"); rule.onNodeWithTag("cerca-estado").assertTextContains("No se ha encontrado «Inventada».")
        assertFalse(hay("cerca-zona-buscando"))
        PlaceSearch.answer = { null }
        pulsarZona()
        llega("cerca-estado"); rule.onNodeWithTag("cerca-estado").assertTextContains("No se ha podido buscar la zona (sin conexión).")
        assertFalse(hay("cerca-zona-buscando")); assertEquals(0, PlaceSearch.cancelled)
        // Varias zonas: se ofrecen, sin dejar «Buscando la zona».
        PlaceSearch.answer = { listOf(PlaceHit("Una", centro), PlaceHit("Otra", LatLon(41.0, 2.0))) }
        pulsarZona(); assertEquals(2, rule.onAllNodesWithTag("cerca-zona-opcion").fetchSemanticsNodes().size)
        assertFalse(hay("cerca-zona-buscando")); assertFalse(hay("cerca-estado"))
    }

    @Test fun laAtribucionSoloSaleCuandoHaContestadoUnBuscador() {
        NativePlaces.on = true; NativePlaces.answer = { _, _, _ -> NativeReply(listOf(lugar("Casa Prueba"))) }
        PlaceSearch.answer = { listOf(PlaceHit("Zona", centro)) }
        abrirConZona()
        // Hasta el final de la lista: no hay atribución antes de buscar.
        repeat(8) { rule.onNodeWithTag("cerca-lista").performTouchInput { swipeUp() }; rule.waitForIdle() }
        rule.onNodeWithTag("tarjeta-barik").assertExists(); assertFalse(hay("cerca-fuente"))
        pulsarZona(); llega("cerca-cuantos")
        ver("cerca-fuente"); rule.onNodeWithTag("cerca-fuente").assertTextContains("Lugares de Mapas de Apple", substring = true)
    }

    @Test fun cancelarYUnaRespuestaTardiaNoTocanLaPantalla() {
        val tarde = CompletableDeferred<NativeReply>()
        var n = 0
        NativePlaces.on = true
        // La primera no hace caso a la cancelación: contesta después, como puede pasar con iOS.
        NativePlaces.answer = { _, _, _ -> if (n++ == 0) kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { tarde.await() } else NativeReply(listOf(lugar("Nueva"))) }
        abrirYBuscar()
        llega("cerca-cancelar"); rule.onNodeWithTag("cerca-cancelar").performClick()
        llega("cerca-estado"); rule.onNodeWithTag("cerca-estado").assertTextContains("Búsqueda cancelada.")
        ver("cerca-buscar"); rule.onNodeWithTag("cerca-buscar").performClick()
        llega("cerca-cuantos"); rule.onNodeWithTag("cerca-cuantos").assertTextContains("1 lugar", substring = true)
        tarde.complete(NativeReply(listOf(lugar("Vieja 1"), lugar("Vieja 2")))); rule.waitForIdle()
        llega("cerca-cuantos"); rule.onNodeWithTag("cerca-cuantos").assertTextContains("1 lugar ", substring = true)
        assertFalse(hay("cerca-cancelar"))
    }

    /** Revisión de Codex: la ubicación o la zona que contestan tarde no cambian el sitio ya elegido después. */
    @Test fun ubicacionOZonaTardiasNoCambianElSitio() {
        val buscados = java.util.Collections.synchronizedList(mutableListOf<LatLon>())
        NativePlaces.on = true
        NativePlaces.answer = { c, _, _ -> buscados += c; NativeReply(listOf(lugar("Cerca"))) }
        var ubicacion: ((LatLon?, String?) -> Unit)? = null
        com.allthis.ios.data.Location.later = { cb -> ubicacion = cb }
        val zona = LatLon(43.26, -2.93)
        abrirYBuscar() // «Zona» contesta al momento: se busca en el centro
        llega("cerca-cuantos")
        rule.onNodeWithTag("cerca-ubicacion").performScrollTo().performClick(); rule.waitForIdle()
        // Antes de que llegue la ubicación, la persona elige otra zona.
        PlaceSearch.answer = { listOf(PlaceHit("Bilbao", zona)) }
        rule.onNodeWithTag("cerca-buscar-zona-boton").performScrollTo().performClick(); rule.waitForIdle()
        rule.waitUntil(5_000) { buscados.size == 2 }
        rule.runOnIdle { ubicacion!!(LatLon(40.0, -3.7), null) }
        rule.waitForIdle(); Thread.sleep(100); rule.waitForIdle()
        assertEquals(listOf(centro, zona), buscados.toList())
        rule.onNodeWithTag("cerca-centro").assertTextContains("Bilbao", substring = true)
        // Y al revés: una zona que contesta tarde, con la ubicación ya elegida.
        var respuesta: ((List<PlaceHit>?) -> Unit)? = null
        PlaceSearch.later = { _, cb -> respuesta = cb }
        rule.onNodeWithTag("cerca-buscar-zona-boton").performScrollTo().performClick(); rule.waitForIdle()
        com.allthis.ios.data.Location.later = null; com.allthis.ios.data.Location.fake = LatLon(42.85, -2.67)
        rule.onNodeWithTag("cerca-ubicacion").performScrollTo().performClick()
        rule.waitUntil(5_000) { buscados.size == 3 }
        rule.runOnIdle { respuesta!!(listOf(PlaceHit("Tarde", LatLon(41.0, 2.0)), PlaceHit("Tarde 2", LatLon(41.1, 2.1)))) }
        rule.waitForIdle()
        assertEquals(LatLon(42.85, -2.67), buscados.last()); assertEquals(3, buscados.size)
        assertFalse(hay("cerca-zona-opcion"))
        rule.onNodeWithTag("cerca-centro").assertTextContains("tu ubicación", substring = true)
    }

    @Test fun conAppleDiceLoQueNoSabeYSePuedeCompletar() {
        NativePlaces.on = true
        NativePlaces.answer = { _, _, _ -> NativeReply(listOf(lugar("Casa Prueba"))) }
        abrirYBuscar()
        llega("cerca-cuantos"); llega("cerca-sin-datos")
        ver("cerca-fuente"); rule.onNodeWithTag("cerca-fuente").assertTextContains("Mapas de Apple", substring = true)
        ver("cerca-abierto"); rule.onNodeWithTag("cerca-abierto").performScrollTo().performClick(); rule.waitForIdle()
        llega("cerca-vacio"); ver("cerca-sin-datos"); rule.onNodeWithTag("cerca-sin-datos").assertTextContains("hace falta OpenStreetMap", substring = true)
        NearbyRepo.fetch = { NetReply(osm("Casa Prueba"), 200) }
        ver("cerca-completar"); rule.onNodeWithTag("cerca-completar").performClick()
        llega("cerca-cuantos"); assertFalse(hay("cerca-sin-datos"))
        ver("cerca-fuente"); rule.onNodeWithTag("cerca-fuente").assertTextContains("OpenStreetMap", substring = true)
        // Otro tipo sin volver a buscar: no se dice que no haya, sino que hay que actualizar.
        ver("cerca-tipos"); rule.onNodeWithTag("cerca-tipo-bares").performScrollTo().performClick(); rule.waitForIdle()
        llega("cerca-cambiado")
    }

    /** A 320 y 430 pt, letra al 100 % y 200 %: los avisos nuevos se leen enteros. Con `allthis.capturas.dir`, guarda las imágenes. */
    @Test fun avisosNuevosEnPantallasEstrechasYLetraGrande() {
        var ancho by androidx.compose.runtime.mutableStateOf(320); var letra by androidx.compose.runtime.mutableStateOf(1f)
        NativePlaces.on = true
        NativePlaces.answer = { _, _, _ -> NativeReply(listOf(lugar("Casa Prueba")), incomplete = true) }
        PlaceSearch.answer = { listOf(PlaceHit("Zona", centro)) }
        rule.setContent {
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(1f, letra)) {
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.requiredSize(ancho.dp, 740.dp).testTag("todo")) { AllThisIosApp(Store(), Screen.Nearby) }
            }
        }
        rule.onNodeWithTag("cerca-buscar-zona").performTextInput("Zona")
        rule.onNodeWithTag("cerca-buscar-zona-boton").performScrollTo().performClick()
        llega("cerca-sin-datos")
        for (a in listOf(320, 430)) for (l in listOf(1f, 2f)) {
            ancho = a; letra = l; rule.waitForIdle()
            for (tag in listOf("cerca-estado", "cerca-sin-datos", "cerca-completar", "cerca-fuente")) {
                llega(tag)
                val n = rule.onNodeWithTag(tag).fetchSemanticsNode()
                val caja = rule.onNodeWithTag("todo").fetchSemanticsNode().boundsInRoot
                assertTrue(n.boundsInRoot.left >= caja.left && n.boundsInRoot.right <= caja.right + 1, "$tag a $a pt, letra $l")
                val g = n.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult)
                if (g != null) {
                    val t = ArrayList<androidx.compose.ui.text.TextLayoutResult>().also { g.action!!(it) }.single()
                    for (i in 0 until t.lineCount) assertFalse(t.isLineEllipsized(i), "$tag a $a pt, letra $l")
                    assertEquals(t.layoutInput.text.length, t.getLineEnd(t.lineCount - 1, visibleEnd = true), "$tag a $a pt, letra $l")
                }
                System.getProperty("allthis.capturas.dir")?.let { dir ->
                    val img = rule.onNodeWithTag("todo").captureToImage()
                    val png = org.jetbrains.skia.Image.makeFromBitmap(img.asSkiaBitmap()).encodeToData()!!.bytes
                    java.io.File(dir).mkdirs(); java.io.File(dir, "alrededor_${a}_${(l * 100).toInt()}_$tag.png").writeBytes(png)
                }
            }
        }
    }

    /** Red de verdad, solo con `-Dallthis.red=1`: un punto público de Vitoria. Enseña lo que queda en el registro. */
    @Test fun redReal() {
        if (System.getProperty("allthis.red") != "1") return
        NearbyRepo.fetch = NearbyRepo.realFetch; NearbyRepo.retryMs = listOf(0L, 4_000L, 10_000L)
        val t0 = System.nanoTime()
        val r = buscar()
        println("RED lugares=${r.places.size} parcial=${r.partial} error=${r.error} ${(System.nanoTime() - t0) / 1_000_000_000}s")
        TechLog.lines().filter { "alrededor" in it }.forEach { println("RED $it") }
        assertTrue((System.nanoTime() - t0) / 1_000_000 < NearbyRepo.OSM_MS + 3_000)
        assertTrue(r.error != null || r.places.isNotEmpty())
    }
}
