package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollToNodeAction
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
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.DataSearch
import com.allthis.ios.data.DocItem
import com.allthis.ios.data.LocalFiles
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.Note
import com.allthis.ios.data.Rec
import com.allthis.ios.data.Relations
import com.allthis.ios.data.Store
import com.allthis.ios.data.TaskItem
import com.allthis.ios.data.UndoCenter
import com.allthis.ios.data.link
import com.allthis.ios.data.setNodeLocked
import com.allthis.ios.data.undoLast
import com.allthis.ios.ui.IosThemes
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** «Relacionado» en notas y tareas (25-dic): enlazar, ir y volver sin perder lo escrito. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class RelacionadoAgendaTest {
    private val out = File("build/capturas-editor").apply { mkdirs() }
    private val N = DataSearch.Target.NOTE; private val TA = DataSearch.Target.TASK; private val D = DataSearch.Target.DOC; private val R = DataSearch.Target.REC

    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-relagenda").toFile().path)
        UndoCenter.reset(); NodeLock.lockAll(); LocalFiles.failWrites = false; Biometrics.available = "Face ID"; Biometrics.succeed = true
    }
    @After fun luego() { NodeLock.lockAll(); UndoCenter.reset(); Biometrics.succeed = true }

    private fun store() = Store().apply { update { it.copy(
        notes = listOf(Note("n", "Medidas", "Salón", createdAt = 1, updatedAt = 1)), tasks = listOf(TaskItem("t", "Pedir cita", due = "2027-01-10", createdAt = 1), TaskItem("u", "Otra tarea", createdAt = 2)),
        docs = listOf(DocItem("d", "Contrato", "c.pdf", "docs/c.pdf")), records = listOf(Rec("g", "errand", "Renovar DNI")), animationsOn = false, hapticsOn = false) }
        link(Relations.Ref(TA, "t"), Relations.Ref(R, "g")); link(Relations.Ref(N, "n"), Relations.Ref(D, "d")) }
    private fun Store.t(id: String) = data.value.tasks.first { it.id == id }
    private fun en(s: Store, inicio: Screen, w: Int = 390, alto: Int = 844, letra: Float = 1f, px: Float = 1f, prueba: SkikoComposeUiTest.() -> Unit) =
        runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) { setContent { AllThisIosApp(s, inicio) }; waitForIdle(); prueba() }
    private fun SkikoComposeUiTest.hay(tag: String) = onAllNodesWithTag(tag).fetchSemanticsNodes().size
    private fun SkikoComposeUiTest.toca(tag: String) { onNodeWithTag(tag).performScrollTo().performClick(); waitForIdle() }
    /** En una lista que solo crea lo que se ve. */
    private fun SkikoComposeUiTest.lleva(tag: String) { onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasTestTag(tag)); waitForIdle() }
    private fun SkikoComposeUiTest.vuelve() { onNodeWithContentDescription("Volver").performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.escrito(tag: String) = onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.EditableText].text

    @Test fun enlazarUnaNotaConUnaTarea() {
        val s = store(); en(s, Screen.NoteEdit("n")) {
            assertEquals(1, hay("relacionado-$D:d")); toca("relacionado-enlazar"); onNodeWithTag("relacionado-buscar").performScrollTo().performTextInput("otra"); waitForIdle(); toca("relacionado-candidato-$TA:u"); assertEquals(1, hay("relacionado-$TA:u"))
        }
        // Se ve desde el otro lado, y ninguno de los dos cambia.
        en(s, Screen.TaskEdit("u")) { assertEquals(1, hay("relacionado-$N:n")); toca("relacionado-quitar-$N:n"); assertEquals(0, hay("relacionado-$N:n")) }
        assertEquals(store().data.value.notes, s.data.value.notes); assertEquals(store().data.value.tasks, s.data.value.tasks); assertEquals(2, s.data.value.links.size)
        // Sin guardar todavía no hay a qué enlazar.
        en(store(), Screen.NoteEdit(null)) { assertEquals(0, hay("relacionado")) }; en(store(), Screen.TaskEdit(null)) { assertEquals(0, hay("relacionado")) }
    }

    @Test fun irYVolverConservaLoEscrito() {
        val s = store(); en(s, Screen.TaskEdit("t")) {
            onNodeWithTag("tarea-editar-titulo").performTextReplacement("Pedir cita ya"); waitForIdle(); toca("relacionado-$R:g"); assertEquals(0, hay("tarea-editar-titulo")); assertEquals("Pedir cita", s.t("t").title); vuelve(); assertEquals("Pedir cita ya", escrito("tarea-editar-titulo"))
            onNodeWithTag("guardar-tarea").performClick(); waitForIdle(); assertEquals(store().t("t").copy(title = "Pedir cita ya"), s.t("t")); assertEquals(2, s.data.value.links.size)
        }
        // Volver atrás sin guardar lo descarta, como siempre.
        val o = store(); en(o, Screen.Tasks) { onAllNodesWithText("Otra tarea").onLast().performClick(); waitForIdle(); onNodeWithTag("tarea-editar-titulo").performTextReplacement("X"); vuelve(); onAllNodesWithText("Otra tarea").onLast().performClick(); waitForIdle(); assertEquals("Otra tarea", escrito("tarea-editar-titulo")) }
        val n = store(); en(n, Screen.NoteEdit("n")) { onNodeWithTag("nota-texto").performTextReplacement("Salón y cocina"); waitForIdle(); toca("relacionado-$D:d"); assertEquals("Salón y cocina", n.data.value.notes.single().body); vuelve(); assertEquals("Salón y cocina", escrito("nota-texto")) }
    }

    /** Si la tarea cambia por otro lado, solo se conserva lo tocado aquí; si se borra, no se crea otra. */
    @Test fun laTareaCambiaMientrasTanto() {
        val s = store(); en(s, Screen.TaskEdit("t")) {
            onNodeWithTag("tarea-editar-titulo").performTextReplacement("Nuevo título"); waitForIdle(); toca("relacionado-$R:g"); s.update { d -> d.copy(tasks = d.tasks.map { if (it.id == "t") it.copy(title = "Cambiado fuera", due = "2027-03-05", notes = "Llevar foto", priority = 2, pinned = true, time = "09:30", remind = false, nagMinutes = 10, nagMax = 5, nagPaused = true, reminder = true, repeat = "WEEKLY", every = 2, anchor = "2027-03-05", placeId = "p", placeLeave = true) else it }) }; vuelve()
            assertEquals("Nuevo título", escrito("tarea-editar-titulo"))
            // Escribir a mano lo que había antes también cuenta: no lo cambia por lo de fuera.
            onNodeWithTag("tarea-editar-titulo").performTextReplacement("Pedir cita"); waitForIdle(); assertEquals("Pedir cita", escrito("tarea-editar-titulo")); onNodeWithTag("tarea-editar-titulo").performTextReplacement("Nuevo título"); waitForIdle()
            val fuera = s.t("t"); onNodeWithTag("guardar-tarea").performClick(); waitForIdle(); assertEquals(fuera.copy(title = "Nuevo título"), s.t("t"))
        }
        val o = store(); en(o, Screen.TaskEdit("t")) { onNodeWithTag("tarea-editar-titulo").performTextReplacement("Nuevo"); waitForIdle(); toca("relacionado-$R:g"); o.deleteTask("t"); vuelve(); assertEquals(1, onAllNodesWithText("Esta tarea ya no existe").fetchSemanticsNodes().size); assertEquals(0, hay("guardar-tarea")); assertEquals(1, o.data.value.tasks.size) }
    }

    /** La misma nota abierta dos veces: ni queda en blanco al recuperarla ni un texto viejo pisa al nuevo. */
    @Test fun laMismaNotaDosVeces() {
        val s = store(); en(s, Screen.NoteEdit("n")) {
            // nota → documento → la misma nota; se borra arriba, se vuelve abajo y se deshace.
            toca("relacionado-$D:d"); lleva("relacionado-$N:n"); toca("relacionado-$N:n"); onNodeWithContentDescription("Borrar nota").performClick(); waitForIdle(); vuelve(); assertEquals(1, onAllNodesWithText("Esta nota ya no existe").fetchSemanticsNodes().size)
            assertTrue(s.undoLast(emptySet())); waitForIdle(); assertEquals("Medidas", escrito("nota-titulo")); assertEquals("Salón", escrito("nota-texto")); onNodeWithContentDescription("Marcar como favorita").performClick(); vuelve()
            assertEquals(store().data.value.notes.single().copy(favorite = true), s.data.value.notes.single().copy(updatedAt = 1))
        }
        val o = store(); en(o, Screen.NoteEdit("n")) {
            onNodeWithTag("nota-titulo").performTextReplacement("Mi título"); waitForIdle(); o.saveNote("n", "Otro título", "Salón y cocina"); waitForIdle(); assertEquals("Mi título", escrito("nota-titulo")); assertEquals("Salón y cocina", escrito("nota-texto")); vuelve()
            assertEquals("Mi título" to "Salón y cocina", o.data.value.notes.single().let { it.title to it.body })
        }
        // Sin tocar nada aquí, sigue cada cambio de fuera, no solo el primero, y al salir no devuelve ninguno.
        val v = store(); en(v, Screen.NoteEdit("n")) {
            for (i in 1..2) { v.saveNote("n", "Título $i", "Texto $i"); waitForIdle(); assertEquals("Título $i" to "Texto $i", escrito("nota-titulo") to escrito("nota-texto")) }
            val fuera = v.data.value.notes; vuelve(); assertEquals(fuera, v.data.value.notes)
        }
    }

    /** El bloqueo de la app tapa la pantalla, pero no tira lo que estaba a medio escribir. */
    @Test fun elBloqueoNoTiraLoEscrito() {
        for (enOtra in listOf(true, false)) { val s = store(); s.update { it.copy(lockOn = true, lockAfterSeconds = 0) }; Biometrics.succeed = true; en(s, Screen.TaskEdit("t")) {
            onNodeWithTag("tarea-editar-titulo").performTextReplacement("Pedir cita ya"); waitForIdle(); if (enOtra) toca("relacionado-$R:g")
            Biometrics.succeed = false; Biometrics.background!!.invoke(); waitForIdle(); assertEquals(0, hay("tarea-editar-titulo") + hay("relacionado")); assertEquals(0, onAllNodesWithText("Pedir cita ya").fetchSemanticsNodes().size)
            Biometrics.succeed = true; Biometrics.foreground!!.invoke(); waitForIdle(); if (enOtra) { assertEquals(0, hay("tarea-editar-titulo")); vuelve() }; assertEquals("Pedir cita ya", escrito("tarea-editar-titulo")); assertEquals("Pedir cita", s.t("t").title)
        } }
    }

    /** Lo mismo cuando solo se cierra la sección, con la app sin bloquear. */
    @Test fun cerrarLaSeccionNoTiraLoEscrito() {
        for (id in listOf("t", null)) { val s = store(); s.setNodeLocked("agenda.reminders", true); NodeLock.unlock("agenda.reminders"); en(s, Screen.TaskEdit(id)) {
            onNodeWithTag("tarea-editar-titulo").performTextReplacement("Pedir cita ya"); waitForIdle(); Biometrics.succeed = false; NodeLock.lockAll(); waitForIdle()
            assertEquals(1, hay("nodo-bloqueado")); assertEquals(0, hay("tarea-editar-titulo")); assertEquals(0, onAllNodesWithText("Pedir cita ya").fetchSemanticsNodes().size)
            NodeLock.unlock("agenda.reminders"); waitForIdle(); assertEquals(0, hay("nodo-bloqueado")); assertEquals("Pedir cita ya", escrito("tarea-editar-titulo")); assertEquals(2, s.data.value.tasks.size)
        } }
    }

    /** Una nota nueva que se guarda al bloquearse sigue siendo la misma al volver. */
    @Test fun laNotaNuevaNoSeDuplicaAlBloquear() {
        for (toda in listOf(true, false)) { val s = store(); if (toda) s.update { it.copy(lockOn = true, lockAfterSeconds = 0) } else { s.setNodeLocked("mind.notes", true); NodeLock.unlock("mind.notes") }; Biometrics.succeed = true; en(s, Screen.NoteEdit(null)) {
            fun tapa() { Biometrics.succeed = false; if (toda) Biometrics.background!!.invoke() else NodeLock.lockAll(); waitForIdle(); assertEquals(0, hay("nota-titulo")) }
            fun abre() { Biometrics.succeed = true; if (toda) Biometrics.foreground!!.invoke() else NodeLock.unlock("mind.notes"); waitForIdle() }
            // Sin escribir nada no se crea ninguna.
            tapa(); assertEquals(1, s.data.value.notes.size); abre()
            onNodeWithTag("nota-titulo").performTextReplacement("Compra"); onNodeWithTag("nota-texto").performTextReplacement("Leche"); waitForIdle(); tapa(); assertEquals(2, s.data.value.notes.size); abre()
            assertEquals("Compra" to "Leche", escrito("nota-titulo") to escrito("nota-texto")); assertEquals(1, hay("relacionado")); onNodeWithTag("nota-texto").performTextReplacement("Leche y pan"); waitForIdle(); onNodeWithTag("guardar").performClick(); waitForIdle()
            assertEquals(listOf("Salón", "Leche y pan"), s.data.value.notes.map { it.body })
        }
        }
        // Y se puede borrar desde ahí.
        val b = store(); b.setNodeLocked("mind.notes", true); NodeLock.unlock("mind.notes"); en(b, Screen.NoteEdit(null)) { onNodeWithTag("nota-titulo").performTextReplacement("Compra"); waitForIdle(); Biometrics.succeed = false; NodeLock.lockAll(); waitForIdle(); NodeLock.unlock("mind.notes"); waitForIdle(); onNodeWithContentDescription("Borrar nota").performClick(); waitForIdle(); assertEquals(listOf("n"), b.data.value.notes.map { it.id }); assertEquals("Compra", b.data.value.trash.single().label) }
    }

    @Test fun dosNotasNuevasSonDos() {
        val d = store(); en(d, Screen.Notes) { for (t in listOf("Una", "Dos")) { onNodeWithContentDescription("Nueva nota").performClick(); waitForIdle(); assertEquals("", escrito("nota-titulo")); onNodeWithTag("nota-titulo").performTextReplacement(t); waitForIdle(); vuelve() }; assertEquals(listOf("Medidas", "Una", "Dos"), d.data.value.notes.map { it.title }) }
    }

    /** El aviso de enlace quitado no dice el nombre de algo cuya sección se acaba de cerrar. */
    @Test fun quitarUnEnlaceNoEnseñaLoProtegido() {
        val s = store(); s.setNodeLocked("files.documents", true); NodeLock.unlock("files.documents"); en(s, Screen.NoteEdit("n")) {
            toca("relacionado-quitar-$D:d"); assertEquals(1, hay("relacionado-deshacer")); NodeLock.lockAll(); waitForIdle(); assertEquals(0, onAllNodesWithText("Contrato", substring = true).fetchSemanticsNodes().size); assertEquals(0, hay("relacionado-deshacer"))
            NodeLock.unlock("files.documents"); waitForIdle(); toca("relacionado-deshacer"); assertEquals(1, hay("relacionado-$D:d"))
        }
    }

    @Test fun loProtegidoNoSale() {
        val s = store(); s.setNodeLocked("files.documents", true); en(s, Screen.NoteEdit("n")) {
            assertEquals(0, hay("relacionado-$D:d")); assertEquals(0, onAllNodesWithText("Contrato", substring = true).fetchSemanticsNodes().size); toca("relacionado-enlazar"); onNodeWithTag("relacionado-buscar").performScrollTo().performTextInput("contrato"); waitForIdle(); assertEquals(0, hay("relacionado-candidato-$D:d")); assertEquals(2, s.data.value.links.size)
            NodeLock.unlock("files.documents"); waitForIdle(); assertEquals(1, hay("relacionado-$D:d"))
        }
    }

    @Test fun cabeYSeCaptura() {
        org.junit.Assume.assumeTrue(System.getenv("SIN_CAPTURAS") == null)
        fun SkikoComposeUiTest.foto(n: String) { waitForIdle(); File(out, "relagenda_$n.png").writeBytes(Image.makeFromBitmap(onAllNodes(isRoot()).onLast().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        for ((w, alto) in listOf(320 to 568, 430 to 932)) for (letra in listOf(1f, 1.5f, 2f)) { val n = "${w}_${(letra * 100).toInt()}"
            en(store(), Screen.NoteEdit("n"), w, alto, letra, 2f) { onNodeWithTag("relacionado-enlazar").performScrollTo(); foto("nota_$n") }
            en(store(), Screen.TaskEdit("t"), w, alto, letra, 2f) { onNodeWithTag("relacionado-enlazar").performScrollTo(); foto("tarea_$n"); toca("relacionado-enlazar"); onNodeWithTag("relacionado-buscar").performScrollTo().performTextInput("otra"); waitForIdle(); onNodeWithTag("relacionado-cerrar").performScrollTo(); foto("buscar_$n") } }
        for (tema in IosThemes.all) en(store().apply { update { it.copy(themeKey = tema.key) } }, Screen.TaskEdit("t"), px = 2f) { onNodeWithTag("relacionado-enlazar").performScrollTo(); foto("tema_${tema.key}") }
        assertTrue(File(out, "relagenda_nota_320_200.png").length() > 0)
    }
}
