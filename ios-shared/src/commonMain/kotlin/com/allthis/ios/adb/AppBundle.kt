package com.allthis.ios.adb

import com.allthis.ios.data.AndroidImportException
import com.allthis.ios.data.Zip

/** Una de las partes de una aplicación. Se descomprime al pedirla, para no tenerlas todas a la vez en memoria. */
internal class BundlePart(private val zip: ByteArray, private val entry: Zip.Entry) {
    val name: String get() = entry.name.substringAfterLast('/')
    val size: Int get() = entry.size
    fun bytes(): ByteArray = Zip.read(zip, entry)
}

/**
 * Una aplicación en varias partes: XAPK, APKM o APKS (19-dic). Los tres son un ZIP con APK dentro, pero cada tienda escribe su índice a
 * su manera: aquí no se usa, se mira lo que hay. Android comprueba después que las partes son de la misma aplicación y firma.
 */
internal class AppBundle(val apks: List<BundlePart>, val data: List<Pair<String, BundlePart>>, val pkg: String?) {

    /** Las partes que sirven para ese TV, o null si ninguna es para su procesador. [abis]: de más a menos preferido. */
    fun forDevice(abis: List<String>): List<BundlePart>? {
        val (native, common) = apks.partition { abi(it.name) != null }
        if (native.isEmpty() || abis.isEmpty()) return apks
        // Cada módulo trae su parte por procesador: se elige la mejor de cada uno.
        val chosen = native.groupBy { it.name.replace(abi(it.name)!!, "") }.values.mapNotNull { group -> abis.firstNotNullOfOrNull { a -> group.firstOrNull { abi(it.name) == a } } }
        return if (chosen.isEmpty()) null else common + chosen
    }

    companion object {
        val extensions = listOf("xapk", "apkm", "apks")
        private val known = listOf("arm64_v8a", "armeabi_v7a", "armeabi", "x86_64", "x86", "mips64", "mips")
        private fun abi(name: String): String? = if ("config" !in name.lowercase()) null else known.firstOrNull { Regex("(^|[._-])$it([._-]|$)").containsMatchIn(name) }
        private val obb = Regex("^Android/obb/([^/]+)/([^/]+)$")

        /** [maxBytes]: lo que pueden ocupar todas las partes ya abiertas. */
        fun read(bytes: ByteArray, maxBytes: Long): AppBundle {
            fun no(why: String): Nothing = throw AdbUnavailableException(why)
            val all = try { Zip.entries(bytes) } catch (e: AndroidImportException) { no("No es un paquete de aplicación válido") } catch (e: IndexOutOfBoundsException) { no("No es un paquete de aplicación válido") }
            if (all.any { it.name == "toc.pb" }) no("Es un paquete de desarrollo (bundletool) con versiones repetidas. Usa un XAPK, APKM o APK.")
            val apks = all.filter { it.name.endsWith(".apk", true) }
            if (apks.isEmpty()) no("Dentro no hay ninguna aplicación. Algunos APKM antiguos van cifrados y no se pueden abrir.")
            if (apks.size > maxParts || apks.map { it.name.substringAfterLast('/') }.toSet().size != apks.size) no("El paquete trae partes repetidas o demasiadas")
            val extra = all.mapNotNull { e -> obb.find(e.name)?.let { m -> Triple(m.groupValues[1], m.groupValues[2], e) } }
            val pkg = extra.map { it.first }.distinct().let { if (it.size > 1) no("El paquete trae datos de varias aplicaciones") else it.firstOrNull() }
            if (pkg != null && !PackageName.isValid(pkg) || extra.any { TvPath.nameProblem(it.second) != null }) no("El paquete trae nombres de archivo no válidos")
            val used = apks + extra.map { it.third }
            if (used.any { it.size < 0 } || used.sumOf { it.size.toLong() } > maxBytes) no("Es demasiado grande (máximo ${maxBytes / (1024 * 1024)} MB ya abierto)")
            return AppBundle(apks.map { BundlePart(bytes, it) }, extra.map { it.second to BundlePart(bytes, it.third) }, pkg)
        }

        private const val maxParts = 60
    }
}

/** Instala una aplicación en varias partes: todas o ninguna. @return null si ha ido bien, o el problema. */
internal class BundleInstaller(private val a: AdbClient, private val seconds: Int, private val progress: (Long) -> Unit) {
    suspend fun install(b: AppBundle): String? {
        val abis = AdbParsers.getprop(a.shell(AdbCommands.getprop()).output)["ro.product.cpu.abilist"].orEmpty().split(',').map { it.trim().replace('-', '_') }.filter { it.isNotEmpty() }
        val parts = b.forDevice(abis) ?: return "Este paquete no trae la versión para el procesador del TV"
        val session = created.find(a.shell(TvCommands.installCreate()).output)?.groupValues?.get(1)?.toIntOrNull() ?: return "El TV no admite aplicaciones en varias partes"
        var committed = false
        var sent = 0L
        try {
            parts.forEachIndexed { i, p ->
                val bytes = try { p.bytes() } catch (e: AndroidImportException) { return "Una parte está dañada: ${p.name}" } catch (e: IndexOutOfBoundsException) { return "Una parte está dañada: ${p.name}" }
                try {
                    a.push(bytes, TvCommands.partPath(i), seconds) { n -> progress(sent + n) }?.let { return "El TV no ha aceptado ${p.name}: $it" }
                    val w = a.shell(TvCommands.installWrite(session, i, bytes.size), TvExtras.longMs)
                    if ("Success" !in w.output) return "El TV no ha aceptado ${p.name}: ${w.output.trim().take(120)}"
                } finally { if (a.isOpen) a.shell(TvCommands.removePart(i)) }
                sent += bytes.size
            }
            val r = a.shell(TvCommands.installCommit(session), TvExtras.longMs)
            committed = "Success" in r.output
            if (!committed) return "El TV ha rechazado la instalación: ${r.output.trim().take(160)}"
        } finally { if (!committed && a.isOpen) runCatching { a.shell(TvCommands.installAbandon(session)) } }
        return b.pkg?.let { data(b, it, sent) }
    }

    /** Los datos grandes de los juegos (OBB), a la carpeta propia de esa aplicación. */
    private suspend fun data(b: AppBundle, pkg: String, before: Long): String? {
        var sent = before
        for ((name, part) in b.data) {
            val bytes = try { part.bytes() } catch (e: AndroidImportException) { return "Instalada, pero sus datos ($name) están dañados" }
            a.push(bytes, TvPath.require("/sdcard/Android/obb/$pkg/$name"), seconds) { n -> progress(sent + n) }?.let { return "Instalada, pero el TV no ha dejado copiar sus datos ($name): $it" }
            sent += bytes.size
        }
        return null
    }

    private companion object { val created = Regex("Success: created install session \\[(\\d+)]") }
}
