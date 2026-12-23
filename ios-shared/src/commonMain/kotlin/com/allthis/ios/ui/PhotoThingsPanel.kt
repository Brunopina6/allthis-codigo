package com.allthis.ios.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.PhotoEdit
import com.allthis.ios.data.PhotoProject
import com.allthis.ios.data.PhotoProjects
import com.allthis.ios.data.PhotoRenders
import com.allthis.ios.data.PhotoThings
import com.allthis.ios.data.ThingsView
import com.allthis.ios.data.ZoneArea
import com.allthis.ios.data.ZoneKind
import com.allthis.ios.data.ZoneView
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/** Elegir uno o varios de los objetos encontrados. Hasta «Usar» no cambia nada en la foto. */
internal class ThingsUi {
    /** Lo encontrado se guarda mientras el editor está abierto: para elegir otro no se vuelve a buscar. */
    var found by mutableStateOf<PhotoThings?>(null); private set
    var picking by mutableStateOf(false); private set
    /** Como en [PhotoThings.areas]. */
    var chosen by mutableStateOf(emptySet<Int>()); private set
    /** Cómo se ven, y con qué forma de la foto se hizo la cuenta. */
    var view by mutableStateOf<Pair<PhotoEdit, ThingsView>?>(null); private set
    /** Juntando lo elegido. */
    var adding by mutableStateOf(false); private set
    /** Lo elegido no lo ha tocado nadie: era lo único a la vista. */
    private var alone = false
    fun begin(t: PhotoThings) { if (t !== found) view = null; found = t; picking = true }
    /** Lo que ya no se ve deja de estar elegido. Si solo hay uno, ya sale elegido; si luego se ven más, eso no cuenta. */
    fun show(shape: PhotoEdit, v: ThingsView) {
        view = shape to v; val on = v.seen.map { it.index }; chosen = if (alone) emptySet() else chosen.filterTo(mutableSetOf()) { it in on }; alone = false
        if (chosen.isEmpty() && on.size == 1) { chosen = on.toSet(); alone = true }
    }
    fun toggle(i: Int) { if (!adding) { alone = false; chosen = if (i in chosen) chosen - i else chosen + i } }
    fun use() { if (chosen.isNotEmpty()) adding = true }
    fun stop() { picking = false; adding = false; chosen = emptySet(); alone = false }
}

/** Busca, mira cómo se ven y junta lo elegido, todo fuera del hilo de la pantalla. [settled]: espera a que no haya un dedo puesto. [open]: se va a elegir, hay que ver la foto editada. */
@Composable
internal fun FindThings(p: PhotoProject, e: PhotoEdit, find: FindUi, settled: suspend () -> Unit, open: () -> Unit, add: (ZoneArea) -> Unit) {
    val main = LocalUiContext.current; val ui = find.things; val shape = e.onlyShape(); val put by rememberUpdatedState(add)
    LaunchedEffect(p.id, find.kind) { if (find.kind == ZoneKind.OBJECT) withContext(main) {
        val path = PhotoRenders.one { runCatching { PhotoProjects.findSource(p) }.getOrElse { PhotoProjects.original(p) } }
        val (t, why) = PhotoRenders.look { PhotoProjects.findThings(path) { isActive } }
        settled()
        if (find.kind != ZoneKind.OBJECT) return@withContext
        if (t == null) find.error = why ?: PhotoThings.NOTHING else ui.begin(t)
        find.kind = null
    } }
    val t = ui.found
    LaunchedEffect(p.id, ui.picking) { if (ui.picking) open() }
    LaunchedEffect(p.id, ui.picking, t, shape) { if (ui.picking && t != null) withContext(main) {
        val v = ui.view?.takeIf { it.first == shape }?.second ?: PhotoRenders.look { ThingsView.of(t, ZoneView(p.width, p.height, shape)) }
        ui.show(shape, v)
    } }
    LaunchedEffect(p.id, ui.adding) { if (ui.adding && t != null) withContext(main) {
        val l = ui.chosen.sorted().map { t.areas[it] }; val area = PhotoRenders.look { PhotoThings.join(l) }
        settled()
        if (!ui.adding) return@withContext
        ui.stop(); if (area != null) put(area) else find.error = "No se ha podido usar lo elegido."
    } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ThingsPanel(e: PhotoEdit, ui: ThingsUi, room: Boolean) {
    val soft = Modifier.padding(horizontal = 24.dp); val seen = ui.view?.takeIf { it.first == e.onlyShape() }?.second?.seen; val n = ui.chosen.size
    Text(when {
        seen == null -> "Preparando los objetos…"
        seen.isEmpty() -> "Lo que se ha encontrado queda fuera de lo que se ve de la foto. Cambia el recorte para elegirlo."
        seen.size == 1 && (ui.found?.areas?.size ?: 0) > 1 -> "En lo que se ve de la foto solo hay un objeto."
        seen.size == 1 -> "Se ha encontrado un objeto."
        else -> "${seen.size} objetos. Toca en la foto uno o varios."
    }, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = soft.semantics { liveRegion = LiveRegionMode.Polite }.testTag("editor-objetos-nota"))
    ui.found?.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = soft.testTag("editor-objetos-aviso")) }
    // Lo mismo sin tocar la foto.
    if (!seen.isNullOrEmpty()) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        seen.forEachIndexed { i, s -> Toggle("${i + 1} · ${s.place}", s.index in ui.chosen, "editor-objeto-$i") { ui.toggle(s.index) } }
    }
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        SubtleButton(if (n > 1) "Usar $n objetos" else "Usar este objeto", ui::use, Modifier.heightIn(min = 48.dp).testTag("editor-objetos-usar"), enabled = n > 0 && room && !ui.adding && seen != null)
        SubtleButton("Cancelar", ui::stop, Modifier.heightIn(min = 48.dp).testTag("editor-objetos-cancelar"))
    }
    if (!room) Text("No cabe otra zona. Quita una para añadir esta.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = soft)
}

