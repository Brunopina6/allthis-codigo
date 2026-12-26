package com.allthis.ios.data

import java.io.File

// Dobles deterministas del plan 3.7 (Herramientas, 10-dic) para las pruebas en el ordenador. No hay red, fototeca ni micrófono
// reales: las pruebas fijan lo que «responde» cada uno.

actual object BgTransfer {
    /** Pruebas: hay sesión en segundo plano (por defecto, no: se usa la descarga normal, como antes). */
    var enabled = false
    /** Pruebas: tareas pedidas (id → tarea), como si iOS las tuviera en curso. */
    val started = LinkedHashMap<String, BgTask>()
    val cancelled = mutableListOf<String>()
    /** Pruebas: ids que iOS dice que siguen vivos al volver a abrir. */
    var aliveIds: List<String>? = null
    actual var listener: ((BgEvent) -> Unit)? = null

    actual fun available(): Boolean = enabled
    actual fun folder(): String = File(AppDisk.documents()).parentFile.resolve(File(AppDisk.documents()).name + "-Support/descargas").apply { mkdirs() }.path.replace('\\', '/')
    actual fun start(task: BgTask) { started[task.id] = task }
    actual fun cancel(id: String) {
        cancelled += id
        if (started.remove(id) != null) listener?.invoke(BgEvent.Finished(id, DownloadQueue.CANCELLED))
    }
    actual fun alive(onResult: (List<String>) -> Unit) = onResult(aliveIds ?: started.keys.toList())
    actual fun saveQueue(text: String): Boolean = runCatching { File(folder(), BgQueueLogic.FILE).writeText(text) }.isSuccess
    actual fun loadQueue(): String? = File(folder(), BgQueueLogic.FILE).takeIf { it.exists() }?.readText()

    /** Pruebas: la tarea termina con [bytes] (se escriben donde los dejaría iOS) o falla con [error]. */
    fun complete(id: String, bytes: ByteArray?, error: String? = null) {
        val t = started.remove(id) ?: return
        if (bytes != null) {
            listener?.invoke(BgEvent.Progress(id, bytes.size.toLong(), bytes.size.toLong()))
            File(folder(), t.rel).apply { parentFile.mkdirs() }.writeBytes(bytes)
        }
        listener?.invoke(BgEvent.Finished(id, if (bytes == null) (error ?: "No se pudo descargar.") else null))
    }

    fun reset() { enabled = false; started.clear(); cancelled.clear(); aliveIds = null; listener = null }
}

actual object PhotoLibrary {
    var access = PhotoAccess.NOT_ASKED
    /** Pruebas: lo que se concede al pedir el permiso. */
    var grant = PhotoAccess.FULL
    var blockedReason: String? = null
    /** Pruebas: la fototeca (de la más reciente a la más antigua no hace falta: se ordena aquí). */
    var library: List<PhotoMeta> = emptyList()
    val hashes = HashMap<String, String>()
    /** Pruebas: distancia entre dos fotos (por id). */
    var distance: (String, String) -> Double? = { _, _ -> null }
    val deleted = mutableListOf<String>()
    val album = mutableListOf<String>()
    /** Pruebas: motivo si iOS no deja borrar (null = borra). */
    var deleteError: String? = null
    val exported = mutableListOf<String>()

    actual fun status(): PhotoAccess = access
    actual fun blocked(): String? = blockedReason
    actual fun requestAccess(onResult: (PhotoAccess) -> Unit) { access = grant; onResult(access) }
    actual fun assets(max: Int): List<PhotoMeta> = library.filterNot { it.id in deleted }.sortedByDescending { it.created }.take(max)
    actual fun screenshotsSince(sinceMs: Long, max: Int): List<PhotoMeta> =
        library.filter { it.screenshot && it.created > sinceMs && it.id !in deleted }.sortedBy { it.created }.take(max)
    actual fun sha256(id: String): String? = hashes[id]
    actual fun distances(ids: List<String>, cancelled: () -> Boolean, progress: (Int) -> Unit): List<Double?> =
        (0 until ids.size - 1).map { i -> progress(i + 1); if (cancelled()) null else distance(ids[i], ids[i + 1]) }
    actual fun thumbnail(id: String, onResult: (ByteArray?) -> Unit) = onResult(null)
    /** Pruebas: la copia de la captura llega cuando la prueba lo dice. */
    var slowExport: ((() -> Unit) -> Unit)? = null
    actual fun exportImage(id: String, onResult: (String?, String?) -> Unit) { val slow = slowExport; if (slow != null) slow { exportNow(id, onResult) } else exportNow(id, onResult) }
    private fun exportNow(id: String, onResult: (String?, String?) -> Unit) {
        exported += id
        val f = File(AppDisk.temp(), "captura-${id.filter { it.isLetterOrDigit() }}.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        onResult(f.path.replace('\\', '/'), null)
    }
    actual fun delete(ids: List<String>, onResult: (Boolean, String?) -> Unit) {
        val e = deleteError
        if (e != null) return onResult(false, e)
        deleted += ids; onResult(true, null)
    }
    actual fun addToAlbum(ids: List<String>, title: String, onResult: (Boolean, String?) -> Unit) { album += ids; onResult(true, null) }

    fun reset() {
        access = PhotoAccess.NOT_ASKED; grant = PhotoAccess.FULL; blockedReason = null; library = emptyList(); hashes.clear()
        distance = { _, _ -> null }; deleted.clear(); album.clear(); deleteError = null; exported.clear()
    }
}

actual object SpeechInput {
    var blockedReason: String? = null
    var local = true
    /** Pruebas: lo que «se oye» (trozos en directo; el último llega como final). */
    var heard: List<String> = emptyList()
    var endError: String? = null
    var lastHints: List<String> = emptyList()
    var stopped = 0

    actual fun blocked(): String? = blockedReason
    actual fun onDevice(): Boolean = local
    actual fun start(hints: List<String>, onText: (String, Boolean) -> Unit, onEnd: (String?) -> Unit) {
        lastHints = hints
        heard.forEachIndexed { i, t -> onText(t, i == heard.lastIndex) }
        onEnd(endError)
    }
    actual fun stop() { stopped++ }

    fun reset() { blockedReason = null; local = true; heard = emptyList(); endError = null; lastHints = emptyList(); stopped = 0 }
}

actual object IptvNet {
    /** Pruebas: respuesta por URL. Sin él, la de [Net.fakeProbe] (sin redirección); sin ninguna, «no responde». */
    var fakeHead: ((String) -> HeadReply)? = null
    val asked = mutableListOf<String>()

    actual fun head(url: String, timeoutMs: Int, onResult: (HeadReply) -> Unit) {
        asked += url
        fakeHead?.let { return onResult(it(url)) }
        Net.fakeProbe?.let { return onResult(HeadReply(it(url))) }
        onResult(HeadReply(null, error = "Sin red en las pruebas."))
    }

    fun reset() { fakeHead = null; asked.clear() }
}
