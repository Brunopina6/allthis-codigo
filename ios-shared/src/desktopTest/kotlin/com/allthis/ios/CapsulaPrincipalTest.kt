@file:OptIn(kotlin.time.ExperimentalTime::class)

package com.allthis.ios

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.allthis.core.designsystem.capsule.PillLook
import com.allthis.core.designsystem.theme.AppThemes
import com.allthis.core.designsystem.theme.HomeLayout
import com.allthis.ios.data.AppData
import com.allthis.ios.data.CalKind
import com.allthis.ios.data.CalendarEntry
import com.allthis.ios.data.CountdownEvent
import com.allthis.ios.data.Format
import com.allthis.ios.data.NextDay
import com.allthis.ios.data.NextEvent
import com.allthis.ios.data.Repeat
import com.allthis.ios.data.Store
import com.allthis.ios.data.TaskItem
import com.allthis.ios.ui.Contrast
import com.allthis.ios.ui.NextDayStyle
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Cápsula principal de Inicio: el día más próximo de la Agenda, una barra por evento y progreso sobre 365 días. Datos ficticios. */
class CapsulaPrincipalTest {
    @get:Rule val rule = createComposeRule()
    private val madrid = TimeZone.of("Europe/Madrid")

    @Before fun carpetaVacia() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-principal").toFile().path)
    }

    private fun ms(iso: String, tz: TimeZone = madrid) = LocalDateTime.parse(iso).toInstant(tz).toEpochMilliseconds()
    private val now = ms("2026-12-10T12:00")
    private fun task(id: String, due: String?, time: String? = null, done: Boolean = false) = TaskItem(id, "T$id", due, done, createdAt = 1, time = time)
    private fun event(id: String, date: String, time: String? = null, repeat: String = Repeat.NONE) = CountdownEvent(id, "E$id", "2026-01-01", date, time, repeat = repeat)
    private fun entry(id: String, date: String, time: String? = null, repeat: String = Repeat.NONE) = CalendarEntry(id, id, "C$id", date, time, repeat = repeat)
    private fun ids(d: AppData, at: Long = now) = NextDay.of(d, at, madrid).map { it.id }

    @Test fun soloElDiaMasProximoPorHoraYDeTodaLaAgenda() {
        val d = AppData(
            tasks = listOf(task("tarde", "2026-12-12", "20:00"), task("otroDia", "2026-12-13", "08:00"), task("vencida", "2026-12-09"),
                task("hecha", "2026-12-11", done = true), task("sinFecha", null)),
            events = listOf(event("sinHora", "2026-12-12"), event("lejos", "2027-06-01")),
            calendar = listOf(entry("cita", "2026-12-12", "09:30")),
        )
        assertEquals(listOf("cita", "tarde", "sinHora"), ids(d))
        assertTrue(ids(AppData()).isEmpty())
    }

    @Test fun alLlegarDesapareceYDespuesPasaAlSiguienteDia() {
        val d = AppData(tasks = listOf(task("a", "2026-12-10", "18:00"), task("b", "2026-12-10", "19:00"), task("c", "2026-12-15", "10:00")))
        assertEquals(listOf("a", "b"), ids(d, ms("2026-12-10T17:59:59")))
        assertEquals(listOf("b"), ids(d, ms("2026-12-10T18:00")))
        assertEquals(listOf("c"), ids(d, ms("2026-12-10T19:00")))
        // Completar lo último del día también pasa al siguiente.
        assertEquals(listOf("c"), ids(d.copy(tasks = d.tasks.map { if (it.id != "c") it.copy(done = true) else it })))
    }

    @Test fun sinHoraDuraTodoElDiaYLasQueSeRepitenPasanALaSiguiente() {
        val sin = AppData(tasks = listOf(task("a", "2026-12-10"), task("b", "2026-12-11")))
        assertEquals(listOf("a"), ids(sin, ms("2026-12-10T23:59:59")))
        assertEquals(listOf("b"), ids(sin, ms("2026-12-11T00:00")))
        val rep = AppData(events = listOf(event("e", "2026-12-10", "12:00", Repeat.WEEKLY)), calendar = listOf(entry("c", "2026-12-03", "12:00", Repeat.WEEKLY)))
        assertEquals(listOf("2026-12-10", "2026-12-10"), NextDay.of(rep, now - 1, madrid).map { it.date.toString() })
        assertEquals(listOf("2026-12-17", "2026-12-17"), NextDay.of(rep, now, madrid).map { it.date.toString() })
    }

    @Test fun progresoSobre365Dias() {
        val casos = listOf(365.0 to "0 %", 400.0 to "0 %", 180.0 to "50,7 %", 30.0 to "91,8 %", 7.0 to "98,1 %", 1.0 to "99,7 %", 0.01 to "99,9 %", 0.0 to "100 %")
        casos.forEach { (dias, texto) ->
            val at = now + (dias * 86_400_000).toLong()
            assertEquals(texto, NextDay.percent(NextDay.progress(NextEvent(CalKind.TASK, "x", "x", LocalDate(2026, 12, 10), null, at, at), now)), "$dias días")
        }
    }

    /** Visto en el iPhone (16-dic): la misma cuenta atrás al 88,6 % en el Inicio y casi vacía en «Cuentas atrás». */
    @Test fun elInicioYCuentasAtrasDicenLoMismo() {
        val local = kotlinx.datetime.LocalDateTime.parse("2026-12-10T12:00")
        for ((date, time) in listOf("2027-01-27" to null, "2026-12-10" to "12:01", "2026-12-11" to "09:30", "2027-06-01" to null, "2028-06-01" to null)) {
            // Recién creada: antes, eso la dejaba vacía en la lista.
            val e = event("e", date, time).copy(start = "2026-12-10")
            val inicio = NextDay.progress(NextDay.of(AppData(events = listOf(e)), now, madrid).single(), now)
            assertEquals(inicio, com.allthis.ios.data.Countdowns.progress(e, local, madrid).toDouble(), 0.0011, "$date $time")
            val t = task("t", date, time)
            assertEquals(inicio, com.allthis.ios.data.HomeLogic.taskProgress(t, local, madrid).toDouble(), 0.0011, "tarea $date $time")
        }
        // Llena solo al llegar.
        assertEquals(1f, com.allthis.ios.data.Countdowns.progress(event("e", "2026-12-10", "12:00"), local, madrid))
        assertTrue(com.allthis.ios.data.Countdowns.progress(event("e", "2026-12-10", "12:01"), local, madrid) < 1f)
    }

    /** Las cápsulas pequeñas de cumpleaños conservan su funcionamiento (encargo del 15-dic). */
    @Test fun losCumpleanosNoCambian() {
        val c = event("c", "2026-12-20").copy(title = "Cumpleaños de Ana", start = "2026-12-01")
        assertTrue(com.allthis.ios.data.Birthdays.isBirthday(c))
        assertEquals(9f / 19f, com.allthis.ios.data.Countdowns.progress(c, kotlinx.datetime.LocalDateTime.parse("2026-12-10T12:00"), madrid), 0.0001f)
    }

    @Test fun cuentaAtrasRealTambienAMasDeUnAnoYConCambioDeHora() {
        fun falta(date: String, time: String?, at: Long) =
            NextDay.of(AppData(tasks = listOf(task("a", date, time))), at, madrid).single().let { NextDay.remaining(it, at, madrid) }
        assertEquals("400 días", falta("2028-01-14", null, now))
        assertEquals("30 min", falta("2026-12-10", "12:30", now))
        assertEquals("1 min", falta("2026-12-10", "12:30", ms("2026-12-10T12:29:30")))
        assertEquals("5 h 20 min", falta("2026-12-10", "17:20", now))
        assertEquals("3 d 4 h", falta("2026-12-13", "16:00", now))
        assertEquals("Mañana", falta("2026-12-11", null, now))
        // La noche del 28 de marzo de 2027 en Madrid tiene una hora menos: de las 0:00 a las 6:00 hay 5 h.
        assertEquals("5 h", falta("2027-03-28", "06:00", ms("2027-03-28T00:00")))
        // En otra zona, la hora programada sigue siendo la hora local de allí.
        val tokio = TimeZone.of("Asia/Tokyo")
        assertEquals(ms("2026-12-11T09:00", tokio), NextDay.of(AppData(tasks = listOf(task("a", "2026-12-11", "09:00"))), now, tokio).single().at)
    }

    @Test fun seVuelveAMirarCadaMinutoOJustoCuandoAlgoLlega() {
        assertEquals(60_000L, NextDay.nextLook(emptyList(), now))
        assertEquals(30_000L, NextDay.nextLook(emptyList(), now + 30_000))
        val e = NextDay.of(AppData(tasks = listOf(task("a", "2026-12-10", "12:01"))), now, madrid).single()
        assertEquals(10_000L, NextDay.nextLook(listOf(e.copy(until = now + 10_000)), now))
    }

    @Test fun elTextoSeLeeConLaBarraVaciaOLlenaEnTodosLosTemas() {
        listOf(AppThemes.Sage, AppThemes.Terracotta, AppThemes.Emerald, AppThemes.Blue, AppThemes.Classic, AppThemes.Amethyst, AppThemes.Neon).forEach { t ->
            val look = when (t.layout) {
                HomeLayout.EMERALD -> PillLook.EMERALD_GOLD; HomeLayout.AMETHYST -> PillLook.DARK_GLASS; HomeLayout.NEON -> PillLook.NEON; else -> PillLook.GLASS
            }
            val ink = if (look == PillLook.GLASS) t.ink else Color.White
            for (body in NextDayStyle.body(look, t)) for (bg in listOf(body) + NextDayStyle.liquid(t).map { it.compositeOver(body) })
                assertTrue(Contrast.ratio(ink, bg) >= Contrast.MIN_TEXT, "${t.name}: ${Contrast.ratio(ink, bg)}")
        }
    }

    // ── Pantalla ──

    private val dentroDe5 = Format.today().plus(5, DateTimeUnit.DAY).toString()

    private fun abrir(n: Int): Store {
        val store = Store()
        repeat(n) { i -> store.saveTask(TaskItem("", "Cosa $i", dentroDe5, createdAt = 0, time = "1$i:00")) }
        rule.setContent { AllThisIosApp(store, Screen.Home) }
        rule.waitForIdle()
        return store
    }

    private fun barra(store: Store, n: Int) = rule.onNodeWithTag("inicio-barra-" + store.data.value.tasks.first { it.title == "Cosa $n" }.id)

    @Test fun conUnaLaCapsulaEntera() {
        abrir(1)
        rule.onNodeWithTag("inicio-barras").assertDoesNotExist()
        assertEquals(150.dp, rule.onNodeWithTag("inicio-importante").getBoundsInRoot().height)
    }

    @Test fun conTresTresBarrasIgualesQueSeAbrenYSeReorganizan() {
        val store = abrir(3)
        val b = (0..2).map { barra(store, it).getBoundsInRoot() }
        assertEquals(1, b.map { it.width }.distinct().size)
        assertTrue(b[0].bottom < b[1].top && b[1].bottom < b[2].top)
        assertTrue(b[2].bottom - b[0].top <= 151.dp, "caben en el sitio de la cápsula")
        store.toggleTask(store.data.value.tasks.first { it.title == "Cosa 1" }.id)
        rule.waitForIdle()
        barra(store, 1).assertDoesNotExist()
        assertTrue(barra(store, 0).getBoundsInRoot().height > b[0].height)
        barra(store, 2).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Editar tarea").assertExists()
        rule.onNodeWithText("Cosa 2").assertExists()
    }

    @Test fun conMuchasSeEnsenanSeisYElRestoConUnBoton() {
        val store = abrir(9)
        (0..5).forEach { barra(store, it).assertExists() }
        barra(store, 6).assertDoesNotExist()
        rule.onNodeWithTag("inicio-barras-mas").performClick()
        rule.waitForIdle()
        barra(store, 8).assertExists()
    }
}
