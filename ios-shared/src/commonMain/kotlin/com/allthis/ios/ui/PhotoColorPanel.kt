package com.allthis.ios.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.Radii
import com.allthis.ios.data.BandShift
import com.allthis.ios.data.CurveChannel
import com.allthis.ios.data.CurvePoint
import com.allthis.ios.data.CurveStart
import com.allthis.ios.data.HueBand
import com.allthis.ios.data.PhotoEdit
import com.allthis.ios.data.PhotoTone
import com.allthis.ios.data.RawInfo
import com.allthis.ios.data.RawLook
import com.allthis.ios.data.ToneCurve
import com.allthis.ios.data.ToneMap
import com.allthis.ios.data.ToneTint
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Ajustes de color: nombre, límite a cada lado (de −limit a +limit) y cómo se lee y se cambia. */
internal enum class ColorTool(val label: String, val limit: Float, val get: (PhotoEdit) -> Float, val set: PhotoEdit.(Float) -> PhotoEdit) {
    EXPOSURE("Luz", 2f, { it.exposure }, { copy(exposure = it) }),
    CONTRAST("Contraste", 1f, { it.contrast }, { copy(contrast = it) }),
    HIGHLIGHTS("Altas luces", 1f, { it.tone.highlights }, { v -> copy(tone = tone.copy(highlights = v)) }),
    SHADOWS("Sombras", 1f, { it.tone.shadows }, { v -> copy(tone = tone.copy(shadows = v)) }),
    WHITES("Blancos", 1f, { it.tone.whites }, { v -> copy(tone = tone.copy(whites = v)) }),
    BLACKS("Negros", 1f, { it.tone.blacks }, { v -> copy(tone = tone.copy(blacks = v)) }),
    SATURATION("Saturación", 1f, { it.saturation }, { copy(saturation = it) }),
    VIBRANCE("Viveza", 1f, { it.tone.vibrance }, { v -> copy(tone = tone.copy(vibrance = v)) }),
    WARMTH("Temperatura", 1f, { it.warmth }, { copy(warmth = it) }),
    TINT("Tinte", 1f, { it.tone.tint }, { v -> copy(tone = tone.copy(tint = v)) });

    /** De −100 a 100, como lo dicen los demás editores. */
    fun percent(e: PhotoEdit): Int = (get(e) / limit * 100).roundToInt()
}

internal enum class ColorSection(val label: String) { RAW("Revelado"), BASIC("Ajustes"), CURVES("Curvas"), BANDS("Por color"), SPLIT("Sombras y luces") }

/** Margen de la curva por dentro: sin él, los extremos salen cortados y no se pueden coger. */
internal val CurveInset = 14.dp

/** Menos que esto es un toque, no un arrastre. */
private val DRAG_SLOP = 4.dp

/** Qué se está tocando del panel de color. [point]: el punto elegido de la curva. */
internal data class ColorView(val section: ColorSection = ColorSection.BASIC, val tool: ColorTool = ColorTool.EXPOSURE, val channel: CurveChannel = CurveChannel.ALL, val point: Int = 0, val band: HueBand = HueBand.RED, val lights: Boolean = false, val raw: RawTool = RawTool.EXPOSURE)

internal fun signed(n: Int) = if (n > 0) "+$n" else if (n < 0) "−${abs(n)}" else "0"

private fun percent(v: Float) = (v * 100).roundToInt()

