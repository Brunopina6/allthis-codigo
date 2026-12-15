package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.minus
import kotlinx.datetime.monthsUntil
import kotlinx.datetime.plus
import kotlinx.datetime.yearsUntil
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/*
 * Revisión del Garaje y la movilidad frente a Android (8-dic-2026, docs/IOS_GARAGE_REVIEW.md).
 * Lógica pura, probada en escritorio: tipo de vehículo e ITV (`ItvRules` de core-mobility), calculadoras de trayecto,
 * depósito, desvío y recarga (`TripMath`), parquímetro (`ParkingMeter` de core-organize), consumo por energía, gasto
 * medio mensual, otros gastos del vehículo y km de los trayectos por cuentakilómetros (`Drives.parseKm`/`checkOdometer`).
 * Los datos nuevos van en `Rec.extra` o `Rec.entries`: nada cambia de nombre ni se borra.
 */

/** Tipo de vehículo, como `VehicleKind` de Android (cambia la periodicidad de la ITV). Se guarda en `extra["kind"]` con la clave de Android. */
enum class VehicleKind(val label: String) {
    CAR("Turismo"), MOTORBIKE("Moto"), VAN("Furgoneta (< 3,5 t)"), OTHER("Otro");

    companion object {
        /** Sin dato (vehículos de antes de esta revisión): turismo, como el valor por defecto de Android. */
        fun of(s: String?): VehicleKind = entries.firstOrNull { it.name == s } ?: CAR
    }
}

/**
 * Periodicidad de la ITV en España para vehículos particulares (RD 920/2017, anexo I), igual que `ItvRules` de Android.
 * Es una ESTIMACIÓN: la fecha que manda es la de la tarjeta ITV o la pegatina.
 */
object ItvRules {
    fun next(kind: VehicleKind, registered: LocalDate, lastInspection: LocalDate?): LocalDate? {
        var due = when (kind) {
            VehicleKind.CAR, VehicleKind.MOTORBIKE -> registered.plus(4, DateTimeUnit.YEAR)
            VehicleKind.VAN -> registered.plus(2, DateTimeUnit.YEAR)
            VehicleKind.OTHER -> return null
        }
        if (lastInspection != null && lastInspection >= due.minus(1, DateTimeUnit.MONTH)) {
            due = lastInspection.plus(intervalMonths(kind, registered.yearsUntil(lastInspection)), DateTimeUnit.MONTH)
        }
        // Si ya pasó sin registrar inspección, se devuelve igualmente (vencida): no se adelanta sola.
        return due
    }

    /** Meses entre inspecciones según el tipo y la antigüedad en años. */
    fun intervalMonths(kind: VehicleKind, ageYears: Int): Int = when (kind) {
        VehicleKind.CAR -> if (ageYears < 10) 24 else 12
        VehicleKind.MOTORBIKE -> 24
        VehicleKind.VAN -> when { ageYears < 6 -> 24; ageYears < 10 -> 12; else -> 6 }
        VehicleKind.OTHER -> 12
    }
}

/** Calculadoras de combustible y recarga (las de `TripMath` de Android). Precios en milésimas de euro; resultados en céntimos. */
object CarMath {
    /** Coste de un trayecto: km × consumo (L o kWh / 100 km) × precio. */
    fun tripCostCents(distanceKm: Double, consumptionPer100: Double, priceMilli: Long): Long =
        (distanceKm * consumptionPer100 / 100.0 * priceMilli / 10.0).roundToLong()

    fun energyNeeded(distanceKm: Double, consumptionPer100: Double) = distanceKm * consumptionPer100 / 100.0

    /** Cuánto cuesta llenar desde el nivel actual (0..1). */
    fun fillCostCents(tankLiters: Double, currentLevel: Double, priceMilli: Long): Long =
        (tankLiters * (1 - currentLevel.coerceIn(0.0, 1.0)) * priceMilli / 10.0).roundToLong()

