package com.allthis.ios

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.allthis.ios.data.AppData
import com.allthis.ios.data.ChargeFilters
import com.allthis.ios.data.ChargerFilter
import com.allthis.ios.data.Chargers
import com.allthis.ios.data.Fuel
import com.allthis.ios.data.LatLon
import com.allthis.ios.data.Links
import com.allthis.ios.data.Location
import com.allthis.ios.data.MapPins
import com.allthis.ios.data.MobilityFav
import com.allthis.ios.data.MobilityFavs
import com.allthis.ios.data.Net
import com.allthis.ios.data.Store
import com.allthis.ios.data.setChargerFilter
import com.allthis.ios.data.toggleMobilityFav
import com.allthis.ios.ui.MapDesktop
import com.allthis.ios.ui.MobilityCache
import kotlinx.serialization.json.Json
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Recarga eléctrica: filtros como en Android (conector, potencia mínima, solo gratis, sin acceso restringido) y favoritos. */
class RecargaFiltrosTest {
    @get:Rule val rule = createComposeRule()

    private val vitoria = LatLon(42.8467, -2.6716)

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-recarga").toFile().path)
        Net.fake = null; Location.fake = null; Links.opened = null
        MobilityCache.fuel = null; MobilityCache.here = null
        MapDesktop.lastFrame = null; MapDesktop.lastPins = emptyList(); MapDesktop.pickPoint = vitoria
    }

    // Recortado y ampliado de respuestas reales de Overpass.
    private val chargersJson = """{"version":0.6,"elements":[
        {"type":"node","id":101,"lat":42.85,"lon":-2.67,"tags":{"amenity":"charging_station","name":"Iberdrola Centro","operator":"Iberdrola","socket:type2_combo":"2","socket:type2_combo:output":"150 kW","socket:type2":"1","socket:type2:output":"22 kW","charge":"0,49 EUR/kWh"}},
        {"type":"way","id":202,"center":{"lat":42.84,"lon":-2.68},"tags":{"amenity":"charging_station","name":"Hotel","maxpower":"7400 W","fee":"no","access":"customers"}},
        {"type":"node","id":303,"lat":42.8455,"lon":-2.6745,"tags":{"amenity":"charging_station","name":"Ayuntamiento","socket:type2_cable":"1","socket:type2_cable:output":"11 kW","socket:schuko":"2","socket:schuko:output":"3,7 kW","fee":"no"}},
        {"type":"node","id":404,"lat":42.86,"lon":-2.66,"tags":{"amenity":"charging_station","name":"Concesionario","socket:chademo":"1","socket:chademo:output":"50 kW","fee":"yes"}}]}"""

    private fun station(id: String, brand: String, lat: String, lon: String, g95: String) =
        """{"C.P.":"01001","Dirección":"CALLE MAYOR, 1","Horario":"L-D: 24H","Latitud":"$lat","Localidad":"VITORIA-GASTEIZ","Longitud (WGS84)":"$lon","Municipio":"Vitoria-Gasteiz","Precio Gasolina 95 E5":"$g95","Rótulo":"$brand","Tipo Venta":"P","IDEESS":"$id"}"""
    private val fuelJson = """{"Fecha":"07\/12\/2026 21:03:27","ListaEESSPrecio":[""" +
        listOf(station("2", "BARATA", "42,850000", "-2,670000", "1,449"), station("3", "MEDIA", "42,860000", "-2,680000", "1,500")).joinToString(",") +
        """],"ResultadoConsulta":"OK"}"""

    private fun ids(l: List<com.allthis.ios.data.Charger>) = l.map { it.id }
    private fun desplaza(tag: String) = rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag(tag))
    private fun desplazaTexto(text: String) = rule.onNode(hasScrollAction()).performScrollToNode(hasText(text))
    private fun interruptor(tag: String) = rule.onNode(isToggleable() and hasAnyAncestor(hasTestTag(tag)))

    // ───────────── Lógica pura ─────────────

    @Test fun conectoresQueHayEnLosDatos() {
        val l = Chargers.parse(chargersJson)!!
        // «Tipo 2 (cable)» cuenta como Tipo 2; «Sin detallar» no se ofrece.
        assertEquals(listOf("Tipo 2", "CCS", "CHAdeMO", "Schuko"), ChargeFilters.connectorOptions(l, null))
        // El elegido se conserva aunque ya no aparezca en los datos.
        assertEquals(listOf("Tipo 2", "CCS", "CHAdeMO", "Schuko", "Tesla"), ChargeFilters.connectorOptions(l, "Tesla"))
        // Sin datos aún: los habituales.
        assertEquals(listOf("Tipo 2", "CCS", "CHAdeMO", "Schuko"), ChargeFilters.connectorOptions(emptyList(), null))
        assertEquals("Tipo 2", ChargeFilters.family("Tipo 2 (cable)"))
    }

    @Test fun cadaFiltroPorSeparadoYJuntos() {
        val l = Chargers.parse(chargersJson)!!
        fun f(x: ChargerFilter) = ids(ChargeFilters.apply(l, x, vitoria))
        // Sin filtros: todos, del más cercano al más lejano.
        assertEquals(listOf("node/303", "node/101", "way/202", "node/404"), f(ChargerFilter()))
        assertEquals(listOf("node/303", "node/101"), f(ChargerFilter(connector = "Tipo 2")))
        assertEquals(listOf("node/404"), f(ChargerFilter(connector = "CHAdeMO")))
        assertEquals(listOf("node/303"), f(ChargerFilter(connector = "Schuko")))
        assertEquals(listOf("node/101", "node/404"), f(ChargerFilter(minKw = 50)))
        assertEquals(listOf("node/303", "node/101", "node/404"), f(ChargerFilter(minKw = 11)))
        assertEquals(listOf("node/303", "way/202"), f(ChargerFilter(freeOnly = true)))
        assertEquals(listOf("node/303", "node/101", "node/404"), f(ChargerFilter(hideRestricted = true)))
        assertEquals(listOf("node/303"), f(ChargerFilter(freeOnly = true, hideRestricted = true)))
        assertEquals(emptyList(), f(ChargerFilter(connector = "Tipo 2", minKw = 150, freeOnly = true)))
        // El filtro antiguo de «solo rápidos» sigue igual.
        assertEquals(listOf("node/101", "node/404"), ids(Chargers.visible(l, true, vitoria)))
        // Sin potencia publicada no pasa un mínimo de potencia.
        val sinDato = l.first().copy(id = "x", connectors = listOf("Tipo 2" to null))
        assertFalse(ChargeFilters.matches(sinDato, ChargerFilter(minKw = 7)))
        assertTrue(ChargeFilters.matches(sinDato, ChargerFilter(connector = "Tipo 2")))
    }

    @Test fun gratisYResumen() {
        val l = Chargers.parse(chargersJson)!!
        assertTrue(ChargeFilters.isFree(l.single { it.id == "node/303" }))
        assertFalse(ChargeFilters.isFree(l.single { it.id == "node/101" }))
        assertTrue(ChargeFilters.isFree(l.first().copy(fee = null, priceText = "Gratis")))
        assertFalse(ChargerFilter().active)
        assertEquals("Sin filtros: todos los conectores y potencias", ChargeFilters.summary(ChargerFilter()))
        assertEquals("Tipo 2 · ≥ 22 kW · solo gratis · sin acceso restringido", ChargeFilters.summary(ChargerFilter("Tipo 2", 22, true, true)))
        assertEquals("≥ 50 kW", ChargeFilters.summary(ChargerFilter(minKw = 50)))
    }

    @Test fun mapaYListaConLosMismosFiltros() {
        val l = Chargers.parse(chargersJson)!!
        val shown = ChargeFilters.apply(l, ChargerFilter(connector = "Tipo 2"), vitoria)
        val pins = MapPins.chargers(shown, vitoria, setOf("node/101"))
        assertEquals(ids(shown), pins.map { it.id })
        assertTrue(pins.single { it.id == "node/101" }.subtitle.startsWith("★ Favorito · Iberdrola"))
        assertFalse(pins.single { it.id == "node/303" }.subtitle.contains("Favorito"))
    }

    @Test fun favoritosMarcarQuitarYSeccion() {
        val l = Chargers.parse(chargersJson)!!
        val iber = MobilityFavs.of(l.single { it.id == "node/101" })
        assertEquals(MobilityFav("EV", "node/101", "Iberdrola Centro", "Iberdrola · 150 kW", 42.85, -2.67), iber)
        val ayto = MobilityFavs.of(l.single { it.id == "node/303" })
        var favs = MobilityFavs.toggle(emptyList(), iber)
        favs = MobilityFavs.toggle(favs, ayto)
        assertTrue(MobilityFavs.has(favs, MobilityFavs.ev, "node/101"))
        assertFalse(MobilityFavs.has(favs, MobilityFavs.fuel, "node/101"))
        // Con ubicación: los más cercanos primero y con distancia.
        val s = MobilityFavs.section(favs, MobilityFavs.ev, vitoria)
        assertEquals(listOf("node/303", "node/101"), s.map { it.fav.id })
        assertTrue(s.all { it.distance != null })
        // Sin ubicación: por nombre y sin distancia.
        val sinUbicacion = MobilityFavs.section(favs, MobilityFavs.ev, null)
        assertEquals(listOf("Ayuntamiento", "Iberdrola Centro"), sinUbicacion.map { it.fav.name })
        assertNull(sinUbicacion.first().distance)
        // Quitar solo toca ese punto.
        assertEquals(listOf(ayto), MobilityFavs.toggle(favs, iber))
        // Unir una copia: sin duplicados.
        val otro = MobilityFav("FUEL", "2", "BARATA", "", 42.85, -2.67)
        assertEquals(favs + otro, MobilityFavs.merge(favs, listOf(iber, otro)))
    }

    @Test fun seGuardaEntreSesionesYLosDatosAntiguosSiguenLeyendose() {
        val viejo = Json { ignoreUnknownKeys = true }.decodeFromString(AppData.serializer(), """{"version":1,"notes":[]}""")
        assertEquals(ChargerFilter(), viejo.chargerFilter)
        assertEquals(emptyList(), viejo.mobilityFavs)
        val store = Store()
        store.setChargerFilter(ChargerFilter("CCS", 50, false, true))
        store.toggleMobilityFav(MobilityFav("EV", "node/101", "Iberdrola Centro", "", 42.85, -2.67))
        assertTrue(store.data.value.mobilityFavs.single().addedAt > 0)
        val luego = Store() // misma carpeta: como volver a abrir la app
        assertEquals(ChargerFilter("CCS", 50, false, true), luego.data.value.chargerFilter)
        assertEquals("node/101", luego.data.value.mobilityFavs.single().id)
        // Quitar filtros no borra favoritos.
        luego.setChargerFilter(ChargerFilter())
        assertEquals(1, luego.data.value.mobilityFavs.size)
        // Importar una copia con el mismo favorito no lo duplica.
        luego.mergeIn(AppData(mobilityFavs = listOf(MobilityFav("EV", "node/101", "Iberdrola Centro", "", 42.85, -2.67))))
        assertEquals(1, luego.data.value.mobilityFavs.size)
    }

    // ───────────── Flujo de pantalla ─────────────

    private fun abreRecargaCercaDeMi(store: Store) {
        Net.fake = { url -> if (url.startsWith(Chargers.SERVERS[0])) chargersJson else null }
        Location.fake = vitoria
        rule.setContent { AllThisIosApp(store, Screen.Chargers) }
        rule.waitForIdle()
        rule.onNodeWithTag("cerca").performClick()
        // Con el PC cargado, la búsqueda (en segundo plano) puede tardar más que un waitForIdle.
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("punto-recarga").fetchSemanticsNodes().size == 4 }
    }

    @Test fun filtrosEnLaPantallaSeAplicanALaListaYAlMapaYSeRecuerdan() {
        val store = Store()
        abreRecargaCercaDeMi(store)
        rule.onNodeWithTag("resumen-filtros").assertTextContains("Sin filtros", substring = true)
        rule.onNodeWithTag("filtros").performClick()
        rule.waitForIdle()
        // Conector: Tipo 2 (incluye el de cable).
        desplazaTexto("Tipo 2")
        rule.onNodeWithText("Tipo 2").performClick()
        rule.waitForIdle()
        desplaza("cuenta-recarga")
        rule.onNodeWithTag("cuenta-recarga").assertTextContains("2 de 4 puntos", substring = true)
        // Solo gratis.
        desplaza("solo-gratis")
        interruptor("solo-gratis").performClick()
        rule.waitForIdle()
        rule.onAllNodesWithTag("punto-recarga").assertCountEquals(1)
        rule.onNodeWithText("Ayuntamiento").assertExists()
        assertEquals(ChargerFilter(connector = "Tipo 2", freeOnly = true), store.data.value.chargerFilter)
        // El mapa enseña lo mismo que la lista.
        desplaza("lista-o-mapa")
        rule.onNodeWithText("Mapa").performClick()
        rule.waitForIdle()
        assertEquals(listOf("node/303"), MapDesktop.lastPins.map { it.id })
        // Se recuerda al volver a abrir la app.
        assertEquals(ChargerFilter(connector = "Tipo 2", freeOnly = true), Store().data.value.chargerFilter)
        // Potencia mínima y acceso restringido, también en el mapa.
        desplaza("quitar-filtros")
        rule.onNodeWithTag("quitar-filtros").performClick()
        rule.waitForIdle()
        assertEquals(4, MapDesktop.lastPins.size)
        desplaza("sin-restringidos")
        interruptor("sin-restringidos").performClick()
        rule.waitForIdle()
        assertEquals(listOf("node/303", "node/101", "node/404"), MapDesktop.lastPins.map { it.id })
        desplazaTexto("≥ 22 kW")
        rule.onNodeWithText("≥ 22 kW").performClick()
        rule.waitForIdle()
        assertEquals(listOf("node/101", "node/404"), MapDesktop.lastPins.map { it.id })
        rule.onNodeWithTag("resumen-filtros").assertTextContains("≥ 22 kW · sin acceso restringido")
        // Ningún punto: aviso con botón para quitar filtros.
        desplazaTexto("CHAdeMO")
        rule.onNodeWithText("CHAdeMO").performClick()
        desplazaTexto("≥ 150 kW")
        rule.onNodeWithText("≥ 150 kW").performClick()
        rule.waitForIdle()
        assertTrue(MapDesktop.lastPins.isEmpty())
        desplaza("lista-o-mapa")
        rule.onNodeWithText("Lista").performClick()
        rule.waitForIdle()
        rule.onAllNodesWithTag("punto-recarga").assertCountEquals(0)
        desplaza("quitar-filtros-vacio")
        rule.onNodeWithTag("quitar-filtros-vacio").performClick()
        rule.waitForIdle()
        // La lista es perezosa: se comprueba que vuelven los cuatro desplazándose hasta el último.
        rule.onAllNodesWithTag("cuenta-recarga").assertCountEquals(0)
        desplazaTexto("Concesionario"); desplazaTexto("Hotel")
        assertEquals(ChargerFilter(), store.data.value.chargerFilter)
    }

    @Test fun filtrosGuardadosSeAplicanAlAbrir() {
        val store = Store()
        store.setChargerFilter(ChargerFilter(minKw = 50))
        abreRecargaCercaDeMiConFiltro(store, esperados = 2)
        rule.onNodeWithTag("resumen-filtros").assertTextContains("≥ 50 kW")
        rule.onNodeWithText("Concesionario").assertExists()
    }

    private fun abreRecargaCercaDeMiConFiltro(store: Store, esperados: Int) {
        Net.fake = { url -> if (url.startsWith(Chargers.SERVERS[0])) chargersJson else null }
        Location.fake = vitoria
        rule.setContent { AllThisIosApp(store, Screen.Chargers) }
        rule.waitForIdle()
        rule.onNodeWithTag("cerca").performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("cuenta-recarga").fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithTag("punto-recarga").assertCountEquals(esperados)
    }

    @Test fun favoritosArribaConDistanciaYNoSeBorranAlFiltrar() {
        val store = Store()
        abreRecargaCercaDeMi(store)
        rule.onAllNodesWithTag("favorito-recarga").assertCountEquals(0)
        desplaza("estrella-node/303")
        rule.onNodeWithTag("estrella-node/303").performClick()
        rule.waitForIdle()
        assertEquals(listOf("node/303"), store.data.value.mobilityFavs.map { it.id })
        assertEquals(MobilityFavs.ev, store.data.value.mobilityFavs.single().kind)
        desplaza("titulo-favoritos")
        rule.onAllNodesWithTag("favorito-recarga").assertCountEquals(1)
        // Con la distancia desde donde estás (unos 260 m).
        rule.onNodeWithTag("favorito-recarga").assertTextContains(" m", substring = true)
        rule.onNodeWithTag("favorito-recarga").assertTextContains("Ayuntamiento", substring = true)
        // Un filtro que lo deja fuera de la búsqueda no lo quita de favoritos.
        desplaza("filtros")
        rule.onNodeWithTag("filtros").performClick()
        rule.waitForIdle()
        desplazaTexto("≥ 50 kW")
        rule.onNodeWithText("≥ 50 kW").performClick()
        rule.waitForIdle()
        desplaza("cuenta-recarga")
        rule.onNodeWithTag("cuenta-recarga").assertTextContains("2 de 4 puntos", substring = true)
        desplaza("titulo-favoritos")
        desplaza("favorito-recarga"); rule.onAllNodesWithTag("favorito-recarga").assertCountEquals(1)
        desplaza("quitar-filtros")
        rule.onNodeWithTag("quitar-filtros").performClick()
        rule.waitForIdle()
        assertEquals(1, store.data.value.mobilityFavs.size)
        // Tocar el favorito abre Mapas; la estrella de la sección lo quita.
        desplaza("favorito-recarga")
        rule.onNodeWithTag("favorito-recarga").performClick()
        assertTrue(Links.opened!!.startsWith("https://maps.apple.com/?daddr=42.8455,-2.6745"))
        rule.onNodeWithTag("quitar-favorito-node/303").performClick()
        rule.waitForIdle()
        rule.onAllNodesWithTag("favorito-recarga").assertCountEquals(0)
        assertTrue(store.data.value.mobilityFavs.isEmpty())
    }

    @Test fun favoritosSinUbicacionSeVenIgual() {
        val store = Store()
        store.toggleMobilityFav(MobilityFav("EV", "node/101", "Iberdrola Centro", "Iberdrola · 150 kW", 42.85, -2.67))
        rule.setContent { AllThisIosApp(store, Screen.Chargers) }
        rule.waitForIdle()
        rule.onAllNodesWithTag("favorito-recarga").assertCountEquals(1)
        rule.onNodeWithTag("favorito-recarga").assertTextContains("Iberdrola · 150 kW", substring = true)
    }

    @Test fun gasolinerasFavoritasConPrecio() {
        val store = Store()
        Net.fake = { if (it == Fuel.URL) fuelJson else null }
        Location.fake = vitoria
        rule.setContent { AllThisIosApp(store, Screen.Fuel) }
        rule.waitForIdle()
        rule.onNodeWithTag("cerca").performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("gasolinera").fetchSemanticsNodes().isNotEmpty() }
        desplaza("estrella-2")
        rule.onNodeWithTag("estrella-2").performClick()
        rule.waitForIdle()
        val fav = store.data.value.mobilityFavs.single()
        assertEquals(MobilityFavs.fuel, fav.kind); assertEquals("2", fav.id); assertEquals("BARATA", fav.name)
        desplaza("titulo-favoritos")
        rule.onNodeWithTag("favorita-gasolinera").assertTextContains("1,449 €", substring = true)
        rule.onNodeWithTag("quitar-favorito-2").performClick()
        rule.waitForIdle()
        rule.onAllNodesWithTag("favorita-gasolinera").assertCountEquals(0)
        assertTrue(store.data.value.mobilityFavs.isEmpty())
    }

    // ───────────── Radio guardado, orden por precio y «Solo mis favoritas» (como en Android) ─────────────

    @Test fun precioPorKwhYOrdenPorPrecio() {
        val l = Chargers.parse(chargersJson)!!
        // Iberdrola publica «0,49 EUR/kWh»; los demás no publican precio por kWh.
        assertEquals(490L, ChargeFilters.pricePerKwhMilli(l.first { it.id == "node/101" }))
        assertNull(ChargeFilters.pricePerKwhMilli(l.first { it.id == "node/404" }))
        assertEquals("0,490 €/kWh", ChargeFilters.priceText(490))
        val x = l.first().copy(priceText = "0.35 € / kWh")
        assertEquals(350L, ChargeFilters.pricePerKwhMilli(x))
        assertNull(ChargeFilters.pricePerKwhMilli(x.copy(priceText = "99 €/kWh")))
        // Por distancia: 303, 101, 202, 404. Por precio: primero el que publica tarifa y luego el resto por distancia.
        assertEquals(listOf("node/101", "node/303", "way/202", "node/404"), ids(ChargeFilters.apply(l, ChargerFilter(sortByPrice = true), vitoria)))
        // El radio y el orden no cuentan como filtros activos, y «Quitar filtros» los conserva.
        val f = ChargerFilter(connector = "CCS", minKw = 50, radiusKm = 25, sortByPrice = true)
        assertTrue(f.active); assertFalse(ChargerFilter(radiusKm = 25, sortByPrice = true).active)
        assertEquals(ChargerFilter(radiusKm = 25, sortByPrice = true), f.cleared())
    }

    @Test fun radioYOrdenSeGuardanYElPrecioSeVe() {
        val store = Store()
        var pedido: String? = null
        Net.fake = { url -> if (url.startsWith(Chargers.SERVERS[0])) { pedido = url; chargersJson } else null }
        Location.fake = vitoria
        rule.setContent { AllThisIosApp(store, Screen.Chargers) }
        rule.waitForIdle()
        rule.onNodeWithTag("cerca").performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("punto-recarga").fetchSemanticsNodes().size == 4 }
        rule.onNodeWithText("25 km").performClick()
        rule.waitUntil(10_000) { pedido?.contains("around%3A25000") == true || pedido?.contains("around:25000") == true }
        assertEquals(25, store.data.value.chargerFilter.radiusKm)
        rule.onNodeWithTag("filtros").performClick()
        desplaza("orden-precio")
        interruptor("orden-precio").performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.chargerFilter.sortByPrice)
        // Se recuerda entre sesiones.
        assertEquals(ChargerFilter(radiusKm = 25, sortByPrice = true), Store().data.value.chargerFilter)
        desplaza("punto-recarga")
        rule.onAllNodesWithTag("punto-recarga")[0].assertTextContains("Iberdrola Centro", substring = true)
        rule.onAllNodesWithTag("punto-recarga")[0].assertTextContains("0,490 €/kWh", substring = true)
    }

    @Test fun gasolinerasSoloMisFavoritas() {
        val store = Store()
        store.toggleMobilityFav(MobilityFav(MobilityFavs.fuel, "3", "MEDIA", lat = 42.86, lon = -2.68))
        Net.fake = { if (it == Fuel.URL) fuelJson else null }
        rule.setContent { AllThisIosApp(store, Screen.Fuel) }
        rule.waitForIdle()
        // Sin ubicación ni búsqueda no sale ninguna gasolinera…
        rule.waitUntil(10_000) { rule.onAllNodesWithText("¿Dónde buscamos?").fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithTag("gasolinera").assertCountEquals(0)
        // …y con «Solo mis favoritas» sale la favorita con su precio, sin repetirse arriba.
        desplaza("solo-favoritas")
        interruptor("solo-favoritas").performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("gasolinera").fetchSemanticsNodes().size == 1 }
        assertTrue(store.data.value.fuelOnlyFavs)
        desplaza("gasolinera")
        rule.onNodeWithTag("gasolinera").assertTextContains("MEDIA", substring = true)
        rule.onAllNodesWithTag("favorita-gasolinera").assertCountEquals(0)
        assertTrue(Store().data.value.fuelOnlyFavs)
    }

    @Test fun gasolinerasRecuerdanCarburanteYRadio() {
        val store = Store()
        Net.fake = { if (it == Fuel.URL) fuelJson else null }
        Location.fake = vitoria
        rule.setContent { AllThisIosApp(store, Screen.Fuel) }
        rule.waitForIdle()
        rule.onNodeWithText("Diésel").performClick()
        rule.onNodeWithTag("cerca").performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithText("25 km").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("25 km").performClick()
        rule.waitForIdle()
        assertEquals("DIESEL", store.data.value.fuelProduct); assertEquals(25, store.data.value.fuelRadiusKm)
        // Se recuerdan entre sesiones; una copia antigua sin estos campos sigue con 95 y 10 km.
        assertEquals("DIESEL", Store().data.value.fuelProduct)
        assertEquals(AppData().fuelProduct, "G95E5"); assertEquals(10, AppData().fuelRadiusKm)
    }
}
