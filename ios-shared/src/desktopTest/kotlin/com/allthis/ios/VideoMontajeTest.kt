package com.allthis.ios

import com.allthis.ios.VideoFicticio.Companion.S
import com.allthis.ios.VideoFicticio.Companion.archivo
import com.allthis.ios.VideoFicticio.Companion.roto
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.PhotoExport
import com.allthis.ios.data.VideoClip
import com.allthis.ios.data.VideoEdit
import com.allthis.ios.data.VideoEngine
import com.allthis.ios.data.VideoExport
import com.allthis.ios.data.VideoHistory
import com.allthis.ios.data.VideoPlan
import com.allthis.ios.data.VideoProject
import com.allthis.ios.data.VideoProjects
import com.allthis.ios.data.VideoSource
import com.allthis.ios.data.VideoStrip
import com.allthis.ios.data.VideoThumbs
import com.allthis.ios.data.VideoTime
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

/** Bloque 3a, editor de vídeo: las cuentas del montaje, los proyectos y lo que se pide al motor. El motor es ficticio. */
class VideoMontajeTest {
    private val f = VideoFicticio()
    private val a = VideoSource("video-a.mov", 1920, 1080, 10 * S, 30f); private val b = VideoSource("video-b.mov", 1080, 1920, 6 * S, 25f)
    private val dos = VideoEdit().add(a).add(b)
    private fun marco(x: String) = if (x == a.file) a.frame else b.frame

    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-video").toFile().path); VideoEngine.fake = f }
    @After fun luego() { VideoEngine.fake = null }

    @Test fun elTiempoSeCuentaPorFotogramas() {
        for ((fps, t) in listOf(23.976f to 10_010L, 24f to 10_000L, 25f to 9_600L, 29.97f to 8_008L, 30f to 8_000L, 50f to 4_800L, 59.94f to 4_004L, 60f to 4_000L, 119.88f to 2_002L, 120f to 2_000L, 240f to 1_000L, 15f to 16_000L)) assertEquals(t, VideoTime.frame(fps), "$fps")
        for (x in listOf(0f, -3f, Float.NaN, 5000f)) assertNull(VideoTime.frame(x)); assertEquals(8_000, a.copy(fps = 0f).frame)
        assertEquals(listOf("0:00,0", "0:09,9", "1:05,3", "1:02:05,3", "0:00,0"), listOf(0, 10 * S - 1, 65 * S + S / 3, 3725 * S + S / 3, -5).map(VideoTime::text))
        assertEquals(listOf("0 segundos", "1 segundo", "5,3 segundos", "1 minuto", "2 minutos y 1 segundo"), listOf(0, S, 5 * S + S * 3 / 10, 60 * S, 121 * S).map(VideoTime::spoken))
    }

    @Test fun trozosUnoDetrasDeOtro() {
        assertEquals(16 * S, dos.duration); assertEquals(listOf(0 to 0L, 0 to 10 * S - 1, 1 to 0L, 1 to 6 * S), listOf(dos.at(0), dos.at(10 * S - 1), dos.at(10 * S), dos.at(99 * S))); assertNull(VideoEdit().at(0)); assertEquals(0 to 0L, dos.at(-4))
        assertEquals(listOf(a.file, a.file, b.file), dos.add(a, 0).clips.map { it.file }); assertEquals(b.file, dos.add(b, -1).clips[0].file); assertEquals(3, dos.add(a, 0).clips.map { it.id }.toSet().size)
        assertEquals(listOf(2, 1), dos.move(0, 1).clips.map { it.id }); for ((i, t) in listOf(0 to 0, 0 to 2, -1 to 0, 5 to 0)) assertEquals(dos, dos.move(i, t)); assertEquals(listOf(2), dos.remove(0).clips.map { it.id }); assertEquals(dos, dos.remove(7))
        dos.duplicate(0).clips.let { assertEquals(listOf(1, 3, 2), it.map { c -> c.id }); assertEquals(it[0].copy(id = 3), it[1]) }
        val lleno = VideoEdit(List(VideoEdit.LIMIT) { VideoClip(it + 1, a.file, 0, S) }); assertEquals(lleno, lleno.add(a)); assertEquals(lleno, lleno.duplicate(0)); assertNull(lleno.split(S / 2, ::marco)); assertEquals(dos, dos.add(a.copy(duration = 100)))
    }

