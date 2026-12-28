package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToLong

/** Regla de categoría: los movimientos de un comercio ([key], normalizado) van a [category]. */
@Serializable
data class MerchantRule(val key: String, val category: String)

/** Aviso de presupuesto ya dado: [key] = «categoría|AAAA-MM|nivel». [at]: cuándo avisar (milisegundos). */
@Serializable
data class BudgetAlert(val key: String, val category: String, val level: Int, val at: Long)

/** Grupo de gastos compartidos (piso, viaje, cena…). */
@Serializable
data class SplitGroup(val id: String, val name: String, val people: List<String>, val expenses: List<SplitExpense> = emptyList(), val createdAt: Long = 0)

/** Gasto de un grupo: [payer] pagó [cents] y se reparte a partes iguales entre [among] (vacío = todos). */
@Serializable
data class SplitExpense(val id: String, val date: String, val title: String, val cents: Long, val payer: String, val among: List<String> = emptyList())

/** Texto para comparar: minúsculas, sin tildes y solo letras y números separados por un espacio. */
internal object Norm {
    private val from = "áàäâãéèëêíìïîóòöôõúùüûñçÁÀÄÂÃÉÈËÊÍÌÏÎÓÒÖÔÕÚÙÜÛÑÇ"
    private val to = "aaaaaeeeeiiiiooooouuuuncaaaaaeeeeiiiiooooouuuunc"
    fun text(s: String): String {
        val sb = StringBuilder(s.length)
        for (c in s) {
            val i = from.indexOf(c)
            val ch = if (i >= 0) to[i] else c.lowercaseChar()
            sb.append(if (ch.isLetterOrDigit()) ch else ' ')
        }
        return sb.toString().split(' ').filter { it.isNotEmpty() }.joinToString(" ")
    }
    fun words(s: String): List<String> = text(s).split(' ').filter { it.isNotEmpty() }
}

// ---------------------------------------------------------------- Estadísticas y presupuestos

/** Cálculos de Finanzas (todo en céntimos). */
object FinStats {
    fun inPeriod(ms: List<Movement>, year: Int, month: Int?): List<Movement> {
        val prefix = if (month == null) "$year-" else "$year-${month.toString().padStart(2, '0')}"
        return ms.filter { it.date.startsWith(prefix) }
    }

    /** Importe por categoría, de mayor a menor (los ingresos sin las devoluciones, que restan del gasto, como en Android). */
    fun byCategory(ms: List<Movement>, income: Boolean): List<Pair<String, Long>> =
        ms.filter { it.income == income && MoveKind.counts(it) && it.kind != MoveKind.REFUND }.groupBy { it.category }.map { (c, l) -> c to l.sumOf { it.cents } }.sortedByDescending { it.second }

    /** Cuántos movimientos hay en [byCategory] (los mismos que suman en el gráfico de gastos o de ingresos). */
    fun countIn(ms: List<Movement>, income: Boolean): Int = ms.count { it.income == income && MoveKind.counts(it) && it.kind != MoveKind.REFUND }

    /** Gasto (neto de devoluciones) e ingresos de un periodo. */
    fun sums(ms: List<Movement>): Pair<Long, Long> {
        val c = ms.filter { MoveKind.counts(it) }
        val out = c.filter { !it.income }.sumOf { it.cents } - c.filter { it.income && it.kind == MoveKind.REFUND }.sumOf { it.cents }
        return out.coerceAtLeast(0) to c.filter { it.income && it.kind != MoveKind.REFUND }.sumOf { it.cents }
    }

    /** Gastos e ingresos de cada mes del año (12 valores). */
    fun monthly(ms: List<Movement>, year: Int): List<Pair<Long, Long>> = (1..12).map { m -> sums(inPeriod(ms, year, m)) }

    /** Porcentaje entero (redondeado) de [part] sobre [whole]. */
    fun percent(part: Long, whole: Long): Int = if (whole <= 0) 0 else ((part * 100 + whole / 2) / whole).toInt()
}

/** [limitCents]: lo que hay para el mes. [carryCents]: la parte que viene de meses anteriores (negativa si se gastó de más); null si no acumula. */
data class BudgetState(val category: String, val limitCents: Long, val spentCents: Long, val thresholds: List<Int> = Budgets.levels, val carryCents: Long? = null) {
    /** Sin nada que gastar (los meses anteriores se lo llevaron), 100 % y lo que falta, medido con el límite de un mes. */
    val percent: Int get() = if (limitCents <= 0) 100 + FinStats.percent(spentCents - limitCents, limitCents - (carryCents ?: 0)) else FinStats.percent(spentCents, limitCents)
    /** Para la barra; más de 1 = pasado. */
    val fraction: Float get() = if (limitCents <= 0) 2f else spentCents.toFloat() / limitCents
    /** Mayor umbral alcanzado (50, 80 y 100, o los que ponga la persona), o 0. */
    val level: Int get() = thresholds.filter { percent >= it }.maxOrNull() ?: 0
    val leftCents: Long get() = limitCents - spentCents
}