/** Los objetos encima de la foto, con su contorno y su número. Un toque lo elige; otro, lo quita. */
@Composable
internal fun ThingsOverlay(e: PhotoEdit, ui: ThingsUi, modifier: Modifier) {
    val v = ui.view?.takeIf { it.first == e.onlyShape() }?.second; val now by rememberUpdatedState(v); val measurer = rememberTextMeasurer(); val font = LocalDensity.current.fontScale
    // El número crece con la letra solo hasta donde no tapa lo que hay que tocar; los botones de abajo dicen lo mismo a su tamaño.
    val style = MaterialTheme.typography.labelLarge.let { it.copy(fontSize = it.fontSize * (minOf(font, 1.2f) / font), lineHeight = TextUnit.Unspecified) }
    val sage = AllThisColors.Sage; val container = AllThisColors.SageContainer; val deep = AllThisColors.SageDeep
    Canvas(modifier.testTag("editor-objetos-dibujo").pointerInput(ui) {
        detectTapGestures { o -> val r = 24.dp.toPx(); now?.at(o.x / size.width, o.y / size.height, r / size.width, r / size.height)?.let(ui::toggle) }
    }) {
        val seen = v?.seen ?: return@Canvas
        // Los elegidos, al final: su borde queda encima.
        val order = seen.indices.sortedBy { seen[it].index in ui.chosen }
        for (i in order) {
            val s = seen[i]; val on = s.index in ui.chosen
            val path = Path().apply { fillType = PathFillType.EvenOdd; s.lines.forEach { l -> for (j in l.indices step 2) { val x = l[j] * size.width; val y = l[j + 1] * size.height; if (j == 0) moveTo(x, y) else lineTo(x, y) }; close() } }
            if (on) drawPath(path, sage.copy(alpha = 0.35f))
            drawPath(path, Color.Black.copy(alpha = 0.55f), style = Stroke((if (on) 5 else 3).dp.toPx())); drawPath(path, Color.White, style = Stroke((if (on) 3f else 1.5f).dp.toPx()))
        }
        for (i in order) {
            val s = seen[i]; val on = s.index in ui.chosen; val text = measurer.measure("${i + 1}", style); val r = maxOf(11.dp.toPx(), maxOf(text.size.width, text.size.height) / 2f + 2.dp.toPx()); val edge = r + 2.dp.toPx()
            fun inside(q: Float, all: Float) = if (all < edge * 2) all / 2 else q.coerceIn(edge, all - edge)
            val c = Offset(inside(s.x * size.width, size.width), inside(s.y * size.height, size.height))
            drawCircle(if (on) deep else Color.White, r + 2.dp.toPx(), c); drawCircle(if (on) container else Color.Black.copy(alpha = 0.75f), r, c)
            drawText(text, if (on) deep else Color.White, Offset(c.x - text.size.width / 2f, c.y - text.size.height / 2f))
        }
    }
}
