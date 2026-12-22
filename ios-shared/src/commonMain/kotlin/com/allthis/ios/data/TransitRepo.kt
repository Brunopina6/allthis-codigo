package com.allthis.ios.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.LocalDateTime
import kotlin.coroutines.resume

/**
 * Descarga binaria de Transporte que se puede cortar: lo que devuelve cancela la petición de red de verdad (en el iPhone,
 * `URLSessionTask.cancel()`), no solo deja de esperarla. [onResult] llega en el hilo principal: los bytes con un código
 * 200–299 y como mucho [maxBytes], o null. Tras cancelar, no llega nada que cuente. Solo para Transporte: `Http` no cambia.
 */
expect object TransitNet {
    fun bytes(url: String, timeoutSeconds: Int, maxBytes: Int, onResult: (ByteArray?) -> Unit): () -> Unit
}

/**
 * Descargas de Moveuskadi. Los horarios de cada operador se guardan en memoria mientras la app está abierta (1–25 MB el ZIP);
 * los de tiempo real se piden cada vez. Sin conexión o con un archivo roto se devuelve null y la pantalla lo explica.
 *
 * 22-dic (Bruno: «se queda pensando»): cada paso tiene un plazo. iOS solo corta una descarga tras 60 s sin recibir nada, así que
 * una que avanza muy despacio podía dejar «Descargando…» indefinidamente. El ZIP y las salidas se calculan fuera del hilo de la
 * pantalla. Separado de Transit.kt en la revisión de Codex del mismo día.
 */
object TransitRepo {
    /**
     * Plazos de la lista de operadores, del ZIP de horarios (25 MB el de Bizkaibus), de prepararlo, de cada archivo de tiempo real
     * y de calcular las salidas. Solo las pruebas los acortan (el reloj de las pruebas de pantalla no adelanta estos plazos).
     */
    class Limits(
        val indexMs: Long = 20_000, val zipMs: Long = 150_000, val prepareMs: Long = 90_000, val rtMs: Long = 20_000, val departuresMs: Long = 30_000,
        /** Posiciones en el mapa: se piden otra vez cada [refreshMs] mientras se ve, como mucho [refreshRounds] veces (10 min). */
        val refreshMs: Long = 20_000, val refreshRounds: Int = 30,
    )
    var limits = Limits()
        internal set

    enum class Problem { SLOW_DOWNLOAD, NO_DOWNLOAD, BROKEN, SLOW_PREPARE }
    class FeedAnswer(val feed: GtfsFeed?, val problem: Problem?)
    class IndexAnswer(val feeds: List<TransitIndex.Feed>, val slow: Boolean)

    /** Tope de tamaño: el ZIP más grande del índice (Bizkaibus) pesa 25 MB; un archivo de tiempo real, unos cientos de KB. */
    private const val MAX_BYTES = 64 * 1024 * 1024

    /** Cómo se empieza una petición; devuelve con qué cortarla. Solo las pruebas lo cambian, para contar peticiones vivas. */
    internal var startBytes: (String, Int, Int, (ByteArray?) -> Unit) -> (() -> Unit) = TransitNet::bytes
    internal var startText: (String, Int, (String?) -> Unit) -> (() -> Unit) = { url, s, done -> Net.request(url, s) { done(it.text) } }

    /** Espera una petición de [start]; si a quien espera lo cancelan (Cancelar, plazo, otra zona), la petición se corta. */
    private suspend fun <T> call(start: ((T?) -> Unit) -> (() -> Unit)): T? = suspendCancellableCoroutine { c ->
        val cut = start { v -> if (c.isActive) c.resume(v) }
        c.invokeOnCancellation { cut() }
    }

    /** Descarga cancelable de verdad. iOS corta tras 60 s sin recibir nada; el plazo total lo pone quien llama. */
    suspend fun download(url: String): ByteArray? = call { done -> startBytes(url, 60, MAX_BYTES, done) }
    suspend fun downloadText(url: String): String? = call { done -> startText(url, 20, done) }

    var getText: suspend (String) -> String? = { url -> downloadText(url) }
    var getBytes: suspend (String) -> ByteArray? = { url -> download(url) }
    /** Lee el ZIP ya descargado. Solo se cambia en las pruebas (para ver en qué hilo se hace). */
    internal var parse: (ByteArray) -> GtfsFeed? = { Transit.load(it) }
    private val loaded = HashMap<String, GtfsFeed>()
    /** Horarios que se están preparando. Si la pantalla deja de esperar (plazo, otra zona), «Actualizar» recoge el mismo trabajo. */
    private val preparing = HashMap<String, Deferred<GtfsFeed?>>()
    /** Sube con [forget]: lo que se empezó antes ya no guarda nada en memoria ni quita el trabajo de otra petición. */
    private var generation = 0
    private val work = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** El valor y si se acabó el plazo (que no es lo mismo que una respuesta vacía). */
    private suspend fun <T> within(ms: Long, get: suspend () -> T?): Pair<T?, Boolean> {
        var done = false
        val v = withTimeoutOrNull(ms) { get().also { done = true } }
        return v to !done
    }

    /**
     * Espera un trabajo de [work]. Si a ese trabajo lo canceló [forget], devuelve null; si a quien espera lo cancelan
     * (Cancelar, otra zona), la cancelación sigue su curso.
     */
    private suspend fun <T> awaitWork(job: Deferred<T>): T? = try {
        job.await()
    } catch (e: CancellationException) {
        currentCoroutineContext().ensureActive()
        null
    }

