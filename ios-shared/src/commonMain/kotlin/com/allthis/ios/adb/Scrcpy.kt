package com.allthis.ios.adb

import com.allthis.ios.data.Digests

/**
 * Protocolo de scrcpy 5.1 (Genymobile, Apache 2.0), leído de su código público. El programa que se ejecuta en el TV es el oficial, sin
 * cambios; aquí está escrito de nuevo el lado del iPhone. La versión va fijada: cliente y servidor tienen que ser la misma.
 */
internal object Scrcpy {
    const val version = "5.1"
    const val resource = "files/scrcpy-server-v5.1"
    const val sha256 = "7adb82c9634e015df3b34d7eef44a2a0fde4cd2a5d302a886e438e47f15c1739"
    /** Un nombre por uso: al limpiar uno no se toca el que acaba de enviarse. */
    fun remotePath(id: Int) = "/data/local/tmp/allthis-scrcpy-${scidText(id)}.jar"

    /** Solo se envía al TV el archivo oficial, byte a byte. */
    fun isOfficial(bytes: ByteArray) = Digests.sha256(bytes).equals(sha256, ignoreCase = true)

    fun socket(scid: Int) = "localabstract:scrcpy_" + scidText(scid)
    private fun scidText(scid: Int): String { require(scid >= 0); return scid.toString(16).padStart(8, '0') }

    /**
     * Sin sonido y sin portapapeles: scrcpy, por defecto, manda al cliente lo que se copia en el equipo, y aquí no hace falta.
     * El programa se borra solo del TV al arrancar.
     */
    fun start(scid: Int, video: Boolean) = ShellCommand("scrcpy", listOf(
        "CLASSPATH=${remotePath(scid)}", "app_process", "/", "com.genymobile.scrcpy.Server", version,
        "scid=${scidText(scid)}", "log_level=info", "tunnel_forward=true", "audio=false", "video=$video", "control=true", "clipboard_autosync=false",
    ) + if (video) listOf("video_codec=h264", "max_size=1280", "max_fps=30", "video_bit_rate=4000000") else emptyList())

    fun remove(id: Int) = ShellCommand("rm-scrcpy", listOf("rm", "-f", remotePath(id)))

    /** El mismo programa también sabe decir cómo se llama cada aplicación. Escribe la lista y termina. */
    fun listApps(id: Int) = ShellCommand("scrcpy-apps", listOf("CLASSPATH=${remotePath(id)}", "app_process", "/", "com.genymobile.scrcpy.Server", version, "list_apps=true"))

    private val row = Regex("^ [*-] (.*\\S) {2,}(\\S+)$")
    private val longName = Regex("^ [*-] (.*\\S)\\s*$")
    /** « - Nombre      paquete»; si el nombre no cabe en la columna, el paquete va en la línea siguiente. */
    fun appNames(out: String): Map<String, String> {
        val names = LinkedHashMap<String, String>()
        var waiting: String? = null
        fun put(pkg: String, name: String) { if (PackageName.isValid(pkg)) names[pkg] = name.filterNot { it.isISOControl() }.trim().take(80) }
        for (line in out.split('\n').map { it.trimEnd('\r') }) {
            val name = waiting; waiting = null
            if (name != null && line.startsWith("    ") && PackageName.isValid(line.trim())) { put(line.trim(), name); continue }
            val m = row.find(line)
            if (m != null && PackageName.isValid(m.groupValues[2])) put(m.groupValues[2], m.groupValues[1]) else waiting = longName.find(line)?.groupValues?.get(1)
        }
        return names.filterValues { it.isNotBlank() }
    }
}

/** Lo que llega por el canal de vídeo. */
internal sealed interface ScrcpyEvent {
    data class Codec(val h264: Boolean) : ScrcpyEvent
    data class Size(val width: Int, val height: Int) : ScrcpyEvent
    class Packet(val config: Boolean, val key: Boolean, val ptsUs: Long, val data: ByteArray) : ScrcpyEvent
}