    /** ¿Compensa ir a una gasolinera más barata pero más lejos? Ahorro menos lo que se gasta en el desvío. Positivo = compensa. */
    fun detourSavingCents(liters: Double, nearPriceMilli: Long, farPriceMilli: Long, extraKmRoundTrip: Double, consumptionPer100: Double): Long {
        val saving = liters * (nearPriceMilli - farPriceMilli) / 10.0
        val detourCost = extraKmRoundTrip * consumptionPer100 / 100.0 * farPriceMilli / 10.0
        return (saving - detourCost).roundToLong()
    }

    data class Charge(val kwh: Double, val costCents: Long?, val minutes: Int?)

    /**
     * Recarga de [fromPct] a [toPct] de una batería de [batteryKwh] con un 10 % de pérdidas. Tiempo con la potencia menor entre
     * cargador y coche; por encima del 80 % la carga rápida (22 kW o más) va a la mitad.
     */
    fun charge(batteryKwh: Double, fromPct: Int, toPct: Int, pricePerKwhMilli: Long?, chargerKw: Double?, carMaxKw: Double?): Charge {
        val from = fromPct.coerceIn(0, 100); val to = toPct.coerceIn(0, 100)
        if (to <= from || batteryKwh <= 0) return Charge(0.0, pricePerKwhMilli?.let { 0L }, 0)
        val stored = batteryKwh * (to - from) / 100.0
        val drawn = stored * 1.10
        val power = listOfNotNull(chargerKw, carMaxKw).minOrNull()
        val minutes = power?.takeIf { it > 0 }?.let { p ->
            val upTo80 = max(0.0, min(to, 80) - from.toDouble()) * batteryKwh / 100.0 * 1.10
            val above80 = drawn - upTo80
            val slow = if (p >= 22) 2.0 else 1.0
            ceil((upTo80 / p + above80 / p * slow) * 60).toInt()
        }
        return Charge(drawn, pricePerKwhMilli?.let { (drawn * it / 10.0).roundToLong() }, minutes)
    }

    /** Coste por cada 100 km. */
    fun per100Cents(consumptionPer100: Double, priceMilli: Long): Long = (consumptionPer100 * priceMilli / 10.0).roundToLong()

    /** «1,559» o «1.559 €/L» → 1559 milésimas. Null si no es un precio razonable (0–10 €). */
    fun parsePriceMilli(text: String): Long? = Calc.parse(text.trim().removeSuffix("€/L").removeSuffix("€/kWh").removeSuffix("€").trim())
        ?.takeIf { it > 0 && it <= 10 }?.let { (it * 1000).roundToLong() }

    /** «24 min», «1 h 05 min». */
    fun minutesText(m: Long): String = if (m < 60) "$m min" else "${m / 60} h ${(m % 60).toString().padStart(2, '0')} min"
}

/** Ficha ampliada del vehículo y cuentas del garaje que no estaban en el iPhone. */
object GarageMore {
    internal const val KEY_KIND = "kind"
    internal const val KEY_PRODUCT = "product"
    internal const val KEY_CONS = "cons"
    internal const val KEY_ECONS = "econs"
    internal const val KEY_TANK = "tank"
    internal const val KEY_BATTERY = "battery"
    internal const val KEY_REGISTERED = "registered"
    /** En un repostaje: «1» si es una recarga eléctrica (kWh), para los híbridos enchufables. */
    internal const val KEY_CHARGE = "charge"
    /** Apunte de [Rec.entries] de un vehículo que es la ITV pasada (no es un gasto). */
    internal const val ITV_ENTRY = "ITV pasada"
    /**
     * En la ficha de un vehículo: «1» si está archivado (como `archived` de Android). No avisa, no se propone para trayectos ni
     * calculadoras y sale aparte en «Archivados»; sus repostajes, gastos y mantenimientos se conservan.
     */
    internal const val KEY_ARCHIVED = "archived"

    const val electric = "Eléctrico"
    const val plugIn = "Híbrido enchufable"

