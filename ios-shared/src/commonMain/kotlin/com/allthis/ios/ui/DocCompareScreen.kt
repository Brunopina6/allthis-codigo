package com.allthis.ios.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.OverrideBack
import com.allthis.ios.data.ChangeGroup
import com.allthis.ios.data.Compared
import com.allthis.ios.data.DocChange
import com.allthis.ios.data.DocCompare
import com.allthis.ios.data.DocItem
import com.allthis.ios.data.DocPages
import com.allthis.ios.data.DocSource
import com.allthis.ios.data.Format
import com.allthis.ios.data.PagedDoc
import com.allthis.ios.data.Store
import com.allthis.ios.data.TextNorm
import kotlinx.coroutines.launch

/** Compara dos versiones de un documento guardado: elegir la otra, decir cuál es la nueva y ver qué cambia. */
@Composable
fun DocCompareScreen(docs: List<DocItem>, store: Store, docId: String, onBack: () -> Unit) {
    remember(docId) { DocCompare.open(docId) }
    val s by DocCompare.state.collectOnUi(); val main = mainContext(); val scope = rememberCoroutineScope(); val look = s.look
    // Cada paso empieza por arriba; el resultado se queda donde estaba al volver de los originales.
    val list = key(s.work != null, s.otherId, s.done) { rememberLazyListState() }
    var leaving by remember { mutableStateOf<(() -> Unit)?>(null) }; fun ask(then: () -> Unit) { if (s.checked.isEmpty()) then() else leaving = then }
    val doc = docs.firstOrNull { it.id == docId }; val other = docs.firstOrNull { it.id == s.otherId }
    // Borrado o llevado a la bóveda mientras tanto: no queda nada suyo a la vista ni en la memoria.
    LaunchedEffect(doc == null, s.otherId, other == null) { if (doc == null) DocCompare.close() else if (s.otherId != null && other == null) { DocCompare.close(); DocCompare.open(docId); DocCompare.say("Ese documento ya no está en Documentos.") } }
    val result = s.done?.takeIf { doc != null && other != null }; val back: () -> Unit = { if (look != null) DocCompare.look(null) else if (s.work != null) DocCompare.cancel() else if (s.otherId != null) ask { DocCompare.choose(null) } else { DocCompare.close(); onBack() } }
    OverrideBack(onBack = back)
    if (look != null && result != null && look in result.result.changes.indices) { DocCompareViewer(result, result.result.changes[look], docs, s.asPage, back); return }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Comparar", back, icon = AllThisIcons.Compare)
        if (doc == null) EmptyState(AllThisIcons.Files, "Ese documento ya no está", "Puede que se haya borrado o que esté en la bóveda.", Modifier.fillMaxWidth().testTag("comparar-sin-documento"))
        else LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("comparar-lista"), list, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (s.late) item { Notice("Lo que elegiste no se ha usado", "Ha llegado cuando ya estabas con otra cosa. Puedes traerlo otra vez al elegir con cuál comparas.", "comparar-tarde") }
            when {
                s.work != null -> item { Working(s.work!!) }
                result != null -> results(result, docs, s.opened, s.checked, { at -> scope.launch { list.animateScrollToItem(at + if (s.late) 1 else 0) } }, { ask { DocCompare.start(docs.first { it.id == result.newId }, docs.first { it.id == result.oldId }) } }) { ask { DocCompare.choose(null) } }
                other == null -> choose(docs, doc, s.say, s.held.turn.let { turn -> { p, name, source -> DocCompare.bring(store, main, docId, turn, p, name, source) } })
                s.locked != null -> item { Password(docs.first { it.id == s.locked }, s.wrong) { p -> if (s.newId == doc.id) DocCompare.password(p, other, doc) else DocCompare.password(p, doc, other) } }
                else -> item { Order(doc, other, s.say) }
            }
        }
    }
    leaving?.let { then -> AlertDialog(onDismissRequest = { leaving = null }, title = { Text("¿Dejar esta comparación?") }, text = { Text("Se pierde la lista de cambios que ya has marcado como revisados.") },
        confirmButton = { TextButton({ leaving = null; then() }, Modifier.testTag("comparar-dejar")) { Text("Dejarla") } }, dismissButton = { TextButton({ leaving = null }, Modifier.testTag("comparar-seguir")) { Text("Seguir revisando") } }) }
}

