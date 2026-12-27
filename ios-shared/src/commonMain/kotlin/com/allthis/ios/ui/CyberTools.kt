package com.allthis.ios.ui

import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.ThemeState
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.BonjourService
import com.allthis.ios.data.Clipboard
import com.allthis.ios.data.CveItem
import com.allthis.ios.data.CyberHistory
import com.allthis.ios.data.CyberReport
import com.allthis.ios.data.Decoders
import com.allthis.ios.data.DnsName
import com.allthis.ios.data.DnsRecord
import com.allthis.ios.data.Doh
import com.allthis.ios.data.Finding
import com.allthis.ios.data.HashId
import com.allthis.ios.data.HeaderReport
import com.allthis.ios.data.HeaderState
import com.allthis.ios.data.Hop
import com.allthis.ios.data.IcmpKind
import com.allthis.ios.data.IcmpOutcome
import com.allthis.ios.data.InventoryDiff
import com.allthis.ios.data.IpVersions
import com.allthis.ios.data.IpVersionsReport
import com.allthis.ios.data.LanDevice
import com.allthis.ios.data.LanInventory
import com.allthis.ios.data.MailAuth
import com.allthis.ios.data.Nbns
import com.allthis.ios.data.NetLab
import com.allthis.ios.data.NetPolicy
import com.allthis.ios.data.NetProbe
import com.allthis.ios.data.NvdCve
import com.allthis.ios.data.Oui
import com.allthis.ios.data.Ping
import com.allthis.ios.data.Rdap
import com.allthis.ios.data.RdapInfo
import com.allthis.ios.data.SecHeaders
import com.allthis.ios.data.Severity
import com.allthis.ios.data.Store
import com.allthis.ios.data.SubnetCalc
import com.allthis.ios.data.SubnetResult
import com.allthis.ios.data.Time
import com.allthis.ios.data.Traceroute
import com.allthis.ios.data.WakeOnLan
import com.allthis.ios.data.WifiNow
import com.allthis.ios.data.WolSender
import com.allthis.ios.data.echoAwait
import com.allthis.ios.data.formatMillis
import com.allthis.ios.data.gatewaysAwait
import com.allthis.ios.data.udpQueryAwait
import com.allthis.ios.data.isoDay
import com.allthis.ios.data.reverseAwait
import com.allthis.ios.data.tcpAwait
import com.allthis.ios.data.udpAwait
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// CyberLab · «Mi Wi-Fi», «Consultas» y «Utilidades» (plan completo, 10-dic). Cada tarjeta explica para qué sirve y qué se envía.

@Composable
private fun CtTitle(text: String) = Text(text, style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, fontWeight = FontWeight.SemiBold)

@Composable
private fun CtNote(text: String, tag: String? = null) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = if (tag != null) Modifier.testTag(tag) else Modifier)

@Composable
private fun CtLine(text: String, tag: String? = null, color: Color = AllThisColors.Ink, mono: Boolean = false) =
    SelectionContainer {
        Text(text, color = color, fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
            style = if (mono) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
            modifier = if (tag != null) Modifier.testTag(tag) else Modifier)
    }

@Composable
private fun CtFinding(f: Finding, tag: String? = null) {
    Column(Modifier.fillMaxWidth().let { if (tag != null) it.testTag(tag) else it }) {
        Text("${f.severity.label} · ${f.title}", fontWeight = FontWeight.SemiBold, color = severityTextColor(f.severity))
        if (f.detail.isNotBlank()) Text(f.detail, color = AllThisColors.Ink, style = MaterialTheme.typography.bodySmall)
        if (f.recommendation.isNotBlank()) Text(f.recommendation, color = AllThisColors.InkSoft, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun CtSaveShare(store: Store?, kind: String, target: String, findings: List<Finding>, notes: List<String>, tag: String, onMsg: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (store != null) SubtleButton("Guardar informe", { onMsg(CyberHistory.savedMessage(CyberHistory.add(store, kind, target, findings, notes))) }, Modifier.testTag("guardar-$tag"), icon = AllThisIcons.History)
        SubtleButton("Compartir", { BackupFiles.shareText(CyberReport.plain(kind, target, findings, notes)) }, Modifier.testTag("compartir-$tag"), icon = AllThisIcons.Share)
    }
}

@Composable
private fun CtCheck(checked: Boolean, onChange: (Boolean) -> Unit, text: String, tag: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, onChange, modifier = Modifier.testTag(tag))
        Text(text, color = AllThisColors.Ink, style = MaterialTheme.typography.bodyMedium)
    }
}

/** Identificador de los ecos de esta sesión (16 bits), para no confundirlos con otros pings del sistema. */
private val echoIdent = kotlin.random.Random.nextInt(1, 0xFFFF)

// ════════════════════════════════════ Mi Wi-Fi ════════════════════════════════════

