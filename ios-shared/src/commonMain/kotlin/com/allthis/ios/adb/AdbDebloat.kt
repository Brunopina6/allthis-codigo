package com.allthis.ios.adb

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/** Un equipo guardado (alias, IP privada y puerto). La clave ADB de cada equipo vive SOLO en el Llavero de iOS. */
@Serializable
data class TvDevice(
    val id: String,
    val alias: String,
    val host: String,
    val port: Int = 5555,
    val manufacturer: String? = null,
    val model: String? = null,
    val androidVersion: String? = null,
    val lastConnected: Long? = null,
    /** El TV aceptó alguna vez la clave de AllThis. */
    val authorized: Boolean = false,
    /** Emparejado con código (Depuración inalámbrica de Android 11+): conecta por TLS con su certificado. */
    val paired: Boolean = false,
    /** 16-dic: sale el primero de la lista. */
    val favorite: Boolean = false,
    /** Nombre con el que se anuncia en la red: sirve para encontrarlo si cambia de puerto o de IP. */
    val service: String = "",
    /** Aplicaciones con botón en el mando. */
    val favApps: List<String> = emptyList(),
) {
    val subtitle: String get() = listOfNotNull(
        listOfNotNull(manufacturer, model).joinToString(" ").ifBlank { null },
        androidVersion?.let { "Android $it" },
    ).joinToString(" · ").ifBlank { "Sin datos todavía" }
}

/** Historial de la optimización reversible: qué paquete se desactivó o se volvió a activar, y si salió bien. */
@Serializable
data class TvHistory(val deviceId: String, val time: Long, val pkg: String, val disable: Boolean, val ok: Boolean, val note: String = "")

/**
 * Optimización REVERSIBLE (debloat) en modo plan, igual que en Android:
 * - Solo `pm disable-user --user 0 <pkg>` (se deshace con `pm enable <pkg>`). Nunca `pm uninstall` de sistema.
 * - Solo lo que el catálogo local marca como «candidato» y no es protegido. Lo no catalogado es «desconocido» y nunca entra.
 */
internal enum class DebloatClass(val label: String, val description: String) {
    Protected("Protegido", "Nunca se toca: el equipo lo necesita (lanzador, ajustes, teclado, red, permisos, DRM, actualizaciones…)"),
    Preinstalled("Preinstalada con icono", "Tiene su propio icono en el TV y nada del sistema la está usando. Desactívala solo si no la usas"),
    InUse("En uso por el TV", "El TV la está usando ahora mismo: no se ofrece"),
    Essential("Imprescindible", "El catálogo lo marca como necesario"),
    Candidate("Candidato a desactivar", "El catálogo dice que se puede desactivar y volver a activar"),
    Unknown("Desconocido", "No está en el catálogo: no se ofrece desactivarlo"),
    ;
    /** Lo único que se puede elegir. */
    val selectable: Boolean get() = this == Candidate || this == Preinstalled
}

internal enum class Risk(val label: String) { Low("Bajo"), Medium("Medio"), High("Alto") }

internal data class CatalogEntry(val pkg: String, val klass: DebloatClass, val name: String, val effect: String, val risk: Risk, val source: String, val date: String)

