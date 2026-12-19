package com.allthis.ios

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.CalendarEntry
import com.allthis.ios.data.CalendarText
import com.allthis.ios.data.CountdownEvent
import com.allthis.ios.data.Countdowns
import com.allthis.ios.data.Device
import com.allthis.ios.data.FileKind
import com.allthis.ios.data.Format
import com.allthis.ios.data.HabitWeek
import com.allthis.ios.data.Note
import com.allthis.ios.data.NoteMeta
import com.allthis.ios.data.Rec
import com.allthis.ios.data.Repeat
import com.allthis.ios.data.Store
import com.allthis.ios.data.StoredFile
import com.allthis.ios.data.TaskItem
import com.allthis.ios.data.TaskLists
import com.allthis.ios.data.VoiceNotesList
import com.allthis.ios.data.toggleHabitDay
import com.allthis.ios.ui.RecorderScreen
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Mejoras de la agenda del iPhone (9-dic): cada prueba falla con el código anterior y pasa con el arreglo.
 * Tareas, cuentas atrás, calendario, hábitos, notas y notas de voz.
 */
class MejorasAgendaTest {
    @get:Rule val rule = createComposeRule()

    @Before fun carpetaVacia() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-mejoras-agenda").toFile().path)
        BackupFiles.toPick = null
        BackupFiles.lastShared = null
        Device.micAllowed = true; Device.recordSeconds = 4.0; Device.recording = false; Device.playing = null
        Device.created.clear(); Device.deleted.clear(); Device.written.clear()
    }

    private val today get() = Format.today()

    // ---------- 1. Tareas que se repiten: desmarcar por error no duplica la tarea ----------

    @Test fun desmarcarLaCopiaHechaDevuelveLaSerieASuFecha() {
        val store = Store()
        val id = store.saveTask(TaskItem("", "Regar", due = today.toString(), createdAt = 0, repeat = Repeat.DAILY))
        store.toggleTask(id)
        val copy = store.data.value.tasks.single { it.done }
        assertEquals(today.plus(1, DateTimeUnit.DAY).toString(), store.data.value.tasks.single { it.id == id }.due)
        // Me equivoqué: la desmarco. Antes quedaban dos tareas pendientes («Regar» hoy y «Regar» mañana).
        store.toggleTask(copy.id)
        val tasks = store.data.value.tasks
        assertEquals(1, tasks.size)
        assertEquals(today.toString(), tasks.single().due)
        assertEquals(Repeat.DAILY, tasks.single().repeat)
        assertFalse(tasks.single().done)
    }

    @Test fun desmarcarUnaCopiaAntiguaNoMueveLaSerieAtras() {
        val store = Store()
        val id = store.saveTask(TaskItem("", "Pastilla", due = today.toString(), createdAt = 0, repeat = Repeat.DAILY))
        store.toggleTask(id)
        store.toggleTask(id)
        val old = store.data.value.tasks.first { it.done && it.due == today.toString() }
        store.toggleTask(old.id)
        // La serie sigue dos días adelante; la copia antigua vuelve a estar pendiente, como antes.
        assertEquals(today.plus(2, DateTimeUnit.DAY).toString(), store.data.value.tasks.single { it.id == id }.due)
        assertFalse(store.data.value.tasks.single { it.id == old.id }.done)
    }

    // ---------- 2. Tareas: en «Todas» no salen cientos de hechas ----------

    @Test fun enTodasSeVenLasUltimasHechasYUnBotonParaVerlasTodas() {
        val store = Store()
        store.update { d -> d.copy(tasks = (0 until 25).map { TaskItem("t$it", "Hecha $it", done = true, createdAt = 0, doneAt = it.toLong()) }) }
        assertEquals(20, TaskLists.doneShown(store.data.value.tasks).size)
        rule.setContent { AllThisIosApp(store, Screen.Tasks) }
        rule.waitForIdle()
        rule.onNodeWithText("Hechas (25)").assertExists()
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("ver-todas-hechas"))
        rule.onNodeWithTag("ver-todas-hechas").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("ver-todas-hechas").assertDoesNotExist()
        // En «Hechas» están todas, también la más antigua.
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Hecha 0"))
        rule.onNodeWithText("Hecha 0").assertExists()
    }

    // ---------- 3. Cuenta atrás: «Desactivar repetición» no vuelve al guardar ----------

    @Test fun desactivarRepeticionYGuardarNoDevuelveLaRepeticion() {
        val store = Store()
        val e = CountdownEvent("e1", "Aniversario", start = "2020-01-01", date = "2020-03-10", repeat = Repeat.YEARLY)
        store.update { it.copy(events = listOf(e)) }
        val next = Countdowns.next(e, Format.nowLocal())!!.toString()
        rule.setContent { AllThisIosApp(store, Screen.CountdownEdit("e1")) }
        rule.waitForIdle()
        rule.onNodeWithTag("quitar-repeticion").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("guardar-evento").assertIsDisplayed().performClick()
        rule.waitForIdle()
        val saved = store.data.value.events.single()
        assertEquals(Repeat.NONE, saved.repeat)
        assertEquals(next, saved.date)
    }

    // ---------- 4. Cuenta atrás: un nombre largo no saca de la cápsula lo que falta ----------

    @Test fun nombreLargoDeCuentaAtrasEnUnaLinea() {
        val store = Store()
        val long = "Viaje a Japón con toda la familia para ver los cerezos en flor y visitar Kioto, Osaka y Tokio"
        store.update { it.copy(events = listOf(CountdownEvent("e1", long, start = today.toString(), date = today.plus(40, DateTimeUnit.DAY).toString()))) }
        rule.setContent { AllThisIosApp(store, Screen.Countdown) }
        rule.waitForIdle()
        val layouts = mutableListOf<TextLayoutResult>()
        rule.onNodeWithTag("titulo-cuenta-e1", useUnmergedTree = true).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        assertEquals(1, layouts.single().lineCount)
        rule.onNodeWithText("40 días").assertExists()
    }

    // ---------- 5. Calendario: el año cuando cambia ----------

    @Test fun titulosDelCalendarioConElAnoAlCambiarDeAno() {
        val hoy = LocalDate(2026, 12, 9)
        assertEquals("28 dic 2026 – 3 ene 2027", CalendarText.weekTitle(LocalDate(2026, 12, 28), LocalDate(2027, 1, 3)))
        assertEquals("7 dic – 13 dic 2026", CalendarText.weekTitle(LocalDate(2026, 12, 7), LocalDate(2026, 12, 13)))
        assertEquals("Viernes, 1 de enero de 2027", CalendarText.dayTitle(LocalDate(2027, 1, 1), hoy))
        assertEquals("Miércoles, 9 de diciembre", CalendarText.dayTitle(hoy, hoy))
    }

    @Test fun diasDelMesDicenAVoiceOverQueHay() {
        val hoy = LocalDate(2026, 12, 9)
        assertEquals("Miércoles, 9 de diciembre, hoy, elegido, 2 cosas", CalendarText.dayDescription(hoy, hoy, 2, true))
        assertEquals("Jueves, 10 de diciembre, 1 cosa", CalendarText.dayDescription(LocalDate(2026, 12, 10), hoy, 1, false))
        assertEquals("Jueves, 10 de diciembre", CalendarText.dayDescription(LocalDate(2026, 12, 10), hoy, 0, false))
        val store = Store()
        store.addTask("Llamar al taller", today.toString())
        rule.setContent { AllThisIosApp(store, Screen.Calendar) }
        rule.waitForIdle()
        rule.onNodeWithContentDescription(CalendarText.dayDescription(today, today, 1, true)).assertExists()
    }

    // ---------- 6. Citas: no pueden terminar antes de empezar ----------

    @Test fun citaQueTerminaAntesDeEmpezarAvisaYNoSeGuarda() {
        assertNull(CalendarText.endProblem("2026-12-09", "10:00", null, "11:00"))
        assertNull(CalendarText.endProblem("2026-12-09", "23:00", "2026-12-10", "01:00"))
        assertTrue(CalendarText.endProblem("2026-12-09", "10:00", null, "08:00")!!.contains("08:00"))
        assertTrue(CalendarText.endProblem("2026-12-09", null, "2026-12-08", null)!!.contains("anterior"))
        val store = Store()
        store.update { it.copy(calendar = listOf(CalendarEntry("c1", "allthis-ios-c1", "Dentista", "2026-12-09", "10:00", endTime = "08:00"))) }
        rule.setContent { AllThisIosApp(store, Screen.EntryEdit("c1", "2026-12-09")) }
        rule.waitForIdle()
        rule.onNodeWithTag("cita-fin-problema").assertExists()
        rule.onNodeWithTag("guardar-cita").assertIsDisplayed().assertIsNotEnabled()
    }

    // ---------- 7. Hábitos: marcar el día que se olvidó (como la tira de Android) ----------

    @Test fun semanaDeHabitoMarcaYDesmarcaDiasPasados() {
        val hoy = LocalDate(2026, 12, 9)
        val h = Rec("h1", HabitWeek.KIND, "Leer", history = listOf("2026-12-09"), date = "2026-12-09")
        val ayer = HabitWeek.toggle(h, LocalDate(2026, 12, 8), hoy)
        assertEquals(listOf("2026-12-08", "2026-12-09"), ayer.history)
        assertEquals("2026-12-09", ayer.date)
        val sinHoy = HabitWeek.toggle(ayer, hoy, hoy)
        assertEquals(listOf("2026-12-08"), sinHoy.history)
        assertEquals("2026-12-08", sinHoy.date)
        // Ni días futuros ni de hace más de una semana.
        assertEquals(h, HabitWeek.toggle(h, LocalDate(2026, 12, 10), hoy))
        assertEquals(h, HabitWeek.toggle(h, LocalDate(2026, 12, 2), hoy))
        assertEquals(7, HabitWeek.days(hoy).size)
        assertEquals(LocalDate(2026, 12, 3), HabitWeek.days(hoy).first())
    }

    @Test fun tocarAyerEnLaSemanaDelHabitoLoApunta() {
        val store = Store()
        store.update { it.copy(records = listOf(Rec("h1", HabitWeek.KIND, "Leer"))) }
        val ayer = today.minus(1, DateTimeUnit.DAY)
        rule.setContent { AllThisIosApp(store, Screen.Records("agenda.goals")) }
        rule.waitForIdle()
        rule.onNodeWithTag("semana-habito-h1", useUnmergedTree = true).assertExists()
        rule.onNodeWithContentDescription(HabitWeek.label(ayer, today, false)).performClick()
        rule.waitForIdle()
        assertEquals(listOf(ayer.toString()), store.data.value.records.single().history)
        rule.onNodeWithContentDescription(HabitWeek.label(ayer, today, true)).assertExists()
        // Otro toque lo desmarca.
        store.toggleHabitDay("h1", ayer)
        assertTrue(store.data.value.records.single().history.isEmpty())
    }

    // ---------- 8. Notas de voz: salir mientras graba no pierde la grabación ----------

    @Test fun salirMientrasGrabaGuardaLaNotaYApagaElMicrofono() {
        val store = Store()
        var open by mutableStateOf(true)
        rule.setContent { if (open) RecorderScreen(store.data.value, store) {} }
        rule.onNodeWithTag("grabar").performClick()
        rule.waitForIdle()
        assertTrue(Device.recording)
        open = false
        rule.waitForIdle()
        assertFalse(Device.recording)
        val f = store.data.value.files.single()
        assertEquals(FileKind.VOICE, f.kind)
        assertEquals(4.0, f.seconds)
    }

    @Test fun pararAvisaQueSeGuardoYLasMasRecientesVanPrimero() {
        val a = StoredFile("a", FileKind.VOICE, "Vieja", "Grabaciones/a.m4a", at = 1)
        val b = StoredFile("b", FileKind.VOICE, "Nueva", "Grabaciones/b.m4a", at = 2)
        val pdf = StoredFile("p", FileKind.PDF, "Contrato", "PDF/p.pdf", at = 3)
        assertEquals(listOf("b", "a"), VoiceNotesList.sorted(listOf(a, b, pdf)).map { it.id })
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Recorder) }
        rule.onNodeWithTag("grabar").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("parar").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("grabacion-guardada").assertExists()
    }

    @Test fun salirMientrasSuenaParaElSonido() {
        val store = Store()
        store.addFile(StoredFile("", FileKind.VOICE, "Idea", "Grabaciones/x.m4a", at = 1, seconds = 3.0))
        var open by mutableStateOf(true)
        rule.setContent { if (open) RecorderScreen(store.data.value, store) {} }
        rule.onNodeWithTag("escuchar").performClick()
        rule.waitForIdle()
        assertEquals("Grabaciones/x.m4a", Device.playing)
        open = false
        rule.waitForIdle()
        assertNull(Device.playing)
    }

    // ---------- 9. Notas: fijar desde el editor (como Android) sin perder la marca al guardar ----------

    @Test fun fijarLaNotaDesdeElEditor() {
        val store = Store()
        val id = store.saveNote(null, "Compra", "pan")
        rule.setContent { AllThisIosApp(store, Screen.NoteEdit(id)) }
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Fijar la nota").performClick()
        rule.onNodeWithTag("guardar").assertIsDisplayed().performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.notes.single().pinned)
    }

    @Test fun guardarConMetaSinFijadaNoDesfijaLaNota() {
        val store = Store()
        val id = store.saveNote(null, "Lista", "leche")
        store.togglePin(id)
        store.saveNote(id, "Lista", "leche y pan", NoteMeta(favorite = true))
        val n: Note = store.data.value.notes.single()
        assertTrue(n.pinned)
        assertTrue(n.favorite)
        assertEquals(false, NoteMeta.of(null).pinned)
    }

    @Test fun fijarEnLaListaDiceQueNota() {
        val store = Store()
        store.saveNote(null, "Compra", "pan")
        rule.setContent { AllThisIosApp(store, Screen.Notes) }
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Fijar: Compra").performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.notes.single().pinned)
        rule.onNodeWithContentDescription("Desfijar: Compra").assertExists()
    }

    // ---------- 11. Foto de la cuenta atrás: sin copias sueltas al salir sin guardar ----------

    @Test fun fotoElegidaYNoGuardadaSeBorraAlSalir() {
        val store = Store()
        com.allthis.ios.data.FileIo.fake["/fotos/playa.jpg"] = byteArrayOf(1, 2, 3)
        Device.photo = "/fotos/playa.jpg"
        var open by mutableStateOf(true)
        rule.setContent { if (open) AllThisIosApp(store, Screen.CountdownEdit(null)) }
        rule.waitForIdle()
        rule.onNodeWithTag("elegir-foto-evento").performScrollTo().performClick()
        rule.waitForIdle()
        val copia = Device.written.keys.single { it.startsWith("photos/event-") }
        open = false
        rule.waitForIdle()
        assertTrue(copia in Device.deleted)
        assertTrue(store.data.value.events.isEmpty())
        Device.photo = null
        Device.written.clear()
    }

    @Test fun cambiarDosVecesDeFotoYGuardarSoloDejaLaUltima() {
        val store = Store()
        com.allthis.ios.data.FileIo.fake["/fotos/playa.jpg"] = byteArrayOf(1, 2, 3)
        Device.photo = "/fotos/playa.jpg"
        Device.written.clear()
        store.update { it.copy(events = listOf(CountdownEvent("e1", "Vacaciones", start = today.toString(), date = today.plus(30, DateTimeUnit.DAY).toString()))) }
        rule.setContent { AllThisIosApp(store, Screen.CountdownEdit("e1")) }
        rule.waitForIdle()
        rule.onNodeWithTag("elegir-foto-evento").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("elegir-foto-evento").performScrollTo().performClick()
        rule.waitForIdle()
        val copias = Device.written.keys.filter { it.startsWith("photos/event-") }.sorted()
        assertEquals(2, copias.size)
        rule.onNodeWithTag("guardar-evento").assertIsDisplayed().performClick()
        rule.waitForIdle()
        val guardada = store.data.value.events.single().photo
        assertTrue(guardada in copias)
        assertTrue((copias - guardada).single() in Device.deleted)
        assertFalse(guardada in Device.deleted)
        Device.photo = null
        Device.written.clear()
    }

    // ---------- 10. Temas oscuros: el texto de la cápsula se lee aunque esté llena ----------

    @Test fun cuentaAtrasLegibleEnTemaOscuroConLaCapsulaLlena() {
        val store = Store()
        store.update { it.copy(themeKey = "neon", animationsOn = false,
            events = listOf(CountdownEvent("e1", "Boda", start = "2020-01-01", date = today.plus(1, DateTimeUnit.DAY).toString()))) }
        rule.setContent { AllThisIosApp(store, Screen.Countdown) }
        rule.waitForIdle()
        val map = rule.onNodeWithTag("texto-cuenta-e1", useUnmergedTree = true).captureToImage().toPixelMap()
        val tinta = com.allthis.core.designsystem.theme.ThemeState.current.ink
        assertTrue(com.allthis.core.designsystem.theme.ThemeState.current.isDark)
        // Fondo: la mediana de lo que no es la tinta del texto (el fondo de la cápsula es un degradado, no un solo color).
        val fondo = buildList { for (x in 0 until map.width) for (y in 0 until map.height) map[x, y].let { if (it.toArgb() != tinta.toArgb()) add(it.luminance()) } }.sorted()
        val lumFondo = fondo[fondo.size / 2]
        val (claro, oscuro) = listOf(lumFondo, tinta.luminance()).sortedDescending()
        val contraste = (claro + 0.05) / (oscuro + 0.05)
        assertTrue(contraste >= 3.0, "Contraste del texto de la cápsula: $contraste")
    }
}
