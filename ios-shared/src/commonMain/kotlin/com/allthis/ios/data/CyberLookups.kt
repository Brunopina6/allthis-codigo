package com.allthis.ios.data

import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

// =====================================================================================================
// CyberLab · Consultas por Internet (plan completo, 10-dic). Solo servicios gratuitos, sin cuenta ni clave, y solo al pulsar:
//  - DNS completo por DNS-over-HTTPS (Cloudflare o Google): se envían el nombre y el tipo de registro.
//  - WHOIS moderno (RDAP) con rdap.org: se envía el dominio, la IP pública o el número de AS.
//  - Cabeceras de seguridad de una web: una petición HEAD (o GET si no admite HEAD) a esa web, como hace el navegador.
//  - CVE de un producto (API 2.0 del NVD): se envían las palabras buscadas; 5 consultas cada 30 s como mucho (límite sin clave).
//  - IP pública e IPv6 (ipify): ese servicio ve tu IP, como cualquier web.
// Nunca se envían datos personales; las IP privadas no se consultan fuera.
// =====================================================================================================

/** Agente genérico (sin modelo de teléfono ni versión de iOS). */
internal val lookupAgent = mapOf("User-Agent" to "AllThis-iOS")

/** Petición con cabeceras de respuesta, esperando en una corrutina (la respuesta llega en el hilo principal). */
suspend fun httpAwait(method: String, url: String, headers: Map<String, String> = lookupAgent): HttpReply =
    suspendCancellableCoroutine { c -> Http.requestFull(method, url, headers, null) { r -> if (c.isActive) c.resumeWith(Result.success(r)) } }

private fun JsonElement?.str(): String? = (this as? JsonPrimitive)?.contentOrNull
private fun JsonElement?.obj(): JsonObject? = this as? JsonObject
private fun JsonElement?.arr(): JsonArray? = this as? JsonArray
private fun parseJson(body: ByteArray?): JsonElement? = body?.let { runCatching { Json.parseToJsonElement(it.decodeToString()) }.getOrNull() }

/** «2026-03-14T10:00:00Z» → «14 mar 2026». */
internal fun isoDay(iso: String?): String? = iso?.take(10)?.let { d -> runCatching { LocalDate.parse(d) }.getOrNull()?.let { Format.date(d) } }

// ───────────────────────────── Nombres DNS ─────────────────────────────

object DnsName {
    private val label = Regex("^[a-z0-9_](?:[a-z0-9_-]{0,61}[a-z0-9_])?$")

    /** Nombre en ASCII (punycode) a partir de lo que se escribe («https://Ñandú.es/ruta» → «xn--and-6ma2c.es»); null si no vale. */
    fun normalize(text: String): String? {
        var t = text.trim()
        if (t.isEmpty() || t.length > 300 || t.any { it.isWhitespace() }) return null
        t = t.substringAfter("://", t).substringBefore('/').substringBefore('?').substringBefore('#').substringAfterLast('@')
        if (t.startsWith("[") || t.count { it == ':' } >= 2) return null
        t = t.substringBefore(':').trimEnd('.').lowercase()
        if (IpLiteral.parseV4(t) != null) return null
        val ascii = Idn.toAscii(t) ?: return null
        if (ascii.isEmpty() || ascii.length > 253 || '.' !in ascii) return null
        if (ascii.split('.').any { !label.matches(it) }) return null
        if (ascii.all { it.isDigit() || it == '.' }) return null
        return ascii
    }
}

// ───────────────────────────── DNS-over-HTTPS ─────────────────────────────

data class DnsRecord(val name: String, val type: String, val ttl: Int, val data: String)

data class DnsAnswer(val status: Int, val records: List<DnsRecord>, val validated: Boolean) {
    val statusText: String get() = Doh.statusText(status)
}

object Doh {
    enum class Provider(val label: String, internal val base: String, val host: String) {
        CLOUDFLARE("Cloudflare (1.1.1.1)", "https://cloudflare-dns.com/dns-query", "cloudflare-dns.com"),
        GOOGLE("Google (8.8.8.8)", "https://dns.google/resolve", "dns.google"),
    }

    val types = listOf("A", "AAAA", "MX", "TXT", "NS", "CNAME", "SOA", "CAA")

    internal val headers = lookupAgent + ("accept" to "application/dns-json")

    private val typeNames = mapOf(1 to "A", 2 to "NS", 5 to "CNAME", 6 to "SOA", 12 to "PTR", 15 to "MX", 16 to "TXT", 28 to "AAAA", 33 to "SRV", 46 to "RRSIG", 257 to "CAA")

