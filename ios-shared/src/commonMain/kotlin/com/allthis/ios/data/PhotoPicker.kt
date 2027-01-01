package com.allthis.ios.data

/** Formatos que el editor guarda tal cual. Las animaciones no están. */
object PhotoFormats {
    /** Identificador de tipo de Apple → extensión de la copia. */
    private val byType = mapOf("public.jpeg" to "jpg", "public.heic" to "heic", "public.heif" to "heif", "public.png" to "png", "org.webmproject.webp" to "webp", "public.tiff" to "tif")
    val extensions = byType.values.toSet()
    /** RAW: solo como foto principal de un proyecto. Cada iPhone sabe revelar unas cámaras; si no puede con una, se dice. */
    val raws = setOf("dng", "cr2", "cr3", "nef", "nrw", "arw", "raf", "orf", "rw2", "pef", "srw", "rwl", "3fr", "fff", "iiq", "sr2", "srf", "erf", "mos", "mrw", "dcr", "kdc", "crw", "gpr")
    fun isRaw(file: String) = file.substringAfterLast('.').lowercase() in raws
    /** Un archivo elegido por su nombre: con qué extensión se guarda, o null si no se admite. */
    fun ofFile(name: String): String? = when (val e = name.substringAfterLast('.', "").lowercase()) { "jpeg" -> "jpg"; "tiff" -> "tif"; in extensions, in raws -> e; else -> null }

    /** De los tipos que ofrece la foto, en su orden (el primero es el del archivo original), el primero que se admite. */
    fun choose(types: List<String>): Pair<String, String>? = types.firstNotNullOfOrNull { t -> byType[t]?.let { t to it } }

    /** Qué intentar traer, en orden: el RAW si se quiere y lo hay, y la versión normal. [raw]: la extensión de un tipo si es RAW. */
    fun choices(types: List<String>, raw: (String) -> String?): List<Pair<String, String>> =
        listOfNotNull(types.firstNotNullOfOrNull { t -> raw(t)?.lowercase()?.takeIf { it in raws }?.let { t to it } }, choose(types))

    fun label(file: String) = when (val e = file.substringAfterLast('.')) { "jpg" -> "JPEG"; "tif" -> "TIFF"; "webp" -> "WebP"; in raws -> "RAW (${e.uppercase()})"; else -> e.uppercase() }

    /** Puede tener partes transparentes, que en un JPEG salen en blanco. */
    fun mayBeTransparent(file: String) = file.substringAfterLast('.') in setOf("png", "webp", "tif")
}

/** Selector de fotos del editor: entrega el archivo original, con sus mismos bytes. */
internal expect object PhotoPicker {
    /**
     * Abre el selector del sistema. [onStart] avisa de que ya hay foto elegida y se está trayendo (de iCloud puede tardar). [onResult]
     * llega en el hilo de la interfaz: la ruta de una copia temporal, o null y el motivo (null y null si se cancela). Con [raw] se pide
     * el RAW si lo hay; si Fotos solo da la versión normal, llega esa ruta y, además, el aviso.
     */
    fun pick(raw: Boolean, onStart: () -> Unit, onResult: (String?, String?) -> Unit)
    /** Lo mismo con un archivo de la app Archivos, RAW o no. */
    fun pickFile(onResult: (String?, String?) -> Unit)
    /** Varias fotos, en el orden en que se eligen, y su versión normal si son RAW. [onStart]: cuántas vienen. Llegan las que se han podido traer y, aparte, el motivo de cada una de las demás. Al cancelar no llega ninguna. */
    fun pickMany(limit: Int, onStart: (Int) -> Unit, onResult: (List<String>, List<String>) -> Unit)
    /** Deja de traer lo elegido. */
    fun cancel()
}

/**
 * Lo que se intenta traer de una foto de Fotos que ofrece [types]: el RAW si se quiere ([want]) y, si no llega o este iPhone no lo sabe
 * revelar, su versión normal. [raw]: la extensión de un tipo si es RAW.
 */
internal class PhotoArrival(types: List<String>, private val want: Boolean, raw: (String) -> String?) {
    private val hasRaw = types.any { raw(it) != null }
    private val tries = PhotoFormats.choices(types) { if (want) raw(it) else null }
    private var at = 0; private var unreadable = false
    /** Tipo y extensión de lo que toca traer; null si no hay nada que sirva, y entonces [nothing] dice por qué. */
    val now: Pair<String, String>? get() = tries.getOrNull(at)
    val nothing: String get() = if (!hasRaw) NOT_A_PHOTO else if (want) "El editor no admite el RAW de esa cámara." else "Aquí no se puede poner un RAW. Elige su versión JPEG o HEIC."

    /** Ha llegado [path] (null: Fotos no lo da). False: no sirve y ahora toca traer [now]. Mira el archivo: fuera del hilo de la interfaz. */
    fun take(path: String?): Boolean {
        if (at == tries.lastIndex || path != null && !(PhotoFormats.isRaw(path) && !PhotoProjects.fits(path))) return true
        unreadable = path != null; at++; return false
    }
    /** Lo que hay que contar de lo que ha llegado; null si es lo que se quería. */
    val note: String? get() = if (!want || !hasRaw || now?.second in PhotoFormats.raws) null else if (at == 0) RAW_UNKNOWN else if (unreadable) RAW_UNREADABLE else RAW_AS_NORMAL
    /** Fotos no ha dado nada. */
    val missing: String get() = if (now?.second in PhotoFormats.raws) "Fotos no ha entregado ese RAW. Si está en iCloud, hace falta conexión. También puedes guardarlo en Archivos y abrirlo desde ahí." else "No se ha podido traer esa foto. Si está en iCloud, hace falta conexión."
}

/** Lo que hay que decir de las fotos que no han entrado, por sus motivos. */
internal const val NO_PICKER = "No se puede abrir el selector ahora. Vuelve a intentarlo."
internal fun lostPhotos(why: List<String>): String? = if (why.isEmpty()) null else if (why == listOf(NO_PICKER)) NO_PICKER else (if (why.size == 1) "Una foto no ha entrado. " else "${why.size} fotos no han entrado. ") + why.distinct().joinToString(" ")

internal const val RAW_UNREADABLE = "Este iPhone no puede abrir el RAW de esa foto y se ha abierto su versión normal: está en tus proyectos."
internal const val RAW_AS_NORMAL = "Fotos no ha entregado el RAW de esa foto y se ha abierto su versión normal: está en tus proyectos. Para revelar el RAW, guárdalo en Archivos desde Fotos y ábrelo desde ahí."
internal const val RAW_UNKNOWN = "El editor no admite el RAW de esa cámara y se ha abierto su versión normal: está en tus proyectos."
internal const val NOT_A_PHOTO = "El editor no admite ese formato (por ejemplo, una animación)."
