package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.unit.Density
import com.allthis.ios.VideoFicticio.Companion.S
import com.allthis.ios.VideoFicticio.Companion.archivo
import com.allthis.ios.VideoFicticio.Companion.audio
import com.allthis.ios.data.Store
import com.allthis.ios.data.VideoAudio
import com.allthis.ios.data.VideoClip
import com.allthis.ios.data.VideoEdit
import com.allthis.ios.data.VideoEngine
import com.allthis.ios.data.VideoPicker
import com.allthis.ios.data.VideoProject
import com.allthis.ios.data.VideoProjects
import com.allthis.ios.data.VideoShelf
import com.allthis.ios.data.VideoSource
import com.allthis.ios.data.VideoSpot
import com.allthis.ios.data.VideoTime
import com.allthis.ios.data.loopSound
import com.allthis.ios.data.sound
import com.allthis.ios.data.splitSound
import com.allthis.ios.data.trimSound
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Bloque 4d: a un proyecto le falta la copia de un vídeo o de un audio. Nada cambia hasta que se elige otro o se quita, y el resto del montaje se conserva. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class VideoFaltaTest {
    private val f = VideoFicticio(); private lateinit var p: VideoProject; private val out = File("build/capturas-editor").apply { mkdirs() }
    private val dir get() = File(VideoProjects.dir(p.id)); private fun json() = File(dir, "proyecto.json").readText()
    private fun quita(file: String) = assertTrue(File(dir, file).delete())
    private fun lee() = VideoProjects.load(p.id)

    /** Dos vídeos, el primero dividido, y una canción; con pasos para deshacer. */
    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-video-falta").toFile().path); VideoEngine.fake = f
        p = VideoProjects.create(listOf(archivo(10.0), archivo(6.0, 1080, 1920, 25f)), "Ficticio", 1000).first.getOrThrow()
        p = p.copy(history = p.history.push(p.edit.split(4 * S) { S / 30 }!!)); p = VideoProjects.score(p, VideoProjects.takeSound(p.id, audio(8.0, "Canción.mp3")).first!!, VideoSpot(S))!!; VideoProjects.save(p).getOrThrow()
    }
    @After fun luego() { VideoPicker.choice = emptyList(); VideoPicker.error = null; VideoShelf.heard(p.id); VideoEngine.fake = null }

    @Test fun elMismoTrozoConOtroArchivo() {
        val a = VideoSource("video-a.mov", 1920, 1080, 10 * S, 30f); val e = VideoEdit().add(a).split(6 * S) { S / 30 }!!; fun s(seg: Double) = VideoSource("video-b.mov", 640, 480, (seg * S).toLong(), 30f)
        fun va(seg: Double) = e.instead(a.file, s(seg)).clips.map { it.from to it.to }
        assertEquals(e.clips.map { it.copy(file = "video-b.mov") }, e.instead(a.file, s(10.0)).clips); assertEquals(listOf(0L to 6 * S, 4 * S to 8 * S), va(8.0), "cabe igual de largo, algo antes"); assertEquals(listOf(0L to 3 * S, 0L to 3 * S), va(3.0)); assertEquals(e, e.instead("otro.mov", s(3.0)))
        val r = Random(4); repeat(2000) { val dur = r.nextLong(VideoClip.LEAST, 12 * S); var x = VideoEdit().add(a); repeat(3) { x = x.split(r.nextLong(0, x.duration)) { S / 30 } ?: x; x = x.speed(r.nextInt(x.clips.size), listOf(0.25f, 1f, 1.7f, 4f).random(r)) }; val b = VideoSource("video-b.mov", 640, 480, dur, listOf(24f, 29.97f, 60f).random(r))
            for (c in x.instead(a.file, b).clips) assertTrue(c.from >= 0 && c.to <= dur && c.length >= VideoClip.LEAST - 1, "$c en $dur") }
        val n = VideoAudio("audio-1.mp3", 8 * S); val l = VideoEdit().add(a).sound(n, 0.3f, S).loopSound(1, true); val m = l.instead(n.file, VideoAudio("audio-2.mp3", 3 * S)).sounds[0]; assertEquals(listOf(0L, 3 * S, S), listOf(m.from, m.to, m.start)); assertTrue(m.loops && m.volume == 0.3f)
    }

    @Test fun elegirOtroDejaElRestoIgual() {
        val v = p.sources[0].file; val era = json(); quita(v); lee().let { assertEquals(listOf(v), it.lost); assertEquals("Falta la copia de un vídeo", it.problem) }; assertEquals(era, json(), "mirar no cambia nada")
        // Lo que no vale no toca nada ni deja restos.
        val hay = dir.list()!!.toSet(); assertTrue(VideoProjects.mend(p.id, v, VideoFicticio.roto()) != null); assertEquals(era, json()); assertEquals(hay, dir.list()!!.toSet())
        assertNull(VideoProjects.mend(p.id, v, archivo(10.0, 640, 480), 7000)); val q = lee(); assertNull(q.problem); assertEquals(p.history.states.map { e -> e.clips.map { it.id to it.length } }, q.project!!.history.states.map { e -> e.clips.map { it.id to it.length } }); assertEquals(p.edit.sounds, q.project!!.edit.sounds); assertTrue(q.project!!.history.canUndo && v !in q.project!!.history.files); assertEquals(640, q.project!!.sources[0].width)
        // El audio, más corto: se dice.
        val m = p.audios[0].file; quita(m); assertEquals(listOf(m), lee().lost); assertTrue("más corto" in VideoProjects.mend(p.id, m, audio(3.0))!!); lee().let { assertNull(it.problem); assertEquals(3 * S, it.project!!.edit.sounds[0].to); assertEquals(S, it.project!!.edit.sounds[0].start) }
    }

    /** Si la copia vuelve mientras se elige, no se cambia por otra. */
    @Test fun siVuelveNoSeCambia() { val v = p.sources[0].file; val t = File(dir, v).readText(); quita(v); File(dir, v).writeText(t); val era = json(); assertNull(VideoProjects.mend(p.id, v, archivo(3.0))); assertNull(VideoProjects.drop(p.id, v)); assertEquals(era, json()) }

    @Test fun quitarGuardaAntesComoEstaba() {
        val (v, w) = p.sources.map { it.file }; val era = json(); quita(v); assertNull(VideoProjects.drop(p.id, v)); assertEquals(listOf(era), dir.listFiles()!!.filter { it.name.startsWith("antes-") }.map { it.readText() })
        lee().let { e -> assertNull(e.problem); assertEquals(listOf(w), e.project!!.edit.clips.map { it.file }); assertEquals(p.edit.sounds, e.project!!.edit.sounds); assertEquals(e.project, VideoProjects.tidy(e.project!!)) }
        // El último no se puede quitar, solo cambiar.
        quita(w); assertTrue(!VideoProjects.canDrop(lee(), w)); val ya = json(); assertTrue("único" in VideoProjects.drop(p.id, w)!!); assertEquals(ya, json()); assertNull(VideoProjects.mend(p.id, w, archivo(6.0))); assertNull(lee().problem)
    }

    /** Con el archivo equivocado, lo de antes sigue guardado. */
    @Test fun cambiarTambienGuardaAntes() { val v = p.sources[0].file; val era = json(); quita(v); assertTrue("más corto" in VideoProjects.mend(p.id, v, archivo(1.0), 7000)!!); assertEquals(listOf(era), dir.listFiles()!!.filter { it.name.startsWith("antes-") }.map { it.readText() }); val q = lee().project!!; assertEquals(q, VideoProjects.tidy(q)) }

    /** Sin ningún vídeo, el audio también se puede arreglar o quitar; y los vídeos, después. */
    @Test fun sinNingunVideo() { val m = p.audios[0].file; p.sources.forEach { quita(it.file) }; quita(m); assertNull(VideoProjects.mend(p.id, m, audio(8.0), 7000)); assertEquals(2, lee().lost.size); quita(lee().project!!.audios[0].file); assertNull(VideoProjects.drop(p.id, lee().project!!.audios[0].file)); assertTrue(lee().project!!.edit.sounds.isEmpty()); for (s in p.sources) assertNull(VideoProjects.mend(p.id, s.file, archivo(10.0))); assertNull(lee().problem)
        // Uno que ya no se usa no cuenta para poder quitar el otro.
        val q = lee().project!!; val (a, b) = q.sources.map { it.file }; VideoProjects.save(q.copy(history = com.allthis.ios.data.VideoHistory(listOf(q.edit.copy(clips = q.edit.clips.filter { it.file == a }))))).getOrThrow(); quita(a); assertTrue(File(dir, b).exists() && !VideoProjects.canDrop(lee(), a)) }

    /** Mientras se arregla no se borra: al guardarlo volvería. */
    @Test fun noSeBorraMientrasSeArregla() { val v = p.sources[0].file; quita(v); val sigue = java.util.concurrent.CountDownLatch(1); f.alLeer = { sigue.await() }; VideoPicker.choice = listOf(archivo(10.0)); VideoShelf.mend(p.id, v, false, kotlinx.coroutines.Dispatchers.Default); assertTrue(VideoShelf.state.value.mending); VideoShelf.delete(p.id, kotlinx.coroutines.Dispatchers.Default); assertTrue("Espera" in VideoShelf.state.value.message!! && p.id !in VideoShelf.state.value.deleting)
        sigue.countDown(); val fin = System.currentTimeMillis() + 10_000; while (VideoShelf.state.value.busy && System.currentTimeMillis() < fin) Thread.sleep(20); assertTrue(!VideoShelf.state.value.mending); assertNull(lee().problem); VideoShelf.say(null) }

    @Test fun dejarDeRepetirMediaVuelta() { val n = VideoAudio("audio-1.mp3", 8 * S); val e = VideoEdit().add(VideoSource("video-a.mov", 1920, 1080, 20 * S, 30f)).sound(n, 1f).loopSound(1, true).let { it.splitSound(it.sounds[0].id, 3 * S)!! }
        val x = e.loopSound(e.sounds[0].id, false).loopSound(e.sounds[1].id, false); assertEquals(listOf(listOf(0L, 0L, 3 * S), listOf(3 * S, 3 * S, 8 * S)), x.sounds.map { listOf(it.start, it.from, it.to) })
        // Uno que empieza cuando el vídeo ya ha acabado no pasa a repetirse sin fin por estirarlo.
        val z = e.copy(sounds = listOf(e.sounds[0].copy(start = 30 * S))); assertEquals(z, z.trimSound(1, false, z.sounds[0].end, 8 * S)) }

    // --- Pantalla ---
    private fun en(w: Int = 390, alto: Int = 844, letra: Float = 1f, px: Float = 1f, block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) {
        val store = Store().apply { update { it.copy(themeKey = "sage", animationsOn = false) } }
        setContent { EnHiloInterfaz { AllThisIosApp(store, Screen.VideoProject(p.id)) } }; waitForIdle(); block()
    }
    private fun SkikoComposeUiTest.hay(t: String) = onAllNodes(androidx.compose.ui.test.hasTestTag(t)).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.toca(t: String) { onNodeWithTag(t).performScrollTo().performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.espera(t: String) = waitUntil(timeoutMillis = 15_000) { hay(t) }

    @Test fun seArreglaEnPantalla() { val v = p.sources[0].file; quita(v); quita(p.audios[0].file); en {
        assertTrue(hay("video-falta") && !hay("video-reproducir")); VideoPicker.error = "No se ha podido traer."; toca("video-falta-1-fotos"); assertTrue(hay("video-trayendo") && hay("video-falta-2")); VideoPicker.error = null
        VideoPicker.choice = listOf(archivo(10.0)); toca("video-falta-1-fotos"); waitUntil(timeoutMillis = 15_000) { !hay("video-falta-2") && !VideoShelf.state.value.busy }; assertTrue(hay("video-falta"))
        VideoPicker.choice = listOf(audio(3.0)); toca("video-falta-1-archivos"); espera("video-reproducir"); assertTrue(hay("video-trayendo"), "se dice que es más corto"); assertEquals(3, f.t.planes.last().first.parts.size)
    } }

    @Test fun quitarloPreguntaAntes() { quita(p.audios[0].file); en { val era = json(); toca("video-falta-1-quitar"); assertEquals(era, json()); onNodeWithTag("video-falta-quitar-si").performClick(); espera("video-reproducir"); assertTrue(lee().project!!.edit.sounds.isEmpty()) } }

    /** Al volver la copia basta con mirar otra vez. */
    @Test fun volverAMirar() { val v = p.sources[0].file; val t = File(dir, v).readText(); quita(v); en { File(dir, v).writeText(t); toca("video-falta-mirar"); espera("video-reproducir") } }

    @Test fun cabeYSeCaptura() { quita(p.sources[0].file); quita(p.audios[0].file); val mal = mutableListOf<String>()
        for ((w, alto) in listOf(320 to 568, 430 to 932)) for (l in listOf(1f, 2f)) en(w, alto, l, 2f) { val n = "video_falta_${w}_letra${(l * 100).toInt()}"
            for (t in listOf("video-falta-1-fotos", "video-falta-1-archivos", "video-falta-1-quitar", "video-falta-2-archivos", "video-falta-mirar")) { val c = onNodeWithTag(t).performScrollTo().fetchSemanticsNode().boundsInRoot; if (c.left < 0 || c.right > w * 2 + 1 || c.height < 87) mal += "$n $t $c" }
            onNodeWithTag("video-falta").performScrollTo(); waitForIdle(); if (System.getenv("SIN_CAPTURAS") == null) File(out, "$n.png").writeBytes(Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        assertTrue(mal.isEmpty(), mal.joinToString("\n"))
    }
}
