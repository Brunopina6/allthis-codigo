package com.allthis.ios.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.PhotoExporter
import com.allthis.ios.data.PhotoLayers
import com.allthis.ios.data.Store
import com.allthis.ios.data.VideoAudio
import com.allthis.ios.data.VideoClip
import com.allthis.ios.data.VideoEdit
import com.allthis.ios.data.VideoHistory
import com.allthis.ios.data.VideoPlan
import com.allthis.ios.data.VideoProject
import com.allthis.ios.data.VideoProjects
import com.allthis.ios.data.VideoSound
import com.allthis.ios.data.VideoShelf
import com.allthis.ios.data.VideoSource
import com.allthis.ios.data.VideoSpot
import com.allthis.ios.data.VideoTalk
import com.allthis.ios.data.VideoTime
import com.allthis.ios.data.duplicateLayers
import com.allthis.ios.data.duplicateSound
import com.allthis.ios.data.endOf
import com.allthis.ios.data.hear
import com.allthis.ios.data.hush
import com.allthis.ios.data.lapSound
import com.allthis.ios.data.loopSound
import com.allthis.ios.data.OverPlace
import com.allthis.ios.data.ZonePhoto
import com.allthis.ios.data.over
import com.allthis.ios.data.paged
import com.allthis.ios.data.placeLayer
import com.allthis.ios.data.placeSound
import com.allthis.ios.data.sheet
import com.allthis.ios.data.soundOf
import com.allthis.ios.data.splitSound
import com.allthis.ios.data.shownAt
import com.allthis.ios.data.startOf
import com.allthis.ios.data.trimLayer
import com.allthis.ios.data.trimSound
import com.allthis.ios.data.videoPlayer
import com.allthis.ios.data.wholeLayer
import kotlin.math.max

/** El montaje abierto: lo que se ve, por dónde va y lo que se le hace. Todo en el hilo de la interfaz. */
@Stable
internal class VideoDesk(first: VideoProject, error: String?) {
    /** Recortando el trozo [i] por la izquierda o por la derecha; [at] y [length], como estaban al empezar. */
    data class Trim(val i: Int, val left: Boolean, val at: Long, val length: Long)

    var project by mutableStateOf(first); private set
    var trim by mutableStateOf<Trim?>(null); private set
    private var live by mutableStateOf<VideoEdit?>(null)
    /** Cambiando la velocidad: el trozo y el momento de su archivo que se ve, que se queda bajo la marca. */
    private var hold by mutableStateOf<Pair<Int, Long>?>(null)
    /** Cambiando el sonido o el encuadre de este trozo: sigue siendo él aunque al reproducir se pase al siguiente. */
    private var grip by mutableStateOf<Int?>(null)
    /** Lo que está a medias es de este sonido añadido y, con true, cambia cuándo suena. */
    private var ear: Pair<Int, Boolean>? = null
    /** Lo que está a medias son las capas: 0, cómo son; otro número, cuándo se ve la de ese conjunto. */
    private var brush: Int? = null
    /** Se está cambiando cuándo se ve una capa, y no otra cosa. */
    val timing: Boolean get() = brush.let { it != null && it > 0 }
    /** Se está moviendo o recortando un sonido, y no otra cosa. */
    val moving: Boolean get() = ear?.second == true
    /** El sonido añadido con el que se trabaja, que puede haberse ido al deshacer; null, el trozo que se ve. */
    var picked by mutableStateOf<Int?>(null); private set
    val sound: VideoSound? get() = edit.soundOf(picked)
    fun pick(id: Int?) { if (id == picked) return; settle(); picked = id }
    /** Hay algo a medias, con el dedo puesto. */
    val busy: Boolean get() = live != null
    /** Por dónde va, en el resultado. */
    var at by mutableStateOf(0L); private set
    var playing by mutableStateOf(false); private set
    var saveError by mutableStateOf(error); private set
    var viewError by mutableStateOf<String?>(null); private set
    /** Viéndolo sin el color, para comparar. No cambia nada del montaje. */
    var bare by mutableStateOf(false); private set
    val id = first.id
    val edit: VideoEdit get() = live ?: project.edit
    val plan by derivedStateOf { planOf(project.edit) }
    private fun planOf(e: VideoEdit) = VideoPlan.of(e, project.sources, VIEW, audios = project.audios)
    val frame: Long get() = plan?.frame ?: 8_000
    private val last: Long get() = max(0, project.edit.duration - frame)
    /** Más allá no hay fotograma. */
    val end: Long get() = last
    /** El trozo que se ve: es siempre con el que se trabaja. */
    val current by derivedStateOf { trim?.i ?: hold?.first ?: grip ?: edit.at(at)?.first ?: -1 }
    val clip: VideoClip? get() = edit.clips.getOrNull(current)
    fun source(c: VideoClip): VideoSource? = project.source(c.file)

