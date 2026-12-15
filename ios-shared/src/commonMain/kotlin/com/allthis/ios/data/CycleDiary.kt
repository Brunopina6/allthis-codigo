package com.allthis.ios.data

import kotlin.math.roundToInt

// Ciclo menstrual (11-dic): registro de un día desde la pantalla nueva. Se guarda en el mismo «cycleday» de siempre; las claves
// nuevas (temperatura, flujo cervical y pastilla) van en `extra`. Las claves que no conoce (p. ej. de Android) se conservan.

object CycleDiary {
    /** Temperatura basal con punto decimal («36.45»). Solo se guarda, se enseña y se exporta: no se usa para predecir. */
    internal const val tempKey = "temp"
    /** Flujo cervical (una de [mucusOptions]). */
    internal const val mucusKey = "mucus"
    /** «Sí» si ese día se tomó la pastilla. */
    internal const val pillKey = "pill"
    /** Prueba de embarazo y de ovulación de ese día (una de [testOptions]). */
    internal const val pregTestKey = "pregtest"
    internal const val ovTestKey = "ovtest"
    internal const val POSITIVE = "Positiva"
    internal const val NEGATIVE = "Negativa"

    val testOptions = listOf("Sin anotar", NEGATIVE, POSITIVE, "Dudosa")

    val mucusOptions = listOf("Sin anotar", "Seco", "Pegajoso", "Cremoso", "Acuoso", "Clara de huevo")

    /** Lo que se puede anotar de un día. Los valores que no están en las listas (importados) se conservan tal cual. */
    data class Entry(
        val flow: String = CycleDays.flows.first(),
        val symptoms: List<String> = emptyList(),
        val mood: String = CycleDays.moods.first(),
        val note: String = "",
        val temp: String = "",
        val mucus: String = mucusOptions.first(),
        val sex: Boolean = false,
        val protection: String = CycleDays.protections.first(),
        val pill: Boolean = false,
        val pregTest: String = testOptions.first(),
        val ovTest: String = testOptions.first(),
    )

    /** Admite «36,5» y «36.45»; de 34 a 42 °C. Null si no es una temperatura razonable. */
    fun parseTemp(s: String): Double? {
        val t = s.trim().replace(',', '.').removeSuffix("°C").removeSuffix("°").trim()
        if (t.isEmpty()) return null
        val v = t.toDoubleOrNull() ?: return null
        if (v < 34.0 || v > 42.0) return null
        return (v * 100).roundToInt() / 100.0
    }

    /** «36,45 °C», o vacío si no hay temperatura válida. */
    fun tempText(r: Rec): String = parseTemp(r.x(tempKey))?.let { tempLabel(it) }.orEmpty()

    fun tempLabel(v: Double): String {
        val cents = (v * 100).roundToInt()
        val dec = (cents % 100).toString().padStart(2, '0').trimEnd('0')
        return "${cents / 100}" + (if (dec.isEmpty()) "" else ",$dec") + " °C"
    }

    fun pill(r: Rec): Boolean = r.x(pillKey) == "Sí"

    fun entryOf(r: Rec?): Entry {
        if (r == null) return Entry()
        return Entry(
            flow = r.status.ifBlank { CycleDays.flows.first() },
            symptoms = CycleDays.symptomsOf(r),
            mood = r.x(CycleDays.MOOD).ifBlank { CycleDays.moods.first() },
            note = r.note,
            temp = parseTemp(r.x(tempKey))?.let { tempLabel(it).removeSuffix(" °C") } ?: r.x(tempKey),
            mucus = r.x(mucusKey).ifBlank { mucusOptions.first() },
            sex = CycleDays.sex(r),
            protection = r.x(CycleDays.PROTECTION).ifBlank { CycleDays.protections.first() },
            pill = pill(r),
            pregTest = r.x(pregTestKey).ifBlank { testOptions.first() },
            ovTest = r.x(ovTestKey).ifBlank { testOptions.first() },
        )
    }

    fun isEmpty(e: Entry): Boolean = e.flow == CycleDays.flows.first() && e.symptoms.isEmpty() && e.mood == CycleDays.moods.first() &&
        e.note.isBlank() && e.temp.isBlank() && e.mucus == mucusOptions.first() && !e.sex && !e.pill &&
        e.pregTest == testOptions.first() && e.ovTest == testOptions.first()

    private val ownKeys = setOf(CycleDays.SYMPTOMS, CycleDays.MOOD, CycleDays.SEX, CycleDays.PROTECTION, tempKey, mucusKey, pillKey, pregTestKey, ovTestKey)

    /**
     * El registro «cycleday» del día [date] con lo anotado. Null si no hay nada que guardar y no existía. Si existía, conserva su id,
     * su fecha de creación, su historial y las claves de `extra` que no son de aquí; si se vacía, se guarda vacío (nunca se borra).
     */
    fun apply(existing: Rec?, date: String, e: Entry): Rec? {
        if (existing == null && isEmpty(e)) return null
        val base = existing ?: Rec(id = "", kind = "cycleday", title = "", date = date)
        val extra = base.extra.filterKeys { it !in ownKeys }.toMutableMap()
        val symptoms = e.symptoms.map { it.trim().replace(",", "") }.filter { it.isNotEmpty() }.distinct()
        if (symptoms.isNotEmpty()) extra[CycleDays.SYMPTOMS] = symptoms.joinToString(", ")
        if (e.mood.isNotBlank() && e.mood != CycleDays.moods.first()) extra[CycleDays.MOOD] = e.mood
        if (e.sex) {
            extra[CycleDays.SEX] = "Sí"
            if (e.protection.isNotBlank() && e.protection != CycleDays.protections.first()) extra[CycleDays.PROTECTION] = e.protection
        } else if (base.extra[CycleDays.SEX] == "No") extra[CycleDays.SEX] = "No"
        // Lo que no se entiende como temperatura (p. ej. «36,5º» escrito en la lista de siempre) se conserva tal cual: tocar la
        // pastilla o el flujo de hoy no puede borrarlo (revisión del 11-dic).
        val pt = parseTemp(e.temp)
        if (pt != null) extra[tempKey] = pt.toString() else if (e.temp.isNotBlank()) extra[tempKey] = e.temp.trim()
        if (e.mucus.isNotBlank() && e.mucus != mucusOptions.first()) extra[mucusKey] = e.mucus
        if (e.pill) extra[pillKey] = "Sí"
        if (e.pregTest.isNotBlank() && e.pregTest != testOptions.first()) extra[pregTestKey] = e.pregTest
        if (e.ovTest.isNotBlank() && e.ovTest != testOptions.first()) extra[ovTestKey] = e.ovTest
        return base.copy(kind = "cycleday", date = date, status = e.flow.ifBlank { CycleDays.flows.first() }, note = e.note.trim(), extra = extra)
    }

    /** Resumen corto de lo anotado un día (para la tarjeta «Hoy»): sin relaciones, pruebas ni notas. */
    fun summary(r: Rec?): String {
        if (r == null) return ""
        val parts = mutableListOf<String>()
        if (r.status.isNotBlank() && r.status != CycleDays.flows.first()) parts += r.status
        CycleDays.symptomsOf(r).takeIf { it.isNotEmpty() }?.let { parts += it.joinToString(", ").lowercase() }
        r.x(CycleDays.MOOD).takeIf { it.isNotBlank() && it != CycleDays.moods.first() }?.let { parts += it.lowercase() }
        tempText(r).takeIf { it.isNotEmpty() }?.let { parts += it }
        if (pill(r)) parts += "pastilla tomada"
        return parts.joinToString(" · ")
    }
}
