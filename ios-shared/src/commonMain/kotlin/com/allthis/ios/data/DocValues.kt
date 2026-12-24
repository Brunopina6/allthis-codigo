package com.allthis.ios.data

/** Lo que más importa al comparar dos versiones. [NUMBER]: cualquier otra cosa con cifras. */
enum class ValueKind(val label: String) { MONEY("Importe"), PERCENT("Porcentaje"), DATE("Fecha"), TERM("Plazo"), IBAN("Cuenta"), TAX_ID("NIF"), NUMBER("Número") }

/** Un valor que ocupa [runs] palabras seguidas. [key]: iguales si valen lo mismo, se escriban como se escriban. [amount] y [unit]: el número y lo que lo acompaña. [doubt]: algo no cuadra. */
data class DocValue(val kind: ValueKind, val runs: Int, val key: String, val amount: String? = null, val unit: String? = null, val doubt: String? = null)

/** Reconoce valores en palabras seguidas de un documento en español. No interpreta: lo que no es seguro se queda como está escrito. */
object DocValues {
    private val months = listOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre")
    private val terms = mapOf("dia" to "día", "dias" to "día", "mes" to "mes", "meses" to "mes", "ano" to "año", "anos" to "año", "semana" to "semana", "semanas" to "semana", "hora" to "hora", "horas" to "hora", "trimestre" to "trimestre", "trimestres" to "trimestre")
    private val sorts = setOf("naturales", "natural", "habiles", "habil", "laborables", "laborable")
    private val money = mapOf("€" to "€", "euro" to "€", "euros" to "€", "eur" to "€", "$" to "$", "usd" to "$", "dolar" to "$", "dolares" to "$", "£" to "£", "gbp" to "£", "libras" to "£")
    private val numbers = setOf("cero", "dos", "tres", "cuatro", "cinco", "seis", "siete", "ocho", "nueve", "diez", "once", "doce", "trece", "catorce", "quince", "dieciseis", "diecisiete", "dieciocho", "diecinueve", "veinte", "veintiuno", "veintidos", "veintitres", "veinticuatro", "veinticinco", "veintiseis", "veintisiete", "veintiocho", "veintinueve", "treinta", "cuarenta", "cincuenta", "sesenta", "setenta", "ochenta", "noventa", "cien", "ciento", "doscientos", "trescientos", "cuatrocientos", "quinientos", "seiscientos", "setecientos", "ochocientos", "novecientos", "mil", "millon", "millones", "mitad", "doble", "triple")
    private val strong = numbers + months + terms.keys + sorts + money.keys + setOf(
        "no", "ni", "sin", "nunca", "jamas", "ningun", "ninguno", "ninguna", "nada", "tampoco", "salvo", "excepto", "solo", "unicamente",
        "mensual", "mensuales", "anual", "anuales", "trimestral", "trimestrales", "bimestral", "bimestrales", "semestral", "semestrales", "semanal", "semanales", "diario", "diaria", "quincenal", "quincenales",
        "bruto", "brutos", "neto", "netos", "iva", "irpf", "incluido", "incluida", "incluidos", "incluidas", "excluido", "excluida", "excluidos", "excluidas",
        "debera", "deberan", "podra", "podran", "deberia", "deberian", "podria", "podrian", "revocable", "irrevocable", "renovable", "prorrogable", "improrrogable", "indefinido", "indefinida", "gratuito", "gratuita", "obligatorio", "obligatoria", "opcional",
    )

