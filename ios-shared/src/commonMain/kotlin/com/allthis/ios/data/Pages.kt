package com.allthis.ios.data

import kotlinx.serialization.Serializable

/** Un trozo de una página. [type]: [Pages.HEADING], [Pages.TEXT] o [Pages.REF]; como texto para que uno futuro no impida leer los datos. [ref]: «tipo:id» ([Relations.Ref.key]). */
@Serializable
data class PageBlock(val id: String, val type: String, val text: String = "", val ref: String = "")

/** Página personal: apartados y texto propios, y tareas, notas, documentos… que ya existen, sin copiarlos. */
@Serializable
data class OwnPage(val id: String, val title: String, val blocks: List<PageBlock> = emptyList(), val createdAt: Long = 0, val updatedAt: Long = 0)

/**
 * Páginas (propuesta de Bruno del 25-dic, sin servidor ni cuentas). Un dato se guarda solo por su referencia y se busca al enseñarlo en los
 * datos visibles ([NodeLock.mask]): si se renombra, se ve; si se borra, se guarda en la bóveda o su sección está cerrada, dice lo mismo en
 * los tres casos y no enseña ni su título ni qué era. Borrar una página no toca lo que reúne.
 */
object Pages {
    const val HEADING = "titulo"
    const val TEXT = "texto"
    const val REF = "dato"
    const val MAX_PAGES = 100
    const val MAX_BLOCKS = 100
    const val MAX_TITLE = 120
    const val MAX_TEXT = 20_000

    /** Lo que se enseña de un trozo. */
    sealed interface Shown { val block: PageBlock }
    data class Words(override val block: PageBlock) : Shown
    /** Un dato que se puede ver. [task]: si es una tarea, para marcarla aquí mismo. */
    data class Live(override val block: PageBlock, val item: Relations.Related, val task: TaskItem?) : Shown
    /** Borrado, en la bóveda o de una sección cerrada: no se dice cuál. */
    data class Missing(override val block: PageBlock) : Shown
    /** De una versión posterior: se conserva sin tocarlo. */
    data class Unknown(override val block: PageBlock) : Shown

    /** [d]: los datos sin lo protegido y cerrado. */
    fun shown(d: AppData, p: OwnPage): List<Shown> = p.blocks.map { b ->
        when (b.type) {
            HEADING, TEXT -> Words(b)
            REF -> Relations.parse(b.ref)?.let { r -> Relations.describe(d, r)?.let { (t, s, k) -> Live(b, Relations.Related(r, t, s, "", false, k), if (r.kind == DataSearch.Target.TASK) d.tasks.firstOrNull { it.id == r.id } else null) } } ?: Missing(b)
            else -> Unknown(b)
        }
    }

    fun title(p: OwnPage): String = p.title.ifBlank { "Sin título" }
    fun count(p: OwnPage): String = if (p.blocks.isEmpty()) "Vacía" else TaskLots.n(p.blocks.size, "elemento", "elementos")
    fun sorted(l: List<OwnPage>): List<OwnPage> = l.sortedWith(compareByDescending<OwnPage> { it.updatedAt }.thenBy { it.id })
    /** Lo escrito en ella, para el buscador: nunca lo de los datos que reúne. */
    fun words(p: OwnPage): String = (listOf(p.title) + p.blocks.filter { it.type == HEADING || it.type == TEXT }.map { it.text }).joinToString(" ")

    /** Lo que se puede añadir: lo que encuentra el buscador, sin lo que ya está en la página. */
    fun candidates(d: AppData, p: OwnPage, query: String, max: Int = 12): List<Relations.Related> {
        val have = p.blocks.filter { it.type == REF }.map { it.ref }.toSet()
        return DataSearch.search(d, query, max = 40, requireAll = true).asSequence().filter { it.kind in Relations.kinds && it.id.isNotBlank() }
            .map { Relations.Ref(it.kind, it.id) }.filter { it.key !in have }.distinct()
            .mapNotNull { r -> Relations.describe(d, r)?.let { (t, s, k) -> Relations.Related(r, t, s, "", false, k) } }.take(max).toList()
    }

