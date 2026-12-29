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
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.CoreImage.CIColor
import platform.CoreImage.CIContext
import platform.CoreImage.CIImage
import platform.CoreImage.CIRenderDestination
import platform.CoreImage.CIVector
import platform.CoreImage.kCIContextCacheIntermediates
import platform.CoreImage.kCIContextWorkingColorSpace
import platform.CoreImage.kCIFormatBGRA8
import platform.CoreImage.kCIImageColorSpace
import platform.CoreImage.startTaskToRender
import platform.CoreVideo.CVPixelBufferGetHeight
import platform.CoreVideo.CVPixelBufferGetWidth
import platform.CoreVideo.CVPixelBufferRelease
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSLock
import platform.Foundation.NSNull
import platform.Foundation.dataWithBytes
import kotlin.math.PI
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

/** Las tablas de color de un montaje. Cada una son 4 MB, y al mover un mando se pide una nueva a cada paso: se guardan solo las últimas, las que caben en un tramo y el siguiente. */
internal class VideoPasses {
    private val lock = NSLock()
    private val made = VideoReserve<PhotoEdit, ColorPass>(2 * (1 + VideoTop.TOGETHER)) { ColorPass(PhotoColor.first(it), ToneMap.of(it)) }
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
        val data = s.px.usePinned { NSData.dataWithBytes(it.addressOf(0), s.px.size.toULong()) }
        // Sin espacio de color, como los fotogramas: los valores ya son los de un vídeo. La primera fila de la memoria es la de arriba, y Core Image cuenta desde abajo.
        return CIImage.imageWithBitmapData(data, bytesPerRow = (s.w * 4).toULong(), size = CGSizeMake(s.w.toDouble(), s.h.toDouble()), format = kCIFormatBGRA8, colorSpace = null).imageByApplyingTransform(CGAffineTransformMakeTranslation(s.x.toDouble(), (height - s.y - s.h).toDouble()))
    }
}

/** Un vídeo de encima dentro de un tramo: su pista y cómo se pone derecho y en su sitio, sin girar. */
@OptIn(ExperimentalForeignApi::class)
internal class VideoTopJob(val track: Int, val top: VideoPlan.Top, val put: CValue<CGAffineTransform>, val wide: Double, val tall: Double)

/**
 * Pintar un trozo: su imagen, colocada con [put] (la misma matriz que usa el compositor de Apple, contando desde arriba), con su color y
 * sobre negro. [wide] y [tall]: lo que mide la imagen para [put]. [next]: los colores que harán falta después. [tops]: los vídeos que van encima, de atrás hacia delante; por debajo de las capas. [ids]: las capas que van encima durante todo este tramo, que puede ser solo una parte del trozo; [nextIds], las del siguiente. PENDIENTE de comprobar en un iPhone: en Windows solo se compila.
 */
