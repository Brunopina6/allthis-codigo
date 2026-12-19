package com.allthis.ios.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.adb.MirrorMode
import com.allthis.ios.adb.ScrcpyControl.Touch
import com.allthis.ios.adb.TvMirror
import com.allthis.ios.adb.VideoFeed
import kotlin.math.abs
import kotlin.math.roundToInt

/** ¿Se puede ver vídeo aquí? En el iPhone, sí; en el ordenador de pruebas no hay descodificador. */
internal expect val canShowVideo: Boolean

/** Dibuja el vídeo que llega a [feed]. Los toques los recoge quien la pone, no ella. */
@Composable
internal expect fun TvVideo(feed: VideoFeed, modifier: Modifier)

@Composable
private fun Nota(text: String, modifier: Modifier = Modifier, color: Color = AllThisColors.InkSoft) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = color, modifier = modifier.padding(top = 4.dp))

/** «En directo»: la pantalla del TV en el iPhone, tocándola, o el iPhone como ratón. Se apaga al cambiar de pestaña, desconectar o salir. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MirrorTab(m: TvMirror) {
    val s by m.state.collectOnUi()
    AllThisCard(Modifier.fillMaxWidth().testTag("directo")) {
        Text("Pantalla y ratón en directo", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
        s.error?.let { Nota(it, Modifier.testTag("directo-error"), AllThisColors.Danger) }
        when {
            s.mode == null -> {
                Nota("Se copia en el TV un programa libre, scrcpy, que se borra solo. No se instala nada. La imagen va por tu Wi-Fi, no se guarda y no lleva sonido. Las películas y la TV de pago pueden salir en negro.")
                Nota("Sin probar todavía en un televisor real. Puede que el TV te pida permiso otra vez.")
                FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton("Ver la pantalla", { m.start(MirrorMode.Screen) }, Modifier.testTag("directo-ver"))
                    SubtleButton("Usar como ratón", { m.start(MirrorMode.Mouse) }, Modifier.testTag("directo-raton"))
                }
            }
            !s.live -> {
                Nota((s.status ?: "Preparando") + "…", Modifier.testTag("directo-estado"), AllThisColors.Ink)
                SubtleButton("Cancelar", m::stop, Modifier.testTag("directo-parar"))
            }
            s.mode == MirrorMode.Screen -> {
                Nota("Toca o arrastra sobre la imagen, como si fuera la pantalla del TV. Para moverte por los menús va mejor el mando.")
                val w = s.width.coerceAtLeast(1); val h = s.height.coerceAtLeast(1)
                Box(
                    Modifier.padding(top = 8.dp).fillMaxWidth().aspectRatio(w.toFloat() / h).clip(RoundedCornerShape(12.dp)).background(Color.Black).testTag("directo-imagen")
                        .semantics { contentDescription = "Pantalla del televisor en directo" },
                ) {
                    if (canShowVideo) TvVideo(m.feed, Modifier.fillMaxSize()) else Text("Vídeo $w × $h", color = Color.White, modifier = Modifier.align(Alignment.Center))
                    // Encima del vídeo: los toques son de Compose y no mueven la lista.
                    Box(Modifier.fillMaxSize().pointerInput(m) { tvTouches(m) })
                }
                SubtleButton("Parar", m::stop, Modifier.testTag("directo-parar"))
            }
            else -> {
                Nota("Desliza para mover el puntero y toca para hacer clic. Con dos dedos, sube y baja la página.")
                Box(
                    Modifier.padding(top = 8.dp).fillMaxWidth().height(240.dp).clip(RoundedCornerShape(20.dp)).background(AllThisColors.SageContainer).testTag("directo-panel")
                        .semantics { contentDescription = "Panel del ratón. Desliza para mover el puntero y toca para hacer clic" }.pointerInput(m) { touchpad(m) },
                )
                FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton("Clic", { m.mouseClick() }, Modifier.testTag("raton-clic"))
                    SubtleButton("Clic secundario", { m.mouseClick(secondary = true) }, Modifier.testTag("raton-secundario"))
                    SubtleButton("Subir", { m.mouseWheel(1) }, Modifier.testTag("raton-subir"))
                    SubtleButton("Bajar", { m.mouseWheel(-1) }, Modifier.testTag("raton-bajar"))
                    SubtleButton("Parar", m::stop, Modifier.testTag("directo-parar"))
                }
            }
        }
    }
}

/** Un dedo sobre la imagen, tal cual. Siempre termina soltando, también si el gesto se interrumpe. */
private suspend fun PointerInputScope.tvTouches(m: TvMirror) = awaitEachGesture {
    val down = awaitFirstDown()
    down.consume()
    var at = down.position
    fun send(a: Touch) = m.touch(a, at.x / size.width.coerceAtLeast(1), at.y / size.height.coerceAtLeast(1))
    send(Touch.Down)
    try {
        while (true) {
            val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
            c.consume()
            if (!c.pressed) break
            if (c.position != at) { at = c.position; send(Touch.Move) }
        }
    } finally { send(Touch.Up) }
}

/** Panel: un dedo mueve, un toque corto hace clic y dos dedos giran la rueda. */
private suspend fun PointerInputScope.touchpad(m: TvMirror) = awaitEachGesture {
    val down = awaitFirstDown()
    down.consume()
    val slop = viewConfiguration.touchSlop
    var rest = Offset.Zero
    var travelled = 0f
    var wheel = 0f
    var fingers = 1
    while (true) {
        val e = awaitPointerEvent()
        val pressed = e.changes.filter { it.pressed }
        e.changes.forEach { it.consume() }
        if (pressed.isEmpty()) break
        fingers = maxOf(fingers, pressed.size)
        val c = pressed.first()
        val d = c.position - c.previousPosition
        travelled += abs(d.x) + abs(d.y)
        if (pressed.size > 1) {
            wheel += d.y / 24.dp.toPx()
            val n = wheel.toInt(); wheel -= n
            m.mouseWheel(n)
        } else if (fingers == 1 && travelled > slop) {
            // En puntos y con los restos guardados: los movimientos lentos no se pierden.
            rest += d / density * 2f
            val x = rest.x.roundToInt(); val y = rest.y.roundToInt()
            rest -= Offset(x.toFloat(), y.toFloat())
            m.mouseMove(x, y)
        }
    }
    if (fingers == 1 && travelled <= slop) m.mouseClick()
}
