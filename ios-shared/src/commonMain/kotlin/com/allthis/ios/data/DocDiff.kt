package com.allthis.ios.data

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

// Comparar dos versiones de un documento. Cada una es una sola tira de palabras que recuerdan su página: así un salto de línea o de
// página no parece un cambio. Regla: toda palabra de las dos acaba igual que su pareja o dentro de un aviso; nada se calla.

/** Dónde está en su original: página del archivo y líneas de esa página, contando desde 0 y solo para poder marcarlas. */
data class DocSpot(val page: Int, val line: Int, val endPage: Int, val endLine: Int)
/** Un lado de un cambio. [before] y [after]: lo que lo rodea, para reconocerlo. [clause]: el apartado en el que está, si lo hay. */
data class DocSide(val text: String, val before: String, val after: String, val spot: DocSpot, val clause: String?)
enum class ChangeGroup(val title: String) { VALUES("Cifras, fechas, plazos y negaciones"), PARTS("Partes añadidas o quitadas"), TEXT("Cambios en el texto"), MOVED("Cambiado de sitio"), NUMBERING("Numeración de los apartados"), MINOR("Diferencias pequeñas") }
/** [old] null: solo está en la nueva; [new] null: solo en la anterior. [kinds]: qué valores toca. [uncertain]: hay al lado una página sin leer y puede no ser un cambio. [repeated]: es un encabezado o un pie; sus lados son solo una de las veces que sale, y la primera nota dice qué cambia. */
data class DocChange(val group: ChangeGroup, val old: DocSide?, val new: DocSide?, val kinds: Set<ValueKind> = emptySet(), val notes: List<String> = emptyList(), val uncertain: Boolean = false, val repeated: Boolean = false)
/** [coarse]: había demasiado distinto para afinar, y algún tramo sale entero. [alike]: de 0 a 1, cuánto se parecen. */
class DocDiffResult(val changes: List<DocChange>, val old: PagedDoc, val new: PagedDoc, val coarse: Boolean, val alike: Float, /** Lo que conviene saber y no es un cambio del texto. */ val warnings: List<String>, internal val seen: Pair<BooleanArray, BooleanArray>) {
    /** Se ha leído todo lo que se sabe que hay. Si no, nunca se puede decir que no hay diferencias. */
    val complete: Boolean get() = listOf(old, new).all { it.unread.isEmpty() && it.partly.isEmpty() }
    /** Algo se ha leído de una imagen: aunque no salga nada, puede faltar texto. */
    val pictured: Boolean get() = old.pictured.isNotEmpty() || new.pictured.isNotEmpty()
}

object DocDiff {
    private enum class Role { WORD, VALUE, HEAD, GAP }
    private class Piece(val text: String, val key: String, val role: Role, val value: DocValue?, val spot: DocSpot, /** Empieza línea. */ val first: Boolean, /** Cierra frase. */ val stop: Boolean) {
        val strong get() = role == Role.VALUE || (role == Role.WORD && DocValues.matters(text))
    }
    private class Run(val text: String, val page: Int, val line: Int, val endPage: Int, val endLine: Int, val first: Boolean)
    /** Una línea que se repite arriba o abajo de las páginas, y en cuáles está. */
    private class Repeated(val texts: Map<Int, PageLineAt>)
    private class PageLineAt(val text: String, val line: Int)
    private class Read(val pieces: List<Piece>, val repeated: Map<String, Repeated>)

    /** Las líneas que se dan por vistas en algún aviso, de cada versión. */
    private fun spots(p: List<Piece>, lo: Int, hi: Int): Set<Pair<Int, Int>> = (lo until hi).filter { p[it].role != Role.GAP }.flatMap { val s = p[it].spot; listOf(s.page to s.line, s.endPage to s.endLine) }.toSet()
    private fun PagedDoc.at(s: Pair<Int, Int>) = pages[s.first - 1].lines[s.second]

    /** Lo que se sabe de la otra lectura de esas líneas. Vacío: se han leído con seguridad. */
    private fun PagedDoc.doubts(l: Set<Pair<Int, Int>>, which: String): List<String> = l.mapNotNull { at(it).doubt }.distinct().map { if (it.isEmpty()) "Esa línea de $which no se ha leído con seguridad." else "Otra lectura de esa línea de $which: «$it»" }

