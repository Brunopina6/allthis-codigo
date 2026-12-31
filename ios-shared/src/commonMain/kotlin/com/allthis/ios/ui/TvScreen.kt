package com.allthis.ios.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.LocalVisualPrefs
import com.allthis.ios.OverrideBack
import com.allthis.ios.adb.DevState
import com.allthis.ios.adb.DevTab
import com.allthis.ios.adb.DeviceToolsController
import com.allthis.ios.adb.Reach
import com.allthis.ios.adb.TvDevice
import com.allthis.ios.adb.TvExtrasState
import com.allthis.ios.adb.TvKey
import com.allthis.ios.data.Feedback
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.HapticKind
import com.allthis.ios.data.SizeFormat
import com.allthis.ios.data.Store
import com.allthis.ios.data.formatMillis
import com.allthis.ios.systemReducesMotion

/**
 * Device Tools en el iPhone: mando, estado medido, apps, captura, optimización reversible y consola para un TV o TV Box Android propio,
 * por ADB en la red local (depuración por red clásica o «Depuración inalámbrica» con código). Estado, Mando y Herramientas van en la
 * barra de abajo; lo demás se abre encima ([DevTab]) y vuelve a la sección de la que se salió.
 */
@Composable
internal fun DeviceToolsScreen(store: Store, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    // Sin conexión, lo que estaba abierto se recuerda: tras un bloqueo la pantalla se crea de nuevo y no debe perderse lo escrito.
    var open by rememberSaveable { mutableStateOf("") }
    val vm = remember { DeviceToolsController(store, scope).also { c -> DevTab.entries.firstOrNull { it.name == open }?.let(c::setTab) } }
    DisposableEffect(Unit) { onDispose { vm.close() } }
    LaunchedEffect(Unit) { vm.searchOnOpen() }
    val s by vm.state.collectOnUi()
    val data by store.data.collectOnUi()
    LaunchedEffect(s.tab, s.activeId) { open = if (s.activeId == null && s.tab in offline) s.tab.name else "" }
    val prefs = LocalVisualPrefs.current; val still = systemReducesMotion()
    CompositionLocalProvider(
        LocalVisualPrefs provides prefs.copy(animationsEnabled = prefs.animationsEnabled && !still),
        LocalTvBuzz provides remember(store) { { Feedback.play(store.data.value, HapticKind.LIGHT) } },
    ) {
        val active = data.tvDevices.firstOrNull { it.id == s.activeId }
        val gap = with(LocalDensity.current) { safeArea().getBottom(this).toDp() }
        var goal by rememberSaveable { mutableStateOf("") }
        when {
            active == null && s.tab !in offline -> Column(Modifier.fillMaxSize().padding(bottom = gap)) { Notices(vm, s); Box(Modifier.weight(1f)) { Entry(vm, s, data.tvDevices, data.tvAutoSearch, onBack) { goal = it; vm.setTab(DevTab.Devices) } } }
            active != null && s.connected && s.tab.section -> Sections(vm, s, active, gap, onBack) { goal = it; vm.setTab(DevTab.Devices) }
            else -> Page(vm, s, store, active, data.tvDevices, data.tvAutoSearch, gap, goal, { goal = "" }, onBack)
        }
    }
    s.confirm?.let { c -> ConfirmBox(c, vm) }
    s.pair?.let { p -> PairDialog(vm, p) }
}

/** Lo que se puede abrir sin estar conectado. */
private val offline = setOf(DevTab.Devices, DevTab.Settings)

/** Lo que hay que saber ahora: un aviso, que se quita tocándolo, y lo que se está haciendo. Siempre a la vista, sin tapar nada. */
@Composable
private fun Notices(vm: DeviceToolsController, s: DevState) = Column(Modifier.fillMaxWidth().padding(horizontal = 15.dp)) {
    val shape = RoundedCornerShape(18.dp); val live = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    s.message?.let { m -> Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(shape).background(AllThisColors.Surface).tvButton(onClick = vm::consumeMessage).padding(horizontal = 14.dp, vertical = 12.dp)) { TvNote(m, live.testTag("devtools-mensaje"), AllThisColors.Ink) } }
    s.busy?.let { b -> Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(shape).background(AllThisColors.Surface).padding(start = 14.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) { TvNote("$b…", live.weight(1f).testTag("devtools-ocupado"), AllThisColors.Ink); SubtleButton("Cancelar", vm::cancelBusy) } }
}

