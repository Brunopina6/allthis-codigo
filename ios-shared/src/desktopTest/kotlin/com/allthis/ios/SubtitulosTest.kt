package com.allthis.ios

import com.allthis.ios.data.SubtitleCue
import com.allthis.ios.data.Subtitles
import com.allthis.ios.data.VideoTime
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Los archivos de subtítulos. Textos inventados. */
class SubtitulosTest {
    private val ms = VideoTime.SECOND / 1000
    private fun c(a: Long, b: Long, t: String) = SubtitleCue(a * ms, b * ms, t)

    @Test fun unSrtNormal() {
        val r = Subtitles.read("\uFEFF1\r\n00:00:01,500 --> 00:00:03,000\r\nHola, <i>Alex</i>.\r\n¿Qué tal?\r\n\r\n2\r\n01:02:03,004 --> 01:02:05,000 X1:10 X2:20\r\n{\\an8}I <3 el 5 > 2\r\n")!!
        assertEquals(listOf(c(1500, 3000, "Hola, Alex.\n¿Qué tal?"), c(3_723_004, 3_725_000, "I <3 el 5 > 2")), r.cues); assertEquals(0, r.bad + r.moved + r.cut + r.left)
    }

    @Test fun unWebVtt() {
        val r = Subtitles.read("WEBVTT - prueba\n\nSTYLE\n::cue { color: red }\n\nNOTE esto no\nse dice\n\nentrada\n00:01.000 --> 00:02.250 align:start position:10%\n<v Ana>Uno &amp; <c.rojo>dos</c> &amp;lt; <00:01.500>tres\n\nNOTE otra\n\n01:00:00.000 --> 01:00:01.000\nFin &lt;3\n")!!
        assertEquals(listOf(c(1000, 2250, "Uno & dos &lt; tres"), c(3_600_000, 3_601_000, "Fin <3")), r.cues); assertEquals(0, r.bad)
    }

    /** Sin líneas vacías entre medias, con ellas dentro, sin números y con un texto que es un número. */
    @Test fun archivosMalHechos() {
        assertEquals(listOf(c(0, 1000, "A"), c(1000, 2000, "B")), Subtitles.read("1\n00:00:00,000 --> 00:00:01,000\nA\n2\n00:00:01,000 --> 00:00:02,000\nB")!!.cues)
        assertEquals(listOf(c(0, 1000, "A\nsigue"), c(1000, 2000, "2027")), Subtitles.read("1\n00:00:00,000 --> 00:00:01,000\nA\n\nsigue\n\n2\n00:00:01,000 --> 00:00:02,000\n2027\n")!!.cues)
        assertEquals(listOf(c(500, 1000, "Sin número")), Subtitles.read("0:00:00.5 --> 0:00:01.0\nSin número")!!.cues)
    }

    /** Lo que no entra tal cual se cuenta, para decirlo. */
    @Test fun loQueNoEntraSeCuenta() {
        val r = Subtitles.read("1\n00:00:05,000 --> 00:00:04,000\nAl revés\n\n2\n00:00:01,000 --> 00:00:02,000\n\n\n3\n00:99:00,000 --> 00:99:02,000\nMinutos\n\n4\n00:00:06 --> 00:00:07\nSin milésimas\n\n5\n00:00:08,000 --> 00:00:09,000\nBien\n")!!
        assertEquals("Bien", r.cues.last().text); assertEquals(4, r.bad)
        // Uno mal escrito no se pega al de antes, ni al final del archivo.
        for (fin in listOf("", "\n3\n00:00:08,000 --> 00:00:09,000\nFin\n")) { val x = Subtitles.read("1\n00:00:01,000 --> 00:00:02,000\nHola\n\n2\n00:00:06 --> 00:00:07\nAdiós\n$fin")!!; assertEquals("Hola", x.cues.first().text); assertEquals(1, x.bad) }
        val p = Subtitles.read("1\n00:00:02,000 --> 00:00:04,000\nB\n\n2\n00:00:00,000 --> 00:00:03,000\nA\n\n3\n00:00:02,000 --> 00:00:05,000\nC\n")!!
        assertEquals(listOf(c(0, 2000, "A"), c(2000, 5000, "B\nC")), p.cues); assertEquals(2, p.moved)
        val largo = Subtitles.read("1\n00:00:00,000 --> 00:00:01,000\n${"a".repeat(600)}\n")!!; assertEquals(1, largo.cut); assertTrue(largo.cues[0].text.length <= Subtitles.LONGEST)
        val muchos = Subtitles.read(Subtitles.srt(List(Subtitles.MOST + 5) { c(it * 1000L, it * 1000L + 900, "n$it") }))!!; assertEquals(Subtitles.MOST to 5, muchos.cues.size to muchos.left)
    }

    @Test fun loQueNoSonSubtitulos() { for (t in listOf("", "hola", "WEBVTT\n\n", "1\n2\n3", "a --> b")) assertNull(Subtitles.read(t), t); assertNull(Subtitles.read(ByteArray(300) { it.toByte() })) }

    /** Los antiguos en español suelen venir en Windows-1252. */
    @Test fun lasTildesDeLosAntiguos() {
        val t = "1\n00:00:00,000 --> 00:00:01,000\n¿Mañana? Sí, canción\n"
        for (k in listOf(Charsets.UTF_8, charset("windows-1252"))) assertEquals("¿Mañana? Sí, canción", Subtitles.read(t.toByteArray(k))!!.cues[0].text, "$k")
    }

    @Test fun loEscritoSeVuelveALeerIgual() {
        val l = listOf(c(0, 1, "Corto"), c(1000, 2345, "Dos\nlíneas"), c(360_000_000, 360_001_000, "Cien horas: 3 < 5 & 7 > 2"))
        assertEquals(l, Subtitles.read(Subtitles.srt(l))!!.cues); assertEquals(l, Subtitles.read(Subtitles.vtt(l))!!.cues)
        // En WebVTT lo escrito como etiqueta también vuelve; en SRT no hay manera de distinguirlo.
        val raro = listOf(c(0, 1000, "<i>&amp; a --> b")); assertEquals(raro, Subtitles.read(Subtitles.vtt(raro))!!.cues)
        val hueco = listOf(c(5000, 6000, "B\n\n\nb"), c(0, 1000, "A"), c(2000, 3000, "  \n ")); assertEquals("1\r\n00:00:00,000 --> 00:00:01,000\r\nA\r\n\r\n2\r\n00:00:05,000 --> 00:00:06,000\r\nB\r\nb\r\n\r\n", Subtitles.srt(hueco)); assertEquals("A\nB b\n", Subtitles.txt(hueco))
        assertEquals("", Subtitles.srt(emptyList()))
    }
}
