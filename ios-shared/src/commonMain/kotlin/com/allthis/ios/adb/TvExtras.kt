package com.allthis.ios.adb

import com.allthis.ios.data.FileIo
import com.allthis.ios.data.GitHub
import com.allthis.ios.data.NetProbe
import com.allthis.ios.data.Store
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.random.Random
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal enum class AppFilter(val label: String) { All("Todas"), Running("En marcha"), Disabled("Desactivadas"), System("Del sistema") }

/** Un archivo o una carpeta que se ha elegido para llevarlo a otra carpeta ([path] completo). */
internal data class PickedFile(val path: String, val file: TvFile) { val dir: String get() = path.substringBeforeLast('/') }

/** Una app abierta en detalle: sus permisos y lo que ocupa. */
internal data class AppDetail(val pkg: String, val permissions: List<AppPermission>)

internal data class TvExtrasState(
    // Archivos
    val dir: String = TvPath.home,
    val roots: List<String> = listOf(TvPath.home),
    /** null = todavía no se ha leído. */
    val files: List<TvFile>? = null,
    /** Archivo elegido para copiar o mover: se abre la carpeta de destino y se elige allí. */
    val picked: PickedFile? = null,
    // Aplicaciones
    val filter: AppFilter = AppFilter.All,
    val sizes: Map<String, AppSize> = emptyMap(),
    val running: Set<String> = emptySet(),
    val disabled: Set<String> = emptySet(),
    val detail: AppDetail? = null,
    /** Iconos leídos del TV en esta conexión. null = se ha mirado y no se puede sacar. */
    val icons: Map<String, AppIcon?> = emptyMap(),
    // Grabación: bytes del último vídeo, hasta que se comparte o se descarta
    val video: ByteArray? = null,
)

/**
 * Device Tools (16-dic, 0.16.0): archivos del TV, permisos y datos de las aplicaciones, grabación de pantalla y ajustes reversibles.
 * Usa la conexión, la fila de órdenes y las confirmaciones de [DeviceToolsController].
 */
internal class TvExtras(private val c: DeviceToolsController, private val store: Store, private val clock: () -> Long) {
    private val _state = MutableStateFlow(TvExtrasState())
    val state: StateFlow<TvExtrasState> = _state.asStateFlow()

    fun reset() { _state.value = TvExtrasState() }

    // ---------- Mando ----------

    fun longPress(k: TvKey) = c.withAdb(null) { a -> a.shell(TvCommands.longPress(k)) }

    /** Toca el TV en un punto de la última captura ([x], [y] en píxeles de esa imagen) y hace otra para ver el resultado. */
    fun tap(x: Int, y: Int) = c.withAdb("Tocando en el TV") { a ->
        if (!a.shell(TvCommands.tap(x, y)).ok) return@withAdb c.say("El TV no acepta toques en la pantalla. Usa el mando.")
        kotlinx.coroutines.delay(tapGapMs)
        c.captureWith(a)
    }

    // ---------- Archivos ----------

    fun openDir(path: String) {
        if (!TvPath.canLook(path)) return c.say("Esa carpeta no se puede abrir")
        c.withAdb("Abriendo la carpeta") { a ->
            if (_state.value.files == null) {
                val usb = TvParsers.usb(a.shell(TvCommands.storages()).output)
                _state.update { it.copy(roots = listOf(TvPath.home) + usb) }
            }
            show(a, path)
        }
    }

    private suspend fun show(a: AdbClient, path: String) {
        val list = a.list(path).sortedWith(compareBy<TvFile> { !it.dir }.thenBy { it.name.lowercase() })
        _state.update { it.copy(dir = path, files = list) }
    }

    fun up() { TvPath.parent(_state.value.dir)?.let(::openDir) }

