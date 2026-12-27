package com.allthis.ios.data

import java.io.File
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.net.URI
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import javax.swing.SwingUtilities

/**
 * En el ordenador (pruebas): implementación real con Java y ganchos para fijar las respuestas. Con un gancho puesto,
 * responde en el acto (sin hilos), como [Net].
 */
actual object NetProbe {
    var fakeInterfaces: List<NetInterface>? = null
    var fakeResolve: ((String) -> List<String>?)? = null
    var fakeTcp: ((String, Int) -> TcpOutcome)? = null
    /** Resolución de nombres que contesta cuando la prueba quiera. */
    var fakeResolveLater: ((String, (List<String>?) -> Unit) -> Unit)? = null
    /** Como [fakeTcp], pero contesta cuando la prueba quiera (respuestas tardías). */
    var fakeTcpLater: ((String, Int, (TcpOutcome) -> Unit) -> Unit)? = null
    var fakeHead: ((String) -> Int?)? = null
    var fakeTls: ((String, Int) -> TlsRaw?)? = null
    /** Pruebas: el certificado llega cuando la prueba lo dice. */
    var slowTls: ((() -> Unit) -> Unit)? = null
    var fakeBrowse: List<BonjourService>? = null
    /** Pruebas: veces que se paró la búsqueda. */
    var browseStops = 0
    /** Aviso de Bonjour de la búsqueda en curso, para mandarle anuncios cuando la prueba quiera (anuncios tardíos). */
    var browseFound: ((BonjourService) -> Unit)? = null
    val tcpLog = java.util.Collections.synchronizedList(mutableListOf<Pair<String, Int>>())

    private fun bg(work: () -> Unit) = Thread(work).apply { isDaemon = true }.start()
    private fun main(f: () -> Unit) = SwingUtilities.invokeLater(f)

    actual fun interfaces(): List<NetInterface> = fakeInterfaces ?: runCatching {
        NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }.flatMap { ni ->
            ni.interfaceAddresses.map { a -> NetInterface(ni.name, a.address.hostAddress.substringBefore('%'), a.networkPrefixLength.toInt(), a.address is java.net.Inet6Address) }
        }
    }.getOrDefault(emptyList())

    actual fun resolve(host: String, onResult: (List<String>?, String?) -> Unit) {
        fakeResolveLater?.let { f -> f(host) { r -> onResult(r, if (r == null) "No se encontró ese nombre." else null) }; return }
        fakeResolve?.let { f -> val r = f(host); onResult(r, if (r == null) "No se encontró ese nombre." else null); return }
        bg {
            val r = runCatching { InetAddress.getAllByName(host).map { it.hostAddress } }.getOrNull()
            main { onResult(r, if (r == null) "No se encontró ese nombre." else null) }
        }
    }

    actual fun tcp(host: String, port: Int, timeoutMs: Int, bannerWaitMs: Int, onResult: (TcpOutcome) -> Unit) {
        tcpLog += host to port
        fakeTcp?.let { onResult(it(host, port)); return }
        fakeTcpLater?.let { it(host, port, onResult); return }
        // En el PC las pruebas nunca tocan la red de casa: sin un doble, una IP privada no se intenta (127.0.0.1 sí, para los servidores de prueba).
        if (com.allthis.ios.data.NetPolicy.classify(host) == com.allthis.ios.data.AddrClass.PRIVATE) { main { onResult(TcpOutcome(false, null, "Sin respuesta")) }; return }
        bg {
            val t0 = System.nanoTime()
            val r = try {
                Socket().use { s ->
                    s.connect(InetSocketAddress(host, port), timeoutMs)
                    val ms = (System.nanoTime() - t0) / 1_000_000
                    val banner = if (bannerWaitMs > 0) runCatching {
                        s.soTimeout = bannerWaitMs
                        val buf = ByteArray(Banner.MAX_BYTES)
                        val n = s.getInputStream().read(buf)
                        if (n > 0) Banner.clean(buf.copyOf(n)) else null
                    }.getOrNull() else null
                    TcpOutcome(true, ms, null, banner)
                }
            } catch (e: java.net.SocketTimeoutException) { TcpOutcome(false, null, "Sin respuesta") } catch (e: Exception) { TcpOutcome(false, null, "Rechazada") }
            main { onResult(r) }
        }
    }

    actual fun httpHead(url: String, timeoutMs: Int, onResult: (Int?, String?) -> Unit) {
        fakeHead?.let { val c = it(url); onResult(c, if (c == null) "Sin respuesta" else null); return }
        bg {
            val c = runCatching { (URI(url).toURL().openConnection() as HttpURLConnection).run { requestMethod = "HEAD"; connectTimeout = timeoutMs; readTimeout = timeoutMs; instanceFollowRedirects = false; responseCode } }.getOrNull()
            main { onResult(c, if (c == null) "Sin respuesta" else null) }
        }
    }

    actual fun tls(host: String, port: Int, onResult: (TlsRaw?, String?) -> Unit) {
        fakeTls?.let { f -> val go = { val r = f(host, port); onResult(r, if (r == null) "No se pudo conectar." else null) }; slowTls?.invoke(go) ?: go(); return }
        bg {
            val r = runCatching {
                (SSLSocketFactory.getDefault().createSocket() as SSLSocket).use { s ->
                    s.connect(InetSocketAddress(host, port), 8000); s.soTimeout = 8000
                    s.startHandshake()
                    TlsRaw(s.session.peerCertificates.map { it.encoded }, true, null)
                }
            }.getOrNull()
            main { onResult(r, if (r == null) "No se pudo completar el saludo TLS." else null) }
        }
    }

    actual fun browse(types: List<String>, onFound: (BonjourService) -> Unit, onError: (String) -> Unit): () -> Unit {
        val list = fakeBrowse ?: run { onError("Bonjour no está disponible en el ordenador."); return {} }
        browseFound = onFound
        list.filter { s -> types.any { s.type.startsWith(it) } }.forEach(onFound)
        return { browseStops++ }
    }
}

