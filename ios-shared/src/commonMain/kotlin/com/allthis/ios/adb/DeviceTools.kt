package com.allthis.ios.adb

import com.allthis.ios.data.Digests
import com.allthis.ios.data.Feedback
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.HapticKind
import com.allthis.ios.data.NetProbe
import com.allthis.ios.data.Store
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.TimeSource
import kotlinx.coroutines.withContext
import kotlin.random.Random

/** Dónde se está. Las tres primeras son las secciones de la barra; las demás se abren encima y vuelven a la sección. [bar]: con el mando a mano abajo. */
internal enum class DevTab(val label: String, val section: Boolean = false, val bar: Boolean = true) {
    Home("Estado", section = true, bar = false), Remote("Mando", section = true, bar = false), Tools("Herramientas", section = true, bar = false),
    Apps("Apps"), Capture("Capturar"), Record("Grabar"), Optimize("Optimizar"), Monitor("Monitor"), Mirror("En directo"), Console("Consola"), Files("Archivos"),
    Keyboard("Teclado"), Keys("Más teclas"), Devices("Equipos", bar = false), History("Historial", bar = false), Settings("Ajustes", bar = false), Hotspot("Internet desde el móvil", bar = false),
}

internal enum class LinkState(val label: String) {
    Disconnected("Desconectado"), Connecting("Conectando"), WaitingApproval("Esperando «Permitir» en el TV"), Connected("Conectado"), Error("Sin conexión"),
}

internal data class AppRow(val pkg: String, val versionCode: Long?, val user: Boolean, val versionName: String? = null)

internal data class InvRow(val pkg: String, val enabled: Boolean, val c: Classification)

/**
 * Un equipo encontrado por Bonjour. [tls] = «Depuración inalámbrica» (`_adb-tls-connect._tcp`, puerto de conexión TLS);
 * [pairing] = diálogo «Vincular con código» abierto en el TV (`_adb-tls-pairing._tcp`, puerto de vinculación).
 */
/** [portOnly]: solo se sabe que tiene abierto el puerto 5555 (no se anuncia): es un candidato, no un TV confirmado. */
internal data class Discovered(val name: String, val endpoint: LanEndpoint?, val tls: Boolean, val pairing: Boolean = false, val portOnly: Boolean = false)

/** Lo que se sabe de un equipo guardado sin conectar con él. */
internal enum class Reach(val label: String) {
    Unknown("Sin comprobar"), Searching("Buscando…"), Seen("En la red"), Moved("En otra dirección"), NotSeen("No se anuncia"),
    Checking("Comprobando…"), Answers("Responde"), Silent("No responde"),
}

/** Cómo se maneja el TV desde el mando. */
internal enum class PadMode(val label: String) { Keys("Cruceta"), Gestures("Gestos"), Mouse("Ratón") }

/** Diálogo de emparejamiento con código abierto para un equipo. */
internal data class PairUi(val device: TvDevice, val running: Boolean = false, val error: String? = null)

/** APK elegido en Archivos, comprobado en el iPhone antes de pedir confirmación. */
/** [bundle]: si viene en varias partes (XAPK, APKM, APKS). */
internal class ApkChoice(val name: String, val bytes: ByteArray, val sha256: String, val bundle: AppBundle? = null)

internal data class Transfer(val name: String, val total: Long, val sent: Long, val done: Boolean = false, val error: String? = null)

/** Acciones que piden confirmación expresa antes de ejecutarse. */
internal sealed interface Confirm {
    /** Trata del equipo guardado, no de lo que hay conectado: vale también sin conexión. */
    val ofDevice: Boolean get() = this is Moved || this is Forget || this is Revoke
    data class ForceStop(val pkg: String) : Confirm
    data class Uninstall(val pkg: String) : Confirm
    data class Install(val apk: ApkChoice) : Confirm
    data object Reboot : Confirm
    data class ApplyPlan(val plan: DebloatPlan) : Confirm
    data class Restore(val packages: List<String>) : Confirm
    data class Forget(val device: TvDevice) : Confirm
    data class Revoke(val device: TvDevice) : Confirm
    /** El equipo se anuncia ahora en otra IP: se pregunta antes de conectar a una dirección distinta de la guardada. */
    data class Moved(val device: TvDevice, val endpoint: LanEndpoint) : Confirm
    /** Cualquier otra acción que pida permiso (16-dic): qué se va a hacer, el botón y lo que hace. */
    data class Ask(val text: String, val action: String, val run: () -> Unit) : Confirm
}

internal data class DevState(
    val activeId: String? = null,
    val link: LinkState = LinkState.Disconnected,
    val linkMessage: String? = null,
    val fingerprint: String? = null,
    val info: DeviceInfo? = null,
    val tab: DevTab = DevTab.Remote,
    /** La sección desde la que se ha abierto [tab]: al volver, se va ahí. */
    val from: DevTab = DevTab.Remote,
    val busy: String? = null,
    val message: String? = null,
    val confirm: Confirm? = null,
    val discovering: Boolean = false,
    val discovered: List<Discovered> = emptyList(),
    val discoverError: String? = null,
    /** Ya ha terminado alguna búsqueda desde que se abrió. */
    val searched: Boolean = false,
    /** Búsqueda del puerto 5555 en la Wi-Fi: progreso y cómo acabó. */
    val scan: LanScan? = null,
    /** Resultado de «Comprobar» en cada equipo guardado. */
    val checks: Map<String, Reach> = emptyMap(),
    /** El mando, abierto encima de la pestaña en la que se esté. */
    val remoteOpen: Boolean = false,
    val pad: PadMode = PadMode.Keys,
    val pair: PairUi? = null,
    // Apps
    val apps: List<AppRow>? = null,
    val userPackages: Set<String> = emptySet(),
    val appQuery: String = "",
    val system: List<AppRow>? = null,
    /** Nombre visible de cada paquete, si se ha podido leer. */
    val names: Map<String, String> = emptyMap(),
    // Captura
    val screenshot: ByteArray? = null,
    // Optimización
    val inventory: List<InvRow>? = null,
    val selected: Set<String> = emptySet(),
    val plan: DebloatPlan? = null,
    /** Cambios del plan aceptados uno a uno. Ninguno lo está de entrada. */
    val accepted: Set<String> = emptySet(),
    val facts: TvFacts = TvFacts(),
    val compat: TvCompat? = null,
    // Monitor
    val monitor: MonitorSnapshot? = null,
    /** Lo de cada aplicación. null: aún no se ha preguntado en esta conexión. */
    val use: AppsUse? = null,
    val measuring: Boolean = false,
    /** Refresco automático mientras la pestaña Monitor está abierta (nada sigue midiendo al salir). */
    val monitorAuto: Boolean = false,
    // Consola
    val console: Pair<DiagCommand, String>? = null,
    // Archivos
    val transfer: Transfer? = null,
) {
    val connected: Boolean get() = link == LinkState.Connected
    fun nameOf(pkg: String): String? = names[pkg] ?: KnownApps.names[pkg]
    private fun search(l: List<AppRow>?): List<AppRow> { val q = appQuery.trim(); return l.orEmpty().filter { q.isEmpty() || it.pkg.contains(q, true) || nameOf(it.pkg)?.contains(q, true) == true }.sortedBy { (nameOf(it.pkg) ?: it.pkg).lowercase() } }
    val visibleApps: List<AppRow> get() = search(apps)
    val visibleSystem: List<AppRow> get() = search(system)

    /** Estado de un equipo guardado con lo que se ha visto: nunca se da por encendido sin prueba. */
    fun reach(d: TvDevice): Reach = checks[d.id] ?: when {
        discovered.any { !it.pairing && it.endpoint?.host == d.host } -> Reach.Seen
        d.service.isNotBlank() && discovered.any { !it.pairing && it.endpoint != null && it.name == d.service.take(60) } -> Reach.Moved
        discovering -> Reach.Searching
        searched -> Reach.NotSeen
        else -> Reach.Unknown
    }
}

