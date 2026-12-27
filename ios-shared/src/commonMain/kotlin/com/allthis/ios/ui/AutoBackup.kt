package com.allthis.ios.ui

import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.component.formatBytes
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.AndroidImportException
import com.allthis.ios.data.AppData
import com.allthis.ios.data.AutoBackupKeys
import com.allthis.ios.data.AutoBackupPolicy
import com.allthis.ios.data.AutoBackupRunner
import com.allthis.ios.data.BackupFolder
import com.allthis.ios.data.BackupPassword
import com.allthis.ios.data.BackupTarget
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.BlockRestore
import com.allthis.ios.data.DriveSync
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.FolderEntry
import com.allthis.ios.data.Format
import com.allthis.ios.data.GoogleDrive
import com.allthis.ios.data.HostEnv
import com.allthis.ios.data.Incoming
import com.allthis.ios.data.InstallMode
import com.allthis.ios.data.OpenedBackup
import com.allthis.ios.data.Store
import com.allthis.ios.data.Time
import com.allthis.ios.data.setAutoBackup
import com.allthis.ios.data.markBackupVerified
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Ajustes › Copia de seguridad › «Copia automática» (10-dic, plan 3.4). Frecuencia, contraseña en el Llavero, carpeta elegida con N
 * versiones, Google Drive (si está configurado) y restaurar por bloques. Todo lo que pasa se explica aquí: nada se hace a escondidas.
 */
