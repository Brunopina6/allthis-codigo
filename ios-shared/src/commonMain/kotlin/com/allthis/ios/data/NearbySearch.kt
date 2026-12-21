package com.allthis.ios.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlin.time.TimeSource

/** De dónde salen los lugares que se enseñan. */
enum class NearbySource { APPLE, OSM, BOTH }

/** Resultado de una búsqueda: de internet, de lo guardado (sin conexión) o un error claro. [partial]: se sabe que faltan lugares. */
data class NearbyResult(
    val places: List<NearbyPlace>, val fromCache: Boolean, val savedAtMs: Long?, val error: String? = null, val partial: Boolean = false,
    val source: NearbySource = NearbySource.OSM,
)

/** Lo que contesta el buscador del iPhone: [places] null si ha fallado todo; [incomplete] si ha fallado solo algún tipo. */
data class NativeReply(val places: List<NearbyPlace>?, val fail: NetFail? = null, val incomplete: Boolean = false)

/**
 * Lugares cercanos de Mapas de Apple (MapKit, `MKLocalSearch`): gratis, sin cuenta ni clave. Da nombre, sitio, dirección, teléfono y web.
 * NO da horario, accesibilidad ni si es gratis: esos campos se quedan vacíos («no se sabe»). Tampoco promete dar todos los lugares.
 */
expect object NativePlaces {
    val available: Boolean
    suspend fun search(c: LatLon, radiusM: Int, kinds: Set<NearbyKind>): NativeReply
}

/**
 * Búsqueda de lugares. Primero Mapas de Apple, que contesta enseguida; si falla, OpenStreetMap. [complete] añade OpenStreetMap a lo
 * ya encontrado cuando la persona lo pide. Motivo (20-dic, medido): los servidores públicos de Overpass rechazaban casi todo o
 * tardaban de 36 a 53 s, y dos de los tres tenían la base de datos caída.
 * En disco (Library/Caches) solo se guarda lo de OpenStreetMap, nunca lo de Apple, y nada del usuario salvo la zona buscada.
 */
object NearbyRepo {
    const val APPLE_MS = 12_000L
    /** Plazo de toda la consulta a OpenStreetMap, sumando servidores y reintentos. */
    const val OSM_MS = 60_000L
    private const val SERVER_SECONDS = 50

    val realFetch: suspend (String) -> NetReply = { url -> Net.await(url, SERVER_SECONDS) }
    /** Se pueden cambiar en las pruebas (sin red ni esperas). */
    var fetch: suspend (String) -> NetReply = realFetch
    var osmMs = OSM_MS
    var appleMs = APPLE_MS
    var retryMs = listOf(0L, 4_000L, 10_000L)
    /** Plazo para que el iPhone encuentre la zona escrita (21-dic: en GitHub no contestó en 16 s y la pantalla no decía nada). */
    const val ZONE_MS = 20_000L
    var zoneMs = ZONE_MS

    private fun path() = AppDisk.caches() + "/nearby/ultima.json"
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun saved(): NearbySnapshot? = AppDisk.readText(path())?.let { t -> runCatching { json.decodeFromString(NearbySnapshot.serializer(), t) }.getOrNull() }

    /** Número de la última búsqueda empezada: una respuesta más antigua que llegue tarde no pisa la caché. */
    private var latest = 0L

    /** [onOsm] avisa de que se pasa a OpenStreetMap, que puede tardar. */
    suspend fun search(c: LatLon, radiusM: Int, kinds: Set<NearbyKind>, nowMs: Long, onOsm: () -> Unit = {}): NearbyResult {
        if (kinds.isEmpty()) return NearbyResult(emptyList(), false, null, "Elige al menos un tipo de lugar.")
        val ticket = ++latest
        val r = NearbyOsm.clampRadius(radiusM)
        if (NativePlaces.available) {
            val t0 = TimeSource.Monotonic.markNow()
            val n = try {
                withTimeoutOrNull(appleMs) { NativePlaces.search(c, r, kinds) } ?: NativeReply(null, NetFail.TIMEOUT)
            } catch (e: CancellationException) { throw e } catch (_: Exception) { NativeReply(null, NetFail.OTHER) }
            log("apple", if (n.places == null) code(n.fail) else if (n.incomplete) "parcial" else "ok", t0)
            if (n.places != null) {
                val near = n.places.filter { Geo.distanceMeters(c, it.position) <= r }
                return NearbyResult(near, false, nowMs, partial = n.incomplete, source = NearbySource.APPLE)
            }
            onOsm()
        }
        return osm(c, r, kinds, nowMs, ticket)
    }

