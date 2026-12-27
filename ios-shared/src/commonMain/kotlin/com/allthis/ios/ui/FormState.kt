package com.allthis.ios.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.ios.data.Device
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob

/*
 * Lo que se está escribiendo en un formulario no se pierde al bloquearse la app o su sección, ni al abrir otra pantalla y volver.
 * Solo vive en memoria ([KeepScroll]): al salir de la pantalla se descarta, como siempre.
 */

/** Las pantallas abiertas ([live], una clave por cada vez que se abren), los campos de sus formularios y lo que hay que hacer cuando cada una salga de verdad de la pila. */
internal class OpenScreens {
    var live: List<String> = emptyList()
        private set
    private var places: List<String> = emptyList()
    private val times = mutableStateMapOf<String, Int>()
    /** Salir y volver a abrir la misma es otra apertura, aunque la primera aún se esté yendo: no comparten nada. Cambia al abrir, no al salir, para que la que se va no se vacíe a la vista. */
    fun opening(place: String): String = times[place]?.let { "$place#$it" } ?: place
    /** [now]: lo que hay en la pila. */
    fun show(now: List<String>) { now.filter { it !in places }.forEach { times[it] = (times[it] ?: 0) + 1 }; places = now; live = now.map(::opening) }
    /** Dura lo que la app abierta, no lo que se ve la pantalla. */
    var scope: CoroutineScope? = null
    val ends = mutableMapOf<String, () -> Unit>()
    val fields = mutableMapOf<String, MutableMap<String, Any>>()
    /** Hace lo pendiente de las que ya no están y olvida lo que tenían escrito. */
    fun close() { ends.keys.filter { it !in live }.forEach { ends.remove(it)?.invoke() }; fields.keys.retainAll { it in live } }
}

internal class ScreenHere(val key: String, val screens: OpenScreens) {
    val open: Boolean get() = key in screens.live
    /** Es la de arriba (aunque la tape un bloqueo): solo ella puede abrir otra cuando acaba algo que tardaba. */
    val onTop: Boolean get() = key == screens.live.lastOrNull()
}

internal val LocalScreenHere = staticCompositionLocalOf<ScreenHere?> { null }

/** [action] cuando se sale de esta pantalla de verdad: ni un bloqueo ni abrir otra encima cuentan. Una por pantalla. */
@Composable
internal fun AtScreenEnd(action: () -> Unit) {
    val here = LocalScreenHere.current
    val latest by rememberUpdatedState(action)
    DisposableEffect(here) {
        here?.let { it.screens.ends.remove(it.key) }
        onDispose { val run = latest; if (here != null && here.open) here.screens.ends[here.key] = run else run() }
    }
}

private class Kept<T>(stored: T, val of: List<Any?>) { val state = mutableStateOf(stored); var was by mutableStateOf(stored) }

/**
 * Un campo del formulario, que empieza con lo guardado ([stored]). Con [follow] (se edita algo que existe), si lo guardado cambia por otro
 * lado y el campo no se ha tocado aquí, sigue a lo guardado: así un valor viejo no pisa uno nuevo. Lo que depende entre sí va en un campo.
 * [of]: de qué es (un vehículo, un día); si cambia, empieza otro.
 * Al volver es el mismo campo, no una copia: lo que llegue con la pantalla tapada (una foto que se estaba eligiendo) también está.
 */
@Composable
@Suppress("UNCHECKED_CAST")
internal fun <T> rememberField(stored: T, follow: Boolean = false, vararg of: Any?): MutableState<T> {
    val here = LocalScreenHere.current
    val f = if (here == null) remember(*of) { Kept(stored, of.toList()) } else {
        val mine = here.screens.fields
        // Al volver a la vista no se compara [of] solo: si cambió mientras tanto (otro empleo), lo de antes no vale.
        val saver = remember(here, *of) { Saver<Kept<T>, String>({ k -> mine[here.key]?.entries?.firstOrNull { it.value === k }?.key }, { id -> (mine[here.key]?.get(id) as Kept<T>?)?.takeIf { it.of == of.toList() } }) }
        rememberSaveable(*of, saver = saver) { Kept(stored, of.toList()).also { k -> mine.getOrPut(here.key) { mutableMapOf() }.let { it["${it.size}"] = k } } }
    }
    if (follow && stored != f.was) { if (f.state.value == f.was) f.state.value = stored; f.was = stored }
    return f.state
}

