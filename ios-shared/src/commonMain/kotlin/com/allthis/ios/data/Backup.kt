package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/**
 * Copias de seguridad del iPhone (revisión de copias y seguridad, 8-dic).
 *
 * - [BackupPassword]: las mismas reglas que la contraseña de recuperación de Android (`PasswordPolicy`, 10 caracteres como mínimo).
 * - [IPhoneBackup]: copia completa cifrada `.allthis`. Por fuera es el mismo formato `ALLTHIS1` que Android (PBKDF2-HMAC-SHA256 con
 *   600 000 iteraciones y AES-256-GCM en trozos de 64 KB, [SecureStreamWriter]); por dentro un ZIP con `iphone.json` (los datos, sin la
 *   bóveda), `files/…` (notas de voz, escaneos, documentos y fotos) e `iphone-manifest.json` (SHA-256 y tamaño de cada entrada, que se
 *   comprueban todos antes de tocar nada). Ver docs/IOS_BACKUP_REVIEW.md.
 * - [BackupMerge]: al restaurar, lo que no junta [Store.mergeIn] (ajustes y demás listas) se añade sin pisar lo que ya hay.
 * - [BackupReminder]: el equivalente posible a la copia automática de Android (iOS no deja hacer copias con la app cerrada).
 */
object BackupPassword {
    internal const val MIN_LENGTH = 10
    private val COMMON = setOf("1234567890", "contraseña", "contrasena1", "password12", "qwertyuiop", "allthis123", "0123456789", "1111111111")

    /** null si vale; si no, el motivo (como `PasswordPolicy.problem` de Android). */
    fun problem(password: String, confirm: String? = null): String? = when {
        password.length < MIN_LENGTH -> "Usa al menos $MIN_LENGTH caracteres."
        password.isBlank() -> "La contraseña no puede estar vacía."
        password.toSet().size < 4 -> "Es demasiado repetitiva."
        password.lowercase() in COMMON -> "Es demasiado común."
        confirm != null && confirm != password -> "Las contraseñas no coinciden."
        else -> null
    }
}

/** ZIP sin comprimir (método 0), lo justo para la copia del iPhone; lo lee [Zip]. Nombres en UTF-8. */
internal object ZipWriter {
    private val CRC = IntArray(256) { n -> var c = n; repeat(8) { c = if (c and 1 != 0) (c ushr 1) xor 0xEDB88320.toInt() else c ushr 1 }; c }

    fun crc32(b: ByteArray): Int { var c = -1; for (x in b) c = CRC[(c xor x.toInt()) and 0xff] xor (c ushr 8); return c.inv() }

    fun write(entries: List<Pair<String, ByteArray>>): ByteArray {
        val names = entries.map { it.first.encodeToByteArray() }
        val size = entries.indices.sumOf { 30L + names[it].size + entries[it].second.size + 46 + names[it].size } + 22
        require(size < Int.MAX_VALUE) { "Copia demasiado grande." }
        val out = ByteArray(size.toInt())
        var o = 0
        fun le16(v: Int) { out[o++] = v.toByte(); out[o++] = (v ushr 8).toByte() }
        fun le32(v: Int) { le16(v and 0xffff); le16(v ushr 16) }
        val offsets = IntArray(entries.size); val crcs = IntArray(entries.size)
        entries.forEachIndexed { i, (_, data) ->
            offsets[i] = o; crcs[i] = crc32(data)
            le32(0x04034b50); le16(20); le16(0x0800); le16(0); le16(0); le16(0x21)
            le32(crcs[i]); le32(data.size); le32(data.size); le16(names[i].size); le16(0)
            names[i].copyInto(out, o); o += names[i].size
            data.copyInto(out, o); o += data.size
        }
        val central = o
        entries.forEachIndexed { i, (_, data) ->
            le32(0x02014b50); le16(20); le16(20); le16(0x0800); le16(0); le16(0); le16(0x21)
            le32(crcs[i]); le32(data.size); le32(data.size); le16(names[i].size); le16(0); le16(0); le16(0); le16(0); le32(0); le32(offsets[i])
            names[i].copyInto(out, o); o += names[i].size
        }
        val centralSize = o - central
        le32(0x06054b50); le16(0); le16(0); le16(entries.size); le16(entries.size); le32(centralSize); le32(central); le16(0)
        return out
    }
}

