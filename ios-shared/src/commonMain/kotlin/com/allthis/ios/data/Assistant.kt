package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.plus

/**
 * Asistente del iPhone sin modelo de IA (el iPhone 13 no tiene Apple Intelligence): las mismas reglas que usa Android cuando no
 * hay modelo descargado (`CaptureSplitter`, `CaptureClassifier` y `TextNormalizer` de `core-common`), con kotlinx-datetime.
 */
object TextNorm {
    private val accents = mapOf('á' to 'a', 'à' to 'a', 'ä' to 'a', 'â' to 'a', 'é' to 'e', 'è' to 'e', 'ë' to 'e', 'ê' to 'e',
        'í' to 'i', 'ì' to 'i', 'ï' to 'i', 'î' to 'i', 'ó' to 'o', 'ò' to 'o', 'ö' to 'o', 'ô' to 'o', 'ú' to 'u', 'ù' to 'u',
        'ü' to 'u', 'û' to 'u', 'ñ' to 'n', 'ç' to 'c')
    private val spaces = Regex("\\s+")

    /** Minúsculas, sin acentos y con los espacios compactados. */
    fun normalize(s: String): String = s.lowercase().map { accents[it] ?: it }.joinToString("").replace(spaces, " ").trim()
    fun words(s: String): List<String> = normalize(s).split(Regex("[^a-z0-9\\p{L}]+")).filter { it.isNotBlank() }
    fun matches(haystack: String, query: String): Boolean { val h = normalize(haystack); return normalize(query).split(' ').filter { it.isNotBlank() }.all { h.contains(it) } }
}

enum class CaptureType(val label: String) { TASK("Tarea"), NOTE("Nota"), LINK("Enlace") }

/** Un asunto propuesto. [fromAi]: lo separó y tituló el modelo local (las fechas siempre las calculan las reglas). */
data class Organized(val type: CaptureType, val title: String, val due: LocalDate?, val time: LocalTime?, val url: String?, val source: String, val fromAi: Boolean = false)

object Capture {
    private val bullet = Regex("^\\s*(?:[-*•·–]|\\d+[.)]|\\[ ?\\])\\s*")
    private val url = Regex("(https?://\\S+|www\\.\\S+)", RegexOption.IGNORE_CASE)
    private val actionVerbs = setOf(
        "comprar", "llamar", "pagar", "enviar", "mandar", "recoger", "pedir", "reservar", "renovar", "hacer",
        "preparar", "revisar", "contestar", "responder", "escribir", "ir", "llevar", "devolver", "cambiar", "arreglar",
        "limpiar", "estudiar", "terminar", "entregar", "cancelar", "sacar", "buscar", "apuntar", "tomar",
    )
    private val time = Regex("\\ba las (\\d{1,2})(?::(\\d{2}))?\\b|\\b(\\d{1,2}):(\\d{2})\\b|\\b(\\d{1,2}) ?h\\b")
    private val date = Regex("\\b(\\d{1,2})[/-](\\d{1,2})(?:[/-](\\d{2,4}))?\\b")
    private val weekdays = mapOf("lunes" to DayOfWeek.MONDAY, "martes" to DayOfWeek.TUESDAY, "miercoles" to DayOfWeek.WEDNESDAY,
        "jueves" to DayOfWeek.THURSDAY, "viernes" to DayOfWeek.FRIDAY, "sabado" to DayOfWeek.SATURDAY, "domingo" to DayOfWeek.SUNDAY)

    /** Separa un texto libre en asuntos: líneas, viñetas o punto y coma. */
    fun split(text: String): List<String> = text.split('\n', ';').map { it.replace(bullet, "").trim() }.filter { it.isNotEmpty() }

    fun organize(text: String, now: LocalDateTime, max: Int = 30): List<Organized> = split(text).take(max).map { classify(it, now) }

    /**
     * Primera dirección del texto (http://, https:// o www.) sin la puntuación que la sigue en una frase: «mira https://x.es/a.»
     * da «https://x.es/a» (antes se guardaba con el punto y el enlace podía no abrir la página). Los paréntesis que son de la
     * propia dirección (`…/Kotlin_(lenguaje)`) se respetan. null si no hay ninguna.
     */
    fun findUrl(text: String): String? =
        url.find(text)?.value?.let(::trimUrl)?.takeIf { it.length > 4 && it.lowercase() !in setOf("http://", "https://", "www") }

