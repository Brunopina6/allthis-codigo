package com.allthis.ios.data

import kotlinx.datetime.LocalDate

/** Un estado del tablero con lo que hay en él. [closed]: ya no pide nada (empieza plegado). */
internal data class BoardGroup(val status: String, val items: List<Rec>, val closed: Boolean)

/**
 * Tablero de Gestiones y Pedidos: los mismos registros de la lista, agrupados por su estado real. No guarda nada propio salvo qué vista
 * se prefiere ([AppData.recordViews]). Los demás tipos usan el estado para otra cosa (categoría, turno, ánimo…) y no tienen tablero.
 */
internal object RecordBoard {
    const val LIST = "lista"
    const val BOARD = "tablero"
    /** Un estado que no está entre los de su tipo (traído de fuera): se enseña aparte y no se reescribe. */
    const val OTHER = "Otros estados"

    private val byKind = mapOf("errand" to ErrandCalc.statuses, "order" to Orders.statuses)
    private val closed = setOf("Resuelta", "Cancelada", Orders.RETURNED, Orders.CANCELLED)

    fun supports(kind: String): Boolean = kind in byKind
    fun statuses(kind: String): List<String> = byKind[kind].orEmpty()
    /** La vista guardada para [kind]; una que no se conozca es la lista. */
    fun view(views: Map<String, String>, kind: String): String = views[kind]?.takeIf { knows(kind, it) } ?: LIST
    fun knows(kind: String, view: String): Boolean = if (view == BOARD) supports(kind) else view == RecordTable.TABLE && RecordTable.supports(kind)

    /** En qué estado está. Una gestión marcada con el interruptor «Resuelta» lo está, diga lo que diga su estado, como en su etiqueta. */
    fun of(r: Rec): String {
        val all = statuses(r.kind)
        return when {
            r.kind == "errand" && r.done && r.status != "Cancelada" -> "Resuelta"
            r.status.isBlank() -> all.firstOrNull() ?: OTHER
            r.status in all -> r.status
            else -> OTHER
        }
    }

    /** [list], ya filtrada y ordenada, repartida por estado en el orden de siempre. Solo salen los estados con algo. */
    fun groups(kind: String, list: List<Rec>): List<BoardGroup> {
        val by = list.groupBy(::of)
        return (statuses(kind) + OTHER).mapNotNull { s -> by[s]?.let { BoardGroup(s, it, s in closed) } }
    }

    /** [r] en el estado [to]. Una gestión resuelta con el interruptor que vuelve a abrirse deja de estar marcada: si no, seguiría en «Resuelta». */
    fun moved(r: Rec, to: String): Rec =
        if (r.kind == "errand" && r.done && to !in closed) r.copy(status = to, done = false, doneAt = null) else r.copy(status = to)

    /** Lo que se rellena solo al guardar: historial y espera de una gestión; entrega y plazos de un pedido; a quién le toca una tarea por turnos. */
    fun saved(prev: Rec?, r: Rec, today: LocalDate): Rec = Orders.onSave(prev, ErrandHistory.onSave(prev, ErrandCalc.fillSent(prev, Turns.saved(prev, r), today), today), today)

    /** Lo que ha cambiado además del estado, para que no sea una sorpresa. */
    fun sideEffects(old: Rec, new: Rec): List<String> = listOfNotNull(
        if (old.x(ErrandCalc.SENT) != new.x(ErrandCalc.SENT)) "La espera cuenta desde hoy." else null,
        if (old.x(Orders.DELIVERED_ON) != new.x(Orders.DELIVERED_ON)) "Fecha de entrega: hoy." else null,
    )
}

/** Cambia de estado un registro como si se editara en su ficha. «Deshacer» lo deja idéntico a como estaba. */
internal fun Store.moveRec(id: String, to: String): LotReport {
    val old = data.value.records.firstOrNull { it.id == id } ?: return LotReport(LotEnd.NOTHING, "Ya no está.")
    val from = RecordBoard.of(old)
    if (to !in RecordBoard.statuses(old.kind) || to == from) return LotReport(LotEnd.NOTHING)
    val new = RecordBoard.saved(old, RecordBoard.moved(old, to), Format.today())
    if (!commit { d -> d.copy(records = d.records.map { if (it.id == id) new else it }) }) return LotReport(LotEnd.NOT_SAVED)
    val name = old.title.ifBlank { "Sin nombre" }.let { if (it.length > 60) it.take(59).trimEnd() + "…" else it }
    val said = (listOf("«$name» pasa a «$to».") + RecordBoard.sideEffects(old, new)).joinToString(" ")
    UndoCenter.changed(Undoable.Recs(LotUndo(listOf(listOf(LotStep(old, new)))) { it.id }, NodeLock.nodeOfKind(old.kind).orEmpty()), said)
    return LotReport(LotEnd.DONE, said)
}

/** Deshace un cambio de estado. False si no se ha podido guardar (entonces no cambia nada y se puede repetir). */
internal fun Store.undoRecs(u: Undoable.Recs): Boolean {
    val r = u.lot.revert(data.value.records, data.value.trash)
    if (r.undone > 0 && !commit { it.copy(records = r.list) }) return false
    UndoCenter.undone(if (r.undone > 0) "Vuelve a estar como antes." else "Ha cambiado después y se queda como está.")
    return r.undone > 0
}

/** Qué vista se prefiere para [kind]. La lista es la de siempre y no ocupa sitio. */
internal fun Store.setRecordView(kind: String, view: String) = update { d ->
    d.copy(recordViews = if (RecordBoard.knows(kind, view)) d.recordViews + (kind to view) else d.recordViews - kind)
}
