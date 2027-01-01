package com.allthis.ios.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.Designs
import com.allthis.ios.data.VideoEngine
import com.allthis.ios.data.VideoHole
import com.allthis.ios.data.VideoProjects
import com.allthis.ios.data.VideoTop
import com.allthis.ios.data.startOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.decodeToImageBitmap
import kotlin.math.roundToInt

/** Un fotograma del vídeo de encima, tal cual, y los colores de sus bordes. */
internal class HoleShot(val img: ImageBitmap, val px: IntArray, val found: List<Long>) {
    /** El color alrededor de un punto, en partes del ancho y del alto: la media de unos píxeles, que uno suelto puede ser ruido. */
    fun at(x: Float, y: Float): Long { val cx = (x * img.width).toInt(); val cy = (y * img.height).toInt(); var n = 0; val s = LongArray(3)
        for (j in cy - 2..cy + 2) for (i in cx - 2..cx + 2) if (i in 0 until img.width && j in 0 until img.height) { val c = px[j * img.width + i]; n++; for (k in 0..2) s[k] += ((c shr (16 - 8 * k)) and 255).toLong() }
        return if (n == 0) VideoHole.GREEN else 0xFF000000 or (s[0] / n shl 16) or (s[1] / n shl 8) or (s[2] / n) }
}

private fun nameOf(c: Long) = when (c) { VideoHole.GREEN -> "Verde de tela"; VideoHole.BLUE -> "Azul de tela"; else -> "Color ${Designs.colorName(c)}" }

/** Un fotograma de [t], tal cual: el de donde va el vídeo. Null mientras se lee. */
@Composable
internal fun topShot(desk: VideoDesk, t: VideoTop): State<Result<HoleShot>?> {
    val c = t.clip; val ui = LocalUiContext.current; val into = ((desk.spotted - desk.edit.startOf(t)) * c.speed.toDouble()).toLong(); val step = desk.source(c)?.frame ?: 8_000L; val when0 = (c.from + into).coerceIn(c.from, (c.to - 1).coerceAtLeast(c.from)) / step * step
    // Mientras se reproduce, el de antes: pedir uno por fotograma no llega a tiempo. Si aún no hay ninguno, el de ese momento.
    return produceState<Result<HoleShot>?>(null, c.file, if (desk.playing) -1L else when0) { if (!desk.playing || value == null) withContext(ui) {
        // Al arrastrar la línea de tiempo, solo donde se para.
        if (value != null) delay(150)
        value = withContext(Dispatchers.Default) { runCatching { shoot(VideoProjects.dir(desk.id) + "/" + c.file, when0) { isActive } } } } }
}

