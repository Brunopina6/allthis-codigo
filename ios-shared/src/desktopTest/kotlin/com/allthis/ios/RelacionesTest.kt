package com.allthis.ios

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.assertCountEquals
import com.allthis.ios.data.AppData
import com.allthis.ios.data.DataLink
import com.allthis.ios.data.DataSearch
import com.allthis.ios.data.DocItem
import com.allthis.ios.data.Movement
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.Rec
import com.allthis.ios.data.Relations
import com.allthis.ios.data.Store
import com.allthis.ios.ui.RelatedCard
import kotlinx.serialization.json.Json
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Relaciones entre datos (encargo de Codex del 22-dic): enlaces propios y deducidos, con su motivo, sin duplicar ni perder datos. */
class RelacionesTest {
    @get:Rule val rule = createComposeRule()

    private val R = DataSearch.Target.REC
    private fun ref(id: String, k: String = R) = Relations.Ref(k, id)

    private val coche = Rec("v1", "vehicle", "Seat Ibiza")
    private val repostaje = Rec("f1", "refuel", "Repostaje", extra = mapOf("vehicle" to "v1"))
    private val ana = Rec("p1", "person", "Ana Pérez")
    private val gestion = Rec("g1", "errand", "Renovar DNI", person = "ana perez")
    private val ciclo = Rec("c1", "cycleday", "Día del ciclo")
    private val factura = DocItem("d1", "Factura taller", "f.pdf", "docs/f.pdf", ocr = "Revisión del SEAT IBIZA matrícula 1234")
    private val otro = DocItem("d2", "Recibo", "r.pdf", "docs/r.pdf", ocr = "Seatbelt, luz y ruedas")
    private val gasto = Movement("m1", cents = 12000, income = false, category = "Coche", date = "2026-12-20", createdAt = 1, note = "Taller")
    private val datos = AppData(records = listOf(coche, repostaje, ana, gestion, ciclo, Rec("l1", "inventory", "Luz"), Rec("t1", "inventory", "Rueda")), docs = listOf(factura, otro), movements = listOf(gasto))

    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-rel").toFile().path) }

    @Test fun enlazarSinDuplicarNiEnlazarLoQueNoSePuede() {
        var d = Relations.link(datos, ref("g1"), ref("m1", DataSearch.Target.MOVEMENT), 5)
        assertEquals(listOf(DataLink("registro:g1", "movimiento:m1", 5)), d.links)
        // Mismo enlace en el otro sentido, a sí mismo, a algo que no existe o a datos privados (ciclo): nada cambia.
        assertSame(d, Relations.link(d, ref("m1", DataSearch.Target.MOVEMENT), ref("g1"), 6))
        assertSame(d, Relations.link(d, ref("g1"), ref("g1"), 6))
        assertSame(d, Relations.link(d, ref("g1"), ref("nada"), 6))
        assertSame(d, Relations.link(d, ref("g1"), ref("c1"), 6))
        val r = Relations.related(d, ref("m1", DataSearch.Target.MOVEMENT)).single()
        assertEquals("Renovar DNI", r.title); assertEquals("Enlazado por ti", r.reason); assertTrue(r.explicit)
        d = Relations.unlink(d, ref("m1", DataSearch.Target.MOVEMENT), ref("g1"))
        assertTrue(d.links.isEmpty())
        assertEquals(datos.records, d.records, "quitar un enlace no toca los datos")
        // Tope de enlaces por dato.
        var muchos = datos.copy(records = datos.records + (1..40).map { Rec("x$it", "inventory", "Cosa $it") })
        (1..40).forEach { muchos = Relations.link(muchos, ref("g1"), ref("x$it"), it.toLong()) }
        assertEquals(Relations.MAX, muchos.links.size)
    }

    @Test fun motivosDeducidos() {
        val delCoche = Relations.related(datos, ref("v1"))
        assertEquals("Repostajes de este vehículo", delCoche.first { it.ref == ref("f1") }.reason)
        // Mención: palabras enteras y sin tildes ni mayúsculas; «Seatbelt» no es «Seat Ibiza».
        assertEquals("El documento menciona «Seat Ibiza»", delCoche.first { it.ref == ref("d1", DataSearch.Target.DOC) }.reason)
        assertFalse(delCoche.any { it.ref.id == "d2" })
        assertEquals("Vehículo de este registro", Relations.related(datos, ref("f1")).single().reason)
        assertEquals("Misma persona: «Ana Pérez»", Relations.related(datos, ref("g1")).single().reason)
        assertEquals("Su campo Persona es «Ana Pérez»", Relations.related(datos, ref("p1")).single().reason)
        // Nombres de menos de 4 letras no cuentan como mención («Luz» en el recibo).
        assertTrue(Relations.related(datos, ref("l1")).isEmpty())
        // «Rueda» no es «ruedas»: palabras enteras.
        assertTrue(Relations.related(datos, ref("t1")).isEmpty())
        // Desde el documento: los registros que nombra.
        assertEquals(listOf("v1"), Relations.related(datos, ref("d1", DataSearch.Target.DOC)).map { it.ref.id })
        // Los datos privados no tienen relacionados ni aparecen.
        assertTrue(Relations.related(datos, ref("c1")).isEmpty())
    }