    /** Tarda: fuera del hilo de la interfaz. [check] lanza si ya no hace falta. */
    fun compare(old: PagedDoc, new: PagedDoc, check: () -> Unit = {}): DocDiffResult {
        val shared = repeatedKeys(old) intersect repeatedKeys(new); val a = read(old, shared, "a", words(new, check), check); val b = read(new, shared, "b", words(old, check), check)
        val pa = a.pieces; val pb = b.pieces; val ids = HashMap<String, Int>(); val ka = IntArray(pa.size) { ids.getOrPut(pa[it].key) { ids.size } }; val kb = IntArray(pb.size) { ids.getOrPut(pb[it].key) { ids.size } }
        val al = Aligner(ka, kb, check); al.run(0, ka.size, 0, kb.size, 5); al.slide({ i, j -> pa[i].text == pb[j].text }, { j -> pb[j].first && (j == 0 || pb[j - 1].stop) }, { i -> pa[i].first && (i == 0 || pa[i - 1].stop) })
        val match = al.match; val moved = moves(ka, kb, match, check); val seenA = BooleanArray(pa.size); val seenB = BooleanArray(pb.size); val saidA = mutableSetOf<Pair<Int, Int>>(); val saidB = mutableSetOf<Pair<Int, Int>>(); val out = mutableListOf<DocChange>()

        fun heads(p: List<Piece>): IntArray { var last = -1; return IntArray(p.size) { if (p[it].role == Role.HEAD) last = it; last } }
        val headsA = heads(pa); val headsB = heads(pb); val blindA = blind(old, "la anterior"); val blindB = blind(new, "la nueva"); var spare = 40_000_000L
        fun side(p: List<Piece>, lo: Int, hi: Int): DocSide? = if (lo >= hi) null else DocSide(
            join(p, lo, hi), before(p, lo), after(p, hi),
            DocSpot(p[lo].spot.page, p[lo].spot.line, p[hi - 1].spot.endPage, p[hi - 1].spot.endLine), clause(p, if (p === pa) headsA[lo] else headsB[lo]),
        )
        fun add(aLo: Int, aHi: Int, bLo: Int, bHi: Int, group: ChangeGroup? = null, extra: List<String> = emptyList(), holeA: Boolean = false, holeB: Boolean = false) {
            if (aLo >= aHi && bLo >= bHi) return
            for (i in aLo until aHi) seenA[i] = true; for (j in bLo until bHi) seenB[j] = true
            val la = pa.subList(aLo, aHi); val lb = pb.subList(bLo, bHi); // Una página sin leer solo pone en duda lo que podría estar en ella: lo que falta en ese lado, o un cambio pegado a ella.
            val realA = la.any { it.role != Role.GAP }; val realB = lb.any { it.role != Role.GAP }; val gapA = realB && la.any { it.role == Role.GAP }; val gapB = realA && lb.any { it.role == Role.GAP }
            // Solo páginas sin leer: ya se dicen aparte.
            if ((la + lb).all { it.role == Role.GAP }) return
            val kinds = (la + lb).mapNotNullTo(linkedSetOf()) { it.value?.kind }; val one = !realA || !realB
            val g = group ?: when {
                (la + lb).all { it.role == Role.HEAD } -> ChangeGroup.NUMBERING
                one && la.size + lb.size >= PART -> ChangeGroup.PARTS
                (la + lb).any { it.strong } -> ChangeGroup.VALUES
                else -> ChangeGroup.TEXT
            }
            val notes = extra.toMutableList(); val va = la.singleOrNull()?.value; val vb = lb.singleOrNull()?.value
            // La resta, solo entre dos importes sueltos: si alrededor también cambian palabras, pueden ser conceptos distintos.
            if (va != null && vb != null && va.kind == vb.kind && va.unit == vb.unit && va.kind in setOf(ValueKind.MONEY, ValueKind.PERCENT, ValueKind.TERM) && va.key != vb.key && va.amount != null && vb.amount != null) minus(vb.amount, va.amount)?.let { notes += "Diferencia: $it" + when (va.kind) { ValueKind.MONEY -> " ${va.unit}"; ValueKind.PERCENT -> " puntos"; else -> "" } }
            if (ValueKind.IBAN in kinds && group == null) notes += "Ha cambiado una cuenta bancaria. Antes de pagar, compruébala con quien te lo ha enviado por un medio que ya conocías."
            lb.mapNotNull { it.value?.doubt }.distinct().forEach { notes += "En la nueva: $it" }; la.mapNotNull { it.value?.doubt }.distinct().forEach { notes += "En la anterior: $it" }
            if (one && la.size + lb.size >= 5 && group == null && spare > 0) { spare -= (ka.size + kb.size); val inA = la.isNotEmpty(); val k = if (inA) ka.copyOfRange(aLo, aHi) else kb.copyOfRange(bLo, bHi); val na = times(ka, k); val nb = times(kb, k); if (na > 0 && nb > 0) notes += "Este mismo texto aparece ${na.times()} en la anterior y ${nb.times()} en la nueva." }
            if (gapA) notes += "La página ${la.first { it.role == Role.GAP }.spot.page} de la anterior no se ha leído: esto podría estar en ella."
            if (gapB) notes += "La página ${lb.first { it.role == Role.GAP }.spot.page} de la nueva no se ha leído: esto podría estar en ella."
            // Lo que falta pudo pasar a una página sin leer. Solo se da por quitado lo que estaba en medio de una frase que sigue ahí, y si ninguna página se ha leído a medias.
            val lostB = realA && !realB && blindB.isNotEmpty() && !gapB && (holeB || new.partly.isNotEmpty() || new.pictured.isNotEmpty() || !inside(pa, aLo, aHi)); val lostA = realB && !realA && blindA.isNotEmpty() && !gapA && (holeA || old.partly.isNotEmpty() || old.pictured.isNotEmpty() || !inside(pb, bLo, bHi))
            if (lostB) notes += blindB; if (lostA) notes += blindA
            // Lo que no se ha leído con seguridad se dice con su otra lectura: puede que no haya cambiado nada.
            val sa = spots(pa, aLo, aHi); val sb = spots(pb, bLo, bHi); saidA += sa; saidB += sb; val doubts = old.doubts(sa, "la anterior") + new.doubts(sb, "la nueva"); val unsure = doubts.isNotEmpty(); notes += doubts
            if (!unsure && g == ChangeGroup.VALUES && (sa.any { old.at(it).picture } || sb.any { new.at(it).picture })) notes += "Leído de una imagen: compruébalo en el original."
            fun clean(p: List<Piece>, lo: Int, hi: Int): DocSide? { var x = lo; var y = hi; while (x < y && p[x].role == Role.GAP) x++; while (y > x && p[y - 1].role == Role.GAP) y--; return side(p, x, y) }
            out += DocChange(g, clean(pa, aLo, aHi), clean(pb, bLo, bHi), kinds, notes, gapA || gapB || lostA || lostB || unsure)
        }

        // --- Lo que no casa ---
        val hunks = mutableListOf<IntArray>(); var i = 0; var j = 0
        while (i < pa.size || j < pb.size) {
            if (i < pa.size && match[i] == j) { i++; j++; continue }
            val i0 = i; val j0 = j; while (i < pa.size && match[i] < 0) i++; j = if (i < pa.size) match[i] else pb.size
            hunks += intArrayOf(i0, i, j0, j)
        }
        check()
        fun heads(h: IntArray) = (h[0] until h[1]).all { pa[it].role == Role.HEAD } && (h[2] until h[3]).all { pb[it].role == Role.HEAD }
        // Dos cambios separados por un par de palabras de la misma frase se leen mejor juntos.
        val near = mutableListOf<IntArray>()
        for (h in hunks) { val p = near.lastOrNull(); val gap = if (p == null) 99 else h[0] - p[1]
            if (p != null && gap <= 2 && !heads(p) && !heads(h) && (p[1] until h[0]).none { pa[it].stop || pa[it].role != Role.WORD } && p[1] > p[0] == p[3] > p[2] && h[1] > h[0] == h[3] > h[2]) { p[1] = h[1]; p[3] = h[3] } else near += h }
        for ((n, h) in near.withIndex()) { if (n % 64 == 0) check()
            val holeA = (h[0] until h[1]).any { pa[it].role == Role.GAP }; val holeB = (h[2] until h[3]).any { pb[it].role == Role.GAP }
            val ia = free(h[0], h[1]) { moved.inA[it] }; val ib = free(h[2], h[3]) { moved.inB[it] }
            if (ia.size == 1 && ib.size == 1 || (ia.isEmpty() || ib.isEmpty()) && ia.size + ib.size == 1) split(pa, pb, ia.firstOrNull() ?: (h[0] to h[0]), ib.firstOrNull() ?: (h[2] to h[2])) { w, x, y, z -> add(w, x, y, z, holeA = holeA, holeB = holeB) }
            else { ia.forEach { add(it.first, it.second, 0, 0, holeA = holeA, holeB = holeB) }; ib.forEach { add(0, 0, it.first, it.second, holeA = holeA, holeB = holeB) } }
        }
        // --- Lo que ha cambiado de sitio ---
        for (m in moved.blocks) { val aLo = m.pairs.first().first; val aHi = m.pairs.last().first + 1; val bLo = m.pairs.first().second; val bHi = m.pairs.last().second + 1
            for ((x, y) in m.pairs) { seenA[x] = true; seenB[y] = true }; val sa = spots(pa, aLo, aHi); val sb = spots(pb, bLo, bHi); saidA += sa; saidB += sb; val doubts = old.doubts(sa, "la anterior") + new.doubts(sb, "la nueva")
            out += DocChange(ChangeGroup.MOVED, side(pa, aLo, aHi), side(pb, bLo, bHi), notes = if (m.pairs.size < aHi - aLo || m.pairs.size < bHi - bLo) listOf("También ha cambiado algo dentro: está en su propio aviso.") + doubts else doubts, uncertain = doubts.isNotEmpty())
            // Lo de dentro que no casa.
            m.pairs.zipWithNext { p, q -> if (q.first - p.first > 1 || q.second - p.second > 1) add(p.first + 1, q.first, p.second + 1, q.second) }
        }
        // --- La misma palabra escrita de otra forma: tildes, mayúsculas, signos, 850 € y 850,00 € ---
        val pairs = pa.indices.filter { match[it] >= 0 }.map { it to match[it] } + moved.blocks.flatMap { it.pairs }; var k = 0
        fun same(p: Pair<Int, Int>) = pa[p.first].text == pb[p.second].text
        while (k < pairs.size) {
            if (k % 4096 == 0) check(); val s = pairs[k]; if (same(s)) { seenA[s.first] = true; seenB[s.second] = true; k++; continue }
            var e = k; while (e + 1 < pairs.size && pairs[e + 1].first == pairs[e].first + 1 && pairs[e + 1].second == pairs[e].second + 1 && !same(pairs[e + 1])) e++
            val words = (k..e).map { pa[pairs[it].first] to pb[pairs[it].second] }
            // «No, se admite» y «No se admite», «esta» y «está»: poco escrito, pero puede cambiar lo que dice.
            val sense = words.any { (x, y) -> x.role == Role.WORD && x.strong && x.text.lowercase() != y.text.lowercase() }
            add(s.first, pairs[e].first + 1, s.second, pairs[e].second + 1, if (sense) ChangeGroup.VALUES else ChangeGroup.MINOR, if (words.any { it.first.role == Role.VALUE }) listOf("El mismo valor, escrito de otra forma.") else listOf("Cambian tildes, mayúsculas o signos.")); k = e + 1
        }
        // --- Encabezados y pies ---
        for (key in shared) { val x = a.repeated[key] ?: continue; val y = b.repeated[key] ?: continue
            fun s(r: Repeated, page: Int): DocSide { val l = r.texts.getValue(page); return DocSide(l.text, "", "", DocSpot(page, l.line, page, l.line), null) }
            // De una imagen puede no haberse visto, o verse mal, en alguna página.
            val la = x.texts.map { (n, l) -> n to l.line }.toSet(); val lb = y.texts.map { (n, l) -> n to l.line }.toSet(); val pictured = old.pictured.isNotEmpty() || new.pictured.isNotEmpty()
            val unsure = if (!pictured) emptyList() else listOf("Parte se ha leído de una imagen: puede que esa línea no se haya visto o se haya leído mal en alguna página.") + old.doubts(la, "la anterior") + new.doubts(lb, "la nueva")
            fun tell(g: ChangeGroup, p: DocSide, q: DocSide, note: String) { saidA += la; saidB += lb; out += DocChange(g, p, q, notes = listOf(note) + unsure, uncertain = pictured, repeated = true) }
            val ta = x.texts.values.map { it.text }.toSet(); val tb = y.texts.values.map { it.text }.toSet()
            if (ta != tb) tell(ChangeGroup.MINOR, s(x, x.texts.keys.first { x.texts.getValue(it).text !in tb || ta.size == 1 || tb.any { t -> t !in ta } }), s(y, y.texts.keys.first { y.texts.getValue(it).text !in ta || tb.size == 1 || ta.any { t -> t !in tb } }), "Es una línea que se repite en varias páginas.")
            val na = old.pages.count { it.origin != PageOrigin.UNREAD }; val nb = new.pages.count { it.origin != PageOrigin.UNREAD }
            // Con las mismas páginas, también cuenta en cuáles está.
            val both = if (old.pages.size == new.pages.size) old.pages.indices.filter { old.pages[it].origin != PageOrigin.UNREAD && new.pages[it].origin != PageOrigin.UNREAD } else emptyList()
            val gone = both.map { old.pages[it].number }.filter { it in x.texts != it in y.texts }
            if (gone.isNotEmpty() && na - x.texts.size == nb - y.texts.size) tell(ChangeGroup.TEXT, s(x, x.texts.keys.first()), s(y, y.texts.keys.first()), "Es una línea que se repite en varias páginas, y ya no está en las mismas. Mira ${these(gone)}.")
            // Con otro número de páginas se cuenta desde el principio y desde el final: que falte solo en la portada de las dos no es un cambio.
            fun without(d: PagedDoc, r: Repeated) = d.pages.filter { it.origin != PageOrigin.UNREAD && it.number !in r.texts }.map { it.number }
            val more = new.pages.size - old.pages.size; val wa = without(old, x).toSet(); val wb = without(new, y).toSet()
            val a1 = wa - wb; val b1 = wb - wa; val ga = a1.filter { it + more !in b1 }; val gb = b1.filter { it - more !in a1 }
            if (more != 0 && wa.size == wb.size && ga.isNotEmpty() && gb.isNotEmpty()) tell(ChangeGroup.TEXT, s(x, x.texts.keys.first()), s(y, y.texts.keys.first()), "Es una línea que se repite en varias páginas. No está en ${these(ga)} de la anterior ni en ${these(gb)} de la nueva.")
            if (na - x.texts.size != nb - y.texts.size) tell(ChangeGroup.TEXT, s(x, x.texts.keys.first()), s(y, y.texts.keys.first()), "Es una línea que se repite: está en ${x.texts.size} de $na páginas de la anterior y en ${y.texts.size} de $nb de la nueva.")
        }
        val paired = pairs.size; val all = max(1, max(pa.count { it.role != Role.GAP }, pb.count { it.role != Role.GAP }))
        val order = out.withIndex().sortedWith(compareBy({ it.value.group.ordinal }, { it.value.new?.spot?.page ?: it.value.old!!.spot.page }, { it.value.new?.spot?.line ?: it.value.old!!.spot.line }, { it.index })).map { it.value }
        return DocDiffResult(order, old, new, al.coarse, if (pa.isEmpty() && pb.isEmpty()) 1f else paired / all.toFloat(), warnings(old, new) + unsaid(old, saidA, "la anterior") + unsaid(new, saidB, "la nueva"), seenA to seenB)
    }

