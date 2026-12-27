package com.allthis.ios.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.coroutines.NonCancellable
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

// Copia automática (10-dic, plan 3.4 «Copia automática y carpeta», huecos 4 y 5). Lo que Android hace con WorkManager cada N días con
// la app cerrada, en el iPhone se hace **al abrir AllThis o al volver a ella** si toca (iOS no deja hacerlo con la app cerrada dentro de
// LiveContainer; instalada directamente tampoco se usa BGAppRefresh: el plan lo descarta). La copia es la misma que la de Ajustes,
// cifrada con la contraseña guardada en el Llavero, pero escrita por bloques ([IPhoneBackupStream]):
//  1. siempre en Documents/Copias/ultima.allthis (la anterior pasa a anterior.allthis);
//  2. si se eligió, en una carpeta (iCloud Drive, «En mi iPhone»…) con N versiones: las que sobran van a la papelera, nunca se borran;
//  3. si se conectó y se pidió, a Google Drive por trozos (subida reanudable).

/** Ajustes de la copia automática. Van en [AppData] (y en las copias); la carpeta y la contraseña, no: son de este iPhone. */
@Serializable
data class AutoBackupSettings(
    /** Cada cuántos días: 0 = apagada, 1 = cada día, 7 = cada semana. */
    val days: Int = 0,
    /** Copias que se conservan en la carpeta elegida (1–30); las más antiguas van a la papelera. */
    val keep: Int = 5,
    /** Copiar también a la carpeta elegida (si hay carpeta elegida en este iPhone). */
    val folderOn: Boolean = true,
    /** Copias del iPhone que se conservan en Google Drive (1–30). */
    val driveKeep: Int = GoogleDrive.KEEP,
    /** Subir también a Google Drive al hacer la copia automática (con Drive conectado). */
    val driveAuto: Boolean = false,
    /** Subir a Drive solo con Wi-Fi. */
    val driveWifiOnly: Boolean = true,
)

/** Cómo fue la última copia automática en este iPhone (archivo local `copia-automatica.json`; no va en las copias). */
@Serializable
data class AutoBackupState(
    /** Última copia hecha bien (la interna), en ms. */
    val lastAt: Long = 0,
    /** Último intento, bien o mal. */
    val lastTryAt: Long = 0,
    /** Código del último resultado ([AutoBackupPolicy.message]). */
    val lastCode: String = "",
    /** Última copia que llegó a la carpeta elegida. */
    val lastFolderAt: Long = 0,
    /** Copias antiguas que no se pudieron mandar a la papelera en la última rotación (se conservan). */
    val trashFailed: Int = 0,
    /** Tamaño y archivos de la última copia. */
    val lastBytes: Long = 0,
    val lastFiles: Int = 0,
    val lastMissing: Int = 0,
)

/** Reglas de la copia automática. Lógica pura (se prueba en el ordenador). */
object AutoBackupPolicy {
    val dayChoices = listOf(0, 1, 7)
    val keepChoices = listOf(1, 3, 5, 10, 20, 30)
    /** Tras un fallo, no se reintenta en cada vuelta a la app: como mucho cada 30 minutos. */
    internal const val RETRY_MS = 30L * 60 * 1000
    internal const val DAY_MS = 24L * 3600 * 1000
    /** Solo estos nombres se rotan en la carpeta (nunca otro archivo, ni las de Android, ni los marcadores `.icloud`). */
    val NAME = GoogleDrive.IPHONE_NAME

    fun label(days: Int) = when (days) { 0 -> "Apagada"; 1 -> "Cada día"; 7 -> "Cada semana"; else -> "Cada $days días" }

    /** Días de calendario entre dos momentos (como [BackupReminder.daysSince]). */
    fun daysBetween(from: Long, to: Long): Int = Time.local(from).date.daysUntil(Time.local(to).date)

    /** ¿Toca por fecha? Diaria: otro día de calendario. Semanal: 7 días o más. Sin copia previa, sí. */
    fun due(days: Int, lastAt: Long, now: Long): Boolean = days > 0 && (lastAt <= 0 || daysBetween(lastAt, now) >= days)

    /**
     * Motivo para no hacer la copia ahora (código), o null si toca. [force]: la pidió la persona («Hacer copia ahora» o el enlace
     * `allthis://copia?forzar=1`): entonces no se mira la fecha, pero sí la contraseña y el bloqueo.
     */
    fun skipReason(s: AutoBackupSettings, st: AutoBackupState, now: Long, hasPassword: Boolean, protectedData: Boolean, hasData: Boolean, force: Boolean): String? = when {
        !force && s.days <= 0 -> "apagada"
        !hasPassword -> "sin-contrasena"
        !protectedData -> "bloqueado"
        !hasData -> "sin-datos"
        force -> null
        !due(s.days, st.lastAt, now) -> "no-toca"
        st.lastTryAt > st.lastAt && now - st.lastTryAt < RETRY_MS -> "reintento"
        else -> null
    }

