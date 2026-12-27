package com.allthis.ios.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.GtfsFeed
import com.allthis.ios.data.LatLon
import com.allthis.ios.data.Links
import com.allthis.ios.data.MapLine
import com.allthis.ios.data.MapPin
import com.allthis.ios.data.MapPins
import com.allthis.ios.data.PinTone
import com.allthis.ios.data.TransitRepo
import com.allthis.ios.data.VehiclePos

/**
 * Mapa de Transporte: paradas cercanas y vehículos en directo donde los sitúa el operador. Ni rutas inventadas ni movimiento
 * calculado: entre dos datos el vehículo se queda donde estaba y, caducado (2 min), se quita. Tocar un vehículo enseña su
 * línea y, si el viaje está en el horario, su destino; tocar una parada, cómo llegar andando con Mapas.
 */
@Composable
internal fun TransitMap(feed: GtfsFeed, center: LatLon, cars: List<VehiclePos>, now: Long, name: String, publishes: Boolean, stopped: Boolean,
    shape: List<LatLon> = emptyList(), heard: Boolean = true) {
    val near = remember(feed, center) { feed.nearStops(center, 500) }
    if (near.isEmpty()) return
    val pins = remember(feed, near, cars, now) { MapPins.transit(feed, near, cars, center, now) }
    // El encuadre sale de las paradas y del punto buscado: no salta cada vez que llega una posición.
    // Con un trazado abierto se encuadra el trazado entero (lo ha pedido quien lo abre).
    val frame = remember(feed, near, center, shape) {
        if (shape.size >= 2) MapPins.frame(shape.map { MapPin("", it, "") }, center)
        else MapPins.frame(MapPins.transit(feed, near, emptyList(), center, now), center)
    }
    val lines = remember(shape) { if (shape.size >= 2) listOf(MapLine("trazado", shape, PinTone.VEHICLE)) else emptyList() }
    var selected by rememberField<String?>(null, false, feed, center)
    val current = pins.firstOrNull { it.id == selected }
    Column(Modifier.fillMaxWidth().padding(top = 10.dp).testTag("transporte-mapa")) {
        AllThisMap(pins, frame, current?.id, { selected = it }, Modifier.fillMaxWidth().height(240.dp).clip(RoundedCornerShape(22.dp)), lines = lines)
        val n = pins.count { it.tone == PinTone.VEHICLE }
        val minutes = TransitRepo.limits.refreshRounds * TransitRepo.limits.refreshMs / 60_000
        val note = when {
            stopped -> "Las posiciones han dejado de actualizarse tras $minutes min. Pulsa «Actualizar $name» para seguir viéndolas."
            !publishes -> "$name no publica posiciones en directo: se ven solo las paradas."
            n == 0 && !heard -> "Ahora no hay posiciones en directo confirmadas: se ven solo las paradas."
            n == 0 -> "Sin vehículos en directo a menos de 1 km ahora: se ven solo las paradas."
            else -> "Paradas a menos de 500 m y $n vehículo${if (n == 1) "" else "s"} en directo a menos de 1 km, donde los sitúa $name. " +
                "Se actualiza cada ${TransitRepo.limits.refreshMs / 1000} s mientras lo ves; la app no calcula por dónde van."
        }
        Text(note, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 4.dp).testTag("transporte-mapa-nota"))
        current?.let { p ->
            AllThisCard(Modifier.fillMaxWidth().padding(top = 8.dp).testTag("transporte-mapa-tarjeta")) {
                Text(p.title, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
                if (p.subtitle.isNotBlank()) Text(p.subtitle, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (p.tone == PinTone.STOP) PrimaryButton("Cómo llegar andando", {
                        Links.open("https://maps.apple.com/?daddr=${p.position.lat},${p.position.lon}&dirflg=w")
                    }, Modifier.weight(1f).testTag("transporte-mapa-llegar"))
                    SubtleButton("Cerrar", { selected = null }, Modifier.testTag("transporte-mapa-cerrar"))
                }
            }
        }
    }
}