    fun typeName(code: Int): String = typeNames[code] ?: "TIPO$code"

    fun url(p: Provider, name: String, type: String): String = "${p.base}?name=${Decoders.urlEncode(name)}&type=$type"

    fun statusText(s: Int): String = when (s) {
        0 -> "Sin errores"
        1 -> "Consulta mal formada (FORMERR)"
        2 -> "Fallo del servidor DNS (SERVFAIL); a veces es DNSSEC mal configurado"
        3 -> "Ese nombre no existe (NXDOMAIN)"
        5 -> "Consulta rechazada (REFUSED)"
        else -> "Código DNS $s"
    }

    /** Une los trozos entre comillas de un TXT: «"v=spf1 " "-all"» → «v=spf1 -all». */
    fun unquote(data: String): String {
        val parts = Regex("\"((?:[^\"\\\\]|\\\\.)*)\"").findAll(data).map { it.groupValues[1].replace("\\\"", "\"") }.toList()
        return if (parts.isEmpty()) data else parts.joinToString("")
    }

    /** CAA en forma genérica («\# 22 00 05 69 73 73 …», RFC 3597) → «0 issue "letsencrypt.org"». */
    fun caa(data: String): String {
        val t = data.trim()
        if (!t.startsWith("\\#")) return t
        val bytes = Decoders.hexDecode(t.removePrefix("\\#").trim().substringAfter(' ', "")) ?: return t
        if (bytes.size < 2) return t
        val tagLen = bytes[1].toInt() and 255
        if (2 + tagLen > bytes.size) return t
        val tag = bytes.copyOfRange(2, 2 + tagLen).decodeToString()
        val value = bytes.copyOfRange(2 + tagLen, bytes.size).decodeToString()
        return "${bytes[0].toInt() and 255} $tag \"$value\""
    }

    /** Texto legible de cada tipo: MX con su prioridad, SOA por partes, TXT sin comillas. */
    fun pretty(r: DnsRecord): String = when (r.type) {
        "MX" -> r.data.trim().split(' ').let { if (it.size == 2) "Prioridad ${it[0]} · ${it[1].trimEnd('.')}" else r.data }
        "TXT" -> unquote(r.data)
        "CAA" -> caa(r.data)
        "SOA" -> r.data.trim().split(' ').let { p ->
            if (p.size >= 7) "Servidor principal ${p[0].trimEnd('.')} · contacto ${p[1].trimEnd('.')} · serie ${p[2]}" else r.data
        }
        "NS", "CNAME", "PTR" -> r.data.trimEnd('.')
        else -> r.data
    }

    /** Respuesta JSON (mismo formato en Cloudflare y Google). Null si no es una respuesta DNS. */
    fun parse(body: ByteArray?): DnsAnswer? {
        val o = parseJson(body).obj() ?: return null
        val status = (o["Status"] as? JsonPrimitive)?.intOrNull ?: return null
        val ad = (o["AD"] as? JsonPrimitive)?.booleanOrNull == true
        val recs = o["Answer"].arr().orEmpty().mapNotNull { e ->
            val r = e.obj() ?: return@mapNotNull null
            val type = (r["type"] as? JsonPrimitive)?.intOrNull ?: return@mapNotNull null
            if (type == 46) return@mapNotNull null
            DnsRecord(r["name"].str().orEmpty().trimEnd('.'), typeName(type), (r["TTL"] as? JsonPrimitive)?.intOrNull ?: 0, r["data"].str().orEmpty())
        }
        return DnsAnswer(status, recs, ad)
    }

    suspend fun query(p: Provider, name: String, type: String): Pair<DnsAnswer?, String?> {
        if (NetPath.current() == NetLink.OFFLINE) return null to "Sin conexión."
        val r = httpAwait("GET", url(p, name, type), headers)
        if (r.status == 0) return null to "Sin conexión o ${p.host} no responde."
        if (r.status != 200) return null to "${p.host} respondió con el código ${r.status}."
        return (parse(r.body) ?: return null to "Respuesta no válida de ${p.host}.") to null
    }
}

