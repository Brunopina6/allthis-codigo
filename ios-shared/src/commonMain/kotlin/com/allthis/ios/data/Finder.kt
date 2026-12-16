package com.allthis.ios.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull

/** File Finder: programas y archivos publicados en GitHub (API oficial, sin cuenta). */
object GitHub {
    const val API = "https://api.github.com"

    data class Repo(val fullName: String, val description: String, val stars: Long, val language: String, val updated: String, val url: String, val archived: Boolean)
    /** [digest]: huella que publica GitHub («sha256:…»), vacía si no la hay. */
    data class Asset(val name: String, val size: Long, val downloads: Long, val url: String, val digest: String = "") {
        /** Para qué sistema parece el archivo. */
        val kind: String get() = FileKinds.of(name)
    }
    data class Release(val tag: String, val name: String, val date: String, val prerelease: Boolean, val assets: List<Asset>, val url: String, val notes: String = "")

    /** Por relevancia de GitHub (antes por estrellas: «vlc» enseñaba proyectos famosos que solo lo mencionan) y sin la extensión escrita. */
    fun searchUrl(q: String, page: Int = 1) = "$API/search/repositories?q=${FinderTerms.parse(q).text.encodeUrl()}&per_page=20&page=$page"
    fun releasesUrl(fullName: String) = "$API/repos/$fullName/releases?per_page=10"

    private val json = Json { ignoreUnknownKeys = true }
    private fun JsonObject.s(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull.orEmpty()
    private fun JsonObject.l(k: String) = (this[k] as? JsonPrimitive)?.longOrNull ?: 0
    private fun JsonObject.b(k: String) = (this[k] as? JsonPrimitive)?.booleanOrNull ?: false

    /** Null si la respuesta no es la esperada (límite de uso, error). */
    fun repos(text: String): List<Repo>? = runCatching {
        val items = json.parseToJsonElement(text).jsonObject["items"] as? JsonArray ?: return null
        items.map { it.jsonObject }.map { o ->
            Repo(o.s("full_name"), o.s("description"), o.l("stargazers_count"), o.s("language"), o.s("pushed_at").take(10), o.s("html_url"), o.b("archived"))
        }
    }.getOrNull()

    fun releases(text: String): List<Release>? = runCatching {
        val arr = json.parseToJsonElement(text) as? JsonArray ?: return null
        arr.map { it.jsonObject }.filter { !it.b("draft") }.map { o ->
            val assets = (o["assets"] as? JsonArray).orEmpty().map { it.jsonObject }.map { a -> Asset(a.s("name"), a.l("size"), a.l("download_count"), a.s("browser_download_url"), a.s("digest")) }
            Release(o.s("tag_name"), o.s("name").ifBlank { o.s("tag_name") }, o.s("published_at").take(10), o.b("prerelease"), assets, o.s("html_url"), o.s("body"))
        }
    }.getOrNull()

    /** «usuario/repo» a partir de un enlace pegado de GitHub o escrito tal cual («usuario/repo»), como Android. */
    fun repoFromLink(text: String): String? {
        val t = text.trim()
        val m = Regex("""github\.com/([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)""").find(t)
            ?: Regex("""^([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)/?$""").find(t)
            ?: return null
        val owner = m.groupValues[1]
        val repo = m.groupValues[2].removeSuffix(".git")
        if (owner.isBlank() || repo.isBlank() || owner.all { it == '.' } || repo.all { it == '.' }) return null
        return "$owner/$repo"
    }

    fun size(bytes: Long): String = when {
        bytes >= 1_073_741_824 -> "${Calc.show(bytes / 1_073_741_824.0, 1)} GB"
        bytes >= 1_048_576 -> "${Calc.show(bytes / 1_048_576.0, 1)} MB"
        bytes >= 1024 -> "${bytes / 1024} KB"
        else -> "$bytes B"
    }
}

object FileKinds {
    /** Los que son programas: solo en ellos se deduce una versión del nombre. */
    val software = setOf("iPhone", "Android", "Windows", "Mac", "Linux", "Comprimido", "Firma", "Disco", "Otro")
    private val documents = setOf("pdf", "epub", "mobi", "djvu", "doc", "docx", "odt", "xls", "xlsx", "ods", "ppt", "pptx", "odp", "txt", "csv", "md", "rtf")
    private val audio = setOf("mp3", "flac", "ogg", "oga", "opus", "wav", "m4a", "mid", "midi")
    private val video = setOf("mp4", "mkv", "webm", "ogv", "avi", "mov", "srt")
    private val images = setOf("jpg", "jpeg", "png", "gif", "svg", "webp", "tif", "tiff", "bmp")
    val all = listOf("iPhone", "Android", "Windows", "Mac", "Linux", "Disco", "Documento", "Audio", "Vídeo", "Imagen", "Comprimido", "Firma", "Otro")

