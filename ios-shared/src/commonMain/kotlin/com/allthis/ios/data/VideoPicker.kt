package com.allthis.ios.data

object VideoFormats {
    val extensions = setOf("mov", "mp4", "m4v")
    fun ofFile(name: String): String? = name.substringAfterLast('.', "").lowercase().takeIf { it in extensions }
    const val NOT_A_VIDEO = "Ese archivo no es un vídeo que se pueda usar aquí."
}

object AudioFormats {
    val extensions = setOf("m4a", "mp3", "wav", "aac", "aif", "aiff", "caf", "flac")
    fun ofFile(name: String): String? = name.substringAfterLast('.', "").lowercase().takeIf { it in extensions }
    const val NOT_AUDIO = "Ese archivo no es un audio que se pueda usar aquí."
}

/** Elegir vídeos con el selector del iPhone, que no pide permiso de Fotos. Entrega copias en carpetas temporales propias, en el orden elegido. */
internal expect object VideoPicker {
    /** [onStart]: cuántos se han elegido y se están trayendo. [onResult]: los que han llegado y, si falta alguno, por qué. */
    fun pick(limit: Int, onStart: (Int) -> Unit, onResult: (List<String>, String?) -> Unit)
    fun pickFile(onResult: (List<String>, String?) -> Unit)
    /** Un audio de Archivos. La copia conserva su nombre. */
    fun pickSound(onResult: (String?, String?) -> Unit)
    fun cancel()
}
