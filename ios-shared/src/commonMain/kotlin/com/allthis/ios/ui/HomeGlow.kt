package com.allthis.ios.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.HomeLayout
import com.allthis.feature.dashboard.drawThemeDecor

/** Lista de Inicio que se está viendo: el resplandor de la raíz se desplaza con su cabecera. */
internal class HomeScroll { var list by mutableStateOf<LazyListState?>(null) }

internal val LocalHomeScroll = staticCompositionLocalOf { HomeScroll() }

/**
 * Temas cuyo adorno es un resplandor. Se pinta en la raíz (App.kt) y no en la cabecera: la lista recorta lo que se sale de ella y
 * dejaba una raya justo debajo de la hora. La cinta del Terracota empieza dentro de la lista y sigue en la cabecera.
 */
internal fun glowsAtRoot(layout: HomeLayout) = layout == HomeLayout.NEON || layout == HomeLayout.AMETHYST || layout == HomeLayout.BLUE

/** Resplandor de Inicio a pantalla completa. Solo fondo: los controles siguen en la zona segura. */
@Composable
internal fun Modifier.homeGlow(layout: HomeLayout, atHome: Boolean, animated: Boolean, scroll: HomeScroll, insets: WindowInsets): Modifier {
    if (!glowsAtRoot(layout)) return this
    val alpha by animateFloatAsState(if (atHome) 1f else 0f, if (animated) tween(220) else snap(), label = "resplandor")
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val accent = AllThisColors.Sage
    val top = AllThisColors.AccentTop
    return drawBehind {
        val list = scroll.list ?: return@drawBehind
        if (alpha == 0f || list.firstVisibleItemIndex > 0) return@drawBehind
        val left = insets.getLeft(density, direction).toFloat()
        val w = size.width - left - insets.getRight(density, direction)
        // El mismo punto que en la cabecera: el margen de arriba de la lista (homeTop) menos los 4 puntos del adorno.
        val y = insets.getTop(density) + (homeTop - 4.dp).toPx() - list.firstVisibleItemScrollOffset
        drawThemeDecor(layout, accent, top, left, y, w, strength = alpha)
    }
}

/** Margen de arriba de la lista de Inicio. */
internal val homeTop = 6.dp