    private val loose = mapOf('\u0300' to ("aeiouAEIOU" to "àèìòùÀÈÌÒÙ"), '\u0301' to ("aeiouAEIOU" to "áéíóúÁÉÍÓÚ"), '\u0303' to ("nN" to "ñÑ"), '\u0308' to ("aeiouAEIOU" to "äëïöüÄËÏÖÜ"), '\u0327' to ("cC" to "çÇ"))
    /** El mismo texto con cada letra acentuada en un solo signo y sin ligaduras: dos programas guardan «á» y «fi» de formas distintas que se ven igual. */
    fun tidy(s: String): String { if (s.none { it in loose || it in 'ﬀ'..'ﬄ' }) return s
        return buildString(s.length) { for (c in s) { val pair = loose[c]; val at = if (pair == null || isEmpty()) -1 else pair.first.indexOf(last())
            if (at >= 0) { deleteAt(length - 1); append(pair!!.second[at]) } else when (c) { 'ﬁ' -> append("fi"); 'ﬂ' -> append("fl"); 'ﬀ' -> append("ff"); 'ﬃ' -> append("ffi"); 'ﬄ' -> append("ffl"); else -> append(c) } } } }

    /** Sin tildes ni mayúsculas ni signos: para buscar la misma palabra, no para darla por igual. */
    fun plain(s: String): String = buildString(s.length) {
        for (c in s) when (val l = c.lowercaseChar()) {
            'á', 'à', 'ä', 'â' -> append('a'); 'é', 'è', 'ë', 'ê' -> append('e'); 'í', 'ì', 'ï', 'î' -> append('i'); 'ó', 'ò', 'ö', 'ô' -> append('o'); 'ú', 'ù', 'ü', 'û' -> append('u'); 'ñ' -> append('n'); 'ç' -> append('c')
            'ﬁ' -> append("fi"); 'ﬂ' -> append("fl"); 'ﬀ' -> append("ff"); 'ﬃ' -> append("ffi"); 'ﬄ' -> append("ffl")
            '\u0300', '\u0301', '\u0303', '\u0308' -> Unit
            // «m²» no es «m³» ni «m»; «2½» no es «2».
            in RAISED -> append(RAISED.indexOf(l)); '½', '¼', '¾' -> append(l)
            else -> if (l.isLetterOrDigit() || l == '€' || l == '$' || l == '£' || l == '%') append(l)
        }
    }
    /** Una palabra que cambia lo que se acuerda aunque no lleve cifras. */
    fun matters(word: String): Boolean = plain(word) in strong

    private const val RAISED = "⁰¹²³⁴⁵⁶⁷⁸⁹"
    private const val EDGE = "()[]{}«»\"'“”‘’.,;:¿?¡!*•·"
    internal fun core(s: String) = s.trim { it in EDGE }

    /** Un número escrito en español (1.234,5) o en inglés (1,234.5), sin ceros de más. Null si no es un número, o si puede leerse de dos maneras. */
    fun number(s: String): String? {
        var t = s.replace("\u00A0", "").replace("\u202F", "").replace("\u2009", ""); val neg = t.startsWith("-") || t.startsWith("−") || t.startsWith("–"); t = t.trimStart('-', '−', '–', '+')
        if (t.isEmpty() || !t.first().isDigit() || !t.last().isDigit() || t.any { it !in '0'..'9' && it != '.' && it != ',' }) return null
        val dots = t.count { it == '.' }; val commas = t.count { it == ',' }
        // Los miles van de tres en tres, y el primer grupo no empieza por cero.
        fun thousands(x: String, sep: Char): String? { val g = x.split(sep); return if (g[0].length in 1..3 && g[0][0] != '0' && g.drop(1).all { it.length == 3 }) g.joinToString("") else null }
        val (whole, part) = when {
            dots == 0 && commas == 0 -> t to ""
            dots > 0 && commas > 0 -> { val dec = if (t.lastIndexOf('.') > t.lastIndexOf(',')) '.' else ','; if (t.count { it == dec } > 1) return null; (thousands(t.substringBefore(dec), if (dec == '.') ',' else '.') ?: return null) to t.substringAfter(dec) }
            dots > 0 -> thousands(t, '.')?.let { it to "" } ?: if (dots == 1) t.substringBefore('.') to t.substringAfter('.') else return null
            commas > 1 -> (thousands(t, ',') ?: return null) to ""
            else -> t.substringBefore(',') to t.substringAfter(',')
        }
        val w = whole.trimStart('0').ifEmpty { "0" }; val p = part.trimEnd('0'); return (if (neg && (w != "0" || p.isNotEmpty())) "-" else "") + w + if (p.isEmpty()) "" else ".$p"
    }

