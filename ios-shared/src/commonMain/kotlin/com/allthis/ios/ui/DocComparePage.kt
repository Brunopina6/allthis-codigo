package com.allthis.ios.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.DocCompare
import com.allthis.ios.data.DocItem
import com.allthis.ios.data.PageSpots
import com.allthis.ios.data.PageZoom
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.decodeToImageBitmap
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private class Shot(val image: ImageBitmap?)

/** Lo menos que mide la página: si con la letra grande no cabe todo, se desplaza la pantalla. */
private val LEAST = 240.dp
/** Lo que queda siempre a la vista fuera de la página: el dedo mueve la página, y sin esto no habría por dónde desplazar la pantalla. */
private val GRIP = 64.dp

/** La página tal como es, con el cambio marcado en [spots]. [read]: su texto se ha leído. [head] y [foot]: lo que va encima y debajo. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DocComparePage(d: DocItem, page: Int, spots: PageSpots, read: Boolean, modifier: Modifier, head: @Composable ColumnScope.() -> Unit, foot: @Composable ColumnScope.() -> Unit) {
    val ui = mainContext(); var tries by remember { mutableIntStateOf(0) }; var shot by remember(d.id, page, tries) { mutableStateOf<Shot?>(null) }
    LaunchedEffect(d.id, page, tries) { val b = withContext(Dispatchers.Default) { runCatching { DocCompare.image(d, page)?.decodeToImageBitmap() }.getOrNull() }; withContext(ui) { shot = Shot(b) } }
    var size by remember { mutableStateOf(IntSize.Zero) }; var moved by remember(d.id, page, tries) { mutableStateOf<PageZoom?>(null) }; val image = shot?.image
    val around = remember(spots) { PageZoom.around(spots.boxes) }
    val whole = if (image == null || size.width == 0 || size.height == 0) null else PageZoom.whole(size.width.toFloat(), size.height.toFloat(), image.width.toFloat(), image.height.toFloat())
    // Se abre con el cambio en el centro.
    val zoom = whole?.let { w -> moved?.resized(w.vw, w.vh) ?: around?.let(w::show) ?: w }; val current by rememberUpdatedState(zoom)
    BoxWithConstraints(modifier) { val room = constraints.maxHeight; Layout({
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), content = head)
        Box(Modifier.fillMaxWidth().clipToBounds().background(AllThisColors.SurfaceSubtle).onSizeChanged { size = it }.testTag("comparar-pagina-hueco"), contentAlignment = Alignment.Center) {
            when {
                shot == null -> CircularProgressIndicator(Modifier.semantics { contentDescription = "Abriendo la página"; liveRegion = LiveRegionMode.Polite }.testTag("comparar-pagina-espera"), color = AllThisColors.Sage)
                image == null -> Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) { CompareSay(if (read) "No se ha podido enseñar esta página. En Texto puedes leerla y abrir el original." else "No se ha podido enseñar esta página. En Texto puedes abrir el original.", "comparar-pagina-fallo"); SubtleButton("Probar otra vez", { tries++ }, Modifier.heightIn(min = 48.dp).testTag("comparar-pagina-repetir")) }
                else -> { // El papel es claro en todos los temas: la marca también lleva siempre el mismo color.
                    val line = Color(0xFF1B6B43); val fill = line.copy(alpha = 0.18f)
                    Canvas(Modifier.fillMaxSize().testTag("comparar-pagina-imagen").semantics { contentDescription = "Página $page de «${d.title}»." + (if (spots.repeated && spots.boxes.isNotEmpty()) " Está marcada una línea que se repite en varias páginas." else if (spots.all) " El cambio está marcado." else if (spots.boxes.isNotEmpty()) " Una parte del cambio está marcada." else "") + if (read) " Para leerla, elige Texto." else " Su texto no se ha leído." }
                        .pointerInput(d.id, page) { detectTransformGestures { c, pan, by, _ -> moved = current?.zoom(by, c.x, c.y, pan.x, pan.y) } }
                        .pointerInput(d.id, page) { detectTapGestures(onDoubleTap = { p -> moved = current?.let { z -> if (z.scale > 1.05f) z.zoom(0.01f) else z.zoom(2.5f, p.x, p.y) } }) }) {
                        val z = zoom ?: return@Canvas
                        drawImage(image, dstOffset = IntOffset(z.x.roundToInt(), z.y.roundToInt()), dstSize = IntSize(z.width.roundToInt(), z.height.roundToInt()), filterQuality = FilterQuality.High)
                        val room = 3.dp.toPx(); for (b in spots.boxes) { val at = Offset(z.x + b.left * z.width - room, z.y + b.top * z.height - room); val s = Size(b.width * z.width + 2 * room, b.height * z.height + 2 * room); val r = CornerRadius(4.dp.toPx()); drawRoundRect(fill, at, s, r); drawRoundRect(line, at, s, r, style = Stroke(2.dp.toPx())) }
                    } }
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
            if (image != null) { // Los botones no dependen de lo que mida la página: si no, al quitarle sitio podrían aparecer y desaparecer sin fin.
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Tool(Icons.Outlined.ZoomOut, "Alejar", "comparar-alejar", zoom != null && zoom.scale > 1f) { moved = zoom?.zoom(1 / 1.6f) }; Tool(Icons.Outlined.ZoomIn, "Acercar", "comparar-acercar", zoom != null && zoom.scale < PageZoom.MOST) { moved = zoom?.zoom(1.6f) }
                    if (around != null) Tool(Icons.Outlined.CenterFocusStrong, "Ir al cambio", "comparar-ir-al-cambio", whole != null) { moved = whole?.show(around) }
                }
                Where(spots)
            }
            foot()
        }
    }, Modifier.verticalScroll(rememberScrollState()).testTag("comparar-pagina")) { m, c ->
        val w = c.maxWidth; val loose = Constraints(minWidth = w, maxWidth = w); val top = m[0].measure(loose); val end = m[2].measure(loose); val least = max(min(LEAST.roundToPx(), room - GRIP.roundToPx()), room - top.height - end.height).coerceAtLeast(96.dp.roundToPx())
        // Un aviso con la letra grande puede necesitar más alto.
        val mid = m[1].measure(if (image != null) Constraints.fixed(w, least) else loose.copy(minHeight = least))
        layout(w, top.height + mid.height + end.height) { top.place(0, 0); mid.place(0, top.height); end.place(0, top.height + mid.height) }
    } }
}

/** Lo que la marca no enseña. */
@Composable
private fun Where(s: PageSpots) { val some = s.boxes.isNotEmpty(); val part = s.pages != null
    s.pages?.let { CompareSay("El cambio ocupa las páginas ${it.first} a ${it.last}: aquí solo está una parte.", "comparar-varias-paginas") }
    if (s.hidden) CompareSay(if (part) "Algo de lo que hay en esta página está fuera de los bordes de la hoja, donde no se ve." else if (some || s.unplaced) "Una parte del cambio está fuera de los bordes de la hoja, donde no se ve." else "El cambio está fuera de los bordes de la hoja, donde no se ve.", "comparar-fuera")
    if (s.unplaced) CompareSay(if (part) "De algo de lo que hay en esta página no se sabe en qué sitio está." else if (some) "Solo está marcada una parte del cambio: el resto está en esta página, pero no se sabe en qué sitio." else if (s.hidden) "Otra parte está en esta página, pero no se sabe en qué sitio." else "El cambio está en esta página, pero no se sabe en qué sitio exacto.", "comparar-sin-sitio")
    if (some && s.rough) Hint("El sitio marcado es aproximado.", Modifier.testTag("comparar-aproximado"))
}

@Composable
private fun Tool(icon: ImageVector, label: String, tag: String, on: Boolean, onClick: () -> Unit) = IconButton(onClick, Modifier.testTag(tag), enabled = on) { Icon(icon, label, tint = if (on) AllThisColors.SageDark else AllThisColors.InkMuted) }
