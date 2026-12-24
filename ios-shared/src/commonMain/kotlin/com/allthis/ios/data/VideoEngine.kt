package com.allthis.ios.data

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Qué se ve y se oye, y cuándo: lo mismo para la vista previa y para exportar. [width] × [height] es lo que sale; [frame], lo que dura un
 * fotograma. Cada trozo se ve entero dentro, centrado sobre negro.
 */
data class VideoPlan(val width: Int, val height: Int, val frame: Long, val parts: List<Part>) {
    /** De [from] a [to] del archivo, desde [start] y durante [length] en el resultado. [x], [y], [w] y [h]: dónde va, en píxeles, contando desde arriba. */
    data class Part(val file: String, val start: Long, val length: Long, val from: Long, val to: Long, val x: Float, val y: Float, val w: Float, val h: Float, val volume: Float)
    val duration: Long get() = parts.lastOrNull()?.let { it.start + it.length } ?: 0

    companion object {
        /** Lado mayor de lo que se exporta: 4K. */
        const val SIDE = 3840
        /** El tamaño es el del primer trozo, y los fotogramas, los del que más tenga, hasta 60 por segundo. Null si no hay nada. */
        fun of(e: VideoEdit, sources: List<VideoSource>, side: Int = SIDE): VideoPlan? {
            val by = sources.associateBy { it.file }; val l = e.clips.mapNotNull { c -> by[c.file]?.let { c to it } }; val first = l.firstOrNull()?.second ?: return null
            val k = min(1.0, side / max(first.width, first.height).toDouble())
            // HEVC y H.264 guardan el color de dos en dos píxeles: medidas pares.
            fun even(v: Int) = max(2, (v * k / 2).roundToInt() * 2)
            val w = even(first.width); val h = even(first.height); var at = 0L
            return VideoPlan(w, h, l.minOf { it.second.frame }.coerceAtLeast(VideoTime.SECOND / 60), l.map { (c, s) ->
                val z = min(w / s.width.toFloat(), h / s.height.toFloat()); val pw = s.width * z; val ph = s.height * z
                // Un par de píxeles de diferencia por redondear no dejan una raya negra.
                val fw = if (w - pw < 2.5f) w.toFloat() else pw; val fh = if (h - ph < 2.5f) h.toFloat() else ph
                Part(c.file, at, c.length, c.from, c.to, (w - fw) / 2, (h - fh) / 2, fw, fh, c.volume).also { at += c.length }
            })
        }
    }
}

/** El vídeo en el iPhone (AVFoundation). Todo lo de aquí tarda: fuera del hilo principal. Los archivos nunca se cargan enteros en memoria. */
internal expect object VideoEngine {
    /** Falso donde no existe: entonces no se ofrece. */
    val available: Boolean
    /** Lo que es el vídeo de [path] ([VideoSource.file] es su nombre), o por qué no se puede usar. */
    fun info(path: String): Pair<VideoSource?, String?>
    /** Los fotogramas de [path] en [times], en JPEG y con ese lado mayor, según van saliendo. [go]: falso cuando ya no hacen falta. */
    fun frames(path: String, times: List<Long>, side: Int, go: () -> Boolean, each: (Long, ByteArray) -> Unit)
    /** Escribe [plan] en [out]; [dir] es la carpeta de los archivos. Null si ha ido bien, o el motivo. [progress], de 0 a 1. */
    fun export(plan: VideoPlan, dir: String, out: String, go: () -> Boolean, progress: (Float) -> Unit): String?
}

/** La vista previa. Todo en el hilo de la interfaz. */
internal interface VideoPlayer {
    /** Cambia lo que se ve sin moverse de [at]. */
    fun load(plan: VideoPlan, dir: String, at: Long)
    fun play()
    fun pause()
    /** Va al fotograma exacto. Si se piden muchos seguidos, el último siempre llega. */
    fun seek(t: Long)
    fun release()
}

/** [onTime]: por dónde va mientras se reproduce. [onEnd]: ha llegado al final, o iOS lo ha parado. [onError]: no se puede ver. */
internal expect fun videoPlayer(onTime: (Long) -> Unit, onEnd: () -> Unit, onError: (String) -> Unit): VideoPlayer
