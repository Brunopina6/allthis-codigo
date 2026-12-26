package com.allthis.ios.data

import kotlinx.serialization.json.Json

// Copia por bloques (10-dic, plan 3.4 «Copia automática y carpeta»). La copia de Ajustes ([IPhoneBackup]) se prepara entera en
// memoria y por eso tiene un tope de 150 MB de archivos. Aquí se escribe y se lee a trozos: el ZIP va saliendo archivo a archivo, se
// cifra en bloques de 64 KB y se guarda en disco según sale, así que el tope lo pone el espacio libre (y el formato ZIP, 4 GB).
// El resultado es **el mismo archivo** que el de Ajustes (mismo formato `ALLTHIS1`, mismo ZIP, mismo manifiesto): lo abre
// cualquier AllThis para iPhone, también «Importar copia» si cabe en memoria. Lo comprueba PlanCopiasTest.

/** CRC-32 a trozos (el mismo polinomio que [ZipWriter]). */
internal class Crc32 {
    private var c = -1
    fun update(b: ByteArray, off: Int = 0, len: Int = b.size - off) {
        var x = c
        for (i in off until off + len) x = TABLE[(x xor b[i].toInt()) and 0xff] xor (x ushr 8)
        c = x
    }
    fun value(): Int = c.inv()

    companion object {
        private val TABLE = IntArray(256) { n -> var c = n; repeat(8) { c = if (c and 1 != 0) (c ushr 1) xor 0xEDB88320.toInt() else c ushr 1 }; c }
    }
}

/**
 * Cifrado por bloques con los **mismos bytes** que [SecureStreamWriter.encrypt]: cabecera `ALLTHIS1`, PBKDF2 y AES-256-GCM en trozos
 * de 64 KB, con la marca de «último trozo». Se guarda como mucho un trozo en memoria. [out] recibe los bytes cifrados según salen;
 * si devuelve false (disco lleno, iPhone bloqueado…), se para todo.
 */
internal class SecureStreamEncryptor(
    password: String, random: (Int) -> ByteArray, iterations: Int, private val out: (ByteArray) -> Boolean,
) {
    private val prefix: ByteArray
    private val header: ByteArray
    private val aes: Aes
    private val buf = ByteArray(CHUNK)
    private var used = 0
    private var index = 0
    var failed = false; private set
    /** Bytes cifrados entregados a [out]. */
    var written = 0L; private set

    init {
        val salt = random(16); prefix = random(8)
        header = "ALLTHIS1".encodeToByteArray() + byteArrayOf(1, 1) + be32(iterations) + salt + prefix
        aes = Aes(Pbkdf2.sha256(password, salt, iterations))
        emit(header)
    }

    fun write(b: ByteArray, off: Int = 0, len: Int = b.size - off): Boolean {
        var i = off
        val end = off + len
        while (i < end) {
            // Un trozo lleno solo sale cuando llega más: así el último trozo (con su marca) siempre es el que queda al terminar.
            if (used == CHUNK && !chunk(last = false)) return false
            val n = minOf(CHUNK - used, end - i)
            b.copyInto(buf, used, i, i + n)
            used += n; i += n
        }
        return !failed
    }

    /** Cierra la copia con el último trozo (vacío si no hubo nada, como [SecureStreamWriter.encrypt]). */
    fun finish(): Boolean = chunk(last = true)

    private fun chunk(last: Boolean): Boolean {
        val part = buf.copyOf(used)
        val ct = Gcm.encrypt(aes, prefix + be32(index), header + be32(index) + byteArrayOf(if (last) 1 else 0), part)
        val block = ByteArray(5 + ct.size)
        block[0] = if (last) 1 else 0
        be32(ct.size).copyInto(block, 1)
        ct.copyInto(block, 5)
        index++; used = 0
        return emit(block)
    }

    private fun emit(b: ByteArray): Boolean {
        if (failed) return false
        if (!out(b)) { failed = true; return false }
        written += b.size
        return true
    }

    companion object {
        internal const val CHUNK = 64 * 1024
        private fun be32(v: Int) = byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())
    }
}

