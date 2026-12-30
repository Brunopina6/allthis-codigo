package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.allthis.ios.VideoFicticio.Companion.S
import com.allthis.ios.VideoFicticio.Companion.archivo
import com.allthis.ios.VideoFicticio.Companion.roto
import com.allthis.ios.data.GoTo
import com.allthis.ios.data.MediaSave
import com.allthis.ios.data.OwnNodes
import com.allthis.ios.data.PhotoExporter
import com.allthis.ios.data.Store
import com.allthis.ios.data.VideoClip
import com.allthis.ios.data.VideoEngine
import com.allthis.ios.data.VideoPicker
import com.allthis.ios.data.VideoProject
import com.allthis.ios.data.VideoProjects
import com.allthis.ios.data.VideoShelf
import com.allthis.ios.ui.IosThemes
import com.allthis.core.common.modules.NodeIds
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Before
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.requiredSize
import org.junit.Test
import com.allthis.ios.data.VideoEdit
import com.allthis.ios.data.VideoFrames
import com.allthis.ios.data.VideoHistory
import com.allthis.ios.data.VideoPlan
import com.allthis.ios.data.VideoSlope
import com.allthis.ios.data.VideoSource
import com.allthis.ios.data.VideoTime
import java.io.File
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import com.allthis.ios.VideoFicticio.Companion.audio
import com.allthis.ios.data.VideoAudio
import com.allthis.ios.data.VideoSound
import com.allthis.ios.data.VideoSpot
import com.allthis.ios.data.hear
import com.allthis.ios.data.hush
import com.allthis.ios.data.sound
import com.allthis.ios.data.swapSound
import kotlin.random.Random

