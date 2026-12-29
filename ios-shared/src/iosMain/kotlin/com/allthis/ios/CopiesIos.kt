package com.allthis.ios.data

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.BooleanVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import platform.AVFAudio.AVAudioPlayer
import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.NSFileCoordinator
import platform.Foundation.NSFileHandle
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileModificationDate
import platform.Foundation.NSFileProtectionComplete
import platform.Foundation.NSFileProtectionKey
import platform.Foundation.NSFileSize
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSNumber
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSThread
import platform.Foundation.NSURL
import platform.Foundation.NSURLContentModificationDateKey
import platform.Foundation.NSURLFileSizeKey
import platform.Foundation.base64EncodedStringWithOptions
import platform.Foundation.create
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.writeToURL
import platform.Foundation.fileHandleForWritingAtPath
import platform.Foundation.timeIntervalSince1970
import platform.Foundation.writeData
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationProtectedDataDidBecomeAvailable
import platform.UIKit.UIApplicationProtectedDataWillBecomeUnavailable
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UniformTypeIdentifiers.UTTypeFolder
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_global_queue
import platform.darwin.dispatch_get_main_queue
import kotlin.concurrent.Volatile

// Copias por bloques, carpeta elegida, lo recibido de otras apps y comprobar audios (10-dic, plan 3.4). Fuentes en
// docs/IOS_DOCUMENTS_REVIEW.md («Plan completo (10-dic)»): Apple «Providing access to directories», NSFileCoordinator,
// trashItemAtURL, beginBackgroundTask, isProtectedDataAvailable; LiveContainer DocumentPicker.m y ShareModels.swift.

@OptIn(ExperimentalForeignApi::class)
actual object BackupDisk {
    private val fm get() = NSFileManager.defaultManager

    /**
     * `isProtectedDataAvailable` es de UIKit (hilo principal): se lee allí y se guarda para los hilos de fondo. Para que la copia (en
     * un hilo de fondo) se entere de que el iPhone se bloquea **a mitad**, el valor guardado también cambia con los avisos de UIKit
     * `protectedDataWillBecomeUnavailable` (unos 10 s antes de cerrar los archivos protegidos) y `protectedDataDidBecomeAvailable`,
     * que llegan al hilo principal (revisión del 10-dic: antes solo se actualizaba al llamarlo desde el hilo principal).
     */
    @Volatile private var lastProtected = true
    @Volatile private var observing = false

    private fun observe() {
        if (observing) return
        observing = true
        val center = NSNotificationCenter.defaultCenter
        center.addObserverForName(UIApplicationProtectedDataWillBecomeUnavailable, `object` = null, queue = NSOperationQueue.mainQueue) { _ -> lastProtected = false }
        center.addObserverForName(UIApplicationProtectedDataDidBecomeAvailable, `object` = null, queue = NSOperationQueue.mainQueue) { _ -> lastProtected = true }
    }

    actual fun protectedDataAvailable(): Boolean {
        if (NSThread.isMainThread) {
            observe()
            lastProtected = UIApplication.sharedApplication.isProtectedDataAvailable()
        } else if (!observing) {
            dispatch_async(dispatch_get_main_queue()) { observe() }
        }
        return lastProtected
    }

    actual fun startFile(path: String): Boolean {
        fm.createDirectoryAtPath(path.substringBeforeLast('/'), withIntermediateDirectories = true, attributes = null, error = null)
        // Protección completa: con el iPhone bloqueado no se puede leer (ni escribir: la copia se para y se borra el .partial).
        return fm.createFileAtPath(path, contents = null, attributes = mapOf(NSFileProtectionKey to NSFileProtectionComplete))
    }

    actual fun append(path: String, bytes: ByteArray): Boolean {
        val h = NSFileHandle.fileHandleForWritingAtPath(path) ?: return false
        // Las variantes con «error:» (iOS 13+) no lanzan una excepción de Objective-C si el disco se llena.
        val ok = h.seekToEndReturningOffset(null, null) && h.writeData(bytes.toNSData(), null)
        h.closeAndReturnError(null)
        return ok
    }

    actual fun replace(from: String, to: String): Boolean {
        if (!fm.fileExistsAtPath(from)) return false
        if (!fm.fileExistsAtPath(to)) {
            fm.createDirectoryAtPath(to.substringBeforeLast('/'), withIntermediateDirectories = true, attributes = null, error = null)
            return fm.moveItemAtPath(from, toPath = to, error = null)
        }
        return fm.replaceItemAtURL(NSURL.fileURLWithPath(to), withItemAtURL = NSURL.fileURLWithPath(from), backupItemName = null, options = 0u,
            resultingItemURL = null, error = null)
    }

    actual fun copy(from: String, to: String): Boolean {
        if (fm.fileExistsAtPath(to)) return false
        fm.createDirectoryAtPath(to.substringBeforeLast('/'), withIntermediateDirectories = true, attributes = null, error = null)
        val ok = fm.copyItemAtPath(from, toPath = to, error = null)
        if (ok) fm.setAttributes(mapOf(NSFileProtectionKey to NSFileProtectionComplete), ofItemAtPath = to, error = null)
        return ok
    }

    actual fun link(from: String, to: String): Boolean {
        if (fm.fileExistsAtPath(to) || !fm.fileExistsAtPath(from)) return false
        fm.createDirectoryAtPath(to.substringBeforeLast('/'), withIntermediateDirectories = true, attributes = null, error = null)
        // Enlace duro (APFS): mismo archivo, sin ocupar más. Si no se puede, una copia con la misma protección.
        return fm.linkItemAtPath(from, toPath = to, error = null) || copy(from, to)
    }

}

