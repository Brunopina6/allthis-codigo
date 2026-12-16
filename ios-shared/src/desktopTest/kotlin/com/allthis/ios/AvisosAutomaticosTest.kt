package com.allthis.ios

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.allthis.ios.data.Alerts
import com.allthis.ios.data.AppData
import com.allthis.ios.data.BackupMerge
import com.allthis.ios.data.CountdownEvent
import com.allthis.ios.data.CountdownNotice
import com.allthis.ios.data.DeliveryEntry
import com.allthis.ios.data.DeliveryJournal
import com.allthis.ios.data.DeliveryLog
import com.allthis.ios.data.Format
import com.allthis.ios.data.HostEnv
import com.allthis.ios.data.HourMin
import com.allthis.ios.data.Notifier
import com.allthis.ios.data.ReminderPlan
import com.allthis.ios.data.ReminderTick
import com.allthis.ios.data.Store
import com.allthis.ios.data.TaskItem
import com.allthis.ios.data.askNotify
import com.allthis.ios.data.usedReminders
import kotlinx.datetime.LocalDateTime
import org.junit.After
import org.junit.Before
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Avisos automáticos (16-dic): con el permiso de iOS dado se encienden solos, y una cuenta atrás nueva avisa al vencer. */
class AvisosAutomaticosTest {
    @get:Rule val rule = createComposeRule()

