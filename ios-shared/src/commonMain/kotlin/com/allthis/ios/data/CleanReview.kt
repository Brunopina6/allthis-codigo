package com.allthis.ios.data

import kotlinx.serialization.Serializable
import kotlin.math.floor

// =====================================================================================================
// Revisión de Herramientas (8-dic): CleanThis como core-cleandroid de Android (`SizeFormat`, historial de limpiezas,
// duplicados con lo que se puede liberar y la copia que se conserva). Probado en `HerramientasRevisionTest`.
// =====================================================================================================

/**
 * Tamaños en español («1,5 MB»), en unidades de 1024, como `SizeFormat` de Android: una cifra decimal por debajo de 10,
 * ninguna por encima y dos desde GB. «1023,6 KB» se escribe «1,0 MB», nunca «1024 KB».
 */
object SizeFormat {
    private val units = listOf("B", "KB", "MB", "GB", "TB")

    private fun pow10(d: Int): Long = when (d) { 0 -> 1; 1 -> 10; else -> 100 }

    /** [v] redondeado a [d] decimales (mitad hacia arriba) y escrito con coma. */
    private fun fixed(v: Double, d: Int): Pair<Double, String> {
        val p = pow10(d)
        val n = floor(v * p + 0.5 + 1e-9).toLong()
        val text = if (d == 0) "$n" else "${n / p}," + (n % p).toString().padStart(d, '0')
        return n.toDouble() / p to text
    }

    fun bytes(value: Long): String {
        if (value < 0) return "—"
        if (value < 1024) return "$value B"
        var unit = 0
        var v = value.toDouble()
        while (v >= 1024 && unit < units.lastIndex) { v /= 1024; unit++ }
        val decimals = when { unit >= 3 -> 2; v < 10 -> 1; else -> 0 }
        var (rounded, text) = fixed(v, decimals)
        if (rounded >= 1024 && unit < units.lastIndex) { unit++; text = fixed(rounded / 1024, 1).second }
        return text + " " + units[unit]
    }

    fun estimated(value: Long): String = if (value < 0) "—" else "≈ " + bytes(value)

    fun of(value: Long?, real: Boolean): String = when {
        value == null -> "No disponible"
        real -> bytes(value)
        else -> estimated(value)
    }

    fun percent(part: Long, total: Long): Int = if (total <= 0 || part <= 0) 0 else ((part.coerceAtMost(total) * 100.0) / total).toInt().coerceIn(0, 100)

    /** Diferencia de espacio libre MEDIDA: «+1,2 MB», «−300 KB» o «sin cambios». */
    fun delta(before: Long, after: Long): String {
        val d = after - before
        return when {
            d == 0L -> "sin cambios"
            d > 0 -> "+" + bytes(d)
            else -> "−" + bytes(-d)
        }
    }
}

/**
 * Una limpieza del historial local, como `AnalysisRecord` de Android. Solo cifras: nunca rutas ni nombres de archivo.
 * [freeBefore] y [freeAfter] son el espacio libre que da iOS antes y después (-1 si no se pudo medir).
 */
@Serializable
data class CleanRecord(
    val at: Long,
    val kind: String = TRASHED,
    val count: Int = 0,
    val bytes: Long = 0,
    val freeBefore: Long = -1,
    val freeAfter: Long = -1,
) {
    companion object {
        const val TRASHED = "papelera"
        const val PURGED = "borrado"
        const val RESTORED = "restaurado"
    }
}

object CleanHistory {
    const val MAX_ENTRIES = 60

    /** Añade una limpieza (la más reciente primero) y guarda como mucho [MAX_ENTRIES]. Nada que no haya hecho la persona. */
    fun add(list: List<CleanRecord>, r: CleanRecord): List<CleanRecord> =
        if (r.count <= 0) list else (listOf(r) + list).sortedByDescending { it.at }.take(MAX_ENTRIES)

    fun line(r: CleanRecord): String {
        val what = when (r.kind) {
            CleanRecord.PURGED -> "Borrados definitivamente"
            CleanRecord.RESTORED -> "Restaurados"
            else -> "A la papelera"
        }
        val freed = if (r.freeBefore >= 0 && r.freeAfter >= 0) " · espacio libre medido: ${SizeFormat.delta(r.freeBefore, r.freeAfter)}" else ""
        return "$what: ${r.count} (${SizeFormat.bytes(r.bytes)})$freed"
    }

