package com.allthis.ios.ui

import com.allthis.core.designsystem.component.WordText
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.IconBadge
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.Screen
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Format
import com.allthis.ios.data.HomeLogic

/**
 * «+» según el contexto (rediseño, orden 6 de Codex): la pantalla desde la que se toca el «+» central pone primero lo que
 * tiene sentido allí. No se abre nada solo: se ve la lista entera, con lo sugerido arriba y marcado.
 */
object QuickAddContext {
    var from: Screen? = null

    /** Se ha pedido apuntar un gasto: Finanzas se abre por el formulario, listo para escribir, una sola vez. */
    var writeMovement = false

    /** Repostaje: el coche del que se viene o, si solo hay uno, ese; con varios se elige en el garaje. */
    fun refuelScreen(data: AppData, from: Screen?): Screen {
        val mine = com.allthis.ios.data.GarageMore.active(data.records)
        val car = (from as? Screen.Vehicle)?.let { s -> mine.firstOrNull { it.id == s.id } } ?: mine.singleOrNull() ?: return Screen.Garage
        return Screen.Vehicle(car.id, VEHICLE_TAB_REFUEL)
    }

    fun keyFor(s: Screen?): String? = when (s) {
        Screen.Calendar, Screen.Tasks, is Screen.TaskEdit -> "task"
        Screen.Finance, Screen.FinanceStats -> "money"
        Screen.Shopping, Screen.PriceCompare -> "shopping"
        Screen.Notes -> "note"
        Screen.Countdown -> "countdown"
        Screen.Garage, is Screen.Vehicle -> "refuel"
        is Screen.Area -> when (s.id) {
            com.allthis.core.common.modules.NodeIds.AREA_SHOPPING -> "shopping"
            com.allthis.core.common.modules.NodeIds.AREA_FINANCE -> "money"
            com.allthis.core.common.modules.NodeIds.AREA_AGENDA -> "task"
            com.allthis.core.common.modules.NodeIds.AREA_GARAGE -> "refuel"
            else -> null
        }
        else -> null
    }

    fun <T> ordered(options: List<T>, key: (T) -> String, suggested: String?): List<T> =
        if (suggested == null) options else options.filter { key(it) == suggested } + options.filter { key(it) != suggested }
}