    /** Trae un archivo del TV y abre la hoja de compartir para guardarlo donde la persona quiera. */
    fun download(f: TvFile) {
        if (f.dir) return
        if (f.size > maxPull) return c.say("Es demasiado grande para traerlo (máximo ${maxPull / (1024 * 1024)} MB)")
        val path = TvPath.child(_state.value.dir, f.name)
        c.withAdb("Trayendo ${f.name}") { a ->
            c.transfer(Transfer(f.name, f.size, 0))
            val (bytes, problem) = a.pull(path, maxPull) { n -> c.transferProgress(n) }
            if (bytes == null) { c.transferEnd(problem); return@withAdb c.say("No se ha podido traer: $problem") }
            c.transferEnd(null)
            com.allthis.ios.data.MainThread.post { FileIo.shareBytes(bytes, com.allthis.ios.data.SafeName.sanitize(f.name)) }
        }
    }

    /** @return el problema del nombre, o null si se ha pedido. */
    fun makeDir(name: String): String? {
        TvPath.nameProblem(name)?.let { return it }
        val dir = _state.value.dir
        if (!TvPath.isValid(dir)) return "Aquí solo se puede mirar"
        if (_state.value.files.orEmpty().any { it.name.equals(name, true) }) return "Ya hay algo con ese nombre"
        c.withAdb("Creando la carpeta") { a ->
            val r = a.shell(TvCommands.mkdir(TvPath.child(dir, name)))
            show(a, dir)
            if (!r.ok || _state.value.files.orEmpty().none { it.name == name && it.dir }) c.say("El TV no ha creado la carpeta")
        }
        return null
    }

    fun rename(f: TvFile, name: String): String? {
        TvPath.nameProblem(name)?.let { return it }
        val dir = _state.value.dir
        val from = TvPath.child(dir, f.name)
        if (!TvPath.canChange(from)) return "Esa carpeta la usa Android: no se puede cambiar"
        if (name == f.name) return null
        c.withAdb("Cambiando el nombre") { a ->
            // Se mira en el momento: nunca se escribe encima de otro archivo.
            if (a.list(dir).any { it.name.equals(name, true) && it.name != f.name }) { show(a, dir); return@withAdb c.say("Ya hay algo con ese nombre. No se ha cambiado nada.") }
            val r = a.shell(TvCommands.move(from, TvPath.child(dir, name)))
            show(a, dir)
            val now = _state.value.files.orEmpty().map { it.name }
            c.say(if (r.ok && name in now && f.name !in now) "Nombre cambiado" else "El TV no ha cambiado el nombre")
        }
        return null
    }

    /** Elige un archivo o una carpeta para llevarlo a otro sitio. Las carpetas de Android, no. */
    fun pick(f: TvFile) {
        val path = TvPath.child(_state.value.dir, f.name)
        if (f.link || !TvPath.isValid(path) || f.dir && !TvPath.canChange(path)) return
        _state.update { it.copy(picked = PickedFile(path, f)) }
    }

    fun dropPicked() = _state.update { it.copy(picked = null) }

