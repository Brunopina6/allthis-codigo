package com.allthis.ios

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextContains
import com.allthis.ios.data.GtfsCsv
import com.allthis.ios.data.GtfsRt
import com.allthis.ios.data.LatLon
import com.allthis.ios.data.Transit
import com.allthis.ios.data.TransitCards
import com.allthis.ios.data.TransitIndex
import com.allthis.ios.data.TransitRepo
import com.allthis.ios.data.ZipWriter
import com.allthis.ios.ui.TransitSection
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * «A mi alrededor», parte 2 (encargo de Codex): transporte con Moveuskadi. Datos ficticios con el formato oficial GTFS y GTFS-RT.
 * (Comprobado aparte, sin subirlo, con los archivos reales de Tuvisa del 18-dic: 368 paradas, 6572 viajes, 186 viajes en directo.)
 */
class TransporteTest {
    @get:Rule val rule = createComposeRule()

    private val center = LatLon(42.8467, -2.6716)

    private fun gtfs(withCalendar: Boolean = true) = ZipWriter.write(listOfNotNull(
        "stops.txt" to "stop_id,stop_name,stop_lat,stop_lon,location_type\nP1,\"Parada Ejemplo, 1\",42.8468,-2.6716,0\nP2,Parada Lejos,42.9,-2.7,\nE1,Estación,42.8467,-2.6716,1\n".encodeToByteArray(),
        "routes.txt" to "route_id,route_short_name,route_long_name,route_color\nR1,5,Ejemplo - Centro,ffdd00\n".encodeToByteArray(),
        "trips.txt" to "route_id,service_id,trip_id,trip_headsign\nR1,LAB,T1,CENTRO\nR1,LAB,T2,CENTRO\nR1,FIN,T3,FIESTA\nR1,LAB,T4,NOCHE\n".encodeToByteArray(),
        if (withCalendar) "calendar.txt" to "service_id,monday,tuesday,wednesday,thursday,friday,saturday,sunday,start_date,end_date\nLAB,1,1,1,1,1,0,0,20260101,20271231\n".encodeToByteArray() else null,
        "calendar_dates.txt" to "service_id,date,exception_type\nFIN,20261218,1\nLAB,20261225,2\n".encodeToByteArray(),
        "stop_times.txt" to ("trip_id,arrival_time,departure_time,stop_id,stop_sequence,pickup_type\r\n" +
            "T1,10:05:00,10:05:00,P1,1,0\r\nT2,10:40:00,10:40:00,P1,1,0\r\nT3,11:00:00,11:00:00,P1,1,0\r\n" +
            "T1,09:00:00,09:00:00,P2,2,0\r\nT4,24:30:00,24:30:00,P1,1,0\r\nT2,13:00:00,13:00:00,P1,2,1\r\n").encodeToByteArray(),
    ))

    // ── protobuf mínimo para las pruebas ──
    private fun varint(v: Long): ByteArray { val o = ArrayList<Byte>(); var x = v; while (true) { if (x and 0x7f.inv().toLong() == 0L) { o += x.toByte(); break }; o += ((x and 0x7f) or 0x80).toByte(); x = x ushr 7 }; return o.toByteArray() }
    private fun field(n: Int, w: Int) = varint(((n shl 3) or w).toLong())
    private fun msg(n: Int, body: ByteArray) = field(n, 2) + varint(body.size.toLong()) + body
    private fun str(n: Int, s: String) = msg(n, s.encodeToByteArray())
    private fun int(n: Int, v: Long) = field(n, 0) + varint(v)
    private fun f32(n: Int, v: Float): ByteArray { val b = v.toRawBits(); return field(n, 5) + byteArrayOf(b.toByte(), (b ushr 8).toByte(), (b ushr 16).toByte(), (b ushr 24).toByte()) }

    private fun tripUpdates(): ByteArray {
        val stu1 = str(4, "P1") + msg(3, int(1, 120)) // +2 min en P1 (departure)
        val t1 = msg(3, msg(1, str(1, "T1")) + msg(2, stu1))
        val t2 = msg(3, msg(1, str(1, "T2")) + msg(2, str(4, "P9") + msg(2, int(1, -60))))
        return msg(1, int(1, 2)) + msg(2, str(1, "e1") + t1) + msg(2, str(1, "e2") + t2)
    }

    private fun positions(): ByteArray {
        val v1 = msg(4, msg(1, str(1, "T1") + str(5, "R1")) + msg(2, f32(1, 42.8469f) + f32(2, -2.6717f)) + msg(8, str(1, "v1") + str(2, "138")))
        val v2 = msg(4, msg(1, str(1, "T2")) + msg(2, f32(1, 43.3f) + f32(2, -2.9f)))
        return msg(2, str(1, "a") + v1) + msg(2, str(1, "b") + v2)
    }

    @Before fun antes() { TransitRepo.forget() }
    @After fun despues() { TransitRepo.getText = { null }; TransitRepo.getBytes = { null }; TransitRepo.forget() }

