package com.allthis.ios

import com.allthis.ios.VideoFicticio.Companion.S
import com.allthis.ios.data.*
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test

/** Bloque 4s: los subtítulos de un vídeo. Aquí, las cuentas y el guardado. Textos inventados. */
class VideoSubtitulosTest {
    private lateinit var p: VideoProject
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-subtitulos").toFile().path); VideoEngine.fake = VideoFicticio(); p = VideoProjects.create(listOf(video(10.0), video(6.0)), "Ficticio", 1000).first.getOrThrow() }
    @After fun luego() { VideoEngine.fake = null }
    private fun video(s: Double) = File.createTempFile("ficticio", ".mov").apply { writeText("1920;1080;${(s * S).toLong()};30;true"); deleteOnExit() }.path

    private val a = VideoSource("video-a.mov", 1920, 1080, 10 * S, 30f); private val b = VideoSource("video-b.mov", 1920, 1080, 6 * S, 30f)
    private val solo = VideoEdit().add(a).add(b)
    private fun cue(x: Long, y: Long, t: String) = SubtitleCue(x * S, y * S, t)
    /** A de 1 a 3, B de 4 a 6, C a caballo del corte (9 a 11) y D en el segundo trozo (12 a 14). */
    private val e = solo.withCues(listOf(cue(1, 3, "A"), cue(4, 6, "B"), cue(9, 11, "C"), cue(12, 14, "D"))).first
    private fun VideoEdit.va() = shownCaptions.joinToString(" ") { "${it.text.replace('\n', '+')}${it.from * 10 / S}-${it.to * 10 / S}" }

    @Test fun ponerYQuitar() {
        assertNull(solo.captions); assertEquals("A10-30 B40-60 C90-110 D120-140", e.va())
        val (n, id) = e.addCaption(7 * S, " Hola ")!!; assertEquals("A10-30 B40-60 Hola70-90 C90-110 D120-140", n.va()); assertEquals("Hola", n.captionAt(8 * S)!!.text)
        // Entre dos acaba donde empieza el siguiente; donde ya hay uno, vacío o al final del todo sin sitio, no se pone.
        assertEquals(4 * S, e.addCaption(3 * S, "x")!!.first.captionAt(3 * S)!!.to); assertNull(e.addCaption(5 * S, "x")); assertNull(e.addCaption(7 * S, " \n ")); assertNull(e.addCaption(4 * S - S / 20, "x"))
        assertEquals(e, n.removeCaption(id)); assertNull(e.shownCaptions.fold(e) { x, c -> x.removeCaption(c.id) }.captions); assertEquals("Adiós", n.sayCaption(id, "Adiós").captionAt(8 * S)!!.text); assertEquals(n, n.sayCaption(id, "  "))
        for ((t, quien) in listOf(0L to null, 10L to "A", 29L to "A", 30L to null, 40L to "B", 139L to "D", 140L to null, 900L to null)) assertEquals(quien, e.captionAt(t * S / 10)?.text, "$t")
    }

    /** Lo que encontró la revisión del 30-dic. */
    @Test fun casosRaros() {
        // Al dividir, el que esconde el final recortado va con el lado que lleva ese final; duplicando, no se mueve.
        val r = solo.withCues(listOf(cue(9, 10, "Z"))).first.trim(0, 0, 8 * S, a); assertEquals("", r.va()); val d = r.split(5 * S) { 8000 }!!; assertEquals("Z90-100", d.trim(1, 5 * S, 10 * S, a).va()); assertEquals(1, d.remove(0).captions!!.lines.size); assertEquals(r.clips[0].id, r.duplicate(0).captions!!.lines.single().clip)
        // A otra velocidad solo cambia lo que cae en ese trozo: 1 s sobre A y 1 s sobre B.
        val c = solo.withCues(listOf(cue(9, 11, "C"))).first; assertEquals("C360-410", c.speed(0, 0.25f).va()); assertEquals("C45-60", c.speed(0, 2f).va())
        // Pegado al corte de un trozo lento, no se pierde.
        val l = solo.speed(0, 0.25f); val fin = l.start(1); for (x in 1L..5L) assertTrue(l.addCaption(fin - x, "Aquí")!!.let { (e, id) -> e.shownCaptions.any { it.id == id } }, "$x")
        // Los de un archivo no repiten los números de los que había.
        val o = e.withCues(listOf(cue(1, 2, "N"))).first; assertTrue(o.captions!!.lines.none { n -> e.captions!!.lines.any { it.id == n.id } })
    }