    /**
     * Qué copias de la carpeta sobran (revisión del 10-dic): solo las de nombre exacto `AllThis-iPhone-AAAAMMDD-HHMMSS.allthis`. Se
     * conserva **la más nueva de cada día**, de los [keep] últimos días con copia; las demás sobran. Así, pulsar «Hacer copia ahora»
     * varias veces o un atajo cada hora con `forzar=1` no se comen las versiones de días anteriores ni llenan la carpeta. El orden es
     * por la fecha real del archivo ([FolderEntry.modified]), no por el nombre, que lleva la hora local y engaña si se cambia de zona
     * horaria o se repite una hora (fin del horario de verano). Los marcadores de iCloud sin descargar (`.….allthis.icloud`) no
     * cuentan ni se tocan.
     */
    fun toRotate(entries: List<FolderEntry>, keep: Int, zone: TimeZone = TimeZone.currentSystemDefault()): List<String> =
        BackupRotation.drop(entries.filter { NAME.matches(it.name) }.map { BackupRotation.Item(it.name, it.modified) }, keep, zone)

    /** Cuánto espacio hace falta: lo que ocupan los datos y archivos, más un 5 % y 20 MB de margen. */
    fun spaceNeeded(bytes: Long): Long = bytes + bytes / 20 + 20L * 1024 * 1024

    fun message(code: String): String = when (code) {
        "ok" -> "Copia hecha."
        "apagada" -> "La copia automática está apagada."
        "sin-contrasena" -> "Falta guardar la contraseña de la copia automática."
        "bloqueado" -> "El iPhone estaba bloqueado: la copia se hará la próxima vez que abras AllThis."
        "sin-datos" -> "Todavía no hay nada que copiar."
        "no-toca" -> "Todavía no toca."
        "reintento" -> "Falló hace poco; se volverá a intentar en unos minutos."
        "en-marcha" -> "Ya se está haciendo una copia."
        "espacio" -> "No hay espacio libre suficiente en el iPhone para la copia."
        "escritura" -> "No se pudo escribir la copia (¿falta espacio?). Se volverá a intentar."
        "cambio" -> "Un archivo cambió mientras se copiaba. Se volverá a intentar."
        "grande" -> "La copia pasaría de 4 GB, el máximo del formato. Comparte aparte los vídeos o archivos más grandes."
        "clave" -> "La contraseña guardada no vale (¿se cambió?). Vuelve a guardarla."
        else -> "No se pudo hacer la copia. Se volverá a intentar."
    }
}

/**
 * Versiones que se conservan (carpeta elegida y Google Drive). Lógica pura: la más nueva de cada día, de los N últimos días con copia.
 * El momento de cada copia es el real ([Item.at], en ms; de la fecha del archivo o de Drive) y solo si falta se saca del nombre.
 */
@OptIn(ExperimentalTime::class)
object BackupRotation {
    class Item(val name: String, val at: Long)

    private val stamp = Regex("(\\d{4})(\\d{2})(\\d{2})-(\\d{2})(\\d{2})(\\d{2})")

    /** Momento que dice el nombre (…-AAAAMMDD-HHMMSS…, hora local), o 0. Solo cuando no hay fecha del archivo. */
    fun fromName(name: String, zone: TimeZone): Long {
        val m = stamp.find(name) ?: return 0
        val v = m.groupValues.drop(1).map { it.toInt() }
        return runCatching { LocalDateTime(LocalDate(v[0], v[1], v[2]), LocalTime(v[3], v[4], v[5])).toInstant(zone).toEpochMilliseconds() }.getOrDefault(0)
    }

    /** Nombres que sobran, con [keep] entre 1 y 30. */
    @OptIn(ExperimentalTime::class)
    fun drop(items: List<Item>, keep: Int, zone: TimeZone): List<String> {
        val k = keep.coerceIn(1, 30)
        fun at(i: Item) = if (i.at > 0) i.at else fromName(i.name, zone)
        val sorted = items.sortedWith(compareByDescending<Item> { at(it) }.thenByDescending { it.name })
        val days = HashSet<LocalDate>()
        val out = ArrayList<String>()
        for (i in sorted) {
            val day = Instant.fromEpochMilliseconds(at(i)).toLocalDateTime(zone).date
            // Se queda si es la primera (la más nueva) de su día y aún caben días; si no, sobra.
            if (days.size < k && days.add(day)) continue
            out += i.name
        }
        return out
    }
}