    fun of(name: String): String {
        val n = name.lowercase()
        val ext = n.substringAfterLast('.', "")
        // Antes que los sistemas: «pharmacy.pdf» contiene «mac» y no es un programa de Mac.
        when {
            n.contains("checksum") || n.contains("sha256sums") -> return "Firma"
            ext in documents -> return "Documento"
            ext in audio -> return "Audio"
            ext in video -> return "Vídeo"
            ext in images -> return "Imagen"
            ext == "iso" || ext == "img" -> return "Disco"
        }
        return when {
            n.endsWith(".ipa") -> "iPhone"
            n.endsWith(".apk") || n.endsWith(".aab") -> "Android"
            n.endsWith(".exe") || n.endsWith(".msi") || n.contains("win") && (n.endsWith(".zip") || n.endsWith(".7z")) -> "Windows"
            n.endsWith(".dmg") || n.endsWith(".pkg") || n.contains("mac") || n.contains("darwin") -> "Mac"
            n.endsWith(".appimage") || n.endsWith(".deb") || n.endsWith(".rpm") || n.contains("linux") -> "Linux"
            n.endsWith(".sha256") || n.endsWith(".sig") || n.endsWith(".asc") -> "Firma"
            n.endsWith(".zip") || n.endsWith(".tar.gz") || n.endsWith(".7z") -> "Comprimido"
            else -> "Otro"
        }
    }
}

// ───────────────────────────── IPTV ─────────────────────────────

@Serializable
data class Channel(
    val name: String, val url: String, val group: String = "", val logo: String = "", val favorite: Boolean = false,
    // Revisión de Herramientas (8-dic), como `IptvEntry` de Android: identificadores de la guía y lo que traían los duplicados.
    val tvgId: String = "", val tvgName: String = "",
    val altNames: List<String> = emptyList(), val altLogos: List<String> = emptyList(),
    /** Última comprobación ([IptvState]), cuándo y cuánto tardó (−1 = no se sabe). Vacío = sin comprobar. */
    val lastState: String = "", val lastAt: Long = 0, val latencyMs: Long = -1,
    /** Las últimas [IptvHistory.max] comprobaciones de este canal, la más reciente al final (como `IptvChannel.history`). */
    val history: List<ChannelCheck> = emptyList(),
) {
    /** Nunca la URL en claro en registros o textos (puede llevar usuario y contraseña). */
    override fun toString(): String = "Channel(name=$name, url=${IptvSecrets.mask(url)}, group=$group)"
}

/** Una comprobación de un canal: cuándo, el estado ([IptvState]) y lo que tardó (−1 = no se sabe). Sin la URL. */
@Serializable
data class ChannelCheck(val at: Long, val state: String, val latencyMs: Long = -1)

/** Historial local de comprobaciones por canal, como Android (`IptvChannel.HISTORY` = 10). */
object IptvHistory {
    const val max = 10

