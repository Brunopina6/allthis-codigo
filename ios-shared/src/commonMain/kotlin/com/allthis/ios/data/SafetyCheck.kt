package com.allthis.ios.data

import kotlinx.datetime.LocalDate

/**
 * Lo que solo sabe iOS para el chequeo de seguridad (9-dic). En el iPhone: UNUserNotificationCenter (cómo se enseñan los avisos
 * con el iPhone bloqueado) e ImageIO (si una foto guardada lleva GPS). En el ordenador, un doble para las pruebas.
 */
expect object SecurityProbe {
    /** Previsualización de los avisos según iOS: [Previews.ALWAYS], [Previews.UNLOCKED], [Previews.NEVER] o null si no se sabe. [onResult] en el hilo principal. */
    fun previews(onResult: (String?) -> Unit)
    /** ¿La imagen guardada en [path] (relativa a la carpeta de la app) lleva ubicación? null si no se puede leer o no es una imagen. */
    fun photoHasLocation(path: String): Boolean?
    /**
     * Guarda una copia de la imagen [path] sin ubicación y devuelve su ruta relativa, o null si no se pudo. Primero, en su mismo
     * formato y sin volver a comprimirla (solo se quita el GPS). Si iOS no sabe hacerlo con ese formato, las JPEG y HEIC se guardan
     * como JPEG ([lossyFallback]); PNG, TIFF y RAW (DNG) no se convierten nunca: se pierde transparencia, páginas o datos RAW (null).
     * No borra nada: eso lo decide quien llama ([Store.stripDocLocations]).
     */
    fun stripLocation(path: String): String?
}

/** Extensiones que, si no se puede quitar el GPS sin tocar la imagen, se pueden guardar como JPEG sin perder nada más que algo de calidad. */
internal val lossyFallback = setOf("jpg", "jpeg", "heic", "heif")

object Previews {
    const val ALWAYS = "siempre"
    const val UNLOCKED = "desbloqueado"
    const val NEVER = "nunca"
}

/**
 * Chequeo de seguridad de AllThis: reglas puras sobre los datos y lo que dice iOS. Cada punto dice si está en orden y, si no,
 * dónde se arregla ([Check.fix]). Los puntos informativos ([Check.ok] null) no cuentan en la nota.
 */
object SafetyCheck {
    /** Qué se arregla y dónde: lo interpreta la pantalla (`ui/SafetyCheck.kt`). */
    object Fix {
        const val SECURITY = "ajuste:seguridad"
        const val BACKUP = "ajuste:copia"
        const val IPHONE = "iphone"
        const val GPS = "gps"
        const val DOCS = "documentos"
        const val NOTIFY = "avisos-iphone"
        const val RESET_FAILS = "fallos"
    }

    data class Check(val key: String, val title: String, val ok: Boolean?, val detail: String, val fix: String? = null, val fixLabel: String? = null,
                     val severity: Severity = Severity.MEDIUM)

    /** Lo que llega de iOS: [hasPasscode] (Face ID, Touch ID o código), [previews] y fotos de Documentos con GPS (null = aún se mira). */
    data class Probe(val hasPasscode: Boolean, val previews: String?, val gpsPhotos: Int?)

    /** Secciones con datos delicados que conviene proteger con Face ID si tienen algo. */
    internal val sensitiveNodes = listOf("health.main", "health.cycle", "health.emergency", "finance.main", "files.documents", "work.main")

    /** Días sin copia a partir de los que se avisa (o los de «Recordarme hacer copia», si son menos). */
    const val BACKUP_DAYS = 30
    /** «Volver a bloquear tras» más largo que esto se considera poco seguro. */
    const val MAX_RELOCK_SECONDS = 300

    private val idWords = listOf("dni", "pasaporte", "identidad", "nie", "tie", "carne", "carnet", "permiso de conducir", "residencia")