/** Separa los paquetes del canal de vídeo, lleguen cortados como lleguen. [preamble]: bytes iniciales que no son vídeo (aviso y nombre). */
internal class ScrcpyVideoParser(private var preamble: Int) {
    private var buf = ByteArray(64 * 1024)
    private var from = 0
    private var to = 0
    private var codecRead = false

    fun feed(chunk: ByteArray): List<ScrcpyEvent> {
        if (to + chunk.size > buf.size) {
            val need = to - from + chunk.size
            val next = if (need > buf.size) ByteArray(maxOf(need, buf.size * 2)) else buf
            buf.copyInto(next, 0, from, to)
            buf = next; to -= from; from = 0
        }
        chunk.copyInto(buf, to); to += chunk.size
        val out = ArrayList<ScrcpyEvent>()
        while (true) out += one() ?: break
        return out
    }

    private fun one(): ScrcpyEvent? {
        if (preamble > 0) { val n = minOf(preamble, to - from); from += n; preamble -= n; if (preamble > 0) return null }
        if (!codecRead) {
            if (to - from < 4) return null
            val id = int(from); from += 4; codecRead = true
            // 0 y 1: el TV no puede dar el vídeo.
            if (id == 0 || id == 1) throw AdbUnavailableException("Este TV no puede enviar la imagen de su pantalla")
            return ScrcpyEvent.Codec(id == h264)
        }
        if (to - from < 12) return null
        val head = int(from)
        if (head < 0) { // primer bit a 1: tamaño nuevo, sin datos detrás
            val e = ScrcpyEvent.Size(int(from + 4), int(from + 8))
            if (e.width !in 1..maxSide || e.height !in 1..maxSide) throw AdbUnavailableException("Respuesta no válida del equipo")
            from += 12
            return e
        }
        val size = int(from + 8)
        if (size !in 1..maxPacket) throw AdbUnavailableException("Respuesta no válida del equipo")
        if (to - from < 12 + size) return null
        val pts = ((head and 0x1FFFFFFF).toLong() shl 32) or (int(from + 4).toLong() and 0xFFFFFFFFL)
        val e = ScrcpyEvent.Packet(head and 0x40000000 != 0, head and 0x20000000 != 0, pts, buf.copyOfRange(from + 12, from + 12 + size))
        from += 12 + size
        return e
    }

    private fun int(o: Int) = (0..3).fold(0) { a, k -> (a shl 8) or (buf[o + k].toInt() and 0xFF) }

    companion object {
        const val h264 = 0x68323634
        const val maxPacket = 8 * 1024 * 1024
        private const val maxSide = 16_384
        /** Aviso de conexión (1) y nombre del equipo (64). */
        const val preambleSize = 65
    }
}

/** H.264 tal como sale de Android (Annex B, con marcas 00 00 01) al formato que pide iOS (cada trozo con su longitud delante). */
internal object H264 {
    const val sps = 7
    const val pps = 8

    /** Inicio y fin de cada NAL, sin la marca. */
    fun nals(b: ByteArray): List<IntRange> {
        val starts = ArrayList<Pair<Int, Int>>() // inicio de la marca, inicio del NAL
        var i = 0
        while (i + 2 < b.size) {
            if (b[i].toInt() == 0 && b[i + 1].toInt() == 0 && b[i + 2].toInt() == 1) { starts += i to i + 3; i += 3 } else i++
        }
        return starts.mapIndexedNotNull { k, (_, s) ->
            var e = if (k + 1 < starts.size) starts[k + 1].first else b.size
            while (e > s && b[e - 1].toInt() == 0) e-- // ceros de relleno y el primero de las marcas de 4 bytes
            (s until e).takeIf { e > s }
        }
    }

    fun type(b: ByteArray, nal: IntRange) = b[nal.first].toInt() and 0x1F

    fun parameter(b: ByteArray, type: Int): ByteArray? = nals(b).firstOrNull { type(b, it) == type }?.let { b.copyOfRange(it.first, it.last + 1) }