// ---------- Entrada ----------

@Composable
private fun Entry(vm: DeviceToolsController, s: DevState, devices: List<TvDevice>, auto: Boolean?, onClose: () -> Unit, onList: (String) -> Unit) {
    var kind by rememberSaveable { mutableStateOf(TvKind.Android) }
    val saved = devices.sortedWith(compareByDescending<TvDevice> { it.lastConnected ?: 0L }.thenBy { !it.favorite }).take(3).map { d ->
        val r = s.reach(d); TvHeader(d.alias, r == Reach.Seen || r == Reach.Answers, "Guardado · ${r.label.lowercase()}. Toca para conectar") to { vm.connect(d) }
    }
    val fresh = s.discovered.filter { f -> f.endpoint != null && !f.pairing && devices.none { it.host == f.endpoint.host } }.map { f ->
        TvHeader(f.name, false, when { f.portOnly -> "Puerto 5555 abierto: sin confirmar hasta conectar"; f.tls -> "Se anuncia · hay que emparejar con el código"; else -> "Se anuncia. Toca para guardarlo y conectar" }) to { vm.addAndConnect(f)?.let(vm::say); Unit }
    }
    val text = s.discoverError?.let { "$it Si has negado el permiso, se cambia en Ajustes › Privacidad y seguridad › Red local." }
        ?: if (s.discovering || s.searched) searchText(s.discovering, s.discovered.size, s.searched, s.scan)
        else if (auto == null) "Busca en tu Wi-Fi los que se anuncian o tienen abierto el puerto 5555. No se les envía ninguna orden. iOS te pedirá permiso para la red local." else null
    TvEntryPanel(kind, { kind = it }, text, s.discovering, saved + fresh, vm::toggleDiscovery, { onList("anadir") }, {
        if (devices.size == 1) vm.openPair(devices.single()) else { onList(if (devices.isEmpty()) "anadir" else ""); vm.say(if (devices.isEmpty()) "Guarda primero el equipo con la IP y el puerto que enseña el TV. Después, pulsa «Emparejar»." else "Pulsa «Emparejar» en el equipo que quieras.") }
    }, { onList("ayuda") }, onClose, { vm.setTab(DevTab.Settings) }, if (devices.isEmpty()) null else ({ onList("") }))
}

// ---------- Las tres secciones ----------