    @Test fun moverYRecortarSinPisar() {
        assertEquals("A30-40 B40-60 C90-110 D120-140", e.trimCaption(1, false, 9 * S).trimCaption(1, true, 3 * S).va()); assertEquals("A10-30 B30-60 C90-110 D120-140", e.trimCaption(2, true, 0).va())
        assertEquals("A10-30 B70-90 C90-110 D120-140", e.placeCaption(2, 15 * S).va()); assertEquals("A0-20 B40-60 C90-110 D120-140", e.placeCaption(1, -S).va()); assertEquals("A10-30 B40-60 C90-110 D140-160", e.placeCaption(4, 99 * S).va())
        assertEquals("A10-11 B40-60 C90-110 D120-140", e.trimCaption(1, false, 0).va()); assertEquals("A10-30 B40-60 C90-110 D120-160", e.trimCaption(4, false, 99 * S).va()); assertEquals(e, e.placeCaption(77, S))
    }

    @Test fun dividirYJuntar() {
        val x = e.sayCaption(2, "Hola amigo"); assertEquals("A10-30 Hola40-48 amigo48-60 C90-110 D120-140", x.splitCaption(2, 4)!!.va()); val d = x.splitCaption(2, 4, 5 * S)!!; assertEquals("A10-30 Hola40-50 amigo50-60 C90-110 D120-140", d.va())
        assertEquals("A10-30 Hola+amigo40-60 C90-110 D120-140", d.joinCaption(2)!!.va()); assertEquals("A+B10-60 C90-110 D120-140", e.joinCaption(1)!!.va())
        for (n in listOf(0, 10, 99, -1)) assertNull(x.splitCaption(2, n)); assertNull(e.joinCaption(4)); assertNull(e.sayCaption(1, "a".repeat(300)).sayCaption(2, "b".repeat(300)).joinCaption(1))
    }

    /** Cada uno sigue a su imagen. */
    @Test fun vanConSuImagen() {
        assertEquals("D20-40", e.remove(0).va()); assertEquals("D20-40 A70-90 B100-120 C150-160", e.move(0, 1).va())
        // Al doble de velocidad, lo dicho dura la mitad.
        assertEquals("A5-15 B20-30 C45-60 D70-90", e.speed(0, 2f).va()); assertEquals(e.va(), e.speed(0, 2f).speed(0, 1f).va())
        // Al dividir no se nota, y cada uno va con su lado, aunque el corte caiga en medio.
        val d = e.split(5 * S) { 8000 }!!; assertEquals(e.va(), d.va()); assertEquals("C40-60 D70-90", d.remove(0).va())
        // Recortar no los borra: se esconden, y vuelven al alargar otra vez.
        val r = e.trim(0, 5 * S, 10 * S, a).trim(0, 5 * S, 8 * S, a); assertEquals("B0-10 D50-70", r.va()); assertEquals(2, r.hiddenCaptions); assertEquals(e.va(), r.trim(0, 0, 8 * S, a).trim(0, 0, 10 * S, a).va()); assertEquals(0, e.hiddenCaptions)
        assertEquals(e.va(), e.duplicate(1).va()); assertEquals("D20-40", e.without(a.file).va())
    }

