package com.allthis.ios.data

/**
 * Lo necesario para abrir en el iPhone una copia `.allthis` de Android, en Kotlin puro: así las pruebas de Windows comprueban
 * exactamente el mismo código que corre en el iPhone, comparándolo con las clases de Java que usa Android.
 *
 * - [Sha256] y [Pbkdf2]: PBKDF2-HMAC-SHA256 (clave de la contraseña de recuperación).
 * - [Aes] y [Gcm]: AES-256-GCM, solo para descifrar y comprobar la etiqueta.
 * - [SecureStreamReader]: el formato `ALLTHIS1` de `core-security/SecureStream.kt`.
 * - [Zip] e [Inflate]: leer el ZIP que hay dentro (entradas guardadas o comprimidas con deflate).
 */
class AndroidImportException(message: String) : Exception(message)

internal object Sha256 {
    private val K = ("428a2f98 71374491 b5c0fbcf e9b5dba5 3956c25b 59f111f1 923f82a4 ab1c5ed5 d807aa98 12835b01 243185be 550c7dc3 " +
        "72be5d74 80deb1fe 9bdc06a7 c19bf174 e49b69c1 efbe4786 0fc19dc6 240ca1cc 2de92c6f 4a7484aa 5cb0a9dc 76f988da 983e5152 a831c66d " +
        "b00327c8 bf597fc7 c6e00bf3 d5a79147 06ca6351 14292967 27b70a85 2e1b2138 4d2c6dfc 53380d13 650a7354 766a0abb 81c2c92e 92722c85 " +
        "a2bfe8a1 a81a664b c24b8b70 c76c51a3 d192e819 d6990624 f40e3585 106aa070 19a4c116 1e376c08 2748774c 34b0bcb5 391c0cb3 4ed8aa4a " +
        "5b9cca4f 682e6ff3 748f82ee 78a5636f 84c87814 8cc70208 90befffa a4506ceb bef9a3f7 c67178f2").split(' ').map { it.toLong(16).toInt() }.toIntArray()
    val IV = "6a09e667 bb67ae85 3c6ef372 a54ff53a 510e527f 9b05688c 1f83d9ab 5be0cd19".split(' ').map { it.toLong(16).toInt() }.toIntArray()

    /** Procesa un bloque de 16 palabras: [state] → [out] (pueden ser el mismo). [w] es un espacio de trabajo de 64 palabras. */
    fun compress(state: IntArray, block: IntArray, out: IntArray, w: IntArray) {
        for (i in 0 until 16) w[i] = block[i]
        for (i in 16 until 64) {
            val a = w[i - 15]; val b = w[i - 2]
            val s0 = a.rotateRight(7) xor a.rotateRight(18) xor (a ushr 3)
            val s1 = b.rotateRight(17) xor b.rotateRight(19) xor (b ushr 10)
            w[i] = w[i - 16] + s0 + w[i - 7] + s1
        }
        var a = state[0]; var b = state[1]; var c = state[2]; var d = state[3]
        var e = state[4]; var f = state[5]; var g = state[6]; var h = state[7]
        for (i in 0 until 64) {
            val t1 = h + (e.rotateRight(6) xor e.rotateRight(11) xor e.rotateRight(25)) + ((e and f) xor (e.inv() and g)) + K[i] + w[i]
            val t2 = (a.rotateRight(2) xor a.rotateRight(13) xor a.rotateRight(22)) + ((a and b) xor (a and c) xor (b and c))
            h = g; g = f; f = e; e = d + t1; d = c; c = b; b = a; a = t1 + t2
        }
        out[0] = state[0] + a; out[1] = state[1] + b; out[2] = state[2] + c; out[3] = state[3] + d
        out[4] = state[4] + e; out[5] = state[5] + f; out[6] = state[6] + g; out[7] = state[7] + h
    }

