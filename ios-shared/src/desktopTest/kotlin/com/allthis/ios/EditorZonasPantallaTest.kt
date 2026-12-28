package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.test.click
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.PhotoZone
import com.allthis.ios.data.ZoneKind
import com.allthis.ios.data.ZoneView
import com.allthis.ios.data.PhotoEdit
import com.allthis.ios.data.PhotoEngine
import com.allthis.ios.data.PhotoProject
import com.allthis.ios.data.PhotoProjects
import com.allthis.ios.data.Store
import com.allthis.ios.ui.IosThemes
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Ajustes por zonas en pantalla: con los dedos, con el panel y a 320 y 430. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class EditorZonasPantallaTest {
    private val out = File("build/capturas-editor").apply { mkdirs() }
    private lateinit var p: PhotoProject

    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-zonasp").toFile().path); PhotoEngine.failWith = null; p = PhotoProjects.create(FotoFicticia.archivo(800, 600), "Ficticia", 1000).getOrThrow() }

    private val h get() = PhotoProjects.load(p.id).project!!.history
    private val zonas get() = h.current.zones
    private fun guarda(e: PhotoEdit) { p = p.copy(history = p.history.push(e)); PhotoProjects.save(p).getOrThrow() }

    private fun en(w: Int = 390, alto: Int = 844, letra: Float = 1f, tema: String = "sage", px: Float = 1f, block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) {
        val store = Store().apply { update { it.copy(themeKey = tema, animationsOn = false) } }
        setContent { EnHiloInterfaz { AllThisIosApp(store, Screen.PhotoProject(p.id)) } }
        espera("editor-vista"); irAFoto("zonas"); waitForIdle(); block()
    }
    private fun SkikoComposeUiTest.espera(tag: String) = waitUntil(timeoutMillis = 15_000) { onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    private fun SkikoComposeUiTest.lleva(tag: String): SemanticsNodeInteraction {
        val n = onNodeWithTag(tag).performScrollTo(); waitForIdle(); val panel = onNodeWithTag("editor-panel"); val caja = panel.fetchSemanticsNode().boundsInRoot; val s = n.fetchSemanticsNode(); val y = s.positionInRoot.y
        val by = if (y < caja.top) y - caja.top else maxOf(0f, minOf(y + s.size.height - caja.bottom, y - caja.top)); if (by != 0f) { panel.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, by) }; waitForIdle() }
        return n
    }
    private fun SkikoComposeUiTest.toca(tag: String) { if (tag.startsWith("editor-efecto-")) return irASeccion(tag); if (tag.startsWith("editor-grupo-")) return irAFoto(tag.removePrefix("editor-grupo-")); lleva(tag).performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.pon(tag: String, v: Float) { lleva(tag).performSemanticsAction(SemanticsActions.SetProgress) { it(v) }; waitForIdle() }
    private fun SkikoComposeUiTest.hay(tag: String) = onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    /** Arrastra desde un punto de la foto (en partes) lo que se diga (en partes). */
    private fun SkikoComposeUiTest.arrastra(x: Float, y: Float, dx: Float, dy: Float) { onNodeWithTag("editor-zonas-dibujo").performTouchInput { val a = Offset(x * width, y * height); down(a); repeat(10) { moveBy(Offset(dx * width / 10, dy * height / 10)) }; up() }; waitForIdle() }
    private fun cerca(a: Float, b: Float, m: Float = 0.02f) = assertEquals(b, a, m)

    @Test fun ponerMoverYQuitar() = en {
        espera("editor-zona-vacio"); toca("editor-zona-nueva-oval"); assertEquals(1, zonas.size); assertEquals(0.5f, zonas[0].exposure); cerca(zonas[0].x, 0.5f)
        arrastra(0.5f, 0.5f, -0.25f, 0.2f); cerca(zonas[0].x, 0.25f, 0.04f); cerca(zonas[0].y, 0.7f, 0.04f); assertEquals(3, h.states.size, "un arrastre es un paso")
        toca("editor-zona-nueva-fade"); assertEquals(ZoneKind.FADE, zonas[1].kind); pon("editor-zona-light", -1f); assertEquals(-1f, zonas[1].exposure); assertEquals(0.5f, zonas[0].exposure)
        // Un toque en el centro de la otra la elige y no la mueve; arrastrar lejos de los centros mueve la elegida.
        val antes = h; onNodeWithTag("editor-zonas-dibujo").performTouchInput { click(Offset(zonas[0].x * width, zonas[0].y * height)) }; waitForIdle(); assertEquals(antes, h); assertEquals(true, onNodeWithTag("editor-zona-0").fetchSemanticsNode().config[SemanticsProperties.Selected])
        arrastra(0.9f, 0.9f, -0.1f, -0.1f); assertEquals(antes.current.zones[1], zonas[1]); cerca(zonas[0].x, antes.current.zones[0].x - 0.1f, 0.03f)
        toca("editor-zona-invertir"); assertTrue(zonas[0].invert); toca("editor-zona-duplicar"); assertEquals(3, zonas.size); assertEquals(zonas[0].copy(x = 0f, y = 0f), zonas[2].copy(x = 0f, y = 0f)); assertTrue(zonas[0].x != zonas[2].x)
        toca("editor-zona-quitar"); toca("editor-zona-1"); toca("editor-zona-quitar"); toca("editor-zona-quitar"); assertTrue(zonas.isEmpty()); espera("editor-zona-vacio"); onNodeWithTag("editor-deshacer").performClick(); waitForIdle(); assertEquals(1, zonas.size); assertTrue(PhotoProjects.intact(p))
    }

    @Test fun conDosDedosYConLosMandos() = en {
        toca("editor-zona-nueva-oval"); val z = zonas[0]
        onNodeWithTag("editor-zonas-dibujo").performTouchInput { pinch(center + Offset(-30f, 0f), center + Offset(-60f, 0f), center + Offset(30f, 0f), center + Offset(60f, 0f), 200) }; waitForIdle(); assertTrue(zonas[0].w > z.w * 1.5f, "$z ${zonas[0]}"); cerca(zonas[0].w / zonas[0].h, 1f); cerca(zonas[0].x, z.x, 0.03f); assertEquals(3, h.states.size)
        pon("editor-zona-ancho", 0.4f); pon("editor-zona-alto", 0.1f); pon("editor-zona-suave", 0.9f); pon("editor-zona-giro", 30f); pon("editor-zona-x", 0.3f); toca("editor-zona-y-mas"); pon("editor-zona-highlights", -0.4f); pon("editor-zona-shadows", 0.4f); pon("editor-zona-contrast", 0.2f); pon("editor-zona-color", -0.6f); pon("editor-zona-warmth", 0.7f)
        val f = zonas[0]; assertEquals(PhotoZone(w = 0.4f, h = 0.1f, soft = 0.9f, angle = 30f, x = 0.3f, y = f.y, exposure = 0.5f, highlights = -0.4f, shadows = 0.4f, contrast = 0.2f, saturation = -0.6f, warmth = 0.7f), f); toca("editor-zona-warmth-quitar"); assertEquals(0f, zonas[0].warmth)
    }

    @Test fun enLaFotoGiradaElDedoMandaYAntesLasEsconde() { guarda(PhotoEdit(turns = 1, flip = true, aspect = "1:1", zoom = 1.5f))
        en { toca("editor-zona-nueva-oval"); arrastra(0.5f, 0.5f, 0.2f, -0.1f); val (x, y) = ZoneView(800, 600, h.current).toView(zonas[0].x, zonas[0].y); cerca(x, 0.7f, 0.05f); cerca(y, 0.4f, 0.05f)
            onNodeWithTag("editor-antes").performClick(); waitForIdle(); assertTrue(!hay("editor-zonas-dibujo")); onNodeWithTag("editor-antes").performClick(); waitForIdle(); assertTrue(hay("editor-zonas-dibujo")); irAFoto("color"); waitForIdle(); assertTrue(!hay("editor-zonas-dibujo")) }
    }

    @Test fun losMandosConLaFotoGirada() { guarda(PhotoEdit(turns = 1))
        en { toca("editor-zona-nueva-fade"); assertEquals("0°", lleva("editor-zona-giro-valor").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()); onNodeWithTag("editor-zona-giro-quitar").assertIsNotEnabled()
            val v = ZoneView(800, 600, h.current); val a = v.toView(zonas[0].x, zonas[0].y); toca("editor-zona-x-mas"); val b = v.toView(zonas[0].x, zonas[0].y); assertTrue(b.first > a.first + 0.005f, "$a $b"); cerca(b.second, a.second, 0.001f)
            pon("editor-zona-giro", -178f); toca("editor-zona-giro-menos"); assertEquals("−179°", lleva("editor-zona-giro-valor").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()); lleva("editor-zona-giro-menos"); assertEquals("No disponible", onNodeWithTag("editor-zona-giro-menos").fetchSemanticsNode().config[SemanticsProperties.StateDescription])
            val lado = zonas[0].invert; onNodeWithTag("editor-zona-invertir").fetchSemanticsNode().config.let { c -> assertTrue("Cambiar de lado" in "$c", "$c") }; toca("editor-zona-invertir"); assertEquals(!lado, zonas[0].invert) }
    }

    @Test fun deshacerNoCambiaDeZonaYElDedoPuestoNoSePierde() { val l = listOf(0.2f, 0.5f, 0.8f).map { PhotoZone(x = it, y = 0.3f, exposure = 0.3f) }; guarda(PhotoEdit(zones = l))
        en { toca("editor-zona-0"); toca("editor-zona-quitar"); toca("editor-zona-1"); onNodeWithTag("editor-deshacer").performClick(); waitForIdle(); assertEquals(3, zonas.size); assertEquals(true, onNodeWithTag("editor-zona-2").fetchSemanticsNode().config[SemanticsProperties.Selected])
            // Con el dedo aún en la foto se pasa a otro grupo: lo que se ve es lo que se guarda.
            val antes = h.states.size; onNodeWithTag("editor-zonas-dibujo").performTouchInput { down(center); repeat(5) { moveBy(Offset(0f, height * 0.06f)) } }; waitForIdle(); onNodeWithTag("editor-grupo-exportar").performSemanticsAction(SemanticsActions.OnClick) { it() }; waitForIdle()
            cerca(zonas[2].y, 0.6f, 0.04f); assertTrue(h.states.size <= antes + 1) }
    }

    @Test fun conDosIgualesSigueLaElegida() = en { toca("editor-zona-nueva-oval"); toca("editor-zona-nueva-oval"); assertEquals(zonas[0], zonas[1]); arrastra(0.5f, 0.5f, 0.2f, 0.2f); val fin = zonas
        val cual = zonas.indexOfFirst { it.x > 0.6f }; onNodeWithTag("editor-deshacer").performClick(); waitForIdle(); onNodeWithTag("editor-rehacer").performClick(); waitForIdle(); assertEquals(fin, zonas); assertEquals(1, cual); assertEquals(true, onNodeWithTag("editor-zona-1").fetchSemanticsNode().config[SemanticsProperties.Selected])
    }

    @Test fun elTopeSeDice() { guarda(PhotoEdit(zones = List(PhotoZone.LIMIT) { PhotoZone(x = 0.1f * (it + 1), exposure = 0.2f) })); en { espera("editor-zona-tope"); onNodeWithTag("editor-zona-nueva-oval").assertIsNotEnabled(); onNodeWithTag("editor-zona-duplicar").assertIsNotEnabled(); toca("editor-zona-quitar"); assertEquals(PhotoZone.LIMIT - 1, zonas.size); onNodeWithTag("editor-zona-nueva-oval").assertIsEnabled() } }

    @Test fun cabeYSeCaptura() {
        guarda(PhotoEdit(zones = listOf(PhotoZone(x = 0.35f, y = 0.45f, w = 0.22f, h = 0.14f, angle = 20f, exposure = 0.9f), PhotoZone(ZoneKind.FADE, y = 0.75f, w = 0.12f, angle = 180f, exposure = -1f)))); val mal = mutableListOf<String>()
        fun SkikoComposeUiTest.foto(n: String) { waitForIdle(); Thread.sleep(400); waitForIdle(); File(out, "$n.png").writeBytes(Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        for ((w, a) in listOf(320 to 568, 430 to 932)) for (l in listOf(1f, 1.5f, 2f)) en(w, a, l, px = 2f) { val n = "${w}_letra${(l * 100).toInt()}"; foto("zonas_$n")
            for (t in listOf("nueva-oval", "nueva-fade", "0", "invertir", "duplicar", "quitar")) { val b = lleva("editor-zona-$t").fetchSemanticsNode(); val r = b.boundsInRoot; if (r.height < 88 || r.width < b.size.width - 1 && t != "0") mal += "$n $t: $r de ${b.size}" }
            toca("editor-zona-1"); lleva("editor-zona-giro"); foto("zonas_abajo_$n") }
        for (t in IosThemes.all) en(tema = t.key, px = 2f) { foto("zonas_tema_${t.key}") }
        assertTrue(mal.isEmpty(), mal.joinToString("\n"))
    }
}
