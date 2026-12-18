package com.allthis.ios.data

import kotlinx.datetime.LocalDateTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

/**
 * «A mi alrededor» (Inicio › Mis espacios, 17-dic): lugares cercanos de OpenStreetMap por la API Overpass, gratis y sin clave,
 * la misma que ya usan los puntos de recarga ([Chargers.SERVERS]). Solo lo que OpenStreetMap tiene: nombre, tipo, entidad,
 * horario, dirección, web y teléfono. OpenStreetMap no tiene estrellas ni opiniones, así que no se enseñan (ni se inventan).
 */
enum class NearbyKind(val key: String, val label: String, val one: String, internal val filters: List<String>) {
    RESTAURANT("restaurantes", "Restaurantes", "Restaurante", listOf("[\"amenity\"=\"restaurant\"]", "[\"amenity\"=\"fast_food\"]")),
    BAR("bares", "Bares y cafés", "Bar", listOf("[\"amenity\"~\"^(bar|pub|cafe)$\"]")),
    HOTEL("hoteles", "Hoteles", "Alojamiento", listOf("[\"tourism\"~\"^(hotel|hostel|guest_house|motel|apartment)$\"]")),
    SIGHT("interes", "Lugares de interés", "Lugar de interés", listOf("[\"tourism\"~\"^(attraction|museum|viewpoint|gallery)$\"]", "[\"historic\"~\"^(monument|castle|church|archaeological_site)$\"]")),
    ATM("cajeros", "Cajeros", "Cajero", listOf("[\"amenity\"=\"atm\"]", "[\"amenity\"=\"bank\"][\"atm\"=\"yes\"]")),
    PHARMACY("farmacias", "Farmacias", "Farmacia", listOf("[\"amenity\"=\"pharmacy\"]")),
    PARKING("aparcamientos", "Aparcamientos", "Aparcamiento", listOf("[\"amenity\"=\"parking\"][\"access\"!~\"^(private|no|customers)$\"]")),
    SUPERMARKET("supermercados", "Supermercados", "Supermercado", listOf("[\"shop\"~\"^(supermarket|convenience)$\"]")),
    TOILETS("banos", "Baños", "Baño público", listOf("[\"amenity\"=\"toilets\"][\"access\"!~\"^(private|no|customers)$\"]")),
    CINEMA("cines", "Cines", "Cine", listOf("[\"amenity\"=\"cinema\"]"));

    companion object {
        fun byKey(k: String?): NearbyKind? = entries.firstOrNull { it.key == k }
    }
}

@Serializable
data class NearbyPlace(
    val id: String,
    val kind: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    /** Entidad o marca (el banco de un cajero, la cadena de un súper). */
    val operator: String = "",
    /** Horario tal cual en OpenStreetMap («Mo-Fr 09:00-14:00»). Vacío: no se sabe. */
    val hours: String = "",
    val address: String = "",
    val website: String = "",
    val phone: String = "",
    /** Accesible en silla de ruedas: yes, limited, no o vacío. */
    val wheelchair: String = "",
    /** De pago (aparcamientos, baños): true, false o null si no se sabe. */
    val fee: Boolean? = null,
) {
    val position get() = LatLon(lat, lon)
    val nearbyKind get() = NearbyKind.byKey(kind)
    val title get() = name.ifBlank { operator.ifBlank { nearbyKind?.one ?: "Lugar" } }
}

/** Consulta y lectura de Overpass. */
object NearbyOsm {
    const val ATTRIBUTION = "Datos © colaboradores de OpenStreetMap (licencia ODbL)"
    const val MIN_RADIUS = 200
    const val MAX_RADIUS = 10_000

    fun clampRadius(m: Int) = m.coerceIn(MIN_RADIUS, MAX_RADIUS)

    fun query(c: LatLon, radiusM: Int, kinds: Collection<NearbyKind>): String {
        val r = clampRadius(radiusM)
        val parts = kinds.flatMap { k -> k.filters.map { f -> "nwr$f(around:$r,${c.lat},${c.lon});" } }
        return "[out:json][timeout:25];(" + parts.joinToString("") + ");out body center 400;"
    }

    fun url(server: String, c: LatLon, radiusM: Int, kinds: Collection<NearbyKind>) = "$server?data=" + query(c, radiusM, kinds).encodeUrl()

