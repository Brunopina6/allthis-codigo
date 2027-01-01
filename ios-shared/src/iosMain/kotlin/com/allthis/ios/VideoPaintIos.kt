package com.allthis.ios.data

import kotlinx.cinterop.CValue
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.autoreleasepool
import kotlinx.cinterop.reinterpret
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
import platform.CoreVideo.CVPixelBufferRef
import platform.CoreVideo.CVPixelBufferRelease
import platform.CoreVideo.CVPixelBufferRetain
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSLock
import platform.Foundation.NSNull
import platform.Foundation.NSValue
import platform.UIKit.valueWithCGAffineTransform
import platform.Foundation.dataWithBytes
import kotlin.math.PI
import kotlin.math.abs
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
    private val made = VideoReserve<VideoDye, ColorPass>(2 * (2 + VideoTop.TOGETHER)) { d -> val c = d.color ?: PhotoEdit(); d.hole?.let { ColorPass(PhotoColor.identity, HoleMap(it, d.color).table) } ?: ColorPass(PhotoColor.first(c), ToneMap.of(c)) }
    fun get(e: PhotoEdit): ColorPass = get(VideoDye(e))
    fun get(e: VideoDye): ColorPass { lock.lock(); try { return made[e] } finally { lock.unlock() } }
}

/** Los dibujos de las capas en un montaje de [width] × [height]. Uno a pantalla completa en 4K son 33 MB: se guardan solo los [most] últimos, los de ahora y los siguientes. */
@OptIn(ExperimentalForeignApi::class)
internal class VideoStamps(private val draw: VideoDraw, private val width: Int, private val height: Int, most: Int = 2) {
    /** [image]: null si no hay nada que poner. */
    class Made(val image: CIImage?, val piece: VideoPiece? = null, /** Con [piece], cada uno de sus dibujos, a la medida del vídeo. */ val sheets: List<CIImage?> = emptyList(), /** Los mismos, tal como se dibujaron, y lo que los lleva a esa medida. */ val raw: List<CIImage?> = sheets, val grow: CValue<CGAffineTransform> = CGAffineTransformMakeScale(1.0, 1.0))
    private data class Key(val ids: List<Int>, val moving: Boolean, val by: MovePart?)
    private val lock = NSLock()
    private val made = VideoReserve<Key, Made>(maxOf(2, most)) { k -> if (!k.moving) { val s = draw(k.ids, width, height) ?: throw IllegalStateException("capas"); Made(if (s.px.isEmpty()) null else image(s, height)) }
        // Agrandada ya a su medida, con su sitio contado desde abajo a la izquierda, como lo demás.
        else { val p = draw.loose(k.ids[0], width, height, k.by) ?: throw IllegalStateException("capas"); val high = (height / p.scale).roundToInt(); val grow = CGAffineTransformMakeScale(width / (width / p.scale).roundToInt().toDouble(), height / high.toDouble()); val raw = p.stamps.map { z -> if (z.px.isEmpty()) null else image(z, high) }; val sheets = if (p.scale == 1f) raw else raw.map { it?.imageByApplyingTransform(grow) }; Made(sheets.firstNotNullOfOrNull { it },
            // Los puntos ya no hacen falta: solo dónde va y sus trozos.
            VideoPiece(emptyList(), p.scale, p.x, p.y, p.angle, p.cuts, p.area), sheets, raw, grow) } }
    /** Null si no se ha podido dibujar. */
    fun get(ids: List<Int>, moving: Boolean = false, by: MovePart? = null): Made? { lock.lock(); try { return made[Key(ids, moving, by)] } catch (_: Throwable) { return null } finally { lock.unlock() } }
    private fun image(s: VideoStamp, height: Int): CIImage {
        // La copia de Kotlin ya no hace falta en cuanto la tiene iOS; la de iOS, cuando deje de estar entre las dos últimas.
        VideoTrash.add(s.px.size * 2L)
        val data = s.px.usePinned { NSData.dataWithBytes(it.addressOf(0), s.px.size.toULong()) }
        // Sin espacio de color, como los fotogramas: los valores ya son los de un vídeo. La primera fila de la memoria es la de arriba, y Core Image cuenta desde abajo.
        return CIImage.imageWithBitmapData(data, bytesPerRow = (s.w * 4).toULong(), size = CGSizeMake(s.w.toDouble(), s.h.toDouble()), format = kCIFormatBGRA8, colorSpace = null).imageByApplyingTransform(CGAffineTransformMakeTranslation(s.x.toDouble(), (height - s.y - s.h).toDouble()))
    }
}

