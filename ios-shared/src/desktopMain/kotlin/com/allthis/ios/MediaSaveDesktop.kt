package com.allthis.ios.data

/** En el ordenador se apunta lo que se guardaría en el iPhone. */
internal actual object MediaSave {
    val saved = mutableListOf<Pair<ByteArray, Boolean>>()
    var copied: ByteArray? = null
    var refuse: String? = null
    actual fun toPhotos(bytes: ByteArray, video: Boolean, done: (String?) -> Unit) { if (refuse == null) saved += bytes to video; done(refuse) }
    actual fun copyImage(png: ByteArray) { copied = png }
}
