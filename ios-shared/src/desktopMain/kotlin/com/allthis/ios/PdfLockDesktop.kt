package com.allthis.ios.data

/**
 * En el ordenador no hay PDFKit: las pruebas dicen qué documentos piden contraseña ([passwordFor]: la contraseña de esa ruta, o null
 * si no la pide) y el texto lo da [Ocr.answer] una vez abierto. Sin [passwordFor], se mira si el archivo tiene diccionario de cifrado.
 */
actual object PdfLock {
    var passwordFor: ((String) -> String?)? = null
    /** Cuántas veces se ha intentado abrir (no se guardan las contraseñas). */
    var attempts = 0

    actual fun isLocked(path: String): Boolean {
        passwordFor?.let { return it(path) != null }
        if (!path.lowercase().endsWith(".pdf")) return false
        return FileIo.readBytes(path)?.let(PdfCrypt::looksEncrypted) == true
    }

    actual fun readWithPassword(path: String, candidates: List<String>, languages: List<String>, onResult: (PdfUnlockResult) -> Unit) {
        attempts++
        val expected = passwordFor?.invoke(path)
        val text = Ocr.answer?.invoke(path)
        when {
            expected == null -> onResult(text?.let { PdfUnlockResult.Text(it, "", Ocr.gap?.invoke(path)) } ?: PdfUnlockResult.Failed("No se pudo leer el PDF."))
            expected !in candidates -> onResult(PdfUnlockResult.WrongPassword)
            else -> onResult(text?.let { PdfUnlockResult.Text(it, expected, Ocr.gap?.invoke(path)) } ?: PdfUnlockResult.Failed("No se pudo leer el PDF."))
        }
    }

    fun reset() { passwordFor = null; attempts = 0 }
}
