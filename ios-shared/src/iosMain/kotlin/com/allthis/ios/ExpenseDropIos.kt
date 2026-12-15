package com.allthis.ios.data

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSBundle
import platform.Foundation.NSDate
import platform.Foundation.NSFileCreationDate
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileModificationDate
import platform.Foundation.NSFileProtectionCompleteUntilFirstUserAuthentication
import platform.Foundation.NSFileProtectionKey
import platform.Foundation.NSString
import platform.Foundation.NSURL
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDomainMask
import platform.Foundation.stringWithContentsOfFile
import platform.Foundation.timeIntervalSince1970
import platform.Foundation.writeToFile
import platform.UIKit.UIActivityViewController

/**
 * Carpeta «Application Support/BuzonGastos», la misma en la que escribe la acción de Atajos «Registrar gasto en AllThis»
 * (`iosApp/AllThis/ExpenseIntent.swift`, `BuzonGastos.carpeta()`). Cada gasto es un archivo `gasto-<ms>-<uuid>.json`; al
 * tratarlo se vacía y se renombra a `.hecho` (lo ilegible, a `.error`, sin vaciar). De los `.hecho` vacíos se guardan los últimos
 * 200 (no llevan ningún dato). Dentro de LiveContainer la acción no existe y no hay archivos.
 */
@OptIn(ExperimentalForeignApi::class)
actual object ExpenseDrop {
    private const val FOLDER = "BuzonGastos"
    private const val NOTIFY_FLAG = "avisar-gasto"
    private const val SCRUBBED = """{"v":1,"tratado":"1"}"""
    private val fm get() = NSFileManager.defaultManager

    private fun dir(create: Boolean): String? {
        val base = (fm.URLsForDirectory(NSApplicationSupportDirectory, NSUserDomainMask).firstOrNull() as? NSURL)?.path ?: return null
        val d = "$base/$FOLDER"
        if (create && !fm.fileExistsAtPath(d)) {
            fm.createDirectoryAtPath(d, withIntermediateDirectories = true,
                attributes = mapOf<Any?, Any?>(NSFileProtectionKey to NSFileProtectionCompleteUntilFirstUserAuthentication), error = null)
        }
        return d
    }

    actual fun pending(): List<DropFile> {
        val d = dir(create = false) ?: return emptyList()
        if (!fm.fileExistsAtPath(d)) return emptyList()
        val names = fm.contentsOfDirectoryAtPath(d, error = null)?.mapNotNull { it as? String } ?: return emptyList()
        val out = ArrayList<DropFile>()
        // Sin cortar en los 200 primeros: los de una fuente apagada se conservan y tapaban los nuevos. El tope es solo por seguridad.
        for (n in names.filter { it.endsWith(".json") }.sorted().takeLast(5_000)) {
            val p = "$d/$n"
            val text = NSString.stringWithContentsOfFile(p, NSUTF8StringEncoding, null) ?: continue
            val a = fm.attributesOfItemAtPath(p, error = null)
            val date = (a?.get(NSFileCreationDate) as? NSDate) ?: (a?.get(NSFileModificationDate) as? NSDate)
            val ms = ((date?.timeIntervalSince1970 ?: 0.0) * 1000).toLong()
            // Un archivo enorme no es de la acción: se trata como ilegible (se aparta, no se borra).
            out += DropFile(n, if (text.length > 20_000) "" else text, ms)
        }
        return out.sortedBy { it.createdAt }
    }

    @Suppress("CAST_NEVER_SUCCEEDS")
    private fun write(path: String, text: String): Boolean = (text as NSString).writeToFile(path, atomically = true, encoding = NSUTF8StringEncoding, error = null)

    private fun read(path: String): String? = NSString.stringWithContentsOfFile(path, NSUTF8StringEncoding, null)

    actual fun finish(name: String, ok: Boolean, scrub: Boolean): String? {
        val d = dir(create = false) ?: return "No está la carpeta."
        if (name.contains('/') || !name.endsWith(".json")) return "Nombre no válido."
        val from = "$d/$name"
        val to = "$d/" + name.removeSuffix(".json") + if (ok) ".hecho" else ".error"
        if (!fm.fileExistsAtPath(from)) return "Ya no está el archivo."
        if (fm.fileExistsAtPath(to)) return "Ya estaba tratado."
        // Vaciar antes de renombrar: el texto del aviso (importe, comercio o un código) no se queda en el disco.
        val emptied = !scrub || write(from, SCRUBBED)
        if (!fm.moveItemAtPath(from, toPath = to, error = null)) return "No se pudo marcar el archivo."
        return if (emptied) null else "No se pudo vaciar el archivo."
    }

    actual fun prune(keep: Int): Int {
        val d = dir(create = false) ?: return 0
        if (!fm.fileExistsAtPath(d)) return 0
        val names = fm.contentsOfDirectoryAtPath(d, error = null)?.mapNotNull { it as? String } ?: return 0
        // «gasto-<ms>-<uuid>.hecho»: por nombre quedan por orden de llegada. Solo se quitan los ya vaciados (sin ningún dato).
        val old = names.filter { it.startsWith("gasto-") && it.endsWith(".hecho") }.sorted().dropLast(keep.coerceAtLeast(0))
        var n = 0
        for (name in old) {
            val p = "$d/$name"
            if (read(p)?.trim() == SCRUBBED && fm.removeItemAtPath(p, error = null)) n++
        }
        return n
    }

    actual fun setNotifyFlag(text: String?) {
        val d = dir(create = text != null) ?: return
        val p = "$d/$NOTIFY_FLAG"
        if (text != null) {
            if (read(p) != text) write(p, text)
        } else if (fm.fileExistsAtPath(p)) {
            // La marca es un ajuste de AllThis (no un dato de la persona): quitarla es apagar el aviso.
            fm.removeItemAtPath(p, error = null)
        }
    }

    actual fun actionMetadata(): Boolean = fm.fileExistsAtPath(NSBundle.mainBundle.bundlePath + "/Metadata.appintents")

    actual fun bundledShortcut(): String? = NSBundle.mainBundle.pathForResource(ExpenseCapture.bundledShortcutName, ofType = "shortcut")

    actual fun shareBundledShortcut(): Boolean {
        val p = bundledShortcut() ?: return false
        val top = BackupFiles.top() ?: return false
        top.presentViewController(UIActivityViewController(activityItems = listOf(NSURL.fileURLWithPath(p)), applicationActivities = null), animated = true, completion = null)
        return true
    }
}
