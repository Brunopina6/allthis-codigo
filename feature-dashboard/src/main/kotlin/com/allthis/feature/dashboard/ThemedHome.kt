package com.allthis.feature.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.allthis.core.common.modules.HomeTile
import com.allthis.core.common.modules.ModuleIds
import com.allthis.core.common.time.CountdownMath
import com.allthis.core.common.time.DateText
import com.allthis.core.data.model.CountdownEvent
import com.allthis.core.data.model.TaskItem
import com.allthis.core.data.prefs.HomeSection
import com.allthis.core.designsystem.capsule.LiquidPill
import com.allthis.core.designsystem.capsule.PillLook
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.component.softShadow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.icon.EventIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.AppTheme
import com.allthis.core.designsystem.theme.EventPalettes
import com.allthis.core.designsystem.theme.HomeLayout
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle as DateStyle

/**
 * Inicio de los temas nuevos (propuestas del propietario del 5-dic). Todos comparten cabecera con foto, saludo con
 * nombre y buscador; cambia la cápsula, la agenda y los módulos según el tema. Respeta «Personalizar inicio»
 * (secciones ocultas) y los módulos protegidos.
 */
internal fun LazyListScope.themedHome(
    state: DashboardState,
    now: Long,
    today: LocalDate,
    zone: ZoneId,
    actions: DashboardActions,
    onToggleTask: (Long, Boolean) -> Unit,
    onLoadDemo: () -> Unit,
    restoreOffer: RestoreOffer?,
    theme: AppTheme,
    attentionCount: Int,
    onBell: () -> Unit,
) {
    val hidden = state.prefs.hiddenSections
    val name = state.prefs.userName
    item(key = "t-header") {
        Box(Modifier.themeDecor(theme.layout, AllThisColors.Sage, AllThisColors.AccentTop, 16.dp)) {
            ThemedHeader(theme, name, state.prefs.avatarPath, attentionCount > 0, onBell, actions.openSettings, actions.quickAdd.takeIf { theme.layout != HomeLayout.SAGE })
        }
    }
    item(key = "t-greeting") { Greeting(theme, name, now, today, zone) }
    item(key = "t-search") { ThemedSearch(theme, actions) }
    restoreOffer?.takeIf { it.createdAt != null || state.isEmpty }?.let { o -> item { RestoreOfferCard(o) } }
    if (state.isEmpty) item { WelcomeCard(actions.createEvent, onLoadDemo) }
    if (state.locked.isNotEmpty()) item(key = "locked") { LockedContentCard(state.locked) }

    val hero = if (HomeSection.COUNTDOWNS in hidden || state.eventsLocked) null
        else state.activeEvents.filter { it.targetAt >= now }.sortedWith(compareBy({ !it.pinned }, { it.targetAt })).firstOrNull()
    val showToday = HomeSection.TODAY !in hidden && !state.tasksLocked
    val showModules = HomeSection.MODULES !in hidden
    val (rows, overdue) = agendaRows(state.tasks, today, zone)
    val openTile: (HomeTile) -> Unit = { t -> t.open?.let(actions.openTarget) ?: actions.openArea(t.id) }

    when (theme.layout) {
        HomeLayout.SAGE -> {
            hero?.let { e -> item(key = "s-hero") { SageHero(e, now, zone) { actions.openEvent(e.id) } } }
            if (!state.isEmpty) item(key = "s-stats") { SageStats(state, now, today, zone, attentionCount, actions, onBell) }
            if (showToday) item(key = "s-today") { SageToday(rows, overdue, zone, onToggleTask, actions) }
            if (showModules) item(key = "s-spaces") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionTitle("Mis espacios", null, {})
                    SageSpaces(state.tiles, openTile, actions.openAreas)
                }
            }
        }
        HomeLayout.TERRACOTTA -> {
            item(key = "tc-pill") { HeroPill(hero, now, PillLook.GLASS, actions) }
            if (showToday) item(key = "tc-agenda") {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TerracottaAgenda(rows, overdue, zone, onToggleTask, actions, Modifier.weight(1.9f))
                    PhotoCard(hero, Modifier.weight(1f).fillMaxHeight(), actions)
                }
            }
            if (showModules) item(key = "tc-modules") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionTitle("Tus módulos", "Ver todos", actions.openAreas)
                    TileGrid(state.tiles.take(5), TileLook.RAISED, openTile)
                }
            }
        }
        HomeLayout.EMERALD -> {
            item(key = "em-pill") { HeroPill(hero, now, PillLook.EMERALD_GOLD, actions) }
            if (showModules) item(key = "em-modules") { EmeraldModules(state.tiles, openTile, actions.openAreas) }
            if (showToday) item(key = "em-agenda") { CardAgenda(rows, overdue, zone, onToggleTask, actions, AgendaMark.BAR) }
        }
        HomeLayout.AMETHYST -> {
            item(key = "am-top") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    VerticalHero(hero, now, actions, Modifier.weight(0.82f).height(if (showModules) 352.dp else 300.dp))
                    if (showModules) Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Tus módulos", style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold), color = AllThisColors.Ink, modifier = Modifier.padding(start = 4.dp, bottom = 2.dp))
                        val shown = state.tiles.take(5)
                        shown.forEach { t -> ModuleRow(t) { openTile(t) } }
                        if (state.tiles.size > shown.size) ModuleRow(null, "Ver todos", actions.openAreas)
                    }
                }
            }
            if (showToday) item(key = "am-agenda") { CardAgenda(rows, overdue, zone, onToggleTask, actions, AgendaMark.NONE) }
        }
        HomeLayout.BLUE -> {
            item(key = "bl-pill") { HeroPill(hero, now, PillLook.GLASS, actions) }
            if (showToday) item(key = "bl-agenda") { TimelineAgenda(rows, overdue, zone, onToggleTask, actions) }
            if (showModules) item(key = "bl-modules") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionTitle("Tus módulos", "Ver todos", actions.openAreas)
                    TileGrid(state.tiles.take(5), TileLook.COLORFUL, openTile)
                }
            }
        }
        HomeLayout.NEON -> {
            item(key = "ne-pill") { HeroPill(hero, now, PillLook.NEON, actions) }
            if (showToday) item(key = "ne-agenda") { NeonAgenda(rows, overdue, zone, onToggleTask, actions) }
            if (showModules) item(key = "ne-modules") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionTitle("Tus módulos", "Ver todos", actions.openAreas)
                    TileGrid(state.tiles.take(5), TileLook.GLASS, openTile)
                }
            }
        }
        HomeLayout.CLASSIC -> Unit
    }
    if (HomeSection.FINANCE !in hidden && !state.financeLocked) state.finance?.let { g ->
        item(key = "finance") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionTitle("Tus finanzas", null, {})
                FinanceGlanceCard(g) { actions.openModule(ModuleIds.FINANCES) }
            }
        }
    }
}

