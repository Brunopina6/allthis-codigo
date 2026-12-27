package com.allthis.ios.data

import kotlinx.cinterop.*
import platform.AVFoundation.*
import platform.CoreFoundation.*
import platform.CoreGraphics.*
import platform.CoreImage.CIContext
import platform.CoreImage.CIImage
import platform.CoreImage.CIRenderDestination
import platform.CoreImage.startTaskToRender
import platform.CoreMedia.CMTimeMake
import platform.CoreVideo.*
import platform.Foundation.*
import platform.UIKit.*
import platform.darwin.dispatch_get_main_queue
import platform.darwin.dispatch_sync
import platform.posix.usleep
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Prueba del color de los vídeos con el compositor DE VERDAD (AVFoundation, Core Image y VideoPainter.swift). Este archivo solo entra en la app
 * del iPhone simulado: la IPA no lo lleva. La llama VideoCheckView.swift y la mira VideoColorTests.swift.
 *
 * Nació del fallo que vio Bruno en la 0.18.0 (21): al cambiar el color, el vídeo salía del revés. Cada vídeo de prueba tiene «ARRIBA» y cuatro
 * esquinas distintas. Con y sin color tiene que verse igual colocado, al verlo y al exportarlo.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
object VideoCheck {
    private const val LONG = 320; private const val SHORT = 240; private const val FRAMES = 15
    private const val R = 'R'; private const val G = 'G'; private const val B = 'B'; private const val Y = 'Y'
    /** Rojo, verde, azul y amarillo en las esquinas; gris de fondo, blanco del texto y negro de las bandas. */
    private val palette = mapOf(R to Triple(200, 40, 40), G to Triple(40, 160, 40), B to Triple(40, 40, 200), Y to Triple(200, 200, 40), 'g' to Triple(110, 110, 110), 'w' to Triple(250, 250, 250), 'k' to Triple(0, 0, 0))
    private val tint = PhotoEdit(exposure = 0.3f)
    private val middle = VideoTime.SECOND / 4

    /** Una imagen en memoria: 4 bytes por píxel (azul, verde, rojo, opacidad) y la primera fila, la de arriba. */
    private class Shot(val w: Int, val h: Int, val px: ByteArray) {
        private fun rgb(x: Int, y: Int): Triple<Int, Int, Int> { val i = (y.coerceIn(0, h - 1) * w + x.coerceIn(0, w - 1)) * 4; return Triple(px[i + 2].toInt() and 255, px[i + 1].toInt() and 255, px[i].toInt() and 255) }
        fun mark(fx: Double, fy: Double): Char {
            val x = (fx * w).toInt(); val y = (fy * h).toInt(); val l = (-1..1).flatMap { a -> (-1..1).map { b -> rgb(x + a, y + b) } }
            val c = Triple(l.sumOf { it.first } / 9, l.sumOf { it.second } / 9, l.sumOf { it.third } / 9)
            return palette.minBy { (_, p) -> val a = p.first - c.first; val b = p.second - c.second; val d = p.third - c.third; a * a + b * b + d * d }.key
        }
        /** Arriba a la izquierda, arriba a la derecha, abajo a la izquierda y abajo a la derecha. */
        val corners: String get() = "${mark(0.1, 0.1)}${mark(0.9, 0.1)}${mark(0.1, 0.9)}${mark(0.9, 0.9)}"
        val grid: String by lazy { (0 until SIDE).joinToString("") { y -> (0 until SIDE).joinToString("") { x -> mark((x + 0.5) / SIDE, (y + 0.5) / SIDE).toString() } } }
        /** Qué parte de la imagen no coincide. */
        fun apart(o: Shot): Double = grid.indices.count { grid[it] != o.grid[it] }.toDouble() / grid.length
        val light: Double by lazy { var s = 0L; for (i in px.indices) if (i % 4 != 3) s += px[i].toInt() and 255; s / (w * h * 3.0) }
        fun picture(): UIImage? = px.copyOf().usePinned { p -> val cs = CGColorSpaceCreateDeviceRGB(); val c = CGBitmapContextCreate(p.addressOf(0), w.convert(), h.convert(), 8u, (w * 4).convert(), cs, BGRA)
            val i = CGBitmapContextCreateImage(c); val u = i?.let { UIImage.imageWithCGImage(it) }; CGImageRelease(i); CGContextRelease(c); CGColorSpaceRelease(cs); u }
        companion object { const val SIDE = 12 }
    }