object Budgets {
    val levels = listOf(50, 80, 100)
    /** Presupuesto de todo el gasto del mes (el «Todo el gasto» de Android). */
    const val ALL = "Todo el gasto"

    /**
     * Presupuestos (registros «budget») frente a lo gastado en el mes: gastos de la categoría menos sus devoluciones (nunca
     * negativo), sin transferencias, anulados ni duplicados, como `Budgets.status` de Android. Con [today], en los meses que aún no
     * han llegado no se acumula nada: todavía no ha sobrado.
     */
    fun states(records: List<Rec>, ms: List<Movement>, year: Int, month: Int, today: LocalDate? = null): List<BudgetState> {
        val l = FinStats.inPeriod(ms, year, month).filter { MoveKind.counts(it) }
        fun spent(cat: String): Long {
            val mine = if (cat == ALL) l else l.filter { it.category == cat }
            return (mine.filter { !it.income }.sumOf { it.cents } - mine.filter { it.income && it.kind == MoveKind.REFUND }.sumOf { it.cents }).coerceAtLeast(0)
        }
        return records.filter { it.kind == "budget" && (it.amountCents ?: 0) > 0 }
            .map { val c = if (today != null && year * 12 + month > today.year * 12 + today.month.ordinal + 1) null else carry(it, ms, year, month); BudgetState(it.title, it.amountCents!! + (c ?: 0), spent(it.title), BudgetThresholds.of(it), c) }
            .sortedByDescending { it.percent }
    }

    /** Fecha desde cuyo mes un presupuesto funciona como un sobre: lo que sobra o falta pasa al mes siguiente. Vacía: cada mes, de cero. */
    const val SINCE = "carryFrom"

    /**
     * Lo que llega de los meses anteriores a [month], desde el de [SINCE]; null si no acumula o aún no ha empezado. Usa el límite de ahora para
     * todos los meses: AllThis no guarda los límites que hubo antes.
     */
    fun carry(r: Rec, ms: List<Movement>, year: Int, month: Int): Long? {
        val limit = r.amountCents ?: return null
        val since = Days.parse(r.extra[SINCE] ?: return null) ?: return null
        val first = since.year * 12 + since.month.ordinal; val now = year * 12 + month - 1
        if (now < first) return null
        val net = LongArray(now - first)
        for (m in ms) {
            if (!MoveKind.counts(m) || r.title != ALL && m.category != r.title) continue
            val i = (m.date.take(4).toIntOrNull() ?: continue) * 12 + (m.date.drop(5).take(2).toIntOrNull() ?: continue) - 1 - first
            if (i !in net.indices) continue
            if (!m.income) net[i] += m.cents else if (m.kind == MoveKind.REFUND) net[i] -= m.cents
        }
        return net.sumOf { limit - it.coerceAtLeast(0) }
    }

    private fun name(c: String) = if (c == ALL) "todo el gasto" else c

    /** Avisos nuevos que hay que dar (cada umbral una sola vez por categoría y mes). */
    fun newAlerts(d: AppData, year: Int, month: Int, now: Long): List<BudgetAlert> {
        val ym = "$year-${month.toString().padStart(2, '0')}"
        val given = d.budgetAlerts.map { it.key }.toSet()
        return states(d.records, d.movements, year, month).mapNotNull { s ->
            val lvl = s.level
            // Un sobre que empieza el mes en negativo no avisa hasta que se gasta algo.
            if (lvl == 0 || s.spentCents == 0L) return@mapNotNull null
            val key = "${s.category}|$ym|$lvl"
            // Si ya se avisó de un nivel mayor este mes, no se avisa del menor.
            if (key in given || s.thresholds.filter { it > lvl }.any { "${s.category}|$ym|$it" in given }) null
            else BudgetAlert(key, s.category, lvl, now + 3_000)
        }
    }

    fun text(a: BudgetAlert): String = when {
        a.level >= 100 -> "Has superado el presupuesto de ${name(a.category)}"
        else -> "Llevas el ${a.level} % del presupuesto de ${name(a.category)}"
    }
}

// ---------------------------------------------------------------- Suscripciones

object Subs {
    /** Meses de cada periodo (0 = semanal). */
    fun months(status: String): Int = when (status) { "Año" -> 12; "Trimestre" -> 3; "Semana" -> 0; else -> 1 }

    /** Cobro número [n] contando desde [start] (sin arrastrar el día recortado de los meses cortos). */
    fun nth(start: LocalDate, status: String, n: Int): LocalDate {
        val m = months(status)
        return if (m == 0) start.plus(7 * n, DateTimeUnit.DAY) else start.plus(m * n, DateTimeUnit.MONTH)
    }

