package com.allthis.ios.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.concurrent.Volatile
import kotlin.coroutines.CoroutineContext

/**
 * Traer vídeos y borrar proyectos. Vive fuera de las pantallas: el bloqueo de la app (que puede saltar con el selector abierto) o salir
 * del editor no pierden lo elegido. Solo una cosa a la vez: copiar varios vídeos grandes a la vez llenaría el disco sin avisar.
 */
internal object VideoShelf {
    /** [receiving]: cuántos está entregando Fotos. [saving]: ya han llegado y se están mirando y guardando. [id]: el proyecto al que van, o null si es uno nuevo. [note]: algo que decir en el proyecto de esa clave. */
    data class State(
        val receiving: Int = 0, val saving: Boolean = false, val id: String? = null, val deleting: Set<String> = emptySet(), val created: String? = null, /** El proyecto hecho con una plantilla, hasta que se abre. */ val made: String? = null,
        val message: String? = null, val note: Pair<String, String>? = null, val changes: Int = 0, val copying: Set<String> = emptySet(), /** Se está arreglando [id]: hasta que acabe no se borra, porque al guardarlo volvería. */ val mending: Boolean = false, /** Se está sacando el sonido de un vídeo de [id]. */ val lifting: Boolean = false, val kept: List<Kept> = emptyList(),
    ) { val busy: Boolean get() = receiving > 0 || saving }

    /** Una voz recién grabada que no se ha podido poner en su proyecto: no se borra, para volver a intentarlo. */
    data class Kept(val id: String, val path: String, val to: VideoSpot)

    /** De una vez: más tardan demasiado y no se ven venir. */
    const val AT_ONCE = 20
    private val work = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    /** Editores abiertos: ponen ellos lo que llega, para no pisar lo que se esté montando, y dicen cuántos caben; negativo si no se deja guardar. */
    private val editors = mutableMapOf<String, (List<VideoSource>) -> Int>()
    /** Lo mismo con un audio: null si se ha puesto o, si no, por qué. */
    private val ears = mutableMapOf<String, suspend (VideoAudio, VideoSpot) -> String?>()

    /** Lo mismo con un vídeo que va encima, desde ese momento, o en el lugar de ese trozo. */
    private val roofs = mutableMapOf<String, suspend (VideoSource, Long, VideoClip?) -> String?>()

    fun attach(id: String, place: (List<VideoSource>) -> Int, above: suspend (VideoSource, Long, VideoClip?) -> String?, music: suspend (VideoAudio, VideoSpot) -> String?) { editors[id] = place; ears[id] = music; roofs[id] = above }
    fun detach(id: String, place: (List<VideoSource>) -> Int) { if (editors[id] === place) { editors.remove(id); ears.remove(id); roofs.remove(id) } }
    fun say(message: String?) = _state.update { it.copy(message = message) }
    fun changed() = _state.update { it.copy(changes = it.changes + 1) }
    /** La lista ya ha abierto el proyecto nuevo, o ya no toca abrirlo. */
    fun seen() = _state.update { it.copy(created = null, made = null) }
    fun heard(id: String) = _state.update { if (it.note?.first == id) it.copy(note = null) else it }

    /** Vídeos para un proyecto nuevo ([p] null) o para [p]; con [files], de Archivos en vez de Fotos. Con [make], el nuevo se hace así, con [most] vídeos como mucho. */
    fun pick(p: VideoProject?, files: Boolean, ui: CoroutineContext, most: Int = AT_ONCE, make: ((List<VideoSource>) -> VideoEdit)? = null, name: () -> String = { "" }) {
        if (_state.value.busy) return
        val room = p?.let(VideoProjects::room) ?: VideoProjects.SOURCES
        _state.update { it.copy(message = null, note = null, created = null, made = null) }
        if (room == 0) { tell(p?.id, "No caben más: ${VideoProjects.SOURCES} vídeos distintos y ${VideoEdit.LIMIT} trozos por proyecto."); return }
        val got = { paths: List<String>, err: String? ->
            _state.update { it.copy(receiving = 0) }
            if (paths.isEmpty()) tell(p?.id, err) else keep(p?.id, room, paths, err, name, ui, most, make)
        }
        if (files) VideoPicker.pickFile(got) else VideoPicker.pick(minOf(room, AT_ONCE, most), { n -> _state.update { it.copy(receiving = n, id = p?.id) } }, got)
    }

