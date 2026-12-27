package com.allthis.ios.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.adb.Confirm
import com.allthis.ios.adb.DebloatClass
import com.allthis.ios.adb.DevState
import com.allthis.ios.adb.DevTab
import com.allthis.ios.adb.DeviceToolsController
import com.allthis.ios.adb.DiagCommand
import com.allthis.ios.adb.LinkState
import com.allthis.ios.adb.PairUi
import com.allthis.ios.adb.ScreenCheck
import com.allthis.ios.adb.TextInput
import com.allthis.ios.adb.TvDevice
import com.allthis.ios.adb.TvKey
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.Store
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.decodeToImageBitmap

@Composable
private fun Body(text: String, modifier: Modifier = Modifier, color: androidx.compose.ui.graphics.Color = AllThisColors.InkSoft) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = color, modifier = modifier)

@Composable
private fun Title(text: String, modifier: Modifier = Modifier) =
    Text(text, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink, modifier = modifier)

/**
 * Device Tools en el iPhone: mando, apps, captura, optimización reversible y consola de solo lectura para un TV o
 * TV Box Android propio, por ADB en la red local (depuración por red clásica o «Depuración inalámbrica» con código).
 */
@Composable
internal fun DeviceToolsScreen(store: Store, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val vm = remember { DeviceToolsController(store, scope) }
    DisposableEffect(Unit) { onDispose { vm.close() } }
    androidx.compose.runtime.LaunchedEffect(Unit) { vm.searchOnOpen() }
    val s by vm.state.collectOnUi()
    val data by store.data.collectOnUi()
    val x by vm.extras.state.collectOnUi()
    val plus by vm.plus.state.collectOnUi()
    val active = data.tvDevices.firstOrNull { it.id == s.activeId }
    val cards = androidx.compose.runtime.saveable.rememberSaveableStateHolder()

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Device Tools", onBack, icon = AllThisIcons.Tv)
        LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("devtools-lista"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            s.message?.let { m ->
                item("mensaje") {
                    AllThisCard(Modifier.fillMaxWidth(), onClick = vm::consumeMessage) {
                        Body(m, Modifier.testTag("devtools-mensaje"), AllThisColors.Ink)
                    }
                }
            }
            s.busy?.let { b ->
                item("ocupado") {
                    AllThisCard(Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Body("$b…", Modifier.weight(1f).testTag("devtools-ocupado"), AllThisColors.Ink)
                            SubtleButton("Cancelar", vm::cancelBusy)
                        }
                    }
                }
            }
            if (active == null) devicesSection(cards, vm, s, data.tvDevices, data.tvAutoSearch) else {
                item("estado") { StatusCard(vm, s, active) }
                if (s.connected) {
                    item("pestanas") {
                        ChoiceChips(DevTab.entries, s.tab, { it.label }, vm::setTab, Modifier.horizontalScroll(rememberScrollState()).testTag("devtools-pestanas"))
                    }
                    if (s.remoteOpen) remoteSection(vm, s, active, plus) else when (s.tab) {
                        DevTab.Remote -> remoteSection(vm, s, active, plus)
                        DevTab.Apps -> appsTab(vm, s, x, active)
                        DevTab.Capture -> { item("captura") { CaptureTab(vm, s) }; item("grabar") { RecordCard(vm, x) } }
                        DevTab.Optimize -> optimizeTab(vm, s, active)
                        DevTab.Monitor -> item("monitor") { MonitorTab(vm, s) }
                        DevTab.Mirror -> item("directo") { MirrorTab(vm.mirror) }
                        DevTab.Console -> { item("consola") { ConsoleTab(vm, s) }; item("consola-libre") { FreeConsoleCard(vm, plus) } }
                        DevTab.Files -> { item("archivos") { FilesTab(vm, s) }; tvFiles(vm, x) }
                    }
                }
            }
        }
        // Debajo de la lista, no encima: nada queda tapado.
        if (s.connected && s.tab != DevTab.Remote) RemoteBar(vm, s.remoteOpen)
    }
    s.confirm?.let { c -> ConfirmBox(c, vm) }
    s.pair?.let { p -> PairDialog(vm, p) }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun StatusCard(vm: DeviceToolsController, s: DevState, d: TvDevice) {
    var more by androidx.compose.runtime.saveable.rememberSaveable(d.id) { mutableStateOf(false) }
    AllThisCard(Modifier.fillMaxWidth()) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.padding(end = 8.dp)) {
                Title(d.alias)
                Body("${d.host}:${d.port}")
            }
            Pill(s.link.label, container = if (s.connected) AllThisColors.SageContainer else AllThisColors.SurfaceSubtle,
                content = if (s.connected) AllThisColors.SageDeep else AllThisColors.InkSoft, modifier = Modifier.testTag("devtools-enlace"))
        }
        s.info?.let { i ->
            Body("${i.title} · Android ${i.androidVersion ?: "?"}${i.sdk?.let { " (API $it)" } ?: ""}", Modifier.padding(top = 6.dp).testTag("devtools-modelo"), AllThisColors.Ink)
        }
        if (s.link == LinkState.WaitingApproval) Body("Mira el TV: pulsa «Permitir» en «¿Permitir la depuración?» (marca «Permitir siempre desde este ordenador» para no repetirlo).", Modifier.padding(top = 6.dp), AllThisColors.Ink)
        // Conectado, la huella y reiniciar quedan a un toque: lo que se usa va arriba.
        if (!s.connected || more) s.fingerprint?.let { Body("Huella de la clave de este iPhone: $it", Modifier.padding(top = 6.dp).testTag("devtools-huella")) }
        s.linkMessage?.let { Body(it, Modifier.padding(top = 6.dp).testTag("devtools-error"), AllThisColors.Danger) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
            if (s.link == LinkState.Error) PrimaryButton("Reconectar", { vm.connect(d) }, Modifier.testTag("devtools-reconectar"))
            SubtleButton("Desconectar", vm::disconnect, Modifier.testTag("devtools-desconectar"))
            if (s.connected) SubtleButton(if (more) "Menos" else "Más", { more = !more }, Modifier.testTag("devtools-mas"))
            if (s.connected && more) SubtleButton("Reiniciar TV", vm::askReboot, Modifier.testTag("devtools-reiniciar"), color = AllThisColors.Danger)
        }
    }
}

