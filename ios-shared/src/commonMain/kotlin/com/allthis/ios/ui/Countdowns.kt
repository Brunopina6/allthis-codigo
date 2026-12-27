package com.allthis.ios.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.capsule.LiquidPill
import com.allthis.core.designsystem.capsule.PillLook
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ColorDot
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.icon.EventIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.EventPalettes
import com.allthis.ios.data.Alerts
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Birthdays
import com.allthis.ios.data.CountdownEvent
import com.allthis.ios.data.Countdowns
import com.allthis.ios.data.Format
import com.allthis.ios.data.HomeLogic
import com.allthis.ios.data.Repeat
import com.allthis.ios.data.TaskItem
import com.allthis.ios.data.Store

// ---------- Cuentas atrás: lista con cápsula, pasadas y editor completo ----------

@Composable
internal fun CountdownsScreen(
    data: AppData, store: Store, onEdit: (String?) -> Unit, back: () -> Unit, familyLocked: Boolean = false,
    /** Abre una tarea de «Tareas con fecha» (10-dic). */
    onOpenTask: (String) -> Unit = {},
    /** Tareas protegida y sin desbloquear: sus tareas no se enseñan aquí. */
    tasksLocked: Boolean = false,
) {
    // Familia protegida y sin desbloquear (revisión del 10-dic): sus cumpleaños y acontecimientos no se enseñan aquí (ni el parentesco ni
    // la edad, que salen de la ficha protegida); se ven al abrir Familia con Face ID.
    val events = if (familyLocked) data.events.filter { it.familyKind.isBlank() } else data.events
    val hiddenFamily = data.events.size - events.size
    // Se refresca cada minuto mientras la pantalla está abierta.
    var now by remember { mutableStateOf(Format.nowLocal()) }
    // Con «Mostrar segundos» (Ajustes), cada segundo.
    androidx.compose.runtime.LaunchedEffect(data.showSeconds) { now = Format.nowLocal(); while (true) { kotlinx.coroutines.delay(if (data.showSeconds) 1_000 else 60_000); now = Format.nowLocal() } }
    // Pestañas de Android: «Mis eventos», «Próximos» (30 días) y «Completados» (aquí, «Pasados»).
    var tab by remember { mutableStateOf(0) }
    val active = events.filterNot { Countdowns.isPast(it, now) }
        .sortedWith(compareByDescending<CountdownEvent> { it.pinned }.thenBy { Countdowns.next(it, now)?.toString() ?: "" }.thenBy { it.time ?: "" })
    val upcoming = if (tab == 1) active.filter { Countdowns.within(it, now) }.sortedBy { Countdowns.next(it, now)?.toString() + (it.time ?: "") } else if (tab == 2) emptyList() else active
    val past = if (tab == 1) emptyList() else events.filter { Countdowns.isPast(it, now) }.sortedByDescending { it.date }
    // «Tareas con fecha» (10-dic): todo lo que lleva tiempo tiene cápsula, también las tareas pendientes de hoy en adelante.
    val datedTasks = when {
        tasksLocked || tab == 2 -> emptyList()
        tab == 1 -> HomeLogic.datedTasks(data.tasks, now.date, withinDays = 30)
        else -> HomeLogic.datedTasks(data.tasks, now.date)
    }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Cuentas atrás", back, icon = AllThisIcons.Countdown) {
            IconButton({ onEdit(null) }) { Icon(AllThisIcons.Add, "Nueva cuenta atrás", tint = AllThisColors.SageDark) }
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (events.isEmpty()) item(key = "vacio") {
                EmptyState(AllThisIcons.Countdown, "Sin cuentas atrás", "Añade un viaje, un cumpleaños o lo que estés esperando.") {
                    PrimaryButton("Añadir cuenta atrás", { onEdit(null) }, Modifier.testTag("anadir-evento"))
                }
            } else item(key = "pestanas") {
                com.allthis.core.designsystem.component.ChoiceChips(listOf(0, 1, 2), tab, { listOf("Mis eventos", "Próximos 30 días", "Pasados")[it] }, { tab = it }, Modifier.testTag("pestanas-cuentas"))
            }
            if (hiddenFamily > 0) item(key = "familia-protegida") {
                Text("$hiddenFamily ${if (hiddenFamily == 1) "fecha" else "fechas"} de Familia no se ${if (hiddenFamily == 1) "ve" else "ven"} aquí porque Familia está protegida. Ábrela con Face ID para verlas; sus avisos siguen llegando, sin decir de quién son.",
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("cuentas-familia-protegida"))
            }
            if (events.isNotEmpty() && upcoming.isEmpty() && past.isEmpty() && datedTasks.isEmpty()) item(key = "vacio-pestana") {
                EmptyState(AllThisIcons.Countdown, if (tab == 1) "Nada en los próximos 30 días" else "Sin cuentas atrás pasadas", "Aquí aparecerán cuando corresponda.")
            }
            items(upcoming, key = { it.id }) { e -> CountdownCard(e, now, data.showSeconds, com.allthis.ios.data.Family.cardLine(data, e, now), { onEdit(e.id) }) { store.togglePinEvent(e.id) } }
            if (datedTasks.isNotEmpty()) {
                item(key = "tareas-con-fecha") {
                    Text("Tareas con fecha (${datedTasks.size})", style = MaterialTheme.typography.titleSmall, color = AllThisColors.InkSoft,
                        modifier = Modifier.padding(top = 8.dp).testTag("cuentas-tareas-con-fecha"))
                }
                items(datedTasks, key = { "tarea-" + it.id }) { t -> TaskCapsuleCard(t, now) { onOpenTask(t.id) } }
            }
            if (past.isNotEmpty()) {
                item(key = "pasados") { Text("Pasados (${past.size})", style = MaterialTheme.typography.titleSmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 8.dp)) }
                items(past, key = { it.id }) { e ->
                    AllThisCard(Modifier.fillMaxWidth(), onClick = { onEdit(e.id) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val pal = EventPalettes.byKey(e.color)
                            Icon(EventIcons.byKey(e.icon), null, tint = pal.accent, modifier = Modifier.size(24.dp))
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(e.title, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                Text("${Countdowns.remainingText(e, now)} · ${Countdowns.whenText(e, now)}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Tarea con fecha en «Ver todos» (10-dic): su cápsula mide lo que falta sobre 365 días, como una cuenta atrás
 * ([HomeLogic.taskProgress]).
 * El color sale de la prioridad (normal, salvia; alta, amarillo; urgente, melocotón). Tocarla abre la tarea.
 */
@Composable
private fun TaskCapsuleCard(t: TaskItem, now: kotlinx.datetime.LocalDateTime, onOpen: () -> Unit) {
    val pal = when (t.priority) { 2 -> EventPalettes.Peach; 1 -> EventPalettes.Yellow; else -> EventPalettes.Sage }
    AllThisCard(Modifier.fillMaxWidth().testTag("cuenta-tarea-${t.id}"), onClick = onOpen) {
        LiquidPill(
            progress = HomeLogic.taskProgress(t, now), liquidTop = pal.liquidTop, liquidBottom = pal.liquidBottom,
            look = PillLook.GLASS, rim = pal.accent, glow = pal.liquidTop,
            modifier = Modifier.fillMaxWidth().height(pillHeight()), contentAlignment = Alignment.Center,
        ) {
            // Mismo velo que las cuentas atrás en los temas oscuros (Amatista, Neón) para que el texto se lea con la cápsula llena.
            val veil = if (AllThisColors.isDark) Modifier.clip(RoundedCornerShape(14.dp)).background(AllThisColors.Surface.copy(alpha = 0.78f)).padding(horizontal = 10.dp, vertical = 4.dp) else Modifier
            Column(Modifier.then(veil), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (t.reminder) AllThisIcons.Bell else AllThisIcons.Reminders, null, tint = AllThisColors.Ink, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(t.title, color = AllThisColors.Ink, style = MaterialTheme.typography.titleMedium, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
                Text(HomeLogic.taskRemaining(t, now.date), color = AllThisColors.Ink, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold))
                Text(HomeLogic.taskWhen(t), color = AllThisColors.Ink, style = MaterialTheme.typography.bodySmall)
            }
        }
        val priority = com.allthis.ios.data.Tasks.priorities.firstOrNull { it.first == t.priority && it.first > 0 }?.second
        Text(listOfNotNull(if (t.reminder) "Recordatorio" else "Tarea", priority?.let { "Prioridad ${it.lowercase()}" }, if (t.pinned) "Lo más importante" else null).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 8.dp))
    }
}

/** La cápsula crece con la letra del iPhone: con alto fijo, la fecha quedaba aplastada. */
@Composable
private fun pillHeight() = 118.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceIn(1f, 2f)

@Composable
private fun CountdownCard(e: CountdownEvent, now: kotlinx.datetime.LocalDateTime, seconds: Boolean, family: String?, onOpen: () -> Unit, onPin: () -> Unit) {
    val pal = EventPalettes.byKey(e.color)
    AllThisCard(Modifier.fillMaxWidth(), onClick = onOpen) {
        // 0.14: los cumpleaños llevan la lámpara de lava por dentro; las demás, la cápsula de siempre.
        LavaOrLiquidPill(
            lava = Birthdays.isBirthday(e),
            progress = Countdowns.progress(e, now), liquidTop = pal.liquidTop, liquidBottom = pal.liquidBottom,
            look = PillLook.GLASS, rim = pal.accent, glow = pal.liquidTop,
            modifier = Modifier.fillMaxWidth().height(pillHeight()), contentAlignment = Alignment.Center,
        ) {
            // Temas oscuros (Amatista, Neón): el texto es claro y el líquido de la cápsula, pastel; con la cápsula llena no se leía.
            // Un velo del color de la tarjeta detrás del texto lo hace legible en cualquier fase.
            val veil = if (AllThisColors.isDark) Modifier.clip(RoundedCornerShape(14.dp)).background(AllThisColors.Surface.copy(alpha = 0.78f)).padding(horizontal = 10.dp, vertical = 4.dp) else Modifier
            Column(Modifier.then(veil).testTag("texto-cuenta-${e.id}"), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(EventIcons.byKey(e.icon), null, tint = AllThisColors.Ink, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    // Una línea, como en Android: un nombre largo empujaba fuera de la cápsula lo que falta y la fecha.
                    Text(e.title, color = AllThisColors.Ink, style = MaterialTheme.typography.titleMedium, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.testTag("titulo-cuenta-${e.id}"))
                }
                Text(Countdowns.remainingText(e, now), color = AllThisColors.Ink, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold))
                if (seconds) Countdowns.clockText(e, now)?.let {
                    Text(it, color = AllThisColors.Ink, style = MaterialTheme.typography.titleSmall, modifier = Modifier.testTag("segundos-${e.id}"))
                }
                Text(Countdowns.whenText(e, now), color = AllThisColors.Ink, style = MaterialTheme.typography.bodySmall)
                // Familia (10-dic): «Cumple 8 · Hijo/a», «Aniversario · 10 años».
                family?.let { Text(it, color = AllThisColors.Ink, style = MaterialTheme.typography.labelLarge, modifier = Modifier.testTag("familia-cuenta-${e.id}")) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            val n = (e.alerts ?: Alerts.legacy).size
            Text(listOfNotNull(e.category.ifBlank { null }, if (!e.alertsOn) "Avisos apagados" else if (n == 0) "Sin avisos" else "$n aviso${if (n == 1) "" else "s"}").joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.weight(1f))
            IconButton(onPin) {
                Icon(if (e.pinned) AllThisIcons.StarFilled else AllThisIcons.Star, if (e.pinned) "Quitar del Inicio: ${e.title}" else "Destacar en Inicio: ${e.title}",
                    tint = if (e.pinned) pal.accent else AllThisColors.InkMuted)
            }
        }
    }
}

