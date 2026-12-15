package com.allthis.ios

import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.assertCountEquals
import com.allthis.ios.data.Chargers
import com.allthis.ios.data.CountdownEvent
import com.allthis.ios.data.DocItem
import com.allthis.ios.data.Format
import com.allthis.ios.data.Fuel
import com.allthis.ios.data.FuelCache
import com.allthis.ios.data.GeoPlace
import com.allthis.ios.data.HomeLogic
import com.allthis.ios.data.Job
import com.allthis.ios.data.Net
import com.allthis.ios.data.ParkingAddress
import com.allthis.ios.data.Rec
import com.allthis.ios.data.ReverseGeocoder
import com.allthis.ios.data.Store
import com.allthis.ios.data.TaskItem
import com.allthis.ios.data.WorkMore
import com.allthis.ios.data.WorkRate
import com.allthis.ios.data.addDoc
import com.allthis.ios.data.fillParkingAddress
import com.allthis.ios.data.saveJob
import com.allthis.ios.ui.MobilityCache
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Paridad con Android (9-dic): «Próximos eventos» del Inicio con detalle, recordatorios con campana aparte, conectores por tipo,
 * caché en disco de los precios de gasolineras, dirección del aparcamiento y justificante de una ausencia enlazado a mano.
 */
class Paridad9DicTest {
    @get:Rule val rule = createComposeRule()

