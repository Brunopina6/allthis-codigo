package com.allthis.ios.data

/** Solo para pruebas en el ordenador: guarda lo que se programaría. */
actual object Notifier {
    var granted = true
    var scheduled: List<PlannedReminder> = emptyList()
    actual fun requestPermission(onResult: (Boolean) -> Unit) = requestPermissionDetailed { ok, _ -> onResult(ok) }
    actual fun schedule(list: List<PlannedReminder>) { scheduled = list; schedules++ }
    /** Veces que se ha programado (para comprobar que no se reprograma sin motivo). */
    var schedules = 0
    /** Lo que «dice» iOS del permiso en las pruebas (true = permitido, false = denegado, null = sin preguntar). */
    var permissionState: Boolean? = true
    actual fun permission(onResult: (Boolean?) -> Unit) = onResult(permissionState)
    /** Como iOS: sin permiso, no se acepta ninguno. */
    actual fun scheduleChecked(list: List<PlannedReminder>, onResult: (accepted: Int, rejected: Int) -> Unit) {
        if (permissionState != true) { scheduled = emptyList(); schedules++; onResult(0, list.size) }
        else { schedule(list); onResult(list.size, 0) }
    }

    // ── Avisos fiables (10-dic): dobles deterministas ──
    /** Error que «devuelve» iOS al pedir permiso (null = ninguno). */
    var permissionError: String? = null
    actual fun requestPermissionDetailed(onResult: (granted: Boolean, error: String?) -> Unit) {
        asked++
        // Como iOS: si aún no se había preguntado, la respuesta queda como permiso del sistema.
        if (!silent && permissionState == null) permissionState = granted && permissionError == null
        if (silent) pendingReply = { onResult(granted && permissionError == null, permissionError) } else onResult(granted && permissionError == null, permissionError)
    }
    /** Pruebas: iOS no contesta a la petición (como cuando la pregunta no llega a salir) hasta [reply]. */
    var silent = false
    var asked = 0
    private var pendingReply: (() -> Unit)? = null
    fun reply() { pendingReply?.invoke(); pendingReply = null }
    /** Avisos de otras apps que «tiene» iOS (null = iOS no contesta). */
    var others: Int? = 0
    actual fun otherPending(onResult: (Int?) -> Unit) = onResult(others)
    /** Cómo responde iOS al aviso de prueba: error al añadirlo y si lo guarda (como dentro de LiveContainer sin «Fix Local Notification»). */
    var testError: String? = null
    /** Pruebas: iOS «pierde» lo programado. */
    var lost = false
    actual fun pendingIds(onResult: (Set<String>?) -> Unit) = onResult(if (permissionState != true || lost) emptySet() else scheduled.map { it.id }.toSet())
    var lastTest = 0
    var testKept = true
    var tests = 0
    actual fun sendTest(seconds: Int, onResult: (NotifyProbe) -> Unit) {
        tests++; lastTest = seconds
        onResult(NotifyProbe(permissionState, testError, testError == null && testKept && permissionState == true, scheduled.size, others))
    }
    /** Pruebas: lo que «dice» iOS de los ajustes y del Centro de notificaciones. */
    var env = NotifyEnvironment(permission = true)
    actual fun environment(onResult: (NotifyEnvironment) -> Unit) = onResult(env)
    /** Avisos entregados que se han quitado. */
    val removed = mutableListOf<String>()
    actual fun removeDelivered(ids: List<String>) { removed += ids }
    var categoryRefreshes = 0
    actual fun refreshCategories() { categoryRefreshes++ }
    private val timeListeners = mutableListOf<() -> Unit>()
    actual fun onTimeChange(f: () -> Unit): () -> Unit { timeListeners += f; return { timeListeners.remove(f) } }
    /** Pruebas: como si cambiara la hora del iPhone o la zona horaria. */
    fun fireTimeChange() = timeListeners.toList().forEach { it() }
    val timeChangeListeners: Int get() = timeListeners.size
    fun resetReliable() { env = NotifyEnvironment(permission = true); permissionError = null; others = 0; testError = null; testKept = true; tests = 0; removed.clear(); categoryRefreshes = 0; silent = false; lost = false; asked = 0; pendingReply = null }
}