@OptIn(ExperimentalForeignApi::class)
class VideoJob internal constructor(private val track: Int, private val part: VideoPlan.Part, private val width: Int, private val height: Int, private val put: CValue<CGAffineTransform>, private val wide: Double, private val tall: Double, private val color: PhotoEdit?, private val next: List<PhotoEdit>, private val passes: VideoPasses, private val shot: VideoShot, private val nextIds: List<Int>, private val stamps: VideoStamps?, private val tops: List<VideoTopJob>) {
    /** Las pistas que hacen falta: AVFoundation no entrega las demás. */
    val tracks: List<Int> get() = (tops.map { it.track } + track).distinct()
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
        // Sin fotograma, negro: lo mismo que hace el compositor de Apple.
        val base = r.sourceFrameByTrackID(track)?.let { placed(CIImage.imageWithCVPixelBuffer(it, options = raw), part, put, wide, tall, 0f, w / width, h / height) }?.let { color?.let(passes::get)?.on(it) ?: it }?.imageByCompositingOverImage(black) ?: black
        val img = tops.fold(base) { under, t -> r.sourceFrameByTrackID(t.track)?.let { above(t, CIImage.imageWithCVPixelBuffer(it, options = raw), w / width, h / height) }?.imageByCompositingOverImage(under) ?: under }
        // Encima de todo y sin el color del trozo: un texto sale como se ha elegido.
        val top = if (stamps == null || shot.ids.isEmpty()) null else stamps.get(shot.ids) ?: run { CVPixelBufferRelease(to); return@autoreleasepool r.finishWithError(failed(4)) }
        val whole = top?.image?.let { val s = if (w == width.toDouble() && h == height.toDouble()) it else it.imageByApplyingTransform(CGAffineTransformMakeScale(w / width, h / height)); s.imageByCompositingOverImage(img) } ?: img
        // CIRenderDestination (iOS 11) dice si ha podido dibujar; «render» a secas no, y se daría por bueno un fotograma estropeado.
        // «flipped»: la primera fila de la memoria es la de arriba, como en cualquier fotograma. Con false es la de abajo (CIRenderDestination.h) y
        // el vídeo sale del revés: pasó en la 0.18.0 (21). VideoCheck.kt lo comprueba con vídeos de verdad en el iPhone simulado.
        val dest = CIRenderDestination(pixelBuffer = to).apply { setColorSpace(null); setFlipped(true) }
        val drawn = context.startTaskToRender(whole.imageByCroppingToRect(frame), toDestination = dest, error = null)?.waitUntilCompletedAndReturnError(null) != null
        if (drawn) r.finishWithComposedVideoFrame(to) else r.finishWithError(failed(3))
        CVPixelBufferRelease(to)
        // Ya entregado este fotograma, se prepara lo del trozo siguiente: si no, el primero suyo llegaría tarde.
        next.forEach { passes.get(it) }; if (nextIds.isNotEmpty()) stamps?.get(nextIds)
    }

    /** Un vídeo de encima, con su color y su opacidad. */
    private fun above(t: VideoTopJob, src: CIImage, kx: Double, ky: Double): CIImage {
        val img = placed(src, t.top.part, t.put, t.wide, t.tall, t.top.angle, kx, ky); val dyed = t.top.part.color?.let(passes::get)?.on(img)?.imageByCroppingToRect(img.extent) ?: img
        return if (t.top.alpha >= 1f) dyed else dyed.imageByApplyingFilter("CIColorMatrix", withInputParameters = mapOf<Any?, Any?>("inputAVector" to CIVector.vectorWithX(0.0, Y = 0.0, Z = 0.0, W = t.top.alpha.toDouble())))
    }

    private fun placed(src: CIImage, part: VideoPlan.Part, put: CValue<CGAffineTransform>, wide: Double, tall: Double, angle: Float, kx: Double, ky: Double): CIImage {
        // Core Image cuenta desde abajo y la matriz desde arriba: se da la vuelta antes y después. Con píxeles que no son cuadrados, el
        // fotograma puede no medir lo que dice la pista: se lleva a su medida.
        val up = src.extent.useContents { val sx = wide / size.width; val sy = tall / size.height; CGAffineTransformConcat(CGAffineTransformMake(sx, 0.0, 0.0, -sy, -origin.x * sx, tall + origin.y * sy), put) }
        val t = CGAffineTransformConcat(up, CGAffineTransformMake(kx, 0.0, 0.0, -ky, 0.0, height * ky))
        // Girado, el borde lo suaviza Core Image. Contando desde abajo, a la derecha es hacia atrás.
        if (angle != 0f) { val cx = (part.x + part.w / 2) * kx; val cy = (height - part.y - part.h / 2) * ky
            val spin = CGAffineTransformConcat(CGAffineTransformConcat(CGAffineTransformMakeTranslation(-cx, -cy), CGAffineTransformMakeRotation(-angle * PI / 180)), CGAffineTransformMakeTranslation(cx, cy))
            return src.imageByApplyingTransform(CGAffineTransformConcat(t, spin), highQualityDownsample = true) }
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
