package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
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

/** Horarios de un operador ya descargados. stop_times se guarda comprimido y solo se lee cuando se piden salidas. */
class GtfsFeed internal constructor(
    val stops: List<TransitStop>,
    val routes: Map<String, TransitRoute>,
    val trips: Map<String, TransitTrip>,
    private val weekly: Map<String, Weekly>,
    private val exceptions: Map<String, Map<String, Int>>,
    private val stopTimes: () -> ByteArray,
) {
    internal data class Weekly(val days: BooleanArray, val start: String, val end: String)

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
     * Las horas de GTFS pasan de 24:00 para los servicios que empezaron el día anterior: también se cuentan.
     */
    fun departures(stopIds: Set<String>, now: LocalDateTime, windowMin: Int = 120, perStop: Int = 3): List<Departure> {
        if (stopIds.isEmpty()) return emptyList()
        val today = now.date
        val yesterday = today.minus(1, DateTimeUnit.DAY)
        val nowSec = now.hour * 3600 + now.minute * 60 + now.second
        val byId = stops.associateBy { it.id }
        val text = stopTimes().decodeToString()
        val lines = text.removePrefix("﻿").split('\n')
        if (lines.isEmpty()) return emptyList()
        val head = GtfsCsv.split(lines.first().trimEnd('\r')).map { it.trim() }
        val cTrip = head.indexOf("trip_id"); val cStop = head.indexOf("stop_id")
        val cDep = head.indexOf("departure_time").takeIf { it >= 0 } ?: head.indexOf("arrival_time")
        val cPick = head.indexOf("pickup_type")
        if (cTrip < 0 || cStop < 0 || cDep < 0) return emptyList()
        val found = ArrayList<Departure>()
        for (i in 1 until lines.size) {
            val l = lines[i]
            if (l.isBlank()) continue
            val v = GtfsCsv.split(l.trimEnd('\r'))
            val stopId = v.getOrNull(cStop)?.trim() ?: continue
            if (stopId !in stopIds) continue
            if (cPick >= 0 && v.getOrNull(cPick)?.trim() == "1") continue // no se sube nadie en esta parada
            val sec = Transit.seconds(v.getOrNull(cDep) ?: continue) ?: continue
            val trip = trips[v[cTrip].trim()] ?: continue
            // Hoy (sec desde las 0:00 de hoy) o servicio de ayer que sigue pasada la medianoche (sec >= 24 h).
            val day = when {
                runs(trip.serviceId, today) && sec - nowSec in 0..windowMin * 60 -> today
                sec >= 86400 && runs(trip.serviceId, yesterday) && sec - 86400 - nowSec in 0..windowMin * 60 -> yesterday
                else -> continue
            }
            val route = routes[trip.routeId]
            found += Departure(byId[stopId]!!, route?.short?.ifBlank { route.long } ?: trip.routeId, trip.headsign, route?.color ?: "",
                Transit.at(day, sec), trip.id)
        }
        return found.sortedBy { it.scheduled }.groupBy { it.stop.id }.values.flatMap { it.take(perStop) }.sortedBy { it.scheduled }
    }
}

/** Retrasos de GTFS-RT: por viaje y parada y, si el operador lo da, el del viaje entero. */
data class RtDelays(val byTripStop: Map<Pair<String, String>, Int>, val byTrip: Map<String, Int>)