    /** Termina un hash que ya procesó [prefix] bytes (en [state]) con [msg] y su relleno. */
    fun finish(state: IntArray, msg: ByteArray, prefix: Long = 0): ByteArray {
        val total = prefix + msg.size
        val padded = ((msg.size + 9 + 63) / 64) * 64
        val buf = ByteArray(padded)
        msg.copyInto(buf)
        buf[msg.size] = 0x80.toByte()
        val bits = total * 8
        for (i in 0 until 8) buf[padded - 1 - i] = (bits ushr (8 * i)).toByte()
        val st = state.copyOf(); val block = IntArray(16); val w = IntArray(64)
        for (off in 0 until padded step 64) {
            for (i in 0 until 16) block[i] = int(buf, off + 4 * i)
            compress(st, block, st, w)
        }
        return bytes(st)
    }

    fun digest(msg: ByteArray): ByteArray = finish(IV, msg)

    fun int(b: ByteArray, o: Int) = ((b[o].toInt() and 0xff) shl 24) or ((b[o + 1].toInt() and 0xff) shl 16) or ((b[o + 2].toInt() and 0xff) shl 8) or (b[o + 3].toInt() and 0xff)
    fun bytes(words: IntArray): ByteArray = ByteArray(words.size * 4) { (words[it / 4] ushr (24 - 8 * (it % 4))).toByte() }
}

internal object Pbkdf2 {
    /** PBKDF2-HMAC-SHA256 con 32 bytes de salida (lo que usa `SecureStream.deriveKey`; la contraseña va en UTF-8 como en Java). */
    fun sha256(password: String, salt: ByteArray, iterations: Int): ByteArray {
        var key = password.encodeToByteArray()
        if (key.size > 64) key = Sha256.digest(key)
        fun padState(x: Int): IntArray {
            val blk = ByteArray(64) { i -> ((if (i < key.size) key[i].toInt() else 0) xor x).toByte() }
            val out = IntArray(8)
            Sha256.compress(Sha256.IV, IntArray(16) { Sha256.int(blk, 4 * it) }, out, IntArray(64))
            return out
        }
        val inner = padState(0x36); val outer = padState(0x5c)
        // U1 = HMAC(sal ‖ 00000001)
        val u1 = Sha256.finish(outer, Sha256.finish(inner, salt + byteArrayOf(0, 0, 0, 1), 64), 64)
        val u = IntArray(8) { Sha256.int(u1, 4 * it) }
        val t = u.copyOf()
        // Ui = HMAC(Ui-1): cada vuelta son dos bloques fijos (32 bytes de mensaje tras los 64 de la clave).
        val block = IntArray(16).also { it[8] = 0x80000000.toInt(); it[15] = (64 + 32) * 8 }
        val tmp = IntArray(8); val w = IntArray(64)
        for (n in 2..iterations) {
            for (i in 0 until 8) block[i] = u[i]
            Sha256.compress(inner, block, tmp, w)
            for (i in 0 until 8) block[i] = tmp[i]
            Sha256.compress(outer, block, u, w)
            for (i in 0 until 8) t[i] = t[i] xor u[i]
        }
        return Sha256.bytes(t)
    }
}

/** AES-256 (14 rondas) o AES-128 (10 rondas, el del emparejamiento de ADB), solo cifrado de bloques (GCM lo usa también para descifrar). */
internal class Aes(key: ByteArray) {
    private val nk = key.size / 4
    private val rounds = nk + 6
    private val rk = IntArray(4 * (rounds + 1))

    init {
        require(key.size == 32 || key.size == 16)
        for (i in 0 until nk) rk[i] = Sha256.int(key, 4 * i)
        var rcon = 1
        for (i in nk until rk.size) {
            var t = rk[i - 1]
            if (i % nk == 0) { t = subWord(t.rotateLeft(8)) xor (rcon shl 24); rcon = xt(rcon) }
            else if (nk > 6 && i % nk == 4) t = subWord(t)
            rk[i] = rk[i - nk] xor t
        }
    }

    private fun subWord(w: Int) = (SBOX[(w ushr 24) and 0xff] shl 24) or (SBOX[(w ushr 16) and 0xff] shl 16) or (SBOX[(w ushr 8) and 0xff] shl 8) or SBOX[w and 0xff]

