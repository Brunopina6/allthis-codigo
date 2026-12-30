package com.allthis.ios.data

import kotlinx.cinterop.CValue
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.autoreleasepool
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import platform.AVFoundation.AVAsynchronousVideoCompositionRequest
import platform.CoreGraphics.CGAffineTransform
import platform.CoreGraphics.CGAffineTransformConcat
import platform.CoreGraphics.CGAffineTransformMake
import platform.CoreGraphics.CGAffineTransformMakeRotation
import platform.CoreGraphics.CGAffineTransformMakeScale
import platform.CoreGraphics.CGAffineTransformMakeTranslation
import platform.CoreGraphics.CGRect
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.CoreImage.CIColor
import platform.CoreImage.CIContext
import platform.CoreImage.CIFilter
import platform.CoreImage.CIImage
import platform.CoreImage.CIRenderDestination
import platform.CoreImage.CIVector
import platform.CoreImage.filterWithName
import platform.CoreImage.kCIContextCacheIntermediates
import platform.CoreImage.kCIContextWorkingColorSpace
import platform.CoreImage.kCIFormatBGRA8
import platform.CoreImage.kCIImageColorSpace
import platform.CoreImage.startTaskToRender
import platform.CoreVideo.CVImageBufferRef
import platform.CoreVideo.CVPixelBufferGetHeight
import platform.CoreVideo.CVPixelBufferGetWidth
import platform.CoreVideo.CVPixelBufferRelease
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSLock
import platform.Foundation.NSNull
import platform.Foundation.dataWithBytes
import kotlin.math.PI
import kotlin.native.runtime.GC
import kotlin.native.runtime.NativeRuntimeApi
import kotlin.math.roundToInt

/**
 * El color de los vídeos necesita un compositor propio (AVVideoCompositing, iOS 7). La clase tiene que ser de Swift, `VideoPainter.swift`
 * (en `iosApp/`), que se registra aquí al arrancar la app: solo recibe cada fotograma y se lo pasa a [VideoJob.paint].
 */
interface NativeVideoPainter {
    /** Una instrucción de composición (AVVideoCompositionInstructionProtocol) para [job]. */
    fun instruction(job: VideoJob): Any
    /** Pone el compositor en [composition], un AVMutableVideoComposition. */
    fun install(composition: Any)
}

object VideoPainterBridge {
    var impl: NativeVideoPainter? = null
}

/** Lo pintado que Kotlin todavía no ha soltado, de todos los vídeos a la vez. Recoger no espera: sigue en su propio hilo. */
@OptIn(NativeRuntimeApi::class)
internal object VideoTrash { private val waste = VideoWaste(VideoWaste.MOST)
    fun add(bytes: Long) { if (waste.add(bytes)) GC.schedule() } }

/** Las tablas de color de un montaje. Cada una son 4 MB, y al mover un mando se pide una nueva a cada paso: se guardan solo las últimas, las que caben en un tramo y el siguiente. */
internal class VideoPasses {
    private val lock = NSLock()
    private val made = VideoReserve<PhotoEdit, ColorPass>(2 * (2 + VideoTop.TOGETHER)) { ColorPass(PhotoColor.first(it), ToneMap.of(it)) }
    fun get(e: PhotoEdit): ColorPass { lock.lock(); try { return made[e] } finally { lock.unlock() } }
}

/** Los dibujos de las capas en un montaje de [width] × [height]. Uno a pantalla completa en 4K son 33 MB: se guardan solo los dos últimos, el de ahora y el siguiente. */
@OptIn(ExperimentalForeignApi::class)
internal class VideoStamps(private val draw: VideoDraw, private val width: Int, private val height: Int) {
    /** [image]: null si no hay nada que poner. */
    class Made(val image: CIImage?)
    private val lock = NSLock()
    private val made = VideoReserve<List<Int>, Made>(2) { ids -> val s = draw(ids, width, height) ?: throw IllegalStateException("capas"); Made(if (s.px.isEmpty()) null else image(s)) }
    /** Null si no se ha podido dibujar. */
    fun get(ids: List<Int>): Made? { lock.lock(); try { return made[ids] } catch (_: Throwable) { return null } finally { lock.unlock() } }
    private fun image(s: VideoStamp): CIImage {
        // La copia de Kotlin ya no hace falta en cuanto la tiene iOS; la de iOS, cuando deje de estar entre las dos últimas.
        VideoTrash.add(s.px.size * 2L)
        val data = s.px.usePinned { NSData.dataWithBytes(it.addressOf(0), s.px.size.toULong()) }
        // Sin espacio de color, como los fotogramas: los valores ya son los de un vídeo. La primera fila de la memoria es la de arriba, y Core Image cuenta desde abajo.
        return CIImage.imageWithBitmapData(data, bytesPerRow = (s.w * 4).toULong(), size = CGSizeMake(s.w.toDouble(), s.h.toDouble()), format = kCIFormatBGRA8, colorSpace = null).imageByApplyingTransform(CGAffineTransformMakeTranslation(s.x.toDouble(), (height - s.y - s.h).toDouble()))
    }
}