    @Test fun dividirNoPierdeNiRepiteNada() {
        val t = 3 * S + 3_333; val e = dos.split(t, ::marco)!!; assertEquals(listOf(0L to 3 * S, 3 * S to 10 * S), e.clips.take(2).map { it.from to it.to }, "en el principio del fotograma"); assertEquals(dos.duration, e.duration); assertEquals(3, e.clips.map { it.id }.toSet().size)
        for (x in listOf(0L, 5_000L, 10 * S, 10 * S - 15_000, 16 * S)) assertNull(dos.split(x, ::marco), "$x"); assertNotNull(dos.split(VideoClip.LEAST, ::marco)); assertNull(dos.split(VideoClip.LEAST - 1, ::marco)); assertNull(VideoEdit().split(0, ::marco))
        val r = Random(7); var x = dos; repeat(300) { x = x.split(r.nextLong(x.duration), ::marco) ?: x }; assertEquals(dos.duration, x.duration); assertTrue(x.clips.all { it.length >= VideoClip.LEAST }); assertTrue(x.clips.zipWithNext().all { (p, q) -> p.file != q.file || p.to == q.from })
    }

    @Test fun recortarSeQuedaDentroDelArchivo() {
        fun de(e: VideoEdit) = e.clips[0].let { it.from to it.to }
        assertEquals(2 * S to 10 * S, de(dos.trim(0, 2 * S + 3_000, 10 * S, a))); assertEquals(0L to 7 * S, de(dos.trim(0, 0, 7 * S - 3_000, a))); assertEquals(0L to 10 * S, de(dos.trim(0, -5 * S, 10 * S, a))); assertEquals(0L to 10 * S, de(dos.trim(0, 0, 99 * S, a)))
        assertEquals(10 * S - VideoClip.LEAST to 10 * S, de(dos.trim(0, 99 * S, 10 * S, a))); assertEquals(0L to VideoClip.LEAST, de(dos.trim(0, 0, -1, a))); assertEquals(dos, dos.trim(9, 0, S, a))
        // El último fotograma puede ir más corto: el final del archivo es el final.
        val raro = a.copy(duration = 10 * S - 6_000); val e = VideoEdit().add(raro); assertEquals(raro.duration, e.trim(0, 0, 5 * S, raro).trim(0, 0, raro.duration, raro).clips[0].to)
        // Uno que ya es lo mínimo no se puede acortar, ni se rompe.
        val corto = a.copy(duration = VideoClip.LEAST); VideoEdit().add(corto).let { assertEquals(it, it.trim(0, S, corto.duration, corto)); assertEquals(it, it.trim(0, 0, 0, corto)) }
    }

    @Test fun velocidadYVolumenDentroDeLoPosible() {
        val v = dos.speed(0, 2f); assertEquals(5 * S, v.clips[0].length); assertEquals(4 * S, v.clips[0].source(2 * S)); assertEquals(listOf(4f, 0.25f), listOf(99f, 0f).map { dos.speed(0, it).clips[0].speed }); assertEquals(dos, dos.speed(0, Float.NaN)); assertEquals(listOf(1f, 0f, 1f), listOf(9f, -1f, Float.NaN).map { v -> dos.dress(0) { it.copy(volume = v) }.clips[0].volume })
        val s = v.split(2 * S, ::marco)!!; assertEquals(4 * S, s.clips[1].from); assertEquals(v.duration, s.duration); assertTrue(v.trim(0, 0, 0, a).clips[0].length >= VideoClip.LEAST)
        VideoEdit(listOf(VideoClip(1, a.file, 0, VideoClip.LEAST * 2))).speed(0, 4f).clips[0].let { assertTrue(it.length >= VideoClip.LEAST) }
    }

