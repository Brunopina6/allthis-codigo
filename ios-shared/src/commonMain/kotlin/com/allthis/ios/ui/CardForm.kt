package com.allthis.ios.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton

/**
 * Formularios que van dentro de una tarjeta, en una lista (20-dic). Mientras se escribe en uno, si su botón no se ve entero (lo tapa el
 * teclado o queda más abajo), el mismo botón sale fijo al pie. Cuando el de la tarjeta se ve, el del pie desaparece.
 */
internal class CardForm {
    var writing by mutableStateOf(false)
    /** Dónde empieza la tarjeta en la pantalla. */
    internal var top = 0f
}

@Composable
internal fun rememberCardForm() = remember { CardForm() }

/** En la tarjeta: para saber si se está escribiendo en alguno de sus campos. */
internal fun Modifier.cardForm(form: CardForm) =
    onFocusChanged { form.writing = it.hasFocus }.onGloballyPositioned { form.top = it.positionInRoot().y }

internal class CardAction(val form: CardForm, val text: String, val enabled: Boolean, val icon: ImageVector?, val hint: String?, val run: () -> Unit)

internal class CardSaveHost(private val list: LazyListState?) {
    /** La tarjeta se va a encoger al guardar: si empieza por encima de lo que se ve, la lista vuelve a su principio y lo guardado queda a la vista. */
    fun showTop(card: Float) {
        val info = list?.layoutInfo ?: return
        if (card >= top) return
        val y = (card - top).toInt() - info.beforeContentPadding
        val item = info.visibleItemsInfo.lastOrNull { it.offset <= y } ?: return
        list.requestScrollToItem(item.index, y - item.offset)
    }

    var top by mutableStateOf(0f)
    var bottom by mutableStateOf(Float.MAX_VALUE)
    var action by mutableStateOf<CardAction?>(null)
    /** El foco está en el propio botón del pie: al pulsarlo puede dejar el campo, y no por eso tiene que desaparecer a mitad. */
    var pressing by mutableStateOf(false)
}

private val LocalCardSave = staticCompositionLocalOf<CardSaveHost?> { null }

/** Envuelve la lista de una pantalla. [bar]: la barra propia de la pantalla, si tiene; cede el sitio mientras se escribe en una tarjeta.
 * [list]: el estado de la lista, si alguna tarjeta se cierra al guardar. */
@Composable
internal fun CardSaveArea(bar: (@Composable () -> Unit)? = null, list: LazyListState? = null, content: @Composable () -> Unit) {
    val host = remember(list) { CardSaveHost(list) }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth().onGloballyPositioned { host.top = it.positionInRoot().y; host.bottom = host.top + it.size.height }) {
            CompositionLocalProvider(LocalCardSave provides host, content = content)
        }
        val a = host.action
        if (a == null) bar?.invoke() else FormSaveBar {
            PrimaryButton(a.text, a.run, Modifier.fillMaxWidth().onFocusChanged { host.pressing = it.hasFocus }.testTag("guardar-tarjeta"), enabled = a.enabled, icon = a.icon)
            if (a.hint != null) FieldError(a.hint)
        }
    }
}

/** El botón de guardar de la tarjeta. [hint]: por qué no se puede guardar, si hay algo que corregir. [subtle]: con el estilo discreto.
 * [short]: texto para el pie, si el de la tarjeta es largo: con letra grande ocuparía dos líneas y taparía el campo.
 * [closes]: el formulario se cierra al guardar. */
@Composable
internal fun CardSaveButton(form: CardForm, text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, icon: ImageVector? = null, hint: String? = null, subtle: Boolean = false, short: String = text, closes: Boolean = false) {
    val host = LocalCardSave.current
    val save = { if (closes) host?.showTop(form.top); onClick() }
    var top by remember { mutableStateOf(0f) }
    var bottom by remember { mutableStateOf(0f) }
    val place = modifier.onGloballyPositioned { top = it.positionInRoot().y; bottom = top + it.size.height }
    if (subtle) SubtleButton(text, save, place, icon = icon, enabled = enabled) else PrimaryButton(text, save, place, enabled = enabled, icon = icon)
    if (host == null) return
    val latest by rememberUpdatedState(save)
    val hidden = (form.writing || host.pressing && host.action?.form === form) && (bottom > host.bottom + 1 || top < host.top - 1)
    DisposableEffect(host, hidden, short, enabled, icon, hint) {
        if (hidden) host.action = CardAction(form, short, enabled, icon, hint) { latest() }
        onDispose { if (host.action?.form === form) host.action = null }
    }
}