    /** Líneas dudosas en las que no ha salido ningún cambio: las dos versiones parecen iguales ahí, pero no es seguro. */
    private fun unsaid(d: PagedDoc, said: Set<Pair<Int, Int>>, which: String): List<String> { val l = d.pages.filter { p -> p.lines.indices.any { p.lines[it].doubt != null && (p.number to it) !in said } }.map { it.number }
        return if (l.isEmpty()) emptyList() else listOf("En ${these(l)} de $which hay líneas que no se han leído con seguridad y no salen como cambio. Míralas en el original.") }
    private fun blind(d: PagedDoc, which: String): List<String> { val seen = (d.pictured - d.partly.toSet()).sorted(); val l = (d.unread + d.partly).sorted(); val one = l.size == 1; val whole = d.partly.isEmpty()
        val read = if (seen.isEmpty()) emptyList() else listOf("${these(seen).replaceFirstChar { it.uppercase() }} de $which se ${if (seen.size == 1) "ha" else "han"} leído de una imagen y puede faltar texto: esto podría estar ahí.")
        return read + if (l.isEmpty()) emptyList() else listOf("${if (one) "La página" else "Las páginas"} ${DocPages.ranges(l)} de $which no se ${if (one) "ha" else "han"} leído${if (whole) "" else if (one) " entera" else " enteras"}: esto podría estar en ${if (one) "ella" else "ellas"}.") }
    private fun warnings(old: PagedDoc, new: PagedDoc): List<String> = buildList {
        for ((d, which) in listOf(old to "la anterior", new to "la nueva")) {
            val blank = d.pages.filter { it.unlooked }.map { it.number }
            if (blank.isNotEmpty()) add("En ${if (d.pages.size == 1) which else "${these(blank)} de $which"} no se ha comprobado si queda algo sin leer, como una firma, un sello o algo escrito a mano. Míralo en el original.")
            fun totals(p: PageText) = edge(p).mapNotNull { l -> pageOf.find(p.lines[l].text.trim())?.groupValues?.takeIf { it[1].toInt() == p.number && it[2].isNotEmpty() && it[2].toInt() != d.pages.size }?.let { Triple(p.number, p.lines[l], it) } }
            // Leído de una imagen, uno solo puede ser una cifra mal leída; tampoco se calla.
            val all = d.pages.flatMap(::totals); val sure = all.firstOrNull { (_, l, t) -> !l.picture || l.doubt == null && (d.pages.size == 1 || all.count { it.third[2] == t[2] } > 1) }; val (n, l, t) = sure ?: all.firstOrNull() ?: continue
            val size = "el archivo tiene ${d.pages.size} ${if (d.pages.size == 1) "página" else "páginas"}."
            if (sure == null) add("En la página $n de $which se ha leído «${t[0]}», pero $size Puede ser un error de lectura: míralo en el original.") else add("En $which ${if (l.picture) "se lee" else "pone"} «${t[0]}», pero $size") }
        // Página a página si hay las mismas; si no, por cuántas veces está cada dibujo, salvo el que está en todas. De una página sin leer no se afirma nada.
        fun count(d: PagedDoc, m: Long) = d.pages.count { it.small == m }
        fun every(d: PagedDoc, m: Long) = d.pages.all { it.small == m || it.origin == PageOrigin.UNREAD }
        for ((d, o, which) in listOf(Triple(old, new, "la anterior"), Triple(new, old, "la nueva"))) {
            // Contra un escaneo no se puede saber si el dibujo es el mismo.
            val same = d.pages.size == o.pages.size; fun blurred(i: Int) = if (same) o.pages[i].scan else o.pages.any { it.scan }
            val drawn = d.pages.filterIndexed { i, p -> p.drawn || p.small != null && blurred(i) }.map { it.number }
            if (drawn.isNotEmpty()) add("En ${these(drawn)} de $which hay algo dibujado (un logotipo, una firma, un sello) que no se ha podido comparar. Míralo en el original.")
            val l = d.pages.filterIndexed { i, p -> val m = p.small; m != null && !blurred(i) && if (same) o.pages[i].origin != PageOrigin.UNREAD && o.pages[i].small != m else (count(d, m) - count(o, m)).let { it > o.unread.size || -it > d.unread.size } && !(every(d, m) && every(o, m)) }.map { it.number }
            if (l.isNotEmpty()) add("En ${these(l)} de $which hay algo pequeño que no es texto (un logotipo, una firma, una imagen) y que no está igual en la otra. No se ha comparado: míralo en el original.") }
    }