/** Un vídeo de encima dentro de un tramo: su pista y cómo se pone derecho y en su sitio, sin girar. */
@OptIn(ExperimentalForeignApi::class)
internal class VideoTopJob(val track: Int, val top: VideoPlan.Top, val put: CValue<CGAffineTransform>, val wide: Double, val tall: Double)

/** Un trozo de abajo: su pista y cómo se pone derecho y en su sitio. */
@OptIn(ExperimentalForeignApi::class)
internal class VideoBase(val track: Int, val part: VideoPlan.Part, val put: CValue<CGAffineTransform>, val wide: Double, val tall: Double)

/**
 * Pintar un trozo: su imagen, colocada con [put] (la misma matriz que usa el compositor de Apple, contando desde arriba), con su color y
 * sobre negro. [wide] y [tall]: lo que mide la imagen para [put]. [next]: los colores que harán falta después. [leaving]: durante una transición, el trozo que sale. [tops]: los vídeos que van encima, de atrás hacia delante; por debajo de las capas. [ids]: las capas que van encima durante todo este tramo, que puede ser solo una parte del trozo; [nextIds], las del siguiente. PENDIENTE de comprobar en un iPhone: en Windows solo se compila.
 */
@OptIn(ExperimentalForeignApi::class)
class VideoJob internal constructor(private val track: Int, private val part: VideoPlan.Part, private val width: Int, private val height: Int, private val put: CValue<CGAffineTransform>, private val wide: Double, private val tall: Double, private val color: PhotoEdit?, private val next: List<PhotoEdit>, private val passes: VideoPasses, private val shot: VideoShot, private val nextIds: List<Int>, private val stamps: VideoStamps?, private val tops: List<VideoTopJob>, private val leaving: VideoBase? = null, /** Lo que dura un fotograma. */ private val frame: Long = 0) {
    /** Las pistas que hacen falta: AVFoundation no entrega las demás. */
    val tracks: List<Int> get() = (tops.map { it.track } + listOfNotNull(leaving?.track) + track).distinct()
    /** La imagen se mueve aunque los vídeos estén quietos: iOS no puede ahorrarse ningún fotograma. */
    val moves: Boolean get() = leaving != null
    /** Cuándo empieza y cuánto dura, en 1/[scale] de segundo. */
    val start: Long get() = shot.start
    val length: Long get() = shot.length
    val scale: Int get() = VideoTime.SECOND.toInt()

