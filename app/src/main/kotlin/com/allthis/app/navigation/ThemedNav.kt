package com.allthis.app.navigation

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.allthis.core.common.modules.NodeIds
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.HomeLayout

/** Pestaña de los temas nuevos: [target] es adonde se navega y [key] con qué se compara la pantalla actual. */
internal data class ThemeTab(val key: String, val target: String, val label: String, val icon: ImageVector, val selectedIcon: ImageVector = icon)

private val home = ThemeTab(Routes.HOME, Routes.HOME, "Inicio", AllThisIcons.Home, AllThisIcons.HomeFilled)
private val agenda = ThemeTab(Routes.CALENDAR, Routes.CALENDAR, "Agenda", AllThisIcons.Calendar)
private val modules = ThemeTab(Routes.AREAS, Routes.AREAS, "Módulos", AllThisIcons.Modules)
private val notes = ThemeTab(Routes.NOTES, Routes.NOTES, "Notas", AllThisIcons.Edit)
private val tasks = ThemeTab(Routes.TASKS, Routes.tasks(), "Tareas", AllThisIcons.Tasks)
private val stats = ThemeTab(Routes.STATS, Routes.STATS, "Estadísticas", AllThisIcons.Stats)
private val profile = ThemeTab(Routes.PROFILE, Routes.PROFILE, "Perfil", AllThisIcons.Profile)
private val mind = ThemeTab(Routes.node(NodeIds.AREA_MIND), Routes.node(NodeIds.AREA_MIND), "Mi mente", AllThisIcons.Mind)
private val more = ThemeTab(Routes.PROFILE, Routes.PROFILE, "Más", AllThisIcons.MoreHoriz)

/** Pestañas de cada tema, como en las propuestas del propietario. */
internal fun tabsFor(layout: HomeLayout): List<ThemeTab> = when (layout) {
    HomeLayout.SAGE -> listOf(home, agenda, mind, more)
    HomeLayout.TERRACOTTA -> listOf(home, agenda, modules, notes, profile)
    HomeLayout.EMERALD -> listOf(home, agenda, modules, stats, profile)
    HomeLayout.AMETHYST, HomeLayout.BLUE, HomeLayout.NEON -> listOf(home, agenda, modules, tasks, profile)
    HomeLayout.CLASSIC -> emptyList()
}

/** Clave de la pantalla actual para marcar la pestaña (las de nodo se distinguen por su id). */
internal fun currentTabKey(route: String?, nodeId: String?): String? = if (route == Routes.NODE && nodeId != null) Routes.node(nodeId) else route

/** Barra inferior de los temas nuevos. Salvia lleva el «+» en el centro; el resto, un botón «+» flotante en Inicio. */
@Composable
internal fun ThemedBottomBar(layout: HomeLayout, current: String?, modifier: Modifier, onTab: (String) -> Unit, onAdd: () -> Unit) {
    val tabs = tabsFor(layout)
    when (layout) {
        HomeLayout.SAGE -> Column(modifier.fillMaxWidth().background(AllThisColors.Surface)) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(AllThisColors.Outline))
            Row(Modifier.fillMaxWidth().navigationBarsPadding().height(74.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                tabs.take(2).forEach { BarItem(it, current == it.key, layout, Modifier.weight(1f)) { onTab(it.target) } }
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { AddButton(58, onAdd) }
                tabs.drop(2).forEach { BarItem(it, current == it.key, layout, Modifier.weight(1f)) { onTab(it.target) } }
            }
        }
        HomeLayout.EMERALD -> Box(modifier.fillMaxWidth()) {
            // Onda verde con filo dorado que cierra la pantalla.
            Canvas(Modifier.matchParentSize()) {
                val w = size.width; val top = 16.dp.toPx()
                val wave = Path().apply {
                    moveTo(0f, top + 14.dp.toPx())
                    cubicTo(w * 0.3f, top - 8.dp.toPx(), w * 0.62f, top + 26.dp.toPx(), w, 0f)
                    lineTo(w, size.height); lineTo(0f, size.height); close()
                }
                drawPath(wave, Brush.verticalGradient(listOf(Color(0xFF0E5A35), Color(0xFF073A22), Color(0xFF052A18))))
                val edge = Path().apply {
                    moveTo(0f, top + 14.dp.toPx())
                    cubicTo(w * 0.3f, top - 8.dp.toPx(), w * 0.62f, top + 26.dp.toPx(), w, 0f)
                }
                drawPath(edge, Brush.horizontalGradient(listOf(Color(0xFFB8892E), Color(0xFFF4DE9C), Color(0xFFC9A24A))), style = Stroke(2.5.dp.toPx()))
            }
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 10.dp, end = 10.dp, top = 30.dp, bottom = 8.dp).height(64.dp)
                    .clip(RoundedCornerShape(28.dp)).background(Color.Black.copy(alpha = 0.18f)).border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(28.dp))
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) { tabs.forEach { BarItem(it, current == it.key, layout, Modifier.weight(1f)) { onTab(it.target) } } }
        }
        else -> {
            val shape = RoundedCornerShape(34.dp)
            val bar = Modifier.navigationBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp).fillMaxWidth().height(78.dp)
            val styled = when (layout) {
                HomeLayout.TERRACOTTA -> bar.shadow(14.dp, shape, ambientColor = AllThisColors.Shadow, spotColor = AllThisColors.Shadow).clip(shape)
                    .background(Brush.verticalGradient(listOf(AllThisColors.AccentTop, AllThisColors.Sage, AllThisColors.SageDark)))
                HomeLayout.BLUE -> bar.shadow(16.dp, shape, ambientColor = AllThisColors.Shadow.copy(alpha = 0.5f), spotColor = AllThisColors.Shadow.copy(alpha = 0.5f)).clip(shape)
                    .background(AllThisColors.Surface).border(1.dp, AllThisColors.Outline, shape)
                HomeLayout.NEON -> bar.clip(shape).background(AllThisColors.Surface).border(1.dp, AllThisColors.Sage.copy(alpha = 0.35f), shape)
                else -> bar.clip(shape).background(AllThisColors.Surface).border(1.dp, AllThisColors.OutlineStrong, shape)
            }
            Box(modifier.fillMaxWidth()) {
                Row(styled.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    tabs.forEach { BarItem(it, current == it.key, layout, Modifier.weight(1f)) { onTab(it.target) } }
                }
            }
        }
    }
}


