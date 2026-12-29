package com.allthis.ios.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.HomeLayout
import com.allthis.ios.Screen
import com.allthis.ios.data.HomeLogic
import com.allthis.ios.data.TabNav

/** Alto que ocupa la barra de cada tema (sin el margen del indicador de inicio): lo deja libre cada pantalla con barra. */
internal fun tabBarHeight(layout: HomeLayout): Dp =
    if (layout == HomeLayout.SAGE || layout == HomeLayout.CLASSIC) 67.dp else 82.dp

/**
 * Barra inferior de cada tema (como `ThemedBottomBar` y la barra del Clásico de Android) con el «+» de «¿Qué quieres añadir?» en
 * el centro. Desde el 10-dic (plan 3.6) está en todas las pestañas: la pone `App.kt` fuera de las pantallas (no se mueve al cambiar
 * de una a otra) y marca la pestaña en la que se está ([current]).
 */
@Composable
internal fun ThemedTabBar(layout: HomeLayout, current: String?, onTab: (String) -> Unit, onAdd: () -> Unit, modifier: Modifier = Modifier) {
    val tabs = HomeLogic.tabs(layout)
    val glass = LocalGlass.current
    val piece = if (layout == HomeLayout.SAGE || layout == HomeLayout.CLASSIC) null else finishPiece(32.dp, 7.dp, 1.15f); val sunk = LocalFinish.current == Finish.RELIEF
    val filled = piece == null && glass == null && (layout == HomeLayout.TERRACOTTA || layout == HomeLayout.EMERALD)
    val flat = layout == HomeLayout.SAGE || layout == HomeLayout.CLASSIC
    val shape = RoundedCornerShape(30.dp)
    val bar = if (flat) Modifier.fillMaxWidth().background(AllThisColors.Surface)
        else if (piece != null) Modifier.padding(horizontal = 14.dp, vertical = 8.dp).fillMaxWidth().then(piece)
        else Modifier.padding(horizontal = 14.dp, vertical = 8.dp).fillMaxWidth().clip(shape).then(
            if (glass != null) Modifier.background(Brush.verticalGradient(listOf(AllThisColors.Surface.copy(alpha = 0.9f), AllThisColors.Surface.copy(alpha = 0.82f))))
                .border(1.2.dp, Brush.linearGradient(glass.rim), shape)
            else if (filled) Modifier.background(Brush.verticalGradient(listOf(AllThisColors.AccentTop, AllThisColors.Sage, AllThisColors.SageDark)))
            else Modifier.background(AllThisColors.Surface).border(1.dp, if (layout == HomeLayout.NEON) AllThisColors.Sage.copy(alpha = 0.35f) else AllThisColors.OutlineStrong, shape))
    Column(modifier.fillMaxWidth().testTag("barra-inferior")) {
        if (flat) Box(Modifier.fillMaxWidth().height(1.dp).background(AllThisColors.Outline))
        Row(bar.height(66.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            tabs.forEach { key ->
                if (key == HomeLogic.TAB_ADD) Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier.size(50.dp).then(if (piece != null) Modifier.outerShadow(25.dp, AllThisColors.Sage.copy(alpha = 0.26f), 9.dp, 3.dp) else Modifier).clip(CircleShape).background(Brush.verticalGradient(listOf(AllThisColors.AccentTop, AllThisColors.Sage)))
                            .then(if (filled) Modifier.border(2.dp, AllThisColors.OnAccent.copy(alpha = 0.8f), CircleShape) else Modifier)
                            .pressable(onClick = onAdd).testTag("barra-anadir").clearAndSetSemantics { contentDescription = "Añadir"; role = Role.Button },
                        contentAlignment = Alignment.Center,
                    ) { Icon(AllThisIcons.Add, null, tint = AllThisColors.OnAccent, modifier = Modifier.size(28.dp)) }
                } else {
                    val isSelected = key == current
                    val fg = when {
                        filled -> if (isSelected) AllThisColors.OnAccent else AllThisColors.OnAccent.copy(alpha = 0.82f)
                        isSelected -> AllThisColors.Sage
                        else -> AllThisColors.InkSoft
                    }
                    Column(
                        Modifier.weight(1f).fillMaxSize().padding(vertical = 6.dp).clip(RoundedCornerShape(18.dp))
                            .then(if (isSelected && sunk) Modifier.relief(RoundedCornerShape(18.dp), 5.dp, sunk = true) else if (isSelected && !flat) Modifier.background(if (filled) Color.Black.copy(alpha = 0.14f) else AllThisColors.SageContainer) else Modifier)
                            .pressable(role = Role.Tab) { onTab(key) }.testTag("pestana-$key")
                            // Solo la etiqueta accesible (sin texto suelto): así no se confunde con las tarjetas que se llaman igual.
                            .clearAndSetSemantics { contentDescription = HomeLogic.tabLabel(key); selected = isSelected },
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(tabIcon(key, isSelected), null, tint = fg, modifier = Modifier.size(24.dp))
                        com.allthis.core.designsystem.component.FitText(HomeLogic.tabLabel(key), TextStyle(fontSize = (if (HomeLogic.tabLabel(key).length > 9) 10.sp else 11.sp) * minOf(1f, 1.1f / androidx.compose.ui.platform.LocalDensity.current.fontScale), fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal), fg, oneLine = true)
                    }
                }
            }
        }
    }
}

private fun tabIcon(key: String, selected: Boolean): ImageVector = when (key) {
    HomeLogic.TAB_HOME -> if (selected) AllThisIcons.HomeFilled else AllThisIcons.Home
    HomeLogic.TAB_AGENDA, HomeLogic.TAB_CALENDAR -> AllThisIcons.Calendar
    HomeLogic.TAB_MODULES -> AllThisIcons.Modules
    HomeLogic.TAB_NOTES -> AllThisIcons.Edit
    HomeLogic.TAB_TASKS -> AllThisIcons.Tasks
    HomeLogic.TAB_STATS -> AllThisIcons.Stats
    HomeLogic.TAB_MIND -> AllThisIcons.Mind
    HomeLogic.TAB_MORE -> AllThisIcons.MoreHoriz
    HomeLogic.TAB_COUNTDOWNS -> AllThisIcons.Countdown
    else -> AllThisIcons.Profile
}

/** Pantalla de cada pestaña (null = Inicio, donde ya se está). La lógica está en [TabNav.screenOf]. */
internal fun tabScreen(key: String): Screen? = TabNav.screenOf(key)
