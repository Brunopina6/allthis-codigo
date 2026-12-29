package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.allthis.ios.VideoFicticio.Companion.S
import com.allthis.ios.VideoFicticio.Companion.archivo
import com.allthis.ios.data.*
import java.io.File
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Before
import org.junit.Test

/** Bloque 4g: vídeos encima del vídeo. Aquí, las cuentas, el guardado y la pantalla; que iOS los pinte y suenen lo prueba el iPhone simulado (VideoCases.kt). */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class VideoEncimaTest {
    private val f = VideoFicticio(); private lateinit var p: VideoProject; private val out = File("build/capturas-editor").apply { mkdirs() }
    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-video-encima").toFile().path); VideoEngine.fake = f
        p = VideoProjects.create(listOf(video(10.0), video(6.0)), "Ficticio", 1000).first.getOrThrow()
    }
    @After fun luego() { VideoPicker.choice = emptyList(); VideoShelf.heard(p.id); VideoEngine.fake = null }
    private fun video(s: Double, w: Int = 1920, h: Int = 1080) = File.createTempFile("ficticio", ".mov").apply { writeText("$w;$h;${(s * S).toLong()};30;true"); deleteOnExit() }.path

    private val a = VideoSource("video-a.mov", 1920, 1080, 10 * S, 30f); private val b = VideoSource("video-b.mov", 1920, 1080, 6 * S, 30f); private val c = VideoSource("video-c.mov", 1080, 1920, 4 * S, 30f); private val tres = listOf(a, b, c)
    private val solo = VideoEdit().add(a).add(b)
    private fun VideoEdit.va(id: Int) = top(id)!!.let { startOf(it) to endOf(it) }
    private fun VideoEdit.plan() = VideoPlan.of(this, tres)!!

    @Test fun vaConSuImagen() {
        val e = solo.addTop(c, 4 * S)!!; assertEquals(4 * S to 8 * S, e.va(1)); assertEquals(16 * S, e.duration)
        assertEquals(2 * S to 6 * S, e.trim(0, 2 * S, 10 * S, a).va(1)); assertEquals(2 * S to 6 * S, e.speed(0, 2f).va(1)); assertEquals(10 * S to 14 * S, e.move(0, 1).va(1))
        // Se va con su trozo, y al dividirlo va con el lado donde está su imagen.
        assertTrue(e.remove(0).tops.isEmpty()); val d = e.split(3 * S) { 8000 }!!; assertEquals(d.clips[1].id, d.top(1)!!.on); assertEquals(S to 5 * S, d.remove(0).va(1)); assertTrue(d.remove(1).tops.isEmpty())
        // No alarga el vídeo.
        val z = solo.addTop(c, 15 * S)!!; assertEquals(15 * S to 16 * S, z.va(1)); assertEquals(16 * S, z.plan().duration); assertEquals(S, z.plan().tops.single().part.length)
    }

    /** Dos a la vez como mucho, además del de abajo. */
    @Test fun noSeJuntanDemasiados() {
        val e = solo.addTop(c, S)!!.addTop(c, 2 * S)!!; assertEquals(2, e.crowd); assertNull(e.addTop(c, 3 * S)); val t = assertNotNull(e.addTop(c, 7 * S)); assertEquals(listOf(1, 2, 3), t.tops.map { it.id })
        assertNull(t.placeTop(3, 3 * S)); assertNull(t.trimTop(3, false, 99 * S, c)?.takeIf { it.crowd > 2 }); assertEquals(8 * S to 12 * S, t.placeTop(3, 8 * S)!!.va(3)); assertNotNull(t.speedTop(1, 0.25f)); assertNull(t.placeTop(3, 5 * S + S / 2)!!.speedTop(1, 0.5f))
        // Quitar un trozo de abajo sí puede juntarlos: no se pierde ninguno, y se pueden separar o mover el resto.
        var q = solo.add(a); q = q.addTop(c, 0)!!.addTop(c, S / 2)!!.addTop(c, 11 * S)!!; q = q.copy(tops = q.tops.map { if (it.id == 3) it.copy(on = q.clips[0].id, at = S) else it }); assertEquals(3, q.crowd); assertNotNull(q.placeTop(3, 2 * S)); assertEquals(2, q.placeTop(3, 12 * S)!!.crowd)
        var n = solo; for (i in 0 until VideoTop.MOST) n = n.addTop(c.copy(duration = S), i * S)!!; assertNull(n.addTop(c, 15 * S)); assertNull(n.duplicateTop(1)); assertNull(n.splitTop(1, S / 2, 8000))
    }

    @Test fun recortarDividirYDuplicar() {
        val e = solo.addTop(c, 4 * S)!!
        // Al recortar por delante, lo que se ve no se mueve de su hora.
        val l = e.trimTop(1, true, 5 * S, c)!!; assertEquals(5 * S to 8 * S, l.va(1)); assertEquals(S, l.top(1)!!.clip.from); assertEquals(4 * S to 8 * S, l.trimTop(1, true, 0, c)!!.va(1)); assertEquals(4 * S to 6 * S, e.trimTop(1, false, 6 * S, c)!!.va(1)); assertEquals(4 * S to 8 * S, e.trimTop(1, false, 99 * S, c)!!.va(1))
        assertTrue(e.trimTop(1, true, 99 * S, c)!!.va(1).let { it.second - it.first in 1..2 * VideoClip.LEAST }); val r = e.speedTop(1, 2f)!!; assertEquals(4 * S to 6 * S, r.va(1)); assertEquals(2 * S, r.trimTop(1, true, 5 * S, c)!!.top(1)!!.clip.from)
        // Dividido, se sigue viendo lo mismo a la misma hora.
        for (x in listOf(e, r)) { val d = x.splitTop(1, 5 * S, 8000)!!; assertEquals(listOf(x.va(1).first to 5 * S, 5 * S to x.va(1).second), d.tops.map { d.va(it.id) }); assertEquals(d.top(1)!!.clip.to, d.top(2)!!.clip.from); assertEquals(1, d.crowd) }
        assertNull(e.splitTop(1, 4 * S, 8000)); assertNull(e.splitTop(1, 9 * S, 8000)); val g = e.duplicateTop(1)!!; assertEquals(8 * S to 12 * S, g.va(2)); assertNull(solo.addTop(c, 14 * S)!!.duplicateTop(1))
        assertEquals(listOf(2, 1), g.liftTop(1, true).tops.map { it.id }); assertEquals(g, g.liftTop(1, false)); assertEquals(listOf(2), g.removeTop(1).tops.map { it.id })
    }

    /** Dónde va: en partes de la imagen, así que en cualquier tamaño queda igual. */
    @Test fun suSitio() {
        val e = solo.addTop(c, S)!!; val t = e.plan().tops.single(); assertEquals(1080 * 0.6f, t.part.h, 0.01f); assertEquals(1080 * 0.6f * 9 / 16, t.part.w, 0.01f); assertEquals(960f, t.part.x + t.part.w / 2, 0.01f); assertEquals(540f, t.part.y + t.part.h / 2, 0.01f)
        val g = e.setTop(1) { it.copy(x = 0.25f, y = 2f, size = 99f, angle = 270f, alpha = Float.NaN) }.top(1)!!; assertEquals(listOf(0.25f, 1f, VideoTop.BIG, -90f, 1f), listOf(g.x, g.y, g.size, g.angle, g.alpha))
        val m = e.setTop(1) { it.copy(x = 0.3f, size = 0.5f) }; val grande = VideoPlan.of(m, tres, exact = 2160)!!.tops.single().part; val normal = m.plan().tops.single().part; assertEquals(normal.x * 2, grande.x, 0.1f); assertEquals(normal.w * 2, grande.w, 0.1f)
        // De lado cabe entero igual, y no hace falta preparar nada para moverlo o darle color.
        val v = e.dressTop(1) { it.copy(turns = 1) }.plan().tops.single().part; assertTrue(v.w > v.h); assertTrue(e.plan().sameCuts(m.plan())); assertTrue(e.plan().sameCuts(e.dressTop(1) { it.copy(color = PhotoEdit(exposure = 0.3f), volume = 0.2f) }.plan())); assertTrue(!e.plan().sameCuts(e.placeTop(1, 2 * S)!!.plan())); assertTrue(!e.plan().sameCuts(solo.plan()))
        assertNull(e.dressTop(1) { it.copy(color = PhotoEdit(exposure = 0.3f)) }.plan().bare().tops.single().part.color)
    }

    /** El marco y las esquinas van con su tamaño, en cualquier resolución, y nada de esto obliga a preparar el vídeo otra vez. */
    @Test fun marcoYMezcla() {
        val e = solo.addTop(c, S)!!; val n = e.setTop(1) { it.copy(mix = TopMix.SCREEN, border = 0.1f, ink = 0xFF102030, corner = 0.5f) }; val t = n.plan().tops.single(); assertEquals(TopMix.SCREEN to 0xFF102030, t.mix to t.ink); assertEquals(t.part.w * 0.1f, t.border, 0.01f); assertEquals(t.part.w / 4, t.corner, 0.01f); assertTrue(e.plan().sameCuts(n.plan()))
        val grande = VideoPlan.of(n, tres, exact = 2160)!!.tops.single(); assertEquals(t.border * 2, grande.border, 0.05f); assertEquals(t.corner * 2, grande.corner, 0.05f); val z = e.plan().tops.single(); assertEquals(listOf(0f, 0f), listOf(z.border, z.corner)); assertEquals(TopMix.NORMAL, z.mix)
        val mal = e.setTop(1) { it.copy(border = 9f, corner = Float.NaN) }.top(1)!!; assertEquals(listOf(VideoTop.THICK, 0f), listOf(mal.border, mal.corner)); val x = n.top(1)!!.copy(x = 0.1f, angle = 9f).fresh(); assertEquals(n.top(1), x)
        // Las dos mitades y la copia lo conservan.
        assertTrue(n.splitTop(1, 2 * S, 8000)!!.tops.all { it.mix == TopMix.SCREEN && it.corner == 0.5f }); assertTrue(n.duplicateTop(1)!!.tops.all { it.border == 0.1f && it.ink == 0xFF102030 })
    }

    /** Los tramos cubren el vídeo sin huecos, y en cada fotograma se piden los que se ven y solo esos. */
    @Test fun losTramos() {
        for (v in listOf(1f, 0.7f, 1.5f)) { val e = solo.speed(0, v).addTop(c, S)!!.addTop(c, 3 * S + 777)!!.addTop(b, 9 * S)!!.speedTop(2, 1.3f)!!; val plan = e.plan()
            for (l in listOf(plan.shots(false), plan.shots)) { var t = 0L; for (s in l) { assertEquals(t, s.start); assertTrue(s.length > 0); t += s.length }; assertEquals(plan.duration, t)
                for (n in 0 until plan.duration / plan.frame) { val x = n * plan.frame; assertEquals(plan.tops.indices.filter { val q = plan.tops[it].part; x >= q.start && x < q.start + q.length }, l.last { it.start <= x }.tops, "$v, $n") } }
            for (q in plan.tops.map { it.part }) { val s = tres.first { it.file == q.file }; assertTrue(q.from >= 0 && q.to <= s.duration && q.length > 0 && q.start % plan.frame == 0L && q.start + q.length <= plan.duration); assertEquals(q.length, q.ramps.sumOf { it.length }) } }
        assertEquals(2, solo.plan().shots(false).size)
    }

    @Test fun suSonidoTambienBajaAlHablar() {
        val voz = VideoAudio("audio-voz.m4a", 3 * S, talk = listOf(VideoTalk(S, 2 * S))); val e = solo.addTop(c, S)!!.sound(voz, 1f, S, voice = true).copy(duck = 0.25f); val q = VideoPlan.of(e, tres, audios = listOf(voz))!!.tops.single().part
        assertEquals(0.25f, q.ramps.minOf { it.b }, 0.001f); assertEquals(1f, q.ramps.last().b); assertTrue(VideoSizes.sounds(VideoPlan.of(solo.dress(0) { it }.addTop(c, S)!!, tres)!!, listOf(a.copy(sound = false), b.copy(sound = false), c)))
    }

    /** Se guarda y se vuelve a leer igual; sin ellos, el archivo no cambia de versión ni los nombra. */
    @Test fun seGuarda() {
        val archivo = File(VideoProjects.dir(p.id), "proyecto.json"); VideoProjects.save(p).getOrThrow(); assertTrue("\"tops\"" !in archivo.readText() && "\"version\":1" in archivo.readText())
        val (l, no) = VideoProjects.take(p.id, VideoProjects.room(p), listOf(video(4.0, 1080, 1920)), 2000); assertNull(no); val q = VideoProjects.lay(p, l.single(), 4 * S, 2000)!!; assertEquals(3, q.sources.size); assertEquals(1, q.edit.tops.size); assertTrue(q.history.undo().current.tops.isEmpty())
        val r = q.copy(history = q.history.push(q.edit.setTop(1) { it.copy(x = 0.2f, angle = 30f, alpha = 0.5f, mix = TopMix.MULTIPLY, border = 0.05f, ink = 0xFFB3261E, corner = 0.3f) })); VideoProjects.save(r).getOrThrow(); assertTrue("\"version\":7" in archivo.readText()); val e = VideoProjects.load(p.id); assertNull(e.problem); assertTrue(!e.cut); assertEquals(r.edit, e.project!!.edit)
        // Ordenar los archivos no se lleva el suyo; una copia lo incluye.
        assertEquals(3, VideoProjects.tidy(r).sources.size); assertTrue(File(VideoProjects.dir(p.id), l.single().file).exists()); val d = VideoProjects.duplicate(r, 3000).getOrThrow(); assertNull(VideoProjects.load(d.id).problem); assertEquals(r.edit.tops, VideoProjects.load(d.id).project!!.edit.tops)
        // Si falta su copia se dice, y se puede quitar o cambiar por otro.
        File(VideoProjects.dir(p.id), l.single().file).delete(); val x = VideoProjects.load(p.id); assertEquals(listOf(l.single().file), x.lost); assertTrue(VideoProjects.canDrop(x, l.single().file)); assertNull(VideoProjects.drop(p.id, l.single().file, 4000)); assertTrue(VideoProjects.load(p.id).let { it.problem == null && it.project!!.edit.tops.isEmpty() && it.project!!.edit.clips.size == 2 })
    }

    /** Lo imposible se arregla o se quita al leer, sin inventar nada. */
    @Test fun loQueNoCuadra() {
        val e = solo.addTop(c, S)!!; val t = e.tops[0]; fun sano(vararg x: VideoTop) = e.copy(tops = x.toList()).sane(tres).tops
        assertEquals(e.tops, sano(t)); assertTrue(sano(t.copy(on = 99)).isEmpty()); assertTrue(sano(t.copy(clip = t.clip.copy(file = "video-z.mov"))).isEmpty()); assertEquals(1, sano(t, t).size); assertEquals(4 * S, sano(t.copy(clip = t.clip.copy(to = 99 * S))).single().clip.to); assertEquals(0.5f, sano(t.copy(x = Float.NaN)).single().x)
        val corto = c.copy(file = "video-d.mov", duration = S); val i = e.instead(c.file, corto).top(1)!!; assertEquals("video-d.mov" to S, i.clip.file to i.clip.length); assertTrue(e.without(c.file).let { it.tops.isEmpty() && it.clips.size == 2 })
        // El único vídeo de abajo no se puede quitar aunque haya otro encima.
        val base = VideoProjects.create(listOf(video(3.0)), "Uno", 5000).first.getOrThrow(); val s = VideoProjects.take(base.id, 1, listOf(video(2.0)), 6000).first.single(); val q = VideoProjects.lay(base, s, 0)!!.let { it.copy(history = VideoHistory(listOf(it.edit))) }; VideoProjects.save(q).getOrThrow(); File(VideoProjects.dir(q.id), base.sources[0].file).delete()
        assertTrue(!VideoProjects.canDrop(VideoProjects.load(q.id), base.sources[0].file))
    }

    /** Se exporta con ellos, y ocupa y se calcula contando con su sonido. */
    @Test fun seExporta() {
        val s = VideoProjects.take(p.id, 1, listOf(video(4.0)), 2000).first.single(); val q = VideoProjects.lay(p, s, S)!!; VideoProjects.save(q).getOrThrow(); val r = VideoExport.render(q, VideoRequest(size = VideoSize.P720), { false }, {}); assertNull(r.error); val plan = f.exportados.last(); assertEquals(1, plan.tops.size); assertTrue(abs(plan.tops[0].part.h - 720 * 0.6f) < 0.1f)
    }

    /** Uno que se juntaría con otros más adelante acaba antes de juntarse. */
    @Test fun elQueLlegaSeAjustaAlHueco() {
        val e = solo.addTop(c, 5 * S)!!.addTop(c, 6 * S)!!; val n = e.addTop(c, 3 * S)!!; assertEquals(3 * S to 6 * S, n.va(3)); assertEquals(2, n.crowd); assertTrue(!e.roomForTop(7 * S) && e.roomForTop(3 * S) && e.roomForTop(12 * S)); assertEquals(mapOf(1 to 0, 2 to 1, 3 to 1), n.topLanes())
    }

    /** Recortar por delante uno que se sale por el final no lo adelanta, y se puede volver atrás. */
    @Test fun recortarElQueSeSaleNoLoMueve() {
        val e = solo.addTop(c, 15 * S)!!; val n = e.trimTop(1, true, 17 * S, c)!!; val t = n.top(1)!!; assertTrue(abs(n.startOf(t) - 15 * S - t.clip.from) <= 8_000, "${n.va(1)} ${t.clip.from}"); assertTrue(n.startOf(t) < 16 * S)
        val r = n.trimTop(1, true, 15 * S, c)!!; assertTrue(abs(r.startOf(r.top(1)!!) - 15 * S) <= 8_000 && r.top(1)!!.clip.from <= 8_000, "${r.va(1)}")
    }

    /** Seguidos, aunque la cuenta de la velocidad los pise por unas partes, no cuentan como juntos. */
    @Test fun seguidosNoEsALaVez() {
        for (v in listOf(0.35f, 0.7f, 1.3f, 1.7f)) { val e = VideoEdit().add(a).speed(0, v).addTop(c, S)!!.addTop(c, S)!!; val fin = e.va(1).second; val n = e.addTop(c, fin); if (fin < e.duration - S) { assertEquals(2, assertNotNull(n, "$v").crowd); assertTrue(e.roomForTop(fin)); assertTrue(n.startOf(n.top(3)!!) >= fin - 8) } }
    }

    /** El dedo puede avisar dos veces antes de que se dibuje: el tamaño no se aplica dos veces. */
    @Test fun elTamanoNoSeAplicaDosVeces() {
        VideoProjects.save(p.copy(sources = p.sources + c, history = p.history.push(p.edit.addTop(c, 0)!!))).getOrThrow(); val d = com.allthis.ios.ui.VideoDesk(VideoProjects.load(p.id).project!!, null); d.raiseNew(); val page = d.sheet; val i = com.allthis.ios.ui.TopFrames.items(d, page).single()
        val big = i.copy(w = i.w * 1.5f, h = i.h * 1.5f); repeat(3) { d.tuneTop { com.allthis.ios.ui.TopFrames.moved(d, it, big, page) } }; assertEquals(0.9f, d.top!!.size, 0.001f); d.settle(); assertEquals(0.9f, g.top(1)!!.size, 0.001f)
        d.tuneTop { com.allthis.ios.ui.TopFrames.moved(d, it, i, page) }; d.settle(); assertEquals(VideoTop.FIRST, g.top(1)!!.size, 0.001f); d.release()
    }

    @Test fun porQueNoSePone() { assertTrue("debajo" in VideoShelf.full(VideoEdit())); assertEquals(VideoShelf.CROWDED, VideoShelf.full(solo)) }

    // --- En la pantalla ---
    private val g get() = VideoProjects.load(p.id).project!!.edit
    private fun en(w: Int = 390, alto: Int = 844, letra: Float = 1f, px: Float = 1f, block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) {
        val store = Store().apply { update { it.copy(themeKey = "sage", animationsOn = false) } }
        setContent { EnHiloInterfaz { AllThisIosApp(store, Screen.VideoProject(p.id)) } }; waitForIdle(); block()
    }
    private fun SkikoComposeUiTest.hay(t: String) = onAllNodesWithTag(t).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.toca(t: String) { onNodeWithTag(t).let { n -> runCatching { n.performScrollTo() }; n.performClick() }; waitForIdle() }
    private fun SkikoComposeUiTest.va(t: Long) { onNodeWithTag("video-linea").performSemanticsAction(SemanticsActions.SetProgress) { it(t.toFloat()) }; waitForIdle() }
    private fun SkikoComposeUiTest.pon(t: String, v: Float) { onNodeWithTag(t).performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(v) }; waitForIdle() }
    private fun SkikoComposeUiTest.dice(t: String) = onNodeWithTag(t).fetchSemanticsNode().config[SemanticsProperties.ContentDescription].joinToString()
    private fun SkikoComposeUiTest.trae(s: Double = 4.0, w: Int = 1080, h: Int = 1920) { VideoPicker.choice = listOf(video(s, w, h)); val n = g.tops.size; toca("encima-anadir"); waitUntil(timeoutMillis = 15_000) { g.tops.size > n && !VideoShelf.state.value.busy }; waitForIdle() }

    @Test fun unoDePrincipioAFin() = en {
        va(4 * S); toca("editor-grupo-encima"); trae(); assertEquals(4 * S to 8 * S, g.va(1)); assertTrue(hay("encima-quitar") && hay("video-pista-encima")); assertTrue("se ve de 4 segundos a 8 segundos" in dice("video-encima-1"), dice("video-encima-1")); assertEquals(1, f.t.planes.last().first.tops.size)
        // Con el dedo sobre la imagen: se ve al momento, es un solo paso y no se prepara otra vez.
        val planes = f.t.planes.size; val antes = g.top(1)!!; onNodeWithTag("video-capas-lienzo").performTouchInput { down(center); repeat(6) { moveBy(Offset(10f, 0f)) }; up() }; waitForIdle(); val t = g.top(1)!!; assertTrue(t.x > antes.x + 0.08f && abs(t.y - 0.5f) < 0.001f, "$t"); assertEquals(planes, f.t.planes.size); assertTrue(f.t.aspectos.isNotEmpty()); assertEquals(t.x, f.t.aspectos.last().tops.single().part.let { (it.x + it.w / 2) / f.t.aspectos.last().width }, 0.001f)
        toca("editor-deshacer"); assertEquals(antes, g.top(1)); toca("editor-rehacer"); assertEquals(t, g.top(1))
        // Con dos dedos, el tamaño.
        onNodeWithTag("video-capas-lienzo").performTouchInput { val m = Offset(width * t.x, height / 2f); down(0, m - Offset(20f, 0f)); down(1, m + Offset(20f, 0f)); repeat(5) { updatePointerBy(0, Offset(-4f, 0f)); updatePointerBy(1, Offset(4f, 0f)); move() }; up(0); up(1) }; waitForIdle(); assertTrue(g.top(1)!!.size > t.size * 1.3f, "${g.top(1)}")
        // Cada mando cambia lo suyo.
        toca("encima-tamano"); pon("encima-tamano-valor", 0.5f); pon("encima-opacidad", 0.4f); pon("encima-giro", 30f); pon("encima-x", 0.25f); pon("encima-y", 0.75f); toca("encima-espejo"); g.top(1)!!.let { assertEquals(listOf(0.5f, 0.4f, 30f, 0.25f, 0.75f), listOf(it.size, it.alpha, it.angle, it.x, it.y)); assertTrue(it.clip.flip) }
        toca("encima-llenar"); f.t.aspectos.last().let { q -> val r = q.tops.single().part; assertTrue(r.w >= q.width - 1 && r.h >= q.height - 1, "$r") }; toca("encima-restablecer"); assertEquals(VideoTop.FIRST, g.top(1)!!.size); assertTrue(g.top(1)!!.clip.flip); toca("encima-girar"); assertEquals(3, g.top(1)!!.clip.turns); toca("editor-listo")
        toca("encima-velocidad"); toca("encima-velocidad-200"); assertEquals(4 * S to 6 * S, g.va(1)); toca("editor-listo"); toca("encima-sonido"); pon("encima-volumen", 0.3f); assertEquals(0.3f, g.top(1)!!.clip.volume); toca("encima-silenciar"); assertEquals(0f, g.top(1)!!.clip.volume); toca("editor-listo")
        toca("encima-tiempo"); pon("encima-aparece", 2f * S); assertEquals(2 * S to 4 * S, g.va(1)); pon("encima-principio", 1f * S); assertEquals(5 * S / 2 to 4 * S, g.va(1)); pon("encima-final", 3f * S); assertEquals(5 * S / 2 to 7 * S / 2, g.va(1)); va(6 * S); toca("encima-marca"); assertEquals(6 * S to 7 * S, g.va(1)); toca("editor-listo")
        va(6 * S + S / 2); toca("encima-dividir"); assertEquals(2, g.tops.size); toca("encima-quitar"); assertEquals(listOf(1), g.tops.map { it.id }); toca("editor-deshacer"); assertEquals(2, g.tops.size)
    }

    @Test fun suMarcoYSuMezcla() = en {
        va(S); toca("editor-grupo-encima"); trae(); toca("encima-marco"); assertTrue(!hay("encima-color-nombre")); val planes = f.t.planes.size; pon("encima-grosor", 0.05f); pon("encima-esquinas", 0.4f); onNodeWithTag("encima-color-otro").performScrollTo(); waitForIdle(); toca("encima-color-negro"); g.top(1)!!.let { assertEquals(listOf(0.05f, 0.4f), listOf(it.border, it.corner)); assertTrue(it.ink != 0xFFFFFFFF, "${it.ink}") }
        toca("editor-listo"); toca("encima-mezcla"); assertTrue(hay("encima-mezcla-que")); for (m in TopMix.entries.drop(1)) { toca("encima-mezcla-${m.name.lowercase()}"); assertEquals(m, g.top(1)!!.mix); assertEquals(m, f.t.aspectos.last().tops.single().mix) }; pon("encima-mezcla-opacidad", 0.5f); assertEquals(0.5f, g.top(1)!!.alpha); assertEquals(planes, f.t.planes.size); toca("editor-listo")
        // Restablecer el sitio no se lleva el marco ni la mezcla.
        toca("encima-tamano"); toca("encima-restablecer"); g.top(1)!!.let { assertEquals(1f, it.alpha); assertEquals(0.05f, it.border); assertEquals(TopMix.DIFFERENCE, it.mix) }; toca("editor-listo"); toca("editor-deshacer"); assertEquals(0.5f, g.top(1)!!.alpha)
    }

    /** El color es el suyo, y no cambia el del trozo de abajo; comparar lo quita de los dos. */
    @Test fun suColor() = en {
        va(S); toca("editor-grupo-encima"); trae(); toca("encima-filtros"); assertTrue(!hay("video-color-todos")); toca("editor-filtro-vivo"); pon("editor-intensidad", 0.5f); assertTrue(g.top(1)!!.clip.color!!.let { it.filter == "vivo" && it.amount < 1f }); assertTrue(g.clips.all { it.color == null }); toca("video-color-comparar"); assertNull(f.t.aspectos.last().tops.single().part.color); toca("editor-listo"); assertTrue(hay("encima-quitar"), "vuelve a sus herramientas")
    }

    /** Se elige tocándolo en la imagen o en su barra; un texto encima sigue siendo lo primero que se toca. */
    @Test fun elegirConElDedo() = en {
        va(4 * S); toca("editor-grupo-encima"); trae(); toca("editor-atras"); assertTrue(!hay("encima-quitar")); onNodeWithTag("video-capas-lienzo").performTouchInput { click(center) }; waitForIdle(); assertTrue(hay("encima-quitar"))
        onNodeWithTag("video-capas-lienzo").performTouchInput { click(Offset(12f, 12f)) }; waitForIdle(); assertTrue(!hay("encima-quitar")); va(9 * S); toca("video-encima-1"); assertTrue(hay("encima-quitar") && "4 segundos" in dice("video-encima-1")); assertTrue(hay("video-capas-lienzo"))
        toca("editor-atras"); toca("editor-grupo-texto"); onNodeWithTag("diseno-escribir").performTextInput("Hola"); toca("diseno-escribir-ok"); assertTrue(hay("diseno-quitar") && !hay("encima-quitar")); toca("editor-atras"); if (hay("editor-atras")) toca("editor-atras"); onNodeWithTag("video-capas-lienzo").performTouchInput { click(center) }; waitForIdle(); assertTrue(hay("diseno-quitar") && !hay("encima-quitar"))
        // Arrastrar el vídeo con el texto elegido no mueve el texto.
        val texto = g.layers; onNodeWithTag("video-capas-lienzo").performTouchInput { down(Offset(centerX, centerY - 50f)); repeat(6) { moveBy(Offset(6f, 0f)) }; up() }; waitForIdle(); assertEquals(texto, g.layers); assertTrue(g.top(1)!!.x > 0.5f, "${g.top(1)}"); assertTrue(hay("encima-quitar"))
        // Al quitar el trozo de abajo se van los dos, y se dice.
        toca("editor-atras"); toca("editor-grupo-montaje"); toca("video-quitar"); assertTrue(g.tops.isEmpty() && g.layers == null); assertTrue(hay("video-capas-idas")); toca("editor-deshacer"); assertEquals(1, g.tops.size)
    }

    /** Donde ya hay dos no se trae otro, y lo que juntaría tres no se hace y se dice. */
    @Test fun dosALaVezComoMucho() = en {
        va(S); toca("editor-grupo-encima"); trae(); trae(); assertEquals(2, g.crowd); VideoPicker.choice = listOf(video(2.0)); toca("encima-anadir"); assertTrue(hay("video-aviso-cerrar")); assertEquals(2, g.tops.size); toca("video-aviso-cerrar")
        va(8 * S); trae(); toca("encima-tiempo"); pon("encima-aparece", 2f * S); assertTrue(hay("encima-no-cabe")); assertEquals(8 * S to 12 * S, g.va(3)); pon("encima-aparece", 7f * S); assertTrue(!hay("encima-no-cabe")); assertEquals(7 * S to 11 * S, g.va(3)); assertEquals(3, File(VideoProjects.dir(p.id)).listFiles()!!.count { it.name.startsWith("video-") } - 2)
    }

    /** Lo que llega con un panel abierto se pone sin quitar el que se está cambiando. */
    @Test fun llegaConUnPanelAbierto() = try { en {
        va(S); toca("editor-grupo-encima"); trae(); VideoPicker.hold = true; VideoPicker.choice = listOf(video(3.0)); toca("encima-anadir"); toca("encima-tamano"); pon("encima-tamano-valor", 0.8f)
        VideoPicker.deliver(); waitUntil(timeoutMillis = 15_000) { g.tops.size == 2 && !VideoShelf.state.value.busy }; waitForIdle(); pon("encima-tamano-valor", 0.4f); assertEquals(listOf(0.4f, VideoTop.FIRST), g.tops.map { it.size })
    } } finally { VideoPicker.hold = false }

    /** Llega mientras se escribe un texto: el dedo mueve el texto, no el vídeo de detrás. */
    @Test fun llegaEscribiendo() = try { en {
        va(S); toca("editor-grupo-encima"); trae(); VideoPicker.hold = true; VideoPicker.choice = listOf(video(3.0)); toca("encima-anadir"); toca("editor-atras"); toca("editor-grupo-texto"); onNodeWithTag("diseno-escribir").performTextInput("Hola")
        VideoPicker.deliver(); waitUntil(timeoutMillis = 15_000) { g.tops.size == 2 && !VideoShelf.state.value.busy }; waitForIdle(); toca("diseno-escribir-ok"); assertTrue(hay("diseno-quitar") && !hay("encima-quitar"))
        val tops = g.tops; val x = g.layers!!.page.items.single().x; onNodeWithTag("video-capas-lienzo").performTouchInput { down(center); repeat(6) { moveBy(Offset(10f, 0f)) }; up() }; waitForIdle(); assertEquals(tops, g.tops); assertTrue(g.layers!!.page.items.single().x > x)
    } } finally { VideoPicker.hold = false }

    /** Su barra se levanta con el dedo; si ahí no cabe, se dice sin abrir nada, y deja de decirse al hacer otra cosa. */
    @Test fun moverSuBarra() = en {
        va(S); toca("editor-grupo-encima"); trae(); trae(); va(8 * S); trae(); assertEquals(8 * S to 12 * S, g.va(3)); val fila = onNodeWithTag("video-encima-3")
        fila.performTouchInput { down(Offset(width * 0.4f, height / 2f)); advanceEventTime(900); repeat(5) { moveBy(Offset(10f, 0f)) }; up() }; waitForIdle(); assertTrue(g.va(3).first > 8 * S, "${g.va(3)}"); assertTrue(!hay("encima-no-cabe")); toca("editor-deshacer"); assertEquals(8 * S to 12 * S, g.va(3))
        fila.performTouchInput { down(Offset(width * 0.7f, height / 2f)); advanceEventTime(900); repeat(29) { moveBy(Offset(-10f, 0f)) }; up() }; waitForIdle(); assertTrue(hay("encima-no-cabe"), "${g.va(3)}"); assertTrue(g.crowd <= 2); toca("editor-deshacer"); assertTrue(!hay("encima-no-cabe"))
        if (g.va(3).first != 8 * S) toca("editor-rehacer"); val sitio = g.va(3); va(sitio.first); toca("video-encima-3")
        toca("encima-tiempo"); pon("encima-aparece", 2f * S); assertTrue(hay("encima-no-cabe")); toca("editor-listo"); assertTrue(!hay("encima-no-cabe")); assertEquals(sitio, g.va(3))
    }

    /** Al cambiar los trozos de abajo pueden juntarse más de dos: no se quita ninguno, pero se avisa. */
    @Test fun avisaSiSeJuntan() { val s = p.sources[1]
        val e = p.edit.addTop(s, 0)!!.addTop(s, S)!!.let { it.copy(tops = it.tops + VideoTop(VideoClip(3, s.file, 0, s.duration), it.clips[0].id, 2 * S)) }; assertEquals(3, e.crowd); VideoProjects.save(p.copy(history = p.history.push(e))).getOrThrow()
        en { assertTrue(hay("encima-juntos")); toca("editor-grupo-encima"); va(7 * S); toca("video-encima-3"); toca("encima-quitar"); assertEquals(2, g.tops.size); assertTrue(!hay("encima-juntos")) } }

    /** Duplicar, y cambiar cuál va delante, desde la pantalla. */
    @Test fun duplicarYOrden() = en {
        va(S); toca("editor-grupo-encima"); trae(2.0); toca("encima-duplicar"); assertEquals(3 * S to 5 * S, g.va(2)); toca("encima-detras"); assertEquals(listOf(2, 1), g.tops.map { it.id }); toca("encima-delante"); assertEquals(listOf(1, 2), g.tops.map { it.id }); toca("editor-deshacer"); toca("editor-deshacer"); toca("editor-deshacer"); assertEquals(1, g.tops.size); toca("editor-deshacer"); assertTrue(g.tops.isEmpty()); toca("editor-rehacer"); assertEquals(1, g.tops.size)
    }

    /** Lo que llega con el editor cerrado se pone igual. */
    @Test fun llegaConElEditorCerrado() { VideoPicker.choice = listOf(video(2.0)); VideoPicker.hold = true; try { en { va(3 * S); toca("editor-grupo-encima"); toca("encima-anadir") }; VideoPicker.deliver(); val fin = System.currentTimeMillis() + 10_000; while (g.tops.isEmpty() && System.currentTimeMillis() < fin) Thread.sleep(50); assertEquals(3 * S to 5 * S, g.va(1)) } finally { VideoPicker.hold = false } }

    @Test fun sinCompositorNoSeOfrece() { VideoEngine.painter = false; try { en { assertTrue(!hay("editor-grupo-encima")) } } finally { VideoEngine.painter = true } }

    /** Todo cabe y se lee, también con letra grande. */
    @Test fun capturas() {
        for ((n, w, h, l) in listOf(listOf("encima_320", 320, 568, 1f), listOf("encima_320_200", 320, 568, 2f), listOf("encima_430", 430, 932, 1f), listOf("encima_430_200", 430, 932, 2f))) { VideoProjects.save(p).getOrThrow(); en(w as Int, h as Int, l as Float, 2f) {
            fun foto(t: String) { waitForIdle(); if (System.getenv("SIN_CAPTURAS") == null) File(out, "${n}_$t.png").writeBytes(Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
            va(2 * S); toca("editor-grupo-encima"); foto("fila"); trae(); foto("elegido"); toca("encima-tamano"); foto("tamano"); toca("editor-listo"); toca("encima-marco"); pon("encima-grosor", 0.06f); pon("encima-esquinas", 0.4f); foto("marco"); toca("editor-listo"); toca("encima-mezcla"); toca("encima-mezcla-multiply"); foto("mezcla"); toca("editor-listo"); toca("encima-tiempo"); foto("tiempo"); toca("editor-listo"); toca("encima-filtros"); foto("filtros"); toca("editor-listo"); va(3 * S); trae(3.0, 1920, 1080); foto("dos"); toca("editor-atras"); foto("todo"); assertTrue(hay("video-pista-encima"))
        } }
    }
}
