package com.allthis.ios.adb

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Conexión TCP con el TV. Las lecturas esperan como mucho el tiempo indicado y se pueden cancelar. */
internal interface AdbSocket {
    /** Lee exactamente [n] bytes. Lanza [AdbTimeoutException] si pasa [timeoutMs] o [AdbUnavailableException] si se corta. */
    suspend fun readFully(n: Int, timeoutMs: Long): ByteArray
    suspend fun write(bytes: ByteArray)
    fun close()
}

/** Socket TCP nativo: POSIX en el iPhone, java.net.Socket en el ordenador. */
internal expect object AdbNet {
    suspend fun connect(host: String, port: Int, timeoutMs: Int): AdbSocket
}

internal class AdbTimeoutException(message: String) : Exception(message)

/** Mensaje del protocolo ADB: cabecera de 24 bytes little endian (orden, arg0, arg1, longitud, suma, mágico) y datos. */
internal class AdbMessage(val command: Int, val arg0: Int, val arg1: Int, val data: ByteArray = ByteArray(0)) {
    override fun toString() = "${AdbWire.name(command)}($arg0, $arg1, ${data.size} B)"
}

internal object AdbWire {
    const val cmdSync = 0x434e5953
    const val cmdCnxn = 0x4e584e43
    const val cmdOpen = 0x4e45504f
    const val cmdOkay = 0x59414b4f
    const val cmdClse = 0x45534c43
    const val cmdWrte = 0x45545257
    const val cmdAuth = 0x48545541
    const val cmdStls = 0x534c5453
    const val authToken = 1
    const val authSignature = 2
    const val authRsaPublicKey = 3
    /** Versión del protocolo con «maxdata» de 256 KB (la que usa `adb` desde Android 7). */
    const val version = 0x01000001
    const val maxData = 256 * 1024
    /** Lo más grande que se acepta de un TV en un solo mensaje. */
    const val maxIncoming = 1024 * 1024
    const val headerSize = 24

    fun name(cmd: Int): String = (0..3).map { ((cmd ushr (8 * it)) and 0xFF).toChar() }.joinToString("")

    /** Suma de los bytes de los datos (sin signo), como `adb` antes de la versión 0x01000001. */
    fun checksum(data: ByteArray): Int = data.fold(0) { acc, b -> acc + (b.toInt() and 0xFF) }

    fun encode(m: AdbMessage): ByteArray {
        val out = ByteArray(headerSize + m.data.size)
        intArrayOf(m.command, m.arg0, m.arg1, m.data.size, checksum(m.data), m.command xor -1).forEachIndexed { i, v -> putLe(out, i * 4, v) }
        m.data.copyInto(out, headerSize)
        return out
    }

    class Header(val command: Int, val arg0: Int, val arg1: Int, val length: Int, val checksum: Int)

    fun decodeHeader(h: ByteArray): Header {
        require(h.size == headerSize)
        val v = IntArray(6) { getLe(h, it * 4) }
        if (v[5] != v[0] xor -1) throw AdbUnavailableException("Respuesta no válida del equipo (no es ADB)")
        if (v[3] < 0 || v[3] > maxIncoming) throw AdbUnavailableException("Respuesta demasiado grande del equipo")
        return Header(v[0], v[1], v[2], v[3], v[4])
    }

    fun putLe(b: ByteArray, o: Int, v: Int) { for (k in 0..3) b[o + k] = (v ushr (8 * k)).toByte() }
    fun getLe(b: ByteArray, o: Int): Int = (0..3).fold(0) { acc, k -> acc or ((b[o + k].toInt() and 0xFF) shl (8 * k)) }
}

/**
 * Cliente ADB clásico por TCP (el de «Depuración por red» o `adb tcpip 5555`), escrito desde cero para el iPhone.
 * - Saludo CNXN → AUTH: firma el token con la clave del Llavero; si el TV no la conoce, le envía la pública y espera a
 *   que la persona pulse «Permitir» en la pantalla del TV.
 * - Un flujo cada vez (OPEN/OKAY/WRTE/CLSE), con control de flujo de la versión 1: cada WRTE espera su OKAY.
 * - Shell con el protocolo v2 (salida y código de salida) si el TV lo anuncia; si no, `shell:` con marcador final.
 * - Solo ejecuta [ShellCommand] de la lista blanca: no hay forma de enviar texto libre.
 */
