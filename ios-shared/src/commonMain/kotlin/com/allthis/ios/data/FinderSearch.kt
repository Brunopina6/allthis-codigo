package com.allthis.ios.data

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.minus
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlin.math.ln

/**
 * File Finder: buscar ARCHIVOS, como `core-finder/Search.kt` de Android: modos de coincidencia, filtros, orden, páginas y
 * búsquedas guardadas. Desde el 16-dic, en varios sitios públicos a la vez ([FinderSource]); antes solo en GitHub.
 * Los enlaces manuales de Android no existen en el iPhone (no hay extensión de compartir en LiveContainer).
 */
data class FoundFile(
    val name: String,
    /** Para qué sistema parece ([FileKinds.of]): «iPhone», «Android», «Windows»… */
    val kind: String,
    val size: Long,
    val version: AppVersion,
    val tag: String,
    val releaseName: String,
    val prerelease: Boolean,
    /** Fecha de PUBLICACIÓN de la versión (AAAA-MM-DD), vacía si GitHub no la da. Nunca se inventa. */
    val published: String,
    val project: String,
    val pageUrl: String,
    val url: String,
    val downloads: Long,
    val digest: String = "",
    /** 16-dic: de qué sitio viene, con qué licencia y en qué otros sitios está el mismo archivo. */
    val source: FinderSource = FinderSource.GITHUB,
    val license: String = "",
    val alsoIn: List<String> = emptyList(),
) {
    fun asset(): GitHub.Asset = GitHub.Asset(name, size, downloads, url, digest)
    fun release(): GitHub.Release = GitHub.Release(tag, releaseName, published, prerelease, listOf(asset()), pageUrl)
}

/** Cómo se compara la consulta con el archivo (Android: `MatchMode`). */
enum class FinderMatch(val label: String) { ALL_WORDS("Todas las palabras"), EXACT("Exacta"), APPROX("Aproximada") }

/** Orden de los resultados (Android: `SortKey`). */
enum class FinderSortKey(val label: String) { RELEVANCE("Relevancia"), DATE("Fecha de publicación"), NAME("Nombre"), VERSION("Versión"), SIZE("Tamaño") }

/**
 * Filtros (Android: `FinderFilter`). Vacío = sin filtrar. Las fechas son de PUBLICACIÓN (AAAA-MM-DD, incluidas);
 * sin fecha conocida no entra si hay filtro de fecha. La versión desconocida no entra si hay filtro de versión.
 */
@Serializable
data class FinderFilter(
    val kinds: List<String> = emptyList(),
    val from: String = "",
    val to: String = "",
    val minVersion: String = "",
    val maxVersion: String = "",
    val includePrerelease: Boolean = true,
    /** 16-dic: sitios donde buscar ([FinderSource.name]). Vacío = todos. */
    val sources: List<String> = emptyList(),
) {
    val chosenSources: Set<FinderSource> get() = sources.mapNotNull(FinderSource::of).toSet().ifEmpty { FinderSource.entries.toSet() }
    val active: Boolean get() = sources.isNotEmpty() || kinds.isNotEmpty() || from.isNotBlank() || to.isNotBlank() || minVersion.isNotBlank() || maxVersion.isNotBlank() || !includePrerelease

    fun accepts(f: FoundFile): Boolean {
        if (kinds.isNotEmpty() && f.kind !in kinds) return false
        if (f.source !in chosenSources) return false
        if (!includePrerelease && (f.prerelease || f.version.isPrerelease)) return false
        if (from.isNotBlank() || to.isNotBlank()) {
            if (f.published.length < 10) return false
            if (from.isNotBlank() && f.published < from) return false
            if (to.isNotBlank() && f.published > to) return false
        }
        val min = minVersion.takeIf { it.isNotBlank() }?.let(AppVersion::parse)?.takeIf { it.known }
        val max = maxVersion.takeIf { it.isNotBlank() }?.let(AppVersion::parse)?.takeIf { it.known }
        if (min != null || max != null) {
            if (!f.version.known) return false
            if (min != null && f.version < min) return false
            if (max != null && f.version > max) return false
        }
        return true
    }

    companion object {
        /** «Publicado en los últimos N días» como en los chips de Android (7, 30, 365). */
        fun withinDays(days: Int, today: kotlinx.datetime.LocalDate = Format.today()): String =
            today.minus(DatePeriod(days = days)).toString()
    }
}

