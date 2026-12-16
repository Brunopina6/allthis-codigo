package com.allthis.ios.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

// =====================================================================================================
// File Finder (16-dic, 0.16.0): sitios públicos donde se buscan archivos. Todos con su API oficial, gratuita, sin cuenta
// ni clave, y solo al pulsar «Buscar». Se envían las palabras buscadas y nada más. Buscar NO descarga ningún archivo.
// Fuera a propósito: buscadores de torrents, «todo gratis», lectura de páginas web y sitios sin API de búsqueda oficial.
// =====================================================================================================

enum class FinderSource(val label: String, val about: String) {
    GITHUB("GitHub", "Programas publicados por sus autores"),
    GITLAB("GitLab", "Programas publicados por sus autores"),
    FDROID("F-Droid", "Aplicaciones libres para Android"),
    ARCHIVE("Internet Archive", "Libros, audio, vídeo y programas con licencia declarada"),
    COMMONS("Wikimedia Commons", "Imágenes, audio, vídeo y PDF de uso libre"),
    ZENODO("Zenodo", "Documentos y datos de investigación en abierto"),
    ;

    /** ¿Tiene sentido preguntar a este sitio por esas extensiones? Evita peticiones que no pueden dar nada. */
    fun serves(exts: List<String>): Boolean = when {
        exts.isEmpty() -> true
        this == FDROID -> "apk" in exts
        this == COMMONS -> exts.any { it in CommonsApi.mimes }
        else -> true
    }

    companion object {
        fun of(name: String): FinderSource? = entries.firstOrNull { it.name == name }
    }
}

/** Respuesta de un sitio: el texto, o por qué no lo hay. */
internal data class FinderReply(val text: String?, val problem: String? = null)

internal object FinderHttp {
    const val timeoutMs = 20_000L
    /** Espera antes del único reintento de un sitio saturado (las pruebas la acortan). */
    var retryMs = 1_500L

    suspend fun get(site: String, url: String): FinderReply {
        val first = once(site, url)
        if (first.second !in busy) return first.first
        delay(retryMs)
        return once(site, url).first
    }

    private val busy = setOf(500, 502, 503, 504)

    private suspend fun once(site: String, url: String): Pair<FinderReply, Int> {
        val r = withTimeoutOrNull(timeoutMs) { httpAwait("GET", url) } ?: return FinderReply(null, "$site tarda demasiado en responder.") to 0
        val text = r.body?.let { b -> withContext(Dispatchers.Default) { b.decodeToString() } }
        return when {
            r.status in 200..299 && text != null -> FinderReply(text) to r.status
            else -> FinderReply(null, problem(site, r)) to r.status
        }
    }

    fun problem(site: String, r: HttpReply, now: Long = Store.now()): String = when {
        r.status == 0 -> "$site no responde. Comprueba la conexión."
        r.status == 429 || r.status == 403 && (r.headers["x-ratelimit-remaining"] == "0" || r.headers["retry-after"] != null) -> {
            val wait = r.headers["retry-after"]?.trim()?.toLongOrNull()
                ?: r.headers["x-ratelimit-reset"]?.trim()?.toLongOrNull()?.let { it - now / 1000 }
            "$site ha llegado a su límite de búsquedas sin cuenta." + (wait?.takeIf { it in 1..86_400 }?.let { " Prueba dentro de ${(it + 59) / 60} min." } ?: " Prueba dentro de un rato.")
        }
        r.status == 403 || r.status == 401 -> "$site no permite esta búsqueda ahora."
        r.status in 500..599 -> "$site está saturado o en mantenimiento."
        else -> "$site ha respondido con el error ${r.status}."
    }
}

/** Resultado de un sitio en una página. */
internal data class SourcePage(val files: List<FoundFile>, val hasMore: Boolean, val problems: List<String> = emptyList(), val cut: Boolean = false) {
    /** No ha dado nada por un fallo: se puede reintentar. */
    val failed: Boolean get() = files.isEmpty() && problems.isNotEmpty()
}

