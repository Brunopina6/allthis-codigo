package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.coroutines.async
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Transporte público de Euskadi con los datos abiertos de Moveuskadi (Gobierno Vasco, CC BY 4.0, sin clave):
 * horarios GTFS por operador, que se descargan solo cuando se piden, y tiempo real GTFS-RT cuando el operador lo publica.
 * Nada se inventa: una salida es «Horario» si solo está en el horario y «En directo» si el operador ha mandado su retraso.
 */
object TransitIndex {
    const val GTFS_INDEX = "https://opendata.euskadi.eus/transport/moveuskadi/data-index-gtfs.json"
    const val RT_INDEX = "https://opendata.euskadi.eus/transport/moveuskadi/data-index-gtfs-rt.json"
    const val SOURCE = "Moveuskadi · Gobierno Vasco (CC BY 4.0)"

    data class Feed(val name: String, val gtfs: String, val tripUpdates: String? = null, val positions: String? = null)

    /** Operadores del índice oficial, por nombre. Un índice ilegible da lista vacía (y la pantalla lo dice), nunca uno inventado. */
    fun parse(gtfsJson: String?, rtJson: String?): List<Feed> {
        val g = runCatching { Json.parseToJsonElement(gtfsJson ?: return emptyList()).jsonObject["data"]!!.jsonObject }.getOrNull() ?: return emptyList()
        val rt = runCatching { Json.parseToJsonElement(rtJson ?: "").jsonObject["data"]!!.jsonObject }.getOrNull()
        fun urls(o: kotlinx.serialization.json.JsonElement?) = runCatching { o!!.jsonArray.map { it.jsonObject["url"]!!.jsonPrimitive.content } }.getOrDefault(emptyList())
        return g.entries.mapNotNull { (name, v) ->
            val gtfs = urls(v).firstOrNull { it.endsWith(".zip") } ?: return@mapNotNull null
            val r = urls(rt?.get(name))
            Feed(
                name, gtfs,
                tripUpdates = r.firstOrNull { "trip_update" in it.lowercase() || "tripupdate" in it.lowercase() },
                positions = r.firstOrNull { "position" in it.lowercase() },
            )
        }.sortedBy { it.name.lowercase() }
    }
}

/** Lector de CSV de GTFS (comillas dobles incluidas). */
object GtfsCsv {
    fun split(line: String): List<String> {
        if ('"' !in line) return line.split(',')
        val out = ArrayList<String>()
        val cur = StringBuilder()
        var quoted = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                quoted && c == '"' && i + 1 < line.length && line[i + 1] == '"' -> { cur.append('"'); i++ }
                c == '"' -> quoted = !quoted
                c == ',' && !quoted -> { out += cur.toString(); cur.clear() }
                else -> cur.append(c)
            }
            i++
        }
        out += cur.toString()
        return out
    }

    /** Filas como mapas por nombre de columna. Quita el BOM y los finales de línea de Windows. */
    fun rows(text: String): List<Map<String, String>> {
        val lines = text.removePrefix("﻿").split('\n').map { it.trimEnd('\r') }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return emptyList()
        val head = split(lines.first()).map { it.trim() }
        return lines.drop(1).map { l -> val v = split(l); head.indices.associate { head[it] to (v.getOrNull(it) ?: "").trim() } }
    }
}

data class TransitStop(val id: String, val name: String, val lat: Double, val lon: Double)
data class TransitRoute(val id: String, val short: String, val long: String, val color: String)
data class TransitTrip(val id: String, val routeId: String, val serviceId: String, val headsign: String)

/** Una salida: hora del horario y, si llega, el retraso del operador (segundos; negativo = adelantado). */
data class Departure(
    val stop: TransitStop,
    val line: String,
    val headsign: String,
    val color: String,
    val scheduled: LocalDateTime,
    val tripId: String,
    val delaySec: Int? = null,
    /** De cuándo es ese retraso (segundos de época), para dejar de llamarlo «En directo» cuando caduque. */
    val liveAt: Long? = null,
) {
    val live: Boolean get() = delaySec != null
    val expected: LocalDateTime get() = delaySec?.let { Transit.shift(scheduled, it) } ?: scheduled
    val kindLabel: String get() = if (live) "En directo" else "Horario"
}

/**
 * «Cápsula de salida» (orden 2): cuándo salir andando hacia la parada. Distancia en línea recta × 1,3 (las calles no son rectas), a
 * 4,5 km/h (75 m/min) y 1 min de margen. Es una estimación: se dice así y nunca se presenta como ruta.
 */
object LeaveBy {
    const val SPEED_M_PER_MIN = 75.0
    const val STREET_FACTOR = 1.3
    const val MARGIN_MIN = 1

