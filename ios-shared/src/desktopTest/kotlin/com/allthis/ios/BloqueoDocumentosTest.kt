package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.Device
import com.allthis.ios.data.DocItem
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.FileKind
import com.allthis.ios.data.Format
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.Note
import com.allthis.ios.data.Ocr
import com.allthis.ios.data.Rec
import com.allthis.ios.data.Store
import com.allthis.ios.data.StoredFile
import com.allthis.ios.data.TaskItem
import com.allthis.ios.data.UndoCenter
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Documentos, tareas y notas no pierden lo escrito ni lo que se está guardando con un bloqueo (26-dic). */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class, kotlin.time.ExperimentalTime::class)
class BloqueoDocumentosTest {
    private lateinit var dir: File
    @Before fun antes() {
        dir = kotlin.io.path.createTempDirectory("allthis-ios-docs").toFile(); System.setProperty("allthis.ios.dir", dir.path)
        UndoCenter.reset(); NodeLock.lockAll(); Biometrics.available = "Face ID"; Biometrics.succeed = true; Device.deleted.clear(); Device.created.clear(); Device.written.clear(); FileIo.fake.clear()
    }
    @After fun luego() { com.allthis.ios.data.PdfLock.passwordFor = null; UndoCenter.reset(); Biometrics.succeed = true; Ocr.release(); Ocr.hold = false; Ocr.answer = null; Device.slowPhoto = null; Device.photo = null; FileIo.slowPick = null; FileIo.beforeRead = null; FileIo.picked = emptyList(); FileIo.fake.clear() }
    private fun con(vararg r: Rec) = Store().also { s -> s.update { it.copy(animationsOn = false, hapticsOn = false, lockOn = true, lockAfterSeconds = 0, records = r.toList()) } }
    private fun en(s: Store, inicio: Screen, alto: Float = 6000f, prueba: SkikoComposeUiTest.() -> Unit) =
        runSkikoComposeUiTest(Size(390f, alto), Density(1f, 1f)) { setContent { AllThisIosApp(s, inicio) }; waitForIdle(); prueba() }
    private fun SkikoComposeUiTest.hay(tag: String) = onAllNodesWithTag(tag).fetchSemanticsNodes().size
    private fun SkikoComposeUiTest.dice(t: String) = onAllNodesWithText(t, substring = true).fetchSemanticsNodes().size
    private fun SkikoComposeUiTest.escrito(tag: String) = onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.EditableText].text
    private fun SkikoComposeUiTest.texto(tag: String) = onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()
    private fun SkikoComposeUiTest.toca(tag: String) { onNodeWithTag(tag).performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.pulsa(t: String) { onNodeWithText(t).performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.vuelve() { onNodeWithContentDescription("Volver").performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.escribe(vararg v: Pair<String, String>) = v.forEach { (tag, t) -> onNodeWithTag(tag).performTextReplacement(t); waitForIdle() }
    private fun SkikoComposeUiTest.siguen(vararg v: Pair<String, String>) = v.forEach { (tag, t) -> assertEquals(1, hay(tag), "no está $tag"); assertEquals(t, escrito(tag), tag) }
    private fun SkikoComposeUiTest.hasta(que: String, si: () -> Boolean) = runCatching { waitUntil(timeoutMillis = 10_000) { si() } }.getOrElse { throw AssertionError("no llega: $que") }.also { waitForIdle() }
    /** Se sale de AllThis, se bloquea, pasa [entre] y se vuelve a entrar con Face ID. */
    private fun SkikoComposeUiTest.sale(entre: () -> Unit = {}) {
        Biometrics.succeed = false; runOnIdle { Biometrics.background!!.invoke() }; waitForIdle(); assertEquals(1, hay("bloqueo")); entre(); waitForIdle()
        Biometrics.succeed = true; runOnIdle { Biometrics.foreground!!.invoke() }; waitForIdle(); assertEquals(0, hay("bloqueo"))
    }
    private fun doc(id: String, f: DocItem.() -> DocItem = { this }) = DocItem(id = id, title = "Papel $id", fileName = "$id.pdf", path = "Documentos/$id.pdf", mime = "application/pdf", size = 10, sha256 = "h$id", category = "Otros", createdAt = 1, updatedAt = 1).f()
    private fun Store.docs(vararg d: DocItem) = apply { d.forEach { FileIo.fake[it.path] = it.id.toByteArray() }; update { it.copy(docs = d.toList()) } }
    private fun Store.titulos() = data.value.docs.map { it.fileName }.toSet()

    // ───────────── Documentos ─────────────

    @Test fun enlaceYFiltros() {
        val s = con().docs(doc("a"), doc("b") { copy(category = "Banco") })
        en(s, Screen.Documents()) {
            toca("doc-enlace"); escribe("enlace-direccion" to "https://ejemplo.es/a", "enlace-nombre" to "Mi enlace", "buscar-documentos" to "Papel"); pulsa("Banco"); assertEquals(0, dice("Papel a"))
            sale(); siguen("enlace-direccion" to "https://ejemplo.es/a", "enlace-nombre" to "Mi enlace", "buscar-documentos" to "Papel"); assertEquals(0, dice("Papel a")); assertEquals(1, dice("Papel b"))
            toca("enlace-guardar"); assertEquals("https://ejemplo.es/a", s.data.value.docs.single { it.title == "Mi enlace" }.url); siguen("doc-nombre" to "Mi enlace"); vuelve(); assertEquals(0, hay("enlace-direccion"))
        }
    }

    @Test fun fichaAMedias() {
        val s = con().docs(doc("a") { copy(expires = "2027-02-01") })
        en(s, Screen.Documents()) {
            pulsa("Papel a"); escribe("doc-nombre" to "Contrato", "doc-etiquetas" to "casa, luz", "doc-referencia" to "X-1", "doc-nota" to "Ojo"); pulsa("Banco"); pulsa("60 días antes")
            // Lo que cambia en otro sitio y aquí no se ha tocado, se sigue.
            sale { s.update { d -> d.copy(docs = d.docs.map { it.copy(expires = "2027-03-01", title = "Otro", favorite = true) }) } }
            siguen("doc-nombre" to "Contrato", "doc-etiquetas" to "casa, luz", "doc-referencia" to "X-1", "doc-nota" to "Ojo"); toca("guardar-documento")
            s.data.value.docs.single().let { assertEquals("60|Contrato|casa,luz|X-1|Ojo|Banco|2027-03-01|true", "${it.remindDays}|${it.title}|${it.tags.joinToString(",")}|${it.reference}|${it.note}|${it.category}|${it.expires}|${it.favorite}") }
            assertEquals(1, hay("documento-guardado")); sale(); assertEquals(0, hay("guardar-documento"))
        }
    }

    /** Dos documentos: lo escrito en uno no aparece en el otro, ni al volver a abrir el mismo tras descartarlo. */
    @Test fun cadaFichaConLoSuyo() {
        val s = con().docs(doc("a"), doc("b"))
        en(s, Screen.Documents()) {
            pulsa("Papel a"); escribe("doc-nota" to "de a"); vuelve(); toca("salir-sin-guardar"); pulsa("Papel b"); siguen("doc-nota" to "", "doc-nombre" to "Papel b"); vuelve()
            pulsa("Papel a"); siguen("doc-nota" to ""); escribe("doc-nota" to "otra"); sale(); siguen("doc-nota" to "otra")
        }
    }

    /** Bloquearse mientras se guardan varios: entran todos y no queda ninguna copia suelta. */
    @Test fun importarVariosConElBloqueo() {
        val s = con(); val rutas = (1..3).map { File(dir, "doc$it.txt").apply { writeText("texto $it") }.path }; FileIo.picked = rutas; var llega: (() -> Unit)? = null; FileIo.slowPick = { llega = it }
        en(s, Screen.Documents()) {
            val sigue = java.util.concurrent.CountDownLatch(1); FileIo.beforeRead = { if ("doc2" in it) sigue.await(20, java.util.concurrent.TimeUnit.SECONDS) }
            toca("doc-archivos"); runOnIdle { llega!!() }; hasta("el primero") { s.data.value.docs.size == 1 }; sale(); assertEquals(1, dice("Guardando…")); sale { sigue.countDown(); Thread.sleep(300) }; hasta("guardarlos") { s.data.value.docs.size == 3 }; hasta("decirlo") { hay("mensaje-documentos") == 1 }
            assertEquals(1, dice("Guardados 3 documentos")); assertEquals(rutas.toSet(), Device.deleted.toSet().intersect(rutas.toSet())); assertEquals(1, dice("Desde Archivos"))
        }
    }

    /** La foto que llega con la app bloqueada se guarda; si ya se salió de Documentos también, pero no abre nada. */
    @Test fun fotoQueLlegaTarde() {
        val s = con(); val f = File(dir, "foto.jpg").apply { writeText("FOTO") }; Device.photo = f.path; var llega: (() -> Unit)? = null; Device.slowPhoto = { llega = it }
        en(s, Screen.Documents()) {
            toca("doc-foto"); sale { llega!!(); hasta("guardarla") { s.data.value.docs.size == 1 && f.path in Device.deleted } }; hasta("abrir su ficha") { hay("doc-nombre") == 1 }
            // Lo ya dicho no se repite: otro bloqueo no vuelve a abrirla.
            vuelve(); sale(); assertEquals(0, hay("doc-nombre")); assertEquals(1, dice("Desde Archivos"))
        }
    }

    /** Salir de Documentos mientras se guarda no deja nada a medias, y no abre una ficha encima de lo que se esté haciendo. */
    @Test fun salirMientrasSeGuarda() {
        val s = con(); val f = File(dir, "doc1.txt").apply { writeText("uno") }; FileIo.picked = listOf(f.path); val sigue = java.util.concurrent.CountDownLatch(1); FileIo.beforeRead = { sigue.await(20, java.util.concurrent.TimeUnit.SECONDS) }
        en(s, Screen.Home) {
            runOnIdle { com.allthis.ios.data.IncomingLinks.handle("allthis://abrir?seccion=files.documents") }; waitForIdle(); toca("doc-archivos"); assertEquals(1, dice("Guardando…")); vuelve(); assertEquals(0, hay("documentos-lista")); sigue.countDown(); hasta("guardarlo") { s.data.value.docs.size == 1 && f.path in Device.deleted }; assertEquals(0, hay("doc-nombre"))
            runOnIdle { com.allthis.ios.data.IncomingLinks.handle("allthis://abrir?seccion=files.documents") }; waitForIdle(); assertEquals(0, hay("doc-nombre")); assertEquals(1, dice("Desde Archivos"))
        }
    }

    /** Dos guardados a la vez: «Guardando…» hasta el último y se dicen los dos problemas. Si ya se salió, el problema se avisa igual. */
    @Test fun dosGuardadosALaVez() {
        val s = con(); val f = File(dir, "vacio.txt").apply { writeText("") }; val g = File(dir, "foto.jpg").apply { writeText("") }; FileIo.picked = listOf(f.path); Device.photo = g.path; var llega: (() -> Unit)? = null; Device.slowPhoto = { llega = it }
        FileIo.fake["Escaneos/x.pdf"] = "PDF".toByteArray(); s.addFile(StoredFile("x", FileKind.SCAN, "Escaneo", "Escaneos/x.pdf", 1)); val uno = java.util.concurrent.CountDownLatch(1); val dos = java.util.concurrent.CountDownLatch(1); FileIo.beforeRead = { (if ("vacio" in it) uno else dos).await(20, java.util.concurrent.TimeUnit.SECONDS) }
        en(s, Screen.Documents()) {
            toca("doc-foto"); toca("doc-archivos"); runOnIdle { llega!!() }; waitForIdle(); uno.countDown(); hasta("el primero") { dice("vacio") == 1 }; assertEquals(1, dice("Guardando…"))
            // Un tercero que empieza mientras tanto no borra el problema ya dicho.
            assertEquals(1, dice("De AllThis")); toca("doc-de-allthis"); toca("de-allthis"); assertEquals(1, dice("vacio")); dos.countDown(); hasta("el tercero") { hay("doc-nombre") == 1 }; vuelve(); hasta("el segundo") { dice("Desde Archivos") == 1 }; sale(); assertEquals(1, dice("vacio")); assertEquals(1, dice("«Foto"))
        }
        val tres = java.util.concurrent.CountDownLatch(1); FileIo.beforeRead = { tres.await(20, java.util.concurrent.TimeUnit.SECONDS) }
        en(s, Screen.Home) { runOnIdle { com.allthis.ios.data.IncomingLinks.handle("allthis://abrir?seccion=files.documents") }; waitForIdle(); toca("doc-archivos"); vuelve(); tres.countDown(); hasta("avisar fuera") { UndoCenter.notice.value?.text?.contains("vacio") == true } }
    }

    /** Antes de comparar: descartar descarta y guardar no deja nada pendiente al volver. */
    @Test fun compararConCambios() {
        val s = con().docs(doc("a"), doc("b"))
        en(s, Screen.Documents()) {
            pulsa("Papel a"); escribe("doc-nota" to "a medias"); toca("comparar-documento"); toca("salir-sin-guardar"); vuelve(); siguen("doc-nota" to ""); assertEquals(0, hay("guardar-documento"))
            escribe("doc-etiquetas" to "casa,luz"); toca("comparar-documento"); toca("salir-guardando"); vuelve(); siguen("doc-etiquetas" to "casa, luz"); assertEquals(0, hay("guardar-documento")); assertEquals(listOf("casa", "luz"), s.data.value.docs.single { it.id == "a" }.tags)
        }
    }

    /** Pedida la contraseña aquí y abierto el PDF en el lector de nóminas: al volver ya no se pide. */
    @Test fun abiertoEnOtraPantalla() {
        com.allthis.ios.data.PdfLock.passwordFor = { "buena-1" }; val s = con().docs(doc("a"))
        en(s, Screen.Documents()) {
            pulsa("Papel a"); toca("leer-texto"); hasta("pedirla") { hay("documento-clave") == 1 && hay("mensaje-documento") == 1 }; toca("documento-leer-nomina"); runOnIdle { s.update { d -> d.copy(docs = d.docs.map { it.copy(ocr = "NOMINA", ocrState = com.allthis.ios.data.OcrState.DONE) }) } }; vuelve()
            assertEquals(0, hay("documento-clave")); assertEquals(0, hay("mensaje-documento"))
        }
    }

    /** «Adjuntar» a una ficha sin archivo sigue siendo a esa ficha después del bloqueo. */
    @Test fun adjuntarDeAllThis() {
        val s = con(Rec(id = "r", kind = "document", title = "DNI")); File(dir, "Escaneos/x.pdf").apply { parentFile.mkdirs(); writeText("PDF") }; FileIo.fake["Escaneos/x.pdf"] = "PDF".toByteArray()
        s.addFile(StoredFile("x", FileKind.SCAN, "Escaneo", "Escaneos/x.pdf", 1))
        en(s, Screen.Documents()) {
            onAllNodesWithText("De AllThis")[1].performClick(); waitForIdle(); sale(); assertEquals(1, hay("de-allthis-lista")); toca("de-allthis"); hasta("adjuntarlo") { s.data.value.docs.size == 1 }
            assertEquals("r", s.data.value.docs.single().recId); assertTrue("Escaneos/x.pdf" !in Device.deleted)
        }
    }

    /** Echarse atrás al adjuntar a una ficha no hace que lo siguiente se adjunte a ella. */
    @Test fun adjuntarYEcharseAtras() {
        val s = con(Rec(id = "r", kind = "document", title = "DNI")); FileIo.fake["Escaneos/x.pdf"] = "PDF".toByteArray(); s.addFile(StoredFile("x", FileKind.SCAN, "Escaneo", "Escaneos/x.pdf", 1))
        en(s, Screen.Documents()) { onAllNodesWithText("De AllThis")[1].performClick(); waitForIdle(); vuelve(); toca("doc-de-allthis"); toca("de-allthis"); hasta("guardarlo") { s.data.value.docs.size == 1 }; assertEquals(null, s.data.value.docs.single().recId) }
    }

    /** Lo que acaba de guardarse no abre su ficha encima de otra con cosas sin guardar. */
    @Test fun guardadoConOtraFichaAbierta() {
        val s = con().docs(doc("a")); val f = File(dir, "foto.jpg").apply { writeText("FOTO") }; Device.photo = f.path; var llega: (() -> Unit)? = null; Device.slowPhoto = { llega = it }
        en(s, Screen.Documents()) { toca("doc-foto"); pulsa("Papel a"); escribe("doc-nota" to "a medias"); runOnIdle { llega!!() }; hasta("guardarla") { s.data.value.docs.size == 2 }; Thread.sleep(200); waitForIdle(); siguen("doc-nombre" to "Papel a", "doc-nota" to "a medias") }
    }

    /** Guardar deja los campos como se guardan: no parece que quede algo pendiente. */
    @Test fun guardarLimpiaLosEspacios() {
        val s = con().docs(doc("a"))
        en(s, Screen.Documents()) { pulsa("Papel a"); escribe("doc-nombre" to "Papel a ", "doc-etiquetas" to "#casa,luz,,casa", "doc-referencia" to " 7 "); toca("guardar-documento"); assertEquals(1, hay("documento-guardado")); siguen("doc-nombre" to "Papel a", "doc-etiquetas" to "casa, luz", "doc-referencia" to "7") }
    }

    /** PDF con contraseña: «Ahora no» sigue dicho, el aviso de clave mala también, y la contraseña no se conserva. */
    @Test fun pdfConClave() {
        com.allthis.ios.data.PdfLock.passwordFor = { "buena-1" }; val s = con().docs(doc("a") { copy(ocrState = com.allthis.ios.data.OcrState.FAILED) })
        en(s, Screen.Documents()) {
            pulsa("Papel a"); hasta("pedirla") { hay("documento-clave") == 1 }; escribe("documento-clave" to "mala"); toca("documento-abrir"); hasta("decir que no") { dice("Abriendo el PDF") == 0 }; val aviso = onNodeWithTag("documento-clave").fetchSemanticsNode().config.getOrNull(SemanticsProperties.Error)
            sale(); hasta("pedirla otra vez") { hay("documento-clave") == 1 }; siguen("documento-clave" to ""); assertEquals(aviso, onNodeWithTag("documento-clave").fetchSemanticsNode().config.getOrNull(SemanticsProperties.Error))
            toca("documento-clave-cancelar"); assertEquals(0, hay("documento-clave")); sale(); Thread.sleep(200); waitForIdle(); assertEquals(0, hay("documento-clave"))
        }
    }

    /** «Ahora no» sigue dicho; el texto leído (un DNI) se vuelve a tapar. */
    @Test fun avisosDeLaFicha() {
        val s = con().docs(doc("a") { copy(ocr = "DOCUMENTO NACIONAL DE IDENTIDAD\nVALIDO HASTA 01 03 2030\nDNI 12345678Z", ocrState = com.allthis.ios.data.OcrState.DONE) })
        en(s, Screen.Documents()) { pulsa("Papel a"); assertEquals(1, hay("doc-encontrado")); toca("rellenar-no"); toca("ver-texto"); assertEquals(1, hay("texto-ocr")); sale(); assertEquals(0, hay("doc-encontrado")); assertEquals(0, hay("texto-ocr")) }
    }

    /** Buscar qué enlazar a un documento sigue abierto con lo escrito. */
    @Test fun enlazarAMedias() {
        val s = con().docs(doc("a"))
        en(s, Screen.Documents()) { pulsa("Papel a"); toca("relacionado-enlazar"); escribe("relacionado-buscar" to "luz"); sale(); siguen("relacionado-buscar" to "luz") }
        // Con la tarjeta fuera de la vista y sin el teclado puesto.
        en(s, Screen.Documents(), alto = 700f) {
            fun ve(tag: String) { onNodeWithTag("doc-ficha-lista").performScrollToNode(hasTestTag(tag)); waitForIdle() }
            pulsa("Papel a"); ve("relacionado"); onNodeWithTag("relacionado-enlazar").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); waitForIdle(); ve("ver-documento"); assertEquals(0, hay("relacionado")); sale(); ve("relacionado"); assertEquals(1, hay("relacionado-buscar"))
        }
    }

    // ───────────── Tareas y notas ─────────────

    @Test fun tareaRapida() {
        val s = con().apply { update { it.copy(tasks = listOf(TaskItem(id = "t", title = "Vieja", createdAt = 1), TaskItem(id = "h", title = "Acabada", createdAt = 1, done = true, doneAt = 5))) } }
        en(s, Screen.Tasks) {
            escribe("tarea-titulo" to "Comprar pan"); pulsa("Fecha límite"); pulsa("Aceptar"); pulsa("Hechas"); assertEquals(0, dice("Vieja")); sale(); siguen("tarea-titulo" to "Comprar pan"); assertEquals(0, dice("Vieja")); assertEquals(1, dice("Acabada"))
            toca("anadir"); assertEquals(Format.today().toString(), s.data.value.tasks.single { it.title == "Comprar pan" }.due); sale(); siguen("tarea-titulo" to "")
        }
    }

    @Test fun notasFiltradas() {
        val s = con().apply { update { it.copy(notes = listOf(Note("n", "Lista del súper", "pan", createdAt = 1, updatedAt = 1), Note("m", "Ideas", "mesa", createdAt = 1, updatedAt = 1, folder = "Casa"))) } }
        en(s, Screen.Notes) {
            pulsa("Casa"); assertEquals(0, dice("Lista del súper")); sale(); assertEquals(0, dice("Lista del súper")); assertEquals(1, dice("Ideas")); onNodeWithText("Buscar en las notas").performTextReplacement("mesa"); sale(); assertEquals(0, dice("Lista del súper")); assertEquals(1, dice("Ideas")); pulsa("Todas"); assertEquals(0, dice("Lista del súper"))
        }
    }
}
