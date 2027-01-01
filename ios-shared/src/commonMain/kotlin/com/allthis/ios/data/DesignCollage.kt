package com.allthis.ios.data

import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

// Fotomontaje, bloque M6: repartir solas las fotos de una página. Todo se calcula con las medidas de las fotos; no mira lo que hay en ellas.

/** Cómo se reparten. Se guardan por su nombre: cambiar uno dejaría sin abrir los diseños que lo lleven. */
@Serializable
enum class CollageStyle(val label: String) { MOSAIC("Mosaico"), ROWS("Filas"), COLUMNS("Columnas"), HERO("Una grande"), GRID("Iguales"), LOOSE("Sueltas") }

/** [gap] y [margin]: de 0 a 1. [way]: cuál de las maneras del estilo, por su nombre; null, la mejor. [shift]: cuántos puestos avanza cada foto. */
@Serializable
data class CollageLook(val style: CollageStyle = CollageStyle.MOSAIC, val gap: Float = 0.25f, val margin: Float = 0.25f, val way: Int? = null, val shift: Int = 0) {
    fun sane() = copy(gap = fit(gap), margin = fit(margin), shift = shift.coerceIn(0, 9999))
    private fun fit(v: Float) = if (v.isNaN()) 0.25f else v.coerceIn(0f, 1f)
}

/** Un sitio: su centro, su tamaño y su giro. */
data class CollageSpot(val x: Double, val y: Double, val w: Double, val h: Double, val turn: Double = 0.0)

object Collages {
    /** Lo más que se elige de una vez, y lo más que se reparte en una página. */
    const val MOST = 20; const val MOST_SPREAD = 60
    /** Con todo al máximo, la separación y el margen, en partes del lado menor. */
    private const val WIDEST = 0.08
    /** El borde blanco de «Sueltas». Con un valor que nadie pone a mano, para poder quitarlo al cambiar de estilo sin tocar el que eligiera la persona. */
    internal const val PAPER = 0.0301f
    private const val MOST_WAYS = 6

    private class Box(val x: Double, val y: Double, val w: Double, val h: Double)
    /** Una manera de colocar: [id] es su nombre, que no cambia con la separación ni el margen. De las del mismo [team] solo se ofrece la mejor. */
    private class Plan(val id: Int, val team: Int = id, /** Los sitios que deja vacíos. */ val holes: Int = 0, val put: (Box, Double) -> List<CollageSpot>)

    private fun room(w: Int, h: Int, look: CollageLook): Pair<Box, Double> { val side = min(w, h).toDouble(); val m = side * WIDEST * part(look.margin); return Box(m, m, w - 2 * m, h - 2 * m) to side * WIDEST * part(look.gap) }
    private fun part(v: Float) = if (v.isNaN()) 0.0 else v.coerceIn(0f, 1f).toDouble()
    private val usual = CollageLook()

