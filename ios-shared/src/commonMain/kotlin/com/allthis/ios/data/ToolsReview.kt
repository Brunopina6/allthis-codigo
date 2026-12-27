package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.plus

// =====================================================================================================
// Revisión de Herramientas (8-dic): lógica de Android portada tal cual (core-scan `QrPayload`/`QrParse`,
// core-organize `Vat`, `SplitBill`, `Pomodoro`, `TimerMath`). Lógica pura, probada en `HerramientasRevisionTest`.
// =====================================================================================================

/** IVA de España en céntimos, como `Vat` de Android: la base y la cuota suman siempre el total. */
object Vat {
    val RATES = listOf(21, 10, 4, 0)
    data class Breakdown(val baseCents: Long, val vatCents: Long, val totalCents: Long)

    /** Desde la base imponible: añade el IVA (redondeo a la mitad hacia arriba). */
    fun fromBase(baseCents: Long, rate: Int): Breakdown {
        val vat = (baseCents * rate + 50) / 100
        return Breakdown(baseCents, vat, baseCents + vat)
    }

    /** Desde el total con IVA: separa la base y la cuota. */
    fun fromTotal(totalCents: Long, rate: Int): Breakdown {
        val d = 100L + rate
        val base = (totalCents * 100 * 2 + d) / (2 * d)
        return Breakdown(base, totalCents - base, totalCents)
    }
}

/** Repartir una cuenta en céntimos: los sobrantes se reparten de uno en uno para que la suma cuadre exacta. */
object SplitBill {
    data class Result(val totalCents: Long, val tipCents: Long, val shares: List<Long>)

    fun split(billCents: Long, people: Int, tipPercent: Int = 0): Result {
        require(people in 1..100) { "Entre 1 y 100 personas" }
        require(billCents >= 0 && tipPercent in 0..100)
        val tip = (billCents * tipPercent + 50) / 100
        val total = billCents + tip
        val each = total / people
        val rest = (total % people).toInt()
        return Result(total, tip, List(people) { if (it < rest) each + 1 else each })
    }

    /** «12,5» o «12.50» → 1250 céntimos; null si no es un importe válido. */
    fun cents(text: String): Long? {
        val v = Calc.parse(text) ?: return null
        if (v < 0 || v >= 1_000_000_000) return null
        return kotlin.math.round(v * 100).toLong()
    }

    /** 1250 → «12,50 €». */
    fun money(cents: Long): String {
        val neg = cents < 0
        val a = kotlin.math.abs(cents)
        val int = (a / 100).toString().reversed().chunked(3).joinToString(".").reversed()
        return (if (neg) "−" else "") + int + "," + (a % 100).toString().padStart(2, '0') + " €"
    }
}

/** Pomodoro como en Android: concentración, descanso y, tras la última ronda, descanso largo. */
object Pomodoro {
    const val WORK = "work"
    const val BREAK = "break"
    const val LONG = "long"

    fun label(phase: String) = when (phase) { BREAK -> "Descanso"; LONG -> "Descanso largo"; else -> "Concentración" }

    /** Mismos límites que `PomodoroPlan` de Android. */
    fun valid(work: Int, brk: Int, long: Int, rounds: Int) = work in 1..180 && brk in 1..60 && long in 1..120 && rounds in 1..12

    fun next(phase: String, round: Int, rounds: Int): Pair<String, Int> = when (phase) {
        WORK -> if (round >= rounds) LONG to round else BREAK to round
        BREAK -> WORK to round + 1
        else -> WORK to 1
    }

    fun minutes(t: TimerItem, phase: String = t.phase) = when (phase) { BREAK -> t.breakMin; LONG -> t.longBreakMin; else -> t.workMin }
}

/** Formatos de los temporizadores de Android. */
object TimerMath {
    const val MAX_SECONDS = 24 * 3600

    /** Segundos que faltan, redondeando hacia arriba (con 0,2 s pendientes aún se ve «0:01»). */
    fun remaining(endsAt: Long, now: Long): Int = maxOf(0L, (endsAt - now + 999) / 1000).toInt()

    /**
     * Aviso bajo «Crear sin empezar» (9-dic, 2.ª ronda). Con una duración escrita y no válida sale siempre; con el campo vacío,
     * solo después de pulsar el botón ([tried]), para no regañar antes de tiempo. null = no hay nada que avisar.
     */
    fun durationWarning(minutes: String, valid: Boolean, tried: Boolean): String? = when {
        valid -> null
        minutes.isNotBlank() -> "Elige una duración entre 1 segundo y 24 horas."
        tried -> "Escribe cuántos minutos: entre 1 segundo y 24 horas."
        else -> null
    }

