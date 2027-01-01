package com.allthis.ios.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.concurrent.Volatile
import kotlin.coroutines.CoroutineContext

/**
 * Un proyecto de foto o de diseño en un solo archivo `.alledit`, para seguir con él en otro iPhone. Es un ZIP sin comprimir con `alledit.json`
 * (qué lleva y la huella de cada archivo), `proyecto.json` y las fotos, recortes y letras que usa ahora. Sin los pasos anteriores, que pueden
 * llevar fotos ya quitadas, y sin cifrar. Las huellas detectan un archivo estropeado, no uno hecho a propósito: por eso, al abrir, todo lo que
 * viene de fuera se vuelve a mirar y se crea siempre un proyecto nuevo.
 */
internal object ProjectFile {
    const val EXT = "alledit"
    const val FORMAT = 1
    private const val INDEX = "alledit.json"
    private const val PROJECT = "proyecto.json"
    /** Topes al guardar y al abrir: lo que se guarda siempre se puede abrir. El de objetos evita un archivo que luego no se pueda ni dibujar en la lista. */
    private const val MOST_FILES = 2_000
    internal const val MOST_ITEMS = 2_000
    internal const val MOST_ON_PAGE = 500
    private const val MOST_INDEX = 2L * 1024 * 1024
    private const val MOST_PROJECT = 16L * 1024 * 1024
    private const val SPARE = 50L * 1024 * 1024
    const val STOPPED = "Cancelado. No se ha cambiado nada."
    private const val BROKEN = "El archivo está dañado o incompleto. No se ha cambiado nada."
    private const val NEWER = "Este archivo se hizo con una versión más nueva de AllThis. Actualízala para abrirlo."
    private const val BROKEN_HERE = "Uno de los archivos del proyecto está dañado y no se puede guardar así. El proyecto no ha cambiado."
    internal const val CROWDED = "El proyecto tiene demasiados objetos para un archivo: como mucho, $MOST_ON_PAGE en cada página y $MOST_ITEMS en total."
    private const val TOO_MUCH = "El proyecto tiene demasiadas fotos, trazos o textos para un solo archivo. No ha cambiado."
    private const val LOCKED = "El iPhone se ha bloqueado antes de terminar. Vuelve a intentarlo sin bloquearlo."
    private const val NO_RAW = "Este iPhone no puede revelar el RAW de ese proyecto."
    private const val HALF = "alledit-a-medias"
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Serializable data class Part(val name: String, val size: Long, val sha: String)
    @Serializable data class Index(val format: Int, val kind: String, val version: Int, val project: Part, val files: List<Part>)
    /** [lost]: letras que lleva el proyecto y que ya no estaban en este iPhone. */
    data class Made(val path: String, val bytes: Long, val lost: List<String>)
    data class Opened(val kind: StudioKind, val id: String, val name: String)
    /** Lo que pone cada proyecto: su texto, los archivos que necesita de su carpeta y las letras propias. */
    class Pack(val kind: StudioKind, val name: String, val dir: String, val text: String, val version: Int, val files: List<String>, val letters: List<DesignLetter>, /** La misma comprobación que se hará al abrirlo. */ val check: (() -> Boolean) -> Unit)

    /** Lo que se dice a la persona. */
    private class No(message: String) : Exception(message)
    /** No se ha podido escribir. Con el iPhone bloqueado lo dice [said]. */
    private fun stuck() = No("No se ha podido guardar: puede faltar espacio.")
    /** Lo que quedara a medias si iOS cerró la app mientras se abría uno. */
    fun clean() { val half = AppDisk.caches() + "/" + HALF; AppDisk.list(half).forEach { AppDisk.delete(it.path) }; AppDisk.delete("$half/$LETTERS"); AppDisk.delete(half) }
    /** Los archivos ya compartidos antes: pueden ocupar mucho y van sin cifrar. */
    private fun dropOld() = AppDisk.list(AppDisk.temp()).map { it.path }.filter { it.substringAfterLast('/').endsWith(".$EXT") && it.substringBeforeLast('/').substringAfterLast('/').startsWith(SharedTemp.folderPrefix + "proyecto-") }.forEach(PhotoExport::discard)

