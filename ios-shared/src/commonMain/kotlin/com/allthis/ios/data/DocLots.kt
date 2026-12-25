package com.allthis.ios.data

/** Lo que un cambio en varios documentos puede tocar de cada uno. */
internal data class DocMarks(val category: String, val favorite: Boolean, val inInbox: Boolean, val updatedAt: Long) {
    constructor(d: DocItem) : this(d.category, d.favorite, d.inInbox, d.updatedAt)
}

/**
 * Deshacer de un cambio en varios documentos. Se guarda solo lo cambiado, no el documento entero: el texto se lee por su cuenta y puede
 * llegar después, y eso ni impide deshacer ni se pierde al hacerlo.
 */
internal class DocLotUndo(val steps: Map<String, Pair<DocMarks, DocMarks>>) {
    /** [undone] vuelven a estar como antes; [kept] han cambiado después y se quedan como están; [gone] ya no están. */
    class Result(val docs: List<DocItem>, val undone: Int, val kept: Int, val gone: Int)

    fun revert(docs: List<DocItem>): Result {
        var undone = 0; var kept = 0; var seen = 0
        val next = docs.map { d ->
            val (a, b) = steps[d.id] ?: return@map d
            seen++
            val same = (a.category == b.category || d.category == b.category) && (a.favorite == b.favorite || d.favorite == b.favorite) && (a.inInbox == b.inInbox || d.inInbox == b.inInbox)
            if (!same) { kept++; return@map d }
            undone++
            d.copy(
                category = if (a.category != b.category) a.category else d.category,
                favorite = if (a.favorite != b.favorite) a.favorite else d.favorite,
                inInbox = if (a.inInbox != b.inInbox) a.inInbox else d.inInbox,
                // Vuelve a su sitio de la lista, salvo que se haya guardado otra cosa después.
                updatedAt = if (d.updatedAt == b.updatedAt) a.updatedAt else d.updatedAt,
            )
        }
        return Result(next, undone, kept, steps.size - seen)
    }
}

/** Lo que sale al compartir varios documentos: archivos, o el texto de los enlaces si solo hay enlaces. [left]: lo que no va, dicho. */
internal class DocShare(val files: List<String>, val text: String, val left: String)

internal object DocLots {
    fun undoneText(r: DocLotUndo.Result): String = listOfNotNull(
        if (r.undone > 0) TaskLots.n(r.undone, "documento como estaba.", "documentos como estaban.") else null,
        if (r.kept > 0) TaskLots.n(r.kept, "ha cambiado después y se queda como está.", "han cambiado después y se quedan como están.") else null,
        if (r.gone > 0) TaskLots.n(r.gone, "ya no está.", "ya no están.") else null,
    ).joinToString(" ")

    /**
     * Prepara lo elegido para la hoja de compartir de iOS. Los archivos no se mezclan con texto (cada app elegiría una cosa): si hay alguno,
     * los enlaces se quedan fuera y se dice; y también si un archivo ya no está en el iPhone.
     */
    fun share(docs: List<DocItem>, exists: (String) -> Boolean): DocShare {
        val (links, rest) = docs.partition(Docs::isLink)
        val files = rest.filter { it.path.isNotBlank() && exists(it.path) }.map { it.path }.distinct()
        val lost = rest.count { it.path.isBlank() || !exists(it.path) }
        return DocShare(files, if (files.isEmpty()) links.joinToString("\n\n") { d -> listOf(d.title, d.url).filter { it.isNotBlank() }.distinct().joinToString("\n") } else "", listOfNotNull(
            if (lost > 0) TaskLots.n(lost, "archivo no está en este iPhone y no se comparte.", "archivos no están en este iPhone y no se comparten.") else null,
            if (files.isNotEmpty() && links.isNotEmpty()) TaskLots.n(links.size, "enlace no va con los archivos: compártelo aparte.", "enlaces no van con los archivos: compártelos aparte.") else null,
        ).joinToString(" "))
    }
}

/** Pone [category] a los de [ids]. */
internal fun Store.categorizeDocs(ids: Set<String>, category: String): LotReport {
    if (category !in Docs.categories) return LotReport(LotEnd.NOTHING, "Elige una categoría.")
    return changeDocs(ids, { it.copy(category = category) }, "pasa a «$category»", "pasan a «$category»", if (ids.size == 1) "Ya estaba en «$category»." else "Ya estaban en «$category».", restOne = "ya estaba.", restMany = "ya estaban.")
}

/** Marca como favoritos los de [ids], o los quita. */
internal fun Store.favoriteDocs(ids: Set<String>, on: Boolean): LotReport =
    if (on) changeDocs(ids, { it.copy(favorite = true) }, "añadido a favoritos", "añadidos a favoritos", "Ya estaban en favoritos.", touch = false)
    else changeDocs(ids, { it.copy(favorite = false) }, "quitado de favoritos", "quitados de favoritos", "No estaban en favoritos.", touch = false)

/** «Listo» para los de [ids] que estén en la bandeja. */
internal fun Store.organizeDocs(ids: Set<String>): LotReport =
    changeDocs(ids, { it.copy(inInbox = false) }, "organizado", "organizados", "Ninguno estaba en la bandeja.")

/** Una sola escritura para todos. [touch]: cuenta como modificado hoy, igual que al hacerlo de uno en uno. */
private fun Store.changeDocs(ids: Set<String>, change: (DocItem) -> DocItem, one: String, many: String, none: String, touch: Boolean = true, restOne: String = "ya lo estaba.", restMany: String = "ya lo estaban."): LotReport {
    val chosen = data.value.docs.filter { it.id in ids }
    val now = Store.now()
    val new = chosen.mapNotNull { d -> change(d).takeIf { it != d }?.let { d to if (touch) it.copy(updatedAt = now) else it } }
    if (new.isEmpty()) return LotReport(LotEnd.NOTHING, if (chosen.isEmpty()) "" else none)
    val byId = new.associate { (_, b) -> b.id to b }
    if (!commit { a -> a.copy(docs = a.docs.map { byId[it.id] ?: it }) }) return LotReport(LotEnd.NOT_SAVED)
    val rest = chosen.size - new.size
    val said = TaskLots.n(new.size, "documento $one", "documentos $many") + if (rest > 0) ". " + TaskLots.n(rest, restOne, restMany) else ""
    UndoCenter.changed(Undoable.Docs(DocLotUndo(new.associate { (a, b) -> a.id to (DocMarks(a) to DocMarks(b)) })), said)
    return LotReport(LotEnd.DONE, said)
}

/** Deshace un cambio en varios documentos. False si no se ha podido guardar (entonces no cambia nada y se puede repetir). */
internal fun Store.undoDocs(u: Undoable.Docs): Boolean {
    val r = u.lot.revert(data.value.docs)
    if (r.undone > 0 && !commit { it.copy(docs = r.docs) }) return false
    UndoCenter.undone(DocLots.undoneText(r))
    return r.undone > 0
}
