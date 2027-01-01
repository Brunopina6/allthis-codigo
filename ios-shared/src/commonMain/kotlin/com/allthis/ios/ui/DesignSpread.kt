package com.allthis.ios.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.Radii
import com.allthis.ios.data.CollageLook
import com.allthis.ios.data.CollageSpot
import com.allthis.ios.data.CollageStyle
import com.allthis.ios.data.Collages
import com.allthis.ios.data.DesignKind
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.Designs
import com.allthis.ios.data.cornered
import com.allthis.ios.data.isSpread
import com.allthis.ios.data.rounded
import com.allthis.ios.data.ways
import com.allthis.ios.data.spread
import com.allthis.ios.data.spreadable

/**
 * Repartir las fotos de la página. [only]: las elegidas, si son varias. [onLive] enseña un cambio a medias y [onDone] lo guarda; [now], de una vez.
 * Si algo se ha movido a mano, ninguna opción sale marcada y lo que afina el reparto se apaga: elegir un estilo vuelve a colocarlas.
 */
@Composable
internal fun SpreadPanel(page: DesignPage, only: Set<Int>, single: Boolean, now: ((DesignPage) -> DesignPage) -> Unit, onLive: ((DesignPage) -> DesignPage) -> Unit, onDone: () -> Unit) {
    val photos = page.spreadable(only); val look = page.collage ?: USUAL
    if (photos.size < 2 || photos.size > Collages.MOST_SPREAD) { DesignHint(if (photos.size < 2) "Para repartir hacen falta dos fotos o más, sin fijar, recortar ni poner en perspectiva." else "Se pueden repartir hasta ${Collages.MOST_SPREAD} fotos a la vez, y aquí hay ${photos.size}. Elige unas cuantas con «Varios».", Modifier.testTag("repartir-faltan")); return }
    val on = remember(page, only) { page.isSpread(only) }
    fun take(l: CollageLook) = now { it.spread(l, only) }
    Text(if (only.isEmpty()) "Repartir las fotos" else "Repartir las ${photos.size} elegidas", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.padding(horizontal = 20.dp))
    if (!on) DesignHint(if (page.collage == null) "Elige cómo repartirlas." else "Ahora no están repartidas. Elige un estilo para colocarlas.", Modifier.testTag("repartir-elige"))
    ToolChips(CollageStyle.entries, look.style.takeIf { on }, { it.label }, { "repartir-${it.name.lowercase()}" }, { if (!on || it != look.style) take(look.copy(style = it, way = null)) })
    val ways = remember(page.width, page.height, photos, look) { page.ways(look, only) }
    if (on && ways.size > 1) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val at = ways.indexOfFirst { it.first == look.way }.coerceAtLeast(0)
        ways.forEachIndexed { n, (id, w) -> val sel = n == at
            Box(Modifier.size(60.dp).clip(RoundedCornerShape(Radii.md)).background(if (sel) AllThisColors.SageContainer else AllThisColors.Surface).border(if (sel) 2.dp else 1.dp, if (sel) AllThisColors.Sage else AllThisColors.Outline, RoundedCornerShape(Radii.md))
                .pressable { if (!sel) take(look.copy(way = id)) }.semantics { role = Role.Button; selected = sel; contentDescription = "${look.style.label}, colocación ${n + 1} de ${ways.size}" }.padding(7.dp).testTag("repartir-manera-$n")) { Sketch(page, w) }
        }
    }
    // Lo que no se reparte sigue en su capa: puede quedar debajo.
    if (page.items.size > photos.size) DesignHint("Ocupan toda la página, así que pueden tapar lo demás. El orden se cambia en Capas.", Modifier.testTag("repartir-tapa"))
    val way = ways.firstOrNull { it.first == look.way } ?: ways[0]
    if (on) SubtleButton("Cambiar de sitio", { take(look.copy(shift = (look.shift + 1).mod(photos.size), way = way.first)) }, Modifier.padding(horizontal = 12.dp).heightIn(min = 48.dp).testTag("repartir-sitio"), icon = Icons.Outlined.SwapHoriz)
    fun slide(l: CollageLook) = onLive { it.spread(l, only) }
    if (on && look.style != CollageStyle.LOOSE) EditorSlider("Separación", look.gap, 0f..1f, percent(look.gap), USUAL.gap, "repartir-separacion", { slide(look.copy(gap = it)) }, onDone, reset = "Normal", resetLabel = "Separación normal")
    if (on) EditorSlider("Margen", look.margin, 0f..1f, percent(look.margin), USUAL.margin, "repartir-margen", { slide(look.copy(margin = it)) }, onDone, reset = "Normal", resetLabel = "Margen normal")
    if (page.cornered(only).isNotEmpty()) {
        Text("Esquinas", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.padding(horizontal = 20.dp))
        ToolChips(listOf(false, true), page.rounded(only), { if (it) "Redondeadas" else "Rectas" }, { "repartir-esquinas-$it" }, { r -> now { it.rounded(r, only) } })
    }
    // Con algo más que fotos, cambiar la medida lo dejaría fuera de sitio: para eso está «Otro tamaño».
    if (on && single && page.items.size == photos.size) {
        Text("Medida", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.padding(horizontal = 20.dp))
        ToolChips(SIZES, SIZES.firstOrNull { it.width == page.width && it.height == page.height }, { it.label }, { "repartir-medida-${SIZES.indexOf(it)}" }, { s -> now { it.copy(width = s.width, height = s.height).spread(look, only) } })
    }
    val out = page.items.count { it.kind == DesignKind.IMAGE && (it.locked || it.cut != null || it.tilt != null) }
    DesignHint((if (out > 0) "Las fotos fijadas, recortadas o en perspectiva se quedan donde están. " else "") + (if (look.style == CollageStyle.LOOSE) "" else "Las fotos se recortan para llenar su sitio, sin cambiar el original. ") + "Toca una para moverla o encuadrarla.", Modifier.testTag("repartir-nota"))
}

private val USUAL = CollageLook()
private val SIZES = Designs.sizes.take(4)
private fun percent(v: Float) = "${kotlin.math.round(v * 100).toInt()} %"

/** El reparto [l] en pequeño. */
@Composable
private fun Sketch(p: DesignPage, l: List<CollageSpot>) { val fill = AllThisColors.Sage; val line = AllThisColors.Surface
    Canvas(Modifier.fillMaxSize()) { val k = minOf(size.width / p.width, size.height / p.height); val left = (size.width - p.width * k) / 2; val top = (size.height - p.height * k) / 2
        l.forEachIndexed { n, s -> val at = Offset(left + ((s.x - s.w / 2) * k).toFloat(), top + ((s.y - s.h / 2) * k).toFloat()); val box = Size((s.w * k).toFloat(), (s.h * k).toFloat())
            rotate(s.turn.toFloat(), at + Offset(box.width / 2, box.height / 2)) { drawRect(fill.copy(alpha = if (n % 2 == 0) 0.95f else 0.6f), at, box); drawRect(line, at, box, style = Stroke(1.dp.toPx())) } } }
}