/** Correo del dominio: SPF y DMARC (registros TXT del dominio y de «_dmarc.»). */
object MailAuth {
    fun assess(domain: String, txt: List<String>, dmarcTxt: List<String>): List<Finding> {
        val out = ArrayList<Finding>()
        val spf = txt.filter { it.trim().lowercase().startsWith("v=spf1") }
        when {
            spf.isEmpty() -> out += Finding("Sin SPF", "$domain no dice qué servidores pueden mandar correo en su nombre.", Severity.MEDIUM, true, "Si el dominio no manda correo, publica «v=spf1 -all».")
            spf.size > 1 -> out += Finding("Varios SPF", "Hay ${spf.size} registros SPF y solo puede haber uno: los servidores lo tratan como error.", Severity.MEDIUM, true, "Junta las reglas en un solo registro.")
            else -> {
                val s = spf.first().lowercase()
                when {
                    "+all" in s -> out += Finding("SPF «+all»", "Cualquier servidor de Internet puede mandar correo como $domain.", Severity.HIGH, true, "Termina el SPF en «-all» o «~all».")
                    "?all" in s -> out += Finding("SPF neutro («?all»)", "No protege: los correos falsos no se marcan.", Severity.MEDIUM, true, "Termina el SPF en «-all» o «~all».")
                    "-all" in s || "~all" in s -> out += Finding("SPF correcto", spf.first(), Severity.INFO, true)
                    else -> out += Finding("SPF sin regla final", "No termina en «-all» ni «~all».", Severity.LOW, true)
                }
            }
        }
        val dmarc = dmarcTxt.firstOrNull { it.trim().lowercase().startsWith("v=dmarc1") }
        if (dmarc == null) out += Finding("Sin DMARC", "No hay registro en _dmarc.$domain: no se indica qué hacer con el correo falso.", Severity.MEDIUM, true, "Publica al menos «v=DMARC1; p=none; rua=…» y súbelo a «quarantine» o «reject».")
        else {
            val p = Regex("(?i)\\bp\\s*=\\s*([a-z]+)").find(dmarc)?.groupValues?.get(1)?.lowercase()
            when (p) {
                "reject", "quarantine" -> out += Finding("DMARC «$p»", dmarc, Severity.INFO, true)
                "none" -> out += Finding("DMARC solo observa («p=none»)", "El correo falso no se bloquea, solo se informa.", Severity.LOW, true, "Cuando revises los informes, sube a «quarantine» o «reject».")
                else -> out += Finding("DMARC sin política clara", dmarc, Severity.LOW, true)
            }
        }
        return out
    }
}

// ───────────────────────────── RDAP (WHOIS moderno) ─────────────────────────────

data class RdapInfo(
    val kind: String, val name: String, val status: List<String> = emptyList(), val registrar: String? = null,
    val created: String? = null, val expires: String? = null, val updated: String? = null,
    val nameservers: List<String> = emptyList(), val country: String? = null, val range: String? = null,
    val holder: String? = null, val dnssec: Boolean? = null,
)

object Rdap {
    internal const val BASE = "https://rdap.org/"

    sealed interface Query {
        data class Ok(val url: String, val label: String) : Query
        data class Rejected(val reason: String) : Query
    }

    /** Dominio, IP pública o número de AS («AS15169»). Las IP privadas no se consultan (no tienen registro público). */
    fun query(text: String): Query {
        val t = text.trim()
        if (t.isEmpty()) return Query.Rejected("Escribe un dominio (ejemplo.com), una IP pública o un AS (AS15169).")
        Regex("(?i)^as(\\d{1,10})$").find(t)?.let { return Query.Ok(BASE + "autnum/" + it.groupValues[1], "AS${it.groupValues[1]}") }
        val lit = t.removePrefix("[").removeSuffix("]")
        if (IpLiteral.parseV4(lit) != null || IpLiteral.parseV6(lit) != null) {
            val cls = NetPolicy.classify(lit)
            if (cls != AddrClass.PUBLIC) return Query.Rejected("${cls.label}: no tiene registro público. RDAP solo sirve para IP de Internet.")
            return Query.Ok(BASE + "ip/" + lit, lit)
        }
        val host = DnsName.normalize(t) ?: return Query.Rejected("No es un dominio, una IP ni un AS válidos.")
        // Se pregunta por el dominio registrado (de «www.banco.es» → «banco.es»).
        val reg = UrlInspector.inspect("https://$host/").registeredDomain ?: host
        return Query.Ok(BASE + "domain/" + reg, reg)
    }

    private fun vcardName(entity: JsonObject): String? {
        val card = entity["vcardArray"].arr()?.getOrNull(1).arr() ?: return null
        for (prop in card) {
            val p = prop.arr() ?: continue
            if (p.getOrNull(0).str() == "fn") return p.getOrNull(3).str()?.takeIf { it.isNotBlank() }
        }
        return null
    }