    @Test fun historial() {
        var h = VideoHistory(listOf(dos)); assertTrue(!h.canUndo && !h.canRedo); assertEquals(h, h.push(dos)); h = h.push(dos.remove(0)).push(VideoEdit()); assertEquals(setOf(a.file, b.file), h.files); assertEquals(dos, h.undo().undo().undo().current); assertEquals(VideoEdit(), h.undo().redo().redo().current)
        assertTrue(!h.undo().push(dos.duplicate(0)).canRedo); repeat(150) { h = h.push(VideoEdit(listOf(VideoClip(1, a.file, 0, S + it)))) }; assertEquals(VideoHistory.MAX, h.states.size); assertEquals(S + 149, h.current.duration)
    }

    @Test fun loImposibleSeArreglaAlLeer() {
        val e = VideoEdit(listOf(VideoClip(1, a.file, -5, 99 * S, Float.NaN, Float.NaN), VideoClip(1, b.file, 5 * S, S), VideoClip(0, b.file, 0, S, 50f, 9f), VideoClip(4, "video-z.mov", 0, S))).sane(listOf(a, b))
        assertEquals(listOf(a.file, b.file), e.clips.map { it.file }); assertEquals(VideoClip(1, a.file, 0, 10 * S), e.clips[0]); assertEquals(4f to 1f, e.clips[1].let { it.speed to it.volume }); assertEquals(2, e.clips.map { it.id }.toSet().size); assertTrue(e.clips.all { it.id > 0 })
        VideoEdit(List(3) { VideoClip(1, b.file, 0, S) }).sane(listOf(b)).let { assertEquals(3, it.clips.map { c -> c.id }.toSet().size, "cada trozo, su número") }
        assertEquals(VideoHistory(), VideoHistory(emptyList(), 3).sane(listOf(a))); assertEquals(0, VideoHistory(listOf(dos), 9).sane(listOf(a, b)).at); assertEquals(dos, dos.sane(listOf(a, b)))
    }

    /** Ver y exportar salen del mismo plan. */
    @Test fun elPlanColocaCadaTrozo() {
        val e = dos.trim(1, S, 6 * S, b); val p = VideoPlan.of(e, listOf(a, b))!!; assertEquals(listOf(1920, 1080), listOf(p.width, p.height)); assertEquals(8_000, p.frame, "los del que más tiene"); assertEquals(e.duration, p.duration)
        assertEquals(VideoPlan.Part(a.file, 0, 10 * S, 0, 10 * S, 0f, 0f, 1920f, 1080f, 1f), p.parts[0]); p.parts[1].let { assertEquals(10 * S, it.start); assertEquals(S to 6 * S, it.from to it.to); assertEquals(1080f, it.h, 0.01f); assertEquals(607.5f, it.w, 0.01f); assertEquals(656.25f, it.x, 0.01f); assertEquals(0f, it.y, 0.01f) }
        // Más pequeño: todo en proporción y con medidas pares.
        val q = VideoPlan.of(e, listOf(a, b), 1280)!!; assertEquals(1280 to 720, q.width to q.height); assertEquals(p.parts[1].x / 1.5f, q.parts[1].x, 1.5f); for (s in listOf(a.copy(width = 1919, height = 1081), a.copy(width = 853, height = 481), b)) for (lado in listOf(3840, 1920, 1280, 777)) VideoPlan.of(VideoEdit().add(s), listOf(s), lado)!!.let { assertTrue(it.width % 2 == 0 && it.height % 2 == 0 && maxOf(it.width, it.height) <= maxOf(lado + 1, 2)); assertEquals(listOf(0f, 0f, it.width.toFloat(), it.height.toFloat()), it.parts[0].let { k -> listOf(k.x, k.y, k.w, k.h) }, "sin rayas") }
        assertEquals(1920 to 1080, VideoPlan.of(dos, listOf(a, b), 3840)!!.let { it.width to it.height }, "no se agranda"); assertEquals(3840 to 2160, VideoPlan.of(VideoEdit().add(a), listOf(a.copy(width = 7680, height = 4320)))!!.let { it.width to it.height })
        assertEquals(4_000, VideoPlan.of(VideoEdit().add(a), listOf(a.copy(fps = 240f)))!!.frame, "hasta 60"); assertNull(VideoPlan.of(VideoEdit(), listOf(a))); assertNull(VideoPlan.of(dos, emptyList()))
    }

