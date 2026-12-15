package com.allthis.ios.ui

import com.allthis.core.designsystem.component.spokenName
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.ThemeState
import com.allthis.feature.dashboard.nodeStyle
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Geo
import com.allthis.ios.data.LatLon
import com.allthis.ios.data.Links
import com.allthis.ios.data.Location
import com.allthis.ios.data.Notifier
import com.allthis.ios.data.MapPins
import com.allthis.ios.data.Place
import com.allthis.ios.data.Places
import com.allthis.ios.data.Store

@Composable
private fun SwitchLine(text: String, checked: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
        Switch(checked, onChange, colors = SwitchDefaults.colors(checkedTrackColor = ThemeState.current.accent), modifier = Modifier.testTag(tag).spokenName(text))
    }
}

@Composable
fun PlacesScreen(data: AppData, store: Store, onBack: () -> Unit) {
    var editing by remember { mutableStateOf<Place?>(null) }
    var msg by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<Place?>(null) }
    editing?.let { p -> PlaceEdit(p, { store.savePlace(it); editing = null; Notifier.requestPermission { ok -> if (!ok) msg = "Sin permiso de avisos: el lugar se guarda, pero no avisará." } }, { editing = null }); return }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Lugares", onBack, icon = nodeStyle("auto.places").icon)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                PrimaryButton("Añadir el sitio donde estoy", {
                    msg = "Buscando dónde estás…"
                    Location.current { p, err ->
                        if (p == null) { msg = err; return@current }
                        msg = null
                        editing = Place("", if (data.places.isEmpty()) "Casa" else "", p.lat, p.lon, shopping = data.places.isEmpty())
                    }
                }, Modifier.fillMaxWidth().testTag("anadir-lugar"))
                SubtleButton("Elegir el sitio en el mapa", { msg = null; editing = Places.blank(data.places) }, Modifier.fillMaxWidth().testTag("anadir-en-mapa"))
                Text("iOS vigila los lugares aunque la app esté cerrada y avisa al llegar o al salir. AllThis no guarda tu recorrido.",
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                // «Vigilando X de 20» (hueco 14, 10-dic): iOS no vigila más de 20 zonas por app.
                val watching = remember(data) { runCatching { com.allthis.ios.data.PlaceGroups.watchingText(data, com.allthis.ios.data.Format.nowLocal()) }.getOrNull() }
                watching?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("lugares-vigilando")) }
            }
            msg?.let { item { Text(it, color = AllThisColors.InkSoft, modifier = Modifier.testTag("mensaje-lugares")) } }
            if (data.places.isNotEmpty()) item(key = "mapa-lugares") { PlacesMap(data.places) { p -> msg = null; editing = Places.newAt(p, data.places) } }
            if (data.places.isEmpty()) item { EmptyState(AllThisIcons.Search, "Sin lugares", "Por ejemplo: «Casa» con aviso al salir si queda algo en la lista de la compra.") }
            items(data.places, key = { it.id }) { p ->
                AllThisCard(Modifier.fillMaxWidth().testTag("lugar"), onClick = { editing = p }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
                            Text(listOfNotNull(if (p.onArrive) "al llegar" else null, if (p.onLeave) "al salir" else null, if (p.shopping) "con la compra" else null, "${p.radius} m", if (!p.enabled) "pausado" else null)
                                .joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                            if (p.note.isNotBlank()) Text(p.note, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                        }
                        IconButton({ Links.open(Geo.mapsUrl(LatLon(p.lat, p.lon), p.name)) }) { Icon(AllThisIcons.Search, "Ver en Mapas", tint = AllThisColors.SageDark) }
                        IconButton({ confirm = p }) { Icon(AllThisIcons.Delete, "Borrar lugar", tint = AllThisColors.InkSoft) }
                    }
                }
            }
        }
    }
    confirm?.let { p -> ConfirmDelete("¿Borrar «${p.name}»? Dejará de avisar.", { store.deletePlace(p.id); confirm = null }, { confirm = null }) }
}

