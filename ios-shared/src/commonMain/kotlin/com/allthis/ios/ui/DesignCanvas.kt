package com.allthis.ios.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.DesignItem
import com.allthis.ios.data.DesignKind
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.Designs
import com.allthis.ios.data.ItemTilt
import com.allthis.ios.data.box
import com.allthis.ios.data.canMove
import com.allthis.ios.data.chosen
import com.allthis.ios.data.corners
import com.allthis.ios.data.pulled
import com.allthis.ios.data.transformed
import com.allthis.ios.data.withGroup
import com.allthis.ios.ui.DesignDraw.page
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** Dónde cae el diseño dentro de la zona del lienzo: escala y esquina. */
internal class DesignFrame(p: DesignPage, area: Size, margin: Float) {
    val k = minOf((area.width - 2 * margin) / p.width, (area.height - 2 * margin) / p.height).coerceAtLeast(0.0001f)
    val left = (area.width - p.width * k) / 2; val top = (area.height - p.height * k) / 2
    fun toDesign(o: Offset) = Offset((o.x - left) / k, (o.y - top) / k)
    fun toScreen(x: Float, y: Float) = Offset(left + x * k, top + y * k)
    /** Punto a [dx], [dy] (en píxeles de pantalla) del centro del objeto, girado con él. */
    private fun around(i: DesignItem, dx: Float, dy: Float): Offset { val r = i.rotation * PI / 180; val c = toScreen(i.x, i.y); return Offset((c.x + dx * cos(r) - dy * sin(r)).toFloat(), (c.y + dx * sin(r) + dy * cos(r)).toFloat()) }
    /** Tiradores: el de la esquina cambia el tamaño; el de abajo gira. Van por fuera, para no tapar un objeto pequeño. */
    fun sizeHandle(i: DesignItem, out: Float): Offset { val c = i.corners ?: return around(i, i.w * k / 2 + out, i.h * k / 2 + out); val n = if (i.mirror) 3 else 2; return around(i, c[n * 2].toFloat() * k * (if (i.mirror) -1 else 1) + out, c[n * 2 + 1].toFloat() * k + out) }
    fun turnHandle(i: DesignItem, out: Float) = around(i, 0f, (i.corners?.let { c -> maxOf(c[1], c[3], c[5], c[7]).toFloat() } ?: (i.h / 2)) * k + out * 2.5f)
    /** Dónde se ven las cuatro esquinas de una foto, con su perspectiva. */
    fun corners(i: DesignItem): List<Offset> { val c = i.corners ?: ItemTilt().corners(i.w.toDouble(), i.h.toDouble()); return (0..3).map { around(i, c[it * 2].toFloat() * k * (if (i.mirror) -1 else 1), c[it * 2 + 1].toFloat() * k) } }
    /** Un paso [d] en la pantalla, visto en los ejes de la foto y en píxeles del diseño. */
    fun along(i: DesignItem, d: Offset): Offset { val r = -i.rotation * PI / 180; val x = (d.x * cos(r) - d.y * sin(r)) / k; return Offset(x.toFloat() * (if (i.mirror) -1 else 1), ((d.x * sin(r) + d.y * cos(r)) / k).toFloat()) }
}

/** Un diseño dibujado, sin controles (tarjetas de la lista). Ocupa lo que quepa sin deformarse. */
@Composable
internal fun DesignPreview(p: DesignPage, images: (String) -> ImageBitmap?, modifier: Modifier = Modifier, /** Con los huecos que esperan una foto. */ slots: Boolean = true) {
    val m = rememberTextMeasurer()
    val hole = AllThisColors.Outline
    rememberDesignArts(p)
    Canvas(modifier) { paper(p, DesignFrame(p, size, 0f), images, m, hole, slots) }
}

private fun DrawScope.paper(p: DesignPage, f: DesignFrame, images: (String) -> ImageBitmap?, m: TextMeasurer, hole: Color, slots: Boolean = true, over: Boolean = false, poses: LayerPoses? = null) {
    val w = p.width * f.k; val h = p.height * f.k
    inset(f.left, f.top, size.width - f.left - w, size.height - f.top - h) {
        if (p.background == null && !over) checks()
        page(p, images, m, hole, slots, poses, over)
    }
}

