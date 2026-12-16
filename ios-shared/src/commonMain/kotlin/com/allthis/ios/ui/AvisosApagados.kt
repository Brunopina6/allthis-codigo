package com.allthis.ios.ui

import androidx.compose.foundation.layout.Column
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
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.AppData
import com.allthis.ios.data.HostEnv
import com.allthis.ios.data.HostInfo
import com.allthis.ios.data.InstallMode
import com.allthis.ios.data.Links
import com.allthis.ios.data.Store
import com.allthis.ios.data.enableReminders

/**
 * En las pantallas donde se eligen avisos: por qué no llegarían y un botón que lo arregla ahí mismo, sin salir ni perder lo escrito. No
 * sale nada si AllThis los tiene encendidos y iOS los deja. Antes solo decía «actívalos en Ajustes».
 */
@Composable
internal fun RemindersOffNote(data: AppData, store: Store, modifier: Modifier = Modifier) {
    val permission by store.notifyPermission.collectAsState()
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var slow by remember { mutableStateOf(false) }
    val info = remember { runCatching { HostEnv.info() }.getOrNull() ?: HostInfo(InstallMode.UNKNOWN) }
    LaunchedEffect(Unit) { store.checkNotifyPermission() }
    val denied = permission?.allowed == false
    // Encendidos pero sin preguntar a iOS: pasa al restaurar una copia en otro iPhone.
    val notAsked = permission != null && permission?.allowed == null
    // Con permiso y sin haberlos apagado a propósito, se encienden solos: no hay nada que pedir.
    if (!denied && !notAsked && (data.remindersOn || "avisos" !in data.featuresOff)) return
    Column(modifier) {
        Text(when {
            denied -> "iOS no deja avisar a AllThis: no te llegará ningún aviso. Se cambia en Ajustes del iPhone › Notificaciones (si usas LiveContainer, en LiveContainer)."
            notAsked -> "Falta el permiso de iOS: hasta que lo des no te llegará ningún aviso." + if (info.notifyFix == false) " ${com.allthis.ios.data.NotifyCheck.FIX_STEPS}" else ""
            else -> "Apagaste los avisos de AllThis: no te llegará ninguno."
        }, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger, modifier = Modifier.testTag("avisos-apagados"))
        error?.takeIf { !denied }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger, modifier = Modifier.testTag("avisos-apagados-error")) }
        if (denied) SubtleButton("Abrir Ajustes del iPhone", { Links.open("app-settings:") }, Modifier.testTag("avisos-ajustes-aqui"), icon = AllThisIcons.Settings)
        else if (!busy || slow) SubtleButton(if (slow || error != null) "Volver a intentarlo" else "Activar los avisos", {
            busy = true; slow = false; error = null
            store.enableReminders(info) { error = it; busy = false; slow = false }
        }, Modifier.testTag("avisos-activar-aqui"), icon = AllThisIcons.Bell)
        if (busy) PermWaiting("avisos", info, slow) { slow = true }
    }
}