    private fun these(l: List<Int>) = (if (l.size == 1) "la página " else "las páginas ") + DocPages.ranges(l)
    /** En medio de una línea y de una frase: ni la empieza ni la termina. */
    private fun inside(p: List<Piece>, lo: Int, hi: Int) = lo > 0 && hi < p.size && !p[lo].first && !p[hi].first && !p[lo - 1].stop && !p[hi - 1].stop && p[lo - 1].role != Role.GAP && p[hi].role != Role.GAP && (lo until hi).none { p[it].stop || p[it].first }
    private const val AROUND = 8; private const val PART = 12
    private fun Int.times() = if (this == 1) "1 vez" else "$this veces"
    /** Lo que rodea a un cambio, sin salirse de su frase si con eso basta para reconocerlo. */
    private fun before(p: List<Piece>, lo: Int): String { val s = max(0, lo - AROUND); val cut = (lo - 3 downTo s + 1).firstOrNull { p[it - 1].stop }; return join(p, cut ?: s, lo) }
    private fun after(p: List<Piece>, hi: Int): String { val e = min(p.size, hi + AROUND); val cut = (hi + 2 until e).firstOrNull { p[it].stop }; return join(p, hi, if (cut == null) e else cut + 1) }
    private fun join(p: List<Piece>, lo: Int, hi: Int) = (lo until hi).filter { p[it].role != Role.GAP }.joinToString(" ") { p[it].text }