    fun kind(v: Rec) = VehicleKind.of(v.extra[KEY_KIND])
    fun archived(v: Rec) = v.extra[KEY_ARCHIVED] == "1"
    /** Vehículos en uso (sin archivar). */
    fun active(records: List<Rec>): List<Rec> = records.filter { it.kind == "vehicle" && !archived(it) }
    fun isElectric(v: Rec) = v.extra["fuel"] == electric
    fun isPlugIn(v: Rec) = v.extra["fuel"] == plugIn
    fun registered(v: Rec): LocalDate? = Days.parse(v.extra[KEY_REGISTERED])
    fun number(v: Rec, key: String): Double? = v.extra[key]?.toDoubleOrNull()?.takeIf { it > 0 }

    /** Texto para guardar un número en `extra` (con punto, sin ceros de más); vacío si no vale. */
    fun numText(d: Double?): String = d?.takeIf { it > 0 }?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() }.orEmpty()

    /** Carburantes de gasolinera que tienen sentido para el combustible del vehículo (los de Android). */
    fun productsFor(fuel: String): List<FuelProduct> = when (fuel) {
        "Diésel" -> listOf(FuelProduct.DIESEL, FuelProduct.DIESEL_PREMIUM, FuelProduct.RENEWABLE_DIESEL)
        "GLP" -> listOf(FuelProduct.LPG)
        electric, "Otro" -> emptyList()
        else -> listOf(FuelProduct.G95E5, FuelProduct.G95E10, FuelProduct.G95PREMIUM, FuelProduct.G98E5, FuelProduct.G98E10)
    }

    /** Carburante del vehículo: el elegido o el habitual de su combustible (null en eléctricos). */
    fun product(v: Rec): FuelProduct? =
        FuelProduct.entries.firstOrNull { it.name == v.extra[KEY_PRODUCT] } ?: productsFor(v.extra["fuel"].orEmpty()).firstOrNull()

    /** Estimación de la próxima ITV por antigüedad (sin ITV registrada), o la siguiente a una ITV pasada el día [passed]. */
    fun itvEstimate(v: Rec, passed: LocalDate? = null): LocalDate? = registered(v)?.let { ItvRules.next(kind(v), it, passed) }

    /** Repostajes de combustible (L) del vehículo: en un eléctrico, ninguno; en un enchufable, los que no son recarga. */
    fun fuelRefuels(records: List<Rec>, v: Rec): List<Rec> = GarageCalc.refuels(records, v).let { l ->
        when { isElectric(v) -> emptyList(); isPlugIn(v) -> l.filter { it.extra[KEY_CHARGE] != "1" }; else -> l }
    }

    /** Recargas (kWh): en un eléctrico, todas; en un enchufable, las marcadas como recarga; en los demás, ninguna. */
    fun chargeRefuels(records: List<Rec>, v: Rec): List<Rec> = GarageCalc.refuels(records, v).let { l ->
        when { isElectric(v) -> l; isPlugIn(v) -> l.filter { it.extra[KEY_CHARGE] == "1" }; else -> emptyList() }
    }

    /** Gasto medio mensual de los últimos 12 meses (como `FuelEconomy.monthlyAverageCents` de Android). */
    fun monthlyAverageCents(refuels: List<Rec>, today: LocalDate): Long {
        val from = today.minus(12, DateTimeUnit.MONTH)
        val list = refuels.mapNotNull { r -> Days.parse(r.date)?.takeIf { it > from }?.let { it to (r.amountCents ?: 0) } }
        if (list.isEmpty()) return 0
        val months = (list.minOf { it.first }.monthsUntil(today) + 1).coerceIn(1, 12)
        return (list.sumOf { it.second }.toDouble() / months).roundToLong()
    }

    /** Otros gastos del vehículo (peajes, lavados, reparaciones, ITV…) de un año: apuntes con importe de [Rec.entries]. */
    fun otherCosts(v: Rec, year: Int): List<RecEntry> = v.entries.filter { it.date.startsWith("$year-") && (it.cents ?: 0) > 0 }

    /** Costes de un año: los de [GarageCalc.yearCosts] más «Otros gastos». */
    fun yearCosts(v: Rec, refuels: List<Rec>, ms: List<Maintenance>, year: Int): List<Pair<String, Long>> =
        GarageCalc.yearCosts(v, refuels, ms, year) + listOfNotNull(otherCosts(v, year).sumOf { it.cents ?: 0 }.takeIf { it > 0 }?.let { "Otros gastos" to it })

    /** Nombre del mantenimiento: las claves de Android («oil», «brake_fluid»…) se enseñan en español. */
    fun maintLabel(type: String): String = androidMaintenance[type]?.first ?: type

    /** Mantenimientos de Android: clave → (nombre en el iPhone, meses, km), con los intervalos orientativos de Android. */
    internal val androidMaintenance: Map<String, Triple<String, Int?, Double?>> = mapOf(
        "oil" to Triple("Aceite", 12, 15_000.0), "air_filter" to Triple("Filtro de aire", 24, 30_000.0),
        "cabin_filter" to Triple("Filtro de habitáculo", 12, 15_000.0), "brakes" to Triple("Frenos", 12, 20_000.0),
        "brake_fluid" to Triple("Líquido de frenos", 24, null), "tyres" to Triple("Neumáticos", null, 40_000.0),
        "timing_belt" to Triple("Distribución", 72, 120_000.0), "coolant" to Triple("Anticongelante", 48, null),
        "battery_12v" to Triple("Batería", 48, null), "wipers" to Triple("Escobillas", 12, null), "custom" to Triple("Otro", null, null),
    )

    /** Tipos de mantenimiento que se ofrecen: en un eléctrico, sin los del motor de combustión (como Android). */
    fun maintenanceTypesFor(v: Rec): List<String> =
        if (isElectric(v)) GarageCalc.maintenanceTypes.filterNot { it in setOf("Aceite", "Filtros", "Filtro de aire", "Distribución") } else GarageCalc.maintenanceTypes
}

