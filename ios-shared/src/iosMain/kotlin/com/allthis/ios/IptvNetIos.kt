package com.allthis.ios.data

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.HTTPMethod
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSURL
import platform.Foundation.NSURLRequest
import platform.Foundation.NSURLRequestReloadIgnoringLocalCacheData
import platform.Foundation.NSURLResponse
import platform.Foundation.NSURLSession
import platform.Foundation.NSURLSessionConfiguration
import platform.Foundation.NSURLSessionTask
import platform.Foundation.NSURLSessionTaskDelegateProtocol
import platform.Foundation.dataTaskWithRequest
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/**
 * HEAD sin seguir redirecciones (plan 3.7, anti-SSRF de IPTV): el delegado contesta `nil` a cada redirección, así la respuesta 3xx
 * llega tal cual con su cabecera Location y la lógica común ([IptvCheck]) resuelve y valida el siguiente salto antes de pedirlo.
 * Una sesión efímera por comprobación (sin cookies ni caché) que se invalida al terminar.
 *
 * Fuente: https://developer.apple.com/documentation/foundation/urlsessiontaskdelegate/urlsession(_:task:willperformhttpredirection:newrequest:completionhandler:)
 */
@OptIn(ExperimentalForeignApi::class)
actual object IptvNet {
    actual fun head(url: String, timeoutMs: Int, onResult: (HeadReply) -> Unit) {
        val u = NSURL.URLWithString(url) ?: return onResult(HeadReply(null, error = "Dirección no válida."))
        val req = NSMutableURLRequest(uRL = u, cachePolicy = NSURLRequestReloadIgnoringLocalCacheData, timeoutInterval = timeoutMs / 1000.0).apply { HTTPMethod = "HEAD" }
        val config = NSURLSessionConfiguration.ephemeralSessionConfiguration
        config.timeoutIntervalForRequest = timeoutMs / 1000.0
        config.timeoutIntervalForResource = timeoutMs / 1000.0 + 2.0
        val session = NSURLSession.sessionWithConfiguration(config, delegate = NoRedirects(), delegateQueue = null)
        val task = session.dataTaskWithRequest(req, completionHandler = { _: NSData?, response: NSURLResponse?, error: NSError? ->
            val http = response as? NSHTTPURLResponse
            val reply = HeadReply(http?.statusCode?.toInt(), http?.valueForHTTPHeaderField("Location"), if (http == null && error != null) "No responde." else null)
            dispatch_async(dispatch_get_main_queue()) { onResult(reply) }
        })
        task.resume()
        // La sesión guarda al delegado hasta que se invalida: se invalida en cuanto termina esta tarea.
        session.finishTasksAndInvalidate()
    }
}

/** No sigue ninguna redirección: la entrega como respuesta para validarla antes. */
internal class NoRedirects : NSObject(), NSURLSessionTaskDelegateProtocol {
    override fun URLSession(
        session: NSURLSession, task: NSURLSessionTask, willPerformHTTPRedirection: NSHTTPURLResponse, newRequest: NSURLRequest,
        completionHandler: (NSURLRequest?) -> Unit,
    ) = completionHandler(null)
}
