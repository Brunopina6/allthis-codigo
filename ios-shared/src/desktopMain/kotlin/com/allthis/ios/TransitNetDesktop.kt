package com.allthis.ios.data

import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/** En el ordenador: HttpURLConnection en un hilo; cortar la cierra. Las pruebas cambian `TransitRepo.startBytes`. */
actual object TransitNet {
    actual fun bytes(url: String, timeoutSeconds: Int, maxBytes: Int, onResult: (ByteArray?) -> Unit): () -> Unit {
        val cut = AtomicBoolean(false)
        val con = AtomicReference<java.net.HttpURLConnection?>(null)
        Thread {
            val bytes = runCatching {
                val h = (java.net.URI(url).toURL().openConnection() as java.net.HttpURLConnection).also { con.set(it) }
                h.connectTimeout = timeoutSeconds * 1000; h.readTimeout = timeoutSeconds * 1000
                if (h.responseCode !in 200..299) null
                else h.inputStream.use { s -> s.readNBytes(maxBytes + 1).takeIf { it.size <= maxBytes } }
            }.getOrNull()
            javax.swing.SwingUtilities.invokeLater { if (!cut.get()) onResult(bytes) }
        }.start()
        return { cut.set(true); con.get()?.disconnect() }
    }
}