    /**
     * Las maneras de repartir fotos de estas proporciones (ancho entre alto) en [w] × [h], de la que menos recorta a la que más, con su nombre ([CollageLook.way]).
     * El orden se decide siempre con la separación y el margen normales: si no, al moverlos saltaría de una manera a otra.
     */
    fun ways(ratios: List<Double>, w: Int, h: Int, look: CollageLook): List<Pair<Int, List<CollageSpot>>> {
        if (ratios.isEmpty()) return emptyList()
        // Una panorámica o una tira muy alta se recortan algo antes que dejar a las demás en nada.
        val r = ratios.map { if (it.isNaN()) 1.0 else it.coerceIn(0.4, 2.5) }; val all = when (look.style) {
            CollageStyle.MOSAIC -> rows(r) + columns(r)
            CollageStyle.ROWS -> rows(r)
            CollageStyle.COLUMNS -> columns(r)
            CollageStyle.HERO -> hero(r)
            CollageStyle.GRID -> grid(r.size)
            CollageStyle.LOOSE -> (0 until MOST_WAYS).map { loose(r, w, h, it) }
        }
        val (box, gap) = room(w, h, usual); val loose = look.style == CollageStyle.LOOSE
        val rated = all.map { p -> val s = p.put(box, gap); Triple(p, s, if (loose) 0.0 else cost(r, s, look.style) + 0.3 * p.holes) }.groupBy { it.first.team }.map { (_, l) -> l.minBy { it.third } }.sortedBy { it.third }
        val kept = mutableListOf<Triple<Plan, List<CollageSpot>, Double>>()
        for (t in rated) if (kept.size < MOST_WAYS && kept.none { same(it.second, t.second) }) kept += t
        // La elegida sigue en la lista aunque, con las fotos en otro orden, ya no sea de las mejores.
        if (kept.none { it.first.team == look.way }) rated.firstOrNull { it.first.team == look.way }?.let { kept += it }
        val (b, g) = room(w, h, look); return kept.map { it.first.team to it.first.put(b, g) }
    }
    private fun same(a: List<CollageSpot>, b: List<CollageSpot>) = a.indices.all { n -> abs(a[n].x - b[n].x) < 1 && abs(a[n].y - b[n].y) < 1 && abs(a[n].w - b[n].w) < 1 && abs(a[n].h - b[n].h) < 1 }

    /** Lo que se pierde al recortar y, según el estilo, lo desiguales que quedan. */
    private fun cost(r: List<Double>, s: List<CollageSpot>, style: CollageStyle): Double { val lost = s.indices.sumOf { abs(ln(s[it].w / s[it].h / r[it])) } / s.size; val areas = s.map { it.w * it.h }
        // En «Una grande» lo es de verdad, y que las otras sean más pequeñas no cuenta en contra.
        return if (style == CollageStyle.HERO && s.size > 1) lost + (if (areas[0] < areas.drop(1).max() * 1.5) 5.0 else 0.0) + 0.1 * ln(areas.drop(1).let { it.max() / it.min() })
        else lost + 0.35 * ln(areas.max() / areas.min()) }

    /** En filas de arriba abajo, y dentro de cada una el ancho según la foto: todas pierden la misma parte. Una manera por cada número de filas. */
    private fun rows(r: List<Double>): List<Plan> = splits(r).mapIndexed { n, parts -> Plan(n + 1) { b, gap -> lines(parts, b, gap) } }
    private fun columns(r: List<Double>): List<Plan> = splits(r.map { 1 / it }).mapIndexed { n, parts -> Plan(COLUMNS + n + 1) { b, gap -> lines(parts, Box(b.y, b.x, b.h, b.w), gap).map { CollageSpot(it.y, it.x, it.h, it.w) } } }
    private const val COLUMNS = 1000
    private fun lines(parts: List<List<Double>>, b: Box, gap: Double): List<CollageSpot> {
        val dy = narrow(gap, parts.size, b.h); val tall = b.h - dy * (parts.size - 1); val natural = parts.map { p -> (b.w - narrow(gap, p.size, b.w) * (p.size - 1)) / p.sum() }; val all = natural.sum(); var y = b.y; val out = mutableListOf<CollageSpot>()
        parts.forEachIndexed { n, p -> val dx = narrow(gap, p.size, b.w); val h = tall * natural[n] / all; val wide = b.w - dx * (p.size - 1); val sum = p.sum(); var x = b.x
            p.forEach { q -> val w = wide * q / sum; out += CollageSpot(x + w / 2, y + h / 2, w, h); x += w + dx }; y += h + dy }
        return out
    }
    /** La separación, sin que entre todas se coman más de un tercio del sitio. */
    private fun narrow(gap: Double, n: Int, room: Double) = if (n < 2) gap else min(gap, room / 3 / (n - 1))

