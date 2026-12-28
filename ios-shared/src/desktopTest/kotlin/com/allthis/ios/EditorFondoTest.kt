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
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.BrushMask
import com.allthis.ios.data.EditHistory
import com.allthis.ios.data.PhotoGeometry
import com.allthis.ios.data.PhotoRenders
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

/** Bloque 2e del editor de fotos: desenfocar o cambiar por un color una parte de la foto, sobre todo el fondo. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class EditorFondoTest {
    private val out = File("build/capturas-editor").apply { mkdirs() }
    private lateinit var p: PhotoProject
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val area = ZoneArea.of(800, 600) { x, y -> (((1 - kotlin.math.hypot((x - 400) / 200f, (y - 300) / 200f)) * 40) + 0.5f).coerceIn(0f, 1f) }!!

    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-fondo").toFile().path); PhotoEngine.failWith = null; PhotoFinder.answer = { _, _ -> area to null }; p = PhotoProjects.create(gris(800, 600), "Ficticia", 1000).getOrThrow() }
    @After fun luego() { PhotoFinder.answer = null }

    private fun gris(w: Int, h: Int): String { val im = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB); im.createGraphics().apply { color = Color(100, 100, 100); fillRect(0, 0, w, h); dispose() }; return File(AppDisk.temp(), "gris-${System.nanoTime()}.png").also { ImageIO.write(im, "png", it) }.path.replace('\\', '/') }
    private fun BufferedImage.en(x: Double, y: Double) = getRGB((x * width).toInt().coerceIn(0, width - 1), (y * height).toInt().coerceIn(0, height - 1)).let { (it shr 8) and 255 }
    private fun entera(e: PhotoEdit, q: PhotoProject = p): BufferedImage { val o = AppDisk.temp() + "/e-${System.nanoTime()}.jpg"; assertNull(PhotoEngine.render(PhotoProjects.original(q), PhotoGeometry.plan(q.width, q.height, e), 1f, o)); return ImageIO.read(File(o)) }
    private val h get() = PhotoProjects.load(p.id).project!!.history
    private val zonas get() = h.current.zones
    private fun guarda(e: PhotoEdit) { p = p.copy(history = p.history.push(e)); PhotoProjects.save(p).getOrThrow() }
    private fun foto(w: Int, h: Int, c: (Int, Int) -> Int): PhotoProject { val im = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB); for (y in 0 until h) for (x in 0 until w) im.setRGB(x, y, c(x, y)); val f = File(AppDisk.temp(), "f-${System.nanoTime()}.png"); ImageIO.write(im, "png", f); return PhotoProjects.create(f.path.replace('\\', '/'), "Ficticia", 1000).getOrThrow() }
    private fun fondo(blur: Float = 0f, fill: Long? = null) = PhotoZone(ZoneKind.SUBJECT, invert = true, area = area, blur = blur, fill = fill)
    /** Todo dentro: un óvalo enorme y sin borde. */
    private fun todo(blur: Float) = PhotoZone(ZoneKind.OVAL, w = 1.5f, h = 1.5f, soft = 0f, blur = blur)
    private fun BufferedImage.rgb(x: Int, y: Int) = getRGB(x, y).let { listOf((it shr 16) and 255, (it shr 8) and 255, it and 255) }
    private fun sucio(x: Int, y: Int) = ((x * 7919 + y * 104729) xor (x * y)).let { (it and 63) + (if ((x / 40 + y / 40) % 2 == 0) 150 else 40) }.let { v -> (v shl 16) or ((v * 3 / 4) shl 8) or (255 - v) }
    /** Las cuentas sin pasar por JPEG. */
    private fun pasa(im: BufferedImage, e: PhotoEdit): BufferedImage { val r = BufferedImage(im.width, im.height, BufferedImage.TYPE_INT_RGB); r.createGraphics().apply { drawImage(im, 0, 0, null); dispose() }; PhotoGeometry.plan(im.width, im.height, e).passes.forEach { it.run(im.width, im.height, { y, row -> r.getRGB(0, y, im.width, 1, row, 0, im.width) }) { y, row -> r.setRGB(0, y, im.width, 1, row, 0, im.width) } }; return r }

    /** Un sujeto rojo sobre un fondo azul: el fondo desenfocado sigue siendo azul hasta el mismo borde, y el sujeto no cambia. */
    @Test fun elSujetoNoManchaElFondo() {
        val im = BufferedImage(800, 600, BufferedImage.TYPE_INT_RGB); for (y in 0 until 600) for (x in 0 until 800) im.setRGB(x, y, if (area.at((x + 0.5) / 800, (y + 0.5) / 600) >= 0.5f) 0xFF0000 else 0x0000FF)
        val r = pasa(im, PhotoEdit(zones = listOf(fondo(1f)))); var cerca = 0
        for (y in 0 until 600) for (x in 0 until 800) { val k = area.at((x + 0.5) / 800, (y + 0.5) / 600); if (k == 0f) { assertTrue(r.rgb(x, y).let { it[0] <= 6 && it[2] >= 249 }, "$x $y ${r.rgb(x, y)}"); cerca++ } else if (k == 1f) assertEquals(listOf(255, 0, 0), r.rgb(x, y)) }
        assertTrue(cerca > 100_000)
        // El mismo desenfoque en toda la foto sí los mezcla: la prueba distingue las dos cosas.
        assertTrue(pasa(im, PhotoEdit(zones = listOf(todo(1f)))).rgb(604, 300).let { it[0] > 60 })
    }

    /** Frente al desenfoque de libro, calculado píxel a píxel. */
    @Test fun esUnDesenfoqueDeVerdad() {
        val im = BufferedImage(800, 200, BufferedImage.TYPE_INT_RGB); for (y in 0 until 200) for (x in 0 until 800) im.setRGB(x, y, if (x in 300 until 420) 0xC8C8C8 else 0x323232)
        for (b in listOf(0.4f, 1f)) { val s = b * 0.02 * 800; val r = pasa(im, PhotoEdit(zones = listOf(todo(b)))); for (x in 240..480) { var v = 0.0; var t = 0.0; for (i in -60..60) { val g = kotlin.math.exp(-i * i / (2 * s * s)); v += g * (if (x + i in 300 until 420) 200 else 50); t += g }; assertEquals(v / t, r.rgb(x, 100)[1].toDouble(), 6.0, "$b $x") }
            // Los bordes de la foto no se oscurecen.
            assertEquals(listOf(50, 50, 50), r.rgb(0, 0)); assertEquals(listOf(50, 50, 50), r.rgb(799, 199)) }
    }

    @Test fun laVistaYElTrozoSonLoQueSeExporta() {
        val q = foto(3200, 2400) { x, y -> sucio(x, y) }
        for (blur in listOf(0.1f, 0.5f, 1f)) for (e in listOf(PhotoEdit(), PhotoEdit(turns = 1, zoom = 2.5f), PhotoEdit(flip = true, straighten = 12f, aspect = "1:1"))) {
            val con = e.copy(zones = listOf(fondo(blur).copy(warmth = 0.3f))); val big = entera(con, q); val o = AppDisk.temp() + "/chica.jpg"; assertNull(PhotoProjects.renderSmall(q, con, 640, 1f, o)); val small = ImageIO.read(File(o)); val n = big.width / small.width; var a = 0; var t = 0L; var m = 0
            for (i in 2 until small.width - 2 step 7) for (j in 2 until small.height - 2 step 7) { var v = 0; for (dx in 0 until n) for (dy in 0 until n) v += big.rgb((i * big.width / small.width + dx).coerceAtMost(big.width - 1), (j * big.height / small.height + dy).coerceAtMost(big.height - 1))[1]; val d = abs(small.rgb(i, j)[1] - v / (n * n)); a = maxOf(a, d); t += d; m++ }
            println("FONDO $blur vista: media ${t / m.toDouble()}, peor $a"); assertTrue(t / m.toDouble() < 4, "$blur $e media ${t / m.toDouble()}")
            // El trozo al 100 %, con el margen que pide.
            val plan = PhotoGeometry.plan(3200, 2400, con); val w = PhotoGeometry.around(300, 500, 200, 150, plan.width, plan.height, plan.zones!!.reach); assertNull(PhotoEngine.render(PhotoProjects.original(q), plan.window(w.x, w.y, w.w, w.h), 1f, o)); val c = ImageIO.read(File(o)); var peor = 0
            for (x in 300 until 500 step 3) for (y in 500 until 650 step 3) peor = maxOf(peor, abs(c.rgb(x - w.x, y - w.y)[1] - big.rgb(x, y)[1])); println("FONDO $blur trozo $peor"); assertTrue(peor <= 6, "$blur $e $peor")
        }
    }

    /** Un trozo empezado en cualquier sitio da los mismos píxeles que la imagen entera, sin JPEG de por medio. */
    @Test fun elTrozoEsExacto() {
        val im = BufferedImage(800, 600, BufferedImage.TYPE_INT_RGB); for (y in 0 until 600) for (x in 0 until 800) im.setRGB(x, y, sucio(x, y)); for (b in listOf(0.3f, 1f)) { val e = PhotoEdit(zones = listOf(todo(b))); val big = pasa(im, e); val plan = PhotoGeometry.plan(800, 600, e); for (x0 in listOf(303, 307)) {
            val w = PhotoGeometry.around(x0, 251, 60, 60, 800, 600, plan.zones!!.reach); val t = BufferedImage(w.w, w.h, BufferedImage.TYPE_INT_RGB); for (y in 0 until w.h) for (x in 0 until w.w) t.setRGB(x, y, im.getRGB(w.x + x, w.y + y)); plan.window(w.x, w.y, w.w, w.h).passes.forEach { it.run(w.w, w.h, { y, row -> t.getRGB(0, y, w.w, 1, row, 0, w.w) }) { y, row -> t.setRGB(0, y, w.w, 1, row, 0, w.w) } }
            for (y in 251 until 311) for (x in x0 until x0 + 60) big.rgb(x, y).zip(t.rgb(x - w.x, y - w.y)).forEach { (p, q) -> assertTrue(abs(p - q) <= 1, "$b $x0: $x $y $p $q") } } }
    }

    /** Desenfoca lo que han dejado las zonas de antes, y las de después actúan encima. */
    @Test fun respetaElOrden() {
        val im = BufferedImage(400, 300, BufferedImage.TYPE_INT_RGB); for (y in 0 until 300) for (x in 0 until 400) im.setRGB(x, y, sucio(x, y)); val a = PhotoZone(ZoneKind.FADE, exposure = 0.6f, w = 0.2f); val b = todo(0.7f); val c = PhotoZone(ZoneKind.OVAL, warmth = 0.8f); val d = todo(0.3f)
        val junto = pasa(im, PhotoEdit(zones = listOf(a, b, c, d))); var paso = im; for (z in listOf(a, b, c, d)) paso = pasa(paso, PhotoEdit(zones = listOf(z))); for (x in 0 until 400 step 3) for (y in 0 until 300 step 3) junto.rgb(x, y).zip(paso.rgb(x, y)).forEach { (u, v) -> assertTrue(abs(u - v) <= 2, "$x $y") }
        val otro = pasa(im, PhotoEdit(zones = listOf(b, a, c, d))); assertTrue((0 until 400 step 5).any { junto.rgb(it, 150) != otro.rgb(it, 150) })
    }

    @Test fun elColorLisoTapaTodo() {
        val r = entera(PhotoEdit(zones = listOf(fondo(0.8f, 0xFF204080).copy(exposure = 2f)))); assertEquals(100, r.en(0.5, 0.5)); r.rgb(5, 5).zip(listOf(0x20, 0x40, 0x80)).forEach { (a, b) -> assertTrue(abs(a - b) <= 2) }
        // Quitar el color deja lo demás como estaba; y un archivo con valores imposibles se arregla.
        val z = PhotoZone(blur = 7f, fill = 0x12345678AB).clamped(); assertEquals(1f, z.blur); assertEquals(0xFF5678AB, z.fill); assertEquals(0f, PhotoZone(blur = Float.NaN).clamped().blur); assertEquals(0f, PhotoZone(blur = -1f).clamped().blur)
        val vieja = json.decodeFromString<EditHistory>("""{"states":[{"zones":[{"kind":"OVAL","exposure":1.0}]}],"at":0}""").current.zones[0]; assertEquals(PhotoZone(exposure = 1f), vieja); assertTrue(!PhotoZone().acts && PhotoZone(blur = 0.1f).acts && PhotoZone(fill = 0xFF000000).acts)
    }

    @Test fun noTardaDemasiado() { val im = BufferedImage(1600, 1200, BufferedImage.TYPE_INT_RGB); for (y in 0 until 1200) for (x in 0 until 1600) im.setRGB(x, y, sucio(x, y)); for (b in listOf(0.05f, 0.5f, 1f)) { val e = PhotoEdit(zones = listOf(fondo(b))); pasa(im, e); val t = System.nanoTime(); repeat(3) { pasa(im, e) }; val ms = (System.nanoTime() - t) / 3_000_000; println("FONDO $b: $ms ms a 1600"); assertTrue(ms < 1500, "$ms") } }

    private fun en(w: Int = 390, alto: Int = 844, letra: Float = 1f, tema: String = "sage", px: Float = 1f, block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) {
        val store = Store().apply { update { it.copy(themeKey = tema, animationsOn = false) } }
        setContent { EnHiloInterfaz { AllThisIosApp(store, Screen.PhotoProject(p.id)) } }
        espera("editor-vista"); irAFoto("zonas"); waitForIdle(); block()
    }
    private fun SkikoComposeUiTest.espera(tag: String) = waitUntil(timeoutMillis = 15_000) { onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    private fun SkikoComposeUiTest.lleva(tag: String): SemanticsNodeInteraction {
        val n = onNodeWithTag(tag).performScrollTo(); waitForIdle(); val panel = onNodeWithTag("editor-panel"); val caja = panel.fetchSemanticsNode().boundsInRoot; val s = n.fetchSemanticsNode(); val y = s.positionInRoot.y
        val by = if (y < caja.top) y - caja.top else maxOf(0f, minOf(y + s.size.height - caja.bottom, y - caja.top)); if (by != 0f) { panel.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, by) }; waitForIdle() }
        return n
    }
    private fun SkikoComposeUiTest.toca(tag: String) { if (tag.startsWith("editor-efecto-")) return irASeccion(tag); if (tag.startsWith("editor-grupo-")) return irAFoto(tag.removePrefix("editor-grupo-")); lleva(tag).performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.pon(tag: String, v: Float) { lleva(tag).performSemanticsAction(SemanticsActions.SetProgress) { it(v) }; waitForIdle() }
    private fun SkikoComposeUiTest.hay(tag: String) = onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    /** Arrastra desde un punto de la foto (en partes) lo que se diga (en partes). */
    private fun SkikoComposeUiTest.arrastra(x: Float, y: Float, dx: Float, dy: Float) { onNodeWithTag("editor-zonas-dibujo").performTouchInput { val a = Offset(x * width, y * height); down(a); repeat(10) { moveBy(Offset(dx * width / 10, dy * height / 10)) }; up() }; waitForIdle() }
    private fun SkikoComposeUiTest.pulsa(tag: String) { onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick) { it() }; waitForIdle() }
    private fun SkikoComposeUiTest.dedo(block: androidx.compose.ui.test.TouchInjectionScope.() -> Unit) { onNodeWithTag("editor-zonas-dibujo").performTouchInput(block); waitForIdle() }
    private fun SkikoComposeUiTest.texto() = lleva("editor-zona-elegida").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()

    @Test fun enDosToques() = en {
        toca("editor-zona-nueva-subject"); espera("editor-zona-elegida"); toca("editor-zona-fondo-desenfocar"); assertEquals(PhotoZone(ZoneKind.SUBJECT, invert = true, area = area, blur = 0.5f), zonas.single()); assertTrue("actúa en el fondo" in texto()); assertTrue(!hay("editor-zona-fondo-desenfocar")); assertTrue(lleva("editor-zona-light").fetchSemanticsNode().positionInRoot.y > onNodeWithTag("editor-zona-blur").fetchSemanticsNode().positionInRoot.y, "lo primero, el desenfoque"); pon("editor-zona-blur", 0.8f); assertEquals(0.8f, zonas[0].blur)
        // Deshacer vuelve al sujeto recién encontrado; con ajustes propios, el fondo va en otra zona.
        repeat(2) { onNodeWithTag("editor-deshacer").performClick(); waitForIdle() }; assertTrue(!zonas[0].invert); pon("editor-zona-warmth", 0.4f); val s = zonas[0]; toca("editor-zona-fondo-color"); assertEquals(2, zonas.size); assertEquals(s, zonas[0]); assertEquals(PhotoZone(ZoneKind.SUBJECT, invert = true, area = area, fill = 0xFFFFFFFF), zonas[1])
        // Con un color liso no se enseñan mandos que no hacen nada; se elige otro y se quita.
        assertTrue(!hay("editor-zona-light") && !hay("editor-zona-blur")); toca("editor-zona-relleno-negro"); assertEquals(com.allthis.ios.data.Designs.colors.first { it.first == "Negro" }.second, zonas[1].fill); assertTrue(!hay("editor-zona-relleno-paleta-de-este-diseño")); toca("editor-zona-rellenar"); assertNull(zonas[1].fill); assertTrue(hay("editor-zona-blur")); assertTrue("Mueve un mando" in texto()); assertTrue(PhotoProjects.intact(p))
    }

    /** Con el fondo ya hecho, los atajos cambian ese: ni otro que no se ve ni dos sumados. */
    @Test fun elFondoEsUnoSolo() {
        val s = PhotoZone(ZoneKind.SUBJECT, warmth = 0.4f, area = area); guarda(PhotoEdit(zones = listOf(s)))
        en { fun vuelve() { onNodeWithTag("editor-zona-0").performScrollTo().performClick(); waitForIdle() }
            toca("editor-zona-fondo-color"); vuelve(); toca("editor-zona-fondo-desenfocar"); assertEquals(listOf(s, fondo(0.5f)), zonas); pon("editor-zona-blur", 0.9f); vuelve(); val pasos = h.states.size; toca("editor-zona-fondo-desenfocar"); assertEquals(listOf(s, fondo(0.9f)), zonas); assertEquals(pasos, h.states.size); vuelve(); toca("editor-zona-fondo-color"); assertEquals(listOf(s, fondo(0.9f, 0xFFFFFFFF)), zonas)
            // Uno recién añadido, sin tocar, deja paso al fondo que ya hay.
            toca("editor-zona-nueva-subject"); assertEquals(3, zonas.size); toca("editor-zona-fondo-desenfocar"); assertEquals(listOf(s, fondo(0.9f)), zonas); assertTrue("Sujeto 2: actúa en el fondo" in texto()) }
    }

    /** Una zona sin nada puesto se aprovecha, también con las 8 ocupadas. */
    @Test fun laZonaVaciaSeAprovecha() { guarda(PhotoEdit(zones = List(7) { PhotoZone(exposure = 0.1f) } + PhotoZone(ZoneKind.SUBJECT, area = area))); en { onNodeWithTag("editor-zona-7").performScrollTo().performClick(); waitForIdle(); toca("editor-zona-fondo-desenfocar"); assertEquals(fondo(0.5f), zonas[7]); assertEquals(8, zonas.size) } }

    /** El principio del mando también se nota en una foto pequeña. */
    @Test fun unPocoEsUnPoco() { val im = BufferedImage(800, 100, BufferedImage.TYPE_INT_RGB); for (y in 0 until 100) for (x in 400 until 800) im.setRGB(x, y, 0xFFFFFF); val r = (1..5).map { pasa(im, PhotoEdit(zones = listOf(todo(it / 100f)))).rgb(399, 50)[1] }; assertTrue(r[2] in 15..60, "$r"); assertTrue(r.zipWithNext().all { (a, b) -> a <= b }, "$r") }

    @Test fun lasCorreccionesPasanAlFondo() { guarda(PhotoEdit(zones = listOf(PhotoZone(ZoneKind.SUBJECT, exposure = 0.5f, area = area, strokes = listOf(ZoneStroke(listOf(1000, 1000, 2000, 1000), 0.05f)))))); en { toca("editor-zona-fondo-desenfocar"); assertEquals(1, zonas.size); assertEquals(1, zonas[0].strokes.size); assertEquals(0f, zonas[0].exposure); assertTrue(zonas[0].invert) } }

    @Test fun conOchoZonasNoCabeOtra() { guarda(PhotoEdit(zones = List(7) { PhotoZone(exposure = 0.1f) } + PhotoZone(ZoneKind.SUBJECT, warmth = 0.2f, area = area))); en { onNodeWithTag("editor-zona-7").performScrollTo().performClick(); waitForIdle(); lleva("editor-zona-fondo-desenfocar").assertIsNotEnabled() } }

    @Test fun tambienEnUnOvalo() = en { toca("editor-zona-nueva-oval"); assertTrue(!hay("editor-zona-fondo-desenfocar")); pon("editor-zona-blur", 0.6f); assertEquals(0.6f, zonas[0].blur); toca("editor-zona-rellenar"); assertEquals(0xFFFFFFFF, zonas[0].fill); assertTrue(hay("editor-zona-x"), "se sigue pudiendo mover") }

    @Test fun cabeYSeCaptura() {
        p = foto(1200, 900) { x, y -> if (area.at(x / 1200.0, y / 900.0) > 0.5f) 0xC06040 else sucio(x, y) }; val mal = mutableListOf<String>()
        fun SkikoComposeUiTest.saca(n: String) { waitForIdle(); Thread.sleep(500); waitForIdle(); File(out, "$n.png").writeBytes(Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        for ((w, a) in listOf(320 to 568, 430 to 932)) for (l in listOf(1f, 1.5f, 2f)) { guarda(PhotoEdit(zones = listOf(PhotoZone(ZoneKind.SUBJECT, exposure = 0.5f, area = area)))); en(w, a, l, px = 2f) { val n = "${w}_letra${(l * 100).toInt()}"; fun mira(t: String) { val b = lleva(t).fetchSemanticsNode(); if (b.boundsInRoot.height < 88 || b.boundsInRoot.width < b.size.width - 1) mal += "$n $t: ${b.boundsInRoot} de ${b.size}" }
            mira("editor-zona-fondo-color"); mira("editor-zona-fondo-desenfocar"); saca("fondo_atajos_$n"); toca("editor-zona-fondo-desenfocar"); mira("editor-zona-blur"); saca("fondo_desenfoque_$n"); mira("editor-zona-rellenar"); toca("editor-zona-rellenar"); mira("editor-zona-relleno-blanco"); saca("fondo_color_$n") } }
        guarda(PhotoEdit(zones = listOf(fondo(fill = 0xFFFFFFFF)))); for (t in IosThemes.all) en(tema = t.key, px = 2f) { lleva("editor-zona-relleno-blanco"); saca("fondo_tema_${t.key}") }
        assertTrue(mal.isEmpty(), mal.joinToString("\n"))
    }
}
