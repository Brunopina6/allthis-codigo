package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.AccessPlace
import com.allthis.ios.data.AppData
import com.allthis.ios.data.BackgroundRefresh
import com.allthis.ios.data.BgScheduler
import com.allthis.ios.data.Clipboard
import com.allthis.ios.data.Format
import com.allthis.ios.data.HostEnv
import com.allthis.ios.data.HostInfo
import com.allthis.ios.data.InstallMode
import com.allthis.ios.data.Links
import com.allthis.ios.data.PermAction
import com.allthis.ios.data.PermSnapshot
import com.allthis.ios.data.PermState
import com.allthis.ios.data.Permissions
import com.allthis.ios.data.PrivacyCoverLogic
import com.allthis.ios.data.QuickAccesses
import com.allthis.ios.data.ScreenCaptureState
import com.allthis.ios.data.Store
import com.allthis.ios.data.Time
import com.allthis.ios.data.WidgetFeed
import com.allthis.ios.data.WidgetFolder
import com.allthis.ios.data.setLcLaunchUrl
import com.allthis.ios.data.setPrivateScreen
import com.allthis.ios.data.setWidgetFolder
import com.allthis.ios.data.setWidgetOn

// Inicio y ajustes (plan 3.6, 10-dic): accesos rápidos, centro de permisos, pantalla privada, widget y segundo plano.

private fun host(): HostInfo = runCatching { HostEnv.info() }.getOrNull() ?: HostInfo(InstallMode.UNKNOWN)

@Composable
private fun Small(text: String, modifier: Modifier = Modifier, color: androidx.compose.ui.graphics.Color = AllThisColors.InkSoft) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = color, modifier = modifier)

@Composable
private fun Title(text: String) = Text(text, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)

@Composable
private fun Numbered(steps: List<String>, modifier: Modifier = Modifier) {
    Column(modifier) { steps.forEachIndexed { i, s -> Text("${i + 1}. $s", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.padding(top = 4.dp)) } }
}

// ───────────────────────────── Accesos rápidos (Atajos de Apple) ─────────────────────────────

/**
 * Tarjeta «Accesos en el Centro de control, la pantalla de inicio, «Tocar atrás» y Siri» (`atajo-pantalla-inicio`): los enlaces que
 * sirven en este modo (allthis:// instalada directamente; el de lanzamiento de LiveContainer dentro de él), «Crear atajo» y los pasos.
 */
