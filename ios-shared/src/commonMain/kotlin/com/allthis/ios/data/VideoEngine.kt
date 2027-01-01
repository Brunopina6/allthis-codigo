package com.allthis.ios.data

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Qué se ve y se oye, y cuándo: lo mismo para la vista previa y para exportar. [width] × [height] es lo que sale; [frame], lo que dura un
 * fotograma. Lo que un trozo no llena se queda en negro.
 */
data class VideoPlan(val width: Int, val height: Int, val frame: Long, val parts: List<Part>, /** Lo que suena además de los trozos. */ val heard: List<Heard> = emptyList(), /** Las capas que se ven, de atrás hacia delante. En la vista previa las dibuja la pantalla; en el archivo, [VideoDraw]. */ val over: List<Over> = emptyList(), /** Los vídeos de encima, de atrás hacia delante. */ val tops: List<Top> = emptyList()) {
    /**
     * Un vídeo encima: [part] dice cuándo y dónde, sin girar; después gira [angle] grados a la derecha sobre su centro y se ve con la opacidad [alpha], mezclado con lo de
     * debajo según [mix]. [border]: grosor del marco, por dentro y de color [ink]; [corner]: radio de sus esquinas. Los dos, en píxeles.
     */
    data class Top(val id: Int, val part: Part, val angle: Float, val alpha: Float, val mix: TopMix = TopMix.NORMAL, val border: Float = 0f, val ink: Long = 0xFFFFFFFF, val corner: Float = 0f, /** El color que se le quita antes de nada. */ val hole: VideoHole? = null, /** La forma por la que se ve. */ val mask: VideoMask? = null) { /** Null si se ve tal cual. */ val dye: VideoDye? get() = if (part.color == null && hole == null) null else VideoDye(part.color, hole) }
    /** La capa [id] se ve desde [start] y durante [length]. */
    data class Over(val id: Int, val start: Long, val length: Long, /** Cómo se mueve; null, quieta. */ val move: LayerMove? = null, /** El puesto del trozo al que va pegada: en una transición entra y sale con él. Null: encima de todo. */ val part: Int? = null)
    /** De [from] a [to] del archivo, desde [start] y durante [length]; si es más, vuelve a empezar, y la primera vuelta entra [skip] más adentro. [ramps]: su volumen, en tramos seguidos que lo cubren entero. */
    data class Heard(val file: String, val start: Long, val length: Long, val from: Long, val to: Long, val ramps: List<Ramp>, val skip: Long = 0, val tone: VideoEq? = null) {
        /** Cada vuelta. Menos de una milésima no se pone: no se oye, y puede no llegar a unas muestras. */
        val laps: List<Lap> get() { val out = mutableListOf<Lap>(); var t = 0L; var p = from + skip; if (to <= from) return out; while (t < length) { val n = min(to - p, length - t); if (n >= VideoTime.SECOND / 1000 || n == length) out += Lap(start + t, p, n); t += n; p = from }; return out }
    }
    /** [length] del archivo desde [from], en el momento [at] del resultado. */
    data class Lap(val at: Long, val from: Long, val length: Long)
    /** Contando desde que empieza a sonar: durante [length] desde [at], el volumen va de [a] a [b], entre 0 y 1. */
    data class Ramp(val at: Long, val length: Long, val a: Float, val b: Float)
    /**
     * De [from] a [to] del archivo, desde [start] y durante [length] en el resultado. [x], [y], [w] y [h]: dónde va, en píxeles y contando desde
     * arriba, ya girado [turns] cuartos a la derecha y, con [flip], en espejo; lo que caiga fuera no se ve. [fadeIn] y [fadeOut] son del sonido y nunca se pisan.
     */
    data class Part(val file: String, val start: Long, val length: Long, val from: Long, val to: Long, val x: Float, val y: Float, val w: Float, val h: Float, val volume: Float, val turns: Int = 0, val flip: Boolean = false, val fadeIn: Long = 0, val fadeOut: Long = 0, val slope: VideoSlope? = null, val color: PhotoEdit? = null, /** Lo que se baja al hablar: [Ducking.line]. */ val low: List<Pair<Long, Float>> = emptyList(), /** Cómo entra mientras el anterior sale; su duración es la de verdad. */ val pass: VideoPass? = null, val fx: VideoFx? = null, /** Sus puntos de volumen, contando desde que empieza. */ val level: List<Pair<Long, Float>> = emptyList(), val tone: VideoEq? = null) {
        /** Va a otra velocidad. */
        val sped: Boolean get() = to - from != length
        /** Su volumen, en tramos seguidos que lo cubren entero. No basta con decir cuánto vale en cada corte: iOS iría deslizándolo de uno a otro. Entre un trozo y el siguiente, [joined]. */
        val ramps: List<Ramp> get() = Ducking.under(start, shaped(Swell(fadeIn, fadeOut, length, slope).ramps(volume), level), low)
    }
    /** Hay dos trozos de abajo que se ven a la vez. */
    val crossed: Boolean get() = parts.any { it.pass != null }
    /** No basta con el compositor de Apple: hay color, efectos, transiciones o vídeos encima. */
    val dressed: Boolean get() = crossed || tops.isNotEmpty() || parts.any { it.color != null || it.fx != null }
    /** Sin el color ni los efectos, para comparar. */
    fun bare() = copy(parts = parts.map { it.copy(color = null, fx = null) }, tops = tops.map { it.copy(part = it.part.copy(color = null)) })
    /** Los mismos trozos a la misma hora: solo cambia cómo se ven o se oyen, y no hay que preparar nada de nuevo. */
    fun sameCuts(o: VideoPlan) = frame == o.frame && heard.map { it.copy(ramps = emptyList(), tone = null) } == o.heard.map { it.copy(ramps = emptyList(), tone = null) } && same(parts, o.parts) && same(tops.map { it.part }, o.tops.map { it.part })
    private fun same(x: List<Part>, y: List<Part>) = x.size == y.size && x.indices.all { i -> val a = x[i]; val b = y[i]; a.file == b.file && a.start == b.start && a.length == b.length && a.from == b.from && a.to == b.to }
    val duration: Long get() = parts.lastOrNull()?.let { it.start + it.length } ?: 0

