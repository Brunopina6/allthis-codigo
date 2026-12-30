package com.allthis.ios

import com.allthis.ios.VideoFicticio.Companion.S
import com.allthis.ios.data.VideoAudio
import com.allthis.ios.data.VideoClip
import com.allthis.ios.data.VideoEdit
import com.allthis.ios.data.VideoEngine
import com.allthis.ios.data.VideoLift
import com.allthis.ios.data.VideoPass
import com.allthis.ios.data.PassKind
import com.allthis.ios.data.VideoPlan
import com.allthis.ios.data.VideoSource
import com.allthis.ios.data.VideoSound
import com.allthis.ios.data.LiftNo
import com.allthis.ios.data.refuses
import com.allthis.ios.data.addTop
import com.allthis.ios.data.apart
import com.allthis.ios.data.liftOf
import com.allthis.ios.data.passed
import com.allthis.ios.data.sound
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Separar el sonido de un trozo: qué se saca y dónde cae. La pantalla se prueba en [SepararSonidoPantallaTest]. */
class SepararSonidoTest {
    private val a = VideoSource("video-1-1.mov", 1920, 1080, 200 * S, 30f, true); private val b = VideoSource("video-1-2.mov", 1920, 1080, 10 * S, 30f, true); private val mudo = VideoSource("video-1-3.mov", 1920, 1080, 10 * S, 30f, false)
    private val todos = listOf(a, b, mudo)
    private fun VideoEdit.separa(id: Int, top: Boolean = false, dura: Long? = null, lead: Long = 0): VideoEdit? { val l = liftOf(id, top, todos) ?: return null; return apart(l.copy(lead = lead), VideoAudio("audio-1-$id.m4a", dura ?: (l.long - lead)), todos) }

