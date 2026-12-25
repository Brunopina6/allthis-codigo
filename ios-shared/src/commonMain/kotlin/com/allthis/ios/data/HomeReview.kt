package com.allthis.ios.data

import com.allthis.core.common.modules.HomeTile
import com.allthis.core.common.modules.NodeTree
import com.allthis.core.designsystem.theme.HomeLayout
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * Lógica del Inicio portada de Android (`feature-dashboard`: `DashboardScreen`, `ThemedHome`, `HomeParts`, `HubScreens` y la
 * barra de `app/navigation`), sin Compose para poder probarla. Solo lee los datos que recibe: el Inicio le pasa los datos ya sin
 * las secciones protegidas y cerradas ([NodeLock.mask]), así que nada protegido llega aquí. Nunca usa registros de salud.
 */
object HomeLogic {
    /** Saludo según la hora, con los tramos de Android (6–12 días, 13–20 tardes, el resto noches). */
    fun greeting(hour: Int): String = when (hour) { in 6..12 -> "Buenos días"; in 13..20 -> "Buenas tardes"; else -> "Buenas noches" }

    /** Saludo con el nombre de pila (Android usa la primera palabra del nombre de Ajustes › Tu perfil). */
    fun hello(name: String, hour: Int): String {
        // Cualquier espacio (también un salto de línea o un tabulador pegados desde otra app) separa el nombre de pila.
        val first = name.trim().split(Regex("\\s+")).first()
        return if (first.isBlank()) greeting(hour) else "${greeting(hour)}, $first"
    }

    /** Tareas sin hacer para hoy o ya vencidas (como `GreetingCard` y `SageStats` de Android). */
    fun pendingToday(tasks: List<TaskItem>, todayIso: String): Int = tasks.count { !it.done && it.due != null && it.due <= todayIso }

    private fun eventKey(e: CountdownEvent, now: LocalDateTime) = Countdowns.next(e, now).toString() + (e.time ?: "")

    /** Cuentas atrás que aún no han pasado, de la más próxima a la más lejana (las que se repiten cuentan su siguiente fecha). */
    fun upcoming(events: List<CountdownEvent>, now: LocalDateTime): List<CountdownEvent> =
        events.filterNot { Countdowns.isPast(it, now) }.sortedBy { eventKey(it, now) }

    /**
     * Cuentas atrás de la tarjeta «Próximos eventos»: las destacadas (como mucho 2, igual que las cuentas destacadas de Android)
     * o, si no hay ninguna, la más próxima.
     *
     * [heroEventId] (10-dic): la cuenta atrás que ya sale en la cápsula grande del Inicio ([important]); no se repite aquí. Si era
     * la única destacada, no se pone otra en su lugar: las demás van en la lista de abajo ([upcomingRows]) y en «Ver todos».
     */
    fun featured(events: List<CountdownEvent>, now: LocalDateTime, heroEventId: String? = null): List<CountdownEvent> {
        val up = upcoming(events, now)
        val pinned = up.filter { it.pinned }
        if (heroEventId != null && pinned.any { it.id == heroEventId }) return pinned.filter { it.id != heroEventId }.take(2)
        return pinned.take(2).ifEmpty { up.filter { it.id != heroEventId }.take(1) }
    }

    /**
     * Lista «Próximos eventos» de Android (`UpcomingCard`): las 4 cuentas atrás más próximas. En el iPhone no se repiten las
     * que ya salen arriba como tarjeta grande ([featured]) ni la de la cápsula grande ([heroEventId]).
     */
    fun upcomingRows(events: List<CountdownEvent>, now: LocalDateTime, limit: Int = 4, heroEventId: String? = null): List<CountdownEvent> {
        val shown = featured(events, now, heroEventId).map { it.id }.toSet() + listOfNotNull(heroEventId)
        return upcoming(events, now).filter { it.id !in shown }.take(limit)
    }

    // ── Lo más importante: la cápsula grande del Inicio (10-dic) ──

