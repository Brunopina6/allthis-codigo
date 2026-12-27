package com.allthis.ios.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

// Datos a salvo (hoja de ruta 0.14, puntos 5 y 6, 11-dic): versión de los datos antes de abrirlos, copias diarias del último
// archivo bueno, «Recuperar datos» y comprobación de la protección de archivos de iOS. Nada de aquí borra datos del usuario:
// las copias diarias solo se reemplazan entre ellas, y las copias «ilegibles» o de una versión más nueva no se tocan nunca.

/** Número de compilación de la app (CFBundleVersion: 13 en la 0.13); 0 si no se sabe (en el ordenador). */
expect object AppBuild {
    fun number(): Int
}

/** Cabecera del archivo de datos: formato ([AppData.version]) y compilación que lo guardó (0 = no consta). */
data class DataHeader(val version: Int = 1, val build: Int = 0)

/**
 * Versión de los datos. Al guardar, [Store] pone delante del JSON la compilación de la app («savedByBuild»; [AppData] no tiene ese
 * campo y lo ignora al leer). Al abrir, si los datos los guardó una compilación más nueva que la instalada (caso de instalar una IPA
 * más vieja encima) o tienen un formato más nuevo, no se guarda nada encima: la versión vieja perdería lo que no entiende.
 */
object DataVersion {
    /** Formato de datos que entiende esta app. Solo se sube si un cambio deja los datos ilegibles para las versiones anteriores. */
    val current: Int = 1

    /** Clave que se pone al principio del archivo con la compilación que lo guardó. */
    internal const val buildKey = "savedByBuild"

    private val buildRx = Regex("^\\s*\\{\\s*\"$buildKey\"\\s*:\\s*(\\d{1,9})")
    private val versionRx = Regex("^\\s*\\{\\s*(?:\"$buildKey\"\\s*:\\s*\\d{1,9}\\s*,\\s*)?\"version\"\\s*:\\s*(\\d{1,9})")

    /** Lee la cabecera mirando solo el principio del texto (no hace falta leer todo el JSON). Sin cabecera: formato 1, compilación 0. */
    fun header(text: String): DataHeader {
        val head = text.take(400)
        return DataHeader(
            version = versionRx.find(head)?.groupValues?.get(1)?.toIntOrNull() ?: 1,
            build = buildRx.find(head)?.groupValues?.get(1)?.toIntOrNull() ?: 0,
        )
    }

    /** El JSON de [AppData] con la compilación delante. Con [build] desconocido (0) se deja tal cual. */
    fun stamp(json: String, build: Int): String = when {
        build <= 0 || !json.startsWith("{") -> json
        json.trimEnd() == "{}" -> "{\"$buildKey\":$build}"
        else -> "{\"$buildKey\":$build," + json.substring(1)
    }

    /** Los datos son de una versión más nueva que la app instalada ([appBuild] 0 = no se sabe: solo cuenta el formato). */
    fun newer(h: DataHeader, appBuild: Int): Boolean = h.version > current || (appBuild > 0 && h.build > appBuild)

    /** Aviso para la persona cuando [newer]: qué pasa y qué hacer, sin tecnicismos. */
    fun newerMessage(h: DataHeader, appBuild: Int): String {
        val which = if (appBuild > 0 && h.build > appBuild) " (la ${h.build}; esta es la $appBuild)" else ""
        return "Tus datos los guardó una versión más nueva de AllThis$which. Para no estropearlos, esta versión no guardará ningún cambio. " +
            "Instala la versión más nueva, o ve a Ajustes › Diagnóstico › Tus datos. No se ha borrado nada."
    }
}

/** Una copia diaria del archivo de datos: hueco (1…[DailyCopies.keep]), día (AAAA-MM-DD), cuándo (ms) y tamaño en caracteres. */
@Serializable
data class DailyCopy(val slot: Int, val day: String, val at: Long, val size: Int = 0)

/** Índice de las copias diarias. [paused]: no se hacen copias nuevas (hay datos ilegibles sin recuperar; ver [DailyCopies.pause]). */
@Serializable
data class DailyIndex(val copies: List<DailyCopy> = emptyList(), val paused: Boolean = false, val pausedAt: Long = 0)