@Composable
fun AutoBackupScreen(data: AppData, store: Store, onBack: () -> Unit, drive: DriveSync = remember { DriveSync.shared() }) {
    val scope = rememberOpenScope()
    val cards = rememberSaveableStateHolder()
    val run by AutoBackupRunner.status.collectAsState()
    // Lo que no está en AppData (Llavero, carpeta y estado local) se vuelve a leer al cambiar [refresh].
    var refresh by remember { mutableIntStateOf(0) }
    val hasKey = remember(refresh) { AutoBackupKeys.has() }
    val folder = remember(refresh) { runCatching { BackupFolder.chosenName() }.getOrNull() }
    val state = remember(refresh, run.running) { AutoBackupRunner.state() }
    val host = remember { runCatching { HostEnv.info() }.getOrNull() }
    var message by rememberField<String?>(null)
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var keyError by remember { mutableStateOf<String?>(null) }
    var changingKey by remember { mutableStateOf(false) }
    val s = data.autoBackup

    androidx.compose.foundation.layout.Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Copia automática", onBack, icon = AllThisIcons.Backup)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                AllThisCard(Modifier.fillMaxWidth().testTag("auto-intro")) {
                    Text("Al abrir AllThis (o al volver a ella), si toca, se hace una copia cifrada con tu contraseña: siempre en este iPhone y, si eliges una carpeta, " +
                        "también allí (iCloud Drive, «En mi iPhone»…), conservando las últimas versiones. Se escribe por bloques: no hay tope de 150 MB.",
                        style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                    Spacer(Modifier.height(6.dp))
                    Text(when (host?.mode) {
                        InstallMode.LIVECONTAINER -> "Dentro de LiveContainer, AllThis solo funciona mientras está abierta: la copia se hace al abrirla, no a una hora fija. " +
                            "Abre AllThis siempre en el mismo contenedor de LiveContainer (la contraseña y la carpeta son de cada contenedor)."
                        InstallMode.DIRECT -> "Instalada directamente, la copia también se hace al abrir AllThis o volver a ella. Esta versión no usa tareas en segundo plano: " +
                            "iOS no garantiza la hora y el plan lo descarta. Si quieres una hora fija, crea en Atajos una automatización «Hora del día» que abra allthis://copia."
                        else -> "La copia se hace al abrir AllThis o volver a ella; iOS no deja hacerla con la app cerrada."
                    }, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.testTag("auto-modo"))
                }
            }
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Text("Cada cuánto", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                    ChoiceChips(AutoBackupPolicy.dayChoices, s.days, AutoBackupPolicy::label, { d -> store.setAutoBackup { it.copy(days = d) } }, Modifier.testTag("auto-frecuencia"))
                    if (s.days > 0 && !hasKey) Text("Falta la contraseña: sin ella no se hace ninguna copia.", color = AllThisColors.Danger,
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("auto-falta-clave"))
                }
            }
            // Contraseña en el Llavero (solo este iPhone; no va a iCloud ni a las copias).
            item {
                AllThisCard(Modifier.fillMaxWidth().testTag("auto-clave-tarjeta")) {
                    Text("Contraseña de la copia", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                    if (hasKey && !changingKey) {
                        Text("Guardada en el Llavero de este iPhone. Sin ella nadie puede abrir las copias, tampoco AllThis: apúntala en un lugar seguro.",
                            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("auto-clave-guardada"))
                        FlowRow {
                            SubtleButton("Cambiar", { changingKey = true }, Modifier.testTag("auto-cambiar-clave"))
                            SubtleButton("Olvidar", {
                                AutoBackupKeys.forget(); refresh++
                                message = "Contraseña olvidada en este iPhone. Las copias ya hechas siguen abriéndose con ella."
                            }, Modifier.testTag("auto-olvidar-clave"), color = AllThisColors.Danger)
                        }
                    } else {
                        Text("Puede ser la misma que la de la copia de Android. Se guarda en el Llavero de este iPhone y se confirma con Face ID.",
                            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        AllThisTextField(password, { password = it; keyError = null }, "Contraseña", Modifier.fillMaxWidth().testTag("auto-clave"), password = true,
                            isError = keyError != null, supporting = keyError ?: "Al menos ${BackupPassword.MIN_LENGTH} caracteres.")
                        AllThisTextField(confirm, { confirm = it; keyError = null }, "Repite la contraseña", Modifier.fillMaxWidth().testTag("auto-clave2"), password = true)
                        PrimaryButton("Guardar en el Llavero", {
                            BackupPassword.problem(password, confirm)?.let { keyError = it; return@PrimaryButton }
                            val pw = password
                            fun store() {
                                val err = AutoBackupKeys.save(pw)
                                if (err != null) keyError = err else { password = ""; confirm = ""; changingKey = false; refresh++; message = "Contraseña guardada en el Llavero." }
                            }
                            // Activar la copia con una contraseña guardada pide Face ID o el código (si el iPhone tiene).
                            if (Biometrics.kind() == null) store() else Biometrics.authenticate("Guardar la contraseña de la copia") { ok -> if (ok) store() else keyError = "No se ha guardado nada." }
                        }, Modifier.fillMaxWidth().testTag("auto-guardar-clave"), icon = AllThisIcons.Key)
                        if (changingKey) SubtleButton("Cancelar", { changingKey = false; password = ""; confirm = "" }, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
            // Carpeta elegida una vez.
            item {
                AllThisCard(Modifier.fillMaxWidth().testTag("auto-carpeta")) {
                    Text("Carpeta de las copias", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                    Text(if (folder != null) "Carpeta: «$folder»." else "Sin carpeta: la copia se queda solo en este iPhone (Documents/Copias). Elige una carpeta para tenerla fuera de AllThis.",
                        color = AllThisColors.Ink, modifier = Modifier.testTag("auto-carpeta-nombre"))
                    if (host?.mode == InstallMode.LIVECONTAINER) Text("En LiveContainer: deja apagado «(Legacy) Fix File Picker» en los ajustes de AllThis; con él encendido el selector da una copia temporal y no la carpeta.",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.testTag("auto-carpeta-lc"))
                    FlowRow {
                        SubtleButton(if (folder == null) "Elegir carpeta" else "Cambiar carpeta", {
                            BackupFolder.pick { name, err -> refresh++; message = err ?: name?.let { "Carpeta elegida: «$it». Las copias se guardarán ahí." } }
                        }, Modifier.testTag("auto-carpeta-elegir"), icon = AllThisIcons.FolderOpen)
                        if (folder != null) SubtleButton("Olvidar carpeta", { BackupFolder.forget(); refresh++; message = "Carpeta olvidada. Las copias que hay en ella no se tocan." },
                            Modifier.testTag("auto-carpeta-olvidar"))
                    }
                    SwitchRow("Copiar también a la carpeta", s.folderOn, { on -> store.setAutoBackup { it.copy(folderOn = on) } }, Modifier.testTag("auto-carpeta-on"))
                    Text("Días con copia que se conservan en la carpeta", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                    ChoiceChips(AutoBackupPolicy.keepChoices, s.keep, { "$it" }, { k -> store.setAutoBackup { it.copy(keep = k) } }, Modifier.testTag("auto-conservar"))
                    Text("De cada día se queda la copia más nueva, hasta ${s.keep} día${if (s.keep == 1) "" else "s"} distinto${if (s.keep == 1) "" else "s"}: hacer varias copias el mismo día " +
                        "(con el botón o con un atajo) no se come las de días anteriores. Las demás van a la papelera de iOS, nunca se borran; si ese sitio no tiene papelera, " +
                        "se quedan y se dice. En iCloud Drive, la papelera («Eliminado recientemente») ocupa espacio 30 días. Solo se tocan los archivos «AllThis-iPhone-fecha.allthis».",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.testTag("auto-conservar-ayuda"))
                }
            }
            // Estado y «Hacer copia ahora».
            item {
                AllThisCard(Modifier.fillMaxWidth().testTag("auto-estado-tarjeta")) {
                    Text("Última copia", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                    Text(if (state.lastAt <= 0) "Todavía no se ha hecho ninguna copia automática en este iPhone."
                        else "${Format.date(Format.dayOf(state.lastAt))} ${Time.hhmm(state.lastAt)} · ${formatBytes(state.lastBytes)} · ${state.lastFiles} archivo${if (state.lastFiles == 1) "" else "s"}" +
                            (if (state.lastFolderAt == state.lastAt) " · también en la carpeta" else ""),
                        color = AllThisColors.Ink, modifier = Modifier.testTag("auto-estado"))
                    if (state.lastCode.isNotBlank() && state.lastCode != "ok") Text("Último intento: " + AutoBackupPolicy.message(state.lastCode),
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger, modifier = Modifier.testTag("auto-ultimo-fallo"))
                    if (state.trashFailed > 0) Text(if (state.trashFailed == 1) "1 copia antigua no se pudo mandar a la papelera y se conserva: bórrala tú si quieres."
                        else "${state.trashFailed} copias antiguas no se pudieron mandar a la papelera y se conservan: bórralas tú si quieres.",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    if (run.running) Text(run.step, color = AllThisColors.SageDark, modifier = Modifier.testTag("auto-en-marcha"))
                    if (run.last.isNotBlank()) Text(run.last, color = AllThisColors.Ink, modifier = Modifier.testTag("auto-resultado"))
                    PrimaryButton(if (run.running) "Haciendo la copia…" else "Hacer copia ahora", {
                        if (run.running) return@PrimaryButton
                        guarded(data, "Hacer la copia", { message = it }) {
                            val snapshot = store.data.value
                            val at = Store.now()
                            scope.launch {
                                val o = AutoBackupRunner.runNow(snapshot, BackupTarget.ALL, force = true, now = at)
                                AutoBackupRunner.apply(store, o, drive)
                                refresh++
                            }
                        }
                    }, Modifier.fillMaxWidth().testTag("auto-ahora"), icon = AllThisIcons.Backup)
                }
            }
            item { DriveAutoCard(data, store, drive, onMessage = { message = it }) }
            message?.let { m -> item { AllThisCard(Modifier.fillMaxWidth().testTag("auto-mensaje")) { Text(m, color = AllThisColors.Ink) } } }
            card(cards, "restaurar") { BlockRestoreCard(store, folder, refresh) }
        }
    }
}

/** Google Drive dentro de la copia automática: estado, versiones, «Volver a conectar» y subir la copia de este iPhone. */
@Composable
private fun DriveAutoCard(data: AppData, store: Store, drive: DriveSync, onMessage: (String) -> Unit) {
    var tick by remember { mutableIntStateOf(0) }
    val st = remember(tick) { drive.state }
    val connected = remember(tick) { drive.connected }
    val s = data.autoBackup
    AllThisCard(Modifier.fillMaxWidth().testTag("auto-drive")) {
        Text("Google Drive", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
        if (!drive.configured) {
            Text("Todavía no está activo: falta el ID de cliente de Google para iPhone (lo crea la propietaria en Google Cloud). Cuando exista, aquí se podrá " +
                "conectar y subir cada copia por trozos. Mientras, elige una carpeta de iCloud Drive o comparte la copia desde Ajustes.",
                style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("auto-drive-inactivo"))
            return@AllThisCard
        }
        Text("Se envía solo el archivo cifrado (Google no puede leerlo) a la carpeta privada de AllThis en tu Drive.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        when {
            !connected && st.reconnect -> {
                Text("Google retiró el permiso o caducó.", color = AllThisColors.Danger, modifier = Modifier.testTag("auto-drive-caducado"))
                PrimaryButton("Volver a conectar", { drive.connect { err -> tick++; onMessage(err ?: "Conectado de nuevo con Google Drive.") } }, Modifier.fillMaxWidth().testTag("auto-drive-reconectar"))
            }
            !connected -> PrimaryButton("Conectar con Google", { drive.connect { err -> tick++; onMessage(err ?: "Conectado con Google Drive.") } }, Modifier.fillMaxWidth().testTag("auto-drive-conectar"))
            else -> {
                Text("Conectado" + (if (st.email.isNotBlank()) " como ${st.email}" else "") + "." +
                    (if (st.lastUploadAt > 0) " Última subida: ${Format.date(Format.dayOf(st.lastUploadAt))} ${Time.hhmm(st.lastUploadAt)}." else ""),
                    color = AllThisColors.Ink, modifier = Modifier.testTag("auto-drive-estado"))
                st.pending?.let { p -> Text("Hay una subida a medias (${formatBytes(p.total)}): se sigue al abrir AllThis.", style = MaterialTheme.typography.bodySmall,
                    color = AllThisColors.InkSoft, modifier = Modifier.testTag("auto-drive-pendiente")) }
                SwitchRow("Subir cada copia automática", s.driveAuto, { on -> store.setAutoBackup { it.copy(driveAuto = on) } }, Modifier.testTag("auto-drive-auto"))
                SwitchRow("Solo con Wi-Fi", s.driveWifiOnly, { on -> store.setAutoBackup { it.copy(driveWifiOnly = on) } }, Modifier.testTag("auto-drive-wifi"))
                Text("Copias del iPhone que se conservan en Drive (las de Android no se tocan)", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                ChoiceChips(AutoBackupPolicy.keepChoices, s.driveKeep, { "$it" }, { k -> store.setAutoBackup { it.copy(driveKeep = k) } }, Modifier.testTag("auto-drive-conservar"))
                SubtleButton("Subir la copia de este iPhone ahora", {
                    guarded(data, "Subir la copia", onMessage) { AutoBackupRunner.uploadDrive(store, drive) { err -> tick++; onMessage(err ?: "Copia subida a Google Drive.") } }
                }, Modifier.fillMaxWidth().testTag("auto-drive-subir"), icon = AllThisIcons.Upload)
                SubtleButton("Desconectar de Google", { drive.disconnect(); tick++ }, Modifier.fillMaxWidth().testTag("auto-drive-desconectar"))
            }
        }
    }
}

/**
 * Restaurar una copia por bloques: de la carpeta elegida, la última de este iPhone o un archivo de Archivos (también lo que llega
 * desde otra app: [presetPath]). Se comprueba entera antes de tocar nada y solo se añade lo que falta.
 */
@Composable
internal fun BlockRestoreCard(store: Store, folder: String?, refresh: Int, presetPath: String? = null, presetName: String? = null, onDone: (message: String, path: String?, whole: Boolean) -> Unit = { _, _, _ -> }) {
    // Lo empezado acaba aunque se bloquee la app. La contraseña y la copia ya abierta (datos en claro) no se conservan: se vuelve a pedir.
    val scope = rememberOpenScope()
    val here = LocalScreenHere.current
    val shown = remember { booleanArrayOf(true) }
    var source by rememberField(presetPath?.let { it to (presetName ?: it.substringAfterLast('/')) })
    var copies by remember { mutableStateOf<List<FolderEntry>?>(null) }
    var password by remember { mutableStateOf("") }
    var error by rememberField<String?>(null)
    var busy by rememberField<String?>(null)
    var opened by remember { mutableStateOf<BlockRestore.Opened?>(null) }
    var result by rememberField<String?>(null)
    LaunchedEffect(folder, refresh) { copies = null }
    // Revisión del 10-dic: el ZIP en claro de la copia abierta (y la copia traída de la carpeta o de Drive) no se queda en tmp/ si se
    // sale de la pantalla sin pulsar «Añadir» ni «Cancelar». Al entrar se barre lo que quedara de otras veces (la app se cerró…).
    DisposableEffect(Unit) {
        // Al volver de un bloqueo no se barre la que se está trayendo o se acaba de traer.
        if (presetPath == null && busy == null && source?.first?.let(::isFetchedTemp) != true) BlockRestore.sweepTemp()
        onDispose {
            shown[0] = false
            // Si se está abriendo o añadiendo, lo cierra esa tarea al terminar (no se cancela a medias).
            if (busy != "abrir" && busy != "restaurar") BlockRestore.close(opened)
            source?.first?.let { if (isFetchedTemp(it) && busy != "abrir") { runCatching { com.allthis.ios.data.AppDisk.delete(it) }; if (busy == null) source = null } }
        }
    }
    AllThisCard(Modifier.fillMaxWidth().testTag("restaurar-bloques")) {
        Text("Restaurar una copia", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
        Text("Para copias grandes: se abre por bloques, se comprueba entera y solo se añade lo que falta. No se borra nada.",
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        result?.let { Text(it, color = AllThisColors.Ink, modifier = Modifier.testTag("restaurar-resultado")) }
        val o = opened
        val src = source
        when {
            o != null -> {
                Text(BlockRestore.summary(o), color = AllThisColors.Ink, modifier = Modifier.testTag("restaurar-resumen"))
                Text("La copia se ha abierto bien y está entera. Si solo querías comprobarla, pulsa «Cancelar».", style = MaterialTheme.typography.bodySmall, color = AllThisColors.SageDark)
                PrimaryButton(if (busy == "restaurar") "Añadiendo…" else "Añadir a este iPhone", {
                    if (busy != null) return@PrimaryButton
                    busy = "restaurar"; val from = src?.first
                    scope.launch {
                        // saveFiles no se cancela a medias: si se sale de la pantalla, los datos se juntan igual y el ZIP se borra.
                        val msg = try {
                            when (o) {
                                is BlockRestore.Opened.IPhone -> { val saved = BlockRestore.saveFiles(o); BlockRestore.restore(store, o, saved) }
                                is BlockRestore.Opened.Other -> when (val b = o.backup) { is OpenedBackup.Android -> store.importAndroid(b.result); is OpenedBackup.IPhone -> store.restoreIPhone(b.json) }
                            }
                        } finally { BlockRestore.close(o) }
                        busy = null; opened = null; source = null; result = msg; onDone(msg, from, store.lastImportWhole)
                    }
                }, Modifier.fillMaxWidth().testTag("restaurar-confirmar"))
                SubtleButton("Cancelar", { if (busy != null) return@SubtleButton; BlockRestore.close(o); opened = null; source = null }, modifier = Modifier.fillMaxWidth().testTag("restaurar-cancelar"))
            }
            // Se bloqueó mientras se añadía: sigue, y aquí sale lo que diga.
            busy == "restaurar" -> Text("Añadiendo la copia…", color = AllThisColors.InkSoft, modifier = Modifier.testTag("restaurar-siguiendo"))
            busy == "traer" -> Text("Trayendo la copia…", color = AllThisColors.InkSoft, modifier = Modifier.testTag("restaurar-trayendo"))
            src != null -> {
                Text("Copia: «${src.second}»", color = AllThisColors.Ink, modifier = Modifier.testTag("restaurar-origen"))
                AllThisTextField(password, { password = it; error = null }, "Contraseña de la copia", Modifier.fillMaxWidth().testTag("restaurar-clave"), password = true,
                    isError = error != null, supporting = error)
                PrimaryButton(if (busy == "abrir") "Abriendo la copia por bloques…" else "Abrir la copia", {
                    if (busy != null || password.isEmpty()) return@PrimaryButton
                    val pw = password
                    busy = "abrir"
                    scope.launch {
                        val r = try { Result.success(BlockRestore.open(src.first, pw)) } catch (e: AndroidImportException) { Result.failure(e) } catch (e: Throwable) { Result.failure(AndroidImportException("No se pudo leer la copia.")) }
                        // Lo que se trajo de la carpeta o de Drive a tmp/ era una copia temporal: ya no hace falta.
                        // Con la contraseña mal escrita se queda, para volver a probar.
                        if (isFetchedTemp(src.first) && (r.isSuccess || !shown[0])) runCatching { com.allthis.ios.data.AppDisk.delete(src.first) }
                        // Se salió de la pantalla mientras se abría: la copia abierta no se usará, y su ZIP en claro se borra ya.
                        busy = null
                        if (!shown[0]) { r.getOrNull()?.let(BlockRestore::close); if (isFetchedTemp(src.first)) source = null; error = r.exceptionOrNull()?.message ?: "La copia se cerró mientras se abría, por seguridad. Vuelve a abrirla."; return@launch }
                        r.onSuccess { opened = it; password = ""; store.markBackupVerifiedIfIPhone(it) }.onFailure { error = it.message }
                    }
                }, Modifier.fillMaxWidth().testTag("restaurar-abrir"))
                SubtleButton("Elegir otra", { if (busy != null) return@SubtleButton; if (isFetchedTemp(src.first)) runCatching { com.allthis.ios.data.AppDisk.delete(src.first) }; source = null; password = ""; error = null }, modifier = Modifier.fillMaxWidth())
            }
            else -> {
                val latest = AutoBackupRunner.internalPath()
                if (remember(refresh) { com.allthis.ios.data.AppDisk.exists(latest) }) SubtleButton("La última copia de este iPhone", { source = latest to "Última copia automática" },
                    Modifier.fillMaxWidth().testTag("restaurar-interna"))
                if (folder != null) SubtleButton(if (busy == "lista") "Buscando…" else "De la carpeta «$folder»", {
                    if (busy != null) return@SubtleButton
                    busy = "lista"
                    scope.launch {
                        val l = withContext(Dispatchers.Default) { BackupFolder.list() }
                        busy = null
                        copies = l.entries?.filter { AutoBackupPolicy.NAME.matches(it.name) || it.name.endsWith(".allthis") }?.sortedByDescending { it.name }
                        error = l.problem
                    }
                }, Modifier.fillMaxWidth().testTag("restaurar-carpeta"))
                copies?.let { l ->
                    if (l.isEmpty()) Text("No hay copias en la carpeta.", color = AllThisColors.InkSoft)
                    l.take(30).forEach { f ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(GoogleDrive.DriveFile("", f.name, f.size, "").label, color = AllThisColors.Ink)
                                Text(formatBytes(f.size), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                            }
                            SubtleButton("Elegir", {
                                if (busy != null) return@SubtleButton
                                busy = "traer"
                                scope.launch {
                                    val dest = "${com.allthis.ios.data.AppDisk.temp()}/carpeta-${Store.now()}.allthis"
                                    val err = withContext(Dispatchers.Default) { BackupFolder.fetch(f.name, dest) }
                                    busy = null
                                    if (err != null) error = err else if (here?.open != false) source = dest to f.name else runCatching { com.allthis.ios.data.AppDisk.delete(dest) }
                                }
                            }, Modifier.testTag("restaurar-elegir-${f.name}"))
                        }
                    }
                }
                SubtleButton("Elegir un archivo .allthis", {
                    FileIo.pickAny { paths -> paths.firstOrNull()?.let { source = it to it.substringAfterLast('/') } }
                }, Modifier.fillMaxWidth().testTag("restaurar-archivo"), icon = AllThisIcons.Files)
                error?.let { Text(it, color = AllThisColors.Danger, style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
}

/** Copia traída a tmp/ solo para restaurarla (de la carpeta elegida o de Drive). Va cifrada; se borra al abrirla o al salir. */
private fun isFetchedTemp(path: String): Boolean {
    val t = com.allthis.ios.data.AppDisk.temp() + "/"
    return path.startsWith(t + "carpeta-") || path.startsWith(t + "drive-")
}

private fun Store.markBackupVerifiedIfIPhone(o: BlockRestore.Opened) {
    // Una copia del iPhone que se abre bien con su contraseña ya está comprobada (como en «Importar copia»).
    if (o is BlockRestore.Opened.IPhone || (o as? BlockRestore.Opened.Other)?.backup is OpenedBackup.IPhone) markBackupVerified()
}

/** `allthis://copia` desde un atajo: Face ID si hay bloqueo, la copia y qué ha pasado. */
@Composable
fun IncomingBackupScreen(item: Incoming.Backup, data: AppData, store: Store, go: (com.allthis.ios.Screen) -> Unit, onBack: () -> Unit) {
    val scope = rememberOpenScope()
    val run by AutoBackupRunner.status.collectAsState()
    var outcome by rememberField<String?>(null, false, item)
    // Una vez por enlace: al volver de un bloqueo no se hace otra copia.
    var asked by rememberField(false, false, item)
    LaunchedEffect(item) {
        if (asked) return@LaunchedEffect
        asked = true
        guarded(data, "Hacer la copia", { outcome = it }) {
            val snapshot = store.data.value
            val at = Store.now()
            scope.launch {
                val o = AutoBackupRunner.runNow(snapshot, item.target, item.force, at)
                AutoBackupRunner.apply(store, o)
                outcome = AutoBackupRunner.describe(o)
            }
        }
    }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Copia desde un atajo", onBack, icon = AllThisIcons.Backup)
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            AllThisCard(Modifier.fillMaxWidth().testTag("copia-atajo")) {
                Text(when (item.target) { BackupTarget.ALL -> "Copia automática"; BackupTarget.FOLDER -> "Copia a la carpeta"; BackupTarget.DRIVE -> "Copia a Google Drive" } +
                    if (item.force) " (forzada)" else " (solo si toca)", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                Text(outcome ?: run.step.ifBlank { "Preparando…" }, color = AllThisColors.Ink, modifier = Modifier.testTag("copia-atajo-resultado"))
            }
            SubtleButton("Ver la copia automática ›", { onBack(); go(com.allthis.ios.Screen.AutoBackup) }, Modifier.testTag("copia-atajo-ajustes"))
        }
    }
}

