package com.allthis.ios

import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.VideoFake
import com.allthis.ios.data.VideoPlan
import com.allthis.ios.data.VideoPlayer
import com.allthis.ios.data.VideoSource
import com.allthis.ios.data.VideoTime
import com.allthis.ios.data.shots
import java.awt.Color
import java.awt.Font
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO

/** Vídeos de mentira: un archivo de texto con sus medidas. No prueba AVFoundation, que solo existe en el iPhone: prueba todo lo que se le pide. */
internal class VideoFicticio : VideoFake {
    class Tocador(val time: (Long) -> Unit, val end: () -> Unit, val error: (String) -> Unit) : VideoPlayer {
        val planes = mutableListOf<Pair<VideoPlan, Long>>(); val sitios = mutableListOf<Long>(); var suena = false; var soltado = false
        override fun load(plan: VideoPlan, dir: String, at: Long) { suena = false; estan(plan, dir); planes += plan to at }
        val aspectos = mutableListOf<VideoPlan>()
        override fun look(plan: VideoPlan) { check(plan.sameCuts(planes.last().first)); aspectos += plan }
        override fun play() { suena = true }
        override fun pause() { suena = false }
        override fun seek(t: Long) { check(t in 0 until planes.last().first.duration) { "$t" }; sitios += t }
        /** Mientras se graba, si va sin sonido; null si no se graba. */
        var callado: Boolean? = null
        override fun record(on: Boolean, quiet: Boolean) { check(!suena) { "se avisa antes de reproducir y después de parar" }; callado = quiet.takeIf { on } }
        override fun release() { suena = false; soltado = true }
        override var untoned = false
        /** La hora exacta, si se pregunta; null, la del último aviso. */
        var ahora: Long? = null; override val now get() = ahora
    }
    val tocadores = java.util.concurrent.CopyOnWriteArrayList<Tocador>(); val pedidas = java.util.concurrent.CopyOnWriteArrayList<Pair<String, Long>>(); val exportados = java.util.concurrent.CopyOnWriteArrayList<VideoPlan>()
    /** Fotogramas sueltos: las muestras de color. */
    /** De qué tamaño se piden las tiras de miniaturas. */
    val lados: MutableSet<Int> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    val muestras = java.util.concurrent.atomic.AtomicInteger()
    var falla: String? = null; var alLeer: () -> Unit = {}; var espera: (() -> Unit)? = null; var mal: (VideoSource) -> VideoSource = { it }
    val t get() = tocadores.last()
    /** Los bits por segundo pedidos en cada exportación, y si alguna vez ha habido dos a la vez. */
    val bits = java.util.concurrent.CopyOnWriteArrayList<Int>(); private val dentro = java.util.concurrent.atomic.AtomicInteger(); @Volatile var juntos = false

