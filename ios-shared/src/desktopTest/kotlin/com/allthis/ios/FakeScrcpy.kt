package com.allthis.ios

import com.allthis.ios.data.Digests
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import kotlin.concurrent.thread

/**
 * El programa de scrcpy 5.1 tal como se comporta con `tunnel_forward=true` y sin sonido, según su código: acepta primero el canal de
 * vídeo (si lo hay) y después el de control; avisa con un byte al aceptar el primero y manda el nombre del equipo cuando están todos.
 */
class FakeScrcpy(private val width: Int = 1280, private val height: Int = 720, private val uhid: Boolean = true, private val busyTries: Int = 2, private val codec: Int = 0x68323634) {
    interface Channel { fun write(data: ByteArray); fun end() }

    @Volatile var command = ""
    @Volatile var jarSha = ""
    @Volatile private var process: Channel? = null
    @Volatile private var tries = 0
    private val sockets = CopyOnWriteArrayList<Channel>()
    /** Órdenes recibidas por el canal de control, ya separadas. */
    val control = CopyOnWriteArrayList<ByteArray>()
    private val buffer = ByteArrayOutputStream()
    private val video = LinkedBlockingQueue<ByteArray>()
    val openSockets: Int get() = sockets.size

    private fun option(k: String) = command.split(' ').firstOrNull { it.startsWith("$k=") }?.substringAfter('=')
    private val hasVideo get() = option("video") != "false"

    fun run(cmd: String, jar: ByteArray, p: Channel) { command = cmd; jarSha = Digests.sha256(jar); tries = 0; sockets.clear(); process = p }

    fun accepts(name: String): Boolean {
        if (process == null || name != "scrcpy_" + option("scid")) return false
        if (tries++ < busyTries) return false // aún no ha abierto su puerta
        return sockets.size < if (hasVideo) 2 else 1
    }

    fun accepted(c: Channel) {
        sockets += c
        val all = sockets.size == if (hasVideo) 2 else 1
        thread(isDaemon = true) {
            runCatching {
                if (sockets.size == 1 || c === sockets[0]) c.write(byteArrayOf(0))
                if (all) {
                    sockets[0].write("Salón".toByteArray().copyOf(64))
                    if (hasVideo) {
                        sockets[0].write(be { writeInt(codec) })
                        sockets[0].write(size(width, height))
                        while (true) sockets[0].write(video.take())
                    }
                }
            }
        }
    }

    fun received(d: ByteArray) = synchronized(buffer) {
        buffer.write(d)
        while (true) {
            val b = buffer.toByteArray()
            val n = length(b) ?: break
            if (b.size < n) break
            control += b.copyOf(n)
            buffer.reset(); buffer.write(b, n, b.size - n)
            // Portapapeles: contesta con el mismo número. Desde otro hilo, como el de verdad.
            if (b[0].toInt() == 9) { val ack = byteArrayOf(1) + b.copyOfRange(1, 9); thread(isDaemon = true) { runCatching { sockets.last().write(ack) } } }
            // Sin acceso a /dev/uhid, el programa cierra el control.
            if (b[0].toInt() == 12 && !uhid) sockets.forEach { it.end() }
        }
    }

    private fun length(b: ByteArray): Int? {
        fun u16(o: Int) = ((b[o].toInt() and 0xFF) shl 8) or (b[o + 1].toInt() and 0xFF)
        if (b.isEmpty()) return null
        return when (b[0].toInt()) {
            2 -> 32
            9 -> { if (b.size < 14) return null; 14 + (u16(10) shl 16) + u16(12) }
            12 -> { if (b.size < 8) return null; val n = b[7].toInt(); if (b.size < 10 + n) return null; 10 + n + u16(8 + n) }
            13 -> { if (b.size < 5) return null; 5 + u16(3) }
            17 -> 1
            else -> error("orden desconocida ${b[0]}")
        }
    }

    fun send(config: Boolean, key: Boolean, pts: Long, data: ByteArray) { video += packet(config, key, pts, data) }
    fun raw(b: ByteArray) { video += b }
    fun resize(w: Int, h: Int) { video += size(w, h) }
    fun die() { sockets.forEach { it.end() }; process?.end() }

    companion object {
        fun be(block: DataOutputStream.() -> Unit): ByteArray = ByteArrayOutputStream().also { DataOutputStream(it).block() }.toByteArray()
        fun size(w: Int, h: Int) = be { writeInt(1 shl 31); writeInt(w); writeInt(h) }
        fun packet(config: Boolean, key: Boolean, pts: Long, data: ByteArray) =
            be { writeLong((if (config) 1L shl 62 else 0L) or (if (key) 1L shl 61 else 0L) or pts); writeInt(data.size); write(data) }
    }
}