    /** [r] en 1, 2, 3… trozos seguidos que sumen lo más parecido posible. Como el total no cambia, basta con que la suma de sus cuadrados sea la menor. */
    private fun splits(r: List<Double>): List<List<List<Double>>> {
        val n = r.size; val sum = DoubleArray(n + 1); r.forEachIndexed { i, v -> sum[i + 1] = sum[i] + v }
        val best = Array(n + 1) { DoubleArray(n + 1) { Double.MAX_VALUE } }; val from = Array(n + 1) { IntArray(n + 1) }; best[0][0] = 0.0
        for (p in 1..n) for (e in p..n) for (s in p - 1 until e) { if (best[p - 1][s] == Double.MAX_VALUE) continue; val d = sum[e] - sum[s]; val c = best[p - 1][s] + d * d; if (c < best[p][e]) { best[p][e] = c; from[p][e] = s } }
        return (1..n).map { k -> val out = ArrayDeque<List<Double>>(); var e = n; for (p in k downTo 1) { val s = from[p][e]; out.addFirst(r.subList(s, e)); e = s }; out }
    }

    /** La primera, grande a un lado; las demás, en una tira. De cada lado, la que mejor quede. */
    private fun hero(r: List<Double>): List<Plan> {
        if (r.size == 1) return rows(r)
        val rest = r.drop(1).let { rows(it) + columns(it) }
        return (0 until 4).flatMap { at -> listOf(0.5, 0.58, 0.66, 0.74).flatMap { part -> rest.map { q -> Plan(q.id, at) { b, gap ->
            val across = at < 2; val long = if (across) b.w else b.h; val g = narrow(gap, 2, long); val big = (long - g) * part; val less = long - g - big; val first = at % 2 == 0
            val one = if (across) Box(if (first) b.x else b.x + less + g, b.y, big, b.h) else Box(b.x, if (first) b.y else b.y + less + g, b.w, big)
            val two = if (across) Box(if (first) b.x + big + g else b.x, b.y, less, b.h) else Box(b.x, if (first) b.y + big + g else b.y, b.w, less)
            listOf(CollageSpot(one.x + one.w / 2, one.y + one.h / 2, one.w, one.h)) + q.put(two, gap)
        } } } }
    }

    /** Todas del mismo tamaño, en [c] columnas. Si la última fila no se llena, va centrada. */
    private fun cells(n: Int, c: Int, b: Box, gap: Double): List<CollageSpot> { val k = ceil(n / c.toDouble()).toInt(); val dy = narrow(gap, k, b.h); val h = (b.h - dy * (k - 1)) / k; val dx = narrow(gap, c, b.w); val w = (b.w - dx * (c - 1)) / c
        return (0 until n).map { i -> val row = i / c; val out = (c - min(c, n - row * c)) * (w + dx) / 2; CollageSpot(b.x + out + (i % c) * (w + dx) + w / 2, b.y + row * (h + dy) + h / 2, w, h) } }
    private fun grid(n: Int): List<Plan> = (1..n).map { c -> Plan(c, holes = holes(n, c)) { b, gap -> cells(n, c, b, gap) } }
    private fun holes(n: Int, c: Int) = (n + c - 1) / c * c - n

    /** Como fotos en papel sobre una mesa: enteras, algo giradas y pisándose un poco. */
    private fun loose(r: List<Double>, w: Int, h: Int, seed: Int): Plan { val page = room(w, h, usual).first; val c = (1..r.size).minBy { cost(r, cells(r.size, it, page, 0.0), CollageStyle.GRID) + 0.3 * holes(r.size, it) }
        return Plan(seed) { b, _ -> val dice = Random(31 * seed + r.size)
            cells(r.size, c, b, 0.0).mapIndexed { n, s -> val area = s.w * s.h * (if (r.size == 1) 0.7 else 0.76); var pw = sqrt(area * r[n]); var ph = pw / r[n]
                val deg = dice.nextDouble(2.0, 9.0) * if ((n + seed) % 2 == 0) -1 else 1; val a = abs(deg) * PI / 180; fun halfW() = (pw * cos(a) + ph * sin(a)) / 2
                fun halfH() = (pw * sin(a) + ph * cos(a)) / 2
                val k = min(1.0, min(b.w / 2 / halfW(), b.h / 2 / halfH())); pw *= k; ph *= k; fun keep(v: Double, from: Double, long: Double, half: Double) = if (half * 2 >= long) from + long / 2 else v.coerceIn(from + half, from + long - half)
                CollageSpot(keep(s.x + s.w * dice.nextDouble(-0.05, 0.05), b.x, b.w, halfW()), keep(s.y + s.h * dice.nextDouble(-0.05, 0.05), b.y, b.h, halfH()), pw, ph, deg) } } }
}

