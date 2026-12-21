package com.allthis.ios.data

// Dobles deterministas de Inicio y ajustes (plan 3.6) para las pruebas en el ordenador: lo que haría iOS se fija a mano.

actual object ScreenGuard {
    /** En las pruebas: lo último que pidió la app. */
    var on = false
    actual fun set(on: Boolean) { this.on = on }
    /** Pruebas: simula que empieza o termina una grabación de pantalla. */
    fun capture(active: Boolean) { ScreenCaptureState._captured.value = active }
    /** Pruebas: ¿estaría puesta la tapa opaca ahora? */
    val covered: Boolean get() = PrivacyCoverLogic.mode(on, false, false, ScreenCaptureState.captured.value) == CoverMode.OPAQUE
}

actual object WidgetFolder {
    /** Qué devuelve el selector (null = se cancela). */
    var pickResult: FolderPick? = FolderPick("marcador-prueba", "Scriptable")
    var pickError: String? = null
    /** Lo escrito, por «marcador/archivo». */
    val written = mutableMapOf<String, String>()
    /** Si se da, la escritura falla con este texto. */
    var failWith: String? = null
    /** Si se da, la escritura dice que el marcador estaba caducado y devuelve este nuevo. */
    var renewTo: String? = null

    actual fun pick(onResult: (FolderPick?, String?) -> Unit) = onResult(pickResult, pickError)

    actual fun write(bookmark: String, fileName: String, text: String): FolderWrite {
        failWith?.let { return FolderWrite(false, error = it) }
        val b = renewTo ?: bookmark
        written["$b/$fileName"] = text
        return FolderWrite(true, bookmark = renewTo)
    }

    fun reset() { pickResult = FolderPick("marcador-prueba", "Scriptable"); pickError = null; written.clear(); failWith = null; renewTo = null }
}

actual object BgScheduler {
    var isRegistered = false
    var why: String? = "simulador"
    /** Pruebas: cuándo se pidió la próxima vez. */
    val requested = mutableListOf<Long>()
    actual fun registered(): Boolean = isRegistered
    actual fun reason(): String? = if (isRegistered) null else why
    actual fun schedule(earliestMs: Long): String? {
        if (!isRegistered) return why
        requested += earliestMs
        return null
    }
    fun reset() { isRegistered = false; why = "simulador"; requested.clear() }
}

actual object PermissionProbe {
    /** Lo que «dice iOS» en las pruebas. */
    var snapshot = PermSnapshot(notify = PermState.NOT_ASKED, location = PermState.NOT_ASKED, camera = PermState.NOT_ASKED,
        microphone = PermState.NOT_ASKED, speech = PermState.NOT_ASKED)
    /** Qué contesta la persona si se le pregunta. */
    var answer = PermState.GRANTED
    /** Cuántas veces se ha preguntado (para comprobar que no se vuelve a pedir lo ya decidido). */
    var asked = 0

    /** Pruebas: con true, la lectura no contesta hasta [release] (iOS contesta tarde y de forma asíncrona). */
    var hold = false
    private val held = mutableListOf<() -> Unit>()
    /** Pruebas: cuántas lecturas esperan respuesta. */
    val waiting: Int get() = held.size

    actual fun read(onResult: (PermSnapshot) -> Unit) { if (hold) held += { onResult(snapshot) } else onResult(snapshot) }

    /** Pruebas: contesta las [count] lecturas más antiguas, con lo que «diga iOS» en ese momento. */
    fun release(count: Int = Int.MAX_VALUE) {
        val now = held.take(count); repeat(now.size) { held.removeAt(0) }; now.forEach { it() }
    }
    actual fun requestLocation(onResult: (PermState) -> Unit) {
        asked++; snapshot = snapshot.copy(location = answer, precise = if (answer == PermState.GRANTED) true else null); onResult(answer)
    }
    actual fun requestCamera(onResult: (PermState) -> Unit) { asked++; snapshot = snapshot.copy(camera = answer); onResult(answer) }
    actual fun requestMicrophone(onResult: (PermState) -> Unit) { asked++; snapshot = snapshot.copy(microphone = answer); onResult(answer) }
    actual fun requestSpeech(onResult: (PermState) -> Unit) { asked++; snapshot = snapshot.copy(speech = answer); onResult(answer) }

    fun reset() {
        snapshot = PermSnapshot(notify = PermState.NOT_ASKED, location = PermState.NOT_ASKED, camera = PermState.NOT_ASKED,
            microphone = PermState.NOT_ASKED, speech = PermState.NOT_ASKED)
        answer = PermState.GRANTED; asked = 0; hold = false; held.clear()
    }
}
