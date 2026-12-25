package com.allthis.ios.data

/** Lo que un lote hizo con un elemento. [before] null: lo creó el lote; [after] null: lo borró ([trashId]: su entrada en la papelera). */
internal data class LotStep<T : Any>(val before: T?, val after: T?, val trashId: String? = null)

/**
 * Deshacer de un cambio hecho a varios elementos a la vez. Cada grupo (una tarea que se repite y la copia hecha que dejó, por ejemplo)
 * se deshace entero o no se toca: solo si todos sus pasos siguen como los dejó el lote. Así no se pisa lo que se haya cambiado después
 * ni vuelve lo que se borró definitivamente.
 */
internal class LotUndo<T : Any>(val groups: List<List<LotStep<T>>>, val id: (T) -> String) {
    /** [undone] grupos vuelven a estar como antes; [kept] han cambiado después y se quedan como están. */
    class Result<T>(val list: List<T>, val trash: List<TrashedItem>, val undone: Int, val kept: Int)

    fun revert(list: List<T>, trash: List<TrashedItem>): Result<T> {
        // Una marca de orden por elemento: los que cambian se quedan en su sitio.
        val now = LinkedHashMap<String, T>().apply { list.forEach { put(id(it), it) } }
        val bin = trash.mapTo(HashSet()) { it.id }
        val back = mutableListOf<T>()
        var undone = 0
        // Del último al primero: un grupo puede apoyarse en lo que dejó otro anterior.
        for (g in groups.asReversed()) {
            val same = g.all { s ->
                if (s.after != null) now[id(s.after)] == s.after
                else s.before != null && s.trashId in bin && id(s.before) !in now
            }
            if (!same) continue
            undone++
            for (s in g) when {
                s.after == null -> { s.before?.let { back.add(0, it); now[id(it)] = it }; bin -= s.trashId!! }
                s.before == null -> now -= id(s.after)
                else -> now[id(s.after)] = s.before
            }
        }
        val late = back.mapTo(HashSet()) { id(it) }
        return Result(now.values.filterNot { id(it) in late } + back.map { now.getValue(id(it)) }, trash.filter { it.id in bin }, undone, groups.size - undone)
    }
}
