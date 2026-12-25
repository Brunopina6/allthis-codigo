package com.allthis.ios.data

/**
 * Operadores del buscador universal (plan del 22-dic; idea de los operadores de Obsidian, Joplin y DEVONthink, sin copiar nada):
 * - `"frase exacta"`: tiene que aparecer tal cual (sin tildes ni mayúsculas).
 * - `-palabra`: no puede aparecer (solo al principio de una palabra: «Coca-Cola» no excluye nada).
 * - `luz OR agua`: basta con una de las dos (OR en mayúsculas; «o» es una palabra normal).
 * - `tipo:documentos` (o notas, tareas, eventos, finanzas, registros, compra, qr, archivos, páginas): solo esa sección.
 * - `desde:2026-12-01` y `hasta:2026-12-31` (también 1/12/2026): solo lo que tiene una fecha en ese intervalo.
 * Lo demás se busca como siempre ([DataSearch.terms]). Una búsqueda sin operadores se comporta exactamente igual que antes.
 */
data class SearchQuery(
    /** Lo que queda sin operadores, para la búsqueda de siempre. */
    val plain: String,
    val phrases: List<String> = emptyList(),
    val excluded: List<String> = emptyList(),
    /** Grupos «a OR b»: en cada uno basta con una palabra. */
    val anyOf: List<List<String>> = emptyList(),
    val group: String? = null,
    val from: String? = null,
    val to: String? = null,
    /** Operadores que no se entendieron (se dicen, no se ignoran en silencio). */
    val unknown: List<String> = emptyList(),
) {
    val hasOperators: Boolean get() = phrases.isNotEmpty() || excluded.isNotEmpty() || anyOf.isNotEmpty() || group != null || from != null || to != null || unknown.isNotEmpty()

    companion object {
        private val groupNames = mapOf(
            "pagina" to "Páginas", "paginas" to "Páginas", "nota" to "Notas", "notas" to "Notas", "tarea" to "Tareas", "tareas" to "Tareas", "evento" to "Eventos", "eventos" to "Eventos",
            "finanzas" to "Finanzas", "gasto" to "Finanzas", "gastos" to "Finanzas", "movimiento" to "Finanzas", "movimientos" to "Finanzas",
            "registro" to "Registros", "registros" to "Registros", "ficha" to "Registros", "fichas" to "Registros", "compra" to "Compra",
            "qr" to "QR", "archivo" to "Archivos", "archivos" to "Archivos", "documento" to "Documentos", "documentos" to "Documentos", "doc" to "Documentos", "docs" to "Documentos",
        )
        private val iso = Regex("^(\\d{4})-(\\d{1,2})-(\\d{1,2})$")
        private val dmy = Regex("^(\\d{1,2})[/.](\\d{1,2})[/.](\\d{4})$")

        internal fun day(s: String): String? {
            fun two(x: String) = x.padStart(2, '0')
            val (y, m, d) = iso.find(s)?.destructured?.let { (y, m, d) -> Triple(y, m, d) }
                ?: dmy.find(s)?.destructured?.let { (d, m, y) -> Triple(y, m, d) } ?: return null
            val mm = m.toInt(); val dd = d.toInt()
            return if (mm in 1..12 && dd in 1..31) "$y-${two(m)}-${two(d)}" else null
        }

        fun parse(raw: String): SearchQuery {
            val phrases = mutableListOf<String>()
            // Las frases van primero: dentro de comillas nada es operador.
            var rest = Regex("\"([^\"]*)\"").replace(raw) { m -> TextNorm.normalize(m.groupValues[1]).takeIf { it.isNotBlank() }?.let { phrases += it }; " " }
            val tokens = rest.split(Regex("\\s+")).filter { it.isNotBlank() }
            val plain = mutableListOf<String>(); val excluded = mutableListOf<String>(); val anyOf = mutableListOf<List<String>>()
            val unknown = mutableListOf<String>()
            var group: String? = null; var from: String? = null; var to: String? = null
            var i = 0
            while (i < tokens.size) {
                val t = tokens[i]
                val key = t.substringBefore(':', "").lowercase()
                val value = t.substringAfter(':', "")
                when {
                    // «a OR b OR c»
                    i + 2 < tokens.size && tokens[i + 1] == "OR" -> {
                        val alt = mutableListOf(t)
                        while (i + 2 < tokens.size && tokens[i + 1] == "OR") { alt += tokens[i + 2]; i += 2 }
                        anyOf += alt.flatMap { TextNorm.words(it) }.distinct()
                    }
                    key == "tipo" -> groupNames[TextNorm.normalize(value)]?.let { group = it } ?: run { unknown += t }
                    key == "desde" -> day(value)?.let { from = it } ?: run { unknown += t }
                    key == "hasta" -> day(value)?.let { to = it } ?: run { unknown += t }
                    t.length > 1 && t.startsWith("-") && t[1].isLetterOrDigit() -> excluded += TextNorm.words(t.drop(1))
                    else -> plain += t
                }
                i++
            }
            return SearchQuery(plain.joinToString(" "), phrases, excluded.distinct(), anyOf, group, from, to, unknown)
        }

        /** La búsqueda dicha en palabras, para comprobar que se entendió lo que se quería. Null si no tiene operadores. */
        fun explain(raw: String): String? {
            val q = parse(raw)
            if (!q.hasOperators) return null
            val parts = mutableListOf<String>()
            parts += "Busca " + (q.group?.lowercase() ?: "en todo")
            if (q.plain.isNotBlank()) parts += "con «${q.plain.trim()}»"
            q.phrases.forEach { parts += "con la frase exacta «$it»" }
            q.anyOf.forEach { parts += "con " + it.joinToString(" o ") { w -> "«$w»" } }
            if (q.excluded.isNotEmpty()) parts += "sin " + q.excluded.joinToString(" ni ") { "«$it»" }
            if (q.from != null && q.to != null) parts += "con fecha del ${Format.date(q.from)} al ${Format.date(q.to)}"
            else q.from?.let { parts += "con fecha desde el ${Format.date(it)}" } ?: q.to?.let { parts += "con fecha hasta el ${Format.date(it)}" }
            var s = parts.joinToString(", ") + "."
            if (q.unknown.isNotEmpty()) s += " No se entiende: ${q.unknown.joinToString(", ")} (se usa, por ejemplo, tipo:documentos, desde:2026-12-01)."
            return s
        }
    }
}

/** Búsqueda guardada del buscador universal, con su nombre. */
@kotlinx.serialization.Serializable
data class SavedQuery(val name: String, val query: String, val at: Long = 0)

object SavedQueries {
    const val MAX = 20

    /** La añade arriba; si ya estaba la misma consulta, solo cambia el nombre. Vacías no. */
    fun add(list: List<SavedQuery>, name: String, query: String, now: Long): List<SavedQuery> {
        val q = query.trim().take(200)
        if (q.isEmpty()) return list
        val n = name.trim().ifBlank { q }.take(60)
        return (listOf(SavedQuery(n, q, now)) + list.filterNot { it.query == q }).take(MAX)
    }
}

fun Store.saveQuery(name: String, query: String) = update { it.copy(savedQueries = SavedQueries.add(it.savedQueries, name, query, Store.now())) }
fun Store.deleteQuery(query: String) = update { d -> d.copy(savedQueries = d.savedQueries.filterNot { it.query == query }) }
