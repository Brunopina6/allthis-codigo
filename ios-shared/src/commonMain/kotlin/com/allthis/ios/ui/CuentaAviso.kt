package com.allthis.ios.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.AppData
import com.allthis.ios.data.CountdownEvent
import com.allthis.ios.data.CountdownNotice
import com.allthis.ios.data.Format
import com.allthis.ios.data.Notifier
import com.allthis.ios.data.ReminderTick
import com.allthis.ios.data.Store

/** En una cuenta atrás guardada: si iOS tiene de verdad su próximo aviso y, si lo ha perdido, programarlo otra vez. */
@Composable
internal fun CountdownNoticeLine(event: CountdownEvent, data: AppData, store: Store) {
    val permission by store.notifyPermission.collectAsState()
    var pending by remember { mutableStateOf<Set<String>?>(null) }
    var asked by remember { mutableStateOf(false) }
    var round by remember { mutableStateOf(0) }
    LaunchedEffect(round, data.remindersOn, permission) { Notifier.pendingIds { pending = it; asked = true } }
    if (!asked) return
    val (ok, text) = CountdownNotice.status(data, event, Format.nowLocal(), permission?.allowed, pending)
    Column(Modifier.padding(top = 8.dp)) {
        Text(text, style = MaterialTheme.typography.bodySmall, color = if (ok) AllThisColors.SageDeep else AllThisColors.Danger, modifier = Modifier.testTag("cuenta-aviso-estado"))
        if (!ok && data.remindersOn && permission?.allowed == true && CountdownNotice.next(data, event, Format.nowLocal()) != null)
            SubtleButton("Volver a programar", { ReminderTick.runChecked(store.data.value, Format.nowLocal()) { _, _, _ -> round++ } }, Modifier.testTag("cuenta-aviso-programar"), icon = AllThisIcons.Refresh)
    }
}