@Composable
private fun AddButton(size: Int, onAdd: () -> Unit) {
    Box(
        Modifier.size(size.dp).shadow(10.dp, CircleShape, ambientColor = AllThisColors.Sage, spotColor = AllThisColors.Sage).clip(CircleShape)
            .background(Brush.verticalGradient(listOf(AllThisColors.AccentTop, AllThisColors.Sage))).pressable(onClick = onAdd)
            .semantics { contentDescription = "Añadir"; role = Role.Button },
        contentAlignment = Alignment.Center,
    ) { Icon(AllThisIcons.Add, null, tint = AllThisColors.OnAccent, modifier = Modifier.size((size * 0.55f).dp)) }
}

@Composable
private fun BarItem(tab: ThemeTab, selected: Boolean, layout: HomeLayout, modifier: Modifier, onClick: () -> Unit) {
    val onFill = layout == HomeLayout.TERRACOTTA || layout == HomeLayout.EMERALD
    val (bg, fg) = when {
        layout == HomeLayout.SAGE -> Color.Transparent to (if (selected) AllThisColors.Sage else AllThisColors.InkSoft)
        onFill -> (if (selected) (if (layout == HomeLayout.EMERALD) Color(0xFF1E6B47) else Color.Black.copy(alpha = 0.16f)) else Color.Transparent) to (if (selected) Color.White else Color.White.copy(alpha = 0.86f))
        layout == HomeLayout.BLUE -> (if (selected) AllThisColors.Sage else Color.Transparent) to (if (selected) AllThisColors.OnAccent else AllThisColors.Ink)
        layout == HomeLayout.AMETHYST -> (if (selected) AllThisColors.SageContainer else Color.Transparent) to (if (selected) AllThisColors.SageDeep else AllThisColors.Ink)
        else -> Color.Transparent to (if (selected) AllThisColors.Sage else AllThisColors.Ink)
    }
    Box(modifier.fillMaxSize().padding(vertical = 6.dp, horizontal = 1.dp), contentAlignment = Alignment.Center) {
        Column(
            Modifier.fillMaxSize().clip(RoundedCornerShape(22.dp)).background(bg).pressable(role = Role.Tab, onClick = onClick)
                .semantics(mergeDescendants = true) { this.selected = selected; contentDescription = tab.label },
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            Icon(if (selected) tab.selectedIcon else tab.icon, null, tint = fg, modifier = Modifier.size(27.dp))
            Spacer(Modifier.height(3.dp))
            Text(tab.label, style = TextStyle(fontSize = if (tab.label.length > 9) 10.5.sp else 11.5.sp, letterSpacing = if (tab.label.length > 9) (-0.2).sp else 0.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal), color = fg, maxLines = 1, softWrap = false)
        }
    }
}

