package com.allthis.ios

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.allthis.core.common.modules.NodeIds
import com.allthis.ios.data.Store
import com.allthis.ios.data.setPinnedNode
import com.allthis.ios.ui.SpacesLayout
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Rediseño (orden 6 de Codex): «Mis espacios» con buscador, favoritos, vista elegible y letra grande. */
class MisEspaciosTest {
    @get:Rule val rule = createComposeRule()

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-espacios").toFile().path)
    }

    @Test fun columnasSegunLetra() {
        assertEquals(3, SpacesLayout.columns(3, 1f))
        assertEquals(2, SpacesLayout.columns(3, 1.3f))
        assertEquals(1, SpacesLayout.columns(3, 1.8f))
        assertEquals(1, SpacesLayout.columns(1, 1f))
        assertEquals(2, SpacesLayout.columns(2, 1.5f))
        assertEquals(3, SpacesLayout.columns(9, 1f))
        assertTrue(SpacesLayout.matches("Compras", "COMP"))
        assertTrue(SpacesLayout.matches("Garaje", ""))
        assertTrue(SpacesLayout.matches("A mi alrededor", "alrededor"))
        assertTrue(!SpacesLayout.matches("Compras", "zzz"))
    }

    @Test fun buscaYDiceSiNoHayNada() {
        rule.setContent { AllThisIosApp(Store(), Screen.AllAreas) }
        rule.onNodeWithTag("acceso-${NodeIds.AREA_SHOPPING}").assertExists()
        rule.onNodeWithTag("espacios-buscar").performTextInput("compr")
        rule.waitForIdle()
        rule.onNodeWithTag("acceso-${NodeIds.AREA_SHOPPING}").assertExists()
        rule.onNodeWithTag("acceso-${NodeIds.AREA_GARAGE}").assertDoesNotExist()
        rule.onNodeWithTag("espacios-buscar").performTextClearance()
        rule.onNodeWithTag("espacios-buscar").performTextInput("zzz")
        rule.onNodeWithTag("espacios-sin-resultados").assertExists()
    }

    @Test fun vistaEnListaSeGuardaYNoSeTocaElOrden() {
        val store = Store()
        val antes = store.data.value.tileOrder
        rule.setContent { AllThisIosApp(store, Screen.AllAreas) }
        rule.onNodeWithText("Lista").performClick()
        rule.waitForIdle()
        assertEquals(1, store.data.value.spacesColumns)
        assertEquals(1, Store().data.value.spacesColumns)
        assertEquals(antes, store.data.value.tileOrder, "cambiar la vista no reordena nada")
        rule.onNodeWithText("2 columnas").performClick()
        rule.waitForIdle()
        assertEquals(2, Store().data.value.spacesColumns)
    }

    @Test fun favoritosArribaYAbrenDirecto() {
        val store = Store()
        store.setPinnedNode("shopping.list", true)
        rule.setContent { AllThisIosApp(store, Screen.AllAreas) }
        rule.onNodeWithText("Favoritos").assertExists()
        rule.onNodeWithTag("acceso-shopping.list").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("espacios-buscar").assertDoesNotExist()
    }

    @Test fun editarLlevaAPersonalizar() {
        rule.setContent { AllThisIosApp(Store(), Screen.AllAreas) }
        rule.onNodeWithTag("espacios-editar").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("espacios-buscar").assertDoesNotExist()
    }

    @Test fun areaConUnSoloApartadoAbreDirecto() {
        fun tile(id: String) = com.allthis.core.common.modules.HomeTile(com.allthis.core.common.modules.NodeTree.byId(id)!!, emptyList(), pinned = false)
        kotlin.test.assertIsNot<Screen.Area>(com.allthis.ios.ui.spaceTarget(tile(NodeIds.AREA_TRAVEL)))
        kotlin.test.assertIsNot<Screen.Area>(com.allthis.ios.ui.spaceTarget(tile(NodeIds.AREA_AI)))
        assertEquals(Screen.Area(NodeIds.AREA_SHOPPING), com.allthis.ios.ui.spaceTarget(tile(NodeIds.AREA_SHOPPING)))
    }

    @Test fun herramientasSeBuscanPorFuncion() {
        rule.setContent { AllThisIosApp(Store(), Screen.Area(NodeIds.AREA_TOOLS)) }
        rule.onNodeWithTag("area-buscar").performTextInput("qr")
        rule.waitForIdle()
        rule.onNodeWithTag("apartado-tools.qr", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("area-buscar").performTextClearance()
        rule.onNodeWithTag("area-buscar").performTextInput("zzz")
        rule.onNodeWithTag("area-sin-resultados").assertExists()
    }

    @Test fun herramientasPorCategoriasPlegables() {
        rule.setContent { AllThisIosApp(Store(), Screen.Area(NodeIds.AREA_TOOLS)) }
        rule.onNodeWithTag("grupo-documentos").assertExists()
        rule.onNodeWithTag("apartado-tools.qr", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("grupo-documentos").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("apartado-tools.qr", useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithTag("grupo-documentos").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("apartado-tools.qr", useUnmergedTree = true).assertExists()
        // Todas las herramientas están en alguna categoría (ninguna se pierde al agrupar).
        val ids = com.allthis.ios.data.OwnNodes.children(NodeIds.AREA_TOOLS).map { it.id }
        assertEquals(ids.toSet(), com.allthis.ios.ui.ToolGroups.split(ids) { it }.flatMap { it.second }.toSet())
    }

    @Test fun areasCortasSinBuscador() {
        rule.setContent { AllThisIosApp(Store(), Screen.Area(NodeIds.AREA_SHOPPING)) }
        rule.onNodeWithTag("area-buscar").assertDoesNotExist()
    }

    @Test fun datosAnterioresSinVistaUsanTresColumnas() {
        val dir = File(System.getProperty("allthis.ios.dir")).apply { mkdirs() }
        File(dir, Store.FILE).writeText("""{"version":1,"themeKey":"sage","tileOrder":["area.garage"]}""")
        val d = Store().data.value
        assertEquals(3, d.spacesColumns)
        assertEquals(listOf("area.garage"), d.tileOrder)
    }
}