/**
 * Un texto donde se puede pegar una dirección. Sigue tras un bloqueo, salvo que lleve usuario o clave dentro: esa se olvida al dejar de verse.
 */
@Composable
internal fun rememberPlain(secret: (String) -> Boolean = ::hasLogin): MutableState<String> {
    val f = rememberField("")
    DisposableEffect(f) { onDispose { if (secret(f.value)) f.value = "" } }
    return f
}

/** Igual que [rememberPlain], para un campo que empieza con lo guardado: con un usuario o clave dentro, [reset] al dejar de verse. */
@Composable
internal fun ForgetLogin(value: () -> String, reset: () -> Unit) = DisposableEffect(Unit) { onDispose { if (hasLogin(value())) reset() } }

/** Lleva usuario, contraseña o clave dentro, con «https://» o sin él. */
internal fun hasLogin(t: String): Boolean = com.allthis.ios.data.QrInfo.hasLogin(t)

/** Un campo de algo que se está cambiando y que en otro sitio pasó de [was] a [now]: si aquí no se ha tocado, lo nuevo. */
internal fun <T> adopted(mine: T, was: T, now: T): T = if (mine == was) now else mine

/**
 * Una tarjeta con formulario dentro de una lista. La lista olvida lo de las tarjetas que no están a la vista cuando se bloquea la pantalla;
 * [cards] se guarda con la pantalla ([rememberSaveableStateHolder], fuera de la lista) y las recuerda todas.
 */
internal fun LazyListScope.card(cards: SaveableStateHolder, key: String, content: @Composable () -> Unit) = item(key = key) { cards.SaveableStateProvider(key, content) }

/** Para trabajo que se pide en una pantalla y tiene que acabar aunque se bloquee (leer un papel que se acaba de elegir). */
@Composable
internal fun rememberOpenScope(): CoroutineScope { val own = rememberCoroutineScope(); return LocalScreenHere.current?.screens?.scope ?: own }

/**
 * Lo pedido en esta pantalla (buscar, descargar horarios): sigue aunque la app se bloquee y se corta al salir de verdad, con
 * `AtScreenEnd { work.cancel() }`. El fallo de una petición no corta las demás.
 */
@Composable
internal fun rememberScreenWork(): CoroutineScope {
    val open = rememberOpenScope()
    var work by rememberField<CoroutineScope?>(null)
    return work ?: CoroutineScope(open.coroutineContext + SupervisorJob(open.coroutineContext[Job])).also { work = it }
}

/** Una foto ya copiada ([rel]) que puede llegar con la pantalla tapada: se usa igual ([use]); si ya se salió de ella, se borra la copia. */
internal fun ScreenHere?.arrived(rel: String, use: () -> Unit) { if (this?.open == false) runCatching { Device.delete(rel) } else use() }

/**
 * La ficha de [item], que se abrió por su [id] (null: una nueva). Si se borra en otra pantalla lo dice, en vez de dejar un formulario que al
 * guardar crearía otro; si se borra aquí, se sigue viendo mientras se cierra.
 */
@Composable
internal fun <T : Any> IfStillExists(id: String?, item: T?, back: () -> Unit, content: @Composable (T?) -> Unit) {
    var last by remember { mutableStateOf(item) }
    if (item != null && item != last) last = item
    val here = LocalScreenHere.current
    val show = item ?: last.takeIf { here?.open == false }
    if (id != null && show == null) Column(Modifier.fillMaxSize()) { ScreenTopBar("", back); EmptyState(AllThisIcons.Info, "Esto ya no existe", "Vuelve atrás. Si se borró, está en «Eliminados recientemente» (Ajustes).") }
    else content(show)
}