private fun JsonElement?.o(): JsonObject? = this as? JsonObject
private fun JsonElement?.a(): List<JsonElement> = (this as? JsonArray).orEmpty()
private fun JsonObject.s(k: String): String = (this[k] as? JsonPrimitive)?.contentOrNull.orEmpty()
private fun JsonObject.n(k: String): Long = (this[k] as? JsonPrimitive)?.let { it.longOrNull ?: it.contentOrNull?.toLongOrNull() } ?: 0
/** Texto o primera posición de una lista (Internet Archive manda las dos cosas). */
private fun JsonObject.first(k: String): String = s(k).ifBlank { (this[k].a().firstOrNull() as? JsonPrimitive)?.contentOrNull.orEmpty() }
private fun json(text: String): JsonElement? = runCatching { Json.parseToJsonElement(text) }.getOrNull()
private suspend fun <T> parsing(block: () -> T): T = withContext(Dispatchers.Default) { block() }
private fun String.encodePath(): String = split('/').joinToString("/") { it.encodeUrl() }
private fun https(url: String): String? = url.takeIf { it.startsWith("https://") && it.length < 2000 }

/** Nombre, tipo y versión. La versión solo se deduce en programas: «Nocturne op.9» no es la versión 9. */
private fun found(name: String, size: Long, tag: String, title: String, published: String, project: String, page: String, url: String, source: FinderSource,
                  digest: String = "", license: String = "", downloads: Long = 0, prerelease: Boolean = false): FoundFile {
    val kind = FileKinds.of(name)
    val version = if (kind in FileKinds.software) VersionDetector.forAsset(tag, name) else AppVersion.unknown(name)
    return FoundFile(name, kind, size, version, tag, title, prerelease, published.take(10).takeIf { it.length == 10 }.orEmpty(), project, page, url, downloads, digest, source, license)
}

private fun unreadable(site: String) = "$site ha respondido algo que no se entiende."

internal object GitLabApi {
    const val api = "https://gitlab.com/api/v4"
    const val projects = 3
    private const val site = "GitLab"
    fun searchUrl(q: String, page: Int) = "$api/projects?search=${q.encodeUrl()}&order_by=star_count&sort=desc&simple=true&per_page=$projects&page=$page"
    fun releasesUrl(path: String) = "$api/projects/${path.encodeUrl()}/releases?per_page=5"

    fun projectPaths(text: String): List<String>? = (json(text) as? JsonArray)?.mapNotNull { it.o()?.s("path_with_namespace")?.ifBlank { null } }

    fun files(path: String, text: String): List<FoundFile>? = (json(text) as? JsonArray)?.mapNotNull { it.o() }?.filterNot { it.s("upcoming_release") == "true" }?.flatMap { r ->
        val tag = r.s("tag_name")
        r["assets"].o()?.get("links").a().mapNotNull { it.o() }.mapNotNull { l ->
            val url = https(l.s("direct_asset_url").ifBlank { l.s("url") }) ?: return@mapNotNull null
            // El nombre lo escribe el autor («Instalador para Windows»): si no parece un archivo, se usa el del enlace.
            val last = url.substringBefore('?').substringAfterLast('/')
            val name = l.s("name").takeIf { VersionDetector.stripExtension(it) != it } ?: last
            if (VersionDetector.stripExtension(name) == name) null
            else found(name, 0, tag, r.s("name").ifBlank { tag }, r.s("released_at"), path, "https://gitlab.com/$path/-/releases", url, FinderSource.GITLAB)
        }
    }

    suspend fun search(t: FinderTerms, page: Int): SourcePage {
        val r = FinderHttp.get(site, searchUrl(t.text, page))
        val paths = projectPaths(r.text ?: return SourcePage(emptyList(), false, listOf(r.problem!!))) ?: return SourcePage(emptyList(), false, listOf(unreadable(site)))
        val problems = ArrayList<String>()
        val files = paths.flatMap { p ->
            val rel = FinderHttp.get(site, releasesUrl(p))
            val list = rel.text?.let { files(p, it) }
            if (list == null) problems += "$p: no se pudieron leer sus publicaciones"
            list.orEmpty()
        }
        return SourcePage(files, paths.size >= projects, problems)
    }
}