object IPhoneBackup {
    internal const val DATA = "iphone.json"
    internal const val MANIFEST = "iphone-manifest.json"
    internal const val FORMAT = 1
    /** Archivos que caben en una copia (la copia se prepara en memoria): lo que pase se dice y se comparte aparte. */
    internal const val MAX_FILES_BYTES = 150L * 1024 * 1024
    internal const val ITERATIONS = 600_000

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Serializable
    internal data class Entry(val path: String, val sha256: String, val size: Long)

    @Serializable
    internal data class Manifest(
        val app: String = "AllThis", val platform: String = "iphone", val format: Int = FORMAT, val createdAt: Long = 0,
        val entries: List<Entry> = emptyList(), val skipped: Int = 0, val skippedBytes: Long = 0,
    )

    /** [tooBig]: no caben en el límite; [missing]: anotados en los datos pero el archivo ya no está en el iPhone. */
    class Built(val zip: ByteArray, val files: Int, val tooBig: Int, val tooBigBytes: Long, val missing: Int)

    class Encrypted(val bytes: ByteArray, val name: String, val built: Built) {
        val message: String get() = buildString {
            append("Copia cifrada lista")
            append(if (built.files == 0) " (sin archivos)." else ": incluye ${built.files} archivo${if (built.files == 1) "" else "s"}.")
            append(" Guárdala fuera del iPhone (iCloud Drive, ordenador…) y no olvides la contraseña: sin ella nadie puede abrirla, tampoco AllThis.")
            if (built.tooBig > 0) append(" ${built.tooBig} archivo${if (built.tooBig == 1) " no cabe" else "s no caben"} (${built.tooBigBytes / (1024 * 1024)} MB; límite ${MAX_FILES_BYTES / (1024 * 1024)} MB): compártelos aparte desde Documentos.")
            if (built.missing > 0) append(" ${built.missing} archivo${if (built.missing == 1) " ya no estaba" else "s ya no estaban"} en el iPhone.")
        }
    }

    /** Datos de la copia: todo [AppData] menos la bóveda (tiene su propia copia con contraseña). */
    fun dataJson(d: AppData): String = json.encodeToString(AppData.serializer(), d.copy(vault = emptyList(), vaultCheck = ""))

    /**
     * Archivos de la app a los que apuntan los datos (rutas relativas a la carpeta de la app). Las descargas de File Finder no: se vuelven a bajar.
     * También las fotos de lo que está en «Eliminados recientemente» (cuentas atrás y aparcamientos): se conservan hasta borrarlo definitivamente.
     */
    fun filePaths(d: AppData): List<String> =
        (d.files.map { it.path } + d.docs.filterNot(Docs::isLink).map { it.path } + d.events.map { it.photo } + d.avatarPath + ParkingPhoto.paths(d.records) +
            DeletedItems.photoPaths(d.trash))
            .filter { it.isNotBlank() }.distinct()

    /**
     * Ruta relativa sin «..», sin barra inicial ni invertida: lo único que se guarda y se restaura. Tampoco la bóveda, las copias ni los datos y ajustes de
     * AllThis (los .json sueltos): una copia preparada por otro podría hacer pasar uno por un documento, y al borrarlo se perdería.
     */
    fun safePath(p: String) = !p.substringBefore('/').lowercase().let { it == "boveda" || it == "copias" || it.startsWith(Store.FILE) || it.endsWith(".json") && '/' !in p } && p.isNotBlank() && !p.startsWith("/") && '\\' !in p && ':' !in p && p.split('/').none { it.isEmpty() || it == "." || it == ".." }

    fun build(d: AppData, now: Long, readFile: (String) -> ByteArray?, maxFilesBytes: Long = MAX_FILES_BYTES): Built {
        val data = dataJson(d).encodeToByteArray()
        val files = ArrayList<Pair<String, ByteArray>>()
        var total = 0L; var tooBig = 0; var tooBigBytes = 0L; var missing = 0
        for (p in filePaths(d)) {
            val b = if (safePath(p)) runCatching { readFile(p) }.getOrNull() else null
            when {
                b == null -> missing++
                total + b.size > maxFilesBytes -> { tooBig++; tooBigBytes += b.size }
                else -> { files += ("files/$p" to b); total += b.size }
            }
        }
        val content = listOf(DATA to data) + files
        val manifest = Manifest(createdAt = now, entries = content.map { (n, b) -> Entry(n, Docs.sha256(b), b.size.toLong()) },
            skipped = tooBig + missing, skippedBytes = tooBigBytes)
        val zip = ZipWriter.write(content + (MANIFEST to json.encodeToString(Manifest.serializer(), manifest).encodeToByteArray()))
        return Built(zip, files.size, tooBig, tooBigBytes, missing)
    }

