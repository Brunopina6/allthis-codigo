package com.allthis.ios.data

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

data class LatLon(val lat: Double, val lon: Double) {
    val valid get() = lat in -90.0..90.0 && lon in -180.0..180.0 && !(lat == 0.0 && lon == 0.0)
}

object Geo {
    fun distanceMeters(a: LatLon, b: LatLon): Double {
        val r = 6_371_000.0
        fun rad(d: Double) = d * PI / 180
        val dLat = rad(b.lat - a.lat); val dLon = rad(b.lon - a.lon)
        val h = sin(dLat / 2).let { it * it } + cos(rad(a.lat)) * cos(rad(b.lat)) * sin(dLon / 2).let { it * it }
        return 2 * r * atan2(sqrt(h), sqrt(1 - h))
    }
    fun distanceText(m: Double): String = if (m < 1000) "${m.roundToLong()} m" else "${Calc.show(m / 1000, 1)} km"
    /** Enlace para llegar con Mapas de Apple. */
    fun mapsUrl(p: LatLon, name: String = ""): String =
        "https://maps.apple.com/?daddr=${p.lat},${p.lon}" + if (name.isNotBlank()) "&q=" + name.encodeUrl() else ""
}

internal fun String.encodeUrl(): String = buildString {
    for (b in this@encodeUrl.encodeToByteArray()) {
        val c = b.toInt().toChar()
        if (c.isLetterOrDigit() && c.code < 128 || c in "-_.~") append(c)
        else append('%').append(((b.toInt() and 0xff) + 0x100).toString(16).substring(1).uppercase())
    }
}

/** Productos del listado oficial del Ministerio (Geoportal de Gasolineras). */
enum class FuelProduct(val label: String, val field: String) {
    G95E5("Gasolina 95", "Precio Gasolina 95 E5"),
    G98E5("Gasolina 98", "Precio Gasolina 98 E5"),
    DIESEL("Diésel", "Precio Gasoleo A"),
    DIESEL_PREMIUM("Diésel+", "Precio Gasoleo Premium"),
    LPG("GLP", "Precio Gases licuados del petróleo"),
    G95E10("95 E10", "Precio Gasolina 95 E10"),
    CNG("GNC", "Precio Gas Natural Comprimido"),
    ADBLUE("AdBlue", "Precio Adblue"),
    // Revisión del garaje (8-dic): los demás productos que lee Android.
    G95PREMIUM("95 Premium", "Precio Gasolina 95 E5 Premium"),
    G98E10("98 E10", "Precio Gasolina 98 E10"),
    RENEWABLE_DIESEL("Diésel renovable", "Precio Diésel Renovable"),
    DIESEL_B("Gasóleo B", "Precio Gasoleo B"),
    LNG("GNL", "Precio Gas Natural Licuado"),
    HYDROGEN("Hidrógeno", "Precio Hidrogeno"),
}

data class FuelStation(
    val id: String, val brand: String, val address: String, val locality: String, val municipality: String,
    val province: String, val postalCode: String, val position: LatLon, val schedule: String,
    /** Milésimas de euro por litro. */
    val prices: Map<FuelProduct, Long>, val publicSale: Boolean = true,
) { val name get() = brand.ifBlank { "Gasolinera" } }

object Fuel {
    const val URL = "https://energia.serviciosmin.gob.es/ServiciosRestCarburantes/PreciosCarburantes/EstacionesTerrestres/"
    const val URL_OLD = "https://sedeaplicaciones.minetur.gob.es/ServiciosRESTCarburantes/PreciosCarburantes/EstacionesTerrestres/"

    data class Snapshot(val date: String, val stations: List<FuelStation>)

    private val json = Json { ignoreUnknownKeys = true }

    fun parse(text: String): Snapshot? = runCatching {
        val root = json.parseToJsonElement(text).jsonObject
        val list = root["ListaEESSPrecio"]?.jsonArray ?: return null
        Snapshot(root["Fecha"]?.jsonPrimitive?.contentOrNull.orEmpty(), list.mapNotNull { station(it.jsonObject) })
    }.getOrNull()