/** Un rato más de iOS para terminar lo que esté a medias. */
actual object ExtraTime {
    actual fun begin(): Long {
        // Apple: se puede llamar desde cualquier hilo. Si iOS avisa de que se acaba el tiempo, se cierra la tarea (una copia de seguridad
        // a medias falla al escribir con el iPhone bloqueado y su .partial se borra).
        var id = 0uL
        id = UIApplication.sharedApplication.beginBackgroundTaskWithName("AllThis") {
            UIApplication.sharedApplication.endBackgroundTask(id)
        }
        return id.toLong()
    }

    actual fun end(id: Long) {
        if (id > 0) UIApplication.sharedApplication.endBackgroundTask(id.toULong())
    }
}

/** Carpeta elegida y su marcador (de este iPhone; archivo local, no va en las copias). */
@Serializable
private data class FolderBookmark(val name: String, val bookmark: String)

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
actual object BackupFolder {
    private const val FILE = "copia-carpeta.json"
    private val fm get() = NSFileManager.defaultManager
    private val json = Json { ignoreUnknownKeys = true }
    private var delegate: FolderPickerDelegate? = null

    private fun saved(): FolderBookmark? =
        runCatching { LocalFiles.read(FILE)?.takeIf { it.isNotBlank() }?.let { json.decodeFromString(FolderBookmark.serializer(), it) } }.getOrNull()

    private fun save(name: String, url: NSURL): Boolean {
        // En iOS el marcador va sin «withSecurityScope» (eso es de macOS): Apple, «Providing access to directories».
        val data = url.bookmarkDataWithOptions(0u, includingResourceValuesForKeys = null, relativeToURL = null, error = null) ?: return false
        val b64 = data.base64EncodedStringWithOptions(0u)
        return runCatching { LocalFiles.write(FILE, json.encodeToString(FolderBookmark.serializer(), FolderBookmark(name, b64))) }.isSuccess
    }

    /** La carpeta del marcador (regenerándolo si está caducado), con acceso abierto mientras dura [block]. */
    private fun <T> withFolder(onMissing: T, block: (NSURL) -> T): T {
        val s = saved() ?: return onMissing
        val data = NSData.create(base64EncodedString = s.bookmark, options = 0u) ?: return onMissing
        val url = memScoped {
            val stale = alloc<BooleanVar>()
            val u = NSURL.URLByResolvingBookmarkData(data, options = 0u, relativeToURL = null, bookmarkDataIsStale = stale.ptr, error = null)
            if (u != null && stale.value) {
                // Caducado (se movió o renombró la carpeta): se vuelve a crear con la ruta nueva.
                val scoped = u.startAccessingSecurityScopedResource()
                save(u.lastPathComponent ?: s.name, u)
                if (scoped) u.stopAccessingSecurityScopedResource()
                TechLog.event("copia", "marcador-renovado")
            }
            u
        } ?: return onMissing
        // LiveContainer fuerza este valor a true: no se usa para decidir nada, solo se cierra si se abrió.
        val scoped = url.startAccessingSecurityScopedResource()
        try { return block(url) } finally { if (scoped) url.stopAccessingSecurityScopedResource() }
    }

    actual fun pick(onResult: (String?, String?) -> Unit) {
        val picker = UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeFolder), asCopy = false)
        val d = FolderPickerDelegate { url ->
            delegate = null
            if (url == null) return@FolderPickerDelegate onResult(null, null)
            val scoped = url.startAccessingSecurityScopedResource()
            try {
                val path = url.path.orEmpty()
                val isDir = memScoped { val b = alloc<BooleanVar>(); fm.fileExistsAtPath(path, isDirectory = b.ptr) && b.value }
                BackupFolderRules.problem(path, isDir)?.let { return@FolderPickerDelegate onResult(null, it) }
                // Escritura de prueba: se crea y se quita un archivo propio para saber que se puede escribir.
                val probe = url.URLByAppendingPathComponent(".allthis-prueba")!!
                var wrote = false
                NSFileCoordinator(filePresenter = null).coordinateWritingItemAtURL(url, options = 0u, error = null) { u ->
                    val target = (u ?: url).URLByAppendingPathComponent(".allthis-prueba")!!
                    wrote = "AllThis".encodeToByteArray().toNSData().writeToURL(target, atomically = true)
                    if (wrote) fm.removeItemAtURL(target, error = null)
                }
                if (!wrote) { fm.removeItemAtURL(probe, error = null); return@FolderPickerDelegate onResult(null, "AllThis no puede escribir en esa carpeta. Elige otra (por ejemplo, en iCloud Drive o «En mi iPhone»).") }
                val name = url.lastPathComponent ?: "Carpeta"
                if (!save(name, url)) return@FolderPickerDelegate onResult(null, "No se pudo recordar la carpeta. Vuelve a elegirla.")
                TechLog.event("copia", "carpeta-elegida")
                onResult(name, null)
            } finally { if (scoped) url.stopAccessingSecurityScopedResource() }
        }
        delegate = d
        picker.delegate = d
        BackupFiles.top()?.presentViewController(picker, animated = true, completion = null)
    }

    actual fun chosenName(): String? = saved()?.name

    actual fun list(): FolderListing = withFolder(FolderListing(null, "No se encuentra la carpeta elegida. Vuelve a elegirla.")) { folder ->
        var out: List<FolderEntry>? = null
        NSFileCoordinator(filePresenter = null).coordinateReadingItemAtURL(folder, options = 0u, error = null) { u ->
            val items = fm.contentsOfDirectoryAtURL(u ?: folder, includingPropertiesForKeys = listOf(NSURLFileSizeKey, NSURLContentModificationDateKey), options = 0u, error = null)
            out = items?.mapNotNull { it as? NSURL }?.map { f ->
                val v = f.resourceValuesForKeys(listOf(NSURLFileSizeKey, NSURLContentModificationDateKey), error = null)
                FolderEntry(f.lastPathComponent.orEmpty(), (v?.get(NSURLFileSizeKey) as? NSNumber)?.longLongValue ?: 0L,
                    (((v?.get(NSURLContentModificationDateKey) as? NSDate)?.timeIntervalSince1970 ?: 0.0) * 1000).toLong())
            }
        }
        if (out == null) FolderListing(null, "No se puede leer la carpeta elegida (¿se borró o se quitó el permiso?). Vuelve a elegirla.") else FolderListing(out, null)
    }

    actual fun put(source: String, name: String, at: Long): String? = withFolder<String?>("No hay carpeta elegida.") { folder ->
        var problem: String? = "No se pudo escribir en la carpeta."
        // Una sola operación coordinada sobre la carpeta: se escribe «nombre.partial» y después se renombra (iCloud nunca ve una copia a medias).
        NSFileCoordinator(filePresenter = null).coordinateWritingItemAtURL(folder, options = 0u, error = null) { u ->
            val dir = u ?: folder
            val partial = dir.URLByAppendingPathComponent("$name.partial")!!
            val final = dir.URLByAppendingPathComponent(name)!!
            if (fm.fileExistsAtPath(final.path!!)) { problem = "Ya hay una copia con ese nombre en la carpeta."; return@coordinateWritingItemAtURL }
            // Un «.partial» que quedó de un intento anterior es nuestro: se sustituye.
            if (fm.fileExistsAtPath(partial.path!!)) fm.removeItemAtURL(partial, error = null)
            if (!fm.copyItemAtURL(NSURL.fileURLWithPath(source), toURL = partial, error = null)) { problem = "No se pudo escribir en la carpeta (¿falta espacio?)."; return@coordinateWritingItemAtURL }
            if (!fm.moveItemAtURL(partial, toURL = final, error = null)) { fm.removeItemAtURL(partial, error = null); problem = "No se pudo terminar la copia en la carpeta."; return@coordinateWritingItemAtURL }
            // La fecha del archivo es la de la copia (con ella se ordenan las versiones; el nombre lleva la hora local).
            fm.setAttributes(mapOf(NSFileModificationDate to NSDate.dateWithTimeIntervalSince1970(at / 1000.0)), ofItemAtPath = final.path!!, error = null)
            problem = null
        }
        problem
    }

    actual fun fetch(name: String, dest: String): String? = withFolder<String?>("No hay carpeta elegida.") { folder ->
        val file = folder.URLByAppendingPathComponent(name)!!
        var ok = false
        fm.createDirectoryAtPath(dest.substringBeforeLast('/'), withIntermediateDirectories = true, attributes = null, error = null)
        if (fm.fileExistsAtPath(dest)) fm.removeItemAtPath(dest, error = null)
        // La lectura coordinada descarga de iCloud la copia si aún no está en el iPhone.
        NSFileCoordinator(filePresenter = null).coordinateReadingItemAtURL(file, options = 0u, error = null) { u ->
            ok = fm.copyItemAtURL(u ?: file, toURL = NSURL.fileURLWithPath(dest), error = null)
        }
        if (ok) null else "No se pudo leer esa copia de la carpeta."
    }

    actual fun trash(name: String): String? = withFolder<String?>("No hay carpeta elegida.") { folder ->
        val file = folder.URLByAppendingPathComponent(name)!!
        var ok = false
        NSFileCoordinator(filePresenter = null).coordinateWritingItemAtURL(file, options = platform.Foundation.NSFileCoordinatorWritingForMoving, error = null) { u ->
            // A la papelera (trashItemAtURL), nunca removeItem. Si no se puede, el archivo se queda.
            ok = fm.trashItemAtURL(u ?: file, resultingItemURL = null, error = null)
        }
        if (ok) null else "No se pudo mandar a la papelera."
    }

    actual fun forget() { runCatching { LocalFiles.write(FILE, "") } }
}