internal class AdbClient private constructor(private var socket: AdbSocket) : AdbExecutor {
    /** true si la conexión va cifrada con TLS (Depuración inalámbrica de Android 11+). */
    var tls: Boolean = false; private set
    var banner: String = ""; private set
    var features: Set<String> = emptySet(); private set
    var peerMaxData: Int = 4096; private set
    private var nextLocal = 1
    private val mutex = Mutex()
    private var closed = false
    val isOpen: Boolean get() = !closed

    val props: Map<String, String> get() = AdbParsers.banner(banner)

    companion object {
        const val connectTimeoutMs = 5_000
        const val stepTimeoutMs = 10_000L
        const val authWaitMs = 60_000L
        const val shellTimeoutMs = 30_000L
        const val maxOutput = 400_000
        const val maxExec = 64 * 1024 * 1024
        private const val exitMarker = "__ALLTHIS_FIN__"
        const val unauthorized = "El TV no ha autorizado a AllThis. Acepta «¿Permitir la depuración?» en la pantalla del TV y vuelve a conectar."
        const val stlsVersion = 0x01000000
        const val noTls = "El equipo pide la conexión cifrada (TLS) de «Depuración inalámbrica». Empareja antes el iPhone con el código de 6 cifras del TV, o usa la depuración por red clásica (puerto 5555)."
        const val tlsRejected = "El TV no reconoce al iPhone en la conexión cifrada. Vuelve a emparejarlo con «Vincular dispositivo con código de sincronización» en Depuración inalámbrica."

        /**
         * Conecta y se autentica. [onWaitingApproval] avisa de que el TV muestra su diálogo «¿Permitir la depuración?».
         * Con [tlsUpgrade], si el equipo responde STLS (Depuración inalámbrica), se pasa a TLS 1.3 con el certificado.
         */
        suspend fun connect(host: String, port: Int, signer: AdbSigner, authWait: Long = authWaitMs, tlsUpgrade: AdbTlsUpgrade? = null, onWaitingApproval: () -> Unit = {}): AdbClient {
            val socket = try { AdbNet.connect(host, port, connectTimeoutMs) } catch (e: AdbTimeoutException) {
                throw AdbUnavailableException("El equipo no responde. Comprueba que está encendido, en tu misma Wi-Fi y con la depuración por red activada.")
            }
            val c = AdbClient(socket)
            try { c.handshake(signer, authWait, tlsUpgrade, onWaitingApproval) } catch (e: Throwable) { c.close(); throw e }
            return c
        }
    }

    internal suspend fun send(m: AdbMessage) {
        if (closed) throw AdbUnavailableException("Conexión cerrada")
        try { socket.write(AdbWire.encode(m)) } catch (e: AdbTimeoutException) { throw AdbUnavailableException("El equipo no responde") }
    }

    internal suspend fun receive(timeoutMs: Long): AdbMessage {
        if (closed) throw AdbUnavailableException("Conexión cerrada")
        val h = AdbWire.decodeHeader(socket.readFully(AdbWire.headerSize, timeoutMs))
        val data = if (h.length > 0) socket.readFully(h.length, timeoutMs) else ByteArray(0)
        return AdbMessage(h.command, h.arg0, h.arg1, data)
    }

