package com.allthis.ios.ui

import kotlinx.coroutines.withContext
import com.allthis.ios.data.hole
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.DesignImage
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.runtime.produceState
import androidx.compose.runtime.LaunchedEffect
import com.allthis.core.designsystem.component.WordText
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.Radii
import com.allthis.ios.OverrideBack
import com.allthis.ios.data.DesignCategory
import com.allthis.ios.data.DesignFavourites
import com.allthis.ios.data.DesignKitData
import com.allthis.ios.data.DesignProjects
import com.allthis.ios.data.DesignTones
import com.allthis.ios.data.DesignShelf
import com.allthis.ios.data.DesignTemplate
import com.allthis.ios.data.DesignTemplates
import com.allthis.ios.data.Designs

private const val ALL = "Todas"
private const val FAVS = "Favoritas"

/** La foto prestada a las vistas previas; no es un archivo. */
private const val LENT = "foto"

/** Plantillas propias del estudio: buscar, marcar, probar colores y empezar un diseño con una. Con [photo], un proyecto de foto, solo las que tienen sitio para ella, y se ven con ella puesta. */
@Composable
fun DesignTemplatesScreen(open: (String) -> Unit, onBack: () -> Unit, photo: String? = null, logo: (() -> Unit)? = null, video: (() -> Unit)? = null) {
    var query by rememberField("")
    var filter by rememberField(ALL)
    var favs by remember { mutableStateOf(DesignFavourites.load()) }
    var problem by rememberField<String?>(null)
    var chosen by rememberField<DesignTemplate?>(null)
    val measurer = rememberTextMeasurer(cacheSize = 32)
    val grid = rememberLazyGridState()
    val marked = favs.getOrNull().orEmpty()
    val kit = rememberKit().getOrNull()?.takeIf { it.dresses }
    fun star(t: DesignTemplate) { val r = DesignFavourites.toggle(t.id); problem = r.exceptionOrNull()?.message; if (r.isSuccess) favs = r }

    val shelf by DesignShelf.state.collectOnUi(); val main = mainContext(); val fonts = LocalFontFamilyResolver.current; val ui = LocalUiContext.current
    val picture by produceState<ImageBitmap?>(null, photo) { withContext(ui) { value = photo?.let { com.allthis.ios.data.PhotoProjects.open(it).first.project }?.let { photoThumb(it, fonts, clear = true) } } }
    val lent = picture?.let { DesignImage(LENT, it.width, it.height) }; val images = { f: String -> if (f == LENT) picture else null }
    fun shown(l: List<DesignPage>) = lent?.let { img -> l.hole()?.let { (n, i) -> l.mapIndexed { m, p -> if (m == n) p.edit(i.id) { it.with(img) } else p } } } ?: l
    if (photo != null) LaunchedEffect(shelf.made) { withContext(ui) { shelf.made?.takeIf { it.first == photo }?.let { DesignShelf.seenMade(); open(it.second) } } }

    /** Al salir a propósito ya no se espera el diseño que se esté haciendo: se dirá en la lista cuando esté. */
    fun leave() { if (photo != null) DesignShelf.restart(); onBack() }
    val news = shelf.photoNews?.takeIf { it.first == photo }?.second

    chosen?.let { t ->
        OverrideBack { chosen = null }
        return TemplatePreview(t, kit, t.id in marked, measurer, problem ?: news, ::shown, images, shelf.making != null, { star(t) }, { chosen = null; problem = null }) { palette ->
            problem = null
            if (photo != null) return@TemplatePreview DesignShelf.withPhoto(photo, t.name, t.dressed(palette, kit).map { DesignDraw.fitted(it, measurer) }, main, LayerInk(fonts))
            val r = DesignProjects.create(t.name, t.dressed(palette, kit).map { DesignDraw.fitted(it, measurer) })
            problem = r.exceptionOrNull()?.message
            r.getOrNull()?.let { DesignShelf.changed(); open(it.id) }
        }
    }

    if (photo != null) OverrideBack { leave() }
    val list = DesignTemplates.find(query, DesignCategory.entries.firstOrNull { it.label == filter }).filter { (filter != FAVS || it.id in marked) && (photo == null || it.photos > 0) }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(if (photo == null) "Plantillas" else "Con tu foto", ::leave, icon = AllThisIcons.Image)
        LazyVerticalGrid(GridCells.Fixed(if (LocalDensity.current.fontScale >= 1.4f) 1 else 2), Modifier.fillMaxSize().testTag("plantillas-lista"), grid, contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item(key = "buscar", span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    AllThisTextField(query, { query = it.take(60) }, "Buscar", Modifier.fillMaxWidth().testTag("plantillas-buscar"), placeholder = "boda, se vende, receta…", leading = AllThisIcons.Search)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        (listOf(ALL, FAVS) + DesignCategory.entries.filter { c -> photo == null || DesignTemplates.find("", c).any { it.photos > 0 } }.map { it.label }).forEach { f -> Toggle(f, f == filter, "plantillas-${DesignTemplates.plain(f)}") { filter = f } }
                    }
                    if (video != null) SubtleButton("Plantillas de vídeo", video, Modifier.heightIn(min = 48.dp).testTag("plantillas-video"), icon = AllThisIcons.Video)
                    if (logo != null && filter == DesignCategory.LOGO.label) SubtleButton("Verlos con tu nombre", logo, Modifier.testTag("plantillas-logo"), icon = AllThisIcons.Edit)
                    (problem ?: news ?: favs.exceptionOrNull()?.message)?.let { Problem(it) }
                }
            }
            if (list.isEmpty()) item(key = "nada", span = { GridItemSpan(maxLineSpan) }) {
                if (filter == FAVS && favs.isFailure) SubtleButton("Volver a leer las favoritas", { favs = DesignFavourites.load(); problem = null }, Modifier.testTag("plantillas-releer"))
                else if (filter == FAVS && query.isBlank()) EmptyState(AllThisIcons.Star, "Aún no hay favoritas", "Toca la estrella de una plantilla para tenerla aquí.", Modifier.fillMaxWidth().testTag("plantillas-vacio"))
                else EmptyState(AllThisIcons.Search, "Ninguna coincide", "Prueba con otra palabra o elige «Todas».", Modifier.fillMaxWidth().testTag("plantillas-vacio"))
            }
            items(list, key = { it.id }) { t ->
                AllThisCard(Modifier.fillMaxWidth().testTag("plantilla-${t.id}"), contentPadding = PaddingValues(10.dp), onClick = { chosen = t; problem = null; DesignShelf.forgetPhotoNews() }) {
                    Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(Radii.md)).background(AllThisColors.SurfaceSubtle).padding(8.dp)) {
                        DesignPreview(remember(t, lent) { DesignDraw.fitted(shown(listOf(t.page())).single(), measurer) }, images, Modifier.fillMaxSize())
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            WordText(t.name, style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, maxLines = 2)
                            Text(t.category.label + (if (t.count > 1) " · ${t.count} páginas" else ""), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        }
                        Star(t, t.id in marked) { star(t) }
                    }
                }
            }
        }
    }
}