    @Test fun delArchivoYAlArchivo() {
        val (x, fuera) = solo.withCues(listOf(cue(1, 2, "A"), cue(15, 30, "Largo"), cue(16, 18, "Tarde"), cue(50, 51, "Más"))); assertEquals("A10-20 Largo150-160", x.va()); assertEquals(2, fuera); assertEquals(solo to 1, solo.withCues(listOf(cue(20, 21, "x"))))
        assertEquals(e.va(), solo.withCues(Subtitles.read(Subtitles.srt(e.cues))!!.cues).first.va()); assertEquals("1\r\n00:00:05,000 --> 00:00:10,000\r\nB", Subtitles.srt(e.trim(0, 0, 8 * S, a).trimCaption(2, true, 5 * S).trimCaption(2, false, 99 * S).cues.drop(1)).substringBefore("\r\n\r\n"))
        // Sustituyen a los que hubiera, con el mismo estilo.
        val s = CaptionStyle(0.08f, 0xFFFFCC00, CaptionBack.EDGE, CaptionPlace.TOP, false); val y = e.styleCaptions(s).withCues(listOf(cue(1, 2, "Otro"))).first; assertEquals("Otro10-20", y.va()); assertEquals(s, y.captions!!.style)
    }

    @Test fun loQueNoCuadra() {
        fun sano(vararg l: VideoCaption) = solo.copy(captions = VideoCaptions(l.toList(), CaptionStyle(Float.NaN, 0x00123456))).sane(listOf(a, b)).captions
        val x = sano(VideoCaption(1, 1, -5, -9, " a\n\n b "), VideoCaption(1, 1, 0, S, "repetido"), VideoCaption(2, 99, 0, S, "sin trozo"), VideoCaption(3, 2, S, S, "  "), VideoCaption(0, 1, 0, S, "sin número"))!!
        assertEquals(listOf(VideoCaption(1, 1, 0, VideoClip.LEAST, "a\nb")), x.lines); assertEquals(CaptionStyle(ink = 0xFF123456), x.style); assertNull(sano(VideoCaption(1, 99, 0, S, "a")))
        assertEquals(Subtitles.MOST, sano(*Array(Subtitles.MOST + 9) { VideoCaption(it + 1, 1, it * 100L, S, "n") })!!.lines.size)
    }

    @Test fun seGuarda() {
        val archivo = File(VideoProjects.dir(p.id), "proyecto.json"); VideoProjects.save(p).getOrThrow(); assertTrue("\"captions\"" !in archivo.readText() && "\"version\":1" in archivo.readText())
        val q = p.copy(history = p.history.push(p.edit.addCaption(S, "Hola")!!.first).push(p.edit)); VideoProjects.save(q).getOrThrow(); assertTrue("\"version\":8" in archivo.readText(), "también si solo está en un paso deshecho"); val l = VideoProjects.load(p.id); assertNull(l.problem); assertTrue(!l.cut); assertEquals(q.history, l.project!!.history)
        val d = VideoProjects.duplicate(q.copy(history = q.history.undo()), 3000).getOrThrow(); assertEquals("Hola", assertNotNull(VideoProjects.load(d.id).project).edit.shownCaptions.single().text)
    }

    /** Con muchos, el archivo no crece sin fin y el paso de ahora no falta nunca. */
    @Test fun muchosNoHacenUnArchivoEnorme() {
        val base = solo.withCues(List(1000) { SubtitleCue(it * 3000L, it * 3000L + 2900, "Subtítulo ficticio número $it") }).first; var h = VideoHistory(listOf(base)); for (i in 1..99) h = h.push(base.sayCaption(1, "Cambio $i")); repeat(30) { h = h.undo() }
        val g = h.light(); assertEquals(10, g.states.size); assertEquals(h.current, g.current); assertEquals(h.undo().current, g.undo().current); assertEquals(100, h.states.size)
        assertEquals(h.copy(at = 0).current, h.copy(at = 0).light().let { assertEquals(0, it.at); assertEquals(10, it.states.size); it.current }); val poco = VideoHistory(listOf(solo, e)); assertTrue(poco.light() === poco)
        val q = p.copy(history = VideoHistory(h.states.map { it.copy(clips = p.edit.clips) }, h.at)); VideoProjects.save(q).getOrThrow(); val f = File(VideoProjects.dir(p.id), "proyecto.json"); assertTrue(f.length() < 2_000_000, "${f.length()}"); assertEquals(q.edit, VideoProjects.load(p.id).project!!.edit)
    }
}
