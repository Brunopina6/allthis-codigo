package com.allthis.ios.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Proyecto de vídeo: copias exactas de los vídeos elegidos, que nunca se modifican, y el historial del montaje. */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class VideoProject(
    val id: String, val name: String, val createdAt: Long, val updatedAt: Long,
    val sources: List<VideoSource> = emptyList(), val history: VideoHistory = VideoHistory(), val version: Int = 1,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val audios: List<VideoAudio> = emptyList(),
) {
    val edit: VideoEdit get() = history.current
    fun source(file: String) = sources.firstOrNull { it.file == file }
    fun audio(file: String) = audios.firstOrNull { it.file == file }
    /** La versión más baja que entiende todo lo que hay, también al deshacer: una anterior perdería la música al guardar, o la pondría toda desde el principio o una sola vez, o no la bajaría al hablar, o quitaría lo que va encima. */
    val needs: Int get() = if (history.states.any { e -> e.tops.any { it.mask != null } }) 18 else if (history.states.any { e -> e.sounds.any { it.beats.isNotEmpty() } }) 17 else if (history.states.any { e -> e.layers?.page?.items.orEmpty().any { it.fresh } }) 16 else if (history.states.any { e -> e.sounds.any { it.tone != null } || (e.clips + e.tops.map { it.clip }).any { it.tone != null } }) 15 else if (history.states.any { e -> e.sounds.any { it.levels.isNotEmpty() } || (e.clips + e.tops.map { it.clip }).any { it.levels.isNotEmpty() } }) 14 else if (history.states.any { e -> e.tops.any { it.hole != null } }) 13 else if (history.states.any { e -> e.layers?.spans.orEmpty().any { it.motion?.keys?.isNotEmpty() == true } }) 12 else if (history.states.any { e -> e.layers?.spans.orEmpty().any { it.motion != null } }) 11 else if (history.states.any { e -> e.clips.any { it.fx != null } }) 10 else if (history.states.any { e -> e.clips.any { it.pass != null } }) 9 else if (history.states.any { it.captions != null }) 8 else if (history.states.any { it.tops.isNotEmpty() }) 7 else if (history.states.any { it.layers != null }) 6 else if (history.states.any { it.duck != null }) 5 else if (history.states.any { e -> e.sounds.any { it.loops } }) 4 else if (history.states.any { e -> e.sounds.size > 1 || e.sounds.any { it.start > 0 || it.slope != null } }) 3 else if (history.states.any { it.sounds.isNotEmpty() }) 2 else 1
}

/** [cut]: al leerlo se ha quitado algún trozo que no se entendía, o no queda ningún paso con vídeos. */
data class VideoEntry(val id: String, val project: VideoProject?, val problem: String?, val cut: Boolean = false, /** Las copias que no están y hacen falta. Con ellas y [project], se puede arreglar. */ val lost: List<String> = emptyList())

/**
 * Proyectos en Documentos/video/<id>/: `video-<n>.<ext>` y `audio-<n>.<ext>` (los bytes elegidos) y `proyecto.json` (guardado atómico). Uno que no se puede
 * leer se enseña como dañado: ni se toma por vacío ni se sobrescribe.
 */
object VideoProjects {
    const val DIR = "video"
    const val FILE = "proyecto.json"
    /** Vídeos distintos en un proyecto. */
    const val SOURCES = 50
    /** Lo más nuevo que se entiende. */
    private const val VERSION = 18
    /** Un proyecto del que se ha quitado algo al leerlo se conserva también como estaba, con este principio y su fecha. */
    private const val BEFORE = "antes-"
    /** Lo primero que se lee: el resto de un proyecto más nuevo puede no entenderse. */
    @Serializable private data class Head(val version: Int = 1)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun root() = AppDisk.documents() + "/" + DIR
    fun dir(id: String) = root() + "/" + id
    private fun safeId(id: String) = id.startsWith("v") && id.all { it.isLetterOrDigit() || it == '-' }
    internal fun safeFile(f: String) = f.startsWith("video-") && VideoFormats.ofFile(f) != null && f.substringBeforeLast('.').all { it.isLetterOrDigit() || it == '-' }
    internal fun safeSound(f: String) = f.startsWith("audio-") && AudioFormats.ofFile(f) != null && f.substringBeforeLast('.').all { it.isLetterOrDigit() || it == '-' }
    private fun nameOf(path: String) = path.replace('\\', '/').substringAfterLast('/')
    private fun <T> no(t: String): Result<T> = Result.failure(IllegalStateException(t))

