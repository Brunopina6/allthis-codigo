package com.allthis.ios

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import com.allthis.ios.data.AppData
import com.allthis.ios.data.AppleCalendar
import com.allthis.ios.data.AppleEvent
import com.allthis.ios.data.AppleMerge
import com.allthis.ios.data.AppleReminder
import com.allthis.ios.data.AppleReminders
import com.allthis.ios.data.AppleRemindersFeed
import com.allthis.ios.data.CalAccess
import com.allthis.ios.data.CalendarEntry
import com.allthis.ios.data.CountdownEvent
import com.allthis.ios.data.DocItem
import com.allthis.ios.data.Format
import com.allthis.ios.data.HapticKind
import com.allthis.ios.data.Haptics
import com.allthis.ios.data.Incoming
import com.allthis.ios.data.IncomingLinks
import com.allthis.ios.data.Job
import com.allthis.ios.data.Movement
import com.allthis.ios.data.NotificationActions
import com.allthis.ios.data.OwnCalendar
import com.allthis.ios.data.OwnCalendarSync
import com.allthis.ios.data.Rec
import com.allthis.ios.data.ReminderFeed
import com.allthis.ios.data.ReminderPlan
import com.allthis.ios.data.Repeat
import com.allthis.ios.data.Snooze
import com.allthis.ios.data.Store
import com.allthis.ios.data.TaskHintKind
import com.allthis.ios.data.TaskItem
import com.allthis.ios.data.TaskPatterns
import com.allthis.ios.data.TaskUndo
import com.allthis.ios.data.Tasks
import com.allthis.ios.data.Time
import com.allthis.ios.data.WeekReview
import com.allthis.ios.data.WorkShift
import com.allthis.ios.data.applyTaskHint
import com.allthis.ios.data.restoreTrashed
import com.allthis.ios.data.sendTaskToReminders
import com.allthis.ios.data.splitTask
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.plus
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Funciones nuevas de la agenda del iPhone (9-dic): el fallo pendiente de «desmarcar la copia», el calendario «AllThis» en el
 * Calendario de Apple, el repaso semanal del domingo, los Recordatorios de Apple, los gestos con háptica y las sugerencias de Tareas.
 */
