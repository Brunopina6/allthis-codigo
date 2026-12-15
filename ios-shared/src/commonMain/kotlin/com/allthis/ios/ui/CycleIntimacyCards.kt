package com.allthis.ios.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.CycleDiary
import com.allthis.ios.data.CycleInsight
import com.allthis.ios.data.CycleIntimacy
import com.allthis.ios.data.CycleTestAdvice
import com.allthis.ios.data.Days
import com.allthis.ios.data.Format
import com.allthis.ios.data.Links
import com.allthis.ios.data.Rec
import com.allthis.ios.data.TestAdvice
import com.allthis.ios.data.x
import kotlinx.datetime.LocalDate

@Composable
private fun Line(text: String, tag: String, soft: Boolean = false) = Text(text, style = if (soft) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
    color = if (soft) AllThisColors.InkSoft else AllThisColors.Ink, modifier = Modifier.padding(top = 4.dp).testTag(tag))

@Composable
private fun Head(text: String) = Text(text, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)

/** Con retraso o una prueba anotada sale a la vista; si no, solo dentro de «Íntimo». */
@Composable
internal fun CycleAdviceCard(a: TestAdvice, doctor: String?) {
    AllThisCard(Modifier.fillMaxWidth().testTag("ciclo-orientacion")) {
        Head(a.title)
        Line(a.text, "ciclo-orientacion-texto")
        doctor?.let { Line(it, "ciclo-orientacion-medico") }
        Line(CycleTestAdvice.SOURCE_TEXT, "ciclo-orientacion-fuente", soft = true)
        SubtleButton("Ver la fuente (en inglés)", { Links.open(CycleTestAdvice.sources.first()) }, Modifier.testTag("ciclo-orientacion-abrir"))
    }
}

/** «Íntimo»: plegado siempre al entrar, para que no se vea por encima del hombro. Solo lo registrado; lo estimado va aparte. */
@Composable
internal fun CycleIntimacyCard(recs: List<Rec>, today: LocalDate, insight: CycleInsight?, pregnant: Boolean, method: String, onDay: (String) -> Unit) {
    val history = CycleIntimacy.history(recs, today)
    val tests = CycleTestAdvice.tests(recs, today)
    val ovTests = recs.filter { it.kind == "cycleday" && it.x(CycleDiary.ovTestKey).isNotBlank() }
        .mapNotNull { r -> Days.parse(r.date)?.takeIf { it <= today }?.let { it to r.x(CycleDiary.ovTestKey) } }.sortedByDescending { it.first }
    if (history.isEmpty() && tests.isEmpty() && ovTests.isEmpty() && method.isBlank()) return
    var open by remember { mutableStateOf(false) }
    AllThisCard(Modifier.fillMaxWidth().testTag("ciclo-intimo-tarjeta")) {
        Head("Íntimo")
        if (open) {
            CycleIntimacy.lastText(recs, today)?.let { Line(it, "ciclo-ultima-relacion") }
            CycleIntimacy.countText(recs, today)?.let { Line(it, "ciclo-relaciones-recuento", soft = true) }
            if (method.isNotBlank()) Line("Anticonceptivo: ${method.lowercase()}", "ciclo-metodo-actual")
            tests.firstOrNull()?.let { (d, r) -> Line("Última prueba de embarazo: ${r.lowercase()} · ${Format.date(d.toString())}", "ciclo-ultima-prueba") }
            ovTests.firstOrNull()?.let { (d, r) -> Line("Última prueba de ovulación: ${r.lowercase()} · ${Format.date(d.toString())}", "ciclo-ultima-ovulacion") }
            // Con retraso ya sale en su propia tarjeta.
            if ((insight?.forecast?.lateDays ?: 0) == 0) CycleTestAdvice.of(recs, today, insight, pregnant)?.let { Line("${it.title}. ${it.text}", "ciclo-intimo-orientacion"); Line(CycleTestAdvice.SOURCE_TEXT, "ciclo-intimo-fuente", soft = true) }
            if (history.isNotEmpty()) {
                Line("Historial", "ciclo-historial-relaciones", soft = true)
                history.take(12).forEach { h -> SubtleButton(Format.date(h.date.toString()) + (h.protection?.let { " · ${it.lowercase()}" } ?: ""), { onDay(h.date.toString()) }) }
                if (history.size > 12) Line("Y ${history.size - 12} más en el calendario.", "ciclo-historial-mas", soft = true)
            }
        }
        SubtleButton(if (open) "Ocultar" else "Mostrar", { open = !open }, Modifier.testTag("ciclo-intimo-ver"))
    }
}
