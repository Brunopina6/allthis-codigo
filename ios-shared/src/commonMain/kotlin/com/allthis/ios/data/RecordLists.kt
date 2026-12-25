package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

// =====================================================================================================
// Listas dentro de un registro (equipaje e itinerario de un viaje, citas de una mascota, pasos de una rutina),
// cita médica con hora, inventario con marca/modelo/serie, «contador cambiado», periodos de «última vez» y días
// del ciclo. Todo se guarda en [Rec.extra] (texto o JSON) sin tocar los campos que ya existían.
// Como en Android: core-organize (Records.kt `Itinerary`, Planner.kt `Every`/`Nag`, Supplies.kt) y feature-records.
// =====================================================================================================

/** Lista guardada como JSON en un campo extra. Si el texto no se puede leer, se trata como vacía (sin borrar nada). */
internal object ExtraJson {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    fun <T> read(text: String, ser: KSerializer<T>): List<T> =
        if (text.isBlank()) emptyList() else runCatching { json.decodeFromString(ListSerializer(ser), text) }.getOrElse { emptyList() }
    fun <T> write(list: List<T>, ser: KSerializer<T>): String = json.encodeToString(ListSerializer(ser), list)
    fun <T> put(r: Rec, key: String, list: List<T>, ser: KSerializer<T>): Rec =
        r.copy(extra = if (list.isEmpty()) r.extra - key else r.extra + (key to write(list, ser)))
}

/** Algo que llevar en un viaje (casilla). */
@Serializable
data class PackItem(val text: String, val done: Boolean = false)

/** Parada del itinerario: día, hora (HH:MM o vacía), qué, dónde y nota. */
@Serializable
data class TripStop(val id: String, val date: String? = null, val time: String = "", val title: String, val place: String = "", val note: String = "")

/** Viajes: equipaje con casillas e itinerario por día y hora (como Android), y aviso opcional antes de cada parada. */
object TripPlan {
    internal const val PACK = "pack"
    internal const val ITINERARY = "itin"
    internal const val REMIND = "itinRemind"
    /** Paradas con aviso como mucho por viaje (iOS guarda 64 avisos en total). */
    internal const val MAX_REMINDERS = 6
    /** Solo se avisa de las paradas de los próximos días. */
    internal const val REMIND_DAYS = 14
    val remindOptions = listOf("Sin aviso", "15 min antes", "30 min antes", "1 hora antes", "2 horas antes")

    private val time = Regex("^([01]?\\d|2[0-3])[:.h]([0-5]\\d)$")

    /** «9:30», «09.30» o «9h30» → 09:30. Cualquier otra cosa (o vacío) = sin hora. */
    fun parseTime(text: String?): LocalTime? = time.find(text?.trim().orEmpty())?.let { LocalTime(it.groupValues[1].toInt(), it.groupValues[2].toInt()) }

    fun pack(r: Rec): List<PackItem> = ExtraJson.read(r.x(PACK), PackItem.serializer())
    fun withPack(r: Rec, l: List<PackItem>): Rec = ExtraJson.put(r, PACK, l, PackItem.serializer())
    fun stops(r: Rec): List<TripStop> = ExtraJson.read(r.x(ITINERARY), TripStop.serializer())
    fun withStops(r: Rec, l: List<TripStop>): Rec = ExtraJson.put(r, ITINERARY, l, TripStop.serializer())

    /** Minutos de antelación del aviso de cada parada, o null si no se quiere aviso (lo normal, como en Android). */
    fun remindMinutes(r: Rec): Int? = r.x(REMIND).let { if (it.isBlank() || it == remindOptions.first()) null else Lead.parse(it) }

    /** Por día (en orden; sin día al final) y, dentro de cada día, por hora; lo que no tiene hora va al final del día. */
    fun byDay(stops: List<TripStop>): List<Pair<String?, List<TripStop>>> =
        stops.groupBy { Days.parse(it.date)?.toString() }.toList()
            .sortedBy { it.first ?: "9999" }
            .map { (d, l) -> d to l.sortedWith(compareBy<TripStop>({ parseTime(it.time) == null }, { parseTime(it.time) })) }