    /**
     * Lo que sale en la cápsula grande del Inicio: una cuenta atrás o una tarea destacadas («Lo más importante»). [date] es la fecha
     * que cuenta (la siguiente de una cuenta atrás que se repite; la de la tarea, que al completarse ya pasa a su siguiente fecha),
     * [days] los días de calendario que faltan (negativo si la tarea está vencida), [remaining] lo que falta en palabras y [whenText]
     * la fecha. Solo uno de [eventId] y [taskId] tiene valor.
     */
    data class Important(
        val title: String,
        val date: LocalDate,
        val time: String?,
        val days: Int,
        val progress: Float,
        val remaining: String,
        val whenText: String,
        val eventId: String? = null,
        val taskId: String? = null,
        /** Claves de icono y color de la cuenta atrás (las tareas usan el icono de tareas y los colores del tema). */
        val icon: String = "event",
        val color: String = "sage",
    ) {
        val isTask: Boolean get() = taskId != null
    }

    /** Cápsula de una tarea: la misma regla que las demás ([NextDay.progress]). Sin hora, llena desde que empieza su día. Vacía si no tiene fecha. */
    @OptIn(ExperimentalTime::class)
    fun taskProgress(t: TaskItem, now: LocalDateTime, tz: TimeZone = TimeZone.currentSystemDefault()): Float {
        val due = isoDate(t.due) ?: return 0f
        val at = LocalDateTime(due, HourMin.parse(t.time) ?: LocalTime(0, 0))
        return NextDay.fill(at.toInstant(tz).toEpochMilliseconds(), now.toInstant(tz).toEpochMilliseconds())
    }

    /** Lo que falta para una tarea: «Vencida», «Hoy», «Mañana» o «En N días». */
    fun taskRemaining(t: TaskItem, today: LocalDate): String {
        val due = isoDate(t.due) ?: return ""
        val d = today.daysUntil(due)
        return when { d < 0 -> "Vencida"; d == 0 -> "Hoy"; d == 1 -> "Mañana"; else -> "En $d días" }
    }

    /** Fecha de una tarea para la cápsula: «12 dic 2026 · 09:30 · Cada semana». */
    fun taskWhen(t: TaskItem): String =
        listOfNotNull(t.due?.let(Format::date), t.time, if (Repeat.isOn(t.repeat)) Repeat.label(t.repeat, t.every) else null).joinToString(" · ")

    /**
     * Tareas pendientes con fecha de hoy en adelante, de la más próxima a la más lejana (sección «Tareas con fecha» de «Ver todos»:
     * todo lo que lleva tiempo tiene su cápsula). Las vencidas están en Tareas › Vencidas. Con [withinDays], solo las que llegan en
     * esos días (pestaña «Próximos 30 días»).
     */
    fun datedTasks(tasks: List<TaskItem>, today: LocalDate, withinDays: Int? = null): List<TaskItem> =
        tasks.filter { t ->
            val d = if (t.done) null else isoDate(t.due)
            d != null && today.daysUntil(d).let { it >= 0 && (withinDays == null || it <= withinDays) }
        }.sortedWith(compareBy<TaskItem>({ it.due }, { it.time ?: "99" }, { -it.priority }, { it.title }))

    /**
     * Lo más importante para la cápsula grande del Inicio: entre las cuentas atrás destacadas que no han pasado y las tareas
     * destacadas sin hacer y con fecha, la de fecha más próxima (a igual fecha, la de hora más temprana, y lo que no lleva
     * hora al final del día; después, la cuenta atrás antes que la tarea y, por último, por título). Una tarea destacada vencida también cuenta (y gana: es lo primero que hay que hacer). Null si no hay ninguna
     * destacada: entonces la cápsula grande sigue siendo la de las tareas de hoy.
     */
    fun important(events: List<CountdownEvent>, tasks: List<TaskItem>, now: LocalDateTime, tz: TimeZone = TimeZone.currentSystemDefault()): Important? {
        val fromEvents = upcoming(events, now).filter { it.pinned }.mapNotNull { e ->
            val d = Countdowns.next(e, now) ?: return@mapNotNull null
            Important(e.title, d, e.time, now.date.daysUntil(d), Countdowns.progress(e, now, tz), Countdowns.remainingText(e, now, tz), Countdowns.whenText(e, now),
                eventId = e.id, icon = e.icon, color = e.color)
        }
        val fromTasks = tasks.filter { it.pinned && !it.done }.mapNotNull { t ->
            val d = isoDate(t.due) ?: return@mapNotNull null
            Important(t.title, d, t.time, now.date.daysUntil(d), taskProgress(t, now, tz), taskRemaining(t, now.date), taskWhen(t), taskId = t.id)
        }
        return (fromEvents + fromTasks).minWithOrNull(
            compareBy<Important>({ it.date }, { HourMin.parse(it.time)?.let(HourMin::text) ?: "99" }, { if (it.isTask) 1 else 0 }, { it.title.lowercase() }, { it.title }),
        )
    }

