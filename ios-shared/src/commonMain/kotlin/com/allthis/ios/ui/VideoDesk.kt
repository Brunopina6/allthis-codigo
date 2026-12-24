package com.allthis.ios.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.allthis.ios.data.PhotoExporter
import com.allthis.ios.data.Store
import com.allthis.ios.data.VideoClip
import com.allthis.ios.data.VideoEdit
import com.allthis.ios.data.VideoHistory
import com.allthis.ios.data.VideoPlan
import com.allthis.ios.data.VideoProject
import com.allthis.ios.data.VideoProjects
import com.allthis.ios.data.VideoSource
import com.allthis.ios.data.VideoTime
import com.allthis.ios.data.videoPlayer
import kotlin.math.max

/** El montaje abierto: lo que se ve, por dónde va y lo que se le hace. Todo en el hilo de la interfaz. */
@Stable
internal class VideoDesk(first: VideoProject, error: String?) {
    /** Recortando el trozo [i] por la izquierda o por la derecha; [at] y [length], como estaban al empezar. */
    data class Trim(val i: Int, val left: Boolean, val at: Long, val length: Long)

    var project by mutableStateOf(first); private set
    var trim by mutableStateOf<Trim?>(null); private set
    private var live by mutableStateOf<VideoEdit?>(null)
    /** Por dónde va, en el resultado. */
    var at by mutableStateOf(0L); private set
    var playing by mutableStateOf(false); private set
    var saveError by mutableStateOf(error); private set
    var viewError by mutableStateOf<String?>(null); private set
    val id = first.id
    val edit: VideoEdit get() = live ?: project.edit
    val plan by derivedStateOf { VideoPlan.of(project.edit, project.sources, VIEW) }
    val frame: Long get() = plan?.frame ?: 8_000
    private val last: Long get() = max(0, project.edit.duration - frame)
    /** Más allá no hay fotograma. */
    val end: Long get() = last
    /** El trozo que se ve: es siempre con el que se trabaja. */
    val current by derivedStateOf { trim?.i ?: edit.at(at)?.first ?: -1 }
    val clip: VideoClip? get() = edit.clips.getOrNull(current)
    fun source(c: VideoClip): VideoSource? = project.source(c.file)

    val player = videoPlayer({ t -> if (playing) at = t.coerceIn(0, project.edit.duration) }, { playing = false; if (project.edit.duration - at < VideoTime.SECOND / 4) at = last }, { playing = false; viewError = it })
    init { show() }

    private fun show() { viewError = null; plan?.let { player.load(it, VideoProjects.dir(id), at.coerceIn(0, last)) } }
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
    private fun put(h: VideoHistory, to: Long) {
        if (h == project.history) return
        // Sin ningún trozo no hay nada que preparar, y lo de antes seguiría sonando.
        playing = false; player.pause(); PhotoExporter.edited(id); store(project.copy(history = h, updatedAt = Store.now())); at = to.coerceIn(0, last); show()
    }
    private fun change(e: VideoEdit, to: Long) = put(project.history.push(e), to)
    val canUndo: Boolean get() = project.history.canUndo || trim != null
    val canRedo: Boolean get() = project.history.canRedo
    fun undo() { settle(); put(project.history.undo(), at) }
    fun redo() { settle(); put(project.history.redo(), at) }

    // --- Recortar ---
    /** Mientras se recorta se ve el archivo entero, para enseñar justo el fotograma del borde, también al alargarlo. */
    fun trimTo(i: Int, left: Boolean, t: Long) {
        if (trim?.let { it.i != i || it.left != left } == true) settle()
        val c = project.edit.clips.getOrNull(i) ?: return; val s = source(c) ?: return
        if (trim == null) {
            pause(); trim = Trim(i, left, at, c.length)
            VideoPlan.of(VideoEdit(listOf(VideoClip(1, c.file, 0, s.duration))), project.sources, VIEW)?.let { player.load(it, VideoProjects.dir(id), if (left) c.from else c.to - s.frame) }
        }
        val e = project.edit.trim(i, if (left) t else c.from, if (left) c.to else t, s); live = e
        e.clips[i].let { n -> player.seek((if (left) n.from else n.to - s.frame).coerceAtLeast(0)) }
    }
    /** Lo que se ve en la línea de tiempo mientras tanto: al recortar por la izquierda, el lado derecho se queda quieto. */
    val seen: Long get() { val t = trim; return if (t == null || !t.left) at else t.at - (t.length - edit.clips[t.i].length) }
    /** Lo recortado pasa al historial. */
    fun settle() {
        val t = trim ?: return; val e = live; trim = null; live = null
        if (e == null || e == project.edit) return show()
        change(e, if (t.left) e.start(t.i) else e.start(t.i) + e.clips[t.i].length - frame)
    }

    // --- Lo que se hace con el trozo que se ve ---
    private val here: Pair<Int, Long>? get() = project.edit.at(at)
    private fun frameOf(f: String) = project.source(f)?.frame ?: frame
    private fun cut() = project.edit.split(at, ::frameOf)
    val canSplit by derivedStateOf { trim == null && project.edit.split(at) { f -> project.source(f)?.frame ?: 8_000 } != null }
    fun split() { settle(); val i = here?.first ?: return; val e = cut() ?: return; change(e, e.start(i + 1)) }
    /** Quita del trozo lo que hay antes, o después, de lo que se ve. */
    fun cutAway(before: Boolean) {
        settle(); val (i, into) = here ?: return; val c = project.edit.clips[i]; val s = source(c) ?: return; val t = c.source(into) / s.frame * s.frame
        val e = project.edit.trim(i, if (before) t else c.from, if (before) c.to else t, s)
        change(e, if (before) e.start(i) else e.start(i) + e.clips[i].length - frame)
    }
    fun duplicate() { settle(); val i = here?.first ?: return; val e = project.edit.duplicate(i); change(e, e.start(i + 1)) }
    fun move(by: Int) { settle(); val (i, into) = here ?: return; val e = project.edit.move(i, i + by); if (e != project.edit) change(e, e.start(i + by) + into) }
    fun remove() { settle(); val i = here?.first ?: return; val e = project.edit.remove(i); change(e, e.start(i)) }
    /** Los que llegan van detrás del que se ve. Cuántos han cabido; negativo si no se dejan guardar: entonces todo queda como estaba. */
    fun bring(fresh: List<VideoSource>): Int {
        settle(); val was = project; val l = VideoProjects.fit(was, fresh); if (l.isEmpty()) return 0; val i = here?.first ?: -1; val next = VideoProjects.place(was, l, i)
        if (VideoProjects.save(next).isFailure) return -1
        project = was.copy(sources = next.sources); put(next.history, next.edit.start(i + 1)); return l.size
    }

    /** Lo guardado, sin lo que no se ha podido guardar. */
    fun back(p: VideoProject) { trim = null; live = null; project = p; saveError = null; at = 0; VideoProjects.dropUnsaved(id); show() }
    fun release() { playing = false; player.release() }

    companion object { /** La vista no necesita más: se coloca todo igual que al exportar. */ const val VIEW = 1920 }
}

/** «Trozo 2 de 5, por 0:03,2 de 0:15,0», para VoiceOver. */
internal fun VideoDesk.spoken(): String = if (edit.clips.isEmpty()) "Sin vídeos" else "Trozo ${current + 1} de ${edit.clips.size}. Va por ${VideoTime.spoken(at)} de ${VideoTime.spoken(edit.duration)}"
