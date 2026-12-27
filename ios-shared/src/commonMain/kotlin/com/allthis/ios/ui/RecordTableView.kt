package com.allthis.ios.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.Rec
import com.allthis.ios.data.RecordTable
import com.allthis.ios.data.TableColumn
import com.allthis.ios.data.TableOrder

/** Las columnas crecen con la letra, hasta un tope: con la letra muy grande el texto baja de línea. */
@Composable private fun wide(base: Dp): Dp = base * LocalDensity.current.fontScale.coerceIn(1f, 1.5f)
@Composable private fun Modifier.column(c: TableColumn): Modifier = width(wide(if (c.id == RecordTable.NAME) 124.dp else if (c.end) 96.dp else 116.dp)).padding(horizontal = 6.dp)

/** El nombre se queda quieto; lo demás se desliza a los lados, todas las filas a la vez ([across]). */
@Composable
private fun Line(columns: List<TableColumn>, across: ScrollState, modifier: Modifier, cell: @Composable RowScope.(TableColumn) -> Unit) = Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    cell(columns.first())
    Row(Modifier.weight(1f).horizontalScroll(across), verticalAlignment = Alignment.CenterVertically) { columns.drop(1).forEach { cell(it) } }
}

/** Los títulos: tocar uno ordena por esa columna. */
@Composable
internal fun TableHeader(columns: List<TableColumn>, order: TableOrder?, across: ScrollState, onOrder: (String) -> Unit) = Line(columns, across, Modifier.testTag("tabla-titulos")) { c ->
    val on = order?.column == c.id
    Row(Modifier.clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button, onClickLabel = "Ordenar") { onOrder(c.id) }
        .semantics(mergeDescendants = true) { contentDescription = "Ordenar por ${c.label}"; if (on) stateDescription = if (order!!.down) "De mayor a menor" else "De menor a mayor" }
        .heightIn(min = 48.dp).column(c).testTag("tabla-orden-${c.id}"), verticalAlignment = Alignment.CenterVertically) {
        Text(c.label, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = if (on) AllThisColors.SageDeep else AllThisColors.InkSoft, maxLines = 3, overflow = TextOverflow.Ellipsis,
            textAlign = if (c.end) TextAlign.End else TextAlign.Start, modifier = Modifier.weight(1f).clearAndSetSemantics {})
        if (on) Icon(if (order!!.down) Icons.Outlined.KeyboardArrowDown else Icons.Outlined.KeyboardArrowUp, null, tint = AllThisColors.SageDeep, modifier = Modifier.size(18.dp))
    }
}

/** Un registro. Tocarlo abre su ficha: aquí no se cambia nada. */
@Composable
internal fun TableRow(r: Rec, columns: List<TableColumn>, across: ScrollState, onOpen: () -> Unit) =
    Line(columns, across, Modifier.clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button, onClickLabel = "Abrir", onClick = onOpen).semantics(mergeDescendants = true) { contentDescription = RecordTable.spoken(r, columns) }.heightIn(min = 48.dp).testTag("tabla-fila-${r.id}")) { c ->
        Text(c.cell(r), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = if (c.id == RecordTable.NAME) FontWeight.SemiBold else null), color = if (r.done) AllThisColors.InkMuted else AllThisColors.Ink, maxLines = 3, overflow = TextOverflow.Ellipsis,
            textAlign = if (c.end) TextAlign.End else TextAlign.Start, modifier = Modifier.column(c).padding(vertical = 6.dp).clearAndSetSemantics {})
    }
