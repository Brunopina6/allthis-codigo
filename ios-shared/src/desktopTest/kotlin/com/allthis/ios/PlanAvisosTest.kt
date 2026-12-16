package com.allthis.ios

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.allthis.ios.data.AlarmAuth
import com.allthis.ios.data.AlarmPlan
import com.allthis.ios.data.AlarmSupport
import com.allthis.ios.data.AppData
import com.allthis.ios.data.AppTriggers
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.Clipboard
import com.allthis.ios.data.CountdownEvent
import com.allthis.ios.data.Format
import com.allthis.ios.data.HostEnv
import com.allthis.ios.data.HostInfo
import com.allthis.ios.data.HourMin
import com.allthis.ios.data.Incoming
import com.allthis.ios.data.IncomingLinks
import com.allthis.ios.data.InstallMode
import com.allthis.ios.data.InstallModes
import com.allthis.ios.data.KmDue
import com.allthis.ios.data.Maintenance
import com.allthis.ios.data.Nagging
import com.allthis.ios.data.NotificationActions
import com.allthis.ios.data.Notifier
import com.allthis.ios.data.NotifyCheck
import com.allthis.ios.data.NotifyProbe
import com.allthis.ios.data.PlannedReminder
import com.allthis.ios.data.Rec
import com.allthis.ios.data.ReminderPlan
import com.allthis.ios.data.ReminderQuota
import com.allthis.ios.data.ReminderSync
import com.allthis.ios.data.ReminderTick
import com.allthis.ios.data.RepeatRule
import com.allthis.ios.data.Store
import com.allthis.ios.data.SystemAlarms
import com.allthis.ios.data.TaskItem
import com.allthis.ios.data.TechLog
import com.allthis.ios.data.TechLogDisk
import com.allthis.ios.data.Time
import com.allthis.ios.data.TimerItem
import com.allthis.ios.data.Watchdog
import com.allthis.ios.data.checkKmDue
import com.allthis.ios.data.stopNagging
import kotlinx.datetime.LocalDateTime
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Agenda: avisos fiables (plan 3.2, 10-dic). Avisos que se repiten solos para tomas sin fecha de fin y rutinas, cupo real de 64,
 * aviso de seguridad, recálculo al volver y al cambiar la hora, «Dejar de insistir» (aviso y tarjeta), aviso de prueba («Fix Local
 * Notification»), alarmas de AlarmKit según el modo y el aviso de mantenimiento por km.
 */
class PlanAvisosTest {
    @get:Rule val rule = createComposeRule()

    private val lc380 = HostInfo(InstallMode.LIVECONTAINER, "LiveContainer", "3.8.0", "AllThis.app", "C0FFEE-12", "27.0",
        InstallModes.keysOfInterest.toSet() - InstallModes.ALARMS_KEY)
    private val direct = HostInfo(InstallMode.DIRECT, iosVersion = "27.0", declared = InstallModes.keysOfInterest.toSet())

