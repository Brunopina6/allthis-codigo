package com.allthis.ios.data

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** El tamaño de lo exportado, por su lado corto en píxeles: 1080p es 1920 × 1080 tumbado y 1080 × 1920 de pie. Null, el del original sin agrandar. */
enum class VideoSize(val label: String, val short: Int?, val key: String) { FULL("Original, hasta 4K", null, "original"), P720("720p", 720, "720"), P1080("1080p", 1080, "1080"), P1440("1440p (QHD)", 1440, "1440"), P2160("4K (2160p)", 2160, "2160") }

/** Lo que se gasta en la imagen, aparte del tamaño. [base]: bits por segundo a 1920 × 1080 y 30 fotogramas. */
enum class VideoWeight(val label: String, val note: String, val base: Int, val key: String) {
    HIGH("Alta", "La que mejor conserva el vídeo. Es la que más pesa.", 16_000_000, "alta"),
    NORMAL("Normal", "Pesa menos que Alta.", 8_000_000, "normal"),
    LIGHT("Ligera", "La que menos pesa. Se puede notar, sobre todo con mucho movimiento.", 4_000_000, "ligera"),
}

/** Cuánto pesa y cuánto se agranda lo que se va a exportar. Son cuentas: lo que hace el codificador del iPhone solo se sabe al terminar. */
internal object VideoSizes {
    /** AAC en estéreo, en bits por segundo. */
    const val SOUND = 192_000

    /**
     * Los bits por segundo que se piden para la imagen. Con más píxeles hacen falta más, pero no en proporción: el exponente sale de las tablas
     * públicas de Apple para HLS, y el doble de fotogramas cuesta la mitad más, como en las de YouTube. El tope es el del nivel de HEVC que lee casi todo.
     */
    fun bits(p: VideoPlan, w: VideoWeight): Int {
        val fps = VideoTime.SECOND.toDouble() / p.frame; val f = if (fps <= 30) fps / 30 else 1 + (fps - 30) / 60
        val raw = w.base * (p.width.toDouble() * p.height / (1920 * 1080)).pow(0.75) * f
        return (min(raw, if (fps <= 30.5) 40e6 else 60e6).let { max(it, 500_000.0) } / 100_000).roundToInt() * 100_000
    }

    /** Si va a haber sonido: música, o algún trozo que lo tenga, aunque esté a cero. */
    fun sounds(p: VideoPlan, sources: List<VideoSource>) = p.heard.isNotEmpty() || sources.filter { it.sound }.map { it.file }.let { l -> (p.parts + p.tops.map { it.part }).any { it.file in l } }

    /** Lo que pesaría si el codificador diera de media justo lo pedido: puede quedarse corto o pasarse. */
    fun bytes(p: VideoPlan, w: VideoWeight, sound: Boolean): Long = ((bits(p, w).toDouble() + if (sound) SOUND else 0) * p.duration / VideoTime.SECOND / 8 * 1.01).toLong()

    /** Lo que se necesita libre: con margen, porque el peso no es exacto, y dos veces: al cerrarlo puede volver a escribirse, y después Fotos hace su copia. */
    fun room(p: VideoPlan, w: VideoWeight, sound: Boolean): Long = bytes(p, w, sound) * 5 / 4 * 2 + 50_000_000 + if (sound) aside(p) else 0
    /** El sonido de los trozos a otra velocidad se prepara aparte, sin comprimir: 192 000 bytes por segundo, y a la vez el original del que se hace. */
    private fun aside(p: VideoPlan): Long = (p.parts + p.tops.map { it.part }).filter { it.sped && it.volume > 0f }.let { l -> (l.sumOf { it.length } + (l.maxOfOrNull { it.to - it.from } ?: 0)) * 192_000 / VideoTime.SECOND }

    /** Cuánto se agranda cada trozo respecto a su archivo: el tamaño, el encuadre y el zoom juntos. */
    private fun grown(p: VideoPlan, sources: List<VideoSource>): List<Float> { val by = sources.associateBy { it.file }; return p.parts.map { t -> val s = by[t.file] ?: return@map 1f; t.w / if (t.turns % 2 == 1) s.height else s.width } }

    /** Lo que hay que saber antes de exportar si la imagen se agranda; null si no se agranda. [whole]: el mismo montaje a su tamaño. */
    fun stretched(p: VideoPlan, whole: VideoPlan, sources: List<VideoSource>): String? {
        val now = grown(p, sources); val then = grown(whole, sources); val all = now.size
        val big = now.count { it > 1.02f }; val more = now.indices.count { now[it] > 1.02f && now[it] > then[it] * 1.02f }
        fun some(n: Int) = if (n == all) "la imagen: se ve más grande, pero no gana detalle." else if (n == 1) "1 de los $all trozos. No gana detalle." else "$n de los $all trozos. No ganan detalle."
        return if (more > 0) "Este tamaño agranda ${some(more)}" else if (big > 0) "El encuadre agranda ${some(big)}" else null
    }

    /** Los que caben en 4K con esa forma. */
    fun fitting(e: VideoEdit, sources: List<VideoSource>) = VideoSize.entries.filter { it.short == null || VideoPlan.of(e, sources, exact = it.short) != null }
}
