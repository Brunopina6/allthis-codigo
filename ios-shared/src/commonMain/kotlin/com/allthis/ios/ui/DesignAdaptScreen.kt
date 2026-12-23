package com.allthis.ios.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.Radii
import com.allthis.ios.data.DesignAdapt
import com.allthis.ios.data.DesignFit
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.DesignShelf
import com.allthis.ios.data.DesignSize
import com.allthis.ios.data.Designs
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield

/**
 * Entrega D6: ver cómo queda el diseño en otra medida antes de aceptar. Nada cambia hasta pulsar uno de los dos botones: [copy] deja el
 * original como está y [here] cambia este, con deshacer. [top]: avisos del editor que también hacen falta aquí.
 */
@Composable
internal fun DesignAdaptScreen(id: String, pages: List<DesignPage>, start: Int, busy: Boolean, problem: String?, top: @Composable () -> Unit, close: () -> Unit, copy: (List<DesignPage>, String) -> Unit, here: (List<DesignPage>) -> Unit) {
    val measurer = rememberTextMeasurer(cacheSize = 32); val ui = LocalUiContext.current
    val was = remember { DesignShelf.choice(id) }; val same = { s: DesignSize -> pages.all { it.width == s.width && it.height == s.height } }
    /** Null: medida propia. */
    var size by remember { mutableStateOf(if (was != null) was.size else Designs.sizes.firstOrNull { !same(it) }) }
    var own by remember { mutableStateOf(was?.own ?: ("" to "")) }
    var fit by remember { mutableStateOf(was?.fit ?: DesignFit.SPREAD) }
    var n by remember { mutableStateOf(was?.page ?: start) }; val at = n.coerceIn(pages.indices)
    SideEffect { DesignShelf.choose(id, DesignShelf.Choice(size, own, fit, at)) }
    val w = size?.width ?: own.first.toIntOrNull(); val h = size?.height ?: own.second.toIntOrNull()
    val wrong = Designs.sizeProblem(w, h) ?: if (same(DesignSize("", w!!, h!!))) "El diseño ya mide eso." else null
    /** Lo que ya está colocado y medido; para aceptar tiene que estar entero. */
    var ready by remember { mutableStateOf<Triple<Any, List<DesignPage>, Set<Int>>?>(null) }
    val ask = listOf(pages, w, h, fit)
    LaunchedEffect(ask) { withContext(ui) {
        if (wrong != null) return@withContext
        val out = mutableListOf<DesignPage>(); val over = mutableSetOf<Int>()
        // De una en una: con muchas páginas, la pantalla sigue respondiendo.
        for ((k, p) in pages.withIndex()) { val q = DesignDraw.adapted(p, w!!, h!!, fit, measurer); out += q; if (DesignAdapt.clashes(p, q) { DesignDraw.letters(it, measurer) }.isNotEmpty()) over += k; ready = Triple(ask, out.toList(), over.toSet()); yield() }
    } }
    val now = ready?.takeIf { it.first == ask && wrong == null }?.second.orEmpty(); val whole = wrong == null && now.size == pages.size

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Otro tamaño", close)
        top()
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Heading("Pasar a")
            ToolChips(Designs.sizes.filterNot(same) + null, size, { it?.label ?: "Medida propia" }, { s -> "formato-tamano-${s?.let { Designs.sizes.indexOf(it) } ?: "propio"}" }, { size = it })
            if (size == null) Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AllThisTextField(own.first, { own = it.filter(Char::isDigit).take(5) to own.second }, "Ancho en píxeles", Modifier.testTag("formato-ancho"), number = true)
                AllThisTextField(own.second, { own = own.first to it.filter(Char::isDigit).take(5) }, "Alto en píxeles", Modifier.testTag("formato-alto"), number = true)
            }
            if (wrong != null) Note(wrong, "formato-problema")
            ToolChips(DesignFit.entries, fit, { it.label }, { "formato-${it.name.lowercase()}" }, { fit = it })
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Look(id, "Antes", pages[at], "formato-antes", Modifier.weight(1f))
                Look(id, "Después", now.getOrNull(at), "formato-despues", Modifier.weight(1f), waiting = wrong == null)
            }
            DesignHint(fit.hint)
            if (pages.size > 1) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                Turn(AllThisIcons.ChevronLeft, "Página anterior", at > 0, "formato-pagina-anterior") { n = at - 1 }
                Text("${at + 1} de ${pages.size}", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.padding(horizontal = 12.dp).semantics { liveRegion = LiveRegionMode.Polite; contentDescription = "Página ${at + 1} de ${pages.size}" }.testTag("formato-pagina"))
                Turn(AllThisIcons.ChevronRight, "Página siguiente", at < pages.lastIndex, "formato-pagina-siguiente") { n = at + 1 }
            }
            if (whole) remember(now) { warnings(pages, now, ready?.third.orEmpty()) }.let { l -> if (l.isEmpty()) DesignHint(if (pages.size == 1) "Míralo bien antes de aceptar: después puedes cambiar lo que quieras." else "Mira todas las páginas antes de aceptar: después puedes cambiar lo que quieras.") else Note(l.joinToString("\n"), "formato-aviso") }
            problem?.let { Note(it, "formato-fallo") }
            PrimaryButton(if (busy) "Creando la copia…" else if (wrong == null && !whole) "Preparando ${now.size} de ${pages.size}…" else "Crear una copia así", { copy(now, size?.label ?: "$w × $h") }, Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("formato-copia"), icon = AllThisIcons.Duplicate, enabled = whole && !busy)
            SubtleButton("Cambiar este diseño", { here(now) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 48.dp).testTag("formato-aqui"), icon = AllThisIcons.Edit, enabled = whole && !busy)
            DesignHint("La copia deja este diseño como está. Si cambias este, con Deshacer vuelve a su tamaño.")
        }
    }
}

