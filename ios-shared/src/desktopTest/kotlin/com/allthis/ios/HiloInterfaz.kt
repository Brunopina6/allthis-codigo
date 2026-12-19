package com.allthis.ios

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.allthis.ios.ui.LocalUiContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Runnable
import javax.swing.SwingUtilities
import kotlin.coroutines.CoroutineContext

/**
 * Un solo hilo para la interfaz en las pruebas de pantalla con trabajo en otros hilos: lo que en el iPhone hace `Dispatchers.Main`.
 *
 * Por defecto, Compose ejecuta los efectos de la prueba en el hilo que los despierta (`UnconfinedTestDispatcher`). Si es un hilo de
 * red, `collectAsState` escribe el estado mientras el hilo de Swing dibuja, y la lista perezosa puede quedarse con el contenido de
 * antes aunque la pantalla ya se haya recompuesto. `createComposeRule(effectContext)` aún no se admite en el escritorio (JetBrains/
 * compose-multiplatform#2960). Uso: `setContent { EnHiloInterfaz { … } }`.
 */
internal object HiloInterfaz : CoroutineDispatcher() {
    override fun isDispatchNeeded(context: CoroutineContext) = !SwingUtilities.isEventDispatchThread()
    override fun dispatch(context: CoroutineContext, block: Runnable) = SwingUtilities.invokeLater(block)
}

@Composable
internal fun EnHiloInterfaz(content: @Composable () -> Unit) = CompositionLocalProvider(LocalUiContext provides HiloInterfaz, content = content)
