package com.allthis.ios.data

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

// Estudio de diseño, entrega D6: llevar un diseño a otra medida. Aquí se coloca todo; medir los textos es cosa de ui/DesignDraw.kt.

/** Cómo se lleva un diseño a otra medida. */
enum class DesignFit(val label: String, val hint: String) {
    SPREAD("Repartir", "Ocupa todo el lienzo nuevo. Las fotos llenan su marco, así que puede verse otra parte de ellas."),
    WHOLE("Tal cual", "Todo junto y centrado, sin repartirlo. Lo que tocaba un borde sigue en él, y puede quedar fondo libre alrededor."),
}

object DesignAdapt {
    /** Cuánto puede crecer una letra por encima de lo que encoge el lado que más encoge. */
    private const val GROW = 1.6f
    /** Una letra por debajo de esta parte del lado corto cuesta de leer. */
    private const val TINY = 0.018f

    /**
     * [p] en un lienzo de [w] × [h]. Los centros se reparten en proporción y nada crece más que su sitio. Lo que perdería la forma (un
     * círculo, algo girado, un grupo, un logo) cambia de tamaño sin deformarse, y lo que lleva dentro va con él. Si así dos cosas que no
     * se pisaban empiezan a pisarse, van juntas; lo que aun así quede lo cuenta [clashes]. Los textos salen con el alto que pueden ocupar:
     * hay que medirlos y pasar por [release]. [letters]: lo que ocupan de verdad las letras de un texto, que suele ser menos que su caja.
     */
    fun page(p: DesignPage, w: Int, h: Int, fit: DesignFit, letters: (DesignItem) -> DesignBox? = { null }): DesignPage {
        val s = minOf(w.toFloat() / p.width, h.toFloat() / p.height)
        // En «Tal cual», el fondo libre que queda a cada lado.
        val free = if (fit == DesignFit.WHOLE) (w - p.width * s) / 2 / s to (h - p.height * s) / 2 / s else 0f to 0f
        var blocks = blocks(p, letters, free); var q = place(p, w, h, fit, blocks); val over by lazy { over(p) }
        repeat(6) { val l = clashes(p, q, letters); if (l.isEmpty()) return q; blocks = joined(p, blocks, l, over); q = place(p, w, h, fit, blocks) }
        return q
    }

    private fun place(p: DesignPage, w: Int, h: Int, fit: DesignFit, blocks: Map<Int, DesignBox>): DesignPage {
        val sx = w.toFloat() / p.width; val sy = h.toFloat() / p.height; val s = minOf(sx, sy)
        val kx = if (fit == DesignFit.WHOLE) s else sx; val ky = if (fit == DesignFit.WHOLE) s else sy
        val ox = (w - p.width * kx) / 2; val oy = (h - p.height * ky) / 2; val near = near(p)
        // Lo que llega al borde del lienzo sigue llegando.
        fun edge(v: Float, total: Int, k: Float, o: Float, new: Int) = when { v <= near -> v * k; v >= total - near -> new + (v - total) * k; else -> o + v * k }
        /** Centro nuevo de lo que no se estira: si tocaba un borde (o se salía por él), sigue igual en ese borde. */
        fun held(lo: Float, hi: Float, total: Int, k: Float, o: Float, new: Int, s: Float): Float { val half = (hi - lo) * s / 2; val a = lo <= near; val b = hi >= total - near; return if (a && !b) lo * s + half else if (b && !a) new + (hi - total) * s - half else o + (lo + hi) / 2 * k }
        /** Lo que cruza el lienzo de lado a lado lo sigue cruzando, aunque vaya con otras cosas. */
        fun across(i: DesignItem, at: DesignItem): DesignItem {
            if (i.kind == DesignKind.TEXT || i.rotation != 0f || i.cut != null || i.art != null || i.code != null || i.trace != null || i.shape !in setOf(DesignShape.RECT, DesignShape.ROUND, DesignShape.LINE)) return at
            val l = i.x - i.w / 2; val r = i.x + i.w / 2; val t = i.y - i.h / 2; val d = i.y + i.h / 2; var out = at
            if (l <= near && r >= p.width - near) { val a = edge(l, p.width, kx, ox, w); val b = edge(r, p.width, kx, ox, w); out = out.copy(x = (a + b) / 2, w = b - a) }
            if (t <= near && d >= p.height - near) { val a = edge(t, p.height, ky, oy, h); val b = edge(d, p.height, ky, oy, h); out = out.copy(y = (a + b) / 2, h = b - a) }
            return out
        }
        return p.copy(width = w, height = h, items = p.items.map { i ->
            val b = blocks[i.id]
            Designs.sane(when {
                b != null -> { val cx = held(b.left, b.right, p.width, kx, ox, w, s); val cy = held(b.top, b.bottom, p.height, ky, oy, h, s); val at = i.copy(x = cx + (i.x - b.x) * s, y = cy + (i.y - b.y) * s, w = i.w * s, h = i.h * s); if (i.kind == DesignKind.TEXT) at.copy(fontSize = i.fontSize * s, room = i.room * s, roomFont = i.roomFont * s, bend = i.bend * s) else across(i, at) }
                i.kind == DesignKind.TEXT -> { val k = minOf(sqrt(kx * ky), s * GROW); val font = (if (i.room > 0) i.roomFont else i.fontSize) * k; i.copy(x = ox + i.x * kx, y = oy + i.y * ky, w = i.w * kx, h = i.h * ky, fontSize = font, roomFont = font, room = (if (i.room > 0) i.room else i.h) * ky) }
                else -> { val l = edge(i.x - i.w / 2, p.width, kx, ox, w); val r = edge(i.x + i.w / 2, p.width, kx, ox, w); val t = edge(i.y - i.h / 2, p.height, ky, oy, h); val d = edge(i.y + i.h / 2, p.height, ky, oy, h); i.copy(x = (l + r) / 2, y = (t + d) / 2, w = r - l, h = d - t) }
            })
        })
    }

