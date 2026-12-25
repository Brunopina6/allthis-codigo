package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlin.math.roundToInt

// Acciones propias de AllThis (Centro de automatizaciones, apartado 10 del encargo, 10-dic): registrar gastos e ingresos, consultar
// saldo y gastos, añadir recordatorios, crear cuentas atrás, apuntar horas extra, guardar el aparcamiento, la lista de la compra
// (añadir, consultar, marcar como comprado y quitar lo comprado), crear notas, consultar las próximas alarmas y exportar la copia.
//
// Una sola lógica para todas las vías: las App Intents de iosApp/AllThis/AllThisActionsIntents.swift (instalada directamente) llaman a
// [OwnActions.runFromShortcut]; los enlaces `allthis://accion/<acción>?…` (también dentro de LiveContainer, por livecontainer-launch)
// llegan como [Incoming.Action] y la pantalla los confirma antes de llamar a [OwnActions.run]; el botón «Probar en AllThis» del Centro
// usa la misma función. Todo va a los datos de siempre de cada módulo (movements, tasks, events, workShifts, records «parking»,
// shopping, notes; las alarmas se calculan con ReminderPlan/AlarmPlan y la copia es la de allthis://copia): ninguna base nueva.
// Los importes, en céntimos. Nunca se escribe en el registro técnico nada de lo que se apunta (solo la acción y si salió bien).

/**
 * Qué se puede deshacer de una acción. Lo nuevo va a «Eliminados recientemente», como al borrarlo a mano, salvo las horas extra: los
 * turnos de Trabajo no pasan por la papelera en ningún sitio de AllThis, así que el apunte se quita y la pantalla lo dice tal cual
 * (revisión 10-dic). [previous]: aparcamientos que la acción marcó como recogidos; [quantities]: productos de la compra que ya estaban
 * y a los que la acción cambió la cantidad (id → cantidad de antes), para devolvérsela.
 */
data class OwnUndo(val kind: String, val ids: List<String>, val previous: List<String> = emptyList(), val quantities: Map<String, String> = emptyMap())

/**
 * Respuesta de una acción: [message] es lo que se dice o se enseña (el diálogo de Atajos), [value] lo que devuelve la acción a Atajos
 * para usarlo en el paso siguiente, [openUrl] un enlace de AllThis que hay que abrir (la copia, que necesita la app delante).
 */
data class OwnActionReply(
    val ok: Boolean,
    val message: String,
    val value: String = message,
    val openUrl: String? = null,
    val undo: OwnUndo? = null,
)

/** Una acción ya leída y validada. */
sealed interface OwnRequest {
    val code: String
    data class AddMovement(val cents: Long, val income: Boolean, val category: String, val note: String, val date: String, val categoryNote: String? = null) : OwnRequest { override val code get() = OwnActions.MOVEMENT }
    data object Balance : OwnRequest { override val code get() = OwnActions.BALANCE }
    data class AddReminder(val title: String, val due: String?, val time: String?) : OwnRequest { override val code get() = OwnActions.REMINDER }
    data class AddCountdown(val title: String, val date: String, val time: String?) : OwnRequest { override val code get() = OwnActions.COUNTDOWN }
    data class AddOvertime(val minutes: Int, val date: String, val jobId: String, val jobName: String, val timeOff: Boolean, val note: String) : OwnRequest { override val code get() = OwnActions.OVERTIME }
    data class SavePark(val lat: Double, val lon: Double, val note: String) : OwnRequest { override val code get() = OwnActions.PARK }
    data class AddShopping(val text: String, val names: List<String>) : OwnRequest { override val code get() = OwnActions.SHOP_ADD }
    data object ListShopping : OwnRequest { override val code get() = OwnActions.SHOP_LIST }
    /** Marcar como comprados los productos nombrados (solo los que están pendientes y son de la persona). */
    data class MarkBought(val text: String, val names: List<String>) : OwnRequest { override val code get() = OwnActions.SHOP_DONE }
    /** Quitar de la lista lo ya comprado (va a «Eliminados recientemente»). */
    data object ClearBought : OwnRequest { override val code get() = OwnActions.SHOP_CLEAR }
    data class AddNote(val title: String, val body: String) : OwnRequest { override val code get() = OwnActions.NOTE }
    data object NextAlarms : OwnRequest { override val code get() = OwnActions.ALARMS }
    data class ExportBackup(val target: BackupTarget) : OwnRequest { override val code get() = OwnActions.BACKUP }
}

/** Resultado de leer una acción: la petición validada o el motivo por el que no vale (no se hace nada). */
sealed interface OwnParsed {
    data class Ok(val request: OwnRequest) : OwnParsed
    data class Bad(val reason: String) : OwnParsed
}

object OwnActions {
    internal const val MOVEMENT = "movimiento"
    internal const val BALANCE = "saldo"
    internal const val REMINDER = "recordatorio"
    internal const val COUNTDOWN = "cuenta-atras"
    internal const val OVERTIME = "horas-extra"
    internal const val PARK = "aparcar"
    internal const val SHOP_ADD = "compra"
    internal const val SHOP_LIST = "compras"
    /** Revisión del 10-dic: gestionar la lista desde Atajos (antes solo se podía llenar y leer). */
    internal const val SHOP_DONE = "comprado"
    internal const val SHOP_CLEAR = "quitar-comprado"
    internal const val NOTE = "nota"
    internal const val ALARMS = "alarmas"
    internal const val BACKUP = "copia"

    /** Todas las acciones, en el orden del Centro. */
    internal val codes = listOf(MOVEMENT, BALANCE, REMINDER, COUNTDOWN, OVERTIME, PARK, SHOP_ADD, SHOP_LIST, SHOP_DONE, SHOP_CLEAR, NOTE, ALARMS, BACKUP)

