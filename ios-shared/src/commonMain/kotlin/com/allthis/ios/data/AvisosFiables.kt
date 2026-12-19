package com.allthis.ios.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.plus

// Agenda: avisos fiables (plan 3.2, 10-dic). Lógica pura y comprobable: avisos que iOS repite solo, cupo real de 64, aviso de
// seguridad, recálculo, «Dejar de insistir», alarmas de AlarmKit (qué va como alarma; lo nativo, detrás de [SystemAlarms]) y el
// aviso de mantenimiento por km. Lo que de verdad hace iOS está en iosMain (NotifierIos.kt, AlarmsIos.kt) y en
// iosApp/AllThis/AppleAlarms.swift; en las pruebas, los dobles de desktopMain.

/**
 * Regla de un aviso que iOS repite solo (`UNCalendarNotificationTrigger` con `repeats = true`): cada día a [hour]:[minute] o, con
 * [weekday] (1 = lunes … 7 = domingo, como ISO), cada semana ese día. Cuenta como un solo aviso en el tope de 64
 * ([foro de Apple](https://developer.apple.com/forums/thread/106829)).
 */
data class RepeatRule(val hour: Int, val minute: Int, val weekday: Int? = null) {
    /** Parte del identificador del aviso: «0800» o «0800.d1». */
    val key: String get() = hour.toString().padStart(2, '0') + minute.toString().padStart(2, '0') + (weekday?.let { ".d$it" } ?: "")

    /** Próxima vez que suena después de [now]. */
    fun next(now: LocalDateTime): LocalDateTime {
        val t = LocalTime(hour.coerceIn(0, 23), minute.coerceIn(0, 59))
        for (i in 0..7) {
            val day = now.date.plus(i, DateTimeUnit.DAY)
            if (weekday != null && weekdayOf(day) != weekday) continue
            val at = LocalDateTime(day, t)
            if (at > now) return at
        }
        return LocalDateTime(now.date.plus(7, DateTimeUnit.DAY), t)
    }

    /**
     * La misma regla fuera de las horas de descanso ([Quiet.shift]): la hora y, si el descanso pasa de la medianoche, también el
     * día de la semana (una toma de los lunes a las 23:30 con descanso de 23 a 7 pasa a los martes a las 7:00).
     */
    fun outsideQuiet(d: AppData): RepeatRule {
        if (!d.quietOn) return this
        // Una semana de referencia que empieza en lunes (1-ene-2024 fue lunes).
        val day = LocalDate(2024, 1, 1).plus((weekday ?: 1) - 1, DateTimeUnit.DAY)
        val s = Quiet.shift(LocalDateTime(day, LocalTime(hour, minute)), d.quietFrom, d.quietTo)
        return RepeatRule(s.hour, s.minute, if (weekday == null) null else weekdayOf(s.date))
    }

    companion object {
        fun weekdayOf(day: LocalDate): Int = day.dayOfWeek.ordinal + 1
    }
}

/** Tomas y rutinas con avisos que se repiten solos (plan 3.2 b). */
internal object RepeatingReminders {
    /** ¿La toma va con avisos repetitivos? Solo sin fecha de fin y si el tratamiento ya ha empezado (si no, avisaría antes de tiempo). */
    fun doseRepeats(r: Rec, today: LocalDate): Boolean {
        if (!r.endDate.isNullOrBlank()) return false
        val start = Days.parse(r.date)
        return (start == null || start <= today) && Doses.times(r).isNotEmpty()
    }

    /** Una regla diaria por hora de toma, ya fuera del descanso, con su próxima vez. */
    fun doses(d: AppData, r: Rec, now: LocalDateTime): List<Pair<RepeatRule, LocalDateTime>> =
        Doses.times(r).map { RepeatRule(it.hour, it.minute).outsideQuiet(d) }.distinct().map { it to it.next(now) }

    /** Días de la semana (1–7) en que toca la rutina, según [RoutineDays.options]. */
    fun routineWeekdays(r: Rec): List<Int> {
        val monday = LocalDate(2024, 1, 1)
        return (0..6).map { monday.plus(it, DateTimeUnit.DAY) }.filter { RoutineDays.isDue(r, it) }.map { RepeatRule.weekdayOf(it) }
    }