    private fun day(d: Int, m: Int, y: Int?) = m in 1..12 && d in 1..(when (m) { 2 -> if (y == null || (y % 4 == 0 && (y % 100 != 0 || y % 400 == 0))) 29 else 28; 4, 6, 9, 11 -> 30; else -> 31 })
    private fun two(n: Int) = n.toString().padStart(2, '0')
    private fun date(d: Int, m: Int, y: Int?, runs: Int, literal: String) = if (day(d, m, y)) DocValue(ValueKind.DATE, runs, "f:${y ?: "????"}-${two(m)}-${two(d)}") else DocValue(ValueKind.DATE, runs, "f?:${plain(literal)}", doubt = "Esa fecha no existe en el calendario.")

    /** El valor que empieza en la palabra [i], o null si no es ninguno. [starts]: si esa palabra empieza una línea. */
    fun at(words: List<String>, i: Int, starts: (Int) -> Boolean = { false }): DocValue? {
        val v = find(words, i, starts) ?: return null; if (v.kind != ValueKind.MONEY && v.kind != ValueKind.NUMBER && v.kind != ValueKind.PERCENT) return v
        // «(850 €)» puede ser una aclaración o, en contabilidad, un importe negativo: no se da por igual que «850 €» ni se resta.
        val run = words.subList(i, i + v.runs); val from = run.indexOfFirst { it.startsWith("(") }; val closed = from >= 0 && run.drop(from).any { ')' in it }
        // «850,00 €-»: el signo menos, detrás de la moneda. Tampoco se da por igual.
        val end = run.last().trimEnd('.', ',', ';', ':'); val after = end.length > 1 && end.last() in "-−" && end[end.length - 2].let { !it.isDigit() && it !in ".,-−" }
        // «850 € -900 €» y «5 % -10 %» pueden ser un intervalo: ese guion no se resta.
        val range = run[0][0] in "-−–" && words.getOrNull(i - 1).orEmpty().let { b -> val w = core(b); w.isNotEmpty() && (number(w) != null || unitOf(w) != null || rate(w) != null) }
        return if (closed || after || range) v.copy(key = v.key + (if (closed) ":()" else "") + if (after) ":-" else "", amount = null) else v
    }
    private fun find(words: List<String>, i: Int, starts: (Int) -> Boolean): DocValue? {
        val raw = words[i]; val c = core(raw); if (c.isEmpty()) return null
        fun next(n: Int) = words.getOrNull(i + n)
        /** La palabra anterior no cierra la frase: lo siguiente puede ser su unidad. */
        fun open(n: Int) = words[i + n].last() !in ".;:,"
        val upper = c.uppercase()
        if (upper.length >= 4 && upper[0] in 'A'..'Z' && upper[1] in 'A'..'Z' && upper[2].isDigit() && upper[3].isDigit()) iban(words, i, upper)?.let { return it }
        if (c.none { it.isDigit() }) {
            // «€ 850»: la moneda, delante.
            if (raw == c && (c == "€" || c == "$" || c == "£") && !starts(i + 1) && next(1)?.let { number(core(it)) } != null && next(2)?.let { unitOf(core(it)) } == null) { val w = core(next(1)!!); val n = number(w)!!; val far = slash(words, i + 2); val u = if (far == null) c else "$c/${far.second}"; val runs = 2 + (far?.first ?: 0)
                return if (twoWays.matches(w) && !measured(u)) DocValue(ValueKind.MONEY, runs, "m?:${signed(w, false)}:$u") else DocValue(ValueKind.MONEY, runs, "m:$n:$u", n, u) }
            return null
        }
        taxId(upper, words.getOrNull(i - 1))?.let { return it }
        dateIn(c)?.let { return it }
        // «1 de marzo de 2027».
        val first = c.trimEnd('º', 'o', '°', '.'); if (first.length <= 2 && first.all { it.isDigit() } && next(1)?.lowercase() == "de") {
            val m = months.indexOf(plain(core(next(2).orEmpty()))) + 1
            if (m > 0) { val y = if (open(2) && next(3)?.lowercase().let { it == "de" || it == "del" }) core(next(4).orEmpty()).takeIf { it.length == 4 && it.all { d -> d.isDigit() } }?.toInt() else null; val n = if (y == null) 3 else 5; return date(first.toInt(), m, y, n, words.subList(i, i + n).joinToString(" ")) }
        }
        // El número, con su unidad pegada («850€/mes», «21%», «€850») o en la palabra siguiente.
        val lead = c.takeWhile { it == '€' || it == '$' || it == '£' }; val body = c.drop(lead.length); val digits = body.takeWhile { it.isDigit() || it in ".,-−–+\u00A0\u202F\u2009" }.trimEnd('.', ',', '-', '–', '−', '\u00A0', '\u202F'); val rest = body.drop(digits.length).trimStart('.', ',', '-', '–')
        val plus = number(digits); val tail = body.takeWhile { it.isDigit() || it in ".,-−–+" }
        // «850,00-»: el signo, detrás. «1.250.-» es otra cosa: sin céntimos.
        val minus = tail.length > 1 && tail.last() in "-−" && tail[tail.length - 2].isDigit(); val n = if (minus && plus != null && plus != "0" && !plus.startsWith("-")) "-$plus" else plus
        // «€-900», detrás de otro importe, es un intervalo y no un negativo: se queda como está escrito.
        if (lead.isNotEmpty() && digits.isNotEmpty() && digits[0] in "-−–") return DocValue(ValueKind.MONEY, 1, "m?:${c.lowercase()}")
        if (n != null) {
            // «1,200»: mil doscientos o uno con dos. En «1,459 €/l» son decimales; si no, también en «1,200 $/mes», se queda como está escrito.
            val both = twoWays.matches(digits); val said = signed(digits, minus)
            fun money(runs: Int, unit: String): DocValue { val far = if ('/' in unit) null else slash(words, i + runs); val u = if (far == null) unit else "$unit/${far.second}"; val all = runs + (far?.first ?: 0)
                return if (both && !measured(u)) DocValue(ValueKind.MONEY, all, "m?:$said:$u") else DocValue(ValueKind.MONEY, all, "m:$n:$u", n, u) }
            fun percent(runs: Int, each: String): DocValue { val far = if (each.isEmpty()) slash(words, i + runs) else null; val e = if (far == null) each else "/${far.second}"; return DocValue(ValueKind.PERCENT, runs + (far?.first ?: 0), "p:$n$e", n, "%$e") }
            if (lead.isNotEmpty() && rest.isEmpty()) return money(1, lead)
            if (lead.isNotEmpty() && rest[0] == '/' && plain(rest).isNotEmpty()) return money(1, "$lead/${plain(rest)}")
            if (both) {
                if (rest.isEmpty() && open(0) && unitOf(core(next(1).orEmpty())) != null) return money(2, unitOf(core(next(1)!!))!!)
                if (rest.isEmpty() && next(1)?.startsWith("%") != true && terms[plain(core(next(1).orEmpty()))] == null) return DocValue(ValueKind.NUMBER, 1, "n?:$said")
            }
            if (lead.isEmpty()) { rate(rest)?.let { return percent(1, it) }; unitOf(rest)?.let { return money(1, it) } }
            if (rest.isEmpty() && (open(0) || raw.endsWith(".-"))) next(1)?.let { w ->
                val k = plain(core(w)); rate(core(w))?.let { return percent(2, it) }
                if (k == "por" && plain(core(next(2).orEmpty())) == "ciento") return DocValue(ValueKind.PERCENT, 3, "p:$n", n, "%")
                unitOf(core(w))?.let { return money(2, it) }
                terms[k]?.let { t -> val s = if (open(1)) plain(core(next(2).orEmpty())).takeIf { it in sorts } else null; return DocValue(ValueKind.TERM, if (s == null) 2 else 3, "t${if (both) "?:$said" else ":$n"}:$t:${s?.take(3).orEmpty()}", n.takeIf { !both }, t + s.orEmpty()) }
            }
            if (rest.isEmpty()) return DocValue(ValueKind.NUMBER, 1, if (exact(digits)) "n:$n" else "n=:${if (minus) "-" else ""}$digits", n)
        }
        return DocValue(ValueKind.NUMBER, 1, "n?:${c.lowercase()}")
    }