    /** Con los vídeos de [paths], en ese orden. Si alguno no vale, se dice y se hace con los demás. [make]: el montaje que se hace con ellos; si no, uno detrás de otro. [most]: para cuántos tiene sitio. */
    fun create(paths: List<String>, name: String, now: Long = Store.now(), most: Int? = null, make: ((List<VideoSource>) -> VideoEdit)? = null): Pair<Result<VideoProject>, String?> {
        val p = VideoProject("v$now-" + (1000..9999).random(), Designs.cut(name.trim(), 60).ifBlank { "Vídeo" }, now, now)
        val (fresh, note) = take(p.id, room(p), paths, now, most)
        if (fresh.isEmpty()) return no<VideoProject>(note ?: "No se ha elegido ningún vídeo.") to note
        // El primer paso ya los lleva: deshacer no puede dejar el proyecto recién creado sin nada.
        val q = place(p, fresh, -1, now).let { it.copy(history = VideoHistory(listOf(make?.invoke(fresh) ?: it.edit))) }
        // Es nuevo: no puede tener nada sin guardar, y esto no va en el hilo de la interfaz.
        return write(q).fold({ Result.success(q) to note }, { x -> delete(q.id); Result.failure<VideoProject>(x) to note })
    }

    /** Cuántos vídeos más caben. */
    fun room(p: VideoProject): Int = minOf(SOURCES - p.sources.size, VideoEdit.LIMIT - p.edit.clips.size).coerceAtLeast(0)

    /** Lleva [paths] a la carpeta de [id], sin tocar el proyecto: los que han llegado y, si falta alguno, por qué. */
    fun take(id: String, room: Int, paths: List<String>, now: Long = Store.now(), most: Int? = null): Pair<List<VideoSource>, String?> {
        var over = 0; val fresh = mutableListOf<VideoSource>(); var why: String? = null; var bad = 0
        fun fail(t: String?) { bad++; if (why == null) why = t }
        if (!safeId(id)) return emptyList<VideoSource>() to "Proyecto no válido"
        for (path in paths) {
            // Los que sobran se cuentan al final: si uno de los primeros no vale, entra el siguiente.
            if (most != null && fresh.size >= most) { over++; continue }
            if (fresh.size >= room) { fail("En un proyecto caben $SOURCES vídeos distintos y ${VideoEdit.LIMIT} trozos."); continue }
            val (s, no) = try { VideoEngine.info(path) } catch (_: Exception) { null to "No se puede leer ese vídeo." }
            if (s == null) { fail(no); continue }
            if (s.duration < VideoClip.LEAST) { fail("Es demasiado corto."); continue }
            val file = "video-$now-${fresh.size + 1}-${(1000..9999).random()}.${VideoFormats.ofFile(path) ?: "mov"}"
            if (!AppDisk.move(path, dir(id) + "/" + file)) { fail("No hay sitio para copiarlo."); continue }
            fresh += s.copy(file = file)
        }
        val extra = if (over == 0) null else "La plantilla tiene sitio para $most: ${if (over == 1) "uno no se ha traído" else "$over no se han traído"}."
        val note = if (bad == 0) null else if (paths.size == 1) why else if (bad == paths.size) "No se ha podido traer ninguno. $why" else (if (bad == 1) "Uno no se ha podido traer. " else "$bad no se han podido traer. ") + why
        return fresh to listOfNotNull(note, extra).joinToString(" ").ifEmpty { null }
    }

    /** Los que caben de [fresh]. */
    fun fit(p: VideoProject, fresh: List<VideoSource>) = fresh.take(VideoEdit.LIMIT - p.edit.clips.size)

    /** Pone [fresh], ya en su carpeta, detrás del trozo [after]. */
    fun place(p: VideoProject, fresh: List<VideoSource>, after: Int, now: Long = Store.now()): VideoProject {
        var e = p.edit; var at = after; fresh.forEach { e = e.add(it, at); at++ }
        return p.copy(sources = p.sources + fresh, history = p.history.push(e), updatedAt = now)
    }

