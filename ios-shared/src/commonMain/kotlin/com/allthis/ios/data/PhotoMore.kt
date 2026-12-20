package com.allthis.ios.data

import kotlinx.datetime.LocalDate

/* «Foto a realidad», segunda parte (20-dic): recetas, productos del tique a la despensa y factura del taller al coche. */

/** Gasto añadido a un vehículo desde una foto: lo justo para quitarlo al deshacer. */
data class CarUndo(val vehicleId: String, val entry: RecEntry, val kmBefore: Double?)

object PhotoMore {
    private val plate = Regex("\\b(\\d{4})[\\s-]?([BCDFGHJKLMNPRSTVWXYZ]{3})\\b")
    private val steps = Regex("^(preparacion|elaboracion|modo de|pasos|instrucciones)\\b")
    private val bullet = Regex("^[-•*·]\\s*")

    fun cars(d: AppData): List<Rec> = d.records.filter { it.kind == "vehicle" && !it.done && !GarageMore.archived(it) }

    private fun compact(s: String) = s.uppercase().filter { it.isLetterOrDigit() }

    /**
     * De qué vehículo es la factura, y qué decir. Con matrícula en el papel, solo vale la que coincide; sin ella, se propone el único
     * que haya. Con varios y sin matrícula, elige la persona.
     */
    fun carOf(text: String, d: AppData): Pair<String?, String> {
        val all = cars(d)
        if (all.isEmpty()) return null to ""
        val read = plate.findAll(text.uppercase()).map { it.groupValues[1] + it.groupValues[2] }.distinct().toList()
        all.firstOrNull { it.place.isNotBlank() && compact(it.place) in read }?.let { return it.id to "" }
        if (read.isNotEmpty() && all.any { it.place.isNotBlank() }) return null to "La matrícula ${read.first()} no es la de ninguno de tus vehículos: elige cuál es, si lo es."
        return all.singleOrNull()?.id to ""
    }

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
