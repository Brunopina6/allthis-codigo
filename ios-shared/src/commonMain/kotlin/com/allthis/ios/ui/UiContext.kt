package com.allthis.ios.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.StateFlow
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

/**
 * Solo para pruebas. En el iPhone está vacío: los efectos de Compose ya van en el hilo principal. En el ordenador, el entorno de
 * pruebas los ejecuta en el hilo que los despierta (uno de red, por ejemplo) mientras Swing dibuja en el suyo, y una lista puede
 * quedarse con el contenido de antes. Las pruebas ponen aquí el hilo de Swing.
 */
internal val LocalUiContext = staticCompositionLocalOf<CoroutineContext> { EmptyCoroutineContext }

/** `collectAsState` en el hilo de la interfaz, para estados que cambian desde otros hilos. */
@Composable
internal fun <T> StateFlow<T>.collectOnUi(): State<T> = collectAsState(LocalUiContext.current)
