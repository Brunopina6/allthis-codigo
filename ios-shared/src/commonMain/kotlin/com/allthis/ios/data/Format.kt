package com.allthis.ios.data

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

object Format {
    /** Celda de CSV: sin «;» ni saltos de línea, y sin empezar por =, +, - o @ (las hojas de cálculo lo tomarían por una fórmula). */
    fun csvCell(s: String): String {
        val t = s.replace(';', ',').replace('\r', ' ').replace('\n', ' ').trim()
        val plain = if (t.firstOrNull() in setOf('=', '+', '-', '@')) "'$t" else t
        // Con comillas dentro va entera entre comillas: si no, la hoja de cálculo se las quita y lo de dentro vuelve a ser una fórmula.
        return if ('"' in plain) "\"" + plain.replace("\"", "\"\"") + "\"" else plain
    }

    private val months = listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")
    private val monthsLong = listOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre")

    @OptIn(ExperimentalTime::class)
    /** El reloj del iPhone; las pruebas lo mueven para ver qué pasa al cambiar de día. */
    internal var clock: Clock = Clock.System
    @OptIn(ExperimentalTime::class)
    private fun realToday(): LocalDate = clock.todayIn(TimeZone.currentSystemDefault())
    /** El último día que han visto las pantallas. Lo pone la app al dibujarse ([watchDay]): creado en otro hilo mientras se dibuja, leerlo fallaría. */
    private var seen: MutableState<LocalDate>? = null
    /** Solo desde la composición de la app. */
    fun watchDay() { seen = mutableStateOf(realToday()) }
    /** Hoy. Una pantalla que lo use se vuelve a dibujar cuando [newDay] ve que ha cambiado. */
    fun today(): LocalDate { seen?.value; return realToday() }
    /** La app vuelve a verse o han dado las doce: si es otro día, las pantallas abiertas se enteran. */
    fun newDay() { val s = seen ?: return; realToday().let { if (it != s.value) s.value = it } }

    fun date(iso: String): String = runCatching { LocalDate.parse(iso) }.getOrNull()?.let { "${it.day} ${months[it.month.ordinal]} ${it.year}" } ?: iso

    fun month(year: Int, month: Int): String = "${monthsLong[month - 1].replaceFirstChar { it.uppercase() }} $year"

    /** 1234567 → «12.345,67 €». */
    fun money(cents: Long): String {
        val neg = cents < 0
        val abs = if (neg) -cents else cents
        val euros = (abs / 100).toString().reversed().chunked(3).joinToString(".").reversed()
        return (if (neg) "−" else "") + euros + "," + (abs % 100).toString().padStart(2, '0') + " €"
    }

    /** «12,5», «12.30», «1.234,56» → céntimos; null si no es un importe positivo válido. */
    fun parseMoney(text: String): Long? {
        val t = text.trim().replace(" ", "").replace("€", "")
        if (t.isEmpty()) return null
        val lastSep = maxOf(t.lastIndexOf(','), t.lastIndexOf('.'))
        val (intPart, decPart) = if (lastSep >= 0 && t.length - lastSep - 1 in 1..2) t.substring(0, lastSep) to t.substring(lastSep + 1) else t to ""
        val digits = intPart.replace(".", "").replace(",", "")
        if (digits.isEmpty() && decPart.isEmpty()) return null
        if (!digits.all { it.isDigit() } || !decPart.all { it.isDigit() } || digits.length > 10) return null
        val cents = (digits.ifEmpty { "0" }.toLong()) * 100 + decPart.padEnd(2, '0').toLong()
        return cents.takeIf { it > 0 }
    }

    private val weekdays = listOf("lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo")

    /** «Lunes, 7 de diciembre». */
    fun longDate(d: LocalDate): String = "${weekdays[d.dayOfWeek.ordinal]}, ${d.day} de ${monthsLong[d.month.ordinal]}".replaceFirstChar { it.uppercase() }

    /** Fecha y hora actuales en la zona del teléfono. */
    @OptIn(ExperimentalTime::class)
    fun nowLocal(): kotlinx.datetime.LocalDateTime = clock.now().toLocalDateTime(TimeZone.currentSystemDefault())

    @OptIn(ExperimentalTime::class)
    fun hourNow(): Int = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).hour

    /** Día (AAAA-MM-DD) de un instante en milisegundos, en la zona del teléfono. */
    @OptIn(ExperimentalTime::class)
    fun dayOf(millis: Long): String = Instant.fromEpochMilliseconds(millis).toLocalDateTime(TimeZone.currentSystemDefault()).date.toString()

    /** Importe redondeado a euros para el resumen: «1.754 €», «−80 €». */
    fun moneyShort(cents: Long): String {
        val euros = ((if (cents < 0) -cents else cents) + 50) / 100
        val txt = euros.toString().reversed().chunked(3).joinToString(".").reversed()
        // Lo que se redondea a 0 € no lleva signo (antes, -0,30 € salía como «−0 €»).
        return (if (cents < 0 && euros > 0) "−" else "") + txt + " €"
    }

    /** «AAAA-MM-DD» válido o null. */
    fun parseDate(text: String): String? = runCatching { LocalDate.parse(text.trim()).toString() }.getOrNull()
}
