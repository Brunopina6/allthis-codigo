package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.Format
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.Rec
import com.allthis.ios.data.Store
import com.allthis.ios.data.UndoCenter
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.plus
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** La tarjeta «Pagar antes tus préstamos», con datos inventados. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class PlanDeudasPantallaTest {
    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-deudas").toFile().path)
        UndoCenter.reset(); NodeLock.lockAll(); Biometrics.available = "Face ID"; Biometrics.succeed = true
    }
    private val inicio get() = Format.today().plus(-5, DateTimeUnit.MONTH).toString()
    private fun prestamo(id: String, capital: Long, tin: Double, meses: Double) = Rec(id = id, kind = "loan", title = id, amountCents = capital, number = tin, target = meses, date = inicio)
    private fun pantalla(cuantos: Int, ancho: Float = 390f, letra: Float = 1f, tinCoche: Double = 5.0, prueba: SkikoComposeUiTest.(Store) -> Unit) = enUnHilo {
        val l = listOf(prestamo("Coche inventado", 1_200_000, tinCoche, 60.0), prestamo("Tarjeta inventada", 200_000, 19.0, 36.0)).take(cuantos)
        val s = Store().also { s -> s.update { it.copy(animationsOn = false, hapticsOn = false, records = l) } }
        runSkikoComposeUiTest(Size(ancho, 5000f), Density(1f, letra)) { setContent { AllThisIosApp(s, Screen.Records("finance.subscriptions", tab = 2)) }; waitForIdle(); prueba(s) }
    }
    private fun SkikoComposeUiTest.dice(t: String) = onAllNodesWithText(t, substring = true).fetchSemanticsNodes().size
    private fun SkikoComposeUiTest.hay(t: String) = onAllNodesWithTag(t).fetchSemanticsNodes().size

    @Test fun comparaYNoGuardaNada() = pantalla(2) { s ->
        assertEquals(1, hay("plan-deudas")); assertEquals(0, dice("Ahorras")); val antes = s.data.value
        onNodeWithTag("plan-extra").performTextReplacement("150"); waitForIdle()
        assertTrue(dice("Ahorras") in 1..2); assertEquals(1, dice("ESTIMACIÓN. Al terminar")); assertEquals(antes, s.data.value)
        onNodeWithTag("plan-extra").performTextReplacement("nada"); waitForIdle(); assertEquals(0, dice("Ahorras"))
    }

    /** El grande es el caro: cada orden empieza por uno y se enseñan los dos. */
    @Test fun siSonDistintasSeVenLasDos() = pantalla(2, 320f, 1f, 30.0) {
        onNodeWithTag("plan-extra").performTextReplacement("150"); waitForIdle()
        assertEquals(1, hay("plan-SMALL")); assertEquals(1, hay("plan-RATE")); assertEquals(0, dice("coinciden")); assertEquals(1, dice("Orden: Tarjeta inventada")); assertEquals(1, dice("Primero el de más interés")); foto("dos")
    }
    private fun SkikoComposeUiTest.foto(n: String) { System.getenv("ALLTHIS_CAPTURAS_DEUDAS")?.let { d -> File(d).mkdirs(); javax.imageio.ImageIO.write(onNodeWithTag("plan-deudas").captureToImage().toAwtImage(), "png", File(d, "deudas-$n.png")) } }

    @Test fun conUnoSoloNoSale() = pantalla(1) { assertEquals(0, hay("plan-deudas")) }

    @Test fun cabeEnPantallasEstrechasConLetraGrande() {
        for ((ancho, letra) in listOf(320f to 1f, 320f to 2f, 430f to 1f)) pantalla(2, ancho, letra) {
            onNodeWithTag("plan-extra").performTextReplacement("150"); waitForIdle()
            val b = onNodeWithTag("plan-deudas").fetchSemanticsNode().boundsInRoot; assertTrue(b.left >= 0 && b.right <= ancho, "$ancho $letra: $b")
            foto("${ancho.toInt()}-${(letra * 100).toInt()}")
        }
    }
}