    /** Copia completa cifrada con [password] (comprueba antes la contraseña con [BackupPassword]). */
    fun encrypt(d: AppData, password: String, now: Long, readFile: (String) -> ByteArray?, iterations: Int = ITERATIONS,
                maxFilesBytes: Long = MAX_FILES_BYTES, random: (Int) -> ByteArray = SecureBytes::next): Encrypted {
        BackupPassword.problem(password)?.let { throw IllegalArgumentException(it) }
        val built = build(d, now, readFile, maxFilesBytes)
        return Encrypted(SecureStreamWriter.encrypt(built.zip, password, random, iterations), GoogleDrive.backupName(now), built)
    }

    /**
     * ¿Es el JSON de una copia de AllThis para iPhone? Tiene que ser un objeto con al menos un campo de [AppData] y leerse como tal.
     * Antes valía cualquier `{…}` (todos los campos tienen valor por defecto): un JSON de otra app se tomaba por una copia «con solo
     * ajustes» y se ofrecía añadirlo.
     */
    fun looksLikeJson(text: String): Boolean {
        val obj = runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return false
        val desc = AppData.serializer().descriptor
        // «version» sola no basta: la tienen muchos JSON de otras apps.
        val names = (0 until desc.elementsCount).map(desc::getElementName).toSet() - "version"
        return obj.keys.any { it in names } && runCatching { json.decodeFromString(AppData.serializer(), text) }.isSuccess
    }

    fun isIPhoneZip(zip: ByteArray) = runCatching { Zip.entries(zip).any { it.name == MANIFEST } }.getOrDefault(false)

    /** Lee y comprueba TODA la copia (índice, tamaños y SHA-256) antes de devolver nada; si algo no cuadra, no se restaura nada. */
    fun read(zip: ByteArray): OpenedBackup.IPhone {
        fun damaged(): Nothing = throw AndroidImportException("La copia está dañada o incompleta. No se ha cambiado nada.")
        val entries = Zip.entries(zip)
        val man = entries.firstOrNull { it.name == MANIFEST } ?: damaged()
        val m = runCatching { json.decodeFromString(Manifest.serializer(), Zip.read(zip, man).decodeToString()) }.getOrNull()
            ?.takeIf { it.app == "AllThis" && it.platform == "iphone" } ?: damaged()
        if (m.format > FORMAT) throw AndroidImportException("La copia es de una versión más nueva de AllThis para iPhone. Actualiza la app.")
        val byName = entries.associateBy { it.name }
        val listed = m.entries.map { it.path }.toSet()
        if (entries.any { it.name != MANIFEST && it.name !in listed }) damaged()
        var data: String? = null
        val files = LinkedHashMap<String, ByteArray>()
        for (e in m.entries) {
            val b = Zip.read(zip, byName[e.path] ?: damaged())
            if (b.size.toLong() != e.size || Docs.sha256(b) != e.sha256) damaged()
            val rel = e.path.removePrefix("files/")
            when {
                e.path == DATA -> data = b.decodeToString()
                e.path.startsWith("files/") && safePath(rel) -> files[rel] = b
                else -> damaged()
            }
        }
        return OpenedBackup.IPhone(data ?: damaged(), files, m.createdAt, m.skipped)
    }
}

/**
 * Al restaurar una copia del iPhone, lo que no junta [Store.mergeIn] se añade sin pisar nada:
 * - ajustes (números, interruptores, textos, objetos): se toma el de la copia solo si aquí sigue como viene de fábrica;
 * - listas: se añaden los elementos que faltan (por `id` si lo tienen; si no, los que no están ya);
 * - mapas: se añaden las claves que faltan (lo de aquí gana).
 * Trabaja sobre el JSON de [AppData]: un campo nuevo que mañana se añada a [AppData] se restaura solo, sin tocar este código.
 */
