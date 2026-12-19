package com.allthis.ios.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
    val s by vm.state.collectOnUi()
    val data by store.data.collectOnUi()
    val x by vm.extras.state.collectOnUi()
    val active = data.tvDevices.firstOrNull { it.id == s.activeId }

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Device Tools", onBack, icon = AllThisIcons.Tv)
        LazyColumn(Modifier.fillMaxSize().testTag("devtools-lista"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
            if (active == null) devicesSection(vm, s, data.tvDevices.sortedByDescending { it.favorite }) else {
                item("estado") { StatusCard(vm, s, active) }
                if (s.connected) {
                    item("pestanas") {
                        ChoiceChips(DevTab.entries, s.tab, { it.label }, vm::setTab, Modifier.testTag("devtools-pestanas"))
                    }
                    when (s.tab) {
                        DevTab.Remote -> { item("mando") { RemoteTab(vm) }; item("mas-teclas") { MoreKeysCard(vm, active) }; item("teclado") { KeyboardCard(vm) } }
                        DevTab.Apps -> appsTab(vm, s, x, active)
                        DevTab.Capture -> { item("captura") { CaptureTab(vm, s) }; item("grabar") { RecordCard(vm, x) } }
                        DevTab.Optimize -> optimizeTab(vm, s, active)
                        DevTab.Monitor -> item("monitor") { MonitorTab(vm, s) }
                        DevTab.Mirror -> item("directo") { MirrorTab(vm.mirror) }
                        DevTab.Console -> item("consola") { ConsoleTab(vm, s) }
                        DevTab.Files -> { item("archivos") { FilesTab(vm, s) }; tvFiles(vm, x) }
                    }
                }
            }
        }
    }
    s.confirm?.let { c -> ConfirmBox(c, vm) }
    s.pair?.let { p -> PairDialog(vm, p) }
}

// ---------- Equipos ----------

private fun LazyListScope.devicesSection(vm: DeviceToolsController, s: DevState, devices: List<TvDevice>) {
    item("ayuda") {
        AllThisCard(Modifier.fillMaxWidth().testTag("devtools-ayuda")) {
            Title("Cómo preparar el TV")
            Body("1. En el TV o TV Box: Ajustes › Preferencias del dispositivo › Información › pulsa 7 veces «Compilación» para ver las Opciones de desarrollador.", Modifier.padding(top = 6.dp))
            Body("2. En Opciones de desarrollador activa «Depuración USB» y «Depuración por red» (o «ADB por red»; en la Ugoos SK1 está en Ajustes › Sistema › Opciones de desarrollador). Usa el puerto 5555.")
            Body("3. Mira la IP del TV en Ajustes › Red y escríbela aquí. Al conectar, el TV preguntará «¿Permitir la depuración?»: compara la huella y pulsa Permitir.")
            Body("Solo para equipos propios y en tu red local: AllThis rechaza IP públicas y nunca ejecuta órdenes libres.", Modifier.padding(top = 6.dp), AllThisColors.Ink)
            Title("Android 11 o posterior: Depuración inalámbrica", Modifier.padding(top = 10.dp))
            Body("Si el TV solo tiene «Depuración inalámbrica»: actívala, guarda aquí el equipo con la IP y el puerto que muestra esa pantalla, pulsa «Emparejar» y escribe el puerto y el código de 6 cifras de «Vincular dispositivo con código de sincronización». La conexión va cifrada (TLS 1.3) y el código nunca sale del iPhone.", Modifier.padding(top = 4.dp).testTag("devtools-ayuda-inalambrica"))
            Body("Si tu TV tiene la depuración por red clásica (puerto 5555), es más sencilla: no hace falta emparejar.", Modifier.padding(top = 4.dp))
        }
    }
    if (devices.isEmpty()) item("vacio") {
        EmptyState(AllThisIcons.Tv, "Sin equipos", "Añade tu TV o TV Box con su IP de la red local.")
    }
    devices.forEach { d -> item("equipo-${d.id}") { DeviceCard(vm, d) } }
    item("anadir") { AddDeviceCard(vm) }
    item("buscar") {
        AllThisCard(Modifier.fillMaxWidth()) {
            Title("Buscar en la red local")
            Body("Busca equipos que anuncian ADB por Bonjour. Muchos TV no lo anuncian: si no aparece, escribe su IP.", Modifier.padding(top = 4.dp))
            SubtleButton(if (s.discovering) "Parar la búsqueda" else "Buscar equipos", vm::toggleDiscovery, Modifier.testTag("devtools-buscar"), icon = AllThisIcons.Wifi)
            s.discoverError?.let { Body(it, color = AllThisColors.Danger) }
            s.discovered.forEach { f ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(f.name, color = AllThisColors.Ink)
                        Body(when {
                            f.endpoint == null -> "No tiene una IP privada utilizable"
                            f.pairing -> "${f.endpoint} · vinculación con código abierta en el TV (se rellena sola al emparejar)"
                            f.tls -> "${f.endpoint} · depuración inalámbrica: añádelo y empareja con el código"
                            else -> f.endpoint.toString()
                        })
                    }
                    if (f.endpoint != null && !f.pairing) SubtleButton("Añadir", { vm.addDevice(f.name, f.endpoint.toString(), f.name)?.let(vm::say) })
                }
            }
        }
    }
}

