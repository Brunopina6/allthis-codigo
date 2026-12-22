package com.allthis.ios.ui

import androidx.compose.ui.graphics.ImageBitmap

/** PNG (con transparencia) o JPEG con [quality] de 0 a 100. Null si no se ha podido. */
internal expect fun encodeImage(image: ImageBitmap, png: Boolean, quality: Int): ByteArray?
