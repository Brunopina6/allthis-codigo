package com.allthis.ios.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.runtime.DisposableEffect
import com.allthis.ios.data.KeptCuts
import com.allthis.ios.data.DesignTrace
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.Radii
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.ContentPaste
import com.allthis.ios.data.ArtKind
import androidx.compose.runtime.LaunchedEffect
import com.allthis.ios.data.CutBox
import com.allthis.ios.data.CutClip
import com.allthis.ios.data.cutTo
import com.allthis.ios.data.mended
import com.allthis.ios.data.pin
import com.allthis.ios.data.pinTo
import com.allthis.ios.data.DesignAlign
import com.allthis.ios.data.DesignArc
import com.allthis.ios.data.bent
import com.allthis.ios.data.DesignImage
import com.allthis.ios.data.DesignItem
import com.allthis.ios.data.DesignKind
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.DesignProject
import com.allthis.ios.data.DesignShape
import com.allthis.ios.data.Designs
import kotlinx.coroutines.withContext
import com.allthis.ios.data.CurveChannel
import com.allthis.ios.data.ItemLight
import com.allthis.ios.data.ItemTilt
import com.allthis.ios.data.TopMix
import com.allthis.ios.data.withGroup
import com.allthis.ios.data.ExportQuality
import com.allthis.ios.data.ExportState
import com.allthis.ios.data.PhotoPicker
import kotlin.math.abs
import kotlin.math.roundToInt

// Los grupos de herramientas del estudio de diseño (la pantalla está en DesignEditor.kt).

internal enum class ItemTool(val label: String) { CONTENT("Contenido"), CUT("Recortar"), LIGHT("Luz y color"), FONT("Letra"), WORDS("Palabras"), COLOR("Color"), SIZE("Tamaño y giro"), TILT("Perspectiva"), PLACE("Posición"), EFFECTS("Efectos"), FLOOR("Suelo"), OPACITY("Opacidad"), MIX("Mezcla"), STYLE("Estilo"), PAST("Historial") }

@Composable
internal fun DesignHint(text: String, modifier: Modifier = Modifier) = Text(text, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = modifier.padding(horizontal = 20.dp))

@Composable
internal fun AddPanel(adding: Boolean, receiving: Boolean, onText: () -> Unit, onImage: () -> Unit, onLogo: (DesignImage) -> Unit, onTexts: () -> Unit, onArts: (ArtKind?) -> Unit, onCode: (String) -> Unit, onDraw: () -> Unit, onPaste: (CutClip.Clip) -> Unit, onShape: (DesignShape) -> Unit) {
    var coding by remember { mutableStateOf(false) }; if (coding) CodeDialog(null, { coding = false }, onCode)
    val logos = rememberKit().getOrNull()?.logos.orEmpty()
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Texto y foto van juntos para que lo demás no quede fuera de la vista; con letra grande no caben y van uno debajo del otro.
        if (LocalDensity.current.fontScale > 1.3f) { AddText(onText, Modifier.fillMaxWidth()); AddPhoto(adding, receiving, onImage, Modifier.fillMaxWidth()) }
        else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { AddText(onText, Modifier.weight(1f)); AddPhoto(adding, receiving, onImage, Modifier.weight(1f)) }
        if (LocalDensity.current.fontScale > 1.3f) { AddDrawing(onDraw, Modifier.fillMaxWidth()); AddCode({ coding = true }, Modifier.fillMaxWidth()) }
        else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { AddDrawing(onDraw, Modifier.weight(1f)); AddCode({ coding = true }, Modifier.weight(1f)) }
        rememberCut()?.let { c -> SubtleButton("Pegar recorte", { onPaste(c) }, Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("diseno-pegar-recorte"), icon = Icons.Outlined.ContentPaste, enabled = !adding) }
        SubtleButton("Textos con diseño", onTexts, Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("diseno-textos"), icon = AllThisIcons.Star)
        if (adding && receiving) SubtleButton("Cancelar", { PhotoPicker.cancel() }, Modifier.testTag("diseno-cancelar-foto"))
        if (logos.isNotEmpty()) Text("Tus logos", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
    }
    if (logos.isNotEmpty()) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        logos.forEachIndexed { n, l -> LogoView(l, Modifier.size(64.dp).clip(RoundedCornerShape(Radii.md)).alpha(if (adding) 0.5f else 1f).pressable(!adding) { onLogo(l) }.semantics { role = Role.Button; contentDescription = "Añadir el logo ${n + 1}" }.testTag("diseno-anadir-logo-$n")) }
    }
    val saved = rememberKept(); val kept = saved.list.orEmpty(); saved.problem?.let { KeptProblem(it) }
    if (kept.isNotEmpty()) { Text("Guardados", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.padding(horizontal = 16.dp))
        LazyRow(Modifier.fillMaxWidth().testTag("diseno-guardados"), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(kept, key = { _, k -> k.id }) { n, k -> KeptView(k, Modifier.size(72.dp).alpha(if (adding) 0.5f else 1f).pressable(!adding) { onPaste(k.clip()) }.semantics { role = Role.Button; contentDescription = "Añadir ${k.says(n)}" }.testTag("diseno-guardado-$n")) }
        } }
    ToolChips(ArtKind.entries, null, { it.label }, { "diseno-elementos-${it.label.lowercase()}" }, onArts)
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Formas", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
        SubtleButton("Ver todas", { onArts(null) }, Modifier.semantics { contentDescription = "Ver todas las formas" }.testTag("diseno-elementos-formas"))
    }
    ShapeStrip(DesignShape.entries, null, { "diseno-forma-${it.name.lowercase()}" }, onPick = onShape)
}

/** El recorte que hay copiado, para pegarlo. */
@Composable
internal fun rememberCut(): CutClip.Clip? { LaunchedEffect(Unit) { CutClip.look() }; return CutClip.state.collectOnUi().value.clip }

