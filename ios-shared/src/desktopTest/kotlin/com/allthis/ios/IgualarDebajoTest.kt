package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.Density
import com.allthis.ios.VideoFicticio.Companion.S
import com.allthis.ios.VideoFicticio.Companion.archivo
import com.allthis.ios.data.*
import com.allthis.ios.ui.lightFrom
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Assume
import org.junit.Before
import org.junit.Test
import java.awt.Color
import java.awt.GradientPaint
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Fotomontaje: igualar la luz de una foto con lo que tiene debajo, también en Diseño y en Vídeo. Todo inventado. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class IgualarDebajoTest {
    private val out = File(System.getenv("ALLTHIS_CAPTURAS_ALLEDIT")?.let { "$it/igualar-debajo" } ?: "build/capturas-luz").apply { mkdirs() }; private val f = VideoFicticio()
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-debajo").toFile().path); PhotoEngine.failWith = null; AppDisk.fakeSpace = null; VideoEngine.fake = f }
    @After fun luego() { VideoEngine.fake = null }

    private fun cielo(a: Int, b: Int, w: Int = 400, alto: Int = 300) = BufferedImage(w, alto, BufferedImage.TYPE_INT_RGB).also { val g = it.createGraphics(); g.paint = GradientPaint(0f, 0f, Color(a), 0f, alto.toFloat(), Color(b)); g.fillRect(0, 0, w, alto); g.dispose() }
    private val noche get() = cielo(0x101830, 0x503018); private val dia get() = cielo(0xD0E4FF, 0x90B0D0); private val casa get() = cielo(0xC0C8C0, 0x707870)
    private fun png(im: BufferedImage) = File(AppDisk.temp(), "d-${System.nanoTime()}.png").also { it.parentFile.mkdirs(); ImageIO.write(im, "png", it) }.path.replace('\\', '/')
    private fun foto(id: Int, x: Float, y: Float, w: Float, h: Float) = DesignItem(id, DesignKind.IMAGE, x, y, w, h, file = "$id.png", fileW = 400, fileH = 300)
    private fun LightPick?.foto() = assertIs<LightBelow.Photo>(assertNotNull(this).from).item.id

    // ---- con qué se compara

    @Test fun enUnDisenoLoQueMasOcupaDebajo() { val fondo = foto(1, 500f, 500f, 1000f, 1000f); val alta = foto(3, 500f, 500f, 200f, 200f); fun sale(vararg l: DesignItem, id: Int = 3) = DesignPage(1000, 1000, items = l.toList()).lightBelow(id)
        assertNull(sale(alta)); assertNull(sale(alta, foto(4, 500f, 500f, 900f, 900f)), "lo de delante no cuenta"); assertNull(sale(foto(1, 100f, 100f, 100f, 100f), alta), "no se tocan"); assertNull(sale(fondo, id = 9))
        assertEquals(1, sale(fondo, alta).foto()); assertTrue(sale(fondo, alta)!!.alone)
        // Una que tapa al menos media, manda sobre el fondo; una esquina, no; si deja ver lo de detrás, tampoco.
        val media = foto(2, 460f, 500f, 200f, 200f); assertEquals(2, sale(fondo, media, alta).foto()); assertFalse(sale(fondo, media, alta)!!.alone); assertEquals(1, sale(fondo, media.copy(x = 340f), alta).foto())
        for (v in listOf(media.copy(cut = "r.cut"), media.copy(opacity = 0.5f), media.copy(mix = TopMix.MULTIPLY))) assertEquals(1, sale(fondo, v, alta).foto())
        // Sin fondo, la que haya; ni los huecos ni los textos ni lo que no se ve sirven.
        assertEquals(2, sale(media.copy(x = 340f), alta).foto()); assertNull(sale(fondo.copy(file = null), fondo.copy(id = 2, kind = DesignKind.SHAPE), fondo.copy(id = 5, opacity = 0f), alta))
        // Lo que se sale de la hoja no cuenta: dentro, la pequeña tapa todo lo que se ve.
        assertEquals(2, sale(fondo, foto(2, 50f, 500f, 100f, 300f), alta.copy(x = 0f, w = 400f)).foto())
        // Girada: se mira donde está de verdad.
        val larga = foto(3, 500f, 500f, 600f, 40f); val arriba = foto(2, 500f, 300f, 80f, 200f); assertNull(sale(arriba, larga)); assertEquals(2, sale(arriba, larga.copy(rotation = 90f)).foto())
        // Lo que se ve, no lo que hay: una forma opaca tapa, y dos fotos que casi lo llenan mandan sobre un fondo que apenas asoma.
        val placa = foto(2, 500f, 500f, 1000f, 1000f).copy(kind = DesignKind.SHAPE, file = null); assertNull(sale(fondo, placa, alta)); assertEquals(1, sale(fondo, placa.copy(opacity = 0.5f), alta).foto()); assertEquals(1, sale(fondo, placa.copy(color = 0x80222222), alta).foto()); assertEquals(1, sale(fondo, placa.copy(w = 120f), alta).foto())
        assertEquals(4, DesignPage(1000, 1000, items = listOf(fondo, foto(2, 445f, 500f, 90f, 200f), foto(4, 555f, 500f, 90f, 200f), alta)).lightBelow(3).foto())
        // Un PNG que deja ver lo de detrás no manda sobre el fondo; solo, sí vale.
        assertEquals(2, sale(fondo, media, alta).foto()); DesignPage(1000, 1000, items = listOf(fondo, media.copy(w = 900f, h = 900f), alta)).let { assertEquals(1, it.lightBelow(3, setOf("2.png")).foto()); assertEquals(listOf(1, 2), it.maybeClear(3).map { i -> i.id }) }; assertEquals(2, DesignPage(1000, 1000, items = listOf(media, alta)).lightBelow(3, setOf("2.png")).foto()) }

    private fun proyecto(vararg l: Double = doubleArrayOf(10.0, 6.0)) = VideoProjects.create(l.mapIndexed { n, s -> archivo(s, tono = 0.55f - n * 0.45f) }, "Ficticio", 1000).first.getOrThrow()
    private fun VideoProject.con(e: VideoEdit) = copy(history = history.push(e)).also { VideoProjects.save(it).getOrThrow() }
    private val VideoProject.plan get() = VideoPlan.of(edit, sources)!!
    private fun VideoProject.debajo(id: Int, t: Long) = edit.lightBelow(id, edit.sheet(plan), plan, sources, t)
    private fun LightPick?.trozo() = assertIs<LightBelow.Clip>(assertNotNull(this).from)
    private fun VideoProject.pone(im: BufferedImage, t: Long, change: (DesignItem) -> DesignItem = { it }): VideoProject { val z = VideoProjects.bringPhoto(id, png(im)).getOrThrow(); val h = edit.sheet(plan); val q = h.photo(DesignImage(z.file, z.w, z.h), null); val n = q.items.last().id; return con(edit.paged(q.edit(n, change), t)) }

    @Test fun enUnVideoElTrozoDeLaMarca() { val p = proyecto().pone(casa, 9 * S); val id = p.edit.layers!!.page.items.single().id
        p.debajo(id, 9 * S).trozo().let { assertEquals(p.edit.clips[0].file to 9 * S, it.clip.file to it.at); assertFalse(it.top) }; p.debajo(id, 11 * S).trozo().let { assertEquals(p.edit.clips[1].file to S, it.clip.file to it.at) }
        // Si en la marca no se ve, lo de cuando aparece.
        assertFalse(p.debajo(id, 9 * S)!!.late); p.debajo(id, 2 * S)!!.let { assertTrue(it.late); assertEquals(9 * S, it.trozo().at) }; assertNull(p.debajo(77, 0))
        // El momento del archivo cuenta la velocidad y el recorte.
        val q = p.copy(history = p.history.push(p.edit.trim(0, 2 * S, 10 * S, p.sources[0]).speed(0, 2f))); val t = q.edit.startOf(q.edit.layers!!.span(id)!!); q.debajo(id, t).trozo().let { assertEquals(9 * S, it.at) }
        // Un trozo que no llena la imagen y con la foto en lo negro: no hay con qué comparar.
        val v = VideoProjects.create(listOf(archivo(5.0)), "Alto", 1000).first.getOrThrow().let { x -> x.con(x.edit.copy(shape = "9:16")) }.pone(casa, 0) { it.copy(y = 60f, w = 40f, h = 30f) }; assertNull(v.debajo(v.edit.layers!!.page.items.single().id, 0)) }

    @Test fun enUnVideoLoPuestoEncimaTambienCuenta() { val s = proyecto(); val p = s.con(s.edit.copy(tops = listOf(VideoTop(VideoClip(1, s.sources[1].file, S, 3 * S), s.edit.clips[0].id, 2 * S, size = 1f)))).pone(casa, 2 * S); val id = p.edit.layers!!.page.items.single().id
        fun con(f: (VideoTop) -> VideoTop) = p.copy(history = p.history.push(p.edit.copy(tops = p.edit.tops.map(f)))).debajo(id, 2 * S + S / 2).trozo()
        con { it }.let { assertTrue(it.top); assertEquals(s.sources[1].file to S + S / 2, it.clip.file to it.at) }
        for (f in listOf<(VideoTop) -> VideoTop>({ it.copy(alpha = 0.4f) }, { it.copy(mix = TopMix.SCREEN) }, { it.copy(hole = VideoHole(VideoHole.GREEN)) }, { it.copy(mask = VideoMask(MaskShape.CIRCLE)) }, { it.copy(size = 0.1f, x = 0f, y = 0f) })) assertFalse(con(f).top)
        assertTrue(p.debajo(id, 2 * S)!!.alone, "lo tapa todo"); assertFalse(p.debajo(id, 4 * S + S / 2).trozo().top, "ya no se ve")
        // Una foto entre medias, mientras se ve.
        val q = p.pone(dia, 2 * S) { it.copy(w = it.w * 2, h = it.h * 2) }; val otra = q.edit.layers!!.page.items.last().id; val r = q.con(q.edit.copy(layers = q.edit.layers!!.let { l -> l.copy(page = l.page.order(otra, false, true)) })); assertEquals(otra, r.debajo(id, 2 * S).foto()); assertTrue(r.debajo(otra, 2 * S).trozo().top)
        val lejos = r.con(r.edit.animateLayer(otra) { VideoMotion(keys = listOf(VideoKey(0, x = 3f))) }); assertTrue(lejos.debajo(id, 2 * S).trozo().top, "va por puntos y está fuera"); assertTrue(r.con(r.edit.animateLayer(otra) { VideoMotion(keys = listOf(VideoKey(0, alpha = 0f))) }).debajo(id, 2 * S).trozo().top, "ahí no se ve") }

    /** Hasta la mitad de una transición se ve más el que sale. */
    @Test fun enUnaTransicion() { val s = proyecto(); val p = s.con(s.edit.dress(1) { it.copy(pass = VideoPass(PassKind.DISSOLVE, S)) }).pone(casa, 8 * S) { it }; val id = p.edit.layers!!.page.items.single().id; val a = p.edit.start(1); assertEquals(S, p.edit.laps[1])
        p.debajo(id, a + S / 5).trozo().let { assertEquals(s.sources[0].file to a + S / 5, it.clip.file to it.at) }; p.debajo(id, a + 4 * S / 5).trozo().let { assertEquals(s.sources[1].file to 4 * S / 5, it.clip.file to it.at) } }

    /** Un trozo ampliado, girado o que llena: cuenta donde se ve; también un vídeo de encima girado. */
    @Test fun dondeSeVeCadaVideo() { fun q(f: (VideoClip) -> VideoClip): LightPick? { val s = proyecto(5.0); val p = s.con(s.edit.copy(shape = "9:16").dress(0, f)).pone(casa, 0) { it.copy(y = 60f, w = 40f, h = 30f) }; return p.debajo(p.edit.layers!!.page.items.single().id, 0) }
        assertNull(q { it }); assertNotNull(q { it.copy(fill = true) }); assertNotNull(q { it.copy(turns = 1) }); assertNotNull(q { it.copy(zoom = 4f) })
        val s = proyecto(5.0, 5.0); val p = s.con(s.edit.copy(tops = listOf(VideoTop(VideoClip(1, s.sources[1].file, 0, 3 * S), s.edit.clips[0].id, 0, size = 0.5f)))).pone(casa, 0) { it.copy(y = it.y * 0.25f, w = 40f, h = 30f) }; val id = p.edit.layers!!.page.items.single().id; assertFalse(p.debajo(id, 0).trozo().top)
        assertTrue(p.copy(history = p.history.push(p.edit.copy(tops = p.edit.tops.map { it.copy(angle = 90f) }))).debajo(id, 0).trozo().top) }

    /** El color del trozo entra en la cuenta, y lo que no se puede leer se dice. */
    @Test fun elColorDelTrozoCuenta() { val p = proyecto().pone(casa, 2 * S); val i = p.edit.layers!!.page.items.single(); fun sale(q: VideoProject) = runBlocking { lightFrom(q.id, q.debajo(i.id, 2 * S)!!, i) }
        fun tinte(e: PhotoEdit) = p.copy(history = p.history.push(p.edit.dress(0) { it.copy(color = e) }))
        val sin = sale(p).getOrThrow(); val oscuro = assertNotNull(sale(tinte(PhotoEdit(exposure = -1.5f))).getOrThrow()); val calido = assertNotNull(sale(tinte(PhotoEdit(warmth = 1f))).getOrThrow()); assertTrue(oscuro.exposure < (sin?.exposure ?: 0f) - 0.2f, "$sin $oscuro"); assertTrue(calido.warmth > (sin?.warmth ?: 0f) + 0.1f, "$sin $calido")
        assertTrue(File(VideoProjects.dir(p.id), p.edit.clips[0].file).delete()); assertTrue("la foto o el vídeo" in sale(p).exceptionOrNull()!!.message!!); assertTrue(File(AppDisk.caches()).listFiles().orEmpty().none { it.name.startsWith("luz-") }) }

    // ---- en las pantallas

    private fun en(s: Screen, w: Int = 390, alto: Int = 844, letra: Float = 1f, tema: String = "sage", px: Float = 1f, block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) {
        val store = Store().apply { update { it.copy(themeKey = tema, animationsOn = false) } }; setContent { EnHiloInterfaz { AllThisIosApp(store, s) } }; waitForIdle(); block() }
    private fun SkikoComposeUiTest.hay(t: String) = onAllNodesWithTag(t).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.espera(t: String) = waitUntil(timeoutMillis = 15_000) { waitForIdle(); hay(t) }
    private fun SkikoComposeUiTest.toca(t: String) { onNodeWithTag(t).let { n -> runCatching { n.performScrollTo() }; n.performClick() }; waitForIdle() }
    private fun SkikoComposeUiTest.texto(t: String) = onNodeWithTag(t, useUnmergedTree = false).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString("") { it.text }
    private fun SkikoComposeUiTest.iguala() { toca("diseno-luz-igualar"); espera("diseno-luz-dicho") }
    private fun SkikoComposeUiTest.marca(t: Long) { onNodeWithTag("video-linea").performSemanticsAction(SemanticsActions.SetProgress) { it(t.toFloat()) }; waitForIdle() }
    private fun SkikoComposeUiTest.libre() = waitUntil(timeoutMillis = 15_000) { onAllNodesWithTag("diseno-luz-igualar").fetchSemanticsNodes().singleOrNull()?.config?.contains(SemanticsProperties.Disabled) == false }
    private fun SkikoComposeUiTest.mientras(f: () -> Unit) { val puerta = CompletableDeferred<Unit>(); val dentro = CompletableDeferred<Unit>(); val turno = CoroutineScope(Dispatchers.Default).launch { PhotoRenders.one { dentro.complete(Unit); puerta.await() } }
        try { runBlocking { withTimeout(15_000) { dentro.await() } }; toca("diseno-luz-igualar"); onNodeWithTag("diseno-luz-igualar").assertIsNotEnabled(); f() } finally { puerta.complete(Unit); runBlocking { turno.join() } } }

    private fun diseno(vararg l: BufferedImage): DesignProject { val d = DesignProjects.create("Ficticio", 1000, 1000, 1000).getOrThrow(); var h = d.page; for ((n, im) in l.withIndex()) { val img = DesignProjects.addImage(d.id, png(im)).getOrThrow(); h = h.copy(items = h.items + Designs.image(h, img.file, img.width, img.height).let { it.copy(id = n + 1, x = 500f, y = 500f, w = if (n == l.lastIndex) 400f else 1000f, h = if (n == l.lastIndex) 300f else 1000f) }) }
        return d.copy(history = d.history.push(h)).also { DesignProjects.save(it).getOrThrow() } }
    private fun DesignProject.luz(id: Int) = DesignProjects.load(this.id).project!!.page.item(id)!!.light
    private fun SkikoComposeUiTest.elige() { espera("diseno-lienzo"); val s = onNodeWithTag("diseno-lienzo").fetchSemanticsNode().size; onNodeWithTag("diseno-lienzo").performTouchInput { click(Offset(s.width / 2f, s.height / 2f)) }; waitForIdle(); espera("diseno-elegido"); toca("diseno-h-light") }

    @Test fun enDisenoUnPasoYSeDeshace() { val d = diseno(noche, casa)
        en(Screen.Design(d.id)) { elige(); assertEquals("Igualar con la foto de debajo", texto("diseno-luz-igualar")); iguala(); assertTrue("propuesta" in texto("diseno-luz-dicho") && "Comparada" !in texto("diseno-luz-dicho")); val l = assertNotNull(d.luz(2)); assertTrue(l.exposure < -0.2f, "$l"); assertNull(d.luz(1)); iguala(); assertTrue("Ya tiene puesta" in texto("diseno-luz-dicho")); toca("diseno-deshacer"); assertNull(d.luz(2)); toca("diseno-rehacer"); assertEquals(l, d.luz(2)); toca("diseno-deshacer")
            // Lo tocado mientras compara manda.
            mientras { onNodeWithTag("diseno-luz-contrast").let { runCatching { it.performScrollTo() }; it.performSemanticsAction(SemanticsActions.SetProgress) { f -> f(0.5f) } }; waitForIdle() }; libre(); assertEquals(ItemLight(contrast = 0.5f), d.luz(2)); assertTrue("mientras se comparaba" in texto("diseno-luz-dicho")) }
        assertTrue(File(AppDisk.caches()).listFiles().orEmpty().none { it.name.startsWith("luz-") }) }

    /** La de delante, y la luz de esa foto cuenta. */
    @Test fun enDisenoEntreVarias() { val d = diseno(noche, dia, casa); var clara: ItemLight? = null
        en(Screen.Design(d.id)) { elige(); iguala(); assertTrue("Comparada" !in texto("diseno-luz-dicho"), "la del fondo no se ve"); clara = d.luz(3) }
        val e = DesignProjects.load(d.id).project!!; DesignProjects.save(e.copy(history = e.history.push(e.page.edit(2) { it.copy(light = ItemLight(exposure = -2f)) }.edit(3) { it.copy(light = null) }))).getOrThrow()
        en(Screen.Design(d.id)) { elige(); iguala(); assertTrue(assertNotNull(d.luz(3)).exposure < (clara?.exposure ?: 0f) - 0.3f) } }

    /** Un PNG casi todo transparente, con algo oscuro: ni manda sobre el fondo ni su hueco cuenta como blanco. */
    @Test fun unPngTransparenteDebajo() { val logo = BufferedImage(400, 300, BufferedImage.TYPE_INT_ARGB).also { val g = it.createGraphics(); g.drawImage(noche.getSubimage(0, 0, 120, 300), 0, 0, null); g.dispose() }
        val d = diseno(noche, logo, casa); en(Screen.Design(d.id)) { elige(); iguala(); assertTrue("Comparada con «Imagen, 1 de 3»" in texto("diseno-luz-dicho"), texto("diseno-luz-dicho")); assertTrue(d.luz(3)!!.exposure < -0.2f) }
        val solo = diseno(logo, casa); en(Screen.Design(solo.id)) { elige(); iguala(); assertTrue(assertNotNull(solo.luz(2)).exposure < -0.2f, "${solo.luz(2)}") }
        val nada = diseno(BufferedImage(400, 300, BufferedImage.TYPE_INT_ARGB), casa); en(Screen.Design(nada.id)) { elige(); iguala(); assertTrue("transparente" in texto("diseno-luz-dicho")); assertNull(nada.luz(2)) } }

    @Test fun enDisenoSinNadaDebajo() { val d = diseno(casa); en(Screen.Design(d.id)) { elige(); assertTrue(hay("diseno-luz-que") && !hay("diseno-luz-igualar")) } }

    @Test fun enVideoUnPasoYSeDeshace() { f.pinta = { im -> im.createGraphics().apply { paint = GradientPaint(0f, 0f, Color(0x101830), 0f, im.height.toFloat(), Color(0x503018)); fillRect(0, 0, im.width, im.height); dispose() } }; val p = proyecto().pone(casa, 2 * S); val id = p.edit.layers!!.page.items.single().id; fun luz() = VideoProjects.load(p.id).project!!.edit.layers!!.page.item(id)!!.light
        en(Screen.VideoProject(p.id)) { espera("video-linea"); marca(3 * S); toca("video-capa-$id"); toca("diseno-h-light"); assertEquals("Igualar con el vídeo de debajo", texto("diseno-luz-igualar")); f.pedidas.clear(); iguala(); assertTrue(p.edit.clips[0].file to 3 * S in f.pedidas, "${f.pedidas}"); val l = assertNotNull(luz()); assertTrue(l.exposure < -0.2f, "$l"); assertEquals(1, f.t.planes.size, "el vídeo no se prepara otra vez")
            toca("editor-deshacer"); assertNull(luz()); toca("editor-rehacer"); assertEquals(l, luz()); mientras { toca("editor-deshacer") }; libre(); assertNull(luz()); assertTrue("mientras se comparaba" in texto("diseno-luz-dicho")); toca("editor-rehacer"); assertEquals(l, luz()) } }

    /** Con el vídeo en marcha se para, y se compara lo que se veía. */
    @Test fun enVideoSePara() { val p = proyecto().pone(casa, 2 * S); val id = p.edit.layers!!.page.items.single().id
        en(Screen.VideoProject(p.id)) { espera("video-linea"); marca(3 * S); toca("video-capa-$id"); toca("diseno-h-light"); toca("video-reproducir"); assertTrue(f.t.suena); runOnIdle { f.t.time(4 * S) }; waitForIdle(); f.pedidas.clear(); iguala(); assertFalse(f.t.suena); assertTrue(p.edit.clips[0].file to 4 * S in f.pedidas, "${f.pedidas}")
            // Mover la marca mientras compara también lo descarta.
            toca("editor-deshacer"); mientras { marca(2 * S) }; libre(); assertTrue("mientras se comparaba" in texto("diseno-luz-dicho")) } }

    /** Fijada no se cambia, y el panel lo dice. */
    @Test fun enVideoFijada() { val p = proyecto().pone(casa, 2 * S) { it.copy(x = it.w / 2, w = it.w / 3, h = it.h / 3) }.pone(dia, 2 * S) { it.copy(locked = true) }; val l = p.edit.layers!!.page.items
        en(Screen.VideoProject(p.id)) { espera("video-linea"); marca(3 * S); toca("video-capa-${l[0].id}"); toca("diseno-h-light"); assertTrue(hay("diseno-luz-igualar")); val s = onNodeWithTag("video-capas-lienzo").fetchSemanticsNode().size; onNodeWithTag("video-capas-lienzo").performTouchInput { click(Offset(s.width / 2f, s.height / 2f)) }; waitForIdle(); assertTrue(!hay("diseno-luz-igualar")) } }

    @Test fun capturasDebajo() { Assume.assumeTrue(System.getenv("SIN_CAPTURAS") == null)
        for ((w, alto, letra) in listOf(Triple(320, 568, 1f), Triple(430, 932, 1f), Triple(320, 568, 2f), Triple(430, 932, 2f))) { fun SkikoComposeUiTest.foto(n: String) { Thread.sleep(700); waitForIdle(); File(out, "debajo_${n}_${w}_${(letra * 100).toInt()}.png").writeBytes(Image.makeFromBitmap(onAllNodes(isRoot())[0].captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
            val d = diseno(noche, dia, casa); en(Screen.Design(d.id), w, alto, letra, "emerald", 2f) { elige(); iguala(); runCatching { onNodeWithTag("diseno-luz-dicho").performScrollTo() }; foto("diseno") }
            val p = proyecto().pone(casa, 2 * S); en(Screen.VideoProject(p.id), w, alto, letra, "sage", 2f) { espera("video-linea"); marca(3 * S); toca("video-capa-${p.edit.layers!!.page.items.single().id}"); toca("diseno-h-light"); iguala(); runCatching { onNodeWithTag("diseno-luz-dicho").performScrollTo() }; foto("video") } } }
}
