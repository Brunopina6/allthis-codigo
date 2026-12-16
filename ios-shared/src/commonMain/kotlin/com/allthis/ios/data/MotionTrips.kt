package com.allthis.ios.data

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.plus
import kotlinx.datetime.DateTimeUnit

/**
 * Una muestra de Movimiento (CMMotionActivity): desde [start] (ms) la actividad es esta, hasta la muestra siguiente.
 * [confidence]: 0 baja, 1 media, 2 alta. En coche parado (semáforo) iOS puede dar [automotive] y [stationary] a la vez.
 */
data class MotionSample(
    val start: Long,
    val automotive: Boolean,
    val stationary: Boolean = false,
    val walking: Boolean = false,
    val confidence: Int = 2,
)

/** Tramo en coche detectado por Movimiento (ms). Core Motion no da distancia ni lugares: solo horas. */
data class DetectedTrip(val start: Long, val end: Long) {
    val minutes: Long get() = (end - start) / 60_000
    /** Clave guardada en [AppData.motionDismissed] («inicio-fin» en ms). */
    val key: String get() = "$start-$end"
}

/** Estado del permiso de Movimiento y forma física de iOS. */
internal object MotionAccess {
    const val UNKNOWN = "sin decidir"
    const val GRANTED = "concedido"
    const val DENIED = "denegado"
    const val RESTRICTED = "restringido"
    /** El iPhone no tiene coprocesador de movimiento (o no está disponible aquí). */
    const val UNAVAILABLE = "no disponible"

    fun explain(status: String): String = when (status) {
        GRANTED -> "AllThis puede mirar en Movimiento cuándo ibas en coche los últimos 7 días."
        DENIED -> "Has denegado el acceso a Movimiento y forma física. Para usarlo, abre Ajustes del iPhone › Privacidad y seguridad › Movimiento y forma física y activa AllThis."
        RESTRICTED -> "Este iPhone no deja a las apps usar Movimiento y forma física (restricción o control parental), o el «Registro de forma física» está apagado en Ajustes › Privacidad y seguridad › Movimiento y forma física."
        UNAVAILABLE -> "Este dispositivo no registra la actividad (Movimiento no está disponible)."
        else -> "AllThis te pedirá permiso para leer la actividad de Movimiento y forma física. Solo se mira si ibas en coche; nada sale del iPhone."
    }
}

/**
 * Actividad de Movimiento del sistema (iOS: CMMotionActivityManager). iOS guarda unos 7 días y la da aunque AllThis estuviera
 * cerrada. Los callbacks llegan en el hilo principal.
 */
expect object MotionActivity {
    fun available(): Boolean
    fun status(): String
    /** Pide el permiso (en iOS lo pide la primera consulta). (concedido, motivo si no). */
    fun requestAccess(onResult: (Boolean, String?) -> Unit)
    /** Muestras entre [from] y [to] (ms). null y motivo si no se puede. */
    fun query(from: Long, to: Long, onResult: (List<MotionSample>?, String?) -> Unit)
}

/** Resultado de una consulta a Movimiento, para entregarlo a la pantalla por un `MutableStateFlow`. */
data class MotionScan(val samples: List<MotionSample>?, val error: String?, val at: Long)

/**
 * Trayectos detectados con Movimiento: la alternativa de iOS al inicio y fin por el Bluetooth del coche de Android.
 * Lógica pura y determinista (se prueba en el ordenador).
 */
object MotionTrips {
    /** iOS guarda unos 7 días de actividad. */
    internal const val WINDOW_MS = 7L * 24 * 3600 * 1000
    /** Paradas más cortas que esto (semáforos, atascos, gasolinera rápida) no parten el trayecto. */
    internal const val GAP_MS = 4L * 60 * 1000
    /** Tramos más cortos que esto no se proponen (maniobras, ir en autobús una parada…). */
    internal const val MIN_MS = 3L * 60 * 1000
    /** Una muestra dura como mucho esto si no llega otra (evita tramos inventados al final de la ventana). */
    internal const val MAX_SAMPLE_MS = 6L * 3600 * 1000

    internal const val SOURCE = "motion"
    internal const val KEY_START = "motionStart"
    internal const val KEY_END = "motionEnd"

    /**
     * Tramos en coche de [samples]: se unen las muestras «en coche» seguidas y las separadas por paradas de menos de [GAP_MS];
     * se descartan los de menos de [MIN_MS], aquellos en los que más de la mitad del tiempo en coche es de confianza baja y el
     * que sigue en curso (la última muestra es «en coche»: aún no ha terminado).
     */
    fun segments(samples: List<MotionSample>, now: Long): List<DetectedTrip> {
        val s = samples.filter { it.start <= now }.sortedBy { it.start }
        if (s.isEmpty()) return emptyList()
        class Span(val start: Long, var end: Long, var sureMs: Long, var totalMs: Long, var open: Boolean)
        val spans = mutableListOf<Span>()
        s.forEachIndexed { i, m ->
            if (!m.automotive) return@forEachIndexed
            val last = i == s.lastIndex
            val end = minOf(if (last) now else s[i + 1].start, m.start + MAX_SAMPLE_MS)
            if (end <= m.start) return@forEachIndexed
            val len = end - m.start
            val sure = if (m.confidence >= 1) len else 0
            val prev = spans.lastOrNull()
            if (prev != null && m.start - prev.end < GAP_MS) {
                prev.end = end; prev.sureMs += sure; prev.totalMs += len; prev.open = last
            } else spans += Span(m.start, end, sure, len, last)
        }
        return spans.filter { !it.open && it.end - it.start >= MIN_MS && it.sureMs * 2 >= it.totalMs }.map { DetectedTrip(it.start, it.end) }
    }

