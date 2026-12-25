package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.AppData
import com.allthis.ios.data.BackupMerge
import com.allthis.ios.data.BackupReminder
import com.allthis.ios.data.BackupSummary
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.DataLink
import com.allthis.ios.data.DataSearch
import com.allthis.ios.data.DocItem
import com.allthis.ios.data.DocSource
import com.allthis.ios.data.Docs
import com.allthis.ios.data.GoTo
import com.allthis.ios.data.LocalFiles
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.Note
import com.allthis.ios.data.OwnNodes
import com.allthis.ios.data.OwnPage
import com.allthis.ios.data.PageBlock
import com.allthis.ios.data.Pages
import com.allthis.ios.data.Rec
import com.allthis.ios.data.Recent
import com.allthis.ios.data.Relations
import com.allthis.ios.data.Store
import com.allthis.ios.data.TaskItem
import com.allthis.ios.data.TrashKind
import com.allthis.ios.data.UndoCenter
import com.allthis.ios.data.Vault
import com.allthis.ios.data.VaultKeys
import com.allthis.ios.data.addToPage
import com.allthis.ios.data.cutFromPage
import com.allthis.ios.data.editPage
import com.allthis.ios.data.moveToTrash
import com.allthis.ios.data.newPage
import com.allthis.ios.data.restoreTrashed
import com.allthis.ios.data.saveLinkDoc
import com.allthis.ios.data.setNodeLocked
import com.allthis.ios.data.undo
import com.allthis.ios.data.undoLast
import com.allthis.ios.ui.IosThemes
import com.allthis.ios.ui.searchTarget
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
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

