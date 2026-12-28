package com.allthis.ios.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/**
 * Bloqueo por nodo (como «Proteger módulos con huella» de Android): los nodos de [AppData.lockedNodes] piden Face ID o el código
 * al abrirlos, aunque AllThis esté desbloqueada. Hasta desbloquearlos, su contenido no sale en el buscador, el Inicio, el
 * asistente ni el resumen, y sus avisos no enseñan el texto en la pantalla bloqueada. Al pasar a segundo plano se vuelven a bloquear.
 *
 * Solo se guarda qué nodos están protegidos; qué está desbloqueado vive en memoria. Nunca se escribe nada de esto en un log.
 */
object NodeLock {
    private val _unlocked = MutableStateFlow<Set<String>>(emptySet())
    /** Nodos desbloqueados en esta sesión. */
    val unlocked: StateFlow<Set<String>> = _unlocked

    fun unlock(nodeId: String) = _unlocked.update { it + nodeId }
    private val _locks = MutableStateFlow(0)
    /** Cuántas veces se ha cerrado todo: lo que se escribió antes de la última puede ser de una sección que ya está cerrada. */
    val locks: StateFlow<Int> = _locks
    /** Al pasar a segundo plano (y al cerrar): todo vuelve a quedar protegido. */
    fun lockAll() { _unlocked.value = emptySet(); _locks.update { it + 1 } }

    /** Nodos con datos propios en el iPhone que se pueden proteger (los de fichas, más estos). */
    private val own = listOf(
        "mind.notes", "agenda.reminders", "agenda.countdown", "agenda.calendar", "shopping.list", "finance.main",
        "work.clock", "files.documents", "mind.recorder", "files.scanner", "tools.qr", "auto.places",
        // Centro de automatizaciones (10-dic): favoritos e historial de instalaciones.
        OwnNodes.SHORTCUTS,
        // Mis páginas (25-dic): lo escrito en ellas. Lo que reúnen sigue protegido por su propia sección.
        OwnNodes.PAGES,
        // Reglas (27-dic): lo que buscan y su historial.
        Rules.NODE,
        // AllEdit (28-dic): los tres editores, sus proyectos, las plantillas y «Mi estilo».
        OwnNodes.ALLEDIT,
    )
    val protectable: List<String> get() = (own + RecordSpecs.nodes.map { it.nodeId }).distinct()

    /** Qué nodo guarda las fichas de cada tipo. */
    fun nodeOfKind(kind: String): String? = RecordSpecs.nodes.firstOrNull { n -> n.kinds.any { it.kind == kind } }?.nodeId

    /** Protegidos y aún sin desbloquear. Sin código en el iPhone ([canAuth] falso) no se bloquea nada: nunca se deja a nadie sin sus datos. */
    fun locked(d: AppData, unlocked: Set<String>, canAuth: Boolean = true): Set<String> =
        if (!canAuth) emptySet() else d.lockedNodes.toSet() - unlocked

    /**
     * Los datos sin lo de los nodos de [locked]: para el buscador, el Inicio, el asistente y el resumen. Los cambios se siguen
     * guardando sobre los datos completos (nunca se escribe esta copia).
     */
    fun mask(d: AppData, locked: Set<String>): AppData {
        if (locked.isEmpty()) return d
        fun has(id: String) = id in locked
        val kinds = RecordSpecs.nodes.filter { it.nodeId in locked }.flatMap { n -> n.kinds.map { it.kind } }.toSet()
        return d.copy(
            notes = if (has("mind.notes")) emptyList() else d.notes,
            tasks = if (has("agenda.reminders")) emptyList() else d.tasks,
            // Familia (revisión del 10-dic): los cumpleaños y acontecimientos de Familia son cuentas atrás, pero son de Familia: con ella
            // protegida tampoco salen en el resumen, el calendario «AllThis», el buscador ni el Inicio.
            events = if (has("agenda.countdown")) emptyList() else if (has("family.people")) d.events.filter { it.familyKind.isBlank() } else d.events,
            calendar = if (has("agenda.calendar")) emptyList() else d.calendar,
            shopping = if (has("shopping.list")) emptyList() else d.shopping,
            movements = if (has("finance.main")) emptyList() else d.movements,
            splitGroups = if (has("finance.main")) emptyList() else d.splitGroups,
            prices = if (has("finance.main")) emptyList() else d.prices,
            heldMovements = if (has("finance.main")) emptyList() else d.heldMovements,
            pendingExpenses = if (has("finance.main")) emptyList() else d.pendingExpenses,
            clock = if (has("work.clock")) emptyList() else d.clock,
            jobs = if (has("work.main")) emptyList() else d.jobs,
            workShifts = if (has("work.main")) emptyList() else d.workShifts,
            shiftTypes = if (has("work.main")) emptyList() else d.shiftTypes,
            maintenance = if (has("garage.vehicles")) emptyList() else d.maintenance,
            docs = if (has("files.documents")) emptyList() else d.docs,
            files = d.files.filterNot { if (it.kind == FileKind.VOICE) has("mind.recorder") else has("files.scanner") },
            qr = if (has("tools.qr")) emptyList() else d.qr,
            places = if (has("auto.places")) emptyList() else d.places,
            pages = if (has(OwnNodes.PAGES)) emptyList() else d.pages,
            records = if (kinds.isEmpty()) d.records else d.records.filterNot { it.kind in kinds },
            // Papelera (9-dic): lo borrado de una sección protegida tampoco se ve hasta abrirla.
            trash = d.trash.filterNot { it.node in locked },
        )
    }

    /** Texto genérico para los avisos de un nodo protegido (se ven en la pantalla bloqueada del iPhone). */
    fun hiddenBody(nodeId: String): String = "Tienes un aviso en «${OwnNodes.byId(nodeId)?.name ?: "una sección protegida"}». Ábrelo en AllThis para verlo."
}

fun Store.setNodeLocked(nodeId: String, on: Boolean) = update { d ->
    if (on) d.copy(lockedNodes = (d.lockedNodes + nodeId).distinct())
    else if (nodeId !in d.lockedNodes) d
    else Rules.opened(d.copy(lockedNodes = d.lockedNodes - nodeId), nodeId, Format.today(), Store.now())
}