    internal fun trimUrl(u: String): String {
        var s = u
        while (s.isNotEmpty()) {
            val drop = when (s.last()) {
                '.', ',', ';', ':', '!', '?', '»', '"', '\'', '>', '…' -> true
                ')' -> s.count { it == '(' } < s.count { it == ')' }
                ']' -> s.count { it == '[' } < s.count { it == ']' }
                else -> false
            }
            if (!drop) break
            s = s.dropLast(1)
        }
        return s
    }

    fun classify(raw: String, now: LocalDateTime): Organized {
        findUrl(raw)?.let { found ->
            val u = if (found.startsWith("www.", true)) "https://$found" else found
            return Organized(CaptureType.LINK, raw.replace(found, "").trim().trimEnd { it.isWhitespace() || it in ".,;:" }.ifBlank { u }, null, null, u, raw)
        }
        val n = TextNorm.normalize(raw)
        val words = TextNorm.words(raw)
        val today = now.date
        var day: LocalDate? = when {
            "pasado manana" in n -> today.plus(2, DateTimeUnit.DAY)
            // «mañana» = día siguiente, salvo «por/de/la mañana» (franja horaria).
            Regex("(?<!la )\\bmanana\\b").containsMatchIn(n) -> today.plus(1, DateTimeUnit.DAY)
            Regex("\\b(hoy|esta tarde|esta noche)\\b").containsMatchIn(n) -> today
            else -> null
        }
        if (day == null) weekdays.entries.firstOrNull { it.key in words }?.let { (_, dow) ->
            var d = today.plus(1, DateTimeUnit.DAY)
            while (d.dayOfWeek != dow) d = d.plus(1, DateTimeUnit.DAY)
            day = d
        }
        if (day == null) date.find(n)?.let { m ->
            val d = m.groupValues[1].toInt(); val mo = m.groupValues[2].toInt()
            val y = m.groupValues[3].takeIf { it.isNotEmpty() }?.toInt()?.let { if (it < 100) 2000 + it else it }
            runCatching {
                var c = LocalDate(y ?: today.year, mo, d)
                if (y == null && c < today) c = LocalDate(c.year + 1, mo, d)
                day = c
            }
        }
        var t: LocalTime? = null
        time.find(n)?.let { m ->
            val h = (m.groups[1] ?: m.groups[3] ?: m.groups[5])?.value?.toInt()
            val min = (m.groups[2] ?: m.groups[4])?.value?.toInt() ?: 0
            if (h != null && h in 0..23 && min in 0..59) t = LocalTime(if (h in 1..11 && ("tarde" in n || "noche" in n)) h + 12 else h, min)
        }
        if (t == null) { if ("esta tarde" in n) t = LocalTime(18, 0) else if ("esta noche" in n) t = LocalTime(21, 0) }
        if (day == null && t != null) day = if (t!! > now.time) today else today.plus(1, DateTimeUnit.DAY)
        val isAction = words.take(3).any { it in actionVerbs } || n.startsWith("tengo que") || n.startsWith("hay que") || n.startsWith("recordar")
        val type = if (day != null || isAction) CaptureType.TASK else CaptureType.NOTE
        return Organized(type, raw.trim(), day, t, null, raw)
    }
}

/**
 * Búsqueda en todo lo guardado («Preguntar sobre tus datos» y el buscador universal del Inicio): sin tildes ni mayúsculas, con meses
 * en español («nómina julio»), fechas («15/7», «2025-07-15», «2025»), coincidencia aproximada (una o dos letras de diferencia) y
 * filtro por sección. La bóveda nunca entra (está cifrada y no se mira).
 */
object DataSearch {
    /** [kind] e [id] dicen qué abrir: ver [Target]. [group] es la sección para los filtros («Registros» agrupa todas las fichas). */
    data class Hit(val section: String, val title: String, val detail: String, val kind: String = "", val id: String = "", val group: String = section, val score: Int = 0, val recKind: String = "")

    object Target { const val NOTE = "nota"; const val PAGE = "pagina"; const val TASK = "tarea"; const val EVENT = "evento"; const val MOVEMENT = "movimiento"; const val REC = "registro"; const val SHOP = "compra"; const val QR = "qr"; const val FILE = "archivo"; const val DOC = "documento" }