internal object FDroidApi {
    const val perPage = 5
    private const val site = "F-Droid"
    private val id = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+$")
    data class App(val id: String, val name: String, val summary: String)

    fun searchUrl(q: String) = "https://search.f-droid.org/api/search_apps?q=${q.encodeUrl()}"
    fun packageUrl(id: String) = "https://f-droid.org/api/v1/packages/$id"

    fun apps(text: String): List<App>? = (json(text).o()?.get("apps") as? JsonArray)?.mapNotNull { it.o() }?.mapNotNull { a ->
        a.s("url").trimEnd('/').substringAfterLast('/').takeIf(id::matches)?.let { App(it, a.s("name"), a.s("summary")) }
    }

    /** La versión que recomienda F-Droid (la otra arquitectura no se puede distinguir con esta API). */
    fun file(app: App, text: String): FoundFile? {
        val o = json(text).o() ?: return null
        val code = o.n("suggestedVersionCode").takeIf { it > 0 } ?: return null
        val version = o["packages"].a().mapNotNull { it.o() }.firstOrNull { it.n("versionCode") == code }?.s("versionName").orEmpty()
        val name = "${app.id}_$code.apk"
        return found(name, 0, version, app.name, "", app.id, "https://f-droid.org/packages/${app.id}/", "https://f-droid.org/repo/$name", FinderSource.FDROID, license = "Software libre")
    }

    suspend fun search(t: FinderTerms, page: Int): SourcePage {
        val r = FinderHttp.get(site, searchUrl(t.text))
        val all = apps(r.text ?: return SourcePage(emptyList(), false, listOf(r.problem!!))) ?: return SourcePage(emptyList(), false, listOf(unreadable(site)))
        val problems = ArrayList<String>()
        val files = all.drop((page - 1) * perPage).take(perPage).mapNotNull { a ->
            val p = FinderHttp.get(site, packageUrl(a.id))
            if (p.text == null) { problems += "${a.name}: ${p.problem}"; null } else file(a, p.text)
        }
        return SourcePage(files, all.size > page * perPage, problems)
    }
}

/** Solo fichas con licencia declarada y acceso libre: cualquiera puede subir cosas ahí, y sin licencia no se sabe si se puede compartir. */
internal object ArchiveApi {
    const val perPage = 4
    const val filesPerItem = 60
    private const val site = "Internet Archive"
    private val id = Regex("^[A-Za-z0-9._-]{1,120}$")
    private val formats = mapOf("pdf" to "PDF", "epub" to "EPUB", "mp3" to "MP3", "flac" to "Flac", "zip" to "ZIP", "iso" to "ISO", "txt" to "Text", "mp4" to "MPEG4", "ogg" to "Ogg")
    private val internalNames = Regex("(?:_meta\\.(?:xml|sqlite)|_files\\.xml|_archive\\.torrent|_reviews\\.xml|__ia_thumb\\.jpg)$")

    fun query(t: FinderTerms): String = buildString {
        append("title:(").append(t.text).append(") AND licenseurl:* AND -access-restricted-item:true AND -mediatype:collection")
        t.exts.mapNotNull(formats::get).distinct().takeIf { it.size == t.exts.size && it.isNotEmpty() }?.let { append(" AND format:(").append(it.joinToString(" OR ")).append(')') }
    }
    fun searchUrl(t: FinderTerms, page: Int) = "https://archive.org/advancedsearch.php?q=${query(t).encodeUrl()}&fl%5B%5D=identifier&sort%5B%5D=downloads%20desc&rows=$perPage&page=$page&output=json"
    fun metadataUrl(id: String) = "https://archive.org/metadata/$id"

    fun ids(text: String): Pair<List<String>, Long>? {
        val r = json(text).o()?.get("response").o() ?: return null
        return r["docs"].a().mapNotNull { it.o()?.s("identifier")?.takeIf(id::matches) } to r.n("numFound")
    }