/**
 * Device Tools en el iPhone: administra por ADB un TV o TV Box de TU red local, tras la autorización en su pantalla.
 * Nada se simula: si algo falla, el estado lo dice. Nunca se registran claves, salidas ni IP completas.
 */
internal class DeviceToolsController(
    private val store: Store,
    private val scope: CoroutineScope,
    private val clock: () -> Long = { Store.now() },
) {
    init { lastCreated = this }
    private val _state = MutableStateFlow(DevState())
    val state: StateFlow<DevState> = _state.asStateFlow()
    /** Cada conexión es un objeto distinto. Al cambiar, lo autorizado en la anterior deja de valer. */
    private var client: AdbClient? = null
        set(v) { if (v !== field) { field = v; endSession() } }
    /** La conexión en la que se pidió la confirmación abierta. */
    private var confirmFor: AdbClient? = null
    internal var job: Job? = null
    private val ops = SupervisorJob()
    private var stopBrowse: (() -> Unit)? = null
    private var searchId = 0
    private var scanJob: Job? = null
    private val catalog: DebloatCatalog = DebloatCatalog.builtIn
    val extras = TvExtras(this, store, clock)
    val mirror = TvMirror(this, clock)
    val plus = TvPlus(this)
    internal val activeDevice: TvDevice? get() = devices.firstOrNull { it.id == _state.value.activeId }?.takeIf { _state.value.connected }
    /** Ya se ha intentado volver solo desde la última vez que la persona pulsó conectar o que algo funcionó. */
    private var retried = false

    val devices: List<TvDevice> get() = store.data.value.tvDevices
    private val history: List<TvHistory> get() = store.data.value.tvHistory
    fun historyOf(id: String): List<TvHistory> = history.filter { it.deviceId == id }
    fun pendingRestore(id: String): List<String> = DebloatPlanner.pendingRestore(historyOf(id))

    fun consumeMessage() = _state.update { it.copy(message = null) }
    private fun put(c: Confirm) { confirmFor = client; _state.update { it.copy(confirm = c) } }

    /** Fin de una conexión, por lo que sea: ni avisos abiertos, ni consola libre, ni nada leído del TV pasa a la siguiente. */
    private fun endSession() {
        confirmFor = null
        plus.reset()
        turns.value = 0
        healthJob?.cancel(); healthJob = null
        _state.update { (if (it.confirm?.ofDevice == false) it.copy(confirm = null) else it).copy(measuring = false, use = null) }
    }

    fun dismissConfirm() = _state.update { it.copy(confirm = null) }
    internal fun say(m: String) = _state.update { it.copy(message = m) }

    fun setTab(t: DevTab) {
        _state.update { it.copy(tab = t, remoteOpen = false, from = if (t.section) t else it.from) }
        if (t != DevTab.Monitor) stopMonitorAuto()
        if (t != DevTab.Home && t != DevTab.Monitor) stopHealth()
        if (if (mirror.state.value.mode == MirrorMode.Mouse) t !in mouseTabs else t != DevTab.Mirror) mirror.stop()
        when (t) {
            DevTab.Home -> if (_state.value.use == null && !_state.value.measuring) refreshHealth()
            DevTab.Apps -> if (_state.value.apps == null) loadApps()
            DevTab.Optimize -> if (_state.value.inventory == null) loadInventory()
            DevTab.Monitor -> if (_state.value.monitor == null) refreshMonitor()
            DevTab.Files -> if (extras.state.value.files == null) extras.openDir(TvPath.home)
            else -> Unit
        }
    }

    /** El mando, sin salir de la pestaña: al cerrarlo se vuelve donde se estaba. */
    fun openRemote(open: Boolean) {
        _state.update { it.copy(remoteOpen = open && it.tab != DevTab.Remote) }
        if (!open) stopMouse()
    }

    fun setPad(p: PadMode) { _state.update { it.copy(pad = p) }; if (p != PadMode.Mouse) stopMouse() }
    private fun stopMouse() { if (mirror.state.value.mode == MirrorMode.Mouse) mirror.stop() }

    // ---------- Equipos ----------

    /** @return el problema o null si se guardó. */
    fun addDevice(alias: String, address: String, service: String = ""): String? {
        val ep = when (val r = LanAddress.parse(address)) {
            is LanAddress.Result.Error -> return r.reason
            is LanAddress.Result.Ok -> r.endpoint
        }
        if (devices.any { it.host == ep.host && it.port == ep.port }) return "Ese equipo ya está guardado"
        val id = (1..16).map { "abcdefghijklmnopqrstuvwxyz0123456789"[Random.nextInt(36)] }.joinToString("")
        val clean = alias.map { if (it.isISOControl()) ' ' else it }.joinToString("").trim().take(40).ifBlank { "TV" }
        store.update { d -> d.copy(tvDevices = d.tvDevices + TvDevice(id, clean, ep.host, ep.port, service = service)) }
        return null
    }

    private fun change(id: String, f: (TvDevice) -> TvDevice) = store.update { data -> data.copy(tvDevices = data.tvDevices.map { if (it.id == id) f(it) else it }) }

    fun toggleFavorite(d: TvDevice) = change(d.id) { it.copy(favorite = !it.favorite) }

    /** Cambia el nombre o la dirección sin perder la autorización ni el historial. @return el problema o null. */
    fun editDevice(d: TvDevice, alias: String, address: String): String? {
        val ep = when (val r = LanAddress.parse(address)) { is LanAddress.Result.Error -> return r.reason; is LanAddress.Result.Ok -> r.endpoint }
        if (devices.any { it.id != d.id && it.host == ep.host && it.port == ep.port }) return "Ya hay otro equipo con esa dirección"
        val clean = alias.filterNot { it.isISOControl() }.trim().take(40).ifBlank { d.alias }
        change(d.id) { it.copy(alias = clean, host = ep.host, port = ep.port) }
        return null
    }

    internal fun ask(text: String, action: String, run: () -> Unit) = put(Confirm.Ask(text, action, run))
    internal fun remember(h: TvHistory) = store.update { d ->
        d.copy(tvHistory = d.tvHistory.filterNot { it.deviceId == h.deviceId && it.pkg == h.pkg && it.note == DebloatRunner.STARTED } + h)
    }
    internal fun intend(h: TvHistory): Boolean { remember(h); return store.flush() }
    internal fun transfer(t: Transfer?) = _state.update { it.copy(transfer = t) }
    internal fun transferProgress(n: Long) = _state.update { st -> st.copy(transfer = st.transfer?.copy(sent = n)) }
    internal fun transferEnd(error: String?) = _state.update { st -> st.copy(transfer = st.transfer?.copy(done = error == null, error = error)) }

    /** Cambios hechos por AllThis en ese TV que siguen sin deshacer. */
    fun unrestored(id: String): Int = pendingRestore(id).size + (if (extras.savedSettings(id).isEmpty()) 0 else 1)

    fun askForget(d: TvDevice) = _state.update { it.copy(confirm = Confirm.Forget(d)) }
    fun askRevoke(d: TvDevice) = _state.update { it.copy(confirm = Confirm.Revoke(d)) }

    private fun revoke(d: TvDevice) {
        if (_state.value.activeId == d.id) disconnect()
        AdbKeyStore.delete(d.id)
        store.update { data -> data.copy(tvDevices = data.tvDevices.map { if (it.id == d.id) it.copy(authorized = false) else it }) }
        say("Clave borrada del Llavero. Ese TV ya no reconoce al iPhone; si vuelves a conectar, pedirá permiso otra vez. En el TV puedes quitar también la autorización: Opciones de desarrollador › Revocar autorizaciones de depuración.")
    }

    private fun forget(d: TvDevice) {
        if (_state.value.activeId == d.id) disconnect()
        AdbKeyStore.delete(d.id)
        store.update { data -> data.copy(tvDevices = data.tvDevices.filterNot { it.id == d.id }) }
        say("Equipo olvidado y su clave borrada del Llavero.")
    }

    // ---------- Descubrimiento (Bonjour y puerto 5555) ----------

    /** Al entrar: solo busca si la persona ya lo ha aceptado aquí. La primera vez, además, pregunta iOS. */
    fun searchOnOpen() { if (store.data.value.tvAutoSearch == true && !_state.value.discovering && _state.value.activeId == null) search() }
    fun allowSearch(on: Boolean) { store.update { it.copy(tvAutoSearch = on) }; if (on) search() else stopDiscovery() }

    fun toggleDiscovery() { if (_state.value.discovering) stopDiscovery() else search() }

    /** ¿Contesta en su dirección guardada? Abre y cierra una conexión con ese puerto, sin enviar nada: el TV no pregunta. */
    fun check(d: TvDevice) {
        val ep = LanAddress.fromDiscovered(d.host, d.port) ?: return say("La dirección guardada no es válida")
        _state.update { it.copy(checks = it.checks + (d.id to Reach.Checking)) }
        NetProbe.tcp(ep.host, ep.port, 3_000) { r -> _state.update { it.copy(checks = it.checks + (d.id to if (r.ok) Reach.Answers else Reach.Silent)) } }
    }

    /** Guarda un equipo encontrado y lo conecta. Solo cuando la persona lo pulsa. @return el problema o null. */
    fun addAndConnect(f: Discovered): String? {
        val ep = f.endpoint ?: return "No tiene una IP privada utilizable"
        if (devices.none { it.host == ep.host && it.port == ep.port }) addDevice(f.name, ep.toString(), f.name)?.let { return it }
        devices.firstOrNull { it.host == ep.host && it.port == ep.port }?.let { if (f.tls && !it.paired) openPair(it) else connect(it) }
        return null
    }

    /**
     * Busca a la vez de dos formas: escucha los anuncios Bonjour de ADB y mira qué IP de la Wi-Fi tienen abierto el 5555 ([AdbLanScan]),
     * para los TV que no se anuncian. Nada se envía a los equipos. Solo cuenta lo de la búsqueda en curso: un anuncio, una IP
     * resuelta o un error que lleguen tarde de una búsqueda anterior se descartan.
     */
    fun search() {
        stopDiscovery()
        val mine = ++searchId
        val started = TimeSource.Monotonic.markNow()
        _state.update { it.copy(discovering = true, discovered = emptyList(), discoverError = null, checks = emptyMap(), scan = null) }
        stopBrowse = NetProbe.browse(discoveryTypes, onFound = { svc ->
            if (searchId != mine) return@browse
            val pairing = svc.type.contains("pairing")
            val tls = svc.type.contains("tls")
            fun show(ips: List<String>) {
                if (searchId != mine) return
                val ep = ips.firstNotNullOfOrNull { ip -> LanAddress.fromDiscovered(ip, svc.port ?: LanAddress.defaultPort) }
                // El nombre del anuncio se guarda para encontrarlo si un día cambia de IP.
                if (ep != null && !pairing) devices.firstOrNull { it.host == ep.host && it.service.isBlank() }?.let { d -> change(d.id) { it.copy(service = svc.name) } }
                val item = Discovered(svc.name.take(60), ep, tls, pairing)
                // Si ya estaba como «puerto abierto», el anuncio lo confirma y ocupa su sitio.
                _state.update { st -> st.copy(discovered = (st.discovered.filterNot { it.name == item.name && it.tls == tls && it.pairing == pairing || it.portOnly && ep != null && it.endpoint == ep } + item).take(40)) }
            }
            // La IP ya viene en el anuncio; si no, se pregunta por el nombre del equipo.
            val ip = svc.ip
            val host = svc.host
            if (ip != null) show(listOf(ip)) else if (host != null) NetProbe.resolve(host) { ips, _ -> show(ips.orEmpty()) }
        }, onError = { e -> if (searchId == mine) _state.update { it.copy(discoverError = e) } })
        scanJob = scope.launch {
            AdbLanScan.run(NetProbe.interfaces(), { h, p, t, cb -> NetProbe.tcp(h, p, t, 0, cb) },
                onUpdate = { sc -> if (searchId == mine) _state.update { it.copy(scan = sc) } },
                onFound = { ip -> if (searchId == mine) addOpenPort(ip) })
            // Los anuncios Bonjour pueden tardar un poco más que el barrido: se escuchan al menos [listenMs] desde el principio.
            delay(listenMs - started.elapsedNow().inWholeMilliseconds)
            if (searchId == mine) finishSearch()
        }
        scope.launch { delay(searchMs); if (searchId == mine && _state.value.discovering) finishSearch() }
    }

    /** Un equipo con el 5555 abierto, si no se ha anunciado ya con esa misma dirección. */
    private fun addOpenPort(ip: String) {
        val ep = LanAddress.fromDiscovered(ip, AdbLanScan.PORT) ?: return
        _state.update { st ->
            if (st.discovered.any { it.endpoint == ep && !it.pairing }) st
            else st.copy(discovered = (st.discovered + Discovered("Equipo en $ip", ep, tls = false, portOnly = true)).take(40))
        }
    }

    private fun finishSearch() {
        stopBrowse?.invoke(); stopBrowse = null
        scanJob?.cancel(); scanJob = null
        searchId++
        _state.update { it.copy(discovering = false, searched = true) }
    }

    fun stopDiscovery() {
        stopBrowse?.invoke(); stopBrowse = null
        val wasScanning = scanJob?.isActive == true
        scanJob?.cancel(); scanJob = null
        searchId++
        _state.update { st -> st.copy(discovering = false, searched = st.searched || wasScanning, scan = st.scan?.let { if (it.running) it.copy(end = ScanEnd.CANCELLED) else it }) }
    }

    // ---------- Conexión ----------

    fun connect(d: TvDevice) { retried = false; open(d) }

    /** [again]: se vuelve solo tras un corte, a la misma pestaña. [search]: si no contesta, buscarlo una vez en la red. */
    private fun open(d: TvDevice, again: Boolean = false, search: Boolean = true) {
        val ep = LanAddress.fromDiscovered(d.host, d.port) ?: return say("La dirección guardada no es válida")
        disconnect()
        stopDiscovery()
        _state.update {
            DevState(pad = it.pad, activeId = d.id, link = LinkState.Connecting, discovered = it.discovered, tab = if (again) it.tab else DevTab.Remote, from = if (again) it.from else DevTab.Remote, linkMessage = if (again) "Se ha cortado. Volviendo a conectar…" else null, message = if (again) it.message else null)
        }
        job = scope.launch {
            var answered = false
            try {
                val pub = withContext(Dispatchers.Default) { AdbKeyStore.publicKey(d.id, create = true) }
                    ?: throw AdbUnavailableException("No se pudo crear la clave en el Llavero del iPhone")
                _state.update { it.copy(fingerprint = AdbKeyFormat.fingerprint(pub)) }
                val c = dial(d) { answered = true; _state.update { it.copy(link = LinkState.WaitingApproval) } }
                answered = true
                client = c
                val props = AdbParsers.getprop(c.shell(AdbCommands.getprop()).output)
                val info = DeviceInfo.fromProps(props.ifEmpty { c.props })
                store.update { data ->
                    data.copy(tvDevices = data.tvDevices.map {
                        if (it.id == d.id) it.copy(manufacturer = info.manufacturer, model = info.model, androidVersion = info.androidVersion, lastConnected = clock(), authorized = true, paired = it.paired || c.tls) else it
                    })
                }
                _state.update { it.copy(link = LinkState.Connected, info = info, linkMessage = null) }
                if (again) setTab(_state.value.tab) // vuelve a leer lo que se estaba viendo
            } catch (e: CancellationException) {
                throw e
            } catch (e: AdbUnavailableException) {
                client?.close(); client = null
                // Solo si ya se conectó alguna vez y ahora no contesta nadie: puede haber cambiado de puerto o de IP.
                val found = if (search && !answered && (d.authorized || d.paired)) {
                    _state.update { it.copy(linkMessage = "No contesta donde estaba. Buscándolo en tu red…") }
                    TvLocator.find(d, scope)
                } else null
                when {
                    found == null -> _state.update { it.copy(link = LinkState.Error, linkMessage = e.message) }
                    found.endpoint.host == d.host -> {
                        change(d.id) { it.copy(port = found.endpoint.port, service = found.service) }
                        devices.firstOrNull { it.id == d.id }?.let { now -> scope.launch { open(now, again, search = false) } }
                    }
                    else -> _state.update { it.copy(link = LinkState.Error, linkMessage = e.message, confirm = Confirm.Moved(d, found.endpoint)) }
                }
            } catch (e: Exception) {
                client?.close(); client = null
                _state.update { it.copy(link = LinkState.Error, linkMessage = "No se pudo conectar") }
            }
        }
    }

    /** Abre una conexión nueva con [d]. Quien la pide la cierra. */
    internal suspend fun dial(d: TvDevice, onWaitingApproval: () -> Unit): AdbClient {
        val ep = LanAddress.fromDiscovered(d.host, d.port) ?: throw AdbUnavailableException("La dirección guardada no es válida")
        // Si el TV responde STLS (Depuración inalámbrica), TLS 1.3 con el certificado de la clave de este equipo.
        val upgrade = AdbTlsUpgrade { plain ->
            val identity = withContext(Dispatchers.Default) { AdbTlsIdentity.forDevice(d.id, clock() / 1000) }
                ?: throw AdbUnavailableException("No se pudo preparar el certificado en el Llavero del iPhone")
            AdbTls.upgrade(plain, identity, tlsTimeoutMs)
        }
        return AdbClient.connect(ep.host, ep.port, KeychainSigner(d.id), tlsUpgrade = upgrade, onWaitingApproval = onWaitingApproval)
    }

    /** Orden de limpieza: si ya no hay conexión, no pasa nada ni se avisa. */
    internal fun quietShell(cmd: ShellCommand) { if (client != null && _state.value.connected) withAdb(null) { it.shell(cmd) } }

    /** Un solo intento automático tras un corte. No repite la orden que falló: puede que sí llegara. */
    private fun comeBack() {
        val id = _state.value.activeId ?: return
        if (retried) return
        retried = true
        scope.launch {
            kotlinx.coroutines.delay(comeBackMs)
            val d = devices.firstOrNull { it.id == id } ?: return@launch
            if (_state.value.activeId == id && _state.value.link == LinkState.Error) open(d, again = true)
        }
    }

    // ---------- Emparejamiento con código (Android 11+) ----------

    fun openPair(d: TvDevice) = _state.update { it.copy(pair = PairUi(d)) }
    fun closePair() { if (_state.value.pair?.running != true) _state.update { it.copy(pair = null) } }

    /** Puerto de vinculación anunciado por Bonjour para la IP de [d] (si el diálogo del TV está abierto). */
    fun discoveredPairPort(d: TvDevice): Int? = _state.value.discovered.firstOrNull { it.pairing && it.endpoint?.host == d.host }?.endpoint?.port

    /**
     * Empareja con el código de 6 cifras de «Vincular dispositivo con código de sincronización»: TLS 1.3 al puerto de
     * vinculación, SPAKE2 con el código y envío de la clave pública de este equipo. El TV la guarda como autorizada.
     * @return el problema de los datos o null si empezó.
     */
    fun pair(portText: String, code: String): String? {
        val ui = _state.value.pair ?: return null
        if (ui.running) return null
        val d = ui.device
        val port = portText.trim().toIntOrNull()?.takeIf { it in 1..65535 } ?: return "Escribe el puerto de vinculación que muestra el TV (p. ej. 37123)"
        val clean = code.filter { !it.isWhitespace() }
        if (!AdbPairing.validCode(clean)) return "El código son las 6 cifras que muestra el TV"
        val ep = LanAddress.fromDiscovered(d.host, port) ?: return "La dirección guardada no es válida"
        _state.update { it.copy(pair = ui.copy(running = true, error = null)) }
        scope.launch {
            var socket: AdbTlsSocket? = null
            try {
                val identity = withContext(Dispatchers.Default) { AdbTlsIdentity.forDevice(d.id, clock() / 1000) }
                    ?: throw AdbUnavailableException("No se pudo preparar la clave y el certificado en el Llavero del iPhone")
                val s = try { AdbTls.connect(ep.host, ep.port, identity, tlsTimeoutMs) } catch (e: AdbTimeoutException) {
                    throw AdbUnavailableException("El TV no responde en ese puerto. Comprueba el puerto de vinculación y que el diálogo del código sigue abierto.")
                }
                socket = s
                val exported = s.exportKeyingMaterial(AdbPairing.exportLabel, AdbPairing.exportLength)
                    ?: throw AdbUnavailableException("Este sistema no puede derivar la clave TLS que exige el emparejamiento")
                val line = withContext(Dispatchers.Default) { KeychainSigner(d.id).publicKeyLine() }
                AdbPairing.pair(s, exported, clean, line)
                store.update { data -> data.copy(tvDevices = data.tvDevices.map { if (it.id == d.id) it.copy(paired = true) else it }) }
                _state.update { it.copy(pair = null) }
                say("Emparejado con ${d.alias}. Para conectar usa la IP y el puerto de la pantalla «Depuración inalámbrica» (no el de vinculación).")
            } catch (e: CancellationException) {
                throw e
            } catch (e: AdbUnavailableException) {
                _state.update { it.copy(pair = it.pair?.copy(running = false, error = e.message)) }
            } catch (e: Exception) {
                _state.update { it.copy(pair = it.pair?.copy(running = false, error = "No se pudo emparejar")) }
            } finally {
                socket?.close()
            }
        }
        return null
    }

    fun disconnect() {
        stopMonitorAuto()
        mirror.stop()
        job?.cancel(); job = null
        ops.cancelChildren()
        client?.close(); client = null
        extras.reset(); endSession()
        _state.update { it.copy(link = LinkState.Disconnected, activeId = null, busy = null, linkMessage = null, monitor = null) }
    }

    /** Ejecuta algo con la conexión; si cae, lo dice y ofrece reconectar. */
    internal fun withAdb(busy: String?, block: suspend (AdbClient) -> Unit) {
        val c = client ?: return say("Conecta primero un equipo")
        if (job?.isActive == true && !_state.value.connected) return say("Espera a que termine la conexión")
        // Las órdenes van en fila (p. ej. varias pulsaciones seguidas del mando): cada una espera a la anterior.
        val previous = job
        // Fuera del hilo de la interfaz: todo lo que cambia va por flujos (estado y Store), que la pantalla recoge en su hilo.
        job = scope.launch(ops + Dispatchers.Default) {
            previous?.join()
            if (client !== c) return@launch
            if (busy != null) _state.update { it.copy(busy = busy) }
            try { block(c); retried = false }
            catch (e: CancellationException) { throw e }
            // Si entre tanto ya hay otra conexión, un fallo tardío de esta no la toca.
            catch (e: AdbUnavailableException) { if (client === c) { client = null; _state.update { it.copy(link = LinkState.Error, linkMessage = e.message) }; comeBack() } }
            catch (e: IllegalArgumentException) { say(e.message ?: "Dato no válido") }
            finally { if (busy != null) _state.update { it.copy(busy = null) } }
        }
    }

    /** Cancela la operación en curso y las que esperaban en la fila. */
    fun cancelBusy() {
        // Antes de cancelar: si la operación tiene algo más concreto que decir (qué ha quedado a medias), lo pone encima.
        say("Cancelado")
        ops.cancelChildren()
        monitorLoop = null
        turns.value = 0
        _state.update { it.copy(busy = null, monitorAuto = false, measuring = false) }
    }

    // ---------- Mando ----------

    /** [felt]: el botón que se ha tocado ya ha vibrado. */
    fun key(k: TvKey, felt: Boolean = false) { if (!felt) Feedback.play(store.data.value, HapticKind.LIGHT); withAdb(null) { c -> c.shell(AdbCommands.keyEvent(k)) } }

    /** Pasos de volumen que aún no se han enviado: positivos suben y negativos bajan. */
    private val turns = MutableStateFlow(0)

    /**
     * Un paso de la ruleta. El equipo tarda en atender cada orden más que el dedo en pasar marcas: la primera orden de la fila se lleva
     * todas las que hayan llegado mientras esperaba, y subir y bajar se compensan. Así, al soltar, el volumen se para enseguida.
     */
    fun turn(k: TvKey) {
        if (k != TvKey.VolumeUp && k != TvKey.VolumeDown) return key(k)
        Feedback.play(store.data.value, HapticKind.LIGHT)
        turns.update { it + if (k == TvKey.VolumeUp) 1 else -1 }
        withAdb(null) { c ->
            var n = turns.getAndUpdate { 0 }
            while (n != 0) {
                val some = n.coerceIn(-TvCommands.MAX_TURN, TvCommands.MAX_TURN)
                c.shell(TvCommands.keyTimes(if (some > 0) TvKey.VolumeUp else TvKey.VolumeDown, kotlin.math.abs(some)))
                n += turns.getAndUpdate { 0 } - some
            }
        }
    }

    /** @return el problema del texto o null si se envió. */
    fun sendText(text: String): String? {
        textProblem(text)?.let { return it }
        withAdb("Enviando texto") { c -> type(c, text) }
        return null
    }

    /** null si se puede escribir: tal cual o, con tildes y eñes, pegándolo (Android 7 o posterior). */
    internal fun textProblem(text: String): String? {
        val p = TextInput.problem(text) ?: return null
        return if (TextInput.canPaste(text) && (_state.value.info?.sdk ?: 24) >= 24) null else p
    }

    internal suspend fun type(a: AdbClient, text: String) {
        if (TextInput.problem(text) == null) { a.shell(AdbCommands.inputText(text)); return }
        val d = activeDevice ?: return
        mirror.paste(d, text)?.let { say("No se ha podido escribir con tildes ni signos especiales: $it") }
    }

    // ---------- Aplicaciones ----------

    fun setAppQuery(q: String) = _state.update { it.copy(appQuery = q.take(60)) }

    fun loadApps() = withAdb("Leyendo aplicaciones") { c ->
        var r = c.shell(AdbCommands.listPackages(PackageScope.User))
        if (!r.ok) r = c.shell(AdbCommands.listPackages(PackageScope.User, withVersions = false)) // Android antiguo
        val user = AdbParsers.packages(r.output)
        _state.update { st -> st.copy(userPackages = user.map { it.name }.toSet(), apps = user.map { AppRow(it.name, it.versionCode, true) }) }
    }

    fun loadSystemApps() = withAdb("Leyendo las del sistema") { c ->
        val all = AdbParsers.packagesOrNull(c.shell(AdbCommands.listPackages(PackageScope.System, withVersions = false)))
        if (all == null) say("El TV no ha dado esa lista") else _state.update { st -> st.copy(system = all.map { AppRow(it.name, it.versionCode, false) }) }
    }

    internal fun appNames(n: Map<String, String>) = _state.update { it.copy(names = it.names + n) }

    /** Versión visible de una app (`dumpsys package`). */
    fun details(pkg: String) = withAdb("Leyendo la versión") { c -> readDetails(c, pkg) }

    internal suspend fun readDetails(c: AdbClient, pkg: String) {
        val d = AdbParsers.packageDetails(c.shell(AdbCommands.dumpsysPackage(pkg)).output)
        fun List<AppRow>.with() = map { if (it.pkg == pkg) it.copy(versionName = d.versionName ?: "No disponible", versionCode = d.versionCode ?: it.versionCode) else it }
        _state.update { st -> st.copy(apps = st.apps?.with(), system = st.system?.with()) }
    }

    fun openApp(pkg: String) = withAdb("Abriendo") { c ->
        val r = c.shell(AdbCommands.launch(pkg, leanback = true))
        if (!r.ok || r.output.contains("No activities found")) {
            val r2 = c.shell(AdbCommands.launch(pkg, leanback = false))
            if (!r2.ok || r2.output.contains("No activities found")) say("Esa app no tiene pantalla de inicio que abrir")
        }
    }

    fun askForceStop(pkg: String) { if (PackageName.isValid(pkg)) put(Confirm.ForceStop(pkg)) }

    fun askUninstall(pkg: String) {
        if (!UserAppGuard.canUninstall(pkg, _state.value.userPackages)) return say("Solo se pueden desinstalar apps de usuario")
        put(Confirm.Uninstall(pkg))
    }

    // ---------- Captura ----------

    fun capture() = withAdb("Capturando la pantalla del TV") { c -> captureWith(c) }

    internal suspend fun captureWith(c: AdbClient) {
        val png = c.exec(AdbCommands.screencap())
        if (!ScreenCheck.isPng(png)) say("El TV no devolvió una imagen") else _state.update { it.copy(screenshot = png) }
    }

    fun shareCapture() {
        val png = _state.value.screenshot ?: return
        FileIo.shareBytes(png, "Captura-TV-${clock()}.png")
    }

    fun askReboot() = put(Confirm.Reboot)

    // ---------- Optimización reversible ----------

    fun loadInventory() = withAdb("Comprobando qué usa el TV") { c -> readInventory(c) }

    /** Las del sistema y cuáles están desactivadas, o null si alguna de las dos listas no se ha podido leer bien. */
    private suspend fun systemState(c: AdbClient): Map<String, Boolean>? {
        val all = AdbParsers.packagesOrNull(c.shell(AdbCommands.listPackages(PackageScope.System, withVersions = false)))?.takeIf { it.isNotEmpty() } ?: return null
        val off = AdbParsers.packagesOrNull(c.shell(DiagCommand.PmDisabled.command))?.map { it.name }?.toSet() ?: return null
        return all.associate { it.name to (it.name !in off) }
    }

    /** Sin inventario fiable no queda nada que elegir ni plan que aplicar. @return si se ha podido leer. */
    private suspend fun readInventory(c: AdbClient): Boolean {
        val facts = TvFactsReader.read(c)
        val compat = TvCompat.of(_state.value.info, AdbParsers.getprop(c.shell(AdbCommands.getprop()).output), c.shell(TvCommands.features()).takeIf { it.ok }?.output,
            c.shell(TvCommands.currentUser()).takeIf { it.ok }?.output, facts)
        val classifier = DebloatClassifier(catalog, facts)
        val system = systemState(c)
        if (system == null) {
            _state.update { it.copy(inventory = null, selected = emptySet(), plan = null, accepted = emptySet(), facts = facts, compat = compat) }
            say("El TV no ha dado la lista de aplicaciones. Pulsa «Volver a comprobar».")
            return false
        }
        val rows = system.map { (name, on) -> InvRow(name, on, classifier.classify(name)) }
            .sortedWith(compareBy<InvRow>({ if (it.c.klass.selectable) it.c.klass.ordinal - 100 else it.c.klass.ordinal }, { it.pkg }))
        _state.update { it.copy(inventory = rows, selected = emptySet(), plan = null, accepted = emptySet(), facts = facts, compat = compat) }
        return true
    }

    fun toggleSelected(pkg: String) {
        val row = _state.value.inventory?.firstOrNull { it.pkg == pkg } ?: return
        if (!row.c.klass.selectable || !row.enabled || _state.value.compat?.level == TvCompat.Level.None) return // desconocido/protegido/en uso: nunca seleccionable
        _state.update { it.copy(selected = if (pkg in it.selected) it.selected - pkg else it.selected + pkg, plan = null, accepted = emptySet()) }
    }

    fun makePlan() {
        val s = _state.value
        val inv = s.inventory ?: return
        _state.update { it.copy(plan = DebloatPlanner.plan(s.selected, DebloatClassifier(catalog, s.facts), inv.associate { r -> r.pkg to r.enabled }), accepted = emptySet()) }
    }

    /** Aceptar (o no) un cambio concreto del plan. Solo se aplican los aceptados. */
    fun toggleAccepted(pkg: String) = _state.update { st ->
        if (st.plan?.steps.orEmpty().none { it.pkg == pkg }) st else st.copy(accepted = if (pkg in st.accepted) st.accepted - pkg else st.accepted + pkg)
    }

    fun askApplyPlan() {
        val s = _state.value
        val steps = s.plan?.steps.orEmpty().filter { it.pkg in s.accepted }
        if (steps.isNotEmpty()) put(Confirm.ApplyPlan(DebloatPlan(steps, emptyList())))
    }

    /** Vuelve a mirar el TV justo antes de cambiar nada: si algo ha empezado a usarse, no se toca. */
    private suspend fun applyPlan(a: AdbClient, plan: DebloatPlan) {
        val id = _state.value.activeId ?: return
        val facts = TvFactsReader.read(a)
        val system = systemState(a) ?: return say("No se ha cambiado nada: el TV no ha dicho qué aplicaciones están activas. Vuelve a intentarlo.")
        val now = DebloatPlanner.plan(plan.steps.map { it.pkg }, DebloatClassifier(catalog, facts), system)
        if (now.rejected.isNotEmpty()) {
            if (!readInventory(a)) return
            return say("No se ha cambiado nada: el TV ha cambiado desde que lo revisaste. " + now.rejected.joinToString(" ") { (p, why) -> "$p: $why." })
        }
        val report = DebloatRunner(a, id, clock, facts.home, ::remember, ::intend).apply(plan)
        _state.update { it.copy(plan = null, selected = emptySet(), accepted = emptySet()) }
        say(report.error ?: "Hecho: ${report.done} desactivadas. Se pueden restaurar desde el historial.")
        afterRun(a, report)
    }
    fun askRestore(packages: List<String>) { if (packages.isNotEmpty()) put(Confirm.Restore(packages)) }

    /** Tras un cambio: si se cortó, se trata como cualquier otro corte; si no, se vuelve a mirar qué está activo. */
    internal suspend fun afterRun(c: AdbClient, report: RunReport) {
        if (report.lost) throw AdbUnavailableException("Se ha perdido la conexión con el TV")
        if (_state.value.inventory == null) return
        // Si ahora no se puede saber, mejor sin lista que con una que ya no es verdad.
        val now = systemState(c)
        _state.update { st -> st.copy(inventory = if (now == null) null else st.inventory?.map { r -> r.copy(enabled = now[r.pkg] ?: r.enabled) }) }
    }

    // ---------- Monitor (solo lectura) ----------

    private var monitorLoop: Job? = null

    /** Mide una vez: dos lecturas de /proc/stat separadas [cpuGapMs] para el uso de CPU, RAM, /data, temperatura y batería. */
    fun refreshMonitor(quiet: Boolean = false) = withAdb(if (quiet) null else "Midiendo") { c -> measure(c) }

    private var healthJob: Job? = null

    /**
     * La sección Estado: lo de [measure] y, después, lo de cada aplicación, que en un equipo lento tarda. Va por otra conexión con el
     * mismo TV, como «En directo», para que el mando no espere nunca; se corta al irse a otra parte. Si el TV no admite la segunda,
     * se mide solo lo rápido por la de siempre.
     */
    fun refreshHealth() {
        val d = activeDevice ?: return
        val main = client ?: return
        stopHealth()
        _state.update { it.copy(measuring = true) }
        healthJob = scope.launch(ops + Dispatchers.Default) {
            val me = coroutineContext[Job]
            var own: AdbClient? = null
            try {
                own = try { dial(d) {} } catch (e: AdbUnavailableException) { null }
                val c = own ?: return@launch withAdb(null) { a -> measure(a) }
                measure(c)
                suspend fun out(cmd: ShellCommand) = c.shell(cmd, TvExtras.longMs).takeIf { it.exitCode == 0 }?.output
                val facts = TvFactsReader.read(c)
                val shown = out(TvCommands.activities())?.let(TvParsers::openApp)
                val memory = out(TvCommands.memoryByApp())?.let(TvParsers::memoryByApp)
                val sizes = out(TvCommands.diskStats())?.let(TvParsers::appSizes)?.takeIf { it.isNotEmpty() }
                if (client !== main) return@launch
                _state.update { it.copy(use = AppsUse(memory, sizes, clock(), shown, facts), measuring = false) }
                for (pkg in memory.orEmpty().entries.sortedByDescending { it.value }.take(3).map { it.key }) if (pkg !in extras.state.value.icons) { val icon = AppIcons.read(c, pkg); if (client === main) extras.iconRead(pkg, icon) }
            } catch (e: AdbUnavailableException) { // Se ha cortado esa conexión: queda lo que se haya medido, y el mando sigue.
            } finally {
                own?.close()
                if (healthJob === me) _state.update { it.copy(measuring = false) }
            }
        }
    }

    private fun stopHealth() { val j = healthJob; healthJob = null; j?.cancel(); _state.update { it.copy(measuring = false) } }

    /** ¿Se ofrece detenerla? Nunca lo que el TV necesita para funcionar, ni si no se ha podido comprobar qué está usando. */
    fun canStop(pkg: String): Boolean { val facts = _state.value.use?.facts?.takeIf { it.checked } ?: return false
        return DebloatClassifier(catalog, facts).classify(pkg).klass.let { it != DebloatClass.Protected && it != DebloatClass.Essential && it != DebloatClass.InUse } }

    private suspend fun measure(c: AdbClient) {
        suspend fun out(cmd: ShellCommand): String? = try {
            c.shell(cmd).takeIf { it.exitCode == 0 }?.output
        } catch (e: CancellationException) { throw e } catch (e: AdbUnavailableException) { throw e } catch (e: Exception) { null }
        val asked = TimeSource.Monotonic.markNow()
        val reply = if (out(TvCommands.echo()) != null) asked.elapsedNow().inWholeMilliseconds else null
        val netA = out(TvCommands.netDev())?.let(TvParsers::net)
        val mark = kotlin.time.TimeSource.Monotonic.markNow()
        val a = out(AdbCommands.cpuStat())?.let(MonitorParsers::cpuSample)
        kotlinx.coroutines.delay(cpuGapMs)
        val b = out(AdbCommands.cpuStat())?.let(MonitorParsers::cpuSample)
        val netB = out(TvCommands.netDev())?.let(TvParsers::net)
        val ms = mark.elapsedNow().inWholeMilliseconds.coerceAtLeast(1)
        // Si el contador baja (el TV ha cambiado de red), no hay dato: nunca una velocidad negativa.
        val net = if (netA != null && netB != null && netB.rx >= netA.rx && netB.tx >= netA.tx) NetSample((netB.rx - netA.rx) * 1000 / ms, (netB.tx - netA.tx) * 1000 / ms) else null
        val cpu = if (a != null && b != null) MonitorParsers.cpuUsage(a, b) else null
        val mem = out(AdbCommands.memInfo())?.let(MonitorParsers::memInfo)
        val disk = out(AdbCommands.storage())?.let(MonitorParsers::df)
        val temp = MonitorParsers.temperature(out(AdbCommands.thermalService()), out(AdbCommands.thermalZone0()))
        val bat = out(AdbCommands.battery())
        val up = out(AdbCommands.uptime())?.trim()?.take(120)
        val snap = MonitorSnapshot(cpu, mem, disk, temp, bat?.let(MonitorParsers::battery), bat != null && MonitorParsers.batteryAbsent(bat), up, clock(), net, reply)
        _state.update { it.copy(monitor = snap) }
    }

    /**
     * Refresco automático cada [monitorEveryMs] solo mientras la pestaña Monitor está abierta y hay conexión.
     * Se para al cambiar de pestaña, al desconectar y al cerrar la pantalla: no queda nada midiendo en segundo plano.
     */
    fun setMonitorAuto(on: Boolean) {
        if (!on) return stopMonitorAuto()
        if (!_state.value.connected || _state.value.tab != DevTab.Monitor) return
        stopMonitorAuto()
        _state.update { it.copy(monitorAuto = true) }
        monitorLoop = scope.launch(ops + Dispatchers.Default) {
            while (_state.value.monitorAuto && _state.value.connected && _state.value.tab == DevTab.Monitor) {
                // Solo si no hay otra orden en la fila: los refrescos no se acumulan.
                if (job?.isActive != true) refreshMonitor(quiet = true)
                kotlinx.coroutines.delay(monitorEveryMs)
            }
            _state.update { it.copy(monitorAuto = false) }
        }
    }

    fun stopMonitorAuto() {
        monitorLoop?.cancel(); monitorLoop = null
        if (_state.value.monitorAuto) _state.update { it.copy(monitorAuto = false) }
    }

    // ---------- Consola (solo lectura) ----------

    fun runDiag(d: DiagCommand) = withAdb("Ejecutando ${d.argv.joinToString(" ")}") { c ->
        val r = c.shell(d.command)
        _state.update { it.copy(console = d to r.output.ifBlank { "(sin salida, código ${r.exitCode})" }) }
    }

    // ---------- Archivos e instalación ----------

    /** Envía un archivo del iPhone a la carpeta abierta del TV (Download si no se ha abierto ninguna). Nunca escribe encima de otro. */
    fun sendFile(path: String) {
        val bytes = FileIo.readBytes(path) ?: return say("No se pudo leer el archivo")
        if (bytes.size > maxTransfer) return say("Archivo demasiado grande (máximo ${maxTransfer / (1024 * 1024)} MB)")
        val dir = extras.state.value.let { if (it.files == null || it.dir == TvPath.home) RemotePath.downloadDir else it.dir }
        if (!TvPath.isValid(dir)) return say("En esa carpeta solo se puede mirar. Abre la memoria del TV para enviar el archivo.")
        val name = RemotePath.downloadTarget(path.substringAfterLast('/')).substringAfterLast('/')
        withAdb("Enviando al TV") { c ->
            val target = TvPath.child(dir, RemotePath.free(name, c.list(dir).map { it.name }))
            _state.update { it.copy(transfer = Transfer(target.substringAfterLast('/'), bytes.size.toLong(), 0)) }
            val err = c.push(bytes, target, (clock() / 1000).toInt()) { n -> _state.update { st -> st.copy(transfer = st.transfer?.copy(sent = n)) } }
            _state.update { st -> st.copy(transfer = st.transfer?.copy(done = err == null, error = err)) }
            if (err == null) { say("Guardado en $target"); if (extras.state.value.files != null) extras.openDir(dir) }
        }
    }

    /** Comprueba en el iPhone que es un APK, XAPK, APKM o APKS y pide confirmación con su huella antes de instalar. */
    fun prepareInstall(path: String) {
        val name = path.substringAfterLast('/')
        val bytes = FileIo.readBytes(path) ?: return say("No se pudo leer el archivo")
        val ext = name.substringAfterLast('.', "").lowercase()
        if (ext != "apk" && ext !in AppBundle.extensions || bytes.size < 4 || bytes[0] != 0x50.toByte() || bytes[1] != 0x4B.toByte()) return say("No es un APK, XAPK, APKM o APKS válido")
        if (bytes.size > maxTransfer) return say("APK demasiado grande (máximo ${maxTransfer / (1024 * 1024)} MB)")
        val bundle = if (ext == "apk") null else try { AppBundle.read(bytes, maxTransfer.toLong()) } catch (e: AdbUnavailableException) { return say(e.message ?: "No se puede abrir") }
        put(Confirm.Install(ApkChoice(name, bytes, Digests.sha256(bytes), bundle)))
    }

    // ---------- Confirmaciones ----------

    /** [shown]: el aviso que estaba viendo la persona. Solo vale si sigue siendo el abierto y la conexión es la misma en la que se pidió. */
    fun confirm(shown: Confirm? = _state.value.confirm) {
        val c = shown ?: return
        if (_state.value.confirm !== c) return
        if (!c.ofDevice && (client == null || confirmFor !== client)) {
            _state.update { it.copy(confirm = null) }
            return say("La conexión con el TV ha cambiado. No se ha hecho nada: vuelve a pedirlo.")
        }
        _state.update { it.copy(confirm = null) }
        when (c) {
            is Confirm.Ask -> c.run()
            is Confirm.Moved -> {
                change(c.device.id) { it.copy(host = c.endpoint.host, port = c.endpoint.port) }
                devices.firstOrNull { it.id == c.device.id }?.let(::connect)
            }
            is Confirm.Forget -> forget(c.device)
            is Confirm.Revoke -> revoke(c.device)
            is Confirm.ForceStop -> withAdb("Deteniendo") { a ->
                val r = a.shell(AdbCommands.forceStop(c.pkg)); say(if (r.ok) "App detenida" else "El TV no pudo detenerla")
                if (r.ok && _state.value.tab == DevTab.Home) refreshHealth()
            }
            is Confirm.Uninstall -> withAdb("Desinstalando") { a ->
                if (!UserAppGuard.canUninstall(c.pkg, _state.value.userPackages)) return@withAdb say("Solo se pueden desinstalar apps de usuario")
                val r = a.shell(AdbCommands.uninstallUserApp(c.pkg))
                val ok = r.ok && r.output.contains("Success")
                say(if (ok) "App desinstalada" else "El TV no la desinstaló")
                if (ok) _state.update { it.copy(apps = it.apps?.filterNot { a2 -> a2.pkg == c.pkg }, userPackages = it.userPackages - c.pkg) }
            }
            is Confirm.Install -> withAdb("Instalando en el TV") { a ->
                val bundle = c.apk.bundle
                transfer(Transfer(c.apk.name, bundle?.let { b -> b.apks.sumOf { it.size.toLong() } + b.data.sumOf { it.second.size.toLong() } } ?: c.apk.bytes.size.toLong(), 0))
                if (bundle != null) {
                    val problem = BundleInstaller(a, (clock() / 1000).toInt(), ::transferProgress).install(bundle)
                    transferEnd(problem)
                    say(problem ?: "Aplicación instalada")
                    _state.update { it.copy(apps = null) }
                    return@withAdb
                }
                val err = a.push(c.apk.bytes, RemotePath.installTemp, (clock() / 1000).toInt()) { n -> _state.update { st -> st.copy(transfer = st.transfer?.copy(sent = n)) } }
                if (err != null) {
                    _state.update { st -> st.copy(transfer = st.transfer?.copy(error = err)) }
                    return@withAdb say("El TV no aceptó el archivo: $err")
                }
                val r = try { a.shell(AdbCommands.installPushed()) } finally { runCatching { a.shell(AdbCommands.removePushed()) } }
                val ok = r.output.contains("Success")
                _state.update { st -> st.copy(transfer = st.transfer?.copy(done = ok, error = if (ok) null else "Instalación rechazada")) }
                say(if (ok) "APK instalado" else "El TV rechazó la instalación: ${r.output.trim().take(160)}")
                if (ok) _state.update { it.copy(apps = null) }
            }
            Confirm.Reboot -> withAdb("Reiniciando") { a ->
                runCatching { a.shell(AdbCommands.reboot()) }
                a.close(); client = null
                _state.update { it.copy(link = LinkState.Error, linkMessage = "El TV se está reiniciando. Vuelve a conectar en un minuto.") }
            }
            is Confirm.ApplyPlan -> withAdb("Aplicando el plan") { a -> applyPlan(a, c.plan) }
            is Confirm.Restore -> withAdb("Restaurando") { a ->
                val id = _state.value.activeId ?: return@withAdb
                val report = DebloatRunner(a, id, clock, record = ::remember).restore(c.packages)
                say(report.error ?: "Restauradas ${report.done}")
                afterRun(a, report)
            }
        }
    }

    fun close() {
        stopDiscovery()
        disconnect()
    }

    companion object {
        /** Solo para diagnosticar las pruebas: el último controlador creado (no guarda datos del usuario). */
        internal var lastCreated: DeviceToolsController? = null
        /** El ratón sigue encendido mientras se escribe o se usan más teclas: hace falta para elegir dónde escribir. */
        private val mouseTabs = setOf(DevTab.Remote, DevTab.Keyboard, DevTab.Keys)
        const val maxTransfer = 300 * 1024 * 1024
        const val tlsTimeoutMs = 10_000
        /** Espera antes de volver a conectar solo tras un corte (las pruebas la acortan). */
        internal var comeBackMs = 1_500L
        internal var searchMs = 20_000L
        /** Tiempo mínimo escuchando anuncios Bonjour aunque el barrido del 5555 haya acabado antes (las pruebas lo acortan). */
        internal var listenMs = 5_000L
        /** Espera entre las dos lecturas de /proc/stat (las pruebas la acortan). */
        internal var cpuGapMs = 1_000L
        /** Cada cuánto se refresca el Monitor en automático (las pruebas lo acortan). */
        internal var monitorEveryMs = 5_000L
        /** Tipos Bonjour de ADB (también en NSBonjourServices de project.yml). */
        val discoveryTypes = listOf("_adb._tcp", "_adb-tls-connect._tcp", "_adb-tls-pairing._tcp")
    }
}
