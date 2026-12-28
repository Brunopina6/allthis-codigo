package com.allthis.ios.data

import kotlinx.cinterop.CValue
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.autoreleasepool
import kotlinx.cinterop.useContents
import platform.AVFoundation.AVAsynchronousVideoCompositionRequest
import platform.CoreGraphics.CGAffineTransform
import platform.CoreGraphics.CGAffineTransformConcat
import platform.CoreGraphics.CGAffineTransformMake
import platform.CoreGraphics.CGRectMake
import platform.CoreImage.CIColor
import platform.CoreImage.CIContext
import platform.CoreImage.CIImage
import platform.CoreImage.CIRenderDestination
import platform.CoreImage.kCIContextCacheIntermediates
import platform.CoreImage.kCIContextWorkingColorSpace
import platform.CoreImage.kCIImageColorSpace
import platform.CoreImage.startTaskToRender
import platform.CoreVideo.CVPixelBufferGetHeight
import platform.CoreVideo.CVPixelBufferGetWidth
import platform.CoreVideo.CVPixelBufferRelease
import platform.Foundation.NSError
import platform.Foundation.NSLock
import platform.Foundation.NSNull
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

/** Las tablas de color de un montaje. Cada una son 4 MB, y al mover un mando se pide una nueva a cada paso: se guardan solo las últimas. */
internal class VideoPasses {
    private val lock = NSLock()
    private val made = VideoReserve<PhotoEdit, ColorPass>(4) { ColorPass(PhotoColor.first(it), ToneMap.of(it)) }
    fun get(e: PhotoEdit): ColorPass { lock.lock(); try { return made[e] } finally { lock.unlock() } }
}

/**
 * Pintar un trozo: su imagen, colocada con [put] (la misma matriz que usa el compositor de Apple, contando desde arriba), con su color y
 * sobre negro. [wide] y [tall]: lo que mide la imagen para [put]. [next]: el color del trozo siguiente. PENDIENTE de comprobar en un iPhone: en Windows solo se compila.
 */
@OptIn(ExperimentalForeignApi::class)
class VideoJob internal constructor(val track: Int, private val part: VideoPlan.Part, private val width: Int, private val height: Int, private val put: CValue<CGAffineTransform>, private val wide: Double, private val tall: Double, private val color: PhotoEdit?, private val next: PhotoEdit?, private val passes: VideoPasses) {
    /** Cuándo empieza y cuánto dura, en 1/[scale] de segundo. */
    val start: Long get() = part.start
    val length: Long get() = part.length
    val scale: Int get() = VideoTime.SECOND.toInt()

    /** [request]: un AVAsynchronousVideoCompositionRequest. Lo termina siempre, bien o con error. */
    fun paint(request: Any) = autoreleasepool {
        val r = request as? AVAsynchronousVideoCompositionRequest ?: return@autoreleasepool
        // «new» en el nombre: hay que soltarlo.
        val to = r.renderContext.newPixelBuffer() ?: return@autoreleasepool r.finishWithError(failed(1))
        val w = CVPixelBufferGetWidth(to).toDouble(); val h = CVPixelBufferGetHeight(to).toDouble(); val frame = CGRectMake(0.0, 0.0, w, h)
        val black = CIImage.imageWithColor(CIColor.blackColor)
        // Sin fotograma, negro: lo mismo que hace el compositor de Apple.
        val img = r.sourceFrameByTrackID(track)?.let { placed(CIImage.imageWithCVPixelBuffer(it, options = raw), w / width, h / height) }?.let { color?.let(passes::get)?.on(it) ?: it }?.imageByCompositingOverImage(black) ?: black
        // CIRenderDestination (iOS 11) dice si ha podido dibujar; «render» a secas no, y se daría por bueno un fotograma estropeado.
        // «flipped»: la primera fila de la memoria es la de arriba, como en cualquier fotograma. Con false es la de abajo (CIRenderDestination.h) y
        // el vídeo sale del revés: pasó en la 0.18.0 (21). VideoCheck.kt lo comprueba con vídeos de verdad en el iPhone simulado.
        val dest = CIRenderDestination(pixelBuffer = to).apply { setColorSpace(null); setFlipped(true) }
        val drawn = context.startTaskToRender(img.imageByCroppingToRect(frame), toDestination = dest, error = null)?.waitUntilCompletedAndReturnError(null) != null
        if (drawn) r.finishWithComposedVideoFrame(to) else r.finishWithError(failed(3))
        CVPixelBufferRelease(to)
        // Ya entregado este fotograma, se prepara lo del trozo siguiente: si no, el primero suyo llegaría tarde.
        next?.let(passes::get)
    }

    private fun placed(src: CIImage, kx: Double, ky: Double): CIImage {
        // Core Image cuenta desde abajo y la matriz desde arriba: se da la vuelta antes y después. Con píxeles que no son cuadrados, el
        // fotograma puede no medir lo que dice la pista: se lleva a su medida.
        val up = src.extent.useContents { val sx = wide / size.width; val sy = tall / size.height; CGAffineTransformConcat(CGAffineTransformMake(sx, 0.0, 0.0, -sy, -origin.x * sx, tall + origin.y * sy), put) }
        val t = CGAffineTransformConcat(up, CGAffineTransformMake(kx, 0.0, 0.0, -ky, 0.0, height * ky))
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
