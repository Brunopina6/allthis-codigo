package com.allthis.ios.data

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSError
import platform.Foundation.NSFileManager
import platform.Foundation.NSProgress
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUUID
import platform.PhotosUI.PHPickerConfiguration
import platform.PhotosUI.PHPickerConfigurationAssetRepresentationModeCurrent
import platform.PhotosUI.PHPickerFilter
import platform.PhotosUI.PHPickerResult
import platform.PhotosUI.PHPickerViewController
import platform.PhotosUI.PHPickerViewControllerDelegateProtocol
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

    actual fun pick(onStart: () -> Unit, onResult: (String?, String?) -> Unit) {
        val top = BackupFiles.top() ?: return onResult(null, "No se puede abrir el selector ahora. Vuelve a intentarlo.")
        val config = PHPickerConfiguration().apply {
            filter = PHPickerFilter.imagesFilter; selectionLimit = 1
            preferredAssetRepresentationMode = PHPickerConfigurationAssetRepresentationModeCurrent
        }
        cancelled = false
        val picker = PHPickerViewController(configuration = config)
        val d = Delegate(onStart) { path, err -> delegate = null; progress = null; onResult(path, err) }
        delegate = d
        picker.delegate = d
        top.presentViewController(picker, animated = true, completion = null)
    }

    actual fun cancel() { cancelled = true; progress?.cancel() }

    private class Delegate(val onStart: () -> Unit, val done: (String?, String?) -> Unit) : NSObject(), PHPickerViewControllerDelegateProtocol {
        override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
            picker.dismissViewControllerAnimated(true, completion = null)
            val item = (didFinishPicking.firstOrNull() as? PHPickerResult ?: return done(null, null)).itemProvider
            val (type, ext) = PhotoFormats.choose(item.registeredTypeIdentifiers.mapNotNull { it as? String })
                ?: return done(null, "El editor aún no admite el formato de esa foto (por ejemplo, RAW o una animación).")
            onStart()
            progress = item.loadFileRepresentationForTypeIdentifier(type) { url: NSURL?, _: NSError? ->
                // iOS borra su archivo al salir de aquí: se copia ya, a una carpeta que la limpieza de temporales reconoce.
                val fm = NSFileManager.defaultManager
                val dir = NSTemporaryDirectory().trimEnd('/') + "/" + SharedTemp.folderPrefix + "editor-" + NSUUID().UUIDString
                val path = "$dir/foto.$ext"
                val ok = url != null && fm.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null) &&
                    fm.copyItemAtURL(url, toURL = NSURL.fileURLWithPath(path), error = null)
                if (!ok) fm.removeItemAtPath(dir, error = null)
                dispatch_async(dispatch_get_main_queue()) {
                    when {
                        cancelled -> { fm.removeItemAtPath(dir, error = null); done(null, null) }
                        ok -> done(path, null)
                        url == null -> done(null, "No se ha podido traer esa foto. Si está en iCloud, hace falta conexión.")
                        else -> done(null, "No se ha podido copiar la foto (¿falta espacio?).")
                    }
                }
            }
        }
    }
}