    fun files(t: FinderTerms, text: String): List<FoundFile>? {
        val root = json(text).o() ?: return null
        val meta = root["metadata"].o() ?: return null
        val item = meta.s("identifier").takeIf(id::matches) ?: return null
        val license = LicenseName.of(meta.first("licenseurl")) ?: return emptyList()
        if (meta.s("access-restricted-item") == "true") return emptyList()
        return root["files"].a().mapNotNull { it.o() }
            .filter { it.s("private") != "true" && it.s("source") != "metadata" && it.s("format") != "Metadata" && !internalNames.containsMatchIn(it.s("name")) }
            .filter { t.acceptsExt(it.s("name")) && '.' in it.s("name") }
            // Primero lo que subió el autor; después lo que generó el sitio (otros formatos del mismo contenido).
            .sortedBy { if (it.s("source") == "original") 0 else 1 }.take(filesPerItem)
            .map { f ->
                found(f.s("name").substringAfterLast('/'), f.n("size"), "", meta.first("title").ifBlank { item }, meta.first("publicdate"), item, "https://archive.org/details/$item",
                    "https://archive.org/download/$item/${f.s("name").encodePath()}", FinderSource.ARCHIVE, f.s("sha1").let { if (it.isBlank()) "" else "sha1:$it" }, license)
            }
    }

    suspend fun search(t: FinderTerms, page: Int): SourcePage {
        val r = FinderHttp.get(site, searchUrl(t, page))
        val (ids, total) = ids(r.text ?: return SourcePage(emptyList(), false, listOf(r.problem!!))) ?: return SourcePage(emptyList(), false, listOf(unreadable(site)))
        val problems = ArrayList<String>()
        val files = ids.flatMap { i ->
            val m = FinderHttp.get(site, metadataUrl(i))
            val list = m.text?.let { txt -> parsing { files(t, txt) } }
            if (list == null) problems += "$i: ${m.problem ?: unreadable(site)}"
            list.orEmpty()
        }
        return SourcePage(files, page.toLong() * perPage < total, problems)
    }
}

/** «https://creativecommons.org/licenses/by-sa/4.0/» → «CC BY-SA 4.0». Null si no hay enlace de licencia. */
internal object LicenseName {
    fun of(url: String): String? {
        val u = url.trim().lowercase().substringAfter("://").removePrefix("www.").trimEnd('/')
        if (u.isBlank()) return null
        val p = u.substringAfter('/', "").split('/')
        return when {
            "publicdomain/zero" in u -> "CC0 (dominio público)"
            "publicdomain" in u -> "Dominio público"
            u.startsWith("creativecommons.org/licenses/") && p.size >= 2 -> ("CC " + p[1].uppercase() + " " + p.getOrElse(2) { "" }).trim()
            else -> "Licencia propia: mírala en su página"
        }
    }
}

internal object CommonsApi {
    const val perPage = 20
    private const val site = "Wikimedia Commons"
    val mimes = mapOf(
        "pdf" to "application/pdf", "djvu" to "image/vnd.djvu", "jpg" to "image/jpeg", "jpeg" to "image/jpeg", "png" to "image/png", "gif" to "image/gif",
        "svg" to "image/svg+xml", "webp" to "image/webp", "tif" to "image/tiff", "tiff" to "image/tiff", "mp3" to "audio/mpeg", "wav" to "audio/x-wav", "flac" to "audio/x-flac",
        "ogg" to "application/ogg", "oga" to "application/ogg", "webm" to "video/webm", "ogv" to "application/ogg", "stl" to "application/sla",
    )

    fun query(t: FinderTerms) = t.text + (t.exts.mapNotNull(mimes::get).distinct().singleOrNull()?.let { " filemime:$it" } ?: "")
    fun searchUrl(t: FinderTerms, page: Int) = "https://commons.wikimedia.org/w/api.php?action=query&generator=search&gsrnamespace=6&gsrsearch=${query(t).encodeUrl()}&gsrlimit=$perPage&gsroffset=${(page - 1) * perPage}" +
        "&prop=imageinfo&iiprop=url%7Csize%7Csha1%7Ctimestamp%7Cextmetadata&iiextmetadatafilter=LicenseShortName&format=json&formatversion=2"

    /** La API responde 200 aunque esté saturada: hay que mirar el campo «error». */
    fun busy(text: String): Boolean = json(text).o()?.containsKey("error") == true

