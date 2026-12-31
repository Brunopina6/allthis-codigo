package com.allthis.ios.ui

import androidx.compose.ui.graphics.ImageBitmap

/** PNG (con transparencia) o JPEG con [quality] de 0 a 100. Null si no se ha podido. */
internal expect fun encodeImage(image: ImageBitmap, png: Boolean, quality: Int): ByteArray?

/** Ya no se va a pintar más en ella: así Skia la dibuja sin copiarla entera en cada fotograma. */
internal expect fun ImageBitmap.freeze()

/** Suelta ya sus píxeles, sin esperar al recolector. Solo para una imagen que nadie más usa. */
internal expect fun ImageBitmap.release()

/** Una máscara de [w] × [h], de 0 (no se ve) a 255, para dibujarla encima de otra imagen. */
internal expect fun alphaImage(w: Int, h: Int, alpha: ByteArray): ImageBitmap

/** Una imagen con los colores de [argb], ya multiplicados por su transparencia. */
internal expect fun colorImage(w: Int, h: Int, argb: IntArray): ImageBitmap