actual object BackupFiles {
    var lastShared: Pair<String, String>? = null
    var toPick: String? = null
    actual fun share(fileName: String, text: String) { lastShared = fileName to text }
    actual fun pick(onPicked: (String?) -> Unit) = onPicked(toPick)
    actual fun pickText(onPicked: (String?) -> Unit) = onPicked(toPick)
    var bytesToPick: ByteArray? = null
    actual fun pickBytes(onPicked: (ByteArray?) -> Unit) = onPicked(bytesToPick)
    var sharedText: String? = null
    actual fun shareText(text: String) { sharedText = text }
}

actual object Net {
    /** En las pruebas se fija aquí la respuesta de cada dirección; sin él, descarga de verdad. */
    var fake: ((String) -> String?)? = null
    /** En las pruebas: la respuesta llega cuando se llama a lo que recibe. */
    var slow: ((String, (String?) -> Unit) -> Unit)? = null
    actual fun get(url: String, onResult: (String?) -> Unit) {
        slow?.let { it(url, onResult); return }
        fake?.let { onResult(it(url)); return }
        Thread {
            val text = runCatching { java.net.URI(url).toURL().readText() }.getOrNull()
            javax.swing.SwingUtilities.invokeLater { onResult(text) }
        }.start()
    }
    actual fun request(url: String, timeoutSeconds: Int, onResult: (NetReply) -> Unit): () -> Unit {
        fake?.let { f -> onResult(f(url)?.let { NetReply(it, 200) } ?: NetReply(null, null, NetFail.OFFLINE)); return {} }
        var con: java.net.HttpURLConnection? = null
        Thread {
            val r = try {
                val h = (java.net.URI(url).toURL().openConnection() as java.net.HttpURLConnection).also { con = it }
                h.connectTimeout = timeoutSeconds * 1000; h.readTimeout = timeoutSeconds * 1000
                val code = h.responseCode
                NetReply(if (code in 200..299) h.inputStream.use { it.readBytes().decodeToString() } else null, code)
            } catch (_: java.net.SocketTimeoutException) { NetReply(null, null, NetFail.TIMEOUT) }
            catch (e: java.io.IOException) { NetReply(null, null, if (e is java.net.UnknownHostException || e is java.net.ConnectException || e is java.net.NoRouteToHostException) NetFail.OFFLINE else NetFail.OTHER) }
            javax.swing.SwingUtilities.invokeLater { onResult(r) }
        }.start()
        return { con?.disconnect() }
    }
    var fakeProbe: ((String) -> Int?)? = null
    actual fun probe(url: String, onResult: (Int?, String?) -> Unit) {
        fakeProbe?.let { onResult(it(url), null); return }
        Thread {
            val r = runCatching { (java.net.URI(url).toURL().openConnection() as java.net.HttpURLConnection).run { requestMethod = "HEAD"; connectTimeout = 8000; readTimeout = 8000; responseCode to contentType } }.getOrNull()
            javax.swing.SwingUtilities.invokeLater { onResult(r?.first, r?.second) }
        }.start()
    }
}

actual object Location {
    var fake: LatLon? = null
    /** Si está puesta, la ubicación llega cuando la prueba quiera (respuestas tardías). */
    var later: (((LatLon?, String?) -> Unit) -> Unit)? = null
    actual fun current(onResult: (LatLon?, String?) -> Unit) { later?.let { it(onResult); return }; onResult(fake, if (fake == null) "Sin ubicación en el ordenador." else null) }
}

actual object Links {
    var opened: String? = null
    actual fun open(url: String) { opened = url }
}

