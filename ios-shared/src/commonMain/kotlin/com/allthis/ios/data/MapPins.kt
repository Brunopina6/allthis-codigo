package com.allthis.ios.data

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

/** Qué representa un pin; de ello sale su color en el mapa (ver `pinColor` en la interfaz). */
enum class PinTone { CHEAP, MID, EXPENSIVE, PARKING, PLACE, ME, CHARGER, FAST_CHARGER, PICK, STOP, VEHICLE }

/**
 * Un punto del mapa propio de AllThis.
 * [label] es lo que se lee junto al pin (el precio en las gasolineras); [radiusMeters] dibuja un círculo (radio de un lugar).
 */
data class MapPin(
    val id: String,
    val position: LatLon,
    val title: String,
    val label: String = "",
    val subtitle: String = "",
    val tone: PinTone = PinTone.PLACE,
    val radiusMeters: Int? = null,
)

/** Línea del mapa. Solo para trazados oficiales (shapes.txt): nunca para unir paradas en línea recta. */
data class MapLine(val id: String, val points: List<LatLon>, val tone: PinTone)

/** Encuadre del mapa: centro y alto/ancho en grados (como MKCoordinateRegion). */
data class MapFrame(val center: LatLon, val latSpan: Double, val lonSpan: Double)

/** Lógica pura del mapa: convertir datos en pines y encuadrar. Sin MapKit, para poder probarla en el ordenador. */
object MapPins {
    private const val METERS_PER_DEGREE = 111_320.0
    /** Lo mínimo que se enseña alrededor de un pin suelto: unos 600 m. */
    internal const val MIN_SPAN = 0.0055

    /** Encuadre de España peninsular para cuando aún no hay nada que enseñar (para elegir un punto). */
    val spain = MapFrame(LatLon(40.2, -3.7), 9.5, 12.0)

    /** Id del pin del punto elegido en el mapa (no abre tarjeta). */
    const val originId = "origen"

    /** Desde 50 kW se considera carga rápida (igual que el filtro de la lista). */
    const val fastKw = 50.0

    fun tone(level: Int): PinTone = when (level) { 0 -> PinTone.CHEAP; 1 -> PinTone.MID; else -> PinTone.EXPENSIVE }

    /** Gasolineras de la búsqueda: el precio junto al pin y el color por tercios, igual que la lista. */
    fun fuel(results: List<Fuel.Result>): List<MapPin> {
        val prices = results.map { it.price }
        return results.map { r ->
            val s = r.station
            MapPin(
                id = s.id, position = s.position, title = s.name, label = Fuel.price(r.price),
                subtitle = listOfNotNull(
                    listOf(s.address, s.locality).filter { it.isNotBlank() }.joinToString(", ").ifBlank { null },
                    r.distance?.let(Geo::distanceText),
                    when (r.open) { true -> "Abierta"; false -> "Cerrada ahora"; null -> null },
                ).joinToString(" · "),
                tone = tone(Fuel.level(prices, r.price)),
            )
        }
    }

    /**
     * Puntos de recarga: la potencia máxima junto al pin y, en la tarjeta, operador, conectores, precio y distancia a [from].
     * Morado si es rápido (50 kW o más), turquesa si no. Los de [favs] (ids) dicen «★ Favorito» en la tarjeta.
     */
    fun chargers(list: List<Charger>, from: LatLon? = null, favs: Set<String> = emptySet()): List<MapPin> = list.mapNotNull { c ->
        if (!c.position.valid) return@mapNotNull null
        val kw = c.maxKw
        MapPin(
            id = c.id, position = c.position, title = c.title,
            label = kw?.let { "${Calc.show(it, 0)} kW" }.orEmpty(),
            subtitle = listOfNotNull(
                if (c.id in favs) "★ Favorito" else null,
                c.operator.takeIf { it.isNotBlank() && it != c.title },
                c.connectors.joinToString(", ") { (n, k) -> n + (k?.let { " ${Calc.show(it, 1)} kW" } ?: "") }.ifBlank { null },
                c.priceText.ifBlank { null } ?: when (c.fee) { false -> "Gratis"; true -> "De pago"; null -> null },
                if (c.isPrivate) "Acceso restringido" else null,
                from?.let { Geo.distanceText(Geo.distanceMeters(it, c.position)) },
            ).joinToString(" · "),
            tone = if ((kw ?: 0.0) >= fastKw) PinTone.FAST_CHARGER else PinTone.CHARGER,
        )
    }

    /** Distancia a la que se enseñan vehículos en directo (la misma que cuenta el texto de Transporte). */
    const val VEHICLE_RADIUS_M = 1000

