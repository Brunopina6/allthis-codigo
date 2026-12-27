package com.allthis.ios.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.component.softShadow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.ThemeState
import com.allthis.ios.OverrideBack
import com.allthis.ios.Screen
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.CycleActions
import com.allthis.ios.data.CycleConfidence
import com.allthis.ios.data.CycleDays
import com.allthis.ios.data.CycleDiary
import com.allthis.ios.data.CycleInsight
import com.allthis.ios.data.CycleInsights
import com.allthis.ios.data.CyclePregnancy
import com.allthis.ios.data.CycleRing
import com.allthis.ios.data.CycleStats
import com.allthis.ios.data.Days
import com.allthis.ios.data.Format
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.PeriodButton
import com.allthis.ios.data.Rec
import com.allthis.ios.data.Store
import com.allthis.ios.data.hideCycleLockTip
import com.allthis.ios.data.saveCycleDay
import com.allthis.ios.data.setCycleTypical
import com.allthis.ios.data.setNodeLocked
import com.allthis.ios.data.skipCycleSetup
import com.allthis.ios.data.startPeriod
import com.allthis.ios.data.finishPeriod
import com.allthis.ios.data.togglePillToday
import com.allthis.ios.data.undoCycleChange
import kotlinx.coroutines.delay
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

// ---------- Ciclo menstrual: pantalla nueva (11-dic) ----------
// Diseño propio: anillo del ciclo, botón grande «Ha empezado / Ha terminado», registro rápido de hoy, predicción con su confianza,
// calendario e historial con gráfico. Lee y guarda los mismos registros de siempre («period» y «cycleday»); la lista anterior sigue
// a un toque («Registros antiguos»). Todo es una estimación y se dice siempre.

internal const val cycleNode = "health.cycle"

/** Pestaña que se está viendo («Hoy», «Calendario», «Historial»), para volver a ella desde un día. Solo en memoria. */
private object CycleTab {
    val state = mutableStateOf(0)
}

private val monthsShort = listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")

/** «14 ene». */
internal fun cycleShort(d: LocalDate): String = "${d.day} ${monthsShort[d.month.ordinal]}"

internal val flowShort = listOf("Nada", "Manchado", "Ligero", "Medio", "Abundante")

@Composable
internal fun CycleScreen(data: AppData, store: Store, go: (Screen) -> Unit, onBack: () -> Unit) {
    val today = Format.today()
    val recs = CycleInsights.records(data.records)
    var tab by CycleTab.state
    val setup = recs.isEmpty() && !data.cycleSetupSkipped
    // Paso del asistente aquí arriba: la flecha de la barra y el gesto de volver retroceden igual (revisión del 11-dic).
    var setupStep by rememberField(0)
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Ciclo", { if (setup && setupStep > 0) setupStep-- else onBack() }, icon = AllThisIcons.Cycle) {
            IconButton({ go(Screen.CycleSettings) }, Modifier.testTag("ciclo-ajustes")) { Icon(AllThisIcons.Bell, "Avisos y ajustes", tint = AllThisColors.SageDark) }
        }
        if (setup) CycleSetup(store, today, setupStep) { setupStep = it }
        else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CycleTabs(tab) { tab = it }
            when (tab) {
                0 -> TodayTab(data, store, recs, today, go)
                1 -> CalendarTab(data, recs, go)
                else -> HistoryTab(recs, today, go)
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

/** Control segmentado de las tres pestañas. */
@Composable
private fun CycleTabs(selected: Int, onSelect: (Int) -> Unit) {
    val names = listOf("Hoy" to "hoy", "Calendario" to "calendario", "Historial" to "historial")
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(AllThisColors.SurfaceSubtle).padding(4.dp)) {
        names.forEachIndexed { i, (name, tag) ->
            val on = i == selected
            Box(
                Modifier.weight(1f).height(38.dp)
                    .then(if (on) Modifier.softShadow(4.dp, RoundedCornerShape(18.dp)).clip(RoundedCornerShape(18.dp)).background(AllThisColors.Surface) else Modifier.clip(RoundedCornerShape(18.dp)))
                    .pressable { onSelect(i) }.testTag("ciclo-pestana-$tag").semantics { contentDescription = "Pestaña $name" + if (on) ", seleccionada" else "" },
                contentAlignment = Alignment.Center,
            ) {
                Text(name, style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal),
                    color = if (on) AllThisColors.Ink else AllThisColors.InkSoft)
            }
        }
    }
}

