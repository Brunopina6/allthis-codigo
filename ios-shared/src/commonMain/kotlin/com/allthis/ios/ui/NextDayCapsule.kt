package com.allthis.ios.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.allthis.core.designsystem.capsule.PillLook
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.icon.EventIcons
import com.allthis.core.designsystem.theme.AppTheme
import com.allthis.core.designsystem.theme.LocalVisualPrefs
import com.allthis.core.designsystem.theme.ThemeState
import com.allthis.ios.Screen
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.CalKind
import com.allthis.ios.data.NextDay
import com.allthis.ios.data.NextEvent
import com.allthis.ios.data.Store

/** Medidas y colores de las barras de la cápsula principal. */
internal object NextDayStyle {
    /** Con más cosas el mismo día se enseñan estas y un botón para ver el resto: así no se come la pantalla. */
    const val MAX_BARS = 6

    /** Alto de cada barra: con dos o tres caben en el sitio de la cápsula entera; nunca menos de lo que se toca bien con el dedo. */
    fun barHeight(count: Int): Dp = when (count) { 0, 1 -> 150.dp; 2 -> 71.dp; 3 -> 46.dp; else -> 44.dp }
    fun gap(count: Int): Dp = if (count == 2) 8.dp else 6.dp

    /** Fondo de la barra, los mismos tonos que la cápsula entera. */
    fun body(look: PillLook, theme: AppTheme): List<Color> = when (look) {
        PillLook.GLASS -> listOf(Color.White, theme.surfaceSubtle)
        PillLook.EMERALD_GOLD -> listOf(Color(0xFF0E4A2E), Color(0xFF062A1A))
        PillLook.DARK_GLASS -> listOf(Color(0xFF2E2147), Color(0xFF1A1230))
        PillLook.NEON -> listOf(Color(0xFF0F2B42), Color(0xFF071726))
    }

    /** El líquido, translúcido: el texto va encima y tiene que leerse igual con la barra vacía o llena. */
    fun liquid(theme: AppTheme): List<Color> = listOf(theme.liquidTop.copy(alpha = 0.5f), theme.liquidBottom.copy(alpha = 0.5f))
}

/** Lo próximo de la Agenda, al día mientras Inicio está a la vista: con cada minuto, cuando algo llega, al volver y al cambiar [data]. */
@Composable
internal fun rememberNextDay(data: AppData, active: Boolean): Pair<List<NextEvent>, Long> {
    var now by remember { mutableStateOf(Store.now()) }
    val events = remember(data.tasks, data.events, data.calendar, now, active) { if (active) NextDay.of(data, now) else emptyList() }
    LaunchedEffect(events, now, active) {
        if (active) {
            kotlinx.coroutines.delay(NextDay.nextLook(events, now))
            now = maxOf(Store.now(), now + 1)
        }
    }
    DisposableEffect(Unit) {
        val stop = Biometrics.onForeground { now = Store.now() }
        onDispose { stop() }
    }
    return events to now
}

/** Dónde se abre cada cosa: lo mismo que al tocarla en el Calendario. */
internal fun screenOf(e: NextEvent): Screen = when (e.kind) {
    CalKind.EVENT -> Screen.CountdownEdit(e.id)
    CalKind.ENTRY -> Screen.EntryEdit(e.id, e.date.toString())
    else -> Screen.TaskEdit(e.id)
}

internal fun iconOf(e: NextEvent): ImageVector = when (e.kind) {
    CalKind.EVENT -> EventIcons.byKey(e.icon)
    CalKind.ENTRY -> AllThisIcons.Calendar
    else -> AllThisIcons.Reminders
}

/** Colores del texto sobre la cápsula, los de la cápsula entera en cada tema. */
internal class BarInk(val look: PillLook, val text: Color, val title: Color, val icon: Color, val softAlpha: Float)

/** Dos o más cosas el mismo día: una barra por cada una, a todo el ancho, con su propio progreso. */
@Composable
internal fun NextDayBars(events: List<NextEvent>, now: Long, ink: BarInk, open: (NextEvent) -> Unit) {
    var all by remember { mutableStateOf(false) }
    val rest = events.size - NextDayStyle.MAX_BARS
    val shown = if (all || rest <= 0) events else events.take(NextDayStyle.MAX_BARS)
    val height = NextDayStyle.barHeight(events.size)
    Column(Modifier.fillMaxWidth().animateContentSize().testTag("inicio-barras"), verticalArrangement = Arrangement.spacedBy(NextDayStyle.gap(events.size))) {
        shown.forEach { e -> key(e.kind, e.id) { Bar(e, now, height, ink) { open(e) } } }
        if (rest > 0) SubtleButton(if (all) "Ver menos" else "Ver $rest más de ese día", { all = !all }, Modifier.testTag("inicio-barras-mas"))
    }
}

