package com.allthis.ios.ui

import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.theme.HomeLayout

/** Temas cuyo adorno es una luz: ya va en el fondo de toda la pantalla ([clearBackground]) y la cabecera no la repite. La cinta del Terracota sí es de la cabecera. */
internal fun glowsAtRoot(layout: HomeLayout) = layout == HomeLayout.NEON || layout == HomeLayout.AMETHYST || layout == HomeLayout.BLUE

/** Margen de arriba de la lista de Inicio. */
internal val homeTop = 6.dp