    @Test fun borrarUnoNoBorraElOtroYRestaurarLoDevuelve() {
        val d = Relations.link(datos, ref("g1"), ref("d2", DataSearch.Target.DOC), 1)
        val sinDoc = d.copy(docs = d.docs.filterNot { it.id == "d2" })
        assertTrue(Relations.related(sinDoc, ref("g1")).none { it.explicit })
        assertEquals(1, sinDoc.links.size, "el enlace se guarda por si vuelve de la papelera")
        assertTrue(Relations.related(d, ref("g1")).any { it.explicit && it.ref.id == "d2" })
    }

    @Test fun seccionProtegidaNoSeVe() {
        val d = Relations.link(datos, ref("d1", DataSearch.Target.DOC), ref("m1", DataSearch.Target.MOVEMENT), 1)
        assertEquals(setOf("v1", "m1"), Relations.related(d, ref("d1", DataSearch.Target.DOC)).map { it.ref.id }.toSet())
        val oculto = NodeLock.mask(d, setOf("finance.main"))
        assertEquals(setOf("v1"), Relations.related(oculto, ref("d1", DataSearch.Target.DOC)).map { it.ref.id }.toSet())
    }

    /** Copias: los enlaces van y vuelven; una copia antigua sin enlaces se lee igual. */
    @Test fun idaYVueltaDeLaCopia() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val d = Relations.link(datos, ref("g1"), ref("v1"), 7)
        val back = json.decodeFromString(AppData.serializer(), json.encodeToString(AppData.serializer(), d))
        assertEquals(d.links, back.links)
        val viejo = json.encodeToString(AppData.serializer(), datos).replace(",\"links\":[]", "")
        assertFalse("\"links\"" in viejo)
        assertTrue(json.decodeFromString(AppData.serializer(), viejo).links.isEmpty())
    }

    @Test fun fichaEnlazaQuitaYDeshace() {
        val store = Store()
        store.update { datos }
        rule.setContent { val d = store.data.collectAsState().value; RelatedCard(ref("g1"), d, store) {} }
        rule.onNodeWithTag("relacionado-enlazar").performClick()
        rule.onNodeWithTag("relacionado-buscar").performTextInput("seat")
        rule.waitForIdle()
        // El ciclo y el propio dato no salen como candidatos.
        rule.onNodeWithTag("relacionado-candidato-registro:v1").performClick(); rule.waitForIdle()
        assertEquals(1, store.data.value.links.size)
        rule.onNodeWithTag("relacionado-registro:v1").assertExistsAndReason()
        rule.onNodeWithTag("relacionado-quitar-registro:v1").performClick(); rule.waitForIdle()
        assertTrue(store.data.value.links.isEmpty())
        assertEquals(datos.records, store.data.value.records)
        rule.onNodeWithTag("relacionado-deshacer").performClick(); rule.waitForIdle()
        assertEquals(1, store.data.value.links.size)
        rule.onAllNodesWithTag("relacionado-deshacer").assertCountEquals(0)
    }

    /** En la ficha real: sale en un vehículo (con su repostaje) y nunca en un día del ciclo. */
    @Test fun enLaFichaDelRegistro() {
        val store = Store()
        store.update { datos }
        var pantalla by androidx.compose.runtime.mutableStateOf<Screen>(Screen.RecordEdit("vehicle", "v1"))
        rule.setContent { AllThisIosApp(store, pantalla) }
        rule.onNodeWithTag("relacionado").assertExists()
        rule.onNodeWithTag("relacionado-registro:f1").assertExists()
    }

    @Test fun nuncaEnElCiclo() {
        val store = Store()
        store.update { datos }
        rule.setContent { AllThisIosApp(store, Screen.RecordEdit("cycleday", "c1")) }
        rule.waitForIdle()
        rule.onAllNodesWithTag("relacionado").assertCountEquals(0)
    }

    private fun androidx.compose.ui.test.SemanticsNodeInteraction.assertExistsAndReason() {
        assertExists()
        rule.onNode(androidx.compose.ui.test.hasText("Enlazado por ti", substring = true)).assertExists()
    }
}