/**
 * Copia diaria del último archivo bueno: al abrir AllThis (y al guardar, si cambia el día) se copia el archivo de datos que se acaba
 * de leer o guardar bien. Se guardan [keep] copias en huecos fijos («allthis.json.diaria-1»…): la de un día nuevo reemplaza a la
 * más vieja. No se borra ningún otro archivo.
 *
 * Si los datos no se pudieron leer, las copias se ponen en pausa ([pause]) hasta recuperarlos o decir que no hace falta ([resume]):
 * si no, en unos días las copias buenas de antes se reemplazarían por copias de la app vacía.
 */
object DailyCopies {
    /** Cuántas copias diarias se guardan. */
    val keep: Int = 3

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun copyName(fileName: String, slot: Int) = "$fileName.diaria-$slot"
    fun indexName(fileName: String) = "$fileName.diarias"

    /** Hueco para la copia de [today]: null si ya hay una de hoy o están en pausa; si no, uno libre o el de la copia más vieja. */
    fun slotFor(index: DailyIndex, today: String): Int? {
        if (index.paused || index.copies.any { it.day == today }) return null
        val used = index.copies.map { it.slot }.toSet()
        (1..keep).firstOrNull { it !in used }?.let { return it }
        return index.copies.filter { it.slot in 1..keep }.minWithOrNull(compareBy<DailyCopy> { it.day }.thenBy { it.at })?.slot ?: 1
    }

    /** El índice con [copy] en su hueco (reemplaza la que hubiera ahí), de la más nueva a la más vieja. */
    fun withCopy(index: DailyIndex, copy: DailyCopy): DailyIndex =
        index.copy(copies = (index.copies.filterNot { it.slot == copy.slot } + copy).sortedWith(compareByDescending<DailyCopy> { it.day }.thenByDescending { it.at }))

    /** null si iOS no deja leer el índice (iPhone bloqueado): entonces no se toca nada. Con el índice estropeado cuentan las copias que hay, sin fecha. */
    fun readIndex(fileName: String): DailyIndex? {
        val text = try { LocalFiles.read(indexName(fileName)) } catch (e: Exception) { return null }
        if (text.isNullOrBlank()) return DailyIndex()
        return runCatching { json.decodeFromString(DailyIndex.serializer(), text) }.getOrElse {
            val there = LocalFiles.names("$fileName.diaria-").toSet()
            DailyIndex((1..keep).filter { copyName(fileName, it) in there }.map { DailyCopy(it, "", 0) })
        }
    }

    private fun writeIndex(fileName: String, index: DailyIndex) = LocalFiles.write(indexName(fileName), json.encodeToString(DailyIndex.serializer(), index))

    /** Guarda la copia de hoy de [text] (un archivo que se acaba de leer o guardar bien) si aún no hay. Nunca falla hacia fuera. */
    fun take(fileName: String, text: String, today: String, now: Long): Boolean = try {
        val index = readIndex(fileName)
        val slot = index?.let { slotFor(it, today) }
        if (index == null || slot == null) false
        else {
            LocalFiles.write(copyName(fileName, slot), text)
            writeIndex(fileName, withCopy(index, DailyCopy(slot, today, now, text.length)))
            TechLog.event("datos", "copia-diaria", "hueco=$slot")
            true
        }
    } catch (e: Exception) { false }

    /** Datos ilegibles: no se hacen copias nuevas hasta [resume] (las de antes quedan como estaban). */
    fun pause(fileName: String, now: Long) {
        runCatching { readIndex(fileName)?.let { if (!it.paused) writeIndex(fileName, it.copy(paused = true, pausedAt = now)) } }
    }

    fun resume(fileName: String) {
        runCatching { readIndex(fileName)?.let { if (it.paused) writeIndex(fileName, it.copy(paused = false, pausedAt = 0)) } }
    }
}

/** De dónde se puede recuperar: copia diaria, datos que no se pudieron leer o datos de una versión más nueva. */
enum class RescueKind { DAILY, UNREADABLE, NEWER }

/** Un archivo de la carpeta de AllThis desde el que se puede recuperar. [at] en ms (0 = no se sabe); [day] solo en las diarias. */
data class RescueSource(val name: String, val kind: RescueKind, val at: Long, val day: String = "")

