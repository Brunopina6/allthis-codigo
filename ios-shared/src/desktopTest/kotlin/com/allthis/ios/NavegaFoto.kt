package com.allthis.ios

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo

// El camino de una persona por el editor de foto: cerrar el panel, soltar la capa elegida y entrar en la herramienta por su nombre.

private fun SemanticsNodeInteractionsProvider.ve(g: String, espera: () -> Unit) {
    fun hay(t: String) = onAllNodesWithTag(t).fetchSemanticsNodes().isNotEmpty()
    fun pulsa(t: String, lejos: Boolean = false) { val n = onNodeWithTag(t); if (lejos) n.performScrollTo(); n.performClick(); espera() }
    if (g == "exportar") return pulsa("editor-grupo-exportar")
    if (hay("editor-listo")) pulsa("editor-listo")
    if (hay("editor-atras")) pulsa("editor-atras")
    // «Efectos» empezaba por los filtros, que ahora tienen su propio botón.
    val tag = "editor-grupo-" + when (g) { "efectos" -> "filtros"; "luces" -> "efectos"; else -> g }
    if (!hay(tag)) pulsa("editor-seccion-" + when (g) { "efectos", "filtros", "luces", "marcos" -> "look"; "fondo", "zonas", "clonar", "detalle" -> "retouch"; "editar", "color", "perspectiva" -> "adjust"; "capas" -> "layers"; else -> "elements" })
    pulsa(tag, lejos = true)
}

/** Las secciones de Efectos, cada una desde su herramienta. */
private fun SemanticsNodeInteractionsProvider.veSeccion(tag: String, espera: () -> Unit) {
    fun hay() = onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    if (!hay()) ve(when (tag.removePrefix("editor-efecto-")) { "overlay", "vignette" -> "luces"; "frame" -> "marcos"; "detail" -> "detalle"; else -> "filtros" }, espera)
    if (hay()) { onNodeWithTag(tag).performScrollTo().performClick(); espera() }
}

/** A la fila de capas, si no está ya a la vista. */
@OptIn(ExperimentalTestApi::class) internal fun ComposeUiTest.irACapas() { if (onAllNodesWithTag("editor-capas-fila").fetchSemanticsNodes().isEmpty()) { if (onAllNodesWithTag("editor-listo").fetchSemanticsNodes().isNotEmpty()) { onNodeWithTag("editor-listo").performClick(); waitForIdle() }; onNodeWithTag("editor-seccion-layers").performClick(); waitForIdle() } }
@OptIn(ExperimentalTestApi::class) internal fun ComposeUiTest.irAFoto(g: String) = ve(g) { waitForIdle() }
@OptIn(ExperimentalTestApi::class) internal fun ComposeUiTest.irASeccion(tag: String) = veSeccion(tag) { waitForIdle() }
internal fun ComposeTestRule.irAFoto(g: String) = ve(g) { waitForIdle() }
