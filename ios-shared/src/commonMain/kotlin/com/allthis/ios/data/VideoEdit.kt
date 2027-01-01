package com.allthis.ios.data

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

// Editor de vídeo, bloque 3: una pista con trozos de vídeo, uno detrás de otro. Aquí solo hay cuentas; ni archivos ni AVFoundation.

/** El tiempo se cuenta en 1/240000 de segundo: un fotograma a 23,976, 24, 25, 29,97, 30, 59,94, 60, 120 o 240 por segundo es un número entero. */
object VideoTime {
    const val SECOND = 240_000L
    /** Lo que dura un fotograma; las cámaras dicen 29,97 donde es 30000/1001. Null si no se sabe. */
    fun frame(fps: Float): Long? {
        if (fps.isNaN() || fps < 1f || fps > 1000f) return null
        return listOf(10_010L, 10_000, 9_600, 8_008, 8_000, 4_800, 4_004, 4_000, 2_002, 2_000, 1_001, 1_000).minBy { abs(SECOND / it.toFloat() - fps) }.takeIf { abs(SECOND / it.toFloat() - fps) < fps * 0.0004f } ?: (SECOND / fps.toDouble()).roundToLong()
    }
    /** «1:05,3»; con horas, «1:02:05,3». Se corta, no se redondea: nunca dice más de lo que hay. */
    fun text(t: Long): String {
        val d = max(0L, t) / (SECOND / 10); val s = d / 10; val h = s / 3600; val two = { n: Long -> n.toString().padStart(2, '0') }
        return (if (h > 0) "$h:${two(s / 60 % 60)}" else "${s / 60}") + ":${two(s % 60)},${d % 10}"
    }
    /** Para VoiceOver: «1 minuto y 5,3 segundos». */
    fun spoken(t: Long): String { val d = max(0L, t) / (SECOND / 10); val m = d / 600; val r = d % 600; val s = "${r / 10}" + (if (r % 10 > 0) ",${r % 10}" else "") + if (r == 10L) " segundo" else " segundos"; return if (m == 0L) s else (if (m == 1L) "1 minuto" else "$m minutos") + if (r == 0L) "" else " y $s" }
}

/** Un vídeo traído al proyecto. [width] × [height], ya derecho. */
@Serializable
data class VideoSource(val file: String, val width: Int, val height: Int, val duration: Long, val fps: Float = 30f, val sound: Boolean = true) {
    val frame: Long get() = VideoTime.frame(fps) ?: 8_000L
}

/** El color de un trozo, escrito solo con lo que cambia: el historial lo repite en cada paso. Si no se entiende, falla la lectura del proyecto entero y no se toca. */
object VideoColor : KSerializer<PhotoEdit> {
    private val json = Json { ignoreUnknownKeys = true }
    override val descriptor = PrimitiveSerialDescriptor("VideoColor", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: PhotoEdit) = encoder.encodeString(json.encodeToString(PhotoEdit.serializer(), value))
    override fun deserialize(decoder: Decoder): PhotoEdit = json.decodeFromString(PhotoEdit.serializer(), decoder.decodeString())
}

/** Entre qué partes del volumen va la subida del sonido ([a] a [b]) y la bajada ([c] a [d]). Al dividir dentro de una, cada mitad se queda con su tramo. */
@Serializable
data class VideoSlope(val a: Float = 0f, val b: Float = 1f, val c: Float = 1f, val d: Float = 0f) {
    /** Tras cambiar el principio o el final: ese lado vuelve a ser entero y el otro solo conserva su extremo, el que pega con el trozo de al lado. Por dentro no puede quedar un salto. */
    fun redone(start: Boolean) = if (start) VideoSlope(d = d) else VideoSlope(a = a)
    /** Null si es lo de siempre: no hace falta escribirlo. */
    fun plain() = takeIf { it != VideoSlope() }
    fun clamped() = VideoSlope(a.ok(0f), b.ok(1f), c.ok(1f), d.ok(0f)).plain()
    private fun Float.ok(d: Float) = if (isNaN()) d else coerceIn(0f, 1f)
}

