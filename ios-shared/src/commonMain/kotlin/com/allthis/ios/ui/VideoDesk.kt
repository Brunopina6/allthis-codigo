package com.allthis.ios.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.allthis.ios.data.DesignItem
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.GoneItem
import com.allthis.ios.data.ItemStep
import com.allthis.ios.data.VideoPast
import com.allthis.ios.data.backLayer
import com.allthis.ios.data.bringLayer
import com.allthis.ios.data.PhotoExporter
import com.allthis.ios.data.PhotoLayers
import com.allthis.ios.data.Store
import com.allthis.ios.data.VideoAudio
import com.allthis.ios.data.VideoClip
import com.allthis.ios.data.VideoEdit
import com.allthis.ios.data.VideoHistory
import com.allthis.ios.data.VideoPlan
import com.allthis.ios.data.VideoPlayer
import com.allthis.ios.data.VideoProject
import com.allthis.ios.data.VideoProjects
import com.allthis.ios.data.VideoSound
import com.allthis.ios.data.VideoShelf
import com.allthis.ios.data.VideoSource
import com.allthis.ios.data.VideoSpot
import com.allthis.ios.data.VideoTalk
import com.allthis.ios.data.VideoTime
import com.allthis.ios.data.VideoTop
import com.allthis.ios.data.box
import com.allthis.ios.data.dressTop
import com.allthis.ios.data.duplicateTop
import com.allthis.ios.data.liftTop
import com.allthis.ios.data.placeTop
import com.allthis.ios.data.removeTop
import com.allthis.ios.data.setTop
import com.allthis.ios.data.speedTop
import com.allthis.ios.data.splitTop
import com.allthis.ios.data.top
import com.allthis.ios.data.trimTop
import com.allthis.ios.data.duplicateLayers
import com.allthis.ios.data.duplicateSound
import com.allthis.ios.data.endOf
import com.allthis.ios.data.hear
import com.allthis.ios.data.hush
import com.allthis.ios.data.lapSound
import com.allthis.ios.data.Levelled
import com.allthis.ios.data.VideoLevel
import com.allthis.ios.data.VideoLift
import com.allthis.ios.data.VideoBeat
import com.allthis.ios.data.closeBeats
import com.allthis.ios.data.pullBeat
import com.allthis.ios.data.beatTimes
import com.allthis.ios.data.fileAt
import com.allthis.ios.data.files
import com.allthis.ios.data.slideBeats
import com.allthis.ios.data.toBeats
import com.allthis.ios.data.withBeat
import com.allthis.ios.data.VideoEq
import com.allthis.ios.data.liftOf
import com.allthis.ios.data.loopSound
import com.allthis.ios.data.OverPlace
import com.allthis.ios.data.ZonePhoto
import com.allthis.ios.data.over
import com.allthis.ios.data.LayerStep
import com.allthis.ios.data.MotionPart
import com.allthis.ios.data.VideoKey
import com.allthis.ios.data.keyAt
import com.allthis.ios.data.keyFrom
import com.allthis.ios.data.keyOn
import com.allthis.ios.data.keySpot
import com.allthis.ios.data.keyed
import com.allthis.ios.data.unkeyed
import com.allthis.ios.data.VideoMotion
import com.allthis.ios.data.animateLayer
import com.allthis.ios.data.motionAll
import com.allthis.ios.data.moves
import com.allthis.ios.data.step
import com.allthis.ios.data.ShownCaption
import com.allthis.ios.data.CaptionStyle
import com.allthis.ios.data.SubtitleCue
import com.allthis.ios.data.Subtitles
import com.allthis.ios.data.VideoCaptions
import com.allthis.ios.data.addCaption
import com.allthis.ios.data.captionEnd
import com.allthis.ios.data.captionLayer
import com.allthis.ios.data.halveCaption
import com.allthis.ios.data.joinCaption
import com.allthis.ios.data.placeCaption
import com.allthis.ios.data.removeCaption
import com.allthis.ios.data.sayCaption
import com.allthis.ios.data.styleCaptions
import com.allthis.ios.data.trimCaption
import com.allthis.ios.data.withCues
import com.allthis.ios.data.wordGap
import com.allthis.ios.data.captionOver
import com.allthis.ios.data.paged
import com.allthis.ios.data.placeLayer
import com.allthis.ios.data.placeSound
import com.allthis.ios.data.sheet
import com.allthis.ios.data.soundOf
import com.allthis.ios.data.splitSound
import com.allthis.ios.data.crowd
import com.allthis.ios.data.framed
import com.allthis.ios.data.shownAt
import com.allthis.ios.data.startOf
import com.allthis.ios.data.trimLayer
import com.allthis.ios.data.trimSound
import com.allthis.ios.data.VideoPass
import com.allthis.ios.data.nearCut
import com.allthis.ios.data.passed
import com.allthis.ios.data.passedAll
import com.allthis.ios.data.videoPlayer
import com.allthis.ios.data.wholeLayer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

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
    /** Lo que está a medias es de este vídeo de encima y, con true, cambia cuándo se ve. */
    private var lift: Pair<Int, Boolean>? = null
    /** Se está cambiando cuándo se ve un vídeo de encima, y no otra cosa. */
    val lifting: Boolean get() = lift?.second == true
    /** El vídeo de encima con el que se trabaja, que puede haberse ido al deshacer. */
    var raised by mutableStateOf<Int?>(null); private set
    val top: VideoTop? get() = edit.top(raised)
    fun raise(id: Int?) { if (id == raised) return; settle(); raised = id; jam = false }
    /** Lo último que se ha querido hacer juntaría demasiados a la vez, y se ha quedado como estaba. */
    var jam by mutableStateOf(false); private set
    /** Se está cambiando cuándo se ve una capa, y no otra cosa. */
    val timing: Boolean get() = brush.let { it != null && it > 0 && it < captionLayer(0) }
    /** Se está cambiando cuándo se ve un subtítulo, y no otra cosa. */
    val captioning: Boolean get() = brush.let { it != null && it > captionLayer(0) }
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

    /** Al reproducir se ha visto que el ecualizador no se puede poner a algo. */
    var untoned by mutableStateOf(false); private set
    val player: VideoPlayer = videoPlayer({ t -> if (playing) { at = t.coerceIn(0, project.edit.duration); untoned = heedTone(); tick?.invoke(t) } }, { playing = false; if (project.edit.duration - at < VideoTime.SECOND / 4) at = last }, { playing = false; viewError = it })
    /** Quien necesita saber por dónde va justo cuando el reproductor lo dice: la voz que se graba. */
    var tick: ((Long) -> Unit)? = null
    init { show() }

    private fun heedTone() = player.untoned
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
    private fun dress(p: VideoPlan) { player.look(worn(p)); untoned = player.untoned; if (!playing) player.seek(at.coerceAtMost(last)) }
    private fun change(e: VideoEdit, to: Long, go: Boolean = false) { val was = project.edit; val n = (was.layers?.page?.items?.size ?: 0) - (e.layers?.page?.items?.size ?: 0) + was.tops.size - e.tops.size + (was.captions?.lines?.size ?: 0) - (e.captions?.lines?.size ?: 0); jam = false
        if (n > 0 && e.clips.size < was.clips.size) taken = e to n
        put(project.history.push(e), to, go) }
    /** Cómo quedó al quitar un trozo que llevaba cosas encima, y cuántas eran. */
    private var taken by mutableStateOf<Pair<VideoEdit, Int>?>(null)
    /** Cuántas cosas de encima se acaban de ir con su trozo: hasta el siguiente cambio o hasta deshacerlo. */
    val gone: Int? get() = taken?.takeIf { it.first == project.edit }?.second
    val canUndo: Boolean get() = project.history.canUndo || busy
    val canRedo: Boolean get() = project.history.canRedo
    fun undo() { settle(); jam = false; put(project.history.undo(), at); if (caption == null) phrase = null }
    fun redo() { settle(); jam = false; put(project.history.redo(), at); if (caption == null) phrase = null }

    // --- Recortar ---
    /** Mientras se recorta se ve el archivo entero, para enseñar justo el fotograma del borde, también al alargarlo. */
    fun trimTo(i: Int, left: Boolean, t: Long) {
        if (trim?.let { it.i != i || it.left != left } ?: busy) settle()
        val c = project.edit.clips.getOrNull(i) ?: return; val s = source(c) ?: return
        if (trim == null) {
            pause(); bare = false; trim = Trim(i, left, at, c.length)
            VideoPlan.of(VideoEdit(listOf(c.copy(from = 0, to = s.duration, speed = 1f, fadeIn = 0, fadeOut = 0, fx = null))), project.sources, VIEW, like = plan)?.let { player.load(it, VideoProjects.dir(id), if (left) c.from else c.to - s.frame) }
        }
        val e = project.edit.trim(i, if (left) t else c.from, if (left) c.to else t, s); live = e
        e.clips[i].let { n -> player.seek((if (left) n.from else n.to - s.frame).coerceAtLeast(0)) }
    }
    /** Lo que se ve en la línea de tiempo mientras tanto: al recortar por la izquierda, el lado derecho se queda quieto. */
    val seen: Long get() { val t = trim; hold?.let { (i, src) -> return place(edit, i, src) }; return if (t == null || !t.left) at else t.at - (t.length - edit.clips[t.i].length) + edit.start(t.i) - project.edit.start(t.i) }
    /** El momento del archivo que se ve. */
    val moment: Long get() { val c = clip ?: return 0; return c.source((at - edit.start(current)).coerceIn(0, max(0, c.length - 1))).let { t -> val f = frameOf(c.file); (t / f * f).coerceIn(0, max(0, (source(c)?.duration ?: 1) - 1)) } }
    /** El momento que se dice: cuadra con lo que dura, también a medias. */
    val shown: Long get() = (if (hold != null) seen else at).coerceAtMost(edit.duration)
    private fun place(e: VideoEdit, i: Int, src: Long): Long { val c = e.clips[i]; return e.start(i) + ((src - c.from) / c.speed.toDouble()).toLong().coerceIn(0, max(0, e.alone(i) - 1)) }
    /** Lo que está a medias pasa al historial, en un solo paso. */
    fun settle() {
        val told = jam && lifting; val t = trim; val e = (live ?: return).let { l -> grip?.let { i -> l.dress(i) { it } } ?: l }.let { l -> lift?.let { (id, _) -> l.setTop(id) { it }.dressTop(id) { it } } ?: l }; val h = hold; trim = null; live = null; hold = null; grip = null; ear = null; lift = null; val ink = brush != null; brush = null
        // Las capas no van en el reproductor: las dibuja la pantalla.
        if (ink && e == project.edit) return
        if (t == null) return if (h == null) { if (e == project.edit) plan?.let(::dress) ?: Unit else { change(e, at); jam = told } } else if (e != project.edit) change(e, place(e, h.first, h.second).let { it / frame * frame }.coerceAtLeast(e.start(h.first))) else Unit
        if (e == project.edit) return show()
        change(e, if (t.left) e.start(t.i) else e.start(t.i) + max(0, e.alone(t.i) - frame))
    }

    // --- Lo que se hace con el trozo que se ve ---
    private val here: Pair<Int, Long>? get() = project.edit.at(at)
    private fun frameOf(f: String) = project.source(f)?.frame ?: frame
    private fun cut() = project.edit.split(at, ::frameOf)
    val canSplit by derivedStateOf { !busy && project.edit.split(at) { f -> project.source(f)?.frame ?: 8_000 } != null }
    /** Quitar lo de antes o lo de después se puede en más sitios que dividir. */
    val canCut by derivedStateOf { !busy && project.edit.halved(at) { f -> project.source(f)?.frame ?: 8_000 } != null }
    fun split() { settle(); val i = here?.first ?: return; val e = cut() ?: return; change(e, e.start(i + 1)) }
    // --- Velocidad, sonido y encuadre ---
    /** Con el dedo puesto; al soltar, [settle]. La imagen se queda quieta: lo que cambia es cuánto dura. */
    fun speedTo(v: Float) {
        if (hold == null) { settle(); pause(); val (i, into) = here ?: return; hold = i to project.edit.clips[i].source(into) }
        live = project.edit.speed(hold!!.first, v)
    }
    /** Se ve y se oye al momento, también reproduciendo. */
    fun tune(f: (VideoClip) -> VideoClip) = tune(null, f)
    /** El trozo [own], aunque se vea ya el siguiente. */
    private fun tune(own: Int?, f: (VideoClip) -> VideoClip) {
        if (trim != null || hold != null || ear != null || brush != null || lift != null || own != null && grip != null && grip != own) settle(); val i = grip ?: own ?: here?.first ?: return; bare = false; val was = live ?: project.edit; val e = was.dress(i, f); grip = i
        // El color, tal cual hasta soltar: recortado en cada paso, un tinte que pasa por cero perdería su tono.
        live = was.clips.getOrNull(i)?.let(f)?.color.let { c -> e.copy(clips = e.clips.mapIndexed { n, x -> if (n == i) x.copy(color = c) else x }) }
        planOf(e)?.let(::dress)
    }
    /** A cuánto baja lo demás mientras se habla, con el dedo puesto; al soltar, [settle]. */
    fun duckTo(v: Float) { if (trim != null || hold != null || grip != null || ear != null || brush != null || lift != null) settle(); bare = false; val e = (live ?: project.edit).copy(duck = v.takeIf { it < 1f }); live = e; planOf(e)?.let(::dress) }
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
    val canLoopSound by derivedStateOf { sound?.let { it.loops || it.levels.isEmpty() && it.to - it.from >= VideoSound.LAP } == true }
    fun loopSound(on: Boolean) = another { e, id -> e.loopSound(id, on) }
    fun lapSound(left: Boolean, t: Long) { hearing(true) { e, id -> e.soundOf(id)?.let { m -> project.audio(m.file) }?.let { e.lapSound(id, left, t, it.duration) } ?: e } }
    val canDuplicateSound by derivedStateOf { !busy && picked?.let { project.edit.duplicateSound(it) } != null }
    fun duplicateSound() = another { e, id -> e.duplicateSound(id) }
    private fun another(f: (VideoEdit, Int) -> VideoEdit?) { settle(); val was = project.edit; val e = picked?.let { f(was, it) } ?: return; val ids = was.sounds.map { it.id }; change(e, at); picked = e.sounds.firstOrNull { it.id !in ids }?.id ?: picked }
    fun removeSound() { settle(); val m = project.edit.soundOf(picked) ?: return; picked = null; change(project.edit.hush(m.id), at) }
    // --- Puntos de volumen ---
    private var kept by mutableStateOf<Int?>(null)
    /** El trozo de los puntos: el que se ve, pero donde se cruzan dos sigue siendo el que era. Si no, ir a un punto del que sale llevaría al que entra. */
    val tuned: Int get() = edit.index(kept).takeIf { it >= 0 && at >= edit.start(it) && at < edit.start(it) + edit.clips[it].length } ?: current
    /** Con el panel a la vista se recuerda de qué trozo son; al cerrarlo, no. */
    fun keep(on: Boolean) { kept = if (on) edit.clips.getOrNull(tuned)?.id else null }
    /** Dónde suena eso y con qué puntos; null si no suena nada. */
    fun levelled(of: LevelOf): Levelled? = when (of) {
        LevelOf.SOUND -> sound?.let { Levelled(it.start, it.length(edit.duration), it.from, 1f, it.volume, it.levels) }
        LevelOf.CLIP -> edit.clips.getOrNull(tuned)?.takeIf { source(it)?.sound == true }?.let { Levelled(edit.start(tuned), it.length, it.from, it.speed, it.volume, it.levels) }
        LevelOf.TOP -> top?.takeIf { source(it.clip)?.sound == true }?.let { t -> val (a, b) = edit.framed(edit.startOf(t), edit.endOf(t), frame); Levelled(a, min(t.clip.length, b - a), t.clip.from, t.clip.speed, t.clip.volume, t.clip.levels) }
    }
    private fun relevel(of: LevelOf, f: (List<VideoLevel>) -> List<VideoLevel>) = when (of) { LevelOf.SOUND -> tuneSound { it.copy(levels = f(it.levels)) }; LevelOf.CLIP -> tune(tuned) { it.copy(levels = f(it.levels)) }; LevelOf.TOP -> dressTop { it.copy(levels = f(it.levels)) } }
    /** Donde va el vídeo suena a [v]: cambia el punto que hay, o pone uno. Al soltar, [settle]. */
    fun level(of: LevelOf, v: Float) { pause(); val q = levelled(of) ?: return; val own = q.on(at, frame); val t = own?.at ?: q.file(at) ?: return; val full = own == null && q.levels.size >= VideoLevel.MOST; val some = q.useful; if (full && some.size >= VideoLevel.MOST) return
        // Llenos, pero con puntos en lo recortado que aquí no cambian nada: dejan sitio.
        relevel(of) { l -> ((if (full) some else l).filter { it.at != t } + VideoLevel(t, v)).sortedBy { it.at } } }
    // --- Marcas de ritmo ---
    /** Cuándo suenan las del audio elegido. */
    val beats: List<Long> by derivedStateOf { sound?.beatTimes(edit.duration).orEmpty() }
    /** El fotograma en el que cae una marca: ahí se va, y ahí se puede quitar. */
    private fun still(t: Long) = snap((t.toDouble() / frame).roundToLong() * frame)
    private val stops by derivedStateOf { beats.map(::still).distinct() }
    val beatBefore: Long? get() { val t = still(at); return stops.lastOrNull { it < t } }
    val beatAfter: Long? get() { val t = still(at); return stops.firstOrNull { it > t } }
    /** La marca donde va el vídeo, en el tiempo del archivo. Un corte puede caer entre dos fotogramas: cuenta el más cercano, como para ella. */
    val beatHere: Long? get() { val m = sound ?: return null; val t = still(at); return m.beatTimes(edit.duration, t - 2 * frame, t + 2 * frame).filter { still(it) == t }.minByOrNull { abs(it - at) }?.let { m.fileAt(it, edit.duration) } }
    /** Cuántas hay tan cerca que serían el mismo golpe: si es una, en vez de poner otra se trae esa. */
    val beatsClose: Int get() { val m = sound ?: return 0; return m.fileAt(at, edit.duration)?.let(m::closeBeats) ?: 0 }
    val canBeat: Boolean get() = sound?.let { it.fileAt(at, edit.duration) != null && (it.beats.size < VideoBeat.MOST || !playing && beatsClose > 0) } == true
    /** Una marca donde va el vídeo. Reproduciendo no se para, y todas las de una vez son un solo paso: se guardan al llamar a [settle]. Dice si se ha puesto. */
    fun beat(): Boolean { if (bare) compare(false); val was = sound ?: return false; val f = was.fileAt((if (playing) player.now else null)?.coerceIn(0, project.edit.duration) ?: at, edit.duration) ?: return false; val n = if (playing) was.withBeat(f) else was.pullBeat(f).withBeat(f); if (n == was) return false
        hearing(false) { e, id -> e.hear(id) { n } }; if (!playing) settle(); return true }
    private fun rebeat(f: (VideoSound) -> VideoSound) { settle(); picked?.let { id -> change(project.edit.hear(id, f), at) } }
    /** Quita la marca donde va el vídeo, o [all]. */
    fun unbeat(all: Boolean = false) { val own = beatHere; rebeat { it.copy(beats = if (all) emptyList() else it.beats - setOfNotNull(own)) } }
    /** Todas, [n] fotogramas más tarde; con menos, antes. */
    fun slideBeats(n: Int) { val f = frame; rebeat { it.slideBeats(n * f) } }
    /** A la marca anterior o a la siguiente, al fotograma en el que cae. */
    fun toBeat(next: Boolean) { settle(); pause(); seek((if (next) beatAfter else beatBefore) ?: return) }
    /** Lleva los cortes a las marcas del audio elegido, y dice cuántos han quedado en una. */
    fun cutsToBeats(): String { settle(); val r = project.edit.toBeats(picked) { source(it) }; change(r.edit, at); return if (r.moved == 0) "Ningún corte puede llegar a una marca. No ha cambiado nada." else if (r.moved == r.cuts) (if (r.cuts == 1) "El corte ya cae en una marca." else "Los ${r.cuts} cortes ya caen en una marca.") else "${r.moved} de ${r.cuts} cortes caen en una marca. Los demás no pueden llegar a ninguna." }
    // --- Ecualizador ---
    fun toned(of: LevelOf): VideoEq = when (of) { LevelOf.SOUND -> sound?.tone; LevelOf.CLIP -> edit.clips.getOrNull(tuned)?.tone; LevelOf.TOP -> top?.clip?.tone } ?: VideoEq()
    /** Se oye al momento; al soltar, [settle]. */
    fun tone(of: LevelOf, f: (VideoEq) -> VideoEq) = if (toned(of).let { f(it) == it }) Unit else when (of) { LevelOf.SOUND -> tuneSound { it.copy(tone = f(it.tone ?: VideoEq())) }; LevelOf.CLIP -> tune(tuned) { it.copy(tone = f(it.tone ?: VideoEq())) }; LevelOf.TOP -> dressTop { it.copy(tone = f(it.tone ?: VideoEq())) } }
    /** Quita el punto donde va el vídeo, o [all]. */
    fun unlevel(of: LevelOf, all: Boolean = false) { settle(); pause(); val own = levelled(of)?.on(at, frame); relevel(of) { l -> if (all) emptyList() else l - setOfNotNull(own) }; settle() }
    // --- Transiciones ---
    /** El trozo que entra en el corte con el que se trabaja, que puede haberse ido al deshacer. */
    private var seam by mutableStateOf<Int?>(null)
    /** El puesto de ese trozo: el elegido o, si no, el del corte más cercano a la marca. Null si no hay cortes. */
    val joint: Int? get() = edit.index(seam).takeIf { it > 0 } ?: edit.nearCut(at)
    /** Se trabaja con el corte por el que entra el trozo [i]; sin decir cuál, el más cercano a la marca. */
    fun join(i: Int? = null) { settle(); val n = i ?: project.edit.nearCut(at); seam = project.edit.clips.getOrNull(n ?: 0)?.id; showJoint() }
    /** La marca, en mitad de la transición o en el corte. */
    fun showJoint() { val i = joint ?: return; val e = project.edit; seek(snap(e.start(i) + e.laps[i] / 2).coerceAtLeast(e.start(i))) }
    fun passTo(p: VideoPass?) { settle(); val i = joint ?: return; seam = project.edit.clips[i].id; change(project.edit.passed(i, p), at); showJoint() }
    fun passEverywhere(p: VideoPass?) { settle(); val i = joint ?: return; seam = project.edit.clips[i].id; change(project.edit.passedAll(p), at); showJoint() }
    /** Lo que dura, con el dedo puesto; al soltar, [settle]. */
    fun stretch(t: Long) { if (live != null && brush != SEAM) settle(); pause(); val i = joint ?: return; val c = project.edit.clips[i]; val p = c.pass ?: return; seam = c.id; brush = SEAM; live = project.edit.passed(i, p.copy(length = t)) }
    /** La reproduce desde un poco antes. Quien lo pide la para. */
    fun watchJoint() { settle(); val i = joint ?: return; seam = project.edit.clips[i].id; seek(snap(project.edit.start(i) - AROUND)); toggle() }
    /** Reproduce el trozo que se ve, para ver su efecto: desde la marca o, si queda poco, desde algo antes. Devuelve dónde parar y a dónde volver, sin salir del trozo. */
    fun watchClip(): Pair<Long, Long>? { settle(); val i = here?.first ?: return null; val e = project.edit; val back = at; val from = e.start(i); val end = min(from + e.alone(i), last) - 2 * frame; if (end <= from) return null
        val s = VideoTime.SECOND; seek(snap(if (end - at >= s * 3 / 2) at else (end - 3 * s).coerceIn(from, max(from, end - frame)))); toggle(); return end to back }
    // --- Los vídeos de encima ---
    /** Los que se ven ahora, de atrás hacia delante. */
    val above: List<VideoTop> get() = if (trim != null) emptyList() else { val t = edit.shownAt(shown.coerceAtMost(last), frame); edit.tops.filter { val (a, b) = edit.framed(edit.startOf(it), edit.endOf(it), frame); t in a until b } }
    /** Lo que mide [t] en la vista, sin girar. */
    fun sizeOf(t: VideoTop): Pair<Float, Float>? { val p = plan ?: return null; val s = project.source(t.clip.file) ?: return null; return t.box(s, p.width, p.height) }
    /** Cambia el elegido con el dedo puesto; se ve y se oye al momento. Al soltar, [settle]. */
    fun tuneTop(f: (VideoTop) -> VideoTop) = topped { e, id -> e.setTop(id, f) }
    /** Un cuarto a la derecha, o en espejo, de una vez: la máscara sigue en lo mismo que tapaba. */
    fun turnTop() { topped { e, id -> e.dressTop(id) { it.copy(turns = it.turns + if (it.flip) 3 else 1) }.setTop(id) { it.copy(mask = it.mask?.quarter()) } }; settle() }
    fun mirrorTop() { topped { e, id -> e.dressTop(id) { it.copy(flip = !it.flip) }.setTop(id) { it.copy(mask = it.mask?.mirrored()) } }; settle() }
    fun dressTop(f: (VideoClip) -> VideoClip) = topped { e, id -> val c = e.top(id)?.clip?.let(f)?.color; val n = e.dressTop(id, f)
        // Como en [tune]: el color, tal cual hasta soltar.
        n.copy(tops = n.tops.map { if (it.id == id) it.copy(clip = it.clip.copy(color = c)) else it }) }
    private fun topped(f: (VideoEdit, Int) -> VideoEdit) { val id = raised ?: return; if (lift != id to false) settle(); val was = live ?: project.edit; if (was.top(id) == null) return
        bare = false; lift = id to false; val e = f(was, id); live = e; planOf(e)?.let(::dress) }
    /** Cuándo se ve o cuánto dura, con el dedo puesto. Se cuenta siempre desde lo guardado: volver al sitio lo deja como estaba. */
    fun moveTop(t: Long) = retime { e, id -> e.placeTop(id, t) }
    fun trimTop(left: Boolean, t: Long) = retime { e, id -> e.top(id)?.let { project.source(it.clip.file) }?.let { e.trimTop(id, left, t, it) } }
    fun speedTop(v: Float) = retime { e, id -> e.speedTop(id, v) }
    private fun retime(f: (VideoEdit, Int) -> VideoEdit?) { val id = raised ?: return; if (lift != id to true) settle(); if (project.edit.top(id) == null) return
        pause(); bare = false; lift = id to true; val e = f(project.edit, id); jam = e == null; if (e != null) live = e else if (live == null) live = project.edit }
    val canSplitTop by derivedStateOf { !busy && project.edit.top(raised)?.let { project.edit.splitTop(it.id, at, frameOf(it.clip.file)) } != null }
    fun splitTop() = moreTops { e, t -> e.splitTop(t.id, at, frameOf(t.clip.file)) }
    val canDuplicateTop by derivedStateOf { !busy && raised?.let { project.edit.duplicateTop(it) } != null }
    fun duplicateTop() = moreTops { e, t -> e.duplicateTop(t.id) }
    /** Se queda elegido el nuevo. */
    private fun moreTops(f: (VideoEdit, VideoTop) -> VideoEdit?) { settle(); val was = project.edit; val e = was.top(raised)?.let { f(was, it) } ?: return; val ids = was.tops.map { it.id }; change(e, at); raised = e.tops.firstOrNull { it.id !in ids }?.id ?: raised }
    fun removeTop() { settle(); val t = project.edit.top(raised) ?: return; raised = null; change(project.edit.removeTop(t.id), at) }
    fun liftTop(up: Boolean) { settle(); change(project.edit.liftTop(raised ?: return, up), at) }
    /** La marca, dentro de lo que dura [id], para poder verlo. */
    fun revealTop(id: Int) { settle(); val t = project.edit.top(id) ?: return; val e = project.edit; if (above.none { it.id == id }) seek(e.framed(e.startOf(t), e.endOf(t), frame).first) }
    /** Null si se ha puesto; si no, por qué, y todo queda como estaba. No cambia lo elegido: puede que se esté con otra cosa. */
    fun bringTop(s: VideoSource, t: Long): String? { settle(); val next = VideoProjects.lay(project, s, t) ?: return VideoShelf.full(project.edit); if (VideoProjects.save(next).isFailure) return VideoShelf.STUCK.replace("el audio", "el vídeo")
        project = project.copy(sources = next.sources); put(next.history, at); return null }
    /** Otro vídeo en el lugar del trozo [clip]. Null si se ha puesto; si no, por qué, y todo queda como estaba. */
    fun bringSwap(s: VideoSource, clip: VideoClip): String? { settle(); val next = VideoProjects.swap(project, s, clip) ?: return VideoShelf.NOT_THERE; if (VideoProjects.save(next).isFailure) return VideoShelf.STUCK.replace("el audio", "el vídeo")
        project = project.copy(sources = next.sources); val i = next.edit.index(clip.id); put(next.history, if (i == current) next.edit.start(i) else at); return null }
    /** El último que se ha traído. */
    fun raiseNew() = raise(project.edit.tops.maxOfOrNull { it.id })
    /** Cuántos se juntan, si son más de los que se dejan poner: al quitar o mover un trozo de abajo pueden acercarse. */
    val pile: Int? by derivedStateOf { project.edit.crowd.takeIf { it > VideoTop.TOGETHER } }
    fun calm() { jam = false }
    // --- Lo que va encima ---
    /** La página de las capas guardada y, si se les está cambiando algo, como van. */
    val sheet: DesignPage get() = plan?.let { project.edit.sheet(it) } ?: PhotoLayers.page(16, 9)
    val sketch: DesignPage? get() = if (brush == 0) plan?.let { edit.sheet(it) } else null
    /** Las que se ven ahora. Al recortar un trozo se ve su archivo entero, sin nada encima. */
    val visible by derivedStateOf { if (trim != null) emptySet() else { val t = edit.shownAt(shown.coerceAtMost(last), frame); overs.filter { t >= it.start && t < it.start + it.length }.map { it.id }.toSet() } }
    private val overs by derivedStateOf { edit.over(frame, plan?.let(edit::sheet) ?: edit.layers?.page) }
    /** Cómo está ahora la capa [id], si se mueve; en los mismos fotogramas que en el archivo. */
    fun stepOf(id: Int): LayerStep? = overs.firstOrNull { it.id == id }?.takeIf { it.move != null }?.let { o -> val t = edit.shownAt(shown.coerceAtMost(last), frame); if (o.moves(t, frame)) o.step(t, frame) else null }
    fun animate(id: Int, f: (VideoMotion) -> VideoMotion) = timed(id) { animateLayer(id, f) }
    /** De qué conjunto se están poniendo los puntos: parado, se ve donde está en la marca, y al moverlo con el dedo queda un punto ahí. */
    var posing by mutableStateOf<Int?>(null)
    /** Cómo está [id] en la marca según sus puntos; [VideoKey.at], desde que aparece. Null si ahora no se ve. */
    fun keyNow(id: Int): VideoKey? { val o = overs.firstOrNull { it.id == id } ?: return null; val t = edit.shownAt(shown.coerceAtMost(last), frame) - o.start; if (t < 0 || t >= o.length) return null; val keys = o.move?.motion?.keys.orEmpty(); return (keys.keyOn(t, frame) ?: keys.keyAt(t) ?: VideoKey(t)).copy(at = t) }
    /** Los puntos de [id] que caen en algún fotograma en el que se ve. */
    fun keysSeen(id: Int): List<VideoKey> { val o = overs.firstOrNull { it.id == id } ?: return emptyList(); return o.move?.motion?.keys.orEmpty().filter { keySpot(it.at, frame) in 0 until o.length } }
    /** Lleva la marca al fotograma del punto [k] de [id]. */
    fun toKey(id: Int, k: VideoKey) { settle(); val o = overs.firstOrNull { it.id == id } ?: return; seek(o.start + keySpot(k.at, frame)) }
    /** Pone o cambia el punto de la marca, con el dedo puesto; al soltar, [settle]. */
    fun place(id: Int, f: (VideoKey) -> VideoKey) { pause(); val was = keyNow(id) ?: return; animate(id) { it.keyed(f(was).copy(at = was.at), frame) } }
    fun unplace(id: Int) { settle(); val t = keyNow(id)?.at ?: return; animate(id) { it.unkeyed(t, frame) }; settle() }
    /** El objeto [now], que en la imagen estaba en su punto, se ha llevado a otro sitio. */
    fun drag(id: Int, ids: Set<Int>, now: DesignItem, page: DesignPage) = place(id) { page.keyFrom(ids, now, it) ?: it }
    fun animateAll(id: Int) { settle(); change(project.edit.motionAll(id), at) }
    /** Reproduce la entrada de la capa [id], un rato de lo que hace o su salida. Hasta cuándo, y dónde estaba la marca; null si no cabe. */
    fun watchLayer(id: Int, part: MotionPart): Pair<Long, Long>? { settle(); val o = project.edit.over(frame).firstOrNull { it.id == id } ?: return null; val m = o.move?.motion ?: return null; val back = at; val s = VideoTime.SECOND; val (a, b) = m.times(o.length); val over = o.start + o.length
        val (from, to) = when (part) { MotionPart.ENTER -> o.start - s / 5 to min(over, o.start + a + s * 2 / 5); MotionPart.LOOP -> o.start + a to min(over - b, o.start + a + 3 * s); MotionPart.LEAVE -> max(o.start, over - b - s * 2 / 5) to over + s / 5; MotionPart.KEYS -> (o.start + max(0, (m.keys.firstOrNull() ?: return null).at) - s / 5).coerceAtMost(over) to min(over, o.start + m.keys.last().at + s * 2 / 5) }
        val end = min(to, last - 2 * frame); if (end - from < 2 * frame) return null; seek(snap(from.coerceAtLeast(0))); toggle(); return end to back }
    /** Cuándo se dibuja cada subtítulo; solo cambia si cambia el montaje. */
    private val sayings by derivedStateOf { edit.captionOver(frame) }
    /** El subtítulo que se ve ahora, en los mismos fotogramas que en el archivo. */
    val said: ShownCaption? by derivedStateOf { if (trim != null || sayings.isEmpty()) null else { val t = edit.shownAt(shown.coerceAtMost(last), frame); sayings.lastOrNull { it.start <= t }?.takeIf { t < it.start + it.length }?.let { o -> edit.shownCaptions.firstOrNull { captionLayer(it.id) == o.id } } } }
    /** El subtítulo con el que se trabaja, que puede haberse ido al deshacer. */
    var phrase by mutableStateOf<Int?>(null); private set
    val caption: ShownCaption? by derivedStateOf { phrase?.let { id -> edit.shownCaptions.firstOrNull { it.id == id } } }
    fun speak(id: Int?) { if (id == phrase) return; settle(); phrase = id }
    /** Cabe uno nuevo donde va el vídeo. */
    val canWrite by derivedStateOf { !busy && project.edit.captionEnd(spotted, "") != null }
    /** Cambia lo que dice [id] o, con null, pone uno en [t]. Su número; null si ya no cabe. Queda elegido. */
    fun write(id: Int?, t: Long, text: String): Int? { settle(); val was = project.edit; val (e, n) = if (id != null) was.sayCaption(id, text) to id else was.addCaption(t, text) ?: return null; if (e.shownCaptions.none { it.id == n }) return null; phrase = n; if (e != was) change(e, at); return n }
    /** Cuándo se ve [id], con el dedo puesto; al soltar, [settle]. */
    fun moveCaption(id: Int, t: Long) = timed(captionLayer(id)) { placeCaption(id, t) }
    fun trimCaption(id: Int, left: Boolean, t: Long) = timed(captionLayer(id)) { trimCaption(id, left, t) }
    fun styleCaptions(f: (CaptionStyle) -> CaptionStyle) = timed(captionLayer(0)) { styleCaptions(f(captions?.style ?: CaptionStyle())) }
    val canSplitCaption: Boolean get() = caption?.let { wordGap(it.text, 0.5) != null && it.to - it.from >= 2 * VideoClip.LEAST && edit.captions!!.lines.size < VideoCaptions.MOST } == true
    val canJoinCaption: Boolean get() = caption?.let { c -> edit.shownCaptions.let { l -> l.getOrNull(l.indexOf(c) + 1) }?.let { c.text.length + 1 + it.text.length <= Subtitles.LONGEST } } == true
    fun splitCaption() { pause(); settle(); change(project.edit.halveCaption(phrase ?: return, at) ?: return, at) }
    fun joinCaption() { settle(); change(project.edit.joinCaption(phrase ?: return) ?: return, at) }
    fun removeCaption() { settle(); val n = phrase ?: return; phrase = null; change(project.edit.removeCaption(n), at) }
    fun clearCaptions() { settle(); phrase = null; change(project.edit.copy(captions = null), at) }
    /** Los de un archivo, en vez de los que hubiera. Cuántos no caben en el vídeo. */
    fun bringCaptions(l: List<SubtitleCue>): Int { settle(); val (e, out) = project.edit.withCues(l); phrase = null; if (out < l.size) change(e, at); return out }
    fun revealCaption(id: Int) { settle(); if (said?.id != id) sayings.firstOrNull { it.id == captionLayer(id) }?.let { seek(it.start) } }
    /** Las que se ven ahora o dentro de poco: sus fotos tienen que estar abiertas antes de que aparezcan, y las demás ocuparían para nada. */
    val soon by derivedStateOf { val t = shown; edit.over(frame).filter { it.start < t + 10 * VideoTime.SECOND && it.start + it.length > t - 2 * VideoTime.SECOND }.map { it.id }.toSet() }
    /** El fotograma de la marca, que es donde aparece lo que se pone encima. */
    val spotted: Long get() = project.edit.shownAt(at.coerceAtMost(last), frame)
    /** Las capas pasan a ser las de [p], con el dedo puesto; al soltar, [settle]. Las nuevas se ven desde la marca. */
    fun ink(p: DesignPage) { if (live != null && brush != 0) settle(); val e = (live ?: project.edit).paged(p, spotted); brush = 0; live = e }
    /** Pone la foto [f], ya en la carpeta del proyecto. Su número, o null si no cabe. */
    fun bringPhoto(f: ZonePhoto, to: OverPlace): Int? { settle(); val (e, n) = to.put(project.edit, plan ?: return null, f) ?: return null; change(e, at); return n }
    fun twin(ids: Set<Int>): Set<Int> { settle(); val (e, new) = project.edit.duplicateLayers(sheet, ids); if (new.isNotEmpty()) change(e, at); return new }
    /** El pasado de las capas, hasta donde está «Deshacer». */
    val past: VideoPast by derivedStateOf { project.history.let { h -> VideoPast(h.states.take(h.at + 1), sheet) } }
    /** Guardar lo que estaba a medias puede haber echado el paso más viejo, y con él sus archivos. */
    private fun keeps(i: DesignItem) = project.history.files.containsAll(i.files)
    /** Deja la capa [id] como en el paso [s]. Null si se ha hecho sin nada que contar. */
    fun backLayer(id: Int, s: ItemStep): String? { val time = past.time(s); pause(); settle(); if (!keeps(s.item) || sheet.item(id) == null) return LATE; val apart = !past.together(id); change(project.edit.backLayer(sheet, id, s.item, time), at); reveal(id)
        return if (apart && time != null && time.now == null) "Hecho, menos cuándo se ve: el trozo en el que estaba ya no está. Con Deshacer vuelve como estaba." else null }
    /** Vuelve a poner la quitada [g]. */
    fun bringLayer(g: GoneItem): String? { if (edit.clips.isEmpty()) return "Añade antes un vídeo: sin él no hay dónde ponerla. No ha cambiado nada."; val time = past.time(g); pause(); settle(); if (!keeps(g.item)) return LATE; val (e, id) = project.edit.bringLayer(sheet, g, time, spotted) ?: return LATE; change(e, at); reveal(id)
        return if (time != null && time.now == null) "${g.item.title()}: recuperado. Su trozo ya no está, así que se ve desde la marca." else null }
    /** Cuándo se ve la capa [id] y lo que va con ella, con el dedo puesto. */
    fun moveLayer(id: Int, t: Long) = timed(id) { placeLayer(id, t) }
    fun trimLayer(id: Int, left: Boolean, t: Long) = timed(id) { trimLayer(id, left, t) }
    fun wholeLayer(id: Int) { timed(id) { wholeLayer(id) }; settle() }
    private fun timed(id: Int, f: VideoEdit.() -> VideoEdit) { if (live != null && brush != id) settle(); pause(); val e = (live ?: project.edit).f(); brush = id; live = e }
    /** La marca, dentro de lo que dura [id], para poder verla. */
    fun reveal(id: Int) { settle(); if (id !in visible) project.edit.over(frame).firstOrNull { it.id == id }?.let { seek(it.start) } }
    /** Lo que hay que sacar para separar el sonido del trozo de la marca, o del vídeo de encima elegido si [top]; null si no suena. */
    fun liftOf(top: Boolean): VideoLift? = (if (top) this.top?.id else clip?.id)?.let { edit.liftOf(it, top, project.sources) }
    /** El primero suena desde el principio, como música de fondo; los demás, desde la marca. */
    val spot: VideoSpot get() = VideoSpot(if (project.edit.sounds.isEmpty()) 0 else at)
    /** Null si se ha puesto; si no, por qué, y todo queda como estaba. */
    fun bringSound(a: VideoAudio, to: VideoSpot): String? {
        settle(); val next = VideoProjects.score(project, a, to) ?: return VideoShelf.refused(project.edit, a, to); if (VideoProjects.save(next).isFailure) return VideoShelf.STUCK
        project = project.copy(audios = next.audios); put(next.history, at); picked = next.edit.sounds.firstOrNull { it.file == a.file }?.id; return null
    }
    /** Lo de este trozo, en todos. */
    fun everywhere(f: (VideoEdit, Int) -> VideoEdit) { settle(); val (i, into) = here ?: return; val src = project.edit.clips[i].source(into); val e = f(project.edit, i); change(e, place(e, i, src).let { it / frame * frame }.coerceAtLeast(e.start(i))) }
    fun shape(s: String?) { settle(); change(project.edit.copy(shape = s), at) }
    /** Otro formato y cada trozo en su sitio, de una vez. Se hace sobre lo que haya ahora: puede haber llegado otro vídeo entretanto. */
    fun reframe(r: com.allthis.ios.data.VideoReframe) { settle(); val e = r.onto(project.edit, project.sources); if (e != project.edit) change(e, at) }

    /** Quita del trozo lo que hay antes, o después, de lo que se ve. */
    fun cutAway(before: Boolean) {
        settle(); val (i, into) = here ?: return; val c = project.edit.clips[i]; val s = source(c) ?: return; val t = c.source(into) / s.frame * s.frame
        val e = project.edit.trim(i, if (before) t else c.from, if (before) c.to else t, s)
        change(e, if (before) e.start(i) else e.start(i) + max(0, e.alone(i) - frame))
    }
    fun duplicate() { settle(); val i = here?.first ?: return; val e = project.edit.duplicate(i); change(e, e.start(i + 1)) }
    fun move(by: Int) { settle(); val (i, into) = here ?: return; val e = project.edit.move(i, i + by); if (e != project.edit) change(e, e.start(i + by) + into.coerceAtMost(max(0L, e.alone(i + by) - frame)) / frame * frame, go = true) }
    fun remove() { settle(); val i = here?.first ?: return; val e = project.edit.remove(i); change(e, e.start(i)) }
    /** Los que llegan van detrás del que se ve, o al final con [last]; si se le está cambiando algo, la marca no se mueve de él: el dedo sigue puesto. Cuántos han cabido; negativo si no se dejan guardar: entonces todo queda como estaba. */
    fun bring(fresh: List<VideoSource>, last: Boolean = false): Int {
        val held = if (busy) current else null; settle(); val was = project; val l = VideoProjects.fit(was, fresh); if (l.isEmpty()) return 0; val i = if (last) was.edit.clips.lastIndex else held ?: here?.first ?: -1; val next = VideoProjects.place(was, l, i)
        if (VideoProjects.save(next).isFailure) return -1
        project = was.copy(sources = next.sources); put(next.history, if (held == null) next.edit.start(i + 1) else if (was.edit.at(at)?.first == held) at else next.edit.start(held)); return l.size
    }

    /** Lo guardado, sin lo que no se ha podido guardar. */
    fun back(p: VideoProject) { trim = null; live = null; hold = null; grip = null; ear = null; lift = null; brush = null; picked = null; raised = null; phrase = null; project = p; saveError = null; at = 0; VideoProjects.dropUnsaved(id); show() }
    fun release() { playing = false; player.release() }

    companion object { /** [brush] de lo que dura una transición. */ private const val SEAM = -1; /** Lo que se ve antes y después de una transición al probarla. */ const val AROUND = VideoTime.SECOND * 4 / 5; /** La vista no necesita más: se coloca todo igual que al exportar. */ const val VIEW = 1920 }
}

/** «Trozo 2 de 5, por 0:03,2 de 0:15,0», para VoiceOver. */
internal fun VideoDesk.spoken(): String = if (edit.clips.isEmpty()) "Sin vídeos" else "Trozo ${current + 1} de ${edit.clips.size}. Va por ${VideoTime.spoken(shown)} de ${VideoTime.spoken(edit.duration)}"