/** Copiar el recorte [cut] para otro proyecto, y si ya está copiado. */
@Composable
private fun CopyCut(i: DesignItem, cut: String, onCopy: (keep: Boolean) -> Unit) {
    val s by CutClip.state.collectOnUi(); val problem = s.problem?.takeIf { it.first == cut }?.second
    SubtleButton(if (s.copying == cut) "Copiando…" else "Copiar el recorte", { onCopy(false) }, Modifier.padding(horizontal = 12.dp).heightIn(min = 48.dp).testTag("diseno-recorte-copiar"), icon = AllThisIcons.Duplicate, enabled = s.copying == null)
    (problem ?: "Copiado. En otra foto, vídeo o diseño, busca «Pegar recorte» donde se añaden cosas. Se guarda un día.".takeIf { CutClip.same(s.clip, i) && s.copying == null })?.let { DesignHint(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("diseno-recorte-copiado")) }
}

/** Guardar la foto [i], recortada o entera, para otros montajes. */
@Composable
private fun KeepCut(i: DesignItem, onKeep: () -> Unit) {
    val s = rememberKept(); val kept = s.list.orEmpty().any { it.same(i) }; val news = s.news?.takeIf { it.first == i.file }?.second
    DisposableEffect(i.file) { onDispose { KeptCuts.hush() } }
    SubtleButton(if (s.saving == i.file) "Guardando…" else if (kept) "Ya está en Guardados" else if (i.cut == null) "Guardar la foto para otros montajes" else "Guardar para otros montajes", onKeep, Modifier.padding(horizontal = 12.dp).heightIn(min = 48.dp).testTag("diseno-guardar-recorte"), icon = Icons.Outlined.BookmarkBorder, enabled = s.saving == null && !kept)
    (news ?: s.problem)?.let { DesignHint(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("diseno-guardado")) }
}


@Composable
private fun AddText(onText: () -> Unit, modifier: Modifier) = PrimaryButton("Texto", onText, modifier.testTag("diseno-anadir-texto"), icon = AllThisIcons.Text)

@Composable
private fun AddDrawing(onDraw: () -> Unit, modifier: Modifier) = SubtleButton("Dibujar", onDraw, modifier.heightIn(min = 48.dp).testTag("diseno-dibujar"), icon = AllThisIcons.Edit)
@Composable
private fun AddCode(onCode: () -> Unit, modifier: Modifier) = SubtleButton("Código QR", onCode, modifier.heightIn(min = 48.dp).testTag("diseno-anadir-qr"), icon = AllThisIcons.Qr)

@Composable
private fun AddPhoto(adding: Boolean, receiving: Boolean, onImage: () -> Unit, modifier: Modifier) =
    PrimaryButton(if (adding && receiving) "Trayendo…" else if (adding) "Abriendo…" else "Foto", onImage, modifier.testTag("diseno-anadir-foto"), enabled = !adding, icon = AllThisIcons.Photo)

/** Una foto en camino: se dice y, mientras baja, se puede cancelar. */
@Composable
internal fun Arriving(receiving: Boolean) = Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(if (receiving) "Trayendo la foto…" else "Abriendo la foto…", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }.testTag("diseno-llegando"))
    if (receiving) SubtleButton("Cancelar", { PhotoPicker.cancel() }, Modifier.testTag("diseno-llegando-cancelar"))
}

@Composable
internal fun NothingChosen(p: DesignPage, adding: Boolean, onText: (DesignItem) -> Unit, onPhoto: (DesignItem) -> Unit) {
    // Todo lo que se puede rellenar, en el orden en que se lee: así no hay que buscarlo en el lienzo.
    val fill = p.items.filter { !it.locked && it.kind != DesignKind.SHAPE }.sortedWith(compareBy({ it.y }, { it.x }))
    if (fill.isNotEmpty()) {
        Text("Cambiar textos y fotos", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.padding(horizontal = 20.dp))
        val names = p.titles()
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            fill.forEach { i ->
                val photo = i.kind == DesignKind.IMAGE; val on = !photo || !adding
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(Radii.md)).background(AllThisColors.Surface).alpha(if (on) 1f else 0.5f).pressable(on) { if (photo) onPhoto(i) else onText(i) }
                        .semantics(mergeDescendants = true) { role = Role.Button; if (!on) stateDescription = "Espera a que llegue la otra foto" }.padding(horizontal = 12.dp, vertical = 8.dp).testTag("diseno-rellenar-${i.id}"),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(if (photo) AllThisIcons.Photo else AllThisIcons.Text, null, tint = AllThisColors.SageDark, modifier = Modifier.size(20.dp))
                    Text(names[i.id].orEmpty().removePrefix("Texto: "), style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    if (i.empty) Text("Elegir", style = MaterialTheme.typography.labelLarge, color = AllThisColors.SageDark)
                }
            }
        }
    }
    DesignHint(
        if (p.items.isEmpty()) "El lienzo está vacío. En Añadir puedes poner un texto, una foto o una forma."
        else "Toca un objeto del lienzo, o elígelo en Capas. Arrástralo para moverlo; con dos dedos se amplía y se gira.",
        Modifier.testTag("diseno-nada-elegido"),
    )
}