    fun walkMinutes(from: LatLon, stop: TransitStop): Int =
        kotlin.math.ceil(Geo.distanceMeters(from, LatLon(stop.lat, stop.lon)) * STREET_FACTOR / SPEED_M_PER_MIN).toInt().coerceAtLeast(1)

    /** Minutos que quedan para salir (0 = sal ya; negativo = andando no se llega a esa salida). */
    fun slack(d: Departure, from: LatLon, now: LocalDateTime): Int =
        ((Transit.epoch(d.expected) - Transit.epoch(now)) / 60).toInt() - walkMinutes(from, d.stop) - MARGIN_MIN

    fun text(d: Departure, from: LatLon, now: LocalDateTime): String {
        val s = slack(d, from, now)
        val walk = walkMinutes(from, d.stop)
        return when {
            s < 0 -> "Andando ($walk min) no llegas a esta"
            s == 0 -> "Sal ya ($walk min andando)"
            else -> "Sal en $s min ($walk min andando)"
        }
    }
}

/** Horarios de un operador ya descargados. stop_times se guarda comprimido y se pasa a [StopTimes] la primera vez que hace falta. */
class GtfsFeed internal constructor(
    val stops: List<TransitStop>,
    val routes: Map<String, TransitRoute>,
    val trips: Map<String, TransitTrip>,
    private val weekly: Map<String, Weekly>,
    private val exceptions: Map<String, Map<String, Int>>,
    /** Estación a la que pertenece cada andén. */
    private val parents: Map<String, String>,
    private val rawTransfers: List<RawTransfer>,
    /** Último día que cubre el archivo según el operador (feed_info.txt), «AAAAMMDD». */
    private val feedEnd: String,
    stopTimes: () -> ByteArray,
) {
    internal data class Weekly(val days: BooleanArray, val start: String, val end: String)
    internal data class RawTransfer(val from: String, val to: String, val type: Int, val seconds: Int?)
    internal data class Transfer(val from: Int, val to: Int, val type: Int, val seconds: Int?)

    internal val stopIndex: Map<String, Int> = stops.indices.associateBy { stops[it].id }
    internal val tripList: List<TransitTrip> = trips.values.toList()
    private val tripIndex: Map<String, Int> = tripList.indices.associateBy { tripList[it].id }
    private var pendingTimes: (() -> ByteArray)? = stopTimes
    internal val table: StopTimes? by lazy { pendingTimes?.let { StopTimes.read(it(), tripIndex, stopIndex) }.also { pendingTimes = null } }
    internal val transfers: List<Transfer> by lazy { rawTransfers.flatMap { t -> platforms(t.from).flatMap { a -> platforms(t.to).map { b -> Transfer(a, b, t.type, t.seconds) } } } }
    /** Un transbordo puede nombrar la estación entera: entonces vale para todos sus andenes. */
    private fun platforms(id: String): List<Int> = stopIndex[id]?.let { listOf(it) } ?: stations[id].orEmpty()
    private val stations: Map<String, List<Int>> by lazy { stops.indices.filter { !parents[stops[it].id].isNullOrBlank() }.groupBy { parents.getValue(stops[it].id) } }
    internal fun sameStation(stop: Int): List<Int> = parents[stops[stop].id]?.let { stations[it] }.orEmpty()
    private val planner by lazy { TransitPlanner(this) }

    /** Primer y último día con horario publicado, o null si el archivo no lo dice. */
    val validity: Pair<LocalDate, LocalDate>? by lazy {
        val on = weekly.values.filter { w -> w.days.any { it } }.map { it.start to it.end } + exceptions.values.flatMap { m -> m.filterValues { it == 1 }.keys.map { it to it } }
        val from = on.mapNotNull { Transit.day(it.first) }.minOrNull(); val last = on.mapNotNull { Transit.day(it.second) }.maxOrNull()
        if (from == null || last == null) null else from to minOf(last, Transit.day(feedEnd) ?: last)
    }

    /** Paradas para elegir origen y destino: los andenes de una estación, o los del mismo nombre que estén juntos, van en una. */
    val places: List<TransitPlace> by lazy {
        val out = ArrayList<MutableList<TransitStop>>()
        stops.groupBy { it.name }.forEach { (_, same) ->
            same.forEach { s ->
                val mine = out.lastOrNull { g -> g[0].name == s.name && g.any { o -> parents[o.id].let { !it.isNullOrBlank() && it == parents[s.id] } || Geo.distanceMeters(LatLon(o.lat, o.lon), LatLon(s.lat, s.lon)) <= 500 } }
                if (mine != null) mine += s else out += mutableListOf(s)
            }
        }
        out.map { TransitPlace(it[0].name, it) }.sortedBy { it.name.lowercase() }
    }

    internal fun lineOf(routeId: String): String = routes[routeId].let { it?.short?.ifBlank { it.long } ?: routeId }

    /** Ayer, hoy y mañana: GTFS pasa de 24:00 en los viajes que siguen de madrugada, y a las 23:55 ya interesa el de las 00:15. */
    internal fun serviceDays(today: LocalDate) = listOf(today.minus(1, DateTimeUnit.DAY), today, today.plus(1, DateTimeUnit.DAY))

    fun plan(from: TransitPlace, to: TransitPlace, now: LocalDateTime): List<TransitJourney> = planner.plan(from, to, now)

    /** Paradas que quedan de una salida, con su hora, empezando por donde se sube. */
    fun path(d: Departure): List<TransitCall> {
        val t = table ?: return emptyList()
        val i = tripIndex[d.tripId] ?: return emptyList()
        for (day in serviceDays(d.scheduled.date)) for (r in t.first[i] until t.first[i + 1]) {
            if (stops[t.stop[r]].id != d.stop.id || Transit.at(day, t.depart[r]) != d.scheduled) continue
            return (r until t.first[i + 1]).map { k -> TransitCall(stops[t.stop[k]], Transit.at(day, if (k == r) t.depart[k] else t.arrive[k])) }
        }
        return emptyList()
    }

    /** ¿Circula el servicio ese día? calendar.txt más las excepciones de calendar_dates.txt (1 = añade, 2 = quita). */
    fun runs(serviceId: String, day: LocalDate): Boolean {
        val key = day.toString().replace("-", "")
        exceptions[serviceId]?.get(key)?.let { return it == 1 }
        val w = weekly[serviceId] ?: return false
        return key >= w.start && key <= w.end && w.days[day.dayOfWeek.ordinal]
    }

    fun nearStops(center: LatLon, radiusM: Int, max: Int = 8): List<Pair<TransitStop, Int>> =
        stops.map { it to Geo.distanceMeters(center, LatLon(it.lat, it.lon)).toInt() }
            .filter { it.second <= radiusM }.sortedBy { it.second }.take(max)

    /**
     * Próximas salidas de [stopIds] entre [now] y [now] + [windowMin] minutos, como mucho [perStop] por parada.
     * Se miran tres días de servicio ([serviceDays]). La ventana se mide en tiempo real, también en las noches de cambio de hora.
     */
    fun departures(stopIds: Set<String>, now: LocalDateTime, windowMin: Int = 120, perStop: Int = 3): List<Departure> {
        val t = table ?: return emptyList()
        val wanted = BooleanArray(stops.size); stopIds.forEach { id -> stopIndex[id]?.let { wanted[it] = true } }
        if (wanted.none { it }) return emptyList()
        val nowEpoch = Transit.epoch(now)
        val days = serviceDays(now.date).map { it to Transit.serviceStart(it) }
        val found = ArrayList<Departure>()
        for (i in tripList.indices) {
            // La última parada del viaje no es una salida: el vehículo termina ahí. Con una sola parada apuntada no se sabe, y se enseña.
            for (r in t.first[i] until maxOf(t.first[i + 1] - 1, minOf(t.first[i] + 1, t.first[i + 1]))) {
                if (!wanted[t.stop[r]] || !t.canBoard(r)) continue
                val sec = t.depart[r]
                for ((day, start) in days) {
                    val trip = tripList[i]
                    if (start + sec - nowEpoch !in 0L..windowMin * 60L || !runs(trip.serviceId, day)) continue
                    found += Departure(stops[t.stop[r]], lineOf(trip.routeId), trip.headsign, routes[trip.routeId]?.color ?: "", Transit.at(day, sec), trip.id)
                }
            }
        }
        return found.sortedBy { it.scheduled }.groupBy { it.stop.id }.values.flatMap { it.take(perStop) }.sortedBy { it.scheduled }
    }
}

