package com.allthis.ios

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.allthis.ios.data.GtfsRt
import com.allthis.ios.data.LatLon
import com.allthis.ios.data.MapPins
import com.allthis.ios.data.PinTone
import com.allthis.ios.data.Transit
import com.allthis.ios.data.TransitIndex
import com.allthis.ios.data.TransitRepo
import com.allthis.ios.data.ZipWriter
import com.allthis.ios.ui.MapDesktop
import com.allthis.ios.ui.TransitSection
import kotlinx.coroutines.CompletableDeferred
import kotlinx.datetime.LocalDateTime
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Vehículos de Transporte en el mapa (encargo de Codex): posición GTFS-RT real con id estable, línea y hora; refresco solo
 * mientras se ve, sin peticiones solapadas y con tope; lo caducado se quita y nunca se mueve un vehículo por cuenta de la app.
 * Datos ficticios con el formato oficial. (Los archivos reales de Tuvisa del 22-dic traen vehicle.id del tipo «v-08929c8d»,
 * route_id igual que routes.txt y trip_id distinto del horario: sin destino en ese caso.)
 */
class TransporteMapaTest {
    @get:Rule val rule = createComposeRule()

    private val reloj = Transit.clock
    private val center = LatLon(42.8467, -2.6716)
    private val e = Transit.epoch(LocalDateTime(2026, 12, 18, 10, 0))
    private var ahora = e

    private val trazado = "shape_id,shape_pt_lat,shape_pt_lon,shape_pt_sequence\r\nS1,42.8470,-2.6720,2\r\nS10,40.0,-3.0,1\r\nS1,42.8468,-2.6716,1\r\nS1,42.8900,-2.6990,3\r\n"

    private fun gtfs(shapes: Boolean = false) = ZipWriter.write(listOfNotNull(
        "stops.txt" to "stop_id,stop_name,stop_lat,stop_lon\nP1,Parada Ejemplo,42.8468,-2.6716\nP2,Parada Lejos,42.9,-2.7\n".encodeToByteArray(),
        "routes.txt" to "route_id,route_short_name,route_long_name,route_color\nR1,5,Ejemplo - Centro,ffdd00\nR2,,Circular larga,00aa00\n".encodeToByteArray(),
        "trips.txt" to "route_id,service_id,trip_id,trip_headsign,shape_id\nR1,LAB,T1,CENTRO,S1\n".encodeToByteArray(),
        if (shapes) "shapes.txt" to trazado.encodeToByteArray() else null,
        "calendar.txt" to "service_id,monday,tuesday,wednesday,thursday,friday,saturday,sunday,start_date,end_date\nLAB,1,1,1,1,1,0,0,20260101,20271231\n".encodeToByteArray(),
        "stop_times.txt" to "trip_id,arrival_time,departure_time,stop_id,stop_sequence\nT1,10:05:00,10:05:00,P1,1\nT1,10:20:00,10:20:00,P2,2\n".encodeToByteArray(),
    ))

    // ── protobuf mínimo ──
    private fun varint(v: Long): ByteArray { val o = ArrayList<Byte>(); var x = v; while (true) { if (x and 0x7f.inv().toLong() == 0L) { o += x.toByte(); break }; o += ((x and 0x7f) or 0x80).toByte(); x = x ushr 7 }; return o.toByteArray() }
    private fun field(n: Int, w: Int) = varint(((n shl 3) or w).toLong())
    private fun msg(n: Int, body: ByteArray) = field(n, 2) + varint(body.size.toLong()) + body
    private fun str(n: Int, s: String) = msg(n, s.encodeToByteArray())
    private fun int(n: Int, v: Long) = field(n, 0) + varint(v)
    private fun f32(n: Int, v: Float): ByteArray { val b = v.toRawBits(); return field(n, 5) + byteArrayOf(b.toByte(), (b ushr 8).toByte(), (b ushr 16).toByte(), (b ushr 24).toByte()) }

    private fun coche(id: String, trip: String, route: String, lat: Float, lon: Float, ts: Long, label: String = "") =
        msg(4, msg(1, str(1, trip) + str(5, route)) + msg(2, f32(1, lat) + f32(2, lon)) + int(5, ts) + msg(8, str(1, id) + str(2, label)))
    private fun posiciones(vararg c: ByteArray) = msg(1, int(3, ahora)) + c.mapIndexed { i, b -> msg(2, str(1, "e$i") + b) }.fold(ByteArray(0)) { a, b -> a + b }

