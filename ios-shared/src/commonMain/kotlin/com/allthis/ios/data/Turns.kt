package com.allthis.ios.data

/**
 * Tareas de casa por turnos, en «Última vez»: cada vez que se marca hecha le toca a la siguiente persona. El turno sale del historial, no se
 * apunta aparte: así, deshacer o corregir un día también lo corrige. Los nombres se escriben a mano y no salen del iPhone.
 */
object Turns {
    /** Nombres separados por comas, en orden. */
    const val KEY = "turns"
    /** Cuántas veces del historial van antes del primer turno (puede ser negativo al pasar turno). */
    const val SKIP = "turnsSkip"
    private const val MAX = 12

    fun parse(s: String?): List<String> = s.orEmpty().split(',', ';', '\n').map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.take(MAX)
    /** Con una sola persona no hay turnos. */
    fun people(r: Rec): List<String> = if (r.kind != "lasttime") emptyList() else parse(r.extra[KEY]).takeIf { it.size > 1 }.orEmpty()

    private fun skip(r: Rec) = r.extra[SKIP]?.toIntOrNull() ?: 0
    /** Las personas por orden, empezando por la que toca ahora. */
    fun order(r: Rec): List<String> { val p = people(r); if (p.isEmpty()) return p; val i = (r.history.size - skip(r)).mod(p.size); return p.drop(i) + p.take(i) }
    fun next(r: Rec): String? = order(r).firstOrNull()

    /** Le toca a la siguiente sin marcarla hecha. */
    fun pass(r: Rec): Rec = if (people(r).isEmpty()) r else at(r, skip(r) - 1)
    private fun at(r: Rec, skip: Int) = r.copy(extra = r.extra + (SKIP to skip.toString()))

    /** Al guardar la ficha: si cambia la lista, sigue tocándole a la misma persona (o a quien ocupa su sitio, si solo cambia el nombre); si no, empieza la primera. */
    fun saved(prev: Rec?, r: Rec): Rec {
        val p = people(r)
        if (p.isEmpty()) return if (SKIP in r.extra) r.copy(extra = r.extra - SKIP) else r
        if (prev != null && people(prev) == p) return r
        val old = prev?.let(::people).orEmpty(); val n = prev?.let(::next)
        val i = p.indexOfFirst { it.equals(n, ignoreCase = true) }.takeIf { it >= 0 } ?: if (old.size == p.size) old.indexOf(n) else 0
        return at(r, r.history.size - i)
    }
}

fun Store.passTurn(id: String) = update { d -> d.copy(records = d.records.map { if (it.id == id) Turns.pass(it) else it }) }