@Composable
private fun Sections(vm: DeviceToolsController, s: DevState, d: TvDevice, gap: Dp, onExit: () -> Unit, onDevices: (String) -> Unit) {
    val x by vm.extras.state.collectOnUi()
    val at = when (s.tab) { DevTab.Home -> TvSection.State; DevTab.Tools -> TvSection.Tools; else -> TvSection.Remote }
    val head = TvHeader(d.alias, s.connected, s.link.label + (s.monitor?.reply?.let { " · respondió en $it ms" } ?: ""))
    TvPanels(at, { vm.setTab(when (it) { TvSection.State -> DevTab.Home; TvSection.Remote -> DevTab.Remote; TvSection.Tools -> DevTab.Tools }) }, head, { onDevices("") }, { vm.key(TvKey.Power, felt = true) },
        (gap - 8.dp).coerceAtLeast(6.dp), { Notices(vm, s) }) { room ->
        when (at) {
            TvSection.State -> TvHealthPanel(healthOf(vm, s, x), { vm.extras.askTrimCaches() }, { vm.refreshHealth() }, { vm.setTab(DevTab.Monitor) }, { vm.askForceStop(it.pkg) }, { vm.setTab(DevTab.Apps) })
            TvSection.Remote -> Remote(vm, s, room)
            TvSection.Tools -> TvToolsPanel { useTool(vm, d, it, onExit, onDevices) }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.Remote(vm: DeviceToolsController, s: DevState, room: Dp) =
    TvRemotePanel(room, s.pad, vm::setPad, { vm.key(it, felt = true) }, vm::turn, { vm.setTab(DevTab.Keyboard) }, { vm.setTab(DevTab.Apps) }, { vm.setTab(DevTab.Keyboard) }) { p, high -> TvTouchArea(vm, p, high) }

private fun useTool(vm: DeviceToolsController, d: TvDevice, t: TvTool, onExit: () -> Unit, onDevices: (String) -> Unit) { when (t) {
    TvTool.Capture -> vm.setTab(DevTab.Capture); TvTool.Record -> vm.setTab(DevTab.Record)
    TvTool.Send -> { vm.setTab(DevTab.Files); FileIo.pickAny { p -> p.firstOrNull()?.let(vm::sendFile) } }
    TvTool.Install -> { vm.setTab(DevTab.Files); FileIo.pickAny { p -> p.firstOrNull()?.let(vm::prepareInstall) } }
    TvTool.Uninstall -> vm.setTab(DevTab.Apps); TvTool.Hotspot -> vm.setTab(DevTab.Hotspot); TvTool.Add -> onDevices("buscar"); TvTool.History -> vm.setTab(DevTab.History)
    TvTool.Settings -> vm.setTab(DevTab.Settings); TvTool.Pair -> vm.openPair(d); TvTool.Files -> vm.setTab(DevTab.Files); TvTool.Mirror -> vm.setTab(DevTab.Mirror)
    TvTool.Keys -> vm.setTab(DevTab.Keys); TvTool.Optimize -> vm.setTab(DevTab.Optimize); TvTool.Console -> vm.setTab(DevTab.Console)
    TvTool.Reboot -> vm.askReboot(); TvTool.ResetKey -> vm.askRevoke(d); TvTool.Exit -> onExit()
} }

/** Lo medido, escrito. Nada se calcula ni se puntúa: si el equipo no lo da, no hay dato. */
internal fun healthOf(vm: DeviceToolsController, s: DevState, x: TvExtrasState): TvHealth {
    fun amount(freeKb: Long, totalKb: Long): TvAmount? { if (totalKb <= 0) return null; val f = SizeFormat.bytes(freeKb * 1024).split(' '); return TvAmount(f[0], f.getOrElse(1) { "" }, SizeFormat.bytes(totalKb * 1024), 1f - freeKb.toFloat() / totalKb) }
    fun app(pkg: String, bytes: Long, part: Float = 0f) = TvAppUse(pkg, s.nameOf(pkg) ?: appLabel(pkg), SizeFormat.bytes(bytes), part, x.icons[pkg]?.let { i -> @Composable { m: Modifier -> TvAppIcon(i, m) } }, vm.canStop(pkg))
    val disk = s.monitor?.disk
    return TvHealth(
        s.measuring, s.monitor != null, s.use != null, s.monitor?.mem?.let { amount(it.availableKb, it.totalKb) }, s.monitor?.let { "Medido: ${formatMillis(it.at)}" + (s.use?.open?.let { p -> ". Abierta entonces: ${s.nameOf(p) ?: appLabel(p)}" } ?: "") } ?: "Sin medir",
        s.use?.memory?.entries?.sortedByDescending { it.value }?.take(3)?.map { app(it.key, it.value * 1024) },
        disk?.let { amount(it.availableKb, it.totalKb) },
        if (disk == null) null else s.use?.sizes?.entries?.sortedByDescending { it.value.total }?.filter { it.value.total > 0 }?.take(3)?.map { app(it.key, it.value.total, (it.value.total / 1024f / disk.totalKb).coerceIn(0f, 1f)) },
    )
}

// ---------- Lo que se abre encima ----------

@Composable
private fun Page(vm: DeviceToolsController, s: DevState, store: Store, active: TvDevice?, devices: List<TvDevice>, auto: Boolean?, gap: Dp, goal: String, onGoal: () -> Unit, onExit: () -> Unit) {
    val x by vm.extras.state.collectOnUi(); val plus by vm.plus.state.collectOnUi()
    val cards = rememberSaveableStateHolder()
    fun back() { onGoal(); when { s.remoteOpen -> vm.openRemote(false); active == null -> vm.setTab(DevTab.Remote); s.connected -> vm.setTab(s.from); else -> vm.disconnect() } }
    OverrideBack { back() }
    val list = key(s.tab) { rememberLazyListState() }
    LaunchedEffect(goal, s.tab) { if (s.tab == DevTab.Devices && goal in listOf("anadir", "ayuda")) { val n = list.layoutInfo.totalItemsCount; if (n > 1) list.scrollToItem(if (goal == "ayuda") n - 1 else n - 2) } }
    val waiting = active != null && !s.connected
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TvRound(Icons.AutoMirrored.Outlined.ArrowBack, "Volver", "tv-volver") { back() }
            Text(if (waiting) "Conexión" else if (s.remoteOpen) "Mando" else s.tab.label, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold), color = TvLook.over, modifier = Modifier.weight(1f).semantics { heading() }.testTag("tv-titulo"))
        }
        Notices(vm, s)
        // Sobre el atardecer, los textos sueltos de las herramientas no se leerían: van en una hoja con el fondo del tema.
        val sheet = if (TvLook.sunset) Modifier.clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)).background(AllThisColors.Background) else Modifier
        if (s.remoteOpen && s.connected) BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) { val room = maxHeight; Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 15.dp).padding(bottom = 10.dp).testTag("mando")) { Remote(vm, s, room) } }
        else LazyColumn(Modifier.weight(1f).fillMaxWidth().then(sheet).testTag("devtools-lista"), list, contentPadding = PaddingValues(start = 15.dp, end = 15.dp, top = if (TvLook.sunset) 15.dp else 4.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (active == null) { if (s.tab == DevTab.Settings) settingsPage(vm, store, auto) else devicesSection(cards, vm, s, devices, auto, goal == "ayuda") }
            else if (!s.connected) item("estado") { StatusCard(vm, s, active) }
            else when (s.tab) {
                DevTab.Apps -> appsTab(vm, s, x, active)
                DevTab.Capture -> item("captura") { CaptureTab(vm, s) }
                DevTab.Record -> item("grabar") { RecordCard(vm, x) }
                DevTab.Optimize -> optimizeTab(vm, s, active)
                DevTab.Monitor -> { item("monitor") { MonitorTab(vm, s) }; item("memoria") { MemoryCard(vm, s) } }
                DevTab.Mirror -> item("directo") { MirrorTab(vm.mirror) }
                DevTab.Console -> { item("consola") { ConsoleTab(vm, s) }; item("consola-libre") { FreeConsoleCard(vm, plus) } }
                DevTab.Files -> { item("archivos") { FilesTab(vm, s) }; tvFiles(vm, x) }
                DevTab.Keyboard -> item("teclado") { KeyboardCard(vm, plus, store) }
                DevTab.Keys -> { item("reproduciendo") { NowCard(vm, plus) }; item("mas-teclas") { MoreKeysCard(vm, active) }; channelsSection(vm, plus) }
                DevTab.Devices -> { item("estado") { StatusCard(vm, s, active) }; devicesSection(cards, vm, s, devices, auto, goal == "ayuda"); item("salir") { AllThisCard(Modifier.fillMaxWidth()) { TvNote("Al salir se corta la conexión con el TV."); SubtleButton("Salir de Device Tools", onExit, Modifier.testTag("tv-salir")) } } }
                DevTab.History -> historyPage(vm, active)
                DevTab.Settings -> settingsPage(vm, store, auto)
                DevTab.Hotspot -> item("movil") { HotspotCard() }
                DevTab.Home, DevTab.Remote, DevTab.Tools -> Unit
            }
        }
        if (s.connected && s.tab.bar) RemoteBar(vm, s.remoteOpen, gap) else Spacer(Modifier.fillMaxWidth().then(if (TvLook.sunset) Modifier.background(AllThisColors.Background) else Modifier).height(gap))
    }
}

