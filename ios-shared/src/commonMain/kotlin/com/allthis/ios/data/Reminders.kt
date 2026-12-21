package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/** Un aviso programado en el iPhone. [category]: botones del aviso ([NotificationActions.taskCategory] en las tareas). */
data class PlannedReminder(
    val id: String, val title: String, val body: String, val at: LocalDateTime, val place: PlaceTrigger? = null, val category: String? = null,
    /** Aviso urgente de iOS (time-sensitive): los que en Android eran «Alarma sonora». Suena una vez, como los demás. */
    val urgent: Boolean = false,
    /**
     * Aviso que iOS repite solo (`repeats = true`): cuenta como uno en el tope de 64 y sigue llegando aunque AllThis no se abra
     * (tomas sin fecha de fin y rutinas; plan 3.2 b, 10-dic). [at] es la próxima vez que suena.
     */
    val repeat: RepeatRule? = null,
    /** Va también como alarma de AlarmKit ([AlarmPlan]); tras [ReminderDelivery], solo si iOS la confirmó (y el aviso va sin sonido). */
    val alarm: Boolean = false,
)

/** Aviso por ubicación: iOS lo lanza al entrar o salir del círculo. */
data class PlaceTrigger(val lat: Double, val lon: Double, val radius: Int, val onEntry: Boolean)

/**
 * Qué avisos tocan según los datos: tareas (a su hora, pospuestas e insistencias limitadas), cuentas atrás y citas
 * (los avisos elegidos de sus próximas ocurrencias), registros, resumen diario, temporizadores y lugares.
 * iOS guarda como mucho 64 avisos pendientes por app: se dejan los [MAX] más próximos, sin ids repetidos, y lo que cae
 * en las horas de descanso se mueve al final del descanso (salvo los temporizadores). Son notificaciones locales,
 * no alarmas: iOS no garantiza que suenen con el móvil en silencio o en modo concentración.
 */
object ReminderPlan {
    const val PREFIX = "allthis."
    /** iOS solo guarda 64 avisos pendientes por app; se dejan los más próximos. */
    const val MAX = 60

    fun plan(d: AppData, now: LocalDateTime, slots: Int = MAX): List<PlannedReminder> = planFull(d, now, slots).list