    @Test fun indiceOficialConYSinTiempoReal() {
        val g = """{"data":{"Tuvisa":[{"format":"GTFS","url":"https://x/tuvisa/gtfs_tuvisa.zip"}],"Irunbus":[{"url":"https://x/irun.zip"}],"Roto":[{"url":"no-zip"}]}}"""
        val rt = """{"data":{"Tuvisa":[{"url":"https://x/tuvisa/gtfsrt_tuvisa_trip_updates.pb"},{"url":"https://x/tuvisa/gtfsrt_tuvisa_vehicle_positions.pb"}]}}"""
        val l = TransitIndex.parse(g, rt)
        assertEquals(listOf("Irunbus", "Tuvisa"), l.map { it.name })
        assertNull(l[0].tripUpdates)
        assertTrue(l[1].tripUpdates!!.endsWith("trip_updates.pb"))
        assertTrue(l[1].positions!!.endsWith("vehicle_positions.pb"))
        assertTrue(TransitIndex.parse("{roto", rt).isEmpty())
        assertTrue(TransitIndex.parse(null, null).isEmpty())
        // AlavaBus usa otros nombres.
        val a = TransitIndex.parse("""{"data":{"AlavaBus":[{"url":"https://x/a.zip"}]}}""", """{"data":{"AlavaBus":[{"url":"https://x/tripUpdate.bin"},{"url":"https://x/position.bin"}]}}""")
        assertNotNull(a.single().tripUpdates); assertNotNull(a.single().positions)
    }

    @Test fun csvConComillasYHoras() {
        assertEquals(listOf("P1", "Parada, 1", "x\"y"), GtfsCsv.split("P1,\"Parada, 1\",\"x\"\"y\""))
        assertEquals(36000 + 300, Transit.seconds("10:05:00"))
        assertEquals(88200, Transit.seconds("24:30:00"))
        assertNull(Transit.seconds("10:75:00"))
        assertEquals(LocalDateTime(2026, 12, 19, 0, 30), Transit.at(LocalDate(2026, 12, 18), 88200))
        assertEquals(LocalDateTime(2026, 12, 18, 23, 59), Transit.shift(LocalDateTime(2026, 12, 19, 0, 1), -120))
    }

    @Test fun salidasDeHoyConCalendarioYExcepciones() {
        val feed = Transit.load(gtfs())!!
        // Las estaciones (location_type 1) no son paradas donde subir.
        assertEquals(listOf("P1", "P2"), feed.stops.map { it.id })
        val near = feed.nearStops(center, 500)
        assertEquals(listOf("P1"), near.map { it.first.id })
        assertEquals("Parada Ejemplo, 1", near.single().first.name)
        // Viernes 18-dic-2026, 10:00: T1 (10:05) y T2 (10:40) laborables; T3 solo por la excepción de ese día. T2 a las 13:00 no recoge.
        val d = feed.departures(setOf("P1"), LocalDateTime(2026, 12, 18, 10, 0))
        assertEquals(listOf("T1", "T2", "T3"), d.map { it.tripId })
        assertEquals("5", d.first().line)
        assertEquals("CENTRO", d.first().headsign)
        assertTrue(d.none { it.live })
        assertEquals("Horario", d.first().kindLabel)
        // Navidad: LAB quitado por calendar_dates.
        assertTrue(feed.departures(setOf("P1"), LocalDateTime(2026, 12, 25, 10, 0)).isEmpty())
        // Pasada la medianoche: el viaje de las 24:30 del día anterior.
        val noche = feed.departures(setOf("P1"), LocalDateTime(2026, 12, 19, 0, 10))
        assertEquals(listOf("T4"), noche.map { it.tripId })
        assertEquals(LocalDateTime(2026, 12, 19, 0, 30), noche.single().scheduled)
    }

    @Test fun zipRotoOIncompletoNoEsHorarioVacio() {
        assertNull(Transit.load(byteArrayOf(1, 2, 3)))
        assertNull(Transit.load(ZipWriter.write(listOf("stops.txt" to "stop_id\n".encodeToByteArray()))))
    }

    @Test fun tiempoRealPorParadaYPosiciones() {
        val feed = Transit.load(gtfs())!!
        val d = feed.departures(setOf("P1"), LocalDateTime(2026, 12, 18, 10, 0))
        val rt = GtfsRt.delays(tripUpdates())!!
        val live = Transit.withDelays(d, rt)
        // T1 tiene retraso en P1: En directo, +2 min. T2 solo lo tiene en otra parada: sigue siendo «Horario».
        assertEquals(120, live.first { it.tripId == "T1" }.delaySec)
        assertEquals("En directo", live.first { it.tripId == "T1" }.kindLabel)
        assertEquals(LocalDateTime(2026, 12, 18, 10, 7), live.first { it.tripId == "T1" }.expected)
        assertNull(live.first { it.tripId == "T2" }.delaySec)
        val p = GtfsRt.positions(positions())!!
        assertEquals(2, p.size)
        assertEquals("138", p.first().label)
        assertEquals("R1", p.first().routeId)
        assertEquals(42.8469, p.first().lat, 0.0001)
        // Archivos rotos: null, no «sin retrasos».
        assertNull(GtfsRt.delays(byteArrayOf(0x12, 0x7f)))
        assertNull(GtfsRt.positions(byteArrayOf(0x22, 0x05, 0x01)))
        // Vacío (como de madrugada): ningún retraso, sin fallo.
        assertTrue(GtfsRt.delays(ByteArray(0))!!.byTripStop.isEmpty())
    }