/** Las fotos y los huecos que se pueden repartir: enteras, de frente y sin fijar. Si hay dos o más en [only], solo esas. */
fun DesignPage.spreadable(only: Set<Int> = emptySet()): List<DesignItem> = items.filter { it.kind == DesignKind.IMAGE && !it.locked && it.cut == null && it.tilt == null }.let { l -> l.filter { it.id in only }.takeIf { it.size > 1 } ?: l }

/** Las fotos en el orden en que ocupan los sitios. */
private fun DesignPage.queue(look: CollageLook, only: Set<Int>) = spreadable(only).let { l -> l.indices.map { l[(it + look.shift).mod(l.size)] } }

/** Las maneras de repartirlas con ese estilo, cada una con su nombre ([CollageLook.way]). */
fun DesignPage.ways(look: CollageLook, only: Set<Int> = emptySet()): List<Pair<Int, List<CollageSpot>>> = Collages.ways(queue(look, only).map { it.ratio }, width, height, look)

/** La página con sus fotos repartidas, y cómo se ha hecho. No cambia su orden ni el encuadre de cada una, así que repetirlo da lo mismo. */
fun DesignPage.spread(look: CollageLook, only: Set<Int> = emptySet()): DesignPage {
    val l = queue(look, only); if (l.isEmpty() || l.size > Collages.MOST_SPREAD) return this
    val ways = ways(look, only); val way = (ways.firstOrNull { it.first == look.way } ?: ways[0]).second
    val to = l.mapIndexed { i, p -> p.id to way[i] }.toMap(); val loose = look.style == CollageStyle.LOOSE
    return copy(collage = look, items = items.map { i -> val s = to[i.id] ?: return@map i
        val paper = if (loose && i.edge == 0f) i.copy(edge = Collages.PAPER, edgeColor = 0xFFFFFFFF) else if (!loose && i.edge == Collages.PAPER) i.copy(edge = 0f) else i
        Designs.sane(paper.copy(x = s.x.toFloat(), y = s.y.toFloat(), w = s.w.toFloat(), h = s.h.toFloat(), rotation = s.turn.toFloat())) })
}

/** Siguen como las dejó [DesignPage.collage]: nadie las ha movido después. */
fun DesignPage.isSpread(only: Set<Int> = emptySet()): Boolean = collage?.let { spread(it, only) == this } == true

/** Las que se reparten y tienen esquinas: un corazón o un círculo se quedan como están. */
fun DesignPage.cornered(only: Set<Int> = emptySet()): List<DesignItem> = spreadable(only).filter { it.shape == DesignShape.RECT || it.shape == DesignShape.ROUND }
/** Redondeadas, rectas o, si cada una va a su manera, null. */
fun DesignPage.rounded(only: Set<Int> = emptySet()): Boolean? = cornered(only).map { it.shape == DesignShape.ROUND }.distinct().singleOrNull()
fun DesignPage.rounded(on: Boolean, only: Set<Int>): DesignPage { val ids = cornered(only).map { it.id }.toSet(); return copy(items = items.map { if (it.id in ids) it.copy(shape = if (on) DesignShape.ROUND else DesignShape.RECT) else it }) }

private val DesignItem.ratio: Double get() = if (fileW > 0 && fileH > 0) fileW / fileH.toDouble() else 1.0