// ---------- Captura ----------

@OptIn(ExperimentalResourceApi::class)
@Composable
private fun CaptureTab(vm: DeviceToolsController, s: DevState) {
    val png = s.screenshot
    val bitmap: ImageBitmap? = remember(png) { png?.let { runCatching { it.decodeToImageBitmap() }.getOrNull() } }
    val black = remember(bitmap) { bitmap?.let { looksBlack(it) } ?: false }
    AllThisCard(Modifier.fillMaxWidth()) {
        Title("Captura de pantalla del TV")
        PrimaryButton("Capturar", vm::capture, Modifier.padding(top = 6.dp).testTag("devtools-capturar"))
        if (png != null) {
            if (bitmap != null) {
                // Con la proporción de la imagen, para que el punto tocado sea el mismo en el TV (sin bandas a los lados).
                Image(bitmap, "Captura del TV. Toca un punto para pulsarlo en el TV", Modifier.fillMaxWidth().padding(top = 8.dp).aspectRatio(bitmap.width.toFloat() / bitmap.height)
                    .pointerInput(bitmap) { detectTapGestures { p -> vm.extras.tap((p.x / size.width * bitmap.width).toInt(), (p.y / size.height * bitmap.height).toInt()) } }
                    .testTag("devtools-imagen"), contentScale = ContentScale.FillBounds)
                Body("Toca un punto de la imagen para pulsarlo en el TV. Sirve en aplicaciones hechas para el dedo.")
            }
            Body("${png.size / 1024} KB · PNG", Modifier.testTag("devtools-captura-tamano"))
            if (black) Body("La imagen sale negra: el contenido protegido (Netflix, TV de pago…) no se puede capturar, o la pantalla está apagada.", color = AllThisColors.Ink)
            SubtleButton("Compartir", vm::shareCapture, Modifier.testTag("devtools-compartir"), icon = AllThisIcons.Share)
            SaveButtons({ vm.plus.savePhoto(png) }, { vm.plus.copyPhoto(png) })
        }
    }
}