/** Reglas de la carpeta elegida (lógica pura). */
object BackupFolderRules {
    /**
     * Texto para cuando LiveContainer entrega una copia temporal en vez de la carpeta: pasa con «(Legacy) Fix File Picker» activado
     * (LiveContainer, TweakLoader/DocumentPicker.m), que fuerza `asCopy`.
     */
    const val FIX_PICKER = "LiveContainer ha entregado una copia temporal en vez de la carpeta. En LiveContainer, mantén pulsada AllThis › Ajustes, " +
        "desactiva «(Legacy) Fix File Picker» y vuelve a elegir la carpeta."

    /** Null si la carpeta vale; si no, por qué. */
    fun problem(path: String, isDirectory: Boolean): String? {
        val p = path.trimEnd('/')
        return when {
            p.isBlank() -> "No se ha elegido ninguna carpeta."
            "/tmp/" in "$p/" || Regex("-Inbox(/|$)").containsMatchIn(p) || "/Inbox/" in "$p/" -> FIX_PICKER
            !isDirectory -> "Eso no es una carpeta. Elige una carpeta (por ejemplo, una nueva «Copias de AllThis» en iCloud Drive)."
            else -> null
        }
    }
}

/** Un archivo de la carpeta de copias. */
data class FolderEntry(val name: String, val size: Long, val modified: Long)

/** Lo que hay en la carpeta, o por qué no se puede ver ([entries] null). */
class FolderListing(val entries: List<FolderEntry>?, val problem: String?)

/**
 * Disco para la copia por bloques (iPhone: Foundation y UIKit; escritorio: archivos de verdad en la carpeta de pruebas). Rutas
 * absolutas.
 */
expect object BackupDisk {
    /** ¿Se pueden leer y escribir los archivos protegidos? (false con el iPhone bloqueado: `isProtectedDataAvailable`). */
    fun protectedDataAvailable(): Boolean
    /** Crea un archivo vacío (y sus carpetas), protegido por iOS. Si ya existía, lo deja vacío. */
    fun startFile(path: String): Boolean
    /** Añade bytes al final. */
    fun append(path: String, bytes: ByteArray): Boolean
    /** Pone [from] en lugar de [to] (si [to] existe, lo sustituye). */
    fun replace(from: String, to: String): Boolean
    /** Copia un archivo (no sobrescribe). */
    fun copy(from: String, to: String): Boolean
    /**
     * Segundo nombre para el mismo archivo (enlace duro, no ocupa espacio; si el disco no lo admite, una copia). No sobrescribe. Sirve
     * para «congelar» la copia que se sube a Drive: aunque `ultima.allthis` pase a ser otra, este nombre sigue siendo la de antes.
     */
    fun link(from: String, to: String): Boolean
    /** Pide a iOS un rato para terminar si la app pasa a segundo plano (`beginBackgroundTask`). Devuelve el identificador. */
    fun beginBackground(): Long
    fun endBackground(id: Long)
}

/**
 * Carpeta elegida una vez para las copias (iPhone: selector de carpetas de iOS y marcador; escritorio: carpeta fijada por las
 * pruebas). El marcador es de este iPhone: no va en [AppData] ni en las copias.
 */
expect object BackupFolder {
    /** Abre el selector de carpetas. [onResult] (nombre de la carpeta, o null y el motivo) en el hilo principal. */
    fun pick(onResult: (String?, String?) -> Unit)
    /** Nombre de la carpeta elegida, o null si no hay. */
    fun chosenName(): String?
    fun list(): FolderListing
    /**
     * Copia [source] (ruta absoluta) a la carpeta como [name]: primero `name.partial` y después se renombra. La fecha del archivo
     * queda en [at] (el momento de la copia): con ella se ordenan las versiones. Null = bien.
     */
    fun put(source: String, name: String, at: Long): String?
    /** Copia [name] de la carpeta a [dest] (ruta absoluta), para restaurarla. Null = bien. */
    fun fetch(name: String, dest: String): String?
    /** Manda [name] a la papelera (`trashItemAtURL`). Si no se puede, no se borra: null = bien, si no, el motivo. */
    fun trash(name: String): String?
    /** Olvida la carpeta (los archivos que hay en ella no se tocan). */
    fun forget()
}