/** Descifrado por bloques de una copia `ALLTHIS1` que está en disco: lo mismo que [SecureStreamReader.decrypt], sin cargarla entera. */
internal object SecureStreamDecryptor {
    private const val HEADER = 38

    /**
     * [read] lee [len] bytes desde una posición del archivo cifrado (de [total] bytes); [out] recibe el texto en claro por trozos.
     * Devuelve los bytes en claro. Lanza [AndroidImportException] con el motivo si la contraseña no vale o algo no cuadra.
     */
    fun decrypt(total: Long, read: (Long, Int) -> ByteArray?, password: String, out: (ByteArray) -> Boolean, alive: () -> Boolean = { true }): Long {
        val head = read(0, HEADER) ?: throw AndroidImportException("No se pudo leer la copia.")
        if (!SecureStreamReader.isAllThis(head)) throw AndroidImportException("Ese archivo no es una copia .allthis de AllThis.")
        if (head[8].toInt() != 1) throw AndroidImportException("La copia es de una versión más nueva de AllThis.")
        if (head[9].toInt() != 1) throw AndroidImportException("Esta copia no usa contraseña (es una copia interna del teléfono).")
        val iterations = Sha256.int(head, 10)
        if (iterations !in 1..10_000_000) throw AndroidImportException("La copia está dañada.")
        val salt = head.copyOfRange(14, 30)
        val prefix = head.copyOfRange(30, 38)
        val aes = Aes(Pbkdf2.sha256(password, salt, iterations))
        var pos = HEADER.toLong()
        var counter = 0
        var plain = 0L
        while (true) {
            if (!alive()) throw AndroidImportException("Se ha parado a mitad (el iPhone se bloqueó o salió de la app). No se ha cambiado nada.")
            val lenHead = if (pos + 5 <= total) read(pos, 5) else null
            if (lenHead == null || lenHead.size < 5) throw AndroidImportException("La copia está incompleta.")
            val flag = lenHead[0].toInt()
            val len = Sha256.int(lenHead, 1)
            if (flag !in 0..1 || len < 16 || len > SecureStreamEncryptor.CHUNK + 16) throw AndroidImportException("La copia está dañada.")
            pos += 5
            if (pos + len > total) throw AndroidImportException("La copia está incompleta.")
            val ct = read(pos, len)?.takeIf { it.size == len } ?: throw AndroidImportException("No se pudo leer la copia.")
            val last = flag == 1
            val c = byteArrayOf((counter ushr 24).toByte(), (counter ushr 16).toByte(), (counter ushr 8).toByte(), counter.toByte())
            val part = Gcm.decrypt(aes, prefix + c, head + c + byteArrayOf(if (last) 1 else 0), ct)
                ?: throw AndroidImportException(if (counter == 0) "Contraseña incorrecta o copia dañada." else "La copia está dañada.")
            if (part.isNotEmpty() && !out(part)) throw AndroidImportException("No se pudo escribir en el iPhone (¿falta espacio?). No se ha cambiado nada.")
            plain += part.size
            pos += len; counter++
            if (last) {
                if (pos != total) throw AndroidImportException("La copia está dañada (datos de más al final).")
                return plain
            }
        }
    }
}

/**
 * ZIP sin comprimir escrito por trozos, con el mismo formato exacto que [ZipWriter] (lo lee [Zip] y [ZipFileReader]). Las posiciones
 * van en `Long`; el formato ZIP clásico guarda tamaños y posiciones en 32 bits, así que el total tiene que quedarse por debajo de 4 GB.
 */
internal class ZipStreamWriter(private val out: (ByteArray) -> Boolean) {
    private class Central(val name: ByteArray, val crc: Int, val size: Long, val offset: Long)
    private val central = ArrayList<Central>()
    /** Bytes del ZIP ya entregados. */
    var position = 0L; private set

