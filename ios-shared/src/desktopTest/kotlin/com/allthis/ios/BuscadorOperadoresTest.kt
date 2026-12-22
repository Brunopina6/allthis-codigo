package com.allthis.ios

import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.allthis.ios.data.AppData
import com.allthis.ios.data.DataSearch
import com.allthis.ios.data.DocItem
import com.allthis.ios.data.Movement
import com.allthis.ios.data.Note
import com.allthis.ios.data.Rec
import com.allthis.ios.data.SavedQueries
import com.allthis.ios.data.SearchQuery
import com.allthis.ios.data.Store
import com.allthis.ios.ui.SearchMemory
import kotlinx.serialization.json.Json
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Operadores, «explicar búsqueda» y búsquedas guardadas del buscador universal (plan del 22-dic). */
class BuscadorOperadoresTest {
    @get:Rule val rule = createComposeRule()

    private val datos = AppData(
        notes = listOf(
            Note("n1", "Factura de la luz", "Iberdrola diciembre, contrato nuevo", createdAt = 1, updatedAt = 1),
            Note("n2", "Factura del agua", "Amvisa, sin contrato", createdAt = 1, updatedAt = 1),
            Note("n3", "Coca-Cola", "Lista de la compra", createdAt = 1, updatedAt = 1),
        ),
        docs = listOf(DocItem("d1", "Contrato de la luz", "c.pdf", "docs/c.pdf", ocr = "Potencia contratada 4,6 kW. Precio fijo.")),
        movements = listOf(
            Movement("m1", 4500, false, "Luz", note = "Factura luz", date = "2026-11-28", createdAt = 1),
            Movement("m2", 5100, false, "Luz", note = "Factura luz", date = "2026-12-28", createdAt = 1),
        ),
        records = listOf(Rec("r1", "inventory", "Lámpara de luz")),
    )

    private fun ids(q: String, group: String? = null) = DataSearch.search(datos, q, max = 50, group = group, requireAll = true).map { it.id }.toSet()

    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-ops").toFile().path)
        SearchMemory.clear()
    }

    @Test fun analizaLosOperadores() {
        val q = SearchQuery.parse("factura \"precio fijo\" -agua luz OR gas tipo:documentos desde:1/12/2026 hasta:2026-12-31 Coca-Cola")
        assertEquals("factura Coca-Cola", q.plain)
        assertEquals(listOf("precio fijo"), q.phrases)
        assertEquals(listOf("agua"), q.excluded)
        assertEquals(listOf(listOf("luz", "gas")), q.anyOf)
        assertEquals("Documentos", q.group)
        assertEquals("2026-12-01", q.from); assertEquals("2026-12-31", q.to)
        assertTrue(SearchQuery.parse("tipo:nada desde:31/02/x").unknown.size == 2)
        // Sin operadores, nada cambia (y no hay explicación).
        assertTrue(!SearchQuery.parse("factura luz 15/7").hasOperators)
        assertNull(SearchQuery.explain("factura luz"))
        assertEquals("Busca documentos, con la frase exacta «precio fijo", SearchQuery.explain("\"precio fijo\" tipo:documentos")!!.substringBefore("».") )
        assertTrue("No se entiende: tipo:nada" in SearchQuery.explain("luz tipo:nada")!!)
    }

    @Test fun losOperadoresFiltran() {
        assertEquals(setOf("n1", "d1", "m1", "m2", "r1"), ids("luz"), "sin operadores, como siempre")
        assertEquals(setOf("n1", "m1", "m2"), ids("factura -agua"))
        assertEquals(setOf("d1"), ids("\"precio fijo\""))
        assertEquals(setOf("d1"), ids("luz tipo:documentos"))
        assertEquals(setOf("m2"), ids("factura desde:2026-12-01"))
        assertEquals(setOf("m1"), ids("factura tipo:finanzas hasta:30/11/2026"))
        assertEquals(setOf("n1", "n2"), ids("iberdrola OR amvisa"))
        // «Coca-Cola» se busca entera, no excluye «cola».
        assertEquals(setOf("n3"), ids("Coca-Cola"))
        // tipo: y el filtro de la pantalla en otra sección: nada (no se mezcla).
        assertTrue(ids("luz tipo:documentos", group = "Notas").isEmpty())
        // Solo operadores, sin palabras: todo lo que los cumple.
        assertEquals(setOf("m1", "m2"), ids("tipo:finanzas"))
    }

    @Test fun guardadasSinRepetirConTopeYEnLaCopia() {
        var l = SavedQueries.add(emptyList(), "", "luz tipo:documentos", 1)
        l = SavedQueries.add(l, "Contratos", "luz tipo:documentos", 2)
        assertEquals(1, l.size); assertEquals("Contratos", l.single().name)
        assertEquals(l, SavedQueries.add(l, "x", "   ", 3))
        repeat(30) { l = SavedQueries.add(l, "", "q$it", it.toLong()) }
        assertEquals(SavedQueries.MAX, l.size)
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val d = datos.copy(savedQueries = l)
        assertEquals(l, json.decodeFromString(AppData.serializer(), json.encodeToString(AppData.serializer(), d)).savedQueries)
    }

    @Test fun pantallaExplicaGuardaYRepite() {
        val store = Store()
        store.update { datos }
        rule.setContent { AllThisIosApp(store, Screen.Search) }
        rule.onNodeWithTag("buscar-todo").performTextInput("factura -agua")
        rule.waitForIdle()
        rule.onNodeWithTag("buscar-explicacion").assertTextContains("sin «agua»", substring = true)
        assertEquals(3, rule.onAllNodesWithTag("resultado").fetchSemanticsNodes().size)
        rule.onNodeWithTag("buscar-guardar").performClick(); rule.waitForIdle()
        assertEquals(listOf("factura -agua"), store.data.value.savedQueries.map { it.query })
        rule.onNodeWithTag("buscar-guardar").assertTextContains("Búsqueda guardada")
        SearchMemory.query = ""; rule.waitForIdle()
        rule.onNodeWithTag("guardada-0").performClick(); rule.waitForIdle()
        assertEquals("factura -agua", SearchMemory.query)
        assertEquals(3, rule.onAllNodesWithTag("resultado").fetchSemanticsNodes().size)
        SearchMemory.query = ""; rule.waitForIdle()
        rule.onNodeWithTag("quitar-guardada-0").performClick(); rule.waitForIdle()
        assertTrue(store.data.value.savedQueries.isEmpty())
    }
}
