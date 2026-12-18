package com.allthis.ios

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.geometry.Offset
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.Capture
import com.allthis.ios.data.CaptureType
import com.allthis.ios.data.Clipboard
import com.allthis.ios.data.DataSearch
import com.allthis.ios.data.Device
import com.allthis.ios.data.DocItem
import com.allthis.ios.data.Docs
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.Format
import com.allthis.ios.data.InboxDraft
import com.allthis.ios.data.InboxTarget
import com.allthis.ios.data.Links
import com.allthis.ios.data.LongText
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.Ocr
import com.allthis.ios.data.OcrState
import com.allthis.ios.data.Organized
import com.allthis.ios.data.Store
import com.allthis.ios.data.Vault
import com.allthis.ios.data.VaultKeys
import com.allthis.ios.data.addDoc
import com.allthis.ios.data.captureInbox
import com.allthis.ios.data.inboxTo
import com.allthis.ios.data.inboxToDocLink
import com.allthis.ios.data.saveLinkDoc
import com.allthis.ios.data.saveOrganized
import com.allthis.ios.data.saveDoc
import com.allthis.ios.data.setDocOcr
import com.allthis.ios.ui.AssistantMemory
import com.allthis.ios.ui.SearchMemory
import com.allthis.ios.ui.searchTarget
import kotlinx.datetime.LocalDateTime
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Mejoras del 9-dic en Documentos, bóveda, bandeja, buscador y Asistente (docs/IOS_DOCUMENTS_REVIEW.md, «🆕 9-dic»). Cada prueba
 * fallaba antes del cambio que comprueba.
 */
class MejorasDocumentosTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var dir: File

    @Before fun limpio() {
        dir = kotlin.io.path.createTempDirectory("allthis-ios-mejoras-docs").toFile()
        System.setProperty("allthis.ios.dir", dir.path)
        Vault.lock(); VaultKeys.key = null; VaultKeys.refuse = false
        Biometrics.available = "Face ID"; Biometrics.succeed = true
        FileIo.picked = emptyList(); FileIo.fake.clear(); FileIo.previewed = null
        Device.written.clear(); Device.deleted.clear(); Device.created.clear(); Device.shared = null
        Device.micAllowed = true; Device.recordSeconds = 4.0; Device.transcript = "hola mundo"
        Links.opened = null; Clipboard.text = null
        Ocr.answer = null
        NodeLock.lockAll()
        SearchMemory.clear()
        AssistantMemory.resume = null
    }

    @After fun fin() { AssistantMemory.resume = null; SearchMemory.clear(); Vault.lock() }

    private val now = LocalDateTime(2026, 12, 9, 10, 0)

    /** Desplaza la ficha del documento hasta [tag] (la lista es perezosa: lo de abajo no existe hasta que se ve). */
    private fun ficha(tag: String): androidx.compose.ui.test.junit4.ComposeContentTestRule {
        rule.onNodeWithTag("doc-ficha-lista").performScrollToNode(hasTestTag(tag))
        return rule
    }

    private fun pdf(store: Store, title: String, extra: (DocItem) -> DocItem = { it }): String {
        val path = "Documentos/${title.hashCode()}-doc.pdf"
        Device.written[path] = "%PDF $title".encodeToByteArray()
        return store.addDoc(extra(DocItem("", title, "doc.pdf", path, mime = "application/pdf", size = 10, sha256 = title.hashCode().toString(), createdAt = 1, updatedAt = 1)))
    }

    // ───────────── 1. Enlaces sin la puntuación de la frase ─────────────

    @Test fun enlacesSinLaPuntuacionFinal() {
        assertEquals("https://ejemplo.es/a", Capture.findUrl("mira https://ejemplo.es/a."))
        assertEquals("https://ejemplo.es/a", Capture.findUrl("(https://ejemplo.es/a)"))
        assertEquals("www.ejemplo.es", Capture.findUrl("¿has visto www.ejemplo.es?"))
        assertEquals("https://ejemplo.es/a", Capture.findUrl("«https://ejemplo.es/a»,"))
        // Los paréntesis de la propia dirección se respetan.
        assertEquals("https://es.wikipedia.org/wiki/Kotlin_(lenguaje)", Capture.findUrl("ver https://es.wikipedia.org/wiki/Kotlin_(lenguaje)."))
        assertNull(Capture.findUrl("sin enlace aquí"))
        assertNull(Capture.findUrl("https://."))

        val l = Capture.classify("Receta de bizcocho: https://ejemplo.es/bizcocho.", now)
        assertEquals(CaptureType.LINK, l.type)
        assertEquals("https://ejemplo.es/bizcocho", l.url)
        assertEquals("Receta de bizcocho", l.title)

        // En la bandeja: «Guardar el enlace en Documentos» y «Convertir en enlace».
        val store = Store()
        val id = store.captureInbox("Manual de la lavadora https://ejemplo.es/manual.pdf.")
        store.inboxToDocLink(id, "Manual de la lavadora")
        assertEquals("https://ejemplo.es/manual.pdf", store.data.value.docs.single().url)
        val id2 = store.captureInbox("mira www.ejemplo.es/oferta!")
        store.inboxTo(id2, InboxTarget.LINK, "Oferta", null, null)
        assertTrue(store.data.value.notes.single().body.startsWith("https://www.ejemplo.es/oferta\n"), store.data.value.notes.single().body)
    }

    // ───────────── 2. El buscador encuentra los enlaces por su dirección ─────────────

    @Test fun elBuscadorEncuentraEnlacesPorSuDireccion() {
        val store = Store()
        val id = store.saveLinkDoc("tienda-ficticia.es/garantia", "Lavadora")!!
        val hit = DataSearch.search(store.data.value, "tienda ficticia", requireAll = true).single()
        assertEquals(id, hit.id)
        assertTrue(hit.detail.contains("tienda-ficticia.es/garantia"), hit.detail)
    }

    // ───────────── 3. Autocompletado del buscador ─────────────

    @Test fun autocompletadoComoAndroid() {
        val store = Store()
        store.saveNote(null, "Seguro del coche", "póliza")
        store.saveNote(null, "Seguridad social", "")
        store.addTask("Seguro de la casa", null)
        val d = store.data.value
        assertEquals(listOf("seguro", "seguridad"), DataSearch.suggestions(d, "segu"))
        assertEquals(listOf("coche seguro", "coche seguridad"), DataSearch.suggestions(d, "coche segu"))
        // Con la palabra completa, con una sola letra o con un espacio al final no se propone nada.
        assertTrue(DataSearch.suggestions(d, "seguro").isEmpty())
        assertTrue(DataSearch.suggestions(d, "s").isEmpty())
        assertTrue(DataSearch.suggestions(d, "segu ").isEmpty())
        // Filtro por sección.
        assertEquals(listOf("seguro"), DataSearch.suggestions(d, "segu", group = "Tareas"))

        rule.setContent { AllThisIosApp(store, Screen.Search) }
        rule.onNodeWithTag("buscar-todo").performTextInput("segu")
        rule.waitForIdle()
        rule.onAllNodesWithTag("sugerencia").onFirst().performClick()
        rule.waitForIdle()
        assertEquals("seguro ", SearchMemory.query)
        rule.onNodeWithTag("sugerencias").assertDoesNotExist()
    }

    // ───────────── 4. Abrir la tarea y la cuenta atrás encontradas ─────────────

    @Test fun abrirLaTareaYLaCuentaAtrasEncontradas() {
        val store = Store()
        store.addTask("Renovar el pasaporte", null)
        store.saveEvent(null, "Boda de Lucía", "2027-05-20")
        val d = store.data.value
        val task = DataSearch.search(d, "pasaporte").single()
        assertEquals(Screen.TaskEdit(d.tasks.single().id), searchTarget(task))
        val event = DataSearch.search(d, "boda").single()
        assertEquals(Screen.CountdownEdit(d.events.single().id), searchTarget(event))

        rule.setContent { AllThisIosApp(store, Screen.Search) }
        rule.onNodeWithTag("buscar-todo").performTextInput("pasaporte")
        rule.waitForIdle()
        rule.onAllNodesWithTag("resultado").onFirst().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("tarea-editar-titulo").assertTextContains("Renovar el pasaporte")
    }

    // ───────────── 5 y 6. Lectura del texto (OCR) ─────────────

    @Test fun unaLecturaColgadaSePuedeRepetir() {
        val store = Store()
        // Quedó «leyendo» guardado porque la app se cerró a mitad de la lectura.
        val id = pdf(store, "Contrato") { it.copy(ocrState = OcrState.RUNNING) }
        assertFalse(Docs.isReading(store.data.value.docs.single()))
        Ocr.answer = { "Contrato de alquiler" }
        rule.setContent { AllThisIosApp(store, Screen.Documents(id)) }
        ficha("estado-ocr").onNodeWithTag("estado-ocr").assertTextContains("no terminó", substring = true)
        ficha("leer-texto").onNodeWithTag("leer-texto").performClick()
        rule.waitForIdle()
        val d = store.data.value.docs.single()
        assertEquals(OcrState.DONE, d.ocrState)
        assertEquals("Contrato de alquiler", d.ocr)
    }

    @Test fun volverALeerQueFallaNoBorraElTexto() {
        val store = Store()
        val id = pdf(store, "Seguro") { it.copy(ocr = "Póliza 1234", ocrState = OcrState.DONE) }
        Ocr.answer = null // la lectura falla
        var err: String? = null
        Docs.runOcr(store, id) { err = it }
        val d = store.data.value.docs.single()
        assertEquals("Póliza 1234", d.ocr)
        assertEquals(OcrState.DONE, d.ocrState)
        assertTrue(err != null)
        // Sigue saliendo en el buscador por su texto.
        assertEquals(id, DataSearch.search(store.data.value, "poliza").single().id)
        // Un documento sin texto previo sí queda como «error».
        val id2 = pdf(store, "Factura")
        Docs.runOcr(store, id2)
        assertEquals(OcrState.FAILED, store.data.value.docs.single { it.id == id2 }.ocrState)
    }

    @Test fun lecturaQueQuedoAMediasYFallaNoBorraElTexto() {
        val store = Store()
        // «Volver a leer» que se cortó al cerrarse la app: quedó «leyendo» con el texto anterior.
        val id = pdf(store, "Seguro") { it.copy(ocr = "Póliza 1234", ocrState = OcrState.RUNNING) }
        // La lectura falla.
        Ocr.answer = null
        Docs.runOcr(store, id)
        store.data.value.docs.single().let { assertEquals("Póliza 1234", it.ocr); assertEquals(OcrState.DONE, it.ocrState) }
        // Tampoco se borra si la lectura no encuentra nada.
        store.setDocOcr(id, "Póliza 1234", OcrState.RUNNING)
        Ocr.answer = { "   " }
        var err: String? = null
        Docs.runOcr(store, id) { err = it }
        store.data.value.docs.single().let { assertEquals("Póliza 1234", it.ocr); assertEquals(OcrState.DONE, it.ocrState) }
        assertTrue(err!!.contains("se conserva"))
        assertEquals(id, DataSearch.search(store.data.value, "poliza").single().id)
    }

    // ───────────── 7. Nota larga de la bóveda ─────────────

    @Test fun unaNotaLargaDeLaBovedaSePuedeGuardar() {
        val store = Store()
        var err: String? = "sin respuesta"
        Vault.unlock(store) { err = it }
        assertNull(err)
        rule.setContent { AllThisIosApp(store, Screen.Vault) }
        rule.onNodeWithTag("boveda-nota").performClick()
        rule.onNodeWithTag("boveda-titulo").performTextInput("Claves del router")
        rule.onNodeWithTag("boveda-texto").performTextInput((1..80).joinToString("\n") { "Línea $it de la nota cifrada" })
        rule.waitForIdle()
        // Antes la pantalla no se desplazaba y el botón quedaba fuera, sin poder pulsarlo.
        rule.onNodeWithTag("guardar-boveda").performScrollTo().assertIsDisplayed().performClick()
        rule.waitForIdle()
        assertEquals(1, store.data.value.vault.size)
        assertTrue(Vault.meta(store.data.value.vault.single())!!.body.contains("Línea 80"))
    }

    // ───────────── 8. Filtro de categoría que se queda sin documentos ─────────────

    @Test fun elFiltroDeCategoriaNoDesapareceSinAvisar() {
        val store = Store()
        val id = pdf(store, "Analítica") { it.copy(category = "Salud") }
        pdf(store, "Escrituras") { it.copy(category = "Casa") }
        rule.setContent { AllThisIosApp(store, Screen.Documents()) }
        rule.onNodeWithText("Salud").performClick()
        rule.waitForIdle()
        assertEquals(1, rule.onAllNodesWithTag("documento").fetchSemanticsNodes().size)
        // El único documento de Salud pasa a otra categoría.
        rule.runOnIdle { store.saveDoc(store.data.value.docs.single { it.id == id }.copy(category = "Casa")) }
        rule.waitForIdle()
        rule.onNodeWithText("Salud").assertExists()
        rule.onNodeWithTag("documentos-sin-resultados").assertExists()
        rule.onNodeWithTag("ver-todos-documentos").performClick()
        rule.waitForIdle()
        assertEquals(2, rule.onAllNodesWithTag("documento").fetchSemanticsNodes().size)
    }

    // ───────────── 9. Compartir un documento cuyo archivo falta ─────────────

    @Test fun compartirSinArchivoLoDice() {
        val store = Store()
        val id = store.addDoc(DocItem("", "Recibo antiguo", "recibo.pdf", "Documentos/no-esta.pdf", mime = "application/pdf", createdAt = 1))
        rule.setContent { AllThisIosApp(store, Screen.Documents(id)) }
        rule.onNodeWithTag("compartir-documento").performClick()
        rule.waitForIdle()
        assertNull(Device.shared)
        ficha("mensaje-documento").onNodeWithTag("mensaje-documento").assertTextContains("no se puede compartir", substring = true)
    }

    // ───────────── 10. Mover a la bóveda con confirmación ─────────────

    @Test fun moverALaBovedaPideConfirmacionYConservaLosCambios() {
        val store = Store()
        val id = pdf(store, "DNI") { it.copy(category = "Identidad") }
        rule.setContent { AllThisIosApp(store, Screen.Documents(id)) }
        ficha("doc-referencia").onNodeWithTag("doc-referencia").performTextInput("12345678Z")
        ficha("mover-boveda").onNodeWithTag("mover-boveda").performClick()
        rule.waitForIdle()
        // Antes se movía al momento; ahora pregunta, como Android.
        assertEquals(1, store.data.value.docs.size)
        assertTrue(store.data.value.vault.isEmpty())
        rule.onNodeWithText("Se guardan también los cambios", substring = true).assertExists()
        rule.onNodeWithTag("confirmar-mover-boveda").performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.docs.isEmpty())
        val item = store.data.value.vault.single()
        var err: String? = "sin respuesta"
        Vault.unlock(store) { err = it }
        assertNull(err)
        // La referencia escrita y sin guardar va cifrada con él.
        assertEquals("12345678Z", Vault.meta(item)!!.reference)
    }

    // ───────────── 11. Salir con cambios sin guardar ─────────────

    @Test fun salirConCambiosSinGuardarPregunta() {
        val store = Store()
        val id = pdf(store, "Garantía horno")
        rule.setContent { AllThisIosApp(store, Screen.Documents()) }
        rule.onAllNodesWithTag("documento").onFirst().performClick()
        ficha("doc-nota").onNodeWithTag("doc-nota").performTextInput("Caja en el trastero")
        rule.onNodeWithContentDescription("Volver").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("¿Salir sin guardar?").assertExists()
        rule.onNodeWithTag("salir-guardando").performClick()
        rule.waitForIdle()
        assertEquals("Caja en el trastero", store.data.value.docs.single { it.id == id }.note)
        rule.onNodeWithTag("doc-archivos").assertExists()
        // Sin cambios se sale sin preguntar.
        rule.onAllNodesWithTag("documento").onFirst().performClick()
        rule.onNodeWithContentDescription("Volver").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("¿Salir sin guardar?").assertDoesNotExist()
        rule.onNodeWithTag("doc-archivos").assertExists()
    }

    /** Deslizar desde el borde izquierdo (el gesto de volver de iPhone). */
    private fun deslizarDesdeElBorde() {
        Thread.sleep(450) // el gesto ignora un segundo «volver» en menos de 400 ms
        rule.onRoot().performTouchInput { swipe(Offset(4f, centerY), Offset(width * 0.85f, centerY), 300) }
        rule.waitForIdle()
    }

    @Test fun deslizarConCambiosSinGuardarTambienPregunta() {
        val store = Store()
        val id = pdf(store, "Garantía horno")
        rule.setContent { AllThisIosApp(store, Screen.Documents()) }
        rule.onAllNodesWithTag("documento").onFirst().performClick()
        ficha("doc-nota").onNodeWithTag("doc-nota").performTextInput("Caja en el trastero")
        // Antes el gesto cerraba la ficha y Documentos entero sin preguntar, y la nota se perdía.
        deslizarDesdeElBorde()
        rule.onNodeWithText("¿Salir sin guardar?").assertExists()
        rule.onNodeWithTag("salir-sin-guardar").performClick()
        rule.waitForIdle()
        assertEquals("", store.data.value.docs.single { it.id == id }.note)
        // Vuelve a la lista de Documentos, como la flecha.
        rule.onNodeWithTag("doc-archivos").assertExists()
        // Sin cambios, el gesto vuelve a la lista sin preguntar; desde la lista, sale de Documentos.
        rule.onAllNodesWithTag("documento").onFirst().performClick()
        deslizarDesdeElBorde()
        rule.onNodeWithText("¿Salir sin guardar?").assertDoesNotExist()
        rule.onNodeWithTag("doc-archivos").assertExists()
        deslizarDesdeElBorde()
        rule.onNodeWithTag("doc-archivos").assertDoesNotExist()
        rule.onNodeWithContentDescription("Nota rápida").assertExists()
    }

    @Test fun deslizarEnUnaFichaAbiertaDirectamentePuedeGuardar() {
        val store = Store()
        val id = pdf(store, "Seguro coche")
        // Abierta desde el buscador o un enlace: volver sale de Documentos.
        rule.setContent { AllThisIosApp(store, Screen.Documents(id)) }
        ficha("doc-nota").onNodeWithTag("doc-nota").performTextInput("Vence en marzo")
        deslizarDesdeElBorde()
        rule.onNodeWithTag("salir-guardando").performClick()
        rule.waitForIdle()
        assertEquals("Vence en marzo", store.data.value.docs.single { it.id == id }.note)
        rule.onNodeWithContentDescription("Nota rápida").assertExists()
    }

    // ───────────── 12. Títulos muy largos ─────────────

    @Test fun tituloLargoRecortadoEnLaBarra() {
        assertEquals("Contrato", LongText.bar("  Contrato "))
        val long = "Contrato de arrendamiento de la vivienda habitual con anexos y condiciones particulares de 2026"
        val bar = LongText.bar(long)
        assertTrue(bar.length <= 41 && bar.endsWith("…"), bar)
        assertTrue(long.startsWith(bar.dropLast(1)))
        val store = Store()
        val id = pdf(store, long)
        rule.setContent { AllThisIosApp(store, Screen.Documents(id)) }
        rule.onNodeWithText(bar).assertExists()
        // El campo «Nombre» no admite más de 200 caracteres.
        rule.onNodeWithTag("doc-nombre").performTextInput("x".repeat(300))
        ficha("guardar-documento").onNodeWithTag("guardar-documento").performClick()
        rule.waitForIdle()
        assertEquals(LongText.MAX_TITLE, store.data.value.docs.single().title.length)
    }

    // ───────────── 13. Dictado en la bandeja ─────────────

    @Test fun cadaDictadoEsUnAsuntoNuevo() {
        assertEquals("comprar pan\nhola mundo", InboxDraft.appendDictation("comprar pan  ", " hola mundo"))
        assertEquals("hola", InboxDraft.appendDictation("", "hola"))
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Records("mind.inbox")) }
        rule.onNodeWithTag("bandeja-texto").performTextInput("comprar pan")
        rule.onNodeWithTag("bandeja-dictar").performClick()
        rule.onNodeWithText("Parar dictado").performClick()
        rule.waitForIdle()
        // Antes: «comprar pan hola mundo», un solo asunto.
        rule.onNodeWithTag("bandeja-cuantos").assertTextContains("Se guardarán 2 asuntos")
        rule.onNodeWithTag("bandeja-apuntar").performClick()
        rule.waitForIdle()
        assertEquals(setOf("comprar pan", "hola mundo"), store.data.value.records.filter { it.kind == "inbox" }.map { it.title }.toSet())
    }

    // ───────────── 14. Asistente: enlaces a Documentos y casillas con nombre ─────────────

    @Test fun asistenteGuardaEnlacesEnDocumentos() {
        val store = Store()
        val saved = store.saveOrganized(listOf(
            Organized(CaptureType.TASK, "Llamar al taller", null, null, null, "Llamar al taller"),
            Organized(CaptureType.LINK, "Receta", null, null, "https://ejemplo.es/receta", "Receta https://ejemplo.es/receta"),
            Organized(CaptureType.LINK, "Otra vez", null, null, "https://ejemplo.es/receta", "Otra vez https://ejemplo.es/receta"),
        ))
        assertEquals(3, saved.total)
        assertEquals("Guardado: 3. Los 2 enlaces están en Documentos › Enlaces.", saved.message())
        val d = store.data.value
        assertEquals(1, d.docs.size, "la misma dirección no se repite")
        assertEquals(listOf("Receta", "Enlaces"), listOf(d.docs.single().title, d.docs.single().category))
        assertTrue(d.notes.isEmpty())
        assertEquals("Guardado: 1 en Tareas y Notas.", store.saveOrganized(listOf(Organized(CaptureType.NOTE, "Idea", null, null, null, "Idea"))).message())
    }

    @Test fun asistenteCasillasConNombreYBotonConCuantos() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Assistant) }
        rule.onNodeWithTag("texto-organizar").performTextInput("Comprar pilas\nIdea para el viaje")
        rule.onNodeWithTag("organizar").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Guardar «Comprar pilas»").assertExists()
        rule.onNodeWithTag("guardar-organizado").assertTextContains("Guardar 2 asuntos")
        rule.onNodeWithTag("marcar-0").performClick()
        rule.onNodeWithTag("marcar-1").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("guardar-organizado").assertTextContains("Guardar 0 asuntos").assertIsNotEnabled()
        rule.onNodeWithTag("marcar-1").performClick()
        rule.onNodeWithTag("guardar-organizado").assertTextContains("Guardar 1 asunto").assertIsEnabled().performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.tasks.isEmpty())
        assertEquals(listOf("Idea para el viaje"), store.data.value.notes.map { it.title })
    }

    // ───────────── 15. «Preguntar»: abrir el dato y volver ─────────────

    @Test fun preguntarAbreElDatoYAlVolverSigueLaPregunta() {
        val store = Store()
        store.saveNote(null, "Seguro del coche", "Póliza 1234, vence en marzo")
        rule.setContent { AllThisIosApp(store, Screen.Assistant) }
        rule.onNodeWithText("Preguntar").performClick()
        rule.onNodeWithTag("pregunta").performTextInput("póliza")
        rule.waitForIdle()
        rule.onAllNodesWithTag("fuente-asistente").onFirst().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("nota-titulo").assertTextContains("Seguro del coche")
        rule.onNodeWithContentDescription("Volver").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("pregunta").assertTextContains("póliza")
        rule.onAllNodesWithTag("fuente-asistente").onFirst().assertExists()
        assertNull(AssistantMemory.resume)
    }
}
