package com.allthis.ios.adb

// Device Tools (16-dic, 0.16.0): órdenes nuevas para archivos, permisos, grabación y «Optimizar mi TV».
// Siguen la misma regla: lista cerrada, argumentos validados y entrecomillados. No existe una orden libre.

/** Rutas del almacenamiento del TV que se pueden ver y tocar: /sdcard y las memorias USB (/storage/XXXX-XXXX). */
internal object TvPath {
    const val home = "/sdcard"
    private val usb = Regex("^/storage/[A-Za-z0-9-]{4,40}$")
    /** Carpetas que Android espera encontrar: se miran, pero no se borran ni se renombran. */
    private val standard = setOf("Android", "DCIM", "Download", "Movies", "Music", "Pictures", "Documents", "Alarms", "Notifications", "Ringtones", "Podcasts")

    fun root(path: String): String? = when {
        path == home || path.startsWith("$home/") -> home
        else -> path.split('/').take(3).joinToString("/").takeIf { usb.matches(it) && it !in setOf("/storage/emulated", "/storage/self") }
    }

    fun isValid(path: String): Boolean = path.length in 2..1000 && root(path) != null && path.none { it.isISOControl() } &&
        path.split('/').drop(1).none { it.isEmpty() || it == "." || it == ".." }
    /** Lo que se puede mirar: también la raíz del sistema. Cambiar, solo lo de [canChange]. */
    fun canLook(path: String): Boolean = path == "/" || isValid(path) || path.length in 2..1000 && path.startsWith("/") && path.none { it.isISOControl() } &&
        path.split('/').drop(1).none { it.isEmpty() || it == "." || it == ".." }
    fun require(path: String): String = path.also { require(isValid(it)) { "Esa ruta del TV no se puede usar" } }

    /** Nombre escrito por la persona para una carpeta o un archivo: null si vale, o el problema. */
    fun nameProblem(name: String): String? = when {
        name.isBlank() || name != name.trim() -> "Escribe un nombre, sin espacios al principio ni al final"
        name.length > 120 -> "El nombre es demasiado largo"
        name == "." || name == ".." || name.any { it.isISOControl() || it in "/\\:*?\"<>|" } -> "El nombre no puede llevar / \\ : * ? \" < > |"
        else -> null
    }

    /** ¿Se puede renombrar o borrar? Ni la raíz, ni las carpetas de Android, ni lo que guardan las aplicaciones en /Android. */
    fun canChange(path: String): Boolean {
        val r = root(path)?.takeIf { isValid(path) } ?: return false
        val inside = path.removePrefix(r).trim('/').split('/')
        return inside[0].isNotEmpty() && inside[0] != "Android" && !(inside.size == 1 && inside[0] in standard)
    }

    fun child(dir: String, name: String) = "${dir.trimEnd('/')}/$name"
    fun parent(path: String): String? = if (path == "/" || path == root(path)) null else path.substringBeforeLast('/').ifEmpty { "/" }
}

/** Un ajuste de Android que «Optimizar mi TV» puede cambiar. Solo estos, y solo con valores numéricos. */
internal enum class TvSetting(val key: String) {
    WindowAnimation("window_animation_scale"), TransitionAnimation("transition_animation_scale"), AnimatorDuration("animator_duration_scale");

    companion object {
        private val value = Regex("^[0-9]{1,2}(\\.[0-9]{1,4})?$")
        /** Un valor que se pueda volver a escribir tal cual. Lo raro no se acepta: no se podría restaurar. */
        fun validValue(v: String) = value.matches(v)
        fun of(key: String) = entries.firstOrNull { it.key == key }
    }
}

internal object TvCommands {
    private fun cmd(op: String, vararg argv: String) = ShellCommand(op, argv.toList())
    private fun pkg(name: String) = PackageName.require(name)

    // Mando
    /** La misma tecla varias veces con una sola orden: así la ruleta de volumen no se queda atrás. */
    fun keyTimes(key: TvKey, times: Int): ShellCommand { require(times in 1..MAX_TURN) { "Demasiadas pulsaciones" }; return ShellCommand("keyevent", listOf("input", "keyevent") + List(times) { key.code.toString() }) }
    const val MAX_TURN = 15
    fun longPress(key: TvKey) = cmd("keyevent-long", "input", "keyevent", "--longpress", key.code.toString())
    fun tap(x: Int, y: Int): ShellCommand {
        require(x in 0..10_000 && y in 0..10_000) { "Punto fuera de la pantalla" }
        return cmd("tap", "input", "tap", "$x", "$y")
    }

