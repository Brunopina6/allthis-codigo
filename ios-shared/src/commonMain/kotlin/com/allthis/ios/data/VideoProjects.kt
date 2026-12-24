package com.allthis.ios.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Proyecto de vídeo: copias exactas de los vídeos elegidos, que nunca se modifican, y el historial del montaje. */
@Serializable
data class VideoProject(
    val id: String, val name: String, val createdAt: Long, val updatedAt: Long,
    val sources: List<VideoSource> = emptyList(), val history: VideoHistory = VideoHistory(), val version: Int = 1,
) {
    val edit: VideoEdit get() = history.current
    fun source(file: String) = sources.firstOrNull { it.file == file }
}

/** [cut]: al leerlo se ha quitado algún trozo que no se entendía, o no queda ningún paso con vídeos. */
data class VideoEntry(val id: String, val project: VideoProject?, val problem: String?, val cut: Boolean = false)

/**
 * Proyectos en Documentos/video/<id>/: `video-<n>.<ext>` (los bytes elegidos) y `proyecto.json` (guardado atómico). Uno que no se puede
 * leer se enseña como dañado: ni se toma por vacío ni se sobrescribe.
 */
object VideoProjects {
    const val DIR = "video"
    const val FILE = "proyecto.json"
    /** Vídeos distintos en un proyecto. */
    const val SOURCES = 50
    /** Lo más nuevo que se entiende. */
    private const val VERSION = 1
    /** Un proyecto del que se ha quitado algo al leerlo se conserva también como estaba, con este principio y su fecha. */
    private const val BEFORE = "antes-"
    /** Lo primero que se lee: el resto de un proyecto más nuevo puede no entenderse. */
    @Serializable private data class Head(val version: Int = 1)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun root() = AppDisk.documents() + "/" + DIR
    fun dir(id: String) = root() + "/" + id
    private fun safeId(id: String) = id.startsWith("v") && id.all { it.isLetterOrDigit() || it == '-' }
    internal fun safeFile(f: String) = f.startsWith("video-") && VideoFormats.ofFile(f) != null && f.substringBeforeLast('.').all { it.isLetterOrDigit() || it == '-' }
    private fun nameOf(path: String) = path.replace('\\', '/').substringAfterLast('/')
    private fun no(t: String) = Result.failure<VideoProject>(IllegalStateException(t))

    /** Con los vídeos de [paths], en ese orden. Si alguno no vale, se dice y se hace con los demás. */
    fun create(paths: List<String>, name: String, now: Long = Store.now()): Pair<Result<VideoProject>, String?> {
        val p = VideoProject("v$now-" + (1000..9999).random(), Designs.cut(name.trim(), 60).ifBlank { "Vídeo" }, now, now)
        val (fresh, note) = take(p.id, room(p), paths, now)
        if (fresh.isEmpty()) return no(note ?: "No se ha elegido ningún vídeo.") to note
        // El primer paso ya los lleva: deshacer no puede dejar el proyecto recién creado sin nada.
        val q = place(p, fresh, -1, now).let { it.copy(history = VideoHistory(listOf(it.edit))) }
        // Es nuevo: no puede tener nada sin guardar, y esto no va en el hilo de la interfaz.
        return write(q).fold({ Result.success(q) to note }, { x -> delete(q.id); Result.failure<VideoProject>(x) to note })
    }

    /** Cuántos vídeos más caben. */
    fun room(p: VideoProject): Int = minOf(SOURCES - p.sources.size, VideoEdit.LIMIT - p.edit.clips.size).coerceAtLeast(0)

    /** Lleva [paths] a la carpeta de [id], sin tocar el proyecto: los que han llegado y, si falta alguno, por qué. */
    fun take(id: String, room: Int, paths: List<String>, now: Long = Store.now()): Pair<List<VideoSource>, String?> {
        val fresh = mutableListOf<VideoSource>(); var why: String? = null; var bad = 0
        fun fail(t: String?) { bad++; if (why == null) why = t }
        if (!safeId(id)) return emptyList<VideoSource>() to "Proyecto no válido"
        for (path in paths) {
            if (fresh.size >= room) { fail("En un proyecto caben $SOURCES vídeos distintos y ${VideoEdit.LIMIT} trozos."); continue }
            val (s, no) = try { VideoEngine.info(path) } catch (_: Exception) { null to "No se puede leer ese vídeo." }
            if (s == null) { fail(no); continue }
            if (s.duration < VideoClip.LEAST) { fail("Es demasiado corto."); continue }
            val file = "video-$now-${fresh.size + 1}-${(1000..9999).random()}.${VideoFormats.ofFile(path) ?: "mov"}"
            if (!AppDisk.move(path, dir(id) + "/" + file)) { fail("No hay sitio para copiarlo."); continue }
            fresh += s.copy(file = file)
        }
        return fresh to if (bad == 0) null else if (paths.size == 1) why else if (bad == paths.size) "No se ha podido traer ninguno. $why" else (if (bad == 1) "Uno no se ha podido traer. " else "$bad no se han podido traer. ") + why
    }

