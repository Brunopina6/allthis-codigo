package com.allthis.ios.ui

import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.Store
import com.allthis.ios.data.DeletedItems
import com.allthis.ios.data.TrashedItem
import com.allthis.ios.data.UndoCenter
import com.allthis.ios.data.purgeAllTrashed
import com.allthis.ios.data.purgeTrashed
import com.allthis.ios.data.restoreTrashed
import com.allthis.ios.data.undo

/**
 * Barra «Nota borrada · Deshacer» (9-dic): sale abajo unos [UndoCenter.SECONDS] segundos tras borrar algo, o hasta cerrarla si es de
 * las que se quedan. Lo borrado ya está en «Eliminados recientemente»; deshacer lo devuelve a su sitio. VoiceOver la lee al aparecer.
 */
@Composable
internal fun UndoBar(notice: UndoCenter.Notice, store: Store, modifier: Modifier = Modifier) {
    if (!notice.sticky) LaunchedEffect(notice.seq) {
        kotlinx.coroutines.delay(UndoCenter.SECONDS * 1000L)
        if (UndoCenter.notice.value?.seq == notice.seq) UndoCenter.dismiss()
    }
    AllThisCard(modifier.fillMaxWidth().testTag("barra-deshacer").semantics { liveRegion = LiveRegionMode.Polite }, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
        val undo = notice.undo
        if (notice.sticky && undo != null) {
            Text(notice.text, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.testTag("barra-deshacer-texto"))
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                SubtleButton("Deshacer", { store.undo(undo) }, Modifier.heightIn(min = 48.dp).testTag("deshacer"), icon = AllThisIcons.Undo)
                SubtleButton("Cerrar", { UndoCenter.dismiss() }, Modifier.heightIn(min = 48.dp).testTag("deshacer-cerrar"))
            }
        } else Row(verticalAlignment = Alignment.CenterVertically) {
            Text(notice.text, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.weight(1f).testTag("barra-deshacer-texto"))
            if (undo != null) SubtleButton("Deshacer", { store.undo(undo) }, Modifier.testTag("deshacer"), icon = AllThisIcons.Undo)
            else SubtleButton("Cerrar", { UndoCenter.dismiss() }, Modifier.testTag("deshacer-cerrar"))
        }
    }
}

/**
 * Ajustes › Eliminados recientemente: qué era, de qué sección y cuándo se borró, con «Recuperar» o «Borrar definitivamente»
 * (con confirmación). Nunca se vacía sola. Lo de secciones protegidas y cerradas no se ve hasta abrirlas; los registros de salud
 * no enseñan su título. Distinta de la papelera de CleanThis (archivos).
 *
 * [visible]: los datos ya sin lo protegido y cerrado ([NodeLock.mask]); [all]: todos (para contar lo oculto).
 */
@Composable
fun TrashScreen(visible: AppData, all: AppData, store: Store, locked: Set<String>, onBack: () -> Unit) {
    var purging by remember { mutableStateOf<TrashedItem?>(null) }
    var purgingAll by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val now = Store.now()
    val items = visible.trash.sortedByDescending { it.at }
    val hidden = all.trash.size - visible.trash.size
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Eliminados recientemente", onBack, icon = AllThisIcons.Delete)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Text("Lo que borras (notas, tareas, movimientos, productos, fichas, citas y cuentas atrás) queda aquí hasta que lo borres " +
                    "definitivamente. Nunca se vacía sola. La bóveda y los documentos con archivo tienen su propio borrado.",
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            }
            message?.let { m -> item { Text(m, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.testTag("papelera-mensaje")) } }
            if (hidden > 0) item {
                AllThisCard(Modifier.fillMaxWidth().testTag("papelera-protegidas"), onClick = {
                    Biometrics.authenticate("Ver lo borrado de las secciones protegidas") { ok -> if (ok) locked.forEach(NodeLock::unlock) }
                }) {
                    Text("$hidden elemento${if (hidden == 1) "" else "s"} de secciones protegidas", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                    Text("Toca para verlos con Face ID o el código.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                }
            }
            if (items.isEmpty() && hidden == 0) item { EmptyState(AllThisIcons.Delete, "No hay nada borrado", "Cuando borres algo, podrás recuperarlo aquí.", Modifier.testTag("papelera-vacia")) }
            items(items, key = { it.id }) { t ->
                AllThisCard(Modifier.fillMaxWidth().testTag("borrado-${t.id}")) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(DeletedItems.shownLabel(t), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("${DeletedItems.what(t.kind)} · ${t.section} · borrado ${DeletedItems.whenText(t.at, now)}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                            // 9-dic: los datos de ejemplo se marcan (no son tuyos; «Eliminar ejemplos» también los quita de aquí).
                            if (t.isDemo) Text("Dato de ejemplo", style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkMuted,
                                modifier = Modifier.testTag("borrado-ejemplo-${t.id}"))
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                        SubtleButton("Recuperar", {
                            message = if (store.restoreTrashed(t.id)) "«${DeletedItems.shownLabel(t)}» ha vuelto a ${t.section}." else "No se pudo recuperar. No se ha cambiado nada."
                        }, Modifier.testTag("recuperar-${t.id}"), icon = AllThisIcons.Restore)
                        SubtleButton("Borrar definitivamente", { purging = t }, Modifier.testTag("borrar-definitivo-${t.id}"), color = AllThisColors.Danger, icon = AllThisIcons.Delete)
                    }
                }
            }
            if (items.size > 1) item {
                SubtleButton("Borrar todo definitivamente (${items.size})", { purgingAll = true }, Modifier.testTag("papelera-vaciar"), color = AllThisColors.Danger, icon = AllThisIcons.Delete)
            }
        }
    }
    purging?.let { t ->
        AlertDialog(
            onDismissRequest = { purging = null },
            containerColor = AllThisColors.Surface,
            text = { Text("¿Borrar definitivamente «${DeletedItems.shownLabel(t)}»? No se podrá recuperar.", color = AllThisColors.Ink) },
            confirmButton = { TextButton({ store.purgeTrashed(t.id); purging = null; message = "Borrado definitivamente." }, Modifier.testTag("confirmar-borrado-definitivo")) { Text("Borrar", color = AllThisColors.Danger) } },
            dismissButton = { TextButton({ purging = null }) { Text("Cancelar", color = AllThisColors.Ink) } },
        )
    }
    if (purgingAll) {
        AlertDialog(
            onDismissRequest = { purgingAll = false },
            containerColor = AllThisColors.Surface,
            text = { Text("¿Borrar definitivamente los ${items.size} elementos que se ven aquí? No se podrán recuperar.", color = AllThisColors.Ink) },
            confirmButton = { TextButton({ store.purgeAllTrashed(items.map { it.id }); purgingAll = false; message = "Borrados definitivamente." }, Modifier.testTag("confirmar-vaciar")) { Text("Borrar todo", color = AllThisColors.Danger) } },
            dismissButton = { TextButton({ purgingAll = false }) { Text("Cancelar", color = AllThisColors.Ink) } },
        )
    }
}