/** Búsqueda guardada con su modo, filtros y orden (Android: `SavedSearch`). */
@Serializable
data class FinderSavedSearch(
    val name: String,
    val query: String,
    val mode: String = FinderMatch.ALL_WORDS.name,
    val filter: FinderFilter = FinderFilter(),
    val sort: String = FinderSortKey.RELEVANCE.name,
    val ascending: Boolean = false,
    val savedAt: Long = 0,
) {
    val match: FinderMatch get() = FinderMatch.entries.firstOrNull { it.name == mode } ?: FinderMatch.ALL_WORDS
    val sortKey: FinderSortKey get() = FinderSortKey.entries.firstOrNull { it.name == sort } ?: FinderSortKey.RELEVANCE
}

/** Coincidencia y relevancia sin IA: palabras sin tildes y distancia de edición (Android: `QueryMatcher`). */
object FinderQuery {
    private fun words(s: String) = TextNorm.words(s)

    /** Puntuación (mayor = más relevante) o null si no coincide. Una consulta vacía coincide con todo (0). */
    fun score(query: String, mode: FinderMatch, f: FoundFile): Double? = score(FinderTerms.parse(query), query, mode, f)

    internal fun score(t: FinderTerms, query: String, mode: FinderMatch, f: FoundFile): Double? {
        if (!t.acceptsExt(f.name)) return null
        // Sin extensión escrita también se mira tal cual («vlc.desktop» no acaba en una extensión conocida).
        val q = t.words
        if (q.isEmpty()) return 0.0
        if (TextNorm.normalize(query) == TextNorm.normalize(f.name)) return 130.0
        val name = words(VersionDetector.stripExtension(f.name))
        val project = words(f.project.replace('/', ' '))
        val extra = words(listOf(f.releaseName, f.tag).joinToString(" "))
        val base = when (mode) {
            FinderMatch.EXACT -> exact(q, name, project, extra)
            FinderMatch.ALL_WORDS -> allWords(q, name, project, extra)
            FinderMatch.APPROX -> approx(q, name + project + extra, name)
        } ?: return null
        // Desempates de Android: versiones finales y archivos más descargados primero.
        return base + (if (!f.prerelease) 2.0 else 0.0) + ln(1.0 + f.downloads.coerceAtLeast(0)) / 4
    }

    private fun containsPhrase(hay: List<String>, q: List<String>): Boolean =
        hay.size >= q.size && (0..hay.size - q.size).any { i -> q.indices.all { hay[i + it] == q[it] } }

    private fun exact(q: List<String>, name: List<String>, project: List<String>, extra: List<String>): Double? = when {
        name == q -> 100.0
        containsPhrase(name, q) -> 80.0
        containsPhrase(project, q) -> 60.0
        containsPhrase(extra, q) -> 40.0
        else -> null
    }

    private fun allWords(q: List<String>, name: List<String>, project: List<String>, extra: List<String>): Double? {
        val all = name + project + extra
        // «smart tube» = «SmartTube» y «smarttube» = «smart-tube»: sin separadores, con menos puntos que la coincidencia por palabras.
        if (!q.all { w -> all.any { it.startsWith(w) } }) {
            val glued = q.joinToString("")
            return if (glued.length >= 4 && listOf(name, project, extra).any { glued in it.joinToString("") }) 40.0 else null
        }
        val inName = q.count { w -> name.any { it.startsWith(w) } }
        return 50.0 + inName * 10 + (if (containsPhrase(name, q)) 15 else 0)
    }

    private fun approx(q: List<String>, all: List<String>, name: List<String>): Double? {
        var total = 0.0
        for (w in q) {
            val max = allowedErrors(w).coerceAtLeast(if (w.length >= 3) 1 else 0)
            val best = all.minOfOrNull { t ->
                if (t.startsWith(w)) 0 else distance(w, if (t.length > w.length + max) t.substring(0, w.length) else t, max)
            } ?: return null
            if (best > max) return null
            total += 10.0 - best * 3 + (if (name.any { distance(w, it.take(w.length + max), max) <= max }) 5 else 0)
        }
        return 20.0 + total
    }

