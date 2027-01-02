package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.*
import com.allthis.ios.ui.LayerInk
import com.allthis.ios.ui.eraseFrom
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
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
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Fotomontaje: clonar y borrar en una foto puesta encima, en un diseño, en otra foto y en un vídeo. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class RetocarTest {
    private val out = File(System.getenv("ALLTHIS_CAPTURAS_ALLEDIT")?.let { "$it/retocar" } ?: "build/capturas-retocar").apply { mkdirs() }
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-retocar").toFile().path); PhotoEngine.failWith = null; AppDisk.fakeSpace = null; VideoEngine.fake = VideoFicticio() }
    @After fun luego() { PhotoEngine.failWith = null; VideoEngine.fake = null; PhotoExporter.states.value.keys.forEach(PhotoExporter::forget) }

    /** Una playa inventada con una pelota roja en medio de la arena. */
    private fun playa(w: Int = 800, h: Int = 600, tipo: Int = BufferedImage.TYPE_INT_RGB) = BufferedImage(w, h, tipo).also { val al = java.util.Random(3); for (y in 0 until h) for (x in 0 until w) { val v = y / h.toFloat(); val n = al.nextInt(17) - 8
        it.setRGB(x, y, if (v < 0.45f) Color(100 + (v * 200).toInt(), 160 + (v * 120).toInt(), 225).rgb else Color(215 + n, 190 + n, 140 + n).rgb) }
        val g = it.createGraphics(); g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON); g.color = Color(0xD02020); val r = h / 16; g.fillOval(w / 2 - r, h * 3 / 4 - r, r * 2, r * 2); g.dispose() }
    private fun archivo(im: BufferedImage, ext: String = "png") = File(AppDisk.temp(), "f-${System.nanoTime()}.$ext").also { it.parentFile.mkdirs(); ImageIO.write(im, ext, it) }.path.replace('\\', '/')
    private fun rojos(f: String) = ImageIO.read(File(f)).let { b -> (0 until b.height).sumOf { y -> (0 until b.width).count { x -> val c = b.getRGB(x, y); (c shr 16 and 255) > 170 && (c shr 8 and 255) < 90 && (c and 255) < 90 } } }
    private val pelota = listOf(ZoneStroke(ZoneStroke.at(0.5f, 0.75f), 0.07f, 0f))

    private fun diseno(im: BufferedImage = playa(), ext: String = "png"): DesignProject { val d = DesignProjects.create("Montaje", 1080, 1080, 1000).getOrThrow(); val img = DesignProjects.addImage(d.id, archivo(im, ext)).getOrThrow()
        return d.copy(history = DesignHistory(listOf(d.page.copy(background = 0xFFFFFFFF, items = listOf(Designs.image(d.page, img.file, img.width, img.height).copy(id = 1)))))).also { DesignProjects.save(it).getOrThrow() } }
    private fun foto(): PhotoProject { val p = PhotoProjects.create(archivo(BufferedImage(1200, 900, BufferedImage.TYPE_INT_RGB).also { val g = it.createGraphics(); g.color = Color(0x3D4E8A); g.fillRect(0, 0, 1200, 900); g.dispose() }), "Tarde", 1000).getOrThrow()
        val b = PhotoProjects.bringBack(p.id, archivo(playa())).getOrThrow(); val hoja = PhotoLayers.page(1200, 900); return p.copy(history = p.history.push(PhotoEdit(layers = hoja.copy(items = listOf(Designs.image(hoja, b.file, b.w, b.h).copy(id = 1)))))).also { PhotoProjects.save(it).getOrThrow() } }
    private fun video(): VideoProject { val v = VideoProjects.create(listOf(VideoFicticio.archivo(4.0)), "Viaje", 1_000).first.getOrThrow(); val b = PhotoProjects.bringTo(VideoProjects.dir(v.id), archivo(playa()), DesignProjects.MAX_ALPHA_PIXELS).getOrThrow(); val c = v.edit.sheet(VideoPlan.of(v.edit, v.sources)!!)
        return v.copy(history = v.history.push(v.edit.paged(c.copy(items = listOf(Designs.image(c, b.file, b.w, b.h).copy(id = 1))), 0))).also { VideoProjects.save(it).getOrThrow() } }
    private fun disco(id: String) = DesignProjects.load(id).also { assertNull(it.problem) }.project!!

    /** La foto [i] de la carpeta [dir], sin la pelota: lo mismo que hace la pantalla. */
    private fun retoca(dir: String, i: DesignItem): DesignItem { val p = PhotoMends.project("x", dir, i); val f = runBlocking { eraseFrom(p, PhotoEdit(), pelota) }.getOrThrow().put(p)!!; val plan = PhotoMends.planName(); val sale = PhotoMends.copyName(i.photoFile!!)
        assertNull(PhotoMends.bake(p, listOf(PhotoClone(0f, 0f, pelota, patch = f)), plan, sale)); return i.mended(sale, ItemMend(i.photoFile!!, plan, listOf(f.file))) }
    private fun retocado(d: DesignProject) = d.copy(history = d.history.push(d.page.edit(1) { retoca(DesignProjects.dir(d.id), it) })).also { DesignProjects.save(it).getOrThrow() }

    // ---- los archivos

    @Test fun laOriginalNoCambiaYTodoVaConElDiseno() {
        for (ext in listOf("png", "jpg")) { val d = diseno(ext = ext); val dir = DesignProjects.dir(d.id); val a = d.page.item(1)!!; val antes = File(dir, a.file!!).readBytes(); val r = retocado(d); val i = disco(d.id).page.item(1)!!
            assertEquals(r.page.item(1), i); assertTrue(i.fresh && i.mend!!.safe); assertEquals(a.file, i.photoFile); assertNotEquals(a.file, i.file); assertTrue(antes.contentEquals(File(dir, a.file!!).readBytes())); assertEquals(a, i.mended(a.file!!, null), "no cambia nada más")
            assertTrue(rojos("$dir/${a.file}") > 1000); assertEquals(0, rojos("$dir/${i.file}")); assertEquals(800 to 600, PhotoEngine.size("$dir/${i.file}"))
            assertEquals(listOf(a), disco(d.id).history.undo().pages[0].items); assertEquals(1, PhotoMends.read(dir, i)!!.size)
            // Una copia lleva también la original y lo pintado, y sobrevive a que se borre el primero.
            val c = DesignProjects.duplicate(disco(d.id)).getOrThrow(); assertTrue(DesignProjects.delete(d.id)); val cd = DesignProjects.dir(c.id); val j = disco(c.id).page.item(1)!!; assertEquals(i, j); assertTrue(j.files.all { File(cd, it).exists() } && j.files.size == 4); assertNotNull(PhotoMends.read(cd, j)); assertTrue(antes.contentEquals(File(cd, j.photoFile!!).readBytes())) }
    }

    /** Un `.alledit` los lleva enteros; si falta algo o está cambiado, no se abre. */
    @Test fun enUnArchivoQueSeLleva() {
        fun hecho(k: ProjectFile.Pack) = File(ProjectFile.make(k).getOrThrow().path).copyTo(File.createTempFile("llevar", ".alledit").apply { deleteOnExit() }, true)
        fun abre(f: File) = ProjectFile.open(f.path.replace('\\', '/'))
        val d = retocado(diseno()); val i = d.page.item(1)!!; val n = disco(abre(hecho(DesignProjects.pack(d))).getOrThrow().id); assertEquals(i, n.page.item(1)); assertEquals(PhotoMends.read(DesignProjects.dir(d.id), i), PhotoMends.read(DesignProjects.dir(n.id), i)); assertNotNull(PhotoMends.read(DesignProjects.dir(n.id), i))
        val p = foto(); val dir = PhotoProjects.dir(p.id); val capas = p.history.current.layers!!; val q = p.copy(history = p.history.push(PhotoEdit(layers = capas.copy(items = listOf(retoca(dir, capas.items[0])))))); PhotoProjects.save(q).getOrThrow(); assertEquals(5, q.needs)
        val m = PhotoProjects.load(abre(hecho(PhotoProjects.pack(q))).getOrThrow().id).project!!; val j = m.history.current.layers!!.items.single(); assertEquals(q.history.current.layers!!.items.single(), j); assertNotNull(PhotoMends.read(PhotoProjects.dir(m.id), j))
        val copia = PhotoProjects.duplicate(q).getOrThrow(); assertTrue(j.files.all { File(PhotoProjects.dir(copia.id), it).exists() })
        // Lo pintado, estropeado o de otra foto.
        val plan = File(DesignProjects.dir(d.id), i.mend!!.plan); val bien = plan.readText(); for (mal in listOf("{", bien.replace("\"w\":800", "\"w\":801"), bien.replace(i.mend!!.patches[0], "foto-9-9.png"))) { assertNotEquals(bien, mal); plan.writeText(mal); assertNull(PhotoMends.read(DesignProjects.dir(d.id), i)); assertTrue(ProjectFile.make(DesignProjects.pack(d)).isFailure) }
    }

    /** Limpiar no quita nada de lo que usa algún paso ni lo de ahora mismo; lo que sobra de otro día, sí. */
    @Test fun limpiarNoQuitaLaOriginal() {
        val p = foto(); val dir = PhotoProjects.dir(p.id); val capas = p.history.current.layers!!; val i = retoca(dir, capas.items[0]); val q = p.copy(history = EditHistory(listOf(PhotoEdit(layers = capas.copy(items = listOf(i)))))); PhotoProjects.save(q).getOrThrow()
        File(dir, "retoque-1.txt").writeText("x"); PhotoMends.using("retoque-2.txt"); File(dir, "retoque-2.txt").writeText("x"); PhotoProjects.dropUnused(p.id, q.history); assertTrue(i.files.all { File(dir, it).exists() }, "${File(dir).list()!!.toList()}"); assertTrue(!File(dir, "retoque-1.txt").exists() && File(dir, "retoque-2.txt").exists())
        val v = video(); val vd = VideoProjects.dir(v.id); val hoja = v.edit.layers!!.page; val j = retoca(vd, hoja.items[0]); val w = v.copy(history = VideoHistory(listOf(v.edit.paged(hoja.copy(items = listOf(j)), 0)))); VideoProjects.save(w).getOrThrow(); File(vd, "retoque-1.txt").writeText("x"); VideoProjects.tidy(w)
        assertTrue(j.files.all { File(vd, it).exists() }); assertTrue(!File(vd, "retoque-1.txt").exists()); assertEquals(j, VideoProjects.load(v.id).project!!.edit.layers!!.page.items.single()); val otro = VideoProjects.duplicate(w).getOrThrow(); assertTrue(j.files.all { File(VideoProjects.dir(otro.id), it).exists() })
    }

    @Test fun nadaDeFueraYOtraFotoSinRetoques() {
        val m = ItemMend("img-1.png", "retoque-1.txt", listOf("foto-1-1.png")); assertEquals(ZonePhoto("foto-1-1.png", 1, 1).safe, m.safe); for (mal in listOf(m.copy(file = "../a.png"), m.copy(plan = "../retoque-1.txt"), m.copy(plan = "proyecto.json"), m.copy(patches = listOf("../x.png")))) assertTrue(!mal.safe)
        val i = DesignItem(1, DesignKind.IMAGE, 9f, 9f, 9f, 9f, file = "img-2.png", fileW = 5, fileH = 5, mend = m); assertNull(i.with(DesignImage("img-3.png", 9, 9)).mend); assertNull(Designs.sane(i.copy(file = null)).mend); assertNull(Designs.paste(DesignPage(99, 99), i, DesignImage("img-3.png", 5, 5)).mend)
        // El historial lo cuenta por su nombre, no como otra foto.
        val d = retocado(diseno()); val h = d.history.push(d.page.edit(1) { it.mended(it.mend!!.file, null) }); val pasos = h.past(d.page.pid).of(1).map { it.what }; assertEquals(listOf("Sin retoques", "Retoques", "Lo más antiguo guardado"), pasos)
    }

    /** El mismo recorte sobre la foto retocada ya no es lo que se copió. Lo copiado y lo guardado se llevan la foto como se ve. */
    @Test fun loCopiadoEsLoQueSeVe() { val i = DesignItem(1, DesignKind.IMAGE, 9f, 9f, 9f, 9f, file = "img-1.png", fileW = 5, fileH = 5, cut = "corte-1.txt"); val r = i.mended("img-2.png", ItemMend("img-1.png", "retoque-1.txt"))
        assertTrue(CutClip.same(CutClip.Clip(i, 1), i) && !CutClip.same(CutClip.Clip(i, 1), r)); val c = CutClip.Clip(r.copy(mend = null), 1, plan = "retoque-1.txt"); assertTrue(CutClip.same(c, r) && !CutClip.same(c, i)) }

    @Test fun alAbrirUnDisenoSeQuitaLoQueQuedoAMedias() { val d = retocado(diseno()); val dir = DesignProjects.dir(d.id); for (f in listOf("retoque-9.txt", "${ZonePhoto.PREFIX}9-9.png", "img-9-9.png")) File(dir, f).writeText("x"); DesignProjects.dropMends(disco(d.id))
        assertTrue(!File(dir, "retoque-9.txt").exists() && !File(dir, "${ZonePhoto.PREFIX}9-9.png").exists() && File(dir, "img-9-9.png").exists()); assertTrue(d.page.item(1)!!.files.all { File(dir, it).exists() }) }

    // ---- la pantalla

    private var letras: FontFamily.Resolver? = null
    private fun en(s: Screen, w: Int = 390, alto: Int = 844, letra: Float = 1f, tema: String = "emerald", px: Float = 1f, block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) {
        val store = Store().apply { update { it.copy(themeKey = tema, animationsOn = false) } }; setContent { letras = LocalFontFamilyResolver.current; EnHiloInterfaz { AllThisIosApp(store, s) } }; waitForIdle(); block() }
    private fun SkikoComposeUiTest.hay(t: String) = onAllNodesWithTag(t).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.espera(t: String) = waitUntil(timeoutMillis = 15_000) { hay(t) }
    private fun SkikoComposeUiTest.nada(t: String) = waitUntil(timeoutMillis = 15_000) { !hay(t) }
    private fun SkikoComposeUiTest.toca(t: String) { val n = onNodeWithTag(t); runCatching { n.performScrollTo() }; n.performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.puede(t: String) = runCatching { onNodeWithTag(t).assertIsEnabled() }.isSuccess
    private fun SkikoComposeUiTest.texto(t: String) = onNodeWithTag(t).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString("") { it.text }
    private fun SkikoComposeUiTest.pon(t: String, v: Float) { onNodeWithTag(t).performSemanticsAction(SemanticsActions.SetProgress) { it(v) }; waitForIdle() }
    private fun SkikoComposeUiTest.elige() { espera("diseno-lienzo"); val s = onNodeWithTag("diseno-lienzo").fetchSemanticsNode().size; onNodeWithTag("diseno-lienzo").performTouchInput { click(Offset(s.width / 2f, s.height / 2f)) }; waitForIdle(); espera("diseno-elegido") }
    private fun SkikoComposeUiTest.abre() { toca("diseno-h-content"); toca("diseno-retocar"); espera("retoque"); espera("retoque-vista") }
    private fun SkikoComposeUiTest.pinta(tag: String, x: Float, y: Float) { val s = onNodeWithTag(tag).fetchSemanticsNode().size; onNodeWithTag(tag).performTouchInput { down(Offset(s.width * (x - 0.03f), s.height * y)); moveTo(Offset(s.width * x, s.height * y)); moveTo(Offset(s.width * (x + 0.03f), s.height * y)); up() }; waitForIdle() }
    private fun SkikoComposeUiTest.borra() { pon("editor-borrar-tamano", 0.06f); pinta("editor-borrar-dibujo", 0.5f, 0.75f); toca("editor-borrar-ya"); waitUntil(timeoutMillis = 30_000) { runCatching { "Hecho" in texto("editor-borrar-que") }.getOrDefault(false) } }
    private fun SkikoComposeUiTest.usa() { waitUntil(timeoutMillis = 15_000) { puede("retoque-usar") }; toca("retoque-usar"); nada("retoque") }
    /** Se deja mientras se guarda: no queda nada, aunque el dibujo acabe después. */
    @Test fun dejarloMientrasSeGuarda() { val d = diseno(); val dir = File(DesignProjects.dir(d.id)); val habia = dir.list()!!.toSet(); en(Screen.Design(d.id)) { elige(); abre(); borra(); waitUntil(timeoutMillis = 15_000) { puede("retoque-usar") }
        val puerta = CompletableDeferred<Unit>(); val dentro = CompletableDeferred<Unit>(); val turno = CoroutineScope(Dispatchers.Default).launch { PhotoRenders.one { dentro.complete(Unit); puerta.await() } }
        try { runBlocking { dentro.await() }; toca("retoque-usar"); assertTrue(!puede("retoque-usar")); atras(this); assertTrue(puede("retoque-usar")); atras(this); toca("retoque-salir") } finally { puerta.complete(Unit); runBlocking { turno.join() } }
        espera("diseno-lienzo"); runBlocking { PhotoRenders.one { } }; assertEquals(d, disco(d.id)); assertEquals(habia, dir.list()!!.toSet()) } }
    private fun atras(t: SkikoComposeUiTest) { t.onNodeWithContentDescription("Volver", substring = true).performClick(); t.waitForIdle() }

    @Test fun borrarClonarCorregirYQuitar() { val d = diseno(); val dir = DesignProjects.dir(d.id); val a = d.page.item(1)!!; en(Screen.Design(d.id)) {
        elige(); assertTrue(!hay("diseno-retoques-quitar")); abre(); assertTrue(!puede("retoque-usar") && !puede("retoque-deshacer")); borra(); assertEquals(d, disco(d.id), "hasta usarlo no cambia nada"); usa()
        val i = disco(d.id).page.item(1)!!; assertEquals(a, i.mended(a.file!!, null)); assertEquals(0, rojos("$dir/${i.file}")); assertEquals(d.pages, disco(d.id).history.undo().pages); assertTrue("Ves una copia" in texto("diseno-retocar-que"))
        // Corregirlos parte de lo que había: se clona otra cosa y lo borrado sigue.
        abre(); assertTrue(!puede("retoque-usar")); toca("retoque-clone"); assertTrue("esta misma foto" in texto("editor-clonar-limite")); val s = onNodeWithTag("editor-clonar-dibujo").fetchSemanticsNode().size; onNodeWithTag("editor-clonar-dibujo").performTouchInput { click(Offset(s.width * 0.2f, s.height * 0.2f)) }; waitForIdle(); pinta("editor-clonar-dibujo", 0.8f, 0.8f); usa()
        val j = disco(d.id).page.item(1)!!; assertEquals(a.file, j.photoFile); assertEquals(2, PhotoMends.read(dir, j)!!.size); assertEquals(i.mend!!.patches, j.mend!!.patches); assertEquals(0, rojos("$dir/${j.file}")); ImageIO.read(File(dir, j.file!!)).getRGB(640, 480).let { c -> assertTrue((c and 255) > 190, Integer.toHexString(c)) }
        // Deshacer encuentra la copia de antes; quitarlos vuelve a la original.
        toca("diseno-deshacer"); assertEquals(i, disco(d.id).page.item(1)); assertTrue(i.files.all { File(dir, it).exists() }); toca("diseno-h-content"); toca("diseno-retoques-quitar"); assertEquals(a, disco(d.id).page.item(1)); assertTrue(!hay("diseno-retoques-quitar")); assertTrue(rojos("$dir/${a.file}") > 1000) } }

    @Test fun salirSinUsarNoDejaNada() { val d = diseno(); val dir = File(DesignProjects.dir(d.id)); val habia = dir.list()!!.toSet(); en(Screen.Design(d.id)) { elige(); abre(); atras(this); espera("diseno-lienzo")
        abre(); borra(); toca("retoque-deshacer"); assertTrue(!puede("retoque-usar")); toca("retoque-rehacer"); assertTrue(puede("retoque-usar")); toca("retoque-original"); assertTrue(hay("retoque-viendo") && !hay("editor-borrar-ya")); toca("retoque-original")
        pinta("editor-borrar-dibujo", 0.2f, 0.8f); assertTrue(hay("retoque-marcado")); atras(this); toca("retoque-seguir"); assertTrue(hay("retoque")); atras(this); toca("retoque-salir"); espera("diseno-lienzo"); assertEquals(d, disco(d.id)); assertEquals(habia, dir.list()!!.toSet()) } }

    /** Con una foto con transparencia se dice y no se toca; sin sitio, se puede reintentar. */
    @Test fun loQueNoSePuede() { val t = playa(tipo = BufferedImage.TYPE_INT_ARGB).also { for (y in 0 until 40) for (x in 0 until 40) it.setRGB(x, y, 0) }; val e = diseno(t); en(Screen.Design(e.id)) { elige(); toca("diseno-h-content"); toca("diseno-retocar"); espera("retoque-error"); assertTrue("transparentes" in texto("retoque-error")); assertTrue(!puede("retoque-usar") && !hay("editor-borrar-ya") && !hay("retoque-cargando")); atras(this); espera("diseno-lienzo") }
        val d = diseno(); en(Screen.Design(d.id)) { elige(); abre(); borra(); waitForIdle(); waitUntil(timeoutMillis = 15_000) { puede("retoque-usar") }; PhotoEngine.failWith = "No hay sitio"; toca("retoque-usar"); espera("retoque-nota"); assertTrue(hay("retoque")); assertEquals(d, disco(d.id)); PhotoEngine.failWith = null; usa(); assertNotNull(disco(d.id).page.item(1)!!.mend) }
        assertTrue(File(DesignProjects.dir(d.id)).list()!!.count { it.startsWith("retoque-") } == 1) }

    @Test fun trasUnBloqueoSigueLoHecho() { val d = diseno(); val store = Store().apply { update { it.copy(themeKey = "emerald", animationsOn = false, lockOn = true, lockAfterSeconds = 0) } }; Biometrics.available = "Face ID"; Biometrics.succeed = true
        try { runSkikoComposeUiTest(Size(390f, 844f), Density(1f)) { setContent { EnHiloInterfaz { AllThisIosApp(store, Screen.Design(d.id)) } }; waitForIdle(); elige(); abre(); borra(); Biometrics.succeed = false; Biometrics.background!!.invoke(); waitForIdle(); assertTrue(!hay("retoque")); Biometrics.succeed = true; Biometrics.foreground!!.invoke(); waitForIdle()
            espera("retoque-vista"); assertTrue(puede("retoque-deshacer")); usa(); val i = disco(d.id).page.item(1)!!; assertEquals(0, rojos(DesignProjects.path(d.id, i.file!!))) } } finally { Biometrics.available = null; NodeLock.lockAll() } }

    /** Lo mismo encima de una foto y de un vídeo; en la foto exportada ya no está. */
    @Test fun encimaDeUnaFotoYDeUnVideo() { val p = foto(); en(Screen.PhotoProject(p.id)) { espera("editor-vista"); irACapas(); toca("editor-capa-1"); abre(); borra(); usa() }
        val q = PhotoProjects.load(p.id).also { assertNull(it.problem) }.project!!; val i = q.history.current.layers!!.items.single(); assertEquals(p.history.current.layers!!.items[0], i.mended(i.photoFile!!, null)); assertEquals(0, rojos(PhotoProjects.path(p.id, i.file!!)))
        fun sale(x: PhotoProject) = runBlocking { PhotoExport.render(x, ExportSize.entries.first(), ExportQuality.HIGH, now = 9, ink = LayerInk(letras!!)) }.let { assertNull(it.error); rojos(it.path!!) }
        assertTrue(sale(p) > 300); assertEquals(0, sale(q))
        val v = video(); en(Screen.VideoProject(v.id)) { espera("video-capa-1"); toca("video-capa-1"); abre(); borra(); usa() }; val w = VideoProjects.load(v.id).project!!; val j = w.edit.layers!!.page.items.single(); assertNotNull(j.mend); assertEquals(v.edit.layers!!.page.items[0], j.mended(j.photoFile!!, null)); assertEquals(0, rojos(VideoProjects.dir(v.id) + "/" + j.file)) }

    @Test fun capturas() { Assume.assumeTrue(System.getenv("SIN_CAPTURAS") == null)
        for ((w, letra, tema) in listOf(Triple(430, 1f, "emerald"), Triple(320, 1f, "emerald"), Triple(320, 2f, "emerald"), Triple(390, 1f, "light"))) { val d = diseno(); en(Screen.Design(d.id), w, if (w == 320) 640 else 844, letra, tema, 2f) {
            fun foto(n: String) { waitForIdle(); File(out, "$n-$w-${(letra * 100).toInt()}-$tema.png").writeBytes(Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
            elige(); toca("diseno-h-content"); runCatching { onNodeWithTag("diseno-retocar").performScrollTo() }; foto("1-foto"); abre(); pon("editor-borrar-tamano", 0.06f); pinta("editor-borrar-dibujo", 0.5f, 0.75f); foto("2-marcado"); toca("editor-borrar-ya"); waitUntil(timeoutMillis = 30_000) { runCatching { "Hecho" in texto("editor-borrar-que") }.getOrDefault(false) }; waitUntil(timeoutMillis = 15_000) { puede("retoque-usar") }; Thread.sleep(300); foto("3-borrado"); toca("retoque-clone"); foto("4-clonar"); usa(); foto("5-usado") } } }
}
