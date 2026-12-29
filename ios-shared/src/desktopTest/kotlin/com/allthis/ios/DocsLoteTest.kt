package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.Device
import com.allthis.ios.data.DocItem
import com.allthis.ios.data.DocLots
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.Format
import com.allthis.ios.data.LocalFiles
import com.allthis.ios.data.LotEnd
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.OcrState
import com.allthis.ios.data.Rec
import com.allthis.ios.data.Relations
import com.allthis.ios.data.link
import com.allthis.ios.data.setDocInbox
import com.allthis.ios.data.DataSearch
import com.allthis.ios.data.FileKind
import com.allthis.ios.data.ShakeBridge
import com.allthis.ios.data.Store
import com.allthis.ios.data.TaskItem
import com.allthis.ios.data.UndoCenter
import com.allthis.ios.data.categorizeDocs
import com.allthis.ios.data.completeTasks
import com.allthis.ios.data.deleteDoc
import com.allthis.ios.data.favoriteDocs
import com.allthis.ios.data.organizeDocs
import com.allthis.ios.data.saveDoc
import com.allthis.ios.data.setDocOcr
import com.allthis.ios.data.setNodeLocked
import com.allthis.ios.data.toggleDocFav
import com.allthis.ios.data.undo
import com.allthis.ios.data.undoLast
import com.allthis.ios.ui.IosThemes
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.plus
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Elegir varios documentos y enlaces (25-dic, 3.ª entrega del bloque). La hoja de compartir de iOS y VoiceOver solo se comprueban en un iPhone. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class DocsLoteTest {
    private val hoy = Format.today()
    private val out = File("build/capturas-editor").apply { mkdirs() }

    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-docslote").toFile().path)
        UndoCenter.reset(); NodeLock.lockAll(); LocalFiles.failWrites = false; Biometrics.available = "Face ID"; Biometrics.succeed = true
        Device.shared = null; Device.sharedMany = emptyList(); BackupFiles.sharedText = null
    }
    @After fun luego() { LocalFiles.failWrites = false; NodeLock.lockAll(); UndoCenter.reset(); Biometrics.succeed = true }

    private fun doc(id: String, at: Long, cat: String = "Otros", fav: Boolean = false, inbox: Boolean = false) =
        DocItem(id, "Papel $id", "$id.pdf", "Documentos/$id.pdf", "application/pdf", 1200, id, category = cat, favorite = fav, inInbox = inbox, ocrState = OcrState.EMPTY, createdAt = at, updatedAt = at)
    private fun enlace(id: String, at: Long) = DocItem(id, "Web $id", "", "", url = "https://ejemplo.es/$id", category = "Enlaces", ocrState = OcrState.EMPTY, createdAt = at, updatedAt = at)
    private fun store(vararg d: DocItem = arrayOf(doc("a", 50), doc("b", 40, "Casa", inbox = true), doc("c", 30, fav = true, inbox = true), enlace("l", 20), enlace("m", 10))) =
        Store().apply { update { it.copy(docs = d.toList(), animationsOn = false, hapticsOn = false) } }
    private fun archivos(vararg id: String) = id.forEach { assertTrue(Device.writeBytes("Documentos/$it.pdf", byteArrayOf(1, 2, 3))) }
    private fun Store.d(id: String) = data.value.docs.first { it.id == id }
    private val aviso get() = UndoCenter.notice.value?.text
    private fun Store.deshace() = undo(assertNotNull(UndoCenter.last))

    // ───────────── Datos ─────────────

    @Test fun categoriaEnUnaEscrituraYVuelta() {
        val s = store(); val antes = s.data.value.docs
        val r = s.categorizeDocs(setOf("a", "b", "l", "no-existe"), "Casa")
        assertEquals(LotEnd.DONE, r.end); assertEquals("2 documentos pasan a «Casa». 1 ya estaba.", aviso); assertEquals(r.text, aviso)
        assertEquals(listOf("Casa", "Casa", "Otros", "Casa", "Enlaces"), s.data.value.docs.map { it.category })
        // Como al guardarlo de uno en uno, cuenta como modificado; el que ya estaba no se toca.
        assertTrue(s.d("a").updatedAt > 50); assertEquals(antes[1], s.d("b"))
        // Está en el archivo, no solo en la memoria.
        assertEquals(s.data.value.docs, Store().data.value.docs)
        assertTrue(s.deshace()); assertEquals(antes, s.data.value.docs); assertEquals("2 documentos como estaban.", aviso); assertEquals(antes, Store().data.value.docs)
        assertNull(UndoCenter.last); assertFalse(s.undoLast(emptySet())); assertEquals(antes, s.data.value.docs)
    }

    @Test fun favoritosYListo() {
        val s = store(); val antes = s.data.value.docs
        s.favoriteDocs(setOf("a", "c", "l"), true); assertEquals("2 documentos añadidos a favoritos. 1 ya lo estaba.", aviso); assertEquals(listOf("a", "c", "l"), s.data.value.docs.filter { it.favorite }.map { it.id })
        // Marcar favorito no cuenta como modificarlo, igual que con la estrella.
        assertEquals(antes.map { it.updatedAt }, s.data.value.docs.map { it.updatedAt }); assertTrue(s.deshace()); assertEquals(antes, s.data.value.docs)
        s.favoriteDocs(setOf("c"), false); assertEquals("1 documento quitado de favoritos", aviso); assertFalse(s.d("c").favorite); s.deshace(); assertEquals("1 documento como estaba.", aviso); assertTrue(s.d("c").favorite)
        s.organizeDocs(setOf("a", "b", "c")); assertEquals("2 documentos organizados. 1 ya lo estaba.", aviso); assertTrue(s.data.value.docs.none { it.inInbox }); assertTrue(s.d("c").favorite); assertEquals(antes[0], s.d("a")); s.deshace(); assertEquals(antes, s.data.value.docs)
    }

    @Test fun sinNadaQueCambiarNoEscribe() {
        val s = store(); val antes = s.data.value
        assertEquals("Ya estaban en «Enlaces».", s.categorizeDocs(setOf("l", "m"), "Enlaces").text); assertEquals("Ya estaba en «Casa».", s.categorizeDocs(setOf("b"), "Casa").text)
        for (r in listOf(s.categorizeDocs(emptySet(), "Casa"), s.categorizeDocs(setOf("x"), "Casa"), s.categorizeDocs(setOf("a"), "Inventada"), s.favoriteDocs(setOf("c"), true), s.organizeDocs(setOf("a")))) assertEquals(LotEnd.NOTHING, r.end)
        assertTrue(antes === s.data.value); assertNull(UndoCenter.last); assertNull(aviso)
    }

    @Test fun elTextoLeidoDespuesNiImpideNiSePierde() {
        val s = store(); s.categorizeDocs(setOf("a", "b", "c"), "Salud")
        s.setDocOcr("a", "Texto recién leído", OcrState.DONE); s.toggleDocFav("a")
        assertTrue(s.deshace()); assertEquals("3 documentos como estaban.", aviso)
        val a = s.d("a"); assertEquals("Otros", a.category); assertEquals("Texto recién leído", a.ocr); assertEquals(OcrState.DONE, a.ocrState); assertTrue(a.favorite); assertEquals(50, a.updatedAt)
    }

    @Test fun loCambiadoDespuesNoSePisa() {
        val s = store(); s.categorizeDocs(setOf("a", "b", "c", "l"), "Salud")
        s.saveDoc(s.d("a").copy(category = "Banco")); s.saveDoc(s.d("b").copy(note = "Mirar")); val sello = s.d("b").updatedAt; assertTrue(s.deleteDoc("l"))
        assertTrue(s.deshace()); assertEquals("2 documentos como estaban. 1 ha cambiado después y se queda como está. 1 ya no está.", aviso)
        assertEquals("Banco", s.d("a").category); assertEquals("Casa", s.d("b").category); assertEquals("Mirar", s.d("b").note); assertEquals(sello, s.d("b").updatedAt); assertEquals("Otros", s.d("c").category); assertEquals(4, s.data.value.docs.size)
        // Si no queda ninguno por deshacer, se dice y no se escribe.
        s.favoriteDocs(setOf("a", "b"), true); s.update { d -> d.copy(docs = d.docs.map { it.copy(favorite = false) }) }; val antes = s.data.value; LocalFiles.failWrites = true; assertFalse(s.deshace()); LocalFiles.failWrites = false; assertEquals(antes, s.data.value); assertEquals("2 han cambiado después y se quedan como están.", aviso)
    }

    @Test fun laBarraSeRetiraSiYaNoQuedaNada() {
        val s = store(); fun queda() = UndoCenter.last != null && UndoCenter.notice.value?.undo != null
        s.favoriteDocs(setOf("a", "b"), true); s.toggleDocFav("a"); assertTrue(queda()); s.toggleDocFav("b"); assertFalse(queda())
        s.organizeDocs(setOf("b")); s.setDocInbox("b", true); assertFalse(queda()); s.categorizeDocs(setOf("a"), "Salud"); s.saveDoc(s.d("a").copy(note = "x")); assertTrue(queda()); s.saveDoc(s.d("a").copy(category = "Banco")); assertFalse(queda())
        s.categorizeDocs(setOf("l", "m"), "Salud"); s.deleteDoc("l"); assertTrue(queda()); LocalFiles.failWrites = true; assertFalse(s.deleteDoc("m")); assertTrue(queda()); LocalFiles.failWrites = false; s.deleteDoc("m"); assertFalse(queda())
    }

    @Test fun deshacerSoloDevuelveLoQueCambioElLote() {
        // Lo que el lote no tocó se queda como se haya puesto después.
        val s = store(); s.categorizeDocs(setOf("b"), "Salud"); s.setDocInbox("b", false); assertTrue(s.deshace()); assertEquals("Casa", s.d("b").category); assertFalse(s.d("b").inInbox)
        s.favoriteDocs(setOf("a"), true); s.saveDoc(s.d("a").copy(category = "Banco")); assertTrue(s.deshace()); assertFalse(s.d("a").favorite); assertEquals("Banco", s.d("a").category)
    }

    @Test fun sinPoderGuardarNoCambiaNada() {
        val s = store(); val antes = s.data.value.docs
        LocalFiles.failWrites = true; assertEquals(LotEnd.NOT_SAVED, s.categorizeDocs(setOf("a", "b"), "Salud").end); assertEquals(antes, s.data.value.docs); assertNull(UndoCenter.last)
        LocalFiles.failWrites = false; s.categorizeDocs(setOf("a", "b"), "Salud"); val medio = s.data.value.docs
        LocalFiles.failWrites = true; assertFalse(s.deshace()); assertEquals(medio, s.data.value.docs); assertNotNull(UndoCenter.last)
        LocalFiles.failWrites = false; assertTrue(s.deshace()); assertEquals(antes, s.data.value.docs)
    }

    @Test fun conLaSeccionCerradaAgitarNoToca() {
        val s = store(); s.categorizeDocs(setOf("a"), "Salud"); assertFalse(s.undoLast(setOf("files.documents"))); assertEquals("Salud", s.d("a").category); assertEquals("Abre la sección para deshacer.", aviso)
        assertTrue(s.undoLast(setOf("agenda.reminders"))); assertEquals("Otros", s.d("a").category)
    }

    @Test fun queSeComparteYQueNo() {
        val l = store().data.value.docs; val (a, b, c) = l; val (e, m) = l.drop(3)
        fun sale(d: List<DocItem>, falta: String = "") = DocLots.share(d) { it != falta }.let { Triple(it.files, it.text, it.left) }
        assertEquals(Triple(listOf(a.path, b.path), "", ""), sale(listOf(a, b))); assertEquals(listOf(a.path), sale(listOf(a, a.copy(id = "z"))).first)
        assertEquals(Triple(emptyList(), "Web l\nhttps://ejemplo.es/l\n\nhttps://ejemplo.es/m", ""), sale(listOf(e, m.copy(title = m.url))))
        assertEquals(Triple(listOf(a.path), "", "1 enlace no va con los archivos: compártelo aparte."), sale(listOf(a, e))); assertEquals("2 enlaces no van con los archivos: compártelos aparte.", sale(l).third)
        assertEquals(Triple(listOf(b.path), "", "1 archivo no está en este iPhone y no se comparte. 1 enlace no va con los archivos: compártelo aparte."), sale(listOf(a, b, e), a.path))
        // Sin el archivo quedan los enlaces, y se dice lo que falta.
        assertEquals(Triple(emptyList(), "Web l\nhttps://ejemplo.es/l", "1 archivo no está en este iPhone y no se comparte."), sale(listOf(a, e), a.path)); assertEquals(Triple(emptyList(), "", "2 archivos no están en este iPhone y no se comparten."), DocLots.share(listOf(c, b)) { false }.let { Triple(it.files, it.text, it.left) })
    }

    // ───────────── Pantalla ─────────────

    private fun en(s: Store, w: Int = 390, alto: Int = 844, letra: Float = 1f, px: Float = 1f, inicio: Screen = Screen.Documents(), prueba: SkikoComposeUiTest.() -> Unit) =
        runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) { setContent { AllThisIosApp(s, inicio) }; waitForIdle(); prueba() }
    private fun SkikoComposeUiTest.hay(tag: String) = onAllNodesWithTag(tag).fetchSemanticsNodes().size
    private fun SkikoComposeUiTest.dice(tag: String) = onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()
    private fun SkikoComposeUiTest.lista(tag: String) { onNodeWithTag("documentos-lista").performScrollToNode(hasTestTag(tag)); waitForIdle() }
    private fun SkikoComposeUiTest.toca(tag: String) { onNodeWithTag(tag).performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.accion(tag: String) { onNodeWithTag(tag).performScrollTo().performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.empieza(vararg id: String) { lista("elegir-empezar"); toca("elegir-empezar"); id.forEach { lista("elegir-doc-$it"); toca("elegir-doc-$it") } }
    private fun SkikoComposeUiTest.pon(texto: String) { onAllNodesWithText(texto).onLast().performScrollTo().performClick(); waitForIdle() }

    @Test fun elegirCambiarYDeshacer() {
        val s = store(); en(s) {
            empieza(); assertEquals("Toca los documentos que quieras", dice("elegir-cuantas")); onNodeWithTag("elegir-categoria").assertIsNotEnabled(); assertEquals(0, hay("doc-archivos") + hay("ir-seguros") + hay("ir-boveda") + hay("documento") + hay("elegir-listo"))
            onNodeWithTag("elegir-doc-a").assertIsOff(); toca("elegir-doc-a"); onNodeWithTag("elegir-doc-a").assertIsOn(); assertEquals("1 elegido", dice("elegir-cuantas")); toca("elegir-doc-l"); assertEquals("2 elegidos", dice("elegir-cuantas"))
            val fila = onNodeWithTag("elegir-doc-a").fetchSemanticsNode(); assertEquals(Role.Checkbox, fila.config.getOrNull(SemanticsProperties.Role)); assertTrue(fila.config[SemanticsProperties.Text].joinToString().contains("Papel a")); assertTrue(fila.size.height >= 48)
            accion("elegir-categoria"); assertEquals(1, onAllNodesWithText("Categoría de 2 documentos").fetchSemanticsNodes().size); onNodeWithTag("elegir-categoria-si").assertIsNotEnabled(); pon("Salud"); assertEquals("Otros", s.d("a").category)
            toca("elegir-categoria-si"); assertEquals("Salud", s.d("a").category); assertEquals("Salud", s.d("l").category); assertEquals(0, hay("elegir-barra") + hay("elegir-categoria-si")); assertEquals(1, hay("barra-deshacer"))
            toca("deshacer"); assertEquals("Otros", s.d("a").category); assertEquals("Enlaces", s.d("l").category)
        }
    }

    @Test fun lasAccionesSiguenALoElegido() {
        val s = store(); en(s) {
            empieza("a"); assertEquals(0, hay("elegir-listo")); assertEquals("A favoritos", dice("elegir-favoritos")); toca("elegir-doc-c"); assertEquals(1, hay("elegir-listo")); assertEquals("A favoritos", dice("elegir-favoritos")); toca("elegir-doc-a"); assertEquals("Quitar de favoritos", dice("elegir-favoritos"))
            // Uno solo: la pregunta lleva su nombre y su categoría ya marcada.
            accion("elegir-categoria"); assertEquals(1, onAllNodesWithText("Categoría de «Papel c»").fetchSemanticsNodes().size); onNodeWithTag("elegir-categoria-si").assertIsNotEnabled(); onAllNodesWithText("Cancelar").onLast().performClick(); waitForIdle()
            accion("elegir-favoritos"); assertFalse(s.d("c").favorite); empieza("b", "c"); accion("elegir-listo"); assertTrue(s.data.value.docs.none { it.inInbox }); toca("deshacer"); assertTrue(s.d("b").inInbox && s.d("c").inInbox)
        }
    }

    @Test fun soloSeTocaLoQueSeVe() {
        val s = store(); en(s) {
            empieza("a"); lista("buscar-documentos"); onNodeWithTag("buscar-documentos").performTextInput("web"); waitForIdle(); assertEquals("Toca los documentos que quieras", dice("elegir-cuantas"))
            // Al borrar lo buscado, lo elegido antes no reaparece marcado.
            onNodeWithTag("buscar-documentos").performTextReplacement(""); waitForIdle(); assertEquals("Toca los documentos que quieras", dice("elegir-cuantas")); lista("buscar-documentos"); onNodeWithTag("buscar-documentos").performTextInput("web"); waitForIdle()
            accion("elegir-todas"); assertEquals("2 elegidos", dice("elegir-cuantas")); assertEquals("Ninguno", dice("elegir-todas")); accion("elegir-todas"); assertEquals("Todos", dice("elegir-todas")); accion("elegir-todas")
            accion("elegir-favoritos"); assertEquals(setOf("c", "l", "m"), s.data.value.docs.filter { it.favorite }.map { it.id }.toSet())
        }
        val z = store(); en(z) {
            empieza("a", "b"); pon("Favoritos"); assertEquals("Toca los documentos que quieras", dice("elegir-cuantas")); accion("elegir-todas"); assertEquals("1 elegido", dice("elegir-cuantas"))
            // Uno elegido que desaparece deja de contar.
            pon("Todos (5)"); lista("elegir-doc-a"); toca("elegir-doc-a"); lista("elegir-doc-b"); toca("elegir-doc-b"); z.deleteDoc("a"); waitForIdle(); assertEquals("1 elegido", dice("elegir-cuantas"))
            accion("elegir-categoria"); assertEquals(1, hay("elegir-categoria-si")); z.deleteDoc("b"); waitForIdle(); assertEquals(0, hay("elegir-categoria-si"))
        }
    }

    @Test fun compartirNoDejaDeElegir() {
        archivos("a", "b"); val s = store(); val antes = s.data.value.docs; en(s) {
            empieza("a", "b"); accion("elegir-compartir"); assertEquals(listOf("Documentos/a.pdf", "Documentos/b.pdf"), Device.sharedMany); assertEquals("2 elegidos", dice("elegir-cuantas")); assertEquals(0, hay("elegir-mensaje"))
            toca("elegir-doc-b"); toca("elegir-doc-l"); accion("elegir-compartir"); assertEquals("Documentos/a.pdf", Device.shared); assertEquals("1 enlace no va con los archivos: compártelo aparte.", dice("elegir-mensaje")); assertNull(BackupFiles.sharedText)
            toca("elegir-doc-a"); assertEquals(0, hay("elegir-mensaje")); accion("elegir-compartir"); assertEquals("Web l\nhttps://ejemplo.es/l", BackupFiles.sharedText)
            Device.shared = null; toca("elegir-doc-l"); toca("elegir-doc-c"); accion("elegir-compartir"); assertNull(Device.shared); assertEquals("1 archivo no está en este iPhone y no se comparte.", dice("elegir-mensaje"))
        }
        assertEquals(antes, s.data.value.docs); assertNull(UndoCenter.last)
    }

    @Test fun sinGuardarSigueElegido() {
        val s = store(); en(s) { empieza("a", "b"); LocalFiles.failWrites = true; accion("elegir-favoritos"); assertEquals("2 elegidos", dice("elegir-cuantas")); assertFalse(s.d("a").favorite); LocalFiles.failWrites = false; accion("elegir-favoritos"); assertTrue(s.d("a").favorite && s.d("b").favorite); assertEquals(0, hay("elegir-barra")) }
    }

    @Test fun laBarraSoloSaleDondeSeHizo() {
        val s = store(); s.update { it.copy(tasks = listOf(TaskItem("t", "Una", createdAt = 1))) }
        en(s, inicio = Screen.Tasks) { s.categorizeDocs(setOf("a", "b"), "Banco"); waitForIdle(); assertEquals(0, hay("barra-deshacer")); s.completeTasks(setOf("t")); waitForIdle(); assertEquals(1, hay("barra-deshacer")) }; s.saveDoc(s.d("a").copy(category = "Otros"))
        en(s, alto = 1600) { s.completeTasks(setOf("t")); s.toggleTask("t"); s.completeTasks(setOf("t")); waitForIdle(); assertEquals(0, hay("barra-deshacer")); s.categorizeDocs(setOf("a", "b"), "Salud"); waitForIdle(); assertEquals(1, hay("barra-deshacer"))
            // Con la ficha abierta espera, y agitar cambia la categoría sin que parezca un cambio sin guardar.
            onNodeWithTag("documentos-lista").performScrollToNode(androidx.compose.ui.test.hasText("Papel a")); onAllNodesWithText("Papel a").onLast().performClick(); waitForIdle(); assertEquals(1, hay("doc-ficha-lista")); assertEquals(0, hay("barra-deshacer"))
            ShakeBridge.shaken(); waitForIdle(); assertEquals("Otros", s.d("a").category); assertEquals(0, hay("guardar-documento"))
        }
    }

    @Test fun volverPrimeroDejaDeElegir() {
        en(store()) {
            empieza("a"); onAllNodesWithTag("elegir-barra").fetchSemanticsNodes().single(); onRoot().performTouchInput { swipe(Offset(4f, 420f), Offset(260f, 420f), 200) }; waitForIdle(); assertEquals(0, hay("elegir-barra")); assertEquals(1, hay("documentos-lista"))
            empieza("a"); onNodeWithContentDescription("Volver").performClick(); waitForIdle(); assertEquals(0, hay("elegir-barra")); assertEquals(1, hay("documentos-lista"))
            empieza(); accion("elegir-terminar"); assertEquals(0, hay("elegir-barra")); assertNull(UndoCenter.last)
        }
    }

    @Test fun lasFichasSinArchivoNoSeEligen() {
        val s = store(); s.update { it.copy(records = listOf(Rec("r", "document", "Ficha antigua"))) }
        en(s, alto = 1600) { assertEquals(1, hay("ficha-documento")); empieza(); assertEquals(0, hay("ficha-documento")); accion("elegir-todas"); assertEquals("5 elegidos", dice("elegir-cuantas")) }
    }

    @Test fun loQueLlegaMientrasSeEligeNoAbreLaFicha() {
        // El archivo se queda a medio leer hasta que ya se está eligiendo: antes se fiaba de que 60 MB tardasen más, y alguna vez llegaban primero.
        val f = File.createTempFile("llega", ".bin").apply { writeBytes(ByteArray(60_000) { (it % 251).toByte() }) }; FileIo.picked = listOf(f.path)
        val leyendo = java.util.concurrent.CountDownLatch(1); val sigue = java.util.concurrent.CountDownLatch(1); val seg = java.util.concurrent.TimeUnit.SECONDS
        FileIo.beforeRead = { if (it == f.path) { leyendo.countDown(); sigue.await(30, seg) } }
        val s = store(); try { en(s) {
            onNodeWithTag("doc-archivos").performClick(); assertTrue(leyendo.await(20, seg), "no ha empezado a leerlo"); empieza("a"); assertEquals(5, s.data.value.docs.size, "ha llegado antes de elegir: la prueba no vale"); sigue.countDown()
            waitUntil(timeoutMillis = 30_000) { s.data.value.docs.size == 6 }; Thread.sleep(300); waitForIdle(); assertEquals(1, hay("elegir-barra")); assertEquals("1 elegido", dice("elegir-cuantas")); assertEquals(0, hay("doc-ficha-lista"))
        } } finally { sigue.countDown(); FileIo.beforeRead = null }
    }

    private fun SkikoComposeUiTest.texto(t: String) = onAllNodesWithText(t, useUnmergedTree = true).onLast().fetchSemanticsNode().let { n -> ArrayList<androidx.compose.ui.text.TextLayoutResult>().also { n.config[SemanticsActions.GetTextLayoutResult].action!!(it) }.single() }

    @Test fun conLetraGrandeSeLeeTodo() {
        val s = store(doc("a", 50).copy(title = "Pasaporte", expires = hoy.plus(12, DateTimeUnit.DAY).toString()), doc("b", 40), doc("c", 30), doc("d", 20)); en(s, 320, 568, 2f) {
            onNodeWithTag("documentos-lista").performScrollToNode(androidx.compose.ui.test.hasText("Pasaporte")); waitForIdle(); assertEquals(1, texto("Pasaporte").lineCount); lista("elegir-empezar"); empieza("a"); assertFalse(texto("Caduca en 12 días").hasVisualOverflow)
            accion("elegir-favoritos")
            repeat(6) { onNodeWithTag("documentos-lista").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 20_000f) }; waitForIdle() }
            val abajo = onAllNodesWithTag("documento").fetchSemanticsNodes().filter { it.layoutInfo.isPlaced }.maxOf { it.positionInRoot.y + it.size.height }; val barra = onNodeWithTag("barra-deshacer").fetchSemanticsNode().positionInRoot.y; assertTrue(abajo <= barra, "$abajo $barra")
        }
    }

    @Test fun agitarNoSeLlevaLoElegidoSinGuardar() {
        val s = store(); en(s, alto = 3000) {
            s.categorizeDocs(setOf("a", "b"), "Salud"); waitForIdle(); onAllNodesWithText("Papel a").onLast().performClick(); waitForIdle(); pon("Banco"); assertEquals(1, hay("guardar-documento"))
            ShakeBridge.shaken(); waitForIdle(); assertEquals("Otros", s.d("a").category); assertEquals(1, hay("guardar-documento")); toca("guardar-documento"); assertEquals("Banco", s.d("a").category)
        }
    }

    @Test fun deUnDocumentoAOtroLaBarraSigueEsperando() {
        val s = store(); s.link(Relations.Ref(DataSearch.Target.DOC, "a"), Relations.Ref(DataSearch.Target.DOC, "l")); s.update { it.copy(animationsOn = true) }; en(s, alto = 3000) {
            s.categorizeDocs(setOf("b", "c"), "Salud"); waitForIdle(); assertEquals(1, hay("barra-deshacer")); onAllNodesWithText("Papel a").onLast().performClick(); waitForIdle(); assertEquals(0, hay("barra-deshacer"))
            onNodeWithTag("relacionado-${Relations.Ref(DataSearch.Target.DOC, "l").key}").performClick(); waitForIdle(); assertEquals(1, hay("abrir-enlace")); assertEquals(0, hay("barra-deshacer"))
            onNodeWithContentDescription("Volver").performClick(); waitForIdle(); assertEquals(0, hay("abrir-enlace")); assertEquals(1, hay("doc-ficha-lista")); assertEquals(0, hay("barra-deshacer")); onNodeWithContentDescription("Volver").performClick(); waitForIdle(); assertEquals(1, hay("barra-deshacer"))
        }
    }

    @Test fun laBarraNoTapaLosArchivosDeAllThis() {
        val s = store(); s.update { a -> a.copy(files = (1..20).map { com.allthis.ios.data.StoredFile(id = "f$it", kind = FileKind.SCAN, name = "Escaneo $it", path = "f$it.pdf", at = 1) }) }; en(s) {
            s.categorizeDocs(setOf("a"), "Salud"); waitForIdle(); lista("doc-de-allthis"); toca("doc-de-allthis"); repeat(4) { onNodeWithTag("de-allthis-lista").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 20_000f) }; waitForIdle() }
            val abajo = onAllNodesWithTag("de-allthis").fetchSemanticsNodes().filter { it.layoutInfo.isPlaced }.maxOf { it.positionInRoot.y + it.size.height }; val barra = onNodeWithTag("barra-deshacer").fetchSemanticsNode().positionInRoot.y; assertTrue(abajo <= barra, "$abajo $barra")
        }
    }

    @Test fun protegidoNoConservaLoElegido() {
        val s = store(); s.setNodeLocked("files.documents", true); NodeLock.unlock("files.documents"); en(s) {
            empieza("a"); Biometrics.succeed = false; NodeLock.lockAll(); waitForIdle(); assertEquals(0, hay("elegir-barra") + hay("documentos-lista")); NodeLock.unlock("files.documents"); waitForIdle(); assertEquals(1, hay("documentos-lista")); assertEquals(0, hay("elegir-barra"))
        }
    }

    @Test fun cabeYSeCaptura() {
        org.junit.Assume.assumeTrue(System.getenv("SIN_CAPTURAS") == null)
        fun SkikoComposeUiTest.foto(n: String) { waitForIdle(); File(out, "docslote_$n.png").writeBytes(Image.makeFromBitmap(onAllNodes(isRoot()).onLast().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        val at = Store.now(); fun ejemplo() = store(doc("a", at).copy(title = "Contrato de la luz de la casa del pueblo", expires = hoy.plus(12, DateTimeUnit.DAY).toString()), doc("b", at - 1, "Facturas", inbox = true).copy(title = "Factura del taller"), enlace("l", at - 2).copy(title = "Cita previa del DNI"), doc("c", at - 3, "Identidad", fav = true).copy(title = "Pasaporte"))
            .apply { update { it.copy(records = listOf(Rec("r", "document", "Ficha antigua"))) } }
        for ((w, alto) in listOf(320 to 568, 430 to 932)) for (letra in listOf(1f, 1.5f, 2f)) { val n = "${w}_${(letra * 100).toInt()}"; UndoCenter.reset()
            en(ejemplo(), w, alto, letra, 2f) { lista("elegir-empezar"); foto("0lista_$n"); empieza("a", "b"); foto("1elegir_$n"); accion("elegir-categoria"); foto("2categoria_$n"); pon("Casa"); toca("elegir-categoria-si"); foto("3deshacer_$n") } }
        for (tema in IosThemes.all) { UndoCenter.reset(); en(ejemplo().apply { update { it.copy(themeKey = tema.key) } }, px = 2f) { empieza("a", "l"); foto("tema_${tema.key}"); accion("elegir-favoritos"); foto("tema_${tema.key}_barra") } }
    }
}