    /** Número de día dentro del viaje (el de ida es el 1). */
    fun dayNumber(tripStart: String?, day: String?): Int? {
        val s = Days.parse(tripStart) ?: return null
        val d = Days.parse(day) ?: return null
        return if (d < s) null else s.daysUntil(d) + 1
    }

    fun at(s: TripStop): LocalDateTime? {
        val d = Days.parse(s.date) ?: return null
        val t = parseTime(s.time) ?: return null
        return LocalDateTime(d, t)
    }

    /** «Equipaje: 2 de 5» (vacío si no hay nada). */
    fun packText(r: Rec): String = pack(r).let { l -> if (l.isEmpty()) "" else "equipaje ${l.count { it.done }} de ${l.size}" }
}

/** Cita de una mascota (veterinario, vacuna, desparasitación…). */
@Serializable
data class PetEvent(val id: String, val kind: String = "Veterinario", val title: String, val date: String? = null, val done: Boolean = false, val notify: Boolean = true, val note: String = "")

/** Mascotas: varias citas con aviso el día de cada una (como `PET_EVENT` de Android). */
object PetEvents {
    internal const val EVENTS = "events"
    val kinds = listOf("Veterinario", "Vacuna", "Desparasitación", "Otro")
    /** Citas con aviso como mucho por mascota. */
    internal const val MAX_REMINDERS = 3

    fun list(r: Rec): List<PetEvent> = ExtraJson.read(r.x(EVENTS), PetEvent.serializer())
    fun withList(r: Rec, l: List<PetEvent>): Rec = ExtraJson.put(r, EVENTS, l, PetEvent.serializer())

    /** Pendientes, de la más próxima a la más lejana (sin fecha al final). */
    fun pending(r: Rec): List<PetEvent> = list(r).filter { !it.done }.sortedBy { it.date ?: "9999" }

    /** La cita más próxima: la de «Próxima vacuna o cita» de siempre o la primera pendiente de la lista. */
    fun nextDate(r: Rec): String? = (listOfNotNull(r.endDate) + pending(r).mapNotNull { it.date }).minOrNull()

    fun badge(r: Rec, today: LocalDate): Badge? {
        val next = pending(r).firstOrNull { it.date != null }
        val fromList = next?.date
        val legacy = r.endDate
        return when {
            fromList != null && (legacy == null || fromList <= legacy) -> Days.dueBadge(fromList, today, next!!.kind, 7)
            else -> Days.dueBadge(legacy, today, "Vacuna", 7)
        }
    }
}

/** Pasos hechos un día en que la rutina no se completó (por su texto). */
@Serializable
data class StepDay(val date: String, val steps: List<String> = emptyList())

/** Rutinas: pasos marcados hoy e insistencia del aviso (como `Routines` y `Nag` de Android). */
object RoutineSteps {
    /** «AAAA-MM-DD:0,2»: pasos marcados ese día (solo cuenta el de hoy). */
    internal const val DONE = "stepsDone"
    internal const val NAG = "nag"
    /** Insiste como mucho estas veces (Android: 6), nunca en las horas de descanso. */
    internal const val NAG_MAX = 6
    val nagOptions = listOf("Una vez", "Cada 5 min", "Cada 15 min", "Cada hora")

    fun nagMinutes(r: Rec): Int? = when (r.x(NAG)) { "Cada 5 min" -> 5; "Cada 15 min" -> 15; "Cada hora" -> 60; else -> null }

    fun steps(r: Rec): List<String> = r.note.lines().map { it.trim() }.filter { it.isNotEmpty() }

    /**
     * Pasos hechos de días anteriores que no se completaron (los completos ya están en [Rec.history]): JSON con el día y
     * los pasos por su texto, como `routine_runs.doneSteps` de Android. Se importa de Android y se guarda aquí el día
     * de [DONE] cuando se empieza a marcar otro día.
     */
    internal const val LOG = "stepsLog"

    /** Día pasado de una rutina: pasos hechos de los que había ([total]) y si se completó. */
    data class PastDay(val date: String, val done: List<String>, val total: Int, val complete: Boolean)

