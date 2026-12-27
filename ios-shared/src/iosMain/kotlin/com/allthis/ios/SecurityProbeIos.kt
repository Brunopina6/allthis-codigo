package com.allthis.ios.data

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.convert
import kotlinx.cinterop.ptr
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFURLRef
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSFileManager
import platform.Foundation.NSURL
import platform.Foundation.writeToFile
import platform.ImageIO.CGImageDestinationCopyImageSource
import platform.ImageIO.CGImageDestinationCreateWithURL
import platform.ImageIO.CGImageSourceCopyPropertiesAtIndex
import platform.ImageIO.CGImageSourceCreateWithURL
import platform.ImageIO.CGImageSourceGetCount
import platform.ImageIO.CGImageSourceGetType
import platform.ImageIO.kCGImageMetadataShouldExcludeGPS
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UserNotifications.UNShowPreviewsSetting
import platform.UserNotifications.UNUserNotificationCenter
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/**
 * Chequeo de seguridad en el iPhone: cómo enseña iOS los avisos con el iPhone bloqueado (`showPreviewsSetting`) y si una foto
 * guardada lleva GPS (ImageIO: `CGImageSourceCopyPropertiesAtIndex`, diccionario «{GPS}»). Solo lee la foto; quitar la ubicación
 * guarda una copia nueva en su mismo formato y sin recomprimir (`CGImageDestinationCopyImageSource`); si iOS no puede con ese
 * formato, solo las JPEG y HEIC pasan a JPEG (UIImage → JPEG). No borra nada.
 */
@OptIn(ExperimentalForeignApi::class)
actual object SecurityProbe {
    private fun abs(path: String) = if (path.startsWith("/")) path else AppDisk.documents() + "/" + path

    actual fun previews(onResult: (String?) -> Unit) {
        UNUserNotificationCenter.currentNotificationCenter().getNotificationSettingsWithCompletionHandler { s ->
            val r: String? = when (s?.showPreviewsSetting) {
                UNShowPreviewsSetting.UNShowPreviewsSettingAlways -> Previews.ALWAYS
                UNShowPreviewsSetting.UNShowPreviewsSettingWhenAuthenticated -> Previews.UNLOCKED
                UNShowPreviewsSetting.UNShowPreviewsSettingNever -> Previews.NEVER
                else -> null
            }
            dispatch_async(dispatch_get_main_queue()) { onResult(r) }
        }
    }

    actual fun photoHasLocation(path: String): Boolean? {
        val full = abs(path)
        if (!NSFileManager.defaultManager.fileExistsAtPath(full)) return null
        val url = NSURL.fileURLWithPath(full)
        @Suppress("UNCHECKED_CAST")
        val cfUrl = CFBridgingRetain(url) as CFURLRef? ?: return null
        try {
            val src = CGImageSourceCreateWithURL(cfUrl, null) ?: return null
            try {
                if (CGImageSourceGetCount(src).toLong() == 0L) return null
                val props: CFDictionaryRef = CGImageSourceCopyPropertiesAtIndex(src, 0.convert(), null) ?: return null
                val dict = CFBridgingRelease(props) as? Map<*, *> ?: return null
                return dict["{GPS}"] != null
            } finally {
                CFRelease(src)
            }
        } finally {
            CFRelease(cfUrl)
        }
    }

    /** Ruta libre «nombre-sin-ubicacion(.n).[ext]» (nunca la del original: se lee mientras se escribe la copia). */
    private fun freePath(path: String, ext: String): String {
        val base = path.substringBeforeLast('.', path).removeSuffix("-sin-ubicacion")
        var rel = "$base-sin-ubicacion.$ext"
        var n = 2
        while (rel == path || NSFileManager.defaultManager.fileExistsAtPath(abs(rel))) { rel = "$base-sin-ubicacion-$n.$ext"; n++ }
        return rel
    }

    actual fun stripLocation(path: String): String? {
        val ext = path.substringAfterLast('.', "").lowercase()
        // 1) En su mismo formato, sin volver a comprimir: solo se quita el GPS (PNG con transparencia, TIFF de varias páginas…).
        if (ext.isNotEmpty()) copyWithoutGps(path, freePath(path, path.substringAfterLast('.')))?.let { return it }
        // 2) Si iOS no sabe hacerlo con ese formato: JPEG y HEIC se guardan como JPEG; PNG, TIFF y RAW no se convierten nunca.
        if (ext !in lossyFallback) return null
        val img = UIImage.imageWithContentsOfFile(abs(path)) ?: return null
        val jpg = UIImageJPEGRepresentation(img, 0.92) ?: return null
        val rel = freePath(path, "jpg")
        return if (jpg.writeToFile(abs(rel), atomically = true)) rel.also { lockAway(abs(it)) } else null
    }

    /**
     * `CGImageDestinationCopyImageSource` con `kCGImageMetadataShouldExcludeGPS`: copia la imagen tal cual (mismo tipo, todas sus
     * páginas, sin recomprimir) quitando el GPS del EXIF y del XMP. Devuelve la ruta o null si iOS no lo admite para ese formato.
     */
    private fun copyWithoutGps(path: String, rel: String): String? {
        @Suppress("UNCHECKED_CAST")
        val srcUrl = CFBridgingRetain(NSURL.fileURLWithPath(abs(path))) as CFURLRef? ?: return null
        @Suppress("UNCHECKED_CAST")
        val dstUrl = CFBridgingRetain(NSURL.fileURLWithPath(abs(rel))) as CFURLRef?
        try {
            if (dstUrl == null) return null
            val src = CGImageSourceCreateWithURL(srcUrl, null) ?: return null
            try {
                val type = CGImageSourceGetType(src) ?: return null
                val count = CGImageSourceGetCount(src)
                if (count.toLong() == 0L) return null
                val dst = CGImageDestinationCreateWithURL(dstUrl, type, count, null) ?: return null
                try {
                    val opts = CFDictionaryCreateMutable(null, 1.convert(), kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr) ?: return null
                    try {
                        CFDictionaryAddValue(opts, kCGImageMetadataShouldExcludeGPS, kCFBooleanTrue)
                        val ok = CGImageDestinationCopyImageSource(dst, src, opts, null)
                        if (ok && NSFileManager.defaultManager.fileExistsAtPath(abs(rel))) { lockAway(abs(rel)); return rel }
                        NSFileManager.defaultManager.removeItemAtPath(abs(rel), null)
                        return null
                    } finally {
                        CFRelease(opts)
                    }
                } finally {
                    CFRelease(dst)
                }
            } finally {
                CFRelease(src)
            }
        } finally {
            CFRelease(srcUrl)
            dstUrl?.let { CFRelease(it) }
        }
    }
}