    fun files(t: FinderTerms, text: String): SourcePage? {
        val root = json(text).o()?.takeIf { "error" !in it } ?: return null
        val files = root["query"].o()?.get("pages").a().mapNotNull { it.o() }.sortedBy { it.n("index") }.mapNotNull { p ->
            val i = p["imageinfo"].a().firstOrNull().o() ?: return@mapNotNull null
            val name = p.s("title").substringAfter(':')
            val url = https(i.s("url").substringBefore('?')) ?: return@mapNotNull null
            if (!t.acceptsExt(name)) return@mapNotNull null
            val license = i["extmetadata"].o()?.get("LicenseShortName").o()?.s("value").orEmpty()
            found(name, i.n("size"), "", "", i.s("timestamp"), "Wikimedia Commons", https(i.s("descriptionurl")) ?: url, url, FinderSource.COMMONS,
                i.s("sha1").let { if (it.isBlank()) "" else "sha1:$it" }, license)
        }
        return SourcePage(files, root["continue"].o()?.containsKey("gsroffset") == true)
    }

    suspend fun search(t: FinderTerms, page: Int): SourcePage {
        var r = FinderHttp.get(site, searchUrl(t, page))
        if (r.text?.let(::busy) == true) { delay(FinderHttp.retryMs * 2); r = FinderHttp.get(site, searchUrl(t, page)) }
        val text = r.text ?: return SourcePage(emptyList(), false, listOf(r.problem!!))
        if (busy(text)) return SourcePage(emptyList(), false, listOf("$site está saturado ahora mismo."))
        return files(t, text) ?: SourcePage(emptyList(), false, listOf(unreadable(site)))
    }
}

internal object ZenodoApi {
    const val perPage = 10
    private const val site = "Zenodo"
    /** En el título y con todas las palabras: la búsqueda suelta mira dentro de los documentos y devuelve cualquier cosa. */
    fun searchUrl(t: FinderTerms, page: Int) = "https://zenodo.org/api/records?q=${("title:(" + t.text.split(' ').joinToString(" ") { "+$it" } + ")").encodeUrl()}&access_status=open&size=$perPage&page=$page" +
        (t.exts.singleOrNull()?.let { "&file_type=$it" } ?: "")

    fun files(t: FinderTerms, page: Int, text: String): SourcePage? {
        val hits = json(text).o()?.get("hits").o() ?: return null
        val files = hits["hits"].a().mapNotNull { it.o() }.flatMap { r ->
            val meta = r["metadata"].o() ?: return@flatMap emptyList<FoundFile>()
            val id = r.n("id").takeIf { it > 0 && meta.s("access_right").let { a -> a.isBlank() || a == "open" } } ?: return@flatMap emptyList<FoundFile>()
            val license = meta["license"].o()?.s("id").orEmpty().uppercase()
            r["files"].a().mapNotNull { it.o() }.filter { t.acceptsExt(it.s("key")) }.take(20).mapNotNull { f ->
                val url = https(f["links"].o()?.s("self").orEmpty()) ?: return@mapNotNull null
                found(f.s("key"), f.n("size"), "", meta.s("title"), meta.s("publication_date"), "Zenodo $id", "https://zenodo.org/records/$id", url, FinderSource.ZENODO, f.s("checksum"), license)
            }
        }
        return SourcePage(files, page.toLong() * perPage < minOf(hits.n("total"), 10_000L))
    }

    suspend fun search(t: FinderTerms, page: Int): SourcePage {
        val r = FinderHttp.get(site, searchUrl(t, page))
        return files(t, page, r.text ?: return SourcePage(emptyList(), false, listOf(r.problem!!))) ?: SourcePage(emptyList(), false, listOf(unreadable(site)))
    }
}

/** ¿Sigue existiendo el archivo? Pregunta solo por la ficha (HEAD): no se descarga ni se abre nada. */
data class LinkReport(val state: State, val size: Long = 0) {
    enum class State(val label: String, val tone: Tone) {
        OK("Disponible", Tone.GOOD), GONE("Ya no existe", Tone.BAD), PAGE("Lleva a una página, no al archivo", Tone.WARN), DENIED("Pide permiso o cuenta", Tone.WARN),
        BUSY("El sitio está saturado", Tone.WARN), UNKNOWN("El sitio no deja comprobarlo", Tone.WARN), OFFLINE("No responde", Tone.BAD)
    }
    val text: String get() = state.label + (if (state == State.OK && size > 0) " · ${GitHub.size(size)}" else "")
}