    fun log(r: Rec): List<StepDay> = ExtraJson.read(r.x(LOG), StepDay.serializer())
    private fun withLog(r: Rec, l: List<StepDay>): Rec = ExtraJson.put(r, LOG, l.sortedBy { it.date }, StepDay.serializer())

    /** «AAAA-MM-DD» y los índices marcados de [DONE], o null. */
    private fun marked(r: Rec): Pair<String, List<Int>>? {
        val (day, list) = r.x(DONE).split(':', limit = 2).let { if (it.size == 2) it[0] to it[1] else return null }
        return day to list.split(',').mapNotNull { it.trim().toIntOrNull() }
    }

    /** Pasos marcados hoy. Si la rutina de hoy está hecha, todos. Si hoy se importó a medias de Android, esos. */
    fun done(r: Rec, today: LocalDate): Set<Int> {
        val all = steps(r)
        val n = all.size
        if (today.toString() in r.history) return (0 until n).toSet()
        marked(r)?.let { (day, list) -> if (day == today.toString()) return list.filter { it in 0 until n }.toSet() }
        val fromLog = log(r).firstOrNull { it.date == today.toString() } ?: return emptySet()
        return all.indices.filter { all[it] in fromLog.steps }.toSet()
    }

    /**
     * Días anteriores a [today], del más reciente al más antiguo: los completos (historial) y los que se dejaron a medias
     * (importados de Android o marcados aquí). Como mucho [max].
     */
    fun past(r: Rec, today: LocalDate, max: Int = 14): List<PastDay> {
        val all = steps(r)
        val t = today.toString()
        val partial = log(r).associate { it.date to it.steps }.toMutableMap()
        marked(r)?.let { (day, list) -> if (day < t && list.isNotEmpty()) partial[day] = list.filter { it in all.indices }.map { all[it] } }
        val complete = r.history.filter { it < t }.toSet()
        return (complete + partial.keys.filter { it < t }).sortedDescending().take(max).map { d ->
            if (d in complete) PastDay(d, all, all.size, true) else PastDay(d, partial[d].orEmpty(), all.size, false)
        }
    }

    /** Marca o desmarca un paso. Con todos marcados, la rutina de hoy queda hecha; al desmarcar uno, deja de estarlo. */
    fun toggle(r: Rec, index: Int, today: LocalDate): Rec {
        val all = steps(r)
        val n = all.size
        if (index !in 0 until n) return r
        val cur = done(r, today).toMutableSet()
        if (!cur.add(index)) cur.remove(index)
        val t = today.toString()
        val allDone = cur.size == n
        // Lo marcado otro día que no se completó pasa a los días anteriores (no se pierde); lo de hoy deja de ir allí.
        val kept = log(r).filter { it.date != t }.toMutableList()
        marked(r)?.let { (day, list) ->
            val names = list.filter { it in 0 until n }.map { all[it] }
            if (day != t && day !in r.history && names.isNotEmpty() && kept.none { it.date == day }) kept += StepDay(day, names)
        }
        val base = if (kept == log(r)) r else withLog(r, kept)
        val marked = base.copy(extra = base.extra + (DONE to "$t:" + cur.sorted().joinToString(",")))
        return when {
            allDone && t !in r.history -> marked.copy(history = r.history + t, date = t)
            !allDone && t in r.history -> (r.history - t).let { h -> marked.copy(history = h, date = h.maxOrNull() ?: r.date.takeIf { it != t }) }
            else -> marked
        }
    }
}

/** Citas médicas con hora y aviso N minutos antes (como `HealthAppointment.remindMinutesBefore` de Android). */
object Appointments {
    internal const val TIME = "time"
    internal const val REMIND = "remind"
    /** La primera es la de siempre (sin elegir nada): el día antes. */
    val remindOptions = listOf("1 día antes", "Sin aviso", "30 min antes", "1 hora antes", "2 horas antes", "2 días antes")

    fun time(r: Rec): LocalTime? = HourMin.parse(r.x(TIME))

    /** Cualquier antelación escrita («45 min antes», «3 días antes»…); vacío o ilegible, el día antes (lo de siempre). */
    fun minutesBefore(r: Rec): Int? = when (val v = r.x(REMIND)) { "Sin aviso" -> null; "" -> 1440; else -> Lead.parse(v) ?: 1440 }

