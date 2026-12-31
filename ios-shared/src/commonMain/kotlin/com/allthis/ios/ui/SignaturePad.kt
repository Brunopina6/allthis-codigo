package com.allthis.ios.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.theme.AllThisColors

private val SignatureInk = Color(0xFF1A1F33)

/** Copia de la de Android (feature-tools). Recuadro blanco donde se dibuja la firma con el dedo. Los trazos quedan en [strokes] (en píxeles). */
@Composable
fun SignaturePad(strokes: SnapshotStateList<List<Offset>>, strokeWidth: Dp, modifier: Modifier = Modifier) {
    var current by remember { mutableStateOf<List<Offset>>(emptyList()) }
    Box(
        modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(16.dp)).background(Color.White)
            .border(1.dp, AllThisColors.Outline, RoundedCornerShape(16.dp))
            .semantics { contentDescription = "Recuadro para dibujar la firma" },
    ) {
        if (strokes.isEmpty() && current.isEmpty()) {
            Text("Firma aquí con el dedo", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkMuted, modifier = Modifier.align(Alignment.Center))
        }
        // Línea de base, como en un papel.
        Box(Modifier.align(Alignment.BottomCenter).padding(start = 24.dp, end = 24.dp, bottom = 36.dp).fillMaxWidth().height(1.dp).background(AllThisColors.Outline))
        Canvas(
            Modifier.fillMaxSize().pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    val stroke = mutableListOf(down.position)
                    current = stroke.toList()
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (!ch.pressed) break
                        val p = ch.position
                        if (p.x in 0f..size.width.toFloat() && p.y in 0f..size.height.toFloat()) stroke += p
                        ch.consume()
                        current = stroke.toList()
                    }
                    strokes += stroke.toList()
                    current = emptyList()
                }
            },
        ) {
            val w = strokeWidth.toPx()
            (strokes + listOf(current)).forEach { s ->
                when {
                    s.isEmpty() -> Unit
                    s.size == 1 -> drawCircle(SignatureInk, w / 2, s[0])
                    else -> {
                        val path = Path().apply {
                            moveTo(s[0].x, s[0].y)
                            for (i in 1 until s.size) {
                                val a = s[i - 1]; val b = s[i]
                                quadraticTo(a.x, a.y, (a.x + b.x) / 2, (a.y + b.y) / 2)
                            }
                            lineTo(s.last().x, s.last().y)
                        }
                        roundJoins(); drawPath(path, SignatureInk, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                }
            }
        }
    }
}