    private fun entityWith(o: JsonObject, role: String): JsonObject? {
        fun search(list: JsonArray?): JsonObject? {
            for (e in list.orEmpty()) {
                val eo = e.obj() ?: continue
                if (eo["roles"].arr().orEmpty().any { it.str() == role }) return eo
                search(eo["entities"].arr())?.let { return it }
            }
            return null
        }
        return search(o["entities"].arr())
    }

    fun parse(body: ByteArray?): RdapInfo? {
        val o = parseJson(body).obj() ?: return null
        val cls = o["objectClassName"].str() ?: return null
        val events = o["events"].arr().orEmpty().mapNotNull { it.obj() }.associate { it["eventAction"].str().orEmpty() to it["eventDate"].str() }
        val status = o["status"].arr().orEmpty().mapNotNull { it.str() }
        return when (cls) {
            "domain" -> RdapInfo(
                "Dominio", (o["unicodeName"].str() ?: o["ldhName"].str() ?: "").lowercase(), status,
                entityWith(o, "registrar")?.let { vcardName(it) }, events["registration"], events["expiration"], events["last changed"],
                o["nameservers"].arr().orEmpty().mapNotNull { it.obj()?.get("ldhName").str()?.lowercase() },
                dnssec = o["secureDNS"].obj()?.get("delegationSigned")?.let { (it as? JsonPrimitive)?.booleanOrNull },
            )
            "ip network" -> RdapInfo(
                "Red IP", o["name"].str() ?: o["handle"].str().orEmpty(), status,
                created = events["registration"], updated = events["last changed"], country = o["country"].str(),
                range = listOfNotNull(o["startAddress"].str(), o["endAddress"].str()).joinToString(" – ").ifEmpty { null },
                holder = (entityWith(o, "registrant") ?: entityWith(o, "administrative"))?.let { vcardName(it) },
            )
            "autnum" -> RdapInfo(
                "Sistema autónomo", listOfNotNull(o["handle"].str(), o["name"].str()).joinToString(" · "), status,
                created = events["registration"], updated = events["last changed"], country = o["country"].str(),
                holder = entityWith(o, "registrant")?.let { vcardName(it) },
            )
            else -> null
        }
    }

    /** Avisos: caduca pronto, sin bloqueo de transferencia, en periodo de borrado o sin DNSSEC. [today] = «AAAA-MM-DD». */
    fun findings(r: RdapInfo, today: String): List<Finding> {
        val out = ArrayList<Finding>()
        if (r.kind != "Dominio") return listOf(Finding("${r.kind}: ${r.name}", listOfNotNull(r.holder, r.range, r.country).joinToString(" · "), Severity.INFO, true))
        val days = r.expires?.take(10)?.let { e -> runCatching { LocalDate.parse(today).daysUntil(LocalDate.parse(e)) }.getOrNull() }
        when {
            days == null -> Unit
            days < 0 -> out += Finding("Dominio caducado", "Caducó el ${isoDay(r.expires)}.", Severity.HIGH, true, "Si es tuyo, renuévalo ya: otro podría registrarlo.")
            days <= 30 -> out += Finding("Caduca en $days días", "Fecha de caducidad: ${isoDay(r.expires)}.", Severity.MEDIUM, true, "Renuévalo o activa la renovación automática.")
            else -> out += Finding("Caduca el ${isoDay(r.expires)}", "Quedan $days días.", Severity.INFO, true)
        }
        val st = r.status.map { it.lowercase() }
        if (st.any { "redemption" in it || "pending delete" in it }) out += Finding("En periodo de borrado", "Estado: ${r.status.joinToString()}.", Severity.HIGH, true)
        if (st.none { "transfer prohibited" in it }) out += Finding("Sin bloqueo de transferencia", "No tiene «transfer prohibited»: es más fácil llevárselo a otro registrador.", Severity.LOW, true, "Pide a tu registrador que active el bloqueo.")
        if (r.dnssec == false) out += Finding("Sin DNSSEC", "Las respuestas DNS del dominio no van firmadas.", Severity.LOW, true)
        return out
    }

    fun failure(code: Int): String = when (code) {
        0 -> "Sin conexión o rdap.org no responde."
        404 -> "Sin datos RDAP: no existe o su registro no ofrece RDAP (por ejemplo, los .es de Red.es no lo tienen)."
        429 -> "Demasiadas consultas seguidas: espera un poco."
        else -> "rdap.org respondió con el código $code."
    }
}

// ───────────────────────────── Cabeceras de seguridad HTTP ─────────────────────────────

enum class HeaderState(val label: String) { OK("Bien"), WEAK("Mejorable"), MISSING("Falta"), INFO("Información") }

data class HeaderCheck(val name: String, val state: HeaderState, val value: String?, val detail: String, val points: Int)