internal object BackupMerge {
    /**
     * Fotos que no se pudieron guardar en una restauración anterior y ahora sí ([other] ya solo trae las que están en este iPhone). Solo
     * se ponen si lo de aquí es igual que en la copia salvo la foto. Devuelve los datos y cuántas se han puesto.
     */
    fun photos(d: AppData, other: AppData): Pair<AppData, Int> {
        var n = 0
        val events = other.events.filter { it.photo.isNotBlank() }.associateBy { it.id }
        val records = other.records.filter { it.kind in ParkingPhoto.kinds && ParkingPhoto.of(it).isNotBlank() }.associateBy { it.id }
        val next = d.copy(
            events = d.events.map { m -> events[m.id]?.takeIf { m.photo.isBlank() && it.copy(photo = m.photo) == m }?.also { n++ } ?: m },
            records = d.records.map { m -> records[m.id]?.takeIf { ParkingPhoto.of(m).isBlank() && it.copy(extra = it.extra - ParkingPhoto.KEY) == m.copy(extra = m.extra - ParkingPhoto.KEY) }?.also { n++ } ?: m },
        )
        return (if (n > 0) next else d) to n
    }

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    /** Los junta [Store.mergeIn] con sus propias reglas (y, en el caso de archivos y documentos, ya filtrados). */
    val typed = setOf(
        "notes", "tasks", "movements", "events", "shopping", "records", "clock", "playlists", "qr", "places", "calendar", "timers", "files",
        "docs", "finderFavs", "splitGroups", "jobs", "workShifts", "maintenance", "merchantRules", "shopFavs", "shopHistory", "mobilityFavs",
        "heldMovements", "shiftTypes", "userCategories", "prices",
    )
    /**
     * Nunca se restauran: la versión del formato, la bóveda (va en su propia copia) y lo que es de este iPhone (9-dic): los desbloqueos
     * no completados y la última vez que se abrió la bóveda, que cuenta el chequeo de seguridad de ESTE iPhone. También (10-dic) el
     * «Copy Launch URL» de LiveContainer: describe esta instalación (carpeta y contenedor); en otra, o al pasar a la instalación
     * directa, abriría la copia vieja de LiveContainer.
     */
    val never = setOf("version", "vault", "vaultCheck", "failedUnlocks", "lastVaultOpenAt", "lcLaunchUrl",
        // Inicio y ajustes (10-dic, plan 3.6): el widget (marcador de una carpeta de este iPhone) y el estado del segundo plano.
        "widget", "bgRefresh",
        // Asistente de permisos (15-dic): cada iPhone tiene los suyos; con la copia de otro, el asistente sale igualmente.
        "permGuide", "featuresOff",
        // Versiones de AllThis (15-dic): describen la instalación de este iPhone.
        "updateCheckedAt", "updateFound", "updateSkipped",
        // Herramientas (revisión 10-dic): el modelo de IA elegido depende de la memoria de ESTE iPhone (el selector avisa si no cabe) y
        // sus archivos no van en la copia; se elige otra vez en cada iPhone.
        "aiModelId")

    /**
     * Listas en las que lo de aquí es lo más reciente y, al recortar, se quita lo de la copia antes que lo de aquí: las huellas de
     * los buzones ([Inboxes.MAX_SEEN]). Lo que falta de la copia va delante y lo de aquí, detrás.
     */
    private val localLast = setOf("inboxSeen", "shotsSeen")

    /** Interruptores ligados a un permiso: los que se apagaron a propósito en este iPhone ([AppData.featuresOff]) no los enciende una copia. */
    private val switches = mapOf("remindersOn" to "avisos", "realAlarmsOn" to "alarmas", "appleCalendarOn" to "calendario",
        "appleRemindersOn" to "recordatorios", "shotsAutoCheck" to "fotos", "motionTripsOn" to "movimiento")

    /** Listas que se juntan pero no cuentan como «elementos nuevos» (no salen en ninguna lista de la app): lo último abierto. */
    private val quiet = setOf("recent", "captureLog", "carLog", "ruleRuns")
    /** «Eliminados recientemente»: se juntan y se cuentan aparte ([Result.trashed]). */
    private const val TRASH = "trash"

