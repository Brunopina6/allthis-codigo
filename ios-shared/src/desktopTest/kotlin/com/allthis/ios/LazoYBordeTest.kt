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

/** Fotomontaje, bloque M2: el lazo y el borde de un recorte. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class LazoYBordeTest {
    private val out = File(System.getenv("ALLTHIS_CAPTURAS_ALLEDIT")?.let { "$it/borde" } ?: "build/capturas-borde").apply { mkdirs() }
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-borde").toFile().path); PhotoEngine.failWith = null; AppDisk.fakeSpace = null; MediaSave.saved.clear(); MediaSave.refuse = null; PhotoFinder.answer = null; PhotoFinder.objects = null; VideoEngine.fake = VideoFicticio() }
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

    private fun disc(r: Double, w: Int = 200, h: Int = 160) = ByteArray(w * h) { i -> val d = kotlin.math.hypot(i % w + 0.5 - 100, i / w + 0.5 - 80); ((r - d + 0.5).coerceIn(0.0, 1.0) * 255).toInt().toByte() }
    private fun ByteArray.area() = sumOf { it.toInt() and 255 } / 255.0

    /** Contra la cuenta directa: el mayor de los que caen en el círculo. */
    @Test fun lasVentanasSonExactas() { val azar = java.util.Random(7); repeat(40) { n -> val w = 1 + azar.nextInt(23); val h = 1 + azar.nextInt(19); val r = 1 + azar.nextInt(9); val v = ByteArray(w * h) { if (azar.nextInt(if (n % 2 == 0) 3 else 40) == 0) azar.nextInt(256).toByte() else 0 }; val d = CutEdge.wide(v, w, h, r)
        for (y in 0 until h) for (x in 0 until w) { var e = 0; for (j in -r..r) { val c = kotlin.math.sqrt((r * r - j * j).toFloat()).roundToInt(); if (y + j in 0 until h) for (i in -c..c) if (x + i in 0 until w) e = maxOf(e, v[(y + j) * w + x + i].toInt() and 255) }; assertEquals(e, d[y * w + x].toInt() and 255, "$w×$h r=$r $x $y") } } }

    /** Pelo o pincel suave: el borde se mueve lo que se dice y sigue igual de suave. */
    @Test fun unBordeSuaveSigueSuave() { val rampa = ByteArray(300 * 9) { i -> ((i % 300 - 125) / 50f * 255).coerceIn(0f, 255f).roundToInt().toByte() }; val medio = { v: ByteArray -> (0 until 300).first { (v[4 * 300 + it].toInt() and 255) >= 128 } }; val ancho = { v: ByteArray -> (0 until 300).count { (v[4 * 300 + it].toInt() and 255) in 10..245 } }
        for (px in listOf(-9f, -3f, -1f, -0.5f, 0.5f, 1f, 3f, 9f)) { val o = CutEdge(grow = px / 300).on(rampa, 300, 9); assertEquals(medio(rampa) - px, medio(o).toFloat(), 1.01f, "$px"); assertEquals(ancho(rampa).toFloat(), ancho(o).toFloat(), 3f, "$px") } }

    @Test fun elBordeCreceYEncogeLoQueSeDice() { val v = disc(40.0)
        for (px in listOf(-6f, -3f, -1f, 1f, 3f, 6f)) { val r = kotlin.math.sqrt(CutEdge(grow = px / 200).on(v, 200, 160).area() / PI); assertEquals(40.0 + px, r, 0.6, "$px") }
        // Al difuminar no se gana ni se pierde: se reparte.
        val b = CutEdge(blur = 0.02f).on(v, 200, 160); assertEquals(v.area(), b.area(), v.area() * 0.01); assertTrue((b[80 * 200 + 140].toInt() and 255) in 90..165); assertEquals(255, b[80 * 200 + 100].toInt() and 255); assertEquals(0, b[80 * 200 + 160].toInt() and 255)
        // Poco a poco, sin saltos.
        var antes = v.area(); for (k in 1..20) { val a = CutEdge(grow = k * 0.0005f).on(v, 200, 160).area(); assertTrue(a >= antes - 0.01 && a - antes < 2 * PI * 45 * 0.25, "$k $antes $a"); antes = a }
        // Lo que llega al borde de la foto sigue llegando.
        val todo = ByteArray(200 * 160) { -1 }; for (e in listOf(CutEdge(-0.03f), CutEdge(blur = 0.02f), CutEdge(-0.03f, 0.02f), CutEdge(0.03f))) assertTrue(e.on(todo, 200, 160).all { it == (-1).toByte() }, "$e")
        for ((w, h) in listOf(1 to 1, 1 to 40, 40 to 1, 2 to 3)) for (x in listOf(0, -1)) assertEquals(w * h, CutEdge(0.03f, 0.02f).on(ByteArray(w * h) { x.toByte() }, w, h).size)
        // Un borde ya suave, como el del pelo, sigue suave por dentro de lo que queda al sacarlo.
        val pelo = ByteArray(100) { (it * 2.55).toInt().toByte() }; val o = CutEdge(-0.03f).on(pelo, 100, 1); assertTrue(o.indices.all { (o[it].toInt() and 255) <= (pelo[it].toInt() and 255) } && o[70] == pelo[67]) }

    @Test fun elLazoMarcaLoRodeado() { fun suma(l: List<Float>, w: Int = 100, h: Int = 80) = CutLasso.cover(l, w, h).also { v -> assertTrue(v.all { it in 0f..1f }) }.sum()
        assertEquals(0.5f * 0.5f * 8000, suma(listOf(0.25f, 0.25f, 0.75f, 0.25f, 0.75f, 0.75f, 0.25f, 0.75f)), 1f); assertEquals(0.303f * 0.5f * 8000, suma(listOf(0.253f, 0.25f, 0.253f, 0.75f, 0.556f, 0.75f, 0.556f, 0.25f)), 2f, "al revés y a medio cuadro")
        assertEquals(0.5f * 8000, suma(listOf(0f, 0f, 1f, 0f, 0f, 1f)), 20f); assertEquals(8000f, suma(listOf(-1f, -1f, 2f, -1f, 2f, 2f, -1f, 2f)), 0.1f, "fuera de la foto"); assertEquals(0f, suma(listOf(0.1f, 0.1f, 0.5f, 0.5f)))
        // Dar dos vueltas no deja un agujero.
        val vuelta = (0..80).flatMap { val a = it * PI / 20; val r = 0.2 + it * 0.001; listOf((0.5 + r * cos(a)).toFloat(), (0.5 + r * sin(a)).toFloat()) }; assertEquals(1f, CutLasso.cover(vuelta, 100, 100)[50 * 100 + 50]) }

    @Test fun seJuntanConLoQueHabia() { val m = CutMask(CutStep(silueta), 1000, 900); val caja = listOf(0f, 0f, 0.2f, 0f, 0.2f, 0.2f, 0f, 0.2f)
        val mas = m.lasso(caja, false)!!; assertEquals(1f, mas.at(0.1, 0.1), 0.01f); assertEquals(1f, mas.at(0.5, 0.55), 0.01f); assertEquals(0f, mas.at(0.1, 0.5)); assertNull(m.lasso(listOf(-1f, -1f, 2f, -1f, 2f, 2f, -1f, 2f), true)); assertNull(CutMask(CutStep(), 1000, 900).lasso(caja, true))
        val menos = m.lasso(listOf(0f, 0f, 1f, 0f, 1f, 0.5f, 0f, 0.5f), true)!!; assertEquals(0f, menos.at(0.5, 0.3)); assertEquals(1f, menos.at(0.5, 0.6), 0.01f)
        val suma = { a: ZoneArea -> a.levels()!!.area() / (a.w * a.h) }; val e = CutEdge(grow = -0.02f); val b = CutMask(CutStep(silueta, edge = e), 1000, 900); assertTrue(suma(b.bake()!!) < suma(silueta) * 0.9); assertEquals(1 - suma(b.bake()!!), suma(b.bake(invert = true)!!), 0.01)
        // Lo que se ve en pequeño y lo que se guarda son lo mismo.
        val chico = b.alpha(500, 450).area() / (500 * 450); assertEquals(chico, suma(b.bake()!!), 0.005) }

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

    @Test fun rodearAjustarYUsar() { val d = diseno(); en(Screen.Design(d.id)) { elige(); abreRecorte(); toca("recorte-h-edge"); onNodeWithTag("recorte-borde").assertIsNotEnabled(); toca("recorte-h-lasso"); assertTrue(!hay("recorte-tamano"))
        // Un toque no rodea nada y lo dice.
        onNodeWithTag("recorte-dibujo").performTouchInput { click(punto(0.5f, 0.5f)) }; waitForIdle(); assertTrue(hay("recorte-nota") && !puede("recorte-deshacer"))
        rodea(0.2f to 0.2f, 0.8f to 0.2f, 0.8f to 0.8f, 0.2f to 0.8f); waitUntil(timeoutMillis = 15_000) { puede("recorte-deshacer") }; assertTrue(!hay("recorte-nota"))
        toca("recorte-borrar"); rodea(0.4f to 0.4f, 0.6f to 0.4f, 0.6f to 0.6f, 0.4f to 0.6f); nada("recorte-haciendo"); toca("recorte-deshacer"); assertTrue(puede("recorte-rehacer") && puede("recorte-deshacer")); toca("recorte-rehacer")
        // El borde, en varios toques, es un solo paso.
        toca("recorte-h-edge"); repeat(3) { toca("recorte-borde-menos") }; onNodeWithTag("recorte-borde-valor").assertTextContains("6 hacia dentro"); toca("recorte-deshacer"); onNodeWithTag("recorte-borde-valor").assertTextContains("Sin cambio"); toca("recorte-rehacer"); repeat(22) { toca("recorte-borde-menos") }; onNodeWithTag("recorte-borde-valor").assertTextContains("50 hacia dentro")
        // Lo pintado después no se encoge con él.
        toca("recorte-h-brush"); nada("recorte-haciendo"); waitUntil(timeoutMillis = 15_000) { puede("recorte-deshacer") }; toca("recorte-pintar"); pasa(0.05f to 0.05f, 0.1f to 0.05f); toca("recorte-h-edge"); onNodeWithTag("recorte-borde-valor").assertTextContains("Sin cambio"); toca("recorte-usar"); espera("diseno-lienzo") }
        val m = guardada(d); assertEquals(0f, m.at(0.5, 0.5)); assertEquals(1f, m.at(0.3, 0.5), 0.02f); assertEquals(1f, m.at(0.07, 0.05), 0.02f); assertEquals(0f, m.at(0.206, 0.5), 0.02f, "se ha metido 15 milésimas"); assertEquals(1f, m.at(0.225, 0.5), 0.05f); assertEquals(0f, m.at(0.39, 0.5), 0.02f) }

    @Test fun elBordeSeGuardaSinSalirDeEl() { val d = recorta(diseno()); val antes = guardada(d); en(Screen.Design(d.id)) { elige(); toca("diseno-h-cut"); toca("diseno-recortar"); espera("recorte"); nada("recorte-haciendo"); toca("recorte-h-edge"); assertTrue(!puede("recorte-deshacer")); toca("recorte-difuminar-mas"); toca("recorte-difuminar-quitar"); assertTrue(!puede("recorte-deshacer"), "volver a como estaba no es un paso"); repeat(5) { toca("recorte-difuminar-mas") }
        // Con un dedo se mueve la foto: no se pinta.
        pasa(0.1f to 0.1f, 0.3f to 0.1f); toca("recorte-deshacer"); assertTrue(!puede("recorte-deshacer")); toca("recorte-rehacer"); toca("recorte-usar"); espera("diseno-lienzo") }
        val m = guardada(d); assertEquals(0f, m.at(0.1, 0.1)); val suaves = { a: ZoneArea -> a.levels()!!.count { (it.toInt() and 255) in 20..235 } }; assertTrue(suaves(m) > suaves(antes) * 2) }

    /** Algo muy fino que el borde se come entero: se avisa y no se queda dando vueltas. */
    @Test fun siElBordeSeLoComeTodoVuelve() { val fino = ZoneArea.of(1000, 900) { x, _ -> if (x in 498..501) 1f else 0f }!!; val d = recorta(diseno(), fino); en(Screen.Design(d.id)) { elige(); toca("diseno-h-cut"); toca("diseno-recortar"); espera("recorte"); nada("recorte-haciendo"); toca("recorte-h-edge"); repeat(10) { toca("recorte-borde-menos") }; toca("recorte-h-brush"); espera("recorte-nota"); nada("recorte-haciendo"); toca("recorte-h-edge"); onNodeWithTag("recorte-borde-valor").assertTextContains("Sin cambio"); assertTrue(puede("recorte-usar") && !puede("recorte-deshacer"), "no queda un paso que no hace nada") } }

    /** Se olvidan los pasos antiguos, pero no que hay algo sin guardar. */
    @Test fun conMuchosLazosSalirPregunta() { val d = diseno(); en(Screen.Design(d.id)) { elige(); abreRecorte(); toca("recorte-h-lasso"); toca("recorte-borrar"); rodea(0.2f to 0.2f, 0.8f to 0.2f, 0.8f to 0.8f); assertTrue(hay("recorte-nota"), "no hay nada que quitar"); toca("recorte-pintar")
        repeat(14) { n -> val x = 0.05f + n * 0.06f; rodea(x to 0.2f, x + 0.05f to 0.2f, x + 0.05f to 0.8f, x to 0.8f); Thread.sleep(60); nada("recorte-haciendo"); waitUntil(timeoutMillis = 15_000) { puede("recorte-deshacer") } }
        while (puede("recorte-deshacer")) toca("recorte-deshacer"); assertTrue(puede("recorte-usar")); onNodeWithContentDescription("Volver", substring = true).performClick(); waitForIdle(); assertTrue(hay("recorte-seguir")) } }

    private fun montaje(cut: ZoneArea?): PhotoProject { val p = PhotoProjects.create(archivo(tarde()), "Tarde", 1000).getOrThrow(); val b = PhotoProjects.bringBack(p.id, archivo(retrato())).getOrThrow(); val hoja = PhotoLayers.page(1200, 900); val i = Designs.image(hoja, b.file, b.w, b.h).copy(id = 1); val f = cut?.let { PhotoCuts.write(PhotoProjects.path(p.id, "").trimEnd('/'), it) }
        return p.copy(history = p.history.push(PhotoEdit(layers = hoja.copy(items = listOf(if (cut == null) i else i.cutTo(f, CutBox.of(cut)!!)))))).also { PhotoProjects.save(it).getOrThrow() } }

    @Test fun capturas() { Assume.assumeTrue(System.getenv("SIN_CAPTURAS") == null); PhotoFinder.answer = { _, _ -> silueta to null }
        fun SkikoComposeUiTest.foto(n: String) { Thread.sleep(250); waitForIdle(); File(out, "$n.png").writeBytes(Image.makeFromBitmap(onAllNodes(isRoot())[0].captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        for ((w, alto, letra, tema) in listOf(listOf(320, 568, 1f, "emerald"), listOf(430, 932, 1f, "obsidian"), listOf(320, 568, 2f, "sage"), listOf(430, 932, 2f, "emerald"))) { val n = "${w}_${((letra as Float) * 100).toInt()}"; val p = montaje(null)
            en(Screen.PhotoProject(p.id), w as Int, alto as Int, letra, tema as String, 2f) { espera("editor-vista"); irACapas(); toca("editor-capa-1"); abreRecorte(); toca("recorte-h-lasso"); onNodeWithTag("recorte-ayuda").performScrollTo(); val l = listOf(0.4f to 0.15f, 0.62f to 0.15f, 0.75f to 0.5f, 0.65f to 0.9f, 0.35f to 0.9f, 0.27f to 0.5f).map { punto(it.first, it.second) }
                onNodeWithTag("recorte-dibujo").performTouchInput { down(l[0]); l.drop(1).forEach { advanceEventTime(16); moveTo(it) } }; foto("${n}_1_lazo"); onNodeWithTag("recorte-dibujo").performTouchInput { up() }; waitUntil(timeoutMillis = 15_000) { puede("recorte-deshacer") }; foto("${n}_2_rodeado")
                toca("recorte-buscar-person"); waitUntil(timeoutMillis = 15_000) { puede("recorte-usar") }; toca("recorte-h-edge"); repeat(8) { toca("recorte-borde-menos") }; repeat(20) { toca("recorte-difuminar-mas") }; onNodeWithTag("recorte-ayuda").performScrollTo(); toca("recorte-ver"); foto("${n}_3_borde") } } }
}
