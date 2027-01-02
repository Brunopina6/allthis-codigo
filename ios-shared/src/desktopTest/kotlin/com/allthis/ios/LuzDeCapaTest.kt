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
import androidx.compose.ui.semantics.SemanticsProperties
import com.allthis.ios.ui.lightFor
import com.allthis.ios.data.LightMatch
import com.allthis.ios.data.*
import com.allthis.ios.ui.DesignDraw
import com.allthis.ios.ui.DesignExport
import com.allthis.ios.ui.DesignExportRequest
import com.allthis.ios.ui.DesignImages
import com.allthis.ios.ui.ItemTool
import com.allthis.ios.ui.LayerInk
import com.allthis.ios.ui.tools
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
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
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Fotomontaje, bloque M3: luz y color propios de cada foto puesta encima. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class LuzDeCapaTest {
    private val out = File(System.getenv("ALLTHIS_CAPTURAS_ALLEDIT")?.let { "$it/luz" } ?: "build/capturas-luz").apply { mkdirs() }
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-luz").toFile().path); PhotoEngine.failWith = null; AppDisk.fakeSpace = null; VideoEngine.fake = VideoFicticio() }
    @After fun luego() { VideoEngine.fake = null; Device.photo = null; PhotoExporter.states.value.keys.forEach(PhotoExporter::forget) }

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

    private fun montaje(cut: ZoneArea?): PhotoProject { val p = PhotoProjects.create(archivo(tarde()), "Tarde", 1000).getOrThrow(); val b = PhotoProjects.bringBack(p.id, archivo(retrato())).getOrThrow(); val hoja = PhotoLayers.page(1200, 900); val i = Designs.image(hoja, b.file, b.w, b.h).copy(id = 1); val f = cut?.let { PhotoCuts.write(PhotoProjects.path(p.id, "").trimEnd('/'), it) }
        return p.copy(history = p.history.push(PhotoEdit(layers = hoja.copy(items = listOf(if (cut == null) i else i.cutTo(f, CutBox.of(cut)!!)))))).also { PhotoProjects.save(it).getOrThrow() } }
    private fun capas(p: PhotoProject) = PhotoProjects.load(p.id).also { assertNull(it.problem) }.project!!.history.current
    private val noche = ItemLight(exposure = -0.6f, contrast = 0.1f, saturation = -0.2f, warmth = 0.5f, tint = 0.3f)
    private fun lisa(c: Int) = BufferedImage(40, 40, BufferedImage.TYPE_INT_RGB).also { val g = it.createGraphics(); g.color = Color(c); g.fillRect(0, 0, 40, 40); g.dispose() }
    /** El diseño de una sola foto, dibujado sobre [fondo] (null = nada). */
    private fun pinta(im: BufferedImage, fondo: Long?, f: DesignItem.() -> DesignItem): BufferedImage { var r: BufferedImage? = null; runSkikoComposeUiTest(Size(100f, 100f), Density(1f)) { setContent { }; waitForIdle(); val pag = DesignPage(100, 100).copy(background = fondo, items = listOf(DesignItem(1, DesignKind.IMAGE, 50f, 50f, 60f, 60f, file = "a.png", fileW = im.width, fileH = im.height).f()))
        val img = im.toComposeImageBitmap(); val b = DesignDraw.bitmap(pag, 100, 100, false, { img }) { error("sin textos") }; val m = b.toPixelMap(); r = BufferedImage(100, 100, BufferedImage.TYPE_INT_ARGB).also { o -> for (y in 0 until 100) for (x in 0 until 100) o.setRGB(x, y, m[x, y].toArgb()) } }; return r!! }
    private fun lejos(a: Int, b: Int) = listOf(0, 8, 16, 24).maxOf { abs((a shr it and 255) - (b shr it and 255)) }

    // ---- las cuentas

    /** Los mismos números que da la foto de debajo con los mismos ajustes. */
    @Test fun igualQueLaDeDebajo() { for (c in listOf(0x808080, 0xD04020, 0x2060A0, 0x101010, 0xF0F0E0)) for (l in listOf(noche, ItemLight(exposure = 1f), ItemLight(contrast = -0.7f), ItemLight(saturation = -1f), ItemLight(warmth = -1f, tint = 1f))) { val e = PhotoEdit(exposure = l.exposure, contrast = l.contrast, saturation = l.saturation, warmth = l.warmth, tone = PhotoTone(tint = l.tint))
        val (r, g, b) = PhotoColor.apply(PhotoColor.matrix(e), (c shr 16 and 255) / 255f, (c shr 8 and 255) / 255f, (c and 255) / 255f); val debe = Color((r * 255).roundToInt(), (g * 255).roundToInt(), (b * 255).roundToInt()).rgb; val sale = pinta(lisa(c), 0xFFFFFFFF) { copy(light = l) }.getRGB(50, 50); assertTrue(lejos(debe, sale) <= 2, "${Integer.toHexString(debe)} ${Integer.toHexString(sale)} $l") } }

    private val curvas = ItemLight(exposure = -0.3f, saturation = 0.2f, warmth = 0.3f, highlights = -0.8f, shadows = 0.9f, whites = -0.5f, blacks = 0.6f, curve = CurveStart.SOFT.points, red = CurveStart.FADED.points, blue = CurveStart.OPEN.points)

    /** Altas luces, sombras, blancos, negros y curvas: el mismo color que da la foto de debajo, en toda la escala y en cada mando por separado. */
    @Test fun lasCurvasIgualQueLaDeDebajo() { val out = FloatArray(3); val l = listOf(curvas, ItemLight(highlights = -1f), ItemLight(highlights = 1f), ItemLight(shadows = 1f), ItemLight(shadows = -1f), ItemLight(whites = 1f), ItemLight(whites = -1f), ItemLight(blacks = 1f), ItemLight(blacks = -1f), ItemLight(green = CurveStart.STRONG.points))
        for (x in l) { val m = ToneMap.of(x.edit())!!; val cambia = (0..255 step 15).count { v -> for (c in listOf(v * 0x010101, (v shl 16) or 0x4080, ((255 - v) shl 16) or (v shl 8) or 0x30)) { val (r, g, b) = PhotoColor.apply(PhotoColor.matrix(x.edit()), (c shr 16 and 255) / 255f, (c shr 8 and 255) / 255f, (c and 255) / 255f); m.apply(r.coerceIn(0f, 1f), g.coerceIn(0f, 1f), b.coerceIn(0f, 1f), out)
            val debe = Color((out[0] * 255).roundToInt(), (out[1] * 255).roundToInt(), (out[2] * 255).roundToInt()).rgb; val sale = pinta(lisa(c), 0xFFFFFFFF) { copy(light = x) }.getRGB(50, 50); assertTrue(lejos(debe, sale) <= 2, "${Integer.toHexString(c)}: ${Integer.toHexString(debe)} ${Integer.toHexString(sale)} $x") }
            lejos(pinta(lisa(v * 0x010101), 0xFFFFFFFF) { copy(light = x) }.getRGB(50, 50), Color(v * 0x010101).rgb) > 3 }; assertTrue(cambia > 2, "$x no se nota") } }

    @Test fun lasCurvasSeGuardan() { assertEquals(curvas, curvas.sane()); assertEquals(curvas, curvas.with(curvas.tone())); assertTrue(curvas.curved && !noche.curved && noche.lines() == null); assertEquals(ItemLight(highlights = 1f, shadows = -1f, whites = 1f), ItemLight(highlights = 7f, shadows = -7f, whites = 3f, blacks = Float.NaN, curve = listOf(CurvePoint(0f, 0f))).sane())
        val p = montaje(silueta); val q = p.copy(history = p.history.push(p.history.current.let { e -> e.copy(layers = e.layers!!.edit(1) { it.copy(light = curvas) }) })); PhotoProjects.save(q).getOrThrow(); assertEquals(curvas, capas(p).layers!!.items.single().light) }

    @Test fun soloCambiaLaFoto() { val c = lisa(0x808080); val sin = pinta(c, 0xFF336699) { this }; val con = pinta(c, 0xFF336699) { copy(light = ItemLight(exposure = 1f)) }; assertEquals(sin.getRGB(5, 5), con.getRGB(5, 5)); assertTrue(lejos(sin.getRGB(50, 50), con.getRGB(50, 50)) > 60)
        // Ni la sombra ni el contorno cambian de color, y lo que está medio transparente sigue igual de transparente.
        val borde: DesignItem.() -> DesignItem = { copy(edge = 0.1f, edgeColor = 0xFF20C020) }; val b = pinta(c, 0xFFFFFFFF) { borde().copy(light = noche) }; assertTrue(lejos(0xFF20C020.toInt(), b.getRGB(17, 50)) <= 2); val medio = pinta(c, null) { copy(opacity = 0.5f, light = ItemLight(exposure = 1f)) }; assertTrue(abs((medio.getRGB(50, 50) ushr 24) - 128) <= 2); assertEquals(0, medio.getRGB(5, 5) ushr 24) }

    /** Donde el recorte quitó el fondo no aparece nada, aunque la luz esté al máximo. */
    @Test fun loRecortadoSigueSinVerse() { val im = BufferedImage(40, 40, BufferedImage.TYPE_INT_ARGB).also { val g = it.createGraphics(); g.color = Color(0x808080); g.fillRect(0, 0, 20, 40); g.color = Color(0x80, 0x80, 0x80, 0x80); g.fillRect(20, 0, 10, 40); g.dispose() }
        for (l in listOf(ItemLight(exposure = 2f, contrast = -1f), ItemLight(contrast = 1f), noche, curvas, ItemLight(blacks = 1f))) { val sin = pinta(im, null) { this }; val con = pinta(im, null) { copy(light = l) }; for (x in listOf(30, 57, 75)) assertEquals(sin.getRGB(x, 50) ushr 24, con.getRGB(x, 50) ushr 24, "$x $l") } }

    @Test fun limitesYGuardado() { assertNull(ItemLight().sane()); assertNull(ItemLight(Float.NaN, Float.POSITIVE_INFINITY).sane()); assertEquals(ItemLight(2f, -1f, 1f, 1f, -1f), ItemLight(9f, -9f, 9f, 9f, -9f).sane()); val i = DesignItem(1, DesignKind.IMAGE, 0f, 0f, 9f, 9f, file = "a.png", fileW = 9, fileH = 9, light = noche)
        assertEquals(noche, Designs.sane(i).light); assertNull(Designs.sane(i.copy(file = null)).light); assertNull(Designs.sane(i.copy(kind = DesignKind.SHAPE)).light); assertTrue(i.fresh && !i.copy(light = null).fresh); assertTrue(ItemTool.LIGHT in i.tools() && ItemTool.LIGHT in i.tools(mixes = false) && ItemTool.LIGHT !in i.copy(file = null).tools()); assertTrue(ItemTool.LIGHT !in DesignItem(1, DesignKind.TEXT, 0f, 0f, 9f, 9f, text = "a").tools())
        assertNull(ItemLight(exposure = 0.1f + 0.1f + 0.1f - 0.1f - 0.1f - 0.1f).sane())
        // La foto nueva lo conserva; un recorte copiado con otra luz ya no es el mismo.
        assertEquals(noche, i.with(DesignImage("b.png", 5, 5)).light)
        val p = montaje(silueta); val q = p.copy(history = p.history.push(p.history.current.let { e -> e.copy(layers = e.layers!!.edit(1) { it.copy(light = noche) }) })); PhotoProjects.save(q).getOrThrow(); assertEquals(noche, capas(p).layers!!.items.single().light); assertEquals(5, q.needs); assertTrue(File(PhotoProjects.path(p.id, "")).listFiles()!!.filter { it.extension == "json" }.any { Regex("\"version\"\\s*:\\s*5\\b").containsMatchIn(it.readText()) }) }

    // ---- la pantalla

    private fun en(s: Screen, w: Int = 390, alto: Int = 844, letra: Float = 1f, tema: String = "emerald", px: Float = 1f, block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) {
        val store = Store().apply { update { it.copy(themeKey = tema, animationsOn = false) } }; setContent { EnHiloInterfaz { AllThisIosApp(store, s) } }; waitForIdle(); block() }
    private fun SkikoComposeUiTest.hay(t: String) = onAllNodesWithTag(t).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.espera(t: String) = waitUntil(timeoutMillis = 15_000) { hay(t) }
    private fun SkikoComposeUiTest.toca(t: String) { val n = onNodeWithTag(t); runCatching { n.performScrollTo() }; n.performClick(); waitForIdle() }
    /** Una ficha está en una fila que va de lado, y llegar a ella solo mueve esa fila: antes se lleva el panel hasta [junto]. */
    private fun SkikoComposeUiTest.ficha(t: String, junto: String) { onNodeWithTag(junto).performScrollTo(); waitForIdle(); onNodeWithTag(t).performScrollTo().assertIsDisplayed().performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.pon(t: String, v: Float) { val n = onNodeWithTag(t); runCatching { n.performScrollTo() }; n.performSemanticsAction(SemanticsActions.SetProgress) { it(v) }; waitForIdle() }

    /** Las curvas de una capa, con el mismo editor que la foto: una hecha, un punto con el dedo y deshacer, y la foto de debajo no cambia. */
    @Test fun lasCurvasEnPantalla() { val p = montaje(silueta); fun luz() = capas(p).layers!!.items.single().light
        en(Screen.PhotoProject(p.id)) { espera("editor-vista"); irACapas(); toca("editor-capa-1"); toca("diseno-h-light"); pon("diseno-luz-shadows", 0.5f); pon("diseno-luz-highlights", -0.5f); assertEquals(ItemLight(highlights = -0.5f, shadows = 0.5f), luz())
            ficha("diseno-luz-parte-curves", "diseno-luz-igualar"); assertFalse(hay("diseno-luz-shadows")); ficha("editor-curva-lista-soft", "diseno-luz-quitar"); assertEquals(CurveStart.SOFT.points, luz()!!.curve); ficha("editor-curva-red", "diseno-luz-igualar"); ficha("editor-punto-anadir", "diseno-luz-quitar"); assertEquals(3, luz()!!.red.size)
            onNodeWithTag("editor-curva").performScrollTo(); val antes = luz()!!; onNodeWithTag("editor-curva").performTouchInput { down(Offset(width / 2f, height / 2f)); moveBy(Offset(0f, -12f)); moveBy(Offset(0f, -12f)); up() }; waitForIdle(); val y = luz()!!.red[1].y; assertTrue(y > 0.55f, "$y")
            toca("editor-deshacer"); assertEquals(antes, luz()); val e = capas(p); assertEquals(PhotoTone(), e.tone); toca("diseno-luz-quitar"); assertNull(luz()); toca("editor-deshacer"); assertEquals(antes, luz()) } }

    /** Mover, dar un paso, quitar uno, quitar todos y deshacer: cada cosa es un solo paso y queda guardada. */
    @Test fun enElEditorDeFotos() { val p = montaje(silueta); fun luz() = capas(p).layers!!.items.single().light;
        en(Screen.PhotoProject(p.id)) { espera("editor-vista"); irACapas(); toca("editor-capa-1"); toca("diseno-h-light"); onNodeWithTag("diseno-luz-quitar").assertIsNotEnabled(); pon("diseno-luz-exposure", -1f); assertEquals(ItemLight(exposure = -1f), luz()); onNodeWithTag("diseno-luz-exposure-valor").assertTextEquals("−50")
        toca("diseno-luz-warmth-mas"); assertEquals(0.05f, luz()!!.warmth, 0.001f); toca("diseno-luz-exposure-quitar"); assertEquals(0f, luz()!!.exposure); toca("diseno-luz-quitar"); assertNull(luz()); toca("editor-deshacer"); assertEquals(0.05f, luz()!!.warmth, 0.001f); toca("editor-deshacer"); assertEquals(-1f, luz()!!.exposure); repeat(2) { toca("editor-deshacer") }; assertNull(luz()); toca("editor-rehacer"); assertEquals(ItemLight(exposure = -1f), luz())
        toca("editor-listo"); toca("diseno-h-content"); assertTrue(hay("diseno-cambiar-luz")) }; assertTrue(PhotoProjects.intact(p)) }

    /** Lo exportado lleva la misma luz: el jersey cambia y la foto de detrás no. */
    @Test fun saleAlExportar() { val p = montaje(silueta); fun sale(): BufferedImage { val q = PhotoProjects.load(p.id).project!!; var r: BufferedImage? = null; runSkikoComposeUiTest(Size(100f, 100f), Density(1f)) { var ink: LayerInk? = null; setContent { ink = LayerInk(LocalFontFamilyResolver.current) }; waitForIdle(); val o = runBlocking { PhotoExport.render(q, ExportSize.FULL, ExportQuality.HIGH, ink = ink) }; assertNull(o.error); r = ImageIO.read(File(o.path!!)) }; return r!! }
        val uno = sale(); en(Screen.PhotoProject(p.id)) { espera("editor-vista"); irACapas(); toca("editor-capa-1"); toca("diseno-h-light"); pon("diseno-luz-saturation", -1f) }; val dos = sale(); val i = capas(p).layers!!.items.single(); val k = uno.width / capas(p).layers!!.width.toFloat(); val x = (i.x * k).toInt(); val y = (i.y * k).toInt()
        val c = dos.getRGB(x, y); assertTrue(abs((c shr 16 and 255) - (c and 255)) < 12, "el jersey, en gris"); assertTrue(lejos(uno.getRGB(x, y), c) > 60); for ((a, b) in listOf(10 to 10, uno.width - 10 to uno.height - 10)) assertTrue(lejos(uno.getRGB(a, b), dos.getRGB(a, b)) < 8, "$a $b") }

    @Test fun enUnDiseno() { val d = DesignProjects.create("Montaje", 1080, 1080, 1000).getOrThrow(); val img = DesignProjects.addImage(d.id, archivo(retrato())).getOrThrow(); DesignProjects.save(d.copy(history = d.history.push(d.page.copy(items = listOf(Designs.image(d.page, img.file, img.width, img.height).copy(id = 1)))))).getOrThrow()
        fun luz() = DesignProjects.load(d.id).project!!.page.items.single().light;
        en(Screen.Design(d.id)) { espera("diseno-lienzo"); val s = onNodeWithTag("diseno-lienzo").fetchSemanticsNode().size; onNodeWithTag("diseno-lienzo").performTouchInput { click(Offset(s.width / 2f, s.height / 2f)) }; waitForIdle(); espera("diseno-elegido"); toca("diseno-h-light"); pon("diseno-luz-contrast", 0.5f); assertEquals(ItemLight(contrast = 0.5f), luz()); toca("diseno-deshacer"); assertNull(luz())
            ficha("diseno-luz-parte-curves", "diseno-luz-que"); ficha("editor-curva-lista-open", "diseno-luz-quitar"); assertEquals(ItemLight(curve = CurveStart.OPEN.points), luz()); toca("diseno-deshacer"); assertNull(luz()) } }

    // ---- igualar con la foto de debajo

    private fun mira(im: BufferedImage) = LightMatch.look(im.getRGB(0, 0, im.width, im.height, null, 0, im.width))!!
    /** [im] con la luz [l], por la misma cuenta que usa el dibujo. */
    private fun con(im: BufferedImage, l: ItemLight) = BufferedImage(im.width, im.height, BufferedImage.TYPE_INT_RGB).also { o -> val m = l.matrix(); for (y in 0 until im.height) for (x in 0 until im.width) { val c = im.getRGB(x, y); val (r, g, b) = PhotoColor.apply(m, (c shr 16 and 255) / 255f, (c shr 8 and 255) / 255f, (c and 255) / 255f); o.setRGB(x, y, Color(r.coerceIn(0f, 1f), g.coerceIn(0f, 1f), b.coerceIn(0f, 1f)).rgb) } }

    /** La misma foto con otra luz: la propuesta la acerca siempre, y si no hay diferencia no propone nada. */
    @Test fun laPropuestaAcerca() { val f = BufferedImage(200, 180, BufferedImage.TYPE_INT_RGB).also { val g = it.createGraphics(); g.drawImage(retrato(), 0, 0, 200, 180, null); g.dispose() }; val a = mira(f); assertNull(LightMatch.match(a, a))
        fun dist(p: BufferedImage, q: BufferedImage): Double { var s = 0L; for (y in 0 until p.height) for (x in 0 until p.width) { val c = p.getRGB(x, y); val d = q.getRGB(x, y); for (n in listOf(0, 8, 16)) s += abs((c shr n and 255) - (d shr n and 255)) }; return s / (p.width * p.height * 3.0) }
        for (l in listOf(ItemLight(exposure = -1f), ItemLight(exposure = 0.7f), ItemLight(warmth = 0.9f), ItemLight(warmth = -0.9f), ItemLight(exposure = -0.8f, warmth = 0.7f), ItemLight(tint = 0.9f), ItemLight(contrast = -0.7f))) { val otra = con(f, l); val p = assertNotNull(LightMatch.match(a, mira(otra)), "$l"); val antes = dist(f, otra); val queda = dist(con(f, p), otra); assertTrue(queda < antes * 0.8, "$l -> $p: $antes $queda")
            // Hacia el lado bueno, y sin pasarse.
            if (l.exposure != 0f) assertTrue(p.exposure * l.exposure > 0 && abs(p.exposure) < abs(l.exposure) * 1.1f, "$l $p"); if (abs(l.warmth) > 0.8f) assertTrue(p.warmth * l.warmth > 0, "$l $p"); if (l.contrast != 0f) assertTrue(p.contrast < -0.1f, "$l $p") } }

    /** Con fotos raras no salen números imposibles, y lo transparente no cuenta. */
    @Test fun laPropuestaNoSeRompe() { assertNull(LightMatch.look(IntArray(0))); assertNull(LightMatch.look(IntArray(900) { 0x00FFFFFF })); val todas = listOf(0x000000, 0xFFFFFF, 0x808080, 0xFF0000, 0x0000FF, 0x00FF00).map { mira(lisa(it)) } + mira(retrato()) + mira(tarde())
        for (a in todas) for (b in todas) LightMatch.match(a, b)?.let { l -> assertEquals(l, l.sane()); assertTrue(listOf(l.exposure, l.contrast, l.warmth, l.tint).all { it.isFinite() }); assertEquals(0f, l.saturation) }
        val solo = IntArray(1600) { if (it % 2 == 0) 0xFF808080.toInt() else 0x00FFFFFF }; assertEquals(mira(lisa(0x808080)).mean, LightMatch.look(solo)!!.mean, 1e-9) }

    private fun SkikoComposeUiTest.iguala() { toca("diseno-luz-igualar"); espera("diseno-luz-dicho") }
    private fun SkikoComposeUiTest.dice(t: String) = onNodeWithTag("diseno-luz-dicho").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString("") { it.text }.let { assertTrue(t in it, it) }

    /** Un solo paso, respeta la saturación, repetirlo no apunta otro y la foto de debajo no se toca. */
    @Test fun igualarEnElEditor() { val p = montaje(silueta); fun luz() = capas(p).layers!!.items.single().light
        var l: ItemLight? = null; val era = File(PhotoProjects.path(p.id, p.history.current.layers!!.items.single().file!!)).readBytes()
        en(Screen.PhotoProject(p.id)) { espera("editor-vista"); irACapas(); toca("editor-capa-1"); toca("diseno-h-light"); pon("diseno-luz-saturation", -0.5f); iguala(); dice("propuesta"); l = luz(); assertEquals(-0.5f, l!!.saturation); assertTrue(l!!.warmth > 0.1f && l!!.exposure < -0.1f, "$l")
            iguala(); dice("Ya tiene puesta"); assertEquals(l, luz()); toca("editor-deshacer"); assertEquals(ItemLight(saturation = -0.5f), luz()); waitForIdle(); assertTrue(!hay("diseno-luz-dicho")); toca("editor-rehacer"); assertEquals(l, luz()); repeat(2) { toca("editor-deshacer") }; assertNull(luz()) }
        assertTrue(PhotoProjects.intact(p)); assertTrue(File(PhotoProjects.path(p.id, p.history.current.layers!!.items.single().file!!)).readBytes().contentEquals(era)); assertTrue(File(AppDisk.caches()).listFiles().orEmpty().none { it.name.startsWith("luz-") }) }

    /** Las altas luces, las sombras y las curvas puestas a mano no se pierden, y se dice. */
    @Test fun igualarRespetaLasCurvas() { val p = montaje(silueta); fun luz() = capas(p).layers!!.items.single().light
        val mia = ItemLight(saturation = 0.2f, shadows = 0.4f, curve = CurveStart.SOFT.points)
        PhotoProjects.save(p.copy(history = p.history.push(p.history.current.let { e -> e.copy(layers = e.layers!!.edit(1) { it.copy(light = mia) }) }))).getOrThrow()
        en(Screen.PhotoProject(p.id)) { espera("editor-vista"); irACapas(); toca("editor-capa-1"); toca("diseno-h-light"); iguala(); dice("siguen puestos"); val l = luz()!!; assertEquals(mia, l.copy(exposure = 0f, contrast = 0f, warmth = 0f, tint = 0f)); assertNotEquals(mia, l); toca("editor-deshacer"); assertEquals(mia, luz()) } }

    /** El recorte no cambia la propuesta: se mira la foto entera. */
    @Test fun igualarMiraLaFotoEntera() { fun sale(c: ZoneArea?): ItemLight? { val p = montaje(c); val e = capas(p); return runBlocking { lightFor(p, e, e.layers!!.items.single()) }.getOrThrow() }; assertEquals(assertNotNull(sale(null)), sale(silueta)) }

    /** Con la misma foto encima y debajo no cambia nada; si falta el archivo, lo dice y tampoco. */
    @Test fun igualarCuandoNoHayNadaQueHacer() { val p = PhotoProjects.create(archivo(retrato()), "Igual", 1000).getOrThrow(); val b = PhotoProjects.bringBack(p.id, archivo(retrato())).getOrThrow(); val hoja = PhotoLayers.page(1000, 900); PhotoProjects.save(p.copy(history = p.history.push(PhotoEdit(layers = hoja.copy(items = listOf(Designs.image(hoja, b.file, b.w, b.h).copy(id = 1))))))).getOrThrow(); fun luz() = capas(p).layers!!.items.single().light
        en(Screen.PhotoProject(p.id)) { espera("editor-vista"); irACapas(); toca("editor-capa-1"); toca("diseno-h-light"); iguala(); dice("ya se parece"); assertNull(luz()); assertTrue(File(PhotoProjects.path(p.id, b.file)).renameTo(File(AppDisk.temp(), "fuera.png"))); iguala(); dice("No se ha podido comparar"); assertNull(luz()); onNodeWithTag("diseno-luz-igualar").assertIsEnabled() } }

    /** Pulsa y, con la comparación parada, hace [f]; luego la deja seguir. */
    private fun SkikoComposeUiTest.mientras(f: () -> Unit) { val puerta = CompletableDeferred<Unit>(); val dentro = CompletableDeferred<Unit>(); val turno = CoroutineScope(Dispatchers.Default).launch { PhotoRenders.one { dentro.complete(Unit); puerta.await() } }
        try { runBlocking { withTimeout(15_000) { dentro.await() } }; toca("diseno-luz-igualar"); onNodeWithTag("diseno-luz-igualar").assertIsNotEnabled(); f() } finally { puerta.complete(Unit); runBlocking { turno.join() } } }
    private fun SkikoComposeUiTest.libre() = waitUntil(timeoutMillis = 15_000) { onAllNodesWithTag("diseno-luz-igualar").fetchSemanticsNodes().singleOrNull()?.config?.contains(SemanticsProperties.Disabled) == false }

    /** Lo que se hace mientras compara manda: ni pisa un mando, ni se pierde «Rehacer», ni va a otro sitio. */
    @Test fun loHechoMientrasComparaManda() { val p = montaje(silueta); fun luz() = capas(p).layers!!.items.single().light
        en(Screen.PhotoProject(p.id)) { espera("editor-vista"); irACapas(); toca("editor-capa-1"); toca("diseno-h-light"); pon("diseno-luz-contrast", 0.5f)
            mientras { pon("diseno-luz-exposure", -1f) }; libre(); assertEquals(ItemLight(exposure = -1f, contrast = 0.5f), luz()); dice("mientras se comparaba")
            mientras { toca("editor-deshacer") }; libre(); assertEquals(ItemLight(contrast = 0.5f), luz()); toca("editor-rehacer"); assertEquals(ItemLight(exposure = -1f, contrast = 0.5f), luz())
            // Salir de la herramienta también la cancela.
            mientras { toca("editor-listo") }; waitForIdle(); Thread.sleep(800); waitForIdle(); assertEquals(ItemLight(exposure = -1f, contrast = 0.5f), luz()) } }

    /** Con el dedo aún en el mando cuando llega la propuesta: el gesto sigue, queda en un paso y se dice por qué no se ha puesto. */
    @Test fun conElDedoPuestoManda() { val p = montaje(silueta); fun luz() = capas(p).layers!!.items.single().light
        en(Screen.PhotoProject(p.id)) { espera("editor-vista"); irACapas(); toca("editor-capa-1"); toca("diseno-h-light"); val m = onNodeWithTag("diseno-luz-exposure")
            mientras { m.performScrollTo(); m.performTouchInput { down(center); moveBy(Offset(-30f, 0f)); moveBy(Offset(-20f, 0f)) }; waitForIdle(); assertNull(luz()) }; libre(); assertNull(luz())
            m.performTouchInput { moveBy(Offset(-10f, 0f)) }; waitForIdle(); dice("mientras se comparaba"); m.performTouchInput { up() }; waitForIdle(); val l = luz()!!; assertTrue(l.exposure < 0f); assertEquals(ItemLight(exposure = l.exposure), l); toca("editor-deshacer"); assertNull(luz()) } }

    /** Deshacer un movimiento mientras compara, sin tocar la luz, también la descarta: «Rehacer» sigue ahí. */
    @Test fun deshacerOtraCosaMientrasCompara() { val p = montaje(silueta); val x = capas(p).layers!!.items.single().x; PhotoProjects.save(p.copy(history = p.history.push(p.history.current.let { e -> e.copy(layers = e.layers!!.edit(1) { it.copy(x = x + 90f) }) }))).getOrThrow(); fun i() = capas(p).layers!!.items.single()
        en(Screen.PhotoProject(p.id)) { espera("editor-vista"); irACapas(); toca("editor-capa-1"); toca("diseno-h-light"); mientras { toca("editor-deshacer") }; libre(); assertEquals(x, i().x); assertNull(i().light); toca("editor-rehacer"); assertEquals(x + 90f, i().x); assertNull(i().light) } }

    /** En el editor también cuenta lo editado debajo. */
    @Test fun igualarConLaDeDebajoOscura() { val p = montaje(silueta); val e = capas(p); val oscura = e.copy(exposure = -1.5f); fun sale(a: PhotoEdit) = runBlocking { lightFor(p, a, a.layers!!.items.single()) }.getOrThrow()
        val debe = sale(oscura); assertNotEquals(sale(e), debe); PhotoProjects.save(p.copy(history = p.history.push(oscura))).getOrThrow()
        en(Screen.PhotoProject(p.id)) { espera("editor-vista"); irACapas(); toca("editor-capa-1"); toca("diseno-h-light"); iguala(); assertEquals(debe, capas(p).layers!!.items.single().light) } }

    /** Lo transparente de un PNG puesto encima no cuenta ni como blanco ni como negro. */
    @Test fun igualarUnPngConTransparencia() { val im = retrato(); val medio = im.getSubimage(0, 0, 500, 900); val hueco = BufferedImage(1000, 900, BufferedImage.TYPE_INT_ARGB).also { val g = it.createGraphics(); g.drawImage(medio, 0, 0, null); g.dispose() }
        fun sale(b: BufferedImage): ItemLight { val p = PhotoProjects.create(archivo(tarde()), "Tarde", 1000).getOrThrow(); val f = PhotoProjects.bringBack(p.id, archivo(b)).getOrThrow(); val hoja = PhotoLayers.page(1200, 900); return runBlocking { lightFor(p, PhotoEdit(layers = hoja), Designs.image(hoja, f.file, f.w, f.h).copy(id = 1)) }.getOrThrow()!! }
        val a = sale(hueco); val b = sale(medio); assertEquals(b.exposure, a.exposure, 0.03f); assertEquals(b.contrast, a.contrast, 0.03f); assertEquals(b.warmth, a.warmth, 0.05f); assertEquals(b.tint, a.tint, 0.05f) }

    /** Se compara con la foto de debajo tal como está editada, y lo que tiene quitado no cuenta como blanco. */
    @Test fun igualarMiraLaDeDebajoEditada() { val p = montaje(silueta); val e = capas(p); fun sale(x: PhotoEdit) = runBlocking { lightFor(p, x, e.layers!!.items.single()) }
        val uno = sale(e).getOrThrow()!!; val oscura = sale(e.copy(exposure = -1.5f)).getOrThrow()!!; assertTrue(oscura.exposure < uno.exposure - 0.2f, "$uno $oscura")
        // Sin casi nada de foto, se dice que es transparente y no que no se lee.
        val nada = sale(e.copy(zones = listOf(PhotoZone(ZoneKind.OVAL, 0.5f, 0.5f, 1f, 1f, soft = 0f, fill = PhotoZone.CLEAR)))); assertTrue("transparente" in nada.exceptionOrNull()!!.message!!, nada.toString())
        val media = sale(e.copy(zones = listOf(PhotoZone(ZoneKind.FADE, 0.5f, 0.5f, 0.01f, fill = PhotoZone.CLEAR)))).getOrThrow()!!; val abajo = mira(BufferedImage(240, 90, BufferedImage.TYPE_INT_RGB).also { val g = it.createGraphics(); g.drawImage(tarde(), 0, 0, 240, 90, 0, 450, 1200, 900, null); g.dispose() }); val debe = LightMatch.match(mira(retrato()), abajo)!!
        assertEquals(debe.exposure, media.exposure, 0.1f); assertEquals(debe.warmth, media.warmth, 0.15f)
        File(PhotoProjects.path(p.id, "")).listFiles()!!.filter { it.extension in setOf("png", "jpg") && !it.name.startsWith(ZonePhoto.PREFIX) }.forEach { it.writeBytes(ByteArray(40)) }; assertTrue("no se puede leer" in sale(e).exceptionOrNull()!!.message!!) }

    /** Lo exportado la lleva: la persona cambia y el fondo no. En Diseño no está, porque no hay una sola foto debajo. */
    @Test fun igualarSaleAlExportar() { val p = montaje(silueta); fun sale(): BufferedImage { var r: BufferedImage? = null; runSkikoComposeUiTest(Size(100f, 100f), Density(1f)) { var ink: LayerInk? = null; setContent { ink = LayerInk(LocalFontFamilyResolver.current) }; waitForIdle(); val o = runBlocking { PhotoExport.render(PhotoProjects.load(p.id).project!!, ExportSize.FULL, ExportQuality.HIGH, ink = ink) }; assertNull(o.error); r = ImageIO.read(File(o.path!!)) }; return r!! }
        val uno = sale(); en(Screen.PhotoProject(p.id)) { espera("editor-vista"); irACapas(); toca("editor-capa-1"); toca("diseno-h-light"); iguala() }; val dos = sale(); val i = capas(p).layers!!.items.single(); val k = uno.width / capas(p).layers!!.width.toFloat(); val x = (i.x * k).toInt(); val y = (i.y * k).toInt(); assertTrue(lejos(uno.getRGB(x, y), dos.getRGB(x, y)) > 10); for ((a, b) in listOf(10 to 10, uno.width - 10 to uno.height - 10)) assertTrue(lejos(uno.getRGB(a, b), dos.getRGB(a, b)) < 8)
        val d = DesignProjects.create("Sin", 1080, 1080, 1000).getOrThrow(); val img = DesignProjects.addImage(d.id, archivo(retrato())).getOrThrow(); DesignProjects.save(d.copy(history = d.history.push(d.page.copy(items = listOf(Designs.image(d.page, img.file, img.width, img.height).copy(id = 1)))))).getOrThrow()
        en(Screen.Design(d.id)) { espera("diseno-lienzo"); val s = onNodeWithTag("diseno-lienzo").fetchSemanticsNode().size; onNodeWithTag("diseno-lienzo").performTouchInput { click(Offset(s.width / 2f, s.height / 2f)) }; waitForIdle(); espera("diseno-elegido"); toca("diseno-h-light"); assertTrue(hay("diseno-luz-que") && !hay("diseno-luz-igualar")) } }

    @Test fun capturasDeIgualar() { Assume.assumeTrue(System.getenv("SIN_CAPTURAS") == null)
        for ((w, alto, letra, tema) in listOf(listOf(320, 568, 1f, "emerald"), listOf(430, 932, 1f, "obsidian"), listOf(320, 568, 2f, "sage"), listOf(430, 932, 2f, "emerald"))) { val p = montaje(silueta)
            en(Screen.PhotoProject(p.id), w as Int, alto as Int, letra as Float, tema as String, 2f) { fun foto(n: String) { Thread.sleep(700); waitForIdle(); File(out, "igualar_${w}_${(letra * 100).toInt()}_$n.png").writeBytes(Image.makeFromBitmap(onAllNodes(isRoot())[0].captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
                espera("editor-vista"); irACapas(); toca("editor-capa-1"); toca("diseno-h-light"); runCatching { onNodeWithTag("diseno-luz-igualar").performScrollTo() }; foto("1_antes"); iguala(); runCatching { onNodeWithTag("diseno-luz-dicho").performScrollTo() }; foto("2_despues") } } }

    @Test fun capturas() { Assume.assumeTrue(System.getenv("SIN_CAPTURAS") == null)
        fun SkikoComposeUiTest.foto(n: String) { Thread.sleep(700); waitForIdle(); File(out, "$n.png").writeBytes(Image.makeFromBitmap(onAllNodes(isRoot())[0].captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        for ((w, alto, letra, tema) in listOf(listOf(320, 568, 1f, "emerald"), listOf(430, 932, 1f, "obsidian"), listOf(320, 568, 2f, "sage"), listOf(430, 932, 2f, "emerald"))) { val n = "${w}_${((letra as Float) * 100).toInt()}"; val p = montaje(silueta)
            en(Screen.PhotoProject(p.id), w as Int, alto as Int, letra, tema as String, 2f) { espera("editor-vista"); irACapas(); toca("editor-capa-1"); toca("diseno-h-light"); foto("${n}_1_antes"); pon("diseno-luz-exposure", -0.7f); pon("diseno-luz-saturation", -0.15f); pon("diseno-luz-warmth", 0.8f); pon("diseno-luz-tint", 0.5f); onNodeWithTag("diseno-luz-exposure").performScrollTo(); foto("${n}_2_despues"); onNodeWithTag("diseno-luz-quitar").performScrollTo(); foto("${n}_3_final"); ficha("diseno-luz-parte-curves", "diseno-luz-igualar"); ficha("editor-curva-lista-strong", "diseno-luz-quitar"); onNodeWithTag("diseno-luz-igualar").performScrollTo(); foto("${n}_4_curvas"); onNodeWithTag("editor-curva").performScrollTo(); foto("${n}_5_curva") } } }
}
