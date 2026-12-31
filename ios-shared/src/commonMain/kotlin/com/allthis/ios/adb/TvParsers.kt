package com.allthis.ios.adb

/**
 * Un archivo o carpeta del TV (protocolo de sincronización de ADB: no depende del formato de `ls` de cada fabricante).
 * [link]: es un enlace a otro sitio. Se puede abrir, pero no copiar ni mover lo que hay dentro.
 */
internal data class TvFile(val name: String, val dir: Boolean, val size: Long, val modified: Long, val link: Boolean = false)

internal data class AppPermission(val name: String, val granted: Boolean) { val short: String get() = name.substringAfterLast('.') }

internal data class AppSize(val app: Long, val data: Long, val cache: Long) { val total: Long get() = app + data + cache }

internal data class NetSample(val rx: Long, val tx: Long)

internal object TvParsers {
    private val component = Regex("([A-Za-z][A-Za-z0-9_]*(?:\\.[A-Za-z0-9_]+)+)/[A-Za-z0-9_.$]+")

    /** Paquetes de una salida con componentes «paquete/clase», en orden (las líneas «priority=0…» no tienen ninguno). */
    fun components(output: String): List<String> = component.findAll(output).map { it.groupValues[1] }.distinct().toList()

    /** Apps en marcha: nombres de proceso que son un paquete («com.x:servicio» cuenta como com.x). */
    fun running(output: String): Set<String> = output.lineSequence().map { it.trim().substringBefore(':') }.filter(PackageName::isValid).toSet()

    /** Permisos que la persona puede dar o quitar, del bloque «runtime permissions:» de `dumpsys package`. */
    fun runtimePermissions(output: String): List<AppPermission> {
        val out = LinkedHashMap<String, Boolean>()
        var inside = false
        for (l in output.lineSequence()) {
            val t = l.trim()
            if (t == "runtime permissions:") { inside = true; continue }
            if (!inside) continue
            val m = permission.find(t)
            if (m == null) inside = false else out[m.groupValues[1]] = m.groupValues[2] == "true"
        }
        return out.map { AppPermission(it.key, it.value) }.sortedBy { it.short }
    }
    private val permission = Regex("^([A-Za-z][A-Za-z0-9_.]+): granted=(true|false)")

    /** `dumpsys diskstats`: listas paralelas de nombres y tamaños. Si no cuadran, nada (no se adivina). */
    fun appSizes(output: String): Map<String, AppSize> {
        fun list(key: String) = Regex("^$key: \\[(.*)]\\s*$", RegexOption.MULTILINE).find(output)?.groupValues?.get(1)?.split(',')?.map { it.trim().trim('"') }
        val names = list("Package Names") ?: return emptyMap()
        val app = list("App Sizes")?.map { it.toLongOrNull() }
        val data = list("App Data Sizes")?.map { it.toLongOrNull() }
        val cache = list("Cache Sizes")?.map { it.toLongOrNull() }
        if (app?.size != names.size || data?.size != names.size || cache?.size != names.size) return emptyMap()
        return names.indices.mapNotNull { i ->
            val a = app[i]; val d = data[i]; val c = cache[i]
            if (a == null || d == null || c == null) null else names[i] to AppSize(a, d, c)
        }.toMap()
    }

    private val resumed = Regex("(?:mResumedActivity|topResumedActivity|mFocusedApp|ResumedActivity)\\s*[:=].*?\\s([A-Za-z][A-Za-z0-9_.]*)/")
    /** `dumpsys activity activities`: la aplicación que se ve ahora, o null si no se sabe. */
    fun openApp(output: String): String? = resumed.find(output)?.groupValues?.get(1)?.takeIf(PackageName::isValid)

    private val pss = Regex("^\\s*([0-9][0-9.,]*)\\s*(?:K|kB):\\s+(\\S+)\\s+\\(pid\\b.*$")
    /**
     * `dumpsys meminfo`: KB de cada aplicación, sumando sus procesos, según el reparto de Android (PSS). null si el equipo no lo da.
     * La lista de RSS que ponen antes los Android nuevos cuenta varias veces lo compartido: no se usa.
     */
    fun memoryByApp(output: String): Map<String, Long>? {
        val out = LinkedHashMap<String, Long>(); var inside = false
        for (l in output.lineSequence()) {
            if (!inside) { inside = l.trim().startsWith("Total PSS by process"); continue }
            val m = pss.find(l)
            if (m == null) { if (l.isBlank() && out.isEmpty()) continue else break }
            val kb = m.groupValues[1].filter { it.isDigit() }.toLongOrNull() ?: continue
            val pkg = m.groupValues[2].substringBefore(':')
            if ('.' in pkg && PackageName.isValid(pkg)) out[pkg] = (out[pkg] ?: 0) + kb
        }
        return out.takeIf { it.isNotEmpty() }
    }

    /** Rutas de `pm path`: solo las de aplicaciones instaladas, nunca otra cosa que conteste el equipo. */
    fun apkPaths(output: String): List<String> = output.lineSequence().map { it.trim().removePrefix("package:") }.filter { apk.matches(it) && "/../" !in it }.toList()
    private val apk = Regex("^/(?:data/app|system|system_ext|product|vendor|odm|oem|apex)/[A-Za-z0-9_.=~+/-]+\\.apk$")

    /** Bytes recibidos y enviados por todas las redes menos la interna. */
    fun net(output: String): NetSample? {
        val rows = output.lineSequence().filter { ':' in it }.mapNotNull { l ->
            val v = l.substringAfter(':').trim().split(Regex("\\s+")).map { it.toLongOrNull() }
            val rx = v.getOrNull(0); val tx = v.getOrNull(8)
            if (l.substringBefore(':').trim() == "lo" || rx == null || tx == null) null else NetSample(rx, tx)
        }.toList()
        return if (rows.isEmpty()) null else NetSample(rows.sumOf { it.rx }, rows.sumOf { it.tx })
    }

    /** Memorias USB conectadas, según `ls /storage`. */
    fun usb(output: String): List<String> = output.split(Regex("\\s+")).filter { it.isNotEmpty() }.map { "/storage/$it" }.filter(TvPath::isValid).distinct()
}