    /** «TERCERA. Renta»: el último número de apartado, con lo que lo sigue en su línea. */
    private fun clause(p: List<Piece>, i: Int): String? {
        if (i < 0) return null
        val h = p[i]; val words = mutableListOf(h.text); var j = i + 1; while (j < p.size && words.size < 7 && p[j].spot.page == h.spot.page && p[j].spot.line == h.spot.line && p[j].role != Role.GAP) { words += p[j].text; if (p[j].stop) break; j++ }
        return words.joinToString(" ").trimEnd('.', ':', '-', ',')
    }

    /** Lo que queda de [lo] a [hi] sin lo que se ha movido. */
    private fun free(lo: Int, hi: Int, gone: (Int) -> Boolean): List<Pair<Int, Int>> { val l = mutableListOf<Pair<Int, Int>>(); var i = lo; while (i < hi) { if (gone(i)) { i++; continue }; val s = i; while (i < hi && !gone(i)) i++; l += s to i }; return l }

    /** Dónde partir lo largo ([q]) para que un trozo mida como lo corto ([p]) y el resto sean párrafos enteros. True: el resto va detrás. */
    private fun cut(p: List<Piece>, x: Int, y: Int, q: List<Piece>, z: Int, w: Int): Pair<Int, Boolean>? {
        val n = y - x; if (n == 0 || n >= PART || w - z < n + PART) return null; var best: Pair<Int, Boolean>? = null; var off = PART
        // Junto a una página sin leer no se sabe qué es de qué.
        if ((x until y).any { p[it].role == Role.GAP }) return null
        for (at in z + 1 until w) { if (!q[at].first || !q[at - 1].stop) continue
            if (w - at >= PART && p[y - 1].stop && abs(at - z - n) < off) { off = abs(at - z - n); best = at to true }
            if (at - z >= PART && p[x].first && abs(w - at - n) < off) { off = abs(w - at - n); best = at to false } }
        return best
    }

    /** Un número de apartado al principio de lo que cambia va aparte: si no, taparía un cambio de verdad, o lo parecería. */
    private fun split(pa: List<Piece>, pb: List<Piece>, a: Pair<Int, Int>, b: Pair<Int, Int>, add: (Int, Int, Int, Int) -> Unit) {
        var (x, y) = a; var (z, w) = b
        // Un párrafo nuevo pegado a un cambio pequeño: cada uno en su aviso.
        cut(pa, x, y, pb, z, w)?.let { (at, tail) -> if (tail) { split(pa, pb, a, z to at, add); add(y, y, at, w) } else { add(x, x, z, at); split(pa, pb, a, at to w, add) }; return }
        cut(pb, z, w, pa, x, y)?.let { (at, tail) -> if (tail) { split(pa, pb, x to at, b, add); add(at, y, w, w) } else { add(x, at, z, z); split(pa, pb, at to y, b, add) }; return }
        if (x < y && z < w && pa[x].role == Role.HEAD && pb[z].role == Role.HEAD && (y - x > 1 || w - z > 1)) { add(x, x + 1, z, z + 1); x++; z++ }
        add(x, y, z, w)
    }

    /** Cuántas veces está [k] en [all]. */
    private fun times(all: IntArray, k: IntArray): Int { var n = 0; var i = 0; while (i + k.size <= all.size) { var j = 0; while (j < k.size && all[i + j] == k[j]) j++; if (j == k.size) { n++; i += k.size } else i++ }; return n }

    /** «+50», «−0,5». Con todas sus cifras, sin pasar por números con coma flotante. */
    internal fun minus(x: String, y: String): String? {
        val d = max(x.substringAfter('.', "").length, y.substringAfter('.', "").length)
        fun n(s: String): Long? { val neg = s.startsWith("-"); val t = s.removePrefix("-"); val v = (t.substringBefore('.') + t.substringAfter('.', "").padEnd(d, '0')).takeIf { it.length <= 17 }?.toLongOrNull() ?: return null; return if (neg) -v else v }
        val r = (n(x) ?: return null) - (n(y) ?: return null); val s = abs(r).toString().padStart(d + 1, '0'); val whole = s.dropLast(d).reversed().chunked(3).joinToString(".").reversed()
        return (if (r < 0) "−" else "+") + whole + s.takeLast(d).trimEnd('0').let { if (it.isEmpty()) "" else "," + it.padEnd(2, '0') }
    }