/** Escritura con búfer de 1 MB (abrir el archivo por cada trozo de 64 KB sería lento). */
internal class FileSink(private val path: String, private val alive: () -> Boolean = { true }) : (ByteArray) -> Boolean {
    private val buf = ByteArray(1 shl 20)
    private var used = 0
    var written = 0L; private set

    override fun invoke(b: ByteArray): Boolean {
        var i = 0
        while (i < b.size) {
            if (used == buf.size && !flush()) return false
            val n = minOf(buf.size - used, b.size - i)
            b.copyInto(buf, used, i, i + n)
            used += n; i += n
        }
        return true
    }

    fun flush(): Boolean {
        if (used == 0) return true
        if (!alive()) return false
        val ok = BackupDisk.append(path, buf.copyOf(used))
        if (ok) written += used
        used = 0
        return ok
    }
}

/** Contraseña de la copia automática en el Llavero (solo este iPhone). */
object AutoBackupKeys {
    internal const val ACCOUNT = "automatica"
    fun has(): Boolean = runCatching { SecretKeys.loadText(SecretKeys.BACKUP, ACCOUNT) }.getOrNull() != null
    internal fun load(): String? = runCatching { SecretKeys.loadText(SecretKeys.BACKUP, ACCOUNT) }.getOrNull()
    /** Guarda la contraseña (ya comprobada con [BackupPassword]). Null = bien. */
    fun save(password: String): String? {
        BackupPassword.problem(password)?.let { return it }
        return SecretKeys.saveText(SecretKeys.BACKUP, ACCOUNT, password)
    }
    fun forget(): String? = SecretStore.delete(SecretKeys.BACKUP, ACCOUNT)
}

/** Qué pidió la copia: todo (automática), o un destino concreto (`allthis://copia?destino=carpeta|drive`). */
enum class BackupTarget(val code: String) { ALL("todo"), FOLDER("carpeta"), DRIVE("drive") }

/** Lo que pasó al hacer una copia. Sin datos personales. */
data class AutoBackupOutcome(
    val code: String,
    val at: Long,
    val written: IPhoneBackupStream.Written? = null,
    /** null = no se copió a la carpeta (no hay o no se pidió); "" = bien; texto = el problema. */
    val folder: String? = null,
    val trashed: Int = 0,
    val trashFailed: Int = 0,
    /** Hay que subirla a Drive (se hace en el hilo principal, después). */
    val driveWanted: Boolean = false,
    val forced: Boolean = false,
) {
    val ok get() = code == "ok"
}

/** Estado que enseña la pantalla mientras se hace la copia (lo lee con collectAsState). */
data class AutoBackupRun(val running: Boolean = false, val step: String = "", val last: String = "")

object AutoBackupRunner {
    internal const val DIR = "Copias"
    internal const val LATEST = "ultima.allthis"
    internal const val PREVIOUS = "anterior.allthis"
    internal const val STATE = "copia-automatica.json"
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _status = MutableStateFlow(AutoBackupRun())
    val status: StateFlow<AutoBackupRun> = _status

    /** Iteraciones de PBKDF2 (las pruebas usan menos para ir rápido; el formato las guarda en la cabecera). */
    internal var iterations = IPhoneBackup.ITERATIONS

    fun internalPath(): String = "${AppDisk.documents()}/$DIR/$LATEST"
    fun previousPath(): String = "${AppDisk.documents()}/$DIR/$PREVIOUS"

    fun state(): AutoBackupState =
        runCatching { LocalFiles.read(STATE)?.takeIf { it.isNotBlank() }?.let { json.decodeFromString(AutoBackupState.serializer(), it) } }.getOrNull() ?: AutoBackupState()

    private fun saveState(s: AutoBackupState) { runCatching { LocalFiles.write(STATE, json.encodeToString(AutoBackupState.serializer(), s)) } }

    /**
     * Lo llama la app al abrirse y al volver a primer plano ([AppTriggers]): si toca, hace la copia en segundo plano y no bloquea
     * nada. Lo que no toca no hace nada (ni siquiera lo anota).
     */
    fun maybeRun(store: Store, trigger: AppTrigger) {
        if (trigger == AppTrigger.REMINDERS_CHANGED) return
        val d = store.data.value
        val st = state()
        val reason = AutoBackupPolicy.skipReason(d.autoBackup, st, Store.now(), AutoBackupKeys.has(), runCatching { BackupDisk.protectedDataAvailable() }.getOrDefault(false),
            BackupReminder.hasData(d), force = false)
        if (reason != null) {
            // Solo lo que la persona tiene que saber queda en el registro técnico (sin datos).
            if (reason in setOf("sin-contrasena", "bloqueado")) TechLog.event("copia", "omitida", reason)
            // Sin nada que hacer en la carpeta, puede quedar una subida a Drive a medias: se sigue.
            if (reason == "no-toca") resumeDrive(store)
            return
        }
        launch(store, BackupTarget.ALL, force = false)
    }