    /**
     * Como [plan], con lo que hace falta para el aviso de seguridad ([Watchdog]): el primer aviso que no cupo en [slots] y cuándo
     * se acaban los avisos sueltos de algo que sigue (tomas con fecha de fin, rutinas ya hechas hoy). Orden de prioridad (10-dic):
     * primero los que se repiten solos, luego los lugares (como mucho 20) y luego los sueltos, los más próximos antes.
     */
    internal fun planFull(d: AppData, now: LocalDateTime, slots: Int = MAX): PlanResult {
        val dry = mutableListOf<LocalDateTime>()
        val out = mutableListOf<PlannedReminder>()
        // Nodos protegidos ([NodeLock]): sus avisos siguen llegando, pero sin enseñar el contenido en la pantalla bloqueada.
        val hidden = d.lockedNodes.toSet()
        fun body(nodeId: String?, text: String) = if (nodeId != null && nodeId in hidden) NodeLock.hiddenBody(nodeId) else text
        fun placeBody(b: String) = when { "auto.places" in hidden -> NodeLock.hiddenBody("auto.places"); "shopping.list" in hidden -> NodeLock.hiddenBody("shopping.list"); else -> b }
        // El nombre de un lugar («Clínica X», «Casa de Ana») también es contenido.
        fun placeTitle(text: String) = if ("auto.places" in hidden) "Lugar" else text
        // Con Recordatorios protegido, sin botones: cambiarían una tarea sin pasar por su Face ID.
        fun taskCat(c: String) = c.takeIf { "agenda.reminders" !in hidden }
        val summaryData = NodeLock.mask(d, hidden)
        // Temporizadores en marcha: avisan siempre (la persona los acaba de poner).
        d.timers.filter { it.endsAt != null }.forEach { t ->
            out += PlannedReminder("${PREFIX}timer.${t.id}", "Temporizador", if (t.pomodoro) "${t.label}: ${Pomodoro.label(t.phase).lowercase()} terminado" else "${t.label}: se acabó el tiempo",Time.local(t.endsAt!!))
        }
        // Parquímetro del aparcamiento: avisa siempre, como un temporizador (revisión del garaje, 8-dic).
        out += ParkingMeter.reminders(d, now).map { it.copy(body = body("garage.parking", it.body)) }
        // Lugares: no tienen hora; van siempre (iOS los vigila). Se cuentan dentro del máximo.
        val places = d.places.filter { it.enabled }.flatMap { p ->
            listOfNotNull(
                if (p.onArrive) Places.body(p, d, false).let { b -> PlannedReminder("${PREFIX}place.${p.id}.in", placeTitle("Has llegado: ${p.name}"), placeBody(b ?: "Has llegado a ${p.name}"), now, PlaceTrigger(p.lat, p.lon, p.radius, true)) } else null,
                if (p.onLeave) Places.body(p, d, true)?.let { b -> PlannedReminder("${PREFIX}place.${p.id}.out", placeTitle("Al salir de ${p.name}"), placeBody(b), now, PlaceTrigger(p.lat, p.lon, p.radius, false)) } else null,
            )
        }.plus(
            // Tareas con aviso por ubicación (como en Android: «Al llegar» o «Al salir» de un lugar guardado), mientras estén pendientes.
            if (!d.remindersOn) emptyList() else d.tasks.filter { !it.done && it.placeId != null }.mapNotNull { t ->
                val p = d.places.firstOrNull { it.id == t.placeId } ?: return@mapNotNull null
                PlannedReminder("${PREFIX}task.${t.id}.place", placeTitle((if (t.placeLeave) "Al salir de " else "Has llegado a ") + p.name),
                    body("agenda.reminders", t.title), now, PlaceTrigger(p.lat, p.lon, p.radius, !t.placeLeave), taskCat(NotificationActions.taskCategory))
            },
        ).let(PlaceGroups::fit)
        // Lo demás respeta las horas de descanso; [group] junta los avisos de una misma cosa (p. ej. las insistencias de una tarea).
        val timed = mutableListOf<Pair<String, PlannedReminder>>()
        fun done(): PlanResult {
            // Los que se repiten ya traen su regla movida fuera del descanso ([RepeatRule.outsideQuiet]).
            val repeating = timed.map { it.second }.filter { it.repeat != null }.distinctBy { it.id }.sortedBy { it.at }
            val shifted = timed.filter { it.second.repeat == null }.map { (g, r) -> g to if (d.quietOn) r.copy(at = Quiet.shift(r.at, d.quietFrom, d.quietTo)) else r }
                // Dos avisos de lo mismo que el descanso junta a la misma hora: basta uno.
                .distinctBy { (g, r) -> g to r.at }.map { it.second }
            val all = (out + shifted).distinctBy { it.id }.filter { it.at > now }.sortedBy { it.at }
            val room = slots.coerceAtLeast(0)
            val rep = repeating.take(room)
            val pl = places.take((room - rep.size).coerceAtLeast(0))
            val loose = all.take((room - rep.size - pl.size).coerceAtLeast(0))
            // Los repetitivos y los lugares que no caben no entran al abrir AllThis (van siempre antes que los sueltos): cuentan como
            // fuera, pero no adelantan el aviso de seguridad. Solo los sueltos que no cupieron entrarán cuando pasen los primeros.
            val fixed = repeating.size - rep.size + places.size - pl.size
            val looseLeft = all.drop(loose.size)
            return PlanResult(rep + pl + loose, looseLeft.firstOrNull()?.at, dry.minOrNull(), fixed + looseLeft.size, fixed)
        }
        // Resumen de la mañana y de la noche: el texto corto de sus apartados, solo los días en que hay algo.
        if (d.dailyOn || d.eveningOn) {
            // Recibos, Calendario del iPhone y «Posibles problemas» (0.16): se leen una vez para los 7 días. Con Finanzas protegida, el
            // aviso (se ve en la pantalla bloqueada) va sin importes ni comercios. Si algo falla, sin importes y sin decir nada de la
            // copia (estado desconocido: no se inventa un «no hay ninguna copia»).
            val extras = runCatching { SummaryExtras.forReminders(d, summaryData, hidden, now.date) }
                .getOrDefault(SummaryExtras(financeHidden = true, health = SummaryHealth(autoBackup = null)))
            for (i in 0..6) {
                val day = now.date.plus(i, DateTimeUnit.DAY)
                if (d.dailyOn) {
                    val blocks = DailySummary.build(summaryData, SummaryKind.MORNING, day, extras)
                    val at = LocalDateTime(day, LocalTime(d.dailyHour.coerceIn(0, 23), d.dailyMinute.coerceIn(0, 59)))
                    if (blocks.isNotEmpty()) timed += "daily.$day" to PlannedReminder("${PREFIX}daily.$day", SummaryKind.MORNING.label, DailySummary.short(blocks), at)
                }
                if (d.eveningOn) {
                    val blocks = DailySummary.build(summaryData, SummaryKind.EVENING, day, extras)
                    val at = LocalDateTime(day, LocalTime(d.eveningHour.coerceIn(0, 23), d.eveningMinute.coerceIn(0, 59)))
                    if (blocks.isNotEmpty()) timed += "daily.pm.$day" to PlannedReminder("${PREFIX}daily.pm.$day", SummaryKind.EVENING.label, DailySummary.short(blocks), at)
                }
            }
        }
        // Repaso semanal del domingo: un solo aviso (el próximo domingo), con su propio interruptor, como el resumen diario.
        WeekReview.reminder(d, now)?.let { timed += "week" to it }
        // Precio de la luz (9-dic): la hora más barata del día, ya elegida fuera del descanso (por eso no se mueve).
        runCatching { out += Electricity.reminders(d, now) }
        if (!d.remindersOn) return done()
        // Alarma antes de cada turno: ni se mueve por las horas de descanso (un turno de madrugada la necesita justo entonces).
        out += ShiftAlarms.reminders(d, now) { dry += it }.map { if ("work.main" in hidden) it.copy(title = "Alarma", body = body("work.main", it.body)) else it }
        // Recordatorio de copia (lo posible en iOS frente a la copia automática de Android).
        BackupReminder.planned(d, now)?.let { timed += "backup" to it }
        // Copia de la bóveda con cambios sin guardar (9-dic): texto neutro, sin nada de su contenido.
        VaultBackup.planned(d, now)?.let { timed += "vault-backup" to it }
        // Seguros: el plazo orientativo para decir que no renuevas (a 45 y a 30 días del vencimiento).
        Insurance.reminders(d, now.date, d.reminderHour).forEach { r -> timed += r.id.removePrefix(PREFIX) to r.copy(body = body("files.documents", r.body)) }
        val time =LocalTime(d.reminderHour.coerceIn(0, 23), 0)
        d.tasks.filter { !it.done && it.remind }.forEach { t ->
            val at = Tasks.reminderAt(t, d.reminderHour) ?: return@forEach
            val group = "task.${t.id}"
            val title = when {
                t.snoozeUntil != null -> "Tarea pospuesta"
                t.priority >= 2 -> "Tarea urgente"
                t.time != null -> "Tarea a las ${t.time}"
                else -> "Tarea para hoy"
            }
            // Con insistencia, la categoría con el cuarto botón «Dejar de insistir» (plan 3.2 c). El aviso por lugar no cambia.
            val cat = taskCat(if (Tasks.nags(t)) NotificationActions.taskNagCategory else NotificationActions.taskCategory)
            val taskText = body("agenda.reminders", t.title)
            timed += group to PlannedReminder("$PREFIX$group", title, taskText, at, category = cat)
            // Insistir hasta completarla, con límite (iOS no deja repetir sin fin y se pierde el resto de avisos). Pausada, no insiste.
            if (!Tasks.nags(t)) return@forEach
            val every = t.nagMinutes?.takeIf { it > 0 } ?: return@forEach
            for (k in 1..t.nagMax.coerceIn(1, NAG_LIMIT)) {
                timed += group to PlannedReminder("$PREFIX$group.n$k", "Sigue pendiente", taskText, HourMin.plusMinutes(at, every * k), category = cat)
            }
        }
        // Cuentas atrás y citas: sus avisos para las próximas ocurrencias (3 si se repiten).
        fun series(kind: String, id: String, title: (LocalDate) -> String, s: Series, codes: List<String>, urgent: (String) -> Boolean = { false }) {
            if (codes.isEmpty()) return
            val first = s.index(now) ?: return
            for (n in first until first + if (s.repeating) 3 else 1) {
                val day = s.date(n)
                if (s.until != null && day > s.until) break
                codes.distinct().forEach { c ->
                    val at = Alerts.at(day, s.time, c, d.reminderHour) ?: return@forEach
                    val id2 = "$kind.$id.$c" + if (s.repeating) ".$day" else ""
                    timed += "$kind.$id" to PlannedReminder("$PREFIX$id2", title(day), Alerts.body(c, s.time), at, urgent = urgent(c))
                }
            }
        }
        // «Avisos activos» apagado: la cuenta atrás sigue (y su repetición), pero sin avisos; la lista se conserva.
        // Familia (revisión del 10-dic): si una copia trae dos cuentas atrás enlazadas al mismo cumpleaños, solo avisa la primera.
        val birthdays = mutableSetOf<String>()
        d.events.filter { it.alertsOn }.forEach { e ->
            if (e.familyKind == FamilyKind.BIRTHDAY && e.memberId != null && !birthdays.add(e.memberId)) return@forEach
            // Familia (10-dic): «Cumpleaños de Ana (cumple 8)»; con Familia protegida, tampoco se dice de quién es.
            val hide = "agenda.countdown" in hidden || (e.familyKind.isNotBlank() && "family.people" in hidden)
            Countdowns.series(e)?.let { series("event", e.id, { day -> if (hide) "Cuenta atrás" else Family.alertTitle(d, e, day) ?: e.title }, it, e.alerts ?: Alerts.legacy) { c -> Alerts.urgent(e, c) } }
        }
        // Citas: con su regla completa, fechas sueltas y sin las ocurrencias borradas.
        d.calendar.forEach { c ->
            if (c.alerts.isEmpty()) return@forEach
            val repeating = AgendaCalendar.repeats(c)
            val time = HourMin.parse(c.time)
            val title = if ("agenda.calendar" in hidden) "Cita" else c.title
            AgendaCalendar.upcoming(c, now, if (repeating) 3 else 1).forEach { day ->
                c.alerts.distinct().forEach { code ->
                    val at = Alerts.at(day, time, code, d.reminderHour) ?: return@forEach
                    timed += "cal.${c.id}" to PlannedReminder("${PREFIX}cal.${c.id}.$code" + if (repeating) ".$day" else "", title, Alerts.body(code, time), at)
                }
            }
        }
        // Documentos que caducan: aviso para renovarlos (los de la bóveda, solo con el texto neutro de abajo).
        d.docs.forEach { doc ->
            val day = Docs.renewDay(doc)?.let(::parse) ?: return@forEach
            timed += "doc.${doc.id}" to PlannedReminder("${PREFIX}doc.${doc.id}", "Renovar documento", body("files.documents", "«${doc.title}» caduca el ${Format.date(doc.expires!!)}"), LocalDateTime(day, time))
        }
        // Documentos de la bóveda con caducidad: aviso neutro, como Android («Renovar un documento de la bóveda»), sin título ni fecha.
        d.vault.forEach { v ->
            val day = v.remindOn?.let(::parse) ?: return@forEach
            timed += "vault.${v.id}" to PlannedReminder("${PREFIX}vault.${v.id}", "Renovar documento", "Renovar un documento de la bóveda", LocalDateTime(day, time))
        }
        val linked = d.docs.mapNotNull { it.recId }.toSet()
        // Fechas antiguas «Cumpleaños» de alguien que ya está en Familia (llegadas después): ya avisa su cuenta atrás.
        val inFamily = Family.coveredLegacy(d)
        d.records.forEach { r ->
            val (dayIso, text) = RecordSpecs.kind(r.kind)?.reminder?.invoke(r, now.date) ?: return@forEach
            if (r.done || r.id in linked || r.id in inFamily) return@forEach
            val day = parse(dayIso) ?: return@forEach
            timed += "rec.${r.id}" to PlannedReminder("${PREFIX}rec.${r.id}", "AllThis", body(NodeLock.nodeOfKind(r.kind), text), LocalDateTime(day, time))
        }
        // Tomas de medicación, rutinas a su hora, gestiones sin respuesta y ciclo (si se activa).
        timed += RecordReminders.plan(d, now, { node, text -> body(node, text) }) { dry += it }
        // Mantenimiento por km (hueco 15): un aviso único al pasar a menos de 500 km ([KmDue]).
        KmDue.reminders(d, now).forEach { r -> timed += r.id.removePrefix(PREFIX) to r.copy(body = body("garage.vehicles", r.body)) }
        MoreReminders.plan(d, now).forEach { r ->
            val key = r.id.removePrefix(PREFIX)
            val node = when { key.startsWith("budget.") -> if ("finance.main" in hidden) "finance.main" else "finance.subscriptions"; key.startsWith("warranty.") -> "shopping.orders"; key.startsWith("garage.") -> "garage.vehicles"; key.startsWith("fin.") -> "finance.main"; else -> null }
            // Los avisos de Finanzas llevan el comercio en el título («Mañana se cargará Clínica X»): con la sección protegida, título neutro.
            val title = if ((key.startsWith("fin.") || key.startsWith("budget.")) && node in hidden) "Finanzas" else r.title
            timed += key to r.copy(title = title, body = body(node, r.body))
        }
        return done()
    }

