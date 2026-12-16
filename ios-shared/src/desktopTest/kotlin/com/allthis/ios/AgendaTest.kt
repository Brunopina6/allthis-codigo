package com.allthis.ios

import com.allthis.ios.data.AgendaCalendar
import com.allthis.ios.data.Alerts
import com.allthis.ios.data.AndroidImport
import com.allthis.ios.data.AppData
import com.allthis.ios.data.CalKind
import com.allthis.ios.data.CalendarEntry
import com.allthis.ios.data.CountdownEvent
import com.allthis.ios.data.Countdowns
import com.allthis.ios.data.Daily
import com.allthis.ios.data.Ics
import com.allthis.ios.data.Quiet
import com.allthis.ios.data.Rec
import com.allthis.ios.data.ReminderPlan
import com.allthis.ios.data.Repeat
import com.allthis.ios.data.Snooze
import com.allthis.ios.data.Store
import com.allthis.ios.data.TaskItem
import com.allthis.ios.data.TaskView
import com.allthis.ios.data.Tasks
import com.allthis.ios.ui.JournalView
import com.allthis.ios.ui.eventProgress
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.Json
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Agenda del iPhone: repeticiones, tareas, cuentas atrás, avisos, horas de descanso, calendario e .ics. */
class AgendaTest {
    @Before fun carpetaVacia() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-agenda").toFile().path)
    }

    private fun d(s: String) = LocalDate.parse(s)
    private fun dt(s: String) = LocalDateTime.parse(s)
    private fun task(id: String, due: String?, vararg extra: (TaskItem) -> TaskItem) =
        extra.fold(TaskItem(id, "Tarea $id", due, createdAt = 0)) { t, f -> f(t) }

    // ---------- Repeticiones (las mismas reglas que Android) ----------

    @Test fun mensualDesdeEl31NoDeriva() {
        val a = d("2027-01-31")
        assertEquals(listOf("2027-01-31", "2027-02-28", "2027-03-31", "2027-04-30"), (0..3).map { Repeat.nth(a, Repeat.MONTHLY, 1, it).toString() })
        assertEquals("2028-02-29", Repeat.nth(d("2028-01-31"), Repeat.MONTHLY, 1, 1).toString())
    }

    @Test fun anualDesdeEl29DeFebrero() {
        val a = d("2028-02-29")
        assertEquals(listOf("2028-02-29", "2029-02-28", "2030-02-28", "2031-02-28", "2032-02-29"), (0..4).map { Repeat.nth(a, Repeat.YEARLY, 1, it).toString() })
    }

    @Test fun primeraFechaDesdeUnAnclaMuyAntigua() {
        val n = Repeat.firstOnOrAfter(d("1990-05-10"), Repeat.DAILY, 1, d("2026-12-08"))
        assertEquals(d("2026-12-08"), Repeat.nth(d("1990-05-10"), Repeat.DAILY, 1, n))
        val w = Repeat.firstOnOrAfter(d("2026-01-05"), Repeat.WEEKLY, 2, d("2026-12-08"))
        assertEquals(d("2026-12-21"), Repeat.nth(d("2026-01-05"), Repeat.WEEKLY, 2, w)) // cada 2 semanas: 7-dic ya pasó
        val y = Repeat.firstOnOrAfter(d("1990-12-31"), Repeat.YEARLY, 1, d("2026-12-08"))
        assertEquals(d("2026-12-31"), Repeat.nth(d("1990-12-31"), Repeat.YEARLY, 1, y))
        assertEquals("Cada 3 días", Repeat.label(Repeat.DAYS, 3))
    }

    // ---------- Tareas ----------

    @Test fun vistasDeTareas() {
        val today = "2026-12-08"
        val l = listOf(task("a", "2026-12-01"), task("b", today), task("c", "2026-12-20"), task("d", null), task("e", today, { it.copy(done = true, doneAt = 5) }))
        assertEquals(listOf("a"), Tasks.list(l, TaskView.OVERDUE, today).map { it.id })
        assertEquals(listOf("b"), Tasks.list(l, TaskView.TODAY, today).map { it.id })
        assertEquals(listOf("c"), Tasks.list(l, TaskView.UPCOMING, today).map { it.id })
        assertEquals(listOf("d"), Tasks.list(l, TaskView.UNDATED, today).map { it.id })
        assertEquals(listOf("e"), Tasks.list(l, TaskView.DONE, today).map { it.id })
        assertEquals(listOf("a", "b", "c", "d"), Tasks.list(l, TaskView.ALL, today).map { it.id })
        // La urgente va antes que la normal del mismo día.
        val p = listOf(task("n", today), task("u", today, { it.copy(priority = 2) }))
        assertEquals(listOf("u", "n"), Tasks.list(p, TaskView.TODAY, today).map { it.id })
    }

    @Test fun completarUnaRecurrenteAvanzaYDejaCopia() {
        val t = task("r", "2027-01-31", { it.copy(repeat = Repeat.MONTHLY) })
        val (next, copy) = Tasks.toggle(t, d("2027-01-31"), 99)
        assertEquals("2027-02-28", next.due)
        assertFalse(next.done)
        assertEquals("2027-01-31", next.anchor)
        assertTrue(copy.done)
        assertEquals("r-2027-01-31", copy.id)
        assertEquals(Repeat.NONE, copy.repeat)
        // Desde el ancla: tras febrero vuelve al 31.
        assertEquals("2027-03-31", Tasks.toggle(next, d("2027-02-28"), 100).first().due)
    }

    @Test fun recurrenteVencidaPasaAHoyYNoRepiteLasPerdidas() {
        val t = task("r", "2026-12-01", { it.copy(repeat = Repeat.DAILY) })
        assertEquals("2026-12-08", Tasks.toggle(t, d("2026-12-08"), 1).first().due)
        val semanal = task("s", "2026-12-08", { it.copy(repeat = Repeat.WEEKLY) })
        assertEquals("2026-12-15", Tasks.toggle(semanal, d("2026-12-08"), 1).first().due)
    }

    @Test fun storeCompletaRecurrenteYDesmarcarCopiaNoDuplica() {
        val s = Store()
        val id = s.saveTask(TaskItem("", "Sacar la basura", todayIso(), createdAt = 0, repeat = Repeat.DAILY))
        s.toggleTask(id)
        val all = s.data.value.tasks
        assertEquals(2, all.size)
        assertEquals(1, all.count { it.done })
        assertTrue(all.first { it.id == id }.due!! > todayIso())
        assertEquals(todayIso(), all.first { it.id == id }.anchor)
        // Sigue igual al volver a abrir (JSON compatible).
        assertEquals(2, Store().data.value.tasks.size)
    }

    @Test fun posponerNoCambiaLaFechaNiLaRepeticion() {
        val t = task("p", "2026-12-08", { it.copy(repeat = Repeat.WEEKLY, time = "09:00", anchor = "2026-12-01") })
        val now = dt("2026-12-08T09:05")
        val a = Tasks.snooze(t, Snooze.MIN10, now, 9)
        assertEquals("2026-12-08T09:15", a.snoozeUntil)
        assertEquals(t.due, a.due); assertEquals(t.anchor, a.anchor); assertEquals(t.repeat, a.repeat)
        assertEquals("2026-12-08T10:05", Tasks.snooze(t, Snooze.HOUR, now, 9).snoozeUntil)
        assertEquals("2026-12-09T09:00", Tasks.snooze(t, Snooze.TOMORROW, now, 9).snoozeUntil)
        assertEquals("2026-12-09T18:00", Tasks.snooze(t.copy(time = null), Snooze.TOMORROW, now, 18).snoozeUntil)
        val plan = ReminderPlan.plan(AppData(remindersOn = true, tasks = listOf(a)), now)
        assertEquals(listOf(dt("2026-12-08T09:15")), plan.map { it.at })
        assertEquals("Tarea pospuesta", plan.single().title)
        // Completar la pospuesta avanza la serie y quita lo pospuesto.
        val next = Tasks.toggle(a, d("2026-12-08"), 1).first()
        assertEquals("2026-12-15", next.due); assertNull(next.snoozeUntil)
    }

    @Test fun insistirTieneLimiteYSeCancelaAlCompletar() {
        val now = dt("2026-12-08T08:00")
        val t = task("n", "2026-12-08", { it.copy(time = "09:00", nagMinutes = 10, nagMax = 3) })
        val plan = ReminderPlan.plan(AppData(remindersOn = true, tasks = listOf(t)), now)
        assertEquals(listOf("09:00", "09:10", "09:20", "09:30"), plan.map { com.allthis.ios.data.HourMin.text(it.at.time) })
        assertEquals(plan.size, plan.map { it.id }.toSet().size)
        assertEquals("Tarea a las 09:00", plan.first().title)
        assertTrue(ReminderPlan.plan(AppData(remindersOn = true, tasks = listOf(t.copy(done = true))), now).isEmpty())
        // Nunca más de 10 aunque se pida más.
        assertEquals(11, ReminderPlan.plan(AppData(remindersOn = true, tasks = listOf(t.copy(nagMax = 50))), now).size)
        // Sin avisar: nada.
        assertTrue(ReminderPlan.plan(AppData(remindersOn = true, tasks = listOf(t.copy(remind = false))), now).isEmpty())
    }

    // ---------- Horas de descanso ----------

    @Test fun horasDeDescanso() {
        val from = 22 * 60; val to = 8 * 60
        assertEquals(dt("2026-12-09T08:00"), Quiet.shift(dt("2026-12-08T23:30"), from, to))
        assertEquals(dt("2026-12-08T08:00"), Quiet.shift(dt("2026-12-08T03:00"), from, to))
        assertEquals(dt("2026-12-08T12:00"), Quiet.shift(dt("2026-12-08T12:00"), from, to))
        assertEquals(dt("2026-12-08T08:00"), Quiet.shift(dt("2026-12-07T22:00"), from, to))
        assertEquals(dt("2026-12-08T08:00"), Quiet.shift(dt("2026-12-08T08:00"), from, to)) // el final ya no es descanso
        // Descanso de día (14:00–16:00).
        assertEquals(dt("2026-12-08T16:00"), Quiet.shift(dt("2026-12-08T15:00"), 14 * 60, 16 * 60))
        // Las insistencias que caen dentro se juntan en un solo aviso al final del descanso.
        val now = dt("2026-12-08T20:00")
        val t = task("q", "2026-12-08", { it.copy(time = "21:50", nagMinutes = 10, nagMax = 3) })
        val plan = ReminderPlan.plan(AppData(remindersOn = true, quietOn = true, tasks = listOf(t)), now)
        assertEquals(listOf(dt("2026-12-08T21:50"), dt("2026-12-09T08:00")), plan.map { it.at })
        // Los temporizadores avisan siempre.
        val timer = com.allthis.ios.data.TimerItem("t", "Horno", 60, endsAt = com.allthis.ios.data.Time.millis(dt("2026-12-08T23:00")))
        assertEquals(dt("2026-12-08T23:00"), ReminderPlan.plan(AppData(quietOn = true, timers = listOf(timer)), now).single().at)
    }

    // ---------- Cuentas atrás ----------

    @Test fun progresoDesdeElInicioDelCiclo() {
        // Una sola vez: lo que falta sobre 365 días, sin depender de cuándo se creó.
        val e = CountdownEvent("v", "Viaje", "2026-12-01", "2026-12-11")
        assertEquals(1f - 3f / 365, eventProgress(e, d("2026-12-08")), 0.0001f)
        // Anual: el ciclo empieza en la ocurrencia anterior (no en la creación), así un cumpleaños cercano se ve casi lleno.
        val cumple = CountdownEvent("c", "Cumple", "2026-12-01", "1990-12-18", repeat = Repeat.YEARLY)
        val now = dt("2026-12-08T10:00")
        assertEquals(d("2026-12-18"), Countdowns.next(cumple, now))
        assertEquals(d("2025-12-18"), Countdowns.cycleStart(cumple, now))
        assertTrue(Countdowns.progress(cumple, now) > 0.95f)
        // Pasado el día, empieza un ciclo nuevo casi vacío.
        assertTrue(Countdowns.progress(cumple, dt("2026-12-19T10:00")) < 0.01f)
        assertEquals(d("2027-12-18"), Countdowns.next(cumple, dt("2026-12-19T10:00")))
    }

    @Test fun editarNoReiniciaElProgreso() {
        val s = Store()
        val id = s.saveCountdown(CountdownEvent("", "Boda", "", "2099-06-01"))
        val start = s.data.value.events.single().start
        s.update { d -> d.copy(events = d.events.map { it.copy(start = "2026-01-01") }) } // como si se hubiera creado hace tiempo
        s.saveCountdown(s.data.value.events.single().copy(title = "Boda de Ana", time = "18:30", icon = "heart", color = "pink", alerts = listOf("1w", "0")))
        val e = s.data.value.events.single { it.id == id }
        assertEquals("2026-01-01", e.start)
        assertEquals("Boda de Ana", e.title)
        assertEquals(listOf("1w", "0"), e.alerts)
        s.saveEvent(id, "Boda", "2099-06-02") // la edición antigua tampoco
        assertEquals("2026-01-01", s.data.value.events.single().start)
        assertEquals("18:30", s.data.value.events.single().time)
        assertTrue(start.isNotBlank())
    }

    @Test fun cuentaAtrasMensualDel31Y29DeFebrero() {
        val m = CountdownEvent("m", "Pago", "2027-01-01", "2027-01-31", repeat = Repeat.MONTHLY)
        assertEquals(d("2027-02-28"), Countdowns.next(m, dt("2027-02-01T00:00")))
        assertEquals(d("2027-03-31"), Countdowns.next(m, dt("2027-03-01T00:00")))
        val b = CountdownEvent("b", "Bisiesto", "2028-01-01", "2028-02-29", repeat = Repeat.YEARLY)
        assertEquals(d("2029-02-28"), Countdowns.next(b, dt("2028-03-01T00:00")))
        assertEquals(d("2032-02-29"), Countdowns.next(b, dt("2031-03-01T00:00")))
        val n = CountdownEvent("n", "Riego", "2026-12-01", "2026-12-01", repeat = Repeat.DAYS, every = 3)
        assertEquals(d("2026-12-10"), Countdowns.next(n, dt("2026-12-08T12:00")))
    }

    @Test fun cambioDeHorario() {
        val madrid = TimeZone.of("Europe/Madrid")
        // Semanal a las 10:00: el domingo del cambio (28-mar-2027) sigue a las 10:00 y ese día dura 23 h.
        val e = CountdownEvent("w", "Clase", "2027-03-01", "2027-03-21", time = "10:00", repeat = Repeat.WEEKLY)
        val sat = dt("2027-03-27T10:00")
        assertEquals(d("2027-03-28"), Countdowns.next(e, sat))
        assertEquals(23L * 60, Countdowns.minutesLeft(e, sat, madrid))
        assertEquals(24L * 60, Countdowns.minutesLeft(e, sat, TimeZone.UTC))
        assertEquals("Mañana", Countdowns.remainingText(e, dt("2027-03-27T09:00"), madrid))
        // Una hora que no existe ese día (02:30) no rompe nada.
        val gap = CountdownEvent("g", "Hueco", "2027-03-01", "2027-03-28", time = "02:30")
        assertNotNull(Countdowns.minutesLeft(gap, dt("2027-03-28T01:00"), madrid))
        // Ya pasada hoy a las 10: la siguiente es la semana que viene.
        assertEquals(d("2027-04-04"), Countdowns.next(e, dt("2027-03-28T10:01")))
    }

    @Test fun eventosPasados() {
        val e = CountdownEvent("p", "Concierto", "2026-11-01", "2026-12-03")
        val now = dt("2026-12-08T12:00")
        assertTrue(Countdowns.isPast(e, now))
        assertEquals("Hace 5 días", Countdowns.remainingText(e, now))
        assertEquals(1f, eventProgress(e, now.date))
        assertFalse(Countdowns.isPast(e.copy(date = "2026-12-08"), now)) // sin hora dura todo el día
        assertTrue(Countdowns.isPast(e.copy(date = "2026-12-08", time = "11:00"), now))
        assertFalse(Countdowns.isPast(e.copy(repeat = Repeat.YEARLY), now)) // si se repite, nunca queda en el pasado
        assertTrue(ReminderPlan.plan(AppData(remindersOn = true, events = listOf(e)), now).isEmpty())
    }

    @Test fun avisosMultiplesDeCuentaAtras() {
        val e = CountdownEvent("e", "Examen", "2026-11-01", "2027-02-20", time = "10:00", alerts = listOf("0", "1d", "2d", "1w", "1m", "5d"))
        val plan = ReminderPlan.plan(AppData(remindersOn = true, events = listOf(e)), dt("2026-12-08T12:00"))
        assertEquals(
            listOf("2027-01-20T10:00", "2027-02-13T10:00", "2027-02-15T10:00", "2027-02-18T10:00", "2027-02-19T10:00", "2027-02-20T10:00"),
            plan.map { it.at.toString() },
        )
        assertEquals(listOf("Falta 1 mes", "Falta 1 semana", "Faltan 5 días", "Faltan 2 días", "Es mañana a las 10:00", "Es ahora (10:00)"), plan.map { it.body })
        assertEquals(plan.size, plan.map { it.id }.toSet().size)
        assertEquals("1 semana antes", Alerts.label("1w"))
        assertEquals("En el momento", Alerts.label("0"))
        // Sin hora: a la hora general.
        val sinHora = ReminderPlan.plan(AppData(remindersOn = true, reminderHour = 8, events = listOf(e.copy(time = null, alerts = listOf("1d")))), dt("2026-12-08T12:00"))
        assertEquals(dt("2027-02-19T08:00"), sinHora.single().at)
        // Sin avisos elegidos: ninguno.
        assertTrue(ReminderPlan.plan(AppData(remindersOn = true, events = listOf(e.copy(alerts = emptyList()))), dt("2026-12-08T12:00")).isEmpty())
    }

    @Test fun avisosDeRecurrentesSinDuplicarYConLimite() {
        val e = CountdownEvent("r", "Reunión", "2026-12-01", "2026-12-07", time = "09:00", repeat = Repeat.WEEKLY, alerts = listOf("0", "1d"))
        val plan = ReminderPlan.plan(AppData(remindersOn = true, events = listOf(e)), dt("2026-12-08T12:00"))
        assertEquals(6, plan.size) // 3 próximas ocurrencias × 2 avisos
        assertEquals(plan.size, plan.map { it.id }.toSet().size)
        assertEquals(dt("2026-12-13T09:00"), plan.first().at)
        val many = (1..80).map { CountdownEvent("x$it", "E$it", "2026-12-01", "2027-03-01", repeat = Repeat.DAILY, alerts = listOf("0", "1d")) }
        val big = ReminderPlan.plan(AppData(remindersOn = true, events = many), dt("2026-12-08T12:00"))
        assertEquals(ReminderPlan.MAX, big.size)
        assertEquals(big.size, big.map { it.id }.toSet().size)
        assertTrue(big.zipWithNext().all { (a, b) -> a.at <= b.at }) // los más próximos
    }

    // ---------- Calendario ----------

    @Test fun calendarioJuntaTodo() {
        val data = AppData(
            tasks = listOf(task("t", "2026-12-10", { it.copy(time = "17:00") })),
            events = listOf(CountdownEvent("e", "Reunión", "2026-12-01", "2026-12-01", repeat = Repeat.WEEKLY)),
            calendar = listOf(CalendarEntry("c", "u1", "Dentista", "2026-12-10", time = "09:30")),
            records = listOf(Rec("r", "journal", "Un buen día", date = "2026-12-10")),
        )
        val items = AgendaCalendar.items(data, d("2026-12-01"), d("2026-12-31"))
        assertEquals(5, items.count { it.kind == CalKind.EVENT }) // 1, 8, 15, 22 y 29
        val day10 = items.filter { it.date == d("2026-12-10") }
        assertEquals(listOf("Un buen día", "Dentista", "Tarea t"), day10.map { it.title }) // primero sin hora
        assertEquals(d("2026-12-07"), AgendaCalendar.weekStart(d("2026-12-10")))
    }

    // ---------- .ics ----------

    @Test fun icsEscribeYLeeConPlegadoYEscapes() {
        val madrid = TimeZone.of("Europe/Madrid")
        val items = listOf(
            com.allthis.ios.data.IcsItem("a1", "Cumpleaños de Ana; fiesta, sorpresa \\ ok", d("2027-02-28"), LocalTime(20, 30), description = "Línea 1\nLínea 2", repeat = Repeat.YEARLY),
            com.allthis.ios.data.IcsItem("d1", "Vacaciones", d("2026-12-20"), end = d("2026-12-24")),
            com.allthis.ios.data.IcsItem("w2", "Riego " + "ñ".repeat(120), d("2026-12-05"), LocalTime(8, 0), repeat = Repeat.WEEKLY, every = 2, until = d("2027-06-30")),
        )
        val text = Ics.write(items, madrid, dt("2026-12-08T10:00"))
        assertTrue(text.lines().all { it.encodeToByteArray().size <= 75 }) // plegado a 75 octetos
        assertTrue(text.contains("SUMMARY:Cumpleaños de Ana\\; fiesta\\, sorpresa \\\\ ok"))
        // Con hora y repetición va con TZID (para que el cambio de horario no la mueva); sin repetición, en UTC.
        assertTrue(text.contains("DTSTART;TZID=Europe/Madrid:20270228T203000"))
        assertTrue(Ics.write(listOf(items[0].copy(repeat = Repeat.NONE)), madrid, dt("2026-12-08T10:00")).contains("DTSTART:20270228T193000Z")) // 20:30 en Madrid = 19:30 UTC
        assertTrue(text.contains("DTEND;VALUE=DATE:20261225")) // fin exclusivo
        assertTrue(text.contains("RRULE:FREQ=WEEKLY;INTERVAL=2;UNTIL=20270630"))
        val back = Ics.parse(text, madrid)
        assertEquals(items.map { it.summary }, back.map { it.summary })
        assertEquals("Línea 1\nLínea 2", back[0].description)
        assertEquals(LocalTime(20, 30), back[0].startTime)
        assertEquals(Repeat.YEARLY, back[0].repeat)
        assertEquals(d("2026-12-24"), back[1].end)
        assertNull(back[1].startTime)
        assertEquals(2, back[2].every)
        assertEquals(d("2027-06-30"), back[2].until)
    }

    @Test fun icsDeOtrasAppsFechasYReglas() {
        val google = """
            BEGIN:VCALENDAR
            BEGIN:VTIMEZONE
            TZID:Europe/Madrid
            END:VTIMEZONE
            BEGIN:VEVENT
            UID:abc@google.com
            DTSTART:20261210T080000Z
            DTEND:20261210T090000Z
            SUMMARY:Reunión con\n el equipo
            LOCATION:Sala 2\, planta 1
            DESCRIPTION:Una línea muy larga que se ha plegado en
              dos trozos
            BEGIN:VALARM
            TRIGGER:-PT15M
            SUMMARY:No es el título
            END:VALARM
            END:VEVENT
            BEGIN:VEVENT
            UID:tz@x
            DTSTART;TZID=America/New_York:20261210T090000
            SUMMARY:Llamada
            RRULE:FREQ=MONTHLY;COUNT=3
            END:VEVENT
            BEGIN:VEVENT
            UID:by@x
            DTSTART;VALUE=DATE:20261207
            SUMMARY:Gimnasio
            RRULE:FREQ=WEEKLY;BYDAY=MO,WE
            END:VEVENT
            BEGIN:VTODO
            UID:todo@x
            DUE;VALUE=DATE:20261215
            SUMMARY:Pagar seguro
            STATUS:COMPLETED
            END:VTODO
            BEGIN:VEVENT
            SUMMARY:Roto sin fecha
            END:VEVENT
            END:VCALENDAR
        """.trimIndent().replace("\n", "\r\n")
        val r = Ics.parse(google, TimeZone.of("Europe/Madrid"))
        assertEquals(listOf("Reunión con\n el equipo", "Llamada", "Gimnasio", "Pagar seguro"), r.map { it.summary })
        assertEquals(LocalTime(9, 0), r[0].startTime) // 08:00Z = 09:00 en Madrid
        assertEquals(LocalTime(10, 0), r[0].endTime)
        assertEquals("Sala 2, planta 1", r[0].location)
        assertEquals("Una línea muy larga que se ha plegado en dos trozos", r[0].description)
        assertEquals(LocalTime(15, 0), r[1].startTime) // 9:00 en Nueva York = 15:00 en Madrid
        assertEquals(Repeat.MONTHLY, r[1].repeat)
        assertEquals(d("2027-02-10"), r[1].until) // COUNT=3
        assertFalse(r[2].simplified) // BYDAY ya se lee entero
        assertEquals("FREQ=WEEKLY;BYDAY=MO,WE", r[2].rule)
        assertNull(r[2].startTime)
        assertTrue(r[3].todo && r[3].completed)
    }

    @Test fun importarIcsNoDuplicaNiBorra() {
        val s = Store()
        s.addTask("Mía", "2026-12-24")
        val ics = "BEGIN:VCALENDAR\r\nBEGIN:VEVENT\r\nUID:u1\r\nDTSTART;VALUE=DATE:20261224\r\nSUMMARY:Nochebuena\r\nEND:VEVENT\r\nBEGIN:VEVENT\r\nUID:u1\r\nDTSTART;VALUE=DATE:20271224\r\nSUMMARY:Nochebuena\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n"
        val m1 = s.importIcs(ics)
        assertTrue(m1.startsWith("Importado: 2"), m1) // mismo UID, otra fecha: son dos
        assertEquals(2, s.data.value.calendar.size)
        val m2 = s.importIcs(ics)
        assertTrue(m2.startsWith("Ya estaba todo"), m2)
        assertEquals(2, s.data.value.calendar.size)
        // Exportar e importar lo propio no repite nada.
        val out = s.exportIcs(TimeZone.UTC)
        assertTrue(out.contains("SUMMARY:Mía"))
        assertTrue(s.importIcs(out, TimeZone.UTC).startsWith("Ya estaba todo"))
        assertEquals(1, s.data.value.tasks.size)
        assertTrue(s.importIcs("hola").contains("no es un calendario"))
        assertEquals(2, Store().data.value.calendar.size)
    }

    // ---------- Compatibilidad y Android ----------

    @Test fun jsonAntiguoSeLeeConLosValoresPorDefecto() {
        val old = """{"tasks":[{"id":"t","title":"Vieja","due":"2026-12-08","done":false,"createdAt":1}],"events":[{"id":"e","title":"Ev","start":"2026-12-01","date":"2026-12-20"}]}"""
        val data = Json { ignoreUnknownKeys = true }.decodeFromString(AppData.serializer(), old)
        assertEquals(Repeat.NONE, data.tasks.single().repeat)
        assertTrue(data.tasks.single().remind)
        assertNull(data.events.single().alerts) // los avisos de siempre
        assertEquals("event", data.events.single().icon)
        assertTrue(data.calendar.isEmpty())
        assertFalse(data.quietOn)
    }

    @Test fun androidTraeLosCamposNuevos() {
        val dec20 = 1_797_724_800_000L + 10 * 3_600_000
        fun js(v: Any?): String = when (v) { null -> "null"; is String -> "\"$v\""; else -> v.toString() }
        fun table(name: String, cols: List<String>, vararg rows: List<Any?>) =
            """{"name":"$name","columns":[${cols.joinToString(",") { js(it) }}],"rows":[${rows.joinToString(",") { r -> "[" + r.joinToString(",") { js(it) } + "]" }}]}"""
        val data = """{"tables":[""" + listOf(
            table("tasks", listOf("id", "title", "notes", "dueAt", "hasTime", "priority", "notify", "done", "doneAt", "isDemo", "createdAt", "ownerModule", "nagMinutes", "nagMax"),
                listOf(1, "Llamar", "", dec20, 1, 2, 1, 0, null, 0, 1, null, 15, 12),
                listOf(2, "Sin aviso", "", dec20, 0, 0, 0, 0, null, 0, 1, null, null, 12)),
            table("events", listOf("id", "title", "iconKey", "colorKey", "anchorLocal", "zoneId", "recurrenceType", "recurrenceInterval", "startAt", "targetAt", "pinned", "alarmsEnabled", "isDemo", "createdAt", "description"),
                listOf(1, "Cumple", "cake", "pink", "1990-02-28T20:30", "Europe/Madrid", "YEARLY", 1, dec20, dec20, 1, 1, 0, 1, "Fiesta"),
                listOf(2, "Sin avisos", "event", "sage", "2027-01-31T00:00", "Europe/Madrid", "MONTHLY", 2, dec20, dec20, 0, 0, 0, 1, "")),
            table("event_alerts", listOf("id", "eventId", "amount", "unit", "enabled"),
                listOf(1, 1, 0, "MINUTES", 1), listOf(2, 1, 1, "WEEKS", 1), listOf(3, 1, 2, "HOURS", 1), listOf(4, 1, 3, "DAYS", 0)),
        ).joinToString(",") + "]}"
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z ->
            for ((n, b) in listOf("data.json" to data, "manifest.json" to """{"format":2,"appVersion":"0.9.22"}""")) { z.putNextEntry(ZipEntry(n)); z.write(b.encodeToByteArray()); z.closeEntry() }
        }
        val r = AndroidImport.readZip(bos.toByteArray()) { "android/$it" }.data
        val t = r.tasks.first { it.id == "a-tasks-1" }
        assertEquals(2, t.priority)
        assertEquals(com.allthis.ios.data.Time.hhmm(dec20), t.time)
        assertEquals(15, t.nagMinutes)
        assertEquals(10, t.nagMax) // el iPhone insiste como mucho 10 veces
        assertTrue(t.remind)
        assertFalse(r.tasks.first { it.id == "a-tasks-2" }.remind)
        assertNull(r.tasks.first { it.id == "a-tasks-2" }.time)
        val e = r.events.first { it.id == "a-events-1" }
        assertEquals("1990-02-28", e.date)
        assertEquals("20:30", e.time)
        assertEquals("cake", e.icon); assertEquals("pink", e.color); assertTrue(e.pinned)
        assertEquals(Repeat.YEARLY, e.repeat)
        assertEquals(listOf("0", "1w", "2h"), e.alerts)
        assertEquals("Fiesta", e.note)
        val e2 = r.events.first { it.id == "a-events-2" }
        assertEquals(Repeat.MONTHLY, e2.repeat); assertEquals(2, e2.every); assertNull(e2.time)
        assertEquals(emptyList(), e2.alerts)
    }

    // ---------- Diario y resumen ----------

    @Test fun diarioUnDiaComoHoyYLineaTemporal() {
        val l = listOf(
            Rec("1", "journal", "Nevó", date = "2025-12-08"),
            Rec("2", "journal", "Mudanza", date = "2021-12-08"),
            Rec("3", "journal", "Otro día", date = "2025-11-02"),
            Rec("4", "journal", "Bisiesto", date = "2024-02-29"),
        )
        assertEquals(listOf("Nevó"), JournalView.onThisDay(l, d("2026-12-08"), 1).map { it.title })
        assertEquals(listOf("Mudanza"), JournalView.onThisDay(l, d("2026-12-08"), 5).map { it.title })
        assertTrue(JournalView.onThisDay(l, d("2026-12-08"), 2).isEmpty())
        assertEquals(listOf("Bisiesto"), JournalView.onThisDay(l, d("2025-02-28"), 1).map { it.title })
        assertEquals(listOf("Diciembre 2025", "Noviembre 2025", "Febrero 2024", "Diciembre 2021"), JournalView.timeline(l).map { it.first })
    }

    @Test fun resumenDiarioConRecurrentesYCitas() {
        val data = AppData(
            events = listOf(CountdownEvent("e", "Riego", "2026-12-01", "2026-12-01", repeat = Repeat.WEEKLY)),
            calendar = listOf(CalendarEntry("c", "u", "Dentista", "2026-12-08", time = "09:30")),
        )
        assertEquals(listOf("Hoy: Riego", "Cita: Dentista a las 09:30"), Daily.lines(data, d("2026-12-08")))
    }
}

private fun todayIso() = com.allthis.ios.data.Format.today().toString()
