package com.allthis.ios.adb

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.TimeSource

/**
 * Varios canales a la vez sobre una conexión ADB que se dedica solo a esto (vídeo, control y salida del programa). [AdbClient] lleva uno
 * cada vez; aquí un único lector reparte lo que llega y las escrituras van en fila. Vive dentro de [scope]: si algo falla, se cancela
 * entero. Quien la abre cierra el [AdbClient].
 */
internal class AdbMux(private val client: AdbClient, private val scope: CoroutineScope) {
    inner class Stream internal constructor(private val local: Int) {
        internal var remote = 0
        internal val opened = CompletableDeferred<Boolean>()
        internal val inbox = Channel<ByteArray>(maxPending)
        internal val acks = Channel<Unit>(Channel.CONFLATED)
        private val writing = Mutex()

        /** Siguiente trozo, o null si el TV ha cerrado. El TV no manda otro hasta que este se ha leído (control de flujo de ADB). */
        suspend fun next(): ByteArray? {
            val d = inbox.receiveCatching().getOrNull() ?: return null
            send(AdbMessage(AdbWire.cmdOkay, local, remote))
            return d
        }

        /** @return false si el TV ya ha cerrado este canal; el motivo lo da quien lo lee. */
        suspend fun write(data: ByteArray): Boolean = writing.withLock {
            var off = 0
            while (off < data.size) {
                val n = minOf(client.peerMaxData, data.size - off)
                send(AdbMessage(AdbWire.cmdWrte, local, remote, data.copyOfRange(off, off + n)))
                off += n
                val ok = withTimeoutOrNull(AdbClient.stepTimeoutMs) { acks.receiveCatching().isSuccess }
                if (ok == null) throw AdbUnavailableException("El TV ha dejado de aceptar órdenes")
                if (!ok) return false
            }
            true
        }

        suspend fun close() { if (forget(local)) runCatching { send(AdbMessage(AdbWire.cmdClse, local, remote)) } }

        internal fun ended() { opened.complete(false); inbox.close(); acks.close() }
    }

    private val lock = Mutex()
    private val streams = HashMap<Int, Stream>()
    // Números propios, lejos de los que ya ha usado la conexión para enviar el programa.
    private var nextLocal = 10_000
    private val sending = Mutex()
    private var lastSeen = TimeSource.Monotonic.markNow()

    private suspend fun send(m: AdbMessage) = sending.withLock { client.send(m) }
    private suspend fun forget(id: Int) = lock.withLock { streams.remove(id) != null }

    fun start() {
        scope.launch { read() }
        // Una pantalla quieta no manda nada: se pregunta de vez en cuando para distinguirla de una conexión caída.
        scope.launch {
            while (true) {
                delay(pingMs)
                if (lastSeen.elapsedNow().inWholeMilliseconds >= pingMs) open("shell:true")?.close()
            }
        }
    }

    private suspend fun read() {
        try {
            while (true) {
                val m = try { client.receive(deadMs) } catch (e: AdbTimeoutException) { throw AdbUnavailableException("El TV ha dejado de responder") }
                lastSeen = TimeSource.Monotonic.markNow()
                val s = lock.withLock { streams[m.arg1] }
                when (m.command) {
                    AdbWire.cmdOkay -> if (s != null) { if (!s.opened.isCompleted) { s.remote = m.arg0; s.opened.complete(true) } else s.acks.trySend(Unit) }
                    AdbWire.cmdWrte -> if (s != null && !s.inbox.trySend(m.data).isSuccess) throw AdbUnavailableException("El TV no respeta el protocolo")
                    AdbWire.cmdClse -> if (s != null) { forget(m.arg1); s.ended() }
                    else -> Unit
                }
            }
        } finally {
            withContext(NonCancellable) { lock.withLock { streams.values.forEach { it.ended() }; streams.clear() } }
        }
    }

    /** Abre un servicio del TV, o null si lo rechaza (por ejemplo, porque todavía no escucha nadie). */
    suspend fun open(service: String): Stream? {
        val s = lock.withLock { val id = nextLocal++; id to Stream(id).also { streams[id] = it } }
        send(AdbMessage(AdbWire.cmdOpen, s.first, 0, (service + "\u0000").encodeToByteArray()))
        return s.second.takeIf { withTimeoutOrNull(AdbClient.stepTimeoutMs) { it.opened.await() } == true }
    }

    companion object {
        /** ADB manda un trozo y espera: más pendientes es que el otro lado no cumple. */
        private const val maxPending = 4
        /** Se pueden acortar en las pruebas. */
        internal var pingMs = 10_000L
        internal var deadMs = 25_000L
    }
}