/** Las capas de una foto encima de ella, sin poder tocarlas. */
@Composable
internal fun DesignOver(p: DesignPage, images: (String) -> ImageBitmap?, margin: Dp, m: TextMeasurer, modifier: Modifier = Modifier, poses: LayerPoses? = null) { val hole = AllThisColors.Outline; Canvas(modifier) { paper(p, DesignFrame(p, size, margin.toPx()), images, m, hole, over = true, poses = poses) } }

/** Cuadros grises: así se ve qué parte es transparente. */
internal fun DrawScope.checks() = clipRect {
    drawRect(Color.White)
    val s = 8.dp.toPx(); val dark = Color(0xFFDADADA)
    for (r in 0..(size.height / s).toInt()) for (c in 0..(size.width / s).toInt()) if ((r + c) % 2 == 0) drawRect(dark, Offset(c * s, r * s), Size(s, s))
}

private val handleOut = 12.dp
private val handleTouch = 24.dp
private enum class Grip { MOVE, SIZE, TURN, CORNER }
private val DesignItem.leans get() = kind == DesignKind.IMAGE && !empty

/**
 * El lienzo que se toca: un toque elige; arrastrar mueve (con guías), dos dedos amplían y giran, y los tiradores hacen lo mismo con uno.
 * [onLive] recibe la página tal y como queda y lo que se está cambiando, contado siempre desde el principio del gesto, y las guías; [onDone], al soltar. [onTouch]: hay un dedo puesto.
 */