    /** Antelación de Android en minutos (0 = sin aviso) → texto del iPhone. */
    fun remindText(minutes: Long): String = if (minutes <= 0) "Sin aviso" else Lead.text(minutes.coerceAtMost(Lead.MAX_MINUTES.toLong()).toInt())

    /**
     * Cuándo avisar. Con hora: la hora de la cita menos los minutos elegidos. Sin hora: los días elegidos antes a la hora
     * de los avisos (y si se eligieron minutos, el mismo día a esa hora).
     */
    fun reminderAt(r: Rec, reminderHour: Int): LocalDateTime? {
        val day = Days.parse(r.date) ?: return null
        val m = minutesBefore(r) ?: return null
        val t = time(r)
        return if (t != null) HourMin.plusMinutes(LocalDateTime(day, t), -m)
        else LocalDateTime(day.plus(-(m / 1440), DateTimeUnit.DAY), LocalTime(reminderHour.coerceIn(0, 23), 0))
    }

    fun reminderText(r: Rec, at: LocalDateTime): String {
        val day = Days.parse(r.date) ?: return "Cita de ${r.title}"
        val n = at.date.daysUntil(day)
        val whenText = when (n) { 0 -> "hoy"; 1 -> "mañana"; else -> "el ${Format.date(day.toString())}" }
        return "Cita de ${r.title} $whenText" + (time(r)?.let { " a las ${HourMin.text(it)}" } ?: "") + r.place.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
    }
}

/** Inventario: marca, modelo, número de serie y tienda como campos propios. */
object InventoryFields {
    internal const val BRAND = "brand"
    internal const val MODEL = "model"
    internal const val SERIAL = "serial"
    internal const val SHOP = "shop"

    /** Prefijos que se reconocen en la nota (los que escribía la importación de Android y los obvios). */
    private val prefixes = listOf(SERIAL to listOf("N.º de serie", "Nº de serie", "Número de serie"), BRAND to listOf("Marca"), MODEL to listOf("Modelo"), SHOP to listOf("Tienda"))

    /**
     * Pasa a su campo las líneas de la nota que lo dicen sin duda («N.º de serie: X», «Marca: X», «Modelo: X»,
     * «Tienda: X»): solo si el campo está vacío y la línea aparece una vez. Lo demás (p. ej. «Bosch Serie 4», que
     * no dice qué es marca y qué modelo) se queda en la nota.
     */
    fun migrate(r: Rec): Rec {
        if (r.kind != "inventory" || r.note.isBlank()) return r
        var lines = r.note.lines()
        var extra = r.extra
        for ((key, names) in prefixes) {
            if (extra[key].orEmpty().isNotBlank()) continue
            val hits = lines.withIndex().mapNotNull { (i, l) ->
                names.firstNotNullOfOrNull { p -> l.trim().takeIf { it.startsWith("$p:", ignoreCase = true) }?.substring(p.length + 1)?.trim() }?.takeIf { it.isNotEmpty() }?.let { i to it }
            }
            if (hits.size != 1) continue
            extra = extra + (key to hits[0].second)
            lines = lines.filterIndexed { i, _ -> i != hits[0].first }
        }
        return if (extra == r.extra) r else r.copy(note = lines.joinToString("\n").trim(), extra = extra)
    }

    fun line(r: Rec): String = listOf(r.x(BRAND), r.x(MODEL)).filter { it.isNotBlank() }.joinToString(" ")
}

/** «Última vez»: periodos en días, semanas, meses o años (como `Every` de Android). [Rec.everyDays] guarda el número. */
object LastTimeEvery {
    internal const val UNIT = "everyUnit"
    val units = listOf("Días", "Semanas", "Meses", "Años")

    fun unit(r: Rec): String = r.x(UNIT).takeIf { it in units } ?: "Días"

