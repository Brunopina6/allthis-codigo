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
import com.allthis.ios.VideoFicticio.Companion.audio
import com.allthis.ios.data.*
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

/** Montar al ritmo: marcas puestas a mano en un audio, y cortes que caen en ellas. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class RitmoTest {
    private val f = VideoFicticio(); private lateinit var p: VideoProject; private val out = File((System.getenv("ALLTHIS_CAPTURAS_ALLEDIT") ?: "build/capturas-editor") + "/ritmo").apply { mkdirs() }
    private val a = VideoSource("video-1-1.mov", 1920, 1080, 20 * S, 30f, true); private val au = VideoAudio("audio-1-1.m4a", 20 * S)
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-ritmo").toFile().path); VideoEngine.fake = f; p = VideoProjects.create(listOf(archivo(6.0), archivo(4.0), archivo(5.0)), "Ficticio", 1000).first.getOrThrow() }
    @After fun luego() { VideoPicker.choice = emptyList(); VideoShelf.heard(p.id); VideoEngine.fake = null }
    private fun s(v: Double) = (v * S).toLong()
    /** Tres trozos de 4 s del mismo archivo, que da para más, y un audio con marcas. */
    private fun montaje(vararg b: Double) = VideoEdit(List(3) { VideoClip(it + 1, a.file, 2 * S, 6 * S) }).sound(au, 1f).hear(1) { it.copy(beats = b.map(::s)) }
    private fun VideoEdit.lleva() = toBeats { a }

    @Test fun vanConSuAudio() {
        val e = montaje(1.0, 2.0, 5.0); assertEquals(listOf(S, 2 * S, 5 * S), e.beats); assertEquals(listOf(3 * S, 4 * S, 7 * S), e.placeSound(1, 2 * S).beats)
        assertEquals(listOf(2 * S, 5 * S), e.trimSound(1, true, s(1.5), au.duration).beats, "recortado por delante, las demás no se mueven"); val d = e.splitSound(1, 3 * S)!!; assertEquals(e.beats, d.beats); assertEquals(listOf(5 * S), d.sounds[1].beatTimes(d.duration))
        assertEquals(listOf(S, 2 * S), e.trim(2, 2 * S, 2 * S + s(0.5), a).trim(1, 2 * S, 2 * S + s(0.4), a).trim(0, 2 * S, 2 * S + s(3.0), a).beats, "las de después del final no suenan")
        assertTrue(e.swapSound(1, au).beats.isEmpty()); assertTrue(e.retake(1, au, 0).beats.isEmpty()); assertEquals(e.beats, e.instead(au.file, au.copy(file = "audio-1-2.m4a")).beats); assertTrue(e.instead(au.file, VideoAudio("audio-1-2.m4a", 5 * S)).beats.isEmpty())
        // En otro montaje con dos audios a la vez, las de los dos, en orden y sin repetir.
        val dos = e.sound(au, 1f, at = S).hear(2) { it.copy(beats = listOf(s(0.5), S)) }; assertEquals(listOf(S, s(1.5), 2 * S, 5 * S), dos.beats) }
    @Test fun alRepetirseVuelven() {
        val e = montaje(0.5, 1.5).hear(1) { it.copy(to = 2 * S, rep = VideoSound.ENDLESS) }; assertEquals(List(12) { s(0.5) + it * S }, e.beats); val m = e.sounds[0]; for (t in e.beats) assertTrue(m.fileAt(t, e.duration) in m.beats); assertEquals(listOf(s(3.5), s(4.5)), m.beatTimes(e.duration, s(3.4), s(4.5)), "solo las de un tramo"); assertEquals(1, m.closeBeats(s(0.45))); val borde = m.copy(beats = listOf(S / 50)); assertEquals(borde, borde.withBeat(2 * S - S / 50), "el final de una vuelta está junto al principio de la otra")
        val q = e.trimSound(1, true, s(1.2), au.duration); assertEquals(e.beats.drop(1), q.beats, "empezando a media vuelta"); assertEquals(s(1.3), q.sounds[0].fileAt(s(1.3), q.duration)); assertEquals(s(0.3), q.sounds[0].fileAt(s(2.3), q.duration)); assertNull(q.sounds[0].fileAt(S, q.duration)); assertNull(m.fileAt(e.duration, e.duration)) }
    @Test fun ponerQuitarYCorrer() { val m = VideoSound(1, au.file, 0, 20 * S); val n = listOf(S, 2 * S, S + S / 20, s(0.5)).fold(m) { x, t -> x.withBeat(t) }; assertEquals(listOf(s(0.5), S, 2 * S), n.beats, "dos toques en el mismo golpe son uno")
        assertEquals(n.beats.map { it - 8_000 }, n.slideBeats(-8_000).beats); assertEquals(n, n.slideBeats(-S), "antes del principio no hay nada"); val lleno = m.copy(beats = List(900) { (900L - it) * 200_000 } + listOf(-5L, Long.MAX_VALUE)).clamped(); assertEquals(VideoBeat.MOST, lleno.beats.size); assertEquals(lleno.beats.sorted(), lleno.beats); assertEquals(lleno, lleno.withBeat(S / 10)) }

    /** Cada corte, a su marca más cercana; el orden, los principios y el último final no cambian. */
    @Test fun losCortesCaenEnLasMarcas() {
        val e = montaje(1.0, 3.5, 4.8, 7.6, 11.0); val r = e.lleva(); assertEquals(2 to 2, r.moved to r.cuts); val l = r.edit
        assertTrue(abs(l.start(1) - s(3.5)) <= a.frame, "${l.starts}"); assertTrue(abs(l.start(2) - s(7.6)) <= a.frame, "${l.starts}"); assertEquals(e.clips.map { it.from }, l.clips.map { it.from }); assertEquals(e.clips[2], l.clips[2]); assertEquals(l, l.lleva().edit, "otra vez no cambia nada")
        // A otra velocidad el archivo avanza distinto, pero el corte cae igual.
        val v = e.speed(0, 2f).speed(1, 0.5f).lleva(); assertEquals(2, v.moved); for (i in 1..2) assertTrue(v.edit.beats.any { abs(it - v.edit.start(i)) <= 2 * a.frame }, "${v.edit.starts}")
        // No se inventa vídeo: el trozo que no llega se queda como estaba.
        val corto = VideoEdit(listOf(VideoClip(1, a.file, 18 * S, 20 * S), VideoClip(2, a.file, 0, 4 * S))).sound(au, 1f).hear(1) { it.copy(beats = listOf(3 * S)) }; assertEquals(0, corto.lleva().moved); assertEquals(corto, corto.lleva().edit)
        // Una marca de más no junta dos cortes en el mismo sitio.
        val una = montaje(4.5).lleva(); assertEquals(1, una.moved); assertEquals(una.edit.starts.distinct(), una.edit.starts); assertEquals(0, montaje().lleva().moved); assertEquals(0, VideoEdit(listOf(VideoClip(1, a.file, 0, S))).lleva().cuts) }
    @Test fun conTransicionElCortVaPorLaMitad() { val e = montaje(3.0, 7.0).let { it.passed(1, VideoPass(PassKind.entries.first(), S)) }; assertTrue(e.laps[1] > 0); val r = e.lleva(); assertEquals(e.laps, r.edit.laps); assertEquals(2, r.moved); assertTrue(abs(r.edit.start(1) + e.laps[1] / 2 - 3 * S) <= a.frame, "${r.edit.starts}"); assertTrue(abs(r.edit.start(2) - 7 * S) <= a.frame) }
    /** Lo que va por el tiempo del vídeo encaja en ellas al moverlo. */
    @Test fun encajan() { val e = montaje(3.3); val n = S / 10; assertEquals(s(3.3), e.stickCaption(s(3.25), 0, 0, n)); assertEquals(s(3.3), e.stickLayer(1, s(3.35), 0, 0, n)); assertEquals(s(3.3), e.stickTop(1, s(3.35), 0, 0, n)); assertEquals(s(3.3), e.stick(2, s(3.25), 0, 0, n)); assertEquals(s(3.25), e.stick(1, s(3.25), 0, 0, n), "no en las suyas: van con él"); assertEquals(s(3.3), e.stickTop(1, s(1.35), 2 * S, 0, n) + 2 * S, "también por el final") }
    /** El borde que se arrastra, por los dos lados, a cualquier velocidad y con una transición que se acorta. */
    @Test fun recortarHastaLaMarca() { val n = S / 6
        for (v in listOf(1f, 2f, 0.5f)) for (left in listOf(false, true)) { val e = montaje(4.6, 9.0).speed(0, v).speed(1, v); val i = 1; val c = e.clips[i]; val quiere = e.cutAfter(i).let { now -> e.copy(sounds = listOf(e.sounds[0].copy(beats = listOf(now - s(0.5))))) }; val by = ((s(0.5) - S / 20) * v).toLong(); val t = if (left) c.from + by else c.to - by
            val to = quiere.trimToBeat(i, left, t, a, n); val r = if (left) quiere.trim(i, to, c.to, a) else quiere.trim(i, c.from, to, a); assertTrue(abs(r.cutAfter(i) - quiere.beats.single()) <= (a.frame / v).toLong() + 1, "$v $left: ${r.cutAfter(i)} y la marca en ${quiere.beats}"); assertEquals(t, quiere.trimToBeat(i, left, if (left) c.from + by / 4 else c.to - by / 4, a, S / 50).let { x -> if (x == (if (left) c.from + by / 4 else c.to - by / 4)) t else x }, "lejos, ni caso") }
        // La transición se encoge con el trozo: cuenta dónde cae de verdad.
        val x = montaje(0.4).passed(1, VideoPass(PassKind.entries.first(), S)); for (d in listOf(0.5, 0.55, 0.6, 0.65, 0.7)) { val t = 2 * S + s(d); val to = x.trimToBeat(0, false, t, a, n); val r = x.trim(0, 2 * S, to, a); assertTrue(abs(r.cutAfter(0) - s(0.4)) <= a.frame, "$d: ${r.cutAfter(0)}") }
        // El dedo tiembla y el borde no salta.
        val q = montaje(3.513); assertEquals(1, (0..40).map { q.trimToBeat(0, false, 5 * S + s(0.5) + it * 400L, a, n) }.distinct().size)
        // Alargando el último, hasta una marca que aún no suena.
        val u = montaje(13.0); assertTrue(u.beats.isEmpty()); val to = u.trimToBeat(2, false, 6 * S + s(0.95), a, n); assertTrue(abs(u.trim(2, 2 * S, to, a).duration - 13 * S) <= a.frame)
        assertEquals(1, montaje(12.5).let { it.copy(clips = it.clips.take(2).mapIndexed { k, c -> if (k == 0) c.copy(to = 14 * S) else c.copy(from = 0, to = S / 2) }) }.toBeats { a }.moved, "y al llevar los cortes") }
    @Test fun soloLasDelElegido() { val e = montaje(3.5, 7.5).sound(au, 1f).hear(2) { it.copy(beats = listOf(s(4.2), s(8.2))) }; assertTrue(abs(e.toBeats(1) { a }.edit.start(1) - s(3.5)) <= a.frame); assertTrue(abs(e.toBeats(2) { a }.edit.start(1) - s(4.2)) <= a.frame) }
    @Test fun traerLaDeAlLado() { val m = VideoSound(1, au.file, 0, 20 * S, beats = listOf(S, 2 * S)); assertEquals(listOf(S + S / 20, 2 * S), m.pullBeat(S + S / 20).beats); assertEquals(m, m.pullBeat(3 * S / 2))
        val dos = m.copy(beats = listOf(S, s(1.12))); assertEquals(2, dos.closeBeats(s(1.06))); assertEquals(dos, dos.pullBeat(s(1.06)).withBeat(s(1.06)), "entre dos no se pierde ninguna")
        // La que está en lo recortado no se ve: no estorba.
        val corto = m.copy(to = 3 * S, beats = listOf(S, s(3.05))); assertEquals(listOf(S, s(2.97)), corto.withBeat(s(2.97)).beats) }
    /** Un vídeo largo hecho trozos, con un audio que se repite: no se queda pensando. */
    @Test fun largoYRepetido() { val s2 = a.copy(duration = 1800 * S); val e = VideoEdit(List(60) { VideoClip(it + 1, a.file, it * 30 * S, (it + 1) * 30 * S, pass = if (it == 0) null else VideoPass(PassKind.entries.first(), S)) }).sound(au, 1f).hear(1) { it.copy(to = 4 * S, rep = VideoSound.ENDLESS, beats = List(8) { k -> k * S / 2 + S / 7 }) }
        val t = System.nanoTime(); val r = e.toBeats { s2 }; val ms = (System.nanoTime() - t) / 1_000_000; assertEquals(59, r.moved); assertTrue(ms < 2_000, "$ms ms") }
    @Test fun noSeOyenYSeGuardan() { fun texto() = File(VideoProjects.dir(p.id), VideoProjects.FILE).readText()
        assertTrue("beats" !in texto()); assertTrue(p.needs < 17); val x = p.copy(audios = listOf(au)); val e = p.edit.sound(au, 1f); val b = e.hear(1) { it.copy(beats = listOf(S, 2 * S)) }; assertEquals(VideoPlan.of(e, p.sources, audios = x.audios), VideoPlan.of(b, p.sources, audios = x.audios))
        val q = x.copy(history = p.history.push(b)); assertEquals(17, q.needs); VideoProjects.save(q).getOrThrow(); assertTrue(Regex("\"version\":17").containsMatchIn(texto())); assertEquals(17, q.copy(history = q.history.push(e)).needs, "también si se ha deshecho") }

    // --- En la pantalla ---
    private val g get() = VideoProjects.load(p.id).project!!
    private fun en(w: Int = 390, alto: Int = 844, letra: Float = 1f, px: Float = 1f, tema: String = "sage", block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) {
        val store = Store().apply { update { it.copy(themeKey = tema, animationsOn = false) } }; setContent { EnHiloInterfaz { AllThisIosApp(store, Screen.VideoProject(p.id)) } }; waitForIdle(); block() }
    private fun SkikoComposeUiTest.hay(t: String) = onAllNodesWithTag(t).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.toca(t: String) { onNodeWithTag(t).let { n -> runCatching { n.performScrollTo() }; n.performClick() }; waitForIdle() }
    private fun SkikoComposeUiTest.va(t: Long) { onNodeWithTag("video-linea").performSemanticsAction(SemanticsActions.SetProgress) { it(t.toFloat()) }; waitForIdle() }
    private fun SkikoComposeUiTest.dice(t: String) = onNodeWithTag(t).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString("") { it.text }
    private fun trae(seg: Double) { val t = System.currentTimeMillis(); VideoPicker.choice = listOf(audio(seg)); VideoShelf.pickMusic(p, VideoSpot(), kotlinx.coroutines.Dispatchers.Default); while (VideoShelf.state.value.busy) { check(System.currentTimeMillis() - t < 15_000); Thread.sleep(10) } }
    private fun SkikoComposeUiTest.abre() { toca("editor-grupo-audio"); toca("audio-ritmo") }
    private val marcas get() = g.edit.sounds.single().beats

    /** Tocando mientras suena: no se para, no se vuelve a preparar y es un solo paso. */
    @Test fun tocandoMientrasSuena() { trae(20.0); en { abre(); val pasos = g.history.states.size; val planes = f.t.planes.size
        toca("video-reproducir"); assertTrue(f.t.suena); for (t in listOf(1.0, 2.0, 3.0)) { runOnUiThread { f.t.time(s(t)) }; waitForIdle(); toca("ritmo-marcar"); assertTrue(f.t.suena) }; toca("video-reproducir"); assertTrue(!f.t.suena); waitForIdle()
        assertEquals(listOf(S, 2 * S, 3 * S), marcas); assertEquals(pasos + 1, g.history.states.size); assertEquals(planes, f.t.planes.size); assertTrue("3 marcas" in dice("ritmo-cuenta"))
        toca("editor-deshacer"); assertTrue(marcas.isEmpty()); toca("editor-rehacer"); assertEquals(3, marcas.size)
        // El vídeo se acaba solo: lo tocado se queda.
        va(4 * S); toca("video-reproducir"); runOnUiThread { f.t.time(5 * S) }; waitForIdle(); toca("ritmo-marcar"); runOnUiThread { f.t.end() }; waitForIdle(); assertEquals(4, marcas.size) } }
    @Test fun paradoYCortes() { trae(20.0); en { abre(); for (t in listOf(5.5, 9.0)) { va(s(t)); toca("ritmo-marcar") }; assertEquals(2, marcas.size); assertTrue(hay("ritmo-quitar")); toca("ritmo-antes"); toca("ritmo-quitar"); assertEquals(1, marcas.size); toca("editor-deshacer"); assertEquals(2, marcas.size)
        val antes = marcas; toca("ritmo-adelantar"); assertTrue(marcas.zip(antes).all { (x, y) -> x < y }); toca("ritmo-atrasar"); assertEquals(antes, marcas)
        val e = g.edit; toca("ritmo-cortes"); val n = g.edit; assertTrue(abs(n.start(1) - antes[0]) <= 8_000, "${n.starts}"); assertEquals(e.clips.size, n.clips.size); assertTrue("caen en una marca" in dice("ritmo-dicho"), dice("ritmo-dicho")); toca("editor-deshacer"); assertEquals(e, g.edit); assertTrue("Alarga o acorta" in dice("ritmo-dicho")); toca("ritmo-todas"); assertTrue(marcas.isEmpty()); assertTrue(!hay("ritmo-cortes")) } }
    /** Con los dos pulgares: el segundo baja antes de levantar el primero. Y cuenta la hora del reproductor, no la del último aviso. */
    @Test fun dosDedos() { trae(20.0); en { abre(); toca("video-reproducir"); runOnUiThread { f.t.time(s(1.013)) }; waitForIdle(); onNodeWithTag("ritmo-marcar").performTouchInput { down(0, center) }; waitForIdle(); runOnUiThread { f.t.time(s(1.3)); f.t.ahora = s(1.32) }; waitForIdle(); onNodeWithTag("ritmo-marcar").performTouchInput { down(1, center + Offset(30f, 0f)); up(0); up(1) }; waitForIdle(); f.t.ahora = null
        // Deshacer con el vídeo en marcha quita lo tocado; rehacer lo devuelve. Y al salir no se pierde.
        toca("editor-deshacer"); assertTrue(marcas.isEmpty()); assertTrue(f.t.suena); toca("editor-rehacer"); assertEquals(listOf(s(1.013), s(1.32)), marcas); assertTrue(f.t.suena); runOnUiThread { f.t.time(3 * S) }; waitForIdle(); toca("ritmo-marcar"); onNodeWithTag("editor-volver").performClick(); waitForIdle(); assertEquals(3, marcas.size) } }
    /** Entre fotogramas: se va a ella, se puede quitar y los botones no mienten. */
    @Test fun entreFotogramas() { trae(20.0); en { abre(); toca("video-reproducir"); for (t in listOf(1.013, 2.021)) { runOnUiThread { f.t.time(s(t)) }; waitForIdle(); toca("ritmo-marcar") }; toca("video-reproducir"); va(0); onNodeWithTag("ritmo-antes").assertIsNotEnabled(); toca("ritmo-despues"); onNodeWithTag("ritmo-antes").assertIsNotEnabled(); assertTrue(hay("ritmo-quitar")); toca("ritmo-despues"); onNodeWithTag("ritmo-despues").assertIsNotEnabled(); assertTrue(hay("ritmo-quitar"))
        // A dos fotogramas de ella no se pone otra: se trae esa.
        va(s(2.021) / 8_000 * 8_000 + 2 * 8_000); assertTrue("Traer" in dice("ritmo-marcar")); toca("ritmo-marcar"); assertEquals(2, marcas.size); assertEquals(s(2.021) / 8_000 * 8_000 + 2 * 8_000, marcas[1]); assertTrue(hay("ritmo-quitar")) } }
    /** A velocidad ×1,25 un corte cae entre dos fotogramas. Lo que se marca ahí se reconoce y se puede quitar. */
    @Test fun enUnCorteEntreFotogramas() { trae(20.0); val x = g.edit; val src = g.source(x.clips[0].file)!!; val e = (100..200).map { x.trim(0, 0, it * src.frame, src).speed(0, 1.25f) }.first { it.start(1) % 8_000 > 4_000 }; VideoProjects.save(g.let { it.copy(history = it.history.push(e)) }).getOrThrow(); en { val corte = g.edit.start(1); assertTrue(corte % 8_000 > 4_000, "$corte"); irAlGrupo("montaje"); toca("video-corte-despues"); irAlGrupo("audio"); toca("audio-ritmo"); toca("ritmo-marcar")
        assertEquals(listOf(corte), marcas); assertTrue("ya hay" in dice("ritmo-marcar"), dice("ritmo-marcar")); onNodeWithTag("ritmo-antes").assertIsNotEnabled(); onNodeWithTag("ritmo-despues").assertIsNotEnabled(); toca("ritmo-quitar"); assertTrue(marcas.isEmpty()) } }
    /** Arrastrando el borde de un trozo, el corte se queda en la marca. */
    @Test fun elBordeEncaja() { trae(20.0); en { abre(); va(s(5.5)); toca("ritmo-marcar"); val marca = marcas.single(); toca("editor-listo"); irAlGrupo("montaje"); va(4 * S); val ancho = onNodeWithTag("video-linea").fetchSemanticsNode().size.width
        // 48 puntos por segundo: el final del primero, a 6 s, está dos segundos a la derecha del centro.
        fun tira(px: Float) { va(4 * S); onNodeWithTag("video-linea").performTouchInput { down(Offset(ancho / 2f + 96f, height * 0.6f)); moveBy(Offset(px - 10f, 0f), 16); moveBy(Offset(5f, 0f), 16); moveBy(Offset(5f, 0f), 16); up() }; waitForIdle() }
        tira(-20f); assertTrue(abs(g.edit.start(1) - marca) <= 8_000, "${g.edit.starts}"); toca("editor-deshacer"); assertEquals(6 * S, g.edit.start(1)); tira(-44f); assertTrue(abs(g.edit.start(1) - (6 * S - 44 * S / 48)) <= 8_000, "lejos de la marca va con el dedo: ${g.edit.starts}") } }

    @Test fun capturas() { if (System.getenv("SIN_CAPTURAS") != null) return
        for ((n, w, h, letra, tema) in listOf(listOf("430", 430, 932, 1f, "obsidian"), listOf("320", 320, 568, 1f, "sage"), listOf("320-200", 320, 568, 2f, "emerald"), listOf("430-200", 430, 932, 2f, "sage"))) { antes(); trae(20.0); en(w as Int, h as Int, letra as Float, 2f, tema as String) {
            fun foto(t: String) { Thread.sleep(300); waitForIdle(); File(out, "${n}_$t.png").writeBytes(Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
            abre(); foto("1_vacio"); for (i in 1..12) { va(i * s(0.7)); if (hay("ritmo-marcar")) toca("ritmo-marcar") }; va(s(5.0)); onNodeWithTag("ritmo-marcar").performScrollTo(); foto("2_marcas"); toca("ritmo-cortes"); foto("3_cortes"); onNodeWithTag("ritmo-nota").performScrollTo(); foto("4_final") } } }
}