/** Las páginas con la combinación [palette] o con «Mi estilo». */
private fun DesignTemplate.dressed(palette: String, kit: DesignKitData?) = if (palette == MINE && kit != null) kit.on(this) else pages(palette.takeIf { it != MINE } ?: this.palette)

@Composable
private fun Problem(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("plantillas-problema"))

@Composable
private fun Star(t: DesignTemplate, on: Boolean, toggle: () -> Unit) = Box(
    Modifier.size(44.dp).clip(CircleShape).pressable(onClick = toggle).semantics { role = Role.Button; selected = on; contentDescription = if (on) "Quitar ${t.name} de favoritas" else "Marcar ${t.name} como favorita" }.testTag("plantilla-favorita-${t.id}"),
    contentAlignment = Alignment.Center,
) { Icon(if (on) AllThisIcons.StarFilled else AllThisIcons.Star, null, tint = if (on) AllThisColors.SageDark else AllThisColors.InkMuted, modifier = Modifier.size(22.dp)) }

@Composable
internal fun Turn(icon: ImageVector, says: String, on: Boolean, tag: String, go: () -> Unit) = Box(
    Modifier.size(48.dp).clip(CircleShape).pressable(on, onClick = go).semantics { role = Role.Button; contentDescription = says; if (!on) disabled() }.testTag(tag), contentAlignment = Alignment.Center,
) { Icon(icon, null, tint = if (on) AllThisColors.Ink else AllThisColors.InkMuted.copy(alpha = 0.55f), modifier = Modifier.size(24.dp)) }