// ---------------- Asistente de primer uso ----------------

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun CycleSetup(store: Store, today: LocalDate, step: Int, setStep: (Int) -> Unit) {
    // Sin día elegido de entrada: pulsar «Siguiente» sin leer no apunta una regla que no se ha dado (revisión del 11-dic).
    var last by rememberField<String?>(null)
    var cycle by rememberField<Int?>(28)
    var period by rememberField<Int?>(5)
    OverrideBack(enabled = step > 0) { setStep(step - 1) }
    val pal = CycleColors.current
    fun finish() {
        store.setCycleTypical(cycle ?: 0, period ?: 0)
        Days.parse(last)?.takeIf { it <= today }?.let { d ->
            // Si con la duración que ha dicho la regla ya habría terminado, se guarda con ella (si no, seguiría «en curso»).
            val p = period
            store.startPeriod(d, if (p != null && d.plus(p - 1, DateTimeUnit.DAY) < today) p else null)
        }
        store.skipCycleSetup()
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp).testTag("ciclo-asistente"), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        AllThisCard(Modifier.fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
            Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(pal.period.copy(alpha = if (ThemeState.current.isDark) 0.22f else 0.12f), Color.Transparent)))
                .padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(64.dp).clip(CircleShape).background(pal.period.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                    Icon(AllThisIcons.Cycle, null, tint = pal.period, modifier = Modifier.size(34.dp))
                }
                Text("Tu ciclo, a tu ritmo", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
                Text("Tres preguntas para empezar. Todo se queda en este iPhone y en tus copias cifradas.", style = MaterialTheme.typography.bodyMedium,
                    color = AllThisColors.InkSoft, textAlign = TextAlign.Center)
                SetupProgress(step + 1, 3, pal.period)
            }
        }
        when (step) {
            0 -> AllThisCard(Modifier.fillMaxWidth()) {
                Text("¿Cuándo empezó tu última regla?", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
                Spacer(Modifier.height(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to "Hoy" to "hoy", 1 to "Ayer" to "ayer", 3 to "Hace 3 días" to "3", 7 to "Hace una semana" to "7").forEach { (p, tag) ->
                        val (n, label) = p
                        val iso = today.plus(-n, DateTimeUnit.DAY).toString()
                        SoftChip(label, last == iso, Modifier.testTag("ciclo-asistente-$tag")) { last = iso }
                    }
                }
                Spacer(Modifier.height(10.dp))
                DateField("Otro día", last, { last = it })
                val bad = Days.parse(last)?.let { it > today } == true
                if (bad) Text("Elige un día de hoy hacia atrás.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger)
                Spacer(Modifier.height(8.dp))
                PrimaryButton("Siguiente", { setStep(1) }, Modifier.fillMaxWidth().testTag("ciclo-asistente-siguiente"), enabled = last != null && !bad)
                SubtleButton("No lo recuerdo", { last = null; setStep(1) }, Modifier.testTag("ciclo-asistente-no-recuerdo"))
            }
            1 -> AllThisCard(Modifier.fillMaxWidth()) {
                Text("¿Cuánto suele durar tu ciclo?", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
                Hint("Del primer día de una regla al primer día de la siguiente. Suele estar entre 21 y 35 días.")
                Stepper(cycle ?: 28, 21..45, "ciclo-asistente-ciclo") { cycle = it }
                PrimaryButton("Siguiente", { setStep(2) }, Modifier.fillMaxWidth().testTag("ciclo-asistente-siguiente-2"))
                SubtleButton("No lo sé (28 días hasta tener tus datos)", { cycle = null; setStep(2) }, Modifier.testTag("ciclo-asistente-no-se-ciclo"))
            }
            else -> AllThisCard(Modifier.fillMaxWidth()) {
                Text("¿Cuántos días suele durar la regla?", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
                Stepper(period ?: 5, 2..10, "ciclo-asistente-regla") { period = it }
                PrimaryButton("Empezar", { finish() }, Modifier.fillMaxWidth().testTag("ciclo-asistente-empezar"))
                SubtleButton("No lo sé (5 días hasta tener tus datos)", { period = null; finish() }, Modifier.testTag("ciclo-asistente-no-se-regla"))
            }
        }
        SubtleButton("Ahora no", { store.skipCycleSetup() }, Modifier.testTag("ciclo-asistente-saltar"), color = AllThisColors.InkSoft)
        Hint(CycleInsights.disclaimer)
    }
}

/** «Paso 1 de 3» con su barra. VoiceOver lo lee una vez, como un solo avance. */
@Composable
private fun SetupProgress(step: Int, of: Int, color: Color) {
    Column(Modifier.fillMaxWidth().testTag("ciclo-asistente-progreso").clearAndSetSemantics {
        contentDescription = "Paso $step de $of"
        progressBarRangeInfo = androidx.compose.ui.semantics.ProgressBarRangeInfo(step.toFloat(), 0f..of.toFloat())
    }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Paso $step de $of", style = MaterialTheme.typography.labelLarge, color = AllThisColors.Ink)
        Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(AllThisColors.Outline)) {
            Box(Modifier.fillMaxWidth(step.toFloat() / of).height(8.dp).clip(CircleShape).background(color))
        }
    }
}

/** − valor + con su intervalo. */
@Composable
internal fun Stepper(value: Int, range: IntRange, tag: String, unit: String = "días", onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        RoundButton("−", "Menos", value > range.first, Modifier.testTag("$tag-menos")) { onChange((value - 1).coerceIn(range)) }
        Column(Modifier.width(120.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value.toString(), style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink, modifier = Modifier.testTag("$tag-valor"))
            Text(unit, style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkSoft)
        }
        RoundButton("+", "Más", value < range.last, Modifier.testTag("$tag-mas")) { onChange((value + 1).coerceIn(range)) }
    }
}