// ---------------- Cápsula ----------------

private fun remainingParts(e: CountdownEvent, now: Long): Pair<String, String> {
    val r = CountdownMath.remaining(e.targetAt, now)
    // Días de calendario, como en Estadísticas y el resumen («en 50 días»), no periodos de 24 h.
    val zone = java.time.ZoneId.systemDefault()
    val calendarDays = java.time.temporal.ChronoUnit.DAYS.between(
        DateText.local(now, zone).toLocalDate(), DateText.local(e.targetAt, zone).toLocalDate(),
    )
    return when {
        r.reached -> "¡Hoy!" to ""
        calendarDays >= 1 -> "$calendarDays" to DateText.plural(calendarDays, "día", "días")
        r.hours >= 1 -> "${r.hours}" to "h"
        else -> "${r.minutes}" to "min"
    }
}

/** Cápsula horizontal con la cuenta atrás principal; sin ninguna, invita a crear la primera. */
@Composable
private fun HeroPill(e: CountdownEvent?, now: Long, look: PillLook, actions: DashboardActions) {
    val dark = look == PillLook.EMERALD_GOLD || look == PillLook.NEON
    val textColor = if (dark) Color.White else AllThisColors.Ink
    val iconColor = when (look) { PillLook.NEON -> AllThisColors.Sage; PillLook.EMERALD_GOLD -> Color.White; else -> AllThisColors.SageDark }
    val theme = com.allthis.core.designsystem.theme.ThemeState.current
    LiquidPill(
        progress = e?.progress(now) ?: 0.15f,
        liquidTop = theme.liquidTop, liquidBottom = theme.liquidBottom, look = look,
        rim = if (look == PillLook.NEON) AllThisColors.Sage else Color.White,
        glow = if (look == PillLook.GLASS) Color.White else theme.liquidGlow,
        modifier = Modifier.fillMaxWidth().height(150.dp).pressable { if (e != null) actions.openEvent(e.id) else actions.createEvent() }
            .semantics(mergeDescendants = true) { role = Role.Button },
        contentAlignment = Alignment.TopCenter,
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 32.dp, end = 32.dp, top = 26.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(e?.let { EventIcons.byKey(it.iconKey) } ?: AllThisIcons.Add, null, tint = iconColor, modifier = Modifier.size(38.dp))
            Spacer(Modifier.width(14.dp))
            if (e == null) {
                Text("Crea tu primera cuenta atrás", style = TextStyle(fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold), color = textColor, maxLines = 2, overflow = TextOverflow.Ellipsis)
            } else {
                val (big, unit) = remainingParts(e, now)
                // Título a la izquierda (hasta 2 líneas) y la cifra fija a la derecha: nunca se corta el número.
                Text(
                    e.title, style = TextStyle(fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.2).sp),
                    color = if (look == PillLook.NEON) AllThisColors.SageDeep else textColor, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(12.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(big, style = TextStyle(fontSize = 40.sp, lineHeight = 42.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-1).sp), color = textColor, maxLines = 1)
                    if (unit.isNotBlank()) Text(" $unit", style = TextStyle(fontSize = 19.sp, fontWeight = FontWeight.Medium), color = textColor, maxLines = 1, modifier = Modifier.padding(bottom = 6.dp))
                }
            }
        }
    }
}

