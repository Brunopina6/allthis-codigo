package com.allthis.ios.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangedIgnoreConsumed
import androidx.compose.ui.semantics.Role
import com.allthis.core.designsystem.theme.LocalVisualPrefs
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// Cómo responden al dedo los botones de Device Tools: vibración breve al bajar, y la cruceta y el OK se hunden. Los demás solo se oscurecen.

/** La vibración breve de Device Tools. La pone la pantalla, con «Respuesta háptica» ya mirada; fuera de ella no vibra nada. */
internal val LocalTvBuzz = staticCompositionLocalOf<() -> Unit> { {} }

/** Cuánto está hundido, de 0 a 1 (al volver puede pasarse un poco, como un muelle). */
internal class TvPush { val depth = Animatable(0f); val source = MutableInteractionSource() }

/**
 * Sigue al dedo. Un toque muy corto llega igualmente al fondo antes de volver: si no, no se vería.
 * [sinks]: vuelve con muelle; si no, es un cambio de tono. Con las animaciones apagadas, cambia de golpe.
 */
@Composable
internal fun rememberTvPush(sinks: Boolean): TvPush {
    val push = remember { TvPush() }; val moves by rememberUpdatedState(LocalVisualPrefs.current.animationsEnabled)
    LaunchedEffect(push) {
        var job: Job? = null
        push.source.interactions.collect { i -> when (i) {
            is PressInteraction.Press -> { job?.cancel(); job = launch { if (moves) push.depth.animateTo(1f, tween(if (sinks) 70 else 40)) else push.depth.snapTo(1f) } }
            is PressInteraction.Release, is PressInteraction.Cancel -> { val down = job
                job = launch { down?.join(); if (!moves) push.depth.snapTo(0f) else push.depth.animateTo(0f, if (sinks) spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium / 2) else tween(150)) } }
        } }
    }
    return push
}

/**
 * Toque con vibración. [early]: vibra al bajar el dedo, como un mando; en las listas que se deslizan, al soltar, para que no vibre quien solo quiere moverse por ellas.
 * Quien pulsa con VoiceOver no baja el dedo: también vibra. Una sola vez por toque: quien recibe [onClick] no vuelve a vibrar.
 */
@Composable
internal fun Modifier.tvTap(push: TvPush, enabled: Boolean = true, early: Boolean = true, onClick: () -> Unit): Modifier {
    val buzz by rememberUpdatedState(LocalTvBuzz.current); val can by rememberUpdatedState(enabled); val felt = remember { booleanArrayOf(false) }
    // Dentro de algo que se desliza, `clickable` avisa tarde de que se ha apretado, incluso después del toque: el dedo se sigue aquí.
    val finger = if (!early) Modifier else Modifier.pointerInput(push) { awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false); if (!can) return@awaitEachGesture
        val press = PressInteraction.Press(Offset.Zero); felt[0] = true; push.source.tryEmit(press); buzz()
        // `clickable` ya se queda con el «dedo abajo»: solo lo suelta quien se lleve un movimiento, como la lista al deslizarse.
        try { do { val e = awaitPointerEvent(PointerEventPass.Final) } while (e.changes.any { it.pressed } && e.changes.none { it.isConsumed && it.pressed && it.positionChangedIgnoreConsumed() }) } finally { felt[0] = false; push.source.tryEmit(PressInteraction.Release(press)) }
    } }
    val own = remember { MutableInteractionSource() }
    return this.then(finger).clickable(if (early) own else push.source, null, enabled, role = Role.Button) { if (!felt[0]) buzz(); onClick() }
}

/** Un botón normal: mientras está pulsado se oscurece entero, letra incluida (en uno negro, el fondo solo no se notaría). No cambia de tamaño. */
@Composable
internal fun Modifier.tvButton(enabled: Boolean = true, early: Boolean = true, onClick: () -> Unit): Modifier {
    val push = rememberTvPush(false)
    return drawWithContent { drawContent(); val d = push.depth.value; if (d > 0f) drawRect(Color.Black, alpha = 0.3f * d.coerceAtMost(1f)) }.tvTap(push, enabled, early, onClick)
}
