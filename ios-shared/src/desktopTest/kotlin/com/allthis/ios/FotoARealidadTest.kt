package com.allthis.ios

import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.assertCountEquals
import com.allthis.ios.data.Device
import com.allthis.ios.data.LocalFiles
import com.allthis.ios.data.Movement
import com.allthis.ios.data.Ocr
import com.allthis.ios.data.PhotoActionKind
import com.allthis.ios.data.PhotoActions
import com.allthis.ios.data.Store
import com.allthis.ios.data.applyPhotoActions
import com.allthis.ios.data.undoPhotoBatch
import com.allthis.ios.data.savePhotoAction
import kotlinx.datetime.LocalDateTime
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** «Foto a realidad» (orden 7 de Codex): los cinco casos con datos ficticios, cancelar, permisos, fallos, reintento y deshacer. */
class FotoARealidadTest {
    @get:Rule val rule = createComposeRule()
    private val now = LocalDateTime(2026, 12, 18, 9, 0)

    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-foto").toFile().path)
        Device.deleted.clear(); Ocr.calls.clear()
    }
    @After fun despues() { Device.photo = null; Ocr.answer = null }

    private val cuadrante = """
        CUADRANTE DICIEMBRE 2026
        Nombre 21 22 23 24 25 26 27
        Ana Ejemplo M M T L L N N
        Prueba Persona T T M M L L 07-15
    """.trimIndent()

    // ── 1. Cuadrante: elegir la fila, turnos por día, libres fuera, hora solo si viene ──
    @Test fun cuadrantePreguntaLaFilaYLuegoPoneLosTurnos() {
        val d = Store().data.value
        val r = PhotoActions.read(cuadrante, now, d)
        assertEquals("Cuadrante de turnos", r.looksLike)
        assertTrue(r.actions.isEmpty(), "sin elegir fila no se propone nada")
        assertEquals(2, r.rows.size)
        val mine = PhotoActions.read(cuadrante, now, d, r.rows[1])
        assertEquals(listOf("2026-12-21", "2026-12-22", "2026-12-23", "2026-12-24", "2026-12-27"), mine.actions.map { it.date })
        assertEquals("Turno de tarde", mine.actions.first().title)
        assertNull(mine.actions.first().time, "la hora de T no se inventa")
        assertEquals("07:00", mine.actions.last().time)
        assertTrue(mine.actions.all { it.kind == PhotoActionKind.SHIFT })
    }

    @Test fun cuadranteConMiNombreUsaEsaFila() {
        val s = Store(); s.update { it.copy(userName = "Prueba Persona") }
        val r = PhotoActions.read(cuadrante, now, s.data.value)
        assertEquals(5, r.actions.size)
        assertTrue(r.note.contains("fila con tu nombre"))
    }

    @Test fun cuadranteSinDiasNoInventaFechas() {
        val r = PhotoActions.read("Ana M M T L N\nLuis T T M M L", now, Store().data.value, "Ana M M T L N")
        assertTrue(r.actions.isEmpty())
        assertTrue(r.note.contains("sin inventarlas"))
    }

    // ── 2. Reserva de viaje ──
    @Test fun reservaDeViajeConFechaYLocalizador() {
        val r = PhotoActions.read("Renfe · Billete de tren\nLocalizador: ABC123\nSalida 23/12/2026 a las 08:15\nVitoria - Madrid", now, Store().data.value)
        assertEquals("Reserva de viaje", r.looksLike)
        val e = r.actions.single()
        assertEquals(PhotoActionKind.EVENT, e.kind)
        assertEquals("2026-12-23", e.date)
        assertEquals("08:15", e.time)
        assertTrue(e.note.contains("ABC123"))
        // Sin fecha: no hay cita inventada.
        assertTrue(PhotoActions.read("Vueling\nReserva confirmada", now, Store().data.value).actions.isEmpty())
    }

    // ── 3. Factura de taller y 4. tique ──
    @Test fun facturaDeTallerConKilometros() {
        val r = PhotoActions.read("TALLER EJEMPLO S.L.\n15/12/2026\nCambio de aceite 45,00\nMano de obra 30,00\n120.350 km\nTOTAL 75,00", now, Store().data.value)
        assertEquals("Factura de taller", r.looksLike)
        val g = r.actions.single()
        assertEquals(PhotoActionKind.EXPENSE, g.kind)
        assertEquals(7500L, g.cents)
        assertEquals("Transporte", g.category)
        assertTrue(g.note.contains("120350"))
    }

    @Test fun tiqueYGastoRepetidoDeApplePay() {
        val s = Store()
        s.update { it.copy(movements = it.movements + Movement("ap1", 210, false, "Comida", "Súper", "2026-12-17", 1, source = "applepay:x")) }
        val r = PhotoActions.read("SUPER EJEMPLO\n17/12/2026\nLECHE 1,20\nPAN 0,90\nTOTAL 2,10", now, s.data.value)
        assertEquals("Tique de compra", r.looksLike)
        val g = r.actions.single()
        assertEquals(210L, g.cents)
        assertNotNull(g.duplicate)
        assertTrue(g.duplicate!!.contains("Apple Pay"))
        assertTrue(!g.checked, "lo repetido no se marca")
        // Con Finanzas protegida no se enseña el importe que ya había.
        val red = PhotoActions.redact(r.actions, setOf("finance.main")).single()
        assertTrue(!red.duplicate!!.contains("2,10"))
    }

    // ── 5. Captura de un chat ──
    @Test fun chatConCitasYCompras() {
        val r = PhotoActions.read("Mamá: el dentista es el 22/12 a las 17:30\nYo: vale\nMamá: comprar leche, pan y huevos\nMamá: llamar al seguro el 20/12", now, Store().data.value)
        val kinds = r.actions.groupBy { it.kind }
        assertEquals(listOf("Leche", "Pan", "Huevos"), kinds[PhotoActionKind.SHOPPING]!!.map { it.title })
        val tasks = kinds[PhotoActionKind.TASK]!!
        assertEquals(setOf("2026-12-22", "2026-12-20"), tasks.map { it.date }.toSet())
        assertEquals("17:30", tasks.first { it.date == "2026-12-22" }.time)
    }

    // ── Guardar: solo lo marcado; fallo parcial; reintento sin duplicar; deshacer sin tocar lo editado ni lo anterior ──
    @Test fun guardarFalloParcialReintentoYDeshacer() {
        val s = Store()
        s.addShopping("Ejemplo anterior", "")
        val previo = s.data.value.shopping.single().id
        val r = PhotoActions.read("comprar leche, pan\nllamar al seguro el 20/12", now, s.data.value)
        val acts = r.actions
        assertEquals(3, acts.size)
        assertTrue(s.data.value.tasks.isEmpty(), "nada se guarda antes de confirmar")
        // La tarea falla al escribir; las compras se guardan.
        val first = s.applyPhotoActions(acts) { a -> if (a.kind == PhotoActionKind.TASK) error("disco lleno") else s.savePhotoAction(a) }
        assertEquals(2, first.done.size)
        assertEquals(setOf(acts.first { it.kind == PhotoActionKind.TASK }.id), first.failed.keys)
        assertEquals(3, s.data.value.shopping.size)
        // Reintento: solo la que faltaba, sin duplicar las compras.
        val second = s.applyPhotoActions(acts, first.done)
        assertTrue(second.failed.isEmpty())
        assertEquals(3, s.data.value.shopping.size)
        assertEquals(1, s.data.value.tasks.size)
        // Se edita una compra después; deshacer la primera tanda deja esa y la de antes.
        val leche = s.data.value.shopping.first { it.title == "Leche" }.id
        s.update { d -> d.copy(shopping = d.shopping.map { if (it.id == leche) it.copy(quantity = "2") else it }) }
        val (removed, kept) = s.undoPhotoBatch(first.batch)
        assertEquals(1, removed)
        assertEquals(1, kept)
        assertEquals(setOf(previo, leche), s.data.value.shopping.map { it.id }.toSet())
        assertEquals(1, s.data.value.tasks.size, "la otra tanda no se toca")
    }

    /** Sin espacio al guardar: se dice, lo apuntado no parece editable y «Volver a guardar» lo escribe sin duplicar. */
    @Test fun falloDeDiscoSeRecuperaSinDuplicar() {
        val s = Store()
        Device.photo = "tmp/chat.jpg"
        Ocr.answer = { "comprar leche, pan" }
        rule.setContent { AllThisIosApp(s, Screen.PhotoActions()) }
        rule.onNodeWithTag("foto-galeria").performClick()
        rule.waitForIdle()
        fun lista(tag: String) = rule.onNodeWithTag("foto-lista").performScrollToNode(hasTestTag(tag))
        try {
            LocalFiles.failWrites = true
            lista("foto-organizar"); rule.onNodeWithTag("foto-organizar").performClick(); rule.waitForIdle()
            assertEquals(2, s.data.value.shopping.size)
            assertTrue(Store().data.value.shopping.isEmpty(), "en el disco aún no hay nada")
            lista("foto-resultado"); rule.onNodeWithTag("foto-resultado").assertTextContains("no se ha podido guardar", substring = true)
            assertEquals(0, rule.onAllNodes(androidx.compose.ui.test.hasSetTextAction()).fetchSemanticsNodes().size, "lo guardado no se edita aquí")
            // Sigue fallando: no se repite nada.
            lista("foto-organizar"); rule.onNodeWithTag("foto-organizar").assertTextContains("Volver a guardar").performClick(); rule.waitForIdle()
            assertEquals(2, s.data.value.shopping.size)
        } finally { LocalFiles.failWrites = false }
        lista("foto-organizar"); rule.onNodeWithTag("foto-organizar").performClick(); rule.waitForIdle()
        lista("foto-resultado"); rule.onNodeWithTag("foto-resultado").assertTextContains("ya está guardado", substring = true)
        assertEquals(listOf("Leche", "Pan"), Store().data.value.shopping.map { it.title }.sorted(), "en el disco, una vez cada uno")
        // Y se puede deshacer lo que se apuntó cuando falló el disco.
        lista("foto-deshacer"); rule.onNodeWithTag("foto-deshacer").performClick(); rule.waitForIdle()
        assertTrue(Store().data.value.shopping.isEmpty())
    }

    /** Deshacer la tanda de una foto anterior no toca las marcas de la que se ve (las dos llaman a0, a1… a sus acciones). */
    @Test fun deshacerOtraFotoNoMezclaLasAcciones() {
        val s = Store()
        Device.photo = "tmp/a.jpg"; Ocr.answer = { "comprar leche, pan" }
        rule.setContent { AllThisIosApp(s, Screen.PhotoActions()) }
        fun lista(tag: String) { rule.onNodeWithTag("foto-lista").performScrollToNode(hasTestTag(tag)) }
        fun toca(tag: String) { lista(tag); rule.onNodeWithTag(tag).performClick(); rule.waitForIdle() }
        toca("foto-galeria"); toca("foto-organizar")
        Device.photo = "tmp/b.jpg"; Ocr.answer = { "comprar huevos, arroz" }
        toca("foto-galeria"); toca("foto-organizar")
        assertEquals(4, s.data.value.shopping.size)
        toca("foto-deshacer") // la segunda
        Device.photo = "tmp/c.jpg"; Ocr.answer = { "comprar sal, aceite" }
        toca("foto-galeria"); toca("foto-organizar")
        toca("foto-deshacer") // la tercera: vuelve a poderse organizar
        lista("foto-organizar"); rule.onNodeWithTag("foto-organizar").assertTextContains("Organizar todo (2)").performClick(); rule.waitForIdle()
        toca("foto-deshacer"); toca("foto-organizar") // otra vez la tercera guardada
        Device.photo = "tmp/d.jpg"; Ocr.answer = { "comprar café, té" }
        toca("foto-galeria"); toca("foto-organizar"); toca("foto-deshacer"); toca("foto-organizar")
        // Se ven «café, té» guardados. Deshacer dos veces quita la suya y, luego, la tercera foto; la marca de la vista no cambia la 2.ª vez.
        toca("foto-deshacer"); lista("foto-organizar"); rule.onNodeWithTag("foto-organizar").assertTextContains("Organizar todo (2)")
        assertEquals(setOf("Leche", "Pan", "Sal", "Aceite"), s.data.value.shopping.map { it.title }.toSet())
        rule.onNodeWithTag("foto-organizar").performClick(); rule.waitForIdle()
        assertEquals(6, s.data.value.shopping.size)
        assertEquals(6, Store().data.value.shopping.size)
    }

    /** Guardar la foto A, guardar la B en la misma pantalla y deshacer las dos: la B no vuelve a ofrecerse al deshacer la A. */
    @Test fun deshacerLaPrimeraNoReabreLaSegunda() {
        val s = Store()
        Device.photo = "tmp/a.jpg"; Ocr.answer = { "comprar leche, pan" }
        rule.setContent { AllThisIosApp(s, Screen.PhotoActions()) }
        fun toca(tag: String) { rule.onNodeWithTag("foto-lista").performScrollToNode(hasTestTag(tag)); rule.onNodeWithTag(tag).performClick(); rule.waitForIdle() }
        toca("foto-galeria"); toca("foto-organizar")
        // La B es un repetido de lo ya apuntado salvo «té»: se guarda solo lo marcado.
        Device.photo = "tmp/b.jpg"; Ocr.answer = { "comprar café, té" }
        toca("foto-galeria")
        toca("foto-deshacer") // quita la A, con la B aún sin guardar
        assertTrue(s.data.value.shopping.isEmpty())
        rule.onNodeWithTag("foto-lista").performScrollToNode(hasTestTag("foto-organizar"))
        rule.onNodeWithTag("foto-organizar").assertTextContains("Organizar todo (2)").performClick(); rule.waitForIdle()
        assertEquals(setOf("Café", "Té"), s.data.value.shopping.map { it.title }.toSet())
    }

    @Test fun loQueFaltaNoSeGuarda() {
        val s = Store()
        val r = PhotoActions.read("SUPER EJEMPLO\n17/12/2026\nTOTAL 2,10", now, s.data.value)
        val sinImporte = r.actions.map { it.copy(cents = null) }
        val res = s.applyPhotoActions(sinImporte)
        assertEquals("Falta el importe.", res.failed.values.single())
        assertTrue(s.data.value.movements.isEmpty())
    }

    // ── Pantalla: galería, cancelar, permiso denegado y la foto temporal se borra ──
    @Test fun pantallaGaleriaPropoponeYOrganiza() {
        val s = Store()
        Device.photo = "tmp/chat.jpg"
        Ocr.answer = { "comprar leche, pan" }
        rule.setContent { AllThisIosApp(s, Screen.PhotoActions()) }
        rule.onNodeWithTag("foto-galeria").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("foto-cuantas").assertTextContains("He encontrado 2 acciones")
        assertTrue(s.data.value.shopping.isEmpty())
        assertTrue("tmp/chat.jpg" in Device.deleted)
        rule.onNodeWithTag("foto-organizar").assertTextContains("Organizar todo (2)")
        rule.onNodeWithTag("foto-organizar").performClick()
        rule.waitForIdle()
        assertEquals(2, s.data.value.shopping.size)
        // Fallo inestable visto el 18 y el 19-dic (no se encontraba «foto-resultado»), sin causa confirmada: si vuelve, se enseña qué había en pantalla.
        try {
            rule.onNodeWithTag("foto-lista").performScrollToNode(hasTestTag("foto-resultado"))
        } catch (e: AssertionError) {
            throw AssertionError("compras=${s.data.value.shopping.size}\n" + rule.onRoot(useUnmergedTree = true).printToString(40), e)
        }
        rule.onNodeWithTag("foto-resultado").assertTextContains("Hecho", substring = true)
        rule.onNodeWithTag("foto-lista").performScrollToNode(hasTestTag("foto-deshacer"))
        rule.onNodeWithTag("foto-deshacer").performClick()
        rule.waitForIdle()
        assertTrue(s.data.value.shopping.isEmpty())
    }

    @Test fun pantallaCancelarOPermisoDenegadoNoHaceNada() {
        val s = Store()
        Device.photo = null // cancelar el selector
        rule.setContent { AllThisIosApp(s, Screen.PhotoActions()) }
        rule.onNodeWithTag("foto-galeria").performClick()
        rule.waitForIdle()
        rule.onAllNodesWithTag("foto-accion").assertCountEquals(0)
        assertTrue(Ocr.calls.isEmpty(), "sin foto no se lee nada")
    }

    @Test fun pantallaSinTextoLoDice() {
        Device.photo = "tmp/negra.jpg"
        Ocr.answer = { "" }
        rule.setContent { AllThisIosApp(Store(), Screen.PhotoActions()) }
        rule.onNodeWithTag("foto-galeria").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("foto-mensaje").assertExists()
        rule.onAllNodesWithTag("foto-accion").assertCountEquals(0)
    }

    @Test fun imagenCompartidaSeLeeYNoGuardaNada() {
        val s = Store()
        Ocr.answer = { "Renfe · Billete de tren\nSalida 23/12/2026 a las 08:15" }
        rule.setContent { AllThisIosApp(s, Screen.PhotoActions("Recibido/billete.jpg")) }
        rule.waitForIdle()
        rule.onNodeWithTag("foto-parece").assertTextContains("Reserva de viaje", substring = true)
        assertTrue(s.data.value.events.isEmpty())
    }

    /** Lo que cuesta proponer (sin el OCR, que solo se mide en el iPhone): un texto de 200 líneas. */
    @Test fun proponerEsRapido() {
        val big = (1..200).joinToString("\n") { "Mensaje $it: llamar al seguro el ${it % 28 + 1}/12" }
        val t0 = System.nanoTime()
        val r = PhotoActions.read(big, now, Store().data.value)
        val ms = (System.nanoTime() - t0) / 1_000_000
        println("FOTO-TIEMPO ${r.actions.size} acciones en $ms ms")
        assertTrue(ms < 2000, "tarda $ms ms")
    }

    @Test fun entradaDesdeElMasCentral() {
        rule.setContent { AllThisIosApp(Store(), Screen.Home) }
        rule.onNodeWithTag("barra-anadir").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("rapido-foto").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("foto-galeria").assertExists()
    }
}
