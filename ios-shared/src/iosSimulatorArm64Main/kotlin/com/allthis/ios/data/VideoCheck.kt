package com.allthis.ios.data

import com.allthis.ios.ui.PlayerView
import kotlinx.cinterop.*
import platform.AVFoundation.*
import platform.CoreFoundation.*
import platform.CoreGraphics.*
import platform.CoreImage.CIContext
import platform.CoreImage.CIImage
import platform.CoreImage.CIRenderDestination
import platform.CoreImage.startTaskToRender
import platform.CoreMedia.CMSampleBufferGetImageBuffer
import platform.CoreMedia.CMTimeMake
import platform.CoreVideo.*
import platform.Foundation.*
import platform.UIKit.*
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_global_queue
import platform.darwin.dispatch_get_main_queue
import platform.darwin.dispatch_sync
import platform.posix.usleep
import kotlin.math.abs
import kotlin.math.pow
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
        private fun mean(fx: Double, fy: Double): Triple<Int, Int, Int> {
            val x = (fx * w).toInt(); val y = (fy * h).toInt(); val l = (-1..1).flatMap { a -> (-1..1).map { b -> rgb(x + a, y + b) } }
            return Triple(l.sumOf { it.first } / 9, l.sumOf { it.second } / 9, l.sumOf { it.third } / 9)
        }
        /** Rojo, verde y azul de las cuatro esquinas y del fondo gris. */
        val tones: List<Int> get() = listOf(0.1 to 0.1, 0.9 to 0.1, 0.1 to 0.9, 0.9 to 0.9, 0.5 to 0.75).flatMap { (x, y) -> mean(x, y).toList() }
        fun mark(fx: Double, fy: Double): Char {
            val c = mean(fx, fy)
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

    /** Un vídeo de medio segundo que, derecho, mide [w] × [h]. [tag]: qué dice de su color (primarios, curva y matriz), como los de una cámara. */
    private fun film(path: String, w: Int, h: Int, t: Turned, tag: Triple<String?, String?, String?>? = null) {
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
        val into = AVAssetWriterInput.assetWriterInputWithMediaType(AVMediaTypeVideo, outputSettings = mapOf<Any?, Any?>(AVVideoCodecKey to AVVideoCodecTypeH264, AVVideoWidthKey to sw, AVVideoHeightKey to sh) + if (tag != null) mapOf<Any?, Any?>(AVVideoColorPropertiesKey to mapOf<Any?, Any?>(AVVideoColorPrimariesKey to tag.first, AVVideoTransferFunctionKey to tag.second, AVVideoYCbCrMatrixKey to tag.third)) else emptyMap()).apply { setTransform(turn); setExpectsMediaDataInRealTime(false) }
        val feed = AVAssetWriterInputPixelBufferAdaptor.assetWriterInputPixelBufferAdaptorWithAssetWriterInput(into, sourcePixelBufferAttributes = null)
        writer.addInput(into); check(writer.startWriting()) { "no se crea el vídeo: ${writer.error?.localizedDescription}" }; writer.startSessionAtSourceTime(CMTimeMake(0, 30))
        // Añadir un fotograma con el grabador sin sitio cierra la app: se espera un minuto y, si no, se dice por qué.
        for (i in 0 until FRAMES) { var n = 0; while (!into.readyForMoreMediaData && writer.status == AVAssetWriterStatusWriting && n++ < 12_000) usleep(5_000u)
            check(into.readyForMoreMediaData && writer.status == AVAssetWriterStatusWriting) { "el grabador no admite el fotograma $i tras ${n * 5} ms: estado ${writer.status} ${writer.error?.let { "${it.domain} ${it.code}" }.orEmpty()}" }
            check(feed.appendPixelBuffer(b, withPresentationTime = CMTimeMake(i.toLong(), 30))) { "no entra el fotograma $i: ${writer.error?.localizedDescription}" } }
        CVPixelBufferRelease(b); into.markAsFinished(); writer.endSessionAtSourceTime(CMTimeMake(FRAMES.toLong(), 30)); writer.finishWritingWithCompletionHandler { }
        var n = 0; while (writer.status == AVAssetWriterStatusWriting && n++ < 2000) usleep(5_000u); check(writer.status == AVAssetWriterStatusCompleted) { "el vídeo no se termina: ${writer.error?.localizedDescription}" }
    }

    private fun onMain(what: () -> Unit) = dispatch_sync(dispatch_get_main_queue()) { what() }

    /**
     * La vista previa: el mismo reproductor que usa el editor. El fotograma se saca del montaje y del compositor que lleva puestos ese reproductor,
     * con AVAssetImageGenerator. Pedírselo al propio reproductor (AVPlayerItemVideoOutput) falla en el iPhone simulado con el error -12784,
     * también sin color; lo que se ve en la pantalla lo mira aparte [VideoScene].
     */
    private class Screen(private val plan: VideoPlan, dir: String) {
        private var problem: String? = null; private lateinit var p: VideoPlayerIos
        init { onMain { p = VideoPlayerIos({}, {}, { problem = it }); p.load(plan, dir, middle) } }
        fun look(q: VideoPlan) = onMain { p.look(q) }
        fun shot(say: (String) -> Unit): Shot? {
            var item: AVPlayerItem? = null; var n = 0
            while (item == null && problem == null && n++ < 200) { onMain { item = p.player.currentItem?.takeIf { it.status == AVPlayerItemStatusReadyToPlay } }; if (item == null) usleep(50_000u) }
            val i = item ?: run { say("DATO el reproductor no está listo: ${problem ?: "sin respuesta"}"); return null }
            val g = AVAssetImageGenerator.assetImageGeneratorWithAsset(i.asset).apply { setVideoComposition(i.videoComposition); setRequestedTimeToleranceBefore(CMTimeMake(0, 1)); setRequestedTimeToleranceAfter(CMTimeMake(0, 1)) }
            return memScoped {
                val e = alloc<ObjCObjectVar<NSError?>>(); val c = g.copyCGImageAtTime(CMTimeMake(middle, VideoTime.SECOND.toInt()), actualTime = null, error = e.ptr)
                if (c == null) { say("DATO sin fotograma del montaje: ${e.value?.localizedDescription}"); null } else shot(c).also { CGImageRelease(c) }
            }
        }
        fun close() = onMain { p.release() }
    }

    /** Lo que se ve en la pantalla: la vista y el reproductor del editor, para que la prueba les haga una foto. */
    class VideoScene internal constructor(private val plain: VideoPlan, dir: String) {
        private var problem: String? = null
        private val p = VideoPlayerIos({}, {}, { problem = it })
        private val surface = PlayerView(p.player)
        val view: UIView get() = surface
        init { p.load(plain, dir, middle) }
        /** Como si iOS no hubiera podido dibujar: el mismo aviso que da el sistema. El editor tiene que preparar la vista otra vez. */
        fun fail() { first = p.player.currentItem; NSNotificationCenter.defaultCenter.postNotificationName(AVPlayerItemFailedToPlayToEndTimeNotification, `object` = first) }
        private var first: AVPlayerItem? = null
        /** Con «!=»: Kotlin envuelve de nuevo cada objeto de iOS, y «!==» diría siempre que es otro. */
        val recovered: Boolean get() = first != null && p.player.currentItem.let { it != null && it != first } && state == "LISTO"
        /** Veces que se ha preparado otra vez: con el fallo provocado sin pulsar, son fallos de iOS que el editor ha tapado. */
        val redone: Int get() = p.redone
        fun color(on: Boolean) = p.look(if (on) plain.copy(parts = plain.parts.map { it.copy(color = tint) }) else plain)
        val state: String get() = when {
            problem != null -> "ERROR $problem ${p.fault().orEmpty()}"
            // Listo del todo: con el primer fotograma ya puesto en la pantalla, que llega después.
            p.player.currentItem?.status == AVPlayerItemStatusReadyToPlay && surface.layer.sublayers.orEmpty().any { (it as? AVPlayerLayer)?.readyForDisplay == true } -> "LISTO"
            else -> "ESPERA"
        }
        fun close() = p.release()
    }

    /** Prepara el vídeo [n] fuera del hilo principal y entrega su escena en el principal; null y el motivo si no se puede. */
    fun scene(n: Int, done: (VideoScene?, String) -> Unit) {
        val (w, h, t) = listOf(Triple(LONG, SHORT, 0), Triple(SHORT, LONG, 1), Triple(LONG, SHORT, 3), Triple(SHORT, LONG, 4))[n]
        dispatch_async(dispatch_get_global_queue(0, 0u)) {
            var plan: VideoPlan? = null; var why = ""; val dir = NSTemporaryDirectory().trimEnd('/') + "/prueba-escena"
            try {
                NSFileManager.defaultManager.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null); film("$dir/escena-$n.mov", w, h, turns[t])
                val (src, no) = VideoEngine.info("$dir/escena-$n.mov"); if (src == null) why = no.orEmpty() else plan = VideoPlan.of(VideoEdit(listOf(VideoClip(1, "escena-$n.mov", 0, src.duration))), listOf(src))
            } catch (e: Throwable) { why = "${e::class.simpleName} ${e.message}" }
            dispatch_async(dispatch_get_main_queue()) { done(plan?.let { VideoScene(it, dir) }, why) }
        }
    }

    private fun still(path: String): Shot? {
        val g = AVAssetImageGenerator.assetImageGeneratorWithAsset(AVURLAsset.URLAssetWithURL(NSURL.fileURLWithPath(path), options = null)).apply { setAppliesPreferredTrackTransform(true) }
        val c = g.copyCGImageAtTime(CMTimeMake(middle, VideoTime.SECOND.toInt()), actualTime = null, error = null) ?: return null
        return shot(c).also { CGImageRelease(c) }
    }

    /** El brillo (Y) guardado en el archivo, en el fondo gris, sin que nadie lo convierta: 16 es negro y 235 blanco. */
    private fun luma(path: String): Int? {
        val a = AVURLAsset.URLAssetWithURL(NSURL.fileURLWithPath(path), options = null); val v = a.tracksWithMediaType(AVMediaTypeVideo).firstOrNull() as? AVAssetTrack ?: return null
        val out = AVAssetReaderTrackOutput.assetReaderTrackOutputWithTrack(v, outputSettings = mapOf<Any?, Any?>(CFBridgingRelease(CFRetain(kCVPixelBufferPixelFormatTypeKey)) to kCVPixelFormatType_420YpCbCr8BiPlanarVideoRange.toLong()))
        val r = AVAssetReader.assetReaderWithAsset(a, error = null) ?: return null; r.addOutput(out); if (!r.startReading()) return null
        val s = out.copyNextSampleBuffer(); val b = s?.let { CMSampleBufferGetImageBuffer(it) }
        val y = b?.let { CVPixelBufferLockBaseAddress(it, kCVPixelBufferLock_ReadOnly)
            // Abajo en el centro no hay ni letras ni esquinas.
            val p = CVPixelBufferGetBaseAddressOfPlane(it, 0u)!!.reinterpret<ByteVar>()[(CVPixelBufferGetHeight(it).toLong() * 3 / 4) * CVPixelBufferGetBytesPerRowOfPlane(it, 0u).toLong() + CVPixelBufferGetWidth(it).toLong() / 2].toInt() and 255
            CVPixelBufferUnlockBaseAddress(it, kCVPixelBufferLock_ReadOnly); p }
        s?.let { CFRelease(it) }; r.cancelReading(); return y
    }

    /**
     * Poner color sin mover ningún mando no puede aclarar ni oscurecer: el compositor propio tiene que dar lo mismo que el de Apple. En 52199583273 el
     * mismo gris se vio en pantalla a 108 con uno y a 127 con el otro.
     */
    private fun sameTone(name: String, plain: VideoPlan, dir: String, say: (String) -> Unit, tell: (Boolean, String) -> Unit) {
        val own = plain.copy(parts = plain.parts.map { it.copy(color = PhotoEdit()) })
        val seen = listOf(plain, own).map { p -> val s = Screen(p, dir); s.shot(say).also { s.close() } }; val lights = seen.map { it?.light }
        val files = listOf(plain to "apple", own to "propio").map { (p, k) -> val o = "$dir/tono-$k.mp4"; VideoEngine.export(p, dir, o, 2_000_000, null, { true }, {})?.let { say("DATO $name, exportar con el compositor $k: $it") }; o }
        val stills = files.map(::still); val said = stills.map { it?.light }; val kept = files.map(::luma)
        fun near(l: List<Number?>, by: Double) = l.all { it != null } && abs(l[0]!!.toDouble() - l[1]!!.toDouble()) <= by
        // El brillo medio puede cuadrar con los colores cambiados: también se comparan rojo, verde y azul en cinco sitios.
        fun hues(where: String, l: List<Shot?>) { val (a, b) = l.map { it?.tones }; tell(a != null && b != null && a.zip(b).all { (x, y) -> abs(x - y) <= 6 }, "$name, mismos colores $where: $a y $b") }
        hues("en la vista previa", seen); hues("exportado", stills)
        // Con ajustes de verdad: la cuenta común sobre lo que da el de Apple. Uno solo con la matriz y otro también con la tabla de color.
        // La imagen que se lee aquí ya está pasada a sRGB, y los ajustes actúan sobre lo guardado (Rec. 709, que iOS lee con una curva de 1,961): se va y se
        // vuelve. Sin eso salían hasta 9 de diferencia (52248110264); con eso, 3.
        fun kept709(s: Float) = (if (s <= 0.04045f) s / 12.92f else ((s + 0.055f) / 1.055f).pow(2.4f)).pow(1 / 1.961f)
        fun shown(v: Float) = v.pow(1.961f).let { if (it <= 0.0031308f) it * 12.92f else 1.055f * it.pow(1 / 2.4f) - 0.055f }
        for ((what, e) in listOf("exposición" to tint, "contraste e intensidad" to PhotoEdit(contrast = 0.3f, tone = PhotoTone(vibrance = 0.6f)))) {
            val must = seen[0]?.tones?.chunked(3)?.flatMap { c -> val m = PhotoColor.first(e); val v = c.map { kept709(it / 255f) }; val out = FloatArray(3)
                for (i in 0..2) out[i] = (m[i * 5] * v[0] + m[i * 5 + 1] * v[1] + m[i * 5 + 2] * v[2] + m[i * 5 + 4]).coerceIn(0f, 1f)
                ToneMap.of(e)?.apply(out[0], out[1], out[2], out); out.map { (shown(it) * 255).roundToInt() } }
            val s = Screen(plain.copy(parts = plain.parts.map { it.copy(color = e) }), dir); val got = s.shot(say)?.tones; s.close()
            tell(must != null && got != null && must.zip(got).all { (x, y) -> abs(x - y) <= 5 }, "$name, $what: tenía que dar $must y da $got")
        }
        tell(near(lights, 2.0), "$name, mismo tono en la vista previa: luz ${lights.map { it?.roundToInt() }}")
        tell(near(said, 2.0) && near(kept, 2.0), "$name, mismo tono exportado: luz ${said.map { it?.roundToInt() }}, brillo guardado $kept")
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
            // De paso, lo que solo se ve en iOS: un nombre con tildes vuelve del disco siendo el mismo para CleanThis, se haya escrito como se haya escrito.
            for ((how, word) in listOf("juntas" to "N\u00F3mina y contrase\u00F1a", "separadas" to "No\u0301mina y contrasen\u0303a")) {
                val at = "$dir/tildes-$how"; val wrote = AppDisk.writeText("$at/$word.txt", "x"); val names = AppDisk.list(at).map { it.path.substringAfterLast('/').removeSuffix(".txt") }
                tell(wrote && names.map(AppDisk::composed) == listOf("N\u00F3mina y contrase\u00F1a"), "tildes $how: escrito $wrote, ${names.size} archivo, vuelve igual ${names == listOf(word)}, letras ${names.map { it.length }}")
            }
            for ((called, tag) in listOf("709" to Triple(AVVideoColorPrimaries_ITU_R_709_2, AVVideoTransferFunction_ITU_R_709_2, AVVideoYCbCrMatrix_ITU_R_709_2), "601" to Triple(AVVideoColorPrimaries_SMPTE_C, AVVideoTransferFunction_ITU_R_709_2, AVVideoYCbCrMatrix_ITU_R_601_4))) {
                film("$dir/color-$called.mov", LONG, SHORT, turns[0], tag); val (marked, why) = VideoEngine.info("$dir/color-$called.mov")
                if (marked == null) tell(false, "vídeo $called: no se abre ${why.orEmpty()}") else sameTone("vídeo $called", VideoPlan.of(VideoEdit(listOf(VideoClip(1, "color-$called.mov", 0, marked.duration))), listOf(marked))!!, dir, say, ::tell)
            }
            for ((form, size) in listOf("horizontal" to (LONG to SHORT), "vertical" to (SHORT to LONG))) for ((n, t) in turns.withIndex()) autoreleasepool {
                val file = "$form-$n.mov"; val (w, h) = size; film("$dir/$file", w, h, t); val name = "$form ${t.name}"
                val (src, no) = VideoEngine.info("$dir/$file"); tell(src?.width == w && src.height == h, "$name: mide ${src?.width} × ${src?.height} ${no.orEmpty()}")
                if (src != null) {
                    val c = VideoClip(1, file, 0, src.duration)
                    if (n == 0) sameTone(name, VideoPlan.of(VideoEdit(listOf(c)), listOf(src))!!, dir, say, ::tell)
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
                        val before = screen.shot(say); screen.look(color); val on = screen.shot(say); screen.look(plain); val off = screen.shot(say); screen.close()
                        same("vista previa", before, on); tell(before != null && off != null && before.apart(off) <= 0.02 && abs(before.light - off.light) < 2, "$at, vista previa: al quitar el color vuelve a como estaba")
                        val outs = listOf(plain to "sin", color to "con").map { (p, k) -> val o = "$dir/sale-$k.mp4"; val e = VideoEngine.export(p, dir, o, 2_000_000, null, { true }, {}); if (e != null) say("DATO $at, exportar $k color: $e"); if (e == null) still(o) else null }
                        same("exportado", outs[0], outs[1])
                    }
                }
            }
            NSFileManager.defaultManager.removeItemAtPath(dir, error = null)
        } catch (e: Throwable) { tell(false, "se ha parado: ${e::class.simpleName} ${e.message}") }
        return bad
    }
}