@Composable
fun QuickAccessCard(store: Store) {
    val data by store.data.collectAsState()
    val info = remember { host() }
    var msg by rememberField<String?>(null)
    var place by rememberField<AccessPlace?>(null)
    var pasted by rememberPlain()
    AllThisCard(Modifier.fillMaxWidth().testTag("atajo-pantalla-inicio")) {
        Text("Accesos en el Centro de control, la pantalla de inicio, «Tocar atrás» y Siri", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
        Small(when (info.mode) {
            InstallMode.LIVECONTAINER -> "AllThis va dentro de LiveContainer: los enlaces de abajo son de lanzamiento de LiveContainer y abren AllThis aunque esté cerrada."
            InstallMode.DIRECT -> "AllThis está instalada directamente: los enlaces son allthis:// y abren AllThis sin pasar por otra app."
            InstallMode.UNKNOWN -> "No se ha podido saber cómo está instalada AllThis: los enlaces son allthis://."
        }, Modifier.padding(top = 4.dp).testTag("accesos-modo"))
        Numbered(QuickAccesses.createSteps(info), Modifier.padding(top = 4.dp))
        Row { SubtleButton("Crear atajo", { Links.open(QuickAccesses.CREATE_SHORTCUT) }, Modifier.testTag("accesos-crear-atajo"), icon = AllThisIcons.Add) }
        if (QuickAccesses.suggestPaste(info, data.lcLaunchUrl)) Column(Modifier.padding(top = 6.dp).testTag("accesos-pegar")) {
            Small("Si tienes AllThis en más de un contenedor de LiveContainer, pega aquí su «Copy Launch URL» (en LiveContainer, mantén pulsada AllThis › «Add to Home Screen» › «Copy Launch URL») para que el enlace abra siempre este.")
            AllThisTextField(pasted, { pasted = it.take(2_000) }, "Copy Launch URL de LiveContainer", Modifier.fillMaxWidth().testTag("accesos-pegar-campo"))
            Row { SubtleButton("Guardar", { msg = store.setLcLaunchUrl(pasted) ?: "Guardado: los enlaces de abajo ya lo usan." }, Modifier.testTag("accesos-pegar-guardar"), icon = AllThisIcons.Check) }
        }
        QuickAccesses.all.forEach { a ->
            val link = QuickAccesses.link(a, info, data.lcLaunchUrl)
            Column(Modifier.padding(top = 8.dp).testTag("acceso-rapido-${a.key}")) {
                Text(a.title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
                Small(a.what)
                SelectionContainer { Text(link, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = AllThisColors.Ink, maxLines = 3) }
                Row { SubtleButton("Copiar", { Clipboard.copy(link); msg = "Copiado el enlace de «${a.title}». Pégalo en la acción «Abrir URLs» de tu atajo." }, Modifier.testTag("acceso-copiar-${a.key}"), icon = AllThisIcons.Copy) }
            }
        }
        Text("Dónde ponerlo", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink, modifier = Modifier.padding(top = 8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AccessPlace.entries.take(2).forEach { p -> SubtleButton(p.title, { place = if (place == p) null else p }, Modifier.testTag("acceso-sitio-${p.name.lowercase()}")) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AccessPlace.entries.drop(2).forEach { p -> SubtleButton(p.title, { place = if (place == p) null else p }, Modifier.testTag("acceso-sitio-${p.name.lowercase()}")) }
        }
        place?.let { p -> Numbered(QuickAccesses.placeSteps(p), Modifier.testTag("acceso-pasos")) }
        Small("AllThis no puede poner sus propios controles ni widgets en iOS (son extensiones: dentro de LiveContainer no se cargan y, instalada directamente, cada una gasta un identificador de la cuenta gratuita). Por eso se usa un atajo de Apple.",
            Modifier.padding(top = 6.dp))
        msg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.SageDeep, modifier = Modifier.testTag("accesos-mensaje")) }
    }
}

// ───────────────────────────── Centro de permisos ─────────────────────────────

/** Ajustes › Centro de permisos: el estado real de cada permiso, sin volver a pedir lo ya decidido. */
@Composable
fun PermissionsScreen(data: AppData, store: Store, onBack: () -> Unit, onGuide: () -> Unit = {}) {
    val info = remember { host() }
    var snap by remember { mutableStateOf<PermSnapshot?>(null) }
    // Cada respuesta, junto a su permiso: al final de la lista no se veía.
    var answers by rememberField(emptyMap<String, com.allthis.ios.data.PermAnswer>())
    var asking by rememberField<String?>(null)
    var slow by rememberField(false)
    var round by remember { mutableStateOf(0) }
    LaunchedEffect(round) { Permissions.snapshot { s ->
        snap = s
        // Lo que se contestó antes no vale si en Ajustes se ha cambiado después, ni se espera por lo que ya está decidido.
        val rows = Permissions.rows(s, info).associateBy { it.key }
        answers = answers.filter { (k, a) -> a.state == PermState.UNKNOWN || a.state == rows[k]?.state }
        if (asking != null && rows[asking]?.action != PermAction.REQUEST) { asking = null; slow = false }
    } }
    // Al volver de Ajustes del iPhone se vuelve a mirar (sin preguntar nada).
    androidx.compose.runtime.DisposableEffect(Unit) {
        val stop = com.allthis.ios.data.Biometrics.onForeground { round++ }
        onDispose { stop() }
    }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Permisos y diagnóstico", onBack, icon = AllThisIcons.Lock)
        LazyColumn(Modifier.testTag("permisos-lista"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                AllThisCard(Modifier.fillMaxWidth().testTag("permisos-intro")) {
                    Small("Aquí solo se mira lo que dice iOS: no se vuelve a pedir nada que ya hayas decidido. «Pedir» sale solo si iOS aún no te ha preguntado.")
                    Permissions.notes(info).forEach { Small(it, Modifier.padding(top = 4.dp)) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SubtleButton("Volver a mirar", { round++ }, Modifier.testTag("permisos-refrescar"), icon = AllThisIcons.Refresh)
                        SubtleButton("Abrir Ajustes del iPhone", { Links.open("app-settings:") }, Modifier.testTag("permisos-abrir-ajustes"), icon = AllThisIcons.Settings)
                    }
                }
            }
            val s = snap
            val pending = s?.let { com.allthis.ios.data.PermissionManager.pending(it, info).size } ?: 0
            if (pending > 0) item {
                AllThisCard(Modifier.fillMaxWidth().testTag("permisos-pendientes")) {
                    Text(if (pending == 1) "Falta 1 permiso por decidir" else "Faltan $pending permisos por decidir", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                    Row { SubtleButton("Repasarlos uno a uno", onGuide, Modifier.testTag("permisos-asistente"), icon = AllThisIcons.Check) }
                }
            }
            val off = s?.let { com.allthis.ios.data.PermissionFeatures.off(data, it, info, insist = true).size } ?: 0
            if (off > 0) item {
                AllThisCard(Modifier.fillMaxWidth().testTag("permisos-apagadas")) {
                    Text(if (off == 1) "1 función apagada con el permiso ya dado" else "$off funciones apagadas con el permiso ya dado", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                    Small("iOS las permite, pero en AllThis están apagadas. Enciende abajo las que quieras.")
                }
            }
            if (s == null) item { Small("Leyendo los permisos…", Modifier.testTag("permisos-leyendo")) }
            else Permissions.rows(s, info).let { rows -> items(rows.size) { i ->
                val r = rows[i]
                AllThisCard(Modifier.fillMaxWidth().testTag("permiso-${r.key}")) {
                    Row {
                        Text(r.title, style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
                        Text(r.state.label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.testTag("permiso-estado-${r.key}"),
                            color = when (r.state) { PermState.GRANTED, PermState.NOT_NEEDED -> AllThisColors.SageDeep; PermState.DENIED, PermState.RESTRICTED -> AllThisColors.Danger; else -> AllThisColors.InkSoft })
                    }
                    Small(r.detail, Modifier.padding(top = 2.dp))
                    FeatureLine(r, data, store, info) { m -> answers = if (m == null) answers - r.key else answers + (r.key to com.allthis.ios.data.PermAnswer(PermState.UNKNOWN, m)); round++ }
                    val waiting = asking == r.key
                    when (r.action) {
                        // Con otra petición en marcha no se pide: iOS solo enseña una pregunta cada vez. Si tarda, se puede repetir.
                        PermAction.REQUEST -> if (asking == null || slow) Row { SubtleButton(if (waiting || r.key in answers) "Volver a intentarlo" else "Pedir", {
                            slow = false; asking = r.key; answers = answers - r.key
                            com.allthis.ios.data.PermissionAsk.ask(r.key, store, info) { a, fresh ->
                                snap = fresh; answers = answers + (r.key to a)
                                if (asking == r.key) { asking = null; slow = false }
                            }
                        }, Modifier.testTag("permiso-pedir-${r.key}"), icon = AllThisIcons.Check) }
                        PermAction.OPEN_SETTINGS -> Row { SubtleButton("Abrir Ajustes", { Links.open("app-settings:") }, Modifier.testTag("permiso-ajustes-${r.key}"), icon = AllThisIcons.Settings) }
                        PermAction.NONE -> Unit
                    }
                    if (waiting) PermWaiting(r.key, info, slow) { slow = true }
                    answers[r.key]?.let { PermResult(r.key, it) }
                }
            } }
            if (info.mode == InstallMode.LIVECONTAINER) item {
                AllThisCard(Modifier.fillMaxWidth().testTag("permisos-livecontainer")) {
                    Title("Ajustes de AllThis en LiveContainer")
                    Numbered(Permissions.liveContainerGuide())
                }
            }
        }
    }
}

// ───────────────────────────── Pantalla privada (en Ajustes › Seguridad) ─────────────────────────────

@Composable
fun PrivateScreenRow(data: AppData, store: Store) {
    val captured by ScreenCaptureState.captured.collectAsState()
    SwitchRow("Pantalla privada", data.privateScreen, { store.setPrivateScreen(it) }, Modifier.testTag("pantalla-privada"),
        subtitle = "Tapa AllThis mientras se graba la pantalla o se duplica (AirPlay), también con un diálogo abierto. " + PrivacyCoverLogic.HONEST)
    if (data.privateScreen && captured) Small("Ahora se está grabando o duplicando la pantalla: AllThis está tapada para la grabación.", Modifier.testTag("pantalla-privada-grabando"), AllThisColors.Danger)
}

// ───────────────────────────── Widget con Scriptable ─────────────────────────────

@Composable
fun WidgetScreen(data: AppData, store: Store, onBack: () -> Unit) {
    val info = remember { host() }
    var msg by rememberField<String?>(null)
    val w = data.widget
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Widget en la pantalla de inicio", onBack, icon = AllThisIcons.Home)
        LazyColumn(Modifier.testTag("widget-lista"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                AllThisCard(Modifier.fillMaxWidth().testTag("widget-intro")) {
                    Small("AllThis no puede tener widget propio en iOS (es una extensión: dentro de LiveContainer no se carga y, instalada directamente, gasta un identificador de la cuenta gratuita). Con la app gratuita Scriptable sí: AllThis deja un archivo pequeño en una carpeta que eliges y el widget lo enseña.")
                    Small(WidgetFeed.NEVER, Modifier.padding(top = 4.dp).testTag("widget-nunca"))
                    Small("No se envía nada por internet: el archivo solo está en la carpeta que elijas (si es de iCloud Drive, se sincroniza con tu iCloud).", Modifier.padding(top = 4.dp))
                    SwitchRow("Escribir el archivo del widget", w.on, {
                        store.setWidgetOn(it)
                        // Al apagarlo se deja el archivo neutro en el momento (revisión del 10-dic): el widget deja de enseñar lo último escrito.
                        msg = if (it) null else writeText(WidgetFeed.refresh(store))
                    }, Modifier.testTag("widget-activar"))
                    Small(WidgetFeed.OFF_NOTE, Modifier.padding(top = 2.dp).testTag("widget-apagar-nota"))
                }
            }
            item {
                AllThisCard(Modifier.fillMaxWidth().testTag("widget-carpeta")) {
                    Title("Carpeta")
                    Small(if (w.folderBookmark.isBlank()) "Todavía no has elegido carpeta." else "Carpeta: ${w.folderName}", Modifier.testTag("widget-carpeta-nombre"))
                    if (w.lastWrittenAt > 0) Small("Último archivo: ${Format.date(Format.dayOf(w.lastWrittenAt))} a las ${Time.hhmm(w.lastWrittenAt)}.", Modifier.testTag("widget-ultimo"))
                    if (w.lastError.isNotBlank()) Small(w.lastError, Modifier.testTag("widget-error"), AllThisColors.Danger)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SubtleButton(if (w.folderBookmark.isBlank()) "Elegir carpeta" else "Cambiar carpeta", {
                            WidgetFolder.pick { p, err ->
                                if (p != null) {
                                    val old = WidgetFeed.changeFolder(store, p)
                                    msg = "Carpeta elegida: ${p.name}." + oldFolderText(old) + (if (store.data.value.widget.on) " " + writeText(WidgetFeed.refresh(store, force = true)) else "")
                                }
                                else if (err != null) msg = err
                            }
                        }, Modifier.testTag("widget-elegir"), icon = AllThisIcons.FolderOpen)
                        if (w.on && w.folderBookmark.isNotBlank()) SubtleButton("Actualizar ahora", { msg = writeText(WidgetFeed.refresh(store, force = true)) }, Modifier.testTag("widget-actualizar"), icon = AllThisIcons.Refresh)
                    }
                    if (w.folderBookmark.isNotBlank()) Row { SubtleButton("Olvidar la carpeta", { msg = "Carpeta olvidada." + oldFolderText(WidgetFeed.changeFolder(store, null)) + " AllThis no borra el archivo." }, Modifier.testTag("widget-olvidar"), color = AllThisColors.Danger) }
                    if (info.mode == InstallMode.LIVECONTAINER) Small("En LiveContainer: si el selector no deja elegir la carpeta o no se escribe, activa «Corregir selector de archivos» («Fix File Picker») en los ajustes de AllThis y deja apagado «(Legacy) Fix File Picker».", Modifier.padding(top = 4.dp))
                }
            }
            item {
                AllThisCard(Modifier.fillMaxWidth().testTag("widget-guia")) {
                    Title("Cómo ponerlo")
                    Numbered(WidgetFeed.steps(info))
                    Row { SubtleButton("Copiar el script", { Clipboard.copy(WidgetFeed.script); msg = "Script copiado. Pégalo en un script nuevo de Scriptable." }, Modifier.testTag("widget-copiar-script"), icon = AllThisIcons.Copy) }
                    Small("Si Scriptable no encuentra el archivo, en su app: Ajustes › «File Bookmarks» › «Pick Folder», elige la misma carpeta y llámala «AllThis». El script también la busca ahí.", Modifier.padding(top = 4.dp))
                }
            }
            item {
                AllThisCard(Modifier.fillMaxWidth().testTag("widget-vista")) {
                    Title("Lo que verá el widget ahora")
                    val b = remember(data) { WidgetFeed.build(data, Format.nowLocal(), info) }
                    SelectionContainer { Text(b.text, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = AllThisColors.Ink, modifier = Modifier.testTag("widget-json")) }
                }
            }
            msg?.let { m -> item { Text(m, style = MaterialTheme.typography.bodySmall, color = AllThisColors.SageDeep, modifier = Modifier.testTag("widget-mensaje")) } }
        }
    }
}

/** Qué ha pasado con el archivo de la carpeta anterior al cambiarla u olvidarla. */
private fun oldFolderText(cleared: Boolean?): String = when (cleared) {
    true -> " El archivo de la carpeta anterior se ha dejado vacío (sin tareas ni cuentas atrás)."
    false -> " No se pudo vaciar el archivo de la carpeta anterior: bórralo tú en Archivos si no quieres que se vea."
    null -> ""
}

private fun writeText(code: String): String = when (code) {
    "escrito" -> "Archivo del widget escrito."
    "vaciado" -> "Widget apagado: el archivo se ha dejado vacío (sin tareas ni cuentas atrás)."
    "igual" -> "El archivo ya estaba al día."
    "apagado" -> "El widget está apagado."
    "sin-carpeta" -> "Elige antes una carpeta."
    else -> "No se pudo escribir el archivo."
}

// ───────────────────────────── Segundo plano (Diagnóstico) ─────────────────────────────

@Composable
fun BackgroundRefreshCard(data: AppData) {
    val info = remember { host() }
    AllThisCard(Modifier.fillMaxWidth().testTag("diagnostico-segundo-plano")) {
        Title("Tareas en segundo plano")
        Small(BackgroundRefresh.status(info, data.bgRefresh, BgScheduler.registered(), BgScheduler.reason()), Modifier.testTag("segundo-plano-estado"))
        Small("Qué hace cuando iOS le da un rato: lee los buzones de Recordatorios y, cuando terminan, vuelve a calcular los avisos y pone al día el widget. Con el iPhone bloqueado no hace nada: tus datos están cifrados hasta que lo desbloqueas. La copia automática se hará aquí cuando exista; mientras, si toca copia, queda programado el aviso «Toca hacer una copia».",
            Modifier.padding(top = 4.dp))
    }
}