    private val twoWays = Regex("^[-−–+]?[1-9]\\d{0,2},\\d{3}$")
    private fun signed(s: String, behind: Boolean) = (if (behind || s[0] in "-−–") "-" else "") + s.trimStart('-', '−', '–', '+')
    /** Lo que sigue a «%»: nada, o cada cuánto («%/mes»). Null si es otra cosa, como el «%-10» de «5 %-10 %». */
    private fun rate(s: String): String? = if (s == "%") "" else if (s.startsWith("%/")) plain(s.drop(2)).takeIf { it.isNotEmpty() }?.let { "/$it" } else null
    /** Sin unidad, un cero de más puede ser otra cosa: la cláusula 4.10 no es la 4.1, ni el pedido 00123 el 123. */
    private fun exact(s: String): Boolean { val t = s.trimStart('-', '−', '–', '+'); val cut = t.lastIndexOfAny(charArrayOf('.', ',')); return !(t.length > 1 && t[0] == '0' && t[1].isDigit()) && !(cut >= 0 && t.length - cut - 1 != 3 && t.endsWith("0")) }

    /** «€», «euros», «€/mes», «EUR/kWh». */
    private fun unitOf(s: String): String? { val a = plain(s.substringBefore('/')); val m = money[a] ?: return null; val u = s.substringAfter('/', ""); return if (u.isEmpty()) m.takeIf { '/' !in s } else "$m/${plain(u)}" }
    /** Lo de detrás de la moneda en «850 € / mes» y «850 € /mes»: cuántas palabras ocupa y qué es. */
    private fun slash(words: List<String>, at: Int): Pair<Int, String>? { val a = words.getOrNull(at) ?: return null
        return (if (a == "/") words.getOrNull(at + 1)?.let { 2 to plain(core(it)) } else if (a.startsWith("/")) 1 to plain(core(a.drop(1))) else null)?.takeIf { it.second.isNotEmpty() } }
    /** Lo que se paga por litro, kWh o metro lleva tres decimales; lo que se paga al mes o por persona, no. */
    private fun measured(unit: String) = unit.substringAfter('/', "") in measures
    private val measures = setOf("l", "litro", "litros", "kwh", "mwh", "wh", "kw", "w", "kva", "kvarh", "m", "m2", "m3", "metro", "km", "kg", "g", "ml", "cl", "min", "minuto", "gb", "mb")