    val player = videoPlayer({ t -> if (playing) { at = t.coerceIn(0, project.edit.duration); tick?.invoke(t) } }, { playing = false; if (project.edit.duration - at < VideoTime.SECOND / 4) at = last }, { playing = false; viewError = it })
    /** Quien necesita saber por dónde va justo cuando el reproductor lo dice: la voz que se graba. */
    var tick: ((Long) -> Unit)? = null
    init { show() }

    fun compare(on: Boolean) { if (on == bare) return; settle(); bare = on; plan?.let(::dress) }
    private fun worn(p: VideoPlan) = if (bare) p.bare() else p

    private fun show() { viewError = null; plan?.let { player.load(worn(it), VideoProjects.dir(id), at.coerceIn(0, last)) } }
    fun retryView() = show()

    fun toggle() {
        if (playing) return pause()
        if (plan == null) return
        settle(); if (at >= last) seek(0)
        playing = true; player.play()
    }
    fun pause() { if (playing) { playing = false; player.pause(); at = snap(at) } }
    /** Al principio del fotograma que toca. */
    private fun snap(t: Long) = (t / frame * frame).coerceIn(0, last)
    fun seek(t: Long) { settle(); pause(); at = t.coerceIn(0, project.edit.duration); player.seek(at.coerceAtMost(last)) }
    fun rest() { if (trim == null && !playing) seek(snap(at)) }
    fun step(n: Int) { pause(); seek(snap(at) + n * frame) }
    /** Al corte anterior o al siguiente. */
    fun jump(next: Boolean) {
        val e = project.edit; val cuts = e.clips.indices.map { e.start(it) } + last
        seek((if (next) cuts.firstOrNull { it > at } else cuts.lastOrNull { it < at }) ?: return)
    }

    // --- Guardar ---
    private fun store(next: VideoProject) { project = next; saveError = VideoProjects.save(next).exceptionOrNull()?.message; if (saveError == null) VideoProjects.dropUnsaved(id) }
    fun retrySave() = store(project)
    /** [go]: hay que ir a [to] aunque los trozos sean iguales. */
    private fun put(h: VideoHistory, to: Long, go: Boolean = false) {
        if (h == project.history) return
        val old = plan; val was = bare; bare = false; PhotoExporter.edited(id); store(project.copy(history = h, updatedAt = Store.now())); val now = plan
        // Los mismos trozos a la misma hora: se cambia el aspecto sin parar ni preparar nada.
        if (!go && old != null && now != null && now.sameCuts(old)) return if (!was && now.copy(over = old.over) == old) Unit else dress(now)
        // Sin ningún trozo no hay nada que preparar, y lo de antes seguiría sonando.
        playing = false; player.pause(); at = to.coerceIn(0, last); show()
    }
    private fun dress(p: VideoPlan) { player.look(worn(p)); if (!playing) player.seek(at.coerceAtMost(last)) }
    private fun change(e: VideoEdit, to: Long, go: Boolean = false) { val was = project.edit; val n = (was.layers?.page?.items?.size ?: 0) - (e.layers?.page?.items?.size ?: 0)
        if (n > 0 && e.clips.size < was.clips.size) taken = e to n
        put(project.history.push(e), to, go) }
    /** Cómo quedó al quitar un trozo que llevaba cosas encima, y cuántas eran. */
    private var taken by mutableStateOf<Pair<VideoEdit, Int>?>(null)
    /** Cuántas cosas de encima se acaban de ir con su trozo: hasta el siguiente cambio o hasta deshacerlo. */
    val gone: Int? get() = taken?.takeIf { it.first == project.edit }?.second
    val canUndo: Boolean get() = project.history.canUndo || busy
    val canRedo: Boolean get() = project.history.canRedo
    fun undo() { settle(); put(project.history.undo(), at) }
    fun redo() { settle(); put(project.history.redo(), at) }