    /** ¿Es un documento de identidad? Por su categoría («Identidad») o por su título. */
    fun isIdentity(doc: DocItem): Boolean {
        if (doc.category == "Identidad") return true
        val words = TextNorm.words(doc.title)
        val t = TextNorm.normalize(doc.title)
        return idWords.any { w -> if (' ' in w) t.contains(w) else w in words }
    }

    fun expiredIds(d: AppData, today: LocalDate): List<DocItem> = d.docs.filter { isIdentity(it) && (Days.until(it.expires, today) ?: 1) < 0 }

    /** Fotos guardadas en Documentos (las que pueden llevar GPS). */
    fun photoDocs(d: AppData): List<DocItem> = d.docs.filter { !Docs.isLink(it) && isImage(it) }

    fun isImage(doc: DocItem): Boolean =
        doc.mime.startsWith("image/") || doc.path.substringAfterLast('.', "").lowercase() in setOf("jpg", "jpeg", "heic", "heif", "png", "tif", "tiff", "dng")

    private fun hasData(d: AppData, node: String): Boolean = when (node) {
        "finance.main" -> d.movements.isNotEmpty()
        "files.documents" -> d.docs.isNotEmpty()
        "work.main" -> d.jobs.isNotEmpty() || d.workShifts.isNotEmpty() || d.records.any { NodeLock.nodeOfKind(it.kind) == node }
        else -> d.records.any { NodeLock.nodeOfKind(it.kind) == node }
    }

    fun nodeName(node: String): String = when (node) {
        "health.main" -> "Medicación y citas"
        "health.cycle" -> "Ciclo"
        "health.emergency" -> "Ficha de emergencia"
        "finance.main" -> "Finanzas"
        "files.documents" -> "Documentos"
        "work.main" -> "Trabajo y nóminas"
        else -> node
    }

