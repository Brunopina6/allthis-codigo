package com.allthis.ios.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// Limpieza de Fotos en CleanThis (plan 3.7, hueco 12; 10-dic). iOS no deja a una app ver el almacenamiento de las demás, pero sí la
// fototeca con permiso (PhotoKit): aquí se buscan duplicados exactos (SHA-256 del archivo original, solo de los que pueden serlo),
// fotos parecidas (Vision, «huella» de la imagen), ráfagas, capturas antiguas y vídeos grandes. Nada se borra sin que la persona lo
// elija y lo confirme en la alerta de iOS; lo borrado va a «Eliminado» de Fotos (30 días). Lo nativo está detrás de [PhotoLibrary]
// (iPhone: PhotoLibraryIos.kt; ordenador: doble con fotos de prueba) y aquí está la lógica, que se prueba en el ordenador.

/** Una foto o vídeo de la fototeca (solo metadatos; nunca la imagen ni su ubicación). */
data class PhotoMeta(
    /** `localIdentifier` de PhotoKit. */
    val id: String,
    val video: Boolean = false,
    /** Fecha de creación (ms). */
    val created: Long = 0,
    val width: Int = 0,
    val height: Int = 0,
    /** Tamaño del archivo original (0 = no se sabe: iOS no lo da por una API pública). */
    val bytes: Long = 0,
    val seconds: Double = 0.0,
    val screenshot: Boolean = false,
    /** Ráfaga a la que pertenece (`burstIdentifier`), si es de una. */
    val burstId: String? = null,
    /** La foto que iOS (o la persona) eligió de la ráfaga. */
    val burstPick: Boolean = false,
    val favorite: Boolean = false,
    /** La persona la marcó como favorita de su ráfaga (`PHAssetBurstSelectionType.userPick`): nunca se propone borrarla. */
    val burstUserPick: Boolean = false,
    /** Es la foto que representa la ráfaga en Fotos (`PHAsset.representsBurst`). */
    val burstRepresentative: Boolean = false,
)

enum class PhotoAccess(val label: String) {
    NOT_ASKED("Sin pedir"), DENIED("Denegado"), RESTRICTED("Restringido"), LIMITED("Solo las fotos elegidas"), FULL("Todas las fotos"),
}

/** Fototeca del iPhone (PhotoKit y Vision). Las llamadas con callback contestan en el hilo principal; las demás bloquean (llamarlas fuera). */
expect object PhotoLibrary {
    fun status(): PhotoAccess
    /** Null si se puede pedir el permiso; si no, por qué (la app que aloja a AllThis no lo declara). */
    fun blocked(): String?
    fun requestAccess(onResult: (PhotoAccess) -> Unit)
    /** Todas las fotos y vídeos (como mucho [max]), de la más reciente a la más antigua. Bloquea. */
    fun assets(max: Int): List<PhotoMeta>
    /** Capturas de pantalla creadas después de [sinceMs], de la más antigua a la más reciente, como mucho [max]. Bloquea. */
    fun screenshotsSince(sinceMs: Long, max: Int): List<PhotoMeta>
    /** SHA-256 del archivo original (solo si está en el iPhone: no se descarga de iCloud). Null si no se puede. Bloquea. */
    fun sha256(id: String): String?
    /**
     * Distancia de Vision entre cada foto de [ids] y la siguiente (`VNFeaturePrintObservation.computeDistance`, revisión fija). Lista
     * de tamaño ids.size-1; null donde no se pudo. Bloquea y para entre fotos si [cancelled].
     */
    fun distances(ids: List<String>, cancelled: () -> Boolean, progress: (Int) -> Unit): List<Double?>
    /** Miniatura JPEG (unos 240 px) o null. */
    fun thumbnail(id: String, onResult: (ByteArray?) -> Unit)
    /** Copia la imagen a un archivo temporal sin ubicación ni datos de la cámara (para leerla con OCR). */
    fun exportImage(id: String, onResult: (String?, String?) -> Unit)
    /** Pide a iOS borrar (iOS pregunta; van a «Eliminado»). [onResult]: (borradas, motivo si no). */
    fun delete(ids: List<String>, onResult: (Boolean, String?) -> Unit)
    /** Alternativa si no se puede borrar: las pone en el álbum [title] (lo crea si no existe). */
    fun addToAlbum(ids: List<String>, title: String, onResult: (Boolean, String?) -> Unit)
}

