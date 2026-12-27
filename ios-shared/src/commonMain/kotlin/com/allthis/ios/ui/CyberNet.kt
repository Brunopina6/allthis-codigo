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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.ThemeState
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.Bonjour
import com.allthis.ios.data.BonjourService
import com.allthis.ios.data.CyberHistory
import com.allthis.ios.data.CyberReport
import com.allthis.ios.data.CyberSaved
import com.allthis.ios.data.Finding
import com.allthis.ios.data.HostInput
import com.allthis.ios.data.Latency
import com.allthis.ios.data.ConnectionDiagnosis
import com.allthis.ios.data.DiagStep
import com.allthis.ios.data.LatencyStats
import com.allthis.ios.data.PhoneDiagChecks
import com.allthis.ios.data.StepState
import com.allthis.ios.data.Net
import com.allthis.ios.data.NetInterface
import com.allthis.ios.data.NetPolicy
import com.allthis.ios.data.NetProbe
import com.allthis.ios.data.PortAdvice
import com.allthis.ios.data.PortCheck
import com.allthis.ios.data.PortState
import com.allthis.ios.data.Subnet
import com.allthis.ios.data.PublicIp
import com.allthis.ios.data.Severity
import com.allthis.ios.data.Store
import com.allthis.ios.data.TlsReport
import com.allthis.ios.data.formatMillis
import com.allthis.ios.data.headAwait
import com.allthis.ios.data.tcpAwait
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
private fun Title(text: String) = Text(text, style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, fontWeight = FontWeight.SemiBold)

@Composable
private fun Note(text: String, tag: String? = null) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = if (tag != null) Modifier.testTag(tag) else Modifier)

@Composable
private fun Line(text: String, tag: String? = null, color: androidx.compose.ui.graphics.Color = AllThisColors.Ink) =
    SelectionContainer { Text(text, color = color, modifier = if (tag != null) Modifier.testTag(tag) else Modifier) }

private fun ifaceLabel(n: String) = when {
    n.startsWith("en0") -> "Wi-Fi"
    n.startsWith("pdp_ip") -> "Datos móviles"
    n.startsWith("utun") || n.startsWith("ipsec") -> "VPN"
    n.startsWith("bridge") || n.startsWith("ap") -> "Compartir Internet"
    else -> n
}

/** Legible en los siete temas (9-dic). */
private fun sevColor(s: Severity) = severityTextColor(s)

