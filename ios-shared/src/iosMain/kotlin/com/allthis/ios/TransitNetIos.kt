package com.allthis.ios.data

import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSURL
import platform.Foundation.NSURLResponse
import platform.Foundation.NSURLSession
import platform.Foundation.dataTaskWithRequest
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/**
 * Descarga de Transporte con `URLSessionTask` (iOS 7+): `cancel()` (iOS 7+) corta la petición y su respuesta llega con
 * `NSURLErrorCancelled`, que se ignora. La API de URLSession es segura entre hilos (documentación de Apple), así que se puede cancelar
 * desde cualquier hilo, como hace `invokeOnCancellation`.
 */
actual object TransitNet {
    actual fun bytes(url: String, timeoutSeconds: Int, maxBytes: Int, onResult: (ByteArray?) -> Unit): () -> Unit {
        val u = NSURL.URLWithString(url) ?: run { onResult(null); return {} }
        val req = NSMutableURLRequest(uRL = u)
        req.setTimeoutInterval(timeoutSeconds.toDouble())
        val task = NSURLSession.sharedSession.dataTaskWithRequest(req) { data: NSData?, response: NSURLResponse?, error: NSError? ->
            val code = (response as? NSHTTPURLResponse)?.statusCode ?: 0L
            val ok = error == null && data != null && code in 200L..299L && data.length.toLong() <= maxBytes
            val bytes = if (ok) data?.toByteArray() else null
            dispatch_async(dispatch_get_main_queue()) { onResult(bytes) }
        }
        task.resume()
        return { task.cancel() }
    }
}
