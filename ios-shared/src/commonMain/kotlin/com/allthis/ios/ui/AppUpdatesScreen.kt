package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.Screen
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.ios.data.*
import kotlinx.coroutines.launch

/** «Versiones de AllThis»: instalada, publicada, novedades y descarga comprobada. La instalación la hace otra app. */
@Composable
fun AppUpdatesScreen(data: AppData, store: Store, onBack: () -> Unit, go: (Screen) -> Unit) {
    val info = remember { runCatching { HostEnv.info() }.getOrNull() ?: HostInfo(InstallMode.UNKNOWN) }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    val found = AppUpdates.available(data, info.appVersion)
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Versiones de AllThis", onBack, icon = AllThisIcons.Download)
        LazyColumn(Modifier.testTag("versiones-lista"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Text(if (info.appVersion.isBlank()) "Versión instalada: no se ha podido leer" else "Tienes la ${info.appVersion}",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink, modifier = Modifier.testTag("version-instalada"))
                    if (found == null && data.updateFound != null && info.appVersion.isNotBlank()) Body("No hay ninguna posterior.")
                    SubtleButton(if (busy) "Buscando…" else "Buscar ahora", {
                        if (!busy) { busy = true; scope.launch {
                            try {
                                msg = when (AppUpdates.check(store, manual = true)) {
                                    UpdateCheck.NEW -> null
                                    UpdateCheck.UP_TO_DATE -> "Comprobado ahora mismo: no hay ninguna posterior."
                                    UpdateCheck.TOO_SOON -> "Acabas de comprobarlo. Espera un minuto."
                                    else -> "No se ha podido consultar. Revisa la conexión y prueba más tarde."
                                }
                            } finally { busy = false }
                        } }
                    }, Modifier.testTag("buscar-version"))
                    msg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.testTag("version-mensaje")) }
                    SwitchRow("Buscar sola", data.updateAuto, store::setUpdateAuto, Modifier.testTag("version-sola"),
                        subtitle = "Una vez al día como mucho, al abrir AllThis. Consulta GitHub sin enviar datos tuyos.")
                }
            }
            item { SubtleButton("Licencias de lo que usa AllThis", { go(Screen.Licenses) }, Modifier.testTag("ir-licencias")) }
            if (found != null) item {
                AllThisCard(Modifier.fillMaxWidth().testTag("version-nueva")) {
                    Text("AllThis ${found.version}", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
                    Body("Publicada el ${Format.date(found.date)} · ${GitHub.size(found.size)}")
                    if (found.notes.isNotBlank()) Text(found.notes, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.testTag("version-novedades"))
                    val job = AppUpdates.job(found)
                    val ready = AppUpdates.ready(data, found)
                    when {
                        ready != null -> {
                            Text("Descargada y comprobada: es el archivo publicado.", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.SageDark, modifier = Modifier.testTag("version-lista"))
                            Body(AppUpdates.howTo(info.mode))
                            PrimaryButton("Abrir con el instalador", { Device.share(ready.path) }, Modifier.fillMaxWidth().testTag("version-instalar"), icon = AllThisIcons.Share)
                        }
                        job != null && (!job.finished || job.state == DownloadJob.State.FAILED || job.state == DownloadJob.State.MISMATCH) -> JobCard(job)
                    }
                    if (ready == null && job?.finished != false) {
                        if (found.sha256.isNotBlank()) PrimaryButton("Actualizar ahora", { msg = AppUpdates.download(store, found) }, Modifier.fillMaxWidth().padding(vertical = 8.dp).testTag("version-actualizar"), icon = AllThisIcons.Download)
                        else Body("No tiene huella publicada, así que AllThis no la descarga. Puedes verla en la página oficial.")
                        Body("AllThis la descarga y la comprueba. iOS no deja que se instale sola: el último paso lo haces tú.")
                    }
                    SubtleButton("Hacer una copia antes", { go(Screen.AutoBackup) }, Modifier.testTag("version-copia"))
                    SubtleButton("Ver la página oficial", { Links.open(found.page) }, Modifier.testTag("version-pagina"))
                    if (data.updateSkipped != found.version) SubtleButton("Dejar pasar esta versión", { store.skipUpdate(found.version) }, Modifier.testTag("version-saltar"))
                }
            }
        }
    }
}

@Composable
private fun Body(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