    fun isOne(name: String) = name.substringAfterLast('.', "").lowercase() == EXT
    fun fileName(name: String) = name.map { if (it.isLetterOrDigit() || it in " -_()") it else ' ' }.joinToString("").trim().replace(Regex(" +"), " ").take(40).trim().ifBlank { "Proyecto" } + "." + EXT

    /** Escribe [p] en la carpeta temporal. Fuera del hilo de la interfaz. [stop] se mira en cada trozo. */
    fun make(p: Pack, now: Long = Store.now(), space: DiskSpace? = AppDisk.space(), stop: () -> Boolean = { false }): Result<Made> {
        val out = AppDisk.temp() + "/" + SharedTemp.folderPrefix + "proyecto-$now/" + fileName(p.name)
        val r = runCatching {
            dropOld(); val lost = mutableListOf<String>(); val from = linkedMapOf<String, String>()
            p.files.distinct().forEach { from[it] = p.dir + "/" + it }
            // La de su carpeta es la suya; otra con ese nombre en otro sitio podría no serlo. Una que no se abre es como si no estuviera.
            p.letters.forEach { l -> l.faces.forEach { f -> val path = "${p.dir}/${f.file}".takeIf { DesignLetters.safeFile(f.file) && AppDisk.exists(it) } ?: DesignLetters.path(f.file)
                if (path != null && letter(path) != null) from[f.file] = path else lost += l.name } }
            val sizes = from.mapValues { (_, path) -> AppDisk.size(path) ?: throw No("Falta uno de los archivos del proyecto: no se puede guardar entero.") }
            val text = p.text.encodeToByteArray(); val total = sizes.values.sum() + text.size
            if (from.size > MOST_FILES || text.size > MOST_PROJECT) throw No(TOO_MUCH)
            if (total > IPhoneBackupStream.MAX_FILES_BYTES) throw No("El proyecto ocupa demasiado para un solo archivo (${SizeFormat.bytes(total)}).")
            room(total, space)
            try { p.check(stop) } catch (e: No) { throw if (e.message == BROKEN) No(BROKEN_HERE) else e }
            // Primero las huellas: la cabecera de cada archivo va antes que sus datos.
            val crcs = mutableMapOf<String, Int>()
            val parts = from.map { (name, path) -> val crc = Crc32(); val sha = Sha256Stream(); pour(path, sizes.getValue(name), stop) { crc.update(it); sha.update(it); true }; crcs[name] = crc.value(); Part(name, sizes.getValue(name), sha.hex()) }
            val index = json.encodeToString(Index.serializer(), Index(FORMAT, p.kind.name, p.version, Part(PROJECT, text.size.toLong(), Digests.sha256(text)), parts)).encodeToByteArray()
            if (!AppDisk.writeBytes(out, ByteArray(0))) throw stuck()
            val zip = ZipStreamWriter { AppDisk.append(out, it) }
            fun small(name: String, b: ByteArray) { if (!zip.entry(name, Crc32().apply { update(b) }.value(), b.size.toLong()) { put -> put(b) }) throw stuck() }
            small(INDEX, index); small(PROJECT, text)
            parts.forEach { f -> val sha = Sha256Stream()
                if (!zip.entry(f.name, crcs.getValue(f.name), f.size) { put -> pour(from.getValue(f.name), f.size, stop) { sha.update(it); put(it) } }) throw stuck()
                if (sha.hex() != f.sha) throw No("El proyecto ha cambiado mientras se guardaba. Vuelve a intentarlo.") }
            if (!zip.finish() || AppDisk.size(out) != zip.position) throw stuck()
            AppDisk.handOver(out)
            Made(out, zip.position, lost.distinct())
        }
        return r.fold({ r }, { PhotoExport.discard(out); Result.failure(said(it, "No se ha podido crear el archivo. El proyecto no ha cambiado.")) })
    }

