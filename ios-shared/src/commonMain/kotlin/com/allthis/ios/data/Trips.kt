package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

/** Trayectos de un vehículo en un mes. [costCents]: con el precio por km (null si no hay precio); [fuelCents]: combustible aproximado según su consumo. */
data class VehicleTrips(val vehicle: String, val count: Int, val km: Double, val workKm: Double, val withoutKm: Int, val costCents: Long?, val fuelCents: Long?)

/** Resumen de los trayectos de un mes («AAAA-MM»). */
data class TripMonth(
    val month: String,
    val count: Int,
    val workCount: Int,
    val personalCount: Int,
    val workKm: Double,
    val personalKm: Double,
    /** Trayectos sin kilómetros (hay que completarlos para la declaración). */
    val withoutKm: Int,
    val workCostCents: Long?,
    val personalCostCents: Long?,
    val byVehicle: List<VehicleTrips>,
) {
    val km: Double get() = workKm + personalKm
    val costCents: Long? get() = if (workCostCents == null || personalCostCents == null) null else workCostCents + personalCostCents
}

/**
 * Trayectos del garaje (registros «drive»), como `Drives` de Android: resumen del mes por tipo y por vehículo, coste con el precio
 * por km que elige la persona (en milésimas de euro) y CSV para la declaración de kilómetros. Sin coma flotante en el dinero.
 */
object Trips {
    /** Precio por km máximo aceptado (10 €/km), para cazar errores al escribir. */
    internal const val MAX_PRICE_MILLI = 10_000L
    const val NO_VEHICLE = "Sin vehículo"

    fun isWork(r: Rec) = r.status.equals("Laboral", ignoreCase = true) || r.status.equals("WORK", ignoreCase = true)

    fun drives(records: List<Rec>): List<Rec> = records.filter { it.kind == "drive" }

    /** Trayectos del mes «AAAA-MM», del más antiguo al más reciente. */
    fun ofMonth(records: List<Rec>, month: String): List<Rec> =
        drives(records).filter { it.date?.startsWith("$month-") == true }.sortedWith(compareBy({ it.date }, { it.createdAt }))

    /** Nombre del vehículo del trayecto (por id si lo tiene; si no, el que se escribió). */
    fun vehicleOf(r: Rec, vehicles: List<Rec>): String =
        (r.extra["vehicle"]?.let { id -> vehicles.firstOrNull { it.id == id }?.title } ?: r.person).trim().ifBlank { NO_VEHICLE }

    private fun meters(km: Double): Long = kotlin.math.round(km * 1000).toLong()

    /** Coste en céntimos: metros × (milésimas de € por km) / 10 000, redondeado al céntimo. */
    fun costCents(km: Double, priceMilli: Long): Long = (meters(km) * priceMilli + 5_000) / 10_000

    /** Km del trayecto: los escritos o, si no hay, los del cuentakilómetros (km finales − iniciales), como Android. */
    fun kmOf(r: Rec): Double? = r.number ?: DriveKm.odometerKm(r)

    /** Minutos al volante (de «Salida» a «Llegada», o las horas de Movimiento); null si faltan. */
    fun minutesOf(r: Rec): Long? = MotionTrips.interval(r)?.let { (a, b) -> (b - a) / 60_000 }

    /** Minutos al volante de todos los trayectos del mes que tienen salida y llegada. */
    fun monthMinutes(records: List<Rec>, month: String): Long = ofMonth(records, month).sumOf { minutesOf(it) ?: 0 }

    fun month(records: List<Rec>, month: String, priceMilli: Long?): TripMonth {
        val list = ofMonth(records, month)
        val vehicles = records.filter { it.kind == "vehicle" }
        val work = list.filter(::isWork)
        val personal = list.filterNot(::isWork)
        val wk = work.sumOf { kmOf(it) ?: 0.0 }
        val pk = personal.sumOf { kmOf(it) ?: 0.0 }
        val byVehicle = list.groupBy { vehicleOf(it, vehicles) }.map { (name, l) ->
            val km = l.sumOf { kmOf(it) ?: 0.0 }
            // Combustible aproximado: los km por lo que cuesta cada km según los repostajes de ese vehículo.
            val perKmX100 = vehicles.firstOrNull { it.title.trim() == name }?.let { v -> GarageCalc.fuel(GarageCalc.refuels(records, v)).centsPerKmX100 }
            VehicleTrips(
                name, l.size, km, l.filter(::isWork).sumOf { kmOf(it) ?: 0.0 }, l.count { kmOf(it) == null },
                priceMilli?.let { costCents(km, it) }, perKmX100?.takeIf { km > 0 }?.let { kotlin.math.round(km * it / 100).toLong() },
            )
        }.sortedByDescending { it.km }
        return TripMonth(month, list.size, work.size, personal.size, wk, pk, list.count { kmOf(it) == null },
            priceMilli?.let { costCents(wk, it) }, priceMilli?.let { costCents(pk, it) }, byVehicle)
    }