    /** El tipo de un elemento según sus etiquetas (un mismo lugar solo cuenta en uno). */
    fun kindOf(tags: Map<String, String>): NearbyKind? {
        val amenity = tags["amenity"]; val tourism = tags["tourism"]; val shop = tags["shop"]; val historic = tags["historic"]
        return when {
            amenity == "atm" || amenity == "bank" && tags["atm"] == "yes" -> NearbyKind.ATM
            amenity == "pharmacy" -> NearbyKind.PHARMACY
            amenity == "cinema" -> NearbyKind.CINEMA
            amenity == "restaurant" || amenity == "fast_food" -> NearbyKind.RESTAURANT
            amenity in setOf("bar", "pub", "cafe") -> NearbyKind.BAR
            amenity == "parking" -> NearbyKind.PARKING
            amenity == "toilets" -> NearbyKind.TOILETS
            shop in setOf("supermarket", "convenience") -> NearbyKind.SUPERMARKET
            tourism in setOf("hotel", "hostel", "guest_house", "motel", "apartment") -> NearbyKind.HOTEL
            tourism in setOf("attraction", "museum", "viewpoint", "gallery") || historic != null -> NearbyKind.SIGHT
            else -> null
        }
    }

    /** null si la respuesta no es válida o trae un error (no es lo mismo que «no hay nada cerca»). */
    fun parse(text: String): List<NearbyPlace>? = parseReply(text)?.takeIf { !(it.partial && it.places.isEmpty()) }?.places

    /** Respuesta de Overpass: [partial] si el servidor avisa de un error a mitad (tiempo o memoria): lo que trae puede estar incompleto. */
    data class Reply(val places: List<NearbyPlace>, val partial: Boolean)