/** Delegado del selector de carpetas. Una clase (no un object): Kotlin/Native no admite objects que heredan de NSObject. */
private class FolderPickerDelegate(private val done: (NSURL?) -> Unit) : NSObject(), UIDocumentPickerDelegateProtocol {
    override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) = done(didPickDocumentsAtURLs.firstOrNull() as? NSURL)
    override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) = done(null)
}

@OptIn(ExperimentalForeignApi::class)
actual object SharedFiles {
    actual fun copyIn(url: String, destDir: String, maxBytes: Long, onResult: (ReceivedFile?, String?) -> Unit) {
        dispatch_async(dispatch_get_global_queue(0L, 0u)) {
            val (file, err) = copyNow(url, destDir, maxBytes)
            dispatch_async(dispatch_get_main_queue()) { onResult(file, err) }
        }
    }

    private fun copyNow(url: String, destDir: String, maxBytes: Long): Pair<ReceivedFile?, String?> {
        val fm = NSFileManager.defaultManager
        val u = NSURL.URLWithString(url)?.takeIf { it.isFileURL() } ?: return null to "El archivo recibido no es válido."
        val name = u.lastPathComponent ?: "archivo"
        // LiveContainer fuerza este valor a true: no se usa para decidir; solo se cierra si se abrió.
        val scoped = u.startAccessingSecurityScopedResource()
        try {
            var result: Pair<ReceivedFile?, String?> = null to "No se pudo leer el archivo recibido. Si viene de Mail o WhatsApp, guárdalo antes en Archivos y compártelo desde allí."
            NSFileCoordinator(filePresenter = null).coordinateReadingItemAtURL(u, options = 0u, error = null) { r ->
                val src = r ?: u
                val size = (fm.attributesOfItemAtPath(src.path.orEmpty(), error = null)?.get(NSFileSize) as? NSNumber)?.longLongValue
                when {
                    size == null -> Unit
                    size <= 0L -> result = null to "El archivo recibido está vacío."
                    size > maxBytes -> result = null to "El archivo es demasiado grande para recibirlo así (más de ${maxBytes / (1024 * 1024)} MB)."
                    else -> {
                        val dest = SharedIntake.target(destDir, name)
                        fm.createDirectoryAtPath(destDir, withIntermediateDirectories = true, attributes = null, error = null)
                        if (fm.copyItemAtURL(src, toURL = NSURL.fileURLWithPath(dest), error = null)) {
                            fm.setAttributes(mapOf(NSFileProtectionKey to NSFileProtectionComplete), ofItemAtPath = dest, error = null)
                            result = ReceivedFile(dest, SharedIntake.safeName(name), size) to null
                        }
                    }
                }
            }
            // La copia que deja iOS en el Inbox de AllThis («Abrir con…», instalada directamente) es nuestra: ya está en Recibido.
            // Solo esa: un archivo de otra app (también el Inbox de otra app o de LiveContainer) nunca se borra.
            val src = u.URLByResolvingSymlinksInPath?.path ?: u.path ?: ""
            if (result.first != null && SharedIntake.isOwnInbox(src, AppDisk.documents())) fm.removeItemAtURL(u, error = null)
            return result
        } finally { if (scoped) u.stopAccessingSecurityScopedResource() }
    }
}

@OptIn(ExperimentalForeignApi::class)
actual object AudioProbe {
    actual fun duration(absPath: String): Double? {
        // Con un archivo vacío o dañado iOS no crea el reproductor, y según la versión del puente eso puede lanzar un error.
        return runCatching { AVAudioPlayer(contentsOfURL = NSURL.fileURLWithPath(absPath), error = null).duration }.getOrNull()?.takeIf { it > 0.0 }
    }
}