    @Test fun laLineaDeTiempo() {
        val s = VideoStrip(dos, 4 * S, 400f, 50f / S); assertEquals(listOf(200f, 0f, 400f), listOf(4 * S, 0, 8 * S).map(s::x)); assertEquals(6 * S, s.time(300f)); assertEquals(500f to 800f, s.span(1))
        val c = s.cells(0f, 400f) { 80f }; assertEquals(listOf(0f, 80f, 160f, 240f, 320f), c.map { it.x }); assertTrue(c.all { it.clip == 0 && it.t in 0 until 10 * S }); assertEquals(c.map { it.t }.sorted(), c.map { it.t }); assertEquals(5, c.map { it.t }.toSet().size)
        val cerca = s.copy(at = 10 * S).cells(0f, 400f) { 80f }; assertEquals(setOf(0, 1), cerca.map { it.clip }.toSet()); for (q in cerca) { val (x, y) = s.copy(at = 10 * S).span(q.clip); assertTrue(q.x < y && q.x + q.w > x) }
        // Al recortar por delante, cada imagen sigue sobre su momento.
        val r = VideoStrip(dos.trim(0, 2 * S, 10 * S, a), 2 * S, 400f, 50f / S); assertEquals(c.filter { it.x >= 100f }.map { it.x to it.t }, r.cells(100f, 400f) { 80f }.filter { it.x >= 100f }.map { it.x to it.t })
        assertEquals(listOf(S / 4, S / 4, S, 2 * S), listOf(1.0, S * 0.4, S * 1.9, S * 2.0).map(VideoStrip::step)); assertEquals(listOf(S / 2, 5 * S, 3600 * S), listOf(1.0, S * 3.0, S * 3000.0).map(VideoStrip::tick)); assertTrue(VideoStrip.tick(1e12) > 0)
        // A cualquier ampliación, los tiempos pedidos existen.
        val z = VideoEdit(listOf(VideoClip(1, a.file, 9 * S, 10 * S), VideoClip(2, a.file, 0, S, 4f))); for (k in listOf(2f, 48f, 480f, 1440f)) for (t in 0..5) VideoStrip(z, z.duration * t / 5, 400f, k / S).cells(-100f, 500f) { 90f }.let { l -> assertTrue(l.isNotEmpty()); assertTrue(l.all { it.t in 0 until 10 * S }, "$k $t") }
    }

    @Test fun miniaturasConTope() {
        val m = VideoThumbs<Int>(3); for (i in 0..5) m.put("a", i * S, i, setOf("a" to 0L)); assertEquals(3, m.size); assertTrue(m.has("a", 0), "la que se ve no se quita"); assertEquals(5, m.near("a", 5 * S)); assertEquals(0, m.near("a", S)); assertNull(m.near("b", 0)); assertTrue(!m.has("a", S))
    }

    private fun crea(vararg p: String) = VideoProjects.create(p.toList(), "Ficticio", 1000)
    private fun hay(p: VideoProject) = File(VideoProjects.dir(p.id)).listFiles().orEmpty().map { it.name }.toSet()

    @Test fun losProyectosGuardanCopias() {
        val x = archivo(3.0); val (r, nota) = crea(x, archivo(5.0, 1080, 1920, ext = "MP4")); val p = r.getOrThrow(); assertNull(nota); assertEquals(listOf(3 * S, 5 * S), p.edit.clips.map { it.length }); assertTrue(!File(x).exists(), "se ha movido, no ocupa dos veces"); assertEquals(p.sources.map { it.file }.toSet() + "proyecto.json", hay(p)); assertTrue(p.sources[1].file.endsWith(".mp4"))
        assertTrue(!p.history.canUndo); assertEquals(p, VideoProjects.load(p.id).project); assertEquals(listOf(p.id), VideoProjects.list().map { it.id }); assertTrue(VideoProjects.bytes(p.id) > 50)
        val (q, n) = crea(roto(), archivo(3.0), archivo(0.05)); assertEquals(1, q.getOrThrow().sources.size); assertTrue(n!!.startsWith("2 no se han podido traer. Este iPhone"), n)
        val (z, m) = crea(roto()); assertTrue(z.isFailure); assertEquals("Este iPhone no puede leer ese vídeo.", m); assertEquals(2, VideoProjects.list().size, "de lo que falla no queda carpeta"); assertTrue(crea().first.isFailure)
        assertTrue(VideoProjects.delete(p.id)); assertEquals(1, VideoProjects.list().size); assertTrue(!VideoProjects.delete("../x")); assertTrue(VideoProjects.save(p).isFailure, "guardar no lo resucita"); assertTrue(!File(VideoProjects.dir(p.id), "proyecto.json").exists())
    }