    /**
     * ¿La rutina va con avisos repetitivos? Sí, salvo que hoy toque, ya esté hecha y su hora de hoy no haya pasado: entonces iOS la
     * avisaría hoy igual, y se mantiene el bucle de 3 días con avisos sueltos (que se salta lo ya hecho).
     */
    fun routineRepeats(d: AppData, r: Rec, t: LocalTime, now: LocalDateTime): Boolean {
        val today = now.date
        if (routineWeekdays(r).isEmpty()) return false
        val doneToday = RoutineDays.isDue(r, today) && today.toString() in r.history
        if (!doneToday) return true
        val at = if (d.quietOn) Quiet.shift(LocalDateTime(today, t), d.quietFrom, d.quietTo) else LocalDateTime(today, t)
        return at <= now
    }

    /** Todos los días: una regla diaria; si no, una semanal por día. Ya fuera del descanso. */
    fun routines(d: AppData, r: Rec, t: LocalTime, now: LocalDateTime): List<Pair<RepeatRule, LocalDateTime>> {
        val days = routineWeekdays(r)
        val rules = if (days.size == 7) listOf(RepeatRule(t.hour, t.minute)) else days.map { RepeatRule(t.hour, t.minute, it) }
        return rules.map { it.outsideQuiet(d) }.distinct().map { it to it.next(now) }
    }
}

/**
 * El plan con lo que no cupo ([cut]; de ellos, [cutFixed] no entran aunque se abra AllThis), la hora del primer aviso suelto que no
 * cupo ([cutAt]) y cuándo se acaban los avisos sueltos de algo que sigue ([dryAt]).
 */
internal data class PlanResult(val list: List<PlannedReminder>, val cutAt: LocalDateTime?, val dryAt: LocalDateTime?, val cut: Int, val cutFixed: Int = 0)

/**
 * Cupo real de avisos (plan 3.2 b): iOS guarda 64 pendientes por app y, si se pasan, se queda con los últimos añadidos
 * ([foro de Apple](https://developer.apple.com/forums/thread/860039)). Dentro de LiveContainer pueden contar los de otras apps
 * invitadas. Se reserva uno para el aviso de seguridad ([Watchdog]).
 */
object ReminderQuota {
    internal const val TOTAL = 64
    /** Si iOS no dice cuántos hay de otras apps: un cupo prudente de 48 en total (47 + el de seguridad). */
    internal const val FALLBACK = 48

    /** Avisos que puede llevar el plan (sin el de seguridad). */
    fun slots(others: Int?): Int = if (others == null) FALLBACK - 1 else (TOTAL - others.coerceAtLeast(0) - 1).coerceAtLeast(0)
}

/**
 * Aviso de seguridad «Abre AllThis…» (plan 3.2 b): AllThis no puede programar más avisos con la app cerrada (y dentro de
 * LiveContainer, tampoco despertarse). Llega cuando se acaban los avisos sueltos de algo que sigue (5 min después del último) o a la
 * hora del primer aviso suelto que no cupo en el cupo, nunca antes de 15 min desde ahora. Si no hace falta, no se programa. Los
 * avisos por lugar o repetitivos que no caben no lo adelantan: abrir AllThis no los programaría ([TickStatus.cutFixed]).
 */
object Watchdog {
    internal const val ID = "allthis.watchdog"

    internal fun reminder(r: PlanResult, d: AppData, now: LocalDateTime): PlannedReminder? {
        val dry = r.dryAt?.let { HourMin.plusMinutes(it, 5) }
        val at0 = listOfNotNull(r.cutAt, dry).minOrNull() ?: return null
        var at = maxOf(at0, HourMin.plusMinutes(now, 15))
        if (d.quietOn) at = Quiet.shift(at, d.quietFrom, d.quietTo)
        val body = if (r.cutAt != null && (dry == null || r.cutAt <= dry))
            "iOS solo guarda unos pocos avisos por adelantado. Abre AllThis para programar los siguientes."
        else "Abre AllThis para que sigan llegando los avisos de tus tomas y rutinas."
        return PlannedReminder(ID, "Abre AllThis", body, at)
    }
}

/** Lo último que se programó: para la tarjeta «Que los avisos lleguen» y el registro técnico. Solo cifras y horas. */
data class TickStatus(
    val others: Int? = null,
    val slots: Int = 0,
    val planned: Int = 0,
    val repeating: Int = 0,
    val cut: Int = 0,
    val watchdogAt: LocalDateTime? = null,
    val alarms: Int = 0,
    val done: Boolean = false,
    /**
     * De [cut], los que no caben aunque se abra AllThis (avisos por lugar o que se repiten solos, que van antes que los sueltos): no
     * llevan aviso de seguridad, porque abrir la app no los programa. Revisión del 10-dic.
     */
    val cutFixed: Int = 0,
    /** Hora (ms) de cada aviso programado; null en los que siguen pendientes siempre (por lugar o que se repiten solos). */
    val times: List<Long?> = emptyList(),
) {
    /** Los que faltan por llegar a la hora [now]: el único número de «Programados», que baja al pasar la hora de cada uno. */
    fun pending(now: Long): Int = times.count { it == null || it > now }

    /** Cuándo cambia ese número. */
    fun nextChange(now: Long): Long? = times.filterNotNull().filter { it > now }.minOrNull()
}