data class HeaderReport(val url: String, val status: Int, val checks: List<HeaderCheck>, val score: Int) {
    val grade: String get() = when { score >= 90 -> "A"; score >= 75 -> "B"; score >= 60 -> "C"; score >= 40 -> "D"; score >= 20 -> "E"; else -> "F" }
}

object SecHeaders {
    /** URL https a revisar («ejemplo.com» → «https://ejemplo.com/»). Solo https, sin usuario ni contraseña. */
    fun target(text: String): String? {
        val t = text.trim()
        if (t.startsWith("http://", ignoreCase = true)) return null
        val hp = HostInput.parse(t) ?: return null
        val path = t.substringAfter("://", t).let { r -> r.indexOf('/').takeIf { it >= 0 }?.let { r.substring(it).substringBefore('#') } } ?: "/"
        if (path.any { it.isWhitespace() }) return null
        val h = if (':' in hp.host) "[${hp.host}]" else hp.host
        return "https://$h${hp.port?.let { ":$it" } ?: ""}$path"
    }

    private fun hsts(v: String?): HeaderCheck {
        if (v == null) return HeaderCheck("HSTS (Strict-Transport-Security)", HeaderState.MISSING, null, "El navegador podría entrar por http y un intermediario quitar el cifrado.", 0)
        val age = Regex("(?i)max-age\\s*=\\s*\"?(\\d+)").find(v)?.groupValues?.get(1)?.toLongOrNull()
            ?: return HeaderCheck("HSTS (Strict-Transport-Security)", HeaderState.MISSING, v, "No vale: le falta «max-age» y el navegador la ignora (RFC 6797).", 0)
        val sub = "includesubdomains" in v.lowercase()
        // RFC 6797, 6.1.1: «max-age=0» le dice al navegador que BORRE la política HSTS. No es un HSTS corto: es quitarlo.
        if (age == 0L) return HeaderCheck("HSTS (Strict-Transport-Security)", HeaderState.MISSING, v, "Desactivado: «max-age=0» ordena al navegador olvidar el HSTS de esta web.", 0)
        return if (age >= 15_552_000) HeaderCheck("HSTS (Strict-Transport-Security)", HeaderState.OK, v, "Obliga a usar https durante ${age / 86_400} días" + if (sub) ", también en los subdominios." else ".", 25)
        else HeaderCheck("HSTS (Strict-Transport-Security)", HeaderState.WEAK, v, "Dura poco (${age / 86_400} días); lo recomendable son al menos 180.", 12)
    }

    private fun csp(v: String?): HeaderCheck {
        if (v == null) return HeaderCheck("CSP (Content-Security-Policy)", HeaderState.MISSING, null, "No limita de dónde se cargan scripts: un fallo XSS es más grave.", 0)
        val l = v.lowercase()
        val weak = listOfNotNull("'unsafe-inline'".takeIf { it in l }, "'unsafe-eval'".takeIf { it in l }, "comodín *".takeIf { Regex("(script|default)-src[^;]*\\s\\*(\\s|;|$)").containsMatchIn(l) })
        return if (weak.isEmpty()) HeaderCheck("CSP (Content-Security-Policy)", HeaderState.OK, v, "Limita de dónde se cargan los recursos.", 25)
        else HeaderCheck("CSP (Content-Security-Policy)", HeaderState.WEAK, v, "Existe, pero permite ${weak.joinToString(", ")}.", 12)
    }