@Composable
internal fun ItemPanel(
    /** [saved]: el objeto antes de arrastrar. Los topes salen de él: si cambiaran a medio gesto, el deslizador se soltaría solo. */
    p: DesignPage, i: DesignItem, saved: DesignItem, used: List<Long>, tool: ItemTool, onTool: (ItemTool) -> Unit, change: ((DesignItem) -> DesignItem) -> Unit, commit: () -> Unit,
    onWrite: () -> Unit, duplicate: () -> Unit, delete: () -> Unit, wholeGroup: () -> Unit, adding: Boolean, onSwap: () -> Unit, onPhoto: () -> Unit, onCut: () -> Unit, onMend: () -> Unit, onCopy: (keep: Boolean) -> Unit, view: ColorView, onView: (ColorView) -> Unit, light: LightMatcher?, past: @Composable () -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(p.titles()[i.id].orEmpty(), style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 8.dp).testTag("diseno-elegido"))
        EditorAction(AllThisIcons.Duplicate, "Duplicar", duplicate, Modifier.testTag("diseno-duplicar"))
        EditorAction(if (i.locked) AllThisIcons.LockOpen else AllThisIcons.Lock, if (i.locked) "Soltar" else "Fijar", { change { it.copy(locked = !it.locked) }; commit() }, Modifier.testTag("diseno-bloquear"))
        EditorAction(AllThisIcons.Delete, "Quitar", delete, Modifier.testTag("diseno-quitar"), enabled = !i.locked)
    }
    // Se ha entrado en un grupo: se dice, y se puede volver a elegir entero sin tocar el lienzo.
    p.withGroup(i.id).size.let { n -> if (n > 1) SubtleButton("Solo este. Elegir el grupo de $n", wholeGroup, Modifier.padding(horizontal = 12.dp).testTag("diseno-grupo-entero")) }
    if (i.locked) return DesignHint("Está fijado: no se mueve ni se cambia sin querer. Pulsa «Soltar» para editarlo.", Modifier.testTag("diseno-fijado"))

    val tools = i.tools(); val t = if (tool in tools) tool else ItemTool.SIZE
    ToolChips(tools, t, { it.named(i) }, { "diseno-h-${it.name.lowercase()}" }, onTool)
    ItemToolPanel(p, i, saved, used, t, change, commit, onWrite, adding, onSwap, onPhoto, onCut, onMend, onCopy, view, onView, light = light, past = past)
}

/** Las herramientas que sirven para este objeto. */
internal fun DesignItem.tools(/** En un vídeo, lo de encima se dibuja aparte y no se puede mezclar con él. */ mixes: Boolean = true) = ItemTool.entries.filter { t -> when (t) { ItemTool.MIX -> mixes; ItemTool.CUT, ItemTool.LIGHT, ItemTool.TILT, ItemTool.FLOOR -> kind == DesignKind.IMAGE && !empty; ItemTool.FONT, ItemTool.WORDS -> kind == DesignKind.TEXT; ItemTool.COLOR, ItemTool.STYLE -> painted; else -> true } }
internal fun ItemTool.named(i: DesignItem) = if (this != ItemTool.CONTENT) label else when (i.kind) { DesignKind.TEXT -> "Texto"; DesignKind.IMAGE -> "Foto"; DesignKind.SHAPE -> if (i.code != null) "Código" else if (i.trace != null) "Trazo" else if (i.art != null) "Dibujo" else "Forma" }

