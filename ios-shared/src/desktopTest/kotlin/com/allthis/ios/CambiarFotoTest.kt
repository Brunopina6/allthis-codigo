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

/** Fotomontaje, bloque M2: cambiar la foto de abajo sin perder lo montado encima. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class CambiarFotoTest {
    private val out = File(System.getenv("ALLTHIS_CAPTURAS_ALLEDIT")?.let { "$it/cambiar" } ?: "build/capturas-cambiar").apply { mkdirs() }
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-cambiar").toFile().path); PhotoEngine.failWith = null; AppDisk.fakeSpace = null; MediaSave.saved.clear(); MediaSave.refuse = null; PhotoFinder.answer = null; PhotoFinder.objects = null; VideoEngine.fake = VideoFicticio() }
    @After fun luego() { PhotoFinder.answer = null; PhotoFinder.objects = null; VideoEngine.fake = null; PhotoPicker.cancel(); PhotoPicker.hold = false; Device.photo = null; PhotoExporter.states.value.keys.forEach(PhotoExporter::forget) }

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

    private fun liso(w: Int, h: Int, c: Int) = archivo(BufferedImage(w, h, BufferedImage.TYPE_INT_RGB).also { val g = it.createGraphics(); g.color = Color(c); g.fillRect(0, 0, w, h); g.dispose() })
    private fun trae(p: PhotoProject, path: String) = PhotoProjects.bringBack(p.id, path).getOrThrow()
    private fun dibuja(p: PhotoProject, e: PhotoEdit): BufferedImage { val o = AppDisk.temp() + "/d-${System.nanoTime()}.png"; assertNull(PhotoEngine.render(PhotoProjects.original(p), PhotoProjects.sourced(p, PhotoGeometry.plan(p.width, p.height, e)), 1f, o)); return ImageIO.read(File(o)) }
    private fun roja() = PhotoProjects.create(liso(800, 600, 0xFF0000), "Roja", 1000).getOrThrow()
    private fun ZonePhoto.sola() = PhotoZone(ZoneKind.BRUSH, invert = true, photo = this)

    @Test fun tapaTodaLaFoto() { val p = roja(); val f = trae(p, liso(900, 300, 0x00C800)); val (e, n) = GroundPlace.put(PhotoEdit(), f)!!; assertEquals(0, n); assertTrue(e.zones[0].ground && e.zones[0].acts); val r = dibuja(p, e); assertEquals(800 to 600, r.width to r.height)
        for ((x, y) in listOf(0 to 0, 799 to 0, 0 to 599, 799 to 599, 400 to 300)) assertEquals(0xFF00C800.toInt(), r.getRGB(x, y), "$x $y")
        // Girada y recortada también llena el marco.
        val g = dibuja(p, e.copy(turns = 1, aspect = "1:1")); assertEquals(0xFF00C800.toInt(), g.getRGB(0, 0)); assertEquals(0xFF00C800.toInt(), g.getRGB(g.width - 1, g.height - 1))
        // El original, igual.
        assertTrue(PhotoProjects.intact(p)) }

    /** Lo que hubiera antes queda debajo: ni se ve, ni deja partes transparentes, ni obliga a exportar en PNG. */
    @Test fun loDeAntesQuedaDebajo() { val p = roja(); val f = trae(p, liso(800, 600, 0x00C800)); val quita = PhotoZone(ZoneKind.OVAL, fill = PhotoZone.CLEAR); val otra = PhotoZone(ZoneKind.OVAL, photo = trae(p, liso(80, 60, 0x0000FF))); val antes = PhotoEdit(zones = listOf(otra, quita)); assertTrue(antes.clears); val (e, n) = GroundPlace.put(antes, f)!!; assertEquals(2, n); assertTrue(!e.clears); assertEquals(listOf(e.zones[2]), e.seenZones); val r = dibuja(p, e); for (x in listOf(5, 400, 795)) assertEquals(0xFF00C800.toInt(), r.getRGB(x, 300))
        // Lo que se añade después sí se nota, y lo pintado en ella recupera la de antes, con sus zonas.
        val luego = e.copy(zones = e.zones + PhotoZone(ZoneKind.OVAL, fill = 0xFFFFFFFF)); assertEquals(0xFFFFFFFF.toInt(), dibuja(p, luego).getRGB(400, 300)); assertEquals(0xFF00C800.toInt(), dibuja(p, luego).getRGB(3, 3))
        val trazo = StrokeMaker(800, 600, 0.05f, 0f, false).also { it.add(0.1f, 0.1f); it.add(0.12f, 0.1f) }.strokes; val pinta = PhotoEdit(zones = listOf(f.sola().copy(strokes = trazo))); val q = dibuja(p, pinta); assertEquals(0xFFFF0000.toInt(), q.getRGB(85, 60)); assertEquals(0xFF00C800.toInt(), q.getRGB(600, 500)); assertTrue(e.copy(zones = listOf(quita) + pinta.zones).seenZones.size == 2)
        // Sin otra foto entera, todo como antes.
        assertEquals(antes.zones, antes.seenZones) }

    @Test fun cambiarlaOtraVezConservaSusAjustes() { val f = ZonePhoto("fondo-1.jpg", 80, 60); val g = f.copy(file = "fondo-2.jpg"); val e = PhotoEdit(zones = listOf(PhotoZone(exposure = 0.3f), f.sola().copy(warmth = 0.4f))); assertEquals(e.copy(zones = listOf(e.zones[0], g.sola().copy(warmth = 0.4f))) to 1, GroundPlace.put(e, g)); assertNull(GroundPlace.put(PhotoEdit(zones = List(PhotoZone.LIMIT) { PhotoZone(exposure = 0.1f) }), f)); assertEquals(listOf("Óvalo 1", "Otra foto", "Pincel 1"), zoneNames(e.zones + PhotoZone(ZoneKind.BRUSH))); assertEquals(listOf("Otra foto", "Otra foto 2"), zoneNames(listOf(f.sola(), g.sola()))) }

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
    private fun montaje(cut: ZoneArea?): PhotoProject { val p = PhotoProjects.create(archivo(tarde()), "Tarde", 1000).getOrThrow(); val b = PhotoProjects.bringBack(p.id, archivo(retrato())).getOrThrow(); val hoja = PhotoLayers.page(1200, 900); val i = Designs.image(hoja, b.file, b.w, b.h).copy(id = 1); val f = cut?.let { PhotoCuts.write(PhotoProjects.path(p.id, "").trimEnd('/'), it) }
        return p.copy(history = p.history.push(PhotoEdit(layers = hoja.copy(items = listOf(if (cut == null) i else i.cutTo(f, CutBox.of(cut)!!)))))).also { PhotoProjects.save(it).getOrThrow() } }

    private fun capas(p: PhotoProject) = PhotoProjects.load(p.id).also { assertNull(it.problem) }.project!!.history.current
    private fun SkikoComposeUiTest.cambia(p: PhotoProject, im: BufferedImage) { Device.photo = archivo(im); toca("editor-seccion-layers"); toca("editor-grupo-otra-foto"); waitUntil(timeoutMillis = 15_000) { capas(p).zones.any { it.ground } }; espera("editor-zona-otra-foto") }
    private fun playa() = BufferedImage(700, 1000, BufferedImage.TYPE_INT_RGB).also { val g = it.createGraphics(); g.paint = java.awt.GradientPaint(0f, 0f, Color(0x8FD3F4), 0f, 520f, Color(0xE8F8FF)); g.fillRect(0, 0, 700, 1000); g.color = Color(0x2A9DB5); g.fillRect(0, 500, 700, 180); g.color = Color(0xF2D8A0); g.fillRect(0, 660, 700, 340); g.dispose() }

    /** El recorrido entero: cambiar la foto, colocarla, deshacer, volver a cambiar y quitarla. Las capas no se mueven. */
    @Test fun lasCapasSeQuedan() { val p = montaje(silueta); val antes = capas(p).layers!!; en(Screen.PhotoProject(p.id)) { espera("editor-vista"); cambia(p, playa()); assertEquals(antes, capas(p).layers); assertTrue(hay("editor-zona-elegida")); val f = capas(p).zones.single().photo!!; toca("editor-fondo-y-mas"); assertTrue(capas(p).zones.single().photo!!.cy > f.cy)
        // Otra vez, desde el mismo botón: lleva a la que hay, no pide otra.
        toca("editor-listo"); toca("editor-seccion-retouch"); toca("editor-grupo-otra-foto"); espera("editor-fondo-otra"); assertEquals(1, capas(p).zones.size); toca("editor-fondo-quitar"); assertTrue(capas(p).zones.isEmpty()); toca("editor-deshacer"); assertTrue(capas(p).zones.single().ground); repeat(2) { toca("editor-deshacer") }; assertEquals(antes, capas(p).layers); assertTrue(capas(p).zones.isEmpty()) }
        assertTrue(PhotoProjects.intact(p)) }

    /** Lo exportado: la playa detrás y el recorte en el mismo sitio, del mismo color. */
    @Test fun saleAlExportar() { val p = montaje(silueta); fun sale(): BufferedImage { val q = PhotoProjects.load(p.id).project!!; var r: BufferedImage? = null; runSkikoComposeUiTest(Size(100f, 100f), Density(1f)) { var ink: LayerInk? = null; setContent { ink = LayerInk(LocalFontFamilyResolver.current) }; waitForIdle(); val o = runBlocking { PhotoExport.render(q, ExportSize.FULL, ExportQuality.HIGH, ink = ink) }; assertNull(o.error); r = ImageIO.read(File(o.path!!)) }; return r!! }
        val uno = sale(); en(Screen.PhotoProject(p.id)) { espera("editor-vista"); cambia(p, playa()) }; val dos = sale(); assertEquals(uno.width to uno.height, dos.width to dos.height); fun lejos(x: Int, y: Int) = listOf(0, 8, 16).maxOf { abs((uno.getRGB(x, y) shr it and 255) - (dos.getRGB(x, y) shr it and 255)) }
        val i = capas(p).layers!!.items.single(); val hoja = capas(p).layers!!; val k = uno.width / hoja.width.toFloat(); assertTrue(lejos((i.x * k).toInt(), (i.y * k).toInt()) < 12, "el jersey"); for ((x, y) in listOf(10 to 10, uno.width - 10 to uno.height - 10)) assertTrue(lejos(x, y) > 40, "$x $y") }

    /** Llega mientras se dibuja: el trazo no se corta, y no se cambia de panel. */
    @Test fun llegaDibujando() { val p = montaje(silueta); en(Screen.PhotoProject(p.id)) { espera("editor-vista"); PhotoPicker.hold = true; Device.photo = archivo(playa()); toca("editor-seccion-layers"); toca("editor-grupo-otra-foto"); toca("editor-seccion-elements"); toca("editor-grupo-dibujar"); espera("lapiz-lienzo"); val n = onNodeWithTag("lapiz-lienzo"); val s = n.fetchSemanticsNode().size
        n.performTouchInput { down(Offset(s.width * 0.3f, s.height * 0.3f)); repeat(5) { advanceEventTime(16); moveBy(Offset(10f, 5f)) } }; PhotoPicker.deliver(); Thread.sleep(800); waitForIdle(); assertTrue(capas(p).zones.isEmpty(), "espera al dedo"); n.performTouchInput { repeat(5) { advanceEventTime(16); moveBy(Offset(5f, 10f)) }; up() }; waitUntil(timeoutMillis = 15_000) { capas(p).zones.any { it.ground } }; waitForIdle()
        assertTrue(hay("lapiz-lienzo") && !hay("editor-zona-otra-foto")); assertEquals(2, capas(p).layers!!.items.size, "el trazo sigue") } }

    /** Lo que se estaba buscando en la de antes no se pone encima de la nueva. */
    @Test fun loEncontradoTardeNoSePone() { val puerta = java.util.concurrent.CountDownLatch(1); PhotoFinder.answer = { _, _ -> puerta.await(20, java.util.concurrent.TimeUnit.SECONDS); silueta to null }; val p = montaje(silueta); en(Screen.PhotoProject(p.id)) { espera("editor-vista"); cambia(p, playa()); toca("editor-deshacer"); toca("editor-zona-nueva-person"); espera("editor-zona-buscando"); toca("editor-rehacer"); assertTrue(capas(p).zones.single().ground); puerta.countDown(); espera("editor-zona-buscar-error"); assertEquals(1, capas(p).zones.size); onNodeWithTag("editor-zona-buscar-reintentar").assertIsNotEnabled() } }

    /** Una zona de la foto de antes no puede poner su forma encima de la nueva. */
    @Test fun lasZonasTapadasNoSeTocan() { PhotoFinder.answer = { _, _ -> silueta to null }; val p = montaje(silueta).let { q -> q.copy(history = q.history.push(q.history.current.copy(zones = listOf(PhotoZone(ZoneKind.PERSON, exposure = 0.8f, area = silueta))))).also { PhotoProjects.save(it).getOrThrow() } }; en(Screen.PhotoProject(p.id)) { espera("editor-vista"); cambia(p, playa()); assertTrue(!hay("editor-zona-invertir")); toca("editor-zona-0"); espera("editor-zona-tapada"); assertTrue(!hay("editor-zona-fondo-quitar") && !hay("editor-zona-duplicar")); val e = capas(p); onNodeWithTag("editor-zonas-dibujo").performTouchInput { down(center); repeat(5) { advanceEventTime(16); moveBy(Offset(9f, 0f)) }; up() }; waitForIdle(); assertEquals(e, capas(p)); toca("editor-zona-1"); toca("editor-fondo-quitar"); toca("editor-zona-elegida"); assertTrue(hay("editor-zona-fondo-quitar"))
        toca("editor-deshacer"); toca("editor-listo"); toca("editor-seccion-adjust"); toca("editor-grupo-perspectiva"); assertTrue(hay("editor-forma-otra-foto")); onNodeWithTag("editor-esquinas").assertIsNotEnabled() } }

    @Test fun sinSitioSeDiceAntesDeElegir() { val p = montaje(silueta).let { q -> q.copy(history = q.history.push(q.history.current.copy(zones = List(PhotoZone.LIMIT) { PhotoZone(x = it / 10f, exposure = 0.1f) }))).also { PhotoProjects.save(it).getOrThrow() } }; Device.photo = archivo(playa()); en(Screen.PhotoProject(p.id)) { espera("editor-vista"); toca("editor-seccion-layers"); toca("editor-grupo-otra-foto"); espera("editor-fondo-error"); assertNull(PhotoBacks.state.value.adding); assertEquals(PhotoZone.LIMIT, capas(p).zones.size) } }

    /** Cambiar la foto de una capa recortada avisa de que entra entera. */
    @Test fun laCapaRecortadaAvisa() { val p = montaje(silueta); en(Screen.PhotoProject(p.id)) { espera("editor-vista"); irACapas(); toca("editor-capa-1"); toca("diseno-h-content"); assertTrue(hay("diseno-cambiar-recortada")); val i = capas(p).layers!!.items.single(); Device.photo = archivo(playa()); toca("diseno-cambiar-foto"); waitUntil(timeoutMillis = 15_000) { capas(p).layers!!.items.single().file != i.file }; val j = capas(p).layers!!.items.single(); assertNull(j.cut); assertEquals(listOf(i.x, i.y, i.w, i.h), listOf(j.x, j.y, j.w, j.h)); waitForIdle(); assertTrue(!hay("diseno-cambiar-recortada")) } }

    /** Con el proyecto cerrado mientras llega, se pone igual. */
    @Test fun llegaConElEditorCerrado() { val p = montaje(silueta); Device.photo = archivo(playa()); PhotoBacks.pick(p.id, GroundPlace, kotlinx.coroutines.Dispatchers.Default); val fin = System.currentTimeMillis() + 15_000; while (capas(p).zones.isEmpty() && System.currentTimeMillis() < fin) Thread.sleep(20); assertTrue(capas(p).zones.single().ground); assertEquals(1, capas(p).layers!!.items.size) }

    /** Buscar personas mira la foto del proyecto: con otra puesta no se ofrece, y se dice. «Fondo» lleva a la nueva. */
    @Test fun conOtraFotoNoSeBuscaEnLaDeAntes() { PhotoFinder.answer = { _, _ -> silueta to null }; val p = montaje(silueta); en(Screen.PhotoProject(p.id)) { espera("editor-vista"); cambia(p, playa()); for (k in listOf("subject", "person", "object")) onNodeWithTag("editor-zona-nueva-$k").assertIsNotEnabled(); assertTrue(puede("editor-zona-nueva-oval")); toca("editor-listo"); toca("editor-seccion-retouch"); toca("editor-grupo-fondo"); espera("editor-fondo-otra"); assertEquals(1, capas(p).zones.size); toca("editor-fondo-quitar"); assertTrue(puede("editor-zona-nueva-person")) } }

    @Test fun capturas() { Assume.assumeTrue(System.getenv("SIN_CAPTURAS") == null)
        fun SkikoComposeUiTest.foto(n: String) { Thread.sleep(700); waitForIdle(); File(out, "$n.png").writeBytes(Image.makeFromBitmap(onAllNodes(isRoot())[0].captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        for ((w, alto, letra, tema) in listOf(listOf(320, 568, 1f, "emerald"), listOf(430, 932, 1f, "obsidian"), listOf(320, 568, 2f, "sage"), listOf(430, 932, 2f, "emerald"))) { val n = "${w}_${((letra as Float) * 100).toInt()}"; val p = montaje(silueta)
            en(Screen.PhotoProject(p.id), w as Int, alto as Int, letra, tema as String, 2f) { espera("editor-vista"); foto("${n}_1_antes"); cambia(p, playa()); foto("${n}_2_colocar"); toca("editor-listo"); foto("${n}_3_despues"); toca("editor-seccion-retouch"); foto("${n}_4_retoque") } } }
}
