package com.allthis.ios.data

// =====================================================================================================
// Revisión de Herramientas (8-dic): IPTV como core-iptv de Android (`UrlSecrets`, `IptvNormalize`, `ChannelQuery`,
// el #EXTINF de `M3uParser` y la política de destinos de `UrlPolicy` para literales). Probado en `HerramientasRevisionTest`.
// =====================================================================================================

/** Credenciales en enlaces IPTV, igual que `UrlSecrets` de Android. Se enmascara de más, nunca de menos. */
object IptvSecrets {
    const val MASK = "•••"
    const val DOT = '•'

    private val SENSITIVE_PARAMS = setOf(
        "username", "user", "usuario", "login", "email", "password", "pass", "passwd", "pwd", "clave", "contrasena",
        "token", "access_token", "auth", "auth_token", "authtoken", "key", "apikey", "api_key", "secret", "sig", "signature",
        "client_secret", "refresh_token", "id_token", "hash", "session", "sessionid", "sid", "mac", "serial", "sn", "deviceid", "device_id",
    )
    internal val PATH_PREFIXES = setOf("live", "movie", "movies", "series", "timeshift")
    internal val SHORT_FORM_LAST = Regex("""^\d+(\.[A-Za-z0-9]{2,4})?$""")
    private val URL_IN_TEXT = Regex("""(?i)\b(?:https?|hxxps?|rtmps?|rtsp|udp|rtp|mms)://[^\s"'<>]+""")
    private val LABELLED = Regex("""(?i)\b(?:user(?:name)?|usuario|login|pass(?:word|wd)?|contraseña|contrasena|clave|pwd|token|api[_-]?key)\s*[:=]\s*([^\s,;&"'<>]+)""")

    fun secretRanges(url: String, base: Int = 0): List<IntRange> {
        val sep = url.indexOf("://")
        if (sep <= 0) return emptyList()
        val out = mutableListOf<IntRange>()
        val authStart = sep + 3
        val authEnd = firstOf(url, authStart, '/', '?', '#')
        val at = url.lastIndexOf('@', authEnd - 1).takeIf { it >= authStart }
        if (at != null && at > authStart) out += (base + authStart)..(base + at - 1)
        val pathEnd = firstOf(url, authEnd, '?', '#')
        val segments = mutableListOf<Pair<Int, String>>()
        var i = authEnd
        while (i < pathEnd) {
            if (url[i] == '/') { i++; continue }
            val end = firstOf(url, i, '/', '?', '#').coerceAtMost(pathEnd)
            segments += i to url.substring(i, end)
            i = end
        }
        val cred: List<Pair<Int, String>> = when {
            segments.size >= 4 && segments[0].second.lowercase() in PATH_PREFIXES -> listOf(segments[1], segments[2])
            segments.size == 3 && SHORT_FORM_LAST.matches(segments[2].second) && segments[0].second.lowercase() !in PATH_PREFIXES -> listOf(segments[0], segments[1])
            else -> emptyList()
        }
        cred.forEach { (start, s) -> if (s.isNotEmpty()) out += (base + start)..(base + start + s.length - 1) }
        if (pathEnd < url.length && url[pathEnd] == '?') {
            val qEnd = url.indexOf('#', pathEnd).let { if (it < 0) url.length else it }
            var p = pathEnd + 1
            while (p < qEnd) {
                val amp = url.indexOf('&', p).let { if (it < 0 || it > qEnd) qEnd else it }
                val eq = url.indexOf('=', p)
                if (eq in p until amp) {
                    val key = url.substring(p, eq).lowercase()
                    if (key in SENSITIVE_PARAMS && amp > eq + 1) out += (base + eq + 1)..(base + amp - 1)
                }
                p = amp + 1
            }
        }
        return out
    }

    fun hasSecrets(url: String): Boolean = secretRanges(url).isNotEmpty()

    fun secretRangesInText(text: String): List<IntRange> {
        val out = mutableListOf<IntRange>()
        URL_IN_TEXT.findAll(text).forEach { m -> out += secretRanges(m.value, m.range.first) }
        LABELLED.findAll(text).forEach { m -> m.groups[1]?.range?.let { out += it } }
        return merge(out)
    }

