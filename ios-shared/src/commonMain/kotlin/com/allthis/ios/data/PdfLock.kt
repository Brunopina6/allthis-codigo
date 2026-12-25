package com.allthis.ios.data

// PDF con contraseña (11-dic, nóminas por correo): muchas nóminas llegan protegidas (a menudo con el DNI). Antes la lectura fallaba
// sin más («No se pudo leer el texto»). Ahora se pide la contraseña, se abre con PDFKit (PDFDocument.unlockWithPassword) y se sigue
// leyendo. La contraseña solo se guarda si la persona marca «Recordar en el Llavero» (nunca en claro, nunca en los registros).

/** Lo que pasa al abrir un PDF con contraseña. */
sealed interface PdfUnlockResult {
    /** Abierto: el texto leído y la contraseña que valió (de las variantes de [PdfPasswords.candidates]). Solo en memoria. [gap]: qué páginas faltan ([OcrGap]). */
    data class Text(val text: String, val password: String, val gap: OcrGap? = null) : PdfUnlockResult
    data object WrongPassword : PdfUnlockResult
    data class Failed(val reason: String) : PdfUnlockResult
}

/** Abrir PDF cifrados (iPhone: PDFKit; escritorio: simulado en las pruebas). */
expect object PdfLock {
    /** ¿El PDF de [path] (relativa a la carpeta de la app o absoluta) pide contraseña para abrirlo? */
    fun isLocked(path: String): Boolean

    /**
     * Prueba [candidates] por orden; con la primera que abra el PDF, lee su texto como [Ocr.recognize] (texto propio o, si es un
     * escaneo, Vision). [onResult] en el hilo principal.
     */
    fun readWithPassword(path: String, candidates: List<String>, languages: List<String>, onResult: (PdfUnlockResult) -> Unit)
}

/** Contraseña de los PDF en el Llavero y lectura de un documento cifrado ya guardado en AllThis. */
object PdfPasswords {
    internal const val SERVICE = "com.allthis.ios.pdf"
    internal const val ACCOUNT = "contrasena-pdf"
    /** Lo que responde la lectura cuando el PDF pide contraseña (para que la pantalla la pida en vez de dar un error). */
    internal const val LOCKED = "El PDF está protegido con contraseña."
    internal const val WRONG = "La contraseña no es correcta. Revisa las mayúsculas, la letra del DNI y que no sobre ningún espacio."
    private const val MAX_LEN = 128

    /** Lo mismo cuando ya se ha probado la contraseña guardada en el Llavero y no ha servido. */
    internal const val LOCKED_SAVED_FAILED = "El PDF está protegido con contraseña y la guardada en el Llavero no ha servido."

    fun isLockedProblem(problem: String?) = problem == LOCKED || problem == LOCKED_SAVED_FAILED

    /** ¿Se probó la contraseña guardada antes de pedirla? (La tarjeta solo dice que «no ha servido» si es verdad.) */
    fun triedSaved(problem: String?) = problem == LOCKED_SAVED_FAILED

    /**
     * El PDF [docId] pide contraseña: prueba la guardada en el Llavero, si la hay. [onDone] recibe (abierto, aviso): sin abrir, el aviso
     * es [LOCKED] (no hay guardada), [LOCKED_SAVED_FAILED] (no ha servido) o el motivo si el PDF no se pudo abrir.
     */
    fun openWithRemembered(store: Store, docId: String, onDone: (Boolean, String?) -> Unit) {
        val saved = remembered() ?: return onDone(false, LOCKED)
        read(store, docId, saved, rememberIt = false) { ok, notice -> if (ok) onDone(true, notice) else onDone(false, if (notice == WRONG) LOCKED_SAVED_FAILED else notice) }
    }