actual object QrDevice {
    var toScan: String? = null
    var sharedImage: String? = null
    /** En las pruebas: lo leído de una foto llega cuando se llama a lo que recibe. */
    var slow: ((() -> Unit) -> Unit)? = null
    actual fun scan(onResult: (String?, String?) -> Unit) = onResult(toScan, if (toScan == null) "Sin cámara en el ordenador." else null)
    actual fun fromPhoto(onResult: (String?, String?) -> Unit) {
        val send = { onResult(toScan, if (toScan == null) "No se encontró ningún código en la foto." else null) }
        slow?.invoke(send) ?: send()
    }
    actual fun shareImage(matrix: Array<BooleanArray>, fileName: String) { sharedImage = fileName }
}

actual object Clipboard {
    var text: String? = null
    /** En las pruebas: segundos de caducidad de la última copia sensible (null = la última fue normal) y si fue «solo local». */
    var expiresIn: Int? = null
    var localOnly = false
    actual fun copy(text: String) { this.text = text; expiresIn = null; localOnly = false }
    actual fun copySensitive(text: String, seconds: Int) { this.text = text; expiresIn = seconds; localOnly = true }
}

/** En el ordenador: simulación para las pruebas (no hay micrófono ni cámara). */
actual object Device {
    var micAllowed = true
    var recordSeconds: Double? = 4.0
    var transcript: String? = "hola mundo"
    var scanPages: Int? = 2
    var pickedPdfs: List<String> = emptyList()
    var pageCounts: Map<String, Int> = emptyMap()
    var photo: String? = null
    val created = mutableListOf<String>()
    val deleted = mutableListOf<String>()
    var shared: String? = null
    var recording = false
    var playing: String? = null

    /** Con estas, la respuesta (permiso del micrófono, transcripción, fotos elegidas) llega cuando la prueba lo dice. */
    var slowMic: ((() -> Unit) -> Unit)? = null
    var slowTranscribe: ((() -> Unit) -> Unit)? = null
    var slowPhotos: ((() -> Unit) -> Unit)? = null
    private fun soon(slow: ((() -> Unit) -> Unit)?, f: () -> Unit) { if (slow != null) slow(f) else f() }
    actual fun requestMic(onResult: (Boolean) -> Unit) = soon(slowMic) { onResult(micAllowed) }
    actual fun startRecording(path: String, listening: Boolean): Boolean { if (!canRecord) return false; recording = true; created += path; recordTo?.invoke(path); return true }
    /** Pruebas: si se deja grabar, qué se escribe, por qué segundo va y si hay auriculares. */
    var canRecord = true; var recordTo: ((String) -> Unit)? = null; var recordAt: Double? = null; var headset = false
    actual fun recordingTime(): Double? = recordAt.takeIf { recording }
    actual fun headphones(): Boolean = headset
    actual fun stopRecording(): Double? { recording = false; return recordSeconds }
    /** Pruebas: iOS corta la grabación (una llamada). */
    var interrupted = false
    actual fun isRecording(): Boolean = recording && !interrupted
    actual fun recordingLevel(): Float = if (recording) 0.5f else 0f
    actual fun play(path: String, onEnd: () -> Unit): Boolean { playing = path; return true }
    actual fun stopPlaying() { playing = null }
    /** Doble determinista: lo fijan las pruebas. */
    var progress: Float = 0f
    var volume: Float? = 1f
    actual fun playbackProgress(): Float? = if (playing != null) progress else null
    actual fun outputVolume(): Float? = volume
    actual fun transcribe(path: String, onResult: (String?, String?) -> Unit) = soon(slowTranscribe) { onResult(transcript, if (transcript == null) "No se pudo transcribir." else null) }
    actual fun scanDocument(path: String, onResult: (Int?, String?) -> Unit) { if (scanPages != null) created += path; onResult(scanPages, null) }
    actual fun pickPdfs(multiple: Boolean, onPicked: (List<String>) -> Unit) = onPicked(if (multiple) pickedPdfs else pickedPdfs.take(1))
    actual fun pdfPageCount(absPath: String): Int = pageCounts[absPath] ?: 0
    /** Orden en que se unieron los últimos PDF. */
    var lastMerged: List<String> = emptyList()
    actual fun mergePdfs(absPaths: List<String>, outPath: String): Int? { created += outPath; lastMerged = absPaths; return absPaths.sumOf { pageCounts[it] ?: 0 } }
    actual fun extractPages(absPath: String, pages: List<Int>, outPath: String): Int? { created += outPath; return pages.size }
    /** Bytes que «pesa» el PDF comprimido en las pruebas y calidad pedida. */
    var compressedSize = 1000L
    var compressQuality: PdfQuality? = null
    actual fun compressPdf(absPath: String, outPath: String, quality: PdfQuality): Long? { created += outPath; compressQuality = quality; return compressedSize }
    var signed: List<Pair<String, PdfSign.Placed?>> = emptyList()
    actual fun signPdf(absPath: String, pageIndex: Int, strokes: List<Stroke>, strokeWidth: Double, spot: SignSpot, size: SignSize, text: String?, outPath: String): String? {
        val placed = PdfSign.place(strokes, strokeWidth, 595.0, 842.0, spot, size, text != null) ?: return "Dibuja primero tu firma."
        created += outPath; signed = signed + (outPath to placed); return null
    }
    /** Con [slowPhoto], la foto llega cuando la prueba lo dice: como una de iCloud. */
    var slowPhoto: ((() -> Unit) -> Unit)? = null
    actual fun photoWithoutLocation(onWait: () -> Unit, onResult: (String?, String?) -> Unit) { val p = photo; if (p != null) onWait(); val slow = slowPhoto; if (p != null && slow != null) slow { onResult(p, null) } else onResult(p, null) }
    /** Capturas que «elige» la persona en las pruebas. */
    var photos: List<String> = emptyList()
    actual fun photosWithoutLocation(max: Int, onResult: (List<String>, String?) -> Unit) = soon(slowPhotos) { onResult(photos.take(max), null) }
    actual fun fileSize(path: String): Long? = 2048
    actual fun share(path: String) { shared = path }
    var sharedMany: List<String> = emptyList()
    actual fun shareMany(paths: List<String>) { sharedMany = paths }
    /** Pruebas: iOS no deja borrar el archivo. */
    var failDelete = false
    actual fun delete(path: String): Boolean { if (failDelete) return false; deleted += path; return true }
    val written = mutableMapOf<String, ByteArray>()
    actual fun writeBytes(path: String, bytes: ByteArray): Boolean { written[path] = bytes; return true }
}