/**
 * Recálculo de los avisos (`planTick` del plan 3.2 b): al cambiar los datos, al volver a primer plano, al cambiar la hora o la zona
 * horaria y tras pulsar un botón de un aviso. Pregunta a iOS cuántos avisos hay de otras apps, calcula el plan con el cupo real,
 * añade el aviso de seguridad y marca qué va como alarma.
 */
object ReminderTick {
    private val _status = MutableStateFlow(TickStatus())
    val status: StateFlow<TickStatus> = _status

    internal data class Built(val list: List<PlannedReminder>, val status: TickStatus)

    internal fun build(d: AppData, now: LocalDateTime, others: Int?, alarmsAllowed: Boolean): Built {
        val slots = ReminderQuota.slots(others)
        val r = ReminderPlan.planFull(d, now, slots)
        val wd = Watchdog.reminder(r, d, now)
        val list = AlarmPlan.mark(r.list + listOfNotNull(wd), now, alarmsAllowed)
        return Built(list, TickStatus(others, slots, r.list.size, r.list.count { it.repeat != null }, r.cut, wd?.at, list.count { it.alarm }, true, r.cutFixed,
            r.list.map { if (it.repeat != null || it.place != null) null else Time.millis(it.at) }))
    }

    /** ¿Pueden ir alarmas de AlarmKit ahora? Ajuste encendido, el modo lo permite y el permiso ya está dado. */
    fun alarmsAllowed(d: AppData): Boolean = d.realAlarmsOn && runCatching {
        val auth = SystemAlarms.authorization()
        auth == AlarmAuth.AUTHORIZED && AlarmSupport.status(HostEnv.info(), SystemAlarms.available(), auth).usable
    }.getOrDefault(false)

    /**
     * Calcula y programa. Con [sync] (la de la pantalla) solo si el plan cambió (o con [force]); sin ella (botón de un aviso con la app
     * cerrada), siempre. La respuesta de iOS llega en el hilo principal, y ahí se actualiza [status].
     */
    fun run(d: AppData, now: LocalDateTime, sync: ReminderSync?, force: Boolean = false) {
        Notifier.otherPending { others ->
            val b = build(d, now, others, alarmsAllowed(d))
            _status.value = b.status
            DeliveryLog.check()
            val sent = if (sync != null) sync.apply(b.list, force) else { ReminderDelivery.send(b.list); true }
            if (sent) runCatching { DeliveryLog.onPlanned(b.list, Time.millis(now)) }
            if (sent) TechLog.event("avisos", "programados", "n=${b.status.planned} rep=${b.status.repeating} ajenos=${others ?: "?"} fuera=${b.status.cut} alarmas=${b.status.alarms}")
        }
    }

    /** «Reprogramar todos los avisos» de Diagnóstico: siempre, y dice cuántos ha aceptado iOS de verdad. */
    fun runChecked(d: AppData, now: LocalDateTime, onResult: (planned: Int, accepted: Int, rejected: Int) -> Unit) {
        Notifier.otherPending { others ->
            val b = build(d, now, others, alarmsAllowed(d))
            _status.value = b.status
            runCatching { DeliveryLog.onPlanned(b.list, Time.millis(now)) }
            ReminderDelivery.sendChecked(b.list) { ok, bad -> onResult(b.list.size, ok, bad) }
        }
    }

    /** Texto del cupo para la tarjeta «Que los avisos lleguen» (solo cifras). */
    fun quotaText(t: TickStatus, now: Long = Store.now()): String {
        val others = t.others?.let { "$it de otras apps" } ?: "iOS no dijo cuántos hay de otras apps: se deja margen"
        val loose = t.cut - t.cutFixed
        return "Programados ${t.pending(now)} de ${t.slots} posibles (iOS guarda ${ReminderQuota.TOTAL} por app; $others; uno se reserva para el aviso de seguridad). " +
            "${t.repeating} se repiten solos (tomas sin fecha de fin y rutinas)" +
            (if (loose > 0) "; $loose no caben ahora y entrarán al abrir AllThis cuando pasen los primeros." else ".") +
            (if (t.alarms > 0) " ${t.alarms} van también como alarma." else "")
    }