    fun analyze(url: String, status: Int, headers: Map<String, String>): HeaderReport {
        val h = headers.mapKeys { it.key.lowercase() }
        val checks = ArrayList<HeaderCheck>()
        checks += hsts(h["strict-transport-security"])
        checks += csp(h["content-security-policy"])
        val fa = h["content-security-policy"]?.lowercase()?.contains("frame-ancestors") == true
        val xfo = h["x-frame-options"]
        checks += when {
            xfo != null && xfo.trim().uppercase().let { it == "DENY" || it == "SAMEORIGIN" } -> HeaderCheck("Anti-clickjacking (X-Frame-Options)", HeaderState.OK, xfo, "Otra web no puede meterla en un marco.", 15)
            fa -> HeaderCheck("Anti-clickjacking (frame-ancestors)", HeaderState.OK, "CSP frame-ancestors", "Otra web no puede meterla en un marco (por la CSP).", 15)
            xfo != null -> HeaderCheck("Anti-clickjacking (X-Frame-Options)", HeaderState.WEAK, xfo, "Valor no estándar: usa DENY o SAMEORIGIN.", 5)
            else -> HeaderCheck("Anti-clickjacking (X-Frame-Options)", HeaderState.MISSING, null, "Otra web podría meterla en un marco invisible para engañar al usuario.", 0)
        }
        val nos = h["x-content-type-options"]
        checks += if (nos?.trim()?.lowercase() == "nosniff") HeaderCheck("X-Content-Type-Options", HeaderState.OK, nos, "El navegador no adivina el tipo de los archivos.", 15)
        else HeaderCheck("X-Content-Type-Options", HeaderState.MISSING, nos, "Falta «nosniff».", 0)
        val rp = h["referrer-policy"]
        checks += when {
            rp == null -> HeaderCheck("Referrer-Policy", HeaderState.MISSING, null, "Al salir a otra web puede enviarle la dirección completa de la página.", 0)
            rp.lowercase().contains("unsafe-url") -> HeaderCheck("Referrer-Policy", HeaderState.WEAK, rp, "«unsafe-url» envía siempre la dirección completa.", 3)
            else -> HeaderCheck("Referrer-Policy", HeaderState.OK, rp, "Controla qué dirección se envía a otras webs.", 10)
        }
        val pp = h["permissions-policy"]
        checks += if (pp != null) HeaderCheck("Permissions-Policy", HeaderState.OK, pp, "Limita cámara, micrófono, ubicación… en la página.", 10)
        else HeaderCheck("Permissions-Policy", HeaderState.MISSING, null, "No limita qué funciones del navegador puede pedir la página.", 0)
        // Información que delata el software.
        listOf("server", "x-powered-by", "x-aspnet-version", "x-aspnetmvc-version").forEach { k ->
            val v = h[k] ?: return@forEach
            if (k != "server" || v.any { it.isDigit() }) checks += HeaderCheck(k.split('-').joinToString("-") { it.replaceFirstChar { c -> c.uppercase() } }, HeaderState.INFO, v,
                "Dice qué software y versión usa: ayuda a quien busque fallos conocidos.", 0)
        }
        val score = checks.sumOf { it.points }.coerceIn(0, 100)
        return HeaderReport(url, status, checks, score)
    }

    fun findings(r: HeaderReport): List<Finding> = r.checks.map { c ->
        val sev = when (c.state) { HeaderState.OK -> Severity.INFO; HeaderState.WEAK -> Severity.LOW; HeaderState.MISSING -> if (c.name.startsWith("HSTS") || c.name.startsWith("CSP")) Severity.MEDIUM else Severity.LOW; HeaderState.INFO -> Severity.LOW }
        Finding("${c.state.label} · ${c.name}", c.detail + (c.value?.let { " Valor: «${it.take(160)}»" } ?: ""), sev, true)
    }

    /** HEAD y, si la web no lo admite (405/501), GET. iOS sigue las redirecciones: se analizan las cabeceras de la página final. */
    suspend fun check(url: String): Pair<HeaderReport?, String?> {
        if (NetPath.current() == NetLink.OFFLINE) return null to "Sin conexión."
        var r = httpAwait("HEAD", url)
        if (r.status == 405 || r.status == 501) r = httpAwait("GET", url)
        if (r.status == 0) return null to "No se pudo conectar por https (sin conexión, certificado no válido o la web no responde)."
        return analyze(url, r.status, r.headers) to null
    }
}

// ───────────────────────────── CVE (API 2.0 del NVD) ─────────────────────────────

data class CveItem(val id: String, val published: String?, val score: Double?, val severity: String?, val summary: String, val kev: Boolean)

/** Ventana deslizante: como mucho [max] peticiones en [windowMs] (límite público del NVD sin clave: 5 cada 30 s). */
class RateWindow(private val max: Int = 5, private val windowMs: Long = 30_000) {
    private val sent = ArrayList<Long>()

    /** Olvida lo enviado (pruebas). */
    fun clear() = sent.clear()

    /** 0 si se pueden enviar ya [n] peticiones (y quedan anotadas); si no, los milisegundos que faltan para que quepan. */
    fun tryAcquire(now: Long, n: Int = 1): Long {
        sent.removeAll { now - it >= windowMs }
        if (sent.size + n <= max) { repeat(n) { sent += now }; return 0 }
        val oldest = sent.sorted()
        return windowMs - (now - oldest[(sent.size + n - max - 1).coerceIn(0, oldest.size - 1)])
    }

    /** Devuelve [n] huecos reservados con [tryAcquire] que al final no se usaron. */
    fun giveBack(n: Int) { repeat(n.coerceAtMost(sent.size)) { sent.removeAt(sent.lastIndex) } }
}

