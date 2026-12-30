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
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Before
import org.junit.Test

/** Bloque 4i, quitar un color de un vídeo de encima: las cuentas, el guardado y la pantalla. Que iOS lo pinte así lo prueba el iPhone simulado («quitar un color» de VideoCases). */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class QuitarColorTest {
    private val f = VideoFicticio(); private lateinit var p: VideoProject; private val out = File("build/capturas-editor").apply { mkdirs() }
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-croma").toFile().path); VideoEngine.fake = f; f.pinta = ::escena; p = VideoProjects.create(listOf(video(10.0)), "Ficticio", 1000).first.getOrThrow() }
    @After fun luego() { VideoPicker.choice = emptyList(); VideoShelf.heard(p.id); VideoEngine.fake = null }
    private fun video(s: Double, w: Int = 1920, h: Int = 1080) = File.createTempFile("ficticio", ".mov").apply { writeText("$w;$h;${(s * S).toLong()};30;true"); deleteOnExit() }.path
    /** Una tela verde con sombra y un muñeco delante. */
    private fun escena(im: BufferedImage) { val g = im.createGraphics(); g.paint = java.awt.GradientPaint(0f, 0f, Color(0, 180, 66), im.width.toFloat(), im.height.toFloat(), Color(0, 150, 54)); g.fillRect(0, 0, im.width, im.height); val m = minOf(im.width, im.height); g.color = Color(224, 172, 140); g.fillOval(im.width / 2 - m / 8, im.height / 4, m / 4, m / 4); g.color = Color(178, 60, 60); g.fillRoundRect(im.width / 2 - m / 5, im.height / 2, m * 2 / 5, im.height, m / 8, m / 8); g.dispose() }
    private fun video(c: Long) = listOf(16, 8, 0).map { VideoTone.table[((c shr it) and 255).toInt()] / 255f }
    private fun HoleMap.de(c: Long) = FloatArray(4).also { o -> video(c).let { (r, g, b) -> at(r, g, b, o) } }

    /** El fondo se va aunque tenga sombras o brillo; la piel, el pelo, la ropa, el blanco y el negro se quedan como estaban. */
    @Test fun seVaElFondoYNoLaPersona() { for ((c, telas) in listOf(VideoHole.GREEN to listOf(VideoHole.GREEN, 0xFF009A38, 0xFF10C050, 0xFF20B858), VideoHole.BLUE to listOf(VideoHole.BLUE, 0xFF0040A8, 0xFF1050C8))) { val m = HoleMap(VideoHole(c))
        for (t in telas) assertTrue(m.de(t)[3] < 0.05f, "${t.toString(16)}: ${m.de(t)[3]}")
        for (q in listOf(0xFFE0AC8C, 0xFF8D5524, 0xFFFFDBC4, 0xFF3B2417, 0xFFB23C3C, 0xFFFFFFFF, 0xFF000000, 0xFF808080, 0xFFF4C430)) { val o = m.de(q); assertTrue(o[3] > 0.95f, "${q.toString(16)}: ${o[3]}"); video(q).forEachIndexed { i, v -> assertEquals(v, o[i], 0.03f, q.toString(16)) } } }
        // Con el fondo muy oscuro ya no se distingue del negro: se queda. Más alcance quita más, y nunca al revés.
        val g = VideoHole.GREEN; for (q in listOf(0xFF2A6B40, 0xFF6FA080, 0xFF005020, 0xFFB0D0B8)) { val l = (0..9).map { HoleMap(VideoHole(g, it / 10f)).de(q)[3] }; assertEquals(l.sortedDescending(), l, q.toString(16)) } }

    /** El reflejo verde en un gris se limpia sin cambiar su luz; a cero, no se toca. Un blanco de fondo también se puede quitar, y ahí manda la luz. */
    @Test fun reflejoYGrises() { val q = 0xFF90B098;
        fun verde(o: FloatArray) = o[1] - (o[0] + o[2]) / 2
        val sin = HoleMap(VideoHole(VideoHole.GREEN, spill = 0f)).de(q); val con = HoleMap(VideoHole(VideoHole.GREEN, spill = 1f)).de(q);
        fun luz(o: FloatArray) = 0.2126f * o[0] + 0.7152f * o[1] + 0.0722f * o[2]
        assertEquals(video(q)[1], sin[1], 0.002f); assertTrue(verde(con) < verde(sin) * 0.3f, "${verde(sin)} ${verde(con)}"); assertEquals(luz(sin), luz(con), 0.01f)
        val w = HoleMap(VideoHole(0xFFFFFFFF, 0.3f)); assertTrue(w.de(0xFFFFFFFF)[3] < 0.01f && w.de(0xFFF4F4F4)[3] < 0.1f); for (c in listOf(0xFFC62828, 0xFF2F6FDE, 0xFF000000, 0xFF707070)) assertTrue(w.de(c)[3] > 0.95f, c.toString(16)) }

    /** Con los mandos en cualquier sitio, la ropa blanca, gris o negra no se transparenta. */
    @Test fun loQueNoTieneTonoSeQueda() { for (c in listOf(VideoHole.GREEN, VideoHole.BLUE)) for (r in 0..9) for (s in 0..4) { val m = HoleMap(VideoHole(c, r / 10f, s / 4f)); for (q in listOf(0xFFFFFFFF, 0xFF808080, 0xFF101010, 0xFF000000)) assertTrue(m.de(q)[3] > 0.99f, "$r $s ${q.toString(16)}: ${m.de(q)[3]}"); assertTrue(m.de(c)[3] < 0.01f) } }

    /** Una pared crema o gris, recién tocada, no se lleva la piel (una marrón claro sí: es casi su mismo tono); y al cambiar de color, el alcance que no se haya movido cambia con él. */
    @Test fun unaParedClara() { val g = VideoHole.GREEN; for (c in listOf(0xFFC8BEB4, 0xFFD0C4B4, 0xFFE8E4DC, 0xFF909090)) { val h = VideoHole.start(c); assertEquals(VideoHole.PALE, h.reach, c.toString(16)); val m = HoleMap(h); assertTrue(m.de(c)[3] < 0.01f); for (q in listOf(0xFFE0AC8C, 0xFF8D5524, 0xFF3B2417, 0xFFB23C3C)) assertTrue(m.de(q)[3] > 0.6f, "${c.toString(16)} ${q.toString(16)}: ${m.de(q)[3]}") }
        val w = VideoHole.start(0xFFC8BEB4); assertEquals(VideoHole(g), w.with(g)); assertEquals(w, VideoHole(g).with(w.color)); assertEquals(0.6f, VideoHole(g, 0.6f).with(w.color).reach) }

    /** La tabla es la misma cuenta, ya multiplicada, y lleva el filtro después de quitar el color. */
    @Test fun laTabla() { val e = PhotoEdit(exposure = 0.4f, saturation = -0.5f, tone = PhotoTone(vibrance = 0.5f)); val m = HoleMap(VideoHole(VideoHole.GREEN), e); val n = ToneMap.SIDE; val t = m.table; assertEquals(n * n * n * 4, t.size); val o = FloatArray(4)
        for (i in 0 until n * n * n step 997) { m.at((i % n) / (n - 1f), (i / n % n) / (n - 1f), (i / n / n) / (n - 1f), o); for (k in 0..2) assertEquals(o[k] * o[3], t[i * 4 + k], 0.0001f); assertEquals(o[3], t[i * 4 + 3], 0.0001f); assertTrue((0..2).all { t[i * 4 + it] <= t[i * 4 + 3] + 0.0001f }) }
        // Lo que no se toca sale como con el filtro solo.
        val solo = FloatArray(3); val first = PhotoColor.first(e); val r = video(0xFFB23C3C);
        fun fila(i: Int) = (first[i * 5] * r[0] + first[i * 5 + 1] * r[1] + first[i * 5 + 2] * r[2] + first[i * 5 + 3] + first[i * 5 + 4]).coerceIn(0f, 1f)
        ToneMap.of(e)!!.apply(fila(0), fila(1), fila(2), solo); val x = m.de(0xFFB23C3C); for (k in 0..2) assertEquals(solo[k], x[k], 0.02f) }

    @Test fun encuentraElFondo() {
        fun px(f: (BufferedImage) -> Unit) = BufferedImage(480, 270, BufferedImage.TYPE_INT_RGB).also(f).let { VideoHole.found(it.getRGB(0, 0, 480, 270, null, 0, 480), 480, 270) }
        val v = px(::escena); assertTrue(VideoHole.sure(v[0]) && HoleMap(VideoHole(v[0])).de(VideoHole.GREEN)[3] < 0.05f, v.map { it.toString(16) }.toString())
        for (c in listOf(Color(200, 190, 180), Color(224, 172, 140), Color.WHITE, Color.BLACK)) { val l = px { i -> i.createGraphics().apply { color = c; fillRect(0, 0, 480, 270) } }; assertEquals(1, l.size); assertTrue(!VideoHole.sure(l[0]), "$c") }; assertTrue(VideoHole.found(IntArray(1) { 0xFF00FF00.toInt() }, 1, 1).isNotEmpty()) }

    @Test fun seGuarda() { val e = p.edit.addTop(p.sources[0], 0)!!;
        fun guarda(x: VideoEdit) { VideoProjects.save(p.copy(history = VideoHistory(listOf(x)))).getOrThrow() }
        val json = File(VideoProjects.dir(p.id), "proyecto.json"); guarda(e); assertTrue("\"version\":7" in json.readText() && "hole" !in json.readText())
        val q = e.setTop(1) { it.copy(hole = VideoHole(VideoHole.GREEN, 0.2f, 0f, 1f)) }; guarda(q); assertTrue("\"version\":13" in json.readText()); assertEquals(q, g); assertEquals(q.top(1)!!.hole, q.duplicateTop(1)?.tops?.last()?.hole ?: q.top(1)!!.hole); assertEquals(q.top(1)!!.hole, q.top(1)!!.fresh().hole)
        assertEquals(VideoHole(0xFF00B140, VideoHole.MOST, 0f, VideoHole.SPILL), VideoHole(0x00B140, 9f, -1f, Float.NaN).clamped()); val a = VideoPlan.of(e, p.sources)!!; val b = VideoPlan.of(q, p.sources)!!; assertTrue(a.sameCuts(b)); assertNull(a.tops[0].dye); assertEquals(VideoDye(null, q.top(1)!!.hole), b.tops[0].dye); assertEquals(b.tops[0].hole, b.bare().tops[0].hole) }

    // --- En la pantalla ---
    private val g get() = VideoProjects.load(p.id).project!!.edit
    private fun en(w: Int = 390, alto: Int = 844, letra: Float = 1f, px: Float = 1f, tema: String = "sage", block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) { val store = Store().apply { update { it.copy(themeKey = tema, animationsOn = false) } }; setContent { EnHiloInterfaz { AllThisIosApp(store, Screen.VideoProject(p.id)) } }; waitForIdle(); block() }
    private fun SkikoComposeUiTest.hay(t: String) = onAllNodesWithTag(t).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.toca(t: String) { onNodeWithTag(t).let { n -> runCatching { n.performScrollTo() }; n.performClick() }; waitForIdle() }
    private fun SkikoComposeUiTest.pon(t: String, v: Float) { onNodeWithTag(t).performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(v) }; waitForIdle() }
    private fun SkikoComposeUiTest.abre() { toca("editor-grupo-encima"); VideoPicker.choice = listOf(video(4.0)); toca("encima-anadir"); waitUntil(timeoutMillis = 15_000) { g.tops.isNotEmpty() && !VideoShelf.state.value.busy }; waitForIdle(); toca("encima-croma"); waitUntil(timeoutMillis = 15_000) { hay("croma-imagen") }; waitForIdle() }

    /** Un toque lo quita, se ve al momento sin preparar otra vez el vídeo, y se deshace. */
    @Test fun deUnToque() = en { abre(); val planes = f.t.planes.size; assertTrue(!hay("croma-alcance")); toca("croma-solo"); val h = g.top(1)!!.hole!!; assertTrue(VideoHole.sure(h.color)); assertEquals(h, f.t.aspectos.last().tops.single().hole); assertEquals(planes, f.t.planes.size); assertTrue(!hay("croma-solo"))
        pon("croma-alcance", 0.6f); pon("croma-borde", 0.1f); pon("croma-reflejo", 1f); assertEquals(h.copy(reach = 0.6f, soft = 0.1f, spill = 1f), g.top(1)!!.hole)
        // Tocar otro color de la imagen conserva los mandos.
        onNodeWithTag("croma-imagen").performScrollTo().performTouchInput { click(Offset(width / 2f, height * 0.8f)) }; waitForIdle(); val r = g.top(1)!!.hole!!; assertEquals(0.6f, r.reach); listOf(178, 60, 60).zip(listOf(16, 8, 0)).forEach { (v, s) -> assertTrue(abs(((r.color shr s) and 255).toInt() - v) < 12, r.color.toString(16)) }
        toca("croma-quitar"); assertNull(g.top(1)!!.hole); assertTrue(hay("croma-solo")); toca("editor-deshacer"); assertEquals(r, g.top(1)!!.hole) }

    /** Al abrirlo reproduciendo también se busca el fondo. */
    @Test fun reproduciendo() = en { toca("editor-grupo-encima"); VideoPicker.choice = listOf(video(4.0)); toca("encima-anadir"); waitUntil(timeoutMillis = 15_000) { g.tops.isNotEmpty() && !VideoShelf.state.value.busy }; waitForIdle(); toca("video-reproducir"); assertTrue(f.t.suena); toca("encima-croma"); waitUntil(timeoutMillis = 15_000) { hay("croma-imagen") }; assertTrue(f.t.suena); toca("croma-solo"); assertTrue(VideoHole.sure(g.top(1)!!.hole!!.color)) }

    /** Sin un fondo claro no se quita nada solo, y se dice; con un botón, sin tocar la imagen, también se puede. */
    @Test fun sinFondoClaro() { f.pinta = { i -> i.createGraphics().apply { color = Color(200, 190, 180); fillRect(0, 0, i.width, i.height) } }
        en { abre(); assertTrue(SemanticsProperties.Disabled in onNodeWithTag("croma-solo").fetchSemanticsNode().config); assertNull(g.top(1)!!.hole); toca("croma-color-1"); assertEquals(VideoHole.GREEN, g.top(1)!!.hole!!.color); assertTrue(onNodeWithTag("croma-color-1").fetchSemanticsNode().config[SemanticsProperties.Selected]); assertTrue("Verde de tela" in onNodeWithTag("croma-color-1").fetchSemanticsNode().config[SemanticsProperties.ContentDescription].joinToString()) } }

    @Test fun capturas() { if (System.getenv("SIN_CAPTURAS") != null) return
        for ((w, alto, letra) in listOf(Triple(320, 568, 1f), Triple(320, 568, 2f), Triple(430, 932, 1f), Triple(430, 932, 2f))) { VideoProjects.save(p).getOrThrow(); en(w, alto, letra, 2f) {
        fun foto(n: String) { waitForIdle(); Thread.sleep(500); waitForIdle(); File(out, "croma-$n-$w-${(letra * 100).toInt()}.png").writeBytes(Image.makeFromBitmap(captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
            abre(); foto("nuevo"); toca("croma-solo"); foto("puesto"); onNodeWithTag("croma-reflejo").performScrollTo(); foto("mandos") } } }
}