enum class PhotoCategory(val label: String, val help: String) {
    EXACT("Duplicados exactos", "El mismo archivo guardado más de una vez (huella SHA-256 idéntica). Se conserva una copia."),
    SIMILAR("Parecidas", "Fotos casi iguales hechas seguidas. Se propone conservar la de más resolución; revísalas antes."),
    BURST("Ráfagas", "Fotos de una ráfaga. Se conserva la que elegiste tú (o, si no elegiste, la que la representa en Fotos); tus otras elegidas no se marcan."),
    OLD_SHOTS("Capturas antiguas", "Capturas de pantalla de hace más de 30 días."),
    BIG_VIDEOS("Vídeos grandes", "Vídeos de más de 200 MB (o de más de 5 minutos si no se sabe el tamaño)."),
}

/**
 * Un grupo para revisar. [keep]: la que se propone conservar (null en capturas y vídeos: cada una va por su cuenta). [spare]: otras
 * que tampoco se marcan de partida (en las ráfagas, las demás que eligió la persona); se pueden marcar a mano.
 */
data class PhotoGroup(val category: PhotoCategory, val ids: List<String>, val keep: String?, val bytes: Long, val spare: List<String> = emptyList())

data class PhotoCleanResult(
    val groups: List<PhotoGroup>,
    /** Fotos y vídeos mirados. */
    val scanned: Int,
    /** Candidatas a duplicado exacto que no se pudieron leer (p. ej. solo están en iCloud). */
    val unreadable: Int = 0,
    /** Se cortó al llegar al límite. */
    val truncated: Boolean = false,
    /** Distancia de corte que se usó para «Parecidas» (para el informe y calibrar). */
    val similarCut: Double? = null,
) {
    fun of(c: PhotoCategory) = groups.filter { it.category == c }
}

/** Lógica pura de la limpieza de Fotos. */
object PhotoSweep {
    const val MAX_ASSETS = 20_000
    const val MAX_HASH = 2_000
    const val MAX_SIMILAR = 3_000
    const val OLD_SHOT_DAYS = 30
    const val BIG_VIDEO = 200L * 1_000_000
    const val LONG_VIDEO_S = 300.0
    /** Dos fotos solo pueden ser «parecidas» si se hicieron con menos de 10 minutos de diferencia. */
    const val SIMILAR_GAP_MS = 10 * 60 * 1000L
    const val ALBUM = "AllThis – revisar"
    /** Respuesta de [PhotoLibrary.delete] cuando la persona dice «No» en la alerta de iOS (entonces no se ofrece el álbum). */
    const val CANCELLED = "Cancelado: no se ha borrado nada."

    /**
     * Sensibilidad de «Parecidas». La escala de distancias de Vision no está documentada y cambia con la revisión del modelo, así
     * que el corte es relativo: una fracción de la distancia mediana entre fotos seguidas de la propia fototeca.
     */
    enum class Level(val label: String, val factor: Double) { STRICT("Muy parecidas", 0.35), NORMAL("Parecidas", 0.5), WIDE("Algo parecidas", 0.65) }

    /** Tamaño conocido o estimado (para ordenar y sumar). */
    private fun size(p: PhotoMeta) = p.bytes.coerceAtLeast(0)

    /** La que se conserva: favorita, luego la de más píxeles, luego la más antigua (el original), luego por id. */
    fun keeper(list: List<PhotoMeta>): PhotoMeta? = list.sortedWith(
        compareByDescending<PhotoMeta> { it.favorite }.thenByDescending { it.width.toLong() * it.height }.thenBy { it.created }.thenBy { it.id },
    ).firstOrNull()

