package com.allthis.ios.data

import kotlinx.datetime.LocalDate

/** Una columna de la tabla. [cell]: lo que se lee; [key]: por qué se ordena (null = vacía, siempre al final). */
internal class TableColumn(val id: String, val label: String, val end: Boolean = false, val key: (Rec) -> Comparable<*>?, val cell: (Rec) -> String)

/** Por qué columna se ordena la tabla y hacia dónde. */
internal data class TableOrder(val column: String, val down: Boolean = false)

/**
 * Tabla de solo lectura sobre los mismos registros de la lista: no copia ni guarda nada, solo qué vista se prefiere ([AppData.recordViews]).
 * Las columnas son los campos del tipo que tengan algo escrito en algún registro. Lo que la tarjeta calcula (próximo cobro, km, garantía) sale igual aquí.
 */
internal object RecordTable {
    const val TABLE = "tabla"
    const val NAME = "nombre"
    /** Los días del ciclo tienen su calendario; el aparcamiento es uno cada vez, con su mapa. */
    private val without = setOf("cycleday", "period", "parking", "emergency")

    fun supports(kind: String): Boolean = kind !in without
    /** Con pocos registros la lista se lee mejor: no se ofrece, salvo que ya se haya elegido. */
    fun offered(kind: String, count: Int, chosen: Boolean): Boolean = supports(kind) && count > 0 && (count > 4 || chosen || RecordBoard.supports(kind))

    fun name(r: Rec): String = r.title.ifBlank { r.person.ifBlank { r.date?.let(Format::date) ?: "Sin nombre" } }
    private fun num(d: Double): String = if (d == d.toLong().toDouble()) d.toLong().toString() else d.toString().replace('.', ',')
    private val digits = Regex("\\d+")
    /** Para ordenar: sin tildes ni mayúsculas, y los números por su valor («9:30» antes que «10:00», «Piso 2» antes que «Piso 10»). */
    private fun word(s: String): String? = s.trim().ifEmpty { null }?.let { t -> digits.replace(t) { it.value.trimStart('0').padStart(12, '0') }.let { DocValues.plain(it).ifBlank { it } } }
    /** Las indicaciones para escribir no van en el título de la columna; las unidades, sí. */
    private val hint = Regex(" ?\\((p\\. ej|hh|HH|separad|uno por|uds|km, €|si no|número, opc)[^)]*\\)")
    /** «500 g» antes que «2 kg»: en gramos o mililitros. Las demás unidades, por su número. */
    private fun size(d: Double, unit: String): Double = when (unit.trim().lowercase()) { "kg", "l", "litro", "litros" -> d * 1000; "cl" -> d * 10; else -> d }
    /** Lo atrasado primero, luego lo que está cerca y después lo demás. */
    private fun urgency(b: Badge): String = (when (b.tone) { Tone.BAD -> "0"; Tone.WARN -> "1"; else -> "2" }) + word(b.text).orEmpty()
    private fun short(label: String) = label.replace(hint, "").trim()

    private fun day(r: Rec, today: LocalDate): String? = if (r.kind != "subscription") r.date else if (r.done || SubMath.paused(r)) null else Subs.next(r, today)?.toString() ?: r.date
    private fun end(r: Rec): String? = if (r.kind == "inventory") InventoryMore.warrantyEnd(r)?.toString() ?: r.endDate else r.endDate

