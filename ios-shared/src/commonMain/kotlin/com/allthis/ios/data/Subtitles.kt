package com.allthis.ios.data

// Bloque 4s: subtítulos. Aquí, solo los archivos SRT, WebVTT y de texto; ni pantalla ni vídeo.

/** Un subtítulo: qué dice y de cuándo a cuándo, en el tiempo de [VideoTime]. */
data class SubtitleCue(val from: Long, val to: Long, val text: String)

/**
 * Lo leído de un archivo, y lo que no ha entrado tal cual, para poder decirlo. [bad]: los que no se entienden, no tienen texto o acaban antes de empezar. [moved]: los que se
 * pisaban con el siguiente y se han acortado o juntado con él. [cut]: los que tenían demasiado texto. [left]: los que sobran de [Subtitles.MOST].
 */
data class SubtitleFile(val cues: List<SubtitleCue>, val bad: Int = 0, val moved: Int = 0, val cut: Int = 0, val left: Int = 0)

object Subtitles {
    /** En un vídeo. Más de una hora hablando sin parar. */
    const val MOST = 1_000
    const val LONGEST = 500
    private const val MS = VideoTime.SECOND / 1000
    private const val AT = "(?:(\\d{1,3}):)?(\\d{1,2}):(\\d{2})[,.](\\d{1,3})"
    private val TIMES = Regex("^\\s*$AT\\s*-->\\s*$AT(?:\\s.*)?$")
    private val NUMBER = Regex("^\\s*\\d+\\s*$")
    /** Solo las etiquetas de estos formatos: un «<3» escrito en el texto se queda. */
    private val TAGS = Regex("</?(?:i|b|u|s|font|c|v|lang|ruby|rt)(?:[.\\s][^>]*)?>|<(?:\\d+:)?\\d{2}:\\d{2}\\.\\d{3}>", RegexOption.IGNORE_CASE)
    private val PLACE = Regex("\\{\\\\[^}]*\\}")

    /** Null si ahí no hay ningún subtítulo. */
    fun read(bytes: ByteArray): SubtitleFile? = read(BankFiles.decode(bytes))

    fun read(text: String): SubtitleFile? {
        val lines = text.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n').split('\n'); val web = lines[0].startsWith("WEBVTT")
        val at = lines.indices.filter { TIMES.matches(lines[it]) }; 
        // Los de tiempos que no se entienden no entran, y tampoco se pegan al de antes.
        val odd = lines.indices.filter { "-->" in lines[it] && lines[it].trimStart().firstOrNull()?.isDigit() == true && !TIMES.matches(lines[it]) }; val stops = (at + odd).sorted(); var bad = odd.size; var cut = 0
        val got = at.mapNotNull { i ->
            val next = stops.firstOrNull { it > i }; var said = lines.subList(i + 1, next ?: lines.size)
            // En WebVTT una línea vacía acaba el subtítulo. En SRT algunos llevan líneas vacías dentro: lo acaba el siguiente, con su número delante.
            if (web) said = said.takeWhile { it.isNotBlank() } else if (next != null && said.lastOrNull()?.let(NUMBER::matches) == true) said = said.dropLast(1)
            val g = TIMES.matchEntire(lines[i])!!.groupValues; val from = time(g, 1); val to = time(g, 5); val clean = plain(said.joinToString("\n"), web)
            if (from == null || to == null || to <= from || clean.isEmpty()) { bad++; null } else { if (clean.length > LONGEST) cut++; SubtitleCue(from, to, Designs.cut(clean, LONGEST)) }
        }.sortedBy { it.from }
        if (got.isEmpty()) return null
        var moved = 0; val out = mutableListOf<SubtitleCue>()
        for (c in got) { val was = out.lastOrNull()
            if (was == null || was.to <= c.from) out += c
            else { moved++; if (was.from == c.from) { val both = was.text + "\n" + c.text; if (both.length > LONGEST) cut++; out[out.lastIndex] = SubtitleCue(was.from, maxOf(was.to, c.to), Designs.cut(both, LONGEST)) } else { out[out.lastIndex] = was.copy(to = c.from); out += c } } }
        return SubtitleFile(out.take(MOST), bad, moved, cut, maxOf(0, out.size - MOST))
    }

    private fun time(g: List<String>, i: Int): Long? { val m = g[i + 1].toLong(); val s = g[i + 2].toLong(); if (m > 59 || s > 59) return null
        return (((g[i].toLongOrNull() ?: 0) * 60 + m) * 60 + s) * VideoTime.SECOND + g[i + 3].padEnd(3, '0').toLong() * MS }

    private fun plain(s: String, web: Boolean): String { val t = PLACE.replace(TAGS.replace(s, ""), "")
        // «&amp;» lo último: «&amp;lt;» quiere decir «&lt;», no «<».
        return tidy(if (web) t.replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ").replace("&lrm;", "").replace("&rlm;", "").replace("&amp;", "&") else t) }
    /** Sin líneas vacías: dentro de un archivo cortarían el subtítulo. */
    internal fun tidy(s: String) = s.replace("\r\n", "\n").replace('\r', '\n').split('\n').map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")

    fun srt(l: List<SubtitleCue>): String = said(l).mapIndexed { n, (c, t) -> "${n + 1}\r\n${stamp(c.from, ',')} --> ${stamp(c.to, ',')}\r\n${t.replace("\n", "\r\n")}\r\n\r\n" }.joinToString("")
    fun vtt(l: List<SubtitleCue>): String = "WEBVTT\n\n" + said(l).joinToString("") { (c, t) -> "${stamp(c.from, '.')} --> ${stamp(c.to, '.')}\n${t.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")}\n\n" }
    /** Solo lo que se dice, un subtítulo por línea. */
    fun txt(l: List<SubtitleCue>): String = said(l).joinToString("") { (_, t) -> t.replace('\n', ' ') + "\n" }
    private fun said(l: List<SubtitleCue>) = l.sortedBy { it.from }.mapNotNull { c -> tidy(c.text).takeIf { it.isNotEmpty() }?.let { c to it } }

    private fun stamp(t: Long, dot: Char): String { val ms = (t.coerceAtLeast(0) + MS / 2) / MS; fun two(n: Long) = n.toString().padStart(2, '0')
        return "${two(ms / 3_600_000)}:${two(ms / 60_000 % 60)}:${two(ms / 1000 % 60)}$dot${(ms % 1000).toString().padStart(3, '0')}" }
}
