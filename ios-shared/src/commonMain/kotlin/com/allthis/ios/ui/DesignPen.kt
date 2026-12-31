package com.allthis.ios.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.Pen
import com.allthis.ios.data.PenKind
import kotlin.math.roundToInt

/** Encima del lienzo mientras se dibuja a mano: un dedo pinta; si llega otro, ese trazo no cuenta. [onStroke] lo da en píxeles del diseño, al levantar el dedo. */
@Composable
internal fun PenLayer(p: DesignPage, pen: Pen, margin: Dp, modifier: Modifier = Modifier, onTouch: (Boolean) -> Unit = {}, onStroke: (List<Pair<Float, Float>>) -> Unit) {
    val page by rememberUpdatedState(p); val stroke by rememberUpdatedState(onStroke); val touch by rememberUpdatedState(onTouch); val now = remember { mutableStateListOf<Offset>() }
    Canvas(modifier.pointerInput(Unit) {
        awaitEachGesture { val down = awaitFirstDown(requireUnconsumed = false); down.consume(); touch(true)
            try { val f = DesignFrame(page, Size(size.width.toFloat(), size.height.toFloat()), margin.toPx()); now.clear(); now += f.toDesign(down.position); var one = true
                while (true) { val ev = awaitPointerEvent(); val c = ev.changes.firstOrNull { it.id == down.id }
                    // Si el sistema corta el toque (una llamada), llega ya gastado.
                    if (ev.changes.size > 1 || c == null || c.isConsumed) { one = false; now.clear() }
                    if (one && c != null && c.pressed) { c.historical.forEach { now += f.toDesign(it.position) }; now += f.toDesign(c.position) }
                    ev.changes.forEach { it.consume() }; if (ev.changes.none { it.pressed }) break }
                val done = now.map { it.x to it.y }; now.clear(); if (one && done.isNotEmpty()) stroke(done)
            } finally { now.clear(); touch(false) } }
    }.semantics { contentDescription = "Zona para dibujar con el dedo. Para poner algo sin dibujar, usa Elementos o Formas." }.testTag("lapiz-lienzo")) {
        if (now.isEmpty()) return@Canvas; val f = DesignFrame(p, size, margin.toPx()); val color = Color(pen.color); val wide = pen.width(p) * f.k
        clipRect(f.left, f.top, f.left + p.width * f.k, f.top + p.height * f.k) {
            val at = now.map { f.toScreen(it.x, it.y) }
            if (at.size == 1) drawCircle(color, wide / 2, at[0], alpha = pen.kind.opacity)
            else { roundJoins(); drawPath(Path().apply { moveTo(at[0].x, at[0].y); at.drop(1).forEach { lineTo(it.x, it.y) } }, color, pen.kind.opacity, Stroke(wide, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
        }
    }
}

/** Con qué se dibuja. */
@Composable
internal fun PenPanel(p: DesignPage, pen: Pen, used: List<Long>, any: Boolean, onPen: (Pen) -> Unit, done: () -> Unit) {
    PrimaryButton(if (any) "Listo" else "Dejar de dibujar", done, Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("lapiz-listo"), icon = AllThisIcons.Check)
    ToolChips(PenKind.entries, pen.kind, { it.label }, { "lapiz-${it.name.lowercase()}" }, { k -> onPen(pen.copy(kind = k, part = if (k == pen.kind) pen.part else if (k == PenKind.MARKER) 0.04f else Pen().part, color = if (k == PenKind.MARKER && pen.color == Pen().color) 0xFFF4C430 else pen.color)) })
    EditorSlider("Grosor", pen.part, Pen.THIN..Pen.THICK, "${pen.width(p).roundToInt().coerceAtLeast(1)} px", Pen().part, "lapiz-grosor", { onPen(pen.copy(part = it)) }, {}, reset = null, step = 0.002f)
    Swatches(pen.color, false, used, "lapiz-color") { c -> if (c != null) onPen(pen.copy(color = c)) }
    DesignHint("Dibuja con un dedo. Deshacer quita el último trazo. Al cambiar de color o de grosor empieza otro dibujo, que luego se mueve por separado.")
}
