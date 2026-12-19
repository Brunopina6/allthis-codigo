package com.allthis.ios.adb

import com.allthis.ios.data.MainThread
import com.allthis.ios.data.MediaSave
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Lo que suena o se ve en una aplicación del TV, según ella misma. */
internal data class TvNow(val pkg: String, val playing: Boolean, val title: String)
internal data class TvChannel(val id: Long, val number: String, val name: String)

internal data class TvPlusState(
    /** null = todavía no se ha mirado. */
    val now: List<TvNow>? = null,
    val channels: List<TvChannel>? = null,
    /** El texto del campo abierto en el TV, tal como se leyó. */
    val field: String? = null,
    /** Consola libre: apagada en cada conexión hasta que se acepta el aviso. */
    val freeConsole: Boolean = false,
    /** Orden y lo que ha contestado. Solo en memoria. */
    val output: Pair<String, String>? = null,
)

/** Device Tools (19-dic): multimedia, canales, salvapantallas, texto del TV, consola libre y guardar en Fotos. */
internal class TvPlus(private val c: DeviceToolsController) {
    private val _state = MutableStateFlow(TvPlusState())
    val state: StateFlow<TvPlusState> = _state.asStateFlow()
    fun reset() { _state.value = TvPlusState() }

    // ---------- Multimedia, canales y salvapantallas ----------

    fun loadNow() = c.withAdb(null) { a ->
        val r = a.shell(TvCommands.mediaSessions())
        if (r.exitCode != 0) return@withAdb c.say("El TV no dice qué se está reproduciendo")
        _state.update { it.copy(now = TvPlusParsers.now(r.output)) }
    }

    fun loadChannels() = c.withAdb("Leyendo los canales") { a ->
        val r = a.shell(TvCommands.channels())
        if (!r.ok) return@withAdb c.say("El TV no deja leer su lista de canales")
        _state.update { it.copy(channels = TvPlusParsers.channels(r.output)) }
    }
    fun hideChannels() = _state.update { it.copy(channels = null) }

    fun openChannel(ch: TvChannel) = c.withAdb("Abriendo ${ch.name}") { a ->
        if (!a.shell(TvCommands.openChannel(ch.id)).ok) c.say("El TV no ha podido abrir ese canal")
    }

    fun screensaver() = c.withAdb(null) { a ->
        if (!a.shell(TvCommands.screensaver()).ok) c.say("Este TV no deja abrir el salvapantallas. Prueba «Apagar pantalla».")
    }

    // ---------- Texto del campo abierto ----------

    /** Lo que describe la pantalla solo pasa por memoria: de ahí se queda el campo y lo demás se olvida. */
    private suspend fun field(a: AdbClient): TvField? = TvPlusParsers.field(a.shell(TvCommands.readScreen(), TvExtras.longMs).output)

    /** Lee el campo de texto que tiene abierto el TV. Solo al pedirlo, y solo ese campo. */
    fun readText() = c.withAdb("Leyendo el texto del TV") { a ->
        val f = field(a)
        when {
            f == null -> c.say("No se ve ningún campo de texto abierto en el TV. Entra en él y prueba otra vez; si hay un vídeo en marcha, páralo.")
            f.secret -> c.say("Es una contraseña, o el TV no deja claro que no lo sea: no se lee.")
            else -> _state.update { it.copy(field = f.text) }
        }
    }
    fun dropText() = _state.update { it.copy(field = null) }

    /** Cambia lo que había por [text]. Antes se vuelve a mirar: si el campo ya no es el mismo, no se borra nada. @return el problema, o null. */
    fun replaceText(text: String): String? {
        val old = _state.value.field ?: return "Lee antes el texto"
        if (text.isNotEmpty()) c.textProblem(text)?.let { return it }
        if (old.length > maxErase) return "El texto del TV es demasiado largo para cambiarlo desde aquí"
        c.withAdb("Cambiando el texto") { a ->
            val f = field(a)
            if (f == null || f.secret || f.text != old) { dropText(); return@withAdb c.say("El campo ha cambiado en el TV. No se ha borrado nada: vuelve a leerlo.") }
            var left = old.length
            while (left > 0) { val n = minOf(left, TvCommands.eraseStep); a.shell(TvCommands.erase(n)); left -= n }
            if (text.isNotEmpty()) c.type(a, text)
            dropText()
        }
        return null
    }