    // --- Recortar ---
    /** Mientras se recorta se ve el archivo entero, para enseñar justo el fotograma del borde, también al alargarlo. */
    fun trimTo(i: Int, left: Boolean, t: Long) {
        if (trim?.let { it.i != i || it.left != left } ?: busy) settle()
        val c = project.edit.clips.getOrNull(i) ?: return; val s = source(c) ?: return
        if (trim == null) {
            pause(); bare = false; trim = Trim(i, left, at, c.length)
            VideoPlan.of(VideoEdit(listOf(c.copy(from = 0, to = s.duration, speed = 1f, fadeIn = 0, fadeOut = 0))), project.sources, VIEW, like = plan)?.let { player.load(it, VideoProjects.dir(id), if (left) c.from else c.to - s.frame) }
        }
        val e = project.edit.trim(i, if (left) t else c.from, if (left) c.to else t, s); live = e
        e.clips[i].let { n -> player.seek((if (left) n.from else n.to - s.frame).coerceAtLeast(0)) }
    }
    /** Lo que se ve en la línea de tiempo mientras tanto: al recortar por la izquierda, el lado derecho se queda quieto. */
    val seen: Long get() { val t = trim; hold?.let { (i, src) -> return place(edit, i, src) }; return if (t == null || !t.left) at else t.at - (t.length - edit.clips[t.i].length) }
    /** El momento del archivo que se ve. */
    val moment: Long get() { val c = clip ?: return 0; return c.source((at - edit.start(current)).coerceIn(0, max(0, c.length - 1))).let { t -> val f = frameOf(c.file); (t / f * f).coerceIn(0, max(0, (source(c)?.duration ?: 1) - 1)) } }
    /** El momento que se dice: cuadra con lo que dura, también a medias. */
    val shown: Long get() = (if (hold != null) seen else at).coerceAtMost(edit.duration)
    private fun place(e: VideoEdit, i: Int, src: Long): Long { val c = e.clips[i]; return e.start(i) + ((src - c.from) / c.speed.toDouble()).toLong().coerceIn(0, max(0, c.length - 1)) }
    /** Lo que está a medias pasa al historial, en un solo paso. */
    fun settle() {
        val t = trim; val e = (live ?: return).let { l -> grip?.let { i -> l.dress(i) { it } } ?: l }; val h = hold; trim = null; live = null; hold = null; grip = null; ear = null; val ink = brush != null; brush = null
        // Las capas no van en el reproductor: las dibuja la pantalla.
        if (ink && e == project.edit) return
        if (t == null) return if (h == null) { if (e == project.edit) plan?.let(::dress) ?: Unit else change(e, at) } else if (e != project.edit) change(e, place(e, h.first, h.second).let { it / frame * frame }.coerceAtLeast(e.start(h.first))) else Unit
        if (e == project.edit) return show()
        change(e, if (t.left) e.start(t.i) else e.start(t.i) + e.clips[t.i].length - frame)
    }