object LinkCheck {
    fun report(name: String, status: Int, headers: Map<String, String>): LinkReport {
        val page = headers["content-type"].orEmpty().startsWith("text/html", true) && !name.lowercase().let { it.endsWith(".html") || it.endsWith(".htm") }
        return when {
            status == 0 -> LinkReport(LinkReport.State.OFFLINE)
            status in 200..299 && page -> LinkReport(LinkReport.State.PAGE)
            status in 200..299 -> LinkReport(LinkReport.State.OK, headers["content-length"]?.trim()?.toLongOrNull() ?: 0)
            status == 404 || status == 410 -> LinkReport(LinkReport.State.GONE)
            status == 401 || status == 403 -> LinkReport(LinkReport.State.DENIED)
            status == 429 || status in 500..599 && status != 501 -> LinkReport(LinkReport.State.BUSY)
            else -> LinkReport(LinkReport.State.UNKNOWN)
        }
    }

    suspend fun check(f: FoundFile): LinkReport {
        if (!f.url.startsWith("https://")) return LinkReport(LinkReport.State.UNKNOWN)
        val r = withTimeoutOrNull(FinderHttp.timeoutMs) { httpAwait("HEAD", f.url) } ?: return LinkReport(LinkReport.State.OFFLINE)
        return report(f.name, r.status, r.headers)
    }
}

/** El mismo archivo en varios sitios sale una vez, con los demás anotados. */
object FinderDedupe {
    fun merge(files: List<FoundFile>): List<FoundFile> {
        val out = ArrayList<FoundFile>()
        val byUrl = HashSet<String>()
        val byKey = HashMap<String, Int>()
        for (f in files) {
            if (!byUrl.add(f.url)) continue
            val keys = keys(f)
            val at = keys.firstNotNullOfOrNull { byKey[it] }?.takeIf { same(out[it], f) }
            if (at == null) { keys.forEach { byKey.getOrPut(it) { out.size } }; out += f }
            else if (out[at].source != f.source && f.source.label !in out[at].alsoIn) out[at] = out[at].copy(alsoIn = out[at].alsoIn + f.source.label)
        }
        return out
    }

    private fun keys(f: FoundFile) = listOfNotNull(f.digest.lowercase().ifBlank { null }, if (f.size > 0) f.name.lowercase() + "|" + f.size else null)

    /** Misma huella; o, si no se pueden comparar, mismo nombre y mismo tamaño EXACTO en sitios distintos. Con huellas distintas nunca se juntan. */
    private fun same(a: FoundFile, b: FoundFile): Boolean {
        val comparable = a.digest.isNotBlank() && b.digest.isNotBlank() && a.digest.substringBefore(':') == b.digest.substringBefore(':')
        return if (comparable) a.digest.equals(b.digest, ignoreCase = true) else a.source != b.source && a.size > 0 && a.size == b.size && a.name.equals(b.name, ignoreCase = true)
    }
}

/** Pregunta a un sitio sin que un fallo suyo tumbe la búsqueda de los demás. */
internal suspend fun FinderSource.ask(t: FinderTerms, page: Int): SourcePage = try {
    when (this) {
        FinderSource.GITHUB -> error("GitHub tiene su propio camino (FinderFileSearch.github)")
        FinderSource.GITLAB -> GitLabApi.search(t, page)
        FinderSource.FDROID -> FDroidApi.search(t, page)
        FinderSource.ARCHIVE -> ArchiveApi.search(t, page)
        FinderSource.COMMONS -> CommonsApi.search(t, page)
        FinderSource.ZENODO -> ZenodoApi.search(t, page)
    }
} catch (e: CancellationException) { throw e } catch (e: Exception) { SourcePage(emptyList(), false, listOf(unreadable(label))) }
