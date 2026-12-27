package com.allthis.ios.data

import java.io.File

/** En el ordenador (pruebas): archivos elegidos y vistas previas simuladas; lee de verdad las rutas absolutas. */
actual object FileIo {
    /** Rutas absolutas que «elige» la persona. */
    var picked: List<String> = emptyList()
    /** Bytes fijados para una ruta (p. ej. el PDF que «crea» el escáner simulado). */
    val fake = mutableMapOf<String, ByteArray>()
    var previewed: String? = null
    var previewedBytes: Pair<String, ByteArray>? = null
    var sharedBytes: Pair<String, ByteArray>? = null

    /** Los archivos elegidos llegan cuando la prueba lo dice. */
    var slowPick: ((() -> Unit) -> Unit)? = null
    actual fun pickAny(onPicked: (List<String>) -> Unit) { val slow = slowPick; if (slow != null) slow { onPicked(picked) } else onPicked(picked) }
    /** Pruebas: se llama al leer cada archivo, en el hilo que lee (para retenerlo a medias). */
    var beforeRead: ((String) -> Unit)? = null
    actual fun readBytes(path: String): ByteArray? { beforeRead?.invoke(path); return bytesOf(path) }
    private fun bytesOf(path: String): ByteArray? =
        fake[path] ?: Device.written[path] ?: File(path).takeIf { it.isAbsolute && it.isFile }?.readBytes()
    actual fun exists(path: String): Boolean = readBytes(path) != null
    actual fun preview(path: String) { previewed = path; SystemSheets.preview = path }
    actual fun previewBytes(bytes: ByteArray, fileName: String) { previewedBytes = fileName to bytes; SystemSheets.preview = fileName }
    actual fun shareBytes(bytes: ByteArray, fileName: String) { sharedBytes = fileName to bytes; SystemSheets.share = fileName }
    /** Lo que «hace» la persona en la hoja de compartir: true = la guarda; false = la cierra sin guardar. */
    var shareCompletes = true
    actual fun shareBytesThen(bytes: ByteArray, fileName: String, onDone: (Boolean) -> Unit) { sharedBytes = fileName to bytes; onDone(shareCompletes) }
}

/** En el ordenador no hay Vision: el texto que «lee» se fija en las pruebas. */
actual object Ocr {
    var answer: ((String) -> String?)? = null
    var error = "No se pudo leer el texto."
    /** Qué páginas «faltan», como las diría el iPhone. */
    var gap: ((String) -> OcrGap?)? = null
    val calls = mutableListOf<String>()
    /** Con [hold], la lectura no responde hasta [release] (como un PDF grande que tarda varios segundos). */
    var hold = false
    private val held = mutableListOf<() -> Unit>()
    fun release(howMany: Int = held.size) { val l = held.take(howMany); repeat(l.size) { held.removeAt(0) }; l.forEach { it() } }
    actual fun recognize(path: String, languages: List<String>, onGap: (OcrGap) -> Unit, onResult: (String?, String?) -> Unit) {
        calls += path
        val answerNow = {
            // Como el iPhone: un PDF que pide contraseña no se lee sin ella.
            if (PdfLock.passwordFor?.invoke(path) != null) onResult(null, PdfPasswords.LOCKED)
            else {
                val r = answer?.invoke(path); if (r != null) gap?.invoke(path)?.let(onGap)
                onResult(r, if (r == null) error else null)
            }
        }
        if (hold) held += answerNow else answerNow()
    }
    /** Segunda lectura exacta para la zona MRZ: el texto que devuelve se fija en las pruebas (null = no hay). */
    var mrzAnswer: ((String) -> String?)? = null
    val mrzCalls = mutableListOf<String>()
    actual fun recognizeExact(path: String, onResult: (String?, String?) -> Unit) {
        mrzCalls += path
        val r = mrzAnswer?.invoke(path)
        onResult(r, if (r == null) error else null)
    }
}

/** Llavero simulado en memoria (se puede «perder» poniendo [key] a null). */
actual object VaultKeys {
    var key: ByteArray? = null
    var refuse = false
    actual fun load(): ByteArray? = key?.copyOf()
    actual fun save(key: ByteArray): Boolean { if (refuse || this.key != null) return false; this.key = key.copyOf(); return true }
}
