package com.allthis.ios.data

/** Archivos de texto de cualquier época: extractos del banco, subtítulos… */
object TextBytes {
    /**
     * Bytes → texto: UTF-16 con su marca, UTF-8 (con o sin marca) o, si no es UTF-8 válido, Windows-1252 (lo habitual en la Norma 43
     * y en los CSV de muchos bancos españoles: «Ñ» y tildes en un solo byte).
     */
    fun decode(b: ByteArray): String {
        if (b.size >= 2 && b[0] == 0xFF.toByte() && b[1] == 0xFE.toByte()) return utf16(b, 2, littleEndian = true)
        if (b.size >= 2 && b[0] == 0xFE.toByte() && b[1] == 0xFF.toByte()) return utf16(b, 2, littleEndian = false)
        val start = if (b.size >= 3 && b[0] == 0xEF.toByte() && b[1] == 0xBB.toByte() && b[2] == 0xBF.toByte()) 3 else 0
        val utf8 = b.decodeToString(start, b.size)
        if ('\uFFFD' !in utf8) return utf8
        return cp1252(b, start)
    }

    private fun utf16(b: ByteArray, from: Int, littleEndian: Boolean): String {
        val n = (b.size - from) / 2
        val c = CharArray(n) { i ->
            val lo = b[from + 2 * i].toInt() and 0xff; val hi = b[from + 2 * i + 1].toInt() and 0xff
            (if (littleEndian) lo or (hi shl 8) else hi or (lo shl 8)).toChar()
        }
        return c.concatToString()
    }

    /** Caracteres 0x80–0x9F de Windows-1252 (€, comillas, guiones…); el resto es Latin-1. */
    private val cp1252High = "€\u0081‚ƒ„…†‡ˆ‰Š‹Œ\u008DŽ\u008F\u0090‘’“”•–—˜™š›œ\u009DžŸ"

    internal fun cp1252Char(v: Int): Char = if (v in 0x80..0x9F) cp1252High[v - 0x80] else v.toChar()

    internal fun cp1252(b: ByteArray, from: Int = 0, to: Int = b.size): String =
        CharArray(to - from) { i -> cp1252Char(b[from + i].toInt() and 0xff) }.concatToString()
}