    /** El cuadro para iOS, sin los parámetros (van aparte) ni los separadores. Vacío si no trae imagen. */
    fun avcc(b: ByteArray): ByteArray {
        val keep = nals(b).filter { type(b, it) !in listOf(sps, pps, 9) }
        val out = ByteArray(keep.sumOf { 4 + it.last + 1 - it.first })
        var o = 0
        keep.forEach { r ->
            val n = r.last + 1 - r.first
            for (k in 0..3) out[o + k] = (n ushr (24 - 8 * k)).toByte()
            b.copyInto(out, o + 4, r.first, r.last + 1)
            o += 4 + n
        }
        return out
    }
}

/** Órdenes para el TV por el canal de control (números con el byte alto delante). */
internal object ScrcpyControl {
    enum class Touch(val code: Int) { Down(0), Up(1), Move(2) }

    private class Out(size: Int) {
        val bytes = ByteArray(size)
        private var o = 0
        fun put(value: Long, n: Int) = apply { for (k in n - 1 downTo 0) bytes[o++] = (value ushr (8 * k)).toByte() }
        fun put(b: ByteArray) = apply { b.copyInto(bytes, o); o += b.size }
    }

    /** Un dedo en ([x], [y]) del vídeo de [width]×[height]. Si el tamaño ya no es el actual, el TV lo ignora. */
    fun touch(action: Touch, x: Int, y: Int, width: Int, height: Int): ByteArray = Out(32)
        .put(2, 1).put(action.code.toLong(), 1).put(finger, 8).put(x.toLong(), 4).put(y.toLong(), 4).put(width.toLong(), 2).put(height.toLong(), 2)
        .put(if (action == Touch.Up) 0 else 0xFFFF, 2).put(0, 4).put(0, 4).bytes

    /** Pone [text] en el portapapeles del TV y, si [paste], lo pega donde esté el cursor. El TV contesta con el mismo [seq]. */
    fun setClipboard(seq: Long, text: String, paste: Boolean): ByteArray = text.encodeToByteArray().let { t ->
        Out(14 + t.size).put(9, 1).put(seq, 8).put(if (paste) 1 else 0, 1).put(t.size.toLong(), 4).put(t).bytes
    }

    /** Pide un cuadro completo: hace falta al empezar a dibujar o si se pierde uno. */
    fun resetVideo() = byteArrayOf(17)

    fun mouseCreate(): ByteArray = Out(1 + 6 + 1 + mouseName.size + 2 + mouseDescriptor.size)
        .put(12, 1).put(mouseId, 2).put(0, 2).put(0, 2).put(mouseName.size.toLong(), 1).put(mouseName).put(mouseDescriptor.size.toLong(), 2).put(mouseDescriptor).bytes

    /** Movimiento y rueda relativos, de -127 a 127. [buttons]: 1 principal, 2 secundario. */
    fun mouseInput(buttons: Int, dx: Int, dy: Int, wheel: Int): ByteArray = Out(1 + 2 + 2 + 4)
        .put(13, 1).put(mouseId, 2).put(4, 2).put(buttons.toLong(), 1).put(dx.coerceIn(-127, 127).toLong(), 1).put(dy.coerceIn(-127, 127).toLong(), 1).put(wheel.coerceIn(-127, 127).toLong(), 1).bytes

    private const val finger = -2L // POINTER_ID_GENERIC_FINGER
    private const val mouseId = 2L
    private val mouseName = "AllThis".encodeToByteArray()

    /** Ratón de tres botones con rueda, según la especificación HID 1.11 (apéndice E.10). */
    private val mouseDescriptor = intArrayOf(
        0x05, 0x01, 0x09, 0x02, 0xA1, 0x01, 0x09, 0x01, 0xA1, 0x00, // escritorio, ratón, puntero
        0x05, 0x09, 0x19, 0x01, 0x29, 0x03, 0x15, 0x00, 0x25, 0x01, 0x95, 0x03, 0x75, 0x01, 0x81, 0x02, // tres botones
        0x95, 0x01, 0x75, 0x05, 0x81, 0x01, // relleno hasta un byte
        0x05, 0x01, 0x09, 0x30, 0x09, 0x31, 0x09, 0x38, 0x15, 0x81, 0x25, 0x7F, 0x75, 0x08, 0x95, 0x03, 0x81, 0x06, // X, Y y rueda
        0xC0, 0xC0,
    ).map { it.toByte() }.toByteArray()
}