/** Retrasos de GTFS-RT: por viaje y parada y, si el operador lo da, el del viaje entero. */
data class RtDelays(
    val byTripStop: Map<Pair<String, String>, Int>,
    val byTrip: Map<String, Int>,
    /** De cuándo es el dato de cada viaje (segundos de época). Sin hora no se puede saber si es actual. */
    val tripAt: Map<String, Long> = emptyMap(),
    /** El operador ha mandado retrasos, pero ninguno se puede dar por actual (viejos, con hora futura o sin hora). */
    val stale: Boolean = false,
)

/** [at]: cuándo se midió la posición (o, si no lo dice, cuándo se generó el archivo). */
data class VehiclePos(val id: String, val label: String, val routeId: String, val tripId: String, val lat: Double, val lon: Double, val at: Long? = null)

object Transit {
    private val zone = TimeZone.of("Europe/Madrid")

    /** «25:10:00» → segundos desde la medianoche del día de servicio. */
    fun seconds(t: String): Int? {
        val p = t.trim().split(':')
        if (p.size != 3) return null
        val h = p[0].toIntOrNull() ?: return null; val m = p[1].toIntOrNull() ?: return null; val s = p[2].toIntOrNull() ?: return null
        if (m !in 0..59 || s !in 0..59 || h < 0) return null
        return h * 3600 + m * 60 + s
    }

