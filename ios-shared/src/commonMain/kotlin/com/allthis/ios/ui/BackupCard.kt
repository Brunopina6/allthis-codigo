package com.allthis.ios.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.AndroidImport
import com.allthis.ios.data.AndroidImportException
import com.allthis.ios.data.AppData
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.BackupPassword
import com.allthis.ios.data.BackupReminder
import com.allthis.ios.data.BackupSummary
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.Format
import com.allthis.ios.data.IPhoneBackup
import com.allthis.ios.data.OpenedBackup
import com.allthis.ios.data.PlainExport
import com.allthis.ios.data.SecureStreamReader
import com.allthis.ios.data.Store
import com.allthis.ios.data.markBackupVerified
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/**
 * Copia de seguridad del iPhone (revisión de copias y seguridad, 8-dic):
 * - «Exportar copia cifrada»: copia completa (datos y archivos, sin la bóveda) cifrada con una contraseña de recuperación de 10
 *   caracteres o más, en el formato `ALLTHIS1` de Android ([IPhoneBackup]). Se comparte con la hoja de iOS.
 * - «Exportar sin cifrar (JSON)»: solo si se pide, tras un aviso.
 * - «Importar copia»: .allthis del iPhone o de Android (con contraseña) y el JSON de antes; se ve qué trae y solo se añade al confirmar.
 * - «Deshacer la última restauración» (con confirmación) y el recordatorio de copia.
 * Los estados de la pantalla solo se cambian desde la corrutina de la pantalla; el cifrado va en Dispatchers.Default.
 */
