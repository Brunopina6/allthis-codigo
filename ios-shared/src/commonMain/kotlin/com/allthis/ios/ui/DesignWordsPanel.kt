package com.allthis.ios.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.allthis.ios.data.DesignItem
import com.allthis.ios.data.DesignRun
import com.allthis.ios.data.DesignWords
import com.allthis.ios.data.Designs

/** Palabras que se enseñan para elegir. */
private const val SHOWN = 120

/** Unas palabras de un texto con otro color, otra letra o resaltadas. Se tocan aquí, no en el lienzo: así también se puede con VoiceOver. */
@Composable
internal fun WordsPanel(i: DesignItem, used: List<Long>, set: ((DesignItem) -> DesignItem) -> Unit) {
    val words = remember(i.text) { DesignWords.of(i.text) }; var chosen by remember(i.id, i.text) { mutableStateOf(emptySet<Int>()) }; var behind by remember(i.id) { mutableStateOf(false) }
    if (words.isEmpty()) return DesignHint("Este texto no tiene palabras.")
    fun on(f: (DesignRun) -> DesignRun) = set { DesignWords.on(it, chosen, f) }
    if (chosen.isEmpty()) DesignHint("Toca las palabras que quieras cambiar.", Modifier.testTag("diseno-palabras-ayuda"))
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        words.take(SHOWN).forEachIndexed { n, w -> Toggle(Designs.cut(i.text.substring(w), 24), n in chosen, "diseno-palabra-$n") { chosen = if (n in chosen) chosen - n else chosen + n } }
    }
    if (words.size > SHOWN) DesignHint("Se pueden elegir las primeras $SHOWN palabras.")
    if (chosen.isEmpty()) return
    val at = DesignWords.at(i, chosen); val bold = at.all { it.bold ?: i.bold }; val italic = at.all { it.italic ?: i.italic }; val line = at.all { it.line }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Toggle("Negrita", bold, "diseno-palabras-negrita") { on { r -> r.copy(bold = (!bold).takeIf { it != i.bold }) } }
        Toggle("Cursiva", italic, "diseno-palabras-cursiva") { on { r -> r.copy(italic = (!italic).takeIf { it != i.italic }) } }
        Toggle("Subrayado", line, "diseno-palabras-subrayado") { on { it.copy(line = !line) } }
        if (at.any { !it.plain }) Toggle("Como el resto", null, "diseno-palabras-quitar") { on { DesignRun(it.from, it.to) } }
    }
    OneOfTwo("Letras", "Resaltado", behind, "diseno-palabras-letras", "diseno-palabras-resaltado", Modifier.padding(horizontal = 16.dp)) { behind = it }
    if (behind) Swatches(at.map { it.mark }.distinct().singleOrNull(), true, used, "diseno-palabras-fondo") { c -> on { it.copy(mark = c) } }
    else Swatches(at.map { it.color ?: i.color }.distinct().singleOrNull(), false, used, "diseno-palabras-color") { c -> on { it.copy(color = c) } }
}
