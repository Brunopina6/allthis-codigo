package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus

// Ciclo menstrual (11-dic): resumen para llevar a la consulta (PDF o texto), hecho en el propio teléfono y compartido con la hoja
// de iOS. No se guarda en Documentos. Solo lleva lo que la persona elige; las relaciones y las notas van apagadas por defecto.

/** Qué lleva el resumen. [months]: 6, 12 o 0 (todo). */
data class CycleExportOptions(
    val months: Int = 6,
    val symptoms: Boolean = true,
    val mood: Boolean = false,
    val temp: Boolean = true,
    val mucus: Boolean = false,
    val pill: Boolean = true,
    val notes: Boolean = false,
    val intimacy: Boolean = false,
)

object CycleReport {
    internal const val footer = "Hecho con AllThis en el propio teléfono. Las fechas previstas son estimaciones; no es un diagnóstico."

    /** [pregnancyLmp]: con el modo embarazo activo no se pone la próxima regla ni el retraso (la predicción está en pausa). */
    fun doc(l: List<Rec>, today: LocalDate, o: CycleExportOptions, typicalCycle: Int = 0, typicalPeriod: Int = 0, pregnancyLmp: String = ""): PdfDoc {
        val recs = CycleInsights.records(l)
        val earliest = recs.mapNotNull { Days.parse(it.date) }.filter { it <= today }.minOrNull() ?: today
        val from = if (o.months <= 0) earliest else maxOf(earliest, today.minus(o.months, DateTimeUnit.MONTH))
        val lines = mutableListOf<PdfLine>()
        lines += PdfLine("Resumen del ciclo menstrual", style = PdfStyle.TITLE)
        lines += PdfLine("Del ${Format.date(from.toString())} al ${Format.date(today.toString())}", style = PdfStyle.NOTE)

        val allRows = CycleStats.rows(recs, today)
        // Solo los ciclos del periodo elegido (revisión del 11-dic: antes el más corto y el más largo salían de todo el historial).
        val rows = allRows.filter { it.start >= from }
        val t = CycleStats.totals(rows)
        lines += PdfLine("Resumen", style = PdfStyle.HEADING)
        lines += PdfLine("Ciclos completos que cuentan", t.cycles.toString())
        t.avgCycle?.let { lines += PdfLine("Ciclo medio", "$it días") }
        t.avgPeriod?.let { lines += PdfLine("Regla media", "$it días") }
        t.shortest?.let { lines += PdfLine("Ciclo más corto", "$it días") }
        t.longest?.let { lines += PdfLine("Ciclo más largo", "$it días") }
        if (t.cycles >= 2) lines += PdfLine("Variación entre ciclos (últimos 6)", "${t.spread} días")
        if (t.irregular) lines += PdfLine("Los ciclos varían más de ${CycleInsights.irregularSpread} días: las fechas previstas son menos fiables.", style = PdfStyle.NOTE)
        if (!CyclePregnancy.active(pregnancyLmp, today)) Cycle.forecast(recs, today, typicalCycle, typicalPeriod)?.let { f ->
            if (f.lateDays > 0) lines += PdfLine("Retraso", "${f.lateDays} día${CycleInsights.plural(f.lateDays)} (se esperaba el ${Format.date(f.expected.toString())})")
            else lines += PdfLine("Próxima regla estimada", Format.date(f.nextStart.toString()))
        }

        if (rows.isNotEmpty()) {
            lines += PdfLine("Ciclos", style = PdfStyle.HEADING)
            rows.forEach { r ->
                val v = listOfNotNull(
                    r.length?.let { "$it días" } ?: "en curso",
                    r.periodDays?.let { "regla $it día${CycleInsights.plural(it)}" },
                    if (r.length != null && !r.counts) "no cuenta en la media" else null,
                ).joinToString(" · ")
                lines += PdfLine(Format.date(r.start.toString()), v)
                if (o.notes && r.note.isNotBlank()) lines += PdfLine("Nota: ${r.note}", style = PdfStyle.NOTE)
            }
        }

        val days = recs.filter { it.kind == "cycleday" }.filter { r -> Days.parse(r.date)?.let { it >= from && it <= today } == true }.sortedBy { it.date }
        val dayLines = days.mapNotNull { r ->
            val parts = mutableListOf<String>()
            if (r.status.isNotBlank() && r.status != CycleDays.flows.first()) parts += r.status
            if (o.symptoms) CycleDays.symptomsOf(r).takeIf { it.isNotEmpty() }?.let { parts += it.joinToString(", ").lowercase() }
            if (o.mood) r.x(CycleDays.MOOD).takeIf { it.isNotBlank() && it != CycleDays.moods.first() }?.let { parts += "ánimo: ${it.lowercase()}" }
            if (o.temp) CycleDiary.tempText(r).takeIf { it.isNotEmpty() }?.let { parts += it }
            if (o.mucus) r.x(CycleDiary.mucusKey).takeIf { it.isNotBlank() && it != CycleDiary.mucusOptions.first() }?.let { parts += "flujo cervical: ${it.lowercase()}" }
            if (o.pill && CycleDiary.pill(r)) parts += "pastilla"
            if (o.intimacy) {
                CycleDays.sexText(r).takeIf { it.isNotEmpty() }?.let { parts += it }
                r.x(CycleDiary.pregTestKey).takeIf { it.isNotBlank() }?.let { parts += "prueba de embarazo: ${it.lowercase()}" }
                r.x(CycleDiary.ovTestKey).takeIf { it.isNotBlank() }?.let { parts += "prueba de ovulación: ${it.lowercase()}" }
            }
            val note = if (o.notes) r.note.trim() else ""
            if (parts.isEmpty() && note.isEmpty()) null
            else listOfNotNull(PdfLine(Format.date(r.date!!), parts.joinToString(" · ")), note.takeIf { it.isNotEmpty() }?.let { PdfLine("Nota: $it", style = PdfStyle.NOTE) })
        }.flatten()
        if (dayLines.isNotEmpty()) {
            lines += PdfLine("Días anotados", style = PdfStyle.HEADING)
            lines += dayLines
        }
        lines += PdfLine(footer, style = PdfStyle.NOTE)
        return PdfDoc("Resumen del ciclo menstrual", lines)
    }

    /** El mismo resumen como texto (una línea por renglón). */
    fun text(doc: PdfDoc): String = doc.lines.joinToString("\n") { l -> if (l.value.isBlank()) l.text else "${l.text}: ${l.value}" }

    /** Sin nombre ni otros datos personales. */
    fun fileName(today: LocalDate, ext: String): String = "ciclo-$today.$ext"
}