    /** Insistencias como mucho por tarea. */
    private const val NAG_LIMIT = 10

    private fun parse(iso: String): LocalDate? = runCatching { LocalDate.parse(iso) }.getOrNull()
}

/**
 * Reprograma los avisos de iOS solo cuando el plan cambia de verdad (9-dic). Antes se reprogramaba al cambiar una lista fija de
 * campos de [AppData] y faltaban algunos que sí cambian los avisos: al hacer una copia seguía programado «Toca hacer una copia»
 * con la fecha vieja; tampoco se movía al cambiar «Recordarme hacer copia», ni con los documentos de la bóveda o el aparcamiento.
 * Ahora la app calcula el plan con cada cambio de datos y lo compara con el último programado: cualquier dato que cambie un aviso
 * lo reprograma, y lo que no cambia nada (escribir una nota) no lo toca. Una instancia por pantalla de la app (no global).
 */
class ReminderSync {
    private var last: List<String>? = null
    /** iOS no deja avisar (o aún no se ha preguntado): lo que se programe ahora lo rechaza, así que no se da por programado. */
    private var blocked = false

    /** Programa [list] si es distinto del último; devuelve si lo hizo. Con [force] (Diagnóstico), siempre. */
    fun apply(list: List<PlannedReminder>, force: Boolean = false): Boolean {
        val s = signature(list)
        if (!force && s == last) return false
        // Sin permiso, iOS rechaza cada aviso: no se guarda la firma, para volver a programarlos cuando deje (9-dic).
        last = if (blocked) null else s
        // Primero las alarmas de AlarmKit (si las hay) y después los avisos, sin sonido los que ya suenan como alarma (10-dic).
        ReminderDelivery.send(list)
        return true
    }