    /** Errores tolerados según la longitud (Android: `Fuzzy.allowedErrors`). */
    internal fun allowedErrors(term: String): Int = when { term.length <= 3 -> 0; term.length <= 6 -> 1; else -> 2 }

    /** Distancia de edición con transposición adyacente y tope (Android: `Fuzzy.distance`). */
    internal fun distance(a: String, b: String, max: Int): Int {
        if (a == b) return 0
        if (kotlin.math.abs(a.length - b.length) > max) return max + 1
        var prev2 = IntArray(b.length + 1)
        var prev = IntArray(b.length + 1) { it }
        var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            var rowMin = cur[0]
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) cur[j] = minOf(cur[j], prev2[j - 2] + 1)
                rowMin = minOf(rowMin, cur[j])
            }
            if (rowMin > max) return max + 1
            val t = prev2; prev2 = prev; prev = cur; cur = t
        }
        return prev[b.length]
    }
}

data class FinderScored(val file: FoundFile, val score: Double)

object FinderSorter {
    /** Ordena; lo desconocido (sin fecha, sin tamaño, versión desconocida) va al final en los dos sentidos, como Android. */
    fun sort(items: List<FinderScored>, key: FinderSortKey, ascending: Boolean): List<FinderScored> {
        fun <K : Comparable<K>> by(k: (FinderScored) -> K?): List<FinderScored> {
            val (known, unknown) = items.partition { k(it) != null }
            val sorted = known.sortedWith(compareBy<FinderScored> { k(it)!! }.thenBy { it.file.name.lowercase() })
            return (if (ascending) sorted else sorted.reversed()) + unknown
        }
        return when (key) {
            FinderSortKey.RELEVANCE -> by { it.score }
            FinderSortKey.DATE -> by { it.file.published.takeIf { p -> p.length >= 10 } }
            FinderSortKey.NAME -> by { TextNorm.normalize(it.file.name) }
            FinderSortKey.SIZE -> by { it.file.size.takeIf { s -> s > 0 } }
            FinderSortKey.VERSION -> VersionSort.sort(items, ascending) { it.file.version }
        }
    }

    fun apply(query: String, mode: FinderMatch, filter: FinderFilter, key: FinderSortKey, ascending: Boolean, files: List<FoundFile>): List<FinderScored> =
        FinderTerms.parse(query).let { t ->
            // Un enlace o «usuario/repo» ya dice de dónde: se enseñan todos sus archivos (el enlace entero no está en ningún nombre).
            val direct = GitHub.repoFromLink(query) != null
            sort(files.filter(filter::accepts).mapNotNull { f -> (if (direct) 0.0 else FinderQuery.score(t, query, mode, f))?.let { FinderScored(f, it) } }, key, ascending)
        }
}

/** Variantes de un mismo archivo (misma versión de un proyecto en distintas arquitecturas), como `FileGroup` de Android. */
data class FinderFileGroup(val key: String, val files: List<FoundFile>) {
    val head: FoundFile get() = files.first()
    val archs: List<String> get() = files.mapNotNull { Arch.of(it.name) }.distinct()
}

object FinderGrouping {
    /** Clave de variante (Android: `Grouping.variantKey`): proyecto + versión + nombre sin arquitectura ni versión + tipo. */
    fun variantKey(f: FoundFile): String {
        // Solo los programas tienen variantes: «01.mp3» y «02.mp3» son dos canciones, no dos versiones de la misma.
        if (f.kind !in FileKinds.software || f.source !in setOf(FinderSource.GITHUB, FinderSource.GITLAB)) return f.url
        val base = VersionDetector.stripExtension(Arch.strip(f.name)).lowercase()
            .replace(f.tag.lowercase().removePrefix("v"), "")
            .replace(f.version.normalized.lowercase(), "")
            .replace(Regex("[^a-z]+"), "")
        return listOf(TextNorm.normalize(f.project), f.version.normalized.lowercase(), base, f.kind).joinToString("|")
    }

