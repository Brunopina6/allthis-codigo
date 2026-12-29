package com.allthis.ios

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import com.allthis.ios.ui.LocalUiContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Runnable
import org.jetbrains.skia.Image
import java.util.concurrent.ConcurrentLinkedQueue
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

/**
 * [ImageComposeScene] con un solo hilo, el de la prueba, como en el iPhone. Sola, ejecuta los efectos en el hilo que los despierta: una lista leída en segundo plano
 * puede cambiar a mitad de un dibujo, y una cuadrícula se rompe («Index 2, size 2»). Aquí esperan su turno y se hacen antes de cada dibujo.
 */
@OptIn(ExperimentalComposeUiApi::class)
internal class Escena(width: Int, height: Int, density: Density, content: @Composable () -> Unit) {
    private class Turnos : CoroutineDispatcher() {
        private val cola = ConcurrentLinkedQueue<Runnable>()
        override fun dispatch(context: CoroutineContext, block: Runnable) { cola += block }
        /** Con un tope: una animación sin fin siempre pide otro turno. */
        fun vacia() { repeat(1000) { (cola.poll() ?: return).run() } }
    }
    private val turnos = Turnos(); private val scene = ImageComposeScene(width, height, density, turnos, content)
    fun render(t: Long = 0): Image { turnos.vacia(); return scene.render(t) }
    fun sendPointerEvent(type: PointerEventType, at: Offset, scrollDelta: Offset = Offset.Zero) { turnos.vacia(); scene.sendPointerEvent(type, at, scrollDelta) }
    fun close() { scene.close(); turnos.vacia() }
}