    @Before fun antes() { TransitRepo.forget(); Transit.clock = { ahora } }
    @After fun despues() { Transit.clock = reloj; TransitRepo.getText = { null }; TransitRepo.getBytes = { null }; TransitRepo.limits = TransitRepo.Limits(); TransitRepo.forget() }

    private fun servir(pos: suspend () -> ByteArray?) {
        TransitRepo.getText = { url ->
            when (url) {
                TransitIndex.GTFS_INDEX -> """{"data":{"Tuvisa":[{"url":"https://x/t.zip"}]}}"""
                TransitIndex.RT_INDEX -> """{"data":{"Tuvisa":[{"url":"https://x/vehicle_positions.pb"}]}}"""
                else -> null
            }
        }
        TransitRepo.getBytes = { url -> when { url.endsWith("t.zip") -> gtfs(); url.endsWith("vehicle_positions.pb") -> pos(); else -> null } }
    }

    private fun pedir() {
        rule.onNodeWithTag("transporte-ver-operadores").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("transporte-op-Tuvisa").performClick(); rule.waitForIdle()
    }

    private fun vehiculo(id: String) = MapDesktop.lastPins.firstOrNull { it.id == "vehiculo-$id" }
    private fun parada() = MapDesktop.lastPins.firstOrNull { it.id == "parada-P1" }
    private fun enTarjeta(texto: String) = rule.onNode(androidx.compose.ui.test.hasText(texto, substring = true) and
        androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag("transporte-mapa-tarjeta"))).assertExists()
    private fun esperar(cond: () -> Boolean) = rule.waitUntil(5_000) { cond() }

    @Test fun pinesDeParadasYVehiculos() {
        val feed = Transit.load(gtfs())!!
        val cars = GtfsRt.positions(posiciones(
            coche("v1", "T1", "R1", 42.8469f, -2.6717f, e, label = "138"),
            coche("", "T1", "R1", 42.8470f, -2.6718f, e),          // sin id ni rótulo: no se puede seguir, fuera
            coche("v3", "T1", "R1", 43.3f, -2.9f, e),               // a más de 1 km
            coche("v4", "T1", "R1", 42.8466f, -2.6716f, e - 600),  // caducado
            coche("v5", "L5S9_012-LAB", "", 42.8465f, -2.6715f, e), // viaje y línea que no están en el horario
            coche("v6", "X", "R2", 42.8464f, -2.6714f, e),         // línea sin número corto
            coche("v1", "T1", "R1", 42.8460f, -2.6710f, e),         // repetido: cuenta el primero
        ))!!
        val p = MapPins.transit(feed, feed.nearStops(center, 500), cars, center, e)
        assertEquals(listOf("parada-P1", "vehiculo-v1", "vehiculo-v5", "vehiculo-v6"), p.map { it.id })
        assertEquals(PinTone.STOP, p[0].tone)
        val v = p[1]
        assertEquals(PinTone.VEHICLE, v.tone)
        assertEquals("5", v.label)
        assertEquals("Línea 5", v.title)
        assertTrue("Hacia CENTRO" in v.subtitle && "Vehículo 138" in v.subtitle, v.subtitle)
        // La posición es la del operador, sin tocar.
        assertEquals(42.8469, v.position.lat, 1e-4)
        assertEquals("", p[2].label)
        assertTrue("Sin línea" in p[2].title)
        assertFalse("Hacia" in p[2].subtitle)
        assertEquals("Línea Circular larga", p[3].title)
        assertEquals("", p[3].label, "en el globo caben 3 letras")
        // Ninguno de los pines dibuja recorrido: sin círculos ni líneas.
        assertTrue(p.all { it.radiusMeters == null })
    }

    /** shapes.txt se lee por bytes: solo el shape_id pedido (S1, no S10), en el orden de shape_pt_sequence. */
    @Test fun trazadoOficialDelArchivo() {
        val b = ("\uFEFF" + trazado).encodeToByteArray()
        assertEquals(listOf(42.8468, 42.8470, 42.8900), com.allthis.ios.data.TransitShapes.scan(b, "S1").map { it.lat })
        assertEquals(1, com.allthis.ios.data.TransitShapes.scan(b, "S10").size)
        assertTrue(com.allthis.ios.data.TransitShapes.scan(b, "S").isEmpty())
        // Otro orden de columnas y comillas.
        val q = "shape_pt_sequence,shape_id,shape_pt_lon,shape_pt_lat\n2,\"A,1\",-2.0,42.1\n1,\"A,1\",-2.1,42.0\n3,\"B\",-2.2,42.2\n".encodeToByteArray()
        assertEquals(listOf(42.0, 42.1), com.allthis.ios.data.TransitShapes.scan(q, "A,1").map { it.lat })
        // Sin columnas de trazado, nada.
        assertTrue(com.allthis.ios.data.TransitShapes.scan("a,b\n1,2\n".encodeToByteArray(), "1").isEmpty())
        val con = Transit.load(gtfs(shapes = true))!!
        assertTrue(con.hasShape("T1"))
        assertEquals(3, kotlinx.coroutines.runBlocking { TransitRepo.shape(con, "T1") }!!.size)
        val sin = Transit.load(gtfs())!!
        assertFalse(sin.hasShape("T1"))
        assertEquals(emptyList(), kotlinx.coroutines.runBlocking { TransitRepo.shape(sin, "T1") })
    }

    private fun abrirSalida(conTrazado: Boolean) {
        TransitRepo.getText = { url -> if (url == TransitIndex.GTFS_INDEX) """{"data":{"Tuvisa":[{"url":"https://x/t.zip"}]}}""" else null }
        TransitRepo.getBytes = { url -> if (url.endsWith("t.zip")) gtfs(shapes = conTrazado) else null }
        rule.setContent { TransitSection(center) }
        pedir()
        esperar { rule.onAllNodesWithTag("transporte-salida").fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithTag("transporte-salida")[0].performClick()
        esperar { rule.onAllNodesWithTag("transporte-trazado").fetchSemanticsNodes().isNotEmpty() && !hayTexto("Cargando el trazado") }
    }

    /** Abrir una salida dibuja su trazado oficial; al cerrarla se quita. */
    @Test fun abrirSalidaDibujaElTrazadoOficial() {
        abrirSalida(conTrazado = true)
        esperar { MapDesktop.lastLines.size == 1 }
        assertEquals(3, MapDesktop.lastLines.single().points.size)
        rule.onNodeWithTag("transporte-trazado").assertTextContains("Trazado oficial", substring = true)
        rule.onAllNodesWithTag("transporte-salida")[0].performClick()
        esperar { MapDesktop.lastLines.isEmpty() }
    }

    /** Sin trazado publicado no se dibuja ninguna línea (tampoco paradas unidas en recto) y se dice. */
    @Test fun sinTrazadoNoSeDibujaLinea() {
        abrirSalida(conTrazado = false)
        assertTrue(MapDesktop.lastLines.isEmpty())
        rule.onNodeWithTag("transporte-trazado").assertTextContains("no publica el trazado", substring = true)
    }

    private fun hayTexto(s: String) = rule.onAllNodes(androidx.compose.ui.test.hasText(s, substring = true)).fetchSemanticsNodes().isNotEmpty()

    @Test fun elVehiculoSeMueveConLosDatosYLoCaducadoSeQuita() {
        var pos: ByteArray? = posiciones(coche("v1", "T1", "R1", 42.8469f, -2.6717f, e))
        var pedidas = 0
        servir { pedidas++; pos }
        rule.setContent { TransitSection(center) }
        pedir()
        esperar { vehiculo("v1") != null }
        assertNotNull(parada())
        assertEquals(42.8469, vehiculo("v1")!!.position.lat, 1e-4)
        rule.onNodeWithTag("transporte-mapa-nota").assertTextContains("1 vehículo", substring = true)
        val antes = pedidas
        // 20 s después llega otra posición: el mismo vehículo (mismo id) cambia de sitio; no aparece otro.
        ahora = e + 20; pos = posiciones(coche("v1", "T1", "R1", 42.8475f, -2.6720f, e + 20))
        rule.mainClock.advanceTimeBy(20_000)
        esperar { vehiculo("v1")?.position?.lat?.let { abs(it - 42.8475) < 1e-4 } == true }
        assertEquals(antes + 1, pedidas)
        assertEquals(1, MapDesktop.lastPins.count { it.tone == PinTone.VEHICLE })
        // Tocar el vehículo enseña línea y destino.
        rule.onNodeWithTag("pin-vehiculo-v1").performClick(); rule.waitForIdle()
        enTarjeta("Línea 5"); enTarjeta("Hacia CENTRO")
        // El tiempo real deja de responder: la última posición se queda quieta (no se extrapola) y, al caducar, se quita.
        pos = null; ahora = e + 30
        rule.mainClock.advanceTimeBy(20_000)
        esperar { pedidas == antes + 2 }
        assertEquals(42.8475, vehiculo("v1")!!.position.lat, 1e-4)
        ahora = e + 20 + 121
        rule.mainClock.advanceTimeBy(20_000)
        esperar { vehiculo("v1") == null }
        assertNotNull(parada(), "las paradas siguen")
        rule.onNodeWithTag("transporte-mapa-nota").assertTextContains("solo las paradas", substring = true)
        rule.onAllNodesWithTag("transporte-mapa-tarjeta").assertCountEquals(0)
        assertTrue(rule.onAllNodesWithTag("transporte-salida").fetchSemanticsNodes().isNotEmpty(), "los horarios siguen")
    }

    /** Si una petición tarda, no se lanza otra encima; y tras el tope de refrescos se pide pulsar «Actualizar». */
    @Test fun refrescoSinSolaparseYConTope() {
        TransitRepo.limits = TransitRepo.Limits(refreshRounds = 3)
        var vivas = 0; var maxVivas = 0; var pedidas = 0
        val lenta = CompletableDeferred<ByteArray?>()
        servir {
            pedidas++
            if (pedidas == 2) { vivas++; maxVivas = maxOf(maxVivas, vivas); try { lenta.await() } finally { vivas-- } }
            else posiciones(coche("v1", "T1", "R1", 42.8469f, -2.6717f, ahora))
        }
        rule.setContent { TransitSection(center) }
        pedir()
        esperar { vehiculo("v1") != null }
        repeat(4) { rule.mainClock.advanceTimeBy(20_000); rule.waitForIdle() }
        esperar { pedidas == 2 }
        assertEquals(2, pedidas, "la lenta sigue: no se pide otra encima")
        lenta.complete(posiciones(coche("v1", "T1", "R1", 42.8469f, -2.6717f, ahora)))
        repeat(6) { rule.mainClock.advanceTimeBy(20_000); rule.waitForIdle() }
        esperar { rule.onAllNodesWithTag("transporte-mapa-nota").fetchSemanticsNodes().isNotEmpty() && pedidas == 4 }
        assertEquals(4, pedidas, "la inicial y 3 refrescos")
        assertEquals(1, maxVivas)
        rule.onNodeWithTag("transporte-mapa-nota").assertTextContains("Actualizar Tuvisa", substring = true)
    }

    @Test fun alSalirDeLaPantallaNoSeRefresca() {
        var pedidas = 0
        var ver by mutableStateOf(true)
        servir { pedidas++; posiciones(coche("v1", "T1", "R1", 42.8469f, -2.6717f, ahora)) }
        rule.setContent { if (ver) TransitSection(center) }
        pedir()
        esperar { vehiculo("v1") != null }
        val n = pedidas
        ver = false; rule.waitForIdle()
        repeat(3) { rule.mainClock.advanceTimeBy(20_000); rule.waitForIdle() }
        assertEquals(n, pedidas)
    }

    /** Un operador que no publica posiciones: el mapa enseña las paradas y lo dice, sin vehículos. */
    @Test fun sinPosicionesSoloParadas() {
        TransitRepo.getText = { url -> if (url == TransitIndex.GTFS_INDEX) """{"data":{"Tuvisa":[{"url":"https://x/t.zip"}]}}""" else null }
        TransitRepo.getBytes = { url -> if (url.endsWith("t.zip")) gtfs() else null }
        rule.setContent { TransitSection(center) }
        pedir()
        esperar { parada() != null }
        assertEquals(0, MapDesktop.lastPins.count { it.tone == PinTone.VEHICLE })
        rule.onNodeWithTag("transporte-mapa-nota").assertTextContains("no publica posiciones", substring = true)
        rule.onNodeWithTag("pin-parada-P1").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("transporte-mapa-llegar").assertExists()
    }
}