/** Inventario de la Wi-Fi propia, ping, traceroute y Wake-on-LAN. */
@Composable
fun CyberWifiPanel(store: Store?, onMsg: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // ── Mi Wi-Fi ahora ──
        var wifi by remember { mutableStateOf<List<String>?>(null) }
        var wifiBusy by remember { mutableStateOf(false) }
        AllThisCard(Modifier.fillMaxWidth().testTag("tarjeta-wifi-actual")) {
            CtTitle("Mi Wi-Fi ahora")
            CtNote("La IP del iPhone, la máscara, la red y la IP del router (puerta de enlace), como en Network Analyzer o Fing. Lo da el propio iPhone: no se envía nada. El nombre de la Wi-Fi (SSID) no se puede: iOS exige un permiso que AllThis no tiene.")
            SubtleButton(if (wifiBusy) "Leyendo…" else "Ver los datos de mi Wi-Fi", {
                if (wifiBusy) return@SubtleButton
                wifiBusy = true
                scope.launch {
                    try {
                        val d = WifiNow.details(NetProbe.interfaces(), NetLab.gatewaysAwait())
                        wifi = d?.let { WifiNow.lines(it) } ?: listOf("No estás conectado a una Wi-Fi (o iOS no da sus direcciones).")
                    } finally { wifiBusy = false }
                }
            }, Modifier.testTag("wifi-datos"), icon = AllThisIcons.Wifi)
            wifi?.forEach { CtLine(it, "wifi-linea", mono = true) }
        }

        InventoryCard(store, onMsg)

        // ── Ping ──
        var pingHost by rememberPlain()
        val pings by rememberField(remember { mutableStateListOf<IcmpOutcome>() })
        var pingMsg by rememberField<String?>(null)
        var pingJob by remember { mutableStateOf<Job?>(null) }
        StoppedByLock({ pingJob != null }, { pingJob?.cancel(); pingJob = null }) { pingMsg = STOPPED_BY_LOCK }
        var pingTarget by rememberField<String?>(null)
        // El consejo es para un ping entero: parado a medias no dice nada.
        var pingDone by rememberField(false)
        AllThisCard(Modifier.fillMaxWidth().testTag("tarjeta-ping")) {
            CtTitle("Ping")
            CtNote("¿Responde un equipo o un servidor, y cuánto tarda? Manda ${Ping.COUNT} ecos ICMP, uno por segundo (como el ping de un ordenador). Solo IPv4.")
            AllThisTextField(pingHost, { pingHost = it; pingMsg = null }, "Nombre o IP (p. ej. 192.168.1.1 o ejemplo.com)", Modifier.fillMaxWidth().testTag("ping-host"))
            if (pingJob == null) SubtleButton("Hacer ping", {
                val (host, err) = Ping.target(pingHost)
                if (host == null) { pingMsg = err; return@SubtleButton }
                pings.clear(); pingMsg = null; pingDone = false; pingTarget = host
                pingJob = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
                    try {
                        val r = Ping.run(echo = { seq -> NetLab.echoAwait(host, 64, echoIdent, seq, Ping.TIMEOUT_MS) }, onEach = { pings += it })
                        pingMsg = Ping.summary(r); pingDone = true
                    } finally { pingJob = null }
                }
                pingJob?.start()
            }, Modifier.testTag("ping-iniciar"), icon = AllThisIcons.Wifi)
            else SubtleButton("Parar", { pingJob?.cancel(); pingJob = null; pingMsg = Ping.summary(pings.toList()) }, Modifier.testTag("ping-parar"), color = AllThisColors.Danger)
            pings.forEach { o ->
                CtLine(when (o.kind) {
                    IcmpKind.REPLY -> "Respuesta de ${o.from}: ${o.ms} ms"
                    IcmpKind.TIMEOUT -> "Sin respuesta (${Ping.TIMEOUT_MS / 1000} s)"
                    IcmpKind.ERROR -> o.error ?: "Error"
                    else -> "${o.kind.label} desde ${o.from ?: "?"}"
                }, "ping-linea", mono = true)
            }
            pingMsg?.let { CtLine(it, "ping-resumen") }
            if (pingTarget != null && pingDone && pings.isNotEmpty() && pings.none { it.kind == IcmpKind.REPLY })
                CtNote("Muchos equipos y servidores no contestan al ping a propósito (cortafuegos): eso no significa que estén caídos. Prueba «Latencia» por TCP en la pestaña «Red».", "ping-consejo")
        }

        // ── Traceroute ──
        var trHost by rememberPlain()
        val hops by rememberField(remember { mutableStateListOf<Hop>() })
        var trMsg by rememberField<String?>(null)
        var trJob by remember { mutableStateOf<Job?>(null) }
        StoppedByLock({ trJob != null }, { trJob?.cancel(); trJob = null }) { trMsg = STOPPED_BY_LOCK }
        AllThisCard(Modifier.fillMaxWidth().testTag("tarjeta-traceroute")) {
            CtTitle("Traceroute (ruta)")
            CtNote("Muestra por qué routers pasa tu conexión hasta un servidor y cuánto tarda cada salto. Sirve para ver si el corte está en tu casa, en tu operador o más allá. Un eco por salto, hasta ${Traceroute.MAX_HOPS}. El nombre de cada salto se pregunta por DNS inverso al DNS de tu conexión (como hace el traceroute de un ordenador).")
            AllThisTextField(trHost, { trHost = it; trMsg = null }, "Destino (p. ej. ejemplo.com o 1.1.1.1)", Modifier.fillMaxWidth().testTag("traza-host"))
            if (trJob == null) SubtleButton("Trazar ruta", {
                val (host, err) = Ping.target(trHost)
                if (host == null) { trMsg = err; return@SubtleButton }
                hops.clear(); trMsg = null
                trJob = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
                    try {
                        val r = Traceroute.run(probe = { ttl -> NetLab.echoAwait(host, ttl, echoIdent, 1000 + ttl, Traceroute.TIMEOUT_MS) },
                            reverse = { ip -> NetLab.reverseAwait(ip) },
                            onHop = { h -> val i = hops.indexOfFirst { it.ttl == h.ttl }; if (i >= 0) hops[i] = h else hops += h })
                        trMsg = when {
                            Traceroute.reached(r) -> "Destino alcanzado en ${r.size} saltos."
                            r.lastOrNull()?.kind == IcmpKind.ERROR -> "No se pudo: error en el salto ${r.last().ttl}."
                            r.lastOrNull()?.kind == IcmpKind.UNREACHABLE -> "Un router dice que el destino es inalcanzable."
                            else -> "No se llegó al destino: los últimos saltos no contestan (muchos servidores no responden al ping)."
                        }
                    } finally { trJob = null }
                }
                trJob?.start()
            }, Modifier.testTag("traza-iniciar"), icon = AllThisIcons.Search)
            else SubtleButton("Parar", { trJob?.cancel(); trJob = null; trMsg = "Parado." }, Modifier.testTag("traza-parar"), color = AllThisColors.Danger)
            hops.forEach { h -> CtLine(Traceroute.line(h), "traza-salto", mono = true) }
            trMsg?.let { CtLine(it, "traza-resumen") }
        }

        // ── Wake-on-LAN ──
        var mac by rememberField("")
        var wolIp by rememberField("")
        var wolMine by remember { mutableStateOf(false) }
        val wolOut by rememberField(remember { mutableStateListOf<String>() })
        AllThisCard(Modifier.fillMaxWidth().testTag("tarjeta-wol")) {
            CtTitle("Encender un equipo (Wake-on-LAN)")
            CtNote("Despierta un ordenador o un NAS tuyo que tenga Wake-on-LAN activado, enviándole el «paquete mágico» con su MAC. iOS no deja ver la MAC de otros equipos: mírala en el propio equipo o en tu router.")
            AllThisTextField(mac, { mac = it; wolOut.clear() }, "MAC (p. ej. 00:11:32:AA:BB:CC)", Modifier.fillMaxWidth().testTag("wol-mac"))
            WakeOnLan.parseMac(mac)?.let { m -> CtNote("Fabricante: ${Oui.vendor(m)}", "wol-fabricante") }
            AllThisTextField(wolIp, { wolIp = it }, "IP del equipo (opcional, p. ej. 192.168.1.20)", Modifier.fillMaxWidth().testTag("wol-ip"))
            CtCheck(wolMine, { wolMine = it }, "Es mío o tengo permiso", "wol-mio")
            SubtleButton("Enviar paquete mágico", {
                wolOut.clear()
                val m = WakeOnLan.parseMac(mac)
                when {
                    m == null -> wolOut += "Escribe una MAC de 12 cifras hexadecimales (AA:BB:CC:DD:EE:FF)."
                    WakeOnLan.macProblem(m) != null -> wolOut += WakeOnLan.macProblem(m)!!
                    !wolMine -> wolOut += "Marca primero que el equipo es tuyo o tienes permiso."
                    else -> scope.launch {
                        val asked = mac
                        val said = WolSender.send(m, wolIp.trim().ifBlank { null }, NetProbe.interfaces()) { ip, port, data, bc -> NetLab.udpAwait(ip, port, data, bc) }
                        if (mac == asked) wolOut += said
                    }
                }
            }, Modifier.testTag("wol-enviar"), icon = AllThisIcons.Wifi)
            wolOut.forEach { CtLine(it, "wol-resultado") }
            CtNote("Sin el permiso de multidifusión de Apple (que no tienen ni AllThis ni LiveContainer), iOS suele bloquear la difusión. Por eso conviene poner la IP del equipo: el envío directo sí está permitido, aunque solo llega si el router aún recuerda ese equipo.")
        }
    }
}