    /** 75 → «1:15»; 3725 → «1:02:05». */
    fun format(seconds: Int): String {
        val s = maxOf(0, seconds)
        val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
        fun p(n: Int) = n.toString().padStart(2, '0')
        return if (h > 0) "$h:${p(m)}:${p(sec)}" else "$m:${p(sec)}"
    }

    /** «10 min», «1 h 30 min», «45 s». */
    fun label(seconds: Int): String {
        val h = seconds / 3600; val m = (seconds % 3600) / 60; val s = seconds % 60
        return listOfNotNull(h.takeIf { it > 0 }?.let { "$it h" }, m.takeIf { it > 0 }?.let { "$it min" }, s.takeIf { it > 0 }?.let { "$it s" })
            .joinToString(" ").ifEmpty { "0 s" }
    }
}

/** Tipos de código, con las mismas claves y nombres que `QrKind` de Android (así se importan tal cual). */
object QrKinds {
    val labels = linkedMapOf(
        "URL" to "Enlace", "TEXT" to "Texto", "WIFI" to "Red Wi-Fi", "CONTACT" to "Contacto", "EMAIL" to "Correo", "PHONE" to "Teléfono",
        "SMS" to "SMS", "GEO" to "Ubicación", "EVENT" to "Evento", "PRODUCT" to "Producto", "OTHER" to "Código",
    )
    fun label(kind: String) = labels[kind] ?: "Código"
}

/** Datos de una red Wi-Fi. [security]: «WPA», «WEP» o «nopass». */
data class WifiInfo(val ssid: String, val password: String = "", val security: String = "WPA", val hidden: Boolean = false)

/**
 * Crear códigos como `QrPayload` de Android: devuelve null si faltan datos imprescindibles o no son válidos
 * (dirección que no es web, correo mal escrito, teléfono corto, fin antes del inicio…).
 */
object QrMake {
    const val MAX_CHARS = 1_000
    val SECURITIES = listOf("WPA" to "WPA / WPA2 / WPA3", "WEP" to "WEP (antigua)", "nopass" to "Sin contraseña")

    fun text(t: String): String? = t.takeIf { it.isNotBlank() }

    /** Solo enlaces web: si falta el esquema se añade https://. Otros esquemas (javascript:, intent:…) no se aceptan. */
    fun url(input: String): String? {
        val t = input.trim()
        if (t.isEmpty() || t.any { it.isWhitespace() }) return null
        val lower = t.lowercase()
        val full = when {
            lower.startsWith("https://") || lower.startsWith("http://") -> t
            "://" in t || lower.startsWith("javascript:") || lower.startsWith("intent:") || lower.startsWith("data:") -> return null
            else -> "https://$t"
        }
        val host = full.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#')
        return full.takeIf { host.contains('.') && !host.startsWith('.') && !host.endsWith('.') }
    }

    fun wifi(w: WifiInfo): String? {
        if (w.ssid.isBlank()) return null
        if (w.security != "nopass" && w.password.isEmpty()) return null
        return buildString {
            append("WIFI:T:").append(w.security).append(';')
            append("S:").append(escWifi(w.ssid)).append(';')
            if (w.security != "nopass") append("P:").append(escWifi(w.password)).append(';')
            if (w.hidden) append("H:true;")
            append(';')
        }
    }

    fun contact(name: String, phone: String = "", email: String = "", org: String = "", note: String = ""): String? {
        if (name.isBlank() && phone.isBlank() && email.isBlank()) return null
        return buildString {
            append("BEGIN:VCARD\nVERSION:3.0\n")
            append("N:").append(escVcard(name.trim())).append(";;;;\n")
            append("FN:").append(escVcard(name.trim())).append('\n')
            if (org.isNotBlank()) append("ORG:").append(escVcard(org.trim())).append('\n')
            if (phone.isNotBlank()) append("TEL:").append(cleanPhone(phone)).append('\n')
            if (email.isNotBlank()) append("EMAIL:").append(email.trim()).append('\n')
            if (note.isNotBlank()) append("NOTE:").append(escVcard(note.trim())).append('\n')
            append("END:VCARD")
        }
    }

    fun email(to: String, subject: String = "", body: String = ""): String? {
        val addr = to.trim()
        if (!EMAIL.matches(addr)) return null
        val q = listOfNotNull(subject.takeIf { it.isNotBlank() }?.let { "subject=" + enc(it) }, body.takeIf { it.isNotBlank() }?.let { "body=" + enc(it) })
        return "mailto:$addr" + if (q.isEmpty()) "" else "?" + q.joinToString("&")
    }