/** Parquímetro del aparcamiento, como `ParkingMeter` de Android (horas en ms de época). */
object ParkingMeter {
    internal const val MAX_MINUTES = 24 * 60
    internal const val KEY_END = "meterEnd"
    internal const val KEY_WARN = "meterWarn"
    internal const val DEFAULT_WARN = 10
    val durations = listOf(30, 60, 90, 120, 180)
    val warnings = listOf(5, 10, 15)

    /** Momento del aviso: [minutesBefore] antes del fin; si ya pasó pero aún queda tiempo, al acabar; si ya se acabó, null. */
    fun warnAt(endsAt: Long, minutesBefore: Int, now: Long): Long? {
        val warn = endsAt - minutesBefore.coerceAtLeast(0) * 60_000L
        return when { warn > now -> warn; endsAt > now -> endsAt; else -> null }
    }

    /** Minutos que quedan, redondeando hacia arriba (59 s → 1 min); 0 si ya terminó. */
    fun remainingMinutes(endsAt: Long, now: Long): Long {
        val s = (endsAt - now) / 1000
        return if (s <= 0) 0 else (s + 59) / 60
    }

    fun check(durationMinutes: Int, warnMinutes: Int): String? = when {
        durationMinutes <= 0 -> "Elige cuánto tiempo has pagado"
        durationMinutes > MAX_MINUTES -> "Como mucho 24 horas"
        warnMinutes < 0 -> "El aviso no puede ser negativo"
        warnMinutes >= durationMinutes -> "El aviso tiene que ser antes de que se acabe el tiempo"
        else -> null
    }

    /** «Quedan 42 min», «Quedan 1 h 05 min» o «Se acabó a las 18:30». */
    fun label(endsAt: Long, now: Long): String {
        val left = remainingMinutes(endsAt, now)
        return if (left > 0) "Quedan ${CarMath.minutesText(left)}" else "Se acabó a las ${Time.hhmm(endsAt)}"
    }

    fun endsAt(r: Rec): Long? = r.extra[KEY_END]?.toLongOrNull()
    fun warn(r: Rec): Int = r.extra[KEY_WARN]?.toIntOrNull() ?: DEFAULT_WARN

