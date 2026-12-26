package com.allthis.ios.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * El turno para transcribir: iOS no deja varias a la vez, se pidan desde la Grabadora o dictando en la bandeja, y siguen aunque se salga
 * de la pantalla. En el hilo principal.
 */
object Transcripts {
    private class Ask(val path: String, val onResult: (String?, String?) -> Unit) { var done = false }
    /** Pasado este tiempo sin respuesta, el turno se da por perdido: se dice y pasa al siguiente. */
    internal const val LOST_MS = 10 * 60_000L
    /** Se cambia en las pruebas. */
    internal var clock: () -> Long = { Store.now() }
    private var now: Ask? = null
    private var since = 0L
    private val waiting = ArrayDeque<Ask>()
    private val _busy = MutableStateFlow<String?>(null)
    /** Ruta de lo que se está transcribiendo. */
    val busy: StateFlow<String?> = _busy

    /** Transcribe [path] cuando le toque. */
    fun ask(path: String, onResult: (String?, String?) -> Unit) {
        waiting += Ask(path, onResult)
        if (now == null) next() else check()
    }

    /** Suelta el turno si iOS no contesta. La app lo mira cada minuto con ella abierta: si no, los botones que esperan el turno no volverían. */
    fun check() {
        val a = now ?: return
        if (clock() - since > LOST_MS) finish(a, null, "El iPhone no ha contestado. Vuelve a intentarlo.")
    }

    private fun finish(a: Ask, t: String?, err: String?) {
        if (a.done) return
        a.done = true
        // Primero se apunta el resultado: quien pide la siguiente nota de su cola se pone detrás de los que ya esperaban.
        try { a.onResult(t, err) } finally { if (now === a) next() }
    }

    private fun next() {
        val a = waiting.removeFirstOrNull(); now = a; _busy.value = a?.path
        if (a == null) return
        since = clock()
        Device.transcribe(a.path) { t, err -> finish(a, t, err) }
    }

    /** Solo para las pruebas. */
    internal fun reset() { now = null; waiting.clear(); _busy.value = null; clock = { Store.now() } }
}