    fun mask(url: String): String = replace(url, merge(secretRanges(url)))
    fun maskText(text: String): String = replace(text, secretRangesInText(text))

    /** Misma longitud que [text], con cada carácter secreto cambiado por «•» (para enseñar lo pegado sin ver claves). */
    fun visualMask(text: String): String {
        val ranges = secretRangesInText(text)
        if (ranges.isEmpty()) return text
        val chars = text.toCharArray()
        ranges.forEach { r -> for (k in r) if (k in chars.indices) chars[k] = DOT }
        return chars.concatToString()
    }

    /**
     * Quitar credenciales para exportar: sin `usuario:clave@`, sin parámetros sensibles y con las rutas Xtream cambiadas
     * por marcadores. El iPhone escribe [user]/[pass] en mayúsculas («USUARIO/CLAVE») para que se vea dónde hay que ponerlas.
     */
    fun strip(url: String, user: String = "USUARIO", pass: String = "CLAVE"): String {
        val sep = url.indexOf("://")
        if (sep <= 0) return url
        val authStart = sep + 3
        val authEnd = firstOf(url, authStart, '/', '?', '#')
        val at = url.lastIndexOf('@', authEnd - 1).takeIf { it >= authStart }
        val prefix = url.substring(0, authStart)
        val host = if (at != null) url.substring(at + 1, authEnd) else url.substring(authStart, authEnd)
        val pathEnd = firstOf(url, authEnd, '?', '#')
        var path = url.substring(authEnd, pathEnd)
        val ranges = secretRanges(url).filter { it.first >= authEnd && it.last < pathEnd }
        if (ranges.isNotEmpty()) {
            val sb = StringBuilder(path)
            val names = listOf(user, pass)
            ranges.sortedByDescending { it.first }.forEachIndexed { idx, r ->
                val name = names.getOrElse(ranges.size - 1 - idx) { "SECRETO" }
                sb.setRange(r.first - authEnd, r.last - authEnd + 1, name)
            }
            path = sb.toString()
        }
        val rest = url.substring(pathEnd)
        val query: String
        val fragment: String
        if (rest.startsWith("?")) {
            val h = rest.indexOf('#')
            val q = if (h < 0) rest.substring(1) else rest.substring(1, h)
            fragment = if (h < 0) "" else rest.substring(h)
            val kept = q.split('&').filter { it.isNotEmpty() && it.substringBefore('=').lowercase() !in SENSITIVE_PARAMS }
            query = if (kept.isEmpty()) "" else "?" + kept.joinToString("&")
        } else { query = ""; fragment = rest }
        return prefix + host + path + query + fragment
    }

    private fun firstOf(s: String, from: Int, vararg chars: Char): Int {
        for (k in from until s.length) if (s[k] in chars) return k
        return s.length
    }

    private fun merge(ranges: List<IntRange>): List<IntRange> {
        if (ranges.isEmpty()) return ranges
        val sorted = ranges.filter { !it.isEmpty() }.sortedBy { it.first }
        val out = mutableListOf<IntRange>()
        for (r in sorted) {
            val last = out.lastOrNull()
            if (last != null && r.first <= last.last + 1) out[out.size - 1] = last.first..maxOf(last.last, r.last) else out += r
        }
        return out
    }

    private fun replace(s: String, ranges: List<IntRange>): String {
        if (ranges.isEmpty()) return s
        val sb = StringBuilder()
        var pos = 0
        ranges.forEach { r ->
            if (r.first < pos || r.first > s.length) return@forEach
            sb.append(s, pos, r.first).append(MASK)
            pos = (r.last + 1).coerceAtMost(s.length)
        }
        sb.append(s, pos, s.length)
        return sb.toString()
    }
}

/** Limpieza de nombres y categorías, clave de URL para duplicados y fusión, como `IptvNormalize` de Android. */
object IptvNorm {
    const val NO_GROUP = "Sin categoría"
    private val SPACES = Regex("""\s+""")
    /** Caracteres de control y de formato invisibles (ZWSP, marcas de dirección…), salvo el tabulador. */
    private fun clean(s: String) = s.filter { c -> c == '\t' || !(c.isISOControl() || c.category == CharCategory.FORMAT) }
    private val EDGE = Regex("""^[\s|:;\-_=*•·.]+|[\s|:;\-_=*•·.]+$""")