private fun looksBlack(b: ImageBitmap): Boolean = runCatching {
    val map = b.toPixelMap()
    val px = IntArray(64 * 36) { i ->
        val x = (i % 64) * (b.width - 1) / 63
        val y = (i / 64) * (b.height - 1) / 35
        val c = map[x, y]
        ((c.red * 255).toInt() shl 16) or ((c.green * 255).toInt() shl 8) or (c.blue * 255).toInt()
    }
    ScreenCheck.looksBlack(px)
}.getOrDefault(false)

// ---------- Optimización ----------

private fun LazyListScope.optimizeTab(vm: DeviceToolsController, s: DevState, d: TvDevice) {
    item("opt-ayuda") {
        AllThisCard(Modifier.fillMaxWidth()) {
            Title("Optimizar mi TV")
            Body("Eliges qué quitar, ves el plan y aceptas cada cambio por separado. Nada se borra: las aplicaciones se desactivan (pm disable-user) y todo se deshace con «Restaurar». Lo protegido, lo que el TV está usando y lo desconocido no se toca.")
            SubtleButton("Volver a comprobar", vm::loadInventory, icon = AllThisIcons.Refresh)
        }
    }
    s.compat?.let { c -> item("opt-compat") { CompatCard(c, s.facts.home) } }
    if (s.compat != null && s.compat.level != com.allthis.ios.adb.TvCompat.Level.None || vm.extras.savedSettings(d.id).isNotEmpty()) item("opt-ajustes") { TweaksCard(vm, d, vm.extras.savedSettings(d.id).size) }
    val pending = vm.pendingRestore(d.id)
    if (pending.isNotEmpty()) item("opt-restaurar") {
        AllThisCard(Modifier.fillMaxWidth()) {
            Title("Desactivadas por AllThis")
            pending.forEach { p ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(p, color = AllThisColors.Ink)
                        if (s.inventory?.firstOrNull { it.pkg == p }?.enabled == true) Body("Ahora está activada en el TV (puede volver sola al actualizarse).")
                    }
                    SubtleButton("Restaurar", { vm.askRestore(listOf(p)) }, Modifier.testTag("restaurar-$p"), icon = AllThisIcons.Restore)
                }
            }
            if (pending.size > 1) SubtleButton("Restaurar todas", { vm.askRestore(pending) }, Modifier.testTag("restaurar-todas"))
        }
    }
    s.plan?.let { plan ->
        item("opt-plan") {
            AllThisCard(Modifier.fillMaxWidth().testTag("devtools-plan")) {
                Title("Plan (${plan.steps.size} cambios)")
                plan.steps.forEach { st ->
                    Text(st.name, color = AllThisColors.Ink, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
                    Body("${st.effect} Riesgo: ${st.risk.label}. Fuente: ${st.source}")
                    Text(st.command.text, fontFamily = FontFamily.Monospace, color = AllThisColors.Ink, style = MaterialTheme.typography.bodySmall)
                    Text("Deshacer: ${st.revert.text}", fontFamily = FontFamily.Monospace, color = AllThisColors.InkSoft, style = MaterialTheme.typography.bodySmall)
                    AcceptStep(vm, st.pkg, st.pkg in s.accepted)
                }
                plan.rejected.forEach { (p, why) -> Body("No se incluye $p: $why", color = AllThisColors.Danger) }
                if (plan.steps.isNotEmpty()) PrimaryButton("Aplicar los aceptados (${s.accepted.size})", vm::askApplyPlan, Modifier.padding(top = 8.dp).testTag("devtools-aplicar"), enabled = s.accepted.isNotEmpty())
            }
        }
    }
    val inv = s.inventory
    if (inv != null) {
        item("opt-crear") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Body("${s.selected.size} seleccionadas de ${inv.count { it.c.klass.selectable && it.enabled }} posibles", Modifier.weight(1f))
                PrimaryButton("Crear plan", vm::makePlan, Modifier.testTag("devtools-crear-plan"), enabled = s.selected.isNotEmpty())
            }
        }
        inv.forEach { r ->
            item("inv-${r.pkg}") {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val selectable = r.c.klass.selectable && r.enabled && s.compat?.level != com.allthis.ios.adb.TvCompat.Level.None
                        if (selectable) Checkbox(r.pkg in s.selected, { vm.toggleSelected(r.pkg) }, Modifier.testTag("sel-${r.pkg}"))
                        Column(Modifier.weight(1f)) {
                            Text(r.c.entry?.name ?: r.pkg, color = AllThisColors.Ink)
                            Body("${r.pkg} · ${r.c.klass.label}${if (!r.enabled) " · desactivada" else ""}")
                            if (r.c.klass != DebloatClass.Unknown) Body(r.c.reason)
                        }
                    }
                }
            }
        }
    }
}