    companion object {
        /** Lado mayor de lo que se exporta: 4K. */
        const val SIDE = 3840
        /** Y lado menor. */
        const val SHORT = 2160
        /** Lo que tarda el volumen en saltar de un valor a otro: no se oye como un cambio lento ni hace un chasquido. */
        const val STEP = VideoTime.SECOND / 200
        /**
         * El volumen de una pista entera, contado desde el principio del resultado, sin saltos: donde un tramo empieza justo al acabar otro, iOS puede no hacer caso del valor
         * con el que empieza e ir deslizándolo desde el anterior durante todo el tramo (medido en 52439141952; con solo dos tramos no pasa, 52462704818). Cada salto se hace en [STEP], ya dentro del tramo nuevo.
         * Lo que va callado o sube poco a poco lleva su volumen también desde antes de sonar: si no, iOS lo deja oír entero unos 10 ms, como un chasquido (medido en 52878541568).
         */
        fun joined(l: List<Pair<Long, List<Ramp>>>): List<Ramp> { val out = mutableListOf<Ramp>()
            for ((start, ramps) in l) for (r in ramps) { val was = out.lastOrNull(); val at = start + r.at
                val end = was?.let { it.at + it.length } ?: 0
                if (at > end) { if (was == null) out += Ramp(0, at, r.a, r.a) else if (at - end <= 2 * STEP) out += Ramp(end, at - end, was.b, r.a) else { out += Ramp(end, STEP, was.b, r.a); out += Ramp(end + STEP, at - end - STEP, r.a, r.a) } }
                if (was == null || end != at || was.b == r.a) out += r.copy(at = at)
                else if (r.length <= 2 * STEP) out += Ramp(at, r.length, was.b, r.b)
                else { val v = r.a + (r.b - r.a) * (STEP / r.length.toFloat()); out += Ramp(at, STEP, was.b, v); out += Ramp(at + STEP, r.length - STEP, v, r.b) } }
            return out
        }
        /** El tamaño es el del primer trozo, o con [VideoEdit.shape] el que da esa forma sin agrandar; [like] lo fija, y [exact] pide ese lado corto justo, agrandando si hace falta. Los fotogramas, los del que más tenga, hasta 60 por segundo. Null si no hay nada, o si con [exact] el largo no cabe. */
        fun of(e: VideoEdit, sources: List<VideoSource>, side: Int = SIDE, like: VideoPlan? = null, exact: Int? = null, audios: List<VideoAudio> = emptyList()): VideoPlan? {
            val by = sources.associateBy { it.file }; val l = e.clips.mapNotNull { c -> by[c.file]?.let { c to it } }; val first = l.firstOrNull()?.second ?: return null
            val c0 = l.first().first; val odd = c0.turns % 2 == 1; val fw0 = if (odd) first.height else first.width; val fh0 = if (odd) first.width else first.height
            // La forma pedida conserva el lado corto: 1920 × 1080 en 9:16 son 1080 × 1920.
            val r = e.shape?.split(':')?.mapNotNull { it.toDoubleOrNull() }?.takeIf { it.size == 2 && it.all { n -> n > 0 } }?.let { it[0] / it[1] }; val short = min(fw0, fh0)
            val bw = if (r == null) fw0.toDouble() else if (r > 1) short * r else short.toDouble(); val bh = if (r == null) fh0.toDouble() else if (r > 1) short.toDouble() else short / r
            val k = if (exact != null) exact / min(bw, bh) else minOf(1.0, side / max(bw, bh), SHORT / min(bw, bh))
            // 854 × 480 a 2160 son 3843: unos píxeles de redondeo no quitan el 4K.
            if (exact != null && max(bw, bh) * k > SIDE + 4) return null
            // HEVC y H.264 guardan el color de dos en dos píxeles: medidas pares.
            fun even(v: Double) = max(2, (v * k / 2).roundToInt() * 2).let { if (exact != null) min(it, SIDE) else it }
            val w = like?.width ?: even(bw); val h = like?.height ?: even(bh); val kept = e.copy(clips = l.map { it.first }); val starts = kept.starts; val laps = kept.laps; val long = kept.duration; val low = e.duck?.let { Ducking.line(Ducking.spoken(e.sounds, audios, long), it) } ?: emptyList()
            val frame = l.minOf { it.second.frame }.coerceAtLeast(VideoTime.SECOND / 60)
            return VideoPlan(w, h, frame, l.mapIndexed { i, (c, s) ->
                val side1 = if (c.turns % 2 == 1) s.height else s.width; val side2 = if (c.turns % 2 == 1) s.width else s.height; val zx = w / side1.toFloat(); val zy = h / side2.toFloat()
                val z = (if (c.fill) max(zx, zy) else min(zx, zy)) * c.zoom; val pw = side1 * z; val ph = side2 * z
                // Un par de píxeles de diferencia por redondear no dejan una raya negra; agrandados, son más.
                val near = if (exact != null) 2.5f * max(1f, (w / bw).toFloat()) else 2.5f
                val fw = if (abs(w - pw) < near) w.toFloat() else pw; val fh = if (abs(h - ph) < near) h.toFloat() else ph; val into = laps[i]; val out = laps.getOrNull(i + 1) ?: 0
                val (sound, slope) = c.swell(into, out)
                Part(c.file, starts[i], c.length, c.from, c.to, (w - fw) * c.cx, (h - fh) * c.cy, fw, fh, c.volume, c.turns, c.flip, sound.up, sound.down, slope, c.color, low, if (into > 0) c.pass?.copy(length = into) else null, c.fx, c.levels.line(c.from, c.speed, c.length), c.tone)
            }, e.sounds.mapNotNull { m -> m.heard(long)?.let { if (m.voice) it else it.copy(ramps = Ducking.under(it.start, it.ramps, low)) } }, kept.over(frame, kept.layers?.let { PhotoLayers.recast(it.page, w, h) }) + kept.captionOver(frame), kept.above(by, w, h, frame, low))
        }
    }
}

