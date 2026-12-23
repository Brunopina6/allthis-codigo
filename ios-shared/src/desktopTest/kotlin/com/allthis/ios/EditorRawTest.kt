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
import com.allthis.ios.data.BackSpot
import com.allthis.ios.data.PhotoTilt
import com.allthis.ios.data.PhotoFormats
import com.allthis.ios.data.PhotoRaw
import com.allthis.ios.data.PhotoShelf
import com.allthis.ios.data.PhotoLots
import com.allthis.ios.data.PhotoTone
import com.allthis.ios.data.RawInfo
import com.allthis.ios.data.RawLook
import com.allthis.ios.data.RAW_AS_NORMAL
import com.allthis.ios.data.RAW_UNKNOWN
import com.allthis.ios.data.RAW_UNREADABLE
import com.allthis.ios.data.reduced
import com.allthis.ios.data.Lens
import com.allthis.ios.data.RenderPlan
import com.allthis.ios.data.PhotoPicker
import com.allthis.ios.data.ZonePhoto
import com.allthis.ios.data.behind
import com.allthis.ios.data.showing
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

/** Bloque 2g del editor de fotos: RAW. Aquí el revelado es ficticio: se prueba todo menos cómo revela el iPhone. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class EditorRawTest {
    private val out = File("build/capturas-editor").apply { mkdirs() }
    private lateinit var p: PhotoProject
    private val info = RawInfo(5200f, 8f, 0.6f, 0.3f, 0.5f)
    private val h get() = PhotoProjects.load(p.id).project!!.history
    private fun guarda(e: PhotoEdit) { p = p.copy(history = p.history.push(e)); PhotoProjects.save(p).getOrThrow() }
    private fun archivo(w: Int, h: Int, ext: String = "dng", c: (Int, Int) -> Int = { x, y -> lisa(x, y, w, h) }): String { val im = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB); for (y in 0 until h) for (x in 0 until w) im.setRGB(x, y, c(x, y)); val f = File(AppDisk.temp(), "f-${System.nanoTime()}.$ext"); ImageIO.write(im, "png", f); return f.path.replace('\\', '/') }
    private fun crea(w: Int, h: Int, ext: String = "dng") = PhotoProjects.create(archivo(w, h, ext), "Ficticia", 1000).getOrThrow()
    private fun BufferedImage.rgb(x: Int, y: Int) = getRGB(x, y).let { listOf((it shr 16) and 255, (it shr 8) and 255, it and 255) }
    private fun lisa(x: Int, y: Int, w: Int, h: Int): Int { fun s(k: Double): Int { return (90 + 70 * kotlin.math.sin(k)).toInt() }; return (s(x * 9.0 / w) shl 16) or (s(y * 7.0 / h + 1) shl 8) or s((x + y) * 5.0 / w) }
    private fun dibuja(e: PhotoEdit, q: PhotoProject = p): BufferedImage { val o = AppDisk.temp() + "/d-${System.nanoTime()}.png"; assertNull(PhotoEngine.render(PhotoProjects.original(q), PhotoGeometry.plan(q.width, q.height, e), 1f, o)); return ImageIO.read(File(o)) }
    private fun vista(e: PhotoEdit, q: PhotoProject = p, lado: Int = 700): BufferedImage { val o = AppDisk.temp() + "/v.png"; assertNull(PhotoProjects.renderSmall(q, e, lado, 1f, o)); return ImageIO.read(File(o)) }
    private fun BufferedImage.media(): List<Double> { val s = DoubleArray(3); for (y in 0 until height step 3) for (x in 0 until width step 3) rgb(x, y).forEachIndexed { i, v -> s[i] += v.toDouble() }; val n = ((height + 2) / 3) * ((width + 2) / 3); return s.map { it / n } }
    private fun en(w: Int = 390, alto: Int = 844, letra: Float = 1f, tema: String = "sage", px: Float = 1f, pantalla: Screen = Screen.PhotoProject(p.id), block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) {
        val store = Store().apply { update { it.copy(themeKey = tema, animationsOn = false) } }
        setContent { EnHiloInterfaz { AllThisIosApp(store, pantalla) } }
        if (pantalla is Screen.PhotoProject) { espera("editor-vista"); onNodeWithTag("editor-grupo-color").performClick(); waitForIdle() }; block()
    }
    private fun SkikoComposeUiTest.espera(tag: String) = waitUntil(timeoutMillis = 15_000) { onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    private fun SkikoComposeUiTest.lleva(tag: String): SemanticsNodeInteraction {
        val n = onNodeWithTag(tag).performScrollTo(); waitForIdle(); val panel = onNodeWithTag("editor-panel"); val caja = panel.fetchSemanticsNode().boundsInRoot; val s = n.fetchSemanticsNode(); val y = s.positionInRoot.y
        val by = if (y < caja.top) y - caja.top else maxOf(0f, minOf(y + s.size.height - caja.bottom, y - caja.top)); if (by != 0f) { panel.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, by) }; waitForIdle() }
        return n
    }
    private fun SkikoComposeUiTest.toca(tag: String) { lleva(tag).performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.pon(tag: String, v: Float) { lleva(tag).performSemanticsAction(SemanticsActions.SetProgress) { it(v) }; waitForIdle() }
    private fun SkikoComposeUiTest.hay(tag: String) = onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.texto(tag: String) = onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()
    private fun limpia() { PhotoExporter.states.value.keys.forEach(PhotoExporter::forget); PhotoRaw.fake = null; PhotoPicker.offer = null; PhotoPicker.hold = false; Device.photo = null; PhotoShelf.say(null); PhotoShelf.seen() }
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-raw").toFile().path); PhotoEngine.failWith = null; limpia(); PhotoRaw.fake = info; p = crea(800, 600) }
    @After fun luego() = limpia()

    private val puesto = RawLook(exposure = 0.7f, temperature = 7000f, tint = -20f, shadows = 1.5f, tone = 0.2f, noise = 0f, colorNoise = 1f)

    /** El revelado es de esta foto: no se copia a otra, y restablecer el recorte no lo toca. */
    @Test fun elModelo() {
        assertEquals(RawLook(3f, 2000f, 150f, 0f, 1f, 0f, null), RawLook(9f, 10f, 999f, -1f, 4f, -2f, Float.NaN).clamped()); assertEquals(RawLook(), RawLook(Float.NaN, Float.NaN, Float.NaN, Float.NaN).clamped()); assertEquals(puesto, puesto.clamped()); assertEquals(RawLook(3f), PhotoEdit(raw = RawLook(9f)).clamped().raw)
        val e = PhotoEdit(raw = puesto, warmth = 0.5f, turns = 1); assertTrue(!PhotoEdit(raw = puesto).isOriginal); assertEquals(PhotoEdit(warmth = 0.5f), e.look()); assertEquals(PhotoEdit(raw = puesto, warmth = 1f, turns = 1), e.wearing(PhotoEdit(warmth = 1f, raw = RawLook(2f))))
        assertEquals(PhotoEdit(raw = puesto, warmth = 0.5f), e.withoutShape()); assertEquals(PhotoEdit(turns = 1), e.withoutColor()); assertEquals(PhotoEdit(turns = 1), e.onlyShape())
        guarda(e); assertEquals(e, h.current); assertEquals(puesto, PhotoGeometry.plan(800, 600, e).raw); assertEquals(puesto, PhotoGeometry.plan(800, 600, e.copy(tiltV = 5f)).raw); assertEquals(puesto, PhotoGeometry.plan(800, 600, e).window(5, 5, 20, 20).raw)
    }

    @Test fun losFormatos() {
        val raw = { t: String -> if (t == "com.adobe.raw-image") "DNG" else if (t == "raro.raw") "xyz" else null }
        assertEquals(listOf("com.adobe.raw-image" to "dng", "public.jpeg" to "jpg"), PhotoFormats.choices(listOf("public.jpeg", "com.adobe.raw-image"), raw)); assertEquals(listOf("com.adobe.raw-image" to "dng"), PhotoFormats.choices(listOf("com.adobe.raw-image"), raw))
        assertEquals(listOf("public.heic" to "heic"), PhotoFormats.choices(listOf("com.adobe.raw-image", "public.heic")) { null }); assertEquals(emptyList(), PhotoFormats.choices(listOf("raro.raw", "com.compuserve.gif"), raw))
        assertEquals(listOf("jpg", "tif", "dng", "heic", null, null, null), listOf("/a/b.JPEG", "a.tiff", "IMG_1.DNG", "a.heic", "a.gif", "dng", "/a.b/c").map(PhotoFormats::ofFile)); assertEquals("RAW (CR3)", PhotoFormats.label("original.cr3")); assertTrue(!PhotoFormats.isRaw("original.jpg"))
    }

    /** El archivo se guarda tal cual. Si aquí no se puede revelar, se dice y no queda nada a medias. */
    @Test fun seCreaElProyecto() {
        val f = archivo(300, 200, "DNG"); val bytes = File(f).readBytes(); val q = PhotoProjects.create(f, "Una", 2000).getOrThrow(); assertEquals("original.dng", q.file); assertEquals(300 to 200, q.width to q.height); assertTrue(bytes.contentEquals(File(PhotoProjects.original(q)).readBytes())); assertNull(PhotoProjects.load(q.id).problem)
        PhotoRaw.fake = null; val n = PhotoProjects.list().size; val g = archivo(300, 200); assertTrue("no puede revelar ese RAW" in PhotoProjects.create(g, "Otra", 3000).exceptionOrNull()!!.message!!); assertEquals(n, PhotoProjects.list().size); assertTrue(File(g).exists())
        assertTrue("No se puede leer esa imagen" in PhotoProjects.create(archivo(3, 3, "jpg").also { File(it).writeText("x") }, "Rota", 4000).exceptionOrNull()!!.message!!)
    }

    /** Lo que se ve es lo que sale, y solo se revela otra vez si cambia el revelado. */
    @Test fun laVistaEsLoQueSeExporta() { val g = crea(3000, 2000)
        for (e in listOf(PhotoEdit(), PhotoEdit(raw = puesto), PhotoEdit(raw = puesto, exposure = -0.3f, contrast = 0.3f, tone = PhotoTone(highlights = -0.5f)), PhotoEdit(raw = puesto, corners = listOf(0.3f, 0.2f, 0.75f, 0.28f, 0.95f, 0.9f, 0.05f, 0.7f)), PhotoEdit(raw = puesto, zoom = 5f))) {
            val todo = dibuja(e, g); val v = vista(e, g); val k = todo.width.toDouble() / v.width; var s = 0.0; var n = 0; for (y in 3 until v.height - 3 step 3) for (x in 3 until v.width - 3 step 3) { s += todo.rgb(((x + 0.5) * k).toInt(), ((y + 0.5) * k).toInt()).zip(v.rgb(x, y)).sumOf { (a, b) -> abs(a - b) } / 3.0; n++ }
            println("RAW vista ${s / n}"); assertTrue(s / n < 2.0, "${s / n}")
        }
        assertTrue(dibuja(PhotoEdit(raw = RawLook(exposure = 1f)), g).media()[1] > dibuja(PhotoEdit(), g).media()[1] * 1.7)
    }

    @Test fun noSeRevelaDosVeces() { for (g in listOf(crea(3000, 2000), crea(800, 600))) {
        fun veces(b: () -> Unit): Int { val a = PhotoRaw.times; b(); return PhotoRaw.times - a }
        vista(PhotoEdit(), g); vista(PhotoEdit(raw = puesto), g); assertEquals(0, veces { vista(PhotoEdit(), g); vista(PhotoEdit(raw = puesto, warmth = 0.4f, turns = 1), g); vista(PhotoEdit(warmth = 0.1f), g); assertTrue(PhotoProjects.findSource(g).endsWith(".jpg")) })
        val otro = puesto.copy(exposure = 0.8f); assertEquals(1, veces { vista(PhotoEdit(raw = otro), g) }); assertEquals(1, veces { vista(PhotoEdit(raw = puesto), g) })
        // Una copia sin nombre, o con otro, no vale.
        val cual = File(AppDisk.caches()).listFiles()!!.single { g.id in it.name && it.name.endsWith("-raw.txt") }; cual.delete(); assertEquals(1, veces { vista(PhotoEdit(raw = puesto), g) }); cual.writeText("otra"); assertEquals(1, veces { vista(PhotoEdit(raw = puesto), g) })
        // Si la copia nueva falla, no queda la anterior con el nombre de la nueva.
        PhotoEngine.wait = { o -> if ("-raw.jpg" in o) error("sin sitio") }; try { assertTrue(PhotoProjects.renderSmall(g, PhotoEdit(raw = otro), 300, 1f, AppDisk.temp() + "/x.png") != null) } finally { PhotoEngine.wait = {} }; assertTrue(!cual.exists()); assertEquals(1, veces { vista(PhotoEdit(raw = otro), g) })
        assertTrue(PhotoProjects.delete(g.id)); assertTrue(File(AppDisk.caches()).listFiles()!!.none { g.id in it.name })
    } }

    /** Si no se puede guardar la copia revelada, se ve igual, con su revelado: solo tarda más. */
    @Test fun sinSitioParaLaCopia() { val g = crea(800, 600); val bien = vista(PhotoEdit(raw = puesto), g).media(); val copia = File(AppDisk.caches(), "editor-copia-${g.id}-raw.jpg"); assertTrue(copia.delete()); File(copia, "algo").apply { parentFile.mkdirs(); writeText("x") }
        val e = PhotoEdit(raw = puesto.copy(exposure = 0.71f)); val v = vista(e, g).media(); assertTrue(copia.isDirectory); v.zip(bien).forEach { (a, b) -> assertEquals(b, a, 4.0) }; assertTrue(vista(PhotoEdit(), g).media().zip(bien).any { (a, b) -> abs(a - b) > 15 }) }

    /** Los proyectos de antes no llevan revelado y se abren igual. */
    @Test fun losDeAntesSeAbren() { guarda(PhotoEdit(warmth = 0.3f)); val f = File(PhotoProjects.dir(p.id), PhotoProjects.FILE); val t = f.readText(); val viejo = t.replace(Regex(",\"raw\":\\{[^}]*\\}"), ""); assertTrue(viejo != t && "\"raw\"" !in viejo); f.writeText(viejo); assertEquals(p, PhotoProjects.load(p.id).project) }

    /** Revelada más pequeña, todo cae en el mismo sitio. */
    @Test fun reducidaCaeIgual() { for (e in listOf(PhotoEdit(), PhotoEdit(turns = 1, flip = true, straighten = 7f, zoom = 2f), PhotoEdit(tiltV = 12f, tiltH = -8f), PhotoEdit(corners = listOf(0.3f, 0.2f, 0.75f, 0.28f, 0.95f, 0.9f, 0.05f, 0.7f)))) { val m = PhotoGeometry.plan(4000, 3000, e, 1000); val kx = 1200 / 4000.0; val ky = 901 / 3000.0; val r = m.reduced(kx, ky); assertEquals(m.width to m.height, r.width to r.height)
        for ((x, y) in listOf(2000.0 to 1500.0, 1500.0 to 1800.0, 2600.0 to 1300.0)) { val (a, b) = m.map(x, y); val (c, d) = r.map(x * kx, y * ky); assertEquals(a, c, 1e-6); assertEquals(b, d, 1e-6) } } }

    /** Los mandos: salen de lo que propone la foto, y «Quitar» vuelve a ello. */
    @Test fun seRevela() { en { assertEquals("Revelado", texto("editor-color-raw")); toca("editor-color-raw"); espera("editor-raw"); toca("editor-raw-temperature"); assertEquals("5200 K", texto("editor-raw-valor")); toca("editor-raw-mas"); assertEquals("5250 K", texto("editor-raw-valor")); assertEquals(PhotoEdit(raw = RawLook(temperature = 5250f)), h.current); assertEquals("Revelado •", texto("editor-color-raw"))
        toca("editor-raw-quitar"); assertEquals(PhotoEdit(), h.current); toca("editor-raw-tint"); assertEquals("+8", texto("editor-raw-valor")); toca("editor-raw-menos"); assertEquals(7f, h.current.raw.tint); toca("editor-raw-noise"); assertEquals("30 %", texto("editor-raw-valor")); pon("editor-raw", 0f); assertEquals(0f, h.current.raw.noise)
        // Subir y bajar lo mismo deja la luz como estaba, sin restos.
        toca("editor-raw-exposure"); repeat(3) { toca("editor-raw-mas") }; repeat(3) { toca("editor-raw-menos") }; assertEquals(0f, h.current.raw.exposure); assertEquals("Luz", texto("editor-raw-exposure"))
        pon("editor-raw", 1.5f); assertEquals("+50", texto("editor-raw-valor")); toca("editor-raw-shadows"); assertEquals("0", texto("editor-raw-valor")); toca("editor-raw-mas"); assertEquals("+2", texto("editor-raw-valor")); toca("editor-raw-tone"); pon("editor-raw", 1f); toca("editor-raw-color_noise"); pon("editor-raw", 0.25f)
        assertEquals(RawLook(1.5f, null, 7f, 1.02f, 1f, 0f, 0.25f), h.current.raw); toca("editor-raw-restablecer"); assertEquals(PhotoEdit(), h.current); lleva("editor-raw-restablecer").assertIsNotEnabled(); onNodeWithTag("editor-deshacer").performClick(); waitForIdle(); assertEquals(1.5f, h.current.raw.exposure)
        toca("editor-color-basic"); pon("editor-color", 1f); toca("editor-restablecer-color"); assertEquals(PhotoEdit(), h.current) } }

    /** Solo se ofrece lo que esa foto admite; en una foto normal no hay revelado, y si no se puede leer se dice. */
    @Test fun loQueNoAdmiteNoSale() {
        PhotoRaw.fake = info.copy(tone = null, noise = null, temperature = 15_000f); en { toca("editor-color-raw"); espera("editor-raw"); assertTrue(!hay("editor-raw-tone") && !hay("editor-raw-noise") && hay("editor-raw-color_noise")); toca("editor-raw-temperature"); assertEquals("15000 K", texto("editor-raw-valor")); toca("editor-raw-mas"); assertEquals(15_050f, h.current.raw.temperature); toca("editor-raw-menos"); assertNull(h.current.raw.temperature); toca("editor-raw-menos"); assertEquals(14_950f, h.current.raw.temperature) }
        val raw = p; p = crea(300, 200, "png"); en { assertTrue(!hay("editor-color-raw") && hay("editor-color-basic")) }
        p = raw; p = p.copy(history = EditHistory()); PhotoProjects.save(p).getOrThrow(); en { PhotoRaw.fake = null }
        PhotoRaw.fake = info; PhotoProjects.renderThumb(p); vista(PhotoEdit(), p, 1600); PhotoRaw.fake = null; en { toca("editor-color-raw"); espera("editor-raw-no"); PhotoRaw.fake = info; toca("editor-raw-reintentar"); espera("editor-raw") }
    }

    /** Las muestras de los filtros llevan el revelado puesto. */
    @Test fun lasMuestrasLlevanElRevelado() { val visto = mutableListOf<Double>(); fun mira() { PhotoEngine.wait = { }; en { onNodeWithTag("editor-grupo-efectos").performClick(); waitForIdle(); val bases = java.util.Collections.synchronizedList(mutableListOf<Double>()); PhotoEngine.wait = { o -> if ("editor-muestra-" in o) File(AppDisk.caches()).listFiles()!!.filter { "editor-base-${p.id}" in it.name && it.name.endsWith(".jpg") }.forEach { f -> runCatching { ImageIO.read(f).media()[1] }.getOrNull()?.let(bases::add) } }
            onNodeWithTag("editor-grupo-color").performClick(); waitForIdle(); onNodeWithTag("editor-grupo-efectos").performClick(); waitUntil(timeoutMillis = 15_000) { bases.isNotEmpty() }; visto += bases.first(); PhotoEngine.wait = {} } }
        try { mira(); guarda(PhotoEdit(raw = RawLook(exposure = 1f))); mira(); println("RAW muestras $visto"); assertTrue(visto[1] > visto[0] * 1.5) } finally { PhotoEngine.wait = {} } }

    /** Elegir: se pide el RAW; si Fotos da la versión normal, se dice y no se abre sola. Desde Archivos también. */
    @Test fun seElige() { val ids = { PhotoProjects.list().map { it.id }.toSet() }
        PhotoPicker.offer = mapOf("public.jpeg" to ("jpg" to archivo(300, 200, "jpg")), "x.raw" to ("dng" to null)); var de = ids(); en(pantalla = Screen.PhotoEditor) { espera("editor-elegir"); onNodeWithTag("editor-elegir").performClick(); waitUntil(timeoutMillis = 15_000) { ids().size == de.size + 1 && hay("editor-mensaje") }; assertTrue(PhotoPicker.raw); assertEquals(RAW_AS_NORMAL, texto("editor-mensaje")); Thread.sleep(300); waitForIdle(); assertTrue(!hay("editor-vista")) }
        PhotoPicker.offer = null; Device.photo = archivo(300, 200); de = ids(); en(pantalla = Screen.PhotoEditor) { espera("editor-archivos"); onNodeWithTag("editor-archivos").performClick(); espera("editor-vista"); p = PhotoProjects.load((ids() - de).single()).project!!; assertEquals("original.dng", p.file) }
        Device.photo = archivo(300, 200, "gif"); de = ids(); en(pantalla = Screen.PhotoEditor) { espera("editor-archivos"); onNodeWithTag("editor-archivos").performClick(); espera("editor-mensaje"); assertTrue("no admite ese formato" in texto("editor-mensaje")); assertEquals(de, ids()) }
        Device.photo = null; en(pantalla = Screen.PhotoEditor) { espera("editor-archivos"); onNodeWithTag("editor-archivos").performClick(); waitForIdle(); assertTrue(!hay("editor-mensaje")) }
        // Para una zona no se pide RAW.
        p = crea(300, 200); guarda(PhotoEdit(zones = listOf(PhotoZone(warmth = 0.4f)))); Device.photo = archivo(80, 60, "png"); en { onNodeWithTag("editor-grupo-zonas").performClick(); waitForIdle(); toca("editor-zona-foto"); waitUntil(timeoutMillis = 15_000) { h.current.zones.single().photo != null }; assertTrue(!PhotoPicker.raw) } }

    /** Una foto con RAW y versión normal se abre siempre que una de las dos valga, y se cuenta la verdad de lo que ha pasado. */
    @Test fun loQueLlegaDeFotos() {
        val jpg = archivo(300, 200, "jpg"); val dng = archivo(300, 200); val roto = archivo(3, 3).also { File(it).writeText("x") }; val enorme = archivo(300, 200, "cr2").also { File(it).delete(); val im = BufferedImage(8000, 6400, BufferedImage.TYPE_BYTE_BINARY); ImageIO.write(im, "png", File(it)) }
        fun llega(want: Boolean, vararg o: Pair<String, Pair<String, String?>>): Pair<String?, String?> { PhotoPicker.offer = o.toMap(); var r: Pair<String?, String?>? = null; PhotoPicker.pick(want, {}) { f, e -> r = f to e }; return r!! }
        val normal = "public.jpeg" to ("jpg" to jpg)
        assertEquals(dng to null, llega(true, normal, "x.raw" to ("dng" to dng))); assertEquals(jpg to null, llega(false, normal, "x.raw" to ("dng" to dng))); assertEquals(jpg to null, llega(true, normal))
        assertEquals(jpg to RAW_AS_NORMAL, llega(true, "x.raw" to ("dng" to null), normal)); assertEquals(jpg to RAW_UNREADABLE, llega(true, "x.raw" to ("dng" to roto), normal)); assertEquals(jpg to RAW_UNREADABLE, llega(true, "x.raw" to ("cr2" to enorme), normal)); assertEquals(jpg to RAW_UNKNOWN, llega(true, "x.raw" to ("xyz" to dng), normal))
        // Sin versión normal: el RAW llega y crear el proyecto dice qué le pasa.
        assertEquals(roto to null, llega(true, "x.raw" to ("dng" to roto))); assertTrue("no puede revelar" in PhotoProjects.create(roto, "R", 1).exceptionOrNull()!!.message!!); assertTrue("megapíxeles" in PhotoProjects.create(enorme, "E", 1).exceptionOrNull()!!.message!!)
        assertTrue("ese RAW" in llega(true, "x.raw" to ("dng" to null)).second!!); assertTrue("RAW" !in llega(true, "public.jpeg" to ("jpg" to null)).second!!); llega(true, "x.raw" to ("dng" to null), "public.jpeg" to ("jpg" to null)).let { assertNull(it.first); assertTrue("traer esa foto" in it.second!!) }
        assertTrue("RAW de esa cámara" in llega(true, "x.raw" to ("xyz" to dng)).second!!); assertTrue("Aquí no se puede" in llega(false, "x.raw" to ("dng" to dng)).second!!); assertTrue("animación" in llega(true, "com.compuserve.gif" to ("gif" to jpg)).second!!)
    }

    @Test fun seExporta() { val e = PhotoEdit(raw = RawLook(exposure = 1f), aspect = "1:1"); guarda(e); val r = kotlinx.coroutines.runBlocking { PhotoExport.render(p, ExportSize.FULL, ExportQuality.HIGH) }; assertNull(r.error); assertEquals(600 to 600, r.width to r.height); val im = ImageIO.read(File(r.path!!)); im.media().zip(dibuja(e).media()).forEach { (a, b) -> assertEquals(b, a, 1.5) }; assertTrue(PhotoProjects.intact(p)) }

    @Test fun cabeYSeCaptura() { org.junit.Assume.assumeTrue(System.getenv("SIN_CAPTURAS") == null); val mal = mutableListOf<String>()
        fun SkikoComposeUiTest.saca(n: String) { waitForIdle(); Thread.sleep(300); waitForIdle(); File(out, "$n.png").writeBytes(Image.makeFromBitmap(captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        for ((w, a) in listOf(320 to 568, 430 to 932)) for (l in listOf(1f, 1.5f, 2f)) { val n = "${w}_letra${(l * 100).toInt()}"; p = p.copy(history = EditHistory()); PhotoProjects.save(p).getOrThrow()
            en(w, a, l, px = 2f) { toca("editor-color-raw"); espera("editor-raw"); toca("editor-raw-temperature"); pon("editor-raw", 7400f); saca("raw_mando_$n"); for (t in listOf("editor-color-raw", "editor-raw-color_noise", "editor-raw-restablecer", "editor-raw", "editor-raw-mas")) { val b = lleva(t).fetchSemanticsNode().boundsInRoot; if (b.height < 87.5f || (t != "editor-color-raw" && b.right > w * 2 + 1)) mal += "$n $t $b" }; saca("raw_abajo_$n") }
            en(w, a, l, px = 2f, pantalla = Screen.PhotoEditor) { espera("editor-archivos"); saca("raw_lista_$n"); val b = onNodeWithTag("editor-archivos").fetchSemanticsNode().boundsInRoot; if (b.height < 95 || b.right > w * 2 + 1) mal += "$n archivos $b" } }
        for (t in IosThemes.all) en(tema = t.key) { toca("editor-color-raw"); espera("editor-raw"); saca("raw_tema_${t.key}") }
        assertEquals(emptyList(), mal) }
}