/** Los mandos de una herramienta. */
@Composable
internal fun ItemToolPanel(
    p: DesignPage, i: DesignItem, saved: DesignItem, used: List<Long>, t: ItemTool, change: ((DesignItem) -> DesignItem) -> Unit, commit: () -> Unit,
    onWrite: () -> Unit, adding: Boolean, onSwap: () -> Unit, onPhoto: () -> Unit, onCut: () -> Unit, /** Clonar y borrar en la propia foto. */ onMend: () -> Unit, onCopy: (keep: Boolean) -> Unit, /** Por dónde va «Luz y color»: lo guarda cada editor, que da más sitio a la curva. */ view: ColorView, onView: (ColorView) -> Unit, /** Las esquinas se pueden arrastrar en la propia foto. */ drag: Boolean = true, /** Propone la luz de una foto según lo que tiene debajo; null si no hay con qué comparar. */ light: LightMatcher? = null, past: @Composable () -> Unit = {},
) {
    fun set(f: (DesignItem) -> DesignItem) { change(f); commit() }
    val ruler = rememberTextMeasurer()
    when (t) {
        ItemTool.CONTENT -> if (i.kind == DesignKind.IMAGE) {
            // Juntos, para que los marcos se sigan viendo al abrir.
            FlowRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                SubtleButton(if (adding) "Trayendo la foto…" else if (i.empty) "Elegir una foto" else "Cambiar la foto", { if (!adding) onPhoto() }, Modifier.heightIn(min = 48.dp).testTag("diseno-cambiar-foto"), icon = AllThisIcons.Photo)
                if (!i.empty) SubtleButton(if (i.mend == null) "Retocar la foto" else "Corregir los retoques", onMend, Modifier.heightIn(min = 48.dp).testTag("diseno-retocar"), icon = Icons.Outlined.AutoFixHigh, enabled = !adding)
                i.mend?.let { m -> SubtleButton("Quitar los retoques", { set { if (it.mend == m) it.mended(m.file, null) else it } }, Modifier.heightIn(min = 48.dp).testTag("diseno-retoques-quitar"), icon = AllThisIcons.Delete, enabled = !adding) }
            }
            if (i.cut != null) Text("La foto nueva entra entera en este marco, sin el recorte. Después puedes recortarla.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(horizontal = 24.dp).testTag("diseno-cambiar-recortada"))
            listOfNotNull("«Luz y color»".takeIf { i.light != null }, "«Suelo»".takeIf { i.floor?.acts == true }, "«Perspectiva»".takeIf { i.tilt != null }).takeIf { it.isNotEmpty() }?.let { l -> DesignHint("La foto nueva llevará los mismos cambios de ${l.joinToString(", ")}.", Modifier.testTag("diseno-cambiar-luz")) }
            ShapeStrip(DesignShape.entries - DesignShape.LINE, i.shape, { "diseno-marco-${it.name.lowercase()}" }) { s -> set { it.copy(shape = s) } }
            if (!i.empty) {
                EditorSlider("Acercar", i.zoom, 1f..5f, "${(i.zoom * 100).roundToInt()} %", 1f, "diseno-foto-zoom", { n -> change { it.copy(zoom = n) } }, commit, reset = "Al 100 %", resetLabel = "Quitar el acercamiento", step = 0.05f)
                // Solo se puede mover hacia donde sobra foto.
                val (s, _, _) = i.crop()
                EditorSlider("Encuadre, a los lados", i.panX, -1f..1f, "${(i.panX * 100).roundToInt()} %".replace('-', '−'), 0f, "diseno-foto-x", { n -> change { it.copy(panX = n) } }, commit, reset = "Centro", resetLabel = "Centrar a los lados", step = 0.05f, enabled = i.fileW * s - i.w > 0.5f)
                EditorSlider("Encuadre, arriba y abajo", i.panY, -1f..1f, "${(i.panY * 100).roundToInt()} %".replace('-', '−'), 0f, "diseno-foto-y", { n -> change { it.copy(panY = n) } }, commit, reset = "Centro", resetLabel = "Centrar de arriba abajo", step = 0.05f, enabled = i.fileH * s - i.h > 0.5f)
                DesignHint(if (i.mend == null) "«Retocar» borra lo que sobre o clona una parte. La foto original no cambia." else "Ves una copia retocada. La original sigue guardada.", Modifier.testTag("diseno-retocar-que"))
            }
        } else if (i.kind == DesignKind.TEXT) {
            SubtleButton("Cambiar el texto", onWrite, Modifier.padding(horizontal = 12.dp).testTag("diseno-cambiar-texto"), icon = AllThisIcons.Edit)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Toggle("Negrita", i.bold, "diseno-negrita") { set { it.copy(bold = !it.bold) } }
                Toggle("Cursiva", i.italic, "diseno-cursiva") { set { it.copy(italic = !it.italic) } }
                Toggle("Encajar en su sitio", i.room > 0, "diseno-encajar") { set { if (it.room > 0) it.copy(room = 0f, roomFont = 0f) else it.copy(room = if (it.bent) DesignDraw.length(it, ruler) + 1 else it.h, roomFont = it.fontSize) } }
            }
            // En curva va centrado y en una sola línea: elegir un lado no haría nada.
            if (!i.bent) ToolChips(DesignAlign.entries, i.align, { it.label }, { "diseno-alinear-${it.name.lowercase()}" }, { a -> set { it.copy(align = a) } })
            val long = DesignDraw.length(i, ruler); val bow = DesignArc.amount(i.bend, long, i.fontSize); val much = (abs(bow) * 100).roundToInt(); val fits = i.text.length <= DesignArc.LONGEST && i.text.isNotBlank()
            EditorSlider("Curva", bow, -1f..1f, if (much == 0) "Recto" else if (bow > 0) "$much % en arco" else "$much % en sonrisa", 0f, "diseno-curva", { n -> change { DesignDraw.bowed(it, n, p.width, ruler) } }, commit, reset = "Recto", resetLabel = "Poner el texto recto", step = 0.05f, enabled = fits)
            if (i.text.length > DesignArc.LONGEST) DesignHint("Se pueden curvar textos de hasta ${DesignArc.LONGEST} letras.") else if (i.bent) DesignHint("En curva, el texto va en una sola línea.")
            if (i.room > 0) DesignHint("Si escribes más, la letra baja para no invadir lo demás.")
        } else if (i.code != null) CodePanel(i, used, ::set)
        else if (i.trace != null && !i.trace.sound) DesignHint("Este dibujo está estropeado y no se puede enseñar. No se ha cambiado; puedes quitarlo.", Modifier.testTag("diseno-trazo-mal"))
        else if (i.trace != null) { val t = i.trace; val k = (i.w / t.w + i.h / t.h) / 2
            EditorSlider("Grosor del trazo", t.width * k, 1f..maxOf(minOf(p.width, p.height) * 0.15f, (saved.trace?.width ?: 0) * k), "${(t.width * k).roundToInt()} px", t.width * k, "diseno-trazo-grosor", { n -> change { it.copy(trace = it.trace?.copy(width = (n / k).roundToInt().coerceIn(1, DesignTrace.LARGEST))) } }, commit, reset = null, step = 1f)
            Row(Modifier.padding(horizontal = 16.dp)) { Toggle("Espejo", i.mirror, "diseno-espejo") { set { it.copy(mirror = !it.mirror) } } }
        } else if (i.art != null) ArtPanel(i, onSwap) { set { it.copy(mirror = !it.mirror) } }
        else { ShapeStrip(DesignShape.entries, i.shape, { "diseno-cambiar-${it.name.lowercase()}" }) { s -> set { it.copy(shape = s) } }
            Row(Modifier.padding(horizontal = 16.dp)) { Toggle("Espejo", i.mirror, "diseno-espejo") { set { it.copy(mirror = !it.mirror) } } } }
        ItemTool.CUT -> {
            DesignHint(if (i.cut == null) "Quédate solo con una persona, un objeto o lo que pintes. La foto original no cambia." else "Esta foto está recortada. Puedes corregir el recorte o volver a verla entera.", Modifier.testTag("diseno-recorte-que"))
            SubtleButton(if (i.cut == null) "Recortar la foto" else "Corregir el recorte", onCut, Modifier.padding(horizontal = 12.dp).heightIn(min = 48.dp).testTag("diseno-recortar"), icon = Icons.Outlined.ContentCut, enabled = /* Está llegando otra foto a este sitio. */ !adding)
            if (i.cut != null) CopyCut(i, i.cut, onCopy)
            KeepCut(i) { onCopy(true) }
            if (i.cut != null) SubtleButton("Quitar el recorte", { set { it.cutTo(null, CutBox.ALL) } }, Modifier.padding(horizontal = 12.dp).heightIn(min = 48.dp).testTag("diseno-recorte-quitar"), icon = AllThisIcons.Delete)
            if (i.cut != null && i.tilt != null) DesignHint("Al quitarlo, la foto entera puede cambiar de forma para conservar la perspectiva.", Modifier.testTag("diseno-recorte-inclinada"))
        }
        ItemTool.LIGHT -> LightPanel(i, light, view, onView, change, commit)
        ItemTool.TILT -> TiltPanel(i, drag && !i.locked, change, commit)
        ItemTool.FONT -> FontPanel(i, saved, change, commit)
        ItemTool.WORDS -> WordsPanel(i, used, ::set)
        ItemTool.MIX -> { ToolChips(TopMix.entries, i.mix, { it.label }, { "diseno-mezcla-${it.name.lowercase()}" }, { m -> set { it.copy(mix = m) } }); DesignHint(i.mix.what, Modifier.testTag("diseno-mezcla-que")) }
        ItemTool.STYLE -> StylePanel(i) { s -> set(s::on) }
        ItemTool.COLOR -> { val lines = i.art?.startsWith(ArtKind.DRAWING.prefix) == true; var ink by remember(i.id) { mutableStateOf(false) }
            // Una ilustración lleva dos: el de los detalles y el de las líneas.
            if (lines) Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Toggle("Detalles", !ink, "diseno-color-detalles", radio = true) { ink = false }; Toggle("Líneas", ink, "diseno-color-lineas", radio = true) { ink = true } }
            if (lines && ink) Swatches(i.ink ?: 0xFF000000, false, used, "diseno-linea") { c -> set { it.copy(ink = c) } }
            else Fill(i.color, i.color2, i.gradient, false, used, "diseno-color", { f -> set { val (a, b) = f(it.color, it.color2); it.copy(color = a ?: it.color, color2 = b) } }, { g -> change { it.copy(gradient = g) } }, commit)
        }
        ItemTool.SIZE -> {
            val big = maxOf(p.width, p.height) * 2f
            @Composable fun px(label: String, v: Float, was: Float, max: Float, tag: String, f: DesignItem.(Float) -> DesignItem) =
                EditorSlider(label, v, minOf(Designs.MIN_ITEM, was)..maxOf(max, was), "${v.roundToInt()} px", v, tag, { n -> change { it.f(n) } }, commit, reset = null, step = 1f)
            when (i.kind) {
                DesignKind.TEXT -> {
                    px("Tamaño de letra", i.fontSize, saved.fontSize, minOf(p.width, p.height) * 0.5f, "diseno-letra") { copy(fontSize = it, room = 0f, roomFont = 0f, bend = bend * it / fontSize) }
                    if (!i.bent) px("Ancho del texto", i.w, saved.w, p.width.toFloat(), "diseno-ancho") { copy(w = it) }
                }
                DesignKind.SHAPE -> {
                    if (i.art != null || i.code != null || i.trace != null) px("Tamaño", i.w, saved.w, big, "diseno-tamano") { Designs.scaled(this, it / w) }
                    // Un código QR tiene que ser cuadrado.
                    if (i.code == null) { px("Ancho", i.w, saved.w, big, "diseno-ancho") { copy(w = it) }; px("Alto", i.h, saved.h, big, "diseno-alto") { copy(h = it) } }
                }
                DesignKind.IMAGE -> {
                    px("Tamaño", i.w, saved.w, big, "diseno-ancho") { Designs.scaled(this, it / w) }
                    px("Ancho del marco", i.w, saved.w, big, "diseno-marco-w") { copy(w = it) }
                    px("Alto del marco", i.h, saved.h, big, "diseno-marco-h") { copy(h = it) }
                }
            }
            EditorSlider("Giro", i.rotation, -179f..180f, "${i.rotation.roundToInt()}°".replace('-', '−'), 0f, "diseno-giro", { n -> change { it.copy(rotation = n) } }, commit, reset = "Recto", resetLabel = "Poner recto", step = 1f)
        }
        ItemTool.PLACE -> {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(Triple("Izquierda", -1, null), Triple("Centro", 0, null), Triple("Derecha", 1, null), Triple("Arriba", null, -1), Triple("En medio", null, 0), Triple("Abajo", null, 1)).forEachIndexed { n, (label, x, y) ->
                    Toggle(label, null, "diseno-pegar-$n") { set { Designs.placed(p, it, x, y) } }
                }
            }
            EditorSlider("Izquierda o derecha", i.x, minOf(0f, saved.x)..maxOf(p.width.toFloat(), saved.x), "${i.x.roundToInt()} px", i.x, "diseno-x", { n -> change { it.copy(x = n) } }, commit, reset = null, step = 1f)
            EditorSlider("Arriba o abajo", i.y, minOf(0f, saved.y)..maxOf(p.height.toFloat(), saved.y), "${i.y.roundToInt()} px", i.y, "diseno-y", { n -> change { it.copy(y = n) } }, commit, reset = null, step = 1f)
        }
        ItemTool.EFFECTS -> EffectsPanel(i, used, change, commit)
        ItemTool.FLOOR -> FloorPanel(i, change, commit)
        ItemTool.OPACITY -> EditorSlider("Opacidad", i.opacity, 0f..1f, "${(i.opacity * 100).roundToInt()} %", 1f, "diseno-opacidad", { n -> change { it.copy(opacity = n) } }, commit, reset = "Al 100 %", resetLabel = "Opacidad al 100 %", step = 0.01f)
        ItemTool.PAST -> past()
    }
}

