package com.allthis.ios.data

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSData
import platform.Foundation.dataWithContentsOfFile
import platform.Vision.VNClassificationObservation
import platform.Vision.VNClassifyImageRequest
import platform.Vision.VNImageRequestHandler
import platform.Vision.hasMinimumRecall
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_global_queue
import platform.darwin.dispatch_get_main_queue

/** Vision en el iPhone (iOS 13+): sin red ni modelos descargados. */
@OptIn(ExperimentalForeignApi::class)
actual object ProductVision {
    actual fun look(path: String, onResult: (ProductLook) -> Unit) {
        val abs = appPath(path)
        dispatch_async(dispatch_get_global_queue(0L, 0u)) {
            val data = NSData.dataWithContentsOfFile(abs)
            val r = ProductLook(data?.let(QrDevice::detectBarcode), data?.let { runCatching { kinds(it) }.getOrNull() }.orEmpty())
            dispatch_async(dispatch_get_main_queue()) { onResult(r) }
        }
    }

    /** Solo las clases con una precisión alta, como en el ejemplo de Apple: mejor nada que un nombre al azar. */
    private fun kinds(data: NSData): List<String> {
        val req = VNClassifyImageRequest()
        if (!VNImageRequestHandler(data = data, options = emptyMap<Any?, Any?>()).performRequests(listOf(req), error = null)) return emptyList()
        return req.results.orEmpty().mapNotNull { it as? VNClassificationObservation }
            .filter { it.hasMinimumRecall(0.01f, forPrecision = 0.9f) }.sortedByDescending { it.confidence }.take(10).map { it.identifier }
    }
}