    /**
     * Una entrada de [size] bytes con su [crc] (ya calculados). [body] escribe exactamente esos bytes con la función que recibe y
     * devuelve false si algo falla. Devuelve false si no se pudo escribir.
     */
    fun entry(name: String, crc: Int, size: Long, body: ((ByteArray) -> Boolean) -> Boolean): Boolean {
        val n = name.encodeToByteArray()
        if (position + 30 + n.size + size > MAX) throw IllegalStateException("La copia pasaría de 4 GB.")
        val offset = position
        val h = Le()
        h.i32(0x04034b50); h.i16(20); h.i16(0x0800); h.i16(0); h.i16(0); h.i16(0x21)
        h.i32(crc); h.i32(size.toInt()); h.i32(size.toInt()); h.i16(n.size); h.i16(0)
        if (!put(h.bytes() + n)) return false
        val start = position
        if (!body(::put)) return false
        if (position - start != size) throw IllegalStateException("El archivo cambió mientras se copiaba.")
        central += Central(n, crc, size, offset)
        return true
    }

    fun finish(): Boolean {
        val start = position
        for (e in central) {
            val h = Le()
            h.i32(0x02014b50); h.i16(20); h.i16(20); h.i16(0x0800); h.i16(0); h.i16(0); h.i16(0x21)
            h.i32(e.crc); h.i32(e.size.toInt()); h.i32(e.size.toInt()); h.i16(e.name.size); h.i16(0); h.i16(0); h.i16(0); h.i16(0); h.i32(0); h.i32(e.offset.toInt())
            if (!put(h.bytes() + e.name)) return false
        }
        val size = position - start
        if (central.size > 0xffff || position > MAX) throw IllegalStateException("La copia tiene demasiados archivos.")
        val h = Le()
        h.i32(0x06054b50); h.i16(0); h.i16(0); h.i16(central.size); h.i16(central.size); h.i32(size.toInt()); h.i32(start.toInt()); h.i16(0)
        return put(h.bytes())
    }

    private fun put(b: ByteArray): Boolean { if (!out(b)) return false; position += b.size; return true }

    private class Le {
        private val b = ArrayList<Byte>(64)
        fun i16(v: Int) { b += v.toByte(); b += (v ushr 8).toByte() }
        fun i32(v: Int) { i16(v and 0xffff); i16(v ushr 16) }
        fun bytes() = b.toByteArray()
    }

    companion object { internal const val MAX = 0xFFFF_FFF0L }
}

/** Lector de ZIP por posiciones (el archivo está en disco y puede pasar de 2 GB). Solo lo que escriben AllThis y Java. */
internal class ZipFileReader(private val size: Long, private val readAt: (Long, Int) -> ByteArray?) {
    class Entry(val name: String, val method: Int, val headerOffset: Long, val compressed: Long, val size: Long, val crc: Int)

    private fun bytes(pos: Long, len: Int): ByteArray =
        readAt(pos, len)?.takeIf { it.size == len } ?: throw AndroidImportException("La copia está incompleta.")

    fun entries(): List<Entry> {
        val tail = minOf(size, 22L + 65_535)
        val t = bytes(size - tail, tail.toInt())
        var eocd = -1
        var i = t.size - 22
        while (i >= 0) { if (le32(t, i) == 0x06054b50L) { eocd = i; break }; i-- }
        if (eocd < 0) throw AndroidImportException("La copia no tiene un ZIP válido dentro.")
        val count = le16(t, eocd + 10)
        val cdSize = le32(t, eocd + 12)
        val cdStart = le32(t, eocd + 16)
        if (cdStart + cdSize > size || cdSize > 64L * 1024 * 1024) throw AndroidImportException("El índice del ZIP está dañado.")
        val cd = bytes(cdStart, cdSize.toInt())
        var p = 0
        val out = ArrayList<Entry>(count)
        repeat(count) {
            if (p + 46 > cd.size || le32(cd, p) != 0x02014b50L) throw AndroidImportException("El índice del ZIP está dañado.")
            val method = le16(cd, p + 10)
            val csize = le32(cd, p + 20); val usize = le32(cd, p + 24)
            val nl = le16(cd, p + 28); val el = le16(cd, p + 30); val cl = le16(cd, p + 32)
            val local = le32(cd, p + 42)
            if (p + 46 + nl > cd.size) throw AndroidImportException("El índice del ZIP está dañado.")
            out += Entry(cd.decodeToString(p + 46, p + 46 + nl), method, local, csize, usize, le32(cd, p + 16).toInt())
            p += 46 + nl + el + cl
        }
        return out
    }