    /**
     * Las buenas prácticas de GTFS-RT piden datos de menos de 90 s, publicados cada 30 s: con más de 2 min ya no es «En directo».
     */
    const val MAX_AGE_SEC = 120L

    /** Segundos de época de ahora. Solo se cambia en las pruebas. */
    @OptIn(kotlin.time.ExperimentalTime::class)
    var clock: () -> Long = { kotlin.time.Clock.System.now().epochSeconds }

    /** Margen por si el reloj del operador y el del iPhone no van iguales; más allá, una hora futura no es de fiar. */
    const val MAX_AHEAD_SEC = 60L

    /** ¿Es un dato actual? Sin hora ([at] null) no se puede comprobar, así que no. */
    fun fresh(at: Long?, now: Long): Boolean = at != null && now - at in -MAX_AHEAD_SEC..MAX_AGE_SEC

    /** Comienzo del día de servicio según GTFS: «mediodía menos 12 h» (la medianoche, salvo los días de cambio de hora). */
    fun serviceStart(day: LocalDate): Long = epoch(LocalDateTime(day.year, day.month, day.dayOfMonth, 12, 0)) - 12 * 3600

    /** Hora local de una hora del horario: [sec] segundos desde el comienzo del día de servicio. */
    fun at(day: LocalDate, sec: Int): LocalDateTime = local(serviceStart(day) + sec)

    /** «20261218» → día. */
    internal fun day(s: String): LocalDate? = if (s.length != 8) null else runCatching { LocalDate(s.substring(0, 4).toInt(), s.substring(4, 6).toInt(), s.substring(6, 8).toInt()) }.getOrNull()

    internal fun localOf(epoch: Long): LocalDateTime = local(epoch)

    /** «Línea 5»; si el operador ya lo escribe con la palabra (Metro Bilbao), no se repite. */
    fun lineLabel(line: String): String = if (line.startsWith("línea", ignoreCase = true)) line else "Línea $line"

    /** Qué decir de la vigencia del horario: nunca se enseña uno caducado sin avisar. */
    fun validityText(v: Pair<LocalDate, LocalDate>?, today: LocalDate): String {
        fun f(d: LocalDate) = "${d.dayOfMonth}/${d.monthNumber}/${d.year}"
        return when {
            v == null -> "El operador no dice hasta cuándo vale este horario."
            today > v.second -> "Este horario caducó el ${f(v.second)} y el operador no ha publicado otro en Moveuskadi."
            today < v.first -> "Este horario empieza el ${f(v.first)}: para hoy no hay."
            else -> "Horario publicado hasta el ${f(v.second)}."
        }
    }

    fun shift(t: LocalDateTime, sec: Int): LocalDateTime = local(epoch(t) + sec)

    /** Hora de ahora en Madrid: los horarios de Moveuskadi van en esa zona, esté donde esté el iPhone. */
    fun now(): LocalDateTime = local(clock())

    @OptIn(kotlin.time.ExperimentalTime::class)
    private fun local(epoch: Long): LocalDateTime = kotlin.time.Instant.fromEpochSeconds(epoch).toLocalDateTime(zone)

    /** Segundos de época de una hora local de Madrid, con el cambio de hora del día (para comparar con la hora absoluta de GTFS-RT). */
    @OptIn(kotlin.time.ExperimentalTime::class)
    fun epoch(t: LocalDateTime): Long = t.toInstant(zone).epochSeconds

    /**
     * Lo que se puede enseñar ahora de una lista pedida antes: sin las que ya han salido y, si un dato en directo ha caducado,
     * otra vez como «Horario».
     */
    fun current(list: List<Departure>, now: Long): List<Departure> =
        list.map { if (!it.live || fresh(it.liveAt, now)) it else it.copy(delaySec = null, liveAt = null) }.filter { epoch(it.expected) >= now - 60 }