    /** Pone [s], ya en su carpeta, encima desde [at]. Null si no cabe ahí. */
    fun lay(p: VideoProject, s: VideoSource, at: Long, now: Long = Store.now()): VideoProject? = p.edit.addTop(s, at)?.let { p.copy(sources = if (p.source(s.file) == null) p.sources + s else p.sources, history = p.history.push(it), updatedAt = now) }

    /** El trozo [clip], como era al pedirlo, pasa a ser de [s], ya en su carpeta. Null si ya no está: su número puede ser ahora de otro. */
    fun swap(p: VideoProject, s: VideoSource, clip: VideoClip, now: Long = Store.now()): VideoProject? = p.edit.takeIf { e -> e.clips.any { it.id == clip.id && it.file == clip.file && it.from < clip.to && it.to > clip.from } }?.swapped(clip.id, s, p.source(clip.file))?.let { p.copy(sources = p.sources + s, history = p.history.push(it), updatedAt = now) }

    /** Lleva el audio [path] a la carpeta de [id], sin tocar el proyecto. */
    fun takeSound(id: String, path: String, now: Long = Store.now()): Pair<VideoAudio?, String?> {
        if (!safeId(id)) return null to "Proyecto no válido"
        val ext = AudioFormats.ofFile(path) ?: return null to AudioFormats.NOT_AUDIO
        // Borrado mientras tanto: traerlo volvería a crear su carpeta.
        if (!here(id)) return null to "Este proyecto ya no está."
        val (long, no) = try { VideoEngine.sound(path) } catch (_: Exception) { null to "No se puede leer ese audio." }
        if (long == null) return null to no
        if (long < VideoClip.LEAST) return null to "Es demasiado corto."
        val file = "audio-$now-${(1000..9999).random()}.$ext"
        return if (AppDisk.move(path, dir(id) + "/" + file)) VideoAudio(file, long, Designs.cut(nameOf(path).substringBeforeLast('.').trim(), 60)) to null else null to "No hay sitio para copiarlo."
    }
    /** Lo que se deja libre siempre. */
    private const val SPARE = 20L * 1024 * 1024
    /** Saca el sonido del vídeo [path] a un audio temporal llamado [name], sin tocar el vídeo. Con [cut], solo eso; si no, entero. Tarda. El archivo y lo que se ha sacado, o por qué no. */
    fun lift(path: String, cut: VideoLift?, name: String, now: Long = Store.now(), go: () -> Boolean = { true }): Triple<String?, VideoLift?, String?> {
        val l = cut ?: VideoEngine.info(path).let { (s, no) -> if (s == null) return Triple(null, null, no) else if (!s.sound) return Triple(null, null, "Ese vídeo no tiene sonido.") else VideoLift(s.file, 0, s.duration) }
        AppDisk.space()?.let { s -> if ((s.important ?: s.free) < l.bytes + SPARE) return Triple(null, null, "No queda espacio en el iPhone para el sonido.") }
        val out = AppDisk.temp() + "/" + SharedTemp.folderPrefix + "sonido-$now-${(1000..9999).random()}/$name.m4a"
        val (lead, no) = try { VideoEngine.lift(path, l.from, l.to, l.long, out, go) } catch (_: Exception) { null to "No se ha podido sacar el sonido de ese vídeo." }
        if (lead == null || !go()) { PhotoExport.discard(out); return Triple(null, null, no.takeIf { go() }) }
        return Triple(out, l.copy(lead = lead), null)
    }
    /** Dónde se habla en el audio [file] de [id]; null si no se puede leer. Tarda: fuera del hilo de la interfaz. */
    fun talk(id: String, file: String): List<VideoTalk>? = if (!safeId(id) || !safeSound(file)) null else try { VideoEngine.levels(dir(id) + "/" + file, Ducking.STEP)?.let(Ducking::talk) } catch (_: Exception) { null }
    /** [p] sabiendo dónde se habla en todas sus voces, si hace falta para bajar lo demás. Tarda. */
    fun listened(p: VideoProject): VideoProject { if (p.edit.duck == null) return p; val l = p.edit.sounds.filter { it.voice }.map { it.file }.toSet(); return p.copy(audios = p.audios.map { if (it.file in l && it.talk == null) it.copy(talk = talk(p.id, it.file)) else it }) }
    /** Pone [a], ya en su carpeta, donde dice [to]. Null si no caben más, o si el trozo del que se ha separado ha cambiado. */
    fun score(p: VideoProject, a: VideoAudio, to: VideoSpot = VideoSpot(), now: Long = Store.now()): VideoProject? {
        val old = p.edit.soundOf(to.swap); if (old == null && p.edit.sounds.size >= VideoSound.MOST) return null
        to.lift?.let { l -> return p.copy(audios = p.audios + a, history = p.history.push(p.edit.apart(l, a, p.sources) ?: return null), updatedAt = now) }
        val loud = p.edit.sounds.any { it.volume > 0f } || (p.edit.clips + p.edit.tops.map { it.clip }).any { it.volume > 0f && p.source(it.file)?.sound == true }
        return p.copy(audios = p.audios + a, history = p.history.push(if (old != null) { if (to.voice) p.edit.retake(old.id, a, to.lead) else p.edit.swapSound(old.id, a) } else p.edit.sound(a, if (loud && !to.voice) VideoSound.BEHIND else 1f, to.at, to.lead, to.voice)), updatedAt = now)
    }
    /** Saca [a] de la carpeta de [id] y lo deja en [path]. */
    fun giveBack(id: String, a: VideoAudio, path: String): Boolean = safeId(id) && safeSound(a.file) && AppDisk.move(dir(id) + "/" + a.file, path)
    fun discard(id: String, a: VideoAudio) { if (safeId(id) && safeSound(a.file)) AppDisk.delete(dir(id) + "/" + a.file) }

