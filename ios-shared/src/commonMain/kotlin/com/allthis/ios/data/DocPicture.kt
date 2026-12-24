package com.allthis.ios.data

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Un trozo de texto visto en una imagen. [box]: la caja recta que lo envuelve. [sure]: de 0 a 1, la seguridad que da el lector.
 * [words]: la caja de cada palabra, en su orden; vacía si no se sabe. [rough]: [box] está calculada a ojo.
 * [tilt]: cuánto baja el renglón por cada ancho de página, si la foto está torcida. [tall]: el alto de la letra, sin contar esa inclinación.
 */
data class SeenText(val text: String, val box: PageBox, val sure: Float = 1f, val tilt: Float = 0f, val tall: Float = box.height, val words: List<PageBox> = emptyList(), val rough: Boolean = false)

/**
 * Del texto suelto que el lector ve en un escaneo o en una foto, a líneas en orden. Se lee dos veces, con y sin corrección de idioma: la
 * corrección acierta más con las palabras, pero puede «arreglar» un número. Donde no coinciden no se elige: la línea queda en duda.
 */
object DocPicture {
    private const val UNSURE = 0.5f
    private val heading = Regex("^\\d{1,2}[.)ªº-]+\\s*\\p{L}{3,}")
    /** Un signo menos suelto delante de su cifra. */
    private val minus = Regex("(?<!\\S)[-−–]\\s*(?=[\\d€$£])")

    /** [read]: lo que se enseña. [raw]: la otra lectura, para comprobar; null si no se ha podido hacer. */
    fun lines(read: List<SeenText>, raw: List<SeenText>?): List<PageLine> {
        val a = read.filter { it.text.isNotBlank() }; val b = raw.orEmpty().filter { it.text.isNotBlank() }; val slope = slope(a + b); val fa = a.map { flat(it, slope) }; val fb = b.map { flat(it, slope) }
        // Una lectura puede partir en dos lo que la otra junta: se comparan los grupos que ocupan el mismo sitio, enteros.
        val group = IntArray(a.size + b.size) { it }; fun top(i: Int): Int { var x = i; while (group[x] != x) { group[x] = group[group[x]]; x = group[x] }; return x }
        for (i in a.indices) for (j in b.indices) if (level(fa[i], fb[j]) && (cover(fa[i], fb[j]) > 0.5f || cover(fb[j], fa[i]) > 0.5f)) group[top(a.size + j)] = top(i)
        val inA = a.indices.groupBy { top(it) }; val inB = b.indices.groupBy { top(a.size + it) }
        val pieces = inA.flatMap { (g, l) ->
            val mine = join(a, l); val other = inB[g]?.let { join(b, it) }; val doubt = when { other == null -> ""; !same(mine, other) -> other; l.any { a[it].sure < UNSURE } -> ""; else -> null }
            val more = if (doubt.isNullOrEmpty()) emptyList() else inB[g].orEmpty().map { b[it].box }; val rough = l.any { a[it].rough } || more.isNotEmpty() && inB[g].orEmpty().any { b[it].rough }; l.map { Seen(a[it].text, a[it].box, fa[it], g, doubt, more, rough) }
        } + inB.filter { it.key !in inA }.flatMap { (g, l) -> l.map { Seen(b[it].text, b[it].box, fb[it], g, "", rough = b[it].rough) } }
        return order(pieces).map { row ->
            val said = mutableSetOf<Int>(); val text = row.joinToString(" ") { it.text }
            val alt = row.mapNotNull { if (it.doubt.isNullOrEmpty()) it.text else if (said.add(it.group)) it.doubt else null }.joinToString(" "); val l = row.minOf { it.box.left }; val t = row.minOf { it.box.top }
            PageLine(text, PageBox(l, t, row.maxOf { it.box.left + it.box.width } - l, row.maxOf { it.box.top + it.box.height } - t), picture = true, doubt = if (row.all { it.doubt == null && !it.adrift }) null else if (alt == text) "" else alt, parts = row.flatMap { listOf(it.box) + it.more }.distinct(), rough = row.any { it.rough })
        }
    }