    fun run(d: AppData, p: Probe, now: Long, today: LocalDate): List<Check> {
        val out = mutableListOf<Check>()
        out += Check("codigo", "El iPhone tiene código", p.hasPasscode,
            if (p.hasPasscode) "Face ID, Touch ID o el código protegen el iPhone." else "Sin código, cualquiera que coja el iPhone ve todo y AllThis no puede bloquearse.",
            Fix.IPHONE.takeIf { !p.hasPasscode }, "Cómo ponerlo", Severity.HIGH)
        out += Check("bloqueo", "AllThis pide Face ID al abrirse", d.lockOn,
            if (d.lockOn) "Activado." else "Cualquiera con el iPhone desbloqueado puede abrir AllThis.", Fix.SECURITY.takeIf { !d.lockOn }, "Activarlo", Severity.MEDIUM)
        out += if (!d.lockOn) Check("rebloqueo", "Vuelve a bloquearse pronto", null, "Activa primero el bloqueo de AllThis.")
        else Check("rebloqueo", "Vuelve a bloquearse pronto", d.lockAfterSeconds <= MAX_RELOCK_SECONDS,
            "Se vuelve a pedir Face ID tras ${Prefs.lockAfterText(d.lockAfterSeconds).lowercase()} fuera de la app" + if (d.lockAfterSeconds > MAX_RELOCK_SECONDS) " (más de 5 min)." else ".",
            Fix.SECURITY.takeIf { d.lockAfterSeconds > MAX_RELOCK_SECONDS }, "Cambiarlo", Severity.LOW)
        out += Check("selector", "Se tapa en el selector de apps", d.hideInSwitcher,
            if (d.hideInSwitcher) "Al cambiar de app no se ve lo que había en pantalla." else "En el selector de apps se ve la última pantalla de AllThis.",
            Fix.SECURITY.takeIf { !d.hideInSwitcher }, "Activarlo", Severity.LOW)
        val open = sensitiveNodes.filter { hasData(d, it) && it !in d.lockedNodes }
        out += Check("secciones", "Secciones delicadas protegidas", open.isEmpty(),
            if (open.isEmpty()) "Las secciones con datos delicados piden Face ID (o no tienen datos)." else "Sin proteger: ${open.joinToString(", ") { nodeName(it) }}.",
            Fix.SECURITY.takeIf { open.isNotEmpty() }, "Protegerlas", Severity.MEDIUM)
        val days = BackupReminder.daysSince(d, now)
        val limit = if (d.backupRemindDays in 1 until BACKUP_DAYS) d.backupRemindDays else BACKUP_DAYS
        // Igual que [BackupReminder.due]: el día que se cumplen los días elegidos ya toca copia (antes aquí aún salía «en orden»).
        val backupOk = !BackupReminder.hasData(d) || (days != null && days < limit)
        out += Check("copia", "Copia de seguridad reciente", backupOk,
            when { !BackupReminder.hasData(d) -> "Aún no hay datos que copiar."; days == null -> "Todavía no has hecho ninguna copia en este iPhone."
                days == 0 -> "La última copia es de hoy."; days == 1 -> "La última copia es de ayer."; else -> "La última copia es de hace $days días." },
            Fix.BACKUP.takeIf { !backupOk }, "Hacer una copia", Severity.MEDIUM)
        val photos = photoDocs(d).size
        out += when {
            photos == 0 -> Check("gps", "Fotos de Documentos sin ubicación", true, "No hay fotos guardadas en Documentos.")
            p.gpsPhotos == null -> Check("gps", "Fotos de Documentos sin ubicación", null, "Mirando $photos foto${if (photos == 1) "" else "s"}…")
            else -> Check("gps", "Fotos de Documentos sin ubicación", p.gpsPhotos == 0,
                if (p.gpsPhotos == 0) "Ninguna de las $photos foto${if (photos == 1) "" else "s"} guardada${if (photos == 1) "" else "s"} lleva el sitio donde se hizo."
                else "${p.gpsPhotos} foto${if (p.gpsPhotos == 1) " lleva" else "s llevan"} el sitio donde se ${if (p.gpsPhotos == 1) "hizo" else "hicieron"} (GPS). Si las compartes, se comparte también.",
                Fix.GPS.takeIf { p.gpsPhotos > 0 }, "Quitar la ubicación", Severity.LOW)
        }
        val expired = expiredIds(d, today)
        out += Check("identidad", "Documentos de identidad en vigor", expired.isEmpty(),
            if (expired.isEmpty()) "Ningún DNI, pasaporte ni carné guardado está caducado."
            else "${expired.size} documento${if (expired.size == 1) " de identidad está caducado" else "s de identidad están caducados"}.",
            Fix.DOCS.takeIf { expired.isNotEmpty() }, "Ver en Documentos", Severity.MEDIUM)
        out += when (p.previews) {
            null -> Check("avisos", "Avisos discretos con el iPhone bloqueado", null, "iOS no ha dicho cómo enseña los avisos (o aún no se ha preguntado).")
            Previews.ALWAYS -> Check("avisos", "Avisos discretos con el iPhone bloqueado", false,
                "iOS enseña el texto de los avisos aunque el iPhone esté bloqueado: cualquiera puede leerlos en la pantalla. Las secciones protegidas nunca enseñan su texto.",
                Fix.NOTIFY, "Abrir Ajustes del iPhone", Severity.LOW)
            else -> Check("avisos", "Avisos discretos con el iPhone bloqueado", true,
                if (p.previews == Previews.NEVER) "iOS no enseña el texto de los avisos." else "iOS solo enseña el texto de los avisos con el iPhone desbloqueado.")
        }
        // Informativos: no cuentan en la nota.
        out += Check("boveda", "Bóveda", null,
            if (!Vault.isSetUp(d)) "No has creado la bóveda (documentos y notas cifrados con la clave del Llavero)."
            else if (d.lastVaultOpenAt <= 0) "Creada. No se ha abierto desde esta versión."
            else "Creada. Abierta por última vez ${DeletedItems.whenText(d.lastVaultOpenAt, now)}.")
        out += Check("fallos", "Desbloqueos no completados en AllThis", null,
            if (d.failedUnlocks == 0) "Ninguno." else "${d.failedUnlocks} (Face ID o código fallido, o cancelado). Solo cuentan los de dentro de AllThis.",
            Fix.RESET_FAILS.takeIf { d.failedUnlocks > 0 }, "Poner a cero")
        return out
    }

