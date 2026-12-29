package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.*
import com.allthis.ios.ui.IosThemes
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.assertTrue

/** Capturas del editor de vídeo de verdad. En el PC no se reproduce vídeo: el hueco de la imagen (de color liso) se rellena aquí con un paisaje calculado; lo demás es la app. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class AllEditVideoCapturasTest {
    private val out = File(System.getenv("ALLTHIS_CAPTURAS_ALLEDIT")?.let { "$it/video-real" } ?: "build/capturas-alledit-video").apply { mkdirs() }
    private val f = VideoFicticio(); private val S = VideoTime.SECOND; private lateinit var id: String
    private fun paisaje(n: String, w: Int, h: Int): BufferedImage? { val a = System.getenv("ALLTHIS_FOTOS_MUESTRA")?.let { File(it, "$n.png") }?.takeIf { it.exists() } ?: return null; val i = ImageIO.read(a); val k = maxOf(w / i.width.toDouble(), h / i.height.toDouble())
        return BufferedImage(w, h, BufferedImage.TYPE_INT_RGB).also { val g = it.createGraphics(); g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC); val x = (i.width * k).toInt(); val y = (i.height * k).toInt(); g.drawImage(i, (w - x) / 2, (h - y) / 2, x, y, null); g.dispose() } }

    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-alledit-v").toFile().path); VideoPicker.choice = emptyList(); VideoPicker.error = null; VideoPicker.hold = false; NodeLock.lockAll(); Biometrics.available = null
        VideoEngine.fake = object : VideoFake by f { override fun frames(path: String, times: List<Long>, side: Int, go: () -> Boolean, each: (Long, ByteArray) -> Unit) { val i = paisaje(if (path.substringAfterLast('/') == VideoProjects.load(id).project?.sources?.get(0)?.file) "alta" else "tarde", 200, 300) ?: return f.frames(path, times, side, go, each); val b = ByteArrayOutputStream().also { ImageIO.write(i, "jpg", it) }.toByteArray(); times.forEach { each(it, b) } } }
        id = VideoProjects.create(listOf(VideoFicticio.archivo(9.0, 1080, 1920), VideoFicticio.archivo(6.0, 1080, 1920)), "Paseo", 1000).first.getOrThrow().id
    }
    @After fun luego() { VideoPicker.cancel(); VideoEngine.fake = null }
    private fun musica() { val p = VideoProjects.load(id).project!!; val a = VideoProjects.takeSound(id, VideoFicticio.audio(12.0, "Tarde tranquila.m4a"), 2000).first!!; VideoProjects.save(VideoProjects.score(p, a, now = 2000)!!).getOrThrow() }

    private fun en(w: Int, alto: Int, letra: Float = 1f, tema: String = "emerald", block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * 2f, alto * 2f), Density(2f, letra)) {
        val store = Store().apply { update { it.copy(themeKey = tema, animationsOn = false) } }; setContent { EnHiloInterfaz { AllThisIosApp(store, Screen.VideoProject(id)) } }; waitForIdle(); onNodeWithTag("video-linea").performSemanticsAction(SemanticsActions.SetProgress) { it(1.2f * S) }; waitForIdle(); block()
    }
    private fun SkikoComposeUiTest.foto(n: String) {
        waitForIdle(); Thread.sleep(700); waitForIdle(); val png = Image.makeFromBitmap(onAllNodes(isRoot())[0].captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes; val im = ImageIO.read(ByteArrayInputStream(png)); val c = onNodeWithTag("video-superficie", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val x = c.left.toInt(); val y = c.top.toInt(); paisaje("alta", c.width.toInt() + 1, c.height.toInt() + 1)?.let { p -> for (j in 0 until p.height) for (i in 0 until p.width) if (x + i in 0 until im.width && y + j in 0 until im.height && im.getRGB(x + i, y + j) and 0xFFFFFF == 0x35506B) im.setRGB(x + i, y + j, p.getRGB(i, j)) }
        ImageIO.write(im, "png", File(out, "$n.png"))
    }

    @Test fun capturas() {
        en(430, 932) { foto("sin_musica_430") }; musica()
        for ((w, h) in listOf(320 to 568, 430 to 932)) for (l in listOf(1f, 1.5f, 2f)) en(w, h, l) { val n = "${w}_letra${(l * 100).toInt()}"; foto("inicio_$n"); for (g in listOf("montaje", "audio", "recortar", "velocidad", "encuadre", "formato", "color", "exportar")) { irAlGrupo(g); foto("${g}_$n") } }
        en(430, 932) { onNodeWithTag("video-completa").performClick(); foto("completa_430") }
        en(844, 390) { foto("tumbado"); irAlGrupo("velocidad"); foto("tumbado_velocidad") }
        for (t in IosThemes.all) en(430, 932, tema = t.key) { irAlGrupo("montaje"); foto("tema_${t.key}") }
        assertTrue(out.listFiles()!!.isNotEmpty())
    }
}