/** Mis páginas (25-dic). VoiceOver solo se comprueba en un iPhone. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class PaginasTest {
    private val out = File("build/capturas-editor").apply { mkdirs() }

    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-paginas").toFile().path)
        UndoCenter.reset(); NodeLock.lockAll(); LocalFiles.failWrites = false; Biometrics.available = "Face ID"; Biometrics.succeed = true
    }
    @After fun luego() { LocalFiles.failWrites = false; NodeLock.lockAll(); UndoCenter.reset(); Biometrics.succeed = true }

    private val bloques = listOf(PageBlock("h", Pages.HEADING, "Papeles"), PageBlock("x", Pages.TEXT, "Llevar copia del plano"), PageBlock("t", Pages.REF, ref = "tarea:t"), PageBlock("n", Pages.REF, ref = "nota:n"), PageBlock("d", Pages.REF, ref = "documento:d"))
    private fun store(b: List<PageBlock> = bloques) = Store().apply { update { it.copy(
        tasks = listOf(TaskItem("t", "Pedir licencia", due = "2027-01-10", createdAt = 1), TaskItem("u", "Llamar al albañil", createdAt = 2)), notes = listOf(Note("n", "Medidas", "Salón", createdAt = 1, updatedAt = 1)),
        docs = listOf(DocItem("d", "Presupuesto", "p.pdf", "docs/p.pdf")), records = listOf(Rec("g", "errand", "Licencia de obra"), Rec("c", "cycleday", "Secreto del ciclo")),
        pages = listOf(OwnPage("p", "Reforma", b, 1, 1)), animationsOn = false, hapticsOn = false) } }
    private fun Store.p(id: String = "p") = data.value.pages.first { it.id == id }
    private fun Store.ids() = p().blocks.map { it.id }

    // ───────────── Datos ─────────────

    @Test fun enseñaLoDeAhoraYNoLoQueYaNoEsta() {
        val s = store(bloques + PageBlock("z", Pages.REF, ref = "nada") + PageBlock("c", Pages.REF, ref = "registro:c") + PageBlock("f", "futuro", "algo")); val d = s.data.value
        fun ver(x: AppData) = Pages.shown(x, x.pages.single()).associate { it.block.id to it }
        assertEquals("Pedir licencia", (ver(d).getValue("t") as Pages.Live).item.title); assertEquals("t", (ver(d).getValue("t") as Pages.Live).task?.id); assertNull((ver(d).getValue("n") as Pages.Live).task); assertTrue(ver(d).getValue("h") is Pages.Words); assertTrue(ver(d).getValue("f") is Pages.Unknown)
        // Mal escrito, privado del ciclo, borrado y de una sección cerrada: lo mismo en los cuatro casos.
        for (id in listOf("z", "c")) assertTrue(ver(d).getValue(id) is Pages.Missing, id)
        assertTrue(ver(d.copy(notes = emptyList())).getValue("n") is Pages.Missing); assertTrue(ver(NodeLock.mask(d, setOf("files.documents"))).getValue("d") is Pages.Missing); assertTrue(ver(NodeLock.mask(d, setOf("agenda.reminders"))).getValue("t") is Pages.Missing)
        // Renombrar el original se ve sin tocar la página.
        val r = d.copy(notes = d.notes.map { it.copy(title = "Medidas nuevas") }); assertEquals("Medidas nuevas", (ver(r).getValue("n") as Pages.Live).item.title); assertEquals(d.pages, r.pages)
        // En lo guardado solo están las referencias.
        val json = Json.encodeToString(OwnPage.serializer(), d.pages.single()); for (t in listOf("Pedir licencia", "Medidas", "Presupuesto")) assertFalse(t in json, t)
    }

    @Test fun ordenarQuitarYEscribir() {
        val p = store().p(); assertEquals(listOf("x", "h", "t", "n", "d"), Pages.move(p, "h", 1).blocks.map { it.id }); assertEquals(listOf("h", "x", "t", "d", "n"), Pages.move(p, "d", -1).blocks.map { it.id }); for ((id, by) in listOf("h" to -1, "d" to 1, "no" to 1)) assertEquals(p, Pages.move(p, id, by))
        assertEquals(p, Pages.add(p, PageBlock("otro", Pages.REF, ref = "nota:n"))); assertEquals(p, Pages.add(p, PageBlock("h", Pages.TEXT))); assertEquals(6, Pages.add(p, PageBlock("k", Pages.TEXT)).blocks.size)
        val lleno = p.copy(blocks = (1..Pages.MAX_BLOCKS).map { PageBlock("b$it", Pages.TEXT) }); assertTrue(Pages.full(lleno)); assertEquals(lleno, Pages.add(lleno, PageBlock("k", Pages.TEXT)))
        val w = Pages.write(p, "  Obra ", mapOf("x" to "Nuevo", "t" to "no", "fuera" to "no")); assertEquals("Obra", w.title); assertEquals("Nuevo", w.blocks[1].text); assertEquals(p.blocks[2], w.blocks[2]); assertEquals("Reforma", Pages.write(p, "  ", emptyMap()).title); assertEquals(p, Pages.write(p, null, emptyMap()))
        assertEquals(Pages.MAX_TEXT, Pages.write(p, null, mapOf("x" to "a".repeat(Pages.MAX_TEXT + 5))).blocks[1].text.length)
    }

    @Test fun crearYCambiar() {
        val s = store(); assertNull(s.newPage("  ")); LocalFiles.failWrites = true; assertNull(s.newPage("Viaje")); LocalFiles.failWrites = false; assertEquals(1, s.data.value.pages.size)
        val id = assertNotNull(s.newPage(" Viaje ")); assertEquals("Viaje", s.p(id).title); assertTrue(s.p(id).createdAt > 0); assertEquals(listOf(id, "p"), Pages.sorted(s.data.value.pages).map { it.id })
        s.editPage("p") { it }; assertEquals(1, s.p().updatedAt); s.addToPage("p", Pages.REF, "registro:g"); assertTrue(s.p().updatedAt > 1); assertEquals("registro:g", s.p().blocks.last().ref); assertEquals(s.data.value.pages, Store().data.value.pages)
        s.update { d -> d.copy(pages = (1..Pages.MAX_PAGES).map { OwnPage("m$it", "M") }) }; assertNull(s.newPage("Una más"))
    }

    @Test fun quitarYDeshacer() {
        val s = store(); val antes = s.data.value; s.cutFromPage("p", "x"); assertEquals(listOf("h", "t", "n", "d"), s.ids()); s.editPage("p") { Pages.write(it, "Otro nombre", emptyMap()) }
        // Vuelve a su sitio aunque después se haya escrito.
        assertTrue(s.undo(assertNotNull(UndoCenter.last))); assertEquals(antes.pages.single().blocks, s.p().blocks); assertEquals("Otro nombre", s.p().title); assertNull(UndoCenter.last)
        s.cutFromPage("p", "n"); assertEquals("Quitado de la página. Solo se quita de aquí.", UndoCenter.notice.value?.text); assertEquals(antes.notes, s.data.value.notes); assertFalse(s.undoLast(setOf(OwnNodes.PAGES))); assertEquals(4, s.ids().size)
        val u = assertNotNull(UndoCenter.last); LocalFiles.failWrites = true; assertFalse(s.undo(u)); assertEquals(4, s.ids().size); LocalFiles.failWrites = false
        s.addToPage("p", Pages.REF, "nota:n"); assertNull(UndoCenter.last); assertNull(UndoCenter.notice.value?.undo); assertFalse(s.undo(u)); assertEquals(1, s.p().blocks.count { it.ref == "nota:n" }); assertEquals("Ya no se puede devolver a la página.", UndoCenter.notice.value?.text)
        s.cutFromPage("p", "no-existe"); assertNull(UndoCenter.last)
    }

    @Test fun borrarYRecuperarSinTocarLoDemas() {
        val s = store(); val antes = s.data.value; s.moveToTrash(TrashKind.PAGE, "p"); assertTrue(s.data.value.pages.isEmpty()); assertEquals(antes, s.data.value.copy(pages = antes.pages, trash = antes.trash)); assertEquals("Página borrada", UndoCenter.notice.value?.text)
        assertEquals("Reforma", s.data.value.trash.single().label); assertTrue(NodeLock.mask(s.data.value, setOf(OwnNodes.PAGES)).trash.isEmpty()); assertTrue(s.undo(assertNotNull(UndoCenter.last))); assertEquals(antes, s.data.value)
        // Al recuperar una nota borrada, reaparece en la página.
        s.deleteNote("n"); assertTrue(Pages.shown(s.data.value, s.p())[3] is Pages.Missing); s.undo(UndoCenter.last!!); assertTrue(Pages.shown(s.data.value, s.p())[3] is Pages.Live)
    }

    @Test fun copiasYProteccion() {
        val d = store().data.value; val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }; val texto = json.encodeToString(AppData.serializer(), d); assertEquals(d, json.decodeFromString(AppData.serializer(), texto))
        val vieja = json.encodeToString(AppData.serializer(), d.copy(pages = emptyList())).replace(",\"pages\":[]", ""); assertFalse("\"pages\"" in vieja); assertTrue(json.decodeFromString(AppData.serializer(), vieja).pages.isEmpty())
        // Traer una copia añade las que faltan y respeta la de aquí.
        val aqui = AppData(pages = listOf(OwnPage("p", "La de aquí"))); val r = BackupMerge.fill(aqui, d.copy(pages = d.pages + OwnPage("q", "Otra"))); assertEquals(listOf("La de aquí", "Otra"), r.data.pages.map { it.title })
        assertTrue(BackupReminder.hasData(AppData(pages = d.pages))); assertTrue("1 páginas" in BackupSummary.of(AppData(pages = d.pages)))
        assertTrue(NodeLock.mask(d, setOf(OwnNodes.PAGES)).pages.isEmpty()); assertEquals(d.pages, NodeLock.mask(d, setOf("mind.notes")).pages); assertTrue(OwnNodes.PAGES in NodeLock.protectable)
    }

    /** El mismo PDF importado por separado en los dos iPhone: no se trae otra vez, y la página y los enlaces señalan al que ya está. */
    @Test fun restaurarConElMismoDocumento() {
        val d = store().data.value; val otra = d.copy(docs = listOf(DocItem("a1", "Contrato", "c.pdf", "docs/c.pdf", sha256 = "abc")), pages = listOf(OwnPage("q", "Casa", listOf(PageBlock("1", Pages.REF, ref = "documento:a1"), PageBlock("2", Pages.REF, ref = "nota:n"), PageBlock("3", Pages.TEXT, "documento:a1")), 1, 1)), links = listOf(DataLink("documento:a1", "nota:n", 1)))
        val s = store(); s.update { it.copy(docs = listOf(DocItem("b7", "Contrato", "c.pdf", "https://ejemplo.invalid/c", sha256 = "abc")), links = emptyList()) }
        s.restoreIPhone(Json { encodeDefaults = true }.encodeToString(AppData.serializer(), otra)); val r = s.data.value; assertEquals(listOf("b7"), r.docs.map { it.id }); assertEquals(listOf("documento:b7", "nota:n", ""), r.pages.first { it.id == "q" }.blocks.map { it.ref }); assertEquals("documento:a1", r.pages.first { it.id == "q" }.blocks[2].text); assertEquals(listOf("documento:b7" to "nota:n"), r.links.map { it.a to it.b })
        // También la página que venía en la papelera de la copia; lo que no se entiende se queda igual.
        val t = store(); t.update { it.copy(docs = r.docs, pages = emptyList()) }; val borrada = store().run { update { otra }; moveToTrash(TrashKind.PAGE, "q"); data.value }; t.restoreIPhone(Json { encodeDefaults = true }.encodeToString(AppData.serializer(), borrada)); assertTrue(t.data.value.pages.none { it.id == "q" })
        t.restoreTrashed(t.data.value.trash.single { it.kind == TrashKind.PAGE }.id); assertEquals(listOf("documento:b7", "nota:n", ""), t.p("q").blocks.map { it.ref })
        val rota = borrada.copy(trash = borrada.trash.map { it.copy(json = "{") }); assertEquals(rota.trash, Relations.withDocsOf(AppData(docs = r.docs), rota).trash)
        // Sin huella, o si ese id ya está aquí, no se cambia nada.
        for (x in listOf(otra.copy(docs = otra.docs.map { it.copy(sha256 = "") }), otra.copy(docs = otra.docs.map { it.copy(id = "b7") }))) assertEquals(x, Relations.withDocsOf(AppData(docs = r.docs), x))
        // Los enlaces web no tienen huella: dos distintos no son el mismo. Y un id que ya está aquí sigue siendo el de aquí.
        val web = otra.copy(docs = otra.docs.map { it.copy(sha256 = "") }); assertEquals(web, Relations.withDocsOf(AppData(docs = r.docs.map { it.copy(sha256 = "") }), web)); assertEquals(otra, Relations.withDocsOf(AppData(docs = r.docs + r.docs.single().copy(id = "a1", sha256 = "def")), otra))
    }

    /** A la bóveda y de vuelta: es el mismo documento, así que la página y sus enlaces lo vuelven a encontrar. */
    @Test fun volverDeLaBoveda() = runBlocking {
        for (enlace in listOf(false, true)) { val s = store(emptyList()); s.update { it.copy(docs = emptyList(), vault = emptyList(), vaultCheck = "", links = emptyList()) }; Vault.lock(); VaultKeys.key = null; var err: String? = "sin respuesta"; Vault.unlock(s) { err = it }; assertNull(err)
            val id = if (enlace) s.saveLinkDoc("https://ejemplo.invalid/a", "Contrato")!! else (Docs.import(s, "%PDF contrato".encodeToByteArray(), "contrato.pdf", DocSource.FILE) as Docs.Imported.Added).doc.id
            s.addToPage("p", Pages.REF, "documento:$id"); assertNull(Vault.moveDoc(s, s.data.value.docs.single())); assertTrue(Pages.shown(s.data.value, s.p()).single() is Pages.Missing)
            assertEquals(id, Vault.toDocuments(s, s.data.value.vault.single().id).docId); assertTrue(Pages.shown(s.data.value, s.p()).single() is Pages.Live) }
    }

    @Test fun seEncuentra() {
        val d = store().data.value; val h = DataSearch.search(d, "plano").single { it.kind == DataSearch.Target.PAGE }; assertEquals("Reforma", h.title); assertEquals(Screen.PageEdit("p"), searchTarget(h)); assertEquals(listOf(DataSearch.Target.PAGE), DataSearch.search(d.copy(notes = d.notes + Note("r", "Reforma", "", createdAt = 1, updatedAt = 1)), "reforma tipo:páginas").map { it.kind })
        // Por lo que reúne no: eso ya sale por su lado, y diría algo de una sección cerrada.
        for (q in listOf("presupuesto", "documento")) assertTrue(DataSearch.search(d, q).none { it.kind == DataSearch.Target.PAGE }, q); assertTrue(DataSearch.search(NodeLock.mask(d, setOf(OwnNodes.PAGES)), "plano").isEmpty())
        assertEquals(Screen.Pages, IosAvailability.ready[OwnNodes.PAGES]); assertEquals("nodo:${OwnNodes.PAGES}", GoTo.search("páginas", IosAvailability.ready.keys, emptyList()).first().key); assertEquals(OwnNodes.PAGES, screenNode(Screen.PageEdit("p"))); assertEquals(OwnNodes.PAGES, screenNode(Screen.Pages))
        assertEquals("Página: Reforma", Recent.shown(d.copy(recent = listOf(recentRefOf(Screen.PageEdit("p"), 1)!!)), emptySet()).single().label)
        assertEquals(listOf("registro:g"), Pages.candidates(d, d.pages.single(), "licencia").map { it.ref.key }); assertTrue(Pages.candidates(d, d.pages.single(), "secreto").isEmpty())
    }

    // ───────────── Pantalla ─────────────

    private fun en(s: Store, inicio: Screen = Screen.PageEdit("p"), w: Int = 390, alto: Int = 1400, letra: Float = 1f, px: Float = 1f, prueba: SkikoComposeUiTest.() -> Unit) =
        runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) { setContent { AllThisIosApp(s, inicio) }; waitForIdle(); prueba() }
    private fun SkikoComposeUiTest.hay(tag: String) = onAllNodesWithTag(tag).fetchSemanticsNodes().size
    private fun SkikoComposeUiTest.lleva(tag: String) { onNodeWithTag("pagina-contenido").performScrollToNode(hasTestTag(tag)); waitForIdle() }
    private fun SkikoComposeUiTest.toca(tag: String) { onNodeWithTag(tag).performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.va(tag: String) { lleva(tag); toca(tag) }
    private fun SkikoComposeUiTest.vuelve() { onNodeWithContentDescription("Volver").performClick(); waitForIdle() }

    @Test fun crearUnaPaginaEntera() {
        val s = store(); s.update { it.copy(pages = emptyList()) }; en(s, Screen.Pages) {
            toca("pagina-primera"); onNodeWithTag("pagina-crear").assertIsNotEnabled(); onNodeWithTag("pagina-titulo-nuevo").performTextInput("Reforma"); waitForIdle(); toca("pagina-crear"); val id = s.data.value.pages.single().id
            // Vacía, empieza editando.
            va("anadir-apartado"); val h = s.p(id).blocks.single().id; onNodeWithTag("escribir-$h").performTextInput("Papeles"); va("anadir-texto"); assertEquals("Papeles", s.p(id).blocks[0].text); onNodeWithTag("escribir-${s.p(id).blocks[1].id}").performTextInput("Llevar copia"); waitForIdle()
            va("anadir-dato"); lleva("pagina-buscar"); onNodeWithTag("pagina-buscar").performTextInput("licencia"); waitForIdle(); va("pagina-poner-tarea:t"); assertEquals(listOf("Papeles", "Llevar copia", ""), s.p(id).blocks.map { it.text }); assertEquals("tarea:t", s.p(id).blocks[2].ref)
            va("anadir-dato"); lleva("pagina-buscar"); onNodeWithTag("pagina-buscar").performTextInput("licencia"); waitForIdle(); assertEquals(0, hay("pagina-poner-tarea:t")); assertEquals(1, hay("pagina-poner-registro:g")); toca("pagina-editar")
            assertEquals(1, onAllNodesWithText("Llevar copia").fetchSemanticsNodes().size); assertEquals(0, hay("anadir-texto")); vuelve(); assertEquals(1, onAllNodesWithText("3 elementos", substring = true).fetchSemanticsNodes().size)
        }
    }

    @Test fun leerMarcarYAbrir() {
        val s = store(); en(s) {
            onNodeWithTag("marcar-t").assertIsOff(); toca("marcar-t"); assertTrue(s.data.value.tasks.first().done); toca("marcar-t"); assertFalse(s.data.value.tasks.first().done); assertEquals(bloques, s.p().blocks); assertEquals(1, s.p().updatedAt)
            toca("dato-n"); assertEquals(1, hay("nota-texto")); s.update { d -> d.copy(notes = d.notes.map { it.copy(title = "Medidas nuevas") }) }; vuelve(); assertEquals(1, onAllNodesWithText("Medidas nuevas").fetchSemanticsNodes().size)
            assertNotNull(onNodeWithTag("leer-h").fetchSemanticsNode().config.getOrNull(SemanticsProperties.Heading)); assertEquals(0, hay("quitar-x"))
        }
    }

    @Test fun editarOrdenarYQuitar() {
        val s = store(); en(s) {
            toca("pagina-editar"); lleva("escribir-x"); onNodeWithTag("escribir-x").performTextReplacement("Dos copias"); va("bajar-x"); assertEquals(listOf("h", "t", "x", "n", "d"), s.ids()); assertEquals("Dos copias", s.p().blocks[2].text); va("subir-n"); assertEquals(listOf("h", "t", "n", "x", "d"), s.ids()); lleva("subir-h"); onNodeWithTag("subir-h").assertIsNotEnabled(); lleva("bajar-d"); onNodeWithTag("bajar-d").assertIsNotEnabled()
            assertEquals(1, onAllNodesWithContentDescription("Quitar «Presupuesto» de la página").fetchSemanticsNodes().size); va("quitar-x"); assertEquals(4, s.ids().size); assertEquals(1, hay("barra-deshacer")); toca("deshacer"); assertEquals("Dos copias", s.p().blocks[3].text)
            lleva("pagina-titulo"); onNodeWithTag("pagina-titulo").performTextReplacement("Obra"); vuelve(); assertEquals("Obra", s.p().title); assertEquals(1, hay("pagina-leer-titulo")); toca("pagina-editar"); lleva("pagina-titulo"); onNodeWithTag("pagina-titulo").performTextReplacement(""); vuelve(); assertEquals("Obra", s.p().title)
            // Al salir también se guarda, y borrar la lleva a la papelera.
            toca("pagina-editar"); lleva("escribir-h"); onNodeWithTag("escribir-h").performTextReplacement("Trámites"); toca("pagina-borrar"); assertTrue(s.data.value.pages.isEmpty()); assertEquals(0, hay("pagina-contenido")); s.undo(UndoCenter.last!!); assertEquals("Trámites", s.p().blocks[0].text)
        }
    }

    /** Volver con el dedo desde el borde hace lo mismo que la flecha: termina de editar y guarda, sin salir. */
    @Test fun volverConElDedo() {
        val s = store(); en(s, Screen.Pages) {
            fun dedo() { onAllNodes(isRoot()).onLast().performTouchInput { down(Offset(3f, 700f)); for (i in 1..6) moveBy(Offset(45f, 0f)); up() }; waitForIdle() }
            toca("pagina-p"); toca("pagina-editar"); lleva("escribir-x"); onNodeWithTag("escribir-x").performTextReplacement("Con el dedo"); dedo(); assertEquals(1, hay("leer-x")); assertEquals("Con el dedo", s.p().blocks[1].text)
            Thread.sleep(450); dedo(); assertEquals(1, hay("lista-paginas"))
        }
    }

    /** Lo último escrito también se guarda si la sección se cierra antes de que pase la pausa. */
    @Test fun cerrarLaSeccionGuardaLoUltimo() {
        val s = store(); s.setNodeLocked(OwnNodes.PAGES, true); NodeLock.unlock(OwnNodes.PAGES); en(s) {
            toca("pagina-editar"); lleva("escribir-x"); mainClock.autoAdvance = false; onNodeWithTag("escribir-x").performTextReplacement("A medias"); mainClock.advanceTimeBy(100); assertEquals("Llevar copia del plano", s.p().blocks[1].text)
            Biometrics.succeed = false; NodeLock.lockAll(); mainClock.advanceTimeBy(100); assertEquals(0, hay("pagina-contenido")); assertEquals("A medias", s.p().blocks[1].text); mainClock.autoAdvance = true
        }
    }

    /** Lo que se añade se queda con el teclado: si no, lo siguiente se escribiría en el campo de antes. */
    @Test fun loNuevoTieneElTeclado() {
        val s = store(); en(s) {
            fun conFoco() = onAllNodes(isFocused()).fetchSemanticsNodes().map { it.config.getOrNull(SemanticsProperties.TestTag) }
            toca("pagina-editar"); lleva("escribir-h"); toca("escribir-h"); assertEquals(listOf<String?>("escribir-h"), conFoco()); va("anadir-texto"); assertEquals(listOf<String?>("escribir-${s.p().blocks.last().id}"), conFoco()); va("anadir-apartado"); assertEquals(listOf<String?>("escribir-${s.p().blocks.last().id}"), conFoco())
            va("anadir-dato"); assertEquals(listOf<String?>("pagina-buscar"), conFoco()); onNodeWithTag("pagina-buscar").performTextInput("licencia"); waitForIdle(); va("pagina-poner-registro:g"); assertTrue(conFoco().none { it.orEmpty().startsWith("escribir-") })
        }
    }

    /** El bloqueo no tira el título de una página que aún no se ha creado. */
    @Test fun elBloqueoNoTiraElTituloNuevo() {
        val s = store(); s.setNodeLocked(OwnNodes.PAGES, true); NodeLock.unlock(OwnNodes.PAGES); en(s, Screen.Pages) {
            toca("pagina-nueva"); onNodeWithTag("pagina-titulo-nuevo").performTextInput("Cocina"); waitForIdle(); Biometrics.succeed = false; NodeLock.lockAll(); waitForIdle(); assertEquals(0, hay("pagina-titulo-nuevo")); NodeLock.unlock(OwnNodes.PAGES); waitForIdle()
            assertEquals("Cocina", onNodeWithTag("pagina-titulo-nuevo").fetchSemanticsNode().config[SemanticsProperties.EditableText].text); toca("pagina-crear"); assertEquals("Cocina", s.data.value.pages.last().title); vuelve(); toca("pagina-nueva"); assertEquals("", onNodeWithTag("pagina-titulo-nuevo").fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
        }
    }

    /** Con animaciones, al borrar no se ve un «ya no existe» mientras se cierra. */
    @Test fun borrarNoPareceUnError() {
        val s = store(); s.update { it.copy(animationsOn = true) }; en(s, Screen.Pages) {
            toca("pagina-p"); toca("pagina-editar"); mainClock.autoAdvance = false; onNodeWithTag("pagina-borrar").performClick(); var vista = false
            repeat(12) { mainClock.advanceTimeBy(16); assertEquals(0, onAllNodesWithText("Esta página ya no existe").fetchSemanticsNodes().size); if (hay("lista-paginas") + hay("pagina-contenido") == 2) vista = true }; assertTrue(vista); mainClock.autoAdvance = true; waitForIdle(); assertTrue(s.data.value.pages.isEmpty())
        }
    }

    /** Se guarda al parar de escribir, sin salir de la pantalla. */
    @Test fun seGuardaSolo() {
        val s = store(); en(s) { toca("pagina-editar"); lleva("escribir-x"); onNodeWithTag("escribir-x").performTextReplacement("Sin salir"); mainClock.advanceTimeBy(1_500); waitForIdle(); assertEquals("Sin salir", s.p().blocks[1].text); assertEquals("Sin salir", onNodeWithTag("escribir-x").fetchSemanticsNode().config[SemanticsProperties.EditableText].text) }
    }

    @Test fun loProtegidoNoAsoma() {
        val s = store(); for (n in listOf("agenda.reminders", "mind.notes", "files.documents")) s.setNodeLocked(n, true); en(s) {
            for (t in listOf("Pedir licencia", "Medidas", "Presupuesto", "Documentos", "Notas", "Tareas")) assertEquals(0, onAllNodesWithText(t, substring = true).fetchSemanticsNodes().size, t); assertEquals(3, listOf("t", "n", "d").sumOf { hay("falta-$it") }); toca("pagina-editar"); assertEquals(3, onAllNodesWithContentDescription("Quitar elemento no disponible de la página").fetchSemanticsNodes().size)
            NodeLock.unlock("mind.notes"); waitForIdle(); assertEquals(0, hay("falta-n")); assertEquals(bloques, s.p().blocks)
        }
        val c = store(); c.setNodeLocked(OwnNodes.PAGES, true); Biometrics.succeed = false; for (i in listOf(Screen.Pages, Screen.PageEdit("p"))) en(c, i) { assertEquals(0, hay("pagina-contenido") + hay("lista-paginas")); assertEquals(0, onAllNodesWithText("Reforma", substring = true).fetchSemanticsNodes().size) }
    }

    @Test fun topesYPaginaBorrada() {
        val s = store((1..Pages.MAX_BLOCKS).map { PageBlock("b$it", Pages.TEXT, "T$it") }); en(s) { toca("pagina-editar"); lleva("pagina-llena"); assertEquals(0, hay("anadir-texto")); s.moveToTrash(TrashKind.PAGE, "p"); waitForIdle(); assertEquals(1, onAllNodesWithText("Esta página ya no existe").fetchSemanticsNodes().size) }
        val m = store(); m.update { d -> d.copy(pages = (1..Pages.MAX_PAGES).map { OwnPage("m$it", "M$it") }) }; en(m, Screen.Pages) { assertEquals(0, hay("pagina-nueva")) }
    }

    @Test fun cabeYSeCaptura() {
        org.junit.Assume.assumeTrue(System.getenv("SIN_CAPTURAS") == null)
        fun SkikoComposeUiTest.foto(n: String) { waitForIdle(); File(out, "paginas_$n.png").writeBytes(Image.makeFromBitmap(onAllNodes(isRoot()).onLast().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        fun ejemplo() = store(bloques + PageBlock("z", Pages.REF, ref = "nota:ya-no"))
        for ((w, alto) in listOf(320 to 568, 430 to 932)) for (letra in listOf(1f, 1.5f, 2f)) { val n = "${w}_${(letra * 100).toInt()}"
            en(ejemplo(), Screen.Pages, w, alto, letra, 2f) { foto("0lista_$n"); toca("pagina-nueva"); foto("1nueva_$n") }
            en(ejemplo(), w = w, alto = alto, letra = letra, px = 2f) { foto("2leer_$n"); toca("pagina-editar"); foto("3editar_$n"); lleva("anadir-dato"); foto("4anadir_$n"); toca("anadir-dato"); lleva("pagina-buscar"); onNodeWithTag("pagina-buscar").performTextInput("licencia"); waitForIdle(); lleva("pagina-buscador"); foto("5buscar_$n") } }
        val vacia = store(); vacia.update { it.copy(pages = emptyList()) }; en(vacia, Screen.Pages, alto = 844, px = 2f) { foto("6vacia") }
        for (tema in IosThemes.all) en(ejemplo().apply { update { it.copy(themeKey = tema.key) } }, alto = 844, px = 2f) { foto("tema_${tema.key}"); toca("pagina-editar"); foto("tema_${tema.key}_editar") }
    }
}
