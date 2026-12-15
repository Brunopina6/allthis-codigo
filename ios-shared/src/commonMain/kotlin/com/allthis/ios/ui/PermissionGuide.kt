package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.HostEnv
import com.allthis.ios.data.HostInfo
import com.allthis.ios.data.InstallMode
import com.allthis.ios.data.Links
import com.allthis.ios.data.PermSnapshot
import com.allthis.ios.data.PermState
import com.allthis.ios.data.PermissionManager
import com.allthis.ios.data.Permissions
import com.allthis.ios.data.Store
import com.allthis.ios.data.finishPermissionGuide

/**
 * Asistente de permisos: uno cada vez, con para qué sirve, y la pregunta de iOS solo al pulsar «Continuar». Al final, el estado real de
 * todos. Se puede dejar para luego y repetir desde el Centro de permisos.
 */
@Composable
fun PermissionGuideScreen(store: Store, onBack: () -> Unit) {
    val info = remember { runCatching { HostEnv.info() }.getOrNull() ?: HostInfo(InstallMode.UNKNOWN) }
    var snap by remember { mutableStateOf<PermSnapshot?>(null) }
    var round by remember { mutableStateOf(0) }
    var skipped by remember { mutableStateOf(emptySet<String>()) }
    var total by remember { mutableStateOf(0) }
    var asking by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(round) { Permissions.snapshot { s -> if (snap == null) total = PermissionManager.pending(s, info).size; snap = s } }
    DisposableEffect(Unit) { val stop = Biometrics.onForeground { round++ }; onDispose { stop() } }
    val finish = { store.finishPermissionGuide(); onBack() }
    OverrideGuideBack(finish)
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Preparar AllThis", finish, icon = AllThisIcons.Lock)
        val s = snap ?: return@Column
        val left = PermissionManager.pending(s, info).filter { it.key !in skipped }
        val now = left.firstOrNull()
        LazyColumn(Modifier.testTag("asistente-lista"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (now != null) {
                item {
                    Text("Elige qué puede usar AllThis en este iPhone. Nada es obligatorio y puedes cambiarlo cuando quieras.",
                        style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                }
                item {
                    AllThisCard(Modifier.fillMaxWidth().testTag("asistente-${now.key}")) {
                        Text("${(total - left.size + 1).coerceAtLeast(1)} de ${total.coerceAtLeast(left.size)}", style = MaterialTheme.typography.labelLarge,
                            color = AllThisColors.SageDeep, modifier = Modifier.testTag("asistente-cuenta"))
                        Text(now.title, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Heading,
                            modifier = Modifier.padding(top = 4.dp))
                        Text(now.detail, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.padding(top = 6.dp, bottom = 14.dp))
                        PrimaryButton("Continuar", {
                            asking = true; msg = null
                            PermissionManager.request(now.key, store, info, turnOn = true) { m ->
                                asking = false; msg = m
                                // Si iOS no llega a decidir (sin respuesta o con un error), se pasa al siguiente: nunca en bucle.
                                skipped = skipped + now.key; round++
                            }
                        }, Modifier.fillMaxWidth().testTag("asistente-continuar"), enabled = !asking)
                        SubtleButton("Ahora no", { msg = null; skipped = skipped + now.key }, Modifier.testTag("asistente-saltar"))
                    }
                }
            } else {
                item {
                    AllThisCard(Modifier.fillMaxWidth().testTag("asistente-final")) {
                        Text("Así queda AllThis", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Heading)
                        Text("Es lo que dice iOS ahora mismo.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(bottom = 8.dp))
                        Permissions.rows(s, info).filter { it.key in PermissionManager.order }.forEach { r ->
                            Row(Modifier.padding(vertical = 5.dp)) {
                                Text(r.title, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
                                Text(r.state.label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.testTag("asistente-estado-${r.key}"),
                                    color = when (r.state) { PermState.GRANTED -> AllThisColors.SageDeep; PermState.DENIED, PermState.RESTRICTED -> AllThisColors.Danger; else -> AllThisColors.InkSoft })
                            }
                        }
                        if (PermissionManager.denied(s, info).isNotEmpty())
                            SubtleButton("Cambiar los denegados en Ajustes", { Links.open("app-settings:") }, Modifier.testTag("asistente-ajustes"), icon = AllThisIcons.Settings)
                        s.biometrics?.let {
                            Text("Para bloquear AllThis con $it: Ajustes › Seguridad. iOS lo preguntará al activarlo.", style = MaterialTheme.typography.bodySmall,
                                color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 6.dp, bottom = 10.dp))
                        }
                        PrimaryButton("Terminar", finish, Modifier.fillMaxWidth().testTag("asistente-terminar"), icon = AllThisIcons.Check)
                    }
                }
            }
            msg?.let { m -> item { Text(m, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("asistente-mensaje")) } }
        }
    }
}

/** El gesto de volver también cuenta como visto: no reaparece en cada apertura. */
@Composable
private fun OverrideGuideBack(finish: () -> Unit) = com.allthis.ios.OverrideBack(onBack = finish)
