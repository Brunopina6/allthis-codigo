package com.allthis.ios.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.theme.AllThisColors

/**
 * Barra fija al pie de un formulario (rediseño, orden 6): la acción principal queda a la vista aunque el teclado esté abierto,
 * porque la pantalla ya se recorta por encima del teclado. Va separada de «Borrar», que vive arriba.
 */
@Composable
fun FormSaveBar(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        HorizontalDivider(color = AllThisColors.Outline)
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), content = content)
    }
}

/** Error junto al campo, con texto (no solo color) y anunciado por VoiceOver al aparecer. */
@Composable
fun FieldError(text: String, modifier: Modifier = Modifier) {
    Text("⚠ $text", style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger,
        modifier = modifier.padding(start = 4.dp).semantics { liveRegion = LiveRegionMode.Polite })
}