    /** Hace la copia en segundo plano (el resultado se aplica en el hilo principal). */
    fun launch(store: Store, target: BackupTarget, force: Boolean, onDone: (AutoBackupOutcome) -> Unit = {}) {
        val snapshot = store.data.value
        val now = Store.now()
        scope.launch {
            val o = runNow(snapshot, target, force, now)
            MainThread.post { apply(store, o); onDone(o) }
        }
    }

    /**
     * Hace la copia ya (fuera del hilo principal) y devuelve qué pasó. No toca [Store]: lo hace [apply] después, en el hilo principal.
     */
    suspend fun runNow(d: AppData, target: BackupTarget, force: Boolean, now: Long): AutoBackupOutcome {
        if (!mutex.tryLock()) return AutoBackupOutcome("en-marcha", now)
        try {
            return withContext(Dispatchers.Default) { run(d, target, force, now) }
        } finally { mutex.unlock() }
    }

    private fun run(d: AppData, target: BackupTarget, force: Boolean, now: Long): AutoBackupOutcome {
        val st = state()
        val password = AutoBackupKeys.load()
        val reason = AutoBackupPolicy.skipReason(d.autoBackup, st, now, password != null, runCatching { BackupDisk.protectedDataAvailable() }.getOrDefault(false),
            BackupReminder.hasData(d), force = force)
        if (reason != null) return AutoBackupOutcome(reason, now, forced = force)
        _status.value = AutoBackupRun(true, "Preparando la copia…", _status.value.last)
        TechLog.event("copia", "inicio", target.code + if (force) " forzada" else "")
        val bg = runCatching { BackupDisk.beginBackground() }.getOrDefault(-1L)
        try {
            val docs = AppDisk.documents()
            // Espacio: lo que ocupan los archivos y los datos, con margen.
            val need = AutoBackupPolicy.spaceNeeded(IPhoneBackup.filePaths(d).sumOf { p -> if (IPhoneBackup.safePath(p)) AppDisk.size("$docs/$p") ?: 0L else 0L } + 4L * 1024 * 1024)
            val free = runCatching { AppDisk.space() }.getOrNull()?.let { it.important ?: it.free }
            if (free != null && free < need) return finish(st, AutoBackupOutcome("espacio", now, forced = force))

            val latest = internalPath()
            val partial = "$latest.partial"
            if (!BackupDisk.startFile(partial)) return finish(st, AutoBackupOutcome("escritura", now, forced = force))
            val alive = { runCatching { BackupDisk.protectedDataAvailable() }.getOrDefault(false) }
            val sink = FileSink(partial, alive)
            _status.value = AutoBackupRun(true, "Cifrando la copia por bloques…", _status.value.last)
            val written = try {
                IPhoneBackupStream.write(d, password!!, now, size = { p -> AppDisk.size("$docs/$p") }, read = { p, off, max -> AppDisk.read("$docs/$p", off, max) },
                    out = sink, iterations = iterations, alive = alive).also { if (!sink.flush()) throw IPhoneBackupStream.Aborted(if (!alive()) "bloqueado" else "escritura", "") }
            } catch (e: IPhoneBackupStream.Aborted) {
                runCatching { AppDisk.delete(partial) }
                return finish(st, AutoBackupOutcome(e.code, now, forced = force))
            } catch (e: IllegalArgumentException) {
                runCatching { AppDisk.delete(partial) }
                return finish(st, AutoBackupOutcome("clave", now, forced = force))
            }
            // La anterior pasa a «anterior.allthis» y la nueva ocupa su sitio (las dos son copias propias de AllThis).
            if (AppDisk.exists(latest)) BackupDisk.replace(latest, previousPath())
            if (!BackupDisk.replace(partial, latest)) { runCatching { AppDisk.delete(partial) }; return finish(st, AutoBackupOutcome("escritura", now, forced = force)) }

            // Carpeta elegida: copia con fecha en el nombre y rotación a la papelera.
            var folder: String? = null; var trashed = 0; var trashFailed = 0
            val wantsFolder = target != BackupTarget.DRIVE && d.autoBackup.folderOn && runCatching { BackupFolder.chosenName() }.getOrNull() != null
            if (wantsFolder) {
                _status.value = AutoBackupRun(true, "Copiando a la carpeta…", _status.value.last)
                val name = GoogleDrive.backupName(now)
                folder = runCatching { BackupFolder.put(latest, name, now) }.getOrElse { "No se pudo copiar a la carpeta." } ?: ""
                // Se rota siempre (también en las forzadas): se queda la más nueva de cada día de los N últimos días con copia.
                if (folder == "") {
                    val entries = BackupFolder.list().entries.orEmpty()
                    for (old in AutoBackupPolicy.toRotate(entries, d.autoBackup.keep)) {
                        if (runCatching { BackupFolder.trash(old) }.getOrElse { "error" } == null) trashed++ else trashFailed++
                    }
                }
            }
            val driveWanted = target == BackupTarget.DRIVE || (target == BackupTarget.ALL && d.autoBackup.driveAuto)
            TechLog.event("copia", "hecha", "archivos=${written.files} carpeta=${if (folder == null) "no" else if (folder == "") "ok" else "fallo"} papelera=$trashed")
            return finish(st, AutoBackupOutcome("ok", now, written, folder, trashed, trashFailed, driveWanted, force))
        } finally {
            runCatching { BackupDisk.endBackground(bg) }
        }
    }

