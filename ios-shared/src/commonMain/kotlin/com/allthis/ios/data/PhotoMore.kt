package com.allthis.ios.data

import kotlinx.datetime.LocalDate

/* «Foto a realidad», segunda parte (20-dic): recetas, productos del tique a la despensa y factura del taller al coche. */

/** Gasto añadido a un vehículo desde una foto: lo justo para quitarlo al deshacer. */
data class CarUndo(val vehicleId: String, val entry: RecEntry, val kmBefore: Double?)

object PhotoMore {
    /** Matrículas que se reconocen sueltas: la española actual y la antigua (M-1234-AB, M-123456). */
    private val plate = Regex("\\b(?:\\d{4}[\\s-]?[BCDFGHJKLMNPRSTVWXYZ]{3}|[A-Z]{1,2}[\\s-]?\\d{4}[\\s-]?[A-Z]{1,2}|[A-Z]{1,2}-\\d{4,6})\\b")
    /** El papel dice que trae una, aunque sea extranjera o no se lea bien. */
    private val plateWord = Regex("\\b(?:matriculas?|matric|placa|patente|license plate|registration|immatriculation|kennzeichen|targa)\\b")
    private val steps = Regex("^(preparacion|elaboracion|modo de|pasos|instrucciones)\\b")
    private val bullet = Regex("^[-•*·]\\s*")

    fun cars(d: AppData): List<Rec> = d.records.filter { it.kind == "vehicle" && !it.done && !GarageMore.archived(it) }

    private fun compact(s: String) = s.uppercase().filter { it.isLetterOrDigit() }

    /**
     * De qué vehículo es la factura, y qué decir. Si el papel trae matrícula (o dice que la trae), solo vale el vehículo que la tenga
     * guardada; un vehículo sin matrícula no se da por bueno. Sin ninguna señal, se propone el único que haya. Si no, elige la persona.
     */
    fun carOf(text: String, d: AppData): Pair<String?, String> {
        val all = cars(d)
        if (all.isEmpty()) return null to ""
        val up = text.uppercase()
        val same = all.filter { it.place.isNotBlank() && has(up, compact(it.place)) }
        if (same.isNotEmpty()) return same.singleOrNull()?.id to if (same.size > 1) "Tienes varios vehículos con esa matrícula: elige cuál es." else ""
        val read = plate.find(up)?.value?.let(::compact)
        if (read != null || plateWord.containsMatchIn(TextNorm.normalize(text)))
            return null to "La matrícula del papel${read?.let { " ($it)" }.orEmpty()} no coincide con ninguna de las que tienes guardadas: elige el vehículo, si es uno de los tuyos."
        return all.singleOrNull()?.id to ""
    }

    /** [code] aparece en el texto como una palabra aparte, con o sin espacios, puntos o guiones en medio. */
    private fun has(up: String, code: String) = code.length >= 4 &&
        Regex("(?<![\\p{L}\\d])" + code.map { Regex.escape(it.toString()) }.joinToString("[\\s.·-]?") + "(?![\\p{L}\\d])").containsMatchIn(up)

    /** Receta con su lista de ingredientes y su preparación. Sin las dos cosas no se propone (la etiqueta de un producto no es una receta). */
    fun recipe(lines: List<String>): PhotoAction? {
        val norm = lines.map { TextNorm.normalize(it) }
        val i = norm.indexOfFirst { it.startsWith("ingredientes") }
        if (i < 0) return null
        val p = norm.withIndex().firstOrNull { it.index > i && steps.containsMatchIn(it.value) }?.index ?: return null
        val inline = lines[i].substringAfter(':', "").trim()
        val ing = (listOf(inline) + lines.subList(i + 1, p)).map { it.replace(bullet, "").trim() }.filter { it.isNotEmpty() }
        if (ing.size < 2) return null
        val how = (listOf(lines[p].substringAfter(':', "").trim()) + lines.drop(p + 1)).filter { it.isNotEmpty() }
        val head = norm.take(i + 1).joinToString(" ")
        return PhotoAction("a0", PhotoActionKind.RECIPE, lines.take(i).firstOrNull { l -> l.count(Char::isLetter) >= 3 }?.take(80) ?: "Receta", note = how.joinToString("\n"),
            detail = ing.joinToString("\n"), amount = Regex("(\\d{1,2})\\s*(?:personas|raciones|comensales)").find(head)?.groupValues?.get(1)?.toDouble(),
            minutes = Regex("(\\d{1,3})\\s*min").find(head)?.groupValues?.get(1)?.toDouble())
    }

    /** Un producto por línea del tique, sin marcar: el tique no dice qué es comida ni cuándo caduca, así que lo pone la persona. */
    fun pantry(a: PhotoAction, d: AppData): List<PhotoAction> = a.lines.mapIndexed { i, l ->
        PhotoActions.check(PhotoAction("${a.id}-d$i", PhotoActionKind.PANTRY, l.name, checked = false, amount = l.quantityMilli / 1000.0, unit = l.unit.label, detail = "Despensa"), d)
    }
}

internal fun Store.savePantry(a: PhotoAction): String = saveRec(Rec("", "pantry", a.title.trim(), status = a.detail, number = a.amount, unit = a.unit, endDate = a.date))

internal fun Store.saveRecipe(a: PhotoAction): String = saveRec(Rec("", "recipe", a.title.trim(), place = a.detail.trim(), note = a.note.trim(), number = a.amount, target = a.minutes))

/** Apunta la factura en «Otros gastos» del vehículo. El gasto de Finanzas lo crea quien llama; null si ya no existe ese vehículo. */
internal fun Store.addCarCost(a: PhotoAction): CarUndo? {
    val v = data.value.records.firstOrNull { it.id == a.vehicleId && it.kind == "vehicle" } ?: return null
    val e = carEntry(a)
    addVehicleCost(v.id, e, toFinance = false)
    return CarUndo(v.id, e, v.number)
}

internal fun carEntry(a: PhotoAction) = RecEntry(a.date!!, a.cents, a.km, "Reparación: ${a.title.trim()}")

/** Quita ese apunte y, si los kilómetros eran los de la factura, deja los de antes. */
internal fun Store.undoCarCost(u: CarUndo) {
    deleteVehicleCost(u.vehicleId, u.entry)
    val v = data.value.records.firstOrNull { it.id == u.vehicleId } ?: return
    if (u.entry.number != null && v.number == u.entry.number && v.number != u.kmBefore) saveRec(v.copy(number = u.kmBefore))
}

/** Texto para compartir los días libres: solo las fechas, sin empleo ni horarios. */
fun freeDaysText(days: List<LocalDate>): String = "Mis próximos días libres:\n" + days.joinToString("\n") { Format.longDate(it) }
