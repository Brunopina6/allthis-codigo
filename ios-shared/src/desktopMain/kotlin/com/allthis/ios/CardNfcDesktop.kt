package com.allthis.ios.data

/** Doble para las pruebas de escritorio: el aparato, la firma y el resultado se fijan a mano. */
actual object CardNfc {
    var current = NfcEnv(hardware = false, declared = true, signature = null)
    /** Resultados que dará el lector, en orden; sin ninguno, se queda esperando (como iOS hasta que se acerca una tarjeta). */
    val next = ArrayDeque<NfcOutcome>()
    var opened = 0
    var cancelled = 0
    private var waiting: ((NfcOutcome) -> Unit)? = null

    actual fun env(): NfcEnv = current
    actual fun detect(onResult: (NfcOutcome) -> Unit) {
        if (!BatNfc.canScan(current)) return
        opened++
        next.removeFirstOrNull()?.let(onResult) ?: run { waiting = onResult }
    }
    actual fun cancel() { cancelled++; waiting?.also { waiting = null }?.invoke(NfcOutcome.Cancelled) }
    fun reset() { current = NfcEnv(false, true, null); next.clear(); opened = 0; cancelled = 0; waiting = null }
}
