package com.allthis.ios

import com.allthis.ios.data.AppData
import com.allthis.ios.data.DeliveryEntry
import com.allthis.ios.data.DeliveryJournal
import com.allthis.ios.data.DeliveryLog
import com.allthis.ios.data.LocalFiles
import com.allthis.ios.data.ShownNotice
import com.allthis.ios.data.Notifier
import com.allthis.ios.data.NotifyCheck
import com.allthis.ios.data.NotifyEnvironment
import com.allthis.ios.data.ReminderSync
import com.allthis.ios.data.ReminderTick
import com.allthis.ios.data.Store
import com.allthis.ios.data.TaskItem
import com.allthis.ios.data.tickReminders
import kotlinx.datetime.LocalDateTime
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Fase 5: los avisos no se pierden si los datos no se pueden leer, y programado no se confunde con entregado. */
class EntregaAvisosTest {
    /** Visto en el iPhone (16-dic): tras llegar un aviso, una línea decía 4 y la otra seguía en 5. */
    @Test fun todaLaTarjetaDiceElMismoNumeroDeProgramados() {
        val t = com.allthis.ios.data.TickStatus(slots = 63, planned = 4, repeating = 1, done = true, times = listOf(1_000L, 2_000L, null, 9_000L))
        fun dos(now: Long) = DeliveryLog.summary(com.allthis.ios.data.DeliveryJournal(), now, t.pending(now)).substringBefore(".") to com.allthis.ios.data.ReminderTick.quotaText(t, now).substringBefore(" de")
        assertEquals("Programados: 4" to "Programados 4", dos(0))
        assertEquals("Programados: 3" to "Programados 3", dos(1_000))
        assertEquals("Programados: 1" to "Programados 1", dos(10_000))
        assertEquals(listOf(1_000L, 2_000L, 9_000L, null), listOf(t.nextChange(0), t.nextChange(1_000), t.nextChange(2_000), t.nextChange(9_000)))
    }

    private val now = LocalDateTime(2026, 12, 15, 10, 0)