@Composable
internal fun ColorPanel(e: PhotoEdit, view: ColorView, onView: (ColorView) -> Unit, room: Dp, change: (PhotoEdit) -> Unit, commit: () -> Unit, isRaw: Boolean = false, raw: Result<RawInfo?>? = null, retryRaw: () -> Unit = {}) {
    fun tone(t: PhotoTone) = change(e.copy(tone = t))
    // Un punto en el nombre: ahí hay algo cambiado.
    fun touched(s: ColorSection) = when (s) { ColorSection.RAW -> e.raw != RawLook(); ColorSection.BASIC -> ColorTool.entries.any { it.get(e) != 0f }; ColorSection.CURVES -> CurveChannel.entries.any { e.tone.of(it).isNotEmpty() }; ColorSection.BANDS -> e.tone.bands.isNotEmpty(); ColorSection.SPLIT -> e.tone.inShadows.amount + e.tone.inLights.amount > 0 }
    ToolChips(ColorSection.entries.filter { isRaw || it != ColorSection.RAW }, view.section, { if (touched(it)) "${it.label} •" else it.label }, { "editor-color-${it.name.lowercase()}" }, { onView(view.copy(section = it)) })
    when (view.section) {
        ColorSection.RAW -> RawPanel(e, view.raw, { onView(view.copy(raw = it)) }, raw, retryRaw, change, commit)
        ColorSection.BASIC -> {
            val tool = view.tool
            ToolChips(ColorTool.entries, tool, { t -> t.percent(e).let { if (it == 0) t.label else "${t.label} ${signed(it)}" } }, { "editor-${it.name.lowercase()}" }, { onView(view.copy(tool = it)) })
            EditorSlider(tool.label, tool.get(e), -tool.limit..tool.limit, signed(tool.percent(e)), 0f, "editor-color", { v -> change(tool.set(e, v)) }, commit)
        }
        ColorSection.CURVES -> Curves(e.tone, view, onView, room, ::tone, commit)
        ColorSection.BANDS -> {
            val b = view.band; val s = e.tone.band(b)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HueBand.entries.forEach { h -> val on = h == b; val done = h in e.tone.bands
                    Row(
                        Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(Radii.pill)).background(if (on) AllThisColors.SageContainer else AllThisColors.Surface)
                            .border(1.dp, if (on) AllThisColors.Sage else AllThisColors.Outline, RoundedCornerShape(Radii.pill)).pressable { onView(view.copy(band = h)) }
                            .semantics(mergeDescendants = true) { selected = on; role = Role.Button }.padding(horizontal = 14.dp, vertical = 8.dp).testTag("editor-tono-${h.name.lowercase()}"),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) { Dot(h.hue); Text(if (done) "${h.label} •" else h.label, style = MaterialTheme.typography.labelLarge, color = if (on) AllThisColors.SageDeep else AllThisColors.InkSoft, maxLines = 1) }
                }
            }
            fun set(n: BandShift) = tone(e.tone.with(b, n))
            EditorSlider("Saturación", s.sat, -1f..1f, signed(percent(s.sat)), 0f, "editor-tono-saturacion", { set(s.copy(sat = it)) }, commit)
            EditorSlider("Luminosidad", s.light, -1f..1f, signed(percent(s.light)), 0f, "editor-tono-luz", { set(s.copy(light = it)) }, commit)
            EditorSlider("Tono", s.hue, -1f..1f, signed(percent(s.hue)), 0f, "editor-tono-giro", { set(s.copy(hue = it)) }, commit)
        }
        ColorSection.SPLIT -> {
            val t = if (view.lights) e.tone.inLights else e.tone.inShadows
            ToolChips(listOf(false, true), view.lights, { l -> (if (l) "Luces" else "Sombras") + (if ((if (l) e.tone.inLights else e.tone.inShadows).amount > 0) " •" else "") }, { if (it) "editor-tinte-luces" else "editor-tinte-sombras" }, { onView(view.copy(lights = it)) })
            fun set(n: ToneTint) = tone(if (view.lights) e.tone.copy(inLights = n) else e.tone.copy(inShadows = n))
            EditorSlider("Cantidad", t.amount, 0f..1f, "${percent(t.amount)} %", 0f, "editor-tinte-cantidad", { set(t.copy(amount = it)) }, commit)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.padding(start = 20.dp)) { Dot(t.hue) }
                EditorSlider("Color", t.hue, 0f..359f, hueName(t.hue), t.hue, "editor-tinte-color", { set(t.copy(hue = it)) }, commit, Modifier.weight(1f), enabled = t.amount > 0, reset = null)
            }
            if (t.amount == 0f) Text("Sube la cantidad para elegir el color.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(horizontal = 36.dp))
        }
    }
    SubtleButton("Restablecer todo el color", { onView(view.copy(point = 0)); change(e.withoutColor()); commit() }, Modifier.padding(horizontal = 24.dp).heightIn(min = 44.dp).testTag("editor-restablecer-color"), enabled = e != e.withoutColor())
}