    /** Próximo cobro a partir de hoy (incluido), avanzando los periodos ya pasados. */
    fun next(r: Rec, today: LocalDate): LocalDate? {
        val start = Days.parse(r.date) ?: return null
        var n = 0
        var d = start
        while (d < today && n < 5000) { n++; d = nth(start, r.status, n) }
        return d
    }

    /** Precio vigente un día: el último cambio de precio en [Rec.entries] hasta ese día, o el precio actual. */
    fun priceAt(r: Rec, day: String): Long {
        val changes = r.entries.filter { it.note == PRICE && it.cents != null }.sortedBy { it.date }
        if (changes.isEmpty()) return r.amountCents ?: 0
        return (changes.lastOrNull { it.date <= day } ?: changes.first()).cents!!
    }

    /** Cambia el precio desde [since]: deja apuntado el anterior para el historial. */
    fun changePrice(r: Rec, newCents: Long, since: String): Rec {
        val base = if (r.entries.none { it.note == PRICE } && r.amountCents != null) listOf(RecEntry("", r.amountCents, note = PRICE)) else emptyList()
        return r.copy(amountCents = newCents, entries = r.entries + base + RecEntry(since, newCents, note = PRICE))
    }

    fun monthly(r: Rec): Long {
        val c = r.amountCents ?: 0
        return when (months(r.status)) { 0 -> (c * 52 + 6) / 12; 12 -> (c + 6) / 12; 3 -> (c + 1) / 3; else -> c }
    }

    /** Cobros ya apuntados en Finanzas. */
    fun charges(r: Rec): List<RecEntry> = r.entries.filter { it.note == CHARGE }.sortedByDescending { it.date }

    const val PRICE = "Precio"
    const val CHARGE = "Cobro"
}

// ---------------------------------------------------------------- Préstamos e hipotecas

data class LoanRow(val n: Int, val date: LocalDate, val payment: Long, val interest: Long, val principal: Long, val balance: Long, val extra: Long = 0)

data class LoanTable(val rows: List<LoanRow>, val payment: Long, val fees: Long = 0, val extraPaid: Long = rows.sumOf { it.extra }) {
    val totalInterest: Long get() = rows.sumOf { it.interest }
    /** Cuotas + amortizaciones anticipadas + comisiones (Android `totalPaid`). */
    val totalPaid: Long get() = rows.sumOf { it.payment } + extraPaid + fees
    fun next(today: LocalDate): LoanRow? = rows.firstOrNull { it.date >= today }
    /** Capital pendiente tras la última cuota vencida hasta hoy (incluida), como `outstanding` de Android. */
    fun pending(today: LocalDate, principal: Long): Long = rows.lastOrNull { it.date <= today }?.balance ?: principal
    fun paidRows(today: LocalDate): Int = rows.count { it.date <= today }
    val endDate: LocalDate? get() = rows.lastOrNull()?.date
}

/**
 * Cuadro de amortización francés (cuota constante). Interés mensual = saldo × TIN / 12 en céntimos con redondeo
 * bancario; la última cuota salda lo que quede. Es una estimación: el banco puede redondear distinto.
 */
object LoanCalc {
    /** TIN en partes por millón: «3,25» → 32 500. */
    fun ppm(percent: Double): Long = (percent * 10_000).roundToLong()

    /** Redondeo bancario (mitad al par) de a/b, con a ≥ 0 y b > 0. */
    internal fun divRound(a: Long, b: Long): Long {
        val q = a / b; val r = a % b
        return when { r * 2 > b -> q + 1; r * 2 < b -> q; else -> if (q % 2 == 0L) q else q + 1 }
    }

    fun interest(balance: Long, ratePpm: Long): Long = divRound(balance * ratePpm, 12_000_000)

    fun payment(principal: Long, ratePpm: Long, months: Int): Long {
        if (months <= 0 || principal <= 0) return principal.coerceAtLeast(0)
        if (ratePpm == 0L) return (principal + months - 1) / months
        val i = ratePpm / 12_000_000.0
        return (principal * i / (1 - (1 + i).pow(-months))).roundToLong()
    }

    /** [extras]: amortizaciones anticipadas (fecha, céntimos); reducen plazo manteniendo la cuota. */
    fun table(principal: Long, ratePpm: Long, months: Int, first: LocalDate, extras: List<Pair<LocalDate, Long>> = emptyList()): LoanTable =
        LoanMath.schedule(principal, ratePpm, months, first, extras.map { LoanMath.Event(it.first, LoanMath.Kind.EXTRA, it.second) })

    /** Cuadro del registro con sus apuntes: amortizaciones (reducir plazo o cuota), cambios de tipo, comisiones y capital del banco. */
    fun of(r: Rec): LoanTable? {
        val p = r.amountCents ?: return null
        val months = r.target?.toInt()?.takeIf { it > 0 } ?: return null
        val first = Days.parse(r.date) ?: return null
        return LoanMath.schedule(p, ppm(r.number ?: 0.0), months, first, LoanEvents.of(r))
    }
}