    /** Dónde empiezan los datos de [e]. */
    fun dataStart(e: Entry): Long {
        val h = bytes(e.headerOffset, 30)
        if (le32(h, 0) != 0x04034b50L) throw AndroidImportException("Una entrada del ZIP está dañada.")
        val start = e.headerOffset + 30 + le16(h, 26) + le16(h, 28)
        if (start + e.compressed > size) throw AndroidImportException("Una entrada del ZIP está incompleta.")
        return start
    }

    /**
     * Entrega el contenido de [e] por trozos de 1 MB a [out]. Las entradas comprimidas (deflate, las de Java) se descomprimen en
     * memoria, así que solo se aceptan hasta [maxInflate] bytes.
     */
    fun copy(e: Entry, out: (ByteArray) -> Boolean, maxInflate: Long = MAX_INFLATE): Boolean {
        val start = dataStart(e)
        when (e.method) {
            0 -> {
                var done = 0L
                while (done < e.compressed) {
                    val n = minOf(CHUNK.toLong(), e.compressed - done).toInt()
                    if (!out(bytes(start + done, n))) return false
                    done += n
                }
                return true
            }
            8 -> {
                if (e.size > maxInflate || e.compressed > maxInflate) throw AndroidImportException("Un archivo comprimido del ZIP es demasiado grande para abrirlo aquí.")
                val src = bytes(start, e.compressed.toInt())
                return out(Inflate(src, 0, src.size, e.size.toInt()).run())
            }
            else -> throw AndroidImportException("El ZIP usa una compresión desconocida.")
        }
    }

    /** El contenido entero de una entrada pequeña (los datos y el manifiesto). */
    fun readSmall(e: Entry, max: Long = 256L * 1024 * 1024): ByteArray {
        if (e.size > max) throw AndroidImportException("Una entrada del ZIP es demasiado grande.")
        val parts = ArrayList<ByteArray>()
        copy(e, { parts += it; true })
        val all = ByteArray(parts.sumOf { it.size })
        var o = 0
        for (p in parts) { p.copyInto(all, o); o += p.size }
        return all
    }

    private fun le16(b: ByteArray, o: Int) = (b[o].toInt() and 0xff) or ((b[o + 1].toInt() and 0xff) shl 8)
    private fun le32(b: ByteArray, o: Int): Long = (le16(b, o).toLong()) or (le16(b, o + 2).toLong() shl 16)

    companion object {
        internal const val CHUNK = 1 shl 20
        internal const val MAX_INFLATE = 200L * 1024 * 1024
    }
}

/**
 * Copia completa del iPhone escrita y leída por bloques. Mismo contenido que [IPhoneBackup.build]: `iphone.json`, los archivos en
 * `files/…` y el manifiesto con el SHA-256 y el tamaño de cada entrada.
 */
object IPhoneBackupStream {
    /** Archivos que caben en una copia por bloques (el ZIP clásico llega a 4 GB; se deja margen para los datos y el índice). */
    internal const val MAX_FILES_BYTES = 3_800L * 1024 * 1024
    private const val READ = ZipFileReader.CHUNK
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    /** Lo que se escribió. [bytes]: tamaño del archivo cifrado. */
    data class Written(val files: Int, val missing: Int, val tooBig: Int, val tooBigBytes: Long, val bytes: Long)

    /** El iPhone se bloqueó, faltó espacio o un archivo cambió a mitad: no hay copia y hay que borrar el `.partial`. */
    class Aborted(val code: String, message: String) : Exception(message)