    /** Los que caben de [fresh]. */
    fun fit(p: VideoProject, fresh: List<VideoSource>) = fresh.take(VideoEdit.LIMIT - p.edit.clips.size)

    /** Pone [fresh], ya en su carpeta, detrás del trozo [after]. */
    fun place(p: VideoProject, fresh: List<VideoSource>, after: Int, now: Long = Store.now()): VideoProject {
        var e = p.edit; var at = after; fresh.forEach { e = e.add(it, at); at++ }
        return p.copy(sources = p.sources + fresh, history = p.history.push(e), updatedAt = now)
    }

    /** Los que al final no se han usado. */
    fun discard(id: String, fresh: List<VideoSource>) { if (safeId(id)) fresh.forEach { if (safeFile(it.file)) AppDisk.delete(dir(id) + "/" + it.file) } }

    /** Quita de [p], ya guardado, los vídeos a los que no se puede volver ni deshaciendo ni rehaciendo, y sus copias. Primero se guarda sin ellos: si algo falla, sobra un archivo, nunca falta. Si se conserva cómo estaba antes de quitarle algo, no se borra nada: sus vídeos pueden hacer falta. */
    fun tidy(p: VideoProject): VideoProject {
        if (AppDisk.list(dir(p.id)).any { nameOf(it.path).startsWith(BEFORE) }) return p
        val used = p.history.files; val q = p.copy(sources = p.sources.filter { it.file in used })
        if (q.sources.isEmpty() || (q != p && save(q).isFailure)) return p
        AppDisk.list(dir(p.id)).forEach { f -> val n = nameOf(f.path); if (safeFile(n) && n !in used) AppDisk.delete(f.path) }
        return q
    }

    /** En el hilo de la interfaz. Lo guardado es siempre lo más nuevo: lo que quedara sin guardar deja de contar. */
    fun save(p: VideoProject): Result<Unit> = write(p).onSuccess { dropUnsaved(p.id) }

    private fun write(p: VideoProject): Result<Unit> {
        if (!safeId(p.id)) return Result.failure(IllegalArgumentException("Proyecto no válido"))
        // Sin ningún vídeo en su carpeta el proyecto ya no existe: guardar volvería a crearla.
        if (p.sources.none { AppDisk.exists(dir(p.id) + "/" + it.file) }) return Result.failure(IllegalStateException("Faltan los vídeos del proyecto: no se puede guardar."))
        return if (AppDisk.writeText(dir(p.id) + "/" + FILE, json.encodeToString(VideoProject.serializer(), p))) Result.success(Unit)
        else Result.failure(IllegalStateException("No se pudo guardar (¿falta espacio?). Los cambios siguen aquí; vuelve a intentarlo."))
    }

