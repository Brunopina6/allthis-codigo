package com.allthis.ios

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.GtfsFeed
import com.allthis.ios.data.LatLon
import com.allthis.ios.data.Transit
import com.allthis.ios.data.TransitIndex
import com.allthis.ios.data.TransitPlace
import com.allthis.ios.data.TransitRepo
import com.allthis.ios.data.ZipWriter
import com.allthis.ios.ui.TransitSection
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Vigencia, recorrido y transbordos (encargo de Codex, 19-dic). Datos ficticios; [archivosReales] usa los oficiales si se le dice dónde están. */
class RecorridosTest {
    @get:Rule val rule = createComposeRule()
    private val reloj = Transit.clock
    @Before fun antes() { TransitRepo.forget() }
    @After fun despues() { Transit.clock = reloj; TransitRepo.getText = { null }; TransitRepo.getBytes = { null }; TransitRepo.forget() }

    private val lunes = LocalDateTime(2026, 12, 21, 8, 0)

    /**
     * Línea 1: Norte → Cruce (andén a) → Sur. Línea 2: Cruce (andén b) → Este. Línea 3: Plaza → Final, con Plaza a unos 150 m de Este.
     * Las filas van desordenadas a propósito.
     */
    private fun zip(transfers: String? = null, feedInfo: String? = null, times: String = TIMES) = ZipWriter.write(listOfNotNull(
        "stops.txt" to ("stop_id,stop_name,stop_lat,stop_lon,location_type,parent_station\nN,Norte,43.00,-2.00,0,\nCa,Cruce,43.02,-2.00,0,C\nCb,Cruce,43.0202,-2.00,0,C\nC,Cruce,43.02,-2.00,1,\n" +
            "S,Sur,43.05,-2.00,0,\nE,Este,43.02,-1.95,0,\nP,Plaza,43.0213,-1.95,0,\nF,Final,43.02,-1.90,0,\n").encodeToByteArray(),
        "routes.txt" to "route_id,route_short_name,route_long_name\nR1,1,\nR2,2,\nR3,,Línea De Metro Ejemplo\n".encodeToByteArray(),
        "trips.txt" to "route_id,service_id,trip_id,trip_headsign\nR1,D,A1,Sur\nR1,D,A2,Sur\nR2,D,B1,Este\nR2,D,B2,Este\nR2,D,B3,Este\nR3,D,C1,Final\nR3,D,C2,Final\n".encodeToByteArray(),
        "calendar.txt" to "service_id,monday,tuesday,wednesday,thursday,friday,saturday,sunday,start_date,end_date\nD,1,1,1,1,1,0,0,20261218,20270118\n".encodeToByteArray(),
        "calendar_dates.txt" to "service_id,date,exception_type\nD,20261225,2\n".encodeToByteArray(),
        "stop_times.txt" to times.encodeToByteArray(),
        transfers?.let { "transfers.txt" to it.encodeToByteArray() },
        feedInfo?.let { "feed_info.txt" to it.encodeToByteArray() },
    ))

    private fun feed(z: ByteArray = zip()): GtfsFeed = assertNotNull(Transit.load(z))
    private fun GtfsFeed.lugar(n: String): TransitPlace = places.single { it.name == n }
    private fun hora(t: LocalDateTime) = "${t.hour.toString().padStart(2, '0')}:${t.minute.toString().padStart(2, '0')}"

    @Test fun vigenciaYCaducado() {
        val v = feed().validity
        assertEquals(LocalDate(2026, 12, 18) to LocalDate(2027, 1, 18), v)
        assertEquals(LocalDate(2027, 1, 10), feed(zip(feedInfo = "feed_publisher_name,feed_end_date\nX,20270110\n")).validity!!.second)
        assertTrue("hasta el 18/1/2027" in Transit.validityText(v, LocalDate(2027, 1, 18)))
        assertTrue("caducó" in Transit.validityText(v, LocalDate(2027, 1, 19)))
        assertTrue("empieza" in Transit.validityText(v, LocalDate(2026, 12, 1)))
        assertTrue("no dice" in Transit.validityText(null, LocalDate(2026, 12, 1)))
    }