    fun encrypt(input: ByteArray, out: ByteArray) {
        val s = IntArray(16) { input[it].toInt() and 0xff }
        val t = IntArray(16)
        addKey(s, 0)
        for (round in 1..rounds) {
            for (i in 0 until 16) s[i] = SBOX[s[i]]
            for (c in 0 until 4) for (r in 0 until 4) t[4 * c + r] = s[4 * ((c + r) % 4) + r]
            if (round < rounds) for (c in 0 until 4) {
                val a0 = t[4 * c]; val a1 = t[4 * c + 1]; val a2 = t[4 * c + 2]; val a3 = t[4 * c + 3]
                s[4 * c] = xt(a0) xor xt(a1) xor a1 xor a2 xor a3
                s[4 * c + 1] = a0 xor xt(a1) xor xt(a2) xor a2 xor a3
                s[4 * c + 2] = a0 xor a1 xor xt(a2) xor xt(a3) xor a3
                s[4 * c + 3] = xt(a0) xor a0 xor a1 xor a2 xor xt(a3)
            } else t.copyInto(s)
            addKey(s, round)
        }
        for (i in 0 until 16) out[i] = s[i].toByte()
    }

    private fun addKey(s: IntArray, round: Int) {
        for (c in 0 until 4) {
            val w = rk[4 * round + c]
            s[4 * c] = s[4 * c] xor ((w ushr 24) and 0xff); s[4 * c + 1] = s[4 * c + 1] xor ((w ushr 16) and 0xff)
            s[4 * c + 2] = s[4 * c + 2] xor ((w ushr 8) and 0xff); s[4 * c + 3] = s[4 * c + 3] xor (w and 0xff)
        }
    }

    companion object {
        private fun xt(x: Int) = ((x shl 1) xor (if (x and 0x80 != 0) 0x1b else 0)) and 0xff
        private fun rotl8(x: Int, s: Int) = ((x shl s) or (x ushr (8 - s))) and 0xff
        val SBOX = IntArray(256).also { box ->
            var p = 1; var q = 1
            do {
                p = (p xor (p shl 1) xor (if (p and 0x80 != 0) 0x1b else 0)) and 0xff
                q = q xor (q shl 1); q = q xor (q shl 2); q = q xor (q shl 4); q = q and 0xff
                if (q and 0x80 != 0) q = q xor 0x09
                box[p] = (q xor rotl8(q, 1) xor rotl8(q, 2) xor rotl8(q, 3) xor rotl8(q, 4) xor 0x63) and 0xff
            } while (p != 1)
            box[0] = 0x63
        }
    }
}

internal object Gcm {
    /** Cifra y añade la etiqueta de 16 bytes (lo inverso de [decrypt]). */
    fun encrypt(aes: Aes, nonce: ByteArray, aad: ByteArray, plain: ByteArray): ByteArray {
        require(nonce.size == 12)
        val j0 = nonce + byteArrayOf(0, 0, 0, 1)
        val ct = ctr(aes, j0, plain, plain.size)
        return ct + tag(aes, j0, aad, ct, ct.size)
    }

    /** Descifra [ct] (texto cifrado seguido de la etiqueta de 16 bytes). null si la etiqueta no coincide. */
    fun decrypt(aes: Aes, nonce: ByteArray, aad: ByteArray, ct: ByteArray): ByteArray? {
        require(nonce.size == 12 && ct.size >= 16)
        val n = ct.size - 16
        val j0 = nonce + byteArrayOf(0, 0, 0, 1)
        val expected = tag(aes, j0, aad, ct, n)
        var diff = 0
        for (i in 0 until 16) diff = diff or (expected[i].toInt() xor ct[n + i].toInt())
        if (diff != 0) return null
        return ctr(aes, j0, ct, n)
    }

