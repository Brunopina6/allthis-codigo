package com.allthis.ios

import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.assertCountEquals
import kotlin.test.assertFalse
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.allthis.ios.data.LatLon
import com.allthis.ios.data.NearbyFilter
import com.allthis.ios.data.NearbyKind
import com.allthis.ios.data.NearbyList
import com.allthis.ios.data.NearbyOsm
import com.allthis.ios.data.NearbyPlace
import com.allthis.ios.data.NearbyRepo
import com.allthis.ios.data.NearbySnapshot
import com.allthis.ios.data.OpenState
import com.allthis.ios.data.OpeningHours
import com.allthis.ios.data.PlaceHit
import com.allthis.ios.data.PlaceSearch
import com.allthis.ios.data.NetFail
import com.allthis.ios.data.NetReply
import com.allthis.ios.data.Store
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDateTime
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A mi alrededor (17-dic): horario, tipos, radio, filtros, caché sin conexión y la pantalla. Datos ficticios, sin red. */
class AMiAlrededorTest {
    @get:Rule val rule = createComposeRule()

    // Vitoria-Gasteiz (plaza de la Virgen Blanca), solo como punto de prueba.
    private val centro = LatLon(42.8467, -2.6727)
    private val lunes10 = LocalDateTime(2026, 12, 14, 10, 0)

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-cerca").toFile().path)
    }

    @After fun red() { NearbyRepo.fetch = NearbyRepo.realFetch; PlaceSearch.answer = { emptyList() } }

    private fun resp(f: suspend (String) -> String?): suspend (String) -> NetReply = { u -> f(u)?.let { NetReply(it, 200) } ?: NetReply(null, null, NetFail.OFFLINE) }
    private fun osm(vararg els: String) = """{"version":0.6,"elements":[${els.joinToString(",")}]}"""
    private fun nodo(id: Int, lat: Double, lon: Double, tags: String) = """{"type":"node","id":$id,"lat":$lat,"lon":$lon,"tags":{$tags}}"""

    // ── Horario ──

    @Test fun horarioDeOpenStreetMap() {
        assertEquals(OpenState.OPEN, OpeningHours.state("24/7", lunes10))
        assertEquals(OpenState.OPEN, OpeningHours.state("Mo-Fr 09:00-14:00,17:00-20:00", lunes10))
        assertEquals(OpenState.CLOSED, OpeningHours.state("Mo-Fr 09:00-14:00,17:00-20:00", lunes10.copyAt(15, 0)))
        assertEquals(OpenState.CLOSED, OpeningHours.state("Sa-Su 10:00-14:00", lunes10))
        // La última regla manda: abierto toda la semana menos el lunes.
        assertEquals(OpenState.CLOSED, OpeningHours.state("Mo-Su 10:00-22:00; Mo off", lunes10))
        // Pasada la medianoche: el domingo 22:00-02:00 sigue abierto el lunes a la 1:00.
        assertEquals(OpenState.OPEN, OpeningHours.state("Su 22:00-02:00", lunes10.copyAt(1, 0)))
        assertEquals(OpenState.OPEN, OpeningHours.state("Fr-Mo 08:00-12:00", lunes10))
        // Lo que no se entiende es «no se sabe», nunca «cerrado».
        listOf("", "Mo-Fr 09:00-14:00; PH off", "sunrise-sunset", "Jan-Mar Mo 10:00-12:00", "abierto por la mañana", "Mo 25:99-30:00").forEach {
            assertEquals(OpenState.UNKNOWN, OpeningHours.state(it, lunes10), it)
        }
    }

    private fun LocalDateTime.copyAt(h: Int, m: Int) = LocalDateTime(date, kotlinx.datetime.LocalTime(h, m))

    // ── Lectura de OpenStreetMap ──

    @Test fun leeLugaresYTipos() {
        val text = osm(
            nodo(1, 42.8470, -2.6730, "\"amenity\":\"atm\",\"operator\":\"Banco de ejemplo\""),
            nodo(2, 42.8480, -2.6740, "\"amenity\":\"pharmacy\",\"name\":\"Farmacia de prueba\",\"opening_hours\":\"24/7\""),
            nodo(3, 42.8490, -2.6750, "\"amenity\":\"bank\",\"atm\":\"yes\",\"name\":\"Oficina\""),
            nodo(4, 42.8500, -2.6760, "\"amenity\":\"bench\""),
            """{"type":"way","id":5,"center":{"lat":42.851,"lon":-2.677},"tags":{"amenity":"parking","fee":"no"}}""",
        )
        val l = assertNotNull(NearbyOsm.parse(text))
        assertEquals(listOf("cajeros", "farmacias", "cajeros", "aparcamientos"), l.map { it.kind })
        assertEquals("Banco de ejemplo", l[0].operator)
        // Cajero sin nombre: se ve su banco.
        assertEquals("Banco de ejemplo", l[0].title)
        assertEquals(false, l[3].fee)
        assertNull(NearbyOsm.parse("<html>error</html>"))
        assertNull(NearbyOsm.parse("""{"elements":[],"remark":"runtime error: timeout"}"""))
        assertEquals(emptyList(), NearbyOsm.parse(osm()))
        val q = NearbyOsm.query(centro, 50_000, setOf(NearbyKind.ATM))
        assertTrue("around:10000," in q && "amenity\"=\"atm" in q, q)
        assertTrue("around:200," in NearbyOsm.query(centro, 10, setOf(NearbyKind.ATM)))
    }

    // ── Lista: radio, distancia, filtros ──

    @Test fun listaPorDistanciaYFiltros() {
        val cerca = NearbyPlace("a", "farmacias", "Cerca", 42.8470, -2.6727, hours = "24/7", wheelchair = "yes")
        val medio = NearbyPlace("b", "farmacias", "Medio", 42.8500, -2.6727, hours = "Sa 10:00-12:00")
        val lejos = NearbyPlace("c", "farmacias", "Lejos", 42.8700, -2.6727)
        val otro = NearbyPlace("d", "cajeros", "Cajero", 42.8468, -2.6727)
        val all = listOf(lejos, medio, cerca, otro)
        val f = NearbyFilter(kinds = setOf(NearbyKind.PHARMACY), radiusM = 1000)
        val rows = NearbyList.rows(all, centro, f, lunes10)
        assertEquals(listOf("Cerca", "Medio"), rows.map { it.place.name })
        assertTrue(rows[0].meters < rows[1].meters)
        assertEquals(listOf("Cerca"), NearbyList.rows(all, centro, f.copy(openNow = true), lunes10).map { it.place.name })
        assertEquals(listOf("Cerca"), NearbyList.rows(all, centro, f.copy(accessible = true), lunes10).map { it.place.name })
        assertEquals(3, NearbyList.rows(all, centro, f.copy(radiusM = 5000), lunes10).size)
        assertEquals(listOf("Medio"), NearbyList.rows(all, centro, f.copy(text = "med"), lunes10).map { it.place.name })
        assertEquals(emptyList(), NearbyList.rows(all, centro, f.copy(kinds = emptySet()), lunes10))
        assertTrue(NearbyList.routeUrl(cerca, 'r').contains("dirflg=r"))
        assertTrue(NearbyList.routeUrl(cerca, 'x').contains("dirflg=w"))
    }

    // ── Caché: con red se guarda; sin red se usa si cubre la zona; caduca a las 24 h ──

    @Test fun cacheSinConexionYDatosCaducados() = runBlocking {
        val kinds = setOf(NearbyKind.PHARMACY)
        NearbyRepo.fetch = resp { osm(nodo(2, 42.8480, -2.6740, "\"amenity\":\"pharmacy\",\"name\":\"Farmacia de prueba\"")) }
        val ok = NearbyRepo.search(centro, 1000, kinds, 1_000L)
        assertEquals(false, ok.fromCache)
        assertEquals(1, ok.places.size)
        NearbyRepo.fetch = resp { null }
        // 35 m más allá y 500 m de radio: cabe en el círculo guardado de 1 km.
        val off = NearbyRepo.search(LatLon(42.8470, -2.6730), 500, kinds, 1_000L + 3_600_000L)
        assertEquals(true, off.fromCache)
        assertEquals("Farmacia de prueba", off.places.single().name)
        val snap = assertNotNull(NearbyRepo.saved())
        assertEquals(false, snap.stale(1_000L + 23 * 3_600_000L))
        assertEquals(true, snap.stale(1_000L + NearbySnapshot.STALE_HOURS * 3_600_000L))
        // Otra zona, más radio u otro tipo: lo guardado no sirve y se dice que no hay conexión.
        // Mover 450 m una búsqueda de 1 km obliga a actualizar: lo guardado no cubre el círculo nuevo.
        val movido = LatLon(centro.lat + 450.0 / 111_320.0, centro.lon)
        assertTrue(kotlin.math.abs(com.allthis.ios.data.Geo.distanceMeters(centro, movido) - 450) < 5)
        assertEquals(false, snap.covers(movido, 1000, kinds))
        assertEquals(true, snap.covers(centro, 1000, kinds))
        listOf(
            NearbyRepo.search(movido, 1000, kinds, 2_000L),
            NearbyRepo.search(LatLon(43.26, -2.93), 1000, kinds, 2_000L),
            NearbyRepo.search(centro, 5000, kinds, 2_000L),
            NearbyRepo.search(centro, 1000, setOf(NearbyKind.ATM), 2_000L),
        ).forEach { r -> assertNotNull(r.error); assertTrue(r.places.isEmpty()) }
        assertNotNull(NearbyRepo.search(centro, 1000, emptySet(), 2_000L).error)
        // Una respuesta rota de un servidor no se toma por «no hay nada»: se prueba el siguiente.
        var n = 0
        NearbyRepo.fetch = resp { n++; if (n == 1) "<html>sobrecargado</html>" else osm() }
        val vacio = NearbyRepo.search(centro, 1000, kinds, 3_000L)
        assertEquals(2, n)
        assertNull(vacio.error)
        assertTrue(vacio.places.isEmpty())
        assertEquals(false, vacio.partial)
    }

    @Test fun respuestaAMediasNoSeTomaPorCompleta() = runBlocking {
        val kinds = setOf(NearbyKind.PHARMACY)
        val aMedias = osm(nodo(7, 42.8480, -2.6740, "\"amenity\":\"pharmacy\",\"name\":\"Farmacia parcial\"")).dropLast(1) + ",\"remark\":\"runtime error: Query timed out\"}"
        val rep = assertNotNull(NearbyOsm.parseReply(aMedias))
        assertTrue(rep.partial)
        assertEquals(1, rep.places.size)
        NearbyRepo.fetch = resp { aMedias }
        val r = NearbyRepo.search(centro, 1000, kinds, 5_000L)
        assertTrue(r.partial)
        assertNull(r.error)
        assertEquals("Farmacia parcial", r.places.single().name)
        // No se guarda: sin conexión no se ofrece como búsqueda completa.
        assertNull(NearbyRepo.saved())
    }

    @Test fun respuestaAntiguaNoPisaLaCache() = runBlocking {
        val kinds = setOf(NearbyKind.PHARMACY)
        val lenta = kotlinx.coroutines.CompletableDeferred<Unit>()
        NearbyRepo.fetch = resp { url ->
            if ("42.9" in url) { lenta.await(); osm(nodo(1, 42.90, -2.67, "\"amenity\":\"pharmacy\",\"name\":\"Antigua\"")) }
            else osm(nodo(2, 42.8480, -2.6740, "\"amenity\":\"pharmacy\",\"name\":\"Nueva\""))
        }
        val vieja = kotlinx.coroutines.GlobalScope.async(kotlinx.coroutines.Dispatchers.Unconfined) { NearbyRepo.search(LatLon(42.90, -2.67), 1000, kinds, 6_000L) }
        val nueva = NearbyRepo.search(centro, 1000, kinds, 7_000L)
        assertEquals("Nueva", nueva.places.single().name)
        lenta.complete(Unit)
        assertEquals("Antigua", vieja.await().places.single().name)
        assertEquals("Nueva", NearbyRepo.saved()!!.places.single().name)
    }

    // ── Pantalla: zona escrita, búsqueda, filtro «Abierto ahora», fuente y sin resultados ──

    @Test fun pantallaBuscaPorZonaEscrita() {
        PlaceSearch.answer = { listOf(PlaceHit("Vitoria-Gasteiz", centro)) }
        NearbyRepo.fetch = resp {
            osm(nodo(1, 42.8470, -2.6730, "\"amenity\":\"restaurant\",\"name\":\"Restaurante de prueba\",\"opening_hours\":\"24/7\""),
                nodo(2, 42.8475, -2.6730, "\"amenity\":\"restaurant\",\"name\":\"Comedor de ejemplo\",\"opening_hours\":\"Mo 03:00-03:01\""))
        }
        rule.setContent { AllThisIosApp(Store(), Screen.Nearby) }
        rule.onNodeWithTag("cerca-buscar-zona").performTextInput("Vitoria")
        rule.onNodeWithTag("cerca-buscar-zona-boton").performClick()
        val lista = rule.onNodeWithTag("cerca-lista")
        // La lista es perezosa: se baja hasta el recuento para que exista (las tarjetas de más abajo pueden no estar dibujadas).
        rule.waitUntil(5_000) { runCatching { lista.performScrollToNode(hasTestTag("cerca-cuantos")); true }.getOrDefault(false) }
        rule.onNodeWithTag("cerca-cuantos").assertTextContains("2 lugares", substring = true)
        lista.performScrollToNode(hasTestTag("cerca-abierto"))
        rule.onNodeWithTag("cerca-abierto").performClick()
        rule.waitForIdle()
        lista.performScrollToNode(hasTestTag("cerca-cuantos"))
        rule.onNodeWithTag("cerca-cuantos").assertTextContains("1 lugar ", substring = true)
        lista.performScrollToNode(hasTestTag("cerca-fuente"))
        rule.onNodeWithTag("cerca-fuente").assertIsDisplayed()
    }

    @Test fun buscarAquiAlMoverElMapa() {
        // Un encuadre propio o un leve desplazamiento no lo ofrecen; alejarse más de un tercio del radio, sí.
        assertFalse(NearbyList.movedEnough(centro, centro, 1000))
        assertFalse(NearbyList.movedEnough(LatLon(centro.lat + 0.001, centro.lon), centro, 1000))
        assertTrue(NearbyList.movedEnough(LatLon(centro.lat + 0.01, centro.lon), centro, 1000))
        PlaceSearch.answer = { listOf(PlaceHit("Vitoria-Gasteiz", centro)) }
        val pedidos = mutableListOf<String>()
        NearbyRepo.fetch = resp { url -> pedidos += url; osm(nodo(1, 42.8470, -2.6730, "\"amenity\":\"restaurant\",\"name\":\"Restaurante de prueba\"")) }
        rule.setContent { AllThisIosApp(Store(), Screen.Nearby) }
        rule.onNodeWithTag("cerca-buscar-zona").performTextInput("Vitoria")
        rule.onNodeWithTag("cerca-buscar-zona-boton").performClick()
        val lista = rule.onNodeWithTag("cerca-lista")
        rule.waitUntil(5_000) { pedidos.size == 1 }
        lista.performScrollToNode(hasTestTag("mapa-mover"))
        rule.onAllNodesWithTag("cerca-buscar-mapa").assertCountEquals(0)
        rule.onNodeWithTag("mapa-mover").performClick()
        rule.waitForIdle()
        lista.performScrollToNode(hasTestTag("cerca-buscar-mapa"))
        rule.onNodeWithTag("cerca-buscar-mapa").performClick()
        rule.waitUntil(5_000) { pedidos.size == 2 }
        rule.onAllNodesWithTag("cerca-buscar-mapa").assertCountEquals(0)
    }

    /** Tocar un punto del mapa abre su ficha al pie, a la vista, sin bajar a la lista; al 150 % y 320 pt caben sus rutas. */
    @Test fun tocarElMapaAbreLaFichaAlPie() {
        com.allthis.ios.ui.MapDesktop.lastPins = emptyList()
        PlaceSearch.answer = { listOf(PlaceHit("Zona de prueba", LatLon(42.8467, -2.6716))) }
        NearbyRepo.fetch = resp { osm(nodo(1, 42.8470, -2.6730, "\"amenity\":\"restaurant\",\"name\":\"Restaurante de prueba\",\"phone\":\"+34 900 000 000\""), nodo(2, 42.8480, -2.6740, "\"amenity\":\"bar\",\"name\":\"Bar de prueba\"")) }
        rule.setContent {
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(1f, 1.5f)) {
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.requiredSize(320.dp, 700.dp)) { AllThisIosApp(Store(), Screen.Nearby) }
            }
        }
        val lista = rule.onNodeWithTag("cerca-lista")
        lista.performScrollToNode(hasTestTag("cerca-zona"))
        rule.onNodeWithTag("cerca-buscar-zona").performTextInput("Zona")
        rule.onNodeWithTag("cerca-buscar-zona-boton").performScrollTo().performClick()
        // El mapa no existe hasta que se ve: primero se llega a él y después se esperan sus puntos.
        lista.performScrollToNode(hasTestTag("mapa"))
        rule.waitUntil(10_000) { com.allthis.ios.ui.MapDesktop.lastPins.any { it.title == "Restaurante de prueba" } }
        rule.onNodeWithTag("cerca-ficha").assertDoesNotExist()
        val pin = com.allthis.ios.ui.MapDesktop.lastPins.first { it.title == "Restaurante de prueba" }.id
        lista.performScrollToNode(hasTestTag("mapa"))
        rule.onNodeWithTag("pin-$pin").performScrollTo().performClick(); rule.waitForIdle()
        rule.onNodeWithTag("cerca-ficha").assertIsDisplayed()
        rule.onNode(hasText("Restaurante de prueba") and hasAnyAncestor(hasTestTag("cerca-ficha"))).assertIsDisplayed()
        // Una sola vez las rutas: la fila de la lista no las repite mientras la ficha está abierta.
        assertEquals(1, rule.onAllNodesWithTag("cerca-ruta-pie").fetchSemanticsNodes().size)
        rule.onNodeWithTag("cerca-ruta-pie").performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag("cerca-ficha-cerrar").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("cerca-ficha").assertDoesNotExist()
    }

    /** Al pasar de un punto a otro con la ficha desplazada se ve el nombre nuevo arriba; un lugar que oculta un filtro no vuelve solo. */
    @Test fun fichaDelMapaAlCambiarDePuntoYDeFiltro() {
        com.allthis.ios.ui.MapDesktop.lastPins = emptyList()
        PlaceSearch.answer = { listOf(PlaceHit("Zona de prueba", LatLon(42.8467, -2.6716))) }
        fun largo(nombre: String, gratis: String) = "\"amenity\":\"restaurant\",\"name\":\"$nombre\",\"phone\":\"+34 900 000 000\",\"website\":\"https://ejemplo.invalid\",\"opening_hours\":\"Mo-Fr 09:00-14:00,17:00-20:00; Sa 10:00-14:00; Su off\",\"fee\":\"$gratis\""
        NearbyRepo.fetch = resp { osm(nodo(1, 42.8470, -2.6730, largo("Primero de prueba", "yes")), nodo(2, 42.8480, -2.6740, largo("Segundo de prueba", "no"))) }
        rule.setContent {
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(1f, 1.5f)) {
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.requiredSize(320.dp, 700.dp)) { AllThisIosApp(Store(), Screen.Nearby) }
            }
        }
        val lista = rule.onNodeWithTag("cerca-lista")
        lista.performScrollToNode(hasTestTag("cerca-zona"))
        rule.onNodeWithTag("cerca-buscar-zona").performTextInput("Zona")
        rule.onNodeWithTag("cerca-buscar-zona-boton").performScrollTo().performClick()
        lista.performScrollToNode(hasTestTag("mapa"))
        rule.waitUntil(10_000) { com.allthis.ios.ui.MapDesktop.lastPins.size >= 2 }
        fun tocar(nombre: String) {
            val id = com.allthis.ios.ui.MapDesktop.lastPins.first { it.title == nombre }.id
            lista.performScrollToNode(hasTestTag("mapa")); rule.onNodeWithTag("pin-$id").performScrollTo().performClick(); rule.waitForIdle()
        }
        fun enFicha(t: String) = rule.onNode(hasText(t) and hasAnyAncestor(hasTestTag("cerca-ficha")))
        tocar("Primero de prueba")
        rule.onNode(hasText("Llamar") and hasAnyAncestor(hasTestTag("cerca-ficha"))).performScrollTo()
        enFicha("Primero de prueba").assertIsNotDisplayed() // de verdad se ha desplazado
        tocar("Segundo de prueba")
        enFicha("Segundo de prueba").assertIsDisplayed()
        // «Gratis» oculta el primero: su ficha se cierra y, al quitar el filtro, no vuelve.
        tocar("Primero de prueba"); enFicha("Primero de prueba").assertIsDisplayed()
        fun gratis() { lista.performScrollToNode(hasTestTag("cerca-gratis")); rule.onNodeWithTag("cerca-gratis").performScrollTo().performClick(); rule.waitForIdle() }
        gratis(); rule.onNodeWithTag("cerca-ficha").assertDoesNotExist()
        gratis(); rule.onNodeWithTag("cerca-ficha").assertDoesNotExist()
        rule.onAllNodesWithTag("cerca-ruta-pie").assertCountEquals(0)
        // Y se puede volver a abrir tocándolo.
        tocar("Primero de prueba"); enFicha("Primero de prueba").assertIsDisplayed()
    }

    @Test fun pantallaSinConexionNiZona() {
        PlaceSearch.answer = { null }
        rule.setContent { AllThisIosApp(Store(), Screen.Nearby) }
        rule.onNodeWithTag("cerca-buscar-zona").performTextInput("Vitoria")
        rule.onNodeWithTag("cerca-buscar-zona-boton").performClick()
        rule.waitForIdle()
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("cerca-estado"))
        rule.onNodeWithTag("cerca-estado").assertIsDisplayed()
        // Sin zona no se puede buscar (el botón está apagado) y no se inventa una ubicación.
        assertEquals(0, rule.onAllNodesWithTag("cerca-lugar").fetchSemanticsNodes().size)
    }

    @Test fun espacioEnInicio() {
        rule.setContent { AllThisIosApp(Store(), Screen.Home) }
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("acceso-ios.nearby"))
        rule.onNodeWithTag("acceso-ios.nearby").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("cerca-zona").assertExists()
    }
}
