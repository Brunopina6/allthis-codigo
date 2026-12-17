package com.allthis.ios

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.allthis.ios.ui.IosThemes
import kotlin.test.fail

/** Mueve el carrusel de temas de Ajustes con sus flechas (como VoiceOver) hasta [nombre] y, si se pide, lo aplica. */
object TemaEnCarrusel {
    fun visto(rule: ComposeContentTestRule): String =
        rule.onNodeWithTag("tema-visto").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString("") { it.text }

    fun ir(rule: ComposeContentTestRule, nombre: String) {
        val destino = IosThemes.all.indexOfFirst { it.name == nombre }.also { if (it < 0) fail("No hay un tema llamado $nombre") }
        repeat(IosThemes.all.size + 1) {
            rule.waitForIdle()
            val ahora = IosThemes.all.indexOfFirst { it.name == visto(rule) }
            if (ahora == destino) return
            rule.onNodeWithTag(if (ahora < destino) "tema-siguiente" else "tema-anterior").performClick()
        }
        fail("El carrusel no llegó a $nombre (se ve ${visto(rule)})")
    }

    fun aplicar(rule: ComposeContentTestRule, nombre: String) {
        ir(rule, nombre)
        rule.onNodeWithTag("tema-aplicar").performClick()
        rule.waitForIdle()
    }
}