    /** Etiqueta: GHASH(datos asociados, texto cifrado, longitudes) XOR AES(J0). */
    private fun tag(aes: Aes, j0: ByteArray, aad: ByteArray, ct: ByteArray, n: Int): ByteArray {
        val h = ByteArray(16).also { aes.encrypt(ByteArray(16), it) }
        val hHi = long(h, 0); val hLo = long(h, 8)
        var yHi = 0L; var yLo = 0L
        fun ghash(data: ByteArray, len: Int) {
            var off = 0
            val blk = ByteArray(16)
            while (off < len) {
                val k = minOf(16, len - off)
                blk.fill(0); data.copyInto(blk, 0, off, off + k)
                yHi = yHi xor long(blk, 0); yLo = yLo xor long(blk, 8)
                // Producto en GF(2^128) (orden de bits de GCM).
                var zHi = 0L; var zLo = 0L; var vHi = hHi; var vLo = hLo
                for (i in 0 until 128) {
                    val bit = if (i < 64) (yHi ushr (63 - i)) and 1L else (yLo ushr (127 - i)) and 1L
                    if (bit != 0L) { zHi = zHi xor vHi; zLo = zLo xor vLo }
                    val lsb = vLo and 1L
                    vLo = (vLo ushr 1) or (vHi shl 63); vHi = vHi ushr 1
                    if (lsb != 0L) vHi = vHi xor (0xE1L shl 56)
                }
                yHi = zHi; yLo = zLo
                off += 16
            }
        }
        ghash(aad, aad.size)
        ghash(ct, n)
        val lens = ByteArray(16)
        putLong(lens, 0, aad.size.toLong() * 8); putLong(lens, 8, n.toLong() * 8)
        ghash(lens, 16)
        val ek = ByteArray(16).also { aes.encrypt(j0, it) }
        val s = ByteArray(16); putLong(s, 0, yHi); putLong(s, 8, yLo)
        return ByteArray(16) { (s[it].toInt() xor ek[it].toInt()).toByte() }
    }

    /** Modo contador desde J0 + 1 sobre los [n] primeros bytes de [data]. */
    private fun ctr(aes: Aes, j0: ByteArray, data: ByteArray, n: Int): ByteArray {
        val out = ByteArray(n)
        val ctr = j0.copyOf(); val ks = ByteArray(16)
        var counter = 1
        var off = 0
        while (off < n) {
            counter++
            ctr[12] = (counter ushr 24).toByte(); ctr[13] = (counter ushr 16).toByte(); ctr[14] = (counter ushr 8).toByte(); ctr[15] = counter.toByte()
            aes.encrypt(ctr, ks)
            val k = minOf(16, n - off)
            for (i in 0 until k) out[off + i] = (data[off + i].toInt() xor ks[i].toInt()).toByte()
            off += 16
        }
        return out
    }

    private fun long(b: ByteArray, o: Int): Long { var v = 0L; for (i in 0 until 8) v = (v shl 8) or (b[o + i].toLong() and 0xff); return v }
    private fun putLong(b: ByteArray, o: Int, v: Long) { for (i in 0 until 8) b[o + i] = (v ushr (56 - 8 * i)).toByte() }
}

/** Formato `ALLTHIS1` de Android (`SecureStream`): cabecera de 38 bytes y bloques AES-GCM de hasta 64 KB. */
object SecureStreamReader {
    private const val HEADER = 38
    private val MAGIC = "ALLTHIS1".encodeToByteArray()

    fun isAllThis(bytes: ByteArray) = bytes.size >= HEADER && bytes.copyOfRange(0, 8).contentEquals(MAGIC)

    fun decrypt(bytes: ByteArray, password: String): ByteArray {
        if (!isAllThis(bytes)) throw AndroidImportException("Ese archivo no es una copia .allthis de AllThis para Android.")
        if (bytes[8].toInt() != 1) throw AndroidImportException("La copia es de una versión más nueva de AllThis.")
        if (bytes[9].toInt() != 1) throw AndroidImportException("Esta copia no usa contraseña (es una copia interna del teléfono).")
        val header = bytes.copyOfRange(0, HEADER)
        val iterations = Sha256.int(bytes, 10)
        if (iterations !in 1..10_000_000) throw AndroidImportException("La copia está dañada.")
        val salt = bytes.copyOfRange(14, 30)
        val prefix = bytes.copyOfRange(30, 38)
        val aes = Aes(Pbkdf2.sha256(password, salt, iterations))
        val out = ArrayList<ByteArray>()
        var pos = HEADER
        var counter = 0
        while (true) {
            if (pos + 5 > bytes.size) throw AndroidImportException("La copia está incompleta.")
            val flag = bytes[pos].toInt()
            val len = Sha256.int(bytes, pos + 1)
            if (flag !in 0..1 || len < 16 || len > 64 * 1024 + 16) throw AndroidImportException("La copia está dañada.")
            pos += 5
            if (pos + len > bytes.size) throw AndroidImportException("La copia está incompleta.")
            val last = flag == 1
            val nonce = prefix + byteArrayOf((counter ushr 24).toByte(), (counter ushr 16).toByte(), (counter ushr 8).toByte(), counter.toByte())
            val aad = header + byteArrayOf((counter ushr 24).toByte(), (counter ushr 16).toByte(), (counter ushr 8).toByte(), counter.toByte(), if (last) 1 else 0)
            val plain = Gcm.decrypt(aes, nonce, aad, bytes.copyOfRange(pos, pos + len))
                ?: throw AndroidImportException(if (counter == 0) "Contraseña incorrecta o copia dañada." else "La copia está dañada.")
            out += plain
            pos += len; counter++
            if (last) {
                if (pos != bytes.size) throw AndroidImportException("La copia está dañada (datos de más al final).")
                break
            }
        }
        val all = ByteArray(out.sumOf { it.size })
        var o = 0
        for (p in out) { p.copyInto(all, o); o += p.size }
        return all
    }
}

