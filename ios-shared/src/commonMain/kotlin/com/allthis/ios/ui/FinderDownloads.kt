package com.allthis.ios.ui

import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.ThemeState
import com.allthis.ios.data.AppData
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.Device
import com.allthis.ios.data.DownloadJob
import com.allthis.ios.data.DownloadQueue
import com.allthis.ios.data.FinderDownload
import com.allthis.ios.data.GitHub
import com.allthis.ios.data.askNotify
import com.allthis.ios.data.SafeName
import com.allthis.ios.data.Store
import com.allthis.ios.data.Sums
import com.allthis.ios.data.fetch
import com.allthis.ios.data.Net

/** Límites de tamaño que se pueden elegir (MB). */
internal val downloadLimits = listOf(500, 1024, 2048, 4096)

private fun mb(n: Int) = if (n >= 1024) "${n / 1024} GB" else "$n MB"

/** Ajustes de File Finder: límite de descarga y avisos de versión nueva. */
@Composable
internal fun FinderSettings(data: AppData, store: Store) {
    AllThisCard(Modifier.fillMaxWidth().testTag("ajustes-finder")) {
        SwitchRow("Avisarme de versiones nuevas", data.finderNotify, { on ->
            if (on) store.askNotify() // el aviso necesita permiso; si no lo hay, la novedad se ve aquí igualmente
            store.update { it.copy(finderNotify = on) }
        }, Modifier.testTag("avisos-version"), subtitle = "De tus favoritos. Al abrir AllThis (como mucho cada 6 h) consulta GitHub y avisa; también sale en el resumen diario.")
        Text("Límite por descarga", style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkSoft)
        ChoiceChips(downloadLimits, data.finderMaxMb.takeIf { it in downloadLimits } ?: 2048, { mb(it) }, { v -> store.update { it.copy(finderMaxMb = v) } }, Modifier.testTag("limite"))
    }
}

/** Descarga un archivo de una versión: busca la huella publicada (campo «digest» o archivo de sumas) y lo pone en la cola. */
internal suspend fun startDownload(store: Store, repo: String, release: GitHub.Release, asset: GitHub.Asset): String {
    DownloadQueue.refusal(asset, store.data.value.finderMaxMb)?.let { return it }
    var expected = Sums.fromDigest(asset.digest)
    if (expected == null) {
        val sums = release.assets.filter { it !== asset && Sums.isSumsFile(it.name) && it.size in 1..1_048_576 }
        for (s in sums) {
            val text = Net.fetch(s.url) ?: continue
            expected = Sums.publishedFor(asset.name, Sums.parse(text), s.name)
            if (expected != null) break
        }
    }
    return DownloadQueue.enqueue(store, repo, release.tag, asset, expected)
        ?: if (expected != null) "En la cola. Se comprobará con el SHA-256 publicado." else "En la cola. No hay SHA-256 publicado: se calculará, sin verificar."
}

@Composable
internal fun JobCard(j: DownloadJob) {
    AllThisCard(Modifier.fillMaxWidth().testTag("descarga-en-cola")) {
        Text(j.name, color = AllThisColors.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text("${j.repo} · ${j.tag} · ${j.state.label}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("estado-descarga"))
        if (j.state == DownloadJob.State.RUNNING) {
            val p = if (j.total > 0) (j.received.toFloat() / j.total).coerceIn(0f, 1f) else null
            if (p != null) LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth(), color = ThemeState.current.accent)
            else LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = ThemeState.current.accent)
            Text("${GitHub.size(j.received)}${if (j.total > 0) " de ${GitHub.size(j.total)}" else ""}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
        }
        if (j.state == DownloadJob.State.VERIFYING) LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = ThemeState.current.accent)
        j.message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = if (j.state == DownloadJob.State.MISMATCH || j.state == DownloadJob.State.FAILED) AllThisColors.Danger else AllThisColors.InkSoft, modifier = Modifier.testTag("mensaje-descarga")) }
        if (!j.finished && j.state != DownloadJob.State.VERIFYING) SubtleButton("Cancelar", { DownloadQueue.cancel(j) }, Modifier.testTag("cancelar-descarga"), color = AllThisColors.Danger)
    }
}

/** Cola y descargas guardadas. Abrir = hoja de iOS (compartir, «Guardar en Archivos»…); AllThis nunca ejecuta nada. */
internal fun LazyListScope.downloadItems(data: AppData, store: Store, onTrash: (FinderDownload) -> Unit) {
    val jobs = DownloadQueue.jobs.toList()
    if (jobs.isNotEmpty() || data.finderDownloads.isNotEmpty()) item {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Descargas", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
            if (jobs.any { it.finished }) SubtleButton("Limpiar lista", { DownloadQueue.clearFinished() })
        }
    }
    items(jobs.filter { it.state != DownloadJob.State.DONE }, key = { "job-" + it.id }) { JobCard(it) }
    items(data.finderDownloads, key = { "dl-" + it.id }) { d ->
        val present = AppDisk.exists(AppDisk.documents() + "/" + d.path)
        AllThisCard(Modifier.fillMaxWidth().testTag("descarga")) {
            Text(d.name, color = AllThisColors.Ink, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("${d.repo} · ${d.tag} · ${GitHub.size(d.size)}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            Text(when (d.verified) { true -> "SHA-256 verificado con el publicado"; else -> "Sin SHA-256 publicado (calculado, sin verificar)" },
                style = MaterialTheme.typography.bodySmall, color = if (d.verified == true) AllThisColors.SageDark else AllThisColors.InkMuted)
            if (SafeName.misleading(d.name)) Text("Ojo: doble extensión engañosa.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger)
            if (!present) Text("El archivo ya no está (¿en la papelera de CleanThis?).", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (present) SubtleButton("Compartir o abrir con…", { Device.share(d.path) }, Modifier.testTag("compartir-descarga"), icon = AllThisIcons.Share)
                SubtleButton("A la papelera", { onTrash(d) }, Modifier.testTag("papelera-descarga"), color = AllThisColors.Danger, icon = AllThisIcons.Delete)
            }
        }
    }
    if (data.finderDownloads.isNotEmpty()) item {
        Text("Se guardan en la carpeta de AllThis. AllThis no abre ni instala nada: «Compartir o abrir con…» muestra la hoja de iOS para guardarlo en Archivos o pasarlo a otra app.",
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
    }
}

@Composable
internal fun NewVersionBadge(tag: String) {
    Column { Text("Nueva: $tag", color = ThemeState.current.accent, style = MaterialTheme.typography.labelMedium, modifier = Modifier.testTag("nueva-version")) }
}
