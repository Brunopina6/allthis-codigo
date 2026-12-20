package com.allthis.ios

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.FloatDecayAnimationSpec
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.generateDecayAnimationSpec
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.ios.data.HostEnv
import com.allthis.ios.data.HostInfo
import com.allthis.ios.data.InstallMode
import com.allthis.ios.data.InstallModes
import com.allthis.ios.data.Notifier
import com.allthis.ios.data.PermissionProbe
import com.allthis.ios.data.Store
import com.allthis.ios.ui.LocalTestSafeArea
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Toques que no hacen nada (20-dic): en el iPhone simulado, dos ejecuciones tocaron en el punto correcto y la app no respondió.
 * Aquí se reproduce lo que se puede en el PC. El frenado de iOS se imita con la fórmula y las constantes de Compose 1.9.3
 * (CupertinoScrollDecayAnimationSpec y CupertinoFlingBehavior); la entrega de toques de UIKit no existe en el escritorio.
 */
@OptIn(ExperimentalTestApi::class)
class ToquesTest {
    /** Frenado de iOS: 0,998 por milisegundo, hasta que la velocidad baja a 1 píxel por segundo. */
    private object FrenadoIos : FloatDecayAnimationSpec {
        private const val RATE = 0.998f
        private val k = 1000f * ln(RATE)
        override val absVelocityThreshold = 0.5f
        override fun getTargetValue(initialValue: Float, initialVelocity: Float) = initialValue - initialVelocity / k
        override fun getValueFromNanos(playTimeNanos: Long, initialValue: Float, initialVelocity: Float) =
            initialValue + (RATE.pow(playTimeNanos / 1e6f) - 1f) / k * initialVelocity
        override fun getDurationNanos(initialValue: Float, initialVelocity: Float): Long =
            if (abs(initialVelocity) < absVelocityThreshold) 0 else (ln(-k * absVelocityThreshold / abs(initialVelocity)) / k * 1e9).toLong()
        override fun getVelocityFromNanos(playTimeNanos: Long, initialValue: Float, initialVelocity: Float) =
            initialVelocity * RATE.pow(playTimeNanos / 1e6f)
    }

