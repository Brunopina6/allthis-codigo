package com.allthis.ios.ui

import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.geometry.Rect
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.PhotoEdit
import com.allthis.ios.data.PhotoGeometry
import com.allthis.ios.data.PhotoProject
import com.allthis.ios.data.PhotoProjects
import com.allthis.ios.data.PhotoWindow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.rememberTextMeasurer
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.PhotoLayers

/**
 * Un trozo del resultado a tamaño real: un píxel de la foto, uno de la pantalla. [spot] es el punto que se mira (partes del ancho y del
 * alto) y es lo único que mueve el dedo: la imagen que haya se coloca según ese punto, llegue cuando llegue la siguiente.
 */
@Composable
internal fun PhotoCloseUp(p: PhotoProject, edit: PhotoEdit, before: Boolean, spot: MutableState<Offset>, modifier: Modifier = Modifier, layers: DesignPage? = null, images: (String) -> ImageBitmap? = { null }) {
    val m = rememberTextMeasurer()
    val e = if (before) edit.onlyShape() else edit
    val now by rememberUpdatedState(e)
    var room by remember { mutableStateOf(IntSize.Zero) }
    var shown by remember { mutableStateOf<Pair<ImageBitmap, PhotoWindow>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableStateOf(0) }
    fun all() = PhotoGeometry.plan(p.width, p.height, now).let { IntSize(it.width, it.height) }
    fun reach() = PhotoGeometry.plan(p.width, p.height, now).let { (it.zones?.reach ?: 0) + now.fx.reach(it.width, it.height) }
    fun corner(all: IntSize) = PhotoGeometry.corner(spot.value.x, all.width, room.width) to PhotoGeometry.corner(spot.value.y, all.height, room.height)
    /** Avanza [x], [y] píxeles sin salirse de la foto. */
    fun move(x: Float, y: Float) { val a = all(); val s = spot.value; spot.value = Offset(PhotoGeometry.look(s.x, x, a.width, room.width), PhotoGeometry.look(s.y, y, a.height, room.height)) }

    val ui = LocalUiContext.current
    LaunchedEffect(p.id, retry) { withContext(ui) {
        snapshotFlow { if (room.width < 8 || room.height < 8) null else { val a = all(); val (x, y) = corner(a); now to PhotoGeometry.around(x, y, room.width, room.height, a.width, a.height, reach()) } }.conflate().collect { ask ->
            val (what, w) = ask ?: return@collect
            val (img, err) = shown("lupa-${p.id}", what.clears) { PhotoProjects.renderClose(p, what, w, it) }
            if (img != null) shown = img to w
            error = err
        }
    } }

    Box(modifier.onSizeChanged { room = it }.clipToBounds(), contentAlignment = Alignment.Center) {
        val s = shown
        if (s != null) {
            val (img, w) = s
            Canvas(Modifier.fillMaxSize().pointerInput(p.id) { detectDragGestures { c, by -> c.consume(); move(-by.x, -by.y) } }.semantics {
                contentDescription = if (before) "Original al 100 %" else "Foto editada al 100 %"
                // Lo mismo que el dedo, con VoiceOver: media pantalla cada vez.
                customActions = listOf(Triple("Ver más a la izquierda", -0.5f, 0f), Triple("Ver más a la derecha", 0.5f, 0f), Triple("Ver más arriba", 0f, -0.5f), Triple("Ver más abajo", 0f, 0.5f))
                    .map { (l, x, y) -> CustomAccessibilityAction(l) { move(x * room.width, y * room.height); true } }
            }.testTag("editor-vista-lupa")) { val a = all(); val (x, y) = corner(a); if (e.clears) clipRect(-x.toFloat(), -y.toFloat(), (a.width - x).toFloat(), (a.height - y).toFloat()) { checks() }
                // Los cuadros no cuentan para lo que se mezcla: en el PNG no están.
                val apart = e.clears && !before && layers?.items.orEmpty().any { it.mix != com.allthis.ios.data.TopMix.NORMAL }; if (apart) drawContext.canvas.saveLayer(Rect(Offset.Zero, size), Paint()); drawImage(img, topLeft = Offset((w.x - x).toFloat(), (w.y - y).toFloat()))
                if (layers != null && !before) { val f = PhotoLayers.place(layers, a.width, a.height)
                    clipRect(-x.toFloat(), -y.toFloat(), (a.width - x).toFloat(), (a.height - y).toFloat()) { withTransform({ translate(f.left - x, f.top - y); scale(f.k, f.k, Offset.Zero) }) { with(DesignDraw) { loose(layers, f.k, images) { layout(it, m) } } } } }
                if (apart) drawContext.canvas.restore() }
        } else if (error == null) CircularProgressIndicator(Modifier.size(36.dp), color = AllThisColors.Sage)
        error?.let { ViewError(it, Modifier.align(Alignment.BottomCenter)) { error = null; retry++ } }
    }
}