    /**
     * Lo de una imagen dentro de una página con texto propio: solo lo que ese texto no trae ya. [own]: sus palabras y dónde está cada una; sin
     * palabra, un sitio que ya se ha leído. El lector puede dar en un trozo «Total del alquiler: 850 €» cuando solo «850 €» es una imagen: se
     * quitan, en orden, las palabras que ya están, y las que sobran quedan como poco seguras. Si no se sabe el sitio de cada una, se calcula por el número de letras, y se dice.
     */
    fun extra(seen: List<SeenText>, own: List<SeenText>): List<SeenText> = seen.flatMap { s ->
        val y = s.box.top + s.box.height / 2; val step = s.box.width / max(1, s.text.length)
        val near = own.filter { val b = it.box; y >= b.top - 0.003f && y <= b.top + b.height + 0.003f && b.left + b.width > s.box.left - 0.02f && b.left < s.box.left + s.box.width + 0.02f }.sortedBy { it.box.left }; if (near.isEmpty()) return@flatMap listOf(s)
        val at = Regex("\\S+").findAll(s.text).toList(); val mine = at.map { key(it.value) }; val have = near.flatMap { o -> o.text.split(' ').filter { it.isNotBlank() }.map(::key) }
        val exact = s.words.size == at.size; fun place(k: Int) = if (exact) s.words[k] else PageBox(s.box.left + at[k].range.first * step, s.box.top, at[k].value.length * step, s.box.height)
        val n = at.size; val m = have.size; val best = Array(n + 1) { IntArray(m + 1) }; for (i in n - 1 downTo 0) for (j in m - 1 downTo 0) best[i][j] = if (mine[i] == have[j]) best[i + 1][j + 1] + 1 else max(best[i + 1][j], best[i][j + 1])
        val keep = BooleanArray(n); var i = 0; var j = 0; val extra = mutableListOf<Int>(); val lost = mutableListOf<String>()
        fun over(k: Int, l: List<SeenText>): Boolean { val x = place(k).let { it.left + it.width / 2 }; return l.any { x >= it.box.left - 0.004f && x <= it.box.left + it.box.width + 0.004f } }
        // Entre dos palabras que sí casan: si a la página le falta alguna de las suyas, puede ser esa misma, mal leída.
        fun settle() { for (k in extra) keep[k] = !over(k, near.filter { it.text.isBlank() }) && (lost.isEmpty() || !over(k, near) && lost.none { alike(it, mine[k]) }); extra.clear(); lost.clear() }
        while (i < n || j < m) if (i < n && j < m && mine[i] == have[j]) { settle(); i++; j++ } else if (j >= m || i < n && best[i + 1][j] >= best[i][j + 1]) extra += i++ else lost += have[j++]
        settle(); if (keep.all { it }) return@flatMap listOf(s)
        val out = mutableListOf<SeenText>(); var k = 0
        while (k < n) { if (!keep[k]) { k++; continue }; val f = k; while (k + 1 < n && keep[k + 1]) k++; val b = PageZoom.around((f..k).map(::place))!!; out += SeenText(s.text.substring(at[f].range.first, at[k].range.last + 1), b, 0f, s.tilt, min(s.tall, b.height), rough = !exact); k++ }
        out
    }
    private fun key(w: String) = if (w.any { it.isDigit() }) DocValues.tidy(w).lowercase().trim { it in ".,;:«»\"'“”()" } else DocValues.plain(w).ifEmpty { w }
    private fun alike(a: String, b: String) = (a + b).none { it.isDigit() } && edits(a, b) <= max(1, max(a.length, b.length) / 3)
    /** Cuántas letras hay que cambiar, poner o quitar. */
    private fun edits(a: String, b: String): Int { var row = IntArray(b.length + 1) { it }; for (i in a.indices) { val next = IntArray(b.length + 1); next[0] = i + 1; for (j in b.indices) next[j + 1] = min(min(next[j], row[j + 1]) + 1, row[j] + if (a[i] == b[j]) 0 else 1); row = next }; return row[b.length] }

    /** Un renglón que ya trae el PDF. [first] y [last]: dónde están su primera y su última letra, que dicen si está torcido. */
    fun leaning(text: String, box: PageBox, first: PageBox?, last: PageBox?): SeenText {
        if (first == null || last == null) return SeenText(text, box); val dx = last.left + last.width / 2 - first.left - first.width / 2; val tilt = if (dx > 0.15f) (last.top + last.height / 2 - first.top - first.height / 2) / dx else 0f
        val low = min(box.height, max(first.height, last.height) * 0.6f); return if (abs(tilt) > 0.25f) SeenText(text, box) else SeenText(text, box, 1f, tilt, (box.height - abs(tilt) * box.width).coerceIn(low, box.height))
    }

