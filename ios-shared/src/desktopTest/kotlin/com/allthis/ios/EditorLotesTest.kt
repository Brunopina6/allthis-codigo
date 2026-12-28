package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.allthis.ios.data.BatchRequest
import com.allthis.ios.data.DetailMap
import com.allthis.ios.data.ExportQuality
import com.allthis.ios.data.ExportResult
import com.allthis.ios.data.ExportSize
import com.allthis.ios.data.ExportState
import com.allthis.ios.data.PhotoGeometry
import com.allthis.ios.data.PhotoShelf
import com.allthis.ios.ui.samplePlan
import kotlinx.coroutines.delay
import kotlinx.coroutines.newSingleThreadContext
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO
import kotlin.coroutines.CoroutineContext
import kotlin.random.Random
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.BandShift
import com.allthis.ios.data.Device
import com.allthis.ios.data.HueBand
import com.allthis.ios.data.MediaSave
import com.allthis.ios.data.PhotoDetail
import com.allthis.ios.data.PhotoEdit
import com.allthis.ios.data.PhotoEngine
import com.allthis.ios.data.PhotoExporter
import com.allthis.ios.data.PhotoLooks
import com.allthis.ios.data.PhotoLots
import com.allthis.ios.data.PhotoProject
import com.allthis.ios.data.PhotoProjects
import com.allthis.ios.data.PhotoTone
import com.allthis.ios.data.Store
import com.allthis.ios.ui.IosThemes
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Bloque 2c del editor de fotos: ajustes propios, copiar y pegar, y hacer lo mismo en varias fotos. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class, kotlinx.coroutines.DelicateCoroutinesApi::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class EditorLotesTest {
    private val out = File("build/capturas-editor").apply { mkdirs() }
    private val look = PhotoEdit(exposure = 0.4f, filter = "calido", amount = 0.6f, tone = PhotoTone(shadows = 0.3f, bands = mapOf(HueBand.BLUE to BandShift(sat = 0.5f))), detail = PhotoDetail(0.5f, 0f, -0.4f))

    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-lotes").toFile().path)
        PhotoEngine.failWith = null; MediaSave.saved.clear(); MediaSave.refuse = null; MediaSave.room = null; MediaSave.onSave = {}; Device.shared = null; Device.sharedMany = emptyList(); PhotoLooks.copy(null); PhotoLots.clear(); PhotoExporter.states.value.keys.forEach(PhotoExporter::forget)
    }
    @After fun despues() { PhotoEngine.failWith = null; PhotoEngine.wait = {}; MediaSave.refuse = null; MediaSave.room = null; MediaSave.onSave = {}; PhotoExporter.states.value.keys.forEach(PhotoExporter::forget); PhotoLooks.copy(null) }

    private fun nueva(n: Int, e: PhotoEdit = PhotoEdit()): PhotoProject = PhotoProjects.create(FotoFicticia.archivo(), "Ficticia $n", 1000L + n).getOrThrow().let { p -> if (e == PhotoEdit()) p else p.copy(history = p.history.push(e)).also { PhotoProjects.save(it).getOrThrow() } }
    private fun ahora(p: PhotoProject) = PhotoProjects.load(p.id).project!!
    private fun archivo() = File(PhotoProjects.root(), "ajustes.json")

    @Test fun losAjustesNoLlevanElRecorteYNoSePierden() {
        val mia = PhotoEdit(turns = 1, zoom = 2f, cx = 0.3f, aspect = "1:1", exposure = -1f); val r = mia.wearing(look)
        assertEquals(mia.onlyShape(), r.onlyShape()); assertEquals(look, r.withoutShape())
        assertEquals(emptyList(), PhotoLooks.load().getOrThrow()); PhotoLooks.add("  Playa ", look.copy(turns = 3, zoom = 4f)).getOrThrow(); PhotoLooks.add("", PhotoEdit(filter = "byn")).getOrThrow()
        val l = PhotoLooks.load().getOrThrow(); assertEquals(listOf("Playa", "Ajustes"), l.map { it.name }); assertEquals(look, l[0].edit); assertEquals(listOf(2), PhotoLooks.remove(1).getOrThrow().map { it.id })
        repeat(PhotoLooks.MAX - 1) { PhotoLooks.add("n$it", look).getOrThrow() }; assertTrue(PhotoLooks.add("de más", look).isFailure)
        // Un archivo dañado no se toma por vacío ni se pisa.
        archivo().writeText("{roto"); assertTrue(PhotoLooks.load().isFailure && PhotoLooks.add("x", look).isFailure && PhotoLooks.remove(2).isFailure); assertEquals("{roto", archivo().readText())
        assertTrue(PhotoProjects.list().isEmpty(), "el archivo de ajustes no es un proyecto")
    }

    private fun en(s: Screen, w: Int = 390, alto: Int = 844, letra: Float = 1f, tema: String = "sage", px: Float = 1f, block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) {
        val store = Store().apply { update { it.copy(themeKey = tema, animationsOn = false) } }
        setContent { EnHiloInterfaz { AllThisIosApp(store, s) } }; block()
    }
    private fun SkikoComposeUiTest.espera(tag: String) = try { waitUntil(timeoutMillis = 15_000) { onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() } } catch (e: Throwable) { throw AssertionError("No aparece $tag", e) }
    /** La lista solo tiene lo que se ve: hay que bajar hasta la foto. */
    private fun SkikoComposeUiTest.busca(tag: String) { waitUntil(timeoutMillis = 15_000) { runCatching { onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag(tag)) }.isSuccess }; waitForIdle() }
    private fun SkikoComposeUiTest.toca(tag: String) { if (tag.startsWith("editor-efecto-")) return irASeccion(tag); if (tag.startsWith("editor-grupo-")) return irAFoto(tag.removePrefix("editor-grupo-")); if (tag.startsWith("editor-proyecto") || tag == "lote-elegir") busca(tag); espera(tag); val n = onNodeWithTag(tag); runCatching { n.performScrollTo() }; n.performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.texto(tag: String): String { espera(tag); return onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)!!.joinToString() }
    private fun SkikoComposeUiTest.mensaje(): String { waitUntil(timeoutMillis = 15_000) { "Cambiando" !in texto("lote-mensaje") }; return texto("lote-mensaje") }
    private fun SkikoComposeUiTest.elige(vararg p: PhotoProject) { toca("lote-elegir"); p.forEach { toca("editor-proyecto-${it.id}") } }

    @Test fun guardarCopiarYPegarEnOtraFoto() {
        val a = nueva(1, look.copy(turns = 1)); val b = nueva(2, PhotoEdit(zoom = 2f, exposure = 1f))
        en(Screen.PhotoProject(a.id)) { espera("editor-vista"); toca("editor-grupo-efectos"); toca("editor-efecto-looks"); onNodeWithTag("editor-ajustes-pegar").assertIsNotEnabled(); toca("editor-ajustes-copiar")
            toca("editor-ajustes-guardar"); onNodeWithTag("editor-ajustes-nombre-ok").assertIsNotEnabled(); onNodeWithTag("editor-ajustes-nombre").performTextInput("Atardecer"); toca("editor-ajustes-nombre-ok"); espera("editor-ajustes-1"); assertEquals(a.history, ahora(a).history, "guardar no cambia la foto") }
        en(Screen.PhotoProject(b.id)) { espera("editor-vista"); toca("editor-grupo-efectos"); toca("editor-efecto-looks"); toca("editor-ajustes-pegar"); assertEquals(PhotoEdit(zoom = 2f).wearing(look), ahora(b).history.current); assertEquals(b.history.states.size + 1, ahora(b).history.states.size)
            onNodeWithTag("editor-ajustes-pegar").assertIsNotEnabled(); toca("editor-deshacer"); assertEquals(b.history.current, ahora(b).history.current); toca("editor-ajustes-1"); assertEquals(look, ahora(b).history.current.withoutShape())
            toca("editor-ajustes-borrar-1"); toca("editor-ajustes-borrar-si"); espera("editor-ajustes-vacio"); assertEquals(look, ahora(b).history.current.withoutShape(), "la foto que los lleva no cambia") }
    }

    @Test fun ponerAjustesEnVariasYDeshacerlo() {
        val a = nueva(1); val b = nueva(2, PhotoEdit(turns = 1, filter = "byn")); val c = nueva(3); val d = nueva(4, look); PhotoLooks.add("Playa", look).getOrThrow()
        en(Screen.PhotoEditor) {
            espera("editor-proyecto-${a.id}"); toca("lote-elegir"); onNodeWithTag("lote-ajustes").assertIsNotEnabled(); onNodeWithTag("lote-exportar").assertIsNotEnabled(); toca("lote-todas"); assertEquals("4 elegidas", texto("lote-cuantas")); toca("editor-proyecto-${c.id}"); assertEquals("3 elegidas", texto("lote-cuantas"))
            toca("lote-ajustes"); toca("lote-ajustes-1"); assertEquals("Ajustes puestos en 2 fotos. 1 foto ya los tenía.", mensaje())
            assertEquals(look, ahora(a).history.current); assertEquals(look.copy(turns = 1), ahora(b).history.current); assertEquals(c.history, ahora(c).history); assertEquals(d.history, ahora(d).history)
            // La que se ha editado después no vuelve atrás.
            ahora(a).let { PhotoProjects.save(it.copy(history = it.history.push(look.copy(exposure = 1f)))).getOrThrow() }
            toca("lote-deshacer"); waitUntil(timeoutMillis = 15_000) { "como antes" in mensaje() }; assertEquals("1 foto como antes. 1 foto no cambia: la has editado después.", mensaje())
            assertEquals(b.history.current, ahora(b).history.current); assertEquals(1f, ahora(a).history.current.exposure); assertTrue(onAllNodesWithTag("lote-deshacer").fetchSemanticsNodes().isEmpty()); assertTrue(PhotoProjects.intact(a))
        }
    }

    @Test fun unaDanadaNoParaALasDemas() {
        // La dañada va la primera: la lista empieza por la más nueva.
        val a = nueva(1, look); val b = nueva(2, look)
        en(Screen.PhotoEditor) { espera("editor-proyecto-${a.id}"); elige(a, b); File(PhotoProjects.dir(b.id), PhotoProjects.FILE).writeText("{roto"); toca("lote-ajustes"); toca("lote-ajustes-quitar"); val t = mensaje(); assertTrue("Ajustes puestos en 1 foto. No se ha podido con 1 foto" in t && "dañado" in t, t); assertEquals(PhotoEdit(), ahora(a).history.current)
            // Con la lista recargada, esa ya no se puede elegir.
            toca("lote-elegir"); busca("editor-proyecto-${b.id}"); assertTrue(onNodeWithTag("editor-proyecto-${b.id}").fetchSemanticsNode().config.let { SemanticsProperties.Disabled in it && SemanticsProperties.Selected !in it }); toca("lote-todas"); assertEquals("1 elegida", texto("lote-cuantas"))
            assertEquals("{roto", File(PhotoProjects.dir(b.id), PhotoProjects.FILE).readText()) }
    }

    /** Las capas de cada una (AllEdit) también salen al exportar varias. */
    @Test fun exportarVariasConCapas() {
        val verde = com.allthis.ios.data.PhotoLayers.page(4, 3).let { b -> b.plus(com.allthis.ios.data.Designs.shape(b, com.allthis.ios.data.DesignShape.RECT).copy(x = 1024f, y = 768f, w = 900f, h = 700f, color = 0xFF00FF00)) }
        val a = nueva(1, PhotoEdit(layers = verde)); val b = nueva(2)
        en(Screen.PhotoEditor) { espera("editor-proyecto-${a.id}"); elige(a, b); toca("lote-exportar"); toca("lote-a-fotos"); espera("editor-exportada") }
        val verdes = MediaSave.saved.map { (f, _) -> ImageIO.read(ByteArrayInputStream(f)).let { it.getRGB(it.width / 2, it.height / 2) } }.count { ((it shr 8) and 255) > 240 && ((it shr 16) and 255) < 25 && (it and 255) < 25 }
        assertEquals(2, MediaSave.saved.size); assertEquals(1, verdes)
    }

    @Test fun exportarVarias() {
        val a = nueva(1, look); val b = nueva(2, PhotoEdit(turns = 1)); val c = nueva(3)
        en(Screen.PhotoEditor) {
            espera("editor-proyecto-${a.id}"); elige(a, b, c); File(PhotoProjects.original(c)).appendBytes(byteArrayOf(1)); toca("lote-exportar"); toca("lote-a-fotos"); val t = texto("editor-exportada")
            assertTrue("2 fotos" in t && "No se ha podido con 1 foto. Ficticia 3" in t, t); assertEquals(2, MediaSave.saved.size); assertEquals(1, ahora(a).exports.size); assertEquals(1, ahora(b).exports.size); assertEquals(0, ahora(c).exports.size)
            assertEquals(ahora(b).exports[0].let { it.height to it.width }, ahora(a).exports[0].let { it.width to it.height }, "cada una con su giro"); assertTrue(AppDisk.list(AppDisk.temp()).none { "AllThis-Ficticia" in it.path }, "no quedan temporales")
        }
    }

    @Test fun siFallaTodoSeDiceYSePuedeReintentarOCancelar() {
        val a = nueva(1); val b = nueva(2)
        en(Screen.PhotoEditor) {
            espera("editor-proyecto-${a.id}"); elige(a, b); PhotoEngine.failWith = "Fallo de prueba."; toca("lote-exportar"); toca("lote-a-fotos"); assertTrue("No se ha podido con 2 fotos" in texto("editor-exportar-fallo"))
            PhotoEngine.failWith = null; toca("editor-exportar-reintentar"); espera("editor-exportada"); assertEquals(2, MediaSave.saved.size)
            PhotoEngine.wait = { Thread.sleep(400) }; elige(a, b); toca("lote-exportar"); toca("lote-a-fotos"); toca("editor-cancelar"); espera("editor-exportar-fallo"); PhotoEngine.wait = {}; Thread.sleep(1200); waitForIdle(); assertEquals(2, MediaSave.saved.size, "cancelada, no guarda nada"); assertTrue(AppDisk.list(AppDisk.temp()).none { "AllThis-Ficticia" in it.path })
        }
    }

    /** Sin pantalla, con un hilo que hace de hilo de la interfaz. */
    private fun hilo(block: suspend (CoroutineContext) -> Unit) = newSingleThreadContext("interfaz").use { h -> runBlocking(h) { block(h) } }
    private suspend fun hasta(que: String, c: () -> Boolean) = withTimeoutOrNull(20_000) { while (!c()) delay(5) } ?: throw AssertionError("No llega: $que")
    private suspend fun lote() = hasta("fin del lote") { !PhotoLots.state.value.working }
    private suspend fun fin(): ExportState { hasta("fin de la exportación") { !PhotoExporter.busy }; return PhotoExporter.states.value.getValue(PhotoLots.EXPORT) }
    private fun pide(vararg p: PhotoProject, fotos: Boolean = true) = BatchRequest(p.map { it.id }, fotos, ExportSize.FULL, ExportQuality.HIGH)

    @Test fun ajustesYExportacionesALaVezNoSePisan() = hilo { ui ->
        val l = (1..25).map { nueva(it) }
        PhotoLots.dress(l.map { it.id }, look, ui); val made = ExportResult("x", 4, 3, 10, null)
        l.forEach { PhotoExporter.record(it.id, made); yield() }; lote()
        l.forEach { p -> assertEquals(look, ahora(p).history.current); assertEquals(1, ahora(p).exports.size) }
    }

    @Test fun siDeshacerFallaSePuedeReintentarYRepetirNoLoBorra() = hilo { ui ->
        val a = nueva(1); val b = nueva(2); val ids = listOf(a.id, b.id)
        PhotoLots.dress(ids, look, ui); lote(); PhotoLots.dress(ids, look, ui); lote(); assertEquals("2 fotos ya los tenían.", PhotoLots.state.value.message); assertEquals(ids.toSet(), PhotoLots.state.value.undo.keys)
        val f = File(PhotoProjects.dir(b.id), PhotoProjects.FILE); val bien = f.readText(); f.writeText("{roto")
        PhotoLots.undo(ui); lote(); assertEquals(PhotoEdit(), ahora(a).history.current); assertEquals(setOf(b.id), PhotoLots.state.value.undo.keys); f.writeText(bien)
        PhotoLots.undo(ui); lote(); assertEquals(PhotoEdit(), ahora(b).history.current); assertEquals("1 foto como antes.", PhotoLots.state.value.message); assertTrue(PhotoLots.state.value.undo.isEmpty())
    }

    @Test fun loCambiadoMientrasSeExportaSeAvisaYNoSeMezcla() = hilo { ui ->
        val a = nueva(1); val b = nueva(2); PhotoEngine.wait = { Thread.sleep(250) }
        PhotoLots.export(pide(a, b), ui); delay(50); PhotoLots.dress(listOf(b.id), PhotoEdit(turns = 1, filter = "byn"), ui); val s = fin(); lote()
        assertTrue(s is ExportState.Done && "No lleva los cambios" in s.text, "$s"); assertEquals("byn", ahora(b).history.current.filter)
        val gris = ImageIO.read(ByteArrayInputStream(MediaSave.saved[1].first)).getRGB(20, 20).let { ((it shr 16) and 255) - ((it shr 8) and 255) }; assertTrue(gris > 80, "la segunda sale como estaba al empezar: $gris")
        // Con la exportación ya terminada, «guardadas» daría a entender que llevan lo nuevo.
        PhotoLots.dress(listOf(a.id), look, ui); lote(); assertNull(PhotoExporter.states.value[PhotoLots.EXPORT])
    }

    @Test fun loBorradoAMitadNiSeGuardaNiSeCuentaComoFallo() = hilo { ui ->
        val a = nueva(1); val b = nueva(2); val c = nueva(3); PhotoEngine.wait = { Thread.sleep(150) }
        PhotoLots.export(pide(a, b, c), ui); hasta("segunda") { "2 de 3" in (PhotoExporter.states.value[PhotoLots.EXPORT] as? ExportState.Working)?.text.orEmpty() }; PhotoShelf.delete(a.id, ui); PhotoShelf.delete(c.id, ui)
        val s = fin(); assertTrue(s is ExportState.Done && "1 foto ·" in s.text && "No se ha podido" !in s.text, "$s"); assertEquals(1, MediaSave.saved.size); assertEquals(1, ahora(b).exports.size); hasta("borradas") { PhotoShelf.state.value.deleting.isEmpty() }; assertEquals(listOf(b.id), PhotoProjects.list().map { it.id })
        // Y si se borra cuando ya se están guardando, las que faltan tampoco se guardan.
        PhotoEngine.wait = {}; MediaSave.saved.clear(); val d = nueva(4); val e = nueva(5); MediaSave.onSave = { MediaSave.onSave = {}; PhotoShelf.delete(e.id, ui) }
        PhotoLots.export(pide(d, e), ui); val t = fin(); assertTrue(t is ExportState.Done && "1 foto ·" in t.text, "$t"); assertEquals(1, MediaSave.saved.size); assertTrue(AppDisk.list(AppDisk.temp()).none { "AllThis-Ficticia" in it.path })
    }

    @Test fun borrarMientrasSePonenAjustesNoDejaCarpeta() = hilo { ui ->
        val l = (1..12).map { nueva(it) }; PhotoLots.dress(l.map { it.id }, look, ui); l.forEach { PhotoShelf.delete(it.id, ui); yield() }; lote(); hasta("borradas") { PhotoShelf.state.value.deleting.isEmpty() }
        assertTrue(PhotoProjects.list().isEmpty(), "${PhotoProjects.list()}"); assertTrue(PhotoLots.state.value.message.let { it == null || "Ajustes puestos" in it && "No se ha podido" !in it }, "${PhotoLots.state.value}"); assertTrue(PhotoLots.state.value.undo.isEmpty())
    }

    @Test fun siSeBorranTodasNoQuedaUnAvisoVacio() = hilo { ui ->
        val a = nueva(1); val b = nueva(2); PhotoEngine.wait = { Thread.sleep(400) }; PhotoLots.export(pide(b), ui); delay(100); PhotoLots.dress(listOf(a.id), look, ui); PhotoShelf.delete(a.id, ui); lote(); fin()
        assertNull(PhotoLots.state.value.message); assertTrue(PhotoLots.state.value.undo.isEmpty())
    }

    @Test fun editarYVolverAlMismoAspectoTambienEsEditar() = hilo { ui ->
        val a = nueva(1); val b = nueva(2); PhotoLots.dress(listOf(a.id, b.id), look, ui); lote()
        ahora(a).let { PhotoProjects.save(it.copy(history = it.history.push(PhotoEdit(filter = "byn")).push(look))).getOrThrow() }
        // Un cambio deshecho a mano deja la foto como la dejó el lote.
        ahora(b).let { PhotoProjects.save(it.copy(history = it.history.push(PhotoEdit(filter = "byn")).undo())).getOrThrow() }
        PhotoLots.undo(ui); lote(); assertEquals("1 foto como antes. 1 foto no cambia: la has editado después.", PhotoLots.state.value.message); assertEquals(look, ahora(a).history.current); assertEquals(PhotoEdit(), ahora(b).history.current)
    }

    @Test fun loCambiadoAntesDeCompartirTambienSeAvisa() = hilo { ui ->
        val a = nueva(1); val b = nueva(2); PhotoLots.export(pide(a, b, fotos = false), ui); val s = fin(); assertTrue(s is ExportState.Ready && "No lleva" !in s.text, "$s")
        repeat(2) { n -> PhotoLots.dress(listOf(a.id), PhotoEdit(exposure = 0.1f + n), ui); lote() }
        val t = PhotoExporter.states.value[PhotoLots.EXPORT] as ExportState.Ready; assertEquals(2, t.text.split("No lleva los cambios").size, t.text); assertEquals(2, t.paths.count { File(it).exists() })
    }

    @Test fun loQueQuedoSinGuardarTambienSeExporta() = hilo { ui ->
        val a = nueva(1); PhotoProjects.keepUnsaved(a.copy(history = a.history.push(PhotoEdit(turns = 1)))); PhotoLots.export(pide(a), ui); assertTrue(fin() is ExportState.Done)
        assertEquals(300 to 400, ahora(a).exports.single().let { it.width to it.height })
    }

    @Test fun siFotosFallaAMitadSeDiceTodo() = hilo { ui ->
        val a = nueva(1); val b = nueva(2); val c = nueva(3); File(PhotoProjects.original(a)).appendBytes(byteArrayOf(1)); MediaSave.room = 1
        PhotoLots.export(pide(a, b, c), ui); val s = fin(); assertTrue(s is ExportState.Failed && "La primera de 2 sí está" in s.text && "No se ha podido con 1 foto. Ficticia 1" in s.text, "$s")
        assertEquals(listOf(0, 1, 0), listOf(a, b, c).map { ahora(it).exports.size })
    }

    @Test fun conElEditorAbiertoLaExportacionSeApuntaYNoSePierde() { val a = nueva(1); val b = nueva(2)
        en(Screen.PhotoEditor) { espera("editor-proyecto-${a.id}"); elige(a, b); PhotoEngine.wait = { if ("AllThis-" in it) Thread.sleep(600) }; toca("lote-exportar"); toca("lote-a-fotos"); toca("editor-proyecto-${a.id}"); espera("editor-vista")
            waitUntil(timeoutMillis = 15_000) { MediaSave.saved.size == 2 && !PhotoExporter.busy }; PhotoEngine.wait = {}; toca("editor-grupo-efectos"); toca("editor-filtro-byn"); waitForIdle(); assertEquals("byn", ahora(a).history.current.filter); assertEquals(1, ahora(a).exports.size) }
    }

    @Test fun deshacerSigueAhiTrasMirarUnaFoto() { val a = nueva(1); val b = nueva(2); PhotoLooks.copy(look)
        en(Screen.PhotoEditor) { espera("editor-proyecto-${a.id}"); elige(a, b); toca("lote-ajustes"); toca("lote-ajustes-copiados"); espera("lote-deshacer")
            toca("editor-proyecto-${a.id}"); espera("editor-vista"); toca("editor-grupo-efectos"); toca("editor-filtro-byn"); toca("editor-volver"); toca("lote-deshacer")
            waitUntil(timeoutMillis = 15_000) { "como antes" in mensaje() }; assertEquals("1 foto como antes. 1 foto no cambia: la has editado después.", mensaje()); toca("lote-cerrar"); assertTrue(onAllNodesWithTag("lote-aviso").fetchSemanticsNodes().isEmpty()) }
    }

    @Test fun elAvisoSeVeConLaListaBajada() { val l = (1..14).map { nueva(it) }
        en(Screen.PhotoEditor, 320, 568) { espera("lote-elegir"); elige(l[1], l[0]); PhotoEngine.wait = { if ("AllThis-" in it) Thread.sleep(500) }; toca("lote-exportar"); toca("lote-compartir"); espera("editor-cancelar"); assertTrue(onAllNodesWithTag("lote-elegir").fetchSemanticsNodes().isEmpty(), "la lista sigue abajo")
            waitUntil(timeoutMillis = 15_000) { Device.sharedMany.size == 2 }; assertTrue(Device.sharedMany.all { File(it).exists() }); espera("editor-exportada") }
    }

    @Test fun canceladaSeOlvidaYReintentarSeApagaSiHayOtra() { val a = nueva(1); val b = nueva(2)
        en(Screen.PhotoEditor) { espera("editor-proyecto-${a.id}"); elige(a, b); PhotoEngine.failWith = "Fallo de prueba."; toca("lote-exportar"); toca("lote-a-fotos"); espera("editor-exportar-fallo"); PhotoEngine.failWith = null
            // Eligiendo, el aviso de antes deja sitio a las fotos; al terminar vuelve.
            toca("lote-elegir"); assertTrue(onAllNodesWithTag("editor-exportar-fallo").fetchSemanticsNodes().isEmpty()); toca("lote-elegir"); espera("editor-exportar-fallo")
            PhotoEngine.wait = { if ("AllThis-" in it) Thread.sleep(1500) }; toca("editor-proyecto-${a.id}"); espera("editor-vista"); toca("editor-grupo-exportar"); toca("editor-a-fotos"); toca("editor-volver"); espera("editor-exportar-reintentar"); onNodeWithTag("editor-exportar-reintentar").assertIsNotEnabled(); espera("editor-exportando-otro")
            waitUntil(timeoutMillis = 15_000) { !PhotoExporter.busy }; onNodeWithTag("editor-exportar-reintentar").assertIsEnabled(); toca("editor-exportar-reintentar"); toca("editor-cancelar"); espera("editor-exportar-fallo"); PhotoEngine.wait = {}
            toca("editor-proyecto-${a.id}"); espera("editor-vista"); toca("editor-volver"); espera("editor-proyecto-${a.id}"); assertTrue(onAllNodesWithTag("editor-exportar-fallo").fetchSemanticsNodes().isEmpty()) }
    }

    @Test fun conElArchivoIlegibleSeDiceYSeReintenta() { val a = nueva(1, look); PhotoLooks.add("Playa", look).getOrThrow(); val bien = archivo().readText(); archivo().writeText("{roto")
        en(Screen.PhotoProject(a.id)) { espera("editor-vista"); toca("editor-grupo-efectos"); toca("editor-efecto-looks"); espera("editor-ajustes-problema"); onNodeWithTag("editor-ajustes-guardar").assertIsNotEnabled(); toca("editor-ajustes-copiar"); assertTrue("Copiados" in texto("editor-ajustes-aviso"))
            archivo().writeText(bien); toca("editor-ajustes-reintentar"); espera("editor-ajustes-1"); onNodeWithTag("editor-ajustes-guardar").assertIsEnabled(); assertTrue(onAllNodesWithTag("editor-ajustes-problema").fetchSemanticsNodes().isEmpty()) }
    }

    @Test fun elNombreAMediasNoSePierdeSiCambiaLaPantalla() { val a = nueva(1, look); var alto by mutableStateOf(568)
        runSkikoComposeUiTest(Size(320f, 568f), Density(1f)) { val store = Store().apply { update { it.copy(animationsOn = false) } }; setContent { EnHiloInterfaz { Box(Modifier.size(320.dp, alto.dp)) { AllThisIosApp(store, Screen.PhotoProject(a.id)) } } }
            espera("editor-vista"); toca("editor-grupo-efectos"); toca("editor-efecto-looks"); toca("editor-ajustes-guardar"); onNodeWithTag("editor-ajustes-nombre").performTextInput("Atar"); alto = 230; waitForIdle(); onNodeWithTag("editor-ajustes-nombre").performTextInput("decer"); toca("editor-ajustes-nombre-ok"); assertEquals("Atardecer", PhotoLooks.load().getOrThrow().single().name) }
    }

    @Test fun lasMuestrasVanALaEscalaDeLaFotoYNoDejanArchivos() {
        val p = PhotoProject("p1", "x", 4000, 3000, "", 0, 0); val e = PhotoEdit(detail = PhotoDetail(1f, 1f, 0f)); val r = Random(7); val px = IntArray(160 * 160) { r.nextInt(0x1000000) }
        fun pasa(d: DetailMap) = px.copyOf().also { o -> d.run(160, 160, { y, l -> o.copyInto(l, 0, y * 160, y * 160 + 160) }, { y, l -> l.copyInto(o, y * 160, 0, 160) }) }
        val bien = pasa(PhotoGeometry.plan(4000, 3000, e.copy(aspect = "1:1"), 160).detail!!); assertTrue(bien.contentEquals(pasa(samplePlan(160 to 160, p, e).detail!!))); assertTrue(!bien.contentEquals(pasa(PhotoGeometry.plan(160, 160, e).detail!!)))
        val a = nueva(1, look); PhotoLooks.add("Playa", look).getOrThrow()
        en(Screen.PhotoProject(a.id)) { espera("editor-vista"); PhotoEngine.wait = { if ("editor-base" in it) Thread.sleep(700) }; toca("editor-efecto-looks"); Thread.sleep(200); onNodeWithTag("editor-listo").performClick(); waitForIdle(); Thread.sleep(2500); waitForIdle(); assertTrue(AppDisk.list(AppDisk.caches()).none { "editor-base" in it.path }, "queda la base") }
    }

    @Test fun eligiendoNoSeAbreNiSeBorra() { val a = nueva(1)
        en(Screen.PhotoEditor) { espera("editor-proyecto-${a.id}"); elige(a); assertEquals(true, onNodeWithTag("editor-proyecto-${a.id}").fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected)); assertTrue(onAllNodesWithTag("editor-borrar-${a.id}").fetchSemanticsNodes().isEmpty()); onNodeWithTag("lote-ajustes").assertIsEnabled(); toca("lote-elegir"); assertNull(onNodeWithTag("editor-proyecto-${a.id}").fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected)); toca("editor-proyecto-${a.id}"); espera("editor-vista") }
    }

    @Test fun cabeYSeCaptura() {
        val l = (1..4).map { nueva(it, if (it == 2) look else PhotoEdit()) }; PhotoLooks.add("Playa al atardecer", look).getOrThrow(); PhotoLooks.add("Blanco y negro suave", PhotoEdit(filter = "byn", amount = 0.7f)).getOrThrow(); PhotoLooks.copy(look); val mal = mutableListOf<String>()
        fun SkikoComposeUiTest.foto(n: String, dialogo: Boolean = false) { waitForIdle(); Thread.sleep(300); waitForIdle(); val i = (if (dialogo) onNode(isDialog()) else onRoot()).captureToImage(); File(out, "$n.png").writeBytes(Image.makeFromBitmap(i.asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        for ((w, h) in listOf(320 to 568, 430 to 932)) for (f in listOf(1f, 1.5f, 2f)) {
            val n = "${w}_letra${(f * 100).toInt()}"
            en(Screen.PhotoEditor, w, h, f, px = 2f) { elige(l[3])
                for (t in listOf("lote-todas", "lote-ajustes", "lote-exportar", "lote-cuantas")) { val b = onNodeWithTag(t).fetchSemanticsNode(); val r = b.boundsInRoot; if (r.height < b.size.height - 1 || r.width < b.size.width - 1 || (t != "lote-cuantas" && b.size.height < 88)) mal += "$n $t: $r de ${b.size}" }
                foto("lote_$n"); toca("lote-ajustes"); foto("lote_ajustes_$n", true); toca("lote-ajustes-copiados"); mensaje(); foto("lote_aviso_$n"); elige(l[3]); assertTrue(onAllNodesWithTag("lote-aviso").fetchSemanticsNodes().isEmpty()); toca("lote-elegir"); espera("lote-deshacer"); elige(l[3]); toca("lote-exportar"); foto("lote_exportar_$n", true) }
            en(Screen.PhotoProject(l[1].id), w, h, f, px = 2f) { espera("editor-vista"); toca("editor-grupo-efectos"); toca("editor-efecto-looks"); espera("editor-ajustes-1"); foto("ajustes_$n") }
        }
        for (t in IosThemes.all) en(Screen.PhotoEditor, tema = t.key, px = 2f) { espera("editor-proyecto-${l[3].id}"); elige(l[3]); foto("lote_tema_${t.key}") }
        assertTrue(mal.isEmpty(), mal.joinToString("\n"))
    }
}