    /** Aparcamiento actual: el último sin recoger. */
    fun current(records: List<Rec>): Rec? = records.filter { it.kind == "parking" && !it.done }.maxByOrNull { it.createdAt }

    /** Aviso del parquímetro de cada aparcamiento sin recoger (como un temporizador: lo acaba de poner la persona). */
    fun reminders(d: AppData, now: LocalDateTime): List<PlannedReminder> {
        val nowMs = Time.millis(now)
        return d.records.filter { it.kind == "parking" && !it.done }.mapNotNull { r ->
            val end = endsAt(r) ?: return@mapNotNull null
            val at = warnAt(end, warn(r), nowMs) ?: return@mapNotNull null
            val text = if (at < end) "Quedan ${warn(r)} min del parquímetro (hasta las ${Time.hhmm(end)})." else "Se acaba el parquímetro."
            PlannedReminder("${ReminderPlan.PREFIX}parking.${r.id}", "Parquímetro", text, Time.local(at), urgent = true)
        }
    }
}

/** Pone el parquímetro: [minutes] pagados desde ahora y aviso [warn] min antes. Devuelve el error si los datos no valen. */
fun Store.setParkingMeter(id: String, minutes: Int, warn: Int, now: Long = Store.now()): String? {
    ParkingMeter.check(minutes, warn)?.let { return it }
    val r = data.value.records.firstOrNull { it.id == id && it.kind == "parking" } ?: return "Este aparcamiento ya no existe"
    val end = now + minutes * 60_000L
    saveRec(r.copy(endDate = Format.dayOf(end), extra = r.extra + mapOf(ParkingMeter.KEY_END to end.toString(), ParkingMeter.KEY_WARN to warn.toString())))
    return null
}

/** Quita el parquímetro (y su aviso). El día de fin escrito a mano se conserva. */
fun Store.clearParkingMeter(id: String) {
    val r = data.value.records.firstOrNull { it.id == id } ?: return
    saveRec(r.copy(extra = r.extra - ParkingMeter.KEY_END - ParkingMeter.KEY_WARN))
}

/**
 * Foto del sitio donde está aparcado el coche (Android `ParkingScreen`: «Hacer foto», «Foto de la galería», «Quitar foto»).
 * En el iPhone se elige con el selector de fotos del sistema (`Device.photoWithoutLocation`, el mismo de las cuentas atrás y el
 * perfil): se vuelve a codificar sin ubicación ni datos de la cámara y se guarda en la carpeta de la app.
 */
object ParkingPhoto {
    internal const val KEY = "photo"
    /** Registros con foto en [KEY]: el aparcamiento y, desde el 10-dic, las personas de Familia ([Family.PHOTO]). */
    internal val kinds = setOf("parking", Family.KIND)
    fun of(r: Rec): String = r.extra[KEY].orEmpty()
    /** Fotos de aparcamientos (y de las personas de Familia) que hay que llevar en la copia. */
    fun paths(records: List<Rec>): List<String> = records.filter { it.kind in kinds }.map(::of).filter { it.isNotBlank() }
}

/** Guarda la foto [tempPath] (ruta absoluta, ya sin ubicación) en el aparcamiento. Devuelve el error o null si fue bien. */
fun Store.setParkingPhoto(id: String, tempPath: String, now: Long = Store.now()): String? {
    val r = data.value.records.firstOrNull { it.id == id && it.kind == "parking" } ?: return "Este aparcamiento ya no existe"
    val bytes = runCatching { FileIo.readBytes(tempPath) }.getOrNull()?.takeIf { it.isNotEmpty() } ?: return "No se pudo usar esa foto."
    val rel = "photos/parking-$now.jpg"
    if (!Device.writeBytes(rel, bytes)) return "No se pudo guardar la foto."
    val old = ParkingPhoto.of(r)
    saveRec(r.copy(extra = r.extra + (ParkingPhoto.KEY to rel)))
    if (old.isNotBlank() && old != rel && flush()) runCatching { Device.delete(old) }
    return null
}

