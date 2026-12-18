package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.Departure
import com.allthis.ios.data.Format
import com.allthis.ios.data.Geo
import com.allthis.ios.data.LatLon
import com.allthis.ios.data.LeaveBy
import com.allthis.ios.data.Links
import com.allthis.ios.data.Transit
import com.allthis.ios.data.TransitCards
import com.allthis.ios.data.TransitIndex
import com.allthis.ios.data.TransitRepo
import com.allthis.ios.ui.SpacesLayout
import kotlinx.coroutines.launch

/**
 * «Transporte cerca» dentro de A mi alrededor (encargo 2 de Codex, parte 2): se elige el operador, se bajan sus horarios
 * oficiales de Moveuskadi y se ven las próximas salidas de las paradas cercanas. Cada salida dice si es «Horario» o «En directo».
 */
@Composable
fun TransitSection(center: LatLon?) {
    val scope = rememberCoroutineScope()
    var feeds by remember { mutableStateOf<List<TransitIndex.Feed>?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var chosen by rememberSaveable { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var deps by remember { mutableStateOf<List<Departure>>(emptyList()) }
    var vehicles by remember { mutableStateOf<String?>(null) }
    var request by remember { mutableStateOf(0) }

    fun load(name: String) {
        val c = center ?: run { status = "Elige primero una zona o usa tu ubicación."; return }
        val mine = ++request
        busy = true; status = "Descargando los horarios de $name…"; deps = emptyList(); vehicles = null
        scope.launch {
            val all = feeds ?: TransitRepo.index().also { feeds = it }
            val f = all.firstOrNull { it.name == name }
            if (mine != request) return@launch
            if (f == null) { busy = false; status = if (all.isEmpty()) "No se ha podido leer la lista de operadores de Moveuskadi. Comprueba la conexión." else "Ese operador ya no está en Moveuskadi."; return@launch }
            val feed = TransitRepo.feed(f)
            if (mine != request) return@launch
            if (feed == null) { busy = false; status = "No se han podido descargar o leer los horarios de $name. Comprueba la conexión."; return@launch }
            val near = feed.nearStops(c, 500)
            if (near.isEmpty()) { busy = false; status = "$name no tiene paradas a menos de 500 m de este punto."; return@launch }
            val now = Transit.now()
            val list = feed.departures(near.map { it.first.id }.toSet(), now)
            val rt = TransitRepo.delays(f, list)
            val pos = TransitRepo.positions(f)
            if (mine != request) return@launch
            deps = Transit.withDelays(list, rt)
            vehicles = when {
                f.positions == null -> "$name no publica posiciones en directo."
                pos == null -> "No se han podido leer las posiciones en directo ahora."
                else -> pos.count { Geo.distanceMeters(c, LatLon(it.lat, it.lon)) <= 1000 }.let { n ->
                    if (n == 0) "Ningún vehículo de $name en directo a menos de 1 km." else "$n vehículo${if (n == 1) "" else "s"} de $name en directo a menos de 1 km."
                }
            }
            busy = false
            status = when {
                list.isEmpty() -> "No hay salidas en las próximas 2 horas en las paradas cercanas."
                f.tripUpdates == null -> "$name no publica tiempo real: las horas son las del horario."
                rt == null -> "El tiempo real de $name no responde ahora: las horas son las del horario."
                else -> null
            }
        }
    }

    AllThisCard(Modifier.fillMaxWidth().testTag("transporte")) {
        Text("Transporte público cerca", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
        Text("Autobús, metro, tren y tranvía de Euskadi. Se descargan los horarios del operador que elijas (1–5 MB) solo al pedirlo.",
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        AllThisTextField(query, { query = it }, "Operador (Tuvisa, BilboBus, Metro Bilbao…)", Modifier.fillMaxWidth().padding(top = 8.dp).testTag("transporte-operador"))
        val list = feeds
        if (list == null) SubtleButton("Ver operadores", {
            scope.launch {
                busy = true
                val l = TransitRepo.index()
                feeds = l; busy = false
                if (l.isEmpty()) status = "No se ha podido leer la lista de operadores de Moveuskadi. Comprueba la conexión."
            }
        }, Modifier.testTag("transporte-ver-operadores"), icon = AllThisIcons.Search)
        else {
            val matches = list.filter { SpacesLayout.matches(it.name, query) }.take(if (query.isBlank()) 6 else 10)
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                matches.forEach { f ->
                    SubtleButton(f.name + if (f.tripUpdates != null) " · directo" else "", { chosen = f.name; load(f.name) }, Modifier.testTag("transporte-op-${f.name}"))
                }
            }
        }
        if (chosen.isNotBlank() && !busy) SubtleButton("Actualizar $chosen", { load(chosen) }, Modifier.testTag("transporte-actualizar"), icon = AllThisIcons.Restore)
        status?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 6.dp).testTag("transporte-estado")) }
        val now = Transit.now()
        if (deps.isNotEmpty() && center != null) Text("«Sal en…» cuenta andando desde el punto buscado (línea recta × 1,3, a 4,5 km/h y 1 min de margen): es una estimación, no una ruta.",
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 6.dp).testTag("transporte-sal-nota"))
        deps.groupBy { it.stop.id }.values.forEach { ofStop ->
            val s = ofStop.first().stop
            val dist = center?.let { Geo.distanceText(Geo.distanceMeters(it, LatLon(s.lat, s.lon))) }.orEmpty()
            Text("${s.name} · $dist", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.padding(top = 10.dp).testTag("transporte-parada"))
            ofStop.forEach { d -> DepartureRow(d, Transit.minutesText(d, now), center?.let { LeaveBy.text(d, it, now) }) }
        }
        vehicles?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 8.dp).testTag("transporte-vehiculos")) }
        Text(TransitIndex.SOURCE, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 8.dp).testTag("transporte-fuente"))
    }
}

@Composable
private fun DepartureRow(d: Departure, whenText: String, leave: String? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp).testTag("transporte-salida").semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
        Pill("Línea ${d.line}", container = AllThisColors.SurfaceSubtle, content = AllThisColors.Ink)
        Column(Modifier.weight(1f).padding(start = 8.dp)) {
            Text(if (d.headsign.isNotBlank()) "Hacia ${d.headsign}" else "Sin destino indicado", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink)
            val delay = d.delaySec?.let { s -> val m = s / 60; when { m > 0 -> " · +$m min"; m < 0 -> " · $m min"; else -> " · a su hora" } }.orEmpty()
            Text("${d.kindLabel}$delay", style = MaterialTheme.typography.bodySmall, color = if (d.live) AllThisColors.SageDeep else AllThisColors.InkSoft)
            leave?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("transporte-sal")) }
        }
        Text(whenText, style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
    }
}

/** Tarjetas de transporte: solo enlaces oficiales; AllThis no recarga ni lee tarjetas. */
@Composable
fun TransitCardsCard() {
    AllThisCard(Modifier.fillMaxWidth().testTag("tarjetas-transporte")) {
        Text("Recargar Barik, Mugi o BAT", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
        Text("AllThis no recarga ni lee tarjetas: estos son los enlaces oficiales.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        TransitCards.all.forEach { c ->
            Column(Modifier.padding(top = 8.dp)) {
                SubtleButton("${c.name} (${c.where})", { Links.open(c.url) }, Modifier.testTag("tarjeta-${c.name.lowercase()}"), icon = AllThisIcons.Link)
                Text(c.note, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(start = 4.dp))
            }
        }
    }
}