object NvdCve {
    internal const val API = "https://services.nvd.nist.gov/rest/json/cves/2.0"
    internal val window = RateWindow()

    /** Palabras de búsqueda («openssh 9.6», «synology dsm 7.2»): letras, números, puntos, guiones y espacios; como mucho 80. */
    fun keywords(product: String, version: String): String? {
        val k = "${product.trim()} ${version.trim()}".trim().replace(Regex("\\s+"), " ")
        if (k.length < 3 || k.length > 80 || k.any { !(it.isLetterOrDigit() || it in " .-_+") }) return null
        return k
    }

    /** CVE que se enseñan de cada lista (los más recientes y los explotados). */
    internal const val PAGE = 20
    /** Explotados (KEV) que se piden como mucho. */
    internal const val KEV_PAGE = 50

    /**
     * La API 2.0 devuelve los resultados SIEMPRE ordenados por fecha de publicación, de los más antiguos a los más nuevos, y no
     * deja cambiar el orden. Por eso: una página desde [startIndex] y, aparte, solo los de la lista KEV (`hasKev`).
     */
    fun url(keywords: String, startIndex: Int = 0, kev: Boolean = false): String =
        "$API?keywordSearch=${Decoders.urlEncode(keywords)}" + (if (kev) "&hasKev" else "") +
            "&resultsPerPage=${if (kev) KEV_PAGE else PAGE}" + (if (startIndex > 0) "&startIndex=$startIndex" else "")

    private fun metric(m: JsonObject?, key: String): Pair<Double, String?>? {
        val first = m?.get(key).arr()?.firstOrNull().obj() ?: return null
        val data = first["cvssData"].obj() ?: return null
        val score = (data["baseScore"] as? JsonPrimitive)?.doubleOrNull ?: return null
        return score to (data["baseSeverity"].str() ?: first["baseSeverity"].str())
    }

    fun severityEs(s: String?): String? = when (s?.uppercase()) {
        "CRITICAL" -> "Crítica"; "HIGH" -> "Alta"; "MEDIUM" -> "Media"; "LOW" -> "Baja"; "NONE" -> "Ninguna"; null -> null; else -> s
    }

    /** Total de resultados y los CVE de la página, de más grave a menos. */
    fun parse(body: ByteArray?): Pair<Int, List<CveItem>>? {
        val o = parseJson(body).obj() ?: return null
        val total = (o["totalResults"] as? JsonPrimitive)?.intOrNull ?: return null
        val items = o["vulnerabilities"].arr().orEmpty().mapNotNull { v ->
            val c = v.obj()?.get("cve").obj() ?: return@mapNotNull null
            val id = c["id"].str() ?: return@mapNotNull null
            val descs = c["descriptions"].arr().orEmpty().mapNotNull { it.obj() }
            val text = (descs.firstOrNull { it["lang"].str() == "es" } ?: descs.firstOrNull { it["lang"].str() == "en" })?.get("value").str().orEmpty()
            val m = c["metrics"].obj()
            val best = metric(m, "cvssMetricV40") ?: metric(m, "cvssMetricV31") ?: metric(m, "cvssMetricV30") ?: metric(m, "cvssMetricV2")
            CveItem(id, c["published"].str(), best?.first, severityEs(best?.second), text, c["cisaExploitAdd"].str() != null)
        }.sortedWith(compareByDescending<CveItem> { it.kev }.thenByDescending { it.score ?: -1.0 })
        return total to items
    }

    fun failure(code: Int): String = when (code) {
        0 -> "Sin conexión o el NVD no responde."
        403, 429 -> "El NVD ha limitado las consultas (sin clave: 5 cada 30 s). Espera un poco."
        503 -> "El NVD está saturado o en mantenimiento. Prueba más tarde."
        else -> "El NVD respondió con el código $code."
    }

    sealed interface Outcome {
        /**
         * [total]: CVE que encuentra el NVD. Si caben en una página, [items] son todos. Si no, [items] son los [PAGE] más recientes
         * más todos los explotados (KEV, hasta [KEV_PAGE]; [kevTotal] dice cuántos hay), sin repetir. [partial]: si no se pudo
         * completar la selección (se dice en la pantalla).
         */
        data class Ok(val total: Int, val items: List<CveItem>, val newest: Boolean = false, val kevTotal: Int = 0, val partial: String? = null) : Outcome
        data class Wait(val ms: Long) : Outcome
        data class Failed(val message: String) : Outcome
    }