    /** Otros nombres que se aceptan en el enlace (`allthis://accion/gasto`, `…/ingreso`, `…/notas`…). */
    private val aliases = mapOf(
        "gasto" to MOVEMENT, "ingreso" to MOVEMENT, "movimientos" to MOVEMENT, "balance" to BALANCE, "gastos" to BALANCE,
        "recordar" to REMINDER, "tarea" to REMINDER, "cuentaatras" to COUNTDOWN, "cuenta_atras" to COUNTDOWN, "countdown" to COUNTDOWN,
        "horasextra" to OVERTIME, "horas" to OVERTIME, "extra" to OVERTIME, "aparcamiento" to PARK, "parking" to PARK,
        "comprar" to SHOP_ADD, "lista-compra" to SHOP_LIST, "lista" to SHOP_LIST, "notas" to NOTE, "alarma" to ALARMS,
        "proximas-alarmas" to ALARMS, "backup" to BACKUP, "copia-seguridad" to BACKUP,
        "comprados" to SHOP_DONE, "marcar-comprado" to SHOP_DONE, "vaciar-comprado" to SHOP_CLEAR, "quitar-comprados" to SHOP_CLEAR,
    )

    /** Las que solo consultan (no cambian nada). */
    internal val queries = setOf(BALANCE, SHOP_LIST, ALARMS)

    /** Nodo de AllThis de los datos de cada acción (para el bloqueo por nodo y para «Abrir en AllThis»). */
    fun nodeOf(code: String): String? = when (code) {
        MOVEMENT, BALANCE -> "finance.main"
        REMINDER -> "agenda.reminders"
        COUNTDOWN, ALARMS -> "agenda.countdown"
        OVERTIME -> "work.main"
        PARK -> "garage.parking"
        SHOP_ADD, SHOP_LIST, SHOP_DONE, SHOP_CLEAR -> "shopping.list"
        NOTE -> "mind.notes"
        else -> null
    }

    /** El código de la acción (con sus otros nombres), o null si no existe. */
    fun codeOf(raw: String): String? {
        val k = Norm.text(raw).replace(' ', '-')
        return k.takeIf { it in codes } ?: aliases[k] ?: aliases[k.replace("-", "")]
    }

    internal const val MAX_TITLE = 200
    /** Productos de la compra en una sola acción. */
    internal const val MAX_SHOP_ITEMS = 30
    internal const val MAX_NOTE_TEXT = IncomingLinks.MAX_TEXT
    /** Horas extra: como mucho 16 h en un apunte. */
    internal const val MAX_OVERTIME_MIN = 16 * 60
    /** Fechas: como mucho 10 años hacia delante (más es casi seguro un error al escribir). */
    internal const val MAX_YEARS_AHEAD = 10

    private fun clean(s: String?, max: Int, multiline: Boolean = false) = IncomingLinks.clean(s.orEmpty(), max, multiline)

    /** Parámetros en minúsculas (nombres) y sin vacíos: lo que llega del enlace, de Atajos o del formulario de prueba. */
    internal fun norm(params: Map<String, String>): Map<String, String> =
        params.entries.take(30).associate { (k, v) -> Norm.text(k).replace(' ', '_') to v.take(IncomingLinks.MAX_TEXT + 100) }.filterValues { it.isNotBlank() }

    // ───────────── Lectura de fechas, horas e importes ─────────────

    /**
     * Fecha escrita o dicha: «hoy», «mañana», «pasado mañana», «ayer», «2026-12-24», «24/12/2026», «24-12-26» o «24/12» (el próximo
     * 24 de diciembre si [future]; si no, el de este año). Null si no se entiende o no existe.
     */
    internal fun parseDay(raw: String?, today: LocalDate, future: Boolean = false): LocalDate? {
        val t = Norm.text(raw.orEmpty())
        if (t.isEmpty()) return null
        when (t) {
            "hoy", "today" -> return today
            "manana", "tomorrow" -> return today.plus(1, DateTimeUnit.DAY)
            "pasado manana" -> return today.plus(2, DateTimeUnit.DAY)
            "ayer", "yesterday" -> return today.plus(-1, DateTimeUnit.DAY)
        }
        val s = raw!!.trim()
        // ISO estricto (revisión 10-dic): «2026-12-24» o la fecha y hora ISO 8601 que da «Formatear fecha» de Atajos
        // («2026-12-24T10:00:00+01:00»). Lo que lleve basura detrás («2027-01-015») no se entiende.
        if (isoDay.matches(s)) return runCatching { LocalDate.parse(s.take(10)) }.getOrNull()
        val m = Regex("^(\\d{1,2})[/.-](\\d{1,2})(?:[/.-](\\d{2}|\\d{4}))?$").matchEntire(s) ?: return null
        val d = m.groupValues[1].toInt()
        val mo = m.groupValues[2].toInt()
        val y = m.groupValues[3].takeIf { it.isNotEmpty() }?.toInt()?.let { if (it < 100) 2000 + it else it }
        val base = runCatching { LocalDate(y ?: today.year, mo, d) }.getOrNull() ?: return null
        return if (y == null && future && base < today) runCatching { LocalDate(today.year + 1, mo, d) }.getOrNull() else base
    }

    private val isoDay = Regex("^\\d{4}-\\d{2}-\\d{2}(?:[T ]\\d{2}:\\d{2}(?::\\d{2}(?:[.,]\\d{1,9})?)?(?:Z|[+-]\\d{2}(?::?\\d{2})?)?)?$")

    /** Hora: «18:30», «18.30», «18h», «9» → «HH:MM»; null si no es una hora. */
    internal fun parseTime(raw: String?): String? {
        val t = raw?.trim()?.lowercase()?.removeSuffix(" h")?.takeIf { it.isNotEmpty() } ?: return null
        if (t.length > 8) return null
        val m = WorkCalc.parseTime(t) ?: return null
        return HourMin.ofMinutes(m)
    }

