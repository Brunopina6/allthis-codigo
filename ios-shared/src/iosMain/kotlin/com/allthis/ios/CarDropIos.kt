package com.allthis.ios.data

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSBundle
import platform.Foundation.NSISOLatin1StringEncoding
import platform.Foundation.NSDate
import platform.Foundation.NSFileCreationDate
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileModificationDate
import platform.Foundation.NSString
import platform.Foundation.NSURL
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDomainMask
import platform.Foundation.stringWithContentsOfFile
import platform.Foundation.timeIntervalSince1970
import platform.Foundation.writeToFile

/**
 * Carpeta «Application Support/BuzonCoche», la misma en la que escribe la acción de Atajos «Evento del coche en AllThis»
 * (`iosApp/AllThis/AllThisCarIntents.swift`, `BuzonCoche.carpeta()`). Cada evento es un archivo `coche-<ms>-<uuid>.json`; al tratarlo
 * se vacía (la ubicación ya está en el aparcamiento o el trayecto) y se renombra a `.hecho` (lo ilegible, a `.error`, sin vaciar).
 * De los `.hecho` vacíos se guardan los últimos 200. Dentro de LiveContainer la acción no existe y no hay archivos.
 */
@OptIn(ExperimentalForeignApi::class)
actual object CarDrop {
    private const val FOLDER = "BuzonCoche"
    private const val SCRUBBED = """{"v":1,"tratado":"1"}"""
    private val fm get() = NSFileManager.defaultManager

    /** La carpeta (no se crea: la crea la acción la primera vez que escribe). */
    private fun dir(): String? {
        val base = (fm.URLsForDirectory(NSApplicationSupportDirectory, NSUserDomainMask).firstOrNull() as? NSURL)?.path ?: return null
        return "$base/$FOLDER"
    }

    actual fun pending(): List<CarDropFile> {
        val d = dir() ?: return emptyList()
        if (!fm.fileExistsAtPath(d)) return emptyList()
        val names = fm.contentsOfDirectoryAtPath(d, error = null)?.mapNotNull { it as? String } ?: return emptyList()
        val out = ArrayList<CarDropFile>()
        for (n in names.filter { it.endsWith(".json") }.sorted().take(200)) {
            val p = "$d/$n"
            val text = NSString.stringWithContentsOfFile(p, NSUTF8StringEncoding, null) ?: continue
            val a = fm.attributesOfItemAtPath(p, error = null)
            val date = (a?.get(NSFileCreationDate) as? NSDate) ?: (a?.get(NSFileModificationDate) as? NSDate)
            val ms = ((date?.timeIntervalSince1970 ?: 0.0) * 1000).toLong()
            // Un archivo enorme no es de la acción: se trata como ilegible (se aparta, no se borra).
            out += CarDropFile(n, if (text.length > 20_000) "" else text, ms)
        }
        return out.sortedBy { it.createdAt }
    }

    @Suppress("CAST_NEVER_SUCCEEDS")
    private fun write(path: String, text: String): Boolean = (text as NSString).writeToFile(path, atomically = true, encoding = NSUTF8StringEncoding, error = null)

    actual fun finish(name: String, ok: Boolean, scrub: Boolean): String? {
        val d = dir() ?: return "No está la carpeta."
        if (name.contains('/') || !name.endsWith(".json")) return "Nombre no válido."
        val from = "$d/$name"
        val to = "$d/" + name.removeSuffix(".json") + if (ok) ".hecho" else ".error"
        if (!fm.fileExistsAtPath(from)) return "Ya no está el archivo."
        if (fm.fileExistsAtPath(to)) return "Ya estaba tratado."
        // Vaciar antes de renombrar: la ubicación no se queda en el disco.
        val emptied = !scrub || write(from, SCRUBBED)
        if (!fm.moveItemAtPath(from, toPath = to, error = null)) return "No se pudo marcar el archivo."
        // Lo que no se pudo leer se guarda tal cual y puede llevar una ubicación: solo se abre con el iPhone desbloqueado.
        if (!ok) lockAway(to)
        return if (emptied) null else "No se pudo vaciar el archivo."
    }

    actual fun prune(keep: Int): Int {
        val d = dir() ?: return 0
        if (!fm.fileExistsAtPath(d)) return 0
        val names = fm.contentsOfDirectoryAtPath(d, error = null)?.mapNotNull { it as? String } ?: return 0
        // «coche-<ms>-<uuid>.hecho»: por nombre quedan por orden de llegada. Solo se quitan los ya vaciados (sin ningún dato).
        val old = names.filter { it.startsWith("coche-") && it.endsWith(".hecho") }.sorted().dropLast(keep.coerceAtLeast(0))
        var n = 0
        for (name in old) {
            val p = "$d/$name"
            if (NSString.stringWithContentsOfFile(p, NSUTF8StringEncoding, null)?.trim() == SCRUBBED && fm.removeItemAtPath(p, error = null)) n++
        }
        return n
    }

    /**
     * Mira dentro de `AllThis.app/Metadata.appintents` (lo genera Xcode en «Extract App Intents Metadata»; la CI comprueba lo mismo
     * con `grep -r EventoCocheIntent`). Se lee cada archivo como Latin-1, que acepta cualquier byte, y se busca el nombre del tipo.
     * Se calcula una vez: el paquete de la app no cambia mientras corre.
     */
    private val hasCarIntent: Boolean by lazy {
        val meta = NSBundle.mainBundle.bundlePath + "/Metadata.appintents"
        val names = fm.contentsOfDirectoryAtPath(meta, error = null)?.mapNotNull { it as? String } ?: return@lazy false
        names.take(20).any { n ->
            NSString.stringWithContentsOfFile("$meta/$n", NSISOLatin1StringEncoding, null)?.contains("EventoCocheIntent") == true
        }
    }

    actual fun actionMetadata(): Boolean = hasCarIntent
}