    fun next(r: Rec): LocalDate? {
        val last = Days.parse(r.date) ?: return null
        val n = r.everyDays?.takeIf { it > 0 } ?: return null
        return when (unit(r)) {
            "Semanas" -> last.plus(n * 7, DateTimeUnit.DAY)
            "Meses" -> last.plus(n, DateTimeUnit.MONTH)
            "Años" -> last.plus(n, DateTimeUnit.YEAR)
            else -> last.plus(n, DateTimeUnit.DAY)
        }
    }

    /** Días aproximados del periodo (para «toca pronto»). */
    fun approxDays(r: Rec): Int? {
        val n = r.everyDays?.takeIf { it > 0 } ?: return null
        return n * when (unit(r)) { "Semanas" -> 7; "Meses" -> 30; "Años" -> 365; else -> 1 }
    }

    /** «cada 3 meses», «cada semana». */
    fun label(r: Rec): String? {
        val n = r.everyDays?.takeIf { it > 0 } ?: return null
        val (one, many) = when (unit(r)) { "Semanas" -> "semana" to "semanas"; "Meses" -> "mes" to "meses"; "Años" -> "año" to "años"; else -> "día" to "días" }
        return if (n == 1) "cada $one" else "cada $n $many"
    }
}

/** Suministros: lectura con «contador cambiado» (empieza de cero; el tramo anterior no se puede calcular). */
object MeterChange {
    internal const val KEY = "meterChanged"
    val options = listOf("No", "Sí")
    fun changed(r: Rec): Boolean = r.x(KEY) == "Sí"
}

/** Días del ciclo con flujo, síntomas y ánimo (como `CycleDay` de Android). Datos de salud: nunca en el buscador ni en resúmenes. */
object CycleDays {
    internal const val SYMPTOMS = "symptoms"
    internal const val MOOD = "mood"
    /** «Sí» si hubo relaciones ese día (como `CycleDay.sex` de Android). */
    internal const val SEX = "sex"
    /** Solo cuenta con [SEX]: «Con protección» o «Sin protección» (como `Protection`). */
    internal const val PROTECTION = "protection"
    val sexOptions = listOf("No", "Sí")
    val protections = listOf("Sin anotar", "Con protección", "Sin protección")

    fun sex(r: Rec): Boolean = r.x(SEX) == "Sí"
    fun protection(r: Rec): String? = if (sex(r)) r.x(PROTECTION).takeIf { it in protections && it != protections.first() } else null
    /** «relaciones (con protección)», o vacío. */
    fun sexText(r: Rec): String = if (!sex(r)) "" else "relaciones" + (protection(r)?.let { " (${it.lowercase()})" } ?: "")
    /** Manchado: no inicia una regla ni se pinta como tal fuera de una (hueco 27). */
    internal const val SPOTTING = "Manchado"
    val flows = listOf("Sin sangrado", SPOTTING, "Ligero", "Medio", "Abundante")
    // Las listas solo crecen por el final (11-dic): lo guardado antes sigue valiendo y ninguna opción lleva comas (se guardan separadas por comas).
    val symptoms = listOf("Dolor abdominal", "Dolor de cabeza", "Hinchazón", "Pecho sensible", "Acné", "Dolor de espalda", "Náuseas", "Cansancio", "Antojos",
        "Cólicos", "Insomnio", "Mareo", "Diarrea", "Estreñimiento")
    val moods = listOf("Sin anotar", "Bien", "Tranquila", "Sensible", "Irritable", "Triste", "Ansiosa", "Con energía", "Cambiante")

    fun symptomsOf(r: Rec): List<String> = r.x(SYMPTOMS).split(',').map { it.trim() }.filter { it.isNotEmpty() }

    /** Síntomas más frecuentes de los últimos [days] días. */
    fun summary(l: List<Rec>, today: LocalDate, days: Int = 90): String? {
        val from = today.plus(-days, DateTimeUnit.DAY).toString()
        val recent = l.filter { (it.date ?: "") >= from && (it.date ?: "") <= today.toString() }
        if (recent.isEmpty()) return null
        val top = recent.flatMap { symptomsOf(it) }.groupingBy { it }.eachCount().entries.sortedWith(compareBy({ -it.value }, { it.key })).take(3)
        return "${recent.size} día${if (recent.size == 1) "" else "s"} anotado${if (recent.size == 1) "" else "s"} en los últimos $days días" +
            if (top.isEmpty()) "" else "\nMás frecuentes: " + top.joinToString(", ") { "${it.key.lowercase()} (${it.value})" }
    }
}