/** Lo que se ha podido leer de una copia. [dropped]: elementos o apartados estropeados que se han dejado fuera. */
data class Salvaged(val data: AppData, val dropped: Int, val whole: Boolean)

/** «Recuperar datos» (Ajustes › Diagnóstico › Tus datos): lógica pura, sin pantalla. */
object DataRescue {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    internal const val unreadableTag = "ilegible-"
    internal const val newerTag = "version-nueva-"

    fun unreadableName(fileName: String, at: Long) = "$fileName.$unreadableTag$at"
    fun newerName(fileName: String, at: Long) = "$fileName.$newerTag$at"

    /** Las copias que hay entre [names] (archivos de la carpeta de AllThis), de la más reciente a la más antigua. */
    fun sources(fileName: String, names: List<String>, index: DailyIndex): List<RescueSource> {
        val out = mutableListOf<RescueSource>()
        for (n in names.distinct()) {
            if (!n.startsWith("$fileName.")) continue
            val rest = n.removePrefix("$fileName.")
            when {
                rest.startsWith(unreadableTag) -> rest.removePrefix(unreadableTag).toLongOrNull()?.let { out += RescueSource(n, RescueKind.UNREADABLE, it) }
                rest.startsWith(newerTag) -> rest.removePrefix(newerTag).toLongOrNull()?.let { out += RescueSource(n, RescueKind.NEWER, it) }
                rest.startsWith("diaria-") -> rest.removePrefix("diaria-").toIntOrNull()?.takeIf { it in 1..DailyCopies.keep }?.let { slot ->
                    val c = index.copies.firstOrNull { it.slot == slot }
                    out += RescueSource(n, RescueKind.DAILY, c?.at ?: 0, c?.day.orEmpty())
                }
            }
        }
        return out.sortedByDescending { it.at }
    }

    private fun whenText(ms: Long) = "${Format.date(Format.dayOf(ms))} a las ${Time.hhmm(ms)}"

    /** Nombre para la persona, sin rutas. */
    fun label(s: RescueSource): String = when (s.kind) {
        RescueKind.DAILY -> "Copia diaria" + when {
            s.at > 0 -> " del ${whenText(s.at)}"
            s.day.isNotBlank() -> " del ${Format.date(s.day)}"
            else -> ""
        }
        RescueKind.UNREADABLE -> "Datos que no se pudieron leer" + (if (s.at > 0) " (apartados el ${whenText(s.at)})" else "")
        RescueKind.NEWER -> "Datos de una versión más nueva de AllThis" + (if (s.at > 0) " (guardados aparte el ${whenText(s.at)})" else "")
    }

    /**
     * Lee lo que se pueda de una copia. Primero entera; si no se puede, apartado por apartado y, en las listas, elemento por
     * elemento: se queda con lo que se lee bien y cuenta lo que se deja fuera. Null si ni siquiera es un JSON.
     */
    fun salvage(text: String): Salvaged? {
        runCatching { return Salvaged(json.decodeFromString(AppData.serializer(), text), 0, true) }
        val tree = runCatching { json.parseToJsonElement(text) }.getOrNull() as? JsonObject ?: return null
        var dropped = 0
        val kept = LinkedHashMap<String, JsonElement>()
        for ((key, value) in tree) {
            if (fits(key, value)) { kept[key] = value; continue }
            if (value is JsonArray) {
                val good = value.filter { fits(key, JsonArray(listOf(it))) }
                dropped += value.size - good.size
                if (good.isNotEmpty()) kept[key] = JsonArray(good)
            } else dropped++
        }
        // Si al final no se ha dejado nada fuera, se ha leído entera (así no se dice «0 elementos estropeados»).
        return runCatching { Salvaged(json.decodeFromJsonElement(AppData.serializer(), JsonObject(kept)), dropped, dropped == 0) }.getOrNull()
    }

    private fun fits(key: String, value: JsonElement): Boolean =
        runCatching { json.decodeFromJsonElement(AppData.serializer(), JsonObject(mapOf(key to value))) }.isSuccess

    /** Para restaurar con [Store.restoreIPhone] (sin la cabecera de compilación). */
    fun encode(d: AppData): String = json.encodeToString(AppData.serializer(), d)

