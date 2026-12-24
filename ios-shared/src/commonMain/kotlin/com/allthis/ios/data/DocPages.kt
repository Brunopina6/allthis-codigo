package com.allthis.ios.data

import kotlin.math.abs

/** Dónde está una línea dentro de su página: de 0 a 1, contando desde arriba a la izquierda. */
data class PageBox(val left: Float, val top: Float, val width: Float, val height: Float)
/**
 * [note]: no está en el texto de la página, sino en un campo rellenable o en una nota del PDF. [picture]: leída de una imagen.
 * [doubt]: no se ha leído con seguridad; dice la otra lectura, o va vacía si no hay otra. [parts]: en una
 * leída de una imagen, dónde está cada trozo; entre dos puede quedar algo sin leer. [rough]: ese sitio es aproximado.
 */
data class PageLine(val text: String, val box: PageBox? = null, val note: Boolean = false, val picture: Boolean = false, val doubt: String? = null, val parts: List<PageBox> = emptyList(), val rough: Boolean = false)

/** De dónde sale el texto de una página. [UNREAD]: no se ha podido leer. */
enum class PageOrigin { PDF, PLAIN, UNREAD }

/** Una página, con su número en el archivo aunque no se haya leído. [missing]: qué hay en ella que no se ha leído («una imagen»), o null; en una sin leer, que no se ha podido ni mirar. */
data class PageText(val number: Int, val origin: PageOrigin, val lines: List<PageLine>, val missing: String? = null, /** Hay algo pequeño que no es texto (un logotipo, una firma); el número cambia si no es el mismo dibujo en el mismo sitio. */ val small: Long? = null, /** Se ha leído de una imagen y queda en ella algo pequeño dibujado, que no se puede comparar con lo de la otra. */ val drawn: Boolean = false, /** Leída de una imagen sin mirar si queda en ella algo sin leer. */ val unlooked: Boolean = false) {
    /** Entera de una imagen. */
    val scan: Boolean get() = lines.isNotEmpty() && lines.all { it.picture || it.note }
    /** No se ha podido leer: no es que no tenga texto. */
    val failed: Boolean get() = origin == PageOrigin.UNREAD && missing != null
}
data class PagedDoc(val pages: List<PageText>) {
    val unread: List<Int> get() = pages.filter { it.origin == PageOrigin.UNREAD }.map { it.number }
    val partly: List<Int> get() = pages.filter { it.origin != PageOrigin.UNREAD && it.missing != null }.map { it.number }
    /** Páginas con texto leído de una imagen: puede haber letras mal leídas o texto que no se ha visto. */
    val pictured: List<Int> get() = pages.filter { p -> p.lines.any { it.picture } }.map { it.number }
    val hasText: Boolean get() = pages.any { p -> p.lines.any { it.text.isNotBlank() } }
    companion object {
        /** Un archivo de texto: una sola página. */
        fun plain(text: String) = PagedDoc(listOf(PageText(1, PageOrigin.PLAIN, text.split('\n').map { PageLine(it.trimEnd('\r')) })))
    }
}

sealed interface PagedRead {
    data class Ok(val doc: PagedDoc) : PagedRead
    /** Pide contraseña, o ninguna de las que se han probado la abre. */
    data object Locked : PagedRead
    data class Failed(val reason: String) : PagedRead
}

/** Lee un PDF página a página, o una foto, sin cambiarlos y en el propio iPhone: PDFKit para el texto y Vision para lo que está en imágenes. */
expect object PdfText {
    /** Tarda: fuera del hilo de la interfaz. [check] se llama en cada página y lanza si ya no hace falta. [onPage]: cuál va y cuántas hay. */
    fun read(path: String, passwords: List<String>, onPage: (Int, Int) -> Unit, check: () -> Unit): PagedRead
    /** Una foto: una sola página. */
    fun picture(path: String, onPage: (Int, Int) -> Unit, check: () -> Unit): PagedRead
    /** La página [number] tal como se ve, en una imagen para enseñarla, con las mismas medidas que las cajas del texto. Null si no se puede. Tarda. */
    fun image(path: String, number: Int, photo: Boolean, passwords: List<String>): ByteArray?
}