@Composable
private fun PlaceEdit(start: Place, onSave: (Place) -> Unit, onBack: () -> Unit) {
    var p by remember { mutableStateOf(start) }
    var locMsg by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(if (start.id.isBlank()) "Nuevo lugar" else "Editar lugar", onBack)
        Column(Modifier.fillMaxWidth().then(Modifier), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item { AllThisTextField(p.name, { p = p.copy(name = it) }, "Nombre (Casa, Trabajo, Gimnasio…)", Modifier.fillMaxWidth().testTag("nombre-lugar")) }
                // Revisión del garaje (8-dic): tipo de lugar de Android (el de Casa sirve para «Desde casa» en gasolineras y recarga).
                item {
                    Column {
                        Text("Tipo", color = AllThisColors.InkSoft)
                        ChoiceChips(listOf("") + com.allthis.ios.data.Places.kinds.map { it.first }, p.kind,
                            { k -> com.allthis.ios.data.Places.kinds.firstOrNull { it.first == k }?.second ?: "Sin tipo" }, { p = p.copy(kind = it) }, Modifier.testTag("tipo-lugar"))
                    }
                }
                item(key = "mapa-lugar") {
                    val pos = LatLon(p.lat, p.lon)
                    val pins = listOfNotNull(MapPins.draft(p))
                    val frame = remember(pins) { MapPins.frame(pins) ?: MapPins.spain }
                    AllThisMap(pins, frame, null, {}, Modifier.fillMaxWidth().height(280.dp).clip(RoundedCornerShape(22.dp)).testTag("mapa-lugar"),
                        onPick = { pick -> p = Places.moveTo(p, pick); locMsg = null })
                    Text(if (pos.valid) "Posición: ${Places.coords(pos)}. Mantén pulsado el mapa para mover el lugar; el círculo es la zona en la que avisa."
                        else "Aún no tiene posición: mantén pulsado el mapa donde está el lugar.",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 4.dp).testTag("posicion-lugar"))
                    SubtleButton("Usar mi ubicación actual", {
                        locMsg = "Buscando dónde estás…"
                        Location.current { here, err -> if (here != null) { p = Places.moveTo(p, here); locMsg = null } else locMsg = err }
                    }, Modifier.testTag("usar-mi-ubicacion"))
                    locMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft) }
                }
                item { Text("Radio", color = AllThisColors.InkSoft); ChoiceChips(listOf(100, 150, 300, 500), p.radius, { "$it m" }, { p = p.copy(radius = it) }) }
                item { SwitchLine("Avisar al llegar", p.onArrive, "al-llegar") { p = p.copy(onArrive = it) } }
                item { SwitchLine("Avisar al salir", p.onLeave, "al-salir") { p = p.copy(onLeave = it) } }
                item { SwitchLine("Al salir, recordar la lista de la compra", p.shopping, "con-compra") { p = p.copy(shopping = it, onLeave = it || p.onLeave) } }
                item { AllThisTextField(p.note, { p = p.copy(note = it) }, "Recordatorio (p. ej. «Coger las llaves»)", Modifier.fillMaxWidth().testTag("nota-lugar")) }
                if (start.id.isNotBlank()) item { SwitchLine("Activo", p.enabled, "activo") { p = p.copy(enabled = it) } }
                item {
                    Spacer(Modifier.height(6.dp))
                    PrimaryButton("Guardar", { onSave(p.copy(name = p.name.trim())) }, Modifier.fillMaxWidth().testTag("guardar-lugar"),
                        enabled = Places.canSave(p))
                    if (p.onLeave && !p.shopping && p.note.isBlank()) Text("Al salir solo avisa si hay recordatorio o compra pendiente.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                }
            }
        }
    }
}

/**
 * Pantalla de bloqueo: pide Face ID (o el código) al abrir y cada vez que cambia [askKey] (cada vuelta a primer plano).
 * Con la app en segundo plano ([canAsk] false) no lo pide: iOS no lo enseñaría y contaría como intento fallido.
 */
@Composable
fun LockScreen(method: String, askKey: Int = 0, canAsk: () -> Boolean = { true }, onFail: () -> Unit = {}, onUnlock: () -> Unit) {
    var failed by remember { mutableStateOf(false) }
    // onFail: el chequeo de seguridad cuenta los intentos fallidos dentro de AllThis (los del iPhone no se pueden ver).
    fun ask() = com.allthis.ios.data.Biometrics.authenticate("Desbloquear AllThis") { ok -> if (ok) onUnlock() else { failed = true; onFail() } }
    androidx.compose.runtime.LaunchedEffect(askKey) { if (canAsk()) ask() }
    Column(Modifier.fillMaxSize().testTag("bloqueo"), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("AllThis está bloqueada", style = MaterialTheme.typography.headlineSmall, color = AllThisColors.Ink)
        Spacer(Modifier.height(12.dp))
        PrimaryButton("Desbloquear con $method", ::ask, Modifier.testTag("desbloquear"))
        if (failed) Text("No se ha podido comprobar. Inténtalo otra vez.", color = AllThisColors.InkSoft)
    }
}
