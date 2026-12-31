package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.adb.AppDetail
import com.allthis.ios.adb.AppFilter
import com.allthis.ios.adb.DeviceToolsController
import com.allthis.ios.adb.TvCompat
import com.allthis.ios.adb.TvDevice
import com.allthis.ios.adb.TvExtrasState
import com.allthis.ios.adb.TvFile
import com.allthis.ios.adb.TvKey
import com.allthis.ios.adb.TvFolders
import com.allthis.ios.adb.TvPath
import com.allthis.ios.adb.TvTweak
import com.allthis.ios.data.SizeFormat
import com.allthis.ios.data.formatMillis

@Composable
private fun Note(text: String, modifier: Modifier = Modifier, color: androidx.compose.ui.graphics.Color = AllThisColors.InkSoft) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = color, modifier = modifier)

@Composable
private fun Head(text: String) = Text(text, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)

// ---------- Mando ----------

/** Teclas que no caben en la cruceta: números, canales, reproducción y pantalla. Y las aplicaciones favoritas. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MoreKeysCard(vm: DeviceToolsController, device: TvDevice) {
    var numbers by remember { mutableStateOf(false) }
    AllThisCard(Modifier.fillMaxWidth()) {
        @Composable fun keys(vararg k: TvKey) = FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) { k.forEach { SubtleButton(it.label, { vm.key(it) }, Modifier.testTag("tecla-${it.name}")) } }
        if (device.favApps.isNotEmpty()) {
            Head("Tus aplicaciones")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                device.favApps.forEach { SubtleButton(appLabel(it), { vm.openApp(it) }, Modifier.testTag("atajo-$it"), icon = AllThisIcons.Play) }
            }
        }
        Head("Más teclas")
        keys(TvKey.Previous, TvKey.Next)
        keys(TvKey.ChannelUp, TvKey.ChannelDown, TvKey.Source, TvKey.Guide, TvKey.Info, TvKey.Search, TvKey.Settings)
        keys(TvKey.Stop, TvKey.Wake, TvKey.Sleep)
        SubtleButton("Mantener pulsado OK", { vm.extras.longPress(TvKey.Ok) }, Modifier.testTag("ok-largo"))
        SubtleButton(if (numbers) "Ocultar números" else "Números", { numbers = !numbers }, Modifier.testTag("ver-numeros"))
        if (numbers) {
            keys(TvKey.Num1, TvKey.Num2, TvKey.Num3)
            keys(TvKey.Num4, TvKey.Num5, TvKey.Num6)
            keys(TvKey.Num7, TvKey.Num8, TvKey.Num9)
            keys(TvKey.Num0)
        }
        Note("Cada marca decide qué teclas atiende. «Apagar pantalla» deja el TV en reposo; si se desconecta de la red, habrá que encenderlo con su mando.", Modifier.padding(top = 4.dp))
    }
}

/** «com.netflix.ninja» → «Netflix»; si no se conoce, la última parte del nombre. */
internal fun appLabel(pkg: String): String = com.allthis.ios.adb.KnownApps.names[pkg] ?: pkg.substringAfterLast('.')

// ---------- Aplicaciones ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AppExtras(vm: DeviceToolsController, x: TvExtrasState, device: TvDevice, pkg: String, user: Boolean) {
    Column {
        val size = x.sizes[pkg]
        val notes = listOfNotNull(
            size?.let { "Ocupa ${SizeFormat.bytes(it.total)} (datos ${SizeFormat.bytes(it.data)}, temporales ${SizeFormat.bytes(it.cache)})" },
            if (pkg in x.running) "en marcha" else null, if (pkg in x.disabled) "desactivada" else null,
        )
        if (notes.isNotEmpty()) Note(notes.joinToString(" · "), Modifier.testTag("datos-$pkg"))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            val fav = pkg in device.favApps
            SubtleButton(if (fav) "Quitar del mando" else "Poner en el mando", { vm.extras.toggleFavApp(device, pkg) }, Modifier.testTag("fav-app-$pkg"), icon = if (fav) AllThisIcons.StarFilled else AllThisIcons.Star)
            SubtleButton("Permisos", { vm.extras.openDetail(pkg) }, Modifier.testTag("permisos-$pkg"))
            SubtleButton("Copiar APK", { vm.extras.extractApk(pkg) }, Modifier.testTag("apk-$pkg"))
            if (user && pkg !in x.disabled) SubtleButton("Desactivar", { vm.extras.askDisable(pkg) }, Modifier.testTag("desactivar-$pkg"))
            if (user) SubtleButton("Borrar datos", { vm.extras.askClearData(pkg) }, Modifier.testTag("borrar-datos-$pkg"), color = AllThisColors.Danger)
        }
        x.detail?.takeIf { it.pkg == pkg }?.let { PermissionList(vm, it) }
    }
}