object DocPages {
    /** Más páginas no se leen: salen como no leídas. */
    const val MAX = 300
    const val MAX_TEXT = 5 * 1024 * 1024

    /** Los archivos de texto, tal como están escritos. Null si no es texto. */
    fun decode(b: ByteArray): String? {
        fun u(i: Int) = b[i].toInt() and 255
        fun wide(big: Boolean): String = buildString { var i = 2; while (i + 1 < b.size) { append((if (big) u(i) shl 8 or u(i + 1) else u(i + 1) shl 8 or u(i)).toChar()); i += 2 } }
        val t = when {
            b.size >= 2 && u(0) == 0xFF && u(1) == 0xFE -> wide(false)
            b.size >= 2 && u(0) == 0xFE && u(1) == 0xFF -> wide(true)
            // Los de Windows antiguos no son UTF-8.
            else -> runCatching { b.decodeToString(throwOnInvalidSequence = true) }.getOrElse { buildString(b.size) { for (i in b.indices) { val c = u(i); append(if (c in 0x80..0x9F) WINDOWS[c - 0x80] else c.toChar()) } } }.removePrefix("\uFEFF")
        }
        return t.takeIf { '\u0000' !in it }
    }
    private const val WINDOWS = "€\u0081‚ƒ„…†‡ˆ‰Š‹Œ\u008DŽ\u008F\u0090‘’“”•–—˜™š›œ\u009DžŸ"

    /** Cómo queda una página. [picture]: lo que dice [PageInk], o null si no se ha podido mirar. */
    fun page(number: Int, lines: List<PageLine>, picture: PageInk.Look?): PageText {
        val text = lines.any { it.text.isNotBlank() }
        return when {
            picture == null -> PageText(number, if (text) PageOrigin.PDF else PageOrigin.UNREAD, lines, "algo que no es texto".takeIf { text })
            !text -> PageText(number, if (picture.seen == PageInk.Seen.NOTHING) PageOrigin.PDF else PageOrigin.UNREAD, emptyList())
            else -> PageText(number, PageOrigin.PDF, lines, "una imagen o un dibujo grande".takeIf { picture.seen == PageInk.Seen.MUCH }, picture.mark.takeIf { picture.seen == PageInk.Seen.LITTLE })
        }
    }

    /** Una página leída entera de una imagen. [left]: lo que queda dibujado fuera de lo que se ha leído, o null si no se ha mirado. */
    fun scanned(number: Int, lines: List<PageLine>, left: PageInk.Look?): PageText = if (lines.isEmpty()) PageText(number, PageOrigin.UNREAD, lines) else PageText(number, PageOrigin.PDF, lines, "algo escrito o dibujado".takeIf { left?.seen == PageInk.Seen.MUCH }, drawn = left?.seen == PageInk.Seen.LITTLE, unlooked = left == null)
    fun failed(number: Int) = PageText(number, PageOrigin.UNREAD, emptyList(), "no se ha podido leer")

    /** «3», «2 y 5», «4 a 9 y 12». */
    fun ranges(pages: List<Int>): String {
        val r = mutableListOf<IntArray>(); for (p in pages.sorted()) if (r.lastOrNull()?.get(1) == p - 1) r.last()[1] = p else r += intArrayOf(p, p)
        val t = r.flatMap { if (it[1] - it[0] == 1) listOf("${it[0]}", "${it[1]}") else listOf(if (it[0] == it[1]) "${it[0]}" else "${it[0]} a ${it[1]}") }
        return if (t.size < 2) t.joinToString("") else t.dropLast(1).joinToString(", ") + " y " + t.last()
    }
}

/**
 * Mira una página pintada y dice si queda algo dibujado fuera de su texto: un precio dentro de una imagen no se compara, y hay que
 * decirlo. No reconoce nada; solo mide.
 */
