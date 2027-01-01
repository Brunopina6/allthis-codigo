package com.allthis.ios

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.*
import com.allthis.ios.ui.ErasePanel
import com.allthis.ios.ui.EraseView
import com.allthis.ios.ui.eraseFrom
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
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
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Fotomontaje: borrar algo y rellenar el hueco con lo de alrededor. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class BorrarTest {
    private val out = File((System.getenv("ALLTHIS_CAPTURAS_ALLEDIT") ?: "build/capturas-editor") + "/borrar").apply { mkdirs() }
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-borrar").toFile().path); PhotoEngine.failWith = null; AppDisk.fakeSpace = null }
    @After fun luego() { PhotoEngine.failWith = null; PhotoExporter.states.value.keys.forEach(PhotoExporter::forget) }

    private fun archivo(im: BufferedImage) = File(AppDisk.temp(), "f-${System.nanoTime()}.png").also { it.parentFile.mkdirs(); ImageIO.write(im, "png", it) }.path.replace('\\', '/')
    private fun lejos(a: Int, b: Int) = listOf(0, 8, 16).maxOf { abs((a shr it and 255) - (b shr it and 255)) }
    private fun rojo(c: Int) = (c shr 16 and 255) > 170 && (c shr 8 and 255) < 90 && (c and 255) < 90

    /** Una playa inventada: cielo en degradado, mar con ondas y arena con grano. */
    private fun playa(w: Int, h: Int) = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB).also { val al = java.util.Random(3); for (y in 0 until h) for (x in 0 until w) { val v = y / h.toFloat(); val n = al.nextInt(25) - 12
        fun c(r: Int, g: Int, b: Int) = Color(r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255)).rgb
        it.setRGB(x, y, if (v < 0.45f) c(90 + (v * 200).toInt(), 150 + (v * 150).toInt(), 225) else if (v < 0.65f) { val o = (sin(y * 0.5 + sin(x * 0.03) * 2) * 14).toInt(); c(30 + o, 110 + o, 150 + o) } else c(215 + n, 190 + n, 140 + n)) } }
    private fun BufferedImage.pelota(x: Int, y: Int, r: Int) = also { val g = it.createGraphics(); g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON); g.color = Color(0xD02020); g.fillOval(x - r, y - r, r * 2, r * 2); g.dispose() }
    private fun punto(x: Float, y: Float, r: Float) = ZoneStroke(ZoneStroke.at(x, y), r, 0f)
    private fun proyecto(im: BufferedImage) = PhotoProjects.create(archivo(im), "Playa", 1000).getOrThrow()
    private fun dibuja(p: PhotoProject, e: PhotoEdit): BufferedImage { val o = AppDisk.temp() + "/e-${System.nanoTime()}.png"; assertNull(PhotoEngine.render(PhotoProjects.original(p), PhotoProjects.sourced(p, PhotoGeometry.plan(p.width, p.height, e)), 1f, o)); return ImageIO.read(File(o)) }
    private fun borra(p: PhotoProject, e: PhotoEdit, l: List<ZoneStroke>) = e.copy(clones = e.clones + PhotoClone(0f, 0f, l, patch = runBlocking { eraseFrom(p, e, l) }.getOrThrow().put(p.id)!!)).clamped()
    private fun capa(p: PhotoProject) = PhotoProjects.load(p.id).also { assertNull(it.problem) }.project!!

    // ---- el cálculo

    private fun hueco(w: Int, h: Int, x: Int, y: Int, r: Int) = BooleanArray(w * h) { hypot(it % w - x + 0.0, it / w - y + 0.0) < r }
    /** En un dibujo regular se puede saber lo que había: las rayas siguen, y fuera no cambia ni un punto. */
    @Test fun sigueLasRayas() { val w = 240; val h = 180; val px = IntArray(w * h) { if (it % w / 6 % 2 == 0) 0xFF204060.toInt() else 0xFFE0D0B0.toInt() }; val m = hueco(w, h, 120, 90, 22); val sucia = IntArray(px.size) { if (m[it]) 0xFFFF00FF.toInt() else px[it] }; val r = HoleFill.fill(sucia, w, h, m)!!
        for (i in px.indices) if (!m[i]) assertEquals(px[i], r[i]); val mal = px.indices.count { m[it] && lejos(px[it], r[it]) > 40 } / m.count { it }.toDouble(); assertTrue(mal < 0.05, "$mal") }

    /** En un degradado no queda costura. */
    @Test fun elDegradadoSigueLiso() { val w = 260; val h = 200; val px = IntArray(w * h) { val x = it % w; val y = it / w; (0xFF shl 24) or ((40 + x / 2) shl 16) or ((60 + y / 2) shl 8) or (200 - x / 4) }; val m = hueco(w, h, 130, 100, 30); val r = HoleFill.fill(IntArray(px.size) { if (m[it]) 0xFF000000.toInt() else px[it] }, w, h, m)!!
        val peor = px.indices.filter { m[it] }.maxOf { lejos(px[it], r[it]) }; assertTrue(peor <= 12, "se va $peor"); for (y in 1 until h) for (x in 1 until w) { val i = y * w + x; if (m[i] || m[i - 1] || m[i - w]) assertTrue(lejos(r[i], r[i - 1]) <= 8 && lejos(r[i], r[i - w]) <= 8, "costura en $x $y") } }

    @Test fun casosLimite() { val px = IntArray(100 * 80) { 0xFF808080.toInt() }; assertTrue(HoleFill.fill(px, 100, 80, BooleanArray(8000))!!.contentEquals(px)); assertNull(HoleFill.fill(px, 100, 80, BooleanArray(8000) { true })); assertNull(HoleFill.fill(px, 100, 80, hueco(100, 80, 50, 40, 10)) { false }); assertNull(HoleFill.fill(IntArray(36), 6, 6, hueco(6, 6, 3, 3, 2)))
        // En una esquina, en una tira muy estrecha y dos a la vez.
        for ((w, h, m) in listOf(Triple(100, 80, hueco(100, 80, 0, 0, 15)), Triple(600, 12, hueco(600, 12, 300, 2, 4)), Triple(100, 80, hueco(100, 80, 20, 20, 8).also { o -> hueco(100, 80, 80, 60, 9).forEachIndexed { i, v -> if (v) o[i] = true } }))) { val g = IntArray(w * h) { if (m[it]) 0xFFFF0000.toInt() else 0xFF808080.toInt() }; val r = HoleFill.fill(g, w, h, m)!!; assertTrue(r.all { lejos(it, 0xFF808080.toInt()) <= 2 }, "$w × $h") } }

    // ---- en la foto

    /** La pelota desaparece, el resto no cambia y el original tampoco. También al lado de otra ya borrada. */
    @Test fun desaparece() { val p = proyecto(playa(900, 700).pelota(300, 560, 40).pelota(560, 400, 35)); val a = dibuja(p, PhotoEdit()); val uno = borra(p, PhotoEdit(), listOf(punto(300 / 900f, 560 / 700f, 50 / 900f))); val e = borra(p, uno, listOf(punto(560 / 900f, 400 / 700f, 45 / 900f))); val b = dibuja(p, e)
        for (y in 0 until 700) for (x in 0 until 900) { assertTrue(!rojo(b.getRGB(x, y)), "queda rojo en $x $y"); if (hypot(x - 300.0, y - 560.0) > 54 && hypot(x - 560.0, y - 400.0) > 49) assertEquals(a.getRGB(x, y), b.getRGB(x, y), "$x $y") }
        // Cada cosa en su sitio: arena donde había arena y mar donde había mar.
        assertTrue(lejos(b.getRGB(300, 560), 0xD7BE8C) < 45); assertTrue((b.getRGB(560, 400) and 255) > (b.getRGB(560, 400) shr 16 and 255) + 50); assertTrue(PhotoProjects.intact(p)) }

    /** Recortada, girada o con perspectiva, igual que si ya viniera borrada; y con su color. */
    @Test fun vaConLaFoto() { val p = proyecto(playa(900, 700).pelota(450, 420, 40)); val c = borra(p, PhotoEdit(), listOf(punto(0.5f, 0.6f, 50 / 900f))).clones; val hecha = proyecto(dibuja(p, PhotoEdit(clones = c)))
        for (f in listOf(PhotoEdit(turns = 1), PhotoEdit(flip = true, straighten = 12f, zoom = 1.4f, aspect = "1:1"), PhotoEdit(tiltV = 18f, tiltH = -10f), PhotoEdit(exposure = 0.4f, saturation = -0.3f, warmth = 0.4f))) { val a = dibuja(p, f.copy(clones = c)); val b = dibuja(hecha, f); var mal = 0; for (y in 2 until a.height - 2) for (x in 2 until a.width - 2) { assertTrue(!rojo(a.getRGB(x, y)), "$f $x $y"); if (lejos(a.getRGB(x, y), b.getRGB(x, y)) > 14) mal++ }; assertTrue(mal < a.width * a.height * 0.003, "$mal en $f") } }

    /** Una foto grande se calcula en pequeño: la vista y lo exportado quitan lo mismo. */
    @Test fun enGrande() { val p = proyecto(playa(4000, 3000).pelota(2000, 2400, 260)); val t = System.nanoTime(); val e = borra(p, PhotoEdit(), listOf(punto(0.5f, 0.8f, 300 / 4000f))); println("GRANDE ${(System.nanoTime() - t) / 1_000_000} ms"); val a = dibuja(p, e); for (y in 0 until 3000 step 3) for (x in 0 until 4000 step 3) assertTrue(!rojo(a.getRGB(x, y)))
        val o = AppDisk.temp() + "/v.png"; assertNull(PhotoProjects.renderSmall(p, e, 800, 1f, o)); val v = ImageIO.read(File(o)); for (y in 0 until v.height) for (x in 0 until v.width) assertTrue(!rojo(v.getRGB(x, y))); assertTrue(lejos(v.getRGB(400, 480), a.getRGB(2000, 2400)) < 60) }

    /** Los rellenos se guardan con el proyecto, viajan en su archivo y se quitan cuando nadie los usa. */
    @Test fun seGuardaYSeLimpia() { var p = proyecto(playa(600, 450).pelota(300, 350, 25)); fun hay() = File(PhotoProjects.path(p.id, "")).list()!!.filter { it.startsWith(ZonePhoto.PREFIX) }
        val e = borra(p, PhotoEdit(), listOf(punto(0.5f, 350 / 450f, 0.06f))); p = p.copy(history = p.history.push(e)); PhotoProjects.save(p).getOrThrow(); assertEquals(e, capa(p).history.current); assertEquals(5, p.needs)
        PhotoProjects.dropUnused(p.id, p.history); assertEquals(listOf(e.clones.single().patch!!.file), hay()); PhotoProjects.dropUnused(p.id, p.history.push(PhotoEdit(exposure = 0.2f))); assertEquals(1, hay().size, "un paso anterior lo usa"); PhotoProjects.dropUnused(p.id, EditHistory()); assertEquals(emptyList(), hay())
        // Sin su archivo no se dibuja como si nada.
        assertEquals(RenderPlan.NO_PATCH, PhotoEngine.render(PhotoProjects.original(p), PhotoProjects.sourced(p, PhotoGeometry.plan(600, 450, e)), 1f, AppDisk.temp() + "/x.png")); assertTrue(PhotoClone(0f, 0f, listOf(punto(0.5f, 0.5f, 0.1f)), patch = PhotoPatch("../fuera.png", 5, 5, 0f, 0f, 1f, 1f)).acts.not()) }

    /** El relleno de una foto grande tiene el mismo grano que lo de alrededor, y la vista al 100 % es lo que se exporta. */
    @Test fun conTodoElDetalle() { val p = proyecto(playa(4000, 3000).pelota(2000, 2400, 260)); val e = borra(p, PhotoEdit(), listOf(punto(0.5f, 0.8f, 300 / 4000f))); val a = dibuja(p, e)
        fun grano(x0: Int, y0: Int): Double { var s = 0.0; for (y in y0 until y0 + 120) for (x in x0 until x0 + 120) s += abs((a.getRGB(x, y) and 255) - (a.getRGB(x + 1, y) and 255)); return s / 14400 }
        val fuera = grano(1200, 2350); for ((x, y) in listOf(1940 to 2340, 1800 to 2300, 2080 to 2400)) assertTrue(grano(x, y) > fuera * 0.8, "${grano(x, y)} $fuera")
        val o = AppDisk.temp() + "/c.png"; val v = PhotoWindow(1700, 2100, 600, 500); assertNull(PhotoProjects.renderClose(p, e, v, o)); val c = ImageIO.read(File(o)); for (y in 0 until 500 step 3) for (x in 0 until 600 step 3) assertTrue(lejos(c.getRGB(x, y), a.getRGB(1700 + x, 2100 + y)) <= 2)
        val f = PhotoEdit(turns = 1, tiltV = 12f, tiltH = -8f, zoom = 1.2f); val g = dibuja(p, f.copy(clones = e.clones)); val h = dibuja(proyecto(a), f); var mal = 0; for (y in 2 until g.height - 2 step 2) for (x in 2 until g.width - 2 step 2) if (lejos(g.getRGB(x, y), h.getRGB(x, y)) > 14) mal++; assertTrue(mal < g.width * g.height / 4 * 0.002, "$mal") }

    /** Con dibujo que se puede saber: aunque se calcule en pequeño, las rayas finas siguen en su sitio. */
    @Test fun lasRayasEnGrande() { val im = BufferedImage(3000, 2000, BufferedImage.TYPE_INT_RGB); for (y in 0 until 2000) for (x in 0 until 3000) im.setRGB(x, y, if (x / 40 % 2 == 0) 0x204060 else 0xE0D0B0); val limpia = BufferedImage(3000, 2000, BufferedImage.TYPE_INT_RGB).also { it.createGraphics().drawImage(im, 0, 0, null) }; val p = proyecto(im.pelota(1500, 1000, 170)); val a = dibuja(p, borra(p, PhotoEdit(), listOf(punto(0.5f, 0.5f, 200 / 3000f))))
        var mal = 0; var n = 0; for (y in 820..1180 step 3) for (x in 1320..1680 step 3) { n++; if (lejos(a.getRGB(x, y), limpia.getRGB(x, y)) > 60) mal++ }; assertTrue(mal < n * 0.08, "$mal de $n") }

    /** Clonar desde un sitio ya borrado copia lo que se ve: lo que se quitó no vuelve, tampoco a medias ni girada. */
    @Test fun clonarDesdeLoBorrado() { val p = proyecto(playa(900, 700).pelota(300, 560, 40)); val e = borra(p, PhotoEdit(), listOf(punto(300 / 900f, 0.8f, 50 / 900f))); for (c in listOf(PhotoClone(-0.3f, 0f, listOf(punto(300 / 900f + 0.3f, 0.8f, 0.08f))), PhotoClone(-0.3f, 0.02f, listOf(punto(300 / 900f + 0.33f, 0.8f, 0.05f, ).copy(soft = 1f))))) for (f in listOf(PhotoEdit(), PhotoEdit(turns = 1, tiltV = 14f))) { val b = dibuja(p, f.copy(clones = e.clones + c)); for (y in 0 until b.height) for (x in 0 until b.width) { val k = b.getRGB(x, y); assertTrue((k shr 16 and 255) - (k shr 8 and 255) < 60, "$x $y ${Integer.toHexString(k)}") } } }

    /** Lo mismo desde el origen que elige el dedo, también si lo borrado era a su vez algo clonado. */
    @Test fun elOrigenSobreLoBorrado() { val p = proyecto(playa(900, 700).pelota(200, 560, 40)); val copia = PhotoEdit().cloning(200 / 900f - 0.5f, 0f, listOf(punto(0.5f, 0.8f, 0.07f)))!!; assertTrue(rojo(dibuja(p, copia).getRGB(450, 560))); assertTrue(abs(copia.origin(0.5f, 0.8f, 900, 700).first - 200 / 900f) < 0.001f)
        val e = borra(p, copia, listOf(punto(0.5f, 0.8f, 0.08f))); assertEquals(0.5f to 0.8f, e.origin(0.5f, 0.8f, 900, 700)); val (x, y) = e.origin(0.5f, 0.8f, 900, 700); val f = e.cloning(x - 0.8f, y - 0.8f, listOf(punto(0.8f, 0.8f, 0.05f)))!!; val b = dibuja(p, f); for (v in 500 until 620) for (u in 400 until 900) assertTrue(!rojo(b.getRGB(u, v)), "$u $v") }

    /** Un hueco enorme se rellena con menos puntos que la foto: con perspectiva y en pequeño cae igual en su sitio. */
    @Test fun unHuecoEnorme() { val im = BufferedImage(5000, 4000, BufferedImage.TYPE_INT_RGB); for (y in 0 until 4000) for (x in 0 until 5000) im.setRGB(x, y, Color(60 + x * 120 / 5000, 90 + y * 120 / 4000, if (x / 250 % 2 == 0) 60 else 200).rgb); val p = proyecto(im.pelota(2500, 2000, 500)); val e = borra(p, PhotoEdit(), listOf(punto(0.5f, 0.5f, 560 / 5000f))); val t = e.clones.single().patch!!; assertTrue(t.fileW < t.w * 5000 * 0.95f, "${t.fileW}"); val llana = proyecto(dibuja(p, e))
        fun en(q: PhotoProject, f: PhotoEdit): BufferedImage { val o = AppDisk.temp() + "/p-${System.nanoTime()}.png"; assertNull(PhotoEngine.render(PhotoProjects.original(q), PhotoProjects.sourced(q, PhotoGeometry.plan(5000, 4000, f, 1200)), 1f, o)); return ImageIO.read(File(o)) }
        for (f in listOf(PhotoEdit(), PhotoEdit(tiltV = 20f, tiltH = -15f, turns = 1))) { val a = en(p, f.copy(clones = e.clones)); val b = en(llana, f); var mal = 0; for (y in 2 until a.height - 2) for (x in 2 until a.width - 2) { assertTrue(!rojo(a.getRGB(x, y))); if (lejos(a.getRGB(x, y), b.getRGB(x, y)) > 40) mal++ }; assertTrue(mal < a.width * a.height * 0.002, "$mal") } }

    /** El relleno que se dejó a medias y tarda en parar no toca lo que se haya marcado o pedido después. */
    @Test fun elQueTardaEnParar() { val p = proyecto(playa(400, 300)); var v by mutableStateOf(EraseView(marks = listOf(punto(0.5f, 0.5f, 0.05f)))); var ver by mutableStateOf(true); val puertas = List(2) { CompletableDeferred<Unit>() }; val salidas = List(2) { CompletableDeferred<Unit>() }; var n = 0
        runSkikoComposeUiTest(Size(390f, 844f), Density(1f)) { setContent { EnHiloInterfaz { if (ver) Column { ErasePanel(p, PhotoEdit(), v, { v }, { v = it }, {}, {}) { val i = n++; try { withContext(NonCancellable) { puertas[i].await() }; null } finally { salidas[i].complete(Unit) } } } } }; waitForIdle()
            try { toca("editor-borrar-ya"); waitUntil(timeoutMillis = 15_000) { n == 1 }; ver = false; waitForIdle(); assertTrue(!v.busy); ver = true; waitForIdle(); assertTrue(!v.busy); v = v.copy(marks = v.marks + punto(0.2f, 0.2f, 0.05f)); waitForIdle(); toca("editor-borrar-ya"); waitUntil(timeoutMillis = 15_000) { n == 2 }; val pedido = v; assertTrue(pedido.busy)
            puertas[0].complete(Unit); runBlocking { withTimeout(15_000) { salidas[0].await() } }; Thread.sleep(200); waitForIdle(); assertEquals(pedido, v); puertas[1].complete(Unit); waitUntil(timeoutMillis = 15_000) { !v.busy }; assertEquals(emptyList(), v.marks); assertTrue("Hecho" in v.note!!) } finally { puertas.forEach { it.complete(Unit) } } } }

    /** En el archivo para llevar va el relleno, con sus medidas de verdad. */
    @Test fun viajaEnSuArchivo() { var p = proyecto(playa(600, 450).pelota(300, 350, 25)); val e = borra(p, PhotoEdit(), listOf(punto(0.5f, 350 / 450f, 0.06f))); p = p.copy(history = p.history.push(e)); PhotoProjects.save(p).getOrThrow(); val a = dibuja(p, e)
        fun abre(q: PhotoProject) = ProjectFile.open(ProjectFile.make(PhotoProjects.pack(q)).getOrThrow().path)
        val q = capa(PhotoProjects.load(abre(p).getOrThrow().id).project!!); val b = dibuja(q, q.history.current); for (y in 0 until 450) for (x in 0 until 600) assertEquals(a.getRGB(x, y), b.getRGB(x, y)); val d = PhotoProjects.duplicate(p).getOrThrow(); assertTrue(!rojo(dibuja(d, d.history.current).getRGB(300, 350)))
        val malo = e.copy(clones = e.clones.map { it.copy(patch = it.patch!!.copy(fileW = 10)) }); assertTrue(runCatching { abre(p.copy(history = EditHistory(listOf(malo)))).getOrThrow() }.isFailure) }

    /** Clonar después no se mezcla con lo borrado, y copia de la foto de verdad. */
    @Test fun conviveConClonar() { val p = proyecto(playa(600, 450).pelota(300, 350, 25)); val e = borra(p, PhotoEdit(), listOf(punto(0.5f, 350 / 450f, 0.06f))); val q = e.cloning(0f, 0f, listOf(punto(0.1f, 0.1f, 0.05f)))!!; assertEquals(2, q.clones.size); assertNull(q.clones.last().patch); assertEquals(0.5f to 0.7f, e.origin(0.5f, 0.7f, 600, 450)) }

    @Test fun cuandoNoSePuede() { val p = proyecto(playa(400, 300)); fun di(l: List<ZoneStroke>, e: PhotoEdit = PhotoEdit()) = runBlocking { eraseFrom(p, e, l) }.exceptionOrNull()!!.message!!
        val uno = listOf(punto(0.5f, 0.5f, 0.05f)); assertTrue("casi todo" in di(List(9) { punto(it % 3 / 2f, it / 3 / 2f, 0.3f) })); assertTrue("nada" in di(listOf(punto(0.5f, 0.5f, 0.1f).copy(erase = true)))); assertTrue("No caben más" in di(uno, PhotoEdit(clones = List(20) { PhotoClone(0.1f + it / 100f, 0f, uno) }))); PhotoEngine.failWith = "roto"; assertTrue("No se puede leer" in di(uno)); PhotoEngine.failWith = null }

    // ---- la pantalla

    private fun en(s: Screen, w: Int = 390, alto: Int = 844, letra: Float = 1f, tema: String = "emerald", px: Float = 1f, block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) { val store = Store().apply { update { it.copy(themeKey = tema, animationsOn = false) } }; setContent { EnHiloInterfaz { AllThisIosApp(store, s) } }; waitForIdle(); block() }
    private fun SkikoComposeUiTest.hay(t: String) = onAllNodesWithTag(t).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.espera(t: String) = waitUntil(timeoutMillis = 15_000) { hay(t) }
    private fun SkikoComposeUiTest.toca(t: String) { val n = onNodeWithTag(t); runCatching { n.performScrollTo() }; n.performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.pon(t: String, v: Float) { val n = onNodeWithTag(t); runCatching { n.performScrollTo() }; n.performSemanticsAction(SemanticsActions.SetProgress) { it(v) }; waitForIdle() }
    private fun SkikoComposeUiTest.dice(t: String) = onNodeWithTag("editor-borrar-que").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString("") { it.text }.let { assertTrue(t in it, it) }
    private fun SkikoComposeUiTest.abre() { espera("editor-vista"); toca("editor-seccion-retouch"); toca("editor-grupo-borrar"); espera("editor-borrar-ya") }
    private fun SkikoComposeUiTest.pinta(x: Float, y: Float) { val s = onNodeWithTag("editor-borrar-dibujo").fetchSemanticsNode().size; onNodeWithTag("editor-borrar-dibujo").performTouchInput { down(Offset(s.width * (x - 0.03f), s.height * y)); moveTo(Offset(s.width * x, s.height * y)); moveTo(Offset(s.width * (x + 0.03f), s.height * y)); up() }; waitForIdle() }
    private fun SkikoComposeUiTest.borrado() = waitUntil(timeoutMillis = 30_000) { runCatching { onNodeWithTag("editor-borrar-que").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString("") { it.text } }.getOrDefault("").let { it.isNotEmpty() && "Rellenando" !in it } }

    /** Marcar, desmarcar y borrar: un solo paso; se deshace, se rehace y se recupera con el pincel o entero. */
    @Test fun elRecorridoEntero() { val p = proyecto(playa(900, 700).pelota(450, 560, 30)); fun e() = capa(p).history.current
        en(Screen.PhotoProject(p.id)) { abre(); onNodeWithTag("editor-borrar-ya").assertIsNotEnabled(); pon("editor-borrar-tamano", 0.05f); pinta(0.5f, 0.8f); assertEquals(PhotoEdit(), e()); onNodeWithTag("editor-borrar-ya").assertIsEnabled(); toca("editor-borrar-limpiar"); onNodeWithTag("editor-borrar-ya").assertIsNotEnabled(); pinta(0.5f, 0.8f)
            toca("editor-borrar-ya"); borrado(); dice("Hecho"); val hecho = e(); assertNotNull(hecho.clones.single().patch); onNodeWithTag("editor-borrar-ya").assertIsNotEnabled(); val b = dibuja(p, hecho); for (y in 0 until 700) for (x in 0 until 900) assertTrue(!rojo(b.getRGB(x, y)))
            toca("editor-deshacer"); assertEquals(PhotoEdit(), e()); toca("editor-rehacer"); assertEquals(hecho, e())
            toca("editor-borrar-restore"); pon("editor-borrar-tamano", 0.12f); val s = onNodeWithTag("editor-clonar-dibujo").fetchSemanticsNode().size; onNodeWithTag("editor-clonar-dibujo").performTouchInput { down(Offset(s.width * 0.4f, s.height * 0.8f)); moveTo(Offset(s.width * 0.5f, s.height * 0.8f)); moveTo(Offset(s.width * 0.6f, s.height * 0.8f)); up() }; waitForIdle(); assertEquals(emptyList(), e().clones)
            toca("editor-deshacer"); assertEquals(hecho, e()); toca("editor-borrar-quitar"); assertEquals(emptyList(), e().clones) }; assertTrue(PhotoProjects.intact(p)) }

    /** Lo hecho mientras rellena manda, y lo marcado no se pierde; al salir se deja de rellenar. */
    @Test fun lasPrisas() { val p0 = proyecto(playa(600, 450).pelota(300, 360, 20)); val p = p0.copy(history = p0.history.push(PhotoEdit(exposure = 0.3f))); PhotoProjects.save(p).getOrThrow(); fun h() = capa(p).history
        fun SkikoComposeUiTest.mientras(f: () -> Unit) { val puerta = CompletableDeferred<Unit>(); val dentro = CompletableDeferred<Unit>(); val turno = CoroutineScope(Dispatchers.Default).launch { PhotoRenders.one { dentro.complete(Unit); puerta.await() } }; try { runBlocking { withTimeout(15_000) { dentro.await() } }; toca("editor-borrar-ya"); onNodeWithTag("editor-borrar-ya").assertIsNotEnabled(); f() } finally { puerta.complete(Unit); runBlocking { turno.join() } } }
        en(Screen.PhotoProject(p.id)) { abre(); pon("editor-borrar-tamano", 0.05f); pinta(0.5f, 0.8f); mientras { toca("editor-deshacer") }; borrado(); dice("Has cambiado algo"); assertEquals(PhotoEdit(), h().current); toca("editor-rehacer"); assertEquals(PhotoEdit(exposure = 0.3f), h().current); onNodeWithTag("editor-borrar-ya").assertIsEnabled()
            mientras { toca("editor-listo") }; Thread.sleep(1500); waitForIdle(); assertEquals(PhotoEdit(exposure = 0.3f), h().current); toca("editor-grupo-borrar"); onNodeWithTag("editor-borrar-ya").assertIsEnabled(); toca("editor-borrar-ya"); borrado(); dice("Hecho"); assertEquals(1, h().current.clones.size); assertEquals(0.3f, h().current.exposure) } }

    /** «Cancelar» para enseguida y no pierde lo marcado. En «Clonar», recuperar no devuelve lo borrado. */
    @Test fun cancelarYClonar() { val p = proyecto(playa(600, 450).pelota(300, 360, 20)); fun e() = capa(p).history.current
        en(Screen.PhotoProject(p.id)) { abre(); pon("editor-borrar-tamano", 0.05f); pinta(0.5f, 0.8f); val puerta = CompletableDeferred<Unit>(); val turno = CoroutineScope(Dispatchers.Default).launch { PhotoRenders.one { puerta.await() } }; Thread.sleep(200); toca("editor-borrar-ya"); toca("editor-borrar-cancelar"); dice("Cancelado"); onNodeWithTag("editor-borrar-ya").assertIsEnabled(); puerta.complete(Unit); runBlocking { turno.join() }; Thread.sleep(800); waitForIdle(); assertEquals(PhotoEdit(), e()); dice("Cancelado")
            toca("editor-borrar-ya"); borrado(); dice("Hecho"); val hecho = e(); toca("editor-listo"); toca("editor-grupo-clonar"); espera("editor-clonar-que"); assertTrue(!hay("editor-clonar-restore")); onNodeWithTag("editor-clonar-quitar").assertIsNotEnabled()
            fun dedo(x: Float, y: Float) { val s = onNodeWithTag("editor-clonar-dibujo").fetchSemanticsNode().size; onNodeWithTag("editor-clonar-dibujo").performTouchInput { down(Offset(s.width * x, s.height * y)); moveBy(Offset(6f, 0f)); up() }; waitForIdle() }
            dedo(0.2f, 0.2f); dedo(0.7f, 0.2f); assertEquals(2, e().clones.size); toca("editor-clonar-restore"); assertTrue("sigue borrado" in onNodeWithTag("editor-clonar-que").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString("") { it.text }); dedo(0.5f, 0.8f); assertEquals(hecho.clones.single(), e().clones.first()); pon("editor-clonar-tamano", 0.3f); dedo(0.7f, 0.2f); assertEquals(hecho.clones, e().clones); dedo(0.5f, 0.8f); assertEquals(hecho.clones, e().clones); espera("editor-clonar-paint"); dedo(0.7f, 0.3f); assertEquals(2, e().clones.size) } }

    /** Sin arrastrar: con los mandos. */
    @Test fun conMandos() { val p = proyecto(playa(600, 450).pelota(300, 360, 20)); en(Screen.PhotoProject(p.id)) { abre(); pon("editor-borrar-tamano", 0.05f); toca("editor-borrar-mandos"); pon("editor-borrar-y", 0.8f); toca("editor-borrar-aqui"); toca("editor-borrar-unmark"); toca("editor-borrar-aqui"); toca("editor-borrar-limpiar"); toca("editor-borrar-aqui"); toca("editor-borrar-ya"); borrado(); dice("Hecho") }
        val b = dibuja(p, capa(p).history.current); for (y in 0 until 450) for (x in 0 until 600) assertTrue(!rojo(b.getRGB(x, y))) }

    @Test fun capturas() { Assume.assumeTrue(System.getenv("SIN_CAPTURAS") == null)
        for ((w, alto, letra, tema) in listOf(listOf(320, 568, 1f, "emerald"), listOf(430, 932, 1f, "obsidian"), listOf(320, 568, 2f, "sage"), listOf(430, 932, 2f, "emerald"))) { val p = proyecto(playa(1200, 900).pelota(600, 690, 60).pelota(250, 300, 30))
            en(Screen.PhotoProject(p.id), w as Int, alto as Int, letra as Float, tema as String, 2f) { fun foto(n: String) { Thread.sleep(700); waitForIdle(); File(out, "${w}_${(letra * 100).toInt()}_$n.png").writeBytes(Image.makeFromBitmap(onAllNodes(isRoot())[0].captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
                abre(); pon("editor-borrar-tamano", 0.07f); pinta(0.5f, 0.765f); runCatching { onNodeWithTag("editor-borrar-que").performScrollTo() }; foto("1_marcado"); toca("editor-borrar-ya"); borrado(); runCatching { onNodeWithTag("editor-borrar-que").performScrollTo() }; foto("2_borrado"); onNodeWithTag("editor-borrar-limite").performScrollTo(); foto("3_final") } } }
}