    /**
     * Copia o mueve el archivo elegido a la carpeta abierta. Nunca escribe encima ni borra lo que no ha creado. Se copia dentro de una
     * carpeta provisional propia, de nombre único: `mkdir` falla si ya existe, así que lo que hay dentro es de esta operación. Se
     * comparan tamaño y contenido y solo entonces toma su nombre. Al mover, el original se borra lo último, después de volver a comparar
     * con el archivo definitivo. Ante cualquier duda (también si se corta a mitad), el original sigue donde estaba.
     */
    fun place(move: Boolean) {
        val p = _state.value.picked ?: return
        val dir = _state.value.dir
        val name = p.file.name
        val target = TvPath.child(dir, name)
        if (dir == p.dir) return c.say("Ya está en esta carpeta. Abre la de destino.")
        if (!TvPath.canChange(target)) return c.say("Esa carpeta la usa Android: elige otra")
        if (move && !TvPath.canChange(p.path)) return c.say("Ese archivo lo usa Android: se puede copiar, pero no mover")
        if (p.file.dir) {
            if (dir == p.path || dir.startsWith(p.path + "/")) return c.say("No se puede meter una carpeta dentro de ella misma")
            return c.withAdb(if (move) "Moviendo $name" else "Copiando $name") { a ->
                val r = try { TvFolders(a, cut = c::say) { total, sent -> c.transfer(Transfer(name, total, sent)) }.place(p.path, dir, move) } finally { c.transfer(null) }
                show(a, dir)
                if (r.done) dropPicked()
                c.say(r.message)
            }
        }
        c.withAdb(if (move) "Moviendo $name" else "Copiando $name") { a ->
            suspend fun file(folder: String) = a.list(folder).firstOrNull { it.name == name && !it.dir }
            val source = file(p.dir)
            if (source == null) { dropPicked(); return@withAdb c.say("Ese archivo ya no está donde estaba. No se ha cambiado nada.") }
            if (a.list(dir).any { it.name.equals(name, true) }) return@withAdb c.say("En esta carpeta ya hay algo con ese nombre. No se ha cambiado nada.")
            val temp = TvPath.child(dir, tempPrefix + Random.nextLong().toULong().toString(16))
            if (a.shell(TvCommands.mkdir(temp)).exitCode != 0) { show(a, dir); return@withAdb c.say("No se puede escribir en esta carpeta. El original sigue donde estaba.") }
            val part = TvPath.child(temp, name)
            // rmdir solo borra carpetas vacías: si alguien ha metido algo dentro, se queda.
            suspend fun clean() { a.shell(TvCommands.removeFile(part)); a.shell(TvCommands.removeEmptyDir(temp)); show(a, dir) }

            a.shell(TvCommands.copy(p.path, part), longMs)
            if (file(temp)?.size != source.size) { clean(); return@withAdb c.say("No se ha podido copiar entero: puede que no quede sitio. El original sigue donde estaba.") }
            // El tamaño no basta: el original puede haber cambiado mientras se copiaba.
            val compared = a.shell(TvCommands.compare(p.path, part), longMs).exitCode
            if (compared == 1) {
                clean()
                return@withAdb c.say("El archivo ha cambiado mientras se copiaba. No se ha dejado ninguna copia y el original sigue donde estaba: vuelve a probar.")
            }
            a.shell(TvCommands.move(part, target))
            // «mv -n» no avisa si otra aplicación acaba de crear ese nombre: se nota porque el provisional sigue ahí. Lo de ese nombre no es nuestro.
            val stuck = file(temp) != null
            clean()
            val placed = _state.value.files.orEmpty().firstOrNull { it.name == name }
            if (placed?.dir == true && !stuck) return@withAdb c.say("Acaba de aparecer una carpeta con ese nombre y la copia ha quedado dentro. El original sigue donde estaba.")
            if (stuck || placed?.size != source.size) return@withAdb c.say("El TV no ha podido poner el nombre a la copia: puede que acabe de aparecer otro archivo con ese nombre. El original sigue donde estaba.")
            dropPicked()
            if (compared != 0) return@withAdb c.say("Copiado, pero este TV no deja comparar el contenido: solo se ha mirado el tamaño." + if (move) " Por eso no se ha borrado el original: está en las dos carpetas." else "")
            if (!move) return@withAdb c.say("Copiado y comprobado")
            // Antes de borrar, el archivo definitivo otra vez: entre tanto han podido cambiar él o el original.
            val same = a.shell(TvCommands.compare(p.path, target), longMs).exitCode == 0
            if (!same || file(dir) != placed || file(p.dir) != source) {
                show(a, dir)
                return@withAdb c.say("No se ha borrado el original: uno de los dos archivos ha cambiado mientras se movía. Mira cuál quieres.")
            }
            try { a.shell(TvCommands.removeFile(p.path)) }
            catch (e: Exception) {
                if (e is AdbUnavailableException || e is kotlinx.coroutines.CancellationException) c.say("Se ha cortado al quitar el original. La copia de «$name» está entera en $dir; puede que el original siga en ${p.dir}.")
                throw e
            }
            c.say(if (a.list(p.dir).none { it.name == name }) "Movido y comprobado" else "Copiado, pero el TV no ha dejado borrar el original: está en las dos carpetas.")
        }
    }