@Composable
private fun PermissionList(vm: DeviceToolsController, d: AppDetail) {
    Column(Modifier.testTag("lista-permisos")) {
        if (d.permissions.isEmpty()) Note("No tiene permisos que se puedan cambiar.")
        d.permissions.forEach { p ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Note("${p.short}: ${if (p.granted) "dado" else "sin dar"}", Modifier.weight(1f), AllThisColors.Ink)
                SubtleButton(if (p.granted) "Quitar" else "Dar", { vm.extras.askPermission(d.pkg, p) }, Modifier.testTag("permiso-${p.short}"))
            }
        }
        SubtleButton("Cerrar permisos", { vm.extras.closeDetail() })
    }
}

// ---------- Archivos ----------

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.tvFiles(vm: DeviceToolsController, x: TvExtrasState) {
    item("carpeta") {
        var name by remember(x.dir) { mutableStateOf("") }
        var problem by remember(x.dir) { mutableStateOf<String?>(null) }
        AllThisCard(Modifier.fillMaxWidth()) {
            Head("Archivos del TV")
            val own = TvPath.isValid(x.dir)
            ChoiceChips(x.roots + "/", TvPath.root(x.dir) ?: "/", { if (it == TvPath.home) "Memoria del TV" else if (it == "/") "Sistema" else "USB ${it.substringAfterLast('/')}" }, vm.extras::openDir, Modifier.testTag("memorias"))
            Note(x.dir, Modifier.testTag("carpeta-actual"), AllThisColors.Ink)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (TvPath.parent(x.dir) != null) SubtleButton("Subir", vm.extras::up, Modifier.testTag("subir-carpeta"))
                SubtleButton("Actualizar", { vm.extras.openDir(x.dir) }, icon = AllThisIcons.Refresh)
            }
            if (!own) Note("Aquí solo se puede mirar y traer. Android no deja abrir algunas carpetas: salen vacías.", Modifier.testTag("solo-mirar"))
            if (own) AllThisTextField(name, { name = it; problem = null }, "Carpeta nueva", Modifier.fillMaxWidth().testTag("carpeta-nueva"))
            problem?.let { Note(it, color = AllThisColors.Danger) }
            if (own) SubtleButton("Crear carpeta", { problem = vm.extras.makeDir(name); if (problem == null) name = "" }, Modifier.testTag("crear-carpeta"))
        }
    }
    x.picked?.let { p ->
        item("llevar") {
            AllThisCard(Modifier.fillMaxWidth().testTag("llevar-archivo")) {
                Text("Llevar «${p.file.name}»", color = AllThisColors.Ink, fontWeight = FontWeight.SemiBold)
                Note(if (x.dir == p.dir) "Abre la carpeta de destino y elige aquí qué hacer." else "Está en ${p.dir}. Destino: ${x.dir}. Nunca se escribe encima de otro archivo.")
                if (p.file.dir) Note("Es una carpeta: se copia y se compara archivo a archivo, y puede tardar. Hasta ${TvFolders.maxItems} archivos y carpetas.", Modifier.testTag("llevar-carpeta"))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (x.dir != p.dir) {
                        SubtleButton("Copiar aquí", { vm.extras.place(move = false) }, Modifier.testTag("copiar-aqui"))
                        SubtleButton("Mover aquí", { vm.extras.place(move = true) }, Modifier.testTag("mover-aqui"))
                    }
                    SubtleButton("Cancelar", { vm.extras.dropPicked() }, Modifier.testTag("llevar-cancelar"))
                }
            }
        }
    }
    val files = x.files
    if (files != null && files.isEmpty()) item("carpeta-vacia") { Note("La carpeta está vacía, o el TV no deja verla.", Modifier.testTag("carpeta-vacia")) }
    files.orEmpty().forEach { f -> item("archivo-${f.dir}-${f.name}") { FileRow(vm, x.dir, f) } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FileRow(vm: DeviceToolsController, dir: String, f: TvFile) {
    var renaming by remember(f.name) { mutableStateOf(false) }
    val canChange = TvPath.canChange(TvPath.child(dir, f.name))
    AllThisCard(Modifier.fillMaxWidth().testTag("tv-${f.name}"), onClick = if (f.dir) ({ vm.extras.openDir(TvPath.child(dir, f.name)) }) else null) {
        Text(f.name, color = AllThisColors.Ink, fontWeight = FontWeight.SemiBold)
        Note(listOfNotNull(if (f.dir) "Carpeta" else SizeFormat.bytes(f.size), if (f.modified > 0) formatMillis(f.modified * 1000) else null).joinToString(" · "))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (!f.dir) SubtleButton("Traer al iPhone", { vm.extras.download(f) }, Modifier.testTag("traer-${f.name}"), icon = AllThisIcons.Download)
            if (!f.link && (if (f.dir) canChange else TvPath.isValid(TvPath.child(dir, f.name)))) SubtleButton("Copiar o mover", { vm.extras.pick(f) }, Modifier.testTag("llevar-${f.name}"))
            if (canChange) SubtleButton("Renombrar", { renaming = true }, Modifier.testTag("renombrar-${f.name}"))
            if (canChange) SubtleButton("Borrar", { vm.extras.askDelete(f) }, Modifier.testTag("borrar-${f.name}"), color = AllThisColors.Danger)
        }
    }
    if (renaming) {
        var name by remember { mutableStateOf(f.name) }
        var problem by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { renaming = false }, containerColor = AllThisColors.Surface,
            title = { Text("Cambiar el nombre", color = AllThisColors.Ink) },
            text = { Column { AllThisTextField(name, { name = it; problem = null }, "Nombre", Modifier.fillMaxWidth().testTag("nombre-nuevo")); problem?.let { Note(it, color = AllThisColors.Danger) } } },
            confirmButton = { TextButton({ problem = vm.extras.rename(f, name); if (problem == null) renaming = false }, Modifier.testTag("nombre-guardar")) { Text("Guardar", color = AllThisColors.Ink) } },
            dismissButton = { TextButton({ renaming = false }) { Text("Cancelar", color = AllThisColors.Ink) } },
        )
    }
}