/** Cápsula vertical (Amatista): icono, título, número grande y el líquido abajo. */
@Composable
private fun VerticalHero(e: CountdownEvent?, now: Long, actions: DashboardActions, modifier: Modifier) {
    val theme = com.allthis.core.designsystem.theme.ThemeState.current
    LiquidPill(
        progress = e?.progress(now) ?: 0.15f, liquidTop = theme.liquidTop, liquidBottom = theme.liquidBottom, look = PillLook.DARK_GLASS,
        rim = AllThisColors.Sage, glow = theme.liquidGlow,
        modifier = modifier.pressable { if (e != null) actions.openEvent(e.id) else actions.createEvent() }
            .semantics(mergeDescendants = true) { role = Role.Button },
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(e?.let { EventIcons.byKey(it.iconKey) } ?: AllThisIcons.Add, null, tint = AllThisColors.SageDeep, modifier = Modifier.size(44.dp))
            Spacer(Modifier.height(14.dp))
            if (e == null) {
                Text("Crea tu primera cuenta atrás", style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center), color = AllThisColors.Ink)
            } else {
                val (big, unit) = remainingParts(e, now)
                Text(e.title, style = TextStyle(fontSize = 19.sp, lineHeight = 23.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center), color = AllThisColors.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(7.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(big, style = TextStyle(fontSize = 46.sp, lineHeight = 48.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-2).sp), color = AllThisColors.Heading)
                    if (unit.isNotBlank()) Text(" $unit", style = TextStyle(fontSize = 19.sp), color = AllThisColors.Ink, modifier = Modifier.padding(bottom = 7.dp))
                }
            }
        }
    }
}

/** Foto del acontecimiento (Terracota) o, si no tiene, su icono sobre un degradado. */
@Composable
private fun PhotoCard(e: CountdownEvent?, modifier: Modifier, actions: DashboardActions) {
    val shape = RoundedCornerShape(26.dp)
    val photo = e?.photoPath?.let(::File)?.takeIf { it.exists() }
    val pal = EventPalettes.byKey(e?.colorKey)
    Box(
        modifier.softShadow(8.dp, shape).clip(shape)
            .background(Brush.verticalGradient(listOf(lerpC(AllThisColors.SageContainer, Color.White, 0.3f), AllThisColors.SageLight)))
            .pressable { if (e != null) actions.openEvent(e.id) else actions.createEvent() }
            .semantics(mergeDescendants = true) { role = Role.Button; contentDescription = e?.let { "Foto de ${it.title}" } ?: "Crear cuenta atrás" },
        contentAlignment = Alignment.Center,
    ) {
        if (photo != null) AsyncImage(model = photo, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(12.dp)) {
            Icon(e?.let { EventIcons.byKey(it.iconKey) } ?: AllThisIcons.Photo, null, tint = AllThisColors.Sage, modifier = Modifier.size(56.dp))
            Spacer(Modifier.height(8.dp))
            Text(if (e != null) "Añade una foto" else "Tu próximo plan", style = MaterialTheme.typography.labelMedium, color = AllThisColors.SageDark, textAlign = TextAlign.Center)
        }
    }
}

// ---------------- Agenda ----------------

private enum class AgendaMark { DOT, BAR, NONE }

/** Marca de la fila: al tocarla se marca hecha (o pendiente). */
@Composable
private fun ToggleMark(t: TaskItem, mark: AgendaMark, color: Color, onToggle: () -> Unit, width: androidx.compose.ui.unit.Dp = 30.dp) {
    Box(
        Modifier.size(width = width, height = 44.dp).clip(RoundedCornerShape(10.dp)).pressable(role = Role.Checkbox, onClick = onToggle)
            .semantics { stateDescription = if (t.done) "Hecha" else "Pendiente"; contentDescription = t.title },
        contentAlignment = Alignment.CenterStart,
    ) {
        when {
            t.done -> Box(Modifier.size(20.dp).clip(CircleShape).background(AllThisColors.Sage), contentAlignment = Alignment.Center) {
                Icon(AllThisIcons.Check, null, tint = AllThisColors.OnAccent, modifier = Modifier.size(14.dp))
            }
            mark == AgendaMark.DOT -> Box(Modifier.padding(start = 2.dp).size(13.dp).clip(CircleShape).background(color))
            mark == AgendaMark.BAR -> Box(Modifier.padding(start = 4.dp).size(width = 5.dp, height = 34.dp).clip(RoundedCornerShape(3.dp)).background(color))
            else -> Box(Modifier.size(20.dp).border(1.6.dp, AllThisColors.InkMuted, CircleShape))
        }
    }
}

