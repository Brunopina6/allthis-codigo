package com.allthis.ios.data

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.autoreleasepool
import kotlinx.cinterop.convert
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.get
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.set
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import platform.CoreGraphics.CGAffineTransformMake
import platform.CoreGraphics.CGColorSpaceCreateWithName
import platform.CoreGraphics.CGColorSpaceRef
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGSizeMake
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.kCGColorSpaceSRGB
import platform.CoreImage.CIColor
import platform.CoreImage.CIContext
import platform.CoreImage.writeJPEGRepresentationOfImage
import platform.CoreImage.writePNGRepresentationOfImage
import platform.CoreImage.CIImage
import platform.CoreImage.CIVector
import platform.CoreImage.kCIContextWorkingColorSpace
import platform.CoreImage.kCIImageApplyOrientationProperty
import platform.ImageIO.kCGImageDestinationLossyCompressionQuality
import platform.CoreFoundation.CFRetain
import platform.Foundation.CFBridgingRelease
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSMutableData
import platform.Foundation.dataWithLength
import platform.CoreImage.kCIFormatRGBA8
import platform.Foundation.NSURL
import platform.Foundation.create

/** La matriz [m] y la tabla [tone] sobre una imagen, para fotos y para vídeos. Actúa sobre los valores con su curva, no en luz lineal: el contexto trabaja en sRGB (fotos) o sin gestión de color (vídeos). */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal class ColorPass(private val m: FloatArray, table: FloatArray?) {
    constructor(m: FloatArray, tone: ToneMap?) : this(m, tone?.table)
    private val cube = table?.let { l -> l.usePinned { NSData.create(bytes = it.addressOf(0), length = (l.size * 4).convert()) } }

    fun on(img: CIImage): CIImage {
        val colored = if (m.contentEquals(PhotoColor.identity)) img else {
            fun v(i: Int) = CIVector.vectorWithX(m[i * 5].toDouble(), Y = m[i * 5 + 1].toDouble(), Z = m[i * 5 + 2].toDouble(), W = m[i * 5 + 3].toDouble())
            // CIColorMatrix y CIColorClamp por nombre (iOS 8), con el método de instancia de CIImage.
            img.imageByApplyingFilter("CIColorMatrix", withInputParameters = mapOf<Any?, Any?>(
                "inputRVector" to v(0), "inputGVector" to v(1), "inputBVector" to v(2), "inputAVector" to v(3),
                "inputBiasVector" to CIVector.vectorWithX(m[4].toDouble(), Y = m[9].toDouble(), Z = m[14].toDouble(), W = m[19].toDouble()),
            )).imageByApplyingFilter("CIColorClamp", withInputParameters = emptyMap<Any?, Any?>())
        }
        // La tabla de color es la misma que lee el ordenador. CIColorCube existe desde iOS 8; actúa en el espacio de trabajo del contexto.
        return cube?.let { colored.imageByApplyingFilter("CIColorCube", withInputParameters = mapOf<Any?, Any?>("inputCubeDimension" to ToneMap.SIDE, "inputCubeData" to it)) } ?: colored
    }
}

