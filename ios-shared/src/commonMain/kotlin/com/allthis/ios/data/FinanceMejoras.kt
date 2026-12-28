package com.allthis.ios.data

// Mejoras de Finanzas y Trabajo (9-dic): lo que no cabe en FinanceReview.kt ni en WorkReview.kt.

/** Fichas de Finanzas que dependen de los datos de la persona (sus categorías propias). */
object FinanceSpecs {
    /**
     * Presupuestos y suscripciones con las categorías de gasto propias, como Android (que deja poner un límite o la categoría del
     * cobro en cualquier categoría, también las creadas con «Nueva»). La categoría que ya tenga el registro (por ejemplo, una que
     * llegó de Android) también sale entre las opciones, para que se vea marcada y no se pierda al guardar.
     */
    fun adapt(spec: KindSpec, data: AppData, existing: Rec?): KindSpec = when (spec.kind) {
        "budget" -> spec.copy(fields = spec.fields.map { fs ->
            if (fs.field != Field.TITLE) fs
            else fs.copy(options = (listOf(Budgets.ALL) + data.expenseCategories() + listOfNotNull(existing?.title?.takeIf { it.isNotBlank() })).distinct())
        })
        "subscription" -> spec.copy(fields = spec.fields.map { fs ->
            if (fs.field != Field.EXTRA || fs.key != SubMath.CATEGORY) fs
            else fs.copy(options = (data.expenseCategories() + listOfNotNull(existing?.extra?.get(SubMath.CATEGORY)?.takeIf { it.isNotBlank() })).distinct())
        })
        else -> spec
    }
}

/** Importe de un apunte del préstamo. */
object LoanInput {
    private val zero = Regex("^0+([.,]0{1,2})?$")

    /**
     * Céntimos escritos para un apunte de [kind]. El «Capital del banco» admite 0 € (el banco dice que ya no queda nada, como
     * `LoanMath` de Android, que acepta cualquier capital ≥ 0); el resto, un importe positivo como siempre.
     */
    fun cents(kind: String, text: String): Long? {
        val t = text.trim().replace(" ", "").replace("€", "")
        if (kind == LoanEvents.CHECK && zero.matches(t)) return 0
        return Format.parseMoney(text)
    }

    /**
     * Capital pendiente hoy: el del cuadro tras la última cuota vencida, con lo apuntado desde entonces hasta hoy por orden: el
     * «Capital del banco» lo sustituye y una amortización anticipada lo baja (28-dic: antes no bajaba hasta la cuota siguiente).
     */
    fun pending(r: Rec, table: LoanTable, today: kotlinx.datetime.LocalDate): Long {
        val lastRow = table.rows.lastOrNull { it.date <= today }?.date
        return LoanEvents.of(r).filter { it.date <= today && (lastRow == null || it.date > lastRow) }.sortedBy { it.date }.fold(table.pending(today, r.amountCents ?: 0)) { owed, e ->
            when (e.kind) {
                LoanMath.Kind.CHECK -> if (e.cents >= 0) e.cents else owed
                LoanMath.Kind.EXTRA -> owed - e.cents.coerceIn(0, owed)
                else -> owed
            }
        }
    }
}

/** Texto de las vacaciones del año: lo que queda o, si se ha pasado, cuántos días de más (nunca «quedan −3»). */
object Vacations {
    fun text(year: Int, used: Int, total: Int): String = when {
        used <= total -> "Vacaciones de $year: $used de $total días (quedan ${total - used})"
        else -> "Vacaciones de $year: $used de $total días (te has pasado ${used - total} día${if (used - total == 1) "" else "s"})"
    }
}
