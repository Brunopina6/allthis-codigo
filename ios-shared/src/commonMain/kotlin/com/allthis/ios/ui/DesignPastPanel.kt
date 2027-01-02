package com.allthis.ios.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.TextFields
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.Radii
import com.allthis.ios.data.DesignItem
import com.allthis.ios.data.DesignKind
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.Designs
import com.allthis.ios.data.GoneItem
import com.allthis.ios.data.ItemPast
import com.allthis.ios.data.ItemStep

/** Los pasos que se enseñan de una vez, y las fotos distintas que se abren para sus miniaturas. */
private const val SHOWN = 12

/** Las fotos de [l] en pequeño: las de antes ya no están entre las del lienzo. */
@Composable
private fun oldPictures(id: String, l: List<DesignItem>): (String) -> ImageBitmap? {
    val sheet = remember(l) { DesignPage(96, 96, items = l.filter { it.image != null }.distinctBy { it.image!!.key }.take(SHOWN).mapIndexed { n, i -> DesignItem(n + 1, DesignKind.IMAGE, 48f, 48f, 96f, 96f, file = i.file, fileW = i.fileW, fileH = i.fileH, cut = i.cut) }) }
    return rememberDesignPictures(id, sheet, 96).bitmaps::get
}

/** Cómo era. Un texto se lee al lado: en pequeño no se entendería. */
@Composable
private fun Small(i: DesignItem, images: (String) -> ImageBitmap?) = Box(Modifier.size(44.dp).clip(RoundedCornerShape(Radii.md)).background(AllThisColors.SurfaceSubtle).padding(4.dp), contentAlignment = Alignment.Center) {
    if (i.kind == DesignKind.TEXT || i.empty || i.image?.let { images(it.key) == null } == true) Icon(if (i.kind == DesignKind.TEXT) Icons.Outlined.TextFields else AllThisIcons.Image, null, tint = AllThisColors.SageDeep, modifier = Modifier.size(22.dp))
    else Canvas(Modifier.fillMaxSize()) { with(DesignDraw) { sample(i, images) } }
}

