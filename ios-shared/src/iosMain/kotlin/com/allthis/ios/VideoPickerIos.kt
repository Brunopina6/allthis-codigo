package com.allthis.ios.data

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSFileManager
import platform.Foundation.NSItemProvider
import platform.Foundation.NSProgress
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUUID
import platform.PhotosUI.PHPickerConfiguration
import platform.PhotosUI.PHPickerConfigurationAssetRepresentationModeCurrent
import platform.PhotosUI.PHPickerConfigurationSelectionOrdered
import platform.PhotosUI.PHPickerFilter
import platform.PhotosUI.PHPickerResult
import platform.PhotosUI.PHPickerViewController
import platform.PhotosUI.PHPickerViewControllerDelegateProtocol
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UniformTypeIdentifiers.UTType
import platform.UniformTypeIdentifiers.UTTypeAudio
import platform.UniformTypeIdentifiers.UTTypeMovie
import platform.UniformTypeIdentifiers.conformsToType
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/** PHPicker (iOS 14; en el orden elegido, iOS 15) con la representación actual, para que iOS no convierta el vídeo. PENDIENTE de comprobar en un iPhone. */
@OptIn(ExperimentalForeignApi::class)
internal actual object VideoPicker {
    private var delegate: Delegate? = null; private var files: FileDelegate? = null
    private var progress: NSProgress? = null; private var cancelled = false

    actual fun pick(limit: Int, onStart: (Int) -> Unit, onResult: (List<String>, String?) -> Unit) {
        val top = BackupFiles.top() ?: return onResult(emptyList(), "No se puede abrir el selector ahora. Vuelve a intentarlo.")
        val config = PHPickerConfiguration().apply { filter = PHPickerFilter.videosFilter; selectionLimit = limit.toLong(); selection = PHPickerConfigurationSelectionOrdered; preferredAssetRepresentationMode = PHPickerConfigurationAssetRepresentationModeCurrent }
        cancelled = false
        val d = Delegate(onStart) { l, err -> delegate = null; progress = null; onResult(l, err) }
        delegate = d; top.presentViewController(PHPickerViewController(configuration = config).apply { this.delegate = d }, animated = true, completion = null)
    }

    actual fun cancel() { cancelled = true; progress?.cancel() }

    private fun folder() = NSTemporaryDirectory().trimEnd('/') + "/" + SharedTemp.folderPrefix + "video-" + NSUUID().UUIDString
    /** Lleva [url] a una carpeta de las que la limpieza reconoce. Moverlo no ocupa el doble; si no se deja, se copia. */
    private fun take(url: NSURL): String? = VideoFormats.ofFile(url.lastPathComponent ?: "")?.let { carry(url, "video.$it") }
    private fun carry(url: NSURL, name: String): String? {
        val fm = NSFileManager.defaultManager; val dir = folder(); val to = "$dir/$name"; val target = NSURL.fileURLWithPath(to)
        val ok = fm.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null) && (fm.moveItemAtURL(url, toURL = target, error = null) || fm.copyItemAtURL(url, toURL = target, error = null))
        if (!ok) fm.removeItemAtPath(dir, error = null); return to.takeIf { ok }
    }

    /** La copia que ha hecho iOS al elegirlo en Archivos, cuando no se ha podido recoger: si no, ocuparía sitio hasta que iOS quisiera. */
    private fun drop(url: NSURL) { NSFileManager.defaultManager.removeItemAtURL(url, error = null) }

    private class Delegate(val onStart: (Int) -> Unit, val done: (List<String>, String?) -> Unit) : NSObject(), PHPickerViewControllerDelegateProtocol {
        override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
            picker.dismissViewControllerAnimated(true, completion = null)
            val items = didFinishPicking.mapNotNull { (it as? PHPickerResult)?.itemProvider }; if (items.isEmpty()) return done(emptyList(), null)
            onStart(items.size); bring(items, 0, emptyList(), 0)
        }

        /** Uno detrás de otro: varios a la vez llenarían la memoria y el disco. */
        private fun bring(l: List<NSItemProvider>, i: Int, have: List<String>, bad: Int) {
            if (cancelled) { have.forEach(PhotoExport::discard); return done(emptyList(), null) }
            if (i == l.size) return done(have, if (bad == 0) null else if (bad == 1) "Fotos no ha entregado uno de los vídeos. Si está en iCloud, hace falta conexión." else "Fotos no ha entregado $bad de los vídeos. Si están en iCloud, hace falta conexión.")
            val type = l[i].registeredTypeIdentifiers.mapNotNull { it as? String }.firstOrNull { UTType.typeWithIdentifier(it)?.conformsToType(UTTypeMovie) == true } ?: return bring(l, i + 1, have, bad + 1)
            progress = l[i].loadFileRepresentationForTypeIdentifier(type) { url, _ ->
                // iOS borra su archivo al salir de aquí: se recoge ya.
                val path = url?.let(::take); dispatch_async(dispatch_get_main_queue()) { bring(l, i + 1, if (path == null) have else have + path, if (path == null) bad + 1 else bad) }
            }
        }
    }

    actual fun pickFile(onResult: (List<String>, String?) -> Unit) {
        val top = BackupFiles.top() ?: return onResult(emptyList(), "No se puede abrir Archivos ahora. Vuelve a intentarlo.")
        val d = FileDelegate { urls ->
            files = null; val got = urls.map { u -> take(u) ?: null.also { drop(u) } }; val ok = got.filterNotNull()
            onResult(ok, if (ok.size == urls.size) null else if (urls.size == 1) VideoFormats.NOT_A_VIDEO else "Alguno no es un vídeo que se pueda usar aquí.")
        }
        files = d; top.presentViewController(UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeMovie), asCopy = true).apply { allowsMultipleSelection = true; delegate = d }, animated = true, completion = null)
    }
    actual fun pickSound(onResult: (String?, String?) -> Unit) {
        val top = BackupFiles.top() ?: return onResult(null, "No se puede abrir Archivos ahora. Vuelve a intentarlo.")
        val d = FileDelegate { urls ->
            files = null; val url = urls.firstOrNull(); val name = url?.lastPathComponent
            if (url == null) onResult(null, null) else if (name == null || AudioFormats.ofFile(name) == null) { drop(url); onResult(null, AudioFormats.NOT_AUDIO) }
            else carry(url, name).let { if (it == null) drop(url); onResult(it, if (it == null) "No hay sitio para copiarlo." else null) }
        }
        files = d; top.presentViewController(UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeAudio), asCopy = true).apply { delegate = d }, animated = true, completion = null)
    }
    private class FileDelegate(val done: (List<NSURL>) -> Unit) : NSObject(), UIDocumentPickerDelegateProtocol {
        override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) = done(didPickDocumentsAtURLs.mapNotNull { it as? NSURL })
        override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) = done(emptyList())
    }
}