// ---------------------------------------------------------------- Dinero prestado

object Debts {
    fun paid(r: Rec): Long = r.entries.sumOf { it.cents ?: 0 }
    fun left(r: Rec): Long = ((r.amountCents ?: 0) - paid(r)).coerceAtLeast(0)
}

// ---------------------------------------------------------------- Gastos compartidos

data class Transfer(val from: String, val to: String, val cents: Long)

object Split {
    /** Reparte [cents] entre [n] personas sin perder céntimos (los sobrantes van a las primeras). */
    fun shares(cents: Long, n: Int): List<Long> {
        if (n <= 0) return emptyList()
        val base = cents / n; val rest = (cents % n).toInt()
        return List(n) { if (it < rest) base + 1 else base }
    }

    /** Saldo de cada persona: lo que pagó menos lo que le toca (positivo = le deben). */
    fun balances(g: SplitGroup): Map<String, Long> {
        val out = linkedMapOf<String, Long>()
        g.people.forEach { out[it] = 0 }
        for (e in g.expenses) {
            val among = e.among.ifEmpty { g.people }.filter { it.isNotBlank() }
            if (among.isEmpty()) continue
            out[e.payer] = (out[e.payer] ?: 0) + e.cents
            among.zip(shares(e.cents, among.size)).forEach { (p, s) -> out[p] = (out[p] ?: 0) - s }
        }
        return out
    }

    /**
     * Quién paga a quién con pocos pagos: primero las parejas que se saldan con un solo pago,
     * luego el que más debe paga al que más tiene que recibir. Como mucho personas − 1 pagos.
     */
    fun settle(balances: Map<String, Long>): List<Transfer> {
        val debt = balances.filter { it.value < 0 }.map { it.key to -it.value }.toMutableList()
        val cred = balances.filter { it.value > 0 }.map { it.key to it.value }.toMutableList()
        val out = mutableListOf<Transfer>()
        // Parejas exactas.
        for (d in debt.toList()) {
            val c = cred.firstOrNull { it.second == d.second } ?: continue
            out += Transfer(d.first, c.first, d.second)
            debt.remove(d); cred.remove(c)
        }
        while (debt.isNotEmpty() && cred.isNotEmpty()) {
            debt.sortByDescending { it.second }; cred.sortByDescending { it.second }
            val (dn, da) = debt[0]; val (cn, ca) = cred[0]
            val m = minOf(da, ca)
            out += Transfer(dn, cn, m)
            if (da == m) debt.removeAt(0) else debt[0] = dn to da - m
            if (ca == m) cred.removeAt(0) else cred[0] = cn to ca - m
        }
        return out
    }
}

// ---------------------------------------------------------------- Extractos del banco (CSV)

/** Fila del extracto. [balance]: el saldo que da el banco después de ese movimiento (columna «Saldo»), si el archivo lo trae. */
data class CsvTx(val date: String, val concept: String, val cents: Long, val line: Int, val balance: Long? = null) {
    val income: Boolean get() = cents > 0
}

/**
 * Saldo final de un extracto importado (céntimos, el que da el banco al acabar el día [date]). La Previsión lo PROPONE como saldo
 * de partida y solo lo usa si la persona lo confirma; [dismissed]: dijo «No, gracias» a esta propuesta. [at]: cuándo se importó (ms).
 */
@Serializable
data class CsvBalance(val date: String, val cents: Long, val at: Long = 0, val dismissed: Boolean = false)

/**
 * Lo leído de un extracto. [format]: «CSV», «Excel» o «Norma 43» (vacío si no se sabe); [notes]: avisos para la persona (la cuenta y
 * el periodo de una Norma 43, o que el archivo parece incompleto).
 */
data class CsvResult(val rows: List<CsvTx>, val skipped: Int, val error: String? = null, val format: String = "", val notes: List<String> = emptyList())

/** Fila de la vista previa: categoría propuesta y si ya existe. [why]: por qué podría estar ya apuntado (vacío = a mano). */
data class CsvPreview(val tx: CsvTx, val source: String, val category: String, val status: Status, val why: String = "") {
    enum class Status { NEW, MAYBE_DUPLICATE, ALREADY }
}

object BankCsv {
    private val dateWords = listOf("fecha operacion", "f operacion", "fecha", "date", "f valor", "fecha valor")
    private val conceptWords = listOf("concepto", "descripcion", "detalle", "movimiento", "comercio", "beneficiario", "description", "concept", "texto")
    private val amountWords = listOf("importe", "cantidad", "amount", "valor")
    private val debitWords = listOf("cargo", "debe", "gasto", "salida", "debito", "cargos", "debit", "withdrawal")
    private val creditWords = listOf("abono", "haber", "ingreso", "entrada", "credito", "abonos", "credit", "deposit")
    private val balanceWords = listOf("saldo", "balance", "disponible")