    /** Lee el ZIP de un operador. Lo que falte o esté roto da null (la pantalla lo dice), nunca un horario vacío como si no hubiera buses. */
    fun load(zip: ByteArray): GtfsFeed? = runCatching {
        val entries = Zip.entries(zip).associateBy { it.name.substringAfterLast('/') }
        fun text(name: String) = entries[name]?.let { Zip.read(zip, it).decodeToString() }
        val rows = GtfsCsv.rows(text("stops.txt") ?: return null)
        val stops = rows.mapNotNull { r ->
            val lat = r["stop_lat"]?.toDoubleOrNull(); val lon = r["stop_lon"]?.toDoubleOrNull()
            if (lat == null || lon == null || r["location_type"].let { it != null && it != "" && it != "0" }) null
            else TransitStop(r["stop_id"] ?: return@mapNotNull null, r["stop_name"].orEmpty(), lat, lon)
        }
        val routes = GtfsCsv.rows(text("routes.txt") ?: return null).associate { r ->
            val id = r["route_id"].orEmpty()
            id to TransitRoute(id, r["route_short_name"].orEmpty(), r["route_long_name"].orEmpty(), r["route_color"].orEmpty())
        }
        val trips = GtfsCsv.rows(text("trips.txt") ?: return null).associate { r ->
            val id = r["trip_id"].orEmpty()
            id to TransitTrip(id, r["route_id"].orEmpty(), r["service_id"].orEmpty(), r["trip_headsign"].orEmpty())
        }
        val names = listOf("monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday")
        val weekly = GtfsCsv.rows(text("calendar.txt").orEmpty()).associate { r ->
            r["service_id"].orEmpty() to GtfsFeed.Weekly(BooleanArray(7) { r[names[it]] == "1" }, r["start_date"].orEmpty(), r["end_date"].orEmpty())
        }
        val exceptions = GtfsCsv.rows(text("calendar_dates.txt").orEmpty()).groupBy { it["service_id"].orEmpty() }
            .mapValues { (_, l) -> l.associate { it["date"].orEmpty() to (it["exception_type"]?.toIntOrNull() ?: 0) } }
        val st = entries["stop_times.txt"] ?: return null
        val parents = rows.associate { it["stop_id"].orEmpty() to it["parent_station"].orEmpty() }
        val transfers = GtfsCsv.rows(text("transfers.txt").orEmpty()).filter { it["from_trip_id"].isNullOrEmpty() && it["from_route_id"].isNullOrEmpty() && it["to_route_id"].isNullOrEmpty() }
            .map { GtfsFeed.RawTransfer(it["from_stop_id"].orEmpty(), it["to_stop_id"].orEmpty(), it["transfer_type"]?.toIntOrNull() ?: 0, it["min_transfer_time"]?.toIntOrNull()) }
        val end = GtfsCsv.rows(text("feed_info.txt").orEmpty()).firstOrNull()?.get("feed_end_date").orEmpty()
        GtfsFeed(stops, routes, trips, weekly, exceptions, parents, transfers, end) { Zip.read(zip, st) }
    }.getOrNull()

    /** Pone el retraso del operador en cada salida que lo tenga; las demás siguen siendo «Horario». */
    fun withDelays(list: List<Departure>, rt: RtDelays?): List<Departure> =
        if (rt == null) list else list.map { d -> (rt.byTripStop[d.tripId to d.stop.id] ?: rt.byTrip[d.tripId])?.let { d.copy(delaySec = it, liveAt = rt.tripAt[d.tripId]) } ?: d }

    fun minutesText(d: Departure, now: LocalDateTime): String {
        val m = ((epoch(d.expected) - epoch(now)) / 60).toInt()
        return when { m <= 0 -> "Llegando"; m < 60 -> "En $m min"; else -> "${d.expected.hour.toString().padStart(2, '0')}:${d.expected.minute.toString().padStart(2, '0')}" }
    }
}

/** Lector mínimo de protocol buffers para GTFS-RT (solo los campos que se usan). */
object GtfsRt {
    private class Reader(val b: ByteArray, var p: Int, val end: Int) {
        fun more() = p < end
        fun varint(): Long {
            var r = 0L; var s = 0
            while (true) {
                if (p >= end) throw IllegalStateException("protobuf cortado")
                val x = b[p++].toInt() and 0xff
                r = r or ((x and 0x7f).toLong() shl s)
                if (x < 0x80) return r
                s += 7
                if (s > 63) throw IllegalStateException("varint demasiado largo")
            }
        }
        fun tag(): Pair<Int, Int> { val t = varint(); return (t ushr 3).toInt() to (t and 7).toInt() }
        fun sub(): Reader { val n = varint().toInt(); if (n < 0 || p + n > end) throw IllegalStateException("longitud fuera"); val r = Reader(b, p, p + n); p += n; return r }
        fun fixed32(): Int { if (p + 4 > end) throw IllegalStateException("cortado"); val v = (b[p].toInt() and 0xff) or ((b[p + 1].toInt() and 0xff) shl 8) or ((b[p + 2].toInt() and 0xff) shl 16) or ((b[p + 3].toInt() and 0xff) shl 24); p += 4; return v }
        fun skip(wire: Int) { when (wire) { 0 -> varint(); 1 -> p += 8; 2 -> sub(); 5 -> p += 4; else -> throw IllegalStateException("tipo $wire") } }
        fun string(): String { val r = sub(); return b.decodeToString(r.p, r.end) }
    }