    /** Número grande de la cápsula y lo que va debajo: «Hoy», «1 día», «5 días» o, en una tarea vencida, «2 días tarde». */
    fun importantDays(i: Important): Pair<String, String> = when {
        i.days == 0 -> "Hoy" to ""
        i.days < 0 -> (-i.days).toString() to if (i.days == -1) "día tarde" else "días tarde"
        else -> i.days.toString() to if (i.days == 1) "día" else "días"
    }

    /** Días de calendario hasta la ocurrencia actual (negativo si ya pasó); null si la fecha no se entiende. */
    fun daysTo(e: CountdownEvent, now: LocalDateTime): Int? = Countdowns.next(e, now)?.let { now.date.daysUntil(it) }

    /** Resumen del día en una frase, como el saludo de Android: «2 cosas pendientes hoy · «Viaje» en 5 días». */
    fun summary(tasks: List<TaskItem>, events: List<CountdownEvent>, now: LocalDateTime): String {
        val pending = pendingToday(tasks, now.date.toString())
        val parts = mutableListOf(when (pending) { 0 -> "Nada pendiente para hoy"; 1 -> "1 cosa pendiente hoy"; else -> "$pending cosas pendientes hoy" })
        upcoming(events, now).firstOrNull()?.let { e ->
            val d = daysTo(e, now) ?: return@let
            parts += "«${e.title}» " + when (d) { 0 -> "es hoy"; 1 -> "es mañana"; else -> "en $d días" }
        }
        return parts.joinToString(" · ")
    }

    /** Filas de la tarjeta «Hoy» y cuáles están vencidas. */
    data class Agenda(val rows: List<TaskItem>, val overdue: Set<String>) {
        /**
         * Recordatorios (con campana) aparte de las tareas, como `TodayCard` de Android: los de hoy (y, en el iPhone, los sin
         * fecha), por hora. Un recordatorio vencido sigue con las tareas, marcado «Vencida», igual que en Android.
         */
        val reminders: List<TaskItem> get() = rows.filter { it.reminder && it.id !in overdue }.sortedWith(compareBy({ it.time ?: "99" }, { it.createdAt }))
        /** Tareas (con casilla) de la tarjeta «Hoy»: todo lo demás. */
        val taskRows: List<TaskItem> get() = rows.filter { !(it.reminder && it.id !in overdue) }
    }

    /**
     * «Hoy» de Android (`agendaRows`): lo vencido y sin hacer más lo de hoy (también lo ya hecho, tachado), primero lo pendiente.
     * En el iPhone, además, las tareas sin fecha sin hacer (o hechas hoy): las que se apuntan rápido desde el Inicio no llevan fecha.
     * Las que tienen fecha futura no salen: están en Tareas › Próximas.
     */
    fun agenda(tasks: List<TaskItem>, todayIso: String, dayOf: (Long) -> String = Format::dayOf): Agenda {
        val overdue = tasks.filter { !it.done && it.due != null && it.due < todayIso }
        val todays = tasks.filter { it.due == todayIso }
        val undated = tasks.filter { it.due == null && (!it.done || it.doneAt?.let(dayOf) == todayIso) }
        val rows = (overdue + todays + undated).distinctBy { it.id }
            .sortedWith(compareBy<TaskItem>({ it.done }, { it.due ?: "9999" }, { it.time ?: "99" }, { it.createdAt }))
        return Agenda(rows, overdue.map { it.id }.toSet())
    }