    /** Divide una línea respetando las comillas («"a;b"» es un solo campo, «""» es una comilla). */
    fun split(line: String, sep: Char): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var quoted = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '"' && quoted && line.getOrNull(i + 1) == '"' -> { cur.append('"'); i++ }
                c == '"' -> quoted = !quoted
                c == sep && !quoted -> { out += cur.toString().trim(); cur.clear() }
                else -> cur.append(c)
            }
            i++
        }
        out += cur.toString().trim()
        return out
    }

    /** «-1.234,56», «1,234.56», «12,5 €», «(3,00)», «−7» → céntimos con signo; null si no es un importe. */
    fun amount(raw: String): Long? {
        var t = raw.plainSpaces().replace(" ", "").replace("€", "").replace("EUR", "", ignoreCase = true).replace('−', '-')
        if (t.isEmpty()) return null
        var neg = false
        if (t.startsWith("(") && t.endsWith(")")) { neg = true; t = t.substring(1, t.length - 1) }
        if (t.startsWith("-")) { neg = !neg; t = t.substring(1) } else if (t.startsWith("+")) t = t.substring(1)
        if (t.endsWith("-")) { neg = !neg; t = t.dropLast(1) }
        if (t.isEmpty() || !t.all { it.isDigit() || it == '.' || it == ',' } || !t.first().isDigit() && t.first() != ',' && t.first() != '.') return null
        val lastComma = t.lastIndexOf(','); val lastDot = t.lastIndexOf('.')
        val decSep: Char? = when {
            lastComma >= 0 && lastDot >= 0 -> if (lastComma > lastDot) ',' else '.'
            lastComma >= 0 -> if (t.count { it == ',' } == 1 && t.length - lastComma - 1 in 1..2) ',' else null
            lastDot >= 0 -> if (t.count { it == '.' } == 1 && t.length - lastDot - 1 in 1..2) '.' else null
            else -> null
        }
        val (intPart, decPart) = if (decSep != null) t.substring(0, t.lastIndexOf(decSep)) to t.substring(t.lastIndexOf(decSep) + 1) else t to ""
        val digits = intPart.replace(".", "").replace(",", "")
        if (digits.length > 12 || !decPart.all { it.isDigit() } || decPart.length > 2) return null
        val cents = (digits.ifEmpty { "0" }.toLong()) * 100 + decPart.padEnd(2, '0').ifEmpty { "00" }.toLong()
        return if (neg) -cents else cents
    }

    /** «31/12/2026», «1-2-26», «31.12.2026», «2026-12-31», con o sin hora → AAAA-MM-DD. */
    fun date(raw: String): String? {
        val t = raw.trim().substringBefore(' ').substringBefore('T')
        val p = t.split('/', '-', '.').map { it.trim() }
        if (p.size != 3 || p.any { it.isEmpty() || !it.all(Char::isDigit) }) return null
        val (y, m, d) = if (p[0].length == 4) Triple(p[0].toInt(), p[1].toInt(), p[2].toInt())
        else Triple(p[2].toInt().let { if (p[2].length <= 2) 2000 + it else it }, p[1].toInt(), p[0].toInt())
        return runCatching { LocalDate(y, m, d).toString() }.getOrNull()
    }

    private fun detectSep(lines: List<String>): Char {
        val cands = listOf(';', '\t', ',', '|')
        return cands.maxByOrNull { c ->
            val counts = lines.take(30).map { l -> split(l, c).size }.filter { it >= 3 }
            // Más líneas con el mismo número de columnas (≥3) gana; a igualdad, el orden de la lista (punto y coma primero).
            if (counts.isEmpty()) -1 else counts.groupingBy { it }.eachCount().maxOf { it.value } * 10 - cands.indexOf(c)
        } ?: ';'
    }

    private fun find(header: List<String>, words: List<String>, exclude: Set<Int> = emptySet()): Int? {
        for (w in words) {
            val i = header.indexOfFirst { h -> h == w || h.startsWith("$w ") || h.endsWith(" $w") || h.contains(" $w ") }
            if (i >= 0 && i !in exclude) return i
        }
        return null
    }

    fun parse(text: String): CsvResult {
        val lines = text.removePrefix("﻿").lines().map { it.trimEnd('\r') }.filter { it.isNotBlank() }
        if (lines.isEmpty()) return CsvResult(emptyList(), 0, "El archivo está vacío.")
        val sep = detectSep(lines)
        return parseTable(lines.map { split(it, sep) })
    }

    /**
     * Tabla ya separada en celdas (de un CSV, de un Excel o de una tabla HTML) → movimientos. [excelDates]: las fechas pueden venir como
     * número de serie de Excel (45992 = 1 dic 2025) si la celda no tenía formato de fecha.
     */
    fun parseTable(rawTable: List<List<String>>, excelDates: Boolean = false): CsvResult {
        val table = rawTable.filter { r -> r.any { it.isNotBlank() } }
        if (table.isEmpty()) return CsvResult(emptyList(), 0, "El archivo está vacío.")
        val lines = table
        val dateOf: (String) -> String? = if (!excelDates) { s -> date(s) } else { s ->
            date(s) ?: s.trim().toDoubleOrNull()?.takeIf { it in 20_000.0..80_000.0 }?.let { BankFiles.serialDate(it) }
        }
        // Cabecera: la primera fila (de las 20 primeras) que nombra una fecha y un importe.
        val headerIdx = table.take(20).indexOfFirst { row ->
            val h = row.map(Norm::text)
            find(h, dateWords) != null && (find(h, amountWords) != null || find(h, debitWords) != null || find(h, creditWords) != null)
        }
        var dateCol: Int?; var conceptCol: Int?; var amountCol: Int?; var debitCol: Int? = null; var creditCol: Int? = null; var balanceCol: Int? = null
        val dataRows: List<IndexedValue<List<String>>>
        if (headerIdx >= 0) {
            val h = table[headerIdx].map(Norm::text)
            dateCol = find(h, dateWords)
            amountCol = find(h, amountWords, setOfNotNull(dateCol))
            if (amountCol == null) { debitCol = find(h, debitWords); creditCol = find(h, creditWords) }
            // Columna «Saldo» (solo con cabecera: sin ella no se distingue bien del importe).
            balanceCol = find(h, balanceWords, setOfNotNull(dateCol, amountCol, debitCol, creditCol))
            conceptCol = find(h, conceptWords, setOfNotNull(dateCol, amountCol, debitCol, creditCol, balanceCol))
            dataRows = table.withIndex().drop(headerIdx + 1)
        } else {
            // Sin cabecera: se deduce por el contenido.
            val sample = table.take(40)
            val width = sample.maxOf { it.size }
            fun share(col: Int, ok: (String) -> Boolean) = sample.count { r -> r.getOrNull(col)?.let(ok) == true }
            dateCol = (0 until width).maxByOrNull { share(it) { s -> dateOf(s) != null } }?.takeIf { c -> share(c) { dateOf(it) != null } * 2 >= sample.size }
            amountCol = (0 until width).firstOrNull { it != dateCol && share(it) { s -> amount(s) != null && date(s) == null } * 2 >= sample.size }
            conceptCol = (0 until width).filter { it != dateCol && it != amountCol }.maxByOrNull { c -> sample.sumOf { r -> r.getOrNull(c)?.count(Char::isLetter) ?: 0 } }
            dataRows = table.withIndex().toList()
        }
        if (dateCol == null || (amountCol == null && debitCol == null && creditCol == null))
            return CsvResult(emptyList(), lines.size, "No se encuentran las columnas de fecha e importe. Exporta el extracto en CSV, Excel o Norma 43 desde la web de tu banco.")
        val out = mutableListOf<CsvTx>()
        var skipped = 0
        for ((i, row) in dataRows) {
            val d = row.getOrNull(dateCol)?.let(dateOf)
            val cents = when {
                amountCol != null -> row.getOrNull(amountCol)?.let(::amount)
                else -> {
                    val deb = debitCol?.let { row.getOrNull(it) }?.let(::amount)?.let { -abs(it) }
                    val cre = creditCol?.let { row.getOrNull(it) }?.let(::amount)?.let { abs(it) }
                    listOfNotNull(deb, cre).firstOrNull { it != 0L } ?: deb ?: cre
                }
            }
            if (d == null || cents == null || cents == 0L) { skipped++; continue }
            val concept = conceptCol?.let { row.getOrNull(it) }.orEmpty().replace(Regex("\\s+"), " ").trim()
            val balance = balanceCol?.let { row.getOrNull(it) }?.let(::amount)
            out += CsvTx(d, concept, cents, i + 1, balance)
        }
        return CsvResult(out, skipped, if (out.isEmpty()) "No hay movimientos que se puedan leer en el archivo." else null)
    }

    /**
     * Saldo con el que acaba el extracto: el de la fila del último día (fecha y céntimos). Si ese día hay varias filas con saldos
     * distintos, el orden del archivo (unos bancos lo dan del más antiguo al más nuevo y otros al revés) se deduce de los propios
     * saldos (saldo anterior + importe = saldo siguiente) o, si no, de las fechas. Si no se puede saber cuál es el último, null:
     * mejor no proponer nada que proponer un saldo equivocado.
     */
    fun finalBalance(rows: List<CsvTx>): Pair<String, Long>? {
        val l = rows.filter { it.balance != null }
        if (l.isEmpty()) return null
        val lastDate = l.maxOf { it.date }
        val onLast = l.filter { it.date == lastDate }
        if (onLast.map { it.balance }.distinct().size == 1) return lastDate to onLast.first().balance!!
        val pairs = l.zipWithNext()
        val asc = pairs.count { (a, b) -> b.balance == a.balance!! + b.cents }
        val desc = pairs.count { (a, b) -> a.balance == b.balance!! + a.cents }
        val ascending = when {
            asc > desc -> true
            desc > asc -> false
            l.first().date < l.last().date -> true
            l.first().date > l.last().date -> false
            else -> return null
        }
        return lastDate to (if (ascending) onLast.last() else onLast.first()).balance!!
    }

    /** Huella estable de cada fila: misma fila en otra importación = misma huella (las repetidas el mismo día se numeran). */
    fun sources(rows: List<CsvTx>): List<String> {
        val seen = mutableMapOf<String, Int>()
        return rows.map { r ->
            val base = "${r.date}|${r.cents}|${Norm.text(r.concept).take(40)}"
            val n = (seen[base] ?: 0) + 1
            seen[base] = n
            "csv:$base|$n"
        }
    }

    fun preview(rows: List<CsvTx>, d: AppData): List<CsvPreview> {
        val have = d.movements.map { it.source }.filter { it.isNotEmpty() }.toSet()
        val manual = d.movements.filter { it.source.isEmpty() }.map { Triple(it.date, it.cents, it.income) }.toSet()
        // Captura automática (10-dic): lo que llegó de Wallet, Transacción, el banco o el gasto rápido de Atajos ya está apuntado;
        // el extracto lo trae uno o dos días después. Mismo importe y ±2 días = posible duplicado (se revisa, no se marca solo).
        val captured = d.movements.filter { m -> autoSources.any { m.source.startsWith(it) } }
        fun capturedNear(r: CsvTx): Boolean {
            val day = Days.parse(r.date) ?: return false
            return captured.any { m -> m.cents == abs(r.cents) && (m.income == r.income) && Days.parse(m.date)?.let { abs(daysBetween(it, day)) <= 2 } == true }
        }
        // Otro formato (0.18): el mismo movimiento importado antes en CSV y ahora en Excel o Norma 43 trae otro concepto (otra huella).
        // Mismo día, importe y sentido que uno importado de otro archivo = posible duplicado (se revisa, no se descarta solo).
        val srcs = sources(rows)
        val fileSources = srcs.toSet()
        val otherFile = d.movements.filter { it.source.startsWith("csv:") && it.source !in fileSources }.map { Triple(it.date, it.cents, it.income) }.toSet()
        return rows.zip(srcs).map { (r, src) ->
            val key = Triple(r.date, abs(r.cents), r.income)
            val (status, why) = when {
                src in have -> CsvPreview.Status.ALREADY to ""
                key in manual || capturedNear(r) -> CsvPreview.Status.MAYBE_DUPLICATE to "¿Ya apuntado a mano?"
                key in otherFile -> CsvPreview.Status.MAYBE_DUPLICATE to "¿Ya importado de otro archivo?"
                else -> CsvPreview.Status.NEW to ""
            }
            CsvPreview(r, src, Classify.category(r.concept, r.income, d.merchantRules), status, why)
        }
    }

    /** Orígenes de lo capturado al pagar (y los nombres que daba el plan: recordatorio, wallet, aviso, atajo). */
    internal val autoSources = listOf("auto:", "atajo:", "recordatorio:", "wallet:", "aviso:")

    fun toMovement(p: CsvPreview, category: String, id: String, now: Long): Movement =
        Movement(id, abs(p.tx.cents), p.tx.income, category, Merchant.display(p.tx.concept), p.tx.date, now, source = p.source, merchant = p.tx.concept)
}