    /** Un texto que no encajaba en su sitio antes de adaptar tampoco se queda encajado después. */
    fun release(before: DesignPage, after: DesignPage) = after.copy(items = after.items.map { i -> if (i.kind == DesignKind.TEXT && before.item(i.id)?.room == 0f) i.copy(room = 0f, roomFont = 0f) else i })

    /** A esta distancia de un borde del lienzo ya lo toca. */
    private fun near(p: DesignPage) = minOf(p.width, p.height) * 0.004f

    /** Para cada objeto que no se puede estirar, el conjunto con el que cambia de tamaño. */
    private fun blocks(p: DesignPage, letters: (DesignItem) -> DesignBox?, free: Pair<Float, Float>): Map<Int, DesignBox> {
        val out = mutableMapOf<Int, DesignBox>(); val solid = mutableListOf<Pair<Int, DesignBox>>(); val near = near(p)
        fun left(b: DesignBox) = b.left <= near
        fun right(b: DesignBox) = b.right >= p.width - near
        fun up(b: DesignBox) = b.top <= near
        fun down(b: DesignBox) = b.bottom >= p.height - near
        /** Algo más fino que el fondo libre y pegado a un solo borde: estirado hasta él sería otra cosa. */
        fun thin(i: DesignItem): Boolean { if (i.kind == DesignKind.TEXT) return false; val b = p.box(setOf(i.id))!!; return left(b) != right(b) && b.w < free.first || up(b) != down(b) && b.h < free.second }
        /** Tres o más figuras iguales en fila (unos banderines) no se separan aunque las de los extremos toquen un borde. */
        fun row(i: DesignItem): Set<Int> { if (free == 0f to 0f || i.kind != DesignKind.SHAPE || i.group != 0) return setOf(i.id)
            val same = p.items.filter { it.kind == i.kind && it.group == 0 && it.shape == i.shape && it.art == i.art && abs(it.w - i.w) < 1 && abs(it.h - i.h) < 1 && it.rotation == i.rotation }
            return listOf(same.filter { abs(it.y - i.y) < 1 }, same.filter { abs(it.x - i.x) < 1 }).firstOrNull { it.size > 2 }?.map { it.id }?.toSet() ?: setOf(i.id) }
        p.items.forEachIndexed { n, i ->
            val own = when { i.group != 0 -> p.box(p.withGroup(i.id)); stiff(p, i) || thin(i) -> p.box(row(i)); else -> null }
            // Lo que va encima y dentro de otro se mueve con él: el número de un círculo, el texto de una estrella.
            val me = own ?: letters(i) ?: p.box(setOf(i.id))!!; val slack = minOf(p.width, p.height) * 0.01f
            val home = solid.filter { (at, b) -> at < n && me != b && me.left >= b.left - slack && me.top >= b.top - slack && me.right <= b.right + slack && me.bottom <= b.bottom + slack }.minByOrNull { it.second.w * it.second.h }?.second
            // Una figura que cruza el lienzo es más bien un fondo: lo que toca un borde sigue en su borde, con lo suyo.
            val free = home != null && (left(home) && right(home) && left(me) != right(me) || up(home) && down(home) && up(me) != down(me))
            val b = home.takeIf { !free } ?: own ?: if (free) me else return@forEachIndexed
            out[i.id] = b; solid += n to b
        }
        return out
    }

    /** [blocks] con cada pareja de [pairs] en un solo conjunto, y con lo que llevan encima. */
    private fun joined(p: DesignPage, blocks: Map<Int, DesignBox>, pairs: List<Pair<Int, Int>>, over: Map<Int, List<Int>>): Map<Int, DesignBox> {
        val out = blocks.toMutableMap(); val sets = blocks.keys.groupByTo(mutableMapOf()) { blocks.getValue(it) }
        for ((a, b) in pairs) {
            if (out[a] != null && out[a] == out[b]) continue
            val ids = mutableSetOf(a, b); val left = ArrayDeque(ids)
            while (left.isNotEmpty()) { val i = left.removeFirst(); (out[i]?.let(sets::get).orEmpty() + over[i].orEmpty()).forEach { if (ids.add(it)) left += it } }
            val l = ids.map { out[it] ?: p.box(setOf(it))!! }; val box = DesignBox(l.minOf { it.left }, l.minOf { it.top }, l.maxOf { it.right }, l.maxOf { it.bottom })
            ids.forEach { i -> out[i]?.let(sets::remove) }; ids.forEach { out[it] = box }; sets[box] = ids.toMutableList()
        }
        return out
    }

