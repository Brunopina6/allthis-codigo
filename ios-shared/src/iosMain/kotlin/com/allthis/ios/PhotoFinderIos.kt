package com.allthis.ios.data

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.FloatVar
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.autoreleasepool
import kotlinx.cinterop.get
import kotlinx.cinterop.reinterpret
// Vision declara CIImage por su cuenta: es la misma clase de Core Image.
import objcnames.classes.CIImage as VisionImage
import platform.CoreImage.CIImage
import platform.CoreImage.kCIImageApplyOrientationProperty
import platform.CoreVideo.CVPixelBufferGetBaseAddress
import platform.CoreVideo.CVPixelBufferGetBytesPerRow
import platform.CoreVideo.CVPixelBufferGetHeight
import platform.CoreVideo.CVPixelBufferGetPixelFormatType
import platform.CoreVideo.CVPixelBufferGetWidth
import platform.CoreVideo.CVPixelBufferLockBaseAddress
import platform.CoreVideo.CVPixelBufferRef
import platform.CoreVideo.CVPixelBufferRelease
import platform.CoreVideo.CVPixelBufferUnlockBaseAddress
import platform.CoreVideo.kCVPixelBufferLock_ReadOnly
import platform.CoreVideo.kCVPixelFormatType_OneComponent32Float
import platform.CoreVideo.kCVPixelFormatType_OneComponent8
import platform.Foundation.NSIndexSet
import platform.Foundation.NSNotFound
import platform.Foundation.NSURL
import platform.CoreGraphics.CGPoint
import kotlinx.cinterop.CValue
import kotlinx.cinterop.useContents
import platform.Vision.VNDetectDocumentSegmentationRequest
import platform.Vision.VNRectangleObservation
import platform.Vision.VNGenerateForegroundInstanceMaskRequest
import platform.Vision.VNGeneratePersonSegmentationRequest
import platform.Vision.VNGeneratePersonSegmentationRequestQualityLevelAccurate
import platform.Vision.VNImageRequestHandler
import platform.Vision.VNInstanceMaskObservation
import platform.Vision.VNPixelBufferObservation