    fun load(id: String): VideoEntry {
        if (!safeId(id)) return VideoEntry(id, null, "Nombre de proyecto no válido")
        val text = AppDisk.readText(dir(id) + "/" + FILE) ?: return VideoEntry(id, null, "No se puede leer el proyecto ahora")
        if ((runCatching { json.decodeFromString(Head.serializer(), text) }.getOrNull()?.version ?: 1) > VERSION) return VideoEntry(id, null, "Se hizo con una versión más nueva de AllThis; no se ha tocado")
        val p = runCatching { json.decodeFromString(VideoProject.serializer(), text) }.getOrNull()
        val damaged = VideoEntry(id, null, "El archivo del proyecto está dañado; no se ha tocado")
        if (p == null || p.sources.isEmpty() || p.sources.any { !safeFile(it.file) || it.width < 1 || it.height < 1 || it.duration < 1 }) return damaged
        if (p.id != id) return VideoEntry(id, null, "El proyecto no coincide con su carpeta")
        val q = p.copy(history = p.history.sane(p.sources)); val cut = p.history.states.indices.any { p.history.states[it].clips.size != q.history.states[it].clips.size } || q.history.files.isEmpty()
        // Solo cuentan los vídeos que se usan ahora o a los que se puede volver.
        val lost = p.sources.count { it.file in q.history.files && !AppDisk.exists(dir(id) + "/" + it.file) }
        return VideoEntry(id, q, if (lost == 0) null else if (lost == 1) "Falta la copia de un vídeo" else "Faltan las copias de $lost vídeos", cut)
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
    /** Abre [id] con lo que quedara sin guardar. El segundo valor dice por qué sigue sin poderse guardar. */
    fun open(id: String): Pair<VideoEntry, String?> {
        val p = unsaved[id] ?: return load(id).let { if (it.cut && it.problem == null && !keep(it)) VideoEntry(id, null, "Hay trozos que no se pueden leer, y no hay sitio para guardar antes una copia de cómo estaba") else it } to null
        val err = save(p).exceptionOrNull()?.message
        return VideoEntry(id, p, null) to err
    }

    fun list(): List<VideoEntry> = AppDisk.list(root()).map { it.path.replace('\\', '/').removePrefix(root().replace('\\', '/') + "/").substringBefore('/') }.distinct().filter(::safeId).map { load(it) }.sortedByDescending { it.project?.updatedAt ?: 0L }
    /** Lo que ocupa en el iPhone. */
    fun bytes(id: String): Long = if (safeId(id)) AppDisk.list(dir(id)).sumOf { AppDisk.size(it.path) ?: 0 } else 0

    /** Borra el proyecto y sus copias. Los vídeos de Fotos no se tocan. */
    fun delete(id: String): Boolean {
        if (!safeId(id)) return false
        AppDisk.list(dir(id)).forEach { AppDisk.delete(it.path) }; AppDisk.delete(dir(id))
        return AppDisk.list(dir(id)).isEmpty()
    }
}

data class VideoRequest(override val toPhotos: Boolean = true, val side: Int = VideoPlan.SIDE) : ExportAsk { override val video: Boolean get() = true }

internal object VideoExport {
    val words = ExportWords("Preparando el vídeo…", { "Vídeo preparado para compartir ($it)." }, { "Guardado en Fotos como un vídeo nuevo ($it). Los originales no han cambiado." })
    /** Por segundo, holgado: 4K a 60 en HEVC ronda los 7 MB; aquí se cuentan 8. Con menos sitio libre ni se empieza. */
    fun needed(p: VideoPlan): Long = (p.width.toLong() * p.height / 2 * (p.duration.toDouble() / VideoTime.SECOND) * (VideoTime.SECOND.toDouble() / p.frame / 30).coerceAtLeast(1.0)).toLong() + 20_000_000

    /** Escribe el montaje en un archivo temporal nuevo. Fuera del hilo principal. */
    fun render(p: VideoProject, side: Int, cancelled: () -> Boolean, say: (String) -> Unit, now: Long = Store.now()): ExportResult {
        val plan = VideoPlan.of(p.edit, p.sources, side); fun no(t: String) = ExportResult(null, plan?.width ?: 0, plan?.height ?: 0, 0, t)
        if (plan == null) return no("No hay nada que exportar. Añade un vídeo.")
        AppDisk.space()?.let { s -> if ((s.important ?: s.free) < needed(plan)) return no("No hay espacio libre suficiente. El proyecto no ha cambiado: libera espacio y vuelve a intentarlo.") }
        if (cancelled()) return no(PhotoExport.CANCELLED)
        val out = AppDisk.temp() + "/" + SharedTemp.folderPrefix + "video-$now/AllThis-${p.name.filter { it.isLetterOrDigit() }.take(30).ifBlank { "video" }}-$now.mp4"; var told = -1
        val err = try { VideoEngine.export(plan, VideoProjects.dir(p.id), out, { !cancelled() }) { f -> val n = (f * 100).toInt().coerceIn(0, 100); if (n != told) { told = n; say("Exportando el vídeo: $n %") } } } catch (_: Exception) { "No se ha podido exportar." }
        if (cancelled()) { PhotoExport.discard(out); return no(PhotoExport.CANCELLED) }
        if (err != null) { PhotoExport.discard(out); return no("$err El proyecto no ha cambiado; puedes reintentarlo.") }
        // Lo escrito se vuelve a leer: tiene que ser un vídeo, de esas medidas y con esa duración.
        val made = try { VideoEngine.info(out).first } catch (_: Exception) { null }; val bytes = AppDisk.size(out) ?: 0
        if (made == null || bytes <= 0 || made.width != plan.width || made.height != plan.height || kotlin.math.abs(made.duration - plan.duration) > VideoTime.SECOND / 5) { PhotoExport.discard(out); return no("El vídeo exportado no ha salido bien. El proyecto no ha cambiado; puedes reintentarlo.") }
        return ExportResult(out, plan.width, plan.height, bytes, null, what = { "${plan.width} × ${plan.height} · ${VideoTime.text(plan.duration)} · ${SizeFormat.bytes(bytes)}" })
    }
}
