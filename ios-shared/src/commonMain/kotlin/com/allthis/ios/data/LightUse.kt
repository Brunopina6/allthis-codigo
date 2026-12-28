package com.allthis.ios.data

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil

/**
 * El archivo de consumo por horas que da la distribuidora (o Datadis), comparado con el PVPC de esas mismas horas. No se guarda nada: ni
 * el archivo ni el CUPS, que solo se mira para saber si hay más de un suministro. A REE solo se le piden fechas.
 *
 * Cada distribuidora llama a las columnas a su manera, así que se buscan por el nombre. Lo que se presta a confusión no se adivina: se dice.
 */
object LightUse {
    /** [start]: hora en que empieza (0–24; en el día de 25 horas puede contar hasta 24). [turn]: 1 si esa hora ya había salido ese día. */
    data class Slot(val date: String, val start: Int, val kwh: Double, val turn: Int = 0)

    /** [skipped]: filas que no se entienden. [repeated]: horas que salían otra vez y no se cuentan. [estimated]: horas que la distribuidora estimó. [unitGuessed]: el archivo no dice la unidad. */
    data class Read(val slots: List<Slot> = emptyList(), val skipped: Int = 0, val estimated: Int = 0, val unitGuessed: Boolean = false, val repeated: Int = 0, val error: String? = null) {
        val from: String? get() = slots.minOfOrNull { it.date }
        val to: String? get() = slots.maxOfOrNull { it.date }
        val kwh: Double get() = slots.sumOf { it.kwh }
    }

    const val MAX_BYTES = 20 * 1024 * 1024
    private const val MAX_ROWS = 50_000
    /** REE no da más de 744 horas por petición: 30 días caben siempre, también con el cambio de hora. */
    const val BLOCK_DAYS = 30
    /** Dos años, lo más que se pide de una vez (25 consultas). */
    const val MAX_DAYS = 750
    /** Desde este día existe la tarifa 2.0TD con sus tres periodos. */
    val FIRST = LocalDate(2021, 6, 1)

    private val notLetters = Regex("[^a-z0-9]+")
    private const val TILDES = "áéíóúüñ"
    private fun name(s: String) = s.lowercase().map { c -> TILDES.indexOf(c).let { if (it < 0) c else "aeiouun"[it] } }.joinToString("").replace(notLetters, " ").trim()

    fun read(b: ByteArray): Read {
        if (b.size > MAX_BYTES) return Read(error = "El archivo es demasiado grande. Descarga un periodo más corto.")
        if (b.size > 3 && b[0] == 'P'.code.toByte() && b[1] == 'K'.code.toByte()) return Read(error = "Es un Excel o un archivo comprimido. Descarga el consumo por horas en CSV.")
        return parse(BankFiles.decode(b))
    }

    fun parse(text: String): Read {
        val lines = text.removePrefix("\uFEFF").lineSequence().map { it.trimEnd('\r') }.filter { it.isNotBlank() }.take(MAX_ROWS + 21).toList()
        if (lines.isEmpty()) return Read(error = "El archivo está vacío.")
        for (i in 0 until minOf(20, lines.size)) {
            val sep = listOf(';', '\t', ',', '|').maxBy { c -> BankCsv.split(lines[i], c).size }
            val head = BankCsv.split(lines[i], sep).map(::name)
            val date = head.indexOfFirst { it == "date" || it == "fecha" || it.startsWith("fecha ") }
            val use = useColumn(head)
            if (date < 0 || use < 0) continue
            val hour = head.indexOfFirst { it == "time" || it == "hora" || it == "hour" || it.startsWith("hora ") }
            if (hour < 0) return Read(error = "El archivo no trae una columna con la hora. Descarga el consumo por horas, no por días.")
            if (lines.size > i + 1 + MAX_ROWS) return Read(error = "El archivo tiene demasiadas filas. Descarga un periodo más corto.")
            return rows(lines.drop(i + 1).map { BankCsv.split(it, sep) }, head, date, hour, use)
        }
        return Read(error = "No se reconocen las columnas. Hace falta un CSV con la fecha, la hora y el consumo en kWh.")
    }

    /** La energía que entra en casa; nunca la reactiva ni la que se vierte a la red. */
    private fun useColumn(head: List<String>): Int {
        fun ok(h: String) = listOf("reactiva", "saliente", "vertid", "genera", "exporta", "exceden").none { it in h } &&
            (h.startsWith("consum") || h == "ae" || h.startsWith("ae ") || h.startsWith("energia consumida") || h.startsWith("energia activa") || h.startsWith("activa entrante"))
        val all = head.indices.filter { ok(head[it]) }
        return all.firstOrNull { "wh" in head[it] } ?: all.firstOrNull() ?: -1
    }