/** «¿Qué quieres añadir?» (el «+» de la barra de Android): cada opción abre su pantalla para crearlo. */
@Composable
fun QuickAddScreen(data: AppData, go: (Screen) -> Unit, back: () -> Unit) {
    val suggested = androidx.compose.runtime.remember { QuickAddContext.keyFor(QuickAddContext.from) }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("¿Qué quieres añadir?", back, icon = AllThisIcons.Add)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item(key = "foto") {
                AllThisCard(Modifier.fillMaxWidth().testTag("rapido-foto"), onClick = { back(); go(Screen.PhotoActions()) }, contentPadding = PaddingValues(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(AllThisIcons.Scan, AllThisColors.BlueContainer, AllThisColors.Blue, size = 46.dp)
                        Column(Modifier.weight(1f).padding(start = 14.dp)) {
                            Text("Foto a realidad", style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
                            Text("Cuadrante, reserva, factura, tique o chat: varias acciones de una vez", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        }
                        Icon(AllThisIcons.ChevronRight, null, tint = AllThisColors.InkMuted)
                    }
                }
            }
            QuickAddContext.ordered(HomeLogic.addOptionsFor(data.disabledModules), { it.key }, suggested).forEach { o ->
                item(key = o.key) {
                    val (icon, colors) = addLook(o.key)
                    AllThisCard(Modifier.fillMaxWidth().testTag("rapido-${o.key}"), onClick = {
                        val to = if (o.key == "refuel") QuickAddContext.refuelScreen(data, QuickAddContext.from) else addScreen(o.key)
                        QuickAddContext.writeMovement = o.key == "money"
                        back(); go(to)
                    }, contentPadding = PaddingValues(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconBadge(icon, colors.first, colors.second, size = 46.dp)
                            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                                WordText(o.label, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
                                Text(o.sub, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                            }
                            if (o.key == suggested) com.allthis.core.designsystem.component.Pill("Sugerido aquí", Modifier.testTag("rapido-sugerido"),
                                container = AllThisColors.SageContainer, content = AllThisColors.SageDeep)
                            Icon(AllThisIcons.ChevronRight, null, tint = AllThisColors.InkMuted)
                        }
                    }
                }
            }
        }
    }
}

/** Pantalla de cada opción de «¿Qué quieres añadir?». */
internal fun addScreen(key: String): Screen = when (key) {
    "countdown" -> Screen.CountdownEdit(null)
    "task" -> Screen.TaskEdit(null)
    "note" -> Screen.NoteEdit(null)
    "inbox" -> Screen.Records("mind.inbox")
    "money" -> Screen.Finance
    "shopping" -> Screen.Shopping
    "refuel" -> Screen.Garage
    "scan" -> Screen.Scanner
    "qr" -> Screen.QrRead
    else -> Screen.Timers
}

private fun addLook(key: String): Pair<ImageVector, Pair<Color, Color>> = when (key) {
    "countdown" -> AllThisIcons.Countdown to (AllThisColors.TealContainer to AllThisColors.Teal)
    "task" -> AllThisIcons.Reminders to (AllThisColors.LavenderContainer to AllThisColors.Lavender)
    "note" -> AllThisIcons.Notes to (AllThisColors.YellowContainer to AllThisColors.Yellow)
    "inbox" -> AllThisIcons.Mind to (AllThisColors.PinkContainer to AllThisColors.Pink)
    "money" -> AllThisIcons.Wallet to (AllThisColors.SageContainer to AllThisColors.SageDark)
    "shopping" -> AllThisIcons.Cart to (AllThisColors.TealContainer to AllThisColors.Teal)
    "refuel" -> AllThisIcons.Fuel to (AllThisColors.BlueContainer to AllThisColors.Blue)
    "scan" -> AllThisIcons.Scan to (AllThisColors.BlueContainer to AllThisColors.Blue)
    "qr" -> AllThisIcons.Qr to (AllThisColors.PeachContainer to AllThisColors.Peach)
    else -> AllThisIcons.Timer to (AllThisColors.TealContainer to AllThisColors.Teal)
}

/**
 * «Estadísticas» (pestaña del tema Esmeralda de Android): tareas de la semana, cuentas atrás y gastos del mes con tus datos
 * reales. [data] llega sin las secciones protegidas y cerradas: lo protegido no se cuenta.
 */
@Composable
fun HomeStatsScreen(data: AppData, lockedNodes: Set<String>, go: (Screen) -> Unit, back: () -> Unit) {
    val now = Format.nowLocal()
    val today = now.date
    val week = HomeLogic.week(data.tasks, today)
    val cd = HomeLogic.countdownStats(data.events, now)
    val fin = HomeLogic.finance(data, today, financeHidden = "finance.main" in lockedNodes)
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Estadísticas", back, icon = AllThisIcons.Stats)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item {
                StatCard("Tareas de esta semana", AllThisIcons.Tasks, "estadisticas-tareas", { go(Screen.Tasks) }) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("${week.doneSum}", style = TextStyle(fontSize = 40.sp, fontWeight = FontWeight.ExtraBold), color = AllThisColors.Ink)
                        Text(" de ${week.totalSum} hechas", style = MaterialTheme.typography.titleMedium, color = AllThisColors.InkSoft, modifier = Modifier.padding(bottom = 8.dp))
                    }
                    WeekBars(week, today)
                    if (week.overdue > 0) Text(if (week.overdue == 1) "1 tarea atrasada" else "${week.overdue} tareas atrasadas", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Danger, modifier = Modifier.padding(top = 10.dp))
                }
            }
            item {
                StatCard("Cuentas atrás", AllThisIcons.Countdown, "estadisticas-cuentas", { go(Screen.Countdown) }) {
                    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        BigNumber(cd.active, "activas")
                        BigNumber(cd.soon, "en 30 días")
                    }
                    if (cd.next != null && cd.nextDays != null) Text("Próxima: ${cd.next.title}, ${HomeLogic.inDays(cd.nextDays)}", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 8.dp))
                }
            }
            if (fin != null) item {
                StatCard("Gastos de este mes", AllThisIcons.Finances, "estadisticas-gastos", { go(Screen.Finance) }) {
                    Text(Format.money(fin.spentCents), style = TextStyle(fontSize = 32.sp, fontWeight = FontWeight.ExtraBold), color = AllThisColors.Ink)
                    fin.sentence?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft) }
                    if (fin.toReview > 0) Text("${fin.toReview} movimientos por revisar", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.SageDark)
                }
            }
            if (week.totalSum == 0 && cd.active == 0 && fin == null) item {
                Text("Aún no hay datos que contar. Cuando añadas tareas, cuentas atrás o gastos, aquí verás cómo va tu semana.",
                    style = MaterialTheme.typography.bodyLarge, color = AllThisColors.InkSoft, modifier = Modifier.testTag("estadisticas-vacio"))
            }
        }
    }
}

@Composable
private fun StatCard(title: String, icon: ImageVector, tag: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    AllThisCard(Modifier.fillMaxWidth().testTag(tag), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon, AllThisColors.SageContainer, AllThisColors.SageDark, size = 38.dp)
            Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink, modifier = Modifier.weight(1f).padding(start = 12.dp))
            Icon(AllThisIcons.ChevronRight, null, tint = AllThisColors.InkMuted)
        }
        Spacer(Modifier.height(12.dp))
        content()
    }
}

@Composable
private fun BigNumber(n: Int, label: String) {
    Column {
        Text("$n", style = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.ExtraBold), color = AllThisColors.Ink)
        Text(label, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
    }
}

/** Siete barras (lunes a domingo): alto = tareas del día, relleno = hechas. */
@Composable
private fun WeekBars(w: HomeLogic.Week, today: kotlinx.datetime.LocalDate) {
    val max = (w.total.maxOrNull() ?: 0).coerceAtLeast(1)
    val names = listOf("L", "M", "X", "J", "V", "S", "D")
    Row(Modifier.fillMaxWidth().height(110.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceIn(1f, 2f)).padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
        w.days.forEachIndexed { i, d ->
            val total = w.total[i]; val done = w.done[i]
            val isToday = d == today
            Column(Modifier.weight(1f).fillMaxHeight().semantics(mergeDescendants = true) { contentDescription = HomeLogic.dayBarDescription(d, done, total, isToday) },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                val h = if (total == 0) 0.04f else total / max.toFloat()
                Box(Modifier.fillMaxWidth().fillMaxHeight(h * 0.75f).clip(RoundedCornerShape(8.dp)).background(AllThisColors.SageLight), contentAlignment = Alignment.BottomCenter) {
                    if (done > 0) Box(Modifier.fillMaxWidth().fillMaxHeight(done / total.toFloat()).clip(RoundedCornerShape(8.dp)).background(AllThisColors.Sage))
                }
                Text(names[i], style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal),
                    color = if (isToday) AllThisColors.Sage else AllThisColors.InkMuted, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}
