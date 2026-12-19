package com.allthis.ios.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.adb.DevState
import com.allthis.ios.adb.DeviceToolsController
import com.allthis.ios.adb.MirrorMode
import com.allthis.ios.adb.PadMode
import com.allthis.ios.adb.TextInput
import com.allthis.ios.adb.TvDevice
import com.allthis.ios.adb.TvKey
import com.allthis.ios.adb.TvPlusState
import kotlin.math.abs
import kotlin.math.roundToInt

/** El mando entero. Es el mismo en su pestaña y al abrirlo desde cualquier otra con la barra de abajo. */
internal fun LazyListScope.remoteSection(vm: DeviceToolsController, s: DevState, device: TvDevice, p: TvPlusState) {
    item("mando") { RemoteCard(vm, s) }
    item("reproduciendo") { NowCard(vm, p) }
    item("teclado") { KeyboardCard(vm, p) }
    item("mas-teclas") { MoreKeysCard(vm, device) }
    channelsSection(vm, p)
}

/** Tecla con símbolo: ocupa su parte de la fila y nunca menos de 48 puntos de alto. */
@Composable
private fun KeyCap(name: String, onClick: () -> Unit, modifier: Modifier, icon: ImageVector? = null, symbol: String = "", strong: Boolean = false) {
    Box(
        modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(16.dp)).background(if (strong) AllThisColors.SageContainer else AllThisColors.SurfaceSubtle)
            .clickable(onClickLabel = name, role = Role.Button, onClick = onClick).semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) {
        val color = if (strong) AllThisColors.SageDeep else AllThisColors.Ink
        if (icon != null) Icon(icon, null, tint = color, modifier = Modifier.size(24.dp))
        else Text(symbol, color = color, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), textAlign = TextAlign.Center, maxLines = 1)
    }
}

@Composable
private fun Keys(vm: DeviceToolsController, vararg keys: Triple<TvKey, ImageVector?, String>) =
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        keys.forEach { (k, icon, symbol) -> KeyCap(k.label, { vm.key(k) }, Modifier.weight(1f).testTag("tecla-${k.name}"), icon, symbol) }
    }

@Composable
private fun RemoteCard(vm: DeviceToolsController, s: DevState) {
    AllThisCard(Modifier.fillMaxWidth().testTag("mando")) {
        ChoiceChips(PadMode.entries, s.pad, { it.label }, vm::setPad, Modifier.testTag("mando-modo"))
        when (s.pad) {
            PadMode.Keys -> Dpad(vm)
            PadMode.Gestures -> {
                val actions = remember(vm) {
                    object : PadActions {
                        override val stepDp = 56f
                        override fun move(x: Int, y: Int) = vm.key(if (x > 0) TvKey.Right else if (x < 0) TvKey.Left else if (y > 0) TvKey.Down else TvKey.Up)
                        override fun tap() = vm.key(TvKey.Ok)
                        override fun longTap() = vm.extras.longPress(TvKey.Ok)
                        override fun scroll(steps: Int) { repeat(abs(steps).coerceAtMost(3)) { vm.key(if (steps > 0) TvKey.Up else TvKey.Down) } }
                    }
                }
                TouchPanel(actions, "Panel de gestos. Desliza para moverte y toca para aceptar")
                TvNote("Desliza para moverte y toca para OK. Mantén el dedo quieto para la pulsación larga. La banda de la derecha sube y baja.", Modifier.padding(top = 8.dp))
            }
            PadMode.Mouse -> MousePad(vm)
        }
        Keys(vm, Triple(TvKey.Back, AllThisIcons.Back, ""), Triple(TvKey.Home, AllThisIcons.Home, ""), Triple(TvKey.Menu, AllThisIcons.More, ""))
        Keys(vm, Triple(TvKey.VolumeDown, null, "Vol −"), Triple(TvKey.Mute, null, "Mudo"), Triple(TvKey.VolumeUp, null, "Vol +"))
        Keys(vm, Triple(TvKey.Previous, null, "|◀"), Triple(TvKey.Rewind, null, "«"), Triple(TvKey.PlayPause, AllThisIcons.Play, ""), Triple(TvKey.Forward, null, "»"), Triple(TvKey.Next, null, "▶|"))
    }
}

@Composable
private fun Dpad(vm: DeviceToolsController) {
    @Composable fun key(k: TvKey, symbol: String, strong: Boolean = false) = KeyCap(k.label, { vm.key(k) }, Modifier.size(72.dp).testTag("tecla-${k.name}"), null, symbol, strong)
    Column(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        key(TvKey.Up, "▲")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { key(TvKey.Left, "◀"); key(TvKey.Ok, "OK", strong = true); key(TvKey.Right, "▶") }
        key(TvKey.Down, "▼")
    }
}