    /** Si hay avisos por lugar o repetitivos que no caben (abrir AllThis no lo arregla): cuántos y qué hacer. Null si no hay. */
    fun fixedCutText(t: TickStatus, liveContainer: Boolean): String? {
        if (t.cutFixed <= 0) return null
        return "${t.cutFixed} aviso${if (t.cutFixed == 1) "" else "s"} por lugar o que se repite${if (t.cutFixed == 1) "" else "n"} no cabe${if (t.cutFixed == 1) "" else "n"} " +
            "y no llegará${if (t.cutFixed == 1) "" else "n"} aunque abras AllThis. Para hacer sitio, apaga algún lugar o rutina" +
            (if (liveContainer) ", o quita avisos pendientes de otras apps de LiveContainer (comparten el cupo de ${ReminderQuota.TOTAL})." else ".")
    }

    internal fun reset() { _status.value = TickStatus(); ReminderDelivery.reset() }
}

/** Entrega del plan: primero las alarmas de AlarmKit y después los avisos (los ya confirmados como alarma, sin sonido). */
object ReminderDelivery {
    /** Lo que se manda a AlarmKit: id, título corto y la hora en segundos desde 1970 (zona horaria del iPhone). */
    internal fun specs(list: List<PlannedReminder>): List<AlarmSpec> = list.filter { it.alarm && it.place == null }.map { r ->
        AlarmSpec(r.id, "${r.title} · ${r.body}".take(AlarmPlan.TITLE_MAX), Time.millis(r.at) / 1000)
    }

    fun send(list: List<PlannedReminder>) = withAlarms(list) { Notifier.schedule(it) }

    fun sendChecked(list: List<PlannedReminder>, onResult: (accepted: Int, rejected: Int) -> Unit) = withAlarms(list) { Notifier.scheduleChecked(it, onResult) }

    /** Una entrega pendiente: el plan y qué hacer con él cuando AlarmKit conteste. */
    private class Op(val list: List<PlannedReminder>, val then: (List<PlannedReminder>) -> Unit)

    /**
     * Las entregas van **una tras otra** (revisión del 10-dic): si dos recálculos coinciden (volver a primer plano y el cambio de hora
     * que iOS guardaba, o el botón de un aviso con la app abierta), la segunda espera a que AlarmKit conteste la primera. Si no, las
     * dos verían la misma alarma como nueva y la pondrían dos veces (una se quedaría sin cancelar). Todo pasa en el hilo principal.
     */
    private val queue = ArrayDeque<Op>()
    private var running: Op? = null
    private var runningSince = 0L
    /** Si AlarmKit no contesta en este tiempo, esa entrega se da por perdida (sus avisos, con sonido) y se sigue con la siguiente. */
    internal const val STUCK_MS = 30_000L
    /** Reloj (ms); en las pruebas se cambia. */
    internal var clock: () -> Long = { Store.now() }

    private fun plain(list: List<PlannedReminder>) = list.map { if (it.alarm) it.copy(alarm = false) else it }

    /**
     * Llama a AlarmKit **siempre**, también con la lista vacía (así se cancelan las que ya no tocan o si se apagó el ajuste), y solo
     * deja `alarm = true` (aviso sin sonido) en las que AlarmKit confirmó. Si algo falla, todos van como avisos normales.
     */
    private fun withAlarms(list: List<PlannedReminder>, then: (List<PlannedReminder>) -> Unit) {
        queue.addLast(Op(list, then))
        val r = running
        if (r != null) {
            if (clock() - runningSince < STUCK_MS) return
            running = null
            TechLog.event("alarmas", "sin-respuesta")
            // 11-dic: también en Ajustes › Avisos ([ScheduleFailures]), solo si se habían pedido alarmas.
            specs(r.list).size.takeIf { it > 0 }?.let { runCatching { ScheduleFailures.record(ScheduleFailureKind.ALARMS, it) } }
            r.then(plain(r.list))
        }
        next()
    }

    private fun next() {
        val op = queue.removeFirstOrNull() ?: return
        running = op
        runningSince = clock()
        val wanted = specs(op.list)
        val ok = runCatching {
            SystemAlarms.sync(wanted) { confirmed ->
                // Llegó tarde (ya se siguió sin ella): su plan es más antiguo que el que ya se entregó.
                if (running !== op) return@sync
                running = null
                val set = confirmed.toSet()
                if (wanted.isNotEmpty() || confirmed.isNotEmpty()) TechLog.event("alarmas", "sync", "pedidas=${wanted.size} confirmadas=${set.size}")
                op.then(op.list.map { if (it.alarm && it.id !in set) it.copy(alarm = false) else it })
                next()
            }
        }.isSuccess
        if (!ok && running === op) {
            running = null
            if (wanted.isNotEmpty()) runCatching { ScheduleFailures.record(ScheduleFailureKind.ALARMS, wanted.size) }
            op.then(plain(op.list))
            next()
        }
    }

