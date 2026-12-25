package com.allthis.ios.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder

/** Identifica una pantalla por su sitio en la pila: la misma pantalla abierta dos veces no comparte posición. */
internal fun screenKey(depth: Int, screen: Any): String = "$depth$screen"

/**
 * Al volver atrás, cada lista sigue donde estaba (antes empezaba desde arriba, visto en el iPhone con Ajustes).
 * [live] son las pantallas de la pila: lo que sale de ella se olvida, y si se vuelve a abrir empieza desde arriba.
 * Solo vive en memoria.
 */
@Composable
internal fun KeepScroll(live: List<String>, content: @Composable (keep: @Composable (String, @Composable () -> Unit) -> Unit) -> Unit) {
    val holder = rememberSaveableStateHolder()
    val seen = remember { mutableSetOf<String>() }
    val screens = remember { OpenScreens() }
    screens.show(live)
    screens.scope = rememberCoroutineScope()
    // Al cerrarse todo no queda ninguna abierta. Va antes que las pantallas para que se haga después que ellas.
    DisposableEffect(screens) { onDispose { screens.show(emptyList()); screens.close() } }
    SideEffect {
        seen.filter { it !in screens.live }.forEach { holder.removeState(it); seen.remove(it) }
        seen.addAll(screens.live)
        screens.close()
    }
    content { place, screen -> val key = screens.opening(place); holder.SaveableStateProvider(key) { CompositionLocalProvider(LocalScreenHere provides remember(key) { ScreenHere(key, screens) }, content = screen) } }
}