    /**
     * Lo que iOS dice del permiso de avisos ([Notifier.permission]: true, false o null si aún no se ha preguntado).
     * Devuelve true si acaba de pasar a dejar avisar: lo programado mientras no dejaba se perdió y hay que volver a programarlo.
     * Antes la firma se guardaba aunque iOS rechazara los avisos y, al dar el permiso en Ajustes del iPhone, no llegaba nada
     * hasta que cambiara algún aviso o se cerrara la app.
     */
    fun permission(allowed: Boolean?): Boolean {
        val was = blocked
        blocked = allowed != true
        if (blocked) { last = null; return false }
        return was
    }

    internal companion object {
        /** Lo que define un aviso. Los de lugar no tienen hora (la suya es «ahora», que cambia en cada cálculo): no cuenta. */
        fun signature(list: List<PlannedReminder>): List<String> = list.map { r ->
            listOf(r.id, r.title, r.body, if (r.place == null) r.at.toString() else r.place.toString(), r.category.orEmpty(), r.urgent.toString(),
                r.repeat?.toString().orEmpty(), r.alarm.toString()).joinToString("\u0001")
        }
    }
}

/** Avisos del sistema (iPhone: centro de notificaciones de iOS). */
expect object Notifier {
    /** Pide permiso a iOS; [onResult] llega en el hilo principal. */
    fun requestPermission(onResult: (Boolean) -> Unit)
    /**
     * Como [requestPermission], y además el error de iOS si lo hubo (dominio y código del `NSError`, sin nada personal). Dentro de
     * LiveContainer sin «Fix Local Notification» iOS puede contestar con un error en vez de preguntar (plan 3.2 a, 10-dic).
     */
    fun requestPermissionDetailed(onResult: (granted: Boolean, error: String?) -> Unit)
    /**
     * Cuántos avisos pendientes de iOS no son de AllThis (no empiezan por [ReminderPlan.PREFIX]): dentro de LiveContainer pueden ser
     * de otras apps invitadas. Null si iOS no contesta. [onResult] llega en el hilo principal.
     */
    fun otherPending(onResult: (Int?) -> Unit)
    /** Identificadores de los avisos de AllThis que iOS tiene pendientes ahora; null si no contesta. [onResult] en el hilo principal. */
    fun pendingIds(onResult: (Set<String>?) -> Unit)
    /** Programa el aviso de prueba [NotifyCheck.TEST_ID] a +[seconds] s y mira si iOS lo tiene pendiente. [onResult] en el hilo principal. */
    fun sendTest(seconds: Int, onResult: (NotifyProbe) -> Unit)
    /** Ajustes de iOS que afectan a los avisos y cuáles de AllThis siguen en el Centro de notificaciones. [onResult] en el hilo principal. */
    fun environment(onResult: (NotifyEnvironment) -> Unit)
    /** Quita del centro de notificaciones los avisos ya entregados con esos identificadores (no toca los pendientes). */
    fun removeDelivered(ids: List<String>)
    /** Vuelve a registrar los botones de los avisos (al volver a primer plano: en LiveContainer otras apps comparten el registro). */
    fun refreshCategories()
    /** Avisa cuando cambia la hora del sistema o la zona horaria; devuelve cómo dejar de escuchar. */
    fun onTimeChange(f: () -> Unit): () -> Unit
    /**
     * Qué permite iOS ahora mismo (sin preguntar nada): true si deja avisar, false si se denegó (o se quitó después en Ajustes
     * del iPhone) y null si aún no se ha preguntado. [onResult] llega en el hilo principal.
     */
    fun permission(onResult: (Boolean?) -> Unit)
    /** Sustituye los avisos de AllThis pendientes por [list] (no toca los de otras apps). */
    fun schedule(list: List<PlannedReminder>)
    /**
     * Como [schedule], y además dice cuántos ha aceptado iOS de verdad (9-dic): [onResult] recibe (aceptados, rechazados) en el hilo
     * principal, contados con lo que iOS tiene pendiente después. Sin permiso, iOS los rechaza todos.
     */
    fun scheduleChecked(list: List<PlannedReminder>, onResult: (accepted: Int, rejected: Int) -> Unit)
}

