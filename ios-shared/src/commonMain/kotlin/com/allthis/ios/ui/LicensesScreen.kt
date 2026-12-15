package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.LicenseKind
import com.allthis.ios.data.Licenses
import com.allthis.ios.data.Links

/** «Licencias»: librerías incluidas, con su licencia entera, y de quién son los datos que se consultan. */
@Composable
fun LicensesScreen(onBack: () -> Unit) {
    var open by remember { mutableStateOf<LicenseKind?>(null) }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Licencias", onBack)
        LazyColumn(Modifier.testTag("licencias-lista"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Text("Datos", style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
                    Licenses.sources.forEach { Text(it, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.fillMaxWidth()) }
                }
            }
            items(LicenseKind.entries) { k ->
                AllThisCard(Modifier.fillMaxWidth()) {
                    Text("Librerías con licencia ${k.label}", style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
                    Licenses.libraries.filter { it.kind == k }.forEach { l ->
                        SubtleButton(l.name, { Links.open(l.url) })
                        if (l.copyright.isNotBlank()) Text(l.copyright, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    }
                    SubtleButton(if (open == k) "Ocultar el texto" else "Leer la licencia ${k.label}", { open = if (open == k) null else k }, Modifier.testTag("licencia-${k.name}"))
                    if (open == k) Text(k.text, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.testTag("licencia-texto"))
                }
            }
        }
    }
}
