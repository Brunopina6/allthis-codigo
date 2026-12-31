package com.allthis.ios.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.Radii
import com.allthis.ios.data.DesignHistory
import com.allthis.ios.data.DesignKind
import com.allthis.ios.data.DesignPage

/** Las páginas del diseño: verlas, ir a una, añadir, duplicar, ordenar y quitar. Todo se deshace con el mismo botón que lo demás. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PagesPanel(id: String, pages: List<DesignPage>, here: Int, notice: String?, go: (Int) -> Unit, add: () -> Unit, duplicate: () -> Unit, move: (Int) -> Unit, remove: () -> Unit, adapt: () -> Unit, /** Lo que dura en el vídeo; null si aquí no se pueden hacer. */ movie: (@Composable () -> Unit)?) {
    val full = pages.size >= DesignHistory.MAX_PAGES
    Text("Página ${here + 1} de ${pages.size}", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.padding(horizontal = 20.dp).semantics { liveRegion = LiveRegionMode.Polite }.testTag("diseno-pagina-actual"))
    val row = rememberLazyListState(initialFirstVisibleItemIndex = maxOf(0, here - 1))
    LaunchedEffect(here, pages.size) { if (row.layoutInfo.visibleItemsInfo.none { it.index == here && it.offset >= 0 && it.offset + it.size <= row.layoutInfo.viewportEndOffset }) row.animateScrollToItem(maxOf(0, here - 1)) }
    LazyRow(Modifier.fillMaxWidth().testTag("diseno-paginas-lista"), row, PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        itemsIndexed(pages, key = { _, p -> p.pid }) { n, p -> Thumb(id, p, n, pages.size, n == here) { go(n) } }
    }
    notice?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.padding(horizontal = 20.dp).semantics { liveRegion = LiveRegionMode.Polite }.testTag("diseno-pagina-aviso")) }
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        SubtleButton("Añadir página", add, Modifier.heightIn(min = 48.dp).testTag("diseno-pagina-anadir"), icon = AllThisIcons.Add, enabled = !full)
        SubtleButton("Duplicar", duplicate, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Duplicar esta página" }.testTag("diseno-pagina-duplicar"), icon = AllThisIcons.Duplicate, enabled = !full)
        if (pages.size > 1) {
            SubtleButton("Antes", { move(-1) }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Poner esta página antes" }.testTag("diseno-pagina-antes"), icon = AllThisIcons.ChevronLeft, enabled = here > 0)
            SubtleButton("Después", { move(1) }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Poner esta página después" }.testTag("diseno-pagina-despues"), icon = AllThisIcons.ChevronRight, enabled = here < pages.lastIndex)
            SubtleButton("Quitar", remove, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Quitar esta página" }.testTag("diseno-pagina-quitar"), icon = AllThisIcons.Delete)
        }
    }
    movie?.invoke()
    SubtleButton("Adaptar a otro tamaño", adapt, Modifier.padding(horizontal = 12.dp).heightIn(min = 48.dp).testTag("diseno-adaptar"), icon = AllThisIcons.Image)
    DesignHint(if (full) "Un diseño puede tener hasta ${DesignHistory.MAX_PAGES} páginas." else if (pages.size == 1) "La página nueva sale en blanco, con la misma medida y el mismo fondo." else "Toca una página para verla y cambiarla. En Exportar, el PDF las lleva todas.")
}

/** Elegir a qué página va lo elegido. [locked]: hay algo fijado, y entonces solo se copia. [go]: el número de la página, o null para una nueva. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CarryDialog(id: String, pages: List<DesignPage>, here: Int, count: Int, locked: Boolean, close: () -> Unit, go: (Int?, Boolean) -> Unit) {
    var copy by remember { mutableStateOf(locked) }
    AlertDialog(
        onDismissRequest = close, title = { Text("Llevar a otra página") },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (locked) Text("Hay algo fijado, así que se copia y aquí no cambia nada.", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.testTag("diseno-llevar-fijado"))
            else FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Toggle("Mover", !copy, "diseno-llevar-mover") { copy = false }; Toggle("Copiar", copy, "diseno-llevar-copiar") { copy = true }
            }
            Text((if (count == 1) "Queda" else "Quedan") + " en el mismo sitio" + (if (pages.size > 1) " de la página que toques." else "."), style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink)
            if (pages.size > 1) LazyRow(Modifier.fillMaxWidth().testTag("diseno-llevar-lista"), rememberLazyListState(maxOf(0, here - 1)), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(pages.withIndex().filter { it.index != here }, key = { it.value.pid }) { (n, p) -> Thumb(id, p, n, pages.size, false) { go(n, copy) } }
            }
            if (pages.size < DesignHistory.MAX_PAGES) SubtleButton("A una página nueva", { go(null, copy) }, Modifier.heightIn(min = 48.dp).testTag("diseno-llevar-nueva"), icon = AllThisIcons.Add)
        } },
        confirmButton = {}, dismissButton = { TextButton(close, Modifier.testTag("diseno-llevar-cancelar")) { Text("Cancelar") } },
    )
}

@Composable
private fun Thumb(id: String, p: DesignPage, n: Int, of: Int, on: Boolean, go: () -> Unit) {
    val wide = (84f * p.width / p.height).coerceIn(48f, 150f).dp
    val pics = rememberDesignPictures(id, p, with(LocalDensity.current) { wide.roundToPx() })
    val first = remember(p) { p.items.filter { it.kind == DesignKind.TEXT }.minByOrNull { it.y }?.title()?.removePrefix("Texto: ") }
    Column(
        Modifier.testTag("diseno-pagina-$n").clip(RoundedCornerShape(Radii.md)).background(if (on) AllThisColors.SageContainer else AllThisColors.Surface).border(if (on) 2.dp else 1.dp, if (on) AllThisColors.SageDeep else AllThisColors.Outline, RoundedCornerShape(Radii.md))
            .pressable(onClick = go).clearAndSetSemantics { role = Role.Button; selected = on; contentDescription = "Página ${n + 1} de $of" + (first?.let { ": $it" } ?: ""); onClick { go(); true } }.padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        DesignPreview(p, pics.bitmaps::get, Modifier.height(84.dp).width(wide))
        Text("${n + 1}", style = MaterialTheme.typography.labelMedium, color = if (on) AllThisColors.SageDeep else AllThisColors.InkSoft)
    }
}