@Composable
private fun PastRow(i: DesignItem, what: String, more: String?, says: String, tag: String, images: (String) -> ImageBitmap?, on: Boolean = false, /** En su línea y entero. */ told: String? = null, onClick: (() -> Unit)?) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(Radii.md)).background(if (on) AllThisColors.SageContainer else AllThisColors.Surface).heightIn(min = 52.dp)
        .then(if (onClick == null) Modifier.semantics(mergeDescendants = true) { contentDescription = says } else Modifier.pressable(onClick = onClick).semantics(mergeDescendants = true) { contentDescription = says; role = Role.Button }).padding(horizontal = 8.dp, vertical = 4.dp).testTag(tag),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
) {
    Small(i, images)
    Column(Modifier.weight(1f).clearAndSetSemantics {}) {
        Text(what, style = MaterialTheme.typography.bodyMedium, color = if (on) AllThisColors.SageDeep else AllThisColors.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (told != null) Text(told, style = MaterialTheme.typography.bodySmall, color = if (on) AllThisColors.SageDeep else AllThisColors.InkSoft)
        if (more != null) Text(more, style = MaterialTheme.typography.bodySmall, color = if (on) AllThisColors.SageDeep else AllThisColors.InkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (onClick != null) Icon(AllThisIcons.Undo, null, tint = AllThisColors.InkSoft, modifier = Modifier.size(20.dp))
}

/** Un aviso de lo que se acaba de hacer. Solo vale mientras el historial ([now]) siga siendo el de entonces: después ya no sería cierto. */
private class Said(val at: Any, val text: String)
internal const val LATE = "Ese paso ya no está guardado. No ha cambiado nada."

private fun DesignItem.words() = if (kind == DesignKind.TEXT) "«${Designs.cut(text.replace('\n', ' '), 40)}»" else null

/** Lo que se ha hecho en una capa. Tocar un paso la deja como quedó entonces. [now]: el historial del proyecto. [same]: qué decir de un paso que se ve igual que ahora; null si algo más era distinto. [tell]: qué más se dice de un paso, escrito y hablado. [back]: null si se ha hecho; si no, qué decir. */
@Composable
internal fun PastPanel(id: String, layer: Int, steps: List<ItemStep>, now: () -> Any, same: (ItemStep) -> String? = { "Igual que ahora" }, tell: (ItemStep) -> Pair<String, String>? = { null }, note: String = "", back: (ItemStep) -> String?) {
    var said by remember(layer) { mutableStateOf<Said?>(null) }; rememberDesignArts(remember(steps) { DesignPage(96, 96, items = steps.map { it.item }) })
    DesignHint(said?.takeIf { it.at === now() }?.text ?: if (steps.size < 2) "Aquí verás los cambios que hagas en esta capa." else "Toca un paso para volver a él. Las demás capas no cambian.$note", Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("diseno-pasado-que"))
    if (steps.size < 2) return
    var all by remember(layer) { mutableStateOf(false) }; val l = if (all) steps else steps.take(SHOWN); val images = oldPictures(id, l.map { it.item })
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        l.forEachIndexed { n, s -> val told = tell(s); val words = s.item.words(); val which = "Paso ${steps.size - n} de ${steps.size}: ${s.what}" + (words?.let { ". Dice $it" } ?: "") + (told?.let { ". ${it.second}" } ?: ""); val equal = if (ItemPast.changes(s.item, steps[0].item).isEmpty()) same(s) else null
            if (n == 0) PastRow(s.item, s.what, listOfNotNull("Así está ahora", words).joinToString(" · "), "$which. Así está ahora", "diseno-pasado-0", images, on = true, told = told?.first, onClick = null)
            else if (equal != null) PastRow(s.item, s.what, listOfNotNull(equal, words).joinToString(" · "), "$which. $equal", "diseno-pasado-$n", images, told = told?.first, onClick = null)
            else PastRow(s.item, s.what, words, "$which. Volver aquí", "diseno-pasado-$n", images, told = told?.first) { val why = back(s); said = Said(now(), why ?: "Hecho. Con Deshacer vuelve como estaba.") } }
    }
    if (l.size < steps.size) SubtleButton("Ver los ${steps.size - l.size} anteriores", { all = true }, Modifier.padding(horizontal = 12.dp).heightIn(min = 48.dp).testTag("diseno-pasado-todos"))
}

/** Las capas que se quitaron, para volver a ponerlas sin deshacer lo demás. */
@Composable
internal fun GonePanel(id: String, gone: List<GoneItem>, room: Boolean, now: () -> Any, tell: (GoneItem) -> Pair<String, String>? = { null }, /** Null si se ha puesto; si no, o si hay algo más que contar, qué decir. */ bring: (GoneItem) -> String?) {
    var said by remember(id) { mutableStateOf<Said?>(null) }
    said?.takeIf { it.at === now() }?.let { DesignHint(it.text, Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("diseno-quitadas-hecho")) }
    if (gone.isEmpty()) return
    // Con número las que se llaman igual, para distinguirlas sin verlas.
    val sheet = remember(gone) { DesignPage(96, 96, items = gone.mapIndexed { n, g -> g.item.copy(id = n + 1) }) }; rememberDesignArts(sheet); val names = sheet.titles()
    val images = oldPictures(id, gone.map { it.item })
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Quitadas", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.padding(start = 8.dp, top = 8.dp).semantics { heading() })
        Text(if (room) "Toca una para volver a ponerla. Lo demás no cambia." else "No caben más capas. Quita alguna para recuperar otra.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(start = 8.dp).testTag("diseno-quitadas-que"))
        if (room) gone.forEachIndexed { n, g -> PastRow(g.item, if (g.item.kind == DesignKind.TEXT) "Texto" else g.item.title(), g.item.words(), "Recuperar ${names[n + 1]}" + (tell(g)?.let { ". ${it.second}" } ?: ""), "diseno-quitada-$n", images, told = tell(g)?.first) { val why = bring(g); said = Said(now(), why ?: "${g.item.title()}: recuperado. Con Deshacer se vuelve a quitar.") } }
        if (gone.size == ItemPast.GONE) Text("Se ofrecen las ${ItemPast.GONE} últimas. Para las de antes, usa Deshacer.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(start = 8.dp))
    }
}