    /** Candidatas a duplicado exacto: mismo tipo, mismas dimensiones y mismo tamaño conocido (solo a estas se les calcula la huella). */
    fun exactCandidates(list: List<PhotoMeta>): List<List<PhotoMeta>> = list.filter { it.bytes > 0 }
        .groupBy { Triple(it.video, it.width to it.height, it.bytes) }.values.filter { it.size > 1 }

    fun exactGroups(list: List<PhotoMeta>, hashes: Map<String, String>): List<PhotoGroup> {
        val byId = list.associateBy { it.id }
        return hashes.entries.groupBy({ it.value.lowercase() }, { it.key }).values.filter { it.size > 1 }.mapNotNull { ids ->
            val items = ids.mapNotNull(byId::get)
            val keep = keeper(items) ?: return@mapNotNull null
            PhotoGroup(PhotoCategory.EXACT, items.sortedBy { it.created }.map { it.id }, keep.id, items.filter { it.id != keep.id }.sumOf(::size))
        }.sortedByDescending { it.bytes }
    }

    /** Corte de distancia para [level]: fracción de la mediana de las distancias medidas; null si no hay bastantes (menos de 5). */
    fun cut(distances: List<Double?>, level: Level): Double? {
        val d = distances.filterNotNull().filter { it >= 0 }.sorted()
        if (d.size < 5) return null
        val median = if (d.size % 2 == 1) d[d.size / 2] else (d[d.size / 2 - 1] + d[d.size / 2]) / 2
        return if (median <= 0) null else median * level.factor
    }

    /**
     * Grupos de fotos parecidas a partir de [sorted] (fotos ordenadas por fecha) y la distancia entre cada una y la siguiente. Se
     * encadenan las seguidas que están por debajo del corte y a menos de [SIMILAR_GAP_MS]. Lo que ya es duplicado exacto o ráfaga no entra.
     */
    fun similarGroups(sorted: List<PhotoMeta>, distances: List<Double?>, cut: Double?, exclude: Set<String> = emptySet()): List<PhotoGroup> {
        if (cut == null || sorted.size < 2) return emptyList()
        val out = mutableListOf<PhotoGroup>()
        var run = mutableListOf(sorted[0])
        fun close() {
            val items = run.filter { it.id !in exclude }
            if (items.size > 1) {
                val keep = keeper(items)!!
                out += PhotoGroup(PhotoCategory.SIMILAR, items.map { it.id }, keep.id, items.filter { it.id != keep.id }.sumOf(::size))
            }
        }
        for (i in 1 until sorted.size) {
            val d = distances.getOrNull(i - 1)
            val near = d != null && d <= cut && sorted[i].created - sorted[i - 1].created in 0..SIMILAR_GAP_MS
            if (near) run += sorted[i] else { close(); run = mutableListOf(sorted[i]) }
        }
        close()
        return out
    }

    /**
     * Ráfagas (revisión 10-dic): la fototeca se lee con `includeAllBurstAssets` (por defecto iOS solo da la representativa y las que
     * eligió la persona, nunca las descartables). Se conserva la primera que eligió la persona; si no eligió ninguna, la que representa
     * la ráfaga en Fotos; si no, la que propuso iOS; si no, [keeper]. Las demás elegidas por la persona no se marcan de partida
     * ([PhotoGroup.spare]) ni cuentan en lo que se liberaría.
     */
    fun bursts(list: List<PhotoMeta>): List<PhotoGroup> = list.filter { !it.burstId.isNullOrBlank() }.groupBy { it.burstId!! }.values
        .filter { it.size > 1 }.map { all ->
            val items = all.sortedBy { it.created }
            val keep = items.firstOrNull { it.burstUserPick } ?: items.firstOrNull { it.burstRepresentative } ?: items.firstOrNull { it.burstPick } ?: keeper(items)!!
            val spare = items.filter { it.burstUserPick && it.id != keep.id }.map { it.id }
            PhotoGroup(PhotoCategory.BURST, items.map { it.id }, keep.id, items.filter { it.id != keep.id && it.id !in spare }.sumOf(::size), spare)
        }.sortedByDescending { it.ids.size }