/** Un trozo de [file], de [from] a [to] en el tiempo de ese archivo. [id] no cambia al moverlo ni al recortarlo. */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class VideoClip(
    val id: Int, val file: String, val from: Long, val to: Long, val speed: Float = 1f,
    /** De 0 a 1: iOS no admite más. */
    val volume: Float = 1f,
    /** Lo que tarda el sonido en subir al empezar y en bajar al acabar. */
    val fadeIn: Long = 0, val fadeOut: Long = 0, /** Null, subida y bajada enteras. */ val slope: VideoSlope? = null,
    /** Llena la imagen, recortando lo que sobre, en vez de verse entero. Encima, [zoom]; [cx] y [cy]: qué parte se ve, o dónde va si sobra sitio. */
    val fill: Boolean = false, val zoom: Float = 1f, val cx: Float = 0.5f, val cy: Float = 0.5f,
    /** Cuartos de vuelta a la derecha y, después, espejo. */
    val turns: Int = 0, val flip: Boolean = false,
    /** Color y filtro, con las mismas cuentas que en una foto ([PhotoEdit.paint]). */
    @Serializable(with = VideoColor::class) val color: PhotoEdit? = null,
    /** Cómo entra detrás del anterior; null, un corte seco. El primero la guarda sin usarla, por si deja de serlo. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val pass: VideoPass? = null,
    /** El efecto que lleva mientras se ve. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val fx: VideoFx? = null,
    /** Puntos de volumen, en el tiempo del archivo. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val levels: List<VideoLevel> = emptyList(),
    /** El ecualizador de su sonido. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val tone: VideoEq? = null,
) {
    /** Lo que dura en el resultado. */
    val length: Long get() = if (speed == 1f) to - from else ((to - from) / speed.toDouble()).roundToLong()
    /** Del tiempo dentro del trozo, en el resultado, al del archivo. */
    fun source(t: Long): Long = from + if (speed == 1f) t else (t * speed.toDouble()).roundToLong()

    /** Lo que suben y bajan de verdad: si no caben las dos, se reparten el trozo en proporción. */
    val fades: Pair<Long, Long> get() = swell.let { it.up to it.down }
    private val swell get() = Swell(fadeIn, fadeOut, length, slope)
    /** Qué parte del volumen suena cuando lleva [t]. */
    fun level(t: Long): Float = swell.level(t)
    /** Los dos lados de cortar en [cut], en el tiempo del archivo: suenan igual que antes de cortar. */
    fun halves(cut: Long, id: Int): Pair<VideoClip, VideoClip> {
        val a = copy(to = cut); val b = copy(id = id, from = cut, pass = null); val t = a.length; val (up, down, s) = swell.before(t); val (up2, down2, s2) = swell.after(t)
        return a.copy(fadeIn = up, fadeOut = down, slope = s) to b.copy(fadeIn = up2, fadeOut = min(down2, b.length), slope = s2)
    }

    /** Lo mismo, con otro archivo. Si es más corto, dura menos; y no tan rápido que no se vea. */
    internal fun onto(s: VideoSource): VideoClip { val want = to - from; val n = min(want, s.duration); val f = min(from, s.duration - n) / s.frame * s.frame
        return if (n == want) copy(file = s.file, from = f, to = f + n, levels = levels.later(f - from)) else copy(file = s.file, from = f, to = f + n, speed = min(speed, (n / LEAST.toDouble()).toFloat()), slope = null, levels = emptyList()) }

    val framed: Boolean get() = fill || zoom != 1f || cx != 0.5f || cy != 0.5f || turns != 0 || flip
    fun unframed() = copy(fill = false, zoom = 1f, cx = 0.5f, cy = 0.5f, turns = 0, flip = false)
    /** Nada fuera de lo posible, salvo la velocidad, que depende de lo que dure. */
    fun clamped(): VideoClip = copy(volume = volume.ok(0f, 1f, 1f), fadeIn = fadeIn.coerceIn(0, FADE), fadeOut = fadeOut.coerceIn(0, FADE), slope = slope?.clamped(), zoom = zoom.ok(1f, ZOOM, 1f), cx = cx.ok(0f, 1f, 0.5f), cy = cy.ok(0f, 1f, 0.5f), turns = turns.mod(4), color = color?.paint(), pass = pass?.clamped(), fx = fx?.clamped(), levels = levels.tidyLevels(), tone = tone?.tidy())
    private fun Float.ok(a: Float, b: Float, d: Float) = if (isNaN()) d else coerceIn(a, b)

    companion object {
        const val FADE = 5 * VideoTime.SECOND; const val ZOOM = 4f
        /** Más corto no se podría ni ver ni tocar. */
        const val LEAST = VideoTime.SECOND / 10
        const val SLOWEST = 0.25f; const val FASTEST = 4f
    }
}

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class VideoEdit(
    val clips: List<VideoClip> = emptyList(), /** «9:16»; null, la del primer trozo. */ val shape: String? = null,
    /** Lo que suena además de los trozos. No se escribe si no hay: un proyecto sin ello se guarda como siempre. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val sounds: List<VideoSound> = emptyList(),
    /** A qué parte de su volumen baja todo lo demás mientras se habla; null, no baja. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val duck: Float? = null,
    /** Textos, dibujos y formas encima, cada cosa con su tiempo. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val layers: VideoLayers? = null,
    /** Vídeos encima, de atrás hacia delante; siempre por debajo de [layers]. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val tops: List<VideoTop> = emptyList(),
    /** Los subtítulos; se ven encima de todo. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val captions: VideoCaptions? = null,
) {
    /** Los subtítulos que se ven y cuándo. */
    val shownCaptions: List<ShownCaption> by lazy { captionTimes() }
    /** Cuánto se ve cada trozo a la vez que el de antes. */
    val laps: List<Long> by lazy { lapsOf(clips) }
    /** Cuándo suenan las marcas de ritmo de todos los audios, en orden. */
    val beats: List<Long> by lazy { beatsIn(0, duration).distinct().sorted() }
    val duration: Long get() = if (clips.isEmpty()) 0 else starts.last() + clips.last().length
    fun index(id: Int?) = clips.indexOfFirst { it.id == id }
    /** Cuándo empieza cada trozo. Todo lo demás (lo que se ve, la línea de tiempo) sale de aquí. */
    val starts: List<Long> by lazy { var t = 0L; clips.mapIndexed { i, c -> (t - laps[i]).also { t = it + c.length } } }
    fun start(i: Int): Long = starts.getOrNull(i) ?: if (i < 0) 0 else duration
    /** Lo que dura el trozo [i] hasta que empieza a entrar el siguiente. */
    fun alone(i: Int): Long = start(i + 1) - start(i)
    /** Qué trozo se ve en [t] y cuánto lleva; justo en un corte y durante una transición, el que empieza. Al final del todo, el último. */
    fun at(t: Long): Pair<Int, Long>? {
        if (clips.isEmpty()) return null
        val s = max(0, t); if (s >= duration) return clips.lastIndex to clips.last().length
        return starts.indexOfLast { it <= s }.let { it to s - starts[it] }
    }
    private fun fresh() = (clips.maxOfOrNull { it.id } ?: 0) + 1
    /** [n] tiene otro principio ([start]) u otro final. */
    private fun recut(i: Int, start: Boolean, n: VideoClip) = set(i, if (n == clips[i]) n else n.copy(slope = n.slope?.redone(start)).clamped())
    private fun set(i: Int, vararg c: VideoClip) = with(clips.take(i) + c + clips.drop(i + 1))
    /** Con otros trozos, y las capas cada una con el suyo. */
    private fun with(l: List<VideoClip>) = copy(clips = l).hooked(clips)

    /** Detrás de [after], o al final. */
    fun add(s: VideoSource, after: Int = clips.lastIndex): VideoEdit = if (clips.size >= LIMIT || s.duration < VideoClip.LEAST) this else { val c = VideoClip(fresh(), s.file, 0, s.duration); val i = after.coerceIn(-1, clips.lastIndex) + 1; copy(clips = clips.take(i) + c + clips.drop(i)) }

    /** Parte en dos lo que se ve en [t], en el principio de ese fotograma. Null si uno de los dos quedaría demasiado corto o no caben más, o si una transición de al lado ya no cabría entera: el vídeo cambiaría de duración sin decirlo. */
    fun split(t: Long, frame: (String) -> Long): VideoEdit? = halved(t, frame)?.takeIf { val i = at(t)!!.first; it.laps == laps.take(i + 1) + 0L + laps.drop(i + 1) }
    /** Lo mismo, sin mirar las transiciones. */
    internal fun halved(t: Long, frame: (String) -> Long): VideoEdit? {
        val (i, into) = at(t) ?: return null; val c = clips[i]; if (clips.size >= LIMIT) return null
        val f = frame(c.file); val cut = c.source(into) / f * f; if (cut <= c.from || cut >= c.to) return null; val (a, b) = c.halves(cut, fresh())
        return if (min(a.length, b.length) < VideoClip.LEAST) null else set(i, a, b)
    }

    /** Recorta el trozo [i]; los de detrás se corren. Nunca pide más de lo que dura el archivo ni deja menos de lo mínimo. */
    fun trim(i: Int, from: Long, to: Long, s: VideoSource): VideoEdit {
        val c = clips.getOrNull(i) ?: return this; val least = (VideoClip.LEAST * c.speed.toDouble()).roundToLong().coerceAtMost(s.duration)
        // El lado que se mueve es el que cede.
        return if (from != c.from) recut(i, true, c.copy(from = snap(from, s).coerceIn(0, max(0, c.to - least)))) else recut(i, false, c.copy(to = (if (to >= s.duration) s.duration else snap(to, s)).coerceIn(min(c.from + least, s.duration), s.duration)))
    }
    private fun snap(t: Long, s: VideoSource) = (t.toDouble() / s.frame).roundToLong() * s.frame

    fun move(i: Int, to: Int): VideoEdit = if (i !in clips.indices || to !in clips.indices || i == to) this else copy(clips = clips.toMutableList().also { it.add(to, it.removeAt(i)) })
    fun remove(i: Int): VideoEdit = if (i !in clips.indices) this else with(clips.filterIndexed { n, _ -> n != i })
    fun duplicate(i: Int): VideoEdit = if (i !in clips.indices || clips.size >= LIMIT) this else set(i, clips[i], clips[i].copy(id = fresh(), pass = null))
    fun speed(i: Int, v: Float): VideoEdit { val c = clips.getOrNull(i) ?: return this; if (v.isNaN()) return this; val top = min(VideoClip.FASTEST, ((c.to - c.from) / VideoClip.LEAST.toDouble()).toFloat()); val n = c.copy(speed = v.coerceIn(min(VideoClip.SLOWEST, top), max(VideoClip.SLOWEST, top))); return set(i, if (n == c) c else n.copy(slope = null)) }
    /** La velocidad de [i], en todos; cada uno, hasta donde puede. */
    fun speedAll(i: Int): VideoEdit { val v = clips.getOrNull(i)?.speed ?: return this; return clips.indices.fold(this) { e, n -> e.speed(n, v) } }
    /** Sonido o encuadre de un trozo: lo que no cambia cuánto dura. */
    fun dress(i: Int, f: (VideoClip) -> VideoClip): VideoEdit { val c = clips.getOrNull(i) ?: return this; val n = f(c)
        val s = n.slope?.let { if (n.fadeIn != c.fadeIn) it.redone(true) else it }?.let { if (n.fadeOut != c.fadeOut) it.redone(false) else it }
        return set(i, n.copy(slope = s).clamped())
    }
    fun soundAll(i: Int): VideoEdit { val c = clips.getOrNull(i) ?: return this; return copy(clips = clips.mapIndexed { n, it -> if (n == i) it else it.copy(volume = c.volume, fadeIn = c.fadeIn, fadeOut = c.fadeOut, slope = null) }) }
    fun frameAll(i: Int): VideoEdit { val c = clips.getOrNull(i) ?: return this; return copy(clips = clips.map { it.copy(fill = c.fill, zoom = c.zoom, cx = c.cx, cy = c.cy, turns = c.turns, flip = c.flip) }) }

    fun colorAll(i: Int): VideoEdit { val c = clips.getOrNull(i) ?: return this; return copy(clips = clips.map { it.copy(color = c.color) }) }

    /** Los trozos de [file], con [s]: el mismo momento si llega; si no, lo más parecido que quepa. */
    fun instead(file: String, s: VideoSource) = with(clips.map { if (it.file == file) it.onto(s) else it }).let { e -> e.copy(tops = e.tops.map { if (it.clip.file == file) it.copy(clip = it.clip.onto(s)) else it }) }
    fun instead(file: String, a: VideoAudio) = copy(sounds = sounds.map { if (it.file == file) it.onto(a) else it })

    /** Sin lo que usa la copia [file]. */
    fun without(file: String) = with(clips.filter { it.file != file }).let { e -> e.copy(sounds = e.sounds.filter { it.file != file }, tops = e.tops.filter { it.clip.file != file }) }

    /** Lo leído de un archivo, sin nada imposible: un trozo de un vídeo que no está o que no cuadra se cambia lo justo o se quita. */
    fun sane(sources: List<VideoSource>, audios: List<VideoAudio> = emptyList()): VideoEdit {
        val seen = mutableSetOf<Int>(); var next = fresh(); val ids = mutableSetOf<Int>()
        val heard = sounds.take(VideoSound.MOST).mapNotNull { m -> val a = audios.firstOrNull { it.file == m.file } ?: return@mapNotNull null; val to = m.to.coerceIn(0, a.duration); m.copy(from = m.from.coerceIn(0, to), to = to).clamped().takeIf { it.to > it.from && ids.add(it.id) } }
        fun fixed(c: VideoClip): VideoClip? { val s = sources.firstOrNull { it.file == c.file } ?: return null
            val v = if (c.speed.isNaN()) 1f else c.speed.coerceIn(VideoClip.SLOWEST, VideoClip.FASTEST); val to = c.to.coerceIn(0, s.duration); return c.copy(from = c.from.coerceIn(0, to), to = to, speed = v).clamped().takeIf { it.length > 0 } }
        val high = mutableSetOf<Int>(); val above = tops.take(VideoTop.MOST).mapNotNull { t -> fixed(t.clip)?.takeIf { it.id > 0 && high.add(it.id) }?.let { t.copy(clip = it).clamped() } }
        return copy(tops = above, sounds = heard, duck = duck?.takeIf { it in 0f..1f && it < 1f }, shape = shape?.takeIf { it in SHAPES }, clips = clips.take(LIMIT).mapNotNull { c ->
            if (sources.none { it.file == c.file }) return@mapNotNull null
            val id = if (c.id > 0 && seen.add(c.id)) c.id else { while (!seen.add(next)) next++; next }
            fixed(c.copy(id = id))
        }, layers = layers?.let { VideoLayers.clean(it.page, it.spans) }, captions = captions?.let { VideoCaptions.clean(it.lines, it.style) }).hooked(clips)
    }

    companion object { const val LIMIT = 200; val SHAPES = listOf("9:16", "4:5", "1:1", "16:9", "3:4", "2:3") }
}

