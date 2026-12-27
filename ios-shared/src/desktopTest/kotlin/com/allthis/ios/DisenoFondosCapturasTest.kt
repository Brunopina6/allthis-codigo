package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.DesignProjects
import com.allthis.ios.data.ReadyBack
import com.allthis.ios.data.Store
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/** Capturas de los paneles de la entrega 4, con móvil pequeño y grande, letra normal y muy grande, y tema claro y oscuro. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class DisenoFondosCapturasTest {
    private val out = File("build/capturas-fondos").apply { mkdirs() }
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-fondoscap").toFile().path); AppDisk.fakeSpace = null }

    @Test fun capturas() {
        assumeTrue(System.getenv("SIN_CAPTURAS") == null)
        val p = DesignProjects.create("Prueba", 1000, 1000, 1000).getOrThrow().let { x -> x.copy(history = x.history.push(ReadyBack.all.first { it.id == "noche" }.on(DesignPage(1000, 1000)))).also { DesignProjects.save(it).getOrThrow() } }
        for ((w, alto) in listOf(320 to 568, 430 to 932)) for (l in listOf(1f, 2f)) for (tema in listOf("sage", OSCURO)) runSkikoComposeUiTest(Size(w * 2f, alto * 2f), Density(2f, l)) {
            val store = Store().apply { update { it.copy(themeKey = tema, animationsOn = false) } }; val n = "${w}_letra${(l * 100).toInt()}_$tema"
            fun foto(que: String) { waitForIdle(); File(out, "${que}_$n.png").writeBytes(Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
            setContent { EnHiloInterfaz { AllThisIosApp(store, Screen.Design(p.id)) } }
            espera("diseno-lienzo"); foto("anadir"); onNodeWithTag("editor-grupo-fondo").performClick(); foto("fondo")
            onNodeWithTag("diseno-motivo-otro").performScrollTo(); foto("motivo")
            onNodeWithTag("editor-grupo-anadir").performClick(); waitForIdle(); onNodeWithTag("diseno-textos").performScrollTo().performClick(); espera("textos-lista"); foto("textos")
        }
    }
    private fun SkikoComposeUiTest.espera(tag: String) = waitUntil(timeoutMillis = 15_000) { onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    private companion object { const val OSCURO = "neon" }
}
