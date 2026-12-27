package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.Channel
import com.allthis.ios.data.Device
import com.allthis.ios.data.Http
import com.allthis.ios.data.HttpReply
import com.allthis.ios.data.LatLon
import com.allthis.ios.data.Location
import com.allthis.ios.data.NativePlaces
import com.allthis.ios.data.NativeReply
import com.allthis.ios.data.NearbyPlace
import com.allthis.ios.data.NearbyRepo
import com.allthis.ios.data.Net
import com.allthis.ios.data.NetProbe
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.Ocr
import com.allthis.ios.data.PlaceHit
import com.allthis.ios.data.PlaceSearch
import com.allthis.ios.data.Playlist
import com.allthis.ios.data.Store
import com.allthis.ios.data.Transit
import com.allthis.ios.data.TransitIndex
import com.allthis.ios.data.TransitRepo
import com.allthis.ios.data.UndoCenter
import com.allthis.ios.data.ZipWriter
import kotlinx.coroutines.CompletableDeferred
import kotlinx.datetime.LocalDateTime
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A mi alrededor, Transporte, File Finder e IPTV conservan lo escrito y lo encontrado tras un bloqueo, y cortan lo pendiente al salir de verdad (26-dic). */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class BloqueoCercaTest {
    private val reloj = Transit.clock; private val fuente = NearbyRepo.fetch; private val textos = TransitRepo.getText; private val datos = TransitRepo.getBytes
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-cerca").toFile().path); UndoCenter.reset(); NodeLock.lockAll(); Biometrics.available = "Face ID"; Biometrics.succeed = true; limpia(); Net.fake = { null }; NearbyRepo.fetch = { error("OpenStreetMap no tocaba") }; NativePlaces.on = true }
    @After fun luego() { limpia() }
    private fun limpia() { TransitRepo.forget(); Transit.clock = reloj; TransitRepo.getText = textos; TransitRepo.getBytes = datos; TransitRepo.limits = TransitRepo.Limits(); NearbyRepo.fetch = fuente; NearbyRepo.appleMs = NearbyRepo.APPLE_MS; NearbyRepo.zoneMs = NearbyRepo.ZONE_MS; NativePlaces.reset(); PlaceSearch.answer = { emptyList() }; PlaceSearch.later = null; PlaceSearch.cancelled = 0; Location.fake = null; Location.later = null; Net.fake = null; Net.slow = null; Http.fullHandler = null; Http.slowFull = null; NetProbe.fakeResolveLater = null; Device.photo = null; Device.slowPhoto = null; Ocr.answer = null; Ocr.hold = false }
    private fun con(espera: Int = 0, f: (com.allthis.ios.data.AppData) -> com.allthis.ios.data.AppData = { it }) = Store().also { s -> s.update { f(it.copy(animationsOn = false, hapticsOn = false, lockOn = true, lockAfterSeconds = espera)) } }
    private fun en(s: Store, donde: Screen, alto: Float = 9000f, prueba: SkikoComposeUiTest.() -> Unit) = enUnHilo { runSkikoComposeUiTest(Size(390f, alto), Density(1f, 1f)) { setContent { AllThisIosApp(s, donde) }; waitForIdle(); prueba() } }
    private fun SkikoComposeUiTest.hay(tag: String) = onAllNodesWithTag(tag).fetchSemanticsNodes().size
    private fun SkikoComposeUiTest.dice(t: String) = onAllNodesWithText(t, substring = true).fetchSemanticsNodes().size
    private fun SkikoComposeUiTest.escrito(tag: String) = onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.EditableText].text
    private fun SkikoComposeUiTest.texto(tag: String) = onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString { it.text }
    private fun SkikoComposeUiTest.toca(tag: String) { onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick); waitForIdle() }
    private fun SkikoComposeUiTest.chip(t: String) { onNode(hasText(t) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick); waitForIdle() }
    private fun SkikoComposeUiTest.elegido(t: String) = onAllNodes(isSelected() and hasText(t)).fetchSemanticsNodes().size
    private fun SkikoComposeUiTest.puesto(t: String) = onAllNodes(androidx.compose.ui.test.hasContentDescription("$t, elegido")).fetchSemanticsNodes().size
    private fun SkikoComposeUiTest.baja(tag: String) { onAllNodes(androidx.compose.ui.test.hasScrollToNodeAction())[0].performScrollToNode(androidx.compose.ui.test.hasTestTag(tag)); waitForIdle() }
    private fun SkikoComposeUiTest.vuelve() { onNodeWithContentDescription("Volver").performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.escribe(tag: String, t: String) { onNodeWithTag(tag).performTextReplacement(t); waitForIdle() }
    private fun SkikoComposeUiTest.hasta(que: String, si: () -> Boolean) = runCatching { waitUntil(timeoutMillis = 10_000) { si() } }.getOrElse { throw AssertionError("no llega: $que. Se ve: " + onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).fetchSemanticsNodes().takeLast(40).joinToString(" | ") { n -> n.config[SemanticsProperties.Text].joinToString { it.text.take(60) } }) }.also { waitForIdle() }
    private fun SkikoComposeUiTest.sale(entre: () -> Unit = {}) {
        Biometrics.succeed = false; runOnIdle { Biometrics.background!!.invoke() }; waitForIdle(); assertEquals(1, hay("bloqueo")); entre(); waitForIdle()
        Biometrics.succeed = true; runOnIdle { Biometrics.foreground!!.invoke() }; waitForIdle(); assertEquals(0, hay("bloqueo"))
    }
    private val centro = LatLon(42.8467, -2.6716)
    private fun lugar(n: String, lat: Double = 42.8470) = NearbyPlace("apple/$n", "restaurantes", n, lat, -2.6720)

    // ───────────── A mi alrededor ─────────────

    @Test fun cercaConservaLoBuscado() {
        val contesta = CompletableDeferred<NativeReply>(); NativePlaces.answer = { _, _, _ -> contesta.await() }; Location.fake = centro
        en(con(), Screen.Nearby) {
            toca("cerca-radio-2000"); toca("cerca-accesible"); sale(); assertEquals(1, puesto("Accesible")); toca("cerca-accesible"); escribe("cerca-buscar-zona", "Vitoria"); toca("cerca-ubicacion"); assertEquals(1, hay("cerca-cancelar"))
            // Se bloquea a media búsqueda: lo que llega con la pantalla tapada está al volver.
            sale { contesta.complete(NativeReply(listOf(lugar("Uno"), lugar("Dos", 42.8480)))) }; hasta("los lugares") { hay("cerca-lugar") == 2 }
            assertEquals("Vitoria", escrito("cerca-buscar-zona")); assertEquals(1, puesto("2 km")); assertTrue("tu ubicación" in texto("cerca-centro")); assertEquals(centro, com.allthis.ios.ui.MapDesktop.lastMe); assertEquals(0, hay("cerca-cancelar"))
            onAllNodesWithTag("cerca-lugar")[0].performSemanticsAction(SemanticsActions.OnClick); waitForIdle(); assertEquals(1, hay("cerca-ruta-pie")); sale(); assertEquals(1, hay("cerca-ruta-pie")); assertEquals(2, hay("cerca-lugar")); assertEquals(1, hay("cerca-fuente")); assertEquals(1, hay("cerca-cuantos")); assertEquals(0, hay("cerca-cambiado"))
            toca("cerca-radio-5000"); assertEquals(1, hay("cerca-cambiado")); sale(); assertEquals(1, hay("cerca-cambiado"))
        }
    }

    @Test fun cercaZonaPendiente() {
        val r = mutableListOf<(List<PlaceHit>?) -> Unit>(); PlaceSearch.later = { _, f -> r += f }; var buscadas = 0; NativePlaces.answer = { _, _, _ -> buscadas++; NativeReply(listOf(lugar("Uno"))) }
        en(con(), Screen.Nearby) {
            escribe("cerca-buscar-zona", "Plaza"); toca("cerca-buscar-zona-boton"); assertEquals(1, hay("cerca-zona-buscando")); sale(); assertEquals(1, hay("cerca-zona-buscando")); assertEquals(0, PlaceSearch.cancelled)
            runOnIdle { r[0](listOf(PlaceHit("Plaza A", centro), PlaceHit("Plaza B", centro))) }; waitForIdle(); assertEquals(2, hay("cerca-zona-opcion")); sale(); assertEquals(2, hay("cerca-zona-opcion")); assertEquals(0, hay("cerca-zona-buscando"))
            onAllNodesWithTag("cerca-zona-opcion")[1].performSemanticsAction(SemanticsActions.OnClick); hasta("el lugar") { hay("cerca-lugar") == 1 }; sale(); assertTrue("Plaza B" in texto("cerca-centro")); assertEquals(0, hay("cerca-zona-opcion"))
            // Sin respuesta: el plazo corre también con la pantalla tapada, y lo dice al volver.
            toca("cerca-buscar-zona-boton"); sale { mainClock.advanceTimeBy(NearbyRepo.zoneMs + 1_000) }; assertEquals(0, hay("cerca-zona-buscando")); assertTrue("No se ha encontrado la zona en" in texto("cerca-estado")); sale(); assertTrue("No se ha encontrado la zona en" in texto("cerca-estado"))
            // Al salir de verdad se cancela y su respuesta no hace nada.
            PlaceSearch.cancelled = 0; val antes = buscadas; toca("cerca-buscar-zona-boton"); vuelve(); assertEquals(1, PlaceSearch.cancelled); runOnIdle { r.last()(listOf(PlaceHit("Tarde", LatLon(43.2630, -2.9350)))) }; waitForIdle(); assertEquals(antes, buscadas)
        }
    }

    /** Cada elección de sitio sigue mandando sobre las anteriores aunque haya un bloqueo en medio. */
    @Test fun cercaOtraEleccionTrasElBloqueo() {
        val z = mutableListOf<(List<PlaceHit>?) -> Unit>(); PlaceSearch.later = { _, f -> z += f }; var pos: ((LatLon?, String?) -> Unit)? = null; Location.later = { pos = it }; NativePlaces.answer = { _, _, _ -> NativeReply(listOf(lugar("Uno"))) }
        en(con(), Screen.Nearby) {
            toca("cerca-ubicacion"); sale(); toca("mapa-elegir"); hasta("el lugar") { hay("cerca-lugar") == 1 }; runOnIdle { pos!!(LatLon(43.2630, -2.9350), null) }; waitForIdle(); assertTrue("elegido en el mapa" in texto("cerca-centro"))
            onNodeWithTag("pin-apple/Uno").performSemanticsAction(SemanticsActions.OnClick); waitForIdle(); assertEquals(1, hay("cerca-ficha")); sale(); assertEquals(1, hay("cerca-ficha"))
            PlaceSearch.cancelled = 0; escribe("cerca-buscar-zona", "Plaza"); toca("cerca-buscar-zona-boton"); sale(); toca("mapa-elegir"); assertEquals(1, PlaceSearch.cancelled); runOnIdle { z.last()(listOf(PlaceHit("Tarde", centro))) }; mainClock.advanceTimeBy(NearbyRepo.zoneMs + 1_000); waitForIdle(); assertTrue("elegido en el mapa" in texto("cerca-centro")); assertEquals(0, hay("cerca-estado"))
        }
    }

    @Test fun cercaLentaYCancelada() {
        var cortada = false; NativePlaces.answer = { _, _, _ -> kotlinx.coroutines.awaitCancellation() }; NearbyRepo.appleMs = 50; NearbyRepo.fetch = { try { kotlinx.coroutines.awaitCancellation() } finally { cortada = true } }; Location.fake = centro
        en(con(), Screen.Nearby) { toca("cerca-ubicacion"); mainClock.advanceTimeBy(5_000); hasta("el aviso") { hay("cerca-lento") == 1 }; sale(); assertEquals(1, hay("cerca-lento")); toca("cerca-cancelar"); hasta("cortarla") { cortada }; assertEquals(0, hay("cerca-cancelar")) }
    }

    /** El mapa vuelve con el encuadre de lo buscado: «Buscar en esta zona» ya no hablaría de lo que se ve. */
    @Test fun cercaMapaMovido() {
        Location.fake = centro; NativePlaces.answer = { _, _, _ -> NativeReply(emptyList()) }
        en(con(), Screen.Nearby) { toca("cerca-ubicacion"); toca("mapa-mover"); assertEquals(1, hay("cerca-buscar-mapa")); sale(); assertEquals(0, hay("cerca-buscar-mapa")) }
    }

    @Test fun cercaAlSalirCorta() {
        var cortada = false; NativePlaces.answer = { _, _, _ -> try { kotlinx.coroutines.awaitCancellation() } finally { cortada = true } }; var pos: ((LatLon?, String?) -> Unit)? = null; Location.later = { pos = it }; var pedidas = 0
        en(con(), Screen.Nearby) {
            toca("cerca-ubicacion"); runOnIdle { pos!!(centro, null) }; waitForIdle(); assertEquals(1, hay("cerca-cancelar")); sale(); assertEquals(1, hay("cerca-cancelar")); assertEquals(false, cortada); vuelve(); assertEquals(true, cortada)
        }
        NativePlaces.answer = { _, _, _ -> pedidas++; NativeReply(emptyList()) }
        en(con(), Screen.Nearby) { toca("cerca-ubicacion"); vuelve(); runOnIdle { pos!!(centro, null) }; waitForIdle(); assertEquals(0, pedidas) }
    }

    // ───────────── Transporte ─────────────

    private val gtfs = ZipWriter.write(listOf(
        "stops.txt" to "stop_id,stop_name,stop_lat,stop_lon,location_type\nP1,Parada Uno,42.8468,-2.6716,0\nP2,Parada Dos,42.8475,-2.6716,0\n".encodeToByteArray(),
        "routes.txt" to "route_id,route_short_name,route_long_name,route_color\nR1,5,Ejemplo - Centro,ffdd00\n".encodeToByteArray(),
        "trips.txt" to "route_id,service_id,trip_id,trip_headsign\nR1,LAB,T1,CENTRO\nR1,LAB,T2,CENTRO\n".encodeToByteArray(),
        "calendar.txt" to "service_id,monday,tuesday,wednesday,thursday,friday,saturday,sunday,start_date,end_date\nLAB,1,1,1,1,1,1,1,20260101,20271231\n".encodeToByteArray(),
        "stop_times.txt" to "trip_id,arrival_time,departure_time,stop_id,stop_sequence\nT1,10:20:00,10:20:00,P1,1\nT1,10:30:00,10:30:00,P2,2\nT2,10:50:00,10:50:00,P1,1\nT2,11:00:00,11:00:00,P2,2\n".encodeToByteArray(),
    ))
    private fun tuvisa(zip: suspend () -> ByteArray?, pos: suspend () -> ByteArray? = { null }) {
        Transit.clock = { Transit.epoch(LocalDateTime(2026, 12, 18, 10, 0)) }
        TransitRepo.getText = { if (it == TransitIndex.GTFS_INDEX) """{"data":{"Tuvisa":[{"url":"https://x/t.zip"}],"Otro":[{"url":"https://x/o.zip"}]}}""" else """{"data":{"Tuvisa":[{"url":"https://x/vehicle_positions.pb"}]}}""" }
        TransitRepo.getBytes = { if (it.endsWith(".zip")) zip() else pos() }
    }

    @Test fun transporteSigueTrasUnBloqueo() {
        val zip = CompletableDeferred<ByteArray?>(); var bajadas = 0; tuvisa({ bajadas++; zip.await() }); Location.fake = centro; NativePlaces.answer = { _, _, _ -> NativeReply(emptyList()) }
        en(con(), Screen.Nearby) {
            toca("cerca-ubicacion"); escribe("transporte-operador", "tuv"); toca("transporte-ver-operadores"); assertEquals(1, hay("transporte-op-Tuvisa")); assertEquals(0, hay("transporte-op-Otro")); sale(); assertEquals("tuv", escrito("transporte-operador")); assertEquals(1, hay("transporte-op-Tuvisa"))
            toca("transporte-op-Tuvisa"); assertEquals(1, hay("transporte-cancelar")); sale { zip.complete(gtfs) }; hasta("las salidas") { hay("transporte-salida") >= 1 && hay("transporte-actualizar") == 1 }; assertEquals(1, bajadas); val n = hay("transporte-salida")
            onAllNodesWithTag("transporte-salida")[0].performSemanticsAction(SemanticsActions.OnClick); waitForIdle(); assertEquals(1, hay("transporte-recorrido"))
            escribe("ruta-desde", "Parada Uno"); toca("ruta-desde-0"); escribe("ruta-hasta", "Parada D"); sale(); assertEquals("Parada D", escrito("ruta-hasta")); assertEquals(1, hay("ruta-desde-elegida")); toca("ruta-hasta-0"); toca("ruta-buscar"); hasta("la ruta") { hay("ruta-opcion") == 2 }
            sale(); assertEquals(n, hay("transporte-salida")); assertEquals(1, hay("transporte-recorrido")); assertEquals(2, hay("ruta-opcion")); assertEquals(1, hay("transporte-vigencia")); assertEquals(1, hay("transporte-actualizar")); assertEquals(1, bajadas)
        }
    }

    @Test fun transporteCortaAlCambiarDeZonaYAlSalir() {
        var cortadas = 0; tuvisa({ try { kotlinx.coroutines.awaitCancellation() } finally { cortadas++ } }); Location.fake = centro; NativePlaces.answer = { _, _, _ -> NativeReply(emptyList()) }
        en(con(), Screen.Nearby) {
            toca("cerca-ubicacion"); toca("transporte-ver-operadores"); toca("transporte-op-Tuvisa"); sale(); assertEquals(1, hay("transporte-cancelar")); assertEquals(0, cortadas)
            Location.fake = LatLon(43.2630, -2.9350); toca("cerca-ubicacion"); hasta("cortarla") { cortadas == 1 }; assertEquals(0, hay("transporte-cancelar")); assertEquals(1, hay("transporte-zona"))
            TransitRepo.forget(); toca("transporte-actualizar"); assertEquals(1, hay("transporte-cancelar")); vuelve(); hasta("cortarla al salir") { cortadas == 2 }
        }
        // «Cancelar» después de un bloqueo corta la descarga de verdad.
        en(con(), Screen.Nearby) { toca("cerca-ubicacion"); toca("transporte-ver-operadores"); toca("transporte-op-Tuvisa"); sale(); toca("transporte-cancelar"); hasta("cortarla al cancelar") { cortadas == 3 }; assertTrue("Cancelado" in texto("transporte-estado")); assertEquals(0, hay("transporte-cancelar")) }
    }

    /** La zona cambia con la app bloqueada (la ubicación llega entonces): al volver se corta la descarga de la anterior. Y la lista entera de operadores sigue abierta. */
    @Test fun zonaNuevaDuranteElBloqueo() {
        var cortadas = 0; tuvisa({ try { kotlinx.coroutines.awaitCancellation() } finally { cortadas++ } }); val normal = TransitRepo.getText
        TransitRepo.getText = { if (it == TransitIndex.GTFS_INDEX) """{"data":{${(1..8).joinToString(",") { n -> "\"Oper$n\":[{\"url\":\"https://x/o$n.zip\"}]" }}}}""" else normal(it) }
        Location.fake = centro; NativePlaces.answer = { _, _, _ -> NativeReply(emptyList()) }
        en(con(), Screen.Nearby) {
            toca("cerca-ubicacion"); toca("transporte-ver-operadores"); toca("transporte-ver-todos"); assertEquals(1, hay("transporte-op-Oper8")); sale(); assertEquals(1, hay("transporte-op-Oper8"))
            toca("transporte-op-Oper8"); var pos: ((LatLon?, String?) -> Unit)? = null; Location.fake = null; Location.later = { pos = it }; toca("cerca-ubicacion"); sale { runOnIdle { pos!!(LatLon(43.2630, -2.9350), null) } }; hasta("cortarla") { cortadas == 1 }; assertEquals(0, hay("transporte-cancelar"))
        }
    }

    /** Con la tarjeta fuera de la vista también se corta la descarga de la zona anterior, y su ruta no reaparece en la nueva. */
    @Test fun otraZonaConLaTarjetaFueraDeLaVista() {
        var parada = false; var cortadas = 0; tuvisa({ if (parada) try { kotlinx.coroutines.awaitCancellation() } finally { cortadas++ } else gtfs }); Location.fake = centro; NativePlaces.answer = { _, _, _ -> NativeReply(emptyList()) }
        en(con(), Screen.Nearby, 700f) {
            baja("cerca-ubicacion"); toca("cerca-ubicacion"); baja("transporte"); toca("transporte-ver-operadores"); toca("transporte-op-Tuvisa"); hasta("las salidas") { hay("transporte-actualizar") == 1 && hay("transporte-ruta") == 1 }
            escribe("ruta-desde", "Parada Uno"); toca("ruta-desde-0"); escribe("ruta-hasta", "Parada D"); toca("ruta-hasta-0"); toca("ruta-buscar"); hasta("la ruta") { hay("ruta-opcion") == 2 }
            // Subir y bajar sin cambiar de zona no pierde nada.
            baja("cerca-ubicacion"); assertEquals(0, hay("transporte")); baja("transporte"); assertEquals(2, hay("ruta-opcion"))
            baja("cerca-ubicacion"); Location.fake = LatLon(42.8469, -2.6717); toca("cerca-ubicacion"); assertEquals(0, hay("transporte")); baja("transporte"); toca("transporte-op-Tuvisa"); hasta("las salidas") { hay("transporte-actualizar") == 1 && hay("transporte-ruta") == 1 }; assertEquals(0, hay("ruta-opcion")); assertEquals(0, hay("ruta-desde-elegida")); assertEquals("", escrito("ruta-desde"))
            parada = true; TransitRepo.forget(); toca("transporte-actualizar"); assertEquals(1, hay("transporte-cancelar")); baja("cerca-ubicacion"); assertEquals(0, hay("transporte")); assertEquals(0, cortadas)
            Location.fake = centro; toca("cerca-ubicacion"); hasta("cortarla sin verla") { cortadas == 1 }; assertEquals(0, hay("transporte"))
            // De vuelta a la zona cortada, no dice que sigue descargando.
            Location.fake = LatLon(42.8469, -2.6717); toca("cerca-ubicacion"); baja("transporte"); assertEquals(0, dice("Descargando")); assertEquals(1, hay("transporte-zona")); assertEquals(1, hay("transporte-actualizar"))
            // Un bloqueo con la tarjeta fuera de la vista no pierde lo suyo.
            escribe("transporte-operador", "tuv"); baja("cerca-buscar-zona"); escribe("cerca-buscar-zona", "x"); assertEquals(0, hay("transporte")); sale(); assertEquals(0, hay("transporte")); baja("transporte"); assertEquals("tuv", escrito("transporte-operador"))
        }
    }

    /** Lo calculado hace horas no se enseña como si fuera de ahora. */
    @Test fun loDichoHaceHorasSeDice() {
        tuvisa({ gtfs }, { ByteArray(0) }); Location.fake = centro; NativePlaces.answer = { _, _, _ -> NativeReply(emptyList()) }
        fun hora(dia: Int, h: Int, m: Int = 0) { Transit.clock = { Transit.epoch(LocalDateTime(2026, 12, dia, h, m)) } }
        en(con(), Screen.Nearby) {
            toca("cerca-ubicacion"); toca("transporte-ver-operadores"); toca("transporte-op-Tuvisa"); hasta("las salidas") { hay("transporte-salida") >= 1 && hay("transporte-actualizar") == 1 }
            escribe("ruta-desde", "Parada Uno"); toca("ruta-desde-0"); escribe("ruta-hasta", "Parada D"); toca("ruta-hasta-0"); toca("ruta-buscar"); hasta("la ruta") { hay("ruta-opcion") == 2 }; assertEquals(0, hay("ruta-pasada")); assertEquals(1, hay("transporte-vehiculos"))
            sale { hora(18, 10, 15) }; assertEquals(0, hay("ruta-pasada")); assertEquals(2, hay("ruta-opcion")); assertEquals(0, dice("ya ha salido")); assertEquals(0, hay("transporte-vehiculos")); assertTrue("confirmadas" in texto("transporte-mapa-nota"))
            // Con la pantalla a la vista, el reloj de 15 s marca la que se acaba de ir.
            hora(18, 10, 30); mainClock.advanceTimeBy(16_000); waitForIdle(); assertEquals(1, dice("ya ha salido")); assertEquals(0, hay("ruta-pasada"))
            sale { hora(18, 22) }; assertTrue("A las 10:00 esto era lo siguiente, y ya ha salido" in texto("ruta-pasada")); sale { hora(19, 8) }; assertTrue("El 18/12 a las 10:00" in texto("ruta-pasada"))
            sale { hora(17, 8) }; assertTrue("Calculada el 18/12 a las 10:00" in texto("ruta-pasada"))
            hora(18, 22); toca("ruta-buscar"); hasta("ninguna") { hay("ruta-ninguna") == 1 }; assertTrue("No hay ninguna ruta" in texto("ruta-ninguna")); sale { hora(18, 22, 9) }; assertTrue("No hay ninguna ruta" in texto("ruta-ninguna")); sale { hora(18, 22, 11) }; assertTrue("A las 22:00 no había ninguna ruta" in texto("ruta-ninguna"))
            toca("transporte-actualizar"); hasta("sin salidas") { hay("transporte-actualizar") == 1 && "No hay salidas en las próximas 2 horas" in texto("transporte-estado") }; sale { hora(18, 22, 20) }; assertTrue("No hay salidas" in texto("transporte-estado")); sale { hora(18, 22, 40) }; assertTrue("A las 22:11 no había salidas" in texto("transporte-estado"))
        }
    }

    // Protobuf mínimo de GTFS-RT, como en TransporteMapaTest.
    private fun varint(v: Long): ByteArray { val o = ArrayList<Byte>(); var x = v; while (x > 0x7f) { o += ((x and 0x7f) or 0x80).toByte(); x = x ushr 7 }; o += x.toByte(); return o.toByteArray() }
    private fun msg(n: Int, b: ByteArray) = varint(((n shl 3) or 2).toLong()) + varint(b.size.toLong()) + b
    private fun int(n: Int, v: Long) = varint((n shl 3).toLong()) + varint(v)
    private fun f32(n: Int, v: Double): ByteArray { val b = v.toFloat().toRawBits(); return varint(((n shl 3) or 5).toLong()) + ByteArray(4) { (b ushr (8 * it)).toByte() } }
    private fun coche(ts: Long) = msg(1, int(3, ts)) + msg(2, msg(1, "e".encodeToByteArray()) + msg(4, msg(1, msg(1, "T1".encodeToByteArray()) + msg(5, "R1".encodeToByteArray())) + msg(2, f32(1, 42.8469) + f32(2, -2.6717)) + int(5, ts) + msg(8, msg(1, "v1".encodeToByteArray()))))

    /** Lo dicho de los vehículos sigue mientras vale, y deja de verse cuando su posición caduca. */
    @Test fun vehiculosTrasUnBloqueo() {
        val e = Transit.epoch(LocalDateTime(2026, 12, 18, 10, 0)); var pos = coche(e - 60); tuvisa({ gtfs }, { pos }); TransitRepo.limits = TransitRepo.Limits(refreshMs = 90_000_000); Location.fake = centro; NativePlaces.answer = { _, _, _ -> NativeReply(emptyList()) }
        en(con(), Screen.Nearby) {
            toca("cerca-ubicacion"); toca("transporte-ver-operadores"); toca("transporte-op-Tuvisa"); hasta("las salidas") { hay("transporte-salida") >= 1 && hay("transporte-actualizar") == 1 }
            assertTrue("1 vehículo de Tuvisa" in texto("transporte-vehiculos")); sale(); assertTrue("1 vehículo de Tuvisa" in texto("transporte-vehiculos")); assertTrue("1 vehículo en directo" in texto("transporte-mapa-nota"))
            toca("pin-parada-P1"); assertEquals(1, hay("transporte-mapa-tarjeta")); sale(); assertEquals(1, hay("transporte-mapa-tarjeta")); toca("transporte-mapa-cerrar")
            sale { Transit.clock = { e + 70 } }; assertEquals(0, hay("transporte-vehiculos")); assertTrue("Sin vehículos" in texto("transporte-mapa-nota"))
            pos = ByteArray(0); toca("transporte-actualizar"); hasta("otra vez") { hay("transporte-actualizar") == 1 && hay("transporte-vehiculos") == 1 }; assertTrue("no está enviando" in texto("transporte-vehiculos")); sale(); assertTrue("no está enviando" in texto("transporte-vehiculos")); assertTrue("Sin vehículos" in texto("transporte-mapa-nota"))            // Una posición vieja no dice que no haya ninguno: no se da por confirmado.
            pos = coche(e - 10_000); toca("transporte-actualizar"); hasta("la vieja") { hay("transporte-actualizar") == 1 && hay("transporte-vehiculos") == 1 }; assertTrue("no confirma" in texto("transporte-vehiculos")); assertTrue("confirmadas" in texto("transporte-mapa-nota"))
        }
    }

    /** El tope de peticiones de posiciones es de la carga, no de cada vuelta a la app. */
    @Test fun posicionesConTope() {
        var pedidas = 0; tuvisa({ gtfs }, { pedidas++; null }); TransitRepo.limits = TransitRepo.Limits(refreshMs = 2_000, refreshRounds = 3); Location.fake = centro; NativePlaces.answer = { _, _, _ -> NativeReply(emptyList()) }
        en(con(), Screen.Nearby) {
            toca("cerca-ubicacion"); toca("transporte-ver-operadores"); toca("transporte-op-Tuvisa"); hasta("las salidas") { hay("transporte-salida") >= 1 && hay("transporte-actualizar") == 1 }; assertEquals(1, pedidas)
            mainClock.autoAdvance = false; mainClock.advanceTimeBy(TransitRepo.limits.refreshMs * 2 + 500); assertEquals(3, pedidas); mainClock.autoAdvance = true
            // Tapada no se pide nada.
            sale { mainClock.advanceTimeBy(TransitRepo.limits.refreshMs * 5) }; assertEquals(3, pedidas); mainClock.advanceTimeBy(TransitRepo.limits.refreshMs * 5); waitForIdle(); assertEquals(4, pedidas); assertTrue("han dejado de actualizarse" in texto("transporte-mapa-nota"))
            sale(); mainClock.advanceTimeBy(TransitRepo.limits.refreshMs * 5); waitForIdle(); assertEquals(4, pedidas); assertTrue("han dejado de actualizarse" in texto("transporte-mapa-nota"))
            // «Actualizar» es otra carga: vuelve a tener sus tres peticiones, además de la suya.
            toca("transporte-actualizar"); hasta("la carga nueva") { hay("transporte-actualizar") == 1 && pedidas >= 5 }; mainClock.advanceTimeBy(TransitRepo.limits.refreshMs * 5); waitForIdle(); assertEquals(8, pedidas)
        }
    }

    // ───────────── File Finder ─────────────

    private fun repos(n: String) = """{"total_count":1,"items":[{"full_name":"$n","description":"","stargazers_count":5,"language":"","pushed_at":"2026-12-01","html_url":"x","archived":false}]}"""
    private val versiones = """[{"tag_name":"v1.0","name":"Versión 1.0","published_at":"2026-12-01T09:00:00Z","prerelease":false,"draft":false,"html_url":"x","assets":[{"name":"app.apk","size":10,"download_count":3,"browser_download_url":"https://x/app.apk"},{"name":"app.exe","size":10,"download_count":3,"browser_download_url":"https://x/app.exe"}]}]"""

    @Test fun finderProyectos() {
        val r = mutableListOf<Pair<String, (String?) -> Unit>>(); Net.slow = { u, f -> r += u to f }
        en(con(), Screen.Finder) {
            chip("Proyectos"); escribe("buscar-github", "uno"); toca("buscar"); escribe("buscar-github", "dos"); toca("buscar"); assertEquals(2, r.size)
            // La primera contesta la última: no pisa.
            sale { r[1].second(repos("b/dos")); r[0].second(repos("a/uno")) }; assertEquals("dos", escrito("buscar-github")); assertEquals(1, dice("b/dos")); assertEquals(0, dice("a/uno")); assertEquals(0, hay("estado-github")); assertEquals(1, elegido("Proyectos"))
            toca("repo"); assertEquals(1, hay("estado-versiones")); val antes = r.size; sale(); assertEquals(1, hay("estado-versiones")); assertTrue(r.size > antes, "se vuelve a pedir lo que se cortó"); runOnIdle { r.last().second(versiones) }; waitForIdle(); assertEquals(1, hay("version"))
            chip("Android"); val n = r.size; sale(); assertEquals(1, hay("version")); assertEquals(1, elegido("Android")); assertEquals(1, hay("descargar-app.apk")); assertEquals(0, hay("descargar-app.exe")); assertEquals(n, r.size, "no se vuelve a pedir")
            vuelve(); assertEquals(1, hay("repo")); assertEquals("dos", escrito("buscar-github"))
        }
    }

    @Test fun finderArchivos() {
        val r = mutableListOf<(String?) -> Unit>(); Net.slow = { _, f -> r += f }; Net.fake = null
        en(con(), Screen.Finder) {
            escribe("buscar-archivos", "vlc apk"); toca("filtros-archivos"); sale(); assertEquals("vlc apk", escrito("buscar-archivos")); assertEquals(1, dice("Ocultar filtros"))
            // Con un usuario y su clave dentro, no se recuerda.
            escribe("buscar-archivos", "https://ana:clave@x.com/a.zip"); sale(); assertEquals("", escrito("buscar-archivos"))
        }
    }

    /** Se bloquea a media búsqueda de archivos: sigue, termina y no se queda en «Buscando». */
    @Test fun finderArchivosBuscando() {
        val r = mutableListOf<() -> Unit>(); Http.fullHandler = { _, _, _, _ -> HttpReply(404, null) }; Http.slowFull = { r += it }; val s = con()
        en(s, Screen.Finder) {
            escribe("buscar-archivos", "chopin"); toca("buscar-archivos-boton"); assertEquals(1, hay("cancelar-archivos")); hasta("las peticiones") { r.isNotEmpty() }
            sale { val l = r.toList(); r.clear(); l.forEach { it() } }; hasta("el final") { val l = r.toList(); r.clear(); l.forEach { it() }; hay("buscar-archivos-boton") == 1 }; assertEquals(0, hay("cancelar-archivos")); assertEquals(listOf("chopin"), s.data.value.finderHistory)
        }
    }

    /** Lo que se estaba pidiendo, lo que se dijo de una descarga y un proyecto sin versiones siguen; la búsqueda de antes no pisa a la de después. */
    @Test fun finderBuscandoYDescargas() {
        val grande = 9_000_000_000L; val fav = com.allthis.ios.data.FinderFileFavs.toggle(emptyList(), "u/a", "v1", com.allthis.ios.data.GitHub.Asset("x.pdf", grande, 0, "https://zenodo.org/x"), 5)
        val r = mutableListOf<(String?) -> Unit>(); Net.slow = { _, f -> r += f }
        en(con { it.copy(finderFileFavs = fav) }, Screen.Finder) {
            toca("descargar-favorito-x.pdf"); assertEquals(1, hay("mensaje-favorito")); sale(); assertEquals(1, hay("mensaje-favorito"))
            chip("Proyectos"); r.clear(); escribe("buscar-github", "uno"); toca("buscar"); sale(); assertEquals(1, dice("Buscando en GitHub")); escribe("buscar-github", "dos"); toca("buscar"); assertEquals(2, r.size)
            runOnIdle { r[0](repos("a/uno")) }; waitForIdle(); assertEquals(0, dice("a/uno")); assertEquals(1, dice("Buscando en GitHub")); runOnIdle { r[1](repos("b/dos")) }; waitForIdle(); assertEquals(1, dice("b/dos"))
            toca("repo"); runOnIdle { r.last()("[]") }; waitForIdle(); assertEquals(1, dice("no publica versiones")); sale(); assertEquals(1, dice("no publica versiones")); vuelve()
            toca("repo"); runOnIdle { r.last()(versiones.replace("\"size\":10,", "\"size\":$grande,")) }; waitForIdle(); toca("descargar-app.apk"); assertEquals(1, hay("mensaje-descargar")); sale(); assertEquals(1, hay("mensaje-descargar"))
        }
    }

    @Test fun finderAlSalirCorta() {
        val r = mutableListOf<() -> Unit>(); Http.fullHandler = { _, _, _, _ -> HttpReply(404, null) }; Http.slowFull = { r += it }; val s = con()
        en(s, Screen.Finder) { escribe("buscar-archivos", "chopin"); toca("buscar-archivos-boton"); hasta("las peticiones") { r.isNotEmpty() }; vuelve(); repeat(40) { val l = r.toList(); r.clear(); l.forEach { it() }; mainClock.advanceTimeBy(2_000); waitForIdle(); Thread.sleep(20) }; assertEquals(emptyList(), s.data.value.finderHistory) }
    }

    @Test fun finderEnlaceConClaveYResultadosDeOtraBusqueda() {
        val r = mutableListOf<(String?) -> Unit>(); Net.slow = { _, f -> r += f }; val s = con()
        en(s, Screen.Finder) {
            chip("Proyectos"); escribe("buscar-github", "uno"); toca("buscar"); escribe("buscar-github", "dos"); runOnIdle { r[0](repos("a/uno")) }; waitForIdle(); assertTrue("Esto es de «uno»" in texto("resultados-de")); escribe("buscar-github", "uno"); assertEquals(0, hay("resultados-de"))
            toca("buscar"); escribe("buscar-github", ""); runOnIdle { r[1]("""{"total_count":0,"items":[]}""") }; waitForIdle(); assertEquals("Esto es de «uno».", texto("resultados-de")); assertEquals(1, dice("Sin resultados")); sale(); assertEquals("Esto es de «uno».", texto("resultados-de"))
            escribe("buscar-github", "ana:clave@x.com"); sale(); assertEquals("", escrito("buscar-github"))
        }
        s.addFinderSearch("https://ana:clave@x.com/a"); s.addFinderSearch("ana:clave@x.com/a"); assertEquals(listOf("uno"), s.data.value.finderHistory)
    }

    // ───────────── IPTV ─────────────

    @Test fun iptvImportar() {
        en(con(), Screen.Iptv) {
            escribe("pegar-m3u", "https://ejemplo.com/a.m3u8"); sale(); assertEquals("https://ejemplo.com/a.m3u8", escrito("pegar-m3u")); toca("revisar"); escribe("nombre-lista", "Mía"); sale(); assertEquals(1, hay("vista-previa")); assertEquals("Mía", escrito("nombre-lista")); chip("Descartar")
            // Con usuario y clave dentro, lo pegado se olvida; la vista previa, que los tapa, no.
            escribe("pegar-m3u", "http://tv.com/live/ana/secreta/1.ts\nhttp://tv.com/x.m3u8?username=ana&password=secreta"); sale(); assertEquals("", escrito("pegar-m3u"))
            escribe("pegar-m3u", "http://tv.com/x.m3u8?username=ana&password=secreta"); toca("revisar"); sale(); assertEquals(1, hay("vista-previa")); assertEquals(0, dice("secreta")); chip("Descartar"); assertEquals("", escrito("pegar-m3u"))
            for (t in listOf("ana:clave@tv.com/lista.m3u", "https://bien.com/a.m3u8\nana:clave@tv.com/lista.m3u", "https://x.com/a.m3u8?client_secret=abc")) { escribe("pegar-m3u", t); sale(); assertEquals("", escrito("pegar-m3u"), t) }
            "#EXTM3U\n#EXTINF:-1,Cine@Casa\nhttps://bien.com/a.m3u8".let { escribe("pegar-m3u", it); sale(); assertEquals(it, escrito("pegar-m3u"), "un título con arroba no es una clave") }
            escribe("pegar-m3u", "nada"); toca("revisar"); assertEquals(1, hay("mensaje-iptv")); sale(); assertEquals(1, hay("mensaje-iptv"))
        }
    }

    /** Lo leído de una foto va debajo de lo escrito mientras tanto, también si llega con la app bloqueada. */
    @Test fun iptvFoto() {
        Device.photo = "tmp/f.jpg"; var llega: (() -> Unit)? = null; Device.slowPhoto = { llega = it }; Ocr.answer = { "https://foto.com/b.m3u8" }
        en(con(), Screen.Iptv) {
            toca("iptv-foto"); escribe("pegar-m3u", "https://mio.com/a.m3u8"); sale { llega!!() }; hasta("lo leído") { "foto.com" in escrito("pegar-m3u") }; assertTrue(escrito("pegar-m3u").startsWith("https://mio.com/a.m3u8\n")); assertEquals(1, hay("iptv-ocr-aviso")); sale(); assertEquals(1, hay("iptv-ocr-aviso")); escribe("pegar-m3u", ""); assertEquals(0, hay("iptv-ocr-aviso"))
        }
    }

    /** La foto lleva una clave y llega con la app bloqueada: no se guarda, se dice y lo escrito sigue. */
    @Test fun iptvFotoConClave() {
        Device.photo = "tmp/f.jpg"; var llega: (() -> Unit)? = null; Device.slowPhoto = { llega = it }; Ocr.answer = { "http://tv.com/live/ana/secreta/1.ts" }
        en(con(), Screen.Iptv) {
            toca("iptv-foto"); escribe("pegar-m3u", "https://mio.com/a.m3u8"); sale { llega!!() }; hasta("el aviso") { hay("mensaje-iptv") == 1 }; assertTrue("no se ha guardado" in texto("mensaje-iptv")); assertEquals("https://mio.com/a.m3u8", escrito("pegar-m3u")); assertEquals(1, dice("Leer de una foto"))
            // Con la pantalla a la vista sí se enseña, para corregirlo.
            toca("iptv-foto"); runOnIdle { llega!!() }; hasta("lo leído") { "secreta" in escrito("pegar-m3u") }; sale(); assertEquals("", escrito("pegar-m3u"))
        }
    }

    /** Un bloqueo a media lectura: sigue leyendo y, con la pantalla otra vez a la vista, lo leído se enseña. */
    @Test fun iptvFotoLeyendo() {
        Device.photo = "tmp/f.jpg"; Ocr.answer = { "http://tv.com/live/ana/secreta/1.ts" }; Ocr.hold = true
        en(con(), Screen.Iptv) { toca("iptv-foto"); assertEquals(1, dice("Leyendo")); sale(); assertEquals(1, dice("Leyendo")); runOnIdle { Ocr.release() }; waitForIdle(); assertEquals(0, dice("Leyendo")); assertTrue("secreta" in escrito("pegar-m3u")) }
    }

    @Test fun iptvListaEstado() {
        en(con { it.copy(playlists = listOf(Playlist("p", "Lista", listOf(Channel("Uno", "https://a.com/1.m3u8", "Cine", lastState = "OK"), Channel("Dos", "https://b.com/2.m3u8", "Cine"))))) }, Screen.Iptv) { toca("lista"); assertEquals(2, hay("canal")); chip("Sin comprobar"); assertEquals(1, hay("canal")); sale(); assertEquals(1, elegido("Sin comprobar")); assertEquals(1, hay("canal")) }
    }

    /** Sin bloqueo inmediato la pantalla no se tapa, pero iOS corta la red igual: se para y no marca nada como caído. */
    @Test fun iptvSeParaAlSalirDeLaApp() {
        val dns = mutableListOf<(List<String>?) -> Unit>(); NetProbe.fakeResolveLater = { _, f -> dns += f }
        val s = con(300) { it.copy(playlists = listOf(Playlist("p", "Lista", listOf(Channel("Canal uno", "https://a.com/1.m3u8", "Cine")), permission = true))) }
        en(s, Screen.Iptv) {
            toca("lista"); chip("Comprobar (hasta 30)"); assertEquals(1, hay("cancelar-comprobacion"))
            runOnIdle { Biometrics.background!!.invoke() }; waitForIdle(); assertEquals(0, hay("bloqueo")); runOnIdle { dns.toList().forEach { it(null) } }; runOnIdle { Biometrics.foreground!!.invoke() }; waitForIdle()
            assertEquals(0, hay("bloqueo")); assertEquals(0, hay("cancelar-comprobacion")); assertTrue("Se paró" in texto("aviso-comprobar")); assertTrue(s.data.value.playlists[0].channels.all { it.lastState.isBlank() })
        }
    }

    @Test fun iptvListaAbierta() {
        val dns = mutableListOf<(List<String>?) -> Unit>(); NetProbe.fakeResolveLater = { _, f -> dns += f }
        val s = con { it.copy(playlists = listOf(Playlist("p", "Lista", listOf(Channel("Canal uno", "https://a.com/1.m3u8", "Cine"), Channel("Canal dos", "https://b.com/2.m3u8", "Deporte")), permission = true), Playlist("q", "Otra", listOf(Channel("Tres", "https://c.com/3.m3u8"))))) }
        en(s, Screen.Iptv) {
            onAllNodesWithTag("lista")[0].performSemanticsAction(SemanticsActions.OnClick); waitForIdle(); escribe("buscar-canal", "canal"); chip("Cine"); assertEquals(1, hay("canal")); chip("Orden: Nombre"); toca("canal"); assertEquals(1, dice("HISTORIAL")); sale(); assertEquals("canal", escrito("buscar-canal")); assertEquals(1, elegido("Cine")); assertEquals(1, elegido("Orden: Nombre")); assertEquals(1, hay("canal")); assertEquals(1, dice("HISTORIAL"))
            chip("Todos"); chip("Comprobar (hasta 30)"); assertEquals(1, hay("cancelar-comprobacion")); assertEquals(2, dns.size)
            // Se para y se dice; no se marca como caído lo que no dio tiempo a comprobar.
            sale { dns.toList().forEach { it(null) } }; assertEquals(0, hay("cancelar-comprobacion")); assertTrue("Se paró al bloquearse la app o salir de aquí" in texto("aviso-comprobar")); assertTrue(s.data.value.playlists[0].channels.all { it.lastState.isBlank() })
            onNodeWithContentDescription("Cambiar el nombre").performClick(); waitForIdle(); onNode(hasText("Lista") and androidx.compose.ui.test.hasSetTextAction()).performTextReplacement("Nueva"); waitForIdle(); sale(); chip("Guardar"); assertEquals("Nueva", s.data.value.playlists[0].name)
            // La otra lista no hereda nada.
            vuelve(); onAllNodesWithTag("lista")[1].performSemanticsAction(SemanticsActions.OnClick); waitForIdle(); assertEquals("", escrito("buscar-canal")); assertEquals(0, hay("aviso-comprobar")); assertEquals(1, hay("canal"))
        }
    }
}
