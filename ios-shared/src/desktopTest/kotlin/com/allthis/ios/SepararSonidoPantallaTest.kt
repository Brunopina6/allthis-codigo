package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.allthis.ios.VideoFicticio.Companion.S
import com.allthis.ios.VideoFicticio.Companion.archivo
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.Store
import com.allthis.ios.data.VideoEngine
import com.allthis.ios.data.VideoPicker
import com.allthis.ios.data.VideoProject
import com.allthis.ios.data.VideoProjects
import com.allthis.ios.data.VideoShelf
import com.allthis.ios.data.VideoSound
import com.allthis.ios.data.VideoSpot
import com.allthis.ios.data.liftOf
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.File
import java.util.concurrent.CountDownLatch
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** «Separar sonido» y «Sonido de un vídeo» en el editor, y lo que queda en el disco. Que iOS lo saque bien lo prueba el iPhone simulado (VideoCases.kt). */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class SepararSonidoPantallaTest {
    private val f = VideoFicticio(); private lateinit var p: VideoProject; private val out = File("build/capturas-editor").apply { mkdirs() }
    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-separar").toFile().path); VideoEngine.fake = f
        p = VideoProjects.create(listOf(archivo(4.0), archivo(6.0), archivo(3.0, sonido = false)), "Ficticio", 1000).first.getOrThrow()
    }
    @After fun luego() { f.alSacar = null; val t = System.currentTimeMillis(); while (VideoShelf.state.value.busy && System.currentTimeMillis() - t < 15_000) Thread.sleep(20); VideoPicker.choice = emptyList(); VideoShelf.heard(p.id); VideoEngine.fake = null }
    private val g get() = VideoProjects.load(p.id).project!!
    private fun sonidos() = File(VideoProjects.dir(p.id)).list()!!.filter { it.startsWith("audio-") }
    /** Carpetas temporales con un sonido sacado o un vídeo traído. */
    private fun sobras() = File(AppDisk.temp()).listFiles().orEmpty().filter { it.name.startsWith("compartir-") && it.walk().any { x -> x.isFile } }.map { it.name }.toSet()
    private fun en(w: Int = 390, alto: Int = 844, letra: Float = 1f, px: Float = 1f, block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) {
        val store = Store().apply { update { it.copy(themeKey = "sage", animationsOn = false) } }
        setContent { EnHiloInterfaz { AllThisIosApp(store, Screen.VideoProject(p.id)) } }; waitForIdle(); block()
    }
    private fun SkikoComposeUiTest.hay(t: String) = onAllNodesWithTag(t).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.toca(t: String) { onNodeWithTag(t).let { n -> runCatching { n.performScrollTo() }; n.performClick() }; waitForIdle() }
    private fun SkikoComposeUiTest.va(t: Long) { onNodeWithTag("video-linea").performSemanticsAction(SemanticsActions.SetProgress) { it(t.toFloat()) }; waitForIdle() }
    private fun SkikoComposeUiTest.dice(t: String) = onNodeWithTag(t).fetchSemanticsNode().config[SemanticsProperties.ContentDescription].joinToString()
    private fun SkikoComposeUiTest.apagado(t: String) = SemanticsProperties.Disabled in onNodeWithTag(t).fetchSemanticsNode().config || onNodeWithTag(t).fetchSemanticsNode().config.getOrElseNullable(SemanticsProperties.StateDescription) { null } == "No disponible"
    private fun SkikoComposeUiTest.acaba() { waitUntil(timeoutMillis = 15_000) { !VideoShelf.state.value.busy }; waitForIdle() }
    /** El dato cambia en el hilo de la interfaz y la pantalla lo recibe un momento después: se espera a verlo, no solo a que termine el trabajo. */
    private fun SkikoComposeUiTest.avisa(t: String?) { runCatching { waitUntil(timeoutMillis = 15_000) { hay("video-trayendo") && aviso() == t } }; assertEquals(t, aviso()) }
    private fun SkikoComposeUiTest.aviso() = onNodeWithTag("video-trayendo").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()

    @Test fun separarElDelTrozo() = en {
        val antes = sobras(); va(5 * S); toca("editor-grupo-montaje"); toca("video-separar"); acaba()
        val e = g.edit; val m = e.sounds.single(); assertEquals(listOf(4 * S, 0L, 6 * S), listOf(m.start, m.from, m.to)); assertEquals(listOf(1f, 0f, 1f), e.clips.map { it.volume }); assertEquals("Sonido del vídeo", g.audios.single().name); assertEquals(1, sonidos().size); assertEquals(antes, sobras())
        // Queda elegido y con sus herramientas a mano; el trozo ya no se puede separar otra vez.
        assertTrue(hay("audio-dividir") && hay("musica-quitar")); assertTrue("suena de 4 segundos a 10 segundos" in dice("video-audio-1"), dice("video-audio-1")); toca("editor-atras"); toca("editor-grupo-montaje"); assertTrue(apagado("video-separar")); va(11 * S); assertTrue(apagado("video-separar"), "no tiene sonido")
        // Un solo paso.
        toca("editor-deshacer"); assertEquals(p.edit, g.edit); toca("editor-rehacer"); assertEquals(e, g.edit)
        // Y se vuelve a abrir igual.
        assertEquals(e, VideoProjects.load(p.id).project!!.edit)
    }

    @Test fun elSonidoDeOtroVideo() = en {
        val antes = sobras(); VideoPicker.choice = listOf(archivo(7.0)); toca("editor-grupo-audio"); toca("audio-de-video"); acaba()
        assertEquals(listOf(0L, 7 * S), g.edit.sounds.single().let { listOf(it.start, it.to) }); assertEquals(3, g.sources.size, "el vídeo no se queda"); assertEquals("Sonido de otro vídeo", g.audios.single().name); assertTrue(hay("musica-volumen")); toca("editor-listo")
        va(2 * S); VideoPicker.choice = listOf(archivo(3.0)); toca("audio-de-video-archivos"); acaba(); assertEquals(2 * S, g.edit.sounds[1].start); assertEquals(antes, sobras(), "ni el vídeo elegido ni nada a medias")
        toca("editor-listo"); VideoPicker.choice = listOf(archivo(3.0, sonido = false)); toca("audio-de-video"); acaba(); avisa("Ese vídeo no tiene sonido."); assertEquals(2, g.edit.sounds.size); assertEquals(antes, sobras())
        f.noSaca = "No queda espacio en el iPhone para el sonido."; VideoPicker.choice = listOf(archivo(3.0)); toca("audio-de-video"); acaba(); avisa(f.noSaca); assertEquals(2, sonidos().size); assertEquals(antes, sobras())
    }

    @Test fun cancelarYCambiarMientrasTanto() = en {
        val antes = sobras(); var puerta = CountDownLatch(1); var dentro = CountDownLatch(1); f.alSacar = { dentro.countDown(); puerta.await() }
        toca("editor-grupo-montaje"); toca("video-separar"); dentro.await(); waitForIdle(); avisa("Sacando el sonido del vídeo…"); toca("video-cancelar"); puerta.countDown(); acaba(); assertEquals(p.edit, g.edit); waitUntil(timeoutMillis = 15_000) { !hay("video-trayendo") }; assertEquals(antes, sobras())
        // El trozo se quita mientras se saca: se dice y no cambia nada más.
        puerta = CountDownLatch(1); dentro = CountDownLatch(1); toca("video-separar"); dentro.await(); toca("video-quitar"); val e = g.edit; puerta.countDown(); acaba(); avisa(VideoShelf.MOVED); assertEquals(e, g.edit); assertEquals(0, sonidos().size); assertEquals(antes, sobras())
    }

    /** Borrado mientras se saca: no vuelve ni deja una carpeta vacía. */
    @Test fun borradoMientrasTanto() { val puerta = CountDownLatch(1); val dentro = CountDownLatch(1); f.alSacar = { dentro.countDown(); puerta.await() }; val antes = sobras(); val ui = kotlinx.coroutines.Dispatchers.Default
        VideoShelf.separate(p, p.edit.liftOf(p.edit.clips[0].id, false, p.sources)!!, ui); dentro.await(); VideoShelf.delete(p.id, ui); val t = System.currentTimeMillis(); while (p.id in VideoShelf.state.value.deleting) { check(System.currentTimeMillis() - t < 15_000); Thread.sleep(10) }
        puerta.countDown(); while (VideoShelf.state.value.busy) { check(System.currentTimeMillis() - t < 30_000); Thread.sleep(10) }; assertTrue(!File(VideoProjects.dir(p.id)).exists()); assertEquals(antes, sobras()) }

    @Test fun elDeUnVideoDeEncima() = en {
        va(S); toca("editor-grupo-encima"); VideoPicker.choice = listOf(archivo(2.0)); toca("encima-anadir"); waitUntil(timeoutMillis = 15_000) { g.edit.tops.size == 1 && !VideoShelf.state.value.busy }; waitForIdle(); toca("encima-separar"); acaba()
        assertEquals(S, g.edit.sounds.single().start); assertEquals(0f, g.edit.tops.single().clip.volume); assertTrue(g.edit.clips.all { it.volume == 1f })
    }

    /** Con el editor ya cerrado, el sonido va al proyecto guardado; y si no caben más, se dice. */
    @Test fun sinElEditorAbierto() {
        fun espera() { val t = System.currentTimeMillis(); while (VideoShelf.state.value.busy) { check(System.currentTimeMillis() - t < 15_000); Thread.sleep(20) } }
        VideoShelf.separate(p, p.edit.liftOf(p.edit.clips[0].id, false, p.sources)!!, kotlinx.coroutines.Dispatchers.Default); espera(); assertEquals(0f, g.edit.clips[0].volume); assertEquals(1, g.edit.sounds.size); assertNull(VideoShelf.state.value.note)
        val lleno = g.let { q -> q.copy(history = q.history.push(q.edit.copy(sounds = List(VideoSound.MOST) { i -> q.edit.sounds[0].copy(id = i + 1) }))) }; VideoProjects.save(lleno).getOrThrow(); VideoPicker.choice = listOf(archivo(3.0))
        VideoShelf.pickVideoSound(lleno, false, VideoSpot(), kotlinx.coroutines.Dispatchers.Default); espera(); assertEquals(VideoShelf.FULL, VideoShelf.state.value.note?.second)
    }

    @Test fun capturas() { if (System.getenv("SIN_CAPTURAS") != null) return
        for ((n, w, h, letra) in listOf(listOf("430", 430, 932, 1f), listOf("320", 320, 568, 1f), listOf("320-200", 320, 568, 2f))) { antes(); en(w as Int, h as Int, letra as Float, 2f) {
            fun foto(t: String) { waitForIdle(); File(out, "separar_${n}_$t.png").writeBytes(Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
            toca("editor-grupo-montaje"); onNodeWithTag("video-separar").performScrollTo(); foto("herramienta"); val puerta = CountDownLatch(1); f.alSacar = { puerta.await() }; toca("video-separar"); foto("sacando"); puerta.countDown(); acaba(); f.alSacar = null; foto("separado"); onNodeWithTag("audio-de-video").performScrollTo(); foto("anadir")
        } } }
}