    /**
     * Variantes que se prueban, en este orden: tal cual, sin espacios alrededor, en mayúsculas y en minúsculas (un DNI escrito con la
     * letra en minúscula). Nunca se inventan otras.
     */
    fun candidates(typed: String): List<String> {
        val t = typed.take(MAX_LEN)
        return listOf(t, t.trim(), t.trim().uppercase(), t.trim().lowercase()).filter { it.isNotEmpty() }.distinct()
    }

    /** La contraseña recordada (null si no hay). */
    fun remembered(): String? = SecretKeys.loadText(SERVICE, ACCOUNT)?.takeIf { it.isNotEmpty() }

    /** Sin sacar la contraseña del Llavero (antes se descifraba en cada redibujado solo para saber si estaba). */
    fun hasRemembered(): Boolean = SecretStore.exists(SERVICE, ACCOUNT)

    /** Recordarla en el Llavero (solo este iPhone y con el iPhone desbloqueado). Null = bien; si no, el motivo. */
    fun remember(password: String): String? = SecretKeys.saveText(SERVICE, ACCOUNT, password, SecretAccess.WHEN_UNLOCKED)

    /** «Olvidar la contraseña guardada»: solo cuando la persona lo pide. */
    fun forget(): String? = SecretStore.delete(SERVICE, ACCOUNT)

    /**
     * Abre el documento [docId] con [typed] y guarda su texto (para la búsqueda y para leer la nómina o el 10-T). Con [rememberIt],
     * la contraseña que valió se guarda en el Llavero para la próxima vez. [onDone] recibe (abierto, aviso): si no se abrió, el aviso
     * es el motivo; si se abrió, un aviso opcional (p. ej. que el Llavero no dejó guardarla).
     */
    fun read(store: Store, docId: String, typed: String, rememberIt: Boolean, onDone: (Boolean, String?) -> Unit) {
        val doc = store.data.value.docs.firstOrNull { it.id == docId } ?: return onDone(false, "Ese documento ya no está.")
        val tries = candidates(typed)
        if (tries.isEmpty()) return onDone(false, "Escribe la contraseña.")
        PdfLock.readWithPassword(doc.path, tries, Docs.ocrLanguages) { r ->
            when (r) {
                is PdfUnlockResult.Text -> {
                    val clean = Docs.cleanOcr(r.text)
                    // Como «Volver a leer»: no borra lo que ya se había leído.
                    val kept = store.data.value.docs.firstOrNull { it.id == docId }?.let { Docs.saveOcr(store, it, clean, r.gap) }
                    // Un PDF que al final no pedía contraseña la «abre» con la vacía: esa nunca se guarda (pisaría la buena).
                    val save = rememberIt && r.password.isNotEmpty()
                    val keyProblem = if (save) remember(r.password) else null
                    // Sin la contraseña ni nada del documento: solo qué pasó.
                    TechLog.event("pdf", "abierto con contraseña", if (save) "recordada" else "sin recordar")
                    onDone(true, listOfNotNull(
                        when {
                            keyProblem != null -> "El PDF se ha abierto, pero el Llavero no ha dejado guardar la contraseña ($keyProblem)."
                            save -> "Contraseña guardada en el Llavero de este iPhone para la próxima vez."
                            else -> null
                        },
                        kept,
                    ).joinToString(" ").ifEmpty { null })
                }
                PdfUnlockResult.WrongPassword -> { TechLog.event("pdf", "contraseña incorrecta"); onDone(false, WRONG) }
                is PdfUnlockResult.Failed -> onDone(false, r.reason)
            }
        }
    }
}

/** Comprobación sin abrir el PDF: ¿tiene diccionario de cifrado? (Sirve para las pruebas y como pista; PDFKit es quien decide.) */
object PdfCrypt {
    fun looksEncrypted(bytes: ByteArray): Boolean {
        val probe = "/Encrypt".encodeToByteArray()
        if (bytes.size < probe.size) return false
        outer@ for (i in 0..bytes.size - probe.size) {
            for (j in probe.indices) if (bytes[i + j] != probe[j]) continue@outer
            return true
        }
        return false
    }
}