@Composable
internal fun CompareSay(text: String, tag: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag(tag))
@Composable
private fun Title(text: String) = Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink, modifier = Modifier.semantics { heading() })

@Composable
private fun Working(text: String) = AllThisCard(Modifier.fillMaxWidth().testTag("comparar-trabajando")) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        CircularProgressIndicator(Modifier.size(24.dp), color = AllThisColors.Sage)
        // Que VoiceOver no lea cada página: solo qué documento va.
        Column(Modifier.weight(1f)) { Text(text.substringBefore(':'), color = AllThisColors.Ink, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }); if (':' in text) Hint(text.substringAfter(": ").replaceFirstChar { it.uppercase() }, Modifier.testTag("comparar-pagina")) }
    }
    SubtleButton("Cancelar", { DocCompare.cancel() }, Modifier.heightIn(min = 48.dp).testTag("comparar-cancelar"))
}

private fun about(d: DocItem) = "${if (d.mime == "application/pdf") "PDF" else if (d.mime.startsWith("image/")) "Foto" else "Texto"} · guardado el ${Format.date(Format.dayOf(d.createdAt))}"

private fun LazyListScope.choose(docs: List<DocItem>, doc: DocItem, say: String?, bring: (String, String, String) -> Unit) {
    item { AllThisCard(Modifier.fillMaxWidth()) {
        Text(doc.title, fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink); Hint(about(doc))
        Text("¿Con cuál lo comparas? Te dirá qué cambia de uno a otro. Los originales no se tocan.", color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 8.dp))
        Text("Traer la otra versión", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink, modifier = Modifier.padding(top = 12.dp).semantics { heading() })
        CaptureButtons("comparar", false, { p, name, source -> bring(p, if (source == DocSource.FILE) name else "Otra versión ${Format.today()}." + name.substringAfterLast('.'), source) }, "Elige un solo archivo. Si son varias hojas, júntalas antes en un PDF.", stays = true) { DocCompare.say(it) }
        Hint("Se guarda una copia en Documentos. Si tiene varias hojas, escanéalas con la cámara en un solo PDF.", Modifier.padding(top = 4.dp)); say?.let { CompareSay(it, "comparar-mensaje") }
    } }
    val others = DocCompare.others(docs, doc)
    if (others.isEmpty()) item { Text("No tienes en Documentos otro archivo para comparar.", color = AllThisColors.InkSoft, modifier = Modifier.testTag("comparar-ninguno")) }
    else { item { Title("O elige uno de Documentos") }; item { Others(others) } }
    item { Hint("${DocCompare.KINDS} Los de la bóveda no salen aquí.") }
}

@Composable
private fun Others(all: List<DocItem>) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    var q by remember { mutableStateOf("") }; var more by remember { mutableStateOf(false) }
    if (all.size > 6) AllThisTextField(q, { q = it }, "Buscar", Modifier.testTag("comparar-buscar"), leading = AllThisIcons.Search)
    val found = all.filter { q.isBlank() || TextNorm.matches("${it.title} ${it.fileName} ${it.reference} ${it.category}", q) }; if (found.isEmpty()) Hint("Ninguno con ese nombre.")
    for (o in if (more) found else found.take(20)) AllThisCard(Modifier.fillMaxWidth().testTag("comparar-con-${o.id}"), onClick = { DocCompare.choose(o) }) { Text(o.title, color = AllThisColors.Ink); Hint(about(o)) }
    if (!more && found.size > 20) SubtleButton("Ver los ${found.size}", { more = true }, Modifier.testTag("comparar-mas"))
}

/** La fecha en que se guardaron no dice cuál es la nueva: se pregunta. */
@Composable
private fun Order(a: DocItem, b: DocItem, say: String?) = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    say?.let { AllThisCard(Modifier.fillMaxWidth()) { CompareSay(it, "comparar-mensaje") } }
    Title("¿Cuál recibiste después?"); Text("Toca la versión nueva y se comparan.", color = AllThisColors.InkSoft)
    for ((x, y) in listOf(a to b, b to a)) AllThisCard(Modifier.fillMaxWidth().testTag("comparar-nueva-${x.id}"), onClick = { DocCompare.start(y, x) }) { Text(x.title, fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink); Hint(about(x)) }
    SubtleButton("Elegir otro", { DocCompare.choose(null) }, Modifier.heightIn(min = 48.dp).testTag("comparar-otro"))
}