/** Lo que conviene mirar: en qué páginas y por qué. */
private fun warnings(before: List<DesignPage>, after: List<DesignPage>, over: Set<Int>): List<String> {
    fun say(what: String, bad: (Int) -> Boolean): String? {
        val l = before.indices.filter(bad).map { it + 1 }
        return if (l.isEmpty()) null else if (before.size == 1) "$what." else "$what en ${if (l.size == 1) "la página ${l[0]}" else "las páginas " + l.dropLast(1).joinToString(", ") + " y ${l.last()}"}."
    }
    return listOfNotNull(say("Hay textos que quedan muy pequeños") { DesignAdapt.tiny(before[it], after[it]) > 0 }, say("Algo se sale del lienzo") { DesignAdapt.outside(before[it], after[it]) > 0 },
        say("Hay cosas que ahora se pisan") { it in over }, say("Hay piezas muy pequeñas que no pueden encoger más") { DesignAdapt.stuck(before[it], after[it]) > 0 })
}

@Composable
private fun Heading(s: String) = Text(s, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink, modifier = Modifier.padding(horizontal = 20.dp).semantics { heading() })

@Composable
private fun Note(s: String, tag: String) = Text(s, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.padding(horizontal = 20.dp).semantics { liveRegion = LiveRegionMode.Polite }.testTag(tag))

@Composable
private fun Look(id: String, label: String, p: DesignPage?, tag: String, modifier: Modifier, waiting: Boolean = false) = Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Box(Modifier.fillMaxWidth().height(230.dp).clip(RoundedCornerShape(Radii.md)).background(AllThisColors.SurfaceSubtle).padding(8.dp), contentAlignment = Alignment.Center) {
        if (p != null) { val pics = rememberDesignPictures(id, p, with(LocalDensity.current) { 170.dp.roundToPx() }); DesignPreview(p, pics.bitmaps::get, Modifier.fillMaxSize().semantics { contentDescription = "$label: ${p.width} por ${p.height}" }.testTag(tag)) }
        else if (waiting) CircularProgressIndicator(Modifier.size(28.dp), color = AllThisColors.Sage)
    }
    Text(label, style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
    Text(p?.let { "${it.width} × ${it.height}" } ?: "", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
}