/** Arreglos al leer los datos: pasan a su campo lo que estaba en la nota solo si no hay duda. No borran nada. */
internal object RecordMigrations {
    private val placeTime = Regex("^(.*?)\\s*·\\s*(\\d{1,2}:\\d{2})$")

    fun apply(r: Rec): Rec = when (r.kind) {
        "inventory" -> InventoryMaint.migrate(InventoryFields.migrate(r))
        "appointment" -> appointment(r)
        "trip" -> trip(r)
        "errand" -> ErrandHistory.migrate(r)
        else -> r
    }

    /** La importación de Android dejaba «Centro · 10:30» (o solo «10:30») en «Centro y hora». */
    private fun appointment(r: Rec): Rec {
        if (r.x(Appointments.TIME).isNotBlank()) return r
        val p = r.place.trim()
        HourMin.parse(p)?.let { return r.copy(place = "", extra = r.extra + (Appointments.TIME to HourMin.text(it))) }
        val m = placeTime.find(p) ?: return r
        val t = HourMin.parse(m.groupValues[2]) ?: return r
        return r.copy(place = m.groupValues[1].trim(), extra = r.extra + (Appointments.TIME to HourMin.text(t)))
    }

    /** Equipaje que la importación de Android dejaba en la nota como «☑ …» / «☐ …». */
    private fun trip(r: Rec): Rec {
        if (r.x(TripPlan.PACK).isNotBlank()) return r
        val lines = r.note.lines()
        val items = lines.mapNotNull { l ->
            val t = l.trim()
            when {
                t.startsWith("☑ ") -> PackItem(t.removePrefix("☑ ").trim(), true)
                t.startsWith("☐ ") -> PackItem(t.removePrefix("☐ ").trim(), false)
                else -> null
            }?.takeIf { it.text.isNotEmpty() }
        }
        if (items.isEmpty()) return r
        val rest = lines.filterNot { it.trim().startsWith("☑ ") || it.trim().startsWith("☐ ") }.joinToString("\n").trim()
        return TripPlan.withPack(r.copy(note = rest), items)
    }
}

/** Texto que se puede buscar de lo que hay en [Rec.extra] (marca, n.º de serie, equipaje, itinerario, citas de la mascota). */
internal object RecordText {
    fun searchable(r: Rec): String = when (r.kind) {
        "inventory" -> listOf(InventoryFields.BRAND, InventoryFields.MODEL, InventoryFields.SERIAL, InventoryFields.SHOP, InventoryMore.CATEGORY, InventoryMore.TEMPLATE).joinToString(" ") { r.x(it) } +
            InventoryMaint.list(r).joinToString("") { " " + InventoryMaint.title(it) + " " + it.note }
        "trip" -> (TripPlan.pack(r).map { it.text } + TripPlan.stops(r).flatMap { listOf(it.title, it.place, it.note) }).joinToString(" ")
        "pet" -> PetEvents.list(r).joinToString(" ") { "${it.kind} ${it.title} ${it.note}" }
        "errand" -> r.entries.joinToString(" ") { it.note }
        else -> ""
    }
}