/** El último fotograma pintado de una página quieta ([DesignMovie.still]): los demás suyos son ese mismo, sin volver a pintarlo ni copiarlo. Solo uno a la vez; mientras se guarda, iOS no lo reutiliza para otro. */
@OptIn(ExperimentalForeignApi::class)
internal class VideoStill {
    private val lock = NSLock(); private var of: VideoJob? = null; private var kept: Any? = null
    /** Hay que soltarlo. Null si el guardado es de otro tramo. */
    fun get(j: VideoJob): CVPixelBufferRef? { lock.lock(); try { return if (of === j) CFBridgingRetain(kept)?.reinterpret() else null } finally { lock.unlock() } }
    fun put(j: VideoJob, b: CVPixelBufferRef) { lock.lock(); try { of = j; kept = CFBridgingRelease(CVPixelBufferRetain(b)) } finally { lock.unlock() } }
}

/** Las hojas de los efectos de un montaje, ya como imágenes. Pintar una tarda, y mide hasta 1024 de lado: se guardan las últimas. */
@OptIn(ExperimentalForeignApi::class)
class VideoFilms internal constructor() {
    private data class Key(val sheet: PhotoOverlay, val seed: Int, val w: Int, val h: Int)
    private val lock = NSLock()
    private val made = VideoReserve<Key, CIImage>(8) { k -> val s = FxMap.film(k.sheet, k.seed, k.w, k.h); val cover = FxFilm(k.sheet, 0, 0f, 0f, 1f, false, 1f).way == FxWay.COVER; VideoTrash.add(s.px.size * 5L)
        plain(s.w, s.h) { i, n -> if (n == 3) (if (cover) s.px[i * 4 + 3] else 1f) else s.px[i * 4 + 2 - n].coerceIn(0f, 1f) * (if (cover) s.px[i * 4 + 3] else 1f) } }
    internal fun get(f: FxFilm, w: Int, h: Int): CIImage { lock.lock(); try { return made[Key(f.sheet, f.seed, w, h)] } finally { lock.unlock() } }
    /** Las hojas de las máscaras, las de los de encima de ahora y los siguientes: con marco son dos cada uno. Mover un mando pide otra a cada paso. */
    private val masks = VideoReserve<Triple<MaskKey, Boolean, Int>, CIImage>(4 * VideoTop.TOGETHER) { (k, rim, most) -> val s = k.map.sheet(rim, most); val n = s.w * s.h * 4; VideoTrash.add(n * 2L + s.alpha.size)
        val b = ByteArray(n); for (i in s.alpha.indices) { val a = s.alpha[i]; b[i * 4] = a; b[i * 4 + 1] = a; b[i * 4 + 2] = a; b[i * 4 + 3] = a }
        CIImage.imageWithBitmapData(b.usePinned { NSData.dataWithBytes(it.addressOf(0), n.toULong()) }, bytesPerRow = (s.w * 4).toULong(), size = CGSizeMake(s.w.toDouble(), s.h.toDouble()), format = kCIFormatBGRA8, colorSpace = null) }
    /** La máscara de la imagen de [t] o, con [rim], la de su marco, que se va a ver [k] veces más grande. Null si no lleva. */
    internal fun mask(t: VideoPlan.Top, rim: Boolean, k: Double): CIImage? { val m = t.mask ?: return null; val q = Triple(MaskKey.of(m, t.part.w, t.part.h, t.border, t.corner), rim, MaskMap.side((maxOf(t.part.w, t.part.h) * k).toFloat())); lock.lock(); try { return masks[q] } finally { lock.unlock() } }
    /** El grano: un cuadro que se repite sin fin. 0,5 es no hacer nada. */
    internal val grit: CIImage by lazy { val n = FxStep.TILE; plain(n, n) { i, c -> if (c == 3) 1f else 0.5f + 0.5f * FxMap.grit(i % n, i / n) }.imageByApplyingFilter("CIAffineTile", withInputParameters = mapOf<Any?, Any?>("inputTransform" to NSValue.valueWithCGAffineTransform(CGAffineTransformMakeScale(1.0, 1.0)))) }
    companion object {
        /** Una imagen de [w] × [h]; [at] da cada valor, de 0 a 1: azul, verde, rojo y cuánto tapa, con el color ya multiplicado. Sin espacio de color, como los fotogramas. */
        internal fun plain(w: Int, h: Int, at: (Int, Int) -> Float): CIImage { val b = ByteArray(w * h * 4) { (at(it / 4, it % 4).coerceIn(0f, 1f) * 255 + 0.5f).toInt().toByte() }
            return CIImage.imageWithBitmapData(b.usePinned { NSData.dataWithBytes(it.addressOf(0), b.size.toULong()) }, bytesPerRow = (w * 4).toULong(), size = CGSizeMake(w.toDouble(), h.toDouble()), format = kCIFormatBGRA8, colorSpace = null) }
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
 * sobre negro. [wide] y [tall]: lo que mide la imagen para [put]. [next]: los colores que harán falta después. [leaving]: durante una transición, el trozo que sale. [tops]: los vídeos que van encima, de atrás hacia delante; por debajo de las capas. [ids]: las capas que van encima durante todo este tramo, que puede ser solo una parte del trozo. PENDIENTE de comprobar en un iPhone: en Windows solo se compila.
 */
@OptIn(ExperimentalForeignApi::class)
class VideoJob internal constructor(private val track: Int, private val part: VideoPlan.Part, private val width: Int, private val height: Int, private val put: CValue<CGAffineTransform>, private val wide: Double, private val tall: Double, private val color: PhotoEdit?, private val next: List<VideoDye>, private val passes: VideoPasses, private val shot: VideoShot, private val stamps: VideoStamps?, private val tops: List<VideoTopJob>, private val leaving: VideoBase? = null, /** Lo que dura un fotograma. */ private val frame: Long = 0, private val films: VideoFilms = VideoFilms(), /** El trozo que viene después, para tener listas sus hojas. */ private val after: VideoPlan.Part? = null, /** Las animaciones de las capas de este tramo y del siguiente, por su número. */ private val acts: Map<Int, VideoPlan.Over> = emptyMap(), nextShot: VideoShot? = null, /** Si todos los fotogramas de este tramo son iguales, dónde se guarda. */ private val still: VideoStill? = null, /** Los de encima del tramo siguiente con máscara, para tenerlas listas. */ private val soon: List<VideoPlan.Top> = emptyList()) {
    private val runs = shot.runs; private val nextRuns = nextShot?.runs.orEmpty(); private val nextStart = nextShot?.start ?: 0
    /** Las pistas que hacen falta: AVFoundation no entrega las demás. */
    val tracks: List<Int> get() = (tops.map { it.track } + listOfNotNull(leaving?.track) + track).distinct()
    /** La imagen se mueve aunque los vídeos estén quietos: iOS no puede ahorrarse ningún fotograma. */
    val moves: Boolean get() = leaving != null || part.fx?.moves == true || shot.lively
    /** Cuándo empieza y cuánto dura, en 1/[scale] de segundo. */
    val start: Long get() = shot.start
    val length: Long get() = shot.length
    val scale: Int get() = VideoTime.SECOND.toInt()

    /** [request]: un AVAsynchronousVideoCompositionRequest. Lo termina siempre, bien o con error. */
    fun paint(request: Any) = autoreleasepool {
        val r = request as? AVAsynchronousVideoCompositionRequest ?: return@autoreleasepool
        still?.get(this)?.let { r.finishWithComposedVideoFrame(it); CVPixelBufferRelease(it); return@autoreleasepool }
        // «new» en el nombre: hay que soltarlo.
        val to = r.renderContext.newPixelBuffer() ?: return@autoreleasepool r.finishWithError(failed(1))
        val w = CVPixelBufferGetWidth(to).toDouble(); val h = CVPixelBufferGetHeight(to).toDouble(); val frame = CGRectMake(0.0, 0.0, w, h)
        val black = CIImage.imageWithColor(CIColor.blackColor)
        var sources = 0L; fun image(b: CVImageBufferRef): CIImage { sources += CVPixelBufferGetWidth(b).toLong() * CVPixelBufferGetHeight(b).toLong(); return CIImage.imageWithCVPixelBuffer(b, options = raw) }
        // Sin fotograma, negro: lo mismo que hace el compositor de Apple.
        fun floor(b: VideoBase, dye: PhotoEdit?) = r.sourceFrameByTrackID(b.track)?.let { placed(image(it), b.part, b.put, b.wide, b.tall, 0f, w / width, h / height) }?.let { dye?.let(passes::get)?.on(it) ?: it }?.imageByCompositingOverImage(black) ?: black
        fun CIImage.fx(p: VideoPlan.Part) = p.fx?.let { effected(imageByCroppingToRect(frame), it.step(ticks(r.compositionTime), (w / h).toFloat()), w, h) } ?: this
        val now = ticks(r.compositionTime); var lost = false
        /** Las capas pegadas al trozo [n], o con null las de encima de todo, puestas sobre [under]. */
        fun stamped(under: CIImage, n: Int?): CIImage { var out = under
            if (stamps != null) for (q in runs) { if (q.part != n) continue; val step = if (q.moving) acts[q.ids[0]]?.step(now, this@VideoJob.frame) else null; val made = stamps.get(q.ids, q.moving, step?.by) ?: run { lost = true; return under }
                val p = made.piece; for (top in made.image?.let { if (p == null || step == null) listOf(it) else moved(made, p, step, acts.getValue(q.ids[0]).move!!) }.orEmpty()) out = (if (w == width.toDouble() && h == height.toDouble()) top else top.imageByApplyingTransform(CGAffineTransformMakeScale(w / width, h / height))).imageByCompositingOverImage(out) }
            return out }
        val mine = stamped(floor(VideoBase(track, part, put, wide, tall), color).fx(part), shot.part); val pass = part.pass
        // La mitad de un fotograma más: la primera imagen ya no es solo la que sale, ni la última solo la que entra.
        val base = if (leaving == null || pass == null) mine else crossed(stamped(floor(leaving, leaving.part.color).fx(leaving.part), shot.part - 1).imageByCroppingToRect(frame), mine.imageByCroppingToRect(frame), pass.step(((ticks(r.compositionTime) - part.start + this@VideoJob.frame / 2) / pass.length.toDouble()).toFloat(), (w / h).toFloat()), w, h)
        val img = tops.fold(base) { under, t -> r.sourceFrameByTrackID(t.track)?.let { above(t, image(it), w / width, h / height) }?.let { mixed(it, under, t.top.mix) } ?: under }
        // Encima de todo y sin el color del trozo: un texto sale como se ha elegido.
        val whole = stamped(img, null); if (lost) { CVPixelBufferRelease(to); return@autoreleasepool r.finishWithError(failed(4)) }
        // CIRenderDestination (iOS 11) dice si ha podido dibujar; «render» a secas no, y se daría por bueno un fotograma estropeado.
        // «flipped»: la primera fila de la memoria es la de arriba, como en cualquier fotograma. Con false es la de abajo (CIRenderDestination.h) y
        // el vídeo sale del revés: pasó en la 0.18.0 (21). VideoCheck.kt lo comprueba con vídeos de verdad en el iPhone simulado.
        val dest = CIRenderDestination(pixelBuffer = to).apply { setColorSpace(null); setFlipped(true) }
        val drawn = context.startTaskToRender(whole.imageByCroppingToRect(frame), toDestination = dest, error = null)?.waitUntilCompletedAndReturnError(null) != null
        if (drawn) { still?.put(this, to); r.finishWithComposedVideoFrame(to) } else r.finishWithError(failed(3))
        CVPixelBufferRelease(to); VideoTrash.add(VideoWaste.frame(w.toLong(), h.toLong(), sources))
        // Ya entregado este fotograma, se prepara lo del trozo siguiente: si no, el primero suyo llegaría tarde.
        next.forEach { passes.get(it) }; if (stamps != null) for (q in nextRuns) stamps.get(q.ids, q.moving, if (q.moving) acts[q.ids[0]]?.step(nextStart, this@VideoJob.frame)?.by else null)
        after?.fx?.step(after.start, (w / h).toFloat())?.films?.forEach { films.get(it, w.toInt(), h.toInt()) }
        soon.forEach { films.mask(it, false, w / width); if (it.border > 0f) films.mask(it, true, w / width) }
    }

    /** [src], que ocupa justo la imagen de [w] × [h], con el efecto [s]. Lo mismo que [FxPaint], con Core Image. */
    private fun effected(src: CIImage, s: FxStep, w: Double, h: Double): CIImage {
        val frame = CGRectMake(0.0, 0.0, w, h); var img = src; val portrait = w < h
        fun CIImage.at(x: Double, y: Double) = imageByApplyingTransform(CGAffineTransformMakeTranslation(x, y))
        fun CIImage.with(name: String, vararg how: Pair<Any?, Any?>) = imageByApplyingFilter(name, withInputParameters = mapOf(*how))
        /** Cada color, multiplicado por [k] y con [plus] de más; [a], lo que tapa. */
        fun CIImage.scaled(k: Double, plus: Double = 0.0, a: Double = 1.0) = with("CIColorMatrix", "inputRVector" to CIVector.vectorWithX(k, Y = 0.0, Z = 0.0, W = 0.0), "inputGVector" to CIVector.vectorWithX(0.0, Y = k, Z = 0.0, W = 0.0), "inputBVector" to CIVector.vectorWithX(0.0, Y = 0.0, Z = k, W = 0.0), "inputAVector" to CIVector.vectorWithX(0.0, Y = 0.0, Z = 0.0, W = a), "inputBiasVector" to CIVector.vectorWithX(plus, Y = plus, Z = plus, W = 0.0))
        fun CIImage.blend(name: String, under: CIImage) = with(name, "inputBackgroundImage" to under).imageByCroppingToRect(frame)
        if (s.mirror) img = img.imageByCroppingToRect(CGRectMake(0.0, 0.0, kotlin.math.ceil(w / 2), h)).imageByApplyingTransform(CGAffineTransformMake(-1.0, 0.0, 0.0, 1.0, w, 0.0)).imageByCroppingToRect(CGRectMake(kotlin.math.ceil(w / 2), 0.0, w, h)).imageByCompositingOverImage(img).imageByCroppingToRect(frame)
        if (s.trio) { val from = img.imageByClampingToExtent(); val n = ((if (portrait) h else w) / 3).roundToInt().toDouble()
            img = listOf(-1, 0, 1).map { k -> val lo = if (k < 0) 0.0 else if (k == 0) n else 2 * n; val end = if (portrait) h else w; val hi = if (k < 0) n else if (k == 0) 2 * n else end
                (if (portrait) from.at(0.0, k * n) else from.at(k * n, 0.0)).imageByCroppingToRect(if (portrait) CGRectMake(0.0, lo, w, hi - lo) else CGRectMake(lo, 0.0, hi - lo, h)) }.reduce { a, b -> b.imageByCompositingOverImage(a) } }
        if (s.moved) { val z = s.zoom.toDouble(); val m = CGAffineTransformConcat(CGAffineTransformConcat(CGAffineTransformMakeTranslation(-w / 2, -h / 2), CGAffineTransformMakeScale(z, z)), CGAffineTransformMakeRotation(-s.angle * PI / 180))
            img = img.imageByClampingToExtent().imageByApplyingTransform(CGAffineTransformConcat(m, CGAffineTransformMakeTranslation(w / 2 + s.dx * w, h / 2 - s.dy * h))).imageByCroppingToRect(frame) }
        if (s.dots * w >= 2) img = tiles(img, s.dots * w, w, h)
        if (s.split != 0f) { val from = img.imageByClampingToExtent(); val none = CIVector.vectorWithX(0.0, Y = 0.0, Z = 0.0, W = 0.0)
            // Cada color por su lado; lo mayor de los tres vuelve a juntarlos, porque en cada uno los otros dos son 0.
            fun only(n: Int) = from.with("CIColorMatrix", *listOf("inputRVector", "inputGVector", "inputBVector").filterIndexed { i, _ -> i != n }.map { it to none }.toTypedArray()).at(((1 - n) * s.split * w).roundToInt().toDouble(), 0.0).imageByCroppingToRect(frame)
            img = only(0).blend("CIMaximumCompositing", only(1)).blend("CIMaximumCompositing", only(2)) }
        val whole = img; for (q in s.slips) { val lo = (h - q.b * h).roundToInt().toDouble(); val hi = (h - q.t * h).roundToInt().toDouble(); if (hi > lo) img = strip(whole, q, w, lo, hi).imageByCompositingOverImage(img) }
        if (s.glow > 0f) img = img.imageByClampingToExtent().with("CIGaussianBlur", "inputRadius" to FxStep.GLOW * w).imageByCroppingToRect(frame).scaled(s.glow.toDouble()).blend("CIScreenBlendMode", img)
        // Todas las hojas se piden desde el primer fotograma, aunque alguna aún no se vea: pintarla a mitad pararía la imagen.
        for (q in s.films) { val sheet = film(q, w, h); val a = q.alpha.toDouble(); if (q.alpha <= 0.004f) continue
            img = when (q.way) { FxWay.LIGHT -> sheet.scaled(a).blend("CIScreenBlendMode", img); FxWay.DARK -> sheet.scaled(a, 1 - a).blend("CIMultiplyBlendMode", img); FxWay.COVER -> sheet.scaled(1.0, 0.0, a).imageByCompositingOverImage(img) } }
        if (s.rows) { val n = h.toInt(); val long = maxOf(w, h).toInt(); val row = VideoFilms.plain(1, n) { y, c -> if (c == 3) 1f else s.row(y, n, long) }; img = row.imageByClampingToExtent().imageByCroppingToRect(frame).blend("CIMultiplyBlendMode", img) }
        if (s.flash > 0f) img = CIImage.imageWithColor(CIColor.colorWithRed(1.0, green = 1.0, blue = 1.0, alpha = s.flash.toDouble())).imageByCroppingToRect(frame).imageByCompositingOverImage(img)
        if (s.vignette > 0f) { val half = kotlin.math.sqrt(w * w + h * h) / 2; val dark = 1.0 - s.vignette * FxStep.DEEP
            CIFilter.filterWithName("CIRadialGradient", withInputParameters = mapOf<Any?, Any?>("inputCenter" to CIVector.vectorWithX(w / 2, Y = h / 2), "inputRadius0" to half * FxStep.INNER, "inputRadius1" to half * FxStep.OUTER, "inputColor0" to CIColor.whiteColor, "inputColor1" to CIColor.colorWithRed(dark, green = dark, blue = dark)))?.outputImage?.let { img = it.imageByCroppingToRect(frame).blend("CIMultiplyBlendMode", img) } }
        if (s.grain > 0f) { val (x, y) = FxStep.shift(s.turn); val z = FxStep.cell(maxOf(w, h).toInt()).toDouble(); val k = 2.0 * s.grain * FxStep.GRAIN
            img = films.grit.imageBySamplingNearest().imageByApplyingTransform(CGAffineTransformMakeScale(z, z)).at(-x * z, -y * z).imageByCroppingToRect(frame).scaled(k, 0.5 - k / 2).blend("CIOverlayBlendMode", img) }
        return img
    }
    /** Cuadros de [d] píxeles, con uno centrado en la imagen, como en la pantalla. CIPixellate pone en «inputCenter» la esquina de cuatro (visto en el iPhone simulado, 52752996704): por eso va medio cuadro corrido. */
    private fun tiles(img: CIImage, d: Double, w: Double, h: Double) = img.imageByClampingToExtent().imageByApplyingFilter("CIPixellate", withInputParameters = mapOf("inputCenter" to CIVector.vectorWithX(w / 2 + d / 2, Y = h / 2 + d / 2), "inputScale" to d)).imageByCroppingToRect(CGRectMake(0.0, 0.0, w, h))
    /** La franja de [lo] a [hi], contando desde abajo, corrida. */
    private fun strip(img: CIImage, q: FxSlip, w: Double, lo: Double, hi: Double) = img.imageByClampingToExtent().imageByApplyingTransform(CGAffineTransformMakeTranslation((q.by * w).roundToInt().toDouble(), 0.0)).imageByCroppingToRect(CGRectMake(0.0, lo, w, hi - lo))
    /** La hoja [q], agrandada y en su sitio, tapando toda la imagen. */
    private fun film(q: FxFilm, w: Double, h: Double): CIImage {
        val frame = CGRectMake(0.0, 0.0, w, h); val raw = films.get(q, w.toInt(), h.toInt()); val sw = raw.extent.useContents { size.width }; val sh = raw.extent.useContents { size.height }; val big = w * q.scale; val tall = h * q.scale
        val whole = (if (q.flip) raw.imageByApplyingTransform(CGAffineTransformMake(-1.0, 0.0, 0.0, 1.0, sw, 0.0)) else raw).imageByClampingToExtent().imageByApplyingTransform(CGAffineTransformMakeScale(big / sw, tall / sh))
        fun left(dx: Double) = (((dx - 0.5) * q.scale + 0.5) * w).roundToInt().toDouble()
        fun top(dy: Double) = (((dy - 0.5) * q.scale + 0.5) * h).roundToInt().toDouble()
        fun put(dx: Double, dy: Double, cut: Boolean): CIImage? { val x = left(dx); val y = h - top(dy) - tall
            // Al repetirla, cada copia acaba justo donde empieza la siguiente: con un hueco o pisándose se vería una raya.
            val x1 = left(dx + 1); val lo = h - top(dy + 1); val hi = h - top(dy); if (cut && (x >= w || x1 <= 0 || lo >= h || hi <= 0)) return null
            return whole.imageByApplyingTransform(CGAffineTransformMakeTranslation(x, y)).let { if (cut) it.imageByCroppingToRect(CGRectMake(x, lo, x1 - x, hi - lo)) else it }.imageByCroppingToRect(frame) }
        if (!q.wraps) return put(q.dx.toDouble(), q.dy.toDouble(), false)!!
        val dx = q.dx.toDouble().mod(1.0); val dy = q.dy.toDouble().mod(1.0); return listOf(-1.0 to -1.0, 0.0 to -1.0, -1.0 to 0.0, 0.0 to 0.0).mapNotNull { (a, b) -> put(dx + a, dy + b, true) }.reduce { a, b -> b.imageByCompositingOverImage(a) }
    }

    /** Los dos trozos a la vez, como dice [s]. [old] y [new] ocupan justo la imagen, de [w] × [h]. Lo mismo que [PassPaint], con Core Image. */
    private fun crossed(old: CIImage, new: CIImage, s: PassStep, w: Double, h: Double): CIImage {
        val frame = CGRectMake(0.0, 0.0, w, h); fun CIImage.whole(name: String, how: Map<Any?, Any?>) = imageByClampingToExtent().imageByApplyingFilter(name, withInputParameters = how).imageByCroppingToRect(frame)
        val back = CIImage.imageWithColor(CIColor.blackColor).imageByCroppingToRect(frame)
        val under = s.under?.let { side(if (s.fresh) old else new, it, w, h) }?.imageByCompositingOverImage(back) ?: back
        var img = (s.over?.let { side(if (s.fresh) new else old, it, w, h) }?.imageByCompositingOverImage(under) ?: under).imageByCroppingToRect(frame)
        if (s.dots * w >= 2) img = tiles(img, s.dots * w, w, h)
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
        val back = round(box, 0.0, c, CIColor.colorWithRed(part(16), green = part(8), blue = part(0))) ?: return cut
        if (t.hole == null) return cut.imageByCompositingOverImage(back)
        // Sin una parte de la imagen, el marco no puede ir entero por debajo: se vería por el hueco. Va solo alrededor, y se suman: en su borde, lo que le falta a uno lo tiene el otro.
        return back.imageByApplyingFilter("CISourceOutCompositing", withInputParameters = mapOf<Any?, Any?>("inputBackgroundImage" to hole)).imageByApplyingFilter("CIAdditionCompositing", withInputParameters = mapOf<Any?, Any?>("inputBackgroundImage" to cut)) }

    /** [img], sin girar todavía, por su forma. El marco la sigue: es lo que hay entre la forma entera y la de dentro. Lo mismo que [MaskMap]. */
    private fun masked(img: CIImage, t: VideoPlan.Top, k: Double): CIImage { val box = img.extent
        fun sheet(rim: Boolean) = films.mask(t, rim, k)!!.let { s -> val m = s.extent.useContents { size.width to size.height }; box.useContents { s.imageByClampingToExtent().imageByApplyingTransform(CGAffineTransformConcat(CGAffineTransformMakeScale(size.width / m.first, size.height / m.second), CGAffineTransformMakeTranslation(origin.x, origin.y)), highQualityDownsample = true) }.imageByCroppingToRect(box) }
        fun CIImage.with(name: String, o: CIImage) = imageByApplyingFilter(name, withInputParameters = mapOf<Any?, Any?>("inputBackgroundImage" to o))
        val cut = img.with("CISourceInCompositing", sheet(false)); if (t.border <= 0f) return cut
        fun part(n: Int) = ((t.ink shr n) and 255) / 255.0
        val ink = CIImage.imageWithColor(CIColor.colorWithRed(part(16), green = part(8), blue = part(0))).imageByCroppingToRect(box)
        return ink.with("CISourceInCompositing", sheet(true)).with("CIAdditionCompositing", cut) }

    /** La capa de los dibujos [sheets], ya en su sitio, como dice [step]: cada trozo aparte, de atrás hacia delante. Lo mismo que hace la pantalla (LayerMotion.kt), con Core Image, que cuenta desde abajo. */
    private fun moved(made: VideoStamps.Made, p: VideoPiece, step: LayerStep, move: LayerMove): List<CIImage> {
        // Dibujada más grande, por si se amplía, y puesta ahora a mucho menos: con la reducción buena, que sin ella salen dientes.
        fun small(q: LayerPose) = minOf(abs(q.sx), abs(q.sy))
        val big = small(step.whole); val fine = p.scale < 0.9f && big <= 1f
        val sheets = if (fine) made.raw.map { it?.imageByApplyingTransform(made.grow, highQualityDownsample = true) } else made.sheets
        val at = minOf(width / move.w.toDouble(), height / move.h.toDouble()); val px = (width - move.w * at) / 2 + (move.box.left + move.box.right) / 2 * at; val py = height - (height - move.h * at) / 2 - (move.box.top + move.box.bottom) / 2 * at
        val cx = p.x.toDouble(); val cy = height - p.y.toDouble(); val turn = -p.angle * PI / 180
        fun about(x: Double, y: Double, q: LayerPose, k: Double) = CGAffineTransformConcat(CGAffineTransformConcat(CGAffineTransformConcat(CGAffineTransformMakeTranslation(-x, -y), CGAffineTransformMakeScale(q.sx.toDouble(), q.sy.toDouble())), CGAffineTransformMakeRotation(-q.angle * PI / 180)), CGAffineTransformMakeTranslation(x + q.dx * k, y - q.dy * k))
        fun spun(by: Double) = CGAffineTransformConcat(CGAffineTransformConcat(CGAffineTransformMakeTranslation(-cx, -cy), CGAffineTransformMakeRotation(by)), CGAffineTransformMakeTranslation(cx, cy))
        val straight = if (p.angle == 0f) sheets else sheets.map { it?.imageByApplyingTransform(spun(-turn)) }; val whole = about(px, py, step.whole, at)
        return step.bits(p.cuts, p.area).mapNotNull { b -> val c = b.cut; val n = VideoPiece.sheet(c); val img = sheets[n] ?: return@mapNotNull null
            // Sin trozos no hace falta enderezarla para cortarla: se dibuja una sola vez.
            val own = if (c == null) about(cx, cy, b.pose, 1.0).let { if (p.angle == 0f || b.pose == LayerPose.REST) it else CGAffineTransformConcat(CGAffineTransformConcat(spun(-turn), it), spun(turn)) } else about(cx + c.x, cy - c.y, b.pose, 1.0).let { if (p.angle == 0f) it else CGAffineTransformConcat(it, spun(turn)) }
            // A píxeles enteros: cada trozo acaba justo donde empieza el siguiente.
            val from = if (c == null) img else { val x0 = (cx + c.left).roundToInt(); val x1 = (cx + c.right).roundToInt(); val y0 = (cy - c.bottom).roundToInt(); val y1 = (cy - c.top).roundToInt(); straight[n]!!.imageByCroppingToRect(CGRectMake(x0.toDouble(), y0.toDouble(), (x1 - x0).toDouble(), (y1 - y0).toDouble())) }
            val all = CGAffineTransformConcat(own, whole); val by = big * small(b.pose)
            // Entera, de una vez: reducirla y volverla a ampliar perdería el detalle.
            val put = if (c == null && p.scale * by < 0.9f) made.raw[n]!!.imageByApplyingTransform(CGAffineTransformConcat(made.grow, all), highQualityDownsample = true) else if (by < 0.9f) from.imageByApplyingTransform(all, highQualityDownsample = true) else from.imageByApplyingTransform(all); val a = (step.whole.alpha * b.pose.alpha).coerceIn(0f, 1f)
            if (a >= 0.999f) put else put.imageByApplyingFilter("CIColorMatrix", withInputParameters = mapOf<Any?, Any?>("inputAVector" to CIVector.vectorWithX(0.0, Y = 0.0, Z = 0.0, W = a.toDouble()))) }
    }

    /** Un vídeo de encima, con su color, su marco y su opacidad. */
    private fun above(t: VideoTopJob, src: CIImage, kx: Double, ky: Double): CIImage {
        // Con marco o quitándole un color, primero derecho y con ello hecho, y después se gira todo junto.
        val edged = t.top.border > 0f || t.top.corner > 0f; val bare = !edged && t.top.hole == null && t.top.mask == null; val img = placed(src, t.top.part, t.put, t.wide, t.tall, if (bare) t.top.angle else 0f, kx, ky)
        val dyed = (t.top.dye?.let(passes::get)?.on(img)?.imageByCroppingToRect(img.extent) ?: img).let { if (bare) it else { val f = if (t.top.mask != null) masked(it, t.top, kx) else if (edged) framed(it, t.top, minOf(kx, ky)) else it; if (t.top.angle == 0f) f else f.imageByApplyingTransform(spin(t.top.part, t.top.angle, kx, ky), highQualityDownsample = true) } }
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