    /** [id] es de un proyecto de vídeo. */
    internal fun mine(id: String) = id.startsWith("v") && safeId(id)
    internal fun here(id: String) = safeId(id) && AppDisk.exists(dir(id) + "/" + FILE)
    /** Trae la foto [path] a la carpeta de [id] para ponerla encima, sin tocar el proyecto. */
    internal fun bringPhoto(id: String, path: String): Result<ZonePhoto> = if (!here(id)) no("Este proyecto ya no está.") else PhotoProjects.bringTo(dir(id), path, DesignProjects.MAX_ALPHA_PIXELS)
    /** Una copia propia del logo [l] de «Mi estilo». */
    internal fun addLogo(id: String, l: DesignImage): Result<ZonePhoto> = if (!here(id)) no("Este proyecto ya no está.") else PhotoProjects.logoTo(dir(id), l)
    /** Una copia propia del recorte [c]. */
    internal fun addCut(id: String, c: CutClip.Clip): Result<ZonePhoto> = if (!here(id)) no("Este proyecto ya no está.") else PhotoProjects.cutTo(dir(id), c, DesignProjects.MAX_ALPHA_PIXELS)
    /** Una que no se ha llegado a poner. */
    internal fun dropPhoto(id: String, f: ZonePhoto) { if (safeId(id) && f.safe) AppDisk.delete(dir(id) + "/" + f.file) }
    /** Con el editor ya cerrado, [f] se pone en el proyecto guardado. Null si ha ido bien, o por qué no; [full] si no cabe. */
    internal fun placePhoto(id: String, f: ZonePhoto, to: OverPlace, full: String): String? {
        if (id in VideoShelf.state.value.deleting) return "Este proyecto ya no está."
        val (e, unsaved) = open(id); val p = e.project ?: return e.problem; (e.problem ?: unsaved)?.let { return it }
        val plan = VideoPlan.of(p.edit, p.sources) ?: return "El vídeo se ha quedado sin trozos: no hay dónde ponerla."; val (next, _) = to.put(p.edit, plan, f) ?: return full
        return save(p.copy(history = p.history.push(next), updatedAt = Store.now())).exceptionOrNull()?.message.also { if (it == null) { PhotoExporter.edited(id); VideoShelf.changed() } }
    }

    /** Los que al final no se han usado. */
    fun discard(id: String, fresh: List<VideoSource>) { if (safeId(id)) fresh.forEach { if (safeFile(it.file)) AppDisk.delete(dir(id) + "/" + it.file) } }

