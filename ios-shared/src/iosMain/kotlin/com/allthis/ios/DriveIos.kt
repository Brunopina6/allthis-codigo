package com.allthis.ios.data

import kotlinx.cinterop.ExperimentalForeignApi
import platform.AuthenticationServices.ASPresentationAnchor
import platform.AuthenticationServices.ASWebAuthenticationPresentationContextProvidingProtocol
import platform.AuthenticationServices.ASWebAuthenticationSession
import platform.Foundation.HTTPBody
import platform.Foundation.HTTPMethod
import platform.Foundation.NSError
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSURL
import platform.Foundation.NSURLResponse
import platform.Foundation.NSURLSession
import platform.Foundation.NSURLSessionConfiguration
import platform.Foundation.dataTaskWithRequest
import platform.Foundation.setValue
import platform.UIKit.UIApplication
import platform.UIKit.UIWindow
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

actual object Http {
    actual fun request(method: String, url: String, headers: Map<String, String>, body: ByteArray?, onResult: (Int, ByteArray?) -> Unit) {
        val u = NSURL.URLWithString(url) ?: return onResult(0, null)
        val req = NSMutableURLRequest(uRL = u)
        req.HTTPMethod = method
        req.setTimeoutInterval(60.0)
        headers.forEach { (k, v) -> req.setValue(v, forHTTPHeaderField = k) }
        if (body != null) req.HTTPBody = body.toNSData()
        NSURLSession.sharedSession.dataTaskWithRequest(req) { data: platform.Foundation.NSData?, response: NSURLResponse?, error: NSError? ->
            val code = if (error != null) 0 else ((response as? NSHTTPURLResponse)?.statusCode ?: 0L).toInt()
            val bytes = data?.toByteArray()
            dispatch_async(dispatch_get_main_queue()) { onResult(code, bytes) }
        }.resume()
    }

    actual fun postOnly(url: String, headers: Map<String, String>, body: ByteArray, onResult: (Int, ByteArray?) -> Unit) {
        val u = NSURL.URLWithString(url) ?: return onResult(0, null)
        val req = NSMutableURLRequest(uRL = u)
        req.HTTPMethod = "POST"; req.setTimeoutInterval(60.0); req.HTTPBody = body.toNSData()
        headers.forEach { (k, v) -> req.setValue(v, forHTTPHeaderField = k) }
        val session = NSURLSession.sessionWithConfiguration(NSURLSessionConfiguration.ephemeralSessionConfiguration, delegate = NoRedirects(), delegateQueue = null)
        session.dataTaskWithRequest(req) { data: platform.Foundation.NSData?, response: NSURLResponse?, error: NSError? ->
            val code = if (error != null) 0 else ((response as? NSHTTPURLResponse)?.statusCode ?: 0L).toInt()
            val bytes = data?.toByteArray()
            dispatch_async(dispatch_get_main_queue()) { onResult(code, bytes) }
        }.resume()
        // La sesión guarda al delegado hasta que se invalida: en cuanto termina esta petición.
        session.finishTasksAndInvalidate()
    }

    /** Igual, con las cabeceras de la respuesta (nombres en minúsculas). Una respuesta 308 de Drive sin `Location` no se redirige. */
    actual fun requestFull(method: String, url: String, headers: Map<String, String>, body: ByteArray?, onResult: (HttpReply) -> Unit) {
        val u = NSURL.URLWithString(url) ?: return onResult(HttpReply(0, null))
        val req = NSMutableURLRequest(uRL = u)
        req.HTTPMethod = method
        req.setTimeoutInterval(120.0)
        headers.forEach { (k, v) -> req.setValue(v, forHTTPHeaderField = k) }
        if (body != null) req.HTTPBody = body.toNSData()
        NSURLSession.sharedSession.dataTaskWithRequest(req) { data: platform.Foundation.NSData?, response: NSURLResponse?, error: NSError? ->
            val http = response as? NSHTTPURLResponse
            val code = if (error != null) 0 else (http?.statusCode ?: 0L).toInt()
            val out = HashMap<String, String>()
            http?.allHeaderFields?.forEach { (k, v) -> if (k != null && v != null) out[k.toString().lowercase()] = v.toString() }
            val bytes = data?.toByteArray()
            dispatch_async(dispatch_get_main_queue()) { onResult(HttpReply(code, bytes, out)) }
        }.resume()
    }
}

/** Ventana para la hoja de inicio de sesión. Una clase (no un object): Kotlin/Native no genera objects que heredan de NSObject. */
private class AuthAnchor : NSObject(), ASWebAuthenticationPresentationContextProvidingProtocol {
    @OptIn(ExperimentalForeignApi::class)
    override fun presentationAnchorForWebAuthenticationSession(session: ASWebAuthenticationSession): ASPresentationAnchor =
        (UIApplication.sharedApplication.keyWindow ?: UIApplication.sharedApplication.windows.firstOrNull() as? UIWindow) ?: UIWindow()
}

actual object WebAuth {
    // Referencias fuertes mientras dura el inicio de sesión.
    private var session: ASWebAuthenticationSession? = null
    private var anchor: AuthAnchor? = null

    actual fun start(url: String, callbackScheme: String, onResult: (String?, String?) -> Unit) {
        val u = NSURL.URLWithString(url) ?: return onResult(null, "Dirección de inicio de sesión no válida.")
        val s = ASWebAuthenticationSession(uRL = u, callbackURLScheme = callbackScheme) { callback: NSURL?, error: NSError? ->
            dispatch_async(dispatch_get_main_queue()) {
                session = null; anchor = null
                if (callback != null) onResult(callback.absoluteString, null)
                else onResult(null, if (error?.code == 1L) "Inicio de sesión cancelado." else "No se pudo iniciar sesión con Google.")
            }
        }
        val a = AuthAnchor()
        s.presentationContextProvider = a
        s.prefersEphemeralWebBrowserSession = false
        session = s; anchor = a
        if (!s.start()) { session = null; anchor = null; onResult(null, "No se pudo abrir el inicio de sesión.") }
    }
}