data class VehiclePos(val id: String, val label: String, val routeId: String, val tripId: String, val lat: Double, val lon: Double)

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

    fun at(day: LocalDate, sec: Int): LocalDateTime {
        val d = day.plus(sec / 86400, DateTimeUnit.DAY)
        val r = sec % 86400
        return LocalDateTime(d.year, d.month, d.dayOfMonth, r / 3600, (r % 3600) / 60, r % 60)
    }

    fun shift(t: LocalDateTime, sec: Int): LocalDateTime {
        val total = t.hour * 3600 + t.minute * 60 + t.second + sec
        val days = total.floorDiv(86400)
        val r = total.mod(86400)
        val d = t.date.plus(days, DateTimeUnit.DAY)
        return LocalDateTime(d.year, d.month, d.dayOfMonth, r / 3600, (r % 3600) / 60, r % 60)
    }

    /** Hora de ahora en Madrid: los horarios de Moveuskadi van en esa zona, esté donde esté el iPhone. */
    @OptIn(kotlin.time.ExperimentalTime::class)
    fun now(): LocalDateTime = kotlin.time.Clock.System.now().toLocalDateTime(zone)

    /** Segundos de época de una hora local de Madrid (para comparar con la hora absoluta de GTFS-RT). */
    @OptIn(kotlin.time.ExperimentalTime::class)
    fun epoch(t: LocalDateTime): Long = t.date.atStartOfDayIn(zone).epochSeconds + t.hour * 3600 + t.minute * 60 + t.second

    /** Lee el ZIP de un operador. Lo que falte o esté roto da null (la pantalla lo dice), nunca un horario vacío como si no hubiera buses. */
    fun load(zip: ByteArray): GtfsFeed? = runCatching {
        val entries = Zip.entries(zip).associateBy { it.name.substringAfterLast('/') }
        fun text(name: String) = entries[name]?.let { Zip.read(zip, it).decodeToString() }
        val stops = GtfsCsv.rows(text("stops.txt") ?: return null).mapNotNull { r ->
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
        GtfsFeed(stops, routes, trips, weekly, exceptions) { Zip.read(zip, st) }
    }.getOrNull()

    /** Pone el retraso del operador en cada salida que lo tenga; las demás siguen siendo «Horario». */
    fun withDelays(list: List<Departure>, rt: RtDelays?): List<Departure> =
        if (rt == null) list else list.map { d -> (rt.byTripStop[d.tripId to d.stop.id] ?: rt.byTrip[d.tripId])?.let { d.copy(delaySec = it) } ?: d }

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

    private fun entities(data: ByteArray): List<Reader> {
        val r = Reader(data, 0, data.size)
        val out = ArrayList<Reader>()
        while (r.more()) { val (f, w) = r.tag(); if (f == 2 && w == 2) out += r.sub() else r.skip(w) }
        return out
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
     * una hora absoluta en retraso cuando el operador no manda el retraso. Un archivo roto da null.
     */
    fun delays(data: ByteArray, scheduled: (String, String) -> Long? = { _, _ -> null }): RtDelays? = runCatching {
        val byTripStop = HashMap<Pair<String, String>, Int>()
        val byTrip = HashMap<String, Int>()
        for (e in entities(data)) {
            while (e.more()) {
                val (f, w) = e.tag()
                if (f != 3 || w != 2) { e.skip(w); continue }
                val tu = e.sub()
                var trip = ""; var tripDelay: Int? = null
                val stops = ArrayList<Pair<String, Pair<Int?, Long?>>>()
                while (tu.more()) {
                    val (g, x) = tu.tag()
                    when {
                        g == 1 && x == 2 -> trip = tripId(tu.sub()).first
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
                for ((stop, ev) in stops) {
                    val d = ev.first ?: ev.second?.let { t -> scheduled(trip, stop)?.let { (t - it).toInt() } }
                    if (d != null && stop.isNotEmpty()) byTripStop[trip to stop] = d
                }
                // Solo el retraso que el operador da para todo el viaje; no se reparte el de otra parada.
                tripDelay?.let { byTrip[trip] = it }
            }
        }
        RtDelays(byTripStop, byTrip)
    }.getOrNull()

    /** Vehículos de un vehicle_positions.pb. Un archivo roto da null. */
    fun positions(data: ByteArray): List<VehiclePos>? = runCatching {
        val out = ArrayList<VehiclePos>()
        for (e in entities(data)) {
            while (e.more()) {
                val (f, w) = e.tag()
                if (f != 4 || w != 2) { e.skip(w); continue }
                val v = e.sub()
                var trip = ""; var route = ""; var id = ""; var label = ""; var lat: Double? = null; var lon: Double? = null
                while (v.more()) {
                    val (g, x) = v.tag()
                    when {
                        g == 1 && x == 2 -> tripId(v.sub()).let { trip = it.first; route = it.second }
                        g == 8 && x == 2 -> { val d = v.sub(); while (d.more()) { val (h, y) = d.tag(); when { h == 1 && y == 2 -> id = d.string(); h == 2 && y == 2 -> label = d.string(); else -> d.skip(y) } } }
                        g == 2 && x == 2 -> { val p = v.sub(); while (p.more()) { val (h, y) = p.tag(); when { h == 1 && y == 5 -> lat = Float.fromBits(p.fixed32()).toDouble(); h == 2 && y == 5 -> lon = Float.fromBits(p.fixed32()).toDouble(); else -> p.skip(y) } } }
                        else -> v.skip(x)
                    }
                }
                if (lat != null && lon != null && (lat != 0.0 || lon != 0.0)) out += VehiclePos(id, label, route, trip, lat!!, lon!!)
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
        Card("BAT", "Araba", "https://www.euskadi.eus/contenidos/informacion/movilidad_transporte/es_trcbl/adjuntos/multimodales_es.pdf",
            "Guía oficial de tarjetas del Gobierno Vasco. La recarga por NFC con el móvil solo existe en Android."),
    )
}

/**
 * Descargas de Moveuskadi. Los horarios de cada operador se guardan en memoria mientras la app está abierta (1–5 MB);
 * los de tiempo real se piden cada vez. Sin conexión o con un archivo roto se devuelve null y la pantalla lo explica.
 */
object TransitRepo {
    var getText: suspend (String) -> String? = { url -> Net.fetch(url) }
    var getBytes: suspend (String) -> ByteArray? = { url ->
        kotlinx.coroutines.suspendCancellableCoroutine { c ->
            Http.request("GET", url, emptyMap(), null) { code, body -> if (c.isActive) c.resumeWith(Result.success(if (code in 200..299) body else null)) }
        }
    }
    private val loaded = HashMap<String, GtfsFeed>()

    suspend fun index(): List<TransitIndex.Feed> {
        val g = getText(TransitIndex.GTFS_INDEX) ?: return emptyList()
        return TransitIndex.parse(g, getText(TransitIndex.RT_INDEX))
    }

    /** Horarios del operador: de memoria si ya se bajaron en esta sesión. */
    suspend fun feed(f: TransitIndex.Feed): GtfsFeed? =
        loaded[f.gtfs] ?: getBytes(f.gtfs)?.let(Transit::load)?.also { loaded[f.gtfs] = it }

    fun forget() = loaded.clear()

    /** Retrasos del operador para estas salidas, o null si no publica tiempo real o no responde. */
    suspend fun delays(f: TransitIndex.Feed, list: List<Departure>): RtDelays? {
        val url = f.tripUpdates ?: return null
        val sched = list.associate { (it.tripId to it.stop.id) to Transit.epoch(it.scheduled) }
        return getBytes(url)?.let { b -> GtfsRt.delays(b) { trip, stop -> sched[trip to stop] } }
    }

    suspend fun positions(f: TransitIndex.Feed): List<VehiclePos>? = f.positions?.let { getBytes(it) }?.let(GtfsRt::positions)
}