    /** [items]: elementos nuevos en las listas; [settings]: ajustes tomados; [trashed]: entradas nuevas en «Eliminados recientemente». */
    class Result(val data: AppData, val items: Int, val settings: Int, val trashed: Int = 0)

    fun fill(local: AppData, backup: AppData): Result {
        val def = json.encodeToJsonElement(AppData.serializer(), AppData()).jsonObject
        val mine = json.encodeToJsonElement(AppData.serializer(), local).jsonObject
        val theirs = json.encodeToJsonElement(AppData.serializer(), backup).jsonObject
        val desc = AppData.serializer().descriptor
        val out = LinkedHashMap(mine)
        var items = 0; var settings = 0; var trashed = 0
        fun added(name: String, n: Int) { when (name) { TRASH -> trashed += n; in quiet -> Unit; else -> items += n } }
        for (i in 0 until desc.elementsCount) {
            val name = desc.getElementName(i)
            if (name in typed || name in never || switches[name] in local.featuresOff) continue
            val b = theirs[name] ?: continue
            val m = mine[name]
            if (b == def[name] || b == m) continue
            // Centro de automatizaciones (revisión 10-dic): objeto con datos de la persona y cachés que cambian solas; se junta campo a
            // campo ([AutomationBackup]) en vez de quedarse con lo de aquí en cuanto deja de estar como de fábrica.
            if (name == "automations") {
                val r = AutomationBackup.merge(local.automations, backup.automations)
                if (r.state != local.automations) { out[name] = json.encodeToJsonElement(AutomationState.serializer(), r.state); items += r.added; if (r.added == 0) settings++ }
                continue
            }
            if (m == null || m == def[name]) {
                out[name] = b
                if (b is JsonArray) added(name, b.count { it is JsonObject }) else settings++
                continue
            }
            when {
                m is JsonArray && b is JsonArray -> {
                    val have = m.map(::key).toSet()
                    val extra = b.filter { key(it) !in have }
                    if (extra.isNotEmpty()) { out[name] = JsonArray(if (name in localLast) extra + m else m + extra); added(name, extra.count { it is JsonObject }) }
                }
                m is JsonObject && b is JsonObject && desc.getElementDescriptor(i).kind == StructureKind.MAP -> {
                    val extra = b.filterKeys { it !in m }
                    if (extra.isNotEmpty()) { out[name] = JsonObject(m + extra); settings++ }
                }
                else -> Unit // Lo de aquí ya se cambió: se queda.
            }
        }
        val merged = json.decodeFromJsonElement(AppData.serializer(), JsonObject(out))
        // «Seguir donde lo dejaste»: como mucho [Recent.MAX], lo más reciente de los dos iPhone.
        val capped = if (merged.recent.size > Recent.MAX) merged.copy(recent = merged.recent.sortedByDescending { it.ms }.take(Recent.MAX)) else merged
        // Buzones de Recordatorios (10-dic): como mucho los últimos [Inboxes.MAX_SEEN]; los de aquí van al final y se quedan.
        val inboxCapped = if (capped.inboxSeen.size > Inboxes.MAX_SEEN) capped.copy(inboxSeen = capped.inboxSeen.takeLast(Inboxes.MAX_SEEN)) else capped
        // Capturas vistas (revisión 10-dic): igual, como mucho [ShotInbox.MAX_SEEN] y se quedan las de esta fototeca (van al final).
        val seenCapped = if (inboxCapped.shotsSeen.size > ShotInbox.MAX_SEEN) inboxCapped.copy(shotsSeen = inboxCapped.shotsSeen.takeLast(ShotInbox.MAX_SEEN)) else inboxCapped
        // Historial de la captura de gastos (10-dic): como mucho los últimos [ExpenseCapture.MAX_LOG], por fecha.
        val logCapped = if (seenCapped.captureLog.size > ExpenseCapture.MAX_LOG)
            seenCapped.copy(captureLog = seenCapped.captureLog.sortedBy { it.at }.takeLast(ExpenseCapture.MAX_LOG)) else seenCapped
        // Historial del coche (10-dic, plan 3.5): como mucho los últimos [CarLog.MAX_LOG], por fecha.
        val carCapped = if (logCapped.carLog.size > CarLog.MAX_LOG) logCapped.copy(carLog = logCapped.carLog.sortedBy { it.at }.takeLast(CarLog.MAX_LOG)) else logCapped
        // Historial de las reglas (28-dic): igual, por fecha; si no, lo de la copia pasaría por lo último y echaría lo de aquí.
        val rulesCapped = if (carCapped.ruleRuns == local.ruleRuns) carCapped else carCapped.copy(ruleRuns = carCapped.ruleRuns.sortedBy { it.at }.takeLast(Rules.MAX_RUNS))
        return Result(rulesCapped, items, settings, trashed)
    }

