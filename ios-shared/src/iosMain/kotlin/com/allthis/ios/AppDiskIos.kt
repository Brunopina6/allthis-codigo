package com.allthis.ios.data

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.autoreleasepool
import kotlinx.cinterop.usePinned
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileHandle
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileModificationDate
import platform.Foundation.NSFileProtectionComplete
import platform.Foundation.NSFileProtectionCompleteUnlessOpen
import platform.Foundation.NSFileProtectionKey
import platform.Foundation.NSFileSize
import platform.Foundation.NSFileSystemFreeSize
import platform.Foundation.NSFileSystemSize
import platform.Foundation.NSFileType
import platform.Foundation.NSFileTypeRegular
import platform.Foundation.NSNumber
import platform.Foundation.NSString
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.NSURLVolumeAvailableCapacityForImportantUsageKey
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDomainMask
import platform.Foundation.closeFile
import platform.Foundation.create
import platform.Foundation.fileHandleForReadingAtPath
import platform.Foundation.precomposedStringWithCanonicalMapping
import platform.Foundation.readDataOfLength
import platform.Foundation.seekToFileOffset
import platform.Foundation.stringWithContentsOfFile
import platform.Foundation.timeIntervalSince1970
import platform.Foundation.writeToFile
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fwrite

/**
 * Con el iPhone bloqueado, [path] no se puede leer. Para lo que crea o elige la persona y solo se usa con la app abierta; las
 * descargas, las notas de voz y los vídeos no la llevan, porque siguen con la pantalla bloqueada.
 */
internal fun lockAway(path: String) = guard(path, NSFileProtectionComplete)

/** Como [lockAway], para lo que se comparte nada más hacerlo: si otra app ya lo estaba leyendo al bloquear, puede terminar. */
internal fun lockAwayUnlessOpen(path: String) = guard(path, NSFileProtectionCompleteUnlessOpen)

@OptIn(ExperimentalForeignApi::class)
private fun guard(path: String, how: String?) {
    val ok = NSFileManager.defaultManager.setAttributes(mapOf(NSFileProtectionKey to how), ofItemAtPath = path, error = null)
    // Sin la ruta: puede llevar el nombre de un documento.
    if (!ok) TechLog.event("datos", "proteccion-no-aplicada", "archivo")
}