    // ---------- Consola libre ----------

    fun askFreeConsole() = c.ask(
        "Con la consola libre puedes escribir cualquier orden de Android. Una orden equivocada puede borrar cosas o dejar el TV sin funcionar bien, y no se podrá deshacer desde aquí.\n\nUsa solo órdenes que entiendas, en un TV tuyo. Se pregunta antes de cada una y se apaga al desconectar.",
        "Activar",
    ) { _state.update { it.copy(freeConsole = true) } }

    /** @return el problema de la orden, o null si se ha preguntado. */
    fun askRun(text: String): String? {
        val cmd = text.trim()
        if (!_state.value.freeConsole) return "Activa antes la consola libre"
        FreeShell.problem(cmd)?.let { return it }
        c.ask("¿Ejecutar esto en ${c.activeDevice?.alias ?: "el TV"}?\n\n$cmd" + if (FreeShell.risky(cmd)) "\n\nAtención: puede borrar o cambiar cosas, y no se podrá deshacer." else "", "Ejecutar") {
            c.withAdb("Ejecutando") { a ->
                val r = a.shell(FreeShell.command(cmd))
                _state.update { it.copy(output = cmd to r.output.ifBlank { "(sin salida)" } + if (r.exitCode != 0) "\n(código ${r.exitCode})" else "") }
            }
        }
        return null
    }

    // ---------- Fotos y copiar ----------

    fun savePhoto(png: ByteArray) = MediaSave.toPhotos(png, video = false) { e -> MainThread.post { c.say(e ?: "Guardada en Fotos") } }
    fun saveVideo(mp4: ByteArray) = MediaSave.toPhotos(mp4, video = true) { e -> MainThread.post { c.say(e ?: "Guardado en Fotos") } }
    fun copyPhoto(png: ByteArray) { MediaSave.copyImage(png); c.say("Captura copiada") }

    companion object { const val maxErase = 500 }
}

/** Lo que escribe la persona en la consola libre. Va entero como un solo argumento de `sh -c`, tal como se le enseña antes. */
internal object FreeShell {
    fun problem(text: String): String? = when {
        text.isBlank() -> "Escribe una orden"
        text.length > 500 -> "Es demasiado larga"
        text.any { it.isISOControl() } -> "Escribe la orden en una sola línea"
        else -> null
    }
    private val danger = Regex("(^|[^a-z])(rm|rmdir|mv|dd|mkfs\\S*|reboot|uninstall|clear|format|wipe|put|delete|disable\\S*|hide|revoke|setprop|svc|stop|kill|recovery|bootloader|root|remount)([^a-z]|$)|>")
    fun risky(text: String) = danger.containsMatchIn(text.lowercase())
    fun command(text: String): ShellCommand { require(problem(text) == null) { "Orden no válida" }; return ShellCommand("libre", listOf("sh", "-c", text)) }
}

internal data class TvField(val text: String, val secret: Boolean)

internal object TvPlusParsers {
    private val pkg = Regex("^package=(\\S+)$")
    private val state = Regex("state=PlaybackState *\\{ *state=(?:[A-Z_]+\\()?(\\d+)")
    private val meta = Regex("^metadata: *(?:size=\\d+, *)?description=(.*)$")

