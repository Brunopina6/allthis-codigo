package com.allthis.ios.data

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.autoreleasepool
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.value
import platform.AVFoundation.*
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFRetain
import platform.CoreMedia.CMTimeMake
import platform.CoreVideo.*
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSError
import platform.Foundation.NSFileManager
import platform.Foundation.NSURL
import platform.posix.memset
import platform.posix.usleep

private const val W = 320
private const val H = 240
private const val FPS = 30

/** Un vídeo negro de 320 × 240 en H.264, a 30 por segundo y sin sonido. Ocupa muy poco: todos sus fotogramas son iguales. */
@OptIn(ExperimentalForeignApi::class)
internal fun blankVideo(path: String, long: Long, go: () -> Boolean, why: (NSError?) -> String): String? = autoreleasepool {
    val fm = NSFileManager.defaultManager; fm.createDirectoryAtPath(path.substringBeforeLast('/'), withIntermediateDirectories = true, attributes = null, error = null); fm.removeItemAtPath(path, error = null)
    val (made, bad) = memScoped { val e = alloc<ObjCObjectVar<NSError?>>(); val w = AVAssetWriter.assetWriterWithURL(NSURL.fileURLWithPath(path), fileType = AVFileTypeMPEG4, error = e.ptr); w to e.value }
    val writer = made ?: return@autoreleasepool why(bad)
    val look = mapOf<Any?, Any?>(AVVideoCodecKey to AVVideoCodecTypeH264, AVVideoWidthKey to W, AVVideoHeightKey to H,
        AVVideoColorPropertiesKey to mapOf<Any?, Any?>(AVVideoColorPrimariesKey to AVVideoColorPrimaries_ITU_R_709_2, AVVideoTransferFunctionKey to AVVideoTransferFunction_ITU_R_709_2, AVVideoYCbCrMatrixKey to AVVideoYCbCrMatrix_ITU_R_709_2))
    // Se pregunta antes: unos ajustes que no valen cerrarían la app.
    if (!writer.canApplyOutputSettings(look, forMediaType = AVMediaTypeVideo)) return@autoreleasepool why(null)
    val into = AVAssetWriterInput.assetWriterInputWithMediaType(AVMediaTypeVideo, outputSettings = look).apply { setExpectsMediaDataInRealTime(false) }
    val feed = AVAssetWriterInputPixelBufferAdaptor.assetWriterInputPixelBufferAdaptorWithAssetWriterInput(into, sourcePixelBufferAttributes = null)
    if (!writer.canAddInput(into)) return@autoreleasepool why(null); writer.addInput(into)
    val black = black() ?: return@autoreleasepool why(null)
    try {
        if (!writer.startWriting()) return@autoreleasepool why(writer.error)
        writer.startSessionAtSourceTime(CMTimeMake(0, FPS)); val all = (long * FPS + VideoTime.SECOND - 1) / VideoTime.SECOND; var n = 0L; var idle = 0
        while (n < all) {
            if (!go()) return@autoreleasepool PhotoExport.CANCELLED
            if (writer.status != AVAssetWriterStatusWriting) return@autoreleasepool why(writer.error)
            // Añadir sin sitio cierra la app.
            if (!into.readyForMoreMediaData) { if (++idle > 6_000) return@autoreleasepool why(null); usleep(5_000u); continue }
            idle = 0; if (!feed.appendPixelBuffer(black, withPresentationTime = CMTimeMake(n, FPS))) return@autoreleasepool why(writer.error); n++
        }
        into.markAsFinished(); writer.endSessionAtSourceTime(CMTimeMake(all, FPS)); writer.finishWritingWithCompletionHandler { }
        idle = 0; while (writer.status == AVAssetWriterStatusWriting && idle++ < 6_000) usleep(5_000u)
        if (writer.status == AVAssetWriterStatusCompleted) null else why(writer.error)
    } finally { CVPixelBufferRelease(black); if (writer.status == AVAssetWriterStatusWriting) writer.cancelWriting() }
}

@OptIn(ExperimentalForeignApi::class)
private fun black(): CVPixelBufferRef? = memScoped {
    val out = alloc<CVPixelBufferRefVar>(); val how = CFBridgingRetain(mapOf<Any?, Any?>(CFBridgingRelease(CFRetain(kCVPixelBufferIOSurfacePropertiesKey)) to emptyMap<Any?, Any?>()))
    val e = CVPixelBufferCreate(null, W.convert(), H.convert(), kCVPixelFormatType_32BGRA, how?.reinterpret(), out.ptr); how?.let { CFRelease(it) }; val b = out.value; if (e != 0 || b == null) return@memScoped null
    CVPixelBufferLockBaseAddress(b, 0u); memset(CVPixelBufferGetBaseAddress(b), 0, CVPixelBufferGetBytesPerRow(b) * H.convert<platform.posix.size_t>()); CVPixelBufferUnlockBaseAddress(b, 0u); b
}