    /** Agrupa manteniendo el orden elegido (el del primer archivo de cada grupo); el mismo enlace dos veces cuenta una. */
    fun group(files: List<FoundFile>): List<FinderFileGroup> {
        val map = LinkedHashMap<String, MutableList<FoundFile>>()
        files.distinctBy { it.url }.forEach { map.getOrPut(variantKey(it)) { mutableListOf() } += it }
        return map.map { (k, v) -> FinderFileGroup(k, v) }
    }
}

/** Una página de resultados: lo que llegó, si hay más y los errores por repositorio (resultados parciales). */
data class FinderPage(val files: List<FoundFile>, val page: Int, val hasMore: Boolean, val errors: List<String> = emptyList(), val cancelled: Boolean = false)

/** Lo que dan varios sitios a la vez. [next]: la página siguiente de cada sitio que tiene más; [failed]: la que no se pudo leer (para reintentar);
 * [problems]: lo que ha contestado cada sitio que respondió (vacío si fue bien). Los que no llegaron a contestar por «Cancelar» no están. */
data class FinderRound(val files: List<FoundFile>, val next: Map<FinderSource, Int>, val failed: Map<FinderSource, Int>, val problems: Map<FinderSource, List<String>>, val cancelled: Boolean) {
    val errors: List<String> get() = problems.values.flatten()
    val answered: Set<FinderSource> get() = problems.keys
}

/**
 * Buscador de archivos (Android: `FederatedSearch`). [federated] pregunta a todos los sitios a la vez; [search] es la parte de
 * GitHub: busca repositorios de 4 en 4 (sin cuenta son 60 lecturas por hora: cada búsqueda gasta hasta 4) y lee las 10 últimas publicaciones de cada uno; un «usuario/repo» o un enlace de github.com va directo a sus publicaciones (y entonces
 * las páginas son de publicaciones). Los repositorios archivados se saltan salvo que sea el único resultado.
 */
object FinderFileSearch {
    const val reposPerPage = 4
    const val releasesPerRepo = 10
    private val json = Json { ignoreUnknownKeys = true }

    fun reposUrl(q: String, page: Int) = "${GitHub.API}/search/repositories?q=${FinderTerms.parse(q).text.encodeUrl()}&per_page=$reposPerPage&page=$page"
    fun releasesUrl(repo: String, page: Int) = "${GitHub.API}/repos/$repo/releases?per_page=$releasesPerRepo&page=$page"

    /** `total_count` de la búsqueda de repositorios (0 si no viene). */
    fun total(text: String): Long = runCatching { (json.parseToJsonElement(text).jsonObject["total_count"] as? JsonPrimitive)?.longOrNull }.getOrNull() ?: 0

    /** Archivos de las publicaciones de un repositorio, con la versión detectada de la etiqueta o del nombre. */
    fun toFiles(repo: String, releases: List<GitHub.Release>): List<FoundFile> = releases.flatMap { r ->
        r.assets.map { a ->
            FoundFile(a.name, a.kind, a.size, VersionDetector.forAsset(r.tag, a.name), r.tag, r.name, r.prerelease, r.date, repo, r.url, a.url, a.downloads, a.digest)
        }
    }

