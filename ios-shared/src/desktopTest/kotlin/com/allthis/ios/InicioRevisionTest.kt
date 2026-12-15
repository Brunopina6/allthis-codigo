package com.allthis.ios

import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.allthis.core.common.modules.HomeTiles
import com.allthis.core.designsystem.theme.HomeLayout
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.Budgets
import com.allthis.ios.data.CountdownEvent
import com.allthis.ios.data.FinMath
import com.allthis.ios.data.Format
import com.allthis.ios.data.HomeLogic
import com.allthis.ios.data.MoveKind
import com.allthis.ios.data.Movement
import com.allthis.ios.data.Note
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.Rec
import com.allthis.ios.data.Repeat
import com.allthis.ios.data.Store
import com.allthis.ios.data.TaskItem
import com.allthis.ios.data.setModuleOn
import com.allthis.ios.data.setNodeLocked
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.plus
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Revisión del Inicio y la navegación (8-dic): la lógica portada de `feature-dashboard` de Android (saludo, resumen, «Hoy»,
 * «Necesita tu atención», finanzas del mes, barra de cada tema, «¿Qué quieres añadir?», estadísticas) y el Inicio pulsado de verdad.
 */
class InicioRevisionTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var dir: File

    @Before fun carpetaVacia() {
        dir = kotlin.io.path.createTempDirectory("allthis-ios-inicio").toFile()
        System.setProperty("allthis.ios.dir", dir.path)
        Biometrics.available = "Face ID"; Biometrics.succeed = true
        NodeLock.lockAll()
    }

    @After fun limpiar() { NodeLock.lockAll(); Biometrics.succeed = true }

    // Martes 15 de diciembre de 2026 a las 10:00.
    private val day = LocalDate(2026, 12, 15)
    private val now = LocalDateTime(day, LocalTime(10, 0))
    private val iso = day.toString()
    private fun d(n: Int) = day.plus(n, DateTimeUnit.DAY).toString()
    private fun task(id: String, due: String?, done: Boolean = false, time: String? = null, doneAt: Long? = null) =
        TaskItem(id, "T$id", due, done, createdAt = id.hashCode().toLong(), doneAt = doneAt, time = time)
    private fun event(id: String, date: String, pinned: Boolean = false) = CountdownEvent(id, "E$id", "2026-01-01", date, pinned = pinned)

    // ───────────── Lógica ─────────────

    @Test fun saludoConLosTramosDeAndroidYElNombreDePila() {
        assertEquals("Buenos días, Ana", HomeLogic.hello("  Ana María ", 9))
        assertEquals("Buenas noches", HomeLogic.hello("", 5))
        assertEquals("Buenos días", HomeLogic.greeting(6)); assertEquals("Buenos días", HomeLogic.greeting(12))
        assertEquals("Buenas tardes", HomeLogic.greeting(13)); assertEquals("Buenas tardes", HomeLogic.greeting(20))
        assertEquals("Buenas noches", HomeLogic.greeting(21)); assertEquals("Buenas noches", HomeLogic.greeting(0))
    }

    @Test fun resumenDelDiaComoElSaludoDeAndroid() {
        assertEquals("Nada pendiente para hoy", HomeLogic.summary(emptyList(), emptyList(), now))
        val tasks = listOf(task("1", iso), task("2", d(-3)), task("3", d(2)), task("4", iso, done = true), task("5", null))
        assertEquals(2, HomeLogic.pendingToday(tasks, iso))
        assertEquals("2 cosas pendientes hoy · «Ea» es mañana", HomeLogic.summary(tasks, listOf(event("b", d(9)), event("a", d(1))), now))
        assertEquals("1 cosa pendiente hoy · «Ex» en 5 días", HomeLogic.summary(listOf(task("1", iso)), listOf(event("x", d(5))), now))
        assertEquals("Nada pendiente para hoy · «Ey» es hoy", HomeLogic.summary(emptyList(), listOf(event("y", iso), event("z", d(-2))), now))
    }

    @Test fun hoyLlevaLoVencidoLoDeHoyYLoSinFechaPeroNoLoFuturo() {
        val todayMs = 1_000L
        val tasks = listOf(
            task("hoy-tarde", iso, time = "18:00"), task("hoy-manana", iso, time = "09:00"), task("vencida", d(-2)),
            task("futura", d(3)), task("hecha-hoy", iso, done = true), task("sin-fecha", null),
            task("sin-fecha-hecha-ayer", null, done = true, doneAt = 0L), task("sin-fecha-hecha-hoy", null, done = true, doneAt = todayMs),
            task("vencida-hecha", d(-5), done = true),
        )
        val a = HomeLogic.agenda(tasks, iso) { if (it == todayMs) iso else d(-1) }
        assertEquals(listOf("vencida", "hoy-manana", "hoy-tarde", "sin-fecha", "hecha-hoy", "sin-fecha-hecha-hoy"), a.rows.map { it.id })
        assertEquals(setOf("vencida"), a.overdue)
        assertEquals("Vencida", HomeLogic.agendaTime(tasks[2], true, iso))
        assertEquals("18:00", HomeLogic.agendaTime(tasks[0], false, iso))
        assertEquals("Hoy", HomeLogic.agendaTime(tasks[4], false, iso))
        assertNull(HomeLogic.agendaTime(tasks[5], false, iso))
    }

    @Test fun necesitaTuAtencionComoLaCampanaDeAndroid() {
        val events = listOf(event("hoy", iso), event("manana", d(1)), event("lejos", d(10)), event("ayer", d(-1)))
        val tasks = listOf(task("v", d(-1)), task("vh", d(-1), done = true), task("h", iso))
        val a = HomeLogic.attention(events, tasks, now)
        assertEquals(listOf("Ehoy" to "Hoy", "Emanana" to "Mañana", "Tv" to "Tarea vencida"), a.map { it.title to it.subtitle })
        assertEquals("hoy", a[0].eventId); assertTrue(a[2].isTask)
        // Una cuenta atrás con hora que ya ha llegado hoy: «Ha llegado el momento» (solo ese día).
        val ahora = CountdownEvent("t", "Cita", "2026-01-01", iso, time = "09:00")
        assertEquals(listOf("Ha llegado el momento"), HomeLogic.attention(listOf(ahora), emptyList(), now).map { it.subtitle })
        assertTrue(HomeLogic.attention(emptyList(), emptyList(), now).isEmpty())
    }

    @Test fun proximosEventosDestacadasHastaDosOLaMasProxima() {
        val es = listOf(event("a", d(30)), event("b", d(2)), event("c", d(60), pinned = true), event("d", d(90), pinned = true), event("e", d(100), pinned = true), event("pasada", d(-4), pinned = true))
        assertEquals(listOf("c", "d"), HomeLogic.featured(es, now).map { it.id })
        assertEquals(listOf("b"), HomeLogic.featured(es.map { it.copy(pinned = false) }, now).map { it.id })
        assertTrue(HomeLogic.featured(listOf(event("pasada", d(-4))), now).isEmpty())
        // Las que se repiten cuentan su siguiente fecha.
        val anual = CountdownEvent("r", "Cumple", "2020-01-01", "2020-12-16", repeat = Repeat.YEARLY)
        assertEquals(listOf("r"), HomeLogic.featured(listOf(anual, event("a", d(30))), now).map { it.id })
        assertEquals(1, HomeLogic.daysTo(anual, now))
    }

    @Test fun finanzasDelMesComoFinanceGlance() {
        fun mv(id: String, cents: Long, income: Boolean = false, cat: String = "Comida", kind: String = "", status: String = "", date: String = "2026-12-03") =
            Movement(id, cents, income, cat, date = date, createdAt = 0, kind = kind, status = status)
        val ms = listOf(
            mv("g", 5000), mv("dev", 1000, income = true, kind = MoveKind.REFUND), mv("tr", 10000, kind = MoveKind.TRANSFER),
            mv("rev", 2000, status = MoveKind.REVIEW), mv("nomina", 150000, income = true, cat = "Nómina"), mv("antes", 9999, date = "2026-11-20"),
        )
        val budget = Rec("p", "budget", "Comida", amountCents = 5000)
        val data = AppData(movements = ms, records = listOf(budget), heldMovements = listOf(mv("dup", 700, status = MoveKind.DUPLICATE), mv("anu", 800, status = MoveKind.CANCELLED)))
        val g = HomeLogic.finance(data, day)!!
        // 50 + 20 (por revisar, cuenta) − 10 de devolución; sin la transferencia ni lo del mes anterior.
        assertEquals(6000L, g.spentCents)
        assertEquals(FinMath.totals(ms, LocalDate(2026, 12, 1), day).netExpenses, g.spentCents)
        assertEquals(FinMath.summary(ms, day).firstOrNull(), g.sentence)
        assertEquals("Comida", g.budgetName); assertEquals(120, g.budget!!.percent)
        assertEquals(2, g.toReview)
        assertEquals("Gasto total", HomeLogic.finance(data.copy(records = listOf(Rec("t", "budget", Budgets.ALL, amountCents = 100000))), day)!!.budgetName)
        // Sin movimientos ni presupuestos, con Finanzas apagado o protegido: no hay tarjeta.
        assertNull(HomeLogic.finance(AppData(), day))
        assertNull(HomeLogic.finance(data.copy(disabledModules = listOf("finances")), day))
        assertNull(HomeLogic.finance(data, day, financeHidden = true))
    }

    @Test fun barraDeCadaTemaComoAndroid() {
        val a = HomeLogic.TAB_ADD
        assertEquals(listOf("home", "agenda", a, "mind", "more"), HomeLogic.tabs(HomeLayout.SAGE))
        assertEquals(listOf("home", "agenda", a, "modules", "notes", "profile"), HomeLogic.tabs(HomeLayout.TERRACOTTA))
        assertEquals(listOf("home", "agenda", a, "modules", "stats", "profile"), HomeLogic.tabs(HomeLayout.EMERALD))
        listOf(HomeLayout.AMETHYST, HomeLayout.BLUE, HomeLayout.NEON).forEach { assertEquals(listOf("home", "agenda", a, "modules", "tasks", "profile"), HomeLogic.tabs(it)) }
        assertEquals(listOf("home", "calendar", a, "countdowns", "profile"), HomeLogic.tabs(HomeLayout.CLASSIC))
        assertEquals(listOf("Inicio", "Agenda", "Mi mente", "Más"), HomeLogic.tabs(HomeLayout.SAGE).filter { it != a }.map(HomeLogic::tabLabel))
        // Cada pestaña lleva a una pantalla que existe en el iPhone.
        HomeLayout.entries.flatMap { HomeLogic.tabs(it) }.distinct().filter { it != a && it != "home" }.forEach { assertTrue(com.allthis.ios.ui.tabScreen(it) != null, it) }
    }

    @Test fun queQuieresAnadirSinLosModulosApagados() {
        assertEquals(10, HomeLogic.addOptions.size)
        assertEquals(listOf("countdown", "task", "note", "inbox", "money", "shopping", "refuel", "scan", "qr", "timer"), HomeLogic.addOptionsFor(emptyList()).map { it.key })
        assertFalse("money" in HomeLogic.addOptionsFor(listOf("finances")).map { it.key })
        // Todas llevan a una pantalla que ya está en el iPhone.
        HomeLogic.addOptions.forEach { o -> assertTrue(o.node in IosAvailability.ready, o.node) }
    }

    @Test fun nombresCortosDeLosAccesosComoAndroid() {
        val tiles = HomeTiles.build(emptySet(), listOf("tools.qr"), emptyList())
        assertEquals("IA", HomeLogic.tileLabel(tiles.first { it.id == "area.ai" }))
        assertEquals("Lector QR", HomeLogic.tileLabel(tiles.first { it.id == "tools.qr" }))
        assertEquals("Agenda", HomeLogic.tileLabel(tiles.first { it.id == "area.agenda" }))
    }

    @Test fun estadisticasDeLaSemanaYCuentasAtras() {
        // Semana del lunes 14 al domingo 20 de diciembre.
        val tasks = listOf(task("1", d(-1), done = true), task("2", d(-1)), task("3", iso, done = true), task("4", d(5)), task("5", d(-30)), task("6", null))
        val w = HomeLogic.week(tasks, day)
        assertEquals(LocalDate(2026, 12, 14), w.days.first()); assertEquals(LocalDate(2026, 12, 20), w.days.last())
        assertEquals(listOf(1, 1, 0, 0, 0, 0, 0), w.done)
        assertEquals(listOf(2, 1, 0, 0, 0, 0, 1), w.total)
        assertEquals(2, w.doneSum); assertEquals(4, w.totalSum)
        assertEquals(2, w.overdue) // la del lunes sin hacer y la de hace un mes
        val cs = HomeLogic.countdownStats(listOf(event("a", d(3)), event("b", d(40)), event("c", d(-1))), now)
        assertEquals(2, cs.active); assertEquals(1, cs.soon); assertEquals("a", cs.next!!.id); assertEquals("en 3 días", HomeLogic.inDays(cs.nextDays!!))
    }

    @Test fun inicioVacioSoloSinNadaNiSeccionesProtegidas() {
        assertTrue(HomeLogic.isEmpty(AppData(), emptySet()))
        assertFalse(HomeLogic.isEmpty(AppData(), setOf("mind.notes")))
        assertFalse(HomeLogic.isEmpty(AppData(notes = listOf(Note("n", "x", "", createdAt = 0, updatedAt = 0))), emptySet()))
    }

    // ───────────── Pantallas ─────────────

    private fun abrir(store: Store = Store(), start: Screen = Screen.Home): Store {
        rule.setContent { AllThisIosApp(store, start) }
        rule.waitForIdle()
        return store
    }

    private fun scrollTo(tag: String) = rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag(tag))

    @Test fun bienvenidaConEjemplosMarcados() {
        val store = abrir()
        rule.onNodeWithTag("bienvenida").assertExists()
        rule.onNodeWithTag("bienvenida-ejemplos").performClick()
        rule.waitForIdle()
        val d = store.data.value
        assertTrue(d.tasks.isNotEmpty() && d.tasks.all { it.isDemo })
        assertTrue(rule.onAllNodesWithTag("bienvenida").fetchSemanticsNodes().isEmpty())
    }

    @Test fun bienvenidaCreaLaPrimeraCuentaAtras() {
        abrir()
        rule.onNodeWithTag("bienvenida-crear").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("evento-titulo").assertExists()
    }

    @Test fun campanaAbreNecesitaTuAtencion() {
        val store = Store().apply { addTask("Pagar el seguro", Format.today().plus(-2, DateTimeUnit.DAY).toString()) }
        abrir(store)
        rule.onNodeWithContentDescription("Avisos pendientes").assertExists()
        rule.onNodeWithTag("campana").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("atencion").assertExists()
        rule.onNodeWithText("Tarea vencida").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("tarea-titulo").assertExists()
    }

    @Test fun campanaSinAvisos() {
        abrir(Store().apply { addTask("Algún día", null) })
        rule.onNodeWithContentDescription("Sin avisos pendientes").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Todo en orden. No hay nada urgente.").assertExists()
    }

    @Test fun resumenDelDiaEnElSaludo() {
        abrir(Store().apply { addTask("Llamar", Format.today().toString()) })
        rule.onNodeWithTag("resumen-dia").assertExists()
        rule.onNodeWithText("1 cosa pendiente hoy").assertExists()
    }

    @Test fun hoyNoEnseniaLoFuturoYSeAnadeDesdeElInicio() {
        val store = Store().apply {
            addTask("Futura", Format.today().plus(5, DateTimeUnit.DAY).toString())
            addTask("Vencida", Format.today().plus(-1, DateTimeUnit.DAY).toString())
        }
        abrir(store)
        scrollTo("inicio-hoy")
        rule.onNodeWithContentDescription("Marcar como hecha: Vencida").assertExists()
        // Sale en la cápsula principal, pero no en «Hoy».
        rule.onNode(androidx.compose.ui.test.hasText("Futura") and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag("inicio-hoy"))).assertDoesNotExist()
        rule.onNodeWithTag("hoy-anadir").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("tarea-editar-titulo").assertExists()
    }

    @Test fun finanzasDelMesEnElInicio() {
        val store = Store().apply { addMovement(4590, false, "Comida", "Mercado", Format.today().toString()) }
        abrir(store)
        scrollTo("inicio-finanzas")
        rule.onNodeWithText("Gastado este mes").assertExists()
        rule.onNodeWithTag("inicio-finanzas").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("importe").assertExists()
    }

    @Test fun finanzasApagadasNoSalen() {
        val store = Store().apply { addMovement(4590, false, "Comida", "", Format.today().toString()); setModuleOn("finances", false) }
        abrir(store)
        assertTrue(rule.onAllNodesWithTag("inicio-finanzas").fetchSemanticsNodes().isEmpty())
    }

    @Test fun seccionProtegidaNoAsomaHastaAbrirlaConFaceId() {
        val store = Store().apply {
            saveNote(null, "Clave del wifi", "1234")
            addMovement(4590, false, "Comida", "", Format.today().toString())
            setNodeLocked("mind.notes", true); setNodeLocked("finance.main", true)
        }
        Biometrics.succeed = false
        abrir(store)
        scrollTo("inicio-protegido")
        assertTrue(rule.onAllNodesWithText("Clave del wifi").fetchSemanticsNodes().isEmpty())
        assertTrue(rule.onAllNodesWithTag("inicio-finanzas").fetchSemanticsNodes().isEmpty())
        rule.onNodeWithTag("inicio-protegido").performClick()
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithText("Clave del wifi").fetchSemanticsNodes().isEmpty())
        Biometrics.succeed = true
        rule.onNodeWithTag("inicio-protegido").performClick()
        rule.waitForIdle()
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Clave del wifi"))
        rule.onNodeWithText("Clave del wifi").assertExists()
        assertTrue(rule.onAllNodesWithTag("inicio-protegido").fetchSemanticsNodes().isEmpty())
    }

    @Test fun barraAnadirAbreQueQuieresAnadir() {
        val store = abrir()
        rule.onNodeWithTag("barra-anadir").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("¿Qué quieres añadir?").assertExists()
        rule.onNodeWithTag("rapido-note").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("nota-titulo").assertExists()
        // Volver desde la nota lleva al Inicio (no a la lista de opciones).
        rule.onNodeWithContentDescription("Volver").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("barra-inferior").assertExists()
        assertTrue(store.data.value.notes.isEmpty())
    }

    @Test fun pestanasDeEsmeraldaYTerracota() {
        val store = Store().apply { setTheme("emerald"); addTask("Hecha", Format.today().toString()) }
        abrir(store)
        rule.onNodeWithTag("pestana-stats").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("estadisticas-tareas").assertExists()
        rule.onNodeWithText("Tareas de esta semana").assertExists()
        rule.onNodeWithContentDescription("Volver").performClick()
        rule.waitForIdle()
        rule.runOnIdle { store.setTheme("terracotta") }
        rule.waitForIdle()
        rule.onNodeWithTag("pestana-modules").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("acceso-area.agenda").assertExists()
        // 10-dic (plan 3.6): la barra de pestañas sigue debajo y ocupa su sitio; la tarjeta puede quedar más abajo.
        scrollTo("modulos-gestionar")
        rule.onNodeWithTag("modulos-gestionar").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Desactivar un módulo lo oculta, pero nunca borra su información.").assertExists()
    }

    @Test fun pestanasDeSalvia() {
        abrir()
        rule.onNodeWithContentDescription("Mi mente").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Vaciar mi mente").assertExists()
        rule.onNodeWithContentDescription("Volver").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Más").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("avisos").assertExists()
    }

    @Test fun personalizarDesdeElInicio() {
        abrir()
        scrollTo("inicio-personalizar")
        rule.onNodeWithTag("inicio-personalizar").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("modo-sencillo").assertExists()
    }

    @Test fun losSieteTemasDibujanElInicio() {
        val store = Store().apply {
            addTask("Renovar el seguro", Format.today().toString())
            saveCountdown(CountdownEvent("", "Viaje", "", Format.today().plus(20, DateTimeUnit.DAY).toString(), pinned = true))
            addMovement(4590, false, "Comida", "", Format.today().toString())
        }
        abrir(store)
        listOf("classic", "sage", "terracotta", "emerald", "amethyst", "blue", "neon").forEach { key ->
            rule.runOnIdle { store.setTheme(key) }
            rule.waitForIdle()
            rule.onNodeWithTag("saludo").assertExists()
            rule.onNodeWithTag("barra-anadir").assertExists()
            HomeLogic.tabs(com.allthis.core.designsystem.theme.AppThemes.byKey(key).layout).filter { it != HomeLogic.TAB_ADD }
                .forEach { rule.onNodeWithTag("pestana-$it").assertExists() }
        }
    }
}
