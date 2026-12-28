package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.AppData
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.CleanDupes
import com.allthis.ios.data.CleanThis
import com.allthis.ios.data.CountdownEvent
import com.allthis.ios.data.DocItem
import com.allthis.ios.data.IPhoneBackup
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.Store
import com.allthis.ios.data.StoredFile
import com.allthis.ios.data.Trash
import com.allthis.ios.data.UndoCenter
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** CleanThis no puede tirar un archivo que AllThis está usando, ni enseñar el nombre de los de una sección cerrada (28-dic). */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class LimpiezaEnUsoTest {
    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-en-uso").toFile().path)
        UndoCenter.reset(); NodeLock.lockAll(); Biometrics.available = "Face ID"; Biometrics.succeed = true
    }

    private val contrato = "Documentos/aaaaaaaaaaaa-Contrato secreto.pdf"
    private fun pon(rel: String, t: Long = 1_700_000_000_000) = File(AppDisk.documents(), rel).apply { parentFile.mkdirs(); writeBytes(ByteArray(70_000) { (it % 13).toByte() }); setLastModified(t) }
    private fun datos(d: AppData = AppData()) = d.copy(
        docs = listOf(DocItem("d", "Contrato", "Contrato secreto.pdf", contrato, "application/pdf", 70_000)),
        files = listOf(StoredFile("v", "voz", "Nota", "Grabaciones/v.m4a", 1)),
        events = listOf(CountdownEvent(id = "e", title = "Viaje", start = "2026-12-01", date = "2027-01-01", photo = "Fotos/viaje.jpg")), avatarPath = "Fotos/yo.jpg",
    )

    @Test fun loQueSeUsaNoSePuedeTirar() {
        val d = datos(); val usados = IPhoneBackup.filePaths(d); assertEquals(4, usados.size); usados.forEach { pon(it) }; pon("Descargas/suelto.pdf")
        val items = CleanThis.scan(CleanThis.inUse(d), emptySet())
        assertEquals(listOf("Descargas/suelto.pdf"), items.filter { it.selectable }.map { it.rel })
        val r = Trash.move(items.map { it.path }, CleanThis.inUse(d))
        assertEquals(1, r.moved); usados.forEach { assertTrue(File(AppDisk.documents(), it).exists(), it) }
    }

    /** iOS puede devolver las tildes separadas de su letra: sigue siendo el mismo archivo. */
    @Test fun lasTildesNoLoDejanSuelto() {
        val junto = "Documentos/dddddddddddd-Nómina y contraseña.pdf"; val aparte = java.text.Normalizer.normalize(junto, java.text.Normalizer.Form.NFD); assertTrue(junto != aparte)
        for ((guardado, disco) in listOf(junto to aparte, aparte to junto)) {
            val f = pon(disco); val usa = CleanThis.inUse(AppData(docs = listOf(DocItem("n", "Nómina", "x.pdf", guardado))))
            assertEquals(false, CleanThis.scan(usa, emptySet()).single { it.path.endsWith(".pdf") }.selectable); assertEquals(1, Trash.move(listOf(f.path), usa).refused); f.delete()
        }
    }

    /** Todavía no está en los datos, pero alguien lo está usando. */
    @Test fun loRecienCreadoYLoQueSeComparteNoSePuedeElegir() {
        val ahora = 1_800_000_000_000; val rato = ahora - 600_000; val viejo = ahora - 3 * 86_400_000L
        listOf("photos/event-1.jpg", "Grabaciones/importada-1.m4a").forEach { pon(it, rato) }; listOf("photos/event-0.jpg").forEach { pon(it, viejo) }; pon("registro-tecnico.txt", viejo)
        fun tmp(rel: String, t: Long) = File(AppDisk.temp(), rel).apply { parentFile.mkdirs(); writeBytes(ByteArray(9)); setLastModified(t) }
        val comparte = tmp("compartir-video-1/a.mp4", viejo); tmp("boveda-1/b.pdf", viejo); tmp("drive-1.allthis", rato); tmp("com.app-Inbox/c.pdf", rato); tmp("com.app-Inbox/d.pdf", viejo); tmp("suelto.bin", rato)
        assertEquals(setOf("photos/event-0.jpg", "com.app-Inbox/d.pdf", "suelto.bin"), CleanThis.scan(emptySet(), emptySet(), ahora).filter { it.selectable }.map { it.rel }.toSet())
        assertEquals(1, Trash.move(listOf(comparte.path)).refused)
    }

    /** Un documento y su copia más antigua en Descargas: se propone tirar la copia, nunca el documento. */
    @Test fun deDosIgualesSeQuedaElDocumento() {
        pon("Descargas/viejo.pdf", 1_600_000_000_000); pon(contrato)
        val g = CleanThis.duplicates(CleanThis.scan(CleanThis.inUse(datos()), emptySet())).single()
        CleanDupes.Keep.entries.forEach { k -> assertEquals(listOf("viejo.pdf"), CleanDupes.propose(g, k).map { it.substringAfterLast('/') }, k.name) }
        assertEquals(70_000, CleanDupes.reclaimable(listOf(g)))
        // Dos en uso: no hay nada que liberar.
        val usados = datos().let { it.copy(docs = it.docs + it.docs[0].copy(id = "f", path = "Descargas/viejo.pdf")) }
        assertEquals(0, CleanDupes.reclaimable(CleanThis.duplicates(CleanThis.scan(CleanThis.inUse(usados), emptySet()))))
    }

    private fun pantalla(cerrada: Boolean, prueba: SkikoComposeUiTest.() -> Unit) = enUnHilo {
        val s = Store().also { s -> s.update { datos(it).copy(animationsOn = false, hapticsOn = false, lockedNodes = listOf("files.documents")) } }
        runSkikoComposeUiTest(Size(390f, 6000f), Density(1f, 1f)) { if (!cerrada) NodeLock.unlock("files.documents"); setContent { AllThisIosApp(s, Screen.CleanThis) }; waitForIdle(); prueba() }
    }
    private fun SkikoComposeUiTest.dice(t: String) = onAllNodesWithText(t, substring = true).fetchSemanticsNodes().size
    private fun SkikoComposeUiTest.chip(t: String) { onNode(hasText(t) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick); waitForIdle() }
    private fun SkikoComposeUiTest.hasta(tag: String) { waitUntil(timeoutMillis = 10_000) { onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }; waitForIdle() }
    private fun SkikoComposeUiTest.duplicados() { hasta("grupo"); chip("Duplicados"); onNodeWithTag("buscar-duplicados").performSemanticsAction(SemanticsActions.OnClick); hasta("revisar-uno-a-uno") }

    @Test fun conDocumentosCerradaNoSeVeElNombre() {
        pon("Descargas/viejo.pdf", 1_600_000_000_000); pon(contrato)
        // Uno que ya no usa nadie y otro en la papelera: el nombre sigue siendo de un documento.
        pon("Documentos/bbbbbbbbbbbb-Nómina secreta.pdf"); val tirado = pon("Documentos/cccccccccccc-Multa secreta.pdf"); assertEquals(1, Trash.move(listOf(tirado.path)).moved)
        pantalla(cerrada = true) {
            duplicados(); assertEquals(0, dice("secret")); assertTrue(dice("Archivo de una sección protegida") >= 2); assertEquals(1, dice("viejo.pdf"))
            onNodeWithTag("revisar-uno-a-uno").performSemanticsAction(SemanticsActions.OnClick); waitForIdle(); assertEquals(0, dice("secret"))
            chip("Papelera"); assertEquals(0, dice("secret")); assertEquals(1, dice("Archivo de una sección protegida"))
        }
        pantalla(cerrada = false) { duplicados(); assertEquals(1, dice("Contrato secreto")); chip("Papelera"); assertEquals(1, dice("Multa secreta"))
            // El mensaje se queda en la pantalla aunque después se cierre la sección.
            onNode(hasText("Restaurar") and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick); waitForIdle(); assertEquals(1, dice("Restaurado: Archivo de una sección protegida")) }
    }

    @Test fun loCompartidoTampocoEnsenaElNombre() {
        File(AppDisk.temp(), "compartir-1/Informe secreto.pdf").apply { parentFile.mkdirs(); writeBytes(ByteArray(9)) }
        File(AppDisk.temp(), "boveda-1/Clave secreta.txt").apply { parentFile.mkdirs(); writeBytes(ByteArray(9)) }
        File(AppDisk.temp(), "com.app-Inbox/Contrato secreto.pdf").apply { parentFile.mkdirs(); writeBytes(ByteArray(9)) }
        pantalla(cerrada = true) { hasta("grupo"); chip("Temporales"); assertEquals(0, dice("secret")); assertEquals(3, dice("Archivo de una sección protegida")) }
        // Lo de la bóveda no se enseña nunca aquí.
        pantalla(cerrada = false) { hasta("grupo"); chip("Temporales"); assertEquals(1, dice("Informe secreto")); assertEquals(0, dice("Clave secreta")) }
    }
}