    /** Hay algo que recuperar (datos o archivos de la bóveda; los ajustes solos no cuentan). */
    fun hasContent(d: AppData): Boolean = BackupReminder.hasData(d) || d.vault.isNotEmpty() || d.trash.isNotEmpty()

    /**
     * Elementos de la bóveda de la copia que faltan aquí. Solo si la bóveda es la misma (misma comprobación de clave) o aquí aún no
     * hay ninguna: están cifrados con la clave del Llavero de este iPhone, así que no se descifra nada.
     */
    fun vaultMerge(current: AppData, copy: AppData): AppData? {
        if (copy.vault.isEmpty() || copy.vaultCheck.isBlank()) return null
        if (current.vaultCheck.isNotBlank() && current.vaultCheck != copy.vaultCheck) return null
        val have = current.vault.map { it.id }.toSet()
        val extra = copy.vault.filter { it.id !in have }
        if (extra.isEmpty() && current.vaultCheck.isNotBlank()) return null
        return current.copy(vault = current.vault + extra, vaultCheck = current.vaultCheck.ifBlank { copy.vaultCheck })
    }
}

/** Copias desde las que se puede recuperar, de la más reciente a la más antigua (vacío si iOS no deja ver la carpeta). */
fun Store.rescueSources(): List<RescueSource> {
    val names = runCatching { LocalFiles.names("$fileName.") }.getOrDefault(emptyList())
    return DataRescue.sources(fileName, names, DailyCopies.readIndex(fileName) ?: DailyIndex())
}

/** Lo que trae una copia, para enseñarlo antes de recuperar (null si no se puede leer). Puede tardar: fuera del hilo principal. */
fun Store.previewRescue(s: RescueSource): Salvaged? = runCatching { LocalFiles.read(s.name) }.getOrNull()?.let(DataRescue::salvage)

/**
 * Recupera una copia sin borrar nada: añade lo que falta como al restaurar una copia ([Store.restoreIPhone], que se puede deshacer)
 * y los elementos de la bóveda que falten si es la misma bóveda. La copia se queda donde estaba. Reanuda las copias diarias.
 * [ready]: lo que ya se leyó para enseñarlo ([previewRescue]); así no se vuelve a leer en el hilo principal y se recupera justo lo
 * que la persona ha visto.
 */
fun Store.recoverFrom(s: RescueSource, ready: Salvaged? = null): String {
    if (isNewerData) return "Primero decide qué hacer con los datos de la versión más nueva (aquí arriba). No se ha cambiado nada."
    // Sin poder guardar (iPhone bloqueado o datos que no se pudieron leer ni copiar), lo recuperado se perdería al cerrar AllThis.
    if (!canSave) return "Ahora AllThis no puede guardar cambios (mira el aviso de arriba), así que recuperar no serviría. " +
        "Cierra AllThis y vuelve a abrirla con el iPhone desbloqueado. No se ha cambiado nada."
    val got = ready ?: run {
        val text = runCatching { LocalFiles.read(s.name) }.getOrNull()
            ?: return "No se pudo abrir esa copia (¿iPhone bloqueado?). No se ha cambiado nada."
        DataRescue.salvage(text) ?: return "Esa copia está demasiado estropeada para leerla. No se ha cambiado nada; la copia sigue guardada."
    }
    if (!DataRescue.hasContent(got.data)) return "Esa copia no tiene datos que recuperar (solo ajustes). No se ha cambiado nada."
    val merged = restoreIPhone(DataRescue.encode(got.data))
    val before = data.value.vault.size
    DataRescue.vaultMerge(data.value, got.data)?.let { v -> update { it.copy(vault = v.vault, vaultCheck = v.vaultCheck) } }
    val vaultAdded = data.value.vault.size - before
    // Solo si ha quedado escrito: si no, en unos días las copias buenas se reemplazarían por las de la app vacía.
    if (flush()) DailyCopies.resume(fileName)
    TechLog.event("datos", "recuperar", "tipo=${s.kind.name.lowercase()} fuera=${got.dropped}")
    return "Recuperado de «${DataRescue.label(s)}». " + merged +
        (if (vaultAdded > 0) " Además, $vaultAdded elemento${if (vaultAdded == 1) "" else "s"} de la bóveda." else "") +
        (if (got.dropped <= 0) "" else " ${got.dropped} elemento${if (got.dropped == 1) "" else "s"} estaba${if (got.dropped == 1) "" else "n"} estropeado${if (got.dropped == 1) "" else "s"} y se ha${if (got.dropped == 1) "" else "n"} dejado fuera; la copia sigue guardada.")
}