    /**
     * Transporte: las paradas [near] y los vehículos en directo a menos de 1 km de [center], tal como los manda el operador.
     * Solo vehículos con identificador estable (el del vehículo o, si no hay, su rótulo) y con posición actual según [now]:
     * nada caducado ni movido por la app. La línea sale de la ruta del dato o de su viaje; el destino, solo si el viaje
     * está en el horario. Sin línea conocida se dice. No se dibuja ninguna línea entre paradas.
     */
    fun transit(feed: GtfsFeed, near: List<Pair<TransitStop, Int>>, cars: List<VehiclePos>, center: LatLon, now: Long): List<MapPin> {
        val stops = near.map { (s, m) ->
            MapPin("parada-${s.id}", LatLon(s.lat, s.lon), s.name, subtitle = "Parada a ${Geo.distanceText(m.toDouble())}", tone = PinTone.STOP)
        }
        val seen = HashSet<String>()
        val vehicles = cars.mapNotNull { v ->
            val key = v.id.ifBlank { v.label.takeIf { it.isNotBlank() }?.let { "r-$it" }.orEmpty() }
            val p = LatLon(v.lat, v.lon)
            if (key.isBlank() || !p.valid || !Transit.fresh(v.at, now) || !seen.add(key)) return@mapNotNull null
            if (Geo.distanceMeters(center, p) > VEHICLE_RADIUS_M) return@mapNotNull null
            val trip = feed.trips[v.tripId]
            val line = (feed.routes[v.routeId] ?: trip?.let { feed.routes[it.routeId] })?.let { it.short.ifBlank { it.long } }.orEmpty()
            val age = (now - v.at!!).coerceAtLeast(0)
            MapPin("vehiculo-$key", p, if (line.isNotBlank()) "Línea $line" else "Sin línea indicada por el operador",
                label = line.takeIf { it.length <= 3 }.orEmpty(),
                subtitle = listOfNotNull(
                    trip?.headsign?.takeIf { it.isNotBlank() }?.let { "Hacia $it" },
                    v.label.takeIf { it.isNotBlank() }?.let { "Vehículo $it" },
                    "posición de hace ${if (age < 60) "$age s" else "${age / 60} min"}",
                ).joinToString(" · "),
                tone = PinTone.VEHICLE)
        }
        return stops + vehicles
    }

    /** El punto elegido en el mapa, con el círculo del radio de búsqueda. */
    fun origin(p: LatLon, radiusKm: Int?): MapPin =
        MapPin(originId, p, "Punto elegido", subtitle = radiusKm?.let { "Buscando a $it km" }.orEmpty(), tone = PinTone.PICK,
            radiusMeters = radiusKm?.let { it * 1000 })

    /** Pines de una búsqueda más, si se buscó desde un punto elegido en el mapa, ese punto con el círculo del radio. */
    fun withOrigin(pins: List<MapPin>, picked: LatLon?, radiusKm: Int?): List<MapPin> =
        if (picked == null || !picked.valid) pins else pins + origin(picked, radiusKm)

    /** El lugar que se está creando o moviendo, con su radio; null si aún no tiene posición. */
    fun draft(p: Place): MapPin? {
        val pos = LatLon(p.lat, p.lon).takeIf { it.valid } ?: return null
        return MapPin(p.id.ifBlank { "nuevo" }, pos, p.name.ifBlank { "Nuevo lugar" }, subtitle = "radio ${p.radius} m",
            tone = PinTone.PLACE, radiusMeters = p.radius.takeIf { it > 0 })
    }

    /** Aparcamientos sin recoger que tienen posición. */
    fun parking(records: List<Rec>): List<MapPin> = records
        .filter { it.kind == "parking" && !it.done && it.lat != null && it.lon != null }
        .sortedByDescending { it.createdAt }
        .mapNotNull { r ->
            val p = LatLon(r.lat!!, r.lon!!).takeIf { it.valid } ?: return@mapNotNull null
            MapPin(r.id, p, r.title.ifBlank { "Aparcamiento" },
                subtitle = listOf(r.place, r.date?.let(Format::date).orEmpty(), r.note).filter { it.isNotBlank() }.joinToString(" · "),
                tone = PinTone.PARKING)
        }

    /** Lugares guardados con su radio de aviso. */
    fun places(places: List<Place>): List<MapPin> = places.mapNotNull { p ->
        val pos = LatLon(p.lat, p.lon).takeIf { it.valid } ?: return@mapNotNull null
        MapPin(p.id, pos, p.name,
            subtitle = listOfNotNull(if (p.onArrive) "al llegar" else null, if (p.onLeave) "al salir" else null, "radio ${p.radius} m",
                if (!p.enabled) "pausado" else null, p.note.ifBlank { null }).joinToString(" · "),
            tone = PinTone.PLACE, radiusMeters = p.radius.takeIf { it > 0 })
    }

    /**
     * Encuadre que incluye todos los pines (con sus círculos) y [me], con un margen de [padding] veces el tamaño.
     * Null si no hay nada que enseñar.
     */
    fun frame(pins: List<MapPin>, me: LatLon? = null, padding: Double = 1.3): MapFrame? {
        var minLat = Double.MAX_VALUE; var maxLat = -Double.MAX_VALUE
        var minLon = Double.MAX_VALUE; var maxLon = -Double.MAX_VALUE
        fun add(p: LatLon, radius: Int?) {
            val dLat = (radius ?: 0) / METERS_PER_DEGREE
            val dLon = (radius ?: 0) / (METERS_PER_DEGREE * max(cos(p.lat * PI / 180), 0.01))
            minLat = min(minLat, p.lat - dLat); maxLat = max(maxLat, p.lat + dLat)
            minLon = min(minLon, p.lon - dLon); maxLon = max(maxLon, p.lon + dLon)
        }
        pins.forEach { add(it.position, it.radiusMeters) }
        me?.let { add(it, null) }
        if (minLat > maxLat) return null
        val center = LatLon((minLat + maxLat) / 2, (minLon + maxLon) / 2)
        val latSpan = ((maxLat - minLat) * padding).coerceIn(MIN_SPAN, 170.0)
        val lonSpan = ((maxLon - minLon) * padding).coerceIn(MIN_SPAN, 350.0)
        return MapFrame(center, latSpan, lonSpan)
    }
}