@OptIn(ExperimentalForeignApi::class)
actual object AppDisk {
    private val fm get() = NSFileManager.defaultManager
    private fun dir(kind: ULong): String = (fm.URLsForDirectory(kind, NSUserDomainMask).first() as NSURL).path!!

    actual fun documents(): String = dir(NSDocumentDirectory)
    actual fun caches(): String = dir(NSCachesDirectory)
    actual fun temp(): String = NSTemporaryDirectory().trimEnd('/')

    actual fun handOver(path: String) = lockAwayUnlessOpen(path)
    actual fun protect(path: String): Boolean {
        fun now() = fm.attributesOfItemAtPath(path, error = null)?.get(NSFileProtectionKey) as? String == NSFileProtectionComplete
        // Se borró mientras se repasaba: no es un fallo.
        return !fm.fileExistsAtPath(path) || now() || fm.setAttributes(mapOf(NSFileProtectionKey to NSFileProtectionComplete), ofItemAtPath = path, error = null)
    }

    actual fun list(dir: String): List<DiskEntry> {
        val out = ArrayList<DiskEntry>()
        val sub = fm.subpathsOfDirectoryAtPath(dir, error = null) ?: return out
        for (s in sub) {
            val p = "$dir/${s as String}"
            val a = fm.attributesOfItemAtPath(p, error = null) ?: continue
            // Solo archivos normales (ni carpetas ni enlaces simbólicos).
            if (a[NSFileType] != NSFileTypeRegular) continue
            val size = (a[NSFileSize] as? NSNumber)?.longLongValue ?: 0L
            val mod = ((a[NSFileModificationDate] as? NSDate)?.timeIntervalSince1970 ?: 0.0) * 1000
            out += DiskEntry(p, size, mod.toLong())
        }
        return out
    }

    // Con su propio pool: al leer muchas fotos seguidas, los datos de cada una se sueltan al terminarla.
    actual fun read(path: String, offset: Long, max: Int): ByteArray? = autoreleasepool {
        val h = NSFileHandle.fileHandleForReadingAtPath(path)
        if (h == null) null else try {
            h.seekToFileOffset(offset.toULong())
            val d: NSData = h.readDataOfLength(max.toULong())
            d.toByteArray()
        } catch (e: Throwable) { null } finally { h.closeFile() }
    }

    actual fun size(path: String): Long? {
        val a = fm.attributesOfItemAtPath(path, error = null) ?: return null
        if (a[NSFileType] != NSFileTypeRegular) return null
        return (a[NSFileSize] as? NSNumber)?.longLongValue
    }

    actual fun exists(path: String): Boolean = fm.fileExistsAtPath(path)

    actual fun move(from: String, to: String): Boolean {
        if (!fm.fileExistsAtPath(from) || fm.fileExistsAtPath(to)) return false
        fm.createDirectoryAtPath(to.substringBeforeLast('/'), withIntermediateDirectories = true, attributes = null, error = null)
        return fm.moveItemAtPath(from, toPath = to, error = null)
    }

    actual fun copy(from: String, to: String, locked: Boolean): Boolean {
        if (!fm.fileExistsAtPath(from) || fm.fileExistsAtPath(to)) return false
        fm.createDirectoryAtPath(to.substringBeforeLast('/'), withIntermediateDirectories = true, attributes = null, error = null)
        val ok = fm.copyItemAtPath(from, toPath = to, error = null)
        if (!ok) fm.removeItemAtPath(to, error = null) else if (locked) lockAway(to)
        return ok
    }

    actual fun delete(path: String): Boolean = fm.removeItemAtPath(path, error = null)

    actual fun readText(path: String): String? = NSString.stringWithContentsOfFile(path, NSUTF8StringEncoding, null)

    actual fun writeText(path: String, text: String): Boolean {
        fm.createDirectoryAtPath(path.substringBeforeLast('/'), withIntermediateDirectories = true, attributes = null, error = null)
        @Suppress("CAST_NEVER_SUCCEEDS")
        val ok = (text as NSString).writeToFile(path, atomically = true, encoding = NSUTF8StringEncoding, error = null)
        if (ok) lockAway(path)
        return ok
    }

    actual fun writeBytes(path: String, bytes: ByteArray): Boolean {
        fm.createDirectoryAtPath(path.substringBeforeLast('/'), withIntermediateDirectories = true, attributes = null, error = null)
        val ok = bytes.toNSData().writeToFile(path, atomically = true)
        if (ok) lockAway(path)
        return ok
    }

    actual fun append(path: String, bytes: ByteArray): Boolean {
        if (!fm.fileExistsAtPath(path)) return false
        if (bytes.isEmpty()) return true
        // Con fwrite un disco lleno se nota en lo que devuelve; NSFileHandle.writeData lanzaría una excepción que cierra la app.
        val f = fopen(path, "ab") ?: return false
        val n = bytes.usePinned { fwrite(it.addressOf(0), 1u, bytes.size.toULong(), f) }
        return fclose(f) == 0 && n == bytes.size.toULong()
    }

    // Una NSURL recuerda lo que ya ha leído: cada vez, una nueva. Leída y sin la marca, va en la copia.
    actual fun leftOut(path: String): Boolean? = if (!fm.fileExistsAtPath(path)) null else NSURL.fileURLWithPath(path).resourceValuesForKeys(listOf(NSURLIsExcludedFromBackupKey), error = null)?.let { (it[NSURLIsExcludedFromBackupKey] as? NSNumber)?.boolValue ?: false }
    actual fun leaveOut(path: String, out: Boolean): Boolean = fm.fileExistsAtPath(path) && NSURL.fileURLWithPath(path).setResourceValue(NSNumber(bool = out), forKey = NSURLIsExcludedFromBackupKey, error = null) && leftOut(path) == out

    @Suppress("CAST_NEVER_SUCCEEDS")
    actual fun composed(name: String): String = (name as NSString).precomposedStringWithCanonicalMapping

    actual fun space(): DiskSpace? {
        val docs = documents()
        val a = fm.attributesOfFileSystemForPath(docs, error = null) ?: return null
        val total = (a[NSFileSystemSize] as? NSNumber)?.longLongValue ?: return null
        val free = (a[NSFileSystemFreeSize] as? NSNumber)?.longLongValue ?: 0L
        val important = NSURL.fileURLWithPath(docs).resourceValuesForKeys(listOf(NSURLVolumeAvailableCapacityForImportantUsageKey), error = null)
            ?.get(NSURLVolumeAvailableCapacityForImportantUsageKey) as? NSNumber
        return DiskSpace(total, free, important?.longLongValue)
    }
}
