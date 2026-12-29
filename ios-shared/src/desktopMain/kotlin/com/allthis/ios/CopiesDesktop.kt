package com.allthis.ios.data

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

// Dobles deterministas de la copia por bloques, la carpeta elegida, lo recibido y los audios (10-dic, plan 3.4). Archivos de verdad
// en carpetas temporales de las pruebas; lo que en el iPhone decide iOS (bloqueo, papelera, reproducir) lo fijan las pruebas.

actual object BackupDisk {
    /** Pruebas: el iPhone «se bloquea» tras escribir tantos trozos (null = nunca). */
    var lockAfterAppends: Int? = null
    var protected = true
    var appends = 0

    actual fun protectedDataAvailable(): Boolean = protected
    actual fun startFile(path: String): Boolean = runCatching { File(path).apply { parentFile?.mkdirs() }.writeBytes(ByteArray(0)); true }.getOrDefault(false)
    actual fun append(path: String, bytes: ByteArray): Boolean {
        appends++
        lockAfterAppends?.let { if (appends > it) { protected = false; return false } }
        return runCatching { File(path).appendBytes(bytes); true }.getOrDefault(false)
    }
    actual fun replace(from: String, to: String): Boolean = runCatching {
        File(to).parentFile?.mkdirs()
        Files.move(File(from).toPath(), File(to).toPath(), StandardCopyOption.REPLACE_EXISTING); true
    }.getOrDefault(false)
    actual fun copy(from: String, to: String): Boolean {
        val d = File(to)
        if (d.exists()) return false
        return runCatching { d.parentFile?.mkdirs(); File(from).copyTo(d); true }.getOrDefault(false)
    }
    actual fun link(from: String, to: String): Boolean {
        val d = File(to)
        if (d.exists() || !File(from).isFile) return false
        d.parentFile?.mkdirs()
        return runCatching { Files.createLink(d.toPath(), File(from).toPath()); true }.getOrElse { copy(from, to) }
    }
    fun reset() { lockAfterAppends = null; protected = true; appends = 0; ExtraTime.total = 0; ExtraTime.open = 0 }
}

/** En las pruebas, cuántos se han pedido y cuántos siguen abiertos. */
actual object ExtraTime {
    var total = 0; var open = 0
    actual fun begin(): Long { total++; open++; return total.toLong() }
    actual fun end(id: Long) { open-- }
}

actual object BackupFolder {
    /** Pruebas: la carpeta que «elige» la persona (null = cancela) o el error del selector. */
    var toPick: File? = null
    var pickError: String? = null
    var chosen: File? = null
    /** Pruebas: la papelera falla (como en algunas carpetas de proveedores). */
    var trashFails = false
    val trashed = mutableListOf<String>()

    actual fun pick(onResult: (String?, String?) -> Unit) {
        pickError?.let { return onResult(null, it) }
        val f = toPick ?: return onResult(null, null)
        BackupFolderRules.problem(f.path.replace('\\', '/'), f.isDirectory)?.let { return onResult(null, it) }
        chosen = f
        onResult(f.name, null)
    }
    actual fun chosenName(): String? = chosen?.name
    actual fun list(): FolderListing {
        val d = chosen ?: return FolderListing(null, "No hay carpeta elegida.")
        return FolderListing(d.listFiles().orEmpty().filter { it.isFile }.map { FolderEntry(it.name, it.length(), it.lastModified()) }, null)
    }
    actual fun put(source: String, name: String, at: Long): String? {
        val d = chosen ?: return "No hay carpeta elegida."
        val final = File(d, name)
        if (final.exists()) return "Ya hay una copia con ese nombre en la carpeta."
        val partial = File(d, "$name.partial")
        return runCatching { File(source).copyTo(partial, overwrite = true); check(partial.renameTo(final)); final.setLastModified(at); null }.getOrElse { "No se pudo escribir en la carpeta." }
    }
    /** Pruebas: retiene la copia que se trae de la carpeta (se llama en el hilo que copia). */
    var beforeFetch: (() -> Unit)? = null
    actual fun fetch(name: String, dest: String): String? {
        beforeFetch?.invoke()
        val d = chosen ?: return "No hay carpeta elegida."
        return runCatching { File(d, name).copyTo(File(dest).apply { parentFile?.mkdirs() }, overwrite = true); null }.getOrElse { "No se pudo leer esa copia de la carpeta." }
    }
    actual fun trash(name: String): String? {
        val d = chosen ?: return "No hay carpeta elegida."
        if (trashFails) return "No se pudo mandar a la papelera."
        // «Papelera»: se mueve a una carpeta aparte, como hace iOS; nunca se borra.
        val bin = File(d.parentFile, d.name + "-papelera").apply { mkdirs() }
        return if (File(d, name).renameTo(File(bin, name))) { trashed += name; null } else "No se pudo mandar a la papelera."
    }
    actual fun forget() { chosen = null }
    fun reset() { toPick = null; pickError = null; chosen = null; trashFails = false; trashed.clear() }
}

actual object SharedFiles {
    actual fun copyIn(url: String, destDir: String, maxBytes: Long, onResult: (ReceivedFile?, String?) -> Unit) {
        val src = runCatching { File(java.net.URI(url)) }.getOrNull()
        if (src == null || !src.isFile) return onResult(null, "No se pudo leer el archivo recibido. Si viene de Mail o WhatsApp, guárdalo antes en Archivos y compártelo desde allí.")
        if (src.length() == 0L) return onResult(null, "El archivo recibido está vacío.")
        if (src.length() > maxBytes) return onResult(null, "El archivo es demasiado grande para recibirlo así (más de ${maxBytes / (1024 * 1024)} MB).")
        val dest = File(SharedIntake.target(destDir, src.name)).apply { parentFile?.mkdirs() }
        src.copyTo(dest)
        // Como en el iPhone: solo se quita la copia que iOS dejó en el Inbox de AllThis.
        if (SharedIntake.isOwnInbox(src.path, AppDisk.documents())) src.delete()
        onResult(ReceivedFile(dest.path.replace('\\', '/'), SharedIntake.safeName(src.name), src.length()), null)
    }
}

actual object AudioProbe {
    /** Pruebas: duración por nombre de archivo (sin extensión); si no está, los que empiezan por «AUDIO» duran 12 s. */
    val durations = mutableMapOf<String, Double>()
    actual fun duration(absPath: String): Double? {
        val f = File(absPath)
        if (!f.isFile) return null
        durations[f.nameWithoutExtension]?.let { return it }
        val head = f.readBytes().take(5).toByteArray().decodeToString()
        return if (head == "AUDIO") 12.0 else null
    }
}