@Composable
private fun AgendaLine(t: TaskItem, overdue: Boolean, zone: ZoneId, mark: AgendaMark, markColor: Color, trailingIcon: Boolean, onToggle: () -> Unit, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).pressable(onClick = onOpen).padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        ToggleMark(t, mark, markColor, onToggle)
        Spacer(Modifier.width(8.dp))
        Text(
            agendaTime(t, overdue, zone), style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold), maxLines = 1,
            color = if (overdue) AllThisColors.Danger else if (t.done) AllThisColors.InkMuted else AllThisColors.Ink, modifier = Modifier.width(60.dp),
        )
        Text(
            t.title, style = TextStyle(fontSize = 15.5.sp, textDecoration = if (t.done) TextDecoration.LineThrough else null),
            color = if (t.done) AllThisColors.InkMuted else AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
        if (trailingIcon) Icon(agendaIcon(t), null, tint = AllThisColors.InkSoft, modifier = Modifier.padding(start = 8.dp).size(22.dp))
    }
}

@Composable
private fun EmptyAgenda(actions: DashboardActions) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).pressable(onClick = actions.createTask).padding(vertical = 12.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Nada pendiente para hoy", style = MaterialTheme.typography.bodyLarge, color = AllThisColors.InkSoft, modifier = Modifier.weight(1f))
        Icon(AllThisIcons.Add, "Añadir tarea", tint = AllThisColors.Sage)
    }
}

private fun Modifier.themedCard(shape: Shape, glass: Boolean = AllThisColors.isDark): Modifier =
    if (glass) this.clip(shape).background(AllThisColors.Surface.copy(alpha = 0.72f)).border(1.dp, AllThisColors.Outline, shape)
    else this.softShadow(6.dp, shape).clip(shape).background(AllThisColors.Surface).border(1.dp, AllThisColors.Outline.copy(alpha = 0.6f), shape)

/** Agenda en tarjeta con puntos de color (Terracota). */
@Composable
private fun TerracottaAgenda(rows: List<TaskItem>, overdue: Set<Long>, zone: ZoneId, onToggle: (Long, Boolean) -> Unit, actions: DashboardActions, modifier: Modifier) {
    val shape = RoundedCornerShape(26.dp)
    Column(modifier.themedCard(shape).padding(start = 14.dp, end = 12.dp, top = 16.dp, bottom = 10.dp)) {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).pressable(onClick = actions.openTasks), verticalAlignment = Alignment.CenterVertically) {
            Icon(AllThisIcons.Calendar, null, tint = AllThisColors.SageDeep, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(8.dp))
            Text("Agenda de hoy", style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold), color = AllThisColors.Ink, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(AllThisIcons.Arrow, "Ver todo", tint = AllThisColors.Ink, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.height(6.dp))
        if (rows.isEmpty()) EmptyAgenda(actions)
        rows.take(3).forEachIndexed { i, t ->
            if (i > 0) HorizontalDivider(Modifier.padding(start = 76.dp), thickness = 0.8.dp, color = AllThisColors.Outline)
            val dot = if (i < 2) AllThisColors.Peach else AllThisColors.SageLight
            AgendaLineCompact(t, t.id in overdue, zone, dot, { onToggle(t.id, !t.done) }, actions.openTasks)
        }
    }
}

@Composable
private fun AgendaLineCompact(t: TaskItem, overdue: Boolean, zone: ZoneId, dot: Color, onToggle: () -> Unit, onOpen: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).pressable(onClick = onOpen), verticalAlignment = Alignment.CenterVertically) {
        ToggleMark(t, AgendaMark.DOT, dot, onToggle, width = 24.dp)
        Text(
            agendaTime(t, overdue, zone), style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold), maxLines = 1,
            color = if (overdue) AllThisColors.Danger else AllThisColors.Ink, modifier = Modifier.width(52.dp),
        )
        Text(
            t.title, style = TextStyle(fontSize = 15.sp, textDecoration = if (t.done) TextDecoration.LineThrough else null),
            color = if (t.done) AllThisColors.InkMuted else AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Agenda en tarjeta con «Ver todo» e icono por tarea (Esmeralda con barras, Amatista sin marca). */
@Composable
private fun CardAgenda(rows: List<TaskItem>, overdue: Set<Long>, zone: ZoneId, onToggle: (Long, Boolean) -> Unit, actions: DashboardActions, mark: AgendaMark) {
    val shape = RoundedCornerShape(26.dp)
    Column(Modifier.fillMaxWidth().themedCard(shape).padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 12.dp)) {
        SectionTitle("Agenda de hoy", "Ver todo", actions.openTasks, icon = AllThisIcons.Calendar, actionColor = if (AllThisColors.isDark) AllThisColors.Sage else AllThisColors.Ink, modifier = Modifier.padding(end = 0.dp))
        Spacer(Modifier.height(8.dp))
        if (rows.isEmpty()) EmptyAgenda(actions)
        rows.take(3).forEachIndexed { i, t ->
            if (i > 0) HorizontalDivider(Modifier.padding(start = 40.dp), thickness = 0.8.dp, color = AllThisColors.Outline)
            AgendaLine(t, t.id in overdue, zone, mark, AllThisColors.Sage, trailingIcon = true, onToggle = { onToggle(t.id, !t.done) }, onOpen = actions.openTasks, modifier = Modifier.padding(vertical = 2.dp))
        }
    }
}