    // --- Lo que se hace con el trozo que se ve ---
    private val here: Pair<Int, Long>? get() = project.edit.at(at)
    private fun frameOf(f: String) = project.source(f)?.frame ?: frame
    private fun cut() = project.edit.split(at, ::frameOf)
    val canSplit by derivedStateOf { !busy && project.edit.split(at) { f -> project.source(f)?.frame ?: 8_000 } != null }
    fun split() { settle(); val i = here?.first ?: return; val e = cut() ?: return; change(e, e.start(i + 1)) }
    // --- Velocidad, sonido y encuadre ---
    /** Con el dedo puesto; al soltar, [settle]. La imagen se queda quieta: lo que cambia es cuánto dura. */
    fun speedTo(v: Float) {
        if (hold == null) { settle(); pause(); val (i, into) = here ?: return; hold = i to project.edit.clips[i].source(into) }
        live = project.edit.speed(hold!!.first, v)
    }
    /** Se ve y se oye al momento, también reproduciendo. */
    fun tune(f: (VideoClip) -> VideoClip) {
        if (trim != null || hold != null || ear != null || brush != null) settle(); val i = grip ?: here?.first ?: return; bare = false; val was = live ?: project.edit; val e = was.dress(i, f); grip = i
        // El color, tal cual hasta soltar: recortado en cada paso, un tinte que pasa por cero perdería su tono.
        live = was.clips.getOrNull(i)?.let(f)?.color.let { c -> e.copy(clips = e.clips.mapIndexed { n, x -> if (n == i) x.copy(color = c) else x }) }
        planOf(e)?.let(::dress)
    }
    /** A cuánto baja lo demás mientras se habla, con el dedo puesto; al soltar, [settle]. */
    fun duckTo(v: Float) { if (trim != null || hold != null || grip != null || ear != null || brush != null) settle(); bare = false; val e = (live ?: project.edit).copy(duck = v.takeIf { it < 1f }); live = e; planOf(e)?.let(::dress) }
    /** [id] es una voz, o ya no. */
    fun voiced(id: Int, on: Boolean) { settle(); change(project.edit.hear(id) { it.copy(voice = on) }, at) }
    /** Una voz de la que aún no se sabe dónde habla. */
    val unheard by derivedStateOf { project.edit.sounds.filter { it.voice }.map { it.file }.filter { f -> project.audio(f)?.talk == null } }
    /** Voces que no se han podido leer. No se guarda: puede ser cosa de un momento. */
    var deaf by mutableStateOf(emptySet<String>())
    /** Ya se sabe dónde se habla en [file]. No es un paso: no hay nada que deshacer. */
    fun learned(file: String, talk: List<VideoTalk>) { if (project.audio(file) == null) return; store(project.copy(audios = project.audios.map { if (it.file == file) it.copy(talk = talk) else it })); if (!busy && project.edit.duck != null) plan?.let(::dress) }
    /** Mientras se graba otra toma, la de antes no se oye; con null, todo como está. */
    fun hushed(id: Int?) { planOf(if (id == null) project.edit else project.edit.hear(id) { it.copy(volume = 0f) })?.let(::dress) }
    /** Lo mismo que [tune], con el sonido elegido. */
    fun tuneSound(f: (VideoSound) -> VideoSound) { val e = hearing(false) { e, id -> e.hear(id, f) } ?: return; planOf(e)?.let(::dress) }
    /** Cuándo empieza y qué parte suena, con el dedo puesto: al soltar se prepara otra vez el vídeo, y la marca no se mueve. */
    fun moveSound(t: Long) { hearing(true) { e, id -> e.placeSound(id, t) } }
    fun trimSound(left: Boolean, t: Long) { hearing(true) { e, id -> e.soundOf(id)?.let { m -> project.audio(m.file) }?.let { e.trimSound(id, left, t, it.duration) } ?: e } }
    private fun hearing(moves: Boolean, f: (VideoEdit, Int) -> VideoEdit): VideoEdit? {
        val id = picked ?: return null; if (ear != id to moves) settle(); val was = live ?: project.edit; if (was.soundOf(id) == null) return null
        // Se compara con lo guardado, no con el paso anterior del dedo: volver al sitio lo deja como estaba.
        val e = f(was, id); val old = project.edit.soundOf(id)
        if (moves) pause(); bare = false; ear = id to moves; return e.copy(sounds = e.sounds.map { if (it.id == id && old != null) old.turned(it.copy(slope = old.slope)) else it }).also { live = it }
    }
    val canSplitSound by derivedStateOf { !busy && picked?.let { project.edit.splitSound(it, at) } != null }
    /** Se queda elegido el de la derecha. */
    fun splitSound() = another { e, id -> e.splitSound(id, at) }
    /** Una vuelta más corta no se deja repetir. */
    val canLoopSound by derivedStateOf { sound?.let { it.loops || it.to - it.from >= VideoSound.LAP } == true }
    fun loopSound(on: Boolean) = another { e, id -> e.loopSound(id, on) }
    fun lapSound(left: Boolean, t: Long) { hearing(true) { e, id -> e.soundOf(id)?.let { m -> project.audio(m.file) }?.let { e.lapSound(id, left, t, it.duration) } ?: e } }
    val canDuplicateSound by derivedStateOf { !busy && picked?.let { project.edit.duplicateSound(it) } != null }
    fun duplicateSound() = another { e, id -> e.duplicateSound(id) }
    private fun another(f: (VideoEdit, Int) -> VideoEdit?) { settle(); val was = project.edit; val e = picked?.let { f(was, it) } ?: return; val ids = was.sounds.map { it.id }; change(e, at); picked = e.sounds.firstOrNull { it.id !in ids }?.id ?: picked }
    fun removeSound() { settle(); val m = project.edit.soundOf(picked) ?: return; picked = null; change(project.edit.hush(m.id), at) }
    // --- Lo que va encima ---
    /** La página de las capas guardada y, si se les está cambiando algo, como van. */
    val sheet: DesignPage get() = plan?.let { project.edit.sheet(it) } ?: PhotoLayers.page(16, 9)
    val sketch: DesignPage? get() = if (brush == 0) plan?.let { edit.sheet(it) } else null
    /** Las que se ven ahora. Al recortar un trozo se ve su archivo entero, sin nada encima. */
    val visible by derivedStateOf { if (trim != null) emptySet() else { val t = edit.shownAt(shown.coerceAtMost(last), frame); edit.over(frame).filter { t >= it.start && t < it.start + it.length }.map { it.id }.toSet() } }
    /** Las que se ven ahora o dentro de poco: sus fotos tienen que estar abiertas antes de que aparezcan, y las demás ocuparían para nada. */
    val soon by derivedStateOf { val t = shown; edit.over(frame).filter { it.start < t + 10 * VideoTime.SECOND && it.start + it.length > t - 2 * VideoTime.SECOND }.map { it.id }.toSet() }
    /** El fotograma de la marca, que es donde aparece lo que se pone encima. */
    val spotted: Long get() = project.edit.shownAt(at.coerceAtMost(last), frame)
    /** Las capas pasan a ser las de [p], con el dedo puesto; al soltar, [settle]. Las nuevas se ven desde la marca. */
    fun ink(p: DesignPage) { if (live != null && brush != 0) settle(); val e = (live ?: project.edit).paged(p, spotted); brush = 0; live = e }
    /** Pone la foto [f], ya en la carpeta del proyecto. Su número, o null si no cabe. */
    fun bringPhoto(f: ZonePhoto, to: OverPlace): Int? { settle(); val (e, n) = to.put(project.edit, plan ?: return null, f) ?: return null; change(e, at); return n }
    fun twin(ids: Set<Int>): Set<Int> { settle(); val (e, new) = project.edit.duplicateLayers(sheet, ids); if (new.isNotEmpty()) change(e, at); return new }
    /** Cuándo se ve la capa [id] y lo que va con ella, con el dedo puesto. */
    fun moveLayer(id: Int, t: Long) = timed(id) { placeLayer(id, t) }
    fun trimLayer(id: Int, left: Boolean, t: Long) = timed(id) { trimLayer(id, left, t) }
    fun wholeLayer(id: Int) { timed(id) { wholeLayer(id) }; settle() }
    private fun timed(id: Int, f: VideoEdit.() -> VideoEdit) { if (live != null && brush != id) settle(); pause(); val e = (live ?: project.edit).f(); brush = id; live = e }
    /** La marca, dentro de lo que dura [id], para poder verla. */
    fun reveal(id: Int) { settle(); if (id !in visible) project.edit.over(frame).firstOrNull { it.id == id }?.let { seek(it.start) } }
    /** El primero suena desde el principio, como música de fondo; los demás, desde la marca. */
    val spot: VideoSpot get() = VideoSpot(if (project.edit.sounds.isEmpty()) 0 else at)
    /** Null si se ha puesto; si no, por qué, y todo queda como estaba. */
    fun bringSound(a: VideoAudio, to: VideoSpot): String? {
        settle(); val next = VideoProjects.score(project, a, to) ?: return VideoShelf.FULL; if (VideoProjects.save(next).isFailure) return VideoShelf.STUCK
        project = project.copy(audios = next.audios); put(next.history, at); picked = next.edit.sounds.firstOrNull { it.file == a.file }?.id; return null
    }
    /** Lo de este trozo, en todos. */
    fun everywhere(f: (VideoEdit, Int) -> VideoEdit) { settle(); val (i, into) = here ?: return; val src = project.edit.clips[i].source(into); val e = f(project.edit, i); change(e, place(e, i, src).let { it / frame * frame }.coerceAtLeast(e.start(i))) }
    fun shape(s: String?) { settle(); change(project.edit.copy(shape = s), at) }

