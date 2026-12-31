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
import com.allthis.ios.ui.DesignDraw
import com.allthis.ios.ui.DesignExport
import com.allthis.ios.ui.DesignExportRequest
import com.allthis.ios.ui.DesignImages
import com.allthis.ios.ui.ItemTool
import com.allthis.ios.ui.InkRows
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

/** Fotomontaje, bloque M3: lo que una foto deja en el suelo: sombra tumbada, sombra de apoyo y reflejo. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class SueloTest {
    private val out = File(System.getenv("ALLTHIS_CAPTURAS_ALLEDIT")?.let { "$it/suelo" } ?: "build/capturas-suelo").apply { mkdirs() }
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-suelo").toFile().path); PhotoEngine.failWith = null; AppDisk.fakeSpace = null; VideoEngine.fake = VideoFicticio() }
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

    // ---- las cuentas

    /** Arriba roja y abajo azul: 100 × 200. */
    private val bandera = BufferedImage(100, 200, BufferedImage.TYPE_INT_RGB).also { val g = it.createGraphics(); g.color = Color(0xE00000); g.fillRect(0, 0, 100, 100); g.color = Color(0x0000E0); g.fillRect(0, 100, 100, 100); g.dispose() }
    private fun pinta(f: DesignItem.() -> DesignItem): Pair<BufferedImage, DesignItem> { val i = Designs.sane(DesignItem(1, DesignKind.IMAGE, 400f, 300f, 100f, 200f, file = "a.png", fileW = 100, fileH = 200).f()); var r: BufferedImage? = null; runSkikoComposeUiTest(Size(100f, 100f), Density(1f)) { setContent { }; waitForIdle()
        val img = bandera.toComposeImageBitmap(); val b = DesignDraw.bitmap(DesignPage(800, 800).copy(background = null, items = listOf(i)), 800, 800, false, { img }) { error("sin textos") }; val m = b.toPixelMap(); r = BufferedImage(800, 800, BufferedImage.TYPE_INT_ARGB).also { o -> for (y in 0 until 800) for (x in 0 until 800) o.setRGB(x, y, m[x, y].toArgb()) } }; return r!! to i }
    private fun BufferedImage.a(x: Int, y: Int) = getRGB(x, y) ushr 24

    /** El suelo está en y = 400. Tumbada hacia delante y a la derecha: lo que mide h de alto cae h/2 más abajo y h a la derecha. */
    @Test fun laSombraTumbada() { val (m, _) = pinta { copy(floor = ItemFloor(shade = 1f, lean = 1f, length = 0.5f, blur = 0f)) }
        // A 100 de altura: de 350..450 pasa a 450..550, 50 por debajo del suelo.
        assertTrue(m.a(500, 450) > 100); assertEquals(0, m.getRGB(500, 450) and 0xFFFFFF, "es negra"); assertEquals(0, m.a(440, 450)); assertEquals(0, m.a(560, 450)); assertEquals(0, m.a(600, 505)); assertTrue(m.a(500, 450) > m.a(590, 495), "se aclara al alejarse")
        // Hacia atrás sube por detrás, y la foto la tapa.
        val (n, _) = pinta { copy(floor = ItemFloor(shade = 1f, lean = 1f, length = -0.5f, blur = 0f)) }; assertTrue(n.a(500, 350) > 100); assertEquals(0, n.a(500, 450)); assertEquals(0xFF0000E0.toInt(), n.getRGB(400, 350)); assertEquals(0xFFE00000.toInt(), n.getRGB(400, 250)) }

    @Test fun elReflejo() { val (m, _) = pinta { copy(floor = ItemFloor(mirror = 1f, depth = 1f)) }; val cerca = m.getRGB(400, 405); assertTrue((cerca and 255) > 200 && (cerca shr 16 and 255) < 10 && (cerca ushr 24) > 235); val lejos = m.getRGB(400, 520); assertTrue((lejos shr 16 and 255) > 200 && (lejos and 255) < 10 && (lejos ushr 24) in 70..135); assertTrue(m.a(400, 598) < 8); assertEquals(0, m.a(340, 450))
        val (n, _) = pinta { copy(floor = ItemFloor(mirror = 0.5f, depth = 0.5f)) }; assertTrue(n.a(400, 402) in 115..130); assertTrue(n.a(400, 498) < 6); assertEquals(0, n.a(400, 505)) }

    @Test fun laDeApoyo() { val (m, _) = pinta { copy(floor = ItemFloor(contact = 1f)) }; assertTrue(m.a(400, 401) > 60); assertEquals(0, m.a(400, 415)); assertEquals(0, m.a(400, 180)); assertEquals(0xFF0000E0.toInt(), m.getRGB(400, 395)) }

    /** Girar o volver la foto no inclina el suelo ni cambia de lado la sombra. */
    @Test fun elSueloNoSeInclina() { for (v in listOf(false, true)) { val (m, i) = pinta { copy(rotation = 20f, mirror = v, floor = ItemFloor(shade = 1f, lean = 1f, length = 0f, blur = 0f)) }; val y = i.y + i.standing(i.floor!!).base; assertTrue(y in 390f..401f, "$y"); assertEquals(0, m.a(640, y.toInt() - 60)); assertTrue((0..4).maxOf { m.a(520, y.toInt() + it) } > 60, "a cero no se esfuma") }
        val (r, i) = pinta { copy(rotation = 90f, floor = ItemFloor(mirror = 1f, depth = 1f)) }; assertEquals(350f, i.y + i.standing(i.floor!!).base, 0.5f); assertTrue(r.a(400, 353) > 220); for (x in listOf(310, 400, 490)) assertTrue(abs(r.a(x, 370) - r.a(400, 370)) < 4, "igual a todo lo ancho") }

    @Test fun elSueloSubeYBaja() { val (m, _) = pinta { copy(floor = ItemFloor(mirror = 1f, depth = 1f, lift = -0.1f)) }; assertEquals(0, m.a(400, 410)); assertTrue(m.a(400, 445) > 150); val (n, _) = pinta { copy(floor = ItemFloor(shade = 1f, lean = 0f, length = 1f, blur = 0f, lift = 0.1f)) }; assertTrue(n.a(400, 450) > 60) }

    /** Nada cae fuera de lo que se reserva para dibujarla sola en un vídeo. */
    @Test fun cabeEnSuAlcance() { val al = kotlin.random.Random(7); repeat(14) { n -> val f = ItemFloor(if (n % 3 == 0) 0f else 1f, al.nextFloat() * 3 - 1.5f, al.nextFloat() * 2 - 1, al.nextFloat() * 0.15f, if (n % 2 == 0) 1f else 0f, if (n % 3 == 1) 0f else 1f, 0.05f + al.nextFloat() * 0.95f, al.nextFloat() * 0.6f - 0.3f)
        val (m, i) = pinta { copy(w = 50f, h = 100f, rotation = al.nextFloat() * 360 - 180, edge = if (n % 4 == 0) 0.1f else 0f, floor = f) }; val s = i.spread; val c = i.span; val r = -i.rotation * PI / 180; for (y in 0 until 800) for (x in 0 until 800) if (m.a(x, y) > 1) { val dx = x + 0.5f - i.x; val dy = y + 0.5f - i.y; assertTrue(dx in s.left - 1..s.right + 1 && dy in s.top - 1..s.bottom + 1, "$n: $x $y $f"); val u = dx * cos(r) - dy * sin(r); val v = dx * sin(r) + dy * cos(r); assertTrue(u >= c.left - 1 && u <= c.right + 1 && v >= c.top - 1 && v <= c.bottom + 1, "cortina $n: $x $y $f") } } }

    /** La exportación dibuja a tiras: no puede quedar una junta. */
    @Test fun aTirasSaleIgual() { val p = DesignPage(800, 800).copy(background = null, items = listOf(DesignItem(1, DesignKind.IMAGE, 400f, 300f, 100f, 200f, file = "a.png", fileW = 100, fileH = 200, floor = ItemFloor(0.6f, 0.8f, 0.6f, 0.05f, 0.6f, 0.5f, 1f)))); val img = bandera.toComposeImageBitmap()
        fun filas(most: Int): List<IntArray> { val r = InkRows(p, InkArea(800, 800), emptyMap(), { img }, most); return List(800) { y -> IntArray(800).also { r.row(y, it) } } }
        val a = filas(4_000_000); val b = filas(800 * 90); var peor = 0; for (y in 0 until 800) for (x in 0 until 800) peor = maxOf(peor, listOf(0, 8, 16, 24).maxOf { s -> abs((a[y][x] shr s and 255) - (b[y][x] shr s and 255)) }); assertTrue(peor <= 3, "$peor") }

    @Test fun conTransparenciaYMezcla() { val (m, _) = pinta { copy(opacity = 0.5f, floor = ItemFloor(shade = 1f, lean = 0f, length = 0.5f, blur = 0f, mirror = 1f, depth = 1f)) }; val (n, _) = pinta { copy(floor = ItemFloor(shade = 1f, lean = 0f, length = 0.5f, blur = 0f, mirror = 1f, depth = 1f)) }; assertTrue(m.a(400, 405) < n.a(400, 405)); val (q, _) = pinta { copy(mix = TopMix.MULTIPLY, floor = ItemFloor(contact = 1f)) }; val (s, _) = pinta { copy(floor = ItemFloor(contact = 1f)) }; assertEquals(s.getRGB(400, 300), q.getRGB(400, 300)); assertEquals(s.a(400, 402), q.a(400, 402)) }

    @Test fun limitesYGuardado() { assertNull(ItemFloor().sane()); assertNull(ItemFloor(Float.NaN).sane()); assertEquals(ItemFloor(1f, 1.5f, -1f, 0.15f, 1f, 1f, 1f, 0.3f), ItemFloor(9f, 9f, -9f, 9f, 9f, 9f, 9f, 9f).sane()); val i = DesignItem(1, DesignKind.IMAGE, 0f, 0f, 9f, 9f, file = "a.png", fileW = 9, fileH = 9); val f = i.copy(floor = ItemFloor(contact = 0.5f)); assertTrue(f.fresh && !i.fresh && f.spread.h > i.spread.h && f.reach == i.reach); assertNull(Designs.sane(f.copy(file = null)).floor); assertTrue(ItemTool.FLOOR in i.tools(mixes = false) && ItemTool.FLOOR !in DesignItem(1, DesignKind.TEXT, 0f, 0f, 9f, 9f, text = "a").tools())
        val p = montaje(silueta); val q = p.copy(history = p.history.push(p.history.current.let { e -> e.copy(layers = e.layers!!.edit(1) { it.copy(floor = f.floor) }) })); PhotoProjects.save(q).getOrThrow(); assertEquals(f.floor, capas(p).layers!!.items.single().floor); assertEquals(5, q.needs) }

    /** Los pies están donde acaba lo recortado, no donde acaba su marco, que lleva aire: en una figura pequeña, más que ella. */
    @Test fun losPiesTocanElSuelo() { for (v in listOf(false, true)) for (alto in listOf(0.2f, 0.1f, 0.04f)) for (giro in listOf(0f, 90f, 180f)) { val foto = DesignItem(1, DesignKind.IMAGE, 500f, 500f, 800f, 600f, rotation = giro, mirror = v, file = "a.png", fileW = 4000, fileH = 3000); val b = CutBox(0.5f, 0.3f, 0.55f, 0.3f + alto); val i = foto.cutTo("corte-1.json", b); assertEquals(b, i.shown)
        // Dónde cae el borde de lo recortado, por la foto entera: 800 × 600 alrededor de (500, 500).
        val x = listOf(b.left, b.right).map { (it - 0.5f) * 800 * (if (v) -1 else 1) }; val y = listOf(b.top, b.bottom).map { (it - 0.5f) * 600 }; val debe = 500 + when (giro) { 0f -> y.max(); 90f -> x.max(); else -> -y.min() }; val s = i.standing(ItemFloor()); assertEquals(debe, i.y + s.base, 0.5f, "$v $alto $giro"); assertEquals(if (giro == 90f) 40f else alto * 600, s.tall, 0.5f) }
        val i = DesignItem(1, DesignKind.IMAGE, 0f, 0f, 9f, 9f, file = "a.png", fileW = 9, fileH = 9, cut = "c", shown = CutBox(0f, 0f, 1f, 1f), floor = ItemFloor(shade = 0.5f, lift = 0.2f)); val n = i.with(DesignImage("b.png", 5, 5)); assertNull(n.shown); assertEquals(ItemFloor(shade = 0.5f), n.floor); assertNull(Designs.sane(i.copy(shown = CutBox(Float.NaN, 0f, 1f, 1f))).shown); assertNull(i.cutTo(null, CutBox.ALL).shown) }

    /** Con el suelo más bajo que los pies, la sombra de apoyo cae en el suelo y no desaparece. */
    @Test fun laDeApoyoConElSueloMasBajo() { val (m, _) = pinta { copy(floor = ItemFloor(contact = 1f, lift = -0.2f)) }; assertTrue(m.a(400, 439) > 100); assertEquals(0, m.a(400, 415)) }

    /** Al entrar desde un lado, fuera de la imagen está todo: también la sombra. Y con la cortina, nada queda sin descubrir. */
    @Test fun enVideoEntraEntera() { for ((k, lean) in listOf(MotionKind.LEFT to 1.5f, MotionKind.RIGHT to -1.5f, MotionKind.LEFT to 0.5f)) { val i = Designs.sane(DesignItem(1, DesignKind.IMAGE, 540f, 900f, 300f, 800f, file = "a.png", fileW = 300, fileH = 800, floor = ItemFloor(shade = 0.5f, lean = lean))); val p = DesignPage(1080, 1920).copy(items = listOf(i)); val m = LayerMove(VideoMotion(k), p.boxOf(1), 1080, 1920, p.seenOf(1)); val d = m.step(0, 3 * VideoTime.SECOND, 2).whole.dx; val s = i.spread; if (k == MotionKind.LEFT) assertTrue(i.x + s.right + d <= 60, "$d") else assertTrue(i.x + s.left + d >= 1020, "$d")
            assertEquals(p.boxOf(1), m.box); val sin = p.copy(items = listOf(i.copy(floor = null))); assertEquals(sin.boxOf(1), sin.seenOf(1)) }
        // Una sombra larga ya no reserva sitio por los cuatro lados.
        val i = DesignItem(1, DesignKind.IMAGE, 0f, 0f, 860f, 3070f, file = "a.png", fileW = 860, fileH = 3070, floor = ItemFloor(shade = 0.5f, lean = 1f)); assertTrue(i.spread.w * i.spread.h < 16_000_000f, "${i.spread.w * i.spread.h}") }

    // ---- la pantalla

    private fun en(s: Screen, w: Int = 390, alto: Int = 844, letra: Float = 1f, tema: String = "emerald", px: Float = 1f, block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) {
        val store = Store().apply { update { it.copy(themeKey = tema, animationsOn = false) } }; setContent { EnHiloInterfaz { AllThisIosApp(store, s) } }; waitForIdle(); block() }
    private fun SkikoComposeUiTest.hay(t: String) = onAllNodesWithTag(t).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.espera(t: String) = waitUntil(timeoutMillis = 15_000) { hay(t) }
    private fun SkikoComposeUiTest.toca(t: String) { val n = onNodeWithTag(t); runCatching { n.performScrollTo() }; n.performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.pon(t: String, v: Float) { val n = onNodeWithTag(t); runCatching { n.performScrollTo() }; n.performSemanticsAction(SemanticsActions.SetProgress) { it(v) }; waitForIdle() }

    @Test fun enElEditorDeFotos() { val p = montaje(silueta); fun suelo() = capas(p).layers!!.items.single().floor
        en(Screen.PhotoProject(p.id)) { espera("editor-vista"); irACapas(); toca("editor-capa-1"); toca("diseno-h-floor"); assertTrue(!hay("diseno-suelo-fuerza") && !hay("diseno-suelo-altura")); toca("diseno-suelo-con"); assertEquals(ItemFloor(shade = 0.45f), suelo()); pon("diseno-suelo-lado", -1f); assertEquals(-1f, suelo()!!.lean); toca("diseno-suelo-contact"); assertTrue(!hay("diseno-suelo-lado")); toca("diseno-suelo-con"); assertEquals(0.6f, suelo()!!.contact)
            toca("diseno-suelo-mirror"); toca("diseno-suelo-con"); pon("diseno-suelo-hondo", 0.8f); assertEquals(0.8f, suelo()!!.depth, 0.001f); pon("diseno-suelo-altura", 0.1f); assertEquals(0.1f, suelo()!!.lift, 0.001f); assertEquals(-1f, suelo()!!.lean); val todo = suelo()
            toca("diseno-suelo-con"); assertEquals(0f, suelo()!!.mirror); toca("editor-deshacer"); assertEquals(todo, suelo()); toca("diseno-suelo-con"); for (k in listOf("contact", "shade")) { toca("diseno-suelo-$k"); toca("diseno-suelo-con") }; assertTrue(!suelo()!!.acts && !hay("diseno-suelo-altura")); toca("diseno-suelo-con"); assertEquals(-1f, suelo()!!.lean, "vuelve como estaba"); onNodeWithTag("diseno-suelo-lado-valor").assertTextEquals("100 % izquierda") }
        assertTrue(PhotoProjects.intact(p)) }

    @Test fun capturas() { Assume.assumeTrue(System.getenv("SIN_CAPTURAS") == null)
        fun SkikoComposeUiTest.foto(n: String) { Thread.sleep(700); waitForIdle(); File(out, "$n.png").writeBytes(Image.makeFromBitmap(onAllNodes(isRoot())[0].captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        for ((w, alto, letra, tema) in listOf(listOf(320, 568, 1f, "emerald"), listOf(430, 932, 1f, "obsidian"), listOf(320, 568, 2f, "sage"), listOf(430, 932, 2f, "emerald"))) { val n = "${w}_${((letra as Float) * 100).toInt()}"; val p = montaje(silueta)
            en(Screen.PhotoProject(p.id), w as Int, alto as Int, letra, tema as String, 2f) { espera("editor-vista"); irACapas(); toca("editor-capa-1"); toca("diseno-h-floor"); toca("diseno-suelo-con"); pon("diseno-suelo-lado", -0.7f); foto("${n}_1_tumbada"); toca("diseno-suelo-contact"); toca("diseno-suelo-con"); foto("${n}_2_apoyo"); toca("diseno-suelo-shade"); toca("diseno-suelo-con"); toca("diseno-suelo-mirror"); toca("diseno-suelo-con"); foto("${n}_3_reflejo") } }
        // El resultado, de cerca y sin marcos: antes y después de luz, sombras y reflejo.
        val r = toComposeImage(retrato()); for ((n, f) in listOf<Pair<String, DesignItem.() -> DesignItem>>("1_antes" to { this }, "2_sombras" to { copy(light = ItemLight(-0.7f, 0f, -0.15f, 0.8f, 0.5f), floor = ItemFloor(0.5f, -0.7f, 0.25f, 0.03f, 0.6f)) }, "3_reflejo" to { copy(light = ItemLight(-0.7f, 0f, -0.15f, 0.8f, 0.5f), floor = ItemFloor(contact = 0.5f, mirror = 0.45f, depth = 0.6f)) })) runSkikoComposeUiTest(Size(100f, 100f), Density(1f)) { setContent { }; waitForIdle()
            val i = DesignItem(2, DesignKind.IMAGE, 560f, 470f, 340f, 680f, file = "r.png", fileW = 340, fileH = 680).f(); val fondo = Designs.image(DesignPage(1200, 900), "t.png", 1200, 900).copy(id = 1, x = 600f, y = 450f, w = 1200f, h = 900f); val b = DesignDraw.bitmap(DesignPage(1200, 900).copy(items = listOf(fondo, i)), 1200, 900, true, { k -> if (k.startsWith("t")) toComposeImage(tarde()) else r }) { error("") }; File(out, "zoom_$n.png").writeBytes(Image.makeFromBitmap(b.asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) } }
    /** La persona inventada, ya recortada. */
    private fun toComposeImage(im: BufferedImage) = (if (im.height == 900 && im.width == 1000) BufferedImage(340, 680, BufferedImage.TYPE_INT_ARGB).also { o -> val m = BufferedImage(1000, 900, BufferedImage.TYPE_INT_RGB).also { val g = it.createGraphics(); g.figura(true); g.dispose() }; for (y in 0 until 680) for (x in 0 until 340) o.setRGB(x, y, im.getRGB(x + 330, y + 170) and 0xFFFFFF or ((m.getRGB(x + 330, y + 170) and 255) shl 24)) } else im).toComposeImageBitmap()
}
