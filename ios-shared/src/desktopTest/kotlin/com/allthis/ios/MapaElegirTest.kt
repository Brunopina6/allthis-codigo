package com.allthis.ios

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.allthis.ios.data.Charger
import com.allthis.ios.data.Chargers
import com.allthis.ios.data.Fuel
import com.allthis.ios.data.LatLon
import com.allthis.ios.data.Links
import com.allthis.ios.data.Location
import com.allthis.ios.data.MapPin
import com.allthis.ios.data.MapPins
import com.allthis.ios.data.Net
import com.allthis.ios.data.Notifier
import com.allthis.ios.data.PinTone
import com.allthis.ios.data.Place
import com.allthis.ios.data.Places
import com.allthis.ios.data.Store
import com.allthis.ios.ui.MapDesktop
import com.allthis.ios.ui.MobilityCache
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Mapa en la recarga eléctrica y elegir un punto manteniendo pulsado el mapa (aquí, el botón `mapa-elegir` del doble). */
class MapaElegirTest {
    @get:Rule val rule = createComposeRule()

    private val vitoria = LatLon(42.8467, -2.6716)

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-elegir").toFile().path)
        Net.fake = null; Location.fake = null; Links.opened = null; Notifier.granted = true
        MobilityCache.fuel = null; MobilityCache.here = null
        MapDesktop.lastFrame = null; MapDesktop.lastPins = emptyList(); MapDesktop.pickPoint = vitoria
    }

    private fun station(id: String, brand: String, lat: String, lon: String, g95: String) =
        """{"C.P.":"01001","Dirección":"CALLE MAYOR, 1","Horario":"L-D: 24H","Latitud":"$lat","Localidad":"VITORIA-GASTEIZ","Longitud (WGS84)":"$lon","Municipio":"Vitoria-Gasteiz","Precio Gasolina 95 E5":"$g95","Rótulo":"$brand","Tipo Venta":"P","IDEESS":"$id"}"""
    private val fuelJson = """{"Fecha":"07\/12\/2026 21:03:27","ListaEESSPrecio":[""" +
        listOf(
            station("1", "LEJOS", "42,842917", "-2,519194", "1,569"),
            station("2", "BARATA", "42,850000", "-2,670000", "1,449"),
            station("3", "MEDIA", "42,860000", "-2,680000", "1,500"),
        ).joinToString(",") + """],"ResultadoConsulta":"OK"}"""

    // Recortado de una respuesta real de Overpass.
    private val chargersJson = """{"version":0.6,"elements":[
        {"type":"node","id":101,"lat":42.85,"lon":-2.67,"tags":{"amenity":"charging_station","name":"Iberdrola Centro","operator":"Iberdrola","socket:type2_combo":"2","socket:type2_combo:output":"150 kW","socket:type2":"1","socket:type2:output":"22 kW","charge":"0,49 EUR/kWh"}},
        {"type":"way","id":202,"center":{"lat":42.84,"lon":-2.68},"tags":{"amenity":"charging_station","maxpower":"7400 W","fee":"no","access":"customers"}}]}"""

    private fun enTarjeta(text: String) =
        rule.onNode(hasText(text, substring = true) and hasAnyAncestor(hasTestTag("tarjeta-pin")), useUnmergedTree = true).assertExists()
    private fun desplaza(tag: String) = rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag(tag))

    // ───────────── Lógica pura ─────────────

    @Test fun pinesDeRecargaConPotenciaOperadorYPrecio() {
        val l = Chargers.parse(chargersJson)!!
        val pins = MapPins.chargers(l, vitoria)
        assertEquals(listOf("node/101", "way/202"), pins.map { it.id })
        val rapido = pins[0]
        assertEquals("Iberdrola Centro", rapido.title)
        assertEquals("150 kW", rapido.label)
        assertEquals(PinTone.FAST_CHARGER, rapido.tone)
        assertTrue(rapido.subtitle.startsWith("Iberdrola · CCS 150 kW, Tipo 2 22 kW · 0,49 EUR/kWh · "), rapido.subtitle)
        val lento = pins[1]
        assertEquals("Punto de recarga", lento.title)
        assertEquals("7 kW", lento.label)
        assertEquals(PinTone.CHARGER, lento.tone)
        assertTrue(lento.subtitle.startsWith("Sin detallar 7,4 kW · Gratis · Acceso restringido · "), lento.subtitle)
        // Sin potencia publicada ni posición válida.
        val sinDatos = Charger("n/1", "", "Zunder", LatLon(42.0, -2.0), emptyList(), "", null, "", "")
        val p = MapPins.chargers(listOf(sinDatos, sinDatos.copy(id = "n/2", position = LatLon(0.0, 0.0)))).single()
        assertEquals("", p.label); assertEquals(PinTone.CHARGER, p.tone); assertEquals("Zunder", p.title); assertEquals("", p.subtitle)
    }

    @Test fun filtroYOrdenDeLaRecarga() {
        val l = Chargers.parse(chargersJson)!!
        assertEquals(listOf("way/202", "node/101"), Chargers.visible(l, false, LatLon(42.84, -2.68)).map { it.id })
        assertEquals(listOf("node/101"), Chargers.visible(l, true, null).map { it.id })
    }

    @Test fun puntoElegidoConSuRadio() {
        val o = MapPins.origin(vitoria, 10)
        assertEquals(MapPins.originId, o.id)
        assertEquals(PinTone.PICK, o.tone)
        assertEquals(10_000, o.radiusMeters)
        assertEquals("Buscando a 10 km", o.subtitle)
        val base = listOf(MapPin("a", LatLon(42.85, -2.67), "A"))
        assertSame(base, MapPins.withOrigin(base, null, 10))
        assertSame(base, MapPins.withOrigin(base, LatLon(0.0, 0.0), 10))
        assertEquals(listOf("a", MapPins.originId), MapPins.withOrigin(base, vitoria, 5).map { it.id })
        // El encuadre incluye todo el círculo de búsqueda.
        val f = MapPins.frame(MapPins.withOrigin(emptyList(), vitoria, 5))!!
        assertEquals(10_000 / 111_320.0 * 1.3, f.latSpan, 1e-6)
        assertTrue(MapPins.spain.center.valid)
    }

    @Test fun crearYMoverUnLugarDesdeElMapa() {
        val primero = Places.newAt(LatLon(42.84671234, -2.67159876), emptyList())
        assertEquals("Casa", primero.name); assertTrue(primero.shopping)
        assertEquals(42.846712, primero.lat, 1e-9); assertEquals(-2.671599, primero.lon, 1e-9)
        val otro = Places.newAt(vitoria, listOf(primero))
        assertEquals("", otro.name); assertFalse(otro.shopping)
        assertFalse(Places.canSave(otro)) // sin nombre
        assertTrue(Places.canSave(otro.copy(name = "Trabajo")))
        val sinPos = Places.blank(listOf(primero)).copy(name = "Trabajo")
        assertFalse(Places.canSave(sinPos)) // sin posición
        assertNull(MapPins.draft(sinPos))
        assertFalse(Places.canSave(otro.copy(name = "Trabajo", onArrive = false, onLeave = false))) // sin aviso
        // Mover conserva todo lo demás; un punto no válido no mueve.
        val g = Place("g", "Gimnasio", 42.85, -2.67, radius = 300, note = "Toalla", onArrive = true, enabled = false)
        val movido = Places.moveTo(g, LatLon(42.86, -2.68))
        assertEquals(g.copy(lat = 42.86, lon = -2.68), movido)
        assertSame(g, Places.moveTo(g, LatLon(0.0, 0.0)))
        val pin = assertNotNull(MapPins.draft(movido))
        assertEquals(300, pin.radiusMeters); assertEquals("g", pin.id); assertEquals("radio 300 m", pin.subtitle)
        assertEquals("nuevo", MapPins.draft(otro)!!.id)
        assertEquals("42,8467 · −2,6716", Places.coords(vitoria))
    }

    // ───────────── Pantallas ─────────────

    @Test fun gasolinerasAlrededorDeUnPuntoElegidoEnElMapa() {
        Net.fake = { if (it == Fuel.URL) fuelJson else null }
        rule.setContent { AllThisIosApp(Store(), Screen.Fuel) }
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("lista-o-mapa").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Mapa").performClick()
        rule.waitForIdle()
        assertEquals(MapPins.spain, MapDesktop.lastFrame) // aún no hay nada: España entera
        desplaza("mapa-elegir")
        rule.onNodeWithTag("mapa-elegir").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("origen-mapa").assertTextContains("42,8467", substring = true)
        // Dos gasolineras a menos de 10 km del punto, más el propio punto con su círculo.
        val pins = MapDesktop.lastPins
        assertEquals(listOf("2", "3", MapPins.originId), pins.map { it.id })
        assertEquals(10_000, pins.last().radiusMeters)
        // El pin del punto no abre tarjeta; el de una gasolinera, sí.
        desplaza("pin-${MapPins.originId}")
        rule.onNodeWithTag("pin-${MapPins.originId}").performClick()
        rule.waitForIdle()
        rule.onAllNodesWithTag("tarjeta-pin").assertCountEquals(0)
        rule.onNodeWithTag("pin-2").performClick()
        rule.waitForIdle()
        enTarjeta("BARATA")
        // En la lista, las mismas dos.
        desplaza("lista-o-mapa")
        rule.onNodeWithText("Lista").performClick()
        rule.waitForIdle()
        desplaza("estrella-2"); desplaza("estrella-3"); rule.onAllNodesWithTag("gasolinera").assertCountEquals(2)
        // «Cerca de mí» vuelve a buscar desde tu ubicación.
        Location.fake = LatLon(42.8429, -2.5192)
        desplaza("cerca")
        rule.waitForIdle()
        rule.onNodeWithTag("cerca").assertTextContains("Cerca de mí").performClick()
        // Con el PC cargado, la lista perezosa puede tardar más que un waitForIdle en rehacerse.
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("origen-mapa").fetchSemanticsNodes().isEmpty() }
        desplaza("gasolinera")
        rule.onNodeWithText("LEJOS").assertExists()
    }

    @Test fun recargaEnElMapaDesdeUnPuntoElegido() {
        val pedidas = mutableListOf<String>()
        Net.fake = { url -> pedidas += url; if (url.startsWith(Chargers.SERVERS[0])) chargersJson else null }
        rule.setContent { AllThisIosApp(Store(), Screen.Chargers) }
        rule.waitForIdle()
        rule.onNodeWithText("Mapa").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("mapa-recarga").assertExists()
        assertEquals(MapPins.spain, MapDesktop.lastFrame)
        desplaza("mapa-elegir")
        rule.onNodeWithTag("mapa-elegir").performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("pin-node/101").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(pedidas.any { "42.8467" in it && "-2.6716" in it }, pedidas.toString())
        rule.onNodeWithTag("origen-mapa").assertExists()
        assertEquals(5_000, MapDesktop.lastPins.single { it.id == MapPins.originId }.radiusMeters)
        rule.onNodeWithTag("pin-node/101").assertTextContains("Iberdrola Centro · 150 kW").performClick()
        rule.waitForIdle()
        desplaza("como-llegar")
        enTarjeta("Iberdrola · CCS 150 kW"); enTarjeta("0,49 EUR/kWh")
        rule.onNodeWithTag("como-llegar").assertTextContains("Cómo llegar").performClick()
        assertEquals("https://maps.apple.com/?daddr=42.85,-2.67&q=Iberdrola%20Centro", Links.opened)
        // Potencia mínima 50 kW (filtros): el de 7,4 kW desaparece del mapa.
        desplaza("filtros")
        rule.onNodeWithTag("filtros").performClick()
        rule.waitForIdle()
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("≥ 50 kW"))
        rule.onNodeWithText("≥ 50 kW").performClick()
        rule.waitForIdle()
        assertEquals(listOf("node/101", MapPins.originId), MapDesktop.lastPins.map { it.id })
        // En la lista, el mismo punto.
        desplaza("lista-o-mapa")
        rule.onNodeWithText("Lista").performClick()
        rule.waitForIdle()
        desplaza("punto-recarga"); rule.onAllNodesWithTag("punto-recarga").assertCountEquals(1)
    }

    @Test fun nuevoLugarColocadoEnElMapa() {
        val store = Store()
        MapDesktop.pickPoint = LatLon(42.85, -2.67)
        rule.setContent { AllThisIosApp(store, Screen.Places) }
        rule.waitForIdle()
        rule.onNodeWithTag("anadir-en-mapa").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("posicion-lugar").assertTextContains("Aún no tiene posición", substring = true)
        assertEquals(MapPins.spain, MapDesktop.lastFrame)
        rule.onNodeWithTag("guardar-lugar").assertIsNotEnabled() // sin posición no se guarda
        desplaza("mapa-elegir")
        rule.onNodeWithTag("mapa-elegir").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("posicion-lugar").assertTextContains("42,85 · −2,67", substring = true)
        rule.onNodeWithText("300 m").performClick()
        rule.waitForIdle()
        assertEquals(300, MapDesktop.lastPins.single().radiusMeters)
        assertEquals(2 * 300 / 111_320.0 * 1.3, MapDesktop.lastFrame!!.latSpan, 1e-6)
        rule.onNodeWithTag("guardar-lugar").assertIsEnabled().performClick()
        rule.waitForIdle()
        val p = store.data.value.places.single()
        assertEquals("Casa", p.name); assertEquals(42.85, p.lat); assertEquals(-2.67, p.lon); assertEquals(300, p.radius)
    }

    @Test fun moverUnLugarYCrearOtroDesdeElMapaDeLaLista() {
        val store = Store()
        val id = store.savePlace(Place("", "Gimnasio", 42.85, -2.67, radius = 300, note = "Toalla", onArrive = true))
        rule.setContent { AllThisIosApp(store, Screen.Places) }
        rule.waitForIdle()
        // Mover: se abre el lugar y se mantiene pulsado el mapa en otro sitio.
        rule.onNodeWithTag("lugar").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("posicion-lugar").assertTextContains("42,85 · −2,67", substring = true)
        MapDesktop.pickPoint = LatLon(42.86, -2.68)
        desplaza("mapa-elegir")
        rule.onNodeWithTag("mapa-elegir").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("guardar-lugar").performClick()
        rule.waitForIdle()
        val movido = store.data.value.places.single()
        assertEquals(Place(id, "Gimnasio", 42.86, -2.68, radius = 300, note = "Toalla", onArrive = true), movido)
        // Crear: mantener pulsado el mapa de la lista abre un lugar nuevo en ese punto.
        MapDesktop.pickPoint = LatLon(42.84, -2.69)
        desplaza("mapa-elegir")
        rule.onNodeWithTag("mapa-elegir").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("posicion-lugar").assertTextContains("42,84 · −2,69", substring = true)
        rule.onNodeWithTag("nombre-lugar").performTextInput("Trabajo")
        rule.onNodeWithTag("guardar-lugar").performClick()
        rule.waitForIdle()
        val nuevo = store.data.value.places.single { it.id != id }
        assertEquals("Trabajo", nuevo.name); assertEquals(42.84, nuevo.lat); assertEquals(-2.69, nuevo.lon); assertEquals(150, nuevo.radius)
    }
}