@Composable
private fun Password(d: DocItem, wrong: Boolean, onOpen: (String) -> Unit) = AllThisCard(Modifier.fillMaxWidth().testTag("comparar-clave-tarjeta")) {
    var typed by remember(d.id) { mutableStateOf("") }
    Text("«${d.title}» tiene contraseña", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink); Hint("Solo se usa para esta comparación: no se guarda.")
    AllThisTextField(typed, { typed = it.take(128) }, "Contraseña del PDF", Modifier.padding(top = 6.dp).testTag("comparar-clave"), password = true, isError = wrong, supporting = "Esa contraseña no lo abre.".takeIf { wrong })
    PrimaryButton("Abrir y comparar", { onOpen(typed); typed = "" }, Modifier.fillMaxWidth().padding(top = 6.dp).testTag("comparar-abrir"), enabled = typed.isNotEmpty(), icon = AllThisIcons.Lock)
    SubtleButton("Cancelar", { DocCompare.cancel() }, Modifier.heightIn(min = 48.dp).testTag("comparar-clave-no"))
}

// --- El resultado ---

/** Lo que no se ha leído de una versión, dicho entero. */
private fun missing(d: PagedDoc, which: String): List<String> = buildList {
    fun p(l: List<Int>) = if (l.size == 1) "La página ${l[0]}" else "Las páginas ${DocPages.ranges(l)}"
    val (far, all) = d.unread.partition { it > DocPages.MAX }; val (bad, near) = all.partition { d.pages[it - 1].failed }
    if (bad.isNotEmpty()) add("${p(bad)} de $which no se ${if (bad.size == 1) "ha" else "han"} podido leer. Prueba a comparar otra vez.")
    if (near.isNotEmpty()) add("${p(near)} de $which no se ${if (near.size == 1) "ha" else "han"} leído: ${if (near.size == 1) "no se ha encontrado texto en ella" else "no se ha encontrado texto en ellas"}.")
    if (far.isNotEmpty()) add("${p(far)} de $which no se ${if (far.size == 1) "ha" else "han"} leído: de momento solo se leen las primeras ${DocPages.MAX}.")
    d.pages.filter { it.number in d.partly }.groupBy { it.missing!! }.forEach { (what, l) -> add("${p(l.map { it.number })} de $which ${if (l.size == 1) "tiene" else "tienen"} $what que no se ha comparado.") }
}

private sealed interface Line { data class Head(val group: ChangeGroup, val count: Int) : Line; data class Change(val at: Int) : Line; data class More(val group: ChangeGroup, val count: Int) : Line }
/** Estos se pliegan si hay muchos: con una cláusula nueva cambian todos los números de detrás. */
private val folded = setOf(ChangeGroup.NUMBERING, ChangeGroup.MINOR)

private fun LazyListScope.results(c: Compared, docs: List<DocItem>, opened: Set<ChangeGroup>, checked: Set<Int>, go: (Int) -> Unit, swap: () -> Unit, other: () -> Unit) {
    val r = c.result; val groups = r.changes.indices.groupBy { r.changes[it].group }
    val lines = groups.flatMap { (g, l) -> val shut = g in folded && l.size > 3 && g !in opened; listOf(Line.Head(g, l.size)) + if (shut) listOf(Line.More(g, l.size)) else l.map { Line.Change(it) } }
    item(key = "resumen") { Summary(c, docs, groups.mapValues { it.value.size }, checked.size, swap, other) { g -> go(1 + lines.indexOfFirst { it is Line.Head && it.group == g }) } }
    items(lines, key = { when (it) { is Line.Head -> "g${it.group}"; is Line.Change -> "c${it.at}"; is Line.More -> "m${it.group}" } }) { l ->
        when (l) {
            is Line.Head -> Column(Modifier.padding(top = 8.dp)) { Title(l.group.title); if (l.group == ChangeGroup.VALUES && groups.size > 1) Hint("Los demás cambios también pueden ser importantes.") }
            is Line.More -> SubtleButton("Ver los ${l.count}", { DocCompare.unfold(l.group) }, Modifier.heightIn(min = 48.dp).testTag("comparar-desplegar-${l.group.name}"))
            is Line.Change -> ChangeCard(r.changes[l.at], l.at, r.changes.size, l.at in checked, { DocCompare.check(l.at) }) { DocCompare.look(l.at) }
        }
    }
}

