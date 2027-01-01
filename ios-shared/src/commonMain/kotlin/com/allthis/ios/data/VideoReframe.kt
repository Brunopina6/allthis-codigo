package com.allthis.ios.data

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

// Pasar un montaje a otro formato trozo a trozo: qué parte de cada vídeo queda a la vista. Son cuentas, sin mirar lo que sale en la imagen: lo importante lo decide quien lo coloca.

/** Cómo se coloca un trozo de [file]. [u], [v]: qué punto de su imagen, ya girada y reflejada, queda en el centro, en partes de ella. No depende del formato: al cambiarlo, sigue en el centro si cabe. */
data class ReframeShot(val file: String, val fill: Boolean, val zoom: Float = 1f, val u: Float = 0.5f, val v: Float = 0.5f)

/** Un cambio de formato a medias: la forma nueva y los trozos que se han tocado, por su número. Los demás conservan en el centro lo que tenían. */
data class VideoReframe(val shape: String?, val shots: Map<Int, ReframeShot> = emptyMap()) {
    /** Lo que mide el resultado con la forma [of]. Null sin ningún vídeo que se pueda leer. */
    fun plan(e: VideoEdit, sources: List<VideoSource>, of: String? = shape): VideoPlan? { val c = e.clips.firstOrNull { c -> sources.any { it.file == c.file } } ?: return null; return VideoPlan.of(VideoEdit(listOf(c), of), sources, SIDE) }

    /** Cómo está colocado [c], se haya tocado o no. */
    fun shot(c: VideoClip, s: VideoSource, was: VideoPlan): ReframeShot = shots[c.id]?.takeIf { it.file == c.file } ?: seen(c, s, was)
    /** [c] como queda en [now]; [was], el formato que tenía. Sin tocar y en el mismo formato, tal cual. */
    fun clip(c: VideoClip, s: VideoSource, was: VideoPlan, now: VideoPlan): VideoClip {
        val q = shot(c, s, was); if (was.width == now.width && was.height == now.height && q == seen(c, s, was)) return c
        val z = c.copy(fill = q.fill, zoom = q.zoom).clamped(); val (w, h) = VideoFrames.box(z, s, now); return z.copy(cx = spot(now.width, w, q.u), cy = spot(now.height, h, q.v)).clamped()
    }
    fun onto(e: VideoEdit, sources: List<VideoSource>): VideoEdit { val was = plan(e, sources, e.shape) ?: return e; val now = plan(e, sources) ?: return e; val by = sources.associateBy { it.file }
        return e.copy(shape = shape, clips = e.clips.map { c -> by[c.file]?.let { clip(c, it, was, now) } ?: c }) }

    /** Si al aplicarlo cambia algo. [seen]: cómo estaba cada trozo. Solo mira lo tocado: se pregunta a cada paso del dedo. */
    fun changes(e: VideoEdit, seen: Map<Int, ReframeShot>) = shape != e.shape || shots.any { (id, q) -> seen[id]?.let { it.file == q.file && it != q } == true }
    /** Cómo está cada trozo antes de tocar nada. */
    fun before(e: VideoEdit, sources: List<VideoSource>): Map<Int, ReframeShot> { val was = plan(e, sources, e.shape) ?: return emptyMap(); val by = sources.associateBy { it.file }; return e.clips.mapNotNull { c -> by[c.file]?.let { c.id to seen(c, it, was) } }.toMap() }
    fun with(c: VideoClip, q: ReframeShot) = copy(shots = shots + (c.id to q))
    /** Todos llenando la imagen, con lo que cada uno tenía en el centro, o todos enteros, centrados y sin ampliar. */
    fun all(e: VideoEdit, sources: List<VideoSource>, fill: Boolean): VideoReframe { val was = plan(e, sources, e.shape) ?: return this; val by = sources.associateBy { it.file }
        return copy(shots = shots + e.clips.mapNotNull { c -> by[c.file]?.let { s -> c.id to shot(c, s, was).let { if (fill) it.copy(fill = true) else ReframeShot(c.file, false) } } }) }

    companion object {
        private const val SIDE = 1920
        /** Qué hay ahora en el centro de [c]. */
        internal fun seen(c: VideoClip, s: VideoSource, p: VideoPlan): ReframeShot { val (w, h) = VideoFrames.box(c, s, p); return ReframeShot(c.file, c.fill, c.zoom, centre(p.width, w, c.cx), centre(p.height, h, c.cy)) }
        /** Con [size] en una imagen de [room], colocada en [at] (de 0 a 1): qué punto suyo cae en el centro. Sin margen, el de en medio. */
        fun centre(room: Int, size: Float, at: Float): Float { val free = room - size; return if (abs(free) < 2f) 0.5f else (room / 2f - free * at) / size }
        /** Al revés: dónde colocarla para que [u] caiga en el centro o lo más cerca que se pueda. Si en el centro no había imagen, porque estaba pegada a un borde, sigue en ese borde. */
        fun spot(room: Int, size: Float, u: Float): Float { val free = room - size; return if (abs(free) < 2f || u.isNaN()) 0.5f else if (free < 0 && u !in 0f..1f) (if (u > 1f) 0f else 1f) else ((room / 2f - u * size) / free).coerceIn(0f, 1f) + 0f }
        /** [q] tras arrastrar la imagen [dx] y [dy], en partes de [p], y ampliar [zoom]. */
        fun drag(q: ReframeShot, c: VideoClip, s: VideoSource, p: VideoPlan, dx: Float, dy: Float, zoom: Float): ReframeShot {
            val z = (q.zoom * zoom).let { if (it.isNaN()) q.zoom else it.coerceIn(1f, VideoClip.ZOOM) }; val (w, h) = VideoFrames.box(c.copy(fill = q.fill, zoom = z), s, p)
            fun go(room: Int, size: Float, u: Float, d: Float): Float { val free = room - size; if (abs(free) < 2f) return u; val at = free * spot(room, size, u); return (room / 2f - (at + d * room).coerceIn(min(0f, free), max(0f, free))) / size }
            return q.copy(zoom = z, u = go(p.width, w, q.u, dx), v = go(p.height, h, q.v, dy)) }
        /** Los momentos del trozo que se miran para colocarlo: cerca del principio, en medio y cerca del final. */
        fun moments(c: VideoClip, s: VideoSource): List<Long> = listOf(0.05, 0.5, 0.95).map { k -> (c.from + ((c.to - c.from) * k).toLong()) / s.frame * s.frame }.map { it.coerceIn(c.from, max(c.from, c.to - 1)) }
    }
}
