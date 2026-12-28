package com.allthis.ios.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/**
 * Precio de la luz (PVPC) de hoy y de mañana (9-dic), de la API pública de Red Eléctrica (apidatos.ree.es; gratis y sin clave).
 * Solo se pide la fecha: no se envía nada de la persona. REE publica los precios de mañana hacia las 20:15; los de mañana solo
 * se cargan si se abre la app (o la pantalla) después: iOS no deja descargar con la app cerrada.
 *
 * Los precios son los del término de energía del PVPC 2.0TD (peajes y cargos incluidos, sin impuestos) en la hora peninsular.
 */
object Electricity {
    @Serializable
    data class Hour(
        /** Hora de inicio en la hora peninsular de REE (0–23; el día del cambio de hora puede repetirse o faltar una). */
        val hour: Int,
        /** Inicio en milisegundos (para el aviso). */
        val startMs: Long,
        /** Euros por kWh. */
        val eurKwh: Double,
    ) {
        val label: String get() = "${hour.toString().padStart(2, '0')}–${((hour + 1) % 24).toString().padStart(2, '0')}"
    }

    @Serializable
    data class Day(val date: String, val hours: List<Hour>, val downloadedAt: Long)

    /** Hora a la que REE suele tener ya los precios de mañana (minutos del día). */
    const val TOMORROW_FROM = 20 * 60 + 15

    private val json = Json { ignoreUnknownKeys = true }

    fun url(date: LocalDate, to: LocalDate = date): String =
        "https://apidatos.ree.es/es/datos/mercados/precios-mercados-tiempo-real?start_date=${date}T00:00&end_date=${to}T23:59&time_trunc=hour"

    /**
     * Precios de [date] de la respuesta de REE (la serie «PVPC», id 1001; €/MWh → €/kWh). null si no hay PVPC de ese día (aún sin
     * publicar, error o respuesta de otra cosa). Si una hora llegase partida (cuartos de hora), se hace la media.
     */
    fun parse(text: String, date: String): List<Hour>? = parseDays(text)?.get(date)

