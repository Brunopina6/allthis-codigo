package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.GtfsFeed
import com.allthis.ios.data.Transit
import com.allthis.ios.data.TransitCall
import com.allthis.ios.data.TransitJourney
import com.allthis.ios.data.TransitPlace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDateTime

private fun hour(t: LocalDateTime) = "${t.hour.toString().padStart(2, '0')}:${t.minute.toString().padStart(2, '0')}"

@Composable
private fun Small(text: String, modifier: Modifier = Modifier, strong: Boolean = false) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = if (strong) AllThisColors.Ink else AllThisColors.InkSoft, fontWeight = if (strong) FontWeight.SemiBold else null, modifier = modifier)

/** «De» y «A» dentro del operador elegido, con transbordos. Solo horarios: no mira el tiempo real ni otros operadores. */
@Composable
internal fun TransitPlanner(name: String, feed: GtfsFeed) {
    val scope = rememberCoroutineScope()
    var from by remember(feed) { mutableStateOf<TransitPlace?>(null) }
    var to by remember(feed) { mutableStateOf<TransitPlace?>(null) }
    var busy by remember(feed) { mutableStateOf(false) }
    var result by remember(feed) { mutableStateOf<List<TransitJourney>?>(null) }
    var asked by remember(feed) { mutableStateOf(0) }
    Column(Modifier.fillMaxWidth().padding(top = 12.dp).testTag("transporte-ruta")) {
        Small("Ruta con $name", strong = true)
        PlacePicker("Desde", feed, from, "ruta-desde") { from = it; result = null; asked++ }
        PlacePicker("Hasta", feed, to, "ruta-hasta") { to = it; result = null; asked++ }
        val a = from; val b = to
        if (a != null && b != null && !busy) SubtleButton("Buscar ruta", {
            val mine = ++asked
            busy = true
            scope.launch {
                val r = withContext(Dispatchers.Default) { feed.plan(a, b, Transit.now()) }
                busy = false
                if (mine == asked) result = r
            }
        }, Modifier.testTag("ruta-buscar"), icon = AllThisIcons.Search)
        if (busy) Small("Buscando…")
        result?.let { l ->
            if (l.isEmpty()) Small("No hay ninguna ruta con $name en las próximas 5 horas.", Modifier.testTag("ruta-ninguna"))
            l.forEach { j ->
                Column(Modifier.padding(top = 8.dp).testTag("ruta-opcion")) {
                    Small("${hour(j.legs.first().depart)} → ${hour(j.legs.last().arrive)} · ${j.minutes} min · " + when (j.changes) { 0 -> "directo"; 1 -> "1 transbordo"; else -> "${j.changes} transbordos" }, strong = true)
                    j.legs.forEach { g ->
                        Small("${hour(g.depart)} ${g.from.name} → ${hour(g.arrive)} ${g.to.name}")
                        Small("${Transit.lineLabel(g.line)}${if (g.headsign.isBlank()) "" else " hacia ${g.headsign}"} · ${if (g.stopsAfter == 1) "1 parada" else "${g.stopsAfter} paradas"}")
                    }
                }
            }
            if (l.isNotEmpty()) Small("Según el horario, sin contar retrasos. Para cambiar se dejan 2 minutos, o lo que diga el operador. No combina varios operadores.", Modifier.padding(top = 6.dp))
        }
    }
}

@Composable
private fun PlacePicker(label: String, feed: GtfsFeed, chosen: TransitPlace?, tag: String, pick: (TransitPlace?) -> Unit) {
    var text by remember(feed) { mutableStateOf("") }
    if (chosen != null) { SubtleButton("$label: ${chosen.name} (cambiar)", { pick(null) }, Modifier.testTag("$tag-elegida")); return }
    AllThisTextField(text, { text = it }, "$label (nombre de la parada)", Modifier.fillMaxWidth().padding(top = 6.dp).testTag(tag))
    if (text.trim().length >= 2) {
        val l = remember(feed, text) { feed.places.filter { SpacesLayout.matches(it.name, text) }.take(8) }
        if (l.isEmpty()) Small("Ninguna parada con ese nombre.")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { l.forEachIndexed { i, p -> SubtleButton(p.name, { pick(p); text = "" }, Modifier.testTag("$tag-$i")) } }
    }
}

/** Las paradas que quedan de un viaje, desde donde se sube. */
@Composable
internal fun TransitPath(calls: List<TransitCall>) = Column(Modifier.padding(start = 12.dp, top = 4.dp).testTag("transporte-recorrido")) {
    if (calls.isEmpty()) Small("No se ha podido leer el recorrido.")
    calls.forEach { c -> Small("${hour(c.time)}  ${c.stop.name}") }
}
