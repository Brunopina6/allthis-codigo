package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.DeletedItems
import com.allthis.ios.data.Format
import com.allthis.ios.data.LocalFiles
import com.allthis.ios.data.LotEnd
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.NotificationActions
import com.allthis.ios.data.ReminderPlan
import com.allthis.ios.data.Repeat
import com.allthis.ios.data.ShakeBridge
import com.allthis.ios.data.Store
import com.allthis.ios.data.TaskItem
import com.allthis.ios.data.TaskLots
import com.allthis.ios.data.TrashKind
import com.allthis.ios.data.UndoCenter
import com.allthis.ios.data.Undoable
import com.allthis.ios.data.completeTasks
import com.allthis.ios.data.moveTask
import com.allthis.ios.data.moveTasks
import com.allthis.ios.data.purgeTrashed
import com.allthis.ios.data.restoreTrashed
import com.allthis.ios.data.setNodeLocked
import com.allthis.ios.data.trashTasks
import com.allthis.ios.data.undo
import com.allthis.ios.data.undoLast
import com.allthis.ios.ui.IosThemes
import com.allthis.ios.ui.quickDays
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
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

/** Elegir varias tareas y «Deshacer» común (25-dic). Lo que lee VoiceOver y el gesto de agitar solo se comprueban en un iPhone. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class TareasLoteTest {
    private val hoy = Format.today()
    private val out = File("build/capturas-editor").apply { mkdirs() }
    private fun dia(n: Int) = hoy.plus(n, DateTimeUnit.DAY).toString()

    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-lotes").toFile().path)
        UndoCenter.reset(); NodeLock.lockAll(); LocalFiles.failWrites = false; Biometrics.available = "Face ID"; Biometrics.succeed = true
    }
    @After fun luego() { LocalFiles.failWrites = false; NodeLock.lockAll(); UndoCenter.reset() }

    private fun con(vararg t: TaskItem) = Store().apply { update { it.copy(tasks = t.toList(), animationsOn = false, hapticsOn = false) } }
    private fun t(id: String, due: String? = null) = TaskItem(id, "Tarea $id", due = due, createdAt = 1)
    private fun serie(id: String, due: String, regla: String = Repeat.WEEKLY) = t(id, due).copy(repeat = regla, anchor = due, snoozeUntil = "${due}T10:00", snoozeCount = 2)
    private fun Store.tareas() = data.value.tasks.sortedBy { it.id }
    private val aviso get() = UndoCenter.notice.value?.text
    private fun Store.deshace() = undo(assertNotNull(UndoCenter.last))

    // ───────────── Datos ─────────────

    @Test fun borrarVariasEsUnaEscrituraYVuelvenTodas() {
        val s = con(t("a"), t("b"), t("c"), t("d")); val antes = s.tareas()
        assertEquals(LotEnd.DONE, s.trashTasks(setOf("a", "c", "d", "no-existe")).end)
        assertEquals(listOf("b"), s.tareas().map { it.id }); assertEquals(3, s.data.value.trash.size); assertEquals("3 tareas borradas", aviso)
        // Está en el archivo, no solo en la memoria.
        assertEquals(1, Store().data.value.tasks.size)
        assertTrue(s.deshace()); assertEquals(antes, s.tareas()); assertTrue(s.data.value.trash.isEmpty()); assertEquals("3 tareas como estaban.", aviso)
        assertEquals(antes, Store().tareas())
        // Deshacer solo cuenta una vez.
        assertNull(UndoCenter.last); assertFalse(s.undoLast(emptySet())); assertEquals(antes, s.tareas()); assertEquals("No hay nada que deshacer.", aviso)
    }

    @Test fun completarConUnaQueSeRepite() {
        val s = con(t("a", dia(0)), serie("r", dia(-1)), t("h").copy(done = true, doneAt = 5)); val antes = s.tareas()
        assertEquals(LotEnd.DONE, s.completeTasks(setOf("a", "r", "h")).end); assertEquals("2 tareas hechas. 1 ya estaba hecha.", aviso)
        val d = s.data.value.tasks.associateBy { it.id }
        assertTrue(d.getValue("a").done); assertEquals(dia(6), d.getValue("r").due); assertFalse(d.getValue("r").done); assertTrue(d.getValue("r-${dia(-1)}").done); assertEquals(antes.first { it.id == "h" }, d["h"])
        // La serie vuelve exacta, con lo pospuesto y las veces, y su copia desaparece.
        assertTrue(s.deshace()); assertEquals(antes, s.tareas())
    }

    @Test fun loCambiadoDespuesNoSePisa() {
        val s = con(t("a", dia(0)), serie("r", dia(-1)))
        s.completeTasks(setOf("a", "r")); s.update { d -> d.copy(tasks = d.tasks.map { if (it.id == "r") it.copy(title = "Otro nombre") else it }) }
        val r = s.tareas().filter { it.id != "a" }
        assertTrue(s.deshace()); assertEquals(r, s.tareas().filter { it.id != "a" }); assertFalse(s.tareas().first().done)
        assertEquals("1 tarea como estaba. 1 ha cambiado después y se queda como está.", aviso)
    }

    @Test fun laSerieYSuCopiaReabiertaALaVez() {
        // La copia de ayer se reabrió (pendiente) y la serie está otra vez en ese día: al completar las dos no se pisan ni se pierde nada.
        val copia = t("r-${dia(-1)}", dia(-1)); val r = serie("r", dia(-1))
        for (orden in listOf(listOf(copia, r), listOf(r, copia))) {
            val s = con(*orden.toTypedArray()); val antes = s.tareas()
            s.completeTasks(setOf("r", copia.id)); assertTrue(s.tareas().first { it.id == copia.id }.done); assertEquals(dia(6), s.tareas().first { it.id == "r" }.due); assertEquals(2, s.tareas().size)
            assertEquals("2 tareas hechas", aviso); assertTrue(s.deshace()); assertEquals(antes, s.tareas())
        }
    }

    @Test fun cambiarLaFecha() {
        val s = con(t("a", dia(-3)).copy(time = "09:30", snoozeUntil = "${dia(1)}T08:00", snoozeCount = 3), t("sin"), t("h", dia(0)).copy(done = true), t("ya", dia(4)), serie("tarde", dia(1)), serie("pronto", dia(7)))
        val antes = s.tareas()
        assertEquals(LotEnd.DONE, s.moveTasks(antes.map { it.id }.toSet(), dia(4)).end); val d = s.data.value.tasks.associateBy { it.id }
        assertEquals(antes.first { it.id == "a" }.copy(due = dia(4), snoozeUntil = null, snoozeCount = 0), d["a"]); assertEquals(dia(4), d.getValue("sin").due)
        // La que se repite se mueve esta vez y sigue contando desde su día; la que se adelantaría no se toca, y se dice.
        assertEquals(dia(4) to dia(1), d.getValue("tarde").let { it.due to it.anchor }); assertEquals(antes.first { it.id == "pronto" }, d["pronto"])
        assertEquals(antes.first { it.id == "h" }, d["h"]); assertEquals(antes.first { it.id == "ya" }, d["ya"])
        assertEquals("3 tareas pasan al ${Format.date(dia(4))}. 1 se repite y no se adelanta desde aquí. 2 no han cambiado.", aviso)
        assertTrue(s.deshace()); assertEquals(antes, s.tareas())
    }

    @Test fun fechasQueNoValenYNadaQueCambiar() {
        val s = con(t("a", dia(1)), serie("r", dia(7)), t("h").copy(done = true)); val antes = s.data.value
        assertEquals(LotEnd.NOTHING, s.moveTasks(setOf("a"), dia(-1)).end); assertEquals(LotEnd.NOTHING, s.moveTasks(setOf("a"), "mañana").end)
        assertEquals("1 se repite y no se adelanta desde aquí.", s.moveTasks(setOf("r"), dia(2)).let { assertEquals(LotEnd.NOTHING, it.end); it.text })
        assertEquals(LotEnd.NOTHING, s.completeTasks(setOf("h")).end); assertEquals(LotEnd.NOTHING, s.trashTasks(emptySet()).end); assertEquals("", s.trashTasks(setOf("x")).text)
        assertEquals(antes, s.data.value); assertNull(UndoCenter.last); assertNull(aviso)
        // Con la misma fecha pero pospuesta, sí cambia: deja de estar pospuesta.
        val p = con(t("p", dia(0)).copy(snoozeUntil = "${dia(1)}T09:00")); assertEquals(LotEnd.DONE, p.moveTasks(setOf("p"), dia(0)).end); assertNull(p.tareas().single().snoozeUntil)
    }

    @Test fun sinPoderGuardarNoCambiaNadaNiAlDeshacer() {
        val s = con(t("a", dia(0)), t("b")); val antes = s.data.value; LocalFiles.failWrites = true
        for (r in listOf(s.trashTasks(setOf("a")), s.completeTasks(setOf("a")), s.moveTasks(setOf("a"), dia(3)))) assertEquals(LotEnd.NOT_SAVED, r.end)
        assertEquals(antes, s.data.value); assertNull(UndoCenter.last); assertNull(aviso)
        LocalFiles.failWrites = false; s.trashTasks(setOf("a", "b")); val borradas = s.data.value; val u = UndoCenter.last; LocalFiles.failWrites = true
        assertFalse(s.deshace()); assertEquals(borradas, s.data.value); assertEquals(u, UndoCenter.last); assertEquals("2 tareas borradas", aviso)
        LocalFiles.failWrites = false; assertTrue(s.deshace()); assertEquals(antes.tasks, s.data.value.tasks)
        // Lo mismo con una sola: antes decía «recuperada» sin haberlo guardado.
        s.deleteTask("a"); LocalFiles.failWrites = true; assertFalse(s.restoreTrashed(s.data.value.trash.single().id)); assertEquals("Tarea borrada", aviso); assertEquals(1, s.data.value.trash.size)
        LocalFiles.failWrites = false; assertTrue(s.deshace()); assertEquals("Tarea recuperada", aviso)
    }

    @Test fun recuperadaPorSuCuentaOBorradaDelTodo() {
        val s = con(t("a"), t("b"), t("c")); s.trashTasks(setOf("a", "b", "c")); val bin = s.data.value.trash.associate { it.label to it.id }
        s.restoreTrashed(bin.getValue("Tarea a")); s.purgeTrashed(bin.getValue("Tarea b"))
        // Recuperar una desde «Eliminados» no quita el «Deshacer» del resto.
        assertTrue(UndoCenter.last is Undoable.Tasks); UndoCenter.dismiss(); assertEquals("3 tareas borradas", aviso)
        assertTrue(s.deshace()); assertEquals(listOf("a", "c"), s.tareas().map { it.id }); assertTrue(s.data.value.trash.isEmpty())
        assertEquals("1 tarea como estaba. 2 han cambiado después y se quedan como están.", aviso)
    }

    @Test fun siYaHayOtraConElMismoIdNoSeDuplica() {
        // Por ejemplo, traída de una copia de seguridad después de borrarla.
        val s = con(t("a"), t("b")); s.trashTasks(setOf("a", "b")); val otra = t("a").copy(title = "De la copia"); s.update { it.copy(tasks = listOf(otra)) }
        assertTrue(s.deshace()); assertEquals(listOf(otra, t("b")), s.tareas()); assertEquals(listOf("Tarea a"), s.data.value.trash.map { it.label })
    }

    @Test fun laCasillaElAvisoYElLoteHacenLoMismo() {
        val base = listOf(serie("r", dia(-1), Repeat.DAILY), t("a", dia(0)).copy(snoozeUntil = "${dia(1)}T09:00")); fun Store.limpias() = tareas().map { it.copy(doneAt = null) }
        for (id in listOf("r", "a")) {
            val casilla = con(*base.toTypedArray()).apply { toggleTask(id) }; val lote = con(*base.toTypedArray()).apply { completeTasks(setOf(id)) }
            val boton = con(*base.toTypedArray()); assertTrue(NotificationActions.handle(boton, "${ReminderPlan.PREFIX}task.$id", NotificationActions.done))
            assertEquals(casilla.limpias(), lote.limpias()); assertEquals(casilla.limpias(), boton.limpias())
        }
        // Desmarcar la copia sigue devolviendo la serie a su día.
        val s = con(serie("r", dia(-1), Repeat.DAILY)); s.toggleTask("r"); s.toggleTask("r-${dia(-1)}"); assertEquals(listOf("r" to dia(-1)), s.tareas().map { it.id to it.due })
        val una = con(serie("r", dia(1))); una.moveTask("r", dia(4)); val varias = con(serie("r", dia(1))); varias.moveTasks(setOf("r"), dia(4)); assertEquals(una.tareas(), varias.tareas())
    }

    @Test fun agitarRespetaLaSeccionCerrada() {
        val s = con(t("a", dia(0))); s.completeTasks(setOf("a")); val hechas = s.data.value; val cerrada = setOf("agenda.reminders")
        assertFalse(s.undoLast(cerrada)); assertEquals(hechas, s.data.value); assertEquals("Abre la sección para deshacer.", aviso)
        assertTrue(s.undoLast(emptySet())); assertFalse(s.tareas().single().done)
        s.deleteNote(s.saveNote(null, "Secreta", "x")); assertFalse(s.undoLast(setOf("mind.notes"))); assertTrue(s.data.value.notes.isEmpty()); assertTrue(s.undoLast(cerrada)); assertEquals(1, s.data.value.notes.size)
    }

    @Test fun textosYDias() {
        assertEquals(listOf("Hoy", "Mañana", "El lunes"), quickDays(LocalDate(2026, 12, 25)).map { it.second }); assertEquals("2026-12-28", quickDays(LocalDate(2026, 12, 25)).last().first)
        assertEquals(listOf("2026-12-27" to "Hoy", "2026-12-28" to "Mañana"), quickDays(LocalDate(2026, 12, 27))); assertEquals("2027-01-04", quickDays(LocalDate(2026, 12, 28)).last().first)
        val dos = listOf(serie("x", "2026-12-20"), serie("y", "2026-12-21"), serie("z", "2026-12-31"), t("n", "2026-12-20"))
        assertEquals(listOf("2 se repiten: solo se mueven esta vez.", "1 se repite y no se adelanta desde aquí."), TaskLots.warnings(dos, "2026-12-28")); assertEquals(emptyList(), TaskLots.warnings(listOf(t("n"), serie("ya", "2026-12-28")), "2026-12-28"))
        // Varios de la papelera de una vez: los que no están se saltan y cada uno tiene su entrada.
        var k = 0; val (d, e) = DeletedItems.trashIn(con(t("a"), t("b")).data.value, TrashKind.TASK, listOf("a", "x", "b", "a"), 9) { "e${k++}" }; assertEquals(setOf("a", "b"), e.keys); assertEquals(2, d.trash.size); assertEquals(e.values.toSet(), d.trash.map { it.id }.toSet())
    }

    // ───────────── Pantalla ─────────────

    private fun en(s: Store, w: Int = 390, alto: Int = 844, letra: Float = 1f, px: Float = 1f, inicio: Screen = Screen.Tasks, prueba: SkikoComposeUiTest.() -> Unit) =
        runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) { setContent { AllThisIosApp(s, inicio) }; waitForIdle(); prueba() }
    private fun SkikoComposeUiTest.hay(tag: String) = onAllNodesWithTag(tag).fetchSemanticsNodes().size
    private fun SkikoComposeUiTest.lista(tag: String) { onNodeWithTag("lista-tareas").performScrollToNode(hasTestTag(tag)); waitForIdle() }
    private fun SkikoComposeUiTest.toca(tag: String) { onNodeWithTag(tag).performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.accion(tag: String) { onNodeWithTag(tag).performScrollTo().performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.empieza(vararg ids: String) { lista("elegir-empezar"); toca("elegir-empezar"); ids.forEach { elige(it) } }
    private fun SkikoComposeUiTest.elige(id: String) { lista("elegir-tarea-$id"); toca("elegir-tarea-$id") }
    private fun SkikoComposeUiTest.dice(tag: String) = onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()

    @Test fun elegirBorrarYDeshacer() {
        val s = con(t("a"), t("b"), t("c")); val antes = s.tareas()
        en(s) {
            empieza(); assertEquals("Toca las tareas que quieras", dice("elegir-cuantas")); onNodeWithTag("elegir-borrar").assertIsNotEnabled(); assertEquals(0, hay("tarea-titulo")); assertEquals(0, hay("fila-tarea-a"))
            elige("a"); elige("c"); assertEquals("2 elegidas", dice("elegir-cuantas")); accion("elegir-borrar")
            assertEquals(listOf("b"), s.tareas().map { it.id }); assertEquals(0, hay("elegir-barra")); assertEquals(1, hay("barra-deshacer")); assertEquals("2 tareas borradas", dice("barra-deshacer-texto"))
            // No se va sola.
            mainClock.advanceTimeBy(60_000); waitForIdle(); assertEquals(1, hay("barra-deshacer"))
            toca("deshacer"); assertEquals(antes, s.tareas()); mainClock.advanceTimeBy(9_000); waitForIdle(); assertEquals(0, hay("barra-deshacer"))
        }
    }

    @Test fun laFilaEsUnaCasilla() = en(con(t("a", dia(0)))) {
        empieza(); val fila = onNodeWithTag("elegir-tarea-a"); fila.assertIsOff(); fila.performClick(); waitForIdle(); fila.assertIsOn(); val n = fila.fetchSemanticsNode()
        assertEquals(Role.Checkbox, n.config[SemanticsProperties.Role]); assertTrue(n.config[SemanticsProperties.Text].any { it.text == "Tarea a" } && n.config[SemanticsProperties.Text].any { it.text == "Hoy" }); assertTrue(n.size.height >= 48)
        for (b in listOf("elegir-hechas", "elegir-mover", "elegir-borrar", "elegir-todas", "elegir-terminar")) assertTrue(onNodeWithTag(b).fetchSemanticsNode().size.height >= 48, b)
        assertNotNull(onNodeWithTag("elegir-cuantas").fetchSemanticsNode().config.getOrNull(SemanticsProperties.LiveRegion)); fila.performClick(); waitForIdle(); fila.assertIsOff()
    }

    @Test fun cambiarDeVistaVaciaYTodasRespetaLaVista() {
        val s = con(t("a", dia(0)), t("b", dia(5)), t("c"))
        en(s) {
            empieza("a", "b"); lista("vistas-tareas"); onNodeWithText("Sin fecha").performClick(); waitForIdle(); assertEquals("Toca las tareas que quieras", dice("elegir-cuantas"))
            // Al volver a la vista de antes, lo elegido allí no reaparece.
            onAllNodesWithText("Todas").onFirst().performClick(); waitForIdle(); assertEquals("Toca las tareas que quieras", dice("elegir-cuantas")); onNodeWithText("Sin fecha", useUnmergedTree = false).performClick(); waitForIdle()
            accion("elegir-todas"); assertEquals("1 elegida", dice("elegir-cuantas")); onNodeWithTag("elegir-todas").performScrollTo(); onNodeWithText("Ninguna").assertExists(); onNodeWithText("Hecha").assertExists(); accion("elegir-hechas")
            assertEquals(listOf("c"), s.tareas().filter { it.done }.map { it.id })
        }
    }

    @Test fun soloHechasYLasQueDesaparecen() {
        val s = con(t("a"), t("b"), t("h").copy(done = true, doneAt = 3))
        en(s) {
            empieza("h"); assertEquals(0, hay("elegir-hechas")); assertEquals(0, hay("elegir-mover")); elige("a"); elige("b"); assertEquals(1, hay("elegir-hechas")); assertEquals("3 elegidas", dice("elegir-cuantas"))
            // Un aviso, por ejemplo, la quita mientras se elige.
            s.update { d -> d.copy(tasks = d.tasks.filter { it.id != "a" }) }; waitForIdle(); assertEquals("2 elegidas", dice("elegir-cuantas"))
            accion("elegir-mover"); onNodeWithTag("elegir-cambiar").assertExists(); s.update { d -> d.copy(tasks = emptyList()) }; waitForIdle(); assertEquals(0, hay("elegir-cambiar"))
        }
    }

    @Test fun volverSaleDelModoYDeslizarNoHaceNada() {
        val s = con(t("a", dia(0)))
        en(s) {
            empieza("a"); onNodeWithTag("elegir-tarea-a").performTouchInput { swipe(Offset(width * 0.1f, centerY), Offset(width * 0.95f, centerY), 250) }; waitForIdle(); assertFalse(s.tareas().single().done)
            // Volver desde el borde: primero deja de elegir; Tareas sigue abierta.
            onRoot().performTouchInput { swipe(Offset(4f, 420f), Offset(260f, 420f), 200) }; waitForIdle(); assertEquals(0, hay("elegir-barra")); assertEquals(1, hay("lista-tareas"))
            empieza(); accion("elegir-terminar"); assertEquals(0, hay("elegir-barra")); lista("fila-tarea-a")
        }
    }

    @Test fun dobleToqueSoloAvanzaUnaVez() {
        val s = con(serie("r", dia(-1)))
        en(s) {
            empieza("r"); val b = onNodeWithTag("elegir-hechas").performScrollTo().fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.OnClick]
            runOnIdle { b.action!!.invoke(); b.action!!.invoke() }; waitForIdle(); assertEquals(dia(6), s.tareas().first { it.id == "r" }.due); assertEquals(2, s.tareas().size)
        }
    }

    @Test fun cambiarLaFechaDesdeLaPantalla() {
        val s = con(t("a", dia(-2)).copy(time = "08:00"), serie("r", dia(9)))
        en(s) {
            empieza("a", "r"); accion("elegir-mover"); onNodeWithTag("elegir-cambiar").assertIsNotEnabled(); onNodeWithText("Las que tienen hora la conservan.").assertExists()
            onNodeWithText("Mañana").performClick(); waitForIdle(); onNodeWithText("1 se repite y no se adelanta desde aquí.").assertExists(); onNodeWithTag("elegir-cambiar").assertIsEnabled(); toca("elegir-cambiar")
            assertEquals(dia(1) to "08:00", s.tareas().first().let { it.due to it.time }); assertEquals(dia(9), s.tareas().last().due); assertTrue(dice("barra-deshacer-texto").startsWith("1 tarea pasa al ${Format.date(dia(1))}."))
        }
        // Solo la que no se puede adelantar: se dice por qué y sigue elegida.
        val r = con(serie("r", dia(9)))
        en(r) { empieza("r"); accion("elegir-mover"); onAllNodesWithText("Hoy").onLast().performClick(); waitForIdle(); toca("elegir-cambiar"); assertEquals("1 se repite y no se adelanta desde aquí.", dice("elegir-mensaje")); assertEquals("1 elegida", dice("elegir-cuantas")) }
    }

    @Test fun borrarMuchasPregunta() {
        val s = con(*Array(11) { t("t%02d".format(it)) })
        en(s) {
            empieza(); accion("elegir-todas"); accion("elegir-borrar"); assertEquals(11, s.tareas().size); onNodeWithText("Cancelar").performClick(); waitForIdle(); assertEquals("11 elegidas", dice("elegir-cuantas"))
            elige("t00"); accion("elegir-borrar"); assertEquals(1, s.tareas().size); toca("deshacer"); assertEquals(11, s.tareas().size)
            empieza(); accion("elegir-todas"); accion("elegir-borrar"); toca("elegir-borrar-si"); assertEquals(0, s.tareas().size)
        }
    }

    @Test fun laBarraEsperaAlVolverATareas() {
        val s = con(t("a", dia(0)), t("b"))
        en(s) {
            empieza("a"); accion("elegir-hechas"); assertEquals(1, hay("barra-deshacer"))
            lista("fila-tarea-b"); onNodeWithText("Tarea b").performClick(); waitForIdle(); mainClock.advanceTimeBy(20_000); waitForIdle(); assertEquals(1, hay("guardar-tarea")); assertEquals(0, hay("barra-deshacer"))
            onRoot().performTouchInput { swipe(Offset(4f, 420f), Offset(300f, 420f), 200) }; waitForIdle(); assertEquals(1, hay("barra-deshacer"))
            // Eligiendo otra vez, espera; al terminar sin hacer nada, vuelve.
            empieza(); assertEquals(0, hay("barra-deshacer")); accion("elegir-terminar"); assertEquals(1, hay("barra-deshacer")); toca("deshacer"); assertFalse(s.tareas().first().done)
        }
    }

    @Test fun protegidaNoSeDeshaceNiGuardaLaSeleccion() {
        val s = con(t("a", dia(0)), t("b")).apply { setNodeLocked("agenda.reminders", true) }; NodeLock.unlock("agenda.reminders")
        en(s) {
            empieza("a"); accion("elegir-hechas"); val hechas = s.data.value.tasks; Biometrics.succeed = false; NodeLock.lockAll(); waitForIdle(); assertEquals(0, hay("barra-deshacer"), "barra"); assertEquals(0, hay("lista-tareas"), "lista")
            ShakeBridge.shaken(); waitForIdle(); assertEquals(hechas, s.data.value.tasks); assertEquals("Abre la sección para deshacer.", dice("barra-deshacer-texto"))
            NodeLock.unlock("agenda.reminders"); mainClock.advanceTimeBy(9_000); waitForIdle(); assertEquals("1 tarea hecha", dice("barra-deshacer-texto")); ShakeBridge.shaken(); waitForIdle(); assertFalse(s.tareas().first().done)
            empieza("b"); accion("elegir-mover"); NodeLock.lockAll(); waitForIdle(); assertEquals(0, hay("elegir-cambiar")); NodeLock.unlock("agenda.reminders"); waitForIdle(); assertEquals(0, hay("elegir-barra")); assertEquals(0, hay("elegir-cambiar"))
        }
    }

    @Test fun siNoSePuedeGuardarSePuedeRepetirAunqueEsteElAviso() {
        for ((w, alto, letra) in listOf(Triple(390, 844, 1f), Triple(320, 568, 2f))) {
            val s = con(t("a", dia(0)), t("b"))
            en(s, w, alto, letra) {
                empieza("a"); LocalFiles.failWrites = true; accion("elegir-hechas"); assertFalse(s.tareas().first().done); assertEquals("1 elegida", dice("elegir-cuantas")); assertEquals(1, hay("aviso"))
                fun caja(tag: String) = onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
                assertTrue(caja("elegir-barra").bottom <= caja("aviso").top, "el aviso tapa las acciones a $w y $letra"); assertTrue(caja("elegir-barra").height >= 96f, "${caja("elegir-barra")}")
                LocalFiles.failWrites = false; accion("elegir-hechas"); assertTrue(s.tareas().first().done); assertEquals(0, hay("aviso"))
            }
            UndoCenter.reset()
        }
    }

    @Test fun alElegirSeEmpiezaArribaYAgitarLoDice() {
        val s = con(*Array(40) { t("t%02d".format(it), dia(0)) }); s.trashTasks(setOf("t00"))
        en(s) {
            // Con «Seleccionar» arriba del todo, la lista no salta a media lista.
            onNodeWithTag("lista-tareas").performScrollToNode(hasTestTag("fila-tarea-t30")); onNodeWithTag("lista-tareas").performScrollToNode(hasTestTag("elegir-empezar")); waitForIdle()
            fun arriba(tag: String) = onNodeWithTag(tag).fetchSemanticsNode().positionInRoot.y - onNodeWithTag("lista-tareas").fetchSemanticsNode().positionInRoot.y
            onNodeWithTag("lista-tareas").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.ScrollBy) { it(0f, arriba("elegir-empezar") - 4f) }; waitForIdle(); assertTrue(arriba("elegir-empezar") in -8f..16f, "${arriba("elegir-empezar")}"); assertEquals(0, onAllNodesWithTag("vistas-tareas").fetchSemanticsNodes().count { it.boundsInRoot.height > 0 })
            toca("elegir-empezar")
            assertTrue(arriba("vistas-tareas") >= 0f); assertEquals(1, hay("elegir-tarea-t01")); assertEquals(0, hay("barra-deshacer"))
            UndoCenter.changed(UndoCenter.last ?: Undoable.Trashed("x", ""), "Prueba"); waitForIdle(); assertEquals(0, hay("barra-deshacer")); ShakeBridge.shaken(); waitForIdle(); assertEquals("No hay nada que deshacer.", dice("barra-deshacer-texto"))
        }
    }

    @Test fun completadaDesdeSuAvisoCierraLaPregunta() {
        val s = con(t("a", dia(0)), t("b"))
        en(s) { empieza("a"); accion("elegir-mover"); assertEquals(1, hay("elegir-cambiar")); s.toggleTask("a"); waitForIdle(); assertEquals(0, hay("elegir-cambiar")); assertEquals("1 elegida", dice("elegir-cuantas")) }
    }

    @Test fun cerradaNoVuelveASalirPeroAgitarSirve() {
        val s = con(t("a")); s.trashTasks(setOf("a")); UndoCenter.dismiss(); assertNull(aviso); UndoCenter.closed(); UndoCenter.dismiss(); assertNull(aviso); assertTrue(s.undoLast(emptySet())); assertEquals(1, s.tareas().size)
    }

    @Test fun borradaDelTodoYaNoOfreceDeshacer() {
        val s = con(t("a"), t("b")); s.deleteTask("a", sticky = true); assertEquals("Tarea borrada: «Tarea a»", aviso); s.purgeTrashed(s.data.value.trash.single().id); assertNull(aviso); assertNull(UndoCenter.last)
        // Borrar otra definitivamente no quita el «Deshacer» de la última.
        s.deleteTask("b", sticky = true); val b = s.data.value.trash.single().id; s.update { it.copy(tasks = listOf(t("c"))) }; s.deleteTask("c", sticky = true); s.purgeTrashed(b); assertEquals("Tarea borrada: «Tarea c»", aviso); assertTrue(s.deshace())
        s.update { it.copy(tasks = listOf(t("l").copy(title = "x".repeat(300)))) }; s.deleteTask("l", sticky = true); assertTrue(aviso!!.length < 100 && aviso!!.endsWith("…»"))
    }

    @Test fun laUltimaFilaSeVeConLaBarra() {
        for ((w, alto, letra) in listOf(Triple(320, 568, 2f), Triple(430, 932, 1f))) {
            val s = con(*Array(14) { t("t%02d".format(it)) })
            en(s, w, alto, letra) {
                fun caja(tag: String) = onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
                empieza("t00"); lista("elegir-tarea-t13"); assertTrue(caja("elegir-tarea-t13").bottom <= caja("elegir-barra").top + 1); accion("elegir-hechas")
                lista("fila-tarea-t00"); onNodeWithTag("lista-tareas").performTouchInput { swipe(Offset(centerX, height * 0.4f), Offset(centerX, height * 0.05f), 300) }; waitForIdle()
                assertTrue(caja("fila-tarea-t00").bottom <= caja("barra-deshacer").top, "la barra tapa la última fila a $w: ${caja("fila-tarea-t00")} ${caja("barra-deshacer")}")
            }
            UndoCenter.reset()
        }
    }

    @Test fun cabeYSeCaptura() {
        org.junit.Assume.assumeTrue(System.getenv("SIN_CAPTURAS") == null)
        fun SkikoComposeUiTest.foto(n: String) { waitForIdle(); File(out, "tareas_$n.png").writeBytes(Image.makeFromBitmap(onAllNodes(isRoot()).onLast().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        fun ejemplo() = con(t("a", dia(-2)).copy(title = "Llamar al taller", time = "09:30", priority = 2), serie("r", dia(0)).copy(title = "Sacar el contenedor de papel y cartón"), t("b", dia(3)).copy(title = "Pedir cita"), t("c").copy(title = "Ordenar el trastero"), t("h").copy(title = "Comprar pilas", done = true, doneAt = 4))
        for ((w, alto) in listOf(320 to 568, 430 to 932)) for (letra in listOf(1f, 1.5f, 2f)) { val n = "${w}_${(letra * 100).toInt()}"; UndoCenter.reset()
            en(ejemplo(), w, alto, letra, 2f) { lista("elegir-empezar"); foto("0lista_$n"); empieza("a", "r"); foto("1elegir_$n"); accion("elegir-mover"); onNodeWithText("Mañana").performClick(); foto("2fecha_$n"); toca("elegir-cambiar"); foto("3deshacer_$n") } }
        for (tema in IosThemes.all) { UndoCenter.reset(); en(ejemplo().apply { update { it.copy(themeKey = tema.key) } }, px = 2f) { empieza("a", "r"); foto("tema_${tema.key}"); accion("elegir-hechas"); foto("tema_${tema.key}_barra") } }
    }
}
