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
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.Electricity
import com.allthis.ios.data.Net
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.Store
import com.allthis.ios.data.UndoCenter
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** La tarjeta «Tu consumo con el PVPC», con un archivo y unos precios inventados. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class ConsumoLuzPantallaTest {
    private val pedidas = mutableListOf<String>()
    private var sinRed = false
    private val antesFuente = Electricity.source
    private val cups = "ES0000INVENTADO"

    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-consumo").toFile().path)
        UndoCenter.reset(); NodeLock.lockAll(); Biometrics.available = "Face ID"; Biometrics.succeed = true; Electricity.resetStatus(); Electricity.source = { emptyList() }
        Net.fake = { u -> if ("start_date=2026-1" in u && "end_date=2026-1" in u && u.substringAfter("start_date=").take(10) < "2026-12-20") { pedidas += u; if (sinRed) null else precios(u) } else null }
    }
    @After fun despues() { Net.fake = null; BackupFiles.bytesToPick = null; Electricity.source = antesFuente; Electricity.resetStatus() }

    /** 0,10 €/kWh a todas horas, para los días que pide la dirección. */
    private fun precios(u: String): String {
        var d = java.time.LocalDate.parse(u.substringAfter("start_date=").take(10)); val fin = java.time.LocalDate.parse(u.substringAfter("end_date=").take(10)); val v = mutableListOf<String>()
        while (d <= fin) { for (h in 0..23) v += """{"value":100.0,"datetime":"${d}T${h.toString().padStart(2, '0')}:00:00.000+01:00"}"""; d = d.plusDays(1) }
        return """{"included":[{"type":"PVPC","id":"1001","attributes":{"values":[${v.joinToString(",")}]}}]}"""
    }
    /** 1 kWh cada hora del 1-nov al 10-dic: 40 días, 960 kWh. */
    private fun archivo() = "CUPS;Fecha;Hora;Consumo_kWh;Metodo_obtencion\n" + (0L..39L).joinToString("\n") { n -> val d = java.time.LocalDate.of(2026, 11, 1).plusDays(n); (1..24).joinToString("\n") { "$cups;${d.toString().replace('-', '/')};$it;1,000;${if (n == 0L) "Estimado" else "Real"}" } }

    private fun pantalla(ancho: Float = 390f, letra: Float = 1f, prueba: SkikoComposeUiTest.(Store) -> Unit) = enUnHilo {
        val s = Store().also { s -> s.update { it.copy(animationsOn = false, hapticsOn = false) } }
        runSkikoComposeUiTest(Size(ancho, 5000f), Density(1f, letra)) { setContent { AllThisIosApp(s, Screen.Electricity) }; waitForIdle(); prueba(s) }
    }
    private fun SkikoComposeUiTest.dice(t: String) = onAllNodesWithText(t, substring = true).fetchSemanticsNodes().size
    private fun SkikoComposeUiTest.hay(t: String) = onAllNodesWithTag(t).fetchSemanticsNodes().size
    private fun SkikoComposeUiTest.abre(t: String = archivo()) { BackupFiles.bytesToPick = t.toByteArray(); onNodeWithTag("luz-consumo-abrir").performClick(); waitUntil(timeoutMillis = 20_000) { hay("luz-consumo-espera") == 0 }; waitForIdle() }
    private fun SkikoComposeUiTest.foto(n: String) { System.getenv("ALLTHIS_CAPTURAS_LUZ")?.let { d -> File(d).mkdirs(); javax.imageio.ImageIO.write(onNodeWithTag("luz-consumo").captureToImage().toAwtImage(), "png", File(d, "consumo-$n.png")) } }

    @Test fun abreComparaYNoGuardaNada() = pantalla { s ->
        val antes = s.data.value; foto("vacia"); abre()
        assertEquals(1, dice("960,0 kWh en 960 horas")); assertEquals(1, dice("Con el PVPC: 96,00")); assertEquals(1, dice("medidas: 24 horas")); assertEquals(0, dice(cups))
        assertEquals(2, pedidas.size); assertTrue(pedidas.none { cups in it })
        onNodeWithTag("luz-precio-PEAK").performTextReplacement("0,1234"); waitForIdle()
        assertEquals(1, dice("Con tu precio: 118,46")); assertEquals(1, dice("22,46")); foto("comparada")
        onNodeWithTag("luz-precio-PEAK").performTextReplacement("12"); waitForIdle(); assertEquals(0, hay("luz-consumo-diferencia"))
        onNodeWithText("Tres precios").performClick(); waitForIdle()
        for ((p, v) in listOf("PEAK" to "0,1", "FLAT" to "0,1", "VALLEY" to "0,1")) onNodeWithTag("luz-precio-$p").performTextReplacement(v)
        waitForIdle(); assertEquals(1, dice("Cuesta lo mismo")); assertEquals(antes, s.data.value)
        onNodeWithTag("luz-consumo-quitar").performClick(); waitForIdle(); assertEquals(0, dice("960,0 kWh"))
    }

    @Test fun sinInternetLoDiceYSePuedeRepetir() = pantalla {
        sinRed = true; abre(); assertEquals(1, pedidas.size, "Sin conexión no insiste"); assertEquals(1, dice("Faltan precios")); assertEquals(0, dice("Con el PVPC: "))
        sinRed = false; onNodeWithTag("luz-consumo-reintentar").performClick(); waitUntil(timeoutMillis = 20_000) { hay("luz-consumo-pvpc") == 1 }
        assertEquals(0, dice("Faltan precios")); assertEquals(1, dice("Con el PVPC: 96,00"))
    }

    @Test fun unArchivoQueNoVale() = pantalla { abre("nombre;telefono\nInventado;1"); assertEquals(1, hay("luz-consumo-error")); assertEquals(0, pedidas.size); assertEquals(1, hay("luz-consumo-abrir")) }

    @Test fun cabeEnPantallasEstrechasConLetraGrande() {
        for ((ancho, letra) in listOf(320f to 1f, 320f to 2f, 430f to 1f)) pantalla(ancho, letra) {
            abre(); onNodeWithText("Tres precios").performClick(); waitForIdle()
            for (p in listOf("PEAK", "FLAT", "VALLEY")) onNodeWithTag("luz-precio-$p").performTextReplacement("0,15"); waitForIdle()
            val b = onNodeWithTag("luz-consumo").fetchSemanticsNode().boundsInRoot; assertTrue(b.left >= 0 && b.right <= ancho, "$ancho $letra: $b"); foto("${ancho.toInt()}-${(letra * 100).toInt()}")
        }
    }
}