    @Test fun horaAbsolutaSeConvierteEnRetraso() {
        val sched = Transit.epoch(LocalDateTime(2026, 12, 18, 10, 5))
        val pb = msg(2, str(1, "e") + msg(3, msg(1, str(1, "T1")) + msg(2, str(4, "P1") + msg(2, int(2, sched + 180)))))
        val rt = GtfsRt.delays(pb) { trip, stop -> if (trip == "T1" && stop == "P1") sched else null }!!
        assertEquals(180, rt.byTripStop["T1" to "P1"])
    }

    /** «Cápsula de salida»: cuándo salir andando hacia la parada, con el retraso en directo si lo hay. */
    @Test fun cuandoSalirAndando() {
        val now = LocalDateTime(2026, 12, 18, 10, 0)
        val parada = com.allthis.ios.data.TransitStop("p", "Parada de prueba", 42.8467, -2.6716)
        val desde = LatLon(42.8467 + 0.0036, -2.6716) // ~400 m al norte → 520 m por calle → 7 min
        assertEquals(7, com.allthis.ios.data.LeaveBy.walkMinutes(desde, parada))
        fun dep(min: Int, delay: Int? = null) = com.allthis.ios.data.Departure(parada, "1", "Centro", "", LocalDateTime(2026, 12, 18, 10, min), "t", delay)
        assertEquals("Sal en 7 min (7 min andando)", com.allthis.ios.data.LeaveBy.text(dep(15), desde, now))
        assertEquals("Sal ya (7 min andando)", com.allthis.ios.data.LeaveBy.text(dep(8), desde, now))
        assertEquals("Andando (7 min) no llegas a esta", com.allthis.ios.data.LeaveBy.text(dep(5), desde, now))
        // Con 3 min de retraso en directo, a la de las 10:05 sí se llega.
        assertEquals("Sal en 0 min (7 min andando)".replace("en 0 min", "ya"), com.allthis.ios.data.LeaveBy.text(dep(5, 180), desde, now))
        // En la misma parada, al menos 1 min.
        assertEquals(1, com.allthis.ios.data.LeaveBy.walkMinutes(LatLon(parada.lat, parada.lon), parada))
    }

    @Test fun tarjetasSoloEnlacesOficiales() {
        assertEquals(listOf("Barik", "Mugi", "BAT"), TransitCards.all.map { it.name })
        assertTrue(TransitCards.all.all { it.url.startsWith("https://www.ctb.eus/") || it.url.startsWith("https://www.mugi.eus/") || it.url.startsWith("https://www.euskadi.eus/") })
        assertTrue(TransitCards.all.first { it.name == "BAT" }.note.contains("solo existe en Android"))
    }

    @Test fun pantallaDescargaYMuestraSalidas() {
        TransitRepo.getText = { url ->
            when (url) {
                TransitIndex.GTFS_INDEX -> """{"data":{"Tuvisa":[{"url":"https://x/t.zip"}]}}"""
                TransitIndex.RT_INDEX -> """{"data":{"Tuvisa":[{"url":"https://x/trip_updates.pb"},{"url":"https://x/vehicle_positions.pb"}]}}"""
                else -> null
            }
        }
        val zip = gtfs()
        TransitRepo.getBytes = { url -> when { url.endsWith("t.zip") -> zip; url.endsWith("trip_updates.pb") -> tripUpdates(); url.endsWith("positions.pb") -> positions(); else -> null } }
        rule.setContent { TransitSection(center) }
        rule.onNodeWithTag("transporte-ver-operadores").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("transporte-op-Tuvisa").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("transporte-fuente").assertTextContains("Moveuskadi", substring = true)
        // Según la hora real del ordenador puede no haber salidas (el horario ficticio es de mañana); la pantalla lo dice.
        val n = rule.onAllNodesWithTag("transporte-salida").fetchSemanticsNodes().size
        if (n == 0) rule.onNodeWithTag("transporte-estado").assertExists()
        rule.onNodeWithTag("transporte-vehiculos").assertTextContains("1 vehículo", substring = true)
    }

    @Test fun pantallaSinConexionLoDice() {
        TransitRepo.getText = { null }
        rule.setContent { TransitSection(center) }
        rule.onNodeWithTag("transporte-ver-operadores").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("transporte-estado").assertTextContains("Moveuskadi", substring = true)
        rule.onAllNodesWithTag("transporte-salida").assertCountEquals(0)
    }

    @Test fun sinZonaPideElegirla() {
        TransitRepo.getText = { url -> if (url == TransitIndex.GTFS_INDEX) """{"data":{"Tuvisa":[{"url":"https://x/t.zip"}]}}""" else null }
        rule.setContent { TransitSection(null) }
        rule.onNodeWithTag("transporte-ver-operadores").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("transporte-op-Tuvisa").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("transporte-estado").assertTextContains("zona", substring = true)
    }
}