/** Puntero de verdad en el TV, con el programa de scrcpy. Solo se envía al pulsar «Encender». */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MousePad(vm: DeviceToolsController) {
    val m = vm.mirror
    val s by m.state.collectOnUi()
    if (s.mode != MirrorMode.Mouse) {
        s.error?.let { TvNote(it, Modifier.padding(top = 8.dp).testTag("raton-error"), AllThisColors.Danger) }
        TvNote("Se copia en el TV un programa libre, scrcpy, que se borra solo. No se instala nada. Si tu TV no lo admite, usa «Gestos».", Modifier.padding(top = 8.dp))
        PrimaryButton("Encender el ratón", { m.start(MirrorMode.Mouse) }, Modifier.padding(top = 8.dp).testTag("raton-encender"))
    } else if (!s.live) {
        TvNote((s.status ?: "Preparando") + "…", Modifier.padding(top = 8.dp).testTag("raton-estado"), AllThisColors.Ink)
        SubtleButton("Cancelar", m::stop, Modifier.testTag("raton-parar"))
    } else s.session?.let { ses ->
        val actions = remember(ses) {
            object : PadActions {
                override val stepDp = 0f
                override fun move(x: Int, y: Int) = ses.mouseMove(x, y)
                override fun tap() = ses.mouseClick()
                override fun longTap() = ses.mouseHold(true)
                override fun scroll(steps: Int) = ses.mouseWheel(steps)
            }
        }
        TouchPanel(actions, "Panel del ratón. Desliza para mover el puntero y toca para hacer clic")
        TvNote("Desliza para mover el puntero y toca para hacer clic. La banda de la derecha, o dos dedos, suben y bajan la página.", Modifier.padding(top = 8.dp))
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KeyCap("Clic", { ses.mouseClick() }, Modifier.weight(1f).testTag("raton-clic"), symbol = "Clic", strong = true)
            KeyCap("Clic secundario", { ses.mouseClick(secondary = true) }, Modifier.weight(1f).testTag("raton-secundario"), symbol = "Clic 2")
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SubtleButton(if (s.holding) "Soltar" else "Arrastrar", { ses.mouseHold(!s.holding) }, Modifier.testTag("raton-arrastrar"))
            SubtleButton("Apagar el ratón", m::stop, Modifier.testTag("raton-parar"))
        }
        if (s.holding) TvNote("Botón apretado: desliza para arrastrar.", Modifier.testTag("raton-arrastrando"), AllThisColors.Ink)
    }
}

internal interface PadActions {
    /** Distancia de un paso, en puntos. 0: movimiento continuo. */
    val stepDp: Float
    fun move(x: Int, y: Int)
    fun tap()
    fun longTap()
    fun scroll(steps: Int)
}