internal data class DebloatCatalog(val version: Int, val updated: String, val entries: Map<String, CatalogEntry>) {
    companion object {
        /** El catálogo de Android, incluido en la app. */
        val builtIn: DebloatCatalog by lazy { parse(debloatCatalogJson) }

        /** Una entrada mal formada (paquete no válido, clase o riesgo desconocidos, sin fuente) se descarta. */
        fun parse(json: String): DebloatCatalog {
            val root = Json.parseToJsonElement(json) as? JsonObject ?: throw IllegalArgumentException("El catálogo no es un objeto")
            fun JsonObject.s(k: String) = (this[k] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
            val version = (root["version"] as? JsonPrimitive)?.intOrNull ?: throw IllegalArgumentException("Falta la versión")
            val updated = root.s("updated") ?: ""
            val list = root["entries"] as? JsonArray ?: JsonArray(emptyList())
            val entries = list.mapNotNull { e ->
                val m = e as? JsonObject ?: return@mapNotNull null
                val pkg = m.s("package") ?: return@mapNotNull null
                if (!PackageName.isValid(pkg)) return@mapNotNull null
                val klass = when (m.s("class")) { "candidate" -> DebloatClass.Candidate; "essential" -> DebloatClass.Essential; else -> return@mapNotNull null }
                val risk = when (m.s("risk")) { "low" -> Risk.Low; "medium" -> Risk.Medium; "high" -> Risk.High; else -> return@mapNotNull null }
                val source = m.s("source")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                CatalogEntry(pkg, klass, m.s("name") ?: pkg, m.s("effect") ?: "", risk, source, m.s("date") ?: updated)
            }.associateBy { it.pkg }
            return DebloatCatalog(version, updated, entries)
        }
    }
}

/** Paquetes que NUNCA se tocan, estén o no en el catálogo (gana siempre sobre «candidato»). */
internal object ProtectedPackages {
    private val exact = setOf(
        "android", "com.android.systemui", "com.android.settings", "com.android.tv.settings", "com.android.shell",
        "com.android.phone", "com.android.vending", "com.google.android.gms", "com.google.android.gsf",
        "com.android.packageinstaller", "com.google.android.packageinstaller",
        "com.android.permissioncontroller", "com.google.android.permissioncontroller",
        "com.android.externalstorage", "com.android.keychain", "com.android.certinstaller", "com.android.se",
        "com.android.location.fused", "com.android.server.telecom", "com.android.inputdevices",
        "com.google.android.tvlauncher", "com.google.android.apps.tv.launcherx", "com.google.android.leanbacklauncher",
        "com.google.android.tungsten.setupwraith", "com.google.android.tv.remote.service", "com.google.android.katniss",
        "com.android.webview", "com.google.android.webview", "com.android.dynsystem", "com.android.mtp",
        "com.android.documentsui", "com.google.android.documentsui", "com.android.media.tv.remoteprovider",
        "com.allthis.app",
    )
    private val prefixes = listOf(
        "com.android.providers.", "com.google.android.providers.", "com.android.networkstack", "com.google.android.networkstack",
        "com.android.bluetooth", "com.google.android.bluetooth", "com.android.wifi", "com.google.android.wifi",
        "com.android.permission", "com.google.android.permission", "com.google.android.gms.", "com.google.android.ext.",
        "com.android.inputmethod", "com.google.android.inputmethod", "com.google.android.leanback.ime",
        "com.android.tv.", "com.google.android.tv.", "com.droidlogic", "com.amlogic", "com.android.connectivity",
        "com.google.android.connectivity", "com.android.tethering", "com.google.android.tethering",
        "com.android.cellbroadcast", "com.google.android.cellbroadcast", "com.android.adservices", "com.google.android.adservices",
        "com.android.media", "com.google.android.media", "com.android.os.statsd", "com.google.android.os.statsd",
        "com.android.ondevicepersonalization", "com.google.android.ondevicepersonalization",
    )
    private val contains = listOf(
        "launcher", "systemui", "settings", "inputmethod", "keyboard", "bluetooth", "wifi", "network", "connectivity",
        "permission", "packageinstaller", "widevine", "playready", "update", "setupwizard", "setupwraith", "provision",
        "webview", "hdmi", "tvinput", "framework", "telephony", "remotecontrol", "keystore",
    )
    /** Palabras cortas: solo como segmento completo (así «phototable» no cuenta como «ota»). */
    private val segments = setOf("ime", "ota", "drm", "gms", "gsf", "cec", "fota", "tv_input", "input", "remote", "rcu")

    fun reason(pkg: String): String? {
        val p = pkg.lowercase()
        if (p in exact) return "Componente básico del sistema"
        prefixes.firstOrNull { p.startsWith(it) }?.let { return "Parte del sistema (${it.trimEnd('.')})" }
        contains.firstOrNull { it in p }?.let { return "Relacionado con «$it»" }
        p.split('.').firstOrNull { it in segments }?.let { return "Relacionado con «$it»" }
        return null
    }

    fun isProtected(pkg: String) = reason(pkg) != null
}

internal data class Classification(val pkg: String, val klass: DebloatClass, val entry: CatalogEntry?, val reason: String)

internal object KnownApps {
    /** Nombres conocidos, solo para que se lean mejor (no deciden nada). */
    val names = mapOf(
        "com.netflix.ninja" to "Netflix", "com.google.android.youtube.tv" to "YouTube", "com.google.android.youtube.tvmusic" to "YouTube Music",
        "com.amazon.amazonvideo.livingroom" to "Prime Video", "com.disney.disneyplus" to "Disney+", "com.spotify.tv.android" to "Spotify",
        "com.google.android.videos" to "Google TV (películas)", "com.google.android.play.games" to "Google Play Juegos", "com.plexapp.android" to "Plex",
    )
}

internal class DebloatClassifier(private val catalog: DebloatCatalog, private val facts: TvFacts = TvFacts()) {
    fun classify(pkg: String): Classification {
        ProtectedPackages.reason(pkg)?.let { return Classification(pkg, DebloatClass.Protected, catalog.entries[pkg], it) }
        facts.inUse[pkg]?.let { return Classification(pkg, DebloatClass.InUse, catalog.entries[pkg], it) }
        if (!PackageName.isValid(pkg)) return Classification(pkg, DebloatClass.Unknown, null, "Nombre no válido")
        val e = catalog.entries[pkg]
            ?: return if (facts.checked && pkg in facts.icons) preinstalled(pkg) else Classification(pkg, DebloatClass.Unknown, null, "No está en el catálogo")
        return Classification(pkg, e.klass, e, e.effect)
    }