@Composable
private fun InventoryCard(store: Store?, onMsg: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val data = store?.data?.collectAsState()?.value
    val inventory = data?.cyberInventory
    var mine by remember { mutableStateOf(false) }
    var lastFirstRun by rememberField(true)
    var routerIp by rememberField<String?>(null)
    var confirmForget by remember { mutableStateOf<String?>(null) }
    var confirmStale by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    var progress by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var phase by remember { mutableStateOf("") }
    var msg by rememberField<String?>(null)
    var current by rememberField<List<LanDevice>?>(null)
    var lastDiff by rememberField<InventoryDiff?>(null)
    var lastFindings by rememberField<List<Finding>>(emptyList())
    var lastSubnet by rememberField("")
    var editing by rememberField<LanDevice?>(null)
    var alias by rememberField("")
    var confirmClear by remember { mutableStateOf(false) }
    var stopBrowse by remember { mutableStateOf<(() -> Unit)?>(null) }
    DisposableEffect(Unit) { onDispose { stopBrowse?.invoke() } }
    StoppedByLock({ job != null }, { job?.cancel() }) { msg = "$STOPPED_BY_LOCK No se ha guardado nada." }

    AllThisCard(Modifier.fillMaxWidth().testTag("tarjeta-inventario")) {
        CtTitle("Aparatos de mi Wi-Fi")
        CtNote("Como Fing: lista lo que hay conectado a TU Wi-Fi para que veas si hay algo que no reconoces. Escucha lo que anuncian los aparatos (Bonjour) y toca con suavidad cada dirección de tu red (/24 como mucho, ${LanInventory.CONCURRENCY} a la vez): un ping y, si no contesta, un intento de conexión a los puertos 80, 443 y 62078 sin enviar nada. A los que responden les pregunta su nombre por DNS inverso y por NetBIOS (PC con Windows y NAS). iOS pedirá permiso de «Red local».")
        Text("Solo en tu red de casa o de la oficina, o con permiso de quien la lleva. Analizar redes ajenas puede ser ilegal.",
            color = AllThisColors.Danger, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("aviso-inventario"))
        CtCheck(mine, { mine = it }, "Es mi red o tengo permiso", "inventario-mi-red")
        if (job == null) PrimaryButton(if ((inventory?.at ?: 0L) > 0) "Analizar de nuevo" else "Analizar mi Wi-Fi", {
            if (!mine) { msg = "Marca primero que es tu red o tienes permiso."; return@PrimaryButton }
            val (plan, err) = LanInventory.plan(NetProbe.interfaces())
            if (plan == null) { msg = err; return@PrimaryButton }
            msg = null; current = null; lastDiff = null; lastFindings = emptyList()
            job = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
                val found = ArrayList<BonjourService>()
                try {
                    phase = "Escuchando anuncios Bonjour y comprobando ${plan.hosts.size} direcciones de ${plan.subnet}…"
                    progress = 0 to plan.hosts.size
                    // Solo los tipos que declara la app que se ejecuta: dentro de LiveContainer 3.8.0 no están los de ADB.
                    val (types, skipped) = LanInventory.browseTypes(NetLab.declaredBonjour())
                    var browseErr: String? = null
                    if (types.isNotEmpty()) stopBrowse = NetProbe.browse(types, { s ->
                        val i = found.indexOfFirst { it.name == s.name && it.type == s.type }
                        if (i < 0) found += s else if (s.ip != null) found[i] = s
                    }, { e -> browseErr = e })
                    val gateway = NetLab.gatewaysAwait().firstOrNull { plan.contains(it) }
                    val started = Store.now()
                    var seq = 0
                    val sweep = LanInventory.sweepFull(plan, { ip ->
                        LanInventory.probe(ip, { h -> NetLab.echoAwait(h, 64, echoIdent, 20_000 + (seq++ % 10_000), LanInventory.TIMEOUT_MS) },
                            { h, p -> NetProbe.tcpAwait(h, p, LanInventory.TIMEOUT_MS) })
                    }, gateway) { d, t -> progress = d to t }
                    if (sweep.permissionLikely) {
                        msg = LanInventory.PERMISSION_TEXT
                        return@launch
                    }
                    val alive = sweep.alive
                    val left = LanInventory.bonjourMs - (Store.now() - started)
                    if (left > 0) { phase = "Terminando de escuchar Bonjour…"; delay(left) }
                    stopBrowse?.invoke(); stopBrowse = null
                    phase = "Buscando los nombres…"
                    val ips = (alive.map { it.ip } + found.mapNotNull { it.ip }.filter { plan.contains(it) }).distinct()
                    val rdns = LanInventory.reverseNames(ips) { NetLab.reverseAwait(it) }
                    val netbios = LanInventory.netbiosNames(ips.filter { plan.contains(it) }) { ip, q -> NetLab.udpQueryAwait(ip, Nbns.PORT, q, Nbns.TIMEOUT_MS) }
                    val now = Store.now()
                    val cur = LanInventory.merge(plan, alive, found.toList(), rdns, now, netbios)
                    // Se compara con el inventario guardado DE ESTA RED (aunque se analizara otra entre medias).
                    val prevInv = store?.data?.value?.let { LanInventory.previous(it, plan.subnet) }
                    val prev = prevInv?.devices.orEmpty()
                    val firstRun = prev.isEmpty()
                    val diff = LanInventory.diff(prev, cur)
                    if (store != null) LanInventory.save(store, plan.subnet, diff, now)
                    // La red y el router van con la lista: si se para a medias, la guardada sigue siendo de la suya.
                    current = diff.kept + diff.added; lastSubnet = plan.subnet; routerIp = gateway
                    lastDiff = diff
                    lastFirstRun = firstRun
                    lastFindings = LanInventory.findings(diff, firstRun, prevInv?.at ?: 0) + LanInventory.bonjourFindings(skipped, browseErr) + listOfNotNull(LanInventory.blockedFinding(sweep))
                    msg = "${current!!.size} aparatos vistos en ${plan.subnet}" + (if (plan.narrowed) " (tu red es mayor: solo se mira la /24 del iPhone)" else "") + "."
                } finally { stopBrowse?.invoke(); stopBrowse = null; job = null; progress = null }
            }
            job?.start()
        }, Modifier.fillMaxWidth().testTag("analizar-wifi"), icon = AllThisIcons.Wifi)
        else {
            progress?.let { (d, t) -> LinearProgressIndicator(progress = { if (t > 0) d / t.toFloat() else 0f }, modifier = Modifier.fillMaxWidth(), color = ThemeState.current.accent) }
            CtNote(phase, "inventario-fase")
            SubtleButton("Cancelar", { job?.cancel(); msg = "Cancelado: no se ha guardado nada." }, Modifier.testTag("cancelar-inventario"), color = AllThisColors.Danger)
        }
        msg?.let { CtLine(it, "inventario-mensaje") }
        // El primero es el recuento, que ya va en el mensaje.
        lastFindings.drop(1).forEach { CtFinding(it, "inventario-aviso") }

        // Lista: lo recién analizado o, si no, el último inventario guardado.
        val list = current ?: inventory?.devices.orEmpty()
        // «NUEVO» solo si había un inventario anterior de esta red con el que comparar (en el primero, todo sería «nuevo»).
        val newKeys = if (lastDiff != null && !lastFirstRun) lastDiff?.added?.map { it.key + it.ip }?.toSet().orEmpty() else emptySet()
        if (current == null && inventory != null && inventory.at > 0) CtNote("Último análisis: ${formatMillis(inventory.at)} · ${inventory.subnet}", "inventario-fecha")
        list.forEach { d ->
            AllThisCard(Modifier.fillMaxWidth().testTag("aparato"), onClick = { editing = d; alias = d.alias }) {
                Text(d.displayName + (if (current != null && d.ip == routerIp) "  · router" else "") + if ((d.key + d.ip) in newKeys) "  · NUEVO" else "",
                    fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink, modifier = Modifier.testTag("aparato-nombre"))
                CtNote(listOfNotNull(d.ip, d.names.drop(if (d.alias.isBlank()) 1 else 0).take(2).joinToString(", ").ifBlank { null }).joinToString(" · "))
                if (d.services.isNotEmpty()) CtNote("Servicios: " + d.services.joinToString(", "))
                if (d.vendor.isNotBlank()) CtNote("Fabricante (por la MAC que anuncia): ${d.vendor}")
                if (inventory != null && current == null && d.lastSeen < inventory.at) CtNote(LanInventory.seenText(d, inventory.at))
                if (editing?.let { it.key == d.key && it.ip == d.ip } == true && store != null) {
                    AllThisTextField(alias, { alias = it }, "Nombre que le das (p. ej. «Tele del salón»)", Modifier.fillMaxWidth().testTag("alias-aparato"))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SubtleButton("Guardar nombre", {
                            LanInventory.setAlias(store, d, alias)
                            current = current?.map { if (it.key == d.key && it.ip == d.ip) it.copy(alias = alias.trim().take(40)) else it }
                            editing = null
                        }, Modifier.testTag("guardar-alias"))
                        SubtleButton("Cerrar", { editing = null })
                    }
                }
            }
        }
        if (list.isNotEmpty()) {
            val subnet = if (current != null) lastSubnet else inventory?.subnet.orEmpty()
            val findings = lastFindings.ifEmpty { listOf(Finding("${list.size} aparatos en el último inventario", "", Severity.INFO, true)) } +
                list.map { Finding("Aparato: ${it.reportName}", listOfNotNull(it.services.joinToString(", ").ifBlank { null }, it.vendor.ifBlank { null }).joinToString(" · "), Severity.INFO, true) }
            CtSaveShare(store, "Inventario de mi Wi-Fi", "Red ${NetPolicy.mask(subnet.substringBefore('/'))}", findings,
                listOf("Wi-Fi propia confirmada por el usuario. Bonjour y toque suave (ping y TCP 80/443/62078). iOS no deja leer la MAC de otros equipos.", "El informe no lleva las IP completas."), "inventario", onMsg)
            val stale = if (current == null && inventory != null) LanInventory.stale(inventory) else emptyList()
            if (store != null && job == null && stale.isNotEmpty())
                SubtleButton("Quitar ${stale.size} aparatos no vistos en más de ${LanInventory.STALE_DAYS} días", { confirmStale = true }, Modifier.testTag("quitar-no-vistos"), icon = AllThisIcons.Delete)
            if (store != null && job == null) SubtleButton("Borrar inventario", { confirmClear = true }, Modifier.testTag("borrar-inventario"), color = AllThisColors.Danger, icon = AllThisIcons.Delete)
        }
        // Otras Wi-Fi analizadas: se conservan con sus alias y vuelven a usarse al analizar esa red.
        val others = data?.cyberOtherInventories.orEmpty()
        if (others.isNotEmpty()) {
            CtNote("Otras redes guardadas (sus aparatos y los nombres que les diste se conservan y se vuelven a usar al analizar esa red; las redes se distinguen por su subred):", "inventario-otras")
            others.forEach { o ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${o.subnet} · ${o.devices.size} aparatos · ${formatMillis(o.at)}", color = AllThisColors.Ink, style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f).testTag("otra-red"))
                    if (store != null && job == null) SubtleButton("Borrar", { confirmForget = o.subnet }, Modifier.testTag("borrar-otra-red"), color = AllThisColors.Danger)
                }
            }
        }
    }
    if (confirmClear && store != null) ConfirmDelete("¿Borrar el inventario de esta red (${inventory?.subnet.orEmpty()}) y los nombres que diste a sus aparatos? Las otras redes guardadas no se tocan. No se puede deshacer.", {
        store.update { it.copy(cyberInventory = com.allthis.ios.data.CyberInventory()) }
        current = null; lastDiff = null; lastFindings = emptyList(); confirmClear = false
    }, { confirmClear = false })
    confirmForget?.let { net ->
        if (store != null) ConfirmDelete("¿Borrar el inventario guardado de la red $net y los nombres que diste a sus aparatos? No se puede deshacer.", {
            LanInventory.forgetOther(store, net); confirmForget = null
        }, { confirmForget = null })
    }
    if (confirmStale && store != null) ConfirmDelete("¿Quitar de la lista los aparatos que no se ven desde hace más de ${LanInventory.STALE_DAYS} días (y sus nombres)? Si vuelven a aparecer, saldrán como nuevos. No se puede deshacer.", {
        onMsg("Quitados ${LanInventory.removeStale(store)} aparatos.")
        confirmStale = false
    }, { confirmStale = false })
}