    private object InerciaIos : FlingBehavior {
        override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
            if (abs(initialVelocity) < 500f) return 0f
            var last = 0f
            var left = initialVelocity
            AnimationState(0f, initialVelocity).animateDecay(FrenadoIos.generateDecayAnimationSpec()) {
                val d = value - last
                val c = scrollBy(d)
                last = value; left = velocity
                if (abs(d - c) > 0.5f) cancelAnimation()
            }
            return left
        }
    }

    /** [posicion]: píxeles recorridos por la lista justo antes del toque. */
    private class Medida(val trasSoltar: Long, val posicion: Int, val abierta: Int)

    /** Desliza una lista de tarjetas reales, espera [esperaMs] desde que se suelta el dedo y toca una vez el centro de la pantalla. */
    private fun deslizaYToca(esperaMs: Long): Medida {
        var abierta = 0
        var posicion = 0
        runDesktopComposeUiTest(width = 1320, height = 2868) {
            val lista = LazyListState()
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(3f, 1f)) {
                    LazyColumn(Modifier.testTag("raiz").requiredSize(440.dp, 956.dp), state = lista, flingBehavior = InerciaIos) {
                        items(200) { AllThisCard(Modifier.fillMaxWidth().height(110.dp), onClick = { abierta++ }) { Text("Tarjeta $it") } }
                    }
                }
            }
            waitForIdle()
            mainClock.autoAdvance = false
            // Como swipeUp(velocity: .slow): 200 puntos (600 píxeles).
            onNodeWithTag("raiz").performTouchInput { swipe(Offset(centerX, 1734f), Offset(centerX, 1134f), 400) }
            mainClock.advanceTimeBy(esperaMs)
            posicion = lista.firstVisibleItemIndex * 330 + lista.firstVisibleItemScrollOffset // 110 puntos por tarjeta, a 3 píxeles
            onNodeWithTag("raiz").performTouchInput { down(center); advanceEventTime(50); up() }
            mainClock.advanceTimeBy(500)
        }
        return Medida(esperaMs, posicion, abierta)
    }

    private fun reset() { HostEnv.reset(); PermissionProbe.reset(); Notifier.permissionState = true }
    @Before fun antes() {
        reset()
        HostEnv.current = HostInfo(InstallMode.DIRECT, iosVersion = "27.0", declared = InstallModes.keysOfInterest.toSet())
        Notifier.permissionState = null
    }
    @After fun despues() = reset()

    @Test fun mientrasLaListaFrenaElToqueSoloLaPara() {
        val m = (500L..6000L step 250).map { deslizaYToca(it) }
        val fin = m.last().posicion
        m.forEach { println("TOQUES a los ${it.trasSoltar} ms de soltar: faltan ${fin - it.posicion} px; abre ${it.abierta}") }
        assertEquals(0, m.first().abierta, "Recién soltada, el toque solo para la lista")
        assertEquals(1, m.last().abierta, "Parada del todo, el toque abre")
        // Se pierden todos los toques hasta un momento, y desde ahí abren todos: depende solo de que siga frenando.
        val corte = m.indexOfFirst { it.abierta == 1 }
        assertTrue(m.drop(corte).all { it.abierta == 1 }, "El toque abre y luego deja de abrir")
        // Lo que confunde a la prueba del simulador: más de 2 s después de soltar (la espera antigua) y con menos de 1 punto (3 píxeles)
        // por recorrer, la lista ya parece quieta y el toque todavía no abre nada.
        assertTrue(m.any { it.abierta == 0 && it.trasSoltar > 2000 && fin - it.posicion in 0..3 }, "No se ha reproducido el toque perdido con la lista casi quieta")
        // El margen de 5 s de `settle` en AllThisUITests cubre este deslizamiento.
        assertTrue(m.filter { it.trasSoltar >= 5000 }.all { it.abierta == 1 })
    }

    /** Primer toque tras arrancar («Volver» del asistente): con la app ocupada, iOS puede entregar apoyar y levantar juntos y tarde. */
    @Test fun elPrimerToqueCierraElAsistenteAunqueLlegueJuntoYTarde() {
        for ((caso, fotogramas) in listOf("recién asomado" to 0, "a mitad de la entrada" to 5, "ya quieto" to 120)) {
            for (entreMedias in listOf(0L, 50L, 400L)) runDesktopComposeUiTest(width = 440, height = 956) {
                System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-toques").toFile().path)
                val store = Store()
                mainClock.autoAdvance = false
                setContent {
                    CompositionLocalProvider(LocalDensity provides Density(1f, 1f), LocalTestSafeArea provides WindowInsets(0, 62, 0, 34)) {
                        Box(Modifier.testTag("raiz").requiredSize(440.dp, 956.dp)) { AllThisIosApp(store, Screen.Home, guide = true) }
                    }
                }
                val volver = SemanticsMatcher("Volver") { n -> n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().contains("Volver") }
                val asistente = SemanticsMatcher("asistente") { n -> n.config.getOrNull(SemanticsProperties.TestTag) == "asistente-lista" }
                var n = 0
                // El asistente entra deslizándose desde la derecha: se espera a que el botón asome por la pantalla.
                fun centro() = onAllNodes(volver).fetchSemanticsNodes(false).firstOrNull()?.boundsInRoot?.center
                while ((onAllNodes(asistente).fetchSemanticsNodes(false).isEmpty() || (centro()?.x ?: 999f) !in 1f..439f) && n++ < 200) mainClock.advanceTimeByFrame()
                assertTrue(onAllNodes(asistente).fetchSemanticsNodes(false).isNotEmpty(), "No sale el asistente ($caso)")
                repeat(fotogramas) { mainClock.advanceTimeByFrame() }
                val c = centro()!!
                // Los dos eventos se entregan sin fotogramas en medio; solo cambia la hora que llevan puesta.
                onNodeWithTag("raiz").performTouchInput { down(c); advanceEventTime(entreMedias); up() }
                mainClock.advanceTimeBy(2000)
                assertTrue(onAllNodes(asistente).fetchSemanticsNodes(false).isEmpty(), "El toque se ha perdido: $caso, $entreMedias ms, en $c")
            }
        }
    }
}