    /** Quita del trozo lo que hay antes, o después, de lo que se ve. */
    fun cutAway(before: Boolean) {
        settle(); val (i, into) = here ?: return; val c = project.edit.clips[i]; val s = source(c) ?: return; val t = c.source(into) / s.frame * s.frame
        val e = project.edit.trim(i, if (before) t else c.from, if (before) c.to else t, s)
        change(e, if (before) e.start(i) else e.start(i) + e.clips[i].length - frame)
    }
    fun duplicate() { settle(); val i = here?.first ?: return; val e = project.edit.duplicate(i); change(e, e.start(i + 1)) }
    fun move(by: Int) { settle(); val (i, into) = here ?: return; val e = project.edit.move(i, i + by); if (e != project.edit) change(e, e.start(i + by) + into, go = true) }
    fun remove() { settle(); val i = here?.first ?: return; val e = project.edit.remove(i); change(e, e.start(i)) }
    /** Los que llegan van detrás del que se ve, o al final con [last]; si se le está cambiando algo, la marca no se mueve de él: el dedo sigue puesto. Cuántos han cabido; negativo si no se dejan guardar: entonces todo queda como estaba. */
    fun bring(fresh: List<VideoSource>, last: Boolean = false): Int {
        val held = if (busy) current else null; settle(); val was = project; val l = VideoProjects.fit(was, fresh); if (l.isEmpty()) return 0; val i = if (last) was.edit.clips.lastIndex else held ?: here?.first ?: -1; val next = VideoProjects.place(was, l, i)
        if (VideoProjects.save(next).isFailure) return -1
        project = was.copy(sources = next.sources); put(next.history, if (held == null) next.edit.start(i + 1) else if (was.edit.at(at)?.first == held) at else next.edit.start(held)); return l.size
    }

    /** Lo guardado, sin lo que no se ha podido guardar. */
    fun back(p: VideoProject) { trim = null; live = null; hold = null; grip = null; ear = null; brush = null; picked = null; project = p; saveError = null; at = 0; VideoProjects.dropUnsaved(id); show() }
    fun release() { playing = false; player.release() }

    companion object { /** La vista no necesita más: se coloca todo igual que al exportar. */ const val VIEW = 1920 }
}

/** «Trozo 2 de 5, por 0:03,2 de 0:15,0», para VoiceOver. */
internal fun VideoDesk.spoken(): String = if (edit.clips.isEmpty()) "Sin vídeos" else "Trozo ${current + 1} de ${edit.clips.size}. Va por ${VideoTime.spoken(shown)} de ${VideoTime.spoken(edit.duration)}"