// ════════════════════════════════════ Consultas ════════════════════════════════════

/** [scope]: son preguntas sueltas; acaban aunque la app se bloquee o se mire otra pestaña, pero no después de salir de CyberLab. */
@Composable
fun CyberLookupPanel(store: Store?, scope: CoroutineScope, onMsg: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // ── DNS completo ──
        var dnsName by rememberPlain()
        var provider by rememberField(Doh.Provider.CLOUDFLARE)
        var dnsType by rememberField("Todos")
        val records by rememberField(remember { mutableStateListOf<Pair<String, DnsRecord>>() })
        val dnsLines by rememberField(remember { mutableStateListOf<String>() })
        var dnsMsg by rememberField<String?>(null)
        var dnsBusy by rememberField(false)
        // Lo que se enseña es de lo que se preguntó, no de lo que se esté escribiendo ahora.
        var dnsOf by rememberField<String?>(null)
        // De qué dominio y por qué servicio se miró: el informe es de ese aunque se esté escribiendo otro.
        var mail by rememberField<Triple<String, String, List<Finding>>?>(null)
        AllThisCard(Modifier.fillMaxWidth().testTag("tarjeta-dns-completo")) {
            CtTitle("DNS completo")
            CtNote("Mira los registros de un dominio: direcciones (A, AAAA), correo (MX), textos (TXT, con SPF), servidores (NS), alias (CNAME), autoridad (SOA) y quién puede emitir certificados (CAA). Se pregunta por DNS cifrado (DNS-over-HTTPS) a ${provider.host}: solo se envían el nombre y el tipo, sin cuenta ni clave.")
            AllThisTextField(dnsName, { dnsName = it; dnsMsg = null }, "Dominio (p. ej. ejemplo.com)", Modifier.fillMaxWidth().testTag("doh-nombre"))
            ChoiceChips(Doh.Provider.entries.toList(), provider, { it.label }, { provider = it }, Modifier.testTag("doh-proveedor"))
            ChoiceChips(listOf("Todos") + Doh.types, dnsType, { it }, { dnsType = it }, Modifier.testTag("doh-tipo"))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SubtleButton(if (dnsBusy) "Consultando…" else "Consultar", {
                    if (dnsBusy) return@SubtleButton
                    val name = DnsName.normalize(dnsName) ?: run { dnsMsg = "Escribe un dominio válido (p. ej. ejemplo.com)."; return@SubtleButton }
                    records.clear(); dnsLines.clear(); mail = null; dnsMsg = null; dnsBusy = true; dnsOf = name; val via = provider
                    scope.launch {
                        try {
                            val types = if (dnsType == "Todos") Doh.types else listOf(dnsType)
                            var validated = true
                            for (t in types) {
                                val (a, err) = Doh.query(via, name, t)
                                if (a == null) { dnsMsg = err; break }
                                validated = validated && a.validated
                                if (a.status != 0) { dnsMsg = "$t: ${a.statusText}."; if (a.status == 3) break; continue }
                                a.records.filter { it.type == t || types.size == 1 }.forEach { records += t to it }
                                if (a.records.none { it.type == t }) dnsLines += "$t: sin registros."
                            }
                            if (dnsMsg == null) dnsMsg = "${records.size} registros." + if (validated && records.isNotEmpty()) " Respuesta validada con DNSSEC." else ""
                        } finally { dnsBusy = false }
                    }
                }, Modifier.testTag("doh-consultar"), icon = AllThisIcons.Search)
                SubtleButton("Revisar el correo (SPF y DMARC)", {
                    if (dnsBusy) return@SubtleButton
                    val name = DnsName.normalize(dnsName) ?: run { dnsMsg = "Escribe un dominio válido (p. ej. ejemplo.com)."; return@SubtleButton }
                    val via = provider
                    if (dnsOf != name) { records.clear(); dnsLines.clear() }
                    mail = null; dnsMsg = null; dnsBusy = true; dnsOf = name
                    scope.launch {
                        try {
                            val (a, e1) = Doh.query(via, name, "TXT")
                            val (b, e2) = Doh.query(via, "_dmarc.$name", "TXT")
                            if (a == null || b == null) dnsMsg = e1 ?: e2
                            else mail = Triple(name, via.host, MailAuth.assess(name, a.records.filter { it.type == "TXT" }.map { Doh.unquote(it.data) }, b.records.filter { it.type == "TXT" }.map { Doh.unquote(it.data) }))
                        } finally { dnsBusy = false }
                    }
                }, Modifier.testTag("doh-correo"), icon = AllThisIcons.Lock)
            }
            dnsOf?.let { CtNote("Consultado: $it", "doh-de") }
            records.forEach { (t, r) -> CtLine("$t · ${Doh.pretty(r)}  (TTL ${r.ttl} s)", "doh-registro", mono = true) }
            dnsLines.forEach { CtNote(it) }
            dnsMsg?.let { CtLine(it, "doh-estado") }
            mail?.let { (domain, via, f) ->
                CtNote("Correo de $domain", "correo-dominio")
                f.forEach { CtFinding(it, "correo-aviso") }
                CtSaveShare(store, "Correo del dominio (SPF y DMARC)", domain, f, listOf("Consultado por DNS-over-HTTPS a $via."), "correo", onMsg)
            }
        }

        // ── RDAP ──
        var rdapQ by rememberPlain()
        var rdap by rememberField<RdapInfo?>(null)
        var rdapMsg by rememberField<String?>(null)
        var rdapBusy by rememberField(false)
        var rdapOf by rememberField<String?>(null)
        AllThisCard(Modifier.fillMaxWidth().testTag("tarjeta-rdap")) {
            CtTitle("¿De quién es? (WHOIS / RDAP)")
            CtNote("Registrador, fechas de alta y caducidad, estado y servidores de un dominio; o a quién pertenece una IP pública o un AS. Se pregunta a rdap.org (servicio gratuito que reenvía al registro oficial): se envía solo lo que escribes.")
            AllThisTextField(rdapQ, { rdapQ = it; rdapMsg = null }, "Dominio, IP pública o AS (p. ej. ejemplo.com, 8.8.8.8, AS15169)", Modifier.fillMaxWidth().testTag("rdap-consulta"))
            SubtleButton(if (rdapBusy) "Consultando…" else "Consultar", {
                if (rdapBusy) return@SubtleButton
                when (val q = Rdap.query(rdapQ)) {
                    is Rdap.Query.Rejected -> rdapMsg = q.reason
                    is Rdap.Query.Ok -> {
                        rdap = null; rdapMsg = null; rdapBusy = true; rdapOf = q.label
                        scope.launch {
                            try {
                                val r = com.allthis.ios.data.httpAwait("GET", q.url, mapOf("User-Agent" to "AllThis-iOS", "accept" to "application/rdap+json"))
                                val info = if (r.status == 200) Rdap.parse(r.body) else null
                                rdap = info
                                rdapMsg = if (info == null) (if (r.status == 200) "Respuesta RDAP no válida." else Rdap.failure(r.status)) else null
                            } finally { rdapBusy = false }
                        }
                    }
                }
            }, Modifier.testTag("rdap-consultar"), icon = AllThisIcons.Search)
            rdapOf?.let { CtNote("Consultado: $it", "rdap-de") }
            rdap?.let { r ->
                CtLine("${r.kind}: ${r.name}", "rdap-nombre")
                r.registrar?.let { CtLine("Registrador: $it", "rdap-registrador") }
                r.holder?.let { CtLine("Titular: $it", "rdap-titular") }
                r.range?.let { CtLine("Rango: $it") }
                r.country?.let { CtLine("País: $it") }
                isoDay(r.created)?.let { CtLine("Alta: $it") }
                isoDay(r.expires)?.let { CtLine("Caduca: $it", "rdap-caduca") }
                isoDay(r.updated)?.let { CtLine("Último cambio: $it") }
                if (r.nameservers.isNotEmpty()) CtLine("Servidores DNS: ${r.nameservers.joinToString(", ")}")
                if (r.status.isNotEmpty()) CtNote("Estado: ${r.status.joinToString(", ")}")
                val f = Rdap.findings(r, Time.local(Store.now()).date.toString())
                f.forEach { CtFinding(it, "rdap-aviso") }
                CtSaveShare(store, "RDAP", r.name, f, listOf("Datos de rdap.org (registro oficial)."), "rdap", onMsg)
            }
            rdapMsg?.let { CtNote(it, "rdap-mensaje") }
        }

        // ── Cabeceras de seguridad ──
        var hUrl by rememberPlain()
        var hRep by rememberField<HeaderReport?>(null)
        var hMsg by rememberField<String?>(null)
        var hBusy by rememberField(false)
        var hOf by rememberField<String?>(null)
        AllThisCard(Modifier.fillMaxWidth().testTag("tarjeta-cabeceras")) {
            CtTitle("Cabeceras de seguridad de una web")
            CtNote("Para tu web o la de tu trabajo: comprueba HSTS, CSP, protección contra marcos (clickjacking), nosniff, Referrer-Policy y Permissions-Policy, y si delata su software. Se hace una petición normal a esa web (como al abrirla), sin enviar nada tuyo.")
            AllThisTextField(hUrl, { hUrl = it; hMsg = null }, "Web (p. ej. ejemplo.com o https://ejemplo.com/)", Modifier.fillMaxWidth().testTag("cabeceras-url"))
            SubtleButton(if (hBusy) "Comprobando…" else "Comprobar", {
                if (hBusy) return@SubtleButton
                val url = SecHeaders.target(hUrl) ?: run { hMsg = "Escribe una web con https (las http no tienen estas protecciones)."; return@SubtleButton }
                hRep = null; hMsg = null; hBusy = true; hOf = url.substringBefore('?')
                scope.launch {
                    // Lo que va tras «?» puede ser una clave: no se guarda ni se enseña.
                    try { val (r, e) = SecHeaders.check(url); hRep = r?.copy(url = url.substringBefore('?')); hMsg = e } finally { hBusy = false }
                }
            }, Modifier.testTag("cabeceras-comprobar"), icon = AllThisIcons.Lock)
            hOf?.let { CtNote("Consultado: $it", "cabeceras-de") }
            hRep?.let { r ->
                Text("Nota ${r.grade} · ${r.score} de 100 (código ${r.status})", style = MaterialTheme.typography.titleMedium,
                    color = if (r.score >= 75) AllThisColors.SageDark else if (r.score >= 40) warningTextColor() else AllThisColors.Danger, modifier = Modifier.testTag("cabeceras-nota"))
                r.checks.forEachIndexed { i, c ->
                    Column(Modifier.testTag("cabecera-$i")) {
                        Text("${c.state.label} · ${c.name}", fontWeight = FontWeight.SemiBold, color = when (c.state) {
                            HeaderState.OK -> AllThisColors.SageDark; HeaderState.WEAK, HeaderState.INFO -> warningTextColor(); HeaderState.MISSING -> AllThisColors.Danger
                        })
                        CtNote(c.detail)
                        c.value?.let { CtLine(it.take(200), mono = true) }
                    }
                }
                CtNote("Si la web redirige, iOS sigue la redirección y se analizan las cabeceras de la página final.")
                CtSaveShare(store, "Cabeceras de seguridad", r.url, SecHeaders.findings(r), listOf("Nota ${r.grade} (${r.score}/100)."), "cabeceras", onMsg)
            }
            hMsg?.let { CtNote(it, "cabeceras-mensaje") }
        }

        // ── CVE ──
        var product by rememberField("")
        var version by rememberField("")
        var cves by rememberField<List<CveItem>?>(null)
        var cveHead by rememberField("")
        var cveMsg by rememberField<String?>(null)
        var cveBusy by rememberField(false)
        var cveOf by rememberField<String?>(null)
        AllThisCard(Modifier.fillMaxWidth().testTag("tarjeta-cve")) {
            CtTitle("Fallos conocidos (CVE) de un producto")
            CtNote("¿Tu router, NAS o programa tiene fallos de seguridad publicados? Busca en la base oficial NVD (NIST, gratuita y sin clave). Se envían solo las palabras que escribes. Si hay muchos resultados se piden los más recientes y los que se están explotando: cada búsqueda gasta hasta 3 de las 5 consultas que el NVD deja cada 30 s. Es una búsqueda por palabras: comprueba que cada CVE es de tu modelo y versión.")
            AllThisTextField(product, { product = it; cveMsg = null }, "Producto (p. ej. openssh, synology dsm)", Modifier.fillMaxWidth().testTag("cve-producto"))
            AllThisTextField(version, { version = it; cveMsg = null }, "Versión (opcional, p. ej. 9.6)", Modifier.fillMaxWidth().testTag("cve-version"))
            SubtleButton(if (cveBusy) "Buscando…" else "Buscar", {
                if (cveBusy) return@SubtleButton
                val k = NvdCve.keywords(product, version) ?: run { cveMsg = "Escribe el producto (letras, números, puntos y guiones; hasta 80)."; return@SubtleButton }
                cves = null; cveMsg = null; cveBusy = true; cveOf = k
                scope.launch {
                    try {
                        when (val o = NvdCve.search(k)) {
                            is NvdCve.Outcome.Ok -> { cves = o.items; cveHead = NvdCve.headline(o); if (o.total == 0) cveMsg = "Sin CVE para «$k»." }
                            is NvdCve.Outcome.Wait -> cveMsg = "Límite del NVD sin clave: espera ${(o.ms + 999) / 1000} s y vuelve a buscar."
                            is NvdCve.Outcome.Failed -> cveMsg = o.message
                        }
                    } finally { cveBusy = false }
                }
            }, Modifier.testTag("cve-buscar"), icon = AllThisIcons.Search)
            cveOf?.let { CtNote("Consultado: $it", "cve-de") }
            cves?.let { l ->
                if (l.isNotEmpty()) CtLine(cveHead, "cve-total")
                l.forEach { c ->
                    Column(Modifier.testTag("cve-item")) {
                        Text("${c.id} · ${c.severity ?: "sin puntuar"}${c.score?.let { " ($it)" } ?: ""}${if (c.kev) " · SE ESTÁ EXPLOTANDO" else ""}", fontWeight = FontWeight.SemiBold,
                            color = when { c.kev || (c.score ?: 0.0) >= 9.0 -> AllThisColors.Danger; (c.score ?: 0.0) >= 7.0 -> warningTextColor(); else -> AllThisColors.Ink })
                        CtNote((isoDay(c.published)?.let { "Publicado el $it. " } ?: "") + c.summary.take(300) + if (c.summary.length > 300) "…" else "")
                    }
                }
                if (l.isNotEmpty()) CtNote("Los textos vienen del NVD (en inglés si no hay traducción). «Se está explotando» = está en la lista KEV de CISA: actualiza cuanto antes.")
            }
            cveMsg?.let { CtNote(it, "cve-mensaje") }
        }

        // ── IP pública e IPv6 ──
        var ipv by rememberField<IpVersionsReport?>(null)
        var ipvBusy by rememberField(false)
        AllThisCard(Modifier.fillMaxWidth().testTag("tarjeta-ipv6")) {
            CtTitle("Mi IP pública y si tengo IPv6")
            CtNote("Pregunta tu IP pública por IPv4 (api.ipify.org) y por IPv6 (api6.ipify.org), servicios gratuitos sin cuenta. Esas webs ven tu IP, como cualquier página que visitas.")
            SubtleButton(if (ipvBusy) "Comprobando…" else "Comprobar", {
                if (ipvBusy) return@SubtleButton
                ipvBusy = true
                scope.launch { try { ipv = IpVersions.check(NetProbe.interfaces()) } finally { ipvBusy = false } }
            }, Modifier.testTag("ipv6-comprobar"), icon = AllThisIcons.Cloud)
            ipv?.let { r ->
                CtLine("IPv4 pública: ${r.v4 ?: "—"}", "ipv4-publica")
                CtLine("IPv6 pública: ${r.v6 ?: "—"}", "ipv6-publica")
                CtLine(r.summary, "ipv6-resumen")
            }
        }

        // ── Lo que iOS no deja ──
        AllThisCard(Modifier.fillMaxWidth().testTag("tarjeta-no-posible")) {
            CtTitle("Lo que no se puede en el iPhone")
            CtNote("• Prueba de velocidad: no hay un servicio gratuito, sin clave y documentado para apps (el de Cloudflare pide un token). Para medir, usa la web speed.cloudflare.com en Safari.\n" +
                "• Nombre y señal de la Wi-Fi (SSID, BSSID): iOS exige el permiso «Access Wi-Fi Information», que AllThis no tiene. La IP del router sí sale, en «Mi Wi-Fi ahora».\n" +
                "• MAC y fabricante de los aparatos de la red, tabla ARP, captura de tráfico, modo monitor y barridos SYN: iOS no lo permite a ninguna app.\n" +
                "• Difusión UDP (descubrir por SSDP/UPnP, Wake-on-LAN a toda la red): necesita el permiso de multidifusión de Apple.", "nota-no-posible")
        }
    }
}

