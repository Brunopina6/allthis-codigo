package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.Format
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.Rec
import com.allthis.ios.data.RecordSpecs
import com.allthis.ios.data.Store
import com.allthis.ios.data.Turns
import com.allthis.ios.data.UndoCenter
import com.allthis.ios.data.passTurn
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Tareas de casa por turnos en «Última vez». Nombres inventados. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class TurnosTareasTest {
    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-turnos").toFile().path)
        UndoCenter.reset(); NodeLock.lockAll(); Biometrics.available = "Face ID"; Biometrics.succeed = true
    }
    private fun tarea(turnos: String, hechas: List<String> = emptyList()) = Rec("", "lasttime", "Fregar", everyDays = 7, history = hechas, date = hechas.lastOrNull(), extra = mapOf(Turns.KEY to turnos))
    private fun Store.ver(id: String) = data.value.records.single { it.id == id }

    @Test fun hechaPasaElTurnoYDeshacerLoDevuelve() {
        val s = Store(); val id = s.saveRec(tarea("Ana, Luis, Marta", listOf("2026-01-01", "2026-01-08")))
        assertEquals("Ana", Turns.next(s.ver(id)), "Empieza la primera, aunque ya hubiera historial")
        s.recAction(id); assertEquals(listOf("Luis", "Marta", "Ana"), Turns.order(s.ver(id)))
        s.recAction(id); assertEquals("Ana", Turns.next(s.ver(id)))
        var r = s.ver(id); for ((i, n) in listOf("Luis", "Marta", "Ana", "Luis").withIndex()) { r = r.copy(history = r.history + "2026-02-0${i + 1}"); assertEquals(n, Turns.next(r)) }
        assertEquals("Marta", Turns.next(r.copy(history = r.history.take(1))), "Si se borra historial, sigue habiendo turno")
    }

    @Test fun cambiarLaListaNoSaltaElTurno() {
        val s = Store(); val id = s.saveRec(tarea("Ana, Luis, Marta")); s.recAction(id)
        fun cambia(t: String): String? { val r = s.ver(id); s.saveRec(r.copy(extra = r.extra + (Turns.KEY to t))); return Turns.next(s.ver(id)) }
        assertEquals("Luis", cambia("Marta, Ana, Luis, Iker")); assertEquals("Lucho", cambia("Marta, Ana, Lucho, Iker"), "Solo cambia el nombre"); assertEquals("Marta", cambia("Marta, Ana"), "Ya no está")
        assertNull(cambia("Marta")); assertTrue(Turns.SKIP !in s.ver(id).extra)
        val r = s.ver(id); s.saveRec(r.copy(title = "Fregar los platos")); assertTrue(Turns.SKIP !in s.ver(id).extra)
    }

    /** Si se va quien tenía el turno, sigue quien iba detrás; no repite quien acaba de hacerla. */
    @Test fun siSeVaUnaPersonaSigueLaDeDetras() {
        for ((nueva, toca) in listOf("Ana, Marta" to "Marta", "Marta, Ana, Iker" to "Marta", "Iker, Ana" to "Ana", "Iker, Pau" to "Iker")) {
            val s = Store(); val id = s.saveRec(tarea("Ana, Luis, Marta")); s.recAction(id); val r = s.ver(id); assertEquals("Luis", Turns.next(r))
            s.saveRec(r.copy(extra = r.extra + (Turns.KEY to nueva))); assertEquals(toca, Turns.next(s.ver(id)), nueva)
        }
        val muchos = (1..15).map { "Persona $it" }; assertEquals(muchos, Turns.people(tarea(muchos.joinToString())), "Nadie se queda fuera sin decirlo")
    }

    @Test fun pasarTurnoYDondeSeDice() {
        val s = Store(); val id = s.saveRec(tarea(" Ana ,, ana; Luis", listOf("2026-01-01"))); assertEquals(listOf("Ana", "Luis"), Turns.people(s.ver(id)))
        s.passTurn(id); assertEquals("Luis", Turns.next(s.ver(id)))
        val spec = RecordSpecs.kind("lasttime")!!; assertTrue("le toca a Luis" in spec.subtitle!!(s.ver(id)))
        assertEquals("Ya toca: Fregar (le toca a Luis)", spec.reminder!!(s.ver(id), Format.today())!!.second)
        val sin = tarea("").copy(extra = emptyMap()); assertNull(Turns.next(sin)); assertTrue("toca a" !in spec.subtitle!!(sin)); assertEquals(sin, Turns.saved(null, sin))
        assertNull(Turns.next(tarea("Ana, Luis").copy(kind = "habit")))
    }

    @Test fun laTarjetaDeLaFicha() {
        for ((ancho, letra) in listOf(320f to 1f, 320f to 2f, 430f to 1f)) enUnHilo {
            val s = Store().also { s -> s.update { it.copy(animationsOn = false, hapticsOn = false) } }; val id = s.saveRec(tarea("Ana, Luis, Marta"))
            runSkikoComposeUiTest(Size(ancho, 3500f), Density(1f, letra)) {
                setContent { AllThisIosApp(s, Screen.RecordEdit("lasttime", id)) }; waitForIdle()
                assertEquals(1, onAllNodesWithText("Le toca a Ana").fetchSemanticsNodes().size); onNodeWithTag("pasar-turno").performClick(); waitForIdle()
                assertEquals(1, onAllNodesWithText("Le toca a Luis").fetchSemanticsNodes().size); assertEquals("Luis", Turns.next(s.ver(id)))
                val b = onNodeWithTag("turnos").fetchSemanticsNode().boundsInRoot; assertTrue(b.left >= 0 && b.right <= ancho)
                System.getenv("ALLTHIS_CAPTURAS_TURNOS")?.let { d -> File(d).mkdirs(); javax.imageio.ImageIO.write(onNodeWithTag("turnos").captureToImage().toAwtImage(), "png", File(d, "turnos-${ancho.toInt()}-${(letra * 100).toInt()}.png")) }
                onNodeWithTag("guardar-registro").performClick(); waitForIdle(); assertEquals("Luis", Turns.next(s.ver(id)), "Guardar la ficha no cambia el turno")
            }
            val vacio = Store(); val otro = vacio.saveRec(tarea("")); runSkikoComposeUiTest(Size(ancho, 3500f), Density(1f, letra)) { setContent { AllThisIosApp(vacio, Screen.RecordEdit("lasttime", otro)) }; waitForIdle(); assertEquals(0, onAllNodesWithTag("turnos").fetchSemanticsNodes().size) }
        }
    }
}