    /** Como [parse], con todos los días que traiga la respuesta. */
    fun parseDays(text: String): Map<String, List<Hour>>? {
        val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return null
        val included = (root["included"] as? JsonArray) ?: return null
        val pvpc = included.mapNotNull { it as? JsonObject }.firstOrNull { o ->
            (o["id"] as? JsonPrimitive)?.content == "1001" || (o["type"] as? JsonPrimitive)?.content?.startsWith("PVPC") == true
        } ?: return null
        val values = runCatching { pvpc["attributes"]!!.jsonObject["values"]!!.jsonArray }.getOrNull() ?: return null
        data class Raw(val dt: String, val v: Double)
        val raw = values.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val v = (o["value"] as? JsonPrimitive)?.doubleOrNull ?: return@mapNotNull null
            val dt = (o["datetime"] as? JsonPrimitive)?.content ?: return@mapNotNull null
            if (dt.length < 19) null else Raw(dt, v)
        }
        if (raw.isEmpty()) return null
        // Se agrupa por inicio de la hora con su desfase («…T02:00:00.000+02:00» y «…+01:00» son dos horas distintas el día del cambio).
        return raw.groupBy { it.dt.substring(0, 13) + it.dt.takeLast(6) }.mapNotNull { (_, list) ->
            val first = list.first().dt
            val ms = startMs(first) ?: return@mapNotNull null
            first.substring(0, 10) to Hour(first.substring(11, 13).toInt(), ms, list.sumOf { it.v } / list.size / 1000.0)
        }.groupBy({ it.first }, { it.second }).mapValues { (_, h) -> h.sortedBy { it.startMs } }
    }

    /** «2026-12-08T03:00:00.000+01:00» → milisegundos. */
    @OptIn(kotlin.time.ExperimentalTime::class)
    internal fun startMs(dt: String): Long? = runCatching {
        val date = LocalDate.parse(dt.substring(0, 10))
        val h = dt.substring(11, 13).toInt()
        val m = dt.substring(14, 16).toInt()
        val off = dt.takeLast(6)
        val sign = if (off[0] == '-') -1 else 1
        val offMin = sign * (off.substring(1, 3).toInt() * 60 + off.substring(4, 6).toInt())
        LocalDateTime(date, LocalTime(h, m)).toInstant(TimeZone.UTC).toEpochMilliseconds() - offMin * 60_000L
    }.getOrNull()

    /** Las [n] horas más baratas, de la más barata a la menos. */
    fun cheapest(hours: List<Hour>, n: Int = 3): List<Hour> = hours.sortedWith(compareBy<Hour> { it.eurKwh }.thenBy { it.startMs }).take(n)

    fun mostExpensive(hours: List<Hour>): Hour? = hours.maxByOrNull { it.eurKwh }

    /** 0 barata, 1 media, 2 cara: por tercios del día (para los colores). */
    fun level(hours: List<Hour>, h: Hour): Int {
        val sorted = hours.map { it.eurKwh }.sorted()
        if (sorted.size < 3) return 1
        val low = sorted[sorted.size / 3]
        val high = sorted[sorted.size * 2 / 3]
        return when { h.eurKwh < low -> 0; h.eurKwh >= high -> 2; else -> 1 }
    }

    /** «0,123 €/kWh». */
    fun price(eurKwh: Double): String {
        val milli = kotlin.math.round(eurKwh * 1000).toLong()
        return "${milli / 1000},${(milli % 1000).toString().padStart(3, '0')} €/kWh"
    }

    /** La hora en curso de [day] (la última que ha empezado). */
    fun current(day: Day, nowMs: Long): Hour? = day.hours.lastOrNull { it.startMs <= nowMs }?.takeIf { nowMs - it.startMs < 3_600_000 }

    /**
     * Hora para avisar: la más barata del día que no cae en las horas de descanso (si están puestas); si todas caen, ninguna.
     * Así no suena a las 4 de la madrugada.
     */
    fun notifyHour(d: AppData, day: Day): Hour? =
        day.hours.filter { h -> !d.quietOn || !Quiet.contains(Time.local(h.startMs).time, d.quietFrom, d.quietTo) }
            .minWithOrNull(compareBy<Hour> { it.eurKwh }.thenBy { it.startMs })

    /**
     * ¿Está en uso? La tarjeta del Inicio ([AppData.lightOn]) y el aviso de la hora más barata ([AppData.lightNotify]) son
     * independientes (9-dic): con cualquiera de los dos se descargan los precios y sale el apartado del resumen de la mañana.
     */
    fun active(d: AppData): Boolean = d.lightOn || d.lightNotify

    /** Avisos del día (solo con «Avisarme de la hora más barata» encendido y los precios ya descargados; no hace falta la tarjeta del Inicio). */
    fun reminders(d: AppData, now: LocalDateTime, days: List<Day> = source()): List<PlannedReminder> {
        if (!d.lightNotify) return emptyList()
        val nowMs = Time.millis(now)
        return days.mapNotNull { day ->
            val h = notifyHour(d, day) ?: return@mapNotNull null
            if (h.startMs <= nowMs) return@mapNotNull null
            PlannedReminder("${ReminderPlan.PREFIX}light.${day.date}", "Empieza la hora más barata de la luz",
                "De ${h.label} h (hora peninsular): ${price(h.eurKwh)}, sin impuestos. Buen momento para la lavadora o el lavavajillas.", Time.local(h.startMs))
        }
    }

    /** Líneas del resumen de la mañana para [date] (vacío si no hay precios descargados de ese día). */
    fun summaryLines(date: LocalDate, days: List<Day> = source()): List<String> {
        val day = days.firstOrNull { it.date == date.toString() } ?: return emptyList()
        if (day.hours.isEmpty()) return emptyList()
        val cheap = cheapest(day.hours)
        val top = mostExpensive(day.hours)!!
        return listOf(
            "Más baratas: " + cheap.sortedBy { it.startMs }.joinToString(", ") { it.label } + " (desde ${price(cheap.first().eurKwh)})",
            "Más cara: ${top.label} (${price(top.eurKwh)})",
        )
    }

    /** De dónde salen los precios guardados (en las pruebas se cambia por unos fijos). */
    internal var source: () -> List<Day> = { ElectricityCache.all() }

    // ── Descarga ──

    /** Estado de la descarga para la pantalla: [loading] y el último mensaje (null = todo bien). */
    data class Status(val loading: Boolean = false, val message: String? = null, val version: Int = 0)

    private val _status = MutableStateFlow(Status())
    val status: StateFlow<Status> = _status

    /** Qué días hay que pedir: hoy si falta y, desde las 20:15, mañana si falta. */
    fun missing(now: LocalDateTime, have: Set<String>): List<LocalDate> {
        val today = now.date
        val out = mutableListOf<LocalDate>()
        if (today.toString() !in have) out += today
        if (now.hour * 60 + now.minute >= TOMORROW_FROM) today.plus(1, DateTimeUnit.DAY).let { if (it.toString() !in have) out += it }
        return out
    }

    /**
     * Descarga lo que falte (o, con [force], hoy y mañana otra vez) y lo guarda en la caché. Las respuestas llegan en el hilo
     * principal ([Net.get]).
     */
    fun refresh(now: LocalDateTime, force: Boolean = false, onDone: () -> Unit = {}) {
        val have = if (force) emptySet() else source().map { it.date }.toSet()
        val want = if (force) listOf(now.date, now.date.plus(1, DateTimeUnit.DAY)) else missing(now, have)
        if (want.isEmpty() || _status.value.loading) { onDone(); return }
        _status.value = _status.value.copy(loading = true, message = null)
        var pending = want.size
        var todayFailed = false
        var tomorrowMissing = false
        want.forEach { date ->
            Net.get(url(date)) { text ->
                val hours = text?.let { parse(it, date.toString()) }
                if (hours != null && hours.isNotEmpty()) ElectricityCache.save(Day(date.toString(), hours, Store.now()))
                else if (date == now.date) todayFailed = true else tomorrowMissing = true
                pending--
                if (pending == 0) {
                    val msg = when {
                        todayFailed -> "No se han podido descargar los precios de hoy (¿sin conexión?). Prueba otra vez más tarde."
                        tomorrowMissing && force -> "REE aún no ha publicado los precios de mañana (suele hacerlo hacia las 20:15)."
                        else -> null
                    }
                    _status.value = Status(loading = false, message = msg, version = _status.value.version + 1)
                    onDone()
                }
            }
        }
    }

    /** Solo para las pruebas. */
    fun resetStatus() { _status.value = Status() }
}

