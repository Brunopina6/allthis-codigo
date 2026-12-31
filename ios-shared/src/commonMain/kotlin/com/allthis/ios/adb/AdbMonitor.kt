package com.allthis.ios.adb

// Pestaña «Monitor» de Device Tools: analizadores llevados de core-devicetools (Parsers.kt de Android) y la batería
// (`dumpsys battery`), que en Android solo estaba en la consola. Todo es de solo lectura.

internal data class MemInfo(val totalKb: Long, val availableKb: Long) {
    val usedFraction: Float get() = if (totalKb > 0) ((totalKb - availableKb).toFloat() / totalKb).coerceIn(0f, 1f) else 0f
}

internal data class CpuSample(val idle: Long, val total: Long)

internal data class DiskUsage(val totalKb: Long, val usedKb: Long, val availableKb: Long)

/** Batería según `dumpsys battery`. [percent] null si no se puede calcular; [tempC] null si no lo da. */
internal data class BatteryInfo(val percent: Int?, val tempC: Float?, val charging: Boolean, val plugged: Boolean)

/** Una medida del Monitor. Lo que el equipo no deja leer va a null y se enseña como «No disponible». */
internal data class MonitorSnapshot(
    val cpuPercent: Int?,
    val mem: MemInfo?,
    val disk: DiskUsage?,
    val tempC: Float?,
    val battery: BatteryInfo?,
    /** true si `dumpsys battery` dice `present: false` (lo normal en un TV o TV Box). */
    val noBattery: Boolean,
    val uptime: String?,
    val at: Long,
    /** Bytes por segundo recibidos y enviados entre las dos lecturas. */
    val net: NetSample? = null,
    /** Milisegundos que tarda en contestar a una orden que no hace nada. */
    val reply: Long? = null,
)

/** Lo que usa y ocupa cada aplicación, medido en [at]. [open]: la que se veía entonces. [memory] en KB. En las dos, null si el equipo no lo deja leer. [facts]: lo que el TV estaba usando para funcionar. */
internal data class AppsUse(val memory: Map<String, Long>?, val sizes: Map<String, AppSize>?, val at: Long, val open: String? = null, val facts: TvFacts = TvFacts())

internal object MonitorParsers {
    fun memInfo(output: String): MemInfo? {
        fun kb(key: String) = Regex("^$key:\\s+(\\d+)\\s*kB", setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE)).find(output)?.groupValues?.get(1)?.toLongOrNull()
        val total = kb("MemTotal") ?: return null
        val avail = kb("MemAvailable") ?: ((kb("MemFree") ?: return null) + (kb("Cached") ?: 0))
        if (total <= 0 || avail < 0 || avail > total) return null
        return MemInfo(total, avail)
    }

    fun cpuSample(output: String): CpuSample? {
        val line = output.lineSequence().firstOrNull { it.startsWith("cpu ") } ?: return null
        val v = line.removePrefix("cpu ").trim().split(Regex("\\s+")).mapNotNull { it.toLongOrNull() }
        if (v.size < 4) return null
        val idle = v[3] + (v.getOrNull(4) ?: 0) // idle + iowait
        return CpuSample(idle, v.sum())
    }

    /** Uso de CPU entre dos muestras de /proc/stat, 0–100. */
    fun cpuUsage(a: CpuSample, b: CpuSample): Int? {
        val total = b.total - a.total
        val idle = b.idle - a.idle
        if (total <= 0 || idle < 0 || idle > total) return null
        return (((total - idle) * 100) / total).toInt()
    }

    /** `df -k /data`: la última línea con números (las de algunos `toybox` vienen partidas en dos). */
    fun df(output: String): DiskUsage? {
        val tokens = output.lines().drop(1).joinToString(" ").trim().split(Regex("\\s+"))
        val nums = tokens.mapNotNull { it.toLongOrNull() }
        if (nums.size < 3) return null
        val (total, used, avail) = nums.take(3)
        if (total <= 0 || used < 0 || avail < 0) return null
        return DiskUsage(total, used, avail)
    }

    private val thermal = Regex("Temperature\\{mValue=([-0-9.]+),\\s*mType=(-?\\d+),\\s*mName=([^,}]*)")

    /**
     * Temperatura en °C. Primero `dumpsys thermalservice` (la de la CPU, tipo 0, o la primera válida);
     * si no, `thermal_zone0` (miligrados). Fuera de 1–130 °C se descarta: algunos equipos dan valores ficticios.
     */
    fun temperature(thermalService: String?, zone0: String?): Float? {
        val readings = thermalService?.let { thermal.findAll(it).mapNotNull { m -> m.groupValues[1].toFloatOrNull()?.let { v -> m.groupValues[2].toInt() to v } }.toList() }.orEmpty()
            .filter { it.second in 1f..130f }
        readings.firstOrNull { it.first == 0 }?.let { return it.second }
        readings.firstOrNull()?.let { return it.second }
        val raw = zone0?.trim()?.toFloatOrNull() ?: return null
        val c = if (raw > 1000) raw / 1000f else raw
        return c.takeIf { it in 1f..130f }
    }

    private fun field(output: String, key: String): String? =
        Regex("^\\s*$key:\\s*(.+?)\\s*$", setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE)).find(output)?.groupValues?.get(1)

    /** ¿`dumpsys battery` dice que no hay batería (`present: false`)? */
    fun batteryAbsent(output: String): Boolean = field(output, "present")?.lowercase() == "false"

    /**
     * `dumpsys battery`: nivel (level/scale), temperatura (décimas de °C), cargando (status 2) y enchufado (AC, USB,
     * inalámbrica). null si no hay batería o la salida no se entiende.
     */
    fun battery(output: String): BatteryInfo? {
        if (batteryAbsent(output)) return null
        val level = field(output, "level")?.toIntOrNull()
        val scale = field(output, "scale")?.toIntOrNull()?.takeIf { it > 0 } ?: 100
        val percent = level?.takeIf { it in 0..scale }?.let { (it * 100) / scale }
        val temp = field(output, "temperature")?.toIntOrNull()?.let { it / 10f }?.takeIf { it in 1f..130f }
        if (percent == null && temp == null) return null
        val plugged = listOf("AC powered", "USB powered", "Wireless powered", "Dock powered").any { field(output, it)?.lowercase() == "true" }
        val charging = field(output, "status")?.toIntOrNull() == 2
        return BatteryInfo(percent, temp, charging, plugged)
    }
}