/** Quita la foto del aparcamiento (y su archivo, que solo usaba él). */
fun Store.removeParkingPhoto(id: String) {
    val r = data.value.records.firstOrNull { it.id == id } ?: return
    val old = ParkingPhoto.of(r).takeIf { it.isNotBlank() } ?: return
    saveRec(r.copy(extra = r.extra - ParkingPhoto.KEY))
    runCatching { Device.delete(old) }
}

/** «Ya he recogido el coche»: pasa al historial (no se borra). */
fun Store.pickUpParking(id: String) {
    val r = data.value.records.firstOrNull { it.id == id } ?: return
    saveRec(r.copy(done = true, doneAt = Format.today().toString(), extra = r.extra - ParkingMeter.KEY_END - ParkingMeter.KEY_WARN))
}

/** Añade un gasto del vehículo (concepto, importe, km) y, si se pide, lo apunta en Finanzas sin duplicarlo. */
fun Store.addVehicleCost(vehicleId: String, e: RecEntry, toFinance: Boolean) {
    val v = data.value.records.firstOrNull { it.id == vehicleId } ?: return
    saveRec(v.copy(entries = v.entries + e, number = e.number?.takeIf { it > (v.number ?: 0.0) } ?: v.number))
    val cents = e.cents ?: return
    if (toFinance && cents > 0) linkMovement("vcost:$vehicleId:${e.date}:${e.note}:$cents", cents, false, "Transporte", "${e.note.ifBlank { "Gasto" }} · ${v.title}", e.date)
}

/** Borra un apunte del vehículo (el gasto que estuviera en Finanzas se queda allí). */
fun Store.deleteVehicleCost(vehicleId: String, e: RecEntry) {
    val v = data.value.records.firstOrNull { it.id == vehicleId } ?: return
    val i = v.entries.indexOf(e).takeIf { it >= 0 } ?: return
    saveRec(v.copy(entries = v.entries.filterIndexed { k, _ -> k != i }))
}

/** Archiva o recupera un vehículo (no se borra nada). Archivado deja de avisar, como en Android. */
fun Store.setVehicleArchived(vehicleId: String, archived: Boolean) {
    val v = data.value.records.firstOrNull { it.id == vehicleId && it.kind == "vehicle" } ?: return
    if (GarageMore.archived(v) == archived) return
    saveRec(v.copy(extra = if (archived) v.extra + (GarageMore.KEY_ARCHIVED to "1") else v.extra - GarageMore.KEY_ARCHIVED))
}

/** «ITV pasada»: se apunta y la próxima pasa a la estimación oficial desde hoy (si se conoce la matriculación). */
fun Store.itvPassed(vehicleId: String, day: LocalDate = Format.today()): LocalDate? {
    val v = data.value.records.firstOrNull { it.id == vehicleId } ?: return null
    val next = GarageMore.itvEstimate(v, day)
    saveRec(v.copy(date = next?.toString() ?: v.date, entries = v.entries + RecEntry(day.toString(), null, v.number, GarageMore.ITV_ENTRY)))
    return next
}

/** Pares clave=valor de Android en un solo texto («m=1200;src=line»), como `KeyValues` de core-organize (escapa %, ; e =). */
internal object AndroidKeyValues {
    private fun unesc(s: String) = s.replace("%3D", "=").replace("%3B", ";").replace("%25", "%")

    fun decode(text: String?): Map<String, String> {
        if (text.isNullOrBlank()) return emptyMap()
        return text.split(';').mapNotNull { part ->
            val i = part.indexOf('=')
            if (i <= 0) null else unesc(part.substring(0, i)) to unesc(part.substring(i + 1))
        }.toMap()
    }
}

/**
 * Arreglo de lo traído de Android con versiones anteriores de la importación (8-dic): los trayectos llegaban con la hora de
 * llegada como km (millones de km) y los aparcamientos con la nota en «Planta y plaza» y el texto clave=valor en la nota.
 * Solo se sustituye un registro traído de Android (mismo id) que tiene exactamente ese fallo; nunca se borra nada.
 */
