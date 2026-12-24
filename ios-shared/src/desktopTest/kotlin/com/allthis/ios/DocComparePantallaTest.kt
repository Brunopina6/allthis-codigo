package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.DocCompare
import com.allthis.ios.data.DocItem
import com.allthis.ios.data.DocPages
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.PageBox
import com.allthis.ios.data.PageInk
import com.allthis.ios.data.PageLine
import com.allthis.ios.data.PageOrigin
import com.allthis.ios.data.PageText
import com.allthis.ios.data.PagedDoc
import com.allthis.ios.data.PagedRead
import com.allthis.ios.data.PdfLock
import com.allthis.ios.data.PdfText
import com.allthis.ios.data.Store
import com.allthis.ios.data.deleteDoc
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Comparar dos versiones: leer, elegir y ver los cambios. En el ordenador las páginas son inventadas; PDFKit solo se prueba en un iPhone. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class DocComparePantallaTest {
    private val out = File("build/capturas-editor").apply { mkdirs() }
    private val viejo = listOf("CONTRATO DE EJEMPLO\nPRIMERA. Objeto. Se alquila la vivienda inventada de la calle Ficticia, número 7.\nSEGUNDA. Renta. La renta mensual será de 850,00 € y se paga en los primeros cinco días.",
        "TERCERA. Fianza. Se entrega una fianza de 850,00 € al firmar.\nCUARTA. Obras. La parte arrendataria podrá hacer obras menores si avisa.\nPague en ES91 2100 0418 4502 0005 1332.")
    private val nuevo = listOf(viejo[0].replace("850,00", "900,00"), viejo[1].replace("podrá", "no podrá").replace("ES91 2100 0418 4502 0005 1332", "ES66 2100 0418 4012 3456 7891") + "\nQUINTA. Mascotas. Se admiten animales pequeños siempre que se comunique antes por escrito y se paguen los daños que causen en la casa.")
    private fun hojas(l: List<String>) = PagedDoc(l.mapIndexed { i, t -> PageText(i + 1, PageOrigin.PDF, t.lines().map { PageLine(it) }) })
    private val a = DocItem("a", "Contrato de alquiler", "a.pdf", "Documentos/a.pdf", "application/pdf", sha256 = "aa", category = "Contratos", createdAt = 1_790_000_000_000)
    private val b = a.copy(id = "b", title = "Contrato de alquiler, versión nueva", fileName = "b.pdf", path = "Documentos/b.pdf", sha256 = "bb")
    private val nota = a.copy(id = "t", title = "Notas", fileName = "t.txt", path = "Documentos/t.txt", mime = "text/plain", sha256 = "tt", category = "Otros")
    private val foto = a.copy(id = "f", title = "Foto", fileName = "f.jpg", path = "Documentos/f.jpg", mime = "image/jpeg", sha256 = "ff")
    private var leido = mutableMapOf<String, PagedRead>()
    private lateinit var store: Store

    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-comparar").toFile().path); DocCompare.close(); PdfText.reset(); PdfLock.reset()
        for (d in listOf(a, b, foto)) FileIo.fake[d.path] = byteArrayOf(1); FileIo.fake[nota.path] = "Hola\r\nson 5 €".encodeToByteArray()
        leido = mutableMapOf(a.path to PagedRead.Ok(hojas(viejo)), b.path to PagedRead.Ok(hojas(nuevo))); PdfText.answer = { leido[it] }
    }
    @After fun luego() { PdfText.reset(); PdfLock.reset(); DocCompare.close(); FileIo.fake.clear(); FileIo.picked = emptyList(); FileIo.previewed = null }

    private fun en(s: Screen = Screen.DocCompare("a"), w: Int = 390, alto: Int = 844, letra: Float = 1f, tema: String = "sage", px: Float = 1f, docs: List<DocItem> = listOf(foto, nota, b, a), block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) {
        store = Store().apply { update { it.copy(themeKey = tema, animationsOn = false, docs = docs) } }; setContent { EnHiloInterfaz { AllThisIosApp(store, s) } }; waitForIdle(); block()
    }
    private fun SkikoComposeUiTest.hay(tag: String) = onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.busca(tag: String, en: String = "comparar-lista") { waitUntil(timeoutMillis = 15_000) { hay(tag) || runCatching { onNodeWithTag(en).performScrollToNode(hasTestTag(tag)) }.isSuccess }; runCatching { onNodeWithTag(tag).performScrollTo() }; waitForIdle() }
    private fun SkikoComposeUiTest.toca(tag: String, en: String = "comparar-lista") { busca(tag, en); onNodeWithTag(tag).performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.texto(tag: String) = onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()
    private fun SkikoComposeUiTest.compara() { toca("comparar-con-b"); toca("comparar-nueva-b"); busca("comparar-resumen") }
    private val r get() = DocCompare.state.value.done!!.result

    @Test fun elRecorridoEntero() = en {
        val antes = store.data.value; assertTrue(hay("comparar-con-t") && hay("comparar-con-f") && !hay("comparar-con-a"), "él mismo no"); compara()
        assertEquals("Contrato de alquiler", texto("comparar-anterior")); assertEquals(b.title, texto("comparar-nueva")); assertEquals(4, r.changes.size, r.changes.joinToString("\n")); assertTrue(hay("comparar-ir-VALUES") && hay("comparar-ir-PARTS") && !hay("comparar-ir-MOVED") && !hay("comparar-incompleta") && !hay("comparar-distintos"))
        toca("comparar-ir-PARTS"); busca("comparar-cambio-3"); toca("comparar-ver-0"); assertEquals("Página 1 de 2", texto("comparar-num")); assertTrue("900,00 €" in texto("comparar-marca")); toca("comparar-pag-despues", "comparar-original"); assertTrue(!hay("comparar-marca")); toca("comparar-pag-antes", "comparar-original")
        onNodeWithText("Antes").performClick(); waitForIdle(); assertTrue("850,00 €" in texto("comparar-marca")); toca("comparar-abrir-original", "comparar-original"); assertEquals(a.path, FileIo.previewed)
        // Volver deja la comparación donde estaba, sin leer otra vez; intercambiar, tampoco lee.
        onNode(androidx.compose.ui.test.hasContentDescription("Volver")).performClick(); waitForIdle(); assertTrue(hay("comparar-cambio-0")); toca("comparar-revisado-0"); busca("comparar-quedan"); assertTrue("Quedan 3" in texto("comparar-quedan")); val n = PdfText.reads; toca("comparar-intercambiar"); onNodeWithTag("comparar-seguir").performClick(); waitForIdle(); assertEquals(setOf(0), DocCompare.state.value.checked); toca("comparar-intercambiar"); onNodeWithTag("comparar-dejar").performClick(); waitUntil { DocCompare.state.value.done?.newId == "a" }; waitForIdle(); assertEquals(n, PdfText.reads); assertEquals("Contrato de alquiler", texto("comparar-nueva")); assertTrue(DocCompare.state.value.checked.isEmpty())
        assertEquals(antes, store.data.value, "no se guarda nada"); onNode(androidx.compose.ui.test.hasContentDescription("Volver")).performClick(); waitForIdle(); assertTrue(hay("comparar-con-b")); assertNull(DocCompare.state.value.done)
    }

    @Test fun loAñadidoNoSeBuscaEnLaAnterior() = en { compara(); val i = r.changes.indexOfFirst { it.old == null && "animales" in it.new!!.text }; toca("comparar-ver-$i"); onNodeWithText("Antes").performClick(); waitForIdle(); assertTrue(hay("comparar-no-esta") && !hay("comparar-marca")) }

    /** El botón de un grupo llega a su sitio, aunque haya muchas tarjetas por medio y el resumen salga de la pantalla. */
    @Test fun elResumenLleva() { leido[a.path] = PagedRead.Ok(hojas(listOf(List(15) { "El gasto $it de la casa inventada es de ${100 + it} €." }.joinToString("\n")))); leido[b.path] = PagedRead.Ok(hojas(listOf(List(15) { "El gasto $it de la casa inventada es de ${200 + it} €." }.joinToString("\n") + "\nQUINTA. Mascotas. Se admiten animales pequeños siempre que se comunique antes por escrito y se paguen los daños.")))
        en(docs = List(19) { nota.copy(id = "n$it", title = "Papel $it", sha256 = "n$it") } + b + a) { compara(); busca("comparar-ir-PARTS"); onNodeWithTag("comparar-ir-PARTS").performClick(); waitForIdle(); onNodeWithTag("comparar-cambio-15").assertIsDisplayed(); onNode(androidx.compose.ui.test.hasContentDescription("Volver")).performClick(); waitForIdle(); assertTrue(hay("comparar-archivo"), "elegir empieza por arriba") } }

    /** Al salir de la pantalla por cualquier camino no queda nada leído en la memoria; si solo la tapa el bloqueo, sigue. */
    @Test fun seOlvidaAlSalir() = en(Screen.Documents()) { onNodeWithTag("documentos-lista").performScrollToNode(androidx.compose.ui.test.hasText("Contrato de alquiler")); onNodeWithText("Contrato de alquiler").performClick(); waitForIdle(); toca("comparar-documento", "doc-ficha-lista"); compara(); assertEquals(2, DocCompare.state.value.held.pages.size); toca("comparar-revisado-0")
        val cara = com.allthis.ios.data.Biometrics; val antes = cara.available; cara.available = "Face ID"; cara.succeed = false; runOnIdle { store.update { it.copy(lockedNodes = listOf("files.documents")) }; com.allthis.ios.data.NodeLock.lockAll() }; waitForIdle(); assertTrue(!hay("comparar-lista"), "no se tapa"); assertEquals(setOf(0), DocCompare.state.value.checked); onNode(androidx.compose.ui.test.hasContentDescription("Volver")).performClick(); waitForIdle(); assertTrue(DocCompare.state.value.held.pages.isEmpty() && DocCompare.state.value.done == null, "queda algo"); cara.available = antes; cara.succeed = true }

    @Test fun alVolverSigueLaFicha() = en(Screen.Documents()) { onNodeWithTag("documentos-lista").performScrollToNode(androidx.compose.ui.test.hasText("Contrato de alquiler")); onNodeWithText("Contrato de alquiler").performClick(); waitForIdle(); toca("comparar-documento", "doc-ficha-lista"); onNode(androidx.compose.ui.test.hasContentDescription("Volver")).performClick(); waitForIdle(); assertTrue(hay("doc-ficha-lista")) }

    @Test fun elLimiteDePaginas() { val h = hojas(viejo); leido[b.path] = PagedRead.Ok(h.copy(pages = h.pages + (3..302).map { if (it > DocPages.MAX) PageText(it, PageOrigin.UNREAD, emptyList()) else PageText(it, PageOrigin.PDF, emptyList()) })); en { compara(); onNodeWithText("Las páginas 301 y 302 de la nueva no se han leído: de momento solo se leen las primeras 300.\nAhí puede haber cambios que no salen aquí.").fetchSemanticsNode() } }

    @Test fun loQueOyeVoiceOver() = en { compara(); val i = r.changes.indexOfFirst { it.new?.text == "no" }; busca("comparar-cambio-$i"); onNode(androidx.compose.ui.test.hasContentDescription("no. En la frase: La parte arrendataria no podrá hacer obras menores si avisa.")).fetchSemanticsNode() }

    @Test fun igualesOIncompleta() {
        leido[b.path] = PagedRead.Ok(hojas(viejo)); en { compara(); busca("comparar-nada"); assertEquals("No se han encontrado diferencias en el texto leído.", texto("comparar-nada")); assertTrue(!hay("comparar-incompleta")); busca("comparar-aviso"); assertTrue("consejo legal" in texto("comparar-aviso")) }
        DocCompare.close(); val h = hojas(viejo); leido[b.path] = PagedRead.Ok(h.copy(pages = listOf(h.pages[0], h.pages[1].copy(missing = "una imagen o un dibujo grande")))); en { compara(); assertTrue(hay("comparar-incompleta")); busca("comparar-nada"); assertTrue("parte que se ha leído" in texto("comparar-nada")) }
        DocCompare.close(); leido[b.path] = PagedRead.Ok(h.copy(pages = listOf(h.pages[0], PageText(2, PageOrigin.UNREAD, emptyList())))); en { compara(); assertTrue(hay("comparar-incompleta")); onNodeWithText("La página 2 de la nueva no se ha leído: no se ha encontrado texto en ella.\nAhí puede haber cambios que no salen aquí.").fetchSemanticsNode(); assertTrue(r.changes.all { it.uncertain }); busca("comparar-cambio-0"); onNode(androidx.compose.ui.test.hasContentDescription("Cambio 1 de ${r.changes.size}. No se ha encontrado en la nueva")).fetchSemanticsNode() }
        DocCompare.close(); leido[b.path] = PagedRead.Ok(hojas(listOf("Receta de tarta: harina, huevos y azúcar al gusto."))); en { compara(); busca("comparar-distintos"); toca("comparar-otro"); assertTrue(hay("comparar-con-b")) }
    }

    @Test fun sinTextoRotoOMismoArchivo() {
        leido[b.path] = PagedRead.Ok(PagedDoc(listOf(PageText(1, PageOrigin.UNREAD, emptyList())))); en { toca("comparar-con-b"); toca("comparar-nueva-b"); busca("comparar-mensaje"); assertTrue("escaneo" in texto("comparar-mensaje")) }
        DocCompare.close(); leido.remove(b.path); en { toca("comparar-con-b"); toca("comparar-nueva-b"); busca("comparar-mensaje"); assertTrue("No se pudo abrir" in texto("comparar-mensaje")); toca("comparar-otro"); FileIo.fake.remove(nota.path); toca("comparar-con-t"); toca("comparar-nueva-a"); busca("comparar-mensaje"); assertTrue("no se encuentra" in texto("comparar-mensaje")) }
        DocCompare.close(); en(docs = listOf(a, b.copy(sha256 = "aa"))) { toca("comparar-con-b"); toca("comparar-nueva-b"); busca("comparar-mensaje"); assertEquals(DocCompare.SAME, texto("comparar-mensaje")) }
    }

    @Test fun seCancelaYLoTardioNoCuenta() = en {
        PdfText.hold = true; toca("comparar-con-b"); toca("comparar-nueva-b"); busca("comparar-pagina"); assertEquals("Página 1 de 2", texto("comparar-pagina")); toca("comparar-cancelar"); assertTrue(hay("comparar-nueva-b") && !hay("comparar-trabajando")); PdfText.hold = false; Thread.sleep(200); waitForIdle(); assertNull(DocCompare.state.value.done); assertNull(DocCompare.state.value.work)
        // Se borra uno mientras se lee: no queda nada suyo.
        PdfText.hold = true; toca("comparar-nueva-b"); busca("comparar-trabajando"); runOnIdle { store.deleteDoc("b") }; waitForIdle(); busca("comparar-mensaje"); assertTrue("ya no está" in texto("comparar-mensaje")); PdfText.hold = false; Thread.sleep(200); assertTrue(DocCompare.state.value.held.pages.isEmpty())
        runOnIdle { store.deleteDoc("a") }; waitForIdle(); assertTrue(hay("comparar-sin-documento"))
    }

    @Test fun conContraseña() = en {
        PdfLock.passwordFor = { if (it == b.path) "1234Z" else null }; toca("comparar-con-b"); toca("comparar-nueva-a"); busca("comparar-clave"); assertTrue(DocCompare.state.value.locked == "b" && !DocCompare.state.value.wrong)
        onNodeWithTag("comparar-clave").performTextInput("mala"); toca("comparar-abrir"); waitUntil { DocCompare.state.value.wrong }; waitForIdle(); onNodeWithText("Esa contraseña no lo abre.").fetchSemanticsNode(); onNodeWithTag("comparar-clave").performTextInput("1234z"); toca("comparar-abrir"); busca("comparar-resumen"); assertEquals("a", DocCompare.state.value.done!!.newId, "sigue siendo la que se dijo")
    }

    @Test fun traerDeArchivos() = en {
        val dir = kotlin.io.path.createTempDirectory("allthis-ios-traer").toFile(); fun pon(n: String, t: String) = File(dir, n).apply { writeText(t) }.path
        FileIo.picked = listOf(pon("hoja.docx", "x")); toca("comparar-archivo"); busca("comparar-mensaje"); assertEquals(DocCompare.KINDS, texto("comparar-mensaje")); assertEquals(4, store.data.value.docs.size)
        FileIo.picked = emptyList(); toca("comparar-archivo"); assertNull(DocCompare.state.value.work); FileIo.picked = listOf(pon("dos.txt", "Hola\nson 6 €")); toca("comparar-archivo"); waitUntil(timeoutMillis = 10_000) { DocCompare.state.value.otherId != null }; waitForIdle(); assertEquals(5, store.data.value.docs.size); val id = DocCompare.state.value.otherId!!; busca("comparar-nueva-$id")
        // Varios a la vez: no se elige por la persona.
        toca("comparar-otro"); FileIo.picked = listOf(pon("h1.txt", "a"), pon("h2.txt", "b")); toca("comparar-archivo"); busca("comparar-mensaje"); assertTrue("un solo archivo" in texto("comparar-mensaje")); assertEquals(5, store.data.value.docs.size); assertTrue(listOf("h1.txt", "h2.txt").all { it in com.allthis.ios.data.Device.deleted.joinToString() })
        // Una que llega tarde, con otra comparación ya empezada: ni la quita ni se guarda.
        val turno = DocCompare.state.value.held.turn; toca("comparar-con-b"); val tarde = pon("tarde.txt", "z"); runOnIdle { DocCompare.bring(store, kotlinx.coroutines.Dispatchers.Main, "a", turno, tarde, "tarde.txt", com.allthis.ios.data.DocSource.FILE) }; Thread.sleep(200); waitForIdle(); assertEquals("b", DocCompare.state.value.otherId); assertEquals(5, store.data.value.docs.size); assertTrue(tarde in com.allthis.ios.data.Device.deleted); assertTrue(hay("comparar-tarde"), "y se dice"); toca("comparar-nueva-b"); busca("comparar-resumen"); assertTrue(!DocCompare.state.value.late)
        // Cancelar mientras se guarda: no se guarda.
        runOnIdle { DocCompare.choose(null) }; waitForIdle(); FileIo.picked = listOf(pon("tres.txt", "Hola\nson 7 €")); busca("comparar-archivo"); onNodeWithTag("comparar-archivo").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) { it(); DocCompare.cancel() }; Thread.sleep(300); waitForIdle(); assertEquals(5, store.data.value.docs.size); assertTrue("tres.txt" in com.allthis.ios.data.Device.deleted.joinToString(), "queda la copia temporal")
    }
    @Test fun dosTextos() = en(Screen.DocCompare("t"), docs = listOf(nota, nota.copy(id = "u", path = "Documentos/u.txt", sha256 = "uu"))) { FileIo.fake["Documentos/u.txt"] = "Hola\nson 6 €".encodeToByteArray(); toca("comparar-con-u"); toca("comparar-nueva-u"); busca("comparar-resumen"); assertEquals("5 €" to "6 €", r.changes.single().let { it.old!!.text to it.new!!.text }); toca("comparar-ver-0"); assertTrue(!hay("comparar-num")) }

    @Test fun lasEntradas() {
        en(Screen.Documents("a")) { toca("comparar-documento", "doc-ficha-lista"); assertTrue(hay("comparar-con-b")) }
        // Con cambios sin guardar pregunta, y sigue a comparar.
        DocCompare.close(); en(Screen.Documents("t")) { busca("doc-nombre", "doc-ficha-lista"); onNodeWithTag("doc-nombre").performTextInput("X"); toca("comparar-documento", "doc-ficha-lista"); onNodeWithTag("salir-guardando").performClick(); waitForIdle(); assertTrue(hay("comparar-con-b")); assertTrue("X" in store.data.value.docs.first { it.id == "t" }.title) }
        DocCompare.close(); en(Screen.Documents("f")) { toca("comparar-documento", "doc-ficha-lista"); assertTrue(hay("comparar-con-b")) }
        for ((m, si) in listOf("image/heic" to true, "image/png" to true, "image/tiff" to false, "image/gif" to false, "application/msword" to false)) assertEquals(si, DocCompare.canRead(m), m)
        assertEquals(listOf("files.documents"), screenNodes(Screen.DocCompare("a")))
    }

    /** Una foto contra un PDF: avisa de que se ha leído de una imagen y enseña la otra lectura en su línea. */
    @Test fun unaFoto() { val h = hojas(viejo.take(1)); leido[a.path] = PagedRead.Ok(h); leido[foto.path] = PagedRead.Ok(h.copy(pages = h.pages.map { p -> p.copy(lines = p.lines.map { PageLine(it.text.replace("850,00", "350,00"), picture = true, doubt = if ("850,00" in it.text) it.text else null) }) }))
        en { toca("comparar-con-f"); toca("comparar-nueva-f"); busca("comparar-imagen"); assertTrue("La nueva" in onNodeWithText("La nueva.\nEn una imagen", substring = true).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()); busca("comparar-ver-0"); onNodeWithText("Puede que no sea un cambio.").fetchSemanticsNode(); toca("comparar-ver-0"); assertTrue(hay("comparar-de-imagen")); assertTrue("Otra lectura" in texto("comparar-duda") && "850,00" in texto("comparar-duda")); onNodeWithText("Antes").performClick(); waitForIdle(); assertTrue(!hay("comparar-de-imagen") && !hay("comparar-duda")) }
        DocCompare.close(); leido[foto.path] = PagedRead.Ok(h.copy(pages = h.pages.map { p -> p.copy(lines = p.lines.map { it.copy(picture = true) }) })); en { toca("comparar-con-f"); toca("comparar-nueva-f"); busca("comparar-nada"); onNodeWithText("Eso no asegura que sean iguales: parte se ha leído de una imagen.").fetchSemanticsNode() }
        DocCompare.close(); leido.remove(foto.path); en { toca("comparar-con-f"); toca("comparar-nueva-f"); busca("comparar-mensaje"); assertTrue("No se pudo abrir la imagen" in texto("comparar-mensaje")) } }
    /** Una página que falla no es una página sin texto, y al repetir se vuelve a leer. */
    @Test fun unaPaginaQueFalla() { val h = hojas(viejo); leido[b.path] = PagedRead.Ok(h.copy(pages = listOf(h.pages[0], DocPages.failed(2)))); en { compara(); onNodeWithText("La página 2 de la nueva no se ha podido leer. Prueba a comparar otra vez.\nAhí puede haber cambios que no salen aquí.").fetchSemanticsNode(); val n = PdfText.reads; toca("comparar-intercambiar"); waitUntil { DocCompare.state.value.done?.newId == "a" }; assertEquals(n + 1, PdfText.reads) }
        DocCompare.close(); leido[b.path] = PagedRead.Ok(PagedDoc(listOf(DocPages.failed(1)))); en { toca("comparar-con-b"); toca("comparar-nueva-b"); busca("comparar-mensaje"); assertTrue("Prueba otra vez" in texto("comparar-mensaje")) } }
    @Test fun traerDeLaCamaraODeFotos() = en { val d = com.allthis.ios.data.Device; val f = kotlin.io.path.createTempFile("foto", ".jpg").toFile().apply { writeBytes(byteArrayOf(1, 2, 3)) }
        d.photo = f.path; toca("comparar-foto"); waitUntil(timeoutMillis = 10_000) { DocCompare.state.value.otherId != null }; waitForIdle(); store.data.value.docs.first { it.id == DocCompare.state.value.otherId }.let { assertTrue(it.title.startsWith("Otra versión") && it.mime == "image/jpeg" && it.source == com.allthis.ios.data.DocSource.PHOTO, "$it") }; assertTrue(f.path in d.deleted); d.photo = null
        busca("comparar-otro"); toca("comparar-otro"); toca("comparar-foto"); assertNull(DocCompare.state.value.work, "se ha cerrado sin elegir"); assertNull(DocCompare.state.value.otherId) }

    /** Una foto de iCloud: se ve que se espera. Si al llegar la pantalla está libre, vale; si no, no quita nada y se dice; si ya se ha salido, se borra. */
    @Test fun laFotoQueTarda() { val d = com.allthis.ios.data.Device; val llega = mutableListOf<() -> Unit>(); fun f(n: Int) = kotlin.io.path.createTempFile("foto", ".jpg").toFile().apply { writeBytes(byteArrayOf(9, n.toByte())) }.path
        try { d.slowPhoto = { llega += it }; d.photo = f(1)
            en { toca("comparar-foto"); assertTrue(hay("comparar-esperando")); toca("comparar-foto"); assertEquals(1, llega.size, "una cada vez"); toca("comparar-con-b"); toca("comparar-otro"); assertTrue(hay("comparar-esperando"), "al volver se sigue esperando"); toca("comparar-foto"); assertEquals(1, llega.size); runOnIdle { llega.removeAt(0)() }; waitUntil(timeoutMillis = 10_000) { DocCompare.state.value.otherId != null }; waitForIdle(); assertEquals(5, store.data.value.docs.size); assertTrue(!hay("comparar-esperando") && !hay("comparar-tarde"))
                toca("comparar-otro"); val p = f(2); d.photo = p; toca("comparar-foto"); toca("comparar-con-b"); runOnIdle { llega.removeAt(0)() }; waitForIdle(); assertEquals("b", DocCompare.state.value.otherId); assertTrue(hay("comparar-tarde") && p in d.deleted); assertEquals(5, store.data.value.docs.size); toca("comparar-otro"); assertTrue(!hay("comparar-tarde"))
                val q = f(3); d.photo = q; toca("comparar-foto"); runOnIdle { DocCompare.close(); DocCompare.open("t"); llega.removeAt(0)() }; waitForIdle(); assertTrue(q in d.deleted && DocCompare.state.value.late, "en otro documento, también se dice"); assertEquals(5, store.data.value.docs.size)
                val r = f(4); d.photo = r; runOnIdle { DocCompare.close(); DocCompare.open("a") }; toca("comparar-foto"); runOnIdle { DocCompare.close(); llega.removeAt(0)() }; assertTrue(r in d.deleted && !DocCompare.state.value.late) }
        } finally { d.slowPhoto = null; d.photo = null } }

    // --- La página tal como es ---
    /** Una hoja inventada, con cada línea en su caja. */
    private fun enHoja(d: PagedDoc) = d.copy(pages = d.pages.map { p -> p.copy(lines = p.lines.mapIndexed { i, l -> l.copy(box = PageBox(0.1f, 0.1f + i * 0.06f, 0.8f, 0.03f)) }) })
    private fun dibuja(d: PagedDoc, n: Int): ByteArray { val i = java.awt.image.BufferedImage(1240, 1754, java.awt.image.BufferedImage.TYPE_INT_RGB); val g = i.createGraphics(); g.color = java.awt.Color.WHITE; g.fillRect(0, 0, 1240, 1754); g.color = java.awt.Color.BLACK; g.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        for (l in d.pages[n - 1].lines) l.box?.let { b -> val f = java.awt.Font("SansSerif", 0, 30); g.font = f.deriveFont(minOf(30f, 30f * b.width * 1240 / g.getFontMetrics(f).stringWidth(l.text))); g.drawString(l.text, b.left * 1240, (b.top + b.height * 0.75f) * 1754) }; g.dispose(); return java.io.ByteArrayOutputStream().also { javax.imageio.ImageIO.write(i, "png", it) }.toByteArray() }
    private fun conPaginas() { val h = mapOf(a.path to enHoja(hojas(viejo)), b.path to enHoja(hojas(nuevo))); h.forEach { (k, v) -> leido[k] = PagedRead.Ok(v) }; PdfText.pages = { p, n, _ -> h[p]?.let { dibuja(it, n) } } }
    private fun SkikoComposeUiTest.dice(tag: String) = onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.ContentDescription].joinToString()
    private fun SkikoComposeUiTest.llega(tag: String) { waitUntil(timeoutMillis = 15_000) { hay(tag) }; waitForIdle() }
    /** Dónde cae la marca, de 0 a 1 dentro de la página que se ve; null si no se ve. */
    private fun SkikoComposeUiTest.marca(): Pair<Float, Float>? { val i = onNodeWithTag("comparar-pagina-imagen").captureToImage(); val m = i.toPixelMap(); var n = 0; var sx = 0L; var sy = 0L
        for (y in 0 until i.height) for (x in 0 until i.width) { val c = m[x, y]; if (kotlin.math.abs(c.red - 0x1B / 255f) < 0.03f && kotlin.math.abs(c.green - 0x6B / 255f) < 0.03f && kotlin.math.abs(c.blue - 0x43 / 255f) < 0.03f) { n++; sx += x; sy += y } }; return if (n < 20) null else sx.toFloat() / n / i.width to sy.toFloat() / n / i.height }

    @Test fun laPaginaConSuMarca() { conPaginas(); en { compara(); toca("comparar-ver-0"); assertTrue(hay("comparar-original") && !hay("comparar-pagina-imagen"), "de entrada, el texto"); onNodeWithText("Página").performClick(); llega("comparar-pagina-imagen")
        assertTrue("El cambio está marcado" in dice("comparar-pagina-imagen") && "elige Texto" in dice("comparar-pagina-imagen")); val inicio = marca()!!; assertTrue(inicio.first in 0.4f..0.6f && inicio.second in 0.15f..0.7f, "a la vista: $inicio")
        fun vuelve() { onNodeWithTag("comparar-ir-al-cambio").performClick(); waitForIdle(); val m = marca()!!; assertTrue(kotlin.math.abs(m.first - inicio.first) < 0.01f && kotlin.math.abs(m.second - inicio.second) < 0.01f, "$m $inicio") }
        // Ampliar y alejar, y volver al cambio.
        repeat(6) { onNodeWithTag("comparar-alejar").performClick(); waitForIdle() }; onNodeWithTag("comparar-alejar").assertIsNotEnabled(); assertTrue(marca() != inicio); repeat(9) { if (runCatching { onNodeWithTag("comparar-acercar").assertIsEnabled() }.isSuccess) onNodeWithTag("comparar-acercar").performClick(); waitForIdle() }; onNodeWithTag("comparar-acercar").assertIsNotEnabled(); vuelve()
        // Con los dedos: dos veces la aleja entera, y arrastrar la mueve.
        onNodeWithTag("comparar-pagina-imagen").performTouchInput { doubleClick() }; waitForIdle(); onNodeWithTag("comparar-alejar").assertIsNotEnabled(); vuelve(); onNodeWithTag("comparar-acercar").performClick(); waitForIdle(); val antes = marca(); onNodeWithTag("comparar-pagina-imagen").performTouchInput { down(center); repeat(8) { moveBy(androidx.compose.ui.geometry.Offset(0f, 12f)) }; up() }; waitForIdle(); assertTrue(marca() != antes)
        // La otra página no lleva marca; la otra versión, la suya. Al volver y mirar otro cambio, sigue en la página.
        toca("comparar-pag-despues", "comparar-lado"); llega("comparar-pagina-imagen"); assertNull(marca()); assertTrue("marcado" !in dice("comparar-pagina-imagen") && !hay("comparar-ir-al-cambio") && !hay("comparar-sin-sitio")); onNodeWithText("Antes").performClick(); waitForIdle(); llega("comparar-pagina-imagen"); assertTrue(marca() != null && "Página 1 de «Contrato de alquiler»" in dice("comparar-pagina-imagen"))
        onNode(androidx.compose.ui.test.hasContentDescription("Volver")).performClick(); waitForIdle(); val i = r.changes.indexOfFirst { it.old == null && "animales" in it.new!!.text }; toca("comparar-ver-$i"); llega("comparar-pagina-imagen"); assertTrue(marca() != null); onNodeWithText("Antes").performClick(); waitForIdle(); llega("comparar-pagina-imagen"); assertTrue(hay("comparar-no-esta") && marca() == null); onNodeWithText("Texto").performClick(); waitForIdle(); assertTrue(hay("comparar-original")) } }
    @Test fun laPaginaQueNoSePuede() { conPaginas(); val bien = PdfText.pages!!; val claves = mutableListOf<List<String>>(); PdfText.pages = { _, _, k -> claves += k; null }; PdfLock.passwordFor = { if (it == a.path) "1234Z" else null }
        en { toca("comparar-con-b"); toca("comparar-nueva-b"); busca("comparar-clave"); onNodeWithTag("comparar-clave").performTextInput("1234Z"); toca("comparar-abrir"); busca("comparar-resumen"); toca("comparar-ver-0"); onNodeWithText("Página").performClick(); llega("comparar-pagina-fallo"); onNodeWithText("Antes").performClick(); waitForIdle(); llega("comparar-pagina-fallo"); assertTrue("1234Z" in claves.last(), "con su contraseña"); PdfText.pages = bien; onNodeWithTag("comparar-pagina-repetir").performClick(); llega("comparar-pagina-imagen") }
        // Sin saber dónde cae, se dice.
        DocCompare.close(); PdfLock.reset(); leido[b.path] = PagedRead.Ok(hojas(nuevo)); en { compara(); toca("comparar-ver-0"); onNodeWithText("Página").performClick(); llega("comparar-pagina-imagen"); assertTrue(hay("comparar-sin-sitio") && !hay("comparar-ir-al-cambio") && marca() == null) } }
    /** Lo que la vista de texto avisa, la de página también. */
    @Test fun laPaginaTambienAvisa() {
        fun con(cambia: (PagedDoc) -> PagedDoc, mira: SkikoComposeUiTest.() -> Unit) { DocCompare.close(); conPaginas(); leido[b.path] = PagedRead.Ok(cambia(enHoja(hojas(nuevo)))); en { compara(); val i = r.changes.indexOfFirst { it.new != null && it.old != null }; toca("comparar-ver-$i"); onNodeWithText("Página").performClick(); llega("comparar-pagina-imagen"); mira() } }
        fun PagedDoc.lineas(f: (PageLine) -> PageLine) = copy(pages = pages.map { p -> p.copy(lines = p.lines.map(f)) })
        con({ it }) { for (t in listOf("sin-leer", "falta", "de-imagen", "duda", "sin-sitio", "fuera", "aproximado", "varias-paginas", "repetida")) assertTrue(!hay("comparar-$t"), t) }
        con({ d -> d.lineas { it.copy(picture = true, doubt = "otra cosa", rough = true) } }) { assertTrue(hay("comparar-de-imagen") && hay("comparar-aproximado")); assertEquals("Otra lectura: «otra cosa»", texto("comparar-duda")) }
        con({ d -> d.copy(pages = d.pages.map { it.copy(missing = "una imagen") }) }) { assertEquals("Tiene una imagen que no se ha leído: ahí puede haber cambios sin marcar.", texto("comparar-falta")) }
        con({ d -> d.lineas { it.copy(box = it.box!!.copy(left = -0.9f)) } }) { assertEquals("El cambio está fuera de los bordes de la hoja, donde no se ve.", texto("comparar-fuera")); assertTrue(marca() == null && !hay("comparar-ir-al-cambio") && "marcad" !in dice("comparar-pagina-imagen")) }
        // Una página sin leer que tampoco se puede enseñar: no se ofrece un texto que no hay.
        DocCompare.close(); conPaginas(); leido[b.path] = PagedRead.Ok(enHoja(hojas(nuevo)).let { d -> d.copy(pages = d.pages + DocPages.failed(3)) }); PdfText.pages = { _, _, _ -> null }; en { compara(); toca("comparar-ver-0"); onNodeWithText("Página").performClick(); llega("comparar-pagina-fallo"); val con = texto("comparar-pagina-fallo"); repeat(2) { toca("comparar-pag-despues", "comparar-pagina") }; llega("comparar-pagina-fallo"); waitUntil(timeoutMillis = 15_000) { hay("comparar-sin-leer") && hay("comparar-pagina-fallo") }; assertTrue("leerla" in con && "leerla" !in texto("comparar-pagina-fallo")) }
        con({ d -> val hoja = PdfText.pages!!; PdfText.pages = { p, _, k -> hoja(p, 1, k) }; d.copy(pages = d.pages + DocPages.failed(3)) }) { val n = r.new.pages.size; repeat(n - 1) { toca("comparar-pag-despues", "comparar-pagina") }; llega("comparar-pagina-imagen"); assertEquals("Esta página no se ha leído. Aquí puede haber cambios sin marcar.", texto("comparar-sin-leer")); assertTrue("elige Texto" !in dice("comparar-pagina-imagen") && "no se ha leído" in dice("comparar-pagina-imagen")) }
    }
    /** De una fila leída a trozos se marca cada uno, y no lo de en medio, que puede estar sin leer. */
    @Test fun seMarcaCadaTrozo() { conPaginas(); leido[b.path] = PagedRead.Ok(enHoja(hojas(nuevo)).let { d -> d.copy(pages = d.pages.map { p -> p.copy(lines = p.lines.map { l -> val x = l.box!!; l.copy(parts = listOf(x.copy(width = 0.2f), x.copy(left = 0.7f, width = 0.2f))) }) }) })
        en { compara(); toca("comparar-ver-0"); onNodeWithText("Página").performClick(); llega("comparar-pagina-imagen"); val i = onNodeWithTag("comparar-pagina-imagen").captureToImage(); val m = i.toPixelMap()
            fun raya(x: Int, y: Int) = m[x, y].let { c -> kotlin.math.abs(c.red - 0x1B / 255f) < 0.03f && kotlin.math.abs(c.green - 0x6B / 255f) < 0.03f }
            // El borde de arriba de cada marca es una raya larga; en el hueco no hay ninguna.
            val y = (0 until i.height).maxBy { y -> (0 until i.width).count { raya(it, y) } }; val en = (0 until i.width).filter { raya(it, y) }; assertTrue(en.size > 60, "$en"); val hueco = en.zipWithNext { a, b -> b - a }.max(); assertTrue(hueco > i.width / 3, "$hueco de ${i.width}"); assertTrue(en.any { it < i.width / 3 } && en.any { it > i.width * 2 / 3 }) } }
    /** Un cambio que sigue en otra página no está marcado entero en ninguna de las dos. */
    @Test fun unCambioDeDosPaginas() { conPaginas(); val h = enHoja(hojas(listOf(viejo[0] + "\nQUINTA. Mascotas. Se admiten animales pequeños siempre que se comunique antes por escrito", "y se paguen los daños que causen en la casa, hasta 300 €.\n" + viejo[1]))); leido[b.path] = PagedRead.Ok(h); PdfText.pages = { _, n, _ -> dibuja(h, n) }
        en { compara(); val i = r.changes.indexOfFirst { c -> c.new?.spot?.let { it.page != it.endPage } == true }; toca("comparar-ver-$i"); onNodeWithText("Página").performClick()
            repeat(2) { n -> llega("comparar-pagina-imagen"); assertEquals("El cambio ocupa las páginas 1 a 2: aquí solo está una parte.", texto("comparar-varias-paginas")); assertTrue("Una parte del cambio está marcada" in dice("comparar-pagina-imagen") && marca() != null, "$n"); if (n == 0) toca("comparar-pag-despues", "comparar-pagina") } }
        // Lo de la segunda página, fuera de la hoja o sin sitio: se dice de esa parte, no del cambio entero.
        for ((x, tag) in listOf<Pair<(PageBox) -> PageBox?, String>>({ b: PageBox -> b.copy(left = 1.02f) } to "comparar-fuera", { _: PageBox -> null } to "comparar-sin-sitio")) { DocCompare.close(); leido[b.path] = PagedRead.Ok(h.copy(pages = listOf(h.pages[0], h.pages[1].let { p -> p.copy(lines = p.lines.map { it.copy(box = x(it.box!!)) }) })))
            en { compara(); val i = r.changes.indexOfFirst { c -> c.new?.spot?.let { it.page != it.endPage } == true }; toca("comparar-ver-$i"); onNodeWithText("Página").performClick(); llega("comparar-pagina-imagen"); assertTrue(!hay(tag)); toca("comparar-pag-despues", "comparar-pagina"); llega("comparar-pagina-imagen"); assertTrue("lo que hay en esta página" in texto(tag) && marca() == null, tag) } } }
    /** Un pie que falta en una página: la marca cae en otra, que es igual, y se dice; en las dos vistas. */
    @Test fun unPieQueSeRepite() { val hoja = { pie: (Int) -> String -> enHoja(hojas(List(5) { "Apartado ${"abcde"[it]} del contrato inventado, con su propio texto número ${it + 10}.\nOtra frase cualquiera de la hoja ${"abcde"[it]}." + pie(it + 1) })) }; val v = hoja { "\nContrato inventado de la casa" }; val n = hoja { if (it == 4) "" else "\nContrato inventado de la casa" }
        leido[a.path] = PagedRead.Ok(v); leido[b.path] = PagedRead.Ok(n); PdfText.pages = { p, k, _ -> dibuja(if (p == a.path) v else n, k) }
        en { compara(); assertTrue(r.changes.single().repeated); toca("comparar-ver-0"); assertTrue("Solo se marca una de las veces que sale." in texto("comparar-repetida") && "Aquí está el cambio" !in dice("comparar-marca")); onNodeWithText("Página").performClick(); llega("comparar-pagina-imagen"); assertTrue("se repite" in texto("comparar-repetida") && marca() != null); assertTrue("Está marcada una línea que se repite" in dice("comparar-pagina-imagen") && "El cambio está marcado" !in dice("comparar-pagina-imagen")) } }
    /** Con la letra al doble, la página tiene su alto y los botones no parpadean; el aviso de fallo se lee entero. */
    @Test fun laPaginaConLetraGrande() { conPaginas(); en(w = 320, alto = 568, letra = 2f) { compara(); toca("comparar-ver-0"); onNodeWithText("Página").performClick(); llega("comparar-pagina-imagen"); val i = onNodeWithTag("comparar-pagina-imagen").fetchSemanticsNode(); assertTrue(i.size.height >= 240, "${i.size}"); busca("comparar-acercar", "comparar-pagina"); repeat(20) { mainClock.advanceTimeByFrame(); assertTrue(hay("comparar-acercar")) }; onNodeWithTag("comparar-acercar").performClick(); waitForIdle(); onNodeWithTag("comparar-alejar").assertIsEnabled()
        var veces = 0; PdfText.pages = { _, _, _ -> veces++; null }; onNodeWithText("Antes").performClick(); llega("comparar-pagina-repetir"); val antes = veces; onNodeWithTag("comparar-pagina-repetir").performScrollTo().performClick(); waitUntil(timeoutMillis = 15_000) { veces > antes && hay("comparar-pagina-repetir") }; waitForIdle()
        // El aviso y su botón caben enteros en el hueco de la página, que recorta.
        val hueco = onNodeWithTag("comparar-pagina-hueco").fetchSemanticsNode(); for (t in listOf("comparar-pagina-fallo", "comparar-pagina-repetir")) { val x = onNodeWithTag(t).fetchSemanticsNode(); val y = x.positionInRoot.y - hueco.positionInRoot.y; assertTrue(y >= 0 && y + x.size.height <= hueco.size.height, "$t: $y + ${x.size.height} de ${hueco.size.height}") }; assertTrue("leerla" in texto("comparar-pagina-fallo")) }
        // Tumbado, la página no ocupa todo el hueco: queda por dónde desplazar la pantalla.
        DocCompare.close(); conPaginas(); en(w = 667, alto = 375) { compara(); toca("comparar-ver-0"); onNodeWithText("Página").performClick(); llega("comparar-pagina-imagen"); val hueco = onNodeWithTag("comparar-pagina").fetchSemanticsNode().size.height; val alto = onNodeWithTag("comparar-pagina-imagen").fetchSemanticsNode().size.height; assertTrue(alto in 96..hueco - 60, "$alto de $hueco") } }
    @Test fun unTextoNoTienePagina() = en(Screen.DocCompare("t"), docs = listOf(nota, nota.copy(id = "u", path = "Documentos/u.txt", sha256 = "uu"))) { FileIo.fake["Documentos/u.txt"] = "Hola\nson 6 €".encodeToByteArray(); toca("comparar-con-u"); toca("comparar-nueva-u"); busca("comparar-resumen"); toca("comparar-ver-0"); assertTrue(!hay("comparar-vista") && hay("comparar-original")) }

    // --- Leer ---
    @Test fun losTextos() {
        assertEquals("año 5 €", DocPages.decode("\uFEFFaño 5 €".encodeToByteArray())); assertEquals("año 5 €", DocPages.decode("año 5 €".toByteArray(charset("windows-1252")))); assertEquals("año €", DocPages.decode("\uFEFFaño €".toByteArray(Charsets.UTF_16LE))); assertEquals("año €", DocPages.decode("\uFEFFaño €".toByteArray(Charsets.UTF_16BE))); assertNull(DocPages.decode(byteArrayOf(80, 75, 0, 1))); assertEquals("", DocPages.decode(byteArrayOf()))
        assertEquals(listOf("3", "2 y 5", "4 a 9 y 12", "1, 2 y 7"), listOf(listOf(3), listOf(5, 2), listOf(4, 5, 6, 7, 8, 9, 12), listOf(1, 2, 7)).map(DocPages::ranges))
        val l = listOf(PageLine("x")); assertEquals(PageOrigin.UNREAD, DocPages.page(1, emptyList(), PageInk.Look(PageInk.Seen.LITTLE)).origin); assertEquals(PageOrigin.PDF, DocPages.page(1, emptyList(), PageInk.Look(PageInk.Seen.NOTHING)).origin, "una hoja en blanco está leída"); DocPages.page(1, l, PageInk.Look(PageInk.Seen.LITTLE, 9)).let { assertNull(it.missing); assertEquals(9L, it.small) }; assertTrue(DocPages.page(1, l, PageInk.Look(PageInk.Seen.MUCH)).missing != null && DocPages.page(1, l, null).missing != null)
    }

    /** Páginas pintadas de verdad: el texto que se ha leído no cuenta, las rayas tampoco, y una tabla pegada como imagen sí. */
    @Test fun loQueQuedaSinLeer() {
        val w = PageInk.WIDTH; val h = 1131; val cajas = List(20) { PageBox(0.1f, 0.08f + it * 0.03f, 0.75f, 0.018f) }
        fun hoja(fondo: Int = 255, pinta: java.awt.Graphics2D.() -> Unit): ByteArray { val i = java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_BYTE_GRAY); i.createGraphics().apply { color = java.awt.Color(fondo, fondo, fondo); fillRect(0, 0, w, h); setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON); color = java.awt.Color.BLACK; pinta(); dispose() }; return (i.raster.dataBuffer as java.awt.image.DataBufferByte).data }
        fun java.awt.Graphics2D.texto(y0: Double = 0.08, n: Int = 20, x: Int = (0.1 * w).toInt()) { font = java.awt.Font("SansSerif", 0, 15); for (k in 0 until n) drawString("Una línea de letra corriente con 850,00 € y más palabras hasta el final", x, ((y0 + k * 0.03 + 0.014) * h).toInt()) }
        fun ve(g: ByteArray, c: List<PageBox> = cajas) = PageInk.look(g, w, h, c).seen
        assertEquals(PageInk.Seen.NOTHING, ve(hoja { }, emptyList())); assertEquals(PageInk.Seen.NOTHING, ve(hoja { texto() })); assertEquals(PageInk.Seen.MUCH, ve(hoja { texto() }, emptyList()), "texto que nadie ha leído"); assertEquals(PageInk.Seen.NOTHING, ve(hoja(230) { texto() }), "papel de color")
        val m = java.util.Random(3); assertEquals(PageInk.Seen.NOTHING, ve(hoja(150) { for (y in 700 until 1000 step 4) for (x in 100 until 700 step 4) { val v = 134 + m.nextInt(33); color = java.awt.Color(v, v, v); fillRect(x, y, 4, 4) } }, emptyList()), "papel oscuro con textura")
        assertTrue(PageInk.Seen.MUCH != ve(hoja { texto(); for (k in 0..20) { drawLine(60, (0.075 * h + k * 0.03 * h).toInt(), 740, (0.075 * h + k * 0.03 * h).toInt()) }; for (x in 60..740 step 170) drawLine(x, 84, x, 763) }), "una tabla con rayas")
        assertEquals(PageInk.Seen.MUCH, ve(hoja { texto(); texto(0.72, 7) }), "un trozo pegado como imagen"); assertEquals(PageInk.Seen.LITTLE, ve(hoja { texto(); fillOval(600, 1000, 60, 60); drawString("Logo", 610, 1090) }), "un logotipo pequeño")
        assertEquals(PageInk.Seen.NOTHING, ve(hoja { texto(); fillRect(0, 0, w, 60) }).let { if (it == PageInk.Seen.LITTLE) PageInk.Seen.NOTHING else it }, "una banda de color"); val r = java.util.Random(1); assertEquals(PageInk.Seen.MUCH, ve(hoja { texto(); for (x in 100 until 500 step 4) for (y in 850 until 1050 step 4) { val v = r.nextInt(255); color = java.awt.Color(v, v, v); fillRect(x, y, 4, 4) } }), "una foto")
    }

    @Test fun cabeYSeCaptura() { org.junit.Assume.assumeTrue(System.getenv("SIN_CAPTURAS") == null); val mal = mutableListOf<String>()
        fun SkikoComposeUiTest.foto(n: String) { waitForIdle(); Thread.sleep(400); waitForIdle(); File(out, "comparar_$n.png").writeBytes(Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        for ((w, alto, letra, tema) in listOf(Cuadro(320, 568, 1f, "sage"), Cuadro(320, 568, 2f, "sage"), Cuadro(430, 932, 1f, "sage"), Cuadro(430, 932, 1.5f, "sage"))) { val n = "${w}_${(letra * 100).toInt()}"; DocCompare.close()
            val h = hojas(nuevo); leido[b.path] = PagedRead.Ok(h.copy(pages = h.pages + PageText(3, PageOrigin.UNREAD, emptyList())))
            runCatching { en(w = w, alto = alto, letra = letra, tema = tema, px = 2f) { foto("1elegir_$n"); toca("comparar-con-b"); foto("2orden_$n"); toca("comparar-nueva-b"); busca("comparar-resumen"); foto("3resumen_$n"); toca("comparar-ir-VALUES"); foto("4cambios_$n"); busca("comparar-ver-0"); foto("5tarjeta_$n"); toca("comparar-ver-0"); foto("6original_$n") } }.onFailure { mal += "$n: $it" } }
        // La nueva es una foto: una cifra dudosa, una página que falla y los avisos de imagen.
        for ((w, alto, letra) in listOf(Triple(320, 568, 1f), Triple(320, 568, 2f), Triple(430, 932, 1f))) { val n = "${w}_${(letra * 100).toInt()}"; DocCompare.close()
            val h = hojas(nuevo); leido[foto.path] = PagedRead.Ok(h.copy(pages = h.pages.map { p -> p.copy(lines = p.lines.map { PageLine(it.text, picture = true, doubt = if ("900,00" in it.text) it.text.replace("900,00", "980,00") else null) }) } + DocPages.failed(3)))
            runCatching { en(w = w, alto = alto, letra = letra, px = 2f) { toca("comparar-con-f"); toca("comparar-nueva-f"); busca("comparar-imagen"); foto("foto1aviso_$n"); busca("comparar-ver-0"); foto("foto2tarjeta_$n"); toca("comparar-ver-0"); foto("foto3original_$n"); busca("comparar-duda", "comparar-original"); foto("foto4duda_$n") } }.onFailure { mal += "foto $n: $it" } }
        conPaginas(); for ((w, alto, letra) in listOf(Triple(320, 568, 1f), Triple(320, 568, 2f), Triple(430, 932, 1f))) { val n = "${w}_${(letra * 100).toInt()}"; DocCompare.close()
            runCatching { en(w = w, alto = alto, letra = letra, px = 2f) { compara(); toca("comparar-ver-0"); onNodeWithText("Página").performClick(); llega("comparar-pagina-imagen"); assertTrue(marca() != null); foto("pagina_$n") } }.onFailure { mal += "página $n: $it" } }
        for (t in listOf(com.allthis.ios.ui.IosThemes.all.first().key, com.allthis.ios.ui.IosThemes.all.last().key)) { DocCompare.close(); en(tema = t) { compara(); toca("comparar-ver-0"); onNodeWithText("Página").performClick(); llega("comparar-pagina-imagen"); foto("pagina_tema_$t") } }
        for (t in com.allthis.ios.ui.IosThemes.all) { DocCompare.close(); en(tema = t.key) { compara(); toca("comparar-ir-VALUES"); foto("tema_${t.key}") } }
        assertTrue(mal.isEmpty(), mal.joinToString("\n"))
    }
    private data class Cuadro(val w: Int, val alto: Int, val letra: Float, val tema: String)
}