/** Avisos de las listas: paradas del itinerario, citas médicas con hora, citas de mascotas e insistencia de rutinas. */
internal object ListReminders {
    fun plan(d: AppData, now: LocalDateTime, body: (String, String) -> String): List<Pair<String, PlannedReminder>> {
        val out = mutableListOf<Pair<String, PlannedReminder>>()
        val p = ReminderPlan.PREFIX
        val time = LocalTime(d.reminderHour.coerceIn(0, 23), 0)
        val horizon = now.date.plus(TripPlan.REMIND_DAYS, DateTimeUnit.DAY)
        d.records.forEach { r ->
            when (r.kind) {
                "trip" -> {
                    val m = TripPlan.remindMinutes(r) ?: return@forEach
                    TripPlan.stops(r).mapNotNull { s -> TripPlan.at(s)?.let { s to it } }
                        .filter { (_, at) -> at > now && at.date <= horizon }.sortedBy { it.second }.take(TripPlan.MAX_REMINDERS)
                        .forEach { (s, at) ->
                            val text = "${r.title}: ${s.title} a las ${HourMin.text(at.time)}" + s.place.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                            out += "trip.${r.id}.${s.id}" to PlannedReminder("${p}rec.${r.id}.stop.${s.id}", "Itinerario", body("travel.trips", text), HourMin.plusMinutes(at, -m))
                        }
                }
                "appointment" -> {
                    val at = Appointments.reminderAt(r, d.reminderHour) ?: return@forEach
                    out += "appt.${r.id}" to PlannedReminder("${p}rec.${r.id}", "Cita médica", body("health.main", Appointments.reminderText(r, at)), at)
                }
                "pet" -> PetEvents.pending(r).filter { it.notify && it.date != null && it.date >= now.date.toString() }.take(PetEvents.MAX_REMINDERS).forEach { e ->
                    out += "pet.${r.id}.${e.id}" to PlannedReminder("${p}rec.${r.id}.pet.${e.id}", "Mascotas", body("family.pets", "${e.kind}: ${e.title} (${r.title})"), LocalDateTime(Days.parse(e.date)!!, time))
                }
            }
        }
        return out
    }
}

// ---------------- Cambios desde la ficha (se guardan al momento) ----------------

private fun listId() = Store.now().toString(36) + kotlin.random.Random.nextInt(0, 1 shl 24).toString(36)

internal fun Store.editRec(id: String, f: (Rec) -> Rec) { update { d -> d.copy(records = d.records.map { if (it.id == id) f(it) else it }) }; dropStaleUndo() }

/** Añade algo al equipaje (sin repetir lo que ya está). */
fun Store.addPackItem(id: String, text: String) = editRec(id) { r ->
    val t = text.trim()
    val l = TripPlan.pack(r)
    if (t.isEmpty() || l.any { it.text.equals(t, ignoreCase = true) }) r else TripPlan.withPack(r, l + PackItem(t))
}
fun Store.togglePackItem(id: String, index: Int) = editRec(id) { r ->
    TripPlan.withPack(r, TripPlan.pack(r).mapIndexed { i, p -> if (i == index) p.copy(done = !p.done) else p })
}
fun Store.removePackItem(id: String, index: Int) = editRec(id) { r -> TripPlan.withPack(r, TripPlan.pack(r).filterIndexed { i, _ -> i != index }) }

/** Guarda una parada del itinerario (nueva si no tiene id). */
fun Store.saveTripStop(id: String, stop: TripStop) = editRec(id) { r ->
    val l = TripPlan.stops(r)
    val s = stop.copy(title = stop.title.trim(), place = stop.place.trim(), note = stop.note.trim(),
        time = TripPlan.parseTime(stop.time)?.let { HourMin.text(it) } ?: "")
    TripPlan.withStops(r, if (s.id.isNotBlank() && l.any { it.id == s.id }) l.map { if (it.id == s.id) s else it } else l + s.copy(id = listId()))
}
fun Store.removeTripStop(id: String, stopId: String) = editRec(id) { r -> TripPlan.withStops(r, TripPlan.stops(r).filterNot { it.id == stopId }) }

fun Store.addPetEvent(id: String, e: PetEvent) = editRec(id) { r -> PetEvents.withList(r, PetEvents.list(r) + e.copy(id = listId(), title = e.title.trim().ifBlank { e.kind })) }
fun Store.togglePetEvent(id: String, eventId: String) = editRec(id) { r -> PetEvents.withList(r, PetEvents.list(r).map { if (it.id == eventId) it.copy(done = !it.done) else it }) }
fun Store.removePetEvent(id: String, eventId: String) = editRec(id) { r -> PetEvents.withList(r, PetEvents.list(r).filterNot { it.id == eventId }) }

/** Marca o desmarca un paso de la rutina de hoy. */
fun Store.toggleRoutineStep(id: String, index: Int, today: LocalDate = Format.today()) = editRec(id) { r -> RoutineSteps.toggle(r, index, today) }
