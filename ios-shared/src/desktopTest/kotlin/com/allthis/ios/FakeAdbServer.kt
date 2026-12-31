package com.allthis.ios

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.OutputStream
import java.math.BigInteger
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.RSAPublicKeySpec
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/**
 * Servidor ADB simulado (solo pruebas, en 127.0.0.1) escrito con Java puro, independiente del cliente:
 * - Saludo CNXN, AUTH con token aleatorio, comprobación de la firma con java.security y aceptación de la clave pública
 *   en formato de adbd (Base64 de la estructura mincrypt), como hace un TV al pulsar «Permitir».
 * - Servicios `shell,v2,raw:`, `shell:` (sin shell v2), `exec:` y `sync:` con control de flujo WRTE/OKAY.
 * - Un TV falso detrás: paquetes de usuario y de sistema con estado activado/desactivado, como `pm`.
 */
class FakeAdbServer(
    private val shellV2: Boolean = true,
    private val maxData: Int = 4096,
    @Volatile var autoApprove: Boolean = true,
    /** Depuración inalámbrica (Android 11+): responde STLS y exige TLS 1.3 con un certificado de clave emparejada. */
    private val tls: javax.net.ssl.SSLContext? = null,
) : AutoCloseable {
    private val server = ServerSocket(0, 10, InetAddress.getLoopbackAddress())
    val port: Int get() = server.localPort
    @Volatile private var closed = false

    val authorized = CopyOnWriteArrayList<BigInteger>()
    val events = CopyOnWriteArrayList<String>()
    val commands = CopyOnWriteArrayList<String>()
    /** Respuestas de shell enviadas enteras (hasta el CLSE), para saber si un atasco es del servidor o del cliente. */
    val served = java.util.concurrent.atomic.AtomicInteger()
    val files = ConcurrentHashMap<String, ByteArray>()
    @Volatile var keyLine: String? = null
    @Volatile var badChecksums = 0
    @Volatile var clientBanner: String? = null
    var png: ByteArray = ByteArray(0)
    /** Sin sitio: «cp» deja medio archivo. */
    @Volatile var diskFull = false
    /** Fecha de cada archivo (segundos). Sin apuntar, una fija. */
    val modified = ConcurrentHashMap<String, Int>()
    /** Se llama justo antes de cada orden: sirve para que «otra aplicación del TV» toque los archivos a mitad. */
    @Volatile var beforeShell: ((String) -> Unit)? = null
    /** Algunos TV antiguos no traen `cmp`. */
    @Volatile var hasCmp = true
    /** Lecturas de /proc/stat servidas (cada una avanza los contadores). */
    @Volatile var cpuReads = 0
    /** false = el TV no tiene `thermalservice` y se usa thermal_zone0. */
    /** `dumpsys meminfo`. null: el equipo no lo da. */
    @Volatile var meminfo: String? = null
    @Volatile var slowMeminfoMs = 0L
    @Volatile var thermalHal = true
    /** Salida de `dumpsys battery`; null = el equipo no la tiene (orden desconocida), como antes de añadir el Monitor. */
    @Volatile var battery: String? = null

    val userApps = linkedSetOf("com.netflix.ninja", "org.videolan.vlc")
    val system = linkedMapOf(
        "android" to true, "com.android.systemui" to true, "com.google.android.tvlauncher" to true,
        "com.android.egg" to true, "com.android.traceur" to true, "com.android.printspooler" to true, "com.vendor.raro" to true,
    )

    // 16-dic: archivos, permisos, grabación y «Optimizar mi TV».
    val dirs: MutableSet<String> = ConcurrentHashMap.newKeySet<String>().apply { addAll(listOf("/sdcard", "/sdcard/Download", "/sdcard/Android")) }
    val userDisabled: MutableSet<String> = ConcurrentHashMap.newKeySet()
    val global = ConcurrentHashMap<String, String>()
    val secure = ConcurrentHashMap<String, String>()
    val granted: MutableSet<String> = ConcurrentHashMap.newKeySet()
    /** Aplicaciones con icono en la pantalla de inicio, y las que llevan canales o entradas. */
    @Volatile var icons = listOf<String>()
    @Volatile var inputs = listOf<String>()
    @Volatile var home = "com.google.android.tvlauncher"
    /** Al desactivar este paquete, el TV se queda sin pantalla de inicio. */
    @Volatile var breaksHome: String? = null
    /** false = el TV no responde a las consultas de `cmd package`. */
    @Volatile var answersQueries = true
    /** Corta la conexión tras ejecutar una orden que empiece así, sin contestar (una sola vez). */
    @Volatile var dropOn: String? = null
    /** Órdenes que empiezan como [dropOn] y aún se atienden antes del corte. */
    @Volatile var dropAfter = 0
    @Volatile var recordFails = false
    /** Órdenes exactas que fallan, con lo que contesta el TV. */
    val failing = ConcurrentHashMap<String, Pair<String, Int>>()
    @Volatile var props = ""
    @Volatile var netReads = 0
    /** Lo que hace el programa de scrcpy en este TV, o null si no arranca. */
    @Volatile var scrcpy: FakeScrcpy? = null
    /** Lo que escribe `list_apps=true`, o null si el programa no arranca. */
    @Volatile var appList: String? = null
    /** Partes recibidas en la sesión de instalación abierta, por nombre. */
    val staged = ConcurrentHashMap<String, ByteArray>()
    /** Lo que había en la última sesión cerrada con éxito. */
    @Volatile var installed: Map<String, ByteArray>? = null
    /** Campo de texto abierto en el TV: lo que contiene, y si es una contraseña. */
    @Volatile var field: String? = null
    /** Lo que dice el TV en `password`; null = no pone el atributo. */
    @Volatile var fieldPassword: String? = "false"
    @Volatile var media = ""
    @Volatile var channelRows = ""
    /** Enlaces a otro sitio, y carpetas que el TV no deja leer (salen vacías en el listado). */
    val links: MutableSet<String> = ConcurrentHashMap.newKeySet()
    val closedDirs: MutableSet<String> = ConcurrentHashMap.newKeySet()

    init {
        thread(isDaemon = true, name = "adb-simulado") {
            while (!closed) {
                val s = runCatching { server.accept() }.getOrNull() ?: break
                thread(isDaemon = true) { runCatching { Conn(s).run() }; runCatching { s.close() } }
            }
        }
    }

    override fun close() { closed = true; server.close() }

    private class Msg(val cmd: Int, val a0: Int, val a1: Int, val data: ByteArray)

    private inner class Conn(private val s: Socket) {
        private var inp = DataInputStream(s.getInputStream())
        private var out: OutputStream = s.getOutputStream()
        private var nextId = 100

        private fun le(b: ByteArray, o: Int) = (0..3).fold(0) { acc, k -> acc or ((b[o + k].toInt() and 0xFF) shl (8 * k)) }

        fun read(): Msg {
            val h = ByteArray(24).also { inp.readFully(it) }
            val v = IntArray(6) { le(h, it * 4) }
            check(v[5] == v[0].inv()) { "mágico incorrecto" }
            val data = ByteArray(v[3]).also { inp.readFully(it) }
            if (data.sumOf { it.toInt() and 0xFF } != v[4]) badChecksums++
            return Msg(v[0], v[1], v[2], data)
        }

        fun send(cmd: Int, a0: Int, a1: Int, data: ByteArray = ByteArray(0)) {
            val b = ByteArray(24 + data.size)
            intArrayOf(cmd, a0, a1, data.size, data.sumOf { it.toInt() and 0xFF }, cmd.inv()).forEachIndexed { i, x -> for (k in 0..3) b[i * 4 + k] = (x ushr (8 * k)).toByte() }
            data.copyInto(b, 24)
            synchronized(out) { out.write(b); out.flush() }
        }

        fun run() {
            val cnxn = read()
            check(cnxn.cmd == CNXN)
            clientBanner = String(cnxn.data).trimEnd('\u0000')
            if (tls != null) {
                // Como adbd con Depuración inalámbrica: STLS, el cliente responde STLS y negocia TLS 1.3. La clave del
                // certificado de cliente tiene que estar emparejada (en [authorized]); si no, el apretón TLS falla.
                send(STLS, 0x01000000, 0)
                val reply = read()
                check(reply.cmd == STLS) { "se esperaba STLS" }
                events += "stls"
                val ssl = tls.socketFactory.createSocket(s, null, s.port, true) as javax.net.ssl.SSLSocket
                ssl.useClientMode = false
                ssl.needClientAuth = true
                ssl.enabledProtocols = arrayOf("TLSv1.3")
                ssl.startHandshake()
                val modulus = (ssl.session.peerCertificates.first().publicKey as java.security.interfaces.RSAPublicKey).modulus
                if (modulus !in authorized) { events += "tls-rechazado"; ssl.close(); return }
                events += "tls-aceptado"
                inp = DataInputStream(ssl.inputStream)
                out = ssl.outputStream
                val features = if (shellV2) "shell_v2,cmd,stat_v2" else "cmd"
                send(CNXN, 0x01000001, maxData, "device::ro.product.name=sk1;ro.product.model=SK1;ro.product.device=sk1;features=$features\u0000".toByteArray())
                serve()
                return
            }
            var token = ByteArray(20).also(SecureRandom()::nextBytes)
            send(AUTH, 1, 0, token)
            while (true) {
                val m = read()
                check(m.cmd == AUTH)
                when (m.a0) {
                    2 -> if (verify(token, m.data)) { events += "firma-aceptada"; break } else {
                        events += "firma-rechazada"
                        token = ByteArray(20).also(SecureRandom()::nextBytes)
                        send(AUTH, 1, 0, token)
                    }
                    3 -> {
                        events += "clave-publica"
                        val line = String(m.data).trimEnd('\u0000')
                        keyLine = line
                        if (!autoApprove) { Thread.sleep(60_000); return }
                        authorized += modulusOf(line)
                        break
                    }
                }
            }
            val features = if (shellV2) "shell_v2,cmd,stat_v2" else "cmd"
            send(CNXN, 0x01000001, maxData, "device::ro.product.name=sk1;ro.product.model=SK1;ro.product.device=sk1;features=$features\u0000".toByteArray())
            serve()
        }

        private fun serve() {
            while (!closed) {
                val m = read()
                if (m.cmd != OPEN) { live[m.a1]?.let { l -> when (m.cmd) { OKAY -> l.acks.put(true); WRTE -> { l.received(m.data); send(OKAY, l.remote, l.local) }; CLSE -> { live.remove(l.remote); l.acks.put(false) } } }; continue }
                val service = String(m.data).trimEnd('\u0000')
                val local = m.a0
                val remote = nextId++
                when {
                    service.startsWith("shell,v2,raw:") -> {
                        dropOn?.let { if (service.removePrefix("shell,v2,raw:").startsWith(it) && dropAfter-- <= 0) { dropOn = null; dropAfter = 0; shell(service.removePrefix("shell,v2,raw:")); s.close(); return } }
                        val (text, code) = shell(service.removePrefix("shell,v2,raw:"))
                        send(OKAY, remote, local)
                        val packets = ByteArrayOutputStream()
                        fun packet(id: Int, d: ByteArray) { packets.write(id); for (k in 0..3) packets.write(d.size ushr (8 * k)); packets.write(d) }
                        packet(1, text.toByteArray())
                        packet(3, byteArrayOf(code.toByte()))
                        writeChunks(remote, local, packets.toByteArray())
                        send(CLSE, remote, local)
                        served.incrementAndGet()
                    }
                    service == "shell:true" -> { events += "ping"; send(OKAY, remote, local); send(CLSE, remote, local) }
                    service.startsWith("shell:CLASSPATH=") && "list_apps" !in service -> {
                        val cmd = service.removePrefix("shell:"); commands += cmd
                        val l = Live(remote, local) {}; live[remote] = l
                        send(OKAY, remote, local)
                        val f = scrcpy
                        val jar = files.remove(cmd.substringAfter("CLASSPATH=").substringBefore(' ')) // se borra solo, como el de verdad
                        if (f == null || jar == null) thread(isDaemon = true) { l.write("Aborted\n".toByteArray()); l.end() } else f.run(cmd, jar, l)
                    }
                    service.startsWith("localabstract:") -> {
                        val f = scrcpy
                        val l = Live(remote, local) { d -> f?.received(d) }
                        if (f == null || !f.accepts(service.removePrefix("localabstract:"))) send(CLSE, 0, local)
                        else { live[remote] = l; send(OKAY, remote, local); f.accepted(l) }
                    }
                    service.startsWith("shell:") -> {
                        val cmd = service.removePrefix("shell:")
                        val marker = " ; echo __ALLTHIS_FIN__\$?"
                        check(cmd.endsWith(marker)) { "falta el marcador" }
                        val (text, code) = shell(cmd.removeSuffix(marker))
                        send(OKAY, remote, local)
                        writeChunks(remote, local, (text + "__ALLTHIS_FIN__$code\n").toByteArray())
                        send(CLSE, remote, local)
                    }
                    service == "exec:screencap -p" -> {
                        commands += "exec:screencap -p"
                        send(OKAY, remote, local)
                        writeChunks(remote, local, png)
                        send(CLSE, remote, local)
                    }
                    service.startsWith("exec:sh -c ") && "dd if=" in service -> {
                        val cmd = service.removePrefix("exec:"); commands += cmd
                        val m = Regex("dd if=(\\S+) bs=(\\d+) skip=(\\d+) count=(\\d+) 2>/dev/null").find(cmd)!!.groupValues
                        val f = files[m[1]] ?: ByteArray(0); val from = minOf(f.size.toLong(), m[2].toLong() * m[3].toLong())
                        send(OKAY, remote, local)
                        writeChunks(remote, local, f.copyOfRange(from.toInt(), minOf(f.size.toLong(), from + m[2].toLong() * m[4].toLong()).toInt()))
                        send(CLSE, remote, local)
                    }
                    service == "sync:" -> { send(OKAY, remote, local); sync(remote, local) }
                    else -> send(CLSE, 0, local)
                }
            }
        }

        private val live = ConcurrentHashMap<Int, Live>()

        /** Un canal que sigue abierto mientras se atienden otros. Escribe desde su propio hilo y espera el OKAY de cada trozo. */
        inner class Live(val remote: Int, val local: Int, val received: (ByteArray) -> Unit) : FakeScrcpy.Channel {
            val acks = java.util.concurrent.LinkedBlockingQueue<Boolean>()
            override fun write(data: ByteArray) {
                for (off in data.indices step maxData) {
                    send(WRTE, remote, local, data.copyOfRange(off, minOf(off + maxData, data.size)))
                    if (acks.take() != true) throw java.io.IOException("canal cerrado")
                }
            }
            override fun end() { if (live.remove(remote) != null) send(CLSE, remote, local) }
        }

        private fun writeChunks(remote: Int, local: Int, data: ByteArray) {
            var off = 0
            while (off < data.size) {
                val n = minOf(maxData, data.size - off)
                send(WRTE, remote, local, data.copyOfRange(off, off + n))
                off += n
                while (true) { val r = read(); if (r.cmd == OKAY && r.a1 == remote) break }
            }
        }

        private fun sync(remote: Int, local: Int) {
            val buf = ByteArrayOutputStream()
            var pos = 0
            fun need(n: Int): ByteArray {
                while (buf.size() - pos < n) {
                    val m = read()
                    if (m.cmd == WRTE && m.a1 == remote) {
                        check(m.data.size <= maxData) { "el cliente no respetó maxdata" }
                        buf.write(m.data); send(OKAY, remote, local)
                    }
                }
                return buf.toByteArray().copyOfRange(pos, pos + n).also { pos += n }
            }
            var path = ""
            val content = ByteArrayOutputStream()
            while (true) {
                val h = need(8)
                val id = String(h, 0, 4)
                val n = le(h, 4)
                when (id) {
                    "SEND" -> path = String(need(n)).substringBefore(',')
                    "DATA" -> { check(n <= 64 * 1024); content.write(need(n)) }
                    "DONE" -> {
                        files[path] = content.toByteArray()
                        events += "archivo:$path"
                        writeChunks(remote, local, "OKAY".toByteArray() + ByteArray(4))
                        content.reset()
                    }
                    "LIST" -> {
                        val dir = String(need(n)).trimEnd('/')
                        fun dent(id: String, mode: Int, size: Int, name: String) = ByteBuffer.allocate(20 + name.toByteArray().size).order(ByteOrder.LITTLE_ENDIAN)
                            .put(id.toByteArray()).putInt(mode).putInt(size).putInt(modified["$dir/$name"] ?: 1_700_000_000).putInt(name.toByteArray().size).put(name.toByteArray()).array()
                        val o = ByteArrayOutputStream()
                        if (dir in dirs && dir !in closedDirs) {
                            o.write(dent("DENT", 0x41ED, 0, ".")); o.write(dent("DENT", 0x41ED, 0, ".."))
                            dirs.filter { it.substringBeforeLast('/') == dir }.forEach { o.write(dent("DENT", if (it in links) 0xA1ED else 0x41ED, 4096, it.substringAfterLast('/'))) }
                            files.filterKeys { it.substringBeforeLast('/') == dir }.forEach { (k, v) -> o.write(dent("DENT", 0x81A4, v.size, k.substringAfterLast('/'))) }
                        }
                        o.write(dent("DONE", 0, 0, ""))
                        writeChunks(remote, local, o.toByteArray())
                    }
                    "RECV" -> {
                        val f = files[String(need(n))]
                        val o = ByteArrayOutputStream()
                        fun head(id: String, size: Int) = o.write(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).put(id.toByteArray()).putInt(size).array())
                        if (f == null) { val e = "No such file".toByteArray(); head("FAIL", e.size); o.write(e) }
                        else { f.asIterable().chunked(64 * 1024).forEach { c -> head("DATA", c.size); o.write(c.toByteArray()) }; head("DONE", 0) }
                        writeChunks(remote, local, o.toByteArray())
                    }
                    "QUIT" -> { send(CLSE, remote, local); return }
                    else -> error("orden de sync desconocida $id")
                }
            }
        }

        private fun verify(token: ByteArray, sig: ByteArray): Boolean = authorized.any { n ->
            val key = KeyFactory.getInstance("RSA").generatePublic(RSAPublicKeySpec(n, BigInteger.valueOf(65537)))
            val digestInfo = byteArrayOf(0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e, 0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14)
            runCatching { Signature.getInstance("NONEwithRSA").run { initVerify(key); update(digestInfo + token); verify(sig) } }.getOrDefault(false)
        }
    }

    /** Del formato de adbd (Base64 de la estructura mincrypt) al módulo RSA. */
    fun modulusOf(line: String): BigInteger {
        val struct = Base64.getDecoder().decode(line.substringBefore(' '))
        check(struct.size == 524)
        val words = (0..3).fold(0) { acc, k -> acc or ((struct[k].toInt() and 0xFF) shl (8 * k)) }
        check(words == 64)
        val nLe = struct.copyOfRange(8, 8 + 256)
        return BigInteger(1, nLe.reversedArray())
    }

    // ---------- El TV falso ----------

    private fun tokens(cmd: String): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var i = 0
        var inToken = false
        while (i < cmd.length) {
            val c = cmd[i]
            when {
                c == '\'' -> { inToken = true; val j = cmd.indexOf('\'', i + 1); cur.append(cmd, i + 1, j); i = j }
                c == '\\' && i + 1 < cmd.length -> { inToken = true; cur.append(cmd[i + 1]); i++ }
                c == ' ' -> { if (inToken) { out += cur.toString(); cur.clear(); inToken = false } }
                else -> { inToken = true; cur.append(c) }
            }
            i++
        }
        if (inToken) out += cur.toString()
        return out
    }

    /** La espera, fuera del cerrojo: en un equipo de verdad, una orden lenta no para a las de otra conexión. */
    fun shell(cmd: String): Pair<String, Int> = answer(cmd).also { if (cmd == "dumpsys meminfo" && slowMeminfoMs > 0) Thread.sleep(slowMeminfoMs) }

    @Synchronized
    private fun answer(cmd: String): Pair<String, Int> {
        beforeShell?.invoke(cmd)
        commands += cmd
        failing[cmd]?.let { return it }
        val a = tokens(cmd)
        fun pmList(filter: (String, Boolean) -> Boolean, needle: String?) =
            system.filter { (p, e) -> filter(p, e) && (needle == null || needle in p) }.keys.joinToString("") { "package:$it\n" }
        return when {
            a == listOf("getprop") -> props + "[ro.product.manufacturer]: [Ugoos]\n[ro.product.model]: [SK1]\n[ro.build.version.release]: [11]\n[ro.build.version.sdk]: [30]\n[ro.product.device]: [sk1]\n" to 0
            a == listOf("echo", "ok") -> "ok\n" to 0
            a.take(3) == listOf("input", "keyevent", "123") -> { field = field?.dropLast(a.size - 3); "" to 0 }
            a.take(2) == listOf("input", "keyevent") -> "" to 0
            a.take(3) == listOf("pm", "install-create", "-r") -> { staged.clear(); "Success: created install session [77]\n" to 0 }
            a.take(3) == listOf("pm", "install-write", "-S") -> { val f = files[a[6]]; if (f != null && f.size == a[3].toInt() && a[4] == "77") { staged[a[5]] = f; "Success: streamed ${f.size} bytes\n" to 0 } else "Error: failed to write\n" to 1 }
            a == listOf("pm", "install-commit", "77") -> { installed = staged.toMap(); userApps += "com.ejemplo.instalada"; "Success\n" to 0 }
            a == listOf("pm", "install-abandon", "77") -> { staged.clear(); "Success\n" to 0 }
            a == listOf("dumpsys", "media_session") -> media to 0
            a.take(2) == listOf("content", "query") -> channelRows to 0
            a.take(2) == listOf("am", "start") -> "Starting: Intent { }\n" to 0
            a.take(2) == listOf("uiautomator", "dump") -> {
                val t = field.orEmpty().replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;").replace(">", "&gt;")
                files[a[2]] = ("<?xml version='1.0' ?><hierarchy rotation=\"0\"><node index=\"0\" text=\"Otra cosa\" class=\"android.widget.TextView\" focused=\"false\" password=\"false\">" +
                    (if (field == null) "" else "<node index=\"1\" text=\"$t\" class=\"android.widget.EditText\" focused=\"true\" ${fieldPassword?.let { "password=\"$it\"" }.orEmpty()} />") + "</node></hierarchy>").toByteArray()
                "UI hierchary dumped to: ${a[2]}\n" to 0
            }
            a.firstOrNull() == "cat" && files.containsKey(a[1]) -> String(files[a[1]]!!) to 0
            a.take(2) == listOf("sh", "-c") && "uiautomator dump" in a[2] -> {
                val f = Regex("uiautomator dump (\\S+)").find(a[2])!!.groupValues[1]
                check("trap 'rm -f $f' EXIT" in a[2]) { "falta la limpieza" }
                shell("uiautomator dump $f"); commands.removeAt(commands.lastIndex)
                String(files.remove(f)!!) to 0
            }
            a.take(2) == listOf("sh", "-c") -> "hecho: ${a[2]}\n" to 3
            a.lastOrNull() == "list_apps=true" -> { val jar = files.remove(a[0].substringAfter('=')); appList?.takeIf { jar != null }?.let { it to 0 } ?: ("Aborted" to 134) }
            a.take(2) == listOf("input", "text") -> { field = field?.plus(a[2].replace("%s", " ")); "" to 0 }
            a.take(4) == listOf("pm", "list", "packages", "-3") -> userApps.joinToString("") { "package:$it versionCode:${it.length}\n" } to 0
            a.take(4) == listOf("pm", "list", "packages", "-s") -> pmList({ _, _ -> true }, null) to 0
            a.take(4) == listOf("pm", "list", "packages", "-d") -> pmList({ _, e -> !e }, a.getOrNull(4)) + userDisabled.filter { a.getOrNull(4).orEmpty() in it }.joinToString("") { "package:$it\n" } to 0
            a.take(4) == listOf("pm", "list", "packages", "-e") -> pmList({ _, e -> e }, a.getOrNull(4)) to 0
            a.take(2) == listOf("pm", "disable-user") -> change(a.last(), false)
            a.take(2) == listOf("pm", "enable") -> change(a.last(), true)
            a.take(2) == listOf("pm", "uninstall") -> if (userApps.remove(a.last())) "Success\n" to 0 else "Failure [DELETE_FAILED_INTERNAL_ERROR]\n" to 1
            a.take(3) == listOf("pm", "install", "-r") -> if (files.containsKey(a.last())) { userApps += "com.ejemplo.instalada"; "Success\n" to 0 } else "Failure [INSTALL_FAILED_INVALID_URI]\n" to 1
            a == listOf("pm", "list", "features") -> "feature:android.software.leanback\nfeature:android.hardware.type.television\n" to 0
            a == listOf("am", "get-current-user") -> "0\n" to 0
            a.take(2) == listOf("cmd", "package") && answersQueries -> query(a)
            a.take(3) == listOf("settings", "get", "secure") -> (secure[a[3]] ?: "null") + "\n" to 0
            a.take(3) == listOf("settings", "get", "global") -> (global[a[3]] ?: "null") + "\n" to 0
            a.take(3) == listOf("settings", "put", "global") -> { global[a[3]] = a[4]; "" to 0 }
            a.take(3) == listOf("settings", "delete", "global") -> { global.remove(a[3]); "Deleted 1 rows\n" to 0 }
            a.take(2) == listOf("pm", "grant") -> { granted += a[3]; "" to 0 }
            a.take(2) == listOf("pm", "revoke") -> { granted -= a[3]; "" to 0 }
            a.take(2) == listOf("pm", "clear") -> "Success\n" to 0
            a.take(2) == listOf("pm", "trim-caches") -> "" to 0
            a.take(2) == listOf("pm", "path") -> files.keys.filter { it.startsWith("/data/app/${a[2]}") }.joinToString("") { "package:$it\n" } to 0
            a == listOf("ps", "-A", "-o", "NAME") -> "NAME\ninit\ncom.netflix.ninja:remote\n" to 0
            a == listOf("dumpsys", "diskstats") -> "Package Names: [\"com.netflix.ninja\",\"org.videolan.vlc\"]\nApp Sizes: [1048576,2097152]\nApp Data Sizes: [1048576,0]\nCache Sizes: [1048576,0]\n" to 0
            a == listOf("ls", "/storage") -> "1A2B-3C4D\nemulated\nself\n" to 0
            a.take(2) == listOf("ls", "-A") -> when {
                a[2] in closedDirs -> "ls: ${a[2]}: Permission denied\n" to 1
                a[2] !in dirs -> "ls: ${a[2]}: No such file or directory\n" to 1
                else -> (files.keys + dirs).filter { it.substringBeforeLast('/') == a[2] }.joinToString("") { it.substringAfterLast('/') + "\n" } to 0
            }
            a.take(3) == listOf("stat", "-c", "%s") -> files[a[3]]?.let { "${it.size}\n" to 0 } ?: ("stat: No such file\n" to 1)
            a.firstOrNull() == "mkdir" -> if (!files.containsKey(a[1]) && dirs.add(a[1])) "" to 0 else "mkdir: exists\n" to 1
            a.take(2) == listOf("cp", "-n") -> {
                val f = files[a[2]]
                if (f == null) "cp: no such file\n" to 1
                else { if (!files.containsKey(a[3])) files[a[3]] = if (diskFull) f.copyOf(f.size / 2) else f.copyOf(); if (diskFull) "cp: No space left on device\n" to 1 else "" to 0 }
            }
            // Como toybox: si el destino existe no hace nada, deja el origen donde estaba y no da error.
            a.take(2) == listOf("mv", "-n") -> {
                val to = if (a[3] in dirs) a[3] + "/" + a[2].substringAfterLast('/') else a[3]
                if (a[2] in dirs) {
                    if (!files.containsKey(to) && to !in dirs) {
                        dirs.filter { it == a[2] || it.startsWith(a[2] + "/") }.forEach { dirs -= it; dirs += to + it.removePrefix(a[2]) }
                        files.keys.filter { it.startsWith(a[2] + "/") }.forEach { k -> files.remove(k)?.let { files[to + k.removePrefix(a[2])] = it } }
                    }
                } else if (!files.containsKey(to)) files.remove(a[2])?.let { files[to] = it }
                "" to 0
            }
            a.take(2) == listOf("cmp", "-s") -> {
                val x = files[a[2]]; val y = files[a[3]]
                if (!hasCmp) "sh: cmp: inaccessible or not found\n" to 127 else if (x == null || y == null) "" to 2 else "" to if (x.contentEquals(y)) 0 else 1
            }
            a.firstOrNull() == "rmdir" -> if ((files.keys + dirs).any { it.startsWith(a[1] + "/") }) "rmdir: not empty\n" to 1 else { dirs -= a[1]; "" to 0 }
            a.take(2) == listOf("input", "tap") -> "" to 0
            a.firstOrNull() == "screenrecord" -> if (recordFails) "not supported\n" to 1 else { files[a.last()] = ByteArray(5000) { 7 }; "" to 0 }
            a == listOf("cat", "/proc/net/dev") -> { val n = ++netReads; "Inter-| Receive | Transmit\n face |bytes\n    lo: 999999 0 0 0 0 0 0 0 999999 0\n wlan0: ${n * 100000} 1 0 0 0 0 0 0 ${n * 50000} 1 0 0\n" to 0 }
            a.take(2) == listOf("rm", "-f") -> { files.remove(a.last()); "" to 0 }
            a.firstOrNull() == "monkey" -> "Events injected: 1\n" to 0
            a.take(2) == listOf("am", "force-stop") -> "" to 0
            a.take(2) == listOf("dumpsys", "package") -> "Packages:\n  Package [${a.last()}]\n    versionCode=123 minSdk=21 targetSdk=30\n    versionName=8.1.0\n    User 0: ceDataInode=1 installed=true hidden=false suspended=false stopped=false notLaunched=false enabled=0\n      runtime permissions:\n        android.permission.CAMERA: granted=${"android.permission.CAMERA" in granted}, flags=[ USER_SET ]\n        android.permission.RECORD_AUDIO: granted=false, flags=[ ]\n\nQueries:\n" to 0
            a == listOf("uptime") -> " 10:00:00 up 3 days,  2:01,  0 users,  load average: 0.10, 0.20, 0.30\n" to 0
            a == listOf("df", "-h") -> "Filesystem Size Used Avail Use% Mounted on\n/dev/block/dm-5 25G 9.1G 16G 37% /data\n" to 0
            a == listOf("reboot") -> "" to 0
            // Monitor: /proc/stat avanza 100 jiffies de CPU ocupada y 300 libres por lectura (25 % de uso).
            a == listOf("cat", "/proc/stat") -> { val n = cpuReads++; "cpu  ${100 + n * 100} 0 0 ${700 + n * 300} 0 0 0 0 0 0\ncpu0 1 2 3 4\nintr 1 2\n" to 0 }
            a == listOf("cat", "/proc/meminfo") -> "MemTotal:        2000000 kB\nMemFree:          100000 kB\nMemAvailable:     500000 kB\nCached:           300000 kB\n" to 0
            a == listOf("df", "-k", "/data") -> "Filesystem     1K-blocks    Used Available Use% Mounted on\n/dev/block/dm-5  25000000 5000000  20000000  20% /data\n" to 0
            a == listOf("dumpsys", "thermalservice") -> if (thermalHal) "IsStatusOverride: false\nCurrent temperatures from HAL:\n\tTemperature{mValue=38.5, mType=3, mName=battery, mStatus=0}\n\tTemperature{mValue=52.0, mType=0, mName=CPU, mStatus=0}\n" to 0 else "Can't find service: thermalservice\n" to 0
            a == listOf("cat", "/sys/class/thermal/thermal_zone0/temp") -> "47000\n" to 0
            a == listOf("dumpsys", "activity", "activities") -> "ACTIVITY MANAGER ACTIVITIES\n    mResumedActivity: ActivityRecord{1a2b u0 com.netflix.ninja/.MainActivity t12}\n" to 0
            a == listOf("dumpsys", "meminfo") && meminfo != null -> meminfo!! to 0
            a == listOf("dumpsys", "battery") && battery != null -> battery!! to 0
            else -> "/system/bin/sh: ${a.firstOrNull()}: not found\n" to 127
        }
    }

    private fun query(a: List<String>): Pair<String, Int> {
        fun comp(l: List<String>) = l.joinToString("") { "  priority=0 preferredOrder=0 match=0x108000 specificIndex=-1 isDefault=false\n  $it/.Main\n" }.ifEmpty { "No activities found\n" }
        val broken = breaksHome?.let { system[it] == false } == true
        return when {
            "resolve-activity" in a -> (if (broken) "No activity found\n" else comp(listOf(home))) to 0
            "android.intent.category.HOME" in a -> comp(listOf(home)) to 0
            "android.intent.category.LEANBACK_LAUNCHER" in a -> comp(icons.filter { system[it] != false }) to 0
            "android.media.tv.TvInputService" in a -> comp(inputs) to 0
            else -> comp(emptyList()) to 0
        }
    }

    private fun change(pkg: String, to: Boolean): Pair<String, Int> {
        if (pkg in userApps) { if (to) userDisabled -= pkg else userDisabled += pkg; return "Package $pkg new state\n" to 0 }
        if (pkg !in system) return "Error: Unknown package: $pkg\n" to 0
        system[pkg] = to
        return "Package $pkg new state: ${if (to) "enabled" else "disabled-user"}\n" to 0
    }

    companion object {
        const val CNXN = 0x4e584e43
        const val OPEN = 0x4e45504f
        const val OKAY = 0x59414b4f
        const val CLSE = 0x45534c43
        const val WRTE = 0x45545257
        const val AUTH = 0x48545541
        const val STLS = 0x534c5453
        /** `dumpsys battery` de un TV Box sin batería. */
        const val tvBoxBatteryText = "Current Battery Service state:\n  AC powered: true\n  USB powered: false\n  present: false\n  level: 0\n  scale: 100\n  temperature: 0\n"
    }
}