    private fun finish(st: AutoBackupState, o: AutoBackupOutcome): AutoBackupOutcome {
        val next = if (o.ok) st.copy(lastAt = o.at, lastTryAt = o.at, lastCode = "ok", lastFolderAt = if (o.folder == "") o.at else st.lastFolderAt,
            trashFailed = o.trashFailed, lastBytes = o.written?.bytes ?: 0, lastFiles = o.written?.files ?: 0, lastMissing = o.written?.missing ?: 0)
        else st.copy(lastTryAt = o.at, lastCode = o.code)
        if (o.code !in setOf("apagada", "no-toca", "en-marcha")) saveState(next)
        if (!o.ok) TechLog.event("copia", "fallo", o.code)
        _status.value = AutoBackupRun(false, "", describe(o))
        return o
    }

    /** Frase para la persona. */
    fun describe(o: AutoBackupOutcome): String {
        if (!o.ok) return AutoBackupPolicy.message(o.code)
        val w = o.written
        return buildString {
            append("Copia hecha")
            if (w != null) append(if (w.files == 0) " (sin archivos)" else " con ${w.files} archivo${if (w.files == 1) "" else "s"}")
            append(" en este iPhone")
            when (o.folder) {
                null -> Unit
                "" -> append(" y en la carpeta elegida")
                else -> append(". En la carpeta no: ${o.folder}")
            }
            append(".")
            if (o.trashed > 0) append(" ${o.trashed} copia${if (o.trashed == 1) "" else "s"} antigua${if (o.trashed == 1) "" else "s"} a la papelera.")
            if (o.trashFailed > 0) {
                val one = o.trashFailed == 1
                append(" ${o.trashFailed} copia${if (one) "" else "s"} antigua${if (one) "" else "s"} no se ${if (one) "pudo" else "pudieron"} mandar a la papelera: se conserva${if (one) "" else "n"}.")
            }
            if (w != null && w.missing > 0) append(" ${w.missing} archivo${if (w.missing == 1) " ya no estaba" else "s ya no estaban"} en el iPhone.")
        }
    }

    /**
     * En el hilo principal: si la copia salió del iPhone (carpeta), cuenta como copia hecha para el recordatorio; y si hay que
     * subirla, empieza la subida a Drive.
     */
    fun apply(store: Store, o: AutoBackupOutcome, drive: DriveSync? = null) {
        if (!o.ok) return
        if (o.folder == "") store.markBackup(o.at)
        if (o.driveWanted) uploadDrive(store, drive ?: DriveSync.shared())
    }

    /** Sube la copia interna a Drive (si está conectado y la conexión lo permite). Lo que pasa queda en [status]. */
    fun uploadDrive(store: Store, drive: DriveSync = DriveSync.shared(), done: (String?) -> Unit = {}) {
        val s = store.data.value.autoBackup
        val why = when {
            !drive.configured -> "Google Drive no está configurado en esta versión."
            !drive.connected -> if (drive.state.reconnect) "Google Drive: vuelve a conectar." else null
            else -> WifiRule.refusal(s.driveWifiOnly, NetPath.current())?.let { "Google Drive: $it" }
        }
        if (!drive.connected || why != null) { why?.let { _status.value = _status.value.copy(last = _status.value.last + " " + it) }; done(why); return }
        val path = internalPath()
        if (!AppDisk.exists(path)) { done("No hay copia interna que subir."); return }
        _status.value = _status.value.copy(running = true, step = "Subiendo a Google Drive…")
        drive.uploadFile(path, s.driveKeep, progress = { sent, total ->
            _status.value = _status.value.copy(step = "Subiendo a Google Drive… ${if (total > 0) sent * 100 / total else 0} %")
        }) { err ->
            if (err == null) store.markBackup(Store.now())
            _status.value = AutoBackupRun(false, "", (_status.value.last + " " + (err ?: "Subida a Google Drive.")).trim())
            done(err)
        }
    }

