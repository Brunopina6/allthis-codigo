package com.allthis.ios.data

import kotlinx.serialization.Serializable

// Estudio de diseño, entrega D4: varias páginas. Deshacer y rehacer valen para todas a la vez.

/** Un paso del historial: qué páginas había, en orden (posiciones en [DesignHistory.states]), y cuál cambió ([at]). */
@Serializable
data class DesignStep(val pages: List<Int>, val at: Int = 0)

/**
 * Deshacer y rehacer, como en las fotos: cada paso es el diseño entero (los objetos no llevan píxeles). [states] guarda cada versión de
 * cada página una sola vez y [steps] dice cuáles forman cada paso. Con una sola página [steps] va vacío: cada versión es un paso, que es
 * como se guardaba antes de D4.
 */
@Serializable
data class DesignHistory(val states: List<DesignPage>, val index: Int = 0, val steps: List<DesignStep> = emptyList(),
    /** El número de página más alto que se ha dado: el de una quitada no se repite, por si aún le llega una foto. */
    val last: Int = 0) {
    private val top get() = maxOf(last, states.maxOf { it.pid })

    private fun step(i: Int) = if (steps.isEmpty()) DesignStep(listOf(i)) else steps[i]
    private val all get() = steps.ifEmpty { states.indices.map(::step) }
    /** Cuántos pasos hay, contando el de partida. */
    val size: Int get() = if (steps.isEmpty()) states.size else steps.size
    val pages: List<DesignPage> get() = step(index).pages.map(states::get)
    /** La página que cambió en este paso. */
    val at: Int get() = step(index).at
    val current: DesignPage get() = states[step(index).let { it.pages[it.at] }]
    val canUndo: Boolean get() = index > 0
    val canRedo: Boolean get() = index < size - 1

    /** La página [pid] en cada paso, hasta el de ahora; null en los que no estaba. */
    fun trail(pid: Int): List<DesignPage?> = (0..index).map { n -> step(n).pages.map(states::get).firstOrNull { it.pid == pid } }

    /** Lo de esa página: cómo ha ido cambiando cada objeto y cuáles se quitaron. */
    fun past(pid: Int) = ItemPast(trail(pid), adapts = true, others = (0..index).map { n -> step(n).pages.map(states::get).filter { it.pid != pid } })

    fun push(p: DesignPage, n: Int = at): DesignHistory = push(pages.mapIndexed { i, old -> if (i == n) p else old }, n)

    /** Un paso nuevo con [next]; [n] es la que ha cambiado. Sin cambios no hay paso. */
    fun push(next: List<DesignPage>, n: Int): DesignHistory {
        if (next == pages) return this
        val old = step(index).pages; val pool = states.toMutableList()
        val ids = next.map { p -> old.firstOrNull { states[it] == p } ?: pool.size.also { pool += p } }
        var kept = (all.take(index + 1) + DesignStep(ids, n)).takeLast(MAX)
        // Un dibujo a mano ocupa mucho y va entero en cada versión: si pesan demasiado, se van antes los pasos más viejos.
        while (kept.size > LEAST && kept.flatMap { it.pages }.distinct().sumOf { pool[it].weight } > HEAVY) kept = kept.drop(1)
        // Las versiones a las que ya no llega ningún paso se van.
        val used = kept.flatMap { it.pages }.distinct(); val to = used.withIndex().associate { (i, v) -> v to i }
        val list = kept.map { s -> s.copy(pages = s.pages.map(to::getValue)) }
        return DesignHistory(used.map(pool::get), list.lastIndex, if (list.withIndex().all { (i, s) -> s.pages == listOf(i) }) emptyList() else list, maxOf(top, next.maxOf { it.pid }))
    }
    fun undo() = if (canUndo) copy(index = index - 1) else this
    fun redo() = if (canRedo) copy(index = index + 1) else this

    /** Qué página ([DesignPage.pid]) hay que enseñar al pasar de este paso a [next]: la que aparece o la que cambia. */
    fun shows(next: DesignHistory): Int {
        val was = pages.map { it.pid }; val now = next.pages
        now.firstOrNull { it.pid !in was }?.let { return it.pid }
        val change = if (next.index < index) this else next
        // Un cambio en varias (el fondo): una que cambie de verdad, no la de donde salió.
        val differ = now.filter { it !in pages }
        if (differ.isNotEmpty() && differ.none { it.pid == change.current.pid }) return differ.first().pid
        return (now.firstOrNull { it.pid == change.current.pid } ?: now[(change.at - 1).coerceIn(0, now.lastIndex)]).pid
    }

    fun where(pid: Int?): Int = pages.indexOfFirst { it.pid == pid }
    val full: Boolean get() = pages.size >= MAX_PAGES

    /** [p] detrás de la número [n]. Con el diseño lleno no hace nada. */
    fun insert(n: Int, p: DesignPage): DesignHistory = if (full) this else pages.let { l -> push(l.take(n + 1) + p.copy(pid = top + 1) + l.drop(n + 1), n + 1) }
    /** Quita la número [n]; la última que queda no se puede quitar. */
    fun remove(n: Int): DesignHistory = pages.let { l -> if (l.size == 1) this else push(l.filterIndexed { i, _ -> i != n }, minOf(n, l.size - 2)) }
    fun move(n: Int, by: Int): DesignHistory { val to = n + by; return if (to !in pages.indices) this else push(pages.toMutableList().apply { add(to, removeAt(n)) }, to) }

    /**
     * Lleva los objetos [ids] de la página [from] a la [to], o a una nueva detrás de ella si [to] es null, en un solo paso. Con [copy] se
     * quedan también donde estaban. Lo fijado solo se copia. Devuelve también sus números allí; vacío si no se ha hecho nada.
     */
    fun carry(ids: Set<Int>, from: Int, to: Int?, copy: Boolean): Pair<DesignHistory, Set<Int>> {
        val l = pages.toMutableList(); val p = l.getOrNull(from); val nothing = this to emptySet<Int>()
        if (p == null || p.chosen(ids).isEmpty() || to == from || to != null && to !in l.indices || to == null && full || !copy && !p.canMove(ids)) return nothing
        val (q, new) = (if (to == null) p.blank().copy(pid = top + 1) else l[to]).receive(p.chosen(ids))
        if (!copy) l[from] = p.without(ids)
        if (to == null) l.add(from + 1, q) else l[to] = q
        return push(l, to ?: (from + 1)) to new
    }

    /** Pone una foto donde se pidió. Si su página ya no está, en la que cambió la última. Devuelve también en cuál ha quedado. */
    fun photo(img: DesignImage, into: DesignSpot?, or: Int = at): Pair<DesignHistory, Int> { val n = where(into?.page).takeIf { it >= 0 } ?: or; return push(pages[n].photo(img, into), n) to n }

    companion object {
        const val MAX = 100
        /** Los pasos que se guardan siempre, y las letras que pueden ocupar los dibujos a mano de todos. */
        const val LEAST = 10; const val HEAVY = 3_000_000
        const val MAX_PAGES = 50
    }
}

/** Lo que ocupan sus dibujos a mano. */
internal val DesignPage.weight: Int get() = items.sumOf { it.trace?.weight ?: 0 }

/** Otra página en blanco con la medida y el fondo de esta. */
fun DesignPage.blank() = copy(items = emptyList(), pass = null, collage = null)

/** Todas con lo que dura [from] en el vídeo. */
fun List<DesignPage>.withTime(from: DesignPage) = map { it.copy(time = from.time) }

/** Todas entran como [from]. La primera se queda como está: no entra detrás de ninguna. */
fun List<DesignPage>.withPass(from: DesignPage) = mapIndexed { n, p -> if (n == 0) p else p.copy(pass = from.pass) }

/** El fondo de [from] en todas; lo demás de cada una no cambia. */
fun List<DesignPage>.withBackground(from: DesignPage) = map { it.copy(background = from.background, background2 = from.background2, gradient = from.gradient, back = from.back) }