    /** `dumpsys media_session`: cada sesión empieza por su `package=`. */
    fun now(out: String): List<TvNow> {
        val list = ArrayList<TvNow>()
        var p: String? = null; var active = false; var st = 0; var title = ""
        fun close() { p?.let { if (active && st in shown && list.none { l -> l.pkg == it }) list += TvNow(it, st == playing, title) }; p = null; active = false; st = 0; title = "" }
        for (raw in out.split('\n')) {
            val line = raw.trim()
            pkg.find(line)?.let { m -> close(); p = m.groupValues[1].takeIf(PackageName::isValid) }
            if (line.startsWith("active=")) active = line == "active=true"
            state.find(line)?.let { st = it.groupValues[1].toIntOrNull() ?: 0 }
            meta.find(line)?.let { m -> title = m.groupValues[1].split(", ").filter { it != "null" && it.isNotBlank() }.distinct().joinToString(" · ").filterNot { it.isISOControl() }.take(160) }
        }
        close()
        return list.sortedByDescending { it.playing }
    }
    private const val playing = 3
    /** En pausa, en marcha, avanzando, retrocediendo y cargando. */
    private val shown = setOf(2, 3, 4, 5, 6)

    private val row = Regex("^Row: \\d+ _id=(\\d+), display_number=(.*?), display_name=(.*), type=(.*)$")
    /** Solo emisoras: las filas de recomendaciones de la pantalla de inicio también están en esa tabla. */
    fun channels(out: String): List<TvChannel> = out.split('\n').mapNotNull { row.find(it.trim()) }
        .filter { it.groupValues[4] != "TYPE_PREVIEW" }
        .mapNotNull { m -> m.groupValues[1].toLongOrNull()?.let { id -> TvChannel(id, m.groupValues[2].takeIf { it != "NULL" }.orEmpty(), m.groupValues[3].takeIf { it != "NULL" && it.isNotBlank() } ?: "Canal sin nombre") } }
        .sortedWith(compareBy({ it.number.takeWhile(Char::isDigit).toIntOrNull() ?: Int.MAX_VALUE }, { it.name }))

    private val node = Regex("<node [^>]*>")
    /** El valor, o null si no está o está repetido. */
    private fun attr(n: String, k: String) = Regex(" $k=\"([^\"]*)\"").findAll(n).toList().singleOrNull()?.groupValues?.get(1)
    private val secretId = Regex("pass|contras|clave|(^|[^a-z])(pin|otp|cvv|cvc)([^a-z]|$)")
    private val dots = Regex("[•●∙·*]+")

    /**
     * El campo de texto con el cursor, de lo que describe `uiautomator dump`. Solo se da su texto si el TV dice claramente que no es una
     * contraseña: si falta el dato, está repetido, hay dos campos con cursor o lo parece, se trata como si lo fuera.
     */
    fun field(xml: String): TvField? {
        val found = node.findAll(xml).map { it.value }
            .filter { attr(it, "focused") == "true" && attr(it, "class").orEmpty().let { c -> c.endsWith("EditText") || c.endsWith("AutoCompleteTextView") } }.take(2).toList()
        val n = found.firstOrNull() ?: return null
        val text = attr(n, "text")
        val clear = found.size == 1 && attr(n, "password") == "false" && text != null && !dots.matches(text) && !secretId.containsMatchIn(attr(n, "resource-id").orEmpty().substringAfter('/').lowercase())
        return if (clear) TvField(unescape(text!!), false) else TvField("", true)
    }

    private val entity = Regex("&(#x?[0-9A-Fa-f]+|amp|lt|gt|quot|apos);")
    private fun unescape(s: String) = entity.replace(s) { m ->
        when (val k = m.groupValues[1]) {
            "amp" -> "&"; "lt" -> "<"; "gt" -> ">"; "quot" -> "\""; "apos" -> "'"
            else -> {
                val code = if (k.startsWith("#x")) k.drop(2).toIntOrNull(16) else k.drop(1).toIntOrNull()
                when {
                    code == null || code > 0x10FFFF -> m.value
                    code < 0x10000 -> code.toChar().toString()
                    else -> (code - 0x10000).let { charArrayOf((0xD800 + (it shr 10)).toChar(), (0xDC00 + (it and 0x3FF)).toChar()).concatToString() }
                }
            }
        }
    }
}