    private fun limpiar(): Unit { Notifier.resetReliable(); Notifier.permissionState = true; Notifier.schedule(emptyList()); DeliveryLog.reset(); ReminderTick.reset() }

    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-entrega").toFile().path)
        limpiar()
    }

    @After fun despues() = limpiar()

    private fun conTarea() = Store().apply { update { it.copy(remindersOn = true, tasks = listOf(TaskItem("t", "Dentista", "2026-12-16", createdAt = 0, time = "10:00"))) } }

    @Test fun conLosDatosIlegiblesNoSeQuitanLosAvisos() {
        assertTrue(conTarea().tickReminders(now, ReminderSync()))
        val antes = Notifier.scheduled
        assertTrue(antes.any { it.id == "allthis.task.t" })
        // iOS arranca la app con el iPhone bloqueado: el archivo está, pero no se puede leer.
        LocalFiles.failReads = true
        try {
            val bloqueado = Store()
            assertFalse(bloqueado.readable)
            assertEquals(AppData().tasks, bloqueado.data.value.tasks)
            assertFalse(bloqueado.tickReminders(now, ReminderSync(), force = true))
            assertEquals(antes, Notifier.scheduled)
            LocalFiles.failReads = false
            // Al desbloquear se recupera y se vuelve a programar lo mismo.
            assertTrue(bloqueado.retryIfUnreadable())
            assertTrue(bloqueado.tickReminders(now, ReminderSync()))
            assertEquals(antes.map { it.id }, Notifier.scheduled.map { it.id })
        } finally { LocalFiles.failReads = false }
    }

    @Test fun moverYBorrarUnaTareaCambiaSuAviso() {
        val s = conTarea(); val sync = ReminderSync()
        s.tickReminders(now, sync)
        s.update { d -> d.copy(tasks = d.tasks.map { it.copy(time = "18:30") }) }
        s.tickReminders(now, sync)
        assertEquals(LocalDateTime(2026, 12, 16, 18, 30), Notifier.scheduled.single { it.id == "allthis.task.t" }.at)
        s.update { it.copy(tasks = emptyList()) }
        s.tickReminders(now, sync)
        assertTrue(Notifier.scheduled.none { it.id == "allthis.task.t" })
    }

    @Test fun programadoNoEsEntregado() {
        val j = DeliveryLog.planned(DeliveryJournal(), listOf(DeliveryEntry("allthis.a", 1_000), DeliveryEntry("allthis.b", 2_000)), 0)
        assertEquals(2, DeliveryLog.counts(j, 0).scheduled)
        // Ha pasado la hora y solo consta uno.
        val k = DeliveryLog.confirmed(j, mapOf("allthis.a" to ShownNotice(1_000, true)), 10_000)
        val c = DeliveryLog.counts(k, 10_000)
        assertEquals(listOf(0, 1, 1), listOf(c.scheduled, c.confirmed, c.unknown))
        // Un aviso futuro no se da por entregado aunque uno antiguo con el mismo identificador siga en pantalla.
        val f = DeliveryLog.planned(DeliveryJournal(), listOf(DeliveryEntry("allthis.a", 90_000)), 0)
        assertEquals(f, DeliveryLog.confirmed(f, mapOf("allthis.a" to ShownNotice(1_000, true)), 10_000))
        // Reprogramar sustituye lo futuro y conserva lo pasado.
        val r = DeliveryLog.planned(k, listOf(DeliveryEntry("allthis.c", 50_000)), 10_000)
        assertEquals(setOf("allthis.a", "allthis.b", "allthis.c"), r.entries.map { it.id }.toSet())
    }

    /** Revisión de Codex (15-dic), 1: una entrega antigua no vale para una programación nueva con el mismo identificador. */
    @Test fun unaEntregaAntiguaNoConfirmaLaNueva() {
        val viejo = DeliveryEntry("allthis.task.t", 1_000_000); val nuevo = DeliveryEntry("allthis.task.t", 9_000_000)
        // La nueva ya ha pasado de hora; en pantalla sigue el aviso de la primera.
        val j = DeliveryLog.confirmed(DeliveryJournal(listOf(viejo, nuevo)), mapOf("allthis.task.t" to ShownNotice(1_000_000, true)), 9_500_000)
        assertEquals(listOf(9_500_000L, 0L), j.entries.map { it.confirmedAt })
        // Sin la ocurrencia que toca apuntada, no se le atribuye a otra.
        val solo = DeliveryJournal(listOf(nuevo))
        assertEquals(solo, DeliveryLog.confirmed(solo, mapOf("allthis.task.t" to ShownNotice(1_000_000, true)), 9_500_000))
        assertEquals(9_500_000L, DeliveryLog.confirmed(solo, mapOf("allthis.task.t" to ShownNotice(9_000_000, true)), 9_500_000).entries.single().confirmedAt)
    }

    /** Segunda revisión: adelantar un aviso 60 s es otra programación, aunque caiga dentro del margen de llegada. */
    @Test fun unaReprogramacionCercanaNoSeConfunde() {
        val nuevo = DeliveryJournal(listOf(DeliveryEntry("allthis.task.t", 1_000_000)))
        assertEquals(nuevo, DeliveryLog.confirmed(nuevo, mapOf("allthis.task.t" to ShownNotice(1_060_000, true)), 1_070_000))
        assertEquals(nuevo, DeliveryLog.confirmed(nuevo, mapOf("allthis.task.t" to ShownNotice(940_000, true)), 1_070_000))
        assertEquals(1_070_000L, DeliveryLog.confirmed(nuevo, mapOf("allthis.task.t" to ShownNotice(1_000_000, true)), 1_070_000).entries.single().confirmedAt)
        // Sin hora programada y con dos ocurrencias posibles, no se elige ninguna.
        val dos = DeliveryJournal(nuevo.entries + DeliveryEntry("allthis.task.t", 1_060_000))
        assertEquals(dos, DeliveryLog.confirmed(dos, mapOf("allthis.task.t" to ShownNotice(1_061_000, false)), 1_070_000))
    }

    /** 2: reprogramar los avisos no se lleva la prueba que aún no ha llegado. */
    @Test fun reprogramarConservaLaPruebaPendiente() {
        DeliveryLog.onTest(10, now = 1_000)
        DeliveryLog.onPlanned(emptyList(), now = 2_000)
        assertEquals(NotifyCheck.TEST_ID, DeliveryLog.log.value.entries.single().id)
        DeliveryLog.onDelivered(mapOf(NotifyCheck.TEST_ID to ShownNotice(11_100, false)), now = 12_000)
        assertTrue("comprobada" in DeliveryLog.testText(DeliveryLog.log.value, 12_000)!!.second)
    }

    /** 3: un registro ilegible se aparta entero antes de empezar otro; si no se puede apartar, no se escribe encima. */
    @Test fun elRegistroIlegibleSeConserva() {
        LocalFiles.write(DeliveryLog.fileName, "{roto"); DeliveryLog.reset()
        DeliveryLog.onTest(10, now = 1_000)
        val copia = LocalFiles.names(DeliveryLog.fileName + ".ilegible-").single()
        assertEquals("{roto", LocalFiles.read(copia))
        DeliveryLog.reset()
        assertEquals(1, DeliveryLog.log.value.entries.size)
    }

    @Test fun laPruebaDiceSiLlego() {
        assertNull(DeliveryLog.testText(DeliveryLog.log.value, 0))
        DeliveryLog.onTest(10, now = 1_000)
        assertTrue("programado" in DeliveryLog.testText(DeliveryLog.log.value, 2_000)!!.second)
        assertFalse(DeliveryLog.testText(DeliveryLog.log.value, 60_000)!!.first)
        DeliveryLog.onDelivered(mapOf(NotifyCheck.TEST_ID to ShownNotice(11_200, false)), now = 61_000)
        assertTrue("comprobada" in DeliveryLog.testText(DeliveryLog.log.value, 62_000)!!.second)
        // Se conserva al volver a abrir la app.
        DeliveryLog.reset()
        assertEquals(61_000, DeliveryLog.log.value.entries.single().confirmedAt)
    }

    @Test fun avisaDeLoQueSilencia() {
        assertEquals(emptyList(), DeliveryLog.warnings(NotifyEnvironment(true, true, true, true, true, false, false)))
        assertEquals(1, DeliveryLog.warnings(NotifyEnvironment(permission = false, sound = false)).size)
        assertEquals(3, DeliveryLog.warnings(NotifyEnvironment(permission = true, sound = false, summary = true, lowPower = true)).size)
    }
}
