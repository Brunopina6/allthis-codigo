package com.allthis.ios.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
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
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.LocalBackOverrides
import com.allthis.ios.adb.DeviceToolsController
import com.allthis.ios.adb.MirrorMode
import com.allthis.ios.adb.PadMode
import com.allthis.ios.adb.TextInput
import com.allthis.ios.adb.TvKey
import com.allthis.ios.adb.TvPlusState
import com.allthis.ios.data.Store
import kotlin.math.abs
import kotlin.math.roundToInt

/** Tecla con símbolo: ocupa su parte de la fila y nunca menos de 48 puntos de alto. */
@Composable
private fun KeyCap(name: String, onClick: () -> Unit, modifier: Modifier, icon: ImageVector? = null, symbol: String = "", strong: Boolean = false) {
    Box(
        modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(16.dp)).background(if (strong) AllThisColors.SageContainer else AllThisColors.SurfaceSubtle)
            .tvButton(onClick = onClick).semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) {
        val color = if (strong) AllThisColors.SageDeep else AllThisColors.Ink
        if (icon != null) Icon(icon, null, tint = color, modifier = Modifier.size(24.dp))
        else Text(symbol, color = color, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), textAlign = TextAlign.Center, maxLines = 1)
    }
}

/** El hueco del mando para el dedo: touchpad o ratón, de [high] de alto. */
@Composable
internal fun TvTouchArea(vm: DeviceToolsController, p: PadMode, high: Dp) { if (p == PadMode.Mouse) MousePad(vm, high) else {
    val actions = remember(vm) {
        object : PadActions {
            override val stepDp = 56f
            override fun move(x: Int, y: Int) = vm.key(if (x > 0) TvKey.Right else if (x < 0) TvKey.Left else if (y > 0) TvKey.Down else TvKey.Up)
            override fun tap() = vm.key(TvKey.Ok)
            override fun longTap() = vm.extras.longPress(TvKey.Ok)
            override fun scroll(steps: Int) { repeat(abs(steps).coerceAtMost(3)) { vm.key(if (steps > 0) TvKey.Up else TvKey.Down) } }
        }
    }
    TouchPanel(actions, "Panel de gestos. Desliza para moverte y toca para aceptar", "Desliza para moverte, toca para elegir. Mantén el dedo quieto para la pulsación larga", high)
} }