object Merchant {
    private val noise = setOf("sl", "sa", "slu", "sau", "compra", "pago", "tarjeta", "tarj", "en", "de", "del", "la", "el", "y", "com", "www", "es",
        "eur", "visa", "mastercard", "transaccion", "contactless", "recibo", "adeudo", "transferencia", "bizum", "tpv", "pos", "op", "ref")

    /** «COMPRA TARJ. MERCADONA S.A. 2345 BILBAO» → «mercadona bilbao». */
    fun key(raw: String): String = Norm.words(raw).filter { it !in noise && !it.any(Char::isDigit) && it.length > 1 }.take(2).joinToString(" ")

    private val statsNoise = setOf("sl", "sa", "slu", "sau", "sll", "scoop", "s", "l", "u", "cb", "www", "com", "es", "tpv", "pos", "compra", "pago",
        "en", "de", "del", "la", "el", "y", "spain", "espana", "esp", "eur", "visa", "mastercard")

    /** Clave para agrupar por comercio en las estadísticas (`Merchants.key` de Android: hasta 4 palabras). */
    fun statsKey(raw: String): String = Norm.words(raw.replace("*", " ").replace(".", ""))
        .filter { it !in statsNoise && !it.all(Char::isDigit) && it.length > 1 }.take(4).joinToString(" ")