    /** Al abrir AllThis: sigue la subida a Drive que quedó a medias, si la hay. */
    fun resumeDrive(store: Store, drive: DriveSync = DriveSync.shared()) {
        if (!drive.configured || !drive.connected || !drive.hasPending) return
        if (WifiRule.refusal(store.data.value.autoBackup.driveWifiOnly, NetPath.current()) != null) return
        drive.resume { err -> if (err == null) store.markBackup(Store.now()) }
    }

    internal fun resetForTests() { _status.value = AutoBackupRun(); iterations = IPhoneBackup.ITERATIONS }
}

/** Cambios de los ajustes de la copia automática. */
fun Store.setAutoBackup(change: (AutoBackupSettings) -> AutoBackupSettings) = update { d ->
    val n = change(d.autoBackup)
    d.copy(autoBackup = n.copy(days = n.days.coerceIn(0, 30), keep = n.keep.coerceIn(1, 30), driveKeep = n.driveKeep.coerceIn(GoogleDrive.keepRange)))
}

/**
 * Restaurar una copia por bloques (10-dic): la copia cifrada se descifra a un ZIP temporal, se comprueba entera y solo entonces se
 * guardan sus archivos uno a uno y se juntan los datos. Sirve para copias de cualquier tamaño (la de Ajustes la lee entera en memoria).
 */
object BlockRestore {
    /** Una copia abierta: del iPhone por bloques, o de Android / JSON antiguo (pequeñas: se abren en memoria como siempre). */
    sealed interface Opened {
        val temp: String
        class IPhone(val backup: IPhoneBackupStream.Opened, override val temp: String) : Opened
        class Other(val backup: OpenedBackup, override val temp: String) : Opened
    }

    /** Copias de Android o JSON que se abren en memoria: hasta 300 MB. */
    internal const val MAX_MEMORY = 300L * 1024 * 1024

    /**
     * Descifra y comprueba [path] (ruta absoluta del `.allthis`). Fuera del hilo principal. Lanza [AndroidImportException] con el motivo.
     * No se cancela a medias ([NonCancellable]). Si quien la pidió se cancela (se cerró la pantalla) mientras se abría, Kotlin descarta
     * el resultado al volver: entonces se cierra aquí mismo, para que su ZIP en claro no se quede en tmp/ (revisión del 10-dic).
     */
    suspend fun open(path: String, password: String): Opened {
        var done: Opened? = null
        try {
            return withContext(NonCancellable + Dispatchers.Default) { openNow(path, password).also { done = it } }
        } catch (e: kotlinx.coroutines.CancellationException) {
            done?.let { close(it) }
            throw e
        }
    }

    private fun openNow(path: String, password: String): Opened = run {
        val total = AppDisk.size(path) ?: throw AndroidImportException("No se pudo leer la copia.")
        val temp = "${AppDisk.temp()}/$TEMP_PREFIX${Store.now()}.zip"
        if (!BackupDisk.startFile(temp)) throw AndroidImportException("No se pudo preparar la copia (¿falta espacio?).")
        opening.update { it + temp }
        try {
            val sink = FileSink(temp)
            val alive = { runCatching { BackupDisk.protectedDataAvailable() }.getOrDefault(false) }
            val plain = SecureStreamDecryptor.decrypt(total, { off, len -> AppDisk.read(path, off, len) }, password, sink, alive)
            if (!sink.flush()) throw AndroidImportException("No se pudo preparar la copia (¿falta espacio?).")
            val readAt: (Long, Int) -> ByteArray? = { off, len -> AppDisk.read(temp, off, len) }
            val head = readAt(0, 2) ?: ByteArray(0)
            when {
                head.size == 2 && head[0] == 0x50.toByte() && head[1] == 0x4B.toByte() && IPhoneBackupStream.isIPhone(plain, readAt) ->
                    Opened.IPhone(IPhoneBackupStream.open(plain, readAt, alive), temp)
                plain > MAX_MEMORY -> throw AndroidImportException("Es una copia de Android o antigua demasiado grande para abrirla aquí.")
                else -> {
                    val bytes = readAt(0, plain.toInt()) ?: throw AndroidImportException("No se pudo leer la copia.")
                    val o = when {
                        bytes.size >= 2 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte() -> OpenedBackup.Android(AndroidImport.readZip(bytes) { "android/$it" })
                        bytes.isNotEmpty() && bytes[0] == '{'.code.toByte() -> OpenedBackup.IPhone(bytes.decodeToString())
                        else -> throw AndroidImportException("La copia no tiene un formato conocido.")
                    }
                    Opened.Other(o, temp)
                }
            }
        } catch (e: Throwable) {
            opening.update { it - temp }
            runCatching { AppDisk.delete(temp) }
            throw if (e is AndroidImportException) e else AndroidImportException("No se pudo leer la copia.")
        }
    }

