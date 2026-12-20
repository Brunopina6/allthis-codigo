package com.allthis.ios.data

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.convert
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.toKString
import kotlinx.cinterop.value
import platform.CoreFoundation.CFDataGetBytePtr
import platform.CoreFoundation.CFDataGetLength
import platform.CoreFoundation.CFRelease
import platform.Foundation.HTTPMethod
import platform.Foundation.NSError
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSNetService
import platform.Foundation.NSNetServiceBrowser
import platform.Foundation.NSNetServiceBrowserDelegateProtocol
import platform.Foundation.NSNetServiceDelegateProtocol
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSURL
import platform.Foundation.NSURLAuthenticationChallenge
import platform.Foundation.NSURLAuthenticationMethodServerTrust
import platform.Foundation.NSURLCredential
import platform.Foundation.NSURLResponse
import platform.Foundation.NSURLSession
import platform.Foundation.NSURLSessionAuthChallengeCancelAuthenticationChallenge
import platform.Foundation.NSURLSessionAuthChallengeDisposition
import platform.Foundation.NSURLSessionAuthChallengePerformDefaultHandling
import platform.Foundation.NSURLSessionConfiguration
import platform.Foundation.NSURLSessionDelegateProtocol
import platform.Foundation.dataTaskWithRequest
import platform.Foundation.dataTaskWithURL
import platform.Foundation.serverTrust
import platform.Security.SecCertificateCopyData
import platform.Security.SecCertificateRef
import platform.Security.SecTrustEvaluateWithError
import platform.Security.SecTrustGetCertificateAtIndex
import platform.Security.SecTrustGetCertificateCount
import platform.darwin.DISPATCH_QUEUE_PRIORITY_DEFAULT
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_global_queue
import platform.darwin.dispatch_get_main_queue
import platform.posix.AF_INET
import platform.posix.AF_INET6
import platform.posix.AF_UNSPEC
import platform.posix.ECONNREFUSED
import platform.posix.EACCES
import platform.posix.EPERM
import platform.posix.EHOSTUNREACH
import platform.posix.EINPROGRESS
import platform.posix.F_GETFL
import platform.posix.F_SETFL
import platform.posix.O_NONBLOCK
import platform.posix.POLLOUT
import platform.posix.SOCK_STREAM
import platform.posix.SOL_SOCKET
import platform.posix.SO_ERROR
import platform.posix.SO_NOSIGPIPE
import platform.posix.addrinfo
import platform.posix.close
import platform.posix.connect
import platform.posix.errno
import platform.posix.fcntl
import platform.posix.freeaddrinfo
import platform.darwin.freeifaddrs
import platform.posix.getaddrinfo
import platform.darwin.getifaddrs
import platform.posix.getsockopt
import platform.darwin.ifaddrs
import platform.darwin.inet_ntop
import platform.posix.memset
import platform.posix.poll
import platform.posix.recv
import platform.posix.POLLIN
import platform.posix.pollfd
import platform.posix.setsockopt
import platform.posix.sockaddr
import platform.posix.sockaddr_in
import platform.posix.sockaddr_in6
import platform.posix.socket
import platform.posix.socklen_tVar
import kotlin.time.TimeSource

/** Saludo TLS: lee la cadena de certificados en el desafío del servidor y cancela (no se descarga nada). */
@OptIn(ExperimentalForeignApi::class)
private class TlsDelegate(private val done: (TlsRaw?, String?) -> Unit) : NSObject(), NSURLSessionDelegateProtocol {
    var finished = false

    fun finish(r: TlsRaw?, err: String?) { if (!finished) { finished = true; done(r, err) } }

    override fun URLSession(session: NSURLSession, didReceiveChallenge: NSURLAuthenticationChallenge, completionHandler: (NSURLSessionAuthChallengeDisposition, NSURLCredential?) -> Unit) {
        val space = didReceiveChallenge.protectionSpace
        val trust = space.serverTrust
        if (space.authenticationMethod != NSURLAuthenticationMethodServerTrust || trust == null) {
            completionHandler(NSURLSessionAuthChallengePerformDefaultHandling, null); return
        }
        val ok = SecTrustEvaluateWithError(trust, null)
        val n = SecTrustGetCertificateCount(trust)
        val chain = ArrayList<ByteArray>()
        for (i in 0 until n) {
            @Suppress("DEPRECATION")
            SecTrustGetCertificateAtIndex(trust, i)?.let { der(it) }?.let { chain += it }
        }
        finish(TlsRaw(chain, ok, if (ok) null else "iOS no confía en este certificado (autofirmado, caducado o de otro nombre)."), null)
        completionHandler(NSURLSessionAuthChallengeCancelAuthenticationChallenge, null)
    }