    /** Quita de [p], ya guardado, los vídeos a los que no se puede volver ni deshaciendo ni rehaciendo, y sus copias. Primero se guarda sin ellos: si algo falla, sobra un archivo, nunca falta. Si se conserva cómo estaba antes de quitarle algo, no se borra nada: sus vídeos pueden hacer falta. */
    fun tidy(p: VideoProject): VideoProject {
        if (AppDisk.list(dir(p.id)).any { nameOf(it.path).startsWith(BEFORE) }) return p
        val used = p.history.files; val q = p.copy(sources = p.sources.filter { it.file in used }, audios = p.audios.filter { it.file in used })
        if (q.sources.isEmpty() || (q != p && save(q).isFailure)) return p
        AppDisk.list(dir(p.id)).forEach { f -> val n = nameOf(f.path); if ((safeFile(n) || safeSound(n) || DesignLetters.safeFile(n) || n.startsWith(ZonePhoto.PREFIX) || PhotoCuts.spare(n) || PhotoMends.safe(n)) && n !in used && !PhotoMends.held(n)) AppDisk.delete(f.path) }
        return q
    }

    /** En el hilo de la interfaz. Lo guardado es siempre lo más nuevo: lo que quedara sin guardar deja de contar. */
    fun save(p: VideoProject): Result<Unit> = write(p).onSuccess { dropUnsaved(p.id) }

    /** [mending]: se está arreglando uno al que quizá le faltan todos los vídeos; entonces basta con que siga estando. */
    private fun write(p: VideoProject, mending: Boolean = false): Result<Unit> {
        if (!safeId(p.id)) return Result.failure(IllegalArgumentException("Proyecto no válido"))
        // Sin ningún vídeo en su carpeta el proyecto ya no existe: guardar volvería a crearla.
        if (if (mending) !AppDisk.exists(dir(p.id) + "/" + FILE) else p.sources.none { AppDisk.exists(dir(p.id) + "/" + it.file) }) return Result.failure(IllegalStateException("Faltan los vídeos del proyecto: no se puede guardar."))
        // Las letras propias van con el proyecto: una copia de seguridad o «Mi estilo» vacío no lo dejan sin ellas.
        return if (DesignLetters.settle(dir(p.id), listOfNotNull(p.edit.layers?.page), p.history.pages) && AppDisk.writeText(dir(p.id) + "/" + FILE, json.encodeToString(VideoProject.serializer(), p.copy(history = p.history.light()).let { it.copy(version = it.needs) }))) Result.success(Unit)
        else Result.failure(IllegalStateException("No se pudo guardar (¿falta espacio?). Los cambios siguen aquí; vuelve a intentarlo."))
    }

    fun load(id: String): VideoEntry {
        if (!safeId(id)) return VideoEntry(id, null, "Nombre de proyecto no válido")
        val text = AppDisk.readText(dir(id) + "/" + FILE) ?: return VideoEntry(id, null, "No se puede leer el proyecto ahora")
        if ((runCatching { json.decodeFromString(Head.serializer(), text) }.getOrNull()?.version ?: 1) > VERSION) return VideoEntry(id, null, "Se hizo con una versión más nueva de AllThis; no se ha tocado")
        val p = runCatching { json.decodeFromString(VideoProject.serializer(), text) }.getOrNull()
        val damaged = VideoEntry(id, null, "El archivo del proyecto está dañado; no se ha tocado")
        if (p == null || p.sources.isEmpty() || p.sources.any { !safeFile(it.file) || it.width < 1 || it.height < 1 || it.duration < 1 } || p.audios.any { !safeSound(it.file) || it.duration < 1 }) return damaged
        if (p.id != id) return VideoEntry(id, null, "El proyecto no coincide con su carpeta")
        val q = p.copy(history = p.history.sane(p.sources, p.audios)); val cut = p.history.states.indices.any { val a = p.history.states[it]; val b = q.history.states[it]; a.clips.size != b.clips.size || a.sounds.size != b.sounds.size || a.tops.size != b.tops.size || a.layers?.page?.items.orEmpty().size != b.layers?.page?.items.orEmpty().size } || q.history.states.all { it.clips.isEmpty() }
        DesignLetters.saw(dir(id), DesignLetters.used(q.history.pages))
        // Solo cuentan los que se usan ahora o a los que se puede volver.
        fun gone(f: String) = f in q.history.files && !AppDisk.exists(dir(id) + "/" + f)
        val away = (p.sources.map { it.file } + p.audios.map { it.file }).filter(::gone); val mute = away.count(::safeSound); val lost = away.size - mute
        return VideoEntry(id, q, if (lost + mute == 0) null else if (lost == 0) "Falta la copia de la música" else if (mute > 0) "Faltan copias de vídeos y de la música" else if (lost == 1) "Falta la copia de un vídeo" else "Faltan las copias de $lost vídeos", cut, away)
    }

