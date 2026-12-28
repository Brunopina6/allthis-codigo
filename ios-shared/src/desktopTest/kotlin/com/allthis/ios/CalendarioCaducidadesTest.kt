package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.AgendaCalendar
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.Daily
import com.allthis.ios.data.DocItem
import com.allthis.ios.data.Format
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.Store
import com.allthis.ios.data.UndoCenter
import kotlinx.datetime.LocalDate
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals

/** Lo que caduca en Documentos se ve en el calendario de AllThis el día que caduca (28-dic). */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class CalendarioCaducidadesTest {
    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-caduca").toFile().path)
        UndoCenter.reset(); NodeLock.lockAll(); Biometrics.available = "Face ID"; Biometrics.succeed = true
    }

    private fun doc(id: String, titulo: String, caduca: String?) = DocItem(id, titulo, "$id.pdf", "Documentos/$id.pdf", expires = caduca)

    @Test fun saleElDiaQueCaduca() {
        val d = AppData(docs = listOf(doc("a", "Pasaporte", "2027-03-10"), doc("b", "Carné", "2027-04-01"), doc("c", "Sin fecha", null), doc("d", "Mal escrita", "marzo")))
        val l = AgendaCalendar.items(d, LocalDate(2027, 3, 1), LocalDate(2027, 3, 31))
        assertEquals(listOf("Caduca: Pasaporte" to LocalDate(2027, 3, 10)), l.map { it.title to it.date }); assertEquals("a", l.single().refId); assertEquals(null, l.single().time)
        // El resumen del día ya lo decía a su manera: una sola vez, y no como una cita.
        assertEquals(listOf("Documento caduca hoy: «Pasaporte»"), Daily.lines(d, LocalDate(2027, 3, 10)).filter { "Pasaporte" in it })
        // Con la sección cerrada no llega.
        assertEquals(0, AgendaCalendar.items(NodeLock.mask(d, setOf("files.documents")), LocalDate(2027, 3, 1), LocalDate(2027, 3, 31)).size)
    }

    private fun pantalla(protegida: Boolean, prueba: SkikoComposeUiTest.() -> Unit) = enUnHilo {
        val s = Store().also { s -> s.update { it.copy(animationsOn = false, hapticsOn = false, docs = listOf(doc("a", "Pasaporte inventado", Format.today().toString())), lockedNodes = if (protegida) listOf("files.documents") else emptyList()) } }
        runSkikoComposeUiTest(Size(390f, 4000f), Density(1f, 1f)) { setContent { AllThisIosApp(s, Screen.Calendar) }; waitForIdle(); prueba() }
    }
    private fun SkikoComposeUiTest.dice(t: String) = onAllNodesWithText(t, substring = true).fetchSemanticsNodes().size

    @Test fun seVeYAbreElDocumento() = pantalla(protegida = false) {
        assertEquals(1, dice("Caduca: Pasaporte inventado")); assertEquals(1, dice("Todo el día · Documento"))
        onNodeWithText("Caduca: Pasaporte inventado").performScrollTo().performClick(); waitForIdle()
        assertEquals(0, dice("Caduca: Pasaporte inventado")); assertEquals(true, dice("Pasaporte inventado") > 0)
    }

    @Test fun conLaSeccionCerradaNoSeVe() = pantalla(protegida = true) { assertEquals(0, dice("Pasaporte")) }
}