    fun askDelete(f: TvFile) {
        val path = TvPath.child(_state.value.dir, f.name)
        if (!TvPath.canChange(path)) return c.say("Esa carpeta la usa Android: no se puede borrar")
        val text = if (f.dir) "¿Borrar la carpeta «${f.name}» del TV? Solo se borra si está vacía." else "¿Borrar «${f.name}» del TV? No hay papelera: no se puede deshacer."
        c.ask(text, "Borrar") {
            c.withAdb("Borrando") { a ->
                a.shell(if (f.dir) TvCommands.removeEmptyDir(path) else TvCommands.removeFile(path))
                val dir = path.substringBeforeLast('/')
                show(a, dir)
                c.say(if (_state.value.files.orEmpty().none { it.name == f.name }) "Borrado" else if (f.dir) "No se ha borrado: la carpeta tiene cosas dentro" else "El TV no ha dejado borrarlo")
            }
        }
    }

    // ---------- Aplicaciones ----------

    fun setFilter(f: AppFilter) { _state.update { it.copy(filter = f) }; if (f == AppFilter.System) c.loadSystemApps() else if (f != AppFilter.All) loadAppFacts() }

    /** Cuáles están en marcha o desactivadas y lo que ocupa cada una. */
    fun loadAppFacts() = c.withAdb("Mirando las aplicaciones") { a ->
        val ps = TvParsers.running(a.shell(TvCommands.processes()).output)
        val off = AdbParsers.packagesOrNull(a.shell(DiagCommand.PmDisabled.command))?.map { it.name }?.toSet()
        val sizes = TvParsers.appSizes(a.shell(TvCommands.diskStats()).output)
        // Sin una de las listas, el filtro saldría vacío y parecería que no hay ninguna: se vuelve a «Todas» y se dice.
        val missing = _state.value.filter.let { it == AppFilter.Running && ps.isEmpty() || it == AppFilter.Disabled && off == null }
        _state.update { it.copy(running = ps, disabled = off.orEmpty(), sizes = sizes, filter = if (missing) AppFilter.All else it.filter) }
        if (missing) c.say("El TV no ha dado esa lista. Se muestran todas.")
    }

    fun visible(apps: List<AppRow>): List<AppRow> = _state.value.let { s ->
        when (s.filter) { AppFilter.All -> apps; AppFilter.Running -> apps.filter { it.pkg in s.running }; AppFilter.Disabled -> apps.filter { it.pkg in s.disabled }; AppFilter.System -> c.state.value.visibleSystem }
    }

    /**
     * Nombre y versión de las aplicaciones de la lista. Android no los da por ADB: los nombres los lee el programa oficial de scrcpy,
     * que termina y se borra solo; la versión se pregunta una a una. Lo que no se pueda leer se queda como estaba.
     */
    fun loadAppNames() = c.withAdb("Leyendo nombres y versiones") { a ->
        val id = Random.nextInt(0, Int.MAX_VALUE)
        val path = Scrcpy.remotePath(id)
        val names = if (a.push(TvMirror.official(), path, (clock() / 1000).toInt()) != null) emptyMap() else try {
            Scrcpy.appNames(a.shell(Scrcpy.listApps(id), longMs).output)
        } finally { if (a.isOpen) a.shell(Scrcpy.remove(id)) }
        if (names.isNotEmpty()) c.appNames(names)
        visible(c.state.value.visibleApps).filter { it.versionName == null }.take(maxVersions).forEach { c.readDetails(a, it.pkg) }
        if (names.isEmpty()) c.say("El TV no ha dado los nombres. Se muestra el nombre interno de cada aplicación.")
    }