/** Lector de ZIP por el directorio central (Java escribe los tamaños al final de cada entrada). */
object Zip {
    class Entry(val name: String, internal val method: Int, internal val offset: Int, internal val compressed: Int, val size: Int)

    fun entries(z: ByteArray): List<Entry> {
        var eocd = -1
        var i = z.size - 22
        while (i >= maxOf(0, z.size - 22 - 65535)) { if (le32(z, i) == 0x06054b50) { eocd = i; break }; i-- }
        if (eocd < 0) throw AndroidImportException("La copia no tiene un ZIP válido dentro.")
        val count = le16(z, eocd + 10)
        var p = le32(z, eocd + 16)
        val out = ArrayList<Entry>(count)
        repeat(count) {
            if (p + 46 > z.size || le32(z, p) != 0x02014b50) throw AndroidImportException("El índice del ZIP está dañado.")
            val method = le16(z, p + 10)
            val csize = le32(z, p + 20); val usize = le32(z, p + 24)
            val nl = le16(z, p + 28); val el = le16(z, p + 30); val cl = le16(z, p + 32)
            val local = le32(z, p + 42)
            val name = z.decodeToString(p + 46, p + 46 + nl)
            out += Entry(name, method, local, csize, usize)
            p += 46 + nl + el + cl
        }
        return out
    }

    fun read(z: ByteArray, e: Entry): ByteArray {
        val p = e.offset
        if (p + 30 > z.size || le32(z, p) != 0x04034b50) throw AndroidImportException("Una entrada del ZIP está dañada.")
        val start = p + 30 + le16(z, p + 26) + le16(z, p + 28)
        if (start + e.compressed > z.size) throw AndroidImportException("Una entrada del ZIP está incompleta.")
        return when (e.method) {
            0 -> z.copyOfRange(start, start + e.compressed)
            8 -> Inflate(z, start, start + e.compressed, e.size).run()
            else -> throw AndroidImportException("La copia usa una compresión desconocida.")
        }
    }

    /**
     * Una entrada guardada aún comprimida, sin el resto del ZIP (para no retener el archivo entero en memoria).
     * [open] la descomprime cuando hace falta.
     */
    class Packed internal constructor(private val data: ByteArray, private val method: Int, val size: Int) {
        val compressedSize: Int get() = data.size
        fun open(): ByteArray = when (method) {
            0 -> data.copyOf()
            8 -> Inflate(data, 0, data.size, size).run()
            else -> throw AndroidImportException("La copia usa una compresión desconocida.")
        }
    }

    fun pack(z: ByteArray, e: Entry): Packed {
        val p = e.offset
        if (p + 30 > z.size || le32(z, p) != 0x04034b50) throw AndroidImportException("Una entrada del ZIP está dañada.")
        val start = p + 30 + le16(z, p + 26) + le16(z, p + 28)
        if (start + e.compressed > z.size) throw AndroidImportException("Una entrada del ZIP está incompleta.")
        return Packed(z.copyOfRange(start, start + e.compressed), e.method, e.size)
    }

    private fun le16(b: ByteArray, o: Int) = (b[o].toInt() and 0xff) or ((b[o + 1].toInt() and 0xff) shl 8)
    private fun le32(b: ByteArray, o: Int) = le16(b, o) or (le16(b, o + 2) shl 16)
}