    /** Un proyecto nuevo con lo que lleva el archivo [path], que no se toca. Si algo no cuadra no queda nada. Fuera del hilo de la interfaz. */
    fun open(path: String, now: Long = Store.now(), space: DiskSpace? = AppDisk.space(), stop: () -> Boolean = { false }): Result<Opened> {
        val half = AppDisk.caches() + "/" + HALF
        val r = runCatching {
            clean()
            val zip = ZipFileReader(AppDisk.size(path) ?: throw No("No se puede leer ese archivo.")) { at, n -> AppDisk.read(path, at, n) }
            val all = runCatching { zip.entries() }.getOrElse { throw No("Ese archivo no es un proyecto de AllEdit, o está incompleto.") }
            val entries = all.associateBy { it.name }; if (INDEX !in entries) throw No("Ese archivo no es un proyecto de AllEdit.")
            // Lo escribimos sin comprimir: así el tamaño que dice es el que ocupa.
            if (all.size != entries.size || all.size > MOST_FILES + 2 || all.any { it.method != 0 || it.size != it.compressed }) throw No(BROKEN)
            val head = zip.readSmall(entries.getValue(INDEX), MOST_INDEX).decodeToString()
            // Solo el número: uno más nuevo puede no leerse entero.
            if ((Regex("\"format\"\\s*:\\s*(\\d{1,9})").find(head)?.groupValues?.get(1)?.toInt() ?: throw No(BROKEN)) > FORMAT) throw No(NEWER)
            val index = runCatching { json.decodeFromString(Index.serializer(), head) }.getOrElse { throw No(BROKEN) }
            val kind = StudioKind.entries.firstOrNull { it.name == index.kind && it != StudioKind.VIDEO } ?: throw No(NEWER)
            if (index.version > (if (kind == StudioKind.PHOTO) PhotoProjects.VERSION else DesignProjects.VERSION)) throw No(NEWER)
            val named = index.files.associateBy { it.name }
            if (named.size != index.files.size || entries.keys != named.keys + INDEX + PROJECT || index.project.size > MOST_PROJECT) throw No(BROKEN)
            if ((index.files + index.project).any { entries[it.name]?.size != it.size }) throw No(BROKEN)
            // Cada nombre, uno de los que usa AllEdit: ninguno puede salirse de su carpeta.
            val good: (String) -> Boolean = if (kind == StudioKind.PHOTO) PhotoProjects::ours else DesignProjects::ours
            if (index.files.any { !good(it.name) || DesignLetters.safeFile(it.name) && it.size > DesignLetters.MAX_BYTES }) throw No(BROKEN)
            val total = index.files.sumOf { it.size }; if (total > zip.size) throw No(BROKEN)
            room(total, space)
            val text = zip.readSmall(entries.getValue(PROJECT), MOST_PROJECT); if (Digests.sha256(text) != index.project.sha) throw No(BROKEN)
            index.files.forEach { f -> val to = "$half/${f.name}"; val sha = Sha256Stream()
                if (!AppDisk.writeBytes(to, ByteArray(0))) throw stuck()
                if (!zip.copy(entries.getValue(f.name), { b -> if (stop()) throw No(STOPPED); sha.update(b); AppDisk.append(to, b) })) throw stuck()
                if (sha.hex() != f.sha) throw No(BROKEN) }
            val letters = letters(half, index.files.map { it.name }.filter(DesignLetters::safeFile))
            if (stop()) throw No(STOPPED)
            if (kind == StudioKind.PHOTO) PhotoProjects.unpack(text.decodeToString(), half, letters, now, stop).let { Opened(kind, it.id, it.name) }
            else DesignProjects.unpack(text.decodeToString(), half, letters, now, stop).let { Opened(kind, it.id, it.name) }
        }
        clean(); return r.fold({ r }, { Result.failure(said(it, BROKEN)) })
    }

    private const val LETTERS = "letras"
    private fun letter(path: String): Pair<ByteArray, LetterFile>? = AppDisk.size(path)?.takeIf { it in 1..DesignLetters.MAX_BYTES }?.let { AppDisk.read(path, 0, it.toInt()) }?.let { b -> LetterFile.read(b, "x")?.let { b to it } }
    /**
     * Las letras de fuera cambian de nombre al de su contenido: [DesignLetters] las busca por el nombre en todas las carpetas, y una con el
     * de otra que ya hay aquí se pondría en los proyectos que la usan. Van aparte, donde ningún nombre de fuera puede ocupar el sitio de otra.
     * El grosor y la cursiva, los que dice la propia letra.
     */
    private fun letters(half: String, names: List<String>): Map<String, DesignFace> = names.associateWith { n ->
        val (b, f) = letter("$half/$n") ?: throw No(BROKEN); val to = "letra-" + Digests.sha256(b).take(32) + "." + f.ext
        if (!AppDisk.exists("$half/$LETTERS/$to") && !AppDisk.move("$half/$n", "$half/$LETTERS/$to")) throw stuck()
        DesignFace(to, f.weight, f.italic, f.axis)
    }
    /** [l] con las de [to]. Una que no venía se queda con un nombre que no existe en ningún sitio: nunca con el de otra de aquí. */
    private fun renamed(l: DesignLetter, to: Map<String, DesignFace>) = l.copy(name = Designs.cut(l.name, 40), faces = l.faces.map { f -> to[f.file] ?: f.copy(file = "letra-falta-" + Digests.sha256((l.name + f.file).encodeToByteArray()).take(24) + ".ttf", weight = f.weight.coerceIn(1, 1000)) })
    internal fun DesignPage.lettered(to: Map<String, DesignFace>) = copy(items = items.map { i -> i.own?.let { i.copy(own = renamed(it, to)) } ?: i })

