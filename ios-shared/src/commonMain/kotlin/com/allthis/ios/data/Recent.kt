package com.allthis.ios.data

import com.allthis.core.common.modules.NodeTree
import kotlinx.serialization.Serializable

/**
 * «Seguir donde lo dejaste» (9-dic): lo último que se ha abierto, para volver de un toque desde el Inicio o el buscador vacío.
 * Solo se guarda qué era ([kind]) y su id ([RecentRef.id]); el título se busca al enseñarlo, así lo borrado desaparece solo y lo
 * protegido y cerrado no sale. Nunca entran la bóveda, los registros de salud, el aparcamiento ni los trayectos
 * ([DataSearch.notSearchable]).
 */
@Serializable
data class RecentRef(val kind: String, val id: String, val ms: Long)

object Recent {
    const val MAX = 8

    const val NOTE = "nota"
    const val TASK = "tarea"
    const val EVENT = "evento"
    const val REC = "registro"
    const val DOC = "documento"
    const val ENTRY = "cita"
    const val PAGE = "pagina"
    /** Una sección entera (la lista de la compra, Finanzas…): [RecentRef.id] es su nodo. */
    const val SECTION = "seccion"

    /** Secciones que nunca se recuerdan: salud, aparcamiento y trayectos (dónde está la persona) y los ajustes. */
    internal val privateNodes: Set<String> =
        RecordSpecs.nodes.filter { n -> n.kinds.any { it.kind in DataSearch.notSearchable } }.map { it.nodeId }.toSet() + setOf("system.settings")

    /** Añade [ref] delante (sin repetir) y deja como mucho [MAX]. */
    fun push(list: List<RecentRef>, ref: RecentRef): List<RecentRef> =
        (listOf(ref) + list.filterNot { it.kind == ref.kind && it.id == ref.id }).take(MAX)

    /** Lo que se enseña: [label] («Nota: Piso»), el nodo (para el bloqueo) y [target] (qué abrir, ver [com.allthis.ios.ui.recentScreen]). */
    data class Shown(val ref: RecentRef, val label: String, val node: String?)

    /**
     * Lo que se puede enseñar ahora con [d] (ya sin lo protegido y cerrado, [NodeLock.mask]): lo borrado, lo de módulos apagados y lo
     * de [locked] no sale.
     */
    fun shown(d: AppData, locked: Set<String>): List<Shown> = d.recent.sortedByDescending { it.ms }.mapNotNull { r ->
        val s: Shown? = when (r.kind) {
            NOTE -> d.notes.firstOrNull { it.id == r.id }?.let { Shown(r, "Nota: " + it.title.ifBlank { it.body.lineSequence().firstOrNull { l -> l.isNotBlank() }.orEmpty().take(40).ifBlank { "Sin título" } }, "mind.notes") }
            TASK -> d.tasks.firstOrNull { it.id == r.id }?.let { Shown(r, "Tarea: ${it.title}", "agenda.reminders") }
            EVENT -> d.events.firstOrNull { it.id == r.id }?.let { Shown(r, "Cuenta atrás: ${it.title}", "agenda.countdown") }
            ENTRY -> d.calendar.firstOrNull { it.id == r.id }?.let { Shown(r, "Cita: ${it.title}", "agenda.calendar") }
            PAGE -> d.pages.firstOrNull { it.id == r.id }?.let { Shown(r, "Página: ${Pages.title(it)}", OwnNodes.PAGES) }
            DOC -> d.docs.firstOrNull { it.id == r.id }?.let { Shown(r, "Documento: ${it.title}", "files.documents") }
            REC -> d.records.firstOrNull { it.id == r.id && it.kind !in DataSearch.notSearchable }?.let { rec ->
                val node = NodeLock.nodeOfKind(rec.kind)
                Shown(r, (RecordSpecs.kind(rec.kind)?.tab ?: "Ficha") + ": " + rec.title.ifBlank { "Sin título" }, node)
            }
            SECTION -> OwnNodes.byId(r.id)?.takeIf { n -> r.id !in privateNodes && (n.moduleId == null || n.moduleId !in d.disabledModules) }
                ?.let { Shown(r, sectionName(r.id, it.name), r.id) }
            else -> null
        }
        s?.takeIf { it.node == null || it.node !in locked }
    }.take(MAX)

    private fun sectionName(id: String, name: String): String = when (id) {
        "shopping.list" -> "Lista de la compra"
        "finance.main" -> "Finanzas"
        "agenda.reminders" -> "Tareas"
        else -> name
    }
}

/** Anota que se acaba de abrir [ref] (no escribe si ya era lo último). */
fun Store.touchRecent(ref: RecentRef) {
    val top = data.value.recent.firstOrNull()
    if (top != null && top.kind == ref.kind && top.id == ref.id) return
    update { it.copy(recent = Recent.push(it.recent, ref)) }
}

/** «Borrar» de «Seguir donde lo dejaste»: vacía la lista (no borra nada de lo abierto). */
fun Store.clearRecent() = update { it.copy(recent = emptyList()) }