    /** Nombre legible: sin mayúsculas gritonas ni números de terminal. */
    fun display(raw: String): String {
        val cleaned = raw.replace(Regex("\\b\\d{4,}\\b"), "").replace(Regex("\\s{2,}"), " ").trim().trim('*', '-', '.', ',')
        if (cleaned.isEmpty()) return raw.trim()
        val letters = cleaned.count { it.isLetter() }.coerceAtLeast(1)
        return if (cleaned.count { it.isUpperCase() } * 10 > letters * 7) cleaned.lowercase().split(' ').joinToString(" ") { it.replaceFirstChar(Char::uppercaseChar) } else cleaned
    }
}

/** Categoría por reglas: primero las de la persona, luego un diccionario de comercios habituales. Nada de IA ni Internet. */
object Classify {
    private val dict: List<Pair<String, List<String>>> = listOf(
        "Comida" to listOf("mercadona", "carrefour", "eroski", "lidl", "aldi", "dia", "alcampo", "hipercor", "bm", "consum", "caprabo", "ahorramas", "condis", "froiz", "gadis",
            "spar", "supercor", "masymas", "supermercado", "coviran", "restaurante", "bar", "cafeteria", "cafe", "panaderia", "pasteleria", "pizzeria", "burger", "mcdonalds",
            "telepizza", "kfc", "glovo", "just eat", "uber eats", "deliveroo", "fruteria", "carniceria", "pescaderia", "starbucks", "granier", "taberna", "sushi"),
        "Transporte" to listOf("repsol", "cepsa", "moeve", "galp", "bp", "shell", "petronor", "ballenoil", "plenoil", "petroprix", "gasolinera", "carburantes", "renfe", "metro",
            "bilbobus", "bizkaibus", "euskotren", "emt", "alsa", "uber", "cabify", "taxi", "iryo", "ouigo", "vueling", "iberia", "ryanair", "parking", "aparcamiento", "peaje",
            "autopista", "itv", "taller", "zunder", "ionity", "recarga"),
        "Casa" to listOf("ikea", "leroy merlin", "bricomart", "bauhaus", "ferreteria", "conforama", "iberdrola", "endesa", "naturgy", "totalenergies", "holaluz", "repsol luz",
            "aguas", "agua", "comunidad", "alquiler", "movistar", "vodafone", "orange", "digi", "jazztel", "masmovil", "pepephone", "seguro hogar"),
        "Ocio" to listOf("cine", "cines", "yelmo", "kinepolis", "teatro", "entradas", "ticketmaster", "steam", "playstation", "nintendo", "xbox", "museo", "gimnasio", "gym",
            "basic fit", "fnac", "libreria"),
        "Salud" to listOf("farmacia", "parafarmacia", "clinica", "dentista", "dental", "optica", "fisioterapia", "hospital", "medico", "laboratorio", "veterinario", "sanitas", "adeslas", "dkv"),
        "Ropa" to listOf("zara", "bershka", "pull bear", "stradivarius", "mango", "primark", "hm", "decathlon", "kiabi", "massimo dutti", "oysho", "lefties", "springfield",
            "cortefiel", "shein", "zalando", "calzados", "zapateria"),
        "Suscripciones" to listOf("netflix", "spotify", "hbo", "max", "disney", "prime video", "amazon prime", "youtube premium", "icloud", "apple com bill", "google one",
            "dazn", "filmin", "movistar plus", "audible", "chatgpt", "openai"),
        "Préstamos" to listOf("hipoteca", "prestamo", "cuota prestamo", "amortizacion"),
    )
    private val compiled = dict.map { (c, kws) -> c to kws.map { Norm.words(it) } }