    /** Otro archivo, de Fotos o de Archivos ([files]), en el lugar de la copia [file] de [id], que falta. */
    fun mend(id: String, file: String, files: Boolean, ui: CoroutineContext) {
        if (_state.value.busy || id in _state.value.deleting) return
        _state.update { it.copy(message = null, note = null, created = null) }
        fun put(path: String) { _state.update { it.copy(saving = true, id = id, mending = true) }; work.launch(ui) {
            val note = try { withContext(Dispatchers.Default) { VideoProjects.mend(id, file, path) } } catch (_: Exception) { "No se ha podido traer. El proyecto no ha cambiado." }
            withContext(Dispatchers.Default) { PhotoExport.discard(path) }; PhotoExporter.edited(id); tell(id, note); _state.update { it.copy(saving = false, mending = false, changes = it.changes + 1) } } }
        val got = { l: List<String>, err: String? -> if (l.size > 1) work.launch { l.drop(1).forEach(PhotoExport::discard) }; _state.update { it.copy(receiving = 0) }; l.firstOrNull()?.let(::put) ?: tell(id, err) }
        if (VideoProjects.safeSound(file)) VideoPicker.pickSound { path, err -> got(listOfNotNull(path), err) } else if (files) VideoPicker.pickFile(got) else VideoPicker.pick(1, { n -> _state.update { it.copy(receiving = n, id = id) } }, got)
    }

    const val CROWDED = "Ahí ya hay ${VideoTop.TOGETHER} vídeos encima a la vez. Lleva el vídeo a otro momento, o quita uno."
    const val PILED = "No caben más vídeos encima: ${VideoTop.MOST} por proyecto."
    private const val UNSAVED = "No se ha podido añadir: el proyecto no se puede guardar ahora."
    internal fun full(e: VideoEdit) = if (e.clips.isEmpty()) "No se ha añadido: ya no hay ningún vídeo debajo." else if (e.tops.size >= VideoTop.MOST) PILED else CROWDED
    /** Lo que dice un editor que se ha cerrado mientras esperaba: lo suyo va al proyecto guardado. */
    internal const val CLOSED = ""
    /** Un vídeo para ponerlo encima de [p] desde [at]; el sitio se decide al pedirlo, no al llegar. */
    fun pickAbove(p: VideoProject, files: Boolean, at: Long, ui: CoroutineContext) {
        if (_state.value.busy) return
        _state.update { it.copy(message = null, note = null, created = null) }; val id = p.id
        if (!p.edit.roomForTop(at)) return tell(id, full(p.edit)); if (p.sources.size >= VideoProjects.SOURCES) return tell(id, "No caben más: ${VideoProjects.SOURCES} vídeos distintos por proyecto.")
        val got = { l: List<String>, err: String? -> if (l.size > 1) work.launch { l.drop(1).forEach(PhotoExport::discard) }; _state.update { it.copy(receiving = 0) }; l.firstOrNull()?.let { keepAbove(id, it, at, ui) } ?: tell(id, err) }
        if (files) VideoPicker.pickFile(got) else VideoPicker.pick(1, { n -> _state.update { it.copy(receiving = n, id = id) } }, got)
    }
    /** Otro vídeo en el lugar del trozo [clip] de [p]. */
    fun pickSwap(p: VideoProject, clip: VideoClip, files: Boolean, ui: CoroutineContext) {
        if (_state.value.busy) return
        _state.update { it.copy(message = null, note = null, created = null) }; val id = p.id
        if (p.sources.size >= VideoProjects.SOURCES) return tell(id, "No caben más: ${VideoProjects.SOURCES} vídeos distintos por proyecto.")
        val got = { l: List<String>, err: String? -> if (l.size > 1) work.launch { l.drop(1).forEach(PhotoExport::discard) }; _state.update { it.copy(receiving = 0) }; l.firstOrNull()?.let { keepAbove(id, it, 0, ui, clip) } ?: tell(id, err) }
        if (files) VideoPicker.pickFile(got) else VideoPicker.pick(1, { n -> _state.update { it.copy(receiving = n, id = id) } }, got)
    }
    const val NOT_THERE = "No se ha cambiado: ese trozo ya no está."
    private fun keepAbove(id: String, path: String, at: Long, ui: CoroutineContext, swap: VideoClip? = null) {
        _state.update { it.copy(saving = true, id = id) }
        work.launch(ui) {
            val note = try {
                val (l, no) = withContext(Dispatchers.Default) { VideoProjects.take(id, 1, listOf(path)) }; val s = l.firstOrNull()
                if (s == null) no else { val said = try { putAbove(id, s, at, swap) } catch (_: Exception) { UNSAVED }; if (said != null) withContext(Dispatchers.Default) { VideoProjects.discard(id, l) }; said ?: swap?.swapNote(s) }
            } catch (_: Exception) { "No se ha podido traer el vídeo." }
            withContext(Dispatchers.Default) { PhotoExport.discard(path) }; _state.update { it.copy(saving = false, changes = it.changes + 1) }; tell(id, note)
        }
    }
    private suspend fun putAbove(id: String, s: VideoSource, at: Long, swap: VideoClip?): String? {
        if (id in _state.value.deleting) return UNSAVED
        while (true) { val said = (roofs[id] ?: break)(s, at, swap); if (said != CLOSED) return said }
        if (id in _state.value.deleting) return UNSAVED
        val p = VideoProjects.open(id).first.takeIf { it.problem == null }?.project ?: return UNSAVED
        return if (VideoProjects.save((if (swap != null) VideoProjects.swap(p, s, swap) ?: return NOT_THERE else VideoProjects.lay(p, s, at)) ?: return full(p.edit)).isSuccess) null else UNSAVED
    }

