package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.semantics.SemanticsActions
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
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.PhotoEdit
import com.allthis.ios.data.PhotoEngine
import com.allthis.ios.data.FilterGroup
import com.allthis.ios.data.PhotoFilters
import com.allthis.ios.data.PhotoFrame
import com.allthis.ios.data.PhotoFx
import com.allthis.ios.data.PhotoOverlay
import com.allthis.ios.data.PhotoProject
import com.allthis.ios.data.PhotoProjects
import com.allthis.ios.data.Store
import com.allthis.ios.ui.IosThemes
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.Before
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Filtros por grupos, luces y texturas, grano y marcos en pantalla. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class EditorEfectosPantallaTest {
    private val out = File("build/capturas-efectos").apply { mkdirs() }
    private lateinit var p: PhotoProject

    /** El color dice el sitio: rojo a lo ancho y verde a lo alto. */
    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-efectosp").toFile().path); PhotoEngine.failWith = null
        val im = BufferedImage(2550, 2550, BufferedImage.TYPE_INT_RGB); for (y in 0 until 2550) for (x in 0 until 2550) im.setRGB(x, y, ((x / 10) shl 16) or ((y / 10) shl 8) or if ((x / 40 + y / 40) % 2 == 0) 20 else 230)
        val f = File(AppDisk.temp(), "sitio.png"); ImageIO.write(im, "png", f); p = PhotoProjects.create(f.path.replace('\\', '/'), "Ficticia", 1000).getOrThrow()
    }

    private val h get() = PhotoProjects.load(p.id).project!!.history
    private val d get() = h.current.fx

    private fun en(w: Int = 390, alto: Int = 844, letra: Float = 1f, tema: String = "sage", px: Float = 1f, block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) {
        val store = Store().apply { update { it.copy(themeKey = tema, animationsOn = false) } }
        setContent { EnHiloInterfaz { AllThisIosApp(store, Screen.PhotoProject(p.id)) } }
        espera("editor-vista"); irAFoto("efectos"); waitForIdle(); block()
    }
    private fun SkikoComposeUiTest.espera(tag: String) = waitUntil(timeoutMillis = 15_000) { onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    private fun SkikoComposeUiTest.lleva(tag: String): SemanticsNodeInteraction {
        val n = onNodeWithTag(tag).performScrollTo(); waitForIdle(); val panel = onNodeWithTag("editor-panel"); val caja = panel.fetchSemanticsNode().boundsInRoot; val s = n.fetchSemanticsNode(); val y = s.positionInRoot.y
        val by = if (y < caja.top) y - caja.top else maxOf(0f, minOf(y + s.size.height - caja.bottom, y - caja.top)); if (by != 0f) { panel.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, by) }; waitForIdle() }
        return n
    }
    private fun SkikoComposeUiTest.toca(tag: String) { if (tag.startsWith("editor-efecto-")) return irASeccion(tag); if (tag.startsWith("editor-grupo-")) return irAFoto(tag.removePrefix("editor-grupo-")); lleva(tag).performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.pon(tag: String, v: Float) { lleva(tag).performSemanticsAction(SemanticsActions.SetProgress) { it(v) }; waitForIdle() }

    @Test fun cadaEfectoEsUnPasoYSeDeshace() = en {
        toca("editor-efecto-overlay"); onNodeWithTag("editor-grano-tamano").assertIsNotEnabled(); assertTrue(onAllNodesWithTag("editor-luz-otra").fetchSemanticsNodes().isEmpty())
        toca("editor-luz-bokeh"); assertEquals(PhotoOverlay.BOKEH, d.overlay); assertEquals(2, h.states.size); val seed = d.seed
        pon("editor-luz-intensidad", 0.5f); assertEquals(0.5f, d.amount); toca("editor-luz-otra"); assertEquals(seed + 1, d.seed); assertEquals(4, h.states.size)
        pon("editor-grano", 0.6f); onNodeWithTag("editor-grano-tamano").assertIsEnabled(); pon("editor-grano-tamano", 0.9f); assertEquals(0.6f to 0.9f, d.grain to d.grainSize)
        toca("editor-efecto-frame"); assertTrue(onAllNodesWithTag("editor-marco-grosor").fetchSemanticsNodes().isEmpty(), "sin marco no hay grosor")
        toca("editor-marco-torn"); assertEquals(PhotoFrame.TORN, d.frame); pon("editor-marco-grosor", 0.7f); assertEquals(0.7f, d.frameSize); assertEquals(PhotoOverlay.BOKEH, d.overlay, "el marco no quita la luz")
        onNodeWithTag("editor-deshacer").performClick(); waitForIdle(); assertEquals(PhotoFrame.TORN, d.frame); assertTrue(d.frameSize != 0.7f)
        toca("editor-marco-ninguno"); assertEquals(null, d.frame); toca("editor-efecto-overlay"); toca("editor-luz-ninguna"); assertEquals(null, d.overlay); assertTrue(PhotoProjects.intact(p))
    }

    @Test fun losGruposSoloEnsenanSusFiltros() = en {
        toca("editor-efecto-filters"); val pasos = h.states.size
        for (g in FilterGroup.entries) { toca("editor-filtros-${g.name.lowercase()}"); for (f in PhotoFilters.all) assertEquals(f.group == g, onAllNodesWithTag("editor-filtro-${f.id}").fetchSemanticsNodes().isNotEmpty(), "${g.name} ${f.id}") }
        assertEquals(pasos, h.states.size, "mirar grupos no cambia la foto")
        val f = PhotoFilters.all.last { it.group == FilterGroup.entries.first() }; toca("editor-filtros-${FilterGroup.entries.first().name.lowercase()}"); toca("editor-filtro-${f.id}"); assertEquals(f.id, h.current.filter); pon("editor-intensidad", 0.4f); assertEquals(0.4f, h.current.amount)
    }

    @Test fun todoSeAlcanza() { val mal = mutableListOf<String>()
        PhotoProjects.save(p.copy(history = p.history.push(PhotoEdit(fx = PhotoFx(grain = 0.3f, overlay = PhotoOverlay.BOKEH).with(PhotoFrame.TORN))))).getOrThrow()
        for ((w, alto) in listOf(320 to 568, 430 to 932)) for (l in listOf(1f, 1.5f, 2f)) en(w, alto, l) {
            for ((s, tags) in listOf("overlay" to listOf("editor-luz-dots", "editor-luz-intensidad", "editor-luz-otra", "editor-grano", "editor-grano-tamano"), "frame" to listOf("editor-marco-torn", "editor-marco-wood", "editor-marco-grosor"), "filters" to listOf("editor-filtro-uva", "editor-filtros-todos", "editor-intensidad"))) { toca("editor-efecto-$s")
                for (t in tags) { val b = lleva(t).fetchSemanticsNode(); val r = b.boundsInRoot; if (r.height < b.size.height - 1 || r.width < b.size.width - 1 || b.size.height < 44) mal += "$w letra $l $t: se ve $r de ${b.size}" } }
        }
        assertTrue(mal.isEmpty(), mal.joinToString("\n")) }

    @Test fun capturas() {
        fun SkikoComposeUiTest.foto(n: String) { waitForIdle(); File(out, "$n.png").writeBytes(Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        PhotoProjects.save(p.copy(history = p.history.push(PhotoEdit(filter = "cine", amount = 1f, fx = PhotoFx(grain = 0.3f, overlay = PhotoOverlay.LEAK).with(PhotoFrame.TORN))))).getOrThrow()
        for ((w, alto) in listOf(320 to 568, 430 to 932)) for (l in listOf(1f, 2f)) en(w, alto, l, px = 2f) { val n = "${w}_letra${(l * 100).toInt()}"
            for (s in listOf("overlay" to "editor-luz-bokeh", "frame" to "editor-marco-torn", "frame" to "editor-marco-wood", "overlay" to "editor-luz-wall", "filters" to "editor-filtro-uva")) { toca("editor-efecto-${s.first}"); waitUntil(timeoutMillis = 15_000) { onAllNodesWithTag(s.second).fetchSemanticsNodes().isNotEmpty() }; if (s.second in setOf("editor-marco-wood", "editor-luz-wall")) toca(s.second); Thread.sleep(1500); foto("panel_${s.second.removePrefix("editor-")}_$n") } }
    }
}