/** Mensaje de «Reprogramar todos los avisos» de Diagnóstico con lo que iOS ha aceptado de verdad (antes contaba el plan). */
object RescheduleReport {
    fun message(planned: Int, accepted: Int, rejected: Int, permission: Boolean?): String = when {
        planned == 0 -> "No hay avisos que programar."
        accepted == 0 && permission == false -> "iOS no ha aceptado ninguno de los $planned aviso${if (planned == 1) "" else "s"}: AllThis no tiene permiso para avisar. Actívalo en Ajustes del iPhone."
        accepted == 0 -> "iOS no ha aceptado ninguno de los $planned aviso${if (planned == 1) "" else "s"}. Comprueba el permiso de avisos en Ajustes del iPhone."
        rejected > 0 || accepted < planned -> "iOS ha aceptado $accepted de $planned avisos; ${planned - accepted} no se pudieron programar."
        else -> "$accepted aviso${if (accepted == 1) "" else "s"} programado${if (accepted == 1) "" else "s"} de nuevo (comprobado con iOS)."
    }
}

/** Por qué no ha habido respuesta: plazo agotado, sin conexión u otro motivo. */
enum class NetFail { TIMEOUT, OFFLINE, OTHER }

/** Respuesta de internet: [text] solo con un código 200–299; [code], el que dio el servidor; [fail], si no llegó a contestar. */
data class NetReply(val text: String?, val code: Int?, val fail: NetFail? = null)