    /** Lo que se ve a la derecha de cada fila de «Hoy»: «Vencida», la hora, «Hoy» o nada (sin fecha). */
    fun agendaTime(t: TaskItem, overdue: Boolean, todayIso: String): String? = when {
        overdue -> "Vencida"
        t.time != null && t.due == todayIso -> t.time
        t.due == todayIso -> "Hoy"
        else -> null
    }

    /** Elemento de «Necesita tu atención» (campana del Inicio de Android). */
    data class Attention(val title: String, val subtitle: String, val eventId: String? = null, val isTask: Boolean = false)

    /**
     * «Necesita tu atención» de Android: cuentas atrás que llegan hoy o mañana, las que acaban de llegar y las tareas vencidas.
     * En el iPhone una cuenta atrás que ya pasó queda en «Completados», así que «Ha llegado el momento» solo sale el mismo día.
     */
    fun attention(events: List<CountdownEvent>, tasks: List<TaskItem>, now: LocalDateTime): List<Attention> {
        val out = mutableListOf<Attention>()
        val today = now.date.toString()
        events.filter { Countdowns.isPast(it, now) && daysTo(it, now) == 0 }.forEach { out += Attention(it.title, "Ha llegado el momento", eventId = it.id) }
        upcoming(events, now).filter { (daysTo(it, now) ?: 99) in 0..1 }.forEach { e ->
            out += Attention(e.title, if (daysTo(e, now) == 0) "Hoy" else "Mañana", eventId = e.id)
        }
        tasks.filter { !it.done && it.due != null && it.due < today }.sortedBy { it.due }.forEach { out += Attention(it.title, "Tarea vencida", isTask = true) }
        return out
    }

    /** Resumen de finanzas del mes (`FinanceGlance` de Android). */
    data class FinanceGlance(
        val spentCents: Long, val sentence: String?, val budget: BudgetState?, val toReview: Int,
        /** Previsión del mes (9-dic): «Si sigues así acabarás el mes gastando…» y «Te quedan unos … al día». Es una estimación. */
        val forecast: List<String> = emptyList(),
    ) {
        /** Nombre del presupuesto más gastado («Gasto total» si es el de todo el gasto). */
        val budgetName: String? get() = budget?.let { if (it.category == Budgets.ALL) "Gasto total" else it.category }
    }

    /**
     * Gasto neto del mes (sin transferencias, anulados ni duplicados, con devoluciones restadas), la primera frase de
     * «Cómo vas», el presupuesto más gastado y lo que está por revisar. Null si no hay movimientos ni presupuestos (como Android)
     * o si Finanzas está apagado o protegido.
     */
    fun finance(d: AppData, today: LocalDate, financeHidden: Boolean = false): FinanceGlance? {
        if (financeHidden || com.allthis.core.common.modules.ModuleIds.FINANCES in d.disabledModules) return null
        val budgets = d.records.filter { it.kind == "budget" && (it.amountCents ?: 0) > 0 }
        if (d.movements.isEmpty() && budgets.isEmpty()) return null
        val spent = FinMath.totals(d.movements, LocalDate(today.year, today.month, 1), today).netExpenses
        val worst = Budgets.states(d.records, d.movements, today.year, today.month.ordinal + 1).maxByOrNull { it.percent }
        val review = d.movements.count { it.status == MoveKind.REVIEW } + d.heldMovements.count { it.status == MoveKind.DUPLICATE }
        return FinanceGlance(spent, FinMath.summary(d.movements, today).firstOrNull(), worst, review, Forecast.sentences(Forecast.build(d, today)))
    }

