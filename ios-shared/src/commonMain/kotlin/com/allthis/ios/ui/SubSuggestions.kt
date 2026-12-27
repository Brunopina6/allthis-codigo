package com.allthis.ios.ui

import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Format
import com.allthis.ios.data.Store
import com.allthis.ios.data.SubDetect
import com.allthis.ios.data.acceptSubSuggestion
import com.allthis.ios.data.dismissSubSuggestion

/** Posibles suscripciones vistas en Finanzas: la persona decide si las añade o las descarta. */
@Composable
fun SubSuggestionsCard(data: AppData, store: Store) {
    // Salen de los movimientos: con Finanzas cerrada no se enseñan.
    if (closedNode(data, "finance.main")) return
    val list = remember(data.movements, data.records, data.subsDismissed) { SubDetect.detect(data) }
    var msg by remember { mutableStateOf<String?>(null) }
    if (list.isEmpty() && msg == null) return
    AllThisCard(Modifier.fillMaxWidth().testTag("suscripciones-detectadas")) {
        Text("¿Son suscripciones?", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
        if (list.isNotEmpty()) Hint("Cobros que se repiten en tus movimientos. No se añade nada sin que lo confirmes.")
        list.take(8).forEach { s ->
            Text("${s.merchant}: ${Format.money(s.typicalCents)} ${s.label}", color = AllThisColors.Ink, modifier = Modifier.padding(top = 8.dp))
            Text("${s.occurrences} cobros, el último el ${Format.date(s.lastDate)}" + (s.nextCharge()?.let { " · próximo hacia el ${Format.date(it)}" } ?: ""),
                style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            FlowRow {
                SubtleButton("Añadir", { store.acceptSubSuggestion(s); msg = "Añadida «${s.merchant}» a Suscripciones." }, Modifier.testTag("sus-anadir-${s.key}"), icon = AllThisIcons.Add)
                SubtleButton("No es una suscripción", { store.dismissSubSuggestion(s.key); msg = "No se volverá a proponer «${s.merchant}»." }, Modifier.testTag("sus-descartar-${s.key}"), color = AllThisColors.InkSoft)
            }
        }
        msg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.SageDeep, modifier = Modifier.testTag("sus-mensaje")) }
    }
}