    private fun der(cert: SecCertificateRef): ByteArray? {
        val data = SecCertificateCopyData(cert) ?: return null
        return try {
            val len = CFDataGetLength(data).toInt()
            CFDataGetBytePtr(data)?.reinterpret<ByteVar>()?.readBytes(len)
        } finally { CFRelease(data) }
    }
}

/** Bonjour: un buscador por tipo; resuelve cada servicio para saber su nombre de equipo y puerto. */
@OptIn(ExperimentalForeignApi::class)
private class BrowseDelegate(private val onFound: (BonjourService) -> Unit, private val onError: (String) -> Unit) :
    NSObject(), NSNetServiceBrowserDelegateProtocol, NSNetServiceDelegateProtocol {
    val resolving = mutableListOf<NSNetService>()

    @kotlinx.cinterop.ObjCSignatureOverride
    override fun netServiceBrowser(browser: NSNetServiceBrowser, didFindService: NSNetService, moreComing: Boolean) {
        onFound(BonjourService(didFindService.name, didFindService.type))
        didFindService.delegate = this
        resolving += didFindService
        didFindService.resolveWithTimeout(5.0)
    }

    override fun netServiceBrowser(browser: NSNetServiceBrowser, didNotSearch: Map<Any?, *>) {
        onError("No se pudo buscar en la red local. Revisa en Ajustes › Privacidad › Red local que AllThis tiene permiso.")
    }

    override fun netServiceDidResolveAddress(sender: NSNetService) {
        // 10-dic (Mi Wi-Fi): también la IP, para unir el anuncio con el barrido. Se prefiere la IPv4.
        val ips = sender.addresses.orEmpty().mapNotNull { (it as? platform.Foundation.NSData)?.toByteArray()?.let { b -> LanInventory.sockaddrIp(b) } }
        val ip = ips.firstOrNull { IpLiteral.parseV4(it) != null } ?: ips.firstOrNull()
        onFound(BonjourService(sender.name, sender.type, sender.hostName, sender.port.toInt().takeIf { it > 0 }, ip))
    }

    fun stop() { resolving.forEach { it.stop() }; resolving.clear() }
}

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
actual object NetProbe {
    private fun main(f: () -> Unit) = dispatch_async(dispatch_get_main_queue(), f)
    private fun bg(f: () -> Unit) = dispatch_async(dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_DEFAULT.toLong(), 0u), f)

    // Referencias fuertes mientras se busca en la red local.
    private var browsers: List<NSNetServiceBrowser> = emptyList()
    private var browseDelegate: BrowseDelegate? = null

    private fun ntop(fam: Int, sa: CPointer<sockaddr>): String? = memScoped {
        val buf = allocArray<ByteVar>(64)
        val src = if (fam == AF_INET) sa.reinterpret<sockaddr_in>().pointed.sin_addr.ptr else sa.reinterpret<sockaddr_in6>().pointed.sin6_addr.ptr
        inet_ntop(fam, src, buf, 64u)?.toKString()?.substringBefore('%')
    }

    private fun prefix(fam: Int, mask: CPointer<sockaddr>): Int {
        val bytes = if (fam == AF_INET) mask.reinterpret<sockaddr_in>().pointed.sin_addr.ptr.reinterpret<UByteVar>() to 4
        else mask.reinterpret<sockaddr_in6>().pointed.sin6_addr.ptr.reinterpret<UByteVar>() to 16
        var n = 0
        for (i in 0 until bytes.second) n += bytes.first[i].toInt().countOneBits()
        return n
    }

    actual fun interfaces(): List<NetInterface> = memScoped {
        val out = ArrayList<NetInterface>()
        val head = alloc<CPointerVar<ifaddrs>>()
        if (getifaddrs(head.ptr) != 0) return@memScoped out
        try {
            var p: CPointer<ifaddrs>? = head.value
            while (p != null) {
                val ifa = p.pointed
                val sa = ifa.ifa_addr
                val flags = ifa.ifa_flags.toInt()
                // IFF_UP = 0x1, IFF_LOOPBACK = 0x8.
                if (sa != null && (flags and 0x1) != 0 && (flags and 0x8) == 0) {
                    val fam = sa.pointed.sa_family.toInt()
                    if (fam == AF_INET || fam == AF_INET6) {
                        ntop(fam, sa)?.let { addr -> out += NetInterface(ifa.ifa_name?.toKString().orEmpty(), addr, ifa.ifa_netmask?.let { prefix(fam, it) }, fam == AF_INET6) }
                    }
                }
                p = ifa.ifa_next
            }
        } finally { freeifaddrs(head.value) }
        out
    }

    private fun lookup(host: String): List<String>? = memScoped {
        val hints = alloc<addrinfo>()
        memset(hints.ptr, 0, sizeOf<addrinfo>().convert())
        hints.ai_family = AF_UNSPEC
        hints.ai_socktype = SOCK_STREAM
        val res = alloc<CPointerVar<addrinfo>>()
        if (getaddrinfo(host, null, hints.ptr, res.ptr) != 0) return@memScoped null
        val out = LinkedHashSet<String>()
        try {
            var p: CPointer<addrinfo>? = res.value
            while (p != null) {
                val ai = p.pointed
                ai.ai_addr?.let { ntop(ai.ai_family, it) }?.let { out += it }
                p = ai.ai_next
            }
        } finally { freeaddrinfo(res.value) }
        out.toList()
    }

    actual fun resolve(host: String, onResult: (List<String>?, String?) -> Unit) {
        bg {
            val r = lookup(host)?.takeIf { it.isNotEmpty() }
            main { onResult(r, if (r == null) "No se encontró ese nombre." else null) }
        }
    }

    /**
     * Con la conexión ya abierta, espera como mucho [waitMs] a que el servicio mande algo por su cuenta y lee hasta
     * [Banner.MAX_BYTES] bytes (nunca se envía nada). Null si no manda nada.
     */
    private fun readBanner(fd: Int, waitMs: Int): String? = memScoped {
        if (waitMs <= 0) return@memScoped null
        val pfd = alloc<pollfd>()
        pfd.fd = fd
        pfd.events = POLLIN.toShort()
        pfd.revents = 0
        if (poll(pfd.ptr, 1u, waitMs) <= 0) return@memScoped null
        val buf = allocArray<ByteVar>(Banner.MAX_BYTES)
        val n = recv(fd, buf, Banner.MAX_BYTES.convert(), 0).toInt()
        if (n <= 0) null else Banner.clean(buf.readBytes(n))
    }

    private fun connectOnce(host: String, port: Int, timeoutMs: Int, bannerWaitMs: Int = 0): TcpOutcome = memScoped {
        val hints = alloc<addrinfo>()
        memset(hints.ptr, 0, sizeOf<addrinfo>().convert())
        hints.ai_family = AF_UNSPEC
        hints.ai_socktype = SOCK_STREAM
        val res = alloc<CPointerVar<addrinfo>>()
        if (getaddrinfo(host, port.toString(), hints.ptr, res.ptr) != 0) return@memScoped TcpOutcome(false, null, "No se encontró ese nombre")
        try {
            val ai = res.value?.pointed ?: return@memScoped TcpOutcome(false, null, "No se encontró ese nombre")
            val fd = socket(ai.ai_family, ai.ai_socktype, ai.ai_protocol)
            if (fd < 0) return@memScoped TcpOutcome(false, null, "Error del sistema")
            try {
                val one = alloc<IntVar>()
                one.value = 1
                setsockopt(fd, SOL_SOCKET, SO_NOSIGPIPE, one.ptr, sizeOf<IntVar>().convert())
                fcntl(fd, F_SETFL, fcntl(fd, F_GETFL, 0) or O_NONBLOCK)
                val t0 = TimeSource.Monotonic.markNow()
                if (connect(fd, ai.ai_addr, ai.ai_addrlen) == 0) {
                    val ms = t0.elapsedNow().inWholeMilliseconds
                    return@memScoped TcpOutcome(true, ms, null, readBanner(fd, bannerWaitMs))
                }
                if (errno != EINPROGRESS) {
                    // Rechazo inmediato, antes de salir nada a la red: es lo que hace iOS sin el permiso de Red local. Un equipo que no
                    // existe da «no hay ruta» más tarde (al no contestar al ARP), y eso no cuenta como permiso negado.
                    val e = errno
                    return@memScoped TcpOutcome(false, null, if (e == ECONNREFUSED) "Rechazada" else "Sin respuesta", localDenied = e == EHOSTUNREACH || e == EPERM || e == EACCES)
                }
                val pfd = alloc<pollfd>()
                pfd.fd = fd
                pfd.events = POLLOUT.toShort()
                pfd.revents = 0
                if (poll(pfd.ptr, 1u, timeoutMs) <= 0) return@memScoped TcpOutcome(false, null, "Sin respuesta")
                val err = alloc<IntVar>()
                val len = alloc<socklen_tVar>()
                len.value = sizeOf<IntVar>().convert()
                getsockopt(fd, SOL_SOCKET, SO_ERROR, err.ptr, len.ptr)
                if (err.value == 0) {
                    val ms = t0.elapsedNow().inWholeMilliseconds
                    TcpOutcome(true, ms, null, readBanner(fd, bannerWaitMs))
                }
                else TcpOutcome(false, null, if (err.value == ECONNREFUSED) TcpOutcome.REFUSED else "Sin respuesta")
            } finally { close(fd) }
        } finally { freeaddrinfo(res.value) }
    }

    actual fun tcp(host: String, port: Int, timeoutMs: Int, bannerWaitMs: Int, onResult: (TcpOutcome) -> Unit) {
        bg { val r = connectOnce(host, port, timeoutMs, bannerWaitMs); main { onResult(r) } }
    }

    private fun session(delegate: NSURLSessionDelegateProtocol?): NSURLSession {
        val cfg = NSURLSessionConfiguration.ephemeralSessionConfiguration
        return if (delegate == null) NSURLSession.sessionWithConfiguration(cfg)
        else NSURLSession.sessionWithConfiguration(cfg, delegate = delegate, delegateQueue = NSOperationQueue.mainQueue)
    }

    actual fun httpHead(url: String, timeoutMs: Int, onResult: (Int?, String?) -> Unit) {
        val u = NSURL.URLWithString(url) ?: return onResult(null, "Dirección no válida")
        val req = NSMutableURLRequest(uRL = u)
        req.HTTPMethod = "HEAD"
        req.setTimeoutInterval(timeoutMs / 1000.0)
        val s = session(null)
        s.dataTaskWithRequest(req) { _: platform.Foundation.NSData?, response: NSURLResponse?, error: NSError? ->
            val code = (response as? NSHTTPURLResponse)?.statusCode?.toInt()
            main { onResult(if (error != null) null else code, if (error != null || code == null) "Sin respuesta" else null) }
        }.resume()
        s.finishTasksAndInvalidate()
    }

    actual fun tls(host: String, port: Int, onResult: (TlsRaw?, String?) -> Unit) {
        val h = if (':' in host) "[$host]" else host
        val u = NSURL.URLWithString("https://$h:$port/") ?: return onResult(null, "Nombre no válido")
        val d = TlsDelegate(onResult)
        val s = session(d)
        s.dataTaskWithURL(u) { _: platform.Foundation.NSData?, _: NSURLResponse?, _: NSError? ->
            main { d.finish(null, "No se pudo completar el saludo TLS (sin conexión o el servidor no usa TLS en ese puerto).") }
        }.resume()
        s.finishTasksAndInvalidate()
    }

    actual fun browse(types: List<String>, onFound: (BonjourService) -> Unit, onError: (String) -> Unit): () -> Unit {
        stopBrowse()
        val d = BrowseDelegate(onFound, onError)
        browseDelegate = d
        browsers = types.map { t ->
            NSNetServiceBrowser().apply {
                delegate = d
                searchForServicesOfType(if (t.endsWith(".")) t else "$t.", inDomain = "local.")
            }
        }
        return { stopBrowse() }
    }

    private fun stopBrowse() {
        browsers.forEach { it.stop() }
        browsers = emptyList()
        browseDelegate?.stop()
        browseDelegate = null
    }
}
