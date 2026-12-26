package com.allthis.ios.data

import kotlinx.serialization.Serializable
import kotlin.math.abs

/**
 * Codificador QR (ISO/IEC 18004) en modo byte con corrección de errores M, versiones 1–40.
 * Sigue el método de referencia (bloques Reed-Solomon, intercalado, máscaras con penalización).
 */
object QrCode {
    // Índices: [nivel][versión]. Niveles: 0 = L, 1 = M.
    private val ECC_PER_BLOCK = arrayOf(
        intArrayOf(-1, 7, 10, 15, 20, 26, 18, 20, 24, 30, 18, 20, 24, 26, 30, 22, 24, 28, 30, 28, 28, 28, 28, 30, 30, 26, 28, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30),
        intArrayOf(-1, 10, 16, 26, 18, 24, 16, 18, 22, 22, 26, 30, 22, 22, 24, 24, 28, 28, 26, 26, 26, 26, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28),
    )
    private val NUM_BLOCKS = arrayOf(
        intArrayOf(-1, 1, 1, 1, 1, 1, 2, 2, 2, 2, 4, 4, 4, 4, 4, 6, 6, 6, 6, 7, 8, 8, 9, 9, 10, 12, 12, 12, 13, 14, 15, 16, 17, 18, 19, 19, 20, 21, 22, 24, 25),
        intArrayOf(-1, 1, 1, 1, 2, 2, 4, 4, 4, 5, 5, 5, 8, 9, 9, 10, 10, 11, 13, 14, 16, 17, 17, 18, 20, 21, 23, 25, 26, 28, 29, 31, 33, 35, 37, 38, 40, 43, 45, 47, 49),
    )
    private val FORMAT_BITS = intArrayOf(1, 0) // L, M

    /** Matriz [y][x] (true = oscuro), sin margen. Null si el texto no cabe en un QR. */
    fun encode(text: String, low: Boolean = false): Array<BooleanArray>? {
        val ecl = if (low) 0 else 1
        val data = text.encodeToByteArray()
        var ver = 1
        while (true) {
            val ccBits = if (ver <= 9) 8 else 16
            val capBits = dataCodewords(ver, ecl) * 8
            if (4 + ccBits + data.size * 8 <= capBits) break
            if (++ver > 40) return null
        }
        val ccBits = if (ver <= 9) 8 else 16
        val bits = ArrayList<Boolean>()
        fun put(v: Int, n: Int) { for (i in n - 1 downTo 0) bits += (v ushr i) and 1 != 0 }
        put(4, 4); put(data.size, ccBits)
        data.forEach { put(it.toInt() and 0xff, 8) }
        val cap = dataCodewords(ver, ecl) * 8
        put(0, minOf(4, cap - bits.size))
        put(0, (8 - bits.size % 8) % 8)
        var pad = 0xEC
        while (bits.size < cap) { put(pad, 8); pad = pad xor 0xEC xor 0x11 }
        val codewords = IntArray(bits.size / 8) { i -> (0 until 8).fold(0) { a, j -> (a shl 1) or if (bits[i * 8 + j]) 1 else 0 } }
        return Builder(ver, ecl).build(withEcc(codewords, ver, ecl))
    }

    private fun rawModules(ver: Int): Int {
        var r = (16 * ver + 128) * ver + 64
        if (ver >= 2) {
            val n = ver / 7 + 2
            r -= (25 * n - 10) * n - 55
            if (ver >= 7) r -= 36
        }
        return r
    }

    private fun dataCodewords(ver: Int, ecl: Int) = rawModules(ver) / 8 - ECC_PER_BLOCK[ecl][ver] * NUM_BLOCKS[ecl][ver]

    private fun withEcc(data: IntArray, ver: Int, ecl: Int): IntArray {
        val numBlocks = NUM_BLOCKS[ecl][ver]
        val eccLen = ECC_PER_BLOCK[ecl][ver]
        val raw = rawModules(ver) / 8
        val numShort = numBlocks - raw % numBlocks
        val shortLen = raw / numBlocks
        val div = rsDivisor(eccLen)
        val blocks = ArrayList<IntArray>()
        var k = 0
        for (i in 0 until numBlocks) {
            val datLen = shortLen - eccLen + if (i < numShort) 0 else 1
            val dat = data.copyOfRange(k, k + datLen); k += datLen
            val ecc = rsRemainder(dat, div)
            val block = IntArray(shortLen + 1)
            dat.copyInto(block, 0)
            ecc.copyInto(block, block.size - eccLen)
            blocks += block
        }
        val out = ArrayList<Int>(raw)
        for (i in 0 until shortLen + 1) for (j in blocks.indices) {
            if (i != shortLen - eccLen || j >= numShort) out += blocks[j][i]
        }
        return out.toIntArray()
    }