/** Todas las aplicaciones con memoria en uso, de más a menos. */
@Composable
private fun MemoryCard(vm: DeviceToolsController, s: DevState) = AllThisCard(Modifier.fillMaxWidth().testTag("monitor-memoria")) {
    TvHead("Memoria por aplicación")
    val all = s.use?.memory
    if (all == null) TvNote(if (s.measuring) "Preguntando al TV. Puede tardar unos segundos." else if (s.use == null) "Todavía no se ha medido." else "El TV no deja leerlo.", Modifier.padding(top = 4.dp))
    else { TvNote("Medido: ${formatMillis(s.use.at)}. Es el reparto que hace Android (PSS) y cuenta también las del sistema."); all.entries.sortedByDescending { it.value }.take(40).forEach { (pkg, kb) -> Row(Modifier.fillMaxWidth().padding(top = 8.dp)) { TvNote(s.nameOf(pkg) ?: pkg, Modifier.weight(1f), AllThisColors.Ink); TvNote(SizeFormat.bytes(kb * 1024)) } } }
    SubtleButton("Medir", { vm.refreshHealth() }, Modifier.testTag("monitor-medir-apps"))
}

private fun LazyListScope.historyPage(vm: DeviceToolsController, d: TvDevice) {
    val all = vm.historyOf(d.id).sortedByDescending { it.time }
    item("historial") { AllThisCard(Modifier.fillMaxWidth().testTag("tv-historial")) {
        TvHead("Cambios hechos por AllThis en este TV")
        TvNote(if (all.isEmpty()) "Todavía no hay ninguno." else "Las aplicaciones que se han desactivado o vuelto a activar. Para deshacer algo, abre Optimizar.")
        TvNote("Instalar, desinstalar, borrar archivos o cambiar permisos aún no queda apuntado aquí.", Modifier.padding(top = 4.dp))
        SubtleButton("Abrir Optimizar", { vm.setTab(DevTab.Optimize) }, Modifier.testTag("tv-historial-optimizar"))
    } }
    all.take(100).forEachIndexed { i, h -> item("cambio-$i") { AllThisCard(Modifier.fillMaxWidth()) {
        Text((if (h.disable) "Desactivar " else "Activar ") + (com.allthis.ios.adb.KnownApps.names[h.pkg] ?: h.pkg), color = AllThisColors.Ink, fontWeight = FontWeight.SemiBold)
        TvNote(listOf(formatMillis(h.time), if (h.ok) "hecho" else if (h.note in com.allthis.ios.adb.DebloatRunner.unsure) "no se sabe si se hizo" else "no se hizo", h.note).filter { it.isNotBlank() }.joinToString(" · "))
    } } }
}