    fun phone(number: String): String? = cleanPhone(number).takeIf { it.count(Char::isDigit) >= 3 }?.let { "tel:$it" }
    fun sms(number: String, body: String = ""): String? = cleanPhone(number).takeIf { it.count(Char::isDigit) >= 3 }?.let { "SMSTO:$it:$body" }

    /** Evento: con hora ([start], [end]) o de día completo ([allDay], hasta [endDay] incluido). */
    fun event(title: String, day: LocalDate, start: LocalTime? = null, end: LocalTime? = null, location: String = "", allDay: Boolean = false, endDay: LocalDate? = null): String? {
        if (title.isBlank()) return null
        if (!allDay && start != null && end != null && end < start) return null
        if (allDay && endDay != null && endDay < day) return null
        fun d(x: LocalDate) = x.toString().replace("-", "")
        fun t(x: LocalTime) = x.hour.toString().padStart(2, '0') + x.minute.toString().padStart(2, '0') + x.second.toString().padStart(2, '0')
        return buildString {
            append("BEGIN:VEVENT\n")
            append("SUMMARY:").append(escVcard(title.trim())).append('\n')
            if (allDay || start == null) {
                append("DTSTART;VALUE=DATE:").append(d(day)).append('\n')
                append("DTEND;VALUE=DATE:").append(d((endDay ?: day).plus(1, DateTimeUnit.DAY))).append('\n')
            } else {
                append("DTSTART:").append(d(day)).append('T').append(t(start)).append('\n')
                end?.let { append("DTEND:").append(d(day)).append('T').append(t(it)).append('\n') }
            }
            if (location.isNotBlank()) append("LOCATION:").append(escVcard(location.trim())).append('\n')
            append("END:VEVENT")
        }
    }

    private val EMAIL = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")
    /** Como `URLEncoder` de Java con los espacios como %20. */
    internal fun enc(s: String) = buildString {
        s.encodeToByteArray().forEach { b ->
            val c = (b.toInt() and 0xFF)
            val ch = c.toChar()
            if (c < 0x80 && (ch.isLetterOrDigit() || ch in ".-*_")) append(ch)
            else append('%').append(c.toString(16).uppercase().padStart(2, '0'))
        }
    }
    private fun cleanPhone(s: String) = s.trim().filterIndexed { i, c -> c.isDigit() || (c == '+' && i == 0) }
    internal fun escWifi(s: String) = buildString { s.forEach { c -> if (c in "\\;,:\"") append('\\'); append(c) } }
    private fun escVcard(s: String) = s.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace("\n", "\\n")
}

/** Leer un código ya leído o guardado, como `QrParse` de Android. Solo lee: nunca ejecuta nada. */
object QrInfo {
    fun kindOf(raw: String): String {
        val t = raw.trim()
        val u = t.uppercase()
        return when {
            u.startsWith("WIFI:") -> "WIFI"
            u.startsWith("BEGIN:VCARD") || u.startsWith("MECARD:") -> "CONTACT"
            u.startsWith("BEGIN:VEVENT") || u.startsWith("BEGIN:VCALENDAR") -> "EVENT"
            u.startsWith("MAILTO:") || u.startsWith("MATMSG:") -> "EMAIL"
            u.startsWith("TEL:") -> "PHONE"
            u.startsWith("SMSTO:") || u.startsWith("SMS:") -> "SMS"
            u.startsWith("GEO:") -> "GEO"
            t.matches(Regex("(?i)^https?://\\S+$")) -> "URL"
            t.matches(Regex("^\\d{8,14}$")) -> "PRODUCT"
            else -> "TEXT"
        }
    }

    /** Solo se ofrecen para abrir enlaces http y https; cualquier otro esquema se muestra como texto. */
    fun safeUrl(raw: String): String? = raw.trim().takeIf { kindOf(raw) == "URL" }
    fun insecureHttp(raw: String): Boolean = safeUrl(raw)?.startsWith("http://", true) == true