    // --- Leer ---
    private val pageOf = Regex("^(?:p[áa]g(?:ina|\\.)?|page|hoja)\\s*(\\d{1,4})(?:\\s*(?:de|/|of)\\s*(\\d{1,4}))?$", RegexOption.IGNORE_CASE)
    /** Lo leído de una imagen que hay en una página con su propio texto no es su borde. */
    private fun edge(p: PageText): List<Int> { val own = p.lines.any { !it.note && !it.picture && it.text.isNotBlank() }; val l = p.lines.indices.filter { !p.lines[it].note && !(own && p.lines[it].picture) && p.lines[it].text.isNotBlank() }; return (l.take(3) + l.takeLast(3)).distinct() }
    private fun lineKey(s: String) = parts(s).let { w -> buildList { var i = 0; while (i < w.size) { val v = if (w[i].any { it.isDigit() }) DocValues.at(w, i) else null; add(v?.key ?: DocValues.plain(w[i]).ifEmpty { w[i] }); i += v?.runs ?: 1 } } }.joinToString(" ")
    private val hard = Regex("(?<!\\d)[\\u00A0\\u202F\\u2009]|[\\u00A0\\u202F\\u2009](?!\\d)")
    /** El guion que solo se ve al partir una palabra: entre dos letras no está; al final se queda, para unir; en otro sitio («\u00AD850») es un guion. */
    private fun soft(s: String): String { if ('\u00AD' !in s) return s; val end = s.indexOfLast { !it.isWhitespace() }
        return buildString { s.forEachIndexed { i, c -> if (c != '\u00AD') append(c) else if (i == 0 || !s[i - 1].isLetter()) append('-') else if (i == end) append(c) else if (!s[i + 1].isLetter()) append('-') } } }
    /** Las palabras de una versión, para saber si «entre-» y «gará» son una de ellas. */
    private fun words(d: PagedDoc, check: () -> Unit): Set<String> { val all = HashSet<String>(); for (p in d.pages) { check(); for (l in p.lines) parts(l.text).forEach { all += DocValues.plain(it) } }; return all }
    /** Las palabras de una línea. Un espacio duro también separa, salvo entre dos cifras: «1 200» es un número. */
    private fun parts(s: String) = soft(DocValues.tidy(s)).replace(hard, " ").split(' ', '\t', '\n').filter { it.isNotBlank() }
    /** Líneas que se repiten iguales arriba o abajo de la mayoría de las páginas. */
    private fun repeatedKeys(d: PagedDoc): Set<String> {
        val pages = d.pages.filter { it.origin != PageOrigin.UNREAD }; if (pages.size < 3) return emptySet(); val n = HashMap<String, Int>()
        for (p in pages) edge(p).map { lineKey(p.lines[it].text) }.filter { it.isNotEmpty() }.toSet().forEach { n[it] = (n[it] ?: 0) + 1 }
        return n.filter { (_, c) -> c >= 3 && c * 10 >= pages.size * 6 }.keys.toSet()
    }
    /** Los números de página: «Página 3 de 9» si sigue el orden, o un número suelto en el borde que suba de uno en uno en la mayoría de las páginas. */
    private fun pageNumbers(d: PagedDoc): Set<Pair<Int, Int>> {
        val out = mutableSetOf<Pair<Int, Int>>(); val loose = mutableListOf<Triple<Int, Int, Int>>()
        for (p in d.pages) for (l in edge(p)) { val t = p.lines[l].text.trim(); val w = pageOf.find(t)?.groupValues?.get(1)?.toInt()
            if (w == p.number) out += p.number to l else t.trim('-', '–', ' ').takeIf { it.length in 1..4 && it.all { c -> c.isDigit() } }?.let { loose += Triple(p.number, l, it.toInt() - p.number) } }
        loose.groupBy { it.third }.values.filter { g -> val n = g.map { it.first }.toSet().size; n >= 3 && n * 10 >= d.pages.size * 6 }.forEach { g -> g.forEach { out += it.first to it.second } }
        return out
    }
    private val space = Regex("\\s+")
    private val headNumber = Regex("^\\(?\\d{1,2}(?:\\.\\d{1,2}){0,3}(?:\\.|\\)|\\.-|\\.º|º)?$"); private val headLetter = Regex("^[a-zA-Z]\\)$")
    private val ordinals = setOf("primera", "segunda", "tercera", "cuarta", "quinta", "sexta", "septima", "octava", "novena", "decima", "undecima", "duodecima", "decimoprimera", "decimosegunda", "decimotercera", "decimocuarta", "decimoquinta", "primero", "segundo", "tercero", "cuarto", "quinto", "sexto", "septimo", "octavo", "noveno", "decimo")

    private val sides = setOf("izquierda", "izq", "izda", "derecha", "dcha", "drcha")
    private val rooms = setOf("centro", "planta", "piso", "puerta", "escalera", "esc")
    private val measures = setOf("kg", "g", "l", "m", "m2", "cm", "mm", "km", "w", "kw", "kwh", "v", "gb", "mb", "uds", "ud", "metro", "metros", "centimetros", "milimetros", "kilometros", "kilo", "kilos", "kilogramos", "gramos", "litro", "litros", "tonelada", "toneladas", "hectareas")
    private val floors = setOf("exterior", "ext", "interior", "int", "bajo", "atico")
    /** «1.5 Kg», «3º Izquierda», «3º B de la calle…» y «3º Exterior» no son apartados; «1º A efectos de…», «2º Bajo ningún…» y «3. Centro de trabajo», sí. */
    private fun home(number: String, next: String, then: String): Boolean { val w = DocValues.plain(next); if ('º' !in number) return number.last().isDigit() && w in measures
        val goes = next.last().isLetter() && then.isNotEmpty() && then.first().isLowerCase(); val t = DocValues.plain(then); val of = t == "de" || t == "del"
        return w in sides || w in rooms && (!goes || t in sides) || w in floors && (!goes || of || t in sides) || w.length == 1 && w[0].isLetter() && (!goes || of || w[0] !in "aeouy") }
    /** «-gastos no incluidos-»: el guion del final cierra un inciso, no parte una palabra. */
    private fun aside(runs: List<Run>): Boolean {
        // «-El arrendatario…» al empezar una línea, tras acabar una frase, es una lista.
        fun item(i: Int) = runs[i].first && (i == 0 || ends(runs[i - 1].text))
        for (i in runs.lastIndex - 1 downTo maxOf(0, runs.size - 25)) { val t = runs[i].text; if (ends(t)) break; if (!item(i) && t.length > 1 && t[0] in "-–" && t[1].isLetter()) return true; if (t.endsWith("-")) return false }
        return !item(runs.lastIndex) && runs.last().text[0] in "-–"
    }
    /** Cierra frase. */
    private fun ends(s: String) = s.trimEnd('"', '»', '”', ')').lastOrNull().let { it == '.' || it == ':' || it == ';' || it == '?' || it == '!' }