    fun station(o: JsonObject): FuelStation? {
        fun f(vararg k: String) = k.firstNotNullOfOrNull { (o[it] as? JsonPrimitive)?.contentOrNull?.takeIf { s -> s.isNotBlank() } }?.trim().orEmpty()
        val lat = number(f("Latitud")) ?: return null
        val lon = number(f("Longitud (WGS84)", "Longitud")) ?: return null
        val p = LatLon(lat, lon).takeIf { it.valid } ?: return null
        // Nombres de campo sin tildes ni mayúsculas (como Android): «Precio Diesel Renovable» = «Precio Diésel Renovable».
        val byNorm = o.keys.associateBy { Norm.text(it).trim() }
        val prices = FuelProduct.entries.mapNotNull { pr ->
            val key = byNorm[Norm.text(pr.field).trim()] ?: return@mapNotNull null
            priceMilli(f(key))?.let { pr to it }
        }.toMap()
        return FuelStation(f("IDEESS").ifBlank { return null }, f("Rótulo", "Rotulo"), f("Dirección", "Direccion"), f("Localidad"), f("Municipio"),
            f("Provincia"), f("C.P."), p, f("Horario"), prices, f("Tipo Venta") != "R")
    }

    fun number(s: String): Double? = s.trim().replace(',', '.').toDoubleOrNull()
    fun priceMilli(s: String): Long? = number(s)?.takeIf { it > 0 && it <= 10 }?.let { (it * 1000).roundToLong() }
    fun price(milli: Long) = Calc.show(milli / 1000.0, 3) + " €"

    data class Result(val station: FuelStation, val price: Long, val distance: Double?, val open: Boolean?)

    enum class Sort(val label: String) { PRICE("Más barata"), DISTANCE("Más cerca"), BALANCED("Equilibrado") }

    /**
     * Cerca de [center] (radio en km) o, sin ubicación, las que coinciden con [text] (municipio, localidad o código postal).
     * [openOnly]: solo las abiertas a la hora [at] según el horario publicado (las de horario que no se entiende se muestran,
     * como en Android). [brand]: solo esa marca (sin tildes ni mayúsculas, «contiene»).
     */
    fun search(all: List<FuelStation>, product: FuelProduct, center: LatLon?, radiusKm: Double, text: String, sort: Sort, at: LocalDateTime?,
               openOnly: Boolean = false, brand: String? = null): List<Result> {
        val q = text.trim().lowercase()
        val b = brand?.let { Norm.text(it).trim() }?.takeIf { it.isNotBlank() }
        return all.asSequence()
            .filter { it.publicSale }
            .filter { q.isEmpty() || listOf(it.municipality, it.locality, it.postalCode, it.brand, it.address).any { s -> s.lowercase().contains(q) } }
            .filter { b == null || Norm.text(it.name).contains(b) }
            .mapNotNull { s ->
                val price = s.prices[product] ?: return@mapNotNull null
                val d = center?.let { Geo.distanceMeters(it, s.position) }
                if (d != null && q.isEmpty() && d > radiusKm * 1000) return@mapNotNull null
                Result(s, price, d, at?.let { FuelSchedule.isOpen(s.schedule, it) })
            }
            .filter { !openOnly || it.open != false }
            .toList()
            .let { l ->
                when {
                    sort == Sort.DISTANCE && center != null -> l.sortedBy { it.distance }
                    // Precio más lo que cuesta ir y volver (7 L/100 km al precio de la propia gasolinera), como Android.
                    sort == Sort.BALANCED && center != null -> l.sortedBy { it.price * 40 + (it.distance ?: 0.0) / 1000 * 2 * 0.07 * it.price }
                    else -> l.sortedWith(compareBy({ it.price }, { it.distance ?: 0.0 }))
                }
            }
            .take(80)
    }

    /** Marcas de una lista de resultados, de la más frecuente a la menos (para el filtro «Marca»). */
    fun brands(results: List<Result>, max: Int = 8): List<String> =
        results.groupingBy { it.station.name.trim() }.eachCount().entries.sortedWith(compareBy({ -it.value }, { it.key })).map { it.key }.take(max)