/** «No hace falta recuperar nada»: vuelven las copias diarias. No borra ninguna copia. */
fun Store.resumeDailyCopies() = DailyCopies.resume(fileName)

/** Las copias diarias están en pausa (datos ilegibles sin recuperar). */
fun Store.dailyCopiesPaused(): Boolean = DailyCopies.readIndex(fileName)?.paused == true

/** Si iOS ha aplicado de verdad la protección «solo con el iPhone desbloqueado» a los archivos de datos (punto 6, 11-dic). */
object FileProtection {
    private val _state = MutableStateFlow<Map<String, Boolean>>(emptyMap())

    /** Nombre del archivo → si la protección está aplicada (solo los que se han comprobado en esta sesión). */
    val state: StateFlow<Map<String, Boolean>> = _state

    /** Lo llama la escritura de archivos del iPhone después de comprobar los atributos del archivo. */
    fun note(name: String, applied: Boolean) {
        if (_state.value[name] == applied) return
        _state.value = _state.value + (name to applied)
        if (!applied) TechLog.event("datos", "proteccion-no-aplicada", kindOf(name))
    }

    internal fun kindOf(name: String): String = when {
        name == Store.FILE -> "datos"
        ".diaria" in name -> "copia-diaria"
        ".${DataRescue.unreadableTag}" in name || ".${DataRescue.newerTag}" in name -> "copia-aparte"
        name.startsWith(Store.FILE) -> "datos-extra"
        name == OldFiles.NOTE -> "antiguos"
        else -> "otro"
    }

    private fun label(name: String): String = when (kindOf(name)) {
        "datos" -> "el archivo de tus datos"
        "copia-diaria" -> "una copia diaria"
        "copia-aparte" -> "una copia apartada"
        "datos-extra" -> "un archivo de datos"
        "antiguos" -> "algún documento o foto de antes"
        else -> "un archivo de ajustes"
    }

    /** (aplicada en todos, texto): null = aún sin comprobar. */
    fun summary(state: Map<String, Boolean>): Pair<Boolean?, String> {
        val bad = state.filterValues { !it }.keys
        return when {
            state.isEmpty() -> null to "Aún no se ha comprobado: se comprueba cada vez que AllThis guarda tus datos."
            bad.isEmpty() -> true to "Comprobada: iOS ha cifrado tus datos y solo se pueden leer con el iPhone desbloqueado."
            else -> false to "iOS no ha aplicado la protección a ${bad.map(::label).distinct().joinToString(", ")}. Tus datos siguen ahí, " +
                "pero podrían leerse con el iPhone bloqueado. Reinicia el iPhone y abre AllThis; si sigue igual, haz una copia cifrada."
        }
    }

    internal fun reset() { _state.value = emptyMap() }
}

/**
 * Archivos que AllThis deja en la carpeta temporal para compartirlos (punto 6). Desde la 0.14 van en una carpeta propia, protegida,
 * que se borra al cerrar la hoja de compartir. Al abrir la app se quitan los que quedaron si la app se cerró con la hoja abierta,
 * los documentos descifrados de la bóveda que quedaron igual y las copias JSON sin cifrar de versiones anteriores.
 */
object SharedTemp {
    internal const val folderPrefix = "compartir-"
    internal const val vaultPrefix = "boveda-"
    private val oldPlainCopy = Regex("^AllThis-iPhone-\\d{4}-\\d{2}-\\d{2}.*\\.json$")

    /** Rutas (absolutas) de [entries] que se pueden quitar de [tempDir]. Nada fuera de tmp ni nada que no sea de AllThis. */
    fun leftovers(tempDir: String, entries: List<DiskEntry>): List<String> {
        val base = tempDir.replace('\\', '/').trimEnd('/') + "/"
        return entries.map { it.path }.filter { p ->
            val rel = p.replace('\\', '/').takeIf { it.startsWith(base) }?.removePrefix(base) ?: return@filter false
            val first = rel.substringBefore('/')
            if ('/' in rel) first.startsWith(folderPrefix) || first.startsWith(vaultPrefix) else oldPlainCopy.matches(rel)
        }
    }