    /** Momento que da Atajos (milisegundos desde 1970, lo que pasa Swift con una fecha) a la hora local. */
    internal fun moment(raw: String?): LocalDateTime? = raw?.trim()?.toLongOrNull()?.takeIf { it > 0 }?.let { runCatching { Time.local(it) }.getOrNull() }

    /** Horas extra escritas o dichas: «2», «1,5», «1.5 h», «1:30», «1 h 30», «1h30min», «90 min» → minutos; null si no se entiende. */
    internal fun parseMinutes(raw: String?): Int? {
        val t = raw?.trim()?.lowercase()?.replace("horas", "h")?.replace("hora", "h")?.replace("minutos", "min")?.replace("minuto", "min")
            ?.replace(" ", "")?.takeIf { it.isNotEmpty() && it.length <= 20 } ?: return null
        Regex("^(\\d{1,4})(min|m)$").matchEntire(t)?.let { return it.groupValues[1].toInt() }
        Regex("^(\\d{1,2})h(\\d{1,2})(min|m)?$").matchEntire(t)?.let { val mm = it.groupValues[2].toInt(); return if (mm < 60) it.groupValues[1].toInt() * 60 + mm else null }
        Regex("^(\\d{1,2}):(\\d{2})$").matchEntire(t)?.let { val mm = it.groupValues[2].toInt(); return if (mm < 60) it.groupValues[1].toInt() * 60 + mm else null }
        Regex("^(\\d{1,2}(?:[.,]\\d{1,2})?)h?$").matchEntire(t)?.let { return (it.groupValues[1].replace(',', '.').toDouble() * 60).roundToInt() }
        return null
    }

    /** Hora de un momento de Atajos; null si son las 00:00 (fecha sin hora o evento de todo el día). */
    internal fun atTime(at: LocalDateTime): String? = at.takeIf { it.hour != 0 || it.minute != 0 }?.let { HourMin.text(LocalTime(it.hour, it.minute)) }

    private fun day(d: LocalDate, today: LocalDate): String = when (d) {
        today -> "hoy"
        today.plus(1, DateTimeUnit.DAY) -> "mañana"
        today.plus(-1, DateTimeUnit.DAY) -> "ayer"
        else -> "el ${Format.date(d.toString())}"
    }

    // ───────────── Leer y validar ─────────────