    /**
     * Escribe la copia cifrada en [out] por trozos. [size] y [read] dan el tamaño y un trozo de cada archivo de la app (ruta
     * relativa, como en los datos). [alive] se mira cada trozo: si devuelve false (iPhone bloqueado, la app va a cerrarse), se para.
     */
    fun write(
        d: AppData, password: String, now: Long,
        size: (String) -> Long?, read: (String, Long, Int) -> ByteArray?, out: (ByteArray) -> Boolean,
        random: (Int) -> ByteArray = SecureBytes::next, iterations: Int = IPhoneBackup.ITERATIONS,
        alive: () -> Boolean = { true }, maxFilesBytes: Long = MAX_FILES_BYTES,
    ): Written {
        BackupPassword.problem(password)?.let { throw IllegalArgumentException(it) }
        val data = IPhoneBackup.dataJson(d).encodeToByteArray()
        // 1.ª pasada: huella, CRC y tamaño de cada archivo (por trozos), para poder escribir la cabecera de cada entrada antes que sus datos.
        class Item(val path: String, val crc: Int, val sha: String, val size: Long)
        val items = ArrayList<Item>()
        var total = 0L; var missing = 0; var tooBig = 0; var tooBigBytes = 0L
        for (p in IPhoneBackup.filePaths(d)) {
            if (!alive()) throw Aborted("bloqueado", "El iPhone se bloqueó mientras se preparaba la copia.")
            val s = if (IPhoneBackup.safePath(p)) runCatching { size(p) }.getOrNull() else null
            if (s == null) { missing++; continue }
            if (total + s > maxFilesBytes) { tooBig++; tooBigBytes += s; continue }
            val crc = Crc32(); val sha = Sha256Stream(); var n = 0L; var ok = true
            while (n < s) {
                val b = runCatching { read(p, n, minOf(READ.toLong(), s - n).toInt()) }.getOrNull()
                if (b == null || b.isEmpty()) { ok = false; break }
                crc.update(b); sha.update(b); n += b.size
            }
            if (!ok) { missing++; continue }
            items += Item(p, crc.value(), sha.hex(), n)
            total += n
        }
        val entries = listOf(IPhoneBackup.Entry(IPhoneBackup.DATA, Docs.sha256(data), data.size.toLong())) +
            items.map { IPhoneBackup.Entry("files/${it.path}", it.sha, it.size) }
        val manifest = json.encodeToString(IPhoneBackup.Manifest.serializer(),
            IPhoneBackup.Manifest(createdAt = now, entries = entries, skipped = tooBig + missing, skippedBytes = tooBigBytes)).encodeToByteArray()

        // 2.ª pasada: ZIP → cifrado → [out], todo por trozos.
        val enc = SecureStreamEncryptor(password, random, iterations, out)
        val zip = ZipStreamWriter { b -> enc.write(b) }
        fun fail(): Nothing = if (!alive()) throw Aborted("bloqueado", "El iPhone se bloqueó mientras se escribía la copia.")
            else throw Aborted("escritura", "No se pudo escribir la copia (¿falta espacio?).")
        fun small(name: String, b: ByteArray) {
            val c = Crc32().apply { update(b) }.value()
            if (!zip.entry(name, c, b.size.toLong()) { put -> put(b) }) fail()
        }
        try {
            small(IPhoneBackup.DATA, data)
            for (it in items) {
                val crc = Crc32()
                val ok = zip.entry("files/${it.path}", it.crc, it.size) { put ->
                    var n = 0L
                    while (n < it.size) {
                        if (!alive()) return@entry false
                        val b = runCatching { read(it.path, n, minOf(READ.toLong(), it.size - n).toInt()) }.getOrNull()
                        if (b == null || b.isEmpty()) throw Aborted("cambio", "Un archivo cambió o desapareció mientras se copiaba. Se volverá a intentar.")
                        crc.update(b)
                        if (!put(b)) return@entry false
                        n += b.size
                    }
                    true
                }
                if (!ok) fail()
                if (crc.value() != it.crc) throw Aborted("cambio", "Un archivo cambió mientras se copiaba. Se volverá a intentar.")
            }
            small(IPhoneBackup.MANIFEST, manifest)
            if (!zip.finish() || !enc.finish()) fail()
        } catch (e: IllegalStateException) {
            throw Aborted(if ("cambió" in (e.message ?: "")) "cambio" else "grande", e.message ?: "No se pudo preparar la copia.")
        }
        return Written(items.size, missing, tooBig, tooBigBytes, enc.written)
    }