    /** (en orden, que cuentan). */
    fun score(list: List<Check>): Pair<Int, Int> = list.count { it.ok == true } to list.count { it.ok != null }

    fun scoreText(list: List<Check>): String = score(list).let { (ok, total) -> "$ok de $total en orden" }

    /** Informe para compartir (Markdown, como los de CyberLab). Sin títulos de documentos ni nada personal. */
    fun report(list: List<Check>, at: Long): String {
        val findings = list.filter { it.ok == false }.map { Finding(it.title, it.detail, it.severity, confirmed = true, recommendation = it.fixLabel.orEmpty()) }
        val notes = listOf("Nota: ${scoreText(list)}.") + list.filter { it.ok == true }.map { "En orden: ${it.title}." } +
            list.filter { it.ok == null }.map { "${it.title}: ${it.detail}" }
        return CyberReport.markdown("Chequeo de seguridad", "AllThis en este iPhone", findings, notes, at, "AllThis y los ajustes de este iPhone")
    }
}

/** Cuenta un desbloqueo no completado (Face ID o código fallido o cancelado) dentro de AllThis. */
fun Store.countFailedUnlock() = update { it.copy(failedUnlocks = (it.failedUnlocks + 1).coerceAtMost(9999)) }
fun Store.resetFailedUnlocks() = update { it.copy(failedUnlocks = 0) }
fun Store.markVaultOpened(at: Long = Store.now()) = update { it.copy(lastVaultOpenAt = at) }

/**
 * Quita la ubicación de las fotos de Documentos que la llevan: guarda una copia sin GPS ([SecurityProbe.stripLocation]), comprueba
 * que ya no la lleva, apunta el documento a la copia (nombre, tamaño y SHA-256 nuevos) y solo entonces borra la copia anterior de
 * AllThis (si nada más la usa). Los originales de Fotos o Archivos no se tocan. Devuelve (arregladas, fallidas).
 */
fun Store.stripDocLocations(): Pair<Int, Int> {
    var fixed = 0; var failed = 0
    for (doc in SafetyCheck.photoDocs(data.value)) {
        if (SecurityProbe.photoHasLocation(doc.path) != true) continue
        val newPath = runCatching { SecurityProbe.stripLocation(doc.path) }.getOrNull()
        val bytes = newPath?.let { runCatching { FileIo.readBytes(it) }.getOrNull() }
        if (newPath == null || bytes == null || SecurityProbe.photoHasLocation(newPath) != false) {
            failed++
            if (newPath != null && newPath != doc.path) runCatching { Device.delete(newPath) }
            continue
        }
        // 9-dic: la copia mantiene el formato siempre que iOS puede; solo si ha pasado a JPEG cambian la extensión y el tipo.
        val ext = newPath.substringAfterLast('.', "").lowercase()
        val sameFormat = ext == doc.path.substringAfterLast('.', "").lowercase()
        val name = if (sameFormat) doc.fileName else doc.fileName.substringBeforeLast('.', doc.fileName) + ".$ext"
        val mime = if (sameFormat) doc.mime else if (ext == "jpg" || ext == "jpeg") "image/jpeg" else doc.mime
        update { d -> d.copy(docs = d.docs.map { if (it.id == doc.id) it.copy(path = newPath, fileName = name, mime = mime, size = bytes.size.toLong(), sha256 = Docs.sha256(bytes), updatedAt = Store.now()) else it }) }
        val d = data.value
        if (flush() && newPath != doc.path && d.docs.none { it.path == doc.path } && d.files.none { it.path == doc.path }) runCatching { Device.delete(doc.path) }
        fixed++
    }
    return fixed to failed
}
