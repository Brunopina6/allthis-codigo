package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.Density
import com.allthis.ios.VideoFicticio.Companion.S
import com.allthis.ios.data.*
import com.allthis.ios.ui.stretchOf
import com.allthis.ios.ui.wideOf
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Máscaras con forma en un vídeo de encima: las cuentas, el guardado y la pantalla. Que iOS lo pinte así lo prueba el iPhone simulado («máscaras» de VideoCases). */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class MascaraTest {
    private val f = VideoFicticio(); private lateinit var p: VideoProject; private val out = File((System.getenv("ALLTHIS_CAPTURAS_ALLEDIT") ?: "build/capturas-editor") + "/mascara").apply { mkdirs() }
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-mascara").toFile().path); VideoEngine.fake = f; f.pinta = ::escena; p = VideoProjects.create(listOf(video(10.0)), "Ficticio", 1000).first.getOrThrow() }
    @After fun luego() { VideoPicker.choice = emptyList(); VideoShelf.heard(p.id); VideoEngine.fake = null }
    private fun video(s: Double, w: Int = 1920, h: Int = 1080) = File.createTempFile("ficticio", ".mov").apply { writeText("$w;$h;${(s * S).toLong()};30;true"); deleteOnExit() }.path
    /** Un cielo y un muñeco. */
    private fun escena(im: BufferedImage) { val g = im.createGraphics(); g.paint = java.awt.GradientPaint(0f, 0f, Color(60, 130, 210), 0f, im.height.toFloat(), Color(240, 190, 130)); g.fillRect(0, 0, im.width, im.height); val m = minOf(im.width, im.height); g.color = Color(224, 172, 140); g.fillOval(im.width / 2 - m / 8, im.height / 4, m / 4, m / 4); g.color = Color(178, 60, 60); g.fillRoundRect(im.width / 2 - m / 5, im.height / 2, m * 2 / 5, im.height, m / 8, m / 8); g.dispose() }
    private val px = 1f / 1080
    private fun mapa(m: VideoMask, w: Float = 1920f, h: Float = 1080f, borde: Float = 0f, esquina: Float = 0f) = MaskKey.of(m, w, h, borde, esquina).map

    /** Dentro se ve, fuera no; al revés, lo contrario. En una imagen ancha el círculo sigue siendo redondo. */
    @Test fun dentroYFuera() { for (s in MaskShape.entries) { val m = VideoMask(s); val a = mapa(m); val b = mapa(m.copy(out = true)); for (i in 0..20) for (j in 0..20) { val u = i / 20f; val v = j / 20f; assertEquals(-a.far(u, v), b.far(u, v), 1e-6f); if (i in 1..19 && j in 1..19) assertEquals(1f, a.at(u, v, px) + b.at(u, v, px), 0.01f, "$s $u $v") } }
        val c = mapa(VideoMask(MaskShape.CIRCLE, size = 0.5f)); for ((u, v) in listOf(0.5f + 270f / 1920 to 0.5f, 0.5f to 0.5f + 270f / 1080)) assertEquals(0f, c.far(u, v), 0.001f); assertEquals(1f, c.at(0.5f, 0.5f, px)); assertEquals(0f, c.at(0.7f, 0.5f, px))
        // De pie, lo mismo: cuenta el lado corto.
        assertEquals(0f, mapa(VideoMask(MaskShape.CIRCLE, size = 0.5f), 1080f, 1920f).far(0.5f, 0.5f + 270f / 1920), 0.001f)
        val h = mapa(VideoMask(MaskShape.HALF, angle = 90f)); assertEquals(1f, h.at(0.9f, 0.5f, px), "girada un cuarto a la derecha, lo de arriba queda a la derecha"); assertEquals(0f, h.at(0.1f, 0.5f, px)) }
    /** El corazón, hacia arriba y con su punta abajo; la estrella, con una punta arriba. Ocupan justo su medida. */
    @Test fun lasFormas() { val a = mapa(VideoMask(MaskShape.HEART), 1000f, 1000f); assertEquals(1f, a.at(0.5f, 0.85f, px)); assertEquals(0f, a.at(0.5f, 0.13f, px), "el hueco de arriba"); assertEquals(1f, a.at(0.3f, 0.2f, px)); assertEquals(0f, a.at(0.25f, 0.8f, px)); assertEquals(0f, a.at(0.5f, 0.92f, px))
        val e = mapa(VideoMask(MaskShape.STAR), 1000f, 1000f); assertEquals(1f, e.at(0.5f, 0.15f, px)); assertEquals(0f, e.at(0.3f, 0.2f, px)); assertEquals(0f, e.at(0.5f, 0.88f, px), "entre las dos de abajo"); val r = mapa(VideoMask(MaskShape.BOX, size = 0.4f, wide = 2f), 1000f, 1000f); assertEquals(0f, r.far(0.9f, 0.5f), 1e-5f); assertEquals(0f, r.far(0.5f, 0.7f), 1e-5f) }
    /** El borde suave va de menos a más, con la mitad justo en la línea; y solo suaviza la forma, no el canto de la imagen. */
    @Test fun bordeSuave() { val m = mapa(VideoMask(MaskShape.CIRCLE, soft = 0.5f), 1000f, 1000f); val l = (0..100).map { m.at(0.5f + it / 200f, 0.5f, px) }; assertEquals(l.sortedDescending(), l); assertEquals(0.5f, l[80], 0.01f); assertTrue(l.zipWithNext().all { (a, b) -> a - b < 0.06f }); assertEquals(1f, mapa(VideoMask(MaskShape.HALF, y = 1f, soft = 1f)).at(0.5f / 1920, 0.3f, px), 0.001f) }
    /** El marco es una tira del mismo grosor alrededor de lo que se ve, también por el canto de la imagen. */
    @Test fun elMarcoSigueLaForma() { val m = mapa(VideoMask(MaskShape.CIRCLE), 1000f, 1000f, 50f); fun tira(u: Float, v: Float): Float { return m.rim(u, v, px) }; assertEquals(1f, tira(0.5f + 0.375f, 0.5f)); assertEquals(0f, tira(0.5f + 0.34f, 0.5f)); assertEquals(0f, tira(0.5f + 0.41f, 0.5f))
        val b = mapa(VideoMask(MaskShape.BAND, size = 0.5f), 1000f, 1000f, 50f); assertEquals(1f, b.rim(0.02f, 0.5f, px), "y cierra por los lados"); assertEquals(1f, b.at(0.5f, 0.5f, px, true))
        // Con el borde suave, un marco fino sigue siendo poca cosa: no se extiende por todo lo que se desvanece.
        val s = mapa(VideoMask(MaskShape.CIRCLE, soft = 1f), 1000f, 1000f, 10f); for (i in 0..95) assertTrue(s.rim(0.5f + i / 200f, 0.5f, px) < 0.04f, "$i: ${s.rim(0.5f + i / 200f, 0.5f, px)}") }
    /** La distancia a un óvalo, contra la de miles de puntos de su curva. */
    @Test fun elOvalo() { for (ancho in listOf(0.25f, 0.6f, 1f, 1.7f, 4f)) { val m = mapa(VideoMask(MaskShape.CIRCLE, size = 0.5f, wide = ancho), 1000f, 1000f); val a = 0.25 * ancho; val curva = (0 until 20_000).map { val t = it * Math.PI / 10_000; a * Math.cos(t) to 0.25 * Math.sin(t) }
        for (i in 0..12) for (j in 0..12) { val x = (i - 6) / 12.0; val y = (j - 6) / 12.0; val d = curva.minOf { (p, q) -> hypot(x - p, y - q) }; val dentro = hypot(x / a, y / 0.25) < 1; assertEquals((if (dentro) d else -d).toFloat(), m.far((x + 0.5).toFloat(), (y + 0.5).toFloat()), 0.002f, "$ancho $x $y") } } }
    /** En espejo o girada un cuarto, la máscara sigue en lo mismo. */
    @Test fun sigueALaImagen() { for (s in MaskShape.entries) { val m = VideoMask(s, 0.3f, 0.6f, 0.5f, 1.5f, 25f); val a = mapa(m); val b = mapa(m.mirrored()); val c = mapa(m.quarter(), 1080f, 1920f); for (i in 0..10) for (j in 0..10) { val u = i / 10f; val v = j / 10f
        assertEquals(a.far(u, v), b.far(1 - u, v), 0.003f, "$s $u $v"); assertEquals(a.far(u, v), c.far(1 - v, u), 0.003f, "$s $u $v") }; assertEquals(m, m.mirrored().mirrored()) }; assertEquals(180f, VideoMask(MaskShape.BOX, angle = 180f).clamped().angle) }
    /** La hoja es la misma cuenta: los cuadros que se saltan no cambian nada. Lo que tarda se apunta, no se juzga. */
    @Test fun laHoja() { assertEquals(listOf(384, 384, 768, 768, 1536, 1536), listOf(1f, 384f, 385f, 768f, 769f, 9_000f).map(MaskMap::side)); for (s in MaskShape.entries) for (soft in listOf(0f, 0.4f, 1f)) for (borde in listOf(0f, 40f, 162f)) for (dentro in listOf(false, true)) { val m = mapa(VideoMask(s, 0.45f, 0.55f, 0.7f, 1.4f, 33f, soft), 1920f, 1080f, borde, if (soft > 0) 80f else 0f); val z = m.sheet(dentro, 400); val n = maxOf(z.w, z.h); assertTrue(abs(z.w / z.h.toFloat() - 16 / 9f) < 0.02f); var peor = 0
            for (y in 0 until z.h) for (x in 0 until z.w) peor = maxOf(peor, abs((z.alpha[y * z.w + x].toInt() and 255) - (if (dentro) m.rim((x + 0.5f) / z.w, (y + 0.5f) / z.h, z.h.toFloat().let { 1920f / 1080 / n }) else m.at((x + 0.5f) / z.w, (y + 0.5f) / z.h, 1920f / 1080 / n, true)) * 255).toInt()); assertTrue(peor <= 1, "$s $soft $borde $dentro: $peor") }
        for (s in MaskShape.entries) { val m = mapa(VideoMask(s, angle = 20f, wide = 1.4f), borde = 60f); m.sheet(); val t = System.nanoTime(); repeat(3) { m.sheet(); m.sheet(true) }; println("HOJA $s ${(System.nanoTime() - t) / 3_000_000} ms") } }
    @Test fun seGuarda() { val e = p.edit.addTop(p.sources[0], 0)!!; fun guarda(x: VideoEdit) { VideoProjects.save(p.copy(history = VideoHistory(listOf(x)))).getOrThrow() }
        val json = File(VideoProjects.dir(p.id), "proyecto.json"); guarda(e); assertTrue("\"version\":7" in json.readText() && "mask" !in json.readText())
        val m = VideoMask(MaskShape.HEART, 0.3f, 0.7f, 0.5f, 2f, 15f, 0.2f, true); val q = e.setTop(1) { it.copy(mask = m) }; guarda(q); assertTrue("\"version\":18" in json.readText()); assertEquals(q, g); assertEquals(m, q.top(1)!!.fresh().mask)
        val corta = q.trimTop(1, false, 4 * S, p.sources[0])!!; assertEquals(m, corta.duplicateTop(1)!!.tops.last().mask); assertEquals(listOf<VideoMask?>(m, m), q.splitTop(1, 2 * S, 8000)!!.tops.map { it.mask })
        val malo = VideoMask(MaskShape.BOX, Float.NaN, 9f, -1f, 99f, 400f, Float.NaN).clamped(); assertEquals(VideoMask(MaskShape.BOX, 0.5f, 1f, VideoMask.SMALL, VideoMask.STRETCH, 40f, 0f), malo)
        val a = VideoPlan.of(e, p.sources)!!; val b = VideoPlan.of(q, p.sources)!!; assertTrue(a.sameCuts(b)); assertEquals(m, b.tops[0].mask); assertEquals(m, b.bare().tops[0].mask)
        for (v in listOf(0.25f, 0.5f, 1f, 2f, 4f)) assertEquals(v, wideOf(stretchOf(v)), 0.01f); assertEquals(MaskKey.of(m, 1920f, 1080f, 20f), MaskKey.of(m, 960f, 540f, 10f), "a otro tamaño, la misma hoja"); assertEquals(1, (1..5000).map { k -> MaskKey.of(m, 1080 * k * 0.0007f, 1920 * k * 0.0007f).ratio }.drop(100).distinct().size, "también de pie") }

    // --- En la pantalla ---
    private val g get() = VideoProjects.load(p.id).project!!.edit
    private val m get() = g.top(1)!!.mask
    private fun en(w: Int = 390, alto: Int = 844, letra: Float = 1f, px: Float = 1f, tema: String = "sage", block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) { val store = Store().apply { update { it.copy(themeKey = tema, animationsOn = false) } }; setContent { EnHiloInterfaz { AllThisIosApp(store, Screen.VideoProject(p.id)) } }; waitForIdle(); block() }
    private fun SkikoComposeUiTest.hay(t: String) = onAllNodesWithTag(t).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.toca(t: String) { onNodeWithTag(t).let { n -> runCatching { n.performScrollTo() }; n.performClick() }; waitForIdle() }
    /** Arriba del todo del panel, donde se elige la forma. */
    private fun SkikoComposeUiTest.forma(t: String) { if (hay("mascara-imagen")) onNode(hasScrollAction() and hasAnyDescendant(hasTestTag("mascara-imagen"))).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -9_000f) }; waitForIdle(); toca("mascara-$t") }
    private fun SkikoComposeUiTest.pon(t: String, v: Float) { onNodeWithTag(t).performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(v) }; waitForIdle() }
    private fun SkikoComposeUiTest.abre() { toca("editor-grupo-encima"); VideoPicker.choice = listOf(video(4.0)); toca("encima-anadir"); waitUntil(timeoutMillis = 15_000) { g.tops.isNotEmpty() && !VideoShelf.state.value.busy }; waitForIdle(); toca("encima-mascara") }

    /** Se pone, se ve al momento sin preparar otra vez el vídeo, cambia de forma sin perder el sitio y se deshace. */
    @Test fun ponerYAjustar() = en { abre(); val planes = f.t.planes.size; assertNull(m); assertTrue(!hay("mascara-imagen")); toca("mascara-circle"); assertEquals(VideoMask(MaskShape.CIRCLE), m); assertEquals(m, f.t.aspectos.last().tops.single().mask); assertEquals(planes, f.t.planes.size)
        pon("mascara-borde", 0.4f); pon("mascara-tamano", 0.5f); pon("mascara-ancho", 0.5f); pon("mascara-giro", 30f); pon("mascara-x", 0.3f); pon("mascara-y", 0.6f); assertEquals(VideoMask(MaskShape.CIRCLE, 0.3f, 0.6f, 0.5f, 2f, 30f, 0.4f), m!!.copy(wide = 2f)); assertEquals(2f, m!!.wide, 0.01f)
        val was = m!!; forma("heart"); assertEquals(was.copy(shape = MaskShape.HEART), m); toca("mascara-invertir"); assertTrue(m!!.out); forma("half"); assertTrue(!hay("mascara-tamano") && !hay("mascara-ancho")); forma("band"); assertTrue(hay("mascara-tamano") && !hay("mascara-ancho")); toca("mascara-restablecer"); assertEquals(VideoMask(MaskShape.BAND), m)
        forma("ninguna"); assertNull(m); toca("editor-deshacer"); assertEquals(VideoMask(MaskShape.BAND), m); assertTrue(onNodeWithTag("mascara-band").fetchSemanticsNode().config[SemanticsProperties.Selected]) }
    /** «Espejo» y «Girar un cuarto» se llevan la máscara, en un solo paso. */
    @Test fun espejoYGiro() = en { abre(); toca("mascara-heart"); pon("mascara-x", 0.3f); pon("mascara-giro", 20f); val was = g; toca("editor-listo"); toca("encima-tamano"); val antes = f.t.aspectos.size; toca("encima-espejo"); assertEquals(was.top(1)!!.mask!!.mirrored(), m); assertTrue(f.t.aspectos.drop(antes).all { q -> q.tops.single().let { it.part.flip && it.mask == m } }, "nunca se ve la imagen reflejada con la máscara en su sitio de antes"); assertTrue(g.top(1)!!.clip.flip); toca("editor-deshacer"); assertEquals(was, g); toca("encima-girar"); assertEquals(was.top(1)!!.mask!!.quarter(), m); assertEquals(1, g.top(1)!!.clip.turns); toca("editor-deshacer"); assertEquals(was, g) }
    /** Con un dedo se mueve, con dos cambia de tamaño y gira; cada gesto es un paso, y un toque no hace nada. */
    @Test fun conLosDedos() = en { abre(); toca("mascara-star"); waitForIdle(); val n = onNodeWithTag("mascara-imagen").performScrollTo(); val w = n.fetchSemanticsNode().size; n.performTouchInput { click() }; waitForIdle(); assertEquals(VideoMask(MaskShape.STAR), m)
        n.performTouchInput { down(center); moveBy(Offset(30f, 0f)); moveBy(Offset(10f, 20f)); up() }; waitForIdle(); assertEquals(0.5f + 40f / w.width, m!!.x, 0.01f); assertEquals(0.5f + 20f / w.height, m!!.y, 0.01f); toca("editor-deshacer"); assertEquals(VideoMask(MaskShape.STAR), m)
        n.performScrollTo().performTouchInput { down(0, center - Offset(20f, 0f)); down(1, center + Offset(20f, 0f)); updatePointerTo(0, center - Offset(0f, 30f)); updatePointerTo(1, center + Offset(0f, 30f)); move(); up(0); up(1) }; waitForIdle(); assertEquals(1.2f, m!!.size, 0.05f); assertEquals(90f, m!!.angle, 2f); assertEquals(0.5f, m!!.x, 0.02f) }

    @Test fun capturas() { if (System.getenv("SIN_CAPTURAS") != null) return
        for ((w, alto, letra) in listOf(Triple(320, 568, 1f), Triple(320, 568, 2f), Triple(430, 932, 1f), Triple(430, 932, 2f))) { VideoProjects.save(p).getOrThrow(); en(w, alto, letra, 2f, if (w == 430 && letra == 1f) "obsidian" else "sage") {
            fun foto(n: String) { waitForIdle(); Thread.sleep(500); waitForIdle(); File(out, "$n-$w-${(letra * 100).toInt()}.png").writeBytes(Image.makeFromBitmap(captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
            abre(); foto("nueva"); toca("mascara-heart"); Thread.sleep(500); foto("corazon"); pon("mascara-borde", 0.5f); forma("circle"); toca("mascara-invertir"); foto("fuera"); onNodeWithTag("mascara-ancho").performScrollTo(); foto("mandos") } } }
}