/** Descargas sencillas por HTTPS (tipos de cambio, gasolineras…). [onResult] llega en el hilo principal; null si falla. */
expect object Net {
    fun get(url: String, onResult: (String?) -> Unit)
    /** Como [get], pero dice qué ha pasado y se puede cancelar con lo que devuelve. */
    fun request(url: String, timeoutSeconds: Int, onResult: (NetReply) -> Unit): () -> Unit
    /** Solo comprueba si responde (petición HEAD, 8 s): código HTTP y tipo, o null si no hay respuesta. */
    fun probe(url: String, onResult: (Int?, String?) -> Unit)
}

/** Copia de seguridad: compartir un archivo y elegir uno para importarlo. */
expect object BackupFiles {
    fun share(fileName: String, text: String)
    /** Elegir un archivo de texto cualquiera (listas M3U, TXT…). */
    fun pickText(onPicked: (String?) -> Unit)
    /** [onPicked] recibe el texto del archivo elegido, o null si se cancela o no se puede leer. */
    fun pick(onPicked: (String?) -> Unit)
    /** Elegir cualquier archivo y leerlo entero (copias .allthis de Android). */
    fun pickBytes(onPicked: (ByteArray?) -> Unit)
    /** Compartir un texto (traducción, resultado…) con la hoja de iOS. */
    fun shareText(text: String)
}