    override fun info(path: String): Pair<VideoSource?, String?> {
        alLeer(); val l = File(path).readText().split(';'); if (l.size < 5) return null to "Este iPhone no puede leer ese vídeo."
        return VideoSource(path.substringAfterLast('/'), l[0].toInt(), l[1].toInt(), l[2].toLong(), l[3].toFloat(), l[4].toBoolean()) to null
    }
    override fun sound(path: String): Pair<Long?, String?> { alLeer(); return File(path).readText().removePrefix("audio;").toLongOrNull()?.let { it to null } ?: (null to "Este iPhone no puede leer ese audio.") }
    /** Lo sacado: de qué archivo, de dónde a dónde y cuánto dura. */
    val sacados = java.util.concurrent.CopyOnWriteArrayList<List<Any>>()
    /** Cuánto más tarde que la imagen empieza el sonido de todos los vídeos; y lo que tarda en sacarse, o por qué falla. */
    var retraso = 0L; @Volatile var alSacar: (() -> Unit)? = null; var noSaca: String? = null
    override fun lift(path: String, from: Long, to: Long, long: Long, out: String, go: () -> Boolean): Pair<Long?, String?> {
        val s = info(path).first!!; check(s.sound && from >= 0 && to <= s.duration && to > from) { "$from–$to de ${s.duration}" }; sacados += listOf(s.file, from, to, long); val f = File(out).apply { parentFile.mkdirs(); writeText("a medias") }
        alSacar?.invoke(); if (!go()) return null to null; noSaca?.let { return null to it }
        val lead = ((retraso - from).coerceAtLeast(0) * (long.toDouble() / (to - from))).toLong(); if (lead >= long) return null to "En esa parte el vídeo no tiene sonido."; f.writeText("audio;${long - lead}"); return lead to null
    }
    /** Dónde se habla en cualquier audio, en segundos; null si no se puede leer. */
    var habla: List<ClosedFloatingPointRange<Double>>? = listOf(1.0..3.0)
    override fun levels(path: String, step: Long): List<Float>? = habla?.let { h -> (0 until sound(path).first!! / step).map { i -> val t = (i + 0.5) * step / S; if (h.any { t in it }) -20f else -70f } }
    /** Dibuja encima de cada fotograma. */
    var pinta: ((BufferedImage) -> Unit)? = null
    override fun frames(path: String, times: List<Long>, side: Int, go: () -> Boolean, each: (Long, ByteArray) -> Unit) {
        val s = info(path).first!!; val tono = File(path).readText().split(';').getOrNull(5)?.toFloatOrNull() ?: 0.55f
        if (times.size == 1) muestras.incrementAndGet() else lados += side
        for (t in times) { if (!go()) return; check(t in 0 until s.duration) { "$t de ${s.duration}" }; pedidas += path.substringAfterLast('/') to t
            val k = side / maxOf(s.width, s.height).toFloat(); val im = BufferedImage((s.width * k).toInt(), (s.height * k).toInt(), BufferedImage.TYPE_INT_RGB)
            im.createGraphics().apply { color = Color.getHSBColor(tono, 0.45f, 0.45f + 0.4f * t / s.duration); fillRect(0, 0, im.width, im.height); color = Color.WHITE; font = Font("SansSerif", Font.BOLD, im.height / 4); drawString(VideoTime.text(t).dropLast(2), im.width / 8, im.height * 5 / 8); dispose() }
            pinta?.invoke(im)
            each(t, ByteArrayOutputStream().also { ImageIO.write(im, "jpg", it) }.toByteArray()) }
    }
    /** Cuántas veces se ha hecho el vídeo negro, y por qué falla. */
    var negros = 0; var sinNegro: String? = null
    override fun blank(path: String, long: Long, go: () -> Boolean): String? { negros++; File(path).apply { parentFile.mkdirs(); writeText("320;240;$long;30.0;false") }; return sinNegro }
    /** Lo dibujado encima en la última exportación, por capas. */
    val puestas = java.util.concurrent.ConcurrentHashMap<List<Int>, com.allthis.ios.data.VideoStamp>()
    override fun export(plan: VideoPlan, dir: String, out: String, bits: Int, draw: com.allthis.ios.data.VideoDraw?, go: () -> Boolean, progress: (Float) -> Unit): String? { if (dentro.incrementAndGet() > 1) juntos = true; this.bits += bits; try { puestas.clear(); for (s in plan.shots) for (l in s.ids.groupBy { s.owners[it] }.values) puestas.getOrPut(l) { draw!!(l, plan.width, plan.height) ?: return "No se puede dibujar." }; return saca(plan, dir, out, go, progress) } finally { dentro.decrementAndGet() } }
    private fun saca(plan: VideoPlan, dir: String, out: String, go: () -> Boolean, progress: (Float) -> Unit): String? {
        exportados += plan; progress(0.424f); espera?.invoke(); if (!go()) { File(out).apply { parentFile.mkdirs(); writeText("a medias") }; return "cancelado" }; falla?.let { File(out).apply { parentFile.mkdirs(); writeText("a medias") }; return it }
        estan(plan, dir)
        val s = mal(VideoSource("x", plan.width, plan.height, plan.duration, 30f)); File(out).apply { parentFile.mkdirs() }.writeText("${s.width};${s.height};${s.duration};30;true"); progress(1f); return null
    }
    override fun player(onTime: (Long) -> Unit, onEnd: () -> Unit, onError: (String) -> Unit) = Tocador(onTime, onEnd, onError).also { tocadores += it }

    companion object {
        const val S = VideoTime.SECOND
        private var n = 0
        /** Lo que el iPhone exige: los archivos están, y el volumen va en tramos seguidos, de 0 a 1, que cubren lo que suena y no se salen del vídeo. */
        fun estan(plan: VideoPlan, dir: String) {
            for (p in plan.parts) check(File(dir, p.file).exists())
            for (h in plan.heard) { check(File(dir, h.file).exists()); val dura = File(dir, h.file).readText().removePrefix("audio;").toLong()
                check(h.from >= 0 && h.to <= dura && h.to > h.from && h.length > 0 && h.start >= 0 && h.start + h.length <= plan.duration) { "$h" }
                var u = h.start; for (l in h.laps) { check(l.at == u && l.from >= h.from && l.from + l.length <= h.to && l.length > 0) { "$h" }; u += l.length }; check(h.start + h.length - u in 0 until S / 1000) { "$h" }
                var t = 0L; for (r in h.ramps) { check(r.at == t && r.length > 0 && r.a in 0f..1f && r.b in 0f..1f) { "$h" }; t += r.length }; check(t == h.length) { "$h" } }
        }
        fun audio(seg: Double, nombre: String = "Mi canción.mp3") = File(AppDisk.temp(), "compartir-video-${n++}/$nombre").also { it.parentFile.mkdirs(); it.writeText("audio;${(seg * S).toLong()}") }.path.replace('\\', '/')
        /** Como lo entrega el selector: en una carpeta temporal propia. */
        fun archivo(seg: Double, w: Int = 1920, h: Int = 1080, fps: Float = 30f, sonido: Boolean = true, tono: Float = 0.55f, ext: String = "mov") =
            File(AppDisk.temp(), "compartir-video-${n++}/video.$ext").also { it.parentFile.mkdirs(); it.writeText("$w;$h;${(seg * S).toLong()};$fps;$sonido;$tono") }.path.replace('\\', '/')
        fun roto() = File(AppDisk.temp(), "compartir-video-${n++}/video.mov").also { it.parentFile.mkdirs(); it.writeText("nada") }.path.replace('\\', '/')
    }
}