    // Lunes 7-dic-2026, 10:00.
    private val now = LocalDateTime(2026, 12, 7, 10, 0)

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-plan-avisos").toFile().path)
        Notifier.granted = true; Notifier.permissionState = true; Notifier.scheduled = emptyList(); Notifier.schedules = 0
        Notifier.resetReliable(); SystemAlarms.reset(); HostEnv.reset(); ReminderTick.reset(); AppTriggers.reset()
        TechLogDisk.reset(); TechLog.resetSession(); Clipboard.text = null
    }

    @After fun despues() { Notifier.resetReliable(); SystemAlarms.reset(); HostEnv.reset(); ReminderTick.reset(); AppTriggers.reset() }

    private fun textOf(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()
    private fun bajarHasta(tag: String) = rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag(tag))

    private fun med(id: String, times: String, end: String? = null, start: String? = null) =
        Rec(id, "med", "Ibuprofeno", date = start, endDate = end, extra = mapOf("times" to times))
    private fun routine(id: String, days: String, time: String, history: List<String> = emptyList()) =
        Rec(id, "routine", "Estirar", history = history, extra = mapOf("days" to days, "time" to time))

    // ───────────── Repetitivos: tomas y rutinas ─────────────

    @Test fun tomasSinFechaDeFinSeRepitenSolas() {
        val d = AppData(remindersOn = true, records = listOf(med("m1", "8, 20:30")))
        val plan = ReminderPlan.plan(d, now)
        val doses = plan.filter { it.id.startsWith("allthis.rec.m1.dose") }
        assertEquals(listOf("allthis.rec.m1.dose.cada.2030", "allthis.rec.m1.dose.cada.0800"), doses.map { it.id }, "las de 20:30 hoy y las 8:00 mañana")
        assertEquals(RepeatRule(8, 0), doses.last().repeat)
        assertEquals(LocalDateTime(2026, 12, 8, 8, 0), doses.last().at, "la próxima vez que suena")
        assertEquals(LocalDateTime(2026, 12, 7, 20, 30), doses.first().at)
        // Antes eran 2 días de avisos sueltos (como mucho 8); ahora 2 avisos, sin aviso de seguridad.
        val built = ReminderTick.build(d, now, 0, false)
        assertTrue(built.list.none { it.id == Watchdog.ID })
    }

    @Test fun tomasConFechaDeFinVanSueltasYConAvisoDeSeguridad() {
        // Con fecha de fin: avisos sueltos (no avisa de un tratamiento ya terminado).
        val ending = AppData(remindersOn = true, records = listOf(med("m1", "8, 20", end = "2026-12-20")))
        val plan = ReminderPlan.plan(ending, now)
        val doses = plan.filter { it.id.startsWith("allthis.rec.m1.dose") }
        assertTrue(doses.all { it.repeat == null })
        assertEquals(listOf("2026-12-07T20:00", "2026-12-08T08:00", "2026-12-08T20:00"), doses.map { it.at.toString() })
        // Sigue después de la ventana: «Abre AllThis…» 5 min después de la última toma programada.
        val wd = ReminderTick.build(ending, now, 0, false).list.single { it.id == Watchdog.ID }
        assertEquals(LocalDateTime(2026, 12, 8, 20, 5), wd.at)
        assertTrue(wd.body.contains("tomas y rutinas"))
        // Si el tratamiento acaba dentro de la ventana, no hace falta.
        val short = ending.copy(records = listOf(med("m1", "8, 20", end = "2026-12-08")))
        assertTrue(ReminderTick.build(short, now, 0, false).list.none { it.id == Watchdog.ID })
        // Empieza más adelante: sueltos (un repetitivo avisaría antes de empezar).
        val later = ending.copy(records = listOf(med("m1", "8", start = "2026-12-08")))
        assertTrue(ReminderPlan.plan(later, now).filter { it.id.contains("dose") }.all { it.repeat == null })
    }

    @Test fun rutinasSemanalesYBucleSiHoyYaEstaHecha() {
        val laborables = AppData(remindersOn = true, records = listOf(routine("r1", "De lunes a viernes", "18:00")))
        val rules = ReminderPlan.plan(laborables, now).filter { it.id.startsWith("allthis.rec.r1.routine") }
        assertEquals((1..5).map { RepeatRule(18, 0, it) }, rules.map { it.repeat }.sortedBy { it!!.weekday })
        assertEquals("allthis.rec.r1.routine.cada.1800.d1", rules.first().id, "hoy lunes a las 18:00 es la primera")
        val todos = laborables.copy(records = listOf(routine("r1", "Todos los días", "18:00")))
        assertEquals(listOf(RepeatRule(18, 0)), ReminderPlan.plan(todos, now).filter { it.id.contains("routine") }.map { it.repeat })
        // Hoy ya está hecha y su hora no ha pasado: el bucle de 3 días con avisos sueltos (iOS la avisaría hoy igual).
        val hecha = laborables.copy(records = listOf(routine("r1", "Todos los días", "18:00", history = listOf("2026-12-07"))))
        val loose = ReminderPlan.plan(hecha, now).filter { it.id.contains("routine") }
        assertEquals(listOf("allthis.rec.r1.routine.2026-12-08", "allthis.rec.r1.routine.2026-12-09"), loose.map { it.id })
        assertNotNull(ReminderTick.build(hecha, now, 0, false).list.firstOrNull { it.id == Watchdog.ID }, "la rutina sigue: aviso de seguridad")
        // Hecha hoy pero su hora ya pasó: vuelve a ser repetitiva.
        val tarde = LocalDateTime(2026, 12, 7, 19, 0)
        assertTrue(ReminderPlan.plan(hecha, tarde).filter { it.id.contains("routine") }.all { it.repeat != null })
    }

    @Test fun lasHorasDeDescansoMuevenTambienLaRegla() {
        val d = AppData(remindersOn = true, quietOn = true, quietFrom = 23 * 60, quietTo = 7 * 60,
            records = listOf(med("m1", "23:30"), routine("r1", "Lunes, miércoles y viernes", "23:30")))
        val plan = ReminderPlan.plan(d, now)
        assertEquals(RepeatRule(7, 0), plan.single { it.id.contains("dose") }.repeat)
        // Lunes, miércoles y viernes a las 23:30 → martes, jueves y sábado a las 7:00.
        assertEquals(listOf(2, 4, 6), plan.filter { it.id.contains("routine") }.mapNotNull { it.repeat?.weekday }.sorted())
        assertEquals(RepeatRule(7, 0, 2).next(now), LocalDateTime(2026, 12, 8, 7, 0))
        // La firma cambia si cambia la regla: se reprograma.
        val a = ReminderSync.signature(listOf(plan.first()))
        val b = ReminderSync.signature(listOf(plan.first().copy(repeat = RepeatRule(8, 0))))
        assertFalse(a == b)
    }

    // ───────────── Cupo real ─────────────

    @Test fun cupoRealConAvisosDeOtrasApps() {
        assertEquals(63, ReminderQuota.slots(0))
        assertEquals(53, ReminderQuota.slots(10))
        assertEquals(47, ReminderQuota.slots(null), "si iOS no contesta, 48 en total")
        assertEquals(0, ReminderQuota.slots(70))
        // 30 tareas con hora y una toma sin fecha de fin; 60 avisos de otras apps → caben 3.
        val tasks = (1..30).map { TaskItem("t$it", "Tarea $it", "2026-12-${(8 + it / 5).toString().padStart(2, '0')}", createdAt = 0, time = "09:${(it % 60).toString().padStart(2, '0')}") }
        val d = AppData(remindersOn = true, tasks = tasks, records = listOf(med("m1", "8")))
        val b = ReminderTick.build(d, now, 60, false)
        assertEquals(3, b.status.slots)
        // Primero los repetitivos, luego los sueltos más próximos; y el de seguridad a la hora del primero que no cupo.
        assertEquals("allthis.rec.m1.dose.cada.0800", b.list.first().id)
        assertEquals(4, b.list.size, "3 del plan y el de seguridad: 64 − 60 avisos ajenos")
        assertTrue(b.status.cut > 0)
        val wd = b.list.single { it.id == Watchdog.ID }
        assertTrue(wd.body.contains("unos pocos avisos"))
        val firstCut = ReminderPlan.plan(d, now, 100).filter { it.repeat == null }[2].at
        assertEquals(firstCut, wd.at)
    }

    @Test fun losIdentificadoresSonPropiosDeAllThis() {
        val d = AppData(remindersOn = true, dailyOn = true, tasks = listOf(TaskItem("a", "Llamar", "2026-12-08", createdAt = 0, nagMinutes = 15)),
            records = listOf(med("m1", "8"), routine("r1", "Todos los días", "18:00")),
            timers = listOf(TimerItem("t", "Pasta", 600, endsAt = Time.millis(now) + 600_000)))
        val list = ReminderTick.build(d, now, 0, false).list
        assertTrue(list.isNotEmpty())
        assertTrue(list.all { it.id.startsWith(ReminderPlan.PREFIX) && NotifyCheck.managed(it.id) }, list.map { it.id }.toString())
        assertFalse(NotifyCheck.managed(NotifyCheck.TEST_ID), "el aviso de prueba no se borra al reprogramar")
        assertFalse(NotifyCheck.managed("com.otra.app.aviso"))
    }

    // ───────────── «Dejar de insistir» ─────────────

    @Test fun dejarDeInsistirDesdeElAviso() {
        val d = AppData(remindersOn = true, tasks = listOf(TaskItem("abc", "Llamar", "2026-12-07", createdAt = 0, time = "11:00", nagMinutes = 15, nagMax = 3)))
        assertEquals(NotificationActions.taskNagCategory, ReminderPlan.plan(d, now).first { it.id == "allthis.task.abc.n3" }.category)
        val after = NotificationActions.apply(d, "allthis.task.abc.n2", NotificationActions.stopNag, now, 0)!!
        assertTrue(after.tasks.single().nagPaused)
        assertFalse(after.tasks.single().done, "no se completa ni se borra")
        // Ya no insiste y vuelve a la categoría de tres botones.
        val plan = ReminderPlan.plan(after, now)
        assertEquals(listOf("allthis.task.abc"), plan.filter { it.id.startsWith("allthis.task.") }.map { it.id })
        assertEquals(NotificationActions.taskCategory, plan.single { it.id == "allthis.task.abc" }.category)
        // Pulsado dos veces: nada que cambiar.
        assertNull(NotificationActions.apply(after, "allthis.task.abc", NotificationActions.stopNag, now, 0))
        // Con la app: guarda, quita las insistencias ya entregadas y reprograma por la misma función (cupo y seguridad).
        val store = Store().apply { update { d } }
        assertTrue(NotificationActions.handle(store, "allthis.task.abc.n1", NotificationActions.stopNag, now, 0))
        assertTrue(store.data.value.tasks.single().nagPaused)
        assertTrue("allthis.task.abc" in Notifier.removed && "allthis.task.abc.n10" in Notifier.removed)
        assertTrue(ReminderTick.status.value.done)
        assertTrue(Notifier.scheduled.none { it.id.startsWith("allthis.task.abc.n") })
        assertEquals(4, NotificationActions.nagButtons(10).size, "cuatro botones, el máximo de iOS")
    }

    @Test fun tarjetaDeInsistenciaEnTareas() {
        val t0 = Format.nowLocal()
        val past = HourMin.plusMinutes(t0, -5)
        val iso = "${past.date}T${HourMin.text(past.time)}"
        val store = Store().apply {
            update {
                it.copy(remindersOn = true, tasks = listOf(
                    TaskItem("n1", "Llamar al banco", "2026-01-01", createdAt = 0, snoozeUntil = iso, nagMinutes = 60, nagMax = 10),
                    TaskItem("n2", "Sin insistir", "2026-01-01", createdAt = 0, snoozeUntil = iso),
                ))
            }
        }
        assertEquals(listOf("n1"), Nagging.active(store.data.value, t0).map { it.id })
        rule.setContent { AllThisIosApp(store, Screen.Tasks) }
        rule.waitForIdle()
        assertEquals("«Llamar al banco» sigue insistiendo", textOf("insistiendo-n1"))
        rule.onNodeWithTag("dejar-insistir-n1").performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.tasks.first { it.id == "n1" }.nagPaused)
        assertTrue(store.data.value.tasks.first { it.id == "n1" }.let { !it.done })
        assertTrue("allthis.task.n1.n1" in Notifier.removed)
        rule.onNodeWithTag("insistiendo").assertDoesNotExist()
        // Sin avisos activados no hay tarjeta.
        assertTrue(Nagging.active(store.data.value.copy(remindersOn = false), t0).isEmpty())
    }

    // ───────────── Recálculo ─────────────

    @Test fun recalculaAlVolverYAlCambiarLaHora() {
        val tasks = (1..5).map { TaskItem("t$it", "Tarea $it", "2099-01-0$it", createdAt = 0, time = "10:00") }
        val store = Store().apply { update { it.copy(remindersOn = true, tasks = tasks) } }
        rule.setContent { AllThisIosApp(store, Screen.Tasks) }
        rule.waitUntil(3000) { Notifier.scheduled.count { it.id.startsWith("allthis.task.") } == 5 }
        assertEquals(1, Notifier.timeChangeListeners)
        // Otras apps (dentro de LiveContainer) ocupan casi todo: al volver a primer plano se recalcula con el cupo nuevo.
        Notifier.others = 61
        Biometrics.foreground!!.invoke()
        rule.waitForIdle()
        assertEquals(1, Notifier.categoryRefreshes, "vuelve a registrar los botones")
        assertEquals(2, Notifier.scheduled.count { it.id.startsWith("allthis.task.") })
        assertEquals(Watchdog.ID, Notifier.scheduled.last().id)
        // Cambio de hora o de zona horaria: se reprograma aunque el plan sea el mismo.
        val before = Notifier.schedules
        Notifier.fireTimeChange()
        rule.waitForIdle()
        assertEquals(before + 1, Notifier.schedules)
        assertTrue(TechLog.lines().any { it.contains("avisos · cambio-hora") })
    }

    @Test fun enlaceReprogramarAbreTareas() {
        assertEquals(Incoming.Open("agenda.reminders"), IncomingLinks.parse("allthis://reprogramar"))
        assertTrue(InstallModes.shortcutLink("allthis://reprogramar", lc380, "").startsWith("livecontainer://livecontainer-launch?bundle-name=AllThis.app"))
        assertEquals("allthis://reprogramar", InstallModes.shortcutLink("allthis://reprogramar", direct, ""))
    }

    // ───────────── «Fix Local Notification»: aviso de prueba ─────────────

    @Test fun avisoDePruebaYMensajesSegunElModo() {
        val ok = NotifyCheck.message(NotifyProbe(true, null, true, 3, 2), direct)
        assertTrue(ok.first && ok.second.contains("llegará en 10 s") && ok.second.contains("de otras apps: 2"))
        val lcFail = NotifyCheck.message(NotifyProbe(true, "UNErrorDomain 1", false), lc380)
        assertFalse(lcFail.first)
        assertTrue(lcFail.second.contains("Fix Local Notification") && lcFail.second.contains("UNErrorDomain 1"))
        assertTrue(NotifyCheck.message(NotifyProbe(true, null, false), lc380).second.contains("Fix Local Notification"))
        assertFalse(NotifyCheck.message(NotifyProbe(true, null, false), direct).second.contains("Fix Local Notification"))
        assertTrue(NotifyCheck.message(NotifyProbe(false), lc380).second.contains("Notificaciones › LiveContainer"))
        assertTrue(NotifyCheck.permissionError("UNErrorDomain 1", lc380).contains("Fix Local Notification"))
    }

    @Test fun pantallaDeAjustesComprueba() {
        HostEnv.current = lc380
        Notifier.testKept = false
        val store = Store().apply { update { it.copy(remindersOn = true, tasks = listOf(TaskItem("a", "Dentista", "2099-01-15", createdAt = 0))) } }
        rule.setContent { AllThisIosApp(store, Screen.Settings) }
        rule.waitForIdle()
        bajarHasta("avisos-probar")
        assertTrue(textOf("avisos-modo").contains("Fix Local Notification"))
        rule.onNodeWithTag("avisos-probar").performClick()
        rule.waitForIdle()
        assertEquals(1, Notifier.tests)
        assertTrue(textOf("avisos-prueba-resultado").contains("activa «Corregir notificaciones locales» («Fix Local Notifications»)"))
        // Con la opción activada, iOS lo guarda.
        Notifier.testKept = true
        rule.onNodeWithTag("avisos-probar").performClick()
        rule.waitForIdle()
        assertTrue(textOf("avisos-prueba-resultado").startsWith("iOS ha guardado el aviso de prueba"))
        bajarHasta("avisos-cupo")
        assertTrue(textOf("avisos-cupo").startsWith("Programados 1 de 63 posibles"), textOf("avisos-cupo"))
        bajarHasta("avisos-copiar-enlace")
        rule.onNodeWithTag("avisos-copiar-enlace").performClick()
        assertTrue(Clipboard.text!!.startsWith("livecontainer://livecontainer-launch?bundle-name=AllThis.app"))
        // Alarmas: LiveContainer 3.8.0 no declara el permiso; no se puede activar y se explica.
        bajarHasta("alarmas-explicacion")
        assertTrue(textOf("alarmas-explicacion").contains("3.8.0"))
        rule.onNode(isToggleable() and hasAnyAncestor(hasTestTag("alarmas-reales"))).assertIsNotEnabled()
    }

    // ───────────── Alarmas de verdad (AlarmKit) ─────────────

    @Test fun queVaComoAlarma() {
        val timer = PlannedReminder("allthis.timer.t", "Temporizador", "Pasta: se acabó el tiempo", LocalDateTime(2026, 12, 7, 10, 10))
        val urgent = PlannedReminder("allthis.event.e.0", "Viaje", "Ahora", LocalDateTime(2026, 12, 8, 9, 0), urgent = true)
        val far = urgent.copy(id = "allthis.event.f.0", at = LocalDateTime(2027, 2, 1, 9, 0))
        val normal = PlannedReminder("allthis.task.a", "Tarea", "Llamar", LocalDateTime(2026, 12, 7, 12, 0))
        val rep = urgent.copy(id = "allthis.rec.x.dose.cada.0800", repeat = RepeatRule(8, 0))
        val marked = AlarmPlan.mark(listOf(timer, urgent, far, normal, rep), now, true)
        assertEquals(listOf("allthis.timer.t", "allthis.event.e.0"), marked.filter { it.alarm }.map { it.id }, "fecha fija, en 30 días")
        assertTrue(AlarmPlan.mark(listOf(timer, urgent), now, false).none { it.alarm })
        val many = (1..25).map { PlannedReminder("allthis.timer.$it", "T", "x", HourMin.plusMinutes(now, it)) }
        assertEquals(20, AlarmPlan.mark(many, now, true).count { it.alarm })
    }

    @Test fun alarmasSegunElModo() {
        fun st(h: HostInfo, auth: AlarmAuth = AlarmAuth.NOT_DETERMINED, available: Boolean = true) = AlarmSupport.status(h, available, auth)
        assertFalse(st(lc380).usable)
        assertTrue(st(lc380).text.contains("3.8.0"))
        val nightly = lc380.copy(declared = lc380.declared + InstallModes.ALARMS_KEY, hostVersion = "3.8.7")
        assertTrue(st(nightly).usable)
        assertTrue(st(nightly).text.contains("a nombre de LiveContainer"))
        assertTrue(st(direct).usable)
        assertFalse(st(direct.copy(iosVersion = "18.6")).usable)
        assertFalse(st(direct, available = false).usable)
        assertTrue(st(direct, AlarmAuth.DENIED).text.contains("Ajustes del iPhone › AllThis"))
        // Instalada directamente, ajuste encendido y permiso dado: el temporizador va como alarma y el aviso, sin sonido.
        HostEnv.current = direct
        SystemAlarms.auth = AlarmAuth.AUTHORIZED
        val d = AppData(realAlarmsOn = true, timers = listOf(TimerItem("t", "Pasta", 600, endsAt = Store.now() + 600_000)))
        ReminderTick.run(d, Format.nowLocal(), null)
        assertEquals(listOf("allthis.timer.t"), SystemAlarms.current.map { it.key })
        assertTrue(Notifier.scheduled.single { it.id == "allthis.timer.t" }.alarm)
        assertEquals(1, ReminderTick.status.value.alarms)
        // Si AlarmKit no la confirma, el aviso sigue con sonido.
        SystemAlarms.refuse = setOf("allthis.timer.t")
        ReminderTick.run(d, Format.nowLocal(), null)
        assertFalse(Notifier.scheduled.single { it.id == "allthis.timer.t" }.alarm)
        // Al apagar el ajuste se sincroniza con la lista vacía (se cancelan) y nada va como alarma.
        SystemAlarms.refuse = emptySet()
        val syncs = SystemAlarms.syncs
        ReminderTick.run(d.copy(realAlarmsOn = false), Format.nowLocal(), null)
        assertEquals(syncs + 1, SystemAlarms.syncs)
        assertTrue(SystemAlarms.current.isEmpty())
        assertTrue(Notifier.scheduled.none { it.alarm })
        // Dentro de LiveContainer 3.8.0, aunque estuviera encendido (copia restaurada), no hay alarmas.
        HostEnv.current = lc380
        ReminderTick.run(d, Format.nowLocal(), null)
        assertTrue(SystemAlarms.current.isEmpty())
    }

    @Test fun activarAlarmasEnAjustes() {
        HostEnv.current = direct
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Settings) }
        rule.waitForIdle()
        bajarHasta("alarmas-reales")
        rule.onNode(isToggleable() and hasAnyAncestor(hasTestTag("alarmas-reales"))).performClick()
        rule.waitForIdle()
        assertEquals(1, SystemAlarms.asked)
        assertTrue(store.data.value.realAlarmsOn)
        // Denegado: se queda apagado y lo dice.
        store.update { it.copy(realAlarmsOn = false) }
        SystemAlarms.auth = AlarmAuth.NOT_DETERMINED; SystemAlarms.answer = "No diste permiso para las alarmas."
        rule.waitForIdle()
        bajarHasta("alarmas-reales")
        rule.onNode(isToggleable() and hasAnyAncestor(hasTestTag("alarmas-reales"))).performClick()
        rule.waitForIdle()
        assertFalse(store.data.value.realAlarmsOn)
        assertEquals("No diste permiso para las alarmas.", textOf("alarmas-mensaje"))
    }

    // ───────────── Mantenimiento por km (hueco 15) ─────────────

    @Test fun avisoDeMantenimientoPorKm() {
        val v = Rec("v1", "vehicle", "Clio", number = 14_400.0)
        val m = Maintenance("m1", "v1", "Aceite", lastKm = 0.0, everyKm = 15_000.0)
        val d0 = AppData(remindersOn = true, records = listOf(v), maintenance = listOf(m))
        assertNull(KmDue.mark(d0, 1_000), "a 600 km todavía no")
        val near = d0.copy(records = listOf(v.copy(number = 14_550.0)))
        val t = Time.millis(now)
        val d1 = KmDue.mark(near, t)!!
        assertEquals(15_000.0, d1.maintenance.single().kmAlertFor)
        assertNull(KmDue.mark(d1, t + 1000), "una sola vez con el mismo «próximo»")
        val r = ReminderPlan.plan(d1, now).single { it.id == "allthis.garage.km.m1" }
        assertEquals(HourMin.plusMinutes(now, 1), r.at)
        assertTrue(r.body.contains("Aceite de Clio") && r.body.contains("15.000 km"))
        assertTrue(KmDue.line(d1.maintenance.single())!!.contains("menos de 500 km"))
        // Pasado el minuto no se repite.
        assertTrue(ReminderPlan.plan(d1, HourMin.plusMinutes(now, 5)).none { it.id == "allthis.garage.km.m1" })
        // Hecho el mantenimiento a los 14.600: el «próximo» pasa a 29.600 y se vuelve a vigilar.
        val done = d1.copy(maintenance = listOf(d1.maintenance.single().copy(lastKm = 14_600.0)))
        assertNull(KmDue.line(done.maintenance.single()))
        assertNull(KmDue.mark(done, t))
        // Los km de un repostaje también cuentan.
        val refuel = Rec("f1", "refuel", "Repsol", date = "2026-12-07", target = 29_200.0, number = 40.0, extra = mapOf("vehicle" to "v1"))
        assertNotNull(KmDue.mark(done.copy(records = done.records + refuel), t))
        // En la app: al cambiar los datos del garaje.
        val store = Store().apply { update { near } }
        store.checkKmDue(t)
        assertEquals(15_000.0, store.data.value.maintenance.single().kmAlertFor)
    }

    // ───────────── Copia ─────────────

    @Test fun losCamposNuevosVanEnLaCopia() {
        val store = Store("a.json").apply {
            update { it.copy(realAlarmsOn = true, maintenance = listOf(Maintenance("m1", "v1", "Aceite", kmAlertFor = 15_000.0, kmAlertAt = 5))) }
        }
        val fresh = Store("b.json")
        fresh.importJson(store.exportJson())
        assertTrue(fresh.data.value.realAlarmsOn)
        assertEquals(15_000.0, fresh.data.value.maintenance.single().kmAlertFor)
        assertEquals(5, fresh.data.value.maintenance.single().kmAlertAt)
        // Un archivo antiguo sin estos campos se sigue leyendo (de verdad, con importJson: revisión del 10-dic).
        val old = Store("c.json")
        old.importJson("""{"maintenance":[{"id":"m2","vehicleId":"v1","type":"Aceite","everyKm":15000.0}]}""")
        assertFalse(old.data.value.realAlarmsOn)
        assertNull(old.data.value.maintenance.single().kmAlertFor)
        assertEquals(0, old.data.value.maintenance.single().kmAlertAt)
    }
}
