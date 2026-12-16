package com.allthis.ios.adb

/** Una línea de `pm list packages [-f] [--show-versioncode]`. */
internal data class PackageLine(val name: String, val versionCode: Long? = null)

/** Datos del equipo según `getprop`. */
internal data class DeviceInfo(val manufacturer: String?, val model: String?, val androidVersion: String?, val sdk: Int?, val device: String?) {
    val title: String get() = listOfNotNull(manufacturer?.replaceFirstChar { it.uppercase() }, model).joinToString(" ").ifBlank { "Equipo Android" }

    companion object {
        fun fromProps(p: Map<String, String>) = DeviceInfo(
            manufacturer = p["ro.product.manufacturer"]?.takeIf { it.isNotBlank() },
            model = p["ro.product.model"]?.takeIf { it.isNotBlank() },
            androidVersion = p["ro.build.version.release"]?.takeIf { it.isNotBlank() },
            sdk = p["ro.build.version.sdk"]?.trim()?.toIntOrNull(),
            device = p["ro.product.device"]?.takeIf { it.isNotBlank() },
        )
    }
}

internal data class PackageDetails(val versionName: String?, val versionCode: Long?, val enabledState: Int?)

/**
 * Analizadores de salidas de texto del TV (los mismos que en Android). Toleran líneas raras: lo que no entienden lo
 * ignoran y, si no hay dato, devuelven null para que la pantalla diga «No disponible».
 */
internal object AdbParsers {
    private val pkgLine = Regex("^package:([^\\s]+)(?:\\s+versionCode:(\\d+))?.*$")

    fun packages(output: String): List<PackageLine> = output.lineSequence().mapNotNull { line ->
        val m = pkgLine.find(line.trim()) ?: return@mapNotNull null
        // Con -f la línea es «package:/data/app/…/base.apk=com.x»: nos quedamos con el nombre.
        val raw = m.groupValues[1].substringAfterLast('=')
        if (!PackageName.isValid(raw) && raw != "android") null else PackageLine(raw, m.groupValues[2].toLongOrNull())
    }.distinctBy { it.name }.toList()

    /**
     * La lista, o null si no se puede dar por buena: la orden falló, la respuesta llegó recortada o trae algo que no es una lista.
     * Una consulta fallida no es una lista vacía: confundirlas haría pasar por activa una app que ya estaba desactivada.
     */
    fun packagesOrNull(r: ShellResult): List<PackageLine>? =
        if (!r.ok || r.output.length >= AdbClient.maxOutput || r.output.lineSequence().any { l -> l.isNotBlank() && !l.trim().let { it.startsWith("package:") || it.startsWith("WARNING") } }) null
        else packages(r.output)

    /** ¿Aparece exactamente este paquete en la salida de `pm list packages …`? (el filtro de pm es por subcadena). */
    fun containsPackage(output: String, name: String): Boolean = packages(output).any { it.name == name }

    private val prop = Regex("^\\[([^\\]]+)]: \\[(.*)]$")
    fun getprop(output: String): Map<String, String> = output.lineSequence().mapNotNull { l ->
        prop.find(l.trim())?.let { it.groupValues[1] to it.groupValues[2] }
    }.toMap()

    private val versionName = Regex("^\\s*versionName=(\\S+)", RegexOption.MULTILINE)
    private val versionCode = Regex("^\\s*versionCode=(\\d+)", RegexOption.MULTILINE)
    private val enabled = Regex("User 0:.*?\\benabled=(\\d)")
    fun packageDetails(output: String) = PackageDetails(
        versionName = versionName.find(output)?.groupValues?.get(1),
        versionCode = versionCode.find(output)?.groupValues?.get(1)?.toLongOrNull(),
        enabledState = enabled.find(output)?.groupValues?.get(1)?.toIntOrNull(),
    )

    /** Datos del aviso CNXN del TV («device::ro.product.name=x;ro.product.model=y;features=a,b»). */
    fun banner(banner: String): Map<String, String> = banner.substringAfter("::", "").split(';').mapNotNull { kv ->
        val i = kv.indexOf('=')
        if (i <= 0) null else kv.substring(0, i).trim() to kv.substring(i + 1).trim()
    }.toMap()
}

/** Captura de pantalla: PNG y si parece negra (contenido protegido con DRM o pantalla apagada). */
internal object ScreenCheck {
    fun looksBlack(argbPixels: IntArray, threshold: Int = 16, ratio: Float = 0.995f): Boolean {
        if (argbPixels.isEmpty()) return true
        val dark = argbPixels.count { p ->
            val r = (p shr 16) and 0xFF; val g = (p shr 8) and 0xFF; val b = p and 0xFF
            r <= threshold && g <= threshold && b <= threshold
        }
        return dark >= argbPixels.size * ratio
    }

    private val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    fun isPng(bytes: ByteArray) = bytes.size > 8 && png.indices.all { bytes[it] == png[it] }
}