    internal fun reset() { queue.clear(); running = null; runningSince = 0L; clock = { Store.now() } }
}

// ───────────── Lugares (hueco 14, la parte que no depende de probarlo antes en el iPhone) ─────────────

/**
 * iOS vigila como mucho 20 regiones por app ([UNLocationNotificationTrigger](https://developer.apple.com/documentation/usernotifications/unlocationnotificationtrigger);
 * Apple no da la cifra exacta para los avisos, se usa la de Core Location). Antes, con más de 20 avisos por lugar, los que sobraban se
 * perdían sin decir nada.
 */
object PlaceGroups {
    internal const val MAX = 20

    /**
     * Con 20 o menos, igual que antes (cada aviso con sus botones). Con más, se juntan en uno los de un mismo sitio (mismo punto, radio y
     * «al llegar» o «al salir»); un sitio con un solo aviso lo conserva tal cual (con «Hecho» y «Posponer» si es de una tarea). Después,
     * los 20 primeros.
     */
    internal fun fit(list: List<PlannedReminder>): List<PlannedReminder> {
        if (list.size <= MAX) return list
        return list.groupBy { it.place }.values.map { g ->
            if (g.size == 1) g.single()
            else g.first().copy(id = g.first().id + ".grupo", body = g.joinToString("\n") { it.body }.take(BODY_MAX), category = null)
        }.take(MAX)
    }

    private const val BODY_MAX = 300

    /** Lo que se ve en Lugares: zonas que vigila iOS, avisos por lugar que hay y cuántas zonas no caben. */
    data class Watching(val regions: Int, val reminders: Int, val lost: Int)

    fun watching(d: AppData, now: LocalDateTime): Watching {
        val planned = ReminderPlan.planFull(d, now, ReminderPlan.MAX).list.filter { it.place != null }
        // Lo que se querría vigilar, como en [ReminderPlan.planFull]: los lugares activos y las tareas pendientes con lugar.
        val keys = d.places.filter { it.enabled }.flatMap { p ->
            listOfNotNull(if (p.onArrive) PlaceTrigger(p.lat, p.lon, p.radius, true) else null,
                if (p.onLeave && Places.body(p, d, true) != null) PlaceTrigger(p.lat, p.lon, p.radius, false) else null)
        } + (if (!d.remindersOn) emptyList() else d.tasks.filter { !it.done && it.placeId != null }.mapNotNull { t ->
            d.places.firstOrNull { it.id == t.placeId }?.let { PlaceTrigger(it.lat, it.lon, it.radius, !t.placeLeave) }
        })
        val regions = if (keys.size <= MAX) keys.size else keys.distinct().size
        return Watching(planned.size, keys.size, (regions - MAX).coerceAtLeast(0))
    }

    /** Texto para Lugares, o null si no hay ningún aviso por lugar. */
    fun watchingText(d: AppData, now: LocalDateTime): String? {
        val w = watching(d, now)
        if (w.reminders == 0) return null
        return "iOS vigila ${w.regions} de $MAX zonas como mucho." +
            (if (w.reminders > MAX) " Tienes ${w.reminders} avisos por lugar: los de un mismo sitio van juntos en uno." else "") +
            (if (w.lost > 0) " ${w.lost} zona${if (w.lost == 1) "" else "s"} no cabe${if (w.lost == 1) "" else "n"} y no avisará${if (w.lost == 1) "" else "n"}: pausa algún lugar." else "")
    }
}

// ───────────── Alarmas de verdad (AlarmKit) ─────────────

/** Una alarma de fecha fija para AlarmKit. [key]: el id del aviso de AllThis (sirve para no repetirla ni perderla). */
data class AlarmSpec(val key: String, val title: String, val epochSeconds: Long)

/** Permiso de alarmas de iOS ([UNAVAILABLE]: no hay AlarmKit, iOS anterior al 26). */
enum class AlarmAuth { UNAVAILABLE, NOT_DETERMINED, DENIED, AUTHORIZED }

/**
 * Alarmas de AlarmKit (iOS 26 o posterior). En el iPhone las pone el puente Swift (iosApp/AllThis/AppleAlarms.swift); en el
 * ordenador, un doble. Los [onResult] llegan en el hilo principal.
 */