@Composable
private fun RoundButton(text: String, desc: String, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier.size(48.dp).clip(CircleShape).background(if (enabled) AllThisColors.SageContainer else AllThisColors.SurfaceSubtle)
        .pressable(enabled, onClick = onClick).semantics { contentDescription = desc }, contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.headlineSmall, color = if (enabled) AllThisColors.SageDeep else AllThisColors.InkMuted)
    }
}

/** Chip de una opción (o de varias) con el acento del tema. */
@Composable
internal fun SoftChip(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(50)).background(if (selected) AllThisColors.SageContainer else AllThisColors.Surface)
            .border(1.dp, if (selected) AllThisColors.Sage else AllThisColors.Outline, RoundedCornerShape(50))
            .pressable(onClick = onClick).semantics { contentDescription = text + if (selected) ", elegido" else "" }
            .heightIn(min = 40.dp).padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) { com.allthis.core.designsystem.component.WordText((if (selected) "✓ " else "") + text, style = MaterialTheme.typography.labelLarge, color = if (selected) AllThisColors.SageDeep else AllThisColors.InkSoft) }
}

/** Fila con interruptor que se activa tocando toda la fila. */
@Composable
internal fun CycleSwitch(title: String, checked: Boolean, onChange: (Boolean) -> Unit, tag: String, subtitle: String? = null, enabled: Boolean = true) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).testTag(tag)
            .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = if (enabled) AllThisColors.Ink else AllThisColors.InkMuted)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked, null, enabled = enabled,
            colors = SwitchDefaults.colors(checkedTrackColor = AllThisColors.Sage, checkedThumbColor = AllThisColors.OnAccent, uncheckedBorderColor = AllThisColors.OutlineStrong))
    }
}

// ---------------- Pestaña «Hoy» ----------------