    fun oldScreenshots(list: List<PhotoMeta>, now: Long, days: Int = OLD_SHOT_DAYS): List<PhotoGroup> {
        val limit = now - days * 86_400_000L
        val old = list.filter { it.screenshot && !it.video && !it.favorite && it.created in 1 until limit }.sortedBy { it.created }
        return if (old.isEmpty()) emptyList() else listOf(PhotoGroup(PhotoCategory.OLD_SHOTS, old.map { it.id }, null, old.sumOf(::size)))
    }

    fun bigVideos(list: List<PhotoMeta>): List<PhotoGroup> {
        val big = list.filter { it.video && (it.bytes >= BIG_VIDEO || (it.bytes <= 0 && it.seconds >= LONG_VIDEO_S)) }
            .sortedWith(compareByDescending<PhotoMeta> { it.bytes }.thenByDescending { it.seconds })
        return if (big.isEmpty()) emptyList() else listOf(PhotoGroup(PhotoCategory.BIG_VIDEOS, big.map { it.id }, null, big.sumOf(::size)))
    }

    /**
     * Selección de partida: en los grupos con una que se conserva, todas menos esa y las [PhotoGroup.spare] (las que eligió la
     * persona en una ráfaga, aunque salgan también en otro grupo); capturas y vídeos, ninguna (se eligen a mano).
     */
    fun defaultSelection(r: PhotoCleanResult): Set<String> {
        val spared = r.groups.flatMap { it.spare }.toSet()
        return r.groups.filter { it.keep != null }.flatMap { g -> g.ids.filter { it != g.keep } }.filterNot { it in spared }.toSet()
    }

    /** Lo que se liberaría con [selected] (solo cuenta los tamaños conocidos). */
    fun reclaim(list: List<PhotoMeta>, selected: Set<String>): Long = list.filter { it.id in selected }.sumOf(::size)

    /** Nunca se borra la que se propone conservar de un grupo, aunque se haya marcado (lo comprueba también la pantalla). */
    fun safeToDelete(r: PhotoCleanResult, selected: Set<String>): List<String> {
        val keepers = r.groups.mapNotNull { it.keep }.toSet()
        val there = r.groups.flatMap { it.ids }.toSet()
        return selected.filter { it !in keepers && it in there }.sorted()
    }

    /** Quita del resultado lo que ya se borró (o se movió al álbum). */
    fun without(r: PhotoCleanResult, gone: Set<String>): PhotoCleanResult = r.copy(groups = r.groups.mapNotNull { g ->
        val left = g.ids.filter { it !in gone }
        when {
            g.keep != null && left.size < 2 -> null
            left.isEmpty() -> null
            else -> g.copy(ids = left)
        }
    })

    /** «3 grupos · 1,2 GB que se pueden liberar». */
    fun summary(r: PhotoCleanResult, list: List<PhotoMeta>): String {
        val free = reclaim(list, defaultSelection(r))
        val n = r.groups.size
        return if (n == 0) "No se ha encontrado nada que limpiar en ${r.scanned} fotos y vídeos."
        else "$n grupo${if (n == 1) "" else "s"} para revisar en ${r.scanned} fotos y vídeos" + (if (free > 0) " · unos ${SizeFormat.bytes(free)} con lo propuesto" else "") + "."
    }