/** Los ajustes de una foto puesta encima, con los nombres y en el orden de la de debajo. Los que mezclan colores (viveza, por color, sombras y luces) siguen siendo solo suyos. */
private enum class LightTool(val label: String, val limit: Float, val get: (ItemLight) -> Float, val set: ItemLight.(Float) -> ItemLight) {
    EXPOSURE("Luz", ItemLight.EXPOSURE, { it.exposure }, { copy(exposure = it) }), CONTRAST("Contraste", 1f, { it.contrast }, { copy(contrast = it) }),
    HIGHLIGHTS("Altas luces", 1f, { it.highlights }, { copy(highlights = it) }), SHADOWS("Sombras", 1f, { it.shadows }, { copy(shadows = it) }), WHITES("Blancos", 1f, { it.whites }, { copy(whites = it) }), BLACKS("Negros", 1f, { it.blacks }, { copy(blacks = it) }),
    SATURATION("Saturación", 1f, { it.saturation }, { copy(saturation = it) }),
    WARMTH("Temperatura", 1f, { it.warmth }, { copy(warmth = it) }), TINT("Tinte", 1f, { it.tint }, { copy(tint = it) }) }

@Composable
private fun LightPanel(i: DesignItem, match: LightMatcher?, view: ColorView, onView: (ColorView) -> Unit, change: ((DesignItem) -> DesignItem) -> Unit, commit: () -> Unit) {
    DesignHint("Cambia solo esta foto. Úsalo para que su luz y sus colores se parezcan a los de lo que tiene detrás.", Modifier.testTag("diseno-luz-que"))
    if (match != null) MatchRow(i, match, change, commit)
    val l = i.light ?: ItemLight()
    val curves = view.section == ColorSection.CURVES
    fun touched(s: ColorSection) = if (s == ColorSection.CURVES) CurveChannel.entries.any { l.tone().of(it).isNotEmpty() } else LightTool.entries.any { it.get(l) != 0f }
    ToolChips(listOf(ColorSection.BASIC, ColorSection.CURVES), if (curves) ColorSection.CURVES else ColorSection.BASIC, { if (touched(it)) "${it.label} •" else it.label }, { "diseno-luz-parte-${it.name.lowercase()}" }, { onView(view.copy(section = it)) })
    if (curves) Curves(l.tone(), view, onView, 260.dp, { t -> change { it.copy(light = (it.light ?: ItemLight()).with(t).sane()) } }, commit)
    else LightTool.entries.forEach { t -> EditorSlider(t.label, t.get(l), -t.limit..t.limit, signed((t.get(l) / t.limit * 100).roundToInt()), 0f, "diseno-luz-${t.name.lowercase()}", { v -> change { it.copy(light = t.set(it.light ?: ItemLight(), v).sane()) } }, commit, step = t.limit * 0.05f) }
    SubtleButton("Quitar los cambios de luz y color", { change { it.copy(light = null) }; commit() }, Modifier.padding(horizontal = 12.dp).heightIn(min = 48.dp).testTag("diseno-luz-quitar"), enabled = i.light != null)
}

