package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.AppData
import com.allthis.ios.data.CarMath
import com.allthis.ios.data.Format
import com.allthis.ios.data.LatLon
import com.allthis.ios.data.ParkingMeter
import com.allthis.ios.data.Places
import com.allthis.ios.data.Store
import com.allthis.ios.data.Time
import com.allthis.ios.data.Device
import com.allthis.ios.data.ParkingPhoto
import com.allthis.ios.data.removeParkingPhoto
import com.allthis.ios.data.setParkingPhoto
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import com.allthis.ios.data.clearParkingMeter
import com.allthis.ios.data.fillParkingAddress
import com.allthis.ios.data.pickUpParking
import com.allthis.ios.data.setParkingMeter
import com.allthis.ios.data.undoPickUpParking

/**
 * Cabecera del aparcamiento (nodo garage.parking), como `ParkingScreen` de Android: el mapa, dónde está el coche ahora y desde
 * cuándo («Cómo volver» está en la tarjeta del mapa), «Ya he recogido el coche» y el parquímetro con aviso antes de que se acabe.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ParkingPanel(data: AppData, store: Store) {
    // Reloj de la tarjeta (cada 30 s), como Countdowns: sin depender del ciclo de vida.
    var now by remember { mutableStateOf(Store.now()) }
    androidx.compose.runtime.LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(30_000); now = Store.now() } }
    var photoMsg by remember { mutableStateOf<String?>(null) }
    // Revisión 9-dic: «Ya he recogido el coche» se puede deshacer (si se pulsa sin querer, el coche no «desaparece» del mapa).
    var pickedUp by remember { mutableStateOf<com.allthis.ios.data.Rec?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ParkingMap(data)
        pickedUp?.let { before ->
            AllThisCard(Modifier.fillMaxWidth().testTag("coche-recogido")) {
                Text("Coche recogido: el aparcamiento pasa al historial.", color = AllThisColors.Ink)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    SubtleButton("Deshacer", { store.undoPickUpParking(before); pickedUp = null }, Modifier.testTag("deshacer-recoger"))
                    SubtleButton("Vale", { pickedUp = null }, color = AllThisColors.InkSoft)
                }
            }
        }
        val p = ParkingMeter.current(data.records) ?: return@Column
        // Como Android (`fillAddress`): la dirección se busca una vez si hay posición y aún no la tiene.
        val address = com.allthis.ios.data.ParkingAddress.of(p)
        androidx.compose.runtime.LaunchedEffect(p.id, address) { store.fillParkingAddress(p) }
        AllThisCard(Modifier.fillMaxWidth().testTag("aparcamiento-actual")) {
            Text("Tu coche está en", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkSoft)
            Text(address.ifBlank { p.title }, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink,
                modifier = Modifier.testTag("direccion-aparcamiento"))
            if (address.isNotBlank() && p.title != address) Text(p.title, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
            if (p.place.isNotBlank()) Text(p.place, color = AllThisColors.Ink)
            val minutes = if (p.createdAt > 0) (now - p.createdAt) / 60_000 else -1
            Text(listOfNotNull(p.date?.let { "Aparcado el ${Format.date(it)}" }, if (minutes in 1..(24 * 60)) "hace ${CarMath.minutesText(minutes)}" else null).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            val lat = p.lat; val lon = p.lon
            if (lat != null && lon != null) Text(Places.coords(LatLon(lat, lon)) + (p.extra["accuracy"]?.let { " · ±$it m" } ?: ""),
                style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
            if (p.note.isNotBlank()) Text(p.note, color = AllThisColors.Ink, modifier = Modifier.padding(top = 4.dp))
            // Guardado por el coche sin ubicación (garaje sin cobertura, o el atajo no la mandó): se dice en vez de inventarla.
            if (lat == null && p.extra["source"] == com.allthis.ios.data.CarLog.SOURCE) Text("Llegó del coche sin ubicación: no se sabe dónde está. Añade la planta y la plaza o una foto.",
                style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger, modifier = Modifier.testTag("aparcamiento-sin-ubicacion"))
            // Foto del sitio (planta, columna, calle), como Android. Se elige del carrete sin ubicación ni datos de la cámara.
            val photo = ParkingPhoto.of(p)
            val img = rememberAvatar(photo)
            if (img != null) androidx.compose.foundation.Image(img, "Foto del aparcamiento",
                Modifier.fillMaxWidth().height(160.dp).padding(top = 6.dp).clip(RoundedCornerShape(14.dp)).testTag("foto-aparcamiento"), contentScale = ContentScale.Crop)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                SubtleButton("Ya he recogido el coche", { pickedUp = p; store.pickUpParking(p.id) }, Modifier.testTag("recoger-coche"))
                SubtleButton(if (photo.isBlank()) "Añadir foto del sitio" else "Cambiar foto", {
                    Device.photoWithoutLocation { path, err ->
                        photoMsg = if (path == null) err else store.setParkingPhoto(p.id, path).also { runCatching { Device.delete(path) } } // la copia temporal
                    }
                }, Modifier.testTag("foto-aparcar"))
                if (photo.isNotBlank()) SubtleButton("Quitar foto", { store.removeParkingPhoto(p.id) }, Modifier.testTag("quitar-foto-aparcar"), color = AllThisColors.Danger)
            }
            if (photo.isBlank()) Text("Para hacerla en el momento, sácala con la Cámara y elígela aquí.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
            photoMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger) }
        }
        MeterCard(p.id, ParkingMeter.endsAt(p), ParkingMeter.warn(p), now, store)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MeterCard(id: String, ends: Long?, warn: Int, now: Long, store: Store) {
    var minutes by remember(id) { mutableStateOf(60) }
    var custom by remember(id) { mutableStateOf("") }
    var warnMin by remember(id) { mutableStateOf(ParkingMeter.DEFAULT_WARN) }
    var error by remember(id) { mutableStateOf<String?>(null) }
    AllThisCard(Modifier.fillMaxWidth().testTag("parquimetro")) {
        Text("Parquímetro", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
        if (ends != null) {
            val left = ParkingMeter.remainingMinutes(ends, now)
            Text(ParkingMeter.label(ends, now), style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = if (left in 1..warn.toLong()) AllThisColors.Danger else AllThisColors.Ink, modifier = Modifier.testTag("parquimetro-queda"))
            Text("Hasta las ${Time.hhmm(ends)}" + if (left > 0) " · aviso $warn min antes" else "", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            SubtleButton("Quitar el parquímetro", { store.clearParkingMeter(id) }, Modifier.testTag("quitar-parquimetro"), color = AllThisColors.Danger)
        } else {
            Text("Cuánto has pagado", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkSoft)
            ChoiceChips(ParkingMeter.durations, minutes.takeIf { custom.isBlank() } ?: -1, { CarMath.minutesText(it.toLong()) }, { minutes = it; custom = ""; error = null },
                Modifier.testTag("parquimetro-tiempo"))
            AllThisTextField(custom, { custom = it.filter(Char::isDigit).take(4); error = null }, "Otro (minutos)", Modifier.fillMaxWidth().testTag("parquimetro-otro"), number = true)
            Text("Avisarme antes", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkSoft)
            ChoiceChips(ParkingMeter.warnings, warnMin, { "$it min" }, { warnMin = it; error = null })
            PrimaryButton("Poner parquímetro", {
                val m = custom.toIntOrNull() ?: minutes
                error = store.setParkingMeter(id, m, warnMin)
            }, Modifier.fillMaxWidth().testTag("poner-parquimetro"))
            error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger, modifier = Modifier.testTag("parquimetro-error")) }
            Text("Te aviso aunque AllThis esté cerrada (es un aviso del iPhone, no una alarma).", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
        }
    }
}
