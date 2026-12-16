package com.allthis.ios.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// Errores silenciosos de avisos (hoja de ruta 0.14, punto 4, 11-dic): si programar los avisos falla, se apunta cuándo y de qué tipo
// (nunca el título, el texto ni la hora de ningún aviso) y se enseña en Ajustes › Avisos. Primera pieza del autodiagnóstico.

/** Tipo de fallo al programar los avisos. */
enum class ScheduleFailureKind {
    /** iOS no deja avisar a AllThis (error «notificationsNotAllowed»). */
    PERMISSION,
    /** iOS devolvió un error al añadir algunos avisos. */
    REJECTED,
    /** iOS no se quedó con ninguno de los avisos (suele ser por falta de permiso, o LiveContainer sin «Fix Local Notification»). */
    NONE_KEPT,
    /** iOS se quedó con menos avisos de los previstos. */
    MISSING,
    /** AlarmKit no contestó a tiempo y esos avisos fueron como avisos normales. */
    ALARMS,
}

/** Un fallo: cuándo (ms), tipo ([ScheduleFailureKind]), cuántos avisos, código técnico de iOS (sin datos) y cuántas veces seguidas. */
@Serializable
data class ScheduleFailure(val at: Long, val kind: String, val count: Int = 0, val code: String = "", val times: Int = 1)

/** Últimos fallos (el más reciente primero) y la última vez que se programaron bien (ms; 0 = no consta). */
@Serializable
data class ScheduleLog(val failures: List<ScheduleFailure> = emptyList(), val lastOkAt: Long = 0)

object ScheduleFailures {
    internal const val fileName = "avisos-fallos.json"

    /** Cuántos fallos se guardan. */
    val keep: Int = 10

    /** Un fallo igual (mismo tipo y código) dentro de este rato se suma al anterior en lugar de apuntarse otra vez. */
    internal val sameWithinMs: Long = 6 * 60 * 60 * 1000L

    /** Margen de avisos que pueden faltar sin contarlo como fallo (uno que vence justo mientras se programa). */
    internal val missingMargin: Int = 1

    /** Código de iOS cuando la app no tiene permiso para avisar (UNErrorCodeNotificationsNotAllowed). */
    internal const val notAllowed = "UNErrorDomain 1"

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val _log = MutableStateFlow(ScheduleLog())

    /** Lo que se enseña en Ajustes › Avisos (se lee del archivo la primera vez que se pide). */
    val log: StateFlow<ScheduleLog> get() { ensureLoaded(); return _log }

    /** El archivo ya se leyó (con el iPhone bloqueado no se puede: entonces no se escribe encima hasta poder leerlo). */
    private var loaded = false

    /**
     * Qué ha pasado al programar [planned] avisos: [errors] errores de iOS (el primero, [firstError], como «dominio código») y
     * [pending] avisos de AllThis que iOS tiene pendientes después (null = iOS no contestó). Null si fue bien.
     */
    fun classify(planned: Int, errors: Int, firstError: String?, pending: Int?): Pair<ScheduleFailureKind, Int>? = when {
        planned <= 0 -> null
        errors > 0 && firstError?.trim() == notAllowed -> ScheduleFailureKind.PERMISSION to errors
        errors > 0 -> ScheduleFailureKind.REJECTED to errors
        pending == null -> null
        pending <= 0 -> ScheduleFailureKind.NONE_KEPT to planned
        planned - pending > missingMargin -> ScheduleFailureKind.MISSING to planned - pending
        else -> null
    }

    /** Añade [f] a [log]: si el último es igual (tipo y código) y reciente, lo suma a ese; si no, va delante. Como mucho [keep]. */
    fun add(log: ScheduleLog, f: ScheduleFailure): ScheduleLog {
        val last = log.failures.firstOrNull()
        val merged = if (last != null && last.kind == f.kind && last.code == f.code && f.at - last.at in 0..sameWithinMs)
            listOf(last.copy(at = f.at, count = f.count, times = last.times + 1)) + log.failures.drop(1)
        else listOf(f) + log.failures
        return log.copy(failures = merged.take(keep))
    }

    /** Lo llama la programación de avisos del iPhone al terminar. Apunta el fallo o, si fue bien, cuándo. */
    fun afterSchedule(planned: Int, errors: Int, firstError: String?, pending: Int?, now: Long = Store.now()) {
        val r = classify(planned, errors, firstError, pending)
        if (r == null) markOk(now) else record(r.first, r.second, if (errors > 0) firstError.orEmpty() else "", now)
    }

    fun record(kind: ScheduleFailureKind, count: Int, code: String = "", now: Long = Store.now()) {
        ensureLoaded()
        _log.value = add(_log.value, ScheduleFailure(now, kind.name, count.coerceAtLeast(0), code.take(60)))
        persist()
        TechLog.event("avisos", "fallo-programar", "tipo=${kind.name.lowercase()} n=$count" + (if (code.isBlank()) "" else " $code"))
    }