    /** «AAAA-MM» movido [by] meses (−1 el anterior, +1 el siguiente). */
    fun shift(month: String, by: Int): String {
        val d = runCatching { LocalDate.parse("$month-01") }.getOrNull() ?: return month
        return d.plus(by, DateTimeUnit.MONTH).toString().take(7)
    }

    /** «Diciembre 2026». */
    fun monthTitle(month: String): String {
        val y = month.take(4).toIntOrNull() ?: return month
        val m = month.drop(5).toIntOrNull()?.takeIf { it in 1..12 } ?: return month
        return Format.month(y, m)
    }

    private val priceShape = Regex("^\\d{1,2}(\\.\\d{1,3})?$")

    /** «0,26», «0.19 €/km» → milésimas de euro por km (260, 190). Hasta 3 decimales; null si no vale. */
    fun parsePrice(text: String): Long? {
        val t = text.trim().removeSuffix("€/km").removeSuffix("/km").trim().removeSuffix("€").trim().replace(',', '.')
        if (!priceShape.matches(t)) return null
        val whole = t.substringBefore('.').toLong()
        val frac = t.substringAfter('.', "").padEnd(3, '0').toLong()
        return (whole * 1000 + frac).takeIf { it in 1..MAX_PRICE_MILLI }
    }

    /** «0,26 €/km», «0,195 €/km». */
    fun formatPrice(milli: Long): String {
        val frac = (milli % 1000).toString().padStart(3, '0').let { if (it.endsWith('0')) it.dropLast(1) else it }
        return "${milli / 1000},$frac €/km"
    }

    /** «12,3 km» (un decimal por debajo de 100 km; sin decimales y con puntos de miles a partir de ahí). */
    fun fmtKm(km: Double): String {
        val x10 = kotlin.math.round(km * 10).toLong()
        return if (x10 >= 1000) "${GarageCalc.fmtKm(kotlin.math.round(km))} km" else "${x10 / 10},${x10 % 10} km"
    }

    /** Km con coma decimal para el CSV («12,5»; hasta 3 decimales). */
    private fun kmCell(km: Double): String {
        val m = meters(km)
        val dec = (m % 1000).toString().padStart(3, '0').trimEnd('0')
        return "${m / 1000}" + if (dec.isEmpty()) "" else ",$dec"
    }

    /** Celda de CSV: sin «;» ni saltos de línea, y sin empezar por =, +, - o @ (las hojas de cálculo lo tomarían por una fórmula). */
    internal fun cell(s: String): String = Format.csvCell(s)

    /** CSV del mes para la declaración de kilómetros (con «;», como el resto de exportaciones). Una fila por trayecto, por fecha. */
    fun csv(records: List<Rec>, month: String, priceMilli: Long?): String = buildString {
        val vehicles = records.filter { it.kind == "vehicle" }
        val header = mutableListOf("fecha", "trayecto", "km", "tipo", "vehiculo", "nota")
        if (priceMilli != null) header += "coste_eur"
        appendLine(header.joinToString(";"))
        for (r in ofMonth(records, month)) {
            val row = mutableListOf(
                r.date.orEmpty(), cell(r.title), kmOf(r)?.let(::kmCell).orEmpty(), if (isWork(r)) "Laboral" else "Personal",
                cell(vehicleOf(r, vehicles).takeIf { it != NO_VEHICLE }.orEmpty()), cell(r.note),
            )
            if (priceMilli != null) row += kmOf(r)?.let { costCents(it, priceMilli) }?.let { "${it / 100},${(it % 100).toString().padStart(2, '0')}" }.orEmpty()
            appendLine(row.joinToString(";"))
        }
    }

    /** Metros → km escritos como en el formulario («12345», «12345,6»). */
    internal fun fmtMeters(m: Long): String = kmCell(m / 1000.0)

    /** Km con tres decimales y coma («24,000»), como el CSV de Android. */
    private fun km3(km: Double): String = meters(km).let { "${it / 1000},${(it % 1000).toString().padStart(3, '0')}" }

    /** Celda del CSV detallado, como `Csv.table` de Android: entre comillas si lleva «;», comillas o saltos; sin fórmulas. */
    internal fun quoted(s: String): String {
        val t = s.trim().let { if (it.firstOrNull() in setOf('=', '+', '-', '@')) "'$it" else it }
        return if (t.any { it == ';' || it == '"' || it == '\n' || it == '\r' }) "\"" + t.replace("\"", "\"\"") + "\"" else t
    }

