package com.allthis.ios.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.AppData
import com.allthis.ios.data.DataSearch
import com.allthis.ios.data.Format
import com.allthis.ios.data.HitAct
import com.allthis.ios.data.HitActions
import com.allthis.ios.data.Store

private fun iconOf(a: HitAct): ImageVector = when (a) {
    HitAct.DONE, HitAct.READY -> AllThisIcons.Check
    HitAct.DATE -> AllThisIcons.Calendar
    HitAct.BOUGHT -> AllThisIcons.Cart
    HitAct.FAV -> AllThisIcons.Star
    HitAct.PIN -> AllThisIcons.Pin
    HitAct.LINK -> AllThisIcons.Copy
    HitAct.DELETE -> AllThisIcons.Delete
}

/** Una acción por línea, con el icono delante: se leen de arriba abajo sin buscar dónde empieza cada una. */
@Composable
private fun ActionLine(text: String, icon: ImageVector, tag: String, color: Color = AllThisColors.Ink, run: () -> Unit) =
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = run).heightIn(min = 48.dp).padding(horizontal = 8.dp, vertical = 6.dp).testTag(tag), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = if (color == AllThisColors.Ink) AllThisColors.SageDark else color, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Text(text, color = color, style = MaterialTheme.typography.bodyLarge)
    }

/**
 * Qué hacer con un resultado del buscador. [data]: lo que se puede ver; si el elemento desaparece o su sección se cierra, el panel se cierra
 * con él. [onOpen]: abrir su pantalla, como al tocar el resultado.
 */
@Composable
internal fun HitPanel(hit: DataSearch.Hit, data: AppData, store: Store, onOpen: () -> Unit, onClose: () -> Unit) {
    val choices = HitActions.of(data, hit.kind, hit.id)
    var dating by remember { mutableStateOf(false) }
    if (choices.isEmpty()) { androidx.compose.runtime.LaunchedEffect(Unit) { onClose() }; return }
    if (dating) {
        val task = data.tasks.filter { it.id == hit.id && !it.done }
        if (task.isEmpty()) { androidx.compose.runtime.LaunchedEffect(Unit) { onClose() }; return }
        TaskDateDialog(task, Format.today(), { day -> onClose(); HitActions.move(store, hit.id, day) }, onClose)
        return
    }
    AlertDialog(
        onDismissRequest = onClose,
        containerColor = AllThisColors.Surface,
        title = { Text(hit.title, color = AllThisColors.Ink, maxLines = 3, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).testTag("acciones")) {
                ActionLine("Abrir", AllThisIcons.Arrow, "accion-abrir") { onClose(); onOpen() }
                choices.forEach { c ->
                    ActionLine(c.text, iconOf(c.act), "accion-${c.act.name}", if (c.act == HitAct.DELETE) AllThisColors.Danger else AllThisColors.Ink) {
                        if (c.act == HitAct.DATE) dating = true else { onClose(); HitActions.run(store, hit.kind, hit.id, c.act) }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClose, Modifier.testTag("accion-cerrar")) { Text("Cerrar", color = AllThisColors.Ink) } },
    )
}