/**
 * Precios guardados en Library/Caches/luz (uno por día; se guardan los 3 últimos días). Es el dato público de REE: no lleva nada
 * de la persona. iOS puede vaciar esta carpeta; entonces se vuelve a descargar.
 */
internal object ElectricityCache {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private fun dir() = AppDisk.caches() + "/luz"
    private fun path(date: String) = dir() + "/pvpc-$date.json"

    fun save(day: Electricity.Day): Boolean {
        val ok = AppDisk.writeText(path(day.date), json.encodeToString(Electricity.Day.serializer(), day))
        // Solo los 3 días más recientes.
        AppDisk.list(dir()).filter { it.path.endsWith(".json") }.sortedByDescending { it.path }.drop(3).forEach { AppDisk.delete(it.path) }
        return ok
    }

    fun all(): List<Electricity.Day> = AppDisk.list(dir()).filter { it.path.endsWith(".json") }.mapNotNull { e ->
        AppDisk.readText(e.path)?.let { t -> runCatching { json.decodeFromString(Electricity.Day.serializer(), t) }.getOrNull() }
    }.sortedBy { it.date }

    fun clear() = AppDisk.list(dir()).forEach { AppDisk.delete(it.path) }
}

/**
 * «Mostrar en el Inicio»: solo la tarjeta. Al encenderlo se descarga de REE (solo la fecha); al apagarlo no se borra nada ni se
 * apaga el aviso (9-dic: antes lo apagaba sin decirlo y al volver a encender la tarjeta el aviso no volvía).
 */
fun Store.setLightOn(on: Boolean) = update { it.copy(lightOn = on) }
/** «Avisarme de la hora más barata»: independiente de la tarjeta; también descarga los precios (solo la fecha). */
fun Store.setLightNotify(on: Boolean) = update { it.copy(lightNotify = on) }