    /** Si al final no se deja guardar, no queda una carpeta con copias que nadie vería. */
    @Test fun crearSinPoderGuardarNoDejaRestos() {
        var n = 0; f.alLeer = { if (++n == 2) File(File(VideoProjects.root()).listFiles()!!.single(), "proyecto.json/x").mkdirs() }
        val (r, _) = crea(archivo(3.0), archivo(4.0)); f.alLeer = {}; assertEquals(2, n); assertTrue(r.isFailure); assertTrue(File(VideoProjects.root()).walk().none { it.isFile && it.name.startsWith("video-") })
    }

    @Test fun traerMasYQuitarLoQueSobra() {
        val p = crea(archivo(3.0), archivo(4.0)).first.getOrThrow(); val (n, no) = VideoProjects.take(p.id, VideoProjects.room(p), listOf(archivo(2.0), archivo(1.0))); assertNull(no); var q = VideoProjects.place(p, n, 0); VideoProjects.save(q).getOrThrow(); assertEquals(listOf(3 * S, 2 * S, S, 4 * S), q.edit.clips.map { it.length }); assertTrue(q.history.canUndo)
        // Aún se puede volver: no se quita nada.
        assertEquals(q, VideoProjects.tidy(q)); assertEquals(5, hay(q).size)
        // Deshecho y con otro paso encima, a los dos últimos ya no se llega.
        q = q.copy(history = q.history.undo().push(p.edit.remove(0))); VideoProjects.save(q).getOrThrow(); File(VideoProjects.dir(p.id), "otro.txt").writeText("x"); val r = VideoProjects.tidy(q); assertEquals(p.sources, r.sources); assertEquals(p.sources.map { it.file }.toSet() + "proyecto.json" + "otro.txt", hay(p)); assertEquals(r, VideoProjects.load(p.id).project)
        val (l, por) = VideoProjects.take(p.id, 1, listOf(archivo(1.0), archivo(1.0))); assertEquals(1, l.size); assertTrue("caben" in por!!); VideoProjects.discard(p.id, l); assertEquals(4, hay(p).size); assertTrue(VideoProjects.take("../x", 5, listOf(archivo(1.0))).first.isEmpty())
        assertEquals(0, VideoProjects.room(p.copy(sources = List(60) { a }))); assertEquals(VideoEdit.LIMIT - 199, VideoProjects.room(p.copy(history = VideoHistory(listOf(VideoEdit(List(199) { VideoClip(it + 1, a.file, 0, S) }))))))
    }

    @Test fun loDanadoSeDiceYNoSeToca() {
        val p = crea(archivo(3.0), archivo(4.0)).first.getOrThrow(); val j = File(VideoProjects.dir(p.id), "proyecto.json"); val bien = j.readText()
        for ((t, dice) in listOf("{" to "dañado", bien.replace("\"version\":1", "\"version\":99") to "más nueva", bien.replace("\"version\":1", "\"version\":99").replace(p.sources[0].file, "otra-cosa.bin") to "más nueva", bien.replace(p.id, "v9-9") to "no coincide", bien.replace(p.sources[0].file, "../../x.mov") to "dañado", bien.replace("\"width\":1920", "\"width\":0") to "dañado")) { j.writeText(t); VideoProjects.load(p.id).let { assertTrue(dice in it.problem.orEmpty(), "$dice: ${it.problem}"); assertNull(it.project) }; assertEquals(t, j.readText()) }
        j.writeText(bien); File(VideoProjects.dir(p.id), p.sources[0].file).delete(); assertEquals("Falta la copia de un vídeo", VideoProjects.load(p.id).problem)
        // Si ese vídeo ya no lo usa ningún paso, no estorba.
        j.writeText(bien); VideoProjects.save(p.copy(history = VideoHistory(listOf(p.edit.remove(0))))).getOrThrow(); assertNull(VideoProjects.load(p.id).problem); j.delete(); assertTrue("No se puede leer" in VideoProjects.load(p.id).problem!!)
    }