    fun markOk(now: Long = Store.now()) {
        ensureLoaded()
        _log.value = _log.value.copy(lastOkAt = now)
        persist()
    }

    /** «Ocultar estos fallos»: solo vacía esta lista (es un registro técnico, no datos tuyos). */
    fun clear() {
        ensureLoaded()
        _log.value = _log.value.copy(failures = emptyList())
        persist()
    }

    private fun ensureLoaded() {
        if (loaded) return
        val text = try { LocalFiles.read(fileName) } catch (e: Exception) { return }
        loaded = true
        val disk = text?.takeIf { it.isNotBlank() }?.let { runCatching { json.decodeFromString(ScheduleLog.serializer(), it) }.getOrNull() } ?: return
        // Lo apuntado mientras no se podía leer el archivo se junta con lo que ya había.
        val mem = _log.value
        val all = (mem.failures + disk.failures).distinct().sortedByDescending { it.at }.take(keep)
        _log.value = ScheduleLog(all, maxOf(mem.lastOkAt, disk.lastOkAt))
    }

    private fun persist() {
        if (!loaded) return
        runCatching { LocalFiles.write(fileName, json.encodeToString(ScheduleLog.serializer(), _log.value)) }
    }

    /** Pruebas: olvida lo que hay en memoria (el archivo se vuelve a leer). */
    internal fun reset() { _log.value = ScheduleLog(); loaded = false }

    // ── Textos para la persona (sin datos de ningún aviso) ──

    private fun whenText(ms: Long) = "${Format.date(Format.dayOf(ms))} a las ${Time.hhmm(ms)}"

    fun label(kind: String): String = when (kind) {
        ScheduleFailureKind.PERMISSION.name -> "iOS no dejó programarlos: AllThis no tiene permiso para avisar"
        ScheduleFailureKind.REJECTED.name -> "iOS rechazó algunos avisos"
        ScheduleFailureKind.NONE_KEPT.name -> "iOS no se quedó con ningún aviso (suele ser por falta de permiso)"
        ScheduleFailureKind.MISSING.name -> "iOS se quedó con menos avisos de los previstos"
        ScheduleFailureKind.ALARMS.name -> "Las alarmas de verdad no contestaron: esos avisos fueron como avisos normales"
        else -> "Falló la programación de los avisos"
    }

    /** Una línea por fallo: cuándo, qué tipo, cuántos y si se repitió. */
    fun line(f: ScheduleFailure): String {
        val n = f.count
        val how = when {
            n <= 0 -> ""
            f.kind == ScheduleFailureKind.MISSING.name -> " (faltaron $n)"
            else -> " ($n aviso${if (n == 1) "" else "s"})"
        }
        val again = if (f.times > 1) ". Pasó ${f.times} veces seguidas" else ""
        return "${whenText(f.at)}: ${label(f.kind)}$how$again."
    }

    /** Resumen de arriba: null si no hay fallos apuntados. Dice si después se volvieron a programar bien. */
    fun headline(log: ScheduleLog): String? {
        val last = log.failures.firstOrNull() ?: return null
        return if (log.lastOkAt > last.at) "El último fallo ya se ha resuelto: después se programaron bien (${whenText(log.lastOkAt)})."
        else "La última vez que se programaron los avisos algo falló. Revisa el permiso de avisos y pulsa «Reprogramar todos los avisos» en Diagnóstico."
    }

    /** Sin fallos apuntados: lo dice, y cuándo se programaron bien por última vez si consta. */
    fun okLine(log: ScheduleLog): String = "No se ha apuntado ningún fallo al programar los avisos." +
        (if (log.lastOkAt > 0) " La última vez fue bien: ${whenText(log.lastOkAt)}." else "")

    /** Qué hacer según el último fallo (para que se entienda sin conocimientos técnicos). */
    fun advice(log: ScheduleLog, liveContainer: Boolean): String? {
        val last = log.failures.firstOrNull() ?: return null
        if (log.lastOkAt > last.at) return null
        return when (last.kind) {
            ScheduleFailureKind.PERMISSION.name, ScheduleFailureKind.NONE_KEPT.name ->
                if (liveContainer) "Dentro de LiveContainer, activa «Corregir notificaciones locales» («Fix Local Notifications») en los ajustes de AllThis en LiveContainer y da permiso de avisos."
                else "Da permiso de avisos en Ajustes del iPhone › Notificaciones › AllThis."
            ScheduleFailureKind.MISSING.name -> "Puede que no quepan todos: iOS guarda como mucho 64 avisos por app" +
                (if (liveContainer) ", y dentro de LiveContainer se comparten con las otras apps." else ".")
            ScheduleFailureKind.ALARMS.name -> "Comprueba «Alarmas de verdad» aquí abajo."
            else -> "Prueba «Enviar un aviso de prueba». Si falla, reinicia el iPhone."
        }
    }
}