// ---------- Monitor ----------

/** «38,5 °C» (una cifra decimal, coma española). */
private fun celsius(v: Float): String {
    val t = kotlin.math.round(v * 10).toInt()
    val sign = if (t < 0) "−" else ""
    val a = kotlin.math.abs(t)
    return "$sign${a / 10},${a % 10} °C"
}

@Composable
private fun Metric(label: String, value: String, tag: String) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Body(label, Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink, modifier = Modifier.testTag(tag))
    }
}

@Composable
private fun MonitorTab(vm: DeviceToolsController, s: DevState) {
    val m = s.monitor
    val na = "No disponible"
    AllThisCard(Modifier.fillMaxWidth().testTag("devtools-monitor")) {
        Title("Estado del equipo")
        Metric("CPU", m?.cpuPercent?.let { "$it %" } ?: na, "monitor-cpu")
        Metric("RAM", m?.mem?.let { "${(it.usedFraction * 100).toInt()} % usada de ${com.allthis.ios.data.SizeFormat.bytes(it.totalKb * 1024)}" } ?: na, "monitor-ram")
        Metric("Almacenamiento (/data)", m?.disk?.let { "${com.allthis.ios.data.SizeFormat.bytes(it.availableKb * 1024)} libres de ${com.allthis.ios.data.SizeFormat.bytes(it.totalKb * 1024)}" } ?: na, "monitor-disco")
        Metric("Red", m?.net?.let { "↓ ${com.allthis.ios.data.SizeFormat.bytes(it.rx)}/s · ↑ ${com.allthis.ios.data.SizeFormat.bytes(it.tx)}/s" } ?: na, "monitor-red")
        Metric("Temperatura", m?.tempC?.let(::celsius) ?: na, "monitor-temperatura")
        Metric("Batería", when {
            m == null -> na
            m.noBattery -> "Sin batería (equipo enchufado)"
            m.battery == null -> na
            else -> listOfNotNull(
                m.battery.percent?.let { "$it %" },
                m.battery.tempC?.let(::celsius),
                when { m.battery.charging -> "cargando"; m.battery.plugged -> "enchufado"; else -> null },
            ).joinToString(" · ").ifBlank { na }
        }, "monitor-bateria")
        m?.uptime?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 4.dp).testTag("monitor-encendido")) }
        Text("«No disponible» = el fabricante no deja leerlo por ADB.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
            SubtleButton("Actualizar", { vm.refreshMonitor() }, Modifier.testTag("monitor-actualizar"), icon = AllThisIcons.Refresh)
            SubtleButton(
                if (s.monitorAuto) "Parar el refresco" else "Cada ${DeviceToolsController.monitorEveryMs / 1000} s",
                { vm.setMonitorAuto(!s.monitorAuto) }, Modifier.testTag("monitor-auto"),
            )
        }
        Text(
            if (s.monitorAuto) "Se actualiza solo mientras esta pestaña está abierta." else "Solo mide cuando lo pides o con el refresco automático, y nunca con la pantalla cerrada.",
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 4.dp),
        )
    }
}