    @Test fun loQueNoSeGuardaSigueEnMemoria() {
        val p = crea(archivo(3.0)).first.getOrThrow(); val j = File(VideoProjects.dir(p.id), "proyecto.json"); val q = p.copy(history = p.history.push(p.edit.duplicate(0)))
        j.delete(); File(j, "x").mkdirs(); assertTrue(VideoProjects.save(q).isFailure); VideoProjects.keepUnsaved(q); VideoProjects.open(p.id).let { (e, err) -> assertEquals(q, e.project); assertNotNull(err) }
        j.deleteRecursively(); VideoProjects.open(p.id).let { (e, err) -> assertEquals(q, e.project); assertNull(err) }; assertEquals(q, VideoProjects.load(p.id).project)
    }

    @Test fun exportarCompruebaLoEscrito() {
        val p = crea(archivo(3.0), archivo(4.0, 1080, 1920)).first.getOrThrow(); val dice = mutableListOf<String>(); val r = VideoExport.render(p, com.allthis.ios.data.VideoRequest(size = com.allthis.ios.data.VideoSize.P720), { false }, { dice += it }, 5)
        assertNull(r.error); assertEquals(1280 to 720, r.width to r.height); assertTrue(File(r.path!!).exists() && r.path!!.endsWith(".mp4")); assertEquals(VideoPlan.of(p.edit, p.sources, 1280), f.exportados.single()); assertEquals(listOf("Exportando el vídeo: 42 %", "Exportando el vídeo: 100 %"), dice); assertTrue("1280 × 720 · 0:07,0" in r.what!!(emptyList()))
        PhotoExport.discard(r.path!!); val nada = { File(AppDisk.temp()).walk().none { it.isFile && it.name.startsWith("AllThis-") } }; assertTrue(nada())
        f.falla = "No ha podido."; VideoExport.render(p, com.allthis.ios.data.VideoRequest(size = com.allthis.ios.data.VideoSize.P720), { false }, {}).let { assertNull(it.path); assertTrue(it.error!!.startsWith("No ha podido.")) }; f.falla = null; assertTrue(nada())
        for (m in listOf<(VideoSource) -> VideoSource>({ it.copy(width = 640) }, { it.copy(height = 640) }, { it.copy(duration = it.duration - S) })) { f.mal = m; assertTrue("no ha salido bien" in VideoExport.render(p, com.allthis.ios.data.VideoRequest(size = com.allthis.ios.data.VideoSize.P720), { false }, {}).error!!); assertTrue(nada()) }
        f.mal = { it.copy(duration = it.duration - 8_000) }; VideoExport.render(p, com.allthis.ios.data.VideoRequest(size = com.allthis.ios.data.VideoSize.P720), { false }, {}).let { assertNull(it.error); PhotoExport.discard(it.path!!) }
        var para = false; f.espera = { para = true }; assertEquals(PhotoExport.CANCELLED, VideoExport.render(p, com.allthis.ios.data.VideoRequest(size = com.allthis.ios.data.VideoSize.P720), { para }, {}).error); f.espera = null; assertTrue(nada(), "lo cancelado no deja restos"); val van = f.exportados.size; assertEquals(PhotoExport.CANCELLED, VideoExport.render(p, com.allthis.ios.data.VideoRequest(size = com.allthis.ios.data.VideoSize.P720), { true }, {}).error); assertEquals(van, f.exportados.size)
        assertTrue("nada que exportar" in VideoExport.render(p.copy(history = VideoHistory()), com.allthis.ios.data.VideoRequest(size = com.allthis.ios.data.VideoSize.P720), { false }, {}).error!!)
    }
}