/**
 * Vision: el sujeto, con VNGenerateForegroundInstanceMaskRequest (iOS 17), y las personas, con VNGeneratePersonSegmentationRequest
 * (iOS 15). Una hoja, con VNDetectDocumentSegmentationRequest (iOS 15). PENDIENTE de comprobar en un iPhone: en Windows solo se compila.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
actual object PhotoFinder {
    actual val available: Boolean get() = true
    private const val FAILED = "El iPhone no ha podido analizar la foto."

    actual fun find(path: String, person: Boolean): Pair<ZoneArea?, String?> = autoreleasepool {
        val img = CIImage.imageWithContentsOfURL(NSURL.fileURLWithPath(path), options = mapOf<Any?, Any?>(kCIImageApplyOrientationProperty to true)) ?: return@autoreleasepool null to "No se puede leer la foto."
        val handler = VNImageRequestHandler(cIImage = img as VisionImage, options = emptyMap<Any?, Any?>())
        if (person) {
            val req = VNGeneratePersonSegmentationRequest().apply { setQualityLevel(VNGeneratePersonSegmentationRequestQualityLevelAccurate); setOutputPixelFormat(kCVPixelFormatType_OneComponent8) }
            if (!handler.performRequests(listOf(req), error = null)) return@autoreleasepool null to FAILED
            // Es del resultado: aquí no se suelta.
            val area = (req.results?.firstOrNull() as? VNPixelBufferObservation)?.pixelBuffer?.let(::read)
            area to if (area == null) "No se ha encontrado a ninguna persona." else null
        } else {
            val req = VNGenerateForegroundInstanceMaskRequest()
            if (!handler.performRequests(listOf(req), error = null)) return@autoreleasepool null to FAILED
            val seen = req.results?.firstOrNull() as? VNInstanceMaskObservation ?: return@autoreleasepool null to PhotoThings.NOTHING
            // La cabecera de Apple lo marca como CF_RETURNS_RETAINED: hay que soltarlo.
            val buffer = seen.generateScaledMaskForImageForInstances(seen.allInstances, fromRequestHandler = handler, error = null) ?: return@autoreleasepool null to FAILED
            val area = try { read(buffer) } finally { CVPixelBufferRelease(buffer) }
            area to if (area == null) PhotoThings.NOTHING else null
        }
    }

    actual fun things(path: String, go: () -> Boolean): Pair<PhotoThings?, String?> = autoreleasepool {
        val img = CIImage.imageWithContentsOfURL(NSURL.fileURLWithPath(path), options = mapOf<Any?, Any?>(kCIImageApplyOrientationProperty to true)) ?: return@autoreleasepool null to "No se puede leer la foto."
        val handler = VNImageRequestHandler(cIImage = img as VisionImage, options = emptyMap<Any?, Any?>()); val req = VNGenerateForegroundInstanceMaskRequest()
        if (!handler.performRequests(listOf(req), error = null)) return@autoreleasepool null to FAILED
        val seen = req.results?.firstOrNull() as? VNInstanceMaskObservation ?: return@autoreleasepool null to PhotoThings.NOTHING
        val all = buildList { val s = seen.allInstances; var i = s.firstIndex; while (i != NSNotFound.toULong()) { add(i); i = s.indexGreaterThanIndex(i) } }
        val some = PhotoThings.biggest(seen.instanceMask?.let { sizes(it, all) } ?: all.map { 0 }).map { all[it] }
        // Una máscara cada vez: enteras ocupan mucho.
        var failed = false
        val areas = some.mapNotNull { i ->
            if (!go()) return@autoreleasepool null to null
            autoreleasepool { val b = seen.generateScaledMaskForImageForInstances(NSIndexSet.indexSetWithIndex(i), fromRequestHandler = handler, error = null); if (b == null) { failed = true; null } else try { read(b) } finally { CVPixelBufferRelease(b) } }
        }
        if (areas.isEmpty()) null to if (failed) FAILED else PhotoThings.NOTHING
        else PhotoThings(areas, listOfNotNull(PhotoThings.MORE.takeIf { all.size > some.size }, PhotoThings.PART.takeIf { failed }).joinToString(" ").ifEmpty { null }) to null
    }

    /** Cuánto ocupa cada objeto: en esa máscara, cada punto lleva el número del suyo. */
    private fun sizes(b: CVPixelBufferRef, ids: List<ULong>): List<Int>? {
        if (CVPixelBufferGetPixelFormatType(b) != kCVPixelFormatType_OneComponent8 || CVPixelBufferLockBaseAddress(b, kCVPixelBufferLock_ReadOnly) != 0) return null
        try {
            val p = CVPixelBufferGetBaseAddress(b)?.reinterpret<UByteVar>() ?: return null; val row = CVPixelBufferGetBytesPerRow(b).toInt(); val n = IntArray(256)
            for (y in 0 until CVPixelBufferGetHeight(b).toInt()) for (x in 0 until CVPixelBufferGetWidth(b).toInt()) n[p[y * row + x].toInt()]++
            return ids.map { n.getOrElse(it.toInt()) { 0 } }
        } finally { CVPixelBufferUnlockBaseAddress(b, kCVPixelBufferLock_ReadOnly) }
    }

    actual fun sheet(path: String): Pair<List<Float>?, String?> = autoreleasepool {
        val img = CIImage.imageWithContentsOfURL(NSURL.fileURLWithPath(path), options = mapOf<Any?, Any?>(kCIImageApplyOrientationProperty to true)) ?: return@autoreleasepool null to "No se puede leer la foto."
        val req = VNDetectDocumentSegmentationRequest()
        if (!VNImageRequestHandler(cIImage = img as VisionImage, options = emptyMap<Any?, Any?>()).performRequests(listOf(req), error = null)) return@autoreleasepool null to FAILED
        val seen = req.results?.firstOrNull() as? VNRectangleObservation ?: return@autoreleasepool null to null
        // Vision cuenta desde abajo, en partes de la foto.
        fun at(p: CValue<CGPoint>) = p.useContents { listOf(x.toFloat(), 1 - y.toFloat()) }
        at(seen.topLeft) + at(seen.topRight) + at(seen.bottomRight) + at(seen.bottomLeft) to null
    }

    private fun read(b: CVPixelBufferRef): ZoneArea? {
        if (CVPixelBufferLockBaseAddress(b, kCVPixelBufferLock_ReadOnly) != 0) return null
        try {
            val base = CVPixelBufferGetBaseAddress(b) ?: return null; val w = CVPixelBufferGetWidth(b).toInt(); val h = CVPixelBufferGetHeight(b).toInt(); val row = CVPixelBufferGetBytesPerRow(b).toInt()
            return when (CVPixelBufferGetPixelFormatType(b)) {
                kCVPixelFormatType_OneComponent8 -> { val p = base.reinterpret<UByteVar>(); ZoneArea.of(w, h) { x, y -> p[y * row + x].toInt() / 255f } }
                kCVPixelFormatType_OneComponent32Float -> { val p = base.reinterpret<FloatVar>(); val line = row / 4; ZoneArea.of(w, h) { x, y -> p[y * line + x] } }
                else -> null
            }
        } finally { CVPixelBufferUnlockBaseAddress(b, kCVPixelBufferLock_ReadOnly) }
    }
}