/** Agenda en línea de tiempo con cada tarea en su propia tarjeta (Azul). */
@Composable
private fun TimelineAgenda(rows: List<TaskItem>, overdue: Set<Long>, zone: ZoneId, onToggle: (Long, Boolean) -> Unit, actions: DashboardActions) {
    Column {
        SectionTitle("Agenda de hoy", "Ver todo", actions.openTasks, icon = AllThisIcons.Calendar)
        Spacer(Modifier.height(8.dp))
        if (rows.isEmpty()) Box(Modifier.fillMaxWidth().themedCard(RoundedCornerShape(22.dp)).padding(horizontal = 16.dp)) { EmptyAgenda(actions) }
        val shown = rows.take(3)
        shown.forEachIndexed { i, t ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
                // Línea de tiempo continua: anillo y tramos que unen con la tarea anterior y la siguiente.
                Box(Modifier.width(30.dp).fillMaxHeight().clip(RoundedCornerShape(10.dp)).pressable(role = Role.Checkbox) { onToggle(t.id, !t.done) }
                    .semantics { stateDescription = if (t.done) "Hecha" else "Pendiente"; contentDescription = t.title }) {
                    if (i > 0) Box(Modifier.align(Alignment.TopCenter).width(2.dp).fillMaxHeight(0.5f).background(AllThisColors.Sage.copy(alpha = 0.55f)))
                    if (i < shown.lastIndex) Box(Modifier.align(Alignment.BottomCenter).width(2.dp).fillMaxHeight(0.5f).background(AllThisColors.Sage.copy(alpha = 0.55f)))
                    Box(
                        Modifier.align(Alignment.Center).size(15.dp).clip(CircleShape).background(if (t.done) AllThisColors.Sage else AllThisColors.Surface)
                            .border(2.5.dp, AllThisColors.Sage, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { if (t.done) Icon(AllThisIcons.Check, null, tint = AllThisColors.OnAccent, modifier = Modifier.size(9.dp)) }
                }
                Spacer(Modifier.width(6.dp))
                Row(
                    Modifier.weight(1f).padding(vertical = 4.dp).themedCard(RoundedCornerShape(18.dp)).pressable(onClick = actions.openTasks).padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(agendaTime(t, t.id in overdue, zone), style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold), color = if (t.id in overdue) AllThisColors.Danger else AllThisColors.Ink, modifier = Modifier.width(60.dp), maxLines = 1)
                    Text(t.title, style = TextStyle(fontSize = 15.sp, textDecoration = if (t.done) TextDecoration.LineThrough else null), color = if (t.done) AllThisColors.InkMuted else AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Icon(agendaIcon(t), null, tint = AllThisColors.Sage, modifier = Modifier.size(22.dp))
                }
            }
        }
    }
}

/** Agenda con cada tarea en una tarjeta de cristal con barra luminosa (Neón). */
@Composable
private fun NeonAgenda(rows: List<TaskItem>, overdue: Set<Long>, zone: ZoneId, onToggle: (Long, Boolean) -> Unit, actions: DashboardActions) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle("Hoy en tu agenda", "Ver todo", actions.openTasks, actionColor = AllThisColors.Sage)
        if (rows.isEmpty()) Box(Modifier.fillMaxWidth().themedCard(RoundedCornerShape(22.dp)).padding(horizontal = 16.dp)) { EmptyAgenda(actions) }
        rows.take(3).forEach { t ->
            val shape = RoundedCornerShape(22.dp)
            Box(Modifier.fillMaxWidth().clip(shape).background(Brush.horizontalGradient(listOf(AllThisColors.Surface, AllThisColors.SurfaceSubtle))).border(1.dp, AllThisColors.Sage.copy(alpha = 0.28f), shape)) {
                AgendaLine(t, t.id in overdue, zone, AgendaMark.BAR, AllThisColors.Sage, trailingIcon = true, onToggle = { onToggle(t.id, !t.done) }, onOpen = actions.openTasks,
                    modifier = Modifier.padding(start = 8.dp, end = 16.dp))
            }
        }
    }
}

// ---------------- Módulos ----------------

internal enum class TileLook { RAISED, COLORFUL, GLASS }

/** Baldosas de módulos en filas de tres y dos. */
@Composable
internal fun TileGrid(tiles: List<HomeTile>, look: TileLook, onClick: (HomeTile) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        threeTwo(tiles).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { t -> ModuleTileThemed(t, look, Modifier.weight(1f)) { onClick(t) } }
                if (row.size == 1) Spacer(Modifier.weight(2f))
            }
        }
    }
}