    fun name(raw: String?): String? = raw?.let { clean(it).replace(SPACES, " ").trim().ifEmpty { null } }
    fun group(raw: String?): String? = raw?.let { EDGE.replace(clean(it).replace(SPACES, " "), "").trim().ifEmpty { null } }

    /** Sin tildes ni mayúsculas: «Deportes», «DEPORTES » y «| deportes |» son la misma categoría. */
    fun fold(s: String): String = buildString {
        s.lowercase().forEach { c ->
            append(when (c) {
                'á', 'à', 'ä', 'â', 'ã' -> 'a'; 'é', 'è', 'ë', 'ê' -> 'e'; 'í', 'ì', 'ï', 'î' -> 'i'
                'ó', 'ò', 'ö', 'ô', 'õ' -> 'o'; 'ú', 'ù', 'ü', 'û' -> 'u'; 'ñ' -> 'n'; 'ç' -> 'c'; else -> c
            })
        }
    }
    fun key(raw: String?): String = group(raw)?.let(::fold).orEmpty()

    /** Variantes de una misma categoría con la primera forma que aparece. */
    fun unifyGroups(list: List<Channel>): List<Channel> {
        val first = LinkedHashMap<String, String>()
        list.forEach { c -> group(c.group)?.let { g -> if (key(g) !in first) first[key(g)] = g } }
        return list.map { c -> val g = group(c.group)?.let { first[key(it)] }.orEmpty(); if (g == c.group) c else c.copy(group = g) }
    }

    /** URL para detectar duplicados: esquema y servidor en minúsculas, sin puerto por defecto, sin fragmento ni «/» o «?» sobrantes. */
    fun urlKey(url: String): String {
        val u = url.trim()
        val sep = u.indexOf("://")
        if (sep <= 0) return u
        val scheme = u.substring(0, sep).lowercase()
        val rest = u.substring(sep + 3).substringBefore('#')
        val authEnd = rest.indexOfFirst { it == '/' || it == '?' }.let { if (it < 0) rest.length else it }
        val authority = rest.substring(0, authEnd)
        val at = authority.lastIndexOf('@')
        val userInfo = if (at >= 0) authority.substring(0, at + 1) else ""
        var host = (if (at >= 0) authority.substring(at + 1) else authority).lowercase()
        if (scheme == "http" && host.endsWith(":80")) host = host.removeSuffix(":80")
        if (scheme == "https" && host.endsWith(":443")) host = host.removeSuffix(":443")
        var tail = rest.substring(authEnd)
        while (tail.endsWith("?") || tail.endsWith("&")) tail = tail.dropLast(1)
        if (tail == "/") tail = ""
        return "$scheme://$userInfo$host$tail"
    }

    data class Merged(val channels: List<Channel>, val removed: Int)

    /** Quitar duplicados por URL: se queda el primero y guarda los otros nombres y logotipos (nada se pierde). */
    fun dedupe(list: List<Channel>): Merged {
        val byKey = LinkedHashMap<String, Channel>()
        var removed = 0
        list.forEach { c ->
            val k = urlKey(c.url)
            val prev = byKey[k]
            if (prev == null) { byKey[k] = c; return@forEach }
            removed++
            val names = (prev.altNames + c.name + c.altNames).filter { it.isNotBlank() && it != prev.name }.distinct()
            val logo = prev.logo.ifBlank { c.logo }
            val logos = (prev.altLogos + c.logo + c.altLogos).filter { it.isNotBlank() && it != logo }.distinct()
            byKey[k] = prev.copy(altNames = names, altLogos = logos, logo = logo, group = prev.group.ifBlank { c.group },
                tvgId = prev.tvgId.ifBlank { c.tvgId }, tvgName = prev.tvgName.ifBlank { c.tvgName }, favorite = prev.favorite || c.favorite)
        }
        return Merged(byKey.values.toList(), removed)
    }