    /** Iconos de las aplicaciones de la lista que aún no se han mirado. Van saliendo según llegan. */
    fun loadIcons() = c.withAdb("Leyendo los iconos") { a ->
        val shown = visible(c.state.value.visibleApps).map { it.pkg }
        val todo = shown.filter { it !in _state.value.icons }
        for (pkg in todo.take(maxIcons)) { val icon = AppIcons.read(a, pkg); _state.update { it.copy(icons = it.icons + (pkg to icon)) } }
        val icons = _state.value.icons
        val missing = shown.count { it in icons && icons[it] == null }
        when {
            todo.size > maxIcons -> c.say("Leídos los $maxIcons primeros. Pulsa otra vez para seguir.")
            missing > 0 -> c.say(if (missing == 1) "De 1 aplicación no se ha podido sacar el icono." else "De $missing aplicaciones no se ha podido sacar el icono.")
        }
    }

    /** Un icono leído al medir el estado. null: no se puede sacar. */
    internal fun iconRead(pkg: String, icon: AppIcon?) = _state.update { it.copy(icons = it.icons + (pkg to icon)) }

    fun toggleFavApp(d: TvDevice, pkg: String) = store.update { data ->
        data.copy(tvDevices = data.tvDevices.map { if (it.id != d.id) it else it.copy(favApps = if (pkg in it.favApps) it.favApps - pkg else (it.favApps + pkg).takeLast(12)) })
    }

    fun openDetail(pkg: String) = c.withAdb("Leyendo los permisos") { a ->
        val out = a.shell(AdbCommands.dumpsysPackage(pkg)).takeIf { it.exitCode == 0 }?.output ?: return@withAdb c.say("El TV no deja leer los permisos de esa aplicación")
        _state.update { it.copy(detail = AppDetail(pkg, TvParsers.runtimePermissions(out))) }
    }

    fun closeDetail() = _state.update { it.copy(detail = null) }

    fun askPermission(pkg: String, p: AppPermission) = c.ask(
        if (p.granted) "¿Quitar a $pkg el permiso ${p.short}? Puede dejar de funcionar alguna parte. Se puede volver a dar desde aquí." else "¿Dar a $pkg el permiso ${p.short}? Se puede quitar desde aquí.",
        if (p.granted) "Quitar" else "Dar",
    ) {
        c.withAdb("Cambiando el permiso") { a ->
            val r = a.shell(TvCommands.permission(pkg, p.name, !p.granted))
            val now = TvParsers.runtimePermissions(a.shell(AdbCommands.dumpsysPackage(pkg)).output)
            _state.update { it.copy(detail = AppDetail(pkg, now)) }
            c.say(if (r.ok && now.firstOrNull { it.name == p.name }?.granted == !p.granted) "Permiso cambiado" else "El TV no deja cambiar ese permiso")
        }
    }

    fun askClearData(pkg: String) {
        if (!UserAppGuard.canUninstall(pkg, c.state.value.userPackages)) return c.say("Solo en aplicaciones que hayas instalado tú")
        c.ask("¿Borrar todos los datos de $pkg en el TV? Se cierran las sesiones y se pierde lo que tuviera guardado. No se puede deshacer.", "Borrar datos") {
            c.withAdb("Borrando los datos") { a -> c.say(if (a.shell(TvCommands.clearData(pkg)).output.contains("Success")) "Datos borrados" else "El TV no los ha borrado") }
        }
    }