    /**
     * Apunta una comprobación nueva y deja las [max] últimas. Si el canal venía de antes de haber historial pero ya tenía
     * una comprobación ([Channel.lastState]), esa se conserva como la primera del historial.
     */
    fun record(c: Channel, check: ChannelCheck): Channel {
        val seed = c.history.ifEmpty { if (c.lastState.isNotBlank()) listOf(ChannelCheck(c.lastAt, c.lastState, c.latencyMs)) else emptyList() }
        return c.copy(lastState = check.state, lastAt = check.at, latencyMs = check.latencyMs, history = (seed + check).takeLast(max))
    }

    /** «8 dic 10:15 · Responde · 120 ms», la más reciente primero. */
    fun lines(c: Channel): List<String> = c.history.reversed().map { h ->
        formatMillis(h.at) + " · " + IptvState.label(h.state) + (h.latencyMs.takeIf { it >= 0 && h.state == IptvState.OK }?.let { " · $it ms" } ?: "")
    }
}

@Serializable
data class Playlist(
    val id: String, val name: String, val channels: List<Channel>, val addedAt: Long = 0,
    /** «Es un equipo de mi red»: permite comprobar enlaces a IP privadas y a este teléfono, como en Android. */
    val localNetwork: Boolean = false,
    /** Última pasada: cuándo y cuántos se comprobaron. */
    val checkedAt: Long = 0,
    /** 9-dic: guías de programación (url-tvg) de la cabecera, para exportarlas como Android (`epgUrls`). */
    val epg: List<String> = emptyList(),
    /** 9-dic: «Tengo permiso para comprobar esta lista», como Android (`permissionConfirmed`). Sin él no se hace ninguna petición. */
    val permission: Boolean = false,
) {
    override fun toString(): String = "Playlist(id=$id, name=$name, channels=${channels.size})"
}

object M3u {
    /**
     * [merged]: duplicados por URL fusionados (sus nombres y logotipos se guardan en el canal que se queda);
     * [epg]: guías (url-tvg) de la cabecera; [withSecrets]: canales con usuario, clave o token en el enlace.
     */
    data class Parsed(
        val channels: List<Channel>, val skipped: Int, val merged: Int = 0, val epg: List<String> = emptyList(), val withSecrets: Int = 0,
        /** 9-dic: el archivo acaba con un #EXTINF sin dirección (parece cortado), como `truncated` de Android. */
        val truncated: Boolean = false,
    )

    /**
     * Lee #EXTM3U / #EXTINF como Android (revisión de Herramientas, 8-dic): título tras la primera coma fuera de comillas,
     * atributos con comillas dobles, simples o sin comillas, tvg-id y tvg-name, nombres y categorías limpios, categorías
     * unificadas («Deportes» = «DEPORTES ») y duplicados por URL fusionados sin perder nombres ni logotipos.
     * También acepta listas de enlaces sueltos. Ignora líneas que no son enlaces.
     */
    fun parse(text: String): Parsed {
        val out = mutableListOf<Channel>()
        var skipped = 0
        var pending: Extinf.Parsed? = null
        var groupLine = ""
        val epg = mutableListOf<String>()
        text.lineSequence().map { it.trim().removePrefix("﻿") }.filter { it.isNotEmpty() }.forEach { line ->
            when {
                line.startsWith("#EXTM3U", ignoreCase = true) ->
                    Extinf.parse("x:-1 " + line.drop(7))?.attrs?.let { a ->
                        listOfNotNull(a["url-tvg"], a["x-tvg-url"]).flatMap { it.split(',') }.map { it.trim() }.filter { it.isNotEmpty() }.forEach { if (it !in epg) epg += it }
                    }
                line.startsWith("#EXTINF", ignoreCase = true) -> pending = Extinf.parse(line)
                line.startsWith("#EXTGRP:", ignoreCase = true) -> groupLine = line.substringAfter(':').trim()
                line.startsWith("#") -> {}
                isUrl(line) -> {
                    val p = pending
                    val attrs = p?.attrs.orEmpty()
                    val name = p?.title ?: IptvNorm.name(attrs["tvg-name"]) ?: IptvNorm.nameFromUrl(line)
                    out += Channel(name, line, IptvNorm.group(attrs["group-title"]) ?: IptvNorm.group(groupLine).orEmpty(), attrs["tvg-logo"].orEmpty(),
                        tvgId = attrs["tvg-id"].orEmpty(), tvgName = attrs["tvg-name"].orEmpty())
                    pending = null; groupLine = ""
                }
                else -> { skipped++; pending = null }
            }
        }
        val merged = IptvNorm.dedupe(IptvNorm.unifyGroups(out))
        return Parsed(merged.channels, skipped, merged.removed, epg, merged.channels.count { IptvSecrets.hasSecrets(it.url) }, truncated = pending != null)
    }

