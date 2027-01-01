package com.allthis.ios.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

// Recibir lo compartido (10-dic, plan 3.4, hueco 8). Lo que llega desde otras apps:
//  - Instalada directamente: «Abrir con… › AllThis» / «Copiar a AllThis» en la hoja de compartir (CFBundleDocumentTypes del
//    Info.plist). iOS deja una copia en Documents/Inbox y la entrega por `onOpenURL` con una URL file://.
//  - Dentro de LiveContainer: su extensión de compartir acepta UNA URL (`public.url`), que puede ser un enlace web o un archivo
//    file:// (LiveContainer, ShareExtension/ShareModels.swift), y abre AllThis con ella. Fotos y Mail no la ofrecen
//    (LiveContainer #1762) y hay un fallo abierto en arranque en frío (#1792). Con AllThis abierta, los enlaces https llegan como
//    actividad web (`onContinueUserActivity`).
// Todo se copia a Documents/Recibido (nunca se toca el original) y la pantalla «Recibido» ofrece qué hacer según el tipo.

/** Un archivo recibido, ya copiado dentro de AllThis ([path] absoluta). */
data class ReceivedFile(val path: String, val name: String, val size: Long)

/** Qué es lo recibido, para saber adónde puede ir. */
enum class SharedKind(val label: String) {
    PDF("PDF"), IMAGE("Imagen"), PLAYLIST("Lista IPTV (M3U)"), BACKUP("Copia de AllThis"), ALLEDIT("Proyecto de AllEdit"), CALENDAR("Calendario (.ics)"),
    CSV("Extracto o tabla (CSV)"), AUDIO("Audio"), ZIP("ZIP"), TEXT("Texto"), OTHER("Archivo"),
}

/** Copia a AllThis un archivo que llega de fuera (iPhone: NSFileCoordinator; escritorio: copia normal). */
expect object SharedFiles {
    /**
     * Copia el archivo de [url] (file://…) a [destDir] sin tocar el original. [onResult] en el hilo principal: el archivo copiado o
     * el motivo. No se fía de que `startAccessingSecurityScopedResource` devuelva true (LiveContainer lo fuerza).
     */
    fun copyIn(url: String, destDir: String, maxBytes: Long, onResult: (ReceivedFile?, String?) -> Unit)
}

object SharedIntake {
    internal const val DIR = "Recibido"
    /** Lo más grande que se acepta (una copia .allthis grande o un ZIP de notas de voz). */
    internal const val MAX_BYTES = 2_000L * 1024 * 1024
    internal const val MAX_LINK = 4_000

    fun dir(): String = "${AppDisk.documents()}/$DIR"

    fun kindOf(name: String): SharedKind = when (name.substringAfterLast('.', "").lowercase()) {
        "pdf" -> SharedKind.PDF
        "jpg", "jpeg", "png", "heic", "heif", "gif", "webp", "tif", "tiff" -> SharedKind.IMAGE
        "m3u", "m3u8" -> SharedKind.PLAYLIST
        "allthis" -> SharedKind.BACKUP
        "alledit" -> SharedKind.ALLEDIT
        "ics" -> SharedKind.CALENDAR
        "csv" -> SharedKind.CSV
        in VoiceImport.audioExt -> SharedKind.AUDIO
        "zip" -> SharedKind.ZIP
        "txt", "text", "md" -> SharedKind.TEXT
        else -> SharedKind.OTHER
    }

    /** Un repositorio o una descarga de GitHub (van a File Finder). */
    fun isGithub(url: String): Boolean {
        val host = url.substringAfter("://", "").substringBefore('/').substringBefore('?').substringAfterLast('@').lowercase()
        return host == "github.com" || host.endsWith(".github.com") || host == "raw.githubusercontent.com" || host.endsWith(".github.io")
    }

    /** Nombre seguro para guardar: sin rutas ni caracteres raros, como mucho 120 caracteres. */
    fun safeName(name: String): String {
        val base = name.substringAfterLast('/').substringAfterLast('\\')
        val clean = IncomingLinks.decode(base, plusIsSpace = false).filter { !it.isISOControl() && it !in "/\\:*?\"<>|" }.trim().trimStart('.')
        return clean.take(120).ifBlank { "archivo" }
    }

    /**
     * Si [url] es algo compartido (http, https o file), lo trata y avisa con [deliver]; devuelve false si no lo es (entonces se mira
     * si es un enlace allthis://). Los archivos se copian fuera del hilo principal.
     */
    fun receive(url: String, deliver: (Incoming) -> Unit): Boolean {
        val scheme = url.substringBefore(':', "").lowercase()
        when (scheme) {
            "http", "https" -> {
                val clean = IncomingLinks.clean(url, MAX_LINK, multiline = false)
                if (clean.length >= MAX_LINK || ' ' in clean) { deliver(Incoming.Invalid("El enlace compartido es demasiado largo o no es válido. No se ha guardado nada.")); return true }
                TechLog.event("compartir", "enlace", if (isGithub(clean)) "github" else "web")
                deliver(Incoming.Shared(link = clean, receivedAt = Store.now()))
                return true
            }
            "file" -> {
                TechLog.event("compartir", "archivo", kindOf(url.substringBefore('?')).name.lowercase())
                SharedFiles.copyIn(url, dir(), MAX_BYTES) { f, err ->
                    deliver(if (f != null) Incoming.Shared(file = f, receivedAt = Store.now())
                    else Incoming.Invalid(err ?: "No se pudo recibir el archivo. Prueba a guardarlo en Archivos y elegirlo desde AllThis."))
                }
                return true
            }
            else -> return false
        }
    }