    /** Pone [path] en el lugar de la copia [file], que falta, en todos los pasos del historial. Null si ha ido bien, o qué decir. Fuera del hilo de la interfaz. */
    fun mend(id: String, file: String, path: String, now: Long = Store.now()): String? {
        // Mientras se elegía ha podido volver: entonces no hay nada que cambiar.
        val e = load(id); if (e.problem == null) return null; val p = e.project ?: return e.problem; if (file !in e.lost) return null
        val (q, short, fresh) = if (safeSound(file)) { val (a, no) = takeSound(id, path, now); if (a == null) return no; Triple(p.copy(audios = p.audios.map { if (it.file == file) a else it }, history = p.history.each { it.instead(file, a) }), a.duration < (p.audio(file)?.duration ?: 0), a.file) }
        else { val (l, no) = take(id, 1, listOf(path), now); val s = l.firstOrNull() ?: return no; Triple(p.copy(sources = p.sources.map { if (it.file == file) s else it }, history = p.history.each { it.instead(file, s) }), s.duration < (p.source(file)?.duration ?: 0), s.file) }
        // El elegido puede no ser el bueno, y los recortes que no quepan en él se pierden: antes se guarda cómo estaba.
        if (!keep(e)) { AppDisk.delete(dir(id) + "/" + fresh); return "No hay sitio para guardar antes una copia de cómo estaba. No se ha cambiado nada." }
        write(q.copy(updatedAt = now), mending = true).exceptionOrNull()?.let { AppDisk.delete(dir(id) + "/" + fresh); return it.message }
        return if (short) "El archivo nuevo es más corto que el que faltaba: comprueba el montaje." else null
    }
    /** Un proyecto no puede quedarse sin ningún vídeo suyo. */
    fun canDrop(e: VideoEntry, file: String): Boolean = safeSound(file) || e.project?.let { p -> p.history.states.any { h -> h.clips.any { it.file != file && it.file !in e.lost } } } == true
    /** Quita de todos los pasos lo que usa la copia [file], que falta. Antes se guarda cómo estaba. Null si ha ido bien, o por qué no. */
    fun drop(id: String, file: String, now: Long = Store.now()): String? {
        val e = load(id); val p = e.project ?: return e.problem; if (file !in e.lost) return null
        if (!canDrop(e, file)) return "Es el único vídeo del proyecto: elige otro en su lugar."
        if (!keep(e)) return "No hay sitio para guardar antes una copia de cómo estaba. No se ha cambiado nada."
        return write(p.copy(sources = p.sources.filter { it.file != file }, audios = p.audios.filter { it.file != file }, updatedAt = now, history = p.history.each { it.without(file) }), mending = true).exceptionOrNull()?.message
    }

    /** Antes de poder guardar encima, lo que hay en el disco se copia tal cual. */
    private fun keep(e: VideoEntry): Boolean {
        val to = dir(e.id) + "/" + BEFORE + (e.project ?: return false).updatedAt + ".json"
        return AppDisk.exists(to) || AppDisk.readText(dir(e.id) + "/" + FILE)?.let { AppDisk.writeText(to, it) } == true
    }

    /** Lo que no se pudo guardar y cuya pantalla se cerró sin preguntar. Solo en memoria. */
    private val unsaved = mutableMapOf<String, VideoProject>()
    fun keepUnsaved(p: VideoProject) { unsaved[p.id] = p }
    fun dropUnsaved(id: String) { unsaved.remove(id) }
    internal fun waiting(): Collection<VideoProject> = unsaved.values
    /** Abre [id] con lo que quedara sin guardar. El segundo valor dice por qué sigue sin poderse guardar. */
    fun open(id: String): Pair<VideoEntry, String?> {
        val p = unsaved[id] ?: return load(id).let { if (it.cut && it.problem == null && !keep(it)) VideoEntry(id, null, "Hay trozos que no se pueden leer, y no hay sitio para guardar antes una copia de cómo estaba") else it } to null
        val err = save(p).exceptionOrNull()?.message
        return VideoEntry(id, p, null) to err
    }

    /** Cambia el nombre, con lo que quedara sin guardar; sigue en su sitio de la lista. Null si ha ido bien, o el motivo. En el hilo de la interfaz. */
    fun rename(id: String, name: String): String? {
        val (e, err) = open(id); (err ?: e.problem)?.let { return it }
        return save((e.project ?: return "No se puede leer el proyecto ahora").copy(name = Designs.cut(name.trim(), 60).ifBlank { "Vídeo" })).exceptionOrNull()?.message
    }

