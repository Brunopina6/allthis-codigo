package com.allthis.ios

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import kotlinx.coroutines.async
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

    private val reloj = Transit.clock
    private val arranque = TransitRepo.startBytes
    private val center = LatLon(42.8467, -2.6716)

    private fun gtfs(withCalendar: Boolean = true, calendarDates: String = "", extraTrip: String = "", extraStop: String = "") = ZipWriter.write(listOfNotNull(
        "stops.txt" to "stop_id,stop_name,stop_lat,stop_lon,location_type\nP1,\"Parada Ejemplo, 1\",42.8468,-2.6716,0\nP2,Parada Lejos,42.9,-2.7,\nE1,Estación,42.8467,-2.6716,1\n".encodeToByteArray(),
        "routes.txt" to "route_id,route_short_name,route_long_name,route_color\nR1,5,Ejemplo - Centro,ffdd00\n".encodeToByteArray(),
        "trips.txt" to "route_id,service_id,trip_id,trip_headsign\nR1,LAB,T1,CENTRO\nR1,LAB,T2,CENTRO\nR1,FIN,T3,FIESTA\nR1,LAB,T4,NOCHE\n$extraTrip\n".encodeToByteArray(),
        if (withCalendar) "calendar.txt" to "service_id,monday,tuesday,wednesday,thursday,friday,saturday,sunday,start_date,end_date\nLAB,1,1,1,1,1,0,0,20260101,20271231\n".encodeToByteArray() else null,
        "calendar_dates.txt" to "service_id,date,exception_type\nFIN,20261218,1\nLAB,20261225,2\n$calendarDates\n".encodeToByteArray(),
        "stop_times.txt" to ("trip_id,arrival_time,departure_time,stop_id,stop_sequence,pickup_type\r\n" +
            "T1,10:05:00,10:05:00,P1,1,0\r\nT2,10:40:00,10:40:00,P1,1,0\r\nT3,11:00:00,11:00:00,P1,1,0\r\n" +
            "T1,09:00:00,09:00:00,P2,2,0\r\nT4,24:30:00,24:30:00,P1,1,0\r\nT2,13:00:00,13:00:00,P1,2,1\r\n$extraStop\r\n").encodeToByteArray(),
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
    @After fun despues() { Transit.clock = reloj; TransitRepo.getText = { null }; TransitRepo.getBytes = { null }; TransitRepo.parse = { Transit.load(it) }; TransitRepo.limits = TransitRepo.Limits(); TransitRepo.startBytes = arranque; TransitRepo.forget() }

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

    /** Fallo encontrado por Codex: el viaje de mañana a las 00:15 ya se ve hoy a las 23:55 (y no sale dos veces). */
    @Test fun viajeDeMananaSeVeAntesDeMedianoche() {
        val feed = Transit.load(gtfs(calendarDates = "MAD,20261219,1", extraTrip = "R1,MAD,T5,MADRUGADA", extraStop = "T5,00:15:00,00:15:00,P1,1,0"))!!
        for (now in listOf(LocalDateTime(2026, 12, 18, 23, 55), LocalDateTime(2026, 12, 19, 0, 0))) {
            val d = feed.departures(setOf("P1"), now)
            assertEquals(listOf("T5", "T4"), d.map { it.tripId }, "$now")
            assertEquals(LocalDateTime(2026, 12, 19, 0, 15), d.first().scheduled)
        }
        assertTrue(feed.departures(setOf("P1"), LocalDateTime(2026, 12, 17, 23, 55)).none { it.tripId == "T5" }, "un día antes no")
    }

    /** Fallo encontrado por Codex: los días de cambio de hora, la hora absoluta iba una hora mal. */
    @Test fun cambioDeHora() {
        // 29-mar-2026 (UTC+2 desde las 3:00) y 25-oct-2026 (UTC+1 desde las 3:00).
        assertEquals(java.time.Instant.parse("2026-03-29T07:00:00Z").epochSecond, Transit.epoch(LocalDateTime(2026, 3, 29, 9, 0)))
        assertEquals(java.time.Instant.parse("2026-10-25T08:00:00Z").epochSecond, Transit.epoch(LocalDateTime(2026, 10, 25, 9, 0)))
        for (day in listOf(LocalDate(2026, 3, 29), LocalDate(2026, 10, 25), LocalDate(2026, 12, 18)))
            assertEquals(LocalDateTime(day.year, day.month, day.dayOfMonth, 9, 0), Transit.at(day, 9 * 3600))
        // GTFS cuenta desde «mediodía menos 12 h»: el viaje de las 26:30 del sábado sale a las 3:30 del domingo de marzo.
        assertEquals(LocalDateTime(2026, 3, 29, 3, 30), Transit.at(LocalDate(2026, 3, 28), 26 * 3600 + 1800))
        // Sumar un retraso cruzando el cambio: 1:59 + 2 min = 3:01.
        assertEquals(LocalDateTime(2026, 3, 29, 3, 1), Transit.shift(LocalDateTime(2026, 3, 29, 1, 59), 120))
    }

    /** Los datos de más de 2 minutos no se presentan como directo: archivo entero, un viaje suelto y la lista ya en pantalla. */
    @Test fun directoCaducado() {
        val now = 1_800_000_000L
        fun tu(id: String, at: Long) = msg(2, str(1, id) + msg(3, msg(1, str(1, id)) + msg(2, str(4, "P1") + msg(3, int(1, 60))) + int(4, at)))
        fun head(at: Long) = msg(1, str(1, "2.0") + int(3, at))
        fun sinHora(id: String) = msg(2, str(1, id) + msg(3, msg(1, str(1, id)) + msg(2, str(4, "P1") + msg(3, int(1, 60)))))
        // Viejo, del futuro (reloj del operador mal) o sin ninguna hora: no se puede llamar «En directo».
        for (pb in listOf(head(now - 600) + tu("T1", now - 600), head(now + 3600) + tu("T1", now), head(now - 5) + tu("T1", now + 3600), msg(1, str(1, "2.0")) + sinHora("T1"))) {
            val r = GtfsRt.delays(pb, now)!!
            assertTrue(r.stale && r.byTripStop.isEmpty() && r.byTrip.isEmpty())
        }
        // Un reloj 30 s adelantado se admite; el viaje sin hora propia usa la del archivo.
        assertEquals(now + 30, GtfsRt.delays(head(now + 30) + sinHora("T1"), now)!!.tripAt["T1"])
        assertTrue(!GtfsRt.delays(head(now), now)!!.stale, "sin viajes no hay nada caducado")
        val mixto = GtfsRt.delays(head(now - 10) + tu("T1", now - 20) + tu("T2", now - 900), now)!!
        assertEquals(setOf("T1" to "P1"), mixto.byTripStop.keys)
        assertEquals(mapOf("T1" to now - 20), mixto.tripAt)
        val pos = GtfsRt.positions(head(now - 5) + msg(2, str(1, "a") + msg(4, msg(2, f32(1, 42.8f) + f32(2, -2.6f)) + int(5, now - 900))))!!
        assertEquals(now - 900, pos.single().at, "manda la hora de la posición, no la del archivo")

        val t = LocalDateTime(2026, 12, 18, 10, 0); val e = Transit.epoch(t)
        val stop = com.allthis.ios.data.TransitStop("P1", "P", 42.8, -2.6)
        val d = listOf(1, 10).map { com.allthis.ios.data.Departure(stop, "5", "C", "", LocalDateTime(2026, 12, 18, 10, it), "T$it", 30, e) }
        assertEquals(2, Transit.current(d, e + 60).count { it.live })
        val luego = Transit.current(d, e + 180)
        assertEquals(listOf("T10"), luego.map { it.tripId }, "la que ya salió se quita")
        assertEquals("Horario", luego.single().kindLabel)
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
        assertTrue(TransitCards.all.all { it.url.startsWith("https://www.ctb.eus/") || it.url.startsWith("https://www.mugi.eus/") || it.url.startsWith("https://www.vitoria-gasteiz.org/") })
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
        val hora = msg(1, int(3, Transit.clock()))
        TransitRepo.getBytes = { url -> when { url.endsWith("t.zip") -> zip; url.endsWith("trip_updates.pb") -> hora + tripUpdates(); url.endsWith("positions.pb") -> hora + positions(); else -> null } }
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

    private fun conTuvisa(zip: ByteArray = gtfs(), rt: suspend (String) -> ByteArray? = { null }) {
        TransitRepo.getText = { url ->
            when (url) {
                TransitIndex.GTFS_INDEX -> """{"data":{"Tuvisa":[{"url":"https://x/t.zip"}]}}"""
                TransitIndex.RT_INDEX -> """{"data":{"Tuvisa":[{"url":"https://x/trip_updates.pb"},{"url":"https://x/vehicle_positions.pb"}]}}"""
                else -> null
            }
        }
        TransitRepo.getBytes = { url -> if (url.endsWith("t.zip")) zip else rt(url) }
    }

    private fun pedirTuvisa() {
        rule.onNodeWithTag("transporte-ver-operadores").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("transporte-op-Tuvisa").performClick(); rule.waitForIdle()
    }

    /** Al cambiar de centro no quedan salidas de la zona anterior, ni siquiera si su descarga termina después. */
    @Test fun cambiarDeZonaQuitaLasSalidasAnteriores() {
        Transit.clock = { Transit.epoch(LocalDateTime(2026, 12, 18, 10, 0)) }
        conTuvisa()
        var c by mutableStateOf(center)
        rule.setContent { TransitSection(c) }
        pedirTuvisa()
        rule.onAllNodesWithTag("transporte-salida").assertCountEquals(3)
        c = LatLon(43.2630, -2.9350); rule.waitForIdle()
        rule.onAllNodesWithTag("transporte-salida").assertCountEquals(0)
        rule.onAllNodesWithTag("transporte-vehiculos").assertCountEquals(0)
        rule.onNodeWithTag("transporte-zona").assertTextContains("Actualizar Tuvisa", substring = true)
        // Una descarga lenta de la zona vieja que llega tarde tampoco se cuela.
        val lenta = kotlinx.coroutines.CompletableDeferred<ByteArray?>()
        TransitRepo.forget()
        val antes = TransitRepo.getBytes
        TransitRepo.getBytes = { url -> if (url.endsWith("t.zip")) lenta.await() else antes(url) }
        c = center; rule.waitForIdle()
        rule.onNodeWithTag("transporte-actualizar").performClick(); rule.waitForIdle()
        c = LatLon(43.2630, -2.9350); rule.waitForIdle()
        lenta.complete(gtfs()); rule.waitForIdle()
        rule.onAllNodesWithTag("transporte-salida").assertCountEquals(0)
    }

    /** Un índice vacío (sin conexión) no se da por bueno: se puede volver a pedir. */
    @Test fun indiceVacioSeReintenta() {
        TransitRepo.getText = { null }
        rule.setContent { TransitSection(center) }
        rule.onNodeWithTag("transporte-ver-operadores").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("transporte-estado").assertExists()
        conTuvisa()
        rule.onNodeWithTag("transporte-ver-operadores").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("transporte-op-Tuvisa").assertExists()
        rule.onAllNodesWithTag("transporte-estado").assertCountEquals(0)
    }

    /** Tiempo real viejo: se dice y las salidas quedan como «Horario». */
    @Test fun pantallaConDirectoCaducadoDiceHorario() {
        val e = Transit.epoch(LocalDateTime(2026, 12, 18, 10, 0))
        Transit.clock = { e }
        val viejo = msg(1, int(3, e - 900))
        conTuvisa { url -> if (url.endsWith("trip_updates.pb")) viejo + tripUpdates() else viejo + positions() }
        rule.setContent { TransitSection(center) }
        pedirTuvisa()
        rule.onAllNodesWithTag("transporte-salida").assertCountEquals(3)
        assertEquals(0, rule.onAllNodes(androidx.compose.ui.test.hasText("En directo", substring = true)).fetchSemanticsNodes().size)
        rule.onNodeWithTag("transporte-estado").assertTextContains("no confirma", substring = true)
        rule.onNodeWithTag("transporte-vehiculos").assertTextContains("no confirma", substring = true)
    }

    /** Pasados 2 minutos con la pantalla abierta, lo que era «En directo» pasa solo a «Horario» y se dice. */
    @Test fun enPantallaElDirectoCaducaSolo() {
        val e = Transit.epoch(LocalDateTime(2026, 12, 18, 10, 0))
        var ahora = e
        Transit.clock = { ahora }
        conTuvisa { url -> msg(1, int(3, e)) + if (url.endsWith("trip_updates.pb")) tripUpdates() else positions() }
        rule.setContent { TransitSection(center) }
        pedirTuvisa()
        fun directos() = rule.onAllNodes(androidx.compose.ui.test.hasText("En directo", substring = true)).fetchSemanticsNodes().size
        assertEquals(1, directos())
        rule.onNodeWithTag("transporte-vehiculos").assertTextContains("1 vehículo", substring = true)
        ahora = e + 150
        rule.mainClock.advanceTimeBy(16_000); rule.waitForIdle()
        assertEquals(0, directos())
        rule.onNodeWithTag("transporte-caducado").assertTextContains("han caducado", substring = true)
        rule.onAllNodesWithTag("transporte-vehiculos").assertCountEquals(0)
    }

    @Test fun pantallaSinConexionLoDice() {
        TransitRepo.getText = { null }
        rule.setContent { TransitSection(center) }
        rule.onNodeWithTag("transporte-ver-operadores").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("transporte-estado").assertTextContains("Moveuskadi", substring = true)
        rule.onAllNodesWithTag("transporte-salida").assertCountEquals(0)
    }

    // ── 22-dic: Bruno ve que Transporte «no muestra nada y se queda pensando» ──

    /** Una descarga de horarios que no termina no deja «Descargando…» para siempre: acaba con un aviso y se puede reintentar. */
    @Test fun descargaQueNoTerminaAcabaConAvisoYReintento() {
        conTuvisa()
        TransitRepo.getBytes = { url -> if (url.endsWith("t.zip")) kotlinx.coroutines.awaitCancellation() else null }
        assertEquals(150_000, TransitRepo.limits.zipMs)
        TransitRepo.limits = TransitRepo.Limits(zipMs = 1_500)
        rule.setContent { TransitSection(center) }
        pedirTuvisa()
        rule.onNodeWithTag("transporte-estado").assertTextContains("Descargando", substring = true)
        rule.waitUntil(10_000) { rule.onAllNodes(androidx.compose.ui.test.hasText("tardado demasiado", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("transporte-estado").assertTextContains("tardado demasiado", substring = true)
        rule.onNodeWithTag("transporte-actualizar").assertExists()
    }

    /** La lista de operadores dice que se está buscando y, si Moveuskadi no contesta, lo dice en un plazo y deja volver a pedirla. */
    @Test fun listaDeOperadoresQueNoLlegaAcabaConAviso() {
        TransitRepo.getText = { kotlinx.coroutines.awaitCancellation() }
        assertEquals(20_000, TransitRepo.limits.indexMs)
        TransitRepo.limits = TransitRepo.Limits(indexMs = 1_500)
        rule.setContent { TransitSection(center) }
        rule.onNodeWithTag("transporte-ver-operadores").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("transporte-estado").assertTextContains("Buscando operadores", substring = true)
        rule.waitUntil(10_000) { rule.onAllNodes(androidx.compose.ui.test.hasText("no responde", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("transporte-estado").assertTextContains("no responde", substring = true)
        rule.onNodeWithTag("transporte-ver-operadores").assertExists()
    }

    /** Leer el ZIP (1–25 MB en los operadores reales) no se hace en el hilo de la pantalla, que se quedaría parada. */
    @Test fun horarioSePreparaFueraDelHiloDeLaPantalla() {
        Transit.clock = { Transit.epoch(LocalDateTime(2026, 12, 18, 10, 0)) }
        conTuvisa()
        var hilo = ""
        TransitRepo.parse = { hilo = Thread.currentThread().name; Transit.load(it) }
        rule.setContent { TransitSection(center) }
        pedirTuvisa()
        rule.waitUntil(5_000) { hilo.isNotEmpty() }
        assertTrue(hilo.startsWith("DefaultDispatcher"), hilo)
    }

    /** Un horario con stop_times.txt dañado se dice en pantalla; no cierra la app ni deja la carga a medias. */
    @Test fun horarioDanadoLoDiceSinCerrarse() {
        Transit.clock = { Transit.epoch(LocalDateTime(2026, 12, 18, 10, 0)) }
        val zip = gtfs()
        val e = com.allthis.ios.data.Zip.entries(zip).first { it.name == "stop_times.txt" }
        zip[e.offset] = 0 // firma de la entrada rota: el índice del ZIP se lee, pero los horarios no
        conTuvisa(zip)
        rule.setContent { TransitSection(center) }
        pedirTuvisa()
        rule.waitUntil(5_000) { rule.onAllNodes(androidx.compose.ui.test.hasText("dañado", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("transporte-estado").assertTextContains("dañado", substring = true)
        rule.onNodeWithTag("transporte-actualizar").assertExists()
    }

    /** Un archivo de posiciones vacío (BilboBus lo publica así a veces) no es «ningún vehículo cerca»: el operador no está enviando nada. */
    @Test fun posicionesVaciasNoSonNingunVehiculoCerca() {
        Transit.clock = { Transit.epoch(LocalDateTime(2026, 12, 18, 10, 0)) }
        conTuvisa { url -> if (url.endsWith("positions.pb")) ByteArray(0) else null }
        rule.setContent { TransitSection(center) }
        pedirTuvisa()
        rule.onNodeWithTag("transporte-vehiculos").assertTextContains("no está enviando", substring = true)
    }

    // ── 22-dic, revisión de Codex: horarios antes que el tiempo real, Cancelar, errores inesperados y lista completa ──

    private fun hay(texto: String) = rule.onAllNodes(androidx.compose.ui.test.hasText(texto, substring = true)).fetchSemanticsNodes().isNotEmpty()
    private fun salidas() = rule.onAllNodesWithTag("transporte-salida").fetchSemanticsNodes().size

    /** Los horarios se enseñan en cuanto están calculados; el tiempo real (hasta 20 s por archivo) llega después. */
    @Test fun horariosSalenAntesDelTiempoReal() {
        Transit.clock = { Transit.epoch(LocalDateTime(2026, 12, 18, 10, 0)) }
        conTuvisa { kotlinx.coroutines.awaitCancellation() }
        assertEquals(20_000, TransitRepo.limits.rtMs)
        rule.setContent { TransitSection(center) }
        pedirTuvisa()
        rule.waitUntil(5_000) { salidas() == 3 }
        rule.onNodeWithTag("transporte-estado").assertTextContains("Consultando el tiempo real", substring = true)
        rule.onNodeWithTag("transporte-cancelar").assertExists()
    }

    /** Si el tiempo real falla con un error, los horarios se quedan y la pantalla dice que las horas son las del horario. */
    @Test fun tiempoRealQueFallaConservaHorarios() {
        Transit.clock = { Transit.epoch(LocalDateTime(2026, 12, 18, 10, 0)) }
        conTuvisa { throw IllegalStateException("sin red") }
        rule.setContent { TransitSection(center) }
        pedirTuvisa()
        rule.waitUntil(5_000) { hay("no responde ahora") }
        assertEquals(3, salidas())
        rule.onNodeWithTag("transporte-actualizar").assertExists()
    }

    /** Un error inesperado al descargar no deja la carga a medias: se avisa, se puede reintentar y no queda «Cancelar». */
    @Test fun errorInesperadoAvisaYLibera() {
        conTuvisa()
        TransitRepo.getBytes = { url -> if (url.endsWith("t.zip")) throw IllegalStateException("roto") else null }
        rule.setContent { TransitSection(center) }
        pedirTuvisa()
        rule.waitUntil(5_000) { hay("ha fallado") }
        rule.onNodeWithTag("transporte-actualizar").assertExists()
        rule.onAllNodesWithTag("transporte-cancelar").assertCountEquals(0)
    }

    /** «Ver operadores» con un error inesperado tampoco se queda en «Buscando operadores…». */
    @Test fun verOperadoresConErrorLibera() {
        TransitRepo.getText = { throw IllegalStateException("roto") }
        rule.setContent { TransitSection(center) }
        rule.onNodeWithTag("transporte-ver-operadores").performClick()
        rule.waitUntil(5_000) { hay("No se ha podido leer la lista") }
        assertTrue(!hay("Buscando operadores"))
        rule.onNodeWithTag("transporte-ver-operadores").assertExists()
    }

    /** «Cancelar» corta la descarga de verdad, deja de esperar y permite volver a pedirla. */
    @Test fun cancelarTerminaLaEspera() {
        var cortada = false
        conTuvisa()
        TransitRepo.getBytes = { url -> if (url.endsWith("t.zip")) try { kotlinx.coroutines.awaitCancellation() } finally { cortada = true } else null }
        rule.setContent { TransitSection(center) }
        pedirTuvisa()
        rule.onNodeWithTag("transporte-estado").assertTextContains("Descargando", substring = true)
        rule.onNodeWithTag("transporte-cancelar").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("transporte-estado").assertTextContains("Cancelado", substring = true)
        rule.onNodeWithTag("transporte-actualizar").assertExists()
        assertTrue(cortada)
    }

    /** Elegir otro operador mientras el primero descarga corta la primera descarga; su respuesta ya no cuenta. */
    @Test fun otroOperadorCortaElAnterior() {
        Transit.clock = { Transit.epoch(LocalDateTime(2026, 12, 18, 10, 0)) }
        var cortada = false
        TransitRepo.getText = { url -> if (url == TransitIndex.GTFS_INDEX) """{"data":{"Tuvisa":[{"url":"https://x/t.zip"}],"Bizkaibus":[{"url":"https://x/b.zip"}]}}""" else null }
        val zip = gtfs()
        TransitRepo.getBytes = { url -> when { url.endsWith("t.zip") -> try { kotlinx.coroutines.awaitCancellation() } finally { cortada = true }; url.endsWith("b.zip") -> zip; else -> null } }
        rule.setContent { TransitSection(center) }
        pedirTuvisa()
        rule.onNodeWithTag("transporte-op-Bizkaibus").performClick()
        rule.waitUntil(5_000) { salidas() == 3 }
        assertTrue(cortada)
    }

    /** Con la búsqueda vacía se ven 6 operadores, pero se pueden ver todos: Tuvisa no queda escondida entre los 35 del índice. */
    @Test fun verTodosLosOperadores() {
        val nombres = (1..7).map { "Linea$it" } + "Tuvisa"
        TransitRepo.getText = { url -> if (url == TransitIndex.GTFS_INDEX) nombres.joinToString(",", """{"data":{""", "}}") { "\"$it\":[{\"url\":\"https://x/$it.zip\"}]" } else null }
        rule.setContent { TransitSection(center) }
        rule.onNodeWithTag("transporte-ver-operadores").performClick(); rule.waitForIdle()
        rule.onAllNodesWithTag("transporte-op-Tuvisa").assertCountEquals(0)
        rule.onNodeWithTag("transporte-ver-todos").assertTextContains("8", substring = true).performClick(); rule.waitForIdle()
        rule.onNodeWithTag("transporte-op-Tuvisa").assertExists()
    }

    /** Un horario que se preparaba antes de [TransitRepo.forget] no se guarda después ni quita el trabajo nuevo. */
    @Test fun olvidarNoGuardaTrabajoAntiguo() {
        val suelta = java.util.concurrent.CountDownLatch(1)
        var descargas = 0
        val zip = gtfs()
        TransitRepo.getBytes = { descargas++; zip }
        TransitRepo.parse = { suelta.await(); Transit.load(it) }
        val f = TransitIndex.Feed("Tuvisa", "https://x/t.zip")
        kotlinx.coroutines.runBlocking {
            val viejo = async { TransitRepo.feed(f) }
            while (descargas == 0) kotlinx.coroutines.delay(10)
            kotlinx.coroutines.delay(100)
            TransitRepo.forget()
            TransitRepo.parse = { Transit.load(it) }
            suelta.countDown()
            assertNull(viejo.await().feed)
            assertNotNull(TransitRepo.feed(f).feed)
            assertEquals(2, descargas)
            assertNotNull(TransitRepo.feed(f).feed)
            assertEquals(2, descargas)
        }
    }

    /**
     * «Cancelar» corta la petición de red, no solo la espera: no quedan peticiones vivas acumuladas, y la respuesta de una
     * cortada que llega tarde no cuenta. (Con la descarga real de Transporte, no con un doble de getBytes.)
     */
    @Test fun cancelarCortaLaPeticionDeRed() {
        Transit.clock = { Transit.epoch(LocalDateTime(2026, 12, 18, 10, 0)) }
        conTuvisa()
        TransitRepo.getBytes = { TransitRepo.download(it) }
        var vivas = 0
        val respuestas = mutableListOf<(ByteArray?) -> Unit>()
        TransitRepo.startBytes = { url, _, max, done ->
            if (url.endsWith("t.zip")) { assertTrue(max >= 25 * 1024 * 1024); vivas++; respuestas += done; { vivas-- } } else { done(null); {} }
        }
        rule.setContent { TransitSection(center) }
        pedirTuvisa()
        assertEquals(1, vivas)
        rule.onNodeWithTag("transporte-cancelar").performClick(); rule.waitForIdle()
        assertEquals(0, vivas)
        rule.onNodeWithTag("transporte-actualizar").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("transporte-cancelar").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("transporte-actualizar").performClick(); rule.waitForIdle()
        assertEquals(1, vivas)
        assertEquals(3, respuestas.size)
        // Las dos cortadas contestan tarde: no cuentan.
        respuestas[0](gtfs()); respuestas[1](gtfs()); rule.waitForIdle()
        assertEquals(0, salidas())
        rule.onNodeWithTag("transporte-estado").assertTextContains("Descargando", substring = true)
        respuestas[2](gtfs())
        rule.waitUntil(5_000) { salidas() == 3 }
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
