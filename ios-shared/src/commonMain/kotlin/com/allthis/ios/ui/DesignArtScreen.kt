package com.allthis.ios.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.Radii
import com.allthis.ios.OverrideBack
import com.allthis.ios.data.Art
import com.allthis.ios.data.ArtKind
import com.allthis.ios.data.ArtShelf
import com.allthis.ios.data.DesignItem
import com.allthis.ios.data.DesignKind
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.DesignShape
import com.allthis.ios.data.DesignTemplates
import com.allthis.ios.data.Designs
import kotlinx.coroutines.withContext

/** Los dibujos de una página: si falta alguno, [problem] lo dice; [retry] es null cuando reintentar no sirve. */
internal class DesignArts(val problem: String?, val retry: (() -> Unit)?)

@Composable
internal fun rememberDesignArts(p: DesignPage): DesignArts {
    val ids = p.items.mapNotNull { it.art }; val ui = LocalUiContext.current
    var failed by remember { mutableStateOf(false) }; var attempt by remember { mutableStateOf(0) }
    LaunchedEffect(ids.isEmpty(), attempt) { if (ids.isNotEmpty()) withContext(ui) { failed = !ArtShelf.load() } }
    return when {
        ids.isEmpty() -> DesignArts(null, null)
        ArtShelf.all == null -> if (failed) DesignArts("No se ha podido abrir el catálogo de dibujos. El diseño no ha cambiado.") { failed = false; attempt++ } else DesignArts(null, null)
        ids.any { ArtShelf.find(it) == null } -> DesignArts("Un dibujo de esta página no está en esta versión de AllThis. Sigue guardado, pero no se ve.", null)
        else -> DesignArts(null, null)
    }
}

/** Una forma o un dibujo en su casilla. */
@Composable
internal fun ArtTile(i: DesignItem, name: String, tag: String, modifier: Modifier = Modifier, on: Boolean? = null, paper: Color? = null, onClick: () -> Unit) = Box(
    modifier.clip(RoundedCornerShape(Radii.md)).background(paper ?: if (on == true) AllThisColors.SageContainer else AllThisColors.Surface)
        .border(if (on == true) 2.dp else 1.dp, if (on == true) AllThisColors.SageDeep else AllThisColors.Outline, RoundedCornerShape(Radii.md))
        .pressable(onClick = onClick).semantics { role = Role.Button; contentDescription = name; if (on != null) selected = on }.testTag(tag).padding(10.dp),
) { Canvas(Modifier.fillMaxSize()) { with(DesignDraw) { sample(i) } } }

private val unit = DesignPage(1000, 1000)

/** Todas las formas en una tira, dibujadas. */
@Composable
internal fun ShapeStrip(shapes: List<DesignShape>, selected: DesignShape?, tag: (DesignShape) -> String, side: Dp = 56.dp, onPick: (DesignShape) -> Unit) {
    val c = AllThisColors.Ink.toArgb().toLong() and 0xFFFFFFFF
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        shapes.forEach { s -> ArtTile(Designs.shape(unit, s).copy(color = c), s.label, tag(s), Modifier.size(side), on = selected?.let { it == s }) { onPick(s) } }
    }
}

private const val SHAPES = "Formas"

