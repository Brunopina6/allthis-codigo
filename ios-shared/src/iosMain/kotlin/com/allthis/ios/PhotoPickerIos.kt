package com.allthis.ios.data

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSError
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
import platform.UniformTypeIdentifiers.UTTypeImage
import platform.UniformTypeIdentifiers.UTTypeRAWImage
import platform.UniformTypeIdentifiers.conformsToType
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/**
 * PHPicker (iOS 14, sin permiso de Fotos) con la representación actual, para que iOS no convierta HEIC a JPEG. El archivo se copia sin
 * abrirlo: nada se descodifica aquí. PENDIENTE de comprobar en simulador/iPhone.
 */
@OptIn(ExperimentalForeignApi::class)
internal actual object PhotoPicker {
    private var delegate: Delegate? = null
    private var progress: NSProgress? = null
    private var cancelled = false

    actual fun pick(raw: Boolean, onStart: () -> Unit, onResult: (String?, String?) -> Unit) {
        val top = BackupFiles.top() ?: return onResult(null, "No se puede abrir el selector ahora. Vuelve a intentarlo.")
        val config = PHPickerConfiguration().apply {
            filter = PHPickerFilter.imagesFilter; selectionLimit = 1
            preferredAssetRepresentationMode = PHPickerConfigurationAssetRepresentationModeCurrent
        }
        cancelled = false
        val picker = PHPickerViewController(configuration = config)
        val d = Delegate(raw, onStart) { path, err -> delegate = null; progress = null; onResult(path, err) }
        delegate = d
        picker.delegate = d
        top.presentViewController(picker, animated = true, completion = null)
    }

    private var manyDelegate: Many? = null

    actual fun pickMany(limit: Int, onStart: (Int) -> Unit, onResult: (List<String>, List<String>) -> Unit) {
        val top = BackupFiles.top() ?: return onResult(emptyList(), listOf(NO_PICKER))
        val config = PHPickerConfiguration().apply {
            filter = PHPickerFilter.imagesFilter; selectionLimit = limit.toLong(); selection = PHPickerConfigurationSelectionOrdered
            preferredAssetRepresentationMode = PHPickerConfigurationAssetRepresentationModeCurrent
        }
        cancelled = false
        val d = Many(onStart) { l, err -> manyDelegate = null; progress = null; onResult(l, err) }
        manyDelegate = d
        top.presentViewController(PHPickerViewController(configuration = config).apply { delegate = d }, animated = true, completion = null)
    }

    private class Many(val onStart: (Int) -> Unit, val done: (List<String>, List<String>) -> Unit) : NSObject(), PHPickerViewControllerDelegateProtocol {
        /** Quien trae la de ahora. */
        private var one: Delegate? = null
        override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
            picker.dismissViewControllerAnimated(true, completion = null)
            val items = didFinishPicking.mapNotNull { (it as? PHPickerResult)?.itemProvider }; if (items.isEmpty()) return done(emptyList(), emptyList())
            onStart(items.size); next(items, 0, emptyList(), emptyList())
        }

        /** Una detrás de otra: varias a la vez llenarían la memoria y el disco. */
        private fun next(l: List<NSItemProvider>, i: Int, have: List<String>, bad: List<String>) {
            if (cancelled) { have.forEach(PhotoExport::discard); return done(emptyList(), emptyList()) }
            if (i == l.size) return done(have, bad)
            val a = PhotoArrival(l[i].registeredTypeIdentifiers.mapNotNull { it as? String }, false, ::rawExtension)
            if (a.now == null) return next(l, i + 1, have, bad + a.nothing)
            one = Delegate(false, {}) { path, err -> next(l, i + 1, if (path == null) have else have + path, if (path == null) bad + (err ?: a.missing) else bad) }.also { it.bring(l[i], a) }
        }
    }

    private var fileDelegate: FileDelegate? = null

    /** Archivos entrega una copia en la carpeta temporal (asCopy): se lleva a una de las que la limpieza reconoce. */
    actual fun pickFile(onResult: (String?, String?) -> Unit) {
        val top = BackupFiles.top() ?: return onResult(null, "No se puede abrir Archivos ahora. Vuelve a intentarlo.")
        val p = UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeImage), asCopy = true)
        val d = FileDelegate { url ->
            fileDelegate = null
            val from = url?.path; val ext = from?.let(PhotoFormats::ofFile); val fm = NSFileManager.defaultManager
            when {
                from == null -> onResult(null, null)
                ext == null -> { fm.removeItemAtPath(from, error = null); onResult(null, NOT_A_PHOTO) }
                else -> { val to = newFolder() + "/foto.$ext"; if (AppDisk.move(from, to)) { lockAway(to); onResult(to, null) } else { fm.removeItemAtPath(from, error = null); onResult(null, "No se ha podido copiar la foto (¿falta espacio?).") } }
            }
        }
        fileDelegate = d; p.delegate = d
        top.presentViewController(p, animated = true, completion = null)
    }

    private class FileDelegate(val done: (NSURL?) -> Unit) : NSObject(), UIDocumentPickerDelegateProtocol {
        override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) = done(didPickDocumentsAtURLs.firstOrNull() as? NSURL)
        override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) = done(null)
    }

    private fun newFolder() = NSTemporaryDirectory().trimEnd('/') + "/" + SharedTemp.folderPrefix + "editor-" + NSUUID().UUIDString
    /** La extensión de un tipo si es RAW, según iOS. */
    private fun rawExtension(type: String): String? = UTType.typeWithIdentifier(type)?.takeIf { it.conformsToType(UTTypeRAWImage) }?.preferredFilenameExtension

    actual fun cancel() { cancelled = true; progress?.cancel() }

    private class Delegate(val raw: Boolean, val onStart: () -> Unit, val done: (String?, String?) -> Unit) : NSObject(), PHPickerViewControllerDelegateProtocol {
        override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
            picker.dismissViewControllerAnimated(true, completion = null)
            val item = (didFinishPicking.firstOrNull() as? PHPickerResult ?: return done(null, null)).itemProvider
            val a = PhotoArrival(item.registeredTypeIdentifiers.mapNotNull { it as? String }, raw, ::rawExtension)
            if (a.now == null) return done(null, a.nothing)
            onStart(); bring(item, a)
        }

        /** Trae lo que toque de [a]; si no sirve, lo siguiente. */
        fun bring(item: NSItemProvider, a: PhotoArrival) {
            val (type, ext) = a.now ?: return done(null, a.nothing)
            progress = item.loadFileRepresentationForTypeIdentifier(type) { url: NSURL?, _: NSError? ->
                // iOS borra su archivo al salir de aquí: se copia ya, a una carpeta que la limpieza de temporales reconoce.
                val fm = NSFileManager.defaultManager
                val dir = newFolder()
                val path = "$dir/foto.$ext"
                val ok = url != null && fm.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null) &&
                    fm.copyItemAtURL(url, toURL = NSURL.fileURLWithPath(path), error = null)
                // Aquí, fuera del hilo de la interfaz, se mira si vale. Quedarse sin sitio no se arregla con la otra versión.
                if (ok) lockAway(path)
                val taken = if (ok) a.take(path) else url != null || a.take(null)
                if (!ok || !taken) fm.removeItemAtPath(dir, error = null)
                dispatch_async(dispatch_get_main_queue()) {
                    when {
                        cancelled -> { fm.removeItemAtPath(dir, error = null); done(null, null) }
                        !taken -> bring(item, a)
                        ok -> done(path, a.note)
                        url == null -> done(null, a.missing)
                        else -> done(null, "No se ha podido copiar la foto (¿falta espacio?).")
                    }
                }
            }
        }
    }
}