/** Face ID, Touch ID o el código del iPhone. */
expect object Biometrics {
    /** Nombre del método disponible, o null si el iPhone no tiene código. */
    fun kind(): String?
    fun authenticate(reason: String, onResult: (Boolean) -> Unit)
    /** Avisa cuando la app pasa a segundo plano; devuelve cómo dejar de escuchar. */
    fun onBackground(f: () -> Unit): () -> Unit
    /** Avisa cuando la app vuelve del segundo plano (para «Volver a bloquear tras…»); devuelve cómo dejar de escuchar. */
    fun onForeground(f: () -> Unit): () -> Unit
    /**
     * Avisa cada vez que la app pasa a activa, también la primera tras abrirse (en una app con escenas, como esta, iOS la arranca
     * en segundo plano y no hay «vuelta» del segundo plano que avisar); devuelve cómo dejar de escuchar.
     */
    fun onActive(f: () -> Unit): () -> Unit
    /** Si la app está delante (activa o abriéndose); false si iOS la ha arrancado o la tiene en segundo plano ([AppLockGate]). */
    fun inForeground(): Boolean
}

/** «Ocultar en el selector de apps»: tapa la app cuando deja de estar activa ([AppData.hideInSwitcher]). */
expect object PrivacyCover {
    fun set(on: Boolean)
}