expect object SystemAlarms {
    /** ¿Hay AlarmKit en este iPhone y en esta compilación? */
    fun available(): Boolean
    fun authorization(): AlarmAuth
    /**
     * Pide el permiso de alarmas. Antes comprueba que la app que de verdad se ejecuta declara `NSAlarmKitUsageDescription` (dentro de
     * LiveContainer, la de LiveContainer): si no, no lo pide (iOS cerraría la app). [onResult]: null si se concedió; si no, por qué.
     */
    fun requestPermission(onResult: (String?) -> Unit)
    /** Deja puestas exactamente [alarms] (las de AllThis; las demás no se tocan). [onResult]: las claves que quedaron puestas. */
    fun sync(alarms: List<AlarmSpec>, onResult: (List<String>) -> Unit)
}

/**
 * Qué va como alarma: las cuentas atrás con «Alarma» (sus avisos urgentes, `allthis.event.…`), los turnos con alarma y los temporizadores, de fecha fija. El
 * parquímetro también es urgente, pero sigue como aviso normal (lo dice Ajustes; revisión del 10-dic).
 */
object AlarmPlan {
    /** Como mucho, y solo en los próximos 30 días ([foro de Apple](https://developer.apple.com/forums/thread/825427)). */
    internal const val MAX_ALARMS = 20
    internal const val WINDOW_DAYS = 30
    internal const val TITLE_MAX = 60

    fun mark(list: List<PlannedReminder>, now: LocalDateTime, allowed: Boolean): List<PlannedReminder> {
        if (!allowed) return list.map { if (it.alarm) it.copy(alarm = false) else it }
        val until = LocalDateTime(now.date.plus(WINDOW_DAYS, DateTimeUnit.DAY), now.time)
        val ids = list.filter { r ->
            r.place == null && r.repeat == null && r.at > now && r.at <= until &&
                ((r.urgent && (r.id.startsWith(ReminderPlan.PREFIX + "event.") || r.id.startsWith(ReminderPlan.PREFIX + "shift."))) || r.id.startsWith(ReminderPlan.PREFIX + "timer."))
        }.sortedBy { it.at }.take(MAX_ALARMS).map { it.id }.toSet()
        return list.map { it.copy(alarm = it.id in ids) }
    }
}

/** Si se pueden usar las alarmas aquí y la explicación para Ajustes. */
data class AlarmStatus(val usable: Boolean, val text: String)

object AlarmSupport {
    /**
     * Modo (B), instalada directamente: siempre que haya iOS 26. Modo (A), dentro de LiveContainer: solo si LiveContainer declara
     * `NSAlarmKitUsageDescription` (la 3.8.0 no; la nightly 3.8.7 o posterior, sí). Si no, avisos normales y se explica.
     */
    fun status(h: HostInfo, available: Boolean, auth: AlarmAuth): AlarmStatus {
        val f = InstallModes.features(h).first { it.key == "alarmas" }
        val lc = h.mode == InstallMode.LIVECONTAINER
        return when {
            f.state == FeatureState.NO -> AlarmStatus(false, f.why + " Las cuentas atrás con «Alarma» y los temporizadores llegan como avisos normales.")
            !available || auth == AlarmAuth.UNAVAILABLE -> AlarmStatus(false,
                "Este iPhone no tiene AlarmKit (hace falta iOS 26 o posterior). Las cuentas atrás con «Alarma» y los temporizadores llegan como avisos normales.")
            auth == AlarmAuth.DENIED -> AlarmStatus(false,
                "No diste permiso para las alarmas. Actívalo en Ajustes del iPhone › " + (if (lc) "LiveContainer" else "AllThis") + " › Alarmas y vuelve aquí.")
            else -> AlarmStatus(true,
                "Las cuentas atrás con «Alarma» y los temporizadores suenan como el despertador: con el iPhone en silencio y a pantalla completa, " +
                    "con el botón «Parar» del sistema. Sin «Posponer» ni «Hecho» en la alarma (necesitan funciones que una firma gratuita no da). " +
                    "Como mucho $MAX_ALARMS_TEXT en los próximos 30 días; las demás, avisos normales." +
                    (if (lc) " El permiso aparece a nombre de LiveContainer." else ""))
        }
    }

    private const val MAX_ALARMS_TEXT = "20 alarmas"
}

/** Enciende o apaga «Alarmas de verdad». Al apagarlas, el siguiente recálculo quita las que había (se sincroniza con la lista vacía). */
fun Store.setRealAlarms(on: Boolean) = update { it.copy(realAlarmsOn = on).chose("alarmas", on) }

// ───────────── «Fix Local Notification»: aviso de prueba ─────────────

/** Lo que dice iOS del aviso de prueba: permiso, error al añadirlo, si está pendiente y cuántos avisos hay (de AllThis y ajenos). */
data class NotifyProbe(val permission: Boolean?, val error: String? = null, val pending: Boolean = false, val ours: Int = 0, val others: Int? = null)