    /** Total enviado a la papelera según el historial (lo que se movió, no lo que iOS dice que se liberó). */
    fun totalTrashed(list: List<CleanRecord>): Long = list.filter { it.kind == CleanRecord.TRASHED }.sumOf { it.bytes }
}

/** Duplicados como `Duplicates` de Android: cuánto se puede liberar y qué copia se conserva. */
object CleanDupes {
    enum class Keep(val label: String) { OLDEST("La más antigua"), NEWEST("La más reciente") }

    /** Lo que se libera conservando una copia por grupo, o todas las protegidas si hay varias. */
    fun reclaimable(groups: List<List<CleanItem>>): Long = groups.sumOf { g -> val go = propose(g, Keep.OLDEST); g.sumOf { if (it.path in go) it.size else 0 } }

    /** Selección para un grupo conservando [keep] (o la protegida, que nunca se toca). */
    fun propose(group: List<CleanItem>, keep: Keep): Set<String> {
        val ordered = group.sortedBy { it.modified }
        val kept = group.firstOrNull { !it.selectable } ?: if (keep == Keep.OLDEST) ordered.first() else ordered.last()
        return group.filter { it !== kept && it.selectable }.map { it.path }.toSet()
    }

    /** De [chosen], las copias de los grupos en los que la que se iba a conservar ya no está ([there]): moverlas dejaría a la persona sin ninguna. */
    fun orphans(groups: List<List<CleanItem>>, chosen: Set<String>, there: (CleanItem) -> Boolean): Set<String> =
        groups.filter { g -> g.filter { it.path !in chosen }.let { rest -> rest.isNotEmpty() && rest.none(there) } }.flatten().map { it.path }.toSet() intersect chosen

    /** Conserva justo [path] dentro de su grupo. */
    fun keepOnly(group: List<CleanItem>, path: String): Set<String> = group.filter { it.path != path && it.selectable }.map { it.path }.toSet()
}

/**
 * Revisión de duplicados uno a uno con deshacer, como `ReviewSession` de Android (`ReviewSwiper`): se enseña cada copia que
 * sobra (nunca la que se conserva de su grupo, así que siempre queda una), se decide «Conservar» o «A la papelera» y se puede
 * deshacer la última decisión. No se mueve nada hasta confirmarlo al final; lo movido se puede restaurar desde la papelera.
 * Inmutable: cada paso devuelve una revisión nueva (se guarda tal cual en el estado de Compose).
 */
data class DupeReview(
    val items: List<CleanItem>,
    /** Copia que se conserva de cada grupo, por la ruta de cada copia revisada. */
    val keptFor: Map<String, CleanItem>,
    /** true = a la papelera; false = conservar. */
    val decisions: Map<String, Boolean> = emptyMap(),
    val history: List<String> = emptyList(),
) {
    val current: CleanItem? get() = items.firstOrNull { it.path !in decisions }
    val finished: Boolean get() = current == null
    val reviewed: Int get() = decisions.size
    val canUndo: Boolean get() = history.isNotEmpty()
    val toTrash: List<CleanItem> get() = items.filter { decisions[it.path] == true && it.selectable }
    val toTrashBytes: Long get() = toTrash.sumOf { it.size }

    fun keep(): DupeReview = decide(false)
    fun trash(): DupeReview = decide(true)
    private fun decide(trash: Boolean): DupeReview {
        val item = current ?: return this
        return copy(decisions = decisions + (item.path to trash), history = history + item.path)
    }

    /** Deshace la última decisión: esa copia vuelve a ser la actual. */
    fun undo(): DupeReview {
        val last = history.lastOrNull() ?: return this
        return copy(decisions = decisions - last, history = history.dropLast(1))
    }

    companion object {
        /** Las copias que sobran de cada grupo conservando [keep] (o la protegida), en el orden de los grupos. */
        fun of(groups: List<List<CleanItem>>, keep: CleanDupes.Keep): DupeReview {
            val items = mutableListOf<CleanItem>()
            val kept = mutableMapOf<String, CleanItem>()
            for (g in groups) {
                val extra = CleanDupes.propose(g, keep)
                val keeper = g.firstOrNull { it.path !in extra } ?: continue
                g.filter { it.path in extra }.sortedBy { it.modified }.forEach { items += it; kept[it.path] = keeper }
            }
            return DupeReview(items, kept)
        }
    }
}
