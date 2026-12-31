package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.*
import com.allthis.ios.ui.CutDesk
import com.allthis.ios.ui.DesignDraw
import com.allthis.ios.ui.DesignExport
import com.allthis.ios.ui.DesignExportRequest
import com.allthis.ios.ui.DesignImages
import com.allthis.ios.ui.ItemTool
import com.allthis.ios.ui.LayerInk
import com.allthis.ios.ui.tools
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Assume
import org.junit.Before
import org.junit.Test
import java.awt.Color
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Fotomontaje, bloque M2: la lupa, el pincel fino y el color que queda en el borde. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class LupaYColorTest {
    private val out = File(System.getenv("ALLTHIS_CAPTURAS_ALLEDIT")?.let { "$it/lupa" } ?: "build/capturas-lupa").apply { mkdirs() }
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-lupa").toFile().path); PhotoEngine.failWith = null; AppDisk.fakeSpace = null; MediaSave.saved.clear(); MediaSave.refuse = null; PhotoFinder.answer = null; PhotoFinder.objects = null; VideoEngine.fake = VideoFicticio() }
    @After fun luego() { PhotoFinder.answer = null; PhotoFinder.objects = null; VideoEngine.fake = null; PhotoExporter.states.value.keys.forEach(PhotoExporter::forget) }

    /** Una persona inventada, dibujada: pelo, cara, jersey y pantalón. */
    private fun java.awt.Graphics2D.figura(silueta: Boolean) {
        setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON); fun c(v: Int) { color = if (silueta) Color.WHITE else Color(v) }
        c(0x3B2417); fillOval(410, 170, 180, 200); c(0xE8B48C); fillRect(475, 350, 50, 60); fillOval(430, 200, 140, 180); c(0x3B2417); fillArc(425, 175, 150, 130, 0, 180)
        c(0xC23B3B); fillRoundRect(380, 395, 240, 260, 90, 90); fillRoundRect(330, 410, 80, 230, 70, 70); fillRoundRect(590, 410, 80, 230, 70, 70); c(0xE8B48C); fillOval(338, 615, 60, 60); fillOval(602, 615, 60, 60)
        c(0x26406B); fillRect(400, 640, 90, 210); fillRect(510, 640, 90, 210); fillRect(400, 620, 200, 60)
        if (!silueta) { c(0x222222); fillOval(465, 275, 14, 16); fillOval(521, 275, 14, 16); stroke = java.awt.BasicStroke(5f); drawArc(472, 300, 56, 36, 200, 140) }
    }
    private fun retrato() = BufferedImage(1000, 900, BufferedImage.TYPE_INT_RGB).also { val g = it.createGraphics(); g.paint = java.awt.GradientPaint(0f, 0f, Color(0xBFD9C4), 0f, 900f, Color(0x7FA58A)); g.fillRect(0, 0, 1000, 900); g.color = Color(0x5E8068); for (n in 0..9) g.fillOval(n * 110 - 40, 60 + n % 3 * 50, 90, 130); g.figura(false); g.dispose() }
    private val silueta by lazy { val m = BufferedImage(1000, 900, BufferedImage.TYPE_INT_RGB).also { val g = it.createGraphics(); g.figura(true); g.dispose() }; ZoneArea.of(1000, 900) { x, y -> (m.getRGB(x, y) and 255) / 255f }!! }
    private fun tarde() = BufferedImage(1200, 900, BufferedImage.TYPE_INT_RGB).also { val g = it.createGraphics(); g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON); g.paint = java.awt.GradientPaint(0f, 0f, Color(0x3D4E8A), 0f, 620f, Color(0xF7B267)); g.fillRect(0, 0, 1200, 900); g.color = Color(0xFFE3A3); g.fillOval(820, 380, 150, 150)
        g.color = Color(0x47406B); g.fillPolygon(intArrayOf(0, 260, 520, 800, 1200, 1200, 0), intArrayOf(620, 380, 600, 430, 640, 900, 900), 7); g.color = Color(0x2C5F6E); g.fillRect(0, 640, 1200, 260); g.dispose() }
    private fun archivo(im: BufferedImage, ext: String = "png") = File(AppDisk.temp(), "f-${System.nanoTime()}.$ext").also { it.parentFile.mkdirs(); ImageIO.write(im, ext, it) }.path.replace('\\', '/')

    private fun diseno(f: DesignItem.() -> DesignItem = { this }): DesignProject { val d = DesignProjects.create("Montaje", 1080, 1080, 1000).getOrThrow(); val img = DesignProjects.addImage(d.id, archivo(retrato())).getOrThrow()
        val i = Designs.image(d.page, img.file, img.width, img.height).f(); return d.copy(history = DesignHistory(listOf(d.page.copy(background = 0xFFFFFFFF, items = listOf(i.copy(id = 1)))))).also { DesignProjects.save(it).getOrThrow() } }
    private fun disco(id: String) = DesignProjects.load(id).also { assertNull(it.problem) }.project!!
    private fun recorta(d: DesignProject, a: ZoneArea = silueta): DesignProject { val f = PhotoCuts.write(DesignProjects.dir(d.id), a)!!; return d.copy(history = d.history.push(d.page.edit(1) { it.cutTo(f, CutBox.of(a)!!) })).also { DesignProjects.save(it).getOrThrow() } }

    // ---- las cuentas

    private fun r(c: Int) = c shr 16 and 255
    private fun g(c: Int) = c shr 8 and 255
    /** Un disco rojo sobre verde, recortado [de] puntos por fuera: se lleva un anillo verde. */
    private fun disco(de: Double, w: Int = 200, h: Int = 160): Pair<IntArray, ByteArray> { fun d(i: Int) = kotlin.math.hypot(i % w + 0.5 - 100, i / w + 0.5 - 80)
        return IntArray(w * h) { if (d(it) < 40) 0xFFC82828.toInt() else 0xFF28B428.toInt() } to ByteArray(w * h) { ((40 + de - d(it) + 0.5).coerceIn(0.0, 1.0) * 255).toInt().toByte() } }
    private fun junta(px: IntArray, c: CutColor, i: Int): Int { val k = (c.band[i].toInt() and 255) / 255f; fun m(s: Int) = ((px[i] shr s and 255) * (1 - k) + (c.ink[i] shr s and 255) * k).roundToInt()
        return (255 shl 24) or (m(16) shl 16) or (m(8) shl 8) or m(0) }

    @Test fun elBordeCogeElColorDeDentro() { val (px, a) = disco(0.7); val c = CutColor.of(px, a, 200, 160); val ve = a.indices.filter { (a[it].toInt() and 255) > 20 }
        assertTrue(ve.count { g(px[it]) > 100 } > 100, "antes hay verde"); assertTrue(ve.all { val q = junta(px, c, it); g(q) < 75 && r(q) > 170 }, "${ve.maxOf { g(junta(px, c, it)) }}")
        assertEquals(0, c.band[80 * 200 + 100].toInt(), "lo de dentro no se toca"); assertTrue(c.ink.all { it ushr 24 == 255 }) }

    @Test fun conCualquierMedidaYSinNadaDentro() { for ((w, h) in listOf(1 to 1, 1 to 7, 7 to 1, 2 to 3, 33 to 17)) { val c = CutColor.of(IntArray(w * h) { 0xFF336699.toInt() }, ByteArray(w * h) { -1 }, w, h); assertTrue(c.ink.all { it == 0xFF336699.toInt() }, "$w×$h"); val n = CutColor.of(IntArray(w * h) { 0xFF336699.toInt() }, ByteArray(w * h), w, h); assertTrue(n.ink.all { it ushr 24 == 255 }) }
        // Un mechón de dos puntos, lejos de lo demás, conserva su color y no coge el de lejos.
        val w = 200; val px = IntArray(w * 100) { if (it % w in 150..151) 0xFF2020D0.toInt() else if (it % w < 60) 0xFFC82828.toInt() else 0xFF28B428.toInt() }; val a = ByteArray(w * 100) { if (it % w in 150..151 || it % w < 60) -1 else 0 }; val c = CutColor.of(px, a, w, 100); val q = junta(px, c, 50 * w + 150); assertTrue((q and 255) > 150 && r(q) < 90, q.toUInt().toString(16)) }

    private fun mapa(im: BufferedImage) = java.io.ByteArrayOutputStream().also { ImageIO.write(im, "png", it) }.toByteArray().let { Image.makeFromEncoded(it).toComposeImageBitmap() }
    /** Un PNG medio transparente sigue igual de transparente y con su color. */
    @Test fun loTransparenteSigueTransparente() { val im = BufferedImage(200, 160, BufferedImage.TYPE_INT_ARGB); for (y in 0 until 160) for (x in 0 until 200) im.setRGB(x, y, if (x < 100) 0x80C82828.toInt() else 0); val b = mapa(im); val o = DesignImages.cleaned(b) { w, h -> ByteArray(w * h) { if (it % w < w * 0.6) -1 else 0 } }.toPixelMap(); val v = o[96, 80]; assertEquals(0.5f, v.alpha, 0.03f); assertEquals(0xC8 / 255f, v.red, 0.05f); assertEquals(0x28 / 255f, v.green, 0.05f); assertEquals(0f, o[110, 80].alpha, 0.01f) }

    @Test fun elArchivoLoRecuerdaYLosDeAntesValen() { val dir = AppDisk.temp(); File(dir).mkdirs(); val f = PhotoCuts.write(dir, silueta)!!; assertTrue("clean" !in File(dir, f).readText()); assertEquals(false, PhotoCuts.load("$dir/$f")!!.clean); val n = PhotoCuts.write(dir, silueta, true)!!; assertEquals(true, PhotoCuts.load("$dir/$n")!!.clean); assertEquals(silueta.data, PhotoCuts.read("$dir/$n")!!.data)
        // Como los escribía la versión anterior de esta pieza.
        File(dir, "corte-1-1.txt").writeText(kotlinx.serialization.json.Json.encodeToString(ZoneArea.serializer(), silueta)); val v = PhotoCuts.load("$dir/corte-1-1.txt")!!; assertEquals(false, v.clean); assertEquals(silueta.data, v.area.data) }

    /** La silueta con algo de fondo alrededor. */
    private val ancha by lazy { CutMask(CutStep(silueta, edge = CutEdge(grow = 0.004f)), 1000, 900).bake()!! }
    /** Puntos visibles con el verde del fondo. */
    private fun verdes(b: androidx.compose.ui.graphics.ImageBitmap): Int { val p = b.toPixelMap(); var n = 0; for (y in 0 until p.height) for (x in 0 until p.width) { val c = p[x, y]; if (c.alpha > 0.5f && c.green > c.red + 0.05f && c.green > c.blue + 0.05f) n++ }; return n }

    // ---- la pantalla

    private fun en(s: Screen, w: Int = 390, alto: Int = 844, letra: Float = 1f, tema: String = "emerald", px: Float = 1f, block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) {
        val store = Store().apply { update { it.copy(themeKey = tema, animationsOn = false) } }; setContent { EnHiloInterfaz { AllThisIosApp(store, s) } }; waitForIdle(); block()
    }
    private fun SkikoComposeUiTest.hay(t: String) = onAllNodesWithTag(t).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.espera(t: String) = waitUntil(timeoutMillis = 15_000) { hay(t) }
    private fun SkikoComposeUiTest.nada(t: String) = waitUntil(timeoutMillis = 15_000) { !hay(t) }
    private fun SkikoComposeUiTest.toca(t: String) { val n = onNodeWithTag(t); runCatching { n.performScrollTo() }; n.performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.puede(t: String) = runCatching { onNodeWithTag(t).assertIsEnabled() }.isSuccess
    private fun SkikoComposeUiTest.elige() { espera("diseno-lienzo"); val s = onNodeWithTag("diseno-lienzo").fetchSemanticsNode().size; onNodeWithTag("diseno-lienzo").performTouchInput { click(Offset(s.width / 2f, s.height / 2f)) }; waitForIdle(); espera("diseno-elegido") }
    private fun SkikoComposeUiTest.abreRecorte() { toca("diseno-h-cut"); toca("diseno-recortar"); espera("recorte"); nada("recorte-haciendo") }
    /** Un punto de la foto, en partes, en el dibujo a tamaño normal. */
    private fun SkikoComposeUiTest.punto(u: Float, v: Float): Offset { val s = onNodeWithTag("recorte-dibujo").fetchSemanticsNode().size; val z = PageZoom.whole(s.width.toFloat(), s.height.toFloat(), 1000f, 900f); return Offset(z.x + u * z.width, z.y + v * z.height) }
    private fun SkikoComposeUiTest.pasa(vararg l: Pair<Float, Float>) { val q = l.map { punto(it.first, it.second) }; onNodeWithTag("recorte-dibujo").performTouchInput { down(q[0]); q.drop(1).forEach { b -> repeat(4) { n -> advanceEventTime(16); moveTo(q[q.indexOf(b) - 1] + (b - q[q.indexOf(b) - 1]) * ((n + 1) / 4f)) } }; up() }; waitForIdle() }

    private fun SkikoComposeUiTest.rodea(vararg l: Pair<Float, Float>) = pasa(*l)
    private fun guardada(d: DesignProject) = PhotoCuts.read(DesignProjects.path(d.id, disco(d.id).page.item(1)!!.cut!!))!!

    @Test fun limpiarEsUnPasoYSeGuarda() { val d = recorta(diseno(), ancha); val antes = verdes(DesignImages.load(d.id, disco(d.id).page.item(1)!!.image!!, 1000)!!); assertTrue(antes > 500, "$antes")
        en(Screen.Design(d.id)) { elige(); abreRecorte(); toca("recorte-h-edge"); toca("recorte-limpiar"); onNodeWithTag("recorte-limpiar").assertIsSelected(); assertTrue(puede("recorte-deshacer")); toca("recorte-deshacer"); onNodeWithTag("recorte-limpiar").assertIsNotSelected(); toca("recorte-rehacer")
            // Mover el borde después es otro paso, y no lo quita.
            toca("recorte-borde-menos"); toca("recorte-borde-menos"); toca("recorte-deshacer"); onNodeWithTag("recorte-limpiar").assertIsSelected(); onNodeWithTag("recorte-borde-valor").assertTextContains("Sin cambio"); toca("recorte-h-brush"); pasa(0.05f to 0.05f, 0.1f to 0.05f); toca("recorte-h-edge"); onNodeWithTag("recorte-limpiar").assertIsSelected(); toca("recorte-deshacer"); toca("recorte-usar"); espera("diseno-lienzo") }
        val i = disco(d.id).page.item(1)!!; assertTrue(DesignImages.cutFile(d.id, i.image!!)!!.clean); val luego = verdes(DesignImages.load(d.id, i.image!!, 1000)!!); assertTrue(luego < antes / 10, "$antes $luego")
        // Al volver a abrirlo sigue puesto, y se puede quitar.
        en(Screen.Design(d.id)) { elige(); abreRecorte(); toca("recorte-h-edge"); onNodeWithTag("recorte-limpiar").assertIsSelected(); toca("recorte-limpiar"); toca("recorte-usar"); espera("diseno-lienzo") }; val j = disco(d.id).page.item(1)!!; assertTrue(!DesignImages.cutFile(d.id, j.image!!)!!.clean); assertEquals(antes, verdes(DesignImages.load(d.id, j.image!!, 1000)!!)) }

    /** Con el borde movido antes de limpiar, cada cosa se deshace por su lado. */
    @Test fun bordeLimpiarYBorde() { val d = recorta(diseno(), ancha); en(Screen.Design(d.id)) { elige(); abreRecorte(); toca("recorte-h-edge"); toca("recorte-borde-menos"); toca("recorte-limpiar"); toca("recorte-borde-menos"); toca("recorte-borde-menos"); onNodeWithTag("recorte-borde-valor").assertTextContains("6 hacia dentro")
        toca("recorte-deshacer"); onNodeWithTag("recorte-borde-valor").assertTextContains("2 hacia dentro"); onNodeWithTag("recorte-limpiar").assertIsSelected(); toca("recorte-deshacer"); onNodeWithTag("recorte-limpiar").assertIsNotSelected(); onNodeWithTag("recorte-borde-valor").assertTextContains("2 hacia dentro"); toca("recorte-deshacer"); onNodeWithTag("recorte-borde-valor").assertTextContains("Sin cambio"); assertTrue(!puede("recorte-deshacer")) } }

    @Test fun elPincelFinoPintaFino() { val d = diseno(); en(Screen.Design(d.id)) { elige(); abreRecorte(); repeat(20) { toca("recorte-tamano-menos") }; onNodeWithTag("recorte-tamano-valor").assertTextContains("0,4 %"); toca("recorte-tamano-mas"); onNodeWithTag("recorte-tamano-valor").assertTextContains("0,6 %"); toca("recorte-tamano-menos"); pasa(0.1f to 0.5f, 0.9f to 0.5f); toca("recorte-usar"); espera("diseno-lienzo") }
        val m = guardada(d); val x = m.w / 2; val alto = (0 until m.h).sumOf { m.levels()!![it * m.w + x].toInt() and 255 } / 255f / m.h * 900; assertTrue(alto in 2f..5.5f, "$alto puntos de 900") }

    /** Mientras se pinta sale la lupa en la esquina donde no está el dedo; al levantarlo se va. */
    @Test fun laLupaSaleDondeNoEstaElDedo() { val d = diseno(); en(Screen.Design(d.id)) { elige(); abreRecorte(); fun ve() = onNodeWithTag("recorte-dibujo").captureToImage().toPixelMap()
        val s = onNodeWithTag("recorte-dibujo").fetchSemanticsNode().size
        fun cambia(a: androidx.compose.ui.graphics.PixelMap, b: androidx.compose.ui.graphics.PixelMap, der: Boolean) = (0 until 100).sumOf { y -> (0 until 100).count { x -> val q = if (der) s.width - 1 - x else x; a[q, y] != b[q, y] } }
        val antes = ve(); val n = onNodeWithTag("recorte-dibujo")
        n.performTouchInput { down(Offset(s.width * 0.6f, s.height * 0.6f)); repeat(4) { advanceEventTime(16); moveBy(Offset(8f, 0f)) } }; waitForIdle(); val izq = ve(); assertTrue(cambia(antes, izq, false) > 4000 && cambia(antes, izq, true) < 200, "${cambia(antes, izq, false)} ${cambia(antes, izq, true)}")
        n.performTouchInput { moveTo(Offset(20f, 20f)) }; waitForIdle(); assertTrue(cambia(antes, ve(), true) > 4000); n.performTouchInput { up() }; waitForIdle(); toca("recorte-deshacer"); Thread.sleep(300); waitForIdle(); assertTrue(cambia(antes, ve(), true) < 200)
        // Con el borde, el dedo mueve la foto: no hace falta.
        toca("recorte-h-edge"); val b = ve(); n.performTouchInput { down(Offset(s.width * 0.6f, s.height * 0.6f)); repeat(4) { advanceEventTime(16); moveBy(Offset(8f, 0f)) } }; waitForIdle(); assertTrue(cambia(b, ve(), false) < 200); n.performTouchInput { up() } } }

    /** Una correa negra que sale del cuerpo rojo sigue negra desde muy cerca. */
    @Test fun unaCorreaPegadaAlCuerpoNoSeTine() { val w = 1000; val h = 200; val correa = { i: Int -> i / w in 96..103 && i % w in 400..700 }; val px = IntArray(w * h) { if (it % w < 400) 0xFFC82828.toInt() else if (correa(it)) 0xFF101010.toInt() else 0xFF28B428.toInt() }; val a = ByteArray(w * h) { if (it % w < 400 || correa(it)) -1 else 0 }; val c = CutColor.of(px, a, w, h)
        for (x in listOf(408, 412, 420, 500, 690)) { val q = junta(px, c, 100 * w + x); assertTrue(r(q) < 70, "$x ${q.toUInt().toString(16)}") }; assertEquals(0, c.band[30 * w + 600].toInt(), "lejos, la foto tal cual") }

    private fun androidx.compose.ui.graphics.PixelMap.en(o: Offset) = this[o.x.toInt(), o.y.toInt()]
    /** Con el color limpio puesto, al pintar se ve la foto y no una mancha del color de al lado; y al soltar sigue. */
    @Test fun alPintarSeVeLaFoto() { val jersey = CutMask(CutStep(silueta), 1000, 900).lasso(listOf(0f, 0.68f, 1f, 0.68f, 1f, 1f, 0f, 1f), true)!!; val d = recorta(diseno(), jersey); en(Screen.Design(d.id)) { elige(); abreRecorte(); toca("recorte-h-edge"); toca("recorte-limpiar"); toca("recorte-h-brush"); toca("recorte-ver"); Thread.sleep(1500); waitForIdle()
        val n = onNodeWithTag("recorte-dibujo"); fun azul(t: String) { val c = n.captureToImage().toPixelMap().en(punto(0.445f, 0.85f)); assertTrue(c.blue > c.red + 0.15f, "$t $c") }
        val a = punto(0.445f, 0.78f); val b = punto(0.445f, 0.92f); n.performTouchInput { down(a); repeat(8) { advanceEventTime(16); moveTo(a + (b - a) * ((it + 1) / 8f)) } }; waitForIdle(); Thread.sleep(700); waitForIdle(); val x = n.captureToImage().toPixelMap(); val c = x.en(punto(0.445f, 0.85f)); assertTrue(c.blue > c.red + 0.15f, "pintando $c")
        n.performTouchInput { up() }; waitForIdle(); azul("al soltar"); Thread.sleep(1500); waitForIdle(); azul("después") } }

    /** Al arrastrar el borde y soltar, con pausa, el color se vuelve a limpiar con el borde nuevo. */
    @Test fun alSoltarElBordeSeLimpiaElNuevo() { val d = recorta(diseno()); en(Screen.Design(d.id), px = 2f) { elige(); abreRecorte(); toca("recorte-h-edge"); toca("recorte-limpiar"); toca("recorte-ver"); val lienzo = onNodeWithTag("recorte-dibujo"); fun verde(): Int { val p = lienzo.captureToImage().toPixelMap(); var k = 0; for (y in 0 until p.height) for (x in 0 until p.width) { val c = p[x, y]; if (c.green > c.red + 0.06f && c.green > c.blue + 0.06f) k++ }; return k }
        Thread.sleep(1000); waitForIdle(); val antes = verde(); val m = onNodeWithTag("recorte-borde"); m.performScrollTo(); fun valor() = onNodeWithTag("recorte-borde-valor").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString("") { it.text }.filter(Char::isDigit).toIntOrNull() ?: 0
        m.performTouchInput { down(center) }; var k = 0; while (valor() < 18 && k++ < 80) { m.performTouchInput { advanceEventTime(16); moveBy(Offset(2f, 0f)) }; waitForIdle() }; assertTrue(valor() in 18..22, "${valor()}"); Thread.sleep(700); waitForIdle(); val durante = verde(); m.performTouchInput { up() }; waitForIdle(); Thread.sleep(1500); waitForIdle(); val luego = verde()
        assertTrue(durante > antes + 200 && luego < durante / 3, "$antes $durante $luego") } }

    /** Sigue puesto tras el lazo, al revés y un bloqueo a medias. */
    @Test fun sigueConLazoAlRevesYBloqueo() { val k = CutDesk("x", Designs.image(DesignPage(100, 100), "foto-1.png", 1000, 900)); k.open(CutStep(silueta)); k.push(k.now, true); k.push(CutStep(ancha)); assertTrue(k.now.clean); k.settle(CutStep(silueta)); assertTrue(k.now.clean); k.rest(); k.wake(); assertTrue(k.now.clean); k.edge(CutEdge(0.01f)); k.unedge(); assertTrue(k.now.clean); while (k.canUndo) k.undo(); assertTrue(!k.now.clean)
        val d = recorta(diseno(), ancha); en(Screen.Design(d.id)) { elige(); abreRecorte(); toca("recorte-h-edge"); toca("recorte-limpiar"); toca("recorte-h-lasso"); rodea(0.05f to 0.05f, 0.2f to 0.05f, 0.2f to 0.2f, 0.05f to 0.2f); nada("recorte-haciendo"); toca("recorte-invertir"); nada("recorte-haciendo"); toca("recorte-h-edge"); onNodeWithTag("recorte-limpiar").assertIsSelected(); toca("recorte-usar"); espera("diseno-lienzo") }; assertTrue(DesignImages.cutFile(d.id, disco(d.id).page.item(1)!!.image!!)!!.clean) }

    /** Se pega con el color limpio también. */
    @Test fun alPegarSigueLimpio() { val d = diseno(); val f = PhotoCuts.write(DesignProjects.dir(d.id), ancha, true)!!; val i = d.page.item(1)!!.cutTo(f, CutBox.of(ancha)!!); CutClip.copy(DesignProjects.dir(d.id), i); val fin = System.currentTimeMillis() + 15_000; while (CutClip.state.value.clip?.item?.cut != f && System.currentTimeMillis() < fin) Thread.sleep(20)
        val o = diseno(); val r = CutClip.bring(CutClip.state.value.clip!!, DesignProjects.dir(o.id), "foto-77.png", 48_000_000).getOrThrow(); assertEquals(true, DesignImages.cutFile(o.id, r)!!.clean); val v = verdes(DesignImages.load(o.id, r, 1000)!!); assertTrue(v < 150, "solo el fondo encerrado entre la mano y el pantalón: $v") }

    private fun montaje(cut: ZoneArea?): PhotoProject { val p = PhotoProjects.create(archivo(tarde()), "Tarde", 1000).getOrThrow(); val b = PhotoProjects.bringBack(p.id, archivo(retrato())).getOrThrow(); val hoja = PhotoLayers.page(1200, 900); val i = Designs.image(hoja, b.file, b.w, b.h).copy(id = 1); val f = cut?.let { PhotoCuts.write(PhotoProjects.path(p.id, "").trimEnd('/'), it) }
        return p.copy(history = p.history.push(PhotoEdit(layers = hoja.copy(items = listOf(if (cut == null) i else i.cutTo(f, CutBox.of(cut)!!)))))).also { PhotoProjects.save(it).getOrThrow() } }

    @Test fun capturas() { Assume.assumeTrue(System.getenv("SIN_CAPTURAS") == null)
        fun SkikoComposeUiTest.foto(n: String) { Thread.sleep(400); waitForIdle(); File(out, "$n.png").writeBytes(Image.makeFromBitmap(onAllNodes(isRoot())[0].captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        for ((w, alto, letra, tema) in listOf(listOf(320, 568, 1f, "emerald"), listOf(430, 932, 1f, "obsidian"), listOf(320, 568, 2f, "sage"), listOf(430, 932, 2f, "emerald"))) { val n = "${w}_${((letra as Float) * 100).toInt()}"; val p = montaje(ancha)
            en(Screen.PhotoProject(p.id), w as Int, alto as Int, letra, tema as String, 2f) { espera("editor-vista"); irACapas(); toca("editor-capa-1"); foto("${n}_0_antes"); abreRecorte(); repeat(20) { toca("recorte-tamano-menos") }; onNodeWithTag("recorte-tamano").performScrollTo(); val a = punto(0.6f, 0.45f); val b = punto(0.68f, 0.6f)
                onNodeWithTag("recorte-dibujo").performTouchInput { down(a); repeat(6) { advanceEventTime(16); moveTo(a + (b - a) * ((it + 1) / 6f)) } }; foto("${n}_1_lupa"); onNodeWithTag("recorte-dibujo").performTouchInput { up() }; waitForIdle(); toca("recorte-deshacer")
                repeat(2) { onNodeWithTag("recorte-panel").performTouchInput { swipeDown() } }; waitForIdle(); toca("recorte-h-edge"); toca("recorte-ver"); foto("${n}_4_sucio"); toca("recorte-limpiar"); foto("${n}_2_limpio"); toca("recorte-usar"); espera("editor-vista"); foto("${n}_3_despues") } } }
}