    /**
     * Registros que nunca salen en el buscador ni en las respuestas del Asistente: datos de salud, ciclo y ficha de
     * emergencia ([DailySummary.sensitive]), y aparcamiento y trayectos (dónde está la persona), como `notIndexed` en Android.
     */
    internal val notSearchable: Set<String> = DailySummary.sensitive + setOf("parking", "drive")

    /** Filtros del buscador. */
    val groups =listOf("Notas", "Páginas", "Tareas", "Eventos", "Finanzas", "Registros", "Compra", "QR", "Archivos", "Documentos")

    private val stop = setOf("el", "la", "los", "las", "de", "del", "que", "cuando", "donde", "como", "mi", "mis", "un", "una", "y", "a", "en", "por", "para", "es", "fue", "hay", "tengo", "cual", "cuanto", "cuantos", "lo", "se", "me", "al", "con", "su")
    val months = mapOf("enero" to 1, "febrero" to 2, "marzo" to 3, "abril" to 4, "mayo" to 5, "junio" to 6, "julio" to 7, "agosto" to 8,
        "septiembre" to 9, "setiembre" to 9, "octubre" to 10, "noviembre" to 11, "diciembre" to 12)
    private val isoDate = Regex("\\b(\\d{4})-(\\d{1,2})-(\\d{1,2})\\b")
    private val dmy = Regex("\\b(\\d{1,2})[/.-](\\d{1,2})(?:[/.-](\\d{2,4}))?\\b")

    /** Un término de la búsqueda: palabra, mes, año o fecha (completa «2025-07-15» o sin año «-07-15»). */
    internal sealed interface Term {
        data class Word(val w: String) : Term
        data class Month(val m: Int, val w: String) : Term
        data class Year(val y: String) : Term
        data class Day(val iso: String) : Term
    }

    internal fun terms(query: String): List<Term> {
        var q = TextNorm.normalize(query)
        val out = mutableListOf<Term>()
        fun two(s: String) = s.padStart(2, '0')
        isoDate.findAll(q).forEach { m -> out += Term.Day("${m.groupValues[1]}-${two(m.groupValues[2])}-${two(m.groupValues[3])}") }
        q = q.replace(isoDate, " ")
        dmy.findAll(q).forEach { m ->
            val d = m.groupValues[1].toInt(); val mo = m.groupValues[2].toInt()
            if (d in 1..31 && mo in 1..12) {
                val y = m.groupValues[3].takeIf { it.isNotEmpty() }?.let { if (it.length == 2) "20$it" else it }
                out += Term.Day("${y.orEmpty()}-${two(mo.toString())}-${two(d.toString())}")
            }
        }
        q = q.replace(dmy, " ")
        TextNorm.words(q).filter { it.length > 1 && it !in stop }.distinct().forEach { w ->
            out += when {
                w in months -> Term.Month(months.getValue(w), w)
                w.length == 4 && (w.startsWith("19") || w.startsWith("20")) && w.all(Char::isDigit) -> Term.Year(w)
                else -> Term.Word(w)
            }
        }
        return out
    }

    /** Lo que se puede encontrar: texto donde buscar y fechas AAAA-MM-DD. */
    private class Item(val hit: Hit, text: String, val dates: List<String>, val order: String) {
        val norm = TextNorm.normalize(text)
        val words by lazy { TextNorm.words(text).toSet() }
    }

