package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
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
import androidx.compose.ui.test.click
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.Device
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.BrushMask
import com.allthis.ios.data.EditHistory
import com.allthis.ios.data.PhotoGeometry
import com.allthis.ios.data.PhotoRenders
import com.allthis.ios.data.MediaSave
import com.allthis.ios.data.PhotoExport
import com.allthis.ios.data.PhotoExporter
import com.allthis.ios.data.ExportQuality
import com.allthis.ios.data.ExportRequest
import com.allthis.ios.data.ExportSize
import com.allthis.ios.data.ExportState
import com.allthis.ios.data.PhotoDetail
import com.allthis.ios.data.PhotoWindow
import com.allthis.ios.data.PhotoZone
import com.allthis.ios.data.StrokeMaker
import com.allthis.ios.data.ZoneStroke
import com.allthis.ios.data.ZoneKind
import com.allthis.ios.data.ZoneView
import com.allthis.ios.data.PhotoEdit
import com.allthis.ios.data.PhotoEngine
import com.allthis.ios.data.PhotoFinder
import com.allthis.ios.data.ZoneArea
import com.allthis.ios.data.PhotoProject
import com.allthis.ios.data.PhotoProjects
import com.allthis.ios.data.Store
import com.allthis.ios.ui.IosThemes
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import java.util.concurrent.CountDownLatch
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Bloque 2e (2 de 3) del editor de fotos: quitar el fondo y guardar en PNG con lo transparente. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class EditorRecorteTest {
    private val out = File("build/capturas-editor").apply { mkdirs() }
    private lateinit var p: PhotoProject
    private val area = ZoneArea.of(800, 600) { x, y -> (((1 - kotlin.math.hypot((x - 400) / 200f, (y - 300) / 200f)) * 40) + 0.5f).coerceIn(0f, 1f) }!!
    private fun gris(w: Int, h: Int): String { val im = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB); im.createGraphics().apply { color = Color(100, 100, 100); fillRect(0, 0, w, h); dispose() }; return File(AppDisk.temp(), "gris-${System.nanoTime()}.png").also { ImageIO.write(im, "png", it) }.path.replace('\\', '/') }
    private val h get() = PhotoProjects.load(p.id).project!!.history
    private val zonas get() = h.current.zones
    private fun guarda(e: PhotoEdit) { p = p.copy(history = p.history.push(e)); PhotoProjects.save(p).getOrThrow() }
    private fun foto(w: Int, h: Int, c: (Int, Int) -> Int): PhotoProject { val im = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB); for (y in 0 until h) for (x in 0 until w) im.setRGB(x, y, c(x, y)); val f = File(AppDisk.temp(), "f-${System.nanoTime()}.png"); ImageIO.write(im, "png", f); return PhotoProjects.create(f.path.replace('\\', '/'), "Ficticia", 1000).getOrThrow() }
    private fun fondo(blur: Float = 0f, fill: Long? = null) = PhotoZone(ZoneKind.SUBJECT, invert = true, area = area, blur = blur, fill = fill)
    private fun BufferedImage.rgb(x: Int, y: Int) = getRGB(x, y).let { listOf((it shr 16) and 255, (it shr 8) and 255, it and 255) }
    private fun sucio(x: Int, y: Int) = ((x * 7919 + y * 104729) xor (x * y)).let { (it and 63) + (if ((x / 40 + y / 40) % 2 == 0) 150 else 40) }.let { v -> (v shl 16) or ((v * 3 / 4) shl 8) or (255 - v) }
    private fun en(w: Int = 390, alto: Int = 844, letra: Float = 1f, tema: String = "sage", px: Float = 1f, block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) {
        val store = Store().apply { update { it.copy(themeKey = tema, animationsOn = false) } }
        setContent { EnHiloInterfaz { AllThisIosApp(store, Screen.PhotoProject(p.id)) } }
        espera("editor-vista"); onNodeWithTag("editor-grupo-zonas").performClick(); waitForIdle(); block()
    }
    private fun SkikoComposeUiTest.espera(tag: String) = waitUntil(timeoutMillis = 15_000) { onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    private fun SkikoComposeUiTest.lleva(tag: String): SemanticsNodeInteraction {
        val n = onNodeWithTag(tag).performScrollTo(); waitForIdle(); val panel = onNodeWithTag("editor-panel"); val caja = panel.fetchSemanticsNode().boundsInRoot; val s = n.fetchSemanticsNode(); val y = s.positionInRoot.y
        val by = if (y < caja.top) y - caja.top else maxOf(0f, minOf(y + s.size.height - caja.bottom, y - caja.top)); if (by != 0f) { panel.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, by) }; waitForIdle() }
        return n
    }
    private fun SkikoComposeUiTest.toca(tag: String) { lleva(tag).performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.hay(tag: String) = onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.texto() = lleva("editor-zona-elegida").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()

    private val nada get() = fondo(fill = PhotoZone.CLEAR)
    private fun olvida() = PhotoExporter.states.value.keys.forEach(PhotoExporter::forget)
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-recorte").toFile().path); PhotoEngine.failWith = null; olvida(); MediaSave.saved.clear(); MediaSave.files.clear(); MediaSave.refuse = null; PhotoExporter.whole = PhotoProjects.MAX_READ; Device.shared = null; PhotoFinder.answer = { _, _ -> area to null }; p = foto(800, 600, ::roja) }
    @After fun luego() { PhotoFinder.answer = null; olvida(); MediaSave.saved.clear(); PhotoExporter.whole = PhotoProjects.MAX_READ }
    /** Sujeto rojo y fondo verde, mezclados en el borde como en una foto. */
    private fun roja(x: Int, y: Int): Int { val k = area.at((x + 0.5) / 800, (y + 0.5) / 600); return ((k * 255).toInt() shl 16) or (((1 - k) * 255).toInt() shl 8) }
    private fun dibuja(e: PhotoEdit, ext: String = "png", q: PhotoProject = p): BufferedImage { val o = AppDisk.temp() + "/d-${System.nanoTime()}.$ext"; assertNull(PhotoEngine.render(PhotoProjects.original(q), PhotoGeometry.plan(q.width, q.height, e), 1f, o)); return ImageIO.read(File(o)) }
    private fun BufferedImage.a(x: Int, y: Int) = getRGB(x, y) ushr 24
    private fun espero(que: () -> Boolean) { val t = System.currentTimeMillis(); while (!que()) { assertTrue(System.currentTimeMillis() - t < 15_000); Thread.sleep(20) } }

    @Test fun loQuitadoEsTransparenteYNoSeRecupera() {
        val r = dibuja(PhotoEdit(zones = listOf(nada))); assertTrue(r.colorModel.hasAlpha()); var medios = 0; var peor = 0f
        for (y in 0 until 600) for (x in 0 until 800) { val k = area.at((x + 0.5) / 800, (y + 0.5) / 600); assertTrue(abs(r.a(x, y) - k * 255) <= 1, "$x $y")
            if (r.a(x, y) == 0) assertEquals(0, r.getRGB(x, y)) else if (k == 1f) assertEquals(0xFFFF0000.toInt(), r.getRGB(x, y)) else if (k > 0) { medios++
                // El borde, que en la foto lleva verde del fondo, sale rojo.
                // Lo que se nota de un error es su parte opaca.
                peor = maxOf(peor, r.rgb(x, y).let { maxOf(255 - it[0], it[1]) * k }) } }
        println("CERCO peor $peor de 64"); assertTrue(peor <= 5, "$peor")
        assertTrue(medios > 500)
    }

    /** Con otro color detrás tampoco queda cerco: el borde es la mezcla del sujeto y el color nuevo. Con lo que se queda igual que lo que se va, no cambia nada. */
    @Test fun elColorNuevoNoDejaCerco() {
        val r = dibuja(PhotoEdit(zones = listOf(fondo(fill = 0xFF0000FF)))); for (y in 0 until 600 step 2) for (x in 0 until 800) { val k = area.at((x + 0.5) / 800, (y + 0.5) / 600); assertTrue(r.rgb(x, y).let { it[1] <= 20 && abs(it[0] - k * 255) <= 21 && abs(it[2] - (1 - k) * 255) <= 2 }, "$x $y $k ${r.rgb(x, y)}") }
        val lisa = foto(800, 600) { _, _ -> 0x6496C8 }; val s = dibuja(PhotoEdit(zones = listOf(nada)), q = lisa); for (y in 0 until 600 step 2) for (x in 0 until 800) if (s.a(x, y) > 0) s.rgb(x, y).zip(listOf(0x64, 0x96, 0xC8)).forEach { (a, b) -> assertTrue(abs(a - b) <= 1) }
        // Una selección que se queda corta (dentro del sujeto) no cambia el color del sujeto ni se pasa.
        val ancha = foto(800, 600) { x, y -> if (kotlin.math.hypot(x - 400f, y - 300f) < 260) 0xC86432 else 0x2060C0 }; val t = dibuja(PhotoEdit(zones = listOf(nada)), q = ancha); for (y in 0 until 600 step 2) for (x in 0 until 800) if (t.a(x, y) > 0) t.rgb(x, y).zip(listOf(0xC8, 0x64, 0x32)).forEach { (a, b) -> assertTrue(abs(a - b) <= 1, "$x $y ${t.rgb(x, y)}") }
    }

    /** La misma silueta dos veces: los bordes casan. Colorear lo recortado, volver a poner fondo, repetir o quitar el otro lado. */
    @Test fun losBordesCasan() {
        val azul = 0xFF0000FF; fun mira(l: List<PhotoZone>, que: (Float, List<Int>, Int) -> Boolean) { val r = dibuja(PhotoEdit(zones = l)); for (y in 0 until 600 step 2) for (x in 0 until 800) { val k = area.at((x + 0.5) / 800, (y + 0.5) / 600); assertTrue(que(k, r.rgb(x, y), r.a(x, y)), "$x $y $k ${r.rgb(x, y)} ${r.a(x, y)}") } }
        mira(listOf(nada, fondo(fill = azul).copy(invert = false))) { k, c, a -> abs(a - k * 255) <= 1 && (a == 0 || c == listOf(0, 0, 255)) }
        mira(listOf(nada, fondo(fill = azul))) { k, c, a -> a == 255 && abs(c[2] - (1 - k) * 255) <= 2 && c[1] <= 20 }
        mira(listOf(nada, nada)) { k, _, a -> abs(a - k * 255) <= 1 }
        mira(listOf(nada, nada.copy(invert = false))) { _, _, a -> a == 0 }
    }

    /** La nitidez no saca un contorno del fondo que ya no está. */
    @Test fun laNitidezNoVeElFondo() {
        val q = foto(1600, 1200) { x, y -> if (area.at((x + 0.5) / 1600, (y + 0.5) / 1200) >= 0.5f) 0x4C4C4C else 0xE6E6E6 }; val con = dibuja(PhotoEdit(detail = PhotoDetail(sharpen = 1f), zones = listOf(nada)), q = q)
        var peor = 0; for (y in 0 until 1200 step 2) for (x in 0 until 1600) if (con.a(x, y) >= 250) peor = maxOf(peor, abs(con.rgb(x, y)[1] - 0x4C)); println("NITIDEZ peor $peor"); assertTrue(peor <= 12, "$peor")
        // Con el borde en seco, sin píxeles mezclados entre medias.
        val seca = ZoneArea.of(800, 600) { x, _ -> if (x < 400) 1f else 0f }!!; val d = foto(800, 600) { x, _ -> if (x < 400) 0x4C4C4C else 0xE6E6E6 }; val r = dibuja(PhotoEdit(detail = PhotoDetail(sharpen = 1f), zones = listOf(nada.copy(area = seca))), q = d); assertEquals(255, r.a(399, 300)); assertTrue(abs(r.rgb(399, 300)[1] - 0x4C) <= 2, "${r.rgb(399, 300)}")
    }

    /** Si la zona quitaba el sujeto, «Quitar el fondo» le da la vuelta: con las dos no quedaría nada. */
    @Test fun nuncaSeQuitaTodo() { val trazo = listOf(ZoneStroke(listOf(1000, 1000, 2000, 1000), 0.05f)); for (otro in listOf(emptyList(), listOf(fondo(fill = 0xFFFFFFFF)))) { guarda(PhotoEdit(zones = otro + nada.copy(invert = false, strokes = trazo))); en {
        if (otro.isNotEmpty()) { onNodeWithTag("editor-zona-1").performScrollTo().performClick(); waitForIdle() }; assertTrue("se quita de la foto" in texto()); toca("editor-zona-fondo-quitar"); assertEquals(listOf(nada.copy(strokes = trazo)), zonas.map { it.clamped() }); assertTrue("se quita el fondo" in texto()) } } }

    @Test fun conOchoZonasTambienSeDaLaVuelta() { guarda(PhotoEdit(zones = List(7) { PhotoZone(exposure = 0.1f) } + nada.copy(invert = false))); en { onNodeWithTag("editor-zona-7").performScrollTo().performClick(); waitForIdle(); lleva("editor-zona-fondo-color").assertIsNotEnabled(); toca("editor-zona-fondo-quitar"); assertEquals(8, zonas.size); assertEquals(nada, zonas[7]) } }

    @Test fun elPincelVacioDiceLaVerdad() { guarda(PhotoEdit(zones = listOf(PhotoZone(ZoneKind.BRUSH, fill = PhotoZone.CLEAR)))); en { assertTrue("pinta en la foto con el dedo" in texto()); assertTrue(!hay("editor-cuadros")); toca("editor-zona-invertir"); assertTrue("no queda nada a la vista" in texto()); assertTrue(hay("editor-cuadros"))
        toca("editor-pincel-borrar"); assertTrue("Elige Pintar" in texto()) } }

    /** Un PNG enorme llega a Fotos como archivo; las demás fotos del lote no se enteran. */
    @Test fun losMuyGrandesVanComoArchivo() { guarda(PhotoEdit(zones = listOf(nada))); PhotoExporter.whole = 100; en { onNodeWithTag("editor-grupo-exportar").performClick(); waitForIdle(); toca("editor-a-fotos"); espera("editor-exportada"); assertTrue(MediaSave.files.single().endsWith(".png")); assertEquals(0, ImageIO.read(MediaSave.saved.single().first.inputStream()).a(5, 5)); assertTrue(!File(MediaSave.files.single()).exists()) } }

    /** Donde el archivo no lo admite (la miniatura), blanco y sin restos del fondo. */
    @Test fun enJpegSaleBlanco() { val r = dibuja(PhotoEdit(zones = listOf(nada)), "jpg"); assertTrue(r.rgb(5, 5).all { it >= 253 }); r.rgb(400, 300).zip(listOf(255, 0, 0)).forEach { (a, b) -> assertTrue(abs(a - b) <= 3) }
        guarda(PhotoEdit(zones = listOf(nada))); assertNull(PhotoProjects.renderThumb(p)); assertTrue(ImageIO.read(File(PhotoProjects.thumb(p))).rgb(3, 3).all { it >= 250 }) }

    /** Core Image quiere el color ya multiplicado: lo mismo, contado de otra manera. */
    @Test fun multiplicadoDaLoMismo() {
        val z = PhotoGeometry.plan(800, 600, PhotoEdit(zones = listOf(nada))).zones!!; val img = Array(600) { y -> IntArray(800) { x -> roja(x, y) } }
        fun pasa(m: Boolean) = Array(600) { IntArray(800) }.also { o -> z.cut(true, m)!!.run(800, 600, { y, row -> img[y].copyInto(row) }) { y, row -> row.copyInto(o[y]) } }
        val a = pasa(false); val b = pasa(true)
        for (y in 0 until 600) for (x in 0 until 800) { val s = a[y][x]; val m = b[y][x]; assertEquals(s ushr 24, m ushr 24); for (n in listOf(16, 8, 0)) assertTrue(abs(((s shr n) and 255) * (s ushr 24) / 255f - ((m shr n) and 255)) <= 0.51f, "$x $y") }
        assertNull(PhotoGeometry.plan(800, 600, PhotoEdit(zones = listOf(fondo(0.5f)))).zones!!.cut(true, true))
    }

    /** Lo que va después: un color vuelve a tapar, sin mancharse de lo que ya no se ve; lo de antes desaparece con el fondo. */
    @Test fun respetaElOrden() {
        val azul = PhotoZone(ZoneKind.OVAL, x = 0f, y = 0f, w = 0.3f, h = 0.3f, soft = 1f, fill = 0xFF0000FF)
        val r = dibuja(PhotoEdit(zones = listOf(nada, azul))); assertEquals(0xFF0000FF.toInt(), r.getRGB(0, 0)); var medios = 0
        for (x in 0 until 800) if (r.a(x, 0) in 1..254) { medios++; assertEquals(listOf(0, 0, 255), r.rgb(x, 0), "$x ${r.a(x, 0)}") }; assertTrue(medios > 50)
        assertEquals(0, dibuja(PhotoEdit(zones = listOf(azul, nada))).getRGB(0, 0))
        // Dos que quitan: queda lo que dejan las dos.
        val medio = PhotoZone(ZoneKind.FADE, w = 1.5f, fill = PhotoZone.CLEAR); assertTrue(abs(dibuja(PhotoEdit(zones = listOf(nada, medio))).a(400, 300) - 128) <= 2)
    }

    /** Desenfocar después de quitar el fondo no mete en el sujeto el color de lo quitado. */
    @Test fun elDesenfoqueNoTraeLoQuitado() {
        val todo = PhotoZone(ZoneKind.OVAL, w = 1.5f, h = 1.5f, soft = 0f, blur = 1f); val limpia = foto(800, 600) { x, y -> if (area.at((x + 0.5) / 800, (y + 0.5) / 600) > 0f) 0xFF0000 else 0x00FF00 }
        val r = dibuja(PhotoEdit(zones = listOf(nada, todo)), q = limpia); for (y in 0 until 600 step 3) for (x in 0 until 800) if (r.a(x, y) > 0) assertTrue(r.rgb(x, y)[1] <= 3, "$x $y ${r.rgb(x, y)}")
        val sin = dibuja(PhotoEdit(zones = listOf(todo, nada)), q = limpia); assertTrue((0 until 800).any { sin.a(it, 300) > 200 && sin.rgb(it, 300)[1] > 60 })
    }

    /** Con nitidez, viñeta, giro y recorte: el trozo al 100 % y la vista salen como el archivo. */
    @Test fun laVistaEsElArchivo() {
        val q = foto(3200, 2400, ::sucio)
        // En una foto grande, limpiar el borde mira más lejos que el margen de siempre.
        assertTrue(PhotoGeometry.plan(6000, 4000, PhotoEdit(zones = listOf(nada))).zones!!.reach >= 0.004 * 6000 * 3)
        for (e in listOf(PhotoEdit(), PhotoEdit(turns = 1, zoom = 2f), PhotoEdit(flip = true, straighten = 12f, aspect = "1:1", detail = PhotoDetail(sharpen = 0.6f, vignette = -0.5f)))) { val con = e.copy(zones = listOf(nada)); val big = dibuja(con, q = q); val o = AppDisk.temp() + "/v.png"
            val plan = PhotoGeometry.plan(3200, 2400, con); val w = PhotoGeometry.around(plan.width / 3, plan.height / 4, 300, 200, plan.width, plan.height, plan.zones!!.reach); assertNull(PhotoProjects.renderClose(q, con, w, o)); val c = ImageIO.read(File(o))
            for (x in 70 until 330 step 3) for (y in 70 until 250 step 3) { assertTrue(abs(c.a(x, y) - big.a(w.x + x, w.y + y)) <= 1); if (c.a(x, y) > 0) c.rgb(x, y).zip(big.rgb(w.x + x, w.y + y)).forEach { (m, n) -> assertTrue(abs(m - n) <= 2, "$e $x $y $m $n") } }
            assertNull(PhotoProjects.renderSmall(q, con, 640, 0.9f, o)); val s = ImageIO.read(File(o)); val k = big.width / s.width.toDouble(); var t = 0.0; var m = 0
            for (x in 0 until s.width step 3) for (y in 0 until s.height step 3) { t += abs(s.a(x, y) - big.a(((x + 0.5) * k).toInt(), ((y + 0.5) * k).toInt())); m++ }; assertTrue(t / m < 1, "$e ${t / m}") }
    }

    /** El valor se guarda y se lee igual; un color cualquiera sigue siendo opaco. */
    @Test fun seGuardaEnElProyecto() { guarda(PhotoEdit(zones = listOf(nada))); assertEquals(listOf(nada), zonas); assertTrue(h.current.clears); assertEquals(0xFF000001, PhotoZone(fill = 1L).clamped().fill); assertTrue(!PhotoEdit(zones = listOf(fondo(fill = 0xFF000000))).clears)
        // Sin saber dónde está el sujeto no se quita nada.
        assertTrue(!PhotoEdit(zones = listOf(nada.copy(area = null))).clears); assertTrue(!PhotoEdit(zones = listOf(PhotoZone(ZoneKind.BRUSH, fill = PhotoZone.CLEAR))).clears) }

    @Test fun tarda() { val q = foto(1600, 1200, ::sucio); for (e in listOf(PhotoEdit(zones = listOf(fondo(fill = 0xFFFFFFFF))), PhotoEdit(zones = listOf(nada)))) { val o = AppDisk.temp() + if (e.clears) "/t.png" else "/t.jpg"; repeat(3) { val t = System.nanoTime(); assertNull(PhotoProjects.renderSmall(q, e, 1600, 0.9f, o)); println("RECORTE ${e.clears} ${(System.nanoTime() - t) / 1_000_000} ms ${File(o).length() / 1024} KB") } } }

    @Test fun seExportaEnPng() = en {
        toca("editor-zona-nueva-subject"); espera("editor-zona-elegida"); toca("editor-zona-fondo-quitar"); assertEquals(listOf(nada), zonas); assertTrue("se quita el fondo" in texto()); assertTrue(hay("editor-cuadros") && !hay("editor-zona-blur"))
        onNodeWithTag("editor-antes").performClick(); waitForIdle(); assertTrue(!hay("editor-cuadros"), "en «Antes» no hay cuadros"); onNodeWithTag("editor-antes").performClick(); waitForIdle()
        onNodeWithTag("editor-grupo-exportar").performClick(); waitForIdle(); lleva("editor-aviso-png"); toca("editor-a-fotos"); espera("editor-exportada")
        val b = MediaSave.saved.single().first; assertEquals(listOf(0x89, 0x50, 0x4E, 0x47), b.take(4).map { it.toInt() and 255 }); val im = ImageIO.read(b.inputStream()); assertEquals(800 to 600, im.width to im.height); assertEquals(0, im.a(5, 5)); assertEquals(255, im.a(400, 300))
        toca("editor-compartir"); espero { waitForIdle(); Device.shared != null }; assertTrue(Device.shared!!.endsWith(".png")); assertEquals(0, ImageIO.read(File(Device.shared!!)).a(5, 5))
        // Con un color vuelve el JPEG.
        onNodeWithTag("editor-grupo-zonas").performClick(); waitForIdle(); toca("editor-zona-relleno-blanco"); assertEquals(0xFFFFFFFF, zonas[0].fill); assertTrue(!hay("editor-cuadros")); toca("editor-zona-relleno-transparente"); assertEquals(PhotoZone.CLEAR, zonas[0].fill)
        toca("editor-zona-rellenar"); assertNull(zonas[0].fill); assertTrue(!hay("editor-cuadros")); onNodeWithTag("editor-grupo-exportar").performClick(); waitForIdle(); assertTrue(!hay("editor-aviso-png"))
    }

    /** Los tres atajos cambian el mismo fondo. */
    @Test fun losAtajosCambianElMismo() { val s = PhotoZone(ZoneKind.SUBJECT, warmth = 0.4f, area = area); guarda(PhotoEdit(zones = listOf(s))); en { fun vuelve() { onNodeWithTag("editor-zona-0").performScrollTo().performClick(); waitForIdle() }
        toca("editor-zona-fondo-quitar"); assertEquals(listOf(s, nada), zonas); vuelve(); toca("editor-zona-fondo-color"); assertEquals(listOf(s, fondo(fill = 0xFFFFFFFF)), zonas); vuelve(); toca("editor-zona-fondo-quitar"); assertEquals(listOf(s, nada), zonas); vuelve(); toca("editor-zona-fondo-desenfocar"); assertEquals(listOf(s, fondo(0.5f)), zonas) } }

    /** La vista enseña los cuadros donde no hay nada, también al 100 %. */
    @Test fun seVenLosCuadros() { guarda(PhotoEdit(zones = listOf(nada))); en(px = 2f) {
        fun mira(tag: String) { espero { waitForIdle(); val b = onNodeWithTag(tag).captureToImage().asSkiaBitmap(); val l = (4 until 60 step 4).map { b.getColor(it, 6) and 0xFFFFFF }.toSet(); l == setOf(0xFFFFFF, 0xDADADA) } }
        mira("editor-vista"); onNodeWithTag("editor-grupo-efectos").performClick(); waitForIdle(); toca("editor-efecto-detail"); toca("editor-lupa"); espera("editor-vista-lupa"); val b = onNodeWithTag("editor-vista-lupa").captureToImage().asSkiaBitmap(); val l = (0 until b.width step 3).map { b.getColor(it, b.height / 2) and 0xFFFFFF }; assertTrue(0xFF0000 in l && 0xDADADA in l) } }

    @Test fun cabeYSeCaptura() {
        p = foto(1200, 900) { x, y -> if (area.at(x / 1200.0, y / 900.0) > 0.5f) 0xC06040 else sucio(x, y) }; val mal = mutableListOf<String>()
        fun SkikoComposeUiTest.saca(n: String) { waitForIdle(); Thread.sleep(600); waitForIdle(); File(out, "$n.png").writeBytes(Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        for ((w, a) in listOf(320 to 568, 430 to 932)) for (l in listOf(1f, 1.5f, 2f)) { guarda(PhotoEdit(zones = listOf(PhotoZone(ZoneKind.SUBJECT, exposure = 0.5f, area = area)))); en(w, a, l, px = 2f) { val n = "${w}_letra${(l * 100).toInt()}"; fun mira(t: String) { val b = lleva(t).fetchSemanticsNode(); if (b.boundsInRoot.height < 88 || b.boundsInRoot.width < b.size.width - 1) mal += "$n $t: ${b.boundsInRoot} de ${b.size}" }
            mira("editor-zona-fondo-quitar"); saca("recorte_atajos_$n"); toca("editor-zona-fondo-quitar"); mira("editor-zona-relleno-transparente"); saca("recorte_quitado_$n"); mira("editor-zona-relleno-otro"); saca("recorte_nombre_$n"); mira("editor-zona-rellenar"); onNodeWithTag("editor-grupo-exportar").performClick(); waitForIdle(); lleva("editor-aviso-png"); saca("recorte_exportar_$n") } }
        guarda(PhotoEdit(zones = listOf(nada))); for (t in IosThemes.all) en(tema = t.key, px = 2f) { lleva("editor-zona-relleno-transparente"); saca("recorte_tema_${t.key}") }
        assertTrue(mal.isEmpty(), mal.joinToString("\n"))
    }
}
