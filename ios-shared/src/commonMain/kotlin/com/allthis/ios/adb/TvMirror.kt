package com.allthis.ios.adb

import com.allthis.ios.res.Res
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.ExperimentalResourceApi
import kotlin.concurrent.Volatile
import kotlin.random.Random

internal enum class MirrorMode { Screen, Mouse }

internal data class MirrorState(
    /** null = apagado. */
    val mode: MirrorMode? = null,
    /** true cuando el TV ya responde; antes se está preparando. */
    val live: Boolean = false,
    val status: String? = null,
    val error: String? = null,
    val width: Int = 0,
    val height: Int = 0,
)

/** Quien dibuja el vídeo. Se le llama siempre desde el mismo hilo de trabajo. */
internal interface VideoSink {
    fun config(sps: ByteArray, pps: ByteArray)
    /** [avcc]: cuadro con las longitudes delante. @return false si no se ha podido dibujar: se pide un cuadro completo. */
    fun frame(avcc: ByteArray, key: Boolean): Boolean
}

/** Une el vídeo que llega con la vista que esté en pantalla, que puede aparecer tarde o cambiar. */
internal class VideoFeed(private val askKey: () -> Unit) {
    @Volatile private var wanted: VideoSink? = null
    private var current: VideoSink? = null
    private var sps: ByteArray? = null
    private var pps: ByteArray? = null
    private var waitKey = true

    fun attach(s: VideoSink) { wanted = s; askKey() }
    fun detach(s: VideoSink) { if (wanted === s) wanted = null }

    fun packet(p: ScrcpyEvent.Packet) {
        H264.parameter(p.data, H264.sps)?.let { sps = it }
        H264.parameter(p.data, H264.pps)?.let { pps = it }
        val sink = wanted ?: return
        if (p.config || sink !== current) {
            val a = sps ?: return; val b = pps ?: return
            sink.config(a, b); current = sink; waitKey = true
            if (p.config) return
        }
        if (waitKey && !p.key) return
        val frame = H264.avcc(p.data)
        if (frame.isEmpty()) return
        waitKey = !sink.frame(frame, p.key)
        if (waitKey) askKey()
    }
}

/**
 * Pantalla del TV en directo y ratón (19-dic), con el programa oficial de scrcpy en el TV. Va por una conexión ADB aparte, para que el
 * mando y lo demás sigan funcionando. La imagen no se guarda ni sale de la red. Al apagarlo o salir de la pestaña, todo se cierra.
 */
internal class TvMirror(private val c: DeviceToolsController, private val scope: CoroutineScope, private val clock: () -> Long) {
    private sealed interface Order {
        data class Raw(val bytes: ByteArray, val move: Boolean = false) : Order
        data class Mouse(val buttons: Int, val dx: Int, val dy: Int, val wheel: Int) : Order
    }

    private val _state = MutableStateFlow(MirrorState())
    val state: StateFlow<MirrorState> = _state.asStateFlow()
    private var job: Job? = null
    private val pending = MutableStateFlow<List<Order>>(emptyList())
    private val wake = Channel<Unit>(Channel.CONFLATED)
    val feed = VideoFeed { push(Order.Raw(ScrcpyControl.resetVideo())) }

    fun start(mode: MirrorMode) {
        if (_state.value.mode != null) return
        val d = c.activeDevice ?: return c.say("Conecta primero un equipo")
        pending.value = emptyList()
        _state.value = MirrorState(mode = mode, status = "Preparando")
        job = scope.launch(Dispatchers.Default) {
            val error = try { run(d, mode); null } catch (e: CancellationException) { throw e }
                catch (e: AdbUnavailableException) { e.message } catch (e: Exception) { "No se ha podido abrir la pantalla del TV" }
            _state.value = MirrorState(error = error ?: "El TV ha cerrado la conexión")
            c.quietShell(Scrcpy.remove())
        }
    }

    fun stop() {
        val on = _state.value.mode != null
        job?.cancel(); job = null
        _state.value = MirrorState()
        if (on) c.quietShell(Scrcpy.remove())
    }

    @OptIn(ExperimentalResourceApi::class)
    private suspend fun run(d: TvDevice, mode: MirrorMode) {
        val server = loadServer?.invoke() ?: Res.readBytes(Scrcpy.resource)
        if (!Scrcpy.isOfficial(server)) throw AdbUnavailableException("El programa para el TV no es el original: no se envía")
        val client = c.dial(d) { _state.update { it.copy(status = "Acepta en el TV «¿Permitir la depuración?»") } }
        try {
            client.push(server, Scrcpy.remotePath, (clock() / 1000).toInt())?.let { throw AdbUnavailableException("El TV no ha aceptado el programa: $it") }
            coroutineScope { session(AdbMux(client, this).also { it.start() }, mode) }
        } finally { client.close() }
    }