@Composable
private fun ModuleTileThemed(t: HomeTile, look: TileLook, modifier: Modifier, onClick: () -> Unit) {
    val s = nodeStyle(t.id)
    val shape = RoundedCornerShape(24.dp)
    val base = modifier.height(88.dp)
    val styled = when (look) {
        TileLook.RAISED -> base.shadow(7.dp, shape, ambientColor = AllThisColors.Shadow.copy(alpha = 0.3f), spotColor = AllThisColors.Shadow.copy(alpha = 0.35f)).clip(shape)
            .background(Brush.verticalGradient(listOf(lerpC(AllThisColors.Surface, Color.White, 0.4f), AllThisColors.SurfaceSubtle)))
            .border(1.dp, Color.White.copy(alpha = 0.8f), shape)
        TileLook.COLORFUL -> base.shadow(8.dp, shape, ambientColor = s.accent.copy(alpha = 0.35f), spotColor = s.accent.copy(alpha = 0.35f)).clip(shape)
            .background(Brush.verticalGradient(listOf(lerpC(s.container, s.accent, 0.10f), lerpC(s.container, s.accent, 0.22f))))
            .border(1.dp, Color.White.copy(alpha = 0.7f), shape)
        TileLook.GLASS -> base.shadow(10.dp, shape, ambientColor = AllThisColors.Sage.copy(alpha = 0.35f), spotColor = AllThisColors.Sage.copy(alpha = 0.35f)).clip(shape).background(Brush.verticalGradient(listOf(lerpC(AllThisColors.SurfaceSubtle, AllThisColors.Sage, 0.06f), AllThisColors.Surface)))
            .border(1.dp, AllThisColors.Sage.copy(alpha = 0.45f), shape)
    }
    val iconTint = when (look) { TileLook.RAISED -> AllThisColors.Sage; TileLook.COLORFUL -> s.accent; TileLook.GLASS -> AllThisColors.Sage }
    Column(
        styled.pressable(onClick = onClick).semantics(mergeDescendants = true) { role = Role.Button }.padding(horizontal = 6.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Icon(s.icon, null, tint = iconTint, modifier = Modifier.size(if (look == TileLook.COLORFUL) 30.dp else 28.dp))
        Spacer(Modifier.height(7.dp))
        Text(t.label(), style = TextStyle(fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.1).sp), color = AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Rejilla de iconos con separadores finos, sin tarjetas (Esmeralda). */
@Composable
private fun EmeraldModules(tiles: List<HomeTile>, onClick: (HomeTile) -> Unit, onAll: () -> Unit) {
    // Dos filas de tres (como la propuesta); el resto, en «Ver todos los módulos».
    val rows = tiles.take(6).chunked(3)
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
        rows.forEachIndexed { ri, row ->
            if (ri > 0) HorizontalDivider(Modifier.padding(horizontal = 12.dp), thickness = 1.dp, color = AllThisColors.OutlineStrong.copy(alpha = 0.7f))
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
                for (i in 0 until 3) {
                    if (i > 0) Box(Modifier.padding(vertical = 12.dp).width(1.dp).fillMaxHeight().background(AllThisColors.OutlineStrong.copy(alpha = 0.7f)))
                    val t = row.getOrNull(i)
                    if (t == null) { Spacer(Modifier.weight(1f)); continue }
                    val s = nodeStyle(t.id)
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).pressable { onClick(t) }.semantics(mergeDescendants = true) { role = Role.Button }
                            .padding(horizontal = 12.dp, vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(s.icon, null, tint = AllThisColors.SageDeep, modifier = Modifier.size(28.dp))
                        Spacer(Modifier.height(8.dp))
                        Text(t.label(), style = TextStyle(fontSize = 14.5.sp, fontWeight = FontWeight.Medium), color = AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text("Ver todos los módulos", style = MaterialTheme.typography.labelLarge, color = AllThisColors.SageDark,
            modifier = Modifier.align(Alignment.CenterHorizontally).clip(RoundedCornerShape(10.dp)).pressable(onClick = onAll).padding(horizontal = 12.dp, vertical = 8.dp))
    }
}

/** Fila de módulo con flecha (Amatista). Sin [t] es la fila «Ver todos». */
@Composable
private fun ModuleRow(t: HomeTile?, label: String? = null, onClick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    val s = t?.let { nodeStyle(it.id) }
    Row(
        Modifier.fillMaxWidth().height(48.dp).clip(shape).background(AllThisColors.Surface.copy(alpha = 0.8f)).border(1.dp, AllThisColors.Sage.copy(alpha = 0.35f), shape)
            .pressable(onClick = onClick).semantics(mergeDescendants = true) { role = Role.Button }.padding(start = 16.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(s?.icon ?: AllThisIcons.Modules, null, tint = AllThisColors.Ink, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Text(label ?: t!!.label(), style = TextStyle(fontSize = 15.5.sp), color = AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Icon(AllThisIcons.ChevronRight, null, tint = AllThisColors.InkSoft, modifier = Modifier.size(22.dp))
    }
}

// ---------------- Salvia ----------------

/** Cuenta atrás principal en tarjeta grande: degradado de su color, foto o icono, número y barra de cristal. */
@Composable
private fun SageHero(e: CountdownEvent, now: Long, zone: ZoneId, onClick: () -> Unit) {
    // La tarjeta se tiñe con el color del tema (no con el de la cuenta atrás) para que Inicio sea coherente.
    val th = com.allthis.core.designsystem.theme.ThemeState.current
    val container = AllThisColors.SageContainer; val accent = AllThisColors.Sage
    val progress = e.progress(now).coerceIn(0f, 1f)
    val deep = AllThisColors.SageDeep
    val shape = RoundedCornerShape(28.dp)
    val target = DateText.local(e.targetAt, zone).toLocalDate()
    val photo = e.photoPath?.let(::File)?.takeIf { it.exists() }
    Box(
        Modifier.fillMaxWidth().height(186.dp).softShadow(8.dp, shape).clip(shape)
            .background(Brush.horizontalGradient(listOf(container, lerpC(container, Color.White, 0.45f))))
            .border(1.dp, Color.White.copy(alpha = 0.7f), shape).pressable(onClick = onClick).semantics(mergeDescendants = true) { role = Role.Button },
    ) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(0.58f).align(Alignment.TopEnd)) {
            if (photo != null) {
                AsyncImage(model = photo, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(container, container.copy(alpha = 0.5f), Color.Transparent))))
            } else {
                Icon(EventIcons.byKey(e.iconKey), null, tint = accent, modifier = Modifier.size(124.dp).align(Alignment.CenterEnd).offset(x = (-14).dp, y = (-16).dp).alpha(0.16f))
            }
        }
        Column(Modifier.fillMaxSize().padding(start = 22.dp, end = 22.dp, top = 20.dp, bottom = 20.dp)) {
            Text(e.title, style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, lineHeight = 25.sp), color = AllThisColors.Heading, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth(0.7f))
            Row(verticalAlignment = Alignment.Bottom) {
                val (big, unit) = remainingParts(e, now)
                Text(big, style = TextStyle(fontSize = 56.sp, lineHeight = 60.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-2).sp), color = deep)
                if (unit.isNotBlank()) Text(" $unit", style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Medium), color = AllThisColors.Heading, modifier = Modifier.padding(bottom = 10.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(AllThisIcons.Calendar, null, tint = Color(0xFF5B615C), modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("${target.dayOfMonth} de ${target.month.getDisplayName(DateStyle.FULL, Es)}", style = MaterialTheme.typography.bodyMedium, color = Color(0xFF5B615C))
            }
            Spacer(Modifier.weight(1f))
            GlassBar(progress, th.liquidTop, th.liquidBottom)
        }
    }
}

@Composable
private fun GlassBar(progress: Float, top: Color, bottom: Color) {
    val shape = RoundedCornerShape(50)
    androidx.compose.foundation.layout.BoxWithConstraints(
        Modifier.fillMaxWidth().height(26.dp).clip(shape).background(Color.White.copy(alpha = 0.55f)).border(1.5.dp, Color.White.copy(alpha = 0.95f), shape)
            .semantics { contentDescription = "${(progress * 100).toInt()} % del camino" },
    ) {
        val w = maxWidth * progress.coerceAtLeast(0.06f)
        Box(Modifier.padding(3.dp).width(w).fillMaxHeight().clip(shape).background(Brush.verticalGradient(listOf(top, bottom)))) {
            Box(Modifier.padding(horizontal = 8.dp, vertical = 3.dp).fillMaxWidth().height(5.dp).clip(shape).background(Color.White.copy(alpha = 0.45f)))
        }
    }
}

@Composable
private fun SageStats(state: DashboardState, now: Long, today: LocalDate, zone: ZoneId, attention: Int, actions: DashboardActions, onBell: () -> Unit) {
    val pending = state.tasks.count { t -> !t.done && t.dueAt?.let { DateText.local(it, zone).toLocalDate() <= today } == true }
    val week = state.activeEvents.count { it.targetAt >= now && DateText.local(it.targetAt, zone).toLocalDate() <= today.plusDays(7) }
    val shape = RoundedCornerShape(22.dp)
    Row(Modifier.fillMaxWidth().softShadow(4.dp, shape).clip(shape).background(AllThisColors.Surface).padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
        Stat(pending, if (pending == 1) "pendiente" else "pendientes", AllThisIcons.Check, AllThisColors.SageContainer, AllThisColors.Sage, Modifier, actions.openTasks)
        Box(Modifier.padding(horizontal = 6.dp).width(1.dp).height(28.dp).background(AllThisColors.Outline))
        Stat(attention, if (attention == 1) "aviso" else "avisos", AllThisIcons.Bell, AllThisColors.PeachContainer, AllThisColors.Peach, Modifier, onBell)
        Box(Modifier.padding(horizontal = 6.dp).width(1.dp).height(28.dp).background(AllThisColors.Outline))
        Stat(week, if (week == 1) "evento" else "eventos", AllThisIcons.Calendar, AllThisColors.YellowContainer, AllThisColors.Yellow, Modifier, actions.openCalendar, " en los próximos 7 días")
    }
}

@Composable
private fun Stat(n: Int, label: String, icon: ImageVector, container: Color, tint: Color, modifier: Modifier, onClick: () -> Unit, extra: String = "") {
    Row(
        modifier.clip(RoundedCornerShape(14.dp)).pressable(onClick = onClick).semantics(mergeDescendants = true) { contentDescription = "$n $label$extra"; role = Role.Button }.padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(28.dp).clip(RoundedCornerShape(9.dp)).background(container), contentAlignment = Alignment.Center) { Icon(icon, null, tint = tint, modifier = Modifier.size(16.dp)) }
        Spacer(Modifier.width(6.dp))
        Text("$n", style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
        Spacer(Modifier.width(4.dp))
        Text(label, style = TextStyle(fontSize = 13.sp), color = AllThisColors.InkSoft, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun SageToday(rows: List<TaskItem>, overdue: Set<Long>, zone: ZoneId, onToggle: (Long, Boolean) -> Unit, actions: DashboardActions) {
    val shape = RoundedCornerShape(22.dp)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionTitle("Hoy", "Ver todo", actions.openTasks)
        Column(Modifier.fillMaxWidth().softShadow(4.dp, shape).clip(shape).background(AllThisColors.Surface).padding(vertical = 4.dp)) {
            if (rows.isEmpty()) Box(Modifier.padding(horizontal = 16.dp)) { EmptyAgenda(actions) }
            rows.take(4).forEachIndexed { i, t ->
                if (i > 0) HorizontalDivider(Modifier.padding(start = 56.dp, end = 16.dp), thickness = 0.6.dp, color = AllThisColors.Outline)
                SageTaskLine(t, t.id in overdue, zone) { onToggle(t.id, !t.done) }
            }
        }
    }
}

@Composable
private fun SageTaskLine(t: TaskItem, overdue: Boolean, zone: ZoneId, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().pressable(role = Role.Checkbox, onClick = onToggle).semantics(mergeDescendants = true) { stateDescription = if (t.done) "Hecha" else "Pendiente" }
            .padding(start = 18.dp, end = 14.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(22.dp).clip(CircleShape).background(if (t.done) AllThisColors.Sage else Color.Transparent).border(1.5.dp, if (t.done) AllThisColors.Sage else AllThisColors.InkMuted, CircleShape),
            contentAlignment = Alignment.Center,
        ) { if (t.done) Icon(AllThisIcons.Check, null, tint = AllThisColors.OnAccent, modifier = Modifier.size(15.dp)) }
        Spacer(Modifier.width(16.dp))
        Text(
            t.title, style = TextStyle(fontSize = 15.sp, textDecoration = if (t.done) TextDecoration.LineThrough else null),
            color = if (t.done) AllThisColors.InkMuted else AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
        val pill = if (overdue) "Atrasada" else if (t.hasTime && t.dueAt != null) agendaTime(t, false, zone) else null
        pill?.let {
            Text(
                it, style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold), color = if (overdue) AllThisColors.Danger else AllThisColors.SageDeep,
                modifier = Modifier.padding(start = 8.dp).clip(RoundedCornerShape(50)).background(if (overdue) AllThisColors.Danger.copy(alpha = 0.10f) else AllThisColors.SageContainer)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun SageSpaces(tiles: List<HomeTile>, onClick: (HomeTile) -> Unit, onAll: () -> Unit) {
    // Filas completas de tres: con más de nueve espacios, ocho y una baldosa «Ver todos».
    val cells: List<HomeTile?> = if (tiles.size > 9) tiles.take(8) + null else tiles
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        cells.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { t -> SageSpaceTile(t, Modifier.weight(1f)) { if (t != null) onClick(t) else onAll() } }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun SageSpaceTile(t: HomeTile?, modifier: Modifier, onClick: () -> Unit) {
    val s = t?.let { nodeStyle(it.id) }
    val container = s?.container ?: AllThisColors.SurfaceSubtle
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier.height(80.dp).clip(shape).background(Brush.verticalGradient(listOf(lerpC(container, Color.White, 0.3f), container))).border(1.dp, Color.White.copy(alpha = 0.8f), shape)
            .pressable(onClick = onClick).semantics(mergeDescendants = true) { role = Role.Button }.padding(horizontal = 6.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Icon(s?.icon ?: AllThisIcons.Modules, null, tint = s?.accent ?: AllThisColors.SageDeep, modifier = Modifier.size(28.dp))
        Spacer(Modifier.height(6.dp))
        Text(t?.label() ?: "Ver todos", style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