    /** Archivos recibidos que siguen sin organizar (lo más nuevo primero). */
    fun pending(): List<ReceivedFile> = runCatching { AppDisk.list(dir()) }.getOrDefault(emptyList())
        .filterNot { it.path.endsWith(".partial") }
        .sortedByDescending { it.modified }
        .map { ReceivedFile(it.path, displayName(it.path.substringAfterLast('/')), it.size) }

    private val _working = MutableStateFlow<Set<String>>(emptySet())
    /** Archivos recibidos con los que se está haciendo algo ahora: no se ofrecen otra vez en otra pantalla hasta que acabe. */
    val working: StateFlow<Set<String>> = _working

    /** [job] con [f], si no hay ya otro en marcha con él. */
    suspend fun work(f: ReceivedFile, job: suspend () -> Unit) {
        if (f.path in _working.value) return
        _working.value += f.path
        try { job() } finally { _working.value -= f.path }
    }

    /** El nombre sin el prefijo de hora que se le pone al copiarlo («1797…-factura.pdf» → «factura.pdf»). */
    fun displayName(stored: String): String = Regex("^\\d{10,}-").replaceFirst(stored, "")

    /**
     * Quita la copia recibida de `Documents/Recibido` cuando ya se ha guardado en su sitio o la persona la descarta. Es la copia de
     * AllThis: el original sigue en la app de la que vino.
     */
    fun done(f: ReceivedFile) { if (f.path.startsWith(dir() + "/")) runCatching { AppDisk.delete(f.path) } }

    /**
     * ¿[path] es la copia que iOS dejó en la carpeta Inbox **de AllThis** («Abrir con…» con la app instalada directamente)? Solo esa se
     * quita después de copiarla a Recibido. Un archivo en el Inbox de otra app (o de LiveContainer) es de la persona y no se toca
     * (revisión del 10-dic: antes bastaba con que la ruta tuviera «/Documents/Inbox/»). `/private/var` y `/var` son la misma carpeta.
     */
    fun isOwnInbox(path: String, documents: String): Boolean {
        fun norm(p: String) = p.replace('\\', '/').let { if (it.startsWith("/private/var/")) it.removePrefix("/private") else it }
        val p = norm(path)
        val inbox = norm(documents).trimEnd('/') + "/Inbox/"
        if (documents.isBlank() || p.split('/').any { it == ".." || it == "." }) return false
        return p.startsWith(inbox) && p.length > inbox.length && '/' !in p.substring(inbox.length)
    }

    /** Ruta de destino para un archivo recibido. */
    internal fun target(destDir: String, name: String, now: Long = Store.now()) = "$destDir/$now-${safeName(name)}"

    /** Tamaño legible. */
    fun sizeLabel(bytes: Long): String = com.allthis.core.designsystem.component.formatBytes(bytes)
}

/** Lo que se pasa a otra pantalla que todavía no está abierta (p. ej. el CSV recibido a «Importar extracto»). Se lee una vez. */
object SharedHandoff {
    private var csv: String? = null
    private var github: String? = null
    fun putCsv(text: String) { csv = text }
    fun takeCsv(): String? = csv.also { csv = null }
    /** Un enlace de GitHub para File Finder (abre el proyecto). */
    fun putGithub(url: String) { github = url }
    fun takeGithub(): String? = github.also { github = null }
    private var payslipDoc: String? = null
    private var certDoc: String? = null
    /** «Leer como nómina» (11-dic): el documento ya guardado que abre el lector de nóminas. */
    fun putPayslipDoc(docId: String) { payslipDoc = docId }
    fun takePayslipDoc(): String? = payslipDoc.also { payslipDoc = null }
    /** «Leer como certificado 10-T»: el documento ya guardado que abre el lector del 10-T. */
    fun putCertDoc(docId: String) { certDoc = docId }
    fun takeCertDoc(): String? = certDoc.also { certDoc = null }
    /** Lo que nadie recogió porque se salió de su pantalla antes de abrirla (estaba bloqueada) se olvida: si no, aparecería otro día sin pedirlo. */
    fun keepOnly(csvOpen: Boolean, payslipOpen: Boolean, certOpen: Boolean) { if (!csvOpen) csv = null; if (!payslipOpen) payslipDoc = null; if (!certOpen) certDoc = null }
}