@Composable
private fun TodayTab(data: AppData, store: Store, recs: List<Rec>, today: LocalDate, go: (Screen) -> Unit) {
    val pal = CycleColors.current
    val insight = CycleInsights.of(recs, today, data.cycleTypical, data.cyclePeriodTypical)
    val pregnancy = CyclePregnancy.of(data.cyclePregnancyLmp, today)
    LockTip(data, store, recs.isNotEmpty())
    if (pregnancy != null) {
        AllThisCard(Modifier.fillMaxWidth().testTag("ciclo-embarazo-anillo"), contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
            Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(AllThisColors.Lavender.copy(alpha = 0.18f), Color.Transparent))).padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                PregnancyRing(pregnancy, pal, data.animationsOn)
                Hint("Modo embarazo: la predicción y los avisos de la regla están en pausa. Se quita en Avisos y ajustes. Las semanas y la fecha probable son una estimación desde la última regla.",
                    Modifier.padding(top = 8.dp))
            }
        }
    } else {
        if (insight != null) RingCard(insight, recs, pal, data.animationsOn)
        else AllThisCard(Modifier.fillMaxWidth().testTag("ciclo-sin-reglas")) {
            Text("Aún no hay ninguna regla apuntada", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
            Hint("Pulsa «Ha empezado el periodo» el primer día de tu próxima regla (o «Empezó otro día…» si ya pasó) y aquí verás tu ciclo.")
        }
        PeriodButtons(store, recs, today, pal, data.cyclePeriodTypical)
    }
    TodayCard(data, store, recs, today, go, pal)
    if (pregnancy == null && insight != null && (insight.forecast.lateDays > 0)) com.allthis.ios.data.CycleTestAdvice.of(recs, today, insight, false)
        ?.let { CycleAdviceCard(it, com.allthis.ios.data.CycleTestAdvice.doctor(insight)) }
    if (pregnancy == null && insight != null) PredictionCard(insight, data, pal)
    CycleIntimacyCard(recs, today, insight, pregnancy != null, data.cycleMethod) { go(Screen.CycleDay(it)) }
    Row(Modifier.fillMaxWidth().testTag("ciclo-aviso-legal"), verticalAlignment = Alignment.Top) {
        Icon(AllThisIcons.Info, null, tint = AllThisColors.InkMuted, modifier = Modifier.size(16.dp).padding(top = 2.dp))
        Spacer(Modifier.width(6.dp))
        Text(CycleInsights.disclaimer, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
    }
}

@Composable
private fun LockTip(data: AppData, store: Store, hasData: Boolean) {
    if (!hasData || cycleNode in data.lockedNodes || data.cycleLockTipHidden) return
    val kind = Biometrics.kind()
    AllThisCard(Modifier.fillMaxWidth().testTag("ciclo-proteger")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).clip(CircleShape).background(AllThisColors.SageContainer), contentAlignment = Alignment.Center) {
                Icon(AllThisIcons.Lock, null, tint = AllThisColors.SageDeep, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(10.dp))
            Text("Protege esta sección", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink, modifier = Modifier.weight(1f))
        }
        if (kind != null) {
            Hint("Pedirá $kind al abrir el ciclo. Mientras, no sale en el buscador, el Inicio ni los resúmenes, y sus avisos no dicen de qué son.", Modifier.padding(top = 6.dp))
            CycleSwitch("Pedir $kind al abrir", false, { on ->
                // Se queda abierta ahora (ya estás dentro); la próxima vez pedirá Face ID.
                if (on) { NodeLock.unlock(cycleNode); store.setNodeLocked(cycleNode, true) }
            }, "ciclo-proteger-on")
        } else Hint("Pon un código en el iPhone (Ajustes › Face ID y código) para poder protegerla.", Modifier.padding(top = 6.dp).testTag("ciclo-proteger-codigo"))
        SubtleButton("Ahora no", { store.hideCycleLockTip() }, Modifier.testTag("ciclo-proteger-no"), color = AllThisColors.InkSoft)
    }
}

