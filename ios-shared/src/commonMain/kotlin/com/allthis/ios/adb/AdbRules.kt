package com.allthis.ios.adb

// Device Tools en el iPhone: reglas de seguridad llevadas tal cual desde core-devicetools (Android) a código común.
// TODO lo que se ejecuta en el TV sale de la lista blanca [AdbCommands]/[DiagCommand]: no existe shell libre.
// Todo es `internal`: nada de esto se publica en la cabecera del framework de iOS.

/**
 * Un comando de shell YA validado. Solo se obtiene de [AdbCommands] y [DiagCommand]. Cada argumento se entrecomilla
 * para `/system/bin/sh`, así que ni `;`, ni `|`, ni `$()` ni comillas pueden encadenar otra orden.
 */
internal class ShellCommand internal constructor(
    /** Nombre de la operación (para registros: nunca lleva argumentos del usuario). */
    val operation: String,
    val argv: List<String>,
) {
    /** Texto exacto que se envía al TV. */
    val text: String get() = argv.joinToString(" ") { ShellQuote.quote(it) }
    override fun toString(): String = text
    override fun equals(other: Any?) = other is ShellCommand && other.argv == argv
    override fun hashCode() = argv.hashCode()
}

/** Comillas de shell POSIX: lo que no es claramente inocuo va entre comillas simples (y `'` como `'\''`). */
internal object ShellQuote {
    private val safe = Regex("^[A-Za-z0-9_@%+=:,./-]+$")
    fun quote(arg: String): String = if (arg.isNotEmpty() && safe.matches(arg)) arg else "'" + arg.replace("'", "'\\''") + "'"
}

/** Nombre de paquete Android: segmentos que empiezan por letra, separados por punto, al menos dos. */
internal object PackageName {
    private val re = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")
    fun isValid(name: String): Boolean = name.length in 3..255 && re.matches(name)
    fun require(name: String): String = name.also { require(isValid(it)) { "Nombre de paquete no válido" } }
}

/** Teclas del mando (KeyEvent de Android). Solo estas: no se acepta un código arbitrario. */
internal enum class TvKey(val label: String, val code: Int) {
    Up("Arriba", 19), Down("Abajo", 20), Left("Izquierda", 21), Right("Derecha", 22), Ok("OK", 23),
    Home("Inicio", 3), Back("Atrás", 4), Menu("Menú", 82), PlayPause("Reproducir/pausa", 85),
    VolumeUp("Volumen +", 24), VolumeDown("Volumen −", 25), Mute("Silencio", 164),
    // 16-dic: mando completo.
    Num1("1", 8), Num2("2", 9), Num3("3", 10), Num4("4", 11), Num5("5", 12), Num6("6", 13), Num7("7", 14), Num8("8", 15), Num9("9", 16), Num0("0", 7),
    ChannelUp("Canal +", 166), ChannelDown("Canal −", 167), Source("Fuente", 178), Guide("Guía", 172), Info("Info", 165), Settings("Ajustes", 176), Search("Buscar", 84),
    Previous("Anterior", 88), Rewind("Retroceder", 89), Stop("Parar", 86), Forward("Avanzar", 90), Next("Siguiente", 87),
    Enter("Intro", 66), Delete("Borrar letra", 67), Sleep("Apagar pantalla", 223), Wake("Encender pantalla", 224), Power("Encender o apagar", 26),
}

internal enum class PackageScope(val flag: String?, val label: String) {
    User("-3", "De usuario"), System("-s", "De sistema"), All(null, "Todas"),
}

/** Por qué no se puede enviar un texto al teclado del TV. null = se puede. */
internal object TextInput {
    const val max = 200
    /** Tildes, eñes, emojis y «%» no caben en `input text`, pero se pueden pegar (Android 7 o posterior). */
    fun canPaste(text: String) = text.isNotEmpty() && text.length <= max && text.none { it.isISOControl() }
    fun problem(text: String): String? = when {
        text.isEmpty() -> "Escribe algo"
        text.length > max -> "Máximo $max caracteres"
        text.any { it.code !in 0x20..0x7E } -> "El teclado del TV por ADB solo admite letras sin tilde, números y signos básicos (sin ñ ni emojis)"
        '%' in text -> "El signo % no se puede enviar (Android lo usa para los espacios)"
        else -> null
    }
}

/** Nombre seguro para un archivo enviado a /sdcard/Download del TV. */
internal object RemotePath {
    const val downloadDir = "/sdcard/Download"
    /** Ruta fija para instalar un APK (se borra después). */
    const val installTemp = "/data/local/tmp/allthis-instalar.apk"

    /** «foto.jpg» → «foto-2.jpg» si ya hay una en el TV: nunca se escribe encima. */
    fun free(name: String, taken: Collection<String>): String {
        val used = taken.map { it.lowercase() }.toSet()
        if (name.lowercase() !in used) return name
        val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
        return generateSequence(2) { it + 1 }.map { name.substring(0, dot) + "-$it" + name.substring(dot) }.first { it.lowercase() !in used }
    }