    /**
     * Todo el análisis, sin PhotoKit: [hash] y [dist] son las funciones del iPhone (o de las pruebas). Lo exacto solo se calcula de
     * las candidatas ([MAX_HASH] como mucho) y lo parecido de las [MAX_SIMILAR] fotos más recientes.
     */
    fun analyze(
        all: List<PhotoMeta>, now: Long, level: Level,
        hash: (String) -> String?, dist: (List<String>) -> List<Double?>,
        cancelled: () -> Boolean = { false }, step: (String, Int, Int) -> Unit = { _, _, _ -> },
    ): PhotoCleanResult {
        val candidates = exactCandidates(all).flatten().take(MAX_HASH)
        val hashes = HashMap<String, String>()
        var unreadable = 0
        candidates.forEachIndexed { i, p ->
            if (cancelled()) return@forEachIndexed
            step("Comparando archivos", i + 1, candidates.size)
            val h = hash(p.id)
            if (h == null) unreadable++ else hashes[p.id] = h
        }
        val exact = exactGroups(all, hashes)
        val burst = bursts(all)
        val taken = (exact + burst).flatMap { it.ids }.toSet()
        val photos = all.filter { !it.video && !it.screenshot }.sortedByDescending { it.created }.take(MAX_SIMILAR).sortedBy { it.created }
        val d = if (cancelled() || photos.size < 2) emptyList() else dist(photos.map { it.id })
        val c = cut(d, level)
        val similar = similarGroups(photos, d, c, taken)
        val groups = exact + similar + burst + oldScreenshots(all, now) + bigVideos(all)
        return PhotoCleanResult(groups, all.size, unreadable, all.size >= MAX_ASSETS || exactCandidates(all).flatten().size > MAX_HASH, c)
    }
}

/** Estado del análisis de Fotos (la pantalla lo recoge con collectAsState; nunca se escribe estado de Compose desde otro hilo). */
data class PhotoScanState(
    val running: Boolean = false,
    val step: String = "",
    val done: Int = 0,
    val total: Int = 0,
    val result: PhotoCleanResult? = null,
    val items: List<PhotoMeta> = emptyList(),
    val message: String? = null,
    /** Qué análisis es: lo marcado vale para él, aunque luego se quiten las borradas. */
    val run: Int = 0,
)

/** Análisis en segundo plano (Dispatchers.Default) que solo publica en un MutableStateFlow. */
object PhotoScan {
    private val flow = MutableStateFlow(PhotoScanState())
    val state: StateFlow<PhotoScanState> = flow.asStateFlow()
    private val work = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    @kotlin.concurrent.Volatile private var stop = false

    fun start(level: PhotoSweep.Level, now: Long = Store.now()) {
        if (flow.value.running) return
        stop = false
        flow.update { PhotoScanState(running = true, step = "Leyendo la fototeca", run = it.run) }
        job = work.launch {
            val r = runCatching {
                val all = PhotoLibrary.assets(PhotoSweep.MAX_ASSETS)
                flow.update { it.copy(items = all, total = all.size) }
                val res = PhotoSweep.analyze(all, now, level, PhotoLibrary::sha256,
                    dist = { ids -> PhotoLibrary.distances(ids, { stop }) { i -> flow.update { s -> s.copy(step = "Buscando fotos parecidas", done = i, total = ids.size) } } },
                    cancelled = { stop }, step = { s, i, n -> flow.update { it.copy(step = s, done = i, total = n) } })
                all to res
            }
            val (all, res) = r.getOrNull() ?: (emptyList<PhotoMeta>() to null)
            TechLog.event("fotos", if (res != null) "analisis" else "fallo", res?.let { "grupos=${it.groups.size}" } ?: "")
            val said = when { res == null -> "No se pudo leer la fototeca."; stop -> "Cancelado: se enseña lo encontrado hasta ahora."; else -> null }
            flow.update { PhotoScanState(running = false, result = res, items = all, message = said, run = it.run + 1) }
        }
    }

    fun cancel() { stop = true }

    /** Tras borrar o mover al álbum: se quitan del resultado. */
    fun removed(ids: Set<String>) = flow.update { s -> s.copy(result = s.result?.let { PhotoSweep.without(it, ids) }, items = s.items.filterNot { it.id in ids }) }

    fun message(m: String?) = flow.update { it.copy(message = m) }

    /** Solo para las pruebas. */
    internal fun reset() { stop = true; job?.cancel(); flow.value = PhotoScanState() }
}
