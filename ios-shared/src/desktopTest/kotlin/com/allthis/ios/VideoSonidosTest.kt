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
import com.allthis.ios.VideoFicticio.Companion.audio
import com.allthis.ios.data.PhotoExporter
import com.allthis.ios.data.Store
import com.allthis.ios.data.VideoAudio
import com.allthis.ios.data.VideoClip
import com.allthis.ios.data.VideoEdit
import com.allthis.ios.data.VideoEngine
import com.allthis.ios.data.VideoPicker
import com.allthis.ios.data.VideoPlan
import com.allthis.ios.data.VideoProject
import com.allthis.ios.data.VideoProjects
import com.allthis.ios.data.VideoShelf
import com.allthis.ios.data.VideoSlope
import com.allthis.ios.data.VideoSound
import com.allthis.ios.data.VideoSource
import com.allthis.ios.data.VideoSpot
import com.allthis.ios.data.duplicateSound
import com.allthis.ios.data.hear
import com.allthis.ios.data.lanes
import com.allthis.ios.data.lapSound
import com.allthis.ios.data.loopSound
import com.allthis.ios.data.placeSound
import com.allthis.ios.data.sound
import com.allthis.ios.data.splitSound
import com.allthis.ios.data.stick
import com.allthis.ios.data.swapSound
import com.allthis.ios.data.trimSound
import com.allthis.ios.ui.VideoDesk
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Bloque 4c: varios sonidos a la vez, cada uno en su sitio. El motor es ficticio: cómo suena de verdad lo mira VideoCases.kt en el iPhone simulado. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class VideoSonidosTest {
    private val out = File("build/capturas-editor").apply { mkdirs() }
    private val f = VideoFicticio(); private lateinit var p: VideoProject
    private val a = VideoSource("video-a.mov", 1920, 1080, 10 * S, 30f); private val m = VideoAudio("audio-1.mp3", 60 * S, "Canción"); private val n = VideoAudio("audio-2.mp3", 4 * S, "Timbre")
    private val e = VideoEdit().add(a).sound(m, 0.5f).sound(n, 1f, 3 * S)

    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-video-4c").toFile().path); VideoEngine.fake = f
        p = VideoProjects.create(listOf(archivo(10.0), archivo(6.0, 1080, 1920, 25f, tono = 0.08f)), "Ficticio", 1000).first.getOrThrow()
    }
    @After fun luego() { VideoPicker.choice = emptyList(); VideoPicker.error = null; VideoShelf.heard(p.id); PhotoExporter.forget(p.id); VideoEngine.fake = null }
    private fun json() = File(VideoProjects.dir(p.id), "proyecto.json").readText()
    private fun plan(e: VideoEdit) = VideoPlan.of(e, listOf(a))!!
    private fun sitios(e: VideoEdit) = e.sounds.map { listOf(it.id.toLong(), it.start / (S / 10), it.from / (S / 10), it.to / (S / 10)) }

    // --- Cuentas ---
    @Test fun cadaUnoEnSuSitio() {
        assertEquals(listOf(listOf(1L, 0, 0, 600), listOf(2L, 30, 0, 40)), sitios(e)); plan(e).heard.let { l -> assertEquals(listOf(0L to 10 * S, 3 * S to 4 * S), l.map { it.start to it.length }) }
        // Al salirse por el final se corta, y la bajada acaba con el vídeo.
        plan(e.placeSound(2, 8 * S).hear(2) { it.copy(fadeOut = S) }).let { q -> assertEquals(10 * S, q.duration); q.heard[1].let { assertEquals(8 * S to 2 * S, it.start to it.length); assertEquals(VideoPlan.Ramp(S, S, 1f, 0f), it.ramps.last()) } }
        // Con el vídeo más corto deja de oírse, pero no se pierde.
        val corto = e.trim(0, 0, 2 * S, a); assertEquals(1, plan(corto).heard.size); assertEquals(e.sounds, corto.sounds); assertEquals(3 * S to 7 * S, corto.sounds[1].let { it.start to it.shown(corto.duration) })
        assertEquals(10 * S - VideoClip.LEAST, e.placeSound(2, 99 * S).sounds[1].start); assertEquals(0L, e.placeSound(2, -S).sounds[1].start); assertEquals(e, e.placeSound(7, S))
    }

    /** Por la izquierda, lo que queda sigue sonando cuando sonaba; ni antes del vídeo ni antes del archivo. */
    @Test fun recortar() {
        assertEquals(listOf(2L, 45, 15, 40), sitios(e.trimSound(2, true, 4 * S + S / 2, n.duration))[1]); assertEquals(listOf(2L, 30, 0, 40), sitios(e.trimSound(2, true, 0, n.duration))[1], "el archivo no tiene más"); assertEquals(listOf(2L, 30, 0, 25), sitios(e.trimSound(2, false, 5 * S + S / 2, n.duration))[1]); assertEquals(4 * S, e.trimSound(2, false, 60 * S, n.duration).sounds[1].to)
        val dentro = e.trimSound(2, true, 5 * S, n.duration).placeSound(2, S); assertEquals(listOf(2L, 0, 10, 40), sitios(dentro.trimSound(2, true, -9 * S, n.duration))[1], "no puede empezar antes que el vídeo")
        for (x in listOf(e.trimSound(2, true, 60 * S, n.duration), e.trimSound(2, false, 0, n.duration))) assertEquals(VideoClip.LEAST, x.sounds[1].let { it.to - it.from })
    }

    @Test fun dividirDuplicarYCambiar() {
        val d = e.splitSound(2, 5 * S)!!; assertEquals(listOf(listOf(1L, 0, 0, 600), listOf(2L, 30, 0, 20), listOf(3L, 50, 20, 40)), sitios(d)); assertNull(e.splitSound(2, 3 * S)); assertNull(e.splitSound(2, 8 * S)); assertNull(e.splitSound(9, S))
        assertEquals(listOf(3L, 70, 0, 40), sitios(e.duplicateSound(2)!!)[2]); assertNull(e.duplicateSound(1), "detrás ya no se oiría")
        assertEquals(VideoSound(2, "audio-9.wav", 0, 7 * S, 1f, start = 3 * S), e.swapSound(2, VideoAudio("audio-9.wav", 7 * S)).sounds[1])
        var x = e; repeat(20) { x = x.sound(n, 1f) }; assertEquals(VideoSound.MOST, x.sounds.size); assertNull(x.splitSound(2, 5 * S)); assertNull(x.duplicateSound(2)); assertEquals(VideoSound.MOST, x.sounds.map { it.id }.toSet().size)
    }

    /** Cortar en cualquier sitio, también dentro de la subida o de la bajada, no cambia lo que se oye; y lo que se pide a iOS cuadra siempre. */
    @Test fun dividirSuenaIgual() {
        val r = Random(11); val dir = kotlin.io.path.createTempDirectory("allthis-ios-video-4c").toFile(); File(dir, a.file).writeText("x"); File(dir, m.file).writeText("audio;${m.duration}"); File(dir, n.file).writeText("audio;${n.duration}")
        fun suena(l: List<VideoPlan.Heard>, t: Long): Float? { val h = l.firstOrNull { t in it.start..<it.start + it.length } ?: return null; val z = h.ramps.first { t - h.start < it.at + it.length }; return z.a + (z.b - z.a) * ((t - h.start - z.at) / z.length.toFloat()) }
        var cortes = 0
        repeat(3000) {
            var x = VideoEdit().add(a).trim(0, 0, r.nextLong(S / 5, 10 * S), a).sound(n, r.nextFloat(), r.nextLong(0, 9 * S)).hear(1) { it.copy(fadeIn = r.nextLong(0, 5 * S), fadeOut = r.nextLong(0, 5 * S)) }.trimSound(1, r.nextBoolean(), r.nextLong(0, 10 * S), n.duration); val antes = plan(x).heard
            repeat(3) { val i = x.sounds.random(r); x = x.splitSound(i.id, r.nextLong(0, 10 * S))?.also { cortes++ } ?: x }; val l = plan(x).heard; VideoFicticio.estan(plan(x), dir.path)
            repeat(20) { val t = r.nextLong(0, x.duration); val (y, z) = suena(antes, t) to suena(l, t); assertTrue(if (y == null) z == null else z != null && abs(y - z) < 0.002f, "$t: $y y $z en $x") }
        }
        assertTrue(cortes > 400, "$cortes")
        // Cambiar la subida quita lo que quedaba del corte en ese lado, y solo ahí.
        val d = e.hear(2) { it.copy(fadeIn = 2 * S) }.splitSound(2, 4 * S)!!; assertEquals(VideoSlope(a = 0.5f), d.sounds[2].slope); assertNull(d.hear(3) { it.copy(fadeIn = S / 2) }.sounds[2].slope); assertEquals(VideoSlope(a = 0.5f), d.hear(3) { it.copy(volume = 0.2f) }.sounds[2].slope)
    }

    @Test fun lasFilasYEncajar() {
        assertEquals(mapOf(1 to 0, 2 to 1), e.lanes()); val seguido = VideoEdit().add(a).sound(n, 1f).sound(n, 1f, 4 * S).sound(n, 1f, 2 * S); assertEquals(mapOf(1 to 0, 2 to 0, 3 to 1), seguido.lanes(), "uno detrás de otro, en la misma")
        val r = Random(3); repeat(500) { var x = VideoEdit().add(a); repeat(r.nextInt(1, 12)) { x = x.sound(n, 1f, r.nextLong(0, 10 * S)) }; val l = x.lanes(); assertEquals(x.sounds.map { it.id }.toSet(), l.keys); for (i in x.sounds) for (j in x.sounds) if (i.id < j.id && l[i.id] == l[j.id]) assertTrue(i.shown(10 * S) <= j.start || j.shown(10 * S) <= i.start) }
        val x = e.split(5 * S) { S / 30 }!!
        fun va(t: Long, largo: Long = 4 * S) = x.stick(2, t, largo, 7 * S, S / 5)
        assertEquals(5 * S, va(5 * S + S / 10)); assertEquals(6 * S, va(6 * S - S / 10), "por el final, con el del vídeo"); assertEquals(7 * S, va(7 * S + S / 10), "con la marca"); assertEquals(3 * S - S / 3, va(3 * S - S / 3, 0), "lejos, no"); assertEquals(0L, va(S / 10))
    }

    /** Repetir: hasta el final del vídeo, dure lo que dure, o hasta donde se diga. */
    @Test fun repetir() {
        val l = e.loopSound(2, true); assertEquals(e, l.loopSound(2, false)); assertEquals(l, l.loopSound(2, true)); val h = plan(l).heard[1]
        assertEquals(3 * S to 7 * S, h.start to h.length); assertEquals(listOf(Triple(3 * S, 0L, 4 * S), Triple(7 * S, 0L, 3 * S)), h.laps.map { Triple(it.at, it.from, it.length) }); assertEquals(5 * S, plan(l.split(5 * S) { S / 30 }!!.remove(1)).duration); assertEquals(2 * S, plan(l.trim(0, 0, 5 * S, a)).heard[1].length, "sigue al vídeo")
        // Dividido a media vuelta, la derecha sigue por donde iba y hasta el final.
        val d = l.splitSound(2, 5 * S)!!; assertEquals(listOf(5 * S to 2 * S, 7 * S to 0L), plan(d).heard[2].laps.map { it.at to it.from }); assertEquals(VideoSound.ENDLESS, d.sounds[2].rep); assertNull(d.duplicateSound(3)); assertEquals(5 * S, d.duplicateSound(2)!!.sounds.last { it.id == 4 }.start)
        // Por la derecha, hasta donde se diga; por la izquierda, lo que queda suena cuando sonaba.
        val c = l.trimSound(2, false, 8 * S, n.duration); assertEquals(5 * S, plan(c).heard[1].length); assertEquals(l, c.trimSound(2, false, 10 * S, n.duration)); val z = c.trimSound(2, true, 4 * S, n.duration); assertEquals(listOf(4 * S to S, 7 * S to 0L), plan(z).heard[1].laps.map { it.at to it.from }); assertEquals(8 * S, z.sounds[1].end); assertEquals(c, z.trimSound(2, true, 3 * S, n.duration))
        // Lo que se repite.
        val v = l.lapSound(2, true, S, n.duration).lapSound(2, false, 2 * S, n.duration); assertEquals(7, plan(v).heard[1].laps.size); assertEquals(VideoSound.LAP, v.lapSound(2, true, 9 * S, n.duration).sounds[1].let { it.to - it.from }); assertEquals(v.sounds[1].start, l.sounds[1].start)
        // Demasiado corto no se repite, y al cambiarlo por otro sí sigue repitiéndose.
        assertTrue(!e.trimSound(2, false, 3 * S + S / 2, n.duration).loopSound(2, true).sounds[1].loops); assertEquals(3, plan(l.swapSound(2, VideoAudio("audio-9.wav", 3 * S))).heard[1].laps.size); assertTrue(!l.swapSound(2, VideoAudio("audio-9.wav", S / 2)).sounds[1].loops)
        assertEquals(1, e.loopSound(1, true).lanes()[2]); assertEquals(10 * S, l.sounds[1].shown(10 * S))
    }

    /** Repetido, cortado y recortado al azar: cada momento suena igual que antes de cortar. */
    @Test fun repetidoSuenaIgual() {
        val r = Random(5); val dir = kotlin.io.path.createTempDirectory("allthis-ios-video-4d").toFile(); File(dir, a.file).writeText("x"); File(dir, n.file).writeText("audio;${n.duration}"); var cortes = 0
        fun suena(l: List<VideoPlan.Heard>, t: Long): Long? = l.firstNotNullOfOrNull { h -> h.laps.firstOrNull { t in it.at..<it.at + it.length }?.let { it.from + t - it.at } }
        repeat(2000) {
            var x = VideoEdit().add(a).trim(0, 0, r.nextLong(S, 10 * S), a).sound(n, 1f, r.nextLong(0, 9 * S)).trimSound(1, false, r.nextLong(0, 10 * S), n.duration).loopSound(1, true).hear(1) { it.copy(fadeIn = r.nextLong(0, 5 * S), fadeOut = r.nextLong(0, 5 * S)) }; if (!x.sounds[0].loops) return@repeat; val antes = plan(x).heard
            repeat(3) { val i = x.sounds.random(r); x = x.splitSound(i.id, r.nextLong(0, 10 * S))?.also { cortes++ } ?: x }; VideoFicticio.estan(plan(x), dir.path); repeat(20) { val t = r.nextLong(0, x.duration); val y = suena(antes, t); val z = suena(plan(x).heard, t); assertTrue(y == z || y == null || z == null && plan(x).heard.any { t in it.start..<it.start + it.length }, "$t: $y y $z en $x") }
            val i = x.sounds.random(r); VideoFicticio.estan(plan(x.trimSound(i.id, r.nextBoolean(), r.nextLong(-S, 12 * S), n.duration)), dir.path)
        }
        assertTrue(cortes > 400, "$cortes")
    }

    /** Una versión que no sabe de varios sonidos los perdería al guardar: no puede abrirlo. Con una sola música desde el principio se guarda como siempre. */
    @Test fun seGuardaYSeAbre() {
        fun trae(x: VideoProject, seg: Double, to: VideoSpot) = VideoProjects.score(x, VideoProjects.takeSound(p.id, audio(seg)).first!!, to)!!.also { VideoProjects.save(it).getOrThrow() }
        val uno = trae(p, 60.0, VideoSpot()); assertTrue("\"version\":2" in json() && "\"start\"" !in json().substringAfter("\"sounds\"")); assertEquals(uno.edit, VideoProjects.load(p.id).project!!.edit)
        var dos = trae(uno, 4.0, VideoSpot(3 * S)); assertTrue("\"version\":3" in json()); assertEquals(0.5f, dos.edit.sounds[1].volume); dos = dos.copy(history = dos.history.push(dos.edit.hear(2) { it.copy(fadeIn = 2 * S) }.splitSound(2, 4 * S)!!)); VideoProjects.save(dos).getOrThrow()
        VideoProjects.open(p.id).first.let { assertNull(it.problem); assertTrue(!it.cut); assertEquals(dos.history, it.project!!.history); assertEquals(dos.edit, VideoProjects.tidy(it.project!!).edit) }
        val c = VideoProjects.duplicate(dos, 5000).getOrThrow(); assertEquals(dos.edit, VideoProjects.load(c.id).project!!.edit); VideoProjects.delete(c.id)
        // Repetido, una versión anterior lo haría sonar una sola vez.
        val rep = dos.copy(history = dos.history.push(dos.edit.loopSound(2, true))); VideoProjects.save(rep).getOrThrow(); assertTrue("\"version\":4" in json()); assertEquals(rep.edit, VideoProjects.load(p.id).project!!.edit)
        // Un sitio imposible no cierra nada.
        val raro = dos.copy(history = dos.history.push(dos.edit.copy(sounds = dos.edit.sounds.map { it.copy(start = Long.MAX_VALUE) }))); assertTrue(VideoPlan.of(raro.edit.sane(raro.sources, raro.audios), raro.sources)!!.heard.isEmpty())
        var x = dos.copy(history = dos.history.push(p.edit)); repeat(VideoSound.MOST) { x = x.copy(history = x.history.push(x.edit.sound(dos.audios[0], 1f))) }; assertNull(VideoProjects.score(x, n)); assertNotNull(VideoProjects.score(x, n, VideoSpot(swap = 1)))
        assertEquals(3 * S, VideoProjects.score(dos, n, VideoSpot(3 * S, swap = 99))!!.edit.sounds.last().start, "si el que se cambiaba ya no está, va a su sitio")
    }

    // --- Pantallas ---
    private fun en(w: Int = 390, alto: Int = 844, letra: Float = 1f, px: Float = 1f, block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) {
        val store = Store().apply { update { it.copy(themeKey = "sage", animationsOn = false) } }
        setContent { EnHiloInterfaz { AllThisIosApp(store, Screen.VideoProject(p.id)) } }; waitForIdle(); block()
    }
    private fun SkikoComposeUiTest.hay(tag: String) = onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.lleva(tag: String): SemanticsNodeInteraction {
        acercaA(tag); val x = onNodeWithTag(tag); if (tag.startsWith("editor-des") || tag.startsWith("editor-re") || tag.startsWith("video-audio-")) return x
        if (hay("editor-panel")) { val panel = onNodeWithTag("editor-panel"); val c = panel.fetchSemanticsNode().boundsInRoot; val q = x.fetchSemanticsNode(); val y = q.positionInRoot.y; val d = if (y < c.top) y - c.top else (y + q.size.height - c.bottom).coerceAtLeast(0f); if (d != 0f) runCatching { panel.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, d) } }; waitForIdle() }
        runCatching { x.performScrollTo() }; waitForIdle(); return x
    }
    private fun SkikoComposeUiTest.toca(tag: String) { lleva(tag).performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.pon(tag: String, t: Number) { lleva(tag).performSemanticsAction(SemanticsActions.SetProgress) { it(t.toFloat()) }; waitForIdle() }
    private fun SkikoComposeUiTest.texto(tag: String) = onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()
    private fun SkikoComposeUiTest.dice(tag: String) = onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.ContentDescription].joinToString()
    private fun SkikoComposeUiTest.elegido(id: Int) = onNodeWithTag("video-audio-$id").fetchSemanticsNode().config[SemanticsProperties.Selected]
    private val g get() = VideoProjects.load(p.id).project!!; private val sonidos get() = g.edit.sounds
    private fun SkikoComposeUiTest.pone(seg: Double, nombre: String = "Timbre.mp3") { VideoPicker.choice = listOf(audio(seg, nombre)); toca("video-anadir-musica"); waitUntil(timeoutMillis = 15_000) { !VideoShelf.state.value.busy }; waitForIdle() }
    /** Una canción desde el principio y un timbre en el segundo 3. */
    private fun dos() { var x = p; for ((s, t) in listOf(audio(60.0) to 0L, audio(4.0, "Timbre.mp3") to 3 * S)) x = VideoProjects.score(x, VideoProjects.takeSound(p.id, s).first!!, VideoSpot(t))!!; VideoProjects.save(x).getOrThrow() }

    @Test fun elPrimeroDeFondoYElSegundoEnLaMarca() = en {
        pon("video-linea", 4 * S); pone(60.0, "Canción.mp3"); assertEquals(0L, sonidos.single().start); irAlGrupo("audio"); pone(4.0); assertEquals(listOf(0L, 4 * S), sonidos.map { it.start }); assertTrue(hay("musica-volumen"), "se queda elegido el nuevo"); assertEquals("Timbre · empieza en 0:04,0, acaba en 0:08,0, antes que el vídeo.", texto("musica-dura"))
        f.t.planes.last().let { (q, t) -> assertEquals(listOf(0L, 4 * S), q.heard.map { it.start }); assertEquals(4 * S, t) }
        pon("musica-volumen", 0.8f); assertEquals(listOf(0.5f, 0.8f), sonidos.map { it.volume }); toca("video-de-audio-1"); pon("musica-volumen", 0.2f); assertEquals(listOf(0.2f, 0.8f), sonidos.map { it.volume })
        // Cambiar el archivo no lo mueve.
        toca("video-de-audio-2"); VideoPicker.choice = listOf(audio(2.0, "Otro.wav")); toca("musica-cambiar"); waitUntil(timeoutMillis = 15_000) { !VideoShelf.state.value.busy }; waitForIdle(); assertEquals(Triple(4 * S, 2 * S, 0.8f), sonidos[1].let { Triple(it.start, it.to, it.volume) }); assertEquals(2, sonidos.size)
    }

    @Test fun conLosBotones() { dos(); en {
        irAlGrupo("audio"); assertTrue(!hay("musica-quitar"), "con dos hay que elegir"); toca("video-audio-2"); assertTrue(elegido(2) && !elegido(1)); assertEquals("Audio 2: Timbre, suena de 3 segundos a 7 segundos", dice("video-audio-2"))
        pon("video-linea", 5 * S); toca("audio-dividir"); assertEquals(listOf(2 * S, 2 * S), sonidos.drop(1).map { it.to - it.from }); assertTrue(elegido(3)); toca("audio-duplicar"); assertEquals(7 * S, sonidos.last { it.id == 4 }.start); assertTrue(elegido(4)); toca("musica-quitar"); assertEquals(3, sonidos.size); assertTrue(!hay("musica-quitar"))
        toca("editor-deshacer"); toca("editor-deshacer"); toca("editor-deshacer"); assertEquals(2, sonidos.size); toca("video-audio-2"); pon("video-linea", 9 * S); lleva("audio-dividir").assertIsNotEnabled(); lleva("audio-duplicar").assertIsEnabled()
        toca("sitio-marca"); assertEquals(9 * S, sonidos[1].start); lleva("sitio-marca").assertIsNotEnabled(); pon("sitio-empieza", 2 * S); assertEquals(2 * S, sonidos[1].start); assertEquals(9 * S, f.t.planes.last().second, "la marca no se mueve")
        pon("sitio-principio", S); assertEquals(3 * S to S, sonidos[1].let { it.start to it.from }); pon("sitio-final", 3 * S); assertEquals(3 * S, sonidos[1].to); assertEquals("Audio 2: suena de 0:03,0 a 0:05,0.", texto("sitio-cuando")); toca("sitio-empieza-mas"); assertEquals(3 * S + 8_000, sonidos[1].start); toca("sitio-empieza-quitar"); assertEquals(0L, sonidos[1].start)
        toca("sitio-final-quitar"); assertEquals(4 * S, sonidos[1].to)
    } }

    @Test fun repetirConLosBotones() { dos(); en {
        irAlGrupo("audio"); toca("video-audio-2"); val antes = g.history.states.size; toca("audio-repetir"); assertTrue(sonidos[1].loops); assertEquals(antes + 1, g.history.states.size); assertEquals(13 * S, f.t.planes.last().first.heard[1].length); assertEquals("Audio 2: Timbre, suena de 3 segundos a 16 segundos, repitiéndose", dice("video-audio-2"))
        pon("sitio-hasta", 9 * S); assertEquals(9 * S, sonidos[1].end); assertEquals("Audio 2: se repite cada 0:04,0 desde 0:03,0 hasta 0:09,0.", texto("sitio-cuando")); pon("sitio-vuelta-final", 2 * S); assertEquals(2 * S, sonidos[1].to); assertEquals(9 * S, sonidos[1].end); toca("sitio-hasta-quitar"); assertEquals(VideoSound.ENDLESS, sonidos[1].rep)
        toca("musica-volumen-mas".let { "editor-listo" }); toca("audio-repetir"); assertTrue(!sonidos[1].loops); toca("editor-deshacer"); assertTrue(sonidos[1].loops)
    } }

    /** Con el dedo: tocar elige, mantener mueve, los bordes recortan y arrastrar sin más mueve el vídeo. */
    @Test fun conElDedo() { dos(); en {
        irAlGrupo("audio"); val fila = onNodeWithTag("video-pista-audio"); fun x(t: Double) = 195f + (t * 48).toFloat() // la marca, en 0 y en medio de 390
        val y2 = 44f + 22f; fila.performTouchInput { down(Offset(x(3.4), y2)); up() }; waitForIdle(); assertTrue(elegido(2))
        val pasos = g.history.states.size; val planes = f.t.planes.size
        fila.performTouchInput { down(Offset(x(3.6), y2)); advanceEventTime(900); repeat(6) { moveBy(Offset(-8f, 0f)) }; up() }; waitForIdle()
        assertTrue(abs(sonidos[1].start - 2 * S) <= S / 5, "${sonidos[1].start / S.toFloat()}"); assertEquals(pasos + 1, g.history.states.size, "todo el gesto es un paso"); assertEquals(planes + 1, f.t.planes.size, "se prepara al soltar"); assertEquals(0L, f.t.planes.last().second)
        fila.performTouchInput { down(Offset(x(2.0) + 2f, y2)); repeat(8) { moveBy(Offset(6f, 0f)) }; up() }; waitForIdle(); assertTrue(sonidos[1].let { it.from > S / 2 && it.start - it.from < 2 * S + S / 5 && it.to == 4 * S }, "${sonidos[1]}")
        val era = sonidos; fila.performTouchInput { down(Offset(x(1.0), 22f)); repeat(8) { moveBy(Offset(-12f, 0f)) }; up() }; waitForIdle(); assertEquals(era, sonidos); assertTrue(f.t.sitios.last() > S, "se ha movido el vídeo")
        // Y en la otra fila, elegir el otro.
        fila.performTouchInput { down(Offset(200f, 22f)); up() }; waitForIdle(); assertTrue(elegido(1)); toca("editor-deshacer"); toca("editor-deshacer"); assertEquals(3 * S to 0L, sonidos[1].let { it.start to it.from })
    } }

    /** Al levantar uno con el vídeo en marcha, se para: si no, la fila correría bajo el dedo. */
    @Test fun mantenerPulsadoPara() { dos(); en {
        irAlGrupo("audio"); val fila = onNodeWithTag("video-pista-audio"); val y2 = 66f; onNodeWithTag("video-reproducir").performClick(); waitForIdle(); assertTrue(f.t.suena)
        fila.performTouchInput { down(Offset(195f + 3.4f * 48, y2)) }; mainClock.advanceTimeBy(900); waitForIdle(); assertTrue(!f.t.suena, "se para al levantarlo"); f.t.time(S); waitForIdle()
        fila.performTouchInput { repeat(6) { moveBy(Offset(8f, 0f)) }; up() }; waitForIdle(); assertTrue(abs(sonidos[1].start - 4 * S) <= S / 5, "${sonidos[1].start / S.toFloat()}")
    } }

    /** Con dos pegados, el principio del otro es del otro, no del borde del elegido. */
    @Test fun elVecinoPegadoSeLevanta() { dos(); en {
        irAlGrupo("audio"); toca("video-audio-2"); pon("video-linea", 5 * S); toca("audio-dividir"); assertTrue(elegido(3)); val fila = onNodeWithTag("video-pista-audio"); val y2 = 66f
        fila.performTouchInput { down(Offset(195f - 8f, y2)); advanceEventTime(900); repeat(6) { moveBy(Offset(-8f, 0f)) }; up() }; waitForIdle()
        assertTrue(elegido(2)); assertEquals(5 * S, sonidos.first { it.id == 3 }.start); assertTrue(abs(sonidos.first { it.id == 2 }.start - 2 * S) <= S / 5, "$sonidos")
    } }

    /** Una canción más larga que el vídeo: estirar hacia fuera lo que no se ve no la corta. */
    @Test fun elFinalQueNoSeVe() { dos(); en {
        irAlGrupo("audio"); toca("video-audio-1"); pon("video-linea", 15 * S); val fila = onNodeWithTag("video-pista-audio"); val era = g.history.states.size
        fun tira(dx: Float) { fila.performTouchInput { down(Offset(195f + 46, 22f)); repeat(10) { moveBy(Offset(dx, 0f)) }; up() }; waitForIdle() }
        tira(4f); assertEquals(60 * S, sonidos[0].to); assertEquals(era, g.history.states.size); tira(-6f); assertTrue(sonidos[0].to in 14 * S..15 * S + S / 2, "${sonidos[0].to / S.toFloat()}")
    } }

    @Test fun laFilaVaciaTambienMueveElVideo() = en {
        VideoPicker.choice = listOf(audio(4.0)); val fila = onNodeWithTag("video-pista-audio"); fila.performTouchInput { down(Offset(300f, 22f)); repeat(8) { moveBy(Offset(-24f, 0f)) }; up() }; waitForIdle()
        assertTrue(f.t.sitios.last() > 2 * S); assertTrue(!VideoShelf.state.value.busy && sonidos.isEmpty()); fila.performClick(); waitUntil(timeoutMillis = 15_000) { !VideoShelf.state.value.busy && sonidos.size == 1 }
    }

    /** Con el editor abierto las filas cambian: cada dedo tiene que dar en lo que se ve. */
    @Test fun alCerrarCadaUnoEnSuSitio() = en {
        pon("video-linea", 4 * S); pone(60.0, "Canción.mp3"); irAlGrupo("audio"); pone(4.0); for (t in listOf("editor-listo", "editor-atras")) if (hay(t)) toca(t)
        val fila = onNodeWithTag("video-pista-audio"); assertEquals(44, fila.fetchSemanticsNode().size.height); fila.performTouchInput { down(Offset(195f + 48, 34f)); up() }; waitForIdle(); assertTrue(elegido(2))
    }

    @Test fun elQueQuedaLejosSePuedeEnfocar() { dos(); en { irAlGrupo("audio"); toca("video-audio-2"); pon("sitio-empieza", 9 * S); pon("video-linea", 0); val c = onNodeWithTag("video-audio-2").fetchSemanticsNode().boundsInRoot; assertTrue(c.width >= 43 && c.height >= 43, "$c") } }

    /** Mover un borde y devolverlo no cambia nada, tampoco lo que quedaba de una subida cortada. */
    @Test fun devolverloASuSitio() { dos(); val x = g; VideoProjects.save(x.copy(history = x.history.push(x.edit.hear(2) { it.copy(fadeIn = 2 * S) }.splitSound(2, 4 * S)!!))).getOrThrow()
        val desk = VideoDesk(g, null); val h = desk.project.history; desk.pick(3); desk.trimSound(true, 5 * S); assertTrue(desk.moving); assertNull(desk.sound!!.slope); desk.trimSound(true, 4 * S); desk.settle(); assertEquals(h, desk.project.history)
        // Otro mando, con otro dedo, acaba lo que se movía.
        desk.moveSound(5 * S); desk.tuneSound { it.copy(volume = 0.3f) }; assertTrue(!desk.moving && desk.busy); desk.settle(); assertEquals(5 * S to 0.3f, desk.sound!!.let { it.start to it.volume }); desk.release()
    }

    @Test fun cerradaEsUnaFila() { dos(); en {
        fun alto() = onNodeWithTag("video-pista-audio").fetchSemanticsNode().size.height
        assertEquals(44, alto()); onNodeWithTag("video-audio-2").performSemanticsAction(SemanticsActions.OnClick) { it() }; waitForIdle(); assertEquals(88, alto()); assertTrue(elegido(2) && hay("musica-quitar")); toca("editor-atras"); assertEquals(44, alto()) } }

    @Test fun seExportaIgualQueSeOye() { dos(); en { irAlGrupo("exportar"); toca("editor-a-fotos"); waitUntil(timeoutMillis = 15_000) { hay("editor-exportada") }; assertEquals(f.t.planes.last().first.heard, f.exportados.single().heard) } }

    @Test fun cabeYSeCaptura() { val fotos = System.getenv("SIN_CAPTURAS") == null; val mal = mutableListOf<String>(); dos(); VideoProjects.load(p.id).project!!.let { x -> VideoProjects.save(x.copy(history = x.history.push(x.edit.sound(x.audios[1], 0.6f, S).sound(x.audios[1], 0.6f, 5 * S)))).getOrThrow() }
        fun SkikoComposeUiTest.foto(n: String) { if (!fotos) return; waitForIdle(); Thread.sleep(400); waitForIdle(); File(out, "$n.png").writeBytes(Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        fun SkikoComposeUiTest.mira(n: String, t: String) { val r = onRoot().fetchSemanticsNode().size; val c = lleva(t).fetchSemanticsNode().boundsInRoot; if (c.left < 0 || c.right > r.width + 1 || c.bottom > r.height + 1 || c.height < 44 * 2 - 1 || c.width < 44 * 2 - 1) mal += "$n $t $c" }
        for ((w, alto) in listOf(320 to 568, 430 to 932)) for (l in listOf(1f, 1.5f, 2f)) en(w, alto, l, 2f) { val n = "video_sonidos_${w}_letra${(l * 100).toInt()}"; foto("${n}_cerrada"); irAlGrupo("audio"); onNodeWithTag("video-audio-2").performSemanticsAction(SemanticsActions.OnClick) { it() }; waitForIdle(); foto(n)
            val v = onNodeWithTag("video-marco", useUnmergedTree = true).fetchSemanticsNode().size; if (v.height < 60 * 2) mal += "$n: la imagen mide ${v.height / 2}"
            for (t in listOf("editor-grupo-musica", "editor-grupo-sitio", "audio-dividir", "audio-repetir", "audio-duplicar", "musica-cambiar", "musica-quitar", "video-anadir-musica")) mira(n, t)
            toca("editor-grupo-sitio"); foto("${n}_sitio"); onNodeWithTag("video-audio-2").fetchSemanticsNode().boundsInRoot.let { if (it.height < 80) mal += "$n: no se ve la fila del elegido: $it" }; for (t in listOf("sitio-empieza-mas", "sitio-marca", "sitio-principio-mas", "sitio-final-menos")) mira(n, t)
            toca("editor-listo"); lleva("audio-repetir"); toca("audio-repetir"); pon("video-linea", 6 * S); foto("${n}_repite"); toca("editor-grupo-sitio"); foto("${n}_repite_sitio"); for (t in listOf("sitio-hasta-menos", "sitio-vuelta-principio-mas", "sitio-vuelta-final-menos")) mira(n, t); lleva("sitio-cuando"); foto("${n}_repite_fin"); toca("editor-deshacer") }
        assertTrue(mal.isEmpty(), mal.joinToString("\n"))
    }
}