    /** [request]: un AVAsynchronousVideoCompositionRequest. Lo termina siempre, bien o con error. */
    fun paint(request: Any) = autoreleasepool {
        val r = request as? AVAsynchronousVideoCompositionRequest ?: return@autoreleasepool
        // «new» en el nombre: hay que soltarlo.
        val to = r.renderContext.newPixelBuffer() ?: return@autoreleasepool r.finishWithError(failed(1))
        val w = CVPixelBufferGetWidth(to).toDouble(); val h = CVPixelBufferGetHeight(to).toDouble(); val frame = CGRectMake(0.0, 0.0, w, h)
        val black = CIImage.imageWithColor(CIColor.blackColor)
        var sources = 0L; fun image(b: CVImageBufferRef): CIImage { sources += CVPixelBufferGetWidth(b).toLong() * CVPixelBufferGetHeight(b).toLong(); return CIImage.imageWithCVPixelBuffer(b, options = raw) }
        // Sin fotograma, negro: lo mismo que hace el compositor de Apple.
        fun floor(b: VideoBase, dye: PhotoEdit?) = r.sourceFrameByTrackID(b.track)?.let { placed(image(it), b.part, b.put, b.wide, b.tall, 0f, w / width, h / height) }?.let { dye?.let(passes::get)?.on(it) ?: it }?.imageByCompositingOverImage(black) ?: black
        val mine = floor(VideoBase(track, part, put, wide, tall), color); val pass = part.pass
        // La mitad de un fotograma más: la primera imagen ya no es solo la que sale, ni la última solo la que entra.
        val base = if (leaving == null || pass == null) mine else crossed(floor(leaving, leaving.part.color).imageByCroppingToRect(frame), mine.imageByCroppingToRect(frame), pass.step(((ticks(r.compositionTime) - part.start + this@VideoJob.frame / 2) / pass.length.toDouble()).toFloat(), (w / h).toFloat()), w, h)
        val img = tops.fold(base) { under, t -> r.sourceFrameByTrackID(t.track)?.let { above(t, image(it), w / width, h / height) }?.let { mixed(it, under, t.top.mix) } ?: under }
        // Encima de todo y sin el color del trozo: un texto sale como se ha elegido.
        val top = if (stamps == null || shot.ids.isEmpty()) null else stamps.get(shot.ids) ?: run { CVPixelBufferRelease(to); return@autoreleasepool r.finishWithError(failed(4)) }
        val whole = top?.image?.let { val s = if (w == width.toDouble() && h == height.toDouble()) it else it.imageByApplyingTransform(CGAffineTransformMakeScale(w / width, h / height)); s.imageByCompositingOverImage(img) } ?: img
        // CIRenderDestination (iOS 11) dice si ha podido dibujar; «render» a secas no, y se daría por bueno un fotograma estropeado.
        // «flipped»: la primera fila de la memoria es la de arriba, como en cualquier fotograma. Con false es la de abajo (CIRenderDestination.h) y
        // el vídeo sale del revés: pasó en la 0.18.0 (21). VideoCheck.kt lo comprueba con vídeos de verdad en el iPhone simulado.
        val dest = CIRenderDestination(pixelBuffer = to).apply { setColorSpace(null); setFlipped(true) }
        val drawn = context.startTaskToRender(whole.imageByCroppingToRect(frame), toDestination = dest, error = null)?.waitUntilCompletedAndReturnError(null) != null
        if (drawn) r.finishWithComposedVideoFrame(to) else r.finishWithError(failed(3))
        CVPixelBufferRelease(to); VideoTrash.add(VideoWaste.frame(w.toLong(), h.toLong(), sources))
        // Ya entregado este fotograma, se prepara lo del trozo siguiente: si no, el primero suyo llegaría tarde.
        next.forEach { passes.get(it) }; if (nextIds.isNotEmpty()) stamps?.get(nextIds)
    }

    /** Los dos trozos a la vez, como dice [s]. [old] y [new] ocupan justo la imagen, de [w] × [h]. Lo mismo que [PassPaint], con Core Image. */
    private fun crossed(old: CIImage, new: CIImage, s: PassStep, w: Double, h: Double): CIImage {
        val frame = CGRectMake(0.0, 0.0, w, h); fun CIImage.whole(name: String, how: Map<Any?, Any?>) = imageByClampingToExtent().imageByApplyingFilter(name, withInputParameters = how).imageByCroppingToRect(frame)
        val back = CIImage.imageWithColor(CIColor.blackColor).imageByCroppingToRect(frame)
        val under = s.under?.let { side(if (s.fresh) old else new, it, w, h) }?.imageByCompositingOverImage(back) ?: back
        var img = (s.over?.let { side(if (s.fresh) new else old, it, w, h) }?.imageByCompositingOverImage(under) ?: under).imageByCroppingToRect(frame)
        if (s.dots * w >= 2) img = img.whole("CIPixellate", mapOf("inputCenter" to CIVector.vectorWithX(w / 2, Y = h / 2), "inputScale" to s.dots * w))
        if (s.blur * w >= 0.5) img = img.whole("CIGaussianBlur", mapOf("inputRadius" to s.blur * w))
        if (s.smear * w >= 0.5) img = img.whole("CIMotionBlur", mapOf("inputRadius" to s.smear * w, "inputAngle" to if (s.way.x != 0) 0.0 else PI / 2))
        if (s.veil <= 0f) return img
        val v = s.veil.toDouble(); val c = if (s.white) 1.0 else 0.0; return CIImage.imageWithColor(CIColor.colorWithRed(c, green = c, blue = c, alpha = v)).imageByCroppingToRect(frame).imageByCompositingOverImage(img)
    }