    private fun dateIn(c: String): DocValue? {
        val sep = c.firstOrNull { !it.isDigit() } ?: return null; if (sep !in "/-.") return null
        val p = c.split(sep); if (p.size != 3 || p.any { it.isEmpty() || it.length > 4 || !it.all { d -> d.isDigit() } }) return null; val n = p.map { it.toInt() }
        if (p[0].length == 4 && p[1].length <= 2 && p[2].length <= 2) return date(n[2], n[1], n[0], 1, c)
        if (p[0].length > 2 || p[1].length > 2) return null
        if (p[2].length == 4) return date(n[0], n[1], n[2], 1, c)
        // «3-2-10» o «3.2.10» puede ser una cláusula; «01/03/27», no. El siglo no se pone.
        return if (sep == '/' && p[2].length == 2 && day(n[0], n[1], null)) DocValue(ValueKind.DATE, 1, "f:??${p[2]}-${two(n[1])}-${two(n[0])}") else null
    }

    /** Cuántas letras y cifras tiene la cuenta de cada país. */
    private val lengths = mapOf("ES" to 24, "PT" to 25, "FR" to 27, "DE" to 22, "IT" to 27, "GB" to 22, "IE" to 22, "NL" to 18, "BE" to 16, "LU" to 20, "AT" to 20, "CH" to 21, "AD" to 24, "PL" to 28, "RO" to 24, "BG" to 22, "GR" to 27, "FI" to 18, "SE" to 24, "DK" to 18, "NO" to 15, "CZ" to 24, "SK" to 24, "HU" to 28, "HR" to 21, "SI" to 19, "LT" to 20, "LV" to 21, "EE" to 20, "MT" to 31, "CY" to 28, "LI" to 21, "MC" to 27, "SM" to 27, "GI" to 23, "MA" to 28, "TR" to 26)

