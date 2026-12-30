package com.allthis.ios.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.DesignBox
import com.allthis.ios.data.DesignKind
import com.allthis.ios.data.LayerCut
import com.allthis.ios.data.LayerPose
import com.allthis.ios.data.LoopKind
import com.allthis.ios.data.MotionPart
import com.allthis.ios.data.MotionKind
import com.allthis.ios.data.VideoMotion
import com.allthis.ios.data.VideoTime
import com.allthis.ios.data.endOf
import com.allthis.ios.data.motionAll
import com.allthis.ios.data.startOf
import com.allthis.ios.data.units
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** Cómo entra, se mueve y se va lo elegido. Al tocar una, se reproduce ese rato. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LayerMotionPanel(desk: VideoDesk, layers: LayerDesk) {
    val u = desk.unit(layers) ?: return Aside("Elige algo de lo que va encima para animarlo.", "capa-sin-elegir")
    val m = u.span.motion ?: VideoMotion(); val page = layers.page(); val words = page.items.any { it.id in u.ids && it.kind == DesignKind.TEXT && it.text.isNotBlank() }
    var part by remember(desk) { mutableStateOf(if (m.enter == null && m.loop != null) MotionPart.LOOP else if (m.enter == null && m.leave != null) MotionPart.LEAVE else MotionPart.ENTER) }; val taste = rememberTaste(desk)
    fun set(f: (VideoMotion) -> VideoMotion) { taste.rest(); desk.animate(u.id, f) }
    fun see() = taste.play { desk.watchLayer(u.id, part) }
    fun choose(f: (VideoMotion) -> VideoMotion, watch: Boolean) { set(f); desk.settle(); if (watch) see() }
    ToolChips(MotionPart.entries, part, { it.label }, { "animacion-${it.name.lowercase()}" }, { taste.rest(); part = it })
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp).testTag("animaciones"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (part == MotionPart.LOOP) { MotionTile("Ninguna", "ninguna", m.loop == null, null) { choose({ it.copy(loop = null) }, false) }
            LoopKind.entries.filter { words || it.part == null }.forEach { k -> MotionTile(k.label, k.name.lowercase(), m.loop == k, VideoMotion(loop = k)) { choose({ it.copy(loop = k) }, true) } }
        } else { val out = part == MotionPart.LEAVE; val now = if (out) m.leave else m.enter
            MotionTile("Ninguna", "ninguna", now == null, null) { choose({ if (out) it.leaving(null) else it.entering(null) }, false) }
            MotionKind.entries.filter { words || it.part == null }.forEach { k -> MotionTile(if (out) k.out else k.label, k.name.lowercase(), now == k, if (out) VideoMotion(leave = k) else VideoMotion(enter = k)) { choose({ if (out) it.leaving(k) else it.entering(k) }, true) } } }
    }
    val long = desk.edit.endOf(u.span) - desk.edit.startOf(u.span); val (a, b) = m.times(long); fun tenth(v: Float) = (v / VideoTime.SECOND * 10).roundToInt() * (VideoTime.SECOND / 10)
    val now = when (part) { MotionPart.ENTER -> m.enter != null; MotionPart.LOOP -> m.loop != null; MotionPart.LEAVE -> m.leave != null }
    val span = VideoMotion.LEAST.toFloat()..VideoMotion.MOST.toFloat()
    if (now) when (part) {
        MotionPart.ENTER -> EditorSlider("Lo que tarda en entrar", m.enterLong.toFloat(), span, VideoTime.text(m.enterLong), VideoMotion.usual(m.enter).toFloat(), "animacion-tarda", { v -> set { it.copy(enterLong = tenth(v)) } }, desk::settle, reset = "Normal", resetLabel = "Lo que tarda, normal")
        MotionPart.LEAVE -> EditorSlider("Lo que tarda en irse", m.leaveLong.toFloat(), span, VideoTime.text(m.leaveLong), VideoMotion.usual(m.leave).toFloat(), "animacion-tarda", { v -> set { it.copy(leaveLong = tenth(v)) } }, desk::settle, reset = "Normal", resetLabel = "Lo que tarda, normal")
        MotionPart.LOOP -> EditorSlider("Ritmo", m.pace, VideoMotion.SLOW..VideoMotion.FAST, times(m.pace), 1f, "animacion-ritmo", { v -> set { it.copy(pace = (v * 20).roundToInt() / 20f) } }, desk::settle, reset = "Normal", resetLabel = "Ritmo normal")
    }
    if (part != MotionPart.LOOP && now && (a < m.enterLong && m.enter != null || b < m.leaveLong && m.leave != null)) Aside("Se ve poco tiempo: la entrada dura ${VideoTime.text(a)} y la salida, ${VideoTime.text(b)}.", "animacion-justa")
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (now || desk.playing) SubtleButton(if (desk.playing) "Parar" else "Ver", { if (desk.playing) taste.stop() else see() }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = if (desk.playing) "Parar" else "Ver la animación" }.testTag("animacion-ver"), icon = if (desk.playing) AllThisIcons.Pause else AllThisIcons.Play)
        if (desk.edit.units.size > 1) SubtleButton("Igual en todo", { taste.rest(); desk.animateAll(u.id) }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "La misma animación en todo lo que va encima" }.testTag("animacion-todas"), enabled = desk.edit.motionAll(u.id) != desk.edit)
    }
    Aside("Parado, lo que eliges se ve quieto y entero para poder cambiarlo. En marcha y en el vídeo exportado, se anima." + if (part == MotionPart.LOOP && m.loop == LoopKind.BLINK) " El parpadeo nunca pasa de tres por segundo." else "", "animacion-nota")
}