    /** Las columnas de [spec] que tienen algo en [list]. La primera es el nombre o, en lo que se apunta por días (turnos, repostajes, lecturas), el día. */
    fun columns(spec: KindSpec, list: List<Rec>, today: LocalDate): List<TableColumn> {
        val titled = spec.fields.firstOrNull { it.field == Field.TITLE }?.takeIf { it.required }
        val dated = spec.fields.firstOrNull { it.field == Field.DATE }?.takeIf { titled == null }
        val units = spec.fields.any { it.field == Field.UNIT }
        fun text(id: String, label: String, of: (Rec) -> String) = TableColumn(id, label, key = { word(of(it)) }, cell = of)
        fun date(id: String, label: String, of: (Rec) -> String?) = TableColumn(id, label, key = { Days.parse(of(it))?.toString() }, cell = { r -> of(r).orEmpty().let { if (Days.parse(it) == null) it else Format.date(it) } })
        fun number(id: String, label: String, of: (Rec) -> Double?) = TableColumn(id, label, true, { r -> of(r)?.let { size(it, r.unit) } }) { r -> of(r)?.let { if (units) "${num(it)} ${r.unit}".trim() else num(it) }.orEmpty() }
        fun money(id: String, label: String, of: (Rec) -> Long?) = TableColumn(id, label, true, of) { r -> of(r)?.let(Format::money).orEmpty() }
        val rest = spec.fields.filter { !it.multiline }.mapNotNull { f ->
            val label = short(f.label)
            when (f.field) {
                // Lo que va delante no se repite; las notas largas se leen en la ficha.
                Field.TITLE -> if (dated == null) null else text("titulo", label) { it.title }
                Field.NOTE, Field.UNIT -> null
                Field.STATUS -> text("estado", label) { if (RecordBoard.supports(it.kind)) RecordBoard.of(it).takeIf { s -> s != RecordBoard.OTHER } ?: it.status else it.status }
                Field.PERSON -> text("persona", label) { if (dated == null && it.title.isBlank()) "" else it.person }
                Field.PLACE -> text("lugar", label) { it.place }
                Field.TAGS -> text("etiquetas", label) { it.tags.joinToString(", ") }
                Field.AMOUNT -> money("importe", label) { it.amountCents }
                Field.DATE -> if (f === dated) null else date("fecha", label) { day(it, today) }
                Field.END_DATE -> date("fin", label) { end(it) }
                Field.EVERY_DAYS -> TableColumn("cada", label, true, { it.everyDays }) { r -> r.everyDays?.toString().orEmpty() }
                Field.NUMBER -> number("numero", label) { if (it.kind == "drive") Trips.kmOf(it) else it.number }
                Field.TARGET -> number("objetivo", label) { it.target }
                Field.EXTRA -> when (f.extraType) {
                    ExtraType.DATE -> date("x-${f.key}", label) { it.x(f.key) }
                    ExtraType.NUMBER -> TableColumn("x-${f.key}", label, true, { it.x(f.key).trim().replace(',', '.').toDoubleOrNull() }) { it.x(f.key) }
                    // La antelación de un aviso no dice nada del registro.
                    ExtraType.LEAD -> null
                    else -> text("x-${f.key}", label) { it.x(f.key) }
                }
            }
        } + listOfNotNull(
            money("queda", "Queda") { r -> Debts.left(r).takeIf { !r.done && Debts.paid(r) > 0 } }.takeIf { spec.kind == "debt" },
            money("prima", "Prima al año") { Insurance.current(it) }.takeIf { spec.kind == Insurance.KIND },
            // Donde hay tablero, el estado ya lo dice.
            spec.doneLabel?.takeIf { !RecordBoard.supports(spec.kind) }?.let { l -> TableColumn("hecho", l, key = { if (it.done) 0 else null }) { if (it.done) "Sí" else "" } },
            // El mismo aviso que lleva la tarjeta: «En pausa», «Caduca en 3 días», «Racha: 5 días»…
            TableColumn("ahora", "Ahora", key = { r -> spec.badge(r, today)?.let(::urgency) }) { spec.badge(it, today)?.text.orEmpty() })
        val first = if (dated != null) TableColumn(NAME, short(dated.label), key = { Days.parse(it.date)?.toString() }) { r -> r.date?.let { if (Days.parse(it) == null) it else Format.date(it) }?.ifBlank { null } ?: "Sin fecha" }
        else TableColumn(NAME, short(titled?.label ?: "Nombre"), key = { word(name(it)) }, cell = ::name)
        return listOf(first) + rest.distinctBy { it.id }.filter { c -> list.any { c.cell(it).isNotBlank() } }
    }

    /** [list] por la columna de [order]; lo vacío, al final en los dos sentidos. Sin orden, o con una columna que ya no está, como venía. */
    fun sorted(list: List<Rec>, columns: List<TableColumn>, order: TableOrder?): List<Rec> {
        val c = columns.firstOrNull { it.id == order?.column } ?: return list
        val (with, without) = list.partition { c.key(it) != null }
        @Suppress("UNCHECKED_CAST") val by = Comparator<Rec> { a, b -> (c.key(a) as Comparable<Any>).compareTo(c.key(b) as Any) }
        return with.sortedWith(if (order!!.down) by.reversed() else by) + without
    }

    /** Un toque en el título: de menor a mayor, al revés y otra vez el orden de siempre. */
    fun next(now: TableOrder?, column: String): TableOrder? = if (now?.column != column) TableOrder(column) else if (!now.down) TableOrder(column, true) else null

    /** La fila entera, para VoiceOver. */
    fun spoken(r: Rec, columns: List<TableColumn>): String = (listOf(columns.first().cell(r)) + columns.drop(1).mapNotNull { c -> c.cell(r).takeIf { it.isNotBlank() }?.let { "${c.label}: $it" } }).joinToString(". ")
}