    /** Distancia de edición con tope: si pasa de [max] devuelve max + 1. */
    internal fun distance(a: String, b: String, max: Int): Int {
        if (kotlin.math.abs(a.length - b.length) > max) return max + 1
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1); cur[0] = i
            var best = cur[0]
            for (j in 1..b.length) {
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
                best = minOf(best, cur[j])
            }
            if (best > max) return max + 1
            prev = cur
        }
        return prev[b.length]
    }

    /** Errores que se perdonan según lo larga que es la palabra. */
    private fun tolerance(w: String) = when { w.length < 4 -> 0; w.length < 8 -> 1; else -> 2 }

    private fun score(item: Item, t: Term): Int = when (t) {
        is Term.Day -> if (item.dates.any { if (t.iso.startsWith("-")) it.endsWith(t.iso) else it == t.iso }) 4 else 0
        is Term.Year -> if (item.dates.any { it.startsWith(t.y) }) 2 else if (item.norm.contains(t.y)) 3 else 0
        is Term.Month -> if (item.norm.contains(t.w)) 3 else if (item.dates.any { it.length >= 7 && it.substring(5, 7).toIntOrNull() == t.m }) 2 else 0
        is Term.Word -> when {
            item.norm.contains(t.w) -> 3
            tolerance(t.w) > 0 && item.words.any { distance(it, t.w, tolerance(t.w)) <= tolerance(t.w) } -> 1
            else -> 0
        }
    }

    /** Lo que exigen los operadores: frases y palabras de «OR» tal cual (sin erratas), nada de lo excluido y fechas en el intervalo. */
    private fun passes(item: Item, q: SearchQuery): Boolean {
        if (!q.hasOperators) return true
        if (q.phrases.any { !item.norm.contains(it) }) return false
        if (q.excluded.any { item.norm.contains(it) }) return false
        if (q.anyOf.any { alt -> alt.none { item.norm.contains(it) } }) return false
        if (q.from != null || q.to != null) {
            val days = item.dates.filter { it.length >= 10 }.map { it.take(10) }
            if (days.none { (q.from == null || it >= q.from) && (q.to == null || it <= q.to) }) return false
        }
        return true
    }

    private fun items(d: AppData): List<Item> {
        val out = mutableListOf<Item>()
        fun day(ms: Long) = if (ms > 0) Format.dayOf(ms) else null
        d.notes.forEach { out += Item(Hit("Notas", it.title.ifBlank { "Sin título" }, it.body.lineSequence().firstOrNull().orEmpty().take(120), Target.NOTE, it.id), it.title + " " + it.body, listOfNotNull(day(it.createdAt), day(it.updatedAt)), day(it.updatedAt).orEmpty()) }
        d.pages.forEach { p -> out += Item(Hit("Páginas", Pages.title(p), Pages.count(p), Target.PAGE, p.id), Pages.words(p), listOfNotNull(day(p.updatedAt)), day(p.updatedAt).orEmpty()) }
        d.tasks.forEach { out += Item(Hit("Tareas", it.title, listOfNotNull(it.due?.let(Format::date), if (it.done) "hecha" else "pendiente").joinToString(" · "), Target.TASK, it.id), it.title, listOfNotNull(it.due, day(it.createdAt)), it.due ?: day(it.createdAt).orEmpty()) }
        d.events.forEach { out += Item(Hit("Cuentas atrás", it.title, Format.date(it.date), Target.EVENT, it.id, group = "Eventos"), it.title, listOf(it.date), it.date) }
        d.shopping.forEach { out += Item(Hit("Compra", it.title, listOfNotNull(it.quantity.ifBlank { null }, if (it.done) "comprado" else "pendiente").joinToString(" · "), Target.SHOP, it.id), it.title + " " + it.quantity, emptyList(), "") }
        d.movements.forEach { out += Item(Hit("Finanzas", it.note.ifBlank { it.category }, "${if (it.income) "+" else "−"}${Format.money(it.cents)} · ${it.category} · ${Format.date(it.date)}", Target.MOVEMENT, it.id), it.category + " " + it.note + " " + (if (it.income) "ingreso" else "gasto"), listOf(it.date), it.date) }
        val kindTitle = RecordSpecs.allKinds.associate { it.kind to it.tab }
        // Fuera del buscador (y de lo que el Asistente lee): salud, ciclo y ficha de emergencia, y dónde aparcas o por dónde vas (como en Android).
        d.records.filterNot { it.kind in notSearchable }.forEach { r ->
            out += Item(Hit(kindTitle[r.kind] ?: "Registros", r.title, listOfNotNull(r.date?.let(Format::date), r.place.ifBlank { null }, r.person.ifBlank { null }, r.amountCents?.let(Format::money)).joinToString(" · "), Target.REC, r.id, group = "Registros", recKind = r.kind),
                listOf(r.title, r.person, r.place, r.status, r.note, r.tags.joinToString(" "), kindTitle[r.kind].orEmpty(), RecordText.searchable(r)).joinToString(" "), listOfNotNull(r.date, r.endDate, day(r.createdAt)) + r.history, r.date ?: day(r.createdAt).orEmpty())
        }
        d.qr.forEach { out += Item(Hit("QR", it.text.take(80), "${it.origin} · ${Format.date(Format.dayOf(it.at))}", Target.QR, it.id), it.text, listOfNotNull(day(it.at)), day(it.at).orEmpty()) }
        d.files.forEach { out += Item(Hit("Archivos", it.name, listOfNotNull(it.kind, Format.date(Format.dayOf(it.at)), it.text.take(80).ifBlank { null }).joinToString(" · "), Target.FILE, it.id, recKind = it.kind), it.name + " " + it.text, listOfNotNull(day(it.at)), day(it.at).orEmpty()) }
        d.docs.forEach { doc ->
            // Como el índice de Android (`linkUrl`): un enlace guardado también se encuentra por su dirección.
            out += Item(Hit("Documentos", doc.title, listOfNotNull(doc.category, doc.reference.ifBlank { null }, doc.url.ifBlank { null }?.let(Docs::linkTitle),
                doc.expires?.let { "caduca ${Format.date(it)}" }).joinToString(" · "), Target.DOC, doc.id),
                listOf(doc.title, doc.fileName, doc.category, doc.tags.joinToString(" "), doc.reference, doc.note, doc.ocr, doc.url).joinToString(" "), listOfNotNull(doc.expires, day(doc.createdAt)), day(doc.createdAt).orEmpty())
        }
        return out
    }

    /** Trozo del texto alrededor de la primera palabra encontrada (para enseñar dónde aparece en el OCR). */
    fun snippet(text: String, query: String, size: Int = 90): String? {
        val words = terms(query).mapNotNull { (it as? Term.Word)?.w ?: (it as? Term.Month)?.w }
        val flat = text.replace(Regex("\\s+"), " ").trim()
        val norm = TextNorm.normalize(flat)
        // normalize() conserva la longitud (cambia letra por letra y los espacios ya están compactados).
        if (norm.length != flat.length) return null
        val at = words.mapNotNull { w -> norm.indexOf(w).takeIf { it >= 0 } }.minOrNull() ?: return null
        val from = (at - size / 3).coerceAtLeast(0)
        val to = (from + size).coerceAtMost(flat.length)
        return (if (from > 0) "…" else "") + flat.substring(from, to).trim() + if (to < flat.length) "…" else ""
    }

    /**
     * «Quizá quisiste decir» (como `correctedQuery` de Android): si alguna palabra de [query] no aparece tal cual en ningún dato
     * pero se parece a una que sí está (1 letra en palabras de 4 a 7, 2 en las más largas), devuelve la búsqueda corregida.
     * Solo si con ella hay un resultado exacto (que contiene todas las palabras); si no, null. Se corrige con el vocabulario de
     * los mismos datos que se buscan (sin la bóveda ni las secciones protegidas cerradas). [group] filtra por sección.
     */
    fun didYouMean(d: AppData, query: String, group: String? = null): String? {
        val words = terms(query).filterIsInstance<Term.Word>().map { it.w }
        if (words.isEmpty()) return null
        val pool = items(d).filter { group == null || it.hit.group == group }
        val missing = words.filter { w -> pool.none { it.norm.contains(w) } }
        if (missing.isEmpty()) return null
        val freq = pool.flatMap { it.words }.filter { it.length >= 3 }.groupingBy { it }.eachCount()
        val fixes = missing.mapNotNull { w ->
            val tol = tolerance(w)
            if (tol == 0) return@mapNotNull null
            freq.keys.asSequence().map { it to distance(it, w, tol) }.filter { it.second <= tol }
                .minWithOrNull(compareBy<Pair<String, Int>>({ it.second }, { -(freq[it.first] ?: 0) }, { it.first }))?.let { w to it.first }
        }.toMap()
        if (fixes.isEmpty()) return null
        val fixed = words.map { fixes[it] ?: it }
        if (pool.none { item -> fixed.all { item.norm.contains(it) } }) return null
        // Se cambia solo la palabra con la errata; el resto de lo escrito (fechas, tildes) se queda como estaba.
        return query.trim().split(Regex("\\s+")).joinToString(" ") { token ->
            val parts = TextNorm.words(token)
            if (parts.size == 1 && parts[0] in fixes) fixes.getValue(parts[0]) else token
        }
    }

    /**
     * Autocompletado del buscador (`suggestions` de Android): palabras de los títulos que empiezan por la última palabra escrita
     * (2 letras o más) y no son ella misma, las más frecuentes primero; delante va lo ya escrito. Solo mira los datos que se le
     * pasan (sin la bóveda ni las secciones protegidas cerradas). [group] filtra por sección.
     */
    /**
     * Palabras de tus títulos (las más repetidas, de 4 letras o más, tal cual se escribieron) para ayudar al dictado del buscador
     * (plan 3.7, `contextualStrings` del reconocimiento de voz). [suggestions] con la consulta vacía no vale: devuelve una lista vacía.
     */
    fun vocabulary(d: AppData, limit: Int = 100): List<String> = items(d).asSequence()
        .flatMap { it.hit.title.split(Regex("[^\\p{L}\\p{N}]+")).asSequence() }
        .filter { w -> w.length >= 4 && w.any { it.isLetter() } }
        .groupingBy { it }.eachCount().entries
        .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
        .map { it.key }.distinctBy { TextNorm.normalize(it) }.take(limit).toList()

    fun suggestions(d: AppData, query: String, limit: Int = 6, group: String? = null): List<String> {
        if (query.isEmpty() || query.last().isWhitespace()) return emptyList()
        val words = TextNorm.words(query)
        val last = words.lastOrNull()?.takeIf { it.length >= 2 } ?: return emptyList()
        // Lo ya escrito se queda tal cual (fechas como «15/7», tildes y mayúsculas), como en [didYouMean]: solo se cambia la última
        // palabra. Antes se volvía a montar con las palabras normalizadas y «15/7 segu» pasaba a «15 7 seguro», que ya no filtraba por fecha.
        val tail = query.takeLastWhile { it.isLetterOrDigit() }
        if (tail.isEmpty()) return emptyList()
        val head = query.dropLast(tail.length)
        return items(d).asSequence().filter { group == null || it.hit.group == group }
            .flatMap { TextNorm.words(it.hit.title).asSequence() }
            .filter { it.startsWith(last) && it != last && it.length > last.length }
            .groupingBy { it }.eachCount().entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key.length }.thenBy { it.key })
            .take(limit).map { head + it.key }
    }

    /**
     * Busca en todo. Con [requireAll] (buscador universal) quedan primero los que cumplen todos los términos; si ninguno los cumple
     * todos, se enseñan los que cumplen alguno (salvo con [strictAll]: entonces nada). Sin él se ordena por cuántos términos coinciden. [group] filtra por sección.
     */
    fun search(d: AppData, query: String, max: Int = 40, group: String? = null, requireAll: Boolean = false, strictAll: Boolean = false): List<Hit> {
        // Operadores ([SearchQuery]): frases, -excluir, OR, tipo:, desde:/hasta:. Sin ellos, todo sigue igual que antes.
        val sq = SearchQuery.parse(query)
        val ts = terms(if (sq.hasOperators) sq.plain else query)
        if (ts.isEmpty() && !sq.hasOperators) return emptyList()
        val inGroup = sq.group ?: group
        if (sq.group != null && group != null && sq.group != group) return emptyList()
        val scored = items(d).filter { inGroup == null || it.hit.group == inGroup }.filter { passes(it, sq) }.mapNotNull { item ->
            if (ts.isEmpty()) return@mapNotNull Triple(item, 0, 1)
            val per = ts.map { score(item, it) }
            val total = per.sum()
            if (total == 0) null else Triple(item, per.count { it > 0 }, total)
        }
        val all = scored.filter { it.second == ts.size }
        val chosen = if (requireAll && (all.isNotEmpty() || strictAll)) all else scored
        return chosen.sortedWith(compareByDescending<Triple<Item, Int, Int>> { it.second }.thenByDescending { it.third }.thenByDescending { it.first.order })
            .take(max).map { (item, _, total) ->
                val h = item.hit.copy(score = total)
                if (h.kind != Target.DOC) return@map h
                val doc = d.docs.firstOrNull { it.id == h.id }
                if (doc == null || doc.ocr.isBlank() || TextNorm.matches(h.title + " " + h.detail, query)) h
                else snippet(doc.ocr, query)?.let { h.copy(detail = it) } ?: h
            }
    }
}