    private fun mul(x: Int, y: Int): Int {
        var z = 0
        for (i in 7 downTo 0) { z = (z shl 1) xor ((z ushr 7) * 0x11D); z = z xor (((y ushr i) and 1) * x) }
        return z
    }

    private fun rsDivisor(degree: Int): IntArray {
        val r = IntArray(degree); r[degree - 1] = 1
        var root = 1
        repeat(degree) {
            for (j in r.indices) { r[j] = mul(r[j], root); if (j + 1 < r.size) r[j] = r[j] xor r[j + 1] }
            root = mul(root, 0x02)
        }
        return r
    }

    private fun rsRemainder(data: IntArray, div: IntArray): IntArray {
        val r = IntArray(div.size)
        for (b in data) {
            val f = b xor r[0]
            for (i in 0 until r.size - 1) r[i] = r[i + 1]
            r[r.size - 1] = 0
            for (i in r.indices) r[i] = r[i] xor mul(div[i], f)
        }
        return r
    }

    private class Builder(val ver: Int, val ecl: Int) {
        val size = ver * 4 + 17
        val m = Array(size) { BooleanArray(size) }
        val fn = Array(size) { BooleanArray(size) }

        fun set(x: Int, y: Int, dark: Boolean) { m[y][x] = dark; fn[y][x] = true }

        fun build(cw: IntArray): Array<BooleanArray> {
            for (i in 0 until size) { set(6, i, i % 2 == 0); set(i, 6, i % 2 == 0) }
            finder(3, 3); finder(size - 4, 3); finder(3, size - 4)
            val pos = alignment()
            val n = pos.size
            for (i in 0 until n) for (j in 0 until n) {
                if (!(i == 0 && j == 0 || i == 0 && j == n - 1 || i == n - 1 && j == 0)) align(pos[i], pos[j])
            }
            format(0); version()
            codewords(cw)
            var best = 0; var bestScore = Int.MAX_VALUE
            for (mask in 0 until 8) {
                applyMask(mask); format(mask)
                val s = penalty()
                if (s < bestScore) { best = mask; bestScore = s }
                applyMask(mask)
            }
            applyMask(best); format(best)
            return m
        }

        fun finder(x: Int, y: Int) {
            for (dy in -4..4) for (dx in -4..4) {
                val d = maxOf(abs(dx), abs(dy)); val xx = x + dx; val yy = y + dy
                if (xx in 0 until size && yy in 0 until size) set(xx, yy, d != 2 && d != 4)
            }
        }

        fun align(x: Int, y: Int) { for (dy in -2..2) for (dx in -2..2) set(x + dx, y + dy, maxOf(abs(dx), abs(dy)) != 1) }

        fun alignment(): IntArray {
            if (ver == 1) return IntArray(0)
            val n = ver / 7 + 2
            val step = if (ver == 32) 26 else (ver * 4 + n * 2 + 1) / (n * 2 - 2) * 2
            val r = IntArray(n); r[0] = 6
            var p = size - 7
            for (i in n - 1 downTo 1) { r[i] = p; p -= step }
            return r
        }

        fun format(mask: Int) {
            val data = FORMAT_BITS[ecl] shl 3 or mask
            var rem = data
            repeat(10) { rem = (rem shl 1) xor ((rem ushr 9) * 0x537) }
            val bits = (data shl 10 or rem) xor 0x5412
            fun b(i: Int) = (bits ushr i) and 1 != 0
            for (i in 0..5) set(8, i, b(i))
            set(8, 7, b(6)); set(8, 8, b(7)); set(7, 8, b(8))
            for (i in 9 until 15) set(14 - i, 8, b(i))
            for (i in 0 until 8) set(size - 1 - i, 8, b(i))
            for (i in 8 until 15) set(8, size - 15 + i, b(i))
            set(8, size - 8, true)
        }

        fun version() {
            if (ver < 7) return
            var rem = ver
            repeat(12) { rem = (rem shl 1) xor ((rem ushr 11) * 0x1F25) }
            val bits = ver shl 12 or rem
            for (i in 0 until 18) {
                val bit = (bits ushr i) and 1 != 0
                val a = size - 11 + i % 3; val b = i / 3
                set(a, b, bit); set(b, a, bit)
            }
        }

