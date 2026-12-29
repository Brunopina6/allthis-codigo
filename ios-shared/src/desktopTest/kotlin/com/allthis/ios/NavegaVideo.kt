package com.allthis.ios

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo

// El camino de una persona por el editor de vídeo: cerrar el panel, volver a la fila de todo y entrar en el trozo o en el audio.

private val DEL_TROZO = setOf("recortar", "velocidad", "encuadre")

@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.irAlGrupo(g: String) {
    fun hay(t: String) = onAllNodesWithTag(t).fetchSemanticsNodes().isNotEmpty()
    fun pulsa(t: String) { val n = onNodeWithTag(t); if (t.startsWith("editor-grupo") && t != "editor-grupo-exportar") n.performScrollTo(); n.performClick(); waitForIdle() }
    if (g == "exportar") return pulsa("editor-grupo-exportar")
    if (hay("editor-listo")) pulsa("editor-listo")
    if (g == "montaje") { if (hay("video-dividir")) return; if (hay("editor-atras")) pulsa("editor-atras"); return pulsa("editor-grupo-montaje") }
    if (g == "audio") { if (hay("editor-atras")) pulsa("editor-atras"); return pulsa("editor-grupo-audio") }
    if (!hay("editor-grupo-$g")) { if (hay("editor-atras")) pulsa("editor-atras"); if (g in DEL_TROZO) pulsa("editor-grupo-montaje") else if (g == "sonido" || g == "musica" || g == "sitio") pulsa("editor-grupo-audio") }
    pulsa("editor-grupo-$g")
}

/** Dónde vive cada mando, para las pruebas que van directas a él. */
@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.acercaA(tag: String) {
    if (onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()) return
    val g = when {
        tag.startsWith("video-principio") || tag.startsWith("video-final") || tag == "video-trozo" -> "recortar"
        tag in setOf("video-dividir", "video-empezar", "video-acabar", "video-duplicar", "video-quitar", "video-anadir", "video-anadir-archivos") || tag.startsWith("video-mover-") || tag.startsWith("video-corte-") -> "montaje"
        tag == "video-anadir-musica" || tag == "musica-cambiar" || tag == "musica-quitar" || tag == "audio-dividir" || tag == "audio-duplicar" -> "audio"
        tag.startsWith("sitio-") -> "sitio"
        tag.startsWith("video-forma-") -> "formato"
        else -> return
    }
    if (onAllNodesWithTag("video-reproducir").fetchSemanticsNodes().isNotEmpty()) irAlGrupo(g)
}