    const val FULL = "No caben más audios: ${VideoSound.MOST} por vídeo."
    const val MOVED = "Ese trozo ha cambiado mientras se separaba su sonido, y se ha dejado como estaba. Vuelve a intentarlo."
    /** Por qué no se ha puesto un audio en [e]. */
    internal fun refused(e: VideoEdit, a: VideoAudio, to: VideoSpot) = when (to.lift?.let { e.refuses(it, a) }) { LiftNo.MOVED -> MOVED; LiftNo.SILENT -> "En esa parte el vídeo no tiene sonido."; else -> FULL }
    const val STUCK = "No se ha podido añadir el audio: el proyecto no se puede guardar ahora."
    /** Un audio de Archivos para [p]; el sitio se decide al pedirlo, no al llegar. */
    fun pickMusic(p: VideoProject, to: VideoSpot, ui: CoroutineContext) {
        if (_state.value.busy) return
        _state.update { it.copy(message = null, note = null, created = null) }; val id = p.id
        if (to.swap == null && p.edit.sounds.size >= VideoSound.MOST) return tell(id, FULL)
        VideoPicker.pickSound { path, err -> if (path == null) tell(id, err) else keepMusic(id, path, to, ui) }
    }
    /** El sonido de otro vídeo, de Fotos o de Archivos ([files]), sin el vídeo. */
    fun pickVideoSound(p: VideoProject, files: Boolean, to: VideoSpot, ui: CoroutineContext) {
        if (_state.value.busy) return
        _state.update { it.copy(message = null, note = null, created = null) }; val id = p.id
        if (p.edit.sounds.size >= VideoSound.MOST) return tell(id, FULL)
        val got = { l: List<String>, err: String? -> if (l.size > 1) work.launch { l.drop(1).forEach(PhotoExport::discard) }; _state.update { it.copy(receiving = 0) }; l.firstOrNull()?.let { keepLift(id, it, null, "Sonido de otro vídeo", to, it, ui) } ?: tell(id, err) }
        if (files) VideoPicker.pickFile(got) else VideoPicker.pick(1, { n -> _state.update { it.copy(receiving = n, id = id) } }, got)
    }
    /** El sonido de un trozo de [p] pasa a ser un audio aparte. */
    fun separate(p: VideoProject, l: VideoLift, ui: CoroutineContext) {
        if (_state.value.busy) return
        _state.update { it.copy(message = null, note = null, created = null) }
        if (p.edit.sounds.size >= VideoSound.MOST) tell(p.id, FULL) else keepLift(p.id, VideoProjects.dir(p.id) + "/" + l.file, l, "Sonido del vídeo", VideoSpot(), null, ui)
    }
    @Volatile private var stopped = false
    /** Deja de sacar el sonido: todo queda como estaba. */
    fun stopLift() { stopped = true }
    /** Saca el sonido de [path] y lo pone como cualquier otro audio. [drop]: la copia del vídeo elegido, que ya no hace falta. */
    private fun keepLift(id: String, path: String, cut: VideoLift?, name: String, to: VideoSpot, drop: String?, ui: CoroutineContext) {
        stopped = false; _state.update { it.copy(saving = true, lifting = true, id = id) }; val rest = ExtraTime.begin()
        work.launch(ui) {
            val (out, l, no) = try { withContext(Dispatchers.Default) { VideoProjects.lift(path, cut, name) { !stopped && id !in _state.value.deleting && VideoProjects.here(id) } } } catch (_: Exception) { Triple(null, null, "No se ha podido sacar el sonido de ese vídeo.") }
            if (drop != null) withContext(Dispatchers.Default) { PhotoExport.discard(drop) }
            // Cancelado justo al acabar: tampoco se pone.
            val late = stopped; _state.update { it.copy(lifting = false, saving = out != null && !late) }
            if (out != null && !late) return@launch keepMusic(id, out, if (cut != null) to.copy(lift = l) else to, ui, rest = rest)
            if (out != null) withContext(Dispatchers.Default) { PhotoExport.discard(out) }
            tell(id, if (late) null else no); ExtraTime.end(rest)
        }
    }
    /** Una voz recién grabada en [path], para [id]. Lo que no se pueda guardar ahora se conserva. [say]: algo más que decir. */
    fun keepVoice(id: String, path: String, to: VideoSpot, ui: CoroutineContext, say: String? = null) = keepMusic(id, path, to, ui, say)
    fun keepAgain(id: String, ui: CoroutineContext) { val k = _state.value.kept.firstOrNull { it.id == id } ?: return; if (!_state.value.busy) keepMusic(k.id, k.path, k.to, ui) }
    /** Quien graba ya no la quiere. */
    fun dropKept(id: String) { val k = _state.value.kept.firstOrNull { it.id == id } ?: return; _state.update { it.copy(kept = it.kept - k, note = null) }; work.launch { PhotoExport.discard(k.path) } }