    // Aplicaciones
    /** No hace nada: sirve para medir cuánto tarda el equipo en contestar. */
    fun echo() = cmd("echo", "echo", "ok")
    /** Memoria de cada proceso. Solo lectura; en un equipo lento tarda unos segundos. */
    fun memoryByApp() = cmd("meminfo", "dumpsys", "meminfo")
    fun activities() = cmd("activities", "dumpsys", "activity", "activities")
    fun processes() = cmd("ps", "ps", "-A", "-o", "NAME")
    fun diskStats() = cmd("diskstats", "dumpsys", "diskstats")
    fun clearData(name: String) = cmd("pm-clear", "pm", "clear", pkg(name))
    fun apkPath(name: String) = cmd("pm-path", "pm", "path", pkg(name))
    // Iconos: solo lectura, y solo de los APK que ha dicho `pm path`.
    private fun apk(path: String): String { require(TvParsers.apkPaths("package:$path") == listOf(path)) { "Ruta no válida" }; return path }
    fun fileSize(path: String) = cmd("apk-size", "stat", "-c", "%s", apk(path))
    /** [count] bloques de 64 KB desde el bloque [from]. Lo que `dd` cuenta de sí mismo se descarta para no mezclarlo con los datos. */
    fun readPart(path: String, from: Long, count: Int): ShellCommand {
        require(from >= 0 && count in 1..1000) { "Trozo no válido" }
        return cmd("apk-part", "sh", "-c", "dd if=${apk(path)} bs=${RemoteApk.block} skip=$from count=$count 2>/dev/null")
    }
    private val permission = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")
    fun permission(name: String, perm: String, grant: Boolean): ShellCommand {
        require(permission.matches(perm) && perm.length < 200) { "Permiso no válido" }
        return cmd("pm-permission", "pm", if (grant) "grant" else "revoke", pkg(name), perm)
    }
    // Instalar en varias partes: todas entran juntas al cerrar la sesión, o ninguna.
    fun partPath(i: Int): String { require(i in 0..99); return "/data/local/tmp/allthis-instalar-$i.apk" }
    fun installCreate() = cmd("install-create", "pm", "install-create", "-r")
    fun installWrite(session: Int, i: Int, size: Int): ShellCommand { require(session >= 0 && size > 0); return cmd("install-write", "pm", "install-write", "-S", "$size", "$session", "$i.apk", partPath(i)) }
    fun installCommit(session: Int): ShellCommand { require(session >= 0); return cmd("install-commit", "pm", "install-commit", "$session") }
    fun installAbandon(session: Int): ShellCommand { require(session >= 0); return cmd("install-abandon", "pm", "install-abandon", "$session") }
    fun removePart(i: Int) = cmd("rm-part", "rm", "-f", partPath(i))

    // Multimedia, canales y salvapantallas
    fun mediaSessions() = cmd("media-session", "dumpsys", "media_session")
    fun channels() = cmd("channels-list", "content", "query", "--uri", "content://android.media.tv/channel", "--projection", "_id:display_number:display_name:type")
    fun openChannel(id: Long): ShellCommand { require(id > 0); return cmd("channel-open", "am", "start", "-a", "android.intent.action.VIEW", "-d", "content://android.media.tv/channel/$id") }
    fun screensaver() = cmd("screensaver", "am", "start", "-n", "com.android.systemui/.Somnambulator")

    /**
     * Texto del campo abierto. `uiautomator` solo sabe escribir en un archivo: el propio TV lo enseña y lo borra en la misma orden, también
     * si se corta la conexión a mitad. Texto fijo, sin nada escrito por la persona.
     */
    private const val screenTemp = "/data/local/tmp/allthis-texto.xml"
    fun readScreen() = cmd("ui-read", "sh", "-c", "trap 'rm -f $screenTemp' EXIT; trap 'exit 1' HUP INT TERM PIPE; umask 077; uiautomator dump $screenTemp >/dev/null 2>&1 && cat $screenTemp")
    const val eraseStep = 50
    /** Va al final del campo y borra [n] letras hacia atrás. */
    fun erase(n: Int): ShellCommand { require(n in 1..eraseStep); return ShellCommand("erase", listOf("input", "keyevent", "123") + List(n) { "67" }) }