internal object GarageImportFix {
    private val keyValueNote = Regex("^(addr|acc|photo)=")

    fun broken(mine: Rec, theirs: Rec): Boolean = mine.id == theirs.id && mine.id.startsWith("a-life_records-") && mine.kind == theirs.kind && when (mine.kind) {
        "drive" -> (mine.number ?: 0.0) > DriveKm.MAX_TRIP_KM * 1000 && mine.number != theirs.number
        "parking" -> keyValueNote.containsMatchIn(mine.note) || (mine.place.isNotBlank() && mine.place == theirs.note && mine.note != theirs.note)
        else -> false
    }

    /** [mine] con los registros rotos cambiados por su versión buena de [theirs]; lo que la persona marcó como recogido sigue recogido. */
    fun repair(mine: List<Rec>, theirs: List<Rec>): List<Rec> {
        val byId = theirs.associateBy { it.id }
        return mine.map { m -> byId[m.id]?.takeIf { broken(m, it) }?.let { t -> if (m.done && !t.done) t.copy(done = true, doneAt = m.doneAt) else t } ?: m }
    }
}

/** Km de los trayectos escritos como en Android: «12345», «12.345,6», «12 345.6», «7 km». */
object DriveKm {
    /** Un cuentakilómetros no da saltos así en un trayecto (2.000 km). */
    internal const val MAX_TRIP_KM = 2_000.0
    internal const val KEY_ODO_START = "odo0"
    internal const val KEY_ODO_END = "odo1"

    /** Texto → metros (null si no es un número válido o es negativo). */
    fun parseMeters(text: String): Long? {
        val t = text.trim().replace(" ", "").replace(" ", "").removeSuffix("km").removeSuffix("Km").removeSuffix("KM").trim()
        if (t.isEmpty() || t.any { !it.isDigit() && it != ',' && it != '.' }) return null
        val normalized = when {
            ',' in t && '.' in t -> if (t.lastIndexOf(',') > t.lastIndexOf('.')) t.replace(".", "").replace(',', '.') else t.replace(",", "")
            ',' in t -> if (t.count { it == ',' } > 1) return null else t.replace(',', '.')
            // «12.345» con un solo punto y tres cifras detrás es un separador de miles.
            t.count { it == '.' } == 1 && t.substringAfter('.').length == 3 && t.substringBefore('.').length in 1..3 -> t.replace(".", "")
            t.count { it == '.' } > 1 -> t.replace(".", "")
            else -> t
        }
        val whole = normalized.substringBefore('.').ifEmpty { "0" }
        val frac = normalized.substringAfter('.', "")
        if (whole.any { !it.isDigit() } || frac.any { !it.isDigit() }) return null
        val w = whole.toLongOrNull() ?: return null
        // Redondeo al metro sin coma flotante.
        val f4 = frac.padEnd(4, '0')
        val metersFrac = f4.take(3).toLong() + if (f4[3] >= '5') 1 else 0
        return w * 1000 + metersFrac
    }

    /** Error de las lecturas del cuentakilómetros (en metros), o null si valen. */
    fun checkOdometer(startMeters: Long?, endMeters: Long?): String? = when {
        startMeters == null -> "Escribe los km iniciales"
        endMeters == null -> "Escribe los km finales"
        endMeters < startMeters -> "Los km finales no pueden ser menores que los iniciales"
        endMeters - startMeters > (MAX_TRIP_KM * 1000).toLong() -> "Más de ${MAX_TRIP_KM.toInt()} km en un trayecto: revisa las lecturas"
        else -> null
    }

    /** Km del cuentakilómetros (fin − inicio) si las dos lecturas valen. */
    fun odometerKm(r: Rec): Double? {
        val a = r.extra[KEY_ODO_START]?.let(::parseMeters); val b = r.extra[KEY_ODO_END]?.let(::parseMeters)
        return if (checkOdometer(a, b) == null) (b!! - a!!) / 1000.0 else null
    }
}