actual object Downloader {
    /** Pruebas: bytes que «llegan» por URL (null = falla la conexión). */
    var fake: ((String) -> ByteArray?)? = null
    val cancelled = mutableSetOf<String>()
    /** Pruebas: deja las descargas «en curso» (a medias) hasta que se cancelan o se llama a [release]. */
    var hold = false
    private val held = LinkedHashMap<String, () -> Unit>()
    private val heldDone = HashMap<String, (String?) -> Unit>()

    fun release() { val l = held.values.toList(); held.clear(); heldDone.clear(); l.forEach { it() } }

    actual fun start(id: String, url: String, dest: String, maxBytes: Long, progress: (Long, Long) -> Unit, done: (String?) -> Unit) {
        if (!url.startsWith("https://")) { done("Solo se descargan enlaces https."); return }
        val f = fake ?: run { done("Sin descargas reales en las pruebas."); return }
        if (hold) {
            progress(1, -1)
            heldDone[id] = done
            held[id] = { hold = false; start(id, url, dest, maxBytes, progress, done) }
            return
        }
        if (id in cancelled) { done(DownloadQueue.CANCELLED); return }
        val bytes = f(url) ?: run { done("No se pudo descargar."); return }
        if (bytes.size > maxBytes) { done("Supera el límite de tamaño."); return }
        File(dest).apply { parentFile.mkdirs() }.writeBytes(bytes)
        progress(bytes.size.toLong(), bytes.size.toLong())
        done(null)
    }

    /** Pruebas: descargas pedidas «solo con Wi-Fi». */
    val unmetered = mutableSetOf<String>()

    actual fun startUnmetered(id: String, url: String, dest: String, maxBytes: Long, progress: (Long, Long) -> Unit, done: (String?) -> Unit) {
        unmetered += id
        start(id, url, dest, maxBytes, progress, done)
    }

    actual fun cancel(id: String) {
        cancelled += id
        held.remove(id)
        heldDone.remove(id)?.invoke(DownloadQueue.CANCELLED)
    }
}

internal actual object MainThread {
    actual fun post(f: () -> Unit) = SwingUtilities.invokeLater(f)
}

actual object LocalNotice {
    val posted = mutableListOf<Triple<String, String, String>>()
    actual fun post(id: String, title: String, body: String) { posted += Triple(id, title, body) }
}