    /**
     * Lee la acción [code] con sus [params] (nombres en español; los de Atajos y los del enlace son los mismos) y la valida contra los
     * datos [d] (empleos, categorías). No cambia nada.
     */
    fun parse(code: String, params: Map<String, String>, d: AppData, now: LocalDateTime): OwnParsed {
        val c = codeOf(code) ?: return OwnParsed.Bad("AllThis no tiene la acción «${clean(code, 30)}». Las que hay: ${codes.joinToString(", ")}.")
        val p = norm(params)
        fun get(vararg names: String): String? = names.firstNotNullOfOrNull { p[it] }
        val today = now.date
        fun bad(s: String) = OwnParsed.Bad(s)
        return when (c) {
            MOVEMENT -> {
                val raw = get("importe", "cantidad", "amount") ?: return bad("Falta el importe. Ejemplo: 12,50.")
                val cents = IncomingLinks.amount(raw) ?: return bad("El importe «${clean(raw, 30)}» no se entiende. Escribe, por ejemplo, 12,50 (hasta 100.000 €).")
                val kind = Norm.text(get("tipo", "type") ?: if (Norm.text(code) == "ingreso") "ingreso" else "gasto")
                val income = when (kind) {
                    "ingreso", "income", "entrada", "cobro" -> true
                    "gasto", "expense", "salida", "pago" -> false
                    else -> return bad("«${clean(kind, 20)}» no es un tipo de movimiento. Usa tipo=gasto o tipo=ingreso.")
                }
                val known = (if (income) Categories.income else Categories.expense) + d.userCategories.filter { it.income == income }.map { it.name }
                val asked = clean(get("categoria", "category"), 40)
                val match = known.firstOrNull { Norm.text(it) == Norm.text(asked) }
                val category = match ?: "Otros"
                val note = clean(get("nota", "concepto", "comercio", "note"), IncomingLinks.MAX_NOTE)
                val date = when {
                    get("fecha", "date") != null -> parseDay(get("fecha", "date"), today) ?: return bad("La fecha «${clean(get("fecha", "date"), 20)}» no se entiende. Usa AAAA-MM-DD, 24/12 u «hoy».")
                    else -> moment(get("momento"))?.date ?: today
                }
                if (date > today.plus(1, DateTimeUnit.YEAR)) return bad("La fecha está a más de un año vista: no se ha apuntado nada.")
                OwnParsed.Ok(OwnRequest.AddMovement(cents, income, category, note, date.toString(),
                    if (asked.isNotBlank() && match == null) "La categoría «$asked» no existe en AllThis: va a «Otros» (puedes cambiarla en Finanzas)." else null))
            }
            BALANCE -> OwnParsed.Ok(OwnRequest.Balance)
            REMINDER -> {
                val title = clean(get("texto", "titulo", "text", "title"), MAX_TITLE)
                if (title.isBlank()) return bad("Falta qué hay que recordar.")
                val at = moment(get("momento"))
                var due = get("fecha", "date")?.let { parseDay(it, today, future = true) ?: return bad("La fecha «${clean(it, 20)}» no se entiende. Usa AAAA-MM-DD, 24/12, «hoy» o «mañana».") } ?: at?.date
                // Las 00:00 de Atajos son «sin hora» (una fecha sin hora o un evento de todo el día llegan así), como en la cuenta
                // atrás: avisa a la hora general de los avisos, no a medianoche (revisión 10-dic).
                val time = get("hora", "time")?.let { parseTime(it) ?: return bad("La hora «${clean(it, 10)}» no se entiende. Usa por ejemplo 18:30.") }
                    ?: at?.let { atTime(it) }
                // Solo con hora: hoy si aún no ha pasado; si no, mañana.
                if (due == null && time != null) {
                    val t = HourMin.parse(time)!!
                    due = if (LocalDateTime(today, t) > now) today else today.plus(1, DateTimeUnit.DAY)
                }
                if (due != null && due > today.plus(MAX_YEARS_AHEAD, DateTimeUnit.YEAR)) return bad("La fecha está demasiado lejos: no se ha apuntado nada.")
                if (due != null && (due < today || (time != null && LocalDateTime(due, HourMin.parse(time)!!) <= now)))
                    return bad("Esa fecha y hora ya han pasado: no se ha apuntado nada.")
                OwnParsed.Ok(OwnRequest.AddReminder(title, due?.toString(), time))
            }
            COUNTDOWN -> {
                val title = clean(get("titulo", "texto", "title", "text"), MAX_TITLE)
                if (title.isBlank()) return bad("Falta el nombre de la cuenta atrás.")
                val at = moment(get("momento"))
                val date = get("fecha", "date")?.let { parseDay(it, today, future = true) ?: return bad("La fecha «${clean(it, 20)}» no se entiende. Usa AAAA-MM-DD o 24/12.") }
                    ?: at?.date ?: return bad("Falta la fecha de la cuenta atrás.")
                val time = get("hora", "time")?.let { parseTime(it) ?: return bad("La hora «${clean(it, 10)}» no se entiende. Usa por ejemplo 18:30.") }
                    ?: at?.let { atTime(it) }
                if (date < today || (time != null && LocalDateTime(date, HourMin.parse(time)!!) <= now)) return bad("Esa fecha ya ha pasado: una cuenta atrás tiene que ser para algo que viene.")
                if (date > today.plus(MAX_YEARS_AHEAD, DateTimeUnit.YEAR)) return bad("La fecha está demasiado lejos: no se ha creado nada.")
                OwnParsed.Ok(OwnRequest.AddCountdown(title, date.toString(), time))
            }
            OVERTIME -> {
                val raw = get("horas", "tiempo", "minutos", "duracion") ?: return bad("Faltan las horas. Ejemplo: 1,5 o 1:30.")
                val min = parseMinutes(raw) ?: return bad("«${clean(raw, 20)}» no son horas. Escribe, por ejemplo, 2, 1,5, 1:30 o 90 min.")
                if (min <= 0 || min > MAX_OVERTIME_MIN) return bad("Las horas extra tienen que estar entre 1 minuto y 16 horas.")
                val date = get("fecha", "date")?.let { parseDay(it, today) ?: return bad("La fecha «${clean(it, 20)}» no se entiende.") } ?: moment(get("momento"))?.date ?: today
                if (date > today.plus(1, DateTimeUnit.YEAR)) return bad("La fecha está a más de un año vista: no se ha apuntado nada.")
                val jobs = d.jobs.filter { it.active }.ifEmpty { d.jobs }.sortedBy { it.createdAt }
                if (jobs.isEmpty()) return bad("Primero crea tu empleo en Trabajo › Turnos, horas y nóminas; luego podrás apuntar horas extra.")
                val asked = get("empleo", "trabajo", "job")
                val job = if (asked == null) jobs.first() else jobs.firstOrNull { Norm.text(it.name) == Norm.text(asked) }
                    ?: jobs.firstOrNull { Norm.text(it.name).contains(Norm.text(asked)) && Norm.text(asked).length >= 3 }
                    ?: return bad("No hay ningún empleo que se llame «${clean(asked, 40)}».")
                val off = Norm.text(get("compensar", "compensacion", "descanso").orEmpty()) in setOf("1", "si", "descanso", "tiempo", "true")
                OwnParsed.Ok(OwnRequest.AddOvertime(min, date.toString(), job.id, job.name, off, clean(get("nota", "note"), IncomingLinks.MAX_NOTE)))
            }
            PARK -> {
                val pos = CarLog.position(p) ?: return bad("Falta la ubicación o no es válida. En Atajos, pasa «Obtener ubicación actual» a la acción.")
                OwnParsed.Ok(OwnRequest.SavePark(pos.lat, pos.lon, clean(get("nota", "note", "texto"), IncomingLinks.MAX_PARK_NOTE)))
            }
            SHOP_ADD -> {
                val text = clean(get("texto", "productos", "producto", "text"), 1_000, multiline = true)
                val names = ShopText.parseMany(text).map { it.name }
                if (names.isEmpty()) return bad("Falta qué añadir a la lista. Ejemplo: leche, pan y 2 kg de manzanas.")
                if (names.size > MAX_SHOP_ITEMS) return bad("Son ${names.size} productos: como mucho $MAX_SHOP_ITEMS de una vez. No se ha añadido nada.")
                OwnParsed.Ok(OwnRequest.AddShopping(text, names))
            }
            SHOP_LIST -> OwnParsed.Ok(OwnRequest.ListShopping)
            SHOP_DONE -> {
                val text = clean(get("texto", "productos", "producto", "text"), 1_000, multiline = true)
                val names = ShopText.parseMany(text).map { it.name }
                if (names.isEmpty()) return bad("Falta qué has comprado. Ejemplo: leche y pan.")
                if (names.size > MAX_SHOP_ITEMS) return bad("Son ${names.size} productos: como mucho $MAX_SHOP_ITEMS de una vez. No se ha marcado nada.")
                OwnParsed.Ok(OwnRequest.MarkBought(text, names))
            }
            SHOP_CLEAR -> OwnParsed.Ok(OwnRequest.ClearBought)
            NOTE -> {
                val body = clean(get("texto", "cuerpo", "text"), MAX_NOTE_TEXT, multiline = true)
                val title = clean(get("titulo", "title"), 120).ifBlank { body.lineSequence().first().take(60).trim() }
                if (body.isBlank() && title.isBlank()) return bad("Falta el texto de la nota.")
                OwnParsed.Ok(OwnRequest.AddNote(title, body))
            }
            ALARMS -> OwnParsed.Ok(OwnRequest.NextAlarms)
            BACKUP -> {
                val raw = Norm.text(get("destino", "target").orEmpty())
                val target = when (raw) { "", "todo", "all", "los dos" -> BackupTarget.ALL; "carpeta", "folder" -> BackupTarget.FOLDER; "drive", "google drive", "google" -> BackupTarget.DRIVE; else -> null }
                    ?: return bad("«${clean(raw, 20)}» no es un destino de copia. Usa carpeta, drive o nada (los dos).")
                OwnParsed.Ok(OwnRequest.ExportBackup(target))
            }
            else -> bad("Acción desconocida.")
        }
    }

