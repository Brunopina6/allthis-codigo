package com.allthis.ios.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.InvertColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.MaskKey
import com.allthis.ios.data.MaskShape
import com.allthis.ios.data.VideoMask
import com.allthis.ios.data.VideoTop
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/** Ver solo lo que queda dentro de una forma, o solo lo de fuera. Se coloca con el dedo en su imagen o con los mandos. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MaskPanel(desk: VideoDesk, t: VideoTop) {
    val m = t.mask; val shot by topShot(desk, t)
    ToolChips(listOf<MaskShape?>(null) + MaskShape.entries, m?.shape, { it?.label ?: "Ninguna" }, { "mascara-${it?.name?.lowercase() ?: "ninguna"}" }, { s -> desk.tuneTop { it.copy(mask = s?.let { n -> it.mask?.copy(shape = n) ?: VideoMask(n) }) }; desk.settle() }, says = { it?.let { s -> "Máscara: ${s.label}" } ?: "Sin máscara" })
    if (m == null) return Aside("Elige una forma: de este vídeo se verá solo lo que quede dentro, y alrededor, el de debajo.", "mascara-nota")
    MaskPad(desk, t, m, shot?.getOrNull()?.img)
    Aside("Muévela con el dedo sobre la imagen. Con dos, cambia de tamaño y gira." + if (t.border > 0f) " El marco sigue su forma." else "", "mascara-nota")
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SubtleButton(if (m.out) "Ver lo de dentro" else "Ver lo de fuera", { desk.tuneTop { it.copy(mask = it.mask?.copy(out = !m.out)) }; desk.settle() }, Modifier.heightIn(min = 48.dp).testTag("mascara-invertir"), icon = Icons.Outlined.InvertColors)
        SubtleButton("Restablecer", { desk.tuneTop { it.copy(mask = it.mask?.fresh()) }; desk.settle() }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Restablecer la máscara, con la misma forma" }.testTag("mascara-restablecer"), icon = AllThisIcons.Refresh, enabled = m != m.fresh())
    }
    fun tune(f: (VideoMask) -> VideoMask) = desk.tuneTop { x -> x.copy(mask = x.mask?.let(f)) }
    EditorSlider("Borde suave", m.soft, 0f..1f, "${(m.soft * 100).roundToInt()} %", 0f, "mascara-borde", { v -> tune { it.copy(soft = v) } }, desk::settle, step = 0.05f)
    if (m.shape.sized) EditorSlider(if (m.shape.wide) "Tamaño" else "Grosor", m.size, VideoMask.SMALL..VideoMask.BIG, "${(m.size * 100).roundToInt()} %", VideoMask.SIZE, "mascara-tamano", { v -> tune { it.copy(size = v) } }, desk::settle, reset = "Normal", resetLabel = "Tamaño normal de la máscara", step = 0.05f)
    // Con la raíz, la mitad del mando es tan ancha como alta, y cada lado llega igual de lejos.
    if (m.shape.wide) { val most = VideoMask.STRETCH; EditorSlider("Anchura", stretchOf(m.wide), -1f..1f, if (m.wide >= 1f) "${(m.wide * 100).roundToInt()} %" else "${max(1, (m.wide * 100).roundToInt())} %", 0f, "mascara-ancho", { v -> tune { it.copy(wide = wideOf(v, most)) } }, desk::settle, reset = "Normal", resetLabel = "Anchura normal de la máscara", step = 0.05f) }
    EditorSlider("Giro", m.angle, -180f..180f, "${m.angle.roundToInt()}°", 0f, "mascara-giro", { v -> tune { it.copy(angle = v.roundToInt().toFloat()) } }, desk::settle, step = 1f)
    EditorSlider("Izquierda o derecha", m.x, 0f..1f, "${(m.x * 100).roundToInt()} %", 0.5f, "mascara-x", { v -> tune { it.copy(x = v) } }, desk::settle, reset = "Centrar", resetLabel = "Centrar la máscara a lo ancho", step = 0.01f)
    EditorSlider("Arriba o abajo", m.y, 0f..1f, "${(m.y * 100).roundToInt()} %", 0.5f, "mascara-y", { v -> tune { it.copy(y = v) } }, desk::settle, reset = "Centrar", resetLabel = "Centrar la máscara a lo alto", step = 0.01f)
}
/** De 1/[most] a [most] veces, repartido por igual a los dos lados del centro del mando. */
internal fun wideOf(v: Float, most: Float = VideoMask.STRETCH): Float = if (abs(v) < 0.01f) 1f else kotlin.math.exp(v * kotlin.math.ln(most))
internal fun stretchOf(wide: Float, most: Float = VideoMask.STRETCH): Float = (kotlin.math.ln(wide) / kotlin.math.ln(most)).coerceIn(-1f, 1f)

/** Su imagen, con lo que no se ve oscurecido. Sin imagen, la forma sobre un fondo liso. */
@Composable
private fun MaskPad(desk: VideoDesk, t: VideoTop, m: VideoMask, img: ImageBitmap?) {
    val (w, h) = desk.sizeOf(t) ?: return; val ratio = (w / max(1f, h)).coerceIn(0.2f, 5f); val turns = t.clip.turns; val flip = t.clip.flip
    val veil = remember(m, ratio) { MaskKey.of(m, w, h).map.sheet(most = 220).let { s -> alphaImage(s.w, s.h, ByteArray(s.alpha.size) { (255 - (s.alpha[it].toInt() and 255)).toByte() }) } }
    val move by rememberUpdatedState<(Float, Float, Float, Float) -> Unit> { dx, dy, zoom, turn -> desk.tuneTop { it.copy(mask = it.mask?.moved(dx, dy, zoom, turn)) } }; val done by rememberUpdatedState(desk::settle); val back = AllThisColors.Sage
    Box(Modifier.fillMaxWidth().padding(horizontal = 40.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.heightIn(max = 160.dp).aspectRatio(ratio, matchHeightConstraintsFirst = ratio < 1.6f).clip(RoundedCornerShape(10.dp)).pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false); var off = Offset.Zero; var on = false
            do { val e = awaitPointerEvent(); val two = e.changes.count { it.pressed } > 1; val pan = e.calculatePan(); off += pan
                // Un toque no la mueve; el primer paso ya lleva lo recorrido.
                if (!on && (two || off.getDistance() > viewConfiguration.touchSlop)) { on = true; if (off != pan) move((off - pan).x / size.width, (off - pan).y / size.height, 1f, 0f) }
                if (on) { move(pan.x / size.width, pan.y / size.height, if (two) e.calculateZoom() else 1f, if (two) e.calculateRotation() else 0f); e.changes.forEach { it.consume() } }
            } while (e.changes.any { it.pressed }); if (on) done() } }
            .semantics { contentDescription = "Su imagen, con la máscara. Se mueve con el dedo o con los mandos de abajo." }.testTag("mascara-imagen")) {
            val all = IntSize(size.width.roundToInt(), size.height.roundToInt())
            if (img == null) drawRect(back) else withTransform({ if (flip) scale(-1f, 1f); rotate(90f * turns) }) { val odd = turns % 2 == 1; val dw = if (odd) all.height else all.width; val dh = if (odd) all.width else all.height; drawImage(img, dstOffset = IntOffset((all.width - dw) / 2, (all.height - dh) / 2), dstSize = IntSize(dw, dh)) }
            drawImage(veil, dstSize = all, alpha = 0.72f, colorFilter = ColorFilter.tint(Color.Black))
        }
    }
}