    private fun preinstalled(pkg: String): Classification {
        val effect = "Desaparece del TV hasta que la restaures. Se conservan sus datos. Puede volver sola si el TV se actualiza."
        return Classification(pkg, DebloatClass.Preinstalled, CatalogEntry(pkg, DebloatClass.Preinstalled, KnownApps.names[pkg] ?: pkg, effect, Risk.Medium, "comprobado ahora en este TV", ""), effect)
    }
}

internal data class PlanStep(
    val pkg: String, val name: String, val effect: String, val risk: Risk, val source: String,
    /** Estado antes del cambio (true = activado). */
    val initiallyEnabled: Boolean,
    val command: ShellCommand,
    val revert: ShellCommand,
)

internal data class DebloatPlan(val steps: List<PlanStep>, val rejected: List<Pair<String, String>>)

internal object DebloatPlanner {
    /** @param enabled estado actual de cada paquete de sistema (true = activado). Un paquete sin estado conocido no entra. */
    fun plan(selected: Collection<String>, classifier: DebloatClassifier, enabled: Map<String, Boolean>): DebloatPlan {
        val steps = mutableListOf<PlanStep>()
        val rejected = mutableListOf<Pair<String, String>>()
        for (pkg in selected.distinct()) {
            val c = classifier.classify(pkg)
            when {
                c.klass == DebloatClass.Protected -> rejected += pkg to "Protegido: ${c.reason}"
                c.klass == DebloatClass.Unknown -> rejected += pkg to "Desconocido: no se desactiva nada que no esté catalogado"
                c.klass == DebloatClass.InUse -> rejected += pkg to "En uso: ${c.reason}"
                c.klass == DebloatClass.Essential -> rejected += pkg to "Imprescindible según el catálogo"
                enabled[pkg] == null -> rejected += pkg to "No está instalado en este equipo"
                enabled[pkg] == false -> rejected += pkg to "Ya está desactivado"
                else -> {
                    val e = c.entry!!
                    steps += PlanStep(pkg, e.name, e.effect, e.risk, e.source, true, AdbCommands.disableUser(pkg), AdbCommands.enable(pkg))
                }
            }
        }
        return DebloatPlan(steps, rejected)
    }