/** Una animación, con lo que hace de verdad en tres momentos: los primeros, más claros. */
@Composable
private fun MotionTile(name: String, key: String, on: Boolean, m: VideoMotion?, onClick: () -> Unit) {
    val ui = LocalUiContext.current; val near = remember { BringIntoViewRequester() }; LaunchedEffect(on) { if (on) withContext(ui) { near.bringIntoView() } }
    val ink = AllThisColors.SageDark; val soft = AllThisColors.InkSoft
    Column(Modifier.bringIntoViewRequester(near).widthIn(min = 88.dp, max = 130.dp).studioKey(on).pressable(onClick = onClick).semantics(mergeDescendants = true) { contentDescription = name; role = Role.Button; selected = on }.padding(8.dp).testTag("animacion-$key"),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Canvas(Modifier.size(72.dp, 48.dp).clip(RoundedCornerShape(8.dp))) {
            if (m == null) { drawLine(soft, Offset(size.width * 0.35f, size.height * 0.75f), Offset(size.width * 0.65f, size.height * 0.25f), 2.dp.toPx()); drawCircle(soft, size.height * 0.36f, style = Stroke(2.dp.toPx())) }
            else motionArt(m, ink)
        }
        UpTo(1.5f) { Text(name, style = MaterialTheme.typography.labelSmall, color = AllThisColors.Ink, textAlign = TextAlign.Center, maxLines = 2) }
    }
}

/** Una tarjeta, o cinco letras en dos líneas, movidas por la misma cuenta que las capas. */
private fun DrawScope.motionArt(m: VideoMotion, ink: Color) {
    val s = VideoTime.SECOND; val w = size.width; val h = size.height; val bw = w * 0.42f; val bh = h * 0.4f; val box = DesignBox((w - bw) / 2, (h - bh) / 2, (w + bw) / 2, (h + bh) / 2); val apart = m.enter?.part ?: m.leave?.part ?: m.loop?.part
    val each = bw / 4; val cuts = if (apart == null) emptyList() else (0 until 8).map { n -> val x = -bw / 2 + n % 4 * each; val y = if (n < 4) -bh / 2 else 0f; LayerCut(x, y, x + each, y + bh / 2, n / 4) }.let { l -> if (apart == com.allthis.ios.data.MovePart.LINE) l.chunked(4).map { LayerCut(it[0].left, it[0].top, it[3].right, it[0].bottom, it[0].row) } else if (apart == com.allthis.ios.data.MovePart.WORD) l.chunked(2).map { LayerCut(it[0].left, it[0].top, it[1].right, it[0].bottom, it[0].row) } else l }
    // Con letras, un solo momento: tres mezclados no se entienden.
    val moments = if (m.loop != null) (if (apart != null) listOf(1f to s * 2 / 5) else listOf(0.3f to s * 3 / 40, 0.5f to s * 3 / 20, 1f to s / 4)) else { val long = m.times(4 * s).let { it.first + it.second }; (if (apart != null) listOf(1f to 0.55f) else listOf(0.25f to 0.2f, 0.45f to 0.4f, 1f to 0.75f)).map { (a, p) -> a to if (m.enter != null) (long * p).roundToLong() else 4 * s - (long * p).roundToLong() } }
    fun DrawScope.shape(c: LayerCut?, a: Float) = if (c == null) drawRoundRect(ink.copy(alpha = a), Offset(-bw / 2, -bh / 2), Size(bw, bh), CornerRadius(bh * 0.25f)) else { val row = (c.bottom - c.top) * 0.3f; val n = ((c.right - c.left) / each).roundToInt().coerceAtLeast(1); repeat(n) { drawRoundRect(ink.copy(alpha = a), Offset(c.left + it * each + each * 0.12f, c.top + row / 2), Size(each * 0.76f, c.bottom - c.top - row), CornerRadius(each * 0.2f)) } }
    clipRect { for ((shade, t) in moments) { val x = m.step(t, 4 * s, 0, box, w.roundToInt(), h.roundToInt()); fun androidx.compose.ui.graphics.drawscope.DrawTransform.at(p: LayerPose, cx: Float, cy: Float) { translate(cx + p.dx, cy + p.dy); rotate(p.angle, Offset.Zero); scale(p.sx, p.sy, Offset.Zero); translate(-cx, -cy) }
        for (b in x.bits(cuts, bw / 2, bh / 2)) withTransform({ at(x.whole, w / 2, h / 2); translate(w / 2, h / 2); at(b.pose, b.cut?.x ?: 0f, b.cut?.y ?: 0f); if (cuts.isEmpty()) b.cut?.let { clipRect(it.left, it.top, it.right, it.bottom) } }) { shape(if (cuts.isEmpty()) null else b.cut, shade * (x.whole.alpha * b.pose.alpha).coerceIn(0f, 1f)) } } }
}