    private fun read(d: PagedDoc, shared: Set<String>, who: String, other: Set<String>, check: () -> Unit): Read {
        val runs = mutableListOf<Run>(); val repeated = LinkedHashMap<String, LinkedHashMap<Int, PageLineAt>>(); val skip = pageNumbers(d); val gaps = mutableMapOf<Int, Int>()
        for (p in d.pages) { check()
            if (p.origin == PageOrigin.UNREAD) { gaps[runs.size] = p.number; runs += Run("", p.number, 0, p.number, 0, true); continue }
            val edges = edge(p).toSet()
            p.lines.forEachIndexed { n, l ->
                if ((p.number to n) in skip) return@forEachIndexed
                if (n in edges) { val k = lineKey(l.text); if (k in shared && repeated[k]?.containsKey(p.number) != true) { repeated.getOrPut(k) { LinkedHashMap() }[p.number] = PageLineAt(l.text.trim(), n); return@forEachIndexed } }
                parts(l.text).forEachIndexed { w, t ->
                    val last = runs.lastOrNull()
                    // «arrenda-» y «miento» en la línea siguiente son una palabra. Con cifras no se une nada.
                    // Si es dudoso (en mayúsculas, o dentro de un inciso), se unen solo si la otra versión tiene la palabra entera.
                    val cut = w == 0 && last != null && last.text.length > 1 && last.text.last() in "-\u00AD" && last.text[last.text.length - 2].isLetter() && t[0].isLetter()
                    if (cut && (last!!.text.last() == '\u00AD' || last.text.length > 2 && t[0].isLowerCase() && !aside(runs) || DocValues.plain(last.text.dropLast(1) + t) in other)) runs[runs.lastIndex] = Run(last.text.dropLast(1) + t, last.page, last.line, p.number, n, last.first)
                    else runs += Run(t, p.number, n, p.number, n, w == 0)
                }
            }
        }
        for (n in runs.indices) { val r = runs[n]; if (r.text.endsWith('\u00AD')) runs[n] = Run(r.text.dropLast(1) + "-", r.page, r.line, r.endPage, r.endLine, r.first) }
        val words = runs.map { it.text }; val out = ArrayList<Piece>(runs.size); var i = 0
        while (i < runs.size) {
            if (i % 4096 == 0) check(); val r = runs[i]
            gaps[i]?.let { n -> out += Piece("", "gap:$who:$n", Role.GAP, null, DocSpot(n, 0, n, 0), true, true); i++; continue }
            val fresh = r.first && (out.isEmpty() || out.last().stop || out.last().role == Role.HEAD); val follow = runs.getOrNull(i + 1)?.takeIf { !it.first && it.text.isNotEmpty() }
            val v = if (r.text.any { it.isDigit() || it in "€$£" }) DocValues.at(words, i) { it < runs.size && runs[it].first } else null
            val head = fresh && (v == null || v.runs == 1 && v.kind == ValueKind.NUMBER) && (headLetter.matches(r.text) || headNumber.matches(r.text) && (!r.text.last().isDigit() || '.' in r.text) && follow?.text?.first { it.isLetterOrDigit() || it == follow.text.last() }?.isUpperCase() == true && !home(r.text, follow.text, runs.getOrNull(i + 2)?.takeIf { !it.first }?.text.orEmpty()) || DocValues.plain(r.text) in ordinals && !r.text.last().isLetter())
            if (head) { // La clave es la misma que en medio de una línea: con otros saltos, «TERCERA.» puede no empezar ninguna.
                out += Piece(r.text, v?.key ?: ("w:" + DocValues.plain(r.text).ifEmpty { r.text }), Role.HEAD, null, DocSpot(r.page, r.line, r.endPage, r.endLine), r.first, false); i++; continue }
            // Un valor no se salta una página sin leer.
            if (v != null && (i + 1 until i + v.runs).none { it in gaps }) { val e = runs[i + v.runs - 1]; val t = words.subList(i, i + v.runs).joinToString(" "); out += Piece(t, v.key, Role.VALUE, v, DocSpot(r.page, r.line, e.endPage, e.endLine), r.first, ends(t)); i += v.runs; continue }
            out += Piece(r.text, "w:" + DocValues.plain(r.text).ifEmpty { r.text }, Role.WORD, null, DocSpot(r.page, r.line, r.endPage, r.endLine), r.first, ends(r.text)); i++
        }
        return Read(out, repeated.mapValues { Repeated(it.value) })
    }

    // --- Lo movido ---
    private class Block(val pairs: List<Pair<Int, Int>>)
    private class Moves(val blocks: List<Block>, val inA: BooleanArray, val inB: BooleanArray)
    /** Doce o más palabras seguidas que faltan en un sitio y sobran en otro. */
    private fun moves(a: IntArray, b: IntArray, match: IntArray, check: () -> Unit): Moves {
        val takenB = BooleanArray(b.size); match.forEach { if (it >= 0) takenB[it] = true }; val inA = BooleanArray(a.size); val inB = BooleanArray(b.size)
        val at = HashMap<Long, IntArray>()
        fun key(k: IntArray, i: Int): Long { var h = 1125899906842597L; for (n in 0 until 5) h = 31 * h + k[i + n] * 2654435761L; return h }
        for (j in 0..b.size - 5) if ((0 until 5).none { takenB[j + it] }) { val k = key(b, j); val l = at[k]; if (l == null) at[k] = intArrayOf(j) else if (l.size < 4) at[k] = l + j }
        val found = mutableListOf<Triple<Int, Int, Int>>(); var i = 0
        while (i <= a.size - 5) {
            if (i % 4096 == 0) check(); if (match[i] >= 0) { i++; continue }
            var best = 0; var where = 0
            // Con más de tres sitios posibles no se sabe cuál es: se queda como quitado y añadido.
            if ((0 until 5).none { match[i + it] >= 0 }) at[key(a, i)]?.takeIf { it.size <= 3 }?.forEach { j -> var n = 0; while (i + n < a.size && j + n < b.size && match[i + n] < 0 && !takenB[j + n] && !inB[j + n] && a[i + n] == b[j + n]) n++; if (n > best) { best = n; where = j } }
            if (best >= 5) { found += Triple(i, where, best); for (n in 0 until best) { inA[i + n] = true; inB[where + n] = true }; i += best } else i++
        }
        // Un importe cambiado en medio no parte en dos la cláusula movida.
        val groups = mutableListOf<MutableList<Triple<Int, Int, Int>>>()
        for (f in found) { val p = groups.lastOrNull()?.last(); val da = if (p == null) 99 else f.first - p.first - p.third; val db = if (p == null) 99 else f.second - p.second - p.third; if (da in 0..6 && db in 0..6 && (f.first - da until f.first).none { match[it] >= 0 } && (f.second - db until f.second).none { takenB[it] }) groups.last() += f else groups += mutableListOf(f) }
        val blocks = mutableListOf<Block>()
        for (g in groups) { val pairs = g.flatMap { (x, y, n) -> (0 until n).map { x + it to y + it } }; val long = pairs.size >= PART
            // Lo de en medio es del bloque: su cambio se cuenta dentro.
            for (x in pairs.first().first..pairs.last().first) inA[x] = long; for (y in pairs.first().second..pairs.last().second) inB[y] = long
            if (long) blocks += Block(pairs) }
        return Moves(blocks, inA, inB)
    }
}

