@file:OptIn(kotlin.time.ExperimentalTime::class)

package com.allthis.ios

import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.allthis.core.designsystem.theme.AppThemes
import com.allthis.ios.data.AppData
import com.allthis.ios.data.CountdownEvent
import com.allthis.ios.data.Format
import com.allthis.ios.data.HomeLogic
import com.allthis.ios.data.Repeat
import com.allthis.ios.data.Store
import com.allthis.ios.data.TaskItem
import com.allthis.ios.data.Tasks
import com.allthis.ios.ui.HomeCapsuleStyle
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.serialization.json.Json
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Cápsula grande del Inicio solo para lo más importante (encargo del 10-dic): elección entre cuentas atrás y tareas destacadas,
 * progreso de una tarea, «Próximos eventos» sin repetir la de la cápsula grande, «Tareas con fecha» en «Ver todos», el interruptor
 * del editor de tareas y que las copias guardan (y las viejas cargan sin) el nuevo [TaskItem.pinned].
 */
class CapsulaImportanteTest {
    @get:Rule val rule = createComposeRule()

    @Before fun carpetaVacia() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-capsula").toFile().path)
    }

    private val tz = TimeZone.UTC
    // Jueves 10 de diciembre de 2026 a mediodía.
    private val now = LocalDateTime(2026, 12, 10, 12, 0)
    private val today = now.date
    private fun d(n: Int) = today.plus(n, DateTimeUnit.DAY).toString()
    private fun ms(t: LocalDateTime, zone: TimeZone = tz) = t.toInstant(zone).toEpochMilliseconds()
    private fun event(id: String, date: String, pinned: Boolean = false, title: String = "E$id") = CountdownEvent(id, title, "2026-01-01", date, pinned = pinned)
    private fun task(id: String, due: String?, pinned: Boolean = false, done: Boolean = false, title: String = "T$id", time: String? = null,
                     created: Long = ms(LocalDateTime(2026, 12, 1, 9, 0))) =
        TaskItem(id, title, due, done = done, createdAt = created, time = time, pinned = pinned)

    // ───────────── Lo más importante ─────────────

    @Test fun sinDestacadasLaCapsulaGrandeSigueSiendoLaDeHoy() {
        assertNull(HomeLogic.important(listOf(event("a", d(2))), listOf(task("t", d(1))), now, tz))
        assertNull(HomeLogic.important(emptyList(), emptyList(), now, tz))
    }

    @Test fun ganaLaDeFechaMasProximaEntreCuentasAtrasYTareas() {
        val es = listOf(event("viaje", d(20), pinned = true), event("cumple", d(3)))
        val ts = listOf(task("piso", d(6), pinned = true, title = "Venta del piso"))
        val i = HomeLogic.important(es, ts, now, tz)!!
        assertEquals("piso", i.taskId)
        assertNull(i.eventId)
        assertTrue(i.isTask)
        assertEquals("Venta del piso", i.title)
        assertEquals(6, i.days)
        assertEquals("En 6 días", i.remaining)
        assertEquals("16 dic 2026", i.whenText)
        // Una cuenta atrás destacada que llega antes gana a la tarea; la que no está destacada no cuenta aunque llegue antes.
        val j = HomeLogic.important(es + event("boda", d(4), pinned = true, title = "Boda"), ts, now, tz)!!
        assertEquals("boda", j.eventId)
        assertFalse(j.isTask)
        assertEquals(4, j.days)
        assertEquals("4 días", j.remaining)
        assertEquals("4" to "días", HomeLogic.importantDays(j))
    }

    @Test fun aIgualFechaPrimeroLaCuentaAtrasYLuegoPorTitulo() {
        val i = HomeLogic.important(listOf(event("e", d(5), pinned = true, title = "Zeta")), listOf(task("t", d(5), pinned = true, title = "Alfa")), now, tz)!!
        assertEquals("e", i.eventId)
        val tareas = listOf(task("b", d(5), pinned = true, title = "Banco"), task("a", d(5), pinned = true, title = "abogado"))
        assertEquals("a", HomeLogic.important(emptyList(), tareas, now, tz)!!.taskId)
        val cuentas = listOf(event("y", d(5), pinned = true, title = "Yoga"), event("c", d(5), pinned = true, title = "Cena"))
        assertEquals("c", HomeLogic.important(cuentas, emptyList(), now, tz)!!.eventId)
    }

    @Test fun lasTareasHechasSinFechaONoDestacadasNoCuentan() {
        val ts = listOf(
            task("hecha", d(1), pinned = true, done = true), task("sin", null, pinned = true), task("normal", d(1)),
            task("mala", "no es una fecha", pinned = true),
        )
        assertNull(HomeLogic.important(emptyList(), ts, now, tz))
        // Una cuenta atrás destacada que ya pasó tampoco.
        assertNull(HomeLogic.important(listOf(event("pasada", d(-2), pinned = true)), emptyList(), now, tz))
    }

    @Test fun unaTareaDestacadaVencidaVaPrimero() {
        val i = HomeLogic.important(listOf(event("e", d(1), pinned = true)), listOf(task("v", d(-2), pinned = true)), now, tz)!!
        assertEquals("v", i.taskId)
        assertEquals(-2, i.days)
        assertEquals("Vencida", i.remaining)
        assertEquals(1f, i.progress)
        assertEquals("2" to "días tarde", HomeLogic.importantDays(i))
        assertEquals("1" to "día tarde", HomeLogic.importantDays(i.copy(days = -1)))
        assertEquals("Hoy" to "", HomeLogic.importantDays(i.copy(days = 0)))
        assertEquals("1" to "día", HomeLogic.importantDays(i.copy(days = 1)))
    }

    @Test fun lasQueSeRepitenUsanSuSiguienteFecha() {
        val cumple = CountdownEvent("c", "Cumple de Ana", "2020-01-01", "2020-12-12", pinned = true, repeat = Repeat.YEARLY)
        val i = HomeLogic.important(listOf(cumple), emptyList(), now, tz)!!
        assertEquals(LocalDate(2026, 12, 12), i.date)
        assertEquals(2, i.days)
        // Pasado el cumpleaños de este año, cuenta el del año que viene.
        assertEquals(LocalDate(2027, 12, 12), HomeLogic.important(listOf(cumple), emptyList(), LocalDateTime(2026, 12, 13, 9, 0), tz)!!.date)
        // Tarea semanal destacada: al completarla pasa a la siguiente fecha y la copia hecha no cuenta.
        val semanal = task("s", d(0), pinned = true).copy(repeat = Repeat.WEEKLY)
        val after = Tasks.toggle(semanal, today, ms(now))
        assertEquals(2, after.size)
        val j = HomeLogic.important(emptyList(), after, now, tz)!!
        assertEquals("s", j.taskId)
        assertEquals(today.plus(7, DateTimeUnit.DAY), j.date)
        assertEquals("En 7 días", j.remaining)
    }

    // ───────────── Progreso de una tarea ─────────────

    @Test fun progresoDeUnaTareaDesdeQueSeCreoHastaSuFecha() {
        // Sin hora, por días: creada el 1-dic, vence el 20-dic; el 10-dic lleva 9 de 19 días.
        val t = task("p", "2026-12-20", created = ms(LocalDateTime(2026, 12, 1, 22, 0)))
        assertEquals(9f / 19f, HomeLogic.taskProgress(t, now, tz), 0.0001f)
        assertEquals(1f, HomeLogic.taskProgress(t.copy(due = d(0)), now, tz), "el mismo día, llena")
        assertEquals(1f, HomeLogic.taskProgress(t.copy(due = d(-1)), now, tz), "vencida, llena")
        assertEquals(0f, HomeLogic.taskProgress(t.copy(due = null), now, tz), "sin fecha, vacía")
        assertEquals(0f, HomeLogic.taskProgress(task("h", d(4), created = ms(now)), now, tz), "creada hoy, vacía")
        // La fecha de creación cuenta en hora local: las 23:30 UTC del 30-nov ya son el 1-dic en Madrid.
        val madrid = TimeZone.of("Europe/Madrid")
        val tarde = task("m", "2026-12-20", created = ms(LocalDateTime(2026, 11, 30, 23, 30)))
        assertEquals(9f / 19f, HomeLogic.taskProgress(tarde, now, madrid), 0.0001f)
        assertEquals(10f / 20f, HomeLogic.taskProgress(tarde, now, tz), 0.0001f)
        // Con hora, por minutos: creada hoy a las 8:00 para hoy a las 16:00; a mediodía, la mitad.
        val conHora = task("c", d(0), time = "16:00", created = ms(LocalDateTime(today, LocalTime(8, 0))))
        assertEquals(0.5f, HomeLogic.taskProgress(conHora, now, tz), 0.0001f)
        assertTrue(HomeLogic.taskProgress(conHora, LocalDateTime(today, LocalTime(15, 59)), tz) < 1f, "no se llena antes de tiempo")
        assertEquals(1f, HomeLogic.taskProgress(conHora, LocalDateTime(today, LocalTime(16, 0)), tz))
        // La cápsula grande usa ese progreso.
        assertEquals(0.5f, HomeLogic.important(emptyList(), listOf(conHora.copy(pinned = true)), now, tz)!!.progress, 0.0001f)
    }

    @Test fun unaTareaQueSeRepiteMideElCicloActualYNoDesdeQueSeCreo() {
        // Semanal destacada creada hace 70 días: al completarla hoy, la cápsula empieza vacía (antes salía llena al 91 %).
        val vieja = LocalDateTime(today.plus(-70, DateTimeUnit.DAY), LocalTime(9, 0))
        val semanal = task("s", d(0), pinned = true, created = ms(vieja)).copy(repeat = Repeat.WEEKLY)
        val siguiente = Tasks.toggle(semanal, today, ms(now)).single { !it.done }
        assertEquals(d(7), siguiente.due)
        assertEquals(0f, HomeLogic.taskProgress(siguiente, now, tz), 0.0001f)
        assertEquals(0f, HomeLogic.important(emptyList(), listOf(siguiente), now, tz)!!.progress, 0.0001f)
        // A los tres días del ciclo, 3 de 7; y en el ciclo siguiente vuelve a empezar.
        assertEquals(3f / 7f, HomeLogic.taskProgress(siguiente, LocalDateTime(today.plus(3, DateTimeUnit.DAY), LocalTime(12, 0)), tz), 0.0001f)
        val otra = Tasks.toggle(siguiente, today.plus(7, DateTimeUnit.DAY), ms(now)).single { !it.done }
        assertEquals(d(14), otra.due)
        assertEquals(0f, HomeLogic.taskProgress(otra, LocalDateTime(today.plus(7, DateTimeUnit.DAY), LocalTime(12, 0)), tz), 0.0001f)
        // Con hora: el ciclo empieza a la hora de la ocurrencia anterior (hoy a las 9:00); a mediodía lleva 3 h de 7 días.
        val conHora = Tasks.toggle(semanal.copy(time = "09:00"), today, ms(now)).single { !it.done }
        assertEquals(3f / (7 * 24), HomeLogic.taskProgress(conHora, now, tz), 0.0001f)
        // En el primer ciclo sigue contando desde que se creó; y si se creó después de la ocurrencia anterior, también.
        assertEquals(9f / 19f, HomeLogic.taskProgress(task("p", "2026-12-20", created = ms(LocalDateTime(2026, 12, 1, 22, 0))).copy(repeat = Repeat.WEEKLY), now, tz), 0.0001f)
        val importada = task("i", d(4), created = ms(LocalDateTime(today.plus(-2, DateTimeUnit.DAY), LocalTime(9, 0))))
            .copy(repeat = Repeat.WEEKLY, anchor = d(-10))
        assertEquals(2f / 6f, HomeLogic.taskProgress(importada, now, tz), 0.0001f)
    }

    @Test fun aIgualFechaGanaLaQueLlegaAntes() {
        // Dos cuentas atrás destacadas mañana: gana la de las 9:00 aunque por título iría la otra.
        val alfa = event("alfa", d(1), pinned = true, title = "Alfa").copy(time = "20:00")
        val zeta = event("zeta", d(1), pinned = true, title = "Zeta").copy(time = "09:00")
        assertEquals("zeta", HomeLogic.important(listOf(alfa, zeta), emptyList(), now, tz)!!.eventId)
        // Una tarea de mañana a las 8:00 gana a una cuenta atrás de mañana a las 22:00.
        val tarea = task("t", d(1), pinned = true, time = "08:00")
        assertEquals("t", HomeLogic.important(listOf(alfa.copy(time = "22:00")), listOf(tarea), now, tz)!!.taskId)
        // Lo que no lleva hora va al final del día; sin horas, la cuenta atrás antes que la tarea, como antes.
        assertEquals("zeta", HomeLogic.important(listOf(alfa.copy(time = null), zeta), emptyList(), now, tz)!!.eventId)
        assertEquals("alfa", HomeLogic.important(listOf(alfa.copy(time = null)), listOf(tarea.copy(time = null)), now, tz)!!.eventId)
    }

    // ───────────── Cápsulas del Inicio el doble de gordas ─────────────

    @Test fun laCapsulaGruesaEsProporcionalYSigueAlTema() {
        // Sin mínimo: en la columna estrecha de «Próximos eventos» (unos 60 dp) un 2 % y un 10 % se ven como tales.
        assertEquals(1.2f, HomeCapsuleStyle.fillWidth(60f, 0.02f), 0.0001f)
        assertEquals(6f, HomeCapsuleStyle.fillWidth(60f, 0.10f), 0.0001f)
        assertEquals(0f, HomeCapsuleStyle.fillWidth(60f, 0f))
        assertEquals(60f, HomeCapsuleStyle.fillWidth(60f, 1.5f))
        // Temas claros: la pista clara de siempre; Amatista y Neón: pista oscura de su propia superficie, sin beis ni blanco.
        val claros = listOf(AppThemes.Sage, AppThemes.Terracotta, AppThemes.Emerald, AppThemes.Blue, AppThemes.Classic)
        claros.forEach { assertEquals(Color.White, HomeCapsuleStyle.track(it).colors.last(), it.name) }
        listOf(AppThemes.Amethyst, AppThemes.Neon).forEach { t ->
            val pista = HomeCapsuleStyle.track(t)
            assertEquals(listOf(t.background, t.surfaceSubtle), pista.colors, t.name)
            assertEquals(t.outlineStrong, pista.rim, t.name)
            assertTrue(pista.colors.all { it.luminance() < 0.1f }, "${t.name}: pista oscura")
        }
    }

    @Test fun textosDeLaTarea() {
        assertEquals("Hoy", HomeLogic.taskRemaining(task("a", d(0)), today))
        assertEquals("Mañana", HomeLogic.taskRemaining(task("a", d(1)), today))
        assertEquals("En 9 días", HomeLogic.taskRemaining(task("a", d(9)), today))
        assertEquals("Vencida", HomeLogic.taskRemaining(task("a", d(-1)), today))
        assertEquals("", HomeLogic.taskRemaining(task("a", null), today))
        assertEquals("12 dic 2026 · 09:30 · Cada semana", HomeLogic.taskWhen(task("a", d(2), time = "09:30").copy(repeat = Repeat.WEEKLY)))
    }

    // ───────────── «Próximos eventos» sin repetir la de la cápsula grande ─────────────

    @Test fun proximosEventosNoRepitenLaDeLaCapsulaGrande() {
        val es = listOf(event("a", d(30)), event("b", d(2)), event("c", d(60), pinned = true), event("d", d(5)), event("e", d(9), pinned = true))
        val hero = HomeLogic.important(es, emptyList(), now, tz)!!
        assertEquals("e", hero.eventId)
        assertEquals(listOf("c"), HomeLogic.featured(es, now, hero.eventId).map { it.id })
        assertEquals(listOf("b", "d", "a"), HomeLogic.upcomingRows(es, now, heroEventId = hero.eventId).map { it.id })
        // Si era la única destacada, arriba no se pone otra: el resto va a la lista.
        val una = es.map { it.copy(pinned = it.id == "e") }
        assertTrue(HomeLogic.featured(una, now, "e").isEmpty())
        assertEquals(listOf("b", "d", "a", "c"), HomeLogic.upcomingRows(una, now, heroEventId = "e").map { it.id })
        // Sin cuenta atrás en la cápsula grande (vacía o con una tarea), como antes.
        assertEquals(listOf("e", "c"), HomeLogic.featured(es, now).map { it.id })
        assertEquals(listOf("b"), HomeLogic.featured(es.map { it.copy(pinned = false) }, now, null).map { it.id })
        assertEquals(listOf("d", "e", "a", "c"), HomeLogic.upcomingRows(es.map { it.copy(pinned = false) }, now).map { it.id })
    }

    // ───────────── «Tareas con fecha» de «Ver todos» ─────────────

    @Test fun tareasConFechaDeHoyEnAdelanteOrdenadas() {
        val ts = listOf(
            task("lejos", d(40)), task("tarde", d(2), time = "18:00"), task("pronto", d(2), time = "09:00"), task("hoy", d(0)),
            task("vencida", d(-1)), task("hecha", d(3), done = true), task("sin", null),
        )
        assertEquals(listOf("hoy", "pronto", "tarde", "lejos"), HomeLogic.datedTasks(ts, today).map { it.id })
        assertEquals(listOf("hoy", "pronto", "tarde"), HomeLogic.datedTasks(ts, today, withinDays = 30).map { it.id })
    }

    // ───────────── Copias ─────────────

    @Test fun unaCopiaViejaSinPinnedCargaConFalse() {
        val viejo = """{"id":"t1","title":"Renovar el DNI","due":"2026-12-20","createdAt":1}"""
        assertFalse(viejo.contains("pinned"))
        assertFalse(Json { ignoreUnknownKeys = true }.decodeFromString(TaskItem.serializer(), viejo).pinned)
        val store = Store("vieja.json")
        store.importJson("""{"tasks":[$viejo]}""")
        assertFalse(store.data.value.tasks.single { it.id == "t1" }.pinned)
    }

    @Test fun loMasImportanteSobreviveAExportarEImportar() {
        val a = Store("a.json").apply { update { AppData(tasks = listOf(task("t1", d(3), pinned = true), task("t2", d(4)))) } }
        val json = a.exportJson()
        assertTrue(json.contains("\"pinned\":true"))
        val b = Store("b.json")
        b.importJson(json)
        assertTrue(b.data.value.tasks.single { it.id == "t1" }.pinned)
        assertFalse(b.data.value.tasks.single { it.id == "t2" }.pinned)
        // Y sigue al volver a abrir la app (el JSON guardado).
        assertTrue(Store("b.json").data.value.tasks.single { it.id == "t1" }.pinned)
    }

    // ───────────── Pantallas ─────────────

    private fun abrir(store: Store, start: Screen) {
        rule.setContent { AllThisIosApp(store, start) }
        rule.waitForIdle()
    }

    @Test fun laTareaDestacadaSaleEnLaCapsulaGrandeYAbreSuEditor() {
        val store = Store()
        store.saveTask(TaskItem("", "Venta del piso", Format.today().plus(6, DateTimeUnit.DAY).toString(), createdAt = 0, pinned = true))
        store.saveCountdown(CountdownEvent("", "Cumple de Ana", "", Format.today().plus(20, DateTimeUnit.DAY).toString()))
        abrir(store, Screen.Home)
        rule.onNodeWithTag("importante-titulo", useUnmergedTree = true).assertTextEquals("Venta del piso")
        rule.onNodeWithTag("importante-dias", useUnmergedTree = true).assertTextEquals("6")
        // El cumpleaños (no destacado) sigue abajo, en «Próximos eventos».
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("inicio-evento"))
        rule.onNode(hasText("Cumple de Ana") and hasAnyAncestor(hasTestTag("inicio-evento"))).assertExists()
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("inicio-importante"))
        rule.onNodeWithTag("inicio-importante").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Editar tarea").assertExists()
    }

    @Test fun sinNadaPorDelanteElInicioSigueConLaCapsulaDeHoy() {
        val store = Store()
        store.saveTask(TaskItem("", "Comprar pan", null, createdAt = 0))
        abrir(store, Screen.Home)
        rule.onNodeWithTag("inicio-hoy-capsula").assertExists()
        rule.onNodeWithTag("inicio-importante").assertDoesNotExist()
    }

    @Test fun elEditorDeTareasGuardaLoMasImportante() {
        val store = Store()
        val id = store.saveTask(TaskItem("", "Renovar el DNI", null, createdAt = 0))
        abrir(store, Screen.TaskEdit(id))
        rule.onNodeWithText("Necesita fecha para salir en la cápsula principal: ponle una arriba.").performScrollTo().assertExists()
        rule.onNodeWithTag("tarea-importante").performScrollTo()
        rule.onNode(isToggleable() and hasAnyAncestor(hasTestTag("tarea-importante"))).performClick()
        rule.onNodeWithTag("guardar-tarea").performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.tasks.single { it.id == id }.pinned)
    }

    @Test fun elEditorDeCuentasAtrasLlamaIgualAlDestacado() {
        val store = Store()
        val id = store.saveCountdown(CountdownEvent("", "Boda", "", Format.today().plus(30, DateTimeUnit.DAY).toString()))
        abrir(store, Screen.CountdownEdit(id))
        rule.onNodeWithText("Destacar en Inicio").performScrollTo().assertExists()
    }

    @Test fun verTodosEnsenaLasTareasConFechaConSuCapsula() {
        val store = Store()
        val id = store.saveTask(TaskItem("", "Pagar la comunidad", Format.today().plus(3, DateTimeUnit.DAY).toString(), createdAt = 0))
        store.saveTask(TaskItem("", "Sin fecha", null, createdAt = 0))
        store.saveCountdown(CountdownEvent("", "Boda", "", Format.today().plus(40, DateTimeUnit.DAY).toString()))
        abrir(store, Screen.Countdown)
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("cuentas-tareas-con-fecha"))
        rule.onNodeWithText("Tareas con fecha (1)").assertExists()
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("cuenta-tarea-$id"))
        rule.onNodeWithTag("cuenta-tarea-$id").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Editar tarea").assertExists()
    }
}
