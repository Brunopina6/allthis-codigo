package com.allthis.ios

import androidx.compose.runtime.Composable

@Composable
actual fun ApplySystemBars(dark: Boolean) = Unit

/** Las pruebas ponen aquí «Reducir movimiento». */
internal val testReduceMotion = androidx.compose.runtime.mutableStateOf(false)

@androidx.compose.runtime.Composable
actual fun systemReducesMotion(): Boolean = testReduceMotion.value