/** Las combinaciones de color y «Mi estilo»; primero la de la plantilla, [own]. */
@Composable
internal fun PaletteRow(own: String, kit: DesignKitData?, palette: String, pick: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // Primero la suya: así se ve cuál está puesta.
        val all = Designs.palettes.sortedBy { it.first != own }
        val mine = kit?.let { k -> MINE to (k.tones() ?: DesignTones(all.first().second)).let { listOf(it.ink, it.strong, it.mid, it.soft, it.paper) } }
        (all.take(1) + listOfNotNull(mine) + all.drop(1)).forEach { (name, colors) ->
            val on = name == palette
            Column(
                Modifier.clip(RoundedCornerShape(Radii.md)).background(if (on) AllThisColors.SageContainer else AllThisColors.Surface).border(if (on) 2.dp else 1.dp, if (on) AllThisColors.SageDeep else AllThisColors.Outline, RoundedCornerShape(Radii.md))
                    .pressable { pick(name) }.semantics(mergeDescendants = true) { role = Role.Button; selected = on }.heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 8.dp).testTag("plantilla-color-${DesignTemplates.plain(name).replace(' ', '-')}"),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row { colors.forEach { Box(Modifier.size(14.dp).background(Color(it))) } }
                Text(name, style = MaterialTheme.typography.labelMedium, color = if (on) AllThisColors.SageDeep else AllThisColors.InkSoft)
            }
        }
    }
}

/** La plantilla en grande, con las combinaciones de color. Hasta pulsar «Usar» no se crea nada. */
@Composable
private fun TemplatePreview(t: DesignTemplate, kit: DesignKitData?, fav: Boolean, measurer: TextMeasurer, problem: String?, shown: (List<DesignPage>) -> List<DesignPage>, images: (String) -> ImageBitmap?, busy: Boolean, star: () -> Unit, close: () -> Unit, use: (String) -> Unit) {
    var palette by rememberField(t.palette, false, t.id)
    var n by rememberField(0, false, t.id)
    val page = remember(palette, n, kit, images(LENT)) { DesignDraw.fitted(shown(t.dressed(palette, kit))[n], measurer) }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(t.name, close)
        DesignPreview(page, images, Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).semantics { contentDescription = "Vista previa de ${t.name}" + (if (t.count > 1) ", página ${n + 1} de ${t.count}," else "") + " con los colores $palette" }.testTag("plantilla-vista"))
        if (t.count > 1) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            Turn(AllThisIcons.ChevronLeft, "Página anterior", n > 0, "plantilla-pagina-anterior") { n-- }
            Text("${n + 1} de ${t.count}", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.padding(horizontal = 12.dp).semantics { liveRegion = LiveRegionMode.Polite; contentDescription = "Página ${n + 1} de ${t.count}" }.testTag("plantilla-pagina"))
            Turn(AllThisIcons.ChevronRight, "Página siguiente", n < t.count - 1, "plantilla-pagina-siguiente") { n++ }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${t.category.label} · ${t.width} × ${t.height}" + (if (t.photos == 0) "" else if (t.photos == 1) " · 1 foto" else " · ${t.photos} fotos"), style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.weight(1f))
            Star(t, fav, star)
        }
        PaletteRow(t.palette, kit, palette) { palette = it }
        problem?.let { Box(Modifier.padding(horizontal = 16.dp)) { Problem(it) } }
        PrimaryButton(if (busy) "Preparando la foto…" else "Usar esta plantilla", { use(palette) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).testTag("plantilla-usar"), enabled = !busy, icon = AllThisIcons.Edit)
    }
}