// ---------- Grabación ----------

@Composable
internal fun RecordCard(vm: DeviceToolsController, x: TvExtrasState) {
    AllThisCard(Modifier.fillMaxWidth()) {
        Head("Grabar la pantalla del TV")
        Note("Sin sonido. Mientras graba, el mando de AllThis espera: usa el del TV. Lo protegido (Netflix, TV de pago…) sale en negro o no se graba.")
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { listOf(10, 30, 60).forEach { s -> SubtleButton("$s s", { vm.extras.record(s) }, Modifier.testTag("grabar-$s")) } }
        x.video?.let { v ->
            Note("Vídeo de ${SizeFormat.bytes(v.size.toLong())}. Se pierde si sales sin guardarlo.", Modifier.testTag("video-listo"), AllThisColors.Ink)
            SaveButtons({ vm.plus.saveVideo(v) }, null)
            FlowRow { SubtleButton("Compartir", vm.extras::shareVideo, Modifier.testTag("compartir-video"), icon = AllThisIcons.Share); SubtleButton("Descartar", { vm.extras.dropVideo() }) }
        }
    }
}

// ---------- Optimizar mi TV ----------

@Composable
internal fun CompatCard(c: TvCompat, home: String?) {
    AllThisCard(Modifier.fillMaxWidth().testTag("compatibilidad")) {
        Head(c.level.label)
        c.notes.forEach { Note("• $it") }
        home?.let { Note("Pantalla de inicio en uso: $it. Tras cada cambio se comprueba que sigue ahí; si no, se deshace.") }
    }
}

@Composable
internal fun TweaksCard(vm: DeviceToolsController, device: TvDevice, saved: Int) {
    AllThisCard(Modifier.fillMaxWidth()) {
        Head("Rapidez de los menús")
        TvTweak.entries.forEach { t ->
            Text(t.label, color = AllThisColors.Ink, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
            Note(t.effect)
            SubtleButton("Cambiar…", { vm.extras.askTweak(t) }, Modifier.testTag("ajuste-${t.name}"))
        }
        if (saved > 0) PrimaryButton("Dejarlo como estaba", vm.extras::restoreSettings, Modifier.testTag("ajustes-restaurar"))
    }
}

/** Permiso para un cambio concreto. Apagado de entrada. */
@Composable
internal fun AcceptStep(vm: DeviceToolsController, pkg: String, accepted: Boolean) =
    SwitchRow("Acepto este cambio", accepted, { vm.toggleAccepted(pkg) }, Modifier.testTag("aceptar-$pkg"))

// ---------- Equipos ----------

@Composable
internal fun EditDeviceDialog(vm: DeviceToolsController, d: TvDevice, onClose: () -> Unit) {
    var alias by rememberField(d.alias, true)
    var address by rememberField("${d.host}:${d.port}", true)
    ForgetLogin({ address }) { address = "${d.host}:${d.port}" }
    var problem by rememberField<String?>(null)
    AlertDialog(
        onDismissRequest = onClose, containerColor = AllThisColors.Surface,
        title = { Text("Editar equipo", color = AllThisColors.Ink) },
        text = {
            Column {
                AllThisTextField(alias, { alias = it }, "Nombre", Modifier.fillMaxWidth().testTag("editar-nombre"))
                AllThisTextField(address, { address = it; problem = null }, "IP y puerto", Modifier.fillMaxWidth().testTag("editar-ip"))
                problem?.let { Note(it, color = AllThisColors.Danger) }
            }
        },
        confirmButton = { TextButton({ problem = vm.editDevice(d, alias, address); if (problem == null) onClose() }, Modifier.testTag("editar-guardar")) { Text("Guardar", color = AllThisColors.Ink) } },
        dismissButton = { TextButton(onClose) { Text("Cancelar", color = AllThisColors.Ink) } },
    )
}