    /** Una copia del iPhone ya descifrada en un ZIP temporal y comprobada entera (tamaños y SHA-256), lista para restaurar. */
    class Opened internal constructor(
        val json: String, val createdAt: Long, val skipped: Int,
        internal val reader: ZipFileReader, internal val files: List<Pair<String, ZipFileReader.Entry>>,
    ) {
        val fileCount: Int get() = files.size
        val fileBytes: Long get() = files.sumOf { it.second.size }
    }

    /**
     * Lee y comprueba el ZIP en claro (de [size] bytes) por trozos: manifiesto, que no sobre ni falte nada y el SHA-256 de cada
     * entrada. Si algo no cuadra, lanza [AndroidImportException] y no se restaura nada.
     */
    fun open(size: Long, readAt: (Long, Int) -> ByteArray?, alive: () -> Boolean = { true }): Opened {
        fun damaged(): Nothing = throw AndroidImportException("La copia está dañada o incompleta. No se ha cambiado nada.")
        val z = ZipFileReader(size, readAt)
        val entries = z.entries()
        val man = entries.firstOrNull { it.name == IPhoneBackup.MANIFEST } ?: damaged()
        val m = runCatching { json.decodeFromString(IPhoneBackup.Manifest.serializer(), z.readSmall(man, 64L * 1024 * 1024).decodeToString()) }.getOrNull()
            ?.takeIf { it.app == "AllThis" && it.platform == "iphone" } ?: damaged()
        if (m.format > IPhoneBackup.FORMAT) throw AndroidImportException("La copia es de una versión más nueva de AllThis para iPhone. Actualiza la app.")
        val byName = entries.associateBy { it.name }
        val listed = m.entries.map { it.path }.toSet()
        if (entries.any { it.name != IPhoneBackup.MANIFEST && it.name !in listed }) damaged()
        var data: String? = null
        val files = ArrayList<Pair<String, ZipFileReader.Entry>>()
        for (e in m.entries) {
            if (!alive()) throw AndroidImportException("Se ha parado a mitad (el iPhone se bloqueó o salió de la app). No se ha cambiado nada.")
            val ze = byName[e.path] ?: damaged()
            if (ze.size != e.size) damaged()
            val sha = Sha256Stream()
            var n = 0L
            val keep = e.path == IPhoneBackup.DATA
            val parts = ArrayList<ByteArray>()
            z.copy(ze, { b -> sha.update(b); n += b.size; if (keep) parts += b; true })
            if (n != e.size || sha.hex() != e.sha256) damaged()
            val rel = e.path.removePrefix("files/")
            when {
                keep -> data = ByteArray(parts.sumOf { it.size }).also { all -> var o = 0; parts.forEach { p -> p.copyInto(all, o); o += p.size } }.decodeToString()
                e.path.startsWith("files/") && IPhoneBackup.safePath(rel) -> files += rel to ze
                else -> damaged()
            }
        }
        return Opened(data ?: damaged(), m.createdAt, m.skipped, z, files)
    }

    /** ¿Es una copia del iPhone (tiene el manifiesto)? */
    fun isIPhone(size: Long, readAt: (Long, Int) -> ByteArray?): Boolean =
        runCatching { ZipFileReader(size, readAt).entries().any { it.name == IPhoneBackup.MANIFEST } }.getOrDefault(false)

    /**
     * Guarda los archivos de la copia que aún no están en este iPhone, uno a uno y por trozos ([exists], [write]). Nunca sobrescribe
     * uno que ya esté. Devuelve las rutas que quedan disponibles y cuántos no se pudieron guardar.
     */
    fun saveFiles(o: Opened, exists: (String) -> Boolean, write: (String, ((ByteArray) -> Boolean) -> Boolean) -> Boolean): Pair<Set<String>, Int> {
        val available = HashSet<String>()
        var lost = 0
        for ((rel, e) in o.files) {
            if (runCatching { exists(rel) }.getOrDefault(false)) { available += rel; continue }
            val ok = runCatching { write(rel) { sink -> o.reader.copy(e, sink) } }.getOrDefault(false)
            if (ok) available += rel else lost++
        }
        return available to lost
    }
}