/**
 * Motor del iPhone: Core Image (CIImage con la orientación EXIF aplicada, transformación afín, CIColorMatrix + CIColorClamp y
 * escritura JPEG directa con CIContext). El contexto trabaja en sRGB (con su curva, no en luz lineal) para que la matriz actúe sobre
 * los mismos valores que en el ordenador; así las fotos Display P3 del iPhone se convierten en vez de reinterpretarse. PENDIENTE de comprobar en simulador/iPhone: compila, pero Windows no ejecuta Core Image.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
actual object PhotoEngine {
    // Un solo contexto para toda la app (crearlo es caro).
    private val context: CIContext by lazy { CIContext.contextWithOptions(mapOf<Any?, Any?>(kCIContextWorkingColorSpace to CFBridgingRelease(CGColorSpaceCreateWithName(kCGColorSpaceSRGB)))) }

    private fun open(path: String): CIImage? =
        CIImage.imageWithContentsOfURL(NSURL.fileURLWithPath(path), options = mapOf<Any?, Any?>(kCIImageApplyOrientationProperty to true))

    actual fun size(path: String): Pair<Int, Int>? = autoreleasepool {
        if (PhotoFormats.isRaw(path)) return@autoreleasepool PhotoRaw.size(path)
        open(path)?.extent?.useContents { if (size.width > 0 && size.height > 0) size.width.toInt() to size.height.toInt() else null }
    }

    /** La imagen pasa a memoria (4 bytes por píxel), se trabaja ahí mismo fila a fila con el código común y vuelve a Core Image. */
    private fun detailed(img: CIImage, passes: List<PixelPass>, w: Int, h: Int, cs: CGColorSpaceRef): CIImage? {
        val line = w * 4L; val data = NSMutableData.dataWithLength((line * h).convert()) ?: return null
        val px = data.mutableBytes?.reinterpret<UByteVar>() ?: return null
        context.render(img, toBitmap = px, rowBytes = line.convert(), bounds = CGRectMake(0.0, 0.0, w.toDouble(), h.toDouble()), format = kCIFormatRGBA8, colorSpace = cs)
        passes.forEach { d -> d.run(w, h, { y, row -> var i = y * line; for (x in 0 until w) { row[x] = (px[i + 3].toInt() shl 24) or (px[i].toInt() shl 16) or (px[i + 1].toInt() shl 8) or px[i + 2].toInt(); i += 4 } }) { y, row ->
            var i = y * line; for (x in 0 until w) { val c = row[x]; px[i] = (c shr 16).toUByte(); px[i + 1] = (c shr 8).toUByte(); px[i + 2] = c.toUByte(); px[i + 3] = (c ushr 24).toUByte(); i += 4 }
        } }
        return CIImage.imageWithBitmapData(data, bytesPerRow = line.convert(), size = CGSizeMake(w.toDouble(), h.toDouble()), format = kCIFormatRGBA8, colorSpace = cs)
    }

    /** Una foto de zona o una copia desplazada, dibujada a tiras: entera ocuparía tanta memoria como el resultado. Solo el trozo de [w] columnas desde [left], y de la fila [top] a la [end], de un resultado de alto [h]. */
    private class Strips(private val img: CIImage, private val w: Int, private val h: Int, private val cs: CGColorSpaceRef, /** Entre cuántas se reparte la memoria. */ share: Int = 1, private val left: Int = 0, private val top: Int = 0, private val end: Int = h) : PixelRows {
        private val tall = (4_000_000 / share / maxOf(1, w)).coerceIn(1, maxOf(1, end - top)); private val line = w * 4L; private val data = NSMutableData.dataWithLength((line * tall).convert()); private var from = -1
        val ready: Boolean get() = data != null
        override fun row(y: Int, out: IntArray) {
            val px = data!!.mutableBytes!!.reinterpret<UByteVar>(); val at = top + (y - top) / tall * tall
            if (at != from) autoreleasepool { val n = minOf(tall, end - at); context.render(img, toBitmap = px, rowBytes = line.convert(), bounds = CGRectMake(left.toDouble(), (h - at - n).toDouble(), w.toDouble(), n.toDouble()), format = kCIFormatRGBA8, colorSpace = cs); from = at }
            var i = (y - at) * line; for (x in left until left + w) { out[x] = (px[i].toInt() shl 16) or (px[i + 1].toInt() shl 8) or px[i + 2].toInt(); i += 4 }
        }
    }

    /**
     * Con perspectiva: CIPerspectiveTransform (iOS 5) lleva las esquinas de la imagen a cuatro puntos. Antes se reduce lo que sobre, para no
     * saltarse píxeles, y se deja un margen del borde prolongado. [img]: sin fin, con la foto, de alto [h], desde (0, 0).
     */
    private fun tilted(img: CIImage, h: Double, plan: RenderPlan): CIImage {
        val k = minOf(1.0, plan.sharpest); val t = plan.patch(2 / k); val c = t.c * k; val s = t.s * k
        // Core Image cuenta desde abajo; el plan, desde arriba. La foto se gira como dice el trozo y se reduce.
        val small = img.imageByApplyingTransform(CGAffineTransformMake(c, s, -s, c, s * h, -c * h), highQualityDownsample = true).imageByCroppingToRect(CGRectMake(t.u * k, -(t.v + t.h) * k, t.w * k, t.h * k))
        val to = t.to.map { (x, y) -> CIVector.vectorWithX(x, Y = plan.height - y) }
        return small.imageByApplyingFilter("CIPerspectiveTransform", withInputParameters = mapOf<Any?, Any?>("inputTopLeft" to to[0], "inputTopRight" to to[1], "inputBottomRight" to to[2], "inputBottomLeft" to to[3]))
    }

    /** Una foto abierta: si es RAW, ya revelada y reducida [kx] y [ky]. */
    private class Opened(val img: CIImage, val kx: Double? = null, val ky: Double? = null)
    /** Null si no se puede leer. */
    private fun opened(path: String, whole: RenderPlan): Opened? {
        // Un RAW sale revelado, y ya reducido si no hace falta tanto. Lo que se pase de blanco o de negro se corta aquí: la vista previa parte
        // de una copia que ya no lo tiene, y lo exportado tiene que salir igual.
        return if (PhotoFormats.isRaw(path)) PhotoRaw.develop(path, whole.raw, minOf(1.0, whole.sharpest))?.let { (img, kx, ky) -> Opened(img.imageByApplyingFilter("CIColorClamp", withInputParameters = emptyMap<Any?, Any?>()), kx, ky) }
        else open(path)?.let { Opened(it) }
    }

    /** La foto colocada y con el color de toda ella. */
    private fun picture(of: Opened, whole: RenderPlan): CIImage {
        val src = of.img; val plan = if (of.kx != null && of.ky != null) whole.reduced(of.kx, of.ky) else whole
        // Sin metadatos: la orientación ya está aplicada y no debe volver a escribirse.
        val clean = src.imageBySettingProperties(emptyMap<Any?, Any?>())
        val (ox, oy, h) = clean.extent.useContents { Triple(origin.x, origin.y, size.height) }
        // El borde se prolonga antes de transformar: si no, el último píxel sale mezclado con transparente. Se recorta al final.
        val endless = clean.imageByApplyingTransform(CGAffineTransformMake(1.0, 0.0, 0.0, 1.0, -ox, -oy)).imageByClampingToExtent()
        val moved = (if (plan.flat) plan.bottomLeft(h.toInt()).let { p -> endless.imageByApplyingTransform(CGAffineTransformMake(p.a, p.b, p.c, p.d, p.tx, p.ty), highQualityDownsample = true) } else tilted(endless, h, plan))
            // Lo transparente, sobre blanco y antes del color, igual que en el ordenador: un JPEG no guarda transparencia.
            .imageByCompositingOverImage(CIImage.imageWithColor(CIColor.whiteColor))
        return ColorPass(plan.color, plan.tone).on(moved).imageByCroppingToRect(CGRectMake(0.0, 0.0, plan.width.toDouble(), plan.height.toDouble()))
    }

    actual fun render(path: String, plan: RenderPlan, quality: Float, out: String): String? = autoreleasepool {
        val src = opened(path, plan) ?: return@autoreleasepool "No se puede leer la foto."; val flat = picture(src, plan)
        val under = plan.photos.map { u -> u.plan(plan).let { p -> picture(opened(u.path, p) ?: return@autoreleasepool RenderPlan.NO_PHOTO, p) } }
        val cs = CGColorSpaceCreateWithName(kCGColorSpaceSRGB) ?: return@autoreleasepool "Sin espacio de color sRGB."
        val pics = under.map { Strips(it, plan.width, plan.height, cs) }
        // De cada copia solo se dibuja el trozo donde se ha pintado.
        val moved = plan.copies; val sheets = moved.map { c -> if (c.path == null) src else opened(c.path, c.plan) ?: run { CGColorSpaceRelease(cs); return@autoreleasepool RenderPlan.NO_PATCH } }
        val copies = moved.mapIndexed { n, it -> Strips(picture(sheets[n], it.plan), it.right - it.left, plan.height, cs, moved.size, it.left, it.top, it.bottom) }
        if (copies.any { !it.ready }) { CGColorSpaceRelease(cs); return@autoreleasepool "No hay memoria para dibujar lo clonado a este tamaño." }
        if (pics.any { !it.ready }) { CGColorSpaceRelease(cs); return@autoreleasepool "No hay memoria para poner la otra foto a este tamaño." }
        val img = (plan.passes(out, multiplied = true, pics, copies) + listOfNotNull(plan.inked(multiplied = true))).takeIf { it.isNotEmpty() }?.let { l ->
            detailed(flat, l, plan.width, plan.height, cs) ?: run { CGColorSpaceRelease(cs); return@autoreleasepool "No hay memoria para aplicar los efectos (zonas, clonado, detalle, viñeta, luces, grano, marco, textos o dibujos) a este tamaño." }
        } ?: flat
        // Se escribe aparte y se cambia de golpe: un fallo no deja medio archivo.
        val fm = NSFileManager.defaultManager
        fm.createDirectoryAtPath(out.substringBeforeLast('/'), withIntermediateDirectories = true, attributes = null, error = null)
        val tmp = "$out.part"
        fm.removeItemAtPath(tmp, error = null)
        // El PNG guarda lo transparente; desde iOS 11.
        val ok = if (RenderPlan.png(out)) context.writePNGRepresentationOfImage(img, toURL = NSURL.fileURLWithPath(tmp), format = kCIFormatRGBA8, colorSpace = cs, options = emptyMap<Any?, Any?>(), error = null)
        else context.writeJPEGRepresentationOfImage(img, toURL = NSURL.fileURLWithPath(tmp), colorSpace = cs,
            options = mapOf<Any?, Any?>(CFBridgingRelease(CFRetain(kCGImageDestinationLossyCompressionQuality)) to quality.toDouble()), error = null)
        CGColorSpaceRelease(cs)
        if (!ok) { fm.removeItemAtPath(tmp, error = null); return@autoreleasepool "No se pudo escribir la imagen (¿falta espacio?)." }
        fm.removeItemAtPath(out, error = null)
        if (!fm.moveItemAtPath(tmp, toPath = out, error = null)) { fm.removeItemAtPath(tmp, error = null); return@autoreleasepool "No se pudo guardar la imagen." }
        lockAwayUnlessOpen(out)
        null
    }
}