/** Panel grande con su banda de desplazamiento a un lado. Lo que pasa dentro no mueve la pantalla. */
@Composable
private fun TouchPanel(a: PadActions, spoken: String) = Row(Modifier.fillMaxWidth().padding(top = 8.dp).height(280.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    val shape = RoundedCornerShape(20.dp)
    Box(Modifier.weight(1f).fillMaxHeight().clip(shape).background(AllThisColors.SageContainer).testTag("panel-tactil").semantics { contentDescription = spoken }.pointerInput(a) { pad(a) })
    Column(
        Modifier.width(52.dp).fillMaxHeight().clip(shape).background(AllThisColors.SurfaceSubtle).testTag("panel-banda").semantics { contentDescription = "Banda para subir y bajar" }.pointerInput(a) { strip(a) },
        verticalArrangement = Arrangement.SpaceBetween, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("▲", color = AllThisColors.InkSoft, modifier = Modifier.padding(12.dp)); Text("▼", color = AllThisColors.InkSoft, modifier = Modifier.padding(12.dp))
    }
}

private suspend fun PointerInputScope.strip(a: PadActions) = awaitEachGesture {
    val down = awaitFirstDown(); down.consume()
    var rest = 0f
    while (true) {
        val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
        c.consume()
        if (!c.pressed) break
        rest += c.position.y - c.previousPosition.y
        val n = (rest / 24.dp.toPx()).toInt()
        // Como al arrastrar la página con el dedo: hacia abajo, sube.
        if (n != 0) { rest -= n * 24.dp.toPx(); a.scroll(n) }
    }
}

/** Un dedo mueve, un toque corto acepta, uno largo mantiene y dos dedos desplazan. */
private suspend fun PointerInputScope.pad(a: PadActions) = awaitEachGesture {
    val down = awaitFirstDown(); down.consume()
    val slop = viewConfiguration.touchSlop
    var now = down.uptimeMillis
    var rest = Offset.Zero
    var travelled = 0f
    var wheel = 0f
    var fingers = 1
    var long = false
    while (true) {
        val still = fingers == 1 && travelled <= slop && !long
        val left = down.uptimeMillis + viewConfiguration.longPressTimeoutMillis - now
        val e = if (still) withTimeoutOrNull(left.coerceAtLeast(1)) { awaitPointerEvent() } else awaitPointerEvent()
        if (e == null) { long = true; a.longTap(); continue }
        now = e.changes.maxOf { it.uptimeMillis }
        val pressed = e.changes.filter { it.pressed }
        e.changes.forEach { it.consume() }
        if (pressed.isEmpty()) break
        fingers = maxOf(fingers, pressed.size)
        val c = pressed.first()
        val d = c.position - c.previousPosition
        travelled += abs(d.x) + abs(d.y)
        // También lo recorrido antes de saber que es un gesto: si no, uno corto se perdería.
        if (fingers == 1) rest += d
        if (pressed.size > 1) {
            wheel += d.y / 24.dp.toPx()
            val n = wheel.toInt(); wheel -= n
            if (n != 0) a.scroll(n)
        } else if (fingers == 1 && travelled > slop) {
            if (a.stepDp == 0f) {
                // En puntos y con los restos guardados: los movimientos lentos no se pierden.
                val x = (rest.x / density * 2f).roundToInt(); val y = (rest.y / density * 2f).roundToInt()
                rest -= Offset(x * density / 2f, y * density / 2f)
                a.move(x, y)
            } else {
                val step = a.stepDp.dp.toPx()
                while (maxOf(abs(rest.x), abs(rest.y)) >= step) {
                    if (abs(rest.x) >= abs(rest.y)) { val n = if (rest.x > 0) 1 else -1; a.move(n, 0); rest = Offset(rest.x - n * step, 0f) }
                    else { val n = if (rest.y > 0) 1 else -1; a.move(0, n); rest = Offset(0f, rest.y - n * step) }
                }
            }
        }
    }
    if (fingers == 1 && travelled <= slop && !long) a.tap()
}

@Composable
private fun KeyboardCard(vm: DeviceToolsController, p: TvPlusState) {
    var text by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }
    AllThisCard(Modifier.fillMaxWidth()) {
        TvHead("Teclado")
        TvNote("Escribe en el campo de texto que tenga abierto el TV, hasta ${TextInput.max} caracteres. Con tildes, ñ o emojis tarda unos segundos más: se pega usando el portapapeles del TV, que queda vacío.")
        AllThisTextField(text, { text = it; problem = null }, "Texto", Modifier.fillMaxWidth().testTag("devtools-texto"))
        problem?.let { TvNote(it, color = AllThisColors.Danger) }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(TvKey.Delete, TvKey.Enter).forEach { k -> SubtleButton(k.label, { vm.key(k) }, Modifier.testTag("tecla-${k.name}")) }
        }
        PrimaryButton("Enviar al TV", { problem = vm.sendText(text); if (problem == null) text = "" }, Modifier.padding(top = 8.dp).testTag("devtools-enviar-texto"))
        CurrentText(vm, p)
    }
}

/** Barra fija al pie en las demás pestañas: lo imprescindible del mando y la puerta al mando entero. */
@Composable
internal fun RemoteBar(vm: DeviceToolsController, open: Boolean) {
    Row(Modifier.fillMaxWidth().background(AllThisColors.Surface).padding(horizontal = 12.dp, vertical = 8.dp).testTag("barra-mando"), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        @Composable fun key(k: TvKey, icon: ImageVector?, symbol: String = "") = KeyCap(k.label, { vm.key(k) }, Modifier.weight(1f).testTag("barra-${k.name}"), icon, symbol)
        if (!open) {
            key(TvKey.Back, AllThisIcons.Back); key(TvKey.Home, AllThisIcons.Home); key(TvKey.PlayPause, AllThisIcons.Play)
            key(TvKey.VolumeDown, null, "−"); key(TvKey.VolumeUp, null, "+")
        }
        KeyCap(if (open) "Cerrar el mando" else "Abrir el mando", { vm.openRemote(!open) }, Modifier.weight(1f).testTag("barra-abrir"), if (open) null else AllThisIcons.Tv, if (open) "Cerrar el mando" else "", strong = true)
    }
}
