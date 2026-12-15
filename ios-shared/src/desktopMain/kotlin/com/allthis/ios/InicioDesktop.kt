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

    actual fun read(onResult: (PermSnapshot) -> Unit) = onResult(snapshot)
    actual fun requestLocation(onResult: (PermState) -> Unit) {
        asked++; snapshot = snapshot.copy(location = answer, precise = if (answer == PermState.GRANTED) true else null); onResult(answer)
    }
    actual fun requestCamera(onResult: (PermState) -> Unit) { asked++; snapshot = snapshot.copy(camera = answer); onResult(answer) }
    actual fun requestMicrophone(onResult: (PermState) -> Unit) { asked++; snapshot = snapshot.copy(microphone = answer); onResult(answer) }
    actual fun requestSpeech(onResult: (PermState) -> Unit) { asked++; snapshot = snapshot.copy(speech = answer); onResult(answer) }

    fun reset() {
        snapshot = PermSnapshot(notify = PermState.NOT_ASKED, location = PermState.NOT_ASKED, camera = PermState.NOT_ASKED,
            microphone = PermState.NOT_ASKED, speech = PermState.NOT_ASKED)
        answer = PermState.GRANTED; asked = 0
    }
}