    private fun overlaps(a0: Long, a1: Long, b0: Long, b1: Long) = a0 < b1 && b0 < a1

    /** Horas de un trayecto guardado: las de Movimiento o, si se escribieron, «Salida» y «Llegada» (hh:mm) de su día. */
    fun interval(r: Rec): Pair<Long, Long>? {
        val ms0 = r.extra[KEY_START]?.toLongOrNull()
        val ms1 = r.extra[KEY_END]?.toLongOrNull()
        if (ms0 != null && ms1 != null && ms1 > ms0) return ms0 to ms1
        val day = r.date?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return null
        val t0 = r.extra["start"]?.let(::parseHm) ?: return null
        val t1 = r.extra["end"]?.let(::parseHm) ?: return null
        val a = Time.millis(LocalDateTime(day, t0))
        // Llegada antes que la salida: es del día siguiente (como en Android).
        val b = Time.millis(LocalDateTime(if (t1 < t0) day.plus(1, DateTimeUnit.DAY) else day, t1))
        return a to b
    }

    private fun parseHm(s: String): LocalTime? {
        val p = s.trim().replace('.', ':').split(':')
        if (p.size != 2) return null
        val h = p[0].toIntOrNull()?.takeIf { it in 0..23 } ?: return null
        val m = p[1].toIntOrNull()?.takeIf { it in 0..59 } ?: return null
        return LocalTime(h, m)
    }

    private fun dismissedSpans(keys: List<String>): List<Pair<Long, Long>> = keys.mapNotNull { k ->
        val a = k.substringBefore('-').toLongOrNull(); val b = k.substringAfter('-', "").toLongOrNull()
        if (a != null && b != null && b > a) a to b else null
    }

    /** Tramos que se proponen: sin los que se solapan con un trayecto guardado ni con uno descartado. Del más reciente al más antiguo. */
    fun pending(trips: List<DetectedTrip>, records: List<Rec>, dismissed: List<String>): List<DetectedTrip> {
        val saved = Trips.drives(records).mapNotNull(::interval)
        val gone = dismissedSpans(dismissed)
        return trips.filter { t -> (saved + gone).none { (a, b) -> overlaps(t.start, t.end, a, b) } }.sortedByDescending { it.start }
    }

    /** Vehículo por defecto: el del último trayecto que tenga uno que siga en el garaje (sin archivar); si no, el primero del garaje. */
    fun defaultVehicle(records: List<Rec>): Rec? {
        val vehicles = GarageMore.active(records)
        if (vehicles.isEmpty()) return null
        val last = Trips.drives(records).sortedWith(compareBy({ it.date }, { it.createdAt })).lastOrNull { d ->
            vehicles.any { it.id == d.extra["vehicle"] || (d.person.isNotBlank() && it.title.trim() == d.person.trim()) }
        }
        return last?.let { d -> vehicles.firstOrNull { it.id == d.extra["vehicle"] } ?: vehicles.firstOrNull { it.title.trim() == d.person.trim() } }
            ?: vehicles.first()
    }

    /** Trayecto que se guarda desde un tramo: su día, salida y llegada, el vehículo por defecto y los km sin rellenar. */
    fun draft(t: DetectedTrip, records: List<Rec>): Rec {
        val v = defaultVehicle(records)
        val extra = buildMap {
            put("start", Time.hhmm(t.start)); put("end", Time.hhmm(t.end))
            put(KEY_START, t.start.toString()); put(KEY_END, t.end.toString()); put("source", SOURCE)
            if (v != null) put("vehicle", v.id)
        }
        return Rec("", "drive", "Trayecto de las ${Time.hhmm(t.start)}", person = v?.title.orEmpty(), status = "Personal",
            date = Format.dayOf(t.start), extra = extra)
    }

    /** «Lun 7 dic · 08:10 – 08:42 · 32 min». */
    fun label(t: DetectedTrip): String =
        "${Format.date(Format.dayOf(t.start))} · ${Time.hhmm(t.start)} – ${Time.hhmm(t.end)} · ${Time.hours(t.minutes)}"
}

/** Detectar trayectos con Movimiento (apagado por defecto). */
fun Store.setMotionTrips(on: Boolean) = update { it.copy(motionTripsOn = on).chose("movimiento", on) }

/** «No era yo»: el tramo no se vuelve a proponer. Se guarda; no se borra nada. */
fun Store.dismissMotionTrip(t: DetectedTrip) = update { if (t.key in it.motionDismissed) it else it.copy(motionDismissed = it.motionDismissed + t.key) }

/** Guarda el tramo como trayecto (los km quedan por rellenar) y devuelve su id. */
fun Store.saveMotionTrip(t: DetectedTrip): String = saveRec(MotionTrips.draft(t, data.value.records))