/** Puntero de verdad en el TV, con el programa de scrcpy. Solo se envía al pulsar «Encender». */
@Composable
internal fun MousePad(vm: DeviceToolsController, high: Dp = 340.dp) {
    val m = vm.mirror
    val s by m.state.collectOnUi()
    val card = Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(AllThisColors.Surface).padding(18.dp)
    val ses = s.session
    if (s.mode != MirrorMode.Mouse) Column(card) {
        s.error?.let { TvNote(it, Modifier.padding(bottom = 8.dp).testTag("raton-error"), AllThisColors.Danger) }
        TvNote("Mueve un puntero de verdad en el TV. Para eso se copia allí un programa libre, scrcpy, que se borra solo. No se instala nada. Si tu TV no lo admite, usa «Touchpad».")
        TvFill("Encender el ratón", "raton-encender", Modifier.padding(top = 12.dp)) { m.start(MirrorMode.Mouse) }
    } else if (!s.live || ses == null) Column(card) {
        TvNote((s.status ?: "Preparando") + "…", Modifier.testTag("raton-estado"), AllThisColors.Ink)
        TvLink("Cancelar", "raton-parar", AllThisColors.Ink, onClick = m::stop)
    } else Column {
        val actions = remember(ses) {
            object : PadActions {
                override val stepDp = 0f
                override fun move(x: Int, y: Int) = ses.mouseMove(x, y)
                override fun tap() = ses.mouseClick()
                override fun longTap() = ses.mouseHold(true)
                override fun scroll(steps: Int) = ses.mouseWheel(steps)
            }
        }
        TouchPanel(actions, "Panel del ratón. Desliza para mover el puntero y toca para hacer clic", if (s.holding) "Botón apretado: desliza para arrastrar" else "Desliza para mover el cursor, toca para hacer clic", (high - 106.dp).coerceAtLeast(170.dp))
        TvMouseKeys(s.holding, { ses.mouseClick() }, { ses.mouseClick(secondary = true) }) { ses.mouseHold(!s.holding) }
        Box(Modifier.padding(top = 7.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(AllThisColors.Surface), contentAlignment = Alignment.Center) { TvLink("Apagar el ratón", "raton-parar", AllThisColors.Ink, onClick = m::stop) }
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

/** Panel grande con su banda de desplazamiento a un lado. Lo que pasa dentro no mueve la pantalla ni cuenta como el gesto de volver. */
@Composable
private fun TouchPanel(a: PadActions, spoken: String, text: String, high: Dp) { val back = LocalBackOverrides.current
    fun Modifier.finger(run: suspend PointerInputScope.() -> Unit) = pointerInput(a) { try { run() } finally { back.busy = false } }.pointerInput(a) { awaitEachGesture { awaitFirstDown(false, PointerEventPass.Initial); back.busy = true; try { do { val e = awaitPointerEvent(PointerEventPass.Final) } while (e.changes.any { it.pressed }) } finally { back.busy = false } } }
    Row(Modifier.fillMaxWidth().height(high), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        TvPadFace(text, Modifier.weight(1f).fillMaxHeight().testTag("panel-tactil").semantics { contentDescription = spoken }.finger { pad(a) })
        Column(
            Modifier.width(46.dp).fillMaxHeight().clip(RoundedCornerShape(23.dp)).background(AllThisColors.Surface).testTag("panel-banda").semantics { contentDescription = "Banda para subir y bajar" }.finger { strip(a) },
            verticalArrangement = Arrangement.SpaceBetween, horizontalAlignment = Alignment.CenterHorizontally,
        ) { Icon(Icons.Outlined.KeyboardArrowUp, null, tint = AllThisColors.InkSoft, modifier = Modifier.padding(top = 12.dp)); Icon(Icons.Outlined.KeyboardArrowDown, null, tint = AllThisColors.InkSoft, modifier = Modifier.padding(bottom = 12.dp)) }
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
internal fun KeyboardCard(vm: DeviceToolsController, p: TvPlusState, store: Store) {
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
        DictateButton(store, "tv-dictar", { text = it.take(TextInput.max); problem = null }, { problem = it }, "Device Tools")
        TvNote("Dictar usa el micrófono del iPhone y pone el texto aquí para que lo revises antes de enviarlo. No abre el asistente del TV. La grabación se guarda en la Grabadora.")
        PrimaryButton("Enviar al TV", { problem = vm.sendText(text); if (problem == null) text = "" }, Modifier.padding(top = 8.dp).testTag("devtools-enviar-texto"))
        CurrentText(vm, p)
    }
}

/** Barra fija al pie dentro de cada herramienta: lo imprescindible del mando y la puerta al mando entero. */
@Composable
internal fun RemoteBar(vm: DeviceToolsController, open: Boolean, gap: Dp = 0.dp) {
    Row(Modifier.fillMaxWidth().background(AllThisColors.Surface).padding(horizontal = 12.dp, vertical = 8.dp).padding(bottom = gap).testTag("barra-mando"), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        @Composable fun key(k: TvKey, icon: ImageVector?, symbol: String = "") = KeyCap(k.label, { vm.key(k, felt = true) }, Modifier.weight(1f).testTag("barra-${k.name}"), icon, symbol)
        if (!open) {
            key(TvKey.Back, AllThisIcons.Back); key(TvKey.Home, AllThisIcons.Home); key(TvKey.PlayPause, AllThisIcons.Play)
            key(TvKey.VolumeDown, null, "−"); key(TvKey.VolumeUp, null, "+")
        }
        KeyCap(if (open) "Cerrar el mando" else "Abrir el mando", { vm.openRemote(!open) }, Modifier.weight(1f).testTag("barra-abrir"), if (open) null else AllThisIcons.Tv, if (open) "Cerrar el mando" else "", strong = true)
    }
}