    /** Entidades del mensaje y la hora de su cabecera (FeedHeader.timestamp). */
    private fun entities(data: ByteArray): Pair<List<Reader>, Long?> {
        val r = Reader(data, 0, data.size)
        val out = ArrayList<Reader>()
        var at: Long? = null
        while (r.more()) {
            val (f, w) = r.tag()
            when {
                f == 2 && w == 2 -> out += r.sub()
                f == 1 && w == 2 -> { val h = r.sub(); while (h.more()) { val (g, x) = h.tag(); if (g == 3 && x == 0) at = h.varint().takeIf { it > 0 } else h.skip(x) } }
                else -> r.skip(w)
            }
        }
        return out to at
    }

    private fun tripId(r: Reader): Pair<String, String> {
        var trip = ""; var route = ""
        while (r.more()) { val (f, w) = r.tag(); when { f == 1 && w == 2 -> trip = r.string(); f == 5 && w == 2 -> route = r.string(); else -> r.skip(w) } }
        return trip to route
    }

    /** StopTimeEvent: (retraso, hora absoluta). */
    private fun event(r: Reader): Pair<Int?, Long?> {
        var delay: Int? = null; var time: Long? = null
        while (r.more()) { val (f, w) = r.tag(); when { f == 1 && w == 0 -> delay = r.varint().toInt(); f == 2 && w == 0 -> time = r.varint(); else -> r.skip(w) } }
        return delay to time
    }

    /**
     * Retrasos de un trip_updates.pb. [scheduled] da la hora del horario de (viaje, parada) en segundos de época, para convertir
     * una hora absoluta en retraso cuando el operador no manda el retraso. Un archivo roto da null. Con [now] (segundos de época) no
     * se usan los que no sean actuales: ni los de un archivo viejo, ni los de un viaje que el operador dejó de actualizar, ni los que
     * traen una hora futura o ninguna.
     */
    fun delays(data: ByteArray, now: Long? = null, scheduled: (String, String) -> Long? = { _, _ -> null }): RtDelays? = runCatching {
        val byTripStop = HashMap<Pair<String, String>, Int>()
        val byTrip = HashMap<String, Int>()
        val (list, at) = entities(data)
        val tripTimes = HashMap<String, Long>()
        var dropped = false
        for (e in list) {
            while (e.more()) {
                val (f, w) = e.tag()
                if (f != 3 || w != 2) { e.skip(w); continue }
                val tu = e.sub()
                var trip = ""; var tripDelay: Int? = null; var tripAt: Long? = null
                val stops = ArrayList<Pair<String, Pair<Int?, Long?>>>()
                while (tu.more()) {
                    val (g, x) = tu.tag()
                    when {
                        g == 1 && x == 2 -> trip = tripId(tu.sub()).first
                        g == 4 && x == 0 -> tripAt = tu.varint().takeIf { it > 0 }
                        g == 5 && x == 0 -> tripDelay = tu.varint().toInt()
                        g == 2 && x == 2 -> {
                            val s = tu.sub(); var stop = ""; var ev: Pair<Int?, Long?> = null to null
                            while (s.more()) {
                                val (h, y) = s.tag()
                                when {
                                    h == 4 && y == 2 -> stop = s.string()
                                    (h == 2 || h == 3) && y == 2 -> { val v = event(s.sub()); if (ev.first == null && ev.second == null || h == 3) ev = v }
                                    else -> s.skip(y)
                                }
                            }
                            stops += stop to ev
                        }
                        else -> tu.skip(x)
                    }
                }
                if (trip.isEmpty()) continue
                // Manda el más viejo de los dos: un archivo recién hecho puede llevar dentro viajes sin actualizar, y al revés.
                val from = listOfNotNull(tripAt, at)
                if (now != null && (from.isEmpty() || from.any { !Transit.fresh(it, now) })) { dropped = true; continue }
                from.minOrNull()?.let { tripTimes[trip] = it }
                for ((stop, ev) in stops) {
                    val d = ev.first ?: ev.second?.let { t -> scheduled(trip, stop)?.let { (t - it).toInt() } }
                    if (d != null && stop.isNotEmpty()) byTripStop[trip to stop] = d
                }
                // Solo el retraso que el operador da para todo el viaje; no se reparte el de otra parada.
                tripDelay?.let { byTrip[trip] = it }
            }
        }
        RtDelays(byTripStop, byTrip, tripTimes, stale = dropped && byTripStop.isEmpty() && byTrip.isEmpty())
    }.getOrNull()

