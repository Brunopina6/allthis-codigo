package com.allthis.ios.ui

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image

/** Skia, el mismo motor con el que Compose dibuja aquí. */
internal actual fun encodeImage(image: ImageBitmap, png: Boolean, quality: Int): ByteArray? {
    val img = Image.makeFromBitmap(image.asSkiaBitmap())
    return try { img.encodeToData(if (png) EncodedImageFormat.PNG else EncodedImageFormat.JPEG, quality)?.let { d -> try { d.bytes } finally { d.close() } } } finally { img.close() }
}

internal actual fun ImageBitmap.freeze() { asSkiaBitmap().setImmutable() }
internal actual fun ImageBitmap.release() = asSkiaBitmap().close()