/** «Elementos»: formas, pegatinas, iconos e ilustraciones, con buscador. [title]: si se cambia uno por otro, se dice. */
@Composable
internal fun DesignArtScreen(title: String, start: ArtKind?, onShape: (DesignShape) -> Unit, onArt: (Art) -> Unit, /** Solo los de [start]: lo demás no serviría aquí. */ only: Boolean = false, onBack: () -> Unit) {
    var tab by rememberField(start?.label ?: SHAPES)
    var group by rememberField<String?>(null)
    var query by rememberField("")
    var failed by remember { mutableStateOf(false) }; var attempt by remember { mutableStateOf(0) }
    val ui = LocalUiContext.current
    LaunchedEffect(attempt) { withContext(ui) { failed = !ArtShelf.load() } }
    OverrideBack { onBack() }
    val kind = ArtKind.entries.firstOrNull { it.label == tab }
    val all = ArtShelf.all
    fun shapes(q: String) = DesignTemplates.plain(q.trim()).let { w -> DesignShape.entries.filter { w in DesignTemplates.plain(it.label) } }
    val arts = remember(kind, query, group, all) { kind?.let { ArtShelf.search(it, query, group) }.orEmpty() }
    val figures = if (kind == null) shapes(query) else emptyList()
    val ink = AllThisColors.Ink.toArgb().toLong() and 0xFFFFFFFF
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(title, onBack)
        AllThisTextField(query, { query = it.take(60) }, "Buscar", Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("elementos-buscar"), placeholder = "corazón, gato, flecha…", leading = AllThisIcons.Search)
        if (!only) ToolChips(listOf(SHAPES) + ArtKind.entries.map { it.label }, tab, { it }, { "elementos-${it.lowercase()}" }, { tab = it; group = null }, Modifier.padding(top = 8.dp))
        if (kind != null) { val groups = remember(kind, all) { all.orEmpty().filter { it.kind == kind }.map { it.group }.distinct() }
            if (groups.size > 1) ToolChips(listOf<String?>(null) + groups, group, { it ?: "Todo" }, { "elementos-grupo-${DesignTemplates.plain(it ?: "todo").replace(' ', '-')}" }, { group = it }, Modifier.padding(top = 8.dp)) }
        when {
            kind != null && all == null -> if (failed) Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                EmptyState(AllThisIcons.Warning, "No se ha podido abrir el catálogo", "Tu diseño no ha cambiado.", Modifier.fillMaxWidth().testTag("elementos-problema"))
                SubtleButton("Reintentar", { failed = false; attempt++ }, Modifier.testTag("elementos-reintentar"))
            } else Text("Abriendo el catálogo…", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.padding(20.dp).semantics { liveRegion = LiveRegionMode.Polite })
            arts.isEmpty() && figures.isEmpty() -> Column(Modifier.fillMaxWidth().testTag("elementos-vacio"), horizontalAlignment = Alignment.CenterHorizontally) {
                EmptyState(AllThisIcons.Search, "Nada con ese nombre aquí", "Prueba con otra palabra" + if (group != null) " o elige «Todo»." else ".", Modifier.fillMaxWidth())
                // Quizá está, pero en otra de las colecciones.
                if (!only && shapes(query).isNotEmpty() && kind != null) SubtleButton("Ver ${shapes(query).size} en Formas", { tab = SHAPES; group = null }, Modifier.testTag("elementos-ir-formas"))
                ArtKind.entries.filter { !only && it != kind }.forEach { k -> val n = ArtShelf.search(k, query).size; if (n > 0) SubtleButton("Ver $n en ${k.label}", { tab = k.label; group = null }, Modifier.testTag("elementos-ir-${k.label.lowercase()}")) }
            }
            // Al cambiar de colección, de grupo o de búsqueda se empieza por arriba.
            else -> LazyVerticalGrid(GridCells.Adaptive(if (kind == ArtKind.DRAWING) 128.dp else 72.dp), Modifier.fillMaxSize().testTag("elementos-lista"), remember(tab, group, query) { LazyGridState() }, contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(figures, key = { it.name }) { s -> ArtTile(remember(s, ink) { Designs.shape(unit, s).copy(color = ink) }, s.label, "elemento-${s.name.lowercase()}", Modifier.fillMaxWidth().aspectRatio(1f)) { onShape(s) } }
                items(arts, key = { it.id }) { a ->
                    // Las líneas de una ilustración son negras: siempre sobre papel claro.
                    val i = remember(a, ink) { Designs.art(unit, a).let { if (a.kind == ArtKind.ICON) it.copy(color = ink) else it } }
                    ArtTile(i, a.name, "elemento-${a.id}", Modifier.fillMaxWidth().aspectRatio(1f), paper = if (a.kind == ArtKind.DRAWING) Color(0xFFFBF8F1) else null) { onArt(a) }
                }
            }
        }
    }
}

/** Lo propio de un dibujo del catálogo: cambiarlo por otro y volverlo. */
@Composable
internal fun ArtPanel(i: DesignItem, swap: () -> Unit, mirror: () -> Unit) {
    SubtleButton("Cambiar por otro", swap, Modifier.padding(horizontal = 12.dp).testTag("diseno-cambiar-dibujo"), icon = AllThisIcons.Refresh)
    if (i.kind == DesignKind.SHAPE) Row(Modifier.padding(horizontal = 16.dp)) { Toggle("Espejo", i.mirror, "diseno-espejo") { mirror() } }
}