    @Test fun recorridoDesdeDondeSeSubeYSinLaUltimaParada() {
        val f = feed()
        val d = f.departures(setOf("N"), lunes).first()
        assertEquals(listOf("Norte 08:05", "Cruce 08:15", "Sur 08:30"), f.path(d).map { "${it.stop.name} ${hora(it.time)}" })
        assertEquals(listOf("Cruce", "Sur"), f.path(f.departures(setOf("Ca"), lunes).first()).map { it.stop.name })
        assertTrue(f.departures(setOf("S"), lunes).isEmpty(), "donde termina el viaje no hay salidas")
        assertTrue(f.departures(setOf("N"), LocalDateTime(2026, 12, 25, 8, 0)).isEmpty())
    }

    @Test fun andenesJuntosYNombreDeLinea() {
        val f = feed()
        assertEquals(listOf("Ca", "Cb"), f.lugar("Cruce").stops.map { it.id })
        assertEquals("Línea De Metro Ejemplo", Transit.lineLabel(f.departures(setOf("P"), lunes).first().line))
        assertEquals("Línea 5", Transit.lineLabel("5"))
    }

    @Test fun directoConTransbordoYAndando() {
        val f = feed()
        val directo = f.plan(f.lugar("Norte"), f.lugar("Sur"), lunes)
        assertEquals(listOf("08:05-08:30", "09:05-09:30"), directo.map { "${hora(it.legs.first().depart)}-${hora(it.legs.last().arrive)}" })
        // Un cambio en la misma estación: el de las 08:16 no da tiempo, el de las 08:25 sí.
        val uno = f.plan(f.lugar("Norte"), f.lugar("Este"), lunes).first()
        assertEquals(1, uno.changes); assertEquals(listOf("08:05", "08:25"), uno.legs.map { hora(it.depart) }); assertEquals(30, uno.minutes)
        // Y otro andando de Este a Plaza (unos 145 m, 3 minutos).
        val dos = f.plan(f.lugar("Norte"), f.lugar("Final"), lunes).first()
        assertEquals(listOf("Norte>Cruce", "Cruce>Este", "Plaza>Final"), dos.legs.map { "${it.from.name}>${it.to.name}" })
        assertEquals("08:38", hora(dos.legs.last().depart))
        assertTrue(f.plan(f.lugar("Sur"), f.lugar("Norte"), lunes).isEmpty(), "en ese sentido no hay nada")
        assertTrue(f.plan(f.lugar("Norte"), f.lugar("Norte"), lunes).isEmpty())
        assertTrue(f.plan(f.lugar("Norte"), f.lugar("Sur"), LocalDateTime(2026, 12, 25, 8, 0)).isEmpty())
    }

    /** Quien ya va dentro llega aunque el viaje pase de las 5 horas en las que se mira si se puede subir. */
    @Test fun elViajeLargoNoSeCorta() {
        val f = feed(zip(times = "trip_id,arrival_time,departure_time,stop_id,stop_sequence\nA1,12:50:00,12:50:00,N,1\nA1,13:30:00,13:30:00,Ca,2\nA1,14:30:00,14:30:00,S,3\nA2,13:01:00,13:01:00,N,1\nA2,14:40:00,14:40:00,S,2\n"))
        assertEquals(listOf("14:30"), f.plan(f.lugar("Norte"), f.lugar("Sur"), lunes).map { hora(it.legs.last().arrive) })
    }

    /** transfers.txt manda: un mínimo mayor retrasa el cambio y el tipo 3 lo prohíbe, también dicho con la estación entera. */
    @Test fun loQueDigaElOperadorManda() {
        val cab = "from_stop_id,to_stop_id,transfer_type,min_transfer_time\n"
        fun primero(t: String) = feed(zip(transfers = cab + t)).let { it.plan(it.lugar("Norte"), it.lugar("Este"), lunes).firstOrNull()?.legs?.last()?.depart?.let(::hora) }
        assertEquals("08:16", primero("Ca,Cb,2,60\n"))
        assertEquals("09:31", primero("Ca,Cb,2,900\n"))
        assertNull(primero("Ca,Cb,3,\n"))
        assertNull(primero("C,C,3,\n"))
    }