@Composable
internal fun DesignCanvas(
    p: DesignPage, selected: Set<Int>, guides: Pair<Float?, Float?>, images: (String) -> ImageBitmap?, measurer: TextMeasurer, margin: Dp,
    onTap: (DesignItem?) -> Unit, onLive: (DesignPage, Set<Int>, Pair<Float?, Float?>) -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier, slots: Boolean = true, onTouch: (Boolean) -> Unit = {},
    /** Va encima de una foto: sin cuadros ni borde propios. */
    over: Boolean = false, poses: LayerPoses? = null,
    /** Dónde se coge cada cosa, si no es donde dice [p] porque [poses] la mueve. [onLive] cuenta desde aquí. */
    grab: DesignPage = p,
    /** Con la foto elegida se mueven sus cuatro esquinas en vez de ampliarla o girarla con un dedo. */
    lean: Boolean = false,
) {
    val page by rememberUpdatedState(grab); val now by rememberUpdatedState(selected); val pins by rememberUpdatedState(lean)
    val tap by rememberUpdatedState(onTap); val live by rememberUpdatedState(onLive); val done by rememberUpdatedState(onDone); val touch by rememberUpdatedState(onTouch)
    val hole = AllThisColors.Outline; val accent = AllThisColors.SageDark; val edge = AllThisColors.Outline
    Canvas(modifier.pointerInput(Unit) {
        val slop = viewConfiguration.touchSlop; val out = handleOut.toPx(); val reach = handleTouch.toPx()
        awaitEachGesture { val down = awaitFirstDown(requireUnconsumed = false).position; touch(true); try {
            val start = page; val f = DesignFrame(start, Size(size.width.toFloat(), size.height.toFloat()), margin.toPx())
            val at = f.toDesign(down); val picked = now
            val sel = start.marked(picked)?.takeIf { !it.locked }
            val inside = sel != null && start.chosen(picked).any { it.holds(at.x, at.y) }
            // En una foto pequeña, el centro tiene que quedar libre para moverla.
            val near = if (pins && sel != null && sel.leans) f.corners(sel).let { c -> val far = minOf(reach, (0..3).minOf { (c[it] - c[(it + 1) % 4]).getDistance() } * 0.35f).coerceAtLeast(8.dp.toPx()); c.withIndex().minBy { (down - it.value).getDistance() }.takeIf { (down - it.value).getDistance() <= (if (inside) far else reach) }?.index } else null
            val grip = when {
                sel == null -> Grip.MOVE
                near != null -> Grip.CORNER
                pins && sel.leans -> Grip.MOVE
                (down - f.sizeHandle(sel, out)).getDistance() <= reach && !(inside && minOf(sel.w, sel.h) * f.k > reach * 3) -> Grip.SIZE
                (down - f.turnHandle(sel, out)).getDistance() <= reach && !inside -> Grip.TURN
                else -> Grip.MOVE
            }
            val touched = start.at(at.x, at.y, reach / f.k / 2)
            // Sobre algo elegido y fijado el dedo no arrastra lo que haya debajo; lo que esté por encima, sí.
            val under = if (sel == null) start.chosen(picked).lastOrNull { it.hits(at.x, at.y) } else null
            val stuck = under != null && (touched == null || touched.id in picked || start.items.indexOf(touched) < start.items.indexOf(under))
            var ids = if (grip != Grip.MOVE || inside || stuck) picked else touched?.let { start.withGroup(it.id) }.orEmpty()
            var pan = Offset.Zero; var zoom = 1f; var turn = 0f; var last = down
            var moving = false; var fingers = 1; var cut = false; var turned = false
            do {
                val ev = awaitPointerEvent()
                // Si el sistema corta el toque (una llamada), llega ya gastado: no es una pulsación.
                cut = ev.changes.any { it.isConsumed }
                pan += ev.calculatePan(); zoom *= ev.calculateZoom(); turn += ev.calculateRotation()
                // Al ampliar, los dedos siempre giran un poco: hasta que se nota, el ángulo no se toca.
                turned = turned || abs(turn) > 3f
                fingers = maxOf(fingers, ev.changes.count { it.pressed })
                ev.changes.firstOrNull { it.pressed }?.let { last = it.position }
                if (!moving && (pan.getDistance() > slop || abs(zoom - 1) > 0.03f || abs(turn) > 3f)) {
                    moving = true
                    // Con dos dedos se cambia lo que ya estaba elegido, aunque los dedos caigan fuera de un objeto pequeño.
                    if (fingers > 1 && sel != null) ids = picked
                }
                val t = start.marked(ids)
                if (moving && t != null && !t.locked) {
                    val c = f.toScreen(t.x, t.y)
                    when {
                        grip == Grip.CORNER && fingers == 1 -> { val d = f.along(t, pan); live(start.edit(t.id) { it.pulled(near!!, d.x, d.y) }, ids, null to null) }
                        grip == Grip.SIZE && fingers == 1 -> {
                            val from = (down - c).getDistance() // Con una esquina metida hacia el centro, el tirador queda cerca de él: sin este mínimo, un roce la cambiaría de golpe.
                            val k = 1 + ((last - c).getDistance() - from) / maxOf(from, kotlin.math.hypot(t.w, t.h) * f.k / 2, 1f)
                            live(if (ids.size == 1) start.edit(t.id) { Designs.scaled(it, k) } else start.transformed(ids, k, 0f, 0f, 0f), ids, null to null)
                        }
                        grip == Grip.TURN && fingers == 1 -> {
                            val a = Designs.snapAngle(t.rotation + angle(last - c) - angle(down - c))
                            live(if (ids.size == 1) start.edit(t.id) { it.copy(rotation = a) } else start.transformed(ids, 1f, a, 0f, 0f), ids, null to null)
                        }
                        ids.size > 1 -> {
                            val a = if (turned) Designs.snapAngle(turn) else 0f
                            val b = start.transformed(ids, zoom, a, 0f, 0f).box(ids)!!
                            val s = Designs.snap(start, ids, b.x + pan.x / f.k, b.y + pan.y / f.k, b.w / 2, b.h / 2, 6.dp.toPx() / f.k)
                            live(start.transformed(ids, zoom, a, s.x - b.x, s.y - b.y), ids, s.guideX to s.guideY)
                        }
                        else -> {
                            val i = Designs.scaled(t, zoom).copy(rotation = if (turned) Designs.snapAngle(t.rotation + turn) else t.rotation)
                            val s = Designs.snap(start.edit(t.id) { i }, t.id, t.x + pan.x / f.k, t.y + pan.y / f.k, 6.dp.toPx() / f.k)
                            live(start.edit(t.id) { i.copy(x = s.x, y = s.y) }, ids, s.guideX to s.guideY)
                        }
                    }
                }
                ev.changes.forEach { if (it.positionChanged()) it.consume() }
            } while (ev.changes.any { it.pressed })
            if (moving) done()
            // Se arrastra lo ya elegido, pero un toque elige lo que está encima: si no, una foto de fondo taparía todo lo demás.
            else if (!cut && fingers == 1 && (grip == Grip.MOVE || grip == Grip.CORNER && touched != null)) tap(touched ?: start.chosen(picked).lastOrNull { inside && it.hits(at.x, at.y) })
        } finally { touch(false) } }
    }) {
        val f = DesignFrame(p, size, margin.toPx())
        paper(p, f, images, measurer, hole, slots, over, poses)
        if (!over) drawRect(edge, Offset(f.left, f.top), Size(p.width * f.k, p.height * f.k), style = Stroke(1.dp.toPx()))
        guides.first?.let { val x = f.toScreen(it, 0f).x; line(Offset(x, 0f), Offset(x, size.height), accent) }
        guides.second?.let { val y = f.toScreen(0f, it).y; line(Offset(0f, y), Offset(size.width, y), accent) }
        // Con varios elegidos, cada uno lleva un borde fino y el conjunto, el marco con los tiradores.
        if (selected.size > 1) p.chosen(selected).forEach { i ->
            val c = f.toScreen(i.x, i.y); val s = Size(i.w * f.k, i.h * f.k); val o = c - Offset(s.width / 2, s.height / 2)
            if (i.tilt != null) androidx.compose.ui.graphics.Path().apply { f.corners(i).forEachIndexed { n, q -> if (n == 0) moveTo(q.x, q.y) else lineTo(q.x, q.y) }; close() }.let { drawPath(it, rim, style = Stroke(3.dp.toPx())); drawPath(it, Color.White, style = Stroke(1.5.dp.toPx())) }
            else rotate(i.rotation, c) { drawRect(rim, o, s, style = Stroke(3.dp.toPx())); drawRect(Color.White, o, s, style = Stroke(1.5.dp.toPx())) }
        }
        p.marked(selected)?.let { i ->
            if (lean && i.leans && !i.locked) { val at = f.corners(i)
                (0..3).forEach { line(at[it], at[(it + 1) % 4], accent) }; /* Huecos: se tiene que ver dónde cae la esquina. */ at.forEach { drawCircle(rim, 9.dp.toPx(), it, style = Stroke(6.dp.toPx())); drawCircle(Color.White, 9.dp.toPx(), it, style = Stroke(4.5.dp.toPx())); drawCircle(accent, 9.dp.toPx(), it, style = Stroke(2.5.dp.toPx())) }
                return@let }
            val c = f.toScreen(i.x, i.y); val s = Size(i.w * f.k, i.h * f.k); val o = c - Offset(s.width / 2, s.height / 2)
            if (i.tilt != null) f.corners(i).let { at -> (0..3).forEach { line(at[it], at[(it + 1) % 4], accent) } } else rotate(i.rotation, c) {
                drawRect(rim, o, s, style = Stroke(5.5.dp.toPx())); drawRect(Color.White, o, s, style = Stroke(4.dp.toPx())); drawRect(accent, o, s, style = Stroke(2.dp.toPx()))
            }
            if (!i.locked) listOf(f.sizeHandle(i, handleOut.toPx()) to true, f.turnHandle(i, handleOut.toPx()) to false).forEach { (at, solid) ->
                drawCircle(rim, 10.dp.toPx(), at); drawCircle(Color.White, 9.dp.toPx(), at); drawCircle(accent, if (solid) 7.dp.toPx() else 6.dp.toPx(), at, style = if (solid) androidx.compose.ui.graphics.drawscope.Fill else Stroke(3.dp.toPx()))
            }
        }
    }
}

/** Lo que lleva el marco: el objeto elegido o, si son varios, un rectángulo recto que los contiene (fijado si alguno lo está). */
private fun DesignPage.marked(ids: Set<Int>): DesignItem? = if (ids.size == 1) item(ids.first()) else box(ids)?.let { DesignItem(0, DesignKind.SHAPE, it.x, it.y, it.w, it.h, locked = !canMove(ids)) }

/** Borde oscuro, claro y el color del tema: se ve encima de cualquier color y también en los temas de acento blanco. */
private val rim = Color(0xB3000000)
private fun DrawScope.line(a: Offset, b: Offset, c: Color) { drawLine(rim, a, b, 4.dp.toPx()); drawLine(Color.White, a, b, 3.dp.toPx()); drawLine(c, a, b, 1.5.dp.toPx()) }
private fun angle(o: Offset) = (atan2(o.y, o.x) * 180 / PI).toFloat()