    /**
     * Lo que se va a hacer, dicho antes de confirmarlo (vista previa del enlace y del botón «Probar»). Con Finanzas en [hidden] no se dice
     * la categoría (diría si una categoría propia existe).
     */
    fun describe(r: OwnRequest, today: LocalDate, hidden: Set<String> = emptySet()): String = when (r) {
        is OwnRequest.AddMovement -> "${if (r.income) "Ingreso" else "Gasto"} de ${Format.money(r.cents)}" +
            (if (nodeOf(r.code) in hidden) "" else " en «${r.category}»") + ", ${day(LocalDate.parse(r.date), today)}" +
            (r.note.takeIf { it.isNotBlank() }?.let { " · $it" } ?: "") + "." + (r.categoryNote?.takeIf { nodeOf(r.code) !in hidden }?.let { " $it" } ?: "")
        OwnRequest.Balance -> "Consultar los gastos e ingresos de este mes, el saldo estimado y cómo acabará el mes."
        is OwnRequest.AddReminder -> "Recordatorio «${r.title}»" + (r.due?.let { " para ${day(LocalDate.parse(it), today)}" } ?: " sin fecha") + (r.time?.let { " a las $it" } ?: "") + "."
        is OwnRequest.AddCountdown -> "Cuenta atrás «${r.title}» para ${day(LocalDate.parse(r.date), today)}" + (r.time?.let { " a las $it" } ?: "") + "."
        is OwnRequest.AddOvertime -> "${WorkCalc.hours(r.minutes)} de horas extra en «${r.jobName}», ${day(LocalDate.parse(r.date), today)}" + (if (r.timeOff) ", compensadas con descanso" else "") + "."
        is OwnRequest.SavePark -> "Guardar el aparcamiento aquí (${((r.lat * 10_000).roundToInt() / 10_000.0)}, ${((r.lon * 10_000).roundToInt() / 10_000.0)})."
        is OwnRequest.AddShopping -> "Añadir a la lista de la compra: ${r.names.joinToString(", ")}."
        OwnRequest.ListShopping -> "Consultar lo que falta en la lista de la compra."
        is OwnRequest.MarkBought -> "Marcar como comprado: ${r.names.joinToString(", ")}."
        OwnRequest.ClearBought -> "Quitar de la lista de la compra lo ya comprado (va a «Eliminados recientemente»)."
        is OwnRequest.AddNote -> "Nota «${r.title.ifBlank { "Sin título" }}»" + (if (r.body.length > r.title.length) " (${r.body.length} caracteres)" else "") + "."
        OwnRequest.NextAlarms -> "Consultar las próximas alarmas de AllThis."
        is OwnRequest.ExportBackup -> "Hacer ahora la copia automática" + when (r.target) { BackupTarget.FOLDER -> " en la carpeta"; BackupTarget.DRIVE -> " en Google Drive"; else -> "" } + "."
    }

    // ───────────── Hacer ─────────────

    /**
     * Hace la acción [code] sobre el almacén de siempre. [hidden]: nodos protegidos que no se pueden enseñar ahora; [appLocked]: AllThis
     * tiene el bloqueo general (las consultas no dicen nada desde fuera). Las escrituras se hacen igual (no enseñan nada guardado).
     */
    fun run(store: Store, code: String, params: Map<String, String>, now: LocalDateTime = Format.nowLocal(), hidden: Set<String> = emptySet(), appLocked: Boolean = false): OwnActionReply =
        when (val p = parse(code, params, store.data.value, now)) {
            is OwnParsed.Bad -> OwnActionReply(false, p.reason)
            is OwnParsed.Ok -> apply(store, p.request, now, hidden, appLocked)
        }

    private fun protectedReply(node: String?) = OwnActionReply(false,
        "«${node?.let { OwnNodes.byId(it)?.name } ?: "Esta sección"}» está protegida con Face ID en AllThis: ábrela en AllThis para verlo. Por seguridad, AllThis no lo dice fuera de la app.", "")