/** Una propuesta con los mandos de abajo: se ve, se retoca o se deshace en un paso. Solo toca luz, contraste, temperatura y tinte; lo demás se queda como estaba. */
@Composable
private fun MatchRow(i: DesignItem, match: LightMatcher, change: ((DesignItem) -> DesignItem) -> Unit, commit: () -> Unit) {
    val ui = LocalUiContext.current; var asked by remember(i.id, i.file) { mutableStateOf(0) }; var busy by remember(i.id, i.file) { mutableStateOf(false) }; var failed by remember(i.id, i.file) { mutableStateOf(false) }; var said by remember(i.id, i.file) { mutableStateOf<Pair<String, ItemLight?>?>(null) }
    val now by rememberUpdatedState(i); val put by rememberUpdatedState(change); val done by rememberUpdatedState(commit)
    SubtleButton(if (busy) match.with.busy else "Igualar con ${match.with.it}", { busy = true; said = null; asked++ }, Modifier.padding(horizontal = 12.dp).heightIn(min = 48.dp).testTag("diseno-luz-igualar"), enabled = !busy)
    LaunchedEffect(i.id, i.file, asked) { if (asked > 0) withContext(ui) {
        val r = match.find(now); busy = false; failed = r.isFailure; val got = r.getOrNull(); val l = got?.light; val how = got?.with ?: match.with; val note = got?.note.orEmpty().let { if (it.isEmpty()) "" else "$it " }
        if (r.isFailure) said = (r.exceptionOrNull()?.message ?: "No se ha podido comparar.") to now.light
        else if (l == null) said = (if (now.light == null) "${note}Su luz ya se parece ${how.like}: no se ha cambiado nada." else "${note}Sin tus ajustes, su luz ya se parece ${how.like}. No se ha cambiado nada.") to now.light
        else { val n = (now.light ?: ItemLight()).copy(exposure = l.exposure, contrast = l.contrast, warmth = l.warmth, tint = l.tint).sane(); said = (if (n == now.light) "${note}Ya tiene puesta esta propuesta." else "${note}Es una propuesta: retócala en «Ajustes» o deshazla si no te convence." + if (n?.curved == true) " Tus demás ajustes de luz y tus curvas siguen puestos, y no los tiene en cuenta." else "") to n; if (n != now.light) { put { it.copy(light = n) }; done() } }
    } }
    // En cuanto se toca un mando o se deshace, ya no viene a cuento; salvo por qué no se ha puesto, que puede llegar con el dedo aún en un mando.
    said?.takeIf { failed || it.second == i.light }?.let { (t, _) -> DesignHint(t, Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("diseno-luz-dicho")) }
}