/** Bloque 4b, editor de vídeo: una música de Archivos. El motor es ficticio: aquí se prueba lo que se le pide, no cómo suena en el iPhone. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class VideoMusicaTest {
    private val out = File("build/capturas-editor").apply { mkdirs() }
    private val f = VideoFicticio(); private lateinit var p: VideoProject
    private val a = VideoSource("video-a.mov", 1920, 1080, 10 * S, 30f); private val m = VideoAudio("audio-1.mp3", 60 * S, "Canción")

    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-video-4b").toFile().path); VideoEngine.fake = f
        p = VideoProjects.create(listOf(archivo(10.0), archivo(6.0, 1080, 1920, 25f, tono = 0.08f)), "Ficticio", 1000).first.getOrThrow()
    }
    @After fun luego() { VideoPicker.choice = emptyList(); VideoPicker.error = null; VideoShelf.heard(p.id); PhotoExporter.forget(p.id); VideoEngine.fake = null }

    private val dir get() = File(VideoProjects.dir(p.id))
    private fun audios() = dir.listFiles()!!.map { it.name }.filter { it.startsWith("audio-") }
    private fun json() = File(dir, "proyecto.json").readText()
    private fun conMusica(seg: Double = 60.0): VideoProject { val x = VideoProjects.takeSound(p.id, audio(seg), 2000).first!!; return VideoProjects.score(p, x, now = 2000)!!.also { VideoProjects.save(it).getOrThrow() } }

    // --- Cuentas ---
    @Test fun nuncaAlargaElVideo() {
        fun suena(e: VideoEdit) = VideoPlan.of(e, listOf(a))!!.let { q -> assertEquals(e.duration, q.duration); q.heard.single() }
        val e = VideoEdit().add(a).sound(m, 0.5f).hear(1) { it.copy(fadeIn = 2 * S, fadeOut = 3 * S) }
        suena(e).let { assertEquals(listOf(0L, 10 * S, 0L, 10 * S), listOf(it.start, it.length, it.from, it.to)); assertEquals(listOf(VideoPlan.Ramp(0, 2 * S, 0f, 0.5f), VideoPlan.Ramp(2 * S, 5 * S, 0.5f, 0.5f), VideoPlan.Ramp(7 * S, 3 * S, 0.5f, 0f)), it.ramps, "la bajada acaba con el vídeo") }
        assertEquals(20 * S, suena(e.duplicate(0)).length, "si el vídeo se alarga, sigue"); assertEquals(2 * S, suena(e.trim(0, 0, 2 * S, a)).length)
        suena(e.trim(0, 0, S, a)).ramps.let { assertEquals(listOf(S * 2 / 5, S * 3 / 5), it.map { r -> r.length }) }
        assertEquals(4 * S, suena(VideoEdit().add(a).sound(m.copy(duration = 4 * S), 1f)).length); assertNull(VideoPlan.of(VideoEdit().sound(m, 1f), listOf(a)))
        assertEquals(emptyList(), VideoPlan.of(VideoEdit().add(a), listOf(a))!!.heard)
    }

    /** Lo que se le pide al iPhone va siempre seguido, dentro del vídeo y entre 0 y 1; si no, AVFoundation cerraría la app. */
    @Test fun losTramosCuadran() {
        val r = Random(9); val d = kotlin.io.path.createTempDirectory("allthis-ios-video-4b").toFile(); File(d, a.file).writeText("x"); File(d, m.file).writeText("audio;${m.duration}")
        repeat(3000) { val vals = listOf(Float.NaN, -1f, 0f, 0.3f, 1f, 7f); val e = VideoEdit().add(a).trim(0, 0, r.nextLong(0, 10 * S), a).speed(0, r.nextInt(5, 80) / 20f)
            val s = VideoSound(1, m.file, r.nextLong(-S, 61 * S), r.nextLong(-S, 61 * S), vals.random(r), r.nextLong(-S, 9 * S), r.nextLong(-S, 9 * S)); val x = e.copy(sounds = listOf(s)).sane(listOf(a), listOf(m)); VideoFicticio.estan(VideoPlan.of(x, listOf(a))!!, d.path) }
    }

    @Test fun cambiarConservaElVolumen() {
        val e = VideoEdit().add(a).sound(m, 0.5f).hear(1) { it.copy(volume = 0.3f, fadeOut = S) }; val n = e.swapSound(1, m.copy(file = "audio-2.wav", duration = 5 * S))
        assertEquals(1, n.sounds.size); assertEquals(VideoSound(1, "audio-2.wav", 0, 5 * S, 0.3f, 0, S), n.sounds.single()); assertNull(n.hush(1).sounds.firstOrNull()); assertEquals(e, e.hush(9))
    }

    @Test fun soloElVolumenNoPreparaNada() {
        val e = VideoEdit().add(a).sound(m, 0.5f); fun q(x: VideoEdit) = VideoPlan.of(x, listOf(a))!!
        assertTrue(q(e).sameCuts(q(e.hear(1) { it.copy(volume = 0f, fadeIn = S) }))); assertTrue(!q(e).sameCuts(q(e.hush(1)))); assertTrue(!q(e).sameCuts(q(e.swapSound(1, m.copy(file = "audio-2.mp3"))))); assertTrue(!q(e).sameCuts(q(e.hear(1) { it.copy(from = S) })))
    }

    // --- Guardar ---
    /** Un AllThis anterior perdería la música al guardar: la versión sube, y sigue subida mientras se pueda volver a ella. */
    @Test fun laVersionSubeSoloConMusica() {
        assertTrue("\"version\":1" in json() && "sounds" !in json() && "audios" !in json()); val q = conMusica(); assertTrue("\"version\":2" in json())
        VideoProjects.save(q.copy(history = q.history.push(q.edit.hush(1)))).getOrThrow(); assertTrue("\"version\":2" in json(), "se puede deshacer")
        VideoProjects.save(p.copy(history = VideoHistory(listOf(p.edit)))).getOrThrow(); assertTrue("\"version\":1" in json() && "audios" !in json())
        assertTrue("más nueva" in json().replace("\"version\":1", "\"version\":99").let { File(dir, "proyecto.json").writeText(it); VideoProjects.load(p.id).problem!! })
    }

    @Test fun laMusicaNoSePierdeNiSobra() {
        val q = conMusica(); val x = q.audios.single(); assertEquals("Mi canción", x.name); assertEquals(60 * S, x.duration)
        // Abrir y ordenar dos veces no la borra; quitada y sin poder volver, sí.
        repeat(2) { val e = VideoProjects.open(p.id).first; assertNull(e.problem); assertTrue(!e.cut); assertEquals(q.edit, VideoProjects.tidy(e.project!!).edit); assertEquals(listOf(x.file), audios()) }
        val sin = q.copy(history = q.history.push(q.edit.hush(1))); VideoProjects.save(sin).getOrThrow(); assertEquals(sin.audios, VideoProjects.tidy(sin).audios); assertEquals(1, audios().size)
        VideoProjects.tidy(sin.copy(history = VideoHistory(listOf(sin.edit)))).let { assertEquals(emptyList(), it.audios) }; assertEquals(0, audios().size); assertTrue(p.sources.all { File(dir, it.file).exists() })
    }

    /** La limpieza de AllThis no ofrece llevarse nada de un proyecto: ni por grande ni por repetido. */
    @Test fun laLimpiezaNoLoToca() {
        conMusica(); val l = com.allthis.ios.data.CleanThis.scan().filter { "/video/" in it.path }; assertEquals(4, l.size); assertTrue(l.none { it.selectable }, "$l")
    }

    @Test fun siFaltaOSeEstropeaSeDice() {
        val q = conMusica(); val bien = json(); val x = File(dir, q.audios[0].file); val t = x.readText(); x.delete(); assertEquals("Falta la copia de la música", VideoProjects.load(p.id).problem); File(dir, p.sources[0].file).let { v -> val s = v.readText(); v.delete(); assertEquals("Faltan copias de vídeos y de la música", VideoProjects.load(p.id).problem); v.writeText(s) }; x.writeText(t); assertNull(VideoProjects.load(p.id).problem)
        // Un sonido de un audio que no está en la lista: se quita, se avisa y se conserva lo de antes.
        File(dir, "proyecto.json").writeText(bien.replace(Regex("\"audios\":\\[.*?\\]"), "\"audios\":[]")); VideoProjects.open(p.id).first.let { assertTrue(it.cut); assertNull(it.project!!.edit.sounds.firstOrNull()); VideoProjects.tidy(it.project!!) }; assertTrue(x.exists(), "no se borra nada")
        for (malo in listOf("../../fuera.mp3", "audio-1.exe", "video-1.mp3")) { File(dir, "proyecto.json").writeText(bien.replace(x.name, malo)); assertTrue("dañado" in VideoProjects.load(p.id).problem!!, malo) }
    }

    @Test fun loQueNoVale() {
        fun no(path: String) = VideoProjects.takeSound(p.id, path).let { assertNull(it.first); it.second!! }
        assertEquals(com.allthis.ios.data.AudioFormats.NOT_AUDIO, no(audio(3.0, "notas.txt"))); assertEquals("Es demasiado corto.", no(audio(0.05))); assertEquals("Este iPhone no puede leer ese audio.", no(File(audio(1.0)).also { it.writeText("nada") }.path)); assertEquals("No se puede leer ese audio.", no("no-existe.mp3")); assertEquals(emptyList(), audios())
        assertNull(VideoProjects.takeSound("../x", audio(3.0)).first)
    }

    // --- Pantallas ---
    private fun en(s: Screen = Screen.VideoProject(p.id), w: Int = 390, alto: Int = 844, letra: Float = 1f, tema: String = "sage", px: Float = 1f, block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) {
        val store = Store().apply { update { it.copy(themeKey = tema, animationsOn = false) } }
        setContent { EnHiloInterfaz { AllThisIosApp(store, s) } }; waitForIdle(); block()
    }
    private fun SkikoComposeUiTest.hay(tag: String) = onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.espera(tag: String) = waitUntil(timeoutMillis = 15_000) { hay(tag) }
    private fun SkikoComposeUiTest.lleva(tag: String): SemanticsNodeInteraction {
        acercaA(tag); val n = onNodeWithTag(tag); if (tag.startsWith("editor-des") || tag.startsWith("editor-re")) return n; 
        // Las filas que se deslizan a los lados: primero se baja hasta ellas.
        baja(tag)
        runCatching { n.performScrollTo() }; waitForIdle(); return n
    }
    private fun SkikoComposeUiTest.baja(tag: String) { if (!hay(tag) || !hay("editor-panel")) return; val panel = onNodeWithTag("editor-panel"); val c = panel.fetchSemanticsNode().boundsInRoot; val n = onNodeWithTag(tag).fetchSemanticsNode(); val y = n.positionInRoot.y; val d = if (y < c.top) y - c.top else (y + n.size.height - c.bottom).coerceAtLeast(0f); if (d != 0f) runCatching { panel.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, d) } }; waitForIdle() }
    private fun SkikoComposeUiTest.toca(tag: String) { lleva(tag).performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.texto(tag: String) = onNodeWithTag(tag.also { acercaA(it) }).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()
    private fun SkikoComposeUiTest.pon(tag: String, t: Number) { lleva(tag).performSemanticsAction(SemanticsActions.SetProgress) { it(t.toFloat()) }; waitForIdle() }
    private fun SkikoComposeUiTest.ve(t: Long) = pon("video-linea", t)
    private fun SkikoComposeUiTest.estado() = onNodeWithTag("video-linea").fetchSemanticsNode().config[SemanticsProperties.StateDescription]
    private val g get() = VideoProjects.load(p.id).project!!
    private fun SkikoComposeUiTest.grupo(t: String) = irAlGrupo(t)

    private val mu get() = g.edit.sounds.firstOrNull()
    private fun SkikoComposeUiTest.pone(path: String, tag: String = "video-anadir-musica") { VideoPicker.choice = listOf(path); toca(tag); waitUntil(timeoutMillis = 15_000) { !VideoShelf.state.value.busy }; waitForIdle() }

    @Test fun seAnadeSeOyeYSeQuita() = en {
        ve(4 * S); pone(audio(60.0)); assertTrue(hay("musica-volumen"), "va a Sonido, con la música elegida"); assertEquals(0.5f, mu!!.volume, "detrás de un vídeo que suena"); assertEquals(2, g.history.states.size)
        f.t.planes.last().let { (q, t) -> assertEquals(16 * S, q.heard.single().length); assertEquals(4 * S, t, "no se mueve la marca") }; assertEquals("Mi canción · dura 1:00,0 y se corta donde acaba el vídeo.", texto("musica-dura"))
        // Sonando, el volumen cambia sin parar, y todo el gesto es un paso.
        toca("video-reproducir"); val n = f.t.planes.size; pon("musica-volumen", 0.8f); toca("musica-salida-mas"); assertTrue(f.t.suena); assertEquals(n, f.t.planes.size); assertEquals(0.8f to S / 10, mu!!.volume to mu!!.fadeOut); f.t.aspectos.last().let { q -> assertEquals(0.8f, q.heard[0].ramps[0].a); assertTrue(q.parts.all { it.volume == 1f }) }; assertEquals(4, g.history.states.size)
        // El trozo es otra cosa.
        toca("video-de-trozo"); toca("video-volumen-menos"); assertEquals(0.95f to 0.8f, g.edit.clips[0].volume to mu!!.volume); assertTrue(!hay("musica-volumen") && !hay("video-musica")); toca("video-de-audio-1")
        val x = audios(); toca("musica-quitar"); assertNull(mu); assertEquals(emptyList(), f.t.planes.last().first.heard); assertTrue(hay("video-volumen") && hay("video-musica")); assertEquals(x, audios()); toca("editor-deshacer"); assertEquals(0.8f, mu!!.volume); assertEquals(1, f.t.planes.last().first.heard.size)
        repeat(4) { toca("editor-deshacer") }; assertEquals(p.edit, g.edit)
    }

    /** Dos gestos seguidos, uno en la música y otro en el trozo, son dos pasos aunque el primero no se haya soltado. */
    @Test fun unGestoNoSeMezclaConOtro() {
        val d = com.allthis.ios.ui.VideoDesk(conMusica(), null).also { it.pick(1) }; val n = d.project.history.states.size
        d.tuneSound { it.copy(volume = 0.2f) }; d.tuneSound { it.copy(volume = 0.1f) }; d.tune { it.copy(volume = 0.7f) }; assertEquals(n + 1, d.project.history.states.size); d.tuneSound { it.copy(fadeIn = S) }; assertEquals(n + 2, d.project.history.states.size); d.settle(); assertEquals(n + 3, d.project.history.states.size)
        assertEquals(Triple(0.1f, S, 0.7f), d.edit.sounds[0].let { Triple(it.volume, it.fadeIn, d.edit.clips[0].volume) }); d.tuneSound { it.copy(volume = 0.9f) }; d.undo(); assertEquals(0.1f to S, d.edit.sounds[0].let { it.volume to it.fadeIn }); d.undo(); assertEquals(0L, d.edit.sounds[0].fadeIn)
        // Lo del montaje no la toca.
        d.seek(3 * S); d.split(); d.duplicate(); d.remove(); d.cutAway(true); assertEquals(0.1f, d.edit.sounds[0].volume); d.release()
    }

    @Test fun cambiarlaYLosAvisos() = en {
        grupo("sonido"); pone(audio(60.0), "video-musica"); pon("musica-volumen", 0.3f); pone(audio(5.0, "Otra.wav"), "musica-cambiar"); assertEquals(0.3f to 5 * S, mu!!.let { it.volume to it.to }); assertEquals("Otra · acaba en 0:05,0, antes que el vídeo.", texto("musica-dura")); assertEquals(2, audios().size)
        repeat(2) { pon("musica-entrada", 4f) }; pon("musica-salida", 4f); assertTrue(hay("musica-justo")); pon("musica-volumen", 0f); assertTrue(!hay("musica-justo")); lleva("musica-entrada").assertIsNotEnabled()
        VideoPicker.choice = listOf(audio(2.0, "x.txt")); val era = mu; toca("musica-cambiar"); espera("video-aviso-cerrar"); assertEquals(com.allthis.ios.data.AudioFormats.NOT_AUDIO, texto("video-trayendo")); assertEquals(era, mu); toca("video-aviso-cerrar")
        VideoPicker.choice = emptyList(); toca("musica-cambiar"); assertEquals(era, mu); assertTrue(!hay("video-aviso-cerrar"), "cancelar no dice nada")
    }

    /** Con un vídeo mudo no hay nada que tapar. */
    @Test fun sobreUnVideoMudo() { p = VideoProjects.create(listOf(archivo(4.0, sonido = false)), "Mudo", 3000).first.getOrThrow(); en { grupo("sonido"); assertTrue(hay("video-sin-sonido")); pone(audio(9.0), "video-musica"); assertEquals(1f, mu!!.volume); toca("video-de-trozo"); assertTrue(hay("video-sin-sonido")) } }

    /** La pantalla se ha cerrado (bloqueo de la app) con Archivos abierto. */
    @Test fun conElEditorCerradoNoSePierde() { en { }; val q = p.copy(history = p.history.push(p.edit.duplicate(0)), updatedAt = 2000); VideoProjects.save(q).getOrThrow(); VideoPicker.choice = listOf(audio(20.0)); VideoShelf.pickMusic(q, VideoSpot(), kotlinx.coroutines.Dispatchers.Default); val fin = System.currentTimeMillis() + 15_000; while (VideoShelf.state.value.busy && System.currentTimeMillis() < fin) Thread.sleep(20); assertEquals(20 * S, mu!!.to); assertEquals(3, g.edit.clips.size, "se pone en lo guardado, no en lo que tenía el editor cerrado"); assertEquals(audios(), g.audios.map { it.file }) }

    @Test fun sinPoderGuardarNoQuedaNada() = en {
        val j = File(dir, "proyecto.json"); val bien = j.readText(); j.delete(); File(j, "x").mkdirs(); VideoPicker.choice = listOf(audio(5.0)); toca("video-anadir-musica"); espera("video-aviso-cerrar"); assertTrue("no se puede guardar" in texto("video-trayendo")); assertEquals(emptyList(), audios()); assertTrue(!hay("musica-volumen")); j.deleteRecursively(); j.writeText(bien)
    }

    @Test fun seExportaLoQueSeOye() = en { pone(audio(12.0)); pon("musica-entrada", 2f); toca("video-forma-4:5".let { grupo("encuadre"); it }); grupo("exportar"); toca("editor-a-fotos"); espera("editor-exportada"); val x = f.exportados.single(); assertEquals(f.t.planes.last().first.heard.single().copy(ramps = emptyList()), x.heard.single().copy(ramps = emptyList())); assertEquals(listOf(0f to 0.5f, 0.5f to 0.5f), x.heard[0].ramps.map { it.a to it.b }); assertEquals(16 * S, x.duration) }

    /** Su fila: arrastrar mueve el vídeo, tocarla abre sus opciones y desde el borde manda el gesto de volver. */
    @Test fun laFilaDeLaMusica() { conMusica(); en { ve(5 * S); val fila = onNodeWithTag("video-pista-audio")
        fila.performTouchInput { down(Offset(300f, height / 2f)); moveBy(Offset(-30f, 0f)); repeat(4) { moveBy(Offset(-24f, 0f)) }; up() }; waitForIdle(); val t = f.t.sitios.last(); assertTrue(t > 6 * S, "$t"); assertTrue(!hay("musica-cambiar"))
        fila.performTouchInput { down(Offset(10f, height / 2f)); repeat(3) { moveBy(Offset(20f, 0f)) }; up() }; waitForIdle(); assertEquals(t, f.t.sitios.last())
        fila.performClick(); waitForIdle(); assertTrue(hay("musica-cambiar") && hay("editor-atras")) }
        // Sin música, la misma fila la añade.
        VideoProjects.save(p).getOrThrow(); en { pone(audio(12.0), "video-pista-audio"); assertEquals(12 * S, mu!!.to); assertTrue(hay("musica-volumen")) } }

    @Test fun cabeYSeCaptura() { val fotos = System.getenv("SIN_CAPTURAS") == null; val mal = mutableListOf<String>()
        fun SkikoComposeUiTest.foto(n: String) { if (!fotos) return; waitForIdle(); Thread.sleep(500); waitForIdle(); File(out, "$n.png").writeBytes(Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        fun SkikoComposeUiTest.mira(n: String, t: String) { val r = onRoot().fetchSemanticsNode().size; val c = onNodeWithTag(t).fetchSemanticsNode().boundsInRoot; if (c.left < 0 || c.right > r.width + 1 || c.bottom > r.height + 1 || c.height < 44 * 2 - 1 || c.width < 44 * 2 - 1) mal += "$n $t $c" }
        conMusica()
        for ((w, a) in listOf(320 to 568, 430 to 932)) for (l in listOf(1f, 1.5f, 2f)) en(w = w, alto = a, letra = l, px = 2f) { val n = "${w}_letra${(l * 100).toInt()}"; grupo("sonido")
            for ((de, vol) in listOf("video-de-trozo" to "video-volumen", "video-de-audio-1" to "musica-volumen")) { toca(de); val panel = onNodeWithTag("editor-panel").fetchSemanticsNode().boundsInRoot; val v = onNodeWithTag(vol).fetchSemanticsNode(); if (v.positionInRoot.y + v.size.height > panel.bottom + 0.5f) mal += "$n: $vol acaba en ${v.positionInRoot.y + v.size.height} y se ve hasta ${panel.bottom}" }
            foto("video_musica_$n")
            for (x in listOf("video-de-trozo", "video-de-audio-1", "musica-salida-mas", "musica-cambiar", "musica-quitar")) { lleva(x); mira(n, x) }; foto("video_musica_fin_$n") }
        VideoProjects.save(p).getOrThrow(); en(w = 320, alto = 568, letra = 2f, px = 2f) { lleva("video-anadir-musica"); mira("montaje", "video-anadir-musica"); foto("video_musica_montaje_320_letra200"); grupo("sonido"); lleva("video-musica"); mira("sonido", "video-musica"); foto("video_musica_sin_320_letra200") }
        assertTrue(mal.isEmpty(), mal.joinToString("\n"))
    }
}