/** Descompresor deflate (RFC 1951), siguiendo la estructura de `puff.c` de zlib. */
internal class Inflate(private val src: ByteArray, private var pos: Int, private val end: Int, size: Int) {
    // Deflate no pasa de 1032 bytes por cada uno: un tamaño mayor es de un archivo dañado o preparado, y reservarlo cerraría la app.
    // Tampoco se abre en memoria nada de más de 512 MB: los archivos grandes de una copia van por BackupStream, a trozos.
    private val out = ByteArray(if (size in 0..minOf((end - pos + 1) * 1032L, 512L shl 20).toInt()) size else throw AndroidImportException("Una entrada del ZIP no tiene el tamaño esperado."))
    private var n = 0
    private var bitBuf = 0
    private var bitCnt = 0

    private class Huffman(val count: IntArray = IntArray(16), val symbol: IntArray)

    private fun bits(need: Int): Int {
        var v = bitBuf
        while (bitCnt < need) {
            if (pos >= end) throw AndroidImportException("Una entrada del ZIP está incompleta.")
            v = v or ((src[pos++].toInt() and 0xff) shl bitCnt)
            bitCnt += 8
        }
        bitBuf = v ushr need
        bitCnt -= need
        return v and ((1 shl need) - 1)
    }

    private fun put(b: Byte) { if (n >= out.size) throw AndroidImportException("Una entrada del ZIP no tiene el tamaño esperado."); out[n++] = b }

    fun run(): ByteArray {
        do {
            val last = bits(1)
            when (bits(2)) {
                0 -> stored()
                1 -> codes(FIXED_LEN, FIXED_DIST)
                2 -> dynamic()
                else -> throw AndroidImportException("Una entrada del ZIP está dañada.")
            }
        } while (last == 0)
        if (n != out.size) throw AndroidImportException("Una entrada del ZIP no tiene el tamaño esperado.")
        return out
    }

    private fun stored() {
        bitBuf = 0; bitCnt = 0
        if (pos + 4 > end) throw AndroidImportException("Una entrada del ZIP está incompleta.")
        val len = (src[pos].toInt() and 0xff) or ((src[pos + 1].toInt() and 0xff) shl 8)
        val nlen = (src[pos + 2].toInt() and 0xff) or ((src[pos + 3].toInt() and 0xff) shl 8)
        if (len != (nlen.inv() and 0xffff)) throw AndroidImportException("Una entrada del ZIP está dañada.")
        pos += 4
        if (pos + len > end) throw AndroidImportException("Una entrada del ZIP está incompleta.")
        for (i in 0 until len) put(src[pos + i])
        pos += len
    }

    private fun decode(h: Huffman): Int {
        var code = 0; var first = 0; var index = 0
        for (len in 1..15) {
            code = code or bits(1)
            val count = h.count[len]
            if (code - count < first) return h.symbol[index + (code - first)]
            index += count; first += count
            first = first shl 1; code = code shl 1
        }
        throw AndroidImportException("Una entrada del ZIP está dañada.")
    }

    private fun codes(lencode: Huffman, distcode: Huffman) {
        while (true) {
            var symbol = decode(lencode)
            if (symbol < 256) put(symbol.toByte())
            else if (symbol == 256) return
            else {
                symbol -= 257
                if (symbol >= 29) throw AndroidImportException("Una entrada del ZIP está dañada.")
                val len = LBASE[symbol] + bits(LEXT[symbol])
                val ds = decode(distcode)
                if (ds >= 30) throw AndroidImportException("Una entrada del ZIP está dañada.")
                val dist = DBASE[ds] + bits(DEXT[ds])
                if (dist > n) throw AndroidImportException("Una entrada del ZIP está dañada.")
                for (i in 0 until len) put(out[n - dist])
            }
        }
    }