@Composable
private fun DeviceCard(vm: DeviceToolsController, d: TvDevice) {
    var editing by remember { mutableStateOf(false) }
    if (editing) EditDeviceDialog(vm, d) { editing = false }
    AllThisCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Title(if (d.favorite) "★ ${d.alias}" else d.alias)
                Body("${d.host}:${d.port} · ${d.subtitle}")
            }
            if (d.paired) Pill("Emparejado", container = AllThisColors.SageContainer, content = AllThisColors.SageDeep, modifier = Modifier.testTag("emparejado-${d.alias}"))
            else if (d.authorized) Pill("Autorizado", container = AllThisColors.SageContainer, content = AllThisColors.SageDeep)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            PrimaryButton("Conectar", { vm.connect(d) }, Modifier.testTag("conectar-${d.alias}"))
            SubtleButton("Emparejar", { vm.openPair(d) }, Modifier.testTag("emparejar-${d.alias}"), icon = AllThisIcons.Key)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SubtleButton(if (d.favorite) "Quitar favorito" else "Favorito", { vm.toggleFavorite(d) }, Modifier.testTag("favorito-${d.alias}"))
            SubtleButton("Editar", { editing = true }, Modifier.testTag("editar-${d.alias}"), icon = AllThisIcons.Edit)
            SubtleButton("Revocar clave", { vm.askRevoke(d) }, icon = AllThisIcons.Key)
            SubtleButton("Olvidar", { vm.askForget(d) }, color = AllThisColors.Danger)
        }
    }
}

@Composable
private fun AddDeviceCard(vm: DeviceToolsController) {
    var alias by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AllThisCard(Modifier.fillMaxWidth()) {
        Title("Añadir equipo")
        AllThisTextField(alias, { alias = it }, "Nombre (p. ej. Ugoos del salón)", Modifier.fillMaxWidth().testTag("devtools-alias"))
        AllThisTextField(address, { address = it; error = null }, "IP y puerto (192.168.1.50:5555)", Modifier.fillMaxWidth().testTag("devtools-ip"))
        error?.let { Body(it, Modifier.testTag("devtools-error-ip"), AllThisColors.Danger) }
        PrimaryButton("Guardar equipo", {
            error = vm.addDevice(alias, address)
            if (error == null) { alias = ""; address = "" }
        }, Modifier.padding(top = 8.dp).testTag("devtools-guardar"))
    }
}

@Composable
private fun StatusCard(vm: DeviceToolsController, s: DevState, d: TvDevice) {
    AllThisCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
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
        s.fingerprint?.let { Body("Huella de la clave de este iPhone: $it", Modifier.padding(top = 6.dp).testTag("devtools-huella")) }
        s.linkMessage?.let { Body(it, Modifier.padding(top = 6.dp).testTag("devtools-error"), AllThisColors.Danger) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            if (s.link == LinkState.Error) PrimaryButton("Reconectar", { vm.connect(d) }, Modifier.testTag("devtools-reconectar"))
            SubtleButton("Desconectar", vm::disconnect, Modifier.testTag("devtools-desconectar"))
            if (s.connected) SubtleButton("Reiniciar TV", vm::askReboot, Modifier.testTag("devtools-reiniciar"), color = AllThisColors.Danger)
        }
    }
}

// ---------- Mando ----------

@Composable
private fun KeyButton(vm: DeviceToolsController, k: TvKey, primary: Boolean = false) {
    val m = Modifier.testTag("tecla-${k.name}")
    if (primary) PrimaryButton(k.label, { vm.key(k) }, m) else SubtleButton(k.label, { vm.key(k) }, m)
}

@Composable
private fun RemoteTab(vm: DeviceToolsController) {
    AllThisCard(Modifier.fillMaxWidth()) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            KeyButton(vm, TvKey.Up)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KeyButton(vm, TvKey.Left); KeyButton(vm, TvKey.Ok, primary = true); KeyButton(vm, TvKey.Right)
            }
            KeyButton(vm, TvKey.Down)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 8.dp)) {
                KeyButton(vm, TvKey.Back); KeyButton(vm, TvKey.Home); KeyButton(vm, TvKey.Menu)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                KeyButton(vm, TvKey.VolumeDown); KeyButton(vm, TvKey.PlayPause); KeyButton(vm, TvKey.VolumeUp)
            }
            KeyButton(vm, TvKey.Mute)
        }
    }
}

