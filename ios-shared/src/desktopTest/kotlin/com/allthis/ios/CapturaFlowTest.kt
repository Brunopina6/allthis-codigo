package com.allthis.ios

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.allthis.ios.data.AppleCalendar
import com.allthis.ios.data.AppleEvent
import com.allthis.ios.data.CalAccess
import com.allthis.ios.data.CalendarEntry
import com.allthis.ios.data.Device
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.Format
import com.allthis.ios.data.IncomingLinks
import com.allthis.ios.data.Movement
import com.allthis.ios.data.Ocr
import com.allthis.ios.data.Store
import com.allthis.ios.data.captureInbox
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Tique, nómina, bandeja, enlaces de Atajos, suscripciones y Calendario de Apple pulsando como una persona. */
class CapturaFlowTest {
    @get:Rule val rule = createComposeRule()

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-captura-ui").toFile().path)
        FileIo.picked = emptyList(); FileIo.fake.clear()
        Ocr.answer = null; Ocr.calls.clear()
        Device.written.clear(); Device.deleted.clear(); Device.created.clear(); Device.photo = null; Device.micAllowed = true; Device.transcript = "hola mundo"; Device.recordSeconds = 4.0
        AppleCalendar.reset()
        IncomingLinks.consume()
    }

    /** No deja nada pendiente para las pruebas que vienen después (enlaces, OCR, foto, calendario). */
    @After fun recoger() {
        rule.waitForIdle()
        IncomingLinks.consume()
        Ocr.answer = null; Ocr.calls.clear()
        Device.photo = null; FileIo.picked = emptyList(); FileIo.fake.clear()
        AppleCalendar.reset()
    }

    private fun abrir(store: Store, start: Screen): Store {
        rule.setContent { AllThisIosApp(store, start) }
        rule.waitForIdle()
        return store
    }

    private fun foto(path: String, bytes: ByteArray, text: String?) {
        Device.photo = path
        FileIo.fake[path] = bytes
        Ocr.answer = { text }
    }

    @Test fun tiqueDeFotoAGastoConDocumento() {
        foto("/tmp/tique-ficticio.jpg", byteArrayOf(1, 2, 3, 4), Ficticios.tique)
        Ocr.gap = { com.allthis.ios.data.OcrGap(3, listOf(2)) }
        val store = abrir(Store(), Screen.Receipt)
        rule.onNodeWithTag("tique-foto").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTag("tique-comercio").fetchSemanticsNodes().isNotEmpty() }
        Ocr.gap = null; rule.onNode(androidx.compose.ui.test.hasText("No se ha podido leer la página 2.", substring = true)).assertExists()
        // Vista previa: nada guardado todavía en Finanzas.
        assertTrue(store.data.value.movements.isEmpty())
        rule.onNodeWithTag("tique-comercio").assertTextContains("Mercadona Ficticia")
        rule.onNodeWithTag("tique-total").assertTextContains("14,29")
        // Se quita una línea: avisa de que la suma ya no cuadra.
        rule.onNodeWithTag("tique-linea-0-quitar").performScrollTo().performClick()
        rule.onNodeWithTag("tique-aviso").assertExists()
        rule.onNodeWithTag("tique-guardar").performClick()
        rule.waitForIdle()
        val m = store.data.value.movements.single()
        assertEquals(1429L, m.cents); assertEquals("Comida", m.category); assertEquals("2027-03-12", m.date)
        val doc = store.data.value.docs.single()
        assertEquals("tique:${doc.id}", m.source)
        assertTrue(doc.title.startsWith("Tique · Mercadona Ficticia"))
        assertEquals("Facturas", doc.category)
        assertEquals(4, store.data.value.prices.size)
        rule.onNodeWithTag("historial-precios").assertExists()
        // El mismo tique otra vez: no se guarda dos veces.
        Device.photo = "/tmp/tique-ficticio.jpg"
        rule.onNodeWithTag("tique-foto").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTag("tique-mensaje").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("ya está guardado", substring = true).assertExists()
        assertEquals(1, store.data.value.movements.size)
    }

    @Test fun tiqueIlegibleSeRellenaAMano() {
        foto("/tmp/tique-borroso.jpg", byteArrayOf(5, 6, 7), "")
        val store = abrir(Store(), Screen.Receipt)
        rule.onNodeWithTag("tique-foto").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTag("tique-total").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("rellena los datos a mano", substring = true).assertExists()
        rule.onNodeWithTag("tique-guardar").assertIsNotEnabled()
        rule.onNodeWithTag("tique-total").performTextInput("7,30")
        rule.onNodeWithTag("tique-guardar").performClick()
        rule.waitForIdle()
        assertEquals(730L, store.data.value.movements.single().cents)
        assertEquals(1, store.data.value.docs.size)
    }

    @Test fun nominaDeFotoARegistro() {
        foto("/tmp/nomina-ficticia.jpg", byteArrayOf(8, 8, 8), Ficticios.nomina)
        val store = abrir(Store(), Screen.Payslip)
        rule.onNodeWithTag("nomina-foto").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTag("nomina-titulo").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(store.data.value.records.isEmpty())
        rule.onNodeWithTag("nomina-titulo").assertTextContains("Julio 2027")
        rule.onNodeWithTag("nomina-neto").assertTextContains("1.404,38")
        rule.onNodeWithTag("nomina-guardar").performClick()
        rule.waitForIdle()
        val r = store.data.value.records.single()
        assertEquals("payslip", r.kind); assertEquals(140_438L, r.amountCents); assertEquals(1720.0, r.target); assertEquals("2027-07-01", r.date)
        val doc = store.data.value.docs.single()
        assertEquals(doc.id, r.extra["doc"]); assertEquals("Trabajo", doc.category); assertTrue(doc.title.startsWith("Nómina julio 2027"))
    }

    @Test fun nominaSinDatosQuedaVacia() {
        foto("/tmp/nomina-rara.jpg", byteArrayOf(4, 4), "documento sin cifras")
        val store = abrir(Store(), Screen.Payslip)
        rule.onNodeWithTag("nomina-foto").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTag("nomina-titulo").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("nomina-guardar").assertIsNotEnabled()
        rule.onNodeWithTag("nomina-titulo").performTextInput("Mayo 2027")
        rule.onNodeWithTag("nomina-guardar").performClick()
        rule.waitForIdle()
        val r = store.data.value.records.single()
        assertNull(r.amountCents); assertNull(r.target)
    }

    @Test fun enlaceDeAtajosAbreVistaPreviaDeLaBandeja() {
        val store = abrir(Store(), Screen.Home)
        rule.runOnIdle { assertTrue(IncomingLinks.handle("allthis://capturar?texto=Comprar%20pilas")) }
        rule.waitUntil(5000) { rule.onAllNodesWithTag("entrante-texto").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(store.data.value.records.isEmpty())
        rule.onNodeWithTag("entrante-guardar").performClick()
        rule.waitForIdle()
        val r = store.data.value.records.single()
        assertEquals("inbox", r.kind); assertEquals("Comprar pilas", r.title)
        rule.onNodeWithTag("entrante-hecho").assertExists()
    }

    @Test fun enlaceDeGastoPideConfirmar() {
        val store = abrir(Store(), Screen.Home)
        rule.runOnIdle { IncomingLinks.handle("allthis://gasto?importe=12,50&comercio=Panader%C3%ADa%20Ficticia") }
        rule.waitUntil(5000) { rule.onAllNodesWithTag("gasto-importe").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("gasto-importe").assertTextContains("12,50")
        assertTrue(store.data.value.movements.isEmpty())
        rule.onNodeWithTag("gasto-guardar").performScrollTo().performClick()
        rule.waitForIdle()
        val m = store.data.value.movements.single()
        assertEquals(1250L, m.cents); assertEquals("Panadería Ficticia", m.merchant); assertEquals(Format.today().toString(), m.date)
        // Importe que no se entiende: se avisa y no se puede guardar hasta escribirlo.
        rule.runOnIdle { IncomingLinks.handle("allthis://gasto?importe=mucho") }
        rule.waitUntil(5000) { rule.onAllNodesWithTag("gasto-importe-raro").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("gasto-guardar").assertIsNotEnabled()
        rule.onNodeWithTag("gasto-descartar").performClick()
        rule.waitForIdle()
        assertEquals(1, store.data.value.movements.size)
        // Enlace desconocido: solo se explica.
        rule.runOnIdle { IncomingLinks.handle("allthis://borrar?todo=1") }
        rule.waitUntil(5000) { rule.onAllNodesWithTag("enlace-no-valido").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun dictarEnLaBandejaYConvertirEnTarea() {
        val store = abrir(Store(), Screen.Records("mind.inbox"))
        rule.onNodeWithTag("bandeja-dictar").performClick()
        rule.onNodeWithText("Parar dictado").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("bandeja-texto").assertTextContains("hola mundo")
        rule.onNodeWithTag("bandeja-apuntar").performClick()
        rule.waitForIdle()
        val r = store.data.value.records.single { it.kind == "inbox" }
        assertEquals("hola mundo", r.title)
        // La grabación queda en la Grabadora con su transcripción.
        assertEquals("hola mundo", store.data.value.files.single().text)
        rule.onNodeWithTag("bandeja-atajos").assertExists()
    }

    @Test fun convertirApunteDesdeSuFicha() {
        val store = Store()
        val id = store.captureInbox("Llamar a la gestoría ficticia")
        abrir(store, Screen.RecordEdit("inbox", id))
        rule.onNodeWithTag("bandeja-convertir").performScrollTo()
        rule.onNodeWithText("Tarea").performClick()
        rule.onNodeWithTag("convertir").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals("Llamar a la gestoría ficticia", store.data.value.tasks.single().title)
        assertTrue(store.data.value.records.single().done)
    }

    @Test fun pantallaDeAtajosExplicaLosPasos() {
        abrir(Store(), Screen.Shortcuts)
        rule.onNodeWithTag("atajo-bandeja").assertExists()
        rule.onNodeWithTag("atajo-gasto").performScrollTo()
        rule.onNodeWithText("No detecta los pagos con la tarjeta física", substring = true).assertExists()
        rule.onNodeWithTag("atajo-livecontainer").performScrollTo().assertExists()
        rule.onNodeWithTag("atajo-aparcar").performScrollTo().assertExists()
        rule.onAllNodesWithText("Copiar")[0].performScrollTo().performClick()
        rule.onNodeWithTag("atajo-copiado").assertExists()
    }

    @Test fun suscripcionesPropuestasEnLaPantalla() {
        val store = Store()
        store.update { d -> d.copy(movements = (1..3).map { i -> Movement("m$i", 1099, false, "Ocio", "", "2027-0$i-07", 0, merchant = "STREAMING FICTICIO") }) }
        abrir(store, Screen.Records("finance.subscriptions"))
        rule.onNodeWithTag("suscripciones-detectadas").assertExists()
        assertTrue(store.data.value.records.isEmpty())
        rule.onNodeWithTag("sus-anadir-streaming ficticio").performClick()
        rule.waitForIdle()
        val r = store.data.value.records.single()
        assertEquals("subscription", r.kind); assertEquals(1099L, r.amountCents)
    }

    @Test fun calendarioDeAppleConPermiso() {
        val today = Format.today().toString()
        AppleCalendar.stored += AppleEvent("ek1", "Cumpleaños ficticio", today, allDay = true, calendar = "Familia")
        val store = abrir(Store(), Screen.Calendar)
        rule.onAllNodesWithText("Cumpleaños ficticio").assertCountIs(0)
        rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("apple-ver"))
        rule.onNode(isToggleable() and hasAnyAncestor(hasTestTag("apple-ver"))).performClick()
        rule.waitForIdle()
        assertEquals(1, AppleCalendar.requests)
        assertTrue(store.data.value.appleCalendarOn)
        rule.waitUntil(5000) { rule.onAllNodesWithText("1 evento del iPhone", substring = true).fetchSemanticsNodes().isNotEmpty() }
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Cumpleaños ficticio"))
        // Solo se lee: no se copia a AllThis.
        assertTrue(store.data.value.calendar.isEmpty())
    }

    @Test fun calendarioDeAppleDenegadoLoDice() {
        AppleCalendar.grantOnRequest = false
        val store = abrir(Store(), Screen.Calendar)
        rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("apple-ver"))
        rule.onNode(isToggleable() and hasAnyAncestor(hasTestTag("apple-ver"))).performClick()
        rule.waitForIdle()
        assertTrue(!store.data.value.appleCalendarOn)
        rule.onNodeWithText("Has denegado el acceso", substring = true).assertExists()
    }

    @Test fun citaAlCalendarioDeAppleSinDuplicar() {
        AppleCalendar.access = CalAccess.GRANTED
        val store = Store()
        val day = Format.today().toString()
        val id = store.saveEntry(CalendarEntry("", "", "Revisión ficticia", day, time = "11:00"))
        store.update { it.copy(appleCalendarOn = true) }
        abrir(store, Screen.EntryEdit(id, null))
        rule.onNodeWithTag("cita-a-apple").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals("Revisión ficticia", AppleCalendar.added.single().title)
        assertEquals("apple-1", store.data.value.appleLinks[id])
        rule.onNodeWithTag("cita-apple-mensaje").assertExists()
        // En el calendario sale una sola vez (la de AllThis).
        rule.onNodeWithText("Ya está en el Calendario de Apple", substring = true).assertExists()
    }

    @Test fun calendarioNoRepiteLaCitaAnadida() {
        AppleCalendar.access = CalAccess.GRANTED
        val day = Format.today().toString()
        AppleCalendar.stored += AppleEvent("apple-1", "Revisión ficticia", day, "11:00")
        AppleCalendar.stored += AppleEvent("ek9", "Del iPhone ficticio", day, "12:00")
        val store = Store()
        val id = store.saveEntry(CalendarEntry("", "", "Revisión ficticia", day, time = "11:00"))
        store.update { it.copy(appleCalendarOn = true, appleLinks = mapOf(id to "apple-1")) }
        abrir(store, Screen.Calendar)
        rule.onNodeWithText("Agenda").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithText("Del iPhone ficticio").fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithText("Revisión ficticia").assertCountIs(1)
    }
}

private fun androidx.compose.ui.test.SemanticsNodeInteractionCollection.assertCountIs(n: Int) = assertEquals(n, fetchSemanticsNodes().size)
