package com.allthis.ios.ui

import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.BackupSummary
import com.allthis.ios.data.DailyCopies
import com.allthis.ios.data.DataRescue
import com.allthis.ios.data.DataVersion
import com.allthis.ios.data.FileProtection
import com.allthis.ios.data.RescueKind
import com.allthis.ios.data.RescueSource
import com.allthis.ios.data.Salvaged
import com.allthis.ios.data.Store
import com.allthis.ios.data.dailyCopiesPaused
import com.allthis.ios.data.previewRescue
import com.allthis.ios.data.recoverFrom
import com.allthis.ios.data.rescueSources
import com.allthis.ios.data.resumeDailyCopies
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Ajustes › Diagnóstico › «Tus datos» (hoja de ruta 0.14, puntos 5 y 6, 11-dic): versión de los datos, protección de archivos de iOS,
// copias diarias del último archivo bueno y «Recuperar datos». Nada de aquí borra datos: recuperar solo añade lo que falta y se puede
// deshacer en Copia de seguridad › «Deshacer la última restauración».

@Composable
private fun Small(text: String, modifier: Modifier = Modifier, color: androidx.compose.ui.graphics.Color = AllThisColors.InkSoft) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = color, modifier = modifier)
}

@Composable
private fun Heading(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink, modifier = modifier.semantics { heading() })
}

@Composable
fun DatosSegurosCard(store: Store) {
    val scope = rememberCoroutineScope()
    val problem by store.problem.collectAsState()
    val newerData by store.newerData.collectAsState()
    val protection by FileProtection.state.collectAsState()
    var refresh by remember { mutableStateOf(0) }
    val sources = remember(refresh) { runCatching { store.rescueSources() }.getOrDefault(emptyList()) }
    val paused = remember(refresh) { runCatching { store.dailyCopiesPaused() }.getOrDefault(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var asking by remember { mutableStateOf<RescueSource?>(null) }
    var preview by remember { mutableStateOf<Salvaged?>(null) }
    var looking by remember { mutableStateOf(false) }
    var askNewer by remember { mutableStateOf(false) }

    AllThisCard(Modifier.fillMaxWidth().testTag("tus-datos")) {
        Heading("Tus datos")
        // Versión de los datos (punto 5).
        if (newerData) {
            Small(problem ?: DataVersion.newerMessage(com.allthis.ios.data.DataHeader(), 0), Modifier.padding(top = 4.dp).testTag("datos-version-nueva"), AllThisColors.Danger)
            if (!askNewer) SubtleButton("Usar los datos con esta versión", { askNewer = true }, Modifier.testTag("datos-usar-version"))
            else {
                Small("Se guardará aparte una copia de tus datos tal como los dejó la versión nueva y, desde ahora, esta versión guardará tus " +
                    "cambios. Lo que solo entiende la versión nueva no se verá aquí, pero seguirá en esa copia.", Modifier.padding(top = 4.dp))
                FlowRow {
                    SubtleButton("Sí, usar con esta versión", { message = store.keepNewerAndContinue(); askNewer = false; refresh++ }, Modifier.testTag("datos-usar-version-si"))
                    SubtleButton("Cancelar", { askNewer = false })
                }
            }
        } else Small("Versión de los datos: correcta para esta versión de AllThis.", Modifier.padding(top = 4.dp).testTag("datos-version"))

        // Protección de archivos de iOS (punto 6).
        val (applied, protText) = FileProtection.summary(protection)
        Small("Protección de archivos: $protText", Modifier.padding(top = 6.dp).testTag("datos-proteccion"),
            if (applied == false) AllThisColors.Danger else AllThisColors.InkSoft)

        // Copias diarias del último archivo bueno.
        val daily = sources.filter { it.kind == RescueKind.DAILY }
        Small(if (daily.isEmpty()) "Copias diarias: aún no hay. Se hace una cada día al abrir AllThis, con tus datos tal como se leyeron bien (se guardan las ${DailyCopies.keep} últimas)."
            else "Copias diarias: ${daily.size} de ${DailyCopies.keep}. La más reciente: ${DataRescue.label(daily.first()).removePrefix("Copia diaria ")}. Se quedan en este iPhone.",
            Modifier.padding(top = 6.dp).testTag("datos-diarias"))
        if (paused) {
            Small("Las copias diarias están en pausa para no reemplazar las buenas mientras haya datos sin recuperar. Vuelven al recuperar, " +
                "o si dices que no hace falta.", Modifier.padding(top = 4.dp).testTag("datos-diarias-pausa"), AllThisColors.Danger)
            SubtleButton("No hace falta recuperar nada", { store.resumeDailyCopies(); refresh++ }, Modifier.testTag("datos-diarias-reanudar"))
        }

        // Recuperar datos.
        Spacer(Modifier.height(10.dp))
        Heading("Recuperar datos")
        Small("Añade lo que falte desde una copia guardada en este iPhone. No se borra nada y se puede deshacer en Copia de seguridad › " +
            "«Deshacer la última restauración».", Modifier.padding(top = 2.dp))
        if (sources.isEmpty()) Small("No hay copias en este iPhone desde las que recuperar.", Modifier.padding(top = 4.dp).testTag("recuperar-ninguna"))
        sources.forEachIndexed { i, s ->
            Row(Modifier.fillMaxWidth().padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(DataRescue.label(s), style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.weight(1f).testTag("recuperar-copia-$i"))
                SubtleButton("Recuperar", {
                    message = null; asking = s; preview = null; looking = true
                    scope.launch {
                        val p = withContext(Dispatchers.Default) { runCatching { store.previewRescue(s) }.getOrNull() }
                        if (asking == s) { preview = p; looking = false }
                    }
                }, Modifier.testTag("recuperar-$i"))
            }
        }
        asking?.let { s ->
            Column(Modifier.fillMaxWidth().padding(top = 6.dp).testTag("recuperar-confirmar")) {
                Text("¿Recuperar de «${DataRescue.label(s)}»?", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
                val p = preview
                Small(when {
                    looking -> "Mirando qué trae…"
                    p == null -> "No se puede leer esta copia. Sigue guardada; no se ha cambiado nada."
                    !DataRescue.hasContent(p.data) -> "Esta copia no tiene datos que recuperar (solo ajustes)."
                    p.whole -> "Trae: ${BackupSummary.of(p.data)}. Solo se añade lo que aquí no está."
                    else -> "Se ha podido leer casi todo: ${BackupSummary.of(p.data)}. ${p.dropped} elemento${if (p.dropped == 1) "" else "s"} " +
                        "estropeado${if (p.dropped == 1) "" else "s"} se quedaría${if (p.dropped == 1) "" else "n"} fuera."
                }, Modifier.testTag("recuperar-resumen"))
                PrimaryButton("Sí, recuperar", {
                    message = store.recoverFrom(s, p); asking = null; preview = null; refresh++
                }, Modifier.fillMaxWidth().padding(top = 4.dp).testTag("recuperar-si"), enabled = !looking && p != null && DataRescue.hasContent(p.data))
                SubtleButton("Cancelar", { asking = null; preview = null; looking = false }, Modifier.testTag("recuperar-cancelar"))
            }
        }
        message?.let { Small(it, Modifier.padding(top = 6.dp).testTag("datos-mensaje"), AllThisColors.Ink) }
    }
}