    fun apply(store: Store, r: OwnRequest, now: LocalDateTime = Format.nowLocal(), hidden: Set<String> = emptySet(), appLocked: Boolean = false): OwnActionReply {
        val today = now.date
        val d = store.data.value
        // Sección protegida ahora (Face ID por nodo o bloqueo general): las consultas no dicen nada y las escrituras se hacen, pero la
        // respuesta no deja ver nada guardado (qué productos ya estaban, si una categoría propia existe…). Revisión 10-dic.
        val shut = appLocked || nodeOf(r.code) in hidden
        if (r.code in queries && shut) return protectedReply(nodeOf(r.code))
        return when (r) {
            is OwnRequest.AddMovement -> {
                val id = newKey()
                store.update { x -> x.copy(movements = x.movements + Movement(id, r.cents, r.income, r.category, r.note, r.date, Store.now())) }
                val kind = if (r.income) "Ingreso" else "Gasto"
                val what = if (shut) "$kind de ${Format.money(r.cents)} apuntado, ${day(LocalDate.parse(r.date), today)}. La categoría la ves en Finanzas (está protegida: AllThis no la dice fuera de la app)."
                    else "$kind de ${Format.money(r.cents)} apuntado en «${r.category}», ${day(LocalDate.parse(r.date), today)}." + (r.categoryNote?.let { " $it" } ?: "")
                OwnActionReply(true, what, Format.money(r.cents), undo = OwnUndo(TrashKind.MOVEMENT, listOf(id)))
            }
            OwnRequest.Balance -> balance(d, today)
            is OwnRequest.AddReminder -> {
                // Tipo «Recordatorio» de la agenda (campana en Tareas y bloque «Recordatorios» en Inicio), no una tarea con casilla.
                val id = store.saveTask(TaskItem("", r.title, r.due, createdAt = 0, time = r.time, remind = true, reminder = true))
                val off = if (r.due != null && !d.remindersOn) " Los avisos de AllThis están apagados: actívalos en Ajustes › Avisos para que te avise." else ""
                val text = if (r.due == null) "Recordatorio «${r.title}» apuntado en Tareas, sin fecha. No avisará hasta que le pongas fecha."
                    else "Recordatorio «${r.title}» para ${day(LocalDate.parse(r.due), today)}" + (r.time?.let { " a las $it" } ?: " (a la hora general de los avisos, las ${d.reminderHour}:00)") + ".$off"
                OwnActionReply(true, text, r.title, undo = OwnUndo(TrashKind.TASK, listOf(id)))
            }
            is OwnRequest.AddCountdown -> {
                val id = store.saveCountdown(CountdownEvent("", r.title, today.toString(), r.date, time = r.time), now)
                val days = today.daysUntil(LocalDate.parse(r.date))
                val left = when (days) { 0 -> "es hoy"; 1 -> "falta 1 día"; else -> "faltan $days días" }
                OwnActionReply(true, "Cuenta atrás «${r.title}» creada: $left (${Format.date(r.date)}" + (r.time?.let { ", $it" } ?: "") + ").", days.toString(),
                    undo = OwnUndo(TrashKind.EVENT, listOf(id)))
            }
            is OwnRequest.AddOvertime -> {
                val id = store.saveShift(WorkShift("", r.jobId, r.date, WorkCalc.WORK, minutes = r.minutes, rate = "Normal", note = r.note,
                    overtime = true, comp = if (r.timeOff) "time" else ""))
                val job = if (shut) "" else " en «${r.jobName}»"
                OwnActionReply(true, "${WorkCalc.hours(r.minutes)} de horas extra apuntadas$job, ${day(LocalDate.parse(r.date), today)}" +
                    (if (r.timeOff) " (se compensan con descanso)." else "."), WorkCalc.hours(r.minutes), undo = OwnUndo("shift", listOf(id)))
            }
            is OwnRequest.SavePark -> {
                val (id, previous) = store.parkAt(r.lat, r.lon, r.note, source = "accion", at = Time.millis(now))
                OwnActionReply(true, "Aparcamiento guardado a las ${HourMin.text(LocalTime(now.hour, now.minute))}. Lo tienes en Garaje › Aparcamiento.", id,
                    undo = OwnUndo("parking", listOf(id), previous))
            }
            is OwnRequest.AddShopping -> {
                // Lo que pasó de verdad con cada producto (los de ejemplo no cuentan como «ya estaba»: no se mezclan con los tuyos).
                val res = store.addShopTextDetailed(r.text)
                val text = when {
                    shut -> "Listo: ${r.names.joinToString(", ")} en la lista de la compra. Está protegida: AllThis no dice fuera de la app qué había ya."
                    else -> buildList {
                        if (res.added.isNotEmpty()) add("Añadido a la lista de la compra: ${res.added.joinToString(", ") { it.second }}.")
                        if (res.changed.isNotEmpty()) add("Ya estaba${if (res.changed.size > 1) "n" else ""}, con la cantidad cambiada: " +
                            res.changed.joinToString(", ") { "${it.name} (${it.before.ifBlank { "sin cantidad" }} → ${it.after})" } + ".")
                        if (res.same.isNotEmpty()) add((if (res.added.isEmpty() && res.changed.isEmpty()) "Ya estaba todo en la lista de la compra: " else "Ya estaba${if (res.same.size > 1) "n" else ""}: ") +
                            res.same.joinToString(", ") + ".")
                    }.joinToString(" ")
                }
                val undo = if (res.added.isEmpty() && res.changed.isEmpty()) null
                    else OwnUndo(TrashKind.SHOP, res.added.map { it.first }, quantities = res.changed.associate { it.id to it.before })
                OwnActionReply(true, text, r.names.joinToString(", "), undo = undo)
            }
            OwnRequest.ListShopping -> {
                val left = d.shopping.filter { !it.done && !it.isDemo }
                if (left.isEmpty()) OwnActionReply(true, "La lista de la compra está vacía.", "")
                else {
                    val items = left.map { it.title + (it.quantity.takeIf { q -> q.isNotBlank() }?.let { q -> " ($q)" } ?: "") }
                    val shown = items.take(15)
                    val rest = if (items.size > shown.size) " y ${items.size - shown.size} más" else ""
                    OwnActionReply(true, "Te falta${if (items.size == 1) "" else "n"} ${items.size}: ${shown.joinToString(", ")}$rest.", items.joinToString("\n"))
                }
            }
            is OwnRequest.MarkBought -> {
                // Solo los pendientes de la persona (los de ejemplo no se tocan: no se mezclan con los suyos).
                val pending = d.shopping.filter { !it.done && !it.isDemo }
                val matched = r.names.associateWith { n -> pending.firstOrNull { ShopText.key(it.title) == ShopText.key(n) } }
                val ids = matched.values.filterNotNull().map { it.id }.toSet()
                store.markShopBought(ids)
                val done = matched.filterValues { it != null }.values.filterNotNull().distinctBy { it.id }.map { it.title }
                val missing = matched.filterValues { it == null }.keys.toList()
                val text = when {
                    shut -> if (ids.isEmpty()) "No se ha marcado nada." else "Listo: marcado como comprado lo que estaba en la lista. Está protegida: AllThis no dice fuera de la app qué había."
                    done.isEmpty() -> "No está en la lista de la compra por comprar: ${missing.joinToString(", ")}. No se ha marcado nada."
                    else -> "Marcado como comprado: ${done.joinToString(", ")}." + if (missing.isEmpty()) "" else " No estaba en la lista por comprar: ${missing.joinToString(", ")}."
                }
                OwnActionReply(ids.isNotEmpty(), text, if (shut) "" else done.joinToString(", "), undo = if (ids.isEmpty()) null else OwnUndo("shop-bought", ids.toList()))
            }
            OwnRequest.ClearBought -> {
                val bought = d.shopping.filter { it.done && !it.isDemo }
                val trashed = bought.mapNotNull { store.moveToTrash(TrashKind.SHOP, it.id)?.id }
                if (trashed.isEmpty()) OwnActionReply(true, "No había nada comprado que quitar.", "0")
                else OwnActionReply(true, "Quitado${if (trashed.size == 1) "" else "s"} de la lista ${trashed.size} producto${if (trashed.size == 1) "" else "s"} ya comprado${if (trashed.size == 1) "" else "s"}. Están en «Eliminados recientemente» (Ajustes) por si los quieres recuperar.",
                    trashed.size.toString(), undo = OwnUndo("shop-cleared", trashed))
            }
            is OwnRequest.AddNote -> {
                val id = store.saveNote(null, r.title, r.body)
                OwnActionReply(true, "Nota «${r.title.ifBlank { "Sin título" }}» guardada en Notas.", r.title, undo = OwnUndo(TrashKind.NOTE, listOf(id)))
            }
            OwnRequest.NextAlarms -> alarms(d, now, hidden)
            is OwnRequest.ExportBackup -> {
                val url = "allthis://copia?forzar=1" + when (r.target) { BackupTarget.FOLDER -> "&destino=carpeta"; BackupTarget.DRIVE -> "&destino=drive"; else -> "" }
                OwnActionReply(true, "Se abre AllThis para hacer la copia (pide Face ID si tienes el bloqueo puesto). La carpeta y la contraseña son las de Ajustes › Copia automática.",
                    url, openUrl = url)
            }
        }
    }