    /** Tercios por posición: verde barata, amarillo media, rojo cara. */
    fun level(prices: List<Long>, p: Long): Int {
        val sorted = prices.sorted()
        if (sorted.distinct().size <= 1) return 0
        val pos = (sorted.indexOf(p) + sorted.lastIndexOf(p)) / 2.0 / (sorted.size - 1)
        return if (pos < 1.0 / 3) 0 else if (pos < 2.0 / 3) 1 else 2
    }
}

/** Horarios del listado oficial: «L-D: 24H», «L-V: 06:00-22:00; S: 07:00-15:00». Si no se entiende, null. */
object FuelSchedule {
    private val order = listOf('L', 'M', 'X', 'J', 'V', 'S', 'D')
    private val range = Regex("(\\d{1,2}):(\\d{2})\\s*-\\s*(\\d{1,2}):(\\d{2})")

    fun isOpen(text: String, at: LocalDateTime): Boolean? {
        val t = text.uppercase().trim()
        if (t.isBlank()) return null
        var understood = false
        for (part in t.split(';')) {
            val idx = part.indexOf(':')
            if (idx <= 0) continue
            val ds = days(part.substring(0, idx).trim()) ?: continue
            understood = true
            if (at.dayOfWeek !in ds) continue
            val hours = part.substring(idx + 1)
            if (hours.contains("24H")) return true
            val now = at.time
            for (m in range.findAll(hours)) {
                val (h1, m1, h2, m2) = m.destructured
                val from = LocalTime(h1.toInt().coerceIn(0, 23), m1.toInt().coerceIn(0, 59))
                val to = if (h2.toInt() >= 24) LocalTime(23, 59, 59) else LocalTime(h2.toInt(), m2.toInt().coerceIn(0, 59))
                if (from <= to) { if (now >= from && now < to) return true } else if (now >= from || now < to) return true
            }
        }
        return if (understood) false else null
    }

    private fun days(s: String): Set<DayOfWeek>? {
        val out = mutableSetOf<DayOfWeek>()
        for (seg in s.replace(" ", "").split(',')) {
            if (seg.length == 3 && seg[1] == '-') {
                val a = order.indexOf(seg[0]); val b = order.indexOf(seg[2])
                if (a < 0 || b < 0) return null
                var i = a
                while (true) { out += DayOfWeek.entries[i]; if (i == b) break; i = (i + 1) % 7 }
            } else if (seg.length == 1 && seg[0] in order) out += DayOfWeek.entries[order.indexOf(seg[0])]
            else return null
        }
        return out.ifEmpty { null }
    }
}

data class Charger(
    val id: String, val name: String, val operator: String, val position: LatLon,
    val connectors: List<Pair<String, Double?>>, val priceText: String, val fee: Boolean?, val hours: String, val access: String,
    /** Tomas de cada conector (por su nombre) cuando OpenStreetMap lo dice («socket:type2=4»), como `Connector.count` de Android. */
    val counts: Map<String, Int> = emptyMap(),
) {
    /** «CCS ×2 50 kW · Tipo 2 ×4 22 kW»: tipo, cuántas tomas (si se sabe) y potencia. */
    val connectorText: String get() = connectors.joinToString(" · ") { (n, kw) -> n + (counts[n]?.let { " ×$it" } ?: "") + (kw?.let { " ${Calc.show(it, 1)} kW" } ?: "") }
    val title get() = name.ifBlank { operator.ifBlank { "Punto de recarga" } }
    val maxKw get() = connectors.mapNotNull { it.second }.maxOrNull()
    val isPrivate get() = access in setOf("private", "customers", "no")
}

/** Puntos de recarga de OpenStreetMap (API Overpass, gratis y sin clave). */
object Chargers {
    val SERVERS = listOf("https://overpass-api.de/api/interpreter", "https://overpass.private.coffee/api/interpreter", "https://overpass.kumi.systems/api/interpreter")
    fun query(c: LatLon, radiusM: Int) =
        "[out:json][timeout:25];nwr[\"amenity\"=\"charging_station\"](around:${radiusM.coerceIn(500, 50_000)},${c.lat},${c.lon});out center tags 300;"
    fun url(server: String, c: LatLon, radiusM: Int) = "$server?data=" + query(c, radiusM).encodeUrl()