@Composable
private fun RingCard(i: CycleInsight, recs: List<Rec>, pal: CyclePalette, animate: Boolean) {
    val dark = ThemeState.current.isDark
    val f = i.forecast
    AllThisCard(Modifier.fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
        Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(pal.period.copy(alpha = if (dark) 0.18f else 0.10f), Color.Transparent)))
            .padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            CycleRingCanvas(i, CycleRing.arcs(i, recs), pal, animate, Modifier.testTag("ciclo-anillo"))
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (f.lateDays > 0) {
                    MiniStat("Se esperaba", cycleShort(f.expected), null, AllThisColors.Danger, Modifier.weight(1f))
                    MiniStat("Retraso", "${f.lateDays} día${CycleInsights.plural(f.lateDays)}", null, AllThisColors.Danger, Modifier.weight(1f))
                } else {
                    // Con el mes si el margen cruza de mes («29 nov–3 dic»), si no solo los días («20–22»).
                    val range = when {
                        i.rangeStart == i.rangeEnd -> null
                        i.rangeStart.month != i.rangeEnd.month -> "${cycleShort(i.rangeStart)}–${cycleShort(i.rangeEnd)}"
                        else -> "${i.rangeStart.day}–${i.rangeEnd.day}"
                    }
                    MiniStat("Próximo periodo", cycleShort(f.nextStart), range?.let { "($it)" }, pal.period, Modifier.weight(1f))
                    MiniStat("Ventana fértil", "${cycleShort(f.fertileStart)} – ${cycleShort(f.fertileEnd)}", "estimada", pal.fertile, Modifier.weight(1.25f))
                    MiniStat("Ovulación", cycleShort(i.ovulation), "estimada", pal.ovulation, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun MiniStat(label: String, value: String, sub: String?, dot: Color, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(AllThisColors.SurfaceSubtle).padding(horizontal = 10.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
            Spacer(Modifier.width(5.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkSoft, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Text(value, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink, modifier = Modifier.padding(top = 4.dp))
        if (sub != null) Text(sub, style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkMuted)
    }
}

@Composable
private fun PeriodButtons(store: Store, recs: List<Rec>, today: LocalDate, pal: CyclePalette, typicalPeriod: Int) {
    val state = CycleActions.state(recs, today, typicalPeriod)
    // No se guarda: con la pantalla tapada se puede cambiar esa ficha en otro sitio, y deshacer la pisaría.
    var undo by remember { mutableStateOf<Pair<String, Rec?>?>(null) }
    var other by rememberField(false)
    var otherDate by rememberField<String?>(today.plus(-1, DateTimeUnit.DAY).toString())
    var msg by rememberField<String?>(null)
    LaunchedEffect(undo) { if (undo != null) { delay(10_000); undo = null } }
    val label = when (state) {
        PeriodButton.Start -> "Ha empezado el periodo"
        is PeriodButton.Finish -> "Ha terminado el periodo · día ${state.day}"
    }
    Box(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).softShadow(8.dp, RoundedCornerShape(28.dp)).clip(RoundedCornerShape(28.dp))
            .background(Brush.horizontalGradient(listOf(pal.period, pal.period.copy(alpha = 0.86f))))
            .pressable {
                msg = null
                // Si ya había un inicio hoy (p. ej. «Ha empezado» y «Ha terminado» el mismo día), se dice en vez de no hacer nada.
                if (state == PeriodButton.Start) store.startPeriod(today)?.let { undo = it to null } ?: run { msg = "Ya había un inicio de regla hoy." }
                else {
                    val before = CycleActions.finish(recs, today, typicalPeriod)?.takeIf { it.id.isNotBlank() }?.let { f -> recs.firstOrNull { it.id == f.id } }
                    store.finishPeriod(today)?.let { undo = it to before }
                }
            }
            .testTag(if (state == PeriodButton.Start) "ciclo-empezo" else "ciclo-termino")
            .semantics { contentDescription = label }
            .padding(horizontal = 20.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FlowDrops(if (state == PeriodButton.Start) 2 else 0, pal.onPeriod, iconSize = 24.dp)
            Spacer(Modifier.width(8.dp))
            Text(label, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = pal.onPeriod, textAlign = TextAlign.Center)
        }
    }
    undo?.let { (id, before) ->
        Row(Modifier.fillMaxWidth().testTag("ciclo-apuntado"), verticalAlignment = Alignment.CenterVertically) {
            Icon(AllThisIcons.Check, null, tint = AllThisColors.SageDark, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Apuntado", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
            SubtleButton("Deshacer", { store.undoCycleChange(id, before); undo = null }, Modifier.testTag("ciclo-deshacer"))
        }
    }
    if (state == PeriodButton.Start) {
        SubtleButton(if (other) "Cerrar" else "Empezó otro día…", { other = !other }, Modifier.testTag("ciclo-empezo-otro"))
        if (other) AllThisCard(Modifier.fillMaxWidth()) {
            DateField("Primer día de la regla", otherDate, { otherDate = it })
            val bad = Days.parse(otherDate)?.let { it > today } != false
            if (otherDate != null && bad) Text("Elige un día de hoy hacia atrás.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger)
            Spacer(Modifier.height(8.dp))
            PrimaryButton("Apuntar", {
                val d = Days.parse(otherDate) ?: return@PrimaryButton
                val id = store.startPeriod(d)
                if (id == null) msg = "Ya había un inicio de regla ese día." else { undo = id to null; other = false }
            }, Modifier.fillMaxWidth().testTag("ciclo-empezo-otro-guardar"), enabled = !bad)
        }
    }
    msg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger) }
}

@Composable
private fun TodayCard(data: AppData, store: Store, recs: List<Rec>, today: LocalDate, go: (Screen) -> Unit, pal: CyclePalette) {
    val dayRec = recs.firstOrNull { it.kind == "cycleday" && it.date == today.toString() }
    val entry = CycleDiary.entryOf(dayRec)
    AllThisCard(Modifier.fillMaxWidth().testTag("ciclo-hoy")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Hoy", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
            Spacer(Modifier.weight(1f))
            Text(Format.longDate(today), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        }
        Spacer(Modifier.height(10.dp))
        FlowPicker(entry.flow, pal, "ciclo-hoy-flujo") { f -> store.saveCycleDay(today.toString(), entry.copy(flow = if (f == entry.flow) CycleDays.flows.first() else f)) }
        Spacer(Modifier.height(8.dp))
        val summary = CycleDiary.summary(dayRec)
        Text(summary.ifBlank { "Nada anotado todavía." }, style = MaterialTheme.typography.bodySmall, color = if (summary.isBlank()) AllThisColors.InkMuted else AllThisColors.Ink,
            modifier = Modifier.testTag("ciclo-hoy-resumen"))
        if (data.cyclePill) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .toggleable(entry.pill, role = Role.Checkbox) { store.togglePillToday(today) }.testTag("ciclo-pastilla-hoy").padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Checkbox(entry.pill, null, colors = CheckboxDefaults.colors(checkedColor = AllThisColors.Sage, checkmarkColor = AllThisColors.OnAccent))
            Text("Pastilla de hoy", style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink)
        }
        SubtleButton("Anotar síntomas y más ›", { go(Screen.CycleDay(today.toString())) }, Modifier.testTag("ciclo-anotar"))
    }
}

/** Las cinco opciones de flujo con sus gotas. [tag]-0 … [tag]-4. */
@Composable
internal fun FlowPicker(selected: String, pal: CyclePalette, tag: String, onPick: (String) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        CycleDays.flows.forEachIndexed { i, f ->
            val on = f == selected
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                    .background(if (on) (if (i == 0) AllThisColors.SageContainer else pal.predictedFill) else AllThisColors.SurfaceSubtle)
                    .then(if (on) Modifier.border(1.5.dp, if (i == 0) AllThisColors.Sage else pal.period, RoundedCornerShape(16.dp)) else Modifier)
                    .pressable { onPick(f) }.testTag("$tag-$i")
                    .semantics { contentDescription = "Flujo: $f" + if (on) ", elegido" else "" }
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                FlowDrops(i, if (i == 0) AllThisColors.InkSoft else pal.period)
                Text(flowShort[i], style = MaterialTheme.typography.labelSmall, color = if (on) AllThisColors.Ink else AllThisColors.InkSoft, maxLines = 1)
            }
        }
    }
}