    /** De dónde salen los km (columna «Cálculo» de Android). */
    fun source(r: Rec): String = when (r.extra["src"]) {
        "odo" -> "Cuentakilómetros"; "typed" -> "Km escritos"; "line" -> "Aprox. en línea recta"; "none" -> "Sin distancia"
        else -> when { r.number != null -> "Km escritos"; DriveKm.odometerKm(r) != null -> "Cuentakilómetros"; else -> "Sin distancia" }
    }

    /** Cómo se apuntó (columna «Detección»): Bluetooth en Android; en el iPhone, Atajos (evento del coche, 10-dic) o Movimiento; o a mano. */
    fun detection(r: Rec): String = when { r.extra[CarLog.KEY_MINE] == "1" -> "Atajos (coche)"; r.extra["auto"] == "1" -> "Bluetooth"; r.extra["source"] == MotionTrips.SOURCE -> "Movimiento"; else -> "Manual" }

    /**
     * CSV detallado del mes con las columnas del de Android (salida, llegada, duración, de dónde salen los km, km del
     * cuentakilómetros y cómo se detectó). Líneas con CRLF, como Android.
     */
    fun csvDetail(records: List<Rec>, month: String, priceMilli: Long?): String {
        val vehicles = records.filter { it.kind == "vehicle" }
        val header = mutableListOf("Fecha", "Salida", "Llegada", "Duración (min)", "Km", "Cálculo", "Tipo", "Vehículo", "Km iniciales", "Km finales", "Detección", "Nota")
        if (priceMilli != null) header += "Coste (€)"
        val rows = ofMonth(records, month).map { r ->
            val span = MotionTrips.interval(r)
            val next = span != null && Format.dayOf(span.second) != Format.dayOf(span.first)
            val km = kmOf(r)
            val row = mutableListOf(
                r.date.orEmpty(), span?.let { Time.hhmm(it.first) }.orEmpty(), span?.let { Time.hhmm(it.second) + if (next) " (+1)" else "" }.orEmpty(),
                minutesOf(r)?.toString().orEmpty(), km?.let(::km3).orEmpty(), source(r), if (isWork(r)) "Laboral" else "Personal",
                vehicleOf(r, vehicles).takeIf { it != NO_VEHICLE }.orEmpty(),
                r.extra[DriveKm.KEY_ODO_START]?.let(DriveKm::parseMeters)?.let { km3(it / 1000.0) }.orEmpty(),
                r.extra[DriveKm.KEY_ODO_END]?.let(DriveKm::parseMeters)?.let { km3(it / 1000.0) }.orEmpty(),
                detection(r), r.note.replace('\n', ' '),
            )
            if (priceMilli != null) row += km?.let { costCents(it, priceMilli) }?.let { "${it / 100},${(it % 100).toString().padStart(2, '0')}" }.orEmpty()
            row
        }
        return (listOf(header) + rows).joinToString("\r\n", postfix = "\r\n") { l -> l.joinToString(";") { quoted(it) } }
    }
}

/** Precio por km de los trayectos (milésimas de euro), o null para no calcular costes. */
fun Store.setDrivePrice(milli: Long?) = update { it.copy(drivePriceMilli = milli) }

/**
 * Guarda dónde está aparcado el coche ahora (botón o enlace `allthis://aparcar` de un atajo). Los aparcamientos anteriores sin
 * recoger pasan a «Recogido» (no se borran), como en Android. Devuelve el id nuevo y los que se marcaron, para poder deshacerlo.
 */
fun Store.parkAt(lat: Double, lon: Double, note: String = "", source: String = "", at: Long = Store.now()): Pair<String, List<String>> {
    val today = Format.today().toString()
    val previous = data.value.records.filter { it.kind == "parking" && !it.done }.map { it.id }
    update { d -> d.copy(records = d.records.map { if (it.id in previous) it.copy(done = true, doneAt = today) else it }) }
    val id = saveRec(
        Rec("", "parking", "Aparcado a las ${Time.hhmm(at)}", note = note, date = Format.dayOf(at), lat = lat, lon = lon,
            extra = if (source.isBlank()) emptyMap() else mapOf("source" to source)),
    )
    return id to previous
}

/** Deshace [parkAt]: borra el aparcamiento nuevo y vuelve a dejar sin recoger los que se marcaron. */
fun Store.undoPark(id: String, previous: List<String>) = update { d ->
    d.copy(records = d.records.filterNot { it.id == id }.map { if (it.id in previous) it.copy(done = false, doneAt = null) else it })
}