@Composable
private fun Summary(c: Compared, docs: List<DocItem>, counts: Map<ChangeGroup, Int>, checked: Int, swap: () -> Unit, other: () -> Unit, go: (ChangeGroup) -> Unit) {
    val r = c.result; val old = docs.firstOrNull { it.id == c.oldId } ?: return; val new = docs.firstOrNull { it.id == c.newId } ?: return
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AllThisCard(Modifier.fillMaxWidth().testTag("comparar-resumen")) {
            for ((which, d, p) in listOf(Triple("Anterior", old, r.old), Triple("Nueva", new, r.new))) { Hint(which); Text(d.title, fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink, modifier = Modifier.testTag("comparar-${which.lowercase()}")); if (d.mime == "application/pdf") Hint("${p.pages.size - p.unread.size} de ${p.pages.size} páginas leídas", Modifier.padding(bottom = 6.dp)) }
            SubtleButton("Intercambiar", swap, Modifier.heightIn(min = 48.dp).testTag("comparar-intercambiar"), icon = AllThisIcons.Swap)
        }
        val notes = missing(r.old, "la anterior") + missing(r.new, "la nueva")
        if (!r.complete) Notice("Comparación incompleta", notes.joinToString("\n") + "\nAhí puede haber cambios que no salen aquí.", "comparar-incompleta")
        if (r.pictured) Notice("Hay texto leído de una imagen", listOf(r.old to "la anterior", r.new to "la nueva").filter { it.first.pictured.isNotEmpty() }.joinToString("\n") { (d, w) -> if (d.pages.size == 1) w.replaceFirstChar { it.uppercase() } else "${if (d.pictured.size == 1) "La página" else "Las páginas"} ${DocPages.ranges(d.pictured)} de $w" } + "." + "\nEn una imagen se puede leer mal una letra o una cifra, o quedar texto sin ver. Comprueba en el original lo que te importe.", "comparar-imagen")
        if (r.alike < 0.35f) Notice("Estos documentos se parecen poco", "¿Has elegido los correctos? Si lo son, casi todo ha cambiado.", "comparar-distintos") { SubtleButton("Elegir otro", other, Modifier.heightIn(min = 48.dp).testTag("comparar-otro")) }
        if (r.coarse) Notice("Hay tanto distinto que algún trozo sale entero", "En esos trozos se ve lo quitado y lo añadido, sin señalar cada palabra.", "comparar-grueso")
        if (r.warnings.isNotEmpty()) Notice("Míralo también", r.warnings.joinToString("\n"), "comparar-ojo")
        AllThisCard(Modifier.fillMaxWidth()) {
            if (r.changes.isEmpty()) CompareSay(if (r.complete) "No se han encontrado diferencias en el texto leído." else "No se han encontrado diferencias en la parte que se ha leído.", "comparar-nada").also { if (r.pictured) Hint("Eso no asegura que sean iguales: parte se ha leído de una imagen.") }
            else {
                Title(if (r.changes.size == 1) "1 cambio" else "${r.changes.size} cambios")
                for ((g, n) in counts) SubtleButton("$n · ${g.title}", { go(g) }, Modifier.heightIn(min = 48.dp).testTag("comparar-ir-${g.name}"))
                if (checked > 0) Hint(if (checked == r.changes.size) "Los has revisado todos." else "Has revisado $checked. Quedan ${r.changes.size - checked}.", Modifier.testTag("comparar-quedan"))
            }
            Hint("Solo compara el texto que se ha podido leer. De las imágenes, los sellos y lo escrito a mano puede leerse solo una parte, o mal; las firmas y los dibujos no se comparan. No es un consejo legal ni confirma que el documento sea válido.", Modifier.padding(top = 6.dp).testTag("comparar-aviso"))
        }
    }
}

@Composable
internal fun Notice(title: String, text: String, tag: String, more: @Composable () -> Unit = {}) = Surface(Modifier.fillMaxWidth().testTag(tag), RoundedCornerShape(20.dp), AllThisColors.YellowContainer, AllThisColors.Ink, border = BorderStroke(1.dp, AllThisColors.OutlineStrong)) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { Title(title); Text(text, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink); more() }
}