actual object Biometrics {
    var available: String? = "Face ID"
    var succeed = true
    var asked = 0
    actual fun kind(): String? = available
    actual fun authenticate(reason: String, onResult: (Boolean) -> Unit) { asked++; val r = SheetGuard.intime(onResult); if (hold) held += r else r(succeed) }
    /** Pruebas: con [hold], iOS no contesta hasta [answer]. */
    var hold = false
    private val held = mutableListOf<(Boolean) -> Unit>()
    val waiting: Int get() = held.size
    fun answer(ok: Boolean) { val l = held.toList(); held.clear(); l.forEach { it(ok) } }
    // Lista de oyentes (10-dic): la app y [AppTriggers] escuchan a la vez y las pruebas no se pisan. [background] y [foreground]
    // avisan a todos los que escuchan (null si no escucha nadie), como antes.
    private val bgListeners = mutableListOf<() -> Unit>()
    private val fgListeners = mutableListOf<() -> Unit>()
    val background: (() -> Unit)? get() = if (bgListeners.isEmpty()) null else ({ bgListeners.toList().forEach { it() } })
    actual fun onBackground(f: () -> Unit): () -> Unit { bgListeners += f; return { bgListeners.remove(f) } }
    val foreground: (() -> Unit)? get() = if (fgListeners.isEmpty()) null else ({ fgListeners.toList().forEach { it() } })
    actual fun onForeground(f: () -> Unit): () -> Unit { fgListeners += f; return { fgListeners.remove(f) } }
    private val activeListeners = mutableListOf<() -> Unit>()
    /** Pruebas: la app pasa a activa (también la primera vez tras abrirse). */
    val active: (() -> Unit)? get() = if (activeListeners.isEmpty()) null else ({ activeListeners.toList().forEach { it() } })
    actual fun onActive(f: () -> Unit): () -> Unit { activeListeners += f; return { activeListeners.remove(f) } }
    /** Pruebas: cuántos escuchan la vuelta a primer plano. */
    val foregroundListeners: Int get() = fgListeners.size
    /** Pruebas: false simula que iOS arrancó la app en segundo plano. */
    var appInForeground = true
    actual fun inForeground(): Boolean = appInForeground
}