    /** Gastos e ingresos del mes (sin datos de ejemplo, como Finanzas) y el saldo estimado si la persona escribió el de su cuenta. */
    internal fun balance(d: AppData, today: LocalDate): OwnActionReply {
        val real = d.movements.filter { !it.isDemo }
        val month = today.month.ordinal + 1
        val (out, inc) = FinStats.sums(FinStats.inPeriod(real, today.year, month))
        val net = inc - out
        val top = FinStats.byCategory(FinStats.inPeriod(real, today.year, month), income = false).firstOrNull()
        val est = Forecast.balanceToday(d.copy(movements = real), today)
        val parts = buildList {
            add("${Format.month(today.year, month)}: gastos ${Format.money(out)}, ingresos ${Format.money(inc)}; ${if (net >= 0) "te quedan" else "llevas de más"} ${Format.money(if (net >= 0) net else -net)}.")
            top?.let { add("Donde más: ${it.first} (${Format.money(it.second)}).") }
            if (est != null) add("Saldo estimado de la cuenta: ${Format.money(est)} (a partir de tu saldo del ${Format.date(d.forecastBalanceDate)}).")
            else add("Para saber el saldo de la cuenta, escríbelo una vez en Finanzas › Previsión.")
            // Previsión de fin de mes (0.16), con su horquilla: solo si hay ritmo de gasto (un mes de movimientos).
            runCatching { Forecast.monthEndSentence(Forecast.build(d.copy(movements = real), today)) }.getOrNull()?.let { add(it) }
        }
        return OwnActionReply(true, parts.joinToString(" "), Format.money(est ?: net))
    }

    /** Máximo de alarmas que se dicen. */
    internal const val ALARMS_SHOWN = 5

    /**
     * Las próximas alarmas de AllThis (las cuentas atrás con «Alarma» y los temporizadores, en los 30 días que mira [AlarmPlan]),
     * calculadas como al programarlas y sin lo de los nodos protegidos. AllThis no puede leer las alarmas de la app Reloj.
     */
    internal fun alarms(d: AppData, now: LocalDateTime, hidden: Set<String>): OwnActionReply {
        val masked = NodeLock.mask(d, hidden)
        val plan = runCatching { ReminderPlan.plan(masked, now) }.getOrDefault(emptyList())
        val list = AlarmPlan.mark(plan, now, allowed = true).filter { it.alarm }.sortedBy { it.at }
        val real = runCatching { ReminderTick.alarmsAllowed(d) }.getOrDefault(false)
        val how = if (real) "Sonarán como alarma (Alarmas de verdad)." else "Llegarán como aviso urgente (las «Alarmas de verdad» de AlarmKit están apagadas o no se pueden usar aquí)."
        val off = if (!d.remindersOn) " Los avisos de AllThis están apagados: actívalos en Ajustes › Avisos." else ""
        if (list.isEmpty()) {
            val next = plan.filter { it.at > now }.minByOrNull { it.at }
            return OwnActionReply(true, "No hay alarmas de AllThis en los próximos 30 días." +
                (next?.let { " El próximo aviso: «${it.title}» ${day(it.at.date, now.date)} a las ${HourMin.text(it.at.time)}." } ?: "") +
                off + " AllThis no puede ver las alarmas de la app Reloj.", "")
        }
        val shown = list.take(ALARMS_SHOWN).map { "«${it.title}» ${day(it.at.date, now.date)} a las ${HourMin.text(it.at.time)}" }
        return OwnActionReply(true, "Próximas alarmas de AllThis: ${shown.joinToString("; ")}. $how$off", shown.joinToString("\n"))
    }

    /** Lo que dice la pantalla al deshacer lo que va a «Eliminados recientemente». */
    internal const val UNDONE_TRASH = "Deshecho: está en «Eliminados recientemente» (Ajustes) por si lo quieres recuperar."

