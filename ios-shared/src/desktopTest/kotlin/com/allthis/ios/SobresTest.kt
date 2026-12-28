package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.Budgets
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.Format
import com.allthis.ios.data.MoveKind
import com.allthis.ios.data.Movement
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
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Presupuestos que funcionan como un sobre: lo que sobra o falta pasa al mes siguiente. Importes inventados. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class SobresTest {
    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-sobres").toFile().path)
        UndoCenter.reset(); NodeLock.lockAll(); Biometrics.available = "Face ID"; Biometrics.succeed = true
    }
    private var n = 0
    private fun gasto(fecha: String, cents: Long, cat: String = "Comida", kind: String = "", status: String = "") = Movement("m${n++}", cents, kind == MoveKind.REFUND, cat, "", fecha, 0, kind = kind, status = status)
    private fun sobre(desde: String?, limite: Long = 10_000, cat: String = "Comida") = Rec("b", "budget", cat, amountCents = limite, extra = if (desde == null) emptyMap() else mapOf(Budgets.SINCE to desde))
    private fun estado(r: Rec, ms: List<Movement>, y: Int, m: Int) = Budgets.states(listOf(r), ms, y, m).single()

    @Test fun sinFechaTodoSigueIgual() {
        val s = estado(sobre(null), listOf(gasto("2026-11-02", 2_000), gasto("2026-12-02", 5_000)), 2026, 12)
        assertNull(s.carryCents); assertEquals(10_000, s.limitCents); assertEquals(50, s.percent)
        assertNull(estado(sobre("no es fecha"), emptyList(), 2026, 12).carryCents)
    }

    @Test fun loQueSobraOFaltaPasaAlMesSiguiente() {
        val ms = listOf(gasto("2026-09-30", 99_999), gasto("2026-10-01", 4_000), gasto("2026-11-30", 13_000), gasto("2026-12-05", 3_000), gasto("2026-12-05", 7_000, "Ocio"))
        val r = sobre("2026-10-20")
        assertEquals(0, estado(r, ms, 2026, 10).carryCents); assertEquals(6_000, estado(r, ms, 2026, 11).carryCents)
        val dic = estado(r, ms, 2026, 12); assertEquals(3_000, dic.carryCents); assertEquals(13_000, dic.limitCents); assertEquals(10_000, dic.leftCents)
        assertEquals(13_000, estado(r, ms, 2027, 1).limitCents - 7_000, "Cruza el año")
        assertNull(estado(r, ms, 2026, 9).carryCents, "Antes de empezar, como siempre")
    }

    @Test fun enUnMesQueNoHaLlegadoNoSobraNada() {
        val r = listOf(sobre("2026-12-01")); val hoy = kotlinx.datetime.LocalDate(2026, 12, 5)
        assertNull(Budgets.states(r, emptyList(), 2027, 3, hoy).single().carryCents); assertNull(Budgets.states(r, emptyList(), 2027, 1, hoy).single().carryCents)
        assertEquals(0, Budgets.states(r, emptyList(), 2026, 12, hoy).single().carryCents); assertEquals(10_000, Budgets.states(r, emptyList(), 2027, 1, hoy.plus(1, DateTimeUnit.MONTH)).single().carryCents)
    }

    @Test fun devolucionesYLoQueNoCuenta() {
        val ms = listOf(gasto("2026-11-02", 6_000), gasto("2026-11-03", 1_000, kind = MoveKind.REFUND), gasto("2026-11-04", 9_000, kind = MoveKind.TRANSFER), gasto("2026-11-05", 9_000, status = MoveKind.DUPLICATE), gasto("2026-11-06", 2_000, "Ocio"))
        assertEquals(5_000, estado(sobre("2026-11-01"), ms, 2026, 12).carryCents); assertEquals(3_000, estado(sobre("2026-11-01", cat = Budgets.ALL), ms, 2026, 12).carryCents)
        assertEquals(10_000, estado(sobre("2026-11-01"), listOf(gasto("2026-11-03", 1_000, kind = MoveKind.REFUND)), 2026, 12).carryCents, "Una devolución suelta no da más dinero que el límite")
    }

    @Test fun unSobreVacioNoDiceQueSobraNiAvisaSinGastar() {
        val ms = listOf(gasto("2026-11-02", 25_000)); val r = sobre("2026-11-01"); val s = estado(r, ms, 2026, 12)
        assertEquals(-5_000, s.limitCents); assertEquals(150, s.percent); assertEquals(-5_000, s.leftCents); assertTrue(s.fraction > 1f)
        val d = Store().data.value.copy(records = listOf(r), movements = ms)
        assertTrue(Budgets.newAlerts(d, 2026, 12, 0).isEmpty()); assertEquals(listOf(100), Budgets.newAlerts(d.copy(movements = ms + gasto("2026-12-01", 100)), 2026, 12, 0).map { it.level })
    }

    /** Con el sobre vacío, lo gastado sigue contando: avisos por encima del 100 % y cuál va peor. */
    @Test fun unSobreVacioSigueContandoLoGastado() {
        val r = sobre("2026-11-01").let { it.copy(extra = it.extra + (com.allthis.ios.data.BudgetThresholds.KEY to "120")) }; val ms = listOf(gasto("2026-11-02", 25_000), gasto("2026-12-02", 30_000), gasto("2026-12-02", 10_100, "Ocio"))
        val d = Store().data.value.copy(records = listOf(sobre(null, cat = "Ocio").copy(id = "o"), r), movements = ms)
        assertEquals(listOf("Comida", "Ocio"), Budgets.states(d.records, ms, 2026, 12).map { it.category }); assertTrue("Comida" to 120 in Budgets.newAlerts(d, 2026, 12, 0).map { it.category to it.level })
    }

    @Test fun seVeEnFinanzasYEnLaFicha() {
        val hoy = Format.today(); val antes = hoy.plus(-1, DateTimeUnit.MONTH).toString()
        for ((ancho, letra) in listOf(320f to 1f, 320f to 2f, 430f to 1f)) enUnHilo {
            val s = Store().also { s -> s.update { it.copy(animationsOn = false, hapticsOn = false, movements = listOf(gasto(antes, 4_000), gasto(antes, 25_000, "Ocio"), gasto(hoy.toString(), 2_000)), records = listOf(sobre(antes), sobre(antes, cat = "Ocio").copy(id = "c"), sobre(null, cat = "Casa").copy(id = "d"))) } }
            runSkikoComposeUiTest(Size(ancho, 1800f), Density(1f, letra)) {
                setContent { AllThisIosApp(s, Screen.Finance) }; waitForIdle()
                onAllNodes(hasScrollAction())[0].performScrollToNode(hasTestTag("presupuestos")); waitForIdle()
                for (t in listOf("Incluye 60,00", "Con 150,00", "de 160,00", "vacío: faltan 50,00")) assertEquals(1, onAllNodesWithText(t, substring = true).fetchSemanticsNodes().size, "$t a $ancho $letra")
                assertEquals(0, onAllNodesWithTag("sobre-Casa").fetchSemanticsNodes().size)
                val b = onNodeWithTag("presupuestos").fetchSemanticsNode().boundsInRoot; assertTrue(b.left >= 0 && b.right <= ancho)
                System.getenv("ALLTHIS_CAPTURAS_SOBRES")?.let { d -> File(d).mkdirs(); javax.imageio.ImageIO.write(onNodeWithTag("presupuestos").captureToImage().toAwtImage(), "png", File(d, "sobres-${ancho.toInt()}-${(letra * 100).toInt()}.png")) }
            }
            runSkikoComposeUiTest(Size(ancho, 3000f), Density(1f, letra)) {
                setContent { AllThisIosApp(s, Screen.RecordEdit("budget", "b")) }; waitForIdle(); assertTrue(onAllNodesWithText("Acumular desde", substring = true).fetchSemanticsNodes().isNotEmpty())
            }
        }
    }
}