    fun category(concept: String, income: Boolean, rules: List<MerchantRule>): String {
        val key = Merchant.key(concept)
        val norm = " ${Norm.text(concept)} "
        rules.sortedByDescending { it.key.length }.firstOrNull { it.key.isNotBlank() && (it.key == key || norm.contains(" ${it.key} ")) }?.let { return it.category }
        if (income) {
            return when {
                listOf("nomina", "salario", "sueldo").any { norm.contains(" $it ") } -> "Nómina"
                listOf("bizum", "regalo").any { norm.contains(" $it ") } -> "Regalos"
                else -> "Otros"
            }
        }
        val words = Norm.words(concept)
        var best: Pair<String, Int>? = null
        for ((cat, kws) in compiled) for (kw in kws) {
            if (contains(words, kw)) { val score = kw.sumOf { it.length }; if (best == null || score > best.second) best = cat to score }
        }
        return best?.first ?: "Otros"
    }

    private fun contains(words: List<String>, seq: List<String>): Boolean {
        if (seq.isEmpty() || seq.size > words.size) return false
        for (i in 0..words.size - seq.size) if (seq.indices.all { words[i + it] == seq[it] }) return true
        return false
    }
}

/** Utilidades de fechas para Finanzas. */
internal fun daysBetween(a: LocalDate, b: LocalDate): Int = a.daysUntil(b)