/** Lo que cuesta preparar, sin pasar de [most]: sale lo que más tiempo lleva sin usarse. Sin cerrojo: quien lo use desde varios hilos pone el suyo. */
internal class VideoReserve<K, V : Any>(private val most: Int, private val make: (K) -> V) {
    private val got = LinkedHashMap<K, V>()
    operator fun get(k: K): V { val v = got.remove(k) ?: run { while (got.size >= most) got.remove(got.keys.first()); make(k) }; got[k] = v; return v }
    val size: Int get() = got.size
}

/** Colocar un trozo dentro de la imagen. */
object VideoFrames {
    /** Lo que mide el trozo ya girado y ampliado, en píxeles de [p]. */
    fun box(c: VideoClip, s: VideoSource, p: VideoPlan): Pair<Float, Float> = VideoPlan.of(VideoEdit(listOf(c)), listOf(s), like = p)!!.parts[0].let { it.w to it.h }
    /** Un cuarto a la derecha de lo que se ve: con el espejo puesto, que va después, son tres. */
    fun turn(c: VideoClip) = c.copy(turns = c.turns + if (c.flip) 3 else 1, cx = 0.5f, cy = 0.5f)
    /** Refleja lo que se ve: si la imagen no cabe a lo ancho, se sigue viendo la misma parte. */
    fun mirror(c: VideoClip, s: VideoSource, p: VideoPlan) = c.copy(flip = !c.flip, cx = if (box(c, s, p).first > p.width) 1f - c.cx else c.cx)
    /** Tras arrastrar [dx] y [dy], en partes de la imagen, y ampliar [zoom]. El dedo lleva la imagen, sobre o falte sitio. */
    fun drag(c: VideoClip, s: VideoSource?, p: VideoPlan, dx: Float, dy: Float, zoom: Float): VideoClip {
        val z = c.copy(zoom = c.zoom * zoom).clamped(); val (w, h) = box(z, s ?: return c, p); val fx = p.width - w; val fy = p.height - h
        return z.copy(cx = if (abs(fx) < 2f) z.cx else z.cx + dx * p.width / fx, cy = if (abs(fy) < 2f) z.cy else z.cy + dy * p.height / fy).clamped()
    }
}