    fun downloadTarget(fileName: String): String {
        val cleaned = fileName.substringAfterLast('/').substringAfterLast('\\')
            .map { if (it.isLetterOrDigit() && it.code < 128 || it == '.' || it == '-' || it == '_') it else '_' }
            .joinToString("").trimStart('.', '-').take(100)
        val name = if (cleaned.isBlank() || cleaned.all { it == '_' || it == '.' }) "archivo" else cleaned
        return "$downloadDir/$name"
    }
}

/**
 * La lista blanca de operaciones. TODO lo que se ejecuta en el TV sale de aquí, con argumentos validados.
 * La única excepción es [FreeShell]: la consola libre, apagada de entrada, que enseña y pregunta cada orden antes de enviarla.
 */
internal object AdbCommands {
    private fun cmd(op: String, vararg argv: String) = ShellCommand(op, argv.toList())
    private fun pkg(name: String) = PackageName.require(name)

    // Información y estado
    fun getprop() = cmd("getprop", "getprop")
    fun echoOk() = cmd("echo", "echo", "ok")

    // Mando
    fun keyEvent(key: TvKey) = cmd("keyevent", "input", "keyevent", key.code.toString())
    fun inputText(text: String): ShellCommand {
        TextInput.problem(text)?.let { throw IllegalArgumentException(it) }
        return cmd("input-text", "input", "text", text.replace(" ", "%s"))
    }

    // Aplicaciones
    fun listPackages(scope: PackageScope, withVersions: Boolean = true): ShellCommand =
        ShellCommand("pm-list", listOfNotNull("pm", "list", "packages", scope.flag, if (withVersions) "--show-versioncode" else null))
    /** `pm list packages -d|-e <pkg>`: para comprobar el estado de UN paquete tras desactivarlo o activarlo. */
    fun disabledFilter(name: String) = cmd("pm-list-disabled", "pm", "list", "packages", "-d", pkg(name))
    fun enabledFilter(name: String) = cmd("pm-list-enabled", "pm", "list", "packages", "-e", pkg(name))
    fun dumpsysPackage(name: String) = cmd("dumpsys-package", "dumpsys", "package", pkg(name))
    /** Abre la app con su lanzador de TV (LEANBACK) o, si no tiene, el normal. */
    fun launch(name: String, leanback: Boolean) = cmd(
        "launch", "monkey", "-p", pkg(name), "-c",
        if (leanback) "android.intent.category.LEANBACK_LAUNCHER" else "android.intent.category.LAUNCHER", "1",
    )
    fun forceStop(name: String) = cmd("force-stop", "am", "force-stop", pkg(name))
    /** Solo apps de usuario: quien llama debe comprobarlo con [UserAppGuard] (aquí se valida el nombre). */
    fun uninstallUserApp(name: String) = cmd("uninstall", "pm", "uninstall", pkg(name))
    /** Instala el APK subido a la ruta fija [RemotePath.installTemp] (nunca otra ruta). */
    fun installPushed() = cmd("install", "pm", "install", "-r", RemotePath.installTemp)
    fun removePushed() = cmd("rm-install", "rm", "-f", RemotePath.installTemp)

    // Optimización reversible
    fun disableUser(name: String) = cmd("disable-user", "pm", "disable-user", "--user", "0", pkg(name))
    fun enable(name: String) = cmd("enable", "pm", "enable", pkg(name))

    // Equipo
    fun reboot() = cmd("reboot", "reboot")
    /** Se ejecuta por `exec:` (salida binaria), no por el shell. */
    fun screencap() = cmd("screencap", "screencap", "-p")

    // Monitor (solo lectura, como en Android)
    fun memInfo() = cmd("meminfo", "cat", "/proc/meminfo")
    fun cpuStat() = cmd("cpu-stat", "cat", "/proc/stat")
    fun storage() = cmd("df", "df", "-k", "/data")
    fun thermalService() = cmd("thermal", "dumpsys", "thermalservice")
    fun thermalZone0() = cmd("thermal-zone", "cat", "/sys/class/thermal/thermal_zone0/temp")
    fun battery() = cmd("battery", "dumpsys", "battery")
    fun uptime() = cmd("uptime", "uptime")
}

/** Consola de diagnóstico: solo estas órdenes de lectura. */
internal enum class DiagCommand(val label: String, val argv: List<String>) {
    Getprop("Propiedades (getprop)", listOf("getprop")),
    Uptime("Tiempo encendido (uptime)", listOf("uptime")),
    Df("Almacenamiento (df -h)", listOf("df", "-h")),
    Free("Memoria libre (free)", listOf("free")),
    Meminfo("Memoria (dumpsys meminfo)", listOf("dumpsys", "meminfo")),
    Battery("Energía (dumpsys battery)", listOf("dumpsys", "battery")),
    Thermal("Temperatura (dumpsys thermalservice)", listOf("dumpsys", "thermalservice")),
    PmUser("Apps de usuario (pm list packages -3)", listOf("pm", "list", "packages", "-3")),
    PmDisabled("Apps desactivadas (pm list packages -d)", listOf("pm", "list", "packages", "-d")),
    ;

