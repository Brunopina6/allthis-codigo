package com.allthis.ios.ui

import androidx.compose.ui.graphics.ImageBitmap

/** PNG (con transparencia) o JPEG con [quality] de 0 a 100. Null si no se ha podido. */
internal expect fun encodeImage(image: ImageBitmap, png: Boolean, quality: Int): ByteArray?

/** Ya no se va a pintar más en ella: así Skia la dibuja sin copiarla entera en cada fotograma. */
internal expect fun ImageBitmap.freeze()

/** Suelta ya sus píxeles, sin esperar al recolector. Solo para una imagen que nadie más usa. */
internal expect fun ImageBitmap.release()