    /** Nombre para un enlace sin #EXTINF: «servidor · archivo», nunca credenciales. */
    fun nameFromUrl(url: String): String {
        val masked = IptvSecrets.mask(url)
        val rest = masked.substringAfter("://").substringBefore('?').substringBefore('#')
        val host = rest.substringBefore('/').substringAfterLast('@')
        val last = rest.substringAfter('/', "").trimEnd('/').substringAfterLast('/')
        return when {
            last.isNotEmpty() && IptvSecrets.MASK !in last -> "$host · $last"
            else -> host.ifEmpty { "Canal sin nombre" }
        }
    }
}

/** Una línea #EXTINF: duración, atributos (con comillas dobles, simples o sin comillas) y título (la primera coma fuera de comillas). */
object Extinf {
    data class Parsed(val duration: Double, val attrs: Map<String, String>, val title: String?)
    private val ATTR = Regex("""([A-Za-z0-9_:\-.]+)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s,"']+))""")

    fun parse(line: String): Parsed? {
        val colon = line.indexOf(':')
        if (colon < 0) return null
        val body = line.substring(colon + 1)
        var quote: Char? = null
        var titleComma = -1
        for ((i, c) in body.withIndex()) {
            if (quote != null) { if (c == quote) quote = null; continue }
            if (c == '"' || c == '\'') {
                if (body.substring(0, i).trimEnd().lastOrNull() == '=') quote = c
                continue
            }
            if (c == ',') { titleComma = i; break }
        }
        val head = if (titleComma >= 0) body.substring(0, titleComma) else body
        val title = if (titleComma >= 0) body.substring(titleComma + 1) else null
        val token = head.trimStart().takeWhile { !it.isWhitespace() && it != ',' }
        val attrs = LinkedHashMap<String, String>()
        ATTR.findAll(head.trimStart().substring(token.length)).forEach { m ->
            val k = m.groupValues[1].lowercase()
            val v = m.groups[2]?.value ?: m.groups[3]?.value ?: m.groups[4]?.value ?: ""
            if (k !in attrs) attrs[k] = v.trim()
        }
        return Parsed(token.toDoubleOrNull() ?: -1.0, attrs, IptvNorm.name(title))
    }
}

/** Estado guardado de la última comprobación de un canal (Android guarda las 10 últimas; aquí la última). */
object IptvState {
    const val OK = "OK"; const val AUTH = "AUTH"; const val MISSING = "MISSING"; const val ERROR = "ERROR"
    const val NO_ANSWER = "NO_ANSWER"; const val BLOCKED = "BLOCKED"; const val UNSUPPORTED = "UNSUPPORTED"
    /** 10-dic (plan 3.7): el nombre no existe o el DNS no contestó en 5 s; demasiadas redirecciones (más de [IptvCheck.MAX_REDIRECTS]). */
    const val DNS = "DNS"; const val TOO_MANY_REDIRECTS = "TOO_MANY_REDIRECTS"

    /** Orden de «Estado» (lo que responde primero), como `CheckStatus` de Android. */
    val ORDER = listOf(OK, AUTH, MISSING, ERROR, TOO_MANY_REDIRECTS, NO_ANSWER, DNS, BLOCKED, UNSUPPORTED)

    fun label(s: String) = when (s) {
        OK -> "Responde"; AUTH -> "Sin permiso (401/403)"; MISSING -> "No existe (404)"; ERROR -> "Error del servidor"
        NO_ANSWER -> "No responde"; BLOCKED -> "Bloqueado: red local"; UNSUPPORTED -> "No se puede comprobar"
        DNS -> "El nombre no existe (DNS)"; TOO_MANY_REDIRECTS -> "Demasiadas redirecciones"; else -> "Sin comprobar"
    }

    fun of(code: Int?): String = when (StreamCheck.state(code)) {
        StreamCheck.State.OK -> OK; StreamCheck.State.AUTH -> AUTH; StreamCheck.State.MISSING -> MISSING
        StreamCheck.State.ERROR -> ERROR; StreamCheck.State.NO_ANSWER -> NO_ANSWER
    }