    /** Uno de los dos, movido y recortado. Las medidas de [q] cuentan desde arriba; Core Image, desde abajo. Null si no se ve. */
    private fun side(img: CIImage, q: PassSide, w: Double, h: Double): CIImage? {
        val frame = CGRectMake(0.0, 0.0, w, h); var out = img
        if (q.scale != 1f || q.angle != 0f || q.dx != 0f || q.dy != 0f) { var m = CGAffineTransformMakeTranslation(-w / 2, -h / 2)
            if (q.scale != 1f) m = CGAffineTransformConcat(m, CGAffineTransformMakeScale(q.scale.toDouble(), q.scale.toDouble())); if (q.angle != 0f) m = CGAffineTransformConcat(m, CGAffineTransformMakeRotation(-q.angle * PI / 180))
            out = out.imageByApplyingTransform(CGAffineTransformConcat(m, CGAffineTransformMakeTranslation(w / 2 + (q.dx * w).roundToInt(), h / 2 - (q.dy * h).roundToInt()))).imageByCroppingToRect(frame) }
        q.boxes?.let { l -> val from = out; out = l.map { b ->
            // A píxeles enteros: si no, entre dos seguidos quedaría una raya.
            val x0 = (b.l * w).roundToInt(); val x1 = (b.r * w).roundToInt(); val y0 = (h - b.b * h).roundToInt(); val y1 = (h - b.t * h).roundToInt()
            val slid = if (b.slip == 0f) from else from.imageByClampingToExtent().imageByApplyingTransform(CGAffineTransformMakeTranslation((b.slip * w).roundToInt().toDouble(), 0.0))
            slid.imageByCroppingToRect(CGRectMake(x0.toDouble(), y0.toDouble(), (x1 - x0).toDouble(), (y1 - y0).toDouble())).let { if (b.dx == 0f && b.dy == 0f) it else it.imageByApplyingTransform(CGAffineTransformMakeTranslation((b.dx * w).roundToInt().toDouble(), -(b.dy * h).roundToInt().toDouble())) }
        }.ifEmpty { return null }.reduce { a, b -> b.imageByCompositingOverImage(a) }.imageByCroppingToRect(frame) }
        q.ring?.let { val rad = it * kotlin.math.sqrt(w * w + h * h) / 2; if (rad < 1) return null
            val mask = CIFilter.filterWithName("CIRadialGradient", withInputParameters = mapOf<Any?, Any?>("inputCenter" to CIVector.vectorWithX(w / 2, Y = h / 2), "inputRadius0" to rad - 1, "inputRadius1" to rad + 1, "inputColor0" to CIColor.whiteColor, "inputColor1" to CIColor.clearColor))?.outputImage?.imageByCroppingToRect(frame) ?: return out
            out = out.imageByApplyingFilter("CISourceInCompositing", withInputParameters = mapOf<Any?, Any?>("inputBackgroundImage" to mask)) }
        return if (q.alpha >= 1f) out else if (q.alpha <= 0f) null else out.imageByApplyingFilter("CIColorMatrix", withInputParameters = mapOf<Any?, Any?>("inputAVector" to CIVector.vectorWithX(0.0, Y = 0.0, Z = 0.0, W = q.alpha.toDouble())))
    }

    /** Con la imagen de debajo. Los filtros de mezcla cuentan con la transparencia: donde no hay vídeo, queda lo de debajo. */
    private fun mixed(img: CIImage, under: CIImage, mix: TopMix): CIImage { val name = when (mix) {
            TopMix.NORMAL -> return img.imageByCompositingOverImage(under)
            TopMix.MULTIPLY -> "CIMultiplyBlendMode"; TopMix.SCREEN -> "CIScreenBlendMode"; TopMix.OVERLAY -> "CIOverlayBlendMode"; TopMix.SOFT -> "CISoftLightBlendMode"
            TopMix.DARKEN -> "CIDarkenBlendMode"; TopMix.LIGHTEN -> "CILightenBlendMode"; TopMix.DIFFERENCE -> "CIDifferenceBlendMode" }
        return img.imageByApplyingFilter(name, withInputParameters = mapOf<Any?, Any?>("inputBackgroundImage" to under)) }

    /** Un rectángulo de esquinas redondas, [by] más adentro que [box]. CIRoundedRectangleGenerator, iOS 13. */
    private fun round(box: CValue<CGRect>, by: Double, corner: Double, color: CIColor): CIImage? { val r = box.useContents { CGRectMake(origin.x + by, origin.y + by, maxOf(1.0, size.width - 2 * by), maxOf(1.0, size.height - 2 * by)) }
        return CIFilter.filterWithName("CIRoundedRectangleGenerator", withInputParameters = mapOf<Any?, Any?>("inputExtent" to CIVector.vectorWithCGRect(r), "inputRadius" to maxOf(0.0, corner - by), "inputColor" to color))?.outputImage }

    /** [img], sin girar todavía, con su marco y sus esquinas. */
    private fun framed(img: CIImage, t: VideoPlan.Top, k: Double): CIImage { val box = img.extent; val b = t.border * k; val c = t.corner * k; val hole = round(box, b, c, CIColor.whiteColor) ?: return img
        val cut = img.imageByApplyingFilter("CISourceInCompositing", withInputParameters = mapOf<Any?, Any?>("inputBackgroundImage" to hole)); if (b <= 0) return cut
        fun part(n: Int) = ((t.ink shr n) and 255) / 255.0
        return round(box, 0.0, c, CIColor.colorWithRed(part(16), green = part(8), blue = part(0)))?.let(cut::imageByCompositingOverImage) ?: cut }