    @Test fun noSeSubeNiSeBajaDondeNoSePuede() {
        val f = feed(zip(times = "trip_id,arrival_time,departure_time,stop_id,stop_sequence,pickup_type,drop_off_type\nA1,08:05:00,08:05:00,N,1,0,0\nA1,08:15:00,08:15:00,Ca,2,1,1\nA1,08:30:00,08:30:00,S,3,0,0\n"))
        assertTrue(f.plan(f.lugar("Norte"), f.lugar("Cruce"), lunes).isEmpty()); assertTrue(f.plan(f.lugar("Cruce"), f.lugar("Sur"), lunes).isEmpty())
        assertEquals(1, f.plan(f.lugar("Norte"), f.lugar("Sur"), lunes).size); assertTrue(f.departures(setOf("Ca"), lunes).isEmpty())
    }

    private fun pantalla(ahora: LocalDateTime, ancho: Int = 320, letra: Float = 1f, donde: LatLon = LatLon(43.0, -2.0)) {
        Transit.clock = { Transit.epoch(ahora) }
        TransitRepo.getText = { if (it == TransitIndex.GTFS_INDEX) """{"data":{"Ejemplo":[{"url":"https://x/t.zip"}]}}""" else """{"data":{}}""" }
        val z = zip(); TransitRepo.getBytes = { if (it.endsWith("t.zip")) z else null }
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f, letra)) {
                Column(Modifier.width(ancho.dp).background(AllThisColors.Background).verticalScroll(rememberScrollState()).padding(12.dp).testTag("todo")) { TransitSection(donde) }
            }
        }
        rule.onNodeWithTag("transporte-ver-operadores").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("transporte-op-Ejemplo").performClick(); rule.waitForIdle()
    }

    private fun captura(n: String) {
        val dir = System.getProperty("allthis.capturas.dir") ?: return
        val img = org.jetbrains.skia.Image.makeFromBitmap(rule.onNodeWithTag("todo").captureToImage().asSkiaBitmap())
        File(dir).mkdirs(); File(dir, "transporte-$n.png").writeBytes(img.encodeToData()!!.bytes)
    }

    private fun recorridoEnPantalla(ancho: Int, letra: Float) {
        pantalla(lunes, ancho, letra)
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("transporte-salida").fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithTag("transporte-salida")[0].performScrollTo().performClick()
        rule.onNodeWithTag("transporte-recorrido").assertExists(); rule.onNodeWithText("08:30  Sur").assertExists()
        rule.onNodeWithText("Horario publicado hasta el 18/1/2027.").assertExists()
        rule.onNodeWithTag("transporte-recorrido").performScrollTo(); captura("recorrido-$ancho")
        rule.onNodeWithTag("ruta-desde").performScrollTo().performTextInput("nor"); rule.onNodeWithTag("ruta-desde-0").performScrollTo().performClick()
        rule.onNodeWithTag("ruta-hasta").performScrollTo().performTextInput("final"); rule.onNodeWithTag("ruta-hasta-0").performScrollTo().performClick()
        rule.onNodeWithTag("ruta-buscar").performScrollTo().performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("ruta-opcion").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("2 transbordos", substring = true).assertExists()
        rule.onNodeWithTag("transporte-vigencia").performScrollTo(); captura("ruta-$ancho")
        // Cambiar una parada quita el resultado: no puede quedar una ruta que ya no es la elegida.
        rule.onNodeWithTag("ruta-hasta-elegida").performScrollTo().performClick(); assertEquals(0, rule.onAllNodesWithTag("ruta-opcion").fetchSemanticsNodes().size)
    }
    @Test fun recorridoYRutaEnPantalla320() = recorridoEnPantalla(320, 1.5f)
    @Test fun recorridoYRutaEnPantalla430() = recorridoEnPantalla(430, 1f)

    /** Metro Bilbao no pone número de línea, solo un nombre largo: el destino se tiene que leer igual. */
    @Test fun nombreDeLineaLargoDejaLeerElDestino() {
        pantalla(lunes, 320, 1.5f, LatLon(43.0213, -1.95))
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("transporte-salida").fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithTag("transporte-salida")[0].performScrollTo(); captura("linea-larga-320")
        val b = rule.onAllNodes(androidx.compose.ui.test.hasText("Hacia Final"), useUnmergedTree = true)[0].fetchSemanticsNode().boundsInRoot
        assertTrue(b.width >= 2 * 100, "ancho del destino: ${b.width / 2}")
    }

    @Test fun caducadoSeDiceEnPantalla() {
        pantalla(LocalDateTime(2027, 2, 1, 8, 0))
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("transporte-estado").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(rule.onAllNodes(androidx.compose.ui.test.hasText("caducó el 18/1/2027", substring = true)).fetchSemanticsNodes().isNotEmpty())
    }

    /**
     * Los horarios oficiales, contra una referencia calculada aparte con otro programa y otro método (no se suben al repositorio).
     * ALLTHIS_GTFS_DIR: carpeta con los zip. ALLTHIS_GTFS_REF: la referencia (tipo, operador, día, hora, qué, segundos desde medianoche).
     */
    @Test fun archivosReales() {
        val dir = System.getenv("ALLTHIS_GTFS_DIR"); val ref = System.getenv("ALLTHIS_GTFS_REF")
        assumeTrue("Sin archivos reales", dir != null && ref != null)
        val mal = ArrayList<String>(); var n = 0
        for ((op, filas) in File(ref!!).readLines().map { it.split('\t') }.groupBy { it[1] }) {
            val t0 = System.nanoTime()
            val f = feed(File(dir, "$op.zip").readBytes()); val t1 = System.nanoTime()
            f.departures(setOf(f.stops[0].id), lunes); val t2 = System.nanoTime()
            repeat(5) { f.departures(setOf(f.stops[it].id), lunes) }; val t3 = System.nanoTime()
            println("$op: ${f.stops.size} paradas, ${f.places.size} lugares, vigencia ${f.validity}; abrir ${(t1 - t0) / 1_000_000} ms, primera consulta ${(t2 - t1) / 1_000_000} ms, siguientes ${(t3 - t2) / 5_000_000} ms")
            for (r in filas) {
                val day = LocalDate.parse(r[2]); val now = LocalDateTime(day.year, day.monthNumber, day.dayOfMonth, r[3].toInt(), 0); val zero = Transit.serviceStart(day)
                fun sitio(x: String) = TransitPlace(x, f.places.filter { it.name == x }.flatMap { it.stops })
                val got = if (r[0] == "S") f.departures(sitio(r[4]).stops.map { it.id }.toSet(), now, 30, 1000).joinToString(",") { "${Transit.epoch(it.scheduled) - zero}" }
                else r[4].split('>').let { (a, b) -> f.plan(sitio(a), sitio(b), now) }.let { l ->
                    l.forEach { j -> j.legs.zipWithNext().forEach { (x, y) -> if (y.depart < x.arrive) mal += "$r: sale antes de llegar" } }
                    l.firstOrNull()?.let { j -> "${Transit.epoch(j.legs.last().arrive) - zero}" }.orEmpty()
                }
                n++; if (got != r[5]) mal += "${r.take(5)}: esperado ${r[5].take(80)}, AllThis ${got.take(80)}"
            }
            val d = f.departures(f.places.first { it.name == (if (op == "MetroBilbao") "Plentzia" else "Abetxuko") }.stops.map { it.id }.toSet(), lunes).first()
            println("  ${d.line} ${d.headsign}: " + f.path(d).joinToString(" · ") { "${hora(it.time)} ${it.stop.name}" })
        }
        println("comparaciones: $n, distintas: ${mal.size}"); assertTrue(mal.isEmpty(), mal.joinToString("\n"))
    }

    private companion object {
        const val TIMES = "trip_id,arrival_time,departure_time,stop_id,stop_sequence\nB1,08:16:00,08:16:00,Cb,1\nB1,08:30:00,08:30:00,E,2\nA1,08:30:00,08:30:00,S,3\nA1,08:05:00,08:05:00,N,1\nA1,08:15:00,08:15:00,Ca,2\n" +
            "A2,09:05:00,09:05:00,N,1\nA2,09:15:00,09:15:00,Ca,2\nA2,09:30:00,09:30:00,S,3\nB2,08:25:00,08:25:00,Cb,1\nB2,08:35:00,08:35:00,E,2\nB3,09:31:00,09:31:00,Cb,1\nB3,09:40:00,09:40:00,E,2\n" +
            "C1,08:36:00,08:36:00,P,1\nC1,08:50:00,08:50:00,F,2\nC2,08:38:00,08:38:00,P,1\nC2,08:52:00,08:52:00,F,2\n"
    }
}