class FuncionesAgendaTest {
    @get:Rule val rule = createComposeRule()

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-funciones-agenda").toFile().path)
        AppleCalendar.reset()
        AppleReminders.reset()
        AppleRemindersFeed.clear()
        Haptics.played.clear()
    }

    private val today get() = Format.today()
    private fun d(s: String) = LocalDate.parse(s)
    private fun ms(s: String) = Time.millis(LocalDateTime.parse(s))
    private fun scrollTo(tag: String) = rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag(tag))
    private fun toggle(tag: String) { scrollTo(tag); rule.onNode(isToggleable() and hasAnyAncestor(hasTestTag(tag))).performClick(); rule.waitForIdle() }

    // ---------- 0. Pendiente: desmarcar la copia de una serie que se cambió después ----------

    @Test fun desmarcarLaCopiaTrasCambiarLaSerieNoPierdeLaFechaElegida() {
        val store = Store()
        // «Gimnasio» cada lunes desde el 7-dic; se completa el 7-dic: la serie pasa al 14-dic y queda la copia «g-2026-12-07».
        val serie = TaskItem("g", "Gimnasio", due = "2026-12-07", createdAt = 0, repeat = Repeat.WEEKLY, anchor = "2026-12-07")
        store.update { it.copy(tasks = Tasks.toggle(serie, d("2026-12-07"), 1)) }
        assertEquals("2026-12-14", store.data.value.tasks.single { it.id == "g" }.due)
        // La persona la cambia a «cada miércoles» desde el 16-dic (saveTask pone el ancla nueva).
        store.saveTask(store.data.value.tasks.single { it.id == "g" }.copy(due = "2026-12-16"))
        assertEquals("2026-12-16", store.data.value.tasks.single { it.id == "g" }.anchor)
        // Desmarca la copia del 7-dic: antes la serie volvía al lunes 7 (antes de su ancla) y se perdía el 16.
        store.toggleTask("g-2026-12-07")
        val tasks = store.data.value.tasks
        assertEquals("2026-12-16", tasks.single { it.id == "g" }.due)
        assertEquals("2026-12-16", tasks.single { it.id == "g" }.anchor)
        // La copia se queda, pendiente, como antes de la mejora del 9-dic.
        assertFalse(tasks.single { it.id == "g-2026-12-07" }.done)
    }

    @Test fun cambiarSoloElTituloDeLaSerieSigueDejandoDeshacer() {
        val serie = TaskItem("g", "Gimnasio", due = "2026-12-07", createdAt = 0, repeat = Repeat.WEEKLY, anchor = "2026-12-07")
        val after = Tasks.toggle(serie, d("2026-12-07"), 1).map { if (it.id == "g") it.copy(title = "Gimnasio y piscina") else it }
        val copy = after.single { it.done }
        val back = TaskUndo.reopen(copy, after)
        assertNotNull(back)
        assertEquals("2026-12-07", back.single().due)
        // Y con la serie movida a otra fecha que no es de su regla, no se toca.
        val moved = after.map { if (it.id == "g") it.copy(due = "2026-12-16", anchor = "2026-12-16") else it }
        assertNull(TaskUndo.reopen(copy, moved))
    }

    // ---------- 1. Calendario «AllThis» en el Calendario de Apple ----------

    private fun ownData(today: LocalDate): AppData {
        val t = today.toString()
        fun day(n: Int) = today.plus(n, DateTimeUnit.DAY).toString()
        return AppData(
            ownCalOn = true,
            events = listOf(
                CountdownEvent("c1", "Viaje a Lisboa", t, day(10), time = "08:30"),
                CountdownEvent("c2", "Cumpleaños de Ana", t, day(-400), repeat = Repeat.YEARLY),
                CountdownEvent("demo", "Ejemplo", t, day(5), isDemo = true),
            ),
            jobs = listOf(Job("j", "Hospital")),
            workShifts = listOf(
                WorkShift("s1", "j", day(1), start = 22 * 60, end = 6 * 60),
                WorkShift("s2", "j", day(3), kind = "Vacaciones", endDate = day(6)),
                WorkShift("s3", "j", day(2), kind = "Baja", reason = "Privado"),
            ),
            records = listOf(
                Rec("v", "vehicle", "Coche", date = day(20), endDate = day(200)),
                Rec("o", "order", "Auriculares", endDate = day(30)),
                Rec("sub", "subscription", "Música", amountCents = 999, status = "Mes", date = day(4)),
                Rec("cita", "appointment", "Dentista", date = day(2)),
            ),
            docs = listOf(DocItem(id = "dni", title = "DNI", fileName = "dni.pdf", path = "docs/dni.pdf", expires = day(15))),
        )
    }

    @Test fun elCalendarioAllThisLlevaCadaTipoSinLoProtegidoNiDeEjemploNiDeSalud() {
        val today = d("2026-12-09")
        val items = OwnCalendar.items(ownData(today), today)
        val keys = items.map { it.key }
        assertTrue("cd.c1" in keys && "cd.c2" in keys, keys.toString())
        assertFalse("cd.demo" in keys, "los datos de ejemplo no van al Calendario de Apple")
        val turno = items.single { it.key == "work.s1" }
        assertEquals("Turno · Hospital", turno.title); assertEquals("22:00", turno.time); assertEquals("06:00", turno.endTime); assertEquals("2026-12-11", turno.endDate)
        assertEquals("2026-12-15", items.single { it.key == "work.s2" }.endDate)
        assertFalse("work.s3" in keys, "una baja puede ser privada: no se pone")
        assertTrue(keys.any { it.startsWith("garage.v.") }, keys.toString())
        assertTrue("doc.dni" in keys && "war.o" in keys)
        assertTrue(keys.count { it.startsWith("sub.sub.") } >= 4, "los cobros mensuales de los próximos 4 meses")
        assertFalse(items.any { it.title.contains("Dentista") }, "nada de salud")
        // Lo que se repite va con su regla (EKRecurrenceRule), no copiado año a año.
        assertEquals(Repeat.YEARLY, items.single { it.key == "cd.c2" }.repeat)
        // Con Documentos protegidos con Face ID, el DNI no sale (el Calendario de Apple no pide Face ID).
        val locked = OwnCalendar.items(ownData(today).copy(lockedNodes = listOf("files.documents")), today).map { it.key }
        assertFalse("doc.dni" in locked)
        // Y apagando un tipo en Ajustes, desaparece.
        val sinSubs = OwnCalendar.items(ownData(today).copy(ownCalKinds = OwnCalendar.defaultKinds - OwnCalendar.SUBS), today).map { it.key }
        assertFalse(sinSubs.any { it.startsWith("sub.") })
    }

    @Test fun sincronizarCreaActualizaYBorraSoloLoSuyo() {
        AppleCalendar.access = CalAccess.GRANTED
        AppleCalendar.calendars["casa"] = "Casa"
        AppleCalendar.ownEvents["ajeno"] = "casa" to com.allthis.ios.data.OwnCalItem("x", "Cena con amigos", today.toString())
        val store = Store()
        store.update { it.copy(ownCalOn = true, ownCalKinds = listOf(OwnCalendar.COUNTDOWN), events = listOf(CountdownEvent("c1", "Viaje", today.toString(), today.plus(3, DateTimeUnit.DAY).toString()))) }
        var msg = ""
        OwnCalendarSync.run(store) { msg = it }
        val d1 = store.data.value
        assertTrue(d1.ownCalId.isNotBlank() && AppleCalendar.calendars[d1.ownCalId] == "AllThis", msg)
        val ev = d1.ownCalLinks.getValue("cd.c1")
        assertEquals("Viaje", AppleCalendar.ownEvents.getValue(ev).second.title)
        assertTrue(d1.ownCalSyncedAt > 0)
        // Sin cambios no se vuelve a escribir.
        val writes = AppleCalendar.writes
        OwnCalendarSync.run(store) { msg = it }
        assertEquals(writes, AppleCalendar.writes)
        assertTrue(msg.contains("no había nada nuevo"), msg)
        // Cambia en AllThis → cambia el mismo evento.
        store.update { d -> d.copy(events = d.events.map { it.copy(title = "Viaje a Oporto") }) }
        OwnCalendarSync.run(store)
        assertEquals(ev, store.data.value.ownCalLinks.getValue("cd.c1"))
        assertEquals("Viaje a Oporto", AppleCalendar.ownEvents.getValue(ev).second.title)
        // Se borra en AllThis → se quita del calendario «AllThis»; el evento de «Casa» sigue ahí.
        store.update { it.copy(events = emptyList()) }
        OwnCalendarSync.run(store)
        assertFalse(ev in AppleCalendar.ownEvents)
        assertTrue("ajeno" in AppleCalendar.ownEvents)
        assertTrue(store.data.value.ownCalLinks.isEmpty())
    }

    @Test fun siSeBorraElCalendarioEnLaAppCalendarioSeVuelveACrearConTodo() {
        AppleCalendar.access = CalAccess.GRANTED
        val store = Store()
        store.update { it.copy(ownCalOn = true, ownCalKinds = listOf(OwnCalendar.COUNTDOWN), events = listOf(CountdownEvent("c1", "Viaje", today.toString(), today.plus(3, DateTimeUnit.DAY).toString()))) }
        OwnCalendarSync.run(store)
        val first = store.data.value.ownCalId
        AppleCalendar.calendars.clear(); AppleCalendar.ownEvents.clear()
        OwnCalendarSync.run(store)
        val d = store.data.value
        assertTrue(d.ownCalId != first && d.ownCalId in AppleCalendar.calendars)
        assertEquals("Viaje", AppleCalendar.ownEvents.getValue(d.ownCalLinks.getValue("cd.c1")).second.title)
    }

    @Test fun sinPermisoNoSeCreaNadaYSeExplica() {
        AppleCalendar.grantOnRequest = false
        val store = Store()
        store.update { it.copy(ownCalOn = true) }
        var msg = ""
        OwnCalendarSync.run(store) { msg = it }
        assertTrue(AppleCalendar.calendars.isEmpty())
        assertTrue(msg.contains("Ajustes del iPhone"), msg)
        assertTrue(store.data.value.ownCalLinks.isEmpty())
    }

    @Test fun conSoloAnadirOSinLaClaveEnLiveContainerNoSeCreaElCalendario() {
        // «Solo añadir eventos»: EventKit no deja crear calendarios ni encontrar después lo propio; se explica.
        AppleCalendar.access = CalAccess.WRITE_ONLY
        val store = Store()
        store.update { it.copy(ownCalOn = true, events = listOf(CountdownEvent("c1", "Viaje", today.toString(), today.plus(3, DateTimeUnit.DAY).toString()))) }
        var msg = ""
        OwnCalendarSync.run(store) { msg = it }
        assertEquals(OwnCalendarSync.WRITE_ONLY_TEXT, msg)
        assertTrue(AppleCalendar.calendars.isEmpty() && store.data.value.ownCalLinks.isEmpty())
        // Dentro de LiveContainer sin la clave del permiso: no se pide (iOS cerraría la app) y se dice por qué.
        AppleCalendar.reset()
        AppleCalendar.blockedReason = "La app que abre AllThis no declara el permiso de Calendarios."
        OwnCalendarSync.run(store) { msg = it }
        assertEquals(0, AppleCalendar.requests)
        assertEquals("La app que abre AllThis no declara el permiso de Calendarios.", msg)
        assertTrue(AppleCalendar.calendars.isEmpty())
    }

    @Test fun losEventosDelCalendarioAllThisNoSalenDosVecesEnElCalendario() {
        val d = AppData(ownCalId = "cal-1", ownCalLinks = mapOf("cd.c1" to "ev-9"))
        val apple = listOf(
            AppleEvent("ev-9", "Viaje", "2026-12-12"),
            AppleEvent("ev-10", "Otro de AllThis", "2026-12-12", calendarId = "cal-1"),
            AppleEvent("ek1", "Cena", "2026-12-12", calendarId = "casa"),
        )
        assertEquals(listOf("ek1"), AppleMerge.visible(apple, d).map { it.id })
    }

    @Test fun ajustesActivaElCalendarioAllThisYLoQuita() {
        AppleCalendar.access = CalAccess.GRANTED
        val store = Store()
        store.update { it.copy(events = listOf(CountdownEvent("c1", "Viaje", today.toString(), today.plus(3, DateTimeUnit.DAY).toString()))) }
        rule.setContent { AllThisIosApp(store, Screen.Settings) }
        toggle("calendario-allthis-on")
        assertTrue(store.data.value.ownCalOn)
        assertTrue("cd.c1" in store.data.value.ownCalLinks)
        rule.onNodeWithTag("calendario-allthis-mensaje").assertExists()
        // Apagar un tipo lo quita del calendario.
        toggle("calendario-allthis-countdown")
        assertTrue(store.data.value.ownCalLinks.isEmpty())
        // Quitar el calendario (con confirmación) no toca los datos de AllThis.
        scrollTo("calendario-allthis-quitar")
        rule.onNodeWithTag("calendario-allthis-quitar").performClick()
        rule.onNodeWithTag("confirmar-quitar-calendario").performClick()
        rule.waitForIdle()
        assertTrue(AppleCalendar.calendars.isEmpty())
        assertFalse(store.data.value.ownCalOn)
        assertEquals(1, store.data.value.events.size)
    }

    // ---------- 2. Repaso semanal del domingo ----------

    private fun weekData(): AppData {
        val dayOfDone = ms("2026-12-10T18:00")
        return AppData(
            tasks = listOf(
                TaskItem("h1", "Llamar al banco", due = "2026-12-10", done = true, createdAt = 0, doneAt = dayOfDone),
                TaskItem("h0", "De la semana pasada", done = true, createdAt = 0, doneAt = ms("2026-12-03T10:00")),
                TaskItem("v", "Renovar el seguro", due = "2026-12-01", createdAt = 0),
                TaskItem("s", "Ordenar el trastero", createdAt = 0),
                TaskItem("n", "Pagar la comunidad", due = "2026-12-16", createdAt = 0),
            ),
            records = listOf(
                Rec("r", "routine", "Estirar", history = listOf("2026-12-07", "2026-12-08", "2026-12-12")),
                Rec("car", "vehicle", "Coche", date = "2026-12-17"),
                Rec("sub", "subscription", "Música", amountCents = 999, status = "Mes", date = "2026-11-18"),
                Rec("cita", "appointment", "Dentista", date = "2026-12-15"),
            ),
            calendar = listOf(CalendarEntry("e", "e", "Reunión del cole", "2026-12-15", time = "17:00")),
            movements = listOf(
                Movement("m1", 3000, false, "Comida", date = "2026-12-08", createdAt = 0),
                Movement("m2", 2000, false, "Comida", date = "2026-11-30", createdAt = 0),
                Movement("m3", 4000, false, "Comida", date = "2026-11-24", createdAt = 0),
            ),
        )
    }

    @Test fun elRepasoJuntaLoHechoLoColgadoYLoQueViene() {
        val r = WeekReview.build(weekData(), d("2026-12-13")) { Format.dayOf(it) }
        assertEquals(d("2026-12-07"), r.from); assertEquals(d("2026-12-13"), r.to)
        assertEquals(listOf("h1"), r.doneTasks.map { it.id })
        assertEquals(7, r.routinesDue); assertEquals(3, r.routinesDone)
        assertEquals(3000, r.spentCents)
        // Media de las semanas enteras desde el primer movimiento (martes 24-nov): la de ese día está a medias y no cuenta → 20 €.
        assertEquals(2000, r.avgWeekCents)
        assertEquals(listOf("v"), r.overdue.map { it.id }); assertEquals(listOf("s"), r.undated.map { it.id })
        val next = r.next.map { it.text }
        assertTrue(next.any { it.contains("Reunión del cole") && it.startsWith("17:00") }, next.toString())
        assertTrue(next.any { it == "Tarea: Pagar la comunidad" })
        assertTrue(next.any { it == "ITV de Coche" }, next.toString())
        assertTrue(next.any { it.startsWith("Cobro de Música") }, next.toString())
        assertFalse(next.any { it.contains("Dentista") }, "nada de salud")
        assertEquals("Has gastado 30,00 € esta semana; tu media es de 20,00 € (un 50 % más).", WeekReview.spendingLine(r))
    }

    @Test fun elAvisoDelDomingoEsUnoYAbreElRepaso() {
        val base = AppData(weekReviewOn = true, weekReviewHour = 19, weekReviewMinute = 30)
        assertEquals(LocalDateTime.parse("2026-12-13T19:30"), WeekReview.nextAt(base, LocalDateTime.parse("2026-12-09T10:00")))
        assertEquals(LocalDateTime.parse("2026-12-20T19:30"), WeekReview.nextAt(base, LocalDateTime.parse("2026-12-13T20:00")))
        val plan = ReminderPlan.plan(base, LocalDateTime.parse("2026-12-09T10:00"))
        val week = plan.filter { it.id.startsWith("allthis.week.") }
        assertEquals(listOf("allthis.week.2026-12-13"), week.map { it.id })
        assertEquals("Tu semana", week.single().title)
        assertFalse(week.single().body.contains("Renovar"))
        assertTrue(ReminderPlan.plan(base.copy(weekReviewOn = false), LocalDateTime.parse("2026-12-09T10:00")).none { it.id.startsWith("allthis.week.") })
        // Tocar el aviso abre allthis://abrir?seccion=agenda.week, que lleva a la pantalla del repaso.
        val link = NotificationActions.linkFor("allthis.week.2026-12-13")
        assertEquals(WeekReview.LINK, link)
        assertNull(NotificationActions.linkFor("allthis.task.x"))
        val inc = IncomingLinks.parse(link!!)
        assertEquals(Incoming.Open("agenda.week"), inc)
        assertEquals(Screen.WeekReview, IosAvailability.screenFor(inc!!))
    }

    @Test fun enElRepasoSeMandaAlLunesSeQuitaYSeDeshace() {
        val store = Store()
        val past = today.plus(-3, DateTimeUnit.DAY).toString()
        store.update { it.copy(tasks = listOf(TaskItem("v", "Renovar el seguro", due = past, createdAt = 0), TaskItem("s", "Ordenar el trastero", createdAt = 0))) }
        rule.setContent { AllThisIosApp(store, Screen.WeekReview) }
        rule.onNodeWithTag("repaso-hecho").assertExists()
        scrollTo("repaso-lunes-v")
        rule.onNodeWithTag("repaso-lunes-v").performClick()
        rule.waitForIdle()
        val monday = com.allthis.ios.data.AgendaCalendar.weekStart(today).plus(7, DateTimeUnit.DAY).toString()
        assertEquals(monday, store.data.value.tasks.single { it.id == "v" }.due)
        scrollTo("repaso-quitar-s")
        rule.onNodeWithTag("repaso-quitar-s").performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.tasks.none { it.id == "s" })
        rule.onNodeWithTag("deshacer").performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.tasks.any { it.id == "s" && it.title == "Ordenar el trastero" })
        assertTrue(store.data.value.trash.isEmpty())
    }

    // ---------- 3. Recordatorios de Apple y Siri ----------

    @Test fun losRecordatoriosSeVenSinDuplicarYConSuLinea() {
        val t = today.toString()
        val all = listOf(
            AppleReminder("r1", "Comprar pilas", t, "18:00", "Recordatorios", "l1"),
            AppleReminder("r2", "Del futuro", today.plus(5, DateTimeUnit.DAY).toString()),
            AppleReminder("r3", "Sin fecha"),
            AppleReminder("r4", "Enviada desde AllThis", t),
        )
        val d = AppData(appleReminderLinks = mapOf("tarea" to "r4"), tasks = listOf(TaskItem("tarea", "Enviada desde AllThis", createdAt = 0)))
        val visible = ReminderFeed.visible(all, d)
        assertEquals(listOf("r1", "r2", "r3"), visible.map { it.id })
        assertEquals(listOf("r1", "r3"), ReminderFeed.today(visible, t).map { it.id })
        assertEquals("Hoy · 18:00 · Recordatorios · de Recordatorios", ReminderFeed.line(all[0], t))
    }

    @Test fun activarRecordatoriosLosEnseñaEnTareasYEnHoyYSeMarcanHechos() {
        AppleReminders.grantOnRequest = true
        AppleReminders.stored += AppleReminder("r1", "Comprar pilas", today.toString(), null, "Recordatorios", "l1")
        AppleReminders.stored += AppleReminder("r2", "Leche", null, null, "Compras", "l2")
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Settings) }
        toggle("recordatorios-apple-on")
        assertTrue(store.data.value.appleRemindersOn)
        assertEquals(1, AppleReminders.requests)
        // Solo la lista «Recordatorios»: se quita «Compras».
        toggle("recordatorios-lista-l2")
        assertEquals(listOf("l1"), store.data.value.appleReminderLists)
        assertEquals(listOf("r1"), AppleRemindersFeed.items.value.map { it.id })
    }

    @Test fun recordatoriosEnHoyDelInicio() {
        AppleReminders.access = CalAccess.GRANTED
        AppleReminders.stored += AppleReminder("r1", "Comprar pilas", today.toString(), null, "Recordatorios", "l1")
        AppleReminders.stored += AppleReminder("r2", "Para el mes que viene", today.plus(30, DateTimeUnit.DAY).toString())
        val store = Store()
        store.update { it.copy(appleRemindersOn = true) }
        rule.setContent { AllThisIosApp(store) }
        rule.waitForIdle()
        scrollTo("hoy-recordatorio-r1")
        rule.onNodeWithTag("hoy-recordatorio-r1").assertExists()
        rule.onNodeWithTag("hoy-recordatorio-r2").assertDoesNotExist()
    }

    @Test fun recordatoriosEnTareasSeMarcanHechos() {
        AppleReminders.access = CalAccess.GRANTED
        AppleReminders.stored += AppleReminder("r1", "Comprar pilas", today.toString(), null, "Recordatorios", "l1")
        val store = Store()
        store.update { it.copy(appleRemindersOn = true) }
        rule.setContent { AllThisIosApp(store, Screen.Tasks) }
        rule.waitForIdle()
        scrollTo("recordatorio-apple-r1")
        rule.onNodeWithContentDescription("Marcar como hecha: Comprar pilas").performClick()
        rule.waitForIdle()
        assertEquals(listOf("r1"), AppleReminders.completed)
        rule.onNodeWithTag("recordatorio-apple-r1").assertDoesNotExist()
        // Nada se copió a AllThis.
        assertTrue(store.data.value.tasks.isEmpty())
    }

    @Test fun dentroDeLiveContainerSinLaClaveNoSePideElPermiso() {
        AppleReminders.blockedReason = "La app que abre AllThis no declara el permiso de Recordatorios."
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Settings) }
        toggle("recordatorios-apple-on")
        assertEquals(0, AppleReminders.requests)
        assertFalse(store.data.value.appleRemindersOn)
        rule.onNodeWithTag("recordatorios-apple-mensaje").assertExists()
    }

    @Test fun mandarUnaTareaARecordatoriosNoLaDuplica() {
        AppleReminders.access = CalAccess.GRANTED
        val store = Store()
        store.update { it.copy(appleRemindersOn = true, tasks = listOf(TaskItem("t", "Comprar regalo", due = today.toString(), time = "18:00", createdAt = 0))) }
        var msg = ""
        store.sendTaskToReminders("t", "l2") { msg = it }
        val r = AppleReminders.stored.single()
        assertEquals("Comprar regalo", r.title); assertEquals("18:00", r.time); assertEquals("l2", r.listId)
        assertEquals(r.id, store.data.value.appleReminderLinks["t"])
        assertTrue(msg.contains("añadida"), msg)
        store.sendTaskToReminders("t", null) { msg = it }
        assertEquals(1, AppleReminders.stored.size)
        AppleRemindersFeed.refresh(store.data.value)
        assertTrue(AppleRemindersFeed.items.value.isEmpty(), "no sale dos veces: la tarea ya está en la lista")
    }

    // ---------- 4. Gestos de deslizar con háptica ----------

    @Test fun deslizarALaDerechaMarcaHechoYVibra() {
        val store = Store()
        store.update { it.copy(tasks = listOf(TaskItem("a", "Tender la ropa", createdAt = 0))) }
        rule.setContent { AllThisIosApp(store, Screen.Tasks) }
        scrollTo("fila-tarea-a")
        rule.onNodeWithTag("fila-tarea-a").performTouchInput { swipe(Offset(width * 0.2f, centerY), Offset(width * 0.95f, centerY), 250) }
        rule.waitForIdle()
        assertTrue(store.data.value.tasks.single().done)
        assertTrue(HapticKind.SUCCESS in Haptics.played)
    }

    @Test fun sinRespuestaHapticaNoVibra() {
        val store = Store()
        store.update { it.copy(hapticsOn = false, tasks = listOf(TaskItem("a", "Tender la ropa", createdAt = 0))) }
        rule.setContent { AllThisIosApp(store, Screen.Tasks) }
        scrollTo("fila-tarea-a")
        rule.onNodeWithContentDescription("Marcar como hecha: Tender la ropa").performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.tasks.single().done)
        assertTrue(Haptics.played.isEmpty())
    }

    @Test fun deslizarALaIzquierdaBorraYSeDeshace() {
        val store = Store()
        store.update { it.copy(tasks = listOf(TaskItem("a", "Tender la ropa", createdAt = 0, priority = 1))) }
        rule.setContent { AllThisIosApp(store, Screen.Tasks) }
        scrollTo("fila-tarea-a")
        rule.onNodeWithTag("fila-tarea-a").performTouchInput { swipe(Offset(width * 0.9f, centerY), Offset(width * 0.1f, centerY), 250) }
        rule.waitForIdle()
        rule.onNodeWithTag("deslizar-borrar").performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.tasks.isEmpty())
        rule.onNodeWithTag("deshacer").performClick()
        rule.waitForIdle()
        assertEquals(TaskItem("a", "Tender la ropa", createdAt = 0, priority = 1), store.data.value.tasks.single())
        assertTrue(store.data.value.trash.isEmpty())
    }

    @Test fun deslizarALaIzquierdaPospone() {
        val store = Store()
        store.update { it.copy(tasks = listOf(TaskItem("a", "Tender la ropa", due = today.toString(), createdAt = 0))) }
        rule.setContent { AllThisIosApp(store, Screen.Tasks) }
        scrollTo("fila-tarea-a")
        rule.onNodeWithTag("fila-tarea-a").performTouchInput { swipe(Offset(width * 0.9f, centerY), Offset(width * 0.1f, centerY), 250) }
        rule.waitForIdle()
        rule.onNodeWithTag("deslizar-posponer-HOUR").performClick()
        rule.waitForIdle()
        val t = store.data.value.tasks.single()
        assertNotNull(t.snoozeUntil); assertEquals(today.toString(), t.due); assertEquals(1, t.snoozeCount)
    }

    @Test fun enElCalendarioSeCambiaDeMesDeslizando() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Calendar) }
        val next = LocalDate(today.year, today.month, 1).plus(1, DateTimeUnit.MONTH)
        val prev = LocalDate(today.year, today.month, 1).plus(-1, DateTimeUnit.MONTH)
        rule.onNodeWithText(Format.month(today.year, today.month.ordinal + 1)).assertExists()
        rule.onNodeWithTag("calendario-gestos").performTouchInput { swipe(Offset(width * 0.85f, centerY), Offset(width * 0.15f, centerY), 250) }
        rule.waitForIdle()
        rule.onNodeWithText(Format.month(next.year, next.month.ordinal + 1)).assertExists()
        assertTrue(HapticKind.LIGHT in Haptics.played)
        // Dos a la derecha: el mes anterior al de hoy.
        repeat(2) { rule.onNodeWithTag("calendario-gestos").performTouchInput { swipe(Offset(width * 0.15f, centerY), Offset(width * 0.85f, centerY), 250) }; rule.waitForIdle() }
        rule.onNodeWithText(Format.month(prev.year, prev.month.ordinal + 1)).assertExists()
        // Empezar en el borde izquierdo es el gesto de volver: no cambia de mes (y sale del calendario).
        rule.onNodeWithTag("calendario-gestos").performTouchInput { swipe(Offset(4f, centerY), Offset(width * 0.85f, centerY), 250) }
        rule.waitForIdle()
        rule.onNodeWithTag("calendario-gestos").assertDoesNotExist()
    }

    // ---------- 5. Tareas atascadas y repeticiones ----------

    @Test fun posponerSeCuentaYConTresVecesSePropone() {
        val now = LocalDateTime.parse("2026-12-09T10:00")
        var t = TaskItem("t", "Llamar al seguro", due = "2026-12-09", createdAt = 0)
        t = Tasks.snooze(t, Snooze.MIN10, now, 9)
        // Desde el botón del aviso también cuenta.
        val fromNotice = NotificationActions.apply(AppData(tasks = listOf(t)), "allthis.task.t", NotificationActions.snooze60, now, 0)!!
        t = Tasks.snooze(fromNotice.tasks.single(), Snooze.TOMORROW, now, 9)
        assertEquals(3, t.snoozeCount)
        val h = TaskPatterns.hints(listOf(t), emptyList(), d("2026-12-09")).single()
        assertEquals(TaskHintKind.STUCK, h.kind)
        assertEquals("Has pospuesto «Llamar al seguro» 3 veces: ¿la partimos, le ponemos otro día o la quitamos?", h.text)
        // Le pone otro día: deja de contar.
        val store = Store()
        store.update { it.copy(tasks = listOf(t)) }
        store.saveTask(t.copy(due = "2026-12-12"))
        assertEquals(0, store.data.value.tasks.single().snoozeCount)
        // Partirla: el primer paso para hoy y la grande deja de proponerse.
        store.update { it.copy(tasks = listOf(t)) }
        store.splitTask("t", "Buscar la póliza", d("2026-12-09"))
        assertEquals(2, store.data.value.tasks.size)
        assertEquals("2026-12-09", store.data.value.tasks.single { it.title == "Buscar la póliza" }.due)
        assertTrue(TaskPatterns.stuck(store.data.value.tasks).isEmpty())
    }

    @Test fun loQueSeCreaAManoCadaDosSemanasSeHaceRepetitiva() {
        val tasks = listOf("2026-11-01", "2026-11-15", "2026-11-29").mapIndexed { i, day -> TaskItem("s$i", "Cambiar sábanas", due = day, done = true, createdAt = 0, doneAt = 0) } +
            TaskItem("s3", "cambiar SÁBANAS", due = "2026-12-13", createdAt = 0)
        assertEquals(Repeat.WEEKLY to 2, TaskPatterns.rule(tasks.map { d(it.due!!) }))
        val h = TaskPatterns.repeats(tasks, d("2026-12-09")).single()
        assertEquals("Creas «cambiar SÁBANAS» cada 2 semanas a mano: ¿la hago repetitiva?", h.text)
        assertEquals("s3", h.taskId)
        val store = Store()
        store.update { it.copy(tasks = tasks) }
        store.applyTaskHint(h)
        val s3 = store.data.value.tasks.single { it.id == "s3" }
        assertEquals(Repeat.WEEKLY, s3.repeat); assertEquals(2, s3.every); assertEquals("2026-12-13", s3.anchor)
        assertTrue(TaskPatterns.repeats(store.data.value.tasks, d("2026-12-09")).isEmpty())
        // Huecos sin regularidad: nada.
        assertNull(TaskPatterns.rule(listOf("2026-11-01", "2026-11-03", "2026-11-20", "2026-11-21", "2026-12-09").map(::d)))
        // Las copias hechas de una tarea que ya se repite no cuentan.
        val serie = listOf(TaskItem("x", "Regar", due = "2026-12-12", createdAt = 0, repeat = Repeat.DAILY)) +
            (1..5).map { TaskItem("x-2026-12-0$it", "Regar", due = "2026-12-0$it", done = true, createdAt = 0) }
        assertTrue(TaskPatterns.repeats(serie, d("2026-12-09")).isEmpty())
    }

    @Test fun laHoraHabitualSeProponeYSeAplica() {
        val done = listOf("2026-12-05T19:28", "2026-12-06T19:31", "2026-12-07T19:36", "2026-12-08T07:00").mapIndexed { i, s ->
            TaskItem("x-$i", "Regar", done = true, createdAt = 0, doneAt = ms(s))
        }
        val pending = TaskItem("x", "Regar", due = "2026-12-09", createdAt = 0, repeat = Repeat.DAILY, anchor = "2026-12-01")
        val h = TaskPatterns.hours(done + pending).single()
        assertEquals("19:30", h.time)
        assertEquals("Sueles completar «Regar» hacia las 19:30: ¿le pongo esa hora?", h.text)
        val store = Store()
        store.update { it.copy(tasks = done + pending) }
        store.applyTaskHint(h)
        assertEquals("19:30", store.data.value.tasks.single { it.id == "x" }.time)
        assertTrue(TaskPatterns.hours(store.data.value.tasks).isEmpty())
        // Horas muy repartidas: no hay hora habitual.
        val scattered = listOf("08:00", "13:00", "21:00").mapIndexed { i, s -> TaskItem("y-$i", "Leer", done = true, createdAt = 0, doneAt = ms("2026-12-0${i + 1}T$s")) }
        assertTrue(TaskPatterns.hours(scattered + TaskItem("y", "Leer", due = "2026-12-09", createdAt = 0)).isEmpty())
    }

    @Test fun laTarjetaDeSugerenciasAplicaYNoVuelveASugerir() {
        val store = Store()
        val stuck = TaskItem("t", "Llamar al seguro", due = today.toString(), createdAt = 0, snoozeCount = 4)
        val sheets = listOf(28, 14, 0).mapIndexed { i, n -> TaskItem("s$i", "Cambiar sábanas", due = today.plus(-n, DateTimeUnit.DAY).toString(), done = i < 2, createdAt = 0) }
        store.update { it.copy(tasks = listOf(stuck) + sheets) }
        rule.setContent { AllThisIosApp(store, Screen.Tasks) }
        scrollTo("sugerencias-tareas")
        rule.onNodeWithTag("sugerencia-stuck.t").assertExists()
        rule.onNodeWithTag("sugerencia-repeat.cambiar sabanas").assertExists()
        rule.onNodeWithTag("sugerencia-aplicar").performClick()
        rule.waitForIdle()
        assertEquals(Repeat.WEEKLY, store.data.value.tasks.single { it.id == "s2" }.repeat)
        rule.onNodeWithTag("sugerencia-mensaje").assertExists()
        rule.onNodeWithTag("sugerencia-descartar").performClick()
        rule.waitForIdle()
        assertEquals(listOf("stuck.t"), store.data.value.taskHintsDismissed)
        rule.onNodeWithTag("sugerencia-stuck.t").assertDoesNotExist()
        assertTrue(TaskPatterns.hints(store.data.value.tasks, store.data.value.taskHintsDismissed, today).isEmpty())
    }

    @Test fun partirDesdeLaTarjeta() {
        val store = Store()
        store.update { it.copy(tasks = listOf(TaskItem("t", "Hacer la declaración", createdAt = 0, snoozeCount = 3))) }
        rule.setContent { AllThisIosApp(store, Screen.Tasks) }
        scrollTo("sugerencias-tareas")
        rule.onNodeWithTag("sugerencia-partir").performClick()
        rule.onNodeWithTag("primer-paso").performTextInput("Pedir el borrador")
        rule.onNodeWithTag("confirmar-partir").performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.tasks.any { it.title == "Pedir el borrador" && it.due == today.toString() })
        assertEquals(0, store.data.value.tasks.single { it.id == "t" }.snoozeCount)
    }

    @Test fun restaurarNoDuplica() {
        val store = Store()
        val t = TaskItem("a", "Algo", createdAt = 0)
        store.update { it.copy(tasks = listOf(t)) }
        store.deleteTask("a")
        store.update { it.copy(tasks = listOf(t)) }
        assertTrue(store.restoreTrashed(store.data.value.trash.single().id))
        assertEquals(1, store.data.value.tasks.size); assertTrue(store.data.value.trash.isEmpty())
    }
}