    @Before fun carpetaVacia() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-paridad9").toFile().path)
        Net.fake = null; MobilityCache.fuel = null; MobilityCache.fuelAt = 0; MobilityCache.here = null
        ReverseGeocoder.answer = { _, _ -> null }; ReverseGeocoder.calls = 0; ParkingAddress.resetTried()
    }

    @After fun limpiar() { Net.fake = null; MobilityCache.fuel = null; ReverseGeocoder.answer = { _, _ -> null } }

    private fun abrir(store: Store, start: Screen) {
        rule.setContent { AllThisIosApp(store, start) }
        rule.waitForIdle()
    }

    // Martes 15 de diciembre de 2026 a las 10:00.
    private val day = LocalDate(2026, 12, 15)
    private val now = LocalDateTime(day, LocalTime(10, 0))
    private fun d(n: Int) = day.plus(n, DateTimeUnit.DAY).toString()
    private fun event(id: String, date: String, pinned: Boolean = false) = CountdownEvent(id, "E$id", "2026-01-01", date, pinned = pinned)

    // ───────────── Inicio: «Próximos eventos» ─────────────

    @Test fun proximosEventosLasCuatroSiguientesSinRepetirLaDestacada() {
        val es = listOf(event("a", d(30)), event("b", d(2)), event("c", d(60), pinned = true), event("d", d(5)), event("e", d(9)), event("f", d(40)), event("pasada", d(-3)))
        // La destacada va arriba en grande; la lista son las 4 más próximas del resto (sin las pasadas).
        assertEquals(listOf("b", "d", "e", "a"), HomeLogic.upcomingRows(es, now).map { it.id })
        // Sin destacadas, la más próxima va arriba y la lista sigue con las demás.
        val sin = es.map { it.copy(pinned = false) }
        assertEquals(listOf("b"), HomeLogic.featured(sin, now).map { it.id })
        assertEquals(listOf("d", "e", "a", "f"), HomeLogic.upcomingRows(sin, now).map { it.id })
        assertTrue(HomeLogic.upcomingRows(listOf(event("x", d(3))), now).isEmpty())
    }

    @Test fun tocarUnEventoDelInicioAbreSuDetalle() {
        val store = Store()
        store.saveCountdown(CountdownEvent("", "Viaje a Roma", "", Format.today().plus(20, DateTimeUnit.DAY).toString(), pinned = true))
        store.saveCountdown(CountdownEvent("", "Cumple de Ana", "", Format.today().plus(4, DateTimeUnit.DAY).toString()))
        store.saveCountdown(CountdownEvent("", "Dentista", "", Format.today().plus(9, DateTimeUnit.DAY).toString()))
        abrir(store, Screen.Home)
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("inicio-proximos"))
        // Lo más próximo sale en la cápsula principal y no se repite abajo.
        rule.onNode(hasText("Cumple de Ana") and hasAnyAncestor(hasTestTag("inicio-proximos"))).assertDoesNotExist()
        rule.onNode(hasText("Dentista") and hasAnyAncestor(hasTestTag("inicio-proximos"))).assertExists()
        rule.onNode(hasText("Viaje a Roma") and hasAnyAncestor(hasTestTag("inicio-proximos"))).assertDoesNotExist()
        rule.onNode(hasText("Dentista") and hasAnyAncestor(hasTestTag("inicio-proximos"))).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Editar cuenta atrás").assertExists()
        rule.onNodeWithTag("evento-titulo").assertTextEquals("Nombre del acontecimiento", "Dentista")
    }

    @Test fun laDestacadaDelInicioAbreSuDetalle() {
        val store = Store()
        store.saveCountdown(CountdownEvent("", "Viaje a Roma", "", Format.today().plus(20, DateTimeUnit.DAY).toString(), pinned = true))
        abrir(store, Screen.Home)
        // Desde el 10-dic la destacada más próxima sale en la cápsula grande del Inicio («Lo más importante») y no se repite abajo.
        rule.onNode(hasText("Viaje a Roma") and hasAnyAncestor(hasTestTag("inicio-evento"))).assertDoesNotExist()
        rule.onNodeWithTag("inicio-importante").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Editar cuenta atrás").assertExists()
    }

    // ───────────── Inicio: recordatorios con campana ─────────────

    private fun task(id: String, due: String?, reminder: Boolean = false, time: String? = null, done: Boolean = false) =
        TaskItem(id, "T$id", due, done, createdAt = id.hashCode().toLong(), time = time, reminder = reminder)

    @Test fun recordatoriosAparteDeLasTareasComoAndroid() {
        val iso = day.toString()
        val tasks = listOf(task("t1", iso), task("r1", iso, reminder = true, time = "18:00"), task("r2", iso, reminder = true, time = "09:30"),
            task("rv", d(-2), reminder = true), task("rf", d(3), reminder = true), task("t2", null))
        val a = HomeLogic.agenda(tasks, iso) { iso }
        // Los de hoy, por hora; el vencido sigue con las tareas («Vencida»), y los de otro día no salen.
        assertEquals(listOf("r2", "r1"), a.reminders.map { it.id })
        assertEquals(setOf("t1", "rv", "t2"), a.taskRows.map { it.id }.toSet())
        assertTrue("rv" in a.overdue)
    }

    @Test fun elInicioEnsenaLosRecordatoriosConCampana() {
        val store = Store()
        val today = Format.today().toString()
        store.update { it.copy(tasks = listOf(task("t1", today), task("r1", today, reminder = true, time = "18:00"))) }
        abrir(store, Screen.Home)
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("inicio-hoy"))
        rule.onNodeWithTag("recordatorio-r1").assertExists()
        rule.onNode(hasText("Tt1") and hasAnyAncestor(hasTestTag("inicio-hoy"))).assertExists()
        // Tocar el recordatorio abre Tareas (como Android), sin marcarlo.
        rule.onNodeWithTag("recordatorio-r1").performClick()
        rule.waitForIdle()
        assertFalse(store.data.value.tasks.single { it.id == "r1" }.done)
    }

    // ───────────── Garaje: conectores, caché de precios y dirección ─────────────

    @Test fun numeroDeConectoresDeCadaTipo() {
        val osm = """{"elements":[{"type":"node","id":7,"lat":42.85,"lon":-2.67,"tags":{"socket:type2_combo":"2","socket:type2_combo:output":"150 kW","socket:type2":"4","socket:type2:output":"22 kW","socket:chademo":"yes"}}]}"""
        val c = Chargers.parse(osm)!!.single()
        assertEquals(mapOf("CCS" to 2, "Tipo 2" to 4), c.counts)
        assertEquals("CCS ×2 150 kW · CHAdeMO · Tipo 2 ×4 22 kW", c.connectorText)
    }

    private fun station(id: String, brand: String) =
        """{"C.P.":"01001","Dirección":"CALLE 1","Horario":"L-D: 24H","Latitud":"42,85","Localidad":"VITORIA","Longitud (WGS84)":"-2,67","Municipio":"Vitoria","Precio Gasolina 95 E5":"1,500","Precio Gasoleo A":"1,400","Provincia":"ÁLAVA","Rótulo":"$brand","Tipo Venta":"P","IDEESS":"$id"}"""
    private val fuelJson = """{"Fecha":"09\/12\/2026 08:00:00","ListaEESSPrecio":[${station("1", "GUARDADA")}]}"""

    @Test fun cacheDePreciosEnDiscoConCaducidad() {
        assertNull(FuelCache.load())
        val t = 1_765_000_000_000L
        assertTrue(FuelCache.save(fuelJson, t))
        val c = FuelCache.load()!!
        assertEquals("GUARDADA", c.snapshot.stations.single().brand)
        assertEquals(t, c.downloadedAt)
        assertTrue(c.fresh(t + 29 * 60_000)); assertFalse(c.fresh(t + 31 * 60_000))
        assertEquals("Sin conexión: precios descargados el 6 dic 2025 a las 05:46. Pueden haber cambiado.", FuelCache.staleText(t, TimeZone.UTC))
    }

    @Test fun preciosRecientesDelDiscoNoSeVuelvenADescargar() {
        FuelCache.save(fuelJson, Store.now() - 5 * 60_000)
        var calls = 0
        Net.fake = { calls++; null }
        abrir(Store(), Screen.Fuel)
        rule.onNodeWithTag("buscar-gasolinera").performTextInput("Vitoria")
        rule.waitForIdle()
        rule.onAllNodesWithTag("gasolinera").assertCountEquals(1)
        assertEquals(0, calls)
    }

    @Test fun sinConexionSeUsaLaUltimaDescargaConSuFecha() {
        FuelCache.save(fuelJson, Store.now() - 3 * 60 * 60_000) // de hace 3 h: caducada
        Net.fake = { null }
        abrir(Store(), Screen.Fuel)
        rule.onNodeWithTag("buscar-gasolinera").performTextInput("Vitoria")
        rule.waitForIdle()
        rule.onAllNodesWithTag("gasolinera").assertCountEquals(1)
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("precios-antiguos"))
        rule.onNodeWithTag("precios-antiguos").assertExists()
    }

    @Test fun descargaNuevaSeGuardaEnDisco() {
        Net.fake = { if (it == Fuel.URL) fuelJson else null }
        abrir(Store(), Screen.Fuel)
        rule.waitForIdle()
        val c = FuelCache.load()!!
        assertEquals("GUARDADA", c.snapshot.stations.single().brand)
        assertTrue(c.fresh(Store.now()))
    }

    @Test fun direccionDelAparcamientoPorGeocodificacionInversa() {
        assertEquals("Calle Mayor 3, Vitoria-Gasteiz", ParkingAddress.format(GeoPlace("Calle Mayor", "3", "Vitoria-Gasteiz", "Calle Mayor, 3")))
        assertEquals("Vitoria-Gasteiz", ParkingAddress.format(GeoPlace(locality = "Vitoria-Gasteiz")))
        assertEquals("Parque de la Florida", ParkingAddress.format(GeoPlace(line = "Parque de la Florida")))
        assertEquals("", ParkingAddress.format(GeoPlace()))
        val store = Store()
        val id = store.saveRec(Rec("", "parking", "Aparcado a las 9:00", note = "Planta -2", lat = 42.85, lon = -2.67))
        ReverseGeocoder.answer = { _, _ -> GeoPlace("Calle Dato", "12", "Vitoria-Gasteiz") }
        abrir(store, Screen.Records("garage.parking"))
        rule.waitForIdle()
        val r = store.data.value.records.single { it.id == id }
        assertEquals("Calle Dato 12, Vitoria-Gasteiz", ParkingAddress.of(r))
        assertEquals("Aparcado a las 9:00", r.title) // no se toca el título ni la nota
        assertEquals("Planta -2", r.note)
        rule.onNodeWithTag("direccion-aparcamiento").assertTextEquals("Calle Dato 12, Vitoria-Gasteiz")
        // Una sola petición por aparcamiento (Apple limita las peticiones).
        store.fillParkingAddress(r.copy(extra = emptyMap()))
        assertEquals(1, ReverseGeocoder.calls)
    }

    @Test fun sinRespuestaNoSeInventaDireccion() {
        val store = Store()
        val id = store.saveRec(Rec("", "parking", "Aparcado a las 9:00", lat = 42.85, lon = -2.67))
        store.fillParkingAddress(store.data.value.records.single { it.id == id })
        assertEquals("", ParkingAddress.of(store.data.value.records.single { it.id == id }))
        // Sin posición no se pregunta.
        val sin = store.saveRec(Rec("", "parking", "Aparcado a las 10:00"))
        store.fillParkingAddress(store.data.value.records.single { it.id == sin })
        assertEquals(1, ReverseGeocoder.calls)
    }

    // ───────────── Trabajo: justificante enlazado a mano ─────────────

    @Test fun documentosParaElJustificante() {
        val docs = listOf(
            DocItem("a", "Parte médico", "parte.pdf", "Documentos/parte.pdf", category = "Salud", updatedAt = 30),
            DocItem("b", "Factura luz", "luz.pdf", "Documentos/luz.pdf", category = "Facturas", updatedAt = 50),
            DocItem("c", "Justificante cita", "cita.jpg", "Documentos/cita.jpg", category = "Trabajo", tags = listOf("médico"), updatedAt = 10),
        )
        assertEquals(listOf("b", "a", "c"), WorkMore.proofCandidates(docs, "").map { it.id })
        assertEquals(listOf("a", "c"), WorkMore.proofCandidates(docs, "medico").map { it.id }) // sin tildes; también etiquetas
        assertEquals("Parte médico", WorkMore.proofTitle(docs, "a"))
        assertNull(WorkMore.proofTitle(docs, "borrado")); assertNull(WorkMore.proofTitle(docs, ""))
    }

    @Test fun enlazarUnDocumentoComoJustificanteDeUnaAusencia() {
        val store = Store()
        store.saveJob(Job("", "Hospital", rates = listOf(WorkRate("Normal", 1200))))
        store.addDoc(DocItem("", "Parte médico", "parte.pdf", "Documentos/parte.pdf", category = "Salud"))
        val docId = store.data.value.docs.single().id
        abrir(store, Screen.Work)
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("dia-trabajo"))
        rule.onAllNodes(hasText("Ausencia") and hasAnyAncestor(hasTestTag("dia-trabajo"))).onFirst().performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("enlazar-justificante").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("doc-justificante-$docId").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("justificante-enlazado").performScrollTo().assertExists()
        rule.onNodeWithText("Justificante entregado").performScrollTo().performClick()
        rule.onNodeWithTag("turno-guardar").performScrollTo().performClick()
        rule.waitForIdle()
        val s = store.data.value.workShifts.single()
        assertEquals("Ausencia", s.kind); assertEquals(docId, s.docId); assertEquals("Justificante entregado", s.proof)
    }

    @Test fun quitarElJustificanteNoBorraElDocumento() {
        val store = Store()
        store.saveJob(Job("", "Hospital", rates = listOf(WorkRate("Normal", 1200))))
        store.addDoc(DocItem("", "Parte médico", "parte.pdf", "Documentos/parte.pdf"))
        val docId = store.data.value.docs.single().id
        val jobId = store.data.value.jobs.single().id
        store.update { it.copy(workShifts = listOf(com.allthis.ios.data.WorkShift("s1", jobId, Format.today().toString(), "Ausencia", docId = docId))) }
        abrir(store, Screen.Work)
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("dia-trabajo"))
        rule.onAllNodes(hasText("Ausencia", substring = true) and hasAnyAncestor(hasTestTag("dia-trabajo"))).onFirst().performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("quitar-justificante").performScrollTo().performClick()
        rule.onNodeWithTag("turno-guardar").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals("", store.data.value.workShifts.single().docId)
        assertEquals(1, store.data.value.docs.size)
    }
}
