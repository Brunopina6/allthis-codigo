package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.*
import com.allthis.ios.ui.DesignImages
import com.allthis.ios.ui.KeptMini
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
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Fotomontaje, bloque M6: recortes, fotos y fondos guardados para otros montajes. Los dibujos son inventados. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class GuardadosTest {
    private val out = File(System.getenv("ALLTHIS_CAPTURAS_ALLEDIT")?.let { "$it/guardados" } ?: "build/capturas-guardados").apply { mkdirs() }
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-guardados").toFile().path); PhotoEngine.failWith = null; AppDisk.fakeSpace = null; AppDisk.onReadText = null; VideoEngine.fake = VideoFicticio(); KeptCuts.hush(); DesignKit.load(); lista() }
    @After fun luego() { AppDisk.onReadText = null; VideoEngine.fake = null; PhotoExporter.states.value.keys.forEach(PhotoExporter::forget) }

    private fun dibujo(c: Int, w: Int = 1000, h: Int = 800) = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB).also { val g = it.createGraphics(); g.color = Color(0x2E7D32); g.fillRect(0, 0, w, h); g.color = Color(c); g.fillOval(w * 3 / 10, h / 4, w * 2 / 5, h / 2); g.dispose() }
    private val circulo = ZoneArea.of(250, 200) { x, y -> val a = (x + 0.5 - 125) / 50; val b = (y + 0.5 - 100) / 50; if (a * a + b * b <= 1) 1f else 0f }!!
    private fun archivo(im: BufferedImage) = File(AppDisk.temp(), "g-${System.nanoTime()}.png").also { it.parentFile.mkdirs(); ImageIO.write(im, "png", it) }.path.replace('\\', '/')
    private fun hasta(b: () -> Boolean) { val fin = System.currentTimeMillis() + 15_000; while (!b()) { assertTrue(System.currentTimeMillis() < fin, "no ha llegado"); Thread.sleep(10) } }
    private fun cola() = runBlocking { PhotoRenders.one { } }
    private fun lista(): List<KeptCuts.Kept>? { KeptCuts.look(); Thread.sleep(60); cola(); return KeptCuts.state.value.list }
    private val carpeta get() = File(DesignProjects.dir(KeptCuts.ID))
    private fun dentro() = carpeta.list().orEmpty().toSet()
    private fun guarda(d: String, i: DesignItem): String { KeptCuts.hush(); KeptCuts.add(DesignProjects.dir(d), i); hasta { KeptCuts.state.value.let { it.saving == null && it.news != null } }; return KeptCuts.state.value.news!!.second }

    /** Un diseño con una foto: recortada o entera. */
    private fun origen(cut: Boolean = true, c: Int = 0xD02020): Pair<DesignProject, DesignItem> { val d = DesignProjects.create("Origen", 1080, 1080).getOrThrow(); Thread.sleep(3); val img = DesignProjects.addImage(d.id, archivo(dibujo(c))).getOrThrow()
        val i = Designs.image(d.page, img.file, img.width, img.height).copy(id = 1, rotation = 12f).let { if (cut) it.copy(edge = 0.04f).cutTo(PhotoCuts.write(DesignProjects.dir(d.id), circulo)!!, CutBox.of(circulo)!!) else it }
        return d.copy(history = d.history.push(d.page.copy(items = listOf(i)))).also { DesignProjects.save(it).getOrThrow() } to i }

    @Test fun sePoneEnFotoVideoYDiseno() { val (d, i) = origen(); val (e, j) = origen(cut = false, c = 0x2040D0); assertTrue("Guardado" in guarda(d.id, i)); assertTrue("Guardado" in guarda(e.id, j)); assertTrue(DesignProjects.delete(d.id) && DesignProjects.delete(e.id))
        val l = lista()!!; assertEquals(2, l.size); assertEquals(4, dentro().size); assertNull(l[1].item.cut); val ui = kotlinx.coroutines.Dispatchers.Default
        for (k in l) { val c = k.clip(); val o = DesignProjects.create("Otro", 1080, 1350).getOrThrow(); Thread.sleep(3); DesignShelf.paste(o.id, c, o.page.pid, ui); hasta { DesignShelf.state.value.adding == null }; assertNull(DesignShelf.state.value.messages[o.id])
            val q = DesignProjects.load(o.id).project!!.page.items.single(); assertEquals(k.item.cut, q.cut); assertEquals(k.item.rotation, q.rotation); assertEquals(k.item.edge, q.edge); val m = DesignImages.load(o.id, q.image!!, 500)!!.toPixelMap(); assertEquals(if (k.item.cut == null) 1f else 0f, m[3, 3].alpha, 0.01f); assertEquals(1f, m[m.width / 2, m.height / 2].alpha, 0.01f)
            val p = PhotoProjects.create(archivo(dibujo(0x888888)), "Mar").getOrThrow(); Thread.sleep(3); PhotoBacks.paste(p.id, c, ui); hasta { PhotoBacks.state.value.adding == null }; assertNull(PhotoBacks.state.value.messages[p.id]); assertEquals(k.item.cut, PhotoProjects.load(p.id).project!!.history.current.layers!!.items.single().cut)
            val v = VideoProjects.create(listOf(VideoFicticio.archivo(4.0)), "Viaje").first.getOrThrow(); Thread.sleep(3); PhotoBacks.paste(v.id, c, ui, OverPlace(DesignSpot(null, null, paste = c.item), VideoTime.SECOND)); hasta { PhotoBacks.state.value.adding == null }; assertNull(PhotoBacks.state.value.messages[v.id]); assertEquals(k.item.cut, VideoProjects.load(v.id).project!!.edit.layers!!.page.items.single().cut) }
        assertEquals(l, lista()) }

    @Test fun niRepetidosNiRestos() { val (d, i) = origen(); guarda(d.id, i); assertTrue("Ya lo tenías" in guarda(d.id, i.copy(x = 4f, group = 3))); guarda(d.id, i.copy(edge = 0.1f)); assertEquals(2, lista()!!.size); assertEquals(1, dentro().count { it.startsWith("corte-") }, "la misma máscara, una vez")
        File(carpeta, "img-1-1.png").writeText("resto"); val (a, b) = lista()!!; KeptCuts.remove(a.id); hasta { KeptCuts.state.value.list?.size == 1 }; cola(); assertEquals(setOf("guardados.json", b.item.file!!, b.item.cut!!), dentro()); KeptCuts.remove(b.id); hasta { KeptCuts.state.value.list?.isEmpty() == true }; cola(); assertEquals(setOf("guardados.json"), dentro())
        // Poner uno que se acaba de quitar lo dice y no deja nada.
        val o = DesignProjects.create("Otro", 500, 500).getOrThrow(); assertTrue("ya no está guardado" in DesignProjects.addCut(o.id, a.clip()).exceptionOrNull()!!.message!!); assertEquals(listOf("proyecto.json"), File(DesignProjects.dir(o.id)).list()!!.toList()) }

    @Test fun loQueNoSeLeeNiSePierdeNiSePisa() { val (d, i) = origen(); guarda(d.id, i); val json = File(carpeta, "guardados.json"); val bien = json.readText(); val antes = dentro()
        for (mal in listOf("", "{", bien.replace("img-", "../img-"), bien.replace("corte-", "../corte-"))) { json.writeText(mal); assertNull(lista()); assertNotNull(KeptCuts.state.value.problem); assertTrue("No se ha borrado nada" in guarda(d.id, i.copy(edge = 0.1f))); KeptCuts.remove(1); cola(); Thread.sleep(60); cola(); assertEquals(mal, json.readText()); assertEquals(antes, dentro()) }
        json.writeText(bien); AppDisk.onReadText = { if (it.endsWith("guardados.json")) throw java.io.IOException("bloqueado") }; assertNull(lista()); assertTrue("No se ha borrado nada" in guarda(d.id, i.copy(edge = 0.1f))); AppDisk.onReadText = null; assertEquals(1, lista()!!.size); assertEquals(antes, dentro()) }

    @Test fun siNoCabeODesapareceLaFoto() { val (d, i) = origen(); guarda(d.id, i); val antes = dentro(); val (e, j) = origen(); File(DesignProjects.path(e.id, j.file!!)).delete(); assertTrue("No se ha podido guardar" in guarda(e.id, j)); assertEquals(antes, dentro())
        for (n in lista()!!.size until KeptCuts.MOST) guarda(d.id, i.copy(edge = 0.05f + n / 1000f)); assertEquals(KeptCuts.MOST, lista()!!.size); assertTrue("Ya hay 40" in guarda(d.id, i.copy(edge = 0.15f))); assertEquals(KeptCuts.MOST, lista()!!.size) }

    @Test fun fondosPropios() { val p = DesignPage(1080, 1080, 0xFF102040, background2 = 0xFF8040A0, gradient = 30f, back = DesignBack(DesignMotif.DOTS, 0xFFFFFFFF, 0.4f)); val b = KitBack.of(p); assertNull(DesignKit.addBack(b)); assertNull(DesignKit.addBack(b)); assertEquals(listOf(b), DesignKit.load().getOrThrow().backs)
        val q = b.on(DesignPage(500, 900, items = listOf(DesignItem(1, DesignKind.SHAPE, 9f, 9f, 9f, 9f)))); assertEquals(b, KitBack.of(q)); assertEquals(1, q.items.size); assertEquals(500 to 900, q.width to q.height); assertEquals(KitBack.of(DesignPage(9, 9, gradient = 10f)), KitBack.of(DesignPage(9, 9, gradient = 70f)), "sin segundo color la dirección no cuenta")
        for (n in 1 until DesignKit.MAX_BACKS) assertNull(DesignKit.addBack(KitBack(0xFF000000 + n))); assertTrue("Ya hay 20" in DesignKit.addBack(KitBack(0xFFABCDEF))!!); assertNull(DesignKit.removeBack(b)); assertEquals(DesignKit.MAX_BACKS - 1, DesignKit.load().getOrThrow().backs.size) }

    private fun en(s: Screen, w: Int = 390, alto: Int = 844, letra: Float = 1f, tema: String = "emerald", px: Float = 1f, block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) {
        val store = Store().apply { update { it.copy(themeKey = tema, animationsOn = false) } }; setContent { EnHiloInterfaz { AllThisIosApp(store, s) } }; waitForIdle(); block() }
    private fun SkikoComposeUiTest.hay(t: String) = onAllNodesWithTag(t).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.espera(t: String) = waitUntil(timeoutMillis = 15_000) { hay(t) }
    private fun SkikoComposeUiTest.toca(t: String) { val n = onNodeWithTag(t); runCatching { n.performScrollTo() }; n.performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.elige() { espera("diseno-lienzo"); val s = onNodeWithTag("diseno-lienzo").fetchSemanticsNode().size; onNodeWithTag("diseno-lienzo").performTouchInput { click(Offset(s.width / 2f, s.height / 2f)) }; waitForIdle(); espera("diseno-elegido") }

    @Test fun laPantallaEntera() { val (d, _) = origen(); val p = PhotoProjects.create(archivo(dibujo(0x888888)), "Mar").getOrThrow(); val o = DesignProjects.create("Otro", 1080, 1350).getOrThrow()
        en(Screen.Design(d.id)) { elige(); toca("diseno-h-cut"); toca("diseno-guardar-recorte"); espera("diseno-guardado"); waitUntil(timeoutMillis = 15_000) { lista()?.size == 1 } }
        en(Screen.Design(o.id)) { espera("diseno-guardado-0"); toca("diseno-guardado-0"); waitUntil(timeoutMillis = 15_000) { DesignProjects.load(o.id).project!!.page.items.size == 1 }
            onNodeWithTag("editor-grupo-fondo").performClick(); waitForIdle(); toca("diseno-fondo-mio-guardar"); espera("diseno-tira-tus"); assertEquals(1, DesignKit.load().getOrThrow().backs.size); onNodeWithTag("diseno-fondo-mio-guardar").assertIsNotEnabled(); onNodeWithTag("diseno-fondo-mio-0").assertTextEquals("Fondo 1").assertContentDescriptionEquals("Fondo 1: Blanco") }
        en(Screen.PhotoProject(p.id)) { espera("editor-vista"); irACapas(); toca("editor-anadir"); espera("editor-anadir-kept"); toca("editor-anadir-kept"); espera("editor-guardado-0"); toca("editor-guardado-0"); waitUntil(timeoutMillis = 15_000) { PhotoProjects.load(p.id).project!!.history.current.layers?.items?.size == 1 } }
        en(Screen.DesignKit) { toca("mi-estilo-fondo-quitar-0"); onNodeWithTag("mi-estilo-fondo-quitar-si").performClick(); waitForIdle(); assertTrue(!hay("mi-estilo-fondo-0")); assertTrue(DesignKit.load().getOrThrow().backs.isEmpty()); espera("mi-estilo-guardado-quitar-0"); toca("mi-estilo-guardado-quitar-0"); onNodeWithTag("mi-estilo-guardado-quitar-si").performClick(); waitUntil(timeoutMillis = 15_000) { !hay("mi-estilo-guardado-0") } }
        assertNotEquals(0, PhotoProjects.load(p.id).project!!.history.current.layers!!.items.size) }

    @Test fun laMuestraEsPequenaYSeRehace() { val (d, i) = origen(); guarda(d.id, i); val k = lista()!!.single(); val m = File(KeptCuts.mini(k)); assertTrue(!m.exists()); val b = runBlocking { KeptMini.of(k) }!!.toPixelMap(); assertEquals(KeptMini.SIDE to KeptMini.SIDE, b.width to b.height); assertEquals(0f, b[2, 2].alpha); assertEquals(1f, b[120, 120].alpha, 0.01f); assertTrue(b[120, 120].red > 0.6f)
        // Hecha una vez, ya no se abre la foto (aquí dañada); sin la foto se nota; dañada la muestra, se hace otra.
        val foto = File(carpeta, k.item.file!!); val lejos = File(AppDisk.temp(), "lejos.png"); assertTrue(m.length() in 1..200_000); assertTrue(foto.renameTo(lejos)); assertNull(runBlocking { KeptMini.of(k) }); foto.writeText("mal"); assertNotNull(runBlocking { KeptMini.of(k) }); m.writeText("mal"); assertNull(runBlocking { KeptMini.of(k) }); assertTrue(foto.delete() && lejos.renameTo(foto)); assertNotNull(runBlocking { KeptMini.of(k) }); assertNotNull(ImageIO.read(m))
        guarda(d.id, i.copy(edge = 0.1f)); assertTrue(m.exists()); KeptCuts.remove(k.id); hasta { KeptCuts.state.value.list?.size == 1 }; cola(); assertTrue(!m.exists()); assertEquals(carpeta.listFiles()!!.sumOf { it.length() }, KeptCuts.state.value.bytes) }

    @Test fun unaMascaraDanadaSeCambiaPorLaBuena() { val (d, i) = origen(); guarda(d.id, i); val f = File(carpeta, i.cut!!); val bien = f.readText(); f.writeText("mal"); guarda(d.id, i.copy(edge = 0.1f)); assertEquals(bien, f.readText())
        // Si la mala es la del proyecto, no se guarda y lo de aquí no cambia.
        File(DesignProjects.path(d.id, i.cut!!)).writeText("mal"); val antes = dentro(); assertTrue("No se ha podido" in guarda(d.id, i.copy(edge = 0.2f))); assertEquals(antes, dentro()); assertEquals(bien, f.readText()) }

    @Test fun unPngEnormeAvisaAlGuardarloYAlPonerlo() { val (d, i) = origen(cut = false); val g = i.copy(fileW = 5000, fileH = 4000); assertTrue("solo cabe en una foto" in guarda(d.id, g)); guarda(d.id, i).let { assertTrue(it.startsWith("Guardado.") && "solo cabe" !in it, it) }; val o = DesignProjects.create("Otro", 500, 500).getOrThrow()
        val no = DesignProjects.addCut(o.id, lista()!!.first().clip()).exceptionOrNull()!!.message!!; assertTrue("Esa foto es demasiado grande" in no, no); assertEquals(listOf("proyecto.json"), File(DesignProjects.dir(o.id)).list()!!.toList()) }

    @Test fun limpiarNoLoDaPorSobrante() { val (d, i) = origen(); guarda(d.id, i); for (n in listOf("disenos/mis-recortes/guardados.json", "disenos/mi-estilo/estilo.json")) assertTrue("Mi estilo" in CleanThis.protectedReason(DiskArea.DOCS, n)!!); assertTrue("Diseño del estudio" in CleanThis.protectedReason(DiskArea.DOCS, "disenos/123/proyecto.json")!!) }

    @Test fun siNoSePuedeLeerSeDice() { val (d, i) = origen(); guarda(d.id, i); val p = PhotoProjects.create(archivo(dibujo(0x888888)), "Mar").getOrThrow(); val o = DesignProjects.create("Otro", 1080, 1350).getOrThrow(); DesignKit.addBack(KitBack(0xFF102030)); val lista = File(carpeta, "guardados.json"); val estilo = File(DesignProjects.path(DesignKit.ID, "estilo.json")); val bien = lista.readText(); val suyo = estilo.readText(); lista.writeText("mal")
        en(Screen.Design(o.id)) { espera("guardados-problema") }
        en(Screen.PhotoProject(p.id)) { espera("editor-vista"); irACapas(); toca("editor-anadir"); espera("editor-anadir-kept"); toca("editor-anadir-kept"); espera("guardados-problema"); lista.writeText(bien); toca("guardados-releer"); espera("editor-guardado-0") }
        // «Mi estilo» dañado no esconde lo guardado, que está en otro archivo.
        estilo.writeText("mal"); en(Screen.DesignKit) { espera("mi-estilo-releer"); espera("mi-estilo-guardado-0") }
        en(Screen.Design(o.id)) { espera("diseno-guardado-0"); onNodeWithTag("editor-grupo-fondo").performClick(); waitForIdle(); espera("diseno-fondo-aviso"); assertTrue(!hay("diseno-fondo-mio-guardar")) }
        assertEquals("mal", estilo.readText()); estilo.writeText(suyo); assertEquals(1, DesignKit.load().getOrThrow().backs.size) }

    @Test fun capturas() { Assume.assumeTrue(System.getenv("SIN_CAPTURAS") == null); val (d, i) = origen(); val (e, j) = origen(false, 0xF2B632); guarda(d.id, i); guarda(d.id, i.copy(edge = 0f, rotation = -20f, shadow = DesignShadow())); guarda(e.id, j)
        for (r in listOf("atardecer", "mantel", "noche")) DesignKit.addBack(KitBack.of(ReadyBack.all.first { it.id == r }.on(DesignPage(9, 9)).copy(back = DesignBack(DesignMotif.WAVES, 0xFFFFFFFF, 0.3f))))
        fun SkikoComposeUiTest.saca(n: String) { Thread.sleep(900); waitForIdle(); File(out, "$n.png").writeBytes(Image.makeFromBitmap(onAllNodes(isRoot())[0].captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        for ((w, alto, letra, tema) in listOf(listOf(320, 568, 1f, "emerald"), listOf(430, 932, 1f, "obsidian"), listOf(320, 568, 2f, "sage"), listOf(430, 932, 2f, "emerald"))) { val n = "${w}_${((letra as Float) * 100).toInt()}"; val p = PhotoProjects.create(archivo(dibujo(0x7AB8D8)), "Mar").getOrThrow()
            en(Screen.Design(d.id), w as Int, alto as Int, letra, tema as String, 2f) { espera("diseno-guardado-0"); onNodeWithTag("diseno-guardados").performScrollTo(); saca("anadir_$n"); onNodeWithTag("editor-grupo-fondo").performClick(); waitForIdle(); onNodeWithTag("diseno-fondo-mio-guardar").performScrollTo(); saca("fondo_$n"); elige(); toca("diseno-h-cut"); onNodeWithTag("diseno-guardar-recorte").performScrollTo(); saca("recortar_$n") }
            en(Screen.PhotoProject(p.id), w, alto, letra, tema, 2f) { espera("editor-vista"); irACapas(); toca("editor-anadir"); espera("editor-anadir-kept"); toca("editor-anadir-kept"); espera("editor-guardado-0"); saca("foto_$n") }
            en(Screen.DesignKit, w, alto, letra, tema, 2f) { espera("mi-estilo-guardado-0"); onNodeWithTag("mi-estilo-guardado-quitar-0").performScrollTo(); saca("estilo_$n") } } }
}