// ════════════════════════════════════ Utilidades ════════════════════════════════════

@Composable
fun CyberUtilPanel(onMsg: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // ── Subredes ──
        var sub by rememberField("")
        var subRes by rememberField<SubnetResult?>(null)
        AllThisCard(Modifier.fillMaxWidth().testTag("tarjeta-subredes")) {
            CtTitle("Calculadora de subredes")
            CtNote("Red, máscara, difusión y rango de equipos de una IP con su prefijo (IPv4 o IPv6). Útil para configurar el router o una IP fija. Se calcula en el iPhone.")
            AllThisTextField(sub, { sub = it; subRes = null }, "IP/prefijo (p. ej. 192.168.1.10/24 o 2001:db8::1/64)", Modifier.fillMaxWidth().testTag("subred-entrada"))
            SubtleButton("Calcular", { subRes = SubnetCalc.calc(sub) }, Modifier.testTag("subred-calcular"))
            when (val r = subRes) {
                is SubnetResult.V4 -> {
                    CtLine("Red: ${r.network}/${r.prefix}", "subred-red", mono = true)
                    CtLine("Máscara: ${r.mask} · comodín ${r.wildcard}", mono = true)
                    CtLine("Difusión: ${r.broadcast ?: "no tiene (/${r.prefix})"}", "subred-difusion", mono = true)
                    CtLine("Equipos: ${r.firstHost} – ${r.lastHost} (${r.hosts})", "subred-equipos", mono = true)
                    CtNote("Tipo: ${r.cls.label}")
                }
                is SubnetResult.V6 -> {
                    CtLine("Red: ${r.network}", "subred-red", mono = true)
                    CtLine("Desde ${r.first}", mono = true)
                    CtLine("Hasta ${r.last}", "subred-hasta", mono = true)
                    CtLine("Tamaño: ${r.size}", "subred-equipos", mono = true)
                    CtNote("Tipo: ${r.cls.label}")
                }
                is SubnetResult.Invalid -> CtNote(r.reason, "subred-error")
                null -> Unit
            }
        }

        // ── Decodificadores ──
        var kind by rememberField(Decoders.Kind.BASE64)
        // Puede llevar un token o una contraseña: no se recuerda tras un bloqueo. Igual que la huella de abajo.
        var input by remember { mutableStateOf("") }
        var output by remember { mutableStateOf<com.allthis.ios.data.Decoded?>(null) }
        AllThisCard(Modifier.fillMaxWidth().testTag("tarjeta-decodificar")) {
            CtTitle("Codificar y decodificar")
            CtNote("Base64, hexadecimal, URL (%) y JWT. Sirve para leer qué lleva un enlace raro, un token de sesión o un dato de configuración. El JWT se lee sin comprobar su firma. Todo en el iPhone.")
            ChoiceChips(Decoders.Kind.entries.toList(), kind, { it.label }, { kind = it; output = null }, Modifier.testTag("decod-tipo"))
            AllThisTextField(input, { input = it; output = null }, "Texto", Modifier.fillMaxWidth().testTag("decod-entrada"), singleLine = false, minLines = 2)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SubtleButton("Decodificar", { output = Decoders.decode(kind, input) }, Modifier.testTag("decod-decodificar"))
                if (kind != Decoders.Kind.JWT) SubtleButton("Codificar", { output = Decoders.encode(kind, input) }, Modifier.testTag("decod-codificar"))
            }
            output?.let { o ->
                if (o.text != null) {
                    if (o.binary) CtNote("No es texto: se muestra en hexadecimal.")
                    CtLine(o.text, "decod-salida", mono = true)
                    SubtleButton("Copiar", { Clipboard.copy(o.text); onMsg("Copiado.") }, Modifier.testTag("decod-copiar"), icon = AllThisIcons.Copy)
                } else CtNote(o.error ?: "No se pudo.", "decod-error")
            }
        }

        // ── Identificar una huella ──
        var hash by remember { mutableStateOf("") }
        AllThisCard(Modifier.fillMaxWidth().testTag("tarjeta-hashid")) {
            CtTitle("¿Qué huella es esta?")
            CtNote("Dice qué algoritmo puede ser una huella o un hash de contraseña por su forma (MD5, SHA-256, bcrypt…). No intenta romperla.")
            AllThisTextField(hash, { hash = it }, "Huella o hash", Modifier.fillMaxWidth().testTag("hashid-entrada"))
            if (hash.isNotBlank()) {
                val c = HashId.identify(hash)
                CtLine(if (c.isEmpty()) "No se reconoce el formato." else "Puede ser: " + c.joinToString("; "), "hashid-resultado")
            }
        }
    }
}
