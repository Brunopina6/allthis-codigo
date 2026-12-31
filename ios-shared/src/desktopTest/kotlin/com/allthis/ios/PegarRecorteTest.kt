package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.*
import com.allthis.ios.ui.DesignImages
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Assume
import org.junit.Before
import org.junit.Test
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Fotomontaje, bloque M1: copiar un recorte y pegarlo en otro proyecto, sea de foto, de vídeo o de diseño. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class PegarRecorteTest {
    private val out = File(System.getenv("ALLTHIS_CAPTURAS_ALLEDIT")?.let { "$it/pegar" } ?: "build/capturas-pegar").apply { mkdirs() }
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-pegar").toFile().path); PhotoEngine.failWith = null; AppDisk.fakeSpace = null; VideoEngine.fake = VideoFicticio() ; mira { it.clip == null } }
    @After fun luego() { VideoEngine.fake = null; PhotoExporter.states.value.keys.forEach(PhotoExporter::forget) }

    // Un círculo rojo sobre verde: el recorte es el círculo.
    private fun foto() = BufferedImage(1000, 800, BufferedImage.TYPE_INT_RGB).also { val g = it.createGraphics(); g.color = Color(0x2E7D32); g.fillRect(0, 0, 1000, 800); g.color = Color(0xD02020); g.fillOval(300, 200, 400, 400); g.dispose() }
    private fun lisa(c: Int, w: Int = 1200, h: Int = 900) = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB).also { val g = it.createGraphics(); g.color = Color(c); g.fillRect(0, 0, w, h); g.dispose() }
    private val circulo = ZoneArea.of(250, 200) { x, y -> val a = (x + 0.5 - 125) / 50; val b = (y + 0.5 - 100) / 50; if (a * a + b * b <= 1) 1f else 0f }!!
    private fun archivo(im: BufferedImage) = File(AppDisk.temp(), "f-${System.nanoTime()}.png").also { it.parentFile.mkdirs(); ImageIO.write(im, "png", it) }.path.replace('\\', '/')
    private fun mira(b: (CutClip.State) -> Boolean) { CutClip.look(); hasta { b(CutClip.state.value) } }
    private fun hasta(b: () -> Boolean) { val fin = System.currentTimeMillis() + 15_000; while (!b()) { assertTrue(System.currentTimeMillis() < fin, "no ha llegado"); Thread.sleep(20) } }

    private fun origen(): Pair<DesignProject, DesignItem> { val d = DesignProjects.create("Origen", 1080, 1080, 1000).getOrThrow(); val img = DesignProjects.addImage(d.id, archivo(foto())).getOrThrow(); val f = PhotoCuts.write(DesignProjects.dir(d.id), circulo)!!
        val i = Designs.image(d.page, img.file, img.width, img.height).copy(id = 1, group = 3, rotation = 20f, edge = 0.05f, mirror = true, shadow = DesignShadow()).cutTo(f, CutBox.of(circulo)!!); return d.copy(history = d.history.push(d.page.copy(items = listOf(i)))).also { DesignProjects.save(it).getOrThrow() } to i }
    private fun copia(): Pair<DesignProject, CutClip.Clip> { val (d, i) = origen(); CutClip.copy(DesignProjects.dir(d.id), i); hasta { CutClip.state.value.let { it.copying == null && it.clip?.item?.cut == i.cut } }; return d to CutClip.state.value.clip!! }
    private fun foto1() = PhotoProjects.create(archivo(lisa(0x3355AA)), "Mar", 1000).getOrThrow()
    private fun enFoto(id: String) = PhotoProjects.load(id).also { assertNull(it.problem) }.project!!.history

    /** El aspecto es el mismo, a otro tamaño y en el centro. */
    private fun igual(c: DesignItem, i: DesignItem, w: Int, h: Int) {
        assertEquals(c.cut, i.cut); assertEquals(listOf(c.rotation, c.edge, c.mirror, c.shadow, c.zoom, c.panX, c.panY), listOf(i.rotation, i.edge, i.mirror, i.shadow, i.zoom, i.panX, i.panY)); assertEquals(c.w / c.h, i.w / i.h, 0.001f)
        assertEquals(w / 2f, i.x); assertEquals(h / 2f, i.y); val (a, b) = i.halfBounds(); assertTrue(a * 2 <= w * 0.701f && b * 2 <= h * 0.701f && (a * 2 > w * 0.69f || b * 2 > h * 0.69f)); assertTrue(!i.locked && i.group == 0)
    }

    @Test fun seLlevaAUnaFotoAUnVideoYAOtroDiseno() { val (d, c) = copia()
        // El proyecto de donde salió ya no hace falta.
        assertTrue(DesignProjects.delete(d.id)); val ui = kotlinx.coroutines.Dispatchers.Default
        val p = foto1(); PhotoBacks.paste(p.id, c, ui); hasta { PhotoBacks.state.value.adding == null }; assertNull(PhotoBacks.state.value.messages[p.id]); val h = enFoto(p.id); val hoja = h.current.layers!!; val i = hoja.items.single(); igual(c.item, i, hoja.width, hoja.height); assertNull(h.undo().current.layers)
        assertEquals(circulo, PhotoCuts.read(PhotoProjects.path(p.id, i.cut!!))); assertNotNull(DesignImages.load(p.id, i.image!!, 400)); assertTrue(i.file!!.startsWith(ZonePhoto.PREFIX))
        val v = VideoProjects.create(listOf(VideoFicticio.archivo(4.0)), "Viaje", 1_000).first.getOrThrow(); PhotoBacks.paste(v.id, c, ui, OverPlace(DesignSpot(null, null, paste = c.item), VideoTime.SECOND)); hasta { PhotoBacks.state.value.adding == null }; assertNull(PhotoBacks.state.value.messages[v.id])
        val l = VideoProjects.load(v.id).project!!.edit.layers!!; val j = l.page.items.single(); igual(c.item, j, l.page.width, l.page.height); assertEquals(circulo, PhotoCuts.read(VideoProjects.dir(v.id) + "/" + j.cut)); assertNotNull(DesignImages.load(v.id, j.image!!, 400))
        val o = DesignProjects.create("Otro", 1080, 1920, 2000).getOrThrow(); repeat(2) { DesignShelf.paste(o.id, c, o.page.pid, ui); hasta { DesignShelf.state.value.adding == null } }; assertNull(DesignShelf.state.value.messages[o.id])
        val q = DesignProjects.load(o.id).project!!.page.items; assertEquals(2, q.size); igual(c.item, q[0], 1080, 1920); assertNotEquals(q[0].file, q[1].file); assertEquals(1, File(DesignProjects.dir(o.id)).list()!!.count { it.startsWith("corte-") })
        val m = DesignImages.load(o.id, q[0].image!!, 1000)!!.toPixelMap(); assertEquals(1f, m[m.width / 2, m.height / 2].alpha, 0.01f); assertEquals(0f, m[5, 5].alpha, 0.01f); assertTrue(m[m.width / 2, m.height / 2].red > 0.7f)
    }

    @Test fun loRecienPegadoNoSeLimpia() { val (_, c) = copia(); val p = foto1(); val f = PhotoRendersDePaso { PhotoProjects.addCut(p.id, c) }.getOrThrow(); PhotoProjects.dropUnused(p.id, p.history); assertTrue(File(PhotoProjects.path(p.id, c.item.cut!!)).exists()); assertEquals(1000 to 800, f.w to f.h) }
    private fun <T> PhotoRendersDePaso(b: () -> T): T = runBlocking { PhotoRenders.one { b() } }

    @Test fun seGuardaUnDiaYLoDanadoNoSeOfrece() { val (_, c) = copia(); val json = File(CutClip.dir(), "recorte.json"); val bien = json.readText(); val foto = File(CutClip.dir(), c.item.file!!)
        mira { it.clip == c }; assertEquals(3, File(CutClip.dir()).list()!!.size)
        // Otro recorte ocupa su sitio y no deja restos.
        val (_, otro) = copia(); assertNotEquals(c, otro); assertEquals(setOf("recorte.json", otro.item.file, otro.item.cut), File(CutClip.dir()).list()!!.toSet()); assertTrue(!foto.exists())
        // Pegar el de antes, que ya no está, lo dice y no deja nada.
        val p = foto1(); PhotoBacks.paste(p.id, c, kotlinx.coroutines.Dispatchers.Default); hasta { PhotoBacks.state.value.adding == null }; assertTrue("ya no está copiado" in PhotoBacks.state.value.messages[p.id]!!); assertNull(enFoto(p.id).current.layers); assertTrue(File(PhotoProjects.path(p.id, "")).list()!!.none { it.startsWith("corte-") })
        val ahora = json.readText()
        json.writeText(ahora.replace("\"at\":${otro.at}", "\"at\":${otro.at - CutClip.KEEP - 1000}")); mira { it.clip == null }; hasta { File(CutClip.dir()).list().orEmpty().isEmpty() }
        for (mal in listOf("", "{}", bien, ahora.replace(otro.item.file!!, "../x.png"))) { json.parentFile.mkdirs(); json.writeText(mal); mira { it.clip == null } }
    }

    /** Con el iPhone bloqueado el archivo está pero no se lee: no es que no haya nada. */
    @Test fun siAhoraNoSeLeeNoSePierde() { val (_, c) = copia(); val antes = File(CutClip.dir()).list()!!.toSet(); val lecturas = java.util.concurrent.atomic.AtomicInteger()
        AppDisk.onReadText = { if (it.endsWith("recorte.json")) { lecturas.incrementAndGet(); throw java.io.IOException("bloqueado") } }; try { CutClip.look(); hasta { lecturas.get() > 0 }; runBlocking { PhotoRenders.one { } } } finally { AppDisk.onReadText = null }
        assertEquals(c, CutClip.state.value.clip); assertEquals(antes, File(CutClip.dir()).list()!!.toSet())
        // Lo que dejó una copia cortada a medias se va, y lo copiado sigue.
        File(CutClip.dir(), "foto-1-1.jpg").writeText("x"); CutClip.look(); hasta { File(CutClip.dir()).list()!!.toSet() == antes }; assertEquals(c, CutClip.state.value.clip) }

    @Test fun soloDiceCopiadoSiEsIgual() { val (_, c) = copia(); val i = c.item.copy(id = 4, file = "img-1.png", group = 2, x = 5f); assertTrue(CutClip.same(c, i) && CutClip.same(c, Designs.scaled(i, 0.5f))); assertTrue(!CutClip.same(c, i.copy(edge = 0.1f)) && !CutClip.same(c, i.copy(rotation = 3f)) && !CutClip.same(c, i.copy(cut = "corte-1.txt")) && !CutClip.same(null, i)) }

    /** Al abrir AllThis, aunque no se vaya a ningún editor. */
    @Test fun loDeOtroDiaSeQuitaAlAbrir() { val (_, c) = copia(); val f = File(CutClip.dir(), "recorte.json"); f.writeText(f.readText().replace("\"at\":${c.at}", "\"at\":${c.at - CutClip.KEEP - 1000}")); en(Screen.Home) { waitUntil(timeoutMillis = 15_000) { File(CutClip.dir()).list().orEmpty().isEmpty() } }; hasta { CutClip.state.value.clip == null } }

    @Test fun siNoSePuedeSigueElDeAntes() { val (_, c) = copia(); val (d, i) = origen(); File(DesignProjects.path(d.id, i.file!!)).delete(); CutClip.copy(DesignProjects.dir(d.id), i); hasta { CutClip.state.value.problem?.first == i.cut }; assertNull(CutClip.state.value.copying); mira { it.clip == c }; assertEquals(3, File(CutClip.dir()).list()!!.size)
        // Una que allí no cabría abierta entera.
        val o = DesignProjects.create("Otro", 500, 500, 2000).getOrThrow(); val grande = c.copy(item = c.item.copy(fileW = 5000, fileH = 5000)); assertTrue("demasiado grande" in DesignProjects.addCut(o.id, grande).exceptionOrNull()!!.message!!); assertTrue(DesignProjects.addCut("d9-9", c).isFailure); assertTrue(!File(DesignProjects.dir("d9-9")).exists()) }

    // ---- la pantalla

    private fun en(s: Screen, w: Int = 390, alto: Int = 844, letra: Float = 1f, tema: String = "emerald", px: Float = 1f, block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) {
        val store = Store().apply { update { it.copy(themeKey = tema, animationsOn = false) } }; setContent { EnHiloInterfaz { AllThisIosApp(store, s) } }; waitForIdle(); block() }
    private fun SkikoComposeUiTest.hay(t: String) = onAllNodesWithTag(t).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.espera(t: String) = waitUntil(timeoutMillis = 15_000) { hay(t) }
    private fun SkikoComposeUiTest.toca(t: String) { val n = onNodeWithTag(t); runCatching { n.performScrollTo() }; n.performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.elige() { espera("diseno-lienzo"); val s = onNodeWithTag("diseno-lienzo").fetchSemanticsNode().size; onNodeWithTag("diseno-lienzo").performTouchInput { click(Offset(s.width / 2f, s.height / 2f)) }; waitForIdle(); espera("diseno-elegido") }
    private fun SkikoComposeUiTest.captura(n: String) { Thread.sleep(250); waitForIdle(); File(out, "$n.png").writeBytes(Image.makeFromBitmap(onAllNodes(isRoot())[0].captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }

    @Test fun deUnDisenoAUnaFotoYVuelta() { val (d, i) = origen(); val p = foto1()
        en(Screen.PhotoProject(p.id)) { espera("editor-vista"); irACapas(); toca("editor-anadir"); assertTrue(hay("editor-anadir-photo") && !hay("editor-anadir-paste"), "sin nada copiado no se ofrece") }
        en(Screen.Design(d.id)) { espera("diseno-lienzo"); assertTrue(!hay("diseno-pegar-recorte")); elige(); toca("diseno-h-cut"); assertTrue(!hay("diseno-recorte-copiado")); toca("diseno-recorte-copiar"); espera("diseno-recorte-copiado"); onNodeWithTag("diseno-recorte-copiado").assertTextContains("Pegar recorte", substring = true); assertEquals(d, DesignProjects.load(d.id).project, "copiar no cambia el diseño") }
        en(Screen.PhotoProject(p.id)) { espera("editor-vista"); irACapas(); toca("editor-anadir"); espera("editor-anadir-paste"); toca("editor-anadir-paste"); waitUntil(timeoutMillis = 15_000) { enFoto(p.id).current.layers != null }; enFoto(p.id).current.layers!!.let { igual(i, it.items.single(), it.width, it.height) }; assertTrue(!hay("editor-fondo-error"))
            // Queda elegido, y desde aquí se puede corregir.
            espera("diseno-h-cut"); toca("diseno-h-cut"); assertTrue(hay("diseno-recorte-quitar")); toca("editor-deshacer"); assertNull(enFoto(p.id).current.layers) }
        val o = DesignProjects.create("Otro", 1080, 1350, 2000).getOrThrow()
        en(Screen.Design(o.id)) { espera("diseno-lienzo"); espera("diseno-pegar-recorte"); toca("diseno-pegar-recorte"); espera("diseno-elegido"); igual(i, DesignProjects.load(o.id).project!!.page.items.single(), 1080, 1350); toca("diseno-deshacer"); assertTrue(DesignProjects.load(o.id).project!!.page.items.isEmpty()) }
    }

    @Test fun enElEditorDeVideo() { val (_, c) = copia(); val v = VideoProjects.create(listOf(VideoFicticio.archivo(4.0)), "Viaje", 1_000).first.getOrThrow()
        en(Screen.VideoProject(v.id)) { espera("editor-grupo-encima"); toca("editor-grupo-encima"); espera("editor-grupo-pegar-recorte"); assertTrue(onAllNodesWithContentDescription("Pegar el recorte copiado", substring = true).fetchSemanticsNodes().isNotEmpty()); toca("editor-grupo-pegar-recorte"); waitUntil(timeoutMillis = 15_000) { VideoProjects.load(v.id).project!!.edit.layers != null }; val l = VideoProjects.load(v.id).project!!.edit.layers!!.page; igual(c.item, l.items.single(), l.width, l.height) } }

    @Test fun capturas() { Assume.assumeTrue(System.getenv("SIN_CAPTURAS") == null)
        for ((w, alto, letra, tema) in listOf(listOf(320, 568, 1f, "emerald"), listOf(430, 932, 1f, "obsidian"), listOf(320, 568, 2f, "sage"), listOf(430, 932, 2f, "emerald"))) { val n = "${w}_${((letra as Float) * 100).toInt()}"; val (d, _) = origen(); val p = foto1()
            en(Screen.Design(d.id), w as Int, alto as Int, letra, tema as String, 2f) { elige(); toca("diseno-h-cut"); toca("diseno-recorte-copiar"); espera("diseno-recorte-copiado"); onNodeWithTag("diseno-recorte-copiado").performScrollTo(); captura("${n}_1_copiar") }
            en(Screen.PhotoProject(p.id), w, alto, letra, tema, 2f) { espera("editor-vista"); irACapas(); toca("editor-anadir"); espera("editor-anadir-paste"); captura("${n}_2_anadir"); toca("editor-anadir-paste"); waitUntil(timeoutMillis = 15_000) { enFoto(p.id).current.layers != null }; captura("${n}_3_pegado") }
            val o = DesignProjects.create("Otro", 1080, 1350, 2000).getOrThrow(); en(Screen.Design(o.id), w, alto, letra, tema, 2f) { espera("diseno-pegar-recorte"); onNodeWithTag("diseno-pegar-recorte").performScrollTo(); captura("${n}_4_diseno") } } }
}
