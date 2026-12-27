package com.allthis.ios.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.Radii
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.ios.OverrideBack
import com.allthis.ios.data.DesignItem
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.DesignTemplates
import com.allthis.ios.data.DesignTexts
import com.allthis.ios.data.DesignTones
import com.allthis.ios.data.Designs
import com.allthis.ios.data.TextGroup

private const val THESE = "De este diseño"

/** «Textos con diseño»: composiciones hechas, enseñadas sobre el fondo de [page] y con los colores que se elijan. */
@Composable
internal fun DesignTextsScreen(page: DesignPage, used: List<Long>, onPick: (String, List<DesignItem>) -> Unit, onBack: () -> Unit) {
    val own = remember(used) { DesignTexts.tones(used) }; val mine = rememberKit().getOrNull()?.takeIf { it.dresses }?.tones()
    val sets = listOfNotNull(own?.let { THESE to it }, mine?.let { MINE to it }) + Designs.palettes.map { (n, c) -> n to DesignTones(c) }
    var set by rememberField(sets.first().first); var group by rememberField<TextGroup?>(null)
    val tones = (sets.firstOrNull { it.first == set } ?: sets.first()).second; val m = rememberTextMeasurer(cacheSize = 64)
    OverrideBack { onBack() }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Textos con diseño", onBack)
        ToolChips(listOf<TextGroup?>(null) + TextGroup.entries, group, { it?.label ?: "Todos" }, { "textos-grupo-${it?.name?.lowercase() ?: "todos"}" }, { group = it })
        ToolChips(sets.map { it.first }, set, { it }, { "textos-color-${DesignTemplates.plain(it).replace(' ', '-')}" }, { set = it }, Modifier.padding(top = 8.dp))
        LazyVerticalGrid(GridCells.Fixed(if (LocalDensity.current.fontScale >= 1.4f) 1 else 2), Modifier.fillMaxSize().testTag("textos-lista"), remember(group) { LazyGridState() }, contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(DesignTexts.all.filter { group == null || it.group == group }, key = { it.id }) { x ->
                val bare = page.copy(background = page.background ?: 0xFFFFFFFF, back = null)
                val p = remember(x, tones, bare.background, bare.background2, bare.gradient) { DesignDraw.fitted(x.sample(bare, tones), m) }
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(Radii.md)).background(AllThisColors.Surface).border(1.dp, AllThisColors.Outline, RoundedCornerShape(Radii.md))
                        .pressable { onPick(x.name, x.on(page, tones)) }.semantics(mergeDescendants = true) { role = Role.Button }.testTag("texto-${x.id}").padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(Modifier.fillMaxWidth().aspectRatio(1.35f).clip(RoundedCornerShape(Radii.sm)).background(androidx.compose.ui.graphics.Color(bare.background!!)).padding(8.dp)) { DesignPreview(p, { null }, Modifier.fillMaxSize()) }
                    Text(x.name, style = MaterialTheme.typography.labelLarge, color = AllThisColors.Ink)
                }
            }
        }
    }
}
