package com.allthis.ios.data

/**
 * Números escritos a mano en un formulario: null si se pueden guardar (vacío = sin dato) y, si no, qué escribir. Mientras haya un
 * problema no se guarda: así lo que no se entiende nunca borra el dato que ya estaba.
 */
object NumInput {
    fun number(text: String): String? = problem(text, GarageNum.parse(text) != null, "Escribe solo el número, por ejemplo 6,5.")

    /** «6,5» y «6.5» son seis y medio; «1.200», mil doscientos. Null si no se entiende. */
    fun decimal(text: String): Double? {
        val t = text.trim()
        if (t.none { it.isDigit() } || t.removePrefix("-").any { !it.isDigit() && it != ',' && it != '.' }) return null
        val dots = t.count { it == '.' }
        val normalized = when {
            ',' in t && dots > 0 -> if (t.lastIndexOf(',') > t.lastIndexOf('.')) t.replace(".", "").replace(',', '.') else t.replace(",", "")
            ',' in t -> t.replace(',', '.')
            // Un punto con tres cifras detrás separa los miles, salvo en «0.125».
            dots > 1 || (dots == 1 && t.substringAfter('.').length == 3 && t.substringBefore('.').removePrefix("-").trimStart('0').isNotEmpty()) -> t.replace(".", "")
            else -> t
        }
        return normalized.toDoubleOrNull()
    }

    fun hours(text: String): String? = problem(text, (text.trim().replace(',', '.').toDoubleOrNull() ?: -1.0) >= 0.0, "Escribe solo las horas, por ejemplo 37,5.")

    /** Meses del 1 al 12 separados por comas o espacios. */
    fun months(text: String): String? = problem(text, text.split(',', ' ', ';').filter { it.isNotBlank() }.all { it.trim().toIntOrNull() in 1..12 },
        "Escribe los meses con números, por ejemplo 6, 12.")

    /** «0» vale: es lo mismo que no poner importe. */
    fun money(text: String): String? = problem(text, Format.parseMoney(text) != null || isZero(text), "Escribe un importe, por ejemplo 12,50.")

    fun whole(text: String): String? = problem(text, (text.trim().toIntOrNull() ?: -1) >= 0, "Escribe un número entero, por ejemplo 30.")

    private fun isZero(text: String) = text.replace("€", "").trim().let { t -> '0' in t && t.all { it == '0' || it == ',' || it == '.' } }

    private fun problem(text: String, ok: Boolean, message: String) = if (text.isBlank() || ok) null else message
}