    /**
     * Saldo del mes de la cifra «Este mes» del Inicio: ingresos menos gasto neto de todo el mes (también lo apuntado con fecha
     * posterior a hoy), con las reglas de Finanzas ([FinMath.totals]): las transferencias propias, los anulados y los duplicados
     * no cuentan, y las devoluciones restan del gasto. Antes se sumaba todo, también lo que no cuenta.
     */
    fun monthBalance(movements: List<Movement>, today: LocalDate): Long {
        val first = LocalDate(today.year, today.month, 1)
        val last = first.plus(1, DateTimeUnit.MONTH).plus(-1, DateTimeUnit.DAY)
        return FinMath.totals(movements, first, last).savings
    }

    /** ¿No hay nada que enseñar? (el Inicio vacío de Android ofrece crear la primera cuenta atrás o ver ejemplos). */
    fun isEmpty(d: AppData, lockedNodes: Set<String>): Boolean =
        lockedNodes.isEmpty() && d.tasks.isEmpty() && d.events.isEmpty() && d.notes.isEmpty() && d.movements.isEmpty() && d.pages.isEmpty()

    /** Nombre corto del acceso, como `tileLabel` de Android (para que quepa en la baldosa). */
    fun tileLabel(t: HomeTile): String = when (t.id) {
        "area.ai" -> "IA"
        "area.automations" -> "Automatizar"
        "area.tools" -> "Herramientas"
        "agenda.reminders" -> "Recordatorios"
        "shopping.list" -> "Compra"
        "tools.qr" -> "Lector QR"
        "tools.qrgen" -> "Crear QR"
        "tools.calc" -> "Calculadora"
        "tools.timers" -> "Temporizador"
        "agenda.lasttime" -> "Última vez"
        "agenda.errands" -> "Gestiones"
        "agenda.daily" -> "Resumen"
        else -> t.node.name
    }

    // ── Barra inferior (app/navigation de Android) ──

    const val TAB_HOME = "home"
    const val TAB_CALENDAR = "calendar"
    const val TAB_AGENDA = "agenda"
    const val TAB_MODULES = "modules"
    const val TAB_NOTES = "notes"
    const val TAB_TASKS = "tasks"
    const val TAB_STATS = "stats"
    const val TAB_PROFILE = "profile"
    const val TAB_MIND = "mind"
    const val TAB_MORE = "more"
    const val TAB_COUNTDOWNS = "countdowns"
    /** Hueco del botón «+» central. */
    const val TAB_ADD = "add"

    fun tabLabel(key: String): String = when (key) {
        TAB_HOME -> "Inicio"; TAB_CALENDAR -> "Calendario"; TAB_AGENDA -> "Agenda"; TAB_MODULES -> "Módulos"; TAB_NOTES -> "Notas"
        TAB_TASKS -> "Tareas"; TAB_STATS -> "Estadísticas"; TAB_PROFILE -> "Perfil"; TAB_MIND -> "Mi mente"; TAB_MORE -> "Más"
        TAB_COUNTDOWNS -> "Cuentas"; else -> "Añadir"
    }

    /**
     * Pestañas de cada tema, como `tabsFor` (temas nuevos) y la barra del Clásico de Android. En el iPhone el «+» va siempre en el
     * centro (en Android, los temas sin «+» en la barra lo llevan en la cabecera; aquí el «+» de la cabecera crea una nota).
     */
    fun tabs(layout: HomeLayout): List<String> {
        val list = when (layout) {
            HomeLayout.SAGE -> listOf(TAB_HOME, TAB_AGENDA, TAB_MIND, TAB_MORE)
            HomeLayout.TERRACOTTA -> listOf(TAB_HOME, TAB_AGENDA, TAB_MODULES, TAB_NOTES, TAB_PROFILE)
            HomeLayout.EMERALD -> listOf(TAB_HOME, TAB_AGENDA, TAB_MODULES, TAB_STATS, TAB_PROFILE)
            HomeLayout.AMETHYST, HomeLayout.BLUE, HomeLayout.NEON -> listOf(TAB_HOME, TAB_AGENDA, TAB_MODULES, TAB_TASKS, TAB_PROFILE)
            HomeLayout.CLASSIC -> listOf(TAB_HOME, TAB_CALENDAR, TAB_COUNTDOWNS, TAB_PROFILE)
        }
        val mid = list.size / 2
        return list.take(mid) + TAB_ADD + list.drop(mid)
    }

