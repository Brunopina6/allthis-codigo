package com.allthis.ios

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.onFirst
import com.allthis.ios.data.AppData
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.CountdownEvent
import com.allthis.ios.data.Notifier
import com.allthis.ios.data.ReminderPlan
import com.allthis.ios.data.Store
import com.allthis.ios.data.TaskItem
import kotlinx.datetime.LocalDateTime
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RemindersBackupTest {
    @get:Rule val rule = createComposeRule()

    @Before fun carpetaVacia() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-avisos").toFile().path)
        Notifier.granted = true; Notifier.permissionState = true; Notifier.resetReliable()
        Notifier.scheduled = emptyList()
        BackupFiles.lastShared = null
        BackupFiles.toPick = null
    }

    @org.junit.After fun permisoComoEstaba() { Notifier.granted = true; Notifier.permissionState = true; Notifier.resetReliable() }

    private val now = LocalDateTime(2026, 12, 7, 20, 0)

    @Test fun planSoloConAvisosActivados() {
        val d = AppData(tasks = listOf(TaskItem("t1", "Pagar luz", "2026-12-09", createdAt = 0)))
        assertTrue(ReminderPlan.plan(d, now).isEmpty())
        val p = ReminderPlan.plan(d.copy(remindersOn = true, reminderHour = 8), now)
        assertEquals(listOf(LocalDateTime(2026, 12, 9, 8, 0)), p.map { it.at })
        assertEquals("Pagar luz", p.single().body)
    }

    @Test fun planIgnoraHechasPasadasYOrdena() {
        val d = AppData(
            remindersOn = true,
            tasks = listOf(
                TaskItem("a", "Hecha", "2026-12-10", done = true, createdAt = 0),
                TaskItem("b", "Pasada", "2026-12-01", createdAt = 0),
                TaskItem("c", "Hoy ya tarde", "2026-12-07", createdAt = 0), // 9:00 ya pasó a las 20:00
                TaskItem("d", "Sin fecha", null, createdAt = 0),
            ),
            events = listOf(CountdownEvent("e", "Cumple", "2026-12-01", "2026-12-08")),
        )
        val p = ReminderPlan.plan(d, now)
        // Del evento de mañana solo queda el aviso «Es hoy» (el de «Es mañana» sería hoy a las 9, ya pasado).
        assertEquals(listOf("allthis.event.e.0"), p.map { it.id })
        assertEquals("Es hoy", p.single().body)
    }

    @Test fun planNoPasaDelLimiteDeIos() {
        val tasks = (1..200).map { TaskItem("t$it", "T$it", "2027-01-${(it % 28 + 1).toString().padStart(2, '0')}", createdAt = 0) }
        assertEquals(ReminderPlan.MAX, ReminderPlan.plan(AppData(remindersOn = true, tasks = tasks), now).size)
    }

    @Test fun importarAnadeSinBorrarNiDuplicar() {
        val a = Store().apply { saveNote(null, "Mía", "x"); addTask("Tarea mía", null) }
        val copia = a.exportJson()
        a.saveNote(null, "Nueva tras la copia", "")
        assertEquals("La copia no tenía nada nuevo: ya estaba todo.", a.importJson(copia))
        assertEquals(2, a.data.value.notes.size)

        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-otro").toFile().path)
        val b = Store().apply { saveNote(null, "De otro iPhone", "") }
        assertTrue(b.importJson(copia).startsWith("Importado: 2 elementos"))
        assertEquals(setOf("De otro iPhone", "Mía"), b.data.value.notes.map { it.title }.toSet())
        assertEquals("Tarea mía", Store().data.value.tasks.single().title) // guardado en disco
    }

    @Test fun importarArchivoMaloNoCambiaNada() {
        val s = Store().apply { saveNote(null, "Intacta", "") }
        assertTrue(s.importJson("no es json").contains("No se ha cambiado nada"))
        assertEquals("Intacta", s.data.value.notes.single().title)
    }

    @Test fun ajustesActivanAvisosYExportan() {
        // iOS aún no ha preguntado: con el permiso ya dado, los avisos se encienden solos y tocar el interruptor los apagaría.
        Notifier.permissionState = null
        val store = Store().apply { addTask("Dentista", "2099-01-15") }
        rule.setContent { AllThisIosApp(store, Screen.Settings) }
        rule.waitForIdle()
        assertTrue(!store.data.value.remindersOn)
        rule.onNodeWithTag("avisos").performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.remindersOn)
        assertEquals("Dentista", Notifier.scheduled.single().body)
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("18:00"))
        rule.onNodeWithText("18:00").performClick()
        rule.waitForIdle()
        assertEquals(18, Notifier.scheduled.single().at.hour)
        // Desde la revisión de copias (8-dic) «Exportar copia» va cifrada; la copia en JSON sin cifrar pide confirmarlo.
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("exportar-json"))
        rule.onNodeWithTag("exportar-json").performClick()
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("exportar-json-si"))
        rule.onNodeWithTag("exportar-json-si").performClick()
        assertTrue(BackupFiles.lastShared!!.second.contains("Dentista"))
    }

    @Test fun permisoDenegadoAvisaYNoActiva() {
        Notifier.granted = false; Notifier.permissionState = null
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Settings) }
        rule.onNodeWithTag("avisos").performClick()
        rule.waitForIdle()
        assertTrue(!store.data.value.remindersOn)
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("mensaje-ajustes"))
        rule.onNodeWithTag("mensaje-ajustes").assertExists()
    }

    @Test fun importarDesdeAjustes() {
        // Desde la revisión de copias (8-dic) se elige cualquier archivo (.allthis o JSON) y se confirma tras ver qué trae.
        BackupFiles.bytesToPick = """{"notes":[{"id":"n1","title":"Importada","body":"","createdAt":1,"updatedAt":1}]}""".encodeToByteArray()
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Settings) }
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("importar"))
        rule.onNodeWithTag("importar").performClick()
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("importar-confirmar"))
        rule.onNodeWithTag("importar-confirmar").performClick()
        rule.waitForIdle()
        BackupFiles.bytesToPick = null
        assertEquals("Importada", store.data.value.notes.single().title)
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("mensaje-ajustes"))
        rule.onNodeWithText("Importado: 1 elemento nuevo. No se ha borrado nada.").assertExists()
    }
}