    private fun rows(rows: List<List<String>>, head: List<String>, date: Int, hour: Int, use: Int): Read {
        val cups = head.indexOf("cups")
        if (cups >= 0 && rows.mapNotNull { it.getOrNull(cups)?.takeIf { c -> c.isNotBlank() } }.distinct().size > 1)
            return Read(error = "El archivo junta varios suministros. Descarga solo uno.")
        val how = head.indexOfFirst { "obtencion" in it || "obtain" in it || it == "real estimado" }
        val wh = "wh" in head[use]; val kilo = "kwh" in head[use]
        class Raw(val date: String, val hour: Int, val kwh: Double, val guess: Boolean)
        // En Wh los miles son normales: «1.234» junto a «250» son mil doscientos treinta y cuatro. Si todos llevan tres cifras detrás, son decimales.
        val cells = if (wh && !kilo) rows.mapNotNull { it.getOrNull(use)?.trim()?.takeIf { v -> v.isNotEmpty() } } else emptyList()
        val thousands = cells.any(thousand::matches) && cells.any { it != "0" && it.all(Char::isDigit) } && cells.none { decimal.matches(it) }
        fun amount(s: String) = number(if (thousands && thousand.matches(s.trim())) s.filter(Char::isDigit) else s)
        var skipped = 0
        val raw = rows.mapNotNull { r ->
            val d = r.getOrNull(date)?.let(BankCsv::date); val h = r.getOrNull(hour)?.trim().orEmpty(); val v = amount(r.getOrNull(use).orEmpty())
            val parts = h.split(':')
            if (parts.size > 1 && parts.drop(1).any { (it.toIntOrNull() ?: 0) != 0 }) return Read(error = "El archivo viene por cuartos de hora o por minutos. Descarga el consumo por horas.")
            val n = parts[0].toIntOrNull()
            if (d == null || n == null || n !in 0..25 || v == null) { skipped++; null }
            else Raw(d, n, if (wh && !kilo) v / 1000 else v, how >= 0 && name(r.getOrNull(how).orEmpty()).startsWith("e"))
        }
        if (raw.isEmpty()) return Read(skipped = skipped, error = "No se ha podido leer ninguna hora del archivo.")
        // Lo normal es numerar por el final (de 1 a 24); otros, por el principio (de 0 a 23). Sin un 0 ni un 24 no se puede saber.
        // Desde 0, el día de 25 horas llega a la 24.
        val zero = raw.any { it.hour == 0 }; val last = raw.any { it.hour >= 24 && !(zero && it.hour == 24 && longDay(it.date)) }
        if (zero == last) return Read(skipped = skipped, error = "No se sabe si las horas del archivo empiezan en 0 o en 1. Descarga al menos un día completo.")
        // Una hora solo sale dos veces el día de 25 horas, si se escribe la del reloj (de 2 a 3) y no se cuenta seguido hasta 25.
        val running = raw.filter { (if (zero) it.hour else it.hour - 1) == 24 }.map { it.date }.toSet()
        val seen = HashMap<Pair<String, Int>, Int>(); var repeated = 0; var guessed = 0
        val slots = raw.mapNotNull { r ->
            val s = if (zero) r.hour else r.hour - 1
            val t = seen[r.date to s] ?: 0; seen[r.date to s] = t + 1
            if (t > 0 && !(t == 1 && s == 2 && longDay(r.date) && r.date !in running)) { repeated++; null }
            else { if (r.guess) guessed++; Slot(r.date, s, r.kwh, t) }
        }
        return Read(slots, skipped, guessed, !wh, repeated)
    }
    private val thousand = Regex("[1-9]\\d{0,2}[.,]\\d{3}")
    private val decimal = Regex("0[.,]\\d+|\\d+[.,](\\d{1,2}|\\d{4,})")
    /** El último domingo de octubre tiene 25 horas. */
    private fun longDay(date: String): Boolean = Days.parse(date)?.let { it.month.ordinal == 9 && it.day >= 25 && it.dayOfWeek == DayOfWeek.SUNDAY } == true

