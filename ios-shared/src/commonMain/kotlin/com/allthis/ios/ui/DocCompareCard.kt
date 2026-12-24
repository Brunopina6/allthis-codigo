package com.allthis.ios.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.ChangeGroup
import com.allthis.ios.data.DocChange
import com.allthis.ios.data.DocSide

/** Qué es, en una palabra. No dice si es bueno o malo. */
internal fun DocChange.what(): String = when {
    group == ChangeGroup.MOVED -> "Cambiado de sitio"
    old == null -> if (uncertain) "No se ha encontrado en la anterior" else "Solo está en la nueva"
    new == null -> if (uncertain) "No se ha encontrado en la nueva" else "Solo está en la anterior"
    kinds.isNotEmpty() -> kinds.joinToString(" y ") { it.label }.lowercase().replaceFirstChar { it.uppercase() }
    group == ChangeGroup.NUMBERING -> "Numeración"
    group == ChangeGroup.MINOR -> "Escrito de otra forma"
    else -> "Texto"
}
internal fun DocSide.where() = "Página ${spot.page}" + (if (spot.endPage != spot.page) " a ${spot.endPage}" else "") + clause?.let { " · $it" }.orEmpty()

@Composable
internal fun ChangeCard(c: DocChange, at: Int, of: Int, checked: Boolean, onCheck: () -> Unit, onLook: () -> Unit) = AllThisCard(Modifier.fillMaxWidth().testTag("comparar-cambio-$at")) {
    Text("${at + 1} de $of · ${c.what()}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = AllThisColors.SageDark, modifier = Modifier.semantics { heading(); contentDescription = "Cambio ${at + 1} de $of. ${c.what()}" })
    if (c.uncertain) Text("Puede que no sea un cambio.", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink, modifier = Modifier.padding(top = 4.dp))
    if (c.group == ChangeGroup.MOVED) { SideText("Antes: ${c.old!!.where()}", null, false); SideText("Ahora: ${c.new!!.where()}", c.new, false) }
    else { c.old?.let { SideText("Antes · ${it.where()}", it, !c.uncertain && (c.new == null || c.group != ChangeGroup.NUMBERING)) }; c.new?.let { SideText("Ahora · ${it.where()}", it, false) } }
    c.notes.forEach { Text(it, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.padding(top = 6.dp).testTag("comparar-nota")) }
    SubtleButton("Ver en los originales", onLook, Modifier.heightIn(min = 48.dp).testTag("comparar-ver-$at"), icon = AllThisIcons.Visibility)
    SubtleButton(if (checked) "Revisado" else "Marcar como revisado", onCheck, Modifier.heightIn(min = 48.dp).semantics { stateDescription = if (checked) "Revisado" else "Sin revisar" }.testTag("comparar-revisado-$at"), icon = if (checked) AllThisIcons.Check else null)
}

private val money = Regex("(?<=\\d) (?=[€$£%])")
/** Lo que cambia, en negrita, con las palabras de alrededor para reconocerlo. [gone]: además, tachado. */
@Composable
private fun SideText(label: String, side: DocSide?, gone: Boolean) {
    // La moneda no se separa de su cifra al cambiar de renglón.
    fun tie(t: String) = t.replace(money, "\u00A0")
    val s = side?.let { it.copy(text = tie(it.text), before = tie(it.before), after = tie(it.after)) }
    Text(label, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 8.dp)); if (s == null) return
    var whole by remember(s) { mutableStateOf(false) }; val long = s.text.length > 400
    // VoiceOver no dice qué va en negrita ni qué está tachado: primero lo que cambia, y después su frase.
    val said = (if (gone) "Quitado: " else "") + s.text + if (s.before.isBlank() && s.after.isBlank()) "" else ". En la frase: ${s.before} ${s.text} ${s.after}"
    Text(buildAnnotatedString {
        if (s.before.isNotBlank()) append("… ${s.before} ")
        withStyle(SpanStyle(fontWeight = FontWeight.Bold, background = if (gone) AllThisColors.PeachContainer else AllThisColors.SageContainer, textDecoration = if (gone) TextDecoration.LineThrough else null)) { append(if (long && !whole) s.text.take(400).substringBeforeLast(' ') + "…" else s.text) }
        if (s.after.isNotBlank() && (!long || whole)) append(" ${s.after} …")
    }, color = AllThisColors.Ink, overflow = TextOverflow.Clip, modifier = Modifier.semantics { contentDescription = said })
    if (long) SubtleButton(if (whole) "Ver menos" else "Ver entero", { whole = !whole }, Modifier.heightIn(min = 48.dp))
}