    fun full(p: OwnPage) = p.blocks.size >= MAX_BLOCKS
    /** Añade [b] al final (o en [at]). Nada si no cabe o si ese dato ya está. */
    fun add(p: OwnPage, b: PageBlock, at: Int = p.blocks.size): OwnPage =
        if (full(p) || p.blocks.any { it.id == b.id || b.type == REF && it.type == REF && it.ref == b.ref }) p else p.copy(blocks = p.blocks.toMutableList().apply { add(at.coerceIn(0, size), b) })
    fun remove(p: OwnPage, id: String): OwnPage = p.copy(blocks = p.blocks.filterNot { it.id == id })
    /** Un sitio arriba (-1) o abajo (1). */
    fun move(p: OwnPage, id: String, by: Int): OwnPage {
        val i = p.blocks.indexOfFirst { it.id == id }; val j = i + by
        return if (i < 0 || j !in p.blocks.indices) p else p.copy(blocks = p.blocks.toMutableList().apply { add(j, removeAt(i)) })
    }
    /** Lo escrito: [title] null no lo cambia; [texts]: por id de trozo (los que ya no están se saltan). Un título vacío no borra el que había. */
    fun write(p: OwnPage, title: String?, texts: Map<String, String>): OwnPage = p.copy(title = title?.trim()?.take(MAX_TITLE)?.ifBlank { null } ?: p.title,
        blocks = p.blocks.map { b -> texts[b.id]?.takeIf { b.type == HEADING || b.type == TEXT }?.let { b.copy(text = it.take(MAX_TEXT)) } ?: b })
}

/** Crea una página y devuelve su id; null si no cabe otra o no se ha podido guardar. */
internal fun Store.newPage(title: String): String? {
    if (title.isBlank() || data.value.pages.size >= Pages.MAX_PAGES) return null
    val p = OwnPage(newKey(), title.trim().take(Pages.MAX_TITLE), createdAt = Store.now(), updatedAt = Store.now())
    return if (commit { it.copy(pages = it.pages + p) }) p.id else null
}

/** Cambia una página. La fecha solo se mueve si algo ha cambiado. */
internal fun Store.editPage(id: String, change: (OwnPage) -> OwnPage) {
    update { d -> d.copy(pages = d.pages.map { p -> if (p.id != id) p else change(p).let { if (it == p) p else it.copy(updatedAt = Store.now()) } }) }
    dropStaleUndo()
}

internal fun Store.addToPage(id: String, type: String, ref: String = ""): String { val key = newKey(); editPage(id) { Pages.add(it, PageBlock(key, type, ref = ref)) }; return key }

/** Quita un trozo, con «Deshacer». Lo que enseñaba (una tarea, una nota…) no se toca. */
internal fun Store.cutFromPage(id: String, block: String) {
    val p = data.value.pages.firstOrNull { it.id == id } ?: return
    val i = p.blocks.indexOfFirst { it.id == block }; if (i < 0) return
    val b = p.blocks[i]
    editPage(id) { Pages.remove(it, block) }
    UndoCenter.changed(Undoable.PageCut(id, b, i), if (b.type == Pages.REF) "Quitado de la página. Solo se quita de aquí." else "Quitado de la página.")
}

/** Si todavía se puede devolver a su página. */
internal fun Undoable.PageCut.fits(d: AppData): Boolean = d.pages.firstOrNull { it.id == page }?.let { Pages.add(it, block, at) != it } == true

internal fun Store.undoPageCut(u: Undoable.PageCut): Boolean {
    if (!u.fits(data.value)) { UndoCenter.undone("Ya no se puede devolver a la página."); return false }
    if (!commit { d -> d.copy(pages = d.pages.map { if (it.id == u.page) Pages.add(it, u.block, u.at).copy(updatedAt = Store.now()) else it }) }) return false
    UndoCenter.undone("Vuelve a la página."); return true
}