    fun parseReply(text: String): Reply? = runCatching {
        val root = Json.parseToJsonElement(text).jsonObject
        val els = root["elements"] as? JsonArray ?: return null
        val remark = (root["remark"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val out = els.mapNotNull { e ->
            val o = e.jsonObject
            fun p(k: String, src: JsonObject = o) = (src[k] as? JsonPrimitive)?.contentOrNull
            val center = o["center"] as? JsonObject
            val lat = (p("lat") ?: center?.let { p("lat", it) })?.toDoubleOrNull() ?: return@mapNotNull null
            val lon = (p("lon") ?: center?.let { p("lon", it) })?.toDoubleOrNull() ?: return@mapNotNull null
            val tags = (o["tags"] as? JsonObject)?.mapValues { (it.value as? JsonPrimitive)?.contentOrNull.orEmpty() } ?: emptyMap()
            val kind = kindOf(tags) ?: return@mapNotNull null
            val street = listOfNotNull(tags["addr:street"], tags["addr:housenumber"]).joinToString(" ")
            NearbyPlace(
                "${p("type")}/${p("id")}", kind.key, tags["name"].orEmpty(), lat, lon,
                operator = tags["operator"] ?: tags["brand"] ?: tags["network"] ?: "",
                hours = tags["opening_hours"].orEmpty(),
                address = listOf(street, tags["addr:city"].orEmpty()).filter { it.isNotBlank() }.joinToString(", "),
                website = (tags["website"] ?: tags["contact:website"]).orEmpty().takeIf { it.startsWith("http") }.orEmpty(),
                phone = (tags["phone"] ?: tags["contact:phone"]).orEmpty(),
                wheelchair = tags["wheelchair"].orEmpty(),
                fee = when (tags["fee"]) { "yes" -> true; "no" -> false; else -> null },
            )
        }.distinctBy { it.id }
        Reply(out, remark.contains("error", ignoreCase = true))
    }.getOrNull()
}

/** Abierto, cerrado o desconocido. Desconocido no es «cerrado»: se dice que no se sabe. */
enum class OpenState { OPEN, CLOSED, UNKNOWN }

/**
 * Lector del horario de OpenStreetMap para lo más corriente: «24/7», días («Mo-Fr», «Sa,Su», «Mo-Su»), tramos de horas
 * («09:00-14:00,17:00-20:30», también pasada la medianoche) y «off». Festivos («PH»), meses, semanas, fechas, «sunrise» y
 * comentarios no se interpretan: el horario entero pasa a «no se sabe» antes que arriesgar una respuesta falsa.
 */
object OpeningHours {
    private val days = listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su")
    private val unsupported = Regex("PH|SH|sunrise|sunset|dawn|dusk|week|Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec|\"|\\[|\\+|\\|\\|")

    fun state(spec: String, at: LocalDateTime): OpenState {
        val s = spec.trim()
        if (s.isEmpty()) return OpenState.UNKNOWN
        if (s == "24/7") return OpenState.OPEN
        if (unsupported.containsMatchIn(s)) return OpenState.UNKNOWN
        val rules = s.split(';').map { it.trim() }.filter { it.isNotEmpty() }
        // Cada día, la última regla que lo nombra manda (así funciona «Mo-Su 10:00-20:00; Su off»).
        val week = arrayOfNulls<List<IntRange>>(7)
        for (r in rules) {
            val m = Regex("^([A-Za-z,\\- ]+?)?\\s*(off|closed|[0-9:,\\- ]+)$").find(r) ?: return OpenState.UNKNOWN
            val dayPart = m.groupValues[1].trim()
            val timePart = m.groupValues[2].trim()
            val which = if (dayPart.isEmpty()) (0..6).toList() else parseDays(dayPart) ?: return OpenState.UNKNOWN
            val spans = if (timePart == "off" || timePart == "closed") emptyList() else parseTimes(timePart) ?: return OpenState.UNKNOWN
            which.forEach { week[it] = spans }
        }
        val today = at.dayOfWeek.ordinal
        val minute = at.hour * 60 + at.minute
        val yesterday = (today + 6) % 7
        // Un tramo que pasa de medianoche («22:00-02:00») sigue contando al día siguiente.
        val fromYesterday = week[yesterday].orEmpty().any { it.last > 24 * 60 && minute + 24 * 60 in it }
        val todaySpans = week[today]
        if (todaySpans == null && !fromYesterday) {
            // Ningún día dicho para hoy: si el horario nombraba días, hoy está cerrado; si no, no se sabe.
            return if (week.any { it != null }) OpenState.CLOSED else OpenState.UNKNOWN
        }
        return if (fromYesterday || todaySpans.orEmpty().any { minute in it }) OpenState.OPEN else OpenState.CLOSED
    }

    private fun parseDays(text: String): List<Int>? = text.split(',').flatMap { part ->
        val p = part.trim()
        val range = p.split('-').map { it.trim() }
        when (range.size) {
            1 -> listOf(days.indexOf(range[0]).takeIf { it >= 0 } ?: return null)
            2 -> {
                val a = days.indexOf(range[0]); val b = days.indexOf(range[1])
                if (a < 0 || b < 0) return null
                if (a <= b) (a..b).toList() else (a..6).toList() + (0..b).toList()
            }
            else -> return null
        }
    }

    /** Minutos desde las 00:00; el final puede pasar de 24 h. */
    private fun parseTimes(text: String): List<IntRange>? = text.split(',').map { span ->
        val (a, b) = span.trim().split('-').takeIf { it.size == 2 } ?: return null
        val start = minutes(a) ?: return null
        var end = minutes(b) ?: return null
        if (end <= start) end += 24 * 60
        start until end
    }

    private fun minutes(t: String): Int? {
        val (h, m) = t.trim().split(':').takeIf { it.size == 2 } ?: return null
        val hh = h.toIntOrNull() ?: return null; val mm = m.toIntOrNull() ?: return null
        return if (hh in 0..48 && mm in 0..59) hh * 60 + mm else null
    }

    fun label(state: OpenState): String = when (state) { OpenState.OPEN -> "Abierto ahora"; OpenState.CLOSED -> "Cerrado ahora"; OpenState.UNKNOWN -> "Horario no disponible" }

}

/** Filtros de la lista. */
data class NearbyFilter(
    val kinds: Set<NearbyKind> = setOf(NearbyKind.RESTAURANT),
    val radiusM: Int = 1000,
    val openNow: Boolean = false,
    val text: String = "",
    val accessible: Boolean = false,
    val freeOnly: Boolean = false,
)

data class NearbyRow(val place: NearbyPlace, val meters: Double, val open: OpenState)

object NearbyList {
    /**
     * ¿Ofrecer «Buscar aquí» tras mover el mapa? Solo si el centro visible se aleja de lo encuadrado más de un tercio del radio
     * (y al menos 250 m): el propio encuadre al buscar, o un leve desplazamiento, no lo ofrecen.
     */
    fun movedEnough(visible: LatLon, framed: LatLon?, radiusM: Int): Boolean =
        framed == null || Geo.distanceMeters(visible, framed) > maxOf(250.0, radiusM / 3.0)

    /** Del más cercano al más lejano, dentro del radio. Con «Abierto ahora» se quitan los cerrados y los de horario desconocido. */
    fun rows(all: List<NearbyPlace>, from: LatLon, filter: NearbyFilter, at: LocalDateTime): List<NearbyRow> {
        val q = filter.text.trim().lowercase()
        return all.asSequence()
            .filter { p -> p.nearbyKind in filter.kinds }
            .map { p -> NearbyRow(p, Geo.distanceMeters(from, p.position), OpeningHours.state(p.hours, at)) }
            .filter { it.meters <= NearbyOsm.clampRadius(filter.radiusM) }
            .filter { !filter.openNow || it.open == OpenState.OPEN }
            .filter { !filter.accessible || it.place.wheelchair == "yes" }
            .filter { !filter.freeOnly || it.place.fee == false }
            .filter { q.isEmpty() || it.place.title.lowercase().contains(q) || it.place.operator.lowercase().contains(q) }
            .sortedBy { it.meters }
            .toList()
    }

    /** Ruta con Mapas de Apple: a pie, en coche o en transporte público. */
    fun routeUrl(p: NearbyPlace, mode: Char): String =
        "https://maps.apple.com/?daddr=${p.lat},${p.lon}&dirflg=${if (mode in "wdr") mode else 'w'}" + if (p.name.isNotBlank()) "&q=" + p.name.encodeUrl() else ""
}

/**
 * Última búsqueda guardada (para verla sin conexión). Se guarda con su hora; pasadas [STALE_HOURS] se avisa de que puede estar
 * desfasada. Es de una zona y un radio concretos: solo sirve si el círculo pedido cabe entero dentro del guardado.
 */
@Serializable
data class NearbySnapshot(val lat: Double, val lon: Double, val radiusM: Int, val kinds: List<String>, val savedAtMs: Long, val places: List<NearbyPlace>) {
    fun covers(c: LatLon, radiusM: Int, wanted: Set<NearbyKind>): Boolean =
        // El círculo pedido tiene que caber entero en el guardado: distancia entre centros + radio pedido ≤ radio guardado.
        wanted.all { it.key in kinds } && Geo.distanceMeters(LatLon(lat, lon), c) + radiusM <= this.radiusM

    fun ageHours(nowMs: Long): Long = ((nowMs - savedAtMs) / 3_600_000L).coerceAtLeast(0)

    fun stale(nowMs: Long) = ageHours(nowMs) >= STALE_HOURS

    companion object { const val STALE_HOURS = 24L }
}

/** Resultado de una búsqueda: de internet, de lo guardado (sin conexión) o un error claro. */
data class NearbyResult(val places: List<NearbyPlace>, val fromCache: Boolean, val savedAtMs: Long?, val error: String? = null, val partial: Boolean = false)

/**
 * Búsqueda con caché en disco (Library/Caches, como [FuelCache]): solo datos públicos de OpenStreetMap, nada del usuario salvo
 * la zona buscada, que se queda en el iPhone. Sin conexión se usa la última búsqueda si cubre la zona, con su hora.
 */
object NearbyRepo {
    /** Se puede cambiar en las pruebas (sin red). */
    var fetch: suspend (String) -> String? = { url -> Net.fetch(url) }

    private fun path() = AppDisk.caches() + "/nearby/ultima.json"
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun saved(): NearbySnapshot? = AppDisk.readText(path())?.let { t -> runCatching { json.decodeFromString(NearbySnapshot.serializer(), t) }.getOrNull() }

    /** Número de la última búsqueda empezada: una respuesta más antigua que llegue tarde no pisa la caché. */
    private var latest = 0L

    suspend fun search(c: LatLon, radiusM: Int, kinds: Set<NearbyKind>, nowMs: Long): NearbyResult {
        if (kinds.isEmpty()) return NearbyResult(emptyList(), false, null, "Elige al menos un tipo de lugar.")
        val ticket = ++latest
        val r = NearbyOsm.clampRadius(radiusM)
        var partial: List<NearbyPlace>? = null
        for (server in Chargers.SERVERS) {
            val text = runCatching { fetch(NearbyOsm.url(server, c, r, kinds)) }.getOrNull() ?: continue
            val reply = NearbyOsm.parseReply(text) ?: continue
            // Incompleta: se guarda por si ningún otro servidor responde bien, pero no se toma por completa ni se cachea.
            if (reply.partial) { if (reply.places.size > (partial?.size ?: -1)) partial = reply.places; continue }
            if (ticket == latest) {
                val snap = NearbySnapshot(c.lat, c.lon, r, kinds.map { it.key }, nowMs, reply.places)
                runCatching { AppDisk.writeText(path(), json.encodeToString(NearbySnapshot.serializer(), snap)) }
            }
            return NearbyResult(reply.places, false, nowMs)
        }
        if (!partial.isNullOrEmpty()) return NearbyResult(partial, false, nowMs, partial = true)
        val old = saved()?.takeIf { it.covers(c, r, kinds) }
        return if (old != null) NearbyResult(old.places, true, old.savedAtMs, null)
        else NearbyResult(emptyList(), false, null, "No se ha podido consultar OpenStreetMap. Comprueba la conexión e inténtalo de nuevo.")
    }
}

/** Un sitio encontrado al escribir una zona o dirección. */
data class PlaceHit(val label: String, val position: LatLon)

/** Buscar una zona o dirección escrita («Vitoria», «calle Dato 10»): Apple CLGeocoder, gratis, con red. */
expect object PlaceSearch {
    /** [onResult] llega en el hilo principal: los sitios encontrados, vacío si no hay, o null si falló (sin conexión). */
    fun find(text: String, onResult: (List<PlaceHit>?) -> Unit)
}