@Composable
private fun PredictionCard(i: CycleInsight, data: AppData, pal: CyclePalette) {
    val usedTypical = !i.forecast.fromHistory && data.cycleTypical in 15..60
    val (bg, fg) = when (i.confidence) {
        CycleConfidence.Alta -> pal.fertileFill to pal.fertileText
        CycleConfidence.Media -> AllThisColors.YellowContainer to AllThisColors.Ink
        CycleConfidence.Baja -> AllThisColors.SurfaceSubtle to AllThisColors.InkSoft
    }
    AllThisCard(Modifier.fillMaxWidth().testTag("ciclo-prediccion")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Predicción", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink, modifier = Modifier.weight(1f))
            Pill(CycleInsights.confidenceText(i, usedTypical), Modifier.testTag("ciclo-confianza"), container = bg, content = fg)
        }
        Spacer(Modifier.height(6.dp))
        Text("Ciclo medio de ${i.forecast.cycleLength} días · regla de unos ${i.forecast.periodLength} días", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink)
        if (i.forecast.lateDays == 0 && i.rangeStart != i.rangeEnd)
            Hint("La próxima regla podría llegar entre el ${cycleShort(i.rangeStart)} y el ${cycleShort(i.rangeEnd)}.")
        if (i.forecast.lateDays == 0) com.allthis.ios.data.CycleIrregular.of(i)?.let {
            Text(com.allthis.ios.data.CycleIrregular.text(it), style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.padding(top = 8.dp).testTag("ciclo-margen-irregular"))
        }
        CycleInsights.irregularText(i)?.let {
            Box(Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(14.dp)).background(AllThisColors.YellowContainer).padding(12.dp).testTag("ciclo-irregular")) {
                Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink)
            }
        }
    }
}

