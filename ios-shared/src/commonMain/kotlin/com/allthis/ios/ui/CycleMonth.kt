package com.allthis.ios.ui

import com.allthis.core.designsystem.component.WordText
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.CycleCalendar
import com.allthis.ios.data.Format
import com.allthis.ios.data.Rec
import kotlinx.datetime.LocalDate

// Ciclo menstrual (11-dic): calendario del mes de la pantalla nueva. Reglas anotadas (círculo lleno), previstas (contorno punteado),
// ventana fértil (relleno suave), ovulación (anillo con punto) y hoy (contorno del acento). La CycleCalendarCard antigua no se toca.

/** Mes que se ve en el calendario del ciclo (se recuerda al volver de un día). Solo en memoria. */
private object CycleMonthState {
    val ym = mutableStateOf<Int?>(null)
}

private val weekLetters = listOf("L", "M", "X", "J", "V", "S", "D")

/** [paused]: modo embarazo (sin reglas previstas, ventana fértil ni ovulación). */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun CycleMonth(records: List<Rec>, typicalCycle: Int, typicalPeriod: Int, onDay: (String) -> Unit, paused: Boolean = false,
                        below: @Composable (year: Int, month: Int) -> Unit = { _, _ -> }) {
    val today = Format.today()
    var stored by CycleMonthState.ym
    val current = today.year * 12 + today.month.ordinal
    val ym = stored ?: current
    val year = ym / 12
    val month = ym % 12 + 1
    val cells = CycleCalendar.month(records, year, month, today, typicalCycle, typicalPeriod, forecast = !paused)
    val pal = CycleColors.current
    AllThisCard(Modifier.fillMaxWidth().testTag("ciclo-cal")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton({ stored = ym - 1 }, Modifier.testTag("ciclo-cal-anterior")) { Icon(AllThisIcons.ChevronLeft, "Mes anterior", tint = AllThisColors.Ink) }
            WordText(Format.month(year, month), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink,
                textAlign = TextAlign.Center, modifier = Modifier.weight(1f).testTag("ciclo-cal-mes"))
            IconButton({ stored = ym + 1 }, Modifier.testTag("ciclo-cal-siguiente")) { Icon(AllThisIcons.ChevronRight, "Mes siguiente", tint = AllThisColors.Ink) }
        }
        // El mes elegido se recuerda al volver de un día; si es otro, un toque vuelve al de hoy (revisión del 11-dic).
        if (ym != current) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            SubtleButton("Volver a hoy", { stored = null }, Modifier.testTag("ciclo-cal-hoy"))
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            weekLetters.forEach { Text(it, Modifier.weight(1f), color = AllThisColors.InkMuted, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center) }
        }
        cells.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                for (i in 0 until 7) {
                    val c = week.getOrNull(i)
                    Box(Modifier.weight(1f).heightIn(min = 44.dp), contentAlignment = Alignment.Center) {
                        if (c != null) MonthCell(c, today, pal, onDay)
                    }
                }
            }
        }
        FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            LegendRow("Regla") { Box(Modifier.size(14.dp).clip(CircleShape).background(pal.period)) }
            if (!paused) LegendRow("Prevista") { Box(Modifier.size(14.dp).clip(CircleShape).background(pal.predictedFill).dashedCircle(pal.period)) }
            if (!paused) LegendRow("Fértil") { Box(Modifier.size(14.dp).clip(CircleShape).background(pal.fertileFill)) }
            if (!paused) LegendRow("Ovulación") {
                Box(Modifier.size(14.dp).clip(CircleShape).border(2.dp, pal.ovulation, CircleShape), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(4.dp).clip(CircleShape).background(pal.ovulation))
                }
            }
            LegendRow("Hoy") { Box(Modifier.size(14.dp).clip(CircleShape).border(2.dp, AllThisColors.SageDark, CircleShape)) }
        }
        Hint(if (paused) "Toca un día para anotarlo. Predicción en pausa (modo embarazo)."
            else "Toca un día para anotarlo. Lo previsto, la ventana fértil y la ovulación son ESTIMACIONES: pueden fallar y no sirven como método anticonceptivo.",
            Modifier.padding(top = 8.dp))
    }
    below(year, month)
}

/** Contorno punteado redondo (regla prevista). */
private fun Modifier.dashedCircle(color: Color, width: Float = 1.6f): Modifier = drawBehind {
    val w = width * density
    drawCircle(color, size.minDimension / 2 - w / 2, style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3f * density, 2.5f * density))))
}

@Composable
private fun MonthCell(d: CycleCalendar.Day, today: LocalDate, pal: CyclePalette, onDay: (String) -> Unit) {
    val isToday = d.date == today
    val bg = when {
        d.period -> pal.period
        d.predicted -> pal.predictedFill
        d.fertile -> pal.fertileFill
        else -> Color.Transparent
    }
    val fg = when {
        d.period -> pal.onPeriod
        d.predicted -> pal.predictedText
        d.fertile -> pal.fertileText
        else -> AllThisColors.Ink
    }
    val desc = CycleCalendar.describe(d) + if (isToday) ", hoy" else ""
    // Se toca la casilla entera, no solo el círculo.
    Box(Modifier.fillMaxWidth().heightIn(min = 44.dp).semantics { contentDescription = desc }.testTag("ciclo-cal-dia-${d.date}").pressable { onDay(d.date.toString()) }, contentAlignment = Alignment.Center) {
    Box(
        Modifier.fillMaxWidth().aspectRatio(1f).padding(2.dp).clip(CircleShape).background(bg)
            .then(if (d.predicted && !d.period) Modifier.dashedCircle(pal.period) else Modifier)
            .then(if (d.ovulation) Modifier.border(2.dp, pal.ovulation, CircleShape) else Modifier)
            .then(if (isToday) Modifier.padding(1.dp).border(2.dp, AllThisColors.SageDark, CircleShape) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        WordText(d.date.day.toString(), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal), color = fg)
        if (d.ovulation) Box(Modifier.align(Alignment.TopCenter).padding(top = 4.dp).size(4.dp).clip(CircleShape).background(pal.ovulation))
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            if (d.notes) Box(Modifier.size(4.dp).clip(CircleShape).background(if (d.period) pal.onPeriod else AllThisColors.InkSoft))
            if (d.sex) Box(Modifier.size(4.dp).clip(CircleShape).background(if (d.period) pal.onPeriod else AllThisColors.Lavender))
        }
    }
    }
}