    /** Lo que vale para cualquier página de fuera: cuántos objetos, con qué números y con qué letras. */
    internal fun vet(pages: List<DesignPage>) {
        if (pages.sumOf { it.items.size } > MOST_ITEMS || pages.any { it.items.size > MOST_ON_PAGE }) throw No(CROWDED)
        // Con números enormes, el siguiente daría la vuelta, y los más altos los usa el dibujo para sus hojas.
        sure(pages.all { p -> p.pid in 0..MOST_ID && p.items.all { it.id in 1..MOST_ID && (it.own?.faces?.size ?: 0) <= 40 } })
    }
    private const val MOST_ID = 1_000_000

    /** Pasa los archivos de [half] y sus letras a [dir] y escribe el proyecto con [write]; [check] lo vuelve a leer como al abrirlo. Si algo falla, [undo]. */
    internal fun settle(half: String, dir: String, files: Collection<String>, letters: Collection<DesignFace>, write: () -> Boolean, check: () -> String?, undo: () -> Unit) {
        val all = files.associateBy { "$half/$it" } + letters.associate { "$half/$LETTERS/${it.file}" to it.file }
        val why = try { if (all.all { (from, to) -> AppDisk.move(from, "$dir/$to") } && write()) check()?.let(::No) else stuck() } catch (e: Exception) { No(BROKEN) }
        if (why != null) { undo(); throw why }
    }
    /** Cada imagen de [l] (ruta, ancho, alto y lo más que puede medir) mide lo que dice el proyecto. Una vez cada una, aunque se use en muchos sitios. */
    internal fun fit(l: List<Pic>, stop: () -> Boolean) = l.distinct().forEach { p -> halt(stop); sure(PhotoEngine.size(p.path) == p.w to p.h && p.w.toLong() * p.h <= p.most) }
    internal data class Pic(val path: String, val w: Int, val h: Int, val most: Long)
    /** Lo que mide aquí la foto principal. Un RAW lo revela cada iOS: puede no saber, o cambiar unos píxeles, y su huella ya dice que es el mismo. */
    internal fun main(path: String, w: Int, h: Int, most: Long): Pair<Int, Int> { val raw = PhotoFormats.isRaw(path); val real = PhotoEngine.size(path) ?: throw No(if (raw) NO_RAW else BROKEN)
        fun near(a: Int, b: Int) = a == b || raw && kotlin.math.abs(a - b) <= b / 50
        sure(near(real.first, w) && near(real.second, h) && real.first.toLong() * real.second <= most); return real }
    internal fun sure(ok: Boolean) { if (!ok) throw No(BROKEN) }
    internal fun halt(stop: () -> Boolean) { if (stop()) throw No(STOPPED) }

    private fun room(need: Long, space: DiskSpace?) { val left = space?.let { it.important ?: it.free } ?: return
        if (left < need + SPARE) throw No("No hay espacio suficiente: hacen falta ${SizeFormat.bytes(need + SPARE)} y quedan ${SizeFormat.bytes(left)}.") }
    /** Lee [size] bytes de [path] a trozos. Falso si [to] no ha podido con uno. */
    private fun pour(path: String, size: Long, stop: () -> Boolean, to: (ByteArray) -> Boolean): Boolean { var at = 0L
        while (at < size) { if (stop()) throw No(STOPPED); val b = AppDisk.read(path, at, minOf(ZipFileReader.CHUNK.toLong(), size - at).toInt()); if (b == null || b.isEmpty()) throw No("No se puede leer uno de los archivos del proyecto ahora."); if (!to(b)) return false; at += b.size }
        return true }
    /** Con el iPhone bloqueado los archivos no se pueden leer ni escribir: no están dañados ni falta sitio. */
    private fun said(e: Throwable, or: String) = IllegalStateException(if (e !is No || e.message != STOPPED) { if (!runCatching { BackupDisk.protectedDataAvailable() }.getOrDefault(true)) LOCKED else if (e is No) e.message else or } else STOPPED)
}

