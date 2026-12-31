package com.allthis.ios.ui

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorInfo
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo

/** Skia, el mismo motor con el que Compose dibuja aquí. */
internal actual fun encodeImage(image: ImageBitmap, png: Boolean, quality: Int): ByteArray? {
    val img = Image.makeFromBitmap(image.asSkiaBitmap())
    return try { img.encodeToData(if (png) EncodedImageFormat.PNG else EncodedImageFormat.JPEG, quality)?.let { d -> try { d.bytes } finally { d.close() } } } finally { img.close() }
}

internal actual fun ImageBitmap.freeze() { asSkiaBitmap().setImmutable() }
internal actual fun ImageBitmap.release() = asSkiaBitmap().close()
internal actual fun alphaImage(w: Int, h: Int, alpha: ByteArray): ImageBitmap = Bitmap().apply { check(installPixels(ImageInfo(ColorInfo(ColorType.ALPHA_8, ColorAlphaType.PREMUL, null), w, h), alpha, w)); setImmutable() }.asComposeImageBitmap()
internal actual fun colorImage(w: Int, h: Int, argb: IntArray): ImageBitmap { val b = ByteArray(w * h * 4); for (i in argb.indices) { val c = argb[i]; b[i * 4] = c.toByte(); b[i * 4 + 1] = (c shr 8).toByte(); b[i * 4 + 2] = (c shr 16).toByte(); b[i * 4 + 3] = (c ushr 24).toByte() }
    return Bitmap().apply { check(installPixels(ImageInfo(ColorInfo(ColorType.BGRA_8888, ColorAlphaType.PREMUL, null), w, h), b, w * 4)); setImmutable() }.asComposeImageBitmap() }