/**
 * Comprobación de verdad de que los avisos llegan (plan 3.2 a). Dentro de LiveContainer, los avisos solo se registran a nombre de
 * LiveContainer si la app tiene activado «Fix Local Notification» (LiveContainer, TweakLoader/Notification.m); sin él, iOS los
 * rechaza o no los guarda.
 */
object NotifyCheck {
    /** Cómo se llama el ajuste en LiveContainer 3.8.0, en español y en inglés. */
    const val FIX = "«Corregir notificaciones locales» («Fix Local Notifications»)"
    const val FIX_STEPS = "En LiveContainer, mantén pulsada AllThis, entra en sus ajustes y activa $FIX. Después cierra AllThis del todo y vuelve a abrirla: solo se aplica al abrirla."

    /** Id del aviso de prueba: empieza por «allthis.» pero no lo gestiona el plan (no se borra al reprogramar). */
    internal const val TEST_ID = "allthis.prueba"
    internal const val SECONDS = 10
    /** Prueba de un minuto: se programa por hora de calendario, igual que una cuenta atrás. */
    internal const val MINUTE = 60

    /**
     * Identificadores propios de AllThis que gestiona el plan (se quitan y se vuelven a poner al reprogramar). Los demás avisos de
     * iOS, también los de otras apps dentro de LiveContainer, no se tocan nunca.
     */
    fun managed(id: String): Boolean = id.startsWith(ReminderPlan.PREFIX) && id != TEST_ID

    /** (todo bien, mensaje para la persona). */
    fun message(p: NotifyProbe, h: HostInfo, seconds: Int = SECONDS): Pair<Boolean, String> {
        val lc = h.mode == InstallMode.LIVECONTAINER
        val fix = FIX_STEPS
        return when {
            p.permission == false -> false to ("iOS no deja avisar a " + (if (lc) "LiveContainer" else "AllThis") + ": no te llegará ningún aviso. " +
                "Actívalo en Ajustes del iPhone › Notificaciones › " + (if (lc) "LiveContainer." else "AllThis."))
            p.permission == null -> false to "Todavía no has dado permiso para avisar. Activa «Avisos de AllThis» arriba."
            p.error != null && lc -> false to "iOS ha rechazado el aviso de prueba (${p.error}). $fix"
            p.error != null -> false to "iOS ha rechazado el aviso de prueba (${p.error}). Revisa el permiso en Ajustes del iPhone › Notificaciones › AllThis."
            !p.pending && lc -> false to "iOS no ha guardado el aviso de prueba. $fix"
            !p.pending -> false to "iOS no ha guardado el aviso de prueba. Revisa el permiso en Ajustes del iPhone › Notificaciones › AllThis."
            else -> true to ("iOS ha guardado el aviso de prueba: llegará en ${if (seconds == MINUTE) "un minuto" else "$seconds s"} (sal de AllThis o bloquea el iPhone para verlo). " +
                "Avisos de AllThis pendientes: ${p.ours}" + (p.others?.let { "; de otras apps: $it" } ?: "") + "." +
                (if (lc) " Si no llega, activa «Corregir notificaciones locales» («Fix Local Notifications») en los ajustes de AllThis dentro de LiveContainer." else ""))
        }
    }

    /** Texto del error de [Notifier.requestPermissionDetailed] para el interruptor de Ajustes. */
    fun permissionError(error: String, h: HostInfo): String =
        "iOS ha respondido con un error ($error) al pedir el permiso de avisos." +
            if (h.mode == InstallMode.LIVECONTAINER) " Dentro de LiveContainer suele ser porque está apagado ${FIX}. ${FIX_STEPS}"
            else " Vuelve a intentarlo o revisa Ajustes del iPhone › Notificaciones › AllThis."
}

// ───────────── «Dejar de insistir» ─────────────

/** Tareas que siguen insistiendo ahora (según los datos, no los avisos entregados: vale también tras abrir la app en frío). */
object Nagging {
    fun active(d: AppData, now: LocalDateTime): List<TaskItem> {
        if (!d.remindersOn) return emptyList()
        return d.tasks.filter { t ->
            if (t.done || !t.remind || !Tasks.nags(t)) return@filter false
            val at = Tasks.reminderAt(t, d.reminderHour) ?: return@filter false
            val every = t.nagMinutes ?: return@filter false
            // Ya avisó y aún le quedan insistencias por delante.
            at <= now && HourMin.plusMinutes(at, every * t.nagMax.coerceIn(1, 10)) > now
        }.sortedBy { Tasks.reminderAt(it, d.reminderHour) }
    }
}

