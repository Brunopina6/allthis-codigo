package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.HostInfo
import com.allthis.ios.data.PermAnswer
import com.allthis.ios.data.PermissionAsk
import kotlinx.coroutines.delay

/** Mientras iOS no contesta: que se está esperando y, si tarda, qué puede pasar. [onSlow] deja volver a intentarlo. */
@Composable
internal fun PermWaiting(key: String, info: HostInfo, slow: Boolean, onSlow: () -> Unit) {
    LaunchedEffect(key) { delay(PermissionAsk.SLOW_MS); onSlow() }
    Column(Modifier.padding(top = 4.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CircularProgressIndicator(Modifier.size(16.dp), color = AllThisColors.Sage, strokeWidth = 2.dp)
            Text("Esperando a iOS…", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("permiso-esperando-$key"))
        }
        if (slow) Text(PermissionAsk.slow(key, info), style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger, modifier = Modifier.padding(top = 4.dp).testTag("permiso-tarda-$key"))
    }
}

/** Lo que ha pasado al pedir un permiso, al lado de su botón. */
@Composable
internal fun PermResult(key: String, answer: PermAnswer) = Text(answer.text, style = MaterialTheme.typography.bodySmall,
    color = if (answer.ok) AllThisColors.SageDeep else AllThisColors.Danger,
    modifier = Modifier.padding(top = 4.dp).testTag("permiso-resultado-$key").semantics { liveRegion = LiveRegionMode.Polite })
