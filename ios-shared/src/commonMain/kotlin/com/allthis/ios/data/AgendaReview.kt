package com.allthis.ios.data

// Revisión de la agenda (8-dic): lo que faltaba de Android en notas (color, carpeta, etiquetas, favoritas y filtros).
// Lógica pura, probada en el ordenador (AgendaRevisionTest).

/** Lo que se edita de una nota además del título y el texto. [tags]: tal como se escriben («hogar, #ideas»). */
data class NoteMeta(
    val color: String = "sage", val folder: String = "", val tags: String = "", val favorite: Boolean = false,
    /** Fijada (9-dic, como el botón del editor de Android); null = no tocar lo que tenga la nota. */
    val pinned: Boolean? = null,
) {
    /** Lo guardado ha pasado de [old] a [new] por otro lado: cambia aquí lo que no se había tocado y respeta lo demás. */
    fun follow(old: NoteMeta, new: NoteMeta) = NoteMeta(if (color == old.color) new.color else color, if (folder == old.folder) new.folder else folder, if (tags == old.tags) new.tags else tags,
        if (favorite == old.favorite) new.favorite else favorite, if (pinned == old.pinned) new.pinned else pinned)

    companion object {
        fun of(n: Note?): NoteMeta = if (n == null) NoteMeta(pinned = false) else NoteMeta(n.color, n.folder, n.tags.joinToString(", "), n.favorite, n.pinned)
    }
}

/** Filtro de la lista de notas, como las cápsulas de Android: todas, favoritas o una carpeta. */
sealed interface NoteFilter {
    data object All : NoteFilter
    data object Favorites : NoteFilter
    data class Folder(val name: String) : NoteFilter
}

object NotesLogic {
    /** «hogar, #ideas,  » → [hogar, ideas] (como `Note.tags` de Android: separadas por comas, sin «#»). */
    fun tags(text: String): List<String> = text.split(',').map { it.trim().removePrefix("#").trim() }.filter { it.isNotEmpty() }.distinct()

    /** Carpetas usadas, ordenadas. */
    fun folders(notes: List<Note>): List<String> = notes.map { it.folder.trim() }.filter { it.isNotEmpty() }.distinct().sortedBy { TextNorm.normalize(it) }

    /**
     * Lista visible: filtro, búsqueda sin tildes en título, texto, carpeta y etiquetas (como `TextNormalizer.matches` de Android)
     * y orden: fijadas primero y luego la más reciente.
     */
    fun visible(notes: List<Note>, filter: NoteFilter, query: String): List<Note> = notes.filter { n ->
        when (filter) {
            NoteFilter.All -> true
            NoteFilter.Favorites -> n.favorite
            is NoteFilter.Folder -> n.folder.trim() == filter.name
        } && (query.isBlank() || TextNorm.matches("${n.title} ${n.body} ${n.folder} ${n.tags.joinToString(" ")}", query))
    }.sortedWith(compareByDescending<Note> { it.pinned }.thenByDescending { it.updatedAt })

    private val tagLine = Regex("""^#\S+(\s+#\S+)*$""")

    /**
     * Notas traídas de Android con versiones anteriores, que metían la carpeta y las etiquetas al final del texto
     * («…\n\nCarpeta: Casa\n\n#hogar #ideas»): si la nota viene de Android (`a-notes-`), aún no tiene carpeta ni etiquetas y los
     * últimos párrafos tienen exactamente ese formato, pasan a su campo. Lo demás no se toca.
     */
    fun fromImportedBody(n: Note): Note {
        if (!n.id.startsWith("a-notes-") || n.folder.isNotEmpty() || n.tags.isNotEmpty()) return n
        val parts = n.body.split("\n\n").toMutableList()
        var tags = emptyList<String>()
        var folder = ""
        if (parts.size >= 1 && tagLine.matches(parts.last().trim()) && !parts.last().contains('\n')) {
            tags = parts.removeAt(parts.lastIndex).trim().split(Regex("\\s+")).map { it.removePrefix("#") }.filter { it.isNotEmpty() }
        }
        val last = parts.lastOrNull()
        if (last != null && last.startsWith("Carpeta: ") && !last.contains('\n') && last.removePrefix("Carpeta: ").isNotBlank()) {
            folder = last.removePrefix("Carpeta: ").trim()
            parts.removeAt(parts.lastIndex)
        }
        if (tags.isEmpty() && folder.isEmpty()) return n
        return n.copy(body = parts.joinToString("\n\n"), folder = folder, tags = tags)
    }
}
