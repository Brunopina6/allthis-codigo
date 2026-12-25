package com.allthis.ios.data

/** Nombres de carpeta en los cambios en varias notas a la vez. */
internal object NoteLots {
    /** Lo mismo que cabe al leerlo en los filtros de arriba. */
    const val MAX_FOLDER = 60

    /** El nombre de carpeta que se guarda: sin espacios de más; si ya hay una igual salvo mayúsculas o tildes, esa (no se crean dos). */
    fun folder(typed: String, existing: List<String>): String {
        val exact = typed.trim()
        val clean = exact.replace(Regex("\\s+"), " ")
        val new = clean.take(MAX_FOLDER).trim()
        // Primero, las que hay, con el nombre entero: el editor y lo traído de Android no tienen límite, y recortarlo crearía otra.
        return existing.firstOrNull { it == exact } ?: listOf(clean, new).firstNotNullOfOrNull { t -> existing.firstOrNull { TextNorm.normalize(it) == TextNorm.normalize(t) } } ?: new
    }
}

/** Lleva las de [ids] a la carpeta [name]; vacío, las saca de su carpeta. No cuenta como editarlas: conservan su fecha y su orden. */
internal fun Store.fileNotes(ids: Set<String>, name: String): LotReport {
    val to = NoteLots.folder(name, NotesLogic.folders(data.value.notes))
    return if (to.isEmpty()) changeNotes(ids, { if (it.folder.isBlank()) it else it.copy(folder = "") }, "sin carpeta", "sin carpeta", "no estaba en ninguna.", "no estaban en ninguna.")
    else changeNotes(ids, { if (it.folder.trim() == to) it else it.copy(folder = to) }, "pasa a «$to»", "pasan a «$to»", "ya estaba ahí.", "ya estaban ahí.")
}

/** Marca como favoritas las de [ids], o las quita. */
internal fun Store.favoriteNotes(ids: Set<String>, on: Boolean): LotReport =
    if (on) changeNotes(ids, { it.copy(favorite = true) }, "añadida a favoritas", "añadidas a favoritas", "ya lo era.", "ya lo eran.")
    else changeNotes(ids, { it.copy(favorite = false) }, "quitada de favoritas", "quitadas de favoritas", "no lo era.", "no lo eran.")

/** Lleva las de [ids] a «Eliminados recientemente». */
internal fun Store.trashNotes(ids: Set<String>): LotReport {
    val chosen = data.value.notes.filter { it.id in ids }
    if (chosen.isEmpty()) return LotReport(LotEnd.NOTHING)
    val (next, entries) = DeletedItems.trashIn(data.value, TrashKind.NOTE, chosen.map { it.id }, Store.now(), ::newKey)
    return finishNotes(chosen.map { LotStep(it, null, entries[it.id]) }, next.notes, next.trash, TaskLots.n(chosen.size, "nota borrada", "notas borradas"))
}

private fun Store.changeNotes(ids: Set<String>, change: (Note) -> Note, one: String, many: String, restOne: String, restMany: String): LotReport {
    val chosen = data.value.notes.filter { it.id in ids }
    val new = chosen.map { it to change(it) }.filter { (a, b) -> a != b }
    val rest = chosen.size - new.size
    val left = if (rest > 0) TaskLots.n(rest, restOne, restMany) else ""
    if (new.isEmpty()) return LotReport(LotEnd.NOTHING, left)
    val byId = new.associate { (_, b) -> b.id to b }
    return finishNotes(new.map { (a, b) -> LotStep(a, b) }, data.value.notes.map { byId[it.id] ?: it }, data.value.trash,
        TaskLots.n(new.size, "nota $one", "notas $many") + if (rest > 0) ". $left" else "")
}

/** Una sola escritura para todas. «Deshacer» solo se ofrece si ha quedado guardado. */
private fun Store.finishNotes(steps: List<LotStep<Note>>, notes: List<Note>, trash: List<TrashedItem>, said: String): LotReport {
    if (!commit { it.copy(notes = notes, trash = trash) }) return LotReport(LotEnd.NOT_SAVED)
    UndoCenter.changed(Undoable.Notes(LotUndo(steps.map { listOf(it) }) { it.id }), said)
    return LotReport(LotEnd.DONE, said)
}

/** Deshace un cambio en varias notas. False si no se ha podido guardar (entonces no cambia nada y se puede repetir). */
internal fun Store.undoNotes(u: Undoable.Notes): Boolean {
    val r = u.lot.revert(data.value.notes, data.value.trash)
    if (r.undone > 0 && !commit { it.copy(notes = r.list, trash = r.trash) }) return false
    UndoCenter.undone(TaskLots.undoneText(r.undone, r.kept, "nota como estaba.", "notas como estaban."))
    return r.undone > 0
}