    /** Campos de un código Wi-Fi (WIFI:T:WPA;S:red;P:clave;;), con los caracteres escapados resueltos. */
    fun wifi(raw: String): WifiInfo? {
        val t = raw.trim()
        if (!t.uppercase().startsWith("WIFI:")) return null
        val fields = mutableMapOf<String, String>()
        val cur = StringBuilder()
        var i = 5
        fun flush() {
            val f = cur.toString(); cur.clear()
            val colon = firstUnescaped(f, ':')
            if (colon > 0) fields[f.substring(0, colon).uppercase()] = unescape(f.substring(colon + 1))
        }
        while (i < t.length) {
            val c = t[i]
            if (c == '\\' && i + 1 < t.length) { cur.append(c).append(t[i + 1]); i += 2; continue }
            if (c == ';') flush() else cur.append(c)
            i++
        }
        if (cur.isNotEmpty()) flush()
        val ssid = fields["S"]?.takeIf { it.isNotEmpty() } ?: return null
        val sec = when (fields["T"]?.uppercase()) {
            null, "", "NOPASS" -> if (fields["P"].isNullOrEmpty()) "nopass" else "WPA"
            "WEP" -> "WEP"
            else -> "WPA"
        }
        return WifiInfo(ssid, fields["P"].orEmpty(), sec, fields["H"].equals("true", ignoreCase = true))
    }

    /** Texto legible para listas e historial. Las contraseñas Wi-Fi se ocultan salvo que se pida verlas. */
    fun preview(raw: String, kind: String = kindOf(raw), reveal: Boolean = false): String = when (kind) {
        "WIFI" -> wifi(raw)?.let { w ->
            "Red «${w.ssid}»" + when {
                w.security == "nopass" -> " · sin contraseña"
                reveal -> " · contraseña: ${w.password}"
                else -> " · contraseña oculta"
            }
        } ?: raw
        "CONTACT" -> Regex("(?m)^FN:(.*)$").find(raw)?.groupValues?.get(1)?.let { "Contacto: " + it.replace("\\,", ",").replace("\\;", ";") }
            ?: Regex("(?i)MECARD:N:([^;]*)").find(raw)?.groupValues?.get(1)?.let { "Contacto: $it" } ?: raw
        "EVENT" -> Regex("(?m)^SUMMARY:(.*)$").find(raw)?.groupValues?.get(1)?.let { "Evento: " + it.replace("\\,", ",") } ?: raw
        else -> raw.trim()
    }

    /** ¿El contenido es secreto (contraseña Wi-Fi)? Se usa para ocultarlo y no compartirlo por descuido. */
    fun hasSecret(raw: String): Boolean = wifi(raw)?.let { it.security != "nopass" && it.password.isNotEmpty() } == true

    /** Lleva una contraseña o una clave (red Wi-Fi, código de verificación, dirección con usuario y clave): no se recuerda tras un bloqueo. */
    fun isPrivate(raw: String): Boolean = hasSecret(raw) || QrPayload.parse(raw).secret != null || raw.trim().startsWith("otpauth", true) || PRIVATE.containsMatchIn(raw)
    /** Lo mismo y también «ana:clave@ejemplo.com» sin «https://» delante, que los campos de red y las búsquedas aceptan. */
    fun hasLogin(raw: String): Boolean = isPrivate(raw) || LOGIN.containsMatchIn(raw)
    /** Una línea por cada dirección. Las que empiezan por «#» son títulos de una lista M3U («#EXTINF:-1,Cine@Casa»). */
    private val LOGIN = Regex("""^\s*(?!mailto:|#)[^/\s@]+:[^/\s@]+@""", setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE))
    /** Usuario y clave en una dirección, un parámetro que es una clave o «contraseña: …». */
    private val PRIVATE = Regex("""://[^/\s@]+@|[?&#;](password|passwd|pass|pwd|clave|token|access_token|id_token|refresh_token|secret|client_secret|key|apikey|api_key|sig|signature)=[^&\s]|\b(contraseña|password|clave|pin)\s*[:=]\s*\S""", RegexOption.IGNORE_CASE)

    private fun firstUnescaped(s: String, ch: Char): Int {
        var i = 0
        while (i < s.length) { if (s[i] == '\\') { i += 2; continue }; if (s[i] == ch) return i; i++ }
        return -1
    }
    private fun unescape(s: String) = buildString {
        var i = 0
        while (i < s.length) { if (s[i] == '\\' && i + 1 < s.length) { append(s[i + 1]); i += 2 } else { append(s[i]); i++ } }
    }
}

/** Filtros del historial de códigos, como en Android. */
object QrHistory {
    val FILTERS = listOf("Todo", "Favoritos", "Leídos", "Creados")

    fun created(q: QrItem) = q.origin == "creado"

    fun filter(list: List<QrItem>, filter: String, query: String): List<QrItem> {
        val q = query.trim().lowercase()
        return list.filter {
            when (filter) { "Favoritos" -> it.favorite; "Leídos" -> !created(it); "Creados" -> created(it); else -> true }
        }.filter { q.isEmpty() || it.label.lowercase().contains(q) || QrInfo.preview(it.text).lowercase().contains(q) }
    }
}