    /** Código del operador para el registro técnico («tuvisa», «bizkaibus»…), sacado de su dirección oficial. */
    private fun code(f: TransitIndex.Feed) = f.gtfs.substringAfterLast('/').removePrefix("gtfs_").removeSuffix(".zip").lowercase().filter { it in 'a'..'z' || it in '0'..'9' || it == '_' }.take(30)

    suspend fun index(): IndexAnswer {
        val (g, slow) = within(limits.indexMs) { getText(TransitIndex.GTFS_INDEX) }
        if (g == null) { TechLog.event("transporte", if (slow) "indice-plazo" else "indice-falla"); return IndexAnswer(emptyList(), slow) }
        return IndexAnswer(TransitIndex.parse(g, within(limits.indexMs) { getText(TransitIndex.RT_INDEX) }.first), false)
    }

    /**
     * Horarios del operador: de memoria si ya se bajaron en esta sesión. [onPreparing] avisa cuando el ZIP ya ha llegado y empieza a
     * leerse. Se lee entero (también stop_times.txt) antes de darlo por bueno: uno dañado se dice aquí, no al buscar salidas.
     */
    suspend fun feed(f: TransitIndex.Feed, onPreparing: () -> Unit = {}): FeedAnswer {
        loaded[f.gtfs]?.let { return FeedAnswer(it, null) }
        val gen = generation
        val job = preparing[f.gtfs] ?: run {
            val t0 = kotlin.time.TimeSource.Monotonic.markNow()
            val (bytes, slow) = within(limits.zipMs) { getBytes(f.gtfs) }
            if (bytes == null) {
                TechLog.event("transporte", if (slow) "zip-plazo" else "zip-falla", code(f))
                return FeedAnswer(null, if (slow) Problem.SLOW_DOWNLOAD else Problem.NO_DOWNLOAD)
            }
            if (gen != generation) return FeedAnswer(null, Problem.NO_DOWNLOAD)
            TechLog.event("transporte", "zip", "${code(f)} ${bytes.size / 1024}kb ${t0.elapsedNow().inWholeSeconds}s")
            onPreparing()
            work.async {
                val t1 = kotlin.time.TimeSource.Monotonic.markNow()
                val g = runCatching { parse(bytes)?.takeIf { it.table != null } }.getOrNull()
                TechLog.event("transporte", if (g == null) "danado" else "preparado", "${code(f)} ${t1.elapsedNow().inWholeSeconds}s")
                g
            }.also { preparing[f.gtfs] = it }
        }
        val (g, slow) = within(limits.prepareMs) { awaitWork(job) }
        if (slow) { TechLog.event("transporte", "preparar-plazo", code(f)); return FeedAnswer(null, Problem.SLOW_PREPARE) }
        // Se olvidó todo mientras se preparaba: este resultado ya no se guarda (ni se quita el trabajo de quien pidió después).
        if (gen != generation) return FeedAnswer(null, Problem.NO_DOWNLOAD)
        if (preparing[f.gtfs] === job) preparing.remove(f.gtfs)
        if (g == null) return FeedAnswer(null, Problem.BROKEN)
        loaded[f.gtfs] = g
        return FeedAnswer(g, null)
    }

    /** Olvida los horarios guardados y cancela los que se estaban preparando. */
    fun forget() { generation++; work.coroutineContext.cancelChildren(); loaded.clear(); preparing.clear() }

    /** Próximas salidas de estas paradas, calculadas fuera del hilo de la pantalla; null si tarda más de [Limits.departuresMs]. */
    suspend fun departures(feed: GtfsFeed, stopIds: Set<String>, now: LocalDateTime): List<Departure>? {
        val job = work.async { feed.departures(stopIds, now) }
        val (list, slow) = within(limits.departuresMs) { awaitWork(job) }
        if (slow) { job.cancel(); TechLog.event("transporte", "salidas-plazo") }
        return list
    }

    private val shapeLock = kotlinx.coroutines.sync.Mutex()

    /**
     * Trazado oficial de un viaje, leído fuera del hilo de la pantalla y de uno en uno. Vacío si el operador no lo publica;
     * null si tarda más de [Limits.departuresMs].
     */
    suspend fun shape(feed: GtfsFeed, tripId: String): List<LatLon>? {
        if (!feed.hasShape(tripId)) return emptyList()
        val job = work.async { shapeLock.withLock { feed.shape(tripId) } }
        val (pts, slow) = within(limits.departuresMs) { awaitWork(job) }
        if (slow) { job.cancel(); TechLog.event("transporte", "trazado-plazo") }
        return pts
    }

    /** Un archivo de tiempo real; null si no llega a tiempo o falla (los horarios se quedan como «Horario»). */
    private suspend fun rt(url: String): ByteArray? = try {
        within(limits.rtMs) { getBytes(url) }.first
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        TechLog.event("transporte", "rt-falla", e::class.simpleName ?: "")
        null
    }

    /** Retrasos del operador para estas salidas, o null si no publica tiempo real o no responde. */
    suspend fun delays(f: TransitIndex.Feed, list: List<Departure>): RtDelays? {
        val url = f.tripUpdates ?: return null
        val sched = list.associate { (it.tripId to it.stop.id) to Transit.epoch(it.scheduled) }
        val b = rt(url) ?: return null
        val now = Transit.clock()
        return withContext(Dispatchers.Default) { GtfsRt.delays(b, now) { trip, stop -> sched[trip to stop] } }
    }

    suspend fun positions(f: TransitIndex.Feed): List<VehiclePos>? {
        val b = rt(f.positions ?: return null) ?: return null
        return withContext(Dispatchers.Default) { GtfsRt.positions(b) }
    }
}