@Composable
private fun KeyboardCard(vm: DeviceToolsController) {
    var text by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }
    AllThisCard(Modifier.fillMaxWidth()) {
        Title("Teclado")
        Body("Escribe en el campo de texto que tenga abierto el TV. Sin tildes ni ñ (límite de ADB); máximo ${TextInput.max} caracteres.")
        AllThisTextField(text, { text = it; problem = null }, "Texto", Modifier.fillMaxWidth().testTag("devtools-texto"))
        problem?.let { Body(it, color = AllThisColors.Danger) }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(TvKey.Delete, TvKey.Enter).forEach { k -> SubtleButton(k.label, { vm.key(k) }, Modifier.testTag("tecla-${k.name}")) }
        }
        PrimaryButton("Enviar al TV", { problem = vm.sendText(text); if (problem == null) text = "" }, Modifier.padding(top = 8.dp).testTag("devtools-enviar-texto"))
    }
}

// ---------- Apps ----------

private fun LazyListScope.appsTab(vm: DeviceToolsController, s: DevState, x: com.allthis.ios.adb.TvExtrasState, d: TvDevice) {
    item("apps-cabecera") {
        AllThisCard(Modifier.fillMaxWidth()) {
            Title("Apps instaladas por ti")
            Body("Las de sistema no se desinstalan desde aquí. Para quitar apps de sistema de forma reversible usa Optimizar.")
            AllThisTextField(s.appQuery, vm::setAppQuery, "Buscar", Modifier.fillMaxWidth().testTag("devtools-buscar-app"), leading = AllThisIcons.Search)
            SubtleButton("Actualizar lista", vm::loadApps, icon = AllThisIcons.Refresh)
        }
    }
    item("apps-filtro") { AppFilterCard(vm, x) }
    val apps = vm.extras.visible(s.visibleApps)
    if (s.apps != null && apps.isEmpty()) item("apps-vacio") { EmptyState(AllThisIcons.Tv, "Sin apps", "No hay apps de usuario que coincidan.") }
    apps.forEach { a ->
        item("app-${a.pkg}") {
            AllThisCard(Modifier.fillMaxWidth().testTag("app-${a.pkg}")) {
                Text(a.pkg, color = AllThisColors.Ink, fontWeight = FontWeight.SemiBold)
                Body(listOfNotNull(a.versionName?.let { "Versión $it" }, a.versionCode?.let { "código $it" }).joinToString(" · ").ifBlank { "Versión: toca «Versión»" })
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    SubtleButton("Abrir", { vm.openApp(a.pkg) }, Modifier.testTag("abrir-${a.pkg}"))
                    SubtleButton("Versión", { vm.details(a.pkg) }, Modifier.testTag("version-${a.pkg}"))
                    SubtleButton("Detener", { vm.askForceStop(a.pkg) }, Modifier.testTag("detener-${a.pkg}"))
                    SubtleButton("Desinstalar", { vm.askUninstall(a.pkg) }, Modifier.testTag("desinstalar-${a.pkg}"), color = AllThisColors.Danger)
                }
                AppExtras(vm, x, d, a.pkg)
            }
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
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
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
        Body("Solo estas órdenes de consulta. No se pueden escribir comandos libres.")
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
        Body("Envía un archivo del iPhone a la carpeta abierta del TV (Download si estás en la principal), o instala un APK (se comprueba y se pide confirmación con su huella SHA-256).")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
            SubtleButton("Enviar archivo", { FileIo.pickAny { p -> p.firstOrNull()?.let(vm::sendFile) } }, Modifier.testTag("devtools-enviar-archivo"), icon = AllThisIcons.Upload)
            SubtleButton("Instalar APK", { FileIo.pickAny { p -> p.firstOrNull()?.let(vm::prepareInstall) } }, Modifier.testTag("devtools-instalar"))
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

@Composable
private fun ConfirmBox(c: Confirm, vm: DeviceToolsController) {
    val (text, action) = when (c) {
        is Confirm.ForceStop -> "¿Forzar la detención de ${c.pkg}? Se cierra al momento y puede perder lo que no haya guardado." to "Detener"
        is Confirm.Uninstall -> "¿Desinstalar ${c.pkg} del TV? Se borran la app y sus datos en el TV. No se puede deshacer." to "Desinstalar"
        is Confirm.Install -> "¿Instalar ${c.apk.name} (${c.apk.bytes.size / 1024} KB) en el TV?\nSHA-256: ${c.apk.sha256}\nInstala solo APK de fuentes de confianza." to "Instalar"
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
        confirmButton = { TextButton(vm::confirm, Modifier.testTag("confirmar")) { Text(action, color = AllThisColors.Danger) } },
        dismissButton = { TextButton(vm::dismissConfirm, Modifier.testTag("cancelar")) { Text("Cancelar", color = AllThisColors.Ink) } },
    )
}