    private val names = linkedMapOf(
        "type2_combo" to "CCS", "chademo" to "CHAdeMO", "type2" to "Tipo 2", "type2_cable" to "Tipo 2 (cable)",
        "tesla_supercharger" to "Tesla", "type1" to "Tipo 1", "schuko" to "Schuko",
        // Revisión del garaje (8-dic): los demás conectores que reconoce Android (antes esos puntos salían sin conectores).
        "tesla_supercharger_ccs" to "Tesla (CCS)", "type1_combo" to "CCS (Combo 1)", "cee_blue" to "CEE azul",
        "cee_red_16a" to "CEE rojo 16 A", "cee_red_32a" to "CEE rojo 32 A", "type3c" to "Tipo 3C",
    )

    /** Null si la respuesta no es válida o el servidor avisa de un error (no es lo mismo que «no hay puntos»). */
    fun parse(text: String): List<Charger>? = runCatching {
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
            val conns = names.mapNotNull { (k, label) ->
                val c = tags["socket:$k"] ?: return@mapNotNull null
                if (c == "no" || c == "0") null else label to powerKw(tags["socket:$k:output"])
            }.ifEmpty { listOfNotNull(powerKw(tags["charging_station:output"] ?: tags["maxpower"])?.let { "Sin detallar" to it }) }
            val counts = names.mapNotNull { (k, label) -> tags["socket:$k"]?.trim()?.toIntOrNull()?.takeIf { it > 0 }?.let { label to it } }.toMap()
            Charger("${p("type")}/${p("id")}", tags["name"].orEmpty(), tags["operator"] ?: tags["network"] ?: tags["brand"] ?: "",
                LatLon(lat, lon), conns, tags["charge"].orEmpty(), when (tags["fee"]) { "yes" -> true; "no" -> false; else -> null },
                tags["opening_hours"].orEmpty(), tags["access"].orEmpty(), counts)
        }
        if (out.isEmpty() && remark.contains("error", ignoreCase = true)) null else out
    }.getOrNull()

    /** Lo que se enseña: solo rápidos (50 kW o más) si se pide, y del más cercano a [from] al más lejano. */
    fun visible(list: List<Charger>, fastOnly: Boolean, from: LatLon?): List<Charger> =
        ChargeFilters.apply(list, ChargerFilter(minKw = if (fastOnly) MapPins.fastKw.toInt() else 0), from)

    fun powerKw(s: String?): Double? {
        if (s.isNullOrBlank()) return null
        val m = Regex("([0-9]+(?:[.,][0-9]+)?)\\s*(kw|w|kva)?").find(s.split(';').first().trim().lowercase()) ?: return null
        val v = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
        return (if (m.groupValues[2] == "w") v / 1000 else v).takeIf { it > 0 && it <= 1000 }
    }
}

/** Ubicación del teléfono (solo al pulsar «Cerca de mí»). */
expect object Location {
    /** [onResult] llega en el hilo principal: posición, o null con el motivo. */
    fun current(onResult: (LatLon?, String?) -> Unit)
}

/** Abrir enlaces (Mapas, web) fuera de la app. */
expect object Links {
    fun open(url: String)
}

/** [Net.get] como función suspendida. */
suspend fun Net.fetch(url: String): String? = kotlinx.coroutines.suspendCancellableCoroutine { c -> get(url) { if (c.isActive) c.resumeWith(Result.success(it)) } }

/** [Net.request] como función suspendida; al cancelarla se corta también la petición. */
suspend fun Net.await(url: String, timeoutSeconds: Int): NetReply = kotlinx.coroutines.suspendCancellableCoroutine { c ->
    val stop = request(url, timeoutSeconds) { if (c.isActive) c.resumeWith(Result.success(it)) }
    c.invokeOnCancellation { stop() }
}