    private val BGRA = CGImageAlphaInfo.kCGImageAlphaPremultipliedFirst.value or kCGBitmapByteOrder32Little

    private fun shot(c: CGImageRef): Shot {
        val w = CGImageGetWidth(c).toInt(); val h = CGImageGetHeight(c).toInt(); val px = ByteArray(w * h * 4)
        px.usePinned { p -> val cs = CGColorSpaceCreateDeviceRGB(); val x = CGBitmapContextCreate(p.addressOf(0), w.convert(), h.convert(), 8u, (w * 4).convert(), cs, BGRA)
            CGContextDrawImage(x, CGRectMake(0.0, 0.0, w.toDouble(), h.toDouble()), c); CGContextRelease(x); CGColorSpaceRelease(cs) }
        return Shot(w, h, px)
    }

    private fun shot(b: CVPixelBufferRef): Shot {
        CVPixelBufferLockBaseAddress(b, kCVPixelBufferLock_ReadOnly)
        try {
            val w = CVPixelBufferGetWidth(b).toInt(); val h = CVPixelBufferGetHeight(b).toInt(); val line = CVPixelBufferGetBytesPerRow(b).toInt(); val from = CVPixelBufferGetBaseAddress(b)!!.reinterpret<ByteVar>(); val px = ByteArray(w * h * 4)
            for (y in 0 until h) (from + y.toLong() * line)!!.readBytes(w * 4).copyInto(px, y * w * 4)
            return Shot(w, h, px)
        } finally { CVPixelBufferUnlockBaseAddress(b, kCVPixelBufferLock_ReadOnly) }
    }

    private fun buffer(w: Int, h: Int): CVPixelBufferRef = memScoped {
        val out = alloc<CVPixelBufferRefVar>(); val how = CFBridgingRetain(mapOf<Any?, Any?>(CFBridgingRelease(CFRetain(kCVPixelBufferIOSurfacePropertiesKey)) to emptyMap<Any?, Any?>()))
        val e = CVPixelBufferCreate(null, w.convert(), h.convert(), kCVPixelFormatType_32BGRA, how?.reinterpret(), out.ptr); CFRelease(how)
        check(e == 0) { "CVPixelBufferCreate $e" }; out.value!!
    }

    /** Lo que se tiene que ver, derecho. */
    private fun drawing(w: Int, h: Int) {
        fun box(x: Double, y: Double, bw: Double, bh: Double, c: Char) { val (r, g, b) = palette.getValue(c); UIColor(red = r / 255.0, green = g / 255.0, blue = b / 255.0, alpha = 1.0).setFill(); UIRectFill(CGRectMake(x * w, y * h, bw * w, bh * h)) }
        box(0.0, 0.0, 1.0, 1.0, 'g'); box(0.0, 0.0, 0.3, 0.3, R); box(0.7, 0.0, 0.3, 0.3, G); box(0.0, 0.7, 0.3, 0.3, B); box(0.7, 0.7, 0.3, 0.3, Y)
        val text = NSAttributedString.create(string = "ARRIBA", attributes = mapOf<Any?, Any?>(NSFontAttributeName to UIFont.boldSystemFontOfSize(w * 0.09), NSForegroundColorAttributeName to UIColor.whiteColor))
        val (tw, _) = text.size().useContents { width to height }; text.drawAtPoint(CGPointMake((w - tw) / 2, h * 0.32))
    }

