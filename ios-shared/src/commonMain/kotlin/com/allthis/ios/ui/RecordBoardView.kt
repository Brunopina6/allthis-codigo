package com.allthis.ios.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.BoardGroup
import com.allthis.ios.data.Rec
import com.allthis.ios.data.RecordBoard

/** Título de un estado con cuántos hay. [onToggle] null: buscando, todo se enseña abierto y no se pliega. */
@Composable
internal fun BoardHeader(g: BoardGroup, open: Boolean, onToggle: (() -> Unit)?) {
    val fold = if (onToggle == null) Modifier else Modifier.clickable(role = Role.Button, onClickLabel = if (open) "Plegar" else "Desplegar", onClick = onToggle)
        .semantics { stateDescription = if (open) "Desplegado" else "Plegado" }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).then(fold).semantics(mergeDescendants = true) { heading(); contentDescription = "${g.status}, " + if (g.items.size == 1) "1 elemento" else "${g.items.size} elementos" }.heightIn(min = 48.dp).padding(horizontal = 4.dp).testTag("estado-${g.status}"),
        verticalAlignment = Alignment.CenterVertically) {
        Text(g.status, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        Text("${g.items.size}", style = MaterialTheme.typography.titleSmall, color = AllThisColors.InkSoft)
        if (onToggle != null) Icon(if (open) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown, null, tint = AllThisColors.SageDark, modifier = Modifier.padding(start = 6.dp).size(26.dp))
    }
}

/** A qué estado pasa [r]. Se cambia de un toque: la barra de «Deshacer» lo devuelve. */
@Composable
internal fun BoardMoveDialog(r: Rec, onMove: (String) -> Unit, onCancel: () -> Unit) {
    val now = RecordBoard.of(r)
    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = AllThisColors.Surface,
        title = { Text("Estado de «${r.title.ifBlank { "Sin nombre" }}»", color = AllThisColors.Ink, maxLines = 3, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                RecordBoard.statuses(r.kind).forEach { s ->
                    val sel = s == now
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).selectable(sel, role = Role.RadioButton) { if (sel) onCancel() else onMove(s) }.heightIn(min = 48.dp).padding(horizontal = 8.dp).testTag("mover-$s"),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(s, style = MaterialTheme.typography.bodyLarge, color = if (sel) AllThisColors.SageDeep else AllThisColors.Ink, fontWeight = if (sel) FontWeight.Bold else null, modifier = Modifier.weight(1f))
                        if (sel) Icon(AllThisIcons.Check, null, tint = AllThisColors.SageDeep, modifier = Modifier.size(20.dp))
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onCancel) { Text("Cancelar", color = AllThisColors.Ink) } },
    )
}
