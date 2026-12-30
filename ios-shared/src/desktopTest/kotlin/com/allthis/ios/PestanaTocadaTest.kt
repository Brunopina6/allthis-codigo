package com.allthis.ios

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.AllThisTheme
import com.allthis.ios.ui.ToolChips
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** Al tocar una pestaña con el dedo, la elegida se queda con su fondo: se encogía al pulsarla y al soltar salía sin él. */
@OptIn(ExperimentalTestApi::class)
class PestanaTocadaTest {
    @Test fun laPestanaTocadaSeQuedaConSuFondo() = runSkikoComposeUiTest(Size(400f, 120f), Density(1f)) {
        var chosen by mutableStateOf("a")
        setContent {
            AllThisTheme {
                Column(Modifier.fillMaxSize().background(AllThisColors.Background)) {
                    ToolChips(listOf("a", "b", "c"), chosen, { "Texto $it" }, { "t-$it" }, { chosen = it })
                }
            }
        }
        waitForIdle()
        fun fill(tag: String): Int {
            val box = onNodeWithTag("t-$tag").fetchSemanticsNode().boundsInRoot
            return captureToImage().asSkiaBitmap().getColor((box.left + 14).toInt(), box.center.y.toInt())
        }
        val on = fill("a")
        val off = fill("b")
        assertNotEquals("la elegida se distingue", on, off)
        onNodeWithTag("t-b").performTouchInput { down(center); advanceEventTime(200); up() }
        mainClock.advanceTimeBy(2000)
        waitForIdle()
        assertEquals("la tocada", on, fill("b"))
        assertEquals("la que deja de estarlo", off, fill("a"))
    }
}
