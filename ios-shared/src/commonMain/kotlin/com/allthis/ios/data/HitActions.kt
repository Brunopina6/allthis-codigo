package com.allthis.ios.data

/** Lo que se puede hacer con un resultado del buscador sin salir de él. */
internal enum class HitAct { DONE, DATE, BOUGHT, FAV, PIN, READY, LINK, DELETE }

/** [text]: lo que dice el botón ahora mismo («Marcar como hecha» o «Marcar como pendiente»). */
internal data class HitChoice(val act: HitAct, val text: String)

/**
 * Acciones sobre un resultado del buscador. Todas existían ya en su pantalla. No se guarda una copia del elemento, solo qué es ([DataSearch.Hit.kind])
 * y su identificador: se vuelve a buscar en lo que se puede ver al pintar y justo antes de actuar, porque las funciones de [Store] no miran si
 * la sección está protegida y cerrada. No están aquí: borrar documentos (hoy borra el archivo sin vuelta atrás), la bóveda ni las fichas.
 */
internal object HitActions {
    private val fav = "Marcar como favorito" to "Quitar de favoritos"
    private val noteFav = "Marcar como favorita" to "Quitar de favoritas"
    private val pin = "Fijar" to "Dejar de fijar"
    private fun Pair<String, String>.now(on: Boolean) = if (on) second else first

    /** [d]: los datos sin lo protegido y cerrado ([NodeLock.mask]). Vacío si el elemento ya no está o solo se puede abrir. */
    fun of(d: AppData, kind: String, id: String): List<HitChoice> = when (kind) {
        DataSearch.Target.TASK -> d.tasks.firstOrNull { it.id == id }?.let { t ->
            listOfNotNull(HitChoice(HitAct.DONE, ("Marcar como hecha" to "Marcar como pendiente").now(t.done)), if (t.done) null else HitChoice(HitAct.DATE, "Cambiar la fecha"), HitChoice(HitAct.DELETE, "Borrar"))
        }
        DataSearch.Target.SHOP -> d.shopping.firstOrNull { it.id == id }?.let { s -> listOf(HitChoice(HitAct.BOUGHT, ("Marcar como comprado" to "Marcar como pendiente").now(s.done)), HitChoice(HitAct.DELETE, "Borrar")) }
        DataSearch.Target.NOTE -> d.notes.firstOrNull { it.id == id }?.let { n -> listOf(HitChoice(HitAct.FAV, noteFav.now(n.favorite)), HitChoice(HitAct.PIN, pin.now(n.pinned)), HitChoice(HitAct.DELETE, "Borrar")) }
        // Las de Familia van con su persona: se quitan desde Familia.
        DataSearch.Target.EVENT -> d.events.firstOrNull { it.id == id }?.let { e -> listOfNotNull(HitChoice(HitAct.PIN, pin.now(e.pinned)), if (e.familyKind.isBlank()) HitChoice(HitAct.DELETE, "Borrar") else null) }
        DataSearch.Target.MOVEMENT -> d.movements.firstOrNull { it.id == id }?.let { listOf(HitChoice(HitAct.DELETE, "Borrar")) }
        DataSearch.Target.DOC -> d.docs.firstOrNull { it.id == id }?.let { doc ->
            listOfNotNull(HitChoice(HitAct.FAV, fav.now(doc.favorite)), if (doc.inInbox) HitChoice(HitAct.READY, "Listo: sacar de la bandeja") else null, if (doc.url.isNotBlank()) HitChoice(HitAct.LINK, "Copiar la dirección") else null)
        }
        else -> null
    }.orEmpty()

    /** Lo que se puede ver ahora mismo, no cuando se pintó la pantalla. */
    fun visible(store: Store): AppData = store.data.value.let { d -> NodeLock.mask(d, NodeLock.locked(d, NodeLock.unlocked.value, Biometrics.kind() != null)) }

    /** Hace [act], si todavía se puede. Lo que se borra o se completa se puede deshacer; lo demás se dice y se cambia con el mismo botón. */
    fun run(store: Store, kind: String, id: String, act: HitAct) {
        val now = visible(store)
        if (of(now, kind, id).none { it.act == act }) return
        fun said(text: String) = UndoCenter.tell(store.savedOr(text))
        when (act) {
            HitAct.DONE -> if (now.tasks.first { it.id == id }.done) { store.toggleTask(id); said("La tarea vuelve a estar pendiente.") } else store.completeTasks(setOf(id))
            HitAct.BOUGHT -> { val was = now.shopping.first { it.id == id }.done; store.toggleShop(id); said(if (was) "Vuelve a estar por comprar." else "Marcado como comprado.") }
            HitAct.FAV -> {
                if (kind == DataSearch.Target.NOTE) {
                    val was = now.notes.first { it.id == id }.favorite
                    store.toggleNoteFav(id); said(if (was) "Ya no está en favoritas." else "Añadida a favoritas.")
                } else {
                    val was = now.docs.first { it.id == id }.favorite
                    store.toggleDocFav(id); said(if (was) "Ya no está en favoritos." else "Añadido a favoritos.")
                }
            }
            HitAct.PIN -> {
                val was = if (kind == DataSearch.Target.NOTE) now.notes.first { it.id == id }.pinned else now.events.first { it.id == id }.pinned
                if (kind == DataSearch.Target.NOTE) store.togglePin(id) else store.togglePinEvent(id)
                said(if (was) "Ya no está fijada." else "Fijada.")
            }
            HitAct.READY -> { store.setDocInbox(id, false); said("Listo: ya no está en la bandeja.") }
            HitAct.LINK -> { Clipboard.copy(now.docs.first { it.id == id }.url); UndoCenter.tell("Dirección copiada.") }
            HitAct.DELETE -> store.moveToTrash(kind, id, sticky = true)
            // Necesita elegir el día: lo hace la pantalla con [move].
            HitAct.DATE -> Unit
        }
    }

    /** Cambia la fecha de la tarea [id], si todavía se ve y está pendiente. */
    fun move(store: Store, id: String, due: String) {
        if (of(visible(store), DataSearch.Target.TASK, id).none { it.act == HitAct.DATE }) return
        val r = store.moveTasks(setOf(id), due)
        if (r.end == LotEnd.NOTHING) UndoCenter.tell(r.text)
    }
}