    val command: ShellCommand get() = ShellCommand("diag-" + name.lowercase(), argv)
}

/** Solo se desinstala lo que el TV lista como app de usuario (`pm list packages -3`). */
internal object UserAppGuard {
    fun canUninstall(name: String, userPackages: Set<String>): Boolean = PackageName.isValid(name) && name in userPackages
}

/** Resultado de un comando en el TV. La salida NUNCA se escribe en registros. */
internal data class ShellResult(val exitCode: Int, val output: String) {
    /** Muchos comandos de `pm`/`am` devuelven 0 aunque fallen: también se mira el texto. */
    val ok: Boolean get() = exitCode == 0 && !failure.containsMatchIn(output)

    private companion object {
        val failure = Regex("(^|\\n)\\s*(Error|Failure|Exception|java\\.lang\\.|Unknown package|Security exception)", RegexOption.IGNORE_CASE)
    }
}

/** Ejecuta comandos de la lista blanca en el equipo conectado (el cliente ADB real o uno falso en las pruebas). */
internal interface AdbExecutor {
    suspend fun shell(command: ShellCommand): ShellResult
}

/** Fallo de comunicación con el equipo (no un fallo del comando). */
internal class AdbUnavailableException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Un equipo de la red local: IPv4 privada y puerto TCP. Solo se crea con [LanAddress.parse]. */
@ConsistentCopyVisibility
internal data class LanEndpoint internal constructor(val host: String, val port: Int) {
    /** Para registros y diagnósticos: nunca la IP completa (p. ej. «192.168.x.x»). */
    val masked: String get() = LanAddress.mask(host)
    override fun toString(): String = "$host:$port"
}

/**
 * Dirección de un TV o TV Box. Solo IPv4 escrita con números y en rangos privados (10/8, 172.16/12, 192.168/16);
 * puerto 1–65535 y, si no se escribe, 5555 (el de «Depuración por red» / `adb tcpip 5555`).
 */
internal object LanAddress {
    const val defaultPort = 5555

    sealed interface Result {
        data class Ok(val endpoint: LanEndpoint) : Result
        data class Error(val reason: String) : Result
    }

    fun parse(input: String, defaultPort: Int = LanAddress.defaultPort): Result {
        val s = input.trim()
        if (s.isEmpty()) return Result.Error("Escribe la IP del equipo, por ejemplo 192.168.1.50:5555")
        if (s.length > 21 || s.any { !(it in '0'..'9' || it == '.' || it == ':') }) {
            return Result.Error("Solo se admite una IPv4 de tu red local con números, por ejemplo 192.168.1.50:5555")
        }
        val parts = s.split(':')
        if (parts.size > 2) return Result.Error("Dirección no válida")
        val octets = parseIpv4(parts[0]) ?: return Result.Error("La IP no es válida")
        val port = if (parts.size == 2) {
            val p = parts[1]
            if (p.isEmpty() || p.length > 5 || (p.length > 1 && p.startsWith('0'))) return Result.Error("El puerto no es válido")
            p.toInt()
        } else defaultPort
        if (port !in 1..65535) return Result.Error("El puerto debe estar entre 1 y 65535")
        if (!isPrivate(octets)) return Result.Error("Solo se admiten IP privadas de tu red local (10.x, 172.16–31.x o 192.168.x). Las IP públicas se rechazan.")
        return Result.Ok(LanEndpoint(octets.joinToString("."), port))
    }

    /** Para direcciones que llegan del descubrimiento mDNS: el mismo filtro que la entrada manual. */
    fun fromDiscovered(host: String, port: Int): LanEndpoint? = (parse("$host:$port") as? Result.Ok)?.endpoint

    /** IPv4 estricta: 4 partes de 1–3 cifras, sin ceros a la izquierda (evita la lectura octal de «010»). */
    fun parseIpv4(s: String): IntArray? {
        val p = s.split('.')
        if (p.size != 4) return null
        val out = IntArray(4)
        for (i in 0..3) {
            val o = p[i]
            if (o.isEmpty() || o.length > 3 || o.any { it !in '0'..'9' }) return null
            if (o.length > 1 && o[0] == '0') return null
            val v = o.toInt()
            if (v > 255) return null
            out[i] = v
        }
        return out
    }

    fun isPrivate(o: IntArray): Boolean = when {
        o.size != 4 -> false
        o[0] == 10 -> true
        o[0] == 172 && o[1] in 16..31 -> true
        o[0] == 192 && o[1] == 168 -> true
        else -> false
    } && !(o[3] == 255 || o[3] == 0 && o[2] == 0 && o[1] == 0)

    /** «192.168.1.50» → «192.168.x.x». */
    fun mask(host: String): String {
        val o = parseIpv4(host) ?: return "equipo"
        return "${o[0]}.${o[1]}.x.x"
    }
}
