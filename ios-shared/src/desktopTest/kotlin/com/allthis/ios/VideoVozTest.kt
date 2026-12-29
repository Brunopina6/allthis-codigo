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
import com.allthis.ios.data.Ducking
import com.allthis.ios.data.VideoAudio
import com.allthis.ios.data.VideoEdit
import com.allthis.ios.data.VideoPlan
import com.allthis.ios.data.VideoTalk
import com.allthis.ios.data.hear
import com.allthis.ios.data.loopSound
import com.allthis.ios.data.sound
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
    @After fun luego() { VideoPicker.choice = emptyList(); VideoShelf.state.value.kept.forEach { VideoShelf.dropKept(it.id) }; VideoShelf.heard(p.id); VideoEngine.fake = null; Device.micAllowed = true; Device.recordTo = null; Device.recordAt = null; Device.canRecord = true; Device.headset = false; Device.interrupted = false; Device.recording = false; Device.slowMic = null; Device.recordSeconds = 4.0 }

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
        // Repetir la toma empieza en el mismo sitio y sustituye a la anterior, que mientras tanto no se oye; un solo paso.
        toca("voz-otra"); assertEquals(v, sonidos.single()); assertEquals(0f, f.t.aspectos.last().heard.single().ramps.maxOf { it.b }); pasa(3 * S + S / 2, 0.5); toca("voz-parar"); guardada(); assertEquals(listOf(3 * S to 0L), sonidos.map { it.start to it.from }); assertEquals("Voz 2", g.audio(sonidos.single().file)!!.name)
        assertEquals(1f, f.t.aspectos.lastOrNull { it.heard.isNotEmpty() }?.heard?.single()?.ramps?.maxOf { it.b }); toca("editor-deshacer"); assertEquals(v, sonidos.single())
        // Una toma vacía no se lleva la buena.
        Device.recordSeconds = null; toca("voz-otra"); toca("voz-parar"); assertTrue("vacía" in texto("voz-problema")); assertEquals(v, sonidos.single())
    }

    /** Se acaba sola: al llegar al final, si iOS la corta y al salir del editor. Lo grabado se guarda siempre. */
    @Test fun seAcabaSolaSinPerderse() { en {
        voz(); toca("voz-grabar"); pasa(S, 1.0); runOnUiThread { f.t.time(16 * S - 1000); f.t.suena = false; f.t.end() }; waitUntil(timeoutMillis = 5000) { !Device.recording }; guardada(); assertEquals(1, sonidos.size)
        va(0); toca("voz-grabar"); pasa(S, 1.0); Device.interrupted = true; waitUntil(timeoutMillis = 5000) { !hay("voz-parar") }; Device.interrupted = false; guardada(); assertEquals(2, sonidos.size); assertTrue("cortado" in texto("video-trayendo"))
        toca("voz-grabar"); toca("editor-listo"); assertTrue(!Device.recording); guardada(); assertEquals(3, sonidos.size); toca("editor-grupo-voz"); toca("voz-grabar"); assertTrue(Device.recording); toca("editor-volver"); assertTrue(!Device.recording); guardada() }
        assertEquals(4, sonidos.size); assertTrue(VideoShelf.state.value.kept.isEmpty())
    }

    /** A pantalla completa no se ve que se graba: se para, y nada puede dejar el micrófono abierto. */
    @Test fun aPantallaCompletaSePara() = en { voz(); toca("voz-grabar"); pasa(S, 1.0); toca("video-completa"); assertTrue(!Device.recording); guardada(); assertEquals(1, sonidos.size)
        var di: (() -> Unit)? = null; toca("video-completa"); Device.slowMic = { di = it }; toca("voz-grabar"); toca("video-completa"); runOnUiThread { di!!() }; waitForIdle(); assertTrue(!Device.recording) }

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
        toca("voz-parar"); guardada(); assertTrue(sonidos.isEmpty()); assertTrue(hay("voz-reintentar") && !hay("voz-grabar")); assertTrue(File(VideoShelf.state.value.kept.single().path).exists()); assertTrue(dir.list()!!.none { it.startsWith("audio-") })
        vs.forEachIndexed { i, v -> v.writeText(era[i]) }; toca("voz-reintentar"); guardada(); assertEquals(1, sonidos.size); assertTrue(VideoShelf.state.value.kept.isEmpty()); assertTrue(hay("voz-grabar"))
    }

    /** Con música, la voz entra a todo volumen y la música no se toca; el proyecto se lee igual. */
    @Test fun conMusicaYAlVolverAAbrir() {
        p = VideoProjects.score(p, VideoProjects.takeSound(p.id, audio(8.0, "Canción.mp3")).first!!)!!; val m = p.edit.sounds.single(); val q = VideoProjects.score(p, VideoProjects.takeSound(p.id, audio(3.0, "Voz 1.m4a")).first!!, VideoSpot(2 * S, lead = S / 2, voice = true))!!; VideoProjects.save(q).getOrThrow()
        assertEquals(q.history, g.history); assertEquals(m, sonidos[0]); assertEquals(1f to S / 2, sonidos[1].let { it.volume to it.from }); assertTrue("\"voice\"" !in File(VideoProjects.dir(p.id), "proyecto.json").readText().substringBefore("\"voice\":true"))
    }

    // --- Bajar lo demás al hablar ---
    @Test fun dondeSeHabla() { val q = -70f; val h = -20f; fun l(vararg p: Pair<Int, Float>) = p.flatMap { (n, v) -> List(n) { v } }
        val e = Ducking.STEP
        assertEquals(listOf(VideoTalk(20 * e, 60 * e)), Ducking.talk(l(20 to q, 40 to h, 40 to q))); assertEquals(1, Ducking.talk(l(20 to q, 20 to h, 10 to q, 20 to h, 20 to q)).size, "respirar no es callarse"); assertEquals(2, Ducking.talk(l(20 to q, 20 to h, 20 to q, 20 to h, 20 to q)).size)
        assertTrue(Ducking.talk(l(100 to q)).isEmpty()); assertTrue(Ducking.talk(emptyList()).isEmpty()); assertEquals(listOf(VideoTalk(0, 100 * e)), Ducking.talk(l(50 to -20f, 50 to -24f)), "sin silencios, todo es voz"); assertTrue(Ducking.talk(l(60 to q, 1 to h, 39 to q)).isEmpty(), "un golpe no es hablar")
        // Una frase en dos minutos callados; y una pausa justa no deja un tramo de duración cero.
        assertEquals(listOf(VideoTalk(1000 * e, 1040 * e)), Ducking.talk(l(1000 to q, 40 to h, 1360 to q))); val z = Ducking.talk(l(20 to q, 20 to h, 14 to q, 20 to h, 20 to q)); assertEquals(2, z.size); assertTrue(Ducking.under(0, listOf(VideoPlan.Ramp(0, 94 * e, 1f, 1f)), Ducking.line(z, 0.3f)).all { it.length > 0 })
        // Con ruido de fondo alto, lo que destaca.
        assertEquals(listOf(VideoTalk(30 * e, 60 * e)), Ducking.talk(l(30 to -40f, 30 to -15f, 40 to -40f))) }

    /** Al azar: los tramos cubren lo mismo, sin saltos nuevos y nunca más fuerte que sin bajar. */
    @Test fun losTramosCubrenLoMismo() { val r = kotlin.random.Random(5); repeat(400) {
        val m = VideoAudio("audio-1.mp3", 30 * S); var t = 0L; val talk = List(r.nextInt(0, 5)) { val a = t + r.nextLong(0, 3 * S); t = a + r.nextLong(S / 10, 3 * S); VideoTalk(a, t).also { t += S } }.filter { it.to <= 30 * S }; val v = VideoAudio("audio-2.m4a", 30 * S, talk = talk); val s = com.allthis.ios.data.VideoSource("video-a.mov", 1920, 1080, 60 * S, 30f); val low = listOf(0f, 0.3f, 0.7f).random(r)
        var e = VideoEdit().add(s).sound(m, 0.8f, r.nextLong(0, 9 * S)).hear(1) { it.copy(fadeIn = r.nextLong(0, 5 * S), fadeOut = r.nextLong(0, 5 * S)) }.sound(v, 1f, r.nextLong(0, 20 * S), lead = r.nextLong(0, 5 * S), voice = true); e = e.split(r.nextLong(S, 50 * S)) { S / 30 } ?: e; if (r.nextBoolean()) e = e.loopSound(1, true)
        fun p(x: VideoEdit) = VideoPlan.of(x, listOf(s), audios = listOf(m, v))!!
        val a = p(e); val b = p(e.copy(duck = low)); fun en(l: List<VideoPlan.Ramp>, at: Long) = l.last { it.at <= at }.let { it.a + (it.b - it.a) * ((at - it.at) / it.length.toFloat()) }
        val said = Ducking.spoken(e.sounds, listOf(m, v), a.duration)
        for ((x, y, start) in a.parts.indices.map { Triple(a.parts[it].ramps, b.parts[it].ramps, a.parts[it].start) } + listOf(Triple(a.heard[0].ramps, b.heard[0].ramps, a.heard[0].start))) { var u = 0L; for (q in y) { assertEquals(u, q.at); assertTrue(q.length > 0 && q.a in 0f..1f && q.b in 0f..1f); u += q.length }; assertEquals(x.sumOf { it.length }, u)
            repeat(20) { val at = r.nextLong(0, u); val here = said.any { start + at in it.from until it.to }; val far = said.none { start + at in it.from - Ducking.DOWN..it.to + Ducking.UP }; val w = en(x, at); val z = en(y, at); assertTrue(z <= w + 0.02f, "$z de $w"); if (here) assertTrue(abs(z - w * low) < 0.02f, "$z de ${w * low}") else if (far) assertTrue(abs(z - w) < 0.02f, "$z de $w") } }
        assertEquals(a.heard[1].ramps, b.heard[1].ramps, "la voz no se baja a sí misma") } }

    /** La música baja donde se habla, se ve y se exporta igual, y se guarda; una versión anterior no lo abre. */
    @Test fun bajaLaMusicaAlHablar() { p = VideoProjects.score(p, VideoProjects.takeSound(p.id, audio(60.0, "Canción.mp3")).first!!)!!; VideoProjects.save(p).getOrThrow(); en {
        voz(); toca("voz-grabar"); pasa(S, 1.0); toca("voz-parar"); guardada(); waitUntil(timeoutMillis = 10_000) { g.audios[1].talk != null }; assertEquals(listOf(VideoTalk(S, 3 * S)), g.audios[1].talk); val pasos = g.history.states.size; val planes = f.t.planes.size
        onNodeWithTag("voz-bajar").let { n -> runCatching { n.performScrollTo() }; n.performSemanticsAction(SemanticsActions.SetProgress) { it(0.3f) } }; waitForIdle(); assertEquals(0.3f, g.edit.duck); assertEquals(pasos + 1, g.history.states.size); assertEquals(planes, f.t.planes.size, "se oye al momento, sin preparar nada")
        val l = f.t.aspectos.last(); fun v(r: List<VideoPlan.Ramp>, t: Long) = r.last { it.at <= t }.let { it.a + (it.b - it.a) * ((t - it.at) / it.length.toFloat()) }
        val m = l.heard[0]; assertEquals(listOf(1f, 0.3f, 1f), listOf(S / 2, 2 * S, 5 * S).map { v(m.ramps, it) / m.ramps[0].a }); assertEquals(0.3f, v(l.parts[0].ramps, 2 * S)); assertEquals(1f, v(l.heard[1].ramps, 2 * S))
        assertTrue("\"version\":5" in File(VideoProjects.dir(p.id), "proyecto.json").readText()); toca("voz-bajar-quitar"); assertNull(g.edit.duck) } }

    /** Un audio traído también puede ser la voz. */
    @Test fun unAudioTraidoEsLaVoz() { p = VideoProjects.score(p, VideoProjects.takeSound(p.id, audio(8.0, "Nota.m4a")).first!!)!!; VideoProjects.save(p).getOrThrow(); assertNull(g.audios[0].talk); en {
        toca("editor-grupo-audio"); toca("editor-grupo-musica"); f.habla = null; toca("voz-marcar"); waitUntil(timeoutMillis = 10_000) { hay("voz-no-leida") }; assertTrue(sonidos[0].voice && g.audios[0].talk == null); toca("voz-marcar"); assertTrue(!sonidos[0].voice && !hay("voz-bajar")) }
        // Al volver a abrirlo se intenta otra vez.
        f.habla = emptyList(); en { toca("editor-grupo-audio"); toca("editor-grupo-musica"); toca("voz-marcar"); waitUntil(timeoutMillis = 10_000) { hay("voz-callada") }; assertTrue(sonidos[0].voice && hay("voz-bajar")); assertEquals(emptyList(), g.audios[0].talk) }
        // Y al exportar no se queda sin bajar por no haberla escuchado aún.
        f.habla = listOf(1.0..3.0); val x = g.copy(audios = g.audios.map { it.copy(talk = null) }, history = g.history.push(g.edit.copy(duck = 0.5f))); assertEquals(listOf(VideoTalk(S, 3 * S)), VideoProjects.listened(x).audios[0].talk) }

    @Test fun cabeYSeCaptura() { val mal = mutableListOf<String>()
        for ((w, alto) in listOf(320 to 568, 430 to 932)) for (l in listOf(1f, 2f)) { val n = "video_voz_${w}_letra${(l * 100).toInt()}"; en(w, alto, l, 2f) {
            fun foto(t: String) { waitForIdle(); if (System.getenv("SIN_CAPTURAS") == null) File(out, "${n}_$t.png").writeBytes(Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
            fun mira(vararg ts: String) { for (t in ts) { val c = onNodeWithTag(t).performScrollTo().fetchSemanticsNode().boundsInRoot; if (c.left < 0 || c.right > w * 2 + 1 || c.height < 87) mal += "$n $t $c" } }
            voz(); mira("voz-grabar"); foto("antes"); toca("voz-grabar"); pasa(2 * S, 2.0); waitForIdle(); mira("voz-parar"); foto("grabando"); toca("voz-parar"); guardada(); mira("voz-grabar", "voz-escuchar", "voz-otra", "voz-quitar", "voz-bajar"); onNodeWithTag("voz-grabar").performScrollTo(); foto("hecha"); toca("voz-quitar") } }
        assertTrue(mal.isEmpty(), mal.joinToString("\n"))
    }
}