/** Prueba los servidores de Overpass en rondas, con esperas (si están saturados responden con error). */
suspend fun Chargers.load(c: LatLon, radiusM: Int, waitsMs: List<Long> = listOf(0, 4000, 10000)): List<Charger>? {
    for (w in waitsMs) {
        if (w > 0) kotlinx.coroutines.delay(w)
        for (s in SERVERS) Net.fetch(url(s, c, radiusM))?.let(::parse)?.let { return it }
    }
    return null
}

/** Lugar con aviso al llegar o al salir (lo vigila iOS, aunque la app esté cerrada). */
@kotlinx.serialization.Serializable
data class Place(
    val id: String, val name: String, val lat: Double, val lon: Double, val radius: Int = 150,
    val note: String = "", val onArrive: Boolean = false, val onLeave: Boolean = true,
    /** Al salir, recordar la lista de la compra si hay cosas pendientes. */
    val shopping: Boolean = false, val enabled: Boolean = true,
    /** Tipo, como en Android: «HOME» (casa), «WORK», «SHOP» u «OTHER»; vacío en los lugares de antes (cuenta como «Otro»). */
    val kind: String = "",
)

object Places {
    /** Tipos de lugar de Android con su nombre. */
    val kinds = listOf("HOME" to "Casa", "WORK" to "Trabajo", "SHOP" to "Tienda", "OTHER" to "Otro")

    /** Domicilio (para buscar «Desde casa», como Android): el de tipo casa o, si no hay, el que se llama «Casa». */
    fun home(list: List<Place>): Place? = list.firstOrNull { it.kind == "HOME" && LatLon(it.lat, it.lon).valid }
        ?: list.firstOrNull { it.name.trim().equals("casa", ignoreCase = true) && LatLon(it.lat, it.lon).valid }

    /** Redondea a 6 decimales (unos 10 cm): suficiente para un aviso y sin ruido en la copia de seguridad. */
    fun round(p: LatLon): LatLon = LatLon(kotlin.math.round(p.lat * 1e6) / 1e6, kotlin.math.round(p.lon * 1e6) / 1e6)

    /** Lugar nuevo en el punto elegido en el mapa. El primero se propone como «Casa», con aviso de la compra al salir. */
    fun newAt(p: LatLon, existing: List<Place>): Place {
        val r = round(p)
        return Place("", if (existing.isEmpty()) "Casa" else "", r.lat, r.lon, shopping = existing.isEmpty())
    }

    /** Lugar nuevo aún sin posición: se coloca después manteniendo pulsado el mapa. */
    fun blank(existing: List<Place>): Place =
        Place("", if (existing.isEmpty()) "Casa" else "", 0.0, 0.0, shopping = existing.isEmpty())

    /** Mueve el lugar al punto elegido conservando todo lo demás (nombre, radio, avisos). Sin cambios si el punto no es válido. */
    fun moveTo(place: Place, p: LatLon): Place = if (!p.valid) place else round(p).let { place.copy(lat = it.lat, lon = it.lon) }

    /** Se puede guardar si tiene nombre, posición y algún aviso. */
    fun canSave(p: Place): Boolean = p.name.isNotBlank() && LatLon(p.lat, p.lon).valid && (p.onArrive || p.onLeave)

    /** Coordenadas legibles: «42,8467 · −2,6716». */
    fun coords(p: LatLon): String = "${Calc.show(p.lat, 5)} · ${Calc.show(p.lon, 5)}"

    /** Texto del aviso del aviso según lo que toca en ese momento. Null si no hay nada que avisar. */
    fun body(p: Place, d: AppData, leaving: Boolean): String? {
        val parts = mutableListOf<String>()
        if (p.note.isNotBlank()) parts += p.note
        if (leaving && p.shopping) {
            val pending = d.shopping.filter { !it.done }
            if (pending.isNotEmpty()) parts += "Compra: " + pending.take(5).joinToString(", ") { it.title } + if (pending.size > 5) "…" else ""
        }
        return parts.joinToString("\n").ifBlank { null }
    }
}
