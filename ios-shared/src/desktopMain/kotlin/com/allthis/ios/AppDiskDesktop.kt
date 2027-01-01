package com.allthis.ios.data

import java.io.File
import java.io.RandomAccessFile

/** En el ordenador (pruebas): la carpeta de «allthis.ios.dir» hace de Documentos; Caches y tmp van al lado. */
actual object AppDisk {
    private val base: File get() = File(System.getProperty("allthis.ios.dir") ?: (System.getProperty("java.io.tmpdir") + "/allthis-ios-preview"))
    /** Pruebas: espacio que se devuelve (null = el del disco real). */
    var fakeSpace: DiskSpace? = null

    actual fun documents(): String = base.apply { mkdirs() }.path.replace('\\', '/')
    actual fun caches(): String = File(base.parentFile, base.name + "-Caches").apply { mkdirs() }.path.replace('\\', '/')
    actual fun temp(): String = File(base.parentFile, base.name + "-tmp").apply { mkdirs() }.path.replace('\\', '/')

    /** Pruebas: retiene el listado de una carpeta (se llama en el hilo que lista). */
    var beforeList: ((String) -> Unit)? = null
    actual fun list(dir: String): List<DiskEntry> {
        beforeList?.invoke(dir)
        val d = File(dir)
        if (!d.isDirectory) return emptyList()
        return d.walkTopDown().filter { it.isFile && !java.nio.file.Files.isSymbolicLink(it.toPath()) }
            .map { DiskEntry(it.path.replace('\\', '/'), it.length(), it.lastModified()) }.toList()
    }

    /** Pruebas: retiene la lectura de un archivo grande hasta que la prueba quiera (se llama en el hilo que lee). */
    var beforeRead: ((String) -> Unit)? = null

    actual fun read(path: String, offset: Long, max: Int): ByteArray? = runCatching {
        beforeRead?.invoke(path)
        RandomAccessFile(path, "r").use { f ->
            if (offset >= f.length()) return ByteArray(0)
            f.seek(offset)
            val buf = ByteArray(minOf(max.toLong(), f.length() - offset).toInt())
            f.readFully(buf)
            buf
        }
    }.getOrNull()

    /** Pruebas: los que se han protegido, y los que iOS no deja. */
    val secured = mutableListOf<String>(); var refuse: (String) -> Boolean = { false }
    actual fun protect(path: String): Boolean = !refuse(path) && secured.add(path)

    actual fun size(path: String): Long? = File(path).takeIf { it.isFile }?.length()
    actual fun exists(path: String): Boolean = File(path).exists()

    actual fun move(from: String, to: String): Boolean {
        val src = File(from); val dst = File(to)
        if (!src.exists() || dst.exists()) return false
        dst.parentFile?.mkdirs()
        // Como al borrar: Windows no deja mover un archivo que otro programa está leyendo en ese momento.
        repeat(40) { if (src.renameTo(dst)) return true; if (!src.exists() || dst.exists()) return false; Thread.sleep(5) }
        return false
    }

    actual fun copy(from: String, to: String, locked: Boolean): Boolean = runCatching {
        val src = File(from); val dst = File(to)
        if (!src.isFile || dst.exists()) false else { dst.parentFile?.mkdirs(); src.copyTo(dst); true }
    }.getOrDefault(false)

    /** Windows no deja borrar un archivo mientras alguien lo lee; iOS sí. Se insiste un momento para que las pruebas se parezcan al iPhone. */
    actual fun delete(path: String): Boolean { val f = File(path); repeat(40) { if (f.delete()) return true; if (!f.isFile) return false; Thread.sleep(5) }; return false }
    /** Como en iOS: null si no se puede leer, también si se borra mientras se abre. */
    /** Pruebas: avisa de cada archivo de texto que se lee entero. */
    var onReadText: ((String) -> Unit)? = null
    actual fun readText(path: String): String? = try { onReadText?.invoke(path); File(path).takeIf { it.isFile }?.readText() } catch (_: java.io.IOException) { null }

    actual fun writeText(path: String, text: String): Boolean = writeBytes(path, text.encodeToByteArray())

    actual fun writeBytes(path: String, bytes: ByteArray): Boolean = runCatching {
        val f = File(path); f.parentFile?.mkdirs()
        val tmp = File(f.path + ".tmp"); tmp.writeBytes(bytes)
        if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) } else true
    }.getOrDefault(false)

    /** Pruebas: cuántos trozos más se pueden añadir antes de que el disco falle (null = sin límite). */
    var appendsLeft: Int? = null
    actual fun append(path: String, bytes: ByteArray): Boolean {
        appendsLeft?.let { if (it <= 0) return false; appendsLeft = it - 1 }
        return runCatching { val f = File(path); f.isFile && run { java.io.FileOutputStream(f, true).use { it.write(bytes) }; true } }.getOrDefault(false)
    }

    /** Pruebas: carpetas marcadas, y si «iOS» acepta la marca. */
    val out = mutableSetOf<String>(); var leaves = true
    actual fun leftOut(path: String): Boolean? = if (File(path).exists()) path in out else null
    actual fun leaveOut(path: String, out: Boolean): Boolean { if (!leaves || !File(path).exists()) return false; if (out) this.out += path else this.out -= path; return true }

    actual fun composed(name: String): String = java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFC)

    actual fun handOver(path: String) = Unit
    actual fun space(): DiskSpace? = fakeSpace ?: base.apply { mkdirs() }.let { DiskSpace(it.totalSpace, it.usableSpace, null) }
}