    private fun iban(words: List<String>, i: Int, first: String): DocValue? {
        fun ok(s: String) = s.all { it in 'A'..'Z' || it in '0'..'9' }
        if (!ok(first)) return null
        val most = lengths[first.take(2)] ?: return null; var all = first; var n = 1
        while (all.length < most && all.length % 4 == 0) { val w = words.getOrNull(i + n)?.let(::core)?.uppercase() ?: break; if (w.isEmpty() || w.length > 4 || !ok(w) || w.none { it.isDigit() } || all.length + w.length > most) break; all += w; n++ }
        // De otro largo no es una cuenta; salvo una española a la que le falte alguna cifra.
        if (all.length != most && !(first.startsWith("ES") && all.length >= 20) || (first.startsWith("ES") && all.drop(2).any { !it.isDigit() })) return null
        var r = 0; for (ch in all.drop(4) + all.take(4)) { val v = if (ch.isDigit()) ch - '0' else ch - 'A' + 10; r = if (v > 9) (r * 100 + v) % 97 else (r * 10 + v) % 97 }
        return DocValue(ValueKind.IBAN, n, "i:$all", doubt = if (r == 1 && all.length == most) null else "Ese número de cuenta no cuadra: puede tener una errata.")
    }

    private val taxShape = Regex("^(?:(?:\\d{8}|\\d{1,2}\\.\\d{3}\\.\\d{3})-?[A-Z]|[XYZ]-?\\d{7}-?[A-Z]|[ABCDEFGHJNPQRSUVW]-?\\d{7}-?[0-9A-J])$"); private val taxNames = setOf("nif", "cif", "dni", "nie")
    private fun taxId(u: String, before: String?): DocValue? {
        if (!taxShape.matches(u)) return null
        val s = u.replace("-", "").replace(".", ""); if (s.length != 9) return null; val mid = s.substring(1, 8); val end = s.last()
        val letters = "TRWAGMYFPDXBNJZSQVHLCKE"
        if (s.take(8).all { it.isDigit() } && end in 'A'..'Z') return DocValue(ValueKind.TAX_ID, 1, "d:$s", doubt = BAD_ID.takeIf { letters[(s.take(8).toInt()) % 23] != end })
        if (!mid.all { it.isDigit() }) return null
        if (s[0] in "XYZ" && end in 'A'..'Z') return DocValue(ValueKind.TAX_ID, 1, "d:$s", doubt = BAD_ID.takeIf { letters[("XYZ".indexOf(s[0]).toString() + mid).toInt() % 23] != end })
        if (s[0] in "ABCDEFGHJNPQRSUVW" && (end.isDigit() || end in 'A'..'J')) {
            val sum = mid.mapIndexed { k, ch -> val d = ch - '0'; if (k % 2 == 0) (d * 2).let { it / 10 + it % 10 } else d }.sum(); val k = (10 - sum % 10) % 10
            // «F20260012» también puede ser una factura: si no cuadra, solo es un NIF cuando lo pone delante.
            val good = end == '0' + k || end == "JABCDEFGHI"[k]; if (!good && plain(before.orEmpty()) !in taxNames) return null
            return DocValue(ValueKind.TAX_ID, 1, "d:$s", doubt = BAD_ID.takeIf { !good })
        }
        return null
    }
    private const val BAD_ID = "Ese NIF no cuadra: puede tener una errata."
}