// ---------- Consola ----------

@Composable
private fun ConsoleTab(vm: DeviceToolsController, s: DevState) {
    AllThisCard(Modifier.fillMaxWidth()) {
        Title("Consola de solo lectura")
        Body("Estas órdenes solo consultan: no cambian nada.")
        DiagCommand.entries.forEach { d -> SubtleButton(d.label, { vm.runDiag(d) }, Modifier.testTag("diag-${d.name}")) }
        s.console?.let { (d, out) ->
            Text("$ ${d.argv.joinToString(" ")}", fontFamily = FontFamily.Monospace, color = AllThisColors.Ink, modifier = Modifier.padding(top = 8.dp))
            SelectionContainer {
                Text(out.take(20_000), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.testTag("devtools-salida"))
            }
        }
    }
}

// ---------- Archivos ----------

@Composable
private fun FilesTab(vm: DeviceToolsController, s: DevState) {
    AllThisCard(Modifier.fillMaxWidth()) {
        Title("Archivos e instalación")
        Body("Envía un archivo del iPhone a la carpeta abierta del TV (Download si estás en la principal), o instala una aplicación: APK, XAPK, APKM o APKS. Antes se comprueba y se enseña su huella SHA-256.")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
            SubtleButton("Enviar archivo", { FileIo.pickAny { p -> p.firstOrNull()?.let(vm::sendFile) } }, Modifier.testTag("devtools-enviar-archivo"), icon = AllThisIcons.Upload)
            SubtleButton("Instalar app", { FileIo.pickAny { p -> p.firstOrNull()?.let(vm::prepareInstall) } }, Modifier.testTag("devtools-instalar"))
        }
        s.transfer?.let { t ->
            val pct = if (t.total > 0) (t.sent * 100 / t.total) else 0
            Body(when {
                t.error != null -> "${t.name}: ${t.error}"
                t.done -> "${t.name}: hecho"
                else -> "${t.name}: $pct %"
            }, Modifier.testTag("devtools-transferencia"), if (t.error != null) AllThisColors.Danger else AllThisColors.Ink)
        }
    }
}

// ---------- Confirmaciones ----------

@Composable
private fun PairDialog(vm: DeviceToolsController, p: PairUi) {
    var port by remember(p.device.id) { mutableStateOf(vm.discoveredPairPort(p.device)?.toString() ?: "") }
    var code by remember(p.device.id) { mutableStateOf("") }
    var problem by remember(p.device.id) { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = vm::closePair,
        containerColor = AllThisColors.Surface,
        title = { Text("Emparejar ${p.device.alias}", color = AllThisColors.Ink) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Body("En el TV: Opciones de desarrollador › Depuración inalámbrica › «Vincular dispositivo con código de sincronización». Deja ese diálogo abierto y escribe aquí su puerto (lo que va tras «:») y el código.")
                AllThisTextField(port, { port = it.filter { c -> c.isDigit() }.take(5); problem = null }, "Puerto de vinculación (${p.device.host}:…)", Modifier.fillMaxWidth().testTag("emparejar-puerto"))
                AllThisTextField(code, { code = it.filter { c -> c.isDigit() }.take(6); problem = null }, "Código de 6 cifras", Modifier.fillMaxWidth().testTag("emparejar-codigo"))
                if (p.running) Body("Emparejando…", Modifier.testTag("emparejar-progreso"), AllThisColors.Ink)
                (problem ?: p.error)?.let { Body(it, Modifier.testTag("emparejar-error"), AllThisColors.Danger) }
            }
        },
        confirmButton = { TextButton({ problem = vm.pair(port, code) }, Modifier.testTag("emparejar-confirmar"), enabled = !p.running) { Text("Emparejar", color = AllThisColors.Ink) } },
        dismissButton = { TextButton(vm::closePair, Modifier.testTag("emparejar-cancelar"), enabled = !p.running) { Text("Cancelar", color = AllThisColors.Ink) } },
    )
}

