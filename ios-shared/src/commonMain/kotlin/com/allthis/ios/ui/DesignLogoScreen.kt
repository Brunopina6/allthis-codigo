package com.allthis.ios.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.grid.GridItemSpan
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.Radii
import com.allthis.ios.data.ArtKind
import com.allthis.ios.data.ArtShelf
import com.allthis.ios.data.DesignCategory
import com.allthis.ios.data.DesignLogos
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.DesignProjects
import com.allthis.ios.data.DesignShelf
import com.allthis.ios.data.DesignTemplate
import com.allthis.ios.data.DesignTemplates
import com.allthis.ios.data.Designs
import kotlinx.coroutines.delay

/** Los colores de cada logo, tal como se dibujó. */
private const val OWN = "Los de cada uno"

/** «Crear un logo»: nombre, lema e icono, y todos los modelos con eso puesto. Al tocar uno se crea un diseño normal, con cada pieza suelta para cambiarla. */
@Composable
fun DesignLogoScreen(open: (String) -> Unit, onBack: () -> Unit) {
    var name by rememberField(""); var motto by rememberField(""); var icon by rememberField<String?>(null); var palette by rememberField(OWN); var clear by rememberField(false)
    var all by rememberField(false); var problem by rememberField<String?>(null)
    val ruler = rememberTextMeasurer(cacheSize = 64); val kit = rememberKit().getOrNull()?.takeIf { it.dresses }
    // Los modelos llevan dibujos: aquí se abre el catálogo.
    val models = remember { DesignTemplates.find("", DesignCategory.LOGO) }; val arts = rememberDesignArts(remember { models.first().page() })
    val shelf = ArtShelf.all; val art = remember(icon, shelf) { icon?.let(ArtShelf::find) }
    if (all) return DesignArtScreen("Elige un icono", ArtKind.ICON, {}, { a -> icon = a.id; all = false }, only = true) { all = false }

    // Los modelos esperan a que se deje de escribir: medirlos todos con cada letra se notaría en el teclado.
    var shown by remember { mutableStateOf(name to motto) }; LaunchedEffect(name, motto) { if (shown != name to motto) { delay(150); shown = name to motto } }

    fun page(t: DesignTemplate, name: String, motto: String): DesignPage { val p = if (palette == MINE && kit != null) kit.on(t).first() else t.page(palette.takeIf { c -> Designs.palettes.any { it.first == c } } ?: t.palette)
        return DesignDraw.fitted(DesignLogos.fill(p, name, motto, art, clear), ruler) }
    fun use(t: DesignTemplate) { val r = DesignProjects.create(if (name.isBlank()) "Logo" else "Logo de ${name.trim()}", page(t, name, motto)); problem = r.exceptionOrNull()?.message; r.getOrNull()?.let { DesignShelf.changed(); open(it.id) } }

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Crear un logo", onBack, icon = AllThisIcons.Image)
        LazyVerticalGrid(GridCells.Fixed(if (LocalDensity.current.fontScale >= 1.4f) 1 else 2), Modifier.fillMaxSize().testTag("logo-lista"), contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item(key = "datos", span = { GridItemSpan(maxLineSpan) }) { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AllThisTextField(name, { name = Designs.cut(it, DesignLogos.MAX_NAME) }, "Nombre", Modifier.fillMaxWidth().testTag("logo-nombre"), placeholder = "El de tu negocio, equipo o proyecto")
                AllThisTextField(motto, { motto = Designs.cut(it, DesignLogos.MAX_MOTTO) }, "Lema (opcional)", Modifier.fillMaxWidth().testTag("logo-lema"), placeholder = "Desde 1998, pan del bueno…")
                Text("Icono", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                if (shelf != null) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val ink = AllThisColors.Ink.toArgb().toLong() and 0xFFFFFFFF
                    // El elegido en «Más iconos» se ve también aquí, el primero.
                    (listOfNotNull(icon?.takeIf { it !in DesignLogos.icons }) + DesignLogos.icons).mapNotNull(ArtShelf::find).forEach { a ->
                        ArtTile(remember(a, ink) { Designs.art(DesignPage(1000, 1000), a).copy(color = ink) }, a.name, "logo-icono-${a.id}", Modifier.size(56.dp), on = a.id == icon) { icon = if (icon == a.id) null else a.id }
                    }
                }
                arts.problem?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("logo-dibujos")); arts.retry?.let { again -> SubtleButton("Reintentar", again, Modifier.testTag("logo-reintentar")) } }
                SubtleButton("Más iconos", { all = true }, Modifier.testTag("logo-mas-iconos"), icon = AllThisIcons.Search)
                Text("Colores", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (listOf(OWN) + listOfNotNull(MINE.takeIf { kit != null }) + Designs.palettes.map { it.first }).forEach { c -> Toggle(c, c == palette, "logo-color-${DesignTemplates.plain(c).replace(' ', '-')}") { palette = c } }
                }
                Row { Toggle("Sin fondo", clear, "logo-sin-fondo") { clear = !clear } }
                Text("Toca un modelo para abrirlo: podrás cambiar cada letra, forma y color. " + if (clear) "Sin fondo, guárdalo en PNG para ponerlo encima de otra cosa." else "Un nombre muy largo se ve más pequeño.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                problem?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("logo-problema")) }
            } }
            items(models, key = { it.id }) { t ->
                val p = remember(shown, art, palette, clear, kit) { page(t, shown.first, shown.second) }
                AllThisCard(Modifier.fillMaxWidth().testTag("logo-modelo-${t.id}").semantics { contentDescription = "Usar el modelo ${t.name}" }, contentPadding = PaddingValues(10.dp), onClick = { use(t) }) {
                    Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(Radii.md)).background(AllThisColors.SurfaceSubtle).padding(8.dp)) { DesignPreview(p, { null }, Modifier.fillMaxSize()) }
                    Text(t.name, style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
    }
}
