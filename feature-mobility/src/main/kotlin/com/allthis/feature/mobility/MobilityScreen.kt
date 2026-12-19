package com.allthis.feature.mobility

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.location.LocationPermissions

enum class MobilityTab(val label: String, val icon: ImageVector) {
    STATIONS("Gasolineras", AllThisIcons.Fuel),
    CHARGERS("Recarga", AllThisIcons.Charger),
    CALCULATOR("Calculadora", AllThisIcons.Calculator),
    GARAGE("Mi garaje", AllThisIcons.Car),
    CARDS("Tarjetas", AllThisIcons.Card),
}

/** NODE-MOV · Movilidad: gasolineras, recarga eléctrica, calculadora y garaje. */
@Composable
fun MobilityScreen(
    onBack: () -> Unit,
    openPlaces: () -> Unit,
    initialTab: String? = null,
    openVehicleId: Long? = null,
    vm: MobilityViewModel = viewModel { MobilityViewModel() },
) {
    var tab by rememberSaveable { mutableStateOf(runCatching { MobilityTab.valueOf(initialTab ?: "") }.getOrDefault(if (openVehicleId != null) MobilityTab.GARAGE else MobilityTab.STATIONS)) }
    val message by vm.message.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (res.values.any { it }) vm.useMyLocation(context) else vm.message.value = "Sin permiso de ubicación: usa tu domicilio o elige un punto en el mapa"
    }
    val locate: () -> Unit = { if (LocationPermissions.hasForeground(context)) vm.useMyLocation(context) else askLocation.launch(LocationPermissions.FOREGROUND) }
    LaunchedEffect(message) { if (message != null) { kotlinx.coroutines.delay(3500); vm.message.value = null } }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        ScreenTopBar("Movilidad", onBack, icon = AllThisIcons.Car)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MobilityTab.entries.forEach { t ->
                val sel = t == tab
                Row(
                    Modifier.clip(RoundedCornerShape(50)).background(if (sel) AllThisColors.SageContainer else AllThisColors.Surface)
                        .border(1.dp, if (sel) AllThisColors.Sage else AllThisColors.Outline, RoundedCornerShape(50))
                        .semantics { role = Role.Tab; selected = sel }
                        .pressable { tab = t }.padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(t.icon, null, tint = if (sel) AllThisColors.SageDeep else AllThisColors.InkSoft, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(t.label, style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal), color = if (sel) AllThisColors.SageDeep else AllThisColors.InkSoft)
                }
            }
        }
        message?.let { Pill(it, Modifier.padding(horizontal = 18.dp, vertical = 6.dp), container = AllThisColors.SageContainer, content = AllThisColors.SageDeep, icon = AllThisIcons.Info) }
        Box(Modifier.fillMaxSize().padding(top = 8.dp)) {
            when (tab) {
                MobilityTab.STATIONS -> StationsTab(vm, locate, openPlaces)
                MobilityTab.CHARGERS -> ChargersTab(vm, locate, openPlaces)
                MobilityTab.CALCULATOR -> CalculatorTab(vm)
                MobilityTab.GARAGE -> GarageTab(vm, openVehicleId)
                MobilityTab.CARDS -> TransportCardsTab()
            }
        }
    }
}

/** Selector del punto de partida de la búsqueda: mi ubicación, casa o el mapa. */
@Composable
internal fun OriginBar(vm: MobilityViewModel, locate: () -> Unit, openPlaces: () -> Unit) {
    val origin by vm.origin.collectAsStateWithLifecycle()
    val locating by vm.locating.collectAsStateWithLifecycle()
    val places by vm.home.collectAsStateWithLifecycle()
    val hasHome = places.any { it.kind == com.allthis.core.mobility.PlaceKind.HOME }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OriginChip(if (locating) "Localizando…" else "Mi ubicación", AllThisIcons.MyLocation, origin?.kind == OriginKind.ME, locate)
        OriginChip("Casa", AllThisIcons.Home, origin?.kind == OriginKind.HOME) { if (hasHome) vm.useHome() else openPlaces() }
        if (origin?.kind == OriginKind.MAP) OriginChip("Punto del mapa", AllThisIcons.Place, true) {}
    }
}

@Composable
private fun OriginChip(text: String, icon: ImageVector, sel: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(if (sel) AllThisColors.BlueContainer else AllThisColors.Surface)
            .border(1.dp, if (sel) AllThisColors.Blue else AllThisColors.Outline, RoundedCornerShape(50)).pressable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = if (sel) AllThisColors.Blue else AllThisColors.InkSoft, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, color = if (sel) AllThisColors.Blue else AllThisColors.InkSoft)
    }
}

internal fun mapsIntent(lat: Double, lon: Double, label: String) =
    Intent(Intent.ACTION_VIEW, android.net.Uri.parse("geo:$lat,$lon?q=$lat,$lon(${android.net.Uri.encode(label)})")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
