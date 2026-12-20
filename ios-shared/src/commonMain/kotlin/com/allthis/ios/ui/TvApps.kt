package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.adb.AppFilter
import com.allthis.ios.adb.DevState
import com.allthis.ios.adb.DeviceToolsController
import com.allthis.ios.adb.TvDevice
import com.allthis.ios.adb.TvExtrasState

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.appsTab(vm: DeviceToolsController, s: DevState, x: TvExtrasState, d: TvDevice) {
    val apps = vm.extras.visible(s.visibleApps)
    item("apps-cabecera") {
        AllThisCard(Modifier.fillMaxWidth()) {
            AllThisTextField(s.appQuery, vm::setAppQuery, "Buscar app", Modifier.fillMaxWidth().testTag("devtools-buscar-app"), leading = AllThisIcons.Search)
            ChoiceChips(AppFilter.entries, x.filter, { it.label }, vm.extras::setFilter, Modifier.padding(top = 8.dp).testTag("filtro-apps"))
            TvNote("${apps.size} ${if (apps.size == 1) "aplicación" else "aplicaciones"}", Modifier.padding(top = 6.dp).testTag("apps-cuenta"), AllThisColors.Ink)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                SubtleButton("Leer nombres y versiones", { vm.extras.loadAppNames() }, Modifier.testTag("leer-nombres"))
                SubtleButton("Ver iconos", { vm.extras.loadIcons() }, Modifier.testTag("ver-iconos"))
                SubtleButton("Ver lo que ocupan", { vm.extras.loadAppFacts() }, Modifier.testTag("ver-tamanos"))
                SubtleButton("Actualizar lista", { if (x.filter == AppFilter.System) vm.loadSystemApps() else vm.loadApps() }, icon = AllThisIcons.Refresh)
                SubtleButton("Vaciar temporales", { vm.extras.askTrimCaches() }, Modifier.testTag("vaciar-temporales"))
            }
            if (x.filter == AppFilter.System) TvNote("Las del sistema no se desinstalan. Para desactivarlas sin riesgo usa Optimizar.")
        }
    }
    val read = if (x.filter == AppFilter.System) s.system != null else s.apps != null
    if (read && apps.isEmpty()) item("apps-vacio") { EmptyState(AllThisIcons.Tv, "Sin apps", "Ninguna coincide con la búsqueda y el filtro.") }
    apps.forEach { a ->
        item("app-${a.pkg}") {
            AllThisCard(Modifier.fillMaxWidth().testTag("app-${a.pkg}")) {
                val name = s.nameOf(a.pkg)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    x.icons[a.pkg]?.let { TvAppIcon(it, Modifier.testTag("icono-${a.pkg}")) }
                    Column(Modifier.weight(1f)) {
                        Text(name ?: a.pkg, color = AllThisColors.Ink, fontWeight = FontWeight.SemiBold, modifier = Modifier.testTag("nombre-${a.pkg}"))
                        if (name != null) TvNote(a.pkg)
                    }
                }
                TvNote(listOfNotNull(a.versionName?.let { "Versión $it" }, a.versionCode?.let { "código $it" }).joinToString(" · ").ifBlank { "Versión sin leer" })
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    SubtleButton("Abrir", { vm.openApp(a.pkg) }, Modifier.testTag("abrir-${a.pkg}"))
                    SubtleButton("Versión", { vm.details(a.pkg) }, Modifier.testTag("version-${a.pkg}"))
                    SubtleButton("Detener", { vm.askForceStop(a.pkg) }, Modifier.testTag("detener-${a.pkg}"))
                    if (a.user) SubtleButton("Desinstalar", { vm.askUninstall(a.pkg) }, Modifier.testTag("desinstalar-${a.pkg}"), color = AllThisColors.Danger)
                }
                AppExtras(vm, x, d, a.pkg, user = a.user)
            }
        }
    }
}
