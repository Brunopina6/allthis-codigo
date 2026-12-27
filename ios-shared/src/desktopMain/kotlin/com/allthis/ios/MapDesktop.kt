package com.allthis.ios.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.LatLon
import com.allthis.ios.data.MapFrame
import com.allthis.ios.data.MapLine
import com.allthis.ios.data.MapPin

/** Doble del mapa para las pruebas en el ordenador: no hay MapKit, así que se listan los pines (cada uno con su testTag). */
internal object MapDesktop {
    /** Último encuadre pedido, para comprobarlo en las pruebas. */
    var lastFrame: MapFrame? = null
    /** Últimos pines dibujados (con sus círculos), para comprobarlos en las pruebas. */
    var lastPins: List<MapPin> = emptyList()
    /** Últimas líneas dibujadas (trazados oficiales). */
    var lastLines: List<MapLine> = emptyList()
    /** El punto «estás aquí» que se le pasó. */
    var lastMe: LatLon? = null
    /** Punto que «elige» el botón `mapa-elegir` (simula mantener pulsado el mapa). */
    var pickPoint: LatLon = LatLon(42.8467, -2.6716)
    /** Centro al que «arrastra» el botón `mapa-mover` (simula mover el mapa con el dedo). */
    var movePoint: LatLon = LatLon(42.8600, -2.6900)
}

@Composable
actual fun AllThisMap(pins: List<MapPin>, frame: MapFrame?, selected: String?, onPinTap: (String) -> Unit, modifier: Modifier, me: LatLon?, onPick: ((LatLon) -> Unit)?, onMoved: ((LatLon) -> Unit)?, lines: List<MapLine>) {
    MapDesktop.lastFrame = frame
    MapDesktop.lastPins = pins
    MapDesktop.lastLines = lines
    MapDesktop.lastMe = me
    Column(Modifier.testTag("mapa")) {
        Text("Mapa (${pins.size} puntos)", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
        pins.forEach { p ->
            val text = listOf(p.title, p.label).filter { it.isNotBlank() }.joinToString(" · ") + if (p.id == selected) " (elegido)" else ""
            Text(text, color = AllThisColors.Ink, modifier = Modifier.testTag("pin-${p.id}").clickable { onPinTap(p.id) }.padding(vertical = 4.dp))
        }
        lines.forEach { l -> Text("Trazado (${l.points.size} puntos)", color = AllThisColors.InkSoft, modifier = Modifier.testTag("linea-${l.id}")) }
        if (onPick != null) Text("Elegir punto en el mapa", color = AllThisColors.Ink,
            modifier = Modifier.testTag("mapa-elegir").clickable { onPick(MapDesktop.pickPoint) }.padding(vertical = 4.dp))
        if (onMoved != null) Text("Mover el mapa", color = AllThisColors.Ink,
            modifier = Modifier.testTag("mapa-mover").clickable { onMoved(MapDesktop.movePoint) }.padding(vertical = 4.dp))
    }
}