    /** Añade a [base] (de Apple) lo que tenga OpenStreetMap. Si no responde, [base] se queda como está y se dice por qué. */
    suspend fun complete(c: LatLon, radiusM: Int, kinds: Set<NearbyKind>, nowMs: Long, base: List<NearbyPlace>): NearbyResult {
        val o = osm(c, NearbyOsm.clampRadius(radiusM), kinds, nowMs, ++latest)
        return if (o.error != null) o.copy(places = base, source = NearbySource.APPLE) else o.copy(places = merge(base, o.places), source = NearbySource.BOTH)
    }

    /** Un lugar repetido (mismo tipo y nombre, a menos de 120 m) sale una vez, con los datos de OpenStreetMap, que son más. */
    fun merge(apple: List<NearbyPlace>, osm: List<NearbyPlace>): List<NearbyPlace> {
        fun key(p: NearbyPlace) = p.title.lowercase().filter { it.isLetterOrDigit() }
        return osm + apple.filter { a -> osm.none { it.kind == a.kind && key(it) == key(a) && Geo.distanceMeters(it.position, a.position) < 120 } }
    }

    private enum class OsmFail { OFFLINE, TIMEOUT, BUSY, BROKEN }
    private val busyCodes = setOf(406, 429, 500, 502, 503, 504)

    private suspend fun osm(c: LatLon, r: Int, kinds: Set<NearbyKind>, nowMs: Long, ticket: Long): NearbyResult {
        var partial: List<NearbyPlace>? = null
        val fails = mutableSetOf<OsmFail>()
        var ended = false
        val good = withTimeoutOrNull(osmMs) {
            var pending = Chargers.SERVERS
            for (wait in retryMs) {
                if (pending.isEmpty()) break
                if (wait > 0) delay(wait)
                val again = mutableListOf<String>()
                for (server in pending) {
                    val t0 = TimeSource.Monotonic.markNow()
                    val net = try { fetch(NearbyOsm.url(server, c, r, kinds)) }
                    catch (e: CancellationException) { throw e } catch (_: Exception) { NetReply(null, null, NetFail.OTHER) }
                    val reply = net.text?.let(NearbyOsm::parseReply)
                    val fail = when {
                        reply != null -> if (reply.partial) OsmFail.BUSY else null
                        net.fail == NetFail.OFFLINE -> OsmFail.OFFLINE
                        net.fail == NetFail.TIMEOUT -> OsmFail.TIMEOUT
                        net.code in busyCodes -> OsmFail.BUSY
                        else -> OsmFail.BROKEN
                    }
                    val odd = if (net.text == null || reply != null) "" else if (NearbyOsm.isServerError(net.text)) " error-servidor" else " ilegible"
                    log("osm", (net.code?.let { "http-$it" } ?: code(net.fail)) + odd, t0)
                    if (reply != null && fail == null) return@withTimeoutOrNull reply.places
                    // Incompleta: se guarda por si ningún otro servidor responde bien, pero no se toma por completa ni se cachea.
                    if (reply != null && reply.places.size > (partial?.size ?: 0)) partial = reply.places
                    if (fail != null) fails += fail
                    // Solo se repite con el que dice estar lleno; con 429 pide justo lo contrario.
                    if (reply == null && fail == OsmFail.BUSY && net.code != 429) again += server
                }
                pending = again
            }
            ended = true
            null
        }
        if (good != null) {
            if (ticket == latest) {
                val snap = NearbySnapshot(c.lat, c.lon, r, kinds.map { it.key }, nowMs, good)
                runCatching { AppDisk.writeText(path(), json.encodeToString(NearbySnapshot.serializer(), snap)) }
            }
            return NearbyResult(good, false, nowMs)
        }
        if (!ended) fails += OsmFail.TIMEOUT
        partial?.let { return NearbyResult(it, false, nowMs, partial = true) }
        val old = saved()?.takeIf { it.covers(c, r, kinds) }
        if (old != null) return NearbyResult(old.places, true, old.savedAtMs)
        return NearbyResult(emptyList(), false, null, when {
            fails == setOf(OsmFail.OFFLINE) -> "No hay conexión a internet. Compruébala e inténtalo de nuevo."
            OsmFail.BUSY in fails || OsmFail.TIMEOUT in fails -> "Los servidores gratuitos de OpenStreetMap están saturados. Prueba dentro de un rato."
            else -> "Los servidores de OpenStreetMap no funcionan bien ahora mismo. Prueba dentro de un rato."
        })
    }

    private fun code(f: NetFail?) = (f ?: NetFail.OTHER).name.lowercase()

    /** Solo de dónde, cómo acabó y cuánto tardó: ni la zona, ni lo que se buscaba, ni la dirección pedida. */
    private fun log(from: String, how: String, t0: TimeSource.Monotonic.ValueTimeMark) =
        TechLog.event("alrededor", from, "$how ${t0.elapsedNow().inWholeSeconds}s")
}
