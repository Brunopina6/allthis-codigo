package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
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
import com.allthis.ios.data.BandShift
import com.allthis.ios.data.CurvePoint
import com.allthis.ios.data.CurveStart
import com.allthis.ios.data.HueBand
import com.allthis.ios.data.PhotoEdit
import com.allthis.ios.data.PhotoEngine
import com.allthis.ios.data.PhotoProject
import com.allthis.ios.data.PhotoProjects
import com.allthis.ios.data.PhotoTone
import com.allthis.ios.data.Store
import com.allthis.ios.data.ToneTint
import com.allthis.ios.ui.IosThemes
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Color avanzado en pantalla: cada mando llega al proyecto, un gesto es un paso y todo se alcanza con pantalla pequeña y letra grande. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class EditorColorPantallaTest {
    private val out = File("build/capturas-editor").apply { mkdirs() }
    private lateinit var p: PhotoProject

    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-color").toFile().path); PhotoEngine.failWith = null
        p = PhotoProjects.create(FotoFicticia.archivo(), "Playa ficticia", 1000).getOrThrow()
    }

    private val h get() = PhotoProjects.load(p.id).project!!.history
    private val tono get() = h.current.tone

    private fun en(w: Int = 390, alto: Int = 844, letra: Float = 1f, tema: String = "sage", px: Float = 1f, block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) {
        val store = Store().apply { update { it.copy(themeKey = tema, animationsOn = false) } }
        setContent { EnHiloInterfaz { AllThisIosApp(store, Screen.PhotoProject(p.id)) } }
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithTag("editor-vista").fetchSemanticsNodes().isNotEmpty() }
        irAFoto("color"); waitForIdle(); block()
    }
    /** `performScrollTo` solo mueve la fila de fichas: después hay que mover el panel, como hace el dedo. */
    private fun SkikoComposeUiTest.lleva(tag: String): SemanticsNodeInteraction {
        val n = onNodeWithTag(tag); if (tag.startsWith("editor-grupo")) return n
        n.performScrollTo(); waitForIdle(); val panel = onNodeWithTag("editor-panel"); val caja = panel.fetchSemanticsNode().boundsInRoot; val s = n.fetchSemanticsNode(); val y = s.positionInRoot.y
        val d = if (y < caja.top) y - caja.top else maxOf(0f, minOf(y + s.size.height - caja.bottom, y - caja.top)); if (d != 0f) { panel.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, d) }; waitForIdle() }
        return n
    }
    private fun SkikoComposeUiTest.toca(tag: String) { if (tag.startsWith("editor-efecto-")) return irASeccion(tag); if (tag.startsWith("editor-grupo-")) return irAFoto(tag.removePrefix("editor-grupo-")); lleva(tag).performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.pon(tag: String, v: Float) { lleva(tag).performSemanticsAction(SemanticsActions.SetProgress) { it(v) }; waitForIdle() }
    private fun SkikoComposeUiTest.foto(nombre: String) { waitForIdle(); File(out, "$nombre.png").writeBytes(Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }

    @Test fun cadaMandoLlegaAlProyectoYSeDeshace() = en {
        val mandos = listOf<Pair<String, (PhotoEdit) -> Float>>("highlights" to { it.tone.highlights }, "shadows" to { it.tone.shadows }, "whites" to { it.tone.whites }, "blacks" to { it.tone.blacks }, "vibrance" to { it.tone.vibrance }, "tint" to { it.tone.tint }, "exposure" to { it.exposure }, "warmth" to { it.warmth })
        for ((t, lee) in mandos) { val antes = h.states.size; toca("editor-$t"); pon("editor-color", 0.5f); assertEquals(0.5f, lee(h.current), 0.001f, t); assertEquals(antes + 1, h.states.size, t) }
        onNodeWithTag("editor-highlights").assertTextContains("Altas luces +50")
        val todo = h.current; onNodeWithTag("editor-deshacer").performClick(); waitForIdle(); assertEquals(0f, h.current.warmth); onNodeWithTag("editor-rehacer").performClick(); waitForIdle(); assertEquals(todo, h.current)
        toca("editor-restablecer-color"); assertTrue(h.current.isOriginal); onNodeWithTag("editor-restablecer-color").assertIsNotEnabled()
        onNodeWithTag("editor-deshacer").performClick(); waitForIdle(); assertEquals(todo, h.current)
    }

    @Test fun laCurvaConElDedo() = en {
        toca("editor-color-curves"); lleva("editor-curva")
        // Un toque justo encima de la recta deja el punto puesto y elegido, aunque la foto aún no cambie.
        onNodeWithTag("editor-curva").performTouchInput { click(center) }; waitForIdle()
        assertEquals(3, tono.curve.size, "${tono.curve}"); assertEquals(0.5f, tono.curve[1].x, 0.02f); onNodeWithTag("editor-punto-1").assertIsSelected()
        // Arrastrarlo es un solo paso, y se mueve lo que se mueve el dedo.
        val pasos = h.states.size; val de = tono.curve[1]
        onNodeWithTag("editor-curva").performTouchInput { swipe(center + Offset(8f, 8f), center + Offset(8f, 8f - (height - 28f) * 0.25f), 200) }; waitForIdle()
        assertEquals(pasos + 1, h.states.size, "un gesto, un paso"); assertEquals(3, tono.curve.size); assertEquals(de.x, tono.curve[1].x, 0.01f); assertEquals(de.y + 0.25f, tono.curve[1].y, 0.02f)
        // Pasar por la recta a mitad del arrastre no lo borra.
        onNodeWithTag("editor-curva").performTouchInput { val a = Offset(14 + tono.curve[1].x * (width - 28), 14 + (1 - tono.curve[1].y) * (height - 28)); swipe(a, a + Offset(0f, (height - 28f) * 0.5f), 400) }; waitForIdle()
        assertEquals(3, tono.curve.size); assertEquals(0.25f, tono.curve[1].y, 0.03f)
        // El extremo sube y baja, pero no se va de su sitio.
        onNodeWithTag("editor-curva").performTouchInput { swipe(Offset(14f, height - 14f), Offset(60f, height * 0.6f), 200) }; waitForIdle()
        assertEquals(0f, tono.curve[0].x); assertTrue(tono.curve[0].y > 0.2f, "${tono.curve[0]}")
        // Arrastrar lejos de los puntos mueve el panel, no la curva.
        val igual = h; val y = arriba(); onNodeWithTag("editor-curva").performTouchInput { swipe(Offset(width * 0.75f, height * 0.9f), Offset(width * 0.75f, height * 0.2f), 200) }; waitForIdle(); assertEquals(igual, h); assertTrue(arriba() < y - 40, "el panel se mueve: de $y a ${arriba()}")
    }
    private fun SkikoComposeUiTest.arriba() = onNodeWithTag("editor-curva").fetchSemanticsNode().positionInRoot.y
    private fun TouchInjectionScope.punto(c: CurvePoint) = Offset(14 + c.x * (width - 28), 14 + (1 - c.y) * (height - 28))

    /** Elegir un punto con un dedo que tiembla no lo mueve ni gasta un paso. */
    @Test fun tocarUnPuntoSoloLoElige() = en {
        toca("editor-color-curves"); toca("editor-curva-lista-strong"); lleva("editor-curva"); val antes = h; val c = tono.curve[1]
        onNodeWithTag("editor-curva").performTouchInput { down(punto(c)); moveBy(Offset(0f, 2f)); up() }; waitForIdle()
        assertEquals(antes, h); onNodeWithTag("editor-punto-1").assertIsSelected()
    }

    /** Con el panel bajado del todo, coger un extremo no mueve la curva debajo del dedo. */
    @Test fun cogerUnExtremoConElPanelAbajoNoDaUnSalto() = en {
        toca("editor-color-curves"); toca("editor-punto-anadir"); toca("editor-punto-1"); onNodeWithTag("editor-panel").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 2000f) }; waitForIdle()
        val y = arriba(); val alto = onNodeWithTag("editor-curva").fetchSemanticsNode().size.height
        onNodeWithTag("editor-curva").performTouchInput { down(punto(CurvePoint(0f, 0f))) }; waitForIdle(); assertEquals(y, arriba(), 1f)
        onNodeWithTag("editor-curva").performTouchInput { moveBy(Offset(0f, -8f)); up() }; waitForIdle(); assertEquals(8f / (alto - 28), tono.curve[0].y, 0.01f)
    }

    @Test fun otroDedoNoSeLlevaElPunto() = en {
        toca("editor-color-curves"); toca("editor-punto-anadir"); lleva("editor-curva"); val c = tono.curve[1]
        onNodeWithTag("editor-curva").performTouchInput { down(0, punto(c)); down(1, punto(CurvePoint(0.85f, 0.95f))); moveBy(0, Offset(0f, -10f)); up(0); moveBy(1, Offset(3f, 3f)); up(1) }; waitForIdle()
        assertEquals(3, tono.curve.size); assertEquals(0.5f, tono.curve[1].x, 0.01f); assertTrue(tono.curve[1].y in 0.52f..0.62f, "${tono.curve}")
    }

    /** Deshacer o cambiar de canal a mitad del arrastre lo corta: no acaba moviendo otro punto. */
    @Test fun cambiarLaCurvaCortaElArrastre() = en {
        toca("editor-color-curves"); toca("editor-punto-anadir"); lleva("editor-curva")
        fun coge() = onNodeWithTag("editor-curva").performTouchInput { down(punto(CurvePoint(0.5f, 0.5f))) }.also { waitForIdle() }
        fun sigue() = onNodeWithTag("editor-curva").performTouchInput { moveBy(Offset(0f, 40f)); moveBy(Offset(0f, 5f)); up() }.also { waitForIdle() }
        coge(); onNodeWithTag("editor-curva-red").performSemanticsAction(SemanticsActions.OnClick) { it() }; waitForIdle(); sigue()
        assertTrue(tono.red.isEmpty(), "${tono.red}"); assertEquals(CurvePoint(0.5f, 0.5f), tono.curve[1])
        toca("editor-curva-all"); lleva("editor-curva"); coge(); onNodeWithTag("editor-deshacer").performSemanticsAction(SemanticsActions.OnClick) { it() }; waitForIdle(); sigue()
        assertTrue(h.current.isOriginal, "${tono.curve}"); onNodeWithTag("editor-rehacer").assertIsEnabled()
    }

    /** Deshacer con el punto ya movido: la curva vuelve a donde estaba al cogerlo, y el dedo, que sigue puesto, no la cambia otra vez. Volver con el dedo sí vale. */
    @Test fun deshacerConElDedoPuesto() = en {
        toca("editor-color-curves"); toca("editor-punto-anadir"); lleva("editor-curva"); val antes = h; val curva = tono.curve
        fun mueve(y: Float) = onNodeWithTag("editor-curva").performTouchInput { moveBy(Offset(0f, y)) }.also { waitForIdle() }
        onNodeWithTag("editor-curva").performTouchInput { down(punto(CurvePoint(0.5f, 0.5f))) }; waitForIdle(); mueve(30f); onNodeWithTag("editor-deshacer").performSemanticsAction(SemanticsActions.OnClick) { it() }; waitForIdle()
        mueve(10f); mueve(10f); onNodeWithTag("editor-curva").performTouchInput { up() }; waitForIdle(); assertEquals(curva, tono.curve); assertEquals(antes.at, h.at); onNodeWithTag("editor-rehacer").assertIsEnabled()
        onNodeWithTag("editor-curva").performTouchInput { down(punto(CurvePoint(0.5f, 0.5f))) }; waitForIdle(); mueve(30f); mueve(-30f); mueve(-30f); onNodeWithTag("editor-curva").performTouchInput { up() }; waitForIdle(); assertTrue(tono.curve[1].y > 0.55f, "${tono.curve}")
    }

    /** Todo lo del dedo se puede hacer sin él: fichas, deslizadores y botones, que es lo que usa VoiceOver. */
    @Test fun laCurvaSinArrastrar() = en {
        toca("editor-color-curves"); toca("editor-curva-red"); toca("editor-punto-anadir"); assertEquals(CurvePoint(0.5f, 0.5f), tono.red[1]); assertTrue(tono.curve.isEmpty())
        pon("editor-curva-salida", 0.7f); assertEquals(0.7f, tono.red[1].y, 0.01f); toca("editor-curva-salida-mas"); assertEquals(0.71f, tono.red[1].y, 0.01f); pon("editor-curva-entrada", 0.4f); assertEquals(0.4f, tono.red[1].x, 0.01f)
        val dice = onNodeWithTag("editor-curva").fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)!!.single(); assertTrue("40 da 71" in dice && "rojo" in dice, dice)
        toca("editor-punto-0"); onNodeWithTag("editor-punto-quitar").assertIsNotEnabled(); onNodeWithTag("editor-curva-entrada").assertIsNotEnabled()
        toca("editor-punto-1"); onNodeWithTag("editor-punto-quitar").assertIsEnabled(); toca("editor-punto-quitar"); assertTrue(h.current.isOriginal, "${tono.red}")
        toca("editor-curva-all"); toca("editor-curva-lista-strong"); assertEquals(CurveStart.STRONG.points, tono.curve); onNodeWithTag("editor-curva-lista-strong").assertIsSelected()
        repeat(6) { toca("editor-punto-anadir") }; assertEquals(10, tono.curve.size); onNodeWithTag("editor-punto-anadir").assertIsNotEnabled()
        toca("editor-curva-lista-line"); assertTrue(h.current.isOriginal)
    }

    @Test fun porColorYTintes() = en {
        toca("editor-color-bands"); toca("editor-tono-blue"); pon("editor-tono-saturacion", 0.6f); pon("editor-tono-luz", -0.4f); pon("editor-tono-giro", 0.2f)
        assertEquals(setOf(HueBand.BLUE), tono.bands.keys); tono.band(HueBand.BLUE).let { assertEquals(0.6f, it.sat, 0.001f); assertEquals(-0.4f, it.light, 0.001f); assertEquals(0.2f, it.hue, 0.001f) }
        toca("editor-tono-red"); onNodeWithTag("editor-tono-saturacion-valor").assertTextContains("0"); onNodeWithTag("editor-tono-blue").assertIsNotSelected()
        toca("editor-color-split"); onNodeWithTag("editor-tinte-color").assertIsNotEnabled(); pon("editor-tinte-cantidad", 0.5f); pon("editor-tinte-color", 225f); assertEquals(ToneTint(225f, 0.5f), tono.inShadows); assertEquals(ToneTint(), tono.inLights)
        onNodeWithTag("editor-tinte-color-valor").assertTextContains("Azul"); toca("editor-tinte-luces"); pon("editor-tinte-cantidad", 0.3f); pon("editor-tinte-color", 30f); assertEquals(ToneTint(30f, 0.3f), tono.inLights); assertEquals(225f, tono.inShadows.hue); onNodeWithTag("editor-tinte-color-valor").assertTextContains("Naranja")
    }

    private fun conTodo() { PhotoProjects.save(p.copy(history = p.history.push(PhotoEdit(exposure = 0.3f, tone = PhotoTone(shadows = 0.4f, highlights = -0.3f, curve = CurveStart.STRONG.points, bands = mapOf(HueBand.BLUE to BandShift(sat = 0.5f)), inShadows = ToneTint(225f, 0.4f)))))).getOrThrow() }

    /** Con letra al 200 % y 320 de ancho, cada mando se alcanza, mide al menos 44 y no se sale de la pantalla. */
    @Test fun todoSeAlcanzaEnPantallaPequenaYLetraGrande() {
        conTodo(); val mal = mutableListOf<String>()
        for ((w, alto) in listOf(320 to 568, 430 to 932)) for (l in listOf(1f, 1.5f, 2f)) en(w, alto, l) {
            // La curva se ve entera nada más entrar, sin tener que mover el panel.
            onNodeWithTag("editor-color-curves").performScrollTo().performClick(); waitForIdle(); onNodeWithTag("editor-curva").fetchSemanticsNode().let { if (it.boundsInRoot.height < it.size.height - 1) mal += "$w letra $l: la curva sale cortada, ${it.boundsInRoot.height} de ${it.size.height}" }
            onNodeWithTag("editor-vista").fetchSemanticsNode().size.let { if (it.width < 120 || it.height < 90) mal += "$w letra $l: la foto se queda en $it" }
            for ((s, tags) in listOf(
                "basic" to listOf("editor-tint", "editor-color", "editor-restablecer-color"),
                "curves" to listOf("editor-curva-blue", "editor-curva-all", "editor-curva", "editor-punto-1", "editor-curva-salida", "editor-curva-salida-mas", "editor-curva-entrada", "editor-punto-anadir", "editor-punto-quitar", "editor-curva-lista-faded", "editor-restablecer-color"),
                "bands" to listOf("editor-tono-pink", "editor-tono-saturacion", "editor-tono-luz", "editor-tono-giro"),
                "split" to listOf("editor-tinte-luces", "editor-tinte-sombras", "editor-tinte-cantidad", "editor-tinte-color"),
            )) {
                toca("editor-color-$s")
                for (t in tags) runCatching {
                    val n = lleva(t); if (t == "editor-punto-1" || t == "editor-curva-all") { n.performClick(); waitForIdle() }
                    val b = n.fetchSemanticsNode(); val r = b.boundsInRoot
                    // La altura entera del mando tiene que verse a la vez: si no cabe en el panel, no se puede usar.
                    if (r.height < b.size.height - 1 || r.width < b.size.width - 1 || b.size.height < 44 || b.size.width < 44) mal += "$w letra $l $s $t: se ve $r de ${b.size}"
                }.onFailure { mal += "$w letra $l $s $t: ${it.message?.lineSequence()?.first()}" }
            }
        }
        assertTrue(mal.isEmpty(), mal.joinToString("\n"))
    }

    @Test fun capturas() {
        conTodo()
        for ((w, alto) in listOf(320 to 568, 430 to 932)) for (l in listOf(1f, 2f)) en(w, alto, l, px = 2f) { for (s in listOf("basic", "curves", "bands", "split")) { toca("editor-color-$s"); foto("color_${s}_${w}_letra${(l * 100).toInt()}") } }
        for (t in IosThemes.all) en(tema = t.key, px = 2f) { toca("editor-color-curves"); foto("color_tema_${t.key}") }
    }
}