    private fun key(e: JsonElement): String = ((e as? JsonObject)?.get("id") as? JsonPrimitive)?.content?.let { "id:$it" } ?: e.toString()
}

/**
 * Lo posible en iOS frente a la copia automática de Android (WorkManager cada N días con la app cerrada): recordar hacerla.
 * Aviso en el Inicio al abrir la app si toca y, con los avisos activados, una notificación el día que toca.
 */
object BackupReminder {
    val choices = listOf(0, 7, 14, 30)
    fun label(days: Int) = if (days <= 0) "Nunca" else "Cada $days días"

    /** Hay algo que merece una copia (sin contar ajustes). */
    fun hasData(d: AppData) = listOf(d.notes, d.tasks, d.movements, d.events, d.shopping, d.records, d.calendar, d.docs, d.files, d.jobs, d.clock, d.pages).any { it.isNotEmpty() }

    /**
     * Días de calendario desde la última copia (9-dic). Antes se contaban periodos de 24 h: una copia de anoche a las 23:00 vista
     * hoy a las 8:00 salía como «Última copia: 8 dic 2026 (hoy).», con la fecha de ayer al lado.
     */
    fun daysSince(d: AppData, now: Long): Int? =
        if (d.backupLastAt <= 0) null else Time.local(d.backupLastAt).date.daysUntil(Time.local(now).date).coerceAtLeast(0)

    /** Toca hacer copia: han pasado los días elegidos (de calendario, igual que la notificación) o aún no se ha hecho ninguna. */
    fun due(d: AppData, now: Long): Boolean =
        d.backupRemindDays > 0 && hasData(d) && (d.backupLastAt <= 0 || (daysSince(d, now) ?: 0) >= d.backupRemindDays)

    fun status(d: AppData, now: Long): String = when (val n = daysSince(d, now)) {
        null -> "Todavía no has hecho ninguna copia en este iPhone."
        else -> "Última copia: ${Format.date(Format.dayOf(d.backupLastAt))}" + when (n) { 0 -> " (hoy)."; 1 -> " (ayer)."; else -> " (hace $n días)." }
    }

    /** Notificación del día que toca (a la hora de los avisos); si ya pasó, la de mañana. Solo tras la primera copia. */
    fun planned(d: AppData, now: LocalDateTime): PlannedReminder? {
        if (!d.remindersOn || d.backupRemindDays <= 0 || d.backupLastAt <= 0) return null
        val time = LocalTime(d.reminderHour.coerceIn(0, 23), 0)
        // Por fecha, no sumando horas: con el cambio de hora de primavera una copia de las 23:30 avisaba un día tarde.
        val dueDay = Time.local(d.backupLastAt).date.plus(d.backupRemindDays, DateTimeUnit.DAY)
        var at = LocalDateTime(dueDay, time)
        if (at <= now) at = LocalDateTime(now.date.plus(1, DateTimeUnit.DAY), time)
        return PlannedReminder("${ReminderPlan.PREFIX}backup", "Copia de seguridad", "Toca hacer una copia de AllThis. Ajustes › Copia de seguridad.", at)
    }
}

/** «12 notas, 30 tareas…» de una copia del iPhone, para verlo antes de añadir nada. */
object BackupSummary {
    fun of(d: AppData, files: Int = 0): String {
        val parts = listOf(
            d.notes.size to "notas", d.tasks.size to "tareas", d.movements.size to "movimientos", d.events.size to "cuentas atrás",
            d.calendar.size to "citas", d.records.size to "registros", d.docs.size to "documentos", d.pages.size to "páginas", d.shopping.size to "de la compra",
            d.jobs.size + d.workShifts.size + d.clock.size to "de trabajo", files to "archivos",
        ).filter { it.first > 0 }.joinToString(", ") { "${it.first} ${it.second}" }
        return parts.ifBlank { "solo ajustes" }
    }
}