/** Hacer y abrir archivos `.alledit`. Como [PhotoShelf], vive fuera de la pantalla: el bloqueo de la app no lo corta. */
internal object ProjectFiles {
    enum class Work(val says: String) { MAKE("Preparando el archivo con capas…"), OPEN("Abriendo el proyecto…") }
    /** [ready]: un archivo que espera a que la pantalla lo comparta. [opened]: un proyecto recién llegado, para entrar en él. */
    data class State(val work: Work? = null, val stopping: Boolean = false, val ready: String? = null, val opened: ProjectFile.Opened? = null, val message: String? = null)
    private val jobs = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    @Volatile private var stopped = false

    fun say(text: String?) = _state.update { it.copy(message = text) }
    fun shared() = _state.update { it.copy(ready = null) }
    fun seen() = _state.update { it.copy(opened = null) }
    fun stop() { if (_state.value.work != null) { stopped = true; _state.update { it.copy(stopping = true) } } }
    private fun start(w: Work): Boolean { if (_state.value.work != null) return false; stopped = false; _state.value = State(w); return true }

    /** Con lo que quedara sin guardar. Va en la cola de los dibujos: nadie quita un archivo a medias. */
    fun make(kind: StudioKind, id: String, ui: CoroutineContext) {
        if (_state.value.work != null) return
        val (pack, why) = when (kind) {
            StudioKind.PHOTO -> PhotoProjects.open(id).let { (e, no) -> e.project?.takeIf { e.problem == null && no == null }?.let(PhotoProjects::pack) to (no ?: e.problem) }
            StudioKind.DESIGN -> DesignProjects.open(id).let { (e, no) -> e.project?.takeIf { e.problem == null && no == null }?.let(DesignProjects::pack) to (no ?: e.problem) }
            StudioKind.VIDEO -> null to "Los vídeos todavía no se pueden guardar así."
        }
        if (pack == null) return say(why)
        if (!start(Work.MAKE)) return
        jobs.launch(ui) {
            val r = PhotoRenders.one { ProjectFile.make(pack) { stopped } }
            _state.value = r.fold({ m -> State(ready = m.path, message = if (m.lost.isEmpty()) null else "No va la letra ${m.lost.joinToString(", ") { "«$it»" }}: ya no está en este iPhone. Al abrirlo saldrá con otra.") }, { State(message = it.message) })
        }
    }

    /** Elegir un archivo en Archivos. iOS entrega una copia temporal, que se quita al acabar. */
    fun pick(ui: CoroutineContext) { if (_state.value.work != null) return; say(null)
        FileIo.pickAny { l -> val path = l.firstOrNull() ?: return@pickAny
            if (!start(Work.OPEN)) { l.forEach(AppDisk::delete); return@pickAny }
            jobs.launch(ui) { val r = bring(path, l.size > 1); l.forEach(AppDisk::delete); _state.value = r.fold({ State(opened = it) }, { State(message = it.message) }) } } }

    private suspend fun bring(path: String, several: Boolean) = if (several) Result.failure(IllegalStateException("Elige un solo archivo cada vez.")) else if (!ProjectFile.isOne(path)) Result.failure(IllegalStateException("Ese archivo no es un proyecto de AllEdit: tienen que acabar en .${ProjectFile.EXT}.")) else load(path) { stopped }
    /** Un archivo recibido de otra app. [path] no se toca. */
    suspend fun load(path: String, stop: () -> Boolean = { false }): Result<ProjectFile.Opened> { val r = PhotoRenders.one { ProjectFile.open(path, stop = stop) }
        r.getOrNull()?.let { if (it.kind == StudioKind.PHOTO) PhotoShelf.changed() else DesignShelf.changed() }; return r }
}
