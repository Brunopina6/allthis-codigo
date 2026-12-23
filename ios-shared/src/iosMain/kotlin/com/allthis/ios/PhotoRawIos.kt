package com.allthis.ios.data

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.autoreleasepool
import kotlinx.cinterop.useContents
import platform.CoreImage.CIImage
import platform.CoreImage.CIRAWFilter
import platform.Foundation.NSURL

/** CIRAWFilter (iOS 15). PENDIENTE de comprobar en un iPhone: en Windows solo se compila. */
@OptIn(ExperimentalForeignApi::class)
actual object PhotoRaw {
    private fun filter(path: String): CIRAWFilter? = CIRAWFilter.filterWithImageURL(NSURL.fileURLWithPath(path))

    actual fun info(path: String): RawInfo? = autoreleasepool {
        val f = filter(path) ?: return@autoreleasepool null
        if (f.outputImage == null) return@autoreleasepool null
        RawInfo(f.neutralTemperature, f.neutralTint, f.localToneMapAmount.takeIf { f.localToneMapSupported }, f.luminanceNoiseReductionAmount.takeIf { f.luminanceNoiseReductionSupported }, f.colorNoiseReductionAmount.takeIf { f.colorNoiseReductionSupported })
    }

    private fun CIImage.dims() = extent.useContents { size.width to size.height }

    /** Las medidas ya giradas. Se miran en la imagen revelada: `nativeSize` no cuenta la orientación. */
    internal fun size(path: String): Pair<Int, Int>? = filter(path)?.outputImage?.dims()?.let { (w, h) -> if (w > 0 && h > 0) w.toInt() to h.toInt() else null }

    /** Revelada con [l], y lo que mide de ancho y de alto respecto a la entera. Si basta con [k] del tamaño, sale más pequeña y mucho antes. */
    internal fun develop(path: String, l: RawLook, k: Double): Triple<CIImage, Double, Double>? {
        val f = filter(path) ?: return null
        // En los colores normales de una pantalla: el editor trabaja y exporta en sRGB.
        f.extendedDynamicRangeAmount = 0f
        f.exposure = l.exposure; f.boostShadowAmount = l.shadows
        // Poner una temperatura sin tinte dejaría el otro sin decidir: van los dos.
        if (l.temperature != null || l.tint != null) { val t = l.temperature ?: f.neutralTemperature; val i = l.tint ?: f.neutralTint; f.neutralTemperature = t; f.neutralTint = i }
        l.tone?.let { if (f.localToneMapSupported) f.localToneMapAmount = it }
        l.noise?.let { if (f.luminanceNoiseReductionSupported) f.luminanceNoiseReductionAmount = it }
        l.colorNoise?.let { if (f.colorNoiseReductionSupported) f.colorNoiseReductionAmount = it }
        val whole = f.outputImage ?: return null; val (w, h) = whole.dims(); if (w <= 0 || h <= 0) return null
        if (k < 1) {
            f.scaleFactor = k.toFloat(); val small = f.outputImage; val (sw, sh) = small?.dims() ?: (0.0 to 0.0)
            // Si sale más pequeña de lo pedido, se vería borrosa: entonces, la entera.
            if (small != null && sw >= w * k * 0.98 && sh >= h * k * 0.98) return Triple(small, sw / w, sh / h)
        }
        return Triple(whole, 1.0, 1.0)
    }
}