/** Quitar un color de un vídeo de encima: el del fondo, que se busca solo, u otro tocándolo en su imagen. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HolePanel(desk: VideoDesk, t: VideoTop) {
    val shot by topShot(desk, t); val got = shot?.getOrNull(); val h = t.hole
    fun take(color: Long) { desk.tuneTop { it.copy(hole = it.hole?.with(color) ?: VideoHole.start(color)) }; desk.settle() }
    val best = got?.found?.firstOrNull()?.takeIf(VideoHole::sure)
    if (h == null) SubtleButton("Quitar el fondo", { best?.let(::take) }, Modifier.padding(horizontal = 16.dp).heightIn(min = 48.dp).semantics { contentDescription = "Quitar el color del fondo" }.testTag("croma-solo"), icon = Icons.Outlined.AutoFixHigh, enabled = best != null)
    Aside(if (h != null) "Donde estaba ese color se ve el vídeo de debajo. Toca la imagen para elegir otro." else if (shot == null) "Buscando el color del fondo…" else if (got == null) "No se ha podido leer su imagen. Elige uno de estos colores." else if (best != null) "Para vídeos grabados delante de una tela o una pared de un solo color. También puedes tocar ese color en la imagen." else "No se ve un fondo verde o azul. Toca en la imagen el color que quieras quitar: funciona mejor si es liso y no se repite en la persona.", "croma-nota")
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val list = (got?.found.orEmpty() + VideoHole.GREEN + VideoHole.BLUE + listOfNotNull(h?.color)).distinct()
        list.forEachIndexed { n, v -> val on = v == h?.color
            Box(Modifier.size(48.dp).clip(CircleShape).pressable { take(v) }.semantics { contentDescription = "Quitar: ${nameOf(v)}"; selected = on; role = Role.Button }.testTag("croma-color-$n").padding(4.dp).border(if (on) 3.dp else 1.dp, if (on) AllThisColors.SageDeep else AllThisColors.InkMuted, CircleShape).padding(if (on) 5.dp else 1.dp).clip(CircleShape).background(Color(v)), contentAlignment = Alignment.Center) {
                if (on) Icon(AllThisIcons.Check, null, tint = if (Designs.dark(v)) Color.White else Color.Black, modifier = Modifier.size(18.dp)) } }
    }
    if (got != null) { val now by rememberUpdatedState(::take); val seen by rememberUpdatedState(got)
        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
            Image(got.img, null, Modifier.heightIn(max = 140.dp).aspectRatio(got.img.width / got.img.height.toFloat(), matchHeightConstraintsFirst = got.img.height > got.img.width).clip(RoundedCornerShape(10.dp))
                .pointerInput(Unit) { detectTapGestures { p -> now(seen.at(p.x / size.width, p.y / size.height)) } }
                .semantics { contentDescription = "Su imagen, sin cambios. Toca un color para quitarlo, o elige uno de los botones de arriba." }.testTag("croma-imagen"), contentScale = ContentScale.FillBounds)
        }
    }
    if (h == null) return
    Text(nameOf(h.color), style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.padding(horizontal = 20.dp).testTag("croma-nombre"))
    fun tune(f: (VideoHole) -> VideoHole) = desk.tuneTop { x -> x.copy(hole = x.hole?.let(f)) }
    EditorSlider("Cuánto quita", h.reach, 0f..VideoHole.MOST, "${(h.reach / VideoHole.MOST * 100).roundToInt()} %", VideoHole.start(h.color).reach, "croma-alcance", { v -> tune { it.copy(reach = v) } }, desk::settle, reset = "Como al principio", resetLabel = "Cuánto quita, como al principio", step = 0.03f)
    EditorSlider("Borde suave", h.soft, 0f..1f, "${(h.soft * 100).roundToInt()} %", VideoHole.SOFT, "croma-borde", { v -> tune { it.copy(soft = v) } }, desk::settle, reset = "Como al principio", resetLabel = "Borde suave, como al principio", step = 0.05f)
    EditorSlider("Limpiar el reflejo", h.spill, 0f..1f, "${(h.spill * 100).roundToInt()} %", VideoHole.SPILL, "croma-reflejo", { v -> tune { it.copy(spill = v) } }, desk::settle, reset = "Como al principio", resetLabel = "Limpiar el reflejo, como al principio", step = 0.05f)
    Aside("Si queda fondo, sube «Cuánto quita». Si se borra parte de la persona, bájalo. El reflejo es el tono del fondo que queda en el pelo y la ropa.")
    SubtleButton("Volver a poner el color", { desk.tuneTop { it.copy(hole = null) }; desk.settle() }, Modifier.padding(horizontal = 16.dp).heightIn(min = 48.dp).testTag("croma-quitar"), icon = AllThisIcons.Refresh)
}

/** El fotograma de [path] en [t], leído como en la pantalla. [go]: si todavía hace falta. */
internal fun shoot(path: String, t: Long, go: () -> Boolean): HoleShot { var img: ImageBitmap? = null
    VideoEngine.frames(path, listOf(t), 480, go) { _, b -> img = b.decodeToImageBitmap() }
    val i = img ?: error("sin imagen"); val px = IntArray(i.width * i.height); i.readPixels(px); return HoleShot(i, px, VideoHole.found(px, i.width, i.height)) }
