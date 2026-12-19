package com.allthis.ios.adb

import com.allthis.ios.res.Res
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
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
    /** Ratón: el botón principal se mantiene apretado, para arrastrar. */
    val holding: Boolean = false,
    val session: MirrorSession? = null,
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
    @Volatile private var closed = false

    fun attach(s: VideoSink) { if (closed) return; wanted = s; askKey() }
    fun detach(s: VideoSink) { if (wanted === s) wanted = null }

    /** Desde aquí no dibuja nada más, aunque queden cuadros por leer. */
    fun close() { closed = true; wanted = null }

    fun packet(p: ScrcpyEvent.Packet) {
        if (closed) return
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
 * Una sesión con un TV: su cola de órdenes, su vídeo y su conexión son solo suyos. Quien tiene un gesto a medias se queda con la sesión en
 * la que empezó: si entretanto se cambia de TV o de modo, ese gesto no llega a la nueva.
 */
internal class MirrorSession(val id: Int, val device: TvDevice, val mode: MirrorMode, private val publish: ((MirrorState) -> MirrorState) -> Unit) {
    private sealed interface Order {
        data class Raw(val bytes: ByteArray, val move: Boolean = false) : Order
        /** [press]: aprieta o suelta un botón; no se junta con los movimientos. */
        data class Mouse(val buttons: Int, val dx: Int, val dy: Int, val wheel: Int, val press: Boolean = false) : Order
    }
    private class Queue(val list: List<Order>, val closed: Boolean)

    private val pending = MutableStateFlow(Queue(emptyList(), false))
    private val wake = Channel<Unit>(Channel.CONFLATED)
    /** Se completa cuando, ya cerrada, ha salido la última orden. */
    val drained = CompletableDeferred<Unit>()
    @Volatile var sending = false; private set
    @Volatile private var holding = false
    @Volatile private var finger: Pair<Int, Int>? = null
    @Volatile private var size: Pair<Int, Int>? = null
    val feed = VideoFeed { push(Order.Raw(ScrcpyControl.resetVideo())) }

    fun resized(w: Int, h: Int) { size = w to h; publish { it.copy(live = true, status = null, width = w, height = h) } }

    /** Los movimientos que aún no han salido se juntan: con una Wi-Fi lenta, el puntero no va con retraso. Las pulsaciones, nunca. */
    private fun push(o: Order) {
        pending.update { q ->
            if (q.closed) return
            val last = q.list.lastOrNull()
            Queue(when {
                last is Order.Mouse && o is Order.Mouse && !last.press && !o.press && last.buttons == o.buttons -> q.list.dropLast(1) + o.copy(dx = last.dx + o.dx, dy = last.dy + o.dy, wheel = last.wheel + o.wheel)
                last is Order.Raw && o is Order.Raw && last.move && o.move -> q.list.dropLast(1) + o
                else -> q.list + o
            }, false)
        }
        wake.trySend(Unit)
    }

    /** No admite nada más y, si quedaba un botón o un dedo apretado en el TV, lo suelta. */
    fun close() {
        val release = listOfNotNull(
            if (holding) Order.Mouse(0, 0, 0, 0, press = true) else null,
            finger?.let { (x, y) -> size?.let { (w, h) -> Order.Raw(ScrcpyControl.touch(ScrcpyControl.Touch.Up, x, y, w, h)) } },
        )
        pending.update { if (it.closed) it else Queue(it.list + release, true) }
        holding = false; finger = null
        feed.close()
        wake.trySend(Unit)
    }

    suspend fun sendOrders(control: AdbMux.Stream) {
        sending = true
        try {
            while (true) {
                val q = pending.getAndUpdate { Queue(emptyList(), it.closed) }
                for (o in q.list) when (o) {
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
                if (q.closed) return
                wake.receive()
            }
        } finally { drained.complete(Unit) }
    }

    /** Toque en un punto de la imagen, de 0 a 1 en cada lado. */
    fun touch(action: ScrcpyControl.Touch, x: Float, y: Float) {
        val (w, h) = size ?: return
        if (action != ScrcpyControl.Touch.Down && finger == null) return
        val px = (x * w).toInt().coerceIn(0, w - 1)
        val py = (y * h).toInt().coerceIn(0, h - 1)
        finger = if (action == ScrcpyControl.Touch.Up) null else px to py
        push(Order.Raw(ScrcpyControl.touch(action, px, py, w, h), move = action == ScrcpyControl.Touch.Move))
    }

    private val held: Int get() = if (holding) 1 else 0
    private fun hold(on: Boolean) { holding = on; publish { it.copy(holding = on) } }
    fun mouseMove(dx: Int, dy: Int) { if (dx != 0 || dy != 0) push(Order.Mouse(held, dx, dy, 0)) }
    fun mouseWheel(steps: Int) { if (steps != 0) push(Order.Mouse(held, 0, 0, steps)) }
    fun mouseClick(secondary: Boolean = false) {
        push(Order.Mouse(if (secondary) 2 else 1, 0, 0, 0, press = true)); push(Order.Mouse(0, 0, 0, 0, press = true)); hold(false)
    }
    /** Aprieta o suelta el botón principal sin moverse: entre medias, deslizar arrastra. */
    fun mouseHold(on: Boolean) {
        if (mode != MirrorMode.Mouse || holding == on) return
        hold(on); push(Order.Mouse(held, 0, 0, 0, press = true))
    }
}

/**
 * Pantalla del TV en directo y ratón (19-dic), con el programa oficial de scrcpy en el TV. Va por una conexión ADB aparte, para que el
 * mando y lo demás sigan funcionando. La imagen no se guarda ni sale de la red. Al apagarlo o salir de la pestaña, todo se cierra.
 */
internal class TvMirror(private val c: DeviceToolsController, private val clock: () -> Long) {
    private val _state = MutableStateFlow(MirrorState())
    val state: StateFlow<MirrorState> = _state.asStateFlow()
    // Propio: al salir de la pantalla aún hay que soltar el botón y cerrar. Cada sesión termina sola poco después de [stop].
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null

    fun start(mode: MirrorMode) {
        if (_state.value.mode == mode) return
        val d = c.activeDevice ?: return c.say("Conecta primero un equipo")
        stop()
        // Solo la sesión actual puede cambiar lo que se ve: lo que llegue tarde de otra se descarta.
        lateinit var s: MirrorSession
        s = MirrorSession(Random.nextInt(0, Int.MAX_VALUE), d, mode) { f -> _state.update { if (it.session === s) f(it) else it } }
        _state.value = MirrorState(mode = mode, status = "Preparando", session = s)
        job = scope.launch {
            val error = try { run(s); null } catch (e: CancellationException) { throw e }
                catch (e: AdbUnavailableException) { e.message } catch (e: Exception) { "No se ha podido abrir la pantalla del TV" }
            s.close()
            _state.update { if (it.session === s) MirrorState(error = error ?: "El TV ha cerrado la conexión") else it }
            clean(s)
        }
    }

    fun stop() {
        val s = _state.value.session
        val j = job; job = null
        _state.value = MirrorState()
        if (s == null || j == null) return
        s.close()
        scope.launch {
            if (s.sending) withTimeoutOrNull(closeMs) { s.drained.await() }
            j.cancelAndJoin()
            clean(s)
        }
    }

    /** El programa se borra solo al arrancar; esto es por si no llegó a hacerlo. Nunca se manda a otro TV. */
    private fun clean(s: MirrorSession) { if (c.activeDevice?.id == s.device.id) c.quietShell(Scrcpy.remove(s.id)) }

    private suspend fun run(s: MirrorSession) {
        val server = official()
        val client = c.dial(s.device) { _state.update { if (it.session === s) it.copy(status = "Acepta en el TV «¿Permitir la depuración?»") else it } }
        try {
            client.push(server, Scrcpy.remotePath(s.id), (clock() / 1000).toInt())?.let { throw AdbUnavailableException("El TV no ha aceptado el programa: $it") }
            coroutineScope { session(AdbMux(client, this).also { it.start() }, s) }
        } finally { client.close() }
    }

    /** Arranca el programa y espera a que abra su puerta. */
    private suspend fun CoroutineScope.launchServer(mux: AdbMux, id: Int, video: Boolean): AdbMux.Stream {
        val process = mux.open("shell:" + Scrcpy.start(id, video).text) ?: throw AdbUnavailableException("El TV no deja abrir el programa")
        val ended = CompletableDeferred<Unit>()
        launch { while (process.next() != null) Unit; ended.complete(Unit) }
        // El programa tarda en ponerse a escuchar: se prueba hasta que conteste o se cierre.
        var first: AdbMux.Stream? = null
        var tries = 0
        while (first == null) {
            if (ended.isCompleted || tries++ > 60) throw AdbUnavailableException(cannotRun)
            first = mux.open(Scrcpy.socket(id)) ?: run { delay(retryMs); null }
        }
        return first
    }

    /**
     * Pega [text] en el campo abierto del TV, con tildes y eñes: pasa por su portapapeles, que se vacía después.
     * @return el problema, o null si el TV ha contestado que lo ha recibido.
     */
    suspend fun paste(d: TvDevice, text: String): String? {
        val id = Random.nextInt(0, Int.MAX_VALUE)
        val client = try { c.dial(d) {} } catch (e: AdbUnavailableException) { return e.message ?: "No se ha podido abrir la conexión" }
        return try {
            client.push(official(), Scrcpy.remotePath(id), (clock() / 1000).toInt())?.let { return "El TV no ha aceptado el programa: $it" }
            val done = withTimeoutOrNull(pasteMs) {
                coroutineScope {
                    val control = launchServer(AdbMux(client, this).also { it.start() }, id, video = false)
                    var got = 0
                    suspend fun wait(n: Int) { while (got < n) got += control.next()?.size ?: throw AdbUnavailableException("El TV ha cerrado la conexión") }
                    control.write(ScrcpyControl.setClipboard(1, text, paste = true))
                    wait(ScrcpyVideoParser.preambleSize + ackSize)
                    delay(clearMs)
                    control.write(ScrcpyControl.setClipboard(2, "", paste = false))
                    wait(ScrcpyVideoParser.preambleSize + 2 * ackSize)
                    coroutineContext.cancelChildren()
                    true
                }
            }
            if (done == null) "El TV no ha contestado" else null
        } catch (e: AdbUnavailableException) { e.message ?: "El TV ha cerrado la conexión" } finally { client.close() }
    }

    private suspend fun CoroutineScope.session(mux: AdbMux, s: MirrorSession) {
        val first = launchServer(mux, s.id, s.mode == MirrorMode.Screen)
        val control = if (s.mode == MirrorMode.Screen) mux.open(Scrcpy.socket(s.id)) ?: throw AdbUnavailableException(cannotRun) else first
        if (s.mode == MirrorMode.Mouse) control.write(ScrcpyControl.mouseCreate())
        launch { s.sendOrders(control) }
        if (s.mode == MirrorMode.Mouse) {
            // Primero llegan el aviso y el nombre del equipo; después, nada mientras funcione.
            var got = 0
            while (true) {
                val n = control.next()?.size ?: throw AdbUnavailableException("Este TV no admite el ratón")
                got += n
                if (got >= ScrcpyVideoParser.preambleSize) _state.update { if (it.session === s) it.copy(live = true, status = null) else it }
            }
        }
        launch { while (control.next() != null) Unit; throw AdbUnavailableException("El TV ha cerrado la pantalla") }
        val parser = ScrcpyVideoParser(ScrcpyVideoParser.preambleSize)
        while (true) {
            for (e in parser.feed(first.next() ?: throw AdbUnavailableException("El TV ha cerrado la pantalla"))) when (e) {
                is ScrcpyEvent.Codec -> if (!e.h264) throw AdbUnavailableException("El TV envía un vídeo que esta app no entiende")
                is ScrcpyEvent.Size -> s.resized(e.width, e.height)
                is ScrcpyEvent.Packet -> s.feed.packet(e)
            }
        }
    }

    companion object {
        private const val cannotRun = "Este TV no deja abrir su pantalla desde el iPhone. El mando y la captura siguen funcionando."
        internal var retryMs = 100L
        /** Lo que se deja al TV para pegar antes de vaciar su portapapeles. */
        internal var clearMs = 1_500L
        private const val pasteMs = 20_000L
        /** Respuesta del portapapeles: tipo (1) y número (8). */
        private const val ackSize = 9
        /** Lo que se espera a que salga la última orden antes de cortar. */
        private const val closeMs = 700L
        /** Solo para pruebas: en la app se lee de los recursos. */
        internal var loadServer: (suspend () -> ByteArray)? = null

        /** El programa, comprobado: si no es el oficial, no se usa. */
        @OptIn(ExperimentalResourceApi::class)
        internal suspend fun official(): ByteArray = (loadServer?.invoke() ?: Res.readBytes(Scrcpy.resource)).also {
            if (!Scrcpy.isOfficial(it)) throw AdbUnavailableException("El programa para el TV no es el original: no se envía")
        }
    }
}
