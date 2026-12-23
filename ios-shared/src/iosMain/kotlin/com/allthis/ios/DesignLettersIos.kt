package com.allthis.ios.data

import org.jetbrains.skia.Data
import org.jetbrains.skia.FontMgr
import platform.Foundation.NSURL
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UniformTypeIdentifiers.UTTypeFont
import platform.darwin.NSObject

internal actual fun letterMissing(bytes: ByteArray, text: String): String? {
    val d = Data.makeFromBytes(bytes)
    val t = try { FontMgr.default.makeFromData(d) } catch (e: Exception) { null } finally { d.close() } ?: return null
    return try { if (t.glyphsCount == 0) null else text.filter { t.getUTF32Glyph(it.code) == 0.toShort() } } finally { t.close() }
}

internal actual object LetterPicker {
    /** UIKit no guarda el delegado: si no se guarda aquí, no llega la respuesta. */
    private var waiting: Delegate? = null

    actual fun pick(onPicked: (List<String>) -> Unit) {
        val p = UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeFont), asCopy = true)
        p.allowsMultipleSelection = true
        val d = Delegate { waiting = null; onPicked(it) }
        waiting = d; p.delegate = d
        BackupFiles.top()?.presentViewController(p, animated = true, completion = null)
    }

    private class Delegate(val done: (List<String>) -> Unit) : NSObject(), UIDocumentPickerDelegateProtocol {
        override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) = done(didPickDocumentsAtURLs.mapNotNull { (it as? NSURL)?.path })
        override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) = done(emptyList())
    }
}