@Composable
private fun FindingCard(f: Finding) {
    Column(Modifier.fillMaxWidth()) {
        Text("${f.severity.label} · ${f.title}", fontWeight = FontWeight.SemiBold, color = sevColor(f.severity))
        if (f.detail.isNotBlank()) Text(f.detail, color = AllThisColors.Ink, style = MaterialTheme.typography.bodyMedium)
        if (f.recommendation.isNotBlank()) Text(f.recommendation, color = AllThisColors.InkSoft, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun SaveShare(store: Store?, kind: String, target: String, findings: List<Finding>, notes: List<String>, tag: String, onMsg: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (store != null) SubtleButton("Guardar informe", { onMsg(CyberHistory.savedMessage(CyberHistory.add(store, kind, target, findings, notes))) }, Modifier.testTag("guardar-$tag"), icon = AllThisIcons.History)
        SubtleButton("Compartir", { BackupFiles.shareText(CyberReport.plain(kind, target, findings, notes)) }, Modifier.testTag("compartir-$tag"), icon = AllThisIcons.Share)
    }
}

/**
 * Red y conexión: solo la red y los equipos propios (uso defensivo). IP local y pública, DNS, latencia, certificado TLS,
 * Bonjour y puertos de UN equipo de la red local que la persona declara suyo.
 */
@Composable
fun CyberNetPanel(store: Store?, onMsg: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // ── Diagnóstico de conexión ──
        var diagHost by rememberPlain()
        var diag by rememberField<List<DiagStep>?>(null)
        var diagDone by rememberField<String?>(null)
        var diagJob by remember { mutableStateOf<Job?>(null) }
        var diagMsg by rememberField<String?>(null)
        StoppedByLock({ diagJob != null }, { diagJob?.cancel(); diagJob = null }) { diagMsg = STOPPED_BY_LOCK }
        AllThisCard(Modifier.fillMaxWidth().testTag("tarjeta-diagnostico")) {
            Title("Diagnóstico de conexión")
            Note("Comprueba por pasos si hay red, si el DNS resuelve y si un dominio conocido responde por HTTPS, con el tiempo de cada paso. Solo hace una consulta DNS y una petición normal: no escanea nada.")
            AllThisTextField(diagHost, { diagHost = it; diagMsg = null }, "Dominio (vacío = ${ConnectionDiagnosis.defaultHost})", Modifier.fillMaxWidth().testTag("diagnostico-host"))
            if (diagJob == null) SubtleButton("Diagnosticar", {
                val host = ConnectionDiagnosis.host(diagHost)
                if (host == null) { diagMsg = "Escribe un nombre de dominio (p. ej. www.wikipedia.org), sin IP ni puerto."; return@SubtleButton }
                diag = null; diagMsg = null
                diagJob = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
                    try {
                        val steps = ConnectionDiagnosis.run(PhoneDiagChecks, host)
                        diag = steps; diagDone = host
                    } finally { diagJob = null }
                }
                diagJob?.start()
            }, Modifier.testTag("diagnosticar"), icon = AllThisIcons.Wifi)
            else SubtleButton("Cancelar", { diagJob?.cancel(); diagJob = null; diagMsg = "Cancelado." }, Modifier.testTag("cancelar-diagnostico"), color = AllThisColors.Danger)
            diag?.forEachIndexed { i, st ->
                val color = when (st.state) { StepState.OK -> AllThisColors.SageDark; StepState.FAIL -> AllThisColors.Danger; StepState.SKIPPED -> AllThisColors.InkMuted }
                Column(Modifier.testTag("paso-$i")) {
                    Text("${st.state.label} · ${st.name}", color = color, fontWeight = FontWeight.SemiBold, modifier = Modifier.testTag("paso-$i-estado"))
                    Note(st.detail + (st.ms?.let { " · $it ms" } ?: ""))
                    if (st.advice.isNotBlank()) Note(st.advice)
                }
            }
            val steps = diag
            val host = diagDone
            if (steps != null && host != null) {
                Line(if (steps.all { it.state == StepState.OK }) "Todo correcto en ${ConnectionDiagnosis.totalMs(steps)} ms." else "Hay un problema: mira el primer paso que falla.", "diagnostico-resumen")
                SaveShare(store, "Diagnóstico de conexión", "Este iPhone → $host", ConnectionDiagnosis.findings(steps), emptyList(), "diagnostico", onMsg)
            }
            diagMsg?.let { Note(it, "diagnostico-mensaje") }
        }

        // ── Mi conexión ──
        var ifaces by remember { mutableStateOf<List<NetInterface>?>(null) }
        var publicIp by remember { mutableStateOf<String?>(null) }
        var askingIp by remember { mutableStateOf(false) }
        AllThisCard(Modifier.fillMaxWidth().testTag("tarjeta-ip")) {
            Title("Mi conexión")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SubtleButton("IP local", { ifaces = NetProbe.interfaces() }, Modifier.testTag("ip-local"), icon = AllThisIcons.Wifi)
                SubtleButton(if (askingIp) "Preguntando…" else "IP pública", {
                    if (!askingIp) { askingIp = true; Net.get(PublicIp.SERVICE) { t -> askingIp = false; publicIp = PublicIp.parse(t) ?: "No se pudo saber (sin conexión)." } }
                }, Modifier.testTag("ip-publica"), icon = AllThisIcons.Cloud)
            }
            ifaces?.let { l ->
                if (l.isEmpty()) Line("Sin conexión de red.", "interfaces")
                else l.sortedBy { it.v6 }.forEach { i -> Line("${ifaceLabel(i.name)} (${i.name}): ${i.address}${i.prefix?.let { "/$it" } ?: ""} · ${NetPolicy.classify(i.address).label}", "interfaz") }
            }
            publicIp?.let { Line("IP pública: $it", "resultado-ip-publica") }
            Note("La IP pública se pregunta a ${PublicIp.SERVICE.removePrefix("https://")} (servicio público, sin cuenta ni clave): esa web ve tu IP, como cualquier página que visitas. Solo se consulta al pulsar.")
        }

        // ── DNS ──
        var dnsHost by rememberPlain()
        var dns by rememberField<String?>(null)
        // Cada cambio o pregunta lleva su número: lo que contesta tarde a otra no se enseña.
        var dnsAsk by rememberField(0)
        var dnsOf by rememberField<String?>(null)
        AllThisCard(Modifier.fillMaxWidth()) {
            Title("Resolver un nombre (DNS)")
            AllThisTextField(dnsHost, { dnsHost = it; dns = null; dnsAsk++ }, "Nombre (p. ej. ejemplo.com)", Modifier.fillMaxWidth().testTag("dns-nombre"))
            SubtleButton("Resolver", {
                val hp = HostInput.parse(dnsHost)
                dnsOf = hp?.host
                if (hp == null) dns = "Nombre no válido." else { val mine = ++dnsAsk; dns = "Resolviendo…"; NetProbe.resolve(hp.host) { ips, err -> if (dnsAsk == mine) dns = ips?.joinToString("\n") ?: err } }
            }, Modifier.testTag("resolver"), icon = AllThisIcons.Search)
            if (dns != null) dnsOf?.let { Note("Consultado: $it", "dns-de") }
            dns?.let { Line(it, "dns-resultado") }
        }

        // ── Latencia ──
        var latHost by rememberPlain()
        var latMode by rememberField("TCP")
        val samples by rememberField(remember { mutableStateListOf<Long?>() })
        var latStats by rememberField<LatencyStats?>(null)
        var latMsg by rememberField<String?>(null)
        var latJob by remember { mutableStateOf<Job?>(null) }
        var latOf by rememberField<String?>(null)
        StoppedByLock({ latJob != null }, { latJob?.cancel(); latJob = null }) { latMsg = STOPPED_BY_LOCK }
        AllThisCard(Modifier.fillMaxWidth()) {
            Title("Latencia")
            AllThisTextField(latHost, { latHost = it }, "Servidor (p. ej. ejemplo.com o 192.168.1.1:80)", Modifier.fillMaxWidth().testTag("latencia-host"))
            ChoiceChips(listOf("TCP", "HTTP"), latMode, { it }, { latMode = it })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (latJob == null) SubtleButton("Medir (${Latency.SAMPLES} muestras)", {
                    val hp = HostInput.parse(latHost)
                    if (hp == null) { latMsg = "Escribe un nombre o una IP válidos."; return@SubtleButton }
                    samples.clear(); latStats = null; latMsg = null; val mode = latMode; latOf = hp.host + (hp.port?.let { ":$it" } ?: "") + " ($mode)"
                    latJob = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
                        try {
                            repeat(Latency.SAMPLES) { i ->
                                if (i > 0) delay(300)
                                val s = if (mode == "TCP") NetProbe.tcpAwait(hp.host, hp.port ?: 443, 3000).let { if (it.ok) it.ms else null }
                                else {
                                    val t0 = Store.now()
                                    val h = if (':' in hp.host) "[${hp.host}]" else hp.host
                                    val (code, _) = NetProbe.headAwait("https://$h${hp.port?.let { ":$it" } ?: ""}/", 5000)
                                    if (code != null) Store.now() - t0 else null
                                }
                                samples += s
                            }
                            latStats = Latency.stats(samples.toList())
                            if (latStats == null) latMsg = "No respondió ninguna vez."
                        } finally { latJob = null }
                    }
                    latJob?.start()
                }, Modifier.testTag("medir"), icon = AllThisIcons.Timer)
                else SubtleButton("Cancelar", { latJob?.cancel(); latJob = null; latMsg = "Cancelado." }, Modifier.testTag("cancelar-latencia"), color = AllThisColors.Danger)
            }
            if (samples.isNotEmpty()) latOf?.let { Note("Medido: $it", "latencia-de") }
            if (samples.isNotEmpty()) Line(samples.joinToString("  ") { it?.let { ms -> "$ms ms" } ?: "—" }, "muestras")
            latStats?.let { s -> Line("Mín. ${s.min} ms · media ${s.avg} ms · máx. ${s.max} ms" + if (s.lost > 0) " · sin respuesta: ${s.lost}" else "", "latencia-resumen") }
            latMsg?.let { Note(it, "latencia-mensaje") }
        }

        // ── Certificado TLS ──
        var tlsHost by rememberPlain()
        var tls by rememberField<TlsReport?>(null)
        var tlsMsg by rememberField<String?>(null)
        var tlsAsk by rememberField(0)
        var tlsOf by rememberField<String?>(null)
        AllThisCard(Modifier.fillMaxWidth().testTag("tarjeta-tls")) {
            Title("Certificado TLS de un dominio")
            AllThisTextField(tlsHost, { tlsHost = it; tls = null; tlsMsg = null; tlsAsk++ }, "Dominio (p. ej. ejemplo.com)", Modifier.fillMaxWidth().testTag("tls-host"))
            SubtleButton("Comprobar certificado", {
                val hp = HostInput.parse(tlsHost)
                tlsOf = hp?.host
                if (hp == null) { tlsMsg = "Dominio no válido."; return@SubtleButton }
                val mine = ++tlsAsk; tlsMsg = "Conectando…"; tls = null
                NetProbe.tls(hp.host, hp.port ?: 443) { raw, err ->
                    if (tlsAsk != mine) return@tls
                    val r = raw?.let { TlsReport.of(hp.host, it, Store.now()) }
                    tls = r
                    tlsMsg = if (r == null) err ?: "No se pudo leer el certificado." else null
                }
            }, Modifier.testTag("comprobar-tls"), icon = AllThisIcons.Lock)
            tls?.let { r ->
                Line("Emitido para: ${r.cert.subjectCn ?: r.cert.dnsNames.firstOrNull() ?: "—"}${r.cert.subjectOrg?.let { " ($it)" } ?: ""}", "tls-sujeto")
                Line("Emisor: ${listOfNotNull(r.cert.issuerCn, r.cert.issuerOrg).distinct().joinToString(" · ").ifBlank { "—" }}", "tls-emisor")
                Line("Válido del ${formatMillis(r.cert.notBefore)} al ${formatMillis(r.cert.notAfter)}", "tls-fechas")
                Line(if (r.expired) "Caducado hace ${-r.daysLeft} días" else "Quedan ${r.daysLeft} días", "tls-dias", if (r.daysLeft <= 14) AllThisColors.Danger else AllThisColors.Ink)
                Line(if (r.nameOk) "El nombre coincide con «${r.host}»" else "El nombre NO coincide con «${r.host}»", "tls-nombre", if (r.nameOk) AllThisColors.Ink else AllThisColors.Danger)
                Line(if (r.trusted) "De confianza para iOS" else "No es de confianza para iOS", "tls-confianza", if (r.trusted) AllThisColors.Ink else AllThisColors.Danger)
                if (r.cert.signatureAlgorithm.isNotBlank() || r.cert.publicKey.isNotBlank())
                    Line(listOfNotNull(r.cert.signatureAlgorithm.takeIf { it.isNotBlank() }?.let { "Firma: $it" }, r.cert.publicKey.takeIf { it.isNotBlank() }?.let { "Clave: $it" }).joinToString(" · "),
                        "tls-firma", if (r.cert.weakSignature || (r.cert.rsaBits ?: 4096) < 2048) AllThisColors.Danger else AllThisColors.Ink)
                if (r.cert.dnsNames.isNotEmpty()) Note("Nombres: " + r.cert.dnsNames.take(8).joinToString(", ") + if (r.cert.dnsNames.size > 8) "…" else "")
                val f = r.findings(Store.now())
                f.forEach { FindingCard(it) }
                SaveShare(store, "Certificado TLS", r.host, f, listOf("Cadena de ${r.chainSize} certificados."), "tls", onMsg)
            }
            if (tlsMsg != null) tlsOf?.let { Note("Consultado: $it", "tls-de") }
            tlsMsg?.let { Note(it, "tls-mensaje") }
        }

        // ── Bonjour ──
        val found by rememberField(remember { mutableStateListOf<BonjourService>() })
        var browsing by remember { mutableStateOf(false) }
        var stop by remember { mutableStateOf<(() -> Unit)?>(null) }
        var timer by remember { mutableStateOf<Job?>(null) }
        var bonjourMsg by rememberField<String?>(null)
        StoppedByLock({ browsing }, { timer?.cancel(); stop?.invoke(); stop = null; browsing = false }) { bonjourMsg = STOPPED_BY_LOCK }
        DisposableEffect(Unit) { onDispose { stop?.invoke() } }
        AllThisCard(Modifier.fillMaxWidth()) {
            Title("Equipos en tu red (Bonjour)")
            Note("Busca lo que anuncian los equipos de tu Wi-Fi (impresoras, televisores, altavoces, NAS…). iOS pedirá permiso de «Red local».")
            if (!browsing) SubtleButton("Buscar (15 s)", {
                found.clear(); bonjourMsg = null; browsing = true
                stop = NetProbe.browse(Bonjour.TYPES.map { it.first }, { s ->
                    val i = found.indexOfFirst { it.name == s.name && it.type == s.type }
                    if (i < 0) found += s else if (s.host != null) found[i] = s
                }, { e -> bonjourMsg = e })
                timer?.cancel(); timer = scope.launch { delay(15_000); stop?.invoke(); stop = null; browsing = false }
            }, Modifier.testTag("buscar-bonjour"), icon = AllThisIcons.Search)
            else SubtleButton("Parar", { stop?.invoke(); stop = null; browsing = false }, Modifier.testTag("parar-bonjour"), color = AllThisColors.Danger)
            found.groupBy { Bonjour.label(it.type) }.forEach { (label, l) ->
                Text(label, color = AllThisColors.InkSoft, style = MaterialTheme.typography.labelMedium)
                l.forEach { s -> Line("• ${s.name}" + (s.host?.let { h -> " — ${h.removeSuffix(".")}${s.port?.let { ":$it" } ?: ""}" } ?: ""), "bonjour") }
            }
            bonjourMsg?.let { Note(it, "bonjour-mensaje") }
        }

        // ── Puertos de un equipo propio ──
        var ip by rememberPlain()
        var mine by remember { mutableStateOf(false) }
        var portMsg by rememberField<String?>(null)
        // Solo un repaso entero se resume y se guarda: a medias parecería que no hay nada abierto.
        var portsDone by rememberField(false)
        val results by rememberField(remember { mutableStateListOf<PortCheck.Result>() })
        var portJob by remember { mutableStateOf<Job?>(null) }
        StoppedByLock({ portJob != null }, { portJob?.cancel(); portJob = null }) { portMsg = "$STOPPED_BY_LOCK Comprobados ${results.size} de ${PortAdvice.common.size}." }
        var checkedIp by rememberField<String?>(null)
        AllThisCard(Modifier.fillMaxWidth().testTag("tarjeta-puertos")) {
            Title("Puertos de un equipo tuyo")
            Text("Solo para equipos de tu red local que sean tuyos o que tengas permiso para revisar. Comprobar equipos ajenos puede ser ilegal. Nunca se comprueban equipos de Internet ni rangos de direcciones.",
                color = AllThisColors.Danger, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("aviso-puertos"))
            AllThisTextField(ip, { ip = it; portMsg = null }, "IP del equipo (p. ej. 192.168.1.20)", Modifier.fillMaxWidth().testTag("ip-equipo"))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(mine, { mine = it }, modifier = Modifier.testTag("equipo-propio"))
                Text("Es mío o tengo permiso para comprobarlo", color = AllThisColors.Ink)
            }
            if (portJob == null) PrimaryButton("Comprobar ${PortAdvice.common.size} puertos comunes", {
                if (!mine) { portMsg = "Marca primero que el equipo es tuyo o tienes permiso."; return@PrimaryButton }
                when (val t = NetPolicy.portTarget(ip)) {
                    is NetPolicy.Target.Rejected -> portMsg = t.reason
                    is NetPolicy.Target.Allowed -> {
                        results.clear(); portMsg = null; portsDone = false; checkedIp = t.ip
                        portJob = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
                            try {
                                PortCheck.run(t, onEach = { results += it })
                                portsDone = true
                                portMsg = "Terminado: ${PortCheck.summary(results)} (de ${results.size})."
                            } finally { portJob = null }
                        }
                        portJob?.start()
                    }
                }
            }, Modifier.fillMaxWidth().testTag("comprobar-puertos"), icon = AllThisIcons.Lock)
            else {
                LinearProgressIndicator(progress = { results.size / PortAdvice.common.size.toFloat() }, modifier = Modifier.fillMaxWidth(), color = ThemeState.current.accent)
                SubtleButton("Cancelar", { portJob?.cancel(); portJob = null; portMsg = "Cancelado: ${results.size} de ${PortAdvice.common.size} comprobados." }, Modifier.testTag("cancelar-puertos"), color = AllThisColors.Danger)
            }
            // Como Android: aviso si la IP no está en la subred de la Wi-Fi actual (puede ser otra red de casa, pero que sea tuya).
            val outside = remember(checkedIp) { checkedIp?.let { Subnet.outside(it, NetProbe.interfaces()) } == true }
            if (outside) Text("Esta IP no está en la subred de tu Wi-Fi actual. Asegúrate de que es un equipo tuyo (p. ej. otra red de casa).",
                color = AllThisColors.Danger, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("fuera-subred"))
            checkedIp?.let { Note("Equipo comprobado: $it", "puertos-equipo") }
            portMsg?.let { Note(it, "puertos-mensaje") }
            results.filter { it.open }.sortedBy { it.port }.forEach { r ->
                Column(Modifier.testTag("puerto-abierto")) {
                    Text("${r.port} abierto · ${r.info.service}", color = sevColor(r.info.severity), fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Default)
                    r.banner?.let { Note("Se presentó así: «$it»", "puerto-banner") }
                    Note(r.info.advice)
                }
            }
            // Cerrados (el equipo contestó que no) y sin respuesta (filtrados por un cortafuegos o el equipo no está).
            if (portJob == null) PortState.entries.filter { it != PortState.OPEN }.forEach { s ->
                val ports = results.filter { it.state == s }.map { it.port }.sorted()
                if (ports.isNotEmpty()) Note("${s.label} (${ports.size}): ${ports.joinToString(", ")}", "puertos-${s.name.lowercase()}")
            }
            if (portsDone && results.isNotEmpty() && results.none { it.state == PortState.CLOSED } && results.none { it.open })
                Note("Ningún puerto contestó: puede que el equipo esté apagado, no exista o tenga un cortafuegos que no responde.", "puertos-sin-respuesta")
            val done = checkedIp
            if (portsDone && done != null && results.isNotEmpty()) {
                SaveShare(store, "Puertos de un equipo propio", NetPolicy.mask(done), PortCheck.findings(results),
                    listOf("Comprobados ${results.size} puertos comunes con espera corta; «abierto» = acepta conexiones.", "Servicio probable, no comprobado."), "puertos", onMsg)
            }
        }
        Note("CyberLab no captura tráfico, no pone la Wi-Fi en modo monitor, no prueba contraseñas ni explota fallos: iOS no lo permite y AllThis no lo hace.")
    }
}