    private fun reset() {
        HostEnv.reset(); Notifier.granted = true; Notifier.permissionState = true; Notifier.resetReliable(); Notifier.scheduled = emptyList()
        DeliveryLog.reset(); ReminderTick.reset()
    }

    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-avisos-auto").toFile().path)
        reset()
    }

    @After fun despues() = reset()

    private fun hay(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun texto(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString(" ") { it.text }
    private val now = LocalDateTime(2026, 12, 16, 10, 0, 20)
    /** Una cuenta atrás a dos minutos de ahora (con la hora de verdad: la pantalla usa el reloj). */
    private fun pronto(id: String = "e") = HourMin.plusMinutes(Format.nowLocal(), 2).let { CountdownEvent(id, "Horno", Format.today().toString(), it.date.toString(), HourMin.text(it.time)) }

    @Test fun conPermisoDadoSeEnciendenYProgramanLoPendiente() {
        // Instalación que ya existía: permiso concedido, avisos nunca activados y una cuenta atrás esperando.
        val store = Store().apply { update { it.copy(permGuide = 1, events = listOf(pronto())) } }
        rule.setContent { AllThisIosApp(store) }; rule.waitForIdle()
        assertTrue(Store().data.value.remindersOn)
        assertTrue(Notifier.scheduled.any { it.id == "allthis.event.e.0" })
    }

    @Test fun apagadosAPropositoSiguenApagados() {
        val store = Store().apply { setReminders(false); update { it.copy(events = listOf(pronto())) } }
        rule.setContent { AllThisIosApp(store) }; rule.waitForIdle()
        assertFalse(store.data.value.remindersOn)
        assertTrue(Notifier.scheduled.none { it.id.startsWith("allthis.event.") })
    }

    @Test fun sinPermisoNoSeEnciende() {
        for (p in listOf(false, null)) { Notifier.permissionState = p; val s = Store(); s.checkNotifyPermission(); assertFalse(s.data.value.remindersOn) }
    }

    @Test fun lasVersionesAnterioresNoApuntabanSiSeApagoAProposito() {
        val log = { id: String -> DeliveryJournal(listOf(DeliveryEntry(id, 1))) }
        assertFalse(usedReminders(AppData(), DeliveryJournal()))
        // Estos salen también con el interruptor general apagado: no demuestran nada.
        for (id in listOf("timer.a", "daily.2026-12-15", "daily.pm.2026-12-15", "place.a.in", "week.2026-12-13", "light.2026-12-15", "prueba", "watchdog", "parking.a")) assertFalse(usedReminders(AppData(), log("allthis.$id")), id)
        for (id in listOf("task.a", "event.a.0", "cal.a.0", "rec.a", "backup")) assertTrue(usedReminders(AppData(), log("allthis.$id")), id)
        assertTrue(usedReminders(AppData(reminderHour = 8), DeliveryJournal()))
        // Los tuvo encendidos y los apagó: se respeta, y queda apuntado aunque el registro se vacíe después.
        val store = Store().apply { update { it.copy(reminderHour = 8) } }
        store.checkNotifyPermission()
        assertFalse(store.data.value.remindersOn)
        assertTrue("avisos" in store.data.value.featuresOff)
    }

    @Test fun cualquierModuloQuePideElPermisoLosEnciende() {
        Notifier.permissionState = null; Notifier.silent = true
        val store = Store()
        rule.setContent { AllThisIosApp(store) }; rule.waitForIdle()
        // Se pone un temporizador mientras iOS pregunta: lo rechaza, y al aceptar tiene que programarse otra vez.
        rule.runOnUiThread { store.askNotify(); store.addTimer("Pasta", 60) }; rule.waitForIdle()
        val antes = Notifier.schedules
        Notifier.permissionState = true
        rule.runOnUiThread { Notifier.reply() }; rule.waitForIdle()
        assertTrue(store.data.value.remindersOn)
        assertTrue(Notifier.schedules > antes)
        assertTrue(Notifier.scheduled.any { it.id.startsWith("allthis.timer.") })
    }

    @Test fun noCambiaLasPreferenciasDeCadaCosa() {
        val t = TaskItem("t", "Sin aviso", "2026-12-20", createdAt = 0, remind = false)
        val store = Store().apply { update { it.copy(tasks = listOf(t), events = listOf(pronto().copy(alertsOn = false))) } }
        val antes = store.data.value
        store.checkNotifyPermission()
        assertEquals(antes.copy(remindersOn = true), store.data.value)
    }

    @Test fun unaCopiaNoEnciendeLoQueSeApagoAqui() {
        val copia = AppData(remindersOn = true, appleCalendarOn = true)
        assertTrue(BackupMerge.fill(AppData(), copia).data.remindersOn)
        val r = BackupMerge.fill(AppData(featuresOff = listOf("avisos")), copia).data
        assertFalse(r.remindersOn); assertTrue(r.appleCalendarOn)
    }

    // ───────────── Cuenta atrás de un minuto ─────────────

    @Test fun laCuentaAtrasNuevaAvisaAlVencer() {
        assertTrue("0" in Alerts.legacy)
        val e = CountdownEvent("e", "Horno", "2026-12-16", "2026-12-16", "10:01")
        val r = assertNotNull(ReminderPlan.plan(AppData(remindersOn = true, events = listOf(e)), now).singleOrNull { it.id == "allthis.event.e.0" })
        assertEquals(LocalDateTime(2026, 12, 16, 10, 1), r.at)
        assertTrue(CountdownNotice.preview(AppData(), e, now).first)
        // El minuto pasó mientras se escribía: se dice.
        val tarde = CountdownNotice.preview(AppData(), e, LocalDateTime(2026, 12, 16, 10, 1, 5))
        assertFalse(tarde.first); assertTrue("ya ha pasado" in tarde.second)
    }

    @Test fun diceSiIosTieneElAviso() {
        val e = CountdownEvent("e", "Horno", "2026-12-16", "2026-12-16", "10:01")
        val d = AppData(remindersOn = true, events = listOf(e))
        assertTrue(CountdownNotice.status(d, e, now, true, setOf("allthis.event.e.0")).first)
        assertTrue("no tiene guardado" in CountdownNotice.status(d, e, now, true, emptySet()).second)
        assertTrue("no ha contestado" in CountdownNotice.status(d, e, now, true, null).second)
        assertTrue("falta el permiso" in CountdownNotice.status(d, e, now, null, emptySet()).second)
        assertTrue("apagados" in CountdownNotice.status(d.copy(remindersOn = false), e, now, true, emptySet()).second)
        assertNull(CountdownNotice.next(d.copy(events = listOf(e.copy(alertsOn = false))), e, now))
    }

    @Test fun laFichaDetectaElAvisoPerdidoYLoProgramaOtraVez() {
        val e = pronto()
        val store = Store().apply { update { it.copy(remindersOn = true, events = listOf(e)) } }
        Notifier.lost = true
        rule.setContent { AllThisIosApp(store, Screen.CountdownEdit(e.id)) }; rule.waitForIdle()
        assertTrue("no tiene guardado" in texto("cuenta-aviso-estado"))
        Notifier.lost = false
        rule.onNodeWithTag("cuenta-aviso-programar").performScrollTo().performClick(); rule.waitForIdle()
        assertTrue("iOS tiene guardado" in texto("cuenta-aviso-estado"))
        assertFalse(hay("cuenta-aviso-programar"))
    }

    @Test fun laPruebaDeUnMinuto() {
        val store = Store()
        rule.setContent { com.allthis.ios.ui.AvisosFiablesCard(store.data.value, store) }; rule.waitForIdle()
        rule.onNode(hasTestTag("avisos-probar-minuto")).performClick(); rule.waitForIdle()
        assertEquals(60, Notifier.lastTest)
        assertTrue("un minuto" in texto("avisos-prueba-resultado"))
        assertTrue(DeliveryLog.log.value.entries.any { it.id == "allthis.prueba" })
    }
}