private fun LazyListScope.settingsPage(vm: DeviceToolsController, store: Store, auto: Boolean?) {
    item("fondo") { AllThisCard(Modifier.fillMaxWidth()) {
        TvHead("Fondo"); TvNote("Solo cambia Device Tools. El tema de AllThis se queda como está.")
        BackdropChoice { b -> store.update { it.copy(tvBackdrop = b.key) } }
    } }
    item("al-entrar") { AllThisCard(Modifier.fillMaxWidth()) {
        SwitchRow("Buscar televisores al entrar", auto == true, vm::allowSearch, Modifier.testTag("tv-buscar-al-entrar"))
        TvNote("Escucha los que se anuncian en tu Wi-Fi y mira qué direcciones tienen abierto el puerto 5555. No les envía ninguna orden.")
    } }
    item("tacto") { AllThisCard(Modifier.fillMaxWidth().testTag("tv-tacto")) {
        val p = LocalVisualPrefs.current
        TvHead("Al pulsar"); TvNote("Vibración: ${if (p.hapticsEnabled) "activada" else "desactivada"}. Hundimiento de la cruceta y del OK: ${if (p.animationsEnabled) "activado" else "desactivado"}.", color = AllThisColors.Ink)
        TvNote("Se cambian en los ajustes de AllThis, con «Respuesta háptica» y «Animaciones». «Reducir movimiento», en Accesibilidad del iPhone, también quita el hundimiento.")
    } }
    item("limites") { AllThisCard(Modifier.fillMaxWidth().testTag("tv-limites")) {
        TvHead("Lo que no hace")
        for (t in listOf("El nivel de volumen del TV no se puede leer: la ruleta sube y baja, pero no enseña cuánto hay.", "El asistente de voz del TV no se abre desde aquí. El micrófono dicta un texto con el del iPhone.", "Encender el TV solo funciona si sigue conectado a la red en reposo. Si no, usa su mando.", "Cada marca decide qué teclas y qué datos permite."))
            TvNote("• $t", Modifier.padding(top = 4.dp))
    } }
}