    fun isUrl(s: String) = Regex("""^(https?|rtmp|rtsp|udp|rtp)://\S+$""", RegexOption.IGNORE_CASE).matches(s)

    /**
     * M3U para compartir, como `M3uWriter` de Android: por defecto sin credenciales (también en el logotipo y la guía),
     * con #PLAYLIST, tvg-id y tvg-name, y las comillas de los atributos cambiadas para que no rompan la línea.
     * [includeCredentials] solo si la persona lo pide expresamente (se avisa en pantalla).
     */
    fun export(p: Playlist, includeCredentials: Boolean = false, epg: List<String> = emptyList()): String = buildString {
        fun u(url: String) = if (includeCredentials) url else Secrets.strip(url)
        fun clean(s: String) = s.replace('"', '\'').replace(Regex("""[\r\n]+"""), " ").trim()
        append("#EXTM3U")
        if (epg.isNotEmpty()) append(" url-tvg=\"").append(clean(epg.joinToString(",") { u(it) })).append('"')
        append('\n')
        if (p.name.isNotBlank()) append("#PLAYLIST:").append(clean(p.name)).append('\n')
        p.channels.forEach { c ->
            append("#EXTINF:-1")
            if (c.tvgId.isNotBlank()) append(" tvg-id=\"${clean(c.tvgId)}\"")
            if (c.tvgName.isNotBlank()) append(" tvg-name=\"${clean(c.tvgName)}\"")
            if (c.logo.isNotBlank()) append(" tvg-logo=\"${clean(u(c.logo))}\"")
            if (c.group.isNotBlank()) append(" group-title=\"${clean(c.group)}\"")
            append(",${clean(c.name)}\n${u(c.url).trim()}\n")
        }
    }
}

/** Credenciales dentro de los enlaces (Xtream y similares): se ocultan al mostrar y se quitan al exportar. */
object Secrets {
    /** Revisión de Herramientas (8-dic): misma detección que `UrlSecrets` de Android (más parámetros: key, api_key, mac…). */
    fun mask(url: String): String = IptvSecrets.mask(url)
    /** Como Android: quita `usuario:clave@` y los parámetros sensibles; las rutas Xtream quedan con «USUARIO/CLAVE». */
    fun strip(url: String): String = IptvSecrets.strip(url)
}

object StreamCheck {
    enum class State { OK, AUTH, MISSING, ERROR, NO_ANSWER }
    fun state(code: Int?): State = when {
        code == null -> State.NO_ANSWER
        code in 200..399 -> State.OK
        code == 401 || code == 403 -> State.AUTH
        code == 404 || code == 410 -> State.MISSING
        else -> State.ERROR
    }
    fun label(s: State) = when (s) {
        State.OK -> "Responde"; State.AUTH -> "Sin permiso (401/403)"; State.MISSING -> "No existe (404)"
        State.ERROR -> "Error del servidor"; State.NO_ANSWER -> "No responde"
    }
}