@Serializable
data class VideoHistory(val states: List<VideoEdit> = listOf(VideoEdit()), val at: Int = 0) {
    val current: VideoEdit get() = states.getOrNull(at) ?: VideoEdit()
    val canUndo: Boolean get() = at > 0
    val canRedo: Boolean get() = at < states.size - 1
    fun push(e: VideoEdit): VideoHistory { if (e == current) return this; val l = (states.take(at + 1) + e).takeLast(MAX); return VideoHistory(l, l.size - 1) }
    fun undo() = if (canUndo) copy(at = at - 1) else this
    fun redo() = if (canRedo) copy(at = at + 1) else this
    fun each(f: (VideoEdit) -> VideoEdit) = copy(states = states.map(f))
    /** Los archivos que usa algún paso: los demás se pueden quitar. */
    val files: Set<String> get() = states.flatMapTo(mutableSetOf()) { e -> e.clips.map { it.file } + e.tops.map { it.clip.file } + e.sounds.map { it.file } + e.layers?.page?.items.orEmpty().flatMap { i -> listOfNotNull(i.file, i.cut) + i.own?.faces.orEmpty().map { it.file } } }
    /** Las capas de cada paso. */
    internal val pages: List<DesignPage> get() = states.mapNotNull { it.layers?.page }
    fun sane(sources: List<VideoSource>, audios: List<VideoAudio> = emptyList()) = if (states.isEmpty()) VideoHistory() else VideoHistory(states.map { it.sane(sources, audios) }, at.coerceIn(0, states.size - 1))
    companion object { const val MAX = 100 }
}
