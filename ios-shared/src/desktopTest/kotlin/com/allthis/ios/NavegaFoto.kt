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
    pulsa("editor-grupo-" + when (g) { "efectos" -> "filtros"; "luces" -> "efectos"; else -> g }, lejos = true)
}

/** Las secciones de Efectos, cada una desde su herramienta. */
private fun SemanticsNodeInteractionsProvider.veSeccion(tag: String, espera: () -> Unit) {
    fun hay() = onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    if (!hay()) ve(when (tag.removePrefix("editor-efecto-")) { "overlay", "vignette" -> "luces"; "frame" -> "marcos"; "detail" -> "detalle"; else -> "filtros" }, espera)
    if (hay()) { onNodeWithTag(tag).performScrollTo().performClick(); espera() }
}

@OptIn(ExperimentalTestApi::class) internal fun ComposeUiTest.irAFoto(g: String) = ve(g) { waitForIdle() }
@OptIn(ExperimentalTestApi::class) internal fun ComposeUiTest.irASeccion(tag: String) = veSeccion(tag) { waitForIdle() }
internal fun ComposeTestRule.irAFoto(g: String) = ve(g) { waitForIdle() }