    /**
     * Antes de conectar (como `UrlPolicy` de Android, para lo que se puede saber sin DNS): solo http y https, y nada de
     * este teléfono ni de la red local salvo que la lista esté marcada como «equipo de mi red». Las direcciones
     * reservadas (0.0.0.0, multidifusión, difusión) nunca. null = se puede comprobar.
     */
    fun precheck(url: String, localNetwork: Boolean): String? {
        val u = url.trim()
        val scheme = u.substringBefore("://", "").lowercase()
        if (scheme != "http" && scheme != "https") return UNSUPPORTED
        val authority = u.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#').substringAfterLast('@')
        val host = (if (authority.startsWith("[")) authority.substringBefore(']') + "]" else authority.substringBefore(':')).lowercase()
        if (host.isBlank()) return UNSUPPORTED
        if (host == "localhost" || host.endsWith(".localhost") || host.endsWith(".local")) return if (localNetwork) null else BLOCKED
        // Revisión (10-dic): una IP escrita en la URL (o en una redirección) se juzga con las mismas reglas que las del DNS
        // ([IptvGuard.classify]: 198.18/15, redes de documentación, IPv4 dentro de IPv6 y NAT64).
        return when (IptvGuard.classify(host)) {
            AddrClass.UNSPECIFIED, AddrClass.MULTICAST, AddrClass.RESERVED -> BLOCKED
            AddrClass.PRIVATE, AddrClass.ULA_V6, AddrClass.LOOPBACK, AddrClass.LINK_LOCAL, AddrClass.CGNAT -> if (localNetwork) null else BLOCKED
            else -> null
        }
    }
}

/** Orden, filtros y buscador como `ChannelQuery` de Android: sin tildes ni mayúsculas, y la URL no se busca (puede llevar claves). */
object IptvQuery {
    val SORTS = listOf("Nombre", "Categoría", "Importación", "Estado", "Latencia")
    fun groupLabel(c: Channel) = IptvNorm.group(c.group) ?: IptvNorm.NO_GROUP

    fun apply(list: List<Channel>, text: String = "", group: String? = null, status: String? = null, onlyFavorites: Boolean = false, onlyUnchecked: Boolean = false, sort: String = "Importación"): List<Channel> {
        val q = IptvNorm.fold(text.trim())
        val gk = group?.let { IptvNorm.key(it) }
        val idx = list.withIndex().associate { it.value to it.index }
        val f = list.filter { c ->
            (!onlyFavorites || c.favorite) && (!onlyUnchecked || c.lastState.isBlank()) && (status == null || c.lastState == status) &&
                (gk == null || IptvNorm.key(groupLabel(c)) == gk) &&
                (q.isEmpty() || (listOf(c.name, c.group, c.tvgName, c.tvgId) + c.altNames).any { it.isNotBlank() && IptvNorm.fold(it).contains(q) })
        }
        val byName = compareBy<Channel> { IptvNorm.fold(it.name) }
        val cmp: Comparator<Channel> = when (sort) {
            "Nombre" -> byName
            "Categoría" -> compareBy<Channel> { if (IptvNorm.group(it.group) == null) 1 else 0 }.thenBy { IptvNorm.fold(groupLabel(it)) }.then(byName)
            "Estado" -> compareBy<Channel> { c -> IptvState.ORDER.indexOf(c.lastState).takeIf { it >= 0 } ?: Int.MAX_VALUE }.then(byName)
            "Latencia" -> compareBy<Channel> { c -> c.latencyMs.takeIf { c.lastState == IptvState.OK && it >= 0 } ?: Long.MAX_VALUE }.then(byName)
            // «Importación»: el orden de la lista tal como llegó.
            else -> compareBy { idx[it] ?: 0 }
        }
        return f.sortedWith(cmp)
    }

    /** Categorías con su número de canales, en el orden de la lista. */
    fun groups(list: List<Channel>): List<Pair<String, Int>> {
        val counts = LinkedHashMap<String, Pair<String, Int>>()
        list.forEach { c ->
            val k = IptvNorm.key(groupLabel(c))
            val prev = counts[k]
            counts[k] = (prev?.first ?: groupLabel(c)) to ((prev?.second ?: 0) + 1)
        }
        return counts.values.toList()
    }

    fun summary(list: List<Channel>): Map<String, Int> = list.mapNotNull { it.lastState.ifBlank { null } }.groupingBy { it }.eachCount()
}