    /** Pide a Android que vacíe las cachés hasta tener ese espacio libre. Solo borra temporales. */
    fun trimCaches() = cmd("trim-caches", "pm", "trim-caches", "999999999999")

    // Archivos: nunca con -r, para que una carpeta con cosas dentro no se pueda borrar de golpe.
    fun mkdir(path: String) = cmd("mkdir", "mkdir", TvPath.require(path))
    fun move(from: String, to: String) = cmd("mv", "mv", "-n", TvPath.require(from), TvPath.require(to))
    /** -n: nunca escribe encima de lo que ya exista. Solo archivos sueltos (sin -r). */
    fun copy(from: String, to: String) = cmd("cp", "cp", "-n", TvPath.require(from), TvPath.require(to))
    /** Compara el contenido byte a byte: sale 0 si son iguales y 1 si no. Otro número es que el TV no ha podido comparar. */
    fun compare(a: String, b: String) = cmd("cmp", "cmp", "-s", TvPath.require(a), TvPath.require(b))
    fun removeFile(path: String) = cmd("rm", "rm", "-f", TvPath.require(path))
    fun removeEmptyDir(path: String) = cmd("rmdir", "rmdir", TvPath.require(path))
    /** Para distinguir una carpeta vacía de una que el TV no deja leer: en ese caso no sale 0. */
    fun listAll(path: String) = cmd("ls-all", "ls", "-A", TvPath.require(path))
    fun storages() = cmd("ls-storage", "ls", "/storage")

    // Grabación: a una ruta fija temporal, que se borra después.
    const val recordTemp = "/data/local/tmp/allthis-grabacion.mp4"
    fun record(seconds: Int): ShellCommand {
        require(seconds in 1..180) { "Duración no válida" }
        return cmd("screenrecord", "screenrecord", "--time-limit", "$seconds", "--bit-rate", "4000000", recordTemp)
    }
    fun removeRecord() = cmd("rm-record", "rm", "-f", recordTemp)

    // Monitor
    fun netDev() = cmd("net-dev", "cat", "/proc/net/dev")

    // Diagnóstico de «Optimizar mi TV» (solo lectura)
    private fun query(op: String, what: String, vararg filter: String) = ShellCommand(op, listOf("cmd", "package", what, "--brief") + filter)
    private const val main = "android.intent.action.MAIN"
    fun features() = cmd("features", "pm", "list", "features")
    fun currentUser() = cmd("current-user", "am", "get-current-user")
    fun currentHome() = query("home", "resolve-activity", "-a", main, "-c", "android.intent.category.HOME")
    fun homes() = query("homes", "query-activities", "-a", main, "-c", "android.intent.category.HOME")
    fun icons() = query("icons", "query-activities", "-a", main, "-c", "android.intent.category.LEANBACK_LAUNCHER")
    fun tvInputs() = query("tv-inputs", "query-services", "-a", "android.media.tv.TvInputService")
    fun keyboards() = query("keyboards", "query-services", "-a", "android.view.InputMethod")
    fun settingsScreens() = query("settings-screens", "query-activities", "-a", "android.settings.SETTINGS")
    fun channelViewers() = query("channels", "query-activities", "-a", "android.intent.action.VIEW", "-t", "vnd.android.cursor.item/channel")
    /** Ajustes que dicen qué servicios están en uso ahora mismo. */
    val inUseSettings = mapOf(
        "default_input_method" to "Es el teclado que usa el TV",
        "enabled_accessibility_services" to "Es un servicio de accesibilidad activo",
        "screensaver_components" to "Es el salvapantallas activo",
        "enabled_notification_listeners" to "Gestiona las notificaciones",
        "voice_interaction_service" to "Es el asistente de voz activo",
    )
    fun secure(key: String): ShellCommand {
        require(key in inUseSettings) { "Ajuste no permitido" }
        return cmd("settings-secure", "settings", "get", "secure", key)
    }

    // Ajustes reversibles
    fun getSetting(s: TvSetting) = cmd("settings-get", "settings", "get", "global", s.key)
    fun putSetting(s: TvSetting, value: String): ShellCommand {
        require(TvSetting.validValue(value)) { "Valor no válido" }
        return cmd("settings-put", "settings", "put", "global", s.key, value)
    }
    /** Para dejar sin valor un ajuste que no lo tenía. */
    fun deleteSetting(s: TvSetting) = cmd("settings-delete", "settings", "delete", "global", s.key)
}
