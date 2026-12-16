package com.allthis.ios.data

/**
 * Lo que se ha escrito en File Finder, separado en palabras y extensiones («vlc apk», «manual.pdf», «*.iso ubuntu», «ext:pdf chopin»).
 * Antes la extensión se mandaba a GitHub como una palabra más y se exigía dentro del nombre SIN extensión: no podía coincidir nunca.
 */
data class FinderTerms(val words: List<String>, val exts: List<String>) {
    /** Lo que se pregunta a cada sitio. Con solo una extensión («pdf»), la propia extensión: los sitios no admiten búsquedas vacías. */
    val text: String get() = words.joinToString(" ").ifBlank { exts.joinToString(" ") }

    /** ¿El nombre termina en alguna de las extensiones pedidas? Sin extensiones, siempre. */
    fun acceptsExt(name: String): Boolean = exts.isEmpty() || name.lowercase().let { n -> exts.any { n.endsWith(".$it") } }

    companion object {
        /** Extensiones que se reconocen escritas sin punto, y solo como ÚLTIMA palabra: «vlc apk» sí, «pdf reader» no. */
        val known = setOf(
            "apk", "apks", "xapk", "apkm", "aab", "ipa", "exe", "msi", "dmg", "pkg", "deb", "rpm", "appimage", "iso", "img", "jar",
            "zip", "rar", "7z", "gz", "xz", "bz2", "tar", "pdf", "epub", "mobi", "djvu", "doc", "docx", "odt", "xls", "xlsx", "ods", "ppt", "pptx", "odp",
            "txt", "csv", "json", "xml", "mp3", "flac", "ogg", "oga", "opus", "wav", "m4a", "mp4", "mkv", "webm", "ogv", "avi", "srt",
            "jpg", "jpeg", "png", "gif", "svg", "webp", "tif", "tiff", "stl", "ttf", "otf", "bin",
        )
        private val filler = setOf("de", "del", "la", "el", "los", "las", "un", "una", "para", "y", "en", "con", "the", "of", "for", "and", "descargar", "download", "bajar")
        private val prefixed = Regex("^(?:ext|filetype|tipo|extension):\\.?([a-z0-9]{1,8})$")
        private val starred = Regex("^\\*?\\.([a-z0-9]{1,8})$")

        fun parse(query: String): FinderTerms {
            val exts = LinkedHashSet<String>()
            val rest = ArrayList<String>()
            val tokens = TextNorm.normalize(query).split(' ').filter { it.isNotBlank() }
            tokens.forEachIndexed { i, t ->
                val explicit = (prefixed.find(t) ?: starred.find(t))?.groupValues?.get(1)
                val dotted = t.substringAfterLast('.', "").takeIf { it in known && t.length > it.length + 1 }
                when {
                    explicit != null -> exts += explicit
                    dotted != null -> { exts += dotted; rest += t.dropLast(dotted.length + 1) }
                    i == tokens.lastIndex && t in known && i > 0 -> exts += t
                    else -> rest += t
                }
            }
            // Los signos que significan algo en un nombre («c++», «notepad++») se quedan fuera: los sitios los leen como órdenes.
            val words = rest.flatMap(TextNorm::words)
            return FinderTerms(words.filterNot { it in filler }.ifEmpty { words }.distinct(), exts.toList().withTwins())
        }

        /** «jpg» también encuentra «.jpeg», y al revés: son el mismo formato. */
        private fun List<String>.withTwins(): List<String> = flatMap { e ->
            when (e) { "jpg", "jpeg" -> listOf("jpg", "jpeg"); "tif", "tiff" -> listOf("tif", "tiff"); "ogg", "oga" -> listOf("ogg", "oga"); else -> listOf(e) }
        }.distinct()
    }
}
