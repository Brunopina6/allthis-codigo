package com.allthis.ios.ui

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import com.allthis.ios.adb.ScanEnd
import com.allthis.ios.adb.LanScan
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.adb.DevState
import com.allthis.ios.adb.DeviceToolsController
import com.allthis.ios.adb.Discovered
import com.allthis.ios.adb.Reach
import com.allthis.ios.adb.TvDevice
import com.allthis.ios.data.formatMillis

@Composable
internal fun TvNote(text: String, modifier: Modifier = Modifier, color: Color = AllThisColors.InkSoft) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = color, modifier = modifier)

@Composable
internal fun TvHead(text: String, modifier: Modifier = Modifier) =
    Text(text, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink, modifier = modifier)

/** Entrada de Device Tools: el último conectado, los que se ven en la red, los guardados y añadir por IP. */
internal fun LazyListScope.devicesSection(cards: androidx.compose.runtime.saveable.SaveableStateHolder, vm: DeviceToolsController, s: DevState, devices: List<TvDevice>, autoSearch: Boolean?, help: Boolean = false) {
    val last = devices.filter { it.lastConnected != null }.maxByOrNull { it.lastConnected ?: 0 }
    val others = devices.filter { it.id != last?.id }.sortedWith(compareBy({ !it.favorite }, { it.alias.lowercase() }))
    if (last != null) {
        item("titulo-ultimo") { TvHead("Último conectado") }
        card(cards, "equipo-${last.id}") { DeviceCard(vm, last, s.reach(last), s.connected && s.activeId == last.id) }
    }
    item("buscar") { SearchCard(vm, s, autoSearch, devices) }
    if (others.isNotEmpty()) item("titulo-guardados") { TvHead("Guardados") }
    others.forEach { d -> card(cards, "equipo-${d.id}") { DeviceCard(vm, d, s.reach(d), s.connected && s.activeId == d.id) } }
    card(cards, "anadir") { AddDeviceCard(vm) }
    item("ayuda") { HelpCard(open = devices.isEmpty() || help) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchCard(vm: DeviceToolsController, s: DevState, auto: Boolean?, devices: List<TvDevice>) {
    AllThisCard(Modifier.fillMaxWidth().testTag("devtools-red")) {
        TvHead("En tu red")
        if (auto == null) {
            TvNote("¿Buscar televisores al entrar aquí? Se escuchan los que se anuncian en tu Wi-Fi (Bonjour) y se mira qué direcciones de tu Wi-Fi tienen abierto el puerto 5555 de la depuración por red, sin iniciar sesión ADB ni enviarles órdenes. iOS te pedirá permiso para la red local.", Modifier.padding(top = 4.dp))
            FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                PrimaryButton("Buscar siempre", { vm.allowSearch(true) }, Modifier.testTag("buscar-siempre"))
                SubtleButton("Solo ahora", vm::search, Modifier.testTag("devtools-buscar"), icon = AllThisIcons.Wifi)
            }
        }
        val found = s.discovered
        val scan = s.scan
        TvNote(searchText(s.discovering, found.size, s.searched, scan), Modifier.padding(top = 4.dp).testTag("busqueda-estado").semantics { liveRegion = LiveRegionMode.Polite }, AllThisColors.Ink)
        if (scan?.end != ScanEnd.NO_LAN) scan?.note?.let { TvNote(it, Modifier.testTag("busqueda-nota")) }
        s.discoverError?.let { TvNote("$it Si has negado el permiso, se cambia en Ajustes › Privacidad y seguridad › Red local.", Modifier.testTag("busqueda-error"), AllThisColors.Danger) }
        found.forEach { f -> FoundRow(vm, f, devices.firstOrNull { f.endpoint != null && it.host == f.endpoint.host }) }
        if (auto != null) FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SubtleButton(if (s.discovering) "Parar" else "Actualizar", vm::toggleDiscovery, Modifier.testTag("devtools-buscar"), icon = AllThisIcons.Refresh)
            SubtleButton(if (auto) "No buscar al entrar" else "Buscar al entrar", { vm.allowSearch(!auto) }, Modifier.testTag("buscar-al-entrar"))
        }
    }
}

