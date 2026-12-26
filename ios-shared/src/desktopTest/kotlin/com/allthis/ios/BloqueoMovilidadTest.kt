package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.Chargers
import com.allthis.ios.data.Device
import com.allthis.ios.data.Fuel
import com.allthis.ios.data.LatLon
import com.allthis.ios.data.Location
import com.allthis.ios.data.Net
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.Ocr
import com.allthis.ios.data.OpenPrices
import com.allthis.ios.data.Place
import com.allthis.ios.data.QrDevice
import com.allthis.ios.data.Rec
import com.allthis.ios.data.Store
import com.allthis.ios.data.UndoCenter
import com.allthis.ios.data.parkAt
import com.allthis.ios.ui.MobilityCache
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Gasolineras, recarga y comparador conservan filtros, búsqueda y resultados tras un bloqueo, y lo que llega tarde no pisa lo nuevo (26-dic). */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class BloqueoMovilidadTest {
    private val fetch = OpenPrices.fetch
    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-movil").toFile().path)
        UndoCenter.reset(); NodeLock.lockAll(); Biometrics.available = "Face ID"; Biometrics.succeed = true; Device.deleted.clear(); limpia(); OpenPrices.fetch = { null }
    }
    @After fun luego() { limpia(); OpenPrices.fetch = fetch; UndoCenter.reset() }
    private fun limpia() { MobilityCache.fuel = null; MobilityCache.fuelAt = 0; MobilityCache.here = null; MobilityCache.asking = 0; Net.fake = null; Net.slow = null; Location.fake = null; Location.later = null; QrDevice.slow = null; QrDevice.toScan = null; Device.photo = null; Device.slowPhoto = null; Ocr.answer = null; Ocr.release(); Ocr.hold = false }
    private fun con(vararg r: Rec) = Store().also { s -> s.update { it.copy(animationsOn = false, hapticsOn = false, lockOn = true, lockAfterSeconds = 0, records = r.toList()) } }
    private fun en(s: Store, inicio: Screen, alto: Float = 6000f, prueba: SkikoComposeUiTest.() -> Unit) =
        enUnHilo { runSkikoComposeUiTest(Size(390f, alto), Density(1f, 1f)) { setContent { AllThisIosApp(s, inicio) }; waitForIdle(); prueba() } }
    private fun SkikoComposeUiTest.hay(tag: String) = onAllNodesWithTag(tag).fetchSemanticsNodes().size
    private fun SkikoComposeUiTest.dice(t: String) = onAllNodesWithText(t, substring = true).fetchSemanticsNodes().size
    private fun SkikoComposeUiTest.escrito(tag: String) = onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.EditableText].text
    private fun SkikoComposeUiTest.texto(tag: String) = onAllNodes(hasAnyAncestor(hasTestTag(tag))).fetchSemanticsNodes().flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.joinToString("\n") { it.text }
    private fun SkikoComposeUiTest.toca(tag: String) { onNodeWithTag(tag).performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.pulsa(t: String) { onNodeWithText(t).performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.vuelve() { onNodeWithContentDescription("Volver").performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.escribe(vararg v: Pair<String, String>) = v.forEach { (tag, t) -> onNodeWithTag(tag).performTextReplacement(t); waitForIdle() }
    private fun SkikoComposeUiTest.siguen(vararg v: Pair<String, String>) = v.forEach { (tag, t) -> assertEquals(1, hay(tag), "no está $tag"); assertEquals(t, escrito(tag), tag) }
    private fun SkikoComposeUiTest.hasta(que: String, si: () -> Boolean) = runCatching { waitUntil(timeoutMillis = 10_000) { si() } }.getOrElse { throw AssertionError("no llega: $que") }.also { waitForIdle() }
    /** Se sale de AllThis, se bloquea, pasa [entre] y se vuelve a entrar con Face ID. */
    private fun SkikoComposeUiTest.sale(entre: () -> Unit = {}) {
        Biometrics.succeed = false; runOnIdle { Biometrics.background!!.invoke() }; waitForIdle(); assertEquals(1, hay("bloqueo")); entre(); waitForIdle()
        Biometrics.succeed = true; runOnIdle { Biometrics.foreground!!.invoke() }; waitForIdle(); assertEquals(0, hay("bloqueo"))
    }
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

    private val vitoria = LatLon(42.8467, -2.6716)
    private fun SkikoComposeUiTest.enchufa(tag: String) { onNode(isToggleable() and hasAnyAncestor(hasTestTag(tag))).performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.encendido(tag: String) = onAllNodes(isOn() and hasAnyAncestor(hasTestTag(tag))).fetchSemanticsNodes().size
    private fun SkikoComposeUiTest.elegido(t: String) = onAllNodes(isSelected() and hasText(t)).fetchSemanticsNodes().size
    private fun SkikoComposeUiTest.abre(id: String) { runOnIdle { com.allthis.ios.data.IncomingLinks.handle("allthis://abrir?seccion=$id") }; waitForIdle() }

    // ───────────── Gasolineras ─────────────

    private fun gasolineras() = con().also { s -> Net.fake = { if (it == Fuel.URL) fuelJson else null }; s.update { it.copy(places = listOf(Place("h", "Piso", 42.86, -2.68, kind = "HOME"))) } }

    @Test fun filtrosDeGasolineras() {
        en(gasolineras(), Screen.Fuel) {
            Location.fake = vitoria; toca("cerca"); assertEquals(2, hay("gasolinera")); pulsa("Más cerca"); toca("mas-filtros"); enchufa("solo-abiertas"); onNode(hasText("MEDIA") and hasAnyAncestor(hasTestTag("filtro-marca"))).performClick(); waitForIdle(); assertEquals(1, hay("gasolinera"))
            sale(); assertEquals(1, hay("panel-mas-filtros")); assertEquals(1, hay("gasolinera")); assertEquals(1, encendido("solo-abiertas")); assertEquals(1, elegido("Más cerca"))
            escribe("buscar-gasolinera" to "Vitoria"); sale(); siguen("buscar-gasolinera" to "Vitoria"); escribe("buscar-gasolinera" to ""); toca("desde-casa"); sale(); assertEquals(1, hay("origen-casa"))
            pulsa("Mapa"); sale(); assertEquals(1, elegido("Mapa")); assertEquals(0, hay("gasolinera"))
        }
    }

    /** La ubicación que llega con la app bloqueada vale; la que llega tarde no borra lo que se está escribiendo ni cambia lo elegido después. */
    @Test fun ubicacionTardia() {
        var llega: ((LatLon?, String?) -> Unit)? = null; Location.later = { llega = it }
        en(gasolineras(), Screen.Fuel) {
            toca("cerca"); sale { llega!!(vitoria, null) }; assertEquals(2, hay("gasolinera")); assertEquals(0, dice("Buscando dónde estás"))
            toca("cerca"); escribe("buscar-gasolinera" to "Bara"); runOnIdle { llega!!(vitoria, null) }; waitForIdle(); siguen("buscar-gasolinera" to "Bara"); escribe("buscar-gasolinera" to "")
            toca("cerca"); toca("desde-casa"); runOnIdle { llega!!(vitoria, null) }; waitForIdle(); assertEquals(1, hay("origen-casa"))
        }
    }

    /** Lo que se elige después de un bloqueo también gana a una ubicación o una foto pedida antes, y lo que está en marcha se sigue diciendo. */
    @Test fun elegidoTrasElBloqueo() {
        var llega: ((LatLon?, String?) -> Unit)? = null; Location.later = { llega = it }; val s = gasolineras()
        for (p in listOf(Screen.Fuel, Screen.Chargers)) en(s, p) {
            toca("cerca"); sale(); assertEquals(1, dice("Buscando dónde estás"), "$p"); toca("desde-casa"); assertEquals(0, dice("Buscando dónde estás")); runOnIdle { llega!!(vitoria, null) }; waitForIdle(); assertEquals(1, hay("origen-casa"), "$p")
        }
        var foto: (() -> Unit)? = null; QrDevice.slow = { foto = it }; QrDevice.toScan = dos; val espera = CompletableDeferred<Unit>(); OpenPrices.fetch = { espera.await(); null }
        en(con(), Screen.PriceCompare) {
            toca("comparar-foto"); sale(); escribe("comparar-texto" to uno); runOnIdle { foto!!() }; waitForIdle(); siguen("comparar-texto" to uno)
            toca("comparar-buscar"); assertEquals(1, dice("Buscando…")); sale(); assertEquals(1, dice("Buscando…")); espera.complete(Unit); hasta("acabar") { dice("Buscando…") == 0 }
        }
    }

    /** Bloquearse mientras se descarga el listado no lo pide dos veces, y al acabar se ve. */
    @Test fun unaSolaDescarga() {
        val s = gasolineras(); val fines = mutableListOf<(String?) -> Unit>(); Net.fake = null
        Net.slow = { url, fin -> if (url == Fuel.URL) fines += fin else fin(null) }
        en(s, Screen.Fuel) { assertEquals(1, hay("estado-gasolineras")); sale(); sale(); assertEquals(1, fines.size); runOnIdle { fines[0](fuelJson) }; hasta("el listado") { hay("estado-gasolineras") == 0 }; Location.fake = vitoria; toca("cerca"); assertEquals(2, hay("gasolinera")); assertEquals(1, fines.size) }
    }

    /** Una descarga vieja que falla no cierra la nueva ni dice que no hay conexión mientras esta sigue. */
    @Test fun descargaViejaQueFalla() {
        val s = gasolineras(); Net.fake = null; val fines = mutableListOf<(String?) -> Unit>(); Net.slow = { url, fin -> if (url == Fuel.URL || url == Fuel.URL_OLD) fines += fin else fin(null) }
        en(s, Screen.Fuel) {
            fun acaba(i: Int, t: String?) { runOnIdle { fines[i](t) }; waitForIdle() }
            assertEquals(1, fines.size); acaba(0, null); assertEquals(2, fines.size); sale(); assertEquals(2, fines.size)
            MobilityCache.asking -= 61_000; sale(); assertEquals(3, fines.size); acaba(1, null); assertEquals(0, dice("No se pudieron descargar")); sale(); assertEquals(3, fines.size)
            acaba(2, fuelJson); assertEquals(0, hay("estado-gasolineras")); Location.fake = vitoria; toca("cerca"); assertEquals(2, hay("gasolinera"))
        }
    }

    /** Sin conexión se enseña la copia guardada, con su aviso, leyéndola una sola vez al fallar; sin copia, se dice. */
    @Test fun gasolinerasSinConexion() {
        en(gasolineras().also { Net.fake = { null } }, Screen.Fuel) { assertEquals(1, dice("No se pudieron descargar")) }
        limpia(); com.allthis.ios.data.FuelCache.save(fuelJson, Store.now() - 3 * 3_600_000L); val fines = mutableListOf<(String?) -> Unit>(); Net.slow = { _, fin -> fines += fin }; var leidas = 0
        en(con(), Screen.Fuel) {
            com.allthis.ios.data.AppDisk.onReadText = { if (it.endsWith("minetur.json")) leidas++ }
            try { runOnIdle { fines[0](null) }; waitForIdle(); runOnIdle { fines[1](null) }; waitForIdle() } finally { com.allthis.ios.data.AppDisk.onReadText = null }
            assertEquals(1, leidas); assertEquals(0, hay("estado-gasolineras")); Location.fake = vitoria; toca("cerca"); assertEquals(2, hay("gasolinera"))
        }
    }

    /** Si se cambia dónde está la casa en otra pantalla, no se dice «alrededor de» ella con el sitio viejo. */
    @Test fun casaQueSeMueve() {
        val s = gasolineras(); en(s, Screen.Fuel) { toca("desde-casa"); assertEquals(1, hay("origen-casa")); s.update { it.copy(places = listOf(Place("h", "Piso", 42.5, -2.1, kind = "HOME"))) }; waitForIdle(); assertEquals(0, hay("origen-casa")) }
    }

    // ───────────── Recarga ─────────────

    @Test fun puntosDeRecarga() {
        val s = con(); var veces = 0; Net.fake = { url -> if (url.startsWith(Chargers.SERVERS[0])) { veces++; chargersJson } else null }; var llega: ((LatLon?, String?) -> Unit)? = null; Location.later = { llega = it }; s.update { it.copy(places = listOf(Place("h", "Piso", 42.86, -2.68, kind = "HOME"))) }
        en(s, Screen.Chargers) {
            toca("filtros"); toca("cerca"); sale { llega!!(vitoria, null) }; hasta("los puntos") { hay("punto-recarga") > 0 }; val n = hay("punto-recarga"); assertEquals(1, hay("panel-filtros")); assertEquals(1, veces)
            // Volver de un bloqueo no los busca otra vez: siguen ahí.
            sale(); assertEquals(n, hay("punto-recarga")); assertEquals(1, veces); assertEquals(0, hay("estado-recarga"))
            toca("cerca"); toca("desde-casa"); runOnIdle { llega!!(vitoria, null) }; waitForIdle(); assertEquals(1, hay("origen-casa")); hasta("los de casa") { veces == 2 && hay("estado-recarga") == 0 }; pulsa("Mapa"); sale(); assertEquals(1, elegido("Mapa")); assertEquals(1, hay("origen-casa") + hay("mapa-recarga").coerceAtMost(1) - 1)
        }
    }

    /** Lo que falla en un sitio o radio no se queda pegado sobre los puntos de otro, ni al revés. */
    @Test fun recargaSinMensajesPegados() {
        val s = con(); var va = true; Net.fake = { url -> if (va && url.startsWith(Chargers.SERVERS[0])) chargersJson else null }; Location.fake = vitoria; s.update { it.copy(places = listOf(Place("h", "Piso", 42.86, -2.68, kind = "HOME"))) }
        fun SkikoComposeUiTest.falla() { mainClock.advanceTimeBy(15_000); hasta("fallar") { dice("saturados") == 1 } }
        en(s, Screen.Chargers) {
            pulsa("10 km"); toca("cerca"); hasta("los puntos") { hay("punto-recarga") > 0 }; val n = hay("punto-recarga")
            va = false; pulsa("25 km"); falla(); pulsa("10 km"); assertEquals(0, hay("estado-recarga")); assertEquals(n, hay("punto-recarga"))
            // Desde casa sin red: no se enseñan los de antes como si fueran de aquí.
            toca("desde-casa"); assertEquals(0, hay("punto-recarga")); falla(); assertEquals(0, hay("punto-recarga")); toca("cerca"); assertEquals(0, hay("estado-recarga")); assertEquals(n, hay("punto-recarga"))
            // Sin permiso de ubicación: el error se va al elegir otra cosa.
            Location.fake = null; toca("cerca"); assertEquals(1, hay("estado-recarga")); assertEquals(n, hay("punto-recarga")); va = true; toca("desde-casa"); hasta("los de casa") { hay("punto-recarga") > 0 }; assertEquals(0, hay("estado-recarga"))
        }
    }

    /** Pulsar varias veces el mismo sitio mientras se busca no pide los puntos otra vez; si falló, sí. El aviso de la ubicación no tapa el de los puntos. */
    @Test fun recargaMismoSitio() {
        val s = con(); val fines = mutableListOf<(String?) -> Unit>(); var cae = false; Net.slow = { url, fin -> if (!cae && url.startsWith(Chargers.SERVERS[0])) fines += fin else fin(null) }; s.update { it.copy(places = listOf(Place("h", "Piso", 42.86, -2.68, kind = "HOME"))) }; Location.fake = vitoria
        en(s, Screen.Chargers) {
            toca("cerca"); assertEquals(1, fines.size); toca("cerca"); toca("cerca"); assertEquals(1, fines.size); toca("desde-casa"); assertEquals(2, fines.size); toca("desde-casa"); assertEquals(2, fines.size)
            Location.fake = null; toca("cerca"); assertTrue("Buscando puntos" in texto("estado-recarga"), texto("estado-recarga")); assertTrue(texto("estado-recarga").trim().lines().size == 2)
            cae = true; runOnIdle { fines[1](null) }; mainClock.advanceTimeBy(15_000); hasta("fallar") { dice("saturados") == 1 }; cae = false; val n = fines.size; toca("desde-casa"); hasta("otra vez") { fines.size == n + 1 }
        }
    }

    /** Si no se pudieron descargar, al volver se intenta otra vez. */
    @Test fun recargaSinRespuesta() {
        var va = false; Net.fake = { url -> if (va && url.startsWith(Chargers.SERVERS[0])) chargersJson else null }; Location.fake = vitoria
        en(con(), Screen.Chargers) { toca("cerca"); mainClock.advanceTimeBy(15_000); hasta("decirlo") { dice("saturados") == 1 }; sale { va = true }; hasta("los puntos") { hay("punto-recarga") > 0 } }
    }

    // ───────────── Comparador ─────────────

    private val uno = "4006381333931"; private val dos = "8410100000008"
    private fun precios(cod: String, nombre: String, euros: String): (String) -> String? = { u ->
        if (cod !in u) null else if ("/prices?" in u) """{"items":[{"id":1,"price":$euros,"currency":"EUR","date":"2026-12-01","product_code":"$cod","location":{"osm_name":"Tienda $nombre","osm_address_city":"Vitoria"}}]}""" else """{"product_name":"$nombre","product_quantity":500,"product_quantity_unit":"g"}"""
    }

    @Test fun productoComparado() {
        val p = precios(uno, "Rotulador", "1.50"); val espera = CompletableDeferred<Unit>(); OpenPrices.fetch = { espera.await(); p(it) }
        en(con(), Screen.PriceCompare) {
            escribe("comparar-texto" to uno); toca("comparar-buscar"); sale(); espera.complete(Unit); hasta("los precios") { hay("comparar-resumen") == 1 }; siguen("comparar-texto" to uno, "comparar-nombre" to "Rotulador"); assertTrue(dice("1,50") > 0)
            escribe("comparar-nombre" to "Rotu", "comparar-variante" to "azul", "comparar-objetivo" to "1,2"); sale(); siguen("comparar-nombre" to "Rotu", "comparar-variante" to "azul", "comparar-objetivo" to "1,2"); assertEquals(1, hay("comparar-resumen"))
        }
    }

    /** Dos productos seguidos: los precios del primero, que llegan después, no se enseñan como del segundo. */
    @Test fun dosProductosSeguidos() {
        val a = precios(uno, "Rotulador", "1.50"); val b = precios(dos, "Aceite", "9.00"); val espera = CompletableDeferred<Unit>(); var delPrimero = 0; OpenPrices.fetch = { u -> if (uno in u) { delPrimero++; espera.await(); a(u) } else b(u) }
        en(con(), Screen.PriceCompare) {
            QrDevice.toScan = uno; toca("comparar-escanear"); QrDevice.toScan = dos; toca("comparar-escanear"); hasta("el segundo") { dice("9,00") > 0 }; espera.complete(Unit); waitForIdle()
            siguen("comparar-texto" to dos, "comparar-nombre" to "Aceite"); assertTrue(dice("9,00") > 0); assertEquals(0, dice("1,50")); assertEquals(1, dice("Buscar")- dice("Buscar en tiendas")); assertEquals(1, delPrimero, "ya no se piden los precios del primero")
        }
    }

    /** Lo mismo con un bloqueo entre medias: la respuesta del primero, que llega al final, no pisa al segundo. */
    @Test fun dosProductosConBloqueo() {
        val a = precios(uno, "Rotulador", "1.50"); val b = precios(dos, "Aceite", "9.00"); val espera = CompletableDeferred<Unit>(); OpenPrices.fetch = { u -> if (uno in u) { espera.await(); a(u) } else b(u) }
        en(con(), Screen.PriceCompare) {
            QrDevice.toScan = uno; toca("comparar-escanear"); sale(); QrDevice.toScan = dos; toca("comparar-escanear"); hasta("el segundo") { dice("9,00") > 0 }; espera.complete(Unit); waitForIdle(); siguen("comparar-nombre" to "Aceite"); assertTrue(dice("9,00") > 0); assertEquals(0, dice("1,50"))
        }
    }

    /** Un aviso normal no se vuelve rojo, como si fuera un error, tras un bloqueo. */
    @Test fun avisoNoEsError() {
        Device.photo = "tmp/a.jpg"; Ocr.answer = { "Galletas de ejemplo" }
        en(con(), Screen.PriceCompare) {
            fun color(): androidx.compose.ui.graphics.Color { val l = mutableListOf<androidx.compose.ui.text.TextLayoutResult>(); onNodeWithTag("comparar-mensaje").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action!!(l); return l.single().layoutInput.style.color }
            toca("comparar-etiqueta"); val aviso = color(); sale(); assertEquals(aviso, color()); QrDevice.toScan = "HOLA"; toca("comparar-escanear"); assertTrue(color() != aviso)
        }
    }

    @Test fun candidatosYFoto() {
        OpenPrices.fetch = { u -> if ("search.pl" in u) """{"products":[{"code":"$uno","product_name":"Aceite uno","brands":"Marca","quantity":"1 l"},{"code":"$dos","product_name":"Aceite dos","brands":"Marca","quantity":"2 l"}]}""" else null }
        en(con(), Screen.PriceCompare) {
            escribe("comparar-texto" to "aceite"); toca("comparar-buscar"); hasta("los candidatos") { hay("comparar-candidato") == 2 }; sale(); assertEquals(2, hay("comparar-candidato"))
            // Una foto que se lee con la app bloqueada.
            var llega: (() -> Unit)? = null; QrDevice.slow = { llega = it }; QrDevice.toScan = dos; toca("comparar-foto"); sale { llega!!() }; hasta("el producto") { hay("comparar-producto") == 1 }; siguen("comparar-texto" to dos); assertEquals(1, hay("comparar-mensaje"))
            sale(); assertEquals(1, hay("comparar-mensaje")); assertEquals(0, hay("comparar-candidato"))
        }
    }

    /** Una foto lenta no pisa lo que se busca después; de dos, manda la última que se pidió. */
    @Test fun fotosQueLleganTarde() {
        val p = precios(uno, "Rotulador", "1.50"); val b = precios(dos, "Aceite", "9.00"); OpenPrices.fetch = { u -> p(u) ?: b(u) }; val llegan = mutableListOf<() -> Unit>(); QrDevice.slow = { llegan += it }; Device.slowPhoto = { llegan += it }
        en(con(), Screen.PriceCompare) {
            fun llega(i: Int) { runOnIdle { llegan[i]() }; waitForIdle() }
            QrDevice.toScan = dos; toca("comparar-foto"); escribe("comparar-texto" to uno); toca("comparar-buscar"); hasta("el buscado") { hay("comparar-resumen") == 1 }; llega(0); siguen("comparar-texto" to uno); QrDevice.toScan = null; llega(0); assertEquals(0, hay("comparar-mensaje"))
            // Empezar otra comparación deja sin efecto la foto pedida antes.
            QrDevice.toScan = dos; toca("comparar-foto"); toca("comparar-otro"); llega(1); siguen("comparar-texto" to ""); assertEquals(0, hay("comparar-producto")); llegan.removeAt(1); escribe("comparar-texto" to uno); toca("comparar-buscar"); hasta("otra vez el buscado") { hay("comparar-resumen") == 1 }
            // Dos etiquetas: la primera se está leyendo cuando se pide la segunda.
            toca("comparar-otro"); assertEquals(0, hay("comparar-producto")); siguen("comparar-texto" to ""); Ocr.hold = true; Device.photo = "tmp/a.jpg"; Ocr.answer = { "Galletas de ejemplo" }; toca("comparar-etiqueta"); llega(1); assertEquals(1, dice("Mirando la foto"))
            toca("comparar-etiqueta"); Ocr.release(); waitForIdle(); assertTrue("Galletas" in escrito("comparar-texto")); Ocr.hold = false; Ocr.answer = { "Aceite de ejemplo" }; Device.photo = "tmp/b.jpg"; llega(2); assertTrue("Aceite" in escrito("comparar-texto"), escrito("comparar-texto")); assertEquals(1, dice("Puede ser «Aceite"))
            Device.deleted.clear(); llega(1); assertEquals(1, dice("Puede ser «Aceite")); assertTrue(Device.deleted.isNotEmpty())
            // Leyéndose dos a la vez, acabar la primera no quita el aviso de la segunda.
            Ocr.hold = true; toca("comparar-etiqueta"); toca("comparar-etiqueta"); llega(3); llega(4); Ocr.release(1); waitForIdle(); assertEquals(1, dice("Mirando la foto")); Ocr.release(); waitForIdle(); assertEquals(1, dice("Puede ser «Aceite"))
            // Mientras se lee, se escribe otra cosa: se quita «Mirando» y manda lo escrito.
            Ocr.hold = true; toca("comparar-etiqueta"); llega(5); assertEquals(1, dice("Mirando la foto")); escribe("comparar-texto" to "leche"); Ocr.release(); waitForIdle(); siguen("comparar-texto" to "leche"); assertEquals(0, dice("Mirando la foto"))
        }
    }

    /** Un código que no es de producto deja sin efecto la búsqueda que aún no ha contestado; el precio objetivo no pasa de un producto a otro. */
    @Test fun loUltimoManda() {
        val b = precios(dos, "Aceite", "9.00"); val p = precios(uno, "Rotulador", "1.50"); val espera = CompletableDeferred<Unit>(); OpenPrices.fetch = { u -> if ("search.pl" in u) { espera.await(); """{"products":[{"code":"$uno","product_name":"Leche","brands":"M","quantity":"1 l"}]}""" } else b(u) ?: p(u) }
        en(con(), Screen.PriceCompare) {
            escribe("comparar-texto" to "leche"); toca("comparar-buscar"); QrDevice.toScan = "HOLA"; toca("comparar-escanear"); assertEquals(1, dice("no es un código de producto")); espera.complete(Unit); waitForIdle(); assertEquals(1, dice("no es un código de producto")); assertEquals(0, hay("comparar-candidato"))
            QrDevice.toScan = uno; toca("comparar-escanear"); hasta("uno") { hay("comparar-resumen") == 1 }; escribe("comparar-objetivo" to "1,2"); QrDevice.toScan = dos; toca("comparar-escanear"); hasta("dos") { dice("9,00") > 0 }; siguen("comparar-objetivo" to "")
        }
    }

    /** Un producto que esperaba sus precios no se queda a medias si lo siguiente que se lee no es un producto o solo propone un nombre. */
    @Test fun productoAMedias() {
        val p = precios(uno, "Rotulador", "1.50"); var espera = CompletableDeferred<Unit>(); OpenPrices.fetch = { espera.await(); p(it) }; Device.photo = "tmp/a.jpg"; Ocr.answer = { "Galletas de ejemplo\nIntegrales con avena" }
        en(con(), Screen.PriceCompare) {
            QrDevice.toScan = uno; toca("comparar-escanear"); assertEquals(1, hay("comparar-producto")); QrDevice.toScan = "HOLA"; toca("comparar-escanear"); assertEquals(0, hay("comparar-producto")); assertEquals(1, dice("no es un código de producto")); assertEquals(0, dice("Buscando…"))
            QrDevice.toScan = uno; toca("comparar-escanear"); toca("comparar-etiqueta"); assertEquals(1, dice("Puede ser «")); assertEquals(0, hay("comparar-producto")); espera.complete(Unit); waitForIdle(); assertEquals(0, hay("comparar-producto")); assertEquals(1, dice("Puede ser «"))
            // Con los precios ya vistos, se conserva.
            toca("comparar-escanear"); hasta("los precios") { hay("comparar-resumen") == 1 }; QrDevice.toScan = "HOLA"; toca("comparar-escanear"); assertEquals(1, hay("comparar-resumen"))
        }
    }

    /** Con candidatos en pantalla, otro nombre leído en una foto los quita; el error de una foto no lo borra la búsqueda que acaba después. */
    @Test fun candidatosViejos() {
        val espera = CompletableDeferred<Unit>(); OpenPrices.fetch = { u -> if ("search.pl" in u) { if ("leche" in u) espera.await(); """{"products":[{"code":"$uno","product_name":"Aceite uno","brands":"Marca","quantity":"1 l"}]}""" } else null }; Device.photo = "tmp/a.jpg"; Ocr.answer = { "Galletas de ejemplo" }
        en(con(), Screen.PriceCompare) {
            escribe("comparar-texto" to "aceite"); toca("comparar-buscar"); hasta("los candidatos") { hay("comparar-candidato") == 1 }; toca("comparar-etiqueta"); assertEquals(1, dice("Puede ser «")); assertEquals(0, hay("comparar-candidato"))
            toca("comparar-buscar"); hasta("otra vez") { hay("comparar-candidato") == 1 }; escribe("comparar-texto" to "leche"); toca("comparar-buscar"); assertEquals(0, hay("comparar-candidato")); Ocr.answer = { "" }; toca("comparar-etiqueta"); assertEquals(1, dice("No he reconocido"), "antes")
            espera.complete(Unit); hasta("los candidatos") { hay("comparar-candidato") == 1 }; assertEquals(1, dice("No he reconocido"), "después")
        }
    }

    /** Con «Precios y deseos» protegida, los resultados que acaban de llegar no se ven hasta abrirla. */
    @Test fun deseosProtegidos() {
        val s = con(Rec("a", "wish", "Rotulador", amountCents = 200, note = "Código EAN-13 $uno")); s.update { it.copy(lockedNodes = listOf("shopping.prices")) }; val espera = CompletableDeferred<Unit>(); val p = precios(uno, "Rotulador", "1.50"); OpenPrices.fetch = { espera.await(); p(it) }
        en(s, Screen.PriceCompare) {
            assertEquals(0, hay("precios-actualizar")); runOnIdle { NodeLock.unlock("shopping.prices") }; waitForIdle(); toca("precios-actualizar"); sale { espera.complete(Unit) }; assertEquals(0, hay("precios-resultado")); assertEquals(0, dice("Rotulador"))
            runOnIdle { NodeLock.unlock("shopping.prices") }; waitForIdle(); hasta("el resultado") { hay("precios-resultado") == 1 }
        }
    }

    /** La copia temporal de una foto elegida se borra en todas las pantallas que la guardan. */
    @Test fun copiasTemporales() {
        val f = java.io.File.createTempFile("foto", ".jpg").also { java.io.ByteArrayOutputStream().let { o -> javax.imageio.ImageIO.write(java.awt.image.BufferedImage(8, 8, 1), "jpg", o); it.writeBytes(o.toByteArray()) } }; Device.photo = f.path
        for ((pantalla, tag) in listOf(Screen.CountdownEdit(null) to "elegir-foto-evento", Screen.MemberEdit(null) to "persona-foto", Screen.Settings to "elegir-foto", Screen.Records("garage.parking") to "foto-aparcar")) { Device.deleted.clear()
            val s = con(); if (tag == "foto-aparcar") s.parkAt(42.8, -2.6, "Calle de prueba")
            en(s, pantalla) { onNodeWithTag(tag).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); waitForIdle(); assertEquals(1, Device.deleted.count { it == f.path }, tag) }
        }; f.delete()
    }

    /** «Actualizar precios» acaba aunque la app se bloquee; al salir del comparador deja de preguntar. */
    @Test fun deseosConElBloqueo() {
        val s = con(Rec("a", "wish", "Rotulador", amountCents = 200, note = "Código EAN-13 $uno"), Rec("b", "wish", "Aceite", amountCents = 900, note = "Código EAN-13 $dos")); val p = precios(uno, "Rotulador", "1.50"); val b = precios(dos, "Aceite", "9.00"); var espera = CompletableDeferred<Unit>(); var pedidas = 0; OpenPrices.fetch = { u -> pedidas++; espera.await(); p(u) ?: b(u) }
        en(s, Screen.Home) {
            abre("shopping.compare"); toca("precios-actualizar"); sale(); assertEquals(1, dice("Actualizando…")); sale { espera.complete(Unit) }; hasta("acabar") { hay("precios-resumen") == 1 }; assertEquals(2, hay("precios-resultado")); toca("precios-guardar-a"); assertEquals(150L, s.data.value.records.first { it.id == "a" }.amountCents); sale(); assertEquals(2, hay("precios-resultado")); assertEquals(1, dice("Guardado en el deseo"))
            // Mirar un producto y volver no los pierde.
            escribe("comparar-texto" to uno); toca("comparar-buscar"); assertEquals(0, hay("precios-actualizar")); sale(); toca("comparar-otro"); assertEquals(2, hay("precios-resultado")); assertEquals(1, dice("Guardado en el deseo"))
            s.update { d -> d.copy(records = d.records.filter { it.id != "b" }) }; waitForIdle(); assertEquals(1, hay("precios-resultado"))
            s.update { d -> d.copy(records = d.records + Rec("b", "wish", "Aceite", note = "Código EAN-13 $dos")) }; espera = CompletableDeferred(); pedidas = 0; waitForIdle(); toca("precios-actualizar"); assertEquals(1, pedidas); vuelve(); espera.complete(Unit); waitForIdle(); assertEquals(1, pedidas)
        }
    }

    /** La foto de una etiqueta: se propone el nombre al volver y la copia se borra, también si ya se salió. */
    @Test fun etiquetaTardia() {
        Device.photo = "tmp/etiqueta.jpg"; Ocr.answer = { "Galletas de ejemplo integrales\n1,25 €" }; var llega: (() -> Unit)? = null; Device.slowPhoto = { llega = it }; var pedidas = 0; OpenPrices.fetch = { pedidas++; null }
        en(con(), Screen.Home) {
            abre("shopping.compare"); toca("comparar-etiqueta"); sale { llega!!() }; hasta("leerla") { dice("Puede ser") == 1 }; assertTrue("Galletas" in escrito("comparar-texto")); assertTrue("tmp/etiqueta.jpg" in Device.deleted)
            sale(); assertTrue("Galletas" in escrito("comparar-texto")); assertEquals(1, dice("Puede ser"))
            // Mientras se lee otra, se escribe a mano: manda lo escrito.
            toca("comparar-etiqueta"); escribe("comparar-texto" to "leche"); Device.deleted.clear(); runOnIdle { llega!!() }; hasta("borrarla") { "tmp/etiqueta.jpg" in Device.deleted }; siguen("comparar-texto" to "leche"); assertEquals(0, dice("Mirando la foto"))
            Device.deleted.clear(); Ocr.answer = { uno }; toca("comparar-etiqueta"); vuelve(); assertEquals(0, hay("comparar-lista")); runOnIdle { llega!!() }; hasta("borrarla") { "tmp/etiqueta.jpg" in Device.deleted }; assertEquals(0, pedidas); abre("shopping.compare"); siguen("comparar-texto" to "")
            // Un código leído después de salir no hace ninguna pregunta por internet.
            QrDevice.slow = { llega = it }; QrDevice.toScan = uno; toca("comparar-foto"); vuelve(); runOnIdle { llega!!() }; waitForIdle(); assertEquals(0, pedidas)
        }
    }
}
