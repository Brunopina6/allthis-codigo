package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.CountdownEvent
import com.allthis.ios.data.DataSearch.Target
import com.allthis.ios.data.DocItem
import com.allthis.ios.data.FamilyKind
import com.allthis.ios.data.Format
import com.allthis.ios.data.HitAct
import com.allthis.ios.data.HitActions
import com.allthis.ios.data.LocalFiles
import com.allthis.ios.data.Movement
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.Note
import com.allthis.ios.data.Rec
import com.allthis.ios.data.Repeat
import com.allthis.ios.data.ShoppingItem
import com.allthis.ios.data.Store
import com.allthis.ios.data.TaskItem
import com.allthis.ios.data.UndoCenter
import com.allthis.ios.data.clearBought
import com.allthis.ios.data.completeTasks
import com.allthis.ios.data.purgeTrashed
import com.allthis.ios.data.setNodeLocked
import com.allthis.ios.data.undoLast
import com.allthis.ios.ui.IosThemes
import com.allthis.ios.ui.SearchMemory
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
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Panel de acciones en los resultados del buscador (25-dic, 2.ª entrega del bloque). */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class AccionesBuscadorTest {
    private val hoy = Format.today()
    private val out = File("build/capturas-editor").apply { mkdirs() }
    private fun dia(n: Int) = hoy.plus(n, DateTimeUnit.DAY).toString()

    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-acciones").toFile().path)
        UndoCenter.reset(); NodeLock.lockAll(); LocalFiles.failWrites = false; Biometrics.available = "Face ID"; Biometrics.succeed = false; SearchMemory.clear()
    }
    @After fun luego() { LocalFiles.failWrites = false; NodeLock.lockAll(); UndoCenter.reset(); Biometrics.succeed = true; SearchMemory.clear() }

    private fun store() = Store().apply { update { it.copy(animationsOn = false, hapticsOn = false,
        tasks = listOf(TaskItem("t", "Seguro del coche", due = dia(-1), createdAt = 1), TaskItem("r", "Seguro mensual", due = dia(9), repeat = Repeat.MONTHLY, anchor = dia(9), createdAt = 1), TaskItem("h", "Seguro pagado", done = true, doneAt = 3, createdAt = 1)),
        shopping = listOf(ShoppingItem("s", "Seguro para la puerta")), notes = listOf(Note("n", "Seguro de casa", "Llamar", createdAt = 1, updatedAt = 1)),
        events = listOf(CountdownEvent("e", "Fin del seguro", hoy.toString(), dia(30)), CountdownEvent("f", "Cumple seguro", hoy.toString(), dia(40), familyKind = FamilyKind.BIRTHDAY, memberId = "x")),
        movements = listOf(Movement("m", 1200, false, "Seguro", date = dia(0), createdAt = 1)),
        docs = listOf(DocItem("d", "Póliza del seguro", "p.pdf", "Docs/p.pdf", inInbox = true), DocItem("l", "Seguro en la web", "", "", url = "https://ejemplo.es/seguro")), records = listOf(Rec("c", "contact", "Seguro Pérez"))) } }
    private fun Store.hace(kind: String, id: String) = HitActions.of(data.value, kind, id).map { it.act }
    private val aviso get() = UndoCenter.notice.value?.text

    @Test fun cadaUnoOfreceLoSuyo() {
        val s = store()
        assertEquals(listOf(HitAct.DONE, HitAct.DATE, HitAct.DELETE), s.hace(Target.TASK, "t")); assertEquals(listOf(HitAct.DONE, HitAct.DELETE), s.hace(Target.TASK, "h")); assertEquals(listOf(HitAct.BOUGHT, HitAct.DELETE), s.hace(Target.SHOP, "s"))
        assertEquals(listOf(HitAct.FAV, HitAct.PIN, HitAct.DELETE), s.hace(Target.NOTE, "n")); assertEquals(listOf(HitAct.PIN, HitAct.DELETE), s.hace(Target.EVENT, "e")); assertEquals(listOf(HitAct.DELETE), s.hace(Target.MOVEMENT, "m"))
        // Un documento no se borra desde aquí; «Listo» solo en la bandeja y la dirección solo en los enlaces. Un cumpleaños de Familia, tampoco.
        assertEquals(listOf(HitAct.FAV, HitAct.READY), s.hace(Target.DOC, "d")); assertEquals(listOf(HitAct.FAV, HitAct.LINK), s.hace(Target.DOC, "l")); assertEquals(listOf(HitAct.PIN), s.hace(Target.EVENT, "f"))
        for ((k, id) in listOf(Target.REC to "c", Target.TASK to "no", Target.NOTE to "t", Target.QR to "q", Target.FILE to "a", "" to "")) assertTrue(s.hace(k, id).isEmpty(), "$k $id")
    }

    @Test fun hacenLoQueDicenYVuelven() {
        val s = store(); val antes = s.data.value; fun texto(k: String, id: String, a: HitAct) = HitActions.of(s.data.value, k, id).first { it.act == a }.text
        fun dosVeces(k: String, id: String, a: HitAct, uno: String, otro: String, dicho: String, vuelta: String) { assertEquals(uno, texto(k, id, a)); HitActions.run(s, k, id, a); assertEquals(dicho, aviso); assertEquals(otro, texto(k, id, a)); HitActions.run(s, k, id, a); assertEquals(vuelta, aviso); assertEquals(uno, texto(k, id, a)) }
        dosVeces(Target.SHOP, "s", HitAct.BOUGHT, "Marcar como comprado", "Marcar como pendiente", "Marcado como comprado.", "Vuelve a estar por comprar.")
        dosVeces(Target.DOC, "d", HitAct.FAV, "Marcar como favorito", "Quitar de favoritos", "Añadido a favoritos.", "Ya no está en favoritos.")
        dosVeces(Target.NOTE, "n", HitAct.FAV, "Marcar como favorita", "Quitar de favoritas", "Añadida a favoritas.", "Ya no está en favoritas.")
        for ((k, id) in listOf(Target.NOTE to "n", Target.EVENT to "e")) dosVeces(k, id, HitAct.PIN, "Fijar", "Dejar de fijar", "Fijada.", "Ya no está fijada.")
        assertEquals(antes.copy(shopHistory = s.data.value.shopHistory), s.data.value)
        HitActions.run(s, Target.DOC, "d", HitAct.READY); assertFalse(s.data.value.docs.first().inInbox); assertEquals(listOf(HitAct.FAV), s.hace(Target.DOC, "d"))
        HitActions.run(s, Target.TASK, "t", HitAct.DONE); assertTrue(s.data.value.tasks.first { it.id == "t" }.done); assertTrue(s.undoLast(emptySet())); assertEquals(antes.tasks, s.data.value.tasks)
        HitActions.run(s, Target.TASK, "h", HitAct.DONE); assertFalse(s.data.value.tasks.first { it.id == "h" }.done); assertEquals("La tarea vuelve a estar pendiente.", aviso)
        HitActions.move(s, "t", dia(3)); assertEquals(dia(3), s.data.value.tasks.first { it.id == "t" }.due); HitActions.move(s, "r", dia(1)); assertEquals(dia(9), s.data.value.tasks.first { it.id == "r" }.due); assertEquals("1 se repite y no se adelanta desde aquí.", aviso)
    }

    @Test fun loBorradoVuelve() {
        for ((k, id) in listOf(Target.TASK to "t", Target.SHOP to "s", Target.NOTE to "n", Target.EVENT to "e", Target.MOVEMENT to "m")) {
            val s = store(); val antes = s.data.value; HitActions.run(s, k, id, HitAct.DELETE); assertTrue(s.hace(k, id).isEmpty(), k); assertEquals(1, s.data.value.trash.size, k); assertTrue(UndoCenter.notice.value!!.sticky)
            assertTrue(s.undoLast(emptySet())); val d = s.data.value
            assertEquals(listOf(antes.tasks.toSet(), antes.shopping.toSet(), antes.notes.toSet(), antes.events.toSet(), antes.movements.toSet()), listOf(d.tasks.toSet(), d.shopping.toSet(), d.notes.toSet(), d.events.toSet(), d.movements.toSet()), k)
        }
        // Lo que no se ofrece no se hace, aunque se pida.
        UndoCenter.reset(); val s = store(); val antes = s.data.value; HitActions.run(s, Target.DOC, "d", HitAct.DELETE); HitActions.run(s, Target.EVENT, "f", HitAct.DELETE); HitActions.move(s, "h", dia(2)); assertEquals(antes, s.data.value); assertNull(aviso)
    }

    @Test fun conLaSeccionCerradaNoSeActua() {
        val s = store(); for (n in listOf("agenda.reminders", "mind.notes", "shopping.list", "finance.main", "files.documents", "agenda.countdown")) s.setNodeLocked(n, true); val antes = s.data.value
        for ((k, id, a) in listOf(Triple(Target.TASK, "t", HitAct.DONE), Triple(Target.TASK, "t", HitAct.DELETE), Triple(Target.NOTE, "n", HitAct.FAV), Triple(Target.SHOP, "s", HitAct.BOUGHT), Triple(Target.MOVEMENT, "m", HitAct.DELETE), Triple(Target.DOC, "l", HitAct.LINK), Triple(Target.EVENT, "e", HitAct.PIN))) HitActions.run(s, k, id, a)
        HitActions.move(s, "t", dia(3)); assertEquals(antes, s.data.value); assertNull(aviso)
        NodeLock.unlock("mind.notes"); HitActions.run(s, Target.NOTE, "n", HitAct.FAV); assertTrue(s.data.value.notes.single().favorite)
    }

    @Test fun reabrirRetiraUnDeshacerQueYaNoVale() {
        val s = store(); HitActions.run(s, Target.TASK, "t", HitAct.DONE); HitActions.run(s, Target.TASK, "t", HitAct.DONE); assertEquals("La tarea vuelve a estar pendiente.", aviso); UndoCenter.dismiss(); assertNull(aviso); assertNull(UndoCenter.last)
        // De un lote de dos, reabrir una deja que se pueda deshacer la otra.
        s.completeTasks(setOf("t", "r")); HitActions.run(s, Target.TASK, "t", HitAct.DONE); UndoCenter.dismiss(); assertEquals("2 tareas hechas", aviso); assertTrue(s.undoLast(emptySet())); assertEquals(dia(9), s.data.value.tasks.first { it.id == "r" }.due)
        // Y no toca el deshacer de otra cosa.
        HitActions.run(s, Target.NOTE, "n", HitAct.DELETE); HitActions.run(s, Target.TASK, "h", HitAct.DONE); UndoCenter.dismiss(); assertEquals("Nota borrada: «Seguro de casa»", aviso)
    }

    @Test fun resultadosConIdentificadoresParecidosNoCierranLaApp() {
        // Notas traídas de Android: «a-notes-1» en el puesto 11 y «a-notes-11» en el 1 acababan con la misma clave.
        val s = Store(); val ids = listOf(100, 11) + (20..28) + listOf(1, 99); s.update { it.copy(animationsOn = false, notes = ids.mapIndexed { i, n -> Note("a-notes-$n", "Seguro", "x", createdAt = 1, updatedAt = 1_800_000_000_000 - i * 86_400_000L) }) }
        SearchMemory.query = "seguro"; assertEquals(ids.map { "a-notes-$it" }, com.allthis.ios.data.DataSearch.search(s.data.value, "seguro", max = 100, group = null, requireAll = true).map { it.id })
        en(s, 430, 2400) { assertEquals(13, hay("resultado")) }
    }

    @Test fun siNoSeGuardaSeDice() {
        val s = store(); LocalFiles.failWrites = true; HitActions.run(s, Target.NOTE, "n", HitAct.FAV); assertTrue(aviso!!.startsWith("Ojo: no se ha podido guardar"))
    }

    @Test fun quitarCompradosSePuedeDeshacer() {
        val s = store(); s.clearBought(); assertNull(aviso)
        val lista = listOf(ShoppingItem("a", "Pan", done = true), ShoppingItem("b", "Leche"), ShoppingItem("c", "Café", done = true)); s.update { it.copy(shopping = lista) }
        LocalFiles.failWrites = true; s.clearBought(); assertEquals(lista, s.data.value.shopping); assertNull(aviso); LocalFiles.failWrites = false
        s.clearBought(); assertEquals(listOf("b"), s.data.value.shopping.map { it.id }); assertEquals("2 productos quitados", aviso); assertEquals(2, s.data.value.trash.size)
        LocalFiles.failWrites = true; assertFalse(s.undoLast(emptySet())); assertEquals(1, s.data.value.shopping.size); LocalFiles.failWrites = false
        assertFalse(s.undoLast(setOf("shopping.list"))); s.purgeTrashed(s.data.value.trash.first { it.label == "Café" }.id)
        assertTrue(s.undoLast(emptySet())); assertEquals(setOf("a", "b"), s.data.value.shopping.map { it.id }.toSet()); assertTrue(s.data.value.trash.isEmpty()); assertEquals("1 vuelve a la lista.", aviso)
        s.clearBought(); s.data.value.trash.map { it.id }.forEach { s.purgeTrashed(it) }; assertFalse(s.undoLast(emptySet())); assertEquals("No hay nada que deshacer.", aviso)
    }

    // ───────────── Pantalla ─────────────

    private fun en(s: Store, w: Int = 390, alto: Int = 844, letra: Float = 1f, px: Float = 1f, prueba: SkikoComposeUiTest.() -> Unit) =
        runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) { SearchMemory.query = "seguro"; setContent { AllThisIosApp(s, Screen.Search) }; waitForIdle(); prueba() }
    private fun SkikoComposeUiTest.hay(tag: String) = onAllNodesWithTag(tag).fetchSemanticsNodes().size
    private fun SkikoComposeUiTest.abre(tag: String) { onNodeWithTag("lista-buscar").performScrollToNode(hasTestTag("acciones-$tag")); onNodeWithTag("acciones-$tag").performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.toca(tag: String) { onNodeWithTag(tag).performScrollTo().performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.dice(tag: String) = onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()

    @Test fun desdeElBuscadorSinSalir() {
        val s = store(); en(s) {
            onNodeWithTag("lista-buscar").performScrollToNode(androidx.compose.ui.test.hasText("Seguro Pérez")); waitForIdle(); assertEquals(0, hay("acciones-${Target.REC}-c")); abre("tarea-t"); toca("accion-DONE"); assertEquals(0, hay("acciones")); assertEquals(1, hay("lista-buscar")); assertTrue(s.data.value.tasks.first { it.id == "t" }.done)
            onNodeWithTag("deshacer").performClick(); waitForIdle(); assertFalse(s.data.value.tasks.first { it.id == "t" }.done)
            abre("tarea-t"); toca("accion-DATE"); assertEquals(1, onAllNodesWithText("Cambiar la fecha de «Seguro del coche»").fetchSemanticsNodes().size); onAllNodesWithText("Mañana").onLast().performClick(); waitForIdle(); onNodeWithTag("elegir-cambiar").performClick(); waitForIdle(); assertEquals(dia(1), s.data.value.tasks.first { it.id == "t" }.due); assertEquals(0, hay("elegir-cambiar"))
            abre("nota-n"); toca("accion-DELETE"); assertEquals("Nota borrada: «Seguro de casa»", dice("barra-deshacer-texto")); assertEquals(0, hay("acciones-nota-n")); onNodeWithTag("deshacer").performClick(); waitForIdle(); assertEquals(1, s.data.value.notes.size)
            abre("compra-s"); toca("accion-BOUGHT"); assertEquals("Marcado como comprado.", dice("barra-deshacer-texto"))
            abre("tarea-t"); toca("accion-abrir"); assertEquals(1, hay("guardar-tarea"))
        }
    }

    @Test fun siDesapareceOSeCierraElPanelSeVa() {
        val s = store().apply { setNodeLocked("agenda.reminders", true); setNodeLocked("mind.notes", true) }; NodeLock.unlock("agenda.reminders"); NodeLock.unlock("mind.notes")
        en(s) {
            abre("compra-s"); s.update { it.copy(shopping = emptyList()) }; waitForIdle(); assertEquals(0, hay("acciones"))
            abre("nota-n"); assertEquals(1, hay("acciones")); NodeLock.lockAll(); waitForIdle(); assertEquals(0, hay("acciones")); assertEquals(0, hay("acciones-nota-n"))
            // Al abrirla otra vez, el panel no reaparece solo.
            NodeLock.unlock("mind.notes"); NodeLock.unlock("agenda.reminders"); waitForIdle(); assertEquals(0, hay("acciones"))
            abre("tarea-t"); toca("accion-DATE"); assertEquals(1, hay("elegir-cambiar")); NodeLock.lockAll(); waitForIdle(); assertEquals(0, hay("elegir-cambiar"))
        }
    }

    @Test fun botonesGrandesYUltimoResultadoALaVista() {
        for ((w, alto, letra) in listOf(Triple(320, 568, 2f), Triple(430, 932, 1f))) { UndoCenter.reset(); en(store(), w, alto, letra) {
            abre("tarea-t"); for (b in listOf("accion-abrir", "accion-DONE", "accion-DATE", "accion-DELETE")) { onNodeWithTag(b).performScrollTo().assertIsDisplayed(); assertTrue(onNodeWithTag(b).fetchSemanticsNode().size.height >= 48, b) }; toca("accion-DONE")
            abre("nota-n"); assertTrue(hay("acciones") == 1, "la barra de deshacer no deja llegar a $w"); onNodeWithTag("accion-cerrar").performClick(); waitForIdle(); val b = onNodeWithTag("acciones-nota-n").fetchSemanticsNode(); assertTrue(b.size.width >= 48 && b.size.height >= 48 && b.config[SemanticsProperties.ContentDescription].isNotEmpty())
        } }
    }

    @Test fun laBarraNoTapaElUltimoResultado() = en(store(), 320, 568, 2f) {
        abre("tarea-t"); toca("accion-DONE"); repeat(6) { onNodeWithTag("lista-buscar").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.ScrollBy) { it(0f, 20_000f) }; waitForIdle() }
        val abajo = onAllNodesWithTag("resultado").fetchSemanticsNodes().filter { it.layoutInfo.isPlaced }.maxOf { it.positionInRoot.y + it.size.height }; val barra = onNodeWithTag("barra-deshacer").fetchSemanticsNode().positionInRoot.y
        assertTrue(abajo <= barra, "$abajo $barra")
    }

    @Test fun cabeYSeCaptura() {
        org.junit.Assume.assumeTrue(System.getenv("SIN_CAPTURAS") == null)
        fun SkikoComposeUiTest.foto(n: String) { waitForIdle(); File(out, "acciones_$n.png").writeBytes(Image.makeFromBitmap(onAllNodes(isRoot()).onLast().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        for ((w, alto) in listOf(320 to 568, 430 to 932)) for (letra in listOf(1f, 1.5f, 2f)) { val n = "${w}_${(letra * 100).toInt()}"; UndoCenter.reset()
            en(store(), w, alto, letra, 2f) { onNodeWithTag("lista-buscar").performScrollToNode(hasTestTag("acciones-tarea-t")); foto("0lista_$n"); abre("tarea-t"); foto("1panel_$n"); toca("accion-DONE"); foto("2barra_$n") } }
        for (tema in IosThemes.all) { UndoCenter.reset(); en(store().apply { update { it.copy(themeKey = tema.key) } }, px = 2f) { abre("nota-n"); foto("tema_${tema.key}") } }
    }
}