    /** «Copia del iPhone del 9 dic 2026: 12 notas…» */
    fun summary(o: Opened): String = when (o) {
        is Opened.IPhone -> {
            val d = runCatching { Json { ignoreUnknownKeys = true }.decodeFromString(AppData.serializer(), o.backup.json) }.getOrNull()
            "Copia del iPhone" + (if (o.backup.createdAt > 0) " del ${Format.date(Format.dayOf(o.backup.createdAt))}" else "") +
                ": ${d?.let { BackupSummary.of(it, o.backup.fileCount) } ?: "datos"}." +
                (if (o.backup.skipped > 0) " ${o.backup.skipped} archivo${if (o.backup.skipped == 1) "" else "s"} no entraron en la copia." else "")
        }
        is Opened.Other -> when (val b = o.backup) {
            is OpenedBackup.Android -> "Copia de Android: ${b.result.summary}."
            is OpenedBackup.IPhone -> "Copia antigua del iPhone."
        }
    }

    /** Guarda los archivos que faltan (fuera del hilo principal). Devuelve las rutas disponibles y cuántos fallaron. */
    suspend fun saveFiles(o: Opened.IPhone): Pair<Set<String>, Int> = withContext(NonCancellable + Dispatchers.Default) {
        val docs = AppDisk.documents()
        // «size», y no «exists»: una carpeta no es un archivo. Dada por buena, al borrar ese documento se borraría la carpeta entera.
        IPhoneBackupStream.saveFiles(o.backup, exists = { rel -> AppDisk.size("$docs/$rel") != null || FileIo.exists(rel) }) { rel, body ->
            val abs = "$docs/$rel"
            val partial = "$abs.partial"
            if (!BackupDisk.startFile(partial)) return@saveFiles false
            val sink = FileSink(partial)
            val ok = runCatching { body(sink) && sink.flush() }.getOrDefault(false) && AppDisk.move(partial, abs)
            if (!ok) runCatching { AppDisk.delete(partial) }
            ok
        }
    }

    /** En el hilo principal: junta los datos (sin borrar ni pisar nada) con los archivos ya guardados. */
    fun restore(store: Store, o: Opened.IPhone, saved: Pair<Set<String>, Int>): String = store.restoreIPhone(o.backup.json, emptyMap(), saved.first, saved.second)

    /** Borra el ZIP temporal (es una copia en claro de AllThis en tmp/, no un archivo de la persona). */
    fun close(o: Opened?) { o?.let { opening.update { s -> s - it.temp }; runCatching { AppDisk.delete(it.temp) } } }

    internal const val TEMP_PREFIX = "restaurar-"
    /** ZIP en claro abiertos ahora mismo (no se barren). Se cambia con `update` (se toca desde varios hilos). */
    private val opening = MutableStateFlow<Set<String>>(emptySet())
    /** Lo que AllThis deja en tmp/ al restaurar: el ZIP en claro y las copias (cifradas) traídas de la carpeta o de Drive. */
    private val tempNames = Regex("^(restaurar-\\d+\\.zip|(carpeta|drive)-\\d+\\.allthis)$")

    /**
     * Borra de tmp/ los ZIP en claro de restauraciones que quedaron a medias (la app se cerró, o se salió de la pantalla en mal
     * momento) y las copias traídas para restaurar. Solo esos nombres y nunca lo que está abierto. Devuelve cuántos ha quitado.
     */
    fun sweepTemp(): Int = runCatching { AppDisk.list(AppDisk.temp()) }.getOrDefault(emptyList())
        .filter { e -> tempNames.matches(e.path.substringAfterLast('/')) && e.path !in opening.value && runCatching { AppDisk.delete(e.path) }.getOrDefault(false) }
        .size
}
