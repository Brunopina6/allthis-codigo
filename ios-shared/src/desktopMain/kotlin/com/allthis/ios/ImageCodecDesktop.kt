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