/** Inclinar una foto o llevar cada esquina a su sitio. Con el dedo se hace en la propia foto; aquí, lo mismo sin puntería. */
@Composable
private fun TiltPanel(i: DesignItem, drag: Boolean, change: ((DesignItem) -> DesignItem) -> Unit, commit: () -> Unit) {
    val t = i.tilt ?: ItemTilt(); val flip = if (i.mirror) -1 else 1; val max = ItemTilt.MAX; var at by remember(i.id) { mutableStateOf(0) }
    fun way(v: Float, unit: String, less: String, more: String) = v.roundToInt().let { if (it == 0) "0$unit" else "${abs(it)}$unit " + if (it < 0) less else more }
    DesignHint(if (drag) "Arrastra las esquinas de la foto o usa estos mandos." else if (i.locked) "Está fijada: sus esquinas no se arrastran." else "Se mueve por puntos: sus esquinas se cambian solo con estos mandos.", Modifier.testTag("diseno-inclinar-que"))
    EditorSlider("Arriba o abajo", t.up, -max..max, way(t.up, "°", "abajo más lejos", "arriba más lejos"), 0f, "diseno-inclinar-v", { v -> change { it.copy(tilt = (it.tilt ?: ItemTilt()).copy(up = v).sane()) } }, commit, reset = null, step = 1f)
    EditorSlider("A los lados", t.side * flip, -max..max, way(t.side * flip, "°", "izquierda más lejos", "derecha más lejos"), 0f, "diseno-inclinar-h", { v -> change { it.copy(tilt = (it.tilt ?: ItemTilt()).copy(side = v * flip).sane()) } }, commit, reset = null, step = 1f)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("Arriba a la izquierda", "Arriba a la derecha", "Abajo a la derecha", "Abajo a la izquierda").forEachIndexed { n, l -> Toggle(l, n == at, "diseno-esquina-$n", radio = true) { at = n } } }
    // Vuelta como en un espejo, la esquina que se ve a la izquierda es la de la derecha.
    val n = if (i.mirror) at xor 1 else at; val (x, y) = i.pin(n)
    EditorSlider("Esquina, a los lados", x * flip, -1f..1f, way(x * flip * 100, " %", "a la izquierda", "a la derecha"), 0f, "diseno-esquina-x", { v -> change { it.pinTo(n, v * flip, it.pin(n).second) } }, commit, reset = null, step = 0.01f)
    EditorSlider("Esquina, arriba o abajo", y, -1f..1f, way(y * 100, " %", "arriba", "abajo"), 0f, "diseno-esquina-y", { v -> change { it.pinTo(n, it.pin(n).first, v) } }, commit, reset = null, step = 0.01f)
    SubtleButton("Quitar la perspectiva", { change { it.copy(tilt = null) }; commit() }, Modifier.padding(horizontal = 12.dp).heightIn(min = 48.dp).testTag("diseno-inclinar-quitar"), enabled = i.tilt != null)
}

/** Una de dos cosas. Con letra grande, la segunda baja a otra línea en vez de aplastarse. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OneOfTwo(a: String, b: String, second: Boolean, tagA: String, tagB: String, modifier: Modifier = Modifier, on: (Boolean) -> Unit) = FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Toggle(a, !second, tagA, radio = true) { on(false) }; Toggle(b, second, tagB, radio = true) { on(true) }
}

/** Botón redondeado; con [on] no nulo, se enciende y se apaga. [radio]: es una opción entre varias. */
@Composable
internal fun Toggle(label: String, on: Boolean?, tag: String, radio: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) = Box(
    Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).clip(RoundedCornerShape(Radii.pill)).background(if (on == true) AllThisColors.SageContainer else AllThisColors.Surface)
        .border(1.dp, if (on == true) AllThisColors.Sage else AllThisColors.Outline, RoundedCornerShape(Radii.pill)).pressable(enabled, if (radio) Role.RadioButton else Role.Button, onClick)
        .semantics { if (on != null) { selected = on; if (!radio) stateDescription = if (on) "Activado" else "Desactivado" } }.padding(horizontal = 16.dp, vertical = 8.dp).testTag(tag),
    contentAlignment = Alignment.Center,
) { Text(label, style = MaterialTheme.typography.labelLarge, color = if (on == true) AllThisColors.SageDeep else AllThisColors.InkSoft, maxLines = 1) }

@Composable
internal fun LayersPanel(p: DesignPage, selected: Set<Int>, onSelect: (Int) -> Unit, order: (Int, Boolean) -> Unit, /** Las quitadas, debajo. */ gone: @Composable () -> Unit = {}, lock: (Int) -> Unit) {
    if (p.items.isEmpty()) NothingChosen(p, false, {}) {} else Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("De delante hacia atrás", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(start = 8.dp))
        val titles = p.titles()
        p.items.asReversed().forEachIndexed { n, i ->
            // Con su clave, el foco de VoiceOver sigue al objeto cuando cambia de puesto.
            key(i.id) { val sel = i.id in selected; val name = titles[i.id].orEmpty()
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radii.md)).background(if (sel) AllThisColors.SageContainer else AllThisColors.Surface), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).heightIn(min = 48.dp).pressable { onSelect(i.id) }.semantics(mergeDescendants = true) { this.selected = sel; role = Role.Button; contentDescription = name; stateDescription = listOfNotNull("Fijado".takeIf { i.locked }, "En un grupo".takeIf { i.group != 0 }).joinToString() }.padding(horizontal = 8.dp).testTag("diseno-capa-${i.id}"),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (i.kind == DesignKind.IMAGE) Icon(AllThisIcons.Photo, null, tint = AllThisColors.InkSoft, modifier = Modifier.size(20.dp))
                    else if (!i.painted) Icon(if (i.code != null) AllThisIcons.Qr else AllThisIcons.Star, null, tint = AllThisColors.InkSoft, modifier = Modifier.size(20.dp))
                    else Box(Modifier.size(20.dp).clip(CircleShape).background(Color(i.color)).border(1.dp, AllThisColors.InkMuted, CircleShape))
                    // El punto de color ya dice que es un texto: con letra grande, aquí solo caben sus palabras.
                    Text(if (i.kind == DesignKind.TEXT) Designs.cut(i.text.replace('\n', ' '), 60) else name, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).clearAndSetSemantics {})
                    if (i.group != 0) Icon(AllThisIcons.Link, null, tint = AllThisColors.InkSoft, modifier = Modifier.size(16.dp))
                }
                LayerButton(AllThisIcons.ArrowUp, "Traer adelante: $name", "diseno-subir-${i.id}", n > 0 && !i.locked) { order(i.id, true) }
                LayerButton(AllThisIcons.ArrowUp, "Llevar atrás: $name", "diseno-bajar-${i.id}", n < p.items.lastIndex && !i.locked, down = true) { order(i.id, false) }
                LayerButton(if (i.locked) AllThisIcons.Lock else AllThisIcons.LockOpen, if (i.locked) "Soltar: $name" else "Fijar: $name", "diseno-candado-${i.id}", true) { lock(i.id) }
            } }
        }
    }
    gone()
}

