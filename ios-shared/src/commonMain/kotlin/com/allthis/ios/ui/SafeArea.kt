package com.allthis.ios.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf

/** Solo para pruebas: en el ordenador no hay notch ni Dynamic Island. En el iPhone es null y manda iOS. */
internal val LocalTestSafeArea = staticCompositionLocalOf<WindowInsets?> { null }

/**
 * Zona segura de iOS (notch, Dynamic Island, barra de inicio y teclado). Un solo sitio: la raíz (App.kt) aparta lo de arriba y los
 * lados una vez, y cada pantalla lo de abajo. Las pantallas no la vuelven a aplicar, o el margen saldría doble.
 */
@Composable
internal fun safeArea(): WindowInsets = LocalTestSafeArea.current ?: WindowInsets.safeDrawing