@Composable
fun BackupCard(data: AppData, store: Store, onMessage: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    var askPlain by remember { mutableStateOf(false) }
    // Importar: bytes cifrados a la espera de la contraseña, o la copia ya abierta a la espera de confirmar.
    var locked by remember { mutableStateOf<ByteArray?>(null) }
    var openPassword by remember { mutableStateOf("") }
    var openError by remember { mutableStateOf<String?>(null) }
    var opened by remember { mutableStateOf<OpenedBackup?>(null) }
    var askUndo by remember { mutableStateOf(false) }
    // Se vuelve a mirar con cada cambio de datos: así aparece también tras traer la copia de Android desde la tarjeta de abajo
    // (antes se miraba una sola vez al abrir Ajustes y «Deshacer la última restauración» no salía hasta salir y volver).
    val canUndo = remember(data) { store.canUndoRestore() }

    AllThisCard(Modifier.fillMaxWidth().testTag("copia")) {
        Text(
            "Guarda todo (datos, notas de voz, escaneos, documentos y fotos) en un archivo cifrado con tu contraseña de recuperación " +
                "y guárdalo fuera del iPhone (iCloud Drive, ordenador…). Al importar solo se añade lo que falta: nunca se borra nada. " +
                "La bóveda no va en esta copia: tiene la suya, cifrada con contraseña, en Documentos › Bóveda.",
            style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft,
        )
        Spacer(Modifier.height(6.dp))
        Text(BackupReminder.status(data, Store.now()), style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.testTag("copia-estado"))
        // 9-dic: para comprobar una copia, «Importar copia», abrirla con su contraseña y «Cancelar» (no se añade nada).
        Text(com.allthis.ios.data.VaultBackup.generalVerified(data) ?: "Para comprobar una copia sin tocar nada: «Importar copia», ábrela con su contraseña y pulsa «Cancelar».",
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("copia-comprobada"))
        Spacer(Modifier.height(10.dp))
        AllThisTextField(password, { password = it; error = null }, "Contraseña de la copia", Modifier.fillMaxWidth().testTag("copia-clave"), password = true,
            isError = error != null, supporting = error ?: "Al menos ${BackupPassword.MIN_LENGTH} caracteres (puede ser la misma que en Android). Sin ella nadie puede abrir la copia, tampoco AllThis.")
        AllThisTextField(confirm, { confirm = it; error = null }, "Repite la contraseña", Modifier.fillMaxWidth().testTag("copia-clave2"), password = true)
        Spacer(Modifier.height(8.dp))
        PrimaryButton(if (busy == "cifrar") "Cifrando la copia…" else "Exportar copia cifrada", {
            if (busy != null) return@PrimaryButton
            BackupPassword.problem(password, confirm)?.let { error = it; return@PrimaryButton }
            guarded(data, "Exportar la copia", onMessage) {
                busy = "cifrar"
                val pw = password
                val snapshot = store.data.value
                val at = Store.now()
                scope.launch {
                    val r = withContext(Dispatchers.Default) { runCatching { IPhoneBackup.encrypt(snapshot, pw, at, FileIo::readBytes) } }
                    busy = null
                    r.onSuccess { e ->
                        FileIo.shareBytes(e.bytes, e.name)
                        store.markBackup(at)
                        password = ""; confirm = ""
                        onMessage(e.message)
                    }.onFailure { onMessage("No se pudo preparar la copia. Comprueba el espacio libre.") }
                }
            }
        }, Modifier.fillMaxWidth().testTag("exportar"), icon = AllThisIcons.Share)
        Spacer(Modifier.height(4.dp))
        if (!askPlain) SubtleButton("Exportar sin cifrar (JSON)", { askPlain = true }, modifier = Modifier.fillMaxWidth().testTag("exportar-json"))
        else {
            Text(
                "Sin cifrar, cualquiera que tenga el archivo puede leer tus notas, finanzas, salud, documentos y listas IPTV. " +
                    "Además no lleva los archivos (notas de voz, escaneos, fotos), así que no cuenta como copia hecha. Úsalo solo si sabes dónde lo guardas.",
                color = AllThisColors.Danger, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("aviso-json"),
            )
            SubtleButton("Sí, exportar sin cifrar", {
                askPlain = false
                guarded(data, "Exportar sin cifrar", onMessage) {
                    // 11-dic (hoja de ruta 0.14, punto 6): no cuenta como copia hecha (no lleva archivos ni la bóveda), y su archivo
                    // temporal se borra al cerrar la hoja de compartir.
                    try {
                        BackupFiles.share(PlainExport.fileName(Format.today().toString()), store.exportJson())
                        onMessage(PlainExport.message)
                    } catch (e: Exception) { onMessage("No se pudo preparar la copia. Comprueba el espacio libre.") }
                }
            }, modifier = Modifier.fillMaxWidth().testTag("exportar-json-si"), color = AllThisColors.Danger)
            SubtleButton("Cancelar", { askPlain = false }, modifier = Modifier.fillMaxWidth())
        }

        Spacer(Modifier.height(10.dp))
        val o = opened
        val l = locked
        when {
            o != null -> {
                val what = when (o) {
                    is OpenedBackup.Android -> "Copia de Android: ${o.result.summary}."
                    is OpenedBackup.IPhone -> {
                        val d = runCatching { lenient.decodeFromString(AppData.serializer(), o.json) }.getOrNull()
                        "Copia del iPhone" + (if (o.createdAt > 0) " del ${Format.date(Format.dayOf(o.createdAt))}" else "") +
                            ": ${d?.let { BackupSummary.of(it, o.files.size) } ?: "datos"}." +
                            (if (o.skipped > 0) " ${o.skipped} archivo${if (o.skipped == 1) "" else "s"} no entraron en la copia." else "")
                    }
                }
                Text(what, color = AllThisColors.Ink, modifier = Modifier.testTag("importar-resumen"))
                Text("Se añade lo que falta y los ajustes que aquí siguen como vienen de fábrica. No se borra nada.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                if (o is OpenedBackup.IPhone) Text("La copia se ha abierto bien y está entera. Si solo querías comprobarla, pulsa «Cancelar»: no se añade nada.",
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.SageDark, modifier = Modifier.testTag("copia-comprobada-ok"))
                PrimaryButton("Añadir a este iPhone", {
                    onMessage(when (o) { is OpenedBackup.Android -> store.importAndroid(o.result); is OpenedBackup.IPhone -> store.restoreIPhone(o.json, o.files) })
                    opened = null
                }, Modifier.fillMaxWidth().testTag("importar-confirmar"))
                SubtleButton("Cancelar", { opened = null }, modifier = Modifier.fillMaxWidth())
            }
            l != null -> {
                AllThisTextField(openPassword, { openPassword = it; openError = null }, "Contraseña de la copia", Modifier.fillMaxWidth().testTag("importar-clave"),
                    password = true, isError = openError != null, supporting = openError)
                PrimaryButton(if (busy == "abrir") "Abriendo la copia…" else "Abrir la copia", {
                    if (busy != null || openPassword.isEmpty()) return@PrimaryButton
                    val pw = openPassword
                    busy = "abrir"
                    scope.launch {
                        val r = withContext(Dispatchers.Default) {
                            try { Result.success(AndroidImport.open(l, pw)) }
                            catch (e: AndroidImportException) { Result.failure(e) }
                            catch (e: Throwable) { Result.failure(AndroidImportException("No se pudo leer la copia.")) }
                        }
                        busy = null
                        // 9-dic: una copia del iPhone que se abre bien ya está comprobada (contraseña y huellas de todo lo que lleva),
                        // aunque luego se cancele: se anota la fecha.
                        r.onSuccess { opened = it; locked = null; openPassword = ""; if (it is OpenedBackup.IPhone) store.markBackupVerified() }.onFailure { openError = it.message }
                    }
                }, Modifier.fillMaxWidth().testTag("importar-abrir"))
                SubtleButton("Elegir otro archivo", { locked = null; openPassword = ""; openError = null }, modifier = Modifier.fillMaxWidth())
            }
            else -> SubtleButton("Importar copia", {
                BackupFiles.pickBytes { b ->
                    when {
                        b == null -> Unit
                        SecureStreamReader.isAllThis(b) -> { locked = b; openError = null }
                        else -> {
                            val text = b.decodeToString().trimStart('﻿', ' ', '\n', '\r', '\t')
                            if (text.startsWith("{") && IPhoneBackup.looksLikeJson(text)) opened = OpenedBackup.IPhone(text)
                            else onMessage("Ese archivo no es una copia de AllThis. No se ha cambiado nada.")
                        }
                    }
                }
            }, modifier = Modifier.fillMaxWidth().testTag("importar"))
        }

        if (canUndo) {
            if (!askUndo) SubtleButton("Deshacer la última restauración", { askUndo = true }, modifier = Modifier.fillMaxWidth().testTag("deshacer-restauracion"), icon = AllThisIcons.Undo)
            else {
                Text("Vuelves a los datos de justo antes de restaurar. Lo que hayas cambiado después de restaurar también se pierde. La bóveda no cambia.",
                    color = AllThisColors.Danger, style = MaterialTheme.typography.bodySmall)
                SubtleButton("Sí, deshacer", {
                    askUndo = false
                    // Cambia todos los datos de golpe: con algo protegido, Face ID antes.
                    val protectedData = data.lockOn || data.lockedNodes.isNotEmpty()
                    if (!protectedData || com.allthis.ios.data.Biometrics.kind() == null) onMessage(store.undoRestore())
                    else com.allthis.ios.data.Biometrics.authenticate("Deshacer la última restauración") { ok -> if (ok) onMessage(store.undoRestore()) }
                },
                    modifier = Modifier.fillMaxWidth().testTag("deshacer-si"), color = AllThisColors.Danger)
                SubtleButton("Cancelar", { askUndo = false }, modifier = Modifier.fillMaxWidth())
            }
        }

        Spacer(Modifier.height(8.dp))
        Text("Recordarme hacer copia", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
        Spacer(Modifier.height(4.dp))
        ChoiceChips(BackupReminder.choices, data.backupRemindDays, BackupReminder::label, store::setBackupRemindDays, Modifier.testTag("copia-recordar"))
        Text(
            "iOS no deja hacer copias con la app cerrada: AllThis te lo recuerda en el Inicio y, con los avisos activados, con una notificación.",
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted,
        )
    }
}

private val lenient = Json { ignoreUnknownKeys = true }

/**
 * Con el bloqueo de la app o secciones protegidas, sacar los datos del iPhone pide antes Face ID o el código: si no, cualquiera con
 * el móvil desbloqueado podría exportarlo todo (también lo protegido) con una contraseña suya. Android no lo pide; en el iPhone sí.
 */
internal fun guarded(data: AppData, reason: String, onMessage: (String) -> Unit, action: () -> Unit) {
    // Sin código en el iPhone no hay con qué comprobarlo (y el bloqueo tampoco funciona): no se impide hacer la copia.
    if (!data.lockOn && data.lockedNodes.isEmpty() || com.allthis.ios.data.Biometrics.kind() == null) return action()
    com.allthis.ios.data.Biometrics.authenticate(reason) { ok -> if (ok) action() else onMessage("No se ha exportado nada.") }
}
