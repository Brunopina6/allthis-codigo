package com.allthis.ios.data

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Lo que se ve la página en el vídeo del diseño. */
val DesignPage.lasts: Long get() = (time ?: DesignMovie.PAGE).coerceIn(DesignMovie.LEAST, DesignMovie.MOST)

/** [t] en el vídeo de todas, redondeado a medio segundo. Lo de siempre no se escribe. */
fun DesignPage.lasting(t: Long): DesignPage = copy(time = (((t + DesignMovie.STEP / 2) / DesignMovie.STEP) * DesignMovie.STEP).coerceIn(DesignMovie.LEAST, DesignMovie.MOST).takeIf { it != DesignMovie.PAGE })

/**
 * Un diseño como vídeo, sin sonido: cada página, quieta, el tiempo que diga, y de una a otra con su transición. Lo escribe el mismo motor que los demás vídeos: debajo va un vídeo negro
 * ([carrier]) y encima, como una capa opaca pegada a su trozo, la página entera.
 */
internal object DesignMovie {
    const val PAGE = 5 * VideoTime.SECOND; const val LEAST = VideoTime.SECOND; const val MOST = 30 * VideoTime.SECOND; const val STEP = VideoTime.SECOND / 2
    const val FRAME = VideoTime.SECOND / 30
    /** Con menos de lado corto, el iPhone puede no saber escribirlo. */
    const val THIN = 144
    /** Lados cortos que se ofrecen. Más, cuando se mida en un iPhone de verdad. */
    val SHORTS = listOf(720, 1080)
    const val CARRIER = "video-negro-30.mp4"

    /** Falso donde no hay con qué escribirlo: entonces no se ofrece. */
    val available: Boolean get() = VideoEngine.available && VideoEngine.paints

    /** Lo que mide el vídeo con ese lado corto: la forma es la de la primera página. Si es muy alargada, manda el lado largo. Null si aun así queda demasiado fina. */
    fun size(first: DesignPage, short: Int): Pair<Int, Int>? {
        val k = min(short / min(first.width, first.height).toDouble(), VideoPlan.SIDE / max(first.width, first.height).toDouble())
        fun even(v: Int) = max(2, (v * k / 2).roundToInt() * 2)
        return (even(first.width) to even(first.height)).takeIf { (w, h) -> min(w, h) >= THIN }
    }

    /** Lo que se ve cada una a la vez que la anterior, en fotogramas enteros; 0, corte seco. Si no cabe lo pedido, se acorta como en los vídeos. */
    fun laps(pages: List<DesignPage>): List<Long> = lapsOf(pages.map { it.lasts }, pages.map { it.pass }).map { (it / FRAME * FRAME).let { t -> if (t < VideoPass.LEAST) 0L else t } }
    fun long(pages: List<DesignPage>): Long = pages.sumOf { it.lasts } - laps(pages).sum()
    /** Cuándo empieza cada una: con transición, mientras la anterior aún se ve. */
    fun starts(pages: List<DesignPage>): List<Long> { val l = laps(pages); var t = 0L; return pages.mapIndexed { n, p -> (t - l[n]).also { t = it + p.lasts } } }
    /** La que se ve en [t]. */
    fun at(pages: List<DesignPage>, t: Long): Int = starts(pages).indexOfLast { it <= t }.coerceAtLeast(0)
    /** Cómo va en [t] la transición con la que entra la página [n]; null si ya ha entrado o si entra de golpe. [aspect]: el del vídeo. */
    fun crossing(pages: List<DesignPage>, n: Int, t: Long, aspect: Float): PassStep? { val long = laps(pages).getOrElse(n) { 0L }; val gone = t - starts(pages)[n]
        return if (n == 0 || gone !in 0 until long) null else pages[n].pass?.step((gone + FRAME / 2) / long.toFloat(), aspect) }

    /** Hay páginas con otra forma que la primera: salen enteras y centradas, con negro alrededor. */
    fun mixed(pages: List<DesignPage>): Boolean = pages.isNotEmpty() && size(pages[0], 1080)?.let { (w, h) -> pages.any { box(it, w, h).let { b -> b.w < w || b.h < h } } } == true

    /** Dónde cae una página, en píxeles. */
    data class Box(val x: Int, val y: Int, val w: Int, val h: Int)
    fun box(p: DesignPage, w: Int, h: Int): Box {
        val f = PhotoLayers.place(p, w, h); val pw = (p.width * f.k).roundToInt().coerceIn(1, w); val ph = (p.height * f.k).roundToInt().coerceIn(1, h)
        // Redondear a pares quita hasta un píxel del lado corto, que en uno alargado son varios del largo: eso no deja una raya negra.
        val near = 1 + ceil(max(w, h) / min(w, h).toDouble()).toInt()
        return if (w - pw <= near && h - ph <= near) Box(0, 0, w, h) else Box((w - pw) / 2, (h - ph) / 2, pw, ph)
    }

    /** La capa [VideoPlan.Over.id] es el puesto de la página en [pages]. Null si no hay o si es demasiado alargado. */
    fun plan(pages: List<DesignPage>, short: Int): VideoPlan? {
        val (w, h) = size(pages.firstOrNull() ?: return null, short) ?: return null; val at = starts(pages); val laps = laps(pages)
        return VideoPlan(w, h, FRAME, pages.mapIndexed { n, p -> VideoPlan.Part(CARRIER, at[n], p.lasts, 0, p.lasts, 0f, 0f, w.toFloat(), h.toFloat(), 0f, pass = if (laps[n] > 0) p.pass?.copy(length = laps[n]) else null) }, over = pages.mapIndexed { n, p -> VideoPlan.Over(n, at[n], p.lasts, part = n) })
    }

    /** En el tramo [s] de [plan] todos los fotogramas son iguales: una página quieta, sin nada que se mueva ni se cruce. Entonces basta con pintar uno. */
    fun still(plan: VideoPlan, s: VideoShot): Boolean = plan.parts[s.part].let { it.file == CARRIER && it.fx == null } && !s.cross && !s.lively && s.tops.isEmpty()

    /** El vídeo negro que va debajo, en la carpeta que iOS puede vaciar: si falta o no se entiende, se vuelve a hacer. Null si ha ido bien, o el motivo. Fuera del hilo principal y de uno en uno. */
    fun carrier(go: () -> Boolean): String? {
        val path = AppDisk.caches() + "/" + CARRIER
        fun good(p: String) = AppDisk.exists(p) && VideoEngine.info(p).first?.let { it.duration >= MOST } == true
        if (good(path)) return null
        val half = AppDisk.caches() + "/a-medias-" + CARRIER; AppDisk.delete(path); AppDisk.delete(half)
        VideoEngine.blank(half, MOST + VideoTime.SECOND, go)?.let { AppDisk.delete(half); return it }
        return if (good(half) && AppDisk.move(half, path)) null else { AppDisk.delete(half); "No se ha podido preparar el vídeo (¿falta espacio?)." }
    }
}
