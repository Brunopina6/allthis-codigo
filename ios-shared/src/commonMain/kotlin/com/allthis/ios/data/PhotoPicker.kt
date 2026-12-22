package com.allthis.ios.data

/** Formatos que el editor guarda tal cual. RAW y animaciones no están: no se anuncia lo que no se ha probado. */
object PhotoFormats {
    /** Identificador de tipo de Apple → extensión de la copia. */
    private val byType = mapOf("public.jpeg" to "jpg", "public.heic" to "heic", "public.heif" to "heif", "public.png" to "png", "org.webmproject.webp" to "webp", "public.tiff" to "tif")
    val extensions = byType.values.toSet()

    /** De los tipos que ofrece la foto, en su orden (el primero es el del archivo original), el primero que se admite. */
    fun choose(types: List<String>): Pair<String, String>? = types.firstNotNullOfOrNull { t -> byType[t]?.let { t to it } }

    fun label(file: String) = when (val e = file.substringAfterLast('.')) { "jpg" -> "JPEG"; "tif" -> "TIFF"; "webp" -> "WebP"; else -> e.uppercase() }

    /** Puede tener partes transparentes, que en un JPEG salen en blanco. */
    fun mayBeTransparent(file: String) = file.substringAfterLast('.') in setOf("png", "webp", "tif")
}

/** Selector de fotos del editor: entrega el archivo original, con sus mismos bytes. */
internal expect object PhotoPicker {
    /**
     * Abre el selector del sistema. [onStart] avisa de que ya hay foto elegida y se está trayendo (de iCloud puede tardar). [onResult]
     * llega en el hilo de la interfaz: la ruta de una copia temporal, o null y el motivo (null y null si se cancela).
     */
    fun pick(onStart: () -> Unit, onResult: (String?, String?) -> Unit)
    /** Deja de traer la foto elegida. */
    fun cancel()
}