    /** Desactivar una app instalada por la persona, con las mismas comprobaciones que «Optimizar». */
    fun askDisable(pkg: String) {
        if (!UserAppGuard.canUninstall(pkg, c.state.value.userPackages)) return c.say("Las del sistema se desactivan desde Optimizar")
        c.ask("¿Desactivar $pkg? Desaparece del TV, pero conserva sus datos. Se vuelve a activar desde Optimizar › Restaurar.", "Desactivar") {
            c.withAdb("Desactivando") { a ->
                val id = c.state.value.activeId ?: return@withAdb
                val facts = TvFactsReader.read(a)
                facts.inUse[pkg]?.let { return@withAdb c.say("No se ha desactivado: $it.") }
                if (!facts.checked) return@withAdb c.say("No se ha desactivado: el TV no deja comprobar si la está usando.")
                val report = DebloatRunner(a, id, clock, facts.home, c::remember, c::intend).disable(pkg)
                c.say(report.error ?: "Desactivada. Está en Optimizar, para restaurarla.")
                _state.update { if (report.error == null) it.copy(disabled = it.disabled + pkg) else it }
                c.afterRun(a, report)
            }
        }
    }

    /** Copia una app al iPhone: un APK o, si viene en varias partes, un APKS con todas, que se puede volver a instalar desde aquí. */
    fun extractApk(pkg: String) = c.withAdb("Copiando el APK") { a ->
        val paths = TvParsers.apkPaths(a.shell(TvCommands.apkPath(pkg)).output)
        if (paths.isEmpty()) return@withAdb c.say("El TV no dice dónde está esa aplicación")
        if (paths.size > 1) {
            c.transfer(Transfer("$pkg.apks", 0, 0))
            val parts = ArrayList<Pair<String, ByteArray>>()
            var sum = 0
            for (p in paths) {
                val (b, problem) = a.pull(p, maxPull - sum) { n -> c.transferProgress(sum + n) }
                if (b == null) { c.transferEnd(problem); return@withAdb c.say("No se ha podido copiar entera: $problem") }
                parts += p.substringAfterLast('/') to b; sum += b.size
            }
            c.transferEnd(null)
            return@withAdb com.allthis.ios.data.MainThread.post { FileIo.shareBytes(com.allthis.ios.data.ZipWriter.write(parts), "$pkg.apks") }
        }
        c.transfer(Transfer("$pkg.apk", 0, 0))
        val (bytes, problem) = a.pull(paths.single(), maxPull) { n -> c.transferProgress(n) }
        c.transferEnd(problem)
        if (bytes == null) c.say("No se ha podido copiar: $problem") else com.allthis.ios.data.MainThread.post { FileIo.shareBytes(bytes, "$pkg.apk") }
    }

    fun askTrimCaches() = c.ask("¿Vaciar los archivos temporales de todas las aplicaciones del TV? No borra sesiones ni datos. Las aplicaciones pueden tardar más la primera vez. No se puede deshacer, pero se vuelven a crear solos.", "Vaciar") {
        c.withAdb("Vaciando temporales") { a ->
            suspend fun free() = MonitorParsers.df(a.shell(AdbCommands.storage()).output)?.availableKb
            val before = free()
            // Devuelve error si no llega a liberar todo lo pedido, aunque haya limpiado: lo que cuenta es el espacio.
            a.shell(TvCommands.trimCaches(), longMs)
            val gained = free()?.let { now -> before?.let { now - it } }
            c.say(when { gained == null -> "Hecho. El TV no dice cuánto espacio ha quedado libre."; gained < 1024 -> "Apenas había temporales que vaciar."; else -> "Liberados ${GitHub.size(gained * 1024)}." })
        }
    }

    // ---------- Grabación ----------

    fun record(seconds: Int) = c.withAdb("Grabando $seconds s (el mando espera)") { a ->
        try {
            val r = a.shell(TvCommands.record(seconds), seconds * 1000L + AdbClient.shellTimeoutMs)
            if (!r.ok) return@withAdb c.say("Este TV no permite grabar la pantalla.")
            val (bytes, problem) = a.pull(TvCommands.recordTemp, maxPull)
            if (bytes == null || bytes.size < 100) c.say("La grabación ha salido vacía" + (problem?.let { ": $it" } ?: ". El contenido protegido (Netflix, TV de pago…) no se puede grabar.")) else _state.update { it.copy(video = bytes) }
        } finally {
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { runCatching { a.shell(TvCommands.removeRecord()) } }
        }
    }