    /** Quita lo que haya quedado (al abrir la app). Devuelve cuántos archivos se han quitado. Nunca falla hacia fuera. */
    fun sweep(): Int = runCatching {
        val dir = AppDisk.temp()
        val files = leftovers(dir, AppDisk.list(dir))
        val removed = files.count { AppDisk.delete(it) }
        // Las carpetas propias que se han quedado vacías (AppDisk.delete solo quita carpetas vacías).
        files.map { it.replace('\\', '/').substringBeforeLast('/') }.distinct()
            .filter { it.trimEnd('/') != dir.replace('\\', '/').trimEnd('/') }.forEach { AppDisk.delete(it) }
        if (removed > 0) TechLog.event("datos", "temporales-quitados", "n=$removed")
        removed
    }.getOrDefault(0)
}

/** «Exportar sin cifrar» (punto 6): no cuenta como copia completa (no lleva archivos ni la bóveda). */
object PlainExport {
    fun fileName(today: String) = "AllThis-iPhone-$today.json"

    const val message = "Archivo sin cifrar listo para compartir. No cuenta como copia de seguridad completa: no lleva notas de voz, " +
        "escaneos, fotos ni la bóveda. Para una copia completa usa «Exportar copia cifrada». Al cerrar la hoja de compartir, AllThis " +
        "borra su archivo temporal."
}

/**
 * Los documentos y fotos guardados con versiones anteriores a la 0.19 no llevaban la protección completa de iOS. Se les pone al abrir la
 * app, sin moverlos ni reescribirlos. Lo que trabaja con la pantalla bloqueada (descargas, voz, vídeo, buzones de los atajos) no se toca.
 */
object OldFiles {
    private val apart = setOf("Descargas", "descargas", "finder", "ia", "ia-local", "Grabaciones", "video", "BuzonCoche", "BuzonGastos", "Copias")
    private val whole = setOf(Vault.DIR, Docs.DIR, "editor")
    internal const val NOTE = "documentos-antiguos"
    private val kinds = setOf("pdf", "jpg", "jpeg", "png", "heic", "heif", "webp", "gif", "tif", "tiff", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods")
    /** Ya se han repasado todos en esta sesión: los nuevos nacen protegidos. */
    private var done = false
    private var busy = false

    /** [rel]: ruta desde Documentos de la app. */
    internal fun wanted(rel: String): Boolean {
        val first = rel.substringBefore('/', ""); if (first in apart) return false
        // Enteras: en Documentos cabe cualquier tipo de archivo, y en la del editor de fotos hay RAW de muchas marcas.
        return first in whole || rel.substringAfterLast('/').substringAfterLast('.', "").lowercase() in kinds
    }

    /** Al abrir y cada vez que se vuelve a la app, hasta que se haya podido con todos. Se llama desde el hilo principal. */
    suspend fun keepTrying() {
        if (done || busy || !BackupDisk.protectedDataAvailable()) return
        busy = true
        // Se apunta dentro: si la pantalla se va a mitad, lo hecho cuenta igual.
        try { withContext(Dispatchers.Default) { done = runCatching { protect() }.getOrNull() == 0 } } finally { busy = false }
    }

    internal fun reset() { done = false; busy = false }

    /** Cuántos se han quedado sin protección; null si el iPhone se ha bloqueado y no se ha terminado. */
    internal fun protect(): Int? {
        val base = AppDisk.documents().trimEnd('/') + "/"; var failed = 0
        for (f in AppDisk.list(base.trimEnd('/'))) {
            if (!wanted(f.path.removePrefix(base))) continue
            if (!BackupDisk.protectedDataAvailable()) return null
            if (!AppDisk.protect(f.path)) failed++
        }
        if (failed > 0) TechLog.event("datos", "proteccion-no-aplicada", "antiguos n=$failed")
        // En Diagnóstico solo si algo ha ido mal (o ya se ha arreglado): lo demás habla del archivo de datos.
        if (failed > 0 || NOTE in FileProtection.state.value) FileProtection.note(NOTE, failed == 0)
        return failed
    }
}
