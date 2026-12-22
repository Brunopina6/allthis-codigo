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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.LatLon
import com.allthis.ios.data.Links
import com.allthis.ios.data.MapFrame
import com.allthis.ios.data.MapLine
import com.allthis.ios.data.MapPin
import com.allthis.ios.data.MapPins
import com.allthis.ios.data.PinTone

/**
 * Mapa propio de AllThis. En el iPhone es un MKMapView de MapKit (gratis, sin claves); en el ordenador, una lista de pines para las pruebas.
 * Se recoloca solo cuando cambia [frame]; [selected] marca el pin elegido; [onPinTap] recibe el id del pin pulsado.
 * Con [onPick], mantener pulsado el mapa elige ese punto (buscar alrededor, colocar o mover un lugar).
 * [onMoved] recibe el centro visible cada vez que el mapa termina de moverse (también tras un encuadre de la app).
 * [lines] son trazados oficiales (MKPolyline en el iPhone).
 */
@Composable
expect fun AllThisMap(
    pins: List<MapPin>,
    frame: MapFrame?,
    selected: String?,
    onPinTap: (String) -> Unit,
    modifier: Modifier = Modifier,
    me: LatLon? = null,
    onPick: ((LatLon) -> Unit)? = null,
    onMoved: ((LatLon) -> Unit)? = null,
    lines: List<MapLine> = emptyList(),
)

/** Color del pin según lo que representa (verde barata, amarillo media, rojo cara, como en la lista). */
fun pinColor(t: PinTone): Color = when (t) {
    PinTone.CHEAP -> Color(0xFF3E9A55)
    PinTone.MID -> Color(0xFFE0A93A)
    PinTone.EXPENSIVE -> Color(0xFFD9534F)
    PinTone.PARKING -> Color(0xFF3D8BE0)
    PinTone.PLACE -> Color(0xFF8A72D1)
    PinTone.ME -> Color(0xFF3F86D6)
    PinTone.CHARGER -> Color(0xFF2E9C9A)
    PinTone.FAST_CHARGER -> Color(0xFF5B5FD6)
    PinTone.PICK -> Color(0xFFE07A3A)
    PinTone.STOP -> Color(0xFF5E6B7D)
    PinTone.VEHICLE -> Color(0xFFB8327A)
}

/** Pines que solo marcan una posición (tú, el punto elegido): no abren tarjeta. */
fun isMarkerOnly(t: PinTone): Boolean = t == PinTone.ME || t == PinTone.PICK

/**
 * Mapa con sus pines y, al tocar uno, una tarjeta con sus datos y un botón que abre Mapas de Apple para la ruta.
 * [route] da el enlace de Mapas de cada pin; [routeLabel] el texto del botón («Cómo llegar», «Cómo volver»…).
 */
@Composable
fun MapPanel(
    pins: List<MapPin>,
    route: (MapPin) -> String,
    modifier: Modifier = Modifier,
    me: LatLon? = null,
    routeLabel: String = "Cómo llegar",
    height: Dp = 300.dp,
    hint: String = "Toca un pin para ver sus datos.",
    onPick: ((LatLon) -> Unit)? = null,
    fallback: MapFrame? = null,
) {
    var selected by remember { mutableStateOf<String?>(null) }
    val frame = remember(pins, me, fallback) { MapPins.frame(pins, me) ?: fallback }
    val current = pins.firstOrNull { it.id == selected && !isMarkerOnly(it.tone) }
    Column(modifier) {
        AllThisMap(pins, frame, current?.id, { id -> if (pins.none { it.id == id && isMarkerOnly(it.tone) }) selected = id },
            Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(22.dp)), me, onPick)
        if (current == null) Text(hint, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 4.dp))
        else AllThisCard(Modifier.fillMaxWidth().padding(top = 8.dp).testTag("tarjeta-pin")) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(current.title, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
                    if (current.subtitle.isNotBlank()) Text(current.subtitle, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                }
                if (current.label.isNotBlank()) Text(current.label, style = MaterialTheme.typography.titleMedium, color = pinColor(current.tone))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                PrimaryButton(routeLabel, { Links.open(route(current)) }, Modifier.weight(1f).testTag("como-llegar"))
                SubtleButton("Cerrar", { selected = null }, Modifier.testTag("cerrar-pin"))
            }
        }
    }
}

/** Aparcamiento actual en el mapa; «Cómo volver» abre Mapas con la ruta a pie. */
@Composable
fun ParkingMap(data: com.allthis.ios.data.AppData) {
    val pins = remember(data.records) { MapPins.parking(data.records) }
    if (pins.isEmpty()) return
    MapPanel(pins, { p -> "https://maps.apple.com/?daddr=${p.position.lat},${p.position.lon}&dirflg=w" }, Modifier.fillMaxWidth().testTag("mapa-aparcamiento"),
        routeLabel = "Cómo volver", height = 240.dp, hint = "Toca el pin para ver dónde aparcaste.")
}

/** Lugares guardados con su radio de aviso. */
@Composable
fun PlacesMap(places: List<com.allthis.ios.data.Place>, onPick: ((LatLon) -> Unit)? = null) {
    val pins = remember(places) { MapPins.places(places) }
    if (pins.isEmpty()) return
    MapPanel(pins, { p -> com.allthis.ios.data.Geo.mapsUrl(p.position, p.title) }, Modifier.fillMaxWidth().testTag("mapa-lugares"),
        height = 260.dp, onPick = onPick,
        hint = "El círculo es la zona en la que avisa. Toca un lugar para ver sus datos" + if (onPick != null) " o mantén pulsado el mapa para añadir uno ahí." else ".")
}