private fun bundleNote(b: com.allthis.ios.adb.AppBundle?) = if (b == null) "" else "Trae ${b.apks.size} partes; se envían las que sirven para tu TV." +
    (if (b.data.isEmpty()) "" else " También sus datos, que sustituyen a los que hubiera de esa aplicación.") + "\n"

@Composable
private fun ConfirmBox(c: Confirm, vm: DeviceToolsController) {
    val (text, action) = when (c) {
        is Confirm.ForceStop -> "¿Forzar la detención de ${c.pkg}? Se cierra al momento y puede perder lo que no haya guardado." to "Detener"
        is Confirm.Uninstall -> "¿Desinstalar ${c.pkg} del TV? Se borran la app y sus datos en el TV. No se puede deshacer." to "Desinstalar"
        is Confirm.Install -> "¿Instalar ${c.apk.name} (${c.apk.bytes.size / 1024} KB) en el TV?\nSHA-256: ${c.apk.sha256}\n${bundleNote(c.apk.bundle)}Instala solo APK de fuentes de confianza." to "Instalar"
        Confirm.Reboot -> "¿Reiniciar el TV ahora? Se cortará lo que esté reproduciendo." to "Reiniciar"
        is Confirm.ApplyPlan -> "Se desactivarán para el usuario, una a una y comprobando cada una:\n" +
            c.plan.steps.joinToString("\n") { "• ${it.name} (${it.pkg})" } + "\nTodo se puede restaurar desde el historial." to "Desactivar"
        is Confirm.Restore -> "Se volverán a activar:\n" + c.packages.joinToString("\n") { "• $it" } to "Restaurar"
        is Confirm.Ask -> c.text to c.action
        is Confirm.Moved -> "${c.device.alias} no contesta en ${c.device.host}, pero un equipo con su mismo nombre de red está en ${c.endpoint}. ¿Usar esa dirección? Hazlo solo si estás en tu red." to "Usar"
        is Confirm.Forget -> ("¿Olvidar ${c.device.alias}? Se borra el equipo de la lista y su clave del Llavero." +
            (vm.unrestored(c.device.id).takeIf { it > 0 }?.let { "\n\nAtención: tiene $it cambios hechos por AllThis sin deshacer. Si lo olvidas ya no podrás restaurarlos desde aquí. Restáuralos antes en Optimizar." } ?: "")) to "Olvidar"
        is Confirm.Revoke -> "¿Revocar la clave de ${c.device.alias}? Se borra del Llavero y el TV ya no reconocerá a este iPhone hasta que vuelvas a permitirlo." to "Revocar"
    }
    AlertDialog(
        onDismissRequest = vm::dismissConfirm,
        containerColor = AllThisColors.Surface,
        text = { Text(text, color = AllThisColors.Ink, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.testTag("devtools-confirmacion")) },
        confirmButton = { TextButton({ vm.confirm(c) }, Modifier.testTag("confirmar")) { Text(action, color = AllThisColors.Danger) } },
        dismissButton = { TextButton(vm::dismissConfirm, Modifier.testTag("cancelar")) { Text("Cancelar", color = AllThisColors.Ink) } },
    )
}