    fun shareVideo() { _state.value.video?.let { FileIo.shareBytes(it, "Grabacion-TV-${clock()}.mp4") } }
    fun dropVideo() = _state.update { it.copy(video = null) }

    // ---------- Ajustes reversibles ----------

    fun savedSettings(id: String): List<TvSettingBackup> = store.data.value.tvSettings.filter { it.deviceId == id }

    fun askTweak(t: TvTweak) = c.ask("${t.label}. ${t.effect}\n\nSe cambian: ${t.settings.joinToString(", ") { it.key }} = ${t.value}. Antes se guarda cómo están ahora, y «Dejarlo como estaba» los devuelve.", "Cambiar") {
        c.withAdb("Cambiando las animaciones") { a ->
            val id = c.state.value.activeId ?: return@withAdb
            val error = TvTuner(a, id, clock).apply(t, store.data.value.tvSettings) { b -> store.update { it.copy(tvSettings = it.tvSettings + b) }; store.flush() }
            c.say(error ?: "Cambiado y comprobado. Si no te gusta, pulsa «Dejarlo como estaba».")
        }
    }

    fun restoreSettings() = c.withAdb("Dejándolo como estaba") { a ->
        val id = c.state.value.activeId ?: return@withAdb
        val r = TvTuner(a, id, clock).restore(store.data.value.tvSettings)
        store.update { d -> d.copy(tvSettings = d.tvSettings.filterNot { b -> r.restored.any { it.deviceId == b.deviceId && it.key == b.key } }) }
        c.say(r.error ?: "Los ajustes están como antes.")
    }

    companion object {
        /** Todo pasa por la memoria del iPhone antes de guardarse: más grande, iOS podría cerrar la app. */
        const val maxPull = 100 * 1024 * 1024
        const val longMs = 120_000L
        /** Versiones que se leen de una vez: cada una es una pregunta al TV. */
        const val maxVersions = 80
        /** Iconos por tanda: de cada aplicación se traen unos pocos trozos de su APK. */
        const val maxIcons = 40
        /** Carpeta donde se copia antes de poner el nombre: si se corta, se ve que está a medias. */
        const val tempPrefix = "allthis-parcial-"
        /** Lo que se espera tras un toque antes de mirar la pantalla (las pruebas lo acortan). */
        internal var tapGapMs = 700L
    }
}

/** Busca un equipo guardado en la red, por si ha cambiado de puerto (la «Depuración inalámbrica» lo cambia cada vez) o de IP. */
internal object TvLocator {
    /** Cuánto se busca (las pruebas lo acortan). */
    internal var waitMs = 6_000L
    data class Found(val endpoint: LanEndpoint, val service: String)

    suspend fun find(d: TvDevice, scope: CoroutineScope): Found? {
        val result = CompletableDeferred<Found?>()
        val stop = NetProbe.browse(DeviceToolsController.discoveryTypes.filterNot { "pairing" in it }, onFound = { svc ->
            fun check(ip: String) {
                val ep = LanAddress.fromDiscovered(ip, svc.port ?: LanAddress.defaultPort) ?: return
                val same = ep.host == d.host && ep.port != d.port
                val moved = d.service.isNotBlank() && svc.name == d.service && ep.host != d.host
                if (same || moved) result.complete(Found(ep, svc.name))
            }
            val ip = svc.ip
            val host = svc.host
            if (ip != null) check(ip) else if (host != null) NetProbe.resolve(host) { ips, _ -> scope.launch { ips.orEmpty().forEach(::check) } }
        }, onError = { result.complete(null) })
        return try { withTimeoutOrNull(waitMs) { result.await() } } finally { stop() }
    }
}