/** Los tres fondos, pintados como son. Con letra grande, uno por fila: de tres en tres se partían los nombres. */
@Composable
private fun BackdropChoice(onPick: (TvBackdrop) -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    @Composable fun Swatch(b: TvBackdrop, m: Modifier) { val on = b == TvLook.backdrop; Box(m.clip(shape).background(TvLook.sky(b)).border(if (on) 3.dp else 1.dp, if (on) TvLook.blue else AllThisColors.OutlineStrong, shape)) }
    @Composable fun Name(b: TvBackdrop, m: Modifier, align: TextAlign) = Text(b.label, style = MaterialTheme.typography.bodySmall.copy(fontWeight = if (b == TvLook.backdrop) FontWeight.SemiBold else FontWeight.Normal), color = AllThisColors.Ink, textAlign = align, modifier = m)
    @Composable fun Modifier.choice(b: TvBackdrop) = clip(shape).tvButton { onPick(b) }.semantics(mergeDescendants = true) { role = Role.RadioButton; selected = b == TvLook.backdrop; contentDescription = "Fondo ${b.label}" }.testTag("tv-fondo-${b.name}").padding(4.dp)
    if (LocalDensity.current.fontScale >= 1.5f) Column(Modifier.fillMaxWidth().padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TvBackdrop.entries.forEach { b -> Row(Modifier.fillMaxWidth().choice(b), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) { Swatch(b, Modifier.width(72.dp).height(64.dp)); Name(b, Modifier.weight(1f), TextAlign.Start) } }
    } else Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TvBackdrop.entries.forEach { b -> Column(Modifier.weight(1f).choice(b), horizontalAlignment = Alignment.CenterHorizontally) { Swatch(b, Modifier.fillMaxWidth().height(96.dp)); Name(b, Modifier.padding(top = 6.dp).heightIn(min = 34.dp), TextAlign.Center) } }
    }
}

@Composable
private fun HotspotCard() = AllThisCard(Modifier.fillMaxWidth().testTag("tv-movil")) {
    TvHead("Dar internet al TV con el iPhone")
    listOf("En el iPhone abre Ajustes › Punto de acceso personal y activa «Permitir a otros conectarse». AllThis no puede encenderlo por ti: iOS no lo permite.",
        "Si el TV no ve la red, activa ahí mismo «Maximizar compatibilidad», si tu iPhone la tiene.",
        "En el TV abre Ajustes › Red, elige el nombre de tu iPhone y escribe la contraseña que enseña el iPhone.",
        "Al cambiar de red, el TV tendrá otra IP. Mírala en Ajustes › Red del TV y añádelo de nuevo en Equipos.",
    ).forEachIndexed { i, t -> TvNote("${i + 1}. $t", Modifier.padding(top = 6.dp)) }
    TvNote("El vídeo gasta muchos datos de tu tarifa.", Modifier.padding(top = 8.dp), AllThisColors.Ink)
}
