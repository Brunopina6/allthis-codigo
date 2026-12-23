package com.allthis.ios.data

import java.awt.image.BufferedImage
import kotlin.math.pow

/** En el ordenador no se revela ningún RAW. Con [fake], las pruebas usan imágenes corrientes con extensión de RAW y un revelado aproximado. */
actual object PhotoRaw {
    var fake: RawInfo? = null
    /** Cuántas veces se ha revelado. */
    var times = 0
    actual fun info(path: String): RawInfo? = fake?.takeIf { PhotoFormats.isRaw(path) && PhotoEngine.size(path) != null }

    internal fun develop(im: BufferedImage, l: RawLook): BufferedImage {
        times++; val f = fake!!; val warm = ((l.temperature ?: f.temperature) / f.temperature).toDouble().pow(0.5); val green = 1 - ((l.tint ?: f.tint) - f.tint) / 400.0; val gain = 2.0.pow(l.exposure.toDouble())
        val out = BufferedImage(im.width, im.height, BufferedImage.TYPE_INT_RGB)
        fun one(v: Int, k: Double): Int { val x = v / 255.0 * k * gain; return ((x + (l.shadows - 1) * 0.2 * x * (1 - x)).coerceIn(0.0, 1.0) * 255 + 0.5).toInt() }
        for (y in 0 until im.height) for (x in 0 until im.width) { val p = im.getRGB(x, y); out.setRGB(x, y, (one((p shr 16) and 255, warm) shl 16) or (one((p shr 8) and 255, green) shl 8) or one(p and 255, 1 / warm)) }
        return out
    }
}