/** El nombre del color de la rueda más cercano, para no decir solo unos grados. */
private fun hueName(h: Float) = when (HueBand.entries.minBy { b -> abs(b.hue - h).let { minOf(it, 360 - it) } }) { HueBand.RED -> "Rojo"; HueBand.ORANGE -> "Naranja"; HueBand.YELLOW -> "Amarillo"; HueBand.GREEN -> "Verde"; HueBand.AQUA -> "Turquesa"; HueBand.BLUE -> "Azul"; HueBand.PURPLE -> "Morado"; HueBand.PINK -> "Rosa" }

@Composable
private fun Dot(hue: Float) = Box(Modifier.size(18.dp).clip(CircleShape).background(Color(ToneMap.of(hue, 0) * 0.9f, ToneMap.of(hue, 1) * 0.85f, ToneMap.of(hue, 2) * 0.9f)).border(1.dp, AllThisColors.Outline, CircleShape))

/** La curva: se toca para poner un punto y se arrastra. Lo mismo con las fichas y los dos deslizadores, para ir fino o con VoiceOver. */
@Composable
internal fun Curves(t: PhotoTone, view: ColorView, onView: (ColorView) -> Unit, room: Dp, change: (PhotoTone) -> Unit, commit: () -> Unit) {
    val c = view.channel; val points = ToneCurve.shown(t.of(c)); val n = view.point.coerceIn(points.indices); val p = points[n]; val end = n == 0 || n == points.lastIndex
    fun put(l: List<CurvePoint>) = change(t.with(c, l))
    fun add(q: CurvePoint) { val (l, i) = ToneCurve.add(t.of(c), q) ?: return; put(l); commit(); onView(view.copy(point = i)) }
    ToolChips(CurveChannel.entries, c, { if (t.of(it).isEmpty()) it.label else "${it.label} •" }, { "editor-curva-${it.name.lowercase()}" }, { onView(view.copy(channel = it, point = 0)) })
    val ink = when (c) { CurveChannel.ALL -> AllThisColors.Ink; CurveChannel.RED -> Color(0xFFD64545); CurveChannel.GREEN -> Color(0xFF3C9A55); CurveChannel.BLUE -> Color(0xFF4A7BE0) }
    val grid = AllThisColors.Outline; val paper = AllThisColors.Surface
    val now by rememberUpdatedState(points); val channel by rememberUpdatedState(c); val tone by rememberUpdatedState(t); val send by rememberUpdatedState(change)
    val onAdd by rememberUpdatedState(::add); val onPick by rememberUpdatedState { i: Int -> onView(view.copy(point = i)) }; val done by rememberUpdatedState(commit)
    // Por qué curvas ha pasado la pantalla desde que se cogió el punto, en orden: también lo que cambió con el dedo quieto.
    val shown = remember { mutableListOf<List<CurvePoint>>() }; SideEffect { if (shown.lastOrNull() != points) shown.add(points) }
    // Lo que queda del panel tras las dos filas de fichas, que crecen con la letra.
    val rows = 32.dp + 44.dp * (2 * maxOf(1f, LocalDensity.current.fontScale * 0.72f))
    Canvas(
        Modifier.fillMaxWidth().padding(horizontal = 36.dp).height((room - rows).coerceIn(110.dp, 190.dp)).clip(RoundedCornerShape(Radii.md)).background(AllThisColors.SurfaceSubtle)
            .semantics { contentDescription = "Curva de ${c.label.lowercase()}: " + points.joinToString(", ") { "${percent(it.x)} da ${percent(it.y)}" } + ". Cada punto se cambia también con los deslizadores." }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val d = awaitFirstDown(); val s = CurveInset.toPx(); val w = size.width - 2 * s; val h = size.height - 2 * s; val tx = d.position.x - s; val ty = d.position.y - s
                    val at = now.indices.minBy { hypot(now[it].x * w - tx, (1 - now[it].y) * h - ty) }
                    if (hypot(now[at].x * w - tx, (1 - now[at].y) * h - ty) > 28.dp.toPx()) {
                        // Un toque pone un punto; si el dedo se va, estaba moviendo el panel.
                        waitForUpOrCancellation()?.let { it.consume(); onAdd(CurvePoint((it.position.x - s) / w, 1 - (it.position.y - s) / h)) }
                    } else {
                        // El dedo no tapa el punto: se mueve lo que se mueve el dedo, no salta hasta él. Tocarlo solo lo elige.
                        d.consume(); onPick(at); val from = now[at]; val ch = channel; val start = now; val mine = mutableListOf(start); var seen = 0; var moved = false; shown.clear()
                        try {
                            while (true) {
                                // Solo cuenta el dedo que cogió el punto.
                                val e = awaitPointerEvent().changes.firstOrNull { it.id == d.id } ?: break
                                e.consume()
                                // Si otro dedo deshace, cambia de canal o pone otra curva, este punto ya no es el suyo. Lo mandado llega en orden: volver a una ya vista,
                                // aunque sea la del principio, es que han deshecho.
                                while (seen < mine.size && shown.isNotEmpty()) if (mine[seen] == shown.first()) shown.removeAt(0) else seen++
                                if (!e.pressed || channel != ch || seen == mine.size) break
                                val by = e.position - d.position
                                if (!moved && by.getDistance() < DRAG_SLOP.toPx()) continue
                                moved = true
                                val next = ToneCurve.move(start, at, from.x + by.x / w, from.y - by.y / h); mine += next; send(tone.with(ch, next))
                            }
                        } finally { if (moved) done() }
                    }
                }
            }.testTag("editor-curva"),
    ) {
        val s = CurveInset.toPx(); val w = size.width - 2 * s; val h = size.height - 2 * s
        inset(s) {
        for (i in 1..3) { drawLine(grid, Offset(w * i / 4, 0f), Offset(w * i / 4, h)); drawLine(grid, Offset(0f, h * i / 4), Offset(w, h * i / 4)) }
        drawLine(grid, Offset(0f, h), Offset(w, 0f), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())))
        val f = ToneCurve(points); val line = Path(); for (i in 0..100) { val x = i / 100f; val y = (1 - f.at(x)) * h; if (i == 0) line.moveTo(0f, y) else line.lineTo(x * w, y) }
        drawPath(line, ink, style = Stroke(2.5f.dp.toPx()))
        points.forEachIndexed { i, q -> val o = Offset(q.x * w, (1 - q.y) * h); drawCircle(ink, (if (i == n) 9 else 7).dp.toPx(), o); drawCircle(if (i == n) ink else paper, 5.dp.toPx(), o); if (i == n) drawCircle(paper, 9.dp.toPx(), o, style = Stroke(1.5f.dp.toPx())) }
        }
    }
    ToolChips(points.indices.toList(), n, { i -> when (i) { 0 -> "Negro"; points.lastIndex -> "Blanco"; else -> "Punto $i" } }, { "editor-punto-$it" }, { onView(view.copy(point = it)) })
    EditorSlider("Salida", p.y, 0f..1f, "${percent(p.y)}", p.y, "editor-curva-salida", { put(ToneCurve.move(points, n, p.x, it)) }, commit, reset = null, step = 0.01f)
    // En los extremos no se quita, se apaga: si desapareciera, la curva se movería debajo del dedo.
    EditorSlider("Entrada", p.x, 0f..1f, "${percent(p.x)}", p.x, "editor-curva-entrada", { put(ToneCurve.move(points, n, it, p.y)) }, commit, enabled = !end, reset = null, step = 0.01f)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        // En el hueco más ancho, encima de la curva: por sí solo no cambia nada.
        val gap = points.zipWithNext().maxBy { (a, b) -> b.x - a.x }; val mid = (gap.first.x + gap.second.x) / 2
        SubtleButton("Añadir punto", { add(CurvePoint(mid, ToneCurve(points).at(mid))) }, Modifier.heightIn(min = 48.dp).testTag("editor-punto-anadir"), icon = AllThisIcons.Add, enabled = ToneCurve.add(points, CurvePoint(mid, 0.5f)) != null)
        SubtleButton("Quitar punto", { put(ToneCurve.remove(points, n)); commit(); onView(view.copy(point = maxOf(0, n - 1))) }, Modifier.heightIn(min = 48.dp).testTag("editor-punto-quitar"), icon = AllThisIcons.Delete, enabled = !end)
    }
    ToolChips(CurveStart.entries, CurveStart.entries.firstOrNull { it.points == t.of(c) }, { it.label }, { "editor-curva-lista-${it.name.lowercase()}" }, { put(it.points); commit(); onView(view.copy(point = 0)) })
}