    /** [flat]: dónde quedaría con la foto derecha. [doubt]: null, segura; vacía, poco segura y sin otra lectura. */
    private class Seen(val text: String, val box: PageBox, val flat: PageBox, val group: Int, val doubt: String?, /** Dónde está la otra lectura, si dice otra cosa. */ val more: List<PageBox> = emptyList(), val rough: Boolean = false) {
        /** No está claro si es de una columna o de una fila de lado a lado: su sitio puede no ser ese. */
        var adrift = false
    }
    private fun join(all: List<SeenText>, l: List<Int>) = l.sortedBy { all[it].box.left }.joinToString(" ") { all[it].text }
    /** La inclinación de la foto: la de sus renglones largos, que es donde se mide bien. */
    private fun slope(all: List<SeenText>): Float { val l = all.sortedByDescending { it.box.width }.take(max(1, all.size / 3)).map { it.tilt }.sorted(); return if (l.isEmpty()) 0f else l[l.size / 2] }
    private fun flat(s: SeenText, slope: Float) = PageBox(s.box.left, s.box.top + s.box.height / 2 - slope * (s.box.left + s.box.width / 2) - s.tall / 2, s.box.width, s.tall)

    /** Dicen lo mismo: las mismas cifras, monedas y palabras que cambian el sentido, y las demás, una a una, iguales salvo tildes, mayúsculas y signos. Una sola letra ya puede ser otra palabra: «Marín» y «Martín», «vencido» y «vendido». */
    private fun same(a: String, b: String): Boolean {
        if (matter(a) != matter(b)) return false
        fun words(s: String) = s.split(' ').map { DocValues.plain(it) }.filter { it.isNotEmpty() }
        val x = words(a); val y = words(b); var i = 0; var j = 0
        while (i < x.size && j < y.size) { var p = x[i++]; var q = y[j++]
            // Una lectura puede partir una palabra que la otra junta.
            while (p != q) if (p.length < q.length && i < x.size) p += x[i++] else if (q.length < p.length && j < y.size) q += y[j++] else return false }
        return i == x.size && j == y.size
    }
    private fun matter(s: String): List<String> = s.replace(minus, "-").split(' ').filter { it.isNotBlank() }.mapNotNull { w -> if (w.any { it.isDigit() || it in "€$£%" }) w.trim { it in ".,;:«»\"'“”" }.lowercase() else DocValues.plain(w).takeIf { DocValues.matters(w) } }
    /** En el mismo renglón: una caja más alta de la cuenta no lo junta con el de al lado. */
    private fun level(a: PageBox, b: PageBox) = abs(a.top + a.height / 2 - b.top - b.height / 2) <= min(a.height, b.height) * 0.6f
    /** Qué parte de [a] cae dentro de [b]. */
    private fun cover(a: PageBox, b: PageBox): Float { val w = min(a.left + a.width, b.left + b.width) - max(a.left, b.left); val h = min(a.top + a.height, b.top + b.height) - max(a.top, b.top); val area = a.width * a.height; return if (w <= 0 || h <= 0 || area <= 0) 0f else w * h / area }
    private val Seen.right get() = flat.left + flat.width
    private val Seen.level get() = flat.top + flat.height / 2

    private class Gutter(val x: Float, val from: Float, val to: Float)
    private fun order(all: List<Seen>): List<List<Seen>> {
        val g = gutter(all) ?: return rows(all); val out = mutableListOf<List<Seen>>(); val held = mutableListOf<Seen>(); fun left(s: Seen) = s.flat.left + s.flat.width / 2 < g.x
        out += rows(all.filter { it.level < g.from }); fun flush() { out += rows(held.filter { left(it) }); out += rows(held.filter { !left(it) }); held.clear() }
        // Un título de lado a lado corta las dos columnas.
        for (s in all.filter { it.level in g.from..g.to }.sortedBy { it.level }) if (s.flat.left < g.x - 0.01f && s.right > g.x + 0.01f) { flush(); out += listOf(s) } else held += s
        flush(); out += rows(all.filter { it.level > g.to }); return out
    }

    /**
     * El pasillo entre dos columnas de texto corrido, y de dónde a dónde llega, o null. La columna de importes de una factura no lo es: sus
     * trozos son cortos y van con su línea. Por encima y por debajo del tramo con texto a los dos lados se lee por líneas.
     */
    private fun gutter(all: List<Seen>): Gutter? {
        fun long(l: List<Seen>) = l.filter { it.text.length >= 20 }
        val found = (30..70).map { it / 100f }.mapNotNull { x ->
            val l = long(all.filter { it.right <= x }); val r = long(all.filter { it.flat.left >= x }); if (l.size < 5 || r.size < 5) return@mapNotNull null
            val h = r.maxOf { it.flat.height }; val from = max(l.minOf { it.level }, r.minOf { it.level }) - h / 2; val to = min(l.maxOf { it.level }, r.maxOf { it.level }) + h / 2
            fun within(s: List<Seen>) = s.filter { it.level in from..to }
            val right = within(all.filter { it.flat.left >= x })
            if (within(l).size < 5 || within(r).size < 5 || within(r).size * 3 < right.size * 2) return@mapNotNull null
            val across = within(all).count { it.flat.left < x && it.right > x }; if (across * 4 > within(all).size) null else grow(all, l, r, Gutter(x, from, to), h) to across
        }
        val best = found.minOfOrNull { it.second }; return found.filter { it.second == best }.let { l -> l.getOrNull(l.size / 2)?.first }
    }