    /** Vehículos de un vehicle_positions.pb. Un archivo roto da null. */
    fun positions(data: ByteArray): List<VehiclePos>? = runCatching {
        val out = ArrayList<VehiclePos>()
        val (list, at) = entities(data)
        for (e in list) {
            while (e.more()) {
                val (f, w) = e.tag()
                if (f != 4 || w != 2) { e.skip(w); continue }
                val v = e.sub()
                var trip = ""; var route = ""; var id = ""; var label = ""; var lat: Double? = null; var lon: Double? = null; var seen: Long? = null
                while (v.more()) {
                    val (g, x) = v.tag()
                    when {
                        g == 1 && x == 2 -> tripId(v.sub()).let { trip = it.first; route = it.second }
                        g == 5 && x == 0 -> seen = v.varint().takeIf { it > 0 }
                        g == 8 && x == 2 -> { val d = v.sub(); while (d.more()) { val (h, y) = d.tag(); when { h == 1 && y == 2 -> id = d.string(); h == 2 && y == 2 -> label = d.string(); else -> d.skip(y) } } }
                        g == 2 && x == 2 -> { val p = v.sub(); while (p.more()) { val (h, y) = p.tag(); when { h == 1 && y == 5 -> lat = Float.fromBits(p.fixed32()).toDouble(); h == 2 && y == 5 -> lon = Float.fromBits(p.fixed32()).toDouble(); else -> p.skip(y) } } }
                        else -> v.skip(x)
                    }
                }
                if (lat != null && lon != null && (lat != 0.0 || lon != 0.0)) out += VehiclePos(id, label, route, trip, lat!!, lon!!, seen ?: at)
            }
        }
        out
    }.getOrNull()
}

/** Tarjetas de transporte: solo enlaces oficiales. AllThis no recarga ni lee tarjetas (iPhone no deja recargar BAT por NFC). */
object TransitCards {
    data class Card(val name: String, val where: String, val url: String, val note: String)

    val all = listOf(
        Card("Barik", "Bizkaia", "https://www.ctb.eus/sites/default/files/RELACION_RECARGA_BARIK.pdf",
            "Lista oficial de puntos de recarga (Consorcio de Transportes de Bizkaia)."),
        Card("Mugi", "Gipuzkoa", "https://www.mugi.eus/index.php/en/cards/purchase-and-reload-points",
            "Puntos de venta y recarga oficiales. Mugi tiene app oficial para iPhone."),
        Card("BAT", "Araba", "https://www.vitoria-gasteiz.org/wb021/was/contenidoAction.do?idioma=es&uid=68c4dcac_123ef6ff96d__7fb5",
            "En iPhone: máquinas de las paradas del tranvía y del BEI, y cajeros habilitados de Kutxabank (página del Ayuntamiento de Vitoria-Gasteiz). La recarga por NFC con el móvil, con la app oficial BAT NFC, solo existe en Android."),
    )
}

/**
 * Descargas de Moveuskadi. Los horarios de cada operador se guardan en memoria mientras la app está abierta (1–25 MB el ZIP);
 * los de tiempo real se piden cada vez. Sin conexión o con un archivo roto se devuelve null y la pantalla lo explica.
 *
 * 22-dic (Bruno: «se queda pensando»): cada paso tiene un plazo. iOS solo corta una descarga tras 60 s sin recibir nada, así que
 * una que avanza muy despacio podía dejar «Descargando…» indefinidamente. El ZIP se lee fuera del hilo de la pantalla.
 */
object TransitRepo {
    /**
     * Plazos de la lista de operadores, del ZIP de horarios (25 MB el de Bizkaibus), de prepararlo y de cada archivo de tiempo real.
     * Solo las pruebas los acortan (el reloj de las pruebas de pantalla no adelanta estos plazos).
     */
    class Limits(val indexMs: Long = 20_000, val zipMs: Long = 150_000, val prepareMs: Long = 90_000, val rtMs: Long = 20_000)
    var limits = Limits()
        internal set

    enum class Problem { SLOW_DOWNLOAD, NO_DOWNLOAD, BROKEN, SLOW_PREPARE }
    class FeedAnswer(val feed: GtfsFeed?, val problem: Problem?)
    class IndexAnswer(val feeds: List<TransitIndex.Feed>, val slow: Boolean)