    /** Paquetes que AllThis desactivó en ese equipo y siguen sin reactivar (lo que «Restaurar» deshace), del más reciente al más antiguo. */
    fun pendingRestore(entries: List<TvHistory>): List<String> {
        val last = LinkedHashMap<String, Boolean>()
        entries.filter { it.ok || it.disable && it.note in DebloatRunner.unsure }.sortedBy { it.time }.forEach { last.remove(it.pkg); last[it.pkg] = it.disable }
        return last.filterValues { it }.keys.reversed()
    }
}

/** [lost]: se paró porque se cortó la conexión. */
internal data class RunReport(val entries: List<TvHistory>, val error: String?, val lost: Boolean = false) {
    val done: Int get() = entries.count { it.ok }
}

/**
 * Ejecuta un plan o una restauración paso a paso: tras cada cambio VERIFICA el estado con `pm list packages -d|-e`
 * y se detiene en el primer error (los pasos siguientes no se ejecutan).
 *
 * [home]: la pantalla de inicio que tenía el TV. Si se da, tras desactivar cada una se comprueba que sigue siendo la misma; si no,
 * se vuelve a activar lo último y se para: sin pantalla de inicio el TV no se podría manejar con su mando.
 */
internal class DebloatRunner(private val adb: AdbExecutor, private val deviceId: String, private val clock: () -> Long, private val home: String? = null,
                             /** Recibe cada cambio en cuanto ocurre: si se corta a mitad, lo hecho ya está apuntado y se puede restaurar. */
                             private val record: (TvHistory) -> Unit = {},
                             /** Apunta en el disco lo que se va a desactivar, antes de hacerlo. false = no se pudo guardar, y no se toca nada. */
                             private val intend: (TvHistory) -> Boolean = { true }) {

    suspend fun apply(plan: DebloatPlan): RunReport = run(plan.steps.map { it.pkg }, disable = true)

    suspend fun restore(packages: List<String>): RunReport = run(packages, disable = false)

    /** Una app instalada por la persona (quien llama comprueba que no esté en uso). */
    suspend fun disable(pkg: String): RunReport = run(listOf(pkg), disable = true)

    private suspend fun run(packages: List<String>, disable: Boolean): RunReport {
        val out = mutableListOf<TvHistory>()
        for (pkg in packages) {
            currentCoroutineContext().ensureActive()
            // «Cancelar» espera a que acabe el cambio en curso: nunca queda uno a medias sin apuntar.
            withContext(NonCancellable) { step(pkg, disable, out) }?.let { return RunReport(out, it, lost) }
        }
        return RunReport(out, null)
    }

    private var lost = false

    /** Lo último antes de tocar nada: solo se desactiva lo que se ha comprobado que está activo. @return por qué no se sigue, o null. */
    private suspend fun notEnabled(pkg: String): String? = try {
        val off = AdbParsers.packagesOrNull(adb.shell(AdbCommands.disabledFilter(pkg)))
        when {
            off == null -> "No se ha tocado $pkg: el TV no dice si ya estaba desactivada."
            off.any { it.name == pkg } -> "No se ha tocado $pkg: ya estaba desactivada, y no por AllThis."
            else -> null
        }
    } catch (e: AdbUnavailableException) { lost = true; "Conexión perdida antes de tocar $pkg." }

    private fun add(out: MutableList<TvHistory>, h: TvHistory) { out += h; record(h) }

    /** Un cambio comprobado. @return null si fue bien, o por qué hay que parar. */
    private suspend fun step(pkg: String, disable: Boolean, out: MutableList<TvHistory>): String? {
        if (!PackageName.isValid(pkg) || (disable && ProtectedPackages.isProtected(pkg))) {
            add(out, TvHistory(deviceId, clock(), pkg.take(80).filter { it.isLetterOrDigit() || it == '.' || it == '_' }.ifEmpty { "x.x" }, disable, false, "Rechazado"))
            return "Paquete rechazado por seguridad"
        }
        if (disable) notEnabled(pkg)?.let { return it }
        if (disable && !intend(TvHistory(deviceId, clock(), pkg, true, false, STARTED))) {
            add(out, TvHistory(deviceId, clock(), pkg, true, false, "No se pudo guardar en el iPhone"))
            return "No se ha desactivado $pkg: el iPhone no ha podido guardar cómo deshacerlo. Desbloquéalo o libera espacio."
        }
        val error = try {
            val r = adb.shell(if (disable) AdbCommands.disableUser(pkg) else AdbCommands.enable(pkg))
            if (!r.ok) "El equipo rechazó el cambio"
            else {
                val check = adb.shell(if (disable) AdbCommands.disabledFilter(pkg) else AdbCommands.enabledFilter(pkg))
                when {
                    check.exitCode != 0 -> UNCHECKED
                    AdbParsers.containsPackage(check.output, pkg) -> null
                    else -> "El estado no cambió al comprobarlo"
                }
            }
        } catch (e: AdbUnavailableException) {
            lost = true
            LOST
        }
        add(out, TvHistory(deviceId, clock(), pkg, disable, error == null, error ?: ""))
        if (error != null) return "$pkg: $error. Se ha parado aquí; lo anterior queda en el historial."
        return if (disable && home != null) homeProblem(pkg, out) else null
    }

    /** null = la pantalla de inicio sigue en su sitio. Si no, vuelve a activar [pkg], lo apunta y dice qué ha pasado. */
    private suspend fun homeProblem(pkg: String, out: MutableList<TvHistory>): String? = try {
        if (TvFactsReader.home(adb) == home) null
        else if (adb.shell(AdbCommands.enable(pkg)).ok && AdbParsers.containsPackage(adb.shell(AdbCommands.enabledFilter(pkg)).output, pkg)) {
            add(out, TvHistory(deviceId, clock(), pkg, false, true, "Deshecho: el TV perdía su pantalla de inicio"))
            "$pkg se ha vuelto a activar: sin ella el TV perdía su pantalla de inicio, o no dejaba comprobarla. Se ha parado aquí."
        } else "El TV ha perdido su pantalla de inicio y no se ha podido volver a activar $pkg. Pulsa «Restaurar» ahora, sin apagar el TV."
    } catch (e: AdbUnavailableException) { lost = true; "Conexión perdida al comprobar la pantalla de inicio. Vuelve a conectar y mira el TV: si algo falla, pulsa «Restaurar»." }

    companion object {
        /** No se sabe si el cambio llegó a hacerse: se ofrece restaurarlo (activar algo ya activado no hace nada). */
        const val LOST = "Conexión perdida"
        const val UNCHECKED = "No se pudo comprobar el cambio"
        /** Se iba a hacer y no hay respuesta: AllThis se cerró a mitad. */
        const val STARTED = "Sin terminar"
        val unsure = setOf(LOST, UNCHECKED, STARTED)
    }
}