/** Informes guardados en el iPhone. */
@Composable
fun CyberHistoryPanel(store: Store?, reports: List<CyberSaved>) {
    var open by rememberField<String?>(null)
    var confirm by remember { mutableStateOf<CyberSaved?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (reports.isNotEmpty()) Note("${reports.size} de ${CyberHistory.MAX} informes guardados. Solo en este iPhone; «Markdown» exporta uno como archivo .md.", "informes-cuenta")
        if (store == null || reports.isEmpty()) EmptyState(AllThisIcons.History, "Sin informes", "Guarda un informe de red, de certificado o de puertos y aparecerá aquí. Solo se guarda en este iPhone.")
        reports.forEach { r ->
            AllThisCard(Modifier.fillMaxWidth().testTag("informe"), onClick = { open = if (open == r.id) null else r.id }) {
                Text("${r.kind} · ${r.target}", color = AllThisColors.Ink, fontWeight = FontWeight.SemiBold)
                Note("${formatMillis(r.at)} · Severidad máxima: ${r.severity}")
                if (open == r.id) {
                    SelectionContainer { Text(r.text, color = AllThisColors.Ink, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace) }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SubtleButton("Compartir", { BackupFiles.shareText(r.text) }, icon = AllThisIcons.Share)
                        SubtleButton("Markdown", { CyberHistory.exportMarkdown(r) }, Modifier.testTag("exportar-md"), icon = AllThisIcons.Share)
                        SubtleButton("Borrar", { confirm = r }, Modifier.testTag("borrar-informe"), color = AllThisColors.Danger, icon = AllThisIcons.Delete)
                    }
                }
            }
        }
    }
    confirm?.let { r -> ConfirmDelete("¿Borrar el informe «${r.kind}»? No se puede deshacer.", { store?.let { CyberHistory.delete(it, r.id) }; confirm = null; open = null }, { confirm = null }) }
}