    private val order = compareByDescending<CveItem> { it.kev }.thenByDescending { it.score ?: -1.0 }.thenByDescending { it.published.orEmpty() }

    /**
     * Hasta 3 peticiones (cuentan en el límite de 5 cada 30 s y se reservan antes de empezar): la primera página da el total; si
     * hay más de [PAGE], se piden la última página (los más recientes) y los explotados (KEV).
     */
    suspend fun search(keywords: String, now: Long = Store.now()): Outcome {
        if (NetPath.current() == NetLink.OFFLINE) return Outcome.Failed("Sin conexión.")
        val wait = window.tryAcquire(now, 3)
        if (wait > 0) return Outcome.Wait(wait)
        // Las reservadas que no llegan a hacerse se devuelven, también si se sale de la pantalla a medias.
        var unsent = 2
        try {
            val r = httpAwait("GET", url(keywords))
            if (r.status != 200) return Outcome.Failed(failure(r.status))
            val (total, first) = parse(r.body) ?: return Outcome.Failed("Respuesta no válida del NVD.")
            if (total <= PAGE) return Outcome.Ok(total, first)
            unsent = 1
            val newest = httpAwait("GET", url(keywords, startIndex = total - PAGE)).let { n -> if (n.status == 200) parse(n.body)?.second else null }
            unsent = 0
            val kevReply = httpAwait("GET", url(keywords, kev = true))
            val kev = if (kevReply.status == 200) parse(kevReply.body) else null
            val items = ((newest ?: first) + kev?.second.orEmpty()).distinctBy { it.id }.sortedWith(order)
            val partial = listOfNotNull(
                "no llegaron los más recientes (se muestran los $PAGE más antiguos)".takeIf { newest == null },
                "no llegó la lista de explotados".takeIf { kev == null },
            ).joinToString(" y ").ifBlank { null }
            return Outcome.Ok(total, items, newest = newest != null, kevTotal = kev?.first ?: 0, partial = partial)
        } finally { window.giveBack(unsent) }
    }

    /** Frase de cabecera de los resultados, que dice qué se está viendo. */
    fun headline(o: Outcome.Ok): String = when {
        o.items.isEmpty() -> "Sin CVE."
        o.total <= o.items.size && o.partial == null && !o.newest -> "${o.total} resultados. Primero los explotados y después los más graves."
        else -> "${o.total} resultados. Se muestran " + (if (o.newest) "los $PAGE más recientes" else "los $PAGE más antiguos") +
            (if (o.kevTotal > 0) " y " + (if (o.kevTotal > KEV_PAGE) "$KEV_PAGE (los más antiguos) de los ${o.kevTotal} que se están explotando" else if (o.kevTotal == 1) "el único que se está explotando" else "los ${o.kevTotal} que se están explotando") else "") +
            "; primero los explotados y después los más graves." + (o.partial?.let { " Ojo: $it." } ?: "") +
            " Para ver el resto, afina la búsqueda (modelo o versión)."
    }
}

// ───────────────────────────── IP pública e IPv6 ─────────────────────────────

data class IpVersionsReport(val v4: String?, val v6: String?, val localV6: List<String>) {
    val summary: String get() = when {
        v6 != null -> "Tienes IPv6 en Internet. Tus webs pueden verte por IPv4 y por IPv6."
        localV6.isNotEmpty() -> "Tu conexión tiene una IPv6 global en el iPhone, pero no se llegó a Internet por IPv6 (puede que el router o el operador la filtre)."
        v4 != null -> "Solo IPv4: tu operador o tu router no te dan IPv6 en esta conexión."
        else -> "No se pudo comprobar: sin conexión."
    }
}

object IpVersions {
    internal const val V4 = "https://api.ipify.org"
    internal const val V6 = "https://api6.ipify.org"

    /** IPv6 globales (de Internet) de las interfaces del iPhone; sin las de enlace local ni las ULA. */
    fun localGlobalV6(ifaces: List<NetInterface>): List<String> =
        ifaces.filter { it.v6 && NetPolicy.classify(it.address) == AddrClass.PUBLIC }.map { it.address }.distinct()

    suspend fun check(ifaces: List<NetInterface>): IpVersionsReport {
        val v4 = httpAwait("GET", V4).takeIf { it.status == 200 }?.body?.decodeToString()?.trim()?.takeIf { IpLiteral.parseV4(it) != null }
        val v6 = httpAwait("GET", V6).takeIf { it.status == 200 }?.body?.decodeToString()?.trim()?.takeIf { IpLiteral.parseV6(it) != null }
        return IpVersionsReport(v4, v6, localGlobalV6(ifaces))
    }
}

