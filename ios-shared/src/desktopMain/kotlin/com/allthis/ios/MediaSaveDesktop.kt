package com.allthis.ios.data

/** En el ordenador se apunta lo que se guardaría en el iPhone. */
internal actual object MediaSave {
    val saved = mutableListOf<Pair<ByteArray, Boolean>>()
    var copied: ByteArray? = null
    var refuse: String? = null
    /** Pruebas: a partir de cuántas guardadas falla (null = nunca). */
    var room: Int? = null
    /** Pruebas: algo que pasa justo después de guardar una. */
    var onSave: () -> Unit = {}
    actual fun toPhotos(bytes: ByteArray, video: Boolean, done: (String?) -> Unit) { if (room?.let { saved.size >= it } == true) return done("Fotos está llena."); if (refuse == null) { saved += bytes to video; onSave() }; done(refuse) }
    /** Pruebas: las que han llegado como archivo. */
    val files = mutableListOf<String>()
    actual fun fileToPhotos(path: String, video: Boolean, done: (String?) -> Unit) { files += path; toPhotos(java.io.File(path).readBytes(), video, done) }
    actual fun copyImage(png: ByteArray) { copied = png }
}
