package com.allthis.ios.data

/** Cómo ha acabado un cambio en varias tareas: hecho, sin nada que cambiar, o sin poder guardarlo (y entonces no ha cambiado nada). */
internal enum class LotEnd { DONE, NOTHING, NOT_SAVED }

/** [text]: lo que hay que decir si no había nada que cambiar (lo hecho lo dice la barra de «Deshacer»). */
internal data class LotReport(val end: LotEnd, val text: String = "")

/** Textos y cuentas de los cambios en varias tareas a la vez. */
internal object TaskLots {
    /** A partir de cuántas se pregunta antes de borrar: cerrada la app, de «Eliminados recientemente» se recuperan una a una. */
    const val ASK_FROM = 11

    fun n(k: Int, one: String, many: String): String = if (k == 1) "1 $one" else "$k $many"

    /** Una tarea que se repite no se adelanta desde aquí: al completarla, la siguiente volvería a ser la de su día y saldría dos veces. */
    fun early(t: TaskItem, due: String): Boolean = Repeat.isOn(t.repeat) && t.due != null && due < t.due

    /** Lo que se avisa antes de cambiar la fecha de [chosen] a [due]. */
    fun warnings(chosen: List<TaskItem>, due: String): List<String> {
        val loops = chosen.filter { !it.done && Repeat.isOn(it.repeat) && it.due != due }
        val early = loops.count { early(it, due) }
        val late = loops.size - early
        return listOfNotNull(
            if (late > 0) n(late, "se repite: solo se mueve esta vez.", "se repiten: solo se mueven esta vez.") else null,
            if (early > 0) earlyText(early) else null,
        )
    }

    fun earlyText(k: Int): String = n(k, "se repite y no se adelanta desde aquí.", "se repiten y no se adelantan desde aquí.")

    /** Lo que se dice al deshacer. [one] y [many]: con el nombre de lo que sea; [gone]: los que ya no están. */
    fun undoneText(undone: Int, kept: Int, one: String = "tarea como estaba.", many: String = "tareas como estaban.", gone: Int = 0): String = listOfNotNull(
        if (undone > 0) n(undone, one, many) else null,
        if (kept > 0) n(kept, "ha cambiado después y se queda como está.", "han cambiado después y se quedan como están.") else null,
        if (gone > 0) n(gone, "ya no está.", "ya no están.") else null,
    ).joinToString(" ")
}

/** Marca como hechas las pendientes de [ids]. Las que se repiten pasan a su siguiente fecha y dejan su copia hecha, como siempre. */
internal fun Store.completeTasks(ids: Set<String>): LotReport {
    val chosen = data.value.tasks.filter { it.id in ids }
    val pending = chosen.filter { !it.done }
    var list = data.value.tasks
    val today = Format.today()
    val at = Store.now()
    val groups = pending.map { t ->
        val old = list.associateBy { it.id }
        // Una copia reabierta de una serie que también está elegida: al completar la serie ya ha quedado hecha.
        if (old[t.id]?.done != false) return@map emptyList()
        list = Tasks.toggleIn(list, t.id, today, at)
        val new = list.associateBy { it.id }
        listOf(t.id, "${t.id}-${t.due}").filter { old[it] != new[it] }.map { LotStep(old[it], new[it]) }
    }
    val rest = chosen.size - pending.size
    return finish(groups, list, data.value.trash, listOfNotNull(
        if (groups.isEmpty()) null else TaskLots.n(groups.size, "tarea hecha", "tareas hechas") + if (rest > 0) "." else "",
        if (rest > 0) TaskLots.n(rest, "ya estaba hecha.", "ya estaban hechas.") else null))
}

/** Pasa las pendientes de [ids] al día [due] (hoy o más adelante). Conservan la hora; en las que se repiten solo se mueve esta vez. */
internal fun Store.moveTasks(ids: Set<String>, due: String): LotReport {
    if (isoDate(due) == null || due < Format.today().toString()) return LotReport(LotEnd.NOTHING, "Elige hoy o un día que venga.")
    val chosen = data.value.tasks.filter { it.id in ids }
    val early = chosen.filter { !it.done && TaskLots.early(it, due) }.mapTo(HashSet()) { it.id }
    val new = chosen.filter { !it.done && it.id !in early }.map { it to Tasks.moved(it, due) }.filter { (a, b) -> a != b }
    val byId = new.associate { (_, b) -> b.id to b }
    val rest = chosen.size - early.size - new.size
    return finish(new.map { (a, b) -> listOf(LotStep(a, b)) }, data.value.tasks.map { byId[it.id] ?: it }, data.value.trash, listOfNotNull(
        if (new.isEmpty()) null else TaskLots.n(new.size, "tarea pasa", "tareas pasan") + " al ${Format.date(due)}" + if (rest + early.size > 0) "." else "",
        if (early.isNotEmpty()) TaskLots.earlyText(early.size) else null,
        if (rest > 0) TaskLots.n(rest, "no ha cambiado.", "no han cambiado.") else null))
}

/** Lleva las de [ids] a «Eliminados recientemente». */
internal fun Store.trashTasks(ids: Set<String>): LotReport {
    val chosen = data.value.tasks.filter { it.id in ids }
    val (next, entries) = DeletedItems.trashIn(data.value, TrashKind.TASK, chosen.map { it.id }, Store.now(), ::newKey)
    return finish(chosen.map { listOf(LotStep(it, null, entries[it.id])) }, next.tasks, next.trash, if (chosen.isEmpty()) emptyList() else listOf(TaskLots.n(chosen.size, "tarea borrada", "tareas borradas")))
}

/** Una sola escritura para todo el lote. «Deshacer» solo se ofrece si ha quedado guardado. */
private fun Store.finish(groups: List<List<LotStep<TaskItem>>>, tasks: List<TaskItem>, trash: List<TrashedItem>, text: List<String>): LotReport {
    val said = text.joinToString(" ")
    if (groups.isEmpty()) return LotReport(LotEnd.NOTHING, said)
    if (!commit { it.copy(tasks = tasks, trash = trash) }) return LotReport(LotEnd.NOT_SAVED)
    UndoCenter.changed(Undoable.Tasks(LotUndo(groups) { it.id }), said)
    return LotReport(LotEnd.DONE, said)
}

/** Deshace un lote de tareas. False si no se ha podido guardar (entonces no cambia nada y se puede repetir). */
internal fun Store.undoTasks(u: Undoable.Tasks): Boolean {
    val r = u.lot.revert(data.value.tasks, data.value.trash)
    if (r.undone > 0 && !commit { it.copy(tasks = r.list, trash = r.trash) }) return false
    UndoCenter.undone(TaskLots.undoneText(r.undone, r.kept))
    return r.undone > 0
}