    /** Otro proyecto como está [p] ahora: sin los pasos anteriores y solo con los vídeos y el audio que usa. Fuera del hilo de la interfaz. */
    fun duplicate(p: VideoProject, now: Long = Store.now(), space: DiskSpace? = AppDisk.space()): Result<VideoProject> {
        if (!safeId(p.id)) return no("Proyecto no válido")
        val h = VideoHistory(listOf(p.edit)); /* Una letra que ya no está en ningún sitio no impide copiar: ese texto sale con la del sistema. */ val used = h.files.filter { !DesignLetters.safeFile(it) || AppDisk.exists(dir(p.id) + "/" + it) }.toSet(); if (p.edit.clips.isEmpty()) return no("No tiene ningún vídeo que copiar.")
        val c = p.copy(id = "v$now-" + (1000..9999).random(), name = ProjectCopy.name(p.name), createdAt = now, updatedAt = now, history = h, sources = p.sources.filter { it.file in used }, audios = p.audios.filter { it.file in used })
        // Sin la protección de las fotos, como los originales: exportar sigue con el iPhone bloqueado.
        return ProjectCopy.make(dir(p.id), dir(c.id), used, false, space) { write(c).isSuccess }?.let { no(it) } ?: Result.success(c)
    }

    fun list(): List<VideoEntry> = AppDisk.list(root()).map { it.path.replace('\\', '/').removePrefix(root().replace('\\', '/') + "/").substringBefore('/') }.distinct().filter(::safeId).map { load(it) }.sortedByDescending { it.project?.updatedAt ?: 0L }
    /** Lo que ocupa en el iPhone. */
    fun bytes(id: String): Long = if (safeId(id)) AppDisk.list(dir(id)).sumOf { AppDisk.size(it.path) ?: 0 } else 0

    /** Si los proyectos se quedan fuera de la copia del iPhone. De entrada van dentro: es lo que los conserva al cambiar de iPhone. Null si no se sabe o no hay ninguno. */
    fun leftOut(): Boolean? = AppDisk.leftOut(root())
    fun leaveOut(out: Boolean): Boolean = AppDisk.leaveOut(root(), out)

    /** Borra el proyecto y sus copias. Los vídeos de Fotos no se tocan. */
    fun delete(id: String): Boolean {
        if (!safeId(id)) return false
        AppDisk.list(dir(id)).forEach { AppDisk.delete(it.path) }; AppDisk.delete(dir(id)); DesignLetters.erased()
        return AppDisk.list(dir(id)).isEmpty()
    }
}

data class VideoRequest(override val toPhotos: Boolean = true, val size: VideoSize = VideoSize.FULL, val weight: VideoWeight = VideoWeight.HIGH) : ExportAsk { override val video: Boolean get() = true }

internal object VideoExport {
    val words = ExportWords("Preparando el vídeo…", { "Vídeo preparado para compartir ($it)." }, { "Guardado en Fotos como un vídeo nuevo ($it). Los originales no han cambiado." })
    private val turn = Mutex()
    /** De uno en uno: el motor tarda en soltar uno cancelado, y dos vídeos 4K a la vez no caben en memoria. */
    suspend fun one(p: VideoProject, r: VideoRequest, cancelled: () -> Boolean, say: (String) -> Unit, ink: VideoInk? = null): ExportResult {
        return turn.withLock {
            // Antes de cambiar de hilo: las letras se miden en el de la interfaz.
            val (draw, no) = if (p.edit.layers == null && p.edit.captions == null) null to null else VideoPlan.of(p.edit, p.sources, exact = r.size.short)?.let { ink?.ready(p.id, p.edit.sheet(it), it.width, it.height, it.shots.map { s -> s.ids }.distinct(), p.edit.captionSheet, it.shots.map { s -> s.moving }, p.edit.swollen) } ?: (null to null)
            withContext(Dispatchers.Default) { render(p, r, cancelled, say, draw = draw, why = no) }
        }
    }