/** Empareja dos listas de números conservando el orden. [match]: con cuál de la segunda va cada uno de la primera, o −1. */
internal class Aligner(private val a: IntArray, private val b: IntArray, private val check: () -> Unit) {
    val match = IntArray(a.size) { -1 }; var coarse = false; private set
    /** Trabajo total que se permite al afinar: con textos que no se parecen, crece al cuadrado. */
    private var budget = 60_000_000L

    fun run(aLo0: Int, aHi0: Int, bLo0: Int, bHi0: Int, k0: Int) {
        var aLo = aLo0; var aHi = aHi0; var bLo = bLo0; var bHi = bHi0
        while (aLo < aHi && bLo < bHi && a[aLo] == b[bLo]) match[aLo++] = bLo++
        while (aLo < aHi && bLo < bHi && a[aHi - 1] == b[bHi - 1]) match[--aHi] = --bHi
        if (aLo >= aHi || bLo >= bHi) return
        check()
        // Primero, lo que solo está una vez en cada lado: es lo que no se puede confundir.
        for (k in listOf(5, 3, 1)) { if (k > k0) continue; val l = anchors(aLo, aHi, bLo, bHi, k); if (l.isEmpty()) continue
            var x = aLo; var y = bLo; for ((i, j) in l) { if (i < x || j < y) continue; run(x, i, y, j, k); for (n in 0 until k) match[i + n] = j + n; x = i + k; y = j + k }; run(x, aHi, y, bHi, k); return }
        myers(aLo, aHi, bLo, bHi)
    }

    private fun hash(l: IntArray, i: Int, k: Int): Long { var h = 7L; for (n in 0 until k) h = h * 1_000_003L + l[i + n] + 1; return h }
    private fun anchors(aLo: Int, aHi: Int, bLo: Int, bHi: Int, k: Int): List<Pair<Int, Int>> {
        if (aHi - aLo < k || bHi - bLo < k) return emptyList()
        fun once(l: IntArray, lo: Int, hi: Int): HashMap<Long, Int> { val m = HashMap<Long, Int>(); for (i in lo..hi - k) { val h = hash(l, i, k); m[h] = if (h in m) -1 else i }; return m }
        val mb = once(b, bLo, bHi); val c = once(a, aLo, aHi).entries.mapNotNull { (h, i) -> val j = mb[h] ?: -1; if (i >= 0 && j >= 0 && (0 until k).all { a[i + it] == b[j + it] }) i to j else null }.sortedBy { it.first }; if (c.isEmpty()) return c
        // La lista más larga que va en orden en los dos.
        val tails = IntArray(c.size); val prev = IntArray(c.size); var n = 0
        for (x in c.indices) { var lo = 0; var hi = n; while (lo < hi) { val m = (lo + hi) / 2; if (c[tails[m]].second < c[x].second) lo = m + 1 else hi = m }; prev[x] = if (lo > 0) tails[lo - 1] else -1; tails[lo] = x; if (lo == n) n++ }
        val out = ArrayList<Pair<Int, Int>>(n); var x = tails[n - 1]; while (x >= 0) { out += c[x]; x = prev[x] }; out.reverse(); return out
    }

    /** Myers: el menor número de cambios. Si hacen falta demasiados, el tramo se queda entero sin emparejar y se dice. */
    private fun myers(aLo: Int, aHi: Int, bLo: Int, bHi: Int) {
        val n = aHi - aLo; val m = bHi - bLo; val most = min(n + m, 1500); val v = IntArray(2 * most + 3); val o = most + 1; val trace = ArrayList<IntArray>()
        for (d in 0..most) {
            if (d % 64 == 0) check(); trace += v.copyOfRange(o - d - 1, o + d + 2); var x0 = 0
            for (k in -d..d step 2) {
                var x = if (k == -d || (k != d && v[o + k - 1] < v[o + k + 1])) v[o + k + 1] else v[o + k - 1] + 1; var y = x - k; x0 = x
                while (x < n && y < m && a[aLo + x] == b[bLo + y]) { x++; y++ }; budget -= x - x0 + 1; v[o + k] = x
                if (x >= n && y >= m) return back(aLo, bLo, n, m, trace, d)
            }
            if (budget < 0) break
        }
        coarse = true
    }
    private fun back(aLo: Int, bLo: Int, n: Int, m: Int, trace: List<IntArray>, last: Int) {
        var x = n; var y = m
        for (d in last downTo 0) { val v = trace[d]; val o = d + 1; val k = x - y; val from = if (k == -d || (k != d && v[o + k - 1] < v[o + k + 1])) k + 1 else k - 1; val px = if (d == 0) 0 else v[o + from]; val py = if (d == 0) 0 else px - from
            while (x > px && y > py) { x--; y--; match[aLo + x] = bLo + y }
            if (d > 0) { x = px; y = py } }
    }

    /** Lo añadido o quitado que se puede correr sin cambiar nada empieza donde empieza un párrafo: «C. … B. …» se lee mejor que «… B. C.». */
    fun slide(same: (Int, Int) -> Boolean, startB: (Int) -> Boolean, startA: (Int) -> Boolean) {
        var i = 0; var j = 0
        while (i < a.size || j < b.size) {
            if (i < a.size && match[i] == j) { i++; j++; continue }
            val i0 = i; val j0 = j; while (i < a.size && match[i] < 0) i++; j = if (i < a.size) match[i] else b.size
            if (i0 == i && j > j0 && !startB(j0)) { var n = 0; while (n < 400 && i0 - n > 0 && j0 - n > 0 && match[i0 - n - 1] == j0 - n - 1 && a[i0 - n - 1] == b[j - n - 1] && same(i0 - n - 1, j - n - 1)) { n++; if (startB(j0 - n)) { for (s in 1..n) match[i0 - s] = j - s; break } } }
            else if (j0 == j && i > i0 && !startA(i0)) { var n = 0; while (n < 400 && i0 - n > 0 && j0 - n > 0 && match[i0 - n - 1] == j0 - n - 1 && a[i - n - 1] == b[j0 - n - 1] && same(i - n - 1, j0 - n - 1)) { n++; if (startA(i0 - n)) { for (s in 1..n) { match[i0 - s] = -1 }; for (s in 1..n) match[i - s] = j0 - s; break } } }
        }
    }
}
