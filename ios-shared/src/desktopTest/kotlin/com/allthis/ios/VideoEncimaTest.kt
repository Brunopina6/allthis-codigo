package com.allthis.ios

import com.allthis.ios.VideoFicticio.Companion.S
import com.allthis.ios.data.*
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Bloque 4g: vídeos encima del vídeo. Aquí, las cuentas y el guardado; que iOS los pinte y suenen lo prueba el iPhone simulado (VideoCases.kt). */
class VideoEncimaTest {
    private val f = VideoFicticio(); private lateinit var p: VideoProject
    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-video-encima").toFile().path); VideoEngine.fake = f
        p = VideoProjects.create(listOf(video(10.0), video(6.0)), "Ficticio", 1000).first.getOrThrow()
    }
    @After fun luego() { VideoEngine.fake = null }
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
        val r = q.copy(history = q.history.push(q.edit.setTop(1) { it.copy(x = 0.2f, angle = 30f, alpha = 0.5f) })); VideoProjects.save(r).getOrThrow(); assertTrue("\"version\":7" in archivo.readText()); val e = VideoProjects.load(p.id); assertNull(e.problem); assertTrue(!e.cut); assertEquals(r.edit, e.project!!.edit)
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
}
