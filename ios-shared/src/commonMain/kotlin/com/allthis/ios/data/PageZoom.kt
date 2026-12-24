package com.allthis.ios.data

import kotlin.math.max
import kotlin.math.min

/** Cómo se ve una página de [iw] por [ih] en un hueco de [vw] por [vh]. [scale]: 1, entera. [x], [y]: dónde cae su esquina. Nunca se sale del hueco ni deja sitio vacío si no hace falta. */
data class PageZoom(val vw: Float, val vh: Float, val iw: Float, val ih: Float, val scale: Float = 1f, val x: Float = 0f, val y: Float = 0f) {
    val width: Float get() = iw * min(vw / iw, vh / ih) * scale
    val height: Float get() = ih * min(vw / iw, vh / ih) * scale
    private fun kept(): PageZoom {
        fun edge(at: Float, view: Float, size: Float) = if (size <= view) (view - size) / 2 else at.coerceIn(view - size, 0f)
        return copy(x = edge(x, vw, width), y = edge(y, vh, height)) }

    /** Amplía [by] veces alrededor de un punto del hueco, y arrastra. */
    fun zoom(by: Float, cx: Float = vw / 2, cy: Float = vh / 2, dx: Float = 0f, dy: Float = 0f): PageZoom {
        if (!by.isFinite() || by <= 0) return this; val s = (scale * by).coerceIn(1f, MOST); val k = s / scale; return copy(scale = s, x = cx - (cx - x) * k + dx, y = cy - (cy - y) * k + dy).kept() }
    /** Lleva [b] al centro, con algo de alrededor para reconocerlo. */
    fun show(b: PageBox): PageZoom { val one = copy(scale = 1f); val s = min(0.92f * vw / max(1f, b.width * one.width), 0.4f * vh / max(1f, b.height * one.height)).coerceIn(1f, NEAR)
        val z = copy(scale = s); return z.copy(x = vw / 2 - (b.left + b.width / 2) * z.width, y = vh / 2 - (b.top + b.height / 2) * z.height).kept() }
    /** Lo mismo que se veía en el centro, con otro hueco (al girar el iPhone). */
    fun resized(w: Float, h: Float): PageZoom { if (w == vw && h == vh) return this; val cx = (vw / 2 - x) / width; val cy = (vh / 2 - y) / height; val z = copy(vw = w, vh = h); return z.copy(x = w / 2 - cx * z.width, y = h / 2 - cy * z.height).kept() }

    companion object {
        const val MOST = 8f
        private const val NEAR = 4f
        fun whole(vw: Float, vh: Float, iw: Float, ih: Float) = PageZoom(vw, vh, iw, ih).kept()
        /** Lo que envuelve a todas. */
        fun around(l: List<PageBox>): PageBox? { if (l.isEmpty()) return null; val x = l.minOf { it.left }; val y = l.minOf { it.top }; return PageBox(x, y, l.maxOf { it.left + it.width } - x, l.maxOf { it.top + it.height } - y) }
    }
}

/** Dónde se ve un cambio en su página. [boxes]: lo que se puede marcar. [unplaced]: hay algo suyo sin sitio conocido. [hidden]: hay algo suyo fuera de los bordes de la hoja. [rough]: algún sitio es aproximado. [pages]: las que ocupa el cambio, si es más de una. [repeated]: es una línea que sale en varias páginas; lo marcado es solo una de las veces, y puede ser igual en las dos versiones. */
data class PageSpots(val boxes: List<PageBox> = emptyList(), val unplaced: Boolean = false, val hidden: Boolean = false, val rough: Boolean = false, val pages: IntRange? = null, val repeated: Boolean = false) {
    /** Todo el cambio está marcado en esta página. */
    val all: Boolean get() = boxes.isNotEmpty() && !unplaced && !hidden && pages == null && !repeated

    companion object {
        /** [lines]: las líneas del cambio en esa página. Un PDF puede guardar texto en el margen que recorta: no se ve, y no se puede dar por marcado. */
        fun of(lines: List<PageLine>, pages: IntRange? = null, repeated: Boolean = false): PageSpots {
            val said = lines.filter { it.text.isNotBlank() }; val at = said.map { l -> l.parts.ifEmpty { listOfNotNull(l.box) } }; val all = at.flatten(); val seen = all.map(::inside)
            return PageSpots(seen.filterNotNull().distinct(), at.any { it.isEmpty() }, all.indices.any { cut(all[it], seen[it]) }, said.any { it.rough }, pages?.takeIf { lines.isNotEmpty() && it.first < it.last }, repeated)
        }
        private fun inside(b: PageBox): PageBox? { val l = max(0f, b.left); val t = max(0f, b.top); val r = min(1f, b.left + b.width); val d = min(1f, b.top + b.height); return if (r < l || d < t || l >= 1f || t >= 1f || r <= 0f || d <= 0f) null else if (l == b.left && t == b.top && r < 1f && d < 1f) b else PageBox(l, t, r - l, d - t) }
        /** Un pelo que asoma no esconde nada, pero al final de un renglón largo cabe un importe: menos de lo que mide una letra. Una nota o un renglón en vertical pueden ser altos. */
        private fun cut(b: PageBox, seen: PageBox?) = seen == null || b.width - seen.width > 0.005f || b.height - seen.height > min(b.height * 0.25f, 0.005f)
    }
}