    var getText: suspend (String) -> String? = { url -> Net.fetch(url) }
    var getBytes: suspend (String) -> ByteArray? = { url ->
        kotlinx.coroutines.suspendCancellableCoroutine { c ->
            Http.request("GET", url, emptyMap(), null) { code, body -> if (c.isActive) c.resumeWith(Result.success(if (code in 200..299) body else null)) }
        }
    }
    /** Lee el ZIP ya descargado. Solo se cambia en las pruebas (para ver en qué hilo se hace). */
    internal var parse: (ByteArray) -> GtfsFeed? = { Transit.load(it) }
    private val loaded = HashMap<String, GtfsFeed>()
    /** Horarios que se están preparando. Si la pantalla deja de esperar (plazo, otra zona), «Actualizar» recoge el mismo trabajo. */
    private val preparing = HashMap<String, kotlinx.coroutines.Deferred<GtfsFeed?>>()
    private val work = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)

    /** El valor y si se acabó el plazo (que no es lo mismo que una respuesta vacía). */
    private suspend fun <T> within(ms: Long, get: suspend () -> T?): Pair<T?, Boolean> {
        var done = false
        val v = kotlinx.coroutines.withTimeoutOrNull(ms) { get().also { done = true } }
        return v to !done
    }

    /** Código del operador para el registro técnico («tuvisa», «bizkaibus»…), sacado de su dirección oficial. */
    private fun code(f: TransitIndex.Feed) = f.gtfs.substringAfterLast('/').removePrefix("gtfs_").removeSuffix(".zip").lowercase().filter { it in 'a'..'z' || it in '0'..'9' || it == '_' }.take(30)

    suspend fun index(): IndexAnswer {
        val (g, slow) = within(limits.indexMs) { getText(TransitIndex.GTFS_INDEX) }
        if (g == null) { TechLog.event("transporte", if (slow) "indice-plazo" else "indice-falla"); return IndexAnswer(emptyList(), slow) }
        return IndexAnswer(TransitIndex.parse(g, within(limits.indexMs) { getText(TransitIndex.RT_INDEX) }.first), false)
    }

    /**
     * Horarios del operador: de memoria si ya se bajaron en esta sesión. [preparing] avisa cuando el ZIP ya ha llegado y empieza a
     * leerse. Se lee entero (también stop_times.txt) antes de darlo por bueno: uno dañado se dice aquí, no al buscar salidas.
     */
    suspend fun feed(f: TransitIndex.Feed, onPreparing: () -> Unit = {}): FeedAnswer {
        loaded[f.gtfs]?.let { return FeedAnswer(it, null) }
        val job = preparing[f.gtfs] ?: run {
            val t0 = kotlin.time.TimeSource.Monotonic.markNow()
            val (bytes, slow) = within(limits.zipMs) { getBytes(f.gtfs) }
            if (bytes == null) {
                TechLog.event("transporte", if (slow) "zip-plazo" else "zip-falla", code(f))
                return FeedAnswer(null, if (slow) Problem.SLOW_DOWNLOAD else Problem.NO_DOWNLOAD)
            }
            TechLog.event("transporte", "zip", "${code(f)} ${bytes.size / 1024}kb ${t0.elapsedNow().inWholeSeconds}s")
            onPreparing()
            work.async {
                val t1 = kotlin.time.TimeSource.Monotonic.markNow()
                val g = runCatching { parse(bytes)?.takeIf { it.table != null } }.getOrNull()
                TechLog.event("transporte", if (g == null) "danado" else "preparado", "${code(f)} ${t1.elapsedNow().inWholeSeconds}s")
                g
            }.also { preparing[f.gtfs] = it }
        }
        val (g, slow) = within(limits.prepareMs) { job.await() }
        if (slow) { TechLog.event("transporte", "preparar-plazo", code(f)); return FeedAnswer(null, Problem.SLOW_PREPARE) }
        preparing.remove(f.gtfs)
        if (g == null) return FeedAnswer(null, Problem.BROKEN)
        loaded[f.gtfs] = g
        return FeedAnswer(g, null)
    }

    fun forget() { loaded.clear(); preparing.clear() }

    /** Retrasos del operador para estas salidas, o null si no publica tiempo real o no responde. */
    suspend fun delays(f: TransitIndex.Feed, list: List<Departure>): RtDelays? {
        val url = f.tripUpdates ?: return null
        val sched = list.associate { (it.tripId to it.stop.id) to Transit.epoch(it.scheduled) }
        return within(limits.rtMs) { getBytes(url) }.first?.let { b -> GtfsRt.delays(b, Transit.clock()) { trip, stop -> sched[trip to stop] } }
    }

    suspend fun positions(f: TransitIndex.Feed): List<VehiclePos>? = f.positions?.let { u -> within(limits.rtMs) { getBytes(u) }.first }?.let(GtfsRt::positions)
}