/** El vídeo en el iPhone (AVFoundation). Todo lo de aquí tarda: fuera del hilo principal. Los archivos nunca se cargan enteros en memoria. */
internal expect object VideoEngine {
    /** Falso donde no existe: entonces no se ofrece. */
    val available: Boolean
    /** Falso si no se puede cambiar el color: entonces no se ofrece. */
    val paints: Boolean
    /** Lo que es el vídeo de [path] ([VideoSource.file] es su nombre), o por qué no se puede usar. */
    fun info(path: String): Pair<VideoSource?, String?>
    /** Lo que dura el audio de [path], o por qué no se puede usar. */
    fun sound(path: String): Pair<Long?, String?>
    /** Saca a [out], en M4A, lo que suena en el vídeo [path] de [from] a [to], para que dure [long]: cuánto después de [from] empieza, ya a esa velocidad, o por qué no se puede. */
    fun lift(path: String, from: Long, to: Long, long: Long, out: String, go: () -> Boolean): Pair<Long?, String?>
    /** Lo fuerte que suena el audio de [path] en cada [step], en dB sobre lo máximo; null si no se puede leer. */
    fun levels(path: String, step: Long): List<Float>?
    /** Los fotogramas de [path] en [times], en JPEG y con ese lado mayor, según van saliendo. [go]: falso cuando ya no hacen falta. */
    fun frames(path: String, times: List<Long>, side: Int, go: () -> Boolean, each: (Long, ByteArray) -> Unit)
    /** El fotograma justo de [t], en JPEG, aunque tarde más: [frames] puede dar uno de al lado. Null si no se puede leer. */
    fun frameAt(path: String, t: Long, side: Int, go: () -> Boolean): ByteArray?
    /** Escribe en [path] un vídeo negro y mudo que dura [long], para poner debajo de lo que no lleva ningún vídeo. [go]: falso para dejarlo. Null si ha ido bien, o el motivo. */
    fun blank(path: String, long: Long, go: () -> Boolean): String?
    /** Escribe [plan] en [out]; [dir] es la carpeta de los archivos y [bits], los que se piden por segundo para la imagen, de media; [draw], quien dibuja las capas de [VideoPlan.over], si hay. Null si ha ido bien, o el motivo. [progress], de 0 a 1. */
    fun export(plan: VideoPlan, dir: String, out: String, bits: Int, draw: VideoDraw?, go: () -> Boolean, progress: (Float) -> Unit): String?
}