@Composable
private fun LayerButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, tag: String, enabled: Boolean, down: Boolean = false, onClick: () -> Unit) = Box(
    Modifier.size(48.dp).clip(CircleShape).pressable(enabled, onClick = onClick).semantics { contentDescription = label; role = Role.Button; if (!enabled) stateDescription = "No disponible" }.testTag(tag), contentAlignment = Alignment.Center,
) { Icon(icon, null, tint = if (enabled) AllThisColors.Ink else AllThisColors.InkMuted.copy(alpha = 0.45f), modifier = Modifier.size(20.dp).then(if (down) Modifier.rotate(180f) else Modifier)) }

@Composable
internal fun DesignExportPanel(project: DesignProject, here: Int, state: ExportState?, busy: Boolean, r: DesignExportRequest, onRequest: (DesignExportRequest) -> Unit, /** Guardar esta página como logo en «Mi estilo». */ keeping: Boolean, kept: Boolean, keep: () -> Unit, /** Ver cómo queda de vídeo. */ watch: () -> Unit, start: (DesignExportRequest) -> Unit) {
    // «Esta página» es siempre la que se ve.
    val ask = DesignExport.fits(project, r.copy(page = here)); val out = DesignExport.pages(project, ask); val p = out.firstOrNull() ?: project.page; val (w, h) = DesignExport.size(p, ask.scale); val several = out.size > 1
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ExportStatus(state, busy) { start((it as? DesignExportRequest)?.let { l -> DesignExport.fits(project, l) } ?: ask) }
        ToolChipsFlat(DesignFormat.offered, r.format, { it.label }, { "diseno-formato-${it.ext}" }) { onRequest(r.copy(format = it)) }
        if (project.pages.size > 1) ToolChipsFlat(listOf(true, false), r.whole, { if (it) "Las ${project.pages.size} páginas" else "Solo esta" }, { if (it) "diseno-exportar-todas" else "diseno-exportar-esta" }) { onRequest(r.copy(all = it)) }
        if (r.video) return@Column MovieExport(out, ask, busy, onRequest, watch, start)
        // Fotos no guarda PDF: el botón no sale en vez de fallar.
        if (r.format != DesignFormat.PDF) PrimaryButton("Guardar en Fotos", { start(ask.copy(toPhotos = true)) }, Modifier.fillMaxWidth().testTag("diseno-a-fotos"), enabled = !busy, icon = AllThisIcons.Photo)
        SubtleButton("Compartir o guardar en Archivos", { start(ask.copy(toPhotos = false)) }, Modifier.fillMaxWidth().testTag("diseno-compartir"), icon = AllThisIcons.Share, enabled = !busy)
        SubtleButton(if (keeping) "Guardando el logo…" else if (kept) "Ya está en Mi estilo" else if (project.pages.size > 1) "Guardar esta página como logo" else "Guardar como logo en Mi estilo", keep, Modifier.fillMaxWidth().testTag("diseno-guardar-logo"), icon = AllThisIcons.Star, enabled = !busy && !keeping && !kept)
        Text((if (several) "${out.size} páginas de " else "Tamaño: ") + "$w × $h píxeles", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.testTag("diseno-medidas"))
        ChoiceChips(DesignExport.scales(project, ask), ask.scale, { "$it %" }, { onRequest(r.copy(scale = it)) })
        if (r.format != DesignFormat.PNG) {
            Text(if (r.format == DesignFormat.PDF) "Calidad de la página" else "Calidad del JPEG", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
            ChoiceChips(ExportQuality.entries, r.quality, { it.label }, { onRequest(r.copy(quality = it)) })
        }
        val holes = out.sumOf { l -> l.items.count { it.empty } }
        val note = listOfNotNull(
            if (holes > 0) (if (holes == 1) "Queda un hueco sin foto: no sale en el archivo." else "Quedan $holes huecos sin foto: no salen en el archivo.") else null,
            if (several && r.format != DesignFormat.PDF) "Sale una imagen por página, en orden." else null,
            if (r.format == DesignFormat.PDF) "${if (several) "Cada página" else "La página"} mide ${cm(p.width)} × ${cm(p.height)} cm. Va como una imagen: el texto no se puede seleccionar ni buscar." else null,
            if (out.any { it.background == null } && r.format != DesignFormat.PNG) "Lo transparente sale en blanco; para conservarlo, elige PNG." else null,
        ).joinToString(" ")
        if (note.isNotEmpty()) Text(note, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("diseno-nota"))
    }
}

/** Centímetros al imprimir, con una cifra decimal. */
internal fun cm(px: Int): String { val n = (px * 25.4 / DesignExport.PDF_DPI).roundToInt(); return "${n / 10},${n % 10}" }

@Composable
private fun <T> ToolChipsFlat(options: List<T>, selected: T, label: (T) -> String, tag: (T) -> String, onSelect: (T) -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    options.forEach { o -> Toggle(label(o), o == selected, tag(o)) { onSelect(o) } }
}