        fun codewords(cw: IntArray) {
            var i = 0
            var right = size - 1
            while (right >= 1) {
                if (right == 6) right = 5
                for (vert in 0 until size) for (j in 0..1) {
                    val x = right - j
                    val up = ((right + 1) and 2) == 0
                    val y = if (up) size - 1 - vert else vert
                    if (!fn[y][x] && i < cw.size * 8) { m[y][x] = (cw[i ushr 3] ushr (7 - (i and 7))) and 1 != 0; i++ }
                }
                right -= 2
            }
        }

        fun applyMask(mask: Int) {
            for (y in 0 until size) for (x in 0 until size) {
                val inv = when (mask) {
                    0 -> (x + y) % 2 == 0; 1 -> y % 2 == 0; 2 -> x % 3 == 0; 3 -> (x + y) % 3 == 0
                    4 -> (x / 3 + y / 2) % 2 == 0; 5 -> x * y % 2 + x * y % 3 == 0
                    6 -> (x * y % 2 + x * y % 3) % 2 == 0; else -> ((x + y) % 2 + x * y % 3) % 2 == 0
                }
                if (inv && !fn[y][x]) m[y][x] = !m[y][x]
            }
        }

        fun penalty(): Int {
            var s = 0
            fun line(get: (Int) -> Boolean) {
                var run = 1
                for (i in 1 until size) {
                    if (get(i) == get(i - 1)) { run++; if (run == 5) s += 3 else if (run > 5) s++ } else run = 1
                }
                // Patrón parecido a un buscador: 1011101 con 4 claros a un lado.
                for (i in 0..size - 11) {
                    val p = (0 until 11).map { get(i + it) }
                    val a = listOf(true, false, true, true, true, false, true, false, false, false, false)
                    if (p == a || p == a.reversed()) s += 40
                }
            }
            for (y in 0 until size) line { m[y][it] }
            for (x in 0 until size) line { m[it][x] }
            for (y in 0 until size - 1) for (x in 0 until size - 1) {
                val c = m[y][x]
                if (c == m[y][x + 1] && c == m[y + 1][x] && c == m[y + 1][x + 1]) s += 3
            }
            val dark = m.sumOf { r -> r.count { it } }
            val total = size * size
            val k = (abs(dark * 20 - total * 10) + total - 1) / total - 1
            return s + k.coerceAtLeast(0) * 10
        }
    }
}

/** Contenidos de un QR: crear (web, Wi-Fi, contacto…) y entender lo leído. */
object QrPayload {
    fun wifi(ssid: String, password: String, security: String = "WPA", hidden: Boolean = false): String {
        fun esc(s: String) = s.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace(":", "\\:").replace("\"", "\\\"")
        val t = if (password.isBlank()) "nopass" else security
        return "WIFI:T:$t;S:${esc(ssid)};" + (if (password.isNotBlank()) "P:${esc(password)};" else "") + (if (hidden) "H:true;" else "") + ";"
    }
    fun contact(name: String, phone: String, email: String, org: String = ""): String = buildString {
        append("BEGIN:VCARD\nVERSION:3.0\nFN:$name\n")
        if (org.isNotBlank()) append("ORG:$org\n")
        if (phone.isNotBlank()) append("TEL:$phone\n")
        if (email.isNotBlank()) append("EMAIL:$email\n")
        append("END:VCARD")
    }
    fun email(to: String, subject: String, body: String) = "mailto:$to" + listOfNotNull(subject.takeIf { it.isNotBlank() }?.let { "subject=" + it.encodeUrl() }, body.takeIf { it.isNotBlank() }?.let { "body=" + it.encodeUrl() }).joinToString("&").let { if (it.isEmpty()) "" else "?$it" }
    fun phone(n: String) = "tel:" + n.filter { it.isDigit() || it == '+' }
    fun sms(n: String, text: String) = "SMSTO:" + n.filter { it.isDigit() || it == '+' } + ":" + text
    fun event(title: String, dayIso: String, place: String): String {
        val d = dayIso.replace("-", "")
        return "BEGIN:VEVENT\nSUMMARY:$title\nDTSTART;VALUE=DATE:$d\n" + (if (place.isNotBlank()) "LOCATION:$place\n" else "") + "END:VEVENT"
    }
    fun web(url: String): String { val u = url.trim(); return if (u.contains("://")) u else "https://$u" }

