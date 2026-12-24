package com.allthis.ios.data

/** Guardar en Fotos y copiar una imagen, solo al pulsarlo. Pide permiso para añadir, no para ver la fototeca. */
internal expect object MediaSave {
    /** [done] recibe null si se ha guardado, o el motivo. Puede llegar por otro hilo. */
    fun toPhotos(bytes: ByteArray, video: Boolean, done: (String?) -> Unit)
    /** Lo mismo con una imagen o un vídeo que ya está en el archivo [path]: Fotos hace su copia y el archivo sigue donde estaba. */
    fun fileToPhotos(path: String, video: Boolean, done: (String?) -> Unit)
    fun copyImage(png: ByteArray)
}