    /**
     * Deshace lo que hizo una acción (botón «Deshacer» de la pantalla) y devuelve lo que hay que decir, o null si no se sabe deshacer.
     * Lo nuevo va a «Eliminados recientemente» (también el aparcamiento, que es una ficha); las horas extra no, porque los turnos de
     * Trabajo no tienen papelera: el apunte se quita y se dice así. Las cantidades que cambió «Añadir a la compra» vuelven a las de antes.
     */
    fun undo(store: Store, u: OwnUndo): String? = when (u.kind) {
        "shift" -> {
            u.ids.forEach { store.deleteShift(it) }
            "Deshecho: el apunte de horas extra se ha quitado de Trabajo. Los turnos no pasan por «Eliminados recientemente», así que no se puede recuperar."
        }
        "parking" -> {
            u.ids.forEach { store.moveToTrash(TrashKind.REC, it) }
            if (u.previous.isNotEmpty()) store.update { d -> d.copy(records = d.records.map { if (it.id in u.previous) it.copy(done = false, doneAt = null) else it }) }
            UNDONE_TRASH + if (u.previous.isNotEmpty()) " El aparcamiento anterior vuelve a estar sin recoger." else ""
        }
        TrashKind.SHOP -> {
            u.ids.forEach { store.moveToTrash(u.kind, it) }
            u.quantities.forEach { (id, q) -> if (store.data.value.shopping.any { it.id == id }) store.setShopQuantity(id, q) }
            when {
                u.ids.isEmpty() -> "Deshecho: las cantidades vuelven a ser las de antes."
                u.quantities.isEmpty() -> UNDONE_TRASH
                else -> "$UNDONE_TRASH Las cantidades que cambiaron vuelven a ser las de antes."
            }
        }
        TrashKind.MOVEMENT, TrashKind.TASK, TrashKind.EVENT, TrashKind.NOTE -> { u.ids.forEach { store.moveToTrash(u.kind, it) }; UNDONE_TRASH }
        // Marcar como comprado: vuelven a estar por comprar (y salen del historial de compras, como al desmarcarlos a mano).
        "shop-bought" -> {
            u.ids.forEach { id -> if (store.data.value.shopping.any { it.id == id && it.done }) store.toggleShop(id) }
            "Deshecho: vuelven a estar por comprar."
        }
        // Quitar lo comprado: vuelven de «Eliminados recientemente» a la lista ([OwnUndo.ids] son las entradas de la papelera).
        "shop-cleared" -> {
            val back = u.ids.count { store.restoreTrashed(it) }
            when (back) {
                u.ids.size -> "Deshecho: lo comprado vuelve a estar en la lista."
                0 -> "No se ha podido deshacer. Mira en «Eliminados recientemente» (Ajustes)."
                else -> "Han vuelto a la lista $back de ${u.ids.size}. Mira el resto en «Eliminados recientemente» (Ajustes)."
            }
        }
        else -> null
    }

    // ───────────── Desde Atajos (App Intents) ─────────────

    /**
     * Lo que llama cada App Intent (Swift, en el hilo principal: `@MainActor`). La acción corre dentro del proceso de AllThis (si la app
     * está abierta, en el mismo), así que usa el mismo almacén que la pantalla ([AppStore.shared]): no hay dos copias que se pisen.
     * Con el iPhone bloqueado los datos (`NSFileProtectionComplete`) no se pueden leer: no se toca el almacén (empezaría vacío) y se
     * pide desbloquear. Las consultas no dicen nada de lo protegido con Face ID ni con el bloqueo general puesto.
     */
    fun runFromShortcut(action: String, params: Map<String, String>): OwnActionReply =
        runExternal(action, params, readable = runCatching { BackupDisk.protectedDataAvailable() }.getOrDefault(false), store = { AppStore.shared })

    internal fun runExternal(action: String, params: Map<String, String>, readable: Boolean, store: () -> Store, now: LocalDateTime = Format.nowLocal()): OwnActionReply {
        val code = codeOf(action)
        if (!readable) {
            runCatching { TechLog.event("acciones", code ?: "desconocida", "iphone-bloqueado") }
            return OwnActionReply(false, "Desbloquea el iPhone y vuelve a probar: con el iPhone bloqueado AllThis no puede abrir tus datos. No se ha hecho nada.", "")
        }
        val s = store()
        if (s.loadProblem != null) {
            runCatching { TechLog.event("acciones", code ?: "desconocida", "datos-sin-abrir") }
            return OwnActionReply(false, "AllThis no ha podido abrir tus datos ahora mismo. Ábrela y vuelve a probar; no se ha hecho nada.", "")
        }
        val d = s.data.value
        val r = run(s, action, params, now, hidden = d.lockedNodes.toSet(), appLocked = d.lockOn)
        if (r.ok && !s.flush()) {
            runCatching { TechLog.event("acciones", code ?: "desconocida", "sin-guardar") }
            return OwnActionReply(false, "AllThis no ha podido guardarlo (¿falta espacio en el iPhone?). Ábrela para comprobarlo.", "")
        }
        runCatching { TechLog.event("acciones", code ?: "desconocida", if (r.ok) "hecha" else "no-hecha") }
        // Con la app cerrada nadie más lo hace: cualquier cambio puede tocar un aviso (la compra sale en el de «Al salir de casa»).
        if (r.ok && s.data.value != d) runCatching { s.tickReminders(now) }
        r.openUrl?.let { runCatching { IncomingLinks.handle(it) } }
        return r
    }

    // ───────────── Enlaces ─────────────

    /** Enlace de AllThis de una acción, con sus parámetros (escapados). */
    fun link(code: String, params: Map<String, String> = emptyMap()): String =
        "allthis://accion/$code" + if (params.isEmpty()) "" else "?" + params.entries.joinToString("&") { (k, v) -> "$k=${IncomingLinks.encodeValue(v)}" }
}
