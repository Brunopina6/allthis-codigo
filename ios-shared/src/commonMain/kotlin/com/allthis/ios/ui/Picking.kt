package com.allthis.ios.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors

/** Lo que tapan abajo los avisos que pinta App.kt («Deshacer» y «No se pudo guardar»), para que cada pantalla deje ese hueco. */
@Stable
internal class BottomNotice {
    var height by mutableStateOf(0.dp)
    /** Cuántas pantallas piden que la barra de «Deshacer» espere. Son varias a la vez mientras una entra y otra sale: la que sale no suelta a la que entra. */
    var holders by mutableStateOf(0)
    val picking: Boolean get() = holders > 0
    val space: Dp get() = if (height > 0.dp) height + 24.dp else 0.dp
}

internal val LocalBottomNotice = staticCompositionLocalOf { BottomNotice() }

/** Elegir varios elementos de una lista. No se guarda: al salir de la pantalla o bloquearse la sección, se empieza de cero. */
@Stable
internal class PickState {
    private var picked by mutableStateOf<Set<String>?>(null)
    /** Por qué no se ha hecho nada con lo elegido, si es el caso. */
    var message by mutableStateOf<String?>(null)
        private set
    val on: Boolean get() = picked != null

    fun start() { picked = emptySet(); message = null }
    fun stop() { picked = null; message = null }
    fun clear() { if (on) start() }
    /** Algo que decir sin dejar de elegir. */
    fun say(text: String) { message = text.ifBlank { null } }
    fun toggle(id: String) { val p = picked ?: return; picked = if (id in p) p - id else p + id; message = null }
    operator fun contains(id: String): Boolean = picked?.contains(id) == true

    /** Los elegidos que siguen a la vista: nunca se actúa sobre algo que no se ve. */
    fun now(shown: List<String>): List<String> = shown.filter { it in this }
    fun all(shown: List<String>) { if (on) { picked = if (now(shown).size == shown.size) emptySet() else shown.toSet(); message = null } }

    /** Sale del modo antes de actuar (un segundo toque ya no encuentra nada elegido) y vuelve a él si no se ha hecho nada. */
    fun run(shown: List<String>, act: (Set<String>) -> String?) {
        val ids = now(shown).toSet()
        if (ids.isEmpty()) return
        stop()
        act(ids)?.let { why -> picked = ids; message = why.ifBlank { null } }
    }
}

internal class PickAction(val label: String, val icon: ImageVector, val tag: String, val danger: Boolean = false, val run: () -> Unit)

/** Fila que se elige tocándola entera. VoiceOver la lee como una casilla con su texto. */
@Composable
internal fun PickRow(checked: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val touch = remember { MutableInteractionSource() }
    AllThisCard(modifier.fillMaxWidth().toggleable(checked, touch, null, role = Role.Checkbox) { onToggle() }, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(26.dp).clip(CircleShape).then(if (checked) Modifier.background(AllThisColors.SageContainer) else Modifier).border(2.dp, if (checked) AllThisColors.SageDeep else AllThisColors.InkMuted, CircleShape),
                contentAlignment = Alignment.Center) { if (checked) Icon(AllThisIcons.Check, null, tint = AllThisColors.SageDeep, modifier = Modifier.size(18.dp)) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), content = content)
        }
    }
}

/** Mientras esto está en pantalla, la barra de «Deshacer» espera (lo que solo dice algo sale igual). */
@Composable
internal fun HoldUndoBar() {
    val notice = LocalBottomNotice.current
    DisposableEffect(notice) { notice.holders++; onDispose { notice.holders-- } }
}

/**
 * Cuántos hay elegidos y qué se puede hacer con ellos. Va bajo la lista; con letra grande los botones bajan de línea y se desplaza.
 * [male]: «elegidos» y «Todos», para documentos.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PickBar(n: Int, total: Int, hint: String, message: String?, onAll: () -> Unit, onDone: () -> Unit, actions: List<PickAction>, male: Boolean = false) {
    val notice = LocalBottomNotice.current
    val end = if (male) "o" else "a"
    HoldUndoBar()
    Column(Modifier.padding(bottom = notice.space).fillMaxWidth().background(AllThisColors.Surface).heightIn(max = 220.dp).verticalScroll(rememberScrollState())
        .padding(horizontal = 12.dp, vertical = 6.dp).testTag("elegir-barra")) {
        Text(when (n) { 0 -> hint; 1 -> "1 elegid$end"; else -> "$n elegid${end}s" }, style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp).semantics { liveRegion = LiveRegionMode.Polite }.testTag("elegir-cuantas"))
        message?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Danger, modifier = Modifier.padding(horizontal = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }.testTag("elegir-mensaje")) }
        val tall = Modifier.heightIn(min = 48.dp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            actions.forEach { a -> SubtleButton(a.label, a.run, tall.testTag(a.tag), icon = a.icon, enabled = n > 0, color = if (a.danger) AllThisColors.Danger else AllThisColors.SageDark) }
            SubtleButton(if (n == total && n > 0) "Ningun$end" else "Tod${end}s", onAll, tall.testTag("elegir-todas"), enabled = total > 0)
            SubtleButton("Terminar", onDone, tall.testTag("elegir-terminar"))
        }
    }
}