/** Qué dice la búsqueda: en curso con su progreso, cuántos hay o por qué no hay ninguno. */
internal fun searchText(discovering: Boolean, found: Int, searched: Boolean, scan: LanScan?): String = when {
    discovering && scan != null && scan.total > 0 && scan.running -> "Buscando: anuncios y puerto 5555 en ${scan.subnet} (${scan.done} de ${scan.total} direcciones)…"
    discovering -> "Buscando anuncios en la red…"
    found > 0 -> "Encontrados: $found" + if (scan?.end == ScanEnd.CANCELLED) " (búsqueda parada antes de terminar)" else ""
    scan?.end == ScanEnd.DENIED -> "iOS ha rechazado al momento casi todas las direcciones: puede que el acceso a la red local esté bloqueado. Comprueba el permiso (Ajustes › Privacidad y seguridad › Red local › AllThis) y la conexión Wi-Fi, y vuelve a buscar."
    scan?.end == ScanEnd.NO_LAN -> "Ninguno se anuncia y no se ha podido mirar el puerto 5555: ${scan.note}"
    scan?.end == ScanEnd.CANCELLED -> "Búsqueda parada antes de terminar: hasta entonces no había ninguno."
    scan?.end == ScanEnd.TIMEOUT -> "No dio tiempo a mirar toda la red (${scan.done} de ${scan.total}) y ninguno se anuncia. Vuelve a buscar o añádelo con su IP."
    searched && scan != null -> "Búsqueda terminada: ninguno se anuncia ni tiene abierto el puerto 5555 en ${scan.subnet}. Comprueba que la depuración por red está activada en el TV, o añádelo con su IP."
    searched -> "Ninguno se anuncia. Muchos TV no lo hacen: añádelo con su IP."
    else -> "Aún no se ha buscado."
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FoundRow(vm: DeviceToolsController, f: Discovered, saved: TvDevice?) {
    Column(Modifier.fillMaxWidth().padding(top = 10.dp).testTag("encontrado-${f.name}")) {
        Text(saved?.alias ?: f.name, color = AllThisColors.Ink, fontWeight = FontWeight.SemiBold)
        TvNote(when {
            f.endpoint == null -> "No tiene una IP privada utilizable"
            f.pairing -> "${f.endpoint} · vinculación con código abierta en el TV (se rellena sola al emparejar)"
            f.portOnly -> "${f.endpoint} · puerto 5555 abierto. Puede ser un TV con depuración por red, pero no se anuncia: sin confirmar hasta conectar"
            f.tls -> "${f.endpoint} · depuración inalámbrica${if (saved?.paired == true) "" else ": hay que emparejar con el código"}"
            else -> f.endpoint.toString()
        } + if (saved != null) " · guardado" else "")
        if (f.endpoint != null && !f.pairing && saved == null) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SubtleButton("Añadir", { vm.addDevice(f.name, f.endpoint.toString(), f.name)?.let(vm::say) }, Modifier.testTag("anadir-${f.name}"), icon = AllThisIcons.Add)
            SubtleButton(if (f.tls) "Añadir y emparejar" else "Añadir y conectar", { vm.addAndConnect(f)?.let(vm::say) }, Modifier.testTag("anadir-conectar-${f.name}"))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DeviceCard(vm: DeviceToolsController, d: TvDevice, reach: Reach, connected: Boolean) {
    var editing by rememberField(false)
    var more by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    if (editing) EditDeviceDialog(vm, d) { editing = false }
    AllThisCard(Modifier.fillMaxWidth().testTag("equipo-${d.alias}")) {
        TvHead(if (d.favorite) "★ ${d.alias}" else d.alias)
        TvNote("${d.host}:${d.port} · ${d.subtitle}")
        d.lastConnected?.let { TvNote("Conectado por última vez: ${formatMillis(it)}") }
        FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val good = reach == Reach.Seen || reach == Reach.Answers
            // Conectado, eso ya lo dice la tarjeta de arriba: «Sin comprobar» y «Conectar» aquí se contradecían.
            if (!connected) Pill(reach.label, container = if (good) AllThisColors.SageContainer else AllThisColors.SurfaceSubtle, content = if (good) AllThisColors.SageDeep else AllThisColors.InkSoft, modifier = Modifier.testTag("estado-${d.alias}"))
            if (d.paired) Pill("Emparejado", container = AllThisColors.SageContainer, content = AllThisColors.SageDeep, modifier = Modifier.testTag("emparejado-${d.alias}"))
            else if (d.authorized) Pill("Autorizado", container = AllThisColors.SageContainer, content = AllThisColors.SageDeep)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 8.dp)) {
            if (!connected) PrimaryButton("Conectar", { vm.connect(d) }, Modifier.testTag("conectar-${d.alias}"))
            SubtleButton("Comprobar", { vm.check(d) }, Modifier.testTag("comprobar-${d.alias}"), icon = AllThisIcons.Wifi)
            SubtleButton("Emparejar", { vm.openPair(d) }, Modifier.testTag("emparejar-${d.alias}"), icon = AllThisIcons.Key)
            SubtleButton(if (more) "Menos" else "Más", { more = !more }, Modifier.testTag("mas-${d.alias}"))
            if (more) {
                SubtleButton(if (d.favorite) "Quitar favorito" else "Favorito", { vm.toggleFavorite(d) }, Modifier.testTag("favorito-${d.alias}"))
                SubtleButton("Editar", { editing = true }, Modifier.testTag("editar-${d.alias}"), icon = AllThisIcons.Edit)
                SubtleButton("Revocar clave", { vm.askRevoke(d) }, icon = AllThisIcons.Key)
                SubtleButton("Olvidar", { vm.askForget(d) }, color = AllThisColors.Danger)
            }
        }
    }
}

@Composable
private fun AddDeviceCard(vm: DeviceToolsController) {
    var alias by rememberField("")
    var address by rememberPlain()
    var error by rememberField<String?>(null)
    AllThisCard(Modifier.fillMaxWidth()) {
        TvHead("Añadir por IP")
        AllThisTextField(alias, { alias = it }, "Nombre (p. ej. Ugoos del salón)", Modifier.fillMaxWidth().testTag("devtools-alias"))
        AllThisTextField(address, { address = it; error = null }, "IP y puerto (192.168.1.50:5555)", Modifier.fillMaxWidth().testTag("devtools-ip"))
        error?.let { TvNote(it, Modifier.testTag("devtools-error-ip"), AllThisColors.Danger) }
        PrimaryButton("Guardar equipo", {
            error = vm.addDevice(alias, address)
            if (error == null) { alias = ""; address = "" }
        }, Modifier.padding(top = 8.dp).testTag("devtools-guardar"))
    }
}

/** Abierta si todavía no hay equipos; después, a un toque. */
@Composable
private fun HelpCard(open: Boolean) {
    var show by remember(open) { mutableStateOf(open) }
    AllThisCard(Modifier.fillMaxWidth().testTag("devtools-ayuda")) {
        TvHead("Cómo preparar el TV")
        if (!open) SubtleButton(if (show) "Ocultar" else "Ver los pasos", { show = !show }, Modifier.testTag("devtools-ver-ayuda"))
        if (show) {
            TvNote("1. En el TV o TV Box: Ajustes › Preferencias del dispositivo › Información › pulsa 7 veces «Compilación» para ver las Opciones de desarrollador.", Modifier.padding(top = 6.dp))
            TvNote("2. En Opciones de desarrollador activa «Depuración USB» y «Depuración por red» (o «ADB por red»; en la Ugoos SK1 está en Ajustes › Sistema › Opciones de desarrollador). Usa el puerto 5555.")
            TvNote("3. Mira la IP del TV en Ajustes › Red y escríbela aquí. Al conectar, el TV preguntará «¿Permitir la depuración?»: compara la huella y pulsa Permitir.")
            TvNote("Solo para equipos propios y en tu red local: AllThis rechaza IP públicas y nunca ejecuta órdenes libres.", Modifier.padding(top = 6.dp), AllThisColors.Ink)
            TvHead("Android 11 o posterior: Depuración inalámbrica", Modifier.padding(top = 10.dp))
            TvNote("Si el TV solo tiene «Depuración inalámbrica»: actívala, guarda aquí el equipo con la IP y el puerto que muestra esa pantalla, pulsa «Emparejar» y escribe el puerto y el código de 6 cifras de «Vincular dispositivo con código de sincronización». La conexión va cifrada (TLS 1.3) y el código nunca sale del iPhone.", Modifier.padding(top = 4.dp).testTag("devtools-ayuda-inalambrica"))
            TvNote("Si tu TV tiene la depuración por red clásica (puerto 5555), es más sencilla: no hace falta emparejar.", Modifier.padding(top = 4.dp))
        }
    }
}