@Composable
private fun Bar(e: NextEvent, now: Long, height: Dp, ink: BarInk, onClick: () -> Unit) {
    val theme = ThemeState.current
    val progress = NextDay.progress(e, now)
    val animate = LocalVisualPrefs.current.animationsEnabled
    val level = remember { Animatable(if (animate) 0f else progress.toFloat()) }
    LaunchedEffect(progress, animate) {
        if (animate) level.animateTo(progress.toFloat(), tween(1400, easing = FastOutSlowInEasing)) else level.snapTo(progress.toFloat())
    }
    val remaining = NextDay.remaining(e, now)
    val whenText = NextDay.whenText(e, now)
    val percent = NextDay.percent(progress)
    val large = height > 60.dp
    // Con la letra grande el título usa todo el ancho y lo que falta va debajo.
    val stacked = androidx.compose.ui.platform.LocalDensity.current.fontScale >= com.allthis.core.designsystem.component.LARGE_FONT
    val soft = ink.text.copy(alpha = ink.softAlpha)
    val strong = TextStyle(fontSize = if (large) 18.sp else 15.sp, lineHeight = if (large) 22.sp else 18.sp, fontWeight = FontWeight.SemiBold)
    val small = TextStyle(fontSize = if (large) 13.sp else 11.sp, lineHeight = if (large) 16.sp else 13.sp)
    Box(
        Modifier.fillMaxWidth().heightIn(min = height).testTag("inicio-barra-${e.id}")
            .drawBehind { drawBar(level.value, ink.look, theme) }
            .clip(CircleShape)
            .clearAndSetSemantics {
                contentDescription = "${e.title}. $whenText. Falta: $remaining. $percent"
                role = Role.Button
                onClick("Abrir en Agenda") { onClick(); true }
            }
            .pressable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = if (large) 22.dp else 18.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(iconOf(e), null, tint = ink.icon, modifier = Modifier.size(if (large) 28.dp else 20.dp))
            Column(Modifier.weight(1f).padding(start = 12.dp, end = 8.dp)) {
                Text(e.title, style = strong, color = ink.title, maxLines = if (stacked) 2 else 1, overflow = TextOverflow.Ellipsis)
                if (stacked) Text("$remaining · $percent", style = small, color = ink.text, maxLines = 2)
                Text(whenText, style = small, color = soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (!stacked) Column(horizontalAlignment = Alignment.End) {
                Text(remaining, style = strong, color = ink.text, maxLines = 1)
                Text(percent, style = small, color = soft, maxLines = 1)
            }
        }
    }
}

private fun DrawScope.drawBar(level: Float, look: PillLook, theme: AppTheme) {
    val w = size.width
    val h = size.height
    val corner = CornerRadius(h / 2)
    val inset = 1.5.dp.toPx()
    // Sombra suave de contacto en los temas claros, como la cápsula entera.
    if (look == PillLook.GLASS) drawRoundRect(theme.liquidBottom.copy(alpha = 0.12f), Offset(0f, 2.dp.toPx()), Size(w, h), corner)
    drawRoundRect(Brush.verticalGradient(NextDayStyle.body(look, theme)), cornerRadius = corner)
    val fill = (w - inset * 2) * level.coerceIn(0f, 1f)
    if (fill > 0.5f) clipPath(Path().apply { addRoundRect(RoundRect(inset, inset, w - inset, h - inset, CornerRadius(h / 2 - inset))) }) {
        drawRect(Brush.horizontalGradient(NextDayStyle.liquid(theme), startX = inset, endX = inset + fill), Offset(inset, inset), Size(fill, h - inset * 2))
        // El frente del líquido, para que se vea por dónde va.
        if (level < 1f) drawRect(Color.White.copy(alpha = 0.6f), Offset(fill, inset), Size(inset, h - inset * 2))
    }
    val sw = 1.5.dp.toPx()
    val rim = when (look) {
        PillLook.GLASS -> Brush.verticalGradient(listOf(Color.White, theme.liquidBottom.copy(alpha = 0.35f)))
        PillLook.EMERALD_GOLD -> Brush.linearGradient(listOf(Color(0xFFF4DE9C), Color(0xFFB8892E), Color(0xFFF1D38A), Color(0xFF9C7221)))
        PillLook.DARK_GLASS -> Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.95f), Color.White.copy(alpha = 0.35f), Color.White.copy(alpha = 0.8f)))
        PillLook.NEON -> Brush.verticalGradient(listOf(theme.liquidGlow, theme.liquidGlow))
    }
    drawRoundRect(rim, Offset(sw / 2, sw / 2), Size(w - sw, h - sw), CornerRadius((h - sw) / 2), style = Stroke(sw))
}
