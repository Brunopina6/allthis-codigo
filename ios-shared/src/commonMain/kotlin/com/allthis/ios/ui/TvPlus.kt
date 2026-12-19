package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.adb.DeviceToolsController
import com.allthis.ios.adb.TvPlusState

/** Qué se está reproduciendo, y el salvapantallas. Las teclas de reproducción ya están en el mando. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NowCard(vm: DeviceToolsController, p: TvPlusState) = AllThisCard(Modifier.fillMaxWidth().testTag("reproduciendo")) {
    TvHead("Reproduciendo")
    when {
        p.now == null -> TvNote("Mira qué hay en marcha en el TV.")
        p.now.isEmpty() -> TvNote("Nada que el TV sepa decir. Algunas aplicaciones no lo cuentan.", Modifier.testTag("nada-sonando"))
        else -> p.now.forEach { n ->
            TvNote(n.title.ifBlank { "Sin título" }, Modifier.padding(top = 4.dp).testTag("suena-${n.pkg}"), AllThisColors.Ink)
            TvNote("${vm.state.value.nameOf(n.pkg) ?: appLabel(n.pkg)} · ${if (n.playing) "en marcha" else "en pausa"}")
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        SubtleButton(if (p.now == null) "Ver qué suena" else "Actualizar", { vm.plus.loadNow() }, Modifier.testTag("ver-suena"), icon = AllThisIcons.Refresh)
        SubtleButton("Salvapantallas", { vm.plus.screensaver() }, Modifier.testTag("salvapantallas"))
    }
}

internal fun LazyListScope.channelsSection(vm: DeviceToolsController, p: TvPlusState) {
    item("canales") {
        AllThisCard(Modifier.fillMaxWidth()) {
            TvHead("Canales del TV")
            when {
                p.channels == null -> TvNote("Los que tenga sintonizados. Necesita Android 8 o posterior, y que el TV deje leerlos.")
                p.channels.isEmpty() -> TvNote("El TV no da ningún canal: no tiene emisoras sintonizadas o no deja verlas.", Modifier.testTag("sin-canales"))
                else -> TvNote(if (p.channels.size == 1) "1 canal. Tócalo para abrirlo." else "${p.channels.size} canales. Toca uno para abrirlo.")
            }
            SubtleButton(if (p.channels == null) "Ver canales" else "Ocultar", { if (p.channels == null) vm.plus.loadChannels() else vm.plus.hideChannels() }, Modifier.testTag("ver-canales"))
        }
    }
    items(p.channels.orEmpty(), key = { "canal-${it.id}" }) { ch ->
        SubtleButton(listOf(ch.number, ch.name).filter { it.isNotBlank() }.joinToString(" · "), { vm.plus.openChannel(ch) }, Modifier.fillMaxWidth().testTag("canal-${ch.id}"))
    }
}

/** El texto que ya hay en el TV, para corregirlo desde el iPhone. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CurrentText(vm: DeviceToolsController, p: TvPlusState) {
    if (p.field == null) { SubtleButton("Leer lo que hay escrito en el TV", { vm.plus.readText() }, Modifier.testTag("leer-texto")); return }
    var text by remember(p.field) { mutableStateOf(p.field) }
    var problem by remember(p.field) { mutableStateOf<String?>(null) }
    AllThisTextField(text, { text = it; problem = null }, "Texto que hay en el TV", Modifier.fillMaxWidth().padding(top = 8.dp).testTag("texto-tv"))
    problem?.let { TvNote(it, color = AllThisColors.Danger) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        SubtleButton("Cambiar en el TV", { problem = vm.plus.replaceText(text) }, Modifier.testTag("cambiar-texto"))
        SubtleButton("Cancelar", { vm.plus.dropText() })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SaveButtons(onPhotos: () -> Unit, onCopy: (() -> Unit)?) = FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
    SubtleButton("Guardar en Fotos", onPhotos, Modifier.testTag("guardar-fotos"))
    onCopy?.let { SubtleButton("Copiar", it, Modifier.testTag("copiar-captura")) }
}

@Composable
internal fun FreeConsoleCard(vm: DeviceToolsController, p: TvPlusState) = AllThisCard(Modifier.fillMaxWidth().testTag("consola-libre")) {
    TvHead("Consola libre")
    if (!p.freeConsole) {
        TvNote("Para quien conoce Android. Está apagada: al activarla verás un aviso, y se pregunta antes de cada orden.")
        SubtleButton("Activar la consola libre", { vm.plus.askFreeConsole() }, Modifier.testTag("consola-activar"))
        return@AllThisCard
    }
    var text by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }
    AllThisTextField(text, { text = it; problem = null }, "Orden", Modifier.fillMaxWidth().testTag("consola-orden"))
    problem?.let { TvNote(it, color = AllThisColors.Danger) }
    PrimaryButton("Ejecutar", { problem = vm.plus.askRun(text) }, Modifier.padding(top = 8.dp).testTag("consola-ejecutar"))
    p.output?.let { (cmd, out) ->
        SelectionContainer {
            Text("$ $cmd\n${out.take(20_000)}", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.padding(top = 8.dp).testTag("consola-salida"))
        }
    }
}