    suspend fun search(query: String, page: Int = 1, cancelled: () -> Boolean = { false }, onPartial: (List<FoundFile>) -> Unit = {}): FinderPage {
        val q = query.trim()
        if (q.isBlank()) return FinderPage(emptyList(), page, false)
        val files = ArrayList<FoundFile>()
        val errors = ArrayList<String>()
        val direct = GitHub.repoFromLink(q)
        var hasMore = false
        val repos: List<String> = if (direct != null) listOf(direct) else {
            val reply = FinderHttp.get("GitHub", reposUrl(q, page))
            val body = reply.text
            val list = body?.let(GitHub::repos)
            if (list == null) {
                errors += reply.problem ?: "GitHub ha respondido algo que no se entiende."
                emptyList()
            } else {
                hasMore = page.toLong() * reposPerPage < minOf(total(body), 1000L)
                list.filter { !it.archived || list.size == 1 }.map { it.fullName }
            }
        }
        for (repo in repos) {
            if (cancelled()) return FinderPage(files, page, hasMore, errors, cancelled = true)
            val reply = FinderHttp.get("GitHub", releasesUrl(repo, if (direct != null) page else 1))
            val rel = reply.text?.let(GitHub::releases)
            if (rel == null) {
                // Con el límite agotado, las siguientes fallarían igual: se dice una vez y se deja de preguntar.
                if (reply.problem?.contains("límite") == true) { errors += reply.problem; break }
                errors += "$repo: no se pudieron leer sus publicaciones"; continue
            }
            if (direct != null) hasMore = rel.size >= releasesPerRepo
            files += toFiles(repo, rel)
            onPartial(files.toList())
        }
        return FinderPage(files, page, hasMore, errors, cancelled = cancelled())
    }

    /** Sitios a los que se preguntará: los elegidos que puedan tener esa extensión. Un enlace o «usuario/repo» va solo a GitHub. */
    fun targets(query: String, chosen: Set<FinderSource>): Set<FinderSource> =
        if (GitHub.repoFromLink(query) != null) setOf(FinderSource.GITHUB)
        else FinderTerms.parse(query).let { t -> if (t.text.isBlank()) emptySet() else chosen.filter { it.serves(t.exts) }.toSet() }

    /**
     * Pregunta a la vez a cada sitio de [pages] por su página. Cada sitio enseña lo suyo en cuanto llega y, si uno falla, los demás siguen: su error queda
     * en [FinderRound.errors] y el sitio en [FinderRound.failed]. Nunca descarga archivos.
     */
    suspend fun federated(query: String, pages: Map<FinderSource, Int>, cancelled: () -> Boolean = { false }, onPartial: (List<FoundFile>) -> Unit = {}): FinderRound = coroutineScope {
        val terms = FinderTerms.parse(query)
        val lock = Mutex()
        val got = LinkedHashMap<FinderSource, List<FoundFile>>()
        suspend fun show(s: FinderSource, files: List<FoundFile>) = lock.withLock { got[s] = files; if (!cancelled()) onPartial(FinderSource.entries.flatMap { got[it].orEmpty() }) }
        val jobs = pages.entries.sortedBy { it.key.ordinal }.map { (s, page) ->
            async {
                val p = if (s == FinderSource.GITHUB) search(query, page, cancelled).let { SourcePage(it.files, it.hasMore, it.errors, cut = it.cancelled) } else s.ask(terms, page)
                show(s, p.files)
                s to p
            }
        }
        // «Cancelar» no espera al sitio más lento: se queda lo que ya había llegado.
        while (jobs.any { it.isActive } && !cancelled()) delay(50)
        val stopped = cancelled()
        if (stopped) jobs.forEach { it.cancel() }
        val done = if (stopped) jobs.filter { it.isCompleted && !it.isCancelled }.map { it.await() } else jobs.awaitAll()
        // Una página cortada a medias por «Cancelar» se vuelve a pedir entera: lo repetido se junta.
        FinderRound(done.flatMap { it.second.files }, done.filter { it.second.hasMore || it.second.cut }.associate { (s, p) -> s to pages.getValue(s) + if (p.cut) 0 else 1 },
            done.filter { it.second.failed && !it.second.cut }.associate { it.first to pages.getValue(it.first) }, done.associate { it.first to it.second.problems }, stopped)
    }
}

/** Guarda la búsqueda (sustituye la de la misma consulta, como Android) con su modo, filtros y orden. */
fun Store.saveFinderSearch(query: String, mode: FinderMatch, filter: FinderFilter, key: FinderSortKey, ascending: Boolean) = update { d ->
    val q = query.trim()
    if (q.isBlank()) d else d.copy(finderSaved = (listOf(FinderSavedSearch(q, q, mode.name, filter, key.name, ascending, Store.now())) +
        d.finderSaved.filterNot { it.query == q }).take(50))
}

fun Store.removeFinderSaved(query: String) = update { d -> d.copy(finderSaved = d.finderSaved.filterNot { it.query == query }) }