    @Test fun suenaDondeSonabaYElTrozoSeCalla() {
        val e = VideoEdit(listOf(VideoClip(1, b.file, 0, 4 * S), VideoClip(2, a.file, 100 * S, 105 * S, volume = 0.4f, fadeIn = S, fadeOut = S / 2)))
        val l = e.liftOf(2, false, todos)!!; assertEquals(40 * S to 165 * S, l.from to l.to, "un minuto más por cada lado")
        val x = e.separa(2)!!; val m = x.sounds.single(); assertEquals(listOf(4 * S, 60 * S, 65 * S, S, S / 2), listOf(m.start, m.from, m.to, m.fadeIn, m.fadeOut)); assertEquals(0.4f, m.volume); assertEquals(listOf(1f, 0f), x.clips.map { it.volume }); assertEquals(e.duration, x.duration)
        // Los mismos volúmenes, momento a momento, que tenía el trozo.
        val antes = VideoPlan.of(e, todos)!!.parts[1].ramps; assertEquals(antes, VideoPlan.of(x, todos)!!.heard.single().ramps)
        assertNull(x.liftOf(2, false, todos), "ya está callado: no se separa dos veces")
    }
    @Test fun loQueNoSuenaNoSeSepara() { val e = VideoEdit(listOf(VideoClip(1, mudo.file, 0, 4 * S), VideoClip(2, a.file, 0, 4 * S, volume = 0f))); assertNull(e.liftOf(1, false, todos)); assertNull(e.liftOf(2, false, todos)); assertNull(e.liftOf(7, false, todos)) }
    @Test fun aOtraVelocidadSoloLoQueSuena() { val e = VideoEdit(listOf(VideoClip(1, a.file, 10 * S, 14 * S, speed = 2f))); val l = e.liftOf(1, false, todos)!!; assertEquals(listOf(10 * S, 14 * S, 2 * S), listOf(l.from, l.to, l.long)); val m = e.separa(1)!!.sounds.single(); assertEquals(listOf(0L, 0L, 2 * S), listOf(m.start, m.from, m.to)) }
    /** El sonido del vídeo empieza medio segundo después que su imagen, y acaba antes. */
    @Test fun elSonidoQueEntraTardeOAcabaAntes() { val e = VideoEdit(listOf(VideoClip(1, b.file, 0, 10 * S))); val m = e.separa(1, dura = 8 * S, lead = S / 2)!!.sounds.single(); assertEquals(listOf(S / 2, 0L, 8 * S), listOf(m.start, m.from, m.to))
        // Un trozo que empieza después de esa entrada no se corre.
        val n = VideoEdit(listOf(VideoClip(1, b.file, 2 * S, 5 * S))).separa(1, dura = 9 * S, lead = S / 2)!!.sounds.single(); assertEquals(listOf(0L, 3 * S / 2, 9 * S / 2), listOf(n.start, n.from, n.to))
        assertNull(VideoEdit(listOf(VideoClip(1, b.file, 0, S / 2))).separa(1, dura = 8 * S, lead = S / 2), "ahí no suena nada") }
    @Test fun enUnaTransicionSigueCruzandose() { val e = VideoEdit(listOf(VideoClip(1, b.file, 0, 4 * S), VideoClip(2, a.file, 0, 4 * S), VideoClip(3, b.file, 0, 4 * S))).passed(1, VideoPass(PassKind.entries[0], S)).passed(2, VideoPass(PassKind.entries[0], S)); val x = e.separa(2)!!
        val m = x.sounds.single(); assertEquals(listOf(e.start(1), S, S), listOf(m.start, m.fadeIn, m.fadeOut)); assertEquals(VideoPlan.of(e, todos)!!.parts[1].ramps, VideoPlan.of(x, todos)!!.heard.single().ramps) }
    @Test fun unVideoDeEncima() { val e = VideoEdit(listOf(VideoClip(1, a.file, 0, 20 * S))).addTop(b, 3 * S)!!; val id = e.tops.single().id; val x = e.separa(id, top = true)!!; assertEquals(3 * S, x.sounds.single().start); assertEquals(0f, x.tops.single().clip.volume); assertEquals(1f, x.clips.single().volume) }
    /** Mientras se saca se puede seguir montando. */
    @Test fun siElTrozoHaCambiado() { val e = VideoEdit(listOf(VideoClip(1, a.file, 100 * S, 105 * S), VideoClip(2, b.file, 0, 4 * S))); val l = e.liftOf(1, false, todos)!!; val au = VideoAudio("audio-1-1.m4a", l.long)
        val corto = e.copy(clips = listOf(VideoClip(2, b.file, 0, 4 * S), VideoClip(1, a.file, 101 * S, 104 * S))).apart(l, au, todos)!!.sounds.single(); assertEquals(listOf(4 * S, 61 * S, 64 * S), listOf(corto.start, corto.from, corto.to), "movido y recortado, sigue en su sitio")
        fun no(x: VideoEdit, l: VideoLift, au: VideoAudio) = x.refuses(l, au).also { assertNull(x.apart(l, au, todos)) }
        for (x in listOf(e.copy(clips = e.clips.drop(1)), e.copy(clips = e.clips.map { it.copy(speed = 2f) }), e.copy(clips = e.clips.map { it.copy(volume = 0f) }), e.copy(clips = e.clips.map { if (it.id == 1) it.copy(from = 30 * S) else it }))) assertEquals(LiftNo.MOVED, no(x, l, au))
        // A otra velocidad no se saca nada de más: alargado mientras tanto, faltaría sonido.
        val r = VideoEdit(listOf(VideoClip(1, a.file, 10 * S, 14 * S, speed = 2f))); val q = r.liftOf(1, false, todos)!!; assertEquals(LiftNo.MOVED, no(r.copy(clips = r.clips.map { it.copy(to = 20 * S) }), q, VideoAudio("audio-3-1.m4a", 2 * S)))
        assertEquals(LiftNo.SILENT, no(e, l, VideoAudio("audio-3-2.m4a", S)), "el sonido del vídeo acaba antes de este trozo")
        assertEquals(LiftNo.FULL, no((1..VideoSound.MOST).fold(e) { x, i -> x.sound(VideoAudio("audio-2-$i.m4a", S), 1f) }, l, au)) }
    @Test fun soloDondeSePuede() { VideoEngine.fake = null; assertEquals(null to "Solo se puede en el iPhone.", VideoEngine.lift("x", 0, S, S, "y") { true }) }
    /** Las rampas siguen a su hora aunque el sonido entre tarde o acabe antes que la imagen. */
    @Test fun losFundidosNoSeCorren() { val e = VideoEdit(listOf(VideoClip(1, b.file, 0, 10 * S, fadeIn = 2 * S), VideoClip(2, a.file, 0, 5 * S))).passed(1, VideoPass(PassKind.entries[0], S)); val x = e.separa(1, dura = 9 * S, lead = S / 2)!!; val h = VideoPlan.of(x, todos)!!.heard.single(); val c = VideoPlan.of(e, todos)!!.parts[0].ramps
        fun vol(l: List<VideoPlan.Ramp>, t: Long): Float { val r = l.first { t >= it.at && t < it.at + it.length }; return r.a + (r.b - r.a) * ((t - r.at) / r.length.toFloat()) }
        assertEquals(S / 2 to 9 * S, h.start to h.length); for (n in 1..89) { val t = n * S / 10; assertEquals(vol(c, h.start + t), vol(h.ramps, t), 0.002f, "a ${n / 10.0} s de entrar") } }
    /** Algo puesto entre dos empieza en el siguiente. */
    @Test fun elDeEncimaEmpiezaEnSuFotograma() { val e = VideoEdit(listOf(VideoClip(1, a.file, 0, 20 * S))).addTop(b, 3 * S)!!.let { q -> q.copy(tops = q.tops.map { it.copy(at = 3 * S + 3000) }) }; val x = e.separa(1, top = true)!!; assertEquals(VideoPlan.of(e, todos)!!.tops.single().part.start, x.sounds.single().start) }
}
