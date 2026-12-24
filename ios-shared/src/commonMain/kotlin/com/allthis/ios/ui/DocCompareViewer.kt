package com.allthis.ios.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.Compared
import com.allthis.ios.data.DocChange
import com.allthis.ios.data.DocCompare
import com.allthis.ios.data.DocItem
import com.allthis.ios.data.DocPages
import com.allthis.ios.data.DocSpot
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.PageLine
import com.allthis.ios.data.PageOrigin
import com.allthis.ios.data.PageSpots

/** La página de cada versión, en texto o tal como es, con las líneas del cambio marcadas. */
@Composable
internal fun DocCompareViewer(c: Compared, change: DocChange, docs: List<DocItem>, asPage: Boolean, onBack: () -> Unit) {
    var new by remember { mutableStateOf(change.new != null) }; val side = if (new) change.new else change.old; val doc = if (new) c.result.new else c.result.old
    var page by remember(new) { mutableIntStateOf((side ?: change.new ?: change.old)!!.spot.page.coerceIn(1, doc.pages.size)) }; var msg by remember { mutableStateOf<String?>(null) }
    val p = doc.pages[page - 1]; val item = docs.firstOrNull { it.id == if (new) c.newId else c.oldId }; val list = rememberLazyListState()
    val first = side?.spot?.let { s -> p.lines.indices.firstOrNull { marks(s, page, it) } }
    LaunchedEffect(new, page) { list.scrollToItem(if (first == null) 0 else first + 1) }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Originales", onBack)
        ChoiceChips(listOf(false, true), new, { if (it) "Ahora" else "Antes" }, { new = it }, Modifier.padding(horizontal = 16.dp).testTag("comparar-lado"))
        val paged = item != null && DocCompare.hasImage(item)
        if (paged) ChoiceChips(listOf(false, true), asPage, { if (it) "Página" else "Texto" }, { DocCompare.view(it) }, Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp).testTag("comparar-vista"))
        if (paged && asPage) {
            val on = remember(p, side) { if (side == null) emptyList() else p.lines.indices.filter { marks(side.spot, page, it) }.map { p.lines[it] } }; val spots = remember(on) { PageSpots.of(on, side?.spot?.let { it.page..it.endPage }, change.repeated) }
            DocComparePage(item!!, page, spots, p.origin != PageOrigin.UNREAD, Modifier.weight(1f).fillMaxWidth(), head = {
                if (side == null) NotHere(change); Repeated(change); if (doc.pages.size > 1) Turn(page, doc.pages.size) { page = it }
                if (p.origin == PageOrigin.UNREAD) CompareSay((if (page > DocPages.MAX) "De momento solo se leen las primeras ${DocPages.MAX} páginas." else "Esta página no se ha leído.") + " Aquí puede haber cambios sin marcar.", "comparar-sin-leer") else if (p.missing != null) CompareSay("Tiene ${p.missing} que no se ha leído: ahí puede haber cambios sin marcar.", "comparar-falta")
            }) { if (p.lines.any { it.picture }) Pictured(); on.forEach { Doubt(it) } }
            return@Column
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("comparar-original"), list, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            item {
                Column(Modifier.padding(bottom = 8.dp)) {
                    Text(item?.title.orEmpty(), fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
                    if (side == null) NotHere(change)
                    Repeated(change)
                    if (doc.pages.size > 1) Turn(page, doc.pages.size) { page = it }
                    if (p.origin == PageOrigin.UNREAD) CompareSay(if (page > DocPages.MAX) "De momento solo se leen las primeras ${DocPages.MAX} páginas. Mírala en el original." else "Esta página no se ha leído. Mírala en el original.", "comparar-sin-leer") else if (p.missing != null) CompareSay("Tiene ${p.missing} que aquí no se ve.", "comparar-falta")
                    if (p.lines.any { it.picture }) Pictured()
                }
            }
            itemsIndexed(p.lines) { i, l ->
                val on = side != null && marks(side.spot, page, i); val shape = RoundedCornerShape(8.dp)
                Text(l.text.ifBlank { " " }, style = MaterialTheme.typography.bodyMedium, fontWeight = if (on) FontWeight.SemiBold else null, color = AllThisColors.Ink,
                    modifier = Modifier.fillMaxWidth().then(if (on) Modifier.background(AllThisColors.SageContainer, shape).border(1.dp, AllThisColors.SageDark, shape).semantics { contentDescription = (if (change.repeated) "Línea que se repite: " else "Aquí está el cambio: ") + l.text }.testTag("comparar-marca") else Modifier).padding(horizontal = 8.dp, vertical = 3.dp))
                Doubt(l, Modifier.padding(horizontal = 8.dp))
            }
            item {
                Column(Modifier.padding(top = 12.dp)) {
                    SubtleButton("Abrir el original", { if (item != null && FileIo.exists(item.path)) FileIo.preview(item.path) else msg = "No se encuentra el archivo en este iPhone." }, Modifier.heightIn(min = 48.dp).testTag("comparar-abrir-original"), icon = AllThisIcons.OpenExternal)
                    Hint("Aquí ves el texto leído, sin su diseño." + if (doc.pages.size > 1) " El original se abre por el principio: busca la página $page." else ""); msg?.let { CompareSay(it, "comparar-mensaje") }
                }
            }
        }
    }
}

/** Un encabezado o un pie: la marca cae en una de las páginas donde sale, no en la que cambia. */
@Composable
private fun Repeated(change: DocChange) { if (change.repeated) CompareSay("${change.notes.first()} Solo se marca una de las veces que sale.", "comparar-repetida") }
@Composable
private fun Pictured() = Hint("Leído de una imagen: puede haber letras mal leídas.", Modifier.testTag("comparar-de-imagen"))
@Composable
private fun Doubt(l: PageLine, modifier: Modifier = Modifier) { l.doubt?.let { Hint(if (it.isEmpty()) "Lectura poco segura" else "Otra lectura: «$it»", modifier.testTag("comparar-duda")) } }
@Composable
private fun NotHere(change: DocChange) = CompareSay(if (change.uncertain) "Eso no se ha encontrado en lo que se ha leído de esta versión." else "Eso no aparece en esta versión.", "comparar-no-esta")
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Turn(page: Int, of: Int, go: (Int) -> Unit) { Text("Página $page de $of", color = AllThisColors.InkSoft, modifier = Modifier.testTag("comparar-num"))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) { if (page > 1) SubtleButton("Anterior", { go(page - 1) }, Modifier.heightIn(min = 48.dp).testTag("comparar-pag-antes")); if (page < of) SubtleButton("Siguiente", { go(page + 1) }, Modifier.heightIn(min = 48.dp).testTag("comparar-pag-despues")) } }

private fun marks(s: DocSpot, page: Int, line: Int) = when { page < s.page || page > s.endPage -> false; page == s.page && line < s.line -> false; page == s.endPage && line > s.endLine -> false; else -> true }