actual object PrivacyCover {
    /** En las pruebas: lo último que pidió la app. */
    var on = false
    actual fun set(on: Boolean) { this.on = on }
}

actual object Translator {
    /** En las pruebas: qué devuelve la traducción (null = falla con [error]). */
    var answer: ((String, String?, String) -> String?)? = { text, _, to -> "[$to] $text" }
    var error = "No se pudo traducir."
    var detected: String? = "es"
    val calls = mutableListOf<Triple<String, String?, String>>()
    actual fun translate(text: String, from: String?, to: String, onResult: (String?, String?) -> Unit) {
        calls += Triple(text, from, to)
        val r = answer?.invoke(text, from, to)
        onResult(r, if (r == null) error else null)
    }
    actual fun detect(text: String): String? = detected
}

actual object Http {
    /** En las pruebas: respuesta para cada petición (método, url, cabeceras, cuerpo) → (código, cuerpo). */
    var handler: ((String, String, Map<String, String>, ByteArray?) -> Pair<Int, ByteArray?>)? = null
    /** Pruebas: la respuesta de [handler] llega cuando la prueba lo dice. */
    var slow: ((() -> Unit) -> Unit)? = null
    val log = mutableListOf<Pair<String, String>>()
    actual fun request(method: String, url: String, headers: Map<String, String>, body: ByteArray?, onResult: (Int, ByteArray?) -> Unit) {
        log += method to url
        val r = { val (c, b) = handler?.invoke(method, url, headers, body) ?: (0 to null); onResult(c, b) }
        slow?.invoke(r) ?: r()
    }
    /** En las pruebas: lo enviado sin seguir redirecciones. */
    val direct = mutableListOf<String>()
    actual fun postOnly(url: String, headers: Map<String, String>, body: ByteArray, onResult: (Int, ByteArray?) -> Unit) { direct += url; request("POST", url, headers, body, onResult) }
    /** En las pruebas: respuesta completa (con cabeceras). Sin él, se usa [handler] sin cabeceras. */
    var fullHandler: ((String, String, Map<String, String>, ByteArray?) -> HttpReply)? = null
    /** Pruebas: la respuesta de [fullHandler] llega cuando la prueba lo dice. */
    var slowFull: ((() -> Unit) -> Unit)? = null
    actual fun requestFull(method: String, url: String, headers: Map<String, String>, body: ByteArray?, onResult: (HttpReply) -> Unit) {
        val full = fullHandler
        if (full != null) { log += method to url; val r = { onResult(full(method, url, headers, body)) }; slowFull?.invoke(r) ?: r(); return }
        request(method, url, headers, body) { c, b -> onResult(HttpReply(c, b)) }
    }
}

actual object WebAuth {
    /** En las pruebas: recibe la URL de Google y devuelve la URL de vuelta (o null = cancelado). */
    var answer: ((String) -> String?)? = null
    actual fun start(url: String, callbackScheme: String, onResult: (String?, String?) -> Unit) {
        val r = answer?.invoke(url)
        onResult(r, if (r == null) "Inicio de sesión cancelado." else null)
    }
}
