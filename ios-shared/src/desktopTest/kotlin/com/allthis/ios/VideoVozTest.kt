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
import com.allthis.ios.VideoFicticio.Companion.audio
import com.allthis.ios.data.Device
import com.allthis.ios.data.Store
import com.allthis.ios.data.VideoEngine
import com.allthis.ios.data.VideoPicker
import com.allthis.ios.data.VideoProject
import com.allthis.ios.data.VideoProjects
import com.allthis.ios.data.VideoShelf
import com.allthis.ios.data.VideoSpot
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Bloque 4e: grabar la voz viendo el vídeo. La grabadora es de mentira: prueba dónde queda lo grabado y que no se pierde, no el micrófono. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class VideoVozTest {
    private val f = VideoFicticio(); private lateinit var p: VideoProject; private val out = File("build/capturas-editor").apply { mkdirs() }
    private var graba = 5.0
    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-video-voz").toFile().path); VideoEngine.fake = f
        p = VideoProjects.create(listOf(archivo(10.0), archivo(6.0)), "Ficticio", 1000).first.getOrThrow()
        Device.micAllowed = true; Device.recordTo = { r -> File(r).also { it.parentFile.mkdirs() }.writeText("audio;${(graba * S).toLong()}") }; Device.recordSeconds = graba; Device.recordAt = 0.0
    }
    @After fun luego() { VideoPicker.choice = emptyList(); VideoShelf.dropKept(); VideoShelf.heard(p.id); VideoEngine.fake = null; Device.micAllowed = true; Device.recordTo = null; Device.recordAt = null; Device.canRecord = true; Device.headset = false; Device.interrupted = false; Device.recording = false; Device.slowMic = null; Device.recordSeconds = 4.0 }

    private val g get() = VideoProjects.load(p.id).project!!; private val sonidos get() = g.edit.sounds
    private fun en(w: Int = 390, alto: Int = 844, letra: Float = 1f, px: Float = 1f, block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) {
        val store = Store().apply { update { it.copy(themeKey = "sage", animationsOn = false) } }
        setContent { EnHiloInterfaz { AllThisIosApp(store, Screen.VideoProject(p.id)) } }; waitForIdle(); block()
    }
    private fun SkikoComposeUiTest.hay(t: String) = onAllNodesWithTag(t).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.toca(t: String) { onNodeWithTag(t).let { n -> runCatching { n.performScrollTo() }; n.performClick() }; waitForIdle() }
    private fun SkikoComposeUiTest.texto(t: String) = onNodeWithTag(t).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()
    private fun SkikoComposeUiTest.va(t: Long) { onNodeWithTag("video-linea").performSemanticsAction(SemanticsActions.SetProgress) { it(t.toFloat()) }; waitForIdle() }
    private fun SkikoComposeUiTest.voz() { toca("editor-grupo-audio"); toca("editor-grupo-voz") }
    private fun SkikoComposeUiTest.guardada() { waitUntil(timeoutMillis = 15_000) { !VideoShelf.state.value.busy }; waitForIdle() }
    /** El vídeo va por [t] cuando la grabadora va por [r]. */
    private fun SkikoComposeUiTest.pasa(t: Long, r: Double) { runOnUiThread { Device.recordAt = r; f.t.time(t) } }

    @Test fun quedaDondeSeDijo() = en {
        va(3 * S); voz(); toca("voz-grabar"); assertTrue(f.t.suena && f.t.callado == true && Device.recording); assertTrue(hay("voz-parar") && !hay("voz-grabar"))
        // La grabadora lleva 0,4 s cuando la imagen echa a andar.
        pasa(3 * S + S / 10, 0.5); pasa(3 * S + S / 2, 0.9); pasa(5 * S, 2.4); assertTrue("0:02,0" in texto("voz-tiempo")); toca("voz-parar"); guardada()
        assertTrue(!f.t.suena && f.t.callado == null && !Device.recording); val v = sonidos.single(); assertTrue(v.voice); assertEquals(3 * S to 1f, v.start to v.volume); assertTrue(abs(v.from - S * 4 / 10) < S / 100, "${v.from / S.toFloat()}"); assertEquals(5 * S, v.to); assertEquals("Voz 1", g.audios.single().name)
        assertTrue(hay("voz-escuchar") && !hay("video-trayendo")); toca("voz-escuchar"); assertTrue(f.t.suena); assertEquals(3 * S, f.t.sitios.last())
        // Repetir la toma quita la anterior y empieza en el mismo sitio; las dos se pueden deshacer.
        toca("voz-otra"); pasa(3 * S + S / 2, 0.5); toca("voz-parar"); guardada(); assertEquals(listOf(3 * S to 0L), sonidos.map { it.start to it.from }); assertEquals("Voz 2", g.audio(sonidos.single().file)!!.name)
        toca("editor-deshacer"); assertTrue(sonidos.isEmpty()); toca("editor-deshacer"); assertEquals(v, sonidos.single())
    }

    /** Se acaba sola: al llegar al final, si iOS la corta y al salir del editor. Lo grabado se guarda siempre. */
    @Test fun seAcabaSolaSinPerderse() { en {
        voz(); toca("voz-grabar"); pasa(S, 1.0); runOnUiThread { f.t.time(16 * S - 1000); f.t.suena = false; f.t.end() }; waitUntil(timeoutMillis = 5000) { !Device.recording }; guardada(); assertEquals(1, sonidos.size)
        va(0); toca("voz-grabar"); pasa(S, 1.0); Device.interrupted = true; waitUntil(timeoutMillis = 5000) { !hay("voz-parar") }; Device.interrupted = false; guardada(); assertEquals(2, sonidos.size); assertTrue("cortado" in texto("video-trayendo"))
        toca("voz-grabar"); toca("editor-listo"); assertTrue(!Device.recording); guardada(); assertEquals(3, sonidos.size); toca("editor-grupo-voz"); toca("voz-grabar"); assertTrue(Device.recording); toca("editor-volver"); assertTrue(!Device.recording); guardada() }
        assertEquals(4, sonidos.size); assertNull(VideoShelf.state.value.kept)
    }

    @Test fun loQueNoSePuede() { en {
        voz(); Device.micAllowed = false; toca("voz-grabar"); assertTrue("permiso" in texto("voz-problema") && !Device.recording); Device.micAllowed = true; Device.canRecord = false; toca("voz-grabar"); assertTrue("No se pudo" in texto("voz-problema")); assertTrue(!f.t.suena)
        Device.canRecord = true; Device.recordSeconds = null; toca("voz-grabar"); toca("voz-parar"); assertTrue("vacía" in texto("voz-problema")); assertTrue(sonidos.isEmpty())
        // El permiso llega cuando ya se ha salido: no se graba nada.
        var di: (() -> Unit)? = null; Device.slowMic = { di = it }; toca("voz-grabar"); toca("editor-listo"); runOnUiThread { di!!() }; waitForIdle(); assertTrue(!Device.recording)
        Device.slowMic = null; Device.headset = true; toca("editor-grupo-voz"); toca("voz-grabar"); assertEquals(false, f.t.callado); assertTrue("auriculares" in texto("voz-como"))
    } }

    /** Si el proyecto no se puede guardar, la voz no se pierde: se vuelve a intentar. */
    @Test fun siNoSePuedeGuardarSeConserva() = en {
        voz(); toca("voz-grabar"); pasa(S, 1.0); val dir = File(VideoProjects.dir(p.id)); val vs = p.sources.map { File(dir, it.file) }; val era = vs.map { it.readText() }; vs.forEach { assertTrue(it.delete()) }
        toca("voz-parar"); guardada(); assertTrue(sonidos.isEmpty()); assertTrue(hay("voz-reintentar") && !hay("voz-grabar")); assertTrue(File(VideoShelf.state.value.kept!!.path).exists()); assertTrue(dir.list()!!.none { it.startsWith("audio-") })
        vs.forEachIndexed { i, v -> v.writeText(era[i]) }; toca("voz-reintentar"); guardada(); assertEquals(1, sonidos.size); assertNull(VideoShelf.state.value.kept); assertTrue(hay("voz-grabar"))
    }

    /** Con música, la voz entra a todo volumen y la música no se toca; el proyecto se lee igual. */
    @Test fun conMusicaYAlVolverAAbrir() {
        p = VideoProjects.score(p, VideoProjects.takeSound(p.id, audio(8.0, "Canción.mp3")).first!!)!!; val m = p.edit.sounds.single(); val q = VideoProjects.score(p, VideoProjects.takeSound(p.id, audio(3.0, "Voz 1.m4a")).first!!, VideoSpot(2 * S, lead = S / 2, voice = true))!!; VideoProjects.save(q).getOrThrow()
        assertEquals(q.history, g.history); assertEquals(m, sonidos[0]); assertEquals(1f to S / 2, sonidos[1].let { it.volume to it.from }); assertTrue("\"voice\"" !in File(VideoProjects.dir(p.id), "proyecto.json").readText().substringBefore("\"voice\":true"))
    }

    @Test fun cabeYSeCaptura() { val mal = mutableListOf<String>()
        for ((w, alto) in listOf(320 to 568, 430 to 932)) for (l in listOf(1f, 2f)) { val n = "video_voz_${w}_letra${(l * 100).toInt()}"; en(w, alto, l, 2f) {
            fun foto(t: String) { waitForIdle(); if (System.getenv("SIN_CAPTURAS") == null) File(out, "${n}_$t.png").writeBytes(Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
            fun mira(vararg ts: String) { for (t in ts) { val c = onNodeWithTag(t).performScrollTo().fetchSemanticsNode().boundsInRoot; if (c.left < 0 || c.right > w * 2 + 1 || c.height < 87) mal += "$n $t $c" } }
            voz(); mira("voz-grabar"); foto("antes"); toca("voz-grabar"); pasa(2 * S, 2.0); waitForIdle(); mira("voz-parar"); foto("grabando"); toca("voz-parar"); guardada(); mira("voz-grabar", "voz-escuchar", "voz-otra", "voz-quitar"); onNodeWithTag("voz-grabar").performScrollTo(); foto("hecha"); toca("voz-quitar") } }
        assertTrue(mal.isEmpty(), mal.joinToString("\n"))
    }
}
