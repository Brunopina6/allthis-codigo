package com.allthis.ios

import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.allthis.ios.data.AgendaCalendar
import com.allthis.ios.data.Alerts
import com.allthis.ios.data.AndroidImport
import com.allthis.ios.data.AppData
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.CalItem
import com.allthis.ios.data.CalKind
import com.allthis.ios.data.CountdownEvent
import com.allthis.ios.data.Countdowns
import com.allthis.ios.data.Format
import com.allthis.ios.data.LocalFiles
import com.allthis.ios.data.Note
import com.allthis.ios.data.NoteFilter
import com.allthis.ios.data.NoteMeta
import com.allthis.ios.data.NotesLogic
import com.allthis.ios.data.NotificationActions
import com.allthis.ios.data.Place
import com.allthis.ios.data.ReminderPlan
import com.allthis.ios.data.Repeat
import com.allthis.ios.data.Store
import com.allthis.ios.data.TaskItem
import com.allthis.ios.data.Tasks
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Revisión de la agenda función a función contra Android (docs/IOS_AGENDA_REVIEW.md): notas con carpeta, etiquetas, color y
 * favoritas; tareas-recordatorio, aviso por ubicación y pausa de la insistencia; cuentas atrás con categoría, foto, avisos a hora
 * fija y urgentes, pestañas, fases e historial de ciclos; calendario con «Hoy», vista por horas y textos relativos; importación.
 */
class AgendaRevisionTest {
    @get:Rule val rule = createComposeRule()