    private suspend fun CoroutineScope.session(mux: AdbMux, mode: MirrorMode) {
        val scid = Random.nextInt(0, Int.MAX_VALUE)
        val process = mux.open("shell:" + Scrcpy.start(scid, mode == MirrorMode.Screen).text) ?: throw AdbUnavailableException("El TV no deja abrir el programa")
        val ended = CompletableDeferred<Unit>()
        launch { while (process.next() != null) Unit; ended.complete(Unit) }
        // El programa tarda en ponerse a escuchar: se prueba hasta que conteste o se cierre.
        var first: AdbMux.Stream? = null
        var tries = 0
        while (first == null) {
            if (ended.isCompleted || tries++ > 60) throw AdbUnavailableException(cannotRun)
            first = mux.open(Scrcpy.socket(scid)) ?: run { delay(retryMs); null }
        }
        val control = if (mode == MirrorMode.Screen) mux.open(Scrcpy.socket(scid)) ?: throw AdbUnavailableException(cannotRun) else first
        if (mode == MirrorMode.Mouse) control.write(ScrcpyControl.mouseCreate())
        launch { sendOrders(control) }
        if (mode == MirrorMode.Mouse) {
            // Primero llegan el aviso y el nombre del equipo; después, nada mientras funcione.
            var got = 0
            while (true) {
                val n = control.next()?.size ?: throw AdbUnavailableException("Este TV no admite el ratón")
                got += n
                if (got >= ScrcpyVideoParser.preambleSize) _state.update { it.copy(live = true, status = null) }
            }
        }
        launch { while (control.next() != null) Unit; throw AdbUnavailableException("El TV ha cerrado la pantalla") }
        val parser = ScrcpyVideoParser(ScrcpyVideoParser.preambleSize)
        while (true) {
            for (e in parser.feed(first.next() ?: throw AdbUnavailableException("El TV ha cerrado la pantalla"))) when (e) {
                is ScrcpyEvent.Codec -> if (!e.h264) throw AdbUnavailableException("El TV envía un vídeo que esta app no entiende")
                is ScrcpyEvent.Size -> _state.update { it.copy(live = true, status = null, width = e.width, height = e.height) }
                is ScrcpyEvent.Packet -> feed.packet(e)
            }
        }
    }

    // ---------- Órdenes ----------

    /** Los movimientos que aún no han salido se juntan: con una Wi-Fi lenta, el puntero no va con retraso. Las pulsaciones, nunca. */
    private fun push(o: Order) {
        if (_state.value.mode == null) return
        pending.update { list ->
            val last = list.lastOrNull()
            when {
                last is Order.Mouse && o is Order.Mouse && last.buttons == o.buttons -> list.dropLast(1) + o.copy(dx = last.dx + o.dx, dy = last.dy + o.dy, wheel = last.wheel + o.wheel)
                last is Order.Raw && o is Order.Raw && last.move && o.move -> list.dropLast(1) + o
                else -> list + o
            }
        }
        wake.trySend(Unit)
    }

    private suspend fun sendOrders(control: AdbMux.Stream) {
        while (true) {
            for (o in pending.getAndUpdate { emptyList() }) when (o) {
                is Order.Raw -> if (!control.write(o.bytes)) return
                is Order.Mouse -> {
                    // Un informe de ratón llega hasta 127: lo que pase se reparte en varios.
                    var (x, y, w) = Triple(o.dx, o.dy, o.wheel)
                    do {
                        if (!control.write(ScrcpyControl.mouseInput(o.buttons, x, y, w))) return
                        x -= x.coerceIn(-127, 127); y -= y.coerceIn(-127, 127); w -= w.coerceIn(-127, 127)
                    } while (x != 0 || y != 0 || w != 0)
                }
            }
            wake.receive()
        }
    }

    /** Toque en un punto de la imagen, de 0 a 1 en cada lado. */
    fun touch(action: ScrcpyControl.Touch, x: Float, y: Float) {
        val s = _state.value
        if (!s.live || s.width == 0) return
        val px = (x * s.width).toInt().coerceIn(0, s.width - 1)
        val py = (y * s.height).toInt().coerceIn(0, s.height - 1)
        push(Order.Raw(ScrcpyControl.touch(action, px, py, s.width, s.height), move = action == ScrcpyControl.Touch.Move))
    }

    fun mouseMove(dx: Int, dy: Int) { if (dx != 0 || dy != 0) push(Order.Mouse(0, dx, dy, 0)) }
    fun mouseWheel(steps: Int) { if (steps != 0) push(Order.Mouse(0, 0, 0, steps)) }
    fun mouseClick(secondary: Boolean = false) { push(Order.Mouse(if (secondary) 2 else 1, 0, 0, 0)); push(Order.Mouse(0, 0, 0, 0)) }

    companion object {
        private const val cannotRun = "Este TV no deja abrir su pantalla desde el iPhone. El mando y la captura siguen funcionando."
        internal var retryMs = 100L
        /** Solo para pruebas: en la app se lee de los recursos. */
        internal var loadServer: (suspend () -> ByteArray)? = null
    }
}