    data class Parsed(val kind: String, val title: String, val details: List<Pair<String, String>>, val url: String? = null, val secret: String? = null)

    /** Qué es lo leído, sin abrir nada todavía. */
    fun parse(text: String): Parsed {
        val t = text.trim()
        return when {
            t.startsWith("WIFI:", true) -> {
                fun f(k: String) = Regex("""(?:^|;)$k:((?:\\.|[^;])*)""").find(t.substring(5))?.groupValues?.get(1)?.replace(Regex("""\\(.)"""), "$1").orEmpty()
                Parsed("Wi-Fi", f("S").ifBlank { "Red Wi-Fi" }, listOf("Seguridad" to f("T").ifBlank { "Abierta" }) + if (f("H") == "true") listOf("Oculta" to "Sí") else emptyList(), secret = f("P").ifBlank { null })
            }
            t.startsWith("BEGIN:VCARD", true) -> {
                fun f(k: String) = Regex("""(?m)^$k[^:\n]*:(.*)$""").find(t)?.groupValues?.get(1)?.trim().orEmpty()
                Parsed("Contacto", f("FN").ifBlank { f("N").replace(';', ' ').trim() }, listOf("Teléfono" to f("TEL"), "Correo" to f("EMAIL"), "Empresa" to f("ORG")).filter { it.second.isNotBlank() })
            }
            t.startsWith("BEGIN:VEVENT", true) -> {
                fun f(k: String) = Regex("""(?m)^$k[^:\n]*:(.*)$""").find(t)?.groupValues?.get(1)?.trim().orEmpty()
                Parsed("Evento", f("SUMMARY"), listOf("Fecha" to f("DTSTART"), "Lugar" to f("LOCATION")).filter { it.second.isNotBlank() })
            }
            t.startsWith("mailto:", true) -> Parsed("Correo", t.removePrefix("mailto:").substringBefore('?'), emptyList(), url = t)
            t.startsWith("tel:", true) -> Parsed("Teléfono", t.substring(4), emptyList(), url = t)
            t.startsWith("SMSTO:", true) -> t.substring(6).split(':', limit = 2).let { Parsed("SMS", it[0], listOf("Mensaje" to it.getOrElse(1) { "" })) }
            Regex("""^https?://\S+$""", RegexOption.IGNORE_CASE).matches(t) -> {
                val host = t.substringAfter("://").substringBefore('/').substringBefore('?')
                Parsed("Web", host, listOf("Dirección completa" to t) + if (!t.startsWith("https", true)) listOf("Aviso" to "No es una conexión segura (http)") else emptyList(), url = t)
            }
            t.all { it.isDigit() } && t.length in 8..14 -> Parsed("Código de barras", t, listOf("Tipo" to if (t.length == 13) "EAN-13" else if (t.length == 8) "EAN-8" else "Numérico"))
            else -> Parsed("Texto", t.take(60), if (t.length > 60) listOf("Texto completo" to t) else emptyList())
        }
    }
}

@Serializable
data class QrItem(
    val id: String, val text: String, val origin: String, val at: Long, val favorite: Boolean = false,
    /** Nombre puesto por la persona («Wi-Fi de casa»); vacío = se ve el contenido. (Revisión de Herramientas, 8-dic.) */
    val label: String = "",
    /** Formato leído (QR, EAN-13…) si se conoce, como en Android; vacío = QR. */
    val format: String = "",
)

/** Cámara y fotos para leer códigos, y compartir el QR como imagen. */
expect object QrDevice {
    /** Abre la cámara; [onResult] recibe el texto leído o null si se cancela o no hay permiso (con motivo). */
    fun scan(onResult: (String?, String?) -> Unit)
    /** Elegir una foto y buscar un QR en ella. */
    fun fromPhoto(onResult: (String?, String?) -> Unit)
    /** Compartir la matriz como imagen PNG. */
    fun shareImage(matrix: Array<BooleanArray>, fileName: String)
}

/** Portapapeles. */
expect object Clipboard {
    fun copy(text: String)
    /**
     * Datos sensibles (contraseñas, claves Wi-Fi, texto de un documento): solo en este iPhone (no pasan por el Portapapeles universal
     * al Mac o al iPad) y se borran solos a los [seconds] segundos (9-dic, 2.ª ronda; como `EXTRA_IS_SENSITIVE` de Android).
     */
    fun copySensitive(text: String, seconds: Int)
}