object PageInk {
    enum class Seen { NOTHING, LITTLE, MUCH }
    /** [mark]: una huella de lo que queda dibujado. */
    data class Look(val seen: Seen, val mark: Long = 0)
    /** Ancho con el que se pinta la página. */
    const val WIDTH = 800
    private const val CELL = 8

    /** [gray]: un byte por punto, de arriba abajo. [text]: dónde está el texto que sí se ha leído. */
    fun look(gray: ByteArray, w: Int, h: Int, text: List<PageBox>): Look {
        require(gray.size >= w * h); val count = IntArray(256); for (i in 0 until w * h) count[gray[i].toInt() and 255]++
        val paper = count.indices.maxBy { count[it] }; val ink = BooleanArray(w * h) { abs((gray[it].toInt() and 255) - paper) > 48 }
        for (b in text) { val x0 = (b.left * w).toInt() - 4; val x1 = ((b.left + b.width) * w).toInt() + 4; val y0 = (b.top * h).toInt() - 3; val y1 = ((b.top + b.height) * h).toInt() + 3
            for (y in maxOf(0, y0)..minOf(h - 1, y1)) for (x in maxOf(0, x0)..minOf(w - 1, x1)) ink[y * w + x] = false }
        rules(ink, w, h)
        // Por casillas: cuenta la que tiene tinta y no es toda del mismo tono (una banda de color no dice nada).
        val cw = w / CELL; val ch = h / CELL; if (cw == 0 || ch == 0) return Look(Seen.NOTHING)
        val on = BooleanArray(cw * ch) { c -> var n = 0; var lo = 255; var hi = 0
            for (y in 0 until CELL) for (x in 0 until CELL) { val p = (c / cw * CELL + y) * w + c % cw * CELL + x; val g = gray[p].toInt() and 255; if (ink[p]) n++; if (g < lo) lo = g; if (g > hi) hi = g }
            n >= 3 && hi - lo > 24 }
        val all = on.count { it }; if (all < 6) return Look(Seen.NOTHING)
        // Solo es «mucho» si está junto: puntos y viñetas sueltos no son una imagen.
        val seen = BooleanArray(on.size); var most = 0; val todo = ArrayDeque<Int>()
        for (s in on.indices) { if (!on[s] || seen[s]) continue; var n = 0; seen[s] = true; todo += s
            while (todo.isNotEmpty()) { val c = todo.removeLast(); n++; val x = c % cw; val y = c / cw
                for (ny in maxOf(0, y - 4)..minOf(ch - 1, y + 4)) for (nx in maxOf(0, x - 2)..minOf(cw - 1, x + 2)) { val t = ny * cw + nx; if (on[t] && !seen[t]) { seen[t] = true; todo += t } } }
            if (n > most) most = n }
        var mark = 7L; for (i in ink.indices) if (ink[i]) mark = (mark * 31 + i) * 31 + (gray[i].toInt() and 255)
        return Look(if (most * 50 >= on.size || all * 25 >= on.size) Seen.MUCH else Seen.LITTLE, mark)
    }

    /** Quita las rayas finas y largas: las de una tabla o un subrayado. */
    private fun rules(ink: BooleanArray, w: Int, h: Int) {
        val drop = mutableListOf<Int>(); val long = w / 20
        fun line(n: Int, m: Int, at: (Int, Int) -> Int) { for (a in 0 until n) { var b = 0; while (b < m) { if (!ink[at(a, b)]) { b++; continue }; val s = b; while (b < m && ink[at(a, b)]) b++
            if (b - s >= long) for (k in s until b) { var t = 1; var u = a - 1; while (u >= 0 && t <= 4 && ink[at(u, k)]) { t++; u-- }; u = a + 1; while (u < n && t <= 4 && ink[at(u, k)]) { t++; u++ }; if (t <= 4) drop += at(a, k) } } } }
        line(h, w) { a, b -> a * w + b }; line(w, h) { a, b -> b * w + a }; for (i in drop) ink[i] = false
    }
}
