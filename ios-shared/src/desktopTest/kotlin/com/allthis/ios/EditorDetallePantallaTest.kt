package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toPixelMap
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
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.PhotoDetail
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
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Nitidez, ruido, viñeta y vista al 100 % en pantalla. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class EditorDetallePantallaTest {
    private val out = File("build/capturas-editor").apply { mkdirs() }
    private lateinit var p: PhotoProject

    /** El color dice el sitio: rojo a lo ancho y verde a lo alto. */
    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-detallep").toFile().path); PhotoEngine.failWith = null
        val im = BufferedImage(2550, 2550, BufferedImage.TYPE_INT_RGB); for (y in 0 until 2550) for (x in 0 until 2550) im.setRGB(x, y, ((x / 10) shl 16) or ((y / 10) shl 8) or if ((x / 40 + y / 40) % 2 == 0) 20 else 230)
        val f = File(AppDisk.temp(), "sitio.png"); ImageIO.write(im, "png", f); p = PhotoProjects.create(f.path.replace('\\', '/'), "Ficticia", 1000).getOrThrow()
    }

    private val h get() = PhotoProjects.load(p.id).project!!.history
    private val d get() = h.current.detail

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
    /** Qué punto de la foto (0–255 a lo ancho y a lo alto) se ve en el centro: la media de dos cuadros por dos, porque el JPEG tiñe los píxeles junto a un canto. */
    private fun SkikoComposeUiTest.centro(): Pair<Int, Int> { val m = onNodeWithTag("editor-vista-lupa").captureToImage().toPixelMap(); val x = m.width / 2 - 40; val y = m.height / 2 - 40; val c = (0 until 6400).map { m[x + it % 80, y + it / 80] }; return (c.map { it.red }.average() * 255 + 0.5).toInt() to (c.map { it.green }.average() * 255 + 0.5).toInt() }
    private fun SkikoComposeUiTest.hasta(que: String, ok: (Pair<Int, Int>) -> Boolean) = try { waitUntil(timeoutMillis = 15_000) { ok(centro()) } } catch (e: Throwable) { throw AssertionError("$que: se ve ${centro()}", e) }

    @Test fun cadaMandoEsUnPasoYSeDeshace() = en {
        toca("editor-efecto-detail"); pon("editor-nitidez", 0.6f); pon("editor-ruido", 0.3f); assertEquals(PhotoDetail(0.6f, 0.3f), d); assertEquals(3, h.states.size)
        toca("editor-efecto-vignette"); onNodeWithTag("editor-vineta-centro").assertIsNotEnabled(); pon("editor-vineta", -0.5f); onNodeWithTag("editor-vineta-centro").assertIsEnabled(); pon("editor-vineta-centro", 0.8f); pon("editor-vineta-suavidad", 0.1f)
        assertEquals(PhotoDetail(0.6f, 0.3f, -0.5f, 0.8f, 0.1f), d); toca("editor-vineta-quitar"); assertEquals(PhotoDetail(0.6f, 0.3f), d)
        onNodeWithTag("editor-deshacer").performClick(); waitForIdle(); assertEquals(0.8f, d.size); assertTrue(PhotoProjects.intact(p))
    }

    @Test fun alCienPorCienSeMueveConElDedoYSinEl() = en {
        toca("editor-efecto-detail"); toca("editor-lupa"); espera("editor-vista-lupa"); hasta("empieza en el centro") { (x, y) -> x in 124..131 && y in 124..131 }
        // Un píxel de la foto, un píxel de la pantalla: cada cuadro mide 40.
        val sitio = onNodeWithTag("editor-vista-lupa").fetchSemanticsNode().size; val m = onNodeWithTag("editor-vista-lupa").captureToImage().toPixelMap()
        val saltos = (1 until 240).filter { (m[it, 20].blue > 0.49f) != (m[it - 1, 20].blue > 0.49f) }; assertEquals(6, saltos.size, "$saltos"); assertTrue(saltos.zipWithNext().all { (a, b) -> b - a in 39..41 }, "$saltos")
        val pasos = h; onNodeWithTag("editor-vista-lupa").performTouchInput { swipe(center + Offset(60f, 60f), center + Offset(-60f, 60f), 200) }; waitForIdle()
        hasta("el dedo 120 a la izquierda enseña 120 más a la derecha") { (x, y) -> x in 135..142 && y in 124..131 }; assertEquals(pasos, h, "mirar no cambia la edición")
        val nodo = onNodeWithTag("editor-vista-lupa").fetchSemanticsNode().config; assertEquals(4, nodo[SemanticsActions.CustomActions].size); assertEquals("Foto editada al 100 %", nodo[SemanticsProperties.ContentDescription].single(), "el nombre y las acciones, en el mismo sitio")
        repeat(30) { runOnIdle { onNodeWithTag("editor-vista-lupa").fetchSemanticsNode().config[SemanticsActions.CustomActions].first { it.label == "Ver más abajo" }.action() }; waitForIdle() }
        hasta("abajo del todo, sin salirse") { (_, y) -> y in 254 - sitio.height / 20 - 3..255 - sitio.height / 20 + 3 }
        toca("editor-entera"); espera("editor-vista"); toca("editor-lupa"); espera("editor-vista-lupa"); toca("editor-efecto-filters"); espera("editor-vista"); assertTrue(onAllNodesWithTag("editor-vista-lupa").fetchSemanticsNodes().isEmpty(), "en otro sitio se ve la foto entera")
    }

    @Test fun siLaVistaAlCienFallaSeDice() = en { toca("editor-efecto-detail"); PhotoEngine.failWith = "Fallo de prueba"; toca("editor-lupa"); espera("editor-vista-error"); PhotoEngine.failWith = null; toca("editor-entera"); espera("editor-vista"); assertTrue(onAllNodesWithTag("editor-vista-error").fetchSemanticsNodes().isEmpty(), "el aviso se va con ella") }

    /** Dos arrastres seguidos, y uno con el dedo aún puesto, mientras las imágenes llegan tarde: ni cuentan dos veces ni saltan. */
    @Test fun arrastrarMientrasLlegaLaImagen() = en {
        toca("editor-efecto-detail"); toca("editor-lupa"); espera("editor-vista-lupa"); hasta("centro") { (x, _) -> x in 124..131 }
        PhotoEngine.wait = { Thread.sleep(300) }
        try {
            val v = onNodeWithTag("editor-vista-lupa"); repeat(2) { v.performTouchInput { swipe(center + Offset(60f, 0f), center + Offset(-60f, 0f), 100) } }; waitForIdle(); Thread.sleep(1500); hasta("dos veces 120") { (x, _) -> x in 144..152 }
            val de = centro().first; v.performTouchInput { down(center); moveBy(Offset(-40f, 0f)); moveBy(Offset(-40f, 0f)) }; waitForIdle(); Thread.sleep(1500); waitForIdle(); val puesto = centro().first; assertTrue(puesto - de in 4..9, "$de $puesto")
            v.performTouchInput { moveBy(Offset(-1f, 0f)); up() }; waitForIdle(); Thread.sleep(1000); waitForIdle(); assertTrue(centro().first - puesto in 0..1, "$puesto ${centro()}")
        } finally { PhotoEngine.wait = {} }
    }

    /** La vista al 100 % sigue a la edición: a un mando, a «Antes» y a deshacer. */
    @Test fun alCienPorCienSeVeLaEdicion() {
        PhotoProjects.save(p.copy(history = p.history.push(PhotoEdit(exposure = 0.6f)))).getOrThrow()
        en { toca("editor-efecto-detail"); toca("editor-lupa"); espera("editor-vista-lupa"); hasta("con luz") { (x, _) -> x > 170 }
            onNodeWithTag("editor-antes").performClick(); hasta("antes") { (x, _) -> x in 122..132 }; onNodeWithTag("editor-antes").performClick(); hasta("otra vez con luz") { (x, _) -> x > 170 }
            onNodeWithTag("editor-deshacer").performClick(); hasta("deshecho") { (x, _) -> x in 122..132 }
            fun verdes() = onNodeWithTag("editor-vista-lupa").captureToImage().toPixelMap().let { m -> List(6000) { i -> m[20 + i % 200, 20 + i / 200].green } }
            fun cambia(a: List<Float>) = verdes().zip(a) { x, y -> kotlin.math.abs(x - y) }.average()
            val a = verdes(); assertTrue(cambia(a) < 0.001); pon("editor-nitidez", 1f); waitUntil(timeoutMillis = 15_000) { cambia(a) > 0.003 } }
    }

    @Test fun todoSeAlcanza() { val mal = mutableListOf<String>()
        for ((w, alto) in listOf(320 to 568, 430 to 932)) for (l in listOf(1f, 1.5f, 2f)) en(w, alto, l) {
            for ((s, tags) in listOf("detail" to listOf("editor-lupa", "editor-entera", "editor-nitidez", "editor-ruido"), "vignette" to listOf("editor-vineta", "editor-vineta-centro", "editor-vineta-suavidad"), "filters" to listOf("editor-filtro-byn", "editor-intensidad"))) { toca("editor-efecto-$s")
                for (t in tags) { val b = lleva(t).fetchSemanticsNode(); val r = b.boundsInRoot; if (r.height < b.size.height - 1 || r.width < b.size.width - 1 || b.size.height < 44) mal += "$w letra $l $t: se ve $r de ${b.size}" } }
        }
        assertTrue(mal.isEmpty(), mal.joinToString("\n")) }

    @Test fun capturas() {
        fun SkikoComposeUiTest.foto(n: String) { waitForIdle(); File(out, "$n.png").writeBytes(Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        PhotoProjects.save(p.copy(history = p.history.push(PhotoEdit(detail = PhotoDetail(0.5f, 0.3f, -0.8f))))).getOrThrow()
        for ((w, alto) in listOf(320 to 568, 430 to 932)) for (l in listOf(1f, 2f)) en(w, alto, l, px = 2f) { val n = "${w}_letra${(l * 100).toInt()}"; toca("editor-efecto-vignette"); foto("vineta_$n"); toca("editor-efecto-detail"); foto("detalle_$n"); toca("editor-lupa"); espera("editor-vista-lupa"); foto("lupa_$n") }
        for (t in IosThemes.all) en(tema = t.key, px = 2f) { toca("editor-efecto-vignette"); foto("vineta_tema_${t.key}") }
    }
}