    /** Lo que cada objeto lleva encima y dentro. */
    private fun over(p: DesignPage): Map<Int, List<Int>> { val l = p.items.map { it.id to p.box(setOf(it.id))!! }
        return l.indices.associate { n -> val b = l[n].second; l[n].first to l.drop(n + 1).filter { (_, me) -> me.left >= b.left && me.right <= b.right && me.top >= b.top && me.bottom <= b.bottom }.map { it.first } } }

    /** Parejas de objetos de [q] que se pisan y en [p] no se pisaban. */
    fun clashes(p: DesignPage, q: DesignPage, letters: (DesignItem) -> DesignBox? = { null }): List<Pair<Int, Int>> {
        fun real(d: DesignPage) = d.items.associate { i -> i.id to (letters(i)?.let { i.copy(x = it.x, w = it.w) } ?: i) }
        val was = real(p); val now = real(q).values.toList(); val before = minOf(p.width, p.height) * 0.002f; val after = minOf(q.width, q.height) * 0.01f
        return now.indices.flatMap { n -> (n + 1 until now.size).mapNotNull { k -> val a = now[n]; val b = now[k]
            if (over(a, b) > after && was[a.id]?.let { x -> was[b.id]?.let { y -> over(x, y) <= before } } == true) a.id to b.id else null } }
    }

    /** Cuánto se meten uno en otro dos rectángulos, girados o no; cero o menos si no se tocan. */
    private fun over(a: DesignItem, b: DesignItem): Float = listOf(a.rotation, a.rotation + 90, b.rotation, b.rotation + 90).minOf { g ->
        val t = g * PI / 180
        fun half(i: DesignItem): Double { val r = i.rotation * PI / 180 - t; return (i.w * abs(cos(r)) + i.h * abs(sin(r))) / 2 }
        (half(a) + half(b) - abs((b.x - a.x) * cos(t) + (b.y - a.y) * sin(t))).toFloat()
    }

    /** Piezas de [q] que tenían que encoger más y ya están en lo mínimo: quedan mayores de lo que les toca. Una raya fina no cuenta. */
    fun stuck(p: DesignPage, q: DesignPage): Int {
        val s = minOf(q.width.toFloat() / p.width, q.height.toFloat() / p.height)
        return q.items.count { i -> val a = p.item(i.id); a != null && i.kind != DesignKind.TEXT && minOf(i.w, i.h) <= Designs.MIN_ITEM && minOf(a.w, a.h) * s < Designs.MIN_ITEM * 0.8f && maxOf(a.w, a.h) < 6 * minOf(a.w, a.h) }
    }

    private fun stiff(p: DesignPage, i: DesignItem): Boolean {
        if (i.rotation != 0f) return true
        // Estirar el marco de un recorte cortaría su silueta.
        if (i.cut != null) return true
        // Un texto en curva suele rodear a otra cosa: no se reparte ni se estira.
        if (i.kind == DesignKind.TEXT) return i.bent
        if (i.art != null || i.code != null || i.trace != null || i.shape.d != null || i.shape in setOf(DesignShape.ELLIPSE, DesignShape.TRIANGLE, DesignShape.STAR)) return true
        val small = i.w < p.width * 0.35f && i.h < p.height * 0.35f
        // Una foto pequeña que se ve entera suele ser un logo: recortarla lo estropearía.
        if (i.kind == DesignKind.IMAGE) return !i.empty && small && i.zoom == 1f && abs(i.w / i.h - i.fileW.toFloat() / i.fileH) < 0.02f * i.w / i.h
        return i.shape != DesignShape.LINE && small && i.w / i.h in 0.8f..1.25f
    }

    /** Textos de [q] que han encogido y ahora cuestan de leer. */
    fun tiny(p: DesignPage, q: DesignPage): Int {
        fun part(d: DesignPage, i: DesignItem) = i.fontSize / minOf(d.width, d.height)
        return q.items.count { i -> i.kind == DesignKind.TEXT && part(q, i) < TINY && p.item(i.id)?.let { part(p, it) > part(q, i) * 1.15f } == true }
    }

    /** Objetos que antes se veían enteros y ahora se salen del lienzo. */
    fun outside(p: DesignPage, q: DesignPage): Int {
        fun inside(d: DesignPage, i: DesignItem): Boolean { val b = d.box(setOf(i.id))!!; val e = minOf(d.width, d.height) * 0.01f; return b.left >= -e && b.top >= -e && b.right <= d.width + e && b.bottom <= d.height + e }
        return q.items.count { i -> !inside(q, i) && p.item(i.id)?.let { inside(p, it) } == true }
    }
}