    private suspend fun handshake(signer: AdbSigner, authWait: Long, tlsUpgrade: AdbTlsUpgrade?, onWaitingApproval: () -> Unit) {
        send(AdbMessage(AdbWire.cmdCnxn, AdbWire.version, AdbWire.maxData, "host::features=shell_v2,cmd\u0000".encodeToByteArray()))
        var signed = false
        var sentKey = false
        while (true) {
            val m = try { receive(if (sentKey) authWait else stepTimeoutMs) } catch (e: AdbTimeoutException) {
                throw AdbUnavailableException(if (sentKey) unauthorized else if (tls) tlsRejected else "El equipo no contesta como ADB. ¿Está activada la depuración por red (puerto 5555)?")
            } catch (e: AdbUnavailableException) {
                // Con TLS 1.3 el cliente no se entera de que el TV rechazó el certificado hasta que este corta.
                throw if (tls) AdbUnavailableException(tlsRejected) else e
            }
            when (m.command) {
                AdbWire.cmdCnxn -> {
                    banner = m.data.decodeToString().trimEnd('\u0000')
                    features = props["features"]?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }?.toSet().orEmpty()
                    peerMaxData = m.arg1.coerceIn(1024, AdbWire.maxIncoming)
                    return
                }
                AdbWire.cmdAuth -> {
                    // En TLS, adb ignora los AUTH (la autorización ya fue el certificado).
                    if (tls || m.arg0 != AdbWire.authToken) continue
                    when {
                        !signed -> {
                            val sig = signer.sign(m.data) ?: throw AdbUnavailableException("No se pudo usar la clave del Llavero")
                            send(AdbMessage(AdbWire.cmdAuth, AdbWire.authSignature, 0, sig))
                            signed = true
                        }
                        !sentKey -> {
                            send(AdbMessage(AdbWire.cmdAuth, AdbWire.authRsaPublicKey, 0, (signer.publicKeyLine() + "\u0000").encodeToByteArray()))
                            sentKey = true
                            onWaitingApproval()
                        }
                        else -> throw AdbUnavailableException(unauthorized)
                    }
                }
                AdbWire.cmdStls -> {
                    // Android 11+: el TV responde STLS; contestamos STLS y negociamos TLS 1.3 con nuestro certificado.
                    // Después el TV manda CNXN ya cifrado, sin AUTH: la autorización es que reconozca la clave emparejada.
                    if (tlsUpgrade == null || tls) throw AdbUnavailableException(noTls)
                    send(AdbMessage(AdbWire.cmdStls, stlsVersion, 0))
                    socket = try { tlsUpgrade.upgrade(socket) } catch (e: AdbTimeoutException) {
                        throw AdbUnavailableException("El TV no completó la conexión cifrada")
                    }
                    tls = true
                }
                else -> Unit
            }
        }
    }

    // ---------- Flujos ----------

    private inner class Stream(val local: Int, val remote: Int) {
        val inbox = ArrayDeque<ByteArray>()
        var peerClosed = false
        private var head: ByteArray? = null
        private var headPos = 0

        /** Siguiente trozo de datos o null cuando el TV cierra el flujo. */
        suspend fun next(timeoutMs: Long): ByteArray? {
            inbox.removeFirstOrNull()?.let { return it }
            while (!peerClosed) {
                val m = receive(timeoutMs)
                if (m.arg1 != local) continue // de otro flujo ya cerrado: se ignora
                when (m.command) {
                    AdbWire.cmdWrte -> { send(AdbMessage(AdbWire.cmdOkay, local, remote)); return m.data }
                    AdbWire.cmdClse -> peerClosed = true
                    else -> Unit
                }
            }
            return null
        }

        suspend fun write(data: ByteArray) {
            var off = 0
            while (off < data.size) {
                val n = minOf(peerMaxData, data.size - off)
                send(AdbMessage(AdbWire.cmdWrte, local, remote, data.copyOfRange(off, off + n)))
                off += n
                // Control de flujo: hasta que llega el OKAY no se envía el siguiente trozo.
                while (true) {
                    val m = receive(shellTimeoutMs)
                    if (m.arg1 != local) continue
                    when (m.command) {
                        AdbWire.cmdOkay -> break
                        AdbWire.cmdWrte -> { send(AdbMessage(AdbWire.cmdOkay, local, remote)); inbox.addLast(m.data) }
                        AdbWire.cmdClse -> { peerClosed = true; throw AdbUnavailableException("El equipo cerró la transferencia") }
                        else -> Unit
                    }
                }
            }
        }

        /** Lee exactamente [n] bytes del flujo (para el protocolo de sincronización). */
        suspend fun readExact(n: Int, timeoutMs: Long): ByteArray {
            val out = ByteArray(n)
            var got = 0
            while (got < n) {
                val h = head?.takeIf { headPos < it.size } ?: (next(timeoutMs) ?: throw AdbUnavailableException("El equipo cerró la transferencia")).also { head = it; headPos = 0 }
                val k = minOf(n - got, h.size - headPos)
                h.copyInto(out, got, headPos, headPos + k)
                got += k; headPos += k
            }
            return out
        }

        suspend fun close() { if (!peerClosed && !closed) runCatching { send(AdbMessage(AdbWire.cmdClse, local, remote)) } }
    }

    private suspend fun open(service: String): Stream {
        val local = nextLocal++
        send(AdbMessage(AdbWire.cmdOpen, local, 0, (service + "\u0000").encodeToByteArray()))
        while (true) {
            val m = receive(stepTimeoutMs)
            if (m.arg1 != local) continue
            when (m.command) {
                AdbWire.cmdOkay -> return Stream(local, m.arg0)
                AdbWire.cmdClse -> throw AdbUnavailableException("El equipo rechazó la operación")
                else -> Unit
            }
        }
    }

    private suspend fun <T> op(block: suspend () -> T): T = mutex.withLock {
        try { block() } catch (e: AdbTimeoutException) {
            close(); throw AdbUnavailableException("El equipo dejó de responder. Vuelve a conectar.")
        } catch (e: AdbUnavailableException) {
            close(); throw e
        }
    }

    // ---------- Operaciones ----------

    override suspend fun shell(command: ShellCommand): ShellResult = shell(command, shellTimeoutMs)

    /** Con más espera para lo que tarda callado (una grabación de pantalla no dice nada hasta que acaba). */
    suspend fun shell(command: ShellCommand, waitMs: Long): ShellResult = op {
        if ("shell_v2" in features) shellV2(command, waitMs) else shellV1(command, waitMs)
    }

    /** Protocolo shell v2: paquetes [id][longitud LE][datos]; 1 = salida, 2 = errores, 3 = código de salida. */
    private suspend fun shellV2(command: ShellCommand, waitMs: Long): ShellResult {
        val s = open("shell,v2,raw:" + command.text)
        val parts = ArrayList<ByteArray>()
        var size = 0
        var exit = -1
        var buf = ByteArray(0)
        try {
            while (true) {
                val chunk = s.next(waitMs) ?: break
                buf += chunk
                var p = 0
                while (buf.size - p >= 5) {
                    val id = buf[p].toInt()
                    val len = AdbWire.getLe(buf, p + 1)
                    if (len < 0 || buf.size - p - 5 < len) break
                    val payload = buf.copyOfRange(p + 5, p + 5 + len)
                    when (id) {
                        1, 2 -> if (size < maxOutput * 4) { parts += payload; size += payload.size }
                        3 -> exit = payload.firstOrNull()?.toInt()?.and(0xFF) ?: -1
                    }
                    p += 5 + len
                }
                buf = buf.copyOfRange(p, buf.size)
                if (exit >= 0) break
            }
        } finally { s.close() }
        val all = ByteArray(size)
        var o = 0
        parts.forEach { it.copyInto(all, o); o += it.size }
        return ShellResult(exit, all.decodeToString().take(maxOutput))
    }

    /** Android antiguo sin shell v2: el código de salida se lee de un marcador que se añade al final. */
    private suspend fun shellV1(command: ShellCommand, waitMs: Long): ShellResult {
        val s = open("shell:" + command.text + " ; echo " + exitMarker + "\$?")
        val bytes = readAll(s, maxOutput.toLong() + 64, waitMs)
        val text = bytes.decodeToString().replace("\r\n", "\n")
        val i = text.lastIndexOf(exitMarker)
        if (i < 0) return ShellResult(-1, text.take(maxOutput))
        val code = text.substring(i + exitMarker.length).trim().takeWhile { it.isDigit() }.toIntOrNull() ?: -1
        return ShellResult(code, text.substring(0, i).take(maxOutput))
    }

    private suspend fun readAll(s: Stream, limit: Long, waitMs: Long = shellTimeoutMs): ByteArray {
        val parts = ArrayList<ByteArray>()
        var total = 0L
        try {
            while (true) {
                val c = s.next(waitMs) ?: break
                total += c.size
                if (total > limit) throw AdbUnavailableException("La respuesta del equipo es demasiado grande")
                parts += c
            }
        } finally { s.close() }
        val out = ByteArray(total.toInt())
        var o = 0
        parts.forEach { it.copyInto(out, o); o += it.size }
        return out
    }

    /** `exec:` para salidas binarias (la captura PNG de `screencap -p`). */
    suspend fun exec(command: ShellCommand): ByteArray = op { readAll(open("exec:" + command.text), maxExec.toLong()) }

    /**
     * Protocolo de sincronización (`sync:`): SEND «ruta,modo», DATA en trozos de 64 KB, DONE con la fecha y la
     * respuesta OKAY/FAIL del TV. @return null si fue bien o el motivo del fallo.
     */
    suspend fun push(bytes: ByteArray, remotePath: String, mtimeSeconds: Int, progress: (Long) -> Unit = {}): String? = op {
        val s = open("sync:")
        try {
            fun req(id: String, n: Int, payload: ByteArray = ByteArray(0)): ByteArray {
                val b = ByteArray(8 + payload.size)
                id.encodeToByteArray().copyInto(b)
                AdbWire.putLe(b, 4, n)
                payload.copyInto(b, 8)
                return b
            }
            val target = "$remotePath,${420 /* 0644 */}".encodeToByteArray()
            s.write(req("SEND", target.size, target))
            var off = 0
            while (off < bytes.size) {
                val n = minOf(64 * 1024, bytes.size - off)
                s.write(req("DATA", n, bytes.copyOfRange(off, off + n)))
                off += n
                progress(off.toLong())
            }
            s.write(req("DONE", mtimeSeconds))
            val r = s.readExact(8, shellTimeoutMs)
            val id = r.copyOfRange(0, 4).decodeToString()
            val len = AdbWire.getLe(r, 4)
            val result = when (id) {
                "OKAY" -> null
                "FAIL" -> s.readExact(len.coerceIn(0, 4096), shellTimeoutMs).decodeToString().ifBlank { "El equipo rechazó el archivo" }
                else -> "Respuesta desconocida del equipo"
            }
            runCatching { s.write(req("QUIT", 0)) }
            result
        } finally { s.close() }
    }

    private fun syncRequest(id: String, path: String = ""): ByteArray {
        val p = path.encodeToByteArray()
        val b = ByteArray(8 + p.size)
        id.encodeToByteArray().copyInto(b)
        AdbWire.putLe(b, 4, p.size)
        p.copyInto(b, 8)
        return b
    }

    /** Contenido de una carpeta con el protocolo de sincronización (LIST). Una que no existe o no se deja leer sale vacía. */
    suspend fun list(dir: String): List<TvFile> = op {
        val s = open("sync:")
        try {
            s.write(syncRequest("LIST", dir.trimEnd('/') + "/"))
            val out = ArrayList<TvFile>()
            while (true) {
                val h = s.readExact(20, shellTimeoutMs)
                val id = h.copyOfRange(0, 4).decodeToString()
                if (id == "DONE") break
                val length = AdbWire.getLe(h, 16)
                if (id != "DENT" || length !in 0..4096) throw AdbUnavailableException("Respuesta no válida del equipo")
                val name = s.readExact(length, shellTimeoutMs).decodeToString()
                // Los enlaces (0xA000) solo aparecen fuera de /sdcard y casi siempre llevan a carpetas: se pueden abrir.
                val dirBit = (AdbWire.getLe(h, 4) and 0xF000).let { it == 0x4000 || it == 0xA000 }
                if (name != "." && name != ".." && out.size < 5_000) out += TvFile(name, dirBit, AdbWire.getLe(h, 8).toLong() and 0xFFFFFFFFL, AdbWire.getLe(h, 12).toLong() and 0xFFFFFFFFL, link = (AdbWire.getLe(h, 4) and 0xF000) == 0xA000)
            }
            runCatching { s.write(syncRequest("QUIT")) }
            out
        } finally { s.close() }
    }

    /** Trae un archivo del TV (RECV): los bytes, o null y el motivo. Se para si pasa de [maxBytes]. */
    suspend fun pull(path: String, maxBytes: Int, progress: (Long) -> Unit = {}): Pair<ByteArray?, String?> = op {
        val s = open("sync:")
        try {
            s.write(syncRequest("RECV", path))
            val parts = ArrayList<ByteArray>()
            var total = 0L
            var problem: String? = null
            while (problem == null) {
                val h = s.readExact(8, shellTimeoutMs)
                val n = AdbWire.getLe(h, 4)
                val id = h.copyOfRange(0, 4).decodeToString()
                if (id == "DONE") break
                if (id == "FAIL") { problem = s.readExact(n.coerceIn(0, 4096), shellTimeoutMs).decodeToString().ifBlank { "El equipo no deja leerlo" }; break }
                if (id != "DATA" || n !in 0..64 * 1024) throw AdbUnavailableException("Respuesta no válida del equipo")
                total += n
                if (total > maxBytes) problem = "Es demasiado grande (máximo ${maxBytes / (1024 * 1024)} MB)"
                else { parts += s.readExact(n, shellTimeoutMs); progress(total) }
            }
            if (problem == null) {
                runCatching { s.write(syncRequest("QUIT")) }
                val out = ByteArray(total.toInt())
                var o = 0
                parts.forEach { it.copyInto(out, o); o += it.size }
                out to null
            } else null to problem
        } finally { s.close() }
    }

    fun close() {
        if (closed) return
        closed = true
        socket.close()
    }
}
