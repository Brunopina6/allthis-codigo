package com.allthis.ios.data

import kotlinx.serialization.Serializable

/** Un trozo de un texto, de la letra [from] a la [to] (sin ella), con algo distinto del resto. Null: como el texto. [mark]: color detrás, como un subrayador. */
@Serializable
data class DesignRun(val from: Int, val to: Int, val color: Long? = null, val bold: Boolean? = null, val italic: Boolean? = null, val line: Boolean = false, val mark: Long? = null) {
    val plain get() = color == null && bold == null && italic == null && !line && mark == null
}

/** Estilo por palabras dentro de un mismo texto. */
object DesignWords {
    /** Trozos distintos en un texto. */
    const val MOST = 200

    /** Las palabras de [t]: de qué letra a cuál va cada una. */
    fun of(t: String): List<IntRange> { val out = mutableListOf<IntRange>(); var at = -1
        for (n in 0..t.length) if (n < t.length && !t[n].isWhitespace()) { if (at < 0) at = n } else if (at >= 0) { out += at until n; at = -1 }
        return out }

    /** ¿Cae [at] en medio de un emoji, que son dos signos? */
    private fun splits(t: String, at: Int) = at in 1 until t.length && t[at - 1].isHighSurrogate() && t[at].isLowSurrogate()

    /** Dentro de las letras de [t], en orden, sin pisarse, sin partir un emoji y sin los que no cambian nada. */
    fun sane(l: List<DesignRun>, t: String): List<DesignRun> { if (l.isEmpty()) return l; var end = 0; val out = mutableListOf<DesignRun>()
        for (r in l.sortedBy { it.from }) { val a = maxOf(if (splits(t, r.from)) r.from - 1 else r.from, end); val b = minOf(if (splits(t, r.to)) r.to + 1 else r.to, t.length); if (a >= b || r.plain) continue
            val was = out.lastOrNull(); if (was != null && was.to == a && was.copy(from = a, to = b) == r.copy(from = a, to = b)) out[out.lastIndex] = was.copy(to = b) else out += r.copy(from = a, to = b); end = b }
        return out.take(MOST) }

    /** Las palabras elegidas; dos seguidas llevan también el hueco entre ellas. */
    private fun spans(t: String, words: Set<Int>): List<IntRange> { val l = of(t); val out = mutableListOf<IntRange>()
        for (n in words.filter { it in l.indices }.sorted()) if (n - 1 in words && out.isNotEmpty()) out[out.lastIndex] = out.last().first..l[n].last else out += l[n]
        return out }

    /** [f] a las palabras [words] de [i]. */
    fun on(i: DesignItem, words: Set<Int>, f: (DesignRun) -> DesignRun): DesignItem {
        val spans = spans(i.text, words); if (spans.isEmpty()) return i
        val cuts = (i.runs.flatMap { listOf(it.from, it.to) } + spans.flatMap { listOf(it.first, it.last + 1) }).distinct().sorted()
        return i.copy(runs = sane(cuts.zipWithNext { a, b -> val r = i.runs.firstOrNull { a >= it.from && a < it.to }?.copy(from = a, to = b) ?: DesignRun(a, b); if (spans.any { a in it }) f(r) else r }, i.text))
    }
    /** Lo que llevan las palabras elegidas, trozo a trozo; lo que no tiene nada propio, también. */
    fun at(i: DesignItem, words: Set<Int>): List<DesignRun> = of(i.text).filterIndexed { n, _ -> n in words }.flatMap { w -> val l = i.runs.filter { it.from <= w.last && it.to > w.first }; if (l.isEmpty() || l.sumOf { minOf(it.to, w.last + 1) - maxOf(it.from, w.first) } < w.last + 1 - w.first) l + DesignRun(w.first, w.last + 1) else l }

    /** [i] con otro texto: lo que no se ha tocado conserva lo suyo. Lo escrito pegado a una palabra es de ella; aparte, va como el resto del texto. */
    fun write(i: DesignItem, text: String): DesignItem { if (i.runs.isEmpty() || text == i.text) return i.copy(text = text)
        val old = i.text; var head = old.commonPrefixWith(text).length; if (splits(old, head) || splits(text, head)) head--
        var tail = minOf(old.commonSuffixWith(text).length, minOf(old.length, text.length) - head); if (splits(old, old.length - tail) || splits(text, text.length - tail)) tail--
        val end = old.length - tail; val by = text.length - old.length; val new = text.substring(head, end + by)
        return i.copy(text = text, runs = sane(i.runs.map { r -> r.copy(
            from = if (head == end && r.from == head) r.from + by - new.takeLastWhile { !it.isWhitespace() }.length else if (r.from <= head) r.from else maxOf(r.from, end) + by,
            to = if (head == end && r.to == head) r.to + new.takeWhile { !it.isWhitespace() }.length else if (r.to >= end) r.to + by else minOf(r.to, head)) }, text))
    }
}
