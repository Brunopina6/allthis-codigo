package com.allthis.ios.ui

import androidx.compose.foundation.layout.Column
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
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.DocItem
import com.allthis.ios.data.Docs

/** A qué categoría pasan los documentos elegidos. Nada cambia hasta «Cambiar». */
@Composable
internal fun DocCategoryDialog(chosen: List<DocItem>, onPick: (String) -> Unit, onCancel: () -> Unit) {
    // Marcada de entrada solo si todos tienen la misma: así se ve en cuál están.
    val common = chosen.map { it.category }.distinct().singleOrNull().orEmpty()
    var category by remember { mutableStateOf(common) }
    val ready = category in Docs.categories && category != common
    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = AllThisColors.Surface,
        title = { Text(chosen.singleOrNull()?.let { "Categoría de «${it.title}»" } ?: "Categoría de ${chosen.size} documentos", color = AllThisColors.Ink, maxLines = 3, overflow = TextOverflow.Ellipsis) },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { ChoiceChips(Docs.categories, category, { it }, { category = it }, Modifier.testTag("elegir-categorias")) } },
        confirmButton = { TextButton({ onPick(category) }, Modifier.testTag("elegir-categoria-si"), enabled = ready) { Text("Cambiar", color = if (ready) AllThisColors.SageDeep else AllThisColors.InkMuted) } },
        dismissButton = { TextButton(onCancel) { Text("Cancelar", color = AllThisColors.Ink) } },
    )
}