    private fun draw(w: Int, h: Int, with: () -> Unit): CGImageRef {
        val f = UIGraphicsImageRendererFormat().apply { setScale(1.0); setOpaque(true) }
        val u = UIGraphicsImageRenderer(size = CGSizeMake(w.toDouble(), h.toDouble()), format = f).imageWithActions { with() }
        return CGImageRetain(u.CGImage)!!
    }

    private class Turned(val name: String, val put: (Double, Double) -> CValue<CGAffineTransform>, val swaps: Boolean = false)
    /** Cómo escribe cada cámara el giro: de lo guardado, que mide w × h, a lo que se ve, contando desde arriba. */
    private val turns = listOf(
        Turned("0", { _, _ -> CGAffineTransformMake(1.0, 0.0, 0.0, 1.0, 0.0, 0.0) }),
        Turned("90", { _, h -> CGAffineTransformMake(0.0, 1.0, -1.0, 0.0, h, 0.0) }, true),
        Turned("180", { w, h -> CGAffineTransformMake(-1.0, 0.0, 0.0, -1.0, w, h) }),
        Turned("270", { w, _ -> CGAffineTransformMake(0.0, -1.0, 1.0, 0.0, 0.0, w) }, true),
        Turned("espejo", { w, _ -> CGAffineTransformMake(-1.0, 0.0, 0.0, 1.0, w, 0.0) }),
        // Algunos archivos no traen el desplazamiento.
        Turned("90 sin desplazar", { _, _ -> CGAffineTransformMake(0.0, 1.0, -1.0, 0.0, 0.0, 0.0) }, true),
    )

    /** Un vídeo de medio segundo que, derecho, mide [w] × [h]. */
    private fun film(path: String, w: Int, h: Int, t: Turned) {
        val sw = if (t.swaps) h else w; val sh = if (t.swaps) w else h; val turn = t.put(sw.toDouble(), sh.toDouble())
        // La esquina de lo que se ve, en (0, 0): solo para dibujar.
        val level = CGRectApplyAffineTransform(CGRectMake(0.0, 0.0, sw.toDouble(), sh.toDouble()), turn).useContents { CGAffineTransformConcat(turn, CGAffineTransformMake(1.0, 0.0, 0.0, 1.0, -origin.x, -origin.y)) }
        val stored = draw(sw, sh) { CGContextConcatCTM(UIGraphicsGetCurrentContext(), CGAffineTransformInvert(level)); drawing(w, h) }
        val data = shot(stored); CGImageRelease(stored); val b = buffer(sw, sh)
        CVPixelBufferLockBaseAddress(b, 0u); val to = CVPixelBufferGetBaseAddress(b)!!.reinterpret<ByteVar>(); val line = CVPixelBufferGetBytesPerRow(b).toInt()
        for (y in 0 until sh) for (x in 0 until sw * 4) to[y.toLong() * line + x] = data.px[y * sw * 4 + x]
        CVPixelBufferUnlockBaseAddress(b, 0u)
        NSFileManager.defaultManager.removeItemAtPath(path, error = null)
        val writer = AVAssetWriter.assetWriterWithURL(NSURL.fileURLWithPath(path), fileType = AVFileTypeQuickTimeMovie, error = null)!!
        val into = AVAssetWriterInput.assetWriterInputWithMediaType(AVMediaTypeVideo, outputSettings = mapOf<Any?, Any?>(AVVideoCodecKey to AVVideoCodecTypeH264, AVVideoWidthKey to sw, AVVideoHeightKey to sh)).apply { setTransform(turn); setExpectsMediaDataInRealTime(false) }
        val feed = AVAssetWriterInputPixelBufferAdaptor.assetWriterInputPixelBufferAdaptorWithAssetWriterInput(into, sourcePixelBufferAttributes = null)
        writer.addInput(into); check(writer.startWriting()) { "no se crea el vídeo: ${writer.error?.localizedDescription}" }; writer.startSessionAtSourceTime(CMTimeMake(0, 30))
        for (i in 0 until FRAMES) { var n = 0; while (!into.readyForMoreMediaData && n++ < 2000) usleep(5_000u); check(feed.appendPixelBuffer(b, withPresentationTime = CMTimeMake(i.toLong(), 30))) { "no entra el fotograma $i: ${writer.error?.localizedDescription}" } }
        CVPixelBufferRelease(b); into.markAsFinished(); writer.endSessionAtSourceTime(CMTimeMake(FRAMES.toLong(), 30)); writer.finishWritingWithCompletionHandler { }
        var n = 0; while (writer.status == AVAssetWriterStatusWriting && n++ < 2000) usleep(5_000u); check(writer.status == AVAssetWriterStatusCompleted) { "el vídeo no se termina: ${writer.error?.localizedDescription}" }
    }