// ---------------- Pestaña «Calendario» ----------------

@Composable
private fun CalendarTab(data: AppData, recs: List<Rec>, go: (Screen) -> Unit) {
    // En el modo embarazo, sin previsión: la pestaña «Hoy» y Ajustes dicen que está en pausa (revisión del 11-dic).
    val paused = CyclePregnancy.active(data.cyclePregnancyLmp, Format.today())
    CycleMonth(recs, data.cycleTypical, data.cyclePeriodTypical, onDay = { go(Screen.CycleDay(it)) }, paused = paused) { y, m ->
        val prefix = "$y-${m.toString().padStart(2, '0')}-"
        // Solo las fechas válidas (un «cycleday» importado con «2026-12-05T10:00» no puede cerrar la app).
        val days = recs.filter { it.kind == "cycleday" && (it.date ?: "").startsWith(prefix) }.mapNotNull { r -> Days.parse(r.date)?.let { r to it } }.sortedBy { it.second }
        AllThisCard(Modifier.fillMaxWidth().testTag("ciclo-cal-lista")) {
            Text("Días anotados en ${Format.month(y, m).substringBefore(' ').lowercase()}", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
            if (days.isEmpty()) Hint("Ninguno todavía.")
            days.forEach { (r, date) ->
                val text = CycleDiary.summary(r).ifBlank { if (r.note.isNotBlank() || CycleDays.sex(r)) "Con anotaciones" else "Sin datos" }
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).pressable { go(Screen.CycleDay(date.toString())) }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(cycleShort(date), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink, modifier = Modifier.width(64.dp))
                    Text(text, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.weight(1f))
                    Icon(AllThisIcons.ChevronRight, null, tint = AllThisColors.InkMuted, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

// ---------------- Pestaña «Historial» ----------------

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun HistoryTab(recs: List<Rec>, today: LocalDate, go: (Screen) -> Unit) {
    val pal = CycleColors.current
    val rows = CycleStats.rows(recs, today)
    val t = CycleStats.totals(rows)
    if (rows.isEmpty()) EmptyState(AllThisIcons.Stats, "Sin historial todavía", "Cuando apuntes tus reglas, aquí verás cuánto duran tus ciclos y cómo cambian.")
    else {
        FlowRow(Modifier.fillMaxWidth().testTag("ciclo-media"), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), maxItemsInEachRow = 3) {
            fun d(v: Int?) = v?.let { "$it días" } ?: "—"
            StatTile("Ciclo medio", d(t.avgCycle), pal.period, Modifier.weight(1f))
            StatTile("Regla media", d(t.avgPeriod), pal.period, Modifier.weight(1f))
            StatTile("Variación", if (t.cycles >= 2) "${t.spread} días" else "—", if (t.irregular) AllThisColors.Danger else pal.fertile, Modifier.weight(1f))
            StatTile("Más corto", d(t.shortest), pal.fertile, Modifier.weight(1f))
            StatTile("Más largo", d(t.longest), pal.ovulation, Modifier.weight(1f))
            StatTile("Ciclos", t.cycles.toString(), AllThisColors.SageDark, Modifier.weight(1f))
        }
        val bars = CycleStats.bars(rows)
        AllThisCard(Modifier.fillMaxWidth().testTag("ciclo-grafico")) {
            Text("Duración de tus ciclos", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
            if (bars.isEmpty()) Hint("El gráfico aparece al completar tu primer ciclo.")
            else CycleBars(bars, t.avgCycle, pal)
        }
        AllThisCard(Modifier.fillMaxWidth().testTag("ciclo-lista-ciclos")) {
            Text("Tus ciclos", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
            rows.take(24).forEach { r ->
                val faded = r.length != null && !r.counts
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(if (faded) AllThisColors.Outline else pal.period))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(CycleStats.rowText(r, today), style = MaterialTheme.typography.bodyMedium, color = if (faded) AllThisColors.InkMuted else AllThisColors.Ink)
                        if (r.note.isNotBlank()) Text(r.note, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, maxLines = 2)
                    }
                }
            }
            if (rows.size > 24) Hint("Y ${rows.size - 24} más en «Registros antiguos».")
        }
        val top = CycleStats.topSymptoms(recs, today)
        if (top.isNotEmpty()) AllThisCard(Modifier.fillMaxWidth().testTag("ciclo-sintomas-frecuentes")) {
            Text("Síntomas más frecuentes (90 días)", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                top.forEach { (s, n) -> Pill("$s · $n", container = pal.predictedFill, content = pal.predictedText) }
            }
        }
    }
    // Sin nada anotado no hay resumen que compartir.
    PrimaryButton("Exportar para el ginecólogo", { go(Screen.CycleExport) }, Modifier.fillMaxWidth().testTag("ciclo-exportar"), enabled = recs.isNotEmpty(), icon = AllThisIcons.Share)
    SubtleButton("Registros antiguos ›", { go(Screen.Records(cycleNode, 0)) }, Modifier.testTag("ciclo-registros-antiguos"))
}

@Composable
private fun StatTile(label: String, value: String, accent: Color, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(18.dp)).background(AllThisColors.Surface).border(1.dp, AllThisColors.Outline.copy(alpha = 0.6f), RoundedCornerShape(18.dp))
        .padding(12.dp)) {
        Box(Modifier.size(width = 18.dp, height = 4.dp).clip(RoundedCornerShape(2.dp)).background(accent))
        Text(value, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink, modifier = Modifier.padding(top = 8.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkSoft, maxLines = 1)
    }
}

/** Barras de la duración de cada ciclo, con la media punteada; las que no cuentan, más claras. */
@Composable
private fun CycleBars(bars: List<Pair<String, Int>>, avg: Int?, pal: CyclePalette) {
    val measurer = rememberTextMeasurer()
    val ink = AllThisColors.InkSoft
    val muted = AllThisColors.Outline
    val accent = AllThisColors.SageDark
    val desc = "Duración de los ciclos: " + bars.joinToString(", ") { "${it.first} ${it.second} días" } + (avg?.let { ". Media $it días" } ?: "")
    Canvas(Modifier.fillMaxWidth().height(170.dp).padding(top = 8.dp).semantics { contentDescription = desc }) {
        val labelH = 18.dp.toPx()
        val topPad = 16.dp.toPx()
        val h = size.height - labelH - topPad
        val max = maxOf(bars.maxOf { it.second }, avg ?: 0, 35).toFloat()
        val slot = size.width / bars.size
        val bw = (slot * 0.56f).coerceAtMost(26.dp.toPx())
        bars.forEachIndexed { i, (label, v) ->
            val x = slot * i + (slot - bw) / 2
            val bh = h * v / max
            val counts = v in 15..60
            drawRoundRect(if (counts) pal.period else muted, Offset(x, topPad + h - bh), Size(bw, bh), CornerRadius(bw / 2, bw / 2))
            val vt = measurer.measure(v.toString(), TextStyle(fontSize = 10.sp, color = ink, fontWeight = FontWeight.SemiBold))
            drawText(vt, topLeft = Offset(x + bw / 2 - vt.size.width / 2f, topPad + h - bh - vt.size.height - 1.dp.toPx()))
            val lt = measurer.measure(label, TextStyle(fontSize = 10.sp, color = ink))
            drawText(lt, topLeft = Offset(x + bw / 2 - lt.size.width / 2f, size.height - labelH + 3.dp.toPx()))
        }
        if (avg != null) {
            val y = topPad + h - h * avg / max
            drawLine(accent, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())))
        }
    }
}