    private fun keepMusic(id: String, path: String, to: VideoSpot, ui: CoroutineContext, say: String? = null, rest: Long? = null) {
        _state.update { it.copy(saving = true, id = id) }
        // Si se sale de AllThis justo ahora, un rato para acabar de guardarla.
        val extra = rest ?: if (to.voice) ExtraTime.begin() else null
        work.launch(ui) {
            var bad = false; var left = path
            val note = try {
                val (a, no) = withContext(Dispatchers.Default) { VideoProjects.takeSound(id, path) }
                // Un audio elegido sigue en Archivos; una voz solo está aquí: vuelve a donde se grabó.
                if (a == null) { bad = true; no } else { val said = try { putMusic(id, a, to) } catch (_: Exception) { STUCK }; if (said != null) { bad = true; withContext(Dispatchers.Default) { if (!to.voice) VideoProjects.discard(id, a) else if (!VideoProjects.giveBack(id, a, path)) left = VideoProjects.dir(id) + "/" + a.file } }; said }
            } catch (_: Exception) { bad = true; "No se ha podido traer el audio." }
            val keep = bad && to.voice && withContext(Dispatchers.Default) { AppDisk.exists(left) }
            if (!keep) withContext(Dispatchers.Default) { PhotoExport.discard(path) }
            _state.update { it.copy(saving = false, changes = it.changes + 1, kept = it.kept.filter { k -> k.path != path } + if (keep) listOf(Kept(id, left, to)) else emptyList()) }; tell(id, listOfNotNull(say, note).joinToString(" ").ifEmpty { null }); if (extra != null) ExtraTime.end(extra)
        }
    }
    private suspend fun putMusic(id: String, a: VideoAudio, to: VideoSpot): String? {
        if (id in _state.value.deleting) return STUCK
        while (true) { val said = (ears[id] ?: break)(a, to); if (said != CLOSED) return said }
        if (id in _state.value.deleting) return STUCK
        val p = VideoProjects.open(id).first.takeIf { it.problem == null }?.project ?: return STUCK
        return if (VideoProjects.save(VideoProjects.score(p, a, to) ?: return refused(p.edit, a, to)).isSuccess) null else STUCK
    }

    private fun tell(id: String?, text: String?) = _state.update { if (id == null) it.copy(message = text) else it.copy(note = text?.let { t -> id to t }) }