    private fun onMain(what: () -> Unit) = dispatch_sync(dispatch_get_main_queue()) { what() }

    /** La vista previa de verdad: el mismo reproductor que usa el editor, y lo que entrega para enseñar en pantalla. */
    private class Screen(private val plan: VideoPlan, dir: String) {
        private var problem: String? = null; private lateinit var p: VideoPlayerIos; private lateinit var out: AVPlayerItemVideoOutput; private var on: AVPlayerItem? = null
        init { onMain { p = VideoPlayerIos({}, {}, { problem = it }); out = AVPlayerItemVideoOutput(pixelBufferAttributes = mapOf<Any?, Any?>(CFBridgingRelease(CFRetain(kCVPixelBufferPixelFormatTypeKey)) to kCVPixelFormatType_32BGRA.toInt())); p.load(plan, dir, middle) } }
        fun look(q: VideoPlan) = onMain { p.look(q) }
        /** El primer fotograma que cumple [good]; si no llega, el último que haya salido. */
        fun shot(good: (Shot) -> Boolean): Shot? {
            var last: Shot? = null
            for (n in 0 until 120) {
                autoreleasepool { onMain {
                    val i = p.player.currentItem
                    if (i != null && i.status == AVPlayerItemStatusReadyToPlay) {
                        if (on !== i) { i.addOutput(out); on = i }
                        // Parado, no siempre vuelve a pintar solo: se le pide el mismo sitio de vez en cuando.
                        if (n % 20 == 10) p.seek(middle)
                        out.copyPixelBufferForItemTime(i.currentTime(), itemTimeForDisplay = null)?.let { last = shot(it); CVPixelBufferRelease(it) }
                    }
                } }
                last?.takeIf(good)?.let { return it }; if (problem != null) return null; usleep(50_000u)
            }
            return last
        }
        fun close() = onMain { p.release() }
    }

    private fun still(path: String): Shot? {
        val g = AVAssetImageGenerator.assetImageGeneratorWithAsset(AVURLAsset.URLAssetWithURL(NSURL.fileURLWithPath(path), options = null)).apply { setAppliesPreferredTrackTransform(true) }
        val c = g.copyCGImageAtTime(CMTimeMake(middle, VideoTime.SECOND.toInt()), actualTime = null, error = null) ?: return null
        return shot(c).also { CGImageRelease(c) }
    }