    /** «0,123», «0.123», «1.234,5». Con un solo signo es el decimal: en una hora no se gastan miles de kWh. Negativos, no. */
    fun number(s: String): Double? {
        val t = s.plainSpaces().replace(" ", "")
        if (t.isEmpty() || t.any { !it.isDigit() && it != ',' && it != '.' }) return null
        val cut = maxOf(t.lastIndexOf(','), t.lastIndexOf('.'))
        if (cut < 0) return t.toDoubleOrNull()
        if (t.count { it == t[cut] } > 1) return null
        return (t.substring(0, cut).filter(Char::isDigit).ifEmpty { "0" } + "." + t.substring(cut + 1)).toDoubleOrNull()
    }

    // ── Precios ──

    /** Periodos de la 2.0TD en península, Baleares y Canarias (Circular 3/2020 de la CNMC, artículo 7.3). */
    enum class Period(val label: String, val hours: String) { PEAK("Punta", "10–14 y 18–22"), FLAT("Llano", "8–10, 14–18 y 22–24"), VALLEY("Valle", "0–8, fines de semana y festivos") }

    /** Día y mes de los festivos que cuentan como valle: los nacionales de fecha fija que no se pueden cambiar, y el 6 de enero. El Viernes Santo, no. */
    private val holidays = setOf(1 to 1, 6 to 1, 1 to 5, 15 to 8, 12 to 10, 1 to 11, 6 to 12, 8 to 12, 25 to 12)

    fun period(date: LocalDate, hour: Int): Period = when {
        date.dayOfWeek == DayOfWeek.SATURDAY || date.dayOfWeek == DayOfWeek.SUNDAY || hour < 8 -> Period.VALLEY
        (date.day to date.month.ordinal + 1) in holidays -> Period.VALLEY
        hour in 10..13 || hour in 18..21 -> Period.PEAK
        else -> Period.FLAT
    }

    /** Los tramos de fechas que hay que pedir, sin pasar del límite de REE; solo los últimos [MAX_DAYS] días y desde [FIRST]. */
    fun blocks(r: Read): List<Pair<LocalDate, LocalDate>> {
        val days = r.slots.map { it.date }.distinct().mapNotNull(Days::parse).sorted()
        val end = days.lastOrNull() ?: return emptyList()
        val out = mutableListOf<Pair<LocalDate, LocalDate>>()
        // Un tramo empieza en un día que sale en el archivo: los huecos largos no se piden.
        for (d in days) {
            if (d < FIRST || d.daysUntil(end) >= MAX_DAYS) continue
            val l = out.lastOrNull()
            if (l != null && l.first.daysUntil(d) < BLOCK_DAYS) out[out.lastIndex] = l.first to d else out += d to d
        }
        return out
    }

    fun url(b: Pair<LocalDate, LocalDate>): String = Electricity.url(b.first, b.second)

    /** [hours]: horas comparadas. [unpriced]: horas sin precio. */
    data class Cost(val kwh: Map<Period, Double>, val pvpc: Double, val hours: Int, val unpriced: Int) {
        val total: Double get() = kwh.values.sum()
        /** Lo que habría costado la misma energía con otros precios (€/kWh). */
        fun at(price: Map<Period, Double>): Double = kwh.entries.sumOf { (p, k) -> k * (price[p] ?: 0.0) }
    }

    fun cost(r: Read, prices: Map<String, List<Electricity.Hour>>): Cost {
        val kwh = Period.entries.associateWith { 0.0 }.toMutableMap()
        var eur = 0.0; var hours = 0; var unpriced = 0
        for ((date, slots) in r.slots.groupBy { it.date }) {
            val day = Days.parse(date); val ree = prices[date].orEmpty()
            if (day == null || ree.isEmpty()) { unpriced += slots.size; continue }
            // En los días de 23 y 25 horas hay quien cuenta seguido (1–25) y quien repite o se salta la hora del reloj.
            val counted = ree.size == 24 || slots.maxOf { it.start } + 1 == ree.size
            for (s in slots) {
                val h = if (counted) ree.getOrNull(s.start) else ree.filter { it.hour == s.start }.getOrNull(s.turn)
                if (h == null) { unpriced++; continue }
                eur += s.kwh * h.eurKwh; hours++
                val p = period(day, h.hour); kwh[p] = kwh.getValue(p) + s.kwh
            }
        }
        return Cost(kwh, eur, hours, unpriced)
    }

    /** «1.234,5 kWh». */
    fun kwhText(v: Double): String {
        val t = kotlin.math.round(v * 10).toLong()
        return (t / 10).toString().reversed().chunked(3).joinToString(".").reversed() + "," + t % 10 + " kWh"
    }
    fun cents(eur: Double): Long = kotlin.math.round(eur * 100).toLong()
}