    // ── «¿Qué quieres añadir?» (QuickAddSheet de Android) ──

    /** Opción del «+»: [key] dice a qué pantalla lleva; [node] es su apartado (si su módulo está apagado, no sale). */
    data class AddOption(val key: String, val label: String, val sub: String, val node: String)

    val addOptions: List<AddOption> = listOf(
        AddOption("countdown", "Cuenta atrás", "Un acontecimiento con cápsula", "agenda.countdown"),
        AddOption("task", "Tarea o recordatorio", "Con hora y aviso opcional", "agenda.reminders"),
        AddOption("note", "Nota", "Ideas, listas o cualquier cosa", "mind.notes"),
        AddOption("inbox", "Vaciar mi mente", "Escribe o dicta todo lo pendiente", "mind.inbox"),
        AddOption("money", "Gasto o ingreso", "Anótalo en tus finanzas", "finance.main"),
        AddOption("shopping", "A la lista de la compra", "Lo que te falta en casa", "shopping.list"),
        AddOption("refuel", "Repostaje o recarga", "En tu garaje y en Finanzas", "garage.vehicles"),
        AddOption("scan", "Escanear documento", "Contratos, tickets, facturas… a PDF", "files.scanner"),
        AddOption("qr", "Leer código QR", "Ver su contenido antes de abrir nada", "tools.qr"),
        AddOption("timer", "Temporizador", "Cocina, lavadora, pomodoro…", "tools.timers"),
    )

    /** Opciones que se ofrecen: las de Android, sin las de módulos apagados en Ajustes › Módulos (no se borra nada). */
    fun addOptionsFor(disabledModules: List<String>): List<AddOption> =
        addOptions.filter { o -> NodeTree.byId(o.node)?.moduleId?.let { it !in disabledModules } ?: true }

    // ── «Estadísticas» (StatsScreen de Android) ──

    /** Semana de lunes a domingo con hechas y total de tareas por día (por su fecha). */
    data class Week(val days: List<LocalDate>, val done: List<Int>, val total: List<Int>, val overdue: Int) {
        val doneSum: Int get() = done.sum()
        val totalSum: Int get() = total.sum()
    }

    fun week(tasks: List<TaskItem>, today: LocalDate): Week {
        val monday = today.plus(-today.dayOfWeek.ordinal, DateTimeUnit.DAY)
        val days = (0..6).map { monday.plus(it, DateTimeUnit.DAY) }
        val byDay = days.map { d -> tasks.filter { it.due == d.toString() } }
        val iso = today.toString()
        return Week(days, byDay.map { l -> l.count { it.done } }, byDay.map { it.size }, tasks.count { !it.done && it.due != null && it.due < iso })
    }

    private val dayNames = listOf("Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado", "Domingo")

    /**
     * Lo que lee VoiceOver de cada barra de la semana: el día entero (antes, «L: 1 de 3», que no se entiende hablado) y qué se cuenta.
     */
    fun dayBarDescription(day: LocalDate, done: Int, total: Int, isToday: Boolean): String {
        val name = dayNames[day.dayOfWeek.ordinal] + if (isToday) " (hoy)" else ""
        return when (total) {
            0 -> "$name: sin tareas"
            1 -> "$name: ${if (done == 1) "1 tarea, hecha" else "1 tarea, sin hacer"}"
            else -> "$name: $done de $total tareas hechas"
        }
    }

    /** Cuentas atrás activas, las que llegan en 30 días y la próxima. */
    data class CountdownStats(val active: Int, val soon: Int, val next: CountdownEvent?, val nextDays: Int?)

    fun countdownStats(events: List<CountdownEvent>, now: LocalDateTime): CountdownStats {
        val up = upcoming(events, now)
        val next = up.firstOrNull()
        return CountdownStats(up.size, up.count { (daysTo(it, now) ?: 99) in 0..30 }, next, next?.let { daysTo(it, now) })
    }

    fun inDays(d: Int): String = when (d) { 0 -> "hoy"; 1 -> "mañana"; else -> "en $d días" }
}