    /** Escribe el montaje en un archivo temporal nuevo. Fuera del hilo principal. */
    fun render(given: VideoProject, r: VideoRequest, cancelled: () -> Boolean, say: (String) -> Unit, now: Long = Store.now(), draw: VideoDraw? = null, why: String? = null): ExportResult {
        val p = VideoProjects.listened(given); val plan = VideoPlan.of(p.edit, p.sources, exact = r.size.short, audios = p.audios); fun no(t: String) = ExportResult(null, plan?.width ?: 0, plan?.height ?: 0, 0, t)
        if (plan == null) return no(if (VideoPlan.of(p.edit, p.sources) == null) "No hay nada que exportar. Añade un vídeo." else "Con la forma de ahora, el vídeo no cabe en ${r.size.label}. Elige otro tamaño.")
        // Nunca un archivo sin el texto o los dibujos que lleva el vídeo.
        if (plan.over.isNotEmpty() && draw == null) return no((why ?: VideoInk.NONE) + " El proyecto no ha cambiado; puedes reintentarlo.")
        return write(plan, VideoProjects.dir(p.id), p.name, r.weight, VideoSizes.sounds(plan, p.sources), draw, why.takeIf { plan.over.isNotEmpty() }, "El proyecto", cancelled, say, now)
    }

    /** Un diseño como vídeo ([DesignMovie.plan]), también de uno en uno con los demás. */
    suspend fun design(plan: VideoPlan, name: String, weight: VideoWeight, draw: VideoDraw, note: String?, cancelled: () -> Boolean, say: (String) -> Unit): ExportResult = turn.withLock { withContext(Dispatchers.Default) {
        val err = if (cancelled()) PhotoExport.CANCELLED else try { DesignMovie.carrier { !cancelled() } } catch (_: Exception) { "No se ha podido preparar el vídeo." }
        if (err != null) ExportResult(null, plan.width, plan.height, 0, if (err == PhotoExport.CANCELLED) err else "$err El diseño no ha cambiado; puedes reintentarlo.") else write(plan, AppDisk.caches(), name, weight, false, draw, note, "El diseño", cancelled, say)
    } }

    /** [dir]: dónde están los archivos de [plan]. [what]: lo que no cambia, para decirlo si algo falla. */
    private fun write(plan: VideoPlan, dir: String, name: String, weight: VideoWeight, sound: Boolean, draw: VideoDraw?, note: String?, what: String, cancelled: () -> Boolean, say: (String) -> Unit, now: Long = Store.now()): ExportResult {
        fun no(t: String) = ExportResult(null, plan.width, plan.height, 0, t)
        val need = VideoSizes.room(plan, weight, sound)
        AppDisk.space()?.let { s -> val left = s.important ?: s.free; if (left < need) return no("No hay espacio libre suficiente: hacen falta unos ${SizeFormat.bytes(need)} y quedan ${SizeFormat.bytes(left)}. $what no ha cambiado: libera espacio, o elige menos tamaño o calidad.") }
        if (cancelled()) return no(PhotoExport.CANCELLED)
        val out = AppDisk.temp() + "/" + SharedTemp.folderPrefix + "video-$now/AllThis-${name.filter { it.isLetterOrDigit() }.take(30).ifBlank { "video" }}-$now.mp4"; var told = -1
        val err = try { VideoEngine.export(plan, dir, out, VideoSizes.bits(plan, weight), draw, { !cancelled() }) { f -> val n = (f * 100).toInt().coerceIn(0, 100); if (n != told) { told = n; say("Exportando el vídeo: $n %") } } } catch (_: Exception) { "No se ha podido exportar." }
        if (cancelled()) { PhotoExport.discard(out); return no(PhotoExport.CANCELLED) }
        if (err != null) { PhotoExport.discard(out); return no("$err $what no ha cambiado; puedes reintentarlo.") }
        // Lo escrito se vuelve a leer: tiene que ser un vídeo, de esas medidas y con esa duración.
        val made = try { VideoEngine.info(out).first } catch (_: Exception) { null }; val bytes = AppDisk.size(out) ?: 0
        if (made == null || bytes <= 0 || made.width != plan.width || made.height != plan.height || kotlin.math.abs(made.duration - plan.duration) > VideoTime.SECOND / 5) { PhotoExport.discard(out); return no("El vídeo exportado no ha salido bien. $what no ha cambiado; puedes reintentarlo.") }
        return ExportResult(out, plan.width, plan.height, bytes, null, note = note, what = { "${plan.width} × ${plan.height} · ${VideoTime.text(plan.duration)} · pesa ${SizeFormat.bytes(bytes)}" })
    }
}