    private fun keep(id: String?, room: Int, paths: List<String>, err: String?, name: () -> String, ui: CoroutineContext, most: Int, make: ((List<VideoSource>) -> VideoEdit)?) {
        _state.update { it.copy(saving = true, id = id) }
        val title = name()
        work.launch(ui) {
            var made: String? = null; var note: String?
            try {
                if (id == null) {
                    val (r, n) = withContext(Dispatchers.Default) { VideoProjects.create(paths, title, most = most.takeIf { make != null }, make = make) }
                    made = r.getOrNull()?.id; note = n ?: r.exceptionOrNull()?.message
                } else {
                    val (fresh, n) = withContext(Dispatchers.Default) { VideoProjects.take(id, room, paths) }
                    note = n
                    // Mientras llegaban se ha podido seguir dividiendo y duplicando: quizá ya no quepan todos.
                    val on = if (fresh.isEmpty()) 0 else put(id, fresh); val out = fresh.drop(on.coerceAtLeast(0))
                    if (out.isNotEmpty()) { withContext(Dispatchers.Default) { VideoProjects.discard(id, out) }; note = if (on < 0) "No se han podido añadir: el proyecto no se puede guardar ahora." else listOfNotNull(n, (if (out.size == 1) "Uno no se ha añadido" else "${out.size} no se han añadido") + ": caben ${VideoEdit.LIMIT} trozos por proyecto.").joinToString(" ") }
                }
            } catch (_: Exception) { note = "No se han podido traer los vídeos." }
            withContext(Dispatchers.Default) { paths.forEach(PhotoExport::discard) }
            val text = listOfNotNull(err, note).distinct().joinToString(" ").ifEmpty { null }
            // Con algo que leer no se abre solo.
            _state.update { it.copy(saving = false, created = made.takeIf { text == null && make == null }, made = made.takeIf { make != null }, changes = it.changes + 1, message = if (id == null) text else it.message) }
            if (id != null) tell(id, text)
        }
    }

    /** Cuántos se han puesto. Negativo si el proyecto se ha borrado mientras tanto o no se deja guardar. */
    private fun put(id: String, fresh: List<VideoSource>): Int {
        if (id in _state.value.deleting) return -1
        editors[id]?.let { return it(fresh) }
        val e = VideoProjects.open(id).first; val p = e.project ?: return -1; val l = VideoProjects.fit(p, fresh)
        return if (l.isEmpty()) 0 else if (VideoProjects.save(VideoProjects.place(p, l, p.edit.clips.lastIndex)).isSuccess) l.size else -1
    }

    /** Con lo que quedara sin guardar. De uno en uno: son archivos grandes. */
    fun duplicate(id: String, ui: CoroutineContext) {
        if (_state.value.copying.isNotEmpty()) { if (id !in _state.value.copying) say("Ya se está duplicando otro vídeo. Espera a que termine."); return }
        if (id in _state.value.deleting) return
        val (e, unsaved) = VideoProjects.open(id); val p = e.project?.takeIf { e.problem == null } ?: return say(e.problem)
        if (unsaved != null) return say("Tiene cambios sin guardar, así que no se ha duplicado. $unsaved")
        _state.update { it.copy(copying = it.copying + id, message = null) }
        work.launch(ui) {
            val r = try { withContext(Dispatchers.Default) { VideoProjects.duplicate(p) } } catch (_: Exception) { Result.failure(IllegalStateException("No se ha podido duplicar. El original no ha cambiado.")) }
            _state.update { it.copy(copying = it.copying - id, message = r.fold({ c -> "Copia creada: ${c.name}." }, { x -> x.message }), changes = it.changes + 1) }
        }
    }

    /** Desde aquí el proyecto deja de salir en la lista. */
    fun delete(id: String, ui: CoroutineContext) {
        if (id in _state.value.deleting) return
        if (_state.value.mending && _state.value.id == id) return say("Se está arreglando. Espera a que termine para borrarlo.")
        PhotoExporter.forget(id); PhotoBacks.forget(id); VideoProjects.dropUnsaved(id)
        _state.update { it.copy(deleting = it.deleting + id, message = null, made = it.made?.takeIf { m -> m != id }) }
        work.launch(ui) {
            val ok = try { withContext(Dispatchers.Default) { VideoProjects.delete(id) } } catch (_: Exception) { false }
            _state.update { it.copy(deleting = it.deleting - id, message = if (ok) it.message else "No se ha podido borrar del todo. Vuelve a intentarlo.", changes = it.changes + 1) }
        }
    }
}