/** «Dejar de insistir» desde la app: igual que el botón del aviso (sigue avisando a su hora, sin repetir). No borra nada. */
fun Store.stopNagging(taskId: String) {
    update { d -> d.copy(tasks = d.tasks.map { if (it.id == taskId) it.copy(nagPaused = true) else it }) }
    runCatching { Notifier.removeDelivered(NotificationActions.nagDeliveredIds(taskId)) }
}

// ───────────── Mantenimiento por km (hueco 15) ─────────────

/**
 * Como `checkKmDue` de Android (Phase5Repositories.kt): cuando los km del vehículo llegan a menos de [KM_MARGIN] del «próximo a los
 * X km» de un mantenimiento, un aviso único a +1 min. Se apunta en el propio mantenimiento ([Maintenance.kmAlertFor]) para no
 * repetirlo con ese mismo «próximo»; al hacer el mantenimiento, el «próximo» cambia y vuelve a vigilarse. La insignia de 1.000 km
 * sigue aparte ([GarageCalc.badge]).
 */
object KmDue {
    internal const val KM_MARGIN = 500.0

    /** Km del vehículo: el que tiene escrito o la lectura más alta (repostajes, trayectos, gastos y mantenimientos con km). */
    fun currentKm(v: Rec, d: AppData): Double? =
        (listOfNotNull(v.number) + KmPace.readings(v, d.records, d.maintenance).map { it.km }).filter { it > 0 }.maxOrNull()

    private fun vehicleOf(m: Maintenance, d: AppData): Rec? =
        d.records.firstOrNull { it.id == m.vehicleId && it.kind == "vehicle" && !it.done && !GarageMore.archived(it) }

    /**
     * Datos con los avisos nuevos apuntados, o null si no hay ninguno nuevo. Con los avisos apagados no se apunta nada (no se
     * enviaría y quedaría como «Avisado»): se apunta al activarlos (revisión del 10-dic).
     */
    fun mark(d: AppData, nowMs: Long): AppData? {
        if (!d.remindersOn) return null
        var changed = false
        val ms = d.maintenance.map { m ->
            val next = GarageCalc.nextKm(m) ?: return@map m
            val v = vehicleOf(m, d) ?: return@map m
            val km = currentKm(v, d) ?: return@map m
            if (km >= next - KM_MARGIN && m.kmAlertFor != next) { changed = true; m.copy(kmAlertFor = next, kmAlertAt = nowMs) } else m
        }
        return if (changed) d.copy(maintenance = ms) else null
    }

    /** El aviso único (+1 min desde que se apuntó). Si ya pasó, no se repite: queda la insignia y la línea de la tarjeta. */
    internal fun reminders(d: AppData, now: LocalDateTime): List<PlannedReminder> = d.maintenance.mapNotNull { m ->
        val next = GarageCalc.nextKm(m) ?: return@mapNotNull null
        if (m.kmAlertAt <= 0 || m.kmAlertFor != next) return@mapNotNull null
        val v = vehicleOf(m, d) ?: return@mapNotNull null
        val at = Time.local(m.kmAlertAt + 60_000)
        if (at <= now) return@mapNotNull null
        val km = currentKm(v, d)
        PlannedReminder("${ReminderPlan.PREFIX}garage.km.${m.id}", "Garaje",
            "${GarageMore.maintLabel(m.type)} de ${v.title}: " + (km?.let { "llevas ${GarageCalc.fmtKm(it)} km; " } ?: "") + "toca a los ${GarageCalc.fmtKm(next)} km.", at)
    }

    /** Línea para la tarjeta del mantenimiento («Aviso enviado…»), o null si no se ha avisado con el «próximo» actual. */
    fun line(m: Maintenance): String? {
        val next = GarageCalc.nextKm(m) ?: return null
        if (m.kmAlertAt <= 0 || m.kmAlertFor != next) return null
        val day = Time.local(m.kmAlertAt)
        return "Avisado el ${Format.date(day.date.toString())}: faltan menos de ${GarageCalc.fmtKm(KM_MARGIN)} km para los ${GarageCalc.fmtKm(next)} km."
    }
}

/** Comprueba los km tras cualquier cambio del garaje (repostaje, mantenimiento hecho o editado, km del vehículo) y al activar los avisos. */
fun Store.checkKmDue(nowMs: Long = Store.now()) {
    if (KmDue.mark(data.value, nowMs) == null) return
    update { KmDue.mark(it, nowMs) ?: it }
    TechLog.event("garaje", "aviso-km")
}
