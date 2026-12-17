package com.allthis.ios

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.allthis.ios.data.AppData
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.BackupReminder
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.CountdownEvent
import com.allthis.ios.data.Format
import com.allthis.ios.data.HomeLogic
import com.allthis.ios.data.IPhoneBackup
import com.allthis.ios.data.MoveKind
import com.allthis.ios.data.Movement
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.Note
import com.allthis.ios.data.Notifier
import com.allthis.ios.data.PlaceTrigger
import com.allthis.ios.data.PlannedReminder
import com.allthis.ios.data.ReminderSync
import com.allthis.ios.data.Store
import com.allthis.ios.data.Time
import com.allthis.ios.ui.attentionScreen
import com.allthis.ios.ui.kindLabel
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.plus
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Mejoras del 9-dic en Inicio, navegación, Ajustes, avisos, accesibilidad y copias. Cada prueba falla con el código de antes.
 */
class MejorasInicioTest {
    @get:Rule val rule = createComposeRule()

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-mejoras").toFile().path)
        Biometrics.available = "Face ID"; Biometrics.succeed = true
        NodeLock.lockAll()
        Notifier.scheduled = emptyList(); Notifier.schedules = 0; Notifier.permissionState = true
        BackupFiles.bytesToPick = null
    }

    @After fun despues() { Notifier.permissionState = true; NodeLock.lockAll() }

    private fun scrollTo(tag: String) = rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag(tag))

    // ── 1. Saludo: el nombre de pila también con saltos de línea o tabuladores ──

    @Test fun saludoConCualquierEspacio() {
        assertEquals("Buenos días, Ana", HomeLogic.hello("Ana\nMaría", 9))
        assertEquals("Buenas tardes, Luis", HomeLogic.hello("\tLuis\tPérez ", 15))
        assertEquals("Buenas noches", HomeLogic.hello(" \n ", 23))
    }

    // ── 2. «Este mes» del Inicio con las reglas de Finanzas ──

    private fun mov(id: String, cents: Long, income: Boolean, date: String, kind: String = "", status: String = "") =
        Movement(id, cents, income, "Otros", date = date, createdAt = 1, kind = kind, status = status)

    @Test fun esteMesSinTransferenciasNiAnuladosNiDuplicados() {
        val today = LocalDate(2026, 12, 9)
        val ms = listOf(
            mov("g", 1000, false, "2026-12-03"),
            mov("t", 5000, false, "2026-12-04", kind = MoveKind.TRANSFER),
            mov("a", 2000, false, "2026-12-05", status = MoveKind.CANCELLED),
            mov("d", 300, false, "2026-12-05", status = MoveKind.DUPLICATE),
            mov("i", 10000, true, "2026-12-01"),
            mov("r", 500, true, "2026-12-06", kind = MoveKind.REFUND),
            mov("f", 700, false, "2026-12-31"), // Apuntado para fin de mes: cuenta en el mes.
            mov("n", 9999, false, "2026-11-30"), // Otro mes.
        )
        // 10 000 de ingreso − (1000 + 700 − 500 de devolución).
        assertEquals(8800L, HomeLogic.monthBalance(ms, today))
        // Febrero: el último día se calcula bien (también en bisiesto).
        assertEquals(-100L, HomeLogic.monthBalance(listOf(mov("b", 100, false, "2028-02-29")), LocalDate(2028, 2, 10)))
    }

    @Test fun esteMesEnElInicio() {
        val t = Format.today().toString()
        val store = Store().apply {
            update { it.copy(movements = listOf(mov("i", 10000, true, t), mov("g", 1000, false, t), mov("t", 5000, false, t, kind = MoveKind.TRANSFER), mov("a", 2000, false, t, status = MoveKind.CANCELLED))) }
        }
        rule.setContent { AllThisIosApp(store) }
        scrollTo("ir-finanzas")
        // Antes: 10 000 − 1000 − 5000 − 2000 = 20 €. Ahora: 90 €.
        rule.onNodeWithTag("ir-finanzas").assert(hasText("90 €", substring = true))
    }

    // ── 3. Importes redondeados sin «−0 €» ──

    @Test fun importeCortoSinSignoEnCero() {
        assertEquals("0 €", Format.moneyShort(-30))
        assertEquals("0 €", Format.moneyShort(0))
        assertEquals("−1 €", Format.moneyShort(-80))
        assertEquals("−1.754 €", Format.moneyShort(-175_400))
        assertEquals("1.754 €", Format.moneyShort(175_400))
    }

    // ── 4. La campana abre el detalle de la cuenta atrás (como Android) ──

    @Test fun campanaAbreElDetalleDeLaCuentaAtras() {
        assertEquals(Screen.CountdownEdit("e1"), attentionScreen(HomeLogic.Attention("Boda", "Mañana", eventId = "e1")))
        assertEquals(Screen.Tasks, attentionScreen(HomeLogic.Attention("Pagar", "Tarea vencida", isTask = true)))
        val tomorrow = Format.today().plus(1, DateTimeUnit.DAY).toString()
        val store = Store().apply { update { it.copy(events = listOf(CountdownEvent("e1", "Boda de Marta", Format.today().plus(-30, DateTimeUnit.DAY).toString(), tomorrow))) } }
        rule.setContent { AllThisIosApp(store) }
        rule.onNodeWithTag("campana").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("atencion-fila-0").performClick()
        rule.waitForIdle()
        // Antes llevaba a la lista de cuentas atrás; ahora, al editor de esa cuenta atrás con su detalle.
        rule.onNodeWithTag("evento-titulo").assert(hasText("Boda de Marta", substring = true))
    }

    // ── 5. VoiceOver: «Ver todos» dice qué abre y que es un botón; las barras de la semana, el día entero ──

    @Test fun verTodosSeLeeConSuDestino() {
        val store = Store().apply { addTask("Algo", null) }
        rule.setContent { AllThisIosApp(store) }
        scrollTo("inicio-hoy")
        rule.onNodeWithContentDescription("Ver todas las tareas").assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        rule.onNodeWithText("Hoy").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        rule.onNodeWithContentDescription("Ver todas las tareas").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("tarea-titulo").assertExists()
    }

    @Test fun barrasDeLaSemanaConElDiaEntero() {
        val mon = LocalDate(2026, 12, 7)
        assertEquals("Lunes (hoy): 1 de 3 tareas hechas", HomeLogic.dayBarDescription(mon, 1, 3, true))
        assertEquals("Miércoles: sin tareas", HomeLogic.dayBarDescription(LocalDate(2026, 12, 9), 0, 0, false))
        assertEquals("Domingo: 1 tarea, sin hacer", HomeLogic.dayBarDescription(LocalDate(2026, 12, 13), 0, 1, false))
    }

    // ── 6. Avisos: se reprograman cuando cambia cualquier dato que los cambia (la copia hecha) y no cuando no ──

    @Test fun alHacerLaCopiaSeMueveElAvisoDeCopia() {
        val now = Store.now()
        val day = 24L * 3600 * 1000
        val store = Store().apply {
            addTask("Algo que guardar", null)
            update { it.copy(remindersOn = true, backupLastAt = now - 10 * day, backupRemindDays = 7) }
        }
        rule.setContent { AllThisIosApp(store) }
        rule.waitForIdle()
        val before = Notifier.scheduled.firstOrNull { it.id == "allthis.backup" }
        assertNotNull(before)
        // Ya tocaba: se programa para mañana.
        assertEquals(Format.today().plus(1, DateTimeUnit.DAY), before.at.date)
        rule.runOnIdle { store.markBackup(now) }
        rule.waitForIdle()
        // Antes seguía programado para mañana («Toca hacer una copia» justo después de hacerla).
        val after = Notifier.scheduled.first { it.id == "allthis.backup" }
        assertEquals(Time.local(now + 7 * day).date, after.at.date)
        // Escribir una nota no cambia ningún aviso: no se reprograma.
        val n = Notifier.schedules
        rule.runOnIdle { store.saveNote(null, "Idea", "sin aviso") }
        rule.waitForIdle()
        assertEquals(n, Notifier.schedules)
    }

    @Test fun firmaDeAvisosIgnoraLaHoraDeLosDeLugar() {
        val a = LocalDateTime(LocalDate(2026, 12, 9), LocalTime(10, 0))
        val b = LocalDateTime(LocalDate(2026, 12, 9), LocalTime(10, 5))
        val place = PlaceTrigger(40.0, -3.0, 150, true)
        assertEquals(ReminderSync.signature(listOf(PlannedReminder("p", "Casa", "x", a, place))), ReminderSync.signature(listOf(PlannedReminder("p", "Casa", "x", b, place))))
        assertFalse(ReminderSync.signature(listOf(PlannedReminder("t", "Tarea", "x", a))) == ReminderSync.signature(listOf(PlannedReminder("t", "Tarea", "x", b))))
        val sync = ReminderSync()
        val list = listOf(PlannedReminder("t", "Tarea", "x", a))
        assertTrue(sync.apply(list)); assertFalse(sync.apply(list)); assertTrue(sync.apply(list, force = true))
    }

    // ── 7. Ajustes avisa si iOS no deja avisar ──

    @Test fun ajustesAvisanSiIosNoDejaAvisar() {
        Notifier.permissionState = false
        val store = Store().apply { setReminders(true) }
        rule.setContent { AllThisIosApp(store, Screen.Settings) }
        scrollTo("avisos-denegados")
        rule.onNodeWithTag("avisos-denegados").assertExists()
        rule.onNodeWithTag("avisos-abrir-ajustes").assertExists()
        // Con los avisos apagados en AllThis no se dice nada.
        rule.runOnIdle { store.setReminders(false) }
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithTag("avisos-denegados").fetchSemanticsNodes().isEmpty())
    }

    @Test fun sinPermisoNoSeDaPorProgramadoYAlDarloSeReprograma() {
        val a = LocalDateTime(LocalDate(2026, 12, 9), LocalTime(10, 0))
        val list = listOf(PlannedReminder("t", "Tarea", "x", a))
        val sync = ReminderSync()
        assertFalse(sync.permission(false))
        // iOS rechaza lo que se programa sin permiso: el mismo plan se vuelve a programar (antes se daba por hecho).
        assertTrue(sync.apply(list)); assertTrue(sync.apply(list))
        // Al dar el permiso: hay que programar otra vez; después, sin cambios, ya no.
        assertTrue(sync.permission(true))
        assertTrue(sync.apply(list)); assertFalse(sync.apply(list))
        // Con el permiso ya dado, volver a preguntar no reprograma nada.
        assertFalse(sync.permission(true))
        // Si se quita y se vuelve a dar, otra vez.
        assertFalse(sync.permission(false)); assertTrue(sync.permission(true))
    }

    @Test fun alVolverDeAjustesDelIphoneSeVaElAvisoYSeReprograma() {
        Notifier.permissionState = false
        val store = Store().apply { setReminders(true); addTimer("Pasta", 600) }
        rule.setContent { AllThisIosApp(store, Screen.Settings) }
        scrollTo("avisos-denegados")
        rule.onNodeWithTag("avisos-denegados").assertExists()
        rule.onNodeWithTag("avisos-abrir-ajustes").performClick()
        val n = Notifier.schedules
        // La persona da el permiso en Ajustes del iPhone y vuelve a AllThis (iOS no cierra la app).
        Notifier.permissionState = true
        rule.runOnIdle { Biometrics.foreground!!.invoke() }
        rule.waitForIdle()
        // Antes el texto rojo seguía y no se volvía a programar nada (el plan no había cambiado).
        assertTrue(rule.onAllNodesWithTag("avisos-denegados").fetchSemanticsNodes().isEmpty())
        assertTrue(Notifier.schedules > n)
        assertTrue(Notifier.scheduled.any { it.id.startsWith("allthis.timer.") })
    }

    // ── 8. Diagnóstico: permiso de iOS y «Reprogramar todos los avisos» (como Android) ──

    @Test fun diagnosticoReprogramaYDiceElPermiso() {
        assertEquals("copia de seguridad", kindLabel("backup"))
        assertEquals("documento de la bóveda", kindLabel("vault"))
        assertEquals("otro", kindLabel("desconocido"))
        val store = Store().apply { addTimer("Pasta", 600) }
        rule.setContent { AllThisIosApp(store, Screen.Diagnostics) }
        rule.waitForIdle()
        rule.onNodeWithTag("diagnostico-permiso").assert(hasText("Permiso de avisos de iOS: sí"))
        Notifier.scheduled = emptyList()
        scrollTo("reprogramar-avisos")
        rule.onNodeWithTag("reprogramar-avisos").performClick()
        rule.waitForIdle()
        assertTrue(Notifier.scheduled.any { it.id.startsWith("allthis.timer.") })
        rule.onNodeWithTag("reprogramar-mensaje").assert(hasText("programado", substring = true))
    }

    // ── 9. «Deshacer la última restauración» aparece aunque se restaure desde otra tarjeta de Ajustes ──

    @Test fun deshacerApareceTrasRestaurarDesdeOtraTarjeta() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Settings) }
        scrollTo("copia")
        assertTrue(rule.onAllNodesWithTag("deshacer-restauracion").fetchSemanticsNodes().isEmpty())
        // Lo mismo que hace «Traer los datos de Android» (otra tarjeta): restaurar sin pasar por esta.
        rule.runOnIdle { store.restoreIPhone(IPhoneBackup.dataJson(AppData(notes = listOf(Note("n1", "De la copia", "", createdAt = 1, updatedAt = 1))))) }
        rule.waitForIdle()
        // Sin salir de la tarjeta (sin desplazarse hasta que se vuelva a crear): el botón tiene que estar ya.
        assertTrue(rule.onAllNodesWithTag("deshacer-restauracion").fetchSemanticsNodes().isNotEmpty())
        scrollTo("deshacer-restauracion")
        rule.onNodeWithTag("deshacer-restauracion").performClick()
        scrollTo("deshacer-si"); rule.onNodeWithTag("deshacer-si").performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.notes.isEmpty())
        assertTrue(rule.onAllNodesWithTag("deshacer-restauracion").fetchSemanticsNodes().isEmpty())
    }

    // ── 11. «Última copia» por días de calendario (y el aviso, por fecha) ──

    @Test fun ultimaCopiaPorDiasDeCalendario() {
        val d = AppData(notes = listOf(Note("n", "x", "", createdAt = 1, updatedAt = 1)))
        val anoche = Time.millis(LocalDateTime(2026, 12, 8, 23, 0))
        val manana = Time.millis(LocalDateTime(2026, 12, 9, 8, 0))
        // Antes: «(hoy).», con la fecha de ayer al lado (solo habían pasado 9 horas).
        assertEquals("Última copia: 8 dic 2026 (ayer).", BackupReminder.status(d.copy(backupLastAt = anoche), manana))
        assertEquals(1, BackupReminder.daysSince(d.copy(backupLastAt = anoche), manana))
        // «Cada 7 días»: el día 15 ya toca (aunque no hayan pasado 7×24 h), el 14 no.
        val e = d.copy(backupLastAt = anoche, backupRemindDays = 7)
        assertFalse(BackupReminder.due(e, Time.millis(LocalDateTime(2026, 12, 14, 22, 0))))
        assertTrue(BackupReminder.due(e, Time.millis(LocalDateTime(2026, 12, 15, 8, 0))))
        // La notificación, ese mismo día a la hora de los avisos.
        val p = assertNotNull(BackupReminder.planned(e.copy(remindersOn = true, reminderHour = 9), LocalDateTime(2026, 12, 10, 12, 0)))
        assertEquals(LocalDateTime(2026, 12, 15, 9, 0), p.at)
    }

    // ── 12. VoiceOver en Ajustes: interruptores con nombre y tema elegido ──

    @Test fun ajustesSeLeenBienConVoiceOver() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Settings) }
        scrollTo("avisos")
        rule.onNodeWithTag("avisos").assert(hasContentDescription("Avisos de AllThis"))
        scrollTo("bloquear")
        rule.onNodeWithTag("bloquear").assert(hasContentDescription("Bloquear AllThis"))
        scrollTo("carrusel-temas")
        TemaEnCarrusel.ir(rule, "Amatista")
        rule.onNodeWithTag("tema-amethyst").assertIsNotSelected()
        rule.onNodeWithTag("tema-aplicar").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("tema-amethyst").assertIsSelected()
        assertEquals("amethyst", store.data.value.themeKey)
    }

    // ── 10. Un JSON cualquiera ya no se toma por una copia ──

    @Test fun jsonAjenoNoEsUnaCopia() {
        assertFalse(IPhoneBackup.looksLikeJson("""{"hola":1}"""))
        assertFalse(IPhoneBackup.looksLikeJson("{}"))
        assertFalse(IPhoneBackup.looksLikeJson("[1, 2]"))
        assertFalse(IPhoneBackup.looksLikeJson("""{"notes": "no es una lista"}"""))
        assertTrue(IPhoneBackup.looksLikeJson("""{"notes": [], "otraCosa": 1}"""))
        assertTrue(IPhoneBackup.looksLikeJson(IPhoneBackup.dataJson(AppData())))

        BackupFiles.bytesToPick = """{"nombre":"otra app","version":"2"}""".encodeToByteArray()
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Settings) }
        scrollTo("importar"); rule.onNodeWithTag("importar").performClick()
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithTag("importar-resumen").fetchSemanticsNodes().isEmpty())
        scrollTo("mensaje-ajustes")
        rule.onNodeWithText("no es una copia", substring = true).assertExists()
    }
}
