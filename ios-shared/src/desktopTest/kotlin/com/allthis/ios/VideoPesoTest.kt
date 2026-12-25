package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.allthis.ios.VideoFicticio.Companion.S
import com.allthis.ios.VideoFicticio.Companion.archivo
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.DiskSpace
import com.allthis.ios.data.MediaSave
import com.allthis.ios.data.PhotoExport
import com.allthis.ios.data.PhotoExporter
import com.allthis.ios.data.Store
import com.allthis.ios.data.VideoEdit
import com.allthis.ios.data.VideoEngine
import com.allthis.ios.data.VideoExport
import com.allthis.ios.data.VideoFrames
import com.allthis.ios.data.VideoPlan
import com.allthis.ios.data.VideoProject
import com.allthis.ios.data.VideoProjects
import com.allthis.ios.data.VideoRequest
import com.allthis.ios.data.VideoSize
import com.allthis.ios.data.VideoSizes
import com.allthis.ios.data.VideoSource
import com.allthis.ios.data.VideoWeight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.File
import java.util.concurrent.CountDownLatch
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Bloque 4r: tamaño y peso al exportar. El motor es ficticio: que el iPhone pueda con cada tamaño y lo que pese de verdad solo se sabe allí. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class VideoPesoTest {
    private val f = VideoFicticio(); private val out = File("build/capturas-editor").apply { mkdirs() }; private var id: String? = null
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-peso").toFile().path); VideoEngine.fake = f; AppDisk.fakeSpace = null; MediaSave.refuse = null; MediaSave.saved.clear(); MediaSave.files.clear() }
    @After fun luego() { id?.let(PhotoExporter::forget); VideoEngine.fake = null; AppDisk.fakeSpace = null }

    private fun fuente(w: Int, h: Int, n: String = "a", fps: Float = 30f, sonido: Boolean = true) = VideoSource("video-$n.mov", w, h, 10 * S, fps, sonido)
    private fun plan(short: Int?, vararg s: VideoSource, e: VideoEdit = s.fold(VideoEdit()) { a, b -> a.add(b) }) = VideoPlan.of(e, s.toList(), exact = short)
    private fun mide(short: Int?, w: Int, h: Int) = plan(short, fuente(w, h))?.let { it.width to it.height }
    private fun crea(vararg a: String): VideoProject = VideoProjects.create(a.toList(), "Peso", 1000).first.getOrThrow().also { id = it.id }

    @Test fun elNumeroEsElLadoCorto() {
        assertEquals(listOf(1280 to 720, 1920 to 1080, 2560 to 1440, 3840 to 2160), listOf(720, 1080, 1440, 2160).map { mide(it, 1920, 1080) }); assertEquals(listOf(720 to 1280, 1080 to 1920, 1440 to 2560, 2160 to 3840), listOf(720, 1080, 1440, 2160).map { mide(it, 1080, 1920) })
        assertEquals(1440 to 1440, mide(1440, 1000, 1000)); assertEquals(1080 to 1350, mide(1080, 1536, 1920))
        val a = fuente(1920, 1080)
        for (forma in VideoEdit.SHAPES) for (s in listOf(720, 1080, 1440, 2160)) plan(s, a, e = VideoEdit().add(a).copy(shape = forma)).let { assertNotNull(it, "$forma $s"); assertEquals(s, minOf(it.width, it.height), "$forma"); assertTrue(it.width % 2 == 0 && it.height % 2 == 0 && maxOf(it.width, it.height) <= 3840, "$forma $s") }
        // Girado, el lado corto es el otro.
        assertEquals(1080 to 1920, plan(1080, a, e = VideoEdit().add(a).let { e -> e.copy(clips = e.clips.map { it.copy(turns = 1) }) })!!.let { it.width to it.height })
    }

    @Test fun loQueNoCabeNoSale() {
        // La pantalla de un iPhone, 21:9, cine y 32:9.
        for ((m, caben) in listOf((1179 to 2556) to listOf(720, 1080, 1440), (2520 to 1080) to listOf(720, 1080, 1440), (4096 to 2160) to listOf(720, 1080, 1440), (3840 to 1080) to listOf(720, 1080), (1920 to 1080) to listOf(720, 1080, 1440, 2160))) { val s = fuente(m.first, m.second); assertEquals(listOf(null) + caben, VideoSizes.fitting(VideoEdit().add(s), listOf(s)).map { it.short }, "$m") }
        // Unos píxeles de redondeo no quitan el 4K.
        assertEquals(3840 to 2160, mide(2160, 854, 480)); assertEquals(3840 to 2160, mide(2160, 1366, 768)); assertNull(mide(2160, 1930, 1080)); assertNull(plan(1080, e = VideoEdit()))
    }

    @Test fun originalNuncaAmplia() { assertEquals(listOf(640 to 480, 1920 to 1080, 2160 to 2160, 2880 to 2160, 3840 to 2160, 2160 to 3840), listOf(640 to 480, 1920 to 1080, 4320 to 4320, 4000 to 3000, 7680 to 4320, 4320 to 7680).map { mide(null, it.first, it.second) }) }

    @Test fun ampliarNoDejaRayasYColocaIgual() {
        val a = fuente(1920, 1080)
        for (m in listOf(1918 to 1080, 1919 to 1079, 1920 to 1078)) { val p = plan(2160, a, fuente(m.first, m.second, "b"))!!.parts[1]; assertEquals(listOf(0f, 0f, 3840f, 2160f), listOf(p.x, p.y, p.w, p.h), "$m") }
        plan(2160, fuente(854, 480))!!.parts[0].let { assertEquals(listOf(0f, 0f, 3840f, 2160f), listOf(it.x, it.y, it.w, it.h)) }
        val b = fuente(1080, 1920, "b"); val e = VideoEdit().add(a).add(b).let { e -> e.copy(clips = listOf(e.clips[0].copy(zoom = 1.7f, cx = 0.2f, cy = 0.9f, flip = true), e.clips[1].copy(turns = 1, fill = true))) }
        val uno = plan(1080, a, b, e = e)!!; val dos = plan(2160, a, b, e = e)!!; assertTrue(uno.sameCuts(dos)); assertEquals(uno.duration, dos.duration)
        uno.parts.zip(dos.parts) { p, q -> for ((x, y) in listOf(p.x to q.x, p.y to q.y, p.w to q.w, p.h to q.h)) assertEquals(x * 2, y, 0.1f); assertEquals(p.turns to p.flip, q.turns to q.flip) }
        // Encuadrar con el dedo mide lo mismo que se ve, también un trozo pequeño que casi llena.
        for (w in listOf(636, 638, 640)) { val s = fuente(w, 360, "c"); val v = VideoEdit().add(a).add(s); val p = VideoPlan.of(v, listOf(a, s))!!; assertEquals(p.parts[1].let { it.w to it.h }, VideoFrames.box(v.clips[1], s, p), "$w") }
    }

    @Test fun loQueSePideAlCodificador() {
        fun mb(s: Int, w: VideoWeight, fps: Float = 30f) = VideoSizes.bits(plan(s, fuente(1920, 1080, fps = fps))!!, w) / 1e6
        assertEquals(listOf(8.7, 16.0, 24.6, 40.0), listOf(720, 1080, 1440, 2160).map { mb(it, VideoWeight.HIGH) }); assertEquals(listOf(4.4, 8.0, 12.3, 22.6), listOf(720, 1080, 1440, 2160).map { mb(it, VideoWeight.NORMAL) }); assertEquals(listOf(2.2, 4.0, 6.2, 11.3), listOf(720, 1080, 1440, 2160).map { mb(it, VideoWeight.LIGHT) })
        assertEquals(listOf(12.8, 24.0), listOf(24f, 60f).map { mb(1080, VideoWeight.HIGH, it) }); assertEquals(listOf(60.0, 33.9), listOf(VideoWeight.HIGH, VideoWeight.NORMAL).map { mb(2160, it, 60f) }); assertEquals(40.0, mb(2160, VideoWeight.HIGH, 29.97f))
        assertEquals(500_000, VideoSizes.bits(plan(null, fuente(64, 64))!!, VideoWeight.LIGHT)); assertTrue(mb(2160, VideoWeight.LIGHT) < mb(1080, VideoWeight.HIGH), "más tamaño sin más peso")
    }

    @Test fun elPesoEstimadoYElEspacio() {
        val a = fuente(1920, 1080).copy(duration = 60 * S); val p = plan(1080, a)!!
        assertEquals(122_654_400.0, VideoSizes.bytes(p, VideoWeight.HIGH, true).toDouble(), 2.0); assertEquals(121_200_000.0, VideoSizes.bytes(p, VideoWeight.HIGH, false).toDouble(), 2.0); assertTrue(VideoSizes.sounds(p, listOf(a)) && !VideoSizes.sounds(p, listOf(a.copy(sound = false))))
        assertTrue(VideoSizes.sounds(p.copy(heard = listOf(VideoPlan.Heard("m", 0, S, 0, S, emptyList()))), listOf(a.copy(sound = false))), "con música sí")
        val largo = a.copy(duration = 36_000 * S, fps = 60f); assertTrue(VideoSizes.bytes(plan(2160, largo)!!, VideoWeight.HIGH, true) in 260_000_000_000..290_000_000_000)
        val q = crea(archivo(60.0)); val pide = VideoRequest(size = VideoSize.P1080); val b = VideoSizes.bytes(p, VideoWeight.HIGH, true); val falta = b * 5 / 4 * 2 + 50_000_000
        AppDisk.fakeSpace = DiskSpace(1_000_000_000_000, falta - 1, null); VideoExport.render(q, pide, { false }, {}).error!!.let { assertTrue("hacen falta unos 340 MB y quedan 340 MB" in it, it) }; assertTrue(f.exportados.isEmpty())
        AppDisk.fakeSpace = DiskSpace(1_000_000_000_000, falta, null); VideoExport.render(q, pide, { false }, {}).let { assertNull(it.error); PhotoExport.discard(it.path!!) }
    }

    @Test fun cuandoSeAgrandaSeDice() {
        val hd = fuente(1920, 1080); val uhd = fuente(3840, 2160, "b"); val corta = fuente(1280, 720, "c")
        fun dice(s: Int?, vararg v: VideoSource, e: VideoEdit = v.fold(VideoEdit()) { a, b -> a.add(b) }) = VideoSizes.stretched(plan(s, *v, e = e)!!, plan(null, *v, e = e)!!, v.toList())
        for (s in listOf(null, 720, 1080)) assertNull(dice(s, hd)); assertEquals("Este tamaño agranda la imagen: se ve más grande, pero no gana detalle.", dice(1440, hd)); assertNull(dice(2160, uhd))
        assertEquals("Este tamaño agranda 1 de los 2 trozos. No gana detalle.", dice(2160, hd, uhd)); assertEquals("Este tamaño agranda 2 de los 3 trozos. No ganan detalle.", dice(2160, hd, uhd, corta))
        // Ya se agrandaba al montarlo: no es cosa del tamaño.
        assertEquals("El encuadre agranda 1 de los 2 trozos. No gana detalle.", dice(null, uhd, hd)); assertEquals("El encuadre agranda 1 de los 2 trozos. No gana detalle.", dice(2160, uhd, hd))
        val cerca = VideoEdit().add(uhd).let { e -> e.copy(clips = e.clips.map { it.copy(zoom = 2f) }) }; assertNull(dice(1080, uhd, e = cerca), "a la mitad, el zoom gasta los píxeles que sobraban"); assertEquals("El encuadre agranda la imagen: se ve más grande, pero no gana detalle.", dice(2160, uhd, e = cerca))
        // Girado se compara con su otro lado.
        val girado = VideoEdit().add(hd).let { e -> e.copy(clips = e.clips.map { it.copy(turns = 1) }) }; assertNull(dice(1080, hd, e = girado)); assertTrue("Este tamaño agranda la imagen" in dice(1440, hd, e = girado).orEmpty())
    }

    @Test fun loPedidoLlegaAlMotorYElOriginalNoCambia() {
        val p = crea(archivo(3.0)); val copia = File(VideoProjects.dir(p.id), p.sources[0].file); val antes = copia.readBytes()
        val r = VideoExport.render(p, VideoRequest(size = VideoSize.P2160, weight = VideoWeight.LIGHT), { false }, {}); assertNull(r.error); assertEquals(11_300_000, f.bits.single()); assertEquals(3840 to 2160, f.exportados.single().let { it.width to it.height }); assertTrue(antes.contentEquals(copia.readBytes()))
        assertEquals(File(r.path!!).length(), r.bytes); assertTrue("pesa ${r.bytes} B" in r.what!!(emptyList()), r.what!!(emptyList())); PhotoExport.discard(r.path!!)
        // La forma ha cambiado y ya no cabe: se dice, no se cambia de tamaño a escondidas.
        val ancho = crea(archivo(3.0, 2520, 1080)); VideoExport.render(ancho, VideoRequest(size = VideoSize.P2160), { false }, {}).error!!.let { assertTrue("no cabe en 4K (2160p)" in it, it) }; assertEquals(1, f.exportados.size)
    }

    /** Uno cancelado tarda en soltar la memoria: el siguiente espera. */
    @Test fun nuncaHayDosALaVez() = runBlocking {
        val p = crea(archivo(3.0)); val paso = CountDownLatch(1); var para = false; f.espera = { paso.await() }
        val uno = async(Dispatchers.Default) { VideoExport.one(p, VideoRequest(), { para }, {}) }; while (f.exportados.isEmpty()) delay(10); para = true
        val dos = async(Dispatchers.Default) { VideoExport.one(p, VideoRequest(), { false }, {}) }; delay(300); val van = f.exportados.size; f.espera = null; paso.countDown(); assertEquals(1, van)
        assertEquals(PhotoExport.CANCELLED, uno.await().error); dos.await().let { assertNull(it.error); PhotoExport.discard(it.path!!) }; assertTrue(!f.juntos)
    }

    private fun en(p: VideoProject, w: Int = 390, alto: Int = 844, letra: Float = 1f, tema: String = "sage", px: Float = 1f, block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) {
        val store = Store().apply { update { it.copy(themeKey = tema, animationsOn = false) } }; setContent { EnHiloInterfaz { AllThisIosApp(store, Screen.VideoProject(p.id)) } }; waitForIdle(); onNodeWithTag("editor-grupo-exportar").performClick(); waitForIdle(); block()
    }
    private fun SkikoComposeUiTest.hay(t: String) = onAllNodesWithTag(t).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.toca(t: String) { onNodeWithTag(t).performScrollTo().performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.texto(t: String) = onNodeWithTag(t).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()
    private fun SkikoComposeUiTest.puesto(t: String) = onNodeWithTag(t).fetchSemanticsNode().config[SemanticsProperties.Selected]

    @Test fun seEligeEnLaPantalla() { val p = crea(archivo(10.0)); en(p) {
        assertTrue(puesto("video-tamano-original") && puesto("video-calidad-alta") && !hay("video-ampliar") && !hay("video-tamano-falta")); assertTrue("Peso estimado: 19" in texto("video-peso") && "puede ser bastante distinto" in texto("video-peso"), texto("video-peso"))
        toca("video-tamano-2160"); assertTrue(puesto("video-tamano-2160") && !puesto("video-tamano-original")); assertTrue(texto("editor-medidas").startsWith("3840 × 2160 · ")); assertTrue("no gana detalle" in texto("video-ampliar")); val alta = texto("video-peso")
        assertTrue("3840 por 2160 píxeles, dura 10 segundos" in onNodeWithTag("editor-medidas").fetchSemanticsNode().config[SemanticsProperties.ContentDescription].joinToString())
        fun y(t: String) = onNodeWithTag(t).fetchSemanticsNode().positionInRoot.y
        assertTrue(y("video-ampliar") < y("editor-a-fotos"), "se avisa antes del botón")
        toca("video-calidad-ligera"); assertTrue(puesto("video-calidad-ligera") && alta != texto("video-peso")); assertTrue("menos pesa" in texto("video-calidad-nota"))
        // Reintentar repite lo mismo; al elegir otra cosa, el fallo de antes ya no cuenta.
        f.falla = "El iPhone no ha podido."; toca("editor-a-fotos"); waitUntil(timeoutMillis = 15_000) { hay("editor-exportar-fallo") }; toca("editor-exportar-reintentar"); waitUntil(timeoutMillis = 15_000) { f.bits.size == 2 && hay("editor-exportar-fallo") }; assertEquals(listOf(11_300_000, 11_300_000), f.bits.toList()); assertTrue(f.exportados.all { it.width == 3840 })
        f.falla = null; toca("video-tamano-720"); assertTrue(!hay("editor-exportar-fallo") && !hay("video-ampliar")); toca("editor-a-fotos"); waitUntil(timeoutMillis = 15_000) { hay("editor-exportada") }; assertTrue("(1280 × 720 · 0:10,0 · pesa " in texto("editor-exportada"), texto("editor-exportada")); assertEquals(1280, f.exportados.last().width)
    } }

    @Test fun siCambiaLaFormaSeRecolocaYSeDice() { val p = crea(archivo(10.0, 2520, 1080)); en(p) {
        assertTrue(!hay("video-tamano-2160") && hay("video-tamano-1440")); assertTrue("no cabe en 4K (2160p)" in texto("video-tamano-falta"), texto("video-tamano-falta"))
        onNodeWithTag("editor-grupo-encuadre").performClick(); waitForIdle(); toca("video-forma-4:5"); onNodeWithTag("editor-grupo-exportar").performClick(); waitForIdle(); assertTrue(!hay("video-tamano-falta")); toca("video-tamano-2160"); assertTrue(texto("editor-medidas").startsWith("2160 × 2700"))
        onNodeWithTag("editor-deshacer").performClick(); waitForIdle(); assertTrue(puesto("video-tamano-1440") && texto("editor-medidas").startsWith("3360 × 1440"), texto("editor-medidas")); toca("editor-a-fotos"); waitUntil(timeoutMillis = 15_000) { hay("editor-exportada") }; assertEquals(3360 to 1440, f.exportados.last().let { it.width to it.height })
    } }

    @Test fun cabeYSeCaptura() { org.junit.Assume.assumeTrue(System.getenv("SIN_CAPTURAS") == null); val mal = mutableListOf<String>(); val p = crea(archivo(10.0, 2520, 1080), archivo(6.0, 1080, 1920, 25f, tono = 0.08f)); val tags = listOf("video-tamano-original", "video-tamano-720", "video-tamano-1080", "video-tamano-1440", "video-calidad-alta", "video-calidad-normal", "video-calidad-ligera", "editor-a-fotos", "editor-compartir")
        fun SkikoComposeUiTest.foto(n: String) { waitForIdle(); Thread.sleep(500); waitForIdle(); File(out, "$n.png").writeBytes(Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        for ((w, a) in listOf(320 to 568, 430 to 932)) for (l in listOf(1f, 1.5f, 2f)) en(p, w, a, l, px = 2f) { val n = "${w}_letra${(l * 100).toInt()}"; toca("video-tamano-1440"); onNodeWithTag("editor-medidas").performScrollTo(); foto("video_peso_$n"); val r = onRoot().fetchSemanticsNode().size
            for (t in tags) { onNodeWithTag(t).performScrollTo(); waitForIdle(); val c = onNodeWithTag(t).fetchSemanticsNode().boundsInRoot; if (c.left < 0 || c.right > r.width + 1 || c.height < 87 || c.width < 87) mal += "$n $t $c" }; onNodeWithTag("video-calidad-alta").performScrollTo(); foto("video_peso_opciones_$n") }
        for (t in com.allthis.ios.ui.IosThemes.all) en(p, tema = t.key, px = 2f) { toca("video-tamano-1440"); foto("video_peso_tema_${t.key}") }
        assertTrue(mal.isEmpty(), mal.joinToString("\n"))
    }
}