    /**
     * Lo hace todo, fuera del hilo principal. [say]: cada resultado, que empieza por «OK» o «FALLO». [show]: las imágenes, con su nombre.
     * Devuelve cuántos fallos hay.
     */
    fun run(say: (String) -> Unit, show: (String, UIImage) -> Unit): Int {
        var bad = 0
        fun tell(ok: Boolean, what: String) { if (!ok) bad++; say((if (ok) "OK " else "FALLO ") + what) }
        fun keep(name: String, s: Shot?) { s?.picture()?.let { show(name, it) } }
        try {
            // La causa, por separado: qué guarda Core Image en la primera fila del fotograma según «flipped».
            val upright = draw(LONG, SHORT) { drawing(LONG, SHORT) }
            for (f in listOf(false, true)) {
                val b = buffer(LONG, SHORT); val dest = CIRenderDestination(pixelBuffer = b); if (!f) say("DATO flipped de fábrica: ${dest.isFlipped()}")
                dest.setFlipped(f); CIContext.context().startTaskToRender(CIImage.imageWithCGImage(upright), toDestination = dest, error = null)?.waitUntilCompletedAndReturnError(null)
                val s = shot(b); CVPixelBufferRelease(b); keep("flipped=$f", s); tell(s.corners == if (f) "RGBY" else "BYRG", "flipped=$f da ${s.corners}")
            }
            CGImageRelease(upright)
            tell(VideoEngine.paints, "el compositor de Swift está puesto")
            val dir = NSTemporaryDirectory().trimEnd('/') + "/prueba-video"; NSFileManager.defaultManager.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null)
            for ((form, size) in listOf("horizontal" to (LONG to SHORT), "vertical" to (SHORT to LONG))) for ((n, t) in turns.withIndex()) autoreleasepool {
                val file = "$form-$n.mov"; val (w, h) = size; film("$dir/$file", w, h, t); val name = "$form ${t.name}"
                val (src, no) = VideoEngine.info("$dir/$file"); tell(src?.width == w && src.height == h, "$name: mide ${src?.width} × ${src?.height} ${no.orEmpty()}")
                if (src != null) {
                    val c = VideoClip(1, file, 0, src.duration)
                    // La última columna: qué esquinas se tienen que ver, si se sabe sin hacer cuentas.
                    val cases = listOf(
                        Triple("tal cual", VideoEdit(listOf(c)), "RGBY"),
                        Triple("girado y en espejo", VideoEdit(listOf(c.copy(turns = 1, flip = true))), "RBGY"),
                        Triple("ampliado y movido", VideoEdit(listOf(c.copy(fill = true, zoom = 1.5f, cx = 0.2f, cy = 0.8f)), shape = "1:1"), null),
                        Triple("con bandas", VideoEdit(listOf(c), shape = "1:1"), null),
                    )
                    for ((what, edit, must) in cases) {
                        // Con tantos fallos ya se sabe que está mal: no se alarga la prueba.
                        if (bad > 12) break
                        val plain = VideoPlan.of(edit, listOf(src))!!; val color = plain.copy(parts = plain.parts.map { it.copy(color = tint) }); val at = "$name, $what"
                        fun same(where: String, a: Shot?, b: Shot?) {
                            keep("$at · $where sin color", a); keep("$at · $where con color", b)
                            if (a == null || b == null) return tell(false, "$at, $where: no hay imagen (sin color ${a != null}, con color ${b != null})")
                            val sizes = a.w == plain.width && a.h == plain.height && b.w == a.w && b.h == a.h; val apart = a.apart(b)
                            val ok = sizes && apart <= 0.08 && b.light > a.light + 4 && (must == null || a.corners == must && b.corners == must)
                            tell(ok, "$at, $where: ${a.w} × ${a.h} ${a.corners} y ${b.w} × ${b.h} ${b.corners}; distinto ${(apart * 100).roundToInt()} %, luz ${a.light.roundToInt()} y ${b.light.roundToInt()}")
                        }
                        // Como en el editor: se ve sin color, se pone y se quita.
                        val screen = Screen(plain, dir)
                        val before = screen.shot { true }; screen.look(color); val on = screen.shot { before != null && it.light > before.light + 4 }; screen.look(plain); val off = screen.shot { before != null && abs(it.light - before.light) < 2 }; screen.close()
                        same("vista previa", before, on); tell(before != null && off != null && before.apart(off) <= 0.02, "$at, vista previa: al quitar el color vuelve a como estaba")
                        val outs = listOf(plain to "sin", color to "con").map { (p, k) -> val o = "$dir/sale-$k.mp4"; val e = VideoEngine.export(p, dir, o, 2_000_000, { true }, {}); if (e != null) say("DATO $at, exportar $k color: $e"); if (e == null) still(o) else null }
                        same("exportado", outs[0], outs[1])
                    }
                }
            }
            NSFileManager.defaultManager.removeItemAtPath(dir, error = null)
        } catch (e: Throwable) { tell(false, "se ha parado: ${e::class.simpleName} ${e.message}") }
        return bad
    }
}