    private fun dynamic() {
        val nlen = bits(5) + 257; val ndist = bits(5) + 1; val ncode = bits(4) + 4
        val lengths = IntArray(320)
        for (i in 0 until ncode) lengths[ORDER[i]] = bits(3)
        val lencode = build(lengths, 19)
        var idx = 0
        while (idx < nlen + ndist) {
            var symbol = decode(lencode)
            if (symbol < 16) lengths[idx++] = symbol
            else {
                var len = 0
                when (symbol) {
                    16 -> { if (idx == 0) throw AndroidImportException("Una entrada del ZIP está dañada."); len = lengths[idx - 1]; symbol = 3 + bits(2) }
                    17 -> symbol = 3 + bits(3)
                    else -> symbol = 11 + bits(7)
                }
                if (idx + symbol > nlen + ndist) throw AndroidImportException("Una entrada del ZIP está dañada.")
                repeat(symbol) { lengths[idx++] = len }
            }
        }
        codes(build(lengths.copyOfRange(0, nlen), nlen), build(lengths.copyOfRange(nlen, nlen + ndist), ndist))
    }

    companion object {
        private val ORDER = intArrayOf(16, 17, 18, 0, 8, 7, 9, 6, 10, 5, 11, 4, 12, 3, 13, 2, 14, 1, 15)
        private val LBASE = intArrayOf(3, 4, 5, 6, 7, 8, 9, 10, 11, 13, 15, 17, 19, 23, 27, 31, 35, 43, 51, 59, 67, 83, 99, 115, 131, 163, 195, 227, 258)
        private val LEXT = intArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 2, 2, 3, 3, 3, 3, 4, 4, 4, 4, 5, 5, 5, 5, 0)
        private val DBASE = intArrayOf(1, 2, 3, 4, 5, 7, 9, 13, 17, 25, 33, 49, 65, 97, 129, 193, 257, 385, 513, 769, 1025, 1537, 2049, 3073, 4097, 6145, 8193, 12289, 16385, 24577)
        private val DEXT = intArrayOf(0, 0, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 7, 8, 8, 9, 9, 10, 10, 11, 11, 12, 12, 13, 13)

        private fun build(lengths: IntArray, n: Int): Huffman {
            val h = Huffman(symbol = IntArray(n))
            for (s in 0 until n) h.count[lengths[s]]++
            val offs = IntArray(16)
            for (len in 1 until 15) offs[len + 1] = offs[len] + h.count[len]
            h.count[0] = 0
            for (s in 0 until n) if (lengths[s] != 0) h.symbol[offs[lengths[s]]++] = s
            return h
        }

        private val FIXED_LEN = build(IntArray(288) { when { it < 144 -> 8; it < 256 -> 9; it < 280 -> 7; else -> 8 } }, 288)
        private val FIXED_DIST = build(IntArray(30) { 5 }, 30)
    }
}

/**
 * Cifrar con el mismo formato `ALLTHIS1` (copias del iPhone: «Exportar copia cifrada» y las que se suben a Google Drive).
 * [random] da bytes aleatorios seguros. El resultado se escribe en un único bloque de memoria, sin copias intermedias del total,
 * para que una copia con archivos no necesite el triple de memoria.
 */
object SecureStreamWriter {
    private const val CHUNK = 64 * 1024
    fun encrypt(plain: ByteArray, password: String, random: (Int) -> ByteArray, iterations: Int = 600_000): ByteArray {
        val salt = random(16); val prefix = random(8)
        val header = "ALLTHIS1".encodeToByteArray() + byteArrayOf(1, 1) + be32(iterations) + salt + prefix
        val aes = Aes(Pbkdf2.sha256(password, salt, iterations))
        val chunks = if (plain.isEmpty()) 1 else (plain.size + CHUNK - 1) / CHUNK
        // Cada trozo: marca (1) + longitud (4) + texto cifrado + etiqueta GCM (16).
        val all = ByteArray(header.size + plain.size + chunks * (1 + 4 + 16))
        header.copyInto(all)
        var o = header.size
        for (i in 0 until chunks) {
            val last = i == chunks - 1
            val from = i * CHUNK
            val part = plain.copyOfRange(from, minOf(plain.size, from + CHUNK))
            val ct = Gcm.encrypt(aes, prefix + be32(i), header + be32(i) + byteArrayOf(if (last) 1 else 0), part)
            all[o] = if (last) 1 else 0
            be32(ct.size).copyInto(all, o + 1)
            ct.copyInto(all, o + 5)
            o += 5 + ct.size
        }
        return all
    }
    private fun be32(v: Int) = byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())
}
