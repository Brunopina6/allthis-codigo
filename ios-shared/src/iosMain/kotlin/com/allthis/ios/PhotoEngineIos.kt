package com.allthis.ios.data

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.autoreleasepool
import kotlinx.cinterop.convert
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import platform.CoreGraphics.CGAffineTransformMake
import platform.CoreGraphics.CGColorSpaceCreateWithName
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.kCGColorSpaceSRGB
import platform.CoreImage.CIColor
import platform.CoreImage.CIContext
import platform.CoreImage.writeJPEGRepresentationOfImage
import platform.CoreImage.CIImage
import platform.CoreImage.CIVector
import platform.CoreImage.kCIContextWorkingColorSpace
import platform.CoreImage.kCIImageApplyOrientationProperty
import platform.ImageIO.kCGImageDestinationLossyCompressionQuality
import platform.CoreFoundation.CFRetain
import platform.Foundation.CFBridgingRelease
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSURL
import platform.Foundation.create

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
        open(path)?.extent?.useContents { if (size.width > 0 && size.height > 0) size.width.toInt() to size.height.toInt() else null }
    }

    actual fun render(path: String, plan: RenderPlan, quality: Float, out: String): String? = autoreleasepool {
        val src = open(path) ?: return@autoreleasepool "No se puede leer la foto."
        // Sin metadatos: la orientación ya está aplicada y no debe volver a escribirse.
        val clean = src.imageBySettingProperties(emptyMap<Any?, Any?>())
        val (ox, oy, h) = clean.extent.useContents { Triple(origin.x, origin.y, size.height) }
        val p = plan.bottomLeft(h.toInt())
        // El borde se prolonga antes de transformar: si no, el último píxel sale mezclado con transparente. Se recorta al final.
        val moved = clean.imageByApplyingTransform(CGAffineTransformMake(1.0, 0.0, 0.0, 1.0, -ox, -oy)).imageByClampingToExtent()
            .imageByApplyingTransform(CGAffineTransformMake(p.a, p.b, p.c, p.d, p.tx, p.ty), highQualityDownsample = true)
            // Lo transparente, sobre blanco y antes del color, igual que en el ordenador: un JPEG no guarda transparencia.
            .imageByCompositingOverImage(CIImage.imageWithColor(CIColor.whiteColor))
        val m = plan.color
        val colored = if (m.contentEquals(PhotoColor.identity)) moved else {
            fun v(i: Int) = CIVector.vectorWithX(m[i * 5].toDouble(), Y = m[i * 5 + 1].toDouble(), Z = m[i * 5 + 2].toDouble(), W = m[i * 5 + 3].toDouble())
            // CIColorMatrix y CIColorClamp por nombre (iOS 8), con el método de instancia de CIImage.
            moved.imageByApplyingFilter("CIColorMatrix", withInputParameters = mapOf<Any?, Any?>(
                "inputRVector" to v(0), "inputGVector" to v(1), "inputBVector" to v(2), "inputAVector" to v(3),
                "inputBiasVector" to CIVector.vectorWithX(m[4].toDouble(), Y = m[9].toDouble(), Z = m[14].toDouble(), W = m[19].toDouble()),
            )).imageByApplyingFilter("CIColorClamp", withInputParameters = emptyMap<Any?, Any?>())
        }
        // La tabla de color es la misma que lee el ordenador. CIColorCube existe desde iOS 8; actúa en el espacio de trabajo, que aquí es sRGB.
        val toned = plan.tone?.let { t ->
            val data = t.table.usePinned { NSData.create(bytes = it.addressOf(0), length = (t.table.size * 4).convert()) }
            colored.imageByApplyingFilter("CIColorCube", withInputParameters = mapOf<Any?, Any?>("inputCubeDimension" to ToneMap.SIDE, "inputCubeData" to data))
        } ?: colored
        val img = toned.imageByCroppingToRect(CGRectMake(0.0, 0.0, plan.width.toDouble(), plan.height.toDouble()))
        val cs = CGColorSpaceCreateWithName(kCGColorSpaceSRGB) ?: return@autoreleasepool "Sin espacio de color sRGB."
        // Se escribe aparte y se cambia de golpe: un fallo no deja medio archivo.
        val fm = NSFileManager.defaultManager
        fm.createDirectoryAtPath(out.substringBeforeLast('/'), withIntermediateDirectories = true, attributes = null, error = null)
        val tmp = "$out.part"
        fm.removeItemAtPath(tmp, error = null)
        val ok = context.writeJPEGRepresentationOfImage(img, toURL = NSURL.fileURLWithPath(tmp), colorSpace = cs,
            options = mapOf<Any?, Any?>(CFBridgingRelease(CFRetain(kCGImageDestinationLossyCompressionQuality)) to quality.toDouble()), error = null)
        CGColorSpaceRelease(cs)
        if (!ok) { fm.removeItemAtPath(tmp, error = null); return@autoreleasepool "No se pudo escribir la imagen (¿falta espacio?)." }
        fm.removeItemAtPath(out, error = null)
        if (!fm.moveItemAtPath(tmp, toPath = out, error = null)) { fm.removeItemAtPath(tmp, error = null); return@autoreleasepool "No se pudo guardar la imagen." }
        null
    }
}
