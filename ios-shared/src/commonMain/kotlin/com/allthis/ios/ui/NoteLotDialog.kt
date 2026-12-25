package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.Note
import com.allthis.ios.data.NoteLots

/** A qué carpeta van las notas elegidas: una de las que hay, una nueva o ninguna. Nada cambia hasta «Cambiar». */
@Composable
internal fun NoteFolderDialog(chosen: List<Note>, folders: List<String>, onPick: (String) -> Unit, onCancel: () -> Unit) {
    // null: todavía no se ha elegido nada.
    var picked by remember { mutableStateOf<String?>(null) }
    var typed by remember { mutableStateOf("") }
    val to = if (typed.isNotBlank()) NoteLots.folder(typed, folders) else picked
    val ready = to != null && chosen.any { it.folder.trim() != to }
    val options = folders + if (chosen.any { it.folder.isNotBlank() }) listOf("") else emptyList()
    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = AllThisColors.Surface,
        title = { Text(chosen.singleOrNull()?.let { "Carpeta de «${it.title.ifBlank { "Sin título" }}»" } ?: "Carpeta de ${chosen.size} notas", color = AllThisColors.Ink, maxLines = 3, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (options.isNotEmpty()) ChoiceChips<String?>(options, to, { if (it.isNullOrEmpty()) "Sin carpeta" else it }, { picked = it; typed = "" }, Modifier.testTag("elegir-carpetas"))
                AllThisTextField(typed, { typed = it.take(NoteLots.MAX_FOLDER) }, "Carpeta nueva", Modifier.fillMaxWidth().testTag("elegir-carpeta-nueva"), leading = AllThisIcons.Files)
            }
        },
        confirmButton = { TextButton({ to?.let(onPick) }, Modifier.testTag("elegir-carpeta-si"), enabled = ready) { Text("Cambiar", color = if (ready) AllThisColors.SageDeep else AllThisColors.InkMuted) } },
        dismissButton = { TextButton(onCancel) { Text("Cancelar", color = AllThisColors.Ink) } },
    )
}
