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
import androidx.compose.runtime.remember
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
import com.allthis.ios.data.LatLon
import com.allthis.ios.data.Transit
import com.allthis.ios.data.TransitCall
import com.allthis.ios.data.TransitJourney
import com.allthis.ios.data.TransitPlace
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDateTime

private fun hour(t: LocalDateTime) = "${t.hour.toString().padStart(2, '0')}:${t.minute.toString().padStart(2, '0')}"

@Composable
private fun Small(text: String, modifier: Modifier = Modifier, strong: Boolean = false) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = if (strong) AllThisColors.Ink else AllThisColors.InkSoft, fontWeight = if (strong) FontWeight.SemiBold else null, modifier = modifier)

/** Lo que se dijo a las [at] («no hay…») ya puede no ser verdad: han pasado 10 minutos o el reloj ha ido hacia atrás. */
internal fun stale(at: LocalDateTime, now: LocalDateTime) = Transit.epoch(now) - Transit.epoch(at) !in 0..600

/** «A las 10:00» o, si fue otro día, «El 18/12 a las 10:00». */
internal fun calculated(at: LocalDateTime, now: LocalDateTime) = (if (at.date == now.date) "A las " else "El ${at.dayOfMonth}/${at.monthNumber} a las ") + hour(at)

/** «De» y «A» dentro del operador elegido, con transbordos. Solo horarios: no mira el tiempo real ni otros operadores. */
@Composable
internal fun TransitPlanner(name: String, feed: GtfsFeed, scope: CoroutineScope, zone: LatLon?, tick: LocalDateTime) {
    // De esta zona: con otra se empieza de cero, también si se cambió con la tarjeta fuera de la vista.
    var from by rememberField<TransitPlace?>(null, false, feed, zone)
    var to by rememberField<TransitPlace?>(null, false, feed, zone)
    var busy by rememberField(false, false, feed, zone)
    var result by rememberField<List<TransitJourney>?>(null, false, feed, zone)
    var made by rememberField<LocalDateTime?>(null, false, feed, zone)
    var asked by rememberField(0, false, feed, zone)
    // [tick] llega cada 15 s: una ruta recién calculada no puede parecer posterior a «ahora».
    val now = remember(tick, made) { Transit.now() }
    Column(Modifier.fillMaxWidth().padding(top = 12.dp).testTag("transporte-ruta")) {
        Small("Ruta con $name", strong = true)
        PlacePicker("Desde", feed, zone, from, "ruta-desde") { from = it; result = null; asked++ }
        PlacePicker("Hasta", feed, zone, to, "ruta-hasta") { to = it; result = null; asked++ }
        val a = from; val b = to
        if (a != null && b != null && !busy) SubtleButton("Buscar ruta", {
            val mine = ++asked; val at = Transit.now()
            busy = true
            scope.launch {
                try {
                    val r = withContext(Dispatchers.Default) { feed.plan(a, b, at) }
                    if (mine == asked) { result = r; made = at }
                } finally { busy = false }
            }
        }, Modifier.testTag("ruta-buscar"), icon = AllThisIcons.Search)
        if (busy) Small("Buscando…")
        result?.let { l ->
            val at = made ?: now; val old = stale(at, now)
            if (l.isEmpty()) Small(if (old) "${calculated(at, now)} no había ninguna ruta con $name en las 5 horas siguientes. Pulsa «Buscar ruta» para mirar otra vez."
                else "No hay ninguna ruta con $name en las próximas 5 horas.", Modifier.testTag("ruta-ninguna"))
            else if (l.all { it.legs.first().depart < now }) Small("${calculated(at, now)} esto era lo siguiente, y ya ha salido. Pulsa «Buscar ruta» para ver las próximas.", Modifier.testTag("ruta-pasada"))
            else if (at.date != now.date) Small("Calculada ${calculated(at, now).lowercase()}.", Modifier.testTag("ruta-pasada"))
            l.forEach { j ->
                Column(Modifier.padding(top = 8.dp).testTag("ruta-opcion")) {
                    Small("${hour(j.legs.first().depart)} → ${hour(j.legs.last().arrive)} · ${j.minutes} min · " + when (j.changes) { 0 -> "directo"; 1 -> "1 transbordo"; else -> "${j.changes} transbordos" } + if (j.legs.first().depart < now) " · ya ha salido" else "", strong = true)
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
private fun PlacePicker(label: String, feed: GtfsFeed, zone: LatLon?, chosen: TransitPlace?, tag: String, pick: (TransitPlace?) -> Unit) {
    var text by rememberField("", false, feed, zone)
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
