package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.*
import com.allthis.ios.ui.CutDesk
import com.allthis.ios.ui.CutTool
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
import kotlin.math.sin
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Fotomontaje, bloque M1: recortar una foto puesta en un diseño, encima de otra foto o de un vídeo. Vision solo existe en el iPhone: aquí lo que «encuentra» es de ejemplo. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class RecortarFotoTest {
    private val out = File(System.getenv("ALLTHIS_CAPTURAS_ALLEDIT")?.let { "$it/recorte" } ?: "build/capturas-recorte").apply { mkdirs() }
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-recorte").toFile().path); PhotoEngine.failWith = null; AppDisk.fakeSpace = null; MediaSave.saved.clear(); MediaSave.refuse = null; PhotoFinder.answer = null; PhotoFinder.objects = null; VideoEngine.fake = VideoFicticio() }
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

    // ---- la máscara y el marco

    @Test fun seGuardaSeDeshaceYSeCopia() {
        val d = recorta(diseno()); val i = disco(d.id).page.item(1)!!; val f = i.cut!!; assertTrue(PhotoCuts.safe(f) && i.fresh); assertEquals("Recorte", i.title()); val ruta = DesignProjects.path(d.id, f)
        assertEquals(silueta, PhotoCuts.read(ruta)); assertNull(disco(d.id).history.undo().pages[0].item(1)!!.cut); assertEquals(i, disco(d.id).history.undo().redo().pages[0].item(1))
        val otra = DesignProjects.duplicate(disco(d.id)).getOrThrow(); assertEquals(silueta, PhotoCuts.read(DesignProjects.path(otra.id, f))); assertTrue(DesignProjects.delete(otra.id)); assertTrue(File(ruta).exists())
        // Con otra foto, el recorte de la de antes no vale.
        assertNull(i.with(DesignImage("img-2.png", 10, 10)).cut); assertNull(Designs.sane(i.copy(kind = DesignKind.SHAPE, file = null)).cut)
        // Un nombre que apunta fuera no se abre, ni se pierde.
        val j = File(DesignProjects.path(d.id, DesignProjects.FILE)); val bien = j.readText(); j.writeText(bien.replace(f, "../../$f")); assertNull(DesignProjects.load(d.id).project); j.writeText(bien); assertEquals(i, disco(d.id).page.item(1))
        for (mal in listOf("corte-1.png", "corte-a/b.txt", "img-1.txt", "corte-..txt")) assertTrue(!PhotoCuts.safe(mal), mal)
        assertTrue(ItemTool.CUT in i.tools(mixes = false)); assertTrue(ItemTool.CUT !in i.copy(file = null).tools()); assertTrue(ItemTool.CUT !in DesignItem(1, DesignKind.SHAPE, 0f, 0f, 9f, 9f).tools())
    }

    /** Dónde cae en la página un punto de la foto. */
    private fun DesignItem.donde(u: Float, v: Float): Pair<Float, Float> { val (s, ox, oy) = crop(); val lx = (ox + u * fileW * s - w / 2) * if (mirror) -1 else 1; val ly = oy + v * fileH * s - h / 2; val a = rotation * PI / 180; return (x + cos(a) * lx - sin(a) * ly).toFloat() to (y + sin(a) * lx + cos(a) * ly).toFloat() }
    @Test fun alRecortarNadaSeMueve() {
        val base = DesignItem(1, DesignKind.IMAGE, 500f, 400f, 600f, 300f, file = "img-1.png", fileW = 1000, fileH = 900)
        for (r in listOf(0f, 33f, -120f)) for (m in listOf(false, true)) for ((z, px, py) in listOf(Triple(1f, 0f, 0f), Triple(2.5f, 0.4f, -1f))) for (b in listOf(CutBox(0.3f, 0.2f, 0.7f, 0.95f), CutBox(0f, 0f, 0.5f, 1f), CutBox(0.9f, 0.9f, 0.95f, 0.93f), CutBox(0.01f, 0.4f, 0.04f, 0.5f), CutBox.ALL)) {
            val i = base.copy(rotation = r, mirror = m, zoom = z, panX = px, panY = py, shape = DesignShape.ELLIPSE); val q = i.cutTo("corte-1.txt", b); val s = Designs.sane(q); assertEquals(q, s); assertEquals(DesignShape.RECT, q.shape)
            for ((u, v) in listOf(0f to 0f, 1f to 0.3f, 0.5f to 0.9f)) { val (x0, y0) = i.donde(u, v); val (x1, y1) = q.donde(u, v); assertEquals(x0, x1, 0.6f, "$r $m $z $b"); assertEquals(y0, y1, 0.6f, "$r $m $z $b") }
            // Lo recortado cabe entero en su marco.
            val (k, ox, oy) = q.crop(); assertTrue(ox + b.left * 1000 * k >= -0.6f && oy + b.top * 900 * k >= -0.6f && ox + b.right * 1000 * k <= q.w + 0.6f && oy + b.bottom * 900 * k <= q.h + 0.6f)
            // Y al quitarlo vuelve la foto entera, donde estaba.
            val t = q.cutTo(null, CutBox.ALL); assertNull(t.cut); assertEquals(1f, t.zoom, 0.001f); val (x0, y0) = i.donde(0.5f, 0.5f); assertEquals(x0, t.x, 0.6f); assertEquals(y0, t.y, 0.6f)
        }
    }

    @Test fun loPintadoYLoEncontradoSeJuntan() {
        val s = CutStep(silueta); val m = CutMask(s, 1000, 900); assertEquals(1f, m.at(0.5, 0.55)); assertEquals(0f, m.at(0.05, 0.05)); assertTrue(CutStep().blank && CutStep(null, listOf(ZoneStroke(listOf(1, 1), 0.1f, erase = true))).blank && !s.blank)
        val pinta = ZoneStroke(ZoneStroke.at(0.1f, 0.1f), 0.05f, 0.2f); val borra = ZoneStroke(ZoneStroke.at(0.5f, 0.55f), 0.05f, 0.2f, erase = true); val x = CutStep(silueta, listOf(pinta, borra)); val n = CutMask(x, 1000, 900)
        assertEquals(1f, n.at(0.1, 0.1), 0.01f); assertEquals(0f, n.at(0.5, 0.55), 0.01f); assertEquals(1f, n.at(0.5, 0.75), 0.01f)
        val junto = n.bake()!!; val reves = n.bake(invert = true)!!; var peor = 0; for (i in 0..40) for (j in 0..40) { val u = (i + 0.5) / 41; val v = (j + 0.5) / 41; if (abs(n.at(u, v) - junto.at(u, v)) > 0.02f || abs(1 - n.at(u, v) - reves.at(u, v)) > 0.02f) peor++; assertEquals(n.at(u, v), junto.at(u, v), 0.3f); assertEquals(1 - n.at(u, v), reves.at(u, v), 0.3f) }; assertTrue(peor < 25, "$peor: solo en el borde")
        assertNull(CutMask(CutStep(), 1000, 900).bake()); val todo = CutMask(CutStep(), 1000, 900).bake(invert = true)!!; assertEquals(CutBox.ALL, CutBox.of(todo)); assertNull(CutMask(CutStep(todo), 1000, 900).bake(invert = true))
        val b = CutBox.of(silueta)!!; assertEquals(0.33f, b.left, 0.004f); assertEquals(0.67f, b.right, 0.004f); assertEquals(170 / 900f, b.top, 0.004f); assertEquals(850 / 900f, b.bottom, 0.004f); assertNull(CutBox.of(ZoneArea(10, 10, "roto")))
    }

    // ---- lo que se ve y lo que sale

    private lateinit var letras: FontFamily.Resolver
    private fun conLetras(b: () -> Unit) = runSkikoComposeUiTest(Size(50f, 50f)) { setContent { letras = LocalFontFamilyResolver.current }; waitForIdle(); b() }
    private fun pinta(d: DesignProject, p: DesignPage = d.page): androidx.compose.ui.graphics.PixelMap { val l = DesignImages.sides(p, 1f).mapValues { (f, s) -> DesignImages.load(d.id, f, s)!! }.mapKeys { it.key.key }; return DesignDraw.bitmap(p, p.width, p.height, false, l::get) { error("sin texto") }.toPixelMap() }

    @Test fun seVeSoloLoRecortadoConSuContornoYSuSombra() {
        val d0 = diseno(); val entera = pinta(d0); val d = recorta(d0); val i = d.page.item(1)!!; val m = pinta(d); var dentro = 0; var fuera = 0
        for (a in 5 until 1080 step 25) for (b in 5 until 1080 step 25) { val (x0, y0) = d0.page.item(1)!!.donde(0f, 0f); val (x1, y1) = d0.page.item(1)!!.donde(1f, 1f); val k = silueta.at(((a - x0) / (x1 - x0)).toDouble().takeIf { it in 0.0..1.0 } ?: continue, ((b - y0) / (y1 - y0)).toDouble().takeIf { it in 0.0..1.0 } ?: continue)
            if (k == 1f) { dentro++; val c = m[a, b]; val e = entera[a, b]; assertTrue(abs(c.red - e.red) < 0.06f && abs(c.green - e.green) < 0.06f && abs(c.blue - e.blue) < 0.06f, "$a $b $c $e") } else if (k == 0f) { fuera++; assertEquals(androidx.compose.ui.graphics.Color.White, m[a, b], "$a,$b") } }
        assertTrue(dentro > 100 && fuera > 300)
        // El contorno va por la silueta, no por el marco.
        val azul = 0xFF0000FF; val c = pinta(d, d.page.edit(1) { it.copy(edge = 0.03f, edgeColor = azul) }); val (px, py) = i.donde(0.5f, 170 / 900f); assertEquals(azul.toInt(), c[px.toInt(), (py - 6).toInt()].toArgb()); val (ex, ey) = i.donde(0.34f, 0.2f); assertEquals(0xFFFFFFFF.toInt(), c[ex.toInt(), ey.toInt()].toArgb(), "la esquina del marco sigue vacía")
        assertEquals(m[px.toInt(), (py + 60).toInt()], c[px.toInt(), (py + 60).toInt()], "por dentro no cambia")
        // Con un marco que lo corta, el contorno va también por el corte.
        val cortado = d.page.edit(1) { it.copy(edge = 0.03f, edgeColor = azul, w = it.w / 3) }; val q = cortado.item(1)!!; val z = pinta(d, cortado); assertEquals(azul.toInt(), z[(q.x + q.w / 2 + 5).toInt(), q.y.toInt()].toArgb()); assertEquals(0xFFFFFFFF.toInt(), z[(q.x + q.w / 2 + 60).toInt(), q.y.toInt()].toArgb())
        val s = pinta(d, d.page.edit(1) { it.copy(shadow = DesignShadow(color = 0xFF000000, alpha = 1f, blur = 0f, angle = 0f, distance = 0.2f)) }); val (sx, sy) = i.donde(0.67f, 0.6f); assertTrue(s[(sx + 20).toInt(), sy.toInt()].red < 0.1f); assertEquals(1f, s[ex.toInt(), ey.toInt()].red)
    }

    @Test fun seExportaIgualYSinSuRecorteNoSale() = conLetras {
        val d = recorta(diseno()); val r = runBlocking { DesignExport.render(d, DesignExportRequest(), d.pages.associate { it.pid to DesignExport.texts(it, letras) }) }; assertNull(r.error); val im = ImageIO.read(File(r.path!!)); val m = pinta(d)
        for (a in 10 until 1080 step 40) for (b in 10 until 1080 step 40) { val c = im.getRGB(a * im.width / 1080, b * im.height / 1080); val e = m[a, b].toArgb(); for (s in listOf(16, 8, 0)) assertTrue(abs(((c shr s) and 255) - ((e shr s) and 255)) < 40, "$a $b") }
        // Falta o está roto: ni se ve ni se exporta la foto entera sin avisar, y el diseño se abre igual.
        val f = File(DesignProjects.path(d.id, d.page.item(1)!!.cut!!)); val bien = f.readText(); val img = d.page.item(1)!!.image!!
        for (mal in listOf("", "{}", bien.take(bien.length / 2), bien.replace("\"w\":1000", "\"w\":999"))) { f.writeText(mal); assertNull(DesignImages.load(d.id, img, 500)); assertTrue(!DesignImages.there(d.id, img)); assertNotNull(runBlocking { DesignExport.render(d, DesignExportRequest(), d.pages.associate { it.pid to DesignExport.texts(it, letras) }) }.error); assertNotNull(disco(d.id).page.item(1)!!.cut) }
        f.delete(); assertNull(DesignImages.load(d.id, img, 500)); assertNotNull(DesignImages.load(d.id, img.copy(cut = null), 500))
    }

    @Test fun enUnaFotoYEnUnVideoVaConElProyecto() = conLetras {
        val p = PhotoProjects.create(archivo(tarde()), "Tarde", 1000).getOrThrow(); val b = PhotoProjects.bringBack(p.id, archivo(retrato())).getOrThrow(); val dir = PhotoProjects.path(p.id, "")
        val f = PhotoCuts.write(dir.trimEnd('/'), silueta)!!; val hoja = PhotoLayers.page(1200, 900); val i = Designs.image(hoja, b.file, b.w, b.h).copy(id = 1).cutTo(f, CutBox.of(silueta)!!)
        val q = p.copy(history = p.history.push(PhotoEdit(layers = hoja.copy(items = listOf(i))))); PhotoProjects.save(q).getOrThrow(); assertEquals(5, q.needs); assertEquals(i, PhotoProjects.load(p.id).project!!.history.current.layers!!.items.single()); assertEquals(setOf(b.file, f), q.history.photos)
        // Limpiar no toca lo que usa algún paso ni lo recién hecho; lo que sobra de otro día, sí.
        File(dir, "corte-1.txt").writeText("x"); PhotoCuts.write(dir.trimEnd('/'), silueta).let { nuevo -> PhotoProjects.dropUnused(p.id, q.history); assertTrue(File(dir, nuevo!!).exists()) }; assertTrue(File(dir, f).exists() && !File(dir, "corte-1.txt").exists())
        val copia = PhotoProjects.duplicate(q).getOrThrow(); assertEquals(silueta, PhotoCuts.read(PhotoProjects.path(copia.id, f)))
        val r = runBlocking { PhotoExport.render(q, ExportSize.entries.first(), ExportQuality.HIGH, now = 9, ink = LayerInk(letras)) }; assertNull(r.error); val im = ImageIO.read(File(r.path!!)); val k = im.width / hoja.width.toFloat(); val fondo = tarde()
        i.donde(0.5f, 0.55f).let { (x, y) -> val c = Color(im.getRGB((x * k).toInt(), (y * k).toInt())); assertTrue(abs(c.red - 0xC2) < 14 && abs(c.green - 0x3B) < 14, "$c") }; i.donde(0.36f, 0.25f).let { (x, y) -> val c = Color(im.getRGB((x * k).toInt(), (y * k).toInt())); val e = Color(fondo.getRGB((x * k).toInt(), (y * k).toInt())); assertTrue(abs(c.red - e.red) < 14 && abs(c.blue - e.blue) < 14, "$c $e") }
        // Un proyecto con un nombre raro no se toca.
        assertTrue(!PhotoLayers.safe(hoja.copy(items = listOf(i.copy(cut = "../x.txt")))))
        // En un vídeo, igual.
        val v = VideoProjects.create(listOf(VideoFicticio.archivo(4.0)), "Viaje", 1_000).first.getOrThrow(); val vd = VideoProjects.dir(v.id); File(vd, b.file).writeBytes(File(dir, b.file).readBytes()); val g = PhotoCuts.write(vd, silueta)!!; val c = v.edit.sheet(VideoPlan.of(v.edit, v.sources)!!); val j = Designs.image(c, b.file, b.w, b.h).copy(id = 1).cutTo(g, CutBox.of(silueta)!!)
        val w = v.copy(history = v.history.push(v.edit.paged(c.copy(items = listOf(j)), 0))); VideoProjects.save(w).getOrThrow(); assertEquals(16, w.needs); assertTrue(g in w.history.files); File(vd, "corte-1.txt").writeText("x"); VideoProjects.tidy(w); assertTrue(File(vd, g).exists() && !File(vd, "corte-1.txt").exists())
        assertEquals(j, VideoProjects.load(v.id).project!!.edit.layers!!.page.items.single()); val otro = VideoProjects.duplicate(w).getOrThrow(); assertEquals(silueta, PhotoCuts.read(VideoProjects.dir(otro.id) + "/" + g)); assertNotNull(DesignImages.load(v.id, j.image!!, 400))
    }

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

    @Test fun recortarCorregirYQuitar() { val d = diseno(); PhotoFinder.answer = { _, persona -> if (persona) silueta to null else null to "No se ha encontrado nada que destaque del fondo." }
        en(Screen.Design(d.id)) {
            elige(); abreRecorte(); assertTrue(!puede("recorte-usar") && !puede("recorte-deshacer")); toca("recorte-buscar-subject"); espera("recorte-error"); assertTrue(hay("recorte-reintentar")); toca("recorte-buscar-person"); waitUntil(timeoutMillis = 15_000) { puede("recorte-usar") }; assertTrue(!hay("recorte-error"))
            assertEquals(d, disco(d.id), "hasta usarlo no cambia nada"); toca("recorte-usar"); espera("diseno-lienzo"); val a = disco(d.id); val i = a.page.item(1)!!; assertEquals(silueta, PhotoCuts.read(DesignProjects.path(d.id, i.cut!!))); assertEquals(a.history.undo().pages, d.pages)
            // Corregirlo parte de lo que había: borra un brazo y pinta una esquina.
            toca("diseno-recortar"); espera("recorte"); nada("recorte-haciendo"); assertTrue(puede("recorte-usar")); toca("recorte-borrar"); pasa(0.37f to 0.47f, 0.37f to 0.7f); toca("recorte-pintar"); pasa(0.1f to 0.1f, 0.15f to 0.1f); assertTrue(puede("recorte-deshacer")); toca("recorte-usar"); espera("diseno-lienzo")
            val j = disco(d.id).page.item(1)!!; assertNotEquals(i.cut, j.cut); val m = PhotoCuts.read(DesignProjects.path(d.id, j.cut!!))!!; assertEquals(0f, m.at(0.37, 0.6), 0.03f); assertEquals(1f, m.at(0.12, 0.1), 0.03f); assertEquals(1f, m.at(0.5, 0.55), 0.03f)
            // Deshacer vuelve al primero, que sigue en su sitio.
            toca("diseno-deshacer"); assertEquals(i, disco(d.id).page.item(1)); toca("diseno-h-cut"); toca("diseno-recorte-quitar"); val e = disco(d.id).page.item(1)!!; assertNull(e.cut); val o = d.page.item(1)!!; assertEquals(o.x, e.x, 0.5f); assertEquals(o.w, e.w, 0.5f); assertTrue(!hay("diseno-recorte-quitar"))
        } }

    @Test fun conElDedoSalirYDeshacer() { val d = diseno(); en(Screen.Design(d.id)) {
        elige(); abreRecorte(); assertTrue(!hay("recorte-buscar-person"), "donde no existe no se ofrece"); pasa(0.4f to 0.3f, 0.6f to 0.6f); pasa(0.3f to 0.8f, 0.7f to 0.8f); assertTrue(puede("recorte-usar")); toca("recorte-deshacer"); toca("recorte-deshacer"); assertTrue(!puede("recorte-usar")); toca("recorte-rehacer"); assertTrue(puede("recorte-usar"))
        // Dos dedos acercan y no pintan.
        val c = punto(0.5f, 0.5f); onNodeWithTag("recorte-dibujo").performTouchInput { down(0, c - Offset(20f, 0f)); down(1, c + Offset(20f, 0f)); repeat(6) { advanceEventTime(16); updatePointerBy(0, Offset(-8f, 0f)); updatePointerBy(1, Offset(8f, 0f)); move() }; up(0); up(1) }; waitForIdle(); assertTrue(puede("recorte-alejar")); assertTrue(puede("recorte-rehacer"), "acercar no es un paso"); toca("recorte-alejar"); toca("recorte-alejar"); toca("recorte-alejar"); assertTrue(!puede("recorte-alejar"))
        toca("recorte-invertir"); nada("recorte-haciendo"); toca("recorte-ver")
        // Salir pregunta, y no cambia nada.
        onNodeWithContentDescription("Volver", substring = true).performClick(); waitForIdle(); toca("recorte-seguir"); assertTrue(hay("recorte")); onNodeWithContentDescription("Volver", substring = true).performClick(); waitForIdle(); toca("recorte-salir"); espera("diseno-lienzo"); assertEquals(d, disco(d.id)); assertTrue(File(DesignProjects.dir(d.id)).list()!!.none { it.startsWith("corte-") })
    } }

    private fun SkikoComposeUiTest.pon(t: String, v: Float) { onNodeWithTag(t).performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(v) }; waitForIdle() }
    /** Los de una fila que se desliza: antes, el panel arriba del todo. */
    private fun SkikoComposeUiTest.chip(t: String) { onNodeWithTag("recorte-panel").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -9_000f) }; waitForIdle(); toca(t) }
    @Test fun conMandosSinArrastrar() { val d = diseno(); en(Screen.Design(d.id)) {
        elige(); abreRecorte(); chip("recorte-borrar"); toca("recorte-mandos"); assertTrue(!puede("recorte-aqui"), "no hay nada que borrar"); onNodeWithTag("recorte-ayuda").assertTextContains("Aún no hay nada que borrar", substring = true); chip("recorte-pintar"); pon("recorte-x", 0.3f); pon("recorte-y", 0.4f); pon("recorte-suave", 0f); pon("recorte-tamano", 0.1f); assertTrue(!puede("recorte-deshacer"), "colocar el círculo no es un paso")
        toca("recorte-aqui"); assertTrue(puede("recorte-usar")); pon("recorte-x", 0.7f); toca("recorte-aqui"); chip("recorte-borrar"); pon("recorte-tamano", 0.03f); toca("recorte-aqui"); toca("recorte-deshacer"); toca("recorte-rehacer")
        // Ampliada, la foto sigue al círculo y se pinta en el mismo sitio.
        val c = punto(0.5f, 0.5f); onNodeWithTag("recorte-dibujo").performTouchInput { down(0, c - Offset(20f, 0f)); down(1, c + Offset(20f, 0f)); repeat(6) { advanceEventTime(16); updatePointerBy(0, Offset(-20f, 0f)); updatePointerBy(1, Offset(20f, 0f)); move() }; up(0); up(1) }; waitForIdle(); assertTrue(puede("recorte-alejar"))
        chip("recorte-pintar"); pon("recorte-tamano", 0.05f); pon("recorte-x", 0.1f); pon("recorte-y", 0.9f); toca("recorte-aqui")
        // Con el lazo no hay círculo que llevar.
        chip("recorte-h-lasso"); assertTrue(!hay("recorte-mandos") && !hay("recorte-aqui")); chip("recorte-h-brush"); assertTrue(hay("recorte-aqui")); toca("recorte-usar"); espera("diseno-lienzo")
        val m = PhotoCuts.read(DesignProjects.path(d.id, disco(d.id).page.item(1)!!.cut!!))!!; assertEquals(1f, m.at(0.3, 0.4), 0.03f); assertEquals(0f, m.at(0.7, 0.4), 0.03f); assertEquals(1f, m.at(0.77, 0.4), 0.03f); assertEquals(1f, m.at(0.1, 0.9), 0.03f); assertEquals(0f, m.at(0.5, 0.4), 0.03f)
    } }

    @Test fun elCirculoNoSePierdeDeVista() { val d = CutDesk("x", diseno().page.item(1)!!); d.stop(); d.shot = androidx.compose.ui.graphics.ImageBitmap(10, 9); d.view = PageZoom.whole(400f, 360f, 1000f, 900f)
        fun sitio() = d.view!!.let { it.x + d.spot.first * it.width to it.y + d.spot.second * it.height }
        fun seVe() = sitio().let { (x, y) -> x in -0.5f..400.5f && y in -0.5f..360.5f }
        d.hands(true); assertEquals(0.5f, d.spot.first, 0.001f); d.aim(0.1f, 0.9f); val antes = sitio()
        // Ampliar con el botón va hacia el círculo, y volver lo deja entero.
        repeat(4) { d.near(1.6f); assertTrue(seVe()) }; assertEquals(antes.first, sitio().first, 1f); assertEquals(antes.second, sitio().second, 1f); d.aim(0.9f, 0.1f); assertTrue(seVe(), "la foto sigue al círculo")
        // Con dos dedos sí se puede perder: al pintar vuelve a la vista.
        d.view = d.view!!.zoom(1f, dx = 9_000f, dy = -9_000f); assertTrue(!seVe()); d.dab(); assertTrue(seVe()); assertEquals(1, d.now.strokes.size); repeat(5) { d.near(1 / 1.6f) }; assertEquals(1f, d.view!!.scale)
        // A medias no se cuela: ni con un trazo del dedo ni con algo en marcha.
        d.live = d.now; d.dab(); assertEquals(1, d.now.strokes.size); d.live = null; d.start(com.allthis.ios.ui.CutJob.INVERT); d.dab(); assertEquals(1, d.now.strokes.size); d.stop(); d.undo(); d.erase = true; d.dab(); assertTrue(d.now.blank && !d.canUndo)
        // Con el lazo, el botón amplía por el centro, como siempre.
        d.erase = false; d.tool = CutTool.LASSO; d.near(2f); assertEquals(-200f, d.view!!.x, 1f) }

    @Test fun eligiendoObjetosYSinSitio() { val d = diseno(); val a = ZoneArea.of(100, 90) { x, y -> if (x in 10..30 && y in 20..60) 1f else 0f }!!; val b = ZoneArea.of(100, 90) { x, y -> if (x in 60..80 && y in 20..60) 1f else 0f }!!; PhotoFinder.objects = { _, _ -> PhotoThings(listOf(a, b)) to null }
        en(Screen.Design(d.id)) { elige(); abreRecorte(); toca("recorte-buscar-object"); espera("editor-objeto-1"); toca("editor-objeto-0"); toca("editor-objeto-1"); toca("editor-objetos-usar"); waitUntil(timeoutMillis = 15_000) { puede("recorte-usar") }
            AppDisk.fakeSpace = null; val dir = File(DesignProjects.dir(d.id)); toca("recorte-usar"); espera("diseno-lienzo"); val m = PhotoCuts.read(DesignProjects.path(d.id, disco(d.id).page.item(1)!!.cut!!))!!; assertEquals(1f, m.at(0.2, 0.4)); assertEquals(1f, m.at(0.7, 0.4)); assertEquals(0f, m.at(0.45, 0.4)); assertEquals(1, dir.list()!!.count { it.startsWith("corte-") }) } }

    /** Vision no se puede parar: la búsqueda cancelada acaba cuando quiere, y no puede quitarle la foto a la siguiente. */
    @Test fun cancelarUnaBusquedaNoEstropeaLaSiguiente() { val d = diseno(); val suelta = java.util.concurrent.CountDownLatch(1); val veces = java.util.concurrent.atomic.AtomicInteger()
        PhotoFinder.answer = { f, _ -> if (veces.incrementAndGet() == 1) suelta.await(10, java.util.concurrent.TimeUnit.SECONDS); if (File(f).exists()) silueta to null else null to "No se puede leer la foto." }
        en(Screen.Design(d.id)) { elige(); abreRecorte(); toca("recorte-buscar-person"); waitUntil(timeoutMillis = 15_000) { veces.get() == 1 }; toca("recorte-cancelar"); assertTrue(!puede("recorte-usar"))
            // Mientras la vieja sigue, se puede pintar y dar la vuelta.
            pasa(0.4f to 0.3f, 0.6f to 0.6f); toca("recorte-invertir"); nada("recorte-haciendo"); toca("recorte-deshacer"); toca("recorte-deshacer"); toca("recorte-buscar-subject"); Thread.sleep(700); suelta.countDown(); waitUntil(timeoutMillis = 15_000) { puede("recorte-usar") }; assertTrue(!hay("recorte-error")); assertEquals(2, veces.get())
            waitUntil(timeoutMillis = 5_000) { File(AppDisk.caches()).list().orEmpty().none { it.startsWith("recorte-") } } } }

    @Test fun trasUnBloqueoSigueLoMarcado() { for (encima in listOf(false, true)) { val d = diseno(); val p = montaje(null)
        val store = Store().apply { update { it.copy(themeKey = "emerald", animationsOn = false, lockOn = true, lockAfterSeconds = 0) } }; Biometrics.available = "Face ID"; Biometrics.succeed = true
        try { runSkikoComposeUiTest(Size(390f, 844f), Density(1f)) { setContent { EnHiloInterfaz { AllThisIosApp(store, if (encima) Screen.PhotoProject(p.id) else Screen.Design(d.id)) } }; waitForIdle()
            if (encima) { espera("editor-vista"); irACapas(); toca("editor-capa-1") } else elige()
            abreRecorte(); pasa(0.4f to 0.3f, 0.6f to 0.6f); pasa(0.3f to 0.8f, 0.7f to 0.8f); Biometrics.succeed = false; Biometrics.background!!.invoke(); waitForIdle(); assertTrue(!hay("recorte")); Biometrics.succeed = true; Biometrics.foreground!!.invoke(); waitForIdle()
            espera("recorte"); nada("recorte-haciendo"); assertTrue(puede("recorte-usar") && puede("recorte-deshacer"), "$encima"); toca("recorte-deshacer"); assertTrue(puede("recorte-deshacer") && puede("recorte-rehacer")); toca("recorte-rehacer"); toca("recorte-usar"); nada("recorte")
            val (i, ruta) = if (encima) PhotoProjects.load(p.id).project!!.history.current.layers!!.items.single().let { it to PhotoProjects.path(p.id, it.cut!!) } else disco(d.id).page.item(1)!!.let { it to DesignProjects.path(d.id, it.cut!!) }; val m = PhotoCuts.read(ruta)!!; assertNotNull(i.cut); assertEquals(1f, m.at(0.5, 0.45), 0.02f); assertEquals(1f, m.at(0.5, 0.8), 0.02f)
            // Abrirlo otra vez empieza por lo guardado, no por lo de antes.
            toca("diseno-recortar"); espera("recorte"); nada("recorte-haciendo"); assertTrue(!puede("recorte-deshacer") && puede("recorte-usar"))
        } } finally { Biometrics.available = null; NodeLock.lockAll() } } }

    @Test fun adaptarElDisenoNoCortaLaSilueta() { val d = recorta(diseno()); val a = d.page.item(1)!!; val b = CutBox.of(silueta)!!
        for (fit in DesignFit.entries) for ((w, h) in listOf(1080 to 1920, 1920 to 1080, 500 to 500)) for (p in listOf(d.page, d.page.edit(1) { Designs.scaled(it, 0.3f) }, d.page.edit(1) { Designs.scaled(it, 1080 / a.h) })) { val i = DesignAdapt.page(p, w, h, fit) { null }.item(1)!!; assertEquals(a.w / a.h, i.w / i.h, 0.01f, "$fit $w×$h"); val (k, ox, oy) = i.crop()
            assertTrue(ox + b.left * 1000 * k >= -1 && ox + b.right * 1000 * k <= i.w + 1 && oy + b.top * 900 * k >= -1 && oy + b.bottom * 900 * k <= i.h + 1, "$fit $w×$h") } }

    /** El mismo recorrido encima de una foto. */
    @Test fun encimaDeUnaFoto() { val p = montaje(null); PhotoFinder.answer = { _, _ -> silueta to null }
        en(Screen.PhotoProject(p.id)) { espera("editor-vista"); irACapas(); toca("editor-capa-1"); abreRecorte(); toca("recorte-buscar-person"); waitUntil(timeoutMillis = 15_000) { puede("recorte-usar") }; toca("recorte-usar"); espera("editor-vista"); val h = PhotoProjects.load(p.id).project!!.history; val i = h.current.layers!!.items.single(); assertEquals(silueta, PhotoCuts.read(PhotoProjects.path(p.id, i.cut!!)))
            assertNull(h.undo().current.layers!!.items.single().cut); assertTrue(!hay("editor-capas-aviso")) } }
    private fun montaje(cut: ZoneArea?): PhotoProject { val p = PhotoProjects.create(archivo(tarde()), "Tarde", 1000).getOrThrow(); val b = PhotoProjects.bringBack(p.id, archivo(retrato())).getOrThrow(); val hoja = PhotoLayers.page(1200, 900); val i = Designs.image(hoja, b.file, b.w, b.h).copy(id = 1); val f = cut?.let { PhotoCuts.write(PhotoProjects.path(p.id, "").trimEnd('/'), it) }
        return p.copy(history = p.history.push(PhotoEdit(layers = hoja.copy(items = listOf(if (cut == null) i else i.cutTo(f, CutBox.of(cut)!!)))))).also { PhotoProjects.save(it).getOrThrow() } }

    @Test fun capturas() { Assume.assumeTrue(System.getenv("SIN_CAPTURAS") == null); PhotoFinder.answer = { _, _ -> silueta to null }; PhotoFinder.objects = { _, _ -> PhotoThings(listOf(silueta, ZoneArea.of(100, 90) { x, y -> if (x in 5..15 && y in 6..18) 1f else 0f }!!)) to null }
        fun SkikoComposeUiTest.foto(n: String) { Thread.sleep(250); waitForIdle(); File(out, "$n.png").writeBytes(Image.makeFromBitmap(onAllNodes(isRoot())[0].captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        for ((w, alto, letra, tema) in listOf(listOf(320, 568, 1f, "emerald"), listOf(430, 932, 1f, "obsidian"), listOf(320, 568, 2f, "sage"), listOf(430, 932, 2f, "emerald"))) { val n = "${w}_${((letra as Float) * 100).toInt()}"; val p = montaje(null)
            en(Screen.PhotoProject(p.id), w as Int, alto as Int, letra, tema as String, 2f) { espera("editor-vista"); irACapas(); toca("editor-capa-1"); toca("diseno-h-cut"); foto("${n}_1_opcion"); toca("diseno-recortar"); espera("recorte"); nada("recorte-haciendo"); foto("${n}_2_vacio"); toca("recorte-mandos"); pon("recorte-x", 0.5f); pon("recorte-y", 0.45f); toca("recorte-aqui"); foto("${n}_2_mandos"); toca("recorte-deshacer")
                chip("recorte-buscar-object"); espera("editor-objeto-1"); toca("editor-objeto-1"); foto("${n}_3_objetos"); toca("editor-objetos-cancelar"); toca("recorte-buscar-person"); waitUntil(timeoutMillis = 15_000) { puede("recorte-usar") }; foto("${n}_4_persona"); toca("recorte-ver"); foto("${n}_5_como_queda"); toca("recorte-usar"); espera("editor-vista"); foto("${n}_6_montaje") } }
    }
}