    /** El tramo empieza y acaba con renglones largos. Los que siguen, aunque sean cortos, son de las columnas si van al mismo paso y empiezan en su margen. */
    private fun grow(all: List<Seen>, l: List<Seen>, r: List<Seen>, g: Gutter, h: Float): Gutter {
        fun mid(v: List<Float>) = v.sorted().let { it[it.size / 2] }
        val ml = mid(l.map { it.flat.left }); val mr = mid(r.map { it.flat.left }); val steps = r.map { it.level }.sorted().zipWithNext { a, b -> b - a }.filter { it > h / 2 }; val pitch = if (steps.isEmpty()) h * 1.5f else mid(steps)
        fun fits(s: List<Seen>, m: Float): Boolean { val a = s.sortedBy { it.flat.left }; val x = (a.firstOrNull() ?: return true).flat.left - m; val room = if (a[0].text.any { it.isLetter() }) 0.06f else 0.015f; return x >= -0.02f && x <= room && a.zipWithNext().all { (p, q) -> q.flat.left - p.right < 0.04f } }
        // Un título en el centro de su columna, sin nada más en su renglón.
        val el = mid(l.map { it.right }); val er = mid(r.map { it.right })
        fun middle(s: List<Seen>, m: Float, e: Float) = s.size == 1 && (s[0].text[0].isLetter() || heading.containsMatchIn(s[0].text)) && s[0].flat.left >= m - 0.02f && s[0].right <= e + 0.02f && abs((s[0].flat.left + s[0].right - m - e) / 2) < 0.03f
        fun column(a: List<Seen>, b: List<Seen>): Boolean { val fa = fits(a, ml); val fb = fits(b, mr); if (fa && fb) return true; val wide = { s: List<Seen> -> s.isEmpty() || s.sumOf { it.text.length } >= 20 }
            return if (fa) middle(b, mr, er) && wide(a) else if (fb) middle(a, ml, el) && wide(b) else middle(a, ml, el) && middle(b, mr, er) }
        fun reach(down: Boolean): Float { val sign = if (down) 1 else -1; val start = if (down) g.to else g.from; var last = start - sign * h / 2; var end = start
            for (row in rows(all.filter { if (down) it.level > g.to else it.level < g.from }).sortedBy { sign * it.first().level }) { val near = row.minOf { sign * it.level }; val (a, b) = row.partition { it.flat.left + it.flat.width / 2 < g.x }
                if (near - sign * last > pitch * 2.2f || row.any { it.flat.left < g.x - 0.01f && it.right > g.x + 0.01f } || !column(a, b)) {
                    // Un importe a la derecha es una tabla; lo demás no se sabe, y no se calla.
                    if (near - sign * last <= pitch * 2.2f && row.none { it.flat.left < g.x - 0.01f && it.right > g.x + 0.01f } && (b.isEmpty() || b.any { p -> p.text.any { it.isLetter() } })) row.forEach { it.adrift = true }
                    if (sign * end >= near) end = sign * (near - h * 0.01f); break }
                last = sign * max(sign * last, row.maxOf { sign * it.level }); end = sign * max(sign * end, sign * last + h * 0.1f) }
            return if (sign * end < sign * start) start else end }
        return Gutter(g.x, reach(false), reach(true))
    }

    /** Trozos a la misma altura, de izquierda a derecha: cada uno sigue al que tiene al lado. */
    private fun rows(all: List<Seen>): List<List<Seen>> {
        val rows = mutableListOf<MutableList<Seen>>()
        for (s in all.sortedBy { it.flat.left }) {
            val near = rows.filter { r -> val e = r.last(); s.flat.left >= e.right - 0.01f && abs(e.level - s.level) < min(e.flat.height, s.flat.height) * 0.6f }.minByOrNull { abs(it.last().level - s.level) }
            if (near == null) rows += mutableListOf(s) else near += s
        }
        return rows.sortedBy { it.first().level }
    }
}