/** La pantalla no se apaga sola mientras lo pida alguno. En el hilo de la interfaz. */
internal expect fun keepAwake(who: Any, on: Boolean)

/** La vista previa. Todo en el hilo de la interfaz. */
internal interface VideoPlayer {
    /** Cambia lo que se ve sin moverse de [at]. */
    fun load(plan: VideoPlan, dir: String, at: Long)
    /** Cambia cómo se ve y se oye, sin parar: [plan] tiene los mismos trozos ([VideoPlan.sameCuts]) que el último de [load]. */
    fun look(plan: VideoPlan)
    fun play()
    fun pause()
    /** Va al fotograma exacto. Si se piden muchos seguidos, el último siempre llega. */
    fun seek(t: Long)
    /** Por dónde va justo ahora, reproduciendo; null si no se sabe. Los avisos llegan unas 30 veces por segundo, y entre dos ya ha avanzado. */
    val now: Long? get() = null
    /** Se está grabando la voz a la vez, o ya no. Con [quiet], sin sonido: por el altavoz se colaría en el micrófono. */
    fun record(on: Boolean, quiet: Boolean)
    fun release()
    /** No se puede poner el ecualizador a algo de lo que suena: se oye sin él. */
    val untoned: Boolean get() = false
}

/**
 * Qué hacer cuando iOS falla al dibujar la vista previa (avisa y se queda en blanco): volver a prepararla, cada vez con más espera, y a la
 * cuarta decirlo. Pasó en el iPhone simulado con iOS 26.5, sin color (52172047365, error -19230).
 */
internal class VideoRetry(private val now: () -> Long = { Store.now() }) {
    private var used = 0; private var last = 0L
    /** Cuánto esperar antes de probar otra vez, en milisegundos; null si ya no se prueba más. */
    fun next(): Long? { val t = now(); if (t - last > CALM) used = 0; last = t; return WAITS.getOrNull(used++) }
    fun reset() { used = 0; last = 0 }
    private companion object { val WAITS = listOf(200L, 600L, 1500L)
        /** Tanto tiempo sin fallar es empezar de nuevo. */
        const val CALM = 15_000L }
}

/** [onTime]: por dónde va mientras se reproduce. [onEnd]: ha llegado al final, o iOS lo ha parado. [onError]: no se puede ver. */
internal expect fun videoPlayer(onTime: (Long) -> Unit, onEnd: () -> Unit, onError: (String) -> Unit): VideoPlayer
