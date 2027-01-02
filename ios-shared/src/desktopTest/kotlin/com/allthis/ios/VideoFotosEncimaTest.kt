package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.allthis.ios.VideoFicticio.Companion.S
import com.allthis.ios.VideoFicticio.Companion.archivo
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.DesignItem
import com.allthis.ios.data.DesignKind
import com.allthis.ios.data.DesignKit
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.DesignSpot
import com.allthis.ios.data.Device
import com.allthis.ios.data.OverPlace
import com.allthis.ios.data.PhotoBacks
import com.allthis.ios.data.PhotoPicker
import com.allthis.ios.data.Store
import com.allthis.ios.data.VideoEngine
import com.allthis.ios.data.VideoExport
import com.allthis.ios.data.VideoHistory
import com.allthis.ios.data.VideoKey
import com.allthis.ios.data.VideoLayers
import com.allthis.ios.data.VideoMotion
import com.allthis.ios.data.animateLayer
import com.allthis.ios.data.VideoPlan
import com.allthis.ios.data.VideoProject
import com.allthis.ios.data.VideoProjects
import com.allthis.ios.data.VideoRequest
import com.allthis.ios.data.VideoShelf
import com.allthis.ios.data.ZonePhoto
import com.allthis.ios.data.endOf
import com.allthis.ios.data.paged
import com.allthis.ios.data.startOf
import com.allthis.ios.ui.VideoLayerInk
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Bloque 4f, segunda parte: fotos y logos encima del vídeo. El vídeo es de mentira; las fotos, archivos de verdad de un solo color. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class VideoFotosEncimaTest {
    private val f = VideoFicticio(); private lateinit var p: VideoProject; private val out = File("build/capturas-editor").apply { mkdirs() }

    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-video-fotos").toFile().path); VideoEngine.fake = f; PhotoPicker.hold = false; PhotoPicker.offer = null
        p = VideoProjects.create(listOf(archivo(10.0), archivo(6.0, tono = 0.1f)), "Ficticio", 1000).first.getOrThrow()
    }
    @After fun luego() { PhotoPicker.cancel(); PhotoPicker.hold = false; Device.photo = null; PhotoBacks.say(p.id, null); VideoShelf.heard(p.id); VideoEngine.fake = null }

    private fun lisa(c: Long, w: Int = 300, alto: Int = 200): String { val i = BufferedImage(w, alto, BufferedImage.TYPE_INT_ARGB); for (y in 0 until alto) for (x in 0 until w) i.setRGB(x, y, c.toInt()); return File(AppDisk.temp(), "otra-${System.nanoTime()}.png").also { ImageIO.write(i, "png", it) }.path.replace('\\', '/') }
    private val g get() = VideoProjects.load(p.id).project!!; private val capas get() = g.edit.layers?.page?.items.orEmpty(); private fun en(id: String) = File(VideoProjects.dir(p.id), id)
    private fun fotos() = File(VideoProjects.dir(p.id)).list()!!.filter { it.startsWith(ZonePhoto.PREFIX) }
    private fun va(id: Int) = g.edit.let { e -> e.layers!!.span(id)!!.let { e.startOf(it) to e.endOf(it) } }
    private fun ink(q: VideoProject) = runBlocking { val plan = VideoPlan.of(q.edit, q.sources)!!; VideoLayerInk(androidx.compose.ui.text.font.createFontFamilyResolver()).ready(q.id, q.edit.layers!!.page, plan.width, plan.height) }

    private fun ver(w: Int = 390, alto: Int = 844, letra: Float = 1f, px: Float = 1f, block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) {
        val store = Store().apply { update { it.copy(themeKey = "sage", animationsOn = false) } }
        setContent { EnHiloInterfaz { AllThisIosApp(store, Screen.VideoProject(p.id)) } }; waitForIdle(); block()
    }
    private fun SkikoComposeUiTest.hay(t: String) = onAllNodesWithTag(t).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.toca(t: String) { onNodeWithTag(t).let { n -> runCatching { n.performScrollTo() }; n.performClick() }; waitForIdle() }
    private fun SkikoComposeUiTest.hasta(que: () -> Boolean) { waitUntil(timeoutMillis = 15_000) { waitForIdle(); que() } }
    private fun SkikoComposeUiTest.marca(t: Long) { onNodeWithTag("video-linea").performSemanticsAction(SemanticsActions.SetProgress) { it(t.toFloat()) }; waitForIdle() }
    private fun SkikoComposeUiTest.centro(t: String) = onNodeWithTag(t).fetchSemanticsNode().boundsInRoot.center.let { onRoot().captureToImage().toPixelMap()[it.x.toInt(), it.y.toInt()] }
    private fun SkikoComposeUiTest.pon(c: Long, tag: String = "foto") { Device.photo = lisa(c); if (!hay("editor-grupo-$tag")) toca("editor-grupo-encima"); toca("editor-grupo-$tag") }

    /** Las curvas de una foto encima del vídeo: caben enteras aunque el iPhone sea pequeño, cambian su color y se deshacen. */
    @Test fun lasCurvasDeUnaFoto() { for ((w, alto, letra) in listOf(Triple(375, 667, 1f), Triple(320, 568, 2f))) { VideoProjects.save(p).getOrThrow(); ver(w, alto, letra, 2f) { marca(2 * S); pon(0xFF808080); hasta { capas.size == 1 }; toca("diseno-h-light"); assertTrue(hay("video-linea") && !hay("diseno-luz-igualar"))
            onNodeWithTag("diseno-luz-exposure").performScrollTo(); toca("diseno-luz-parte-curves"); assertTrue(!hay("video-linea"), "la línea de tiempo cede el sitio"); onNodeWithTag("editor-curva").performScrollTo(); waitForIdle()
            val b = onNodeWithTag("editor-curva").fetchSemanticsNode(); assertTrue(b.boundsInRoot.height >= b.size.height - 1, "$w: se ven ${b.boundsInRoot.height} de ${b.size.height}")
            if (System.getenv("SIN_CAPTURAS") == null) File(out, "curvas_video_$w.png").writeBytes(Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes)
            onNodeWithTag("diseno-luz-quitar").performScrollTo(); toca("editor-curva-lista-faded"); assertEquals(com.allthis.ios.data.CurveStart.FADED.points, capas.single().light!!.curve); toca("editor-deshacer"); assertNull(capas.single().light) } } }

    /** Perspectiva en un vídeo: la esquina se arrastra ahí mismo. Si la foto va por puntos, el dedo no la cambia y el panel lo dice. */
    @Test fun perspectivaConElDedo() { fun SkikoComposeUiTest.tira(): Unit { val i = capas.single(); val h = g.edit.layers!!.page; val s = onNodeWithTag("video-capas-lienzo").fetchSemanticsNode().size; val k = minOf(s.width / h.width.toFloat(), s.height / h.height.toFloat())
            // Un poco hacia dentro de la esquina de arriba a la derecha.
            val a = Offset(s.width / 2f + (i.x + i.w / 2 - h.width / 2f) * k - 3, s.height / 2f + (i.y - i.h / 2 - h.height / 2f) * k + 3); onNodeWithTag("video-capas-lienzo").performTouchInput { down(a); repeat(5) { moveBy(Offset(-5f, 4f)) }; up() }; waitForIdle() }
        ver { marca(4 * S); pon(0xFFD02020); hasta { capas.size == 1 }; val a = capas.single(); toca("diseno-h-tilt"); assertTrue(onAllNodes(hasText("Arrastra las esquinas", substring = true)).fetchSemanticsNodes().isNotEmpty()); tira(); val t = capas.single().tilt; assertTrue(t != null && t.pins[2] < -0.02f && t.pins[3] > 0.02f && listOf(0, 1, 4, 5, 6, 7).all { t.pins[it] == 0f }, "$t"); assertEquals(a, capas.single().copy(tilt = null))
            toca("editor-deshacer"); assertEquals(null, capas.single().tilt, "un paso"); toca("editor-rehacer"); assertEquals(t, capas.single().tilt) }
        val id = capas.single().id; VideoProjects.save(g.let { q -> q.copy(history = q.history.push(q.edit.animateLayer(id) { VideoMotion(keys = listOf(VideoKey(0))) })) }).getOrThrow(); val t = capas.single().tilt
        ver { marca(5 * S); toca("video-capa-$id"); toca("diseno-h-tilt"); assertTrue(onAllNodes(hasText("Se mueve por puntos", substring = true)).fetchSemanticsNodes().isNotEmpty()); onNodeWithTag("diseno-inclinar-v").performSemanticsAction(SemanticsActions.SetProgress) { it(20f) }; waitForIdle(); assertEquals(20f, capas.single().tilt!!.up); assertEquals(t!!.pins, capas.single().tilt!!.pins) } }

    @Test fun unaFotoSePoneSeCambiaYSeDeshace() = ver {
        marca(4 * S); pon(0xFFD02020); hasta { capas.size == 1 }; val a = capas.single(); assertEquals(DesignKind.IMAGE, a.kind); assertEquals(4 * S to 7 * S, va(a.id)); assertTrue(en(a.file!!).exists()); assertEquals(2, g.history.states.size, "un paso"); assertEquals(1, f.t.planes.size, "el vídeo no se prepara otra vez")
        // Elegida, con sus herramientas, y se ve.
        assertTrue(hay("diseno-h-content") && hay("video-capa-${a.id}")); hasta { centro("video-capas-lienzo").let { it.red > 0.7f && it.green < 0.25f } }
        toca("diseno-h-content"); Device.photo = lisa(0xFF20C040); toca("diseno-cambiar-foto"); hasta { capas.single().file != a.file }; assertEquals(a.w to a.h, capas.single().let { it.w to it.h }); assertEquals(4 * S to 7 * S, va(a.id)); hasta { hay("video-capas-lienzo") && centro("video-capas-lienzo").let { it.green > 0.6f && it.red < 0.3f } }
        toca("editor-deshacer"); assertEquals(a.file, capas.single().file); toca("editor-deshacer"); assertTrue(capas.isEmpty()); assertEquals(2, fotos().size, "se puede rehacer"); toca("editor-rehacer"); assertEquals(a, capas.single())
    }

    /** Se ve desde donde iba el vídeo al pedirla, aunque llegue más tarde y con el editor cerrado. */
    @Test fun llegaConElEditorCerrado() { PhotoPicker.hold = true; ver {
        marca(2 * S); pon(0xFFD02020); assertTrue(hay("editor-fondo-llegando")); onNodeWithTag("editor-grupo-foto").performScrollTo().assertIsNotEnabled(); marca(9 * S)
        toca("editor-volver"); assertTrue(!hay("video-linea")); runOnIdle { PhotoPicker.deliver() }; hasta { capas.size == 1 }; assertEquals(2 * S to 5 * S, va(capas.single().id)); assertNull(PhotoBacks.state.value.messages[p.id])
    } }
    @Test fun cancelarNoCambiaNada() { PhotoPicker.hold = true; ver { pon(0xFFD02020); toca("editor-fondo-cancelar"); hasta { !hay("editor-fondo-llegando") }; assertEquals(p.edit, g.edit); assertTrue(fotos().isEmpty()) } }

    @Test fun unLogo() {
        ver { toca("editor-grupo-encima"); assertTrue(!hay("editor-grupo-logo"), "sin logos no se ofrece") }
        assertNull(DesignKit.addLogo(DesignKit.bringLogo(lisa(0xFF2040D0, 200, 200)).getOrThrow()))
        ver { marca(S); toca("editor-grupo-encima"); toca("editor-grupo-logo"); toca("editor-logo-0"); hasta { capas.size == 1 }; val i = capas.single(); val l = g.edit.layers!!.page; assertTrue(i.x > l.width * 0.7f && i.y > l.height * 0.6f, "$i"); assertEquals(S to 4 * S, va(i.id)) }
        DesignKit.load().getOrThrow().logos.forEach { DesignKit.removeLogo(it.file) }; assertTrue(en(capas.single().file!!).exists(), "es una copia")
    }

    private fun conFoto(q: VideoProject = p, w: Int = 300, alto: Int = 200): VideoProject { val z = VideoProjects.bringPhoto(q.id, lisa(0xFFD02020, w, alto)).getOrThrow(); val (e, _) = OverPlace(DesignSpot(null, null), 4 * S).put(q.edit, VideoPlan.of(q.edit, q.sources)!!, z)!!; return q.copy(history = q.history.push(e)).also { VideoProjects.save(it).getOrThrow() } }

    @Test fun elArchivoLlevaLaFoto() {
        val q = conFoto(); val (draw, no) = ink(q); assertNull(no); val plan = VideoPlan.of(q.edit, q.sources)!!; val s = draw!!(listOf(1), plan.width, plan.height)!!; val i = q.edit.layers!!.page.items.single(); val k = plan.width / q.edit.layers!!.page.width.toFloat()
        assertTrue(abs(s.w - i.w * k) < 3 && abs(s.h - i.h * k) < 3 && abs(s.x + s.w / 2f - i.x * k) < 3 && abs(s.y + s.h / 2f - i.y * k) < 3, "${s.x} ${s.y} ${s.w} ${s.h} $i"); val c = ((s.h / 2) * s.w + s.w / 2) * 4; assertTrue((s.px[c + 2].toInt() and 255) > 190 && (s.px[c].toInt() and 255) < 60 && (s.px[c + 3].toInt() and 255) == 255)
        // Todo de una vez, con la exportación entera.
        val r = runBlocking { VideoExport.one(q, VideoRequest(), { false }, {}, VideoLayerInk(androidx.compose.ui.text.font.createFontFamilyResolver())) }; assertNull(r.error); assertNull(r.note); assertEquals(1, f.puestas.size)
    }

    /** Sin su archivo no se exporta ni se rompe nada, y se dice. */
    @Test fun siFaltaElArchivo() {
        val q = conFoto(); en(q.edit.layers!!.page.items.single().file!!).delete(); val e = VideoProjects.load(p.id); assertNull(e.problem); assertTrue(!e.cut); assertEquals(1, capas.size)
        val (draw, no) = ink(q); assertNull(draw); assertTrue("No se puede leer una de las fotos" in no!!)
        val r = runBlocking { VideoExport.one(q, VideoRequest(), { false }, {}, VideoLayerInk(androidx.compose.ui.text.font.createFontFamilyResolver())) }; assertTrue("No se puede leer una de las fotos" in r.error!!, r.error); assertTrue(f.exportados.isEmpty())
        ver { hasta { hay("video-capas-aviso") } }
    }

    /** Las muy grandes se reducen, y se dice; el dibujo sigue en su sitio. */
    @Test fun muchasYGrandesCabenEnLaMemoria() {
        var q = p.copy(sources = p.sources.map { it.copy(width = 3840, height = 2160) }); VideoProjects.save(q).getOrThrow(); repeat(3) { q = conFoto(q, 3000, 2000) }
        q = q.copy(history = VideoHistory(listOf(q.edit.copy(layers = q.edit.layers!!.let { l -> l.copy(page = l.page.copy(items = l.page.items.map { it.copy(w = l.page.width.toFloat(), h = l.page.width / 1.5f) })) })))); val (draw, nota) = ink(q); assertNotNull(draw); assertTrue("de su detalle" in nota!!, nota); assertNotNull(draw(listOf(1, 2, 3), 3840, 2160))
        // Una detrás de otra no se quitan sitio: cada una sale entera.
        val sueltas = runBlocking { VideoLayerInk(androidx.compose.ui.text.font.createFontFamilyResolver()).ready(q.id, q.edit.layers!!.page, 3840, 2160, listOf(listOf(1), listOf(2), listOf(3))) }; assertNotNull(sueltas.first); assertNull(sueltas.second)
    }

    /** Un PNG se abre entero: uno enorme no cabría con el vídeo. */
    @Test fun unPngEnormeNoEntra() { val r = VideoProjects.bringPhoto(p.id, lisa(0xFFD02020, 5000, 4000)); assertTrue("hasta 16 megapíxeles en PNG" in r.exceptionOrNull()!!.message!!, "${r.exceptionOrNull()}"); assertTrue(fotos().isEmpty()) }

    /** Viendo el vídeo, o en otro panel, la foto que llega se pone sin parar nada. */
    @Test fun alLlegarNoInterrumpe() { PhotoPicker.hold = true; ver {
        marca(8 * S); pon(0xFFD02020); marca(S); toca("video-reproducir"); assertTrue(f.t.suena); runOnIdle { PhotoPicker.deliver() }; hasta { capas.size == 1 }; assertTrue(f.t.suena, "sigue"); assertEquals(8 * S to 11 * S, va(capas.single().id)); toca("video-reproducir")
        pon(0xFF20C040); toca("editor-atras"); toca("editor-grupo-color"); val panel = hay("editor-panel"); assertTrue(panel); runOnIdle { PhotoPicker.deliver() }; hasta { capas.size == 2 }; assertTrue(hay("editor-panel"), "sigue en su panel"); assertTrue(!hay("video-capas-lienzo"))
    } }

    @Test fun guardarCopiarYLimpiar() {
        val q = conFoto(); val foto = q.edit.layers!!.page.items.single().file!!; assertEquals(q.edit, g.edit); assertTrue(foto in q.history.files)
        val c = VideoProjects.duplicate(q).getOrThrow(); assertTrue(File(VideoProjects.dir(c.id), foto).exists())
        // Mientras se pueda deshacer, se queda; una que no usa ningún paso, se quita al abrir.
        val sin = q.copy(history = q.history.push(q.edit.copy(layers = null))); VideoProjects.save(sin).getOrThrow(); val suelta = VideoProjects.bringPhoto(p.id, lisa(0xFF00FF00)).getOrThrow(); assertEquals(2, fotos().size); VideoProjects.tidy(sin); assertEquals(listOf(foto), fotos()); assertTrue(suelta.file != foto)
        VideoProjects.tidy(sin.copy(history = VideoHistory(listOf(p.edit)))); assertTrue(fotos().isEmpty()); assertTrue(p.sources.all { en(it.file).exists() })
        // Un proyecto borrado no vuelve a tener carpeta.
        VideoProjects.delete(p.id); assertTrue(VideoProjects.bringPhoto(p.id, lisa(0xFF00FF00)).isFailure); assertTrue(!File(VideoProjects.dir(p.id)).exists())
    }

    @Test fun siNoCabeSeDiceYNoQuedaSuelta() {
        val lleno = p.edit.paged(DesignPage(2048, 1152, background = null, items = List(VideoLayers.LIMIT) { DesignItem(it + 1, DesignKind.SHAPE, 500f, 500f, 200f, 200f) }), 0); VideoProjects.save(p.copy(history = p.history.push(lleno))).getOrThrow()
        ver { toca("editor-grupo-encima"); onNodeWithTag("editor-grupo-foto").performScrollTo().assertIsNotEnabled(); Device.photo = lisa(0xFFD02020); runOnIdle { PhotoBacks.pick(p.id, OverPlace(DesignSpot(null, null), 0), kotlinx.coroutines.Dispatchers.Default) }; hasta { hay("editor-fondo-error") }; assertTrue("40 capas en un vídeo" in PhotoBacks.state.value.messages[p.id]!!); assertTrue(fotos().isEmpty()); assertEquals(VideoLayers.LIMIT, capas.size) }
    }

    @Test fun capturas() {
        for ((n, w, h, l) in listOf(listOf("fotos_320", 320, 568, 1f), listOf("fotos_320_200", 320, 568, 2f), listOf("fotos_430", 430, 932, 1f), listOf("fotos_430_200", 430, 932, 2f))) { VideoProjects.save(p).getOrThrow(); PhotoPicker.hold = true; ver(w as Int, h as Int, l as Float, 2f) {
            fun foto(t: String) { waitForIdle(); if (System.getenv("SIN_CAPTURAS") == null) File(out, "${n}_$t.png").writeBytes(Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
            marca(2 * S); toca("editor-grupo-encima"); foto("menu"); pon(0xFFE0A030); foto("llegando"); runOnIdle { PhotoPicker.deliver() }; hasta { capas.size == 1 }; foto("puesta"); toca("diseno-h-content"); foto("panel")
        } }
    }
}