    @Before fun carpetaVacia() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-agenda-revision").toFile().path)
        BackupFiles.toPick = null
    }

    // ---------- Datos antiguos ----------

    @Test fun losDatosAntiguosSeSiguenLeyendo() {
        // Archivo de antes de la revisión: sin color, carpeta, etiquetas, favorita, tipo, lugar, categoría, foto ni avisos activos.
        LocalFiles.write(Store.FILE, """{"notes":[{"id":"n1","title":"Compra","body":"leche","createdAt":1,"updatedAt":2},
            {"id":"a-notes-7","title":"De Android","body":"Texto\n\nCarpeta: Casa\n\n#hogar #ideas","createdAt":1,"updatedAt":3},
            {"id":"n2","title":"Mía","body":"Texto\n\n#suelto","createdAt":1,"updatedAt":4}],
            "tasks":[{"id":"t1","title":"Llamar","createdAt":1,"nagMinutes":15}],
            "events":[{"id":"e1","title":"Viaje","start":"2026-01-01","date":"2027-01-01","alerts":["1d"]}]}""")
        val d = Store().data.value
        val n1 = d.notes.single { it.id == "n1" }
        assertEquals(listOf("sage", "", emptyList<String>(), false), listOf(n1.color, n1.folder, n1.tags, n1.favorite))
        // Las notas traídas de Android con versiones anteriores recuperan su carpeta y etiquetas; nada más se toca.
        val a = d.notes.single { it.id == "a-notes-7" }
        assertEquals("Texto", a.body); assertEquals("Casa", a.folder); assertEquals(listOf("hogar", "ideas"), a.tags)
        assertEquals("Texto\n\n#suelto", d.notes.single { it.id == "n2" }.body, "las notas del iPhone no se tocan")
        val t = d.tasks.single()
        assertEquals(listOf(false, null, false, false), listOf(t.reminder, t.placeId, t.placeLeave, t.nagPaused))
        assertTrue(Tasks.nags(t))
        val e = d.events.single()
        assertEquals(listOf("", "", true, emptyList<String>()), listOf(e.category, e.photo, e.alertsOn, e.alarmAlerts))
        assertEquals(listOf("1d"), e.alerts)
    }

    // ---------- Notas ----------

    @Test fun notasConFiltrosBusquedaSinTildesYOrden() {
        val notes = listOf(
            Note("a", "Café", "comprar", createdAt = 0, updatedAt = 1, folder = "Casa"),
            Note("b", "Ideas", "viaje", createdAt = 0, updatedAt = 5, favorite = true, tags = listOf("verano")),
            Note("c", "Fijada", "", pinned = true, createdAt = 0, updatedAt = 0, folder = "Trabajo"),
        )
        assertEquals(listOf("c", "b", "a"), NotesLogic.visible(notes, NoteFilter.All, "").map { it.id })
        assertEquals(listOf("b"), NotesLogic.visible(notes, NoteFilter.Favorites, "").map { it.id })
        assertEquals(listOf("a"), NotesLogic.visible(notes, NoteFilter.Folder("Casa"), "").map { it.id })
        assertEquals(listOf("a"), NotesLogic.visible(notes, NoteFilter.All, "cafe").map { it.id })
        assertEquals(listOf("b"), NotesLogic.visible(notes, NoteFilter.All, "VERANO").map { it.id }, "busca también en las etiquetas")
        assertEquals(listOf("Casa", "Trabajo"), NotesLogic.folders(notes))
        assertEquals(listOf("hogar", "ideas"), NotesLogic.tags(" hogar, #ideas, , hogar "))
        assertEquals("hogar, ideas", NoteMeta.of(Note("x", "", "", createdAt = 0, updatedAt = 0, tags = listOf("hogar", "ideas"))).tags)
    }

    @Test fun guardarNotaConCarpetaEtiquetasYFavorita() {
        val store = Store()
        val id = store.saveNote(null, "Lista", "pan", NoteMeta("rose", " Casa ", "súper, #semana", true))
        val n = store.data.value.notes.single { it.id == id }
        assertEquals(listOf("rose", "Casa", listOf("súper", "semana"), true), listOf(n.color, n.folder, n.tags, n.favorite))
        // Sin meta (como antes) no se toca lo que ya tiene.
        store.saveNote(id, "Lista 2", "pan y leche")
        assertEquals("Casa", store.data.value.notes.single().folder)
        store.toggleNoteFav(id)
        assertFalse(store.data.value.notes.single().favorite)
    }

    @Test fun listaDeNotasFiltraPorFavoritasYCarpeta() {
        val store = Store()
        store.saveNote(null, "Receta", "tortilla", NoteMeta(folder = "Cocina"))
        store.saveNote(null, "Regalo", "libro", NoteMeta(favorite = true))
        rule.setContent { AllThisIosApp(store, Screen.Notes) }
        rule.waitForIdle()
        rule.onNodeWithTag("filtros-notas").assertExists()
        rule.onNodeWithContentDescription("Filtrar: Favoritas").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Regalo").assertExists()
        rule.onNodeWithText("Receta").assertDoesNotExist()
        rule.onNodeWithContentDescription("Filtrar: Cocina").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Receta").assertExists()
        rule.onNodeWithText("Regalo").assertDoesNotExist()
        // La estrella de la fila la quita de favoritas.
        rule.onNodeWithContentDescription("Filtro activo: Cocina").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Quitar de favoritas: Regalo").performClick()
        rule.waitForIdle()
        assertFalse(store.data.value.notes.single { it.title == "Regalo" }.favorite)
    }

    // ---------- Avisos de las cuentas atrás ----------

    @Test fun avisosConHoraFijaComoTimeOfDayDeAndroid() {
        assertEquals(LocalTime(9, 0), Alerts.timeOf("1d@09:00"))
        assertNull(Alerts.timeOf("2h@09:00"), "en horas o minutos no hay hora fija")
        assertNull(Alerts.timeOf("1d"))
        assertEquals("1d@09:00", Alerts.withTime("1d", LocalTime(9, 0)))
        assertEquals("1w", Alerts.withTime("1w@08:30", null))
        assertEquals("30min", Alerts.withTime("30min", LocalTime(9, 0)))
        assertEquals("1 día antes a las 09:00", Alerts.label("1d@09:00"))
        assertEquals(Alerts.parse("1d"), Alerts.parse("1d@09:00"))
        val day = LocalDate(2026, 12, 20)
        assertEquals(LocalDateTime(2026, 12, 19, 9, 0), Alerts.at(day, LocalTime(18, 0), "1d@09:00", 9))
        assertEquals(LocalDateTime(2026, 12, 13, 7, 15), Alerts.at(day, null, "1w@07:15", 9))
        assertEquals(LocalDateTime(2026, 12, 20, 16, 0), Alerts.at(day, LocalTime(18, 0), "2h", 9))
        assertTrue(Alerts.order("1w") > Alerts.order("1d@09:00"))
    }

    @Test fun avisosApagadosYUrgentes() {
        val now = LocalDateTime(2026, 12, 8, 8, 0)
        val e = CountdownEvent("e", "Viaje", start = "2026-12-01", date = "2026-12-20", time = "18:00",
            alerts = listOf("1d@09:00", "0"), alarmAlerts = listOf("0"))
        val plan = ReminderPlan.plan(AppData(remindersOn = true, events = listOf(e)), now).filter { it.id.startsWith("allthis.event.") }
        assertEquals(listOf("allthis.event.e.1d@09:00" to false, "allthis.event.e.0" to true), plan.map { it.id to it.urgent })
        assertEquals(LocalDateTime(2026, 12, 19, 9, 0), plan[0].at)
        // «Avisos activos» apagado: sin avisos, pero la lista se conserva.
        val off = e.copy(alertsOn = false)
        assertTrue(ReminderPlan.plan(AppData(remindersOn = true, events = listOf(off)), now).none { it.id.startsWith("allthis.event.") })
        assertEquals(2, off.alerts!!.size)
        assertTrue(Alerts.urgent(e, "0") && !Alerts.urgent(e, "1d@09:00"))
    }

    // ---------- Tareas ----------

    @Test fun insistenciaPausadaYAvisoPorLugar() {
        val now = LocalDateTime(2026, 12, 8, 8, 0)
        val casa = Place("p", "Casa", 40.4, -3.7, 120)
        val t = TaskItem("a", "Llamar", "2026-12-08", createdAt = 0, time = "10:00", nagMinutes = 15, nagMax = 2, placeId = "p")
        val d = AppData(remindersOn = true, tasks = listOf(t), places = listOf(casa))
        val ids = ReminderPlan.plan(d, now).map { it.id }
        assertEquals(listOf("allthis.task.a.place", "allthis.task.a", "allthis.task.a.n1", "allthis.task.a.n2"), ids.filter { it.startsWith("allthis.task.") })
        val place = ReminderPlan.plan(d, now).single { it.id == "allthis.task.a.place" }
        assertEquals("Has llegado a Casa", place.title)
        assertTrue(place.place!!.onEntry && place.place!!.radius == 120)
        assertEquals(NotificationActions.taskCategory, place.category)
        assertEquals("a", NotificationActions.taskId("allthis.task.a.place"))
        // Al salir.
        val leave = ReminderPlan.plan(d.copy(tasks = listOf(t.copy(placeLeave = true))), now).single { it.id == "allthis.task.a.place" }
        assertFalse(leave.place!!.onEntry); assertEquals("Al salir de Casa", leave.title)
        // Pausada: un solo aviso, sin insistencias.
        val paused = ReminderPlan.plan(d.copy(tasks = listOf(t.copy(nagPaused = true))), now).map { it.id }
        assertTrue("allthis.task.a" in paused && paused.none { it.startsWith("allthis.task.a.n") })
        // Hecha o sin avisos: nada.
        assertTrue(ReminderPlan.plan(d.copy(tasks = listOf(t.copy(done = true))), now).none { it.id.startsWith("allthis.task.") })
        assertTrue(ReminderPlan.plan(d.copy(remindersOn = false), now).none { it.id.startsWith("allthis.task.") })
        // Línea de la lista, como en Android.
        assertEquals("insiste · al llegar a Casa", Tasks.meta(t, listOf(casa)))
        assertEquals("con aviso", Tasks.meta(t.copy(nagPaused = true, placeId = null), listOf(casa)))
        assertNull(Tasks.meta(t.copy(done = true), listOf(casa)))
        assertEquals(listOf("No insistir", "Cada 5 min", "Cada hora", "Cada día"), listOf(null, 5, 60, 1440).map(Tasks::nagLabel))
    }

    @Test fun recordatorioConCampanaYPausaEnElEditor() {
        val store = Store()
        store.saveTask(TaskItem("", "Tomar pastilla", Format.today().toString(), createdAt = 0, time = "21:00", reminder = true, nagMinutes = 15))
        rule.setContent { AllThisIosApp(store, Screen.Tasks) }
        rule.waitForIdle()
        rule.onNodeWithText("insiste").assertExists()
        rule.onNodeWithText("Tomar pastilla").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("pausar-insistir").performScrollTo()
        rule.onNode(isToggleable() and hasAnyAncestor(hasTestTag("pausar-insistir"))).performClick()
        rule.onNodeWithTag("guardar-tarea").performClick()
        rule.waitForIdle()
        val t = store.data.value.tasks.single()
        assertTrue(t.reminder && t.nagPaused)
        assertEquals(15, t.nagMinutes, "pausar no borra la insistencia")
    }

    // ---------- Cuentas atrás ----------

    @Test fun proximosFasesDiasHorasYMinutos() {
        val now = LocalDateTime(2026, 12, 8, 10, 0)
        fun ev(date: String, time: String? = null) = CountdownEvent("e", "X", start = "2026-12-01", date = date, time = time)
        assertTrue(Countdowns.within(ev("2026-12-20"), now))
        assertFalse(Countdowns.within(ev("2027-02-01"), now))
        assertFalse(Countdowns.within(ev("2026-12-01"), now), "las pasadas no están en «Próximos»")
        assertEquals(Triple(2L, 2L, 30L), Countdowns.parts(ev("2026-12-10", "12:30"), now, TimeZone.UTC))
        assertNull(Countdowns.parts(ev("2026-12-01"), now, TimeZone.UTC))
        assertEquals(listOf("Lejos", "En camino", "Cerca", "Muy cerca", "¡Hoy!"), listOf(0.1f, 0.3f, 0.6f, 0.9f, 1f).map(Countdowns::stage))
        assertEquals(99, Countdowns.percent(0.999f))
        assertEquals(100, Countdowns.percent(1f))
    }

    @Test fun historialDeCiclosYDesactivarRepeticion() {
        val now = LocalDateTime(2026, 12, 8, 10, 0)
        val e = CountdownEvent("e", "Aniversario", start = "2020-01-01", date = "2020-03-10", repeat = Repeat.YEARLY)
        val past = Countdowns.pastCycles(e, now)
        assertEquals(LocalDate(2026, 3, 10), past.first())
        assertEquals(LocalDate(2020, 3, 10), past.last())
        assertEquals(7, past.size)
        assertEquals(3, Countdowns.pastCycles(e, now, limit = 3).size)
        assertTrue(Countdowns.pastCycles(e.copy(repeat = Repeat.NONE, date = "2027-01-01"), now).isEmpty())
        val single = Countdowns.keepOnlyCurrent(e, now)
        assertEquals(listOf("2027-03-10", Repeat.NONE, "2026-03-10"), listOf(single.date, single.repeat, single.start))
        // La cápsula sigue igual de llena.
        assertEquals(Countdowns.progress(e, now), Countdowns.progress(single, now))
    }

    @Test fun pestanasDeCuentasAtras() {
        val store = Store()
        val today = Format.today()
        store.saveCountdown(CountdownEvent("", "Cerca", start = today.toString(), date = today.plus(5, DateTimeUnit.DAY).toString(), category = "Viajes"))
        store.saveCountdown(CountdownEvent("", "Lejana", start = today.toString(), date = today.plus(200, DateTimeUnit.DAY).toString()))
        store.saveCountdown(CountdownEvent("", "Antigua", start = "2020-01-01", date = "2020-02-01"))
        rule.setContent { AllThisIosApp(store, Screen.Countdown) }
        rule.waitForIdle()
        rule.onNodeWithText("Lejana").assertExists()
        rule.onNodeWithText("Próximos 30 días").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Cerca").assertExists()
        rule.onNodeWithText("Lejana").assertDoesNotExist()
        rule.onNodeWithText("Antigua").assertDoesNotExist()
        rule.onNodeWithText("Pasados").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Antigua").assertExists()
        rule.onNodeWithText("Cerca").assertDoesNotExist()
    }

    // ---------- Calendario ----------

    @Test fun textosRelativosYVistaPorHoras() {
        val today = LocalDate(2026, 12, 8)
        assertEquals(listOf("Hoy", "Mañana", "Ayer", "En 3 días", "Hace 2 días"),
            listOf(0, 1, -1, 3, -2).map { AgendaCalendar.relative(today.plus(it, DateTimeUnit.DAY), today) })
        val items = listOf(
            CalItem(today, "09:30", "Médico", CalKind.ENTRY, "1"),
            CalItem(today, null, "Regar", CalKind.TASK, "2"),
            CalItem(today, "06:00", "Correr", CalKind.ENTRY, "3"),
        )
        val (untimed, hours) = AgendaCalendar.byHour(items, 22)
        assertEquals(listOf("Regar"), untimed.map { it.title })
        assertEquals(6, hours.first().first)
        assertEquals(22, hours.last().first)
        assertEquals(listOf("Médico"), hours.single { it.first == 9 }.second.map { it.title })
        assertEquals(8 to 20, AgendaCalendar.byHour(emptyList(), null).second.let { it.first().first to it.last().first })
        assertEquals(90, AgendaCalendar.agendaDays)
        // Los puntos del mes llevan el color de la cuenta atrás.
        val d = AppData(events = listOf(CountdownEvent("e", "Viaje", start = "2026-12-01", date = "2026-12-20", color = "rose")))
        assertEquals("rose", AgendaCalendar.items(d, LocalDate(2026, 12, 1), LocalDate(2026, 12, 31)).single().color)
    }

    @Test fun botonHoyVuelveAlDiaDeHoy() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Calendar) }
        rule.waitForIdle()
        rule.onNodeWithTag("ir-a-hoy").assertDoesNotExist()
        rule.onNodeWithContentDescription(com.allthis.ios.data.CalendarText.dayTitle(Format.today().plus(1, DateTimeUnit.DAY), Format.today())).performScrollTo().performClick() // un domingo, mañana cae en otra fila, bajo la ventana
        rule.waitForIdle()
        rule.onNodeWithTag("ir-a-hoy").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("ir-a-hoy").assertDoesNotExist()
    }

    // ---------- Importación de Android ----------

    @Test fun importaLaAgendaDeAndroidSinPerderCampos() {
        val dec20 = 1_797_724_800_000L
        val tables = JsonArray(listOf(
            table("notes", listOf("id", "title", "body", "colorKey", "tags", "folder", "pinned", "favorite", "isDemo", "createdAt", "updatedAt"),
                listOf(1, "Ideas", "texto", "lavender", "hogar, ideas", "Casa", 0, 1, 0, 1000, 2000)),
            table("places", listOf("id", "name", "latitude", "longitude", "radiusMeters"), listOf(4, "Oficina", 40.0, -3.0, 200)),
            table("tasks", listOf("id", "title", "notes", "dueAt", "done", "doneAt", "isDemo", "createdAt", "ownerModule", "kind", "placeId", "placeTrigger", "nagMinutes", "nagPaused"),
                listOf(1, "Pastilla", "con agua\nsegunda línea", dec20, 0, null, 0, 1000, null, "REMINDER", 4, "LEAVE", 15, 1),
                listOf(2, "Sin lugar", "", dec20, 0, null, 0, 1000, null, "TASK", 99, "ARRIVE", null, 0)),
            table("events", listOf("id", "title", "startAt", "targetAt", "isDemo", "createdAt", "alarmsEnabled", "category", "photoPath", "description"),
                listOf(1, "Viaje", dec20 - 86_400_000L * 30, dec20, 0, 1, 0, "Viajes", "photos/ev1.jpg", "Llevar pasaporte"),
                listOf(2, "Boda", dec20 - 86_400_000L * 30, dec20, 0, 1, 1, "", "photos/no-esta.jpg", "")),
            table("event_alerts", listOf("id", "eventId", "amount", "unit", "timeOfDayMinutes", "mode", "enabled"),
                listOf(1, 1, 1, "DAYS", 540, "NOTIFICATION", 1),
                listOf(2, 2, 0, "MINUTES", null, "ALARM", 1),
                listOf(3, 2, 2, "HOURS", null, "NOTIFICATION", 1)),
            table("life_records", listOf("id", "kind", "parentId", "title", "person", "place", "status", "note", "tags", "amountCents", "direction", "date", "endDate", "everyDays", "target", "progress", "unit", "done", "doneAt", "isDemo", "createdAt"),
                listOf(50, "JOURNAL", null, "Buen día", "", "", "Bien", "paseo", "familia, playa", null, "", "2026-12-01", null, null, null, null, "", 0, null, 0, 1)),
        ))
        val photo = byteArrayOf(1, 2, 3, 4)
        val zip = zipOf(listOf("files/photos/ev1.jpg" to photo, "data.json" to obj("tables" to tables).toString().encodeToByteArray(),
            "manifest.json" to obj("format" to 2, "appVersion" to "14.2.0").toString().encodeToByteArray()))
        val r = AndroidImport.readZip(zip) { "android/$it" }
        val d = r.data
        val n = d.notes.single()
        assertEquals(listOf("texto", "lavender", "Casa", listOf("hogar", "ideas"), true), listOf(n.body, n.color, n.folder, n.tags, n.favorite))
        val t1 = d.tasks.single { it.title == "Pastilla" }
        assertEquals("con agua\nsegunda línea", t1.notes)
        assertEquals(listOf(true, "a-places-4", true, true, 15), listOf(t1.reminder, t1.placeId, t1.placeLeave, t1.nagPaused, t1.nagMinutes))
        val t2 = d.tasks.single { it.title == "Sin lugar" }
        assertEquals(listOf(false, null, false), listOf(t2.reminder, t2.placeId, t2.nagPaused), "un lugar que no está en la copia no se enlaza")
        val viaje = d.events.single { it.title == "Viaje" }
        assertEquals(listOf("1d@09:00"), viaje.alerts)
        assertFalse(viaje.alertsOn, "«Avisos activos» apagado se conserva apagado, con su lista")
        assertEquals("Viajes", viaje.category)
        assertEquals("Llevar pasaporte", viaje.note)
        assertEquals("android/event-1.jpg", viaje.photo)
        assertContentEquals(photo, r.files.single { it.first == "android/event-1.jpg" }.second)
        val boda = d.events.single { it.title == "Boda" }
        assertEquals(listOf("0", "2h"), boda.alerts)
        assertEquals(listOf("0"), boda.alarmAlerts, "«Alarma sonora» de Android → aviso urgente")
        assertTrue(boda.alertsOn)
        assertEquals("", boda.photo, "si la foto no está en la copia, la cuenta atrás llega sin foto")
        val journal = d.records.single { it.kind == "journal" }
        assertEquals(listOf("familia", "playa"), journal.tags)
    }

    private fun zipOf(entries: List<Pair<String, ByteArray>>): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z -> for ((n, b) in entries) { z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } }
        return bos.toByteArray()
    }

    private fun js(v: Any?): JsonElement = when (v) { null -> JsonNull; is JsonElement -> v; is Number -> JsonPrimitive(v); is String -> JsonPrimitive(v); is Boolean -> JsonPrimitive(v); else -> error("$v") }
    private fun obj(vararg p: Pair<String, Any?>) = JsonObject(p.associate { it.first to js(it.second) })
    private fun table(name: String, cols: List<String>, vararg rows: List<Any?>) =
        obj("name" to name, "columns" to JsonArray(cols.map(::js)), "rows" to JsonArray(rows.map { JsonArray(it.map(::js)) }))
}