    /** Un vídeo de encima, con su color, su marco y su opacidad. */
    private fun above(t: VideoTopJob, src: CIImage, kx: Double, ky: Double): CIImage {
        // Con marco, primero derecho y con él puesto, y después se gira todo junto.
        val bare = t.top.border <= 0f && t.top.corner <= 0f; val img = placed(src, t.top.part, t.put, t.wide, t.tall, if (bare) t.top.angle else 0f, kx, ky)
        val dyed = (t.top.part.color?.let(passes::get)?.on(img)?.imageByCroppingToRect(img.extent) ?: img).let { if (bare) it else { val f = framed(it, t.top, minOf(kx, ky)); if (t.top.angle == 0f) f else f.imageByApplyingTransform(spin(t.top.part, t.top.angle, kx, ky), highQualityDownsample = true) } }
        return if (t.top.alpha >= 1f) dyed else dyed.imageByApplyingFilter("CIColorMatrix", withInputParameters = mapOf<Any?, Any?>("inputAVector" to CIVector.vectorWithX(0.0, Y = 0.0, Z = 0.0, W = t.top.alpha.toDouble())))
    }

    /** Girar sobre su centro. Contando desde abajo, a la derecha es hacia atrás. */
    private fun spin(part: VideoPlan.Part, angle: Float, kx: Double, ky: Double): CValue<CGAffineTransform> { val cx = (part.x + part.w / 2) * kx; val cy = (height - part.y - part.h / 2) * ky
        return CGAffineTransformConcat(CGAffineTransformConcat(CGAffineTransformMakeTranslation(-cx, -cy), CGAffineTransformMakeRotation(-angle * PI / 180)), CGAffineTransformMakeTranslation(cx, cy)) }

    private fun placed(src: CIImage, part: VideoPlan.Part, put: CValue<CGAffineTransform>, wide: Double, tall: Double, angle: Float, kx: Double, ky: Double): CIImage {
        // Core Image cuenta desde abajo y la matriz desde arriba: se da la vuelta antes y después. Con píxeles que no son cuadrados, el
        // fotograma puede no medir lo que dice la pista: se lleva a su medida.
        val up = src.extent.useContents { val sx = wide / size.width; val sy = tall / size.height; CGAffineTransformConcat(CGAffineTransformMake(sx, 0.0, 0.0, -sy, -origin.x * sx, tall + origin.y * sy), put) }
        val t = CGAffineTransformConcat(up, CGAffineTransformMake(kx, 0.0, 0.0, -ky, 0.0, height * ky))
        // Girado, el borde lo suaviza Core Image.
        if (angle != 0f) return src.imageByApplyingTransform(CGAffineTransformConcat(t, spin(part, angle, kx, ky)), highQualityDownsample = true)
        // El borde se prolonga y se corta a píxeles enteros: si no, queda una raya mezclada con el negro.
        val a = (part.x * kx).roundToInt(); val b = ((part.x + part.w) * kx).roundToInt(); val lo = ((height - part.y - part.h) * ky).roundToInt(); val hi = ((height - part.y) * ky).roundToInt()
        return src.imageByClampingToExtent().imageByApplyingTransform(t, highQualityDownsample = true).imageByCroppingToRect(CGRectMake(a.toDouble(), lo.toDouble(), (b - a).toDouble(), (hi - lo).toDouble()))
    }

    private companion object {
        fun failed(code: Long) = NSError.errorWithDomain("AllThis.video", code = code, userInfo = null)
        /**
         * Sin gestión de color (NSNull en el fotograma y en el contexto, y ningún espacio en el destino): AVFoundation entrega y recoge Rec. 709, y los
         * ajustes actúan sobre esos mismos valores. Pasando por sRGB, la ida y la vuelta no casaban: poner color sin tocar nada subía el brillo guardado
         * de 109 a 124 (52231590266). VideoCheck.kt lo compara con el compositor de Apple. Sin guardar pasos intermedios: cada fotograma es distinto.
         */
        val context: CIContext by lazy { CIContext.contextWithOptions(mapOf<Any?, Any?>(kCIContextWorkingColorSpace to NSNull(), kCIContextCacheIntermediates to false)) }
        val raw = mapOf<Any?, Any?>(kCIImageColorSpace to NSNull())
    }
}
